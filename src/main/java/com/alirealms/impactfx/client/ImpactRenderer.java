package com.alirealms.impactfx.client;

import com.alirealms.impactfx.ImpactClip;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import mchorse.bbs_mod.api.client.events.FilmEvents;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.forms.entities.IEntity;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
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
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.List;

/**
 * Full-screen post effect. The BBS film controller that rendered this frame is remembered in
 * FilmEvents.RENDER_AFTER; the effect itself is drawn at WorldRenderEvents.LAST so that the sky,
 * terrain, entities, particles and weather are already in the main framebuffer.
 */
public final class ImpactRenderer
{
    private static ShaderProgram program;
    private static SimpleFramebuffer copy;
    private static ShaderProgram depthCopy;
    private static ShaderProgram auraProg;
    private static ShaderProgram dissolveProg;
    private static SimpleFramebuffer colorPre;
    /* picture after the actors and the film-time effects, picture before / after the effects drawn at LAST (aura...) */
    private static SimpleFramebuffer colorPost, colorLast, colorNow;
    private static boolean postColorDone;
    /* the actors as they were drawn, before any effect of the film touched the picture (taken at the first RENDER_AFTER) */
    private static SimpleFramebuffer colorActors, depthTmp;
    private static boolean actorsDone;
    private static boolean colorDone;
    private static volatile boolean dissolveFilm;
    private static final java.util.List<float[]> dissolveReq = new java.util.ArrayList<>();
    private static volatile long dissolveSeen;

    /* body-aura requests (Power FX type 6), filled while the film renders, drawn after the world */
    private static final java.util.List<float[]> auraReq = new java.util.ArrayList<>();
    private static Matrix4f auraProj = new Matrix4f();
    private static Matrix4f auraView = new Matrix4f();
    private static volatile long auraSeen;

    /**
     * Character mask: the depth buffer is copied right before and right after BBS draws the film actors.
     * A pixel whose depth got nearer in between belongs to a character. The copy goes through a tiny
     * shader (gl_FragDepth) so it works with whatever depth format the bound framebuffer has (shader packs).
     */
    private static SimpleFramebuffer depthPre;
    private static SimpleFramebuffer depthPost;
    private static boolean preDone;
    private static boolean postDone;
    private static volatile BaseFilmController lastController;
    private static volatile BaseFilmController pending;
    private static Quaternionf snapRot = new Quaternionf();
    private static Vec3d snapPos = Vec3d.ZERO;
    private static Matrix4f snapProj = new Matrix4f();

    public static volatile boolean enabled = true;

    private ImpactRenderer() {}

