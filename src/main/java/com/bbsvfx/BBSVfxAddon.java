package com.bbsvfx;

import com.bbsvfx.vfx.VfxForm;
import com.bbsvfx.vfx.VfxIcons;
import com.bbsvfx.vfx.loader.BuiltinPacks;
import com.bbsvfx.vfx.loader.VfxAssetManager;
import mchorse.bbs_mod.api.BBSAddonMod;
import mchorse.bbs_mod.api.BBSApi;
import mchorse.bbs_mod.api.Subscribe;
import mchorse.bbs_mod.api.events.BBSReadyEvent;
import mchorse.bbs_mod.api.events.RegisterFormsEvent;
import mchorse.bbs_mod.api.events.RegisterSettingsEvent;
import mchorse.bbs_mod.api.events.RegisterSourcePacksEvent;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.settings.values.numeric.ValueBoolean;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Common entrypoint for the BBS VFX Addon.
 */
public class BBSVfxAddon implements BBSAddonMod
{
    public static final String MOD_ID = "bbsvfx";
    public static final int MIN_API_VERSION = 2;
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static ValueString unityAssetsFolder;
    public static ValueBoolean unityPlayback;

    @Subscribe
    public void onSourcePacks(RegisterSourcePacksEvent event)
    {
        BBSApi.requireVersion(MOD_ID, MIN_API_VERSION);
        event.registerAddon(MOD_ID, BBSVfxAddon.class);
    }

    @Subscribe
    public void onSettings(RegisterSettingsEvent event)
    {
        event.register(VfxIcons.ADDON, MOD_ID, (builder) ->
        {
            builder.category("general", Icons.PARTICLE);
            unityPlayback = builder.getBoolean("unity_playback", false);
            unityAssetsFolder = builder.getString("unity_assets_folder", "");
            unityAssetsFolder.postCallback((v, f) ->
            {
                VfxAssetManager.setExtraUnityFolder(unityAssetsFolder.get());
                VfxAssetManager.reloadAll();
            });
        });
    }

    @Subscribe
    public void onRegisterForms(RegisterFormsEvent event)
    {
        event.forms.register(Link.create("bbsvfx:vfx"), VfxForm.class);
    }

    @Subscribe
    public void onReady(BBSReadyEvent event)
    {
        BuiltinPacks.install();

        if (unityAssetsFolder != null)
        {
            VfxAssetManager.setExtraUnityFolder(unityAssetsFolder.get());
        }

        VfxAssetManager.reloadAll();
    }
}
