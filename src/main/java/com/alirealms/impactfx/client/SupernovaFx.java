// DEFAULTS radius=22 height=70 count=60 core=0xFFC8F0 edge=0xFF3C9B
package com.alirealms.impactfx.client;

/**
 * Supernova (God Wand inspired, MIT code; art is procedural). Scenes over the clip:
 * 0.00-0.12 thin pink beam rises to the sky, 0.08-0.40 a torn dark magenta hole grows in the sky with a pink fringe,
 * 0.35-1.00 a black hole with pink accretion spirals opens near the horizon and grows, 0.80-1.00 orange/red heat wave.
 */
final class SupernovaFx
{
    private static final float TAU = 6.2831853F;

    private SupernovaFx() {}

    static void draw()
    {
        float K = FxPrim.K;
        float R = FxPrim.radius * K;
        float H = FxPrim.height * K;
        float dens = Math.max(0.2F, FxPrim.count / 60F);
        float p = FxPrim.prog;
        float t = FxPrim.t;
        float cx = FxPrim.ox, cy = FxPrim.oy, cz = FxPrim.oz;

        beam(cx, cy, cz, H, K, p);
        tear(cx, cy + H, cz, R, K, p, t, dens);
        blackHole(cx, cy + R * 0.2F, cz, R, K, p, t, dens);
        heat(p);
    }

    private static void beam(float cx, float cy, float cz, float H, float K, float p)
    {
        float up = FxPrim.smooth(0F, 0.1F, p);
        float a = up * (1F - FxPrim.smooth(0.3F, 0.42F, p)) * 0.9F;

        if (a <= 0.01F)
        {
            return;
        }

        FxPrim.ribbonC(cx, cy, cz, cx, cy + H * up, cz, 0.18F * K, 0.1F * K, 1F, 0.45F, 0.85F, a, a * 0.5F);
        FxPrim.glowC(cx, cy + 0.2F * K, cz, 1.6F * K, 1F, 0.5F, 0.85F, a * 0.6F);
    }

