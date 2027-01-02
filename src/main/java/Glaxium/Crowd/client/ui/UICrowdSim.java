package Glaxium.Crowd.client.ui;

import Glaxium.Crowd.forms.CrowdForm;
import Glaxium.Crowd.sim.SimScene;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UISection;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UICirculate;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextarea;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.factories.UIAnchorKeyframeFactory;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.UI;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Controls for the crowd simulation: how the crowd moves, how it behaves, the routes and areas it lives in,
 * and battles. Shared by the replay panel and the form editor; it only needs a way to read the form and a way
 * to edit it, like {@link UICrowdLookAt}.
 */
public class UICrowdSim
{
    public final List<UISection> sections = new ArrayList<>();

    private final Supplier<CrowdForm> form;
    private final Consumer<Consumer<CrowdForm>> edit;
    private final Supplier<Map<String, IEntity>> entities;

    private final UISection secSim;
    private final UISection secWalkers;
    private final UISection secPeople;
    private final UISection secScene;
    private final UISection secBattle;

    private UIElement walkersRoutesOnly;
    private UIElement routeBox;
    private UIElement areaBox;
    private UIElement soundBox;
    private UIElement boxSize;
    private UIElement radiusRow;
    private UIElement dangerRow;

    private boolean active = true;
    private int shownMode = -1;
    private int shownKind = -2;
    private int sel;
    private int pt;

    private String cachedText;
    private SimScene cached = new SimScene();

    public UICrowdSim(Function<String, UISection> factory, Supplier<CrowdForm> form, Consumer<Consumer<CrowdForm>> edit, Supplier<Map<String, IEntity>> entities)
    {
        this.form = form;
        this.edit = edit;
        this.entities = entities;

        this.secSim = factory.apply("Simulation");
        this.secWalkers = factory.apply("Walkers");
        this.secPeople = factory.apply("Main character & lines");
        this.secScene = factory.apply("Routes & areas");
        this.secBattle = factory.apply("Battle");

        this.buildSimulation();
        this.buildWalkers();
        this.buildPeople();
        this.buildScene();
        this.buildBattle();

        this.sections.add(this.secSim);
        this.sections.add(this.secWalkers);
        this.sections.add(this.secPeople);
        this.sections.add(this.secScene);
        this.sections.add(this.secBattle);

        this.updateVisibility(0);
    }

    /* ---------- helpers ---------- */

    private UITrackpad num(Function<CrowdForm, Double> get, BiConsumer<CrowdForm, Double> set, double min, double max, boolean integer)
    {
        UITrackpad trackpad = new UITrackpad((v) -> this.edit.accept((f) -> set.accept(f, v)));

        trackpad.limit(min, max);

        if (integer)
        {
            trackpad.integer();
        }

        trackpad.valueBinding(() ->
        {
            CrowdForm f = this.form.get();

            if (f != null)
            {
                double d = get.apply(f);

                if (Math.abs(trackpad.getValue() - d) > 0.0001)
                {
                    trackpad.setValue(d);
                }
            }
        });

        return trackpad;
    }

    private UIToggle toggle(String label, Function<CrowdForm, Boolean> get, BiConsumer<CrowdForm, Boolean> set)
    {
        UIToggle toggle = new UIToggle(IKey.constant(label), (b) -> this.edit.accept((f) -> set.accept(f, b.getValue())));

        toggle.valueBinding(() ->
        {
            CrowdForm f = this.form.get();

            if (f != null && toggle.getValue() != get.apply(f))
            {
                toggle.setValue(get.apply(f));
            }
        });

        return toggle;
    }

    private UIElement row(String label, UIElement element)
    {
        return UI.labelRow(IKey.constant(label), element);
    }

    private UIButton button(String label, Runnable action)
    {
        return new UIButton(IKey.constant(label), (b) -> action.run());
    }

    private static class DynamicLabel extends UILabel
    {
        private final Supplier<String> text;
        private final Runnable each;

