package com.bbsvfx.vfx.sim;

import com.bbsvfx.vfx.PowersFXClip;
import com.bbsvfx.vfx.VfxForm;
import com.bbsvfx.vfx.model.VfxEffectDef;
import com.bbsvfx.vfx.model.VfxEmitterDef;
import mchorse.bbs_mod.film.replays.FormProperties;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.film.replays.tracks.TrackId;
import mchorse.bbs_mod.forms.FormUtils;
import mchorse.bbs_mod.settings.values.base.BaseValueBasic;
import mchorse.bbs_mod.utils.colors.Color;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic simulation instance for a single active {@link PowersFXClip}.
 *
 * <p>Supports forward playback, pause, backward timeline scrubbing (seek from {@code t=0}),
 * and sub-tick video export interpolation.</p>
 */
public final class VfxEffectInstance
{
    private static final int STEPS_PER_TICK = 3;
    private static final float FIXED_STEP = 1F / (20F * STEPS_PER_TICK);
    private static final int MAX_SEEK_STEPS = 3600;

    public final VfxEffectDef def;
    public final List<VfxEmitterInstance> emitters = new ArrayList<>();

    private final long clipSeed;
    private int simulatedSteps = -1;
    private float lastLocalTick;
    private double lastX, lastY, lastZ;
    private float lastYaw;
    private float lastBurstValue = 0F;
    private float previewElapsedSec = 0F;
    private boolean previewInitialized = false;

    private final Matrix4f rootMatrix = new Matrix4f();
    private final Matrix4f lastReplayMatrix = new Matrix4f();
    private final Matrix4f interpReplayMatrix = new Matrix4f();
    private final Vector3f tmpPosA = new Vector3f();
    private final Vector3f tmpPosB = new Vector3f();
    private final Vector3f tmpScaleA = new Vector3f();
    private final Vector3f tmpScaleB = new Vector3f();
    private final Quaternionf tmpRotA = new Quaternionf();
    private final Quaternionf tmpRotB = new Quaternionf();
    private float clipTintR = 1F;
    private float clipTintG = 1F;
    private float clipTintB = 1F;
    private float clipTintA = 1F;

    public VfxEffectInstance(VfxEffectDef def, long clipSeed)
    {
        this.def = def;
        this.clipSeed = clipSeed;

        for (VfxEmitterDef emitterDef : def.emitters)
        {
            this.emitters.add(new VfxEmitterInstance(emitterDef, clipSeed));
        }
    }

    public void setWorldCollision(VfxWorldCollision collision)
    {
        for (VfxEmitterInstance emitter : this.emitters)
        {
            emitter.worldCollision = collision;
        }
    }

    public void reset()
    {
        this.simulatedSteps = -1;
        this.lastBurstValue = 0F;
        this.previewElapsedSec = 0F;
        this.previewInitialized = false;
        this.clipTintR = 1F;
        this.clipTintG = 1F;
        this.clipTintB = 1F;
        this.clipTintA = 1F;

        for (VfxEmitterInstance emitter : this.emitters)
        {
            emitter.reset(this.clipSeed);
        }
    }

    /**
     * Advances a standalone UI preview simulation by {@code dtSec} with default multipliers
     * and automatically replays one-shot effects once all particles expire.
     */
    public void stepPreview(float dtSec)
    {
        this.rootMatrix.identity();

        if (!this.previewInitialized)
        {
            this.previewInitialized = true;
            for (VfxEmitterInstance emitter : this.emitters)
            {
                emitter.prewarm(this.rootMatrix, 1F, this.clipSeed, true);
            }
        }

        float clampedDt = Math.max(0F, Math.min(0.12F, dtSec));
        if (clampedDt <= 0F)
        {
            return;
        }

        int subSteps = Math.max(1, (int) Math.ceil(clampedDt / FIXED_STEP));
        float stepDt = clampedDt / subSteps;

        for (int s = 0; s < subSteps; s++)
        {
            for (VfxEmitterInstance emitter : this.emitters)
            {
                emitter.step(stepDt, this.rootMatrix, true, 1F, 1F, 1F, 1F, 1F, 1F, 1F, 0F, this.emitters, true);
            }
        }

        this.previewElapsedSec += clampedDt;

        boolean anyLooping = false;
        boolean anyAlive = false;
        float maxDuration = 0.8F;

        for (VfxEmitterInstance emitter : this.emitters)
        {
            if (emitter.def.looping)
            {
                anyLooping = true;
            }
            if (!emitter.particles.isEmpty())
            {
                anyAlive = true;
            }
            maxDuration = Math.max(maxDuration, emitter.def.duration);
        }

        if ((!anyLooping && !anyAlive && this.previewElapsedSec >= maxDuration) || this.previewElapsedSec > maxDuration + 4.0F && !anyLooping)
        {
            this.reset();
        }
    }

