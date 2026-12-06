package com.alirealms.impactfx;

import mchorse.bbs_mod.camera.clips.CameraClip;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.settings.values.core.ValueTransform;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;
import mchorse.bbs_mod.utils.pose.Transform;

/** Stand-alone world effects that need no character: Matrix void (ground cracks, black world, green code rain). */
public class EffectClip extends CameraClip
{
    /** 0 = fixed in the world (X Y Z are world coordinates), 1 = on a replay (X Y Z are offsets) */
    /** 0 = Matrix void, 1..10 = the Free Game VFX particle effects */
    public final ValueInt fx = new ValueInt("fx", 0, 0, 20);
    public final ValueFloat size = new ValueFloat("size", 1F, 0.05F, 50F);
    public final ValueFloat yaw = new ValueFloat("yaw", 0F, -360F, 360F);
    public final ValueInt mode = new ValueInt("mode", 0, 0, 1);
    public final ValueInt actor = new ValueInt("actor", 1, 1, 64);
    public final ValueFloat x = new ValueFloat("x", 0F, -100000F, 100000F);
    public final ValueFloat y = new ValueFloat("y", 0F, -100000F, 100000F);
    public final ValueFloat z = new ValueFloat("z", 0F, -100000F, 100000F);
    public final ValueFloat radius = new ValueFloat("radius", 9F, 0.05F, 60F);
    public final ValueFloat height = new ValueFloat("height", 16F, 0.2F, 100F);
    public final ValueInt count = new ValueInt("count", 60, 1, 120);
    public final ValueFloat speed = new ValueFloat("speed", 1F, 0F, 10F);
    public final ValueFloat intensity = new ValueFloat("intensity", 1.2F, 0F, 3F);
    public final ValueInt seed = new ValueInt("seed", 3, 0, 9999);
    /** Matrix void on a replay: 0 the character just stays visible, 1-3 it also vanishes (top-down / slices / hologram) */
    public final ValueInt dissolve = new ValueInt("dissolve", 0, 0, 3);
    /** Sword Rain (fx 20) settings */
    /** Sword Rain: scales the whole effect together (radius, height, swords, giant sword, glow) */
    public final ValueFloat total = new ValueFloat("total", 1F, 0.05F, 30F);
    /** upper limit of the light, so a big or dense effect never burns the picture out */
    public final ValueFloat limit = new ValueFloat("limit", 1F, 0.05F, 2F);
    public final ValueInt swords = new ValueInt("swords", 500, 1, 4000);
    public final ValueFloat giantSize = new ValueFloat("giantSize", 1F, 0.1F, 10F);
    public final ValueInt circle = new ValueInt("circle", 1, 0, 1);
    public final ValueInt rain = new ValueInt("rain", 1, 0, 1);
    public final ValueInt giant = new ValueInt("giant", 1, 0, 1);
    public final ValueInt impact = new ValueInt("impact", 1, 0, 1);
    public final ValueInt wall = new ValueInt("wall", 1, 0, 1);
    public final ValueInt vortex = new ValueInt("vortex", 1, 0, 1);
    /** Sword Rain: move / rotate / scale of the whole effect */
    public final ValueTransform xform = new ValueTransform("xform", new Transform());
    public final ValueInt core = new ValueInt("core", 0xC8FFD0);
    public final ValueInt edge = new ValueInt("edge", 0x00FF41);
    /** set once the position was taken from the camera */
    public final ValueInt placed = new ValueInt("placed", 0, 0, 1);

    public EffectClip()
    {
        super();

        this.add(this.fx);
        this.add(this.size);
        this.add(this.yaw);
        this.add(this.mode);
        this.add(this.actor);
        this.add(this.x);
        this.add(this.y);
        this.add(this.z);
        this.add(this.radius);
        this.add(this.height);
        this.add(this.count);
        this.add(this.speed);
        this.add(this.intensity);
        this.add(this.seed);
        this.add(this.dissolve);
        this.add(this.total);
        this.add(this.limit);
        this.add(this.swords);
        this.add(this.giantSize);
        this.add(this.circle);
        this.add(this.rain);
        this.add(this.giant);
        this.add(this.impact);
        this.add(this.wall);
        this.add(this.vortex);
        this.add(this.xform);
        this.add(this.core);
        this.add(this.edge);
        this.add(this.placed);

        this.title.set(ImpactAddon.EFFECT_LABEL);
        this.duration.set(100);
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
