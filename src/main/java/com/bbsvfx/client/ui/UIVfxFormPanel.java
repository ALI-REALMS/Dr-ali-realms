package com.bbsvfx.client.ui;

import com.bbsvfx.BBSVfxAddon;
import com.bbsvfx.client.render.VfxUIPreviewRenderer;
import com.bbsvfx.vfx.VfxCatalog;
import com.bbsvfx.vfx.VfxEffectMeta;
import com.bbsvfx.vfx.VfxForm;
import com.bbsvfx.vfx.loader.VfxAssetManager;
import com.bbsvfx.vfx.model.VfxEffectDef;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.dashboard.UIDashboard;
import mchorse.bbs_mod.ui.forms.editors.forms.UIForm;
import mchorse.bbs_mod.ui.forms.editors.panels.UIFormPanel;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UIColor;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlayPanel;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.ui.utils.UIConstants;
import mchorse.bbs_mod.ui.utils.UIFileDialogs;
import mchorse.bbs_mod.ui.utils.UIUtils;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.utils.colors.Color;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Form properties panel for {@link VfxForm}: lists every effect in the VFX folder with
 * live 3D box previews, a 3-line view-options menu (Grid/List, Columns, Preview toggles),
 * per-instance playback/shader overrides, and one-click opening in {@link UIVfxEditorPanel}.
 */
public class UIVfxFormPanel extends UIFormPanel<VfxForm>
{
    private static final Gson PREFS_GSON = new GsonBuilder().setPrettyPrinting().create();
    private static UIPowersFXClip.ViewMode viewMode = UIPowersFXClip.ViewMode.GRID;
    private static int gridColumns = 4;
    private static boolean showGridInPreview = true;
    private static boolean animatePreviews = true;
    private static boolean prefsLoaded = false;

    private static Path prefsFile()
    {
        return VfxAssetManager.getTrashFolder().getParent().resolve("form_ui_prefs.json");
    }

    private static void loadPrefsOnce()
    {
        if (prefsLoaded) return;
        prefsLoaded = true;
        try
        {
            Path f = prefsFile();
            if (!Files.isRegularFile(f)) return;
            JsonObject obj = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            if (obj.has("viewMode"))
            {
                String vm = obj.get("viewMode").getAsString();
                viewMode = "LIST".equalsIgnoreCase(vm) ? UIPowersFXClip.ViewMode.LIST : UIPowersFXClip.ViewMode.GRID;
            }
            if (obj.has("gridColumns"))
            {
                gridColumns = Math.max(1, Math.min(4, obj.get("gridColumns").getAsInt()));
            }
            if (obj.has("showGridInPreview")) showGridInPreview = obj.get("showGridInPreview").getAsBoolean();
            if (obj.has("animatePreviews")) animatePreviews = obj.get("animatePreviews").getAsBoolean();
        }
        catch (Exception e)
        {
            BBSVfxAddon.LOGGER.warn("Failed reading VFX Form UI preferences", e);
        }
    }

    private static void savePrefs()
    {
        try
        {
            Path f = prefsFile();
            Files.createDirectories(f.getParent());
            JsonObject obj = new JsonObject();
            obj.addProperty("viewMode", viewMode.name());
            obj.addProperty("gridColumns", gridColumns);
            obj.addProperty("showGridInPreview", showGridInPreview);
            obj.addProperty("animatePreviews", animatePreviews);
            Files.writeString(f, PREFS_GSON.toJson(obj), StandardCharsets.UTF_8);
        }
        catch (Exception e)
        {
            BBSVfxAddon.LOGGER.warn("Failed saving VFX Form UI preferences", e);
        }
    }

    public UIButton openEditor;
    public UIButton trashButton;
    public UIToggle playing;
    public UITrackpad speed;
    public UITrackpad scale;
    public UITrackpad intensity;
    public UITrackpad emission;
    public UITrackpad burst;
    public UIColor tint;
    public UILockableDrawer chooseEffectsDrawer;
    public UITextbox search;
    public UIElement effectsContainer;

    private final Map<String, Boolean> folds = new HashMap<>();