    /**
     * Advances the simulation anchored at an arbitrary world/root transform (used by {@code VfxForm}
     * and the standalone VFX Editor viewport) with custom multipliers and optional solo-emitter isolation.
     */
    public void stepWithTransform(
        float dtSec,
        Matrix4f worldTransform,
        boolean emitting,
        float scale,
        float speed,
        float intensity,
        float emission,
        float tintR, float tintG, float tintB, float tintA,
        int soloEmitterIndex,
        boolean loopAutoRestart,
        boolean previewMode
    )
    {
        if (worldTransform != null)
        {
            this.rootMatrix.set(worldTransform);
        }
        else
        {
            this.rootMatrix.identity();
        }
        this.clipTintR = tintR;
        this.clipTintG = tintG;
        this.clipTintB = tintB;
        this.clipTintA = tintA;

        if (!this.previewInitialized)
        {
            this.previewInitialized = true;
            for (int i = 0; i < this.emitters.size(); i++)
            {
                if (soloEmitterIndex >= 0 && soloEmitterIndex != i) continue;
                this.emitters.get(i).prewarm(this.rootMatrix, Math.max(0.01F, scale), this.clipSeed, previewMode);
            }
        }

        float clampedDt = Math.max(0F, Math.min(0.12F, dtSec)) * Math.max(0F, speed);
        if (clampedDt <= 0F)
        {
            for (int i = 0; i < this.emitters.size(); i++)
            {
                VfxEmitterInstance emitter = this.emitters.get(i);
                if (soloEmitterIndex >= 0 && soloEmitterIndex != i)
                {
                    emitter.particles.clear();
                    continue;
                }
                emitter.step(
                    0F, this.rootMatrix, false,
                    Math.max(0.01F, scale), Math.max(0F, intensity), Math.max(0F, emission),
                    tintR, tintG, tintB, tintA, 0F, this.emitters, previewMode
                );
            }
            return;
        }

        int subSteps = Math.max(1, (int) Math.ceil(clampedDt / FIXED_STEP));
        float stepDt = clampedDt / subSteps;

        for (int s = 0; s < subSteps; s++)
        {
            for (int i = 0; i < this.emitters.size(); i++)
            {
                VfxEmitterInstance emitter = this.emitters.get(i);
                if (soloEmitterIndex >= 0 && soloEmitterIndex != i)
                {
                    emitter.particles.clear();
                    continue;
                }
                emitter.step(
                    stepDt, this.rootMatrix, emitting,
                    Math.max(0.01F, scale), Math.max(0F, intensity), Math.max(0F, emission),
                    tintR, tintG, tintB, tintA, 0F, this.emitters, previewMode
                );
            }
        }

        this.previewElapsedSec += clampedDt;
        if (loopAutoRestart)
        {
            boolean anyLooping = false;
            boolean anyAlive = false;
            float maxDuration = 0.8F;
            for (int i = 0; i < this.emitters.size(); i++)
            {
                if (soloEmitterIndex >= 0 && soloEmitterIndex != i) continue;
                VfxEmitterInstance em = this.emitters.get(i);
                if (em.def.looping) anyLooping = true;
                if (!em.particles.isEmpty()) anyAlive = true;
                maxDuration = Math.max(maxDuration, em.def.duration);
            }
            if ((!anyLooping && !anyAlive && this.previewElapsedSec >= maxDuration)
                || (this.previewElapsedSec > maxDuration + 4.0F && !anyLooping))
            {
                this.reset();
            }
        }
    }

