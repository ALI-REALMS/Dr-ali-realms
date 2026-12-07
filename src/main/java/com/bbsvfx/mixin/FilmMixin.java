package com.bbsvfx.mixin;

import com.bbsvfx.vfx.IVfxFilmAccess;
import com.bbsvfx.vfx.VfxClipFactory;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.settings.values.core.ValueGroup;
import mchorse.bbs_mod.utils.clips.Clips;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Attaches a namespaced {@code bbsvfx:vfx} clip timeline onto every {@link Film}.
 */
@Mixin(value = Film.class, remap = false)
public abstract class FilmMixin extends ValueGroup implements IVfxFilmAccess
{
    @Unique
    private Clips bbsvfx$vfx;

    public FilmMixin(String id)
    {
        super(id);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void bbsvfx$init(CallbackInfo ci)
    {
        this.bbsvfx$vfx = new Clips("bbsvfx:vfx", VfxClipFactory.getClipsFactory());
        this.add(this.bbsvfx$vfx);
    }

    @Override
    public Clips bbsvfx$getVfxClips()
    {
        return this.bbsvfx$vfx;
    }
}
