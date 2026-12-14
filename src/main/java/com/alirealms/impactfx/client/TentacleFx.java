package com.alirealms.impactfx.client;

/**
 * Shadow aura: dark curling tentacles and thorns that grow out of the character, with a red haze behind.
 * Procedural geometry (normal blending for the dark parts), idea taken from a reference video.
 */
final class TentacleFx
{
    private static final float TAU = (float) (Math.PI * 2.0);
    private static final int SEGS = 20;
    private static boolean hideBody = true;
    private static final float[] RIM = {0.32F, 0.012F, 0.008F};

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
    static void run(float ox, float oy, float oz, float time, float height, float scale, int count, int seed, float bodyW, float gain, float yaw, boolean hide)
    {
        float H = Math.max(0.3F, height);
        int n = Math.max(1, Math.min(60, count));
        /* everything is black: the aura colours of the clip are ignored on purpose */
        hideBody = hide;
        float[] dark = {0.012F, 0F, 0F};
        float alpha = Math.min(1F, 0.97F * gain);
        /* direction of the character's back (a third of the tentacles grow out of it) */
        float backAng = (float) Math.atan2(-Math.cos(Math.toRadians(yaw)), Math.sin(Math.toRadians(yaw)));
        float scr = PowerRenderer.cr, scg = PowerRenderer.cg, scb = PowerRenderer.cb, ser = PowerRenderer.er, seg = PowerRenderer.eg, seb = PowerRenderer.eb;

        PowerRenderer.cr = 0.02F; PowerRenderer.cg = 0F; PowerRenderer.cb = 0F;
        PowerRenderer.er = 0F; PowerRenderer.eg = 0F; PowerRenderer.eb = 0F;

        Gfx.depth(true);
        Gfx.blendNormal();

        /* ---- dark tentacles rooted on the body surface ---- */
        Gfx.begin();

        for (int i = 0; i < n; i++)
        {
            tentacle(i, ox, oy, oz, time, H, scale, seed, bodyW, dark, alpha, backAng);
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

    private static void tentacle(int i, float ox, float oy, float oz, float time, float H, float scale, int seed, float bodyW, float[] c, float alpha, float backAng)
    {
        /* fixed in the world around the body (they do not follow the camera); every third one grows out of the back, spreading to both sides and up */
        /* slots around the character (relative to where it faces, so they stay on the same part of the body whatever the camera does):
           back, left, right, and every fourth one anywhere. The sides are the ones that stay visible next to the body from the front. */
        int slot = i % 4;
        boolean back = slot == 1;
        float jit = (h(i * 2.1F + seed) - 0.5F) * 0.9F;
        float ang = slot == 0 ? h(i * 2.1F + seed) * TAU : backAng + (slot == 1 ? 0F : slot == 2 ? 1.5708F : -1.5708F) + jit;
        float rootH = H * (0.12F + 0.78F * h(i * 3.7F + seed));
        float rootR = halfW(rootH / H, H) * 0.6F;
        float px = ox + (float) Math.cos(ang) * rootR;
        float py = oy + rootH;
        float pz = oz + (float) Math.sin(ang) * rootR;

        float el = (h(i * 5.3F + seed) - (back ? 0.3F : 0.45F)) * 1.7F;
        float dx = (float) (Math.cos(el) * Math.cos(ang));
        float dy = (float) Math.sin(el);
        float dz = (float) (Math.cos(el) * Math.sin(ang));

        /* bend axis: perpendicular to the direction, random */
        float rx = h(i * 7.9F + seed) - 0.5F, ry = h(i * 8.3F + seed) - 0.5F, rz = h(i * 9.7F + seed) - 0.5F;
        float ax = dy * rz - dz * ry, ay = dz * rx - dx * rz, az = dx * ry - dy * rx;
        float al = (float) Math.sqrt(ax * ax + ay * ay + az * az);

        if (al < 1e-4F)
        {
            return;
        }

        ax /= al; ay /= al; az /= al;

        float grow = ease(time * 1.5F - h(i * 1.9F + seed) * 0.6F);

        if (grow <= 0.01F)
        {
            return;
        }

        float L = H * (0.4F + 0.6F * h(i * 4.1F + seed)) * scale * (back ? 1.3F : 1F) * grow;
        float w0 = 0.042F * H * scale * (0.7F + 0.5F * h(i * 6.1F + seed));
        float total = (0.8F + 1.9F * h(i * 11.3F + seed)) * (h(i * 12.7F + seed) < 0.5F ? -1F : 1F);
        float ds = L / SEGS;
        float dx0 = dx, dy0 = dy, dz0 = dz;

        /* pass 0: a dark red rim so the black tentacles can be read against a black sky; pass 1: the black body */
        for (int pass = 0; pass < 2; pass++)
        {
        dx = dx0; dy = dy0; dz = dz0;
        float x = px, y = py, z = pz;
        float[] prev = null;
        float[] col = pass == 0 ? RIM : c;
        float wm = pass == 0 ? 2.2F : 1F;
        float am = pass == 0 ? 0.55F : 1F;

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

            sx = sx / sl * w * wm; sy = sy / sl * w * wm; sz = sz / sl * w * wm;

            float[] cur = {x - sx, y - sy, z - sz, x + sx, y + sy, z + sz};

            if (prev != null && !hidden(cur, ox, oy, oz, H, bodyW) && !hidden(prev, ox, oy, oz, H, bodyW))
            {
                float a0 = alpha * am * (1F - Math.max(0F, u - 0.9F) * 4F);

                Gfx.v(PowerRenderer.m, prev[0], prev[1], prev[2], col[0], col[1], col[2], alpha * am);
                Gfx.v(PowerRenderer.m, prev[3], prev[4], prev[5], col[0], col[1], col[2], alpha * am);
                Gfx.v(PowerRenderer.m, cur[3], cur[4], cur[5], col[0], col[1], col[2], a0);
                Gfx.v(PowerRenderer.m, cur[0], cur[1], cur[2], col[0], col[1], col[2], a0);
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
    }

    /**
     * The character does not write depth for this pass (shader packs), so anything that is over the body on screen would look like it
     * goes through it. Segments that fall inside the body's screen rectangle are simply not drawn.
     */
    private static boolean hidden(float[] q, float ox, float oy, float oz, float H, float bodyW)
    {
        return inside((q[0] + q[3]) * 0.5F, (q[1] + q[4]) * 0.5F, (q[2] + q[5]) * 0.5F, ox, oy, oz, H, bodyW);
    }

    /** camera relative point to normalized screen coordinates (false when it is behind the camera) */
    private static boolean ndc(float x, float y, float z, float[] out)
    {
        org.joml.Vector4f v = new org.joml.Vector4f(x, y, z, 1F);

        PowerRenderer.m.transform(v);
        com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix().transform(v);

        if (v.w <= 1e-4F)
        {
            return false;
        }

        out[0] = v.x / v.w;
        out[1] = v.y / v.w;

        return true;
    }

    /** half width of the body at a height (u = 0 at the feet, 1 at the head top): legs, torso with the arms, head */
    private static float halfW(float u, float H)
    {
        return H * (u < 0.37F ? 0.15F : u < 0.83F ? 0.29F : 0.15F);
    }

    /** is this point inside the body's outline on the screen (perspective correct, follows legs / torso / head) */
    private static boolean inside(float x, float y, float z, float ox, float oy, float oz, float H, float bodyW)
    {
        if (!hideBody)
        {
            return false;
        }

        float[] p = new float[2], f = new float[2], t = new float[2], s = new float[2], c = new float[2];

        if (!ndc(x, y, z, p))
        {
            return false;
        }

        float u = (y - oy) / H;
        float hw = halfW(u, H) * 1.03F;

        if (!ndc(ox, oy - 0.03F, oz, f) || !ndc(ox, oy + H * 1.03F, oz, t) || !ndc(ox, y, oz, c) || !ndc(ox + PowerRenderer.camRight.x * hw, y, oz + PowerRenderer.camRight.z * hw, s))
        {
            return false;
        }

        float hwN = Math.abs(s[0] - c[0]);
        float y0 = Math.min(f[1], t[1]), y1 = Math.max(f[1], t[1]);

        return Math.abs(p[0] - c[0]) < hwN && p[1] > y0 && p[1] < y1;
    }

    private static float ndcX(float x, float y, float z)
    {
        float[] o = new float[2];

        return ndc(x, y, z, o) ? o[0] : 0F;
    }

    /** short sharp thorn around the body outline */
    private static void thorn(int i, float ox, float oy, float oz, float time, float H, float scale, int seed, float bodyW, float[] c, float alpha)
    {
        float ang = h(i * 2.9F + seed + 50F) * TAU;
        float py = oy + H * (0.05F + 1.0F * h(i * 3.1F + seed + 50F));
        float r = halfW((py - oy) / H, H) * (0.9F + 0.4F * h(i * 4.7F + seed));
        float px = ox + (float) Math.cos(ang) * r;
        float pz = oz + (float) Math.sin(ang) * r;
        float flick = 0.75F + 0.25F * (float) Math.sin(time * 9F + i * 2.3F);
        float len = H * 0.22F * scale * (0.4F + h(i * 6.7F + seed)) * flick * ease(time * 2F);
        float up = 0.3F + 0.7F * h(i * 8.1F + seed);
        float dx = (float) Math.cos(ang) * 0.8F, dy = up, dz = (float) Math.sin(ang) * 0.8F;
        float dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);

        dx /= dl; dy /= dl; dz /= dl;

        if (inside(px, py, pz, ox, oy, oz, H, bodyW) || inside(px + dx * len, py + dy * len, pz + dz * len, ox, oy, oz, H, bodyW))
        {
            return;
        }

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
