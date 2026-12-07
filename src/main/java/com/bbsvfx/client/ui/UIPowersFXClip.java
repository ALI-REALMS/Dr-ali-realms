package com.bbsvfx.client.ui;

import com.bbsvfx.client.compat.VfxCompat;
import com.bbsvfx.client.render.VfxUIPreviewRenderer;
import com.bbsvfx.vfx.PowersFXClip;
import com.bbsvfx.vfx.VfxCatalog;
import com.bbsvfx.vfx.VfxEffectMeta;
import mchorse.bbs_mod.BBSSettings;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.Keys;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.UIClipsPanel;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.film.replays.UIReplaysEditor;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframeEditor;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframeSheet;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.ui.utils.UIConstants;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.utils.clips.Clips;
import mchorse.bbs_mod.utils.colors.Colors;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Properties panel for {@link PowersFXClip}:
 * <ol>
 *     <li><b>Choose Replay</b> button -> live Replay list overlay with model previews.</li>
 *     <li><b>Choose Effects</b> collapsible drawer -> locked until a Replay is selected
 *         ({@code "Choose a replay first"} tooltip), with a 3-line menu icon for Grid/List view
 *         and live Replay + VFX box previews.</li>
 *     <li><b>Edit Effects</b> button -> opens {@code embedView} grouped keyframe timeline.</li>
 * </ol>
 */
public class UIPowersFXClip extends UIClip<PowersFXClip>
{
    public enum ViewMode
    {
        GRID,
        LIST
    }

    private static ViewMode viewMode = ViewMode.GRID;
    private static int gridColumns = 3;
    private static boolean showReplayInPreview = true;
    private static boolean showGridInPreview = true;
    private static boolean animatePreviews = true;

    public UIButton chooseReplay;
    public UILockableDrawer chooseEffectsDrawer;
    public UIElement effectsContainer;
    public UIButton editEffects;
    public UIKeyframeEditor effectTimeline;

    private final Map<String, Boolean> categoryFolds = new HashMap<>();
    private String lastBuiltEffectId;
    private boolean lastBuiltHasReplay;
    private ViewMode lastBuiltViewMode;
    private int lastBuiltCols = -1;
    private boolean lastBuiltShowReplay;
    private boolean lastBuiltShowGrid;

    public UIPowersFXClip(PowersFXClip clip, IUIClipsDelegate editor)
    {
        super(clip, editor);
    }

    @Override
    protected void registerUI()
    {
        super.registerUI();

        this.chooseReplay = new UIButton(IKey.EMPTY, (b) ->
        {
            Film film = this.editor.getFilm();

            if (film == null)
            {
                return;
            }

            VfxCompat.openReplayPicker(this.getContext(), new UIReplayPickerOverlay(film, this.clip.targetReplayId.get(), (replay) ->
            {
                if (replay != null)
                {
                    this.editor.editMultiple(this.clip.targetReplayId, (v) -> v.set(replay.getId()));
                    this.fillData();
                }
            }));
        });

        this.effectsContainer = new UIElement();
        this.effectsContainer.column(UIConstants.MARGIN).stretch().vertical();

        this.chooseEffectsDrawer = new UILockableDrawer(L10n.lang("bbsvfx.ui.clip.choose_effects"))
            .unlockedWhen(this::hasValidReplay)
            .onMenu(this::openViewOptionsMenu);
        this.chooseEffectsDrawer.setExpanded(false);
        this.chooseEffectsDrawer.tooltip(() ->
        {
            if (!this.hasValidReplay())
            {
                return L10n.lang("bbsvfx.ui.clip.choose_replay_first").get();
            }

            UIContext ctx = this.getContext();
            if (this.chooseEffectsDrawer.isMenuHovered(ctx))
            {
                return L10n.lang("bbsvfx.ui.clip.view_options").get();
            }

            return "";
        });
        this.chooseEffectsDrawer.fields.add(this.effectsContainer);

        this.effectTimeline = VfxCompat.createFilmKeyframeEditor(this.editor);
        this.effectTimeline.view.rulerRenderer((context) ->
        {
            if (this.editor instanceof UIClipsPanel clipsPanel)
            {
                UIReplaysEditor.renderRuler(context, this.effectTimeline.view, clipsPanel, (Clips) this.clip.getParent(), this.clip.tick.get());
            }
        });
        this.effectTimeline.view.duration(() -> this.clip.duration.get());
        this.effectTimeline.setUndoId("powers_fx_keyframes");

        this.editEffects = new UIButton(L10n.lang("bbsvfx.ui.clip.edit_effects"), (b) ->
        {
            if (!this.hasSelectedEffect())
            {
                return;
            }

            this.rebuildEffectTimeline();
            this.editor.embedView(this.effectTimeline);
            this.effectTimeline.view.resetView();
            this.effectTimeline.view.getGraph().clearSelection();
        });
        this.editEffects.tooltip(() -> this.hasSelectedEffect()
            ? ""
            : L10n.lang("bbsvfx.ui.clip.choose_effect_first").get());
        this.editEffects.keys().register(Keys.FORMS_EDIT, () -> this.editEffects.clickItself());
    }

