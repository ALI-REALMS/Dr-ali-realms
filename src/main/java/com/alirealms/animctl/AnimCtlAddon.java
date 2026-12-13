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
    public static final Link WEAPON_ID = new Link("bbsanimctl", "weapon");
    public static final String WEAPON_LABEL = "Weapons";

    @Subscribe
    public void registerClips(RegisterCameraClipsEvent event)
    {
        event.factory.register(ID, AnimCtlClip.class, new ClipFactoryData(Icons.POSE, 0x26A69A));
        event.factory.register(WEAPON_ID, WeaponClip.class, new ClipFactoryData(Icons.BULLET, 0xE57373));
    }

    @Subscribe
    public void registerRenderers(RegisterClipRenderersEvent event)
    {
        event.register(AnimCtlClip.class, new UILabelRenderer<AnimCtlClip>(LABEL));
        event.register(WeaponClip.class, new UILabelRenderer<WeaponClip>(WEAPON_LABEL));
    }

    @Subscribe
    public void registerPanels(RegisterClipPanelsEvent event)
    {
        event.register(AnimCtlClip.class, UIAnimCtlClip::new);
        event.register(WeaponClip.class, UIWeaponClip::new);
    }

    @Subscribe
    public void registerLang(RegisterL10nEvent event)
    {
        MapType map = new MapType();
        String key = "bbs.ui.camera.clips." + ID;

        event.l10n.getKey(key);
        map.putString(key, LABEL);
        String wk = "bbs.ui.camera.clips." + WEAPON_ID;

        event.l10n.getKey(wk);
        map.putString(wk, WEAPON_LABEL);
        event.l10n.overwrite(map);
    }
}