        DynamicLabel(Supplier<String> text, Runnable each)
        {
            super(IKey.constant(""));

            this.text = text;
            this.each = each;
        }

        @Override
        public void render(UIContext context)
        {
            this.label = IKey.constant(this.text.get());

            if (this.each != null)
            {
                this.each.run();
            }

            super.render(context);
        }
    }

    private void pickReplay(UIButton button, Function<CrowdForm, String> get, BiConsumer<CrowdForm, String> set)
    {
        CrowdForm f = this.form.get();
        Map<String, IEntity> actors = this.entities.get();

        if (f == null || actors == null)
        {
            return;
        }

        UIAnchorKeyframeFactory.displayActors(button.getContext(), actors, get.apply(f), (id) -> this.edit.accept((crowd) -> set.accept(crowd, id)));
    }

    private SimScene scene()
    {
        CrowdForm f = this.form.get();
        String text = f == null ? "" : f.scene.get();

        if (this.cachedText == null || !this.cachedText.equals(text))
        {
            this.cachedText = text;
            this.cached = SimScene.parse(text);
        }

        return this.cached;
    }

    private void mutate(Consumer<SimScene> change)
    {
        this.edit.accept((f) ->
        {
            SimScene scene = SimScene.parse(f.scene.get());

            change.accept(scene);
            f.scene.set(scene.serialize());
        });
    }

    /* ---------- sections ---------- */

    private void buildSimulation()
    {
        UICirculate mode = new UICirculate((b) -> this.edit.accept((f) -> f.simMode.set(b.getValue())));

        mode.addLabel(IKey.constant("Static layout"));
        mode.addLabel(IKey.constant("Wander around"));
        mode.addLabel(IKey.constant("Follow routes"));
        mode.addLabel(IKey.constant("Battle"));
        mode.valueBinding(() ->
        {
            CrowdForm f = this.form.get();

            if (f == null)
            {
                return;
            }

            if (mode.getValue() != f.simMode.get())
            {
                mode.setValue(f.simMode.get());
            }

            this.updateVisibility(f.simMode.get());
        });

        this.secSim.fields.add(
            this.row("Movement", mode),
            this.row("NPCs", this.num((f) -> f.amount.get().doubleValue(), (f, v) -> f.amount.set(v.intValue()), 1, 5000, true)),
            this.row("Seed", this.num((f) -> f.seed.get().doubleValue(), (f, v) -> f.seed.set(v.intValue()), -1000000, 1000000, true)),
            this.row("Walk speed (blocks/s)", this.num((f) -> f.walkSpeed.get().doubleValue(), (f, v) -> f.walkSpeed.set(v.floatValue()), 0.1, 20, false)),
            this.row("Speed variation", this.num((f) -> f.speedJitter.get().doubleValue(), (f, v) -> f.speedJitter.set(v.floatValue()), 0, 1, false)),
            this.toggle("Run from tick", (f) -> f.runOn.get(), (f, v) -> f.runOn.set(v)),
            this.row("   tick / speed x", UI.row(
                this.num((f) -> f.runTick.get().doubleValue(), (f, v) -> f.runTick.set(v.intValue()), 0, 1000000, true),
                this.num((f) -> f.runMultiplier.get().doubleValue(), (f, v) -> f.runMultiplier.set(v.floatValue()), 1, 10, false))),
            this.toggle("Gather from tick", (f) -> f.gatherOn.get(), (f, v) -> f.gatherOn.set(v)),
            this.row("   tick", this.num((f) -> f.gatherTick.get().doubleValue(), (f, v) -> f.gatherTick.set(v.intValue()), 0, 1000000, true)),
            this.toggle("Panic from tick", (f) -> f.panicOn.get(), (f, v) -> f.panicOn.set(v)),
            this.row("   tick", this.num((f) -> f.panicTick.get().doubleValue(), (f, v) -> f.panicTick.set(v.intValue()), 0, 1000000, true)),
            this.toggle("Show guides (routes, areas)", (f) -> f.showGuides.get(), (f, v) -> f.showGuides.set(v))
        );
    }

