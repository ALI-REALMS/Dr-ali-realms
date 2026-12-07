package com.bbsvfx.vfx;

import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.settings.values.base.BaseValue;
import mchorse.bbs_mod.settings.values.core.ValueGroup;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.colors.Color;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;
import mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * VFX timeline clip that attaches a replay-scoped Unity VFX effect to a chosen {@code Replay}
 * and exposes grouped keyframe channels (global effect + per-child-emitter overrides).
 */
public class PowersFXClip extends Clip
{
    public final ValueString targetReplayId = new ValueString("target_replay_id", "");
    public final ValueString effectId = new ValueString("effect_id", "");

    /* Global Effect Tracks (Group 1) */
    public final ValueGroup effectTracks = new ValueGroup("effect_tracks");
    public final KeyframeChannel<Boolean> fxEnabled = new KeyframeChannel<>("enabled", KeyframeFactories.BOOLEAN);
    public final KeyframeChannel<Float> scale = new KeyframeChannel<>("scale", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> speed = new KeyframeChannel<>("speed", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> intensity = new KeyframeChannel<>("intensity", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> emission = new KeyframeChannel<>("emission", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Color> colorTint = new KeyframeChannel<>("color_tint", KeyframeFactories.COLOR);
    public final KeyframeChannel<Float> offsetX = new KeyframeChannel<>("offset_x", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> offsetY = new KeyframeChannel<>("offset_y", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> offsetZ = new KeyframeChannel<>("offset_z", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> rotX = new KeyframeChannel<>("rot_x", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> rotY = new KeyframeChannel<>("rot_y", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> rotZ = new KeyframeChannel<>("rot_z", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> burst = new KeyframeChannel<>("burst", KeyframeFactories.FLOAT);

    /* Per-Emitter Override Tracks (Group 2) */
    public final ValueGroup emitterTracks = new ValueGroup("emitter_tracks");
    private final Map<String, EmitterTrackGroup> emitterGroups = new LinkedHashMap<>();

    public PowersFXClip()
    {
        super();

        this.add(this.targetReplayId);
        this.add(this.effectId);

        this.effectTracks.add(this.fxEnabled);
        this.effectTracks.add(this.scale);
        this.effectTracks.add(this.speed);
        this.effectTracks.add(this.intensity);
        this.effectTracks.add(this.emission);
        this.effectTracks.add(this.colorTint);
        this.effectTracks.add(this.offsetX);
        this.effectTracks.add(this.offsetY);
        this.effectTracks.add(this.offsetZ);
        this.effectTracks.add(this.rotX);
        this.effectTracks.add(this.rotY);
        this.effectTracks.add(this.rotZ);
        this.effectTracks.add(this.burst);

        this.add(this.effectTracks);
        this.add(this.emitterTracks);
    }

    /**
     * Ensures track groups exist for all child emitters of the selected effect, without deleting
     * existing saved groups from other effects so switching effects stays undo-safe.
     */
    public void ensureEmitterTracks(List<String> emitterNames)
    {
        if (emitterNames == null)
        {
            return;
        }

        for (String name : emitterNames)
        {
            this.getOrCreateEmitterGroup(name);
        }
    }

    public EmitterTrackGroup getOrCreateEmitterGroup(String emitterName)
    {
        return this.emitterGroups.computeIfAbsent(emitterName, (name) ->
        {
            EmitterTrackGroup group = new EmitterTrackGroup(name);

            this.emitterTracks.add(group);

            return group;
        });
    }

    @Override
    public void fromData(BaseType data)
    {
        if (data.isMap())
        {
            MapType map = data.asMap();

            if (map.has("emitter_tracks", BaseType.TYPE_MAP))
            {
                MapType tracksMap = map.getMap("emitter_tracks");

                for (String key : tracksMap.keys())
                {
                    this.getOrCreateEmitterGroup(key);
                }
            }
        }

        super.fromData(data);
    }

    @Override
    protected void breakDownClip(Clip original, int offset)
    {
        super.breakDownClip(original, offset);

        for (BaseValue value : this.effectTracks.getAll())
        {
            if (value instanceof KeyframeChannel<?> channel)
            {
                channel.moveX(-offset);
            }
        }

        for (EmitterTrackGroup group : this.emitterGroups.values())
        {
            group.active.moveX(-offset);
            group.rate.moveX(-offset);
            group.scale.moveX(-offset);
            group.speed.moveX(-offset);
        }
    }

    @Override
    protected Clip create()
    {
        return new PowersFXClip();
    }

    /**
     * Per-emitter keyframeable overrides nested inside {@link PowersFXClip#emitterTracks}.
     */
    public static class EmitterTrackGroup extends ValueGroup
    {
        public final KeyframeChannel<Boolean> active = new KeyframeChannel<>("active", KeyframeFactories.BOOLEAN);
        public final KeyframeChannel<Float> rate = new KeyframeChannel<>("rate", KeyframeFactories.FLOAT);
        public final KeyframeChannel<Float> scale = new KeyframeChannel<>("scale", KeyframeFactories.FLOAT);
        public final KeyframeChannel<Float> speed = new KeyframeChannel<>("speed", KeyframeFactories.FLOAT);

        public EmitterTrackGroup(String id)
        {
            super(id);

            this.add(this.active);
            this.add(this.rate);
            this.add(this.scale);
            this.add(this.speed);
        }
    }
}
