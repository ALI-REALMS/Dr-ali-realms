package com.bbsvfx.mixin.client;

import com.bbsvfx.client.compat.VfxCompat;
import com.bbsvfx.vfx.IVfxFilmAccess;
import com.bbsvfx.vfx.VfxClipFactory;
import com.bbsvfx.vfx.VfxIcons;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.dashboard.panels.UIDataDashboardPanel;
import mchorse.bbs_mod.ui.film.UIClips;
import mchorse.bbs_mod.ui.film.UIClipsPanel;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIIcon;
import mchorse.bbs_mod.ui.framework.elements.layout.UIDockLayout;
import mchorse.bbs_mod.ui.framework.elements.utils.ScrollMemory;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Adds the VFX Editor tab (button right next to Replay Editor + VFX Clips Timeline)
 * into BBS's {@link UIFilmPanel}.
 */
@Mixin(value = UIFilmPanel.class, remap = false)
public abstract class UIFilmPanelMixin extends UIDataDashboardPanel<Film>
{
    @Unique
    private static final String BBSVFX_PANEL_MAIN_ID = "main";

    @Unique
    private static final String BBSVFX_PANEL_EDIT_AREA_ID = "editArea";

    @Shadow
    public UIElement main;

    @Shadow
    public UIElement editArea;

    @Shadow
    public UIDockLayout dock;

    @Shadow
    private List<UIElement> panels;

    @Shadow
    private UIElement selectedMainEditorPanel;

    @Shadow
    private double timelineXMin;

    @Shadow
    private double timelineXMax;

    @Shadow
    public abstract void showPanel(UIElement element);

    @Shadow
    protected abstract void restoreClipsScroll(UIClips clips, double scroll);

    @Shadow
    protected abstract boolean isCursorOverClipsTimeline(UIClipsPanel panel, UIContext context);

    @Unique
    private UIClipsPanel bbsvfx$vfxEditor;

    @Unique
    private UIIcon bbsvfx$openVfxEditor;

    @Unique
    private final ScrollMemory<String> bbsvfx$vfxScrolls = new ScrollMemory<>();

