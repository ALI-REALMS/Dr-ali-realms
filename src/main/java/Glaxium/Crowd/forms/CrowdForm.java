package Glaxium.Crowd.forms;

import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.settings.values.numeric.ValueBoolean;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.ui.utils.icons.Icon;
import mchorse.bbs_mod.ui.utils.icons.Icons;

/**
 * Crowd form representing a procedural crowd entity/system.
 * Wipes out unneeded actor properties and tracks only procedural crowd settings and model body parts.
 */
public class CrowdForm extends Form
{
    public static final int TYPE_LINE = 0;
    public static final int TYPE_CIRCLE = 1;
    public static final int TYPE_STADIUM = 2;

    // General crowd properties
    public final ValueInt crowdType = (ValueInt) new ValueInt("crowd_type", TYPE_LINE).invisible();
    public final ValueInt amount = (ValueInt) new ValueInt("amount", 20).invisible();
    public final ValueInt seed = (ValueInt) new ValueInt("seed", 12345).invisible();
    public final ValueBoolean ground = (ValueBoolean) new ValueBoolean("ground", true).invisible();
    public final ValueFloat groundUpLimit = (ValueFloat) new ValueFloat("ground_up_limit", 10.0F).invisible();
    public final ValueFloat groundDownLimit = (ValueFloat) new ValueFloat("ground_down_limit", 10.0F).invisible();

    // Grid (Line) distribution
    public final ValueInt gridRowsX = (ValueInt) new ValueInt("grid_rows_x", 10).invisible();
    public final ValueInt gridRowsZ = (ValueInt) new ValueInt("grid_rows_z", 2).invisible();
    public final ValueFloat gridSpacingX = (ValueFloat) new ValueFloat("grid_spacing_x", 1.5F).invisible();
    public final ValueFloat gridSpacingZ = (ValueFloat) new ValueFloat("grid_spacing_z", 1.5F).invisible();

    // Circle distribution
    public final ValueFloat circleRadius = (ValueFloat) new ValueFloat("circle_radius", 6.0F).invisible();
    public final ValueFloat circleInnerRadius = (ValueFloat) new ValueFloat("circle_inner_radius", 0.0F).invisible();
    public final ValueFloat circleAngle = (ValueFloat) new ValueFloat("circle_angle", 360.0F).invisible();
    public final ValueInt circleRowsX = (ValueInt) new ValueInt("circle_rows_x", 10).invisible();
    public final ValueInt circleRowsZ = (ValueInt) new ValueInt("circle_rows_z", 1).invisible();
    public final ValueInt circleFacing = (ValueInt) new ValueInt("circle_facing", 0).invisible();

    // Stadium distribution
    public final ValueInt stadiumRowsX = (ValueInt) new ValueInt("stadium_rows_x", 10).invisible();
    public final ValueInt stadiumRowsZ = (ValueInt) new ValueInt("stadium_rows_z", 5).invisible();
    public final ValueFloat stadiumSpacingX = (ValueFloat) new ValueFloat("stadium_spacing_x", 1.5F).invisible();
    public final ValueFloat stadiumSpacingZ = (ValueFloat) new ValueFloat("stadium_spacing_z", 1.0F).invisible();
    public final ValueFloat stadiumStepX = (ValueFloat) new ValueFloat("stadium_step_x", 0.0F).invisible();
    public final ValueFloat stadiumStepY = (ValueFloat) new ValueFloat("stadium_step_y", 0.5F).invisible();

    // Variation
    public final ValueFloat posJitter = (ValueFloat) new ValueFloat("pos_jitter", 0.0F).invisible();
    public final ValueFloat rotJitter = (ValueFloat) new ValueFloat("rot_jitter", 0.0F).invisible();

    // Look At. The three visible values can be keyframed; once a track has keyframes it overrides the setting.
    public final ValueCrowdLookAt lookAt = new ValueCrowdLookAt("look_at");
    /** 1 = the head turns, 0 = it doesn't. A float so a keyframe can fade it. */
    public final ValueFloat lookHead = new ValueFloat("look_head", 1.0F);
    /** 1 = the body turns, 0 = it doesn't. A float so a keyframe can fade it. */
    public final ValueFloat lookBody = new ValueFloat("look_body", 1.0F);
    public final ValueFloat randomHeadLimit = (ValueFloat) new ValueFloat("random_head_limit", 30.0F).invisible();
    public final ValueFloat randomBodyLimit = (ValueFloat) new ValueFloat("random_body_limit", 45.0F).invisible();

    public CrowdForm()
    {
        super();

        // Wipe default General/Material values to avoid unneeded data bloat
        this.removeAll();

        // Register crowd properties
        this.add(this.crowdType);
        this.add(this.amount);
        this.add(this.seed);
        this.add(this.ground);
        this.add(this.groundUpLimit);
        this.add(this.groundDownLimit);

        this.add(this.gridRowsX);
        this.add(this.gridRowsZ);
        this.add(this.gridSpacingX);
        this.add(this.gridSpacingZ);

        this.add(this.circleRadius);
        this.add(this.circleInnerRadius);
        this.add(this.circleAngle);
        this.add(this.circleRowsX);
        this.add(this.circleRowsZ);
        this.add(this.circleFacing);

        this.add(this.stadiumRowsX);
        this.add(this.stadiumRowsZ);
        this.add(this.stadiumSpacingX);
        this.add(this.stadiumSpacingZ);
        this.add(this.stadiumStepX);
        this.add(this.stadiumStepY);

        this.add(this.posJitter);
        this.add(this.rotJitter);

        this.add(this.lookAt);
        this.add(this.lookHead);
        this.add(this.lookBody);
        this.add(this.randomHeadLimit);
        this.add(this.randomBodyLimit);

        // Retain only body parts for model selection in the crowd
        this.add(this.parts);
    }

    @Override
    public Icon getIcon()
    {
        return Icons.USER;
    }

    @Override
    public String getDefaultDisplayName()
    {
        return "Crowd";
    }

    @Override
    public boolean equals(Object obj)
    {
        if (this == obj)
        {
            return true;
        }

        if (obj == null || obj.getClass() != this.getClass())
        {
            return false;
        }

        return super.equals(obj);
    }
}
