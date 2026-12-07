package com.bbsvfx.mixin;

import com.bbsvfx.vfx.VfxForm;
import mchorse.bbs_mod.forms.categories.FormCategory;
import mchorse.bbs_mod.forms.sections.ExtraFormSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds the {@link VfxForm} entry inside BBS's {@code Miscellaneous} ({@link ExtraFormSection}) category.
 */
@Mixin(value = ExtraFormSection.class, remap = false)
public class ExtraFormSectionMixin
{
    @Shadow
    private FormCategory extra;

    @Inject(method = "initiate", at = @At("TAIL"))
    private void bbsvfx$addVfxForm(CallbackInfo ci)
    {
        if (this.extra != null)
        {
            this.extra.addForm(new VfxForm());
        }
    }
}
