package Glaxium.Crowd.integration.mixin.bbs;

import Glaxium.Crowd.client.ui.UICrowdModelForm;
import Glaxium.Crowd.forms.CrowdForm;
import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.forms.forms.ModelForm;
import mchorse.bbs_mod.ui.forms.editors.UIFormEditor;
import mchorse.bbs_mod.ui.forms.editors.forms.UIForm;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIIcon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = UIFormEditor.class, remap = false)
public class UIFormEditorMixin
{
    @Shadow public Form form;
    @Shadow private UIIcon bodyPartGizmoIcon;

    @Inject(method = "updateFormListButtons", at = @At("TAIL"))
    private void bbsCrowd$hideBodyPartGizmoForCrowd(CallbackInfo ci)
    {
        if (this.form instanceof CrowdForm && this.bodyPartGizmoIcon != null)
        {
            this.bodyPartGizmoIcon.setVisible(false);
            this.bodyPartGizmoIcon.setEnabled(false);
        }
    }

    @Inject(method = "isBodyPartGizmoMode", at = @At("HEAD"), cancellable = true)
    private void bbsCrowd$disableGizmoModeForCrowd(CallbackInfoReturnable<Boolean> cir)
    {
        if (this.form instanceof CrowdForm)
        {
            cir.setReturnValue(false);
        }
    }

    @Redirect(method = "switchEditor", at = @At(value = "INVOKE", target = "Lmchorse/bbs_mod/ui/forms/editors/UIFormEditor;createPanel(Lmchorse/bbs_mod/forms/forms/Form;)Lmchorse/bbs_mod/ui/forms/editors/forms/UIForm;"))
    private UIForm bbsCrowd$useCrowdModelEditor(Form form)
    {
        if (this.form instanceof CrowdForm && form instanceof ModelForm)
        {
            return new UICrowdModelForm();
        }

        return UIFormEditor.createPanel(form);
    }
}
