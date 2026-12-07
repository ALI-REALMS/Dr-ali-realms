package com.bbsvfx.client.ui;

import com.bbsvfx.client.render.VfxUIPreviewRenderer;
import com.bbsvfx.vfx.VfxCatalog;
import com.bbsvfx.vfx.VfxEffectMeta;
import com.bbsvfx.vfx.VfxIcons;
import com.bbsvfx.vfx.loader.VfxAssetManager;
import com.bbsvfx.vfx.loader.VfxJsonCodec;
import com.bbsvfx.vfx.loader.VfxUndoHistory;
import com.bbsvfx.vfx.model.VfxEffectDef;
import com.bbsvfx.vfx.model.VfxEmitterDef;
import com.bbsvfx.vfx.model.VfxMaterialDef;
import com.bbsvfx.vfx.sim.VfxEffectInstance;
import com.bbsvfx.vfx.sim.VfxEmitterInstance;
import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.forms.forms.ModelForm;
import mchorse.bbs_mod.graphics.window.Window;
import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.ui.EditorLayoutNode;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.dashboard.panels.UIDashboardPanel;
import mchorse.bbs_mod.ui.dashboard.panels.bar.UIPanelTopBar;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIIcon;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.layout.ILayoutSource;
import mchorse.bbs_mod.ui.framework.elements.layout.UIDockLayout;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.framework.elements.utils.FontRenderer;
import mchorse.bbs_mod.ui.framework.elements.utils.UIRenderable;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.ui.utils.UIConstants;
import mchorse.bbs_mod.ui.utils.UIFileDialogs;
import mchorse.bbs_mod.ui.utils.UIUtils;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.utils.MathUtils;
import mchorse.bbs_mod.utils.colors.Colors;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Full-screen dockable VFX Editor panel inside BBS's Dashboard (parallel to BBS's Particles Editor),
 * allowing browsing all VFX in the {@code vfx} folder with live 3D previews and editing every
 * emitter, curve, gradient, motion module, mesh, and shader parameter live.
 */
public class UIVfxEditorPanel extends UIDashboardPanel
{
    public final UIPanelTopBar topBar;
    public final UIElement workspace;
    public final UIElement browserView;
    public final UIDockLayout dock;

    public final UIScrollView emittersView;
    public final UIScrollView motionView;
    public final UIScrollView particlesView;
    public final UIScrollView shadersView;
    public final VfxPreviewViewport previewViewport;

    private final UITextbox browserSearch;
    private final UIScrollView browserScroll;
    private final Map<String, Boolean> browserFolds = new HashMap<>();

    private EditorLayoutNode layoutRoot;
    private Set<String> hiddenPanels = new LinkedHashSet<>();

    private VfxEffectDef currentDef;
    private VfxEffectInstance previewSim;
    private final VfxUndoHistory undoHistory = new VfxUndoHistory();
    private int selectedEmitterIdx = 0;
    private boolean cursorMoveMode = false;
    private boolean dirty = false;
    private boolean browsing = true;

    private boolean playing = true;
    private boolean soloEmitter = false;
    private boolean showGrid = true;
    private boolean showDummy = false;
    private boolean showElementNodes = true;
    private float playbackSpeed = 1F;
    private UIButton browserTrashBtn;
    private int browserColumns = 6;
    private boolean browserListMode = false;
    private boolean browserShowGrid = true;
    private boolean browserAnimate = true;
    private String statusBanner = "";
    private long statusBannerUntilNs = 0L;

    public UIVfxEditorPanel(UIDashboard dashboard)
    {
        super(dashboard);

        this.topBar = new UIPanelTopBar();
        this.topBar.relative(this).w(1F).h(UIPanelTopBar.HEIGHT);

        this.workspace = new UIElement();
        this.workspace.relative(this).y(UIPanelTopBar.HEIGHT).w(1F).h(1F, -UIPanelTopBar.HEIGHT);

        this.emittersView = createInspectorView();
        this.motionView = createInspectorView();
        this.particlesView = createInspectorView();
        this.shadersView = createInspectorView();
        this.previewViewport = new VfxPreviewViewport(this);

        this.dock = new UIDockLayout();
        this.dock.relative(this.workspace).w(1F).h(1F);
        this.dock.source(this.createLayoutSource())
            .locked(false)
            .frameless("preview")
            .gate(() -> this.currentDef != null && !this.browsing);
        this.dock.addPanel("emitters", this.emittersView, Icons.BUBBLE, IKey.constant("Emitters"));
        this.dock.addPanel("motion", this.motionView, Icons.ALL_DIRECTIONS, IKey.constant("Motion"));
        this.dock.addPanel("particles", this.particlesView, Icons.PARTICLE, IKey.constant("Particles"));
        this.dock.addPanel("shader", this.shadersView, Icons.MATERIAL, IKey.constant("Shaders"));
        this.dock.addPanel("preview", this.previewViewport, Icons.VIDEO_CAMERA, UIKeys.SNOWSTORM_PANELS_PREVIEW);
        this.dock.mount();
        this.workspace.add(this.dock);

        /* Browser view: all VFX in folder with live 3D preview grid */
        this.browserView = new UIElement();
        this.browserView.relative(this.workspace).w(1F).h(1F);

        this.browserSearch = new UITextbox(100, (t) -> this.rebuildBrowser())
            .placeholder(UIKeys.FORMS_LIST_SEARCH);
        UIButton newBtn = new UIButton(IKey.constant("+ New VFX"), (b) -> this.createNewEffect());
        UIButton reloadBtn = new UIButton(IKey.constant("Reload"), (b) ->
        {
            VfxAssetManager.reloadAll();
            VfxUIPreviewRenderer.clearCache();
            this.rebuildBrowser();
            this.flashStatus("Reloaded VFX folder");
        });
        UIButton folderBtn = new UIButton(IKey.constant("Folder"), (b) -> UIUtils.openFolder(VfxAssetManager.getVfxFolder().toFile()));
        this.browserTrashBtn = new UIButton(IKey.constant("Trash"), (b) -> this.openTrashOverlay());
        this.browserTrashBtn.w(68).h(18);
        UIElement menuBtn = new UIElement()
        {
            @Override
            public boolean subMouseClicked(UIContext ctx)
            {
                if (ctx.mouseButton == 0 && this.area.isInside(ctx))
                {
                    UIVfxEditorPanel.this.openBrowserViewMenu(ctx);
                    return true;
                }
                return super.subMouseClicked(ctx);
            }

            @Override
            public void render(UIContext ctx)
            {
                boolean hovered = this.area.isInside(ctx);
                int bg = hovered ? 0xFF282E3E : 0xFF1A1E29;
                ctx.batcher.box(this.area.x, this.area.y, this.area.ex(), this.area.ey(), bg);
                ctx.batcher.outline(this.area.x, this.area.y, this.area.ex(), this.area.ey(), hovered ? Colors.WHITE : 0x45FFFFFF);
                int lx1 = this.area.x + 4;
                int lx2 = this.area.ex() - 4;
                int cy = this.area.my();
                int barColor = hovered ? Colors.WHITE : 0xFFD0D5E0;
                ctx.batcher.box(lx1, cy - 4, lx2, cy - 3, barColor);
                ctx.batcher.box(lx1, cy, lx2, cy + 1, barColor);
                ctx.batcher.box(lx1, cy + 4, lx2, cy + 5, barColor);
                super.render(ctx);
            }
        };
        menuBtn.tooltip(L10n.lang("bbsvfx.ui.clip.view_options"));

        newBtn.w(78).h(18);
        reloadBtn.w(54).h(18);
        folderBtn.w(54).h(18);
        menuBtn.w(20).h(18);

        UIElement browserBar = new UIElement();
        browserBar.relative(this.browserView).x(10).y(8).w(1F, -20).h(22);
        browserBar.row(5).height(20);
        browserBar.add(this.browserSearch, newBtn, reloadBtn, folderBtn, this.browserTrashBtn, menuBtn);

        this.browserScroll = UI.scrollView(UIConstants.MARGIN, 10);
        this.browserScroll.scroll.cancelScrolling();
        this.browserScroll.relative(this.browserView).x(0).y(34).w(1F).h(1F, -34);

        this.browserView.add(new UIRenderable((ctx) ->
            ctx.batcher.box(this.browserView.area.x, this.browserView.area.y, this.browserView.area.ex(), this.browserView.area.ey(), 0xFF0E1016)
        ), browserBar, this.browserScroll);
        this.workspace.add(this.browserView);

        this.setupTopBar();
        this.add(this.topBar, this.workspace);

        this.onAppear(() ->
        {
            if (this.browsing || this.currentDef == null)
            {
                this.rebuildBrowser();
            }
        });
        this.onClose(() ->
        {
            this.previewViewport.dispose();
            this.previewSim = null;
        });
        this.onDisappear(() ->
        {
            if (this.previewSim != null)
            {
                this.previewSim.reset();
            }
        });
    }

