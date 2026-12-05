package com.alirealms.impactfx.client;

import org.joml.Matrix4f;

/**
 * Power FX type 7 "Matrix void": the ground cracks and shatters into green shards, the whole world turns black,
 * then green digital rain (falling glyph columns) fills the void, and finally the world comes back.
 */
final class MatrixFx
{
    private static final float TAU = 6.2831855F;

    private MatrixFx() {}

    private static float h(float x)
    {
        return PowerRenderer.hash(x);
    }

    private static float c01(float v)
    {
        return Math.max(0F, Math.min(1F, v));
    }

    private static float ease(float v)
    {
        v = c01(v);

        return v * v * (3F - 2F * v);
    }

    /** how black the void is at progress p (0..1), the same value the sky box uses */
    static float voidAlpha(float p, float gain)
    {
        float black = ease((p - 0.3F) / 0.16F) * (1F - ease((p - 0.9F) / 0.1F));

        return 0.985F * black * Math.max(c01(gain), 0.6F);
    }

    /**
     * @param base   un-transformed world matrix (the black sky box must stay centred on the camera)
     * @param radius crack / shard radius
     * @param height rain height
     */
    static void run(Matrix4f base, float x, float gy, float z, float p, float time, float radius, float height, int count, int seed, float gain,
                    Matrix4f view, boolean actor, float actorH, float bodyW, int coreRgb, int edgeRgb)
    {
        float R = Math.max(1F, radius);
        float H = Math.max(4F, height);
        float amt = c01(gain);

        /* ---- 1. black void around the camera (normal blending, no depth) ---- */
        float black = ease((p - 0.3F) / 0.16F) * (1F - ease((p - 0.9F) / 0.1F));

        if (actor && black > 0.05F)
        {
            /* the character stays visible: solid silhouette in the edge colour on top of the black world */
            ImpactRenderer.addAura(view, x, gy, z, actorH, coreRgb, edgeRgb, black, time, 1F, 0F, 1F, seed, bodyW, 1F);
        }

        if (black > 0.01F)
        {
            Matrix4f keep = PowerRenderer.m;

            PowerRenderer.m = base;
            Gfx.depth(false);
            Gfx.blendNormal();
            Gfx.begin();

            float s = 45F, a = 0.985F * black * Math.max(amt, 0.6F);
            float[][] f = {
                {-s, -s, -s, s, -s, -s, s, s, -s, -s, s, -s}, {-s, -s, s, s, -s, s, s, s, s, -s, s, s},
                {-s, -s, -s, -s, s, -s, -s, s, s, -s, -s, s}, {s, -s, -s, s, s, -s, s, s, s, s, -s, s},
                {-s, -s, -s, s, -s, -s, s, -s, s, -s, -s, s}, {-s, s, -s, s, s, -s, s, s, s, -s, s, s}
            };

            for (float[] q : f)
            {
                for (int k = 0; k < 4; k++)
                {
                    Gfx.v(PowerRenderer.m, q[k * 3], q[k * 3 + 1], q[k * 3 + 2], 0F, 0.012F, 0F, a);
                }
            }

            Gfx.end();
            Gfx.blendAdd();
            PowerRenderer.m = keep;
        }

        Gfx.depth(true);

        /* ---- 2. cracks + shards on the ground ---- */
        float grow = ease(p / 0.26F);
        float cv = 1F - ease((p - 0.34F) / 0.12F);

        if (cv > 0.01F)
        {
            int mains = 9;

            /* dark void inside the cracks */
            Gfx.blendNormal();
            Gfx.begin();
            cracks(x, gy, z, R, grow, seed, mains, R * 0.04F, true, cv * 0.97F);
            Gfx.end();

            Gfx.blendAdd();
            Gfx.begin();
            cracks(x, gy, z, R, grow, seed, mains, R * 0.014F, false, cv);

            /* shards */
            int shards = 60;

            for (int k = 0; k < shards; k++)
            {
                float an = h(k * 3.7F + seed) * TAU;
                float d = (float) Math.sqrt(h(k * 5.3F + seed)) * R;
                float dn = d / R;
                float sz = R * (0.04F + 0.08F * h(k * 9.1F + seed));
                float app = c01((grow * 1.15F - dn) / 0.25F);
                float t = ease((p - 0.2F - dn * 0.14F) / 0.18F);
                float al = app * (1F - t) * cv;

                if (al <= 0.01F)
                {
                    continue;
                }

                float cx = x + (float) Math.cos(an) * d, cz = z + (float) Math.sin(an) * d, cy = gy + 0.03F - t * 2.4F;
                float rot = h(k * 2.1F + seed) * TAU + t * 1.5F;
                float[] px = new float[3], pz = new float[3];

                for (int i = 0; i < 3; i++)
                {
                    float ai = rot + i * TAU / 3F + (h(k * 7F + i) - 0.5F) * 0.8F;
                    float rr = sz * (0.6F + 0.6F * h(k * 11F + i * 3F));

                    px[i] = cx + (float) Math.cos(ai) * rr;
                    pz[i] = cz + (float) Math.sin(ai) * rr;
                }

                for (int i = 0; i < 3; i++)
                {
                    PowerRenderer.vert(px[i], cy, pz[i], 0.8F, al * 0.16F);
                }

                PowerRenderer.vert(px[2], cy, pz[2], 0.8F, al * 0.16F);

                for (int i = 0; i < 3; i++)
                {
                    int j = (i + 1) % 3;

                    ArrayFx.strip(cy + 0.01F, px[i], pz[i], px[j], pz[j], R * 0.006F, R * 0.006F, 0.2F, al * 0.8F, al * 0.8F);
                }
            }

            Gfx.end();
        }

        /* ---- 3. digital rain ---- */
        float rain = ease((p - 0.34F) / 0.14F) * (1F - ease((p - 0.88F) / 0.1F));

        if (rain > 0.01F)
        {
            Gfx.blendAdd();
            Gfx.begin();

            int cols = Math.max(8, count * 3);
            int cells = 14;
            float spread = Math.max(R * 1.6F, 9F);

            for (int k = 0; k < cols; k++)
            {
                float an = h(k * 4.3F + seed) * TAU;
                float rr = (float) Math.sqrt(h(k * 6.1F + seed)) * spread * (k % 3 == 0 ? 2.2F : 1F);
                float cx = x + (float) Math.cos(an) * rr, cz = z + (float) Math.sin(an) * rr;
                float sp = (3F + 7F * h(k * 8.9F + seed)) * 1.0F;
                float size = (0.28F + 0.22F * h(k * 2.9F + seed)) * (1F + rr * 0.05F);
                float sc = size * 1.45F;
                float span = H + cells * sc;
                float head = H - ((time * sp + h(k * 1.9F + seed) * span) % span) + cells * sc * 0.5F;

                for (int i = 0; i < cells; i++)
                {
                    float cy = gy + head + i * sc;

                    if (cy < gy - 2F || cy > gy + H + 2F)
                    {
                        continue;
                    }

                    float camD = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
                    float near = c01((camD - 2.5F) / 4F);

                    if (near <= 0.01F)
                    {
                        continue;
                    }

                    float fade = (float) Math.pow(1F - (float) i / cells, 1.6F) * near;
                    float edge = c01((cy - gy + 2F) / 3F) * c01((gy + H + 2F - cy) / 3F);
                    float al = fade * rain * edge * (0.6F + 0.4F * h(k * 3.3F + i * 1.7F));
                    float fl = (float) Math.floor(time * (2F + h(i * 3.1F + k) * 4F) + h(k * 5F + i * 9F) * 9F);

                    glyph(cx, cy, cz, size, k * 37F + i * 5F + fl * 13.7F, i == 0 ? 0F : 0.75F, i == 0 ? 1F * rain * edge * near : al);
                }
            }

            Gfx.end();
        }

        Gfx.depth(true);
    }

