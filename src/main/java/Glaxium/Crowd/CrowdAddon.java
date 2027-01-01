package Glaxium.Crowd;

import Glaxium.Crowd.forms.CrowdForm;
import Glaxium.Crowd.forms.CrowdLookAtFactory;
import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.api.BBSAddonMod;
import mchorse.bbs_mod.api.Subscribe;
import mchorse.bbs_mod.api.events.RegisterFormsEvent;
import mchorse.bbs_mod.api.events.RegisterKeyframeFactoriesEvent;
import mchorse.bbs_mod.resources.Link;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** BBS-Crowd common addon entrypoint. */
public final class CrowdAddon implements BBSAddonMod, ModInitializer
{
    public static final String MOD_ID = "bbs_crowd";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize()
    {
        registerCommon();
    }

    @Subscribe
    public void onForms(RegisterFormsEvent event)
    {
        if (event != null && event.forms != null)
        {
            event.forms.register(Link.create(MOD_ID + ":crowd"), CrowdForm.class);
            LOGGER.info("[BBS-Crowd] Registered crowd form in RegisterFormsEvent");
        }
    }

    @Subscribe
    public void onKeyframeFactories(RegisterKeyframeFactoriesEvent event)
    {
        if (event != null)
        {
            event.register(MOD_ID + ":look_at", CrowdLookAtFactory.INSTANCE);
        }
    }

    public static void registerCommon()
    {
        try
        {
            if (BBSMod.getForms() != null)
            {
                BBSMod.getForms().register(Link.create(MOD_ID + ":crowd"), CrowdForm.class);
                LOGGER.info("[BBS-Crowd] Registered crowd form via BBSMod.getForms()");
            }
        }
        catch (Throwable ignored)
        {
        }
    }
}
