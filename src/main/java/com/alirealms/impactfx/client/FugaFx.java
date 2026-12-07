// DEFAULTS radius=18 height=40 count=60 core=0xFFE08A edge=0xFF6A00
package com.alirealms.impactfx.client;

/**
 * Fuga (God Wand inspired, MIT code; art is procedural). Scenes over the clip:
 * 0.00-0.26 black out with gold sparks around the caster, 0.22-0.46 fire bursts on the ground with purple radial lines and swirling flames,
 * 0.46-0.50 white flash, 0.50-0.70 a giant fireball sun hangs in the sky over a glowing horizon, 0.70-0.84 flame pillar with ground rings,
 * 0.84-0.88 white flash, 0.88-1.00 smoke, debris and embers.
 */
final class FugaFx
{
    private static final float TAU = 6.2831853F;

    private FugaFx() {}

    static void draw()
    {
        float K = FxPrim.K;
        float R = FxPrim.radius * K;
        float H = FxPrim.height * K;
        float dens = Math.max(0.2F, FxPrim.count / 60F);
        float p = FxPrim.prog;
        float t = FxPrim.t;
        float cx = FxPrim.ox, cy = FxPrim.oy, cz = FxPrim.oz;

        sparks(cx, cy, cz, K, p, t, dens);
        groundFire(cx, cy, cz, R, K, p, t, dens);
        sun(cx, cy, cz, R, H, K, p, t);
        pillar(cx, cy, cz, R, H, K, p, t, dens);
        blast(cx, cy, cz, R, H, K, p, t, dens);
        aftermath(cx, cy, cz, R, H, K, p, t, dens);

        /* black out at the start, white flashes between the scenes */
        FxPrim.screenRadial(0.05F, 0.02F, 0F, 0F, 0.4F * (1F - FxPrim.smooth(0.2F, 0.3F, p)));
        FxPrim.screen(1F, 0.95F, 0.8F, 0.45F * flash(p, 0.46F, 0.50F) + 0.45F * flash(p, 0.84F, 0.9F));
        FxPrim.screenRadial(1F, 0.5F, 0.15F, 0F, 0.35F * FxPrim.smooth(0.5F, 0.56F, p) * (1F - FxPrim.smooth(0.8F, 0.9F, p)));
    }

    private static float flash(float p, float a, float b)
    {
        float m = (a + b) * 0.5F;

        return p < a || p > b ? 0F : p < m ? (p - a) / (m - a) : (b - p) / (b - m);
    }

    /** gold sparks around the caster */
    private static void sparks(float cx, float cy, float cz, float K, float p, float t, float dens)
    {
        float a = FxPrim.smooth(0.02F, 0.1F, p) * (1F - FxPrim.smooth(0.5F, 0.62F, p));

        if (a <= 0.01F)
        {
            return;
        }

        int n = (int) (70 * dens);

        for (int i = 0; i < n; i++)
        {
            float life = 2.5F;
            float ph = (t * 0.7F + FxPrim.rnd(i, 1) * life) % life / life;
            float an = FxPrim.rnd(i, 2) * TAU + ph * 1.5F;
            float rr = (0.4F + 2.2F * FxPrim.rnd(i, 3)) * K;
            float tw = 0.5F + 0.5F * (float) Math.sin(t * 8F + i * 1.7F);

            FxPrim.glowC(cx + (float) Math.cos(an) * rr, cy + (0.4F + ph * 3.5F) * K, cz + (float) Math.sin(an) * rr, 0.06F * K * (0.5F + FxPrim.rnd(i, 4)), 1F, 0.8F, 0.35F, 0.9F * a * tw * (float) Math.sin(ph * Math.PI));
        }

        FxPrim.glowC(cx, cy + 1.1F * K, cz, 1.6F * K, 1F, 0.75F, 0.3F, 0.25F * a);
    }

