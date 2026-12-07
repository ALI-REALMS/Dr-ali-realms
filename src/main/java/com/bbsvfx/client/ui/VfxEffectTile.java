package com.bbsvfx.client.ui;

import com.bbsvfx.client.render.VfxUIPreviewRenderer;
import com.bbsvfx.vfx.VfxEffectMeta;
import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.utils.FontRenderer;
import mchorse.bbs_mod.ui.framework.elements.utils.RowStyle;
import mchorse.bbs_mod.ui.utils.Area;
import mchorse.bbs_mod.utils.colors.Colors;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Clickable & draggable 3D effect preview card inside Choose Effects.
 * Clicking selects the effect; dragging in Grid mode orbits the 3D Grid + Replay + VFX view
 * and smoothly springs back to the resting angle when released.
 */
public class VfxEffectTile extends UIElement
{
    public static final int GRID_LABEL_HEIGHT = 13;
    public static final int LIST_ROW_HEIGHT = 26;
    private static final float DRAG_THRESHOLD_SQ = 16F;

    private final VfxEffectMeta meta;
    private boolean selected;
    private final boolean listMode;
    private final Supplier<Form> replayFormSupplier;
    private final BooleanSupplier showReplaySupplier;
    private final BooleanSupplier showGridSupplier;
    private final BooleanSupplier animateSupplier;
    private final Runnable onSelect;
    private Consumer<UIContext> onRightClick;

    private boolean pressCandidate;
    private boolean orbiting;
    private float pressStartX;
    private float pressStartY;
    private float lastMouseX;
    private float lastMouseY;

    public VfxEffectTile(
        VfxEffectMeta meta,
        boolean selected,
        boolean listMode,
        Supplier<Form> replayFormSupplier,
        BooleanSupplier showReplaySupplier,
        BooleanSupplier showGridSupplier,
        BooleanSupplier animateSupplier,
        Runnable onSelect
    )
    {
        this.meta = meta;
        this.selected = selected;
        this.listMode = listMode;
        this.replayFormSupplier = replayFormSupplier;
        this.showReplaySupplier = showReplaySupplier;
        this.showGridSupplier = showGridSupplier;
        this.animateSupplier = animateSupplier;
        this.onSelect = onSelect;

        int emitterCount = meta.emitters() != null ? meta.emitters().size() : 0;
        String baseTip = meta.displayName() + " (" + emitterCount + (emitterCount == 1 ? " emitter)" : " emitters)");
        String tip = listMode ? baseTip : baseTip + " - Drag to rotate 3D";
        this.tooltip(() -> this.orbiting ? "" : tip);
    }

    public VfxEffectMeta getMeta()
    {
        return this.meta;
    }

    public void setSelected(boolean selected)
    {
        this.selected = selected;
    }

    public VfxEffectTile onRightClick(Consumer<UIContext> onRightClick)
    {
        this.onRightClick = onRightClick;
        return this;
    }

    @Override
    public boolean subMouseClicked(UIContext context)
    {
        if (context.mouseButton == 1 && this.area.isInside(context) && this.onRightClick != null)
        {
            this.onRightClick.accept(context);
            return true;
        }
        if (context.mouseButton == 0 && this.area.isInside(context))
        {
            this.pressCandidate = true;
            this.orbiting = false;
            this.pressStartX = this.lastMouseX = context.mouseX;
            this.pressStartY = this.lastMouseY = context.mouseY;

            return true;
        }

        return super.subMouseClicked(context);
    }

    @Override
    public boolean subMouseReleased(UIContext context)
    {
        if (context.mouseButton == 0 && (this.pressCandidate || this.orbiting))
        {
            if (this.orbiting)
            {
                VfxUIPreviewRenderer.endDrag(this.meta.id());
            }
            else if (this.pressCandidate && this.area.isInside(context) && this.onSelect != null)
            {
                this.onSelect.run();
            }

            this.orbiting = false;
            this.pressCandidate = false;

            return true;
        }

        return super.subMouseReleased(context);
    }

    private void updateDragState(UIContext context)
    {
        if (!this.pressCandidate && !this.orbiting)
        {
            return;
        }

        long window = MinecraftClient.getInstance().getWindow().getHandle();
        boolean leftDown = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;

        if (!leftDown)
        {
            if (this.orbiting)
            {
                VfxUIPreviewRenderer.endDrag(this.meta.id());
            }
            else if (this.pressCandidate && this.area.isInside(context) && this.onSelect != null)
            {
                this.onSelect.run();
            }

            this.orbiting = false;
            this.pressCandidate = false;
            return;
        }

        if (!this.listMode)
        {
            float dx = context.mouseX - this.lastMouseX;
            float dy = context.mouseY - this.lastMouseY;
            float totalDx = context.mouseX - this.pressStartX;
            float totalDy = context.mouseY - this.pressStartY;

            if (!this.orbiting && (totalDx * totalDx + totalDy * totalDy) > DRAG_THRESHOLD_SQ)
            {
                this.orbiting = true;
                this.pressCandidate = false;
                VfxUIPreviewRenderer.beginDrag(this.meta.id());
            }

            if (this.orbiting && (dx != 0F || dy != 0F))
            {
                VfxUIPreviewRenderer.dragBy(this.meta.id(), dx, dy);
            }
        }

        this.lastMouseX = context.mouseX;
        this.lastMouseY = context.mouseY;
    }

