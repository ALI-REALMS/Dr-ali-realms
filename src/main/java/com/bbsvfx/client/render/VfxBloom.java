package com.bbsvfx.client.render;

import com.bbsvfx.BBSVfxAddon;
import com.bbsvfx.vfx.model.VfxEmitterDef;
import com.bbsvfx.vfx.model.VfxMaterialDef;
import com.bbsvfx.vfx.sim.VfxEffectInstance;
import com.bbsvfx.vfx.sim.VfxEmitterInstance;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.resource.ResourceFactory;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

import java.io.IOException;

/** Captures only the effects' emissive color and composites bloom over the current view. */
public final class VfxBloom
{
    static final VfxBloom WORLD = new VfxBloom();
    private static final float[] CLEAR = new float[4];
    private static ShaderProgram shader;
    private static int fullscreenVao;
    private static boolean capturing;

    private final int[] viewport = new int[4];
    private Target emission;
    private Target ping;
    private Target blur;

    private VfxBloom()
    {}

    static void reloadShader(ResourceFactory resources)
    {
        if (shader != null)
        {
            shader.close();
            shader = null;
        }
        if (resources != null)
        {
            try
            {
                shader = new ShaderProgram(resources, "vfx_bloom", VertexFormats.POSITION);
            }
            catch (IOException | RuntimeException e)
            {
                BBSVfxAddon.LOGGER.warn("Could not load the VFX bloom shader", e);
            }
        }
    }

    public static void close()
    {
        reloadShader(null);
        WORLD.releaseTargets();
        if (fullscreenVao != 0)
        {
            GL30.glDeleteVertexArrays(fullscreenVao);
            fullscreenVao = 0;
        }
    }

    static boolean isCapturing()
    {
        return capturing;
    }

    static boolean hasEmission(VfxEffectInstance effect)
    {
        for (VfxEmitterInstance emitter : effect.emitters)
        {
            if (emitter.particles.isEmpty() || emitter.def.renderMode == VfxEmitterDef.RenderMode.NONE)
            {
                continue;
            }
            VfxMaterialDef material = emitter.def.material;
            VfxMaterialDef trail = emitter.def.trailMaterial;
            float tint = effect.getClipTintMaxRgb();
            if (hasBloom(material, tint) || emitter.def.trailEnabled && trail != null && hasBloom(trail, tint))
            {
                return true;
            }
        }
        return false;
    }

    static boolean hasBloom(VfxMaterialDef material, float clipTintMax)
    {
        return material.bloomStrength(VfxWorldRenderer.resolveEffectiveBlendMode(material, clipTintMax)) > 0F;
    }