    /** fire on the ground, purple radial lines, swirling flame streaks */
    private static void groundFire(float cx, float cy, float cz, float R, float K, float p, float t, float dens)
    {
        float g = FxPrim.smooth(0.2F, 0.4F, p);
        float fade = 1F - FxPrim.smooth(0.46F, 0.52F, p);

        if (g <= 0.01F || fade <= 0.01F)
        {
            return;
        }

        float a = g * fade;
        float rad = R * 0.75F * g;

        FxPrim.flatDiscC(cx, cy + 0.05F, cz, rad, 1F, 0.55F, 0.1F, 0.6F * a, 32);
        FxPrim.flatDiscC(cx, cy + 0.06F, cz, rad * 0.45F, 1F, 0.8F, 0.3F, 0.5F * a, 24);

        /* purple radial lines on the floor */
        int lines = (int) (28 * dens);

        for (int i = 0; i < lines; i++)
        {
            float an = i * TAU / lines + 0.1F * (float) Math.sin(i * 3F);
            float l0 = rad * 0.15F, l1 = rad * (0.9F + 0.6F * FxPrim.rnd(i, 2));

            FxPrim.ribbonC(cx + (float) Math.cos(an) * l0, cy + 0.08F, cz + (float) Math.sin(an) * l0,
                cx + (float) Math.cos(an) * l1, cy + 0.08F, cz + (float) Math.sin(an) * l1, 0.06F * K, 0.02F * K, 0.75F, 0.35F, 1F, 0.8F * a, 0F);
        }

        /* flames: glow clusters rising from the ring */
        int flames = (int) (36 * dens);

        for (int i = 0; i < flames; i++)
        {
            float an = FxPrim.rnd(i, 5) * TAU + t * 0.5F;
            float rr = rad * (0.2F + 0.8F * (float) Math.sqrt(FxPrim.rnd(i, 6)));
            float ph = (t * 1.3F + FxPrim.rnd(i, 7)) % 1F;
            float hh = (0.5F + 3.5F * ph) * K;

            FxPrim.glowC(cx + (float) Math.cos(an) * rr, cy + hh * 0.5F, cz + (float) Math.sin(an) * rr, (1F + 1.6F * (1F - ph)) * K, 1F, 0.45F + 0.3F * (1F - ph), 0.08F, 0.35F * a * (1F - ph));
        }

        /* swirling streaks */
        int sw = (int) (14 * dens);

        for (int i = 0; i < sw; i++)
        {
            float an = FxPrim.rnd(i, 9) * TAU + t * 2.2F;
            float r0 = rad * (0.15F + 0.5F * FxPrim.rnd(i, 10));
            float hh = (0.2F + 2.2F * FxPrim.rnd(i, 11)) * K;
            float x0 = cx + (float) Math.cos(an) * r0, z0 = cz + (float) Math.sin(an) * r0;
            float x1 = cx + (float) Math.cos(an - 0.7F) * r0 * 1.25F, z1 = cz + (float) Math.sin(an - 0.7F) * r0 * 1.25F;

            FxPrim.ribbonC(x0, cy + hh, z0, x1, cy + hh * 0.7F, z1, 0.07F * K, 0.01F * K, 1F, 0.75F, 0.25F, 0.8F * a, 0F);
        }
    }

    /** the giant fireball hanging in the sky over a glowing horizon */
    private static void sun(float cx, float cy, float cz, float R, float H, float K, float p, float t)
    {
        float a = FxPrim.smooth(0.5F, 0.56F, p) * (1F - FxPrim.smooth(0.72F, 0.8F, p));

        if (a <= 0.01F)
        {
            return;
        }

        float rise = FxPrim.smooth(0.5F, 0.7F, p);
        float sy = cy + H * (1.1F - 0.25F * rise);
        float sr = R * (1.0F + 0.15F * rise);

        FxPrim.glowC(cx, sy, cz, sr * 1.9F, 1F, 0.35F, 0.12F, 0.35F * a);
        FxPrim.glowC(cx, sy, cz, sr * 1.25F, 1F, 0.6F, 0.15F, 0.45F * a);
        FxPrim.glowC(cx, sy, cz, sr * 0.8F, 1F, 0.85F, 0.35F, 0.55F * a);

        /* surface cells */
        for (int i = 0; i < 14; i++)
        {
            float an = FxPrim.rnd(i, 30) * TAU, rr = sr * 0.55F * (float) Math.sqrt(FxPrim.rnd(i, 31));
            float ax = (float) Math.cos(an) * rr, ay = (float) Math.sin(an) * rr;

            FxPrim.glowC(cx + FxPrim.camRight.x * ax + FxPrim.camUp.x * ay, sy + FxPrim.camRight.y * ax + FxPrim.camUp.y * ay, cz + FxPrim.camRight.z * ax + FxPrim.camUp.z * ay,
                sr * 0.22F, 1F, 0.95F, 0.6F, 0.2F * a * (0.6F + 0.4F * (float) Math.sin(t * 2F + i)));
        }

        /* glowing horizon line and light cast on the ground */
        FxPrim.flatDiscC(cx, cy + 0.05F, cz, R * 2.2F, 1F, 0.5F, 0.12F, 0.3F * a, 36);

        /* falling embers */
        for (int i = 0; i < 24; i++)
        {
            float ph = (t * 0.5F + FxPrim.rnd(i, 32)) % 1F;
            float an = FxPrim.rnd(i, 33) * TAU, rr = R * 1.6F * (float) Math.sqrt(FxPrim.rnd(i, 34));

            FxPrim.ribbonC(cx + (float) Math.cos(an) * rr, cy + H * (1F - ph), cz + (float) Math.sin(an) * rr, cx + (float) Math.cos(an) * rr, cy + H * (1F - ph) + 1.2F * K, cz + (float) Math.sin(an) * rr,
                0.05F * K, 0.01F * K, 1F, 0.7F, 0.3F, 0.7F * a, 0F);
        }
    }

