package Glaxium.Crowd.client.ui;

import Glaxium.Crowd.forms.CrowdForm;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.forms.editors.forms.UIForm;
import mchorse.bbs_mod.ui.forms.editors.panels.UIFormPanel;
import mchorse.bbs_mod.ui.framework.elements.UISection;
import mchorse.bbs_mod.ui.framework.elements.buttons.UICirculate;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UISliderTrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.UIPropTransform;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.ui.utils.values.UIValues;

import mchorse.bbs_mod.ui.framework.UIContext;
import java.util.function.Consumer;

/**
 * Editor for CrowdForm with custom procedural crowd settings and zero actor bloat.
 */
public class UICrowdForm extends UIForm<CrowdForm>
{
    public final UICrowdPanel crowdPanel;

    public UICrowdForm()
    {
        super();

        this.crowdPanel = new UICrowdPanel(this);
        this.defaultPanel = this.crowdPanel;

        this.registerPanel(this.crowdPanel, IKey.constant("Crowd Settings"), Icons.USER);
    }

    @Override
    public UIPropTransform getEditableTransform()
    {
        return null;
    }

    @Override
    public void collectUndoData(MapType data)
    {
        if (this.view != null && this.view.options != null)
        {
            super.collectUndoData(data);
        }
    }

    @Override
    public void applyUndoData(MapType data)
    {
        if (this.view != null && this.view.options != null && !this.panels.isEmpty())
        {
            super.applyUndoData(data);
        }
    }

    public static class UICrowdPanel extends UIFormPanel<CrowdForm>
    {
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

