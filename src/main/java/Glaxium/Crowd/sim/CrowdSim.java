package Glaxium.Crowd.sim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Crowd simulation as a pure function of time: where every member is at tick {@code t} depends only on the
 * settings, the seed and {@code t}. Nothing is remembered between frames, so scrubbing the timeline, playing
 * backwards or rendering a video frame by frame all give the same picture.
 *
 * <p>Coordinates are in the crowd's own space, yaw is the model turn in degrees (0 faces +Z, positive turns to +X).
 * Time is in ticks (20 per second); speeds handed out are blocks per tick.</p>
 */
public final class CrowdSim
{
    public static final int IDLE = 0;
    public static final int WALK = 1;
    public static final int RUN = 2;
    public static final int CHAT = 3;
    public static final int FIGHT = 4;
    public static final int DEAD = 5;

    /** What one member looks like right now. */
    public static final class Out
    {
        public double x;
        public double z;
        public float yaw;
        /** Blocks per tick, for the leg animation. */
        public float speed;
        public int state;
        /** Head turn towards something interesting, degrees relative to the body. */
        public boolean gaze;
        public double gx;
        public double gz;
        /** Lying-down angle 0..90. */
        public float fall;
        /** 0..1 forward thrust while fighting. */
        public float lunge;
        /** Ticks between arm swings while fighting, 0 when not fighting. */
        public int swingEvery;
        public boolean speaking;
        public int line;
    }

    /** Things from outside the crowd, in its own space. */
    public static final class Ext
    {
        public boolean hasMain;
        public double mainX;
        public double mainZ;
        public boolean hasEnemy;
        public double enemyX;
        public double enemyZ;
    }

    /* ---------- plan ---------- */

    private static final class Poly
    {
        double[] xs;
        double[] zs;
        double[] cum;
        double length;

        static Poly of(List<double[]> pts)
        {
            Poly p = new Poly();
            int n = pts.size();

            p.xs = new double[n];
            p.zs = new double[n];
            p.cum = new double[n];

            for (int i = 0; i < n; i++)
            {
                p.xs[i] = pts.get(i)[0];
                p.zs[i] = pts.get(i)[1];

                if (i > 0)
                {
                    p.cum[i] = p.cum[i - 1] + Math.hypot(p.xs[i] - p.xs[i - 1], p.zs[i] - p.zs[i - 1]);
                }
            }

            p.length = n > 0 ? p.cum[n - 1] : 0D;

            return p;
        }

        Poly reversed()
        {
            Poly r = new Poly();
            int n = this.xs.length;

            r.xs = new double[n];
            r.zs = new double[n];
            r.cum = new double[n];

            for (int i = 0; i < n; i++)
            {
                r.xs[i] = this.xs[n - 1 - i];
                r.zs[i] = this.zs[n - 1 - i];
                r.cum[i] = this.length - this.cum[n - 1 - i];
            }

            r.length = this.length;

            return r;
        }

        /** out = {x, z, tangentX, tangentZ} */
        void at(double s, double[] out)
        {
            int n = this.xs.length;

            if (n == 0)
            {
                out[0] = out[1] = 0;
                out[2] = 0;
                out[3] = 1;

                return;
            }

            if (n == 1 || this.length < 1e-6)
            {
                out[0] = this.xs[0];
                out[1] = this.zs[0];
                out[2] = 0;
                out[3] = 1;

                return;
            }

            s = Math.max(0D, Math.min(this.length, s));

            int lo = 0;
            int hi = n - 1;

            while (hi - lo > 1)
            {
                int mid = (lo + hi) >>> 1;

                if (this.cum[mid] <= s)
                {
                    lo = mid;
                }
                else
                {
                    hi = mid;
                }
            }

            double seg = this.cum[hi] - this.cum[lo];
            double f = seg < 1e-9 ? 0D : (s - this.cum[lo]) / seg;

            out[0] = this.xs[lo] + (this.xs[hi] - this.xs[lo]) * f;
            out[1] = this.zs[lo] + (this.zs[hi] - this.zs[lo]) * f;

            double tx = this.xs[hi] - this.xs[lo];
            double tz = this.zs[hi] - this.zs[lo];
            double tl = Math.hypot(tx, tz);

            out[2] = tl < 1e-9 ? 0D : tx / tl;
            out[3] = tl < 1e-9 ? 1D : tz / tl;
        }
    }

    private static final class Group
    {
        int[] members;
        double speed;
        boolean hurry;
        boolean route;
        boolean pingpong;
        Poly path;
        double lateral;

        /* wander */
        double[] wx;
        double[] wz;
        double[] legCum;
        double activeCycle;

        /* pauses, in active time (sorted) */
        double[] pauseAt;
        double[] pauseLen;
        boolean[] pauseChat;
        double realCycle;

