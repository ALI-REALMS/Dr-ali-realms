package com.alirealms.impactfx;

import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIListOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;

import java.util.ArrayList;
import java.util.List;

/**
 * "Replay Source": a button that opens the list of the film's replays (characters) so the user picks the one the
 * effect is put on, instead of typing a replay number.
 */
final class ReplayPicker
{
    private static final String NONE = "<none> (free in the world)";

    private ReplayPicker() {}

    private static String name(Replay r, int index)
    {
        String n = null;

        try
        {
            n = r.label.get();

            if (n == null || n.isEmpty())
            {
                n = r.getName();
            }
        }
        catch (Throwable t)
        {
            /* fall back to the number */
        }

        return (index + 1) + (n == null || n.isEmpty() ? "" : "  -  " + n);
    }

    private static List<String> entries(Film film, boolean withNone)
    {
        List<String> l = new ArrayList<>();

        if (withNone)
        {
            l.add(NONE);
        }

        if (film != null)
        {
            List<Replay> rs = film.replays.getList();

            for (int i = 0; i < rs.size(); i++)
            {
                l.add(name(rs.get(i), i));
            }
        }

        return l;
    }

    private static String current(Film film, ValueInt actor, ValueInt flag, int replayValue)
    {
        if (flag != null && flag.get() != replayValue)
        {
            return NONE;
        }

        int i = actor.get() - 1;

        if (film != null && i >= 0 && i < film.replays.getList().size())
        {
            return name(film.replays.getList().get(i), i);
        }

        return String.valueOf(actor.get());
    }

    /**
     * @param flag         the clip's "attached / free" value, or null when the clip always follows a replay
     * @param replayValue  the value of {@code flag} that means "follows the replay"
     * @param noneValue    the value of {@code flag} that means "free in the world"
     */
    static UIButton create(UIClip<?> ui, IUIClipsDelegate editor, ValueInt actor, ValueInt flag, int replayValue, int noneValue)
    {
        return create(ui, editor, actor, flag, replayValue, noneValue, null, null);
    }

    static UIButton create(UIClip<?> ui, IUIClipsDelegate editor, ValueInt actor, ValueInt flag, int replayValue, int noneValue, Runnable onReplay, Runnable onNone)
    {
        UIButton[] self = new UIButton[1];

        self[0] = new UIButton(IKey.raw("Replay Source: " + current(editor.getFilm(), actor, flag, replayValue)), (b) ->
        {
            Film film = editor.getFilm();
            List<String> list = entries(film, flag != null);
            UIListOverlayPanel panel = new UIListOverlayPanel(IKey.raw("Replay Source"), (picked) ->
            {
                int at = list.indexOf(picked);

                if (at < 0)
                {
                    return;
                }

                if (flag != null)
                {
                    if (at == 0)
                    {
                        flag.set(noneValue);

                        if (onNone != null)
                        {
                            onNone.run();
                        }
                    }
                    else
                    {
                        flag.set(replayValue);
                        actor.set(at);

                        if (onReplay != null)
                        {
                            onReplay.run();
                        }
                    }
                }
                else
                {
                    actor.set(at + 1);
                }

                self[0].label = IKey.raw("Replay Source: " + current(film, actor, flag, replayValue));
            });

            panel.addValues(list);
            panel.setValue(current(film, actor, flag, replayValue));
            UIOverlay.addOverlay(ui.getContext(), panel, 0.5F, 0.6F);
        });

        return self[0];
    }
}
