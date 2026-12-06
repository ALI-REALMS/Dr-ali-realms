// DEFAULTS radius=7 height=30 count=60 core=0xE8FFFF edge=0x40E8FF
package com.alirealms.impactfx.client;

/**
 * Silent Gate (God Wand inspired, procedural): the sky goes dark, a huge cyan rune circle opens overhead and a winged gate
 * appears in it; gold and green circles rise around, a dome of glowing feathers, then beams of light rain down.
 */
final class SilentGateFx
{
    private SilentGateFx() {}

    private static final float PI2 = 6.2831853F;

    private static float sm(float a, float b, float v)
    {
        return FxPrim.smooth(a, b, v);
    }

    /** a rune circle in the plane with normal n through c: rings, ticks, runes, optional star. */
    private static void rune(float cx, float cy, float cz, float nx, float ny, float nz, float R, float rot, float r, float g, float b, float a, int id)
    {
        if (a <= 0.003F)
        {
            return;
        }

        float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);

        nx /= nl; ny /= nl; nz /= nl;

        float ux, uy, uz;

        if (Math.abs(ny) < 0.9F)
        {
            ux = nz; uy = 0F; uz = -nx;
        }
        else
        {
            ux = 0F; uy = -nz; uz = ny;
        }

        float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);

        ux /= ul; uy /= ul; uz /= ul;

        float vx = ny * uz - nz * uy, vy = nz * ux - nx * uz, vz = nx * uy - ny * ux;
        float w = Math.max(0.03F, R * 0.012F);

        FxPrim.ringC(cx, cy, cz, nx, ny, nz, R * 0.98F, R, r, g, b, 0F, a, 64);
        FxPrim.ringC(cx, cy, cz, nx, ny, nz, R, R * 1.02F, r, g, b, a, 0F, 64);
        FxPrim.ringC(cx, cy, cz, nx, ny, nz, R * 0.86F, R * 0.875F, r, g, b, a * 0.8F, a * 0.8F, 64);
        FxPrim.ringC(cx, cy, cz, nx, ny, nz, R * 0.62F, R * 0.635F, r, g, b, a * 0.8F, a * 0.8F, 56);
        FxPrim.ringC(cx, cy, cz, nx, ny, nz, R * 0.33F, R * 0.345F, r, g, b, a * 0.8F, a * 0.8F, 40);

        /* runes between the two outer rings */
        for (int i = 0; i < 40; i++)
        {
            float an = rot + i * PI2 / 40F;
            float rr = R * 0.93F;
            float c = (float) Math.cos(an), s = (float) Math.sin(an);
            float px = cx + (ux * c + vx * s) * rr, py = cy + (uy * c + vy * s) * rr, pz = cz + (uz * c + vz * s) * rr;
            float oa = FxPrim.rnd(i + id * 50, 5) * PI2;
            float ll = R * (0.02F + FxPrim.rnd(i + id * 50, 6) * 0.025F);
            float ca = (float) Math.cos(oa), sa = (float) Math.sin(oa);

            FxPrim.ribbonC(px, py, pz, px + (ux * ca + vx * sa) * ll, py + (uy * ca + vy * sa) * ll, pz + (uz * ca + vz * sa) * ll, w, w, r, g, b, a * 0.9F, a * 0.9F);
        }

        /* inner star made of two counter rotating triangles */
        for (int k = 0; k < 2; k++)
        {
            for (int i = 0; i < 3; i++)
            {
                float a0 = -rot * 1.3F + k * 3.14159F / 3F + i * PI2 / 3F, a1 = a0 + PI2 / 3F;
                float rr = R * 0.6F;

                FxPrim.ribbonC(cx + (ux * (float) Math.cos(a0) + vx * (float) Math.sin(a0)) * rr, cy + (uy * (float) Math.cos(a0) + vy * (float) Math.sin(a0)) * rr, cz + (uz * (float) Math.cos(a0) + vz * (float) Math.sin(a0)) * rr,
                    cx + (ux * (float) Math.cos(a1) + vx * (float) Math.sin(a1)) * rr, cy + (uy * (float) Math.cos(a1) + vy * (float) Math.sin(a1)) * rr, cz + (uz * (float) Math.cos(a1) + vz * (float) Math.sin(a1)) * rr, w, w, r, g, b, a * 0.8F, a * 0.8F);
            }
        }

        /* spirals */
        for (int i = 0; i < 8; i++)
        {
            float an = rot * 0.7F + i * PI2 / 8F;
            float px = cx, py = cy, pz = cz;

            for (int s = 1; s <= 10; s++)
            {
                float f = s / 10F;
                float aa = an + f * 2.2F;
                float rr = R * (0.36F + 0.22F * f);
                float c = (float) Math.cos(aa), sn = (float) Math.sin(aa);
                float qx = cx + (ux * c + vx * sn) * rr, qy = cy + (uy * c + vy * sn) * rr, qz = cz + (uz * c + vz * sn) * rr;

                if (s > 1)
                {
                    FxPrim.ribbonC(px, py, pz, qx, qy, qz, w * 0.8F, w * 0.8F, r, g, b, a * 0.6F, a * 0.6F);
                }

                px = qx; py = qy; pz = qz;
            }
        }

        FxPrim.glowC(cx, cy, cz, R * 0.5F, r, g, b, 0.35F * a);
    }

    /** the winged gate: a white tower with two fans of feathers */
    private static void gate(float cx, float cy, float cz, float s, float a, float t)
    {
        float rx = FxPrim.camRight.x, ry = FxPrim.camRight.y, rz = FxPrim.camRight.z;
        float ux = FxPrim.camUp.x, uy = FxPrim.camUp.y, uz = FxPrim.camUp.z;
        float w = 1.0F * s, h = 2.6F * s;

        /* soft light behind it */
        FxPrim.glowC(cx, cy, cz, s * 4F, 0.5F, 0.95F, 1F, 0.45F * a);

        /* body */
        FxPrim.ribbonC(cx - ux * h * 0.5F, cy - uy * h * 0.5F, cz - uz * h * 0.5F, cx + ux * h * 0.5F, cy + uy * h * 0.5F, cz + uz * h * 0.5F, w * 0.5F, w * 0.45F, 0.8F, 0.95F, 1F, 0.75F * a, 0.75F * a);

        for (int i = -2; i <= 2; i++)
        {
            float ox2 = rx * w * 0.18F * i, oy2 = ry * w * 0.18F * i, oz2 = rz * w * 0.18F * i;

            FxPrim.ribbonC(cx + ox2 - ux * h * 0.45F, cy + oy2 - uy * h * 0.45F, cz + oz2 - uz * h * 0.45F, cx + ox2 + ux * h * 0.42F, cy + oy2 + uy * h * 0.42F, cz + oz2 + uz * h * 0.42F, 0.012F * s, 0.012F * s, 0.5F, 0.8F, 1F, 0.5F * a, 0.5F * a);
        }

        /* tower tops */
        for (int sd = -1; sd <= 1; sd += 2)
        {
            float tx = cx + rx * w * 0.62F * sd, ty = cy + ry * w * 0.62F * sd, tz = cz + rz * w * 0.62F * sd;

            FxPrim.ribbonC(tx - ux * h * 0.5F, ty - uy * h * 0.5F, tz - uz * h * 0.5F, tx + ux * h * 0.35F, ty + uy * h * 0.35F, tz + uz * h * 0.35F, w * 0.12F, w * 0.1F, 0.85F, 0.98F, 1F, 0.7F * a, 0.7F * a);
        }

        /* wings: fans of feathers */
        for (int sd = -1; sd <= 1; sd += 2)
        {
            for (int i = 0; i < 9; i++)
            {
                float f = i / 8F;
                float ang = 0.15F + f * 1.35F + 0.05F * (float) Math.sin(t * 2F + i);
                float len = s * (2.8F - f * 1.1F);
                float dxn = (float) Math.cos(ang) * sd, dyn = (float) Math.sin(ang);
                float bx = cx + rx * w * 0.5F * sd + ux * h * 0.25F, by = cy + ry * w * 0.5F * sd + uy * h * 0.25F, bz = cz + rz * w * 0.5F * sd + uz * h * 0.25F;

                FxPrim.ribbonC(bx, by, bz, bx + (rx * dxn + ux * dyn) * len, by + (ry * dxn + uy * dyn) * len, bz + (rz * dxn + uz * dyn) * len, 0.05F * s, 0.02F * s, 0.9F, 1F, 1F, 0.75F * a, 0.15F * a);
            }
        }
    }

    static void draw()
    {
        final float K = FxPrim.K;
        final float p = FxPrim.prog;
        final float t = FxPrim.t;
        final float cx = FxPrim.ox, cz = FxPrim.oz, gy = FxPrim.oy;
        final float R = Math.max(1F, FxPrim.radius) * K;           // ground circle radius
        final float H = Math.max(3F, FxPrim.height) * K;           // height of the sky circle
        final float dens = Math.max(0.1F, FxPrim.count / 60F);
        final float fadeOut = 1F - sm(0.9F, 1F, p);

        /* the world goes dark */
        float dark = sm(0.04F, 0.14F, p) * 0.88F * fadeOut + (1F - sm(0F, 0.02F, p)) * 0.9F;

        FxPrim.screen(0.01F, 0.03F, 0.05F, Math.min(1F, dark));

        /* ground circle under the caster */
        float gc = sm(0.02F, 0.1F, p) * fadeOut;

        rune(cx, gy + 0.05F, cz, 0F, 1F, 0F, R * (0.6F + 0.4F * gc), t * 0.25F, 0.45F, 0.95F, 1F, 0.95F * gc, 1);
        FxPrim.flatDiscC(cx, gy + 0.04F, cz, R * 1.1F, 0.3F, 0.8F, 1F, 0.18F * gc, 40);

        /* sparks rising around the caster */
        int ns = (int) (90 * dens);

        for (int i = 0; i < ns; i++)
        {
            float life = 2.4F;
            float ph = ((t * 0.5F + FxPrim.rnd(i, 1) * life) % life) / life;
            float an = FxPrim.rnd(i, 2) * PI2 + t * 0.2F;
            float rr = R * (float) Math.sqrt(FxPrim.rnd(i, 3)) * 0.9F;

            FxPrim.glowC(cx + (float) Math.cos(an) * rr, gy + ph * 5F * K, cz + (float) Math.sin(an) * rr, 0.12F * K + 0.05F, 0.5F, 1F, 1F, (float) Math.sin(ph * Math.PI) * 0.8F * gc);
        }

        /* the big rune circle in the sky */
        float sk = sm(0.1F, 0.24F, p) * fadeOut;
        float skyR = H * 0.55F * (0.5F + 0.5F * sm(0.1F, 0.3F, p));
        float cy = gy + H;

        rune(cx, cy, cz, 0F, 1F, 0F, skyR, t * 0.18F, 0.45F, 0.95F, 1F, 0.95F * sk, 2);
        rune(cx, cy + 0.2F * K, cz, 0F, 1F, 0F, skyR * 0.72F, -t * 0.3F, 0.7F, 1F, 1F, 0.8F * sk, 3);
        FxPrim.glowC(cx, cy, cz, skyR * 1.1F, 0.35F, 0.85F, 1F, 0.3F * sk);

        /* the gate appears in it */
        float gt = sm(0.15F, 0.26F, p) * fadeOut;

        gate(cx, cy - 2.2F * K, cz, 1.2F * K * (0.6F + 0.4F * gt), gt, t);

        /* gold and green circles stand up around the caster */
        float side = sm(0.26F, 0.36F, p) * fadeOut;

        for (int i = 0; i < 7; i++)
        {
            float an = -1.2F + i * 0.4F + 3.14159F * 0.5F;
            float dist = R * 2.2F;
            float px = cx + (float) Math.cos(an) * dist, pz = cz + (float) Math.sin(an) * dist;
            float py = gy + 2.5F * K + (i % 2) * 1.2F * K;
            float rr = (1.6F + FxPrim.rnd(i, 20) * 1.2F) * K * side;
            boolean gold = i % 2 == 0;

            rune(px, py, pz, cx - px, 0.15F, cz - pz, rr, t * (gold ? 0.5F : -0.4F), gold ? 1F : 0.35F, gold ? 0.7F : 1F, gold ? 0.2F : 0.5F, 0.8F * side, 10 + i);
        }

        /* dome of glowing feathers */
        float dm = sm(0.28F, 0.42F, p) * fadeOut;
        int nf = (int) (130 * dens);

        for (int i = 0; i < nf; i++)
        {
            float an = FxPrim.rnd(i, 30) * PI2;
            float el = 0.25F + FxPrim.rnd(i, 31) * 1.05F;
            float rr = R * 2F * (0.8F + FxPrim.rnd(i, 32) * 0.4F);
            float px = cx + (float) Math.cos(an) * (float) Math.cos(el) * rr, pz = cz + (float) Math.sin(an) * (float) Math.cos(el) * rr, py = gy + (float) Math.sin(el) * rr * 0.9F + 2F * K;
            float tw = 0.6F + 0.4F * (float) Math.sin(t * 2.2F + i);
            float sz = (0.5F + FxPrim.rnd(i, 33) * 0.9F) * K;
            boolean white = FxPrim.rnd(i, 34) < 0.35F;

            FxPrim.glowC(px, py, pz, sz, white ? 0.9F : 0.2F, 1F, white ? 1F : 0.85F, 0.75F * dm * tw);
            FxPrim.ribbonC(px, py, pz, px + (FxPrim.camRight.x - FxPrim.camUp.x * 0.4F) * sz * 0.9F, py + (FxPrim.camRight.y - FxPrim.camUp.y * 0.4F) * sz * 0.9F, pz + (FxPrim.camRight.z - FxPrim.camUp.z * 0.4F) * sz * 0.9F, 0.03F * K, 0.01F, 0.9F, 1F, 1F, 0.6F * dm * tw, 0F);
            FxPrim.ribbonC(px, py, pz, px - (FxPrim.camRight.x + FxPrim.camUp.x * 0.4F) * sz * 0.9F, py - (FxPrim.camRight.y + FxPrim.camUp.y * 0.4F) * sz * 0.9F, pz - (FxPrim.camRight.z + FxPrim.camUp.z * 0.4F) * sz * 0.9F, 0.03F * K, 0.01F, 0.9F, 1F, 1F, 0.6F * dm * tw, 0F);
        }

        /* beams of light fall from the circle */
        float bm = sm(0.48F, 0.56F, p) * (1F - sm(0.84F, 0.92F, p));
        int nb = (int) (70 * dens);

        for (int i = 0; i < nb; i++)
        {
            float an = FxPrim.rnd(i, 40) * PI2;
            float rr = skyR * 0.9F * (float) Math.sqrt(FxPrim.rnd(i, 41));
            float fl = 0.55F + 0.45F * (float) Math.sin(t * (3F + FxPrim.rnd(i, 42) * 4F) + i);
            float spread = 1.5F + FxPrim.rnd(i, 43) * 0.8F;
            float x0 = cx + (float) Math.cos(an) * rr, z0 = cz + (float) Math.sin(an) * rr;
            float x1 = cx + (float) Math.cos(an) * rr * spread * 1.4F, z1 = cz + (float) Math.sin(an) * rr * spread * 1.4F;
            float wd = (0.05F + FxPrim.rnd(i, 44) * 0.1F) * K;

            FxPrim.beam(x0, cy, z0, x1, gy, z1, wd, 0.85F * bm * fl, 0.3F, 0.95F, 1F);
            FxPrim.glowC(x1, gy + 0.1F, z1, 1.2F * K, 0.4F, 1F, 1F, 0.5F * bm * fl);
        }

        FxPrim.screenRadial(0.6F, 1F, 1F, 0.12F * bm, 0F);
    }
}
