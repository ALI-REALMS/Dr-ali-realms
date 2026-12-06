package com.alirealms.impactfx.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * Tiny drawing layer for Minecraft 1.21.11 (new RenderPipeline / RenderPass API).
 * Vertices are transformed to view space on the CPU, then projected by our own shader.
 */
final class Gfx
{
    /** pipelines by key: bit 0 = depth test, bit 1 = additive, bit 2 = textured */
    private static final RenderPipeline[] pipes = new RenderPipeline[8];
    private static boolean depthOn;
    private static boolean texMode;
    private static boolean texAdd;
    private static boolean tri;
    private static int triCount;
    private static net.minecraft.util.Identifier texId;
    private static final float[] lastV = new float[9];

    private static BufferAllocator allocator;
    private static BufferBuilder buffer;
    private static boolean additive = true;
    private static Matrix4f proj = new Matrix4f();
    private static int count;

    private Gfx() {}

    /** premultiplied additive: bright colours add light as before, dark colours darken what is behind (black stays black) */
    private static float[] mix = new float[4];

    private static void shade(float r, float g, float b, float a)
    {
        r = Math.max(0F, Math.min(1F, r));
        g = Math.max(0F, Math.min(1F, g));
        b = Math.max(0F, Math.min(1F, b));
        a = Math.max(0F, Math.min(1F, a));

        float dk = 1F - Math.min(1F, Math.max(r, Math.max(g, b)) * 1.6F);

        mix[0] = r * a;
        mix[1] = g * a;
        mix[2] = b * a;
        mix[3] = a > 0F ? Math.max(a * dk, 0.008F) : 0F;
    }

    private static boolean modeAdd = true;

    private static RenderPipeline pipeline(int key)
    {
        RenderPipeline p = pipes[key];

        if (p != null)
        {
            return p;
        }

        boolean depth = (key & 1) != 0, addBlend = (key & 2) != 0, textured = (key & 4) != 0;
        BlendFunction blend;

        if (textured)
        {
            /* straight alpha: additive = src * alpha + dst, normal = the usual translucent blend */
            blend = addBlend ? new BlendFunction(com.mojang.blaze3d.platform.SourceFactor.SRC_ALPHA, com.mojang.blaze3d.platform.DestFactor.ONE) : BlendFunction.TRANSLUCENT;
        }
        else
        {
            blend = addBlend ? new BlendFunction(com.mojang.blaze3d.platform.SourceFactor.ONE, com.mojang.blaze3d.platform.DestFactor.ONE_MINUS_SRC_ALPHA) : BlendFunction.TRANSLUCENT;
        }

        RenderPipeline.Builder b = RenderPipeline.builder()
            .withLocation(Identifier.of("impactfx", "pipeline/glow_" + key))
            .withVertexShader(Identifier.of("impactfx", textured ? "core/glowtex" : "core/glow"))
            .withFragmentShader(Identifier.of("impactfx", textured ? "core/glowtex" : "core/glow"))
            .withUniform("GlowData", UniformType.UNIFORM_BUFFER)
            .withVertexFormat(textured ? VertexFormats.POSITION_TEXTURE_COLOR : VertexFormats.POSITION_COLOR, VertexFormat.DrawMode.QUADS)
            .withBlend(blend)
            .withDepthTestFunction(depth ? DepthTestFunction.LEQUAL_DEPTH_TEST : DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false);

        if (textured)
        {
            b.withSampler("Sampler0");
        }

        p = net.minecraft.client.gl.RenderPipelines.register(b.build());
        pipes[key] = p;

        return p;
    }

    static void initLate()
    {
        net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents.START_MAIN.register((context) -> clearLate());
    }

    static float partial(WorldRenderContext context)
    {
        return MinecraftClient.getInstance().getRenderTickCounter().getTickProgress(false);
    }