    /** one random katakana-like glyph facing the camera */
    private static void glyph(float cx, float cy, float cz, float size, float seed, float t, float a)
    {
        if (a <= 0.01F)
        {
            return;
        }

        int bars = 3;
        float w = size * 0.07F;

        for (int k = 0; k < bars; k++)
        {
            int u0 = (int) (h(seed + k * 3.1F) * 3F) - 1, v0 = (int) (h(seed + k * 5.3F) * 3F) - 1;
            int u1 = u0, v1 = v0;

            if (h(seed + k * 7.7F) < 0.5F)
            {
                u1 = (int) (h(seed + k * 9.3F + 1F) * 3F) - 1;
            }
            else
            {
                v1 = (int) (h(seed + k * 9.3F + 2F) * 3F) - 1;
            }

            if (u1 == u0 && v1 == v0)
            {
                u1 = -u0 == 0 ? 1 : -u0;
            }

            bar(cx, cy, cz, u0 * size * 0.28F, v0 * size * 0.5F, u1 * size * 0.28F, v1 * size * 0.5F, w, t, a);
        }
    }

    private static void bar(float cx, float cy, float cz, float u0, float v0, float u1, float v1, float w, float t, float a)
    {
        float du = u1 - u0, dv = v1 - v0;
        float l = (float) Math.sqrt(du * du + dv * dv);

        if (l < 1e-5F)
        {
            return;
        }

        float nu = -dv / l * w, nv = du / l * w;
        float[] us = {u0 - nu, u0 + nu, u1 + nu, u1 - nu}, vs = {v0 - nv, v0 + nv, v1 + nv, v1 - nv};

        for (int i = 0; i < 4; i++)
        {
            PowerRenderer.vert(cx + PowerRenderer.camRight.x * us[i] + PowerRenderer.camUp.x * vs[i], cy + PowerRenderer.camRight.y * us[i] + PowerRenderer.camUp.y * vs[i],
                cz + PowerRenderer.camRight.z * us[i] + PowerRenderer.camUp.z * vs[i], t, a);
        }
    }