    public UIVfxFormPanel(UIForm editor)
    {
        super(editor);
        loadPrefsOnce();

        this.openEditor = new UIButton(L10n.lang("bbsvfx.ui.vfx_editor.open"), (b) -> this.openInVfxEditor());
        this.openEditor.h(20);
        this.trashButton = new UIButton(IKey.constant("Trash"), (b) -> this.openTrashOverlay());
        this.trashButton.w(68).h(20);
        this.updateTrashButtonLabel();
        this.playing = new UIToggle(L10n.lang("bbsvfx.ui.form.playing"), true, (b) ->
        {
            if (this.form != null) this.form.playing.set(b.getValue());
        });
        this.speed = new UITrackpad((v) ->
        {
            if (this.form != null) this.form.speed.set(v.floatValue());
        }).limit(0D, 10D).increment(0.05D);
        this.scale = new UITrackpad((v) ->
        {
            if (this.form != null) this.form.scale.set(v.floatValue());
        }).limit(0.01D, 25D).increment(0.05D);
        this.intensity = new UITrackpad((v) ->
        {
            if (this.form != null) this.form.intensity.set(v.floatValue());
        }).limit(0D, 10D).increment(0.05D);
        this.emission = new UITrackpad((v) ->
        {
            if (this.form != null) this.form.emission.set(v.floatValue());
        }).limit(0D, 10D).increment(0.05D);
        this.burst = new UITrackpad((v) ->
        {
            if (this.form != null) this.form.burst.set(v.floatValue());
        }).limit(0D, 100D).increment(1D);
        this.tint = new UIColor((c) ->
        {
            if (this.form != null) this.form.tint.set(Color.rgba(c));
        }).withAlpha();

        this.search = new UITextbox(100, (txt) -> this.rebuildEffectsList())
            .placeholder(UIKeys.FORMS_LIST_SEARCH);

        this.effectsContainer = new UIElement();
        this.effectsContainer.column(UIConstants.MARGIN).stretch().vertical();

        this.chooseEffectsDrawer = new UILockableDrawer(L10n.lang("bbsvfx.ui.clip.choose_effects"))
            .unlockedWhen(() -> true)
            .onMenu(this::openViewOptionsMenu);
        this.chooseEffectsDrawer.setExpanded(true);
        this.chooseEffectsDrawer.tooltip(() ->
        {
            UIContext ctx = this.getContext();
            return this.chooseEffectsDrawer.isMenuHovered(ctx)
                ? L10n.lang("bbsvfx.ui.clip.view_options").get()
                : "";
        });
        this.chooseEffectsDrawer.fields.add(this.search, this.effectsContainer);

        this.options.add(
            UI.row(4, 0, 20, this.openEditor, this.trashButton),
            this.playing.marginTop(UIConstants.MARGIN),
            UI.label(L10n.lang("bbsvfx.ui.form.speed")).marginTop(UIConstants.MARGIN), this.speed,
            UI.label(L10n.lang("bbsvfx.ui.form.scale")).marginTop(UIConstants.MARGIN), this.scale,
            UI.label(L10n.lang("bbsvfx.ui.form.intensity")).marginTop(UIConstants.MARGIN), this.intensity,
            UI.label(L10n.lang("bbsvfx.ui.form.emission")).marginTop(UIConstants.MARGIN), this.emission,
            UI.label(L10n.lang("bbsvfx.ui.form.burst")).marginTop(UIConstants.MARGIN), this.burst,
            UI.label(L10n.lang("bbsvfx.ui.form.tint")).marginTop(UIConstants.MARGIN), this.tint,
            this.chooseEffectsDrawer.marginTop(UIConstants.SECTION_GAP)
        );
    }

    @Override
    protected float getDefaultOptionsWidth()
    {
        return 0.30F;
    }

    @Override
    public void startEdit(VfxForm form)
    {
        super.startEdit(form);
        this.playing.setValue(form.playing.get());
        this.speed.setValue(form.speed.get());
        this.scale.setValue(form.scale.get());
        this.intensity.setValue(form.intensity.get());
        this.emission.setValue(form.emission.get());
        this.burst.setValue(form.burst.get());
        this.tint.setColor(form.tint.get().getARGBColor());
        form.ensureEmitterControls();
        this.updateTrashButtonLabel();
        this.rebuildEffectsList();
        this.updateSelectionVisuals();
    }

