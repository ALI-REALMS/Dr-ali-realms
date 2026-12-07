package com.bbsvfx.vfx;

import mchorse.bbs_mod.utils.clips.Clips;

/**
 * Accessor interface mixed onto {@link mchorse.bbs_mod.film.Film} to retrieve the
 * namespaced VFX clip timeline.
 */
public interface IVfxFilmAccess
{
    Clips bbsvfx$getVfxClips();
}
