// DEFAULTS radius=14 height=40 count=60 core=0xE8B8FF edge=0xA040FF
package com.alirealms.impactfx.client;

import static com.alirealms.impactfx.client.FxPrim.*;

/**
 * "I am Atomic" (inspired by the God Wand skill, MIT code; art is procedural): purple energy veins spread over the ground,
 * wire pillars and light curtains rise, a black out, then one huge beam of light with a shock ring, and the ground spokes fade.
 */
final class AtomicFx
{
    private static final float PR = 0.66F, PG = 0.27F, PB = 1.0F;      /* purple */
    private static final float LR = 0.93F, LG = 0.72F, LB = 1.0F;      /* light purple */

    private AtomicFx() {}

    static void draw()
    {
        float p = prog;
        float R = Math.max(0.5F, radius * K);
        float H = Math.max(1F, height * K);
        float dens = Math.max(0.1F, count / 60F);
        float cx = ox, gy = oy + 0.03F, cz = oz;
        float fade = 1F - smooth(0.94F, 1F, p);
        float lw = Math.max(0.03F, 0.045F * K);

        /* 1. the circle appears and the veins spread over the ground */
        float spread = smooth(0.05F, 0.34F, p);
        float rr = R * spread;
        float ringA = smooth(0.02F, 0.1F, p) * fade;

        if (rr > 0.05F)
        {
            ringC(cx, gy, cz, 0F, 1F, 0F, rr * 0.97F, rr, PR, PG, PB, 0F, 0.9F * ringA, 64);
            ringC(cx, gy, cz, 0F, 1F, 0F, rr, rr * 1.03F, PR, PG, PB, 0.9F * ringA, 0F, 64);
            ringC(cx, gy, cz, 0F, 1F, 0F, rr * 0.55F, rr * 0.57F, LR, LG, LB, 0.6F * ringA, 0.6F * ringA, 48);
            ringC(cx, gy, cz, 0F, 1F, 0F, rr * 0.2F, rr * 0.215F, LR, LG, LB, 0.7F * ringA, 0.7F * ringA, 40);
            flatDiscC(cx, gy, cz, rr * 1.1F, PR, PG, PB, 0.22F * ringA, 40);

            int spokes = 24;

            for (int i = 0; i < spokes; i++)
            {
                float an = i * 6.2831853F / spokes + 0.05F * (float) Math.sin(t * 0.3F);
                float ca = (float) Math.cos(an), sa = (float) Math.sin(an);
                float r0 = rr * 0.12F;

                ribbonC(cx + ca * r0, gy, cz + sa * r0, cx + ca * rr, gy, cz + sa * rr, lw, lw * 0.6F, PR, PG, PB, 0.85F * ringA, 0.35F * ringA);

                /* branches of the veins */
                for (int b = 0; b < 2; b++)
                {
                    float f = b == 0 ? 0.5F : 0.78F;
                    float side = (i + b) % 2 == 0 ? 1F : -1F;
                    float ba = an + side * (0.32F + 0.1F * rnd(i, 3 + b));
                    float bx = cx + ca * rr * f, bz = cz + sa * rr * f;
                    float bl = rr * (0.22F - 0.08F * b);

                    ribbonC(bx, gy, bz, bx + (float) Math.cos(ba) * bl, gy, bz + (float) Math.sin(ba) * bl, lw * 0.7F, lw * 0.3F, LR, LG, LB, 0.6F * ringA, 0.1F * ringA);
                }
            }
        }

        /* 2. wire pillars (8 glass crystals) and a star of lines that join them */
        float pil = smooth(0.2F, 0.4F, p) * (1F - smooth(0.58F, 0.7F, p)) * fade;

        if (pil > 0.01F)
        {
            float ph = H * 0.3F * pil;
            float pw = Math.max(0.15F, R * 0.035F);

            for (int i = 0; i < 8; i++)
            {
                float an = i * 6.2831853F / 8F;
                float px = cx + (float) Math.cos(an) * R * 0.7F, pz = cz + (float) Math.sin(an) * R * 0.7F;
                float[] ex = {-pw, pw, pw, -pw};
                float[] ez = {-pw, -pw, pw, pw};

                for (int k = 0; k < 4; k++)
                {
                    int k2 = (k + 1) % 4;

                    ribbonC(px + ex[k], gy, pz + ez[k], px + ex[k], gy + ph, pz + ez[k], lw * 0.6F, lw * 0.6F, LR, LG, LB, 0.7F * pil, 0.9F * pil);
                    ribbonC(px + ex[k], gy + ph, pz + ez[k], px + ex[k2], gy + ph, pz + ez[k2], lw * 0.6F, lw * 0.6F, LR, LG, LB, 0.9F * pil, 0.9F * pil);
                    ribbonC(px + ex[k], gy, pz + ez[k], px + ex[k2], gy, pz + ez[k2], lw * 0.6F, lw * 0.6F, PR, PG, PB, 0.6F * pil, 0.6F * pil);
                }

                glowC(px, gy + ph * 0.5F, pz, pw * 5F, PR, PG, PB, 0.18F * pil);

                /* a bent line from the pillar to the centre, drawn in three jagged steps */
                float ax = px, az = pz;

                for (int s = 1; s <= 3; s++)
                {
                    float f = 1F - s / 3F;
                    float jx = (rnd(i * 5 + s, 11) - 0.5F) * R * 0.18F * (s < 3 ? 1F : 0F);
                    float jz = (rnd(i * 5 + s, 12) - 0.5F) * R * 0.18F * (s < 3 ? 1F : 0F);
                    float nx = cx + (px - cx) * f + jx, nz = cz + (pz - cz) * f + jz;

                    ribbonC(ax, gy + 0.05F, az, nx, gy + 0.05F, nz, lw * 1.3F, lw * 1.3F, PR, PG, PB, 0.8F * pil, 0.8F * pil);
                    ax = nx; az = nz;
                }
            }
        }

        /* 3. light curtains rise around the area */
        float cur = smooth(0.38F, 0.5F, p) * (1F - smooth(0.58F, 0.68F, p)) * fade;

        if (cur > 0.01F)
        {
            int n = (int) (50F * dens);

            for (int i = 0; i < n; i++)
            {
                float an = rnd(i, 20) * 6.2831853F;
                float rd = R * (float) Math.sqrt(rnd(i, 21)) * 1.05F;
                float x = cx + (float) Math.cos(an) * rd, z = cz + (float) Math.sin(an) * rd;
                float gh = H * (0.5F + 0.8F * rnd(i, 22)) * cur;

                ribbonC(x, gy, z, x, gy + gh, z, lw * 1.4F, lw * 0.4F, PR, PG, PB, 0.45F * cur, 0F);
            }

            glowC(cx, gy + 1F * K, cz, R * 0.9F, PR, PG, PB, 0.2F * cur);
        }

        /* 4. black out before the beam */
        float black = smooth(0.56F, 0.62F, p) * (1F - smooth(0.68F, 0.72F, p));

        if (black > 0.01F)
        {
            screen(0F, 0F, 0.02F, 0.8F * black);
        }

        /* 5. the beam */
        float bs = smooth(0.7F, 0.76F, p);
        float be = 1F - smooth(0.9F, 0.97F, p);
        float ba = bs * be;

        if (ba > 0.01F)
        {
            float bw = R * 0.1F * (0.5F + 0.5F * bs);
            float top = gy + H * 3F;

            ribbonC(cx, gy, cz, cx, top, cz, bw * 2.2F, bw * 1.2F, PR, PG, PB, 0.35F * ba, 0.1F * ba);
            ribbonC(cx, gy, cz, cx, top, cz, bw * 1.2F, bw * 0.7F, LR, LG, LB, 0.55F * ba, 0.25F * ba);
            ribbonC(cx, gy, cz, cx, top, cz, bw * 0.45F, bw * 0.3F, 1F, 0.95F, 1F, 0.85F * ba, 0.5F * ba);

            /* streaks inside the beam */
            for (int i = 0; i < 10; i++)
            {
                float off = (rnd(i, 30) - 0.5F) * bw * 1.6F;
                float ph = (t * 1.5F + rnd(i, 31)) % 1F;
                float y0 = gy + H * 2F * ph;

                ribbonC(cx + off, y0, cz, cx + off, y0 + H * 0.5F, cz, lw, lw * 0.3F, LR, LG, LB, 0.5F * ba, 0F);
            }

            /* base: bright ring, shock rings, glow */
            float sh = (p - 0.7F) / 0.25F;

            ringC(cx, gy + 0.05F, cz, 0F, 1F, 0F, R * 0.22F, R * 0.26F, 1F, 0.9F, 1F, 0.9F * ba, 0.5F * ba, 48);
            flatDiscC(cx, gy + 0.05F, cz, R * 0.4F, LR, LG, LB, 0.45F * ba, 40);

            if (sh > 0F && sh < 0.8F)
            {
                float sr = R * (0.3F + 1.8F * sh);
                float sa = (1F - sh / 0.8F) * ba;

                ringC(cx, gy + 0.06F, cz, 0F, 1F, 0F, sr * 0.96F, sr, PR, PG, PB, 0F, 0.9F * sa, 64);
                ringC(cx, gy + 0.06F, cz, 0F, 1F, 0F, sr, sr * 1.05F, PR, PG, PB, 0.9F * sa, 0F, 64);
            }

            glowC(cx, gy + 0.5F * K, cz, R * 0.6F, PR, PG, PB, 0.3F * ba);
        }

        /* flash at the moment of the beam */
        float fl = smooth(0.69F, 0.71F, p) * (1F - smooth(0.71F, 0.78F, p));

        if (fl > 0.01F)
        {
            screen(LR, LG, LB, 0.3F * fl);
        }

        /* 6. afterwards: bright spokes on the ground and tall thin spikes */
        float after = smooth(0.78F, 0.86F, p) * fade;

        if (after > 0.01F)
        {
            for (int i = 0; i < 20; i++)
            {
                float an = i * 6.2831853F / 20F;
                float ca = (float) Math.cos(an), sa = (float) Math.sin(an);

                ribbonC(cx + ca * R * 0.08F, gy, cz + sa * R * 0.08F, cx + ca * R * 1.3F, gy, cz + sa * R * 1.3F, lw * 2.2F, lw * 1.2F, PR, PG, PB, 0.85F * after, 0.5F * after);
            }

            for (int i = 0; i < 14; i++)
            {
                float an = rnd(i, 40) * 6.2831853F;
                float rd = R * (0.45F + 0.6F * rnd(i, 41));
                float x = cx + (float) Math.cos(an) * rd, z = cz + (float) Math.sin(an) * rd;
                float sp = H * (0.15F + 0.2F * rnd(i, 42)) * after;

                ribbonC(x, gy, z, x, gy + sp, z, lw * 2.5F, lw * 0.2F, PR, PG, PB, 0.7F * after, 0.1F * after);
            }
        }
    }
}
