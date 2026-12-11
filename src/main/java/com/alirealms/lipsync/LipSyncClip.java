package com.alirealms.lipsync;

import mchorse.bbs_mod.camera.clips.CameraClip;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;

/**
 * Lip Sync: analyses an audio file and writes a keyframe preset that moves a mouth model (the "Mouth" / "Mouth RIG" models of
 * the BBS lip sync tool). The clip does not draw anything; its panel has a Generate button.
 */
public class LipSyncClip extends CameraClip
{
    /** audio file name inside the BBS audio folder (wav or ogg) */
    public final ValueString file = new ValueString("file", "");
    /** the mouth shape while the character is silent (image name without .png, or "empty") */
    public final ValueString idle = new ValueString("idle", "B_M_P_Close");
    /** names of the six mouth shapes, separated by commas: loud open, medium, soft sharp (s, t), loud sharp (d), round (o), small (u). Default = the poses of the wemppy_mouth rig */
    public final ValueString names = new ValueString("names", "A_E,A_E,T_H,C_D_G_K_N_S_T_X_Y_Z,O_U,R");
    /** the mouth model folder inside the BBS models folder; its poses.json holds the named poses (pose mode reads the real bone transforms from it) */
    public final ValueString modelPath = new ValueString("modelPath", "Mouth/wemppy_mouth");
    /** BBS path of the mouth images, used only in texture mode */
    public final ValueString shapes = new ValueString("shapes", "assets:models/Mouth/Pixel shapes/");
    /** preset name */
    public final ValueString preset = new ValueString("preset", "lipsync");
    /** 0 = texture (Mouth model), 1 = pose (Mouth RIG) */
    public final ValueInt mode = new ValueInt("mode", 1, 0, 1);
    /** body part index of the mouth model inside the character form (0 = first body part) */
    public final ValueInt part = new ValueInt("part", 0, 0, 100);
    /** how easily the mouth opens (higher = opens on quieter sounds) */
    public final ValueFloat sens = new ValueFloat("sens", 1F, 0.2F, 5F);
    /** shortest time a shape stays, in ticks */
    public final ValueInt hold = new ValueInt("hold", 2, 1, 10);
    /** ticks cut from the start of the audio: -1 = cut the silence before the first sound (BBS shows the waveform from the first sound) */
    /** ticks added to every keyframe (negative = earlier) to fine tune the timing */
    public final ValueInt shift = new ValueInt("shift", 0, -200, 200);
    /** timing scale in percent (100 = same speed as the audio) */
    public final ValueInt stretch = new ValueInt("stretch", 100, 50, 200);
    /** 0 normal, 1 angry, 2 happy, 3 sad, 4 shout: which extra shapes the loud / medium speech uses (needs the _plus model) */
    /** also save a head / eyes preset (1 = yes) */
    public final ValueInt faceOn = new ValueInt("faceOn", 1, 0, 1);
    public final ValueInt headOn = new ValueInt("headOn", 1, 0, 1);
    public final ValueInt eyeOn = new ValueInt("eyeOn", 1, 0, 1);
    public final ValueString headName = new ValueString("headName", "head");
    public final ValueString eyeL = new ValueString("eyeL", "pupil_l");
    public final ValueString eyeR = new ValueString("eyeR", "pupil_r");
    /** head movement in percent */
    public final ValueInt headAmp = new ValueInt("headAmp", 100, 0, 300);
    /** eye movement in percent */
    public final ValueInt look = new ValueInt("look", 100, 0, 300);
    /** seconds between two blinks */
    public final ValueFloat blink = new ValueFloat("blink", 3.5F, 0.8F, 10F);
    /** 0 = pose, 1 = pose overlay (keeps the model's own pose) */
    public final ValueInt faceTrack = new ValueInt("faceTrackHead", 0, 0, 1);
    /** body part of the head / eyes (-1 = the character form itself) */
    public final ValueInt facePart = new ValueInt("facePart", -1, -1, 100);
    /** the eyes model (its poses.json can hold a blink pose) and the name of the blink pose */
    /** the upper and the lower eyelid bones, and how far they slide when the eyes close (model units, negative = the other way) */
    public final ValueString lidTop = new ValueString("lidTop", "eyelid_lt,eyelid_rt");
    public final ValueString lidBottom = new ValueString("lidBottom", "eyelid_lb,eyelid_rb");
    public final ValueFloat lidDown = new ValueFloat("lidDown", 0F, -20F, 20F);
    public final ValueFloat lidUp = new ValueFloat("lidUp", 0F, -20F, 20F);
    public final ValueString lookPoses = new ValueString("lookPoses", "");
    public final ValueString eyeModel = new ValueString("eyeModel", "player/eyes_31");
    public final ValueString blinkPose = new ValueString("blinkPose", "blink");
    /** body part number of the eyes form (the mouth is usually 0) */
    public final ValueInt eyesPart = new ValueInt("eyesPart", 1, 0, 100);
    public final ValueString eyesPreset = new ValueString("eyesPreset", "lipsync_eyes");
    public final ValueString facePreset = new ValueString("facePreset", "lipsync_head");
    public final ValueInt emotion = new ValueInt("emotion", 0, 0, 4);
    public final ValueInt skip = new ValueInt("skip", -1, -1, 2000);

    public LipSyncClip()
    {
        super();

        this.add(this.file);
        this.add(this.idle);
        this.add(this.names);
        this.add(this.modelPath);
        this.add(this.shapes);
        this.add(this.preset);
        this.add(this.mode);
        this.add(this.part);
        this.add(this.sens);
        this.add(this.hold);
        this.add(this.skip);
        this.add(this.emotion);
        this.add(this.faceOn);
        this.add(this.headOn);
        this.add(this.eyeOn);
        this.add(this.headName);
        this.add(this.eyeL);
        this.add(this.eyeR);
        this.add(this.headAmp);
        this.add(this.look);
        this.add(this.blink);
        this.add(this.faceTrack);
        this.add(this.facePart);
        this.add(this.facePreset);
        this.add(this.eyeModel);
        this.add(this.lookPoses);
        this.add(this.lidTop);
        this.add(this.lidBottom);
        this.add(this.lidDown);
        this.add(this.lidUp);
        this.add(this.blinkPose);
        this.add(this.eyesPart);
        this.add(this.eyesPreset);
        this.add(this.shift);
        this.add(this.stretch);

        this.title.set(LipSyncAddon.LABEL);
        this.duration.set(100);
    }

    @Override
    protected void applyClip(ClipContext context, Position position)
    {}

    @Override
    protected Clip create()
    {
        return new LipSyncClip();
    }
}