        public UICrowdPanel(UIForm editor)
        {
            super(editor);

            this.crowdType = new UICirculate((b) ->
            {
                if (this.form != null)
                {
                    this.form.crowdType.set(b.getValue());
                    this.updateTypeSections();
                }
            });
            this.crowdType.addLabel(IKey.constant("Line / Grid"));
            this.crowdType.addLabel(IKey.constant("Circle"));
            this.crowdType.addLabel(IKey.constant("Stadium"));

            this.amount = UIValues.trackpad(() -> this.form == null ? null : this.form.amount).integer().limit(1, 10000);
            this.seed = UIValues.trackpad(() -> this.form == null ? null : this.form.seed).integer();

            // Grid (Line)
            this.gridRowsX = UIValues.trackpad(() -> this.form == null ? null : this.form.gridRowsX).integer().limit(1, 1000);
            this.gridRowsX.callback = (v) ->
            {
                if (this.form != null)
                {
                    this.form.gridRowsX.set(v.intValue());
                    this.form.amount.set(this.form.gridRowsX.get() * this.form.gridRowsZ.get());
                }
            };
            this.gridRowsZ = UIValues.trackpad(() -> this.form == null ? null : this.form.gridRowsZ).integer().limit(1, 1000);
            this.gridRowsZ.callback = (v) ->
            {
                if (this.form != null)
                {
                    this.form.gridRowsZ.set(v.intValue());
                    this.form.amount.set(this.form.gridRowsX.get() * this.form.gridRowsZ.get());
                }
            };
            this.gridSpacingX = UIValues.trackpad(() -> this.form == null ? null : this.form.gridSpacingX).limit(0.1, 100);
            this.gridSpacingZ = UIValues.trackpad(() -> this.form == null ? null : this.form.gridSpacingZ).limit(0.1, 100);
            this.gridGround = UIValues.toggle(IKey.constant("Ground to Terrain"), () -> this.form == null ? null : this.form.ground);
            this.gridGroundUpLimit = UIValues.trackpad(() -> this.form == null ? null : this.form.groundUpLimit).limit(0, 100);
            this.gridGroundDownLimit = UIValues.trackpad(() -> this.form == null ? null : this.form.groundDownLimit).limit(0, 100);

            // Circle
            this.circleRadius = UIValues.trackpad(() -> this.form == null ? null : this.form.circleRadius).limit(0.1, 1000);
            this.circleRadius.callback = (v) ->
            {
                if (this.form != null)
                {
                    float newOuter = Math.max(0.1F, v.floatValue());
                    this.form.circleRadius.set(newOuter);
                    if (this.form.circleInnerRadius.get() > newOuter)
                    {
                        this.form.circleInnerRadius.set(newOuter);
                    }
                }
            };

            this.circleInnerRadius = UIValues.trackpad(() -> this.form == null ? null : this.form.circleInnerRadius).limit(0.0, 1000);
            this.circleInnerRadius.callback = (v) ->
            {
                if (this.form != null)
                {
                    float newInner = Math.max(0.0F, v.floatValue());
                    float outer = this.form.circleRadius.get();
                    this.form.circleInnerRadius.set(Math.min(newInner, outer));
                }
            };

            this.circleGround = UIValues.toggle(IKey.constant("Ground to Terrain"), () -> this.form == null ? null : this.form.ground);
            this.circleGroundUpLimit = UIValues.trackpad(() -> this.form == null ? null : this.form.groundUpLimit).limit(0, 100);
            this.circleGroundDownLimit = UIValues.trackpad(() -> this.form == null ? null : this.form.groundDownLimit).limit(0, 100);
            this.circleAngle = new UISliderTrackpad((v) ->
            {
                if (this.form != null)
                {
                    this.form.circleAngle.set(v.floatValue());
                }
            });
            this.circleAngle.limit(0, 360).setValue(360);
            this.circleAngle.valueBinding(() ->
            {
                if (this.form != null && Math.abs(this.circleAngle.getValue() - this.form.circleAngle.get()) > 0.01)
                {
                    this.circleAngle.setValue(this.form.circleAngle.get());
                }
            });

            this.circleRowsX = UIValues.trackpad(() -> this.form == null ? null : this.form.circleRowsX).integer().limit(1, 1000);
            this.circleRowsX.callback = (v) ->
            {
                if (this.form != null)
                {
                    this.form.circleRowsX.set(v.intValue());
                    this.form.amount.set(this.form.circleRowsX.get() * this.form.circleRowsZ.get());
                }
            };

            this.circleRowsZ = UIValues.trackpad(() -> this.form == null ? null : this.form.circleRowsZ).integer().limit(1, 1000);
            this.circleRowsZ.callback = (v) ->
            {
                if (this.form != null)
                {
                    this.form.circleRowsZ.set(v.intValue());
                    this.form.amount.set(this.form.circleRowsX.get() * this.form.circleRowsZ.get());
                }
            };

            // Stadium
            this.stadiumRowsX = UIValues.trackpad(() -> this.form == null ? null : this.form.stadiumRowsX).integer().limit(1, 1000);
            this.stadiumRowsX.callback = (v) ->
            {
                if (this.form != null)
                {
                    this.form.stadiumRowsX.set(v.intValue());
                    this.form.amount.set(this.form.stadiumRowsX.get() * this.form.stadiumRowsZ.get());
                }
            };
            this.stadiumRowsZ = UIValues.trackpad(() -> this.form == null ? null : this.form.stadiumRowsZ).integer().limit(1, 1000);
            this.stadiumRowsZ.callback = (v) ->
            {
                if (this.form != null)
                {
                    this.form.stadiumRowsZ.set(v.intValue());
                    this.form.amount.set(this.form.stadiumRowsX.get() * this.form.stadiumRowsZ.get());
                }
            };
            this.stadiumSpacingX = UIValues.trackpad(() -> this.form == null ? null : this.form.stadiumSpacingX).limit(0.1, 100);
            this.stadiumSpacingZ = UIValues.trackpad(() -> this.form == null ? null : this.form.stadiumSpacingZ).limit(0.1, 100);
            this.stadiumStepX = UIValues.trackpad(() -> this.form == null ? null : this.form.stadiumStepX).limit(-20, 20);
            this.stadiumStepY = UIValues.trackpad(() -> this.form == null ? null : this.form.stadiumStepY).limit(-20, 20);

            // Variation
            this.posJitter = UIValues.trackpad(() -> this.form == null ? null : this.form.posJitter).limit(0.0, 5.0);
            this.rotJitter = UIValues.trackpad(() -> this.form == null ? null : this.form.rotJitter).limit(0.0, 180.0);

            // Build Sections
            this.sectionGeneral = this.section(IKey.constant("General"), "crowd.general", true);
            this.sectionGeneral.fields.add(
                UI.labelRow(IKey.constant("Crowd Type"), this.crowdType),
                UI.labelRow(IKey.constant("Amount"), this.amount),
                UI.labelRow(IKey.constant("Seed"), this.seed)
            );

            this.sectionLine = this.section(IKey.constant("Grid (Line) Settings"), "crowd.line", true);
            this.sectionLine.fields.add(
                UI.labelRow(IKey.constant("Rows (X / Z)"), UI.row(this.gridRowsX, this.gridRowsZ)),
                UI.labelRow(IKey.constant("Spacing (X / Z)"), UI.row(this.gridSpacingX, this.gridSpacingZ)),
                this.gridGround,
                UI.labelRow(IKey.constant("Ground Up / Down Limit"), UI.row(this.gridGroundUpLimit, this.gridGroundDownLimit))
            );

            this.sectionCircle = this.section(IKey.constant("Circle Settings"), "crowd.circle", true);
            this.sectionCircle.fields.add(
                UI.labelRow(IKey.constant("Radius (Inner / Outer)"), UI.row(this.circleInnerRadius, this.circleRadius)),
                UI.labelRow(IKey.constant("Rows (X / Z)"), UI.row(this.circleRowsX, this.circleRowsZ)),
                UI.labelRow(IKey.constant("Arc Angle (360°)"), this.circleAngle),
                this.circleGround,
                UI.labelRow(IKey.constant("Ground Up / Down Limit"), UI.row(this.circleGroundUpLimit, this.circleGroundDownLimit))
            );

            this.sectionStadium = this.section(IKey.constant("Stadium Settings"), "crowd.stadium", true);
            this.sectionStadium.fields.add(
                UI.labelRow(IKey.constant("Rows (X / Z)"), UI.row(this.stadiumRowsX, this.stadiumRowsZ)),
                UI.labelRow(IKey.constant("Spacing (X / Z)"), UI.row(this.stadiumSpacingX, this.stadiumSpacingZ)),
                UI.labelRow(IKey.constant("Step (X / Y)"), UI.row(this.stadiumStepX, this.stadiumStepY))
            );

            this.sectionVariation = this.section(IKey.constant("Variation & Jitter"), "crowd.variation", false);
            this.sectionVariation.fields.add(
                UI.labelRow(IKey.constant("Position Jitter"), this.posJitter),
                UI.labelRow(IKey.constant("Rotation Jitter"), this.rotJitter)
            );

            this.sectionLookAt = this.section(IKey.constant("Look At"), "crowd.look_at", false);
            this.lookAt = new UICrowdLookAt(
                this.sectionLookAt,
                () -> this.form,
                (consumer) ->
                {
                    if (this.form != null)
                    {
                        consumer.accept(this.form);
                    }
                },
                () -> Glaxium.Crowd.client.CrowdLookAtSolver.editorEntities == null ? null : Glaxium.Crowd.client.CrowdLookAtSolver.editorEntities.get()
            );

            this.sim = new UICrowdSim(
                (name) -> this.section(IKey.constant(name), "crowd.sim." + name, name.equals("Simulation")),
                () -> this.form,
                (consumer) ->
                {
                    if (this.form != null)
                    {
                        consumer.accept(this.form);
                    }
                },
                () -> Glaxium.Crowd.client.CrowdLookAtSolver.editorEntities == null ? null : Glaxium.Crowd.client.CrowdLookAtSolver.editorEntities.get()
            );

            this.options.add(
                this.sectionGeneral,
                this.sectionLine,
                this.sectionCircle,
                this.sectionStadium,
                this.sectionLookAt,
                this.sectionVariation
            );
            this.options.add(this.sim.sections.toArray(new UISection[0]));

            this.updateGroundLimitsLock();
        }

        public void updateGroundLimitsLock()
        {
            boolean isGrounded = this.form != null && this.form.ground.get();
            this.gridGroundUpLimit.setEnabled(isGrounded);
            this.gridGroundDownLimit.setEnabled(isGrounded);
            this.circleGroundUpLimit.setEnabled(isGrounded);
            this.circleGroundDownLimit.setEnabled(isGrounded);
        }

        @Override
        public void render(UIContext context)
        {
            this.updateGroundLimitsLock();
            super.render(context);
        }

        @Override
        public void startEdit(CrowdForm form)
        {
            super.startEdit(form);

            if (form != null)
            {
                this.crowdType.setValue(form.crowdType.get());
                this.updateTypeSections();
                this.updateGroundLimitsLock();
            }
        }

        public void updateTypeSections()
        {
            if (this.form == null)
            {
                return;
            }

            int type = this.form.crowdType.get();
            this.sectionLine.setVisible(type == CrowdForm.TYPE_LINE);
            this.sectionCircle.setVisible(type == CrowdForm.TYPE_CIRCLE);
            this.sectionStadium.setVisible(type == CrowdForm.TYPE_STADIUM);

            this.options.resize();
        }
    }
}