    private void setupTopBar()
    {
        this.topBar.add(new UIRenderable((ctx) ->
        {
            FontRenderer font = ctx.batcher.getFont();
            int x = this.topBar.area.x + 10;
            int cy = this.topBar.area.y + (this.topBar.area.h - font.getHeight()) / 2;
            ctx.batcher.scaledIcon(VfxIcons.VFX_EDITOR, Colors.WHITE, x, this.topBar.area.y + 3, 14);
            x += 18;
            String title;
            if (this.browsing || this.currentDef == null)
            {
                title = L10n.lang("bbsvfx.ui.vfx_editor.title").get() + " - Select or Create VFX";
            }
            else
            {
                title = this.currentDef.meta.displayName() + (this.dirty ? " *" : "");
            }
            ctx.batcher.textShadow(title, x, cy, Colors.WHITE);

            if (System.nanoTime() < this.statusBannerUntilNs && !this.statusBanner.isEmpty())
            {
                int sw = font.getWidth(this.statusBanner);
                int rightLimit = this.topBar.actions.area.x - 10;
                if (x + font.getWidth(title) + 12 + sw < rightLimit)
                {
                    ctx.batcher.textShadow(this.statusBanner, rightLimit - sw, cy, Colors.A100 | Colors.CYAN);
                }
            }
        }));

        UIIcon browseIcon = new UIIcon(Icons.SEARCH, (b) ->
        {
            this.setBrowsing(!this.browsing || this.currentDef == null);
        });
        browseIcon.tooltip(L10n.lang("bbsvfx.ui.vfx_editor.browse"));

        UIIcon newIcon = new UIIcon(Icons.ADD, (b) -> this.createNewEffect());
        newIcon.tooltip(IKey.constant("New Blank VFX"));

        UIIcon dupeIcon = new UIIcon(Icons.DUPE, (b) -> this.duplicateCurrentEffect());
        dupeIcon.tooltip(IKey.constant("Duplicate VFX"));

        UIIcon saveIcon = new UIIcon(Icons.SAVED, (b) -> this.saveCurrentEffect());
        saveIcon.tooltip(L10n.lang("bbsvfx.ui.vfx_editor.save"));

        UIIcon undoIcon = new UIIcon(Icons.UNDO, (b) -> this.undo());
        undoIcon.tooltip(() -> "Undo (Ctrl+Z)" + (this.undoHistory.canUndo() ? " [" + this.undoHistory.undoCount() + "]" : ""));

        UIIcon redoIcon = new UIIcon(Icons.REDO, (b) -> this.redo());
        redoIcon.tooltip(() -> "Redo (Ctrl+Y)" + (this.undoHistory.canRedo() ? " [" + this.undoHistory.redoCount() + "]" : ""));

        UIIcon resetOrigIcon = new UIIcon(Icons.REVERSE, (b) -> this.resetOriginalCurrentEffect());
        resetOrigIcon.tooltip(IKey.constant("Reset Edits to Original Prefab"));

        UIIcon trashIcon = new UIIcon(Icons.TRASH, (b) -> this.openTrashOverlay());
        trashIcon.tooltip(() -> "VFX Trash (" + VfxAssetManager.getTrashCount() + ")");

        UIIcon folderIcon = new UIIcon(Icons.FOLDER, (b) -> UIUtils.openFolder(VfxAssetManager.getVfxFolder().toFile()));
        folderIcon.tooltip(IKey.constant("Open VFX Folder"));

        UIIcon reloadIcon = new UIIcon(Icons.REFRESH, (b) ->
        {
            VfxAssetManager.reloadAll();
            VfxUIPreviewRenderer.clearCache();
            if (this.currentDef != null)
            {
                VfxEffectDef reloaded = VfxAssetManager.get(this.currentDef.meta.id());
                if (reloaded != null) this.openEffectDef(reloaded);
            }
            this.rebuildBrowser();
            this.flashStatus("Reloaded VFX packs");
        });
        reloadIcon.tooltip(IKey.constant("Reload VFX Folder"));

        UIIcon lockIcon = new UIIcon(() -> this.dock.isLocked() ? Icons.LOCKED : Icons.UNLOCKED, (b) -> this.dock.toggleLock());
        lockIcon.tooltip(UIKeys.FILM_LAYOUT_LOCK);

        UIIcon resetLayoutIcon = new UIIcon(Icons.LAYOUT, (b) -> this.dock.resetLayout());
        resetLayoutIcon.tooltip(UIKeys.FILM_LAYOUT_RESET);

        this.topBar.actions
            .editor(browseIcon, () -> this.browsing)
            .action(newIcon)
            .action(dupeIcon)
            .action(undoIcon)
            .action(redoIcon)
            .action(saveIcon)
            .action(resetOrigIcon)
            .action(reloadIcon)
            .action(folderIcon)
            .action(trashIcon)
            .layout(lockIcon, this.dock::isLocked)
            .action(resetLayoutIcon);
    }

