package com.alirealms.animctl;

import com.mojang.blaze3d.systems.RenderSystem;
import mchorse.bbs_mod.api.client.events.FilmEvents;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.film.FilmMatrices;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.FormUtilsClient;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.forms.forms.BodyPart;
import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.forms.renderers.FormRenderer;
import mchorse.bbs_mod.forms.renderers.utils.MatrixCache;
import mchorse.bbs_mod.forms.renderers.utils.MatrixCacheEntry;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Muzzle flash, night light and falling shell casings of the Weapons clip, drawn on the weapon (found through the
 * muzzle / shell bones of the weapon model that is a body part of the character).
 */
final class WeaponFx
{
    private static final float TAU = (float) (Math.PI * 2.0);

    private static BufferBuilder buffer;
    private static int count;
    private static Matrix4f view;
    private static final Vector3f camRight = new Vector3f();
    private static final Vector3f camUp = new Vector3f();

    /** where each shell casing was thrown out (world position and speed), per clip and shot */
    private static final Map<WeaponClip, Map<Integer, double[]>> thrown = new IdentityHashMap<>();

    private WeaponFx() {}

    static void init()
    {
        FilmEvents.RENDER_AFTER.register((controller, context) ->
        {
            try
            {
                render(controller, context);
            }
            catch (Throwable t)
            {
                /* never break the film render */
            }
        });
    }

    /* ------------------------------------------------------------ drawing layer */

    private static void begin(boolean add)
    {
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.blendFunc(770, add ? 1 : 771);
        buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        count = 0;
    }

    private static void end()
    {
        if (count > 0)
        {
            BufferRenderer.drawWithGlobalProgram(buffer.end());
        }

        buffer = null;
    }

    private static void cleanup()
    {
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    private static int cl(float v)
    {
        return Math.max(0, Math.min(255, (int) (v * 255F)));
    }

    private static void v(float x, float y, float z, float r, float g, float b, float a)
    {
        buffer.vertex(view, x, y, z).color(cl(r), cl(g), cl(b), cl(a));
        count++;
    }

    /** camera facing soft glow */
    private static void glow(float x, float y, float z, float size, float r, float g, float b, float alpha)
    {
        int n = 14, rings = 4;

        for (int k = 0; k < rings; k++)
        {
            float r0 = (float) k / rings, r1 = (float) (k + 1) / rings;
            float f0 = (float) Math.exp(-3F * r0 * r0), f1 = k + 1 == rings ? 0F : (float) Math.exp(-3F * r1 * r1);

            for (int i = 0; i < n; i++)
            {
                float a0 = i * TAU / n, a1 = (i + 1) * TAU / n;
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

                ring(x, y, z, size * r0, c0, s0, r, g, b, alpha * f0);
                ring(x, y, z, size * r0, c1, s1, r, g, b, alpha * f0);
                ring(x, y, z, size * r1, c1, s1, r, g, b, alpha * f1);
                ring(x, y, z, size * r1, c0, s0, r, g, b, alpha * f1);
            }
        }
    }

    private static void ring(float x, float y, float z, float rad, float c, float s, float r, float g, float b, float a)
    {
        v(x + (camRight.x * c + camUp.x * s) * rad, y + (camRight.y * c + camUp.y * s) * rad, z + (camRight.z * c + camUp.z * s) * rad, r, g, b, a);
    }

    /** flat ribbon from a to b that turns its face to the camera */
    private static void ribbon(float ax, float ay, float az, float bx, float by, float bz, float w0, float w1, float r, float g, float b, float a0, float a1)
    {
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float mx = -(ax + bx) * 0.5F, my = -(ay + by) * 0.5F, mz = -(az + bz) * 0.5F;
        float sx = dy * mz - dz * my, sy = dz * mx - dx * mz, sz = dx * my - dy * mx;
        float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);

        if (sl < 1e-6F)
        {
            return;
        }

        sx /= sl; sy /= sl; sz /= sl;

        v(ax - sx * w0, ay - sy * w0, az - sz * w0, r, g, b, a0);
        v(ax + sx * w0, ay + sy * w0, az + sz * w0, r, g, b, a0);
        v(bx + sx * w1, by + sy * w1, bz + sz * w1, r, g, b, a1);
        v(bx - sx * w1, by - sy * w1, bz - sz * w1, r, g, b, a1);
    }