    private void buildWalkers()
    {
        UIElement laneRow = this.row("Lane side (-1 / 1)", this.num((f) -> f.laneBias.get().doubleValue(), (f, v) -> f.laneBias.set(v.floatValue()), -1, 1, false));
        UIElement spacing = this.toggle("Even spacing (cars)", (f) -> f.evenSpacing.get(), (f, v) -> f.evenSpacing.set(v));

        this.walkersRoutesOnly = UI.column(laneRow, spacing);

        this.secWalkers.fields.add(
            this.toggle("They dodge the others", (f) -> f.dodge.get(), (f, v) -> f.dodge.set(v)),
            this.row("In a hurry (share)", this.num((f) -> f.hurry.get().doubleValue(), (f, v) -> f.hurry.set(v.floatValue()), 0, 1, false)),
            this.row("With a friend (share)", this.num((f) -> f.friend.get().doubleValue(), (f, v) -> f.friend.set(v.floatValue()), 0, 1, false)),
            this.row("Group size", this.num((f) -> f.groupSize.get().doubleValue(), (f, v) -> f.groupSize.set(v.intValue()), 1, 12, true)),
            this.toggle("Chatting", (f) -> f.chatOn.get(), (f, v) -> f.chatOn.set(v)),
            this.row("Chattiness", this.num((f) -> f.chatiness.get().doubleValue(), (f, v) -> f.chatiness.set(v.floatValue()), 0, 1, false)),
            this.row("Shortest / longest (s)", UI.row(
                this.num((f) -> f.chatMin.get().doubleValue(), (f, v) -> f.chatMin.set(v.floatValue()), 0, 600, false),
                this.num((f) -> f.chatMax.get().doubleValue(), (f, v) -> f.chatMax.set(v.floatValue()), 0, 600, false))),
            this.row("Breaks", this.num((f) -> f.breaks.get().doubleValue(), (f, v) -> f.breaks.set(v.floatValue()), 0, 1, false)),
            this.walkersRoutesOnly
        );
    }

    private void buildPeople()
    {
        UIButton main = this.button("Select main character", () -> {});

        main.callback = (b) -> this.pickReplay(main, (f) -> f.mainReplay.get(), (f, id) -> f.mainReplay.set(id));

        UITextarea<?> lines = new UITextarea<>((text) -> this.edit.accept((f) -> f.lines.set(text)));

        lines.wrap();
        lines.h(70);
        lines.valueBinding(() ->
        {
            CrowdForm f = this.form.get();

            if (f != null && !lines.getText().equals(f.lines.get()) && !lines.isFocused())
            {
                lines.setText(f.lines.get());
            }
        });

        this.secPeople.fields.add(
            main,
            this.button("Clear main character", () -> this.edit.accept((f) -> f.mainReplay.set(""))),
            this.row("React within (blocks)", this.num((f) -> f.mainReact.get().doubleValue(), (f, v) -> f.mainReact.set(v.floatValue()), 0, 64, false)),
            this.toggle("Show the lines above heads", (f) -> f.showLines.get(), (f, v) -> f.showLines.set(v)),
            UI.label(IKey.constant("What they say (one line each)")),
            lines
        );
    }

