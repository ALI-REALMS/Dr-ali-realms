package com.alirealms.impactfx.client;

/**
 * Shadow aura: dark curling tentacles and thorns that grow out of the character, with a red haze behind.
 * Procedural geometry (normal blending for the dark parts), idea taken from a reference video.
 */
final class TentacleFx
{
    private static final float TAU = (float) (Math.PI * 2.0);
    private static final int SEGS = 20;

    private TentacleFx() {}

    private static float h(float x)
    {
        return PowerRenderer.hash(x);
    }

    private static float clamp01(float v)
    {
        return Math.max(0F, Math.min(1F, v));
    }

    private static float ease(float v)
    {
        v = clamp01(v);

        return v * v * (3F - 2F * v);
    }

    /**
     * @param ox,oy,oz  feet of the character (camera relative)
     * @param time      seconds * speed
     * @param height    character height
     * @param scale     size multiplier of the tentacles
     * @param count     number of tentacles
     * @param bodyW     half width of the body
     * @param gain      brightness * envelope
     */
    static void run(float ox, float oy, float oz, float time, float height, float scale, int count, int seed, float bodyW, float gain)
    {
        float H = Math.max(0.3F, height);
        int n = Math.max(1, Math.min(60, count));
        /* everything is black: the aura colours of the clip are ignored on purpose */
        float[] dark = {0.012F, 0F, 0F};
        float alpha = Math.min(1F, 0.97F * gain);
        float scr = PowerRenderer.cr, scg = PowerRenderer.cg, scb = PowerRenderer.cb, ser = PowerRenderer.er, seg = PowerRenderer.eg, seb = PowerRenderer.eb;

        PowerRenderer.cr = 0.02F; PowerRenderer.cg = 0F; PowerRenderer.cb = 0F;
        PowerRenderer.er = 0F; PowerRenderer.eg = 0F; PowerRenderer.eb = 0F;

        /* ---- black smoke halo (normal blending, depth tested so it stays behind / around the body) ---- */
        Gfx.depth(true);
        Gfx.blendNormal();
        Gfx.begin();
        PowerRenderer.glow(ox, oy + H * 0.55F, oz, H * 1.0F * scale, 1F, 0.55F + 0.06F * (float) Math.sin(time * 5F));
        PowerRenderer.glow(ox, oy + H * 0.5F, oz, H * 0.6F * scale, 1F, 0.45F);
        Gfx.end();

        /* ---- dark tentacles rooted on the body surface ---- */
        Gfx.begin();

        for (int i = 0; i < n; i++)
        {
            tentacle(i, ox, oy, oz, time, H, scale, seed, bodyW, dark, alpha);
        }

        int thorns = n * 4;

        for (int i = 0; i < thorns; i++)
        {
            thorn(i, ox, oy, oz, time, H, scale, seed, bodyW, dark, alpha);
        }

        Gfx.end();
        Gfx.blendAdd();

        PowerRenderer.cr = scr; PowerRenderer.cg = scg; PowerRenderer.cb = scb;
        PowerRenderer.er = ser; PowerRenderer.eg = seg; PowerRenderer.eb = seb;
    }

    private static void tentacle(int i, float ox, float oy, float oz, float time, float H, float scale, int seed, float bodyW, float[] c, float alpha)
    {
        /* the tentacles grow from the OUTLINE of the body as the camera sees it (left / right), curling in the screen plane,
           so they never cross the front of the character and read as part of it from every angle */
        float rl = (float) Math.sqrt(PowerRenderer.camRight.x * PowerRenderer.camRight.x + PowerRenderer.camRight.z * PowerRenderer.camRight.z);
        float rx0 = rl > 1e-3F ? PowerRenderer.camRight.x / rl : 1F, rz0 = rl > 1e-3F ? PowerRenderer.camRight.z / rl : 0F;
        float fx0 = -rz0, fz0 = rx0;
        float side = (i % 2 == 0) ? 1F : -1F;
        float rootH = H * (0.12F + 0.78F * h(i * 3.7F + seed));
        float depth = (h(i * 2.1F + seed) - 0.5F) * bodyW * 0.5F;
        float px = ox + rx0 * side * bodyW * 0.9F + fx0 * depth;
        float py = oy + rootH;
        float pz = oz + rz0 * side * bodyW * 0.9F + fz0 * depth;

        float el = (h(i * 5.3F + seed) - 0.45F) * 1.7F;
        float fo = (h(i * 7.9F + seed) - 0.5F) * 0.3F;
        float dx = rx0 * side * (float) Math.cos(el) + fx0 * fo;
        float dy = (float) Math.sin(el);
        float dz = rz0 * side * (float) Math.cos(el) + fz0 * fo;
        float dn = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);

        dx /= dn; dy /= dn; dz /= dn;

        /* bend axis: along the view, so the curl stays in the screen plane */
        float ax = fx0, ay = 0F, az = fz0;

        float grow = ease(time * 1.5F - h(i * 1.9F + seed) * 0.6F);

        if (grow <= 0.01F)
        {
            return;
        }

