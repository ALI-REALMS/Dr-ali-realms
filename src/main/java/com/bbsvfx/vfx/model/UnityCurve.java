package com.bbsvfx.vfx.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Evaluates Unity Shuriken {@code MinMaxCurve} values:
 * 0 = Constant, 1 = Curve, 2 = TwoCurves, 3 = TwoConstants.
 */
public final class UnityCurve
{
    public static final int MODE_CONSTANT = 0;
    public static final int MODE_CURVE = 1;
    public static final int MODE_TWO_CURVES = 2;
    public static final int MODE_TWO_CONSTANTS = 3;

    public int mode = MODE_CONSTANT;
    public float scalar = 1F;
    public float minScalar = 1F;
    public final Curve maxCurve = new Curve();
    public final Curve minCurve = new Curve();

    public static UnityCurve constant(float value)
    {
        UnityCurve curve = new UnityCurve();
        curve.mode = MODE_CONSTANT;
        curve.scalar = value;
        curve.minScalar = value;
        return curve;
    }

    public static UnityCurve range(float min, float max)
    {
        UnityCurve curve = new UnityCurve();
        curve.mode = MODE_TWO_CONSTANTS;
        curve.minScalar = min;
        curve.scalar = max;
        return curve;
    }

    public float evaluate(float normalizedTime, float randomFactor)
    {
        switch (this.mode)
        {
            case MODE_CURVE:
                return this.scalar * this.maxCurve.evaluate(normalizedTime);
            case MODE_TWO_CURVES:
            {
                float minVal = this.scalar * this.minCurve.evaluate(normalizedTime);
                float maxVal = this.scalar * this.maxCurve.evaluate(normalizedTime);
                return minVal + (maxVal - minVal) * randomFactor;
            }
            case MODE_TWO_CONSTANTS:
                return this.minScalar + (this.scalar - this.minScalar) * randomFactor;
            case MODE_CONSTANT:
            default:
                return this.scalar;
        }
    }

    public static final class Curve
    {
        public int preInfinity = 2;  // 2 = ClampForever, 0 = Loop, 1 = PingPong
        public int postInfinity = 2;
        public final List<Keyframe> keys = new ArrayList<>();

        public float evaluate(float t)
        {
            if (this.keys.isEmpty())
            {
                return 1F;
            }

            if (this.keys.size() == 1)
            {
                return this.keys.get(0).value;
            }

            float firstT = this.keys.get(0).time;
            float lastT = this.keys.get(this.keys.size() - 1).time;

            if (t < firstT)
            {
                t = wrap(t, firstT, lastT, this.preInfinity);
                if (t <= firstT) return this.keys.get(0).value;
            }
            else if (t > lastT)
            {
                t = wrap(t, firstT, lastT, this.postInfinity);
                if (t >= lastT) return this.keys.get(this.keys.size() - 1).value;
            }

            for (int i = 0; i < this.keys.size() - 1; i++)
            {
                Keyframe k0 = this.keys.get(i);
                Keyframe k1 = this.keys.get(i + 1);

                if (t >= k0.time && t <= k1.time)
                {
                    float dt = k1.time - k0.time;
                    if (dt <= 1e-6F)
                    {
                        return k0.value;
                    }

                    if (Float.isInfinite(k0.outSlope) || Float.isInfinite(k1.inSlope))
                    {
                        return k0.value;
                    }

                    float u = (t - k0.time) / dt;
                    float u2 = u * u;
                    float u3 = u2 * u;

                    float h00 = 2F * u3 - 3F * u2 + 1F;
                    float h10 = u3 - 2F * u2 + u;
                    float h01 = -2F * u3 + 3F * u2;
                    float h11 = u3 - u2;

                    return h00 * k0.value + h10 * dt * k0.outSlope + h01 * k1.value + h11 * dt * k1.inSlope;
                }
            }

            return this.keys.get(this.keys.size() - 1).value;
        }

        private static float wrap(float t, float minT, float maxT, int mode)
        {
            float span = maxT - minT;
            if (span <= 1e-6F) return minT;

            if (mode == 0) // Loop
            {
                float rel = (t - minT) % span;
                if (rel < 0F) rel += span;
                return minT + rel;
            }
            if (mode == 1) // PingPong
            {
                float twoSpan = span * 2F;
                float rel = (t - minT) % twoSpan;
                if (rel < 0F) rel += twoSpan;
                return rel <= span ? (minT + rel) : (maxT - (rel - span));
            }
            return Math.max(minT, Math.min(maxT, t));
        }
    }

    public static final class Keyframe
    {
        public float time;
        public float value;
        public float inSlope;
        public float outSlope;
    }
}
