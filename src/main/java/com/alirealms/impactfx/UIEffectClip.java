package com.alirealms.impactfx;

import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.UIColor;
import mchorse.bbs_mod.ui.framework.elements.input.UIPropTransform;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;

public class UIEffectClip extends UIClip<EffectClip>
{
    private UIButton here, prevBtn, nextBtn;
    private mchorse.bbs_mod.ui.framework.elements.UISection shapeSec, matrixSec, skillSec, rainSec, xformSec;

    private UIButton pick, source;
    public UITrackpad size, yaw, mode, actor, x, y, z, radius, height, count, speed, intensity, seed, matrixChar, swords, total, limit, giantSize, circle, rain, giant, impact, wall, vortex;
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

    /** puts the effect on the ground a few blocks in front of the camera */
    private void placeFromCamera()
    {
        net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();

        if (mc.gameRenderer == null || mc.gameRenderer.getCamera() == null)
        {
            return;
        }

        net.minecraft.client.render.Camera cam = mc.gameRenderer.getCamera();
        double yr = Math.toRadians(cam.getYaw());

        this.clip.mode.set(0);
        this.clip.x.set((float) (cam.getCameraPos().x - Math.sin(yr) * 6D));
        this.clip.y.set((float) Math.floor(cam.getCameraPos().y - 1.5D));
        this.clip.z.set((float) (cam.getCameraPos().z + Math.cos(yr) * 6D));
        this.clip.placed.set(1);
    }

    private String fxLabel()
    {
        int k = this.clip.fx.get();

        return "Effect (click = next): " + (k == 0 ? "Matrix void" : com.alirealms.impactfx.client.EffectRenderer.label(k - 1));
    }

    /** previous / next effect */
    private void step(int dir)
    {
        EffectClip c = this.clip;
        UIButton bt = this.pick;

            int k = (c.fx.get() + dir + 27) % 27;

            c.fx.set(k);

            if (k >= 21)
            {
                /* God Wand inspired skill defaults */
                c.size.set(1F);
                c.speed.set(1F);
                c.intensity.set(1.2F);
                c.total.set(1F);
                switch (k)
                {
                    case 21 -> { c.radius.set(22F); c.height.set(9F); c.count.set(60); c.core.set(0xD8FFFF); c.edge.set(0x20D8FF); }
                    case 22 -> { c.radius.set(22F); c.height.set(70F); c.count.set(60); c.core.set(0xFFC8F0); c.edge.set(0xFF3C9B); }
                    case 23 -> { c.radius.set(14F); c.height.set(40F); c.count.set(60); c.core.set(0xE8B8FF); c.edge.set(0xA040FF); }
                    case 24 -> { c.radius.set(18F); c.height.set(40F); c.count.set(60); c.core.set(0xFFE08A); c.edge.set(0xFF6A00); }
                    case 25 -> { c.radius.set(7F); c.height.set(30F); c.count.set(60); c.core.set(0xE8FFFF); c.edge.set(0x40E8FF); }
                    case 26 -> { c.radius.set(4F); c.height.set(3F); c.count.set(60); c.core.set(0xE6B8FF); c.edge.set(0x9B30FF); }
                    default -> {}
                }

                this.fillData();
            }

            if (k == 20)
            {
                /* Sword Rain defaults */
                c.radius.set(14F);
                c.height.set(24F);
                c.size.set(1F);
                c.speed.set(1F);
                c.intensity.set(1.2F);
                c.core.set(0xFFF1B0);
                c.edge.set(0xFFA81E);
                this.fillData();
            }

            if (k >= 11 && k <= 13)
            {
                /* dissolve defaults: colours, edge width, actor height, slices, noise */
                c.mode.set(1);
                c.height.set(1.9F);
                c.radius.set(4F);
                c.intensity.set(k == 11 ? 1.2F : 1.4F);
                c.count.set(k == 12 ? 14 : k == 13 ? 42 : 40);
                c.size.set(k == 11 ? 1.8F : 1F);
                c.core.set(k == 11 ? 0xFFFFFF : k == 12 ? 0xFFF6C0 : 0x7FE8FF);
                c.edge.set(k == 11 ? 0x00E5FF : k == 12 ? 0xFFB300 : 0x30B8FF);
                this.fillData();
            }

            bt.label = IKey.raw(this.fxLabel());
            this.refreshSections();
    }

