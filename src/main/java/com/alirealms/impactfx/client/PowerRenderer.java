package com.alirealms.impactfx.client;

import com.alirealms.impactfx.PowerClip;
import mchorse.bbs_mod.api.client.events.FilmEvents;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;
import mchorse.bbs_mod.utils.pose.Transform;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/** Draws the procedural 3D power effects (additive glow geometry), camera relative. */
public final class PowerRenderer
{
    private static final float TAU = (float) (Math.PI * 2.0);

    /* per-frame draw state */
    static Matrix4f m;
    static Vector3f camRight = new Vector3f();
    static Vector3f camUp = new Vector3f();
    static float cr, cg, cb, er, eg, eb;   // core / edge colors
    static float gain;                      // brightness * envelope

    private PowerRenderer() {}

    public static void init()
    {
        FilmEvents.RENDER_AFTER.register((controller, context) ->
        {
            if (!Compat.shadow())
            {
                render(controller, context);
            }
        });
    }

    static float hash(float x)
    {
        float s = (float) Math.sin(x * 127.1F + 311.7F) * 43758.5453F;

        return s - (float) Math.floor(s);
    }

    static float fract(float x)
    {
        return x - (float) Math.floor(x);
    }

    static void unpack(int rgb, float[] out)
    {
        out[0] = ((rgb >> 16) & 255) / 255F;
        out[1] = ((rgb >> 8) & 255) / 255F;
        out[2] = (rgb & 255) / 255F;
    }

    private static void render(BaseFilmController controller, WorldRenderContext context)
    {
        if (controller == null || controller.film == null || controller.film.camera == null || context.matrixStack() == null)
        {
            return;
        }

        List<PowerClip> clips = controller.film.camera.getClips(PowerClip.class);

        if (clips.isEmpty())
        {
            return;
        }

        int tick = controller.getTick();
        float partial = Gfx.partial(context);
        Vec3d cam = context.camera().getPos();
        MatrixStack stack = context.matrixStack();
        List<Replay> replays = controller.film.replays.getList();
        boolean began = false;

        context.camera().getRotation().transform(1F, 0F, 0F, camRight);
        context.camera().getRotation().transform(0F, 1F, 0F, camUp);
        m = stack.peek().getPositionMatrix();

        Matrix4f base = m;

        for (PowerClip clip : clips)
        {
            m = base;

            if (!clip.enabled.get() || !clip.isInside(tick))
            {
                continue;
            }

            int duration = Math.max(1, clip.duration.get());
            float rel = (tick - clip.tick.get()) + partial;
            float amount = clip.envelope.factorEnabled(duration, rel);

            if (amount <= 0.001F)
            {
                continue;
            }

            int index = clip.actor.get() - 1;

            if (index < 0 || index >= replays.size())
            {
                continue;
            }

            IEntity entity = controller.getEntities().get(replays.get(index).getId());

            if (entity == null)
            {
                continue;
            }

            double x = entity.getPrevX() + (entity.getX() - entity.getPrevX()) * partial;
            double y = entity.getPrevY() + (entity.getY() - entity.getPrevY()) * partial;
            double z = entity.getPrevZ() + (entity.getZ() - entity.getPrevZ()) * partial;

            if (Double.isNaN(x) || Double.isNaN(y) || Double.isNaN(z))
            {
                continue;
            }

            if (!began)
            {
                Gfx.setup();
                began = true;
            }

            Transform xt = clip.xform.get();
            float[] lo = FxXform.local(xt, 0F, 1F, 1F, 0F);
            float ox = (float) (x - cam.x) + clip.offX.get() + lo[0];
            float oy = (float) (y - cam.y) + clip.offY.get() + lo[1];
            float oz = (float) (z - cam.z) + clip.offZ.get() + lo[2];

            m = FxXform.around(base, xt, ox, oy, oz);
            float[] c = new float[3];

            unpack(clip.core.get(), c);
            cr = c[0]; cg = c[1]; cb = c[2];
            unpack(clip.edge.get(), c);
            er = c[0]; eg = c[1]; eb = c[2];
            gain = clip.intensity.get() * amount;

            float time = rel / 20F * clip.speed.get();
            float progress = Math.min(1F, Math.max(0F, rel / duration));

            Gfx.begin();

            switch (clip.type.get())
            {
                case 0: aura(clip, ox, oy, oz, time); break;
                case 1: pillar(clip, ox, oy, oz, time); break;
                case 2: rings(clip, ox, oy, oz, time); break;
                case 3: charge(clip, ox, oy, oz, time); break;
                case 4: burst(clip, ox, oy, oz, time, progress); break;
                case 6: bodyAura(clip, ox, oy, oz, time); break;
                default: ball(clip, ox, oy, oz, time); break;
            }

            Gfx.end();
        }

        if (began)
        {
            Gfx.cleanup();
        }
    }

