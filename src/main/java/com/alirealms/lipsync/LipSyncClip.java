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
