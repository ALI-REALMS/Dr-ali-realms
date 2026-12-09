package com.alirealms.impactfx;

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

public class ImpactAddon implements BBSAddonMod
{
    public static final Link ID = new Link("impactfx", "impact_frame");
    public static final Link POWER_ID = new Link("impactfx", "power_fx");
    public static final String IMPACT_LABEL = "ALI impact vfx";
    public static final String POWER_LABEL = "ALI power fx";
    public static final Link SLASH_ID = new Link("impactfx", "slash_fx");
    public static final String SLASH_LABEL = "ALI slash fx";
    public static final Link RIFT_ID = new Link("impactfx", "rift_fx");
    public static final String RIFT_LABEL = "ALI rift fx";
    public static final Link EFFECT_ID = new Link("impactfx", "effect_fx");
    public static final String EFFECT_LABEL = "ALI effect fx";
    public static final Link CUSTOM_ID = new Link("impactfx", "custom_fx");
    public static final String CUSTOM_LABEL = "ALI custom fx";
    public static final Link DOMAIN_ID = new Link("impactfx", "domain_fx");
    public static final String DOMAIN_LABEL = "Domain FX";
    public static final Link LIPSYNC_ID = new Link("impactfx", "lip_sync");
    public static final String LIPSYNC_LABEL = "Lip Sync";

    @Subscribe
    public void registerClips(RegisterCameraClipsEvent event)
    {
        event.factory.register(ID, ImpactClip.class, new ClipFactoryData(Icons.FIVE_STAR, 0xFFD23C));
        event.factory.register(POWER_ID, PowerClip.class, new ClipFactoryData(Icons.LIGHT, 0x9C6CFF));
        event.factory.register(SLASH_ID, SlashClip.class, new ClipFactoryData(Icons.SHAPES, 0x4FC3F7));
        event.factory.register(RIFT_ID, RiftClip.class, new ClipFactoryData(Icons.PARTICLE, 0xB04CFF));
        event.factory.register(EFFECT_ID, EffectClip.class, new ClipFactoryData(Icons.GLOBE, 0x00E676));
        event.factory.register(CUSTOM_ID, CustomClip.class, new ClipFactoryData(Icons.BLOCK, 0x66BB6A));
        event.factory.register(DOMAIN_ID, DomainClip.class, new ClipFactoryData(Icons.GLOBE, 0x2A5CFF));
        event.factory.register(LIPSYNC_ID, LipSyncClip.class, new ClipFactoryData(Icons.SOUND, 0xFF7043));
    }

    @Subscribe
    public void registerRenderers(RegisterClipRenderersEvent event)
    {
        event.register(ImpactClip.class, new UILabelRenderer<ImpactClip>(IMPACT_LABEL));
        event.register(PowerClip.class, new UILabelRenderer<PowerClip>(POWER_LABEL));
        event.register(SlashClip.class, new UILabelRenderer<SlashClip>(SLASH_LABEL));
        event.register(RiftClip.class, new UILabelRenderer<RiftClip>(RIFT_LABEL));
        event.register(CustomClip.class, new UILabelRenderer<CustomClip>(CUSTOM_LABEL));
        event.register(EffectClip.class, new UILabelRenderer<EffectClip>(EFFECT_LABEL));
        event.register(DomainClip.class, new UILabelRenderer<DomainClip>(DOMAIN_LABEL));
        event.register(LipSyncClip.class, new UILabelRenderer<LipSyncClip>(LIPSYNC_LABEL));
    }

    @Subscribe
    public void registerPanels(RegisterClipPanelsEvent event)
    {
        event.register(ImpactClip.class, UIImpactClip::new);
        event.register(PowerClip.class, UIPowerClip::new);
        event.register(SlashClip.class, UISlashClip::new);
        event.register(RiftClip.class, UIRiftClip::new);
        event.register(CustomClip.class, UICustomClip::new);
        event.register(EffectClip.class, UIEffectClip::new);
        event.register(DomainClip.class, UIDomainClip::new);
        event.register(LipSyncClip.class, UILipSyncClip::new);
    }



    @Subscribe
    public void registerLang(RegisterL10nEvent event)
    {
        MapType map = new MapType();

        name(event, map, ID, IMPACT_LABEL);
        name(event, map, POWER_ID, POWER_LABEL);
        name(event, map, SLASH_ID, SLASH_LABEL);
        name(event, map, RIFT_ID, RIFT_LABEL);
        name(event, map, CUSTOM_ID, CUSTOM_LABEL);
        name(event, map, EFFECT_ID, EFFECT_LABEL);
        name(event, map, DOMAIN_ID, DOMAIN_LABEL);
        name(event, map, LIPSYNC_ID, LIPSYNC_LABEL);

        event.l10n.overwrite(map);
    }

    /** L10n.overwrite only replaces keys that already exist, so create the key first. */
    private static void name(RegisterL10nEvent event, MapType map, Link link, String label)
    {
        String key = "bbs.ui.camera.clips." + link.toString();

        event.l10n.getKey(key);
        map.putString(key, label);
    }
}
