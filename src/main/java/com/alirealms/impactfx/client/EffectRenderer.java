package com.alirealms.impactfx.client;

import com.alirealms.impactfx.EffectClip;
import mchorse.bbs_mod.api.client.events.FilmEvents;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.utils.pose.Transform;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * ALI effect fx renderer.
 *
 * Sword Rain is inspired by the "Sword Rain" skill of the God Wand mod (HyIsNoob, MIT licensed code:
 * the timing/scene structure follows SwordRainSequence / SwordRainDraw). The original art (sword_rain.png atlas,
 * shaders, sounds) is all-rights-reserved and is NOT used: every visual here is generated procedurally.
 */
public final class EffectRenderer
{
    private static Matrix4f m;
    private static final Vector3f camRight = new Vector3f();
    private static final Vector3f camUp = new Vector3f();
    private static float cr, cg, cb, er, eg, eb, gain;
    private static int seed;

    private EffectRenderer() {}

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

    private static void render(BaseFilmController controller, WorldRenderContext context)
    {
        if (controller == null || controller.film == null || controller.film.camera == null)
        {
            return;
        }

        List<EffectClip> clips = controller.film.camera.getClips(EffectClip.class);

        if (clips.isEmpty())
        {
            return;
        }

        int tick = controller.getTick();
        float partial = Gfx.partial(context);
        net.minecraft.client.render.Camera camera = net.minecraft.client.MinecraftClient.getInstance().gameRenderer.getCamera();
        Vec3d cam = camera.getCameraPos();
        List<Replay> replays = controller.film.replays.getList();
        boolean began = false;

        camera.getRotation().transform(1F, 0F, 0F, camRight);
        camera.getRotation().transform(0F, 1F, 0F, camUp);

        Matrix4f base = new Matrix4f().rotation(new org.joml.Quaternionf(camera.getRotation()).conjugate());

        for (EffectClip clip : clips)
        {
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

            double x = 0, y = 0, z = 0;

            if (clip.free.get() == 0)
            {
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

                x = entity.getPrevX() + (entity.getX() - entity.getPrevX()) * partial;
                y = entity.getPrevY() + (entity.getY() - entity.getPrevY()) * partial;
                z = entity.getPrevZ() + (entity.getZ() - entity.getPrevZ()) * partial;

                if (Double.isNaN(x) || Double.isNaN(y) || Double.isNaN(z))
                {
                    continue;
                }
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
            PowerRenderer.unpack(clip.core.get(), tmp);
            cr = tmp[0]; cg = tmp[1]; cb = tmp[2];
            PowerRenderer.unpack(clip.edge.get(), tmp);
            er = tmp[0]; eg = tmp[1]; eb = tmp[2];
            gain = clip.intensity.get() * amount;
            seed = clip.seed.get();

            Gfx.begin();
            swordRain(clip, ox, oy, oz, rel / 20F, duration / 20F, rel / duration);
            Gfx.end();
        }

        if (began)
        {
            Gfx.cleanup();
        }
    }

    private static final float[] tmp = new float[3];

    /* ------------------------------------------------------------ primitives */

    private static float clamp01(float v)
    {
        return Math.max(0F, Math.min(1F, v));
    }

    private static float rnd(int i, int k)
    {
        return PowerRenderer.hash(seed * 37.1F + i * 12.9898F + k * 78.233F);
    }

    private static void vert(float x, float y, float z, float t, float a)
    {
        Gfx.v(m, x, y, z, cr + (er - cr) * t, cg + (eg - cg) * t, cb + (eb - cb) * t, a * gain);
    }

    private static void hot(float x, float y, float z, float a)
    {
        Gfx.v(m, x, y, z, 0.75F + cr * 0.25F, 0.75F + cg * 0.25F, 0.75F + cb * 0.25F, a * gain);
    }

    /** camera facing ribbon between two points */
    private static void ribbon(float ax, float ay, float az, float bx, float by, float bz, float w0, float w1, float t, float a0, float a1)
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

        vert(ax - sx * w0, ay - sy * w0, az - sz * w0, t, a0);
        vert(ax + sx * w0, ay + sy * w0, az + sz * w0, t, a0);
        vert(bx + sx * w1, by + sy * w1, bz + sz * w1, t, a1);
        vert(bx - sx * w1, by - sy * w1, bz - sz * w1, t, a1);
    }

