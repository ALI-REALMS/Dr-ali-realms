package com.alirealms.impactfx;

import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.framework.elements.input.UIColor;
import mchorse.bbs_mod.ui.framework.elements.input.UIPropTransform;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;

public class UIEffectClip extends UIClip<EffectClip>
{
    public UITrackpad fx, free, actor, offX, offY, offZ, radius, height, scale, count, speed, intensity, seed, circle, rain, giant, impact, wall, vortex, giantSize;
    public UIPropTransform xform;
    public UIColor core, edge;

    public UIEffectClip(EffectClip clip, IUIClipsDelegate editor)
    {
        super(clip, editor);
    }

    private UITrackpad f(ValueFloat v, String label, double min, double max)
    {
        return this.trackpad(v).limit(min, max).forcedLabel(IKey.raw(label));
    }

    private UITrackpad i(ValueInt v, String label, int min, int max)
    {
        return this.trackpad(v).limit(min, max).integer().forcedLabel(IKey.raw(label));
    }

    @Override
    protected void registerUI()
    {
        super.registerUI();

        EffectClip c = this.clip;

        this.fx = this.i(c.fx, "Effect 0 Sword Rain", 0, 0);
        this.free = this.i(c.free, "0 Attached to replay | 1 Free in world", 0, 1);
        this.actor = this.i(c.actor, "Replay number (when attached)", 1, 64);
        this.offX = this.f(c.offX, "X (world, or offset)", -100000, 100000);
        this.offY = this.f(c.offY, "Y (world, or offset)", -100000, 100000);
        this.offZ = this.f(c.offZ, "Z (world, or offset)", -100000, 100000);
        this.xform = this.transform(c.xform);
        this.radius = this.f(c.radius, "Rain radius", 0.5, 200);
        this.height = this.f(c.height, "Rune circle height", 2, 300);
        this.scale = this.f(c.scale, "Sword size", 0.1, 20);
        this.count = this.i(c.count, "Sword count", 1, 4000);
        this.speed = this.f(c.speed, "Speed", 0.1, 10);
        this.intensity = this.f(c.intensity, "Brightness", 0, 3);
        this.seed = this.i(c.seed, "Seed", 0, 9999);
        this.circle = this.i(c.circle, "Scene: rune circle 0/1", 0, 1);
        this.rain = this.i(c.rain, "Scene: sword rain 0/1", 0, 1);
        this.giant = this.i(c.giant, "Scene: giant sword 0/1", 0, 1);
        this.impact = this.i(c.impact, "Scene: impact (rings, sparks, beam) 0/1", 0, 1);
        this.wall = this.i(c.wall, "Scene: sword dome wall 0/1", 0, 1);
        this.vortex = this.i(c.vortex, "Scene: sword vortex (after impact) 0/1", 0, 1);
        this.giantSize = this.f(c.giantSize, "Giant sword size", 0.1, 10);
        this.core = this.color(c.core);
        this.edge = this.color(c.edge);
    }

    @Override
    protected void registerPanels()
    {
        super.registerPanels();

        this.panels.add(this.section(IKey.raw("Effect"), this.fx, this.free, this.actor, this.offX, this.offY, this.offZ));
        this.panels.add(this.section(IKey.raw("Transform"), this.xform));
        this.panels.add(this.section(IKey.raw("Scenes"), this.circle, this.rain, this.giant, this.impact, this.wall, this.vortex));
        this.panels.add(this.section(IKey.raw("Core color"), this.core));
        this.panels.add(this.section(IKey.raw("Edge color"), this.edge));
        this.panels.add(this.section(IKey.raw("Shape"), this.radius, this.height, this.scale, this.giantSize, this.count, this.speed, this.intensity, this.seed));
    }
}