    private void buildScene()
    {
        UIToggle bounds = this.toggle("Bounds enabled", (f) -> SimScene.parse(f.scene.get()).boundsEnabled, (f, v) -> this.editScene(f, (s) -> s.boundsEnabled = v));
        UIToggle circle = this.toggle("Bounds circle", (f) -> SimScene.parse(f.scene.get()).boundsCircle, (f, v) -> this.editScene(f, (s) -> s.boundsCircle = v));

        UIElement size = this.row("Bounds size (X / Y / Z)", UI.row(
            this.num((f) -> (double) SimScene.parse(f.scene.get()).boundsX, (f, v) -> this.editScene(f, (s) -> s.boundsX = v.floatValue()), 1, 1000, false),
            this.num((f) -> (double) SimScene.parse(f.scene.get()).boundsY, (f, v) -> this.editScene(f, (s) -> s.boundsY = v.floatValue()), 0, 1000, false),
            this.num((f) -> (double) SimScene.parse(f.scene.get()).boundsZ, (f, v) -> this.editScene(f, (s) -> s.boundsZ = v.floatValue()), 1, 1000, false)));

        DynamicLabel name = new DynamicLabel(this::describeSelection, this::refreshSelection);

        UIElement picker = UI.row(
            this.button("<", () -> this.select(-1)),
            name,
            this.button(">", () -> this.select(1)));

        UIElement addRow1 = UI.row(
            this.button("+ Route", this::addRoute),
            this.button("+ Point", this::addPoint),
            this.button("- Point", this::removePoint));
        UIElement addRow2 = UI.row(
            this.button("+ Attention", () -> this.addArea(SimScene.A_ATTENTION)),
            this.button("+ Gather", () -> this.addArea(SimScene.A_GATHER)),
            this.button("+ Danger", () -> this.addArea(SimScene.A_DANGER)));
        UIElement addRow3 = UI.row(
            this.button("+ No-go circle", () -> this.addArea(SimScene.A_FORBID_CIRCLE)),
            this.button("+ No-go box", () -> this.addArea(SimScene.A_FORBID_BOX)),
            this.button("+ Sound", () -> this.addArea(SimScene.A_SOUND)));

        /* route */
        this.routeBox = UI.column(
            this.row("Width", this.routeNum((r) -> (double) r.width, (r, v) -> r.width = v.floatValue(), 0.5, 100)),
            this.routeToggle("Curved", (r) -> r.curved, (r, v) -> r.curved = v),
            this.routeToggle("Both directions", (r) -> r.bothWays, (r, v) -> r.bothWays = v),
            this.routeToggle("Turn back at the end", (r) -> r.turnBack, (r, v) -> r.turnBack = v),
            this.row("Turning off", this.routeNum((r) -> (double) r.turnOff, (r, v) -> r.turnOff = v.floatValue(), 0, 1)),
            UI.row(this.button("<", () -> this.pointStep(-1)), new DynamicLabel(this::describePoint, null), this.button(">", () -> this.pointStep(1))),
            this.row("Point X / Z", UI.row(
                this.pointNum(0),
                this.pointNum(1))));

        /* area */
        this.radiusRow = this.row("Radius", this.areaNum((a) -> (double) a.radius, (a, v) -> a.radius = v.floatValue(), 0.1, 500));
        this.boxSize = this.row("Size X / Z", UI.row(
            this.areaNum((a) -> (double) a.sizeX, (a, v) -> a.sizeX = v.floatValue(), 0.1, 500),
            this.areaNum((a) -> (double) a.sizeZ, (a, v) -> a.sizeZ = v.floatValue(), 0.1, 500)));
        this.dangerRow = this.row("Starts at tick", this.areaNum((a) -> (double) a.startTick, (a, v) -> a.startTick = v.intValue(), 0, 1000000));

        UITextbox sound = new UITextbox(200, (text) -> this.mutate((s) ->
        {
            SimScene.Area a = this.currentArea(s);

            if (a != null)
            {
                a.sound = text.trim();
            }
        }));

        sound.valueBinding(() ->
        {
            SimScene.Area a = this.currentArea(this.scene());

            if (a != null && !sound.isFocused() && !a.sound.equals(sound.getText()))
            {
                sound.setText(a.sound);
            }
        });

        this.soundBox = UI.column(
            this.row("Volume", this.areaNum((a) -> (double) a.volume, (a, v) -> a.volume = v.floatValue(), 0, 10)),
            this.row("Every (ticks)", this.areaNum((a) -> (double) a.interval, (a, v) -> a.interval = v.intValue(), 1, 1000000)),
            UI.label(IKey.constant("Sound id")),
            sound);

        this.areaBox = UI.column(
            this.row("Position X / Z", UI.row(
                this.areaNum((a) -> a.x, (a, v) -> a.x = v, -100000, 100000),
                this.areaNum((a) -> a.z, (a, v) -> a.z = v, -100000, 100000))),
            this.radiusRow,
            this.boxSize,
            this.dangerRow,
            this.soundBox);

        this.secScene.fields.add(bounds, circle, size, picker, addRow1, addRow2, addRow3, this.routeBox, this.areaBox,
            this.button("Delete selected", this::deleteSelected));
    }