    /** the projection matrix of the world camera */
    static Matrix4f projection()
    {
        Matrix4f p = mchorse.bbs_mod.client.BBSRendering.getWorldProjection();

        if (p == null || p.m00() == 0F || Float.isNaN(p.m00()))
        {
            MinecraftClient mc = MinecraftClient.getInstance();
            float fov = (float) Math.toRadians(mc.options.getFov().getValue());
            float aspect = mc.getWindow().getFramebufferWidth() / (float) Math.max(1, mc.getWindow().getFramebufferHeight());

            return new Matrix4f().perspective(fov, aspect, 0.05F, 1024F);
        }

        return new Matrix4f(p);
    }

    /** additive glow state */
    static void setup()
    {
        proj = projection();
        additive = true;
        depthOn = false;
    }

    /** depth test on/off for the geometry drawn next (read against the main depth buffer; never with a shader pack) */
    static void depth(boolean on)
    {
        depthOn = on;
    }

    /** normal alpha blending (for dark voids) */
    static void blendNormal()
    {
        additive = false;
    }

    /** additive glow blending */
    static void blendAdd()
    {
        additive = true;
    }

    static void cleanup()
    {
        depthOn = false;
    }

    private static boolean pipe;

    static void begin()
    {
        count = 0;
        pipe = additive;
        texMode = false;
        tri = false;

        if (allocator == null)
        {
            allocator = new BufferAllocator(1 << 16);
        }

        buffer = new BufferBuilder(allocator, VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
    }

    static void v(Matrix4f m, float x, float y, float z, float r, float g, float b, float a)
    {
        count++;

        if (pipe)
        {
            shade(r, g, b, a);
            r = mix[0]; g = mix[1]; b = mix[2]; a = mix[3];
        }

        buffer.vertex(m, x, y, z).color(clamp(r), clamp(g), clamp(b), clamp(a));
    }

    /**
     * Starts a textured batch (texture from the mod's assets, straight alpha colour, additive or alpha blending).
     * triangles: vertices come in threes (a mesh); they are turned into degenerate quads.
     */
    static void beginTex(net.minecraft.util.Identifier texture, boolean addBlend, boolean triangles)
    {
        count = 0;
        texMode = true;
        texId = texture;
        texAdd = addBlend;
        tri = triangles;
        triCount = 0;

        if (allocator == null)
        {
            allocator = new BufferAllocator(1 << 16);
        }

        buffer = new BufferBuilder(allocator, VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
    }

    static void vt(Matrix4f m, float x, float y, float z, float u, float v, float r, float g, float b, float a)
    {
        count++;
        buffer.vertex(m, x, y, z).texture(u, v).color(clamp(r), clamp(g), clamp(b), clamp(a));

        if (tri)
        {
            lastV[0] = x; lastV[1] = y; lastV[2] = z; lastV[3] = u; lastV[4] = v; lastV[5] = r; lastV[6] = g; lastV[7] = b; lastV[8] = a;
            triCount++;

            if (triCount == 3)
            {
                triCount = 0;
                count++;
                buffer.vertex(m, x, y, z).texture(u, v).color(clamp(r), clamp(g), clamp(b), clamp(a));
            }
        }
    }

    static void end()
    {
        BuiltBuffer built = buffer == null ? null : buffer.endNullable();

        buffer = null;

        if (built == null)
        {
            return;
        }

        if (Compat.iris())
        {
            /* shader pack: keep the geometry and draw it from the InGameHud mixin, after the pack's final pass */
            try (built)
            {
                java.nio.ByteBuffer src = built.getBuffer();
                java.nio.ByteBuffer copy = java.nio.ByteBuffer.allocateDirect(src.remaining()).order(src.order());

                copy.put(src.duplicate());
                copy.flip();

                if (queued.size() > 4000)
                {
                    queued.clear();
                }

                queued.add(new Queued(copy, built.getDrawParameters().mode(), built.getDrawParameters().indexCount(), key(false), texMode ? texId : null, new Matrix4f(proj)));
            }

            return;
        }

        try (built)
        {
            Framebuffer fb = MinecraftClient.getInstance().getFramebuffer();

            draw(built.getBuffer(), built.getDrawParameters().mode(), built.getDrawParameters().indexCount(), key(depthOn && fb.getDepthAttachmentView() != null),
                texMode ? texId : null, proj, fb);
        }
    }

    private static int key(boolean depth)
    {
        return (depth ? 1 : 0) | ((texMode ? texAdd : pipe) ? 2 : 0) | (texMode ? 4 : 0);
    }

    private static final class Queued
    {
        final java.nio.ByteBuffer data;
        final VertexFormat.DrawMode mode;
        final int indexCount;
        final int key;
        final net.minecraft.util.Identifier tex;
        final Matrix4f proj;

        Queued(java.nio.ByteBuffer data, VertexFormat.DrawMode mode, int indexCount, int key, net.minecraft.util.Identifier tex, Matrix4f proj)
        {
            this.data = data;
            this.mode = mode;
            this.indexCount = indexCount;
            this.key = key;
            this.tex = tex;
            this.proj = proj;
        }
    }

    private static final java.util.List<Queued> queued = new java.util.ArrayList<>();

    /** draws what was recorded while a shader pack was active; target = framebuffer holding the finished image */
    static void flushLate(Framebuffer target)
    {
        if (queued.isEmpty())
        {
            return;
        }

        for (Queued q : queued)
        {
            draw(q.data.duplicate().order(q.data.order()), q.mode, q.indexCount, q.key, q.tex, q.proj, target);
        }

        queued.clear();
    }

    static void clearLate()
    {
        queued.clear();
    }

    private static void draw(java.nio.ByteBuffer data, VertexFormat.DrawMode mode, int indexCount, int key, net.minecraft.util.Identifier texture, Matrix4f projection, Framebuffer fb)
    {
        RenderPipeline p = pipeline(key);
        boolean depth = (key & 1) != 0;
        GpuTextureView texView = null;

        if ((key & 4) != 0)
        {
            try
            {
                texView = MinecraftClient.getInstance().getTextureManager().getTexture(texture).getGlTextureView();
            }
            catch (Throwable t)
            {
                texView = null;
            }

            if (texView == null)
            {
                return;
            }
        }

        GpuBuffer vb = p.getVertexFormat().uploadImmediateVertexBuffer(data);
        RenderSystem.ShapeIndexBuffer shape = RenderSystem.getSequentialBuffer(mode);
        GpuBuffer ib = shape.getIndexBuffer(indexCount);
        GpuBuffer ubo;

        try (MemoryStack stack = MemoryStack.stackPush())
        {
            Std140Builder b = Std140Builder.onStack(stack, 64);

            b.putMat4f(projection);
            ubo = RenderSystem.getDevice().createBuffer(() -> "impactfx glow", GpuBuffer.USAGE_UNIFORM, b.get());
        }

        try (RenderPass pass = depth
            ? RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "impactfx glow", fb.getColorAttachmentView(), OptionalInt.empty(), fb.getDepthAttachmentView(), OptionalDouble.empty())
            : RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "impactfx glow", fb.getColorAttachmentView(), OptionalInt.empty()))
        {
            pass.setPipeline(p);
            pass.setUniform("GlowData", ubo);

            if (texView != null)
            {
                pass.bindTexture("Sampler0", texView, RenderSystem.getSamplerCache().get(AddressMode.REPEAT, AddressMode.REPEAT, FilterMode.LINEAR, FilterMode.LINEAR, false));
            }

            pass.setVertexBuffer(0, vb);
            pass.setIndexBuffer(ib, shape.getIndexType());
            pass.drawIndexed(0, 0, indexCount, 1);
        }

        ubo.close();
    }

    private static int clamp(float v)
    {
        return Math.max(0, Math.min(255, (int) (v * 255F)));
    }
}
