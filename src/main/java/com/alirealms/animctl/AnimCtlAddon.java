package com.alirealms.animctl;

import mchorse.bbs_mod.api.BBSAddonMod;
import mchorse.bbs_mod.api.Subscribe;
import mchorse.bbs_mod.api.client.events.RegisterClipPanelsEvent;
import mchorse.bbs_mod.api.client.events.RegisterClipRenderersEvent;
import mchorse.bbs_mod.api.client.events.RegisterL10nEvent;
import mchorse.bbs_mod.api.events.RegisterCameraClipsEvent;
import mchorse.bbs_mod.camera.clips.ClipFactoryData;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.utils.icons.Icons;

/** BBS Animation Control: a clip that builds a walk cycle keyframe preset with separate speed and size for legs and arms. */
public class AnimCtlAddon implements BBSAddonMod
{
    public static final Link ID = new Link("bbsanimctl", "walk_control");
    public static final String LABEL = "Walk Control";

    @Subscribe
    public void registerClips(RegisterCameraClipsEvent event)
    {
        event.factory.register(ID, AnimCtlClip.class, new ClipFactoryData(Icons.POSE, 0x26A69A));
    }

    @Subscribe
    public void registerRenderers(RegisterClipRenderersEvent event)
    {
        event.register(AnimCtlClip.class, new UILabelRenderer<AnimCtlClip>(LABEL));
    }

    @Subscribe
    public void registerPanels(RegisterClipPanelsEvent event)
    {
        event.register(AnimCtlClip.class, UIAnimCtlClip::new);
    }

    @Subscribe
    public void registerLang(RegisterL10nEvent event)
    {
        MapType map = new MapType();
        String key = "bbs.ui.camera.clips." + ID;

        event.l10n.getKey(key);
        map.putString(key, LABEL);
        event.l10n.overwrite(map);
    }
}
