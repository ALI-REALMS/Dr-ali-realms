package Glaxium.Crowd.client.ui;

import Glaxium.Crowd.forms.CrowdForm;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UISection;
import mchorse.bbs_mod.ui.framework.elements.buttons.UICirculate;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UISliderTrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.utils.UI;

import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class UICrowdReplayPanel extends UIElement
{
    private final Supplier<Replay> replaySupplier;
    private final Consumer<Consumer<Replay>> editRunner;
    private final Runnable syncEntities;

    // General
    public UICirculate crowdType;
    public UITrackpad amount;
    public UITrackpad seed;

    // Grid (Line)
    public UITrackpad gridRowsX;
    public UITrackpad gridRowsZ;
    public UITrackpad gridSpacingX;
    public UITrackpad gridSpacingZ;
    public UIToggle gridGround;
    public UITrackpad gridGroundUpLimit;
    public UITrackpad gridGroundDownLimit;

    // Circle
    public UITrackpad circleRadius;
    public UITrackpad circleInnerRadius;
    public UISliderTrackpad circleAngle;
    public UITrackpad circleRowsX;
    public UITrackpad circleRowsZ;
    public UIToggle circleGround;
    public UITrackpad circleGroundUpLimit;
    public UITrackpad circleGroundDownLimit;

    // Stadium
    public UITrackpad stadiumRowsX;
    public UITrackpad stadiumRowsZ;
    public UITrackpad stadiumSpacingX;
    public UITrackpad stadiumSpacingZ;
    public UITrackpad stadiumStepX;
    public UITrackpad stadiumStepY;

    // Variation
    public UITrackpad posJitter;
    public UITrackpad rotJitter;

    // Sections
    public UISection sectionGeneral;
    public UISection sectionLine;
    public UISection sectionCircle;
    public UISection sectionStadium;
    public UISection sectionVariation;
    public UISection sectionLookAt;

    public UICrowdLookAt lookAt;
    public UICrowdSim sim;

    public UICrowdReplayPanel(Supplier<Replay> replaySupplier, Consumer<Consumer<Replay>> editRunner, Runnable syncEntities, Supplier<Map<String, IEntity>> entities)
    {
        super();
        this.replaySupplier = replaySupplier;
        this.editRunner = editRunner;
        this.syncEntities = syncEntities;

        // General
        this.crowdType = new UICirculate((b) ->
        {
            this.edit((f) -> f.crowdType.set(b.getValue()));
            this.updateTypeSections();
        });
        this.crowdType.addLabel(IKey.constant("Line / Grid"));
        this.crowdType.addLabel(IKey.constant("Circle"));
        this.crowdType.addLabel(IKey.constant("Stadium"));
        this.crowdType.valueBinding(() ->
        {
            CrowdForm f = this.getCrowdForm();
            if (f != null && this.crowdType.getValue() != f.crowdType.get())
            {
                this.crowdType.setValue(f.crowdType.get());
            }
        });

        this.amount = new UITrackpad((v) -> this.edit((f) -> f.amount.set(v.intValue()))).integer().limit(1, 10000);
        this.bindTrackpad(this.amount, (f) -> f.amount.get().doubleValue());

        this.seed = new UITrackpad((v) -> this.edit((f) -> f.seed.set(v.intValue()))).integer();
        this.bindTrackpad(this.seed, (f) -> f.seed.get().doubleValue());

        // Grid (Line)
        this.gridRowsX = new UITrackpad((v) -> this.edit((f) ->
        {
            f.gridRowsX.set(v.intValue());
            f.amount.set(f.gridRowsX.get() * f.gridRowsZ.get());
        })).integer().limit(1, 1000);
        this.bindTrackpad(this.gridRowsX, (f) -> f.gridRowsX.get().doubleValue());

        this.gridRowsZ = new UITrackpad((v) -> this.edit((f) ->
        {
            f.gridRowsZ.set(v.intValue());
            f.amount.set(f.gridRowsX.get() * f.gridRowsZ.get());
        })).integer().limit(1, 1000);
        this.bindTrackpad(this.gridRowsZ, (f) -> f.gridRowsZ.get().doubleValue());

        this.gridSpacingX = new UITrackpad((v) -> this.edit((f) -> f.gridSpacingX.set(v.floatValue()))).limit(0.1, 100);
        this.bindTrackpad(this.gridSpacingX, (f) -> f.gridSpacingX.get().doubleValue());

        this.gridSpacingZ = new UITrackpad((v) -> this.edit((f) -> f.gridSpacingZ.set(v.floatValue()))).limit(0.1, 100);
        this.bindTrackpad(this.gridSpacingZ, (f) -> f.gridSpacingZ.get().doubleValue());

        this.gridGround = new UIToggle(IKey.constant("Ground to Terrain"), (b) ->
        {
            this.edit((f) -> f.ground.set(b.getValue()));
            this.updateGroundLimitsLock();
        });
        this.gridGround.valueBinding(() ->
        {
            CrowdForm f = this.getCrowdForm();
            if (f != null && this.gridGround.getValue() != f.ground.get())
            {
                this.gridGround.setValue(f.ground.get());
                this.updateGroundLimitsLock();
            }
        });

        this.gridGroundUpLimit = new UITrackpad((v) -> this.edit((f) -> f.groundUpLimit.set(v.floatValue()))).limit(0, 100);
        this.bindTrackpad(this.gridGroundUpLimit, (f) -> f.groundUpLimit.get().doubleValue());

        this.gridGroundDownLimit = new UITrackpad((v) -> this.edit((f) -> f.groundDownLimit.set(v.floatValue()))).limit(0, 100);
        this.bindTrackpad(this.gridGroundDownLimit, (f) -> f.groundDownLimit.get().doubleValue());

        // Circle
        this.circleRadius = new UITrackpad((v) -> this.edit((f) ->
        {
            float newOuter = Math.max(0.1F, v.floatValue());
            f.circleRadius.set(newOuter);
            if (f.circleInnerRadius.get() > newOuter)
            {
                f.circleInnerRadius.set(newOuter);
            }
        })).limit(0.1, 1000);
        this.bindTrackpad(this.circleRadius, (f) -> f.circleRadius.get().doubleValue());

        this.circleInnerRadius = new UITrackpad((v) -> this.edit((f) ->
        {
            float newInner = Math.max(0.0F, v.floatValue());
            float outer = f.circleRadius.get();
            f.circleInnerRadius.set(Math.min(newInner, outer));
        })).limit(0.0, 1000);
        this.bindTrackpad(this.circleInnerRadius, (f) -> f.circleInnerRadius.get().doubleValue());

        this.circleAngle = new UISliderTrackpad((v) -> this.edit((f) -> f.circleAngle.set(v.floatValue())));
        this.circleAngle.limit(0, 360).setValue(360);
        this.circleAngle.valueBinding(() ->
        {
            CrowdForm f = this.getCrowdForm();
            if (f != null && Math.abs(this.circleAngle.getValue() - f.circleAngle.get()) > 0.01)
            {
                this.circleAngle.setValue(f.circleAngle.get());
            }
        });

        this.circleRowsX = new UITrackpad((v) -> this.edit((f) ->
        {
            f.circleRowsX.set(v.intValue());
            f.amount.set(f.circleRowsX.get() * f.circleRowsZ.get());
        })).integer().limit(1, 1000);
        this.bindTrackpad(this.circleRowsX, (f) -> f.circleRowsX.get().doubleValue());

        this.circleRowsZ = new UITrackpad((v) -> this.edit((f) ->
        {
            f.circleRowsZ.set(v.intValue());
            f.amount.set(f.circleRowsX.get() * f.circleRowsZ.get());
        })).integer().limit(1, 1000);
        this.bindTrackpad(this.circleRowsZ, (f) -> f.circleRowsZ.get().doubleValue());

        this.circleGround = new UIToggle(IKey.constant("Ground to Terrain"), (b) ->
        {
            this.edit((f) -> f.ground.set(b.getValue()));
            this.updateGroundLimitsLock();
        });
        this.circleGround.valueBinding(() ->
        {
            CrowdForm f = this.getCrowdForm();
            if (f != null && this.circleGround.getValue() != f.ground.get())
            {
                this.circleGround.setValue(f.ground.get());
                this.updateGroundLimitsLock();
            }
        });

        this.circleGroundUpLimit = new UITrackpad((v) -> this.edit((f) -> f.groundUpLimit.set(v.floatValue()))).limit(0, 100);
        this.bindTrackpad(this.circleGroundUpLimit, (f) -> f.groundUpLimit.get().doubleValue());

        this.circleGroundDownLimit = new UITrackpad((v) -> this.edit((f) -> f.groundDownLimit.set(v.floatValue()))).limit(0, 100);
        this.bindTrackpad(this.circleGroundDownLimit, (f) -> f.groundDownLimit.get().doubleValue());

        // Stadium
        this.stadiumRowsX = new UITrackpad((v) -> this.edit((f) ->
        {
            f.stadiumRowsX.set(v.intValue());
            f.amount.set(f.stadiumRowsX.get() * f.stadiumRowsZ.get());
        })).integer().limit(1, 1000);
        this.bindTrackpad(this.stadiumRowsX, (f) -> f.stadiumRowsX.get().doubleValue());

        this.stadiumRowsZ = new UITrackpad((v) -> this.edit((f) ->
        {
            f.stadiumRowsZ.set(v.intValue());
            f.amount.set(f.stadiumRowsX.get() * f.stadiumRowsZ.get());
        })).integer().limit(1, 1000);
        this.bindTrackpad(this.stadiumRowsZ, (f) -> f.stadiumRowsZ.get().doubleValue());

        this.stadiumSpacingX = new UITrackpad((v) -> this.edit((f) -> f.stadiumSpacingX.set(v.floatValue()))).limit(0.1, 100);
        this.bindTrackpad(this.stadiumSpacingX, (f) -> f.stadiumSpacingX.get().doubleValue());

        this.stadiumSpacingZ = new UITrackpad((v) -> this.edit((f) -> f.stadiumSpacingZ.set(v.floatValue()))).limit(0.1, 100);
        this.bindTrackpad(this.stadiumSpacingZ, (f) -> f.stadiumSpacingZ.get().doubleValue());

        this.stadiumStepX = new UITrackpad((v) -> this.edit((f) -> f.stadiumStepX.set(v.floatValue()))).limit(-20, 20);
        this.bindTrackpad(this.stadiumStepX, (f) -> f.stadiumStepX.get().doubleValue());

        this.stadiumStepY = new UITrackpad((v) -> this.edit((f) -> f.stadiumStepY.set(v.floatValue()))).limit(-20, 20);
        this.bindTrackpad(this.stadiumStepY, (f) -> f.stadiumStepY.get().doubleValue());

        // Variation
        this.posJitter = new UITrackpad((v) -> this.edit((f) -> f.posJitter.set(v.floatValue()))).limit(0.0, 5.0);
        this.bindTrackpad(this.posJitter, (f) -> f.posJitter.get().doubleValue());

        this.rotJitter = new UITrackpad((v) -> this.edit((f) -> f.rotJitter.set(v.floatValue()))).limit(0.0, 180.0);
        this.bindTrackpad(this.rotJitter, (f) -> f.rotJitter.get().doubleValue());

        // Sections
        this.sectionGeneral = new UISection(IKey.constant("General"));
        this.sectionGeneral.fields.add(
            UI.labelRow(IKey.constant("Crowd Type"), this.crowdType),
            UI.labelRow(IKey.constant("Amount"), this.amount),
            UI.labelRow(IKey.constant("Seed"), this.seed)
        );

        this.sectionLine = new UISection(IKey.constant("Grid (Line) Settings"));
        this.sectionLine.fields.add(
            UI.labelRow(IKey.constant("Rows (X / Z)"), UI.row(this.gridRowsX, this.gridRowsZ)),
            UI.labelRow(IKey.constant("Spacing (X / Z)"), UI.row(this.gridSpacingX, this.gridSpacingZ)),
            this.gridGround,
            UI.labelRow(IKey.constant("Ground Up / Down Limit"), UI.row(this.gridGroundUpLimit, this.gridGroundDownLimit))
        );

        this.sectionCircle = new UISection(IKey.constant("Circle Settings"));
        this.sectionCircle.fields.add(
            UI.labelRow(IKey.constant("Radius (Inner / Outer)"), UI.row(this.circleInnerRadius, this.circleRadius)),
            UI.labelRow(IKey.constant("Rows (X / Z)"), UI.row(this.circleRowsX, this.circleRowsZ)),
            UI.labelRow(IKey.constant("Arc Angle (360°)"), this.circleAngle),
            this.circleGround,
            UI.labelRow(IKey.constant("Ground Up / Down Limit"), UI.row(this.circleGroundUpLimit, this.circleGroundDownLimit))
        );

        this.sectionStadium = new UISection(IKey.constant("Stadium Settings"));
        this.sectionStadium.fields.add(
            UI.labelRow(IKey.constant("Rows (X / Z)"), UI.row(this.stadiumRowsX, this.stadiumRowsZ)),
            UI.labelRow(IKey.constant("Spacing (X / Z)"), UI.row(this.stadiumSpacingX, this.stadiumSpacingZ)),
            UI.labelRow(IKey.constant("Step (X / Y)"), UI.row(this.stadiumStepX, this.stadiumStepY))
        );

        this.sectionVariation = new UISection(IKey.constant("Variation & Jitter"));
        this.sectionVariation.fields.add(
            UI.labelRow(IKey.constant("Position Jitter"), this.posJitter),
            UI.labelRow(IKey.constant("Rotation Jitter"), this.rotJitter)
        );

        this.sectionLookAt = new UISection(IKey.constant("Look At"));
        this.lookAt = new UICrowdLookAt(this.sectionLookAt, this::getCrowdForm, this::edit, entities);
        this.sim = new UICrowdSim((name) -> new UISection(IKey.constant(name)), this::getCrowdForm, this::edit, entities);

        this.updateGroundLimitsLock();
    }

    @Override
    public void render(UIContext context)
    {
        this.updateGroundLimitsLock();
        this.amount.setEnabled(false);
        super.render(context);
    }

    private void updateGroundLimitsLock()
    {
        CrowdForm f = this.getCrowdForm();
        boolean isGrounded = (f != null) && f.ground.get();
        this.gridGroundUpLimit.setEnabled(isGrounded);
        this.gridGroundDownLimit.setEnabled(isGrounded);
        this.circleGroundUpLimit.setEnabled(isGrounded);
        this.circleGroundDownLimit.setEnabled(isGrounded);
    }

    private void bindTrackpad(UITrackpad trackpad, java.util.function.Function<CrowdForm, Double> val)
    {
        trackpad.valueBinding(() ->
        {
            CrowdForm f = this.getCrowdForm();
            if (f != null)
            {
                double d = val.apply(f);
                if (Math.abs(trackpad.getValue() - d) > 0.0001)
                {
                    trackpad.setValue(d);
                }
            }
        });
    }

    private CrowdForm getCrowdForm()
    {
        Replay r = this.replaySupplier.get();
        if (r != null && r.form.get() instanceof CrowdForm cf)
        {
            return cf;
        }
        return null;
    }

    private void edit(Consumer<CrowdForm> consumer)
    {
        this.editRunner.accept((replay) ->
        {
            if (replay.form.get() instanceof CrowdForm cf)
            {
                consumer.accept(cf);
            }
        });
        if (this.syncEntities != null)
        {
            this.syncEntities.run();
        }
    }

    public void updateTypeSections()
    {
        CrowdForm f = this.getCrowdForm();
        if (f == null) return;

        int type = f.crowdType.get();
        this.sectionLine.setVisible(type == CrowdForm.TYPE_LINE);
        this.sectionCircle.setVisible(type == CrowdForm.TYPE_CIRCLE);
        this.sectionStadium.setVisible(type == CrowdForm.TYPE_STADIUM);

        this.updateGroundLimitsLock();

        UIElement parent = this.sectionGeneral.getParent();
        if (parent != null)
        {
            parent.resize();
        }
    }
}