        double phase;
        long seed;
    }

    private static final class Npc
    {
        int group;
        int slot;
        double lateralOffset;
        double longOffset;
        boolean talker;
        double speechCycle;
        double speechPhase;
        double tx;
        double tz;
        double spotRadius;
        double spotAngle;
        double heading;
        double chargeMul;
        double deathTick;
        boolean dies;
        double swingPhase;
        double dirJitter;
        double lateralBattle;
        double depthBattle;
    }

    private final SimParams p;
    private final SimScene scene;
    private final Group[] groups;
    private final Npc[] npcs;
    private final String key;

    private static final double TPS = 20D;

    public CrowdSim(SimParams params)
    {
        this.p = params;
        this.scene = SimScene.parse(params.scene);
        this.key = params.key();

        int n = Math.max(1, params.amount);

        this.npcs = new Npc[n];

        List<Group> list = new ArrayList<>();
        Random rng = new Random(mix(params.seed) ^ 0x5DEECE66DL);
        int i = 0;

        while (i < n)
        {
            int size = 1;

            if (params.mode != SimParams.MODE_BATTLE && params.groupSize > 1 && rng.nextFloat() < params.friend)
            {
                size = 2 + rng.nextInt(Math.max(1, params.groupSize - 1));
            }

            size = Math.min(size, n - i);

            Group g = new Group();

            g.members = new int[size];
            g.seed = mix(params.seed * 31L + i * 7919L + 17L);

            for (int k = 0; k < size; k++)
            {
                g.members[k] = i + k;

                Npc npc = new Npc();
                Random r = new Random(mix(g.seed ^ (k * 0x9E3779B97F4A7C15L)));

                npc.group = list.size();
                npc.slot = k;
                npc.lateralOffset = (k - (size - 1) / 2D) * 0.85D + (r.nextDouble() - 0.5D) * 0.2D;
                npc.longOffset = (r.nextDouble() - 0.5D) * 0.5D;
                npc.talker = r.nextFloat() < 0.15F;
                npc.speechCycle = 160 + r.nextInt(260);
                npc.speechPhase = r.nextInt(400);
                npc.heading = r.nextDouble() * Math.PI * 2;
                npc.chargeMul = 0.9D + r.nextDouble() * 0.2D;
                npc.dies = r.nextFloat() < params.casualties;
                npc.deathTick = (params.deathMin + r.nextDouble() * Math.max(0D, params.deathMax - params.deathMin)) * TPS;
                npc.swingPhase = r.nextDouble() * 20D;
                npc.dirJitter = (r.nextDouble() - 0.5D) * 2D;
                npc.spotRadius = Math.sqrt(r.nextDouble());
                npc.spotAngle = r.nextDouble() * Math.PI * 2D;
                npc.lateralBattle = r.nextDouble() * 2D - 1D;
                npc.depthBattle = r.nextDouble() * 2D - 1D;
                this.npcs[i + k] = npc;
            }

            list.add(g);
            i += size;
        }

        this.groups = list.toArray(new Group[0]);

        for (int gi = 0; gi < this.groups.length; gi++)
        {
            this.plan(this.groups[gi], gi);
        }
    }

    public boolean matches(SimParams other)
    {
        return this.key.equals(other.key());
    }

    public int size()
    {
        return this.npcs.length;
    }

    public SimScene scene()
    {
        return this.scene;
    }

