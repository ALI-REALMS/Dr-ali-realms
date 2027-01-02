package Glaxium.Crowd.sim;

/** A plain snapshot of the crowd settings that drive the simulation (no game classes, so it can be tested alone). */
public final class SimParams
{
    public static final int MODE_STATIC = 0;
    public static final int MODE_WANDER = 1;
    public static final int MODE_ROUTES = 2;
    public static final int MODE_BATTLE = 3;

    public int mode = MODE_STATIC;
    public int amount = 20;
    public long seed = 12345L;

    /** Blocks per second. */
    public float walkSpeed = 1.5F;
    public float speedJitter = 0.2F;
    public float runMultiplier = 2.6F;

    public boolean runOn;
    public int runTick;
    public boolean gatherOn;
    public int gatherTick;
    public boolean panicOn;
    public int panicTick;

    public float hurry = 0F;
    public float friend = 0.5F;
    public int groupSize = 3;
    public boolean dodge = true;

    public boolean chatOn = true;
    public float chatiness = 0.5F;
    /** Seconds. */
    public float chatMin = 3F;
    public float chatMax = 8F;
    public float breaks = 0.3F;

    /** -1 (left) .. 1 (right): which side of the route's width members keep to (vehicles drive in a lane). */
    public float laneBias = 0F;
    public boolean evenSpacing = false;

    public float mainReact = 5F;
    public boolean hasMain;

    public int lineCount;
    public boolean showLines;

    /* battle */
    public int battleTick = 40;
    public float battleReach = 1.3F;
    public float battleSpread = 3F;
    public float battleChargeSpeed = 5F;
    public float casualties = 0.5F;
    public float deathMin = 2F;
    public float deathMax = 14F;

    public String scene = "";

    public String key()
    {
        return this.mode + "|" + this.amount + "|" + this.seed + "|" + this.walkSpeed + "|" + this.speedJitter + "|" + this.runMultiplier + "|"
            + this.hurry + "|" + this.friend + "|" + this.groupSize + "|" + this.chatOn + "|" + this.chatiness + "|" + this.chatMin + "|" + this.chatMax + "|"
            + this.breaks + "|" + this.laneBias + "|" + this.evenSpacing + "|" + this.battleSpread + "|" + this.casualties + "|" + this.deathMin + "|"
            + this.deathMax + "|" + this.battleChargeSpeed + "|" + this.lineCount + "|" + this.scene;
    }
}
