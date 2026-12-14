package com.alirealms.animctl;

import mchorse.bbs_mod.camera.clips.CameraClip;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;

/**
 * Weapons: for the weapons of the pack. The panel builds a keyframe preset (arms hold the weapon, recoil, reload) and the clip
 * draws the muzzle flash, the light and the falling shell casings on the weapon while it plays.
 */
public class WeaponClip extends CameraClip
{
    public final ValueInt weapon = new ValueInt("weapon", 0, 0, WeaponDefs.ALL.length - 1);
    /** 1-based number of the replay (character) that holds the weapon */
    public final ValueInt actor = new ValueInt("actor", 1, 1, 64);
    /** body part of the character form that is the weapon (0 = first body part, -1 = the character form itself) */
    public final ValueInt part = new ValueInt("part", 0, -1, 100);
    public final ValueInt shots = new ValueInt("shots", 0, 0, 2000);
    /** ticks between two shots (0 = the real speed of the chosen weapon) */
    public final ValueInt rate = new ValueInt("rate", 0, 0, 80);
    /** ticks from the clip start to the first shot */
    public final ValueInt delay = new ValueInt("delay", 10, 0, 400);
    public final ValueFloat recoil = new ValueFloat("recoil", 1F, 0F, 4F);
    /** 1 = reload by itself when the magazine runs out */
    public final ValueInt reload = new ValueInt("reload", 1, 0, 1);
    /** rounds in the magazine (0 = the real size of the chosen weapon) */
    public final ValueInt mag = new ValueInt("mag", 0, 0, 500);
    /** ticks the reload takes (0 = the real time of the chosen weapon) */
    public final ValueInt reloadLen = new ValueInt("reloadLen", 0, 0, 400);
    /** how many ticks of the whole (unsplit) clip came before this part: a split keeps one continuous sequence */
    public final ValueInt begin = new ValueInt("begin", 0, 0, 100000);
    /** strength of the shake of the body, head, arms and weapon at every shot (0 = none) */
    public final ValueFloat shake = new ValueFloat("shake", 1F, 0F, 4F);
    public final ValueString bodyBone = new ValueString("bodyBone", "torso");
    public final ValueString headBone = new ValueString("headBone", "head");
    /** the bone of the character the weapon is attached to: it shakes, and the weapon with it (empty = off) */
    public final ValueString gunBone = new ValueString("gunBone", "right_arm_item");
    public final ValueFloat flash = new ValueFloat("flash", 1F, 0F, 6F);
    /** size of the light (night glow, beam and the lit ground) */
    public final ValueFloat light = new ValueFloat("light", 1F, 0F, 8F);
    public final ValueInt casings = new ValueInt("casings", 1, 0, 1);
    public final ValueFloat casingSize = new ValueFloat("casingSize", 1F, 0.2F, 8F);
    public final ValueInt color = new ValueInt("color", 0xFFB347);
    /** 0 = point of the bone, 1 = point of the model (use the other one if the flash is not on the muzzle) */
    public final ValueInt source = new ValueInt("source", 1, 0, 1);
    /** direction of the flame: 0 = automatic (away from the holder), 1..6 = fixed model axis (-Z, +Z, -X, +X, +Y, -Y) */
    public final ValueInt flip = new ValueInt("flip", 0, 0, 6);
    public final ValueInt debug = new ValueInt("debug", 0, 0, 1);

    /* the arms that hold the weapon (degrees) */
    public final ValueString rightArm = new ValueString("rightArm", "right_arm");
    public final ValueString leftArm = new ValueString("leftArm", "left_arm");
    public final ValueString rightElbow = new ValueString("rightElbow", "right_elbow");
    public final ValueString leftElbow = new ValueString("leftElbow", "left_elbow");
    /** 1 or -1: which way the shoulders lift the arms forward */
    public final ValueInt raiseSign = new ValueInt("raiseSign", 1, -1, 1);
    /** 1 or -1: which way the arms turn towards the weapon */
    public final ValueInt inSign = new ValueInt("inSign", 1, -1, 1);
    public final ValueInt arms = new ValueInt("arms", 0, 0, 1);
    public final ValueString preset = new ValueString("preset", "weapon");

    public WeaponClip()
    {
        super();

        this.add(this.weapon);
        this.add(this.actor);
        this.add(this.part);
        this.add(this.shots);
        this.add(this.rate);
        this.add(this.delay);
        this.add(this.recoil);
        this.add(this.reload);
        this.add(this.mag);
        this.add(this.reloadLen);
        this.add(this.begin);
        this.add(this.shake);
        this.add(this.bodyBone);
        this.add(this.headBone);
        this.add(this.gunBone);
        this.add(this.flash);
        this.add(this.light);
        this.add(this.casings);
        this.add(this.casingSize);
        this.add(this.color);
        this.add(this.source);
        this.add(this.flip);
        this.add(this.debug);
        this.add(this.rightArm);
        this.add(this.leftArm);
        this.add(this.rightElbow);
        this.add(this.leftElbow);
        this.add(this.raiseSign);
        this.add(this.inSign);
        this.add(this.arms);
        this.add(this.preset);

        this.duration.set(120);
    }

    @Override
    public void applyClip(ClipContext context, Position position)
    {}

    @Override
    protected void breakDownClip(Clip original, int offset)
    {
        super.breakDownClip(original, offset);

        if (original instanceof WeaponClip)
        {
            this.begin.set(((WeaponClip) original).begin.get() + offset);
        }
    }

    @Override
    protected Clip create()
    {
        return new WeaponClip();
    }
}