    private void plan(Group g, int index)
    {
        Random r = new Random(g.seed);
        double base = this.p.walkSpeed / TPS;

        g.speed = base * (1D + (r.nextDouble() * 2D - 1D) * this.p.speedJitter);
        g.hurry = r.nextFloat() < this.p.hurry;

        if (g.hurry)
        {
            g.speed *= 1.7D;
        }

        g.speed = Math.max(0.01D, g.speed);

        if (this.p.mode == SimParams.MODE_ROUTES && !this.scene.routes.isEmpty())
        {
            this.planRoute(g, r);
        }
        else if (this.p.mode == SimParams.MODE_WANDER || this.p.mode == SimParams.MODE_ROUTES)
        {
            this.planWander(g, r);
        }
        else
        {
            g.activeCycle = 1D;
            g.realCycle = 1D;
            g.pauseAt = new double[0];
            g.pauseLen = new double[0];
            g.pauseChat = new boolean[0];

            return;
        }

        /* pauses */
        List<double[]> pauses = new ArrayList<>();

        if (!g.hurry && this.p.breaks > 0F)
        {
            int slots = g.route ? Math.max(1, (int) Math.round(g.activeCycle / (TPS * 12D))) : g.wx.length;

            for (int k = 0; k < slots; k++)
            {
                if (r.nextFloat() >= this.p.breaks)
                {
                    continue;
                }

                double at;

                if (g.route)
                {
                    at = g.activeCycle * ((k + 0.15D + r.nextDouble() * 0.7D) / slots);
                }
                else
                {
                    at = g.legCum[k];
                }

                boolean chat = this.p.chatOn && g.members.length > 1 && r.nextFloat() < this.p.chatiness;
                double len = chat
                    ? (this.p.chatMin + r.nextDouble() * Math.max(0D, this.p.chatMax - this.p.chatMin)) * TPS
                    : (1D + r.nextDouble() * 2D) * TPS;

                pauses.add(new double[] {at, len, chat ? 1D : 0D});
            }
        }

        pauses.sort((a, b) -> Double.compare(a[0], b[0]));

        int pn = pauses.size();

        g.pauseAt = new double[pn];
        g.pauseLen = new double[pn];
        g.pauseChat = new boolean[pn];

        double total = 0D;

        for (int k = 0; k < pn; k++)
        {
            g.pauseAt[k] = pauses.get(k)[0];
            g.pauseLen[k] = pauses.get(k)[1];
            g.pauseChat[k] = pauses.get(k)[2] > 0.5D;
            total += g.pauseLen[k];
        }

        g.realCycle = g.activeCycle + total;
        g.phase = this.p.evenSpacing ? (index / (double) Math.max(1, this.groups == null ? 1 : this.groups.length)) * g.realCycle + r.nextDouble() * 6D : r.nextDouble() * g.realCycle;
    }

    private void planWander(Group g, Random r)
    {
        int k = 7;

        g.route = false;
        g.wx = new double[k];
        g.wz = new double[k];

        for (int i = 0; i < k; i++)
        {
            double[] pt = this.randomInBounds(r);

            g.wx[i] = pt[0];
            g.wz[i] = pt[1];
        }

        g.legCum = new double[k];

        double sum = 0D;

        for (int i = 0; i < k; i++)
        {
            int j = (i + 1) % k;

            sum += Math.max(0.5D, Math.hypot(g.wx[j] - g.wx[i], g.wz[j] - g.wz[i])) / g.speed;
            g.legCum[i] = sum;
        }

        g.activeCycle = sum;
    }

    private double[] randomInBounds(Random r)
    {
        double sx = this.scene.boundsX > 0.5F ? this.scene.boundsX : 16D;
        double sz = this.scene.boundsZ > 0.5F ? this.scene.boundsZ : 16D;

        if (this.scene.boundsCircle)
        {
            double a = r.nextDouble() * Math.PI * 2D;
            double d = Math.sqrt(r.nextDouble());

            return new double[] {Math.cos(a) * d * sx / 2D, Math.sin(a) * d * sz / 2D};
        }

        return new double[] {(r.nextDouble() - 0.5D) * sx, (r.nextDouble() - 0.5D) * sz};
    }

    private void planRoute(Group g, Random r)
    {
        List<SimScene.Route> routes = new ArrayList<>();

        for (SimScene.Route route : this.scene.routes)
        {
            if (route.points.size() >= 2)
            {
                routes.add(route);
            }
        }

        if (routes.isEmpty())
        {
            this.planWander(g, r);

            return;
        }

        double total = 0D;
        double[] weights = new double[routes.size()];

        for (int i = 0; i < weights.length; i++)
        {
            weights[i] = Math.max(1D, Poly.of(sample(routes.get(i))).length);
            total += weights[i];
        }

        double pick = r.nextDouble() * total;
        int idx = 0;

        while (idx < weights.length - 1 && pick > weights[idx])
        {
            pick -= weights[idx];
            idx++;
        }

        SimScene.Route first = routes.get(idx);
        boolean reverse = first.bothWays && r.nextBoolean();
        List<double[]> chain = new ArrayList<>(sample(first));

        if (reverse)
        {
            java.util.Collections.reverse(chain);
        }

        SimScene.Route current = first;

        for (int hop = 0; hop < 3 && r.nextFloat() < current.turnOff; hop++)
        {
            double[] end = chain.get(chain.size() - 1);
            double best = Math.max(2D, current.width * 2D);
            SimScene.Route next = null;
            boolean nextReverse = false;

            for (SimScene.Route other : routes)
            {
                if (other == current)
                {
                    continue;
                }

                List<double[]> o = other.points;
                double ds = Math.hypot(o.get(0)[0] - end[0], o.get(0)[1] - end[1]);
                double de = Math.hypot(o.get(o.size() - 1)[0] - end[0], o.get(o.size() - 1)[1] - end[1]);

                if (ds < best)
                {
                    best = ds;
                    next = other;
                    nextReverse = false;
                }

                if (de < best && other.bothWays)
                {
                    best = de;
                    next = other;
                    nextReverse = true;
                }
            }

            if (next == null)
            {
                break;
            }

            List<double[]> more = new ArrayList<>(sample(next));

            if (nextReverse)
            {
                java.util.Collections.reverse(more);
            }

            chain.addAll(more);
            current = next;
        }

        g.route = true;
        g.path = Poly.of(chain);
        g.pingpong = first.turnBack;

        double w = first.width;
        double bias = Math.max(-1D, Math.min(1D, this.p.laneBias));

        g.lateral = bias * w * 0.25D + (r.nextDouble() * 2D - 1D) * w * 0.5D * (1D - Math.abs(bias));
        g.activeCycle = Math.max(1D, (g.pingpong ? 2D : 1D) * g.path.length / g.speed);
    }

