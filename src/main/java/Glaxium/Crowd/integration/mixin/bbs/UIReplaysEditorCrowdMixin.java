package Glaxium.Crowd.integration.mixin.bbs;

import Glaxium.Crowd.forms.CrowdForm;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.ui.film.replays.UIReplaysEditor;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframeSheet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(value = UIReplaysEditor.class, remap = false)
public class UIReplaysEditorCrowdMixin
{
    @Shadow private Replay replay;

    @Inject(method = "collectCuratedSheets", at = @At("RETURN"))
    private void bbsCrowd$filterCrowdSheets(List<UIKeyframeSheet> sheets, CallbackInfo info)
    {
        if (this.replay != null && this.replay.form.get() instanceof CrowdForm)
        {
            sheets.removeIf(sheet -> {
                String id = sheet.id;
                return !("x".equals(id) || "y".equals(id) || "z".equals(id) || "pitch".equals(id) || "headYaw".equals(id) || "bodyYaw".equals(id));
            });
        }
    }
}