    /** the flame pillar with ripples on the ground */
    private static void pillar(float cx, float cy, float cz, float R, float H, float K, float p, float t, float dens)
    {
        float a = FxPrim.smooth(0.7F, 0.76F, p) * (1F - FxPrim.smooth(0.82F, 0.86F, p));

        if (a <= 0.01F)
        {
            return;
        }

        float w = R * 0.14F;

        /* rising tongues */
        int n = (int) (24 * dens);

        for (int i = 0; i < n; i++)
        {
            float ph = (t * 1.6F + FxPrim.rnd(i, 40)) % 1F;
            float an = FxPrim.rnd(i, 41) * TAU, rr = w * 0.8F * FxPrim.rnd(i, 42) * (1F - ph * 0.6F);
            float py = cy + ph * H * 0.8F;

            FxPrim.glowC(cx + (float) Math.cos(an + t) * rr, py, cz + (float) Math.sin(an + t) * rr, w * (1.4F - 0.7F * ph), 1F, 0.5F + 0.3F * (1F - ph), 0.1F, 0.32F * a * (1F - ph * 0.7F));
        }

        FxPrim.ribbonC(cx, cy, cz, cx, cy + H * 0.85F, cz, w * 0.9F, w * 0.25F, 1F, 0.55F, 0.12F, 0.35F * a, 0F);
        FxPrim.ribbonC(cx, cy, cz, cx, cy + H * 0.8F, cz, w * 0.35F, w * 0.1F, 1F, 0.9F, 0.5F, 0.6F * a, 0F);

        /* ground ripples */
        for (int i = 0; i < 4; i++)
        {
            float ph = (t * 0.8F + i * 0.25F) % 1F;
            float rr = R * (0.25F + 1.4F * ph);

            FxPrim.flatRing(cx, cy + 0.06F, cz, rr, rr + 0.35F * K, 0.8F * a * (1F - ph), 0.8F * a * (1F - ph), 0.1F, 40);
        }

        FxPrim.glowC(cx, cy + 0.6F * K, cz, R * 0.5F, 1F, 0.55F, 0.12F, 0.4F * a);
    }