    public float getPreviewElapsedSec()
    {
        return this.previewElapsedSec;
    }

    /**
     * Advances or seeks the simulation to {@code localTick} (relative to {@code clip.tick}).
     */
    public void syncTo(PowersFXClip clip, float localTick, double worldX, double worldY, double worldZ, float bodyYawDeg)
    {
        int targetStep = (int) Math.floor(Math.max(0F, localTick) * STEPS_PER_TICK + 1e-5F);
        if (this.simulatedSteps < 0 || targetStep < this.simulatedSteps)
        {
            this.reset();
            this.lastLocalTick = 0F;
            this.lastX = worldX;
            this.lastY = worldY;
            this.lastZ = worldZ;
            this.lastYaw = bodyYawDeg;
            this.buildRootMatrix(clip, 0F, worldX, worldY, worldZ, bodyYawDeg, this.rootMatrix);

            float scale = evalFloat(clip.scale, 0F, 1F);
            for (VfxEmitterInstance emitter : this.emitters)
            {
                PowersFXClip.EmitterTrackGroup group = clip.getOrCreateEmitterGroup(emitter.def.name);
                if (evalBool(clip.fxEnabled, 0F, true) && evalBool(group.active, 0F, true))
                {
                    emitter.prewarm(this.rootMatrix, scale * evalFloat(group.scale, 0F, 1F), this.clipSeed);
                }
            }
            // Initialize authored time-zero bursts without aging the particles.
            this.stepSingle(0F, clip, 0F, worldX, worldY, worldZ, bodyYawDeg, true);
            this.simulatedSteps = 0;
        }

        int remaining = targetStep - this.simulatedSteps;
        // Bound work for unusually long seeks while keeping normal playback on the fixed grid.
        int stride = Math.max(1, (int) Math.ceil(remaining / (double) MAX_SEEK_STEPS));
        while (this.simulatedSteps < targetStep)
        {
            int delta = Math.min(stride, targetStep - this.simulatedSteps);
            this.simulatedSteps += delta;
            float tick = this.simulatedSteps / (float) STEPS_PER_TICK;
            double progress = localTick > this.lastLocalTick
                ? Math.max(0D, Math.min(1D, (tick - this.lastLocalTick) / (localTick - this.lastLocalTick)))
                : 1D;
            float yawDelta = (float) Math.IEEEremainder(bodyYawDeg - this.lastYaw, 360D);
            this.stepSingle(FIXED_STEP * delta, clip, tick,
                this.lastX + (worldX - this.lastX) * progress,
                this.lastY + (worldY - this.lastY) * progress,
                this.lastZ + (worldZ - this.lastZ) * progress,
                this.lastYaw + yawDelta * (float) progress, false);
        }

        // Refresh local-space transforms and live tint edits at the exact displayed frame.
        this.stepSingle(0F, clip, localTick, worldX, worldY, worldZ, bodyYawDeg, false);
        this.lastLocalTick = localTick;
        this.lastX = worldX;
        this.lastY = worldY;
        this.lastZ = worldZ;
        this.lastYaw = bodyYawDeg;
    }

    /**
     * Advances or seeks the simulation deterministically to {@code localTick} for a {@link VfxForm}
     * inside a BBS {@link Replay} (supporting play, pause, backward/forward scrubbing, keyframed
     * global tracks, and keyframed per-emitter overrides).
     */
    public void syncToReplay(Replay replay, VfxForm form, float localTick, Matrix4f worldMat, String formPath)
    {
        this.syncToReplay(replay == null ? null : replay.properties, form, localTick, worldMat, formPath);
    }

