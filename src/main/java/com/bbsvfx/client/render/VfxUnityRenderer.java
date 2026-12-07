package com.bbsvfx.client.render;

import com.bbsvfx.BBSVfxAddon;
import com.bbsvfx.vfx.PowersFXClip;
import com.bbsvfx.vfx.loader.UnityRuntimePack;
import com.bbsvfx.vfx.sim.VfxEffectInstance;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.resource.ResourceFactory;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;

/** Composites a frame rendered by the Unity Player into the BBS film viewport. */
public final class VfxUnityRenderer
{
    private static ShaderProgram shader;
    private static int texture;
    private static int depthTexture;
    private static int textureWidth;
    private static int textureHeight;
    private static int vao;
    private static ByteBuffer pixels;
    private static byte[] uploadedFrame;

    static final int MAX_CLIPS = 8;
    record Effect(int id, UnityRuntimePack.Preset preset, Matrix4f root, float seconds, int seed, float intensity, float[] tint) {}
    record SceneFrame(boolean usingUnity, Frame frame) {}
    private static final SceneFrame IMPORTED = new SceneFrame(false, null);
    private static final SceneFrame WAITING = new SceneFrame(true, null);
    record Frame(int width, int height, float depth, byte[] rgba, Matrix4f fromSourceClip, Matrix4f toSourceClip)
    {
        Frame(int width, int height, float depth, byte[] rgba)
        {
            this(width, height, depth, rgba, null, null);
        }

        boolean hasDepth()
        {
            return this.rgba.length == this.width * this.height * 8;
        }
    }

    private VfxUnityRenderer()
    {}

    static void reloadShader(ResourceFactory factory)
    {
        if (shader != null) shader.close();
        shader = null;
        if (factory == null) return;
        try
        {
            shader = new ShaderProgram(factory, "vfx_unity", VertexFormats.POSITION);
        }
        catch (IOException | RuntimeException error)
        {
            BBSVfxAddon.LOGGER.warn("Could not load the Unity VFX compositor", error);
        }
    }

    static Effect snapshot(UnityRuntimePack.Preset preset, VfxEffectInstance instance, PowersFXClip clip, float tick, long seed)
    {
        if (preset == null || !VfxEffectInstance.evalBool(clip.fxEnabled, tick, true)
            || !clip.emission.isEmpty() || !clip.burst.isEmpty())
        {
            return null;
        }
        for (var emitter : instance.emitters)
        {
            // Minecraft block colliders currently belong to the local particle simulator.
            if (emitter.def.collisionEnabled) return null;
            var tracks = clip.getOrCreateEmitterGroup(emitter.def.name);
            if (!tracks.rate.isEmpty() || !tracks.scale.isEmpty() || !tracks.speed.isEmpty() || !tracks.active.isEmpty())
            {
                return null;
            }
        }
        float intensity = VfxEffectInstance.evalFloat(clip.intensity, tick, 1F)
            * clip.envelope.factorEnabled(clip.duration.get(), tick);
        if (intensity <= 0F) return null;
        float scale = Math.max(0.01F, VfxEffectInstance.evalFloat(clip.scale, tick, 1F));
        float speed = Math.max(0F, VfxEffectInstance.evalFloat(clip.speed, tick, 1F));
        var tint = clip.colorTint.isEmpty() ? null : clip.colorTint.interpolate(tick);
        float[] color = tint == null ? new float[] {1F, 1F, 1F, 1F} : new float[] {tint.r, tint.g, tint.b, tint.a};
        return new Effect(System.identityHashCode(clip), preset, new Matrix4f(instance.getRootMatrix()).scale(scale), tick / 20F * speed,
            (int) seed, intensity, color);
    }

    static SceneFrame render(List<Effect> effects, Matrix4f positions, Vec3d camera, int scene)
    {
        if (shader == null || effects.isEmpty()) return IMPORTED;
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        if (viewport[2] < 16 || viewport[3] < 16) return IMPORTED;
        float scale = Math.min(1F, 640F / Math.max(viewport[2], viewport[3]));
        int width = Math.max(16, Math.round(viewport[2] * scale));
        int height = Math.max(16, Math.round(viewport[3] * scale));
        Matrix4f view = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(positions);
        Matrix4f projection = RenderSystem.getProjectionMatrix();
        var samples = new UnityPlayerConnection.ClipSample[effects.size()];
        for (int i = 0; i < samples.length; i++)
        {
            Effect effect = effects.get(i);
            Matrix4f root = new Matrix4f(effect.root);
            root.setTranslation((float) (root.m30() - camera.x), (float) (root.m31() - camera.y), (float) (root.m32() - camera.z));
            float time = (float) Math.floor(effect.seconds * 30F + 1e-5F) / 30F;
            samples[i] = new UnityPlayerConnection.ClipSample(effect.id, root.get(new float[16]),
                effect.preset.bundle().toString(), effect.preset.asset(), time, effect.seed, effect.intensity, effect.tint);
        }
        var request = new UnityPlayerConnection.Request(width, height, view.get(new float[16]),
            projection.get(new float[16]), scene, new double[] {camera.x, camera.y, camera.z}, samples, true);
        var reply = UnityPlayerConnection.render(request);
        if (!UnityPlayerConnection.owns(request)) return IMPORTED;
        if (reply == null) return WAITING;

        var source = reply.source();
        Matrix4f sourceView = new Matrix4f().set(source.view());
        Matrix4f sourceProjection = new Matrix4f().set(source.projection());
        Vector4f anchor = projectAnchor(new Matrix4f().set(source.clips()[0].root()), sourceView, sourceProjection);
        float depth = anchor == null ? 1F : Math.max(0F, Math.min(1F, anchor.z));
        Matrix4f fromSource = null;
        Matrix4f toSource = null;
        double[] origin = source.cameraOrigin();
        if (!sourceView.equals(view, 1e-5F) || !sourceProjection.equals(projection, 1e-5F)
            || Math.abs(origin[0] - camera.x) + Math.abs(origin[1] - camera.y) + Math.abs(origin[2] - camera.z) > 1e-5)
        {
            Matrix4f sourceClip = new Matrix4f(sourceProjection).mul(sourceView);
            if (Math.abs(sourceClip.determinant()) > 1e-12F)
            {
                Matrix4f candidateFrom = new Matrix4f(projection).mul(view)
                    .translate((float) (origin[0] - camera.x), (float) (origin[1] - camera.y), (float) (origin[2] - camera.z))
                    .mul(sourceClip.invert());
                if (Math.abs(candidateFrom.determinant()) > 1e-12F)
                {
                    fromSource = candidateFrom;
                    toSource = new Matrix4f(candidateFrom).invert();
                }
            }
        }
        return new SceneFrame(true, new Frame(width, height, depth, reply.pixels(), fromSource, toSource));
    }

