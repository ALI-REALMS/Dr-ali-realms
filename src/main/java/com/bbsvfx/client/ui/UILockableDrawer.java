package com.bbsvfx.client.ui;

import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UISection;
import mchorse.bbs_mod.ui.framework.elements.utils.RowStyle;
import mchorse.bbs_mod.ui.utils.Area;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.utils.colors.Colors;

import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

/**
 * Collapsible {@link UISection} drawer that can be locked by an external prerequisite
 * (e.g. requiring a target Replay before effects can be browsed), keeping hover tooltips active,
 * and optionally displays a 3-line view-options menu button on the right side of its header.
 */
public class UILockableDrawer extends UISection
{
    private final Area menuArea = new Area();

    private BooleanSupplier unlocked = () -> true;
    private BiConsumer<UILockableDrawer, UIContext> menuAction;

    public UILockableDrawer(IKey title)
    {
        super(title);
    }

    public UILockableDrawer unlockedWhen(BooleanSupplier unlocked)
    {
        this.unlocked = unlocked == null ? () -> true : unlocked;

        return this;
    }

    public UILockableDrawer onMenu(BiConsumer<UILockableDrawer, UIContext> menuAction)
    {
        this.menuAction = menuAction;

        return this;
    }

    public boolean isUnlocked()
    {
        return this.unlocked.getAsBoolean();
    }

    public boolean isMenuHovered(UIContext context)
    {
        return context != null && this.isUnlocked() && this.menuAction != null && this.menuArea.isInside(context);
    }

    private void updateMenuArea()
    {
        int headerY = this.area.y + 1;
        int headerH = Math.max(14, this.title.area.ey() + 4 - this.area.y - 2);
        int size = Math.min(14, headerH);

        this.menuArea.set(this.area.ex() - 28, headerY + (headerH - size) / 2, size, size);
    }

    @Override
    public boolean subMouseClicked(UIContext context)
    {
        this.updateMenuArea();

        if (this.isUnlocked() && this.menuAction != null && context.mouseButton == 0 && this.menuArea.isInside(context))
        {
            this.menuAction.accept(this, context);

            return true;
        }

        return super.subMouseClicked(context);
    }

    @Override
    public void toggle()
    {
        if (!this.isUnlocked())
        {
            this.setExpanded(false);

            return;
        }

        super.toggle();
    }

    @Override
    public void setExpanded(boolean expanded)
    {
        if (expanded && !this.isUnlocked())
        {
            super.setExpanded(false);

            return;
        }

        super.setExpanded(expanded);
    }

    @Override
    public void render(UIContext context)
    {
        if (!this.isUnlocked() && this.isExpanded())
        {
            super.setExpanded(false);
        }

        super.render(context);

        if (this.isUnlocked() && this.menuAction != null)
        {
            this.updateMenuArea();

            boolean hovered = this.menuArea.isInside(context);
            if (hovered)
            {
                RowStyle.hover(context.batcher, this.menuArea.x, this.menuArea.y, this.menuArea.w, this.menuArea.h, 0);
            }

            /* Crisp 3-line hamburger icon aligned next to the fold arrow */
            int lineX1 = this.menuArea.x + 2;
            int lineX2 = this.menuArea.ex() - 2;
            int centerY = this.menuArea.my();
            int barColor = hovered ? Colors.WHITE : 0xD0FFFFFF;

            context.batcher.box(lineX1, centerY - 3, lineX2, centerY - 2, barColor);
            context.batcher.box(lineX1, centerY, lineX2, centerY + 1, barColor);
            context.batcher.box(lineX1, centerY + 3, lineX2, centerY + 4, barColor);
        }
        else if (!this.isUnlocked())
        {
            this.area.render(context.batcher, Colors.A50);
            context.batcher.outlinedIcon(Icons.LOCKED, this.area.ex() - 18, this.area.my(), 0.5F, 0.5F);
        }
    }
}
