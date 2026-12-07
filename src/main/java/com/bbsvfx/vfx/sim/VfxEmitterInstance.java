package com.bbsvfx.vfx.sim;

import com.bbsvfx.vfx.model.VfxEmitterDef;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Deterministic runtime simulator for a single Unity Shuriken {@link VfxEmitterDef}.
 */
public final class VfxEmitterInstance
{
    private static final float TWO_PI = (float) (Math.PI * 2D);
    private static final float GRAVITY = -9.81F;
    private static final int MAX_WORLD_BILLBOARD_PARTICLES = 800;
    private static final int MAX_WORLD_MESH_PARTICLES = 128;
    private static final int MAX_WORLD_HEAVY_MESH_PARTICLES = 32;
    private static final int MAX_WORLD_EFFECT_TOTAL = 2400;
    private static final int MAX_PREVIEW_BILLBOARD_PARTICLES = 120;
    private static final int MAX_PREVIEW_MESH_PARTICLES = 32;
    private static final int MAX_PREVIEW_EFFECT_TOTAL = 360;

    public final VfxEmitterDef def;
    public final List<VfxParticle> particles = new ArrayList<>();
    VfxWorldCollision worldCollision;

    private SplittableRandom rng;
    private float emitterAge;
    private float startDelay;
    private float spawnAccumulator;
    private float distanceAccumulator;
    private boolean hasLastEmitterPos;
    private final Vector3f lastEmitterPos = new Vector3f();
    private final Vector3f currentEmitterPos = new Vector3f();
    private final Vector3f emitterVelocity = new Vector3f();
    private float currentEmitterSpeed = 0F;
    private int[] burstCyclesFired;
    private float lastCycleTime;

    /* Scratch objects to avoid per-frame GC churn */
    private final Matrix4f emitterWorldMatrix = new Matrix4f();
    private final Matrix4f emitterWorldRotation = new Matrix4f();
    private final Matrix4f tmpInvMatrix = new Matrix4f();
    private final Quaternionf tmpQuat = new Quaternionf();
    private final Vector3f tmpPos = new Vector3f();
    private final Vector3f tmpDir = new Vector3f();
    private final Vector3f tmpVec = new Vector3f();
    private final Vector3f tmpVec2 = new Vector3f();
    private final Vector3f tmpFfPos = new Vector3f();
    private final float[] tmpRgba = new float[4];
    private final float[] tmpRgba2 = new float[4];

    public VfxEmitterInstance(VfxEmitterDef def, long seed)
    {
        this.def = def;
        this.burstCyclesFired = new int[def.bursts.size()];
        this.reset(seed);
    }

    private void ensureBurstCapacity(int size)
    {
        if (this.burstCyclesFired == null || this.burstCyclesFired.length < size)
        {
            this.burstCyclesFired = Arrays.copyOf(
                this.burstCyclesFired == null ? new int[0] : this.burstCyclesFired,
                size
            );
        }
    }

    public void reset(long clipSeed)
    {
        this.particles.clear();
        long seed = this.def.autoRandomSeed ? (clipSeed ^ (this.def.name.hashCode() * 0x9E3779B97F4A7C15L)) : this.def.randomSeed;
        this.rng = new SplittableRandom(seed);
        this.emitterAge = 0F;
        this.lastCycleTime = 0F;
        this.spawnAccumulator = 0F;
        this.distanceAccumulator = 0F;
        this.hasLastEmitterPos = false;
        this.emitterVelocity.zero();
        this.currentEmitterSpeed = 0F;
        this.startDelay = Math.max(0F, this.def.startDelay.evaluate(0F, this.nextFloat()));

        this.ensureBurstCapacity(this.def.bursts.size());
        for (int i = 0; i < this.burstCyclesFired.length; i++)
        {
            this.burstCyclesFired[i] = 0;
        }
    }

    public void prewarm(Matrix4f rootMatrix, float effectScale, long clipSeed)
    {
        this.prewarm(rootMatrix, effectScale, clipSeed, false);
    }

    public void prewarm(Matrix4f rootMatrix, float effectScale, long clipSeed, boolean previewMode)
    {
        if (!this.def.enabled || !this.def.looping || !this.def.prewarm
            || this.startDelay > 0F || this.def.simulationSpeed <= 0F)
        {
            return;
        }

        float duration = Math.max(0.01F, this.def.duration);
        int steps = Math.min(previewMode ? 120 : 360, (int) Math.ceil(duration * 60F));
        float step = duration / (this.def.simulationSpeed * steps);

        for (int i = 0; i < steps; i++)
        {
            this.step(step, rootMatrix, true, effectScale, 1F, 1F, 1F, 1F, 1F, 1F, 0F, null, previewMode);
        }
    }

    public void step(
        float dt,
        Matrix4f rootMatrix,
        boolean emitActive,
        float globalScale,
        float globalIntensity,
        float globalEmission,
        float tintR, float tintG, float tintB, float tintA,
        float burstImpulse
    )
    {
        this.step(dt, rootMatrix, emitActive, globalScale, globalIntensity, globalEmission, tintR, tintG, tintB, tintA, burstImpulse, null, false);
    }

    public void step(
        float dt,
        Matrix4f rootMatrix,
        boolean emitActive,
        float globalScale,
        float globalIntensity,
        float globalEmission,
        float tintR, float tintG, float tintB, float tintA,
        float burstImpulse,
        List<VfxEmitterInstance> siblingEmitters
    )
    {
        this.step(dt, rootMatrix, emitActive, globalScale, globalIntensity, globalEmission, tintR, tintG, tintB, tintA, burstImpulse, siblingEmitters, false);
    }

