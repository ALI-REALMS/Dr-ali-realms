package com.alirealms.animctl;

import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.utils.presets.PresetManager;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Builds the keyframe preset of a weapon: the arms hold it, the recoil of every shot, the bolt / pump and the reload
 * (magazine out and in, the left arm goes to it). Paste it where the clip starts.
 */
final class WeaponGen
{
    private WeaponGen() {}

    private static ListType vec(float x, float y, float z)
    {
        ListType l = new ListType();

        l.addFloat(x);
        l.addFloat(y);
        l.addFloat(z);

        return l;
    }

    private static MapType bone(float rx, float ry, float rz, float tx, float ty, float tz)
    {
        MapType b = new MapType();

        b.put("r2", vec(0, 0, 0));
        b.put("r", vec(rx, ry, rz));
        b.put("s", vec(1, 1, 1));
        b.put("t", vec(tx, ty, tz));
        b.putFloat("fix", 0F);

        return b;
    }

    /** 0..1 shape of one shot: up at once, then falls back */
    static float pulse(float age)
    {
        if (age < 0F || age > 5F)
        {
            return 0F;
        }

        return age < 1F ? age : 1F - (age - 1F) / 4F;
    }

    /** 0..1 smooth bump between a and b */
    private static float bump(float t, float a, float b)
    {
        if (t <= a || t >= b)
        {
            return 0F;
        }

        return (float) Math.sin(Math.PI * (t - a) / (b - a));
    }

    /** reload curve u (0..1): out, away, back in */
    private static float magOut(float u)
    {
        if (u < 0F || u > 1F)
        {
            return 0F;
        }

        if (u < 0.15F) return u / 0.15F * 0.08F;
        if (u < 0.38F) return 0.08F + (u - 0.15F) / 0.23F * 0.92F;
        if (u < 0.58F) return 1F;
        if (u < 0.85F) return 1F - (u - 0.58F) / 0.27F * 0.92F;

        return 0.08F * (1F - (u - 0.85F) / 0.15F);
    }

    private static int sg(int v)
    {
        return v >= 0 ? 1 : -1;
    }

