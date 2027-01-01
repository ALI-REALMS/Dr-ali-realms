package Glaxium.Crowd.client;

import Glaxium.Crowd.forms.CrowdForm;
import Glaxium.Crowd.forms.CrowdLookAt;
import Glaxium.Crowd.generator.CrowdAgent;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.camera.controller.ICameraController;
import mchorse.bbs_mod.camera.controller.PlayCameraController;
import mchorse.bbs_mod.camera.controller.RunnerCameraController;
import mchorse.bbs_mod.cubic.ModelInstance;
import mchorse.bbs_mod.cubic.model.View;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.forms.forms.ModelForm;
import mchorse.bbs_mod.forms.renderers.FormRenderingContext;
import mchorse.bbs_mod.forms.renderers.ModelFormRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;

/**
 * Works out, per crowd member, where the head and body should point.
 *
 * <p>Everything is an <i>offset from the member's own base heading</i> (its formation yaw plus the
 * keyframed body yaw). The offset is always the shortest way round, in (-180, 180], so a crowd
 * that has already spun any number of turns keeps that rotation as its base and never unwinds,
 * and 359° to 0° is a 1° move.</p>
 *
 * <p>The head/body split follows the model block's look-at: the head turns up to the model's
 * {@code head_limit}, the body takes over beyond it, and, like vanilla mobs, the body drifts after
 * the head once the gaze has stopped moving for a moment.</p>
 */
public class CrowdLookAtSolver
{
    /** Set by the replay panel so actors can be found while editing. */
    public static Supplier<Map<String, IEntity>> editorEntities;

    private static final float DEFAULT_HEAD_LIMIT = 45F;
    private static final float RANDOM_PERIOD_TICKS = 60F;

    public static class AgentLook
    {
        /** Added to the member's own yaw. */
        public float bodyYaw;
        /** Entity head yaw (already in the entity's sign convention, relative to the body). */
        public float headYaw;
        /** Entity pitch. */
        public float pitch;
    }

    private static class AgentState
    {
        float bodyYaw = Float.NaN;
        float lastGazeYaw;
        long lastTime;
        float idleTime;
    }

    private final Map<Integer, AgentState> states = new HashMap<>();
    private final AgentLook look = new AgentLook();

    private CrowdForm form;
    private CrowdLookAt current;
    private Vec3d targetCurrent;
    private Vec3d targetPrevious;
    private IEntity entity;
    private float blend;
    private float time;
    /** Lerped body yaw: the angle the whole formation is actually rendered turned by. */
    private float bodyYaw;
    private double originX;
    private double originY;
    private double originZ;
    private double cos;
    private double sin;
    private float weightHead;
    private float weightBody;

    /** @return whether any member should be steered this frame; false means "render as before". */
    public boolean begin(CrowdForm form, FormRenderingContext context, boolean isPreview, int agentCount)
    {
        CrowdLookAt lookAt = form.lookAt.get();

        if (lookAt == null || (lookAt.mode == CrowdLookAt.NORMAL && lookAt.previous == null))
        {
            this.states.clear();

            return false;
        }

        this.form = form;
        this.current = lookAt;
        this.entity = context.entity;
        this.time = this.entity == null ? 0F : this.entity.getAge() + context.transition;

        if (this.entity == null)
        {
            this.bodyYaw = 0F;
            this.originX = 0D;
            this.originY = 0D;
            this.originZ = 0D;
        }
        else
        {
            float t = context.transition;

            this.bodyYaw = MathHelper.lerp(t, this.entity.getPrevBodyYaw(), this.entity.getBodyYaw());
            this.originX = MathHelper.lerp((double) t, this.entity.getPrevX(), this.entity.getX());
            this.originY = MathHelper.lerp((double) t, this.entity.getPrevY(), this.entity.getY());
            this.originZ = MathHelper.lerp((double) t, this.entity.getPrevZ(), this.entity.getZ());
        }

        /* The formation is drawn rotated by RotationAxis.POSITIVE_Y.rotationDegrees(-bodyYaw). */
        double rotation = Math.toRadians(-this.bodyYaw);

        this.cos = Math.cos(rotation);
        this.sin = Math.sin(rotation);
        this.weightHead = clamp01(form.lookHead.get());
        this.weightBody = clamp01(form.lookBody.get());
        this.blend = lookAt.previous == null ? 1F : clamp01(lookAt.blend);
        this.targetCurrent = this.target(lookAt.mode, lookAt.replay, isPreview, context.transition);
        this.targetPrevious = lookAt.previous == null ? null : this.target(lookAt.previous.mode, lookAt.previous.replay, isPreview, context.transition);

        this.states.keySet().removeIf((index) -> index >= agentCount);

        return true;
    }

