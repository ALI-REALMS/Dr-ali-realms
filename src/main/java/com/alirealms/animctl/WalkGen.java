package com.alirealms.animctl;

import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.utils.presets.PresetManager;

/** builds the walk cycle preset */
public class WalkGen
{
    private static ListType vec(float x, float y, float z)
    {
        ListType l = new ListType();

        l.addFloat(x);
        l.addFloat(y);
        l.addFloat(z);

        return l;
    }

    private static MapType bone(float rx)
    {
        MapType b = new MapType();

        b.put("r2", vec(0, 0, 0));
        b.put("r", vec(rx, 0, 0));
        b.put("s", vec(1, 1, 1));
        b.put("t", vec(0, 0, 0));
        b.putFloat("fix", 0F);

        return b;
    }

    public static String generate(AnimCtlClip c)
    {
        int ticks = Math.max(2, Math.round(c.seconds.get() * 20F));
        ListType list = new ListType();
        float la = c.legAmp.get() * (float) Math.PI / 180F;
        float aa = c.armAmp.get() * (float) Math.PI / 180F;
        float ab = c.armBase.get() * (float) Math.PI / 180F;

        for (int t = 0; t <= ticks; t += 2)
        {
            double lp = 2 * Math.PI * c.legSpeed.get() * (t / 20D);
            double ap = 2 * Math.PI * c.armSpeed.get() * (t / 20D);
            float l = (float) Math.sin(lp) * la;
            float a = (float) Math.sin(ap) * aa;
            MapType pose = new MapType();

            put(pose, c.leftLeg.get(), bone(l));
            put(pose, c.rightLeg.get(), bone(-l));
            put(pose, c.leftArm.get(), bone(ab - a));
            put(pose, c.rightArm.get(), bone(ab + a));

            MapType v = new MapType();

            v.putBool("static", false);
            v.put("pose", pose);

            MapType k = new MapType();

            k.putFloat("duration", 0F);
            k.putString("interp", "linear");
            k.putInt("tick", t);
            k.put("value", v);
            list.add(k);
        }

        MapType track = new MapType();

        track.put("keyframes", list);
        track.putString("type", "pose");

        MapType root = new MapType();
        String tn = c.track.get() == 1 ? "pose_overlay" : "pose";

        root.put(c.part.get() < 0 ? tn : c.part.get() + "/" + tn, track);

        String pn = c.preset.get().trim().isEmpty() ? "walk" : c.preset.get().trim();

        PresetManager.KEYFRAMES.save(pn, root);
        c.duration.set(ticks);

        return "Saved the preset \"" + pn + "\" (" + list.size() + " keyframes, " + String.format("%.1f", ticks / 20F) + " s). Right-click the " + tn + " track where the walk should start, View presets and pick it.";
    }

    private static void put(MapType pose, String name, MapType b)
    {
        String n = name == null ? "" : name.trim();

        if (!n.isEmpty())
        {
            pose.put(n, b);
        }
    }
}