    private void buildBattle()
    {
        UIButton enemy = this.button("Select enemy crowd", () -> {});

        enemy.callback = (b) -> this.pickReplay(enemy, (f) -> f.enemyReplay.get(), (f, id) -> f.enemyReplay.set(id));

        this.secBattle.fields.add(
            enemy,
            this.button("Use the point below instead", () -> this.edit.accept((f) -> f.enemyReplay.set(""))),
            this.row("Enemy X / Z", UI.row(
                this.num((f) -> f.enemyX.get().doubleValue(), (f, v) -> f.enemyX.set(v.floatValue()), -100000, 100000, false),
                this.num((f) -> f.enemyZ.get().doubleValue(), (f, v) -> f.enemyZ.set(v.floatValue()), -100000, 100000, false))),
            this.row("Charge at tick", this.num((f) -> f.battleTick.get().doubleValue(), (f, v) -> f.battleTick.set(v.intValue()), 0, 1000000, true)),
            this.row("Charge speed (blocks/s)", this.num((f) -> f.battleCharge.get().doubleValue(), (f, v) -> f.battleCharge.set(v.floatValue()), 0.5, 30, false)),
            this.row("Clash gap", this.num((f) -> f.battleReach.get().doubleValue(), (f, v) -> f.battleReach.set(v.floatValue()), 0.2, 10, false)),
            this.row("Clash depth", this.num((f) -> f.battleSpread.get().doubleValue(), (f, v) -> f.battleSpread.set(v.floatValue()), 0, 30, false)),
            this.row("Fall share", this.num((f) -> f.casualties.get().doubleValue(), (f, v) -> f.casualties.set(v.floatValue()), 0, 1, false)),
            this.row("Fall after (s) min / max", UI.row(
                this.num((f) -> f.deathMin.get().doubleValue(), (f, v) -> f.deathMin.set(v.floatValue()), 0, 600, false),
                this.num((f) -> f.deathMax.get().doubleValue(), (f, v) -> f.deathMax.set(v.floatValue()), 0, 600, false)))
        );
    }

    /* ---------- scene editing ---------- */

    private void editScene(CrowdForm f, Consumer<SimScene> change)
    {
        SimScene scene = SimScene.parse(f.scene.get());

        change.accept(scene);
        f.scene.set(scene.serialize());
    }

    private SimScene.Route currentRoute(SimScene scene)
    {
        return this.sel >= 0 && this.sel < scene.routes.size() ? scene.routes.get(this.sel) : null;
    }

    private SimScene.Area currentArea(SimScene scene)
    {
        int index = this.sel - scene.routes.size();

        return index >= 0 && index < scene.areas.size() ? scene.areas.get(index) : null;
    }

    private UITrackpad routeNum(Function<SimScene.Route, Double> get, BiConsumer<SimScene.Route, Double> set, double min, double max)
    {
        UITrackpad trackpad = new UITrackpad((v) -> this.mutate((s) ->
        {
            SimScene.Route r = this.currentRoute(s);

            if (r != null)
            {
                set.accept(r, v);
            }
        }));

        trackpad.limit(min, max);
        trackpad.valueBinding(() ->
        {
            SimScene.Route r = this.currentRoute(this.scene());

            if (r != null && Math.abs(trackpad.getValue() - get.apply(r)) > 0.0001)
            {
                trackpad.setValue(get.apply(r));
            }
        });

        return trackpad;
    }

