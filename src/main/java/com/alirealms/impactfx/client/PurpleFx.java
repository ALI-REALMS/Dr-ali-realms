// DEFAULTS radius=4 height=3 count=60 core=0xE6B8FF edge=0x9B30FF
package com.alirealms.impactfx.client;

import static com.alirealms.impactfx.client.FxPrim.*;

/**
 * "Purple" (inspired by the God Wand skill, MIT code; art is procedural): Blue (a sphere that lifts the ground and flies off),
 * Red (a red sphere with sparks and a red wave), then both spheres rush together into Hollow Purple with lightning, and an impact flash.
 */
final class PurpleFx
{
    private PurpleFx() {}

    /** a glowing sphere seen from the camera: halo, bright rim, hot core and a swirl inside */
    private static void sphere(float x, float y, float z, float rad, float r, float g, float b, float a, float swirl)
    {
        if (a <= 0.005F || rad <= 0.001F)
        {
            return;
        }

        glowC(x, y, z, rad * 2.8F, r, g, b, 0.4F * a);
        glowC(x, y, z, rad * 1.4F, r, g, b, 0.45F * a);
        haloC(x, y, z, rad * 0.3F, rad * 0.98F, r, g, b, 0.4F * a, 0.9F * a, 28);
        haloC(x, y, z, rad * 0.98F, rad * 1.07F, r, g, b, 0.9F * a, 0F, 28);
        glowC(x, y, z, rad * 0.8F, 0.55F + r * 0.45F, 0.55F + g * 0.45F, 0.55F + b * 0.45F, 0.65F * a);

        float lr = 0.6F + r * 0.4F, lg = 0.6F + g * 0.4F, lb = 0.6F + b * 0.4F;

        for (int j = 0; j < 3; j++)
        {
            float px = 0F, py = 0F, pz = 0F;

            for (int s = 0; s <= 11; s++)
            {
                float an = j * 2.094F + s * 0.38F + t * swirl;
                float rr = rad * (0.1F + 0.075F * s);
                float c = (float) Math.cos(an) * rr, sn = (float) Math.sin(an) * rr;
                float qx = x + camRight.x * c + camUp.x * sn, qy = y + camRight.y * c + camUp.y * sn, qz = z + camRight.z * c + camUp.z * sn;

                if (s > 0)
                {
                    ribbonC(px, py, pz, qx, qy, qz, rad * 0.035F, rad * 0.035F, lr, lg, lb, 0.5F * a, 0.5F * a);
                }

                px = qx; py = qy; pz = qz;
            }
        }
    }

    private static void sparks(float x, float y, float z, float len, int n, float r, float g, float b, float a, int id)
    {
        for (int i = 0; i < n; i++)
        {
            float an = rnd(i, id) * 6.2831853F, el = (rnd(i, id + 1) - 0.5F) * 3.14F;
            float ph = (t * (1.2F + rnd(i, id + 2)) + rnd(i, id + 3)) % 1F;
            float d0 = len * (0.2F + ph), d1 = d0 + len * 0.12F;
            float dx = (float) (Math.cos(an) * Math.cos(el)), dy = (float) Math.sin(el), dz = (float) (Math.sin(an) * Math.cos(el));

            ribbonC(x + dx * d0, y + dy * d0, z + dz * d0, x + dx * d1, y + dy * d1, z + dz * d1, len * 0.012F, len * 0.004F, r, g, b, a * (1F - ph), 0F);
        }
    }

