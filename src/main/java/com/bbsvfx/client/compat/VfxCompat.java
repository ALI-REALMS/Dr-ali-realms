package com.bbsvfx.client.compat;

import mchorse.bbs_mod.camera.clips.ClipFactoryData;
import mchorse.bbs_mod.film.FilmMatrices;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.forms.forms.utils.Anchor;
import mchorse.bbs_mod.forms.values.ValueAnchor;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.UIClipsPanel;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.film.utils.keyframes.UIFilmKeyframes;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframeEditor;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlayPanel;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.factory.MapFactory;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Function;

/**
 * Reflection bridge for BBS 2.7 vs 2.8 binary differences so one JAR runs across
 * {@code 1.20.1}, {@code master}, {@code dev-1.20.1}, and {@code dev}.
 */
public final class VfxCompat
{
    private static final Method GET_REPLAY_ANCHOR = findMethod(FilmMatrices.class, "getAnchor", IEntity.class);
    private static final Field FORM_ANCHOR = findFormAnchor();
    private static final Method SIZED_OVERLAY = findMethod(UIOverlay.class, "addOverlay",
        UIContext.class, UIOverlayPanel.class, int.class, float.class);

    private VfxCompat()
    {}

    /**
     * Instantiates {@link UIClipsPanel} across both BBS 2.7
     * ({@code (UIFilmPanel, IFactory)}) and BBS 2.8
     * ({@code (IUIClipsOwner, ClipFactory)}).
     */
    public static UIClipsPanel createClipsPanel(UIFilmPanel filmPanel, MapFactory<Clip, ClipFactoryData> factory)
    {
        for (Constructor<?> ctor : UIClipsPanel.class.getConstructors())
        {
            Class<?>[] params = ctor.getParameterTypes();

            if (params.length == 2 && params[0].isInstance(filmPanel) && params[1].isInstance(factory))
            {
                try
                {
                    return (UIClipsPanel) ctor.newInstance(filmPanel, factory);
                }
                catch (Exception e)
                {
                    throw new IllegalStateException("Failed to instantiate UIClipsPanel for BBS VFX Editor", e);
                }
            }
        }

        throw new IllegalStateException("No compatible UIClipsPanel(owner, factory) constructor found");
    }

    public static Anchor getAnchor(IEntity entity)
    {
        try
        {
            if (GET_REPLAY_ANCHOR != null)
            {
                return (Anchor) GET_REPLAY_ANCHOR.invoke(null, entity);
            }
            Form form = entity.getForm();
            if (form == null || FORM_ANCHOR == null) return null;
            ValueAnchor anchor = (ValueAnchor) FORM_ANCHOR.get(form);
            return anchor == null ? null : anchor.get();
        }
        catch (ReflectiveOperationException error)
        {
            throw new IllegalStateException("Could not resolve the BBS Replay anchor", error);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static UIKeyframeEditor createFilmKeyframeEditor(IUIClipsDelegate owner)
    {
        // The editor factory's second argument changed from Consumer<Keyframe> to Runnable in BBS 2.8.
        Function<Object, UIFilmKeyframes> factory = callback ->
        {
            for (Constructor<?> ctor : UIFilmKeyframes.class.getConstructors())
            {
                Class<?>[] params = ctor.getParameterTypes();
                if (params.length == 2 && params[0].isInstance(owner) && params[1].isInstance(callback))
                {
                    try
                    {
                        return (UIFilmKeyframes) ctor.newInstance(owner, callback);
                    }
                    catch (ReflectiveOperationException error)
                    {
                        throw new IllegalStateException("Could not create BBS film keyframes", error);
                    }
                }
            }
            throw new IllegalStateException("No compatible BBS film keyframes constructor");
        };
        return new UIKeyframeEditor((Function) factory);
    }

    public static void openReplayPicker(UIContext context, UIOverlayPanel panel)
    {
        if (SIZED_OVERLAY == null)
        {
            UIOverlay.addOverlay(context, panel);
            return;
        }
        try
        {
            SIZED_OVERLAY.invoke(null, context, panel, 240, 0.65F);
        }
        catch (ReflectiveOperationException error)
        {
            throw new IllegalStateException("Could not open the Replay picker", error);
        }
    }

    private static Method findMethod(Class<?> owner, String name, Class<?>... types)
    {
        try
        {
            return owner.getMethod(name, types);
        }
        catch (NoSuchMethodException ignored)
        {
            return null;
        }
    }

    private static Field findFormAnchor()
    {
        try
        {
            return Form.class.getField("anchor");
        }
        catch (NoSuchFieldException ignored)
        {
            return null;
        }
    }
}
