package com.alirealms.impactfx.mixin;

import com.alirealms.impactfx.client.DomainFx;
import net.minecraft.client.render.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Domain FX hides the real clouds. */
@Mixin(WorldRenderer.class)
public class WorldRendererMixin
{
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void impactfx$noClouds(CallbackInfo info)
    {
        if (DomainFx.hideClouds)
        {
            info.cancel();
        }
    }
}