    public static void init()
    {
        CoreShaderRegistrationCallback.EVENT.register((context) ->
            {
                context.register(new Identifier("impactfx", "impact"), VertexFormats.POSITION, (p) -> program = p);
                context.register(new Identifier("impactfx", "depthcopy"), VertexFormats.POSITION, (p) -> depthCopy = p);
                context.register(new Identifier("impactfx", "glow"), VertexFormats.POSITION_COLOR, (p) -> Gfx.glow = p);
                context.register(new Identifier("impactfx", "glowlate"), VertexFormats.POSITION_COLOR, (p) -> Gfx.glowLate = p);
                context.register(new Identifier("impactfx", "glowtexlate"), VertexFormats.POSITION_TEXTURE_COLOR, (p) -> Gfx.glowTexLate = p);
                context.register(new Identifier("impactfx", "aura"), VertexFormats.POSITION, (p) -> auraProg = p);
                context.register(new Identifier("impactfx", "dissolve"), VertexFormats.POSITION, (p) -> dissolveProg = p);
            });

      FilmEvents.RENDER_AFTER.register((controller, context) ->
{
    if (Compat.shadow())
    {
        return;
    }

    pending = controller != null
        && controller.film != null
        && controller.film.camera != null
        ? controller
        : null;

    if (pending != null)
    {
        lastController = pending;
        snapRot = new Quaternionf(context.camera().getRotation());
        snapPos = context.camera().getPos();
        snapProj = new Matrix4f(RenderSystem.getProjectionMatrix());

        try
        {
            impactDissolve(controller, context);
        }
        catch (Throwable t)
        {
            /* never break the film render */
        }
    }
});

        /* depth snapshots around BBS's own listener: AFTER_ENTITIES normally, LAST with a shader pack */
        Identifier early = new Identifier("impactfx", "mask_before");
        Identifier late = new Identifier("impactfx", "mask_after");

        WorldRenderEvents.START.register((context) ->
        {
            auraReq.clear();
            dissolveReq.clear();
            preDone = false;
            postDone = false;
            colorDone = false;
            postColorDone = false;
            actorsDone = false;
            colorActorsOk = false;
        });

        WorldRenderEvents.AFTER_ENTITIES.addPhaseOrdering(early, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
        WorldRenderEvents.AFTER_ENTITIES.addPhaseOrdering(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, late);
        WorldRenderEvents.AFTER_ENTITIES.register(early, (context) -> snapshot(true, false));
        WorldRenderEvents.AFTER_ENTITIES.register(late, (context) -> snapshot(false, false));
        WorldRenderEvents.LAST.addPhaseOrdering(early, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
        WorldRenderEvents.LAST.addPhaseOrdering(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, late);
        WorldRenderEvents.LAST.register(early, (context) -> snapshot(true, true));
        WorldRenderEvents.LAST.register(late, (context) -> snapshot(false, true));

        WorldRenderEvents.LAST.register((context) ->
        {
            /* with a shader pack the main framebuffer only holds the finished image after the pack's final pass,
               so the effect is drawn later, from the HUD callback */
            if (!Compat.iris())
            {
                try
                {
                    boolean dis = !dissolveReq.isEmpty() && colorDone && postColorDone && colorPre != null;

                    if (dis)
                    {
                        /* the picture before the effects drawn here, to tell afterwards which pixels they painted (and keep the rain) */
                        colorLast = ensure(colorLast, colorPre.textureWidth, colorPre.textureHeight);
                        blitCurrent(colorLast, colorPre.textureWidth, colorPre.textureHeight);
                    }

                    runAura(MinecraftClient.getInstance().getFramebuffer());

                    if (dis)
                    {
                        colorNow = ensure(colorNow, colorPre.textureWidth, colorPre.textureHeight);
                        blitCurrent(colorNow, colorPre.textureWidth, colorPre.textureHeight);
                    }

                    /* the dissolve takes away the aura and the effects of the character, not the rain or the world ... */
                    runDissolve(MinecraftClient.getInstance().getFramebuffer());
                    /* ... and Impact FX is drawn after it, so it always stays visible */
                }
                catch (Throwable t)
                {
                    /* whatever happens here, Impact FX below must still be drawn */
                    dissolveReq.clear();
                }

                run(false);
            }
        });

        net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register((context, tickCounter) ->
        {
            if (Compat.iris())
            {
                run(true);
            }
        });

        Gfx.initLate();
    }

    /** the Impact FX clips with a character vanish: asks for the dissolve of the picked replay, and keeps the actors' picture */
    private static void impactDissolve(BaseFilmController controller, net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext context)
    {
        if (context.matrixStack() == null)
        {
            return;
        }

        List<ImpactClip> clips = controller.film.camera.getClips(ImpactClip.class);
        boolean need = false;

        for (ImpactClip clip : clips)
        {
            need |= clip.dissolve.get() > 0;
        }

        for (com.alirealms.impactfx.EffectClip clip : controller.film.camera.getClips(com.alirealms.impactfx.EffectClip.class))
        {
            need |= clip.fx.get() == 0 && clip.mode.get() == 1 || clip.fx.get() >= 11 && clip.fx.get() <= 13;
        }

        if (!need)
        {
            return;
        }

        if (!actorsDone)
        {
            actorsDone = true;

            if (!Compat.iris())
            {
                snapshotActors();
            }
        }

        int tick = controller.getTick();
        float partial = Gfx.partial(context);
        net.minecraft.util.math.Vec3d cam = context.camera().getPos();
        List<mchorse.bbs_mod.film.replays.Replay> replays = controller.film.replays.getList();

        for (ImpactClip clip : clips)
        {
            if (clip.dissolve.get() <= 0 || !clip.enabled.get() || !clip.isInside(tick))
            {
                continue;
            }

            int duration = Math.max(1, clip.duration.get());
            float rel = (tick - clip.tick.get()) + partial;
            float amount = clip.envelope.factorEnabled(duration, rel);
            int index = clip.dissolveActor.get() - 1;

            if (amount <= 0.001F || index < 0 || index >= replays.size())
            {
                continue;
            }

            mchorse.bbs_mod.forms.entities.IEntity entity = controller.getEntities().get(replays.get(index).getId());

            if (entity == null)
            {
                continue;
            }

            double ax = entity.getPrevX() + (entity.getX() - entity.getPrevX()) * partial;
            double ay = entity.getPrevY() + (entity.getY() - entity.getPrevY()) * partial;
            double az = entity.getPrevZ() + (entity.getZ() - entity.getPrevZ()) * partial;
            float p = Math.min(1F, Math.max(0F, (rel / duration) * clip.dissolveSpeed.get()));
            int mode = clip.dissolve.get() - 1;

            addDissolve(context.matrixStack().peek().getPositionMatrix(), (float) (ax - cam.x), (float) (ay - cam.y), (float) (az - cam.z), clip.actorHeight.get(), mode, p,
                0.04F, 10F, clip.dissolveCore.get(), clip.dissolveEdge.get(), 1.2F * amount, rel / 20F, mode == 1 ? 14 : mode == 2 ? 42 : 40, 5, 0.35F, 0.08F, 0F, 0F);
        }
    }

    /** colour of the picture being drawn right now: the actors are in it, the effects of the film are not yet */
    private static void snapshotActors()
    {
        int fbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);

        if (fbo == 0)
        {
            return;
        }

        int type = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);

        if (type != GL11.GL_TEXTURE)
        {
            return;
        }

        int tex = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

        GlStateManager._bindTexture(tex);

        int w = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int h = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);

