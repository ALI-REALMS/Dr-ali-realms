package Glaxium.Crowd.integration.mixin.bbs;

import Glaxium.Crowd.utils.CrowdUtils;
import mchorse.bbs_mod.forms.forms.BodyPart;
import mchorse.bbs_mod.forms.forms.Form;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BodyPart.class, remap = false)
public class BodyPartMixin
{
}
