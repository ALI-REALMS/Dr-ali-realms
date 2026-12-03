package com.alirealms.impactfx.client;

/**
 * Rift types 11 and 12: flat "magic array" effects drawn on the ground.
 *  11 = rune circle + light pillars + expanding dome shield
 *  12 = crimson square rune + gold eye + spiky mandala + orbiting glyph discs + starburst finale
 * Colours: core = bright centre, edge = outer tint, void = the dark parts.
 */
final class ArrayFx
{
    private static final float TAU = 6.2831855F;

    private ArrayFx() {}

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

    /** fade in over fi, fade out over fo, inside [s, e] */
    private static float win(float p, float s, float e, float fi, float fo)
    {
        return c01((p - s) / Math.max(0.0001F, fi)) * (1F - c01((p - (e - fo)) / Math.max(0.0001F, fo)));
    }

    /* ------------------------------------------------------------ primitives */

    /** flat feathered strip on the ground plane */
    private static void strip(float y, float x0, float z0, float x1, float z1, float w0, float w1, float t, float a0, float a1)
    {
        float dx = x1 - x0, dz = z1 - z0;
        float l = (float) Math.sqrt(dx * dx + dz * dz);

        if (l < 1e-5F)
        {
            return;
        }

        float nx = -dz / l, nz = dx / l;
        float[] off = {-1F, 0F, 1F};
        float[] fa = {0F, 1F, 0F};

        for (int k = 0; k < 2; k++)
        {
            PowerRenderer.vert(x0 + nx * w0 * off[k], y, z0 + nz * w0 * off[k], t, a0 * fa[k]);
            PowerRenderer.vert(x0 + nx * w0 * off[k + 1], y, z0 + nz * w0 * off[k + 1], t, a0 * fa[k + 1]);
            PowerRenderer.vert(x1 + nx * w1 * off[k + 1], y, z1 + nz * w1 * off[k + 1], t, a1 * fa[k + 1]);
            PowerRenderer.vert(x1 + nx * w1 * off[k], y, z1 + nz * w1 * off[k], t, a1 * fa[k]);
        }
    }

    private static void ringFlat(float cx, float y, float cz, float r, float w, float t, float a)
    {
        if (a <= 0.01F || r <= 0.01F)
        {
            return;
        }

        int n = Math.max(24, Math.min(96, (int) (r * 14F)));

        for (int i = 0; i < n; i++)
        {
            float a0 = i * TAU / n, a1 = (i + 1) * TAU / n;

            strip(y, cx + (float) Math.cos(a0) * r, cz + (float) Math.sin(a0) * r, cx + (float) Math.cos(a1) * r, cz + (float) Math.sin(a1) * r, w, w, t, a, a);
        }
    }

    /** regular polygon outline (n sides) */
    private static void polyFlat(float cx, float y, float cz, float r, int n, float rot, float w, float t, float a)
    {
        for (int i = 0; i < n; i++)
        {
            float a0 = rot + i * TAU / n, a1 = rot + (i + 1) * TAU / n;

            strip(y, cx + (float) Math.cos(a0) * r, cz + (float) Math.sin(a0) * r, cx + (float) Math.cos(a1) * r, cz + (float) Math.sin(a1) * r, w, w, t, a, a);
        }
    }

    /** star polygon {n/k} outline */
    private static void starFlat(float cx, float y, float cz, float r, int n, int k, float rot, float w, float t, float a)
    {
        for (int i = 0; i < n; i++)
        {
            float a0 = rot + i * TAU / n, a1 = rot + (i + k) * TAU / n;

            strip(y, cx + (float) Math.cos(a0) * r, cz + (float) Math.sin(a0) * r, cx + (float) Math.cos(a1) * r, cz + (float) Math.sin(a1) * r, w, w, t, a, a);
        }
    }

    /** one rune-like glyph: 3 short bars with random orientation inside a cell */
    private static void glyph(float cx, float y, float cz, float ang, float size, float w, float t, float a, float seed)
    {
        float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);

