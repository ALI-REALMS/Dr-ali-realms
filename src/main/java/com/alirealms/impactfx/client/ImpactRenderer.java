package com.alirealms.impactfx.client;

import com.alirealms.impactfx.ImpactClip;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexFormat;
import mchorse.bbs_mod.api.client.events.FilmEvents;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.forms.entities.IEntity;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.Camera;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.system.MemoryStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

/**
 * Full-screen post effect. The BBS film controller that rendered this frame is remembered in
 * FilmEvents.RENDER_AFTER; the effect itself is drawn at WorldRenderEvents.LAST so that the sky,
 * terrain, entities, particles and weather are already in the main framebuffer.
 */
public final class ImpactRenderer
{
    private static RenderPipeline pipeline;
    private static final Map<String, float[]> uniforms = new LinkedHashMap<>();
    private static SimpleFramebuffer copy;
    private static volatile BaseFilmController pending;
    private static Quaternionf snapRot = new Quaternionf();
    private static Vec3d snapPos = Vec3d.ZERO;
    private static Matrix4f snapProj = new Matrix4f();

    private static RenderPipeline auraPipeline;
    private static SimpleFramebuffer auraCopy;
    private static final List<float[]> auraReq = new ArrayList<>();
    private static Matrix4f auraProj = new Matrix4f();
    private static Matrix4f auraView = new Matrix4f();

    public static volatile boolean enabled = true;

    private ImpactRenderer() {}

