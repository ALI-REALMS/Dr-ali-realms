package com.alirealms.impactfx.client;

import com.alirealms.impactfx.EffectClip;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Drawing helpers shared by the ALI effect fx skills (God Wand inspired: Singularity, Supernova, I am Atomic, Fuga, Silent Gate, Purple).
 * The skills of the God Wand mod (HyIsNoob) are MIT licensed code, but its art / shaders / sounds are all-rights-reserved and are NOT used:
 * every visual here is generated procedurally.
 *
 * All positions are camera relative world coordinates. Colours are premultiplied additive (see Gfx).
 */
final class FxPrim
{
    static Matrix4f m;
    static Matrix4f inv;
    static final Vector3f camRight = new Vector3f();
    static final Vector3f camUp = new Vector3f();
    static float cr, cg, cb, er, eg, eb, gain;
    static int seed;

    /** origin of the effect (camera relative), time in seconds * speed, total length in seconds, progress 0..1, overall size, clip amount */
    static float ox, oy, oz, t, total, prog, K, amount;
    /** the clip settings Radius, Height and Count (the skills decide what they mean) */
    static float radius, height;
    static int count;
    private static final float[] tmp = new float[3];

    private FxPrim() {}

    static void begin(EffectClip clip, Matrix4f base, float x, float y, float z, float rel, int duration, float amnt, Vector3f right, Vector3f up)
    {
        m = base;
        inv = new Matrix4f(base).invert();
        camRight.set(right);
        camUp.set(up);
        PowerRenderer.unpack(clip.core.get(), tmp);
        cr = tmp[0]; cg = tmp[1]; cb = tmp[2];
        PowerRenderer.unpack(clip.edge.get(), tmp);
        er = tmp[0]; eg = tmp[1]; eb = tmp[2];
        K = clip.total.get();
        amount = amnt;
        /* a bigger effect spreads the same light over a larger area: keep it from burning out */
        gain = clip.intensity.get() * amnt * clip.limit.get() / (float) Math.sqrt(Math.max(1F, K));
        seed = clip.seed.get();
        radius = clip.radius.get();
        height = clip.height.get();
        count = clip.count.get();
        ox = x; oy = y; oz = z;
        t = rel / 20F * clip.speed.get();
        total = duration / 20F * clip.speed.get();
        prog = Math.min(1F, Math.max(0F, rel / duration));
        Gfx.begin();
    }

    static void end()
    {
        Gfx.end();
    }

    static float clamp01(float v)
    {
        return Math.max(0F, Math.min(1F, v));
    }

    static float smooth(float a, float b, float v)
    {
        float k = clamp01((v - a) / (b - a));

        return k * k * (3F - 2F * k);
    }

    static float rnd(int i, int k)
    {
        return PowerRenderer.hash(seed * 37.1F + i * 12.9898F + k * 78.233F);
    }

    /** colour between the core (0) and edge (1) colour */
    static void vert(float x, float y, float z, float tt, float a)
    {
        Gfx.v(m, x, y, z, cr + (er - cr) * tt, cg + (eg - cg) * tt, cb + (eb - cb) * tt, a * gain);
    }

    /** white hot version of the core colour */
    static void hot(float x, float y, float z, float a)
    {
        Gfx.v(m, x, y, z, 0.75F + cr * 0.25F, 0.75F + cg * 0.25F, 0.75F + cb * 0.25F, a * gain);
    }

    /** explicit colour */
    static void rgb(float x, float y, float z, float r, float g, float b, float a)
    {
        Gfx.v(m, x, y, z, r, g, b, a * gain);
    }

    /** camera facing ribbon between two points, explicit colour */
    static void ribbonC(float ax, float ay, float az, float bx, float by, float bz, float w0, float w1, float r, float g, float b, float a0, float a1)
    {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float mx = (ax + bx) * 0.5F, my = (ay + by) * 0.5F, mz = (az + bz) * 0.5F;
        float sx = dy * mz - dz * my, sy = dz * mx - dx * mz, sz = dx * my - dy * mx;
        float l = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);