        float L = H * (0.4F + 0.6F * h(i * 4.1F + seed)) * scale * grow;
        float w0 = 0.042F * H * scale * (0.7F + 0.5F * h(i * 6.1F + seed));
        float total = (0.8F + 1.9F * h(i * 11.3F + seed)) * (h(i * 12.7F + seed) < 0.5F ? -1F : 1F);
        float ds = L / SEGS;
        float x = px, y = py, z = pz;
        float[] prev = null;

        for (int s = 0; s <= SEGS; s++)
        {
            float u = (float) s / SEGS;
            float w = w0 * (1F - u) * (1F - u * 0.35F) + 0.004F * H * (1F - u);
            float vx = -x, vy = -y, vz = -z;
            float sx = dy * vz - dz * vy, sy = dz * vx - dx * vz, sz = dx * vy - dy * vx;
            float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);

            if (sl < 1e-5F)
            {
                break;
            }

            sx = sx / sl * w; sy = sy / sl * w; sz = sz / sl * w;

            float[] cur = {x - sx, y - sy, z - sz, x + sx, y + sy, z + sz};

            if (prev != null)
            {
                float a0 = alpha * (1F - Math.max(0F, u - 0.9F) * 4F);

                Gfx.v(PowerRenderer.m, prev[0], prev[1], prev[2], c[0], c[1], c[2], alpha);
                Gfx.v(PowerRenderer.m, prev[3], prev[4], prev[5], c[0], c[1], c[2], alpha);
                Gfx.v(PowerRenderer.m, cur[3], cur[4], cur[5], c[0], c[1], c[2], a0);
                Gfx.v(PowerRenderer.m, cur[0], cur[1], cur[2], c[0], c[1], c[2], a0);
            }

            prev = cur;

            /* curl more and more towards the tip, plus a slow writhing */
            float turn = total / SEGS * (0.25F + 1.75F * u * u) + 0.09F * (float) Math.sin(time * 2.4F + i * 1.7F + u * 6F);

            /* rotate (dx,dy,dz) around the axis (Rodrigues) */
            float cs = (float) Math.cos(turn), sn = (float) Math.sin(turn);
            float dot = ax * dx + ay * dy + az * dz;
            float cx = ay * dz - az * dy, cy = az * dx - ax * dz, cz = ax * dy - ay * dx;
            float nx = dx * cs + cx * sn + ax * dot * (1F - cs);
            float ny = dy * cs + cy * sn + ay * dot * (1F - cs);
            float nz = dz * cs + cz * sn + az * dot * (1F - cs);

            dx = nx; dy = ny; dz = nz;
            x += dx * ds; y += dy * ds; z += dz * ds;
        }
    }

    /** short sharp thorn around the body outline */
    private static void thorn(int i, float ox, float oy, float oz, float time, float H, float scale, int seed, float bodyW, float[] c, float alpha)
    {
        float rl = (float) Math.sqrt(PowerRenderer.camRight.x * PowerRenderer.camRight.x + PowerRenderer.camRight.z * PowerRenderer.camRight.z);
        float rx0 = rl > 1e-3F ? PowerRenderer.camRight.x / rl : 1F, rz0 = rl > 1e-3F ? PowerRenderer.camRight.z / rl : 0F;
        float sd = h(i * 2.9F + seed + 50F) < 0.5F ? 1F : -1F;
        float py = oy + H * (0.05F + 1.0F * h(i * 3.1F + seed + 50F));
        float r = bodyW * (0.95F + 0.5F * h(i * 4.7F + seed));
        float px = ox + rx0 * sd * r;
        float pz = oz + rz0 * sd * r;
        float flick = 0.75F + 0.25F * (float) Math.sin(time * 9F + i * 2.3F);
        float len = H * 0.22F * scale * (0.4F + h(i * 6.7F + seed)) * flick * ease(time * 2F);
        float up = 0.3F + 0.7F * h(i * 8.1F + seed);
        float dx = rx0 * sd * 0.8F, dy = up, dz = rz0 * sd * 0.8F;
        float dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);

        dx /= dl; dy /= dl; dz /= dl;

        float vx = -px, vy = -py, vz = -pz;
        float sx = dy * vz - dz * vy, sy = dz * vx - dx * vz, sz = dx * vy - dy * vx;
        float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);

        if (sl < 1e-5F)
        {
            return;
        }

        float w = 0.012F * H * scale / sl;

        sx *= w; sy *= w; sz *= w;

        Gfx.v(PowerRenderer.m, px - sx, py - sy, pz - sz, c[0], c[1], c[2], alpha);
        Gfx.v(PowerRenderer.m, px + sx, py + sy, pz + sz, c[0], c[1], c[2], alpha);
        Gfx.v(PowerRenderer.m, px + dx * len, py + dy * len, pz + dz * len, c[0], c[1], c[2], 0F);
        Gfx.v(PowerRenderer.m, px + dx * len, py + dy * len, pz + dz * len, c[0], c[1], c[2], 0F);
    }
}