    public void step(
        float dt,
        Matrix4f rootMatrix,
        boolean emitActive,
        float globalScale,
        float globalIntensity,
        float globalEmission,
        float tintR, float tintG, float tintB, float tintA,
        float burstImpulse,
        List<VfxEmitterInstance> siblingEmitters,
        boolean previewMode
    )
    {
        if (!this.def.enabled)
        {
            return;
        }

        /* Always refresh emitter world matrix (even when paused / dt == 0) so localSpace
         * effects stay locked to Replay transforms while scrubbing or repositioning. */
        this.emitterWorldMatrix.set(rootMatrix);
        this.emitterWorldMatrix.translate(this.def.localPos[0], this.def.localPos[1], this.def.localPos[2]);
        this.tmpQuat.set(
            this.def.localRotQuat[0], this.def.localRotQuat[1], this.def.localRotQuat[2], this.def.localRotQuat[3]
        );
        this.emitterWorldMatrix.rotate(this.tmpQuat);
        if (this.def.scalingMode != VfxEmitterDef.ScalingMode.SHAPE)
        {
            this.emitterWorldMatrix.scale(this.def.localScale[0], this.def.localScale[1], this.def.localScale[2]);
        }

        this.emitterWorldRotation.set(this.emitterWorldMatrix);
        this.emitterWorldRotation.setTranslation(0F, 0F, 0F);

        if (dt == 0F && !emitActive)
        {
            this.emitterVelocity.zero();
            this.currentEmitterSpeed = 0F;
            for (VfxParticle p : this.particles)
            {
                this.updateColor(p, tintR, tintG, tintB, tintA, globalIntensity);
            }
            return;
        }

        float simDt = dt * Math.max(0F, this.def.simulationSpeed);

        Vector3f curWorldPos = this.emitterWorldMatrix.getTranslation(this.currentEmitterPos);
        float movedDistance = 0F;

        if (this.hasLastEmitterPos)
        {
            movedDistance = curWorldPos.distance(this.lastEmitterPos);
            if (simDt > 1e-5F && movedDistance < 4.0F)
            {
                this.emitterVelocity.set(curWorldPos).sub(this.lastEmitterPos).div(simDt);
            }
            else
            {
                this.emitterVelocity.zero();
            }
        }
        else
        {
            this.emitterVelocity.zero();
        }
        this.currentEmitterSpeed = this.emitterVelocity.length();

        this.lastEmitterPos.set(curWorldPos);
        this.hasLastEmitterPos = true;

        float prevAge = this.emitterAge;
        this.emitterAge += simDt;

        float activeTime = this.emitterAge - this.startDelay;
        float prevActiveTime = prevAge - this.startDelay;
        float dur = Math.max(0.01F, this.def.duration);

        boolean withinEmissionWindow = !this.def.isSubEmitter
            && emitActive
            && this.def.emissionEnabled
            && activeTime >= 0F
            && (this.def.looping || prevActiveTime <= dur + 1e-4F);

        if (withinEmissionWindow)
        {
            float clampedActive = this.def.looping ? activeTime : Math.min(dur, activeTime);
            float cycleTime = this.def.looping ? (clampedActive % dur) : clampedActive;
            float normEmitterAge = Math.max(0F, Math.min(1F, cycleTime / dur));

            /* Reset burst cycle counters on loop wrap */
            if (this.def.looping && cycleTime < this.lastCycleTime)
            {
                for (int i = 0; i < this.burstCyclesFired.length; i++)
                {
                    this.burstCyclesFired[i] = 0;
                }
            }

            this.lastCycleTime = cycleTime;

            /* 1. Rate over Time */
            float effectiveDt = prevActiveTime < 0F
                ? Math.max(0F, clampedActive)
                : (this.def.looping ? simDt : Math.max(0F, clampedActive - Math.max(0F, prevActiveTime)));
            if (effectiveDt > 0F)
            {
                float rate = Math.max(0F, this.def.rateOverTime.evaluate(normEmitterAge, this.nextFloat()));
                this.spawnAccumulator += rate * Math.max(0F, globalEmission) * effectiveDt;
            }

            int toSpawn = (int) Math.floor(this.spawnAccumulator);
            this.spawnAccumulator -= toSpawn;
            toSpawn = Math.min(toSpawn, previewMode ? 32 : 256);

            for (int i = 0; i < toSpawn; i++)
            {
                VfxParticle spawned = this.spawnParticle(normEmitterAge, globalScale, siblingEmitters, previewMode);
                this.triggerSubEmitters(0, spawned, globalScale, siblingEmitters, previewMode);
            }

            /* 2. Rate over Distance */
            if (simDt > 0F && movedDistance > 1e-5F && movedDistance < 2.5F)
            {
                float distRate = Math.max(0F, this.def.rateOverDistance.evaluate(normEmitterAge, this.nextFloat()))
                    * Math.max(0F, globalEmission);
                this.distanceAccumulator += distRate * movedDistance;
                int distSpawn = (int) Math.floor(this.distanceAccumulator);
                this.distanceAccumulator -= distSpawn;
                distSpawn = Math.min(distSpawn, previewMode ? 24 : 128);

                for (int i = 0; i < distSpawn; i++)
                {
                    VfxParticle spawned = this.spawnParticle(normEmitterAge, globalScale, siblingEmitters, previewMode);
                    this.triggerSubEmitters(0, spawned, globalScale, siblingEmitters, previewMode);
                }
            }

            /* 3. Bursts */
            this.ensureBurstCapacity(this.def.bursts.size());
            for (int i = 0; i < this.def.bursts.size(); i++)
            {
                VfxEmitterDef.Burst burst = this.def.bursts.get(i);
                int maxCycles = burst.cycleCount <= 0 ? Integer.MAX_VALUE : burst.cycleCount;
                float interval = Math.max(0.01F, burst.repeatInterval);

                while (this.burstCyclesFired[i] < maxCycles)
                {
                    float triggerTime = burst.time + this.burstCyclesFired[i] * interval;
                    if (cycleTime >= triggerTime && triggerTime <= dur + 1e-4F)
                    {
                        this.burstCyclesFired[i]++;
                        if (this.nextFloat() <= burst.probability)
                        {
                            int count = Math.max(0, Math.round(burst.count.evaluate(normEmitterAge, this.nextFloat()) * Math.max(0F, globalEmission)));
                            count = Math.min(count, previewMode ? 64 : 500);
                            for (int c = 0; c < count; c++)
                            {
                                VfxParticle spawned = this.spawnParticle(normEmitterAge, globalScale, siblingEmitters, previewMode);
                                this.triggerSubEmitters(0, spawned, globalScale, siblingEmitters, previewMode);
                            }
                        }
                    }
                    else
                    {
                        break;
                    }
                }
            }
        }

        /* External keyframe Burst impulse */
        if (!this.def.isSubEmitter && emitActive && burstImpulse >= 1F)
        {
            int count = Math.min(previewMode ? 64 : 500, (int) burstImpulse);
            float norm = Math.max(0F, Math.min(1F, (Math.max(0F, activeTime) % dur) / dur));

            for (int i = 0; i < count; i++)
            {
                VfxParticle spawned = this.spawnParticle(norm, globalScale, siblingEmitters, previewMode);
                this.triggerSubEmitters(0, spawned, globalScale, siblingEmitters, previewMode);
            }
        }

        /* Update alive particles */
        Iterator<VfxParticle> it = this.particles.iterator();

        while (it.hasNext())
        {
            VfxParticle p = it.next();
            if (p.pinned)
            {
                continue;
            }
            p.prevX = p.x;
            p.prevY = p.y;
            p.prevZ = p.z;
            p.age += simDt;

            if (p.isDead())
            {
                this.triggerSubEmitters(2, p, globalScale, siblingEmitters, previewMode);
                it.remove();
                continue;
            }

            float nAge = p.normalizedAge();

            /* Gravity */
            float grav = this.def.gravityModifier.evaluate(nAge, p.randForce);
            if (grav != 0F)
            {
                if (this.def.localSpace)
                {
                    /* Transform world -Y into emitter local space */
                    this.tmpVec.set(0F, GRAVITY * grav, 0F);
                    this.tmpInvMatrix.set(this.emitterWorldRotation).invert();
                    this.tmpInvMatrix.transformDirection(this.tmpVec);
                    p.vx += this.tmpVec.x * simDt;
                    p.vy += this.tmpVec.y * simDt;
                    p.vz += this.tmpVec.z * simDt;
                }
                else
                {
                    p.vy += GRAVITY * grav * simDt;
                }
            }

            /* Force over Lifetime */
            if (this.def.forceOverLifetimeEnabled)
            {
                float fx = this.def.forceX.evaluate(nAge, p.randForce);
                float fy = this.def.forceY.evaluate(nAge, p.randForce);
                float fz = this.def.forceZ.evaluate(nAge, p.randForce);
                if (!this.def.localSpace && !this.def.forceInWorldSpace)
                {
                    this.tmpVec.set(fx, fy, fz);
                    this.emitterWorldRotation.transformDirection(this.tmpVec);
                    fx = this.tmpVec.x;
                    fy = this.tmpVec.y;
                    fz = this.tmpVec.z;
                }
                else if (this.def.localSpace && this.def.forceInWorldSpace)
                {
                    this.tmpVec.set(fx, fy, fz);
                    this.tmpInvMatrix.set(this.emitterWorldRotation).invert().transformDirection(this.tmpVec);
                    fx = this.tmpVec.x;
                    fy = this.tmpVec.y;
                    fz = this.tmpVec.z;
                }
                p.vx += fx * simDt;
                p.vy += fy * simDt;
                p.vz += fz * simDt;
            }

            /* External Forces (Force Fields across sibling emitters) */
            if (this.def.externalForcesEnabled && Math.abs(this.def.externalForcesMultiplier) > 1e-5F && siblingEmitters != null && simDt > 0F)
            {
                this.applyExternalForces(p, curWorldPos, siblingEmitters, simDt);
            }

            /* Velocity over Lifetime (direct + orbital/radial offsets) + Inherit Velocity (Current) */
            float extraVx = 0F;
            float extraVy = 0F;
            float extraVz = 0F;
            float speedModifier = 1F;

            if (this.def.inheritVelocityEnabled && this.def.inheritVelocityMode == VfxEmitterDef.InheritVelocityMode.CURRENT && this.currentEmitterSpeed > 1e-5F)
            {
                float inh = this.def.inheritVelocityCurve.evaluate(nAge, p.randVel);
                if (Math.abs(inh) > 1e-5F)
                {
                    this.tmpVec.set(this.emitterVelocity).mul(inh);
                    if (this.def.localSpace)
                    {
                        this.tmpInvMatrix.set(this.emitterWorldRotation).invert().transformDirection(this.tmpVec);
                    }
                    extraVx += this.tmpVec.x;
                    extraVy += this.tmpVec.y;
                    extraVz += this.tmpVec.z;
                }
            }

            if (this.def.velocityOverLifetimeEnabled)
            {
                speedModifier = Math.max(0F, this.def.velocitySpeedModifier.evaluate(nAge, p.randVel));
                float lvX = this.def.velX.evaluate(nAge, p.randVel);
                float lvY = this.def.velY.evaluate(nAge, p.randVel);
                float lvZ = this.def.velZ.evaluate(nAge, p.randVel);

                float ox = this.def.orbitalX.evaluate(nAge, p.randVel);
                float oy = this.def.orbitalY.evaluate(nAge, p.randVel);
                float oz = this.def.orbitalZ.evaluate(nAge, p.randVel);
                float rad = this.def.radialVel.evaluate(nAge, p.randVel);
                this.tmpVec2.set(
                    this.def.orbitalOffsetX.evaluate(nAge, p.randVel),
                    this.def.orbitalOffsetY.evaluate(nAge, p.randVel),
                    this.def.orbitalOffsetZ.evaluate(nAge, p.randVel)
                );
                if (!this.def.localSpace && !this.def.velocityInWorldSpace)
                {
                    this.emitterWorldRotation.transformDirection(this.tmpVec2);
                }
                else if (this.def.localSpace && this.def.velocityInWorldSpace)
                {
                    this.tmpInvMatrix.set(this.emitterWorldRotation).invert().transformDirection(this.tmpVec2);
                }
                if (!this.def.localSpace)
                {
                    this.tmpVec2.add(curWorldPos);
                }
                float rx = p.x - this.tmpVec2.x;
                float ry = p.y - this.tmpVec2.y;
                float rz = p.z - this.tmpVec2.z;

                if (this.def.localSpace != this.def.velocityInWorldSpace)
                {
                    /* Matched space (both local or both world): apply directly in particle space */
                    extraVx += lvX;
                    extraVy += lvY;
                    extraVz += lvZ;
                }
                else if (!this.def.localSpace)
                {
                    /* World particles with local-space velocity curve -> rotate into world */
                    this.tmpVec.set(lvX, lvY, lvZ);
                    this.emitterWorldRotation.transformDirection(this.tmpVec);
                    extraVx += this.tmpVec.x;
                    extraVy += this.tmpVec.y;
                    extraVz += this.tmpVec.z;
                }
                else
                {
                    /* Local particles with world-space velocity curve -> rotate into local */
                    this.tmpVec.set(lvX, lvY, lvZ);
                    this.tmpInvMatrix.set(this.emitterWorldRotation).invert().transformDirection(this.tmpVec);
                    extraVx += this.tmpVec.x;
                    extraVy += this.tmpVec.y;
                    extraVz += this.tmpVec.z;
                }

                if (ox != 0F || oy != 0F || oz != 0F)
                {
                    if (!this.def.localSpace && !this.def.velocityInWorldSpace)
                    {
                        this.tmpVec.set(ox, oy, oz);
                        this.emitterWorldRotation.transformDirection(this.tmpVec);
                        ox = this.tmpVec.x;
                        oy = this.tmpVec.y;
                        oz = this.tmpVec.z;
                    }
                    else if (this.def.localSpace && this.def.velocityInWorldSpace)
                    {
                        this.tmpVec.set(ox, oy, oz);
                        this.tmpInvMatrix.set(this.emitterWorldRotation).invert().transformDirection(this.tmpVec);
                        ox = this.tmpVec.x;
                        oy = this.tmpVec.y;
                        oz = this.tmpVec.z;
                    }

                    extraVx += (oy * rz - oz * ry);
                    extraVy += (oz * rx - ox * rz);
                    extraVz += (ox * ry - oy * rx);
                }

                if (rad != 0F)
                {
                    float len = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);

                    if (len > 1e-5F)
                    {
                        extraVx += (rx / len) * rad;
                        extraVy += (ry / len) * rad;
                        extraVz += (rz / len) * rad;
                    }
                }
            }

            /* Unity Shuriken multi-octave 3D turbulence noise */
            if (this.def.noiseEnabled)
            {
                float strength = this.def.noiseStrength.evaluate(nAge, p.randNoise) * this.def.noisePositionAmount;
                if (strength != 0F)
                {
                    float freq = Math.max(0.05F, this.def.noiseFrequency);
                    float scroll = this.def.noiseScrollSpeed.evaluate(nAge, p.randNoise) * this.emitterAge;
                    float amp = this.def.noiseDamping ? (strength / Math.max(0.25F, freq)) : strength;
                    float[] noise3 = sampleFbmNoise3D(
                        p.x * freq + p.randNoise * 17.3F,
                        p.y * freq + scroll + p.randNoise * 31.7F,
                        p.z * freq + p.randNoise * 47.1F,
                        this.def.noiseOctaves,
                        this.def.noiseOctaveMultiplier,
                        this.def.noiseOctaveScale
                    );
                    extraVx += noise3[0] * amp;
                    extraVy += noise3[1] * amp;
                    extraVz += noise3[2] * amp;
                }
            }

            this.tmpVec.set(p.vx + extraVx, p.vy + extraVy, p.vz + extraVz).mul(speedModifier);
            if (this.def.clampVelocityEnabled && simDt > 0F && speedModifier > 1e-5F)
            {
                this.limitVelocity(p, this.tmpVec, nAge, simDt);
                p.vx = this.tmpVec.x / speedModifier - extraVx;
                p.vy = this.tmpVec.y / speedModifier - extraVy;
                p.vz = this.tmpVec.z / speedModifier - extraVz;
            }

            p.moveX = this.tmpVec.x;
            p.moveY = this.tmpVec.y;
            p.moveZ = this.tmpVec.z;
            p.moveSpeed = this.tmpVec.length();

            p.x += p.moveX * simDt;
            p.y += p.moveY * simDt;
            p.z += p.moveZ * simDt;

            if (this.def.collisionEnabled && simDt > 0F && this.collide(p, rootMatrix.m31(), nAge))
            {
                if (speedModifier > 1e-5F)
                {
                    p.vx = p.moveX / speedModifier - extraVx;
                    p.vy = p.moveY / speedModifier - extraVy;
                    p.vz = p.moveZ / speedModifier - extraVz;
                }
                this.triggerSubEmitters(1, p, globalScale, siblingEmitters, previewMode);
                if (p.isDead())
                {
                    this.triggerSubEmitters(2, p, globalScale, siblingEmitters, previewMode);
                    it.remove();
                    continue;
                }
                nAge = p.normalizedAge();
            }

            /* Size over lifetime & Size by speed */
            float sx = this.def.sizeOverLifetimeEnabled ? this.def.sizeOverLifetime.evaluate(nAge, p.randSize) : 1F;
            float sy = this.def.sizeOverLifetimeEnabled
                ? (this.def.sizeOverLifetime3D ? this.def.sizeOverLifetimeY.evaluate(nAge, p.randSize) : sx)
                : 1F;
            float sz = this.def.sizeOverLifetimeEnabled
                ? (this.def.sizeOverLifetime3D ? this.def.sizeOverLifetimeZ.evaluate(nAge, p.randSize) : sx)
                : 1F;

            if (this.def.sizeBySpeedEnabled)
            {
                float span = Math.max(1e-4F, this.def.sizeBySpeedRangeMax - this.def.sizeBySpeedRangeMin);
                float spN = Math.max(0F, Math.min(1F, (p.moveSpeed - this.def.sizeBySpeedRangeMin) / span));
                float ssx = this.def.sizeBySpeed.evaluate(spN, p.randSize);
                sx *= ssx;
                sy *= this.def.sizeBySpeed3D ? this.def.sizeBySpeedY.evaluate(spN, p.randSize) : ssx;
                sz *= this.def.sizeBySpeed3D ? this.def.sizeBySpeedZ.evaluate(spN, p.randSize) : ssx;
            }

            if (!p.sizeOverridden)
            {
                p.sizeX = p.startSizeX * sx;
                p.sizeY = p.startSizeY * sy;
                p.sizeZ = p.startSizeZ * sz;
            }

            /* Rotation over lifetime & Rotation by speed */
            if (this.def.rotationOverLifetimeEnabled)
            {
                if (this.def.rotationOverLifetime3D)
                {
                    p.rotX += this.def.rotationOverLifetimeX.evaluate(nAge, p.randRot) * p.spinSign * simDt;
                    p.rotY += this.def.rotationOverLifetimeY.evaluate(nAge, p.randRot) * p.spinSign * simDt;
                }
                p.rotZ += this.def.rotationOverLifetimeZ.evaluate(nAge, p.randRot) * p.spinSign * simDt;
            }

            if (this.def.rotationBySpeedEnabled)
            {
                float rSpan = Math.max(1e-4F, this.def.rotationBySpeedRangeMax - this.def.rotationBySpeedRangeMin);
                float spN = Math.max(0F, Math.min(1F, (p.moveSpeed - this.def.rotationBySpeedRangeMin) / rSpan));
                p.rotZ += this.def.rotationBySpeed.evaluate(spN, p.randRot) * p.spinSign * simDt;
            }

            if (!p.colorOverridden)
            {
                this.updateColor(p, tintR, tintG, tintB, tintA, globalIntensity);
            }
            this.updateCustomData(p, nAge);
            this.updateTextureFrame(p);

            /* Trails */
            if (this.def.trailEnabled && p.hasTrail && this.def.trailMode == VfxEmitterDef.TrailMode.PER_PARTICLE)
            {
                this.recordTrailPoint(p);
            }
        }
    }

    private void applyExternalForces(VfxParticle p, Vector3f curWorldPos, List<VfxEmitterInstance> siblingEmitters, float simDt)
    {
        float mult = this.def.externalForcesMultiplier;
        Vector3f pWorld = this.tmpPos.set(p.x, p.y, p.z);
        if (this.def.localSpace)
        {
            this.emitterWorldMatrix.transformPosition(pWorld);
        }

        Vector3f totalAccel = this.tmpVec2.zero();
        float totalDrag = 0F;

        for (int i = 0; i < siblingEmitters.size(); i++)
        {
            VfxEmitterInstance src = siblingEmitters.get(i);
            if (!src.def.enabled || !src.def.forceFieldEnabled)
            {
                continue;
            }
            src.getEmitterWorldMatrix().getTranslation(this.tmpFfPos);
            float dx = pWorld.x - this.tmpFfPos.x;
            float dy = pWorld.y - this.tmpFfPos.y;
            float dz = pWorld.z - this.tmpFfPos.z;
            float distSq = dx * dx + dy * dy + dz * dz;
            float range = Math.max(0.1F, src.def.forceFieldRange);
            if (distSq > range * range)
            {
                continue;
            }

            float dist = (float) Math.sqrt(distSq);
            float falloff = 1F - (dist / range);

            totalAccel.fma(mult * falloff, new Vector3f(
                src.def.forceFieldDirection[0],
                src.def.forceFieldDirection[1],
                src.def.forceFieldDirection[2]
            ));

            if (Math.abs(src.def.forceFieldRadial) > 1e-5F && dist > 1e-4F)
            {
                float rMul = (src.def.forceFieldRadial * mult * falloff) / dist;
                totalAccel.add(dx * rMul, dy * rMul, dz * rMul);
            }

            float horizSq = dx * dx + dz * dz;
            if (Math.abs(src.def.forceFieldVortex) > 1e-5F && horizSq > 1e-6F)
            {
                float horiz = (float) Math.sqrt(horizSq);
                float vMul = (src.def.forceFieldVortex * mult * falloff) / horiz;
                totalAccel.add(-dz * vMul, 0F, dx * vMul);
            }

            totalDrag += Math.max(0F, src.def.forceFieldDrag) * mult * falloff;
        }

        if (totalAccel.lengthSquared() > 1e-8F)
        {
            if (this.def.localSpace)
            {
                this.tmpInvMatrix.set(this.emitterWorldRotation).invert().transformDirection(totalAccel);
            }
            p.vx += totalAccel.x * simDt;
            p.vy += totalAccel.y * simDt;
            p.vz += totalAccel.z * simDt;
        }

        if (totalDrag > 1e-5F)
        {
            float damp = (float) Math.exp(-totalDrag * simDt);
            p.vx *= damp;
            p.vy *= damp;
            p.vz *= damp;
        }
    }

    private void limitVelocity(VfxParticle p, Vector3f velocity, float age, float dt)
    {
        float drag = Math.max(0F, this.def.clampDrag.evaluate(age, p.randVel));
        if (this.def.dragByVelocity) drag *= velocity.length();
        if (this.def.dragBySize) drag *= Math.max(0F, Math.max(p.sizeX, Math.max(p.sizeY, p.sizeZ)));
        velocity.mul((float) Math.exp(-drag * dt));

        float dampen = 1F - (float) Math.pow(1F - clamp01(this.def.clampDampen), dt * 60F);
        if (this.def.clampVelocitySeparateAxes)
        {
            boolean transformSpace = this.def.localSpace == this.def.clampVelocityWorldSpace;
            if (transformSpace)
            {
                if (this.def.localSpace) this.emitterWorldRotation.transformDirection(velocity);
                else this.tmpInvMatrix.set(this.emitterWorldRotation).invert().transformDirection(velocity);
            }
            velocity.set(
                limitAxis(velocity.x, this.def.clampX.evaluate(age, p.randVel), dampen),
                limitAxis(velocity.y, this.def.clampY.evaluate(age, p.randVel), dampen),
                limitAxis(velocity.z, this.def.clampZ.evaluate(age, p.randVel), dampen)
            );
            if (transformSpace)
            {
                if (this.def.localSpace) this.tmpInvMatrix.set(this.emitterWorldRotation).invert().transformDirection(velocity);
                else this.emitterWorldRotation.transformDirection(velocity);
            }
        }
        else
        {
            float limit = Math.max(0F, this.def.clampLimit.evaluate(age, p.randVel));
            float speed = velocity.length();
            if (speed > Math.max(1e-6F, limit))
            {
                velocity.mul(1F - (1F - limit / speed) * dampen);
            }
        }
    }

    private static float limitAxis(float value, float limit, float dampen)
    {
        float excess = Math.max(0F, Math.abs(value) - Math.max(0F, limit));
        return value - Math.copySign(excess * dampen, value);
    }

    private boolean collide(VfxParticle p, float floorY, float age)
    {
        Vector3f from = this.tmpPos.set(p.prevX, p.prevY, p.prevZ);
        Vector3f to = this.tmpVec2.set(p.x, p.y, p.z);
        Vector3f velocity = this.tmpVec.set(p.moveX, p.moveY, p.moveZ);
        float scale = Math.max(Math.abs(this.def.localScale[0]),
            Math.max(Math.abs(this.def.localScale[1]), Math.abs(this.def.localScale[2])));
        float radius = 0.5F * this.def.collisionRadiusScale * scale *
            Math.max(0F, Math.max(p.sizeX, Math.max(p.sizeY, p.sizeZ)));
        if (this.def.localSpace)
        {
            this.emitterWorldMatrix.transformPosition(from);
            this.emitterWorldMatrix.transformPosition(to);
            this.emitterWorldMatrix.transformDirection(velocity);
        }

        VfxWorldCollision.Hit hit = this.worldCollision == null
            ? hitPreviewGround(from, to, floorY + radius)
            : this.worldCollision.sweep(from, to, radius);
        if (hit == null)
        {
            return false;
        }

        float normalSpeed = velocity.dot(hit.normal());
        if (normalSpeed >= 0F)
        {
            return false;
        }
        to.set(hit.position()).fma(0.001F, hit.normal());
        float bounce = clamp01(this.def.collisionBounce.evaluate(age, p.randForce));
        float retention = 1F - clamp01(this.def.collisionDampen.evaluate(age, p.randForce));
        velocity.fma(-(1F + bounce) * normalSpeed, hit.normal()).mul(retention);
        float speed = velocity.length();
        if (speed < this.def.collisionMinSpeed || speed > this.def.collisionMaxSpeed)
        {
            p.age = p.lifetime;
        }
        else
        {
            p.age += p.lifetime * clamp01(this.def.collisionLifetimeLoss.evaluate(age, p.randForce));
        }
        if (this.def.localSpace)
        {
            this.tmpInvMatrix.set(this.emitterWorldMatrix).invert();
            this.tmpInvMatrix.transformPosition(to);
            this.tmpInvMatrix.transformDirection(velocity);
        }
        p.x = to.x;
        p.y = to.y;
        p.z = to.z;
        p.moveX = velocity.x;
        p.moveY = velocity.y;
        p.moveZ = velocity.z;
        p.moveSpeed = velocity.length();
        return true;
    }

    private static VfxWorldCollision.Hit hitPreviewGround(Vector3f from, Vector3f to, float floorY)
    {
        if (to.y >= floorY || to.y >= from.y)
        {
            return null;
        }
        float t = clamp01((from.y - floorY) / (from.y - to.y));
        Vector3f hit = new Vector3f(from).lerp(to, t);
        hit.y = floorY;
        return new VfxWorldCollision.Hit(hit, new Vector3f(0F, 1F, 0F));
    }

    private static float clamp01(float value)
    {
        return Math.max(0F, Math.min(1F, value));
    }

    private void updateColor(VfxParticle p, float tintR, float tintG, float tintB, float tintA, float globalIntensity)
    {
        float nAge = p.normalizedAge();
        /* Color over lifetime * Color by speed * startColor * tint * intensity */
        if (this.def.colorOverLifetimeEnabled)
        {
            this.def.colorOverLifetime.evaluate(nAge, p.randColor, this.tmpRgba);
            p.rgba[0] = p.startRgba[0] * this.tmpRgba[0] * tintR;
            p.rgba[1] = p.startRgba[1] * this.tmpRgba[1] * tintG;
            p.rgba[2] = p.startRgba[2] * this.tmpRgba[2] * tintB;
            p.rgba[3] = p.startRgba[3] * this.tmpRgba[3] * tintA * globalIntensity;
        }
        else
        {
            p.rgba[0] = p.startRgba[0] * tintR;
            p.rgba[1] = p.startRgba[1] * tintG;
            p.rgba[2] = p.startRgba[2] * tintB;
            p.rgba[3] = p.startRgba[3] * tintA * globalIntensity;
        }

        if (this.def.colorBySpeedEnabled)
        {
            float cSpan = Math.max(1e-4F, this.def.colorBySpeedRangeMax - this.def.colorBySpeedRangeMin);
            float cNorm = Math.max(0F, Math.min(1F, (p.moveSpeed - this.def.colorBySpeedRangeMin) / cSpan));
            this.def.colorBySpeedGradient.evaluate(cNorm, p.randColor, this.tmpRgba2);
            p.rgba[0] *= this.tmpRgba2[0];
            p.rgba[1] *= this.tmpRgba2[1];
            p.rgba[2] *= this.tmpRgba2[2];
            p.rgba[3] *= this.tmpRgba2[3];
        }
    }

    private void updateTextureFrame(VfxParticle p)
    {
        if (!this.def.uvAnimEnabled)
        {
            return;
        }

        int columns = this.def.tilesX;
        int frameCount = this.def.uvSingleRow ? columns : columns * this.def.tilesY;
        if (columns * this.def.tilesY <= 1)
        {
            return;
        }

        float frame;
        if (this.def.uvTimeMode == 2)
        {
            frame = p.uvStartFrame * frameCount + p.age * this.def.uvFps;
        }
        else
        {
            float sampleTime = p.normalizedAge();
            if (this.def.uvTimeMode == 1)
            {
                float speedRange = Math.max(1e-4F, this.def.uvSpeedMax - this.def.uvSpeedMin);
                sampleTime = Math.max(0F, Math.min(1F, (p.moveSpeed - this.def.uvSpeedMin) / speedRange));
            }

            float cycles = sampleTime * this.def.uvCycles;
            float cycleProgress = sampleTime >= 1F ? 1F : cycles - (float) Math.floor(cycles);
            float progress = Math.min(Math.nextDown(1F), this.def.uvFrameOverTime.evaluate(cycleProgress, p.randUv));
            frame = (p.uvStartFrame + progress) * frameCount;
        }

        p.uvTileIndex = p.uvRowOffset * (this.def.uvSingleRow ? columns : 0)
            + Math.floorMod((int) Math.floor(frame), frameCount);
    }

    private void recordTrailPoint(VfxParticle p)
    {
        float life = Math.max(0.02F, this.def.trailLifetime.evaluate(p.normalizedAge(), p.randSize));

        while (!p.trail.isEmpty() && (this.emitterAge - p.trail.peekFirst().birthTime) > life)
        {
            p.trail.pollFirst();
        }

        VfxParticle.TrailPoint last = p.trail.peekLast();
        float minDist = Math.max(0.02F, this.def.trailMinVertexDistance);

        if (last == null || distSq(last.x, last.y, last.z, p.x, p.y, p.z) >= minDist * minDist)
        {
            p.trail.addLast(new VfxParticle.TrailPoint(
                p.x, p.y, p.z,
                this.emitterAge,
                p.rgba[0], p.rgba[1], p.rgba[2], p.rgba[3],
                Math.max(0.01F, p.sizeX * 0.5F)
            ));
        }
    }

    private void triggerSubEmitters(int eventType, VfxParticle parentParticle, float globalScale, List<VfxEmitterInstance> siblingEmitters, boolean previewMode)
    {
        if (parentParticle == null || siblingEmitters == null || this.def.subEmitters.isEmpty())
        {
            return;
        }

        Vector3f worldOrigin = this.tmpVec.set(parentParticle.x, parentParticle.y, parentParticle.z);
        if (this.def.localSpace)
        {
            this.emitterWorldMatrix.transformPosition(worldOrigin);
        }

        for (VfxEmitterDef.SubEmitterBinding binding : this.def.subEmitters)
        {
            if (binding.type != eventType || binding.targetEmitterIndex < 0 || binding.targetEmitterIndex >= siblingEmitters.size())
            {
                continue;
            }
            if (this.nextFloat() > binding.probability)
            {
                continue;
            }

            VfxEmitterInstance child = siblingEmitters.get(binding.targetEmitterIndex);
            if (child != null && child != this)
            {
                child.emitSubBurstAtWorld(worldOrigin.x, worldOrigin.y, worldOrigin.z, globalScale, siblingEmitters, previewMode);
            }
        }
    }

    public void emitSubBurstAtWorld(float wx, float wy, float wz, float globalScale, List<VfxEmitterInstance> siblingEmitters, boolean previewMode)
    {
        if (!this.def.enabled || !this.def.emissionEnabled)
        {
            return;
        }

        int count = 1;
        if (!this.def.bursts.isEmpty())
        {
            count = Math.max(1, Math.round(this.def.bursts.get(0).count.evaluate(0F, this.nextFloat())));
        }
        count = Math.min(count, previewMode ? 24 : 64);

        Vector3f localOrigin = this.tmpVec2.set(wx, wy, wz);
        if (this.def.localSpace)
        {
            this.tmpInvMatrix.set(this.emitterWorldMatrix).invert().transformPosition(localOrigin);
        }

        for (int i = 0; i < count; i++)
        {
            VfxParticle p = this.spawnParticle(0F, globalScale, siblingEmitters, previewMode);
            if (p != null)
            {
                p.x = localOrigin.x;
                p.y = localOrigin.y;
                p.z = localOrigin.z;
                p.prevX = p.x;
                p.prevY = p.y;
                p.prevZ = p.z;
            }
        }
    }

    private int effectiveMaxParticles(boolean previewMode)
    {
        boolean isMesh = this.def.renderMode == VfxEmitterDef.RenderMode.MESH;
        int meshCap = (this.def.meshName != null && ((this.def.meshName.endsWith(".obj") || this.def.meshName.contains(".obj|")) || this.def.meshName.endsWith("Torus1.fbx")))
            ? MAX_WORLD_HEAVY_MESH_PARTICLES
            : MAX_WORLD_MESH_PARTICLES;
        int runtimeCap = previewMode
            ? (isMesh ? MAX_PREVIEW_MESH_PARTICLES : MAX_PREVIEW_BILLBOARD_PARTICLES)
            : (isMesh ? meshCap : MAX_WORLD_BILLBOARD_PARTICLES);
        return Math.max(1, Math.min(this.def.maxParticles, runtimeCap));
    }

    private VfxParticle spawnParticle(float normEmitterAge, float globalScale, List<VfxEmitterInstance> siblingEmitters, boolean previewMode)
    {
        if (this.particles.size() >= this.effectiveMaxParticles(previewMode))
        {
            return null;
        }

        if (siblingEmitters != null)
        {
            int total = 0;
            int totalCap = previewMode ? MAX_PREVIEW_EFFECT_TOTAL : MAX_WORLD_EFFECT_TOTAL;
            for (int i = 0; i < siblingEmitters.size(); i++)
            {
                total += siblingEmitters.get(i).particles.size();
            }
            if (total >= totalCap)
            {
                return null;
            }
        }

        VfxParticle p = new VfxParticle();
        float baseLife = Math.max(0.05F, this.def.startLifetime.evaluate(normEmitterAge, this.nextFloat()));
        if (this.def.lifetimeByEmitterSpeedEnabled)
        {
            float lSpan = Math.max(1e-4F, this.def.lifetimeByEmitterSpeedMax - this.def.lifetimeByEmitterSpeedMin);
            float lNorm = Math.max(0F, Math.min(1F, (this.currentEmitterSpeed - this.def.lifetimeByEmitterSpeedMin) / lSpan));
            baseLife = Math.max(0.05F, baseLife * Math.max(0.05F, this.def.lifetimeByEmitterSpeedCurve.evaluate(lNorm, this.nextFloat())));
        }
        p.lifetime = baseLife;
        p.age = 0F;

        float speed = this.def.startSpeed.evaluate(normEmitterAge, this.nextFloat());
        float hierScaleX = (this.def.scalingMode == VfxEmitterDef.ScalingMode.HIERARCHY
            && this.def.renderMode != VfxEmitterDef.RenderMode.MESH
            && Math.abs(this.def.localScale[0]) > 0.05F) ? Math.abs(this.def.localScale[0]) : 1F;
        float hierScaleY = (this.def.scalingMode == VfxEmitterDef.ScalingMode.HIERARCHY
            && this.def.renderMode != VfxEmitterDef.RenderMode.MESH
            && Math.abs(this.def.localScale[1]) > 0.05F) ? Math.abs(this.def.localScale[1]) : 1F;
        float hierScaleZ = (this.def.scalingMode == VfxEmitterDef.ScalingMode.HIERARCHY
            && this.def.renderMode != VfxEmitterDef.RenderMode.MESH
            && Math.abs(this.def.localScale[2]) > 0.05F) ? Math.abs(this.def.localScale[2]) : 1F;
        float sX = this.def.startSize.evaluate(normEmitterAge, this.nextFloat()) * globalScale * hierScaleX;
        float sY = this.def.startSize3D ? (this.def.startSizeY.evaluate(normEmitterAge, this.nextFloat()) * globalScale * hierScaleY) : sX;
        float sZ = this.def.startSize3D ? (this.def.startSizeZ.evaluate(normEmitterAge, this.nextFloat()) * globalScale * hierScaleZ) : sX;

        p.startSizeX = Math.max(0.001F, sX);
        p.startSizeY = Math.max(0.001F, sY);
        p.startSizeZ = Math.max(0.001F, sZ);
        p.sizeX = p.startSizeX;
        p.sizeY = p.startSizeY;
        p.sizeZ = p.startSizeZ;
        p.rotX = this.def.startRotation3D ? this.def.startRotationX.evaluate(normEmitterAge, this.nextFloat()) : 0F;
        p.rotY = this.def.startRotation3D ? this.def.startRotationY.evaluate(normEmitterAge, this.nextFloat()) : 0F;
        p.rotZ = this.def.startRotationZ.evaluate(normEmitterAge, this.nextFloat());

        this.def.startColor.evaluate(normEmitterAge, this.nextFloat(), p.startRgba);
        System.arraycopy(p.startRgba, 0, p.rgba, 0, 4);

        p.randSize = this.nextFloat();
        p.randColor = this.nextFloat();
        p.randVel = this.nextFloat();
        p.randForce = this.nextFloat();
        p.randRot = this.nextFloat();
        p.randNoise = this.nextFloat();
        p.randUv = this.nextFloat();
        p.randCustom1 = this.nextFloat();
        p.spinSign = (this.def.flipRotation > 0F && this.nextFloat() < this.def.flipRotation) ? -1F : 1F;
        p.hasTrail = this.def.trailEnabled && (this.def.trailRatio >= 0.999F || this.nextFloat() <= this.def.trailRatio);
        p.ribbonId = this.def.trailRibbonCount > 1 ? Math.floorMod(p.id, this.def.trailRibbonCount) : 0;
        this.updateCustomData(p, 0F);
        if (!this.def.meshVariants.isEmpty())
        {
            p.meshIndex = this.rng.nextInt(this.def.meshVariants.size() + 1);
        }
        if (this.def.uvAnimEnabled)
        {
            p.uvStartFrame = this.def.uvStartFrame.evaluate(0F, p.randUv);
            p.uvRowOffset = switch (this.def.uvRowMode)
            {
                case 1 -> this.def.uvSingleRow ? this.rng.nextInt(this.def.tilesY) : 0;
                case 2 -> p.meshIndex % this.def.tilesY;
                default -> Math.max(0, Math.min(this.def.tilesY - 1, this.def.uvRowIndex));
            };
        }

        Vector3f spawnLocal = this.tmpPos.set(0F, 0F, 0F);
        Vector3f dirLocal = this.tmpDir.set(0F, 1F, 0F);

        this.sampleShape(spawnLocal, dirLocal);

        if (!this.def.localSpace)
        {
            this.emitterWorldMatrix.transformPosition(spawnLocal);
            this.emitterWorldRotation.transformDirection(dirLocal);
            if (dirLocal.lengthSquared() > 1e-6F) dirLocal.normalize();
        }

        if (this.def.alignToDirection && dirLocal.lengthSquared() > 1e-6F)
        {
            p.shapeRotation = new Quaternionf().rotationTo(0F, 0F, -1F, dirLocal.x, dirLocal.y, dirLocal.z);
        }

        p.x = spawnLocal.x;
        p.y = spawnLocal.y;
        p.z = spawnLocal.z;
        p.prevX = p.x;
        p.prevY = p.y;
        p.prevZ = p.z;

        p.vx = dirLocal.x * speed;
        p.vy = dirLocal.y * speed;
        p.vz = dirLocal.z * speed;

        if (this.def.inheritVelocityEnabled && this.def.inheritVelocityMode == VfxEmitterDef.InheritVelocityMode.INITIAL && this.currentEmitterSpeed > 1e-5F)
        {
            float inh = this.def.inheritVelocityCurve.evaluate(normEmitterAge, p.randVel);
            if (Math.abs(inh) > 1e-5F)
            {
                this.tmpVec.set(this.emitterVelocity).mul(inh);
                if (this.def.localSpace)
                {
                    this.tmpInvMatrix.set(this.emitterWorldRotation).invert().transformDirection(this.tmpVec);
                }
                p.vx += this.tmpVec.x;
                p.vy += this.tmpVec.y;
                p.vz += this.tmpVec.z;
            }
        }

        float initSpeed = (float) Math.sqrt(p.vx * p.vx + p.vy * p.vy + p.vz * p.vz);
        p.moveX = initSpeed > 1e-5F ? p.vx : dirLocal.x * 1e-5F;
        p.moveY = initSpeed > 1e-5F ? p.vy : dirLocal.y * 1e-5F;
        p.moveZ = initSpeed > 1e-5F ? p.vz : dirLocal.z * 1e-5F;
        p.moveSpeed = initSpeed;

        this.updateTextureFrame(p);
        this.particles.add(p);
        return p;
    }

    private void sampleShape(Vector3f outPos, Vector3f outDir)
    {
        if (!this.def.shapeEnabled)
        {
            outPos.set(0F, 0F, 0F);
            outDir.set(0F, 0F, -1F);
            return;
        }

        float arcRad = (float) Math.toRadians(Math.max(1F, Math.min(360F, this.def.shapeArcDeg)));
        float thickness = Math.max(0F, Math.min(1F, this.def.shapeRadiusThickness));
        float rInner = 1F - thickness;

        switch (this.def.shapeType)
        {
            case POINT:
                outPos.set(0F, 0F, 0F);
                outDir.set(0F, 0F, -1F);
                break;

            case CIRCLE:
            {
                float theta = this.nextFloat() * arcRad;
                float r = this.def.shapeRadius * (float) Math.sqrt(rInner * rInner + (1F - rInner * rInner) * this.nextFloat());
                float x = (float) Math.cos(theta) * r;
                float z = (float) Math.sin(theta) * r;
                outPos.set(x, 0F, z);
                outDir.set(x, 0F, z);
                if (outDir.lengthSquared() < 1e-6F) outDir.set(0F, 1F, 0F);
                else outDir.normalize();
                break;
            }

            case HEMISPHERE:
            case SPHERE:
            {
                float u = this.nextFloat();
                float v = this.nextFloat();
                float theta = u * TWO_PI;
                float cosPhi = this.def.shapeType == VfxEmitterDef.ShapeType.HEMISPHERE ? v : (2F * v - 1F);
                float sinPhi = (float) Math.sqrt(Math.max(0F, 1F - cosPhi * cosPhi));
                float rFrac = (float) Math.cbrt(rInner * rInner * rInner + (1F - rInner * rInner * rInner) * this.nextFloat());
                float r = this.def.shapeRadius * rFrac;

                float x = r * sinPhi * (float) Math.cos(theta);
                float y = r * cosPhi;
                float z = r * sinPhi * (float) Math.sin(theta);

                outPos.set(x, y, z);
                outDir.set(x, y, z);
                if (outDir.lengthSquared() < 1e-6F) outDir.set(0F, 1F, 0F);
                else outDir.normalize();
                break;
            }

            case BOX:
            {
                float x = this.nextFloat() - 0.5F;
                float y = this.nextFloat() - 0.5F;
                float z = this.nextFloat() - 0.5F;
                outPos.set(x, y, z);
                outDir.set(0F, 0F, -1F);
                break;
            }

            case CONE:
            {
                float theta = this.nextFloat() * arcRad;
                float r = this.def.shapeRadius * (float) Math.sqrt(rInner * rInner + (1F - rInner * rInner) * this.nextFloat());
                float halfAngle = (float) Math.toRadians(Math.max(0F, Math.min(89F, this.def.shapeAngleDeg)));
                float tanA = (float) Math.tan(halfAngle);
                float dirRadial = (r / Math.max(1e-4F, this.def.shapeRadius)) * tanA;
                float height = this.def.coneVolume ? this.nextFloat() * Math.max(0F, this.def.shapeLength) : 0F;
                float radialDistance = r + height * dirRadial;
                outPos.set((float) Math.cos(theta) * radialDistance, height, (float) Math.sin(theta) * radialDistance);
                outDir.set((float) Math.cos(theta) * dirRadial, 1F, (float) Math.sin(theta) * dirRadial).normalize();
                break;
            }

            case DONUT:
            {
                float ringTheta = this.nextFloat() * arcRad;
                float tubePhi = this.nextFloat() * TWO_PI;
                float tubeR = Math.max(0.01F, this.def.donutRadius) * (rInner + thickness * this.nextFloat());
                float ringR = this.def.shapeRadius + tubeR * (float) Math.cos(tubePhi);
                outPos.set(
                    ringR * (float) Math.cos(ringTheta),
                    tubeR * (float) Math.sin(tubePhi),
                    ringR * (float) Math.sin(ringTheta)
                );
                outDir.set(
                    (float) (Math.cos(ringTheta) * Math.cos(tubePhi)),
                    (float) Math.sin(tubePhi),
                    (float) (Math.sin(ringTheta) * Math.cos(tubePhi))
                ).normalize();
                break;
            }

            case EDGE:
            {
                float x = (this.nextFloat() * 2F - 1F) * this.def.shapeRadius;
                outPos.set(x, 0F, 0F);
                outDir.set(0F, 1F, 0F);
                break;
            }
        }

        // These shapes are sampled around +Y above. Unity authors them around +Z (converted to -Z).
        switch (this.def.shapeType)
        {
            case CIRCLE, HEMISPHERE, SPHERE, CONE, DONUT ->
            {
                outPos.set(outPos.x, outPos.z, -outPos.y);
                outDir.set(outDir.x, outDir.z, -outDir.y);
            }
            default -> {}
        }
        outPos.mul(this.def.shapeScale[0], this.def.shapeScale[1], this.def.shapeScale[2]);
        if (this.def.scalingMode == VfxEmitterDef.ScalingMode.SHAPE)
        {
            outPos.mul(this.def.localScale[0], this.def.localScale[1], this.def.localScale[2]);
        }

        if (this.def.shapeRotDeg[0] != 0F || this.def.shapeRotDeg[1] != 0F || this.def.shapeRotDeg[2] != 0F)
        {
            this.tmpQuat.identity().rotateYXZ(
                (float) Math.toRadians(this.def.shapeRotDeg[1]),
                (float) Math.toRadians(this.def.shapeRotDeg[0]),
                (float) Math.toRadians(this.def.shapeRotDeg[2])
            );
            this.tmpQuat.transform(outPos);
            this.tmpQuat.transform(outDir);
        }

        outPos.add(this.def.shapePos[0], this.def.shapePos[1], this.def.shapePos[2]);

        if (this.def.randomPositionAmount > 0F)
        {
            float azimuth = this.nextFloat() * TWO_PI;
            float y = this.nextFloat() * 2F - 1F;
            float radius = this.def.randomPositionAmount;
            float planarRadius = radius * (float) Math.sqrt(Math.max(0F, 1F - y * y));
            outPos.add(planarRadius * (float) Math.cos(azimuth), radius * y, planarRadius * (float) Math.sin(azimuth));
        }

        if (this.def.sphericalDirectionAmount > 0F && outPos.lengthSquared() > 1e-6F)
        {
            this.tmpVec.set(outPos).normalize();
            outDir.lerp(this.tmpVec, Math.min(1F, this.def.sphericalDirectionAmount)).normalize();
        }

        if (this.def.randomDirectionAmount > 0F)
        {
            this.tmpVec.set(
                this.nextFloat() * 2F - 1F,
                this.nextFloat() * 2F - 1F,
                this.nextFloat() * 2F - 1F
            );
            if (this.tmpVec.lengthSquared() > 1e-6F)
            {
                this.tmpVec.normalize();
                outDir.lerp(this.tmpVec, Math.min(1F, this.def.randomDirectionAmount)).normalize();
            }
        }
    }

    public float getEmitterAge()
    {
        return this.emitterAge;
    }

    public Matrix4f getEmitterWorldMatrix()
    {
        return this.emitterWorldMatrix;
    }

    private float nextFloat()
    {
        return (float) this.rng.nextDouble();
    }

    private void updateCustomData(VfxParticle p, float nAge)
    {
        if (!this.def.customDataEnabled || this.def.customDataMode0 != 1)
        {
            return;
        }
        p.custom1X = this.def.customDataX.evaluate(nAge, p.randCustom1);
        p.custom1Y = this.def.customDataY.evaluate(nAge, p.randCustom1);
        p.custom1Z = this.def.customDataZ.evaluate(nAge, p.randCustom1);
        p.custom1W = this.def.customDataW.evaluate(nAge, p.randCustom1);
    }

    private float[] noiseScratch = new float[3];

    private float[] sampleFbmNoise3D(float x, float y, float z, int octaves, float octMult, float octScale)
    {
        float sumX = 0F, sumY = 0F, sumZ = 0F;
        float amp = 1F;
        float freq = 1F;
        float norm = 0F;
        for (int o = 0; o < octaves; o++)
        {
            sumX += valueNoise3D(x * freq + o * 19.1F, y * freq, z * freq) * amp;
            sumY += valueNoise3D(x * freq, y * freq + o * 37.3F, z * freq + 11.7F) * amp;
            sumZ += valueNoise3D(x * freq + 23.9F, y * freq, z * freq + o * 53.7F) * amp;
            norm += amp;
            amp *= octMult;
            freq *= octScale;
        }
        float inv = norm > 1e-5F ? (1F / norm) : 1F;
        this.noiseScratch[0] = sumX * inv;
        this.noiseScratch[1] = sumY * inv;
        this.noiseScratch[2] = sumZ * inv;
        return this.noiseScratch;
    }

    private static float valueNoise3D(float x, float y, float z)
    {
        int ix = (int) Math.floor(x);
        int iy = (int) Math.floor(y);
        int iz = (int) Math.floor(z);
        float fx = x - ix;
        float fy = y - iy;
        float fz = z - iz;
        float ux = fx * fx * fx * (fx * (fx * 6F - 15F) + 10F);
        float uy = fy * fy * fy * (fy * (fy * 6F - 15F) + 10F);
        float uz = fz * fz * fz * (fz * (fz * 6F - 15F) + 10F);

        float n000 = hash3(ix, iy, iz);
        float n100 = hash3(ix + 1, iy, iz);
        float n010 = hash3(ix, iy + 1, iz);
        float n110 = hash3(ix + 1, iy + 1, iz);
        float n001 = hash3(ix, iy, iz + 1);
        float n101 = hash3(ix + 1, iy, iz + 1);
        float n011 = hash3(ix, iy + 1, iz + 1);
        float n111 = hash3(ix + 1, iy + 1, iz + 1);

        float x00 = n000 + (n100 - n000) * ux;
        float x10 = n010 + (n110 - n010) * ux;
        float x01 = n001 + (n101 - n001) * ux;
        float x11 = n011 + (n111 - n011) * ux;
        float y0 = x00 + (x10 - x00) * uy;
        float y1 = x01 + (x11 - x01) * uy;
        return (y0 + (y1 - y0) * uz) * 2F - 1F;
    }

    private static float hash3(int x, int y, int z)
    {
        int h = x * 374761393 + y * 668265263 + z * 1274126177;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= (h >>> 16);
        return (h & 0xFFFF) / 65535.0F;
    }

    private static float distSq(float ax, float ay, float az, float bx, float by, float bz)
    {
        float dx = ax - bx;
        float dy = ay - by;
        float dz = az - bz;
        return dx * dx + dy * dy + dz * dz;
    }
}