    public void syncToReplay(FormProperties properties, VfxForm form, float localTick, Matrix4f worldMat, String formPath)
    {
        Matrix4f targetMat = worldMat != null ? worldMat : new Matrix4f();
        float clampedTick = Math.max(0F, localTick);
        int targetStep = (int) Math.floor(clampedTick * STEPS_PER_TICK + 1e-5F);

        if (this.simulatedSteps < 0 || targetStep < this.simulatedSteps)
        {
            this.reset();
            this.lastLocalTick = 0F;
            this.lastReplayMatrix.set(targetMat);
            this.rootMatrix.set(targetMat);

            float scale0 = Math.max(0.01F, evalReplayFloat(properties, formPath, "scale", 0F, form.scale.get()));
            boolean playing0 = evalReplayBool(properties, formPath, "playing", 0F, form.playing.get());
            for (VfxEmitterInstance emitter : this.emitters)
            {
                VfxForm.EmitterControls ctrl = form.getEmitterControls(emitter.def.name);
                boolean emActive = playing0 && (ctrl == null || evalReplayBool(properties, formPath, ctrl.active.getId(), 0F, ctrl.active.get()));
                float emScale = ctrl == null ? 1F : Math.max(0.01F, evalReplayFloat(properties, formPath, ctrl.scale.getId(), 0F, ctrl.scale.get()));
                if (emActive)
                {
                    emitter.prewarm(this.rootMatrix, scale0 * emScale, this.clipSeed);
                }
            }
            this.stepSingleReplay(0F, properties, form, 0F, targetMat, formPath, true);
            this.simulatedSteps = 0;
        }

        int remaining = targetStep - this.simulatedSteps;
        int stride = Math.max(1, (int) Math.ceil(remaining / (double) MAX_SEEK_STEPS));
        while (this.simulatedSteps < targetStep)
        {
            int delta = Math.min(stride, targetStep - this.simulatedSteps);
            this.simulatedSteps += delta;
            float tick = this.simulatedSteps / (float) STEPS_PER_TICK;
            float progress = clampedTick > this.lastLocalTick
                ? Math.max(0F, Math.min(1F, (tick - this.lastLocalTick) / (clampedTick - this.lastLocalTick)))
                : 1F;
            interpolateMatrix(this.lastReplayMatrix, targetMat, progress, this.interpReplayMatrix);
            this.stepSingleReplay(FIXED_STEP * delta, properties, form, tick, this.interpReplayMatrix, formPath, false);
        }

        this.stepSingleReplay(0F, properties, form, clampedTick, targetMat, formPath, false);
        this.lastLocalTick = clampedTick;
        this.lastReplayMatrix.set(targetMat);
    }