    /** soft camera facing glow */
    private static void glow(float x, float y, float z, float size, float t, float alpha)
    {
        if (alpha <= 0.002F)
        {
            return;
        }

        int n = 8;

        for (int i = 0; i < n; i++)
        {
            float a0 = (float) (i * Math.PI * 2 / n), a1 = (float) ((i + 1) * Math.PI * 2 / n);
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

            hot(x, y, z, alpha);
            hot(x, y, z, alpha);
            vert(x + (camRight.x * c1 + camUp.x * s1) * size, y + (camRight.y * c1 + camUp.y * s1) * size, z + (camRight.z * c1 + camUp.z * s1) * size, t, 0F);
            vert(x + (camRight.x * c0 + camUp.x * s0) * size, y + (camRight.y * c0 + camUp.y * s0) * size, z + (camRight.z * c0 + camUp.z * s0) * size, t, 0F);
        }
    }

    /** flat horizontal annulus */
    private static void flatRing(float cx, float cy, float cz, float r0, float r1, float a0, float a1, float t, int seg)
    {
        for (int i = 0; i < seg; i++)
        {
            float p0 = (float) (i * Math.PI * 2 / seg), p1 = (float) ((i + 1) * Math.PI * 2 / seg);
            float c0 = (float) Math.cos(p0), s0 = (float) Math.sin(p0), c1 = (float) Math.cos(p1), s1 = (float) Math.sin(p1);

            vert(cx + c0 * r0, cy, cz + s0 * r0, t, a0);
            vert(cx + c0 * r1, cy, cz + s0 * r1, t, a1);
            vert(cx + c1 * r1, cy, cz + s1 * r1, t, a1);
            vert(cx + c1 * r0, cy, cz + s1 * r0, t, a0);
        }
    }

    /** soft flat horizontal disc */
    private static void flatDisc(float cx, float cy, float cz, float r, float a, float t, int seg)
    {
        for (int i = 0; i < seg; i++)
        {
            float p0 = (float) (i * Math.PI * 2 / seg), p1 = (float) ((i + 1) * Math.PI * 2 / seg);

            hot(cx, cy, cz, a);
            hot(cx, cy, cz, a);
            vert(cx + (float) Math.cos(p1) * r, cy, cz + (float) Math.sin(p1) * r, t, 0F);
            vert(cx + (float) Math.cos(p0) * r, cy, cz + (float) Math.sin(p0) * r, t, 0F);
        }
    }

    /** a line in the horizontal plane at angle-based coordinates */
    private static void flatLine(float cx, float cy, float cz, float r0, float ang0, float r1, float ang1, float w, float a, float t)
    {
        ribbon(cx + (float) Math.cos(ang0) * r0, cy, cz + (float) Math.sin(ang0) * r0,
            cx + (float) Math.cos(ang1) * r1, cy, cz + (float) Math.sin(ang1) * r1, w, w, t, a, a);
    }

    /**
     * A sword. (tx,ty,tz) = tip, (dx,dy,dz) = unit direction hilt -> tip, L = length, w = blade half width.
     */
    private static void sword(float tx, float ty, float tz, float dx, float dy, float dz, float L, float w, float a, float trail)
    {
        float gx = tx - dx * L * 0.7F, gy = ty - dy * L * 0.7F, gz = tz - dz * L * 0.7F;
        float px = tx - dx * L, py = ty - dy * L, pz = tz - dz * L;

        float sx = dy * tz - dz * ty, sy = dz * tx - dx * tz, sz = dx * ty - dy * tx;
        float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);

        if (sl < 1e-6F)
        {
            return;
        }

        sx = sx / sl * w; sy = sy / sl * w; sz = sz / sl * w;

        /* halo */
        ribbon(tx, ty, tz, gx, gy, gz, w * 0.2F, w * 2.6F, 0.6F, a * 0.1F, a * 0.28F);

