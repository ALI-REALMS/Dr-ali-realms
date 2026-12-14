package com.alirealms.animctl;

import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;

public class UIWeaponClip extends UIClip<WeaponClip>
{
    public UIButton prev, next, generate, reloadBtn, armsBtn, raiseBtn, inBtn, casingBtn, sourceBtn, flipBtn, debugBtn;
    public UITextbox rightArm, leftArm, rightElbow, leftElbow, preset, bodyBone, headBone, gunBone;
    public UITrackpad actor, part, shots, rate, delay, recoil, mag, reloadLen, shake, flash, light, casingSize;

    public UIWeaponClip(WeaponClip clip, IUIClipsDelegate editor)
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

    private String weaponLabel()
    {
        return "Weapon: " + WeaponDefs.get(this.clip.weapon.get()).label;
    }

    private String dirLabel()
    {
        String[] n = {"automatic (away from the holder)", "model -Z", "model +Z", "model -X", "model +X", "model +Y", "model -Y"};

        return "Flame direction (click to change): " + n[Math.max(0, Math.min(6, this.clip.flip.get()))];
    }

    private void cycle(int d)
    {
        int n = WeaponDefs.ALL.length;

        this.clip.weapon.set((this.clip.weapon.get() + d + n) % n);
        this.prev.label = IKey.raw("< " + this.weaponLabel());
        this.next.label = IKey.raw("Next weapon >");
    }

    private void toggle(UIButton bt, ValueInt v, String on, String off)
    {
        v.set(v.get() == 1 ? 0 : 1);
        bt.label = IKey.raw(v.get() == 1 ? on : off);
    }

    @Override
    protected void registerUI()
    {
        super.registerUI();

        WeaponClip c = this.clip;

        this.prev = new UIButton(IKey.raw("< " + this.weaponLabel()), (bt) -> this.cycle(-1));
        this.next = new UIButton(IKey.raw("Next weapon >"), (bt) -> this.cycle(1));
        this.actor = this.i(c.actor, "Replay number (the character that holds it)", 1, 64);
        this.part = this.i(c.part, "Body part number of the weapon (0 = first, -1 = the form itself)", -1, 100);
        this.shots = this.i(c.shots, "Number of shots (0 = keeps firing until the clip ends)", 0, 2000);
        this.rate = this.i(c.rate, "Ticks between shots (0 = the real speed of this weapon)", 0, 80);
        this.delay = this.i(c.delay, "Ticks before the first shot", 0, 400);
        this.recoil = this.f(c.recoil, "Recoil (0 = none)", 0, 4);
        this.mag = this.i(c.mag, "Rounds in the magazine (0 = the real size of this weapon)", 0, 500);
        this.reloadLen = this.i(c.reloadLen, "Reload length in ticks (0 = the real time of this weapon)", 0, 400);
        this.shake = this.f(c.shake, "Shake of body, head, arms and weapon at each shot (0 = none)", 0, 4);
        this.reloadBtn = new UIButton(IKey.raw(c.reload.get() == 1 ? "Reload when the magazine is empty: ON" : "Reload when the magazine is empty: off"), (bt) -> this.toggle(bt, c.reload, "Reload when the magazine is empty: ON", "Reload when the magazine is empty: off"));
        this.bodyBone = this.textbox(100, c.bodyBone);
        this.headBone = this.textbox(100, c.headBone);
        this.gunBone = this.textbox(100, c.gunBone);
        this.flash = this.f(c.flash, "Muzzle flash size (0 = none)", 0, 6);
        this.light = this.f(c.light, "Night light size (glow, beam, lit ground; 0 = none)", 0, 8);
        this.casingSize = this.f(c.casingSize, "Shell casing size", 0.2, 8);
        this.casingBtn = new UIButton(IKey.raw(c.casings.get() == 1 ? "Shell casings: ON" : "Shell casings: off"), (bt) -> this.toggle(bt, c.casings, "Shell casings: ON", "Shell casings: off"));
        this.sourceBtn = new UIButton(IKey.raw(c.source.get() == 1 ? "Flash point: pivot of the bone" : "Flash point: model point"), (bt) -> this.toggle(bt, c.source, "Flash point: pivot of the bone", "Flash point: model point"));
        this.flipBtn = new UIButton(IKey.raw(this.dirLabel()), (bt) ->
        {
            c.flip.set((c.flip.get() + 1) % 7);
            bt.label = IKey.raw(this.dirLabel());
        });
        this.debugBtn = new UIButton(IKey.raw(c.debug.get() == 1 ? "Test marker: ON (red point = muzzle)" : "Test marker: off"), (bt) -> this.toggle(bt, c.debug, "Test marker: ON (red point = muzzle)", "Test marker: off"));
        this.armsBtn = new UIButton(IKey.raw(c.arms.get() == 1 ? "Arms hold the weapon: ON" : "Arms hold the weapon: off"), (bt) -> this.toggle(bt, c.arms, "Arms hold the weapon: ON", "Arms hold the weapon: off"));
        this.raiseBtn = new UIButton(IKey.raw("Arms lift: click if they go backwards"), (bt) -> c.raiseSign.set(c.raiseSign.get() >= 0 ? -1 : 1));
        this.inBtn = new UIButton(IKey.raw("Arms turn in: click if they turn outwards"), (bt) -> c.inSign.set(c.inSign.get() >= 0 ? -1 : 1));
        this.rightArm = this.textbox(100, c.rightArm);
        this.leftArm = this.textbox(100, c.leftArm);
        this.rightElbow = this.textbox(100, c.rightElbow);
        this.leftElbow = this.textbox(100, c.leftElbow);
        this.preset = this.textbox(100, c.preset);
        this.generate = new UIButton(IKey.raw("Build the preset (hold, shots, reload)"), (bt) ->
        {
            String msg;

            try
            {
                msg = WeaponGen.generate(c);
            }
            catch (Throwable e)
            {
                msg = "Could not build the preset: " + e;
            }

            this.getContext().notifyInfo(IKey.raw(msg));
        });
    }

    @Override
    protected void registerPanels()
    {
        super.registerPanels();

        this.panels.add(this.section(IKey.raw("Weapon"), this.prev, this.next, this.actor, this.part));
        this.panels.add(this.section(IKey.raw("Shots and reload"), this.shots, this.rate, this.delay, this.recoil, this.reloadBtn, this.mag, this.reloadLen, this.shake));
        this.panels.add(this.section(IKey.raw("Flash, light and casings (drawn while the clip plays; flame textures: space88engineer, CC-BY 4.0)"), this.flash, this.light, this.casingBtn, this.casingSize, this.debugBtn, this.sourceBtn, this.flipBtn));
        this.panels.add(this.section(IKey.raw("Arms (bone names of the character model)"), this.armsBtn, this.raiseBtn, this.inBtn, this.rightArm, this.rightElbow, this.leftArm, this.leftElbow, this.bodyBone, this.headBone, this.gunBone));
        this.panels.add(this.section(IKey.raw("Preset name (saved to the BBS keyframe presets)"), this.preset, this.generate));
    }
}