    /**
     * Free-running simulation step driven directly by a {@link VfxForm} (used by Model Blocks
     * and UI Form Editor previews where no film timeline controls playback).
     */
    public void stepWithForm(float dtSec, Matrix4f worldTransform, boolean emitting, VfxForm form, boolean previewMode)
    {
        if (worldTransform != null)
        {
            this.rootMatrix.set(worldTransform);
        }
        else
        {
            this.rootMatrix.identity();
        }

        float scale = Math.max(0.01F, form.scale.get());
        float speed = Math.max(0F, form.speed.get());
        float intensity = Math.max(0F, form.intensity.get());
        float emission = Math.max(0F, form.emission.get());
        Color tint = form.tint.get();
        this.clipTintR = tint.r;
        this.clipTintG = tint.g;
        this.clipTintB = tint.b;
        this.clipTintA = tint.a;

        if (!this.previewInitialized)
        {
            this.previewInitialized = true;
            for (VfxEmitterInstance emitter : this.emitters)
            {
                VfxForm.EmitterControls ctrl = form.getEmitterControls(emitter.def.name);
                float emScale = ctrl == null ? 1F : Math.max(0.01F, ctrl.scale.get());
                if (ctrl == null || ctrl.active.get())
                {
                    emitter.prewarm(this.rootMatrix, scale * emScale, this.clipSeed, previewMode);
                }
            }
        }

        float curBurst = form.burst.get();
        float burstImpulse = (curBurst > this.lastBurstValue && curBurst >= 1F) ? curBurst : 0F;
        this.lastBurstValue = curBurst;

        float clampedDt = Math.max(0F, Math.min(0.12F, dtSec)) * speed;
        if (clampedDt <= 0F)
        {
            for (VfxEmitterInstance emitter : this.emitters)
            {
                VfxForm.EmitterControls ctrl = form.getEmitterControls(emitter.def.name);
                boolean emActive = emitting && (ctrl == null || ctrl.active.get());
                float emRate = ctrl == null ? 1F : Math.max(0F, ctrl.rate.get());
                float emScale = ctrl == null ? 1F : Math.max(0.01F, ctrl.scale.get());
                emitter.step(
                    0F, this.rootMatrix, emActive && burstImpulse > 0F,
                    scale * emScale, intensity, emission * emRate,
                    tint.r, tint.g, tint.b, tint.a, burstImpulse, this.emitters, previewMode
                );
            }
            return;
        }

        int subSteps = Math.max(1, (int) Math.ceil(clampedDt / FIXED_STEP));
        float stepDt = clampedDt / subSteps;

        for (int s = 0; s < subSteps; s++)
        {
            float stepBurst = s == 0 ? burstImpulse : 0F;
            for (VfxEmitterInstance emitter : this.emitters)
            {
                VfxForm.EmitterControls ctrl = form.getEmitterControls(emitter.def.name);
                boolean emActive = emitting && (ctrl == null || ctrl.active.get());
                float emRate = ctrl == null ? 1F : Math.max(0F, ctrl.rate.get());
                float emScale = ctrl == null ? 1F : Math.max(0.01F, ctrl.scale.get());
                float emSpeed = ctrl == null ? 1F : Math.max(0F, ctrl.speed.get());
                emitter.step(
                    stepDt * emSpeed, this.rootMatrix, emActive,
                    scale * emScale, intensity, emission * emRate,
                    tint.r, tint.g, tint.b, tint.a, stepBurst, this.emitters, previewMode
                );
            }
        }

        this.previewElapsedSec += clampedDt;
        boolean anyLooping = false;
        boolean anyAlive = false;
        float maxDuration = 0.8F;
        for (VfxEmitterInstance emitter : this.emitters)
        {
            if (emitter.def.looping) anyLooping = true;
            if (!emitter.particles.isEmpty()) anyAlive = true;
            maxDuration = Math.max(maxDuration, emitter.def.duration);
        }
        if ((!anyLooping && !anyAlive && this.previewElapsedSec >= maxDuration)
            || (this.previewElapsedSec > maxDuration + 4.0F && !anyLooping))
        {
            this.reset();
        }
    }

    private void stepSingleReplay(float dt, FormProperties properties, VfxForm form, float localTick, Matrix4f mat, String formPath, boolean startFrame)
    {
        this.rootMatrix.set(mat);

        boolean enabled = evalReplayBool(properties, formPath, "playing", localTick, form.playing.get());
        float scale = Math.max(0.01F, evalReplayFloat(properties, formPath, "scale", localTick, form.scale.get()));
        float speed = Math.max(0F, evalReplayFloat(properties, formPath, "speed", localTick, form.speed.get()));
        float intensity = Math.max(0F, evalReplayFloat(properties, formPath, "intensity", localTick, form.intensity.get()));
        float emission = Math.max(0F, evalReplayFloat(properties, formPath, "emission", localTick, form.emission.get()));
        Color tint = evalReplayColor(properties, formPath, "tint", localTick, form.tint.get());

        this.clipTintR = tint.r;
        this.clipTintG = tint.g;
        this.clipTintB = tint.b;
        this.clipTintA = tint.a;

        float curBurst = evalReplayFloat(properties, formPath, "burst", localTick, form.burst.get());
        float burstImpulse = (curBurst > this.lastBurstValue && curBurst >= 1F) ? curBurst : 0F;
        if (dt > 0F || startFrame)
        {
            this.lastBurstValue = curBurst;
        }

        float effectiveDt = dt * speed;

        for (VfxEmitterInstance emitter : this.emitters)
        {
            VfxForm.EmitterControls ctrl = form.getEmitterControls(emitter.def.name);
            boolean emActive = enabled && (ctrl == null || evalReplayBool(properties, formPath, ctrl.active.getId(), localTick, ctrl.active.get()));
            float emRate = ctrl == null ? 1F : Math.max(0F, evalReplayFloat(properties, formPath, ctrl.rate.getId(), localTick, ctrl.rate.get()));
            float emScale = ctrl == null ? 1F : Math.max(0.01F, evalReplayFloat(properties, formPath, ctrl.scale.getId(), localTick, ctrl.scale.get()));
            float emSpeed = ctrl == null ? 1F : Math.max(0F, evalReplayFloat(properties, formPath, ctrl.speed.getId(), localTick, ctrl.speed.get()));

            float emitterDt = effectiveDt * emSpeed;
            boolean emitting = emActive && (emitterDt > 0F || startFrame);
            emitter.step(
                emitterDt, this.rootMatrix, emitting,
                scale * emScale, intensity, emission * emRate,
                tint.r, tint.g, tint.b, tint.a, burstImpulse, this.emitters
            );
        }
    }