        GlStateManager._bindTexture(prevTex);

        if (w > 0 && h > 0)
        {
            colorActors = ensure(colorActors, w, h);
            blitCurrent(colorActors, w, h);
            colorActorsOk = true;
        }
    }

    private static boolean colorActorsOk;

    /** true when some film that is being rendered contains at least one impact clip */
    private static boolean hasImpactClips()
    {
        if (System.nanoTime() - DomainFx.irisSeen < 500_000_000L)
        {
            return true;
        }

        dissolveFilm = false;

        if (System.nanoTime() - dissolveSeen < 400_000_000L)
        {
            dissolveFilm = true;
        }

        if (System.nanoTime() - auraSeen < 400_000_000L || dissolveFilm)
        {
            return true;
        }

        try
        {
            BaseFilmController last = lastController;

            if (last != null && last.film != null && last.film.camera != null && (!last.film.camera.getClips(ImpactClip.class).isEmpty() || hasDissolve(last)))
            {
                return true;
            }

            mchorse.bbs_mod.film.Films films = mchorse.bbs_mod.BBSModClient.getFilms();

            if (films != null)
            {
                for (BaseFilmController controller : films.getControllers())
                {
                    if (controller != null && controller.film != null && controller.film.camera != null
                        && (!controller.film.camera.getClips(ImpactClip.class).isEmpty() || hasDissolve(controller)))
                    {
                        return true;
                    }
                }
            }
        }
        catch (RuntimeException ignored)
        {
            /* never break the world render because of a mask lookup */
        }

        return false;
    }

    /** true when the film has an effect fx clip of the dissolve types (11-13) */
    private static boolean hasDissolve(BaseFilmController c)
    {
        for (ImpactClip clip : c.film.camera.getClips(ImpactClip.class))
        {
            if (clip.dissolve.get() > 0)
            {
                dissolveFilm = true;

                return true;
            }
        }

        for (mchorse.bbs_mod.camera.clips.CameraClip clip : c.film.camera.getClips(com.alirealms.impactfx.PowerClip.class))
        {
            if (((com.alirealms.impactfx.PowerClip) clip).type.get() >= 8)
            {
                dissolveFilm = true;

                return true;
            }
        }

        for (mchorse.bbs_mod.camera.clips.CameraClip clip : c.film.camera.getClips(com.alirealms.impactfx.EffectClip.class))
        {
            int fx = ((com.alirealms.impactfx.EffectClip) clip).fx.get();

            if (fx >= 11 && fx <= 13 || fx == 0 && ((com.alirealms.impactfx.EffectClip) clip).mode.get() == 1)
            {
                dissolveFilm = true;

                return true;
            }
        }

        return false;
    }

    /** copies the colour of the framebuffer that is being drawn into dst */
    private static void blitCurrent(SimpleFramebuffer dst, int w, int h)
    {
        int fbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int readFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);

        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, fbo);
        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dst.fbo);
        GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFbo);
        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
    }

    /** colour and depth of the picture from before the actors were drawn (null when not taken this frame) */
    /** the scene depth copied at the end of the world render (shader packs), -1 when there is none */
    static int postDepthTex()
    {
        return postDone && depthPost != null ? depthPost.getDepthAttachment() : -1;
    }

    static SimpleFramebuffer[] preSnapshots()
    {
        return preDone && colorDone && colorPre != null && depthPre != null ? new SimpleFramebuffer[] {colorPre, depthPre} : null;
    }

    private static SimpleFramebuffer ensure(SimpleFramebuffer fb, int w, int h)
    {
        if (fb == null)
        {
            return new SimpleFramebuffer(w, h, true, MinecraftClient.IS_SYSTEM_MAC);
        }

        if (fb.textureWidth != w || fb.textureHeight != h)
        {
            fb.resize(w, h, MinecraftClient.IS_SYSTEM_MAC);
        }

        return fb;
    }

    /** copies the depth of the currently bound framebuffer into depthPre / depthPost */
    private static void snapshot(boolean pre, boolean lastEvent)
    {
        if (lastEvent != Compat.iris() || depthCopy == null || !enabled || Compat.shadow())
        {
            return;
        }

        if (!pre && !preDone)
        {
            return;
        }

        try
        {
            if (pre && !hasImpactClips())
            {
                return;
            }

            int fbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int type = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);

            if (fbo == 0 || type != GL11.GL_TEXTURE)
            {
                return;
            }

            int tex = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
            int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            int prevUnit = GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE);

            GlStateManager._bindTexture(tex);

            int w = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
            int h = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);

            GlStateManager._bindTexture(prevTex);

            if (w <= 0 || h <= 0)
            {
                return;
            }

            int[] vp = new int[4];

            GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);

            if (pre && dissolveFilm)
            {
                /* the picture as it is before the actors are drawn: dissolved parts of a character show this */
                int readFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);

                colorPre = ensure(colorPre, w, h);
                com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, fbo);
                com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, colorPre.fbo);
                GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
                com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFbo);
                com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
                colorDone = true;
            }

            if (!pre && dissolveFilm && colorDone)
            {
                colorPost = ensure(colorPost, w, h);
                blitCurrent(colorPost, w, h);
                postColorDone = true;
            }

            boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
            int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
            boolean test = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
            boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
            boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);

            SimpleFramebuffer target;

            if (pre)
            {
                depthPre = ensure(depthPre, w, h);
                target = depthPre;
            }
            else
            {
                depthPost = ensure(depthPost, w, h);
                target = depthPost;
            }

            target.beginWrite(true);
            RenderSystem.colorMask(false, false, false, false);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(519);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            RenderSystem.setShader(() -> depthCopy);
            RenderSystem.setShaderTexture(0, tex);

            BufferBuilder buffer = Tessellator.getInstance().getBuffer();

            buffer.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION);
            buffer.vertex(-1F, -1F, 0F).next();
            buffer.vertex(1F, -1F, 0F).next();
            buffer.vertex(1F, 1F, 0F).next();
            buffer.vertex(-1F, 1F, 0F).next();
            BufferRenderer.drawWithGlobalProgram(buffer.end());

            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthFunc(depthFunc);
            RenderSystem.depthMask(depthMask);

            if (!test) RenderSystem.disableDepthTest();
            if (blend) RenderSystem.enableBlend();
            if (cull) RenderSystem.enableCull();

            com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
            GlStateManager._viewport(vp[0], vp[1], vp[2], vp[3]);
            GlStateManager._activeTexture(prevUnit);

            if (pre)
            {
                preDone = true;
                postDone = false;
            }
            else
            {
                postDone = true;
            }
        }
        catch (Throwable t)
        {
            preDone = false;
            postDone = false;
        }
    }

    /** Power FX "Body aura": remember where the actor is on screen; drawn later around its real silhouette */
    public static void addAura(Matrix4f view, float ox, float oy, float oz, float actorHeight, int core, int edge,
                               float gain, float time, float flame, float lightning, float glowWidth, float seed, float bodyW)
    {
        addAura(view, ox, oy, oz, actorHeight, core, edge, gain, time, flame, lightning, glowWidth, seed, bodyW, 0F);
    }

    /** fill = 1: instead of flames the actor's silhouette is filled with the edge colour (used by Matrix void) */
    public static void addAura(Matrix4f view, float ox, float oy, float oz, float actorHeight, int core, int edge,
                               float gain, float time, float flame, float lightning, float glowWidth, float seed, float bodyW, float fill)
    {
        Matrix4f proj = new Matrix4f(RenderSystem.getProjectionMatrix());

        /* where the actor is on screen and how big: from its centre only, so it also works when the feet or the
           head are outside the screen or even behind the camera (close camera, looking up / down) */
        org.joml.Vector4f vc = new org.joml.Vector4f(ox, oy + actorHeight * 0.5F, oz, 1F);

        view.transform(vc);

        float dist = Math.max(-vc.z, 0.3F);
        float ah = actorHeight * proj.m11() / (2F * dist);
        float cx = 0.5F;
        float cy = 0.5F;

        if (-vc.z > 0.3F)
        {
            org.joml.Vector4f cc = new org.joml.Vector4f(vc);

            proj.transform(cc);
            cx = cc.x / cc.w * 0.5F + 0.5F;
            cy = cc.y / cc.w * 0.5F + 0.5F;
        }

        org.joml.Vector4f foot = new org.joml.Vector4f(cx, cy - ah * 0.5F, 0F, 1F);
        org.joml.Vector4f head = new org.joml.Vector4f(cx, cy + ah * 0.5F, 0F, 1F);

        auraProj = proj;
        auraView = new Matrix4f(view);
        auraSeen = System.nanoTime();
        if (auraReq.size() > 16)
        {
            auraReq.clear();
        }

        auraReq.add(new float[] {
            foot.x, foot.y,
            head.x, head.y,
            ((core >> 16) & 255) / 255F, ((core >> 8) & 255) / 255F, (core & 255) / 255F,
            ((edge >> 16) & 255) / 255F, ((edge >> 8) & 255) / 255F, (edge & 255) / 255F,
            gain, time, flame, lightning, glowWidth, seed, bodyW, actorHeight, ox, oy, oz, fill
        });
    }

    /**
     * Power FX "Dissolve": the character shown dissolving (mode 0 top-down, 1 slices, 2 hologram); drawn after the world
     * on the character's real silhouette only.
     */
    public static void addDissolve(Matrix4f view, float ox, float oy, float oz, float actorHeight, int mode, float amount, float edgeWidth,
                                   float noiseScale, int core, int edge, float bright, float time, float count, float seed, float bodyW, float noiseStrength, float restore, float voidAmt)
    {
        if (Compat.iris())
        {
            /* shader packs: the character is cut while it is drawn (IrisCut), no screen pass */
            IrisCut.add(ox, oy, oz, actorHeight, mode, amount, core, edge, bright, edgeWidth, bodyW);

            return;
        }

        auraProj = new Matrix4f(RenderSystem.getProjectionMatrix());
        auraView = new Matrix4f(view);
        dissolveSeen = System.nanoTime();
        dissolveReq.add(new float[] {
            ox, oy, oz, actorHeight, mode, amount, edgeWidth, noiseScale,
            ((edge >> 16) & 255) / 255F, ((edge >> 8) & 255) / 255F, (edge & 255) / 255F, bright,
            ((core >> 16) & 255) / 255F, ((core >> 8) & 255) / 255F, (core & 255) / 255F, time,
            count, seed, bodyW, noiseStrength,
            voidAmt, restore, 0F, 0F
        });
    }

    private static void du4(String name, float a, float b, float c, float d)
    {
        GlUniform u = dissolveProg.getUniform(name);

        if (u != null)
        {
            u.set(a, b, c, d);
        }
    }


    /** true when the character dissolve runs through the render-time cut (shader pack) */
    public static boolean irisDissolve()
    {
        return Compat.iris();
    }

    private static SimpleFramebuffer sceneCopy;

    /** shader packs: dissolve on the finished image (body column of the scene depth, background taken from beside the body) */
    private static void runDissolveScene(Framebuffer target)
    {
        try
        {
            if (dissolveProg == null || dissolveReq.isEmpty())
            {
                return;
            }

            MinecraftClient mc = MinecraftClient.getInstance();
            int w = target.textureWidth;
            int h = target.textureHeight;

            if (sceneCopy == null)
            {
                sceneCopy = new SimpleFramebuffer(w, h, true, MinecraftClient.IS_SYSTEM_MAC);
            }
            else if (sceneCopy.textureWidth != w || sceneCopy.textureHeight != h)
            {
                sceneCopy.resize(w, h, MinecraftClient.IS_SYSTEM_MAC);
            }

            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.fbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, sceneCopy.fbo);
            GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
            target.beginWrite(false);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SrcFactor.ONE, GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShader(() -> dissolveProg);

            for (int i = 0; i < 7; i++)
            {
                RenderSystem.setShaderTexture(i, i == 0 || i == 1 ? sceneCopy.getDepthAttachment() : sceneCopy.getColorAttachment());
            }

            GlUniform g = dissolveProg.getUniform("InvProj");

            if (g != null)
            {
                g.set(new Matrix4f(auraProj).invert());
            }

            g = dissolveProg.getUniform("InvView");

            if (g != null)
            {
                g.set(new Matrix4f(auraView).invert());
            }

            for (float[] r : dissolveReq)
            {
                du4("DP0", r[0], r[1], r[2], r[3]);
                du4("DP1", r[4], r[5], r[6], r[7]);
                du4("DP2", r[8], r[9], r[10], r[11]);
                du4("DP3", r[12], r[13], r[14], r[15]);
                du4("DP4", r[16], r[17], r[18], r[19]);
                du4("DP5", 0F, 0F, 0F, 1F);

                BufferBuilder buffer = Tessellator.getInstance().getBuffer();

                buffer.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION);
                buffer.vertex(-1F, -1F, 0F).next();
                buffer.vertex(1F, -1F, 0F).next();
                buffer.vertex(1F, 1F, 0F).next();
                buffer.vertex(-1F, 1F, 0F).next();
                BufferRenderer.drawWithGlobalProgram(buffer.end());
            }
        }
        catch (Throwable t)
        {
            /* never break rendering because of the dissolve */
        }
        finally
        {
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            MinecraftClient.getInstance().getFramebuffer().beginWrite(true);
            dissolveReq.clear();
        }
    }

    private static void runDissolve(Framebuffer target)
    {
        try
        {
            /* needs the real silhouette and the picture from before the actors: not available with a shader pack */
            boolean ok = dissolveProg != null && !dissolveReq.isEmpty() && !Compat.iris() && preDone && postDone && colorDone && postColorDone && colorLast != null && colorNow != null && colorPost != null
                && depthPre != null && depthPost != null && colorPre != null
                && depthPre.textureWidth == depthPost.textureWidth && depthPre.textureHeight == depthPost.textureHeight
                && colorPre.textureWidth == depthPre.textureWidth && colorPre.textureHeight == depthPre.textureHeight;

            if (!ok)
            {
                return;
            }

            MinecraftClient mc = MinecraftClient.getInstance();

            target.beginWrite(false);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SrcFactor.ONE, com.mojang.blaze3d.platform.GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShader(() -> dissolveProg);
            RenderSystem.setShaderTexture(0, depthPre.getDepthAttachment());
            RenderSystem.setShaderTexture(1, depthPost.getDepthAttachment());
            RenderSystem.setShaderTexture(2, colorPre.getColorAttachment());
            RenderSystem.setShaderTexture(3, colorPost.getColorAttachment());
            RenderSystem.setShaderTexture(4, colorLast.getColorAttachment());
            RenderSystem.setShaderTexture(5, colorNow.getColorAttachment());
            RenderSystem.setShaderTexture(6, (colorActorsOk && colorActors != null ? colorActors : colorPost).getColorAttachment());

            GlUniform g = dissolveProg.getUniform("InvProj");

            if (g != null)
            {
                g.set(new Matrix4f(auraProj).invert());
            }

            g = dissolveProg.getUniform("InvView");

            if (g != null)
            {
                g.set(new Matrix4f(auraView).invert());
            }

            for (float[] r : dissolveReq)
            {
                du4("DP0", r[0], r[1], r[2], r[3]);
                du4("DP1", r[4], r[5], r[6], r[7]);
                du4("DP2", r[8], r[9], r[10], r[11]);
                du4("DP3", r[12], r[13], r[14], r[15]);
                du4("DP4", r[16], r[17], r[18], r[19]);
                du4("DP5", r[20], r[21], 0F, 0F);

                BufferBuilder buffer = Tessellator.getInstance().getBuffer();

                buffer.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION);
                buffer.vertex(-1F, -1F, 0F).next();
                buffer.vertex(1F, -1F, 0F).next();
                buffer.vertex(1F, 1F, 0F).next();
                buffer.vertex(-1F, 1F, 0F).next();
                BufferRenderer.drawWithGlobalProgram(buffer.end());
            }

            /* the vanished parts must not count as "character" for Impact FX (and the aura) either: depth before := depth after there */
            depthTmp = ensure(depthTmp, depthPre.textureWidth, depthPre.textureHeight);

            int readFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int drawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);

            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, depthPre.fbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, depthTmp.fbo);
            GL30.glBlitFramebuffer(0, 0, depthPre.textureWidth, depthPre.textureHeight, 0, 0, depthPre.textureWidth, depthPre.textureHeight, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFbo);

            depthPre.beginWrite(true);
            RenderSystem.colorMask(false, false, false, false);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(519);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.setShader(() -> dissolveProg);
            RenderSystem.setShaderTexture(0, depthTmp.getDepthAttachment());

            for (float[] r : dissolveReq)
            {
                du4("DP0", r[0], r[1], r[2], r[3]);
                du4("DP1", r[4], r[5], r[6], r[7]);
                du4("DP2", r[8], r[9], r[10], r[11]);
                du4("DP3", r[12], r[13], r[14], r[15]);
                du4("DP4", r[16], r[17], r[18], r[19]);
                du4("DP5", r[20], r[21], 1F, 0F);

                BufferBuilder buffer = Tessellator.getInstance().getBuffer();

                buffer.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION);
                buffer.vertex(-1F, -1F, 0F).next();
                buffer.vertex(1F, -1F, 0F).next();
                buffer.vertex(1F, 1F, 0F).next();
                buffer.vertex(-1F, 1F, 0F).next();
                BufferRenderer.drawWithGlobalProgram(buffer.end());
            }

            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthFunc(515);
            target.beginWrite(false);
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();

            if (target != mc.getFramebuffer())
            {
                mc.getFramebuffer().beginWrite(true);
            }
        }
        catch (Throwable t)
        {
            /* never break rendering because of the dissolve */
        }
        finally
        {
            dissolveReq.clear();
        }
    }

    private static void au4(String name, float a, float b, float c, float d)
    {
        GlUniform u = auraProg.getUniform(name);

        if (u != null)
        {
            u.set(a, b, c, d);
        }
    }

    private static void runAura(Framebuffer target)
    {
        try
        {
            if (auraProg == null || auraReq.isEmpty())
            {
                return;
            }

            boolean depthOk = preDone && postDone && depthPre != null && depthPost != null
                && depthPre.textureWidth == depthPost.textureWidth && depthPre.textureHeight == depthPost.textureHeight;
            /* shader packs: the depth silhouette is unreliable, use the body-shaped fallback */
            boolean analytic = !depthOk;

            MinecraftClient mc = MinecraftClient.getInstance();
            int w = target.textureWidth;
            int h = target.textureHeight;

            target.beginWrite(false);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(com.mojang.blaze3d.platform.GlStateManager.SrcFactor.ONE, com.mojang.blaze3d.platform.GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShader(() -> auraProg);
            RenderSystem.setShaderTexture(0, depthOk ? depthPre.getDepthAttachment() : mc.getFramebuffer().getDepthAttachment());
            RenderSystem.setShaderTexture(1, depthOk ? depthPost.getDepthAttachment() : mc.getFramebuffer().getDepthAttachment());

            GlUniform g = auraProg.getUniform("InvProj");

            if (g != null)
            {
                g.set(new Matrix4f(auraProj).invert());
            }

            g = auraProg.getUniform("InvView");

            if (g != null)
            {
                g.set(new Matrix4f(auraView).invert());
            }

            for (float[] r : auraReq)
            {
                au4("AP0", r[0], r[1], r[2], r[3]);
                au4("AP1", r[10], 1F, r[12], r[13]);
                au4("AP2", r[4], r[5], r[6], r[11]);
                au4("AP3", r[7], r[8], r[9], r[15]);
                au4("AP4", depthOk ? 1F / depthPre.textureWidth : 0F, depthOk ? 1F / depthPre.textureHeight : 0F, w / (float) h, r[14]);
                au4("AP5", r[16], r[17], r[21], 0F);
                au4("AP6", r[18], r[19], r[20], analytic ? 1F : 0F);

                BufferBuilder buffer = Tessellator.getInstance().getBuffer();

                buffer.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION);
                buffer.vertex(-1F, -1F, 0F).next();
                buffer.vertex(1F, -1F, 0F).next();
                buffer.vertex(1F, 1F, 0F).next();
                buffer.vertex(-1F, 1F, 0F).next();
                BufferRenderer.drawWithGlobalProgram(buffer.end());
            }

            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();

            if (target != mc.getFramebuffer())
            {
                mc.getFramebuffer().beginWrite(true);
            }
        }
        catch (Throwable t)
        {
            /* never break rendering because of the aura */
        }
        finally
        {
            /* whatever happened above, leave the GL state the way the rest of the frame expects it */
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            MinecraftClient.getInstance().getFramebuffer().beginWrite(true);
            auraReq.clear();
        }
    }

    /** called from the InGameHud mixin (before BBS cancels the HUD); only used with a shader pack */
    public static void renderHud()
    {
        if (Compat.iris())
        {
            Framebuffer target = hudTarget();

            DomainFx.flushIris(target);
            Gfx.flushLate(target);
            Gfx.drawNdc(target, IrisCut.edgeQuads(snapProj, snapRot, snapPos));
            runAura(target);
            run(true);
        }
    }

    /** the framebuffer the finished image is in: BBS's own one in the editor preview, the main one otherwise */
    private static Framebuffer hudTarget()
    {
        Framebuffer main = MinecraftClient.getInstance().getFramebuffer();

        try
        {
            Framebuffer fb = mchorse.bbs_mod.client.BBSRendering.getFramebuffer();

            if (fb != null && fb != main && mchorse.bbs_mod.client.BBSRendering.isCustomSize())
            {
                return fb;
            }
        }
        catch (Throwable ignored)
        {}

        return main;
    }

    private static void u4(String name, float a, float b, float c, float d)
    {
        GlUniform u = program.getUniform(name);

        if (u != null)
        {
            u.set(a, b, c, d);
        }
    }

    private static void color(String name, int rgb)
    {
        u4(name, ((rgb >> 16) & 255) / 255F, ((rgb >> 8) & 255) / 255F, (rgb & 255) / 255F, 1F);
    }

  private static void run(boolean hud)
{
    BaseFilmController controller = pending;

    pending = null;

        if (!enabled)
        {
            return;
        }

    if (controller == null || program == null || controller.film == null || controller.film.camera == null)
    {
        return;
    }

    MinecraftClient mc = MinecraftClient.getInstance();
    int tick = controller.getTick();
    float partial = mc.getTickDelta();

    /* find the strongest active impact clip */
    List<ImpactClip> clips = controller.film.camera.getClips(ImpactClip.class);

    ImpactClip best = null;
    float amount = 0F;
    float progress = 0F;
        float time = 0F;

        for (ImpactClip clip : clips)
        {
            if (!clip.enabled.get() || !clip.isInside(tick))
            {
                continue;
            }

            int duration = Math.max(1, clip.duration.get());
            float rel = (tick - clip.tick.get()) + partial;
            float factor = clip.envelope.factorEnabled(duration, rel);

            if (factor > amount)
            {
                amount = factor;
                best = clip;
                progress = Math.min(1F, Math.max(0F, rel / duration));
                time = rel;
            }
        }

        if (best == null || amount <= 0.001F)
        {
            return;
        }

        /* shader pack + BBS editor preview: the image the editor shows lives in BBS's own framebuffer */
        Framebuffer main = mc.getFramebuffer();
        boolean bbsFb = false;

        if (hud && Compat.iris())
        {
            try
            {
                Framebuffer fb = mchorse.bbs_mod.client.BBSRendering.getFramebuffer();

                if (fb != null && fb != main && mchorse.bbs_mod.client.BBSRendering.isCustomSize())
                {
                    main = fb;
                    bbsFb = true;
                }
            }
            catch (Throwable ignored)
            {}
        }
        int w = main.textureWidth;
        int h = main.textureHeight;

        if (copy == null)
        {
            copy = new SimpleFramebuffer(w, h, true, MinecraftClient.IS_SYSTEM_MAC);
        }
        else if (copy.textureWidth != w || copy.textureHeight != h)
        {
            copy.resize(w, h, MinecraftClient.IS_SYSTEM_MAC);
        }

        /* copy color + depth of the finished world */
        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.fbo);
        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copy.fbo);
        GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        main.beginWrite(false);

        /* matrices */
        Matrix4f invProj = new Matrix4f(snapProj).invert();
        Matrix4f camRot = new Matrix4f().rotation(snapRot);
        Vec3d cam = snapPos;

        GlUniform g = program.getUniform("InvProj");

        if (g != null)
        {
            g.set(invProj);
        }

        g = program.getUniform("CamRot");

        if (g != null)
        {
            g.set(camRot);
        }

        ImpactClip c = best;

        u4("P0", time, progress, amount, w / (float) h);
        u4("P1", c.mode.get() + (c.sceneHide.get() > 0.5F ? 10 : 0), c.threshold.get(), c.worldMix.get(), c.distort.get());
        u4("P2", c.actorRadius.get(), c.actorHeight.get(), c.aura.get(), c.auraWidth.get());
        u4("P3", c.starCount.get(), c.starSize.get(), c.starSeed.get(), c.starRate.get());
        u4("P4", c.speedLines.get(), c.shockwave.get(), c.inkBurst.get(), c.flash.get());
        u4("P5", c.centerX.get(), c.centerY.get(), c.grain.get(), c.posterize.get());
        u4("P6", c.shape.get(), c.shapeScale.get(), c.shapeSpeed.get(), c.shapeDensity.get());
        u4("P7", c.shapeGlow.get(), (float) Math.toRadians(c.shapeRot.get()), c.shapeFill.get(), Math.round(c.charMode.get()) + Math.min(1F, Math.max(0F, c.charShade.get())) * 0.99F);
        boolean useMask = !Compat.iris() && preDone && postDone && depthPre != null && depthPost != null
            && depthPre.textureWidth == depthPost.textureWidth && depthPre.textureHeight == depthPost.textureHeight;

        u4("P8", Compat.iris() ? 1F : 0F, useMask ? 1F : 0F, useMask ? 1F / depthPre.textureWidth : 0F, useMask ? 1F / depthPre.textureHeight : 0F);
        color("ColS1", c.shapeCol1.get());
        color("ColS2", c.shapeCol2.get());
        color("ColBg", c.bg.get());
        color("ColInk", c.ink.get());
        color("ColInk2", c.inkAlt.get());
        color("ColAccent", c.accent.get());
        color("ColStar", c.starColor.get());

        /* actors (up to 6), position relative to the camera, interpolated */
        int n = 0;

        for (IEntity entity : controller.getEntities().values())
        {
            if (n >= 6)
            {
                break;
            }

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

            u4("Actor" + n, (float) (x - cam.x), (float) (y - cam.y), (float) (z - cam.z), 1F);
            n++;
        }

        for (; n < 6; n++)
        {
            u4("Actor" + n, 0F, 0F, 0F, 0F);
        }

        /* draw */
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableBlend();
        RenderSystem.setShader(() -> program);
        RenderSystem.setShaderTexture(0, copy.getColorAttachment());
        RenderSystem.setShaderTexture(1, copy.getDepthAttachment());
        RenderSystem.setShaderTexture(2, useMask ? depthPre.getDepthAttachment() : copy.getDepthAttachment());
        RenderSystem.setShaderTexture(3, useMask ? depthPost.getDepthAttachment() : copy.getDepthAttachment());

        BufferBuilder buffer = Tessellator.getInstance().getBuffer();

        buffer.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION);

        buffer.vertex(-1F, -1F, 0F).next();
        buffer.vertex(1F, -1F, 0F).next();
        buffer.vertex(1F, 1F, 0F).next();
        buffer.vertex(-1F, 1F, 0F).next();
        BufferRenderer.drawWithGlobalProgram(buffer.end());

        RenderSystem.depthMask(true);

        if (bbsFb)
        {
            mc.getFramebuffer().beginWrite(true);
        }

        if (hud)
        {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
        }
        else
        {
            RenderSystem.enableDepthTest();
        }
    }
}
