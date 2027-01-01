package Glaxium.Crowd.integration.mixin.bbs;

import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.settings.values.core.ValueGroup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ValueGroup.class, remap = false)
public class ValueGroupMixin
{
    @Inject(method = "equals", at = @At("HEAD"), cancellable = true)
    private void bbsCrowd$preventCrossFormEquality(Object obj, CallbackInfoReturnable<Boolean> cir)
    {
        if (((Object) this) instanceof Form && obj instanceof Form)
        {
            if (this.getClass() != obj.getClass())
            {
                cir.setReturnValue(false);
            }
        }
    }
}