    /** The control points, or a smooth curve through them when the route is curved. */
    private static List<double[]> sample(SimScene.Route route)
    {
        List<double[]> pts = route.points;

        if (!route.curved || pts.size() < 3)
        {
            return new ArrayList<>(pts);
        }

        List<double[]> out = new ArrayList<>();
        int n = pts.size();

        for (int i = 0; i < n - 1; i++)
        {
            double[] p0 = pts.get(Math.max(0, i - 1));
            double[] p1 = pts.get(i);
            double[] p2 = pts.get(i + 1);
            double[] p3 = pts.get(Math.min(n - 1, i + 2));

            for (int s = 0; s < 10; s++)
            {
                double t = s / 10D;
                double t2 = t * t;
                double t3 = t2 * t;

                out.add(new double[] {
                    0.5D * ((2D * p1[0]) + (-p0[0] + p2[0]) * t + (2D * p0[0] - 5D * p1[0] + 4D * p2[0] - p3[0]) * t2 + (-p0[0] + 3D * p1[0] - 3D * p2[0] + p3[0]) * t3),
                    0.5D * ((2D * p1[1]) + (-p0[1] + p2[1]) * t + (2D * p0[1] - 5D * p1[1] + 4D * p2[1] - p3[1]) * t2 + (-p0[1] + 3D * p1[1] - 3D * p2[1] + p3[1]) * t3)
                });
            }
        }

        out.add(pts.get(n - 1).clone());

        return out;
    }

    /** The curve the renderer draws as a guide. */
    public static List<double[]> guide(SimScene.Route route)
    {
        return sample(route);
    }

    /* ---------- time ---------- */

    /** Crowd time: running speeds everything up from the run tick on. */
    private double warp(double t)
    {
        if (this.p.runOn && t > this.p.runTick)
        {
            return this.p.runTick + (t - this.p.runTick) * this.p.runMultiplier;
        }

        return t;
    }

    private double speedFactor(double t)
    {
        return this.p.runOn && t > this.p.runTick ? this.p.runMultiplier : 1D;
    }

    /* ---------- evaluation ---------- */

    private static final double RAMP = 30D;