    private static UIScrollView createInspectorView()
    {
        UIScrollView view = UI.scrollView(4, UIConstants.SCROLL_PADDING);
        view.scroll.cancelScrolling();
        return view;
    }

    private ILayoutSource createLayoutSource()
    {
        return new ILayoutSource()
        {
            @Override
            public EditorLayoutNode getRoot()
            {
                return UIVfxEditorPanel.this.layoutRoot != null ? UIVfxEditorPanel.this.layoutRoot : this.getDefault();
            }

            @Override
            public void setRoot(EditorLayoutNode root)
            {
                UIVfxEditorPanel.this.layoutRoot = root;
            }

            @Override
            public EditorLayoutNode getDefault()
            {
                return new EditorLayoutNode.SplitterNode(
                    false,
                    0.42F,
                    new EditorLayoutNode.StackNode(List.of("emitters", "motion", "particles", "shader"), "emitters"),
                    new EditorLayoutNode.PanelNode("preview")
                );
            }

            @Override
            public Set<String> getHiddenPanels()
            {
                return new LinkedHashSet<>(UIVfxEditorPanel.this.hiddenPanels);
            }

            @Override
            public void setHiddenPanels(Set<String> hidden)
            {
                UIVfxEditorPanel.this.hiddenPanels = hidden == null ? new LinkedHashSet<>() : new LinkedHashSet<>(hidden);
            }
        };
    }

    public void setBrowsing(boolean browsing)
    {
        this.browsing = browsing || this.currentDef == null;
        this.browserView.setVisible(this.browsing);
        if (this.browsing)
        {
            this.rebuildBrowser();
        }
        this.dock.refreshVisibility();
        this.workspace.resize();
    }

    public void openEffect(String effectId)
    {
        VfxEffectDef def = VfxAssetManager.get(effectId);
        if (def != null)
        {
            this.openEffectDef(def);
        }
        else
        {
            this.setBrowsing(true);
        }
    }

    private void openEffectDef(VfxEffectDef source)
    {
        this.currentDef = VfxJsonCodec.deepCopy(source, null, null, null);
        this.selectedEmitterIdx = 0;
        this.dirty = false;
        this.soloEmitter = false;
        this.playing = true;
        this.undoHistory.reset(this.currentDef, 0);
        this.previewSim = new VfxEffectInstance(this.currentDef, 0x3377AA55L ^ this.currentDef.meta.id().hashCode());
        this.previewSim.stepPreview(0.05F);
        this.browsing = false;
        this.browserView.setVisible(false);
        this.rebuildAllTabs();
        this.dock.refreshVisibility();
        this.workspace.resize();
        this.previewViewport.resetCamera();
    }

    private void createNewEffect()
    {
        VfxEffectDef blank = VfxAssetManager.createBlankEffect("Custom VFX");
        VfxAssetManager.saveCustomEffect(blank);
        this.openEffectDef(blank);
        this.flashStatus("Created " + blank.meta.displayName());
    }

