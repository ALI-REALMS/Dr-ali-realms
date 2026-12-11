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
    public UITextbox lookPoses, lidTop, lidBottom, eyeModel, blinkPose, eyesPreset, headName, eyeL, eyeR, facePreset;
    public UIButton faceBtn, headBtn, eyeBtn, trackBtn;
    public UITrackpad lidDown, lidUp, eyesPart, headAmp, look, blink, facePart;
    public UIButton mode, generate, emo, build;
    public UITrackpad part, sens, hold, skip, shift, stretch;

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

    /** builds the preset and fits the clip length; silent when it is automatic */
    private void regen(boolean loud)
    {
        if (this.clip.file.get().trim().isEmpty())
        {
            return;
        }

        String msg;

        try
        {
            msg = LipSync.generate(this.clip);
        }
        catch (Throwable e)
        {
            if (!loud)
            {
                return;
            }

            msg = "Could not read the audio: " + e;
        }

        if (loud || msg.startsWith("Saved"))
        {
            this.getContext().notifyInfo(IKey.raw(msg));
        }
    }

    private String onLabel(String n, int v)
    {
        return n + ": " + (v == 1 ? "ON" : "OFF") + " - click to change";
    }

    private String trackLabel()
    {
        return this.clip.faceTrack.get() == 1 ? "Track: pose overlay (keeps the model's pose) - click to change" : "Track: pose - click to change";
    }

    private String emoLabel()
    {
        String[] n = {"normal", "angry", "happy", "sad", "shout"};

        return "Emotion of the speech: " + n[this.clip.emotion.get()] + " - click to change";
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
        this.eyeModel = this.textbox(100, c.eyeModel);
        this.lookPoses = this.textbox(200, c.lookPoses);
        this.lidTop = this.textbox(100, c.lidTop);
        this.lidBottom = this.textbox(100, c.lidBottom);
        this.lidDown = this.f(c.lidDown, "Upper eyelids slide down by (negative = up)", -20, 20);
        this.lidUp = this.f(c.lidUp, "Lower eyelids slide up by (negative = down)", -20, 20);
        this.blinkPose = this.textbox(100, c.blinkPose);
        this.eyesPreset = this.textbox(100, c.eyesPreset);
        this.eyesPart = this.i(c.eyesPart, "Body part number of the eyes (the mouth is 0)", 0, 100);
        this.headName = this.textbox(100, c.headName);
        this.eyeL = this.textbox(100, c.eyeL);
        this.eyeR = this.textbox(100, c.eyeR);
        this.facePreset = this.textbox(100, c.facePreset);
        this.headAmp = this.i(c.headAmp, "Head movement in percent", 0, 300);
        this.look = this.i(c.look, "Eye movement in percent", 0, 300);
        this.blink = this.f(c.blink, "Seconds between two blinks", 0.8, 10);
        this.facePart = this.i(c.facePart, "Body part of the head and eyes (-1 = the character itself)", -1, 100);
        this.faceBtn = new UIButton(IKey.raw(this.onLabel("Head and eyes preset", c.faceOn.get())), (bt) ->
        {
            c.faceOn.set(1 - c.faceOn.get());
            bt.label = IKey.raw(this.onLabel("Head and eyes preset", c.faceOn.get()));
        });
        this.headBtn = new UIButton(IKey.raw(this.onLabel("Head moves", c.headOn.get())), (bt) ->
        {
            c.headOn.set(1 - c.headOn.get());
            bt.label = IKey.raw(this.onLabel("Head moves", c.headOn.get()));
        });
        this.eyeBtn = new UIButton(IKey.raw(this.onLabel("Eyes blink and look", c.eyeOn.get())), (bt) ->
        {
            c.eyeOn.set(1 - c.eyeOn.get());
            bt.label = IKey.raw(this.onLabel("Eyes blink and look", c.eyeOn.get()));
        });
        this.trackBtn = new UIButton(IKey.raw(this.trackLabel()), (bt) ->
        {
            c.faceTrack.set(1 - c.faceTrack.get());
            bt.label = IKey.raw(this.trackLabel());
        });
        this.emo = new UIButton(IKey.raw(this.emoLabel()), (bt) ->
        {
            c.emotion.set((c.emotion.get() + 1) % 5);
            bt.label = IKey.raw(this.emoLabel());
            this.regen(false);
        });
        this.build = new UIButton(IKey.raw("Build the mouth model with the extra shapes (adds _plus)"), (bt) ->
            this.getContext().notifyInfo(IKey.raw(ExtraShapes.build(c.modelPath.get()))));
        this.shift = this.i(c.shift, "Timing shift in ticks (negative = mouth earlier, positive = later)", -200, 200);
        this.stretch = this.i(c.stretch, "Timing speed in percent (100 = same as the audio)", 50, 200);
        this.generate = new UIButton(IKey.raw("Generate the lip sync preset from the audio"), (bt) -> this.regen(true));

        /* everything regenerates by itself when the audio name or a timing value changes */
        java.util.function.Consumer<String> old = this.file.callback;

        this.file.callback = (t) ->
        {
            if (old != null)
            {
                old.accept(t);
            }

            String l = t == null ? "" : t.toLowerCase();

            if (l.endsWith(".wav") || l.endsWith(".ogg"))
            {
                this.regen(false);
            }
        };

        for (UITrackpad tp : new UITrackpad[] {this.sens, this.hold, this.skip, this.shift, this.stretch})
        {
            java.util.function.Consumer<Double> o = tp.callback;

            tp.callback = (v) ->
            {
                if (o != null)
                {
                    o.accept(v);
                }

                this.regen(false);
            };
        }
    }

    @Override
    protected void registerPanels()
    {
        super.registerPanels();

        this.panels.add(this.section(IKey.raw("Audio file name (wav / ogg inside the BBS audio folder, e.g. voice.wav)"), this.file));
        this.panels.add(this.section(IKey.raw("Mouth model. Names: loud, medium, soft sharp, loud sharp, round, small (the poses / images of your mouth)"), this.mode, this.part, this.idle, this.names, this.modelPath, this.shapes));
        this.panels.add(this.section(IKey.raw("Emotion (extra shapes: angry, shout, grin, cry...)"), this.build, this.emo));
        this.panels.add(this.section(IKey.raw("Head and eyes with the speech"), this.faceBtn, this.headBtn, this.eyeBtn, this.headName, this.facePart, this.headAmp, this.facePreset, this.eyeModel, this.blinkPose, this.lookPoses, this.lidTop, this.lidBottom, this.lidDown, this.lidUp, this.eyeL, this.eyeR, this.eyesPart, this.look, this.blink, this.eyesPreset, this.trackBtn));
        this.panels.add(this.section(IKey.raw("Analysis"), this.sens, this.hold, this.skip, this.shift, this.stretch));
        this.panels.add(this.section(IKey.raw("Preset name (saved to the BBS keyframe presets)"), this.preset, this.generate));
    }
}