    @Override
    protected void registerUI()
    {
        super.registerUI();

        EffectClip c = this.clip;

        this.here = new UIButton(IKey.raw("Place on the ground in front of the camera now"), (b) ->
        {
            this.placeFromCamera();
            this.fillData();
        });

        if (c.placed.get() == 0)
        {
            this.placeFromCamera();
        }

        this.pick = new UIButton(IKey.raw(this.fxLabel()), (bt) -> this.step(1));
        this.prevBtn = new UIButton(IKey.raw("<  previous effect"), (bt) -> this.step(-1));
        this.nextBtn = new UIButton(IKey.raw("next effect  >"), (bt) -> this.step(1));
        this.size = this.f(c.size, "Size of the effect (x)", 0.05, 50);
        this.yaw = this.f(c.yaw, "Turn (degrees)", -360, 360);
        this.source = ReplayPicker.create(this, this.editor, c.actor, c.mode, 1, 0, () ->
        {
            /* on a replay x/y/z are offsets from it: the world position that was stored before would send the effect far away */
            c.x.set(0F);
            c.y.set(0F);
            c.z.set(0F);
            this.fillData();
        }, () ->
        {
            this.placeFromCamera();
            this.fillData();
        });
        this.mode = this.i(c.mode, "Place 0 fixed in the world | 1 on a replay", 0, 1);
        this.actor = this.i(c.actor, "Replay number (place mode 1)", 1, 64);
        this.x = this.f(c.x, "X (mode 1: offset)", -100000, 100000);
        this.y = this.f(c.y, "Y (ground level)", -100000, 100000);
        this.z = this.f(c.z, "Z (mode 1: offset)", -100000, 100000);
        this.radius = this.f(c.radius, "Radius (Matrix void: cracks, dissolve: edge width)", 0.05, 60);
        this.height = this.f(c.height, "Height (Matrix void: code rain, dissolve: character height)", 0.2, 100);
        this.count = this.i(c.count, "Amount (Matrix void: columns, dissolve: slices / scan lines)", 1, 120);
        this.speed = this.f(c.speed, "Speed (dissolve: 1 = finishes at the end of the clip, 2 = at half)", 0, 10);
        this.intensity = this.f(c.intensity, "Brightness", 0, 3);
        this.seed = this.i(c.seed, "Seed", 0, 9999);
        this.matrixChar = this.i(c.dissolve, "Matrix void on a replay: character 0 stays visible | 1 vanishes top-down | 2 slices | 3 hologram", 0, 3);
        this.total = this.f(c.total, "Sword Rain: TOTAL SIZE (scales everything together)", 0.05, 30);
        this.limit = this.f(c.limit, "Sword Rain: LIGHT LIMIT (max brightness)", 0.05, 2);
        this.swords = this.i(c.swords, "Sword Rain: sword count", 1, 4000);
        this.giantSize = this.f(c.giantSize, "Sword Rain: giant sword size", 0.1, 10);
        this.circle = this.i(c.circle, "Sword Rain scene: rune circle 0/1", 0, 1);
        this.rain = this.i(c.rain, "Sword Rain scene: sword rain 0/1", 0, 1);
        this.giant = this.i(c.giant, "Sword Rain scene: giant sword 0/1", 0, 1);
        this.impact = this.i(c.impact, "Sword Rain scene: impact 0/1", 0, 1);
        this.wall = this.i(c.wall, "Sword Rain scene: dome wall 0/1", 0, 1);
        this.vortex = this.i(c.vortex, "Sword Rain scene: vortex 0/1", 0, 1);
        this.xform = this.transform(c.xform);
        this.core = this.color(c.core);
        this.edge = this.color(c.edge);
    }

    /** each effect has its own menu: only the one of the selected effect is shown (like the Power FX types) */
    private void refreshSections()
    {
        if (this.shapeSec == null)
        {
            return;
        }

        int k = this.clip.fx.get();

        for (mchorse.bbs_mod.ui.framework.elements.UISection sec : new mchorse.bbs_mod.ui.framework.elements.UISection[] {this.matrixSec, this.skillSec, this.rainSec, this.xformSec})
        {
            if (sec.hasParent())
            {
                sec.removeFromParent();
            }
        }

        this.skillSec.title(IKey.raw(k >= 20 ? com.alirealms.impactfx.client.EffectRenderer.label(k - 1) + ": TOTAL SIZE (scales everything) and LIGHT LIMIT (max brightness)" : "Skill"));

        mchorse.bbs_mod.ui.framework.elements.UISection prev = this.shapeSec;
        mchorse.bbs_mod.ui.framework.elements.UISection[] show = k == 0 ? new mchorse.bbs_mod.ui.framework.elements.UISection[] {this.matrixSec}
            : k == 20 ? new mchorse.bbs_mod.ui.framework.elements.UISection[] {this.skillSec, this.rainSec, this.xformSec}
            : k >= 21 ? new mchorse.bbs_mod.ui.framework.elements.UISection[] {this.skillSec}
            : new mchorse.bbs_mod.ui.framework.elements.UISection[0];

        for (mchorse.bbs_mod.ui.framework.elements.UISection sec : show)
        {
            this.panels.addAfter(prev, sec);
            prev = sec;
        }

        this.panels.resize();
    }

    @Override
    protected void registerPanels()
    {
        super.registerPanels();

        this.panels.add(this.section(IKey.raw("Effect (no character needed)"), this.pick, this.prevBtn, this.nextBtn, this.size, this.yaw, this.here, this.source, this.x, this.y, this.z));
        this.shapeSec = this.section(IKey.raw("Shape"), this.radius, this.height, this.count, this.speed, this.intensity, this.seed);
        this.matrixSec = this.section(IKey.raw("Matrix void"), this.matrixChar);
        this.skillSec = this.section(IKey.raw("Skill"), this.total, this.limit);
        this.rainSec = this.section(IKey.raw("Sword Rain: radius=Radius, circle height=Height, sword size=Size"), this.swords, this.giantSize, this.circle, this.rain, this.giant, this.impact, this.wall, this.vortex);
        this.xformSec = this.section(IKey.raw("Transform (Sword Rain): move / rotate / scale"), this.xform);
        this.panels.add(this.shapeSec);
        this.panels.add(this.section(IKey.raw("Core color"), this.core));
        this.panels.add(this.section(IKey.raw("Edge color"), this.edge));
        this.refreshSections();
    }
}
