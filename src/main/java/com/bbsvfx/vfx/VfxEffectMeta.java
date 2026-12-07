package com.bbsvfx.vfx;

import java.util.List;

/**
 * Lightweight descriptor of a VFX effect entry exposed to clip selection and timeline UI.
 *
 * @param id          Unique namespaced/pack identifier (e.g. {@code "hovl/character_auras/lightning_aura"}).
 * @param displayName Human-readable name displayed in the Choose Effects drawer.
 * @param targetScope Clip scope tag (e.g. {@code "replay"} for replay/power effects, {@code "world"} for environment).
 * @param category    Drawer category name (e.g. {@code "Character Auras"}, {@code "Status & Auras"}).
 * @param emitters    Ordered child emitter names used to populate per-emitter collapsible timeline groups.
 */
public record VfxEffectMeta(
    String id,
    String displayName,
    String targetScope,
    String category,
    List<String> emitters
)
{
    public static final String SCOPE_REPLAY = "replay";
    public static final String SCOPE_WORLD = "world";

    public boolean supportsScope(String scope)
    {
        return this.targetScope != null && this.targetScope.equalsIgnoreCase(scope);
    }
}
