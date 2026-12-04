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
    private static boolean late;
    private static boolean additive = true;
    private static Matrix4f proj = new Matrix4f();
    private static final Vector4f tmp = new Vector4f();
    private static final List<Batch> queue = new ArrayList<>();
    private static Batch cur;
    private static int queued;

    private static final class Batch
    {
        final boolean add;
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