    @Override
    protected void registerPanels()
    {
        super.registerPanels();

        this.panels.add(this.section(L10n.lang("bbsvfx.ui.clip.powers_fx"), this.chooseReplay));
        this.panels.add(this.chooseEffectsDrawer);
        this.panels.add(this.section(UIKeys.CAMERA_PANELS_KEYFRAMES, this.editEffects));
    }

    private Replay resolveSelectedReplay()
    {
        Film film = this.editor.getFilm();
        String id = this.clip.targetReplayId.get();

        if (film == null || id == null || id.isEmpty())
        {
            return null;
        }

        for (Replay replay : film.replays.getList())
        {
            if (Objects.equals(replay.getId(), id))
            {
                return replay;
            }
        }

        return null;
    }

    private boolean hasValidReplay()
    {
        return this.resolveSelectedReplay() != null;
    }

    private boolean hasSelectedEffect()
    {
        String effect = this.clip.effectId.get();

        return effect != null && !effect.isEmpty();
    }

    private Form resolveSelectedReplayForm()
    {
        Replay replay = this.resolveSelectedReplay();

        return replay != null ? replay.form.get() : null;
    }

    private void openViewOptionsMenu(UILockableDrawer drawer, UIContext context)
    {
        if (context == null)
        {
            return;
        }

        context.replaceContextMenu((menu) ->
        {
            menu.action(
                Icons.GALLERY,
                IKey.constant((viewMode == ViewMode.GRID ? "* " : "") + L10n.lang("bbsvfx.ui.clip.view_grid").get()),
                () ->
                {
                    viewMode = ViewMode.GRID;
                    this.rebuildEffectsDrawer();
                }
            );
            menu.action(
                Icons.LIST,
                IKey.constant((viewMode == ViewMode.LIST ? "* " : "") + L10n.lang("bbsvfx.ui.clip.view_list").get()),
                () ->
                {
                    viewMode = ViewMode.LIST;
                    this.rebuildEffectsDrawer();
                }
            );
            menu.action(
                Icons.BLOCK,
                IKey.constant((gridColumns == 2 ? "* " : "") + L10n.lang("bbsvfx.ui.clip.grid_cols_2").get()),
                () ->
                {
                    viewMode = ViewMode.GRID;
                    gridColumns = 2;
                    this.rebuildEffectsDrawer();
                }
            );
            menu.action(
                Icons.BLOCK,
                IKey.constant((gridColumns == 3 ? "* " : "") + L10n.lang("bbsvfx.ui.clip.grid_cols_3").get()),
                () ->
                {
                    viewMode = ViewMode.GRID;
                    gridColumns = 3;
                    this.rebuildEffectsDrawer();
                }
            );
            menu.action(
                Icons.BLOCK,
                IKey.constant((gridColumns == 4 ? "* " : "") + L10n.lang("bbsvfx.ui.clip.grid_cols_4").get()),
                () ->
                {
                    viewMode = ViewMode.GRID;
                    gridColumns = 4;
                    this.rebuildEffectsDrawer();
                }
            );
            menu.action(
                Icons.USER,
                IKey.constant((showReplayInPreview ? "[x] " : "[ ] ") + L10n.lang("bbsvfx.ui.clip.toggle_replay_preview").get()),
                () ->
                {
                    showReplayInPreview = !showReplayInPreview;
                    this.rebuildEffectsDrawer();
                }
            );
            menu.action(
                Icons.SPHERE,
                IKey.constant((showGridInPreview ? "[x] " : "[ ] ") + L10n.lang("bbsvfx.ui.clip.toggle_grid_preview").get()),
                () ->
                {
                    showGridInPreview = !showGridInPreview;
                    this.rebuildEffectsDrawer();
                }
            );
            menu.action(
                Icons.PARTICLE,
                IKey.constant((animatePreviews ? "[x] " : "[ ] ") + L10n.lang("bbsvfx.ui.clip.toggle_animate_preview").get()),
                () -> animatePreviews = !animatePreviews
            );
        });
    }

