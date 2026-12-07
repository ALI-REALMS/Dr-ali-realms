package com.bbsvfx.client.ui;

import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.utils.FontRenderer;
import mchorse.bbs_mod.ui.framework.elements.utils.RowStyle;
import mchorse.bbs_mod.ui.utils.Area;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.utils.colors.Colors;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Collapsible category group inside Choose Effects featuring a clean category header
 * with horizontal divider line and either a responsive N-column grid of square preview boxes
 * or a compact vertical list of rows.
 */
public class VfxCategoryGroup extends UIElement
{
    private static final int HEADER_HEIGHT = 16;
    private static final int GRID_GAP = 6;
    private static final int LIST_GAP = 2;
    private static final int BODY_TOP_PAD = 4;
    private static final int BODY_BOTTOM_PAD = 4;

    private final String categoryName;
    private final boolean listMode;
    private final int columns;
    private final Map<String, Boolean> foldsMap;
    private final List<VfxEffectTile> tiles = new ArrayList<>();
    private final Area headerArea = new Area();

    private boolean expanded;

    public VfxCategoryGroup(String categoryName, boolean listMode, int columns, Map<String, Boolean> foldsMap, boolean defaultExpanded)
    {
        this.categoryName = categoryName;
        this.listMode = listMode;
        this.columns = Math.max(1, Math.min(8, columns));
        this.foldsMap = foldsMap;
        this.expanded = foldsMap != null ? foldsMap.getOrDefault(categoryName, defaultExpanded) : defaultExpanded;
    }

    public void addTile(VfxEffectTile tile)
    {
        this.tiles.add(tile);

        if (this.expanded)
        {
            this.add(tile);
        }
    }

    public void syncHeight()
    {
        int width = this.area.w > 0
            ? this.area.w
            : (this.getParent() != null && this.getParent().area.w > 0 ? this.getParent().area.w : 180);
        int totalHeight = HEADER_HEIGHT;

        if (this.expanded && !this.tiles.isEmpty())
        {
            if (this.listMode)
            {
                totalHeight += BODY_TOP_PAD
                    + this.tiles.size() * VfxEffectTile.LIST_ROW_HEIGHT
                    + Math.max(0, this.tiles.size() - 1) * LIST_GAP
                    + BODY_BOTTOM_PAD;
            }
            else
            {
                int cellW = this.computeCellWidth(width);
                int cellH = cellW + VfxEffectTile.GRID_LABEL_HEIGHT;
                int rows = (this.tiles.size() + this.columns - 1) / this.columns;

                totalHeight += BODY_TOP_PAD
                    + rows * cellH
                    + Math.max(0, rows - 1) * GRID_GAP
                    + BODY_BOTTOM_PAD;
            }
        }

        this.h(totalHeight);
    }

    private int computeCellWidth(int containerWidth)
    {
        int totalGap = GRID_GAP * Math.max(0, this.columns - 1);

        return Math.max(32, (containerWidth - totalGap) / this.columns);
    }

    @Override
    public void resize()
    {
        this.syncHeight();
        super.resize();

        if (!this.expanded || this.tiles.isEmpty())
        {
            return;
        }

        int w = Math.max(40, this.area.w);
        int startX = this.area.x;
        int startY = this.area.y + HEADER_HEIGHT + BODY_TOP_PAD;

        if (this.listMode)
        {
            int curY = startY;

            for (VfxEffectTile tile : this.tiles)
            {
                tile.area.set(startX, curY, w, VfxEffectTile.LIST_ROW_HEIGHT);
                curY += VfxEffectTile.LIST_ROW_HEIGHT + LIST_GAP;
            }
        }
        else
        {
            int cellW = this.computeCellWidth(w);
            int cellH = cellW + VfxEffectTile.GRID_LABEL_HEIGHT;
            int totalRowW = this.columns * cellW + (this.columns - 1) * GRID_GAP;
            int rowStartX = startX + Math.max(0, (w - totalRowW) / 2);

            for (int i = 0; i < this.tiles.size(); i++)
            {
                int col = i % this.columns;
                int row = i / this.columns;
                int tx = rowStartX + col * (cellW + GRID_GAP);
                int ty = startY + row * (cellH + GRID_GAP);

                this.tiles.get(i).area.set(tx, ty, cellW, cellH);
            }
        }
    }

    public void toggle()
    {
        this.expanded = !this.expanded;

        if (this.foldsMap != null)
        {
            this.foldsMap.put(this.categoryName, this.expanded);
        }

        this.removeAll();
        if (this.expanded)
        {
            for (VfxEffectTile tile : this.tiles)
            {
                this.add(tile);
            }
        }

        this.syncHeight();

        UIScrollView sv = this.getParent(UIScrollView.class);
        if (sv != null)
        {
            double savedScroll = sv.scroll.getScroll();
            sv.resize();
            sv.resize();
            sv.scroll.setScroll(savedScroll);
        }
        else
        {
            UIElement ancestor = this.getParent();
            while (ancestor != null && ancestor.getParent() != null && ancestor.resizer() != null)
            {
                ancestor = ancestor.getParent();
            }
            if (ancestor != null)
            {
                ancestor.resize();
            }
        }
    }

    @Override
    public boolean subMouseClicked(UIContext context)
    {
        this.headerArea.set(this.area.x, this.area.y, this.area.w, HEADER_HEIGHT);

        if (context.mouseButton == 0 && this.headerArea.isInside(context))
        {
            this.toggle();

            return true;
        }

        return super.subMouseClicked(context);
    }

    @Override
    public void render(UIContext context)
    {
        this.headerArea.set(this.area.x, this.area.y, this.area.w, HEADER_HEIGHT);

        boolean hover = this.headerArea.isInside(context);
        if (hover)
        {
            RowStyle.hover(context.batcher, this.headerArea.x, this.headerArea.y, this.headerArea.w, this.headerArea.h, 0);
        }

        FontRenderer font = context.batcher.getFont();
        int cy = this.headerArea.y + HEADER_HEIGHT / 2;

        MatrixStack matrices = context.batcher.getContext().getMatrices();
        matrices.push();
        matrices.translate(this.area.x + 5, cy, 0F);
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(this.expanded ? 90F : 0F), 0F, 0F, 0F);
        context.batcher.icon(Icons.ARROW_SMALL, hover ? Colors.WHITE : 0xD0FFFFFF, 0, 0, 0.5F, 0.5F);
        matrices.pop();

        int titleX = this.area.x + 12;
        String title = font.limitToWidth(this.categoryName, Math.max(24, this.area.w - 30));
        int titleW = font.getWidth(title);
        int textY = this.area.y + (HEADER_HEIGHT - font.getHeight()) / 2;

        context.batcher.textShadow(title, titleX, textY, hover ? Colors.WHITE : 0xFFE0E5F0);

        /* Clean horizontal separator line beside the category title */
        int lineX1 = titleX + titleW + 6;
        int lineX2 = this.area.ex() - 2;
        if (lineX2 > lineX1 + 6)
        {
            context.batcher.box(lineX1, cy, lineX2, cy + 1, 0x45FFFFFF);
        }

        super.render(context);
    }
}
