package Glaxium.Crowd.forms;

import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.MapType;

import java.util.Objects;

/**
 * Where a crowd looks: a mode plus, for {@link #REPLAY}, the id of the replay to look at.
 *
 * <p>{@link #previous} and {@link #blend} are transient. The keyframe factory fills them while
 * interpolating between two keyframes of different targets, so the renderer can fade from one
 * gaze to the other instead of snapping.</p>
 */
public class CrowdLookAt
{
    public static final int NORMAL = 0;
    public static final int REPLAY = 1;
    public static final int CAMERA = 2;
    public static final int PLAYER = 3;
    public static final int RANDOM = 4;

    public int mode = NORMAL;
    public String replay = "";

    /** Transient: the gaze being faded away from, null when not in the middle of a transition. */
    public CrowdLookAt previous;
    /** Transient: how far (0..1) the fade from {@link #previous} to this gaze has got. */
    public float blend = 1F;

    public CrowdLookAt()
    {}

    public CrowdLookAt(int mode, String replay)
    {
        this.mode = mode;
        this.replay = replay == null ? "" : replay;
    }

    public boolean sameTarget(CrowdLookAt other)
    {
        return other != null && this.mode == other.mode && (this.mode != REPLAY || Objects.equals(this.replay, other.replay));
    }

    /** A clean copy (no transition state). */
    public CrowdLookAt copy()
    {
        return new CrowdLookAt(this.mode, this.replay);
    }

    public BaseType toData()
    {
        MapType data = new MapType();

        data.putInt("mode", this.mode);
        data.putString("replay", this.replay);

        return data;
    }

    public void fromData(MapType data)
    {
        this.mode = data.getInt("mode");
        this.replay = data.getString("replay");

        if (this.mode < NORMAL || this.mode > RANDOM)
        {
            this.mode = NORMAL;
        }
    }

    @Override
    public boolean equals(Object obj)
    {
        if (this == obj)
        {
            return true;
        }

        return obj instanceof CrowdLookAt other && this.mode == other.mode && Objects.equals(this.replay, other.replay);
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(this.mode, this.replay);
    }
}