        /* blade: two halves with a white hot ridge */
        float sh = 0.1F;
        float hx = tx - dx * L * sh, hy = ty - dy * L * sh, hz = tz - dz * L * sh;

        for (int side = -1; side <= 1; side += 2)
        {
            hot(tx, ty, tz, a);
            vert(hx + sx * side, hy + sy * side, hz + sz * side, 0.85F, a);
            vert(gx + sx * side * 0.8F, gy + sy * side * 0.8F, gz + sz * side * 0.8F, 0.95F, a);
            hot(gx, gy, gz, a);
        }

        /* guard and grip */
        ribbon(gx - sx * 2.4F, gy - sy * 2.4F, gz - sz * 2.4F, gx + sx * 2.4F, gy + sy * 2.4F, gz + sz * 2.4F, w * 0.34F, w * 0.34F, 0.45F, a, a);
        ribbon(gx, gy, gz, px, py, pz, w * 0.3F, w * 0.3F, 1F, a * 0.9F, a * 0.9F);
        glow(px, py, pz, w * 1.6F, 0.7F, a * 0.5F);

        if (trail > 0F)
        {
            ribbon(px, py, pz, px - dx * trail, py - dy * trail, pz - dz * trail, w * 1.1F, 0F, 0.3F, a * 0.6F, 0F);
        }
    }

    /* ------------------------------------------------------------ sword rain */

    private static void swordRain(EffectClip c, float ox, float oy, float oz, float t, float total, float prog)
    {
        float R = c.radius.get();
        float H = c.height.get();
        float S = c.scale.get();
        float speed = c.speed.get();
        int n = c.count.get();
        boolean sCircle = c.circle.get() == 1, sRain = c.rain.get() == 1, sGiant = c.giant.get() == 1, sImpact = c.impact.get() == 1;
        float fadeOut = clamp01((1F - prog) / 0.12F);

        float cx = ox, cz = oz, ground = oy;
        float top = ground + H;

        float tCircle = clamp01(t / (0.14F * total + 0.2F));
        tCircle = 1F - (1F - tCircle) * (1F - tCircle);

        if (sCircle)
        {
            runeCircle(cx, top, cz, R * 1.25F, tCircle * fadeOut, t);
        }

        /* the rain */
        float F = 0.55F / speed;
        float L = 3.2F * S;
        float w = 0.16F * S;
        float spreadEnd = Math.max(0.3F, total * (sGiant ? 0.58F : 0.8F));

        if (sRain)
        {
            for (int i = 0; i < n; i++)
            {
                float u = (i + rnd(i, 1)) / n;
                float ts = total * 0.04F + spreadEnd * (float) Math.pow(u, 1.25F);
                float fall = F * (0.8F + rnd(i, 2) * 0.5F);
                float age = t - ts;

                if (age < 0F)
                {
                    continue;
                }

                float rr = R * (float) Math.sqrt(rnd(i, 3));
                float an = rnd(i, 4) * 6.2831853F;
                float px = cx + (float) Math.cos(an) * rr, pz = cz + (float) Math.sin(an) * rr;
                float tx = (rnd(i, 5) - 0.5F) * 0.5F, tz = (rnd(i, 6) - 0.5F) * 0.5F;
                float dl = (float) Math.sqrt(tx * tx + 1F + tz * tz);
                float dx = tx / dl, dy = -1F / dl, dz = tz / dl;
                float len = L * (0.7F + rnd(i, 7) * 0.7F);
                float plantY = ground - len * 0.2F;
                float a = tCircle * fadeOut;

                /* spawn flash on the circle */
                if (sCircle && age < 0.35F)
                {
                    float f = 1F - age / 0.35F;

                    glow(px, top, pz, 1.6F * S * (1F + (1F - f)), 0.2F, f * 0.9F * a);
                }

                if (age < fall)
                {
                    float f = age / fall;
                    float rem = (top - plantY) * (1F - f * f) / -dy;

                    sword(px - dx * rem, plantY - dy * rem, pz - dz * rem, dx, dy, dz, len, w, a, len * 7F * f);
                    continue;
                }

                float since = age - fall;
                float shimmer = 0.78F + 0.22F * (float) Math.sin(t * 7F + i);

                sword(px, plantY, pz, dx, dy, dz, len, w, a * shimmer, 0F);

                if (sImpact && since < 0.9F)
                {
                    float f = since / 0.9F;
                    float fe = 1F - f;

                    glow(px, ground + 0.15F, pz, (0.8F + 2.6F * f) * S, 0.3F, fe * fe * a);
                    flatRing(px, ground + 0.04F, pz, (0.3F + 2.2F * f) * S, (0.4F + 2.2F * f) * S + w * 2F, fe * a * 0.8F, 0F, 0.5F, 12);
                }
            }
        }

        /* giant sword */
        if (sGiant)
        {
            float tg = total * 0.6F;
            float fallG = 0.9F / speed;
            float Gs = c.giantSize.get();
            float Lg = 15F * Gs;
            float wg = 1.1F * Gs;
            float age = t - tg;

            if (age >= 0F)
            {
                float a = fadeOut;
                float plant = ground - Lg * 0.28F;

                if (age < fallG)
                {
                    float f = age / fallG;
                    float rem = (top * 1.15F - plant) * (1F - f * f * f);

                    sword(cx, plant + rem, cz, 0F, -1F, 0F, Lg, wg, a, Lg * 9F * f);
                    glow(cx, plant + rem, cz, wg * 5F, 0.2F, 0.7F * a);
                }
                else
                {
                    float since = age - fallG;
                    float pulse = 0.85F + 0.15F * (float) Math.sin(t * 5F);

                    sword(cx, plant, cz, 0F, -1F, 0F, Lg, wg, a * pulse, 0F);
                    glow(cx, ground + 0.3F, cz, wg * 6F, 0.3F, 0.35F * a * pulse);

                    if (sImpact)
                    {
                        giantImpact(cx, ground, cz, since, Gs, R, H, a);
                    }
                }
            }
        }

        /* dome wall of swords standing around the area, tips toward the centre */
        if (c.wall.get() == 1)
        {
            int wn = Math.min(1500, Math.max(40, n / 2));
            float Rw = R * 1.3F;

            for (int i = 0; i < wn; i++)
            {
                float ts = total * 0.22F + total * 0.3F * rnd(i, 70);
                float age = t - ts;

                if (age < 0F)
                {
                    continue;
                }

                float az = rnd(i, 71) * 6.2831853F;
                float el = (float) Math.asin(rnd(i, 72) * 0.85F);
                float grow = clamp01(age / (0.6F / speed));
                float ease = 1F - (1F - grow) * (1F - grow);
                float hx = (float) (Math.cos(az) * Math.cos(el)), hz = (float) (Math.sin(az) * Math.cos(el)), hy = (float) Math.sin(el);
                float px = cx + hx * Rw, py = ground + hy * Rw, pz = cz + hz * Rw;
                float len = 2.6F * S * (0.8F + rnd(i, 73) * 0.6F) * ease;
                float shimmer = 0.7F + 0.3F * (float) Math.sin(t * 5F + i);

                sword(px, py, pz, -hx, -hy, -hz, len, 0.13F * S, tCircle * fadeOut * shimmer * ease, 0F);
            }
        }

        /* vortex of golden swords spiralling up after the giant sword lands */
        if (sGiant && c.vortex.get() == 1)
        {
            float tv = total * 0.6F + 0.9F / speed;
            float age = t - tv;

            if (age > 0F)
            {
                float rise = clamp01(age / (1.4F / speed));
                int vn = 120;

                for (int i = 0; i < vn; i++)
                {
                    float f = (i + rnd(i, 80)) / vn;
                    float hgt = f * H * 0.9F * rise;
                    float rad = (1.5F + (1F - f) * R * 0.45F) * (0.5F + 0.5F * rise);
                    float ang = f * 14F - t * 2.2F * speed + rnd(i, 81);
                    float px = cx + (float) Math.cos(ang) * rad, pz = cz + (float) Math.sin(ang) * rad, py = ground + hgt;
                    float tx = -(float) Math.sin(ang), tz = (float) Math.cos(ang);

                    sword(px, py, pz, tx * 0.8F, 0.6F, tz * 0.8F, 2.4F * S, 0.1F * S, 0.9F * fadeOut * rise * (1F - f * 0.5F), 4F * S);
                }
            }
        }

        /* ambient golden motes */
        if (sRain || sGiant)
        {
            int motes = 90;

            for (int i = 0; i < motes; i++)
            {
                float life = 3F;
                float ph = (t * 0.6F * speed + rnd(i, 30) * life) % life / life;
                float an = rnd(i, 31) * 6.2831853F;
                float rr = R * (float) Math.sqrt(rnd(i, 32)) * 1.1F;
                float mx = cx + (float) Math.cos(an + t * 0.1F) * rr, mz = cz + (float) Math.sin(an + t * 0.1F) * rr;
                float my = ground + ph * H * 0.5F;
                float al = (float) Math.sin(ph * Math.PI) * 0.55F * tCircle * fadeOut;

                glow(mx, my, mz, 0.12F * S + 0.1F, 0.1F, al);
            }
        }
    }

    private static void giantImpact(float cx, float gy, float cz, float s, float Gs, float R, float H, float a)
    {
        float e = (float) Math.exp(-s * 2.2F);

        /* flash */
        glow(cx, gy + 1F, cz, 26F * Gs * (1F + s * 0.6F), 0.1F, 0.9F * e * a);

        /* shock rings */
        for (int k = 0; k < 3; k++)
        {
            float sk = s - k * 0.14F;

            if (sk <= 0F)
            {
                continue;
            }

            float rad = sk * (22F + k * 6F) * Gs;
            float fa = (float) Math.exp(-sk * 1.4F);
            float wd = (1.4F + sk * 2F) * Gs;

            flatRing(cx, gy + 0.06F, cz, Math.max(0F, rad - wd), rad, 0F, fa * 0.85F * a, 0.4F, 48);
            flatRing(cx, gy + 0.06F, cz, rad, rad + wd * 0.4F, fa * 0.85F * a, 0F, 0.4F, 48);
        }

        /* light beam */
        float bw = 2.6F * Gs * (0.6F + 0.4F * e);

        ribbon(cx, gy, cz, cx, gy + H * 1.1F, cz, bw, bw * 0.6F, 0.35F, 0.55F * e * a, 0.1F * e * a);
        ribbon(cx, gy, cz, cx, gy + H * 1.1F, cz, bw * 0.35F, bw * 0.2F, 0F, 0.9F * e * a, 0.15F * e * a);

        /* cracks */
        float grow = Math.min(1F, s * 4F);

        for (int i = 0; i < 16; i++)
        {
            float ang = rnd(i, 40) * 6.2831853F;
            float len = R * (0.35F + rnd(i, 41) * 0.5F) * grow;
            float px = cx, pz = cz;
            int segs = 5;

            for (int k = 0; k < segs; k++)
            {
                float f0 = (float) k / segs, f1 = (float) (k + 1) / segs;
                float a1 = ang + (rnd(i * 7 + k, 42) - 0.5F) * 0.7F;
                float nx = cx + (float) Math.cos(a1) * len * f1, nz = cz + (float) Math.sin(a1) * len * f1;

                ribbon(px, gy + 0.05F, pz, nx, gy + 0.05F, nz, 0.25F * Gs * (1F - f0), 0.25F * Gs * (1F - f1), 0.3F, (1F - f0) * 0.9F * a * Math.min(1F, e * 2F + 0.25F), (1F - f1) * 0.9F * a * Math.min(1F, e * 2F + 0.25F));
                px = nx; pz = nz;
            }
        }

        /* sparks / debris */
        for (int i = 0; i < 90; i++)
        {
            float ang = rnd(i, 50) * 6.2831853F;
            float v = (6F + rnd(i, 51) * 16F) * Gs;
            float vy = (5F + rnd(i, 52) * 18F) * Gs;
            float life = 1.2F + rnd(i, 53) * 1.2F;

            if (s > life)
            {
                continue;
            }

            float x0 = cx + (float) Math.cos(ang) * v * s * 0.7F, z0 = cz + (float) Math.sin(ang) * v * s * 0.7F;
            float y0 = gy + vy * s - 9F * s * s;

            if (y0 < gy)
            {
                continue;
            }

            float s2 = Math.max(0F, s - 0.05F);
            float x1 = cx + (float) Math.cos(ang) * v * s2 * 0.7F, z1 = cz + (float) Math.sin(ang) * v * s2 * 0.7F;
            float y1 = gy + vy * s2 - 9F * s2 * s2;
            float fa = 1F - s / life;

            ribbon(x0, y0, z0, x1, y1, z1, 0.09F * Gs, 0.02F, 0.2F, fa * a, 0F);
        }
    }

    private static void runeCircle(float cx, float cy, float cz, float R, float a, float t)
    {
        if (a <= 0.003F)
        {
            return;
        }

        float rot1 = t * 0.35F, rot2 = -t * 0.5F;
        float lw = Math.max(0.1F, R * 0.012F);

        flatDisc(cx, cy - 0.05F, cz, R * 1.15F, 0.3F * a, 0.4F, 40);

        flatRing(cx, cy, cz, R * 0.985F, R, 0F, 0.95F * a, 0.2F, 72);
        flatRing(cx, cy, cz, R * 0.95F, R * 0.985F, 0.95F * a, 0F, 0.2F, 72);
        flatRing(cx, cy, cz, R * 0.88F, R * 0.9F, 0.8F * a, 0.8F * a, 0.5F, 72);
        flatRing(cx, cy, cz, R * 0.62F, R * 0.635F, 0.8F * a, 0.8F * a, 0.5F, 64);
        flatRing(cx, cy, cz, R * 0.3F, R * 0.315F, 0.8F * a, 0.8F * a, 0.5F, 48);

        /* tick marks */
        for (int i = 0; i < 48; i++)
        {
            float an = rot1 + i * 6.2831853F / 48F;

            flatLine(cx, cy, cz, R * 0.9F, an, R * (i % 4 == 0 ? 0.98F : 0.94F), an, lw, 0.8F * a, 0.4F);
        }

        /* two counter-rotating triangles (hexagram) */
        for (int k = 0; k < 2; k++)
        {
            for (int i = 0; i < 3; i++)
            {
                float a0 = rot2 + k * 3.14159F / 3F + i * 6.2831853F / 3F;
                float a1 = a0 + 6.2831853F / 3F;
                float x0 = (float) Math.cos(a0) * R * 0.88F, z0 = (float) Math.sin(a0) * R * 0.88F;
                float x1 = (float) Math.cos(a1) * R * 0.88F, z1 = (float) Math.sin(a1) * R * 0.88F;

                ribbon(cx + x0, cy, cz + z0, cx + x1, cy, cz + z1, lw, lw, 0.5F, a * 0.8F, a * 0.8F);
            }
        }

        /* runes between the rings */
        for (int i = 0; i < 24; i++)
        {
            float an = rot1 * 0.6F + i * 6.2831853F / 24F;
            float rr = R * 0.76F;
            float gx = cx + (float) Math.cos(an) * rr, gz = cz + (float) Math.sin(an) * rr;

            for (int k = 0; k < 3; k++)
            {
                float oa = rnd(i * 3 + k, 60) * 6.2831853F;
                float ll = R * (0.015F + rnd(i * 3 + k, 61) * 0.025F);
                float ax = gx + (rnd(i * 3 + k, 62) - 0.5F) * R * 0.04F, az = gz + (rnd(i * 3 + k, 63) - 0.5F) * R * 0.04F;

                ribbon(ax, cy, az, ax + (float) Math.cos(oa) * ll, cy, az + (float) Math.sin(oa) * ll, lw * 0.7F, lw * 0.7F, 0.3F, 0.85F * a, 0.85F * a);
            }
        }

        /* centre sigil */
        for (int i = 0; i < 8; i++)
        {
            float an = rot2 * 1.4F + i * 6.2831853F / 8F;

            flatLine(cx, cy, cz, R * 0.05F, an, R * 0.28F, an, lw * 0.8F, 0.6F * a, 0.4F);
        }

        glow(cx, cy, cz, R * 0.22F, 0.2F, 0.7F * a);
    }
}
