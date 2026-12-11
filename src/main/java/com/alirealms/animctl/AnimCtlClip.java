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

    /** model folder inside the BBS models folder (its model.bbs.json holds the animations) */
    public final ValueString animModel = new ValueString("animModel", "Player Actions & Stuff (1.3)/steve");
    /** animations to change, separated by commas ("*" = all of them) */
    public final ValueString animNames = new ValueString("animNames", "idle,running,sprinting");
    /** the bones that count as arms */
    public final ValueString armBones = new ValueString("armBones", "left_arm,right_arm");
    /** 0 = write a copy of the model (_custom), 1 = change the model itself (the original is saved as a backup) */
    public final ValueInt inPlace = new ValueInt("inPlace", 1, 0, 1);
    /** the bones that count as legs (their swing size can be changed) */
    public final ValueString legBones = new ValueString("legBones", "left_leg,right_leg");
    /** swing of the legs in percent */
    public final ValueInt legScale = new ValueInt("legScale", 100, 0, 400);
    /** speed of the legs and the body, percent of the original */
    public final ValueInt animLegs = new ValueInt("animLegs", 100, 10, 400);
    /** speed of the arms, percent of the original */
    public final ValueInt animArms = new ValueInt("animArms", 100, 10, 400);
    /** 0 = arms as they are, 1 = arms stay still, 2 = arms swing smaller or bigger */
    public final ValueInt armMode = new ValueInt("armMode", 0, 0, 2);
    /** angle of the still arms in degrees */
    public final ValueFloat armAngle = new ValueFloat("armAngle", 0F, -180F, 180F);
    /** swing of the arms in percent when the arm mode is 2 */
    public final ValueInt armScale = new ValueInt("armScale", 100, 0, 300);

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
        this.add(this.animModel);
        this.add(this.animNames);
        this.add(this.armBones);
        this.add(this.animLegs);
        this.add(this.animArms);
        this.add(this.armMode);
        this.add(this.armAngle);
        this.add(this.armScale);
        this.add(this.legBones);
        this.add(this.legScale);
        this.add(this.inPlace);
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