    /* ------------------------------------------------------------ primitives */

    static void vert(float x, float y, float z, float t, float a)
    {
        /* t: 0 = core color, 1 = edge color */
        Gfx.v(m, x, y, z, cr + (er - cr) * t, cg + (eg - cg) * t, cb + (eb - cb) * t, a * gain);
    }

    /** white-hot vertex (blend of white into the core colour) */
    static void vertHot(float x, float y, float z, float a)
    {
        Gfx.v(m, x, y, z, 0.6F + cr * 0.4F, 0.6F + cg * 0.4F, 0.6F + cb * 0.4F, a * gain);
    }

    /** gaussian-like falloff 0..1 -> alpha factor */
    static float falloff(float r)
    {
        return (float) Math.exp(-3.2F * r * r) * (1F - r * r * r);
    }

    /** camera facing soft glow disc (smooth, bloom-like falloff built from rings) */
    static void glow(float x, float y, float z, float size, float t, float alpha)
    {
        int n = 16;
        int rings = 5;

        for (int k = 0; k < rings; k++)
        {
            float r0 = (float) k / rings, r1 = (float) (k + 1) / rings;
            float f0 = falloff(r0), f1 = k + 1 == rings ? 0F : falloff(r1);
            float tt0 = t * r0, tt1 = t * r1;

            for (int i = 0; i < n; i++)
            {
                float a0 = i * TAU / n, a1 = (i + 1) * TAU / n;
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

                ring(x, y, z, size * r0, c0, s0, tt0, alpha * f0);
                ring(x, y, z, size * r0, c1, s1, tt0, alpha * f0);
                ring(x, y, z, size * r1, c1, s1, tt1, alpha * f1);
                ring(x, y, z, size * r1, c0, s0, tt1, alpha * f1);
            }
        }
    }

    private static void ring(float x, float y, float z, float rad, float c, float s, float t, float a)
    {
        vert(x + (camRight.x * c + camUp.x * s) * rad, y + (camRight.y * c + camUp.y * s) * rad, z + (camRight.z * c + camUp.z * s) * rad, t, a);
    }

    /** flat horizontal glow disc on the ground */
    private static void groundDisc(float x, float y, float z, float radius, float alpha)
    {
        int n = 28;
        int rings = 5;

        for (int k = 0; k < rings; k++)
        {
            float r0 = (float) k / rings, r1 = (float) (k + 1) / rings;
            float f0 = falloff(r0), f1 = k + 1 == rings ? 0F : falloff(r1);

            for (int i = 0; i < n; i++)
            {
                float a0 = i * TAU / n, a1 = (i + 1) * TAU / n;
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

                vert(x + c0 * radius * r0, y, z + s0 * radius * r0, r0, alpha * f0);
                vert(x + c1 * radius * r0, y, z + s1 * radius * r0, r0, alpha * f0);
                vert(x + c1 * radius * r1, y, z + s1 * radius * r1, r1, alpha * f1);
                vert(x + c0 * radius * r1, y, z + s0 * radius * r1, r1, alpha * f1);
            }
        }
    }

    /** flat annulus on the ground */
    private static void annulus(float x, float y, float z, float inner, float outer, float alphaInner, float alphaOuter, float t)
    {
        int n = 56;

        for (int i = 0; i < n; i++)
        {
            float a0 = i * TAU / n, a1 = (i + 1) * TAU / n;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

            vert(x + c0 * inner, y, z + s0 * inner, 0F, alphaInner);
            vert(x + c1 * inner, y, z + s1 * inner, 0F, alphaInner);
            vert(x + c1 * outer, y, z + s1 * outer, t, alphaOuter);
            vert(x + c0 * outer, y, z + s0 * outer, t, alphaOuter);
        }
    }