    private void updateTrashButtonLabel()
    {
        int count = VfxAssetManager.getTrashCount();
        this.trashButton.label = IKey.constant(count > 0 ? "Trash (" + count + ")" : "Trash");
        this.trashButton.color(count > 0 ? 0xFF6B2828 : 0);
    }

    private void openTrashOverlay()
    {
        UIContext ctx = this.getContext();
        if (ctx == null) return;
        UIVfxTrashOverlay overlay = new UIVfxTrashOverlay(() ->
        {
            this.updateTrashButtonLabel();
            this.rebuildEffectsList();
            this.updateSelectionVisuals();
        });
        UIOverlay.addOverlay(ctx, overlay, 380, 280);
    }

    private void openEffectTileMenu(VfxEffectMeta meta, UIContext ctx)
    {
        if (ctx == null || meta == null) return;
        ctx.replaceContextMenu((menu) ->
        {
            menu.action(
                Icons.EDIT,
                IKey.constant("Open in VFX Editor"),
                () ->
                {
                    if (this.form != null)
                    {
                        this.form.effect.set(meta.id());
                        this.updateSelectionVisuals();
                    }
                    this.openInVfxEditor();
                }
            );
            menu.action(
                Icons.DUPE,
                IKey.constant("Duplicate"),
                () ->
                {
                    VfxEffectDef copy = VfxAssetManager.duplicateEffect(meta.id());
                    if (copy != null)
                    {
                        VfxUIPreviewRenderer.invalidate(copy.meta.id());
                        if (this.form != null)
                        {
                            this.form.effect.set(copy.meta.id());
                        }
                        this.rebuildEffectsList();
                        this.updateSelectionVisuals();
                    }
                }
            );
            menu.action(
                Icons.UPLOAD,
                IKey.constant("Export VFX Folder"),
                () ->
                {
                    UIFileDialogs.pickFolder(IKey.constant("Select Export Folder"), VfxAssetManager.getVfxFolder().toFile(), (dir) ->
                    {
                        if (dir == null) return;
                        Path exported = VfxAssetManager.exportEffectToDirectory(meta.id(), dir.toPath());
                        if (exported != null)
                        {
                            UIUtils.playClick();
                            BBSVfxAddon.LOGGER.info("Exported VFX {} to {}", meta.id(), exported);
                        }
                    });
                }
            );
            menu.action(
                Icons.REMOVE,
                IKey.constant("Delete (Move to Trash)"),
                () ->
                {
                    if (VfxAssetManager.moveToTrash(meta.id()))
                    {
                        VfxUIPreviewRenderer.invalidate(meta.id());
                        if (this.form != null && Objects.equals(this.form.effect.get(), meta.id()))
                        {
                            this.form.effect.set("");
                        }
                        this.updateTrashButtonLabel();
                        this.rebuildEffectsList();
                        this.updateSelectionVisuals();
                    }
                }
            );
        });
    }

    private void openViewOptionsMenu(UILockableDrawer drawer, UIContext context)
    {
        if (context == null) return;

        context.replaceContextMenu((menu) ->
        {
            menu.action(
                Icons.GALLERY,
                IKey.constant((viewMode == UIPowersFXClip.ViewMode.GRID ? "* " : "") + L10n.lang("bbsvfx.ui.clip.view_grid").get()),
                () ->
                {
                    viewMode = UIPowersFXClip.ViewMode.GRID;
                    savePrefs();
                    this.rebuildEffectsList();
                }
            );
            menu.action(
                Icons.LIST,
                IKey.constant((viewMode == UIPowersFXClip.ViewMode.LIST ? "* " : "") + L10n.lang("bbsvfx.ui.clip.view_list").get()),
                () ->
                {
                    viewMode = UIPowersFXClip.ViewMode.LIST;
                    savePrefs();
                    this.rebuildEffectsList();
                }
            );
            for (int c : new int[]{ 1, 2, 3, 4 })
            {
                menu.action(
                    Icons.BLOCK,
                    IKey.constant((gridColumns == c ? "* " : "") + c + " Columns"),
                    () ->
                    {
                        viewMode = UIPowersFXClip.ViewMode.GRID;
                        gridColumns = c;
                        savePrefs();
                        this.rebuildEffectsList();
                    }
                );
            }
            menu.action(
                Icons.SPHERE,
                IKey.constant((showGridInPreview ? "[x] " : "[ ] ") + L10n.lang("bbsvfx.ui.clip.toggle_grid_preview").get()),
                () ->
                {
                    showGridInPreview = !showGridInPreview;
                    savePrefs();
                }
            );
            menu.action(
                Icons.PARTICLE,
                IKey.constant((animatePreviews ? "[x] " : "[ ] ") + L10n.lang("bbsvfx.ui.clip.toggle_animate_preview").get()),
                () ->
                {
                    animatePreviews = !animatePreviews;
                    savePrefs();
                }
            );
        });
    }

