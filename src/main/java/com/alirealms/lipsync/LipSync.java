package com.alirealms.lipsync;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.audio.Wave;
import mchorse.bbs_mod.audio.ogg.VorbisReader;
import mchorse.bbs_mod.audio.wav.WaveReader;
import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.utils.presets.PresetManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Reads an audio file, picks a mouth shape for every tick from the loudness and the "sharpness" of the sound and saves a BBS keyframe preset. */
public class LipSync
{
    /** loudness and sharpness of the voice decide the shape; works for every language */
    public static String generate(LipSyncClip c) throws Exception
    {
        String name = c.file.get().trim();

        if (name.isEmpty())
        {
            return "Write the audio file name first (a wav or ogg inside the BBS audio folder)";
        }

        File f = new File(BBSMod.getAudioFolder(), name);

        if (!f.isFile())
        {
            return "File not found: " + f.getPath();
        }

        Wave wave;

        try (InputStream in = new FileInputStream(f))
        {
            wave = name.toLowerCase().endsWith(".ogg") ? VorbisReader.read(mchorse.bbs_mod.resources.Link.assets("audio/" + name), in) : new WaveReader().read(in);
        }

        wave = wave.convertTo16();

        int ch = Math.max(1, wave.numChannels);
        int rate = wave.sampleRate;
        int frames = wave.data.length / 2 / ch;
        int per = Math.max(1, rate / 20);
        int ticks = frames / per + 1;
        float[] rms = new float[ticks];
        float[] zcr = new float[ticks];
        float peak = 1e-6F;

        for (int t = 0; t < ticks; t++)
        {
            double sum = 0;
            int zc = 0, n = 0;
            float last = 0;

            for (int i = t * per; i < Math.min(frames, (t + 1) * per); i++)
            {
                float s = 0;

                for (int k = 0; k < ch; k++)
                {
                    int p = (i * ch + k) * 2;

                    s += (short) ((wave.data[p] & 0xFF) | (wave.data[p + 1] << 8)) / 32768F;
                }

                s /= ch;
                sum += s * s;

                if (n > 0 && (s >= 0) != (last >= 0))
                {
                    zc++;
                }

                last = s;
                n++;
            }

            rms[t] = n > 0 ? (float) Math.sqrt(sum / n) : 0F;
            zcr[t] = n > 1 ? zc / (float) n : 0F;
            peak = Math.max(peak, rms[t]);
        }

        List<Integer> tk = new ArrayList<>();
        List<String> sh = new ArrayList<>();
        String idle = c.idle.get().trim().isEmpty() ? "empty" : c.idle.get().trim();
        String cur = null;
        int lastTick = -100;
        int hold = c.hold.get();
        float thr = 0.07F / c.sens.get();
        int seed = 7;
        String[] nm = c.names.get().split(",");
        String[] role = {"a", "ai", "ee", "d", "o", "u"};

        for (int i = 0; i < 6; i++)
        {
            role[i] = i < nm.length && !nm[i].trim().isEmpty() ? nm[i].trim() : role[i];
        }

        for (int t = 0; t < ticks; t++)
        {
            float l = rms[t] / peak;
            String s;

            if (l < thr)
            {
                s = idle;
            }
            else if (zcr[t] > 0.22F)
            {
                s = l > 0.4F ? role[3] : role[2];
            }
            else if (l > 0.65F)
            {
                s = role[0];
            }
            else if (l > 0.4F)
            {
                seed = seed * 1103515245 + 12345;
                s = ((seed >> 16) & 1) == 0 ? role[1] : role[2];
            }
            else if (l > 0.22F)
            {
                s = role[4];
            }
            else
            {
                s = role[5];
            }

            /* close the lips right before a sound begins */
            if (cur != null && cur.equals(idle) && !s.equals(idle) && t - lastTick >= hold && !idle.equals("empty"))
            {
                /* nothing: idle already is the closed mouth */
            }

            if (!s.equals(cur) && (cur == null || t - lastTick >= hold || s.equals(idle)))
            {
                tk.add(t);
                sh.add(s);
                cur = s;
                lastTick = t;
            }
        }

        boolean pose = c.mode.get() == 1;
        ListType list = new ListType();

        for (int i = 0; i < tk.size(); i++)
        {
            MapType k = new MapType();

            k.putFloat("duration", 0F);
            k.putString("interp", pose ? "cubic_out" : "linear");
            k.putFloat("tick", tk.get(i));

            if (pose)
            {
                MapType v = new MapType();

                v.putBool("static", false);
                v.putString("pose", sh.get(i));
                k.put("value", v);
            }
            else
            {
                k.putString("value", c.shapes.get() + sh.get(i));
            }

            list.add(k);
        }

        MapType track = new MapType();

        track.put("keyframes", list);
        track.putString("type", pose ? "pose" : "link");

        MapType root = new MapType();

        root.put(c.part.get() + (pose ? "/pose" : "/texture"), track);

        String pn = c.preset.get().trim().isEmpty() ? "lipsync" : c.preset.get().trim();

        PresetManager.KEYFRAMES.save(pn, root);

        return "Saved the preset \"" + pn + "\" (" + tk.size() + " mouth keyframes, " + String.format("%.1f", ticks / 20F) + " s). Open the keyframe presets of the " + (pose ? "pose" : "texture") + " track and pick it at the tick where the audio starts.";
    }
}