    private void duplicateCurrentEffect()
    {
        if (this.currentDef == null)
        {
            this.createNewEffect();
            return;
        }
        String newName = this.currentDef.meta.displayName() + " Copy";
        String slug = newName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]+", "_");
        String newId = "bbsvfx:custom/" + slug;
        int n = 2;
        while (VfxAssetManager.get(newId) != null)
        {
            newId = "bbsvfx:custom/" + slug + "_" + n++;
        }
        VfxEffectDef copy = VfxJsonCodec.deepCopy(this.currentDef, newId, newName, "Custom VFX");
        VfxAssetManager.saveCustomEffect(copy);
        this.openEffectDef(copy);
        this.flashStatus("Duplicated -> " + copy.meta.displayName());
    }

    private void saveCurrentEffect()
    {
        if (this.currentDef == null) return;
        VfxEffectDef rebuilt = new VfxEffectDef(
            VfxEffectDef.buildMeta(
                this.currentDef.meta.id(),
                this.currentDef.meta.displayName(),
                this.currentDef.meta.targetScope(),
                this.currentDef.meta.category(),
                this.currentDef.emitters
            ),
            this.currentDef.emitters
        );
        this.currentDef = rebuilt;
        if (VfxAssetManager.saveCustomEffect(rebuilt))
        {
            this.dirty = false;
            VfxUIPreviewRenderer.invalidate(rebuilt.meta.id());
            this.flashStatus("Saved to config/bbs/vfx/custom");
        }
        else
        {
            this.flashStatus("Save failed - check logs");
        }
    }

    private void resetOriginalCurrentEffect()
    {
        if (this.currentDef == null) return;
        String id = this.currentDef.meta.id();
        if (VfxAssetManager.hasCustomOverride(id) && VfxAssetManager.resetCustomEffect(id))
        {
            VfxUIPreviewRenderer.invalidate(id);
            VfxEffectDef orig = VfxAssetManager.get(id);
            if (orig != null)
            {
                this.openEffectDef(orig);
                this.flashStatus("Reset to original");
                return;
            }
        }
        this.flashStatus("No saved override to reset");
    }

    void selectEmitter(int idx)
    {
        if (this.currentDef == null || this.currentDef.emitters.isEmpty()) return;
        this.selectedEmitterIdx = Math.max(0, Math.min(idx, this.currentDef.emitters.size() - 1));
        this.rebuildAllTabs();
    }

    public int getLiveParticleCount(int emitterIdx)
    {
        if (this.previewSim == null || emitterIdx < 0 || emitterIdx >= this.previewSim.emitters.size())
        {
            return 0;
        }
        return this.previewSim.emitters.get(emitterIdx).particles.size();
    }

    public void renameCurrentEffect(String newDisplayName, String newCategory)
    {
        if (this.currentDef == null || newDisplayName == null || newDisplayName.isBlank()) return;
        String cat = (newCategory != null && !newCategory.isBlank()) ? newCategory : this.currentDef.meta.category();
        this.currentDef = new VfxEffectDef(
            VfxEffectDef.buildMeta(
                this.currentDef.meta.id(),
                newDisplayName.trim(),
                this.currentDef.meta.targetScope(),
                cat,
                this.currentDef.emitters
            ),
            this.currentDef.emitters
        );
        this.dirty = true;
        this.undoHistory.recordEdit(this.currentDef, this.selectedEmitterIdx, System.nanoTime());
    }

    public void undo()
    {
        if (this.currentDef == null) return;
        VfxUndoHistory.RestoreResult res = this.undoHistory.undo(this.currentDef, this.selectedEmitterIdx);
        if (res != null && res.def() != null)
        {
            this.applyRestoredDef(res.def(), res.emitterIndex());
            this.flashStatus("Undid (" + this.undoHistory.undoCount() + " left)");
        }
        else
        {
            this.flashStatus("Nothing to undo");
        }
    }

    public void redo()
    {
        if (this.currentDef == null) return;
        VfxUndoHistory.RestoreResult res = this.undoHistory.redo(this.currentDef, this.selectedEmitterIdx);
        if (res != null && res.def() != null)
        {
            this.applyRestoredDef(res.def(), res.emitterIndex());
            this.flashStatus("Redid (" + this.undoHistory.redoCount() + " left)");
        }
        else
        {
            this.flashStatus("Nothing to redo");
        }
    }

    private void applyRestoredDef(VfxEffectDef restored, int emitterIdx)
    {
        this.currentDef = restored;
        this.selectedEmitterIdx = Math.max(0, Math.min(emitterIdx, restored.emitters.size() - 1));
        this.dirty = true;
        VfxUIPreviewRenderer.invalidate(restored.meta.id());
        this.rebuildPreviewSim();
        this.rebuildAllTabs();
    }

    void addEmitter()
    {
        if (this.currentDef == null) return;
        this.undoHistory.pushBeforeStructuralChange(this.currentDef, this.selectedEmitterIdx, System.nanoTime());
        VfxEmitterDef em = new VfxEmitterDef();
        em.name = "Emitter " + (this.currentDef.emitters.size() + 1);
        em.material = new VfxMaterialDef();
        em.material.textureSource = "bbsvfx:procedural/glow";
        List<VfxEmitterDef> list = new ArrayList<>(this.currentDef.emitters);
        list.add(em);
        this.replaceEmitters(list, list.size() - 1);
    }

    void duplicateSelectedEmitter()
    {
        if (this.currentDef == null || this.currentDef.emitters.isEmpty()) return;
        this.undoHistory.pushBeforeStructuralChange(this.currentDef, this.selectedEmitterIdx, System.nanoTime());
        VfxEffectDef copyHolder = VfxJsonCodec.deepCopy(this.currentDef, null, null, null);
        VfxEmitterDef cloned = copyHolder.emitters.get(this.selectedEmitterIdx);
        cloned.name = cloned.name + " Copy";
        List<VfxEmitterDef> list = new ArrayList<>(this.currentDef.emitters);
        list.add(this.selectedEmitterIdx + 1, cloned);
        this.replaceEmitters(list, this.selectedEmitterIdx + 1);
    }

    void deleteSelectedEmitter()
    {
        if (this.currentDef == null || this.currentDef.emitters.size() <= 1) return;
        this.undoHistory.pushBeforeStructuralChange(this.currentDef, this.selectedEmitterIdx, System.nanoTime());
        List<VfxEmitterDef> list = new ArrayList<>(this.currentDef.emitters);
        list.remove(this.selectedEmitterIdx);
        this.replaceEmitters(list, Math.max(0, this.selectedEmitterIdx - 1));
    }

    private void replaceEmitters(List<VfxEmitterDef> newList, int newIdx)
    {
        this.currentDef = new VfxEffectDef(
            VfxEffectDef.buildMeta(
                this.currentDef.meta.id(),
                this.currentDef.meta.displayName(),
                this.currentDef.meta.targetScope(),
                this.currentDef.meta.category(),
                newList
            ),
            newList
        );
        this.selectedEmitterIdx = newIdx;
        this.dirty = true;
        VfxUIPreviewRenderer.invalidate(this.currentDef.meta.id());
        this.undoHistory.markStructuralCommitted(this.currentDef, this.selectedEmitterIdx);
        this.rebuildPreviewSim();
        this.rebuildAllTabs();
    }

    private void rebuildPreviewSim()
    {
        if (this.currentDef == null) return;
        this.previewSim = new VfxEffectInstance(this.currentDef, 0x3377AA55L ^ this.currentDef.meta.id().hashCode());
        this.previewSim.stepPreview(0.05F);
    }

    public void onModelEdited()
    {
        this.dirty = true;
        if (this.currentDef != null)
        {
            VfxUIPreviewRenderer.invalidate(this.currentDef.meta.id());
            this.undoHistory.recordEdit(this.currentDef, this.selectedEmitterIdx, System.nanoTime());
        }
    }

    public void refreshTitlesOnly()
    {
        this.dirty = true;
        if (this.currentDef != null)
        {
            this.undoHistory.recordEdit(this.currentDef, this.selectedEmitterIdx, System.nanoTime());
        }
    }

    public void rebuildAllTabs()
    {
        if (this.currentDef == null || this.currentDef.emitters.isEmpty()) return;
        VfxEmitterDef em = this.currentDef.emitters.get(Math.max(0, Math.min(this.selectedEmitterIdx, this.currentDef.emitters.size() - 1)));
        UIVfxEditorSections.buildEmittersTab(this.emittersView, this.currentDef, this.selectedEmitterIdx, this);
        UIVfxEditorSections.buildMotionTab(this.motionView, em, this);
        UIVfxEditorSections.buildParticlesTab(this.particlesView, em, this);
        UIVfxEditorSections.buildShadersTab(this.shadersView, em, this);
    }

    private void openBrowserViewMenu(UIContext context)
    {
        if (context == null) return;

        context.replaceContextMenu((menu) ->
        {
            menu.action(
                Icons.GALLERY,
                IKey.constant((!this.browserListMode ? "* " : "") + L10n.lang("bbsvfx.ui.clip.view_grid").get()),
                () ->
                {
                    this.browserListMode = false;
                    this.rebuildBrowser();
                }
            );
            menu.action(
                Icons.LIST,
                IKey.constant((this.browserListMode ? "* " : "") + L10n.lang("bbsvfx.ui.clip.view_list").get()),
                () ->
                {
                    this.browserListMode = true;
                    this.rebuildBrowser();
                }
            );
            for (int c : new int[]{ 2, 3, 4, 5, 6 })
            {
                menu.action(
                    Icons.BLOCK,
                    IKey.constant((this.browserColumns == c ? "* " : "") + c + " Columns"),
                    () ->
                    {
                        this.browserListMode = false;
                        this.browserColumns = c;
                        this.rebuildBrowser();
                    }
                );
            }
            menu.action(
                Icons.SPHERE,
                IKey.constant((this.browserShowGrid ? "[x] " : "[ ] ") + L10n.lang("bbsvfx.ui.clip.toggle_grid_preview").get()),
                () -> this.browserShowGrid = !this.browserShowGrid
            );
            menu.action(
                Icons.PARTICLE,
                IKey.constant((this.browserAnimate ? "[x] " : "[ ] ") + L10n.lang("bbsvfx.ui.clip.toggle_animate_preview").get()),
                () -> this.browserAnimate = !this.browserAnimate
            );
        });
    }

    private void updateBrowserTrashButton()
    {
        if (this.browserTrashBtn == null) return;
        int n = VfxAssetManager.getTrashCount();
        this.browserTrashBtn.label = IKey.constant(n > 0 ? "Trash (" + n + ")" : "Trash");
        this.browserTrashBtn.color(n > 0 ? 0xFF6B2828 : 0);
    }

    private void openTrashOverlay()
    {
        UIContext ctx = this.getContext();
        if (ctx == null) return;
        UIVfxTrashOverlay overlay = new UIVfxTrashOverlay(() ->
        {
            this.updateBrowserTrashButton();
            this.rebuildBrowser();
        });
        UIOverlay.addOverlay(ctx, overlay, 400, 300);
    }

    private void openBrowserTileMenu(VfxEffectMeta meta, UIContext ctx)
    {
        if (ctx == null || meta == null) return;
        ctx.replaceContextMenu((menu) ->
        {
            menu.action(Icons.EDIT, IKey.constant("Edit VFX"), () -> this.openEffect(meta.id()));
            menu.action(Icons.DUPE, IKey.constant("Duplicate"), () ->
            {
                VfxEffectDef copy = VfxAssetManager.duplicateEffect(meta.id());
                if (copy != null)
                {
                    VfxUIPreviewRenderer.invalidate(copy.meta.id());
                    this.rebuildBrowser();
                    this.flashStatus("Duplicated -> " + copy.meta.displayName());
                }
            });
            menu.action(Icons.UPLOAD, IKey.constant("Export VFX Folder"), () ->
            {
                VfxEffectDef toExport = (this.currentDef != null && Objects.equals(this.currentDef.meta.id(), meta.id()))
                    ? this.currentDef
                    : VfxAssetManager.get(meta.id());
                UIFileDialogs.pickFolder(IKey.constant("Select Export Folder"), VfxAssetManager.getVfxFolder().toFile(), (dir) ->
                {
                    if (dir == null || toExport == null) return;
                    Path exported = VfxAssetManager.exportEffectToDirectory(toExport, dir.toPath());
                    if (exported != null)
                    {
                        UIUtils.playClick();
                        this.flashStatus("Exported -> " + exported.getFileName());
                    }
                    else
                    {
                        this.flashStatus("Export failed - check logs");
                    }
                });
            });
            menu.action(Icons.REMOVE, IKey.constant("Delete (Move to Trash)"), () ->
            {
                if (VfxAssetManager.moveToTrash(meta.id()))
                {
                    VfxUIPreviewRenderer.invalidate(meta.id());
                    if (this.currentDef != null && Objects.equals(this.currentDef.meta.id(), meta.id()))
                    {
                        this.currentDef = null;
                        this.previewSim = null;
                        this.setBrowsing(true);
                    }
                    else
                    {
                        this.rebuildBrowser();
                    }
                    this.flashStatus("Moved " + meta.displayName() + " to Trash");
                }
            });
        });
    }

    private void rebuildBrowser()
    {
        this.updateBrowserTrashButton();
        double savedScroll = this.browserScroll.scroll.getScroll();
        this.browserScroll.removeAll();
        String query = this.browserSearch.getText().trim().toLowerCase(Locale.ROOT);
        Map<String, List<VfxEffectMeta>> byCategory = VfxCatalog.getByCategoryForScope(VfxEffectMeta.SCOPE_REPLAY);

        if (byCategory.isEmpty())
        {
            this.browserScroll.add(UI.label(L10n.lang("bbsvfx.ui.clip.no_effects")).marginTop(12));
            this.browserScroll.resize();
            this.browserScroll.resize();
            this.browserScroll.scroll.setScroll(savedScroll);
            return;
        }

        String curId = this.currentDef != null ? this.currentDef.meta.id() : "";
        boolean first = true;
        for (Map.Entry<String, List<VfxEffectMeta>> entry : byCategory.entrySet())
        {
            List<VfxEffectMeta> filtered = entry.getValue().stream()
                .filter(m -> query.isEmpty()
                    || m.displayName().toLowerCase(Locale.ROOT).contains(query)
                    || entry.getKey().toLowerCase(Locale.ROOT).contains(query))
                .toList();
            if (filtered.isEmpty()) continue;

            boolean hasSelected = filtered.stream().anyMatch(m -> Objects.equals(m.id(), curId));
            VfxCategoryGroup group = new VfxCategoryGroup(
                entry.getKey(),
                this.browserListMode,
                this.browserColumns,
                this.browserFolds,
                first || hasSelected || !query.isEmpty()
            );
            first = false;

            for (VfxEffectMeta meta : filtered)
            {
                VfxEffectTile tile = new VfxEffectTile(
                    meta,
                    Objects.equals(meta.id(), curId),
                    this.browserListMode,
                    null,
                    () -> false,
                    () -> this.browserShowGrid,
                    () -> this.browserAnimate,
                    () -> this.openEffect(meta.id())
                ).onRightClick((ctx) -> this.openBrowserTileMenu(meta, ctx));
                group.addTile(tile);
            }
            group.syncHeight();
            this.browserScroll.add(group);
        }
        this.browserScroll.resize();
        this.browserScroll.resize();
        this.browserScroll.scroll.setScroll(savedScroll);
    }

    public void flashStatus(String text)
    {
        this.statusBanner = text;
        this.statusBannerUntilNs = System.nanoTime() + 3_000_000_000L;
    }

    @Override
    public boolean subKeyPressed(UIContext context)
    {
        if (super.subKeyPressed(context))
        {
            return true;
        }
        if (context.isPressed(GLFW.GLFW_KEY_Z) && Window.isCtrlPressed() && !this.browsing)
        {
            if (Window.isShiftPressed()) this.redo();
            else this.undo();
            return true;
        }
        if (context.isPressed(GLFW.GLFW_KEY_Y) && Window.isCtrlPressed() && !this.browsing)
        {
            this.redo();
            return true;
        }
        if (context.isPressed(GLFW.GLFW_KEY_S) && Window.isCtrlPressed())
        {
            this.saveCurrentEffect();
            return true;
        }
        if (context.isPressed(GLFW.GLFW_KEY_SPACE) && !this.browsing && !this.browserSearch.isFocused())
        {
            this.playing = !this.playing;
            return true;
        }
        return false;
    }

    @Override
    public void render(UIContext context)
    {
        this.undoHistory.tick(this.currentDef, this.selectedEmitterIdx, System.nanoTime());
        VfxUIPreviewRenderer.beginPreviewFrame();
        super.render(context);
    }

    /**
     * Interactive 3D orbit/pan/zoom + cursor Element-Group picking/moving preview viewport inside {@link UIVfxEditorPanel}.
     */
    public static class VfxPreviewViewport extends UIElement
    {
        private final UIVfxEditorPanel host;
        private final VfxUIPreviewRenderer.ViewportFbo viewportFbo = new VfxUIPreviewRenderer.ViewportFbo();
        private Form dummyForm;

        private float yawDeg = VfxUIPreviewRenderer.DEFAULT_YAW_DEG;
        private float pitchDeg = VfxUIPreviewRenderer.DEFAULT_PITCH_DEG;
        private float distance = 4.5F;
        private float focusX = 0F;
        private float focusY = 0.75F;
        private float focusZ = 0F;

        private int dragButton = -1;
        private boolean draggingGroup = false;
        private boolean movedDuringPress = false;
        private float pressX;
        private float pressY;
        private float lastX;
        private float lastY;
        private int pressGroupIdx = -1;
        private int hoverGroupIdx = -1;
        private long lastStepNs = 0L;

        private final UIButton playBtn;
        private final UIButton soloBtn;
        private final UIButton modeBtn;
        private final UIButton groupsBtn;
        private final UIButton gridBtn;
        private final UIButton dummyBtn;

        public VfxPreviewViewport(UIVfxEditorPanel host)
        {
            this.host = host;

            UIElement controls = new UIElement();
            controls.relative(this).x(8).y(1F, -28).w(1F, -16).h(22);

            this.playBtn = new UIButton(IKey.constant("Pause"), (b) -> host.playing = !host.playing);
            UIButton stepBtn = new UIButton(IKey.constant("+1f"), (b) ->
            {
                host.playing = false;
                if (host.previewSim != null)
                {
                    int solo = host.soloEmitter ? host.selectedEmitterIdx : -1;
                    host.previewSim.stepWithTransform(
                        0.033F, null, true, 1F, host.playbackSpeed, 1F, 1F,
                        1F, 1F, 1F, 1F, solo, true, false
                    );
                }
            });
            stepBtn.tooltip(IKey.constant("Step +1 frame while paused"));

            UIButton restartBtn = new UIButton(IKey.constant("Restart"), (b) ->
            {
                if (host.previewSim != null)
                {
                    host.previewSim.reset();
                    host.previewSim.stepPreview(0.05F);
                }
                host.rebuildAllTabs();
            });
            this.soloBtn = new UIButton(IKey.constant("Solo"), (b) -> host.soloEmitter = !host.soloEmitter);
            this.modeBtn = new UIButton(IKey.constant("Cursor"), (b) -> host.cursorMoveMode = !host.cursorMoveMode);
            this.modeBtn.tooltip(IKey.constant("Cursor: click any effect element to select its Group | Move Grp: drag to move entire Group"));
            this.groupsBtn = new UIButton(IKey.constant("Groups"), (b) -> host.showElementNodes = !host.showElementNodes);
            this.groupsBtn.tooltip(IKey.constant("Show clickable Group bounds & handles in 3D viewport"));

            UIButton speedBtn = new UIButton(IKey.constant("1x"), (b) ->
            {
                if (host.playbackSpeed < 0.4F) host.playbackSpeed = 0.5F;
                else if (host.playbackSpeed < 0.8F) host.playbackSpeed = 1F;
                else if (host.playbackSpeed < 1.5F) host.playbackSpeed = 2F;
                else host.playbackSpeed = 0.25F;
                b.label = IKey.constant(host.playbackSpeed + "x");
            });
            this.gridBtn = new UIButton(IKey.constant("Grid"), (b) -> host.showGrid = !host.showGrid);
            this.dummyBtn = new UIButton(IKey.constant("Dummy"), (b) ->
            {
                host.showDummy = !host.showDummy;
                if (host.showDummy && this.dummyForm == null)
                {
                    ModelForm mf = new ModelForm();
                    mf.model.set("steve");
                    this.dummyForm = mf;
                }
            });
            UIButton camBtn = new UIButton(IKey.constant("Cam"), (b) -> this.resetCamera());

            this.playBtn.w(44).h(18);
            stepBtn.w(26).h(18);
            restartBtn.w(46).h(18);
            this.soloBtn.w(34).h(18);
            this.modeBtn.w(54).h(18);
            this.groupsBtn.w(46).h(18);
            speedBtn.w(32).h(18);
            this.gridBtn.w(32).h(18);
            this.dummyBtn.w(44).h(18);
            camBtn.w(32).h(18);

            controls.row(3).height(18);
            controls.add(this.playBtn, stepBtn, restartBtn, this.soloBtn, this.modeBtn, this.groupsBtn, speedBtn, this.gridBtn, this.dummyBtn, camBtn);
            this.add(controls);
        }

        private int pickEmitterNodeAt(int mouseX, int mouseY)
        {
            if (this.host.previewSim == null) return -1;
            int solo = this.host.soloEmitter ? this.host.selectedEmitterIdx : -1;
            int bestIdx = -1;
            float bestDist = 12F;
            org.joml.Vector3f pos = new org.joml.Vector3f();
            org.joml.Vector3f scr = new org.joml.Vector3f();

            for (int i = 0; i < this.host.previewSim.emitters.size(); i++)
            {
                if (solo >= 0 && solo != i) continue;
                VfxEmitterInstance em = this.host.previewSim.emitters.get(i);
                em.getEmitterWorldMatrix().getTranslation(pos);
                if (VfxUIPreviewRenderer.projectWorldPoint(
                    this.area.x, this.area.y, this.area.w, this.area.h,
                    this.yawDeg, this.pitchDeg, this.distance,
                    this.focusX, this.focusY, this.focusZ,
                    pos.x, pos.y, pos.z, scr
                ))
                {
                    float dx = mouseX - scr.x;
                    float dy = mouseY - scr.y;
                    float dist = (float) Math.sqrt(dx * dx + dy * dy);
                    if (dist <= bestDist)
                    {
                        bestDist = dist;
                        bestIdx = i;
                    }
                }
            }
            return bestIdx;
        }

        /**
         * Resolves which Element Group (Emitter) the cursor is pointing at — either by hitting
         * any particle belonging to that group or by hitting the group's 3D origin handle.
         */
        private int pickGroupAt(int mouseX, int mouseY)
        {
            if (this.host.previewSim == null) return -1;
            int solo = this.host.soloEmitter ? this.host.selectedEmitterIdx : -1;
            VfxUIPreviewRenderer.PickedParticle pick = VfxUIPreviewRenderer.pickParticleAt(
                this.host.previewSim,
                this.area.x, this.area.y, this.area.w, this.area.h,
                this.yawDeg, this.pitchDeg, this.distance,
                this.focusX, this.focusY, this.focusZ,
                mouseX, mouseY, solo
            );
            if (pick != null)
            {
                return pick.emitterIndex();
            }
            return this.host.showElementNodes ? this.pickEmitterNodeAt(mouseX, mouseY) : -1;
        }

        public void resetCamera()
        {
            this.yawDeg = VfxUIPreviewRenderer.DEFAULT_YAW_DEG;
            this.pitchDeg = VfxUIPreviewRenderer.DEFAULT_PITCH_DEG;
            this.distance = 4.5F;
            this.focusX = 0F;
            this.focusY = 0.75F;
            this.focusZ = 0F;
        }

        public void dispose()
        {
            this.viewportFbo.dispose();
        }

        @Override
        public boolean subMouseClicked(UIContext context)
        {
            if (super.subMouseClicked(context))
            {
                return true;
            }
            if (this.area.isInside(context) && (context.mouseButton == 0 || context.mouseButton == 1 || context.mouseButton == 2))
            {
                this.dragButton = context.mouseButton;
                this.pressX = this.lastX = context.mouseX;
                this.pressY = this.lastY = context.mouseY;
                this.movedDuringPress = false;
                this.draggingGroup = false;
                this.pressGroupIdx = -1;

                if (context.mouseButton == 0)
                {
                    this.pressGroupIdx = this.pickGroupAt(context.mouseX, context.mouseY);
                    int nodeHit = this.host.showElementNodes ? this.pickEmitterNodeAt(context.mouseX, context.mouseY) : -1;

                    if (this.host.cursorMoveMode || Window.isAltPressed() || Window.isCtrlPressed() || nodeHit != -1)
                    {
                        if (this.pressGroupIdx != -1)
                        {
                            if (this.pressGroupIdx != this.host.selectedEmitterIdx)
                            {
                                this.host.selectEmitter(this.pressGroupIdx);
                            }
                            this.draggingGroup = true;
                        }
                        else if (this.host.cursorMoveMode)
                        {
                            this.draggingGroup = true;
                        }
                    }
                }
                return true;
            }
            return false;
        }

        @Override
        public boolean subMouseReleased(UIContext context)
        {
            if (this.dragButton != -1 && context.mouseButton == this.dragButton)
            {
                if (this.dragButton == 0)
                {
                    if (!this.movedDuringPress)
                    {
                        if (this.pressGroupIdx != -1)
                        {
                            this.host.selectEmitter(this.pressGroupIdx);
                            VfxEmitterDef pickedDef = this.host.currentDef.emitters.get(this.pressGroupIdx);
                            this.host.flashStatus("Selected Group E" + (this.pressGroupIdx + 1) + ": " + pickedDef.name);
                        }
                    }
                    else if (this.draggingGroup)
                    {
                        this.host.rebuildAllTabs();
                    }
                }
                this.dragButton = -1;
                this.draggingGroup = false;
                this.pressGroupIdx = -1;
                return true;
            }
            return super.subMouseReleased(context);
        }

        @Override
        public boolean subMouseScrolled(UIContext context)
        {
            if (this.area.isInside(context))
            {
                float factor = context.mouseWheel > 0 ? 0.88F : 1.13F;
                this.distance = MathUtils.clamp(this.distance * factor, 0.8F, 36F);
                return true;
            }
            return super.subMouseScrolled(context);
        }

        @Override
        public void render(UIContext context)
        {
            this.playBtn.label = IKey.constant(this.host.playing ? "Pause" : "Play");
            this.soloBtn.color(this.host.soloEmitter ? 0xFF285578 : 0);
            this.modeBtn.label = IKey.constant(this.host.cursorMoveMode ? "Move Grp" : "Cursor");
            this.modeBtn.color(this.host.cursorMoveMode ? 0xFF1F6652 : 0);
            this.groupsBtn.color(this.host.showElementNodes ? 0xFF2D4158 : 0);
            this.gridBtn.color(this.host.showGrid ? 0xFF2D4158 : 0);
            this.dummyBtn.color(this.host.showDummy ? 0xFF2D4158 : 0);

            long handle = MinecraftClient.getInstance().getWindow().getHandle();
            if (this.dragButton != -1)
            {
                int glfwBtn = this.dragButton == 0 ? GLFW.GLFW_MOUSE_BUTTON_LEFT : (this.dragButton == 1 ? GLFW.GLFW_MOUSE_BUTTON_RIGHT : GLFW.GLFW_MOUSE_BUTTON_MIDDLE);
                if (GLFW.glfwGetMouseButton(handle, glfwBtn) != GLFW.GLFW_PRESS)
                {
                    if (this.dragButton == 0 && this.draggingGroup && this.movedDuringPress)
                    {
                        this.host.rebuildAllTabs();
                    }
                    this.dragButton = -1;
                    this.draggingGroup = false;
                    this.pressGroupIdx = -1;
                }
                else
                {
                    float dx = context.mouseX - this.lastX;
                    float dy = context.mouseY - this.lastY;
                    float totalDx = context.mouseX - this.pressX;
                    float totalDy = context.mouseY - this.pressY;
                    if ((totalDx * totalDx + totalDy * totalDy) > 12F)
                    {
                        this.movedDuringPress = true;
                    }
                    this.lastX = context.mouseX;
                    this.lastY = context.mouseY;

                    if (this.dragButton == 0)
                    {
                        if (this.draggingGroup && this.movedDuringPress)
                        {
                            int targetEmIdx = this.pressGroupIdx >= 0 ? this.pressGroupIdx : this.host.selectedEmitterIdx;
                            if (this.host.previewSim != null && targetEmIdx >= 0 && targetEmIdx < this.host.previewSim.emitters.size())
                            {
                                VfxUIPreviewRenderer.moveEmitterGroupByScreenDelta(
                                    this.host.previewSim.emitters.get(targetEmIdx),
                                    this.area.w, this.area.h,
                                    this.yawDeg, this.pitchDeg, this.distance,
                                    this.focusX, this.focusY, this.focusZ, dx, dy
                                );
                                this.host.onModelEdited();
                            }
                        }
                        else if (!this.draggingGroup)
                        {
                            this.yawDeg += dx * 0.7F;
                            this.pitchDeg = MathUtils.clamp(this.pitchDeg + dy * 0.55F, -85F, 85F);
                        }
                    }
                    else
                    {
                        float panScale = this.distance * 0.0025F;
                        double yawRad = Math.toRadians(this.yawDeg);
                        this.focusX -= (float) (Math.cos(yawRad) * dx * panScale);
                        this.focusZ -= (float) (Math.sin(yawRad) * dx * panScale);
                        this.focusY = MathUtils.clamp(this.focusY + dy * panScale, -10F, 15F);
                    }
                }
            }
            else if (this.area.isInside(context))
            {
                this.hoverGroupIdx = this.pickGroupAt(context.mouseX, context.mouseY);
            }
            else
            {
                this.hoverGroupIdx = -1;
            }

            long now = System.nanoTime();
            float dt = this.lastStepNs == 0L ? 0.016F : Math.max(0F, Math.min(0.05F, (now - this.lastStepNs) / 1_000_000_000F));
            this.lastStepNs = now;

            VfxEffectInstance sim = this.host.previewSim;
            if (sim != null)
            {
                int solo = this.host.soloEmitter ? this.host.selectedEmitterIdx : -1;
                sim.stepWithTransform(
                    this.host.playing ? dt : 0F,
                    null,
                    this.host.playing,
                    1F, this.host.playbackSpeed, 1F, 1F,
                    1F, 1F, 1F, 1F,
                    solo,
                    true,
                    false
                );
            }

            VfxUIPreviewRenderer.renderLiveViewport(
                context, sim, this.viewportFbo,
                this.area.x, this.area.y, this.area.ex(), this.area.ey(),
                this.yawDeg, this.pitchDeg, this.distance,
                this.focusX, this.focusY, this.focusZ,
                this.dummyForm, this.host.showDummy, this.host.showGrid
            );

            /* Hover & Selected Element Group Bounding Boxes + Clickable Group Handles */
            if (sim != null)
            {
                if (this.hoverGroupIdx >= 0 && this.hoverGroupIdx < sim.emitters.size()
                    && this.hoverGroupIdx != this.host.selectedEmitterIdx && this.dragButton == -1)
                {
                    VfxEmitterInstance hovEm = sim.emitters.get(this.hoverGroupIdx);
                    VfxUIPreviewRenderer.GroupBounds hb = VfxUIPreviewRenderer.computeGroupScreenBounds(
                        hovEm, this.area.x, this.area.y, this.area.w, this.area.h,
                        this.yawDeg, this.pitchDeg, this.distance, this.focusX, this.focusY, this.focusZ
                    );
                    if (hb != null)
                    {
                        int x1 = Math.round(hb.minX());
                        int y1 = Math.round(hb.minY());
                        int x2 = Math.round(hb.maxX());
                        int y2 = Math.round(hb.maxY());
                        context.batcher.outline(x1, y1, x2, y2, 0xCCFFE066);
                        String hLabel = "Group E" + (this.hoverGroupIdx + 1) + ": " + hovEm.def.name + " (" + hovEm.particles.size() + ")";
                        context.batcher.textCard(hLabel, x1, Math.max(this.area.y + 34, y1 - 14), 0xFFFFE066, 0xC0141822);
                    }
                }

                if (this.host.showElementNodes)
                {
                    int solo = this.host.soloEmitter ? this.host.selectedEmitterIdx : -1;
                    for (int i = 0; i < sim.emitters.size(); i++)
                    {
                        if (solo >= 0 && solo != i) continue;
                        VfxEmitterInstance em = sim.emitters.get(i);
                        boolean isSel = i == this.host.selectedEmitterIdx;
                        boolean isHov = i == this.hoverGroupIdx;
                        VfxUIPreviewRenderer.GroupBounds gb = VfxUIPreviewRenderer.computeGroupScreenBounds(
                            em, this.area.x, this.area.y, this.area.w, this.area.h,
                            this.yawDeg, this.pitchDeg, this.distance, this.focusX, this.focusY, this.focusZ
                        );
                        if (gb == null) continue;

                        if (isSel)
                        {
                            int x1 = Math.round(gb.minX());
                            int y1 = Math.round(gb.minY());
                            int x2 = Math.round(gb.maxX());
                            int y2 = Math.round(gb.maxY());
                            context.batcher.outline(x1, y1, x2, y2, Colors.A100 | Colors.CYAN);
                            context.batcher.textCard(
                                "Group E" + (i + 1) + ": " + em.def.name + " (" + em.particles.size() + ")",
                                x1, Math.max(this.area.y + 34, y1 - 14), Colors.A100 | Colors.CYAN, 0xC0101824
                            );
                        }

                        if (gb.hasOrigin())
                        {
                            int nx = Math.round(gb.originX());
                            int ny = Math.round(gb.originY());
                            int r = (isSel || isHov) ? 6 : 4;
                            int col = isSel ? (Colors.A100 | Colors.CYAN) : (isHov ? 0xFFFFE066 : 0xD0B8C4D8);
                            context.batcher.box(nx - r, ny - r, nx + r, ny + r, 0xB010141C);
                            context.batcher.outline(nx - r, ny - r, nx + r, ny + r, col);
                            if (isSel)
                            {
                                context.batcher.box(nx - 4, ny, nx + 4, ny + 1, 0xFFFF5555);
                                context.batcher.box(nx, ny - 4, nx + 1, ny + 4, 0xFF55FF55);
                            }
                        }
                    }
                }

                int alive = 0;
                for (VfxEmitterInstance em : sim.emitters) alive += em.particles.size();
                String stats = String.format(
                    Locale.ROOT,
                    "Particles: %d  |  Groups: %d  |  t = %.2fs%s",
                    alive, sim.emitters.size(), sim.getPreviewElapsedSec(),
                    this.host.playing ? "" : "  [PAUSED]"
                );
                context.batcher.textShadow(stats, this.area.x + 8, this.area.y + 8, 0xFFD8E2F0);

                VfxEmitterInstance activeGroup = (this.host.selectedEmitterIdx >= 0 && this.host.selectedEmitterIdx < sim.emitters.size())
                    ? sim.emitters.get(this.host.selectedEmitterIdx)
                    : null;
                String hint = activeGroup != null
                    ? String.format(Locale.ROOT, "Group E%d: %s (%d active)  |  Click any effect part to switch Group  |  Drag handle/Move Grp: Move",
                        this.host.selectedEmitterIdx + 1, activeGroup.def.name, activeGroup.particles.size())
                    : "Click any effect part to select its Group  |  Drag: Orbit  |  Right-Drag: Pan";
                context.batcher.textShadow(hint, this.area.x + 8, this.area.y + 20, 0xFF9FB0C7);
            }

            super.render(context);
        }
    }
}