    /** the dark magenta tear in the sky */
    private static void tear(float x, float y, float z, float R, float K, float p, float t, float dens)
    {
        float g = FxPrim.smooth(0.08F, 0.4F, p);
        float fade = 1F - FxPrim.smooth(0.88F, 1F, p);

        if (g <= 0.01F || fade <= 0.01F)
        {
            return;
        }

        float a = g * fade;
        int n = 36;
        float[] rad = new float[n + 1];

        for (int i = 0; i <= n; i++)
        {
            int k = i % n;
            float jag = 0.65F + 0.5F * FxPrim.rnd(k, 1) + 0.25F * (float) Math.sin(k * 0.9F + t * 0.4F);

            rad[i] = R * 0.9F * g * jag;
        }

        /* soft outer glow */
        FxPrim.glowC(x, y, z, R * 1.5F * g, 0.85F, 0.15F, 0.55F, 0.28F * a);

        /* dark magenta body: fan with a dark centre and a brighter magenta rim */
        for (int i = 0; i < n; i++)
        {
            float a0 = i * TAU / n, a1 = (i + 1) * TAU / n;
            float x0 = x + FxPrim.camRight.x * (float) Math.cos(a0) * rad[i] + FxPrim.camUp.x * (float) Math.sin(a0) * rad[i];
            float y0 = y + FxPrim.camRight.y * (float) Math.cos(a0) * rad[i] + FxPrim.camUp.y * (float) Math.sin(a0) * rad[i];
            float z0 = z + FxPrim.camRight.z * (float) Math.cos(a0) * rad[i] + FxPrim.camUp.z * (float) Math.sin(a0) * rad[i];
            float x1 = x + FxPrim.camRight.x * (float) Math.cos(a1) * rad[i + 1] + FxPrim.camUp.x * (float) Math.sin(a1) * rad[i + 1];
            float y1 = y + FxPrim.camRight.y * (float) Math.cos(a1) * rad[i + 1] + FxPrim.camUp.y * (float) Math.sin(a1) * rad[i + 1];
            float z1 = z + FxPrim.camRight.z * (float) Math.cos(a1) * rad[i + 1] + FxPrim.camUp.z * (float) Math.sin(a1) * rad[i + 1];

            FxPrim.rgb(x, y, z, 0.12F, 0F, 0.08F, 0.95F * a);
            FxPrim.rgb(x, y, z, 0.12F, 0F, 0.08F, 0.95F * a);
            FxPrim.rgb(x1, y1, z1, 0.55F, 0.05F, 0.35F, 0.85F * a);
            FxPrim.rgb(x0, y0, z0, 0.55F, 0.05F, 0.35F, 0.85F * a);

            /* hot pink fringe along the torn edge */
            FxPrim.ribbonC(x0, y0, z0, x1, y1, z1, 0.05F * R * g, 0.05F * R * g, 1F, 0.4F, 0.8F, 0.9F * a, 0.9F * a);
        }

        /* radial streaks inside the tear */
        int rays = (int) (22 * dens);

        for (int i = 0; i < rays; i++)
        {
            float an = FxPrim.rnd(i, 4) * TAU;
            float r1 = rad[(int) (an / TAU * n) % n] * (0.55F + 0.4F * FxPrim.rnd(i, 5));
            float ex = x + (FxPrim.camRight.x * (float) Math.cos(an) + FxPrim.camUp.x * (float) Math.sin(an)) * r1;
            float ey = y + (FxPrim.camRight.y * (float) Math.cos(an) + FxPrim.camUp.y * (float) Math.sin(an)) * r1;
            float ez = z + (FxPrim.camRight.z * (float) Math.cos(an) + FxPrim.camUp.z * (float) Math.sin(an)) * r1;

            FxPrim.ribbonC(x, y, z, ex, ey, ez, 0.01F * R, 0.02F * R, 0.9F, 0.2F, 0.6F, 0.15F * a, 0.45F * a);
        }

        /* stars */
        int stars = (int) (40 * dens);

        for (int i = 0; i < stars; i++)
        {
            float an = FxPrim.rnd(i, 7) * TAU, rr = (float) Math.sqrt(FxPrim.rnd(i, 8)) * R * 0.7F * g;
            float sx = x + (FxPrim.camRight.x * (float) Math.cos(an) + FxPrim.camUp.x * (float) Math.sin(an)) * rr;
            float sy = y + (FxPrim.camRight.y * (float) Math.cos(an) + FxPrim.camUp.y * (float) Math.sin(an)) * rr;
            float sz = z + (FxPrim.camRight.z * (float) Math.cos(an) + FxPrim.camUp.z * (float) Math.sin(an)) * rr;
            float tw = 0.5F + 0.5F * (float) Math.sin(t * 3F + i * 2.1F);

            FxPrim.glowC(sx, sy, sz, 0.05F * R * (0.4F + FxPrim.rnd(i, 9)), 1F, 0.8F, 0.95F, 0.6F * tw * a);
        }
    }

