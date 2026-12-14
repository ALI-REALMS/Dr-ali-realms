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

    private static float rnd(int i, int k)
    {
        float v = (float) Math.sin(i * 127.1F + k * 311.7F + 17.3F) * 43758.5453F;

        return v - (float) Math.floor(v);
    }

    private static float ramp(float u, float edge)
    {
        return Math.max(0F, Math.min(1F, Math.min(u / edge, (1F - u) / edge)));
    }

    /**
     * What the reload does at u (0..1): every weapon style moves differently.
     * out: [0] magazine out (0..1), [1] gun pitch, [2] gun roll, [3] gun drop (model units), [4] left arm goes down (0..1),
     * [5] bolt / pump / slide (0..1), [6] body leans (rad), [7] right hand dips (0..1)
     */
    static float[] reloadPose(WeaponDefs.Def d, float u, int mag)
    {
        float[] o = new float[8];

        if (u < 0F || u > 1F)
        {
            return o;
        }

        switch (d.style)
        {
            case WeaponDefs.R_PISTOL:
            {
                float e = ramp(u, 0.1F);

                o[0] = magOut(u) * 0.8F;
                o[1] = -0.45F * e;
                o[2] = 0.2F * e;
                o[4] = 0.35F * e;
                o[5] = bump(u, 0.78F, 0.93F);
                o[6] = 0.04F * e;
                break;
            }
            case WeaponDefs.R_SHELLS:
            {
                float e = ramp(u, 0.1F);
                float v = (u - 0.1F) / 0.68F;
                int n = mag > 5 ? 5 : 4;
                float ins = v >= 0F && v <= 1F ? (float) Math.abs(Math.sin(Math.PI * n * v)) : 0F;

                o[1] = -0.5F * e;
                o[2] = 0.3F * e;
                o[4] = e * (0.3F + 0.7F * ins);
                o[5] = bump(u, 0.82F, 0.98F);
                o[6] = 0.05F * e;
                o[7] = 0.25F * ins * e;
                break;
            }
            case WeaponDefs.R_BELT:
            {
                float e = ramp(u, 0.1F);

                o[0] = magOut(u);
                o[1] = -0.2F * e;
                o[2] = 0.45F * e;
                o[3] = 1F * e;
                o[4] = e;
                o[5] = Math.max(bump(u, 0.58F, 0.7F) * 0.8F, bump(u, 0.88F, 1F));
                o[6] = 0.1F * e;
                break;
            }
            case WeaponDefs.R_CANNON:
            {
                float e = ramp(u, 0.12F);

                o[1] = -0.25F * e;
                o[3] = 2.5F * e;
                o[4] = e * (0.6F + 0.4F * (float) Math.sin(u * TAU * 2F));
                o[6] = 0.15F * e;
                o[7] = 0.3F * e;
                break;
            }
            case WeaponDefs.R_SNIPER:
            {
                float e = ramp(u, 0.08F);

                o[0] = u < 0.6F ? magOut(u / 0.6F) : 0F;
                o[1] = -0.12F * e;
                o[2] = 0.25F * e;
                o[4] = u < 0.62F ? ramp(u / 0.62F, 0.15F) : 0.2F * e;
                o[5] = bump(u, 0.66F, 0.98F);
                o[6] = 0.04F * e;
                break;
            }
            default:
            {
                float e = ramp(u, 0.12F);

                o[0] = magOut(u);
                o[1] = -0.12F * e;
                o[2] = 0.35F * e;
                o[4] = e;
                o[5] = bump(u, 0.84F, 1F) * 0.9F;
                o[6] = 0.06F * e;
                break;
            }
        }

        return o;
    }

    private static final float TAU = (float) (Math.PI * 2.0);

    static String generate(WeaponClip c)
    {
        WeaponDefs.Def d = WeaponDefs.get(c.weapon.get());
        float iv = WeaponDefs.interval(c, d);
        float horizon = c.begin.get() + c.duration.get();
        WeaponDefs.Plan plan = WeaponDefs.plan(c, d, horizon);
        int nShots = plan.shots.size();
        float cycle = d.action == WeaponDefs.PUMP || d.action == WeaponDefs.BOLT ? iv : 6F;
        float endT = nShots == 0 ? 0F : plan.shots.get(nShots - 1) + cycle + 4F;

        for (float[] r : plan.reloads)
        {
            endT = Math.max(endT, r[1] + 6F);
        }

        int total = (int) Math.ceil(c.shots.get() == 0 ? Math.max(horizon, endT) : endT);

        total = Math.max(10, Math.min(3000, total));

        float rec = c.recoil.get() * d.recoil;
        float amp = c.shake.get() * c.recoil.get() * (0.7F + 0.5F * d.recoil);
        float rs = sg(c.raiseSign.get());
        float is = sg(c.inSign.get());
        int mag = WeaponDefs.magSize(c, d);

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
        ListType overs = new ListType();
        boolean merged = c.part.get() < 0;
        float travelUnit = d.action == WeaponDefs.PUMP ? 7F : d.action == WeaponDefs.BOLT ? 5F : 3F;

        for (int t = 0; t <= total; t++)
        {
            float pk = 0F, move = 0F;
            int hit = -1;

            for (int i = 0; i < nShots; i++)
            {
                float age = t - plan.shots.get(i);

                if (age < -1F)
                {
                    break;
                }

                if (age > 40F)
                {
                    continue;
                }

                float p = pulse(age);

                if (p > pk)
                {
                    pk = p;
                    hit = i;
                }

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

            /* aiming: the body settles into the stance before the first shot and relaxes after the last one; sustained fire shakes the weapon */
            float dist = 999F;

            for (int i = 0; i < nShots; i++)
            {
                dist = Math.min(dist, Math.abs(t - plan.shots.get(i)));
            }

            float aim = Math.max(0F, Math.min(1F, 1F - (dist - 14F) / 10F));
            float trem = Math.max(0F, Math.min(1F, 1F - (dist - 3F) / 6F));
            float tr1 = (float) Math.sin(t * 2.7F), tr2 = (float) Math.sin(t * 3.9F + 1.3F);

            float[] rl = new float[8];
            float rlen = 1F;

            for (float[] r : plan.reloads)
            {
                if (t >= r[0] && t <= r[1])
                {
                    rlen = r[1] - r[0];
                    rl = reloadPose(d, (t - r[0]) / rlen, mag);

                    break;
                }
            }

            float mo = rl[0];
            float tilt = mo > 0.9F ? 1F : mo;
            float n1 = hit < 0 ? 0F : rnd(hit, 21) - 0.5F, n2 = hit < 0 ? 0F : rnd(hit, 22) - 0.5F, n3 = hit < 0 ? 0F : rnd(hit, 23) - 0.5F;
            float boltAct = Math.max(move, rl[5]);

            /* gun bones: every bone listed in every keyframe */
            MapType gun = new MapType();

            gun.put("root", bone(
                -0.17F * rec * pk + rl[1] + 0.12F * amp * pk * n1 * 2F + 0.012F * amp * trem * tr1,
                0.14F * amp * pk * n2 * 2F + 0.01F * amp * trem * tr2,
                rl[2] + 0.16F * amp * pk * n3 * 2F,
                0.8F * amp * pk * n1 * 2F, 0.25F * rec * pk - rl[3], 3.6F * rec * pk));

            if (d.mag != null)
            {
                gun.put(d.mag, bone(0.3F * tilt, 0, 0, 0, -14F * mo, 1F * mo));
            }

            if (d.bolt != null)
            {
                float travel = travelUnit * boltAct;
                float lift = d.action == WeaponDefs.BOLT ? -0.9F * Math.min(1F, boltAct * 3F) * (boltAct > 0.02F ? 1F : 0F) : 0F;

                gun.put(d.bolt, bone(0, 0, lift, 0, 0, travel));
            }

            /* the shake goes on the pose_overlay track: it is ADDED to the pose you made, it never replaces it */
            MapType over = new MapType();
            MapType body = new MapType();

            if (c.shake.get() > 0F)
            {
                put(over, c.bodyBone.get(), bone(rs * (0.06F * amp * pk + rl[6]), 0.02F * amp * pk * n1 * 2F, 0.025F * amp * pk * n2 * 2F, 0, 0, 0));
                put(over, c.headBone.get(), bone(-rs * (0.03F * amp * pk + rl[6] * 0.5F), 0, 0, 0, 0, 0));

                /* hands: both shoulders kick, so the weapon in the hand shakes whatever bone it is attached to */
                float hk = 0.09F * amp * pk;
                float ht = 0.012F * amp * trem * tr1;

                put(over, c.rightArm.get(), bone(-rs * hk + 0.05F * amp * pk * n1 * 2F + ht, 0.05F * amp * pk * n2 * 2F, 0.05F * amp * pk * n3 * 2F, 0, 0, 0));
                put(over, c.leftArm.get(), bone(-rs * hk * 0.8F + 0.04F * amp * pk * n3 * 2F + ht, 0.04F * amp * pk * n1 * 2F, 0.04F * amp * pk * n2 * 2F, 0, 0, 0));

                put(over, c.gunBone.get(), bone(
                    -0.2F * rec * pk + 0.1F * amp * pk * n1 * 2F + 0.015F * amp * trem * tr1,
                    0.12F * amp * pk * n2 * 2F + 0.012F * amp * trem * tr2,
                    0.14F * amp * pk * n3 * 2F,
                    0.5F * amp * pk * n1 * 2F, 0.4F * amp * pk * n2 * 2F, 3.5F * rec * pk));
            }

            if (c.arms.get() == 1)
            {
                float kick = 0.11F * rec * pk;
                float low = rl[4];
                /* the left hand works the pump: it slides back and forth with it */
                float work = d.action == WeaponDefs.PUMP ? 0.1F * move : 0F;
                float shk = 0F;

                put(body, c.rightArm.get(), bone(rs * (st[0] * rad) - rs * kick - rs * 0.12F * rl[7], -is * st[4] * rad + shk * n1 * 2F, shk * n2 * 2F, 0, 0, 0));
                put(body, c.rightElbow.get(), bone(rs * (st[1] * rad) + rs * 0.2F * rl[7], 0, shk * n3, 0, 0, 0));
                put(body, c.leftArm.get(), bone(rs * (st[2] * rad) * (1F - 0.45F * low) - rs * kick - rs * work, is * st[4] * rad * (1F + 0.6F * low) + shk * n2 * 2F, shk * n3 * 2F, 0, 0, 0));
                put(body, c.leftElbow.get(), bone(rs * (st[3] * rad) * (1F + 1.4F * low) + rs * work * 2F, 0, shk * n1, 0, 0, 0));
            }

            if (merged)
            {
                for (Map.Entry<String, MapType> e : bones(gun).entrySet())
                {
                    body.put(e.getKey(), e.getValue());
                }
            }

            chars.add(key(t, body));
            overs.add(key(t, over));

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

        root.put("pose_overlay", track(overs));

        if (!merged)
        {
            root.put(c.part.get() + "/pose", track(guns));
        }

        String pn = c.preset.get().trim().isEmpty() ? "weapon" : c.preset.get().trim();

        PresetManager.KEYFRAMES.save(pn, root);

        if (c.shots.get() > 0 && c.begin.get() == 0 && total + 30 > c.duration.get())
        {
            c.duration.set(total + 30);
        }

        return "Saved the preset \"" + pn + "\" for " + d.label + ": " + nShots + " shots, " + String.format("%.1f", iv) + " ticks apart, " + plan.reloads.size() + " reloads, " + total + " ticks. Right-click the pose_overlay track (and the weapon part pose track if it is listed) where the WHOLE clip starts, View presets and pick it.";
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
