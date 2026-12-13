package com.alirealms.animctl;

import net.fabricmc.api.ClientModInitializer;

public class AnimCtlClient implements ClientModInitializer
{
    @Override
    public void onInitializeClient()
    {
        WeaponFx.init();
    }
}
