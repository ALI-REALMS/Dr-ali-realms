// DEFAULTS radius=22 height=9 count=60 core=0xD8FFFF edge=0x20D8FF
package com.alirealms.impactfx.client;

/**
 * Singularity (God Wand inspired, procedural): a cyan orb grows at a point, a white flash and shock ring, then the ground is
 * torn up: blocks fly into the violet core along thin lines, and everything fades away.
 */
final class SingularityFx
{
    private SingularityFx() {}

    private static float sm(float a, float b, float v)
    {
        return FxPrim.smooth(a, b, v);
    }

    static void draw()
    {
        final float K = FxPrim.K;
        final float p = FxPrim.prog;
        final float t = FxPrim.t;
        final float D = Math.max(0.5F, FxPrim.total);
        final float cx = FxPrim.ox, cz = FxPrim.oz, gy = FxPrim.oy;
        final float H = Math.max(0.5F, FxPrim.height) * K;
        final float cy = gy + H;
        final float R = Math.max(1F, FxPrim.radius) * K;
        final float dens = Math.max(0.1F, FxPrim.count / 60F);
        final float fade = 1F - sm(0.9F, 1F, p);

        float tf = 0.34F;     // moment of the flash

        /* ---- phase A: the orb gathers energy */
        if (p < tf + 0.02F)
        {
            float g = sm(0.02F, tf, p);
            float rad = (0.12F + 0.85F * g * g) * K;
            float pulse = 1F + 0.08F * (float) Math.sin(t * 9F);
            float a = Math.min(1F, 0.35F + g) * (1F - sm(tf, tf + 0.02F, p));

            FxPrim.glowC(cx, cy, cz, rad * 3.2F * pulse, 0.15F, 0.85F, 1F, 0.55F * a);
            FxPrim.glowC(cx, cy, cz, rad * 1.5F, 0.6F, 1F, 1F, 0.9F * a);
            FxPrim.glowC(cx, cy, cz, rad * 0.7F, 1F, 1F, 1F, a);
            FxPrim.haloC(cx, cy, cz, rad * 1.15F, rad * 1.4F, 0.4F, 0.95F, 1F, 0.8F * a, 0F, 28);

            /* energy specks drawn in */
            int n = (int) (70 * dens);

            for (int i = 0; i < n; i++)
            {
                float life = 1.6F;
                float ph = ((t * 0.7F + FxPrim.rnd(i, 1) * life) % life) / life;
                float an = FxPrim.rnd(i, 2) * 6.2831853F;
                float el = (FxPrim.rnd(i, 3) - 0.5F) * 2.2F;
                float dist = (1F - ph) * (3F + g * 3F) * K;
                float sx = cx + (float) Math.cos(an) * dist, sz = cz + (float) Math.sin(an) * dist, sy = cy + el * dist * 0.7F;

                FxPrim.glowC(sx, sy, sz, 0.1F * K + 0.05F, 0.5F, 1F, 1F, (float) Math.sin(ph * Math.PI) * 0.8F * g * a);
            }
        }

        /* ---- phase B: the flash */
        if (p >= tf && p < tf + 0.12F)
        {
            float f = (p - tf) / 0.12F;
            float e = (1F - f) * (1F - f);

            FxPrim.screen(1F, 1F, 1F, 0.85F * e * (f < 0.03F ? f / 0.03F : 1F));
            FxPrim.screenRadial(0.7F, 0.95F, 1F, 0.9F * e, 0.2F * e);
            FxPrim.glowC(cx, cy, cz, (4F + 22F * f) * K, 0.8F, 1F, 1F, 0.9F * e);
            FxPrim.haloC(cx, cy, cz, (2F + 20F * f) * K, (2.6F + 22F * f) * K, 0.8F, 1F, 1F, 0F, 0.9F * (1F - f), 48);
            FxPrim.haloC(cx, cy, cz, (1.4F + 20F * f) * K, (2.0F + 20F * f) * K, 0.5F, 0.9F, 1F, 0.9F * (1F - f), 0F, 48);
            FxPrim.ringC(cx, gy + 0.05F, cz, 0F, 1F, 0F, f * R * 1.4F, f * R * 1.4F + 1.2F * K, 0.8F, 1F, 1F, 0.9F * (1F - f), 0F, 48);
        }

        /* ---- phase C: the world is pulled into the singularity */
        if (p > tf + 0.01F)
        {
            float local = (p - tf - 0.01F) * D;
            int n = (int) (220 * dens);
            float fall = 2.6F;

            for (int i = 0; i < n; i++)
            {
                float delay = FxPrim.rnd(i, 10) * D * 0.3F;
                float age = local - delay;

                if (age < 0F)
                {
                    continue;
                }

                float f = Math.min(1F, age / (fall * (0.7F + FxPrim.rnd(i, 11) * 0.6F)));
                float an = FxPrim.rnd(i, 12) * 6.2831853F;
                float rr = R * (float) Math.sqrt(FxPrim.rnd(i, 13)) * (0.2F + 0.8F * FxPrim.rnd(i, 14));
                float sx = cx + (float) Math.cos(an) * rr, sz = cz + (float) Math.sin(an) * rr;
                float e = f * f * (3F - 2F * f);
                float arc = (float) Math.sin(f * Math.PI) * 0.3F * rr;   // blocks swing up before they fall in
                float px = sx + (cx - sx) * e, pz = sz + (cz - sz) * e;
                float py = gy + (cy - gy) * e + arc;
                float spin = FxPrim.rnd(i, 15) * 6.28F + age * (1.5F + FxPrim.rnd(i, 16) * 3F);
                float sz2 = (0.35F + FxPrim.rnd(i, 17) * 0.45F) * K * (1F - 0.8F * f * f);
                float a = fade * Math.min(1F, f * 8F + 0.2F) * (1F - f * 0.6F);

                /* thin violet pull line */
                FxPrim.ribbonC(sx, gy, sz, px, py, pz, 0.01F * K + 0.004F, 0.004F, 0.6F, 0.45F, 1F, 0.35F * a * Math.min(1F, f * 4F), 0.05F * a);

                boolean grass = FxPrim.rnd(i, 18) < 0.4F;
                float r = grass ? 0.3F : 0.5F, g = grass ? 0.6F : 0.34F, b = grass ? 0.2F : 0.18F;
                float cs = (float) Math.cos(spin) * sz2, sn = (float) Math.sin(spin) * sz2;
                float rx = FxPrim.camRight.x, ry = FxPrim.camRight.y, rz = FxPrim.camRight.z;
                float ux = FxPrim.camUp.x, uy = FxPrim.camUp.y, uz = FxPrim.camUp.z;

                /* a block: a spinning square facing the camera */
                FxPrim.rgb(px + (rx * (-cs - sn) + ux * (-sn + cs)) * 0.5F, py + (ry * (-cs - sn) + uy * (-sn + cs)) * 0.5F, pz + (rz * (-cs - sn) + uz * (-sn + cs)) * 0.5F, r, g, b, a);
                FxPrim.rgb(px + (rx * (cs - sn) + ux * (sn + cs)) * 0.5F, py + (ry * (cs - sn) + uy * (sn + cs)) * 0.5F, pz + (rz * (cs - sn) + uz * (sn + cs)) * 0.5F, r, g, b, a);
                FxPrim.rgb(px + (rx * (cs + sn) + ux * (sn - cs)) * 0.5F, py + (ry * (cs + sn) + uy * (sn - cs)) * 0.5F, pz + (rz * (cs + sn) + uz * (sn - cs)) * 0.5F, r, g, b, a);
                FxPrim.rgb(px + (rx * (-cs + sn) + ux * (-sn - cs)) * 0.5F, py + (ry * (-cs + sn) + uy * (-sn - cs)) * 0.5F, pz + (rz * (-cs + sn) + uz * (-sn - cs)) * 0.5F, r, g, b, a);
            }

            /* the core: a violet / white swirl with rings */
            float g = sm(tf, tf + 0.08F, p) * fade;
            float rad = (0.8F + 0.25F * (float) Math.sin(t * 4F)) * K;

            FxPrim.glowC(cx, cy, cz, rad * 3.5F, 0.5F, 0.35F, 1F, 0.5F * g);
            FxPrim.glowC(cx, cy, cz, rad * 1.6F, 0.8F, 0.7F, 1F, 0.9F * g);
            FxPrim.glowC(cx, cy, cz, rad * 0.7F, 1F, 1F, 1F, g);

            for (int k = 0; k < 4; k++)
            {
                float rr = rad * (1.0F + k * 0.55F) * (1F + 0.05F * (float) Math.sin(t * 3F + k));

                FxPrim.haloC(cx, cy, cz, rr, rr + 0.06F * K, 0.7F, 0.6F, 1F, 0.7F * g / (1F + k * 0.5F), 0.7F * g / (1F + k * 0.5F), 40);
            }

            /* spiral arms */
            for (int a = 0; a < 3; a++)
            {
                float px = cx, py = cy, pz = cz;

                for (int s = 1; s <= 16; s++)
                {
                    float f = s / 16F;
                    float ang = f * 5F - t * 2.5F + a * 2.0944F;
                    float rr = f * 2.6F * K;
                    float nx = cx + (FxPrim.camRight.x * (float) Math.cos(ang) + FxPrim.camUp.x * (float) Math.sin(ang)) * rr;
                    float ny = cy + (FxPrim.camRight.y * (float) Math.cos(ang) + FxPrim.camUp.y * (float) Math.sin(ang)) * rr;
                    float nz = cz + (FxPrim.camRight.z * (float) Math.cos(ang) + FxPrim.camUp.z * (float) Math.sin(ang)) * rr;

                    FxPrim.ribbonC(px, py, pz, nx, ny, nz, 0.05F * K * (1F - f), 0.05F * K * (1F - f), 0.75F, 0.6F, 1F, 0.6F * g * (1F - f), 0.6F * g * (1F - f));
                    px = nx; py = ny; pz = nz;
                }
            }

            /* the crater under the core */
            float cr = sm(tf, tf + 0.1F, p);

            FxPrim.ringC(cx, gy + 0.05F, cz, 0F, 1F, 0F, R * 0.55F * cr, R * 0.55F * cr + 0.5F * K, 0.5F, 0.8F, 1F, 0.6F * fade * cr, 0F, 48);
            FxPrim.flatDiscC(cx, gy + 0.04F, cz, R * 0.6F * cr, 0.35F, 0.8F, 1F, 0.25F * fade * cr, 36);
        }
    }
}
