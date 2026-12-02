package com.alirealms.impactfx;

import mchorse.bbs_mod.data.DataToString;
import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class UICustomClip extends UIClip<CustomClip>
{
    private static final String[][] BLOCKS = {
        {"Stone", "minecraft:stone"}, {"Cobblestone", "minecraft:cobblestone"}, {"Obsidian", "minecraft:obsidian"},
        {"Dirt", "minecraft:dirt"}, {"Grass", "minecraft:grass_block"}, {"Glass", "minecraft:glass"},
        {"Ice", "minecraft:ice"}, {"Netherrack", "minecraft:netherrack"}, {"Bedrock", "minecraft:bedrock"},
        {"Gold", "minecraft:gold_block"}, {"Diamond", "minecraft:diamond_block"}, {"Diamond ore", "minecraft:diamond_ore"},
        {"Deepslate", "minecraft:deepslate"}, {"Sand", "minecraft:sand"}, {"Planks", "minecraft:oak_planks"},
        {"Bricks", "minecraft:bricks"}, {"TNT", "minecraft:tnt"}, {"Magma", "minecraft:magma_block"},
        {"Glowstone", "minecraft:glowstone"}, {"Amethyst", "minecraft:amethyst_block"}
    };

    private List<UIElement> blockButtons;
    private List<UIElement> toButtons;
    private UIButton save, load, here;
    private String presetName = "my_effect";

    public UITextbox block, toBlock, name;
    public UITrackpad xp, swingActor, swingEvery, real, endMode, mode, distance, actor, x, y, z, yaw, scale, cols, layers, rows, spacing, startDelay, breakTime, curve, stagger, stage, shake, debrisTime, burst, seed;

    public UICustomClip(CustomClip clip, IUIClipsDelegate editor)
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
        File dir = new File(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().toFile(), "impactfx/custom");

        dir.mkdirs();

        return dir;
    }

    private void saveFile()
    {
        String n = this.presetName.replaceAll("[^A-Za-z0-9_\\-]", "_");

        if (n.isEmpty())
        {
            return;
        }

        BaseType data = this.clip.toData();

        DataToString.writeSilently(new File(folder(), n + ".json"), data, true);
    }

    private void loadFile()
    {
        String n = this.presetName.replaceAll("[^A-Za-z0-9_\\-]", "_");
        File f = new File(folder(), n + ".json");

        if (!f.isFile())
        {
            return;
        }

        try
        {
            BaseType data = DataToString.read(f);

            if (data instanceof MapType)
            {
                /* keep where the clip sits on the timeline */
                int tick = this.clip.tick.get(), dur = this.clip.duration.get(), layer = this.clip.layer.get();

                this.clip.fromData(data);
                this.clip.tick.set(tick);
                this.clip.duration.set(dur);
                this.clip.layer.set(layer);
                this.fillData();
            }
        }
        catch (Exception e)
        {
            /* unreadable file: ignore */
        }
    }

    /** fixes the effect in the world, on the block grid, a few blocks in front of the camera */
    private void placeFromCamera()
    {
        net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();

        if (mc.gameRenderer == null || mc.gameRenderer.getCamera() == null)
        {
            return;
        }

        net.minecraft.client.render.Camera cam = mc.gameRenderer.getCamera();
        double yr = Math.toRadians(cam.getYaw()), pr = Math.toRadians(cam.getPitch());
        double d = this.clip.distance.get();
        double px = cam.getPos().x - Math.sin(yr) * Math.cos(pr) * d;
        double py = cam.getPos().y - Math.sin(pr) * d;
        double pz = cam.getPos().z + Math.cos(yr) * Math.cos(pr) * d;

        this.clip.mode.set(1);
        this.clip.x.set((float) Math.floor(px));
        this.clip.y.set((float) Math.floor(py));
        this.clip.z.set((float) Math.floor(pz));
        this.clip.placed.set(1);
    }

    @Override
    protected void registerUI()
    {
        super.registerUI();

        CustomClip c = this.clip;

        this.blockButtons = new ArrayList<>();
        this.toButtons = new ArrayList<>();

        for (String[] b : BLOCKS)
        {
            final String id = b[1];

            this.blockButtons.add(new UIButton(IKey.raw(b[0]), (btn) ->
            {
                this.clip.block.set(id);
                this.fillData();
            }));
            this.toButtons.add(new UIButton(IKey.raw(b[0]), (btn) ->
            {
                this.clip.toBlock.set(id);
                this.fillData();
            }));
        }

        this.block = this.textbox(100, c.block);
        this.toBlock = this.textbox(100, c.toBlock);
        this.name = new UITextbox(60, (t) -> this.presetName = t);
        this.name.setText(this.presetName);
        this.save = new UIButton(IKey.raw("Save effect to file"), (b) -> this.saveFile());
        this.load = new UIButton(IKey.raw("Load effect from file"), (b) -> this.loadFile());

        this.real = this.i(c.real, "Real block 0 off | 1 on (singleplayer: mine it with a pickaxe)", 0, 1);
        this.here = new UIButton(IKey.raw("Place in front of the camera now"), (b) ->
        {
            this.placeFromCamera();
            this.fillData();
        });

        if (c.placed.get() == 0)
        {
            this.placeFromCamera();
        }

        this.xp = this.i(c.xp, "Experience dropped when it breaks (real block)", 0, 100);
        this.swingActor = this.i(c.swingActor, "Replay that swings its arm while breaking (0 = off)", 0, 64);
        this.swingEvery = this.i(c.swingEvery, "Swing every (ticks)", 2, 40);
        this.endMode = this.i(c.endMode, "When broken 0 stay|1 vanish|2 become block|3 shatter", 0, 3);
        this.mode = this.i(c.mode, "Place 0 in front of camera|1 world coords|2 relative to replay", 0, 2);
        this.distance = this.f(c.distance, "Distance in front of camera", 0.5, 100);
        this.actor = this.i(c.actor, "Replay number (place mode 2)", 1, 64);
        this.x = this.f(c.x, "X", -100000, 100000);
        this.y = this.f(c.y, "Y", -100000, 100000);
        this.z = this.f(c.z, "Z", -100000, 100000);
        this.yaw = this.f(c.yaw, "Turn (degrees)", -360, 360);
        this.scale = this.f(c.scale, "Size", 0.05, 20);
        this.cols = this.i(c.cols, "Blocks along X", 1, 24);
        this.layers = this.i(c.layers, "Blocks up (Y)", 1, 24);
        this.rows = this.i(c.rows, "Blocks along Z", 1, 24);
        this.spacing = this.f(c.spacing, "Spacing", 0.1, 10);
        this.startDelay = this.i(c.startDelay, "Start delay (ticks)", 0, 2000);
        this.breakTime = this.i(c.breakTime, "Break time (ticks, 0 = until the clip ends)", 0, 2000);
        this.curve = this.i(c.curve, "Speed 0 linear|1 slow then fast|2 fast then slow", 0, 2);
        this.stagger = this.f(c.stagger, "Stagger between blocks", 0, 1);
        this.stage = this.i(c.stage, "Cracks -2 none | -1 animate | 0..9 hold stage", -2, 9);
        this.shake = this.f(c.shake, "Shake while cracking", 0, 1);
        this.debrisTime = this.i(c.debrisTime, "Shatter: flight time (ticks)", 1, 200);
        this.burst = this.f(c.burst, "Shatter: force", 0, 10);
        this.seed = this.i(c.seed, "Seed", 0, 9999);
    }

    @Override
    protected void registerPanels()
    {
        super.registerPanels();

        this.panels.add(this.section(IKey.raw("Block (id or pick one)"), this.block, this.real));
        this.panels.add(this.section(IKey.raw("Ready blocks"), this.blockButtons.toArray(new UIElement[0])));
        this.panels.add(this.section(IKey.raw("Timing"), this.startDelay, this.breakTime, this.curve, this.stagger, this.stage, this.shake));
        this.panels.add(this.section(IKey.raw("When it breaks (real block: drops an item you can pick up)"), this.endMode, this.xp)
        );
        this.panels.add(this.section(IKey.raw("Character mining animation"), this.swingActor, this.swingEvery));
        this.panels.add(this.section(IKey.raw("Turns into (when 'become block')"), this.toBlock));
        this.panels.add(this.section(IKey.raw("Pick the new block"), this.toButtons.toArray(new UIElement[0])));
        this.panels.add(this.section(IKey.raw("Shatter"), this.debrisTime, this.burst));
        this.panels.add(this.section(IKey.raw("Place (mode 1 = fixed in the world at X Y Z, 2 = follows a replay)"), this.here, this.mode, this.actor, this.x, this.y, this.z, this.yaw, this.scale));
        this.panels.add(this.section(IKey.raw("Grid of blocks"), this.cols, this.layers, this.rows, this.spacing, this.seed));
        this.panels.add(this.section(IKey.raw("Share: file name, then save / load (config/impactfx/custom)"), this.name, this.save, this.load));
    }
}
