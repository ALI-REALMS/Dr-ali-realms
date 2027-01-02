package Glaxium.Crowd.forms;

import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.settings.values.numeric.ValueBoolean;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.settings.values.core.ValueString;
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


    // Simulation (walking crowds, routes, battles)
    public static final int MODE_STATIC = 0;
    public static final int MODE_WANDER = 1;
    public static final int MODE_ROUTES = 2;
    public static final int MODE_BATTLE = 3;

    public final ValueInt simMode = (ValueInt) new ValueInt("sim_mode", 0).invisible();
    public final ValueFloat walkSpeed = (ValueFloat) new ValueFloat("walk_speed", 1.5F).invisible();
    public final ValueFloat speedJitter = (ValueFloat) new ValueFloat("speed_jitter", 0.2F).invisible();
    public final ValueFloat runMultiplier = (ValueFloat) new ValueFloat("run_multiplier", 2.6F).invisible();
    public final ValueBoolean runOn = (ValueBoolean) new ValueBoolean("run_on", false).invisible();
    public final ValueInt runTick = (ValueInt) new ValueInt("run_tick", 0).invisible();
    public final ValueBoolean gatherOn = (ValueBoolean) new ValueBoolean("gather_on", false).invisible();
    public final ValueInt gatherTick = (ValueInt) new ValueInt("gather_tick", 0).invisible();
    public final ValueBoolean panicOn = (ValueBoolean) new ValueBoolean("panic_on", false).invisible();
    public final ValueInt panicTick = (ValueInt) new ValueInt("panic_tick", 0).invisible();
    public final ValueFloat hurry = (ValueFloat) new ValueFloat("hurry", 0.0F).invisible();
    public final ValueFloat friend = (ValueFloat) new ValueFloat("friend", 0.5F).invisible();
    public final ValueInt groupSize = (ValueInt) new ValueInt("group_size", 3).invisible();
    public final ValueBoolean dodge = (ValueBoolean) new ValueBoolean("dodge", true).invisible();
    public final ValueBoolean chatOn = (ValueBoolean) new ValueBoolean("chat_on", true).invisible();
    public final ValueFloat chatiness = (ValueFloat) new ValueFloat("chatiness", 0.5F).invisible();
    public final ValueFloat chatMin = (ValueFloat) new ValueFloat("chat_min", 3.0F).invisible();
    public final ValueFloat chatMax = (ValueFloat) new ValueFloat("chat_max", 8.0F).invisible();
    public final ValueFloat breaks = (ValueFloat) new ValueFloat("breaks", 0.3F).invisible();
    public final ValueFloat laneBias = (ValueFloat) new ValueFloat("lane_bias", 0.0F).invisible();
    public final ValueBoolean evenSpacing = (ValueBoolean) new ValueBoolean("even_spacing", false).invisible();
    public final ValueFloat mainReact = (ValueFloat) new ValueFloat("main_react", 5.0F).invisible();
    public final ValueBoolean showLines = (ValueBoolean) new ValueBoolean("show_lines", false).invisible();
    public final ValueBoolean showGuides = (ValueBoolean) new ValueBoolean("show_guides", true).invisible();
    public final ValueFloat enemyX = (ValueFloat) new ValueFloat("enemy_x", 0.0F).invisible();
    public final ValueFloat enemyZ = (ValueFloat) new ValueFloat("enemy_z", 30.0F).invisible();
    public final ValueInt battleTick = (ValueInt) new ValueInt("battle_tick", 40).invisible();
    public final ValueFloat battleReach = (ValueFloat) new ValueFloat("battle_reach", 1.3F).invisible();
    public final ValueFloat battleSpread = (ValueFloat) new ValueFloat("battle_spread", 3.0F).invisible();
    public final ValueFloat battleCharge = (ValueFloat) new ValueFloat("battle_charge", 5.0F).invisible();
    public final ValueFloat casualties = (ValueFloat) new ValueFloat("casualties", 0.5F).invisible();
    public final ValueFloat deathMin = (ValueFloat) new ValueFloat("death_min", 2.0F).invisible();
    public final ValueFloat deathMax = (ValueFloat) new ValueFloat("death_max", 14.0F).invisible();
    public final ValueString mainReplay = (ValueString) new ValueString("main_replay", "").invisible();
    public final ValueString enemyReplay = (ValueString) new ValueString("enemy_replay", "").invisible();
    public final ValueString lines = (ValueString) new ValueString("lines", "").invisible();
    public final ValueString scene = (ValueString) new ValueString("scene", "").invisible();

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

        this.add(this.simMode);
        this.add(this.walkSpeed);
        this.add(this.speedJitter);
        this.add(this.runMultiplier);
        this.add(this.runOn);
        this.add(this.runTick);
        this.add(this.gatherOn);
        this.add(this.gatherTick);
        this.add(this.panicOn);
        this.add(this.panicTick);
        this.add(this.hurry);
        this.add(this.friend);
        this.add(this.groupSize);
        this.add(this.dodge);
        this.add(this.chatOn);
        this.add(this.chatiness);
        this.add(this.chatMin);
        this.add(this.chatMax);
        this.add(this.breaks);
        this.add(this.laneBias);
        this.add(this.evenSpacing);
        this.add(this.mainReact);
        this.add(this.showLines);
        this.add(this.showGuides);
        this.add(this.enemyX);
        this.add(this.enemyZ);
        this.add(this.battleTick);
        this.add(this.battleReach);
        this.add(this.battleSpread);
        this.add(this.battleCharge);
        this.add(this.casualties);
        this.add(this.deathMin);
        this.add(this.deathMax);
        this.add(this.mainReplay);
        this.add(this.enemyReplay);
        this.add(this.lines);
        this.add(this.scene);

        // Retain only body parts for model selection in the crowd
        this.add(this.parts);
    }

    /** The simulation settings as a plain snapshot, for {@link Glaxium.Crowd.sim.CrowdSim}. */
    public Glaxium.Crowd.sim.SimParams toSimParams()
    {
        Glaxium.Crowd.sim.SimParams p = new Glaxium.Crowd.sim.SimParams();

        p.mode = this.simMode.get();
        p.amount = Math.max(1, this.amount.get());
        p.seed = this.seed.get();
        p.walkSpeed = this.walkSpeed.get();
        p.speedJitter = this.speedJitter.get();
        p.runMultiplier = Math.max(1F, this.runMultiplier.get());
        p.runOn = this.runOn.get();
        p.runTick = this.runTick.get();
        p.gatherOn = this.gatherOn.get();
        p.gatherTick = this.gatherTick.get();
        p.panicOn = this.panicOn.get();
        p.panicTick = this.panicTick.get();
        p.hurry = this.hurry.get();
        p.friend = this.friend.get();
        p.groupSize = Math.max(1, this.groupSize.get());
        p.dodge = this.dodge.get();
        p.chatOn = this.chatOn.get();
        p.chatiness = this.chatiness.get();
        p.chatMin = this.chatMin.get();
        p.chatMax = Math.max(this.chatMin.get(), this.chatMax.get());
        p.breaks = this.breaks.get();
        p.laneBias = this.laneBias.get();
        p.evenSpacing = this.evenSpacing.get();
        p.mainReact = this.mainReact.get();
        p.hasMain = !this.mainReplay.get().isEmpty();
        p.showLines = this.showLines.get();

        String text = this.lines.get();
        int count = 0;

        for (String line : text.split("\n"))
        {
            if (!line.trim().isEmpty())
            {
                count++;
            }
        }

        p.lineCount = count;
        p.battleTick = this.battleTick.get();
        p.battleReach = this.battleReach.get();
        p.battleSpread = this.battleSpread.get();
        p.battleChargeSpeed = this.battleCharge.get();
        p.casualties = this.casualties.get();
        p.deathMin = this.deathMin.get();
        p.deathMax = Math.max(this.deathMin.get(), this.deathMax.get());
        p.scene = this.scene.get();

        return p;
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