    /** @return the pose for this member, or null when it has nothing to look at (it then renders as before). */
    public AgentLook solve(int index, CrowdAgent agent, Form partForm)
    {
        float[] view = viewInfo(partForm);
        float headLimit = view[0];
        float headHeight = partForm.hitboxHeight.get() * partForm.hitboxEyeHeight.get();

        float[] from = this.current.previous == null ? null : this.gaze(this.current.previous.mode, this.targetPrevious, index, agent, headHeight);
        float[] to = this.gaze(this.current.mode, this.targetCurrent, index, agent, headHeight);

        if (from == null && to == null)
        {
            return null;
        }

        float fromYaw = from == null ? 0F : from[0];
        float fromPitch = from == null ? 0F : from[1];
        float toYaw = to == null ? 0F : to[0];
        float toPitch = to == null ? 0F : to[1];

        /* Fade along the short way round, so a fade never swings the long way. */
        float gazeYaw = fromYaw + wrap(toYaw - fromYaw) * this.blend;
        float gazePitch = fromPitch + (toPitch - fromPitch) * this.blend;

        long now = System.currentTimeMillis();
        AgentState state = this.states.computeIfAbsent(index, (i) -> new AgentState());
        float dt = state.lastTime == 0L ? 0.05F : Math.min(0.1F, (now - state.lastTime) / 1000.0F);
        state.lastTime = now;

        float limit = headLimit * this.weightHead;
        float body = 0F;
        float head = 0F;

        boolean hasHead = this.weightHead > 0.0001F;
        boolean hasBody = this.weightBody > 0.0001F;

        if (hasHead && hasBody)
        {
            if (Float.isNaN(state.bodyYaw))
            {
                state.bodyYaw = 0F;
                state.lastGazeYaw = gazeYaw;
                state.idleTime = 0F;
            }

            // Detect target movement: if gaze is still, accumulate idle time
            if (Math.abs(wrap(gazeYaw - state.lastGazeYaw)) < 0.3F)
            {
                state.idleTime += dt;
            }
            else
            {
                state.idleTime = 0F;
            }
            state.lastGazeYaw = gazeYaw;

            // 1. Hard constraint: Head can never turn more than limit (e.g. 45°) from the body
            float diff = wrap(gazeYaw - state.bodyYaw);
            if (diff > limit)
            {
                state.bodyYaw = wrap(gazeYaw - limit);
                diff = limit;
            }
            else if (diff < -limit)
            {
                state.bodyYaw = wrap(gazeYaw + limit);
                diff = -limit;
            }

            // 2. Soft alignment: When stationary (> 0.5s), body smoothly straightens towards target
            if (state.idleTime > 0.5F && dt > 0F)
            {
                float straightenSpeed = Math.min(1.0F, dt * 3.0F);
                state.bodyYaw = wrap(state.bodyYaw + wrap(gazeYaw - state.bodyYaw) * straightenSpeed);
                diff = wrap(gazeYaw - state.bodyYaw);
            }

            head = diff;
            body = state.bodyYaw * this.weightBody;
        }
        else if (hasBody)
        {
            // Only body: head stays at 0, body smoothly turns 360° to face target
            if (Float.isNaN(state.bodyYaw))
            {
                state.bodyYaw = gazeYaw;
            }
            else
            {
                float turnSpeed = Math.min(1.0F, dt * 10.0F);
                state.bodyYaw = wrap(state.bodyYaw + wrap(gazeYaw - state.bodyYaw) * turnSpeed);
            }
            head = 0F;
            body = state.bodyYaw * this.weightBody;
        }
        else if (hasHead)
        {
            state.bodyYaw = Float.NaN;
            head = clamp(gazeYaw, -limit, limit);
            body = 0F;
        }
        else
        {
            state.bodyYaw = Float.NaN;
            head = 0F;
            body = 0F;
        }

        this.look.bodyYaw = body;
        this.look.headYaw = -head;
        this.look.pitch = view[1] > 0.5F ? clamp(gazePitch * this.weightHead, -90F, 90F) : 0F;

        return this.look;
    }

