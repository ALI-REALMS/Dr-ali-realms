package Glaxium.Crowd.client;

import Glaxium.Crowd.forms.CrowdForm;
import Glaxium.Crowd.generator.CrowdAgent;
import Glaxium.Crowd.generator.CrowdGenerator;
import Glaxium.Crowd.sim.CrowdSim;
import Glaxium.Crowd.sim.SimParams;
import Glaxium.Crowd.sim.SimScene;
import mchorse.bbs_mod.forms.entities.IEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns the crowd settings into the members to draw for one frame: it keeps the simulation between frames
 * (it is rebuilt only when a setting changes) and asks it where everybody is at the current time.
 */
public class CrowdSimDriver
{
    private CrowdSim sim;
    private CrowdSim.Out[] outs = new CrowdSim.Out[0];
    private final CrowdSim.Ext ext = new CrowdSim.Ext();
    private final Map<Integer, Long> soundCycles = new HashMap<>();

    /** The scene (routes, areas) of the current simulation, or null before the first frame. */
    public SimScene scene()
    {
        return this.sim == null ? null : this.sim.scene();
    }

    public static double timeOf(IEntity entity, float transition)
    {
        return entity == null ? System.currentTimeMillis() / 50D : entity.getAge() + transition;
    }

    public List<CrowdAgent> run(CrowdForm form, List<CrowdAgent> layout, IEntity parent, boolean isPreview, double t)
    {
        SimParams params = form.toSimParams();

        if (this.sim == null || !this.sim.matches(params))
        {
            this.sim = new CrowdSim(params);
        }

        boolean battle = params.mode == SimParams.MODE_BATTLE;
        int n = battle ? Math.min(this.sim.size(), layout.size()) : this.sim.size();

        if (this.outs.length < n)
        {
            CrowdSim.Out[] bigger = new CrowdSim.Out[n];

            System.arraycopy(this.outs, 0, bigger, 0, this.outs.length);

            for (int i = this.outs.length; i < n; i++)
            {
                bigger[i] = new CrowdSim.Out();
            }

            this.outs = bigger;
        }

        double originX = parent == null ? 0D : parent.getX();
        double originY = parent == null ? 0D : parent.getY();
        double originZ = parent == null ? 0D : parent.getZ();
        double yawRad = Math.toRadians(parent == null ? 0D : -parent.getYaw());
        double cos = Math.cos(yawRad);
        double sin = Math.sin(yawRad);

        this.ext.hasMain = false;
        this.ext.hasEnemy = false;

        if (parent != null)
        {
            if (!form.mainReplay.get().isEmpty())
            {
                IEntity main = CrowdLookAtSolver.findEntity(form.mainReplay.get());

                if (main != null && main != parent)
                {
                    double dx = main.getX() - originX;
                    double dz = main.getZ() - originZ;

                    this.ext.hasMain = true;
                    this.ext.mainX = dx * cos + dz * sin;
                    this.ext.mainZ = -dx * sin + dz * cos;
                }
            }
        }

        if (battle)
        {
            IEntity enemy = form.enemyReplay.get().isEmpty() ? null : CrowdLookAtSolver.findEntity(form.enemyReplay.get());

            if (enemy != null && enemy != parent && parent != null)
            {
                double dx = enemy.getX() - originX;
                double dz = enemy.getZ() - originZ;

                this.ext.hasEnemy = true;
                this.ext.enemyX = dx * cos + dz * sin;
                this.ext.enemyZ = -dx * sin + dz * cos;
            }
            else
            {
                this.ext.hasEnemy = true;
                this.ext.enemyX = form.enemyX.get();
                this.ext.enemyZ = form.enemyZ.get();
            }
        }

        for (int i = 0; i < n; i++)
        {
            double lx = battle ? layout.get(i).x : 0D;
            double lz = battle ? layout.get(i).z : 0D;

            this.sim.evaluate(i, t, lx, lz, this.ext, this.outs[i]);
        }

        this.sim.settle(this.outs, n, t);

        World world = parent == null ? null : parent.getWorld();
        boolean ground = form.ground.get();
        float up = form.groundUpLimit.get();
        float down = form.groundDownLimit.get();
        int modelCount = form.parts.getList().size();
        long baseSeed = form.seed.get();
        List<CrowdAgent> agents = new ArrayList<>(n);

        for (int i = 0; i < n; i++)
        {
            CrowdSim.Out o = this.outs[i];
            double worldX = originX + (o.x * cos - o.z * sin);
            double worldZ = originZ + (o.x * sin + o.z * cos);
            double y = battle && !ground ? layout.get(i).y : CrowdGenerator.computeGroundY(world, worldX, originY, worldZ, ground, up, down, isPreview);
            int modelIdx = battle
                ? layout.get(i).modelIndex
                : (modelCount > 0 ? (int) (Math.abs(baseSeed * 6364136223846793005L + i * 1442695040888963407L) % modelCount) : 0);

            CrowdAgent agent = new CrowdAgent(o.x, y, o.z, o.yaw, modelIdx, worldX, worldZ);

            agent.speed = o.speed;
            agent.state = o.state;
            agent.fall = o.fall;
            agent.lunge = o.lunge;
            agent.swingEvery = o.swingEvery;
            agent.gaze = o.gaze;
            agent.gazeX = o.gx;
            agent.gazeZ = o.gz;
            agent.speaking = o.speaking;
            agent.line = o.line;
            agents.add(agent);
        }

        if (!isPreview)
        {
            this.sounds(form, t, originX, originY, originZ, cos, sin);
        }

        return agents;
    }

    /** Sound areas: play their sound each time the interval ticks over while the film moves forward. */
    private void sounds(CrowdForm form, double t, double ox, double oy, double oz, double cos, double sin)
    {
        MinecraftClient mc = MinecraftClient.getInstance();

        if (mc.world == null || this.sim == null)
        {
            return;
        }

        List<SimScene.Area> areas = this.sim.scene().areas;

        for (int k = 0; k < areas.size(); k++)
        {
            SimScene.Area area = areas.get(k);

            if (area.type != SimScene.A_SOUND || area.interval < 1)
            {
                continue;
            }

            long cycle = (long) Math.floor(t / area.interval);
            Long last = this.soundCycles.put(k, cycle);

            if (last == null || cycle != last + 1)
            {
                continue;
            }

            Identifier id = Identifier.tryParse(area.sound);
            SoundEvent event = id == null ? null : Registries.SOUND_EVENT.get(id);

            if (event != null)
            {
                double wx = ox + (area.x * cos - area.z * sin);
                double wz = oz + (area.x * sin + area.z * cos);

                mc.world.playSound(wx, oy, wz, event, SoundCategory.AMBIENT, area.volume, 1F, false);
            }
        }
    }
}