    private static Vector4f projectAnchor(Matrix4f root, Matrix4f view, Matrix4f projection)
    {
        Vector4f anchor = new Vector4f(root.m30(), root.m31(), root.m32(), 1F);
        view.transform(anchor);
        projection.transform(anchor);
        if (anchor.w <= 0F) return null;
        anchor.x /= anchor.w;
        anchor.y /= anchor.w;
        anchor.z = 0.5F + 0.5F * (anchor.z / anchor.w);
        return anchor;
    }

    static void composite(Frame frame)
    {
        if (frame.width <= 0 || frame.height <= 0 || frame.width > 800 || frame.height > 800
            || (frame.rgba.length != frame.width * frame.height * 4 && !frame.hasDepth()))
        {
            return;
        }
        if (uploadedFrame != frame.rgba || textureWidth != frame.width || textureHeight != frame.height)
        {
            upload(frame);
        }
        if (vao == 0) vao = GL30.glGenVertexArrays();
        BufferRenderer.reset();
        GL30.glBindVertexArray(vao);
        try
        {
            shader.addSampler("Sampler0", texture);
            shader.addSampler("DepthSampler", frame.hasDepth() ? depthTexture : texture);
            shader.getUniformOrDefault("AnchorDepth").set(frame.depth);
            shader.getUniformOrDefault("DepthOptions").set(frame.hasDepth() ? 1F : 0F,
                frame.fromSourceClip != null ? 1F : 0F, 0F, 0F);
            if (frame.fromSourceClip != null)
            {
                shader.getUniformOrDefault("FromSourceClip").set(frame.fromSourceClip);
                shader.getUniformOrDefault("ToSourceClip").set(frame.toSourceClip);
            }
            shader.bind();
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GlStateManager.SrcFactor.ONE, GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SrcFactor.ZERO, GlStateManager.DstFactor.ONE);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
        }
        finally
        {
            shader.unbind();
            GL30.glBindVertexArray(0);
            BufferRenderer.resetCurrentVertexBuffer();
        }
    }

    private static void upload(Frame frame)
    {
        if (pixels == null || pixels.capacity() < frame.rgba.length)
        {
            if (pixels != null) MemoryUtil.memFree(pixels);
            pixels = MemoryUtil.memAlloc(frame.rgba.length);
        }
        pixels.clear();
        pixels.put(frame.rgba).flip();

        // The reply is tightly packed client memory. Inherited row strides or a PBO can redirect the driver read.
        int buffer = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        int alignment = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        int rowLength = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        int skipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        int skipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try
        {
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);

            if (texture == 0)
            {
                texture = GlStateManager._genTexture();
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            }
            else
            {
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            }

            boolean resized = textureWidth != frame.width || textureHeight != frame.height;
            if (resized)
            {
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, frame.width, frame.height, 0,
                    GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
                textureWidth = frame.width;
                textureHeight = frame.height;
            }
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, frame.width, frame.height,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
            if (frame.hasDepth())
            {
                boolean newDepth = depthTexture == 0;
                if (newDepth) depthTexture = GlStateManager._genTexture();
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, depthTexture);
                if (newDepth)
                {
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                    GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                }
                if (newDepth || resized)
                {
                    GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R32F, frame.width, frame.height, 0,
                        GL11.GL_RED, GL11.GL_FLOAT, (ByteBuffer) null);
                }
                pixels.position(frame.width * frame.height * 4);
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, frame.width, frame.height,
                    GL11.GL_RED, GL11.GL_FLOAT, pixels);
            }
            else if (resized && depthTexture != 0)
            {
                GlStateManager._deleteTexture(depthTexture);
                depthTexture = 0;
            }
            uploadedFrame = frame.rgba;
        }
        finally
        {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
            RenderSystem.activeTexture(unit);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, alignment);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, rowLength);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, skipRows);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, skipPixels);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, buffer);
        }
    }

    public static void close()
    {
        UnityPlayerConnection.close();
        reloadShader(null);
        if (pixels != null) MemoryUtil.memFree(pixels);
        if (texture != 0) GlStateManager._deleteTexture(texture);
        if (depthTexture != 0) GlStateManager._deleteTexture(depthTexture);
        if (vao != 0) GL30.glDeleteVertexArrays(vao);
        pixels = null;
        uploadedFrame = null;
        texture = 0;
        depthTexture = 0;
        textureWidth = 0;
        textureHeight = 0;
        vao = 0;
    }
}