    private UIToggle routeToggle(String label, Function<SimScene.Route, Boolean> get, BiConsumer<SimScene.Route, Boolean> set)
    {
        UIToggle toggle = new UIToggle(IKey.constant(label), (b) -> this.mutate((s) ->
        {
            SimScene.Route r = this.currentRoute(s);

            if (r != null)
            {
                set.accept(r, b.getValue());
            }
        }));

        toggle.valueBinding(() ->
        {
            SimScene.Route r = this.currentRoute(this.scene());

            if (r != null && toggle.getValue() != get.apply(r))
            {
                toggle.setValue(get.apply(r));
            }
        });

        return toggle;
    }

    private UITrackpad pointNum(int axis)
    {
        UITrackpad trackpad = new UITrackpad((v) -> this.mutate((s) ->
        {
            SimScene.Route r = this.currentRoute(s);

            if (r != null && this.pt < r.points.size())
            {
                r.points.get(this.pt)[axis] = v;
            }
        }));

        trackpad.limit(-100000, 100000);
        trackpad.valueBinding(() ->
        {
            SimScene.Route r = this.currentRoute(this.scene());

            if (r != null && this.pt < r.points.size() && Math.abs(trackpad.getValue() - r.points.get(this.pt)[axis]) > 0.0001)
            {
                trackpad.setValue(r.points.get(this.pt)[axis]);
            }
        });

        return trackpad;
    }

    private UITrackpad areaNum(Function<SimScene.Area, Double> get, BiConsumer<SimScene.Area, Double> set, double min, double max)
    {
        UITrackpad trackpad = new UITrackpad((v) -> this.mutate((s) ->
        {
            SimScene.Area a = this.currentArea(s);

            if (a != null)
            {
                set.accept(a, v);
            }
        }));

        trackpad.limit(min, max);
        trackpad.valueBinding(() ->
        {
            SimScene.Area a = this.currentArea(this.scene());

            if (a != null && Math.abs(trackpad.getValue() - get.apply(a)) > 0.0001)
            {
                trackpad.setValue(get.apply(a));
            }
        });

        return trackpad;
    }

    private void select(int delta)
    {
        SimScene scene = this.scene();
        int count = scene.routes.size() + scene.areas.size();

        if (count > 0)
        {
            this.sel = Math.floorMod(this.sel + delta, count);
            this.pt = 0;
        }
    }

    private void pointStep(int delta)
    {
        SimScene.Route r = this.currentRoute(this.scene());

        if (r != null && !r.points.isEmpty())
        {
            this.pt = Math.floorMod(this.pt + delta, r.points.size());
        }
    }

    private void addRoute()
    {
        int at = this.scene().routes.size();

        this.mutate((s) ->
        {
            SimScene.Route r = new SimScene.Route();

            r.points.add(new double[] {-6D, at * 4D});
            r.points.add(new double[] {0D, at * 4D + 2D});
            r.points.add(new double[] {6D, at * 4D});
            s.routes.add(r);
        });

        this.sel = at;
        this.pt = 0;
    }

    private void addPoint()
    {
        SimScene.Route r = this.currentRoute(this.scene());

        if (r == null)
        {
            return;
        }

        int at = this.pt + 1;

        this.mutate((s) ->
        {
            SimScene.Route route = this.currentRoute(s);

            if (route == null || route.points.isEmpty())
            {
                return;
            }

            double[] a = route.points.get(Math.min(this.pt, route.points.size() - 1));
            double[] b = this.pt + 1 < route.points.size() ? route.points.get(this.pt + 1) : null;
            double[] n = b == null ? new double[] {a[0] + 4D, a[1]} : new double[] {(a[0] + b[0]) / 2D, (a[1] + b[1]) / 2D};

            route.points.add(Math.min(at, route.points.size()), n);
        });

        this.pt = at;
    }

    private void removePoint()
    {
        this.mutate((s) ->
        {
            SimScene.Route route = this.currentRoute(s);

            if (route != null && route.points.size() > 2 && this.pt < route.points.size())
            {
                route.points.remove(this.pt);
            }
        });

        this.pt = Math.max(0, this.pt - 1);
    }

