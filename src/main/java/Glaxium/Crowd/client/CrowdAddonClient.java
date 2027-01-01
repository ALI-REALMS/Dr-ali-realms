package Glaxium.Crowd.client;

import Glaxium.Crowd.CrowdAddon;
import Glaxium.Crowd.client.renderers.CrowdFormRenderer;
import Glaxium.Crowd.client.ui.UICrowdForm;
import Glaxium.Crowd.client.ui.UICrowdLookAtKeyframeFactory;
import Glaxium.Crowd.forms.CrowdLookAtFactory;
import Glaxium.Crowd.forms.CrowdForm;
import mchorse.bbs_mod.api.BBSAddonMod;
import mchorse.bbs_mod.api.Subscribe;
import mchorse.bbs_mod.api.client.events.RegisterFormEditorsEvent;
import mchorse.bbs_mod.api.client.events.RegisterFormRenderersEvent;
import mchorse.bbs_mod.api.client.events.RegisterKeyframeEditorsEvent;
import mchorse.bbs_mod.forms.FormUtilsClient;
import mchorse.bbs_mod.ui.forms.editors.UIFormEditor;
import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** BBS-Crowd client addon entrypoint. */
public final class CrowdAddonClient implements BBSAddonMod, ClientModInitializer
{
    private static final Logger LOGGER = LoggerFactory.getLogger(CrowdAddon.MOD_ID);

    @Override
    public void onInitializeClient()
    {
        registerClient();
    }

    @Subscribe
    public void onFormRenderers(RegisterFormRenderersEvent event)
    {
        if (event != null)
        {
            event.register(CrowdForm.class, CrowdFormRenderer::new);
            LOGGER.info("[BBS-Crowd] Registered crowd form renderer via event");
        }
    }

    @Subscribe
    public void onFormEditors(RegisterFormEditorsEvent event)
    {
        if (event != null)
        {
            event.register(CrowdForm.class, UICrowdForm::new);
            LOGGER.info("[BBS-Crowd] Registered crowd form editor via event");
        }
    }

    @Subscribe
    public void onKeyframeEditors(RegisterKeyframeEditorsEvent event)
    {
        if (event != null)
        {
            event.register(CrowdLookAtFactory.INSTANCE, UICrowdLookAtKeyframeFactory::new);
        }
    }

    public static void registerClient()
    {
        try
        {
            FormUtilsClient.register(CrowdForm.class, CrowdFormRenderer::new);
            UIFormEditor.register(CrowdForm.class, UICrowdForm::new);
        }
        catch (Throwable ignored)
        {
        }
    }
}