    /** vertical flame-like strip that always faces the camera horizontally */
    private static void flame(float x, float y, float z, float width, float height, float sway, float t, float alpha)
    {
        float hx = -x, hz = -z;
        float len = (float) Math.sqrt(hx * hx + hz * hz);

        if (len < 1e-4F)
        {
            return;
        }

        float rx = hz / len, rz = -hx / len;   /* horizontal right vector */

        vert(x - rx * width, y, z - rz * width, 0F, alpha);
        vert(x + rx * width, y, z + rz * width, 0F, alpha);
        vert(x + rx * width * 0.15F + sway, y + height, z + rz * width * 0.15F, t, 0F);
        vert(x - rx * width * 0.15F + sway, y + height, z - rz * width * 0.15F, t, 0F);
    }

    /* ------------------------------------------------------------ body aura (real 3D, follows the actor from every angle) */

    private static final float[] PU = {-0.03F, 0F, 0.15F, 0.37F, 0.45F, 0.72F, 0.78F, 0.80F, 0.92F, 1F, 1.03F};
    private static final float[] PR = {0F, 0.12F, 0.15F, 0.17F, 0.24F, 0.26F, 0.20F, 0.17F, 0.17F, 0.10F, 0F};

    /** body radius (in character heights) at height u (0 feet .. 1 head top); k widens the arms/torso */
    private static float prof(float u, float k)
    {
        if (u <= PU[0]) return 0F;
        if (u >= PU[PU.length - 1]) return 0F;

        for (int i = 0; i < PU.length - 1; i++)
        {
            if (u <= PU[i + 1])
            {
                float t = (u - PU[i]) / (PU[i + 1] - PU[i]);
                t = t * t * (3F - 2F * t);
                float r0 = PR[i], r1 = PR[i + 1];

                if (i >= 3 && i <= 5) { r0 *= k; }
                if (i >= 2 && i <= 4) { r1 *= k; }

                return r0 + (r1 - r0) * t;
            }
        }

        return 0F;
    }

    private static float shellR(float u, float H, float off, float k)
    {
        float cap = Math.max(0F, Math.min(1F, Math.min((u + 0.03F) / 0.05F, (1.03F - u) / 0.05F)));

        return (prof(u, k) * H + off) * cap;
    }

    /** one point of a shell around the body; alpha is strongest where the surface is seen edge-on, so the aura hugs the silhouette from any side */
    private static void shellV(float ox, float oy, float oz, float H, float off, float k, float a, float u, float tcol, float alpha, float time)
    {
        float r = shellR(u, H, off, k);
        float e = 0.012F;
        float drdy = (shellR(u + e, H, off, k) - shellR(u - e, H, off, k)) / (2F * e * H);
        float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
        float nx = ca, ny = -drdy, nz = sa;
        float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);

        nx /= nl; ny /= nl; nz /= nl;

        float px = ox + ca * r, py = oy + u * H, pz = oz + sa * r;
        float vl = (float) Math.sqrt(px * px + py * py + pz * pz);
        float d = Math.abs(nx * px + ny * py + nz * pz) / Math.max(vl, 1e-4F);
        float f = 1F - Math.min(1F, d);
        float flick = 0.8F + 0.2F * (float) Math.sin(time * 7F + u * 11F + a * 2F);
        float low = 0.55F + 0.45F * Math.min(1F, u * 2.2F);

