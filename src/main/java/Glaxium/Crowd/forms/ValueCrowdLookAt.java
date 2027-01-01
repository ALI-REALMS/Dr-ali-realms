package Glaxium.Crowd.forms;

import mchorse.bbs_mod.settings.values.base.BaseKeyframeFactoryValue;

/** The crowd's look-at setting. Visible, so it can be keyframed like any other form property. */
public class ValueCrowdLookAt extends BaseKeyframeFactoryValue<CrowdLookAt>
{
    public ValueCrowdLookAt(String id)
    {
        super(id, CrowdLookAtFactory.INSTANCE, new CrowdLookAt());
    }
}
