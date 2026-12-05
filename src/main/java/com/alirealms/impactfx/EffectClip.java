package com.alirealms.impactfx;

import mchorse.bbs_mod.camera.clips.CameraClip;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.settings.values.core.ValueTransform;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;
import mchorse.bbs_mod.utils.pose.Transform;

/**
 * ALI effect fx: stand-alone cinematic world effects.
 * fx 0 = Sword Rain (inspired by the "Sword Rain" skill of the God Wand mod by HyIsNoob, MIT code; visuals re-made procedurally).
 */
public class EffectClip extends CameraClip
{
    public static final String[] TYPES = {"Sword Rain"};

    public final ValueInt fx = new ValueInt("fx", 0, 0, 0);
    /** 0 = attached to a replay, 1 = free in the world (Offset X/Y/Z are world coordinates) */
    public final ValueInt free = new ValueInt("free", 1, 0, 1);
    public final ValueInt actor = new ValueInt("actor", 1, 1, 64);
    public final ValueFloat offX = new ValueFloat("offX", 0F, -100000F, 100000F);
    public final ValueFloat offY = new ValueFloat("offY", 0F, -100000F, 100000F);
    public final ValueFloat offZ = new ValueFloat("offZ", 0F, -100000F, 100000F);
    public final ValueTransform xform = new ValueTransform("xform", new Transform());
    /** radius of the rain area (metres) */
    public final ValueFloat radius = new ValueFloat("radius", 14F, 0.5F, 200F);
    /** height of the rune circle in the sky */
    public final ValueFloat height = new ValueFloat("height", 24F, 2F, 300F);
    /** size of one sword */
    public final ValueFloat scale = new ValueFloat("scale", 1F, 0.1F, 20F);
    public final ValueInt count = new ValueInt("count", 500, 1, 4000);
    public final ValueFloat speed = new ValueFloat("speed", 1F, 0.1F, 10F);
    public final ValueFloat intensity = new ValueFloat("intensity", 1.2F, 0F, 3F);
    public final ValueInt seed = new ValueInt("seed", 7, 0, 9999);
    /** scenes: 1 = on */
    public final ValueInt circle = new ValueInt("circle", 1, 0, 1);
    public final ValueInt rain = new ValueInt("rain", 1, 0, 1);
    public final ValueInt giant = new ValueInt("giant", 1, 0, 1);
    public final ValueInt impact = new ValueInt("impact", 1, 0, 1);
    public final ValueInt wall = new ValueInt("wall", 1, 0, 1);
    public final ValueInt vortex = new ValueInt("vortex", 1, 0, 1);
    public final ValueFloat giantSize = new ValueFloat("giantSize", 1F, 0.1F, 10F);
    public final ValueInt core = new ValueInt("core", 0xFFF1B0);
    public final ValueInt edge = new ValueInt("edge", 0xFFA81E);

    public EffectClip()
    {
        super();

        this.add(this.fx);
        this.add(this.free);
        this.add(this.actor);
        this.add(this.offX);
        this.add(this.offY);
        this.add(this.offZ);
        this.add(this.xform);
        this.add(this.radius);
        this.add(this.height);
        this.add(this.scale);
        this.add(this.count);
        this.add(this.speed);
        this.add(this.intensity);
        this.add(this.seed);
        this.add(this.circle);
        this.add(this.rain);
        this.add(this.giant);
        this.add(this.impact);
        this.add(this.wall);
        this.add(this.vortex);
        this.add(this.giantSize);
        this.add(this.core);
        this.add(this.edge);

        this.title.set(ImpactAddon.EFFECT_LABEL);
        this.duration.set(120);
    }

    @Override
    protected void applyClip(ClipContext context, Position position)
    {}

    @Override
    protected Clip create()
    {
        return new EffectClip();
    }
}