    static void draw()
    {
        float p = prog;
        float R = Math.max(0.3F, radius * K);
        float hc = Math.max(0.2F, height * K);
        float dens = Math.max(0.1F, count / 60F);
        float cx = ox, gy = oy, cz = oz;
        float cy = gy + hc;
        float rx = camRight.x, ry = camRight.y, rz = camRight.z;

        /* ---------------------------------------------------------- Blue */
        float bp = (p - 0.03F) / 0.28F;

        if (bp > 0F && bp < 1F)
        {
            float env = smooth(0F, 0.08F, bp) * (1F - smooth(0.9F, 1F, bp));
            float rad = R * 0.4F * (0.6F + 0.8F * smooth(0F, 0.4F, bp));
            float rise = smooth(0.05F, 0.55F, bp);
            float bx = cx + rx * R * 0.5F * (float) Math.sin(bp * 3F) * rise;
            float by = gy + 0.5F * K + (hc - 0.5F * K) * rise;
            float bz = cz + rz * R * 0.5F * (float) Math.sin(bp * 3F) * rise;

            /* ground ring + dome at the start */
            if (bp < 0.3F)
            {
                float k = bp / 0.3F;
                float rr = R * (0.3F + 0.9F * k);

                ringC(cx, gy + 0.04F, cz, 0F, 1F, 0F, rr * 0.93F, rr, 0.4F, 0.85F, 1F, 0F, 0.7F * (1F - k), 40);
                ringC(cx, gy + 0.04F, cz, 0F, 1F, 0F, rr, rr * 1.07F, 0.4F, 0.85F, 1F, 0.7F * (1F - k), 0F, 40);
            }

            /* blocks torn from the ground and pulled in */
            if (bp > 0.05F && bp < 0.6F)
            {
                int n = (int) (22F * dens);
                float k = (bp - 0.05F) / 0.55F;

                for (int i = 0; i < n; i++)
                {
                    float an = rnd(i, 50) * 6.2831853F + k * 2F;
                    float rd = R * (0.2F + 0.8F * rnd(i, 51)) * (1F - 0.6F * k);
                    float h = (0.3F + 2.2F * rnd(i, 52) * k) * K * (1F + 0.3F * R);
                    float x = bx + (float) Math.cos(an) * rd, z = bz + (float) Math.sin(an) * rd, y = gy + h * (1F - 0.3F * k);
                    float s = 0.13F * K * (0.7F + rnd(i, 53));
                    boolean grass = rnd(i, 54) > 0.5F;

                    ribbonC(x, y - s, z, x, y + s, z, s, s, grass ? 0.18F : 0.3F, grass ? 0.4F : 0.2F, grass ? 0.12F : 0.1F, 0.95F * env, 0.95F * env);
                }
            }

            /* trail of blue smoke behind the sphere */
            for (int i = 1; i <= 10; i++)
            {
                float f = i / 10F;
                float tx = bx - rx * R * 0.5F * f * (float) Math.cos(bp * 3F) * rise, tz = bz - rz * R * 0.5F * f * (float) Math.cos(bp * 3F) * rise;

                glowC(tx, by - 0.1F * f * K, tz, rad * (1.2F + 1.6F * f), 0.2F, 0.45F, 1F, 0.16F * (1F - f) * env * rise);
            }

            sphere(bx, by, bz, rad, 0.2F, 0.6F, 1F, 0.95F * env, 3.5F);
            sparks(bx, by, bz, rad * 3F, (int) (14F * dens), 0.6F, 0.95F, 1F, 0.7F * env, 60);

            /* the burst at the end */
            if (bp > 0.88F)
            {
                float k = (bp - 0.88F) / 0.12F;

                glowC(bx, by, bz, rad * (2F + 5F * k), 0.7F, 0.95F, 1F, 0.8F * (1F - k));
                sparks(bx, by, bz, rad * (3F + 6F * k), 18, 0.8F, 1F, 1F, 0.8F * (1F - k), 70);
            }
        }

        /* ---------------------------------------------------------- Red */
        float rp = (p - 0.35F) / 0.2F;

        if (rp > 0F && rp < 1F)
        {
            float env = smooth(0F, 0.1F, rp) * (1F - smooth(0.85F, 1F, rp));
            float rad = R * 0.38F * (0.8F + 0.5F * smooth(0.1F, 0.6F, rp));
            float x = cx, y = gy + hc * 0.6F, z = cz;

            if (rp < 0.3F)
            {
                float k = rp / 0.3F;
                haloC(x, y, z, rad * (1.5F + 2F * k), rad * (1.7F + 2F * k), 1F, 0.8F, 0.8F, 0.9F * (1F - k), 0.9F * (1F - k), 36);
            }

            sphere(x, y, z, rad, 1F, 0.12F, 0.15F, 0.9F * env, -4F);
            sparks(x, y, z, rad * 4F, (int) (36F * dens), 1F, 0.35F, 0.3F, 0.85F * env, 80);

            /* red streaks falling to the ground */
            for (int i = 0; i < 8; i++)
            {
                float off = (rnd(i, 90) - 0.5F) * rad * 5F;
                float len = (0.5F + rnd(i, 91)) * hc * 0.6F;

                ribbonC(x + rx * off, y, z + rz * off, x + rx * off * 1.2F, y - len, z + rz * off * 1.2F, rad * 0.04F, rad * 0.01F, 1F, 0.2F, 0.2F, 0.5F * env, 0F);
            }

            /* the red wave */
            if (rp > 0.7F)
            {
                float k = (rp - 0.7F) / 0.3F;
                float L = R * (1F + 3F * k);

                for (int i = 0; i < 6; i++)
                {
                    float off = (i - 2.5F) * rad * 0.35F;

                    ribbonC(x - rx * L, y + off, z - rz * L, x + rx * L, y + off, z + rz * L, rad * 0.5F, rad * 0.1F, 1F, 0.15F, 0.15F, 0.35F * (1F - k), 0.05F * (1F - k));
                }
            }
        }

        /* ---------------------------------------------------------- Hollow Purple */
        float pp = (p - 0.58F) / 0.28F;

        if (pp > 0F && pp < 1F)
        {
            float env = smooth(0F, 0.06F, pp) * (1F - smooth(0.95F, 1F, pp));
            float u = smooth(0F, 0.45F, pp);
            float d = R * 1.6F * (1F - u);

            if (pp < 0.45F)
            {
                float rad = R * 0.4F * (0.8F + 0.3F * u);

                sphere(cx + rx * d, cy + ry * d, cz + rz * d, rad, 0.2F, 0.5F, 1F, 0.95F * env, 3.5F);
                sphere(cx - rx * d, cy - ry * d, cz - rz * d, rad, 1F, 0.15F, 0.2F, 0.95F * env, -3.5F);

                /* speed streaks */
                for (int i = 0; i < 14; i++)
                {
                    float off = (rnd(i, 100) - 0.5F) * R * 1.2F;
                    float side = i % 2 == 0 ? 1F : -1F;
                    float x0 = side * (d + R * 0.6F * rnd(i, 101)), x1 = side * (d + R * (0.8F + rnd(i, 102)));

                    ribbonC(cx + rx * x0 + camUp.x * off, cy + ry * x0 + camUp.y * off, cz + rz * x0 + camUp.z * off,
                        cx + rx * x1 + camUp.x * off, cy + ry * x1 + camUp.y * off, cz + rz * x1 + camUp.z * off, R * 0.006F, R * 0.002F, 0.8F, 0.9F, 1F, 0.8F * env, 0F);
                }
            }
            else
            {
                float k = (pp - 0.45F) / 0.55F;
                float rad = R * (0.55F + 0.5F * smooth(0F, 0.6F, k));
                float f = (float) Math.exp(-k * 6F);

                /* rays and a shock halo at the merge */
                if (k < 0.25F)
                {
                    float rk = k / 0.25F;

                    for (int i = 0; i < 24; i++)
                    {
                        float an = i * 6.2831853F / 24F + 0.1F;
                        float c = (float) Math.cos(an), s = (float) Math.sin(an);
                        float l0 = rad * 1.1F, l1 = rad * (1.6F + 3.5F * rk);

                        ribbonC(cx + (camRight.x * c + camUp.x * s) * l0, cy + (camRight.y * c + camUp.y * s) * l0, cz + (camRight.z * c + camUp.z * s) * l0,
                            cx + (camRight.x * c + camUp.x * s) * l1, cy + (camRight.y * c + camUp.y * s) * l1, cz + (camRight.z * c + camUp.z * s) * l1, rad * 0.04F, rad * 0.01F, 1F, 0.85F, 1F, 0.8F * (1F - rk), 0F);
                    }

                    haloC(cx, cy, cz, rad * (1.5F + 4F * rk), rad * (1.6F + 4F * rk), 0.9F, 0.8F, 1F, 0.7F * (1F - rk), 0.7F * (1F - rk), 40);
                    screen(0.8F, 0.7F, 1F, 0.28F * (1F - rk));
                }

                sphere(cx, cy, cz, rad, 0.62F, 0.25F, 1F, 0.95F * env, 2.5F);
                glowC(cx, cy, cz, rad * 0.55F, 1F, 0.95F, 1F, (0.6F + 0.3F * (float) Math.sin(t * 18F)) * env);

                /* lightning flickering off the surface */
                int id = (int) Math.floor(t * 12F);

                for (int i = 0; i < 6; i++)
                {
                    float an = rnd(i + id * 7, 110) * 6.2831853F;
                    float c = (float) Math.cos(an), s = (float) Math.sin(an);
                    float l0 = rad * 0.95F, l1 = rad * (1.5F + 0.9F * rnd(i + id * 7, 111));

                    bolt(cx + (camRight.x * c + camUp.x * s) * l0, cy + (camRight.y * c + camUp.y * s) * l0, cz + (camRight.z * c + camUp.z * s) * l0,
                        cx + (camRight.x * c + camUp.x * s) * l1, cy + (camRight.y * c + camUp.y * s) * l1, cz + (camRight.z * c + camUp.z * s) * l1,
                        rad * 0.018F, 0.9F * env, 1.2F, id * 11 + i, 0.85F, 0.8F, 1F);
                }

                sparks(cx, cy, cz, rad * 2.6F, (int) (16F * dens), 0.85F, 0.7F, 1F, 0.7F * env, 120);
            }
        }

        /* ---------------------------------------------------------- impact frame */
        float im = smooth(0.855F, 0.865F, p) * (1F - smooth(0.88F, 0.9F, p));

        if (im > 0.01F)
        {
            screen(0.13F, 0F, 0.28F, 0.6F * im);

            for (int i = 0; i < 24; i++)
            {
                float y0 = (rnd(i, 130) - 0.5F) * 2F, x0 = (rnd(i, 131) - 0.5F) * 3F;
                float lx = x0 * 0.5F, ly = y0 * 0.5F;

                ribbonC(cx + rx * lx * R, cy + ly * R, cz + rz * lx * R, cx + rx * (lx + 0.5F) * R, cy + ly * R, cz + rz * (lx + 0.5F) * R, R * 0.01F, R * 0.01F, 0.9F, 0.5F, 1F, 0.8F * im, 0.8F * im);
            }
        }
    }
}
