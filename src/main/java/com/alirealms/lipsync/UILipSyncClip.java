package com.alirealms.lipsync;

import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;

public class UILipSyncClip extends UIClip<LipSyncClip>
{
    public UITextbox file, idle, names, modelPath, shapes, preset;
    public UIButton mode, generate;
    public UITrackpad part, sens, hold, skip;

    public UILipSyncClip(LipSyncClip clip, IUIClipsDelegate editor)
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

    private String modeLabel()
    {
        return this.clip.mode.get() == 0 ? "Mode: texture (Mouth model) - click to change" : "Mode: pose (Mouth RIG) - click to change";
    }

    @Override
    protected void registerUI()
    {
        super.registerUI();

        LipSyncClip c = this.clip;

        this.file = this.textbox(200, c.file);
        this.idle = this.textbox(100, c.idle);
        this.names = this.textbox(300, c.names);
        this.modelPath = this.textbox(300, c.modelPath);
        this.shapes = this.textbox(300, c.shapes);
        this.preset = this.textbox(100, c.preset);
        this.mode = new UIButton(IKey.raw(this.modeLabel()), (bt) ->
        {
            c.mode.set(c.mode.get() == 0 ? 1 : 0);
            bt.label = IKey.raw(this.modeLabel());
        });
        this.part = this.i(c.part, "Mouth body part number (0 = first)", 0, 100);
        this.sens = this.f(c.sens, "Sensitivity (higher = the mouth opens on quieter sounds)", 0.2, 5);
        this.hold = this.i(c.hold, "Shortest time of a shape (ticks)", 1, 10);
        this.skip = this.i(c.skip, "Ticks cut from the start (-1 = cut the silence, 0 = none)", -1, 2000);
        this.generate = new UIButton(IKey.raw("Generate the lip sync preset from the audio"), (bt) ->
        {
            String msg;

            try
            {
                msg = LipSync.generate(this.clip);
            }
            catch (Throwable e)
            {
                msg = "Could not read the audio: " + e;
            }

            this.getContext().notifyInfo(IKey.raw(msg));
        });
    }

    @Override
    protected void registerPanels()
    {
        super.registerPanels();

        this.panels.add(this.section(IKey.raw("Audio file name (wav / ogg inside the BBS audio folder, e.g. voice.wav)"), this.file));
        this.panels.add(this.section(IKey.raw("Mouth model. Names: loud, medium, soft sharp, loud sharp, round, small (the poses / images of your mouth)"), this.mode, this.part, this.idle, this.names, this.modelPath, this.shapes));
        this.panels.add(this.section(IKey.raw("Analysis"), this.sens, this.hold, this.skip));
        this.panels.add(this.section(IKey.raw("Preset name (saved to the BBS keyframe presets)"), this.preset, this.generate));
    }
}