    private void rebuildEffectsDrawer()
    {
        double savedScroll = this.panels.scroll.getScroll();
        this.effectsContainer.removeAll();

        Map<String, List<VfxEffectMeta>> byCategory = VfxCatalog.getByCategoryForScope(VfxEffectMeta.SCOPE_REPLAY);
        String currentId = this.clip.effectId.get();
        boolean listMode = viewMode == ViewMode.LIST;
        boolean firstCategory = true;

        for (Map.Entry<String, List<VfxEffectMeta>> entry : byCategory.entrySet())
        {
            List<VfxEffectMeta> metas = entry.getValue();
            boolean containsSelected = false;

            for (VfxEffectMeta meta : metas)
            {
                if (Objects.equals(meta.id(), currentId))
                {
                    containsSelected = true;
                    break;
                }
            }

            VfxCategoryGroup group = new VfxCategoryGroup(
                entry.getKey(),
                listMode,
                gridColumns,
                this.categoryFolds,
                firstCategory || containsSelected
            );
            firstCategory = false;

            for (VfxEffectMeta meta : metas)
            {
                boolean selected = Objects.equals(meta.id(), currentId);
                VfxEffectTile tile = new VfxEffectTile(
                    meta,
                    selected,
                    listMode,
                    this::resolveSelectedReplayForm,
                    () -> showReplayInPreview,
                    () -> showGridInPreview,
                    () -> animatePreviews,
                    () ->
                    {
                        this.editor.editMultiple(this.clip.effectId, (v) -> v.set(meta.id()));
                        this.clip.ensureEmitterTracks(meta.emitters());
                        this.lastBuiltEffectId = null;
                        this.updateDrawerHeaderAndSelection();
                    }
                );

                group.addTile(tile);
            }

            group.syncHeight();
            this.effectsContainer.add(group);
        }

        if (byCategory.isEmpty())
        {
            UILabel empty = UI.label(L10n.lang("bbsvfx.ui.clip.no_effects"), 20).labelAnchor(0.5F, 0.5F);
            empty.color(0xFFAAAAAA, true);
            this.effectsContainer.add(empty);
        }

        this.lastBuiltHasReplay = this.hasValidReplay();
        this.lastBuiltViewMode = viewMode;
        this.lastBuiltCols = gridColumns;
        this.lastBuiltShowReplay = showReplayInPreview;
        this.lastBuiltShowGrid = showGridInPreview;

        /* Two passes ensure width-dependent grid heights propagate into UIScrollView cleanly */
        this.panels.resize();
        this.panels.resize();
        this.panels.scroll.setScroll(savedScroll);
    }

    private void updateDrawerHeaderAndSelection()
    {
        String currentId = this.clip.effectId.get();
        VfxEffectMeta meta = VfxCatalog.get(currentId);
        String baseTitle = L10n.lang("bbsvfx.ui.clip.choose_effects").get();
        String effectLabel = meta != null ? baseTitle + ": " + meta.displayName() : baseTitle;

        this.chooseEffectsDrawer.title(IKey.constant(effectLabel));

        for (VfxEffectTile tile : this.effectsContainer.getChildren(VfxEffectTile.class))
        {
            tile.setSelected(Objects.equals(tile.getMeta().id(), currentId));
        }

        this.editEffects.setEnabled(this.hasSelectedEffect());

        if (this.effectTimeline.hasParent())
        {
            this.rebuildEffectTimeline();
        }
    }

