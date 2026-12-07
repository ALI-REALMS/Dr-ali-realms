package com.alirealms.impactfx;

import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.UIColor;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;

public class UIDomainClip extends UIClip<DomainClip>
{
    private UIButton source, pick, prevBtn, nextBtn;
    private mchorse.bbs_mod.ui.framework.elements.UISection typeSec, eyeSec, seaSec;
    public UITrackpad mode, actor, x, y, z, mix, open, autoOpen, domeSize, domeRise, ground, hue, cloud, cloudCeil, hideClouds, wave, waveSpeed, ripples, reflection, ringSize, glow, ringBright, skyBright, domeDark, speed, size, height, side, depth, jagged, keep, bright, fog, reveal, autoReveal, revealTime;
    public UIColor color, dark;

    public UIDomainClip(DomainClip clip, IUIClipsDelegate editor)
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

    /** previous / next domain type */
    private void step(int dir)
    {
        DomainClip c = this.clip;
        UIButton bt = this.pick;

            int k = (c.type.get() + dir + DomainClip.TYPES.length) % DomainClip.TYPES.length;

            c.type.set(k);
            c.color.set(k == 1 ? 0x1AD9FF : 0x2A5CFF);
            c.dark.set(k == 1 ? 0x00061A : 0x060C48);
            this.fillData();
            bt.label = IKey.raw("Type (click = next): " + DomainClip.TYPES[k]);
            this.refreshSections();
    }

    @Override
    protected void registerUI()
    {
        super.registerUI();

        DomainClip c = this.clip;

        this.pick = new UIButton(IKey.raw("Type (click = next): " + DomainClip.TYPES[c.type.get()]), (bt) -> this.step(1));
        this.prevBtn = new UIButton(IKey.raw("<  previous type"), (bt) -> this.step(-1));
        this.nextBtn = new UIButton(IKey.raw("next type  >"), (bt) -> this.step(1));
        this.size = this.f(c.size, "Eye domain: Size", 0.2, 60);
        this.height = this.f(c.height, "Eye domain: Height", -50, 50);
        this.side = this.f(c.side, "Eye domain: Side", -50, 50);
        this.depth = this.f(c.depth, "Eye domain: Depth (behind the character)", 0.2, 60);
        this.jagged = this.f(c.jagged, "Eye domain: Jaggedness", 0, 3);
        this.keep = this.f(c.keep, "Eye domain: character radius that stays visible (max 1.1)", 0.5, 60);
        this.bright = this.f(c.bright, "Eye domain: Brightness", 0, 4);
        this.fog = this.f(c.fog, "Light fog", 0, 2);
        this.reveal = this.f(c.reveal, "Change wave: how far it spread (0..1)", 0, 1);
        this.autoReveal = this.i(c.autoReveal, "Change wave: automatic 0/1", 0, 1);
        this.revealTime = this.f(c.revealTime, "Change wave: part of the clip it takes", 0.02, 1);
        this.source = ReplayPicker.create(this, this.editor, c.actor, c.mode, 1, 0, () ->
        {
            c.x.set(0F);
            c.y.set(0F);
            c.z.set(0F);
            this.fillData();
        }, null);
        this.mode = this.i(c.mode, "Place 0 fixed in the world | 1 on a replay", 0, 1);
        this.actor = this.i(c.actor, "Replay number (place mode 1)", 1, 64);
        this.x = this.f(c.x, "X (mode 1: offset)", -100000, 100000);
        this.y = this.f(c.y, "Y (mode 1: offset)", -100000, 100000);
        this.z = this.f(c.z, "Z (mode 1: offset)", -100000, 100000);
        this.mix = this.f(c.mix, "Mix (0 = normal world, 1 = full domain)", 0, 1);
        this.open = this.f(c.open, "Open (dome + ring opening)", 0, 1);
        this.autoOpen = this.i(c.autoOpen, "Auto open 0/1 (opens by itself at the start)", 0, 1);
        this.domeSize = this.f(c.domeSize, "Dome size (degrees)", 1, 60);
        this.domeRise = this.f(c.domeRise, "Dome rise (degrees over the horizon)", -30, 60);
        this.ground = this.f(c.ground, "Ground level (sea height, from the feet)", -200, 200);
        this.hue = this.f(c.hue, "Hue (degrees)", -180, 180);
        this.cloud = this.f(c.cloud, "Sky clouds amount", 0, 2);
        this.cloudCeil = this.f(c.cloudCeil, "Hide everything higher than (m over the sea)", 5, 500);
        this.hideClouds = this.i(c.hideClouds, "Hide the real clouds 0/1", 0, 1);
        this.wave = this.f(c.wave, "Waves strength", 0, 4);
        this.waveSpeed = this.f(c.waveSpeed, "Waves speed", 0, 6);
        this.ripples = this.f(c.ripples, "Ripple rings around the source", 0, 4);
        this.reflection = this.f(c.reflection, "Reflection strength", 0, 1.5);
        this.ringSize = this.f(c.ringSize, "Ring size (x dome)", 1.1, 4);
        this.glow = this.f(c.glow, "Glow between dome and ring", 0, 2);
        this.ringBright = this.f(c.ringBright, "Ring brightness", 0, 3);
        this.skyBright = this.f(c.skyBright, "Sky brightness", 0.1, 3);
        this.domeDark = this.f(c.domeDark, "Dome darkness", 0, 1);
        this.speed = this.f(c.speed, "Speed", 0, 10);
        this.color = this.color(c.color);
        this.dark = this.color(c.dark);
    }

    /** each domain type has its own menu: only the one of the selected type is shown */
    private void refreshSections()
    {
        if (this.typeSec == null)
        {
            return;
        }

        for (mchorse.bbs_mod.ui.framework.elements.UISection sec : new mchorse.bbs_mod.ui.framework.elements.UISection[] {this.eyeSec, this.seaSec})
        {
            if (sec.hasParent())
            {
                sec.removeFromParent();
            }
        }

        this.panels.addAfter(this.typeSec, this.clip.type.get() == 1 ? this.eyeSec : this.seaSec);
        this.panels.resize();
    }

    @Override
    protected void registerPanels()
    {
        super.registerPanels();

        this.typeSec = this.section(IKey.raw("Type"), this.pick, this.prevBtn, this.nextBtn);
        this.eyeSec = this.section(IKey.raw("Eye domain"), this.size, this.height, this.side, this.depth, this.jagged, this.keep, this.bright);
        this.seaSec = this.section(IKey.raw("Sea"), this.wave, this.waveSpeed, this.ripples, this.reflection);
        this.panels.add(this.typeSec);
        this.panels.add(this.section(IKey.raw("Place"), this.source, this.mode, this.actor, this.x, this.y, this.z, this.ground));
        this.panels.add(this.section(IKey.raw("Domain"), this.mix, this.open, this.autoOpen, this.domeSize, this.domeRise, this.ringSize, this.glow, this.ringBright, this.domeDark, this.speed));
        this.panels.add(this.section(IKey.raw("World change animation"), this.autoReveal, this.revealTime, this.reveal));
        this.panels.add(this.section(IKey.raw("Sky"), this.hue, this.skyBright, this.cloud, this.cloudCeil, this.hideClouds, this.fog));
        this.panels.add(this.section(IKey.raw("Main color"), this.color));
        this.panels.add(this.section(IKey.raw("Dark color"), this.dark));
        this.refreshSections();
    }
}