    public static void init()
    {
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
        Camera camera = MinecraftClient.getInstance().gameRenderer.getCamera();

        snapRot = new Quaternionf(camera.getRotation());
        snapPos = camera.getCameraPos();
        snapProj = Gfx.projection();
    }
});

        WorldRenderEvents.END_MAIN.register((context) ->
        {
            /* with a shader pack the main target only holds the finished image after the pack's final pass,
               so the effect is drawn later, from the HUD callback */
            if (!Compat.iris())
            {
                runAura(MinecraftClient.getInstance().getFramebuffer());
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

    /** called from the InGameHud mixin (before BBS cancels the HUD); only used with a shader pack */
    public static void renderHud()
    {
        if (Compat.iris())
        {
            Gfx.flushLate(hudTarget());
            runAura(hudTarget());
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

    /**
     * Character dissolve (screen pass). Not available on the 1.21.11 render pipeline: it needs the depth and colour of the
     * scene captured before and after BBS draws the actors, which this branch does not capture. The clips and fields are
     * kept so saved films load; the call is a safe no-op (the character is simply not dissolved).
     */
    public static void addDissolve(Matrix4f view, float ox, float oy, float oz, float actorHeight, int mode, float amount, float edgeWidth,
                                   float noise, int core, int edge, float brightness, float time, float count, float seed, float bodyW, float noiseStrength,
                                   float voidMode, float voidAmount)
    {
    }

    /** Power FX "Body aura": remember where the actor is on screen; drawn later around its silhouette */
    public static void addAura(Matrix4f view, float ox, float oy, float oz, float actorHeight, int core, int edge,
                               float gain, float time, float flame, float lightning, float glowWidth, float seed, float bodyW)
    {
        addAura(view, ox, oy, oz, actorHeight, core, edge, gain, time, flame, lightning, glowWidth, seed, bodyW, 0F);
    }

    /** fill = 1: instead of flames the actor's silhouette is filled with the edge colour (used by Matrix void) */
    public static void addAura(Matrix4f view, float ox, float oy, float oz, float actorHeight, int core, int edge,
                               float gain, float time, float flame, float lightning, float glowWidth, float seed, float bodyW, float fill)
    {
        Matrix4f proj = new Matrix4f(Gfx.projection());

        /* where the actor is on screen and how big: from its centre only, so it also works when the feet or the
           head are outside the screen or even behind the camera */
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

        if (auraReq.size() > 16)
        {
            auraReq.clear();
        }

        auraProj = proj;
        auraView = new Matrix4f(view);
        auraReq.add(new float[] {
            cx, cy - ah * 0.5F,
            cx, cy + ah * 0.5F,
            ((core >> 16) & 255) / 255F, ((core >> 8) & 255) / 255F, (core & 255) / 255F,
            ((edge >> 16) & 255) / 255F, ((edge >> 8) & 255) / 255F, (edge & 255) / 255F,
            gain, time, flame, lightning, glowWidth, seed, bodyW, actorHeight, ox, oy, oz, fill
        });
    }

    private static void runAura(Framebuffer target)
    {
        try
        {
            if (auraReq.isEmpty() || !enabled)
            {
                return;
            }

            MinecraftClient mc = MinecraftClient.getInstance();
            Framebuffer main = mc.getFramebuffer();
            int w = main.textureWidth;
            int h = main.textureHeight;

            if (auraCopy == null)
            {
                auraCopy = new SimpleFramebuffer("impactfx aura depth", w, h, true);
            }
            else if (auraCopy.textureWidth != w || auraCopy.textureHeight != h)
            {
                auraCopy.resize(w, h);
            }

            auraCopy.copyDepthFrom(main);

            if (auraPipeline == null)
            {
                auraPipeline = net.minecraft.client.gl.RenderPipelines.register(RenderPipeline.builder()
                    .withLocation(Identifier.of("impactfx", "pipeline/aura"))
                    .withVertexShader(Identifier.of("impactfx", "core/impact"))
                    .withFragmentShader(Identifier.of("impactfx", "core/aura"))
                    .withSampler("Sampler0")
                    .withSampler("Sampler1")
                    .withUniform("AuraData", UniformType.UNIFORM_BUFFER)
                    .withVertexFormat(net.minecraft.client.render.VertexFormats.EMPTY, VertexFormat.DrawMode.TRIANGLES)
                    .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                    .withDepthWrite(false)
                    .withCull(false)
                    .withBlend(com.mojang.blaze3d.pipeline.BlendFunction.LIGHTNING)
                    .build());
            }

            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            Matrix4f invProj = new Matrix4f(auraProj).invert();
            Matrix4f invView = new Matrix4f(auraView).invert();
            float aspect = target.textureWidth / (float) target.textureHeight;

            for (float[] r : auraReq)
            {
                GpuBuffer ubo;

                try (MemoryStack stack = MemoryStack.stackPush())
                {
                    Std140Builder b = Std140Builder.onStack(stack, 128 + 7 * 16);

                    b.putMat4f(invProj);
                    b.putMat4f(invView);
                    b.putVec4(r[0], r[1], r[2], r[3]);
                    b.putVec4(r[10], 1F, r[12], r[13]);
                    b.putVec4(r[4], r[5], r[6], r[11]);
                    b.putVec4(r[7], r[8], r[9], r[15]);
                    b.putVec4(0F, 0F, aspect, r[14]);
                    b.putVec4(r[16], r[17], r[21], 0F);
                    b.putVec4(r[18], r[19], r[20], 0F);

                    ubo = RenderSystem.getDevice().createBuffer(() -> "impactfx aura", GpuBuffer.USAGE_UNIFORM, b.get());
                }

                try (RenderPass pass = encoder.createRenderPass(() -> "impactfx aura", target.getColorAttachmentView(), OptionalInt.empty()))
                {
                    pass.setPipeline(auraPipeline);
                    pass.setUniform("AuraData", ubo);
                    pass.bindTexture("Sampler0", auraCopy.getDepthAttachmentView(), RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
                    pass.bindTexture("Sampler1", auraCopy.getDepthAttachmentView(), RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
                    pass.draw(0, 3);
                }

                ubo.close();
            }
        }
        catch (Throwable ignored)
        {
            /* never break rendering because of the aura */
        }
        finally
        {
            auraReq.clear();
        }
    }

    private static void u4(String name, float a, float b, float c, float d)
    {
        uniforms.put(name, new float[] {a, b, c, d});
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

    if (controller == null || false || controller.film == null || controller.film.camera == null)
    {
        return;
    }

    MinecraftClient mc = MinecraftClient.getInstance();
    int tick = controller.getTick();
    float partial = Gfx.partial(null);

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

        if (hud && Compat.iris())
        {
            try
            {
                Framebuffer fb = mchorse.bbs_mod.client.BBSRendering.getFramebuffer();

                if (fb != null && fb != main && mchorse.bbs_mod.client.BBSRendering.isCustomSize())
                {
                    main = fb;
                }
            }
            catch (Throwable ignored)
            {}
        }
        int w = main.textureWidth;
        int h = main.textureHeight;

        if (copy == null)
        {
            copy = new SimpleFramebuffer("impactfx copy", w, h, true);
        }
        else if (copy.textureWidth != w || copy.textureHeight != h)
        {
            copy.resize(w, h);
        }

        /* copy color + depth of the finished world */
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();

        encoder.copyTextureToTexture(main.getColorAttachment(), copy.getColorAttachment(), 0, 0, 0, 0, 0, w, h);
        copy.copyDepthFrom(main);

        /* matrices */
        Matrix4f invProj = new Matrix4f(snapProj).invert();
        Matrix4f camRot = new Matrix4f().rotation(snapRot);
        Vec3d cam = snapPos;

        ImpactClip c = best;

        u4("P0", time, progress, amount, w / (float) h);
        u4("P1", c.mode.get() + (c.sceneHide.get() > 0.5F ? 10 : 0), c.threshold.get(), c.worldMix.get(), c.distort.get());
        u4("P2", c.actorRadius.get(), c.actorHeight.get(), c.aura.get(), c.auraWidth.get());
        u4("P3", c.starCount.get(), c.starSize.get(), c.starSeed.get(), c.starRate.get());
        u4("P4", c.speedLines.get(), c.shockwave.get(), c.inkBurst.get(), c.flash.get());
        u4("P5", c.centerX.get(), c.centerY.get(), c.grain.get(), c.posterize.get());
        u4("P6", c.shape.get(), c.shapeScale.get(), c.shapeSpeed.get(), c.shapeDensity.get());
        u4("P7", c.shapeGlow.get(), (float) Math.toRadians(c.shapeRot.get()), c.shapeFill.get(), Math.round(c.charMode.get()) + Math.min(1F, Math.max(0F, c.charShade.get())) * 0.99F);
        u4("P8", Compat.iris() ? 1F : 0F, 0F, 0F, 0F);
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

        /* uniform block, in std140 order */
        String[] order = {"P0", "P1", "P2", "P3", "P4", "P5", "P6", "P7", "P8", "ColS1", "ColS2", "ColBg", "ColInk", "ColInk2",
            "ColAccent", "ColStar", "Actor0", "Actor1", "Actor2", "Actor3", "Actor4", "Actor5"};
        GpuBuffer ubo;

        try (MemoryStack stack = MemoryStack.stackPush())
        {
            Std140Builder b = Std140Builder.onStack(stack, 128 + order.length * 16);

            b.putMat4f(invProj);
            b.putMat4f(camRot);

            for (String key : order)
            {
                float[] v = uniforms.getOrDefault(key, new float[4]);

                b.putVec4(v[0], v[1], v[2], v[3]);
            }

            ubo = RenderSystem.getDevice().createBuffer(() -> "impactfx data", GpuBuffer.USAGE_UNIFORM, b.get());
        }

        if (pipeline == null)
        {
            pipeline = net.minecraft.client.gl.RenderPipelines.register(RenderPipeline.builder()
                .withLocation(Identifier.of("impactfx", "pipeline/impact"))
                .withVertexShader(Identifier.of("impactfx", "core/impact"))
                .withFragmentShader(Identifier.of("impactfx", "core/impact"))
                .withSampler("Sampler0")
                .withSampler("Sampler1")
                .withUniform("ImpactData", UniformType.UNIFORM_BUFFER)
                .withVertexFormat(net.minecraft.client.render.VertexFormats.EMPTY, VertexFormat.DrawMode.TRIANGLES)
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withDepthWrite(false)
                .withCull(false)
                .withoutBlend()
                .build());
        }

        try (RenderPass pass = encoder.createRenderPass(() -> "impactfx", main.getColorAttachmentView(), OptionalInt.empty()))
        {
            pass.setPipeline(pipeline);
            pass.setUniform("ImpactData", ubo);
            pass.bindTexture("Sampler0", copy.getColorAttachmentView(), RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
            pass.bindTexture("Sampler1", copy.getDepthAttachmentView(), RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
            pass.draw(0, 3);
        }

        ubo.close();
    }
}
