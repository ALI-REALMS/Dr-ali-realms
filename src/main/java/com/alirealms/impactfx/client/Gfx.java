package com.alirealms.impactfx.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.gl.GlUniform;
import net.minecraft.client.gl.ShaderProgram;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Tiny drawing layer. This is the ONLY file that differs between Minecraft versions
 * (1.20.1 here, 1.21.1 on the other branch).
 */
final class Gfx
{
    private static BufferBuilder buffer;

    /* shader-pack (Iris) mode: geometry is recorded and drawn later with our own shader */
    static ShaderProgram glow;
    static ShaderProgram glowLate;
    static ShaderProgram glowTexLate;
    private static final List<TexBatch> texQueue = new ArrayList<>();
    private static int texQueued;

    /** textured geometry recorded for the shader-pack path (view space, drawn after the pack's final pass) */
    static final class TexBatch
    {
        final net.minecraft.util.Identifier tex;
        final boolean add, tris;
        boolean dep = true;
        float[] d = new float[9 * 64];
        int n;

        TexBatch(net.minecraft.util.Identifier tex, boolean add, boolean tris)
        {
            this.tex = tex;
            this.add = add;
            this.tris = tris;
        }

        void put(Matrix4f m, float x, float y, float z, float u, float v, float r, float g, float b, float a)
        {
            if (n * 9 + 9 > d.length)
            {
                d = java.util.Arrays.copyOf(d, d.length * 2);
            }

            m.transform(x, y, z, 1F, tmp);

            int i = n * 9;

            d[i] = tmp.x; d[i + 1] = tmp.y; d[i + 2] = tmp.z; d[i + 3] = u; d[i + 4] = v;
            d[i + 5] = r; d[i + 6] = g; d[i + 7] = b; d[i + 8] = a;
            n++;
        }
    }

    /** true while the effects are being recorded for the shader-pack path */
    static boolean isLate()
    {
        return late && glowTexLate != null;
    }

    static TexBatch beginTex(net.minecraft.util.Identifier tex, boolean add, boolean tris)
    {
        TexBatch t = new TexBatch(tex, add, tris);

        t.dep = depthOn;

        return t;
    }

    static void endTex(TexBatch b)
    {
        if (b != null && b.n > 0 && texQueued < 600000)
        {
            texQueued += b.n;
            texQueue.add(b);
        }
    }
    private static boolean late;
    private static boolean additive = true;
    /** depth test requested for the geometry recorded next (shader-pack path: done against the finished picture's depth) */
    private static boolean depthOn = true;
    private static net.minecraft.client.gl.SimpleFramebuffer depthCopy;
    private static Matrix4f proj = new Matrix4f();
    private static final Vector4f tmp = new Vector4f();
    private static final List<Batch> queue = new ArrayList<>();
    private static Batch cur;
    private static int queued;

    private static final class Batch
    {
        final boolean add;
        boolean dep = true;
        float[] d = new float[7 * 64];
        int n;

        Batch(boolean add)
        {
            this.add = add;
        }

        void put(float x, float y, float z, float r, float g, float b, float a)
        {
            if (n * 7 + 7 > d.length)
            {
                d = java.util.Arrays.copyOf(d, d.length * 2);
            }

            int i = n * 7;

            d[i] = x; d[i + 1] = y; d[i + 2] = z; d[i + 3] = r; d[i + 4] = g; d[i + 5] = b; d[i + 6] = a;
            n++;
        }
    }


    static void initLate()
    {
        /* shader pack: queued geometry is drawn from the InGameHud mixin (see ImpactRenderer.renderHud), after the
           pack's final pass; drop whatever is left over from a frame that never reached it */
        net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.START.register((context) ->
        {
            queue.clear();
            queued = 0;
            texQueue.clear();
            texQueued = 0;
        });
        net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.LAST.register((context) ->
        {
            if (!Compat.iris())
            {
                flushLate(null);
            }
        });
    }

