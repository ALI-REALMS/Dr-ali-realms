package Glaxium.Crowd.forms;

import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.utils.interps.IInterp;
import mchorse.bbs_mod.utils.keyframes.factories.IKeyframeFactory;

/** Keyframe type of the crowd's look-at track. Registered as {@code crowd_look_at}. */
public class CrowdLookAtFactory implements IKeyframeFactory<CrowdLookAt>
{
    public static final CrowdLookAtFactory INSTANCE = new CrowdLookAtFactory();

    @Override
    public CrowdLookAt fromData(BaseType data)
    {
        CrowdLookAt value = new CrowdLookAt();

        if (data != null && data.isMap())
        {
            value.fromData(data.asMap());
        }

        return value;
    }

    @Override
    public BaseType toData(CrowdLookAt value)
    {
        return value.toData();
    }

    @Override
    public CrowdLookAt createEmpty()
    {
        return new CrowdLookAt();
    }

    @Override
    public CrowdLookAt copy(CrowdLookAt value)
    {
        CrowdLookAt copy = value.copy();

        copy.previous = value.previous == null ? null : value.previous.copy();
        copy.blend = value.blend;

        return copy;
    }

    @Override
    public CrowdLookAt interpolate(CrowdLookAt preA, CrowdLookAt a, CrowdLookAt b, CrowdLookAt postB, IInterp interpolation, float x)
    {
        CrowdLookAt result = b.copy();

        if (!a.sameTarget(b))
        {
            /* The renderer fades between the two gazes; the keyframe's interpolation shapes the fade. */
            result.previous = a.copy();
            result.blend = (float) interpolation.interpolate(0F, 1F, x);
        }

        return result;
    }
}