    /** Yaw offset and pitch towards a mode's target, or null when the mode has none (Normal, or unavailable). */
    private float[] gaze(int mode, Vec3d target, int index, CrowdAgent agent, float headHeight)
    {
        if (mode == CrowdLookAt.RANDOM)
        {
            return this.random(index);
        }

        if (target == null)
        {
            return null;
        }

        /* Where the member really stands: its spot in the formation, turned like the formation is drawn
         * (x' = x cos + z sin, z' = -x sin + z cos for a turn of -bodyYaw about Y). */
        double worldX = this.originX + agent.x * this.cos + agent.z * this.sin;
        double worldZ = this.originZ - agent.x * this.sin + agent.z * this.cos;

        double dx = target.x - worldX;
        double dz = target.z - worldZ;
        double dy = target.y - (this.originY + agent.y + headHeight);

        /* A member turned by a in the formation faces world angle a - bodyYaw, so aim in the formation's frame. */
        float local = (float) Math.toDegrees(Math.atan2(dx, dz)) + this.bodyYaw;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));

        return new float[] {wrap(local - agent.yaw), clamp(pitch, -90F, 90F)};
    }

    /** Seeded, slow, bounded wandering of the gaze. Same seed and time always give the same look. */
    private float[] random(int index)
    {
        float head = Math.max(0F, this.form.randomHeadLimit.get());
        float body = Math.max(0F, this.form.randomBodyLimit.get());
        long seed = this.form.seed.get();
        float phase = (mix(seed * 31L + index) & 0xFFFF) / 65535F * RANDOM_PERIOD_TICKS;
        float t = (this.time + phase) / RANDOM_PERIOD_TICKS;
        long step = (long) Math.floor(t);
        float f = t - step;
        float[] a = randomPoint(seed, index, step, head, body);
        float[] b = randomPoint(seed, index, step + 1, head, body);
        float s = f * f * (3F - 2F * f);

        return new float[] {a[0] + (b[0] - a[0]) * s, a[1] + (b[1] - a[1]) * s};
    }

    private static float[] randomPoint(long seed, int index, long step, float head, float body)
    {
        Random random = new Random(mix(seed ^ mix(index * 0x9E3779B97F4A7C15L) ^ mix(step * 0xC2B2AE3D27D4EB4FL)));
        float bodyOffset = (random.nextFloat() * 2F - 1F) * body;
        float headOffset = (random.nextFloat() * 2F - 1F) * head;
        float pitch = (random.nextFloat() * 2F - 1F) * head * 0.5F;

        return new float[] {bodyOffset + headOffset, pitch};
    }

    private Vec3d target(int mode, String replay, boolean isPreview, float transition)
    {
        try
        {
            MinecraftClient mc = MinecraftClient.getInstance();

            switch (mode)
            {
                case CrowdLookAt.REPLAY:
                {
                    IEntity target = replay == null || replay.isEmpty() ? null : findEntity(replay);

                    if (target == null || target == this.entity)
                    {
                        return null;
                    }

                    return new Vec3d(target.getX(), target.getY() + target.getEyeHeight(), target.getZ());
                }
                case CrowdLookAt.CAMERA:
                {
                    /* Only the BBS camera of a running camera clip counts, not the screen's own camera. */
                    ICameraController running = BBSModClient.getCameraController().getCurrent();

                    if (isPreview || !(running instanceof PlayCameraController || running instanceof RunnerCameraController))
                    {
                        return null;
                    }

                    org.joml.Vector3d position = BBSModClient.getCameraController().getPosition();

                    return new Vec3d(position.x, position.y, position.z);
                }
                case CrowdLookAt.PLAYER:
                {
                    if (isPreview || mc.player == null)
                    {
                        return null;
                    }

                    return mc.player.getCameraPosVec(transition);
                }
                default:
                    return null;
            }
        }
        catch (Throwable ignored)
        {
            return null;
        }
    }

    private static IEntity findEntity(String replayId)
    {
        if (editorEntities != null)
        {
            Map<String, IEntity> entities = editorEntities.get();
            IEntity entity = entities == null ? null : entities.get(replayId);

            if (entity != null)
            {
                return entity;
            }
        }

        for (BaseFilmController controller : BBSModClient.getFilms().getControllers())
        {
            IEntity entity = controller.getEntities().get(replayId);

            if (entity != null)
            {
                return entity;
            }
        }

        return null;
    }

    /** {head limit in degrees, whether the model's head also pitches (1/0)} from the model's look_at config. */
    private static float[] viewInfo(Form form)
    {
        if (form instanceof ModelForm modelForm)
        {
            ModelInstance model = ModelFormRenderer.getModel(modelForm);
            View view = model == null ? null : model.getView();

            if (view != null)
            {
                return new float[] {view.constraint, view.pitch ? 1F : 0F};
            }
        }

        return new float[] {DEFAULT_HEAD_LIMIT, 1F};
    }

    /** The shortest way round: (-180, 180]. */
    public static float wrap(float angle)
    {
        angle %= 360F;

        if (angle > 180F)
        {
            angle -= 360F;
        }
        else if (angle <= -180F)
        {
            angle += 360F;
        }

        return angle;
    }

    private static float clamp(float value, float min, float max)
    {
        return Math.max(min, Math.min(max, value));
    }

    private static float clamp01(float value)
    {
        return clamp(value, 0F, 1F);
    }

    private static long mix(long z)
    {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;

        return z ^ (z >>> 31);
    }
}
