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
        int nextLookPose = 10;
        int nextSway = 0;
        int silent = 0;
        ListType list = new ListType();
        ListType eyes = new ListType();
        MapType poses = null;
        String blinkName = null;
        MapType blinkBones = new MapType();
        java.util.List<String> lookNames = new java.util.ArrayList<>();
        java.util.Set<String> allBones = new java.util.LinkedHashSet<>();
        String note = "";

        try
        {
            java.io.File dir = new java.io.File(mchorse.bbs_mod.BBSMod.getAssetsFolder(), "models/" + c.eyeModel.get().trim());
            java.io.File pf = new java.io.File(dir, "poses.json");
            mchorse.bbs_mod.data.types.BaseType pb = pf.isFile() ? mchorse.bbs_mod.data.DataToString.read(pf) : null;

            if (pb != null && pb.isMap())
            {
                poses = pb.asMap();

                for (String k : poses.keys())
                {
                    if (k.equalsIgnoreCase(c.blinkPose.get().trim()))
                    {
                        blinkName = k;
                    }
                }

                if (blinkName == null)
                {
                    for (String k : poses.keys())
                    {
                        String lk = k.toLowerCase();

                        if (lk.contains("blink") || lk.contains("close") || lk.contains("shut") || lk.contains("sleep"))
                        {
                            blinkName = k;
                            break;
                        }
                    }
                }

                String wanted = c.lookPoses.get().trim();

                for (String k : poses.keys())
                {
                    String lk = k.toLowerCase();

                    if (k.equals(blinkName))
                    {
                        continue;
                    }

                    if (!wanted.isEmpty())
                    {
                        for (String w : wanted.split(","))
                        {
                            if (w.trim().equalsIgnoreCase(k))
                            {
                                lookNames.add(k);
                            }
                        }
                    }
                    else if (lk.contains("look") || lk.contains("left") || lk.contains("right") || lk.contains("up") || lk.contains("down") || lk.contains("side"))
                    {
                        lookNames.add(k);
                    }
                }

                if (blinkName != null)
                {
                    blinkBones = LipSync.bonesOf(poses.get(blinkName));
                    allBones.addAll(blinkBones.keys());
                }

                for (String k : lookNames)
                {
                    allBones.addAll(LipSync.bonesOf(poses.get(k)).keys());
                }

                if (blinkName == null)
                {
                    note += " No blink pose found (write its name in \"Blink pose\"). Poses of the eyes model: " + String.join(", ", poses.keys()) + ".";
                }

                if (lookNames.isEmpty())
                {
                    note += " No looking poses found, the pupils slide instead (or write them in \"Looking poses\").";
                }
            }
            else
            {
                note = " poses.json of the eyes model was not found: " + dir.getPath() + " (write the eyes model folder in \"Eyes model\").";
            }

            java.io.File mf = new java.io.File(dir, "model.bbs.json");
            mchorse.bbs_mod.data.types.BaseType mb = mf.isFile() ? mchorse.bbs_mod.data.DataToString.read(mf) : null;

            if (mb != null && mb.isMap() && mb.asMap().has("animations") && !mb.asMap().getMap("animations").keys().isEmpty())
            {
                note += " The model also has animations: " + String.join(", ", mb.asMap().getMap("animations").keys()) + ".";
            }
        }
        catch (Throwable e)
        {
            note = " could not read the eyes poses (" + e + ").";
        }

        boolean lids = c.lidDown.get() != 0F || c.lidUp.get() != 0F;
        String prevGaze = null, curGaze = null;
        float mix = 1F;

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
            float amt = 0F;
            float[] curve = {0.65F, 1F, 1F, 0.55F, 0.12F};

            if (blinkLeft > 0)
            {
                amt = curve[curve.length - blinkLeft];
                blinkLeft--;
            }
            else if (t >= nextBlink)
            {
                blinkLeft = curve.length - 1;
                amt = curve[0];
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

            MapType epose = new MapType();

            if (c.eyeOn.get() == 1)
            {
                if (t >= nextLookPose)
                {
                    prevGaze = curGaze;
                    curGaze = (lookNames.isEmpty() || rnd.nextInt(100) < 35) ? null : lookNames.get(rnd.nextInt(lookNames.size()));
                    mix = 0F;
                    nextLookPose = t + 16 + rnd.nextInt(44);
                }

                mix = Math.min(1F, mix + 0.5F);

                MapType gz = lerp(prevGaze == null ? null : LipSync.bonesOf(poses.get(prevGaze)), curGaze == null ? null : LipSync.bonesOf(poses.get(curGaze)), mix, allBones);
                MapType bl = lerp(null, blinkBones, amt, allBones);

                for (String bn : allBones)
                {
                    epose.put(bn, blinkBones.has(bn) && amt > 0 ? bl.get(bn) : gz.get(bn));
                }

                if (lookNames.isEmpty())
                {
                    if (!eyeL.isEmpty() && !epose.has(eyeL))
                    {
                        epose.put(eyeL, bone(0, 0, 0, 1, 1, 1, ex, ey, 0));
                    }

                    if (!eyeR.isEmpty() && !epose.has(eyeR))
                    {
                        epose.put(eyeR, bone(0, 0, 0, 1, 1, 1, ex, ey, 0));
                    }
                }

                if (lids && amt > 0)
                {
                    for (String bn : c.lidTop.get().split(","))
                    {
                        if (!bn.trim().isEmpty())
                        {
                            epose.put(bn.trim(), bone(0, 0, 0, 1, 1, 1, 0, -c.lidDown.get() * amt, 0));
                        }
                    }

                    for (String bn : c.lidBottom.get().split(","))
                    {
                        if (!bn.trim().isEmpty())
                        {
                            epose.put(bn.trim(), bone(0, 0, 0, 1, 1, 1, 0, c.lidUp.get() * amt, 0));
                        }
                    }
                }
            }

            MapType ev = new MapType();

            ev.putBool("static", false);
            ev.put("pose", epose);

            MapType ek = new MapType();

            ek.putFloat("duration", 0F);
            ek.putString("interp", "linear");
            ek.putInt("tick", Math.max(0, Math.round(t * c.stretch.get() / 100F) + c.shift.get()));
            ek.put("value", ev);
            eyes.add(ek);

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

        String tn = c.faceTrack.get() == 1 ? "pose_overlay" : "pose";
        String msg = "";

        if (c.headOn.get() == 1)
        {
            MapType track = new MapType();

            track.put("keyframes", list);
            track.putString("type", "pose");

            MapType root = new MapType();

            root.put(c.facePart.get() < 0 ? tn : c.facePart.get() + "/" + tn, track);

            String pn = c.facePreset.get().trim().isEmpty() ? "lipsync_head" : c.facePreset.get().trim();

            PresetManager.KEYFRAMES.save(pn, root);
            msg += " Head: preset \"" + pn + "\" for the " + tn + " track of " + (c.facePart.get() < 0 ? "the character" : "body part " + c.facePart.get()) + ".";
        }

        if (c.eyeOn.get() == 1)
        {
            MapType track = new MapType();

            track.put("keyframes", eyes);
            track.putString("type", "pose");

            MapType root = new MapType();

            root.put(c.eyesPart.get() + "/pose", track);

            String pn = c.eyesPreset.get().trim().isEmpty() ? "lipsync_eyes" : c.eyesPreset.get().trim();

            PresetManager.KEYFRAMES.save(pn, root);
            msg += " Eyes: preset \"" + pn + "\" for the pose track of body part " + c.eyesPart.get() + " (blink pose: " + blinkName + ", looking poses: " + lookNames + ")." + note;
        }

        return msg + " Right-click each track at the same tick as the mouth.";
    }

    private static float num(MapType m, String key, int i, float def)
    {
        if (m != null && m.has(key) && m.get(key).isList() && m.getList(key).size() > i)
        {
            return (float) m.getList(key).getDouble(i);
        }

        return def;
    }

    /** blends two sets of bone transforms (a missing bone is the rest pose) */
    private static MapType lerp(MapType a, MapType b, float m, java.util.Set<String> all)
    {
        MapType out = new MapType();

        for (String bn : all)
        {
            MapType ba = a != null && a.has(bn) ? a.getMap(bn) : null;
            MapType bb = b != null && b.has(bn) ? b.getMap(bn) : null;
            MapType r = new MapType();

            for (String key : new String[] {"r", "r2", "t", "s"})
            {
                float def = key.equals("s") ? 1F : 0F;
                ListType l = new ListType();

                for (int i = 0; i < 3; i++)
                {
                    float x = num(ba, key, i, def);
                    float y = num(bb, key, i, def);

                    l.addFloat(x + (y - x) * m);
                }

                r.put(key, l);
            }

            r.putFloat("fix", 0F);
            out.put(bn, r);
        }

        return out;
    }
}
