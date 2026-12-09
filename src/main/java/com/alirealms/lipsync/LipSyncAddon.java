package com.alirealms.lipsync;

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

/** BBS Lip Sync: an addon with one clip that turns an audio file into mouth keyframes. */
public class LipSyncAddon implements BBSAddonMod
{
    public static final Link ID = new Link("bbslipsync", "lip_sync");
    public static final String LABEL = "Lip Sync";

    @Subscribe
    public void registerClips(RegisterCameraClipsEvent event)
    {
        event.factory.register(ID, LipSyncClip.class, new ClipFactoryData(Icons.SOUND, 0xFF7043));
    }

    @Subscribe
    public void registerRenderers(RegisterClipRenderersEvent event)
    {
        event.register(LipSyncClip.class, new UILabelRenderer<LipSyncClip>(LABEL));
    }

    @Subscribe
    public void registerPanels(RegisterClipPanelsEvent event)
    {
        event.register(LipSyncClip.class, UILipSyncClip::new);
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
