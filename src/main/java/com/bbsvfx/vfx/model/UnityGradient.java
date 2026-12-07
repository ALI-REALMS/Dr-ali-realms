package com.bbsvfx.vfx.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Evaluates Unity Shuriken {@code MinMaxGradient} values:
 * 0 = Color, 1 = Gradient, 2 = TwoColors, 3 = TwoGradients, 4 = RandomColor.
 */
public final class UnityGradient
{
    public static final int MODE_COLOR = 0;
    public static final int MODE_GRADIENT = 1;
    public static final int MODE_TWO_COLORS = 2;
    public static final int MODE_TWO_GRADIENTS = 3;
    public static final int MODE_RANDOM_COLOR = 4;

    public int mode = MODE_COLOR;
    public final float[] minColor = {1F, 1F, 1F, 1F};
    public final float[] maxColor = {1F, 1F, 1F, 1F};
    public final Gradient maxGradient = new Gradient();
    public final Gradient minGradient = new Gradient();

    public void evaluate(float t, float randomFactor, float[] outRgba)
    {
        switch (this.mode)
        {
            case MODE_GRADIENT:
                this.maxGradient.evaluate(t, outRgba);
                break;
            case MODE_RANDOM_COLOR:
                this.maxGradient.evaluate(randomFactor, outRgba);
                break;
            case MODE_TWO_COLORS:
                for (int i = 0; i < 4; i++)
                {
                    outRgba[i] = this.minColor[i] + (this.maxColor[i] - this.minColor[i]) * randomFactor;
                }
                break;
            case MODE_TWO_GRADIENTS:
            {
                float[] a = new float[4];
                float[] b = new float[4];
                this.minGradient.evaluate(t, a);
                this.maxGradient.evaluate(t, b);
                for (int i = 0; i < 4; i++)
                {
                    outRgba[i] = a[i] + (b[i] - a[i]) * randomFactor;
                }
                break;
            }
            case MODE_COLOR:
            default:
                System.arraycopy(this.maxColor, 0, outRgba, 0, 4);
                break;
        }
    }

    public static final class Gradient
    {
        public int gradientMode = 0; // 0 = Blend, 1 = Fixed
        public final List<ColorKey> colorKeys = new ArrayList<>();
        public final List<AlphaKey> alphaKeys = new ArrayList<>();

        public void evaluate(float t, float[] outRgba)
        {
            t = Math.max(0F, Math.min(1F, t));

            if (this.colorKeys.isEmpty())
            {
                outRgba[0] = outRgba[1] = outRgba[2] = 1F;
            }
            else if (this.colorKeys.size() == 1 || t <= this.colorKeys.get(0).time)
            {
                ColorKey k = this.colorKeys.get(0);
                outRgba[0] = k.r;
                outRgba[1] = k.g;
                outRgba[2] = k.b;
            }
            else if (t >= this.colorKeys.get(this.colorKeys.size() - 1).time)
            {
                ColorKey k = this.colorKeys.get(this.colorKeys.size() - 1);
                outRgba[0] = k.r;
                outRgba[1] = k.g;
                outRgba[2] = k.b;
            }
            else
            {
                for (int i = 0; i < this.colorKeys.size() - 1; i++)
                {
                    ColorKey k0 = this.colorKeys.get(i);
                    ColorKey k1 = this.colorKeys.get(i + 1);
                    if (t >= k0.time && t <= k1.time)
                    {
                        if (this.gradientMode == 1)
                        {
                            outRgba[0] = k1.r;
                            outRgba[1] = k1.g;
                            outRgba[2] = k1.b;
                        }
                        else
                        {
                            float span = Math.max(1e-6F, k1.time - k0.time);
                            float u = (t - k0.time) / span;
                            outRgba[0] = k0.r + (k1.r - k0.r) * u;
                            outRgba[1] = k0.g + (k1.g - k0.g) * u;
                            outRgba[2] = k0.b + (k1.b - k0.b) * u;
                        }
                        break;
                    }
                }
            }

            if (this.alphaKeys.isEmpty())
            {
                outRgba[3] = 1F;
            }
            else if (this.alphaKeys.size() == 1 || t <= this.alphaKeys.get(0).time)
            {
                outRgba[3] = this.alphaKeys.get(0).a;
            }
            else if (t >= this.alphaKeys.get(this.alphaKeys.size() - 1).time)
            {
                outRgba[3] = this.alphaKeys.get(this.alphaKeys.size() - 1).a;
            }
            else
            {
                for (int i = 0; i < this.alphaKeys.size() - 1; i++)
                {
                    AlphaKey k0 = this.alphaKeys.get(i);
                    AlphaKey k1 = this.alphaKeys.get(i + 1);
                    if (t >= k0.time && t <= k1.time)
                    {
                        if (this.gradientMode == 1)
                        {
                            outRgba[3] = k1.a;
                        }
                        else
                        {
                            float span = Math.max(1e-6F, k1.time - k0.time);
                            float u = (t - k0.time) / span;
                            outRgba[3] = k0.a + (k1.a - k0.a) * u;
                        }
                        break;
                    }
                }
            }
        }
    }

    public record ColorKey(float time, float r, float g, float b) {}

    public record AlphaKey(float time, float a) {}
}
