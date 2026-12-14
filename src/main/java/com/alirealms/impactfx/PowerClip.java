package com.alirealms.impactfx;

import mchorse.bbs_mod.camera.clips.CameraClip;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.core.ValueTransform;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.utils.pose.Transform;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;

/** 3D energy / power effect that follows a replay (actor) of the film. */
public class PowerClip extends CameraClip
{
    public static final String[] TYPES = {"Aura", "Energy pillar", "Shockwave rings", "Charge-up orbs", "Energy burst", "Energy ball", "Body aura (flames)", "Matrix void", "Dissolve (top-down)", "Dissolve (slices)", "Dissolve (hologram)", "Shadow tentacles (dark aura)"};

    public final ValueInt type = new ValueInt("powerType", 0, 0, 11);
    /** 0 = attached to the replay, 1 = free in the world (no character needed, Offset X/Y/Z are world coordinates) */
    public final ValueInt free = new ValueInt("free", 0, 0, 1);
    /** 1-based number of the replay in the film (first replay = 1). */
    public final ValueInt actor = new ValueInt("actor", 1, 1, 64);
    public final ValueFloat offX = new ValueFloat("offX", 0F, -50F, 50F);
    public final ValueFloat offY = new ValueFloat("offY", 0F, -50F, 50F);
    public final ValueFloat offZ = new ValueFloat("offZ", 0F, -50F, 50F);
    public final ValueFloat radius = new ValueFloat("radius", 0.8F, 0.05F, 30F);
    public final ValueFloat height = new ValueFloat("height", 2F, 0.1F, 100F);
    public final ValueFloat scale = new ValueFloat("scale", 1F, 0.05F, 30F);
    public final ValueInt count = new ValueInt("count", 24, 1, 120);
    public final ValueFloat speed = new ValueFloat("speed", 1F, 0F, 10F);
    public final ValueFloat intensity = new ValueFloat("intensity", 1F, 0F, 3F);
    /** body aura: half width (metres) of the column around the actor; keeps neighbours' silhouettes out of this aura */
    /** shadow tentacles: 1 = do not draw what is over the body on screen, 0 = only the depth test decides (parts inside the body are hidden by the body itself) */
    public final ValueInt tentHide = new ValueInt("tentHide", 1, 0, 1);
    public final ValueFloat bodyW = new ValueFloat("bodyW", 0.5F, 0.1F, 5F);
    public final ValueInt seed = new ValueInt("seed", 3, 0, 9999);
    /** position / rotation / size of the effect, edited like a character's transform */
    public final ValueTransform xform = new ValueTransform("xform", new Transform());
    public final ValueInt core = new ValueInt("core", 0xFFF2A0);
    public final ValueInt edge = new ValueInt("edge", 0xFF8A00);

    public PowerClip()
    {
        super();

        this.add(this.type);
        this.add(this.free);
        this.add(this.actor);
        this.add(this.offX);
        this.add(this.offY);
        this.add(this.offZ);
        this.add(this.radius);
        this.add(this.height);
        this.add(this.scale);
        this.add(this.count);
        this.add(this.speed);
        this.add(this.intensity);
        this.add(this.seed);
        this.add(this.bodyW);
        this.add(this.tentHide);
        this.add(this.xform);
        this.add(this.core);
        this.add(this.edge);

        this.title.set(ImpactAddon.POWER_LABEL);
        this.duration.set(40);
        PowerPresets.apply(this, 0);
    }

    @Override
    protected void applyClip(ClipContext context, Position position)
    {}

    @Override
    protected Clip create()
    {
        return new PowerClip();
    }
}
