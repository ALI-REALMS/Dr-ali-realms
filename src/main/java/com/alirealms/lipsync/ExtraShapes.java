package com.alirealms.lipsync;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.data.DataToString;
import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Eight extra mouth shapes (angry, shout, grin, cry, surprised, smirk, disgust, scared) drawn in the pixel style of
 * the Wemppy mouth rig (bbs-lip-sync by Wemppy4). They are appended to a copy of the user's mouth model, so the pose
 * track of one form can use them together with the normal speech shapes.
 */
public class ExtraShapes
{
    public static final String[] NAMES = {"Angry", "Shout", "Grin", "Cry", "Surprised", "Smirk", "Disgust", "Scared"};

    private static final String[][] ROWS = {
        {".KKKKK.", "KWKWKWK", "KWWWWWK", "K.....K"},
        {"KWWWWWK", "KKKKKKK", "KKRRRKK", ".KKKKK."},
        {"K.....K", "KWWWWWK", "KWWWWWK", ".KKKKK."},
        {"..KKK..", ".KRRRK.", ".KKKKK.", "K.....K"},
        {"..KKK..", ".KRRRK.", ".KRRRK.", "..KKK.."},
        {".......", ".....KK", "KKKKK..", "......."},
        {".......", "K.K.K.K", ".K.K.K.", "......."},
        {".KKKKK.", "KWKWKWK", ".KKKKK.", "......."}
    };

    private static int color(char c)
    {
        switch (c)
        {
            case 'K': return 0xFF411818;
            case 'R': return 0xFF8F2626;
            case 'W': return 0xFFFFFFFF;
            default: return 0;
        }
    }

    /** copies the mouth model src into src + "_plus" with the extra shapes added; returns a message */
    public static String build(String src)
    {
        try
        {
            src = src.trim();

            File in = new File(BBSMod.getAssetsFolder(), "models/" + src);
            File out = new File(BBSMod.getAssetsFolder(), "models/" + src + "_plus");
            File tex = new File(in, "texture.png");
            File mod = new File(in, "model.bbs.json");
            File pos = new File(in, "poses.json");

            if (!tex.isFile() || !mod.isFile() || !pos.isFile())
            {
                return "The model folder needs texture.png, model.bbs.json and poses.json: " + in.getPath();
            }

            BufferedImage img = ImageIO.read(tex);
            BaseType mb = DataToString.read(mod);
            BaseType pb = DataToString.read(pos);

            if (img == null || mb == null || !mb.isMap() || pb == null || !pb.isMap())
            {
                return "Could not read the mouth model files in " + in.getPath();
            }

            MapType model = mb.asMap().getMap("model");
            MapType groups = model.getMap("groups");
            MapType poses = pb.asMap();
            ListType texList = model.getList("texture");
            int tw = (int) texList.getDouble(0);
            int th = (int) texList.getDouble(1);
            int f = Math.max(1, img.getWidth() / Math.max(1, tw));
            int add = 20;
            BufferedImage res = new BufferedImage(img.getWidth(), (th + add) * f, BufferedImage.TYPE_INT_ARGB);

            res.getGraphics().drawImage(img, 0, 0, null);

            int made = 0;

            for (int i = 0; i < NAMES.length; i++)
            {
                String n = NAMES[i];

                if (groups.has(n))
                {
                    continue;
                }

                int cx = (i % 2) * 8;
                int cy = th + (i / 2) * 5;

                for (int y = 0; y < 4; y++)
                {
                    for (int x = 0; x < 7; x++)
                    {
                        int argb = color(ROWS[i][y].charAt(x));

                        for (int a = 0; a < f; a++)
                        {
                            for (int b = 0; b < f; b++)
                            {
                                res.setRGB((cx + x) * f + a, (cy + y) * f + b, argb);
                            }
                        }
                    }
                }

                MapType g = new MapType();
                MapType cube = new MapType();
                MapType uvs = new MapType();

                g.put("origin", list(0, 0, 0));
                cube.put("origin", list(0, 0, 0));
                cube.put("from", list(-2, 0, -1));
                cube.put("size", list(4, 2, 0));
                uvs.put("front", list(cx, cy, cx + 7, cy + 4));
                uvs.put("back", list(0, 10, 0, 10));
                uvs.put("right", list(0, 10, 0, 10));
                uvs.put("left", list(0, 10, 0, 10));
                uvs.put("bottom", list(8, 8, 8, 8));
                uvs.put("top", list(0, 10, 0, 10));
                cube.put("uvs", uvs);

                ListType cubes = new ListType();

                cubes.add(cube);
                g.put("cubes", cubes);
                groups.put(n, g);

                MapType bone = new MapType();

                bone.put("r2", list(0, 0, 0));
                bone.put("r", list(0, 0, 0));
                bone.put("s", list(1, 1, 1));
                bone.put("t", list(0, 0, -4.01F));
                bone.putFloat("fix", 0F);

                MapType pose = new MapType();
                MapType bones = new MapType();

                bones.put(n, bone);
                pose.putBool("static", false);
                pose.put("pose", bones);
                poses.put(n, pose);
                made++;
            }

            ListType nt = new ListType();

            nt.addInt(tw);
            nt.addInt(th + add);
            model.put("texture", nt);

            out.mkdirs();
            ImageIO.write(res, "png", new File(out, "texture.png"));
            DataToString.write(new File(out, "model.bbs.json"), mb, true);
            DataToString.write(new File(out, "poses.json"), poses, true);

            return "Built the model \"" + src + "_plus\" with " + made + " new shapes (" + String.join(", ", NAMES) + "). Use it as the mouth model and as the Model folder.";
        }
        catch (Throwable e)
        {
            return "Could not build the model: " + e;
        }
    }

    private static ListType list(float... v)
    {
        ListType l = new ListType();

        for (float x : v)
        {
            l.addFloat(x);
        }

        return l;
    }
}