    void render(Runnable drawEmission)
    {
        if (shader == null)
        {
            return;
        }

        GL11.glGetIntegerv(GL11.GL_VIEWPORT, this.viewport);
        int width = this.viewport[2];
        int height = this.viewport[3];
        int scene = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (scene == 0 || this.viewport[0] != 0 || this.viewport[1] != 0 || width < 4 || height < 4)
        {
            return;
        }

        int depthType = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
            GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);
        if (depthType != GL11.GL_TEXTURE && depthType != GL30.GL_RENDERBUFFER)
        {
            return;
        }
        int depth = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
            GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
        int textureUnit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int boundTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int shaderTexture = RenderSystem.getShaderTexture(0);
        ShaderProgram previousShader = RenderSystem.getShader();
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);

        try
        {
            if (this.emission == null || this.emission.width != width || this.emission.height != height)
            {
                this.releaseTargets();
                this.emission = createTarget(width, height);
                this.ping = createTarget((width + 3) / 4, (height + 3) / 4);
                this.blur = createTarget(this.ping.width, this.ping.height);
            }

            bind(this.emission.id);
            attachDepth(depthType, depth);
            if (GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE)
            {
                return;
            }

            if (scissor)
            {
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
            }
            GL30.glClearBufferfv(GL11.GL_COLOR, 0, CLEAR);
            capturing = true;
            drawEmission.run();
            capturing = false;

            BufferRenderer.reset();
            if (fullscreenVao == 0)
            {
                fullscreenVao = GL30.glGenVertexArrays();
            }
            GL30.glBindVertexArray(fullscreenVao);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();

            drawPass(this.emission.texture, this.ping.id, this.ping.width, this.ping.height, 1F / width, 1F / height, 0F, 1F);
            this.blur(1F);
            if (scissor)
            {
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
            }
            drawPass(this.ping.texture, scene, width, height, 0F, 0F, 2F, 0.85F);
            if (scissor)
            {
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
            }
            this.blur(2.7F);
            if (scissor)
            {
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
            }
            drawPass(this.ping.texture, scene, width, height, 0F, 0F, 2F, 0.45F);
        }
        finally
        {
            capturing = false;
            if (this.emission != null)
            {
                bind(this.emission.id);
                attachDepth(depthType, 0);
            }
            bind(scene);
            GL30.glBindVertexArray(0);
            BufferRenderer.resetCurrentVertexBuffer();
            RenderSystem.viewport(0, 0, width, height);
            if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
            if (depthTest) RenderSystem.enableDepthTest();
            else RenderSystem.disableDepthTest();
            if (cull) RenderSystem.enableCull();
            else RenderSystem.disableCull();
            RenderSystem.depthFunc(depthFunc);
            RenderSystem.depthMask(depthMask);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.setShader(() -> previousShader);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            RenderSystem.bindTexture(boundTexture);
            RenderSystem.setShaderTexture(0, shaderTexture);
            RenderSystem.activeTexture(textureUnit);
        }
    }

    private void blur(float radius)
    {
        drawPass(this.ping.texture, this.blur.id, this.blur.width, this.blur.height,
            radius / this.blur.width, 0F, 1F, 1F);
        drawPass(this.blur.texture, this.ping.id, this.ping.width, this.ping.height,
            0F, radius / this.ping.height, 1F, 1F);
    }

    private static void drawPass(int source, int destination, int width, int height, float x, float y, float pass, float strength)
    {
        bind(destination);
        RenderSystem.viewport(0, 0, width, height);
        shader.addSampler("Sampler0", source);
        shader.getUniformOrDefault("BloomPass").set(x, y, pass, strength);
        shader.bind();
        if (pass == 2F)
        {
            applyAdditiveBlend();
        }
        else
        {
            RenderSystem.disableBlend();
        }
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
        shader.unbind();
    }

    static void applyAdditiveBlend()
    {
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
            GlStateManager.SrcFactor.ONE, GlStateManager.DstFactor.ONE,
            GlStateManager.SrcFactor.ZERO, GlStateManager.DstFactor.ONE
        );
    }

    private static Target createTarget(int width, int height)
    {
        int texture = GlStateManager._genTexture();
        RenderSystem.bindTexture(texture);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, width, height, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (java.nio.ByteBuffer) null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        int id = GL30.glGenFramebuffers();
        bind(id);
        GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
        return new Target(id, texture, width, height);
    }

    private static void bind(int target)
    {
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, target);
    }

    private static void attachDepth(int type, int id)
    {
        if (type == GL30.GL_RENDERBUFFER)
        {
            GL30.glFramebufferRenderbuffer(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, id);
        }
        else
        {
            GL32.glFramebufferTexture(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, id, 0);
        }
    }

    private void releaseTargets()
    {
        if (this.emission != null) this.emission.close();
        if (this.ping != null) this.ping.close();
        if (this.blur != null) this.blur.close();
        this.emission = null;
        this.ping = null;
        this.blur = null;
    }

    private record Target(int id, int texture, int width, int height)
    {
        private void close()
        {
            GL30.glDeleteFramebuffers(this.id);
            GlStateManager._deleteTexture(this.texture);
        }
    }
}