        vert(px, py, pz, tcol, alpha * (0.2F + 0.8F * (float) Math.pow(f, 2F)) * flick * low);
    }

    private static void shell(float ox, float oy, float oz, float H, float off, float k, float tcol, float alpha, float time)
    {
        int nt = 28, ny = 24;

        for (int j = 0; j < ny; j++)
        {
            float u0 = -0.03F + 1.06F * j / ny, u1 = -0.03F + 1.06F * (j + 1) / ny;

            for (int i = 0; i < nt; i++)
            {
                float a0 = i * TAU / nt, a1 = (i + 1) * TAU / nt;

                shellV(ox, oy, oz, H, off, k, a0, u0, tcol, alpha, time);
                shellV(ox, oy, oz, H, off, k, a1, u0, tcol, alpha, time);
                shellV(ox, oy, oz, H, off, k, a1, u1, tcol, alpha, time);
                shellV(ox, oy, oz, H, off, k, a0, u1, tcol, alpha, time);
            }
        }
    }

    /** a jagged lightning bolt as camera facing strips */
    private static void boltStrip(float x0, float y0, float z0, float x1, float y1, float z1, float w, boolean hot, float alpha)
    {
        float sx = x1 - x0, sy = y1 - y0, sz = z1 - z0;
        float vx = -(x0 + x1) * 0.5F, vy = -(y0 + y1) * 0.5F, vz = -(z0 + z1) * 0.5F;
        float cx = sy * vz - sz * vy, cy = sz * vx - sx * vz, cz = sx * vy - sy * vx;
        float cl = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);

        if (cl < 1e-6F) return;

        cx = cx / cl * w; cy = cy / cl * w; cz = cz / cl * w;

        if (hot)
        {
            vertHot(x0 - cx, y0 - cy, z0 - cz, alpha); vertHot(x0 + cx, y0 + cy, z0 + cz, alpha);
            vertHot(x1 + cx, y1 + cy, z1 + cz, alpha); vertHot(x1 - cx, y1 - cy, z1 - cz, alpha);
        }
        else
        {
            vert(x0 - cx, y0 - cy, z0 - cz, 1F, alpha); vert(x0 + cx, y0 + cy, z0 + cz, 1F, alpha);
            vert(x1 + cx, y1 + cy, z1 + cz, 1F, alpha); vert(x1 - cx, y1 - cy, z1 - cz, 1F, alpha);
        }
    }

    private static void bolt(float x, float y, float z, float dx, float dy, float dz, float len, int segs, float H, float seedv, float alpha)
    {
        for (int s = 0; s < segs; s++)
        {
            float rx = hash(seedv + s * 3.1F) - 0.5F, ry = hash(seedv + s * 5.7F) - 0.5F, rz = hash(seedv + s * 8.3F) - 0.5F;

            dx = dx * 0.55F + rx * 1.5F; dy = dy * 0.55F + ry * 1.5F; dz = dz * 0.55F + rz * 1.5F;

            float dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);

            dx /= dl; dy /= dl; dz /= dl;

            float nx = x + dx * len, ny = y + dy * len, nz = z + dz * len;
            float fade = 1F - 0.55F * s / segs;

            boltStrip(x, y, z, nx, ny, nz, H * 0.014F, false, alpha * 0.45F * fade);
            boltStrip(x, y, z, nx, ny, nz, H * 0.004F, true, alpha * fade);

            if (s == 2 || s == 5)
            {
                float bx = nx, by = ny, bz = nz;
                float ex = dx + (hash(seedv + s * 11.3F) - 0.5F) * 2.4F, ey = dy + (hash(seedv + s * 13.9F) - 0.5F) * 2.4F, ez = dz + (hash(seedv + s * 17.1F) - 0.5F) * 2.4F;
                float el = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);

                ex /= el; ey /= el; ez /= el;

                for (int q = 0; q < 3; q++)
                {
                    ex += (hash(seedv + s * 7.7F + q * 2.3F) - 0.5F) * 1.2F; ey += (hash(seedv + s * 9.1F + q * 4.1F) - 0.5F) * 1.2F; ez += (hash(seedv + s * 6.3F + q * 3.7F) - 0.5F) * 1.2F;

                    float l2 = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);

                    ex /= l2; ey /= l2; ez /= l2;

                    float px = bx + ex * len * 0.8F, py = by + ey * len * 0.8F, pz = bz + ez * len * 0.8F;

                    boltStrip(bx, by, bz, px, py, pz, H * 0.01F, false, alpha * 0.35F * fade);
                    boltStrip(bx, by, bz, px, py, pz, H * 0.003F, true, alpha * 0.8F * fade);
                    bx = px; by = py; bz = pz;
                }
            }

            x = nx; y = ny; z = nz;
        }
    }

    private static void bodyAura(PowerClip c, float ox, float oy, float oz, float time)
    {
        float H = Math.max(0.2F, c.height.get());
        float k = Math.max(0.3F, c.bodyW.get() / 0.5F);
        float gw = Math.max(0.1F, c.radius.get() / 0.8F);
        float sc = c.scale.get();
        int seed = c.seed.get();
        float L = Math.min(1F, c.count.get() / 60F);

        /* soft glow shells hugging the whole body (head, torso, arms, legs), the aura reads from every direction */
        shell(ox, oy, oz, H, 0.015F * H * gw, k, 0F, 0.9F, time);
        shell(ox, oy, oz, H, 0.05F * H * gw, k, 0.35F, 0.6F, time);
        shell(ox, oy, oz, H, 0.10F * H * gw, k, 0.7F, 0.38F, time);
        shell(ox, oy, oz, H, 0.17F * H * gw, k, 1F, 0.22F, time);

        groundDisc(ox, oy + 0.02F, oz, H * 0.32F * gw, 0.28F + 0.08F * (float) Math.sin(time * 6F));

        /* flame tongues rising along the body all around */
        int nT = 70;

        for (int i = 0; i < nT; i++)
        {
            float ph = fract(time * 0.8F + hash(i * 1.37F + seed));
            float ang = hash(i * 2.11F + seed) * TAU;
            boolean crown = i % 6 == 0;
            float u0 = crown ? 0.9F + 0.1F * hash(i * 4.9F + seed) : 0.02F + 0.9F * hash(i * 3.7F + seed);
            float r = prof(u0, k) * H + 0.06F * H * gw;
            float tl = H * (crown ? 0.34F : 0.2F + 0.22F * hash(i * 5.3F + seed)) * sc;
            float w = H * (crown ? 0.075F : 0.055F) * (0.8F + 0.5F * hash(i * 6.1F + seed)) * (1F - ph * 0.45F) * gw;
            float sway = (float) Math.sin(time * 5F + i) * 0.04F * H;
            float fx = ox + (float) Math.cos(ang) * r, fz = oz + (float) Math.sin(ang) * r;
            float fy = oy + u0 * H + ph * tl * 0.75F;

            flame(fx, fy, fz, w, tl, sway, 1F, (float) Math.pow(1F - ph, 1.15F) * 0.85F);
        }

        /* lightning */
        if (L > 0.03F)
        {
            float ft = (float) Math.floor(time * 11F);
            int nb = 2 + (int) (L * 4F + 0.5F);

            for (int b = 0; b < nb; b++)
            {
                float sv = b * 7.13F + ft * 3.7F + seed;

                if (hash(sv + 3.3F) > 0.5F + 0.5F * L)
                {
                    continue;
                }

                float u = 0.08F + 0.84F * hash(sv + 1.1F);
                float ang = hash(sv + 2.2F) * TAU;
                float r = prof(u, k) * H;
                float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);

                bolt(ox + ca * r, oy + u * H, oz + sa * r, ca, (hash(sv + 4.4F) - 0.5F) * 0.8F, sa, H * 0.07F, 9, H, sv, 1F);
            }
        }

        /* embers */
        for (int e = 0; e < 14; e++)
        {
            float ph = fract(time * 0.55F + hash(e * 2.9F + seed));
            float ang = hash(e * 4.3F + seed) * TAU;
            float u = hash(e * 6.7F + seed) * 0.5F + ph * 0.55F;
            float r = prof(Math.min(u, 0.99F), k) * H * (1.15F + 0.4F * ph);

            glow(ox + (float) Math.cos(ang) * r, oy + u * H, oz + (float) Math.sin(ang) * r, H * 0.011F, 1F, 0.95F * (1F - ph));
        }
    }

    /* ------------------------------------------------------------ effects */

    private static void aura(PowerClip c, float ox, float oy, float oz, float time)
    {
        int n = c.count.get();
        float R = c.radius.get() * c.scale.get();
        float H = c.height.get() * c.scale.get();
        int seed = c.seed.get();

        groundDisc(ox, oy + 0.02F, oz, R * 1.5F, 0.55F + 0.2F * (float) Math.sin(time * 6F));

        for (int i = 0; i < n; i++)
        {
            float ph = fract(time * 0.7F + hash(i * 1.37F + seed) );
            float ang = hash(i * 2.11F + seed) * TAU;
            float r = R * (0.55F + 0.6F * hash(i * 5.3F + seed));
            float rise = ph * H * 0.9F;
            float fx = ox + (float) Math.cos(ang) * r;
            float fz = oz + (float) Math.sin(ang) * r;
            float w = R * (0.28F + 0.22F * hash(i * 9.1F + seed)) * (1F - ph * 0.6F);
            float h = H * (0.35F + 0.35F * hash(i * 3.9F + seed));
            float sway = (float) Math.sin(time * 5F + i) * 0.12F * c.scale.get();

            flame(fx, oy + rise * 0.5F, fz, w, h, sway, ph, (float) Math.pow(1F - ph, 1.4F) * 0.9F);
        }

        /* inner glow around the body */
        glow(ox, oy + H * 0.5F, oz, R * 1.6F, 1F, 0.18F + 0.06F * (float) Math.sin(time * 9F));
    }

    private static void pillar(PowerClip c, float ox, float oy, float oz, float time)
    {
        float R = c.radius.get() * c.scale.get();
        float H = c.height.get();
        int sides = 28, stacks = 8;

        groundDisc(ox, oy + 0.02F, oz, R * 2.8F, 0.8F);

        for (int layer = 0; layer < 3; layer++)
        {
            float rad = R * (layer == 0 ? 1F : layer == 1 ? 0.62F : 0.3F) * (1F + 0.06F * (float) Math.sin(time * 8F + layer));
            float baseAlpha = layer == 0 ? 0.22F : layer == 1 ? 0.4F : 0.8F;
            float tcol = layer == 0 ? 1F : layer == 1 ? 0.5F : 0F;

            for (int s = 0; s < sides; s++)
            {
                float a0 = s * TAU / sides, a1 = (s + 1) * TAU / sides;
                float x0 = (float) Math.cos(a0) * rad, z0 = (float) Math.sin(a0) * rad;
                float x1 = (float) Math.cos(a1) * rad, z1 = (float) Math.sin(a1) * rad;

                for (int k = 0; k < stacks; k++)
                {
                    float y0 = H * k / stacks, y1 = H * (k + 1) / stacks;
                    float f0 = (float) Math.pow(1F - (float) k / stacks, 0.6F) * (0.75F + 0.25F * (float) Math.sin(y0 * 0.8F - time * 12F));
                    float f1 = (float) Math.pow(1F - (float) (k + 1) / stacks, 0.6F) * (0.75F + 0.25F * (float) Math.sin(y1 * 0.8F - time * 12F));

                    vert(ox + x0, oy + y0, oz + z0, tcol, baseAlpha * f0);
                    vert(ox + x1, oy + y0, oz + z1, tcol, baseAlpha * f0);
                    vert(ox + x1, oy + y1, oz + z1, tcol, baseAlpha * f1);
                    vert(ox + x0, oy + y1, oz + z0, tcol, baseAlpha * f1);
                }
            }
        }

        glow(ox, oy + 0.3F, oz, R * 3F, 1F, 0.5F);
    }

    private static void rings(PowerClip c, float ox, float oy, float oz, float time)
    {
        float R = c.radius.get() * c.scale.get();
        int n = Math.max(1, Math.min(8, c.count.get() / 8 + 1));

        for (int k = 0; k < n; k++)
        {
            float q = fract(time * 0.5F + (float) k / n);
            float r = q * R;
            float width = (0.12F + 0.25F * (1F - q)) * c.scale.get() * (1F + R * 0.05F);
            float a = (float) Math.pow(1F - q, 1.5F);

            annulus(ox, oy + 0.03F, oz, Math.max(0F, r - width), r, 0F, a * 0.9F, 0F);
            annulus(ox, oy + 0.03F, oz, r, r + width * 1.6F, a * 0.9F, 0F, 1F);
        }

        groundDisc(ox, oy + 0.03F, oz, R * 0.35F, 0.5F * (float) Math.max(0F, 1F - fract(time * 0.5F)));
    }

    private static void charge(PowerClip c, float ox, float oy, float oz, float time)
    {
        int n = c.count.get();
        float R = c.radius.get() * c.scale.get();
        float cy = oy + c.height.get() * c.scale.get() * 0.55F;
        int seed = c.seed.get();
        float sum = 0F;

        for (int i = 0; i < n; i++)
        {
            float ph = fract(time * 0.45F + hash(i * 1.7F + seed));
            float rad = (1F - ph) * R;
            float ang = hash(i * 3.3F + seed) * TAU + ph * 7F;
            float yy = cy + (hash(i * 7.7F + seed) - 0.5F) * R * 0.9F * (1F - ph);
            float size = c.scale.get() * (0.05F + 0.08F * ph);

            glow(ox + (float) Math.cos(ang) * rad, yy, oz + (float) Math.sin(ang) * rad, size, 1F, 0.9F * (0.3F + ph));
            sum += ph;
        }

        float core = c.scale.get() * (0.12F + 0.5F * (sum / n)) * (1F + 0.1F * (float) Math.sin(time * 14F));

        glow(ox, cy, oz, core, 1F, 0.8F);
    }

    private static void burst(PowerClip c, float ox, float oy, float oz, float time, float progress)
    {
        int n = c.count.get();
        float L = c.scale.get() * 2.5F;
        float cy = oy + c.height.get() * 0.5F;
        int seed = c.seed.get();
        float q = fract(time * 0.5F);

        for (int i = 0; i < n; i++)
        {
            float u = hash(i * 1.3F + seed) * 2F - 1F;
            float a = hash(i * 4.1F + seed) * TAU;
            float s = (float) Math.sqrt(1F - u * u);
            float dx = s * (float) Math.cos(a), dy = u, dz = s * (float) Math.sin(a);
            float len = L * (0.5F + hash(i * 6.7F + seed)) * (1F - (1F - q) * (1F - q));
            float w = c.scale.get() * 0.06F * (1F - q * 0.6F);
            float px = ox, py = cy, pz = oz;

            /* side vector perpendicular to the ray and the view direction */
            float vx = -(px + dx * len * 0.5F), vy = -(py + dy * len * 0.5F), vz = -(pz + dz * len * 0.5F);
            float sx = dy * vz - dz * vy, sy = dz * vx - dx * vz, sz = dx * vy - dy * vx;
            float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);

            if (sl < 1e-5F)
            {
                continue;
            }

            sx = sx / sl * w; sy = sy / sl * w; sz = sz / sl * w;

            float a0 = (1F - q) * 1F;

            vert(px - sx, py - sy, pz - sz, 0F, a0);
            vert(px + sx, py + sy, pz + sz, 0F, a0);
            vert(px + dx * len, py + dy * len, pz + dz * len, 1F, 0F);
            vert(px + dx * len, py + dy * len, pz + dz * len, 1F, 0F);
        }

        glow(ox, cy, oz, L * 0.35F * (1F - q * 0.5F), 1F, 0.9F * (1F - q * 0.6F));
    }

    private static void ball(PowerClip c, float ox, float oy, float oz, float time)
    {
        float R = c.radius.get() * c.scale.get() * (1F + 0.08F * (float) Math.sin(time * 9F));
        float cy = oy + c.height.get() * 0.5F;
        int lon = 20, lat = 12;

        for (int i = 0; i < lat; i++)
        {
            float p0 = (float) Math.PI * i / lat - (float) Math.PI / 2F;
            float p1 = (float) Math.PI * (i + 1) / lat - (float) Math.PI / 2F;

            for (int j = 0; j < lon; j++)
            {
                float t0 = j * TAU / lon + time * 0.6F, t1 = (j + 1) * TAU / lon + time * 0.6F;

                sphereVert(ox, cy, oz, R, p0, t0);
                sphereVert(ox, cy, oz, R, p0, t1);
                sphereVert(ox, cy, oz, R, p1, t1);
                sphereVert(ox, cy, oz, R, p1, t0);
            }
        }

        glow(ox, cy, oz, R * 1.6F, 1F, 0.45F);
    }

    private static void sphereVert(float ox, float oy, float oz, float R, float phi, float theta)
    {
        float nx = (float) (Math.cos(phi) * Math.cos(theta));
        float ny = (float) Math.sin(phi);
        float nz = (float) (Math.cos(phi) * Math.sin(theta));
        float px = ox + nx * R, py = oy + ny * R, pz = oz + nz * R;
        float vl = (float) Math.sqrt(px * px + py * py + pz * pz);
        float facing = Math.abs((nx * -px + ny * -py + nz * -pz) / Math.max(vl, 1e-4F));
        float rim = (float) Math.pow(1F - facing, 1.6F);

        vert(px, py, pz, rim, 0.18F + 0.7F * rim);
    }
}
