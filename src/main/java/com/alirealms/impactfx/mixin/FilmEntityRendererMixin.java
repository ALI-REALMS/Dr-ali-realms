package com.alirealms.impactfx.mixin;

import com.alirealms.impactfx.client.IrisCut;
import mchorse.bbs_mod.film.FilmControllerContext;
import mchorse.bbs_mod.film.FilmEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Character dissolve with shader packs: the actor is cut / not drawn while it vanishes (see IrisCut). */
@Mixin(value = FilmEntityRenderer.class, remap = false)
public class FilmEntityRendererMixin
{
    @Inject(method = "renderEntity", at = @At("HEAD"), cancellable = true, require = 0)
    private static void impactfx$cutStart(FilmControllerContext context, CallbackInfo info)
    {
        try
        {
            if (com.alirealms.impactfx.client.ImpactRenderer.irisDissolve() && IrisCut.begin(context.entity, context.camera))
            {
                info.cancel();
            }
        }
        catch (Throwable t)
        {
            /* never break the film render */
        }
    }

    @Inject(method = "renderEntity", at = @At("RETURN"), require = 0)
    private static void impactfx$cutEnd(FilmControllerContext context, CallbackInfo info)
    {
        IrisCut.end();
    }
}
