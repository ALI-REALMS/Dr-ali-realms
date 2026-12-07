package com.bbsvfx.vfx.sim;

import org.joml.Quaternionf;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runtime state of a single simulated particle.
 */
public final class VfxParticle
{
    private static final AtomicInteger NEXT_ID = new AtomicInteger();

    public final int id = NEXT_ID.incrementAndGet();

    public float x, y, z;
    public float vx, vy, vz;
    public float prevX, prevY, prevZ;
    public float moveX, moveY, moveZ, moveSpeed;

    public float age;
    public float lifetime;

    public float startSizeX = 1F;
    public float startSizeY = 1F;
    public float startSizeZ = 1F;
    public float sizeX = 1F;
    public float sizeY = 1F;
    public float sizeZ = 1F;
    public float rotX = 0F;
    public float rotY = 0F;
    public float rotZ = 0F;
    public Quaternionf shapeRotation;
    public int meshIndex;

    public final float[] startRgba = {1F, 1F, 1F, 1F};
    public final float[] rgba = {1F, 1F, 1F, 1F};

    /* Per-particle deterministic random factors sampled at birth */
    public float randSize;
    public float randColor;
    public float randVel;
    public float randForce;
    public float randRot;
    public float randNoise;
    public float randUv;
    public float randCustom1;
    public float spinSign = 1F;

    public float custom1X = 0F;
    public float custom1Y = 0F;
    public float custom1Z = 0F;
    public float custom1W = 0F;

    public int uvTileIndex = 0;
    public int uvRowOffset = 0;
    public float uvStartFrame;

    /* Interactive VFX Editor per-particle overrides */
    public boolean pinned = false;
    public boolean sizeOverridden = false;
    public boolean colorOverridden = false;

    public boolean hasTrail = true;
    public int ribbonId = 0;

    public final Deque<TrailPoint> trail = new ArrayDeque<>();

    public boolean isDead()
    {
        return this.age >= this.lifetime;
    }

    public float normalizedAge()
    {
        return this.lifetime <= 1e-5F ? 1F : Math.max(0F, Math.min(1F, this.age / this.lifetime));
    }

    public static final class TrailPoint
    {
        public float x, y, z;
        public float birthTime;
        public float r, g, b, a;
        public float width;

        public TrailPoint(float x, float y, float z, float birthTime, float r, float g, float b, float a, float width)
        {
            this.x = x;
            this.y = y;
            this.z = z;
            this.birthTime = birthTime;
            this.r = r;
            this.g = g;
            this.b = b;
            this.a = a;
            this.width = width;
        }
    }
}
