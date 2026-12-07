package com.bbsvfx.client.ui;

import com.bbsvfx.vfx.VfxForm;
import com.bbsvfx.vfx.VfxIcons;
import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.ui.forms.editors.forms.UIForm;

/**
 * Form editor wrapper for {@link VfxForm}.
 */
public class UIVfxForm extends UIForm<VfxForm>
{
    public UIVfxFormPanel vfxPanel;

    public UIVfxForm()
    {
        super();

        this.vfxPanel = new UIVfxFormPanel(this);
        this.defaultPanel = this.vfxPanel;

        this.registerPanel(this.vfxPanel, L10n.lang("bbsvfx.ui.vfx_editor.title"), VfxIcons.VFX_EDITOR);
        this.registerDefaultPanels();
    }
}
