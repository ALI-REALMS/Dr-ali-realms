package com.alirealms.impactfx.client;

/**
 * Lightning shape taken from the "electric" arc model (Sketchfab, "electric" by That one larry, CC-BY-4.0:
 * https://sketchfab.com/3d-models/electric-4e56bad147ea42b2824375544a4a8340): the bone chain of the model gives a main
 * stroke with kinks and five short side branches. The template is stored relative to its own axis, so it can be laid
 * between any two points; roll / mirror / amplitude / small crackle are driven by a seed.
 */
final class Bolt
{
    /* template: {t along the axis 0..1, u, v sideways in units of the axis length} */
    static final float[][] MAIN = {
        {0.0F, 0.0F, 0.0F},
        {0.1384F, 0.0011F, -0.0285F},
        {0.2315F, -0.0226F, 0.0224F},
        {0.3823F, 0.011F, -0.0535F},
        {0.5195F, 0.0272F, -0.0377F},
        {0.6306F, 0.046F, -0.0634F},
        {0.9068F, 0.0078F, -0.0078F},
        {1.0F, 0.0F, -0.0F}
    };

    /** branch k: attaches to MAIN[BR_AT[k]] and continues through these points */
    static final int[] BR_AT = {2, 3, 4, 5, 4};
    static final float[][][] BR = {
        {{0.2623F, -0.0455F, -0.0451F}},
        {{0.3993F, 0.0432F, -0.1093F}, {0.464F, 0.0181F, -0.1759F}},
        {{0.4594F, 0.1391F, -0.0958F}},
        {{0.6946F, 0.0318F, -0.1085F}},
        {{0.5783F, -0.0024F, -0.1023F}, {0.5849F, -0.0334F, -0.1246F}}
    };

    /** main stroke + branches between two points */
    static final class Shape
    {
        float[][] main;
        float[][][] branches;
    }

    private Bolt() {}

    private static float h(float x)
    {
        float s = (float) Math.sin(x * 12.9898F + 78.233F) * 43758.5453F;

        return s - (float) Math.floor(s);
    }

    /**
     * @param amp     sideways strength (1 = like the model, 2-3 = more jagged)
     * @param crackle small fast noise on top (fraction of the length, 0.01-0.03)
     * @param sub     extra points per template segment
     */
    static Shape make(float x0, float y0, float z0, float x1, float y1, float z1, int seed, float amp, float crackle, int sub)
    {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        Shape s = new Shape();

        if (len < 1e-5F)
        {
            s.main = new float[][] {{x0, y0, z0}, {x1, y1, z1}};
            s.branches = new float[0][][];

            return s;
        }

        dx /= len; dy /= len; dz /= len;

        /* any vector not parallel to the axis -> a sideways basis */
        float rx = Math.abs(dy) < 0.9F ? 0F : 1F, ry = Math.abs(dy) < 0.9F ? 1F : 0F, rz = 0F;
        float ux = dy * rz - dz * ry, uy = dz * rx - dx * rz, uz = dx * ry - dy * rx;
        float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);

        ux /= ul; uy /= ul; uz /= ul;

        float vx = dy * uz - dz * uy, vy = dz * ux - dx * uz, vz = dx * uy - dy * ux;

        /* roll around the axis, mirror */
        float roll = h(seed * 1.37F) * 6.2832F;
        float mir = h(seed * 2.71F + 5F) < 0.5F ? -1F : 1F;
        float cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);
        float Ux = ux * cr + vx * sr, Uy = uy * cr + vy * sr, Uz = uz * cr + vz * sr;
        float Vx = -ux * sr + vx * cr, Vy = -uy * sr + vy * cr, Vz = -uz * sr + vz * cr;
        float k = len * amp * 2.2F;      /* the model's kinks are gentle: stretched so they read at a distance */

        int n = MAIN.length;
        float[][] knots = new float[n][3];

        for (int i = 0; i < n; i++)
        {
            float t = MAIN[i][0], u = MAIN[i][1] * mir, v = MAIN[i][2];

            knots[i][0] = x0 + dx * len * t + (Ux * u + Vx * v) * k;
            knots[i][1] = y0 + dy * len * t + (Uy * u + Vy * v) * k;
            knots[i][2] = z0 + dz * len * t + (Uz * u + Vz * v) * k;
        }

        /* subdivide + crackle (none at the two ends) */
        int m = (n - 1) * (sub + 1) + 1;

        s.main = new float[m][3];

        for (int i = 0; i < m; i++)
        {
            float f = (float) i / (sub + 1);
            int a = Math.min(n - 2, (int) f);
            float q = f - a;
            float env = (float) Math.sin(Math.PI * i / (m - 1));
            float j = len * crackle * env;

            for (int c = 0; c < 3; c++)
            {
                float p = knots[a][c] + (knots[a + 1][c] - knots[a][c]) * q;
                float off = (h(i * 1.9F + c * 7.3F + seed) - 0.5F) * 2F * j;

                s.main[i][c] = p + off;
            }
        }

        s.branches = new float[BR.length][][];

        for (int b = 0; b < BR.length; b++)
        {
            float[][] pts = new float[BR[b].length + 1][3];

            pts[0] = knots[BR_AT[b]].clone();

            for (int i = 0; i < BR[b].length; i++)
            {
                float t = BR[b][i][0], u = BR[b][i][1] * mir, v = BR[b][i][2];

                pts[i + 1][0] = x0 + dx * len * t + (Ux * u + Vx * v) * k * 1.6F;
                pts[i + 1][1] = y0 + dy * len * t + (Uy * u + Vy * v) * k * 1.6F;
                pts[i + 1][2] = z0 + dz * len * t + (Uz * u + Vz * v) * k * 1.6F;
            }

            s.branches[b] = pts;
        }

        return s;
    }
}
