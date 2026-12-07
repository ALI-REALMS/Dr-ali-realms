package com.bbsvfx.client.ui;

import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.FormUtilsClient;
import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.input.list.UIList;
import mchorse.bbs_mod.ui.framework.elements.input.list.UISearchList;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.utils.FontRenderer;
import mchorse.bbs_mod.ui.framework.elements.utils.RowStyle;
import mchorse.bbs_mod.utils.colors.Colors;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Overlay displaying the active film's live {@link Film#replays} list so the user can bind
 * a VFX clip to a specific replay by its stable ID.
 */
public class UIReplayPickerOverlay extends UIOverlayPanel
{
    public static String getReplayDisplayName(Replay replay, int index)
    {
        if (replay == null)
        {
            return "None";
        }

        String label = replay.label.get();

        if (label != null && !label.trim().isEmpty())
        {
            return label.trim();
        }

        Form form = replay.form.get();

        if (form != null)
        {
            String formName = form.getDisplayName();

            if (formName != null && !formName.trim().isEmpty())
            {
                return formName.trim() + " (#" + (index + 1) + ")";
            }
        }

        return "Replay #" + (index + 1);
    }

    public UIReplayPickerOverlay(Film film, String currentReplayId, Consumer<Replay> callback)
    {
        super(L10n.lang("bbsvfx.ui.clip.choose_replay_title"));

        ReplayOptionList list = new ReplayOptionList((selected) ->
        {
            if (selected != null && !selected.isEmpty())
            {
                callback.accept(selected.get(0).replay);
                this.close();
            }
        });

        if (film != null)
        {
            List<Replay> replays = film.replays.getList();

            for (int i = 0; i < replays.size(); i++)
            {
                Replay replay = replays.get(i);
                ReplayOption option = new ReplayOption(replay, getReplayDisplayName(replay, i));

                list.add(option);

                if (Objects.equals(replay.getId(), currentReplayId))
                {
                    list.setCurrentScroll(option);
                }
            }
        }

        UISearchList<ReplayOption> search = new UISearchList<>(list).label(UIKeys.GENERAL_SEARCH);
        search.relative(this.content).xy(6, 6).w(1F, -12).h(1F, -12);

        this.content.add(search);
    }

    private static final class ReplayOption
    {
        private final Replay replay;
        private final String displayName;

        private ReplayOption(Replay replay, String displayName)
        {
            this.replay = replay;
            this.displayName = displayName;
        }
    }

    private static final class ReplayOptionList extends UIList<ReplayOption>
    {
        private static final int PREVIEW_SIZE = 24;
        private static final int ROW_HEIGHT = 26;

        private ReplayOptionList(Consumer<List<ReplayOption>> callback)
        {
            super(callback);

            this.scroll.scrollItemSize = ROW_HEIGHT;
        }

        @Override
        protected String elementToString(UIContext context, int i, ReplayOption element)
        {
            return element.displayName;
        }

        @Override
        protected void renderElementPart(UIContext context, ReplayOption element, int i, int x, int y, boolean hover, boolean selected)
        {
            int rowHeight = this.scroll.scrollItemSize;
            FontRenderer font = context.batcher.getFont();
            Form form = element.replay != null ? element.replay.form.get() : null;
            boolean enabled = element.replay == null || element.replay.enabled.get();

            int textX = x + this.rowContentX(element);
            int textY = y + (rowHeight - font.getHeight()) / 2;
            int rightReserve = form != null ? PREVIEW_SIZE + 12 : ROW_PADDING;
            int maxLabelWidth = Math.max(20, (this.area.ex() - rightReserve) - textX);
            String label = font.limitToWidth(this.elementToString(context, i, element), maxLabelWidth);
            int color = enabled
                ? RowStyle.textColor(hover || selected)
                : RowStyle.textColor(hover || selected, Colors.GRAY);

            context.batcher.textShadow(label, textX, textY, color);

            if (form != null)
            {
                int formX = this.area.ex() - PREVIEW_SIZE - 6;
                int formY = y + rowHeight / 2 - PREVIEW_SIZE / 2;

                context.batcher.clip(formX, y, PREVIEW_SIZE, rowHeight, context);
                FormUtilsClient.renderPreview(form, context, formX, formY, formX + PREVIEW_SIZE, formY + PREVIEW_SIZE);
                context.batcher.unclip(context);
            }
        }
    }
}