    private void addArea(int type)
    {
        int at = this.scene().routes.size() + this.scene().areas.size();

        this.mutate((s) ->
        {
            SimScene.Area a = new SimScene.Area();

            a.type = type;
            a.x = 0D;
            a.z = 0D;
            s.areas.add(a);
        });

        this.sel = at;
    }

    private void deleteSelected()
    {
        this.mutate((s) ->
        {
            if (this.sel < s.routes.size())
            {
                s.routes.remove(this.sel);
            }
            else
            {
                int index = this.sel - s.routes.size();

                if (index < s.areas.size())
                {
                    s.areas.remove(index);
                }
            }
        });

        this.sel = Math.max(0, this.sel - 1);
        this.pt = 0;
    }

    private String describeSelection()
    {
        SimScene scene = this.scene();
        int count = scene.routes.size() + scene.areas.size();

        if (count == 0)
        {
            return "Nothing yet, add a route or an area";
        }

        int index = Math.min(this.sel, count - 1);

        if (index < scene.routes.size())
        {
            return "Route " + (index + 1) + " (" + scene.routes.get(index).points.size() + " points)   " + (index + 1) + "/" + count;
        }

        SimScene.Area a = scene.areas.get(index - scene.routes.size());

        return SimScene.AREA_NAMES[Math.max(0, Math.min(SimScene.AREA_NAMES.length - 1, a.type))] + "   " + (index + 1) + "/" + count;
    }

    private String describePoint()
    {
        SimScene.Route r = this.currentRoute(this.scene());

        return r == null ? "" : "Point " + (Math.min(this.pt, r.points.size() - 1) + 1) + " / " + r.points.size();
    }

    private void refreshSelection()
    {
        SimScene scene = this.scene();
        int count = scene.routes.size() + scene.areas.size();

        if (this.sel >= count)
        {
            this.sel = Math.max(0, count - 1);
        }

        SimScene.Route route = this.currentRoute(scene);

        if (route != null && this.pt >= route.points.size())
        {
            this.pt = Math.max(0, route.points.size() - 1);
        }

        SimScene.Area area = this.currentArea(scene);
        int kind = count == 0 ? -1 : route != null ? 100 : (area == null ? -1 : area.type);

        if (kind != this.shownKind)
        {
            this.shownKind = kind;
            this.routeBox.setVisible(kind == 100);
            this.areaBox.setVisible(kind >= 0 && kind < 100);
            this.radiusRow.setVisible(kind != SimScene.A_FORBID_BOX);
            this.boxSize.setVisible(kind == SimScene.A_FORBID_BOX);
            this.dangerRow.setVisible(kind == SimScene.A_DANGER);
            this.soundBox.setVisible(kind == SimScene.A_SOUND);
            this.resizeAll();
        }
    }

    /* ---------- visibility ---------- */

    /** Shows or hides all simulation sections (used when the replay is not a crowd). */
    public void setActive(boolean active)
    {
        this.active = active;
        this.shownMode = -1;

        CrowdForm f = this.form.get();

        this.updateVisibility(f == null ? 0 : f.simMode.get());
    }

    public boolean owns(UISection section)
    {
        return this.sections.contains(section);
    }

    private void updateVisibility(int mode)
    {
        if (mode == this.shownMode)
        {
            return;
        }

        this.shownMode = mode;

        boolean walking = this.active && (mode == CrowdForm.MODE_WANDER || mode == CrowdForm.MODE_ROUTES);

        this.secSim.setVisible(this.active);
        this.secWalkers.setVisible(walking);
        this.secPeople.setVisible(walking);
        this.secScene.setVisible(walking);
        this.secBattle.setVisible(this.active && mode == CrowdForm.MODE_BATTLE);
        this.walkersRoutesOnly.setVisible(mode == CrowdForm.MODE_ROUTES);
        this.resizeAll();
    }

    private void resizeAll()
    {
        UIElement parent = this.secSim.getParent();

        if (parent != null)
        {
            parent.resize();
        }
    }
}