    private void rebuildEffectTimeline()
    {
        String currentId = this.clip.effectId.get();

        if (Objects.equals(this.lastBuiltEffectId, currentId) && !this.effectTimeline.view.getGraph().getSheets().isEmpty())
        {
            return;
        }

        this.lastBuiltEffectId = currentId;
        this.effectTimeline.view.removeAllSheets();

        /* Group 1: Global Effect Tracks */
        UIKeyframeSheet.Section effectSection = new UIKeyframeSheet.Section(
            "bbsvfx:effect",
            IKey.constant("Effect"),
            Icons.PARTICLE,
            Colors.CYAN
        );

        this.addSheet(effectSection, "enabled", "Enabled", Colors.GREEN, this.clip.fxEnabled, () -> Boolean.TRUE);
        this.addSheet(effectSection, "scale", "Scale", Colors.YELLOW, this.clip.scale, () -> 1.0F);
        this.addSheet(effectSection, "speed", "Speed", Colors.CYAN, this.clip.speed, () -> 1.0F);
        this.addSheet(effectSection, "intensity", "Intensity", Colors.ORANGE, this.clip.intensity, () -> 1.0F);
        this.addSheet(effectSection, "emission", "Emission", Colors.MAGENTA, this.clip.emission, () -> 1.0F);
        this.addSheet(effectSection, "color_tint", "Color Tint", Colors.WHITE, this.clip.colorTint, () -> new mchorse.bbs_mod.utils.colors.Color().set(Colors.WHITE));
        this.addSheet(effectSection, "offset_x", "Offset X", Colors.RED, this.clip.offsetX, () -> 0.0F);
        this.addSheet(effectSection, "offset_y", "Offset Y", Colors.GREEN, this.clip.offsetY, () -> 0.0F);
        this.addSheet(effectSection, "offset_z", "Offset Z", Colors.BLUE, this.clip.offsetZ, () -> 0.0F);
        this.addSheet(effectSection, "rot_x", "Rotation X", Colors.RED, this.clip.rotX, () -> 0.0F);
        this.addSheet(effectSection, "rot_y", "Rotation Y", Colors.GREEN, this.clip.rotY, () -> 0.0F);
        this.addSheet(effectSection, "rot_z", "Rotation Z", Colors.BLUE, this.clip.rotZ, () -> 0.0F);
        this.addSheet(effectSection, "burst", "Burst", Colors.DEEP_PINK, this.clip.burst, () -> 1.0F);

        /* Group 2: Collapsible Child Emitter Tracks */
        VfxEffectMeta meta = VfxCatalog.get(currentId);

        if (meta != null && meta.emitters() != null)
        {
            this.clip.ensureEmitterTracks(meta.emitters());

            for (String emitterName : meta.emitters())
            {
                PowersFXClip.EmitterTrackGroup group = this.clip.getOrCreateEmitterGroup(emitterName);
                UIKeyframeSheet.Section emitterSection = new UIKeyframeSheet.Section(
                    "bbsvfx:emitter:" + emitterName,
                    IKey.constant(emitterName),
                    Icons.MATERIAL,
                    0x7c3aed
                );

                this.addSheet(emitterSection, "emitter:" + emitterName + "/active", "Active", Colors.GREEN, group.active, () -> Boolean.TRUE);
                this.addSheet(emitterSection, "emitter:" + emitterName + "/rate", "Rate", Colors.ORANGE, group.rate, () -> 1.0F);
                this.addSheet(emitterSection, "emitter:" + emitterName + "/scale", "Scale", Colors.YELLOW, group.scale, () -> 1.0F);
                this.addSheet(emitterSection, "emitter:" + emitterName + "/speed", "Speed", Colors.CYAN, group.speed, () -> 1.0F);
            }
        }
    }

    private void addSheet(UIKeyframeSheet.Section section, String id, String title, int color, KeyframeChannel<?> channel, Supplier<Object> seed)
    {
        UIKeyframeSheet sheet = new UIKeyframeSheet(id, IKey.constant(title), color, channel, null)
            .icon(section.icon())
            .seed(seed);

        sheet.section = section;
        this.effectTimeline.view.addSheet(sheet);
    }

    @Override
    public void fillData()
    {
        if (this.clip.envelope.keyframes.get())
        {
            this.clip.envelope.keyframes.set(false);
        }

        super.fillData();

        /* Hide Envelopes' extra Keyframes toggle cleanly from clip properties */
        if (this.envelope != null && this.envelope.keyframes != null)
        {
            this.envelope.keyframes.setVisible(false);
            if (this.envelope.keyframes.hasParent())
            {
                double savedScroll = this.panels.scroll.getScroll();
                this.envelope.keyframes.removeFromParent();
                this.panels.resize();
                this.panels.scroll.setScroll(savedScroll);
            }
        }

        Film film = this.editor.getFilm();
        Replay selected = this.resolveSelectedReplay();

        if (selected != null && film != null)
        {
            int index = film.replays.getList().indexOf(selected);
            String name = UIReplayPickerOverlay.getReplayDisplayName(selected, Math.max(0, index));

            this.chooseReplay.label = IKey.constant(L10n.lang("bbsvfx.ui.clip.choose_replay").get() + ": " + name);
        }
        else
        {
            this.chooseReplay.label = L10n.lang("bbsvfx.ui.clip.choose_replay");
            this.chooseEffectsDrawer.setExpanded(false);
        }

        boolean hasReplay = this.hasValidReplay();
        boolean needsRebuild = this.effectsContainer.getChildren().isEmpty()
            || this.lastBuiltHasReplay != hasReplay
            || this.lastBuiltViewMode != viewMode
            || this.lastBuiltCols != gridColumns
            || this.lastBuiltShowReplay != showReplayInPreview
            || this.lastBuiltShowGrid != showGridInPreview;

        if (needsRebuild)
        {
            this.rebuildEffectsDrawer();
        }

        this.updateDrawerHeaderAndSelection();
    }

    @Override
    public void render(UIContext context)
    {
        VfxUIPreviewRenderer.beginPreviewFrame();
        this.area.render(context.batcher, BBSSettings.deepSurface());
        super.render(context);
    }
}
