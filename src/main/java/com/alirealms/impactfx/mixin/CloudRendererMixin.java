package com.alirealms.impactfx.mixin;

import com.alirealms.impactfx.client.DomainFx;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Domain FX hides the real clouds (the target is optional: if it does not exist nothing happens). */
@Mixin(targets = "net.minecraft.client.render.CloudRenderer", remap = false)
public class CloudRendererMixin
{
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true, require = 0)
    private void impactfx$noClouds(CallbackInfo info)
    {
        if (DomainFx.hideClouds)
        {
            info.cancel();
        }
    }
}
