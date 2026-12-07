package com.bbsvfx.mixin.client;

import com.bbsvfx.client.render.VfxWorldRenderer;
import net.minecraft.client.render.WorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
public class WorldRendererVfxMixin
{
    @Inject(method = "render", at = @At("HEAD"))
    private void bbsvfx$onRenderWorldStart(CallbackInfo info)
    {
        VfxWorldRenderer.beginWorldFrame();
    }

    // Iris completes its composite and final passes at the default injection order on RETURN.
    @Inject(method = "render", at = @At("RETURN"), order = 1200)
    private void bbsvfx$onRenderWorldEnd(CallbackInfo info)
    {
        VfxWorldRenderer.endWorldFrame();
    }
}
