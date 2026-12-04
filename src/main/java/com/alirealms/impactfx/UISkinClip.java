package com.alirealms.impactfx;

import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UIColor;
import mchorse.bbs_mod.ui.framework.elements.input.UITexturePicker;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;

public class UISkinClip extends UIClip<SkinClip>
{
    public UITrackpad actor, tween, flashWidth, emissionPct, block, spread, originX, originY, seed;
    public UIToggle flash, emission;
    public UIColor flashColor;
    public UITextbox toPath, fromPath;
    public UIButton pickTo, pickFrom, clearFrom, statusBtn;

    public UISkinClip(SkinClip clip, IUIClipsDelegate editor)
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

    private static String name(String prefix, Link link)
    {
        return prefix + (link == null ? "(none)" : link.toString());
    }

    @Override
    protected void registerUI()
    {
        super.registerUI();

        SkinClip c = this.clip;

        this.actor = this.i(c.actor, "Replay number (the character that changes)", 1, 64);
        this.tween = this.i(c.tween, "Tween 0 Color fade|1 Pixel dissolve", 0, 1);

        this.pickTo = new UIButton(IKey.raw(name("To skin: ", c.to.get())), (b) ->
            UITexturePicker.open(this.getContext(), c.to.get(), (l) ->
            {
                if (l != null && l.path != null && l.path.endsWith("error.png"))
                {
                    return;   /* BBS's "missing texture": not a real skin */
                }

                c.to.set(l);
                this.pickTo.label = IKey.raw(name("To skin: ", l));
            }));
        this.pickFrom = new UIButton(IKey.raw(name("From skin: ", c.from.get())), (b) ->
            UITexturePicker.open(this.getContext(), c.from.get(), (l) ->
            {
                if (l != null && l.path != null && l.path.endsWith("error.png"))
                {
                    return;
                }

                c.from.set(l);
                this.pickFrom.label = IKey.raw(name("From skin: ", l));
            }));
        this.clearFrom = new UIButton(IKey.raw("From skin = what it wears now"), (b) ->
        {
            c.from.set(null);
            this.pickFrom.label = IKey.raw(name("From skin: ", null));
        });

        this.toPath = this.textbox(300, c.toPath);
        this.fromPath = this.textbox(300, c.fromPath);
        this.toPath.tooltip(IKey.raw("Or type the path of the new skin, e.g. assets:textures/skin.png"));
        this.fromPath.tooltip(IKey.raw("Or type the path of the starting skin"));
        this.statusBtn = new UIButton(IKey.raw("status"), (b) -> {});
        this.flash = this.toggle(IKey.raw("Dissipate flash"), c.flash);
        this.flashColor = this.color(c.flashColor);
        this.flashWidth = this.f(c.flashWidth, "Flash length", 0.02, 0.6);
        this.emission = this.toggle(IKey.raw("Flash emission (bright)"), c.emission);
        this.emissionPct = this.i(c.emissionPct, "Emission (%)", 0, 100);
        this.block = this.i(c.block, "Pixel block size (texels)", 1, 32);
        this.spread = this.f(c.spread, "Spread intensity 0 random | 1 wave from origin", 0, 1);
        this.originX = this.f(c.originX, "Spread origin X (0..1 of the texture)", 0, 1);
        this.originY = this.f(c.originY, "Spread origin Y (0..1 of the texture)", 0, 1);
        this.seed = this.i(c.seed, "Seed", 0, 9999);
    }

    @Override
    protected void registerPanels()
    {
        super.registerPanels();

        this.panels.add(this.section(IKey.raw("Character"), this.actor));
        this.panels.add(this.section(IKey.raw("Skins (pick ANY texture)"), this.pickTo, this.toPath, this.pickFrom, this.fromPath, this.clearFrom, this.statusBtn));
        this.panels.add(this.section(IKey.raw("Transition"), this.tween, this.block, this.spread, this.originX, this.originY, this.seed));
        this.panels.add(this.section(IKey.raw("Flash"), this.flash, this.flashColor, this.flashWidth, this.emission, this.emissionPct));
    }

    @Override
    public void render(mchorse.bbs_mod.ui.framework.UIContext context)
    {
        if (this.statusBtn != null)
        {
            this.statusBtn.label = IKey.raw("status: " + com.alirealms.impactfx.client.SkinRenderer.status);
        }

        super.render(context);
    }

    @Override
    public void fillData()
    {
        super.fillData();

        if (this.pickTo != null)
        {
            this.pickTo.label = IKey.raw(name("To skin: ", this.clip.to.get()));
            this.pickFrom.label = IKey.raw(name("From skin: ", this.clip.from.get()));
        }
    }
}
