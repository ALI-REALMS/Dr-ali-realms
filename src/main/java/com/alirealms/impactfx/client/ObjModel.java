package com.alirealms.impactfx.client;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Minimal Wavefront OBJ reader (v / vt / vn / f, n-gons are fanned into triangles) with the first map_Kd of the .mtl. */
final class ObjModel
{
    /** per triangle corner: x y z u v nx ny nz */
    float[] data = new float[0];
    int vertices;
    String mtlTexture = "";

    static ObjModel load(File obj) throws Exception
    {
        ObjModel m = new ObjModel();
        List<float[]> v = new ArrayList<>(), vt = new ArrayList<>(), vn = new ArrayList<>();
        List<Float> out = new ArrayList<>();

        for (String line : Files.readAllLines(obj.toPath(), StandardCharsets.UTF_8))
        {
            line = line.trim();

            if (line.isEmpty() || line.startsWith("#"))
            {
                continue;
            }

            String[] p = line.split("\\s+");

            switch (p[0])
            {
                case "v":
                    v.add(new float[] {Float.parseFloat(p[1]), Float.parseFloat(p[2]), Float.parseFloat(p[3])});
                    break;
                case "vt":
                    vt.add(new float[] {Float.parseFloat(p[1]), p.length > 2 ? Float.parseFloat(p[2]) : 0F});
                    break;
                case "vn":
                    vn.add(new float[] {Float.parseFloat(p[1]), Float.parseFloat(p[2]), Float.parseFloat(p[3])});
                    break;
                case "mtllib":
                    if (m.mtlTexture.isEmpty() && p.length > 1)
                    {
                        m.mtlTexture = readMtl(new File(obj.getParentFile(), line.substring(6).trim()));
                    }
                    break;
                case "f":
                {
                    int n = p.length - 1;
                    float[][] c = new float[n][];

                    for (int i = 0; i < n; i++)
                    {
                        String[] t = p[i + 1].split("/", -1);
                        float[] pos = v.get(idx(t[0], v.size()));
                        float[] uv = t.length > 1 && !t[1].isEmpty() ? vt.get(idx(t[1], vt.size())) : new float[] {0F, 0F};
                        float[] nr = t.length > 2 && !t[2].isEmpty() ? vn.get(idx(t[2], vn.size())) : null;

                        c[i] = new float[] {pos[0], pos[1], pos[2], uv[0], 1F - uv[1], nr == null ? 0F : nr[0], nr == null ? 1F : nr[1], nr == null ? 0F : nr[2], nr == null ? 1F : 0F};
                    }

                    for (int i = 1; i + 1 < n; i++)
                    {
                        float[][] tri = {c[0], c[i], c[i + 1]};

                        /* flat normal when the file has none */
                        float[] fn = null;

                        if (tri[0][8] > 0.5F)
                        {
                            float ax = tri[1][0] - tri[0][0], ay = tri[1][1] - tri[0][1], az = tri[1][2] - tri[0][2];
                            float bx = tri[2][0] - tri[0][0], by = tri[2][1] - tri[0][1], bz = tri[2][2] - tri[0][2];
                            float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
                            float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);

                            fn = l > 1e-8F ? new float[] {nx / l, ny / l, nz / l} : new float[] {0F, 1F, 0F};
                        }

                        for (float[] k : tri)
                        {
                            out.add(k[0]); out.add(k[1]); out.add(k[2]); out.add(k[3]); out.add(k[4]);
                            out.add(fn != null ? fn[0] : k[5]); out.add(fn != null ? fn[1] : k[6]); out.add(fn != null ? fn[2] : k[7]);
                        }
                    }

                    break;
                }
                default:
                    break;
            }
        }

        m.data = new float[out.size()];

        for (int i = 0; i < m.data.length; i++)
        {
            m.data[i] = out.get(i);
        }

        m.vertices = m.data.length / 8;

        return m;
    }

    private static int idx(String s, int size)
    {
        int i = Integer.parseInt(s);

        return i > 0 ? i - 1 : size + i;
    }

    private static String readMtl(File f)
    {
        try
        {
            if (f.isFile())
            {
                for (String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8))
                {
                    line = line.trim();

                    if (line.toLowerCase().startsWith("map_kd"))
                    {
                        String name = line.substring(6).trim();
                        int cut = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));

                        return cut >= 0 ? name.substring(cut + 1) : name;
                    }
                }
            }
        }
        catch (Exception e)
        {
            /* no texture from the mtl */
        }

        return "";
    }
}
