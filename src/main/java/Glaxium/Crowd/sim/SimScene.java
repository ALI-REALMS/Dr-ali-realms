package Glaxium.Crowd.sim;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Everything the crowd walks around in: the bounds, the routes and the areas.
 * Stored in the crowd form as one line-based text so it saves with the film and is easy to diff.
 *
 * <pre>
 * B enabled circle sizeX sizeY sizeZ
 * R width curved bothWays turnBack turnOff x z x z ...
 * A type x z radius sizeX sizeZ startTick volume interval sound
 * </pre>
 *
 * All coordinates are in the crowd's own space (the form's position is the origin).
 */
public final class SimScene
{
    public static final int A_ATTENTION = 0;
    public static final int A_GATHER = 1;
    public static final int A_FORBID_CIRCLE = 2;
    public static final int A_FORBID_BOX = 3;
    public static final int A_SOUND = 4;
    public static final int A_DANGER = 5;

    public static final String[] AREA_NAMES = {"Point of attention", "Gathering area", "Forbidden circle", "Forbidden box", "Sound", "Danger"};

    public static final class Route
    {
        public final List<double[]> points = new ArrayList<>();
        public float width = 3F;
        public boolean curved = true;
        public boolean bothWays = false;
        public boolean turnBack = false;
        public float turnOff = 0.35F;
    }

    public static final class Area
    {
        public int type;
        public double x;
        public double z;
        public float radius = 4F;
        public float sizeX = 6F;
        public float sizeZ = 6F;
        public int startTick = 0;
        public float volume = 1F;
        public int interval = 100;
        public String sound = "minecraft:entity.villager.ambient";
    }

    public boolean boundsEnabled = false;
    public boolean boundsCircle = false;
    public float boundsX = 16F;
    public float boundsY = 2F;
    public float boundsZ = 16F;

    public final List<Route> routes = new ArrayList<>();
    public final List<Area> areas = new ArrayList<>();

    public static SimScene parse(String text)
    {
        SimScene scene = new SimScene();

        if (text == null || text.isEmpty())
        {
            return scene;
        }

        for (String raw : text.split("\n"))
        {
            String line = raw.trim();

            if (line.length() < 2)
            {
                continue;
            }

            String[] t = line.split("\\s+");

            try
            {
                switch (t[0])
                {
                    case "B":
                        scene.boundsEnabled = t[1].equals("1");
                        scene.boundsCircle = t[2].equals("1");
                        scene.boundsX = Float.parseFloat(t[3]);
                        scene.boundsY = Float.parseFloat(t[4]);
                        scene.boundsZ = Float.parseFloat(t[5]);
                        break;
                    case "R":
                    {
                        Route r = new Route();

                        r.width = Float.parseFloat(t[1]);
                        r.curved = t[2].equals("1");
                        r.bothWays = t[3].equals("1");
                        r.turnBack = t[4].equals("1");
                        r.turnOff = Float.parseFloat(t[5]);

                        for (int i = 6; i + 1 < t.length; i += 2)
                        {
                            r.points.add(new double[] {Double.parseDouble(t[i]), Double.parseDouble(t[i + 1])});
                        }

                        scene.routes.add(r);
                        break;
                    }
                    case "A":
                    {
                        Area a = new Area();

                        a.type = Integer.parseInt(t[1]);
                        a.x = Double.parseDouble(t[2]);
                        a.z = Double.parseDouble(t[3]);
                        a.radius = Float.parseFloat(t[4]);
                        a.sizeX = Float.parseFloat(t[5]);
                        a.sizeZ = Float.parseFloat(t[6]);
                        a.startTick = Integer.parseInt(t[7]);
                        a.volume = Float.parseFloat(t[8]);
                        a.interval = Integer.parseInt(t[9]);
                        a.sound = t.length > 10 ? t[10] : a.sound;
                        scene.areas.add(a);
                        break;
                    }
                    default:
                        break;
                }
            }
            catch (RuntimeException ignored)
            {
                /* a broken line is skipped, the rest of the scene still loads */
            }
        }

        return scene;
    }

    public String serialize()
    {
        StringBuilder sb = new StringBuilder();

        sb.append(String.format(Locale.ROOT, "B %d %d %s %s %s\n", this.boundsEnabled ? 1 : 0, this.boundsCircle ? 1 : 0, f(this.boundsX), f(this.boundsY), f(this.boundsZ)));

        for (Route r : this.routes)
        {
            sb.append("R ").append(f(r.width)).append(' ').append(r.curved ? 1 : 0).append(' ').append(r.bothWays ? 1 : 0).append(' ')
                .append(r.turnBack ? 1 : 0).append(' ').append(f(r.turnOff));

            for (double[] p : r.points)
            {
                sb.append(' ').append(f(p[0])).append(' ').append(f(p[1]));
            }

            sb.append('\n');
        }

        for (Area a : this.areas)
        {
            sb.append("A ").append(a.type).append(' ').append(f(a.x)).append(' ').append(f(a.z)).append(' ').append(f(a.radius)).append(' ')
                .append(f(a.sizeX)).append(' ').append(f(a.sizeZ)).append(' ').append(a.startTick).append(' ').append(f(a.volume)).append(' ')
                .append(a.interval).append(' ').append(a.sound == null || a.sound.isEmpty() ? "minecraft:entity.villager.ambient" : a.sound.replace(' ', '_')).append('\n');
        }

        return sb.toString();
    }

    private static String f(double v)
    {
        return String.format(Locale.ROOT, "%.3f", v);
    }
}
