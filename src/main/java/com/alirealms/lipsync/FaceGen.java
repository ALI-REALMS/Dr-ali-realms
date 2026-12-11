package com.alirealms.lipsync;

import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.utils.presets.PresetManager;

import java.util.Random;

/**
 * Head and eyes that follow the speech: the head nods on the stressed syllables and sways softly, the eyes blink now and
 * then and make small looking movements. Saved as a second keyframe preset (pose or pose overlay track of the character).
 */
public class FaceGen
{
    private static ListType vec(float x, float y, float z)
    {
        ListType l = new ListType();

        l.addFloat(x);
        l.addFloat(y);
        l.addFloat(z);

        return l;
    }

    private static MapType bone(float rx, float ry, float rz, float sx, float sy, float sz, float tx, float ty, float tz)
    {
        MapType b = new MapType();

        b.put("r2", vec(0, 0, 0));
        b.put("r", vec(rx, ry, rz));
        b.put("s", vec(sx, sy, sz));
        b.put("t", vec(tx, ty, tz));
        b.putFloat("fix", 0F);

        return b;
    }

    public static String build(LipSyncClip c, float[] lvl, float[] rms, float silence, int off, int ticks)
    {
        Random rnd = new Random(c.part.get() * 31L + ticks);
        float rad = (float) Math.PI / 180F;
        float amp = c.headAmp.get() / 100F;
        float look = c.look.get() / 100F;
        String head = c.headName.get().trim();
        String eyeL = c.eyeL.get().trim();
        String eyeR = c.eyeR.get().trim();
        int n = ticks - off;
        float blinkEvery = Math.max(0.8F, c.blink.get());
        int nextBlink = (int) (20 * blinkEvery * (0.4F + rnd.nextFloat()));
        int blinkLeft = 0;
        float nod = 0, headYaw = 0, headRoll = 0;
        float tYaw = 0, tRoll = 0;
        float ex = 0, ey = 0, tx = 0, ty = 0;
        int nextLook = 10;
        int nextSway = 0;
        int silent = 0;
        ListType list = new ListType();

        for (int t = 0; t < n; t += 2)
        {
            int src = Math.min(ticks - 1, t + off);
            float l = lvl[src];
            boolean talking = rms[src] >= silence;
            float prev = lvl[Math.max(0, src - 2)];

            silent = talking ? 0 : silent + 2;

            /* a stressed syllable (sudden rise) nods the head, the longer silence ends with a small blink */
            if (talking && l - prev > 0.28F && l > 0.45F)
            {
                nod = 1F;
            }

            nod *= 0.8F;

            if (t >= nextSway)
            {
                tYaw = (rnd.nextFloat() - 0.5F) * 2 * (talking ? 4F : 2F);
                tRoll = (rnd.nextFloat() - 0.5F) * 2 * (talking ? 2.5F : 1.2F);
                nextSway = t + 12 + rnd.nextInt(24);
            }

            headYaw += (tYaw - headYaw) * 0.25F;
            headRoll += (tRoll - headRoll) * 0.25F;

            float pitch = (nod * 7F - (talking ? l * 1.5F : 0F) + (silent > 20 ? -1.5F : 0F)) * amp;
            MapType pose = new MapType();

            if (!head.isEmpty() && c.headOn.get() == 1)
            {
                pose.put(head, bone(pitch * rad, headYaw * amp * rad, headRoll * amp * rad, 1, 1, 1, 0, 0, 0));
            }

            /* blinks */
            float sy = 1F;

            if (blinkLeft > 0)
            {
                blinkLeft -= 2;
                sy = 0.08F;
            }
            else if (t >= nextBlink)
            {
                blinkLeft = 4;
                sy = 0.08F;
                nextBlink = t + (int) (20 * blinkEvery * (0.6F + rnd.nextFloat() * 0.8F));

                if (rnd.nextInt(5) == 0)
                {
                    nextBlink = t + 8;
                }
            }

            /* looking around: a new target now and then, the eyes glide to it */
            if (t >= nextLook)
            {
                tx = (rnd.nextFloat() - 0.5F) * 0.7F * look;
                ty = (rnd.nextFloat() - 0.5F) * 0.4F * look;
                nextLook = t + 14 + rnd.nextInt(40);
            }

            ex += (tx - ex) * 0.45F;
            ey += (ty - ey) * 0.45F;

            if (c.eyeOn.get() == 1)
            {
                if (!eyeL.isEmpty())
                {
                    pose.put(eyeL, bone(0, 0, 0, 1, sy, 1, ex, ey, 0));
                }

                if (!eyeR.isEmpty())
                {
                    pose.put(eyeR, bone(0, 0, 0, 1, sy, 1, ex, ey, 0));
                }
            }

            MapType v = new MapType();

            v.putBool("static", false);
            v.put("pose", pose);

            MapType k = new MapType();
            int tick = Math.max(0, Math.round(t * c.stretch.get() / 100F) + c.shift.get());

            k.putFloat("duration", 0F);
            k.putString("interp", "linear");
            k.putInt("tick", tick);
            k.put("value", v);
            list.add(k);
        }

        MapType track = new MapType();
        String tn = c.faceTrack.get() == 1 ? "pose_overlay" : "pose";

        track.put("keyframes", list);
        track.putString("type", "pose");

        MapType root = new MapType();

        root.put(c.facePart.get() < 0 ? tn : c.facePart.get() + "/" + tn, track);

        String pn = c.facePreset.get().trim().isEmpty() ? "lipsync_face" : c.facePreset.get().trim();

        PresetManager.KEYFRAMES.save(pn, root);

        return " Head and eyes: saved the preset \"" + pn + "\" (" + list.size() + " keyframes) for the " + tn + " track of " + (c.facePart.get() < 0 ? "the character" : "body part " + c.facePart.get()) + "; right-click that track at the same tick as the mouth.";
    }
}