    /** The ordinary life of member {@code i} at tick {@code t}: walking, chatting, waiting. */
    private void base(int i, double t, Out out)
    {
        Npc npc = this.npcs[i];
        Group g = this.groups[npc.group];
        double tw = this.warp(t);
        double r = mod(tw + g.phase, g.realCycle);

        /* where is the group in active time */
        double consumed = 0D;
        double a = -1D;
        int paused = -1;
        double pauseU = 0D;

        for (int k = 0; k < g.pauseAt.length; k++)
        {
            double start = g.pauseAt[k] + consumed;

            if (r < start)
            {
                a = r - consumed;

                break;
            }

            if (r < start + g.pauseLen[k])
            {
                paused = k;
                pauseU = r - start;
                a = g.pauseAt[k];

                break;
            }

            consumed += g.pauseLen[k];
        }

        if (a < 0D)
        {
            a = r - consumed;
        }

        double[] pos = new double[4];

        this.motion(g, Math.max(0D, a - (paused >= 0 ? 0.001D : 0D)), pos);

        double hx = pos[2];
        double hz = pos[3];

        /* turn gently at corners: aim along the chord a short way behind and ahead */
        double[] before = new double[4];
        double[] after = new double[4];
        double span = 12D;

        this.motion(g, a - span, before);
        this.motion(g, a + span, after);

        double cx = after[0] - before[0];
        double cz = after[1] - before[1];
        double cl = Math.hypot(cx, cz);

        if (cl > 1e-4 && cl < span * 2D * g.speed * 1.5D)
        {
            hx = cx / cl;
            hz = cz / cl;
        }

        double heading = Math.atan2(hx, hz);

        /* offsets: side by side while walking, a ring while chatting */
        double nx = hz;
        double nz = -hx;
        double walkX = nx * npc.lateralOffset + hx * npc.longOffset;
        double walkZ = nz * npc.lateralOffset + hz * npc.longOffset;
        double px = pos[0];
        double pz = pos[1];
        double w = 0D;
        boolean chatting = false;

        if (g.route)
        {
            px += nx * g.lateral;
            pz += nz * g.lateral;
        }

        if (paused >= 0 && g.pauseChat[paused])
        {
            w = 1D;
            chatting = true;
        }
        else if (g.members.length > 1)
        {
            /* close to a chat: ease into / out of the ring */
            double gapBefore = Double.MAX_VALUE;
            double gapAfter = Double.MAX_VALUE;
            double used = 0D;

            for (int k = 0; k < g.pauseAt.length; k++)
            {
                double start = g.pauseAt[k] + used;
                double end = start + g.pauseLen[k];

                if (g.pauseChat[k])
                {
                    if (r < start)
                    {
                        gapBefore = Math.min(gapBefore, start - r);
                    }
                    else if (r >= end)
                    {
                        gapAfter = Math.min(gapAfter, r - end);
                    }
                }

                used += g.pauseLen[k];
            }

            if (gapBefore < RAMP)
            {
                w = 1D - gapBefore / RAMP;
            }
            else if (gapAfter < RAMP)
            {
                w = 1D - gapAfter / RAMP;
            }

            w = w * w * (3D - 2D * w);
        }

        double ringX = 0D;
        double ringZ = 0D;
        double size = g.members.length;

        if (size > 1D)
        {
            double ang = (npc.slot / size) * Math.PI * 2D + (g.seed & 1023) * 0.01D;
            double rad = 0.55D + 0.12D * size;

            ringX = Math.sin(ang) * rad;
            ringZ = Math.cos(ang) * rad;
        }

        out.x = px + walkX * (1D - w) + ringX * w;
        out.z = pz + walkZ * (1D - w) + ringZ * w;

        double yaw = heading;

        if (paused >= 0 && !chatting)
        {
            /* waiting: glance around slowly */
            yaw = heading + Math.sin((pauseU + npc.speechPhase) * 0.05D) * 0.7D;
        }

        if (w > 0D && size > 1D)
        {
            double toCenter = Math.atan2(-ringX, -ringZ);

            yaw = lerpAngle(yaw, toCenter, w);
        }

        out.yaw = (float) Math.toDegrees(yaw);

        if (paused >= 0)
        {
            out.state = chatting ? CHAT : IDLE;
            out.speed = 0F;
        }
        else
        {
            out.speed = (float) (g.speed * this.speedFactor(t) * (1D - w));
            out.state = w > 0.5D ? CHAT : (this.speedFactor(t) > 1D || g.hurry ? RUN : WALK);

            if (out.speed < 0.002F)
            {
                out.state = IDLE;
            }
        }
    }

    /** Position and heading of a group at active time a (ticks, pauses not counted). */
    private void motion(Group g, double a, double[] out)
    {
        if (g.route)
        {
            double total = g.path.length;
            double s = a * g.speed;

            if (g.pingpong)
            {
                double u = mod(s, 2D * total);
                boolean back = u > total;

                s = back ? 2D * total - u : u;
                g.path.at(s, out);

                if (back)
                {
                    out[2] = -out[2];
                    out[3] = -out[3];
                }
            }
            else
            {
                s = mod(s, total);
                g.path.at(s, out);
            }

            return;
        }

        int k = g.wx.length;
        double c = mod(a, g.activeCycle);
        int leg = 0;

        while (leg < k - 1 && g.legCum[leg] <= c)
        {
            leg++;
        }

        int j = (leg + 1) % k;
        double from = leg == 0 ? 0D : g.legCum[leg - 1];
        double len = g.legCum[leg] - from;
        double f = len < 1e-9 ? 0D : (c - from) / len;

        out[0] = g.wx[leg] + (g.wx[j] - g.wx[leg]) * f;
        out[1] = g.wz[leg] + (g.wz[j] - g.wz[leg]) * f;

        double dx = g.wx[j] - g.wx[leg];
        double dz = g.wz[j] - g.wz[leg];
        double dl = Math.hypot(dx, dz);

        out[2] = dl < 1e-9 ? 0D : dx / dl;
        out[3] = dl < 1e-9 ? 1D : dz / dl;
    }

    /**
     * Where member {@code i} is at tick {@code t}.
     *
     * @param lx the member's spot in the crowd layout, used by battles as the starting formation
     */
    public void evaluate(int i, double t, double lx, double lz, Ext ext, Out out)
    {
        out.gaze = false;
        out.fall = 0F;
        out.lunge = 0F;
        out.swingEvery = 0;
        out.speaking = false;

        if (this.p.mode == SimParams.MODE_BATTLE)
        {
            this.battle(i, t, lx, lz, ext, out);

            return;
        }

        this.base(i, t, out);
        this.override(i, t, out);
        this.interest(i, t, ext, out);
        this.speech(i, t, out);
    }