    private void interpolateMatrix(Matrix4f a, Matrix4f b, float t, Matrix4f out)
    {
        if (t <= 0F)
        {
            out.set(a);
            return;
        }
        if (t >= 1F)
        {
            out.set(b);
            return;
        }
        a.getTranslation(this.tmpPosA).lerp(b.getTranslation(this.tmpPosB), t);
        a.getScale(this.tmpScaleA).lerp(b.getScale(this.tmpScaleB), t);
        a.getNormalizedRotation(this.tmpRotA).slerp(b.getNormalizedRotation(this.tmpRotB), t);
        out.translationRotateScale(this.tmpPosA, this.tmpRotA, this.tmpScaleA);
    }

    public static String resolveFormPath(VfxForm form)
    {
        if (form == null || form.getParent() == null)
        {
            return "";
        }
        String propPath = FormUtils.getPropertyPath(form.playing);
        TrackId parsed = TrackId.parse(propPath);
        return parsed == null ? "" : parsed.formPath();
    }

    @SuppressWarnings("unchecked")
    private static float evalReplayFloat(FormProperties properties, String formPath, String propId, float tick, float fallback)
    {
        if (properties != null)
        {
            KeyframeChannel<?> ch = properties.get(TrackId.property(formPath, propId));
            if (ch != null && !ch.isEmpty())
            {
                Object v = ((KeyframeChannel<Object>) ch).interpolate(tick, fallback);
                if (v instanceof Number n) return n.floatValue();
            }
        }
        return fallback;
    }

    @SuppressWarnings("unchecked")
    private static boolean evalReplayBool(FormProperties properties, String formPath, String propId, float tick, boolean fallback)
    {
        if (properties != null)
        {
            KeyframeChannel<?> ch = properties.get(TrackId.property(formPath, propId));
            if (ch != null && !ch.isEmpty())
            {
                Object v = ((KeyframeChannel<Object>) ch).interpolate(tick, fallback);
                if (v instanceof Boolean b) return b;
            }
        }
        return fallback;
    }

    @SuppressWarnings("unchecked")
    private static Color evalReplayColor(FormProperties properties, String formPath, String propId, float tick, Color fallback)
    {
        if (properties != null)
        {
            KeyframeChannel<?> ch = properties.get(TrackId.property(formPath, propId));
            if (ch != null && !ch.isEmpty())
            {
                Object v = ((KeyframeChannel<Object>) ch).interpolate(tick, fallback);
                if (v instanceof Color c) return c;
            }
        }
        return fallback;
    }