    public UIFilmPanelMixin(UIDashboard dashboard)
    {
        super(dashboard);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void bbsvfx$init(UIDashboard dashboard, CallbackInfo ci)
    {
        UIFilmPanel self = (UIFilmPanel) (Object) this;

        this.bbsvfx$vfxEditor = VfxCompat.createClipsPanel(self, VfxClipFactory.getClipsFactory());
        this.bbsvfx$vfxEditor.target(this.editArea);
        this.bbsvfx$vfxEditor.full(this.main).setVisible(false);
        this.bbsvfx$vfxEditor.setTimelineVisible(false);
        this.bbsvfx$vfxEditor.setPropertiesVisible(false);
        this.bbsvfx$vfxEditor.setUndoId("vfx_editor");

        this.bbsvfx$openVfxEditor = new UIIcon(VfxIcons.VFX_EDITOR, (b) -> this.showPanel(this.bbsvfx$vfxEditor));
        this.bbsvfx$openVfxEditor.tooltip(L10n.lang("bbsvfx.ui.film.open_vfx_editor"));

        /* Appending via actions().editor(...) inserts right after openReplayEditor in the editors group. */
        this.actions().editor(this.bbsvfx$openVfxEditor, this.bbsvfx$vfxEditor::isVisible);

        this.main.add(this.bbsvfx$vfxEditor);
        this.panels.add(this.bbsvfx$vfxEditor);
    }

    @Inject(method = "updateMainEditorVisibility", at = @At("TAIL"))
    private void bbsvfx$updateMainEditorVisibility(boolean hasFilm, CallbackInfo ci)
    {
        if (this.bbsvfx$vfxEditor == null)
        {
            return;
        }

        boolean mainActive = this.dock.isPanelActive(BBSVFX_PANEL_MAIN_ID);
        boolean editAreaActive = this.dock.isPanelActive(BBSVFX_PANEL_EDIT_AREA_ID);
        boolean visible = hasFilm && (mainActive || editAreaActive);
        boolean vfxVisible = visible && this.selectedMainEditorPanel == this.bbsvfx$vfxEditor;

        this.bbsvfx$vfxEditor.setVisible(vfxVisible);
        this.bbsvfx$vfxEditor.setTimelineVisible(mainActive && vfxVisible);
        this.bbsvfx$vfxEditor.setPropertiesVisible(editAreaActive && vfxVisible);

        if (vfxVisible)
        {
            UIFilmPanel self = (UIFilmPanel) (Object) this;
            self.cameraEditor.setPropertiesVisible(false);
            self.replayEditor.setPropertiesVisible(false);
            self.actionEditor.setPropertiesVisible(false);
        }
    }

    @Inject(method = "fillData(Lmchorse/bbs_mod/film/Film;)V", at = @At("TAIL"))
    private void bbsvfx$fillData(Film data, CallbackInfo ci)
    {
        if (this.bbsvfx$vfxEditor == null)
        {
            return;
        }

        this.bbsvfx$openVfxEditor.setEnabled(data != null);
        this.bbsvfx$vfxEditor.setClips(data instanceof IVfxFilmAccess access ? access.bbsvfx$getVfxClips() : null);
        this.bbsvfx$vfxEditor.pickClip(null);
    }

    @Inject(method = "showPanel(Lmchorse/bbs_mod/ui/framework/elements/UIElement;)V", at = @At("HEAD"))
    private void bbsvfx$showPanel(UIElement element, CallbackInfo ci)
    {
        if (this.bbsvfx$vfxEditor != null)
        {
            this.bbsvfx$vfxEditor.clips.embedView(null);
        }
    }

    @Inject(method = "captureTimelineViewport", at = @At("TAIL"))
    private void bbsvfx$captureTimelineViewport(UIElement panel, CallbackInfo ci)
    {
        if (panel == this.bbsvfx$vfxEditor && this.bbsvfx$vfxEditor != null)
        {
            this.timelineXMin = this.bbsvfx$vfxEditor.clips.getXAxis().getMinValue();
            this.timelineXMax = this.bbsvfx$vfxEditor.clips.getXAxis().getMaxValue();
        }
    }

    @Inject(method = "applyTimelineViewport", at = @At("TAIL"))
    private void bbsvfx$applyTimelineViewport(UIElement panel, CallbackInfo ci)
    {
        if (Double.isNaN(this.timelineXMin) || Double.isNaN(this.timelineXMax) || this.timelineXMin >= this.timelineXMax)
        {
            return;
        }

        if (panel == this.bbsvfx$vfxEditor && this.bbsvfx$vfxEditor != null)
        {
            this.bbsvfx$vfxEditor.clips.getXAxis().view(this.timelineXMin, this.timelineXMax);
        }
    }

    @Inject(method = "captureTimelineScroll", at = @At("TAIL"))
    private void bbsvfx$captureTimelineScroll(CallbackInfo ci)
    {
        if (this.bbsvfx$vfxEditor == null || this.data == null || this.data.getId() == null)
        {
            return;
        }

        this.bbsvfx$vfxScrolls.save(this.data.getId(), this.bbsvfx$vfxEditor.clips.vertical.getScroll());
    }

    @Inject(method = "restoreTimelineScroll", at = @At("TAIL"))
    private void bbsvfx$restoreTimelineScroll(CallbackInfo ci)
    {
        if (this.bbsvfx$vfxEditor == null || this.data == null || this.data.getId() == null)
        {
            return;
        }

        String id = this.data.getId();

        if (this.bbsvfx$vfxScrolls.has(id))
        {
            this.restoreClipsScroll(this.bbsvfx$vfxEditor.clips, this.bbsvfx$vfxScrolls.get(id));
        }
    }

    @Inject(method = "isCursorOverTimeline", at = @At("RETURN"), cancellable = true)
    private void bbsvfx$isCursorOverTimeline(UIContext context, CallbackInfoReturnable<Boolean> cir)
    {
        if (!cir.getReturnValue() && this.isCursorOverClipsTimeline(this.bbsvfx$vfxEditor, context))
        {
            cir.setReturnValue(true);
        }
    }
}