    private void override(int i, double t, Out out)
    {
        Npc npc = this.npcs[i];

        /* dangers first: the earliest one that reached this member */
        int danger = -1;
        double dangerT = Double.MAX_VALUE;

        for (int k = 0; k < this.scene.areas.size(); k++)
        {
            SimScene.Area area = this.scene.areas.get(k);

            if (area.type != SimScene.A_DANGER || t < area.startTick || area.startTick >= dangerT)
            {
                continue;
            }

            Out at = new Out();

            this.base(i, area.startTick, at);

            if (Math.hypot(at.x - area.x, at.z - area.z) < area.radius * 3D)
            {
                danger = k;
                dangerT = area.startTick;
            }
        }

        if (danger >= 0)
        {
            SimScene.Area area = this.scene.areas.get(danger);

            this.flee(i, t, area.startTick, area.x, area.z, out);

            return;
        }

        if (this.p.panicOn && t >= this.p.panicTick)
        {
            double cx = 0D;
            double cz = 0D;
            double best = Double.MAX_VALUE;
            Out at = new Out();

            this.base(i, this.p.panicTick, at);

            for (SimScene.Area area : this.scene.areas)
            {
                if (area.type == SimScene.A_DANGER)
                {
                    double d = Math.hypot(at.x - area.x, at.z - area.z);

                    if (d < best)
                    {
                        best = d;
                        cx = area.x;
                        cz = area.z;
                    }
                }
            }

            this.flee(i, t, this.p.panicTick, cx, cz, out);

            return;
        }

        if (this.p.gatherOn && t >= this.p.gatherTick)
        {
            Out at = new Out();

            this.base(i, this.p.gatherTick, at);

            double tx = 0D;
            double tz = 0D;
            double rad = 3D;
            double best = Double.MAX_VALUE;

            for (SimScene.Area area : this.scene.areas)
            {
                if (area.type == SimScene.A_GATHER)
                {
                    double d = Math.hypot(at.x - area.x, at.z - area.z);

                    if (d < best)
                    {
                        best = d;
                        tx = area.x;
                        tz = area.z;
                        rad = area.radius;
                    }
                }
            }

            double spotX = tx + Math.cos(npc.spotAngle) * npc.spotRadius * rad;
            double spotZ = tz + Math.sin(npc.spotAngle) * npc.spotRadius * rad;
            double dx = spotX - at.x;
            double dz = spotZ - at.z;
            double dist = Math.hypot(dx, dz);
            double v = Math.max(0.02D, this.groups[npc.group].speed) * 1.2D;
            double travelled = Math.min(dist, v * (t - this.p.gatherTick));

            if (dist < 1e-6)
            {
                out.x = spotX;
                out.z = spotZ;
            }
            else
            {
                out.x = at.x + dx / dist * travelled;
                out.z = at.z + dz / dist * travelled;
            }

            if (travelled < dist - 1e-6)
            {
                out.yaw = (float) Math.toDegrees(Math.atan2(dx, dz));
                out.speed = (float) v;
                out.state = WALK;
            }
            else
            {
                out.yaw = (float) Math.toDegrees(Math.atan2(tx - spotX, tz - spotZ));
                out.speed = 0F;
                out.state = this.p.chatOn ? CHAT : IDLE;
            }
        }
    }

    private void flee(int i, double t, double t0, double fromX, double fromZ, Out out)
    {
        Npc npc = this.npcs[i];
        Out at = new Out();

        this.base(i, t0, at);

        double dx = at.x - fromX;
        double dz = at.z - fromZ;
        double dl = Math.hypot(dx, dz);
        double ang;

        if (dl < 1e-3)
        {
            ang = npc.heading;
        }
        else
        {
            ang = Math.atan2(dx, dz) + npc.dirJitter * 0.5D;
        }

        double v = Math.max(0.05D, this.groups[npc.group].speed) * 2.4D;
        double run = Math.min(35D, v * Math.max(0D, t - t0));

        out.x = at.x + Math.sin(ang) * run;
        out.z = at.z + Math.cos(ang) * run;
        out.yaw = (float) Math.toDegrees(ang);
        out.state = run >= 35D ? IDLE : RUN;
        out.speed = run >= 35D ? 0F : (float) v;
    }

