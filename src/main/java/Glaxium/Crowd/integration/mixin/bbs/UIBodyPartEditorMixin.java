package Glaxium.Crowd.integration.mixin.bbs;

import Glaxium.Crowd.utils.CrowdUtils;
import mchorse.bbs_mod.forms.forms.BodyPart;
import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.ui.forms.editors.UIBodyPartEditor;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = UIBodyPartEditor.class, remap = false)
public abstract class UIBodyPartEditorMixin extends UIScrollView
{
    @Shadow public UIButton pick;
    @Shadow private BodyPart part;
    @Shadow private Form owner;

    @Inject(method = "setPart", at = @At("HEAD"), cancellable = true)
    private void bbsCrowd$stripCrowdBodyPartControls(BodyPart part, Form form, CallbackInfo ci)
    {
        if (CrowdUtils.isCrowdPart(part, form))
        {
            this.part = part;
            this.owner = form;

            this.removeAll();
            this.add(this.pick);

            this.scroll.setScroll(0);
            this.resize();

            ci.cancel();
        }
    }
}