    static String generate(WeaponClip c)
    {
        WeaponDefs.Def d = WeaponDefs.get(c.weapon.get());
        int shots = c.shots.get();
        float iv = WeaponDefs.interval(c, d);
        int reload = c.reloadAt.get();
        int rlen = c.reloadLen.get();
        float lastShot = shots > 0 ? WeaponDefs.shotTick(c, d, shots - 1) : c.delay.get();
        float cycle = d.action == WeaponDefs.PUMP || d.action == WeaponDefs.BOLT ? iv : 6F;
        int total = (int) Math.ceil(Math.max(lastShot + cycle + 4F, reload >= 0 ? reload + rlen + 6 : 0));
        float rec = c.recoil.get() * d.recoil;
        float rs = sg(c.raiseSign.get());
        float is = sg(c.inSign.get());

        /*
         * stance of the arms in degrees: right shoulder, right elbow, left shoulder, left elbow, turn inwards.
         * Shoulder + elbow is about 90 so the forearm is level: the hand (and the weapon on it) points forward, not up.
         */
        float[] st;

        switch (d.kind)
        {
            case WeaponDefs.PISTOL: st = new float[] {84, 6, 86, 8, 7}; break;
            case WeaponDefs.HEAVY: st = new float[] {40, 52, 70, 22, 10}; break;
            case WeaponDefs.SHOTGUN: st = new float[] {38, 54, 72, 20, 9}; break;
            default: st = new float[] {36, 56, 74, 16, 9}; break;
        }

        float rad = (float) Math.PI / 180F;
        ListType chars = new ListType();
        ListType guns = new ListType();
        boolean merged = c.part.get() < 0;

        for (int t = 0; t <= total; t++)
        {
            float pk = 0F, move = 0F;

            for (int i = 0; i < shots; i++)
            {
                float age = t - WeaponDefs.shotTick(c, d, i);

                pk = Math.max(pk, pulse(age));

                switch (d.action)
                {
                    case WeaponDefs.AUTO:
                        move = Math.max(move, bump(age, 0.4F, Math.max(2.2F, Math.min(4F, iv * 0.9F))));
                        break;
                    case WeaponDefs.BOLT:
                        move = Math.max(move, bump(age, iv * 0.28F, iv * 0.85F));
                        break;
                    case WeaponDefs.PUMP:
                        move = Math.max(move, bump(age, iv * 0.3F, iv * 0.8F));
                        break;
                    default:
                        break;
                }
            }

            float u = reload >= 0 ? (t - reload) / (float) rlen : -1F;
            float mo = magOut(u);
            float tilt = mo > 0.9F ? 1F : mo;

            /* gun bones: every bone listed in every keyframe */
            MapType gun = new MapType();

            gun.put("root", bone(-0.09F * rec * pk, 0, 0, 0, 0.1F * rec * pk, 1.8F * rec * pk));

            if (d.mag != null)
            {
                gun.put(d.mag, bone(0.3F * tilt, 0, 0, 0, -14F * mo, 1F * mo));
            }

            if (d.bolt != null)
            {
                float travel = d.action == WeaponDefs.PUMP ? 7F * move : d.action == WeaponDefs.BOLT ? 5F * move : 3F * move;
                float lift = d.action == WeaponDefs.BOLT ? -0.9F * Math.min(1F, move * 3F) * (move > 0.02F ? 1F : 0F) : 0F;

                if (reload >= 0 && u > 0.85F && u < 1F)
                {
                    travel = Math.max(travel, 3.5F * bump(u, 0.85F, 1F));
                }

                gun.put(d.bolt, bone(0, 0, lift, 0, 0, travel));
            }

            /* arms */
            MapType body = new MapType();

            if (c.arms.get() == 1)
            {
                float kick = 0.05F * rec * pk;
                float lowL = 0.45F * mo;   /* the left arm goes down to the magazine and back */
                /* the left hand works the pump / bolt: it slides back and forth with it */
                float work = d.action == WeaponDefs.PUMP ? 0.1F * move : 0F;

                put(body, c.rightArm.get(), bone(rs * (st[0] * rad) - rs * kick, -is * st[4] * rad, 0, 0, 0, 0));
                put(body, c.rightElbow.get(), bone(rs * (st[1] * rad), 0, 0, 0, 0, 0));
                put(body, c.leftArm.get(), bone(rs * (st[2] * rad) * (1F - lowL) - rs * kick - rs * work, is * st[4] * rad * (1F + 0.6F * mo), 0, 0, 0, 0));
                put(body, c.leftElbow.get(), bone(rs * (st[3] * rad) * (1F + 1.4F * mo) + rs * work * 2F, 0, 0, 0, 0, 0));
            }

            if (merged)
            {
                for (Map.Entry<String, MapType> e : bones(gun).entrySet())
                {
                    body.put(e.getKey(), e.getValue());
                }
            }

            chars.add(key(t, body));

            if (!merged)
            {
                guns.add(key(t, gun));
            }
        }

        MapType root = new MapType();

        if (c.arms.get() == 1 || merged)
        {
            root.put("pose", track(chars));
        }

        if (!merged)
        {
            root.put(c.part.get() + "/pose", track(guns));
        }

        String pn = c.preset.get().trim().isEmpty() ? "weapon" : c.preset.get().trim();

        PresetManager.KEYFRAMES.save(pn, root);
        c.duration.set(total + 30);

        return "Saved the preset \"" + pn + "\" for " + d.label + ": " + shots + " shots, " + String.format("%.1f", iv) + " ticks apart (" + total + " ticks). Right-click the pose track where this clip starts, View presets and pick it.";
    }

    private static Map<String, MapType> bones(MapType m)
    {
        Map<String, MapType> out = new LinkedHashMap<>();

        for (String k : m.keys())
        {
            out.put(k, m.getMap(k));
        }

        return out;
    }

    private static MapType key(int tick, MapType pose)
    {
        MapType v = new MapType();

        v.putBool("static", false);
        v.put("pose", pose);

        MapType k = new MapType();

        k.putFloat("duration", 0F);
        k.putString("interp", "linear");
        k.putInt("tick", tick);
        k.put("value", v);

        return k;
    }

    private static MapType track(ListType list)
    {
        MapType track = new MapType();

        track.put("keyframes", list);
        track.putString("type", "pose");

        return track;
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