    private void openInVfxEditor()
    {
        UIDashboard dashboard = BBSModClient.getDashboardIfCreated();
        if (dashboard == null)
        {
            return;
        }
        UIVfxEditorPanel panel = dashboard.getPanels().getPanel(UIVfxEditorPanel.class);
        if (panel == null)
        {
            return;
        }
        String effectId = this.form != null ? this.form.effect.get() : null;
        UIOverlayPanel overlay = this.getParent(UIOverlayPanel.class);
        if (overlay != null)
        {
            overlay.close();
        }
        dashboard.getPanels().setPanel(panel);
        if (effectId != null && !effectId.isEmpty())
        {
            panel.openEffect(effectId);
        }
    }

    private void updateSelectionVisuals()
    {
        String currentId = this.form != null ? this.form.effect.get() : "";
        VfxEffectMeta meta = VfxCatalog.get(currentId);
        String baseTitle = L10n.lang("bbsvfx.ui.clip.choose_effects").get();
        this.chooseEffectsDrawer.title(IKey.constant(meta != null ? baseTitle + ": " + meta.displayName() : baseTitle));

        for (VfxEffectTile tile : this.effectsContainer.getChildren(VfxEffectTile.class))
        {
            tile.setSelected(Objects.equals(tile.getMeta().id(), currentId));
        }
    }

    private void rebuildEffectsList()
    {
        double savedScroll = this.options.scroll.getScroll();
        this.effectsContainer.removeAll();
        String query = this.search.getText().trim().toLowerCase(Locale.ROOT);
        String currentId = this.form != null ? this.form.effect.get() : "";
        Map<String, List<VfxEffectMeta>> byCategory = VfxCatalog.getByCategoryForScope(VfxEffectMeta.SCOPE_REPLAY);

        if (byCategory.isEmpty())
        {
            this.effectsContainer.add(UI.label(L10n.lang("bbsvfx.ui.clip.no_effects")));
            this.options.resize();
            this.options.resize();
            this.options.scroll.setScroll(savedScroll);
            return;
        }

        boolean listMode = viewMode == UIPowersFXClip.ViewMode.LIST;
        boolean first = true;
        for (Map.Entry<String, List<VfxEffectMeta>> entry : byCategory.entrySet())
        {
            List<VfxEffectMeta> metas = entry.getValue().stream()
                .filter(m -> query.isEmpty()
                    || m.displayName().toLowerCase(Locale.ROOT).contains(query)
                    || entry.getKey().toLowerCase(Locale.ROOT).contains(query))
                .toList();
            if (metas.isEmpty()) continue;

            boolean hasSelected = metas.stream().anyMatch(m -> Objects.equals(m.id(), currentId));
            VfxCategoryGroup group = new VfxCategoryGroup(
                entry.getKey(), listMode, gridColumns, this.folds, first || hasSelected || !query.isEmpty()
            );
            first = false;

            for (VfxEffectMeta meta : metas)
            {
                VfxEffectTile tile = new VfxEffectTile(
                    meta,
                    Objects.equals(meta.id(), currentId),
                    listMode,
                    null,
                    () -> false,
                    () -> showGridInPreview,
                    () -> animatePreviews,
                    () ->
                    {
                        if (this.form != null)
                        {
                            this.form.effect.set(meta.id());
                            this.updateSelectionVisuals();
                        }
                    }
                ).onRightClick((ctx) -> this.openEffectTileMenu(meta, ctx));
                group.addTile(tile);
            }
            group.syncHeight();
            this.effectsContainer.add(group);
        }

        this.options.resize();
        this.options.resize();
        this.options.scroll.setScroll(savedScroll);
    }

    @Override
    public void render(UIContext context)
    {
        VfxUIPreviewRenderer.beginPreviewFrame();
        super.render(context);
    }
}