    static void flushLate(net.minecraft.client.gl.Framebuffer target)
    {
        if (queue.isEmpty() && texQueue.isEmpty())
        {
            return;
        }

        copyDepth(target);
        flushTexLate(target);

        if (queue.isEmpty())
        {
            return;
        }

        ShaderProgram p = glowLate;

        if (p != null)
        {
            if (target != null)
            {
                target.beginWrite(false);
            }

            RenderSystem.setShader(() -> p);

            GlUniform u = p.getUniform("Proj");

            if (u != null)
            {
                u.set(proj);
            }

            RenderSystem.enableBlend();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            RenderSystem.disableDepthTest();

            for (Batch b : queue)
            {
                RenderSystem.blendFunc(b.add ? 1 : 770, 771);
                depthUniform(p, b.dep);

                BufferBuilder bb = Tessellator.getInstance().getBuffer();

                bb.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

                for (int i = 0; i < b.n; i++)
                {
                    int k = i * 7;

                    bb.vertex(b.d[k], b.d[k + 1], b.d[k + 2]).color(b.d[k + 3], b.d[k + 4], b.d[k + 5], b.d[k + 6]).next();
                }

                BufferRenderer.drawWithGlobalProgram(bb.end());
            }

            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(true);

            if (target != null)
            {
                MinecraftClient.getInstance().getFramebuffer().beginWrite(true);
            }
        }

        queue.clear();
        queued = 0;
    }

    /** screen-space (NDC) additive quads, drawn over the finished picture (x, y, z, r, g, b, a per vertex) */
    static void drawNdc(net.minecraft.client.gl.Framebuffer target, float[] d)
    {
        ShaderProgram p = glowLate;

        if (p == null || d == null || d.length < 28)
        {
            return;
        }

        if (target != null)
        {
            target.beginWrite(false);
        }

        RenderSystem.setShader(() -> p);

        GlUniform u = p.getUniform("Proj");

        if (u != null)
        {
            u.set(new Matrix4f());
        }

        depthUniform(p, false);
        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.blendFunc(1, 771);

        BufferBuilder bb = Tessellator.getInstance().getBuffer();

        bb.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

        for (int i = 0; i + 6 < d.length; i += 7)
        {
            bb.vertex(d[i], d[i + 1], d[i + 2]).color(d[i + 3], d[i + 4], d[i + 5], d[i + 6]).next();
        }

        BufferRenderer.drawWithGlobalProgram(bb.end());
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);

