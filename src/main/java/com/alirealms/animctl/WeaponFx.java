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
import net.minecraft.util.Identifier;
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

    private static final Identifier TEX_PUFF = Identifier.of("bbsanimctl", "textures/fx/flame_puff.png");
    private static final Identifier TEX_BIG = Identifier.of("bbsanimctl", "textures/fx/flame_big.png");
    private static final Identifier TEX_V = Identifier.of("bbsanimctl", "textures/fx/flame_v.png");
    private static final Identifier TEX_SPARK = Identifier.of("bbsanimctl", "textures/fx/flame_spark.png");
    private static final Identifier TEX_BEAM = Identifier.of("bbsanimctl", "textures/fx/flame_beam.png");

    private static void beginTex(Identifier tex)
    {
        RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
        RenderSystem.setShaderTexture(0, tex);
        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
        RenderSystem.blendFunc(770, 1);
        buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
        count = 0;
    }

    /**
     * One flame sheet: starts at (bx,by,bz), grows along (fx,fy,fz) for len blocks, width w, turned to face the camera around its axis.
     * The flame textures have their narrow end at the bottom.
     */
    private static void flame(float bx, float by, float bz, float fx, float fy, float fz, float len, float w, float r, float g, float b, float a, boolean mirror)
    {
        float mx = -(bx + fx * len * 0.5F), my = -(by + fy * len * 0.5F), mz = -(bz + fz * len * 0.5F);
        float sx = fy * mz - fz * my, sy = fz * mx - fx * mz, sz = fx * my - fy * mx;
        float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);

        if (sl < 1e-6F)
        {
            return;
        }

        sx = sx / sl * w; sy = sy / sl * w; sz = sz / sl * w;

        float tx = bx + fx * len, ty = by + fy * len, tz = bz + fz * len;
        float u0 = mirror ? 1F : 0F, u1 = mirror ? 0F : 1F;

        buffer.vertex(view, bx - sx, by - sy, bz - sz).texture(u0, 1F).color(cl(r), cl(g), cl(b), cl(a));
        buffer.vertex(view, bx + sx, by + sy, bz + sz).texture(u1, 1F).color(cl(r), cl(g), cl(b), cl(a));
        buffer.vertex(view, tx + sx, ty + sy, tz + sz).texture(u1, 0F).color(cl(r), cl(g), cl(b), cl(a));
        buffer.vertex(view, tx - sx, ty - sy, tz - sz).texture(u0, 0F).color(cl(r), cl(g), cl(b), cl(a));
        count += 4;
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
            boolean pivot = clip.source.get() == 1;
            Matrix4f wm = new Matrix4f(ent).mul(pivot ? mz.origin() : mz.matrix());
            Matrix4f wo = new Matrix4f(ent).mul(pivot ? mz.matrix() : mz.origin());
            Vector3f mp = wm.transformPosition(new Vector3f());
            Vector3f mo = wo.transformPosition(new Vector3f());
            Vector3f fw = wm.transformDirection(new Vector3f(0, 0, -1)).normalize();
            Vector3f up = wm.transformDirection(new Vector3f(0, 1, 0)).normalize();
            Vector3f rt = wm.transformDirection(new Vector3f(1, 0, 0)).normalize();

            /* which way the barrel points: the model axis, turned so it points AWAY from the holder's chest */
            Vector3f feet = ent.transformPosition(new Vector3f());
            Vector3f chest = new Vector3f(feet.x, feet.y + 1.1F, feet.z);
            Vector3f ray = new Vector3f(mp).sub(chest);
            int mode = clip.flip.get();

            if (mode == 0)
            {
                if (ray.lengthSquared() > 1e-8F && fw.dot(ray) < 0F)
                {
                    fw.negate();
                    rt.negate();
                }
            }
            else
            {
                float[][] axes = {{0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}, {0, 1, 0}, {0, -1, 0}};
                float[] ax = axes[Math.min(6, mode) - 1];

                wm.transformDirection(new Vector3f(ax[0], ax[1], ax[2]), fw).normalize();
            }

            /* blocks per model unit, measured on this weapon: the muzzle really is |muzzle| units away from the model origin */
            float mu = (float) Math.sqrt(d.muzzle[0] * d.muzzle[0] + d.muzzle[1] * d.muzzle[1] + d.muzzle[2] * d.muzzle[2]);
            Vector3f along = new Vector3f(mp).sub(mo);
            float bpu = along.length() > 1e-5F && mu > 1F ? along.length() / mu : unit(wm) < 0.5F ? unit(wm) : unit(wm) / 16F;

            bpu = Math.max(bpu, 0.002F);

            float ground = (float) (entity.getPrevY() + (entity.getY() - entity.getPrevY()) * partial - cam.y);
            float cr = ((clip.color.get() >> 16) & 255) / 255F, cg = ((clip.color.get() >> 8) & 255) / 255F, cb = (clip.color.get() & 255) / 255F;
            float flashAge = 99F;
            int flashShot = 0;
            float begin = clip.begin.get();
            float T = rel + begin;
            WeaponDefs.Plan plan = WeaponDefs.plan(clip, d, begin + clip.duration.get() + 1F);

            /* only the shots that belong to THIS part of the clip: a split clip continues the same sequence and stops where it ends */
            for (int i = 0; i < plan.shots.size(); i++)
            {
                float st = plan.shots.get(i);

                if (st < begin - 0.001F || st >= begin + clip.duration.get())
                {
                    continue;
                }

                float age = T - st;

                if (age >= 0F && age < flashAge)
                {
                    flashAge = age;
                    flashShot = i;
                }
            }

            /* ---- light of the shot: glow, beam and the lit ground (additive, no texture) */
            begin(true);

            if (flashAge < 3F)
            {
                float k = Math.max(0F, 1F - flashAge / 3F);
                float ls = clip.light.get();

                if (clip.flash.get() > 0F && flashAge < 2F)
                {
                    float kk = 1F - flashAge / 2F;

                    glow(mp.x, mp.y, mp.z, d.flashLen * bpu * 0.22F * clip.flash.get(), 1F, 0.85F, 0.55F, 0.55F * kk);
                }

                if (ls > 0F)
                {
                    /* a soft warm glow around the muzzle and a faint pool of light on the floor in front of it */
                    float kl = k * k;
                    float gl = Math.max(0.35F, d.flashLen * bpu * 1.6F);

                    glow(mp.x + fw.x * 0.1F, mp.y + fw.y * 0.1F, mp.z + fw.z * 0.1F, gl * ls, cr, cg * 0.85F, cb * 0.6F, 0.16F * kl);

                    float gx = mp.x + fw.x * 0.9F * ls, gz = mp.z + fw.z * 0.9F * ls, gr = 1.5F * ls;
                    int n = 20;

                    for (int s2 = 0; s2 < n; s2++)
                    {
                        float a0 = s2 * TAU / n, a1 = (s2 + 1) * TAU / n;
                        float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

                        v(gx, ground + 0.02F, gz, cr, cg, cb * 0.6F, 0.12F * kl);
                        v(gx, ground + 0.02F, gz, cr, cg, cb * 0.6F, 0.12F * kl);
                        v(gx + c1 * gr, ground + 0.02F, gz + s1 * gr, cr, cg, cb * 0.6F, 0F);
                        v(gx + c0 * gr, ground + 0.02F, gz + s0 * gr, cr, cg, cb * 0.6F, 0F);
                    }
                }
            }

            if (clip.debug.get() == 1)
            {
                glow(mp.x, mp.y, mp.z, 0.03F, 1F, 0F, 0F, 1F);
                glow(mo.x, mo.y, mo.z, 0.03F, 0F, 1F, 0F, 1F);
                ribbon(mp.x, mp.y, mp.z, mp.x + fw.x * 0.4F, mp.y + fw.y * 0.4F, mp.z + fw.z * 0.4F, 0.005F, 0.005F, 0F, 0.4F, 1F, 1F, 1F);
            }

            end();

            /* ---- the flame of the shot (flame VFX textures by space88engineer, CC-BY 4.0) */
            if (flashAge < 3.2F && clip.flash.get() > 0F)
            {
                float L = d.flashLen * bpu * 0.8F * clip.flash.get();
                float grow = Math.min(1F, 0.35F + flashAge * 0.9F);
                float fade = Math.max(0F, 1F - flashAge / 3.2F);
                boolean mir = rnd(flashShot, 11) > 0.5F;
                float jit = 0.85F + 0.3F * rnd(flashShot, 12);
                float len = L * grow * jit;
                float bx = mp.x + fw.x * L * 0.05F, by = mp.y + fw.y * L * 0.05F, bz = mp.z + fw.z * L * 0.05F;

                beginTex(TEX_V);
                flame(bx, by, bz, fw.x, fw.y, fw.z, len * 0.9F, len * 0.30F, 1F, 0.75F, 0.5F, 0.9F * fade, mir);
                end();
                beginTex(TEX_BIG);
                flame(bx, by, bz, fw.x, fw.y, fw.z, len * 1.0F, len * 0.26F, 1F, 0.95F, 0.85F, 0.95F * fade, !mir);
                end();
                beginTex(TEX_PUFF);
                flame(bx, by, bz, fw.x, fw.y, fw.z, len * 0.7F, len * 0.25F, 1F, 1F, 0.95F, fade, mir);
                end();
                beginTex(TEX_BEAM);
                flame(bx, by, bz, fw.x, fw.y, fw.z, len * 1.7F, len * 0.09F, 1F, 0.9F, 0.7F, 0.9F * fade, mir);
                end();

                if (flashAge < 2.4F)
                {
                    beginTex(TEX_SPARK);
                    flame(bx, by, bz, fw.x, fw.y, fw.z, len * 1.5F, len * 0.5F, 1F, 0.9F, 0.7F, 0.9F * fade, mir);
                    end();
                }
            }

            cleanup();

            /* ---- shell casings */
            if (clip.casings.get() == 1 && d.eject >= 0F)
            {
                Vector3f sp = shellPoint(cache, partId, d, ent, clip, mp, mo, up, bpu);
                Map<Integer, double[]> mine = thrown.computeIfAbsent(clip, (k) -> new HashMap<>());
                float speed = Math.max(0.3F, Math.min(2.5F, bpu * 16F));

                begin(false);

                for (int i = 0; i < plan.shots.size(); i++)
                {
                    float st0 = plan.shots.get(i);

                    if (st0 < begin - 0.001F || st0 >= begin + clip.duration.get())
                    {
                        continue;
                    }

                    float eject = st0 + d.eject;

                    if (T < eject)
                    {
                        mine.remove(i);

                        continue;
                    }

                    double[] st = mine.get(i);

                    if (st == null)
                    {
                        float side = d.shell != null && d.shell[0] < 0F ? -1F : 1F;
                        float r1 = rnd(i, 1), r2 = rnd(i, 2), r3 = rnd(i, 3);
                        float vx = (rt.x * side * (1.6F + r1) + up.x * (1.4F + r2) - fw.x * (0.3F + r3 * 0.5F)) * speed;
                        float vy = (rt.y * side * (1.6F + r1) + up.y * (1.4F + r2) - fw.y * (0.3F + r3 * 0.5F)) * speed;
                        float vz = (rt.z * side * (1.6F + r1) + up.z * (1.4F + r2) - fw.z * (0.3F + r3 * 0.5F)) * speed;

                        st = new double[] {sp.x + cam.x, sp.y + cam.y, sp.z + cam.z, vx, vy, vz, rel};
                        mine.put(i, st);
                    }

                    drawCasing(st, i, rel, ground + (float) cam.y, cam, bpu * clip.casingSize.get() * (d.kind == WeaponDefs.SHOTGUN ? 1.8F : 1F));
                }

                end();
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

    private static Vector3f shellPoint(MatrixCache cache, String partId, WeaponDefs.Def d, Matrix4f ent, WeaponClip clip, Vector3f muzzle, Vector3f origin, Vector3f up, float bpu)
    {
        MatrixCacheEntry e = find(cache, partId, "shell");

        if (e == null && d.bolt != null)
        {
            e = find(cache, partId, d.bolt);
        }

        if (e == null)
        {
            /* no door on this model: the casing leaves near the middle of the weapon, a little above the grip */
            return new Vector3f(origin).fma(8F * bpu, up);
        }

        Matrix4f w = new Matrix4f(ent).mul(clip.source.get() == 1 ? e.origin() : e.matrix());

        return w.transformPosition(new Vector3f());
    }

    /** one casing: thrown out, falls with gravity, bounces once and lies on the ground */
    private static void drawCasing(double[] st, int idx, float rel, float groundY, Vec3d cam, float size)
    {
        size = Math.max(size, 0.004F);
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

        box((float) (px - cam.x), (float) (py - cam.y), (float) (pz - cam.z), ax, ay, ez, 1.1F * size, 0.3F * size, 0.3F * size, 0.88F, 0.66F, 0.22F);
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
