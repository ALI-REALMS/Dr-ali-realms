package com.alirealms.animctl;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.data.DataToString;
import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.DoubleType;
import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.data.types.StringType;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Rewrites the animations of a BBS model (the model.bbs.json "animations": running, sprinting...) into a copy of the model
 * folder: the legs and the body get their own speed, the arms get another speed, or stay still at a fixed angle, or swing
 * smaller. The original model is never touched.
 */
public class AnimEdit
{
    private static String num(double v)
    {
        return String.format(java.util.Locale.ROOT, "%.5f", v);
    }

    public static String build(AnimCtlClip c)
    {
        try
        {
            String src = c.animModel.get().trim();
            File in = new File(BBSMod.getAssetsFolder(), "models/" + src);
            File out = new File(BBSMod.getAssetsFolder(), "models/" + src + "_custom");
            File mf = new File(in, "model.bbs.json");

            if (!mf.isFile())
            {
                return "model.bbs.json not found: " + mf.getPath() + " (the model folder is relative to the BBS models folder)";
            }

            boolean inPlace = c.inPlace.get() == 1;
            File bak = new File(in, "model.bbs.json.animctl_backup");

            if (inPlace && !bak.exists())
            {
                Files.copy(mf.toPath(), bak.toPath());
            }

            /* in place the pristine backup is always the base, so editing twice never stacks */
            BaseType mb = DataToString.read(inPlace ? bak : mf);

            if (mb == null || !mb.isMap() || !mb.asMap().has("animations"))
            {
                return "This model has no animations to change";
            }

            MapType anims = mb.asMap().getMap("animations");
            Set<String> names = new HashSet<>();
            boolean all = false;

            for (String n : c.animNames.get().split(","))
            {
                if (n.trim().equals("*"))
                {
                    all = true;
                }

                names.add(n.trim());
            }

            Set<String> arms = new HashSet<>();

            for (String n : c.armBones.get().split(","))
            {
                arms.add(n.trim());
            }

            Set<String> legBones = new HashSet<>();

            for (String n : c.legBones.get().split(","))
            {
                legBones.add(n.trim());
            }

            double legs = Math.max(0.05, c.animLegs.get() / 100.0);
            double armSpeed = Math.max(0.05, c.animArms.get() / 100.0);
            int done = 0;
            StringBuilder missing = new StringBuilder();

            for (String n : names)
            {
                if (!n.equals("*") && !anims.has(n))
                {
                    missing.append(n).append(' ');
                }
            }

            for (String an : new java.util.ArrayList<>(anims.keys()))
            {
                if (!all && !names.contains(an))
                {
                    continue;
                }

                MapType a = anims.getMap(an);

                if (!a.has("groups"))
                {
                    continue;
                }

                edit(a, legs, armSpeed, arms, legBones, c.armMode.get(), c.armAngle.get(), c.armScale.get() / 100.0, c.legScale.get() / 100.0);
                done++;
            }

            if (done == 0)
            {
                return "No animation changed. The model has: " + String.join(", ", anims.keys());
            }

            if (inPlace)
            {
                DataToString.write(mf, mb, true);

                return "Changed the model \"" + src + "\" itself (" + done + " animations" + (missing.length() > 0 ? "; not found: " + missing.toString().trim() : "") + "). The original is kept as model.bbs.json.animctl_backup. Reload the resources (F3+T) or restart the game to see it.";
            }

            if (out.exists())
            {
                try (Stream<java.nio.file.Path> w = Files.walk(out.toPath()))
                {
                    w.sorted(java.util.Comparator.reverseOrder()).forEach((p) -> p.toFile().delete());
                }
            }

            File base = in;

            try (Stream<java.nio.file.Path> w = Files.walk(in.toPath()))
            {
                for (java.nio.file.Path p : (Iterable<java.nio.file.Path>) w::iterator)
                {
                    File dest = new File(out, base.toPath().relativize(p).toString());

                    if (Files.isDirectory(p))
                    {
                        dest.mkdirs();
                    }
                    else
                    {
                        dest.getParentFile().mkdirs();
                        Files.copy(p, dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }

            DataToString.write(new File(out, "model.bbs.json"), mb, true);

            return "Built the model \"" + src + "_custom\" (" + done + " animations changed" + (missing.length() > 0 ? "; not found: " + missing.toString().trim() : "") + "). Pick it as the model of the form: the original model is untouched.";
        }
        catch (Throwable e)
        {
            return "Could not build the model: " + e;
        }
    }

    /** puts the saved original back */
    public static String restore(AnimCtlClip c)
    {
        try
        {
            File in = new File(BBSMod.getAssetsFolder(), "models/" + c.animModel.get().trim());
            File bak = new File(in, "model.bbs.json.animctl_backup");

            if (!bak.isFile())
            {
                return "There is no backup in " + in.getPath() + " (nothing was changed in place)";
            }

            Files.copy(bak.toPath(), new File(in, "model.bbs.json").toPath(), StandardCopyOption.REPLACE_EXISTING);

            return "Put the original animations back. Reload the resources (F3+T) or restart the game.";
        }
        catch (Throwable e)
        {
            return "Could not restore: " + e;
        }
    }

    private static void edit(MapType anim, double legs, double armSpeed, Set<String> arms, Set<String> legBones, int mode, float angle, double scale, double legScale)
    {
        double dur = anim.getDouble("duration", 1);
        MapType groups = anim.getMap("groups");

        anim.putDouble("duration", dur / legs);

        for (String bone : new java.util.ArrayList<>(groups.keys()))
        {
            if (bone.equals("head"))
            {
                continue;
            }

            MapType g = groups.getMap(bone);
            boolean arm = arms.contains(bone);

            if (arm && mode == 1)
            {
                /* frozen: the arm stays at one angle */
                g.remove("translate");

                ListType rot = new ListType();
                ListType kf = new ListType();

                kf.addInt(0);
                kf.addString("linear");
                kf.addDouble(angle);
                kf.addInt(0);
                kf.addInt(0);
                rot.add(kf);
                g.put("rotate", rot);
                continue;
            }

            double speed = arm ? armSpeed : legs;

            for (String ch : new java.util.ArrayList<>(g.keys()))
            {
                BaseType cb = g.get(ch);

                if (!cb.isList())
                {
                    continue;
                }

                for (BaseType kb : cb.asList())
                {
                    if (!kb.isList())
                    {
                        continue;
                    }

                    ListType kf = kb.asList();

                    if (kf.size() > 0 && BaseType.isNumeric(kf.get(0)) && speed != 1)
                    {
                        kf.elements.set(0, new DoubleType(((mchorse.bbs_mod.data.types.NumericType) kf.get(0)).doubleValue() / speed));
                    }

                    for (int i = 2; i < Math.min(5, kf.size()); i++)
                    {
                        BaseType v = kf.get(i);
                        boolean rotate = ch.equals("rotate");
                        boolean leg = legBones.contains(bone);
                        boolean shrink = rotate && ((arm && mode == 2) || (leg && legScale != 1));
                        double sc = arm ? scale : legScale;

                        if (v instanceof StringType)
                        {
                            String s = ((StringType) v).value;

                            if (speed != 1)
                            {
                                s = s.replace("query.anim_time", "(query.anim_time*" + num(speed) + ")");
                            }

                            if (shrink)
                            {
                                s = "(" + s + ")*" + num(sc);
                            }

                            kf.elements.set(i, new StringType(s));
                        }
                        else if (shrink && BaseType.isNumeric(v))
                        {
                            kf.elements.set(i, new DoubleType(((mchorse.bbs_mod.data.types.NumericType) v).doubleValue() * sc));
                        }
                    }
                }
            }
        }
    }
}
