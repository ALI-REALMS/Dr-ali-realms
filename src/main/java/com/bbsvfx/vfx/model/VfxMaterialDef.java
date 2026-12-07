package com.bbsvfx.vfx.model;

/**
 * Material description resolved from Unity {@code .mat} or built-in starter assets.
 */
public final class VfxMaterialDef
{
    public enum BlendMode
    {
        ALPHA,
        ADDITIVE,
        MULTIPLY
    }

    public String name = "default";
    /** Texture asset path (either {@code bbsvfx:...} link or absolute file path on disk). */
    public String textureSource = "bbsvfx:vfx/textures/soft_glow.png";
    /** Optional 1D/2D color lookup ramp texture (used by URP/ShaderGraph VFX like Vefects LUT). */
    public String lutTextureSource = null;
    public boolean zapLut = false;
    public float lutAmplitude = 1F;
    public float lutOffset = 0F;
    public float textureMultiply = 0F;
    public boolean erosionEnabled = false;
    public boolean zapErosion = false;
    public float erosionSmoothness = 0.01F;
    public float textureLerp = 0F;
    public float lutErosion = 0F;
    public float lutErosionOffset = 0F;
    public float lutErosionSmoothness = 0.01F;
    public boolean legacyParticleScale = false;
    public BlendMode blendMode = BlendMode.ADDITIVE;
    public boolean explicitBlend = false;
    public boolean premultipliedAlpha = false;
    public boolean oneOneAdditive = false;
    public float alphaCutoff = 0.002F;
    public final float[] tint = {1F, 1F, 1F, 1F};
    public float uvScaleX = 1F;
    public float uvScaleY = 1F;
    public float uvOffsetX = 0F;
    public float uvOffsetY = 0F;
    public float uvFlowX = 0F;
    public float uvFlowY = 0F;
    public float hdrBrightness = 1F;
    public float emissionStrength = 1F;
    public boolean zWrite = false;
    public boolean doubleSided = true;
    public boolean softParticlesEnabled = false;
    public float softParticlesNearFade = 0F;
    public float softParticlesFarFade = 1F;
    public boolean cameraFadingEnabled = false;
    public float cameraFadeNear = 0F;
    public float cameraFadeFar = 1000F;

    public float bloomStrength(BlendMode effectiveBlend)
    {
        if (effectiveBlend == BlendMode.MULTIPLY)
        {
            return 0F;
        }

        float intensity = Math.max(this.emissionStrength, this.hdrBrightness);
        if (effectiveBlend == BlendMode.ADDITIVE)
        {
            return Math.max(1.8F, Math.min(8F, intensity));
        }
        return intensity > 1.08F ? Math.min(8F, intensity) : 0F;
    }
}
