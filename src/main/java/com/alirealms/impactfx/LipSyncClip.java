package com.alirealms.impactfx;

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
    public final ValueString idle = new ValueString("idle", "empty");
    /** BBS path of the mouth images, used only in texture mode */
    public final ValueString shapes = new ValueString("shapes", "assets:models/Mouth/Pixel shapes/");
    /** preset name */
    public final ValueString preset = new ValueString("preset", "lipsync");
    /** 0 = texture (Mouth model), 1 = pose (Mouth RIG) */
    public final ValueInt mode = new ValueInt("mode", 0, 0, 1);
    /** body part index of the mouth model inside the character form (0 = first body part) */
    public final ValueInt part = new ValueInt("part", 0, 0, 100);
    /** how easily the mouth opens (higher = opens on quieter sounds) */
    public final ValueFloat sens = new ValueFloat("sens", 1F, 0.2F, 5F);
    /** shortest time a shape stays, in ticks */
    public final ValueInt hold = new ValueInt("hold", 2, 1, 10);

    public LipSyncClip()
    {
        super();

        this.add(this.file);
        this.add(this.idle);
        this.add(this.shapes);
        this.add(this.preset);
        this.add(this.mode);
        this.add(this.part);
        this.add(this.sens);
        this.add(this.hold);

        this.title.set(ImpactAddon.LIPSYNC_LABEL);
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
