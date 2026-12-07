package com.bbsvfx.client;

import com.bbsvfx.client.render.VfxBloom;
import com.bbsvfx.client.render.VfxFormRenderer;
import com.bbsvfx.client.render.VfxTextureStore;
import com.bbsvfx.client.render.VfxUnityRenderer;
import com.bbsvfx.client.render.VfxWorldRenderer;
import com.bbsvfx.client.ui.UIPowersFXClip;
import com.bbsvfx.client.ui.UIVfxEditorPanel;
import com.bbsvfx.client.ui.UIVfxForm;
import com.bbsvfx.vfx.PowersFXClip;
import com.bbsvfx.vfx.VfxForm;
import com.bbsvfx.vfx.VfxIcons;
import com.bbsvfx.vfx.loader.VfxAssetManager;
import mchorse.bbs_mod.api.BBSAddonMod;
import mchorse.bbs_mod.api.Subscribe;
import mchorse.bbs_mod.api.client.events.BBSClientReadyEvent;
import mchorse.bbs_mod.api.client.events.RegisterDashboardPanelsEvent;
import mchorse.bbs_mod.api.client.events.RegisterFormEditorsEvent;
import mchorse.bbs_mod.api.client.events.RegisterFormRenderersEvent;
import mchorse.bbs_mod.api.client.events.RegisterL10nEvent;
import mchorse.bbs_mod.api.client.events.RegisterTrackStylesEvent;
import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.utils.colors.Colors;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resource.ResourceManager;
import net.minecraft.resource.ResourceType;
import net.minecraft.util.Identifier;

/**
 * Client-only entrypoint for the BBS VFX Addon.
 */
public class BBSVfxAddonClient implements BBSAddonMod
{
    public BBSVfxAddonClient()
    {}

    @Subscribe
    public void onL10n(RegisterL10nEvent event)
    {
        event.l10n.registerOne((lang) -> Link.create("bbsvfx:strings/" + lang + ".json"));
    }

    @Subscribe
    public void onRegisterFormRenderers(RegisterFormRenderersEvent event)
    {
        event.register(VfxForm.class, VfxFormRenderer::new);
    }

    @Subscribe
    public void onRegisterFormEditors(RegisterFormEditorsEvent event)
    {
        event.register(VfxForm.class, UIVfxForm::new);
    }

    @Subscribe
    public void onRegisterTrackStyles(RegisterTrackStylesEvent event)
    {
        event.register("playing", Icons.PLAY, Colors.GREEN, L10n.lang("bbsvfx.ui.form.playing"));
        event.register("speed", Icons.FORWARD, Colors.CYAN, L10n.lang("bbsvfx.ui.form.speed"));
        event.register("scale", Icons.SCALE, Colors.YELLOW, L10n.lang("bbsvfx.ui.form.scale"));
        event.register("intensity", Icons.SUN, Colors.ORANGE, L10n.lang("bbsvfx.ui.form.intensity"));
        event.register("emission", Icons.PARTICLE, Colors.MAGENTA, L10n.lang("bbsvfx.ui.form.emission"));
        event.register("tint", Icons.BUCKET, Colors.WHITE, L10n.lang("bbsvfx.ui.form.tint"));
        event.register("burst", Icons.FIVE_STAR, Colors.DEEP_PINK, L10n.lang("bbsvfx.ui.form.burst"));
    }

    @Subscribe
    public void onRegisterDashboardPanels(RegisterDashboardPanelsEvent event)
    {
        event.dashboard.getPanels().registerPanel(
            new UIVfxEditorPanel(event.dashboard),
            L10n.lang("bbsvfx.ui.vfx_editor.title"),
            VfxIcons.VFX_EDITOR
        );
    }

    @Subscribe
    public void onClientReady(BBSClientReadyEvent event)
    {
        UIClip.register(PowersFXClip.class, UIPowersFXClip::new);
        VfxWorldRenderer.register();

        ClientLifecycleEvents.CLIENT_STARTED.register((client) -> preloadIcons());
        ClientLifecycleEvents.CLIENT_STOPPING.register((client) ->
        {
            VfxUnityRenderer.close();
            VfxBloom.close();
        });

        ResourceManagerHelper.get(ResourceType.CLIENT_RESOURCES).registerReloadListener(
            new SimpleSynchronousResourceReloadListener()
            {
                @Override
                public Identifier getFabricId()
                {
                    return new Identifier("bbsvfx", "vfx_reload");
                }

                @Override
                public void reload(ResourceManager manager)
                {
                    VfxWorldRenderer.reloadParticleShader(manager);
                    VfxTextureStore.clear();
                    if (com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread())
                    {
                        preloadIcons();
                    }
                    VfxAssetManager.reloadAll();
                }
            }
        );
    }

    private static void preloadIcons()
    {
        VfxTextureStore.preloadLinearIcon(VfxIcons.ADDON.texture, "assets/bbsvfx/assets/textures/gui/addon_icon.png");
        VfxTextureStore.preloadLinearIcon(VfxIcons.VFX_EDITOR.texture, "assets/bbsvfx/assets/textures/gui/vfx_editor.png");
    }
}