    /** small box (the casing) with its own orientation */
    private static void box(float cx, float cy, float cz, float[] ax, float[] ay, float[] az, float hx, float hy, float hz, float r, float g, float b)
    {
        float[][] f = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
        };

        for (int i = 0; i < 6; i++)
        {
            float[] n = f[i];
            /* two tangent axes of the face */
            int ia = n[0] != 0 ? 1 : 0;
            int ib = n[2] != 0 ? 1 : 2;

            if (n[1] != 0)
            {
                ia = 0;
                ib = 2;
            }
            else if (n[0] != 0)
            {
                ia = 1;
                ib = 2;
            }
            else
            {
                ia = 0;
                ib = 1;
            }

            float[][] axes = {ax, ay, az};
            float[] hs = {hx, hy, hz};
            int fi = n[0] != 0 ? 0 : n[1] != 0 ? 1 : 2;
            float sign = n[0] + n[1] + n[2];
            float shade = 0.7F + 0.3F * (0.5F + 0.5F * (axes[fi][1] * sign));

            for (int q = 0; q < 4; q++)
            {
                float sa = (q == 0 || q == 3) ? -1F : 1F;
                float sb = (q < 2) ? -1F : 1F;
                float px = cx + axes[fi][0] * hs[fi] * sign + axes[ia][0] * hs[ia] * sa + axes[ib][0] * hs[ib] * sb;
                float py = cy + axes[fi][1] * hs[fi] * sign + axes[ia][1] * hs[ia] * sa + axes[ib][1] * hs[ib] * sb;
                float pz = cz + axes[fi][2] * hs[fi] * sign + axes[ia][2] * hs[ia] * sa + axes[ib][2] * hs[ib] * sb;

                v(px, py, pz, r * shade, g * shade, b * shade, 1F);
            }
        }
    }

    private static float rnd(int i, int k)
    {
        float s = (float) Math.sin(i * 127.1F + k * 311.7F + 17.3F) * 43758.5453F;

        return s - (float) Math.floor(s);
    }

    /* ------------------------------------------------------------ the clips */

    private static MatrixCacheEntry find(MatrixCache cache, String partId, String bone)
    {
        MatrixCacheEntry hit = null;

        for (String k : cache.keySet())
        {
            if (!(k.equals(bone) || k.endsWith("/" + bone)))
            {
                continue;
            }

            if (partId == null || k.startsWith(partId + "/") || k.equals(partId + "/" + bone))
            {
                return cache.get(k);
            }

            if (hit == null)
            {
                hit = cache.get(k);
            }
        }

        return partId == null ? hit : null;
    }

    private static void render(BaseFilmController controller, WorldRenderContext context)
    {
        if (controller == null || controller.film == null || controller.film.camera == null || context.matrixStack() == null)
        {
            return;
        }

        List<WeaponClip> clips = controller.film.camera.getClips(WeaponClip.class);

        if (clips.isEmpty())
        {
            return;
        }

        int tick = controller.getTick();
        float partial = MinecraftClient.getInstance().getRenderTickCounter().getTickDelta(false);
        Vec3d cam = context.camera().getPos();
        List<Replay> replays = controller.film.replays.getList();

        context.camera().getRotation().transform(1F, 0F, 0F, camRight);
        context.camera().getRotation().transform(0F, 1F, 0F, camUp);
        view = context.matrixStack().peek().getPositionMatrix();

        boolean began = false;

        for (WeaponClip clip : clips)
        {
            if (!clip.enabled.get())
            {
                continue;
            }

            float rel = (tick - clip.tick.get()) + partial;

            if (rel < 0F || rel > clip.duration.get() + 80)
            {
                thrown.remove(clip);

                continue;
            }

            int index = clip.actor.get() - 1;

            if (index < 0 || index >= replays.size())
            {
                continue;
            }

            IEntity entity = controller.getEntities().get(replays.get(index).getId());

            if (entity == null || entity.getForm() == null)
            {
                continue;
            }

            Form form = entity.getForm();
            FormRenderer renderer = FormUtilsClient.getRenderer(form);

            if (renderer == null)
            {
                continue;
            }

            MatrixCache cache = renderer.collectMatrices(entity, partial);
            String partId = null;

            if (clip.part.get() >= 0)
            {
                List<BodyPart> parts = form.parts.getAllTyped();

                if (clip.part.get() < parts.size())
                {
                    partId = parts.get(clip.part.get()).getId();
                }
            }

            WeaponDefs.Def d = WeaponDefs.get(clip.weapon.get());
            MatrixCacheEntry mz = find(cache, partId, "muzzle_flash");

            if (mz == null)
            {
                mz = find(cache, partId, "muzzle_pos");
            }

            if (mz == null)
            {
                if (clip.debug.get() == 1)
                {
                    note(cache);
                }

                continue;
            }

            Matrix4f ent = FilmMatrices.getMatrixForRenderWithRotation(entity, cam.x, cam.y, cam.z, partial);
            float flip = clip.flip.get() == 1 ? -1F : 1F;
            Matrix4f wm = new Matrix4f(ent).mul(clip.source.get() == 1 ? mz.origin() : mz.matrix());
            Vector3f mp = wm.transformPosition(new Vector3f());
            Vector3f fw = wm.transformDirection(new Vector3f(0, 0, -flip)).normalize();
            Vector3f up = wm.transformDirection(new Vector3f(0, 1, 0)).normalize();
            Vector3f rt = wm.transformDirection(new Vector3f(1, 0, 0)).normalize();

            float scale = unit(wm);
            float ground = (float) (entity.getPrevY() + (entity.getY() - entity.getPrevY()) * partial - cam.y);

            if (!began)
            {
                began = true;
            }

            /* ---- flash + light of the shots that just fired */
            float cr = ((clip.color.get() >> 16) & 255) / 255F, cg = ((clip.color.get() >> 8) & 255) / 255F, cb = (clip.color.get() & 255) / 255F;
            float flashAge = 99F;

            for (int i = 0; i < clip.shots.get(); i++)
            {
                float age = rel - (clip.delay.get() + i * clip.rate.get());

                if (age >= 0F && age < flashAge)
                {
                    flashAge = age;
                }
            }

            begin(true);

            if (flashAge < 4F)
            {
                float k = Math.max(0F, 1F - flashAge / 4F);
                float fs = clip.flash.get();
                float L = 0.55F * fs;

                if (fs > 0F && flashAge < 2.5F)
                {
                    float kk = 1F - flashAge / 2.5F;

                    glow(mp.x, mp.y, mp.z, 0.2F * fs, 1F, 0.95F, 0.7F, 0.95F * kk);
                    ribbon(mp.x, mp.y, mp.z, mp.x + fw.x * L * 1.6F, mp.y + fw.y * L * 1.6F, mp.z + fw.z * L * 1.6F, 0.07F * fs, 0.005F, 1F, 0.85F, 0.45F, 0.95F * kk, 0F);

                    for (int s = 0; s < 6; s++)
                    {
                        float a = s * TAU / 6F + rnd(s, (int) (rel * 3F)) * 0.6F;
                        float len = L * (0.5F + 0.5F * rnd(s, 7));
                        float dx = fw.x * 0.6F + (up.x * (float) Math.cos(a) + rt.x * (float) Math.sin(a)) * 0.8F;
                        float dy = fw.y * 0.6F + (up.y * (float) Math.cos(a) + rt.y * (float) Math.sin(a)) * 0.8F;
                        float dz = fw.z * 0.6F + (up.z * (float) Math.cos(a) + rt.z * (float) Math.sin(a)) * 0.8F;

                        ribbon(mp.x, mp.y, mp.z, mp.x + dx * len, mp.y + dy * len, mp.z + dz * len, 0.035F * fs, 0.003F, cr, cg, cb, 0.9F * kk, 0F);
                    }
                }

                float ls = clip.light.get();

                if (ls > 0F)
                {
                    float kl = k * k;

                    glow(mp.x + fw.x * 0.2F, mp.y + fw.y * 0.2F, mp.z + fw.z * 0.2F, 1.3F * ls, cr, cg * 0.9F, cb * 0.7F, 0.45F * kl);

                    /* light beam in front of the weapon (shows in the dark and in fog) */
                    float bl = 4F * ls;
                    float bx = mp.x + fw.x * bl, by = mp.y + fw.y * bl, bz = mp.z + fw.z * bl;

                    ribbon(mp.x, mp.y, mp.z, bx, by, bz, 0.15F * ls, 0.9F * ls, cr, cg, cb * 0.7F, 0.22F * kl, 0F);

                    /* lit ground in front */
                    float gx = mp.x + fw.x * 2.2F * ls, gz = mp.z + fw.z * 2.2F * ls, gr = 2.8F * ls;
                    int n = 20;

                    for (int s = 0; s < n; s++)
                    {
                        float a0 = s * TAU / n, a1 = (s + 1) * TAU / n;
                        float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

                        v(gx, ground + 0.02F, gz, cr, cg, cb * 0.7F, 0.32F * kl);
                        v(gx, ground + 0.02F, gz, cr, cg, cb * 0.7F, 0.32F * kl);
                        v(gx + c1 * gr, ground + 0.02F, gz + s1 * gr, cr, cg, cb * 0.7F, 0F);
                        v(gx + c0 * gr, ground + 0.02F, gz + s0 * gr, cr, cg, cb * 0.7F, 0F);
                    }
                }
            }

            if (clip.debug.get() == 1)
            {
                glow(mp.x, mp.y, mp.z, 0.06F, 1F, 0F, 0F, 1F);
                ribbon(mp.x, mp.y, mp.z, mp.x + fw.x * 0.5F, mp.y + fw.y * 0.5F, mp.z + fw.z * 0.5F, 0.01F, 0.01F, 0F, 0.4F, 1F, 1F, 1F);
            }

            end();

            /* ---- shell casings */
            if (clip.casings.get() == 1)
            {
                Vector3f sp = shellPoint(cache, partId, d, ent, clip, mp);
                Map<Integer, double[]> mine = thrown.computeIfAbsent(clip, (k) -> new HashMap<>());

                begin(false);

                for (int i = 0; i < clip.shots.get(); i++)
                {
                    float eject = clip.delay.get() + i * clip.rate.get() + 1F;

                    if (rel < eject)
                    {
                        mine.remove(i);

                        continue;
                    }

                    double[] st = mine.get(i);

                    if (st == null)
                    {
                        float side = d.shell != null && d.shell[0] < 0F ? -1F : 1F;
                        float r1 = rnd(i, 1), r2 = rnd(i, 2), r3 = rnd(i, 3);
                        float vx = rt.x * side * (1.6F + r1) + up.x * (1.4F + r2) - fw.x * (0.3F + r3 * 0.5F);
                        float vy = rt.y * side * (1.6F + r1) + up.y * (1.4F + r2) - fw.y * (0.3F + r3 * 0.5F);
                        float vz = rt.z * side * (1.6F + r1) + up.z * (1.4F + r2) - fw.z * (0.3F + r3 * 0.5F);

                        st = new double[] {sp.x + cam.x, sp.y + cam.y, sp.z + cam.z, vx, vy, vz, rel};
                        mine.put(i, st);
                    }

                    drawCasing(st, i, rel, ground + (float) cam.y, cam, clip.casingSize.get() * 0.5F * Math.max(scale * 16F, 0.5F));
                }

                end();
            }

            if (began)
            {
                cleanup();
            }
        }
    }

    private static void note(MatrixCache cache)
    {
        try
        {
            StringBuilder sb = new StringBuilder("Weapons: no muzzle bone found. Bones: ");
            int n = 0;

            for (String k : cache.keySet())
            {
                if (n++ > 24)
                {
                    break;
                }

                sb.append(k).append(' ');
            }

            MinecraftClient.getInstance().inGameHud.setOverlayMessage(net.minecraft.text.Text.literal(sb.toString()), false);
        }
        catch (Throwable t)
        {
            /* just a hint */
        }
    }

    /** blocks per model unit seen through the matrix (used to size the casings) */
    private static float unit(Matrix4f m)
    {
        return new Vector3f(m.m00(), m.m01(), m.m02()).length();
    }

    private static Vector3f shellPoint(MatrixCache cache, String partId, WeaponDefs.Def d, Matrix4f ent, WeaponClip clip, Vector3f muzzle)
    {
        MatrixCacheEntry e = find(cache, partId, "shell");

        if (e == null && d.bolt != null)
        {
            e = find(cache, partId, d.bolt);
        }

        if (e == null)
        {
            return new Vector3f(muzzle);
        }

        Matrix4f w = new Matrix4f(ent).mul(clip.source.get() == 1 ? e.origin() : e.matrix());

        return w.transformPosition(new Vector3f());
    }

    /** one casing: thrown out, falls with gravity, bounces once and lies on the ground */
    private static void drawCasing(double[] st, int idx, float rel, float groundY, Vec3d cam, float size)
    {
        float t = Math.max(0F, (rel - (float) st[6]) / 20F);
        double px = st[0], py = st[1], pz = st[2];
        double vx = st[3], vy = st[4], vz = st[5];
        float dt = 0.02F;
        int steps = Math.min(200, (int) (t / dt));
        float spin = 0F;

        for (int s = 0; s < steps; s++)
        {
            vy -= 22F * dt;
            px += vx * dt;
            py += vy * dt;
            pz += vz * dt;

            if (py < groundY + 0.012F)
            {
                py = groundY + 0.012F;

                if (Math.abs(vy) > 0.8F)
                {
                    vy = -vy * 0.35F;
                    vx *= 0.55F;
                    vz *= 0.55F;
                }
                else
                {
                    vy = 0F;
                    vx *= 0.8F;
                    vz *= 0.8F;
                }
            }

            if (vy != 0F || Math.abs(vx) + Math.abs(vz) > 0.05F)
            {
                spin += dt * (8F + 8F * rnd(idx, 5));
            }
        }

        float a = spin + rnd(idx, 9) * TAU;
        float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
        float[] ax = {ca, sa * 0.5F, sa * 0.8F}, ay = {-sa * 0.5F, ca, 0F}, az = {0F, 0F, 1F};

        normalize(ax);
        normalize(ay);

        float[] ez = cross(ax, ay);

        box((float) (px - cam.x), (float) (py - cam.y), (float) (pz - cam.z), ax, ay, ez, 0.045F * size, 0.012F * size, 0.012F * size, 0.88F, 0.66F, 0.22F);
    }

    private static void normalize(float[] a)
    {
        float l = (float) Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);

        if (l > 1e-6F)
        {
            a[0] /= l; a[1] /= l; a[2] /= l;
        }
    }

    private static float[] cross(float[] a, float[] b)
    {
        float[] c = {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};

        normalize(c);

        return c;
    }
}