    private void interest(int i, double t, Ext ext, Out out)
    {
        if (out.state == RUN && this.p.panicOn)
        {
            return;
        }

        if (ext != null && ext.hasMain && this.p.hasMain)
        {
            double d = Math.hypot(ext.mainX - out.x, ext.mainZ - out.z);

            if (d < this.p.mainReact)
            {
                out.gaze = true;
                out.gx = ext.mainX;
                out.gz = ext.mainZ;

                if (d < 1.1D && d > 1e-4)
                {
                    double k = 1.1D / d;

                    out.x = ext.mainX + (out.x - ext.mainX) * k;
                    out.z = ext.mainZ + (out.z - ext.mainZ) * k;
                }

                return;
            }
        }

        for (SimScene.Area area : this.scene.areas)
        {
            if (area.type == SimScene.A_ATTENTION && Math.hypot(area.x - out.x, area.z - out.z) < area.radius)
            {
                out.gaze = true;
                out.gx = area.x;
                out.gz = area.z;

                return;
            }
        }
    }

    private void speech(int i, double t, Out out)
    {
        if (!this.p.showLines || this.p.lineCount <= 0 || out.state == DEAD)
        {
            return;
        }

        Npc npc = this.npcs[i];

        if (out.state != CHAT && !npc.talker)
        {
            return;
        }

        double c = t + npc.speechPhase;
        double cycle = npc.speechCycle;

        if (mod(c, cycle) < 70D)
        {
            out.speaking = true;
            out.line = (int) mod((long) Math.floor(c / cycle) + i * 7L, this.p.lineCount);
        }
    }

    /* ---------- battle ---------- */

    private void battle(int i, double t, double lx, double lz, Ext ext, Out out)
    {
        Npc npc = this.npcs[i];
        double ex = ext != null && ext.hasEnemy ? ext.enemyX : 0D;
        double ez = ext != null && ext.hasEnemy ? ext.enemyZ : 30D;
        double dl = Math.hypot(ex, ez);
        double dirX = dl < 1e-6 ? 0D : ex / dl;
        double dirZ = dl < 1e-6 ? 1D : ez / dl;
        double perpX = dirZ;
        double perpZ = -dirX;

        /* both sides meet in the middle: the centre of the two crowds, a little short of it */
        double mx = ex * 0.5D - dirX * this.p.battleReach * 0.5D;
        double mz = ez * 0.5D - dirZ * this.p.battleReach * 0.5D;
        double lat = (lx * perpX + lz * perpZ) * 0.6D;
        double tx = mx + perpX * lat + dirX * npc.depthBattle * this.p.battleSpread * 0.5D;
        double tz = mz + perpZ * lat + dirZ * npc.depthBattle * this.p.battleSpread * 0.5D;

        double start = this.p.battleTick;
        double dx = tx - lx;
        double dz = tz - lz;
        double dist = Math.hypot(dx, dz);
        double v = Math.max(0.05D, this.p.battleChargeSpeed / TPS * npc.chargeMul);
        double arrive = start + dist / v;
        double facing = Math.atan2(dirX, dirZ);

        if (t <= start)
        {
            out.x = lx;
            out.z = lz;
            out.yaw = (float) Math.toDegrees(facing);
            out.state = IDLE;
            out.speed = 0F;

            return;
        }

        if (t < arrive)
        {
            double run = v * (t - start);

            out.x = lx + dx / dist * run;
            out.z = lz + dz / dist * run;
            out.yaw = (float) Math.toDegrees(Math.atan2(dx, dz));
            out.state = RUN;
            out.speed = (float) v;

            return;
        }

        out.x = tx;
        out.z = tz;
        out.yaw = (float) Math.toDegrees(facing);
        out.speed = 0F;

        double fightTime = t - arrive;

        if (npc.dies)
        {
            double dead = npc.deathTick;

            if (fightTime >= dead)
            {
                double f = Math.min(1D, (fightTime - dead) / 8D);

                out.state = DEAD;
                out.fall = (float) (90D * (1D - Math.pow(1D - f, 2)));
                out.x = tx - dirX * 0.6D * f;
                out.z = tz - dirZ * 0.6D * f;

                return;
            }
        }

        out.state = FIGHT;
        out.swingEvery = 12;

        double period = 14D;
        double ph = (fightTime + npc.swingPhase) / period * Math.PI * 2D;

        out.lunge = (float) (0.5D * (1D + Math.sin(ph)));
    }

    /* ---------- crowd-wide pass ---------- */

