package com.bbsvfx.vfx;

import com.bbsvfx.BBSVfxAddon;
import mchorse.bbs_mod.camera.clips.ClipFactoryData;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.factory.MapFactory;

/**
 * Clip factory for the Film Editor's VFX Timeline.
 *
 * <p>Uses {@link MapFactory} directly (compatible with both BBS 2.7 and 2.8) instead of reading
 * {@code BaseRegisterClipsEvent.factory}, whose field type changed in BBS API v3.</p>
 */
public final class VfxClipFactory
{
    public static final Link POWERS_FX_ID = Link.create(BBSVfxAddon.MOD_ID + ":powers_fx");

    private static MapFactory<Clip, ClipFactoryData> factory;

    private VfxClipFactory()
    {}

    public static MapFactory<Clip, ClipFactoryData> getClipsFactory()
    {
        if (factory == null)
        {
            factory = createFactory();
        }

        return factory;
    }

    /**
     * Instantiates {@code ClipFactory} on BBS 2.8+ when present (via reflection, since it extends
     * {@code MapFactory<Clip, ClipFactoryData>}), falling back to {@code MapFactory} on BBS 2.7.
     * That way both {@code Clips} and {@code UIClipsPanel}/{@code UIClips} accept the exact same
     * object across 2.7 and 2.8!
     */
    @SuppressWarnings("unchecked")
    private static MapFactory<Clip, ClipFactoryData> createFactory()
    {
        MapFactory<Clip, ClipFactoryData> mapFactory = null;

        try
        {
            Class<?> clipFactoryClass = Class.forName("mchorse.bbs_mod.utils.clips.ClipFactory");
            Object instance = clipFactoryClass.getDeclaredConstructor().newInstance();

            if (instance instanceof MapFactory<?, ?> mf)
            {
                mapFactory = (MapFactory<Clip, ClipFactoryData>) mf;
            }
        }
        catch (Throwable ignored)
        {
            /* BBS 2.7 does not have ClipFactory; MapFactory is used directly. */
        }

        if (mapFactory == null)
        {
            mapFactory = new MapFactory<>();
        }

        mapFactory.register(POWERS_FX_ID, PowersFXClip.class, new ClipFactoryData(Icons.PARTICLE, 0x7c3aed));

        return mapFactory;
    }
}