    @Override
    public void render(UIContext context)
    {
        this.updateDragState(context);

        if (this.area.w <= 2 || this.area.h <= 2)
        {
            return;
        }

        Area viewport = context.getViewport();
        if (viewport != null && (this.area.ex() <= viewport.x || this.area.x >= viewport.ex() || this.area.ey() <= viewport.y || this.area.y >= viewport.ey()))
        {
            return;
        }

        boolean hover = this.area.isInside(context);
        Form replayForm = this.replayFormSupplier != null ? this.replayFormSupplier.get() : null;
        boolean showReplay = this.showReplaySupplier == null || this.showReplaySupplier.getAsBoolean();
        boolean showGrid = this.showGridSupplier == null || this.showGridSupplier.getAsBoolean();
        boolean animate = this.animateSupplier == null || this.animateSupplier.getAsBoolean();

        if (this.listMode)
        {
            this.renderListTile(context, hover, replayForm, showReplay, animate);
        }
        else
        {
            this.renderGridTile(context, hover, replayForm, showReplay, showGrid, animate);
        }

        super.render(context);
    }

    private void renderGridTile(UIContext context, boolean hover, Form replayForm, boolean showReplay, boolean showGrid, boolean animate)
    {
        int boxSize = Math.max(12, Math.min(this.area.w, this.area.h - GRID_LABEL_HEIGHT));
        int boxX = this.area.x + (this.area.w - boxSize) / 2;
        int boxY = this.area.y;
        int boxEx = boxX + boxSize;
        int boxEy = boxY + boxSize;

        int bgColor = this.selected ? 0xFF171E2E : ((hover || this.orbiting) ? 0xFF181B24 : 0xFF111319);
        context.batcher.box(boxX, boxY, boxEx, boxEy, bgColor);

        VfxUIPreviewRenderer.renderBoxPreview(
            context,
            this.meta.id(),
            replayForm,
            boxX + 1, boxY + 1, boxEx - 1, boxEy - 1,
            showReplay,
            showGrid,
            animate,
            hover || this.orbiting || this.selected
        );

        int borderColor = this.orbiting
            ? (Colors.A100 | Colors.CYAN)
            : (this.selected ? (Colors.A100 | Colors.ACTIVE) : (hover ? 0xB8FFFFFF : 0x48FFFFFF));

        context.batcher.outline(boxX, boxY, boxEx, boxEy, borderColor);
        if (this.selected || this.orbiting)
        {
            context.batcher.outline(boxX + 1, boxY + 1, boxEx - 1, boxEy - 1, 0x80FFFFFF);
        }

        FontRenderer font = context.batcher.getFont();
        if (hover || this.orbiting)
        {
            context.batcher.textShadow("3D", boxX + 3, boxY + 3, this.orbiting ? (Colors.A100 | Colors.CYAN) : 0xB0FFFFFF);
        }

        String label = font.limitToWidth(this.meta.displayName(), Math.max(16, this.area.w));
        int textW = font.getWidth(label);
        int textX = this.area.x + (this.area.w - textW) / 2;
        int textY = boxEy + 3;
        int textColor = this.selected ? (Colors.A100 | Colors.WHITE) : (hover ? Colors.WHITE : 0xFFD0D5E0);

        context.batcher.textShadow(label, textX, textY, textColor);
    }

    private void renderListTile(UIContext context, boolean hover, Form replayForm, boolean showReplay, boolean animate)
    {
        int h = this.area.h;
        RowStyle.row(context.batcher, this.area.x, this.area.y, this.area.w, h, 0, false, hover, this.selected);

        int thumbSize = Math.max(14, h - 4);
        int thumbX = this.area.x + 3;
        int thumbY = this.area.y + (h - thumbSize) / 2;

        context.batcher.box(thumbX, thumbY, thumbX + thumbSize, thumbY + thumbSize, 0xFF121318);
        VfxUIPreviewRenderer.renderBoxPreview(
            context,
            this.meta.id(),
            replayForm,
            thumbX + 1, thumbY + 1, thumbX + thumbSize - 1, thumbY + thumbSize - 1,
            showReplay,
            false,
            animate,
            hover || this.selected
        );
        context.batcher.outline(thumbX, thumbY, thumbX + thumbSize, thumbY + thumbSize, this.selected ? (Colors.A100 | Colors.ACTIVE) : 0x55FFFFFF);

        FontRenderer font = context.batcher.getFont();
        int textX = thumbX + thumbSize + 6;
        int count = this.meta.emitters() != null ? this.meta.emitters().size() : 0;
        String countText = String.valueOf(count);
        int countW = font.getWidth(countText);

        int maxW = Math.max(16, (this.area.ex() - countW - 8) - textX);
        String label = font.limitToWidth(this.meta.displayName(), maxW);
        int textY = this.area.y + (h - font.getHeight()) / 2;

        context.batcher.textShadow(label, textX, textY, RowStyle.textColor(hover || this.selected));
        context.batcher.textShadow(countText, this.area.ex() - countW - 4, textY, Colors.GRAY);
    }
}