    /**
     * Pushes members out of forbidden areas and keeps them inside the bounds, then eases
     * members that are too close apart so they dodge each other.
     */
    public void settle(Out[] outs, int count, double t)
    {
        boolean bounded = this.scene.boundsEnabled && this.p.mode != SimParams.MODE_ROUTES;

        for (int i = 0; i < count; i++)
        {
            Out o = outs[i];

            if (o.state == DEAD)
            {
                continue;
            }

            for (SimScene.Area area : this.scene.areas)
            {
                if (area.type == SimScene.A_FORBID_CIRCLE)
                {
                    double dx = o.x - area.x;
                    double dz = o.z - area.z;
                    double d = Math.hypot(dx, dz);

                    if (d < area.radius)
                    {
                        if (d < 1e-4)
                        {
                            dx = 1D;
                            dz = 0D;
                            d = 1D;
                        }

                        o.x = area.x + dx / d * area.radius;
                        o.z = area.z + dz / d * area.radius;
                    }
                }
                else if (area.type == SimScene.A_FORBID_BOX)
                {
                    double hx = area.sizeX / 2D;
                    double hz = area.sizeZ / 2D;
                    double dx = o.x - area.x;
                    double dz = o.z - area.z;

                    if (Math.abs(dx) < hx && Math.abs(dz) < hz)
                    {
                        double px = hx - Math.abs(dx);
                        double pz = hz - Math.abs(dz);

                        if (px < pz)
                        {
                            o.x = area.x + (dx < 0D ? -hx : hx);
                        }
                        else
                        {
                            o.z = area.z + (dz < 0D ? -hz : hz);
                        }
                    }
                }
            }

            if (bounded)
            {
                double sx = this.scene.boundsX / 2D;
                double sz = this.scene.boundsZ / 2D;

                if (this.scene.boundsCircle)
                {
                    double a = Math.max(0.25D, sx);
                    double b = Math.max(0.25D, sz);
                    double nx = o.x / a;
                    double nz = o.z / b;
                    double d = Math.hypot(nx, nz);

                    if (d > 1D)
                    {
                        o.x = nx / d * a;
                        o.z = nz / d * b;
                    }
                }
                else
                {
                    o.x = Math.max(-sx, Math.min(sx, o.x));
                    o.z = Math.max(-sz, Math.min(sz, o.z));
                }
            }
        }

        if (!this.p.dodge || this.p.mode == SimParams.MODE_BATTLE || count < 2)
        {
            return;
        }

        double cell = 0.9D;
        double minDist = 0.6D;

        for (int pass = 0; pass < 2; pass++)
        {
            Map<Long, List<Integer>> grid = new HashMap<>();

            for (int i = 0; i < count; i++)
            {
                if (outs[i].state == DEAD)
                {
                    continue;
                }

                long key = cellKey((int) Math.floor(outs[i].x / cell), (int) Math.floor(outs[i].z / cell));

                grid.computeIfAbsent(key, (k) -> new ArrayList<>(4)).add(i);
            }

            for (int i = 0; i < count; i++)
            {
                Out a = outs[i];

                if (a.state == DEAD)
                {
                    continue;
                }

                int cx = (int) Math.floor(a.x / cell);
                int cz = (int) Math.floor(a.z / cell);

                for (int ox = -1; ox <= 1; ox++)
                {
                    for (int oz = -1; oz <= 1; oz++)
                    {
                        List<Integer> bucket = grid.get(cellKey(cx + ox, cz + oz));

                        if (bucket == null)
                        {
                            continue;
                        }

                        for (int j : bucket)
                        {
                            if (j <= i)
                            {
                                continue;
                            }

                            Out b = outs[j];
                            double dx = b.x - a.x;
                            double dz = b.z - a.z;
                            double d = Math.hypot(dx, dz);

                            if (d < minDist)
                            {
                                if (d < 1e-4)
                                {
                                    dx = Math.sin(i * 1.7D);
                                    dz = Math.cos(i * 1.7D);
                                    d = 1D;
                                }

                                double push = (minDist - d) * 0.5D;

                                a.x -= dx / d * push;
                                a.z -= dz / d * push;
                                b.x += dx / d * push;
                                b.z += dz / d * push;
                            }
                        }
                    }
                }
            }
        }
    }

    /* ---------- helpers ---------- */

    private static long cellKey(int x, int z)
    {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    private static double mod(double a, double b)
    {
        if (b <= 0D)
        {
            return 0D;
        }

        double r = a % b;

        return r < 0D ? r + b : r;
    }

    private static long mod(long a, long b)
    {
        if (b <= 0L)
        {
            return 0L;
        }

        long r = a % b;

        return r < 0L ? r + b : r;
    }

    private static double lerpAngle(double from, double to, double f)
    {
        double d = to - from;

        while (d > Math.PI)
        {
            d -= Math.PI * 2D;
        }

        while (d < -Math.PI)
        {
            d += Math.PI * 2D;
        }

        return from + d * f;
    }

    private static long mix(long z)
    {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;

        return z ^ (z >>> 31);
    }
}
