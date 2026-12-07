package com.bbsvfx.client.ui;

import com.bbsvfx.client.render.VfxUIPreviewRenderer;
import com.bbsvfx.vfx.loader.VfxAssetManager;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlayPanel;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.ui.utils.UIConstants;
import mchorse.bbs_mod.utils.colors.Colors;

import java.util.List;

/**
 * Trash manager overlay for VFX deleted from previews.
 * VFX in Trash are hidden from the active catalog without touching files in the {@code vfx}
 * assets folder until the user permanently deletes them here (or restores them back).
 */
public class UIVfxTrashOverlay extends UIOverlayPanel
{
    private final Runnable onChanged;
    private final UIScrollView listView;
    private final UIElement headerBar;

    public UIVfxTrashOverlay(Runnable onChanged)
    {
        super(IKey.constant("VFX Trash"));
        this.onChanged = onChanged;

        UIButton restoreAll = new UIButton(IKey.constant("Restore All"), (b) ->
        {
            VfxAssetManager.restoreAllFromTrash();
            VfxUIPreviewRenderer.clearCache();
            this.rebuild();
            if (this.onChanged != null) this.onChanged.run();
        });
        UIButton emptyTrash = new UIButton(IKey.constant("Empty Trash"), (b) ->
        {
            VfxAssetManager.emptyTrashPermanently();
            VfxUIPreviewRenderer.clearCache();
            this.rebuild();
            if (this.onChanged != null) this.onChanged.run();
        });
        restoreAll.h(18);
        emptyTrash.color(0xFF702222);
        emptyTrash.h(18);

        this.headerBar = UI.row(6, 6, 22, restoreAll, emptyTrash);
        this.headerBar.relative(this.content).w(1F).h(28);

        this.listView = UI.scrollView(UIConstants.MARGIN, 8);
        this.listView.scroll.cancelScrolling();
        this.listView.relative(this.content).y(30).w(1F).h(1F, -30);

        this.content.add(this.headerBar, this.listView);
        this.rebuild();
    }

    private void rebuild()
    {
        double savedScroll = this.listView.scroll.getScroll();
        this.listView.removeAll();

        List<VfxAssetManager.TrashEntry> entries = VfxAssetManager.getTrashEntries();
        this.title.label = IKey.constant("VFX Trash (" + entries.size() + ")");

        if (entries.isEmpty())
        {
            UIElement msg = UI.label(IKey.constant("Trash is empty. Deleted VFX stay safely here until restored or deleted permanently."), 20)
                .labelAnchor(0.5F, 0.5F);
            this.listView.add(msg);
            this.listView.resize();
            return;
        }

        for (VfxAssetManager.TrashEntry entry : entries)
        {
            String kind = entry.customOnly() ? "Custom" : "Asset";
            String labelText = entry.displayName() + "  [" + entry.category() + " | " + kind + "]";
            var label = UI.label(IKey.constant(labelText), 18).labelAnchor(0F, 0.5F);
            label.color(Colors.WHITE, true);

            UIButton restoreBtn = new UIButton(IKey.constant("Restore"), (b) ->
            {
                VfxAssetManager.restoreFromTrash(entry.id());
                VfxUIPreviewRenderer.invalidate(entry.id());
                this.rebuild();
                if (this.onChanged != null) this.onChanged.run();
            });
            restoreBtn.color(0xFF1F5D4A);
            restoreBtn.w(58).h(18);

            UIButton deleteBtn = new UIButton(IKey.constant("Delete Forever"), (b) ->
            {
                VfxAssetManager.deleteFromTrashPermanently(entry.id());
                VfxUIPreviewRenderer.invalidate(entry.id());
                this.rebuild();
                if (this.onChanged != null) this.onChanged.run();
            });
            deleteBtn.color(0xFF702222);
            deleteBtn.w(94).h(18);

            UIElement row = UI.row(4, 2, 22, label, restoreBtn, deleteBtn);
            this.listView.add(row);
        }

        this.listView.resize();
        this.listView.resize();
        this.listView.scroll.setScroll(savedScroll);
    }
}
