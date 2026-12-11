package com.alirealms.lipsync;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.audio.Wave;
import mchorse.bbs_mod.audio.ogg.VorbisReader;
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
    /** with an emotion the extra shapes are needed: use (or build) the _plus copy of the mouth model */
    private static String effectiveModel(LipSyncClip c)
    {
        String p = c.modelPath.get().trim();

        if (c.mode.get() == 1 && c.emotion.get() != 0 && !p.endsWith("_plus"))
        {
            File pp = new File(BBSMod.getAssetsFolder(), "models/" + p + "_plus/poses.json");

            if (!pp.isFile())
            {
                ExtraShapes.build(p);
            }

            if (pp.isFile())
            {
                return p + "_plus";
            }
        }

        return p;
    }

    public static String generate(LipSyncClip c) throws Exception
    {
        String mp = effectiveModel(c);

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

        float[] mono;
        int rate;

        if (name.toLowerCase().endsWith(".ogg"))
        {
            Wave wave;

            try (InputStream in = new FileInputStream(f))
            {
                wave = VorbisReader.read(mchorse.bbs_mod.resources.Link.assets("audio/" + name), in).convertTo16();
            }

            int ch = Math.max(1, wave.numChannels);

            rate = wave.sampleRate;
            mono = new float[wave.data.length / 2 / ch];

            for (int i = 0; i < mono.length; i++)
            {
                float s = 0;

                for (int k = 0; k < ch; k++)
                {
                    int p = (i * ch + k) * 2;

                    s += (short) ((wave.data[p] & 0xFF) | (wave.data[p + 1] << 8)) / 32768F;
                }

                mono[i] = s / ch;
            }
        }
        else
        {
            byte[] raw = java.nio.file.Files.readAllBytes(f.toPath());
            float[][] out = new float[1][];

            rate = readWav(raw, out);
            mono = out[0];
        }

        int rateF = rate;
        int frames = mono.length;
        int per = Math.max(1, rateF / 20);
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
                float s = mono[i];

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
        float thr = 0.12F / c.sens.get();
        int seed = 7;
        String[] nm = c.names.get().split(",");
        String[] role = {"a", "ai", "ee", "d", "o", "u"};

        for (int i = 0; i < 6; i++)
        {
            role[i] = i < nm.length && !nm[i].trim().isEmpty() ? nm[i].trim() : role[i];
        }

        /* emotion: the loud / medium shapes are replaced by the extra shapes of the _plus model */
        if (c.mode.get() == 1 && c.emotion.get() != 0)
        {
            try
            {
                File ef = new File(BBSMod.getAssetsFolder(), "models/" + mp + "/poses.json");
                mchorse.bbs_mod.data.types.BaseType eb = ef.isFile() ? mchorse.bbs_mod.data.DataToString.read(ef) : null;

                if (eb != null && eb.isMap())
                {
                    MapType ep = eb.asMap();
                    String[][] map = {
                        {},
                        {"Shout", "Angry", "Angry", "Angry", "Angry", "Angry"},
                        {"Grin", "Smile", "Grin", "Smile", null, null},
                        {"Cry", "Sad", "Sad", "Sad", "Sad", null},
                        {"Shout", "Shout", null, null, null, null}
                    };
                    String[] m = map[c.emotion.get()];

                    for (int i = 0; i < 6; i++)
                    {
                        if (m[i] != null && ep.has(m[i]))
                        {
                            role[i] = m[i];
                        }
                    }
                }
            }
            catch (Throwable e)
            {
                /* keep the normal shapes */
            }
        }

        /* adaptive levels: a noise floor, a silence limit above it, and the level of each tick compared to the
         * loudest sound around it, so quiet words still move the mouth and silence always closes it */
        float[] sorted = rms.clone();

        java.util.Arrays.sort(sorted);

        float floor = sorted[(int) (sorted.length * 0.1F)];
        float silence = Math.max(floor * 1.6F, peak * 0.04F) / Math.max(0.2F, c.sens.get());
        float[] lvl = new float[ticks];

        for (int t = 0; t < ticks; t++)
        {
            float lm = 0;

            for (int q = Math.max(0, t - 20); q < Math.min(ticks, t + 21); q++)
            {
                lm = Math.max(lm, rms[q]);
            }

            lvl[t] = Math.min(1F, rms[t] / Math.max(lm, peak * 0.35F));
        }

        int off = c.skip.get();

        if (off < 0)
        {
            off = 0;

            while (off < ticks - 1 && rms[off] < silence)
            {
                off++;
            }
        }

        for (int t = off; t < ticks; t++)
        {
            float l = lvl[t];
            String s;

            if (rms[t] < silence)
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

            if (!s.equals(cur) && (cur == null || t - lastTick >= hold || s.equals(idle) || cur.equals(idle)))
            {
                tk.add(Math.max(0, Math.round((t - off) * c.stretch.get() / 100F) + c.shift.get()));
                sh.add(s);
                cur = s;
                lastTick = t;
            }
        }

        /* BBS pastes a preset so its first keyframe lands where you click; a closed-mouth keyframe at tick 0
         * keeps the timing shift (delay) meaningful */
        if (!tk.isEmpty() && tk.get(0) > 0)
        {
            tk.add(0, 0);
            sh.add(0, idle);
        }

        boolean pose = c.mode.get() == 1;
        MapType poses = null;

        if (pose)
        {
            File pf = new File(BBSMod.getAssetsFolder(), "models/" + mp + "/poses.json");

            if (!pf.isFile())
            {
                return "poses.json not found: " + pf.getPath() + " (write the mouth model folder inside the BBS models folder, e.g. Mouth/wemppy_mouth)";
            }

            mchorse.bbs_mod.data.types.BaseType bt = mchorse.bbs_mod.data.DataToString.read(pf);

            if (bt == null || !bt.isMap())
            {
                return "poses.json of the mouth model could not be read";
            }

            poses = bt.asMap();

            for (int q = 0; q < sh.size(); q++)
            {
                String r = resolvePose(poses, sh.get(q));

                if (r != null)
                {
                    sh.set(q, r);
                }
            }

            for (String n : new java.util.LinkedHashSet<>(sh))
            {
                if (!poses.has(n))
                {
                    return "The pose \"" + n + "\" is not in " + pf.getPath() + ". Poses of this model: " + String.join(", ", poses.keys());
                }
            }
        }

        java.util.Set<String> allBones = new java.util.LinkedHashSet<>();

        if (pose)
        {
            for (String pn : poses.keys())
            {
                allBones.addAll(bonesOf(poses.get(pn)).keys());
            }
        }

        ListType list = new ListType();
        MapType prev = null;

        for (int i = 0; i < tk.size(); i++)
        {
            MapType k = new MapType();

            k.putFloat("duration", 0F);
            k.putString("interp", "constant");
            k.putFloat("tick", tk.get(i));

            if (pose)
            {
                /* every keyframe lists EVERY bone of the model: the wanted one with its pose, all the others reset,
                 * otherwise BBS keeps the bones of the previous keyframe and the shapes pile up in one place */
                MapType full = new MapType();
                MapType mine = bonesOf(poses.get(sh.get(i)));

                for (String bone : allBones)
                {
                    if (mine.has(bone))
                    {
                        full.put(bone, mine.get(bone).copy());
                    }
                    else
                    {
                        MapType d = new MapType();
                        ListType z = new ListType();
                        ListType o = new ListType();

                        for (int q = 0; q < 3; q++)
                        {
                            z.addFloat(0F);
                            o.addFloat(1F);
                        }

                        d.put("r2", z.copy());
                        d.put("r", z.copy());
                        d.put("s", o);
                        d.put("t", z.copy());
                        d.putFloat("fix", 0F);
                        full.put(bone, d);
                    }
                }

                MapType v = new MapType();

                v.putBool("static", false);
                v.put("pose", full);
                k.put("value", v);
            }
            else
            {
                k.putString("value", c.shapes.get() + sh.get(i));
            }

            if (pose && prev != null && tk.get(i) - tk.get(i - 1) > 1)
            {
                /* hold the previous shape until one tick before the change, so even if the pose track blends
                 * the keyframes the shapes do not slide in and out of the head */
                MapType keep = prev.copy().asMap();

                keep.putFloat("tick", tk.get(i) - 1);
                list.add(keep);
            }

            list.add(k);
            prev = k;
        }

        MapType track = new MapType();

        track.put("keyframes", list);
        track.putString("type", pose ? "pose" : "link");

        MapType root = new MapType();

        root.put(c.part.get() + (pose ? "/pose" : "/texture"), track);

        String pn = c.preset.get().trim().isEmpty() ? "lipsync" : c.preset.get().trim();

        PresetManager.KEYFRAMES.save(pn, root);

        /* the clip lasts as long as the speech */
        c.duration.set(Math.max(1, Math.round((ticks - off) * c.stretch.get() / 100F) + Math.max(0, c.shift.get())));

        String fm = c.faceOn.get() == 1 ? FaceGen.build(c, lvl, rms, silence, off, ticks) : "";

        return "Saved the preset \"" + pn + "\" (" + (pose ? "model " + mp + ", shapes: " + new java.util.LinkedHashSet<>(sh) + ", " : "") + tk.size() + " mouth keyframes, " + String.format("%.1f", (ticks - off) / 20F) + " s). Open the keyframe presets of the " + (pose ? "pose" : "texture") + " track and right-click the track EXACTLY at the start of the waveform (tick 0 of the audio) and pick it: BBS puts the first keyframe where you click." + fm;
    }

    /** a tolerant RIFF reader: walks the chunks (LIST, fact, ... are skipped), handles PCM 8/16/24/32 bit, float 32 and extensible; returns the sample rate and a mono signal */
    private static int readWav(byte[] d, float[][] out) throws Exception
    {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(d).order(java.nio.ByteOrder.LITTLE_ENDIAN);

        if (d.length < 12 || d[0] != 'R' || d[1] != 'I' || d[2] != 'F')
        {
            throw new Exception("not a wav file (convert it to wav or ogg)");
        }

        int pos = 12, fmt = 1, ch = 1, rate = 44100, bits = 16, dataPos = -1, dataLen = 0;

        while (pos + 8 <= d.length)
        {
            String id = new String(d, pos, 4, java.nio.charset.StandardCharsets.US_ASCII);
            int len = b.getInt(pos + 4);

            if (id.equals("fmt "))
            {
                fmt = b.getShort(pos + 8) & 0xFFFF;
                ch = Math.max(1, b.getShort(pos + 10));
                rate = b.getInt(pos + 12);
                bits = b.getShort(pos + 22);

                if (fmt == 0xFFFE && len >= 26)
                {
                    fmt = b.getShort(pos + 32) & 0xFFFF;
                }
            }
            else if (id.equals("data"))
            {
                dataPos = pos + 8;
                dataLen = len < 0 || dataPos + len > d.length ? d.length - dataPos : len;

                break;
            }

            if (len < 0)
            {
                break;
            }

            pos += 8 + len + (len & 1);
        }

        if (dataPos < 0)
        {
            throw new Exception("no audio data in the wav file");
        }

        if (fmt != 1 && fmt != 3)
        {
            throw new Exception("this wav is compressed (format " + fmt + "), convert it to a normal PCM wav or ogg");
        }

        int bytes = bits / 8;
        int frames = dataLen / (bytes * ch);
        float[] m = new float[frames];

        for (int i = 0; i < frames; i++)
        {
            float s = 0;

            for (int k = 0; k < ch; k++)
            {
                int p = dataPos + (i * ch + k) * bytes;

                if (fmt == 3 && bits == 32)
                {
                    s += b.getFloat(p);
                }
                else if (bits == 8)
                {
                    s += ((d[p] & 0xFF) - 128) / 128F;
                }
                else if (bits == 16)
                {
                    s += b.getShort(p) / 32768F;
                }
                else if (bits == 24)
                {
                    s += (((d[p + 2] << 16) | ((d[p + 1] & 0xFF) << 8) | (d[p] & 0xFF))) / 8388608F;
                }
                else if (bits == 32)
                {
                    s += b.getInt(p) / 2147483648F;
                }
            }

            m[i] = s / ch;
        }

        out[0] = m;

        return rate;
    }

    /** maps a mouth name (A_E, O_U, B_M_P_Close...) to a pose of the model: exact, case-insensitive, then the names of the Wemppy mouth rig */
    private static String resolvePose(MapType poses, String n)
    {
        if (poses.has(n))
        {
            return n;
        }

        for (String k : poses.keys())
        {
            if (k.equalsIgnoreCase(n))
            {
                return k;
            }
        }

        String u = n.toUpperCase().replace(' ', '_');
        String a = null;

        if (u.startsWith("B_M_P") || u.equals("EMPTY") || u.equals("IDLE") || u.equals("CLOSE"))
        {
            a = "idle";
        }
        else if (u.startsWith("A_E") || u.equals("A") || u.equals("AI"))
        {
            a = "a";
        }
        else if (u.startsWith("T_H") || u.equals("D"))
        {
            a = "d";
        }
        else if (u.startsWith("C_D_G") || u.equals("EE"))
        {
            a = "ee";
        }
        else if (u.startsWith("O_U") || u.equals("O"))
        {
            a = "o";
        }
        else if (u.equals("R") || u.equals("U"))
        {
            a = "u";
        }
        else if (u.equals("F") || u.startsWith("F_V"))
        {
            a = "f";
        }

        if (a != null)
        {
            for (String k : poses.keys())
            {
                if (k.equalsIgnoreCase(a))
                {
                    return k;
                }
            }
        }

        return null;
    }

    /** the bone map of a pose entry ({static,pose:{bones}} or the bones directly) */
    private static MapType bonesOf(mchorse.bbs_mod.data.types.BaseType t)
    {
        if (t != null && t.isMap())
        {
            MapType m = t.asMap();

            if (m.has("pose") && m.get("pose").isMap())
            {
                return m.get("pose").asMap();
            }

            return m;
        }

        return new MapType();
    }
}