    /** a black disc with a pink halo, spiral arms and rings */
    private static void blackHole(float x, float y, float z, float R, float K, float p, float t, float dens)
    {
        float open = FxPrim.smooth(0.35F, 0.52F, p);
        float fade = 1F - FxPrim.smooth(0.94F, 1F, p);

        if (open <= 0.01F || fade <= 0.01F)
        {
            return;
        }

        float grow = 1F + 3.5F * FxPrim.smooth(0.5F, 0.95F, p);
        float s = R * 0.07F * open * grow;
        float a = fade;

        /* pink halo, then the dark disc itself (black draws dark with the premultiplied blend) */
        FxPrim.glowC(x, y, z, s * 3.2F, 1F, 0.4F, 0.75F, 0.35F * a);
        FxPrim.haloC(x, y, z, s * 1.0F, s * 1.6F, 1F, 0.55F, 0.85F, 0.85F * a, 0F, 28);
        FxPrim.haloC(x, y, z, 0F, s, 0F, 0F, 0F, 1F, 1F, 28);

        /* thin rings */
        for (int i = 0; i < 4; i++)
        {
            float rr = s * (1.7F + i * 0.55F + 0.12F * (float) Math.sin(t * 1.5F + i));

            FxPrim.haloC(x, y, z, rr, rr + s * 0.05F, 1F, 0.6F, 0.9F, 0.55F * a, 0.55F * a, 36);
        }

        /* spiral arms */
        int arms = 4;
        float armGrow = FxPrim.smooth(0.52F, 0.95F, p);

        for (int arm = 0; arm < arms; arm++)
        {
            float a0 = arm * TAU / arms + t * 1.1F;
            int segs = (int) (26 * Math.max(0.6F, dens));
            float px = 0F, py = 0F;
            float[] prev = null;

            for (int i = 0; i <= segs; i++)
            {
                float f = (float) i / segs;
                float ang = a0 + f * 4.2F;
                float rr = s * (1.4F + f * (3F + 7F * armGrow));
                float ax = (float) Math.cos(ang) * rr, ay = (float) Math.sin(ang) * rr;
                float wx = x + FxPrim.camRight.x * ax + FxPrim.camUp.x * ay;
                float wy = y + FxPrim.camRight.y * ax + FxPrim.camUp.y * ay;
                float wz = z + FxPrim.camRight.z * ax + FxPrim.camUp.z * ay;

                if (prev != null)
                {
                    float w0 = s * 0.12F * (1F - (f - 1F / segs)), w1 = s * 0.12F * (1F - f);

                    FxPrim.ribbonC(prev[0], prev[1], prev[2], wx, wy, wz, w0, w1, 1F, 0.45F, 0.75F, 0.75F * (1F - f) * a, 0.75F * (1F - f - 1F / segs) * a);
                }

                prev = new float[] {wx, wy, wz};
            }
        }

        /* long bright streaks that are pulled in at the end */
        float streak = FxPrim.smooth(0.7F, 0.9F, p) * a;

        for (int i = 0; i < 6; i++)
        {
            float an = FxPrim.rnd(i, 20) * TAU, dist = R * (0.6F + 1.2F * FxPrim.rnd(i, 21));
            float ph = (t * 0.6F + FxPrim.rnd(i, 22)) % 1F;
            float rr = dist * (1F - ph);
            float ax = (float) Math.cos(an + ph * 3F) * rr, ay = (float) Math.sin(an + ph * 3F) * rr;
            float bx = (float) Math.cos(an + ph * 3F - 0.35F) * (rr + dist * 0.12F), by = (float) Math.sin(an + ph * 3F - 0.35F) * (rr + dist * 0.12F);

            FxPrim.ribbonC(x + FxPrim.camRight.x * ax + FxPrim.camUp.x * ay, y + FxPrim.camRight.y * ax + FxPrim.camUp.y * ay, z + FxPrim.camRight.z * ax + FxPrim.camUp.z * ay,
                x + FxPrim.camRight.x * bx + FxPrim.camUp.x * by, y + FxPrim.camRight.y * bx + FxPrim.camUp.y * by, z + FxPrim.camRight.z * bx + FxPrim.camUp.z * by,
                s * 0.03F, s * 0.1F, 1F, 0.6F, 0.9F, 0.6F * streak, 0.1F * streak);
        }
    }

    /** the orange / red heat wave of the end */
    private static void heat(float p)
    {
        float h = FxPrim.smooth(0.8F, 0.92F, p) * (1F - FxPrim.smooth(0.96F, 1F, p));

        if (h <= 0.01F)
        {
            return;
        }

        FxPrim.screen(0.85F, 0.28F, 0.06F, 0.3F * h);
        FxPrim.screenRadial(1F, 0.45F, 0.1F, 0.1F * h, 0.3F * h);
    }
}
