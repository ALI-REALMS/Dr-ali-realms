package com.alirealms.impactfx;

import mchorse.bbs_mod.camera.clips.CameraClip;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.settings.values.core.ValueTransform;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;
import mchorse.bbs_mod.utils.pose.Transform;

/** A 3D model imported from Blender (.obj + texture) placed in the world, on a replay or on one of its bones (weapons!). */
public class ModelClip extends CameraClip
{
    /** file name without extension in config/impactfx/models */
    public final ValueString model = new ValueString("model", "");
    /** optional texture file name (default: same name as the model, or the .mtl map_Kd) */
    public final ValueString texture = new ValueString("texture", "");
    /** 0 = fixed in the world, 1 = relative to a replay, 2 = attached to a bone of the replay (weapon) */
    public final ValueInt mode = new ValueInt("mode", 0, 0, 2);
    public final ValueInt actor = new ValueInt("actor", 1, 1, 64);
    public final ValueString bone = new ValueString("bone", "");
    public final ValueInt boneIndex = new ValueInt("boneIndex", 0, 0, 200);
    public final ValueFloat x = new ValueFloat("x", 0F, -100000F, 100000F);
    public final ValueFloat y = new ValueFloat("y", 0F, -100000F, 100000F);
    public final ValueFloat z = new ValueFloat("z", 0F, -100000F, 100000F);
    public final ValueFloat scale = new ValueFloat("scale", 1F, 0.01F, 100F);
    public final ValueTransform xform = new ValueTransform("xform", new Transform());
    /** spin around the vertical axis, degrees per tick */
    public final ValueFloat spin = new ValueFloat("spin", 0F, -90F, 90F);
    public final ValueInt fadeIn = new ValueInt("fadeIn", 0, 0, 500);
    public final ValueInt fadeOut = new ValueInt("fadeOut", 0, 0, 500);
    public final ValueInt tint = new ValueInt("tint", 0xFFFFFF);
    public final ValueFloat alpha = new ValueFloat("alpha", 1F, 0F, 1F);
    /** 1 = ignore world lighting (glowing) */
    public final ValueInt emissive = new ValueInt("emissive", 0, 0, 1);
    public final ValueInt placed = new ValueInt("placed", 0, 0, 1);

    public ModelClip()
    {
        super();

        this.add(this.model);
        this.add(this.texture);
        this.add(this.mode);
        this.add(this.actor);
        this.add(this.bone);
        this.add(this.boneIndex);
        this.add(this.x);
        this.add(this.y);
        this.add(this.z);
        this.add(this.scale);
        this.add(this.xform);
        this.add(this.spin);
        this.add(this.fadeIn);
        this.add(this.fadeOut);
        this.add(this.tint);
        this.add(this.alpha);
        this.add(this.emissive);
        this.add(this.placed);

        this.title.set(ImpactAddon.MODEL_LABEL);
        this.duration.set(60);
    }

    @Override
    protected void applyClip(ClipContext context, Position position)
    {}

    @Override
    protected Clip create()
    {
        return new ModelClip();
    }
}
