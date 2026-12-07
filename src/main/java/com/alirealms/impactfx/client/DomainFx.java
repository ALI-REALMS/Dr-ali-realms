package com.alirealms.impactfx.client;

import com.alirealms.impactfx.DomainClip;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import mchorse.bbs_mod.api.client.events.FilmEvents;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.GlUniform;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.List;

/**
 * Domain FX: a full screen pass that replaces the sky (no sun / clouds), turns the ground into a reflective moving sea and
 * draws a black dome with a glowing ring. Runs right after BBS drew the actors, before the other film effects.
 */
public final class DomainFx
{
    private static ShaderProgram prog;
    private static SimpleFramebuffer snap, snapPre;

    /** true while a Domain FX clip is playing: the real clouds are not drawn */
    public static volatile boolean hideClouds;

    private DomainFx() {}

    public static void init()
    {
        CoreShaderRegistrationCallback.EVENT.register((context) ->
            context.register(new Identifier("impactfx", "domain"), VertexFormats.POSITION, (p) -> prog = p));

        WorldRenderEvents.START.register((context) -> hideClouds = false);

        FilmEvents.RENDER_AFTER.register((controller, context) ->
        {
            if (Compat.shadow())
            {
                return;
            }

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

    private static void u4(String name, float a, float b, float c, float d)
    {
        GlUniform u = prog.getUniform(name);

        if (u != null)
        {
            u.set(a, b, c, d);
        }
    }

    private static void um(String name, Matrix4f m)
    {
        GlUniform u = prog.getUniform(name);

        if (u != null)
        {
            u.set(m);
        }
    }

    /** rotates the hue of an rgb colour */
    private static float[] hue(int rgb, float deg)
    {
        float r = ((rgb >> 16) & 255) / 255F, g = ((rgb >> 8) & 255) / 255F, b = (rgb & 255) / 255F;
        float a = (float) Math.toRadians(deg), c = (float) Math.cos(a), s = (float) Math.sin(a);
        float k = 1F / 3F, q = (float) Math.sqrt(k);

        float[] m = {
            c + (1F - c) * k, k * (1F - c) - q * s, k * (1F - c) + q * s,
            k * (1F - c) + q * s, c + k * (1F - c), k * (1F - c) - q * s,
            k * (1F - c) - q * s, k * (1F - c) + q * s, c + k * (1F - c)
        };

        return new float[] {
            clamp(m[0] * r + m[1] * g + m[2] * b), clamp(m[3] * r + m[4] * g + m[5] * b), clamp(m[6] * r + m[7] * g + m[8] * b)
        };
    }

    private static float clamp(float v)
    {
        return Math.max(0F, Math.min(1F, v));
    }

    private static void render(BaseFilmController controller, WorldRenderContext context)
    {
        if (prog == null || controller == null || controller.film == null || controller.film.camera == null || context.matrixStack() == null)
        {
            return;
        }

        List<DomainClip> clips = controller.film.camera.getClips(DomainClip.class);

        if (clips.isEmpty())
        {
            return;
        }

        int tick = controller.getTick();
        float partial = Gfx.partial(context);
        Vec3d cam = context.camera().getPos();
        List<Replay> replays = controller.film.replays.getList();
        DomainClip use = null;
        float rel = 0F, amount = 0F;

        for (DomainClip clip : clips)
        {
            if (!clip.enabled.get() || !clip.isInside(tick))
            {
                continue;
            }

            int duration = Math.max(1, clip.duration.get());
            float r = (tick - clip.tick.get()) + partial;
            float a = clip.envelope.factorEnabled(duration, r);

            if (a > 0.001F)
            {
                use = clip;
                rel = r;
                amount = a;
            }
        }

        if (use == null)
        {
            return;
        }

        DomainClip c = use;
        double x = c.x.get(), y = c.y.get(), z = c.z.get();

        if (c.mode.get() == 1)
        {
            int index = c.actor.get() - 1;

            if (index >= 0 && index < replays.size())
            {
                IEntity entity = controller.getEntities().get(replays.get(index).getId());

                if (entity != null)
                {
                    x += entity.getPrevX() + (entity.getX() - entity.getPrevX()) * partial;
                    y += entity.getPrevY() + (entity.getY() - entity.getPrevY()) * partial;
                    z += entity.getPrevZ() + (entity.getZ() - entity.getPrevZ()) * partial;
                }
            }
        }

        if (Double.isNaN(x + y + z))
        {
            return;
        }

        hideClouds = c.hideClouds.get() == 1;

        Matrix4f projM = new Matrix4f(RenderSystem.getProjectionMatrix());
        org.joml.Quaternionf rot = new org.joml.Quaternionf(context.camera().getRotation());
        /* the camera rotation itself (same as 1.21): right for any camera pose, also the editor flight camera */
        Matrix4f viewM = new Matrix4f().rotation(new org.joml.Quaternionf(rot).conjugate());

        if (Compat.iris())
        {
            /* shader pack: the pack owns the picture until its final pass, so the domain is drawn later, from the HUD callback */
            pending = new Object[] {c, rel, amount, x, y, z, cam, rot, viewM, projM};
            irisSeen = System.nanoTime();

            return;
        }

        draw(c, rel, amount, x, y, z, cam, rot, viewM, projM, null);
    }

    static volatile long irisSeen;
    private static Object[] pending;

    /** shader packs: draws the domain on the finished image (called after the pack's final pass) */
    static void flushIris(net.minecraft.client.gl.Framebuffer target)
    {
        Object[] p = pending;

        pending = null;

        if (p == null || prog == null || System.nanoTime() - irisSeen > 300_000_000L)
        {
            return;
        }

        try
        {
            draw((DomainClip) p[0], (Float) p[1], (Float) p[2], (Double) p[3], (Double) p[4], (Double) p[5], (Vec3d) p[6], (org.joml.Quaternionf) p[7], (Matrix4f) p[8], (Matrix4f) p[9], target);
        }
        catch (Throwable t)
        {
            /* never break the frame */
        }
    }

    private static void draw(DomainClip c, float rel, float amount, double x, double y, double z, Vec3d cam, org.joml.Quaternionf rot, Matrix4f viewM, Matrix4f projM, net.minecraft.client.gl.Framebuffer irisTarget)
    {
        if (irisTarget != null)
        {
            irisTarget.beginWrite(false);
        }

        MinecraftClient mc = MinecraftClient.getInstance();

        /* work on the framebuffer that is being drawn right now (the film preview may not use the main one) */
        int drawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int readFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int[] vp = new int[4];

        GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);

        if (drawFbo == 0)
        {
            drawFbo = mc.getFramebuffer().fbo;
        }

        int w = mc.getFramebuffer().textureWidth, h = mc.getFramebuffer().textureHeight;

        if (drawFbo != mc.getFramebuffer().fbo)
        {
            int type = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);

            if (type != GL11.GL_TEXTURE)
            {
                return;
            }

            int tex = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
            int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

            GlStateManager._bindTexture(tex);
            w = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
            h = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            GlStateManager._bindTexture(prevTex);
        }

        if (w <= 0 || h <= 0)
        {
            return;
        }

        /* creating / resizing a framebuffer binds it: put the bindings back afterwards */
        if (snap == null)
        {
            snap = new SimpleFramebuffer(w, h, true, MinecraftClient.IS_SYSTEM_MAC);
        }
        else if (snap.textureWidth != w || snap.textureHeight != h)
        {
            snap.resize(w, h, MinecraftClient.IS_SYSTEM_MAC);
        }

        /* the finished picture and its depth */
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, drawFbo);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, snap.fbo);
        GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFbo);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFbo);
        GlStateManager._viewport(vp[0], vp[1], vp[2], vp[3]);

        float time = rel / 20F * c.speed.get();
        int duration = Math.max(1, c.duration.get());
        float prog01 = Math.min(1F, rel / duration);
        float open = c.open.get();

        if (c.autoOpen.get() == 1)
        {
            float k = Math.min(1F, prog01 / 0.35F);

            open *= k * k * (3F - 2F * k);
        }

        float ax = (float) (x - cam.x), ay = (float) (y - cam.y), az = (float) (z - cam.z);
        float gy = ay + c.ground.get();
        float hl = (float) Math.sqrt(ax * ax + az * az);
        float dx = hl > 0.001F ? ax / hl : 0F, dz = hl > 0.001F ? az / hl : -1F;

        if (hl <= 0.001F)
        {
            /* nothing to look towards: the direction the camera faces */
            org.joml.Vector3f f = new org.joml.Vector3f(0F, 0F, -1F);

            rot.transform(f);
            float fl = (float) Math.sqrt(f.x * f.x + f.z * f.z);

            if (fl > 0.001F)
            {
                dx = f.x / fl;
                dz = f.z / fl;
            }
        }

        float reveal = c.reveal.get();

        if (c.autoReveal.get() == 1)
        {
            float k = Math.min(1F, prog01 / Math.max(0.02F, c.revealTime.get()));

            reveal *= 1F - (1F - k) * (1F - k);
        }

        float er = (float) Math.toRadians(c.domeRise.get());
        float dirY = (float) Math.sin(er), dirH = (float) Math.cos(er);

        float[] col = hue(c.color.get(), c.hue.get());
        float[] dk = hue(c.dark.get(), c.hue.get());

        Matrix4f view = viewM;
        Matrix4f proj = projM;

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        RenderSystem.setShader(() -> prog);
        RenderSystem.setShaderTexture(0, snap.getColorAttachment());
        int irisDepth = irisTarget != null ? ImpactRenderer.postDepthTex() : -1;

        /* shader packs: the main framebuffer's depth is empty, the scene depth was copied from the pack's own buffers */
        RenderSystem.setShaderTexture(1, irisDepth > 0 ? irisDepth : snap.getDepthAttachment());

        um("InvProj", new Matrix4f(proj).invert());
        um("InvView", new Matrix4f(view).invert());
        um("Proj", proj);
        um("View", view);
        u4("D0", gy, Math.max(0F, Math.min(1F, c.mix.get() * amount)), Math.max(open, 0.0001F), time);
        u4("D1", col[0], col[1], col[2], c.cloud.get());
        u4("D2", dk[0], dk[1], dk[2], c.wave.get());
        u4("D3", dx * dirH, dirY, dz * dirH, (float) Math.toRadians(c.domeSize.get()) * open);
        u4("D4", c.ringSize.get(), c.glow.get() * Math.min(1F, open * 2F), c.reflection.get(), c.cloudCeil.get());
        u4("D5", ax, az, c.ripples.get(), c.waveSpeed.get());
        u4("D6", c.ringBright.get(), c.skyBright.get(), c.domeDark.get(), c.fog.get());

        u4("D7", c.type.get(), c.size.get(), c.height.get(), c.side.get());
        u4("D8", c.depth.get(), c.jagged.get(), c.keep.get(), c.bright.get());
        u4("D9", ay, reveal, 0F, 0F);

        SimpleFramebuffer[] pre = irisTarget != null ? null : ImpactRenderer.preSnapshots();

        /* pass 0: the picture; pass 1: the picture from before the actors (what a dissolving character reveals), so it shows the domain too */
        for (int pass = 0; pass < 2; pass++)
        {
            if (pass == 1)
            {
                if (pre == null)
                {
                    break;
                }

                if (snapPre == null)
                {
                    snapPre = new SimpleFramebuffer(pre[0].textureWidth, pre[0].textureHeight, false, MinecraftClient.IS_SYSTEM_MAC);
                }
                else if (snapPre.textureWidth != pre[0].textureWidth || snapPre.textureHeight != pre[0].textureHeight)
                {
                    snapPre.resize(pre[0].textureWidth, pre[0].textureHeight, MinecraftClient.IS_SYSTEM_MAC);
                }

                snapPre.beginWrite(true);
                RenderSystem.setShaderTexture(0, pre[0].getColorAttachment());
                RenderSystem.setShaderTexture(1, pre[1].getDepthAttachment());
            }

            BufferBuilder buffer = Tessellator.getInstance().getBuffer();

            buffer.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION);
            buffer.vertex(-1F, -1F, 0F).next();
            buffer.vertex(1F, -1F, 0F).next();
            buffer.vertex(1F, 1F, 0F).next();
            buffer.vertex(-1F, 1F, 0F).next();
            BufferRenderer.drawWithGlobalProgram(buffer.end());

            if (pass == 1)
            {
                GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, snapPre.fbo);
                GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, pre[0].fbo);
                GL30.glBlitFramebuffer(0, 0, snapPre.textureWidth, snapPre.textureHeight, 0, 0, pre[0].textureWidth, pre[0].textureHeight, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
                GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFbo);
                GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFbo);
            }
        }

        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(515);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFbo);
        GlStateManager._viewport(vp[0], vp[1], vp[2], vp[3]);
    }
}
