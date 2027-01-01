package Glaxium.Crowd.client.ui;

import mchorse.bbs_mod.cubic.ModelInstance;
import mchorse.bbs_mod.cubic.ik.ModelIKRuntime;
import mchorse.bbs_mod.data.DataStorageUtils;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.forms.forms.ModelForm;
import mchorse.bbs_mod.forms.renderers.ModelFormRenderer;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.Keys;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.forms.editors.forms.FormBoneWorldProvider;
import mchorse.bbs_mod.ui.forms.editors.forms.UIForm;
import mchorse.bbs_mod.ui.forms.editors.panels.UIActionsFormPanel;
import mchorse.bbs_mod.ui.forms.editors.panels.UIGeneralFormPanel;
import mchorse.bbs_mod.ui.forms.editors.panels.UIMaterialFormPanel;
import mchorse.bbs_mod.ui.forms.editors.panels.UIModelFormPanel;
import mchorse.bbs_mod.ui.framework.elements.IUIElement;
import mchorse.bbs_mod.ui.framework.elements.UISection;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.ui.utils.pose.UIPoseEditor;

/**
 * Editor for ModelForm when opened as a bodypart inside CrowdForm.
 * Includes Pose (Bones/Transforms), Actions, Material, and General tabs.
 * Omits IK chains, Physics chain, and Bone Constraints tabs.
 * In General tab, removes Hitbox and Movement sections.
 */
public class UICrowdModelForm extends UIForm<ModelForm>
{
    public UIModelFormPanel modelPanel;

    public UICrowdModelForm()
    {
        super();

        this.modelPanel = new UIModelFormPanel(this);
        this.modelPanel.poseEditor.transform.hotkeyDrag(() -> this.editor == null ? null : this.editor.buildHotkeyDrag(this.modelPanel.poseEditor.transform));
        this.modelPanel.poseEditor.transform.worldTransform(new FormBoneWorldProvider(this));
        this.modelPanel.poseEditor.transform.rotationConstrained(() ->
        {
            ModelForm form = this.form;
            ModelInstance instance = form == null ? null : ModelFormRenderer.getModel(form);

            return instance != null && ModelIKRuntime.isRotationConstrained(instance.model, form, this.modelPanel.poseEditor.groups.list.getCurrentFirst());
        });
        this.defaultPanel = this.modelPanel;

        // 1. Pose tab (bones, transforms, pose editing)
        this.registerPanel(this.defaultPanel, UIKeys.FORMS_EDITORS_MODEL_POSE, ModelForm.ICON);

        // 2. Actions tab (animations)
        this.registerPanel(new UIActionsFormPanel(this), UIKeys.FORMS_EDITORS_ACTIONS_TITLE, Icons.MORE);

        // 3. Material tab
        this.registerPanel(new UIMaterialFormPanel(this), UIKeys.FORMS_EDITORS_MATERIAL, Icons.MATERIAL);

        // 4. General tab (with Hitbox and Movement removed)
        UIGeneralFormPanel general = new UIGeneralFormPanel(this);
        this.removeHitboxAndMovement(general);
        this.registerPanel(general, UIKeys.FORMS_EDITORS_GENERAL, Icons.GEAR);

        this.generalPanel = general;

        this.defaultPanel.keys().register(Keys.FORMS_PICK_TEXTURE, () ->
        {
            if (this.view != this.modelPanel)
            {
                this.setPanel(this.modelPanel);
            }

            this.modelPanel.pick.clickItself();
        });
    }

    private void removeHitboxAndMovement(UIGeneralFormPanel general)
    {
        if (general.options != null && general.options.getChildren() != null)
        {
            for (IUIElement element : general.options.getChildren())
            {
                if (element instanceof UISection section && section.title != null)
                {
                    IKey title = section.title.label;
                    if (title != null)
                    {
                        String str = title.get();
                        if (title.equals(UIKeys.FORMS_EDITORS_GENERAL_HITBOX)
                            || title.equals(UIKeys.FORMS_EDITORS_GENERAL_SECTION_MOVEMENT)
                            || "Hitbox".equalsIgnoreCase(str)
                            || "Movement".equalsIgnoreCase(str))
                        {
                            section.setVisible(false);
                        }
                    }
                }
            }
        }
    }

    @Override
    public UIPoseEditor getPoseEditor()
    {
        return this.modelPanel.poseEditor;
    }

    @Override
    public void collectUndoData(MapType data)
    {
        super.collectUndoData(data);

        data.put("bones", DataStorageUtils.stringListToData(this.modelPanel.poseEditor.groups.list.getCurrent()));
    }

    @Override
    public void applyUndoData(MapType data)
    {
        super.applyUndoData(data);

        if (data.has("bones"))
        {
            this.modelPanel.poseEditor.restoreSelection(DataStorageUtils.stringListFromData(data.get("bones")));
        }
    }
}
