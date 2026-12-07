package com.bbsvfx.vfx.model;

import com.bbsvfx.vfx.VfxEffectMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * Full runtime definition of one Unity VFX effect (metadata + ordered child emitters).
 */
public final class VfxEffectDef
{
    public final VfxEffectMeta meta;
    public final List<VfxEmitterDef> emitters;

    public VfxEffectDef(VfxEffectMeta meta, List<VfxEmitterDef> emitters)
    {
        this.meta = meta;
        this.emitters = emitters == null ? List.of() : List.copyOf(emitters);
    }

    public static VfxEffectMeta buildMeta(String id, String name, String scope, String category, List<VfxEmitterDef> emitters)
    {
        List<String> emitterNames = new ArrayList<>(emitters.size());

        for (VfxEmitterDef emitter : emitters)
        {
            emitterNames.add(emitter.name);
        }

        return new VfxEffectMeta(id, name, scope, category, emitterNames);
    }
}