        for (int k = 0; k < 3; k++)
        {
            float u0 = (h(seed + k * 3.1F) - 0.5F) * 2F, v0 = (h(seed + k * 5.3F) - 0.5F) * 2F;
            float u1 = (h(seed + k * 7.7F + 1F) - 0.5F) * 2F, v1 = (h(seed + k * 9.1F + 2F) - 0.5F) * 2F;

            if (k == 0)
            {
                u0 = -1F; u1 = 1F; v0 = v1 = 0F;
            }

            strip(y, cx + (ca * u0 - sa * v0) * size, cz + (sa * u0 + ca * v0) * size, cx + (ca * u1 - sa * v1) * size, cz + (sa * u1 + ca * v1) * size, w, w, t, a, a);
        }
    }

    private static void vv(boolean dark, float x, float y, float z, float t, float a)
    {
        if (dark)
        {
            Gfx.v(PowerRenderer.m, x, y, z, RiftRenderer.vr, RiftRenderer.vg, RiftRenderer.vb, a);
        }
        else
        {
            PowerRenderer.vert(x, y, z, t, a);
        }
    }

    /** filled ellipse on the ground, centre alpha ac, edge alpha ae */
    private static void fillEllipse(float cx, float y, float cz, float a, float b, float rot, boolean dark, float t0, float t1, float ac, float ae)
    {
        int n = 16;
        float cr = (float) Math.cos(rot), sr = (float) Math.sin(rot);

        for (int i = 0; i < n; i++)
        {
            float a0 = i * TAU / n, a1 = (i + 1) * TAU / n;
            float u0 = (float) Math.cos(a0) * a, v0 = (float) Math.sin(a0) * b, u1 = (float) Math.cos(a1) * a, v1 = (float) Math.sin(a1) * b;

            vv(dark, cx, y, cz, t0, ac);
            vv(dark, cx + cr * u0 - sr * v0, y, cz + sr * u0 + cr * v0, t1, ae);
            vv(dark, cx + cr * u1 - sr * v1, y, cz + sr * u1 + cr * v1, t1, ae);
            vv(dark, cx, y, cz, t0, ac);
        }
    }

    /** camera-facing circle outline made of ribbons */
    private static void camCircle(float cx, float cy, float cz, float r, float w, float t, float a)
    {
        int n = 32;
        float px = 0, py = 0, pz = 0;

        for (int i = 0; i <= n; i++)
        {
            float an = i * TAU / n, c = (float) Math.cos(an) * r, s = (float) Math.sin(an) * r;
            float x = cx + PowerRenderer.camRight.x * c + PowerRenderer.camUp.x * s;
            float yy = cy + PowerRenderer.camRight.y * c + PowerRenderer.camUp.y * s;
            float z = cz + PowerRenderer.camRight.z * c + PowerRenderer.camUp.z * s;

            if (i > 0)
            {
                RiftRenderer.ribbonG(px, py, pz, x, yy, z, w, w, t, t, a, a);
            }

            px = x; py = yy; pz = z;
        }
    }

    /* ------------------------------------------------------------ type 11 */

    /** rune circle, light pillars, dark orb, orbiting loops, flash and an expanding dome shield */
    static void rune(float x, float gy, float z, float p, float time, float L, float W, int sparks, int seed)
    {
        float vis = c01(p / 0.05F) * (1F - c01((p - 0.86F) / 0.14F));

        if (vis <= 0.01F)
        {
            return;
        }

        float rot = time * 0.55F;
        float R = W * ease(p / 0.18F);
        float cyc = gy + L * 0.32F;

        /* ---- ground circle ---- */
        Gfx.blendAdd();
        Gfx.begin();

        RiftRenderer.glowDisc(x, gy, z, R * 1.15F, 0.32F * vis);
        ringFlat(x, gy, z, R, W * 0.012F, 0.1F, 0.95F * vis);
        ringFlat(x, gy, z, R * 0.93F, W * 0.006F, 0.2F, 0.7F * vis);
        ringFlat(x, gy, z, R * 0.66F, W * 0.01F, 0.1F, 0.85F * vis);
        ringFlat(x, gy, z, R * 0.42F, W * 0.008F, 0.25F, 0.8F * vis);
        ringFlat(x, gy, z, R * 0.2F, W * 0.006F, 0.3F, 0.7F * vis);

        starFlat(x, gy, z, R * 0.66F, 6, 2, -rot * 0.7F, W * 0.006F, 0.15F, 0.8F * vis);
        polyFlat(x, gy, z, R * 0.42F, 4, rot, W * 0.006F, 0.2F, 0.7F * vis);

        for (int i = 0; i < 16; i++)
        {
            float an = i * TAU / 16 + rot * 0.25F;
            float c = (float) Math.cos(an), s = (float) Math.sin(an);

            strip(gy, x + c * R * 0.42F, z + s * R * 0.42F, x + c * R * 0.93F, z + s * R * 0.93F, W * 0.004F, W * 0.004F, 0.3F, 0.55F * vis, 0.55F * vis);
        }

        int glyphs = 30;

        for (int i = 0; i < glyphs; i++)
        {
            float an = i * TAU / glyphs - rot * 0.4F;
            float rr = R * 0.965F;

            glyph(x + (float) Math.cos(an) * rr, gy, z + (float) Math.sin(an) * rr, an, R * 0.022F, W * 0.004F, 0.2F, 0.75F * vis, seed + i * 1.7F);
        }

        for (int i = 0; i < 8; i++)
        {
            float an = i * TAU / 8 + rot * 0.6F;
            float rr = R * 0.54F;

            glyph(x + (float) Math.cos(an) * rr, gy, z + (float) Math.sin(an) * rr, an + 1.5F, R * 0.03F, W * 0.004F, 0.3F, 0.8F * vis, seed + 91F + i * 2.3F);
        }

        Gfx.end();

        /* ---- dark orb ---- */
        float orbIn = ease((p - 0.1F) / 0.2F);
        float orbR = W * 0.08F * orbIn * (1F + 0.05F * (float) Math.sin(time * 5F));

        if (orbR > 0.02F)
        {
            Gfx.blendNormal();
            Gfx.begin();

            int n = 20;

            for (int i = 0; i < n; i++)
            {
                float a0 = i * TAU / n, a1 = (i + 1) * TAU / n;
                float[] pt = new float[6];

                pt[0] = (float) Math.cos(a0) * orbR; pt[1] = (float) Math.sin(a0) * orbR;
                pt[2] = (float) Math.cos(a1) * orbR; pt[3] = (float) Math.sin(a1) * orbR;

                Gfx.v(PowerRenderer.m, x, cyc, z, RiftRenderer.vr, RiftRenderer.vg, RiftRenderer.vb, 0.95F * vis);
                Gfx.v(PowerRenderer.m, x + PowerRenderer.camRight.x * pt[0] + PowerRenderer.camUp.x * pt[1], cyc + PowerRenderer.camRight.y * pt[0] + PowerRenderer.camUp.y * pt[1],
                    z + PowerRenderer.camRight.z * pt[0] + PowerRenderer.camUp.z * pt[1], RiftRenderer.vr, RiftRenderer.vg, RiftRenderer.vb, 0.95F * vis);
                Gfx.v(PowerRenderer.m, x + PowerRenderer.camRight.x * pt[2] + PowerRenderer.camUp.x * pt[3], cyc + PowerRenderer.camRight.y * pt[2] + PowerRenderer.camUp.y * pt[3],
                    z + PowerRenderer.camRight.z * pt[2] + PowerRenderer.camUp.z * pt[3], RiftRenderer.vr, RiftRenderer.vg, RiftRenderer.vb, 0.95F * vis);
                Gfx.v(PowerRenderer.m, x, cyc, z, RiftRenderer.vr, RiftRenderer.vg, RiftRenderer.vb, 0.95F * vis);
            }

            Gfx.end();
            Gfx.blendAdd();
        }

        /* ---- additive: orb rim, pillars, orbiting loops, flash, dome ---- */
        Gfx.begin();

        if (orbR > 0.02F)
        {
            camCircle(x, cyc, z, orbR, W * 0.012F, 0.5F, 0.9F * vis);
            PowerRenderer.glow(x, cyc, z, orbR * 2.4F, 0.7F, 0.45F * vis);
        }

        float rise = ease((p - 0.2F) / 0.22F);
        float pv = vis * win(p, 0.2F, 0.9F, 0.06F, 0.2F);

        if (rise > 0.01F)
        {
            for (int k = 0; k < 8; k++)
            {
                float an = k * TAU / 8 + rot * 0.15F;
                float rr = R * 0.8F;
                float hh = L * (1.4F + 1.2F * h(k * 3.3F + seed)) * rise;
                float px = x + (float) Math.cos(an) * rr, pz = z + (float) Math.sin(an) * rr;

                RiftRenderer.ribbonG(px, gy, pz, px, gy + hh, pz, W * 0.16F, W * 0.14F, 0.15F, 0.9F, 0.32F * pv, 0.02F * pv);
                RiftRenderer.ribbonG(px, gy, pz, px, gy + hh * 0.9F, pz, W * 0.05F, W * 0.04F, 0F, 0.5F, 0.55F * pv, 0F);
                PowerRenderer.glow(px, gy + 0.05F, pz, W * 0.1F, 0.2F, 0.4F * pv);
            }

            RiftRenderer.ribbonG(x, gy, z, x, gy + L * 1.1F * rise, z, W * 0.08F, W * 0.05F, 0.1F, 0.8F, 0.5F * pv, 0F);
        }

        float lv = vis * win(p, 0.18F, 0.88F, 0.08F, 0.12F);

        if (lv > 0.01F)
        {
            for (int k = 0; k < 3; k++)
            {
                float tilt = 0.4F + k * 0.6F;
                float spin = rot * (1.2F + k * 0.5F) * (k % 2 == 0 ? 1F : -1F);
                float rr = W * (0.55F + 0.15F * k);
                int n = 40;
                float px = 0, py = 0, pz = 0;

                for (int i = 0; i <= n; i++)
                {
                    float an = i * TAU / n;
                    float jx = (h(i * 1.7F + k * 11F + seed + (float) Math.floor(time * 12F)) - 0.5F) * W * 0.02F;
                    float u = (float) Math.cos(an) * rr, v = (float) Math.sin(an) * rr;
                    float yy = v * (float) Math.sin(tilt) + jx, zz = v * (float) Math.cos(tilt);
                    float cs = (float) Math.cos(spin), sn = (float) Math.sin(spin);
                    float qx = x + u * cs - zz * sn, qz = z + u * sn + zz * cs, qy = cyc + yy;

                    if (i > 0)
                    {
                        RiftRenderer.ribbonG(px, py, pz, qx, qy, qz, W * 0.012F, W * 0.012F, 0.3F, 0.3F, 0.8F * lv, 0.8F * lv);
                    }

                    px = qx; py = qy; pz = qz;
                }
            }

            int sp = Math.max(0, Math.min(60, sparks));

            for (int i = 0; i < sp; i++)
            {
                float tw = (float) Math.sin(time * (3F + h(i * 2.2F) * 5F) + i * 1.9F) * 0.5F + 0.5F;
                float an = h(i * 4.1F + seed) * TAU + rot * (0.3F + h(i) * 0.6F);
                float rr = W * (0.15F + 0.75F * h(i * 6.7F + seed));
                float hy = gy + L * 0.9F * h(i * 8.3F + seed);

                PowerRenderer.glow(x + (float) Math.cos(an) * rr, hy, z + (float) Math.sin(an) * rr, W * 0.025F, 0.1F, 0.9F * tw * lv);
            }
        }

        float fl = (float) Math.exp(-Math.pow((p - 0.5F) / 0.07F, 2));

        if (fl > 0.02F)
        {
            PowerRenderer.glow(x, cyc + L * 0.3F, z, W * 2.2F, 0.1F, 1.6F * fl);
            RiftRenderer.glowDisc(x, gy + 0.02F, z, W * 1.2F, 0.8F * fl);
        }

        /* dome */
        float dp = ease((p - 0.42F) / 0.26F);

        if (dp > 0.01F)
        {
            float Rd = W * 1.0F * dp;
            float Hd = Rd * 1.0F;
            float dv = vis * (1F + (1F - dp) * 1.5F);
            int lats = 10, lons = 36;

            for (int s = 0; s < 2; s++)
            {
                float sc = s == 0 ? 1F : 0.58F;
                float aMul = s == 0 ? 1F : 0.7F;

                for (int i = 0; i < lats; i++)
                {
                    float l0 = i * 1.5708F / lats, l1 = (i + 1) * 1.5708F / lats;
                    float a0 = 0.04F + 0.4F * (float) Math.pow(1F - l0 / 1.5708F, 3), a1 = 0.04F + 0.4F * (float) Math.pow(1F - l1 / 1.5708F, 3);

                    for (int j = 0; j < lons; j++)
                    {
                        float p0 = j * TAU / lons, p1 = (j + 1) * TAU / lons;

                        for (int q = 0; q < 4; q++)
                        {
                            float la = (q == 0 || q == 3) ? l0 : l1;
                            float pa = (q < 2) ? p0 : p1;
                            float al = (q == 0 || q == 3) ? a0 : a1;

                            PowerRenderer.vert(x + (float) Math.cos(pa) * (float) Math.cos(la) * Rd * sc, gy + (float) Math.sin(la) * Hd * sc,
                                z + (float) Math.sin(pa) * (float) Math.cos(la) * Rd * sc, la / 1.5708F * 0.9F, al * dv * aMul * 1.1F);
                        }
                    }
                }
            }

            for (int j = 0; j < 12; j++)
            {
                float pa = j * TAU / 12 + rot * 0.1F;
                float px = 0, py = 0, pz = 0;

                for (int i = 0; i <= 10; i++)
                {
                    float la = i * 1.5708F / 10;
                    float qx = x + (float) Math.cos(pa) * (float) Math.cos(la) * Rd, qy = gy + (float) Math.sin(la) * Hd, qz = z + (float) Math.sin(pa) * (float) Math.cos(la) * Rd;

                    if (i > 0)
                    {
                        RiftRenderer.ribbonG(px, py, pz, qx, qy, qz, W * 0.006F, W * 0.006F, 0.5F, 0.8F, 0.28F * dv, 0.1F * dv);
                    }

                    px = qx; py = qy; pz = qz;
                }
            }

            ringFlat(x, gy + 0.03F, z, Rd, W * 0.02F, 0.05F, 0.9F * dv);
            ringFlat(x, gy + 0.03F, z, Rd * 0.9F, W * 0.008F, 0.3F, 0.5F * dv);
        }

        Gfx.end();
    }

    /* ------------------------------------------------------------ type 12 */

    private static void ellipseOutline(float cx, float y, float cz, float a, float b, float rot, float w, float t, float al)
    {
        int n = 20;
        float cr = (float) Math.cos(rot), sr = (float) Math.sin(rot);
        float px = 0, pz = 0;

        for (int i = 0; i <= n; i++)
        {
            float an = i * TAU / n, u = (float) Math.cos(an) * a, v = (float) Math.sin(an) * b;
            float qx = cx + cr * u - sr * v, qz = cz + sr * u + cr * v;

            if (i > 0)
            {
                strip(y, px, pz, qx, qz, w, w, t, al, al);
            }

            px = qx; pz = qz;
        }
    }

    private static void filledSquare(float cx, float y, float cz, float half, float rot, float t, float a)
    {
        float c = (float) Math.cos(rot), s = (float) Math.sin(rot);
        float[] u = {-1F, 1F, 1F, -1F}, v = {-1F, -1F, 1F, 1F};

        for (int k = 0; k < 4; k++)
        {
            PowerRenderer.vert(cx + (c * u[k] - s * v[k]) * half, y, cz + (s * u[k] + c * v[k]) * half, t, a);
        }
    }

    /** crimson square rune that grows into a gold eye, mandala, glyph rings and a starburst finale */
    static void eye(float x, float gy, float z, float p, float time, float L, float W, int sparks, int seed)
    {
        float vis = c01(p / 0.03F) * (1F - c01((p - 0.9F) / 0.1F));

        if (vis <= 0.01F)
        {
            return;
        }

        float R = W * (0.35F + 0.65F * ease((p - 0.12F) / 0.4F));            /* mandala radius */
        float S = W * (0.012F + 0.13F * ease((p - 0.02F) / 0.28F));          /* half size of the red square */
        float rot = 0.6F + time * 0.18F;
        float ev = vis * (1F - c01((p - 0.78F) / 0.12F) * 0.8F);             /* array dims when the burst fires */
        float md = c01((p - 0.14F) / 0.1F) * ev;                              /* mandala visibility */

        /* ---- black mandala: disc, spiky tendrils, dark dots (normal blending) ---- */
        if (md > 0.01F)
        {
            Gfx.blendNormal();
            Gfx.begin();

            float a = RiftRenderer.voidAlpha * md;
            float vr = RiftRenderer.vr, vg = RiftRenderer.vg, vb = RiftRenderer.vb;
            int segs = 72;

            for (int i = 0; i < segs; i++)
            {
                float a0 = i * TAU / segs, a1 = (i + 1) * TAU / segs;
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                float r0 = R * (0.9F + 0.08F * (float) Math.sin(a0 * 9F + time)), r1 = R * (0.9F + 0.08F * (float) Math.sin(a1 * 9F + time));

                Gfx.v(PowerRenderer.m, x, gy + 0.01F, z, vr, vg, vb, a);
                Gfx.v(PowerRenderer.m, x + c0 * r0, gy + 0.01F, z + s0 * r0, vr, vg, vb, a);
                Gfx.v(PowerRenderer.m, x + c1 * r1, gy + 0.01F, z + s1 * r1, vr, vg, vb, a);
                Gfx.v(PowerRenderer.m, x, gy + 0.01F, z, vr, vg, vb, a);
            }

            int spikes = 40;

            for (int i = 0; i < spikes; i++)
            {
                float an = i * TAU / spikes + rot * 0.15F;
                float tip = R * (1.0F + 0.2F * h(i * 3.1F + seed));
                float wd = TAU / spikes * 0.5F;
                float bend = (h(i * 5.9F + seed) - 0.5F) * 0.25F;

                Gfx.v(PowerRenderer.m, x + (float) Math.cos(an - wd) * R * 0.85F, gy + 0.01F, z + (float) Math.sin(an - wd) * R * 0.85F, vr, vg, vb, a);
                Gfx.v(PowerRenderer.m, x + (float) Math.cos(an + wd) * R * 0.85F, gy + 0.01F, z + (float) Math.sin(an + wd) * R * 0.85F, vr, vg, vb, a);
                Gfx.v(PowerRenderer.m, x + (float) Math.cos(an + bend) * tip, gy + 0.01F, z + (float) Math.sin(an + bend) * tip, vr, vg, vb, a * 0.9F);
                Gfx.v(PowerRenderer.m, x + (float) Math.cos(an + bend) * tip, gy + 0.01F, z + (float) Math.sin(an + bend) * tip, vr, vg, vb, a * 0.9F);
            }

            Gfx.end();
            Gfx.blendAdd();
        }

        Gfx.begin();

        /* ---- orange cells + thin dark-red web ---- */
        if (md > 0.01F)
        {
            float[] rr = {0.46F, 0.64F, 0.8F};
            int[] cn = {9, 14, 20};

            for (int k = 0; k < 3; k++)
            {
                for (int i = 0; i < cn[k]; i++)
                {
                    float an = i * TAU / cn[k] + rot * (k % 2 == 0 ? 0.25F : -0.2F) + k;
                    float fl = 0.75F + 0.25F * (float) Math.sin(time * 3F + i * 1.7F + k);
                    float cs = R * (0.15F - k * 0.015F);

                    fillEllipse(x + (float) Math.cos(an) * R * rr[k], gy + 0.03F, z + (float) Math.sin(an) * R * rr[k], cs * 1.1F, cs * 0.85F, an, false, 0.75F, 0.95F, 0.34F * md * fl, 0.12F * md * fl);
                }
            }

            ringFlat(x, gy + 0.04F, z, R * 0.9F, R * 0.006F, 0.9F, 0.5F * md);
        }

        /* ---- red square rune with glowing frame, halo and gold eye ---- */
        float sv = ev * c01(p / 0.04F);

        RiftRenderer.glowDisc(x, gy + 0.05F, z, S * (3.2F - 1.6F * c01((p - 0.2F) / 0.2F)), (0.9F - 0.45F * c01((p - 0.2F) / 0.2F)) * sv);
        filledSquare(x, gy + 0.05F, z, S, rot, 0.85F, 0.4F * sv);
        polyFlat(x, gy + 0.06F, z, S * 1.414F, 4, 0.7854F + rot, S * 0.16F, 0.9F, 1F * sv);
        polyFlat(x, gy + 0.06F, z, S * 1.414F * 0.55F, 4, 0.7854F + rot, S * 0.05F, 0.8F, 0.85F * sv * c01((p - 0.1F) / 0.1F));
        polyFlat(x, gy + 0.06F, z, S * 1.414F * 0.78F, 4, 0.7854F + rot, S * 0.03F, 0.5F, 0.5F * sv * c01((p - 0.1F) / 0.1F));

        float ey = c01((p - 0.1F) / 0.1F) * ev;

        if (ey > 0.01F)
        {
            fillEllipse(x, gy + 0.07F, z, S * 0.3F, S * 0.3F, 0F, false, 0F, 0.2F, 1F * ey, 0.9F * ey);
            ellipseOutline(x, gy + 0.075F, z, S * 0.3F, S * 0.3F, 0F, S * 0.03F, 0.05F, ey);
            strip(gy + 0.08F, x - S * 0.14F * (float) Math.cos(rot), z - S * 0.14F * (float) Math.sin(rot), x + S * 0.14F * (float) Math.cos(rot), z + S * 0.14F * (float) Math.sin(rot), S * 0.04F, S * 0.04F, 1F, 0.6F * ey, 0.6F * ey);
            RiftRenderer.glowDisc(x, gy + 0.08F, z, S * 0.9F, 0.5F * ey);
        }

        /* ---- two rings of gold glyph discs (elongated ellipses, outline + hatching) ---- */
        float gv = c01((p - 0.34F) / 0.1F) * (1F - c01((p - 0.78F) / 0.12F * 1F) * 0.8F) * vis;

        if (gv > 0.01F)
        {
            float[] rad = {0.62F, 1.0F, 1.32F};
            int[] cnt = {7, 12, 16};
            float[] la = {0.05F, 0.085F, 0.08F};
            float ex = ease((p - 0.4F) / 0.25F);

            for (int ringNo = 0; ringNo < 3; ringNo++)
            {
                float rr = R * rad[ringNo] * (ringNo == 0 ? 1F : 0.55F + 0.45F * ex);
                float dir = ringNo == 1 ? -1F : 1F;
                float ea = R * la[ringNo], eb = ea * 0.42F;

                for (int i = 0; i < cnt[ringNo]; i++)
                {
                    float an = i * TAU / cnt[ringNo] + dir * time * 0.4F + ringNo;
                    float cx = x + (float) Math.cos(an) * rr, cz = z + (float) Math.sin(an) * rr;
                    float ro = an + 1.5708F + (h(i * 3.7F + ringNo * 9F + seed) - 0.5F) * 1.2F;

                    fillEllipse(cx, gy + 0.09F, cz, ea, eb, ro, false, 0.15F, 0.3F, 0.3F * gv, 0.12F * gv);
                    ellipseOutline(cx, gy + 0.1F, cz, ea, eb, ro, ea * 0.035F, 0.12F, 0.95F * gv);
                    ellipseOutline(cx, gy + 0.1F, cz, ea * 0.72F, eb * 0.6F, ro, ea * 0.02F, 0.2F, 0.6F * gv);

                    for (int k = -2; k <= 2; k++)
                    {
                        float ux = k * ea * 0.3F, cr = (float) Math.cos(ro), sr = (float) Math.sin(ro);
                        float hw = eb * (float) Math.sqrt(Math.max(0F, 1F - (k * 0.3F) * (k * 0.3F)));

                        strip(gy + 0.1F, cx + cr * ux + sr * hw * 0.7F, cz + sr * ux - cr * hw * 0.7F, cx + cr * ux - sr * hw * 0.7F, cz + sr * ux + cr * hw * 0.7F, ea * 0.015F, ea * 0.015F, 0.2F, 0.5F * gv, 0.5F * gv);
                    }
                }
            }
        }

        /* ---- starburst finale ---- */
        float bp = c01((p - 0.78F) / 0.07F) * (1F - c01((p - 0.9F) / 0.1F));

        if (bp > 0.01F)
        {
            int rays = 36;
            float big = W * (0.7F + 0.9F * ease((p - 0.78F) / 0.12F));

            for (int i = 0; i < rays; i++)
            {
                float an = i * TAU / rays + 0.08F * h(i + seed);
                float len = big * (i % 2 == 0 ? 1F : 0.5F) * (0.75F + 0.5F * h(i * 3.7F + seed));
                float c = (float) Math.cos(an), s = (float) Math.sin(an);

                strip(gy + 0.12F, x + c * S * 0.3F, z + s * S * 0.3F, x + c * len, z + s * len, W * 0.035F, W * 0.003F, 0.05F, 1F * bp, 0F);
            }

            RiftRenderer.glowDisc(x, gy + 0.12F, z, big * 0.75F, 1F * bp);
            PowerRenderer.glow(x, gy + 0.15F, z, big * 0.9F, 0.1F, 1.2F * bp);

            int sp = Math.max(0, Math.min(80, sparks));

            for (int i = 0; i < sp; i++)
            {
                float an = h(i * 5.1F + seed) * TAU;
                float rr = big * (0.2F + 0.9F * h(i * 7.9F + seed)) * ease((p - 0.78F) / 0.12F);

                PowerRenderer.glow(x + (float) Math.cos(an) * rr, gy + 0.15F + L * 0.2F * h(i * 2.3F), z + (float) Math.sin(an) * rr, W * 0.025F, 0.05F, 0.9F * bp);
            }
        }

        Gfx.end();
    }
}
