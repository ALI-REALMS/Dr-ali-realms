package com.alirealms.impactfx;

import mchorse.bbs_mod.camera.clips.CameraClip;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;

/** Domain FX: covers the whole world: no sun, no clouds, a new sky, the ground becomes a reflective moving sea, a black dome with a glowing ring. */
public class DomainClip extends CameraClip
{
    public static final String[] TYPES = {"Sea domain (dome + sea)", "Eye domain (energy star with eyes)"};

    /** 0 = sea domain, 1 = eye domain */
    public final ValueInt type = new ValueInt("domainType", 0, 0, 1);
    /** eye domain: size of the pattern (metres), height / side offset, distance behind the character, jaggedness, radius around the source that stays visible, brightness */
    public final ValueFloat size = new ValueFloat("size", 4F, 0.2F, 60F);
    public final ValueFloat height = new ValueFloat("height", 1F, -50F, 50F);
    public final ValueFloat side = new ValueFloat("side", 0F, -50F, 50F);
    public final ValueFloat depth = new ValueFloat("depth", 3F, 0.2F, 60F);
    public final ValueFloat jagged = new ValueFloat("jagged", 1F, 0F, 3F);
    public final ValueFloat keep = new ValueFloat("keep", 6F, 0.5F, 60F);
    public final ValueFloat bright = new ValueFloat("bright", 1.2F, 0F, 4F);
    /** 0 = fixed in the world (X Y Z are world coordinates), 1 = on a replay (X Y Z are offsets) */
    public final ValueInt mode = new ValueInt("mode", 1, 0, 1);
    public final ValueInt actor = new ValueInt("actor", 1, 1, 64);
    public final ValueFloat x = new ValueFloat("x", 0F, -100000F, 100000F);
    public final ValueFloat y = new ValueFloat("y", 0F, -100000F, 100000F);
    public final ValueFloat z = new ValueFloat("z", 0F, -100000F, 100000F);
    /** world fade 0..1 */
    public final ValueFloat mix = new ValueFloat("mix", 1F, 0F, 1F);
    /** dome opening 0..1 */
    public final ValueFloat open = new ValueFloat("open", 1F, 0F, 1F);
    /** 1 = the dome opens by itself during the first part of the clip */
    public final ValueInt autoOpen = new ValueInt("autoOpen", 1, 0, 1);
    /** angular radius of the dome in degrees */
    public final ValueFloat domeSize = new ValueFloat("domeSize", 13F, 1F, 60F);
    /** how high the dome centre sits over the horizon, degrees */
    public final ValueFloat domeRise = new ValueFloat("domeRise", 0F, -30F, 60F);
    /** height of the sea relative to the anchor's feet */
    public final ValueFloat ground = new ValueFloat("ground", 0F, -200F, 200F);
    public final ValueFloat hue = new ValueFloat("hue", 0F, -180F, 180F);
    public final ValueInt color = new ValueInt("color", 0x2A5CFF);
    public final ValueInt dark = new ValueInt("dark", 0x060C48);
    public final ValueFloat cloud = new ValueFloat("cloud", 1F, 0F, 2F);
    /** metres over the sea above which any surface counts as sky/cloud and is hidden */
    public final ValueFloat cloudCeil = new ValueFloat("cloudCeil", 60F, 5F, 500F);
    public final ValueInt hideClouds = new ValueInt("hideClouds", 1, 0, 1);
    public final ValueFloat wave = new ValueFloat("wave", 1F, 0F, 4F);
    public final ValueFloat waveSpeed = new ValueFloat("waveSpeed", 1F, 0F, 6F);
    public final ValueFloat ripples = new ValueFloat("ripples", 1F, 0F, 4F);
    public final ValueFloat reflection = new ValueFloat("reflection", 1F, 0F, 1.5F);
    public final ValueFloat ringSize = new ValueFloat("ringSize", 1.9F, 1.1F, 4F);
    public final ValueFloat glow = new ValueFloat("glow", 1F, 0F, 2F);
    public final ValueFloat ringBright = new ValueFloat("ringBright", 1F, 0F, 3F);
    public final ValueFloat skyBright = new ValueFloat("skyBright", 1F, 0.1F, 3F);
    public final ValueFloat domeDark = new ValueFloat("domeDark", 1F, 0F, 1F);
    /** light mist over the sea and at the horizon */
    public final ValueFloat fog = new ValueFloat("fog", 0.5F, 0F, 2F);
    /** world change animation: a wave of the new world spreads from the source over the old one (0..1 = how far) */
    public final ValueFloat reveal = new ValueFloat("reveal", 1F, 0F, 1F);
    public final ValueInt autoReveal = new ValueInt("autoReveal", 1, 0, 1);
    /** part of the clip (0..1) that the spreading wave takes */
    public final ValueFloat revealTime = new ValueFloat("revealTime", 0.3F, 0.02F, 1F);
    public final ValueFloat speed = new ValueFloat("speed", 1F, 0F, 10F);

    public DomainClip()
    {
        super();

        this.add(this.type);
        this.add(this.size);
        this.add(this.height);
        this.add(this.side);
        this.add(this.depth);
        this.add(this.jagged);
        this.add(this.keep);
        this.add(this.bright);
        this.add(this.mode);
        this.add(this.actor);
        this.add(this.x);
        this.add(this.y);
        this.add(this.z);
        this.add(this.mix);
        this.add(this.open);
        this.add(this.autoOpen);
        this.add(this.domeSize);
        this.add(this.domeRise);
        this.add(this.ground);
        this.add(this.hue);
        this.add(this.color);
        this.add(this.dark);
        this.add(this.cloud);
        this.add(this.cloudCeil);
        this.add(this.hideClouds);
        this.add(this.wave);
        this.add(this.waveSpeed);
        this.add(this.ripples);
        this.add(this.reflection);
        this.add(this.ringSize);
        this.add(this.glow);
        this.add(this.ringBright);
        this.add(this.skyBright);
        this.add(this.domeDark);
        this.add(this.fog);
        this.add(this.reveal);
        this.add(this.autoReveal);
        this.add(this.revealTime);
        this.add(this.speed);

        this.title.set(ImpactAddon.DOMAIN_LABEL);
        this.duration.set(100);
    }

    @Override
    protected void applyClip(ClipContext context, Position position)
    {}

    @Override
    protected Clip create()
    {
        return new DomainClip();
    }
}