    /** the explosion itself: a fast fireball bloom, a mushroom of fire, a ground shock wave and a ring of dust */
    private static void blast(float cx, float cy, float cz, float R, float H, float K, float p, float t, float dens)
    {
        float e = (p - 0.47F) / 0.4F;

        if (e <= 0F || e >= 1F)
        {
            return;
        }

        float grow = 1F - (1F - e) * (1F - e) * (1F - e);
        float fade = 1F - FxPrim.smooth(0.55F, 1F, e);
        float rise = H * 0.35F * grow;

        /* fireball: layered hot lobes, white yellow orange red from the middle to the edge */
        int n = (int) (22 * dens);

        for (int i = 0; i < n; i++)
        {
            float an = FxPrim.rnd(i, 70) * TAU, up = FxPrim.rnd(i, 71);
            float rr = R * 0.5F * grow * (float) Math.sqrt(FxPrim.rnd(i, 72));
            float lx = cx + (float) Math.cos(an) * rr, lz = cz + (float) Math.sin(an) * rr;
            float ly = cy + (0.15F + up * 0.8F) * (R * 0.5F * grow) + rise * up;
            float sz = R * (0.22F + 0.25F * FxPrim.rnd(i, 73)) * (0.4F + 0.6F * grow);
            float heat = 1F - e;

            FxPrim.glowC(lx, ly, lz, sz, 1F, 0.35F + 0.4F * heat, 0.05F + 0.3F * heat * heat, 0.3F * fade);
        }

        FxPrim.orb(cx, cy + R * 0.25F * grow + rise * 0.3F, cz, R * 0.32F * (0.5F + grow), 1F, 0.8F - 0.4F * e, 0.35F - 0.25F * e, 0.9F * fade);

        /* shock wave on the ground and an expanding dome ring */
        float sr = R * 2.4F * grow;

        FxPrim.flatRing(cx, cy + 0.07F, cz, sr * 0.92F, sr, 0.9F * fade * 0.2F, 0.9F * fade, 0.2F, 56);
        FxPrim.flatRing(cx, cy + 0.07F, cz, sr, sr * 1.08F, 0.9F * fade, 0F, 0.3F, 56);
        FxPrim.flatDiscC(cx, cy + 0.06F, cz, sr, 1F, 0.45F, 0.1F, 0.35F * fade, 40);

        /* radial flame streaks thrown outwards */
        int m = (int) (30 * dens);

        for (int i = 0; i < m; i++)
        {
            float an = i * TAU / m + FxPrim.rnd(i, 74) * 0.2F;
            float l0 = sr * 0.55F, l1 = sr * (0.9F + 0.3F * FxPrim.rnd(i, 75));

            FxPrim.ribbonC(cx + (float) Math.cos(an) * l0, cy + 0.2F * K, cz + (float) Math.sin(an) * l0, cx + (float) Math.cos(an) * l1, cy + (0.4F + FxPrim.rnd(i, 76)) * K, cz + (float) Math.sin(an) * l1,
                0.18F * K, 0.03F * K, 1F, 0.7F, 0.25F, 0.8F * fade, 0F);
        }
    }

    /** smoke, debris and embers after the blast */
    private static void aftermath(float cx, float cy, float cz, float R, float H, float K, float p, float t, float dens)
    {
        float a = FxPrim.smooth(0.88F, 0.94F, p) * (1F - FxPrim.smooth(0.97F, 1F, p) * 0.6F);

        if (a <= 0.01F)
        {
            return;
        }

        float e = FxPrim.smooth(0.88F, 1F, p);

        /* a dark smoke dome (dark colours darken with the premultiplied blend) */
        FxPrim.glowC(cx, cy + H * 0.5F, cz, R * (1.4F + e), 0.55F, 0.3F, 0.18F, 0.3F * a);
        FxPrim.glowC(cx, cy + H * 0.3F, cz, R * (1.0F + e * 0.6F), 1F, 0.4F, 0.1F, 0.2F * a);

        int n = (int) (60 * dens);

        for (int i = 0; i < n; i++)
        {
            float an = FxPrim.rnd(i, 50) * TAU, v = (0.3F + FxPrim.rnd(i, 51)) * R * 1.4F;
            float up = FxPrim.rnd(i, 52) * H * 0.9F;
            float x0 = cx + (float) Math.cos(an) * v * e, z0 = cz + (float) Math.sin(an) * v * e;
            float y0 = cy + up * e - 4F * K * e * e;

            if (y0 < cy)
            {
                continue;
            }

            FxPrim.glowC(x0, y0, z0, 0.2F * K * (0.5F + FxPrim.rnd(i, 53)), 1F, 0.55F, 0.2F, 0.7F * a * (1F - e * 0.5F));
        }

        /* glowing cracks on the ground */
        for (int i = 0; i < (int) (14 * dens); i++)
        {
            float an = FxPrim.rnd(i, 60) * TAU, l = R * (0.4F + 1.2F * FxPrim.rnd(i, 61));

            FxPrim.ribbonC(cx, cy + 0.06F, cz, cx + (float) Math.cos(an) * l * e, cy + 0.06F, cz + (float) Math.sin(an) * l * e, 0.08F * K, 0.02F * K, 1F, 0.45F, 0.1F, 0.7F * a, 0.1F * a);
        }
    }
}
