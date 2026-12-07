package com.bbsvfx.vfx;

import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.utils.icons.Icon;

/**
 * Server-safe {@link Icon} descriptors for the BBS VFX Addon and VFX Editor UI.
 */
public final class VfxIcons
{
    public static final Icon ADDON = new Icon(
        Link.create("bbsvfx:textures/gui/addon_icon.png"),
        "bbsvfx_addon",
        0, 0, 16, 16, 16, 16
    );

    public static final Icon VFX_EDITOR = new Icon(
        Link.create("bbsvfx:textures/gui/vfx_editor.png"),
        "bbsvfx_editor",
        0, 0, 18, 18, 18, 18
    );

    private VfxIcons()
    {}
}
