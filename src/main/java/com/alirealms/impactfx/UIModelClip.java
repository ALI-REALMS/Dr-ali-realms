package com.alirealms.impactfx;

import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.UIColor;
import mchorse.bbs_mod.ui.framework.elements.input.UIPropTransform;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class UIModelClip extends UIClip<ModelClip>
{
    private List<UIElement> modelButtons;
    private UIButton here;

    public UITextbox model, texture, bone;
    public UITrackpad mode, actor, boneIndex, x, y, z, scale, spin, fadeIn, fadeOut, alpha, emissive;
    public UIPropTransform xform;
    public UIColor tint;

    public UIModelClip(ModelClip clip, IUIClipsDelegate editor)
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

    public static File folder()
    {
        File dir = new File(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().toFile(), "impactfx/models");

        dir.mkdirs();

        return dir;
    }

    private void placeFromCamera()
    {
        net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();

        if (mc.gameRenderer == null || mc.gameRenderer.getCamera() == null)
        {
            return;
        }

        net.minecraft.client.render.Camera cam = mc.gameRenderer.getCamera();
        double yr = Math.toRadians(cam.getYaw()), pr = Math.toRadians(cam.getPitch());

        this.clip.mode.set(0);
        this.clip.x.set((float) (cam.getPos().x - Math.sin(yr) * Math.cos(pr) * 4D));
        this.clip.y.set((float) (cam.getPos().y - Math.sin(pr) * 4D));
        this.clip.z.set((float) (cam.getPos().z + Math.cos(yr) * Math.cos(pr) * 4D));
        this.clip.placed.set(1);
    }

    @Override
    protected void registerUI()
    {
        super.registerUI();

        ModelClip c = this.clip;

        this.modelButtons = new ArrayList<>();

        File[] files = folder().listFiles((d, n) -> n.toLowerCase().endsWith(".obj"));

        if (files != null)
        {
            java.util.Arrays.sort(files);

            for (int k = 0; k < files.length && k < 30; k++)
            {
                final String name = files[k].getName().substring(0, files[k].getName().length() - 4);

                this.modelButtons.add(new UIButton(IKey.raw(name), (b) ->
                {
                    this.clip.model.set(name);
                    this.fillData();
                }));
            }
        }

        if (this.modelButtons.isEmpty())
        {
            this.modelButtons.add(new UIButton(IKey.raw("No .obj found: put them in config/impactfx/models"), (b) -> {}));
        }

        this.model = this.textbox(100, c.model);
        this.texture = this.textbox(100, c.texture);
        this.bone = this.textbox(100, c.bone);
        this.here = new UIButton(IKey.raw("Place in front of the camera now"), (b) ->
        {
            this.placeFromCamera();
            this.fillData();
        });

        if (c.placed.get() == 0)
        {
            this.placeFromCamera();
        }

        this.mode = this.i(c.mode, "Place 0 fixed in world|1 on a replay|2 on a bone (weapon)", 0, 2);
        this.actor = this.i(c.actor, "Replay number (modes 1 and 2)", 1, 64);
        this.boneIndex = this.i(c.boneIndex, "Bone number (0 = name / auto right hand)", 0, 200);
        this.x = this.f(c.x, "X (mode 1: right)", -100000, 100000);
        this.y = this.f(c.y, "Y", -100000, 100000);
        this.z = this.f(c.z, "Z (mode 1: forward)", -100000, 100000);
        this.scale = this.f(c.scale, "Size", 0.01, 100);
        this.xform = this.transform(c.xform);
        this.spin = this.f(c.spin, "Spin (degrees per tick)", -90, 90);
        this.fadeIn = this.i(c.fadeIn, "Fade in (ticks)", 0, 500);
        this.fadeOut = this.i(c.fadeOut, "Fade out (ticks)", 0, 500);
        this.alpha = this.f(c.alpha, "Opacity", 0, 1);
        this.emissive = this.i(c.emissive, "Glow 0 normal light | 1 ignore light", 0, 1);
        this.tint = this.color(c.tint);
    }

    @Override
    protected void registerPanels()
    {
        super.registerPanels();

        this.panels.add(this.section(IKey.raw("Model file name (.obj in config/impactfx/models)"), this.model, this.texture));
        this.panels.add(this.section(IKey.raw("Your models"), this.modelButtons.toArray(new UIElement[0])));
        this.panels.add(this.section(IKey.raw("Place"), this.here, this.mode, this.actor, this.x, this.y, this.z, this.scale));
        this.panels.add(this.section(IKey.raw("Transform: move / rotate / scale (like a character)"), this.xform));
        this.panels.add(this.section(IKey.raw("Bone (weapon in a hand): name or number"), this.bone, this.boneIndex));
        this.panels.add(this.section(IKey.raw("Animation"), this.spin, this.fadeIn, this.fadeOut));
        this.panels.add(this.section(IKey.raw("Look"), this.alpha, this.emissive));
        this.panels.add(this.section(IKey.raw("Tint"), this.tint));
    }
}
