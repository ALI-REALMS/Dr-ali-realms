package com.bbsvfx.vfx;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registry of available Unity VFX effects indexed by id and grouped by category/scope.
 */
public final class VfxCatalog
{
    private static final Map<String, VfxEffectMeta> EFFECTS = new LinkedHashMap<>();

    private VfxCatalog()
    {}

    public static synchronized void register(VfxEffectMeta meta)
    {
        if (meta != null && meta.id() != null && !meta.id().isEmpty())
        {
            EFFECTS.put(meta.id(), meta);
        }
    }

    public static synchronized void clearDynamicAndReseed(List<VfxEffectMeta> loaded)
    {
        EFFECTS.clear();

        if (loaded != null)
        {
            for (VfxEffectMeta meta : loaded)
            {
                register(meta);
            }
        }
    }

    public static synchronized VfxEffectMeta get(String id)
    {
        return id == null ? null : EFFECTS.get(id);
    }

    /**
     * Returns all effects matching the requested clip scope, grouped in insertion order by category.
     */
    public static synchronized Map<String, List<VfxEffectMeta>> getByCategoryForScope(String scope)
    {
        Map<String, List<VfxEffectMeta>> grouped = new LinkedHashMap<>();

        for (VfxEffectMeta meta : EFFECTS.values())
        {
            if (meta.supportsScope(scope))
            {
                grouped.computeIfAbsent(meta.category(), (k) -> new ArrayList<>()).add(meta);
            }
        }

        return Collections.unmodifiableMap(grouped);
    }
}