    /** branching cracks spreading from the centre; dark = black void strips, otherwise glowing green lines */
    private static void cracks(float x, float gy, float z, float R, float grow, int seed, int mains, float width, boolean dark, float alpha)
    {
        for (int m = 0; m < mains; m++)
        {
            float an = m * TAU / mains + (h(m * 3.3F + seed) - 0.5F) * 0.6F;

            crack(x, gy, z, an, R * (0.8F + 0.3F * h(m * 5.7F + seed)), grow, seed + m * 13, width, dark, alpha, 2);
        }
    }

    private static void crack(float x0, float gy, float z0, float an, float len, float grow, int seed, float width, boolean dark, float alpha, int depth)
    {
        int segs = 8;
        float px = x0, pz = z0;
        float reach = len * grow;
        float done = 0F;

        for (int i = 0; i < segs && done < reach; i++)
        {
            float sl = Math.min(len / segs, reach - done);
            float a2 = an + (h(seed + i * 2.3F) - 0.5F) * 0.9F;
            float nx = px + (float) Math.cos(a2) * sl, nz = pz + (float) Math.sin(a2) * sl;
            float w = width * (1F - 0.6F * i / segs) * (depth == 2 ? 1F : 0.6F);

            if (dark)
            {
                float[] pt = {px, pz, nx, nz};
                float dx = pt[2] - pt[0], dz = pt[3] - pt[1], l = (float) Math.sqrt(dx * dx + dz * dz);

                if (l > 1e-5F)
                {
                    float qx = -dz / l * w, qz = dx / l * w;

                    Gfx.v(PowerRenderer.m, px - qx, gy + 0.015F, pz - qz, 0F, 0.012F, 0F, alpha);
                    Gfx.v(PowerRenderer.m, px + qx, gy + 0.015F, pz + qz, 0F, 0.012F, 0F, alpha);
                    Gfx.v(PowerRenderer.m, nx + qx, gy + 0.015F, nz + qz, 0F, 0.012F, 0F, alpha);
                    Gfx.v(PowerRenderer.m, nx - qx, gy + 0.015F, nz - qz, 0F, 0.012F, 0F, alpha);
                }
            }
            else
            {
                ArrayFx.strip(gy + 0.025F, px, pz, nx, nz, w, w, 0.5F, alpha, alpha);
                ArrayFx.strip(gy + 0.03F, px, pz, nx, nz, w * 0.35F, w * 0.35F, 0F, alpha, alpha);
            }

            if (depth > 1 && i % 3 == 1)
            {
                crack(nx, gy, nz, a2 + (h(seed + i * 7.1F) < 0.5F ? 0.9F : -0.9F), len * 0.45F, Math.max(0F, (reach - done - sl) / (len * 0.45F)), seed * 3 + i, width, dark, alpha, depth - 1);
            }

            px = nx; pz = nz;
            done += sl;
        }
    }
}
