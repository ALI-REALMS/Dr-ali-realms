package com.alirealms.animctl;

import mchorse.bbs_mod.camera.clips.CameraClip;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;

/**
 * Walk Control: builds a walk cycle as pose keyframes with a separate speed and size for the legs and the arms.
 * The clip does not draw anything; its panel has a Generate button that saves a keyframe preset.
 */
public class AnimCtlClip extends CameraClip
{
    public final ValueString leftLeg = new ValueString("leftLeg", "left_leg");
    public final ValueString rightLeg = new ValueString("rightLeg", "right_leg");
    public final ValueString leftArm = new ValueString("leftArm", "left_arm");
    public final ValueString rightArm = new ValueString("rightArm", "right_arm");
    public final ValueString preset = new ValueString("preset", "walk");
    /** body part of the form (-1 = the character form itself, 0 = its first body part ...) */
    public final ValueInt part = new ValueInt("part", -1, -1, 100);
    /** 0 = pose track, 1 = pose overlay track */
    public final ValueInt track = new ValueInt("track", 0, 0, 1);
    /** steps per second of the legs */
    public final ValueFloat legSpeed = new ValueFloat("legSpeed", 1.5F, 0.1F, 8F);
    /** swing of the legs in degrees (0 = legs stay still) */
    public final ValueFloat legAmp = new ValueFloat("legAmp", 35F, 0F, 90F);
    /** steps per second of the arms (can differ from the legs) */
    public final ValueFloat armSpeed = new ValueFloat("armSpeed", 1.5F, 0.1F, 8F);
    /** swing of the arms in degrees (0 = the arms stay still) */
    public final ValueFloat armAmp = new ValueFloat("armAmp", 30F, 0F, 90F);
    /** fixed angle of the arms in degrees when they are still (or the centre of their swing) */
    public final ValueFloat armBase = new ValueFloat("armBase", 0F, -180F, 180F);
    /** length of the walk in seconds */
    public final ValueFloat seconds = new ValueFloat("seconds", 4F, 0.5F, 120F);

    public AnimCtlClip()
    {
        super();

        this.add(this.leftLeg);
        this.add(this.rightLeg);
        this.add(this.leftArm);
        this.add(this.rightArm);
        this.add(this.preset);
        this.add(this.part);
        this.add(this.track);
        this.add(this.legSpeed);
        this.add(this.legAmp);
        this.add(this.armSpeed);
        this.add(this.armAmp);
        this.add(this.armBase);
        this.add(this.seconds);
    }

    @Override
    public void applyClip(ClipContext context, Position position)
    {}

    @Override
    protected Clip create()
    {
        return new AnimCtlClip();
    }
}
