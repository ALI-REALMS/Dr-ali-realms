package com.bbsvfx.mixin.client;

import com.bbsvfx.vfx.VfxForm;
import com.bbsvfx.vfx.VfxIcons;
import mchorse.bbs_mod.api.client.editor.TrackCategory;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.film.replays.tracks.TrackDescriptor;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.film.replays.UIReplaysEditor;
import mchorse.bbs_mod.ui.film.replays.UIReplaysEditorUtils;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIIcon;
import mchorse.bbs_mod.ui.framework.elements.input.items.FoldState;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframeSheet;
import mchorse.bbs_mod.ui.framework.elements.utils.UITimelineCategoryBar;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.utils.colors.Colors;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tailors BBS's Replay keyframe timeline when editing a {@link VfxForm} replay:
 * <ul>
 *     <li>Removes entity-only curated sections ({@code States}, {@code Hotbar}, {@code Equipment},
 *         {@code Variables}, {@code Velocity}) and empty {@code Pose} category tab.</li>
 *     <li>Groups all global VFX tracks and dynamic per-emitter override tracks into clean collapsible sections.</li>
 * </ul>
 */
@Mixin(value = UIReplaysEditor.class, remap = false)
public abstract class UIReplaysEditorMixin
{
    @Shadow
    private Replay replay;

    @Shadow
    public UITimelineCategoryBar iconBar;

    @Shadow
    public Map<TrackCategory, UIIcon> tabButtons;

    @Shadow
    private Map<String, FoldState<String>> expandedTracksByReplay;

    @Shadow
    protected abstract void updateTab(TrackCategory category, List<UIKeyframeSheet> sheets);

    @Unique
    private boolean bbsvfx$hadExpandedEntry;

    @Unique
    private List<UIKeyframeSheet> bbsvfx$collectedSheets;

    @Inject(method = "updateChannelsList", at = @At("HEAD"))
    private void bbsvfx$ensureVfxControls(CallbackInfo ci)
    {
        if (this.replay != null && this.replay.form.get() instanceof VfxForm vfxForm)
        {
            vfxForm.ensureEmitterControls();
        }
    }

    @Inject(method = "collectCuratedSheets", at = @At("TAIL"))
    private void bbsvfx$filterCuratedSheetsForVfx(List<UIKeyframeSheet> sheets, CallbackInfo ci)
    {
        this.bbsvfx$collectedSheets = sheets;

        if (this.replay == null || !(this.replay.form.get() instanceof VfxForm))
        {
            return;
        }

        sheets.removeIf((sheet) -> sheet.section != null && !"replay_section/position_rotation".equals(sheet.section.id()));
    }

    @Redirect(
        method = "updateChannelsList",
        at = @At(
            value = "INVOKE",
            target = "Lmchorse/bbs_mod/ui/film/replays/UIReplaysEditorUtils;buildSheets(Ljava/util/List;Ljava/util/List;)V"
        )
    )
    private void bbsvfx$groupVfxSheets(List<TrackDescriptor> catalog, List<UIKeyframeSheet> sheets)
    {
        UIReplaysEditorUtils.buildSheets(catalog, sheets);
        this.bbsvfx$collectedSheets = sheets;

        if (this.replay == null)
        {
            return;
        }

        UIKeyframeSheet.Section vfxSection = new UIKeyframeSheet.Section(
            "bbsvfx:vfx",
            IKey.constant("VFX"),
            VfxIcons.VFX_EDITOR,
            Colors.CYAN
        );
        Map<String, UIKeyframeSheet.Section> emitterSections = new LinkedHashMap<>();

        for (UIKeyframeSheet sheet : sheets)
        {
            if (!(UIReplaysEditor.getSheetForm(sheet) instanceof VfxForm vfxForm))
            {
                continue;
            }

            String propId = sheet.id.contains("/") ? sheet.id.substring(sheet.id.lastIndexOf('/') + 1) : sheet.id;
            String safeId = VfxForm.extractEmitterSafeId(propId);
            if (safeId != null)
            {
                VfxForm.EmitterControls matched = null;
                for (VfxForm.EmitterControls ctrl : vfxForm.getEmitterControls().values())
                {
                    if (safeId.equals(ctrl.safeId))
                    {
                        matched = ctrl;
                        break;
                    }
                }
                String displayEmitter = matched != null ? matched.emitterName : safeId;
                UIKeyframeSheet.Section emSection = emitterSections.computeIfAbsent(safeId, (k) ->
                    new UIKeyframeSheet.Section("bbsvfx:emitter:" + k, IKey.constant(displayEmitter), Icons.MATERIAL, 0x7c3aed));
                sheet.section = emSection;

                String propName = VfxForm.extractEmitterPropName(propId);
                if ("active".equals(propName))
                {
                    sheet.title = IKey.constant("Active");
                    sheet.icon(Icons.VISIBLE);
                    sheet.color = Colors.GREEN;
                }
                else if ("rate".equals(propName))
                {
                    sheet.title = IKey.constant("Rate");
                    sheet.icon(Icons.PARTICLE);
                    sheet.color = Colors.ORANGE;
                }
                else if ("scale".equals(propName))
                {
                    sheet.title = IKey.constant("Scale");
                    sheet.icon(Icons.SCALE);
                    sheet.color = Colors.YELLOW;
                }
                else if ("speed".equals(propName))
                {
                    sheet.title = IKey.constant("Speed");
                    sheet.icon(Icons.FORWARD);
                    sheet.color = Colors.CYAN;
                }
            }
            else
            {
                sheet.section = vfxSection;
            }
        }
    }

    @Inject(method = "updateChannelsList", at = @At(value = "INVOKE", target = "Ljava/util/Set;clear()V"))
    private void bbsvfx$hideEmptyPoseTabForVfx(CallbackInfo ci)
    {
        if (this.bbsvfx$collectedSheets == null)
        {
            return;
        }

        if (this.replay != null && this.replay.form.get() instanceof VfxForm)
        {
            this.updateTab(TrackCategory.POSE, this.bbsvfx$collectedSheets);
        }
        else
        {
            UIIcon poseBtn = this.tabButtons.get(TrackCategory.POSE);
            if (poseBtn != null && poseBtn.getParent() == null)
            {
                this.iconBar.add(poseBtn);
                for (TrackCategory category : mchorse.bbs_mod.api.client.editor.TrackCategories.values())
                {
                    UIIcon button = this.tabButtons.get(category);
                    if (button != null && button.getParent() != null)
                    {
                        button.removeFromParent();
                        this.iconBar.add(button);
                    }
                }
            }
        }
    }

    @Inject(method = "getExpandedTracks", at = @At("HEAD"))
    private void bbsvfx$checkExpandedExists(CallbackInfoReturnable<FoldState<String>> cir)
    {
        String id = this.replay == null ? "" : this.replay.getId();
        this.bbsvfx$hadExpandedEntry = this.expandedTracksByReplay.containsKey(id);
    }

    @Inject(method = "getExpandedTracks", at = @At("TAIL"))
    private void bbsvfx$expandVfxSectionByDefault(CallbackInfoReturnable<FoldState<String>> cir)
    {
        if (!this.bbsvfx$hadExpandedEntry && this.replay != null && this.replay.form.get() instanceof VfxForm)
        {
            FoldState<String> folds = cir.getReturnValue();
            if (folds != null)
            {
                folds.set("bbsvfx:vfx", true);
            }
        }
    }
}
