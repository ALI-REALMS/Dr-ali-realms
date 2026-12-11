package com.alirealms.animctl;

import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;

public class UIAnimCtlClip extends UIClip<AnimCtlClip>
{
    public UITextbox animModel, animNames, armBones, legBones, leftLeg, rightLeg, leftArm, rightArm, preset;
    public UIButton inPlaceBtn, restoreBtn, armMode, buildModel, track, generate, freeze, legsOnly;
    public UITrackpad animLegs, animArms, legScale, armAngle, armScale, part, legSpeed, legAmp, armSpeed, armAmp, armBase, seconds;

    public UIAnimCtlClip(AnimCtlClip clip, IUIClipsDelegate editor)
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

    private String trackLabel()
    {
        return this.clip.track.get() == 0 ? "Track: pose - click to change" : "Track: pose overlay (keeps the model's own pose) - click to change";
    }

    private String placeLabel()
    {
        return this.clip.inPlace.get() == 1 ? "Apply to: the model itself (backup kept, the form keeps all its settings) - click to change" : "Apply to: a copy named _custom (you must pick it in the form) - click to change";
    }

    private String armLabel()
    {
        String[] n = {"Arms: as the model has them", "Arms: STILL (only the legs move)", "Arms: swing bigger or smaller"};

        return n[this.clip.armMode.get()] + " - click to change";
    }

    private void regen()
    {
        String msg;

        try
        {
            msg = WalkGen.generate(this.clip);
        }
        catch (Throwable e)
        {
            msg = "Could not build the walk: " + e;
        }

        this.getContext().notifyInfo(IKey.raw(msg));
    }

    @Override
    protected void registerUI()
    {
        super.registerUI();

        AnimCtlClip c = this.clip;

        this.leftLeg = this.textbox(100, c.leftLeg);
        this.rightLeg = this.textbox(100, c.rightLeg);
        this.leftArm = this.textbox(100, c.leftArm);
        this.rightArm = this.textbox(100, c.rightArm);
        this.preset = this.textbox(100, c.preset);
        this.part = this.i(c.part, "Body part number (-1 = the character itself, 0 = first body part)", -1, 100);
        this.track = new UIButton(IKey.raw(this.trackLabel()), (bt) ->
        {
            c.track.set(c.track.get() == 0 ? 1 : 0);
            bt.label = IKey.raw(this.trackLabel());
        });
        this.legSpeed = this.f(c.legSpeed, "Legs: steps per second", 0.1, 8);
        this.legAmp = this.f(c.legAmp, "Legs: swing in degrees (0 = legs still)", 0, 90);
        this.armSpeed = this.f(c.armSpeed, "Arms: steps per second", 0.1, 8);
        this.armAmp = this.f(c.armAmp, "Arms: swing in degrees (0 = arms still)", 0, 90);
        this.armBase = this.f(c.armBase, "Arms: fixed angle in degrees", -180, 180);
        this.seconds = this.f(c.seconds, "Length of the walk in seconds", 0.5, 120);
        this.freeze = new UIButton(IKey.raw("Freeze the arms (swing 0)"), (bt) ->
        {
            c.armAmp.set(0F);
            this.armAmp.setValue(0);
        });
        this.legsOnly = new UIButton(IKey.raw("Same speed for the arms as the legs"), (bt) ->
        {
            c.armSpeed.set(c.legSpeed.get());
            this.armSpeed.setValue(c.legSpeed.get());
        });
        this.generate = new UIButton(IKey.raw("Build the walk preset"), (bt) -> this.regen());
        this.animModel = this.textbox(200, c.animModel);
        this.animNames = this.textbox(200, c.animNames);
        this.armBones = this.textbox(200, c.armBones);
        this.legBones = this.textbox(200, c.legBones);
        this.legScale = this.i(c.legScale, "Legs swing size in percent (100 = original)", 0, 400);
        this.animLegs = this.i(c.animLegs, "Legs and body speed in percent (100 = original)", 10, 400);
        this.animArms = this.i(c.animArms, "Arms speed in percent (100 = original)", 10, 400);
        this.armAngle = this.f(c.armAngle, "Still arms: angle in degrees", -180, 180);
        this.armScale = this.i(c.armScale, "Arms swing size in percent (arm mode 2)", 0, 300);
        this.armMode = new UIButton(IKey.raw(this.armLabel()), (bt) ->
        {
            c.armMode.set((c.armMode.get() + 1) % 3);
            bt.label = IKey.raw(this.armLabel());
        });
        this.inPlaceBtn = new UIButton(IKey.raw(this.placeLabel()), (bt) ->
        {
            c.inPlace.set(c.inPlace.get() == 1 ? 0 : 1);
            bt.label = IKey.raw(this.placeLabel());
        });
        this.restoreBtn = new UIButton(IKey.raw("Put the original animations back"), (bt) ->
            this.getContext().notifyInfo(IKey.raw(AnimEdit.restore(c))));
        this.buildModel = new UIButton(IKey.raw("Apply the changed animation to the model"), (bt) ->
            this.getContext().notifyInfo(IKey.raw(AnimEdit.build(c))));
    }

    @Override
    protected void registerPanels()
    {
        super.registerPanels();

        this.panels.add(this.section(IKey.raw("The model's own animations (running, sprinting...)"), this.animModel, this.animNames, this.armBones, this.legBones, this.animLegs, this.legScale, this.animArms, this.armMode, this.armAngle, this.armScale, this.inPlaceBtn, this.buildModel, this.restoreBtn));
        this.panels.add(this.section(IKey.raw("Bone names of the model (Model editor shows them)"), this.leftLeg, this.rightLeg, this.leftArm, this.rightArm));
        this.panels.add(this.section(IKey.raw("Where"), this.part, this.track));
        this.panels.add(this.section(IKey.raw("Legs"), this.legSpeed, this.legAmp));
        this.panels.add(this.section(IKey.raw("Arms"), this.armSpeed, this.armAmp, this.armBase, this.freeze, this.legsOnly));
        this.panels.add(this.section(IKey.raw("Preset name (saved to the BBS keyframe presets)"), this.seconds, this.preset, this.generate));
    }
}