        if (target != null)
        {
            MinecraftClient.getInstance().getFramebuffer().beginWrite(true);
        }
    }

    /** the depth of the finished picture, so the effects can still be hidden by the player and the world */
    private static void copyDepth(net.minecraft.client.gl.Framebuffer target)
    {
        try
        {
            if (target == null)
            {
                return;
            }

            int w = target.textureWidth, h = target.textureHeight;

            if (depthCopy == null)
            {
                depthCopy = new net.minecraft.client.gl.SimpleFramebuffer(w, h, true, MinecraftClient.IS_SYSTEM_MAC);
            }
            else if (depthCopy.textureWidth != w || depthCopy.textureHeight != h)
            {
                depthCopy.resize(w, h, MinecraftClient.IS_SYSTEM_MAC);
            }

            com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, target.fbo);
            com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, depthCopy.fbo);
            org.lwjgl.opengl.GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, org.lwjgl.opengl.GL11.GL_NEAREST);
            target.beginWrite(false);
        }
        catch (Throwable t)
        {
            depthCopy = null;
        }
    }

    private static void depthUniform(ShaderProgram p, boolean on)
    {
        GlUniform u = p.getUniform("DepthOn");

        if (u != null)
        {
            u.set(on && depthCopy != null ? 1F : 0F);
        }

        if (depthCopy != null)
        {
            RenderSystem.setShaderTexture(1, depthCopy.getDepthAttachment());
        }
    }

    private static void flushTexLate(net.minecraft.client.gl.Framebuffer target)
    {
        ShaderProgram p = glowTexLate;

        if (p != null && !texQueue.isEmpty())
        {
            if (target != null)
            {
                target.beginWrite(false);
            }

            RenderSystem.setShader(() -> p);

            GlUniform u = p.getUniform("Proj");

            if (u != null)
            {
                u.set(proj);
            }

            RenderSystem.enableBlend();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            RenderSystem.disableDepthTest();

            for (TexBatch b : texQueue)
            {
                RenderSystem.setShaderTexture(0, b.tex);
                depthUniform(p, b.dep);
                RenderSystem.blendFunc(770, b.add ? 1 : 771);

                BufferBuilder bb = Tessellator.getInstance().getBuffer();

                bb.begin(b.tris ? VertexFormat.DrawMode.TRIANGLES : VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);

                for (int i = 0; i < b.n; i++)
                {
                    int k = i * 9;

                    bb.vertex(b.d[k], b.d[k + 1], b.d[k + 2]).texture(b.d[k + 3], b.d[k + 4]).color(b.d[k + 5], b.d[k + 6], b.d[k + 7], b.d[k + 8]).next();
                }

                BufferRenderer.drawWithGlobalProgram(bb.end());
            }

            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(true);

            if (target != null)
            {
                MinecraftClient.getInstance().getFramebuffer().beginWrite(true);
            }
        }

        texQueue.clear();
        texQueued = 0;
    }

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

    static float partial(WorldRenderContext context)
    {
        return context.tickDelta();
    }

    /** additive glow state */
    static void setup()
    {
        late = Compat.iris() && glowLate != null;

        if (late)
        {
            proj = new Matrix4f(RenderSystem.getProjectionMatrix());
            additive = true;
            depthOn = true;
            return;
        }

        RenderSystem.setShader(GameRenderer::getPositionColorProgram);

        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.enableDepthTest();
    }

    /** depth test on/off for the geometry drawn next (shader-pack mode never uses it) */
    static void depth(boolean on)
    {
        if (late)
        {
            depthOn = on;

            return;
        }

        if (on)
        {
            RenderSystem.enableDepthTest();
        }
        else
        {
            RenderSystem.disableDepthTest();
        }
    }

    /** normal alpha blending (for dark voids) */
    static void blendNormal()
    {
        if (late)
        {
            additive = false;
            return;
        }

        additive = false;
    }

    /** additive glow blending */
    static void blendAdd()
    {
        if (late)
        {
            additive = true;
            return;
        }

        additive = true;
    }

    static void cleanup()
    {
        if (late)
        {
            return;
        }

        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    private static int count;

    static void begin()
    {
        count = 0;
        modeAdd = additive;

        if (late)
        {
            cur = new Batch(additive);
            cur.dep = depthOn;
            return;
        }

        buffer = Tessellator.getInstance().getBuffer();
        buffer.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
    }

    static void v(Matrix4f m, float x, float y, float z, float r, float g, float b, float a)
    {
        if (modeAdd)
        {
            shade(r, g, b, a);
            r = mix[0]; g = mix[1]; b = mix[2]; a = mix[3];
        }

        if (late)
        {
            m.transform(x, y, z, 1F, tmp);
            cur.put(tmp.x, tmp.y, tmp.z, clamp(r) / 255F, clamp(g) / 255F, clamp(b) / 255F, clamp(a) / 255F);
            return;
        }

        count++;
        buffer.vertex(m, x, y, z).color(clamp(r), clamp(g), clamp(b), clamp(a)).next();
    }

    static void end()
    {
        if (late)
        {
            if (cur != null && cur.n > 0)
            {
                if (queued > 600000)
                {
                    queue.clear();
                    queued = 0;
                }

                queued += cur.n;
                queue.add(cur);
            }

            cur = null;
            return;
        }

        if (count == 0)
        {
            /* an empty batch would make BufferBuilder.end() throw: add one invisible quad */
            for (int i = 0; i < 4; i++)
            {
                v(new Matrix4f(), 0F, 0F, 0F, 0F, 0F, 0F, 0F);
            }
        }

        RenderSystem.blendFunc(modeAdd ? 1 : 770, 771);
        BufferRenderer.drawWithGlobalProgram(buffer.end());
        buffer = null;
    }

    private static int clamp(float v)
    {
        return Math.max(0, Math.min(255, (int) (v * 255F)));
    }
}
