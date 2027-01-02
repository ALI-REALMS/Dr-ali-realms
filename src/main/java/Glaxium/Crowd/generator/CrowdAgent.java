package Glaxium.Crowd.generator;

public class CrowdAgent
{
    public final double x;
    public final double y;
    public final double z;
    public final float yaw;
    public final int modelIndex;
    /** World position of the agent (x/z), used to aim looking at a target. */
    public final double worldX;
    public final double worldZ;

    /* Filled in by the simulation; a static layout leaves them at their defaults. */
    public float speed;
    public int state;
    public float fall;
    public float lunge;
    public int swingEvery;
    public boolean gaze;
    public double gazeX;
    public double gazeZ;
    public boolean speaking;
    public int line;

    public CrowdAgent(double x, double y, double z, float yaw, int modelIndex, double worldX, double worldZ)
    {
        this.worldX = worldX;
        this.worldZ = worldZ;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.modelIndex = modelIndex;
    }
}
