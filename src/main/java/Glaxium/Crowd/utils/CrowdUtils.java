package Glaxium.Crowd.utils;

import Glaxium.Crowd.forms.CrowdForm;
import mchorse.bbs_mod.forms.forms.BodyPart;
import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.forms.forms.ModelForm;
import mchorse.bbs_mod.resources.Link;

public class CrowdUtils
{
    public static boolean isCrowd(Form form)
    {
        return form instanceof CrowdForm;
    }

    public static boolean isCrowdPart(BodyPart part, Form owner)
    {
        if (owner instanceof CrowdForm)
        {
            return true;
        }

        if (part != null && part.getManager() != null && part.getManager().getOwner() instanceof CrowdForm)
        {
            return true;
        }

        return false;
    }

    /**
     * Wipes all unnecessary data from a model form attached to a CrowdForm,
     * leaving strictly the model ID and texture.
     */
    public static void sanitizeCrowdModel(Form form)
    {
        if (form instanceof ModelForm modelForm)
        {
            String model = modelForm.model.get();
            Link texture = modelForm.texture.get();

            // Clear all properties (General, Material, Pose, Actions, Hitbox, etc.)
            modelForm.removeAll();

            // Re-add only the essentials: model and texture
            modelForm.add(modelForm.model);
            modelForm.model.set(model);

            modelForm.add(modelForm.texture);
            modelForm.texture.set(texture);

            modelForm.add(modelForm.materialTextures);
        }
    }
}
