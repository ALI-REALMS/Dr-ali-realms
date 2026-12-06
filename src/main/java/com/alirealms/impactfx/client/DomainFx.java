package com.alirealms.impactfx.client;

import com.alirealms.impactfx.DomainClip;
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
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gl.UniformType;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import java.util.List;
import java.util.OptionalInt;

/**
 * Domain FX (1.21.11): a full screen pass that replaces the sky (no sun / clouds), turns the ground into a reflective moving sea
 * (sea domain) or draws the energy star with eyes on a black void (eye domain). Runs right after BBS drew the actors, before the other
 * film effects. Not used with a shader pack.
 */
public final class DomainFx
{
    private static RenderPipeline pipeline;
    private static SimpleFramebuffer snap;

    /** true while a Domain FX clip is playing: the real clouds are not drawn */
    public static volatile boolean hideClouds;

    private DomainFx() {}

    public static void init()
    {
        WorldRenderEvents.START_MAIN.register((context) -> hideClouds = false);

        FilmEvents.RENDER_AFTER.register((controller, context) ->
        {
            if (Compat.shadow() || Compat.iris())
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
        if (controller == null || controller.film == null || controller.film.camera == null)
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
        net.minecraft.client.render.Camera camera = MinecraftClient.getInstance().gameRenderer.getCamera();
        Vec3d cam = camera.getCameraPos();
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

        MinecraftClient mc = MinecraftClient.getInstance();
        Framebuffer main = mc.getFramebuffer();
        int w = main.textureWidth, h = main.textureHeight;

        if (w <= 0 || h <= 0 || main.getDepthAttachmentView() == null)
        {
            return;
        }

        if (snap == null)
        {
            snap = new SimpleFramebuffer("impactfx domain", w, h, true);
        }
        else if (snap.textureWidth != w || snap.textureHeight != h)
        {
            snap.resize(w, h);
        }

        /* the finished picture and its depth */
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();

        encoder.copyTextureToTexture(main.getColorAttachment(), snap.getColorAttachment(), 0, 0, 0, 0, 0, w, h);
        snap.copyDepthFrom(main);

        if (pipeline == null)
        {
            pipeline = net.minecraft.client.gl.RenderPipelines.register(RenderPipeline.builder()
                .withLocation(Identifier.of("impactfx", "pipeline/domain"))
                .withVertexShader(Identifier.of("impactfx", "core/impact"))
                .withFragmentShader(Identifier.of("impactfx", "core/domain"))
                .withSampler("Sampler0")
                .withSampler("Sampler1")
                .withUniform("DomainData", UniformType.UNIFORM_BUFFER)
                .withVertexFormat(net.minecraft.client.render.VertexFormats.EMPTY, VertexFormat.DrawMode.TRIANGLES)
                .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
                .withDepthWrite(false)
                .withCull(false)
                .build());
        }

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

            camera.getRotation().transform(f);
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

        Matrix4f view = new Matrix4f().rotation(new org.joml.Quaternionf(camera.getRotation()).conjugate());
        Matrix4f proj = new Matrix4f(Gfx.projection());

        GpuBuffer ubo;

        try (MemoryStack stack = MemoryStack.stackPush())
        {
            Std140Builder b = Std140Builder.onStack(stack, 4 * 64 + 10 * 16);

            b.putMat4f(new Matrix4f(proj).invert());
            b.putMat4f(new Matrix4f(view).invert());
            b.putMat4f(proj);
            b.putMat4f(view);
            b.putVec4(gy, Math.max(0F, Math.min(1F, c.mix.get() * amount)), Math.max(open, 0.0001F), time);
            b.putVec4(col[0], col[1], col[2], c.cloud.get());
            b.putVec4(dk[0], dk[1], dk[2], c.wave.get());
            b.putVec4(dx * dirH, dirY, dz * dirH, (float) Math.toRadians(c.domeSize.get()) * open);
            b.putVec4(c.ringSize.get(), c.glow.get() * Math.min(1F, open * 2F), c.reflection.get(), c.cloudCeil.get());
            b.putVec4(ax, az, c.ripples.get(), c.waveSpeed.get());
            b.putVec4(c.ringBright.get(), c.skyBright.get(), c.domeDark.get(), c.fog.get());
            b.putVec4(c.type.get(), c.size.get(), c.height.get(), c.side.get());
            b.putVec4(c.depth.get(), c.jagged.get(), c.keep.get(), c.bright.get());
            b.putVec4(ay, reveal, 0F, 0F);

            ubo = RenderSystem.getDevice().createBuffer(() -> "impactfx domain", GpuBuffer.USAGE_UNIFORM, b.get());
        }

        try (RenderPass pass = encoder.createRenderPass(() -> "impactfx domain", main.getColorAttachmentView(), OptionalInt.empty()))
        {
            pass.setPipeline(pipeline);
            pass.setUniform("DomainData", ubo);
            pass.bindTexture("Sampler0", snap.getColorAttachmentView(), RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
            pass.bindTexture("Sampler1", snap.getDepthAttachmentView(), RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
            pass.draw(0, 3);
        }

        ubo.close();
    }
}
