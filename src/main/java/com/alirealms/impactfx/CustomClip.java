package com.alirealms.impactfx;

import mchorse.bbs_mod.camera.clips.CameraClip;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;

/** Custom block effects: ready-to-place blocks with the Minecraft break (crack) animation. */
public class CustomClip extends CameraClip
{
    /** block id, e.g. minecraft:stone */
    public final ValueString block = new ValueString("block", "minecraft:stone");
    /** block it turns into when endMode = 2 */
    public final ValueString toBlock = new ValueString("toBlock", "minecraft:cobblestone");
    /** 0 = stay cracked, 1 = vanish, 2 = turn into toBlock, 3 = shatter (fly apart) */
    public final ValueInt endMode = new ValueInt("endMode", 0, 0, 3);
    /** 0 = in front of the camera (default), 1 = world coordinates, 2 = relative to a replay */
    public final ValueInt mode = new ValueInt("mode", 1, 0, 2);
    /** mode 0: distance in front of the camera */
    public final ValueFloat distance = new ValueFloat("distance", 4F, 0.5F, 100F);
    /** mode 2: replay number */
    public final ValueInt actor = new ValueInt("actor", 1, 1, 64);
    public final ValueFloat x = new ValueFloat("x", 0F, -100000F, 100000F);
    public final ValueFloat y = new ValueFloat("y", 0F, -100000F, 100000F);
    public final ValueFloat z = new ValueFloat("z", 0F, -100000F, 100000F);
    public final ValueFloat yaw = new ValueFloat("yaw", 0F, -360F, 360F);
    public final ValueFloat scale = new ValueFloat("scale", 1F, 0.05F, 20F);
    /** blocks along X / Y / Z */
    public final ValueInt cols = new ValueInt("cols", 1, 1, 24);
    public final ValueInt layers = new ValueInt("layers", 1, 1, 24);
    public final ValueInt rows = new ValueInt("rows", 1, 1, 24);
    public final ValueFloat spacing = new ValueFloat("spacing", 1F, 0.1F, 10F);
    /** ticks after the clip starts before the cracks begin */
    public final ValueInt startDelay = new ValueInt("startDelay", 0, 0, 2000);
    /** ticks the cracks need to grow from nothing to fully broken (0 = until the clip ends) */
    public final ValueInt breakTime = new ValueInt("breakTime", 20, 0, 2000);
    /** 0 linear, 1 slow then fast, 2 fast then slow */
    public final ValueInt curve = new ValueInt("curve", 0, 0, 2);
    /** 0..1: each block starts its cracks at a different moment */
    public final ValueFloat stagger = new ValueFloat("stagger", 0F, 0F, 1F);
    /** -2 = no cracks, -1 = animate the cracks, 0..9 = hold this crack stage */
    public final ValueInt stage = new ValueInt("stage", -2, -2, 9);
    public final ValueFloat shake = new ValueFloat("shake", 0F, 0F, 1F);
    /** shatter: ticks the pieces fly and how fast */
    public final ValueInt debrisTime = new ValueInt("debrisTime", 14, 1, 200);
    public final ValueFloat burst = new ValueFloat("burst", 1F, 0F, 10F);
    /** 1 = place real blocks in the world (singleplayer) so they can be mined with a pickaxe */
    public final ValueInt real = new ValueInt("real", 0, 0, 1);
    /** set once the position was taken from the camera */
    public final ValueInt placed = new ValueInt("placed", 0, 0, 1);
    /** experience dropped when a real block breaks */
    public final ValueInt xp = new ValueInt("xp", 3, 0, 100);
    /** replay number that swings its arm (mining) while the cracks grow, 0 = off */
    public final ValueInt swingActor = new ValueInt("swingActor", 0, 0, 64);
    public final ValueInt swingEvery = new ValueInt("swingEvery", 6, 2, 40);
    public final ValueInt seed = new ValueInt("seed", 3, 0, 9999);

    public CustomClip()
    {
        super();

        this.add(this.block);
        this.add(this.toBlock);
        this.add(this.endMode);
        this.add(this.mode);
        this.add(this.distance);
        this.add(this.actor);
        this.add(this.x);
        this.add(this.y);
        this.add(this.z);
        this.add(this.yaw);
        this.add(this.scale);
        this.add(this.cols);
        this.add(this.layers);
        this.add(this.rows);
        this.add(this.spacing);
        this.add(this.startDelay);
        this.add(this.breakTime);
        this.add(this.curve);
        this.add(this.stagger);
        this.add(this.stage);
        this.add(this.shake);
        this.add(this.debrisTime);
        this.add(this.burst);
        this.add(this.real);
        this.add(this.placed);
        this.add(this.xp);
        this.add(this.swingActor);
        this.add(this.swingEvery);
        this.add(this.seed);

        this.title.set(ImpactAddon.CUSTOM_LABEL + "");
        this.duration.set(60);
    }

    @Override
    protected void applyClip(ClipContext context, Position position)
    {}

    @Override
    protected Clip create()
    {
        return new CustomClip();
    }
}