    private void stepSingle(float dt, PowersFXClip clip, float localTick, double worldX, double worldY, double worldZ, float bodyYawDeg, boolean startFrame)
    {
        this.buildRootMatrix(clip, localTick, worldX, worldY, worldZ, bodyYawDeg, this.rootMatrix);

        boolean enabled = evalBool(clip.fxEnabled, localTick, true);
        float scale = Math.max(0.01F, evalFloat(clip.scale, localTick, 1F));
        float speed = Math.max(0F, evalFloat(clip.speed, localTick, 1F));
        float intensity = Math.max(0F, evalFloat(clip.intensity, localTick, 1F));
        float emission = Math.max(0F, evalFloat(clip.emission, localTick, 1F));

        float envFactor = clip.envelope.factorEnabled(clip.duration.get(), localTick);
        intensity *= envFactor;

        float tintR = 1F, tintG = 1F, tintB = 1F, tintA = 1F;
        if (!clip.colorTint.isEmpty())
        {
            Color c = clip.colorTint.interpolate(localTick);
            if (c != null)
            {
                tintR = c.r;
                tintG = c.g;
                tintB = c.b;
                tintA = c.a;
            }
        }
        this.clipTintR = tintR;
        this.clipTintG = tintG;
        this.clipTintB = tintB;
        this.clipTintA = tintA;

        float curBurst = evalFloat(clip.burst, localTick, 0F);
        float burstImpulse = (curBurst > this.lastBurstValue && curBurst >= 1F) ? curBurst : 0F;
        if (dt > 0F || startFrame)
        {
            this.lastBurstValue = curBurst;
        }

        float effectiveDt = dt * speed;

        for (VfxEmitterInstance emitter : this.emitters)
        {
            PowersFXClip.EmitterTrackGroup group = clip.getOrCreateEmitterGroup(emitter.def.name);
            boolean emActive = enabled && evalBool(group.active, localTick, true);
            float emRate = Math.max(0F, evalFloat(group.rate, localTick, 1F));
            float emScale = Math.max(0.01F, evalFloat(group.scale, localTick, 1F));
            float emSpeed = Math.max(0F, evalFloat(group.speed, localTick, 1F));

            float emitterDt = effectiveDt * emSpeed;
            boolean emitting = emActive && (emitterDt > 0F || startFrame);
            emitter.step(emitterDt, this.rootMatrix, emitting, scale * emScale, intensity, emission * emRate,
                tintR, tintG, tintB, tintA, burstImpulse, this.emitters);
        }
    }

    private void buildRootMatrix(PowersFXClip clip, float localTick, double worldX, double worldY, double worldZ, float bodyYawDeg, Matrix4f out)
    {
        float ox = evalFloat(clip.offsetX, localTick, 0F);
        float oy = evalFloat(clip.offsetY, localTick, 0F);
        float oz = evalFloat(clip.offsetZ, localTick, 0F);
        float rx = evalFloat(clip.rotX, localTick, 0F);
        float ry = evalFloat(clip.rotY, localTick, 0F);
        float rz = evalFloat(clip.rotZ, localTick, 0F);

        out.identity();
        out.translate((float) worldX, (float) worldY, (float) worldZ);
        out.rotateY((float) Math.toRadians(-bodyYawDeg));
        out.translate(ox, oy, oz);
        out.rotateY((float) Math.toRadians(ry));
        out.rotateX((float) Math.toRadians(rx));
        out.rotateZ((float) Math.toRadians(rz));
    }

    public Matrix4f getRootMatrix()
    {
        return this.rootMatrix;
    }

    public float getClipTintMaxRgb()
    {
        return Math.max(this.clipTintR, Math.max(this.clipTintG, this.clipTintB));
    }

    public float getClipTintAlpha()
    {
        return this.clipTintA;
    }

    public static float evalFloat(KeyframeChannel<Float> channel, float tick, float fallback)
    {
        if (channel == null || channel.isEmpty())
        {
            return fallback;
        }

        Float v = channel.interpolate(tick);
        return v == null ? fallback : v;
    }

    public static boolean evalBool(KeyframeChannel<Boolean> channel, float tick, boolean fallback)
    {
        if (channel == null || channel.isEmpty())
        {
            return fallback;
        }

        Boolean v = channel.interpolate(tick);
        return v == null ? fallback : v;
    }
}