        if (l < 1e-6F)
        {
            return;
        }

        sx /= l; sy /= l; sz /= l;

        rgb(ax - sx * w0, ay - sy * w0, az - sz * w0, r, g, b, a0);
        rgb(ax + sx * w0, ay + sy * w0, az + sz * w0, r, g, b, a0);
        rgb(bx + sx * w1, by + sy * w1, bz + sz * w1, r, g, b, a1);
        rgb(bx - sx * w1, by - sy * w1, bz - sz * w1, r, g, b, a1);
    }

    /** camera facing ribbon in the core/edge colours (tt = 0 core .. 1 edge) */
    static void ribbon(float ax, float ay, float az, float bx, float by, float bz, float w0, float w1, float tt, float a0, float a1)
    {
        ribbonC(ax, ay, az, bx, by, bz, w0, w1, cr + (er - cr) * tt, cg + (eg - cg) * tt, cb + (eb - cb) * tt, a0, a1);
    }

    /** soft camera facing glow in an explicit colour */
    static void glowC(float x, float y, float z, float size, float r, float g, float b, float alpha)
    {
        if (alpha <= 0.002F || size <= 0F)
        {
            return;
        }

        int n = 10;

        for (int i = 0; i < n; i++)
        {
            float a0 = (float) (i * Math.PI * 2 / n), a1 = (float) ((i + 1) * Math.PI * 2 / n);
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

            rgb(x, y, z, r, g, b, alpha);
            rgb(x, y, z, r, g, b, alpha);
            rgb(x + (camRight.x * c1 + camUp.x * s1) * size, y + (camRight.y * c1 + camUp.y * s1) * size, z + (camRight.z * c1 + camUp.z * s1) * size, r, g, b, 0F);
            rgb(x + (camRight.x * c0 + camUp.x * s0) * size, y + (camRight.y * c0 + camUp.y * s0) * size, z + (camRight.z * c0 + camUp.z * s0) * size, r, g, b, 0F);
        }
    }

    /** soft camera facing glow in the effect colours (tt 0 core .. 1 edge) */
    static void glow(float x, float y, float z, float size, float tt, float alpha)
    {
        glowC(x, y, z, size, cr + (er - cr) * tt, cg + (eg - cg) * tt, cb + (eb - cb) * tt, alpha);
    }

    /** camera facing ring (a halo around a point), explicit colour */
    static void haloC(float x, float y, float z, float r0, float r1, float r, float g, float b, float a0, float a1, int seg)
    {
        for (int i = 0; i < seg; i++)
        {
            float p0 = (float) (i * Math.PI * 2 / seg), p1 = (float) ((i + 1) * Math.PI * 2 / seg);
            float c0 = (float) Math.cos(p0), s0 = (float) Math.sin(p0), c1 = (float) Math.cos(p1), s1 = (float) Math.sin(p1);

            rgb(x + (camRight.x * c0 + camUp.x * s0) * r0, y + (camRight.y * c0 + camUp.y * s0) * r0, z + (camRight.z * c0 + camUp.z * s0) * r0, r, g, b, a0);
            rgb(x + (camRight.x * c0 + camUp.x * s0) * r1, y + (camRight.y * c0 + camUp.y * s0) * r1, z + (camRight.z * c0 + camUp.z * s0) * r1, r, g, b, a1);
            rgb(x + (camRight.x * c1 + camUp.x * s1) * r1, y + (camRight.y * c1 + camUp.y * s1) * r1, z + (camRight.z * c1 + camUp.z * s1) * r1, r, g, b, a1);
            rgb(x + (camRight.x * c1 + camUp.x * s1) * r0, y + (camRight.y * c1 + camUp.y * s1) * r0, z + (camRight.z * c1 + camUp.z * s1) * r0, r, g, b, a0);
        }
    }

    /** ring (annulus) in the plane through (cx,cy,cz) with normal (nx,ny,nz); alpha a0 at the inner and a1 at the outer radius */
    static void ringC(float cx, float cy, float cz, float nx, float ny, float nz, float r0, float r1, float r, float g, float b, float a0, float a1, int seg)
    {
        float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);

        if (nl < 1e-6F)
        {
            return;
        }

        nx /= nl; ny /= nl; nz /= nl;

        /* two axes in the plane */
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

        for (int i = 0; i < seg; i++)
        {
            float p0 = (float) (i * Math.PI * 2 / seg), p1 = (float) ((i + 1) * Math.PI * 2 / seg);
            float c0 = (float) Math.cos(p0), s0 = (float) Math.sin(p0), c1 = (float) Math.cos(p1), s1 = (float) Math.sin(p1);

            rgb(cx + (ux * c0 + vx * s0) * r0, cy + (uy * c0 + vy * s0) * r0, cz + (uz * c0 + vz * s0) * r0, r, g, b, a0);
            rgb(cx + (ux * c0 + vx * s0) * r1, cy + (uy * c0 + vy * s0) * r1, cz + (uz * c0 + vz * s0) * r1, r, g, b, a1);
            rgb(cx + (ux * c1 + vx * s1) * r1, cy + (uy * c1 + vy * s1) * r1, cz + (uz * c1 + vz * s1) * r1, r, g, b, a1);
            rgb(cx + (ux * c1 + vx * s1) * r0, cy + (uy * c1 + vy * s1) * r0, cz + (uz * c1 + vz * s1) * r0, r, g, b, a0);
        }
    }

    /** flat horizontal ring in the effect colours */
    static void flatRing(float cx, float cy, float cz, float r0, float r1, float a0, float a1, float tt, int seg)
    {
        ringC(cx, cy, cz, 0F, 1F, 0F, r0, r1, cr + (er - cr) * tt, cg + (eg - cg) * tt, cb + (eb - cb) * tt, a0, a1, seg);
    }

    /** soft flat horizontal disc in an explicit colour (alpha a in the middle, 0 at the rim) */
    static void flatDiscC(float cx, float cy, float cz, float rad, float r, float g, float b, float a, int seg)
    {
        for (int i = 0; i < seg; i++)
        {
            float p0 = (float) (i * Math.PI * 2 / seg), p1 = (float) ((i + 1) * Math.PI * 2 / seg);

            rgb(cx, cy, cz, r, g, b, a);
            rgb(cx, cy, cz, r, g, b, a);
            rgb(cx + (float) Math.cos(p1) * rad, cy, cz + (float) Math.sin(p1) * rad, r, g, b, 0F);
            rgb(cx + (float) Math.cos(p0) * rad, cy, cz + (float) Math.sin(p0) * rad, r, g, b, 0F);
        }
    }

    /** line on the ground plane between two polar points (radius, angle) around the centre */
    static void flatLine(float cx, float cy, float cz, float r0, float ang0, float r1, float ang1, float w, float a, float tt)
    {
        ribbon(cx + (float) Math.cos(ang0) * r0, cy, cz + (float) Math.sin(ang0) * r0,
            cx + (float) Math.cos(ang1) * r1, cy, cz + (float) Math.sin(ang1) * r1, w, w, tt, a, a);
    }

    /** a filled screen covering colour (a flash, a tint, a black out). Drawn at the near plane with no depth test. */
    static void screen(float r, float g, float b, float a)
    {
        if (a <= 0.002F)
        {
            return;
        }

        /* a dark flat tint is a black rectangle on screen: dark colours only ever make an edge vignette, never a full cover */
        if (Math.max(r, Math.max(g, b)) < 0.35F)
        {
            screenRadial(r, g, b, 0F, Math.min(a, 0.45F));

            return;
        }

        float z = -0.3F;
        float hx = 3.2F, hy = 2.4F;
        Vector3f[] p = {new Vector3f(-hx, -hy, z), new Vector3f(hx, -hy, z), new Vector3f(hx, hy, z), new Vector3f(-hx, hy, z)};

        for (Vector3f v : p)
        {
            inv.transformPosition(v);
            Gfx.v(m, v.x, v.y, v.z, r, g, b, a);
        }
    }

    /** radial screen vignette / flash: bright at the centre of the screen (or the edge when inward = false) */
    static void screenRadial(float r, float g, float b, float centerA, float edgeA)
    {
        float z = -0.3F;
        int n = 16;

        for (int i = 0; i < n; i++)
        {
            float a0 = (float) (i * Math.PI * 2 / n), a1 = (float) ((i + 1) * Math.PI * 2 / n);
            Vector3f c = new Vector3f(0F, 0F, z);
            Vector3f p0 = new Vector3f((float) Math.cos(a0) * 4.2F, (float) Math.sin(a0) * 3.2F, z);
            Vector3f p1 = new Vector3f((float) Math.cos(a1) * 4.2F, (float) Math.sin(a1) * 3.2F, z);

            inv.transformPosition(c);
            inv.transformPosition(p0);
            inv.transformPosition(p1);
            Gfx.v(m, c.x, c.y, c.z, r, g, b, centerA);
            Gfx.v(m, c.x, c.y, c.z, r, g, b, centerA);
            Gfx.v(m, p1.x, p1.y, p1.z, r, g, b, edgeA);
            Gfx.v(m, p0.x, p0.y, p0.z, r, g, b, edgeA);
        }
    }

    /** a glowing sphere: hot core, soft body and a bright rim (camera facing) */
    static void orb(float x, float y, float z, float rad, float r, float g, float b, float a)
    {
        glowC(x, y, z, rad * 2.2F, r, g, b, 0.35F * a);
        haloC(x, y, z, 0F, rad * 0.8F, r * 0.8F, g * 0.8F, b * 0.8F, 0.9F * a, 0.7F * a, 20);
        haloC(x, y, z, rad * 0.7F, rad, r, g, b, 0.7F * a, 0.95F * a, 20);
        haloC(x, y, z, rad, rad * 1.18F, r, g, b, 0.9F * a, 0F, 20);
        glowC(x, y, z, rad * 0.7F, 1F, 1F, 1F, 0.95F * a);
    }

    /** a long straight light beam (a ribbon with a hot core) */
    static void beam(float ax, float ay, float az, float bx, float by, float bz, float w, float a, float r, float g, float b)
    {
        ribbonC(ax, ay, az, bx, by, bz, w, w, r, g, b, a * 0.45F, a * 0.45F);
        ribbonC(ax, ay, az, bx, by, bz, w * 0.4F, w * 0.4F, 0.8F + r * 0.2F, 0.8F + g * 0.2F, 0.8F + b * 0.2F, a, a);
    }

    /** a jagged lightning line between two points */
    static void bolt(float ax, float ay, float az, float bx, float by, float bz, float w, float a, float jag, int id, float r, float g, float b)
    {
        int n = 9;
        float px = ax, py = ay, pz = az;
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);

        for (int i = 1; i <= n; i++)
        {
            float f = (float) i / n;
            float nx = ax + dx * f, ny = ay + dy * f, nz = az + dz * f;

            if (i < n)
            {
                float amp = len * jag * 0.08F;

                nx += (rnd(id * 31 + i, 90) - 0.5F) * amp;
                ny += (rnd(id * 31 + i, 91) - 0.5F) * amp;
                nz += (rnd(id * 31 + i, 92) - 0.5F) * amp;
            }

            ribbonC(px, py, pz, nx, ny, nz, w, w, r, g, b, a, a);
            px = nx; py = ny; pz = nz;
        }
    }
}
