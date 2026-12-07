package com.bbsvfx.vfx;

import com.bbsvfx.vfx.loader.VfxAssetManager;
import com.bbsvfx.vfx.model.VfxEffectDef;
import com.bbsvfx.vfx.model.VfxEmitterDef;
import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.settings.values.base.BaseValue;
import mchorse.bbs_mod.settings.values.core.ValueColor;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.settings.values.numeric.ValueBoolean;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.ui.utils.icons.Icon;
import mchorse.bbs_mod.utils.colors.Color;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Form representing a Unity/BBS VFX effect, registered in the Miscellaneous category.
 */
public class VfxForm extends Form
{
    public static final Icon ICON = VfxIcons.VFX_EDITOR;

    public static final String EMITTER_PREFIX = "vfx_em.";
    public static final String EMITTER_ACTIVE_SUFFIX = ".active";
    public static final String EMITTER_RATE_SUFFIX = ".rate";
    public static final String EMITTER_SCALE_SUFFIX = ".scale";
    public static final String EMITTER_SPEED_SUFFIX = ".speed";

    public final ValueString effect = new ValueString("effect", "");
    public final ValueBoolean playing = new ValueBoolean("playing", true);
    public final ValueFloat speed = new ValueFloat("speed", 1F);
    public final ValueFloat scale = new ValueFloat("scale", 1F);
    public final ValueFloat intensity = new ValueFloat("intensity", 1F);
    public final ValueFloat emission = new ValueFloat("emission", 1F);
    public final ValueColor tint = new ValueColor("tint", new Color(1F, 1F, 1F, 1F));
    public final ValueFloat burst = new ValueFloat("burst", 0F);

    private final Map<String, EmitterControls> emitterControls = new LinkedHashMap<>();
    private final Map<String, EmitterControls> emitterBySafeId = new HashMap<>();

    public VfxForm()
    {
        super();

        this.shaderShadow.set(false);
        this.lighting.invisible();
        this.overlayColor.invisible();
        this.effect.invisible();
        this.add(this.effect);
        this.add(this.playing);
        this.add(this.speed);
        this.add(this.scale);
        this.add(this.intensity);
        this.add(this.emission);
        this.add(this.tint);
        this.add(this.burst);
    }

    @Override
    public void postNotify(BaseValue value, int flag)
    {
        if (value == this.effect)
        {
            this.ensureEmitterControls();
        }

        super.postNotify(value, flag);
    }

    /**
     * Synchronizes dynamic per-emitter override properties with the currently selected effect so
     * every emitter's active/rate/scale/speed can be keyframed directly on the Replay timeline.
     */
    public void ensureEmitterControls()
    {
        this.ensureEmitterControlsForEffect(this.effect.get(), false);
    }

    public Map<String, EmitterControls> getEmitterControls()
    {
        return Collections.unmodifiableMap(this.emitterControls);
    }

    public EmitterControls getEmitterControls(String emitterName)
    {
        return emitterName == null ? null : this.emitterControls.get(emitterName);
    }

    private void ensureEmitterControlsForEffect(String effectId, boolean keepUnknown)
    {
        List<String> emitterNames = resolveEmitterNames(effectId);
        Set<String> activeNames = new LinkedHashSet<>(emitterNames);

        if (!keepUnknown)
        {
            List<String> toRemove = new ArrayList<>();
            for (String existing : this.emitterControls.keySet())
            {
                if (!activeNames.contains(existing))
                {
                    toRemove.add(existing);
                }
            }
            for (String key : toRemove)
            {
                EmitterControls removed = this.emitterControls.remove(key);
                if (removed != null)
                {
                    this.emitterBySafeId.remove(removed.safeId);
                    this.remove(removed.active);
                    this.remove(removed.rate);
                    this.remove(removed.scale);
                    this.remove(removed.speed);
                }
            }
        }

        Set<String> usedSafeIds = new LinkedHashSet<>(this.emitterBySafeId.keySet());
        for (String name : emitterNames)
        {
            if (name == null || name.isEmpty() || this.emitterControls.containsKey(name))
            {
                continue;
            }

            String baseSafe = sanitizeEmitterKey(name);
            String safeId = baseSafe;
            int suffix = 2;
            while (usedSafeIds.contains(safeId))
            {
                safeId = baseSafe + "_" + suffix++;
            }
            usedSafeIds.add(safeId);

            EmitterControls controls = new EmitterControls(name, safeId);
            this.registerEmitterControls(controls);
        }
    }

    private void registerEmitterControls(EmitterControls controls)
    {
        this.emitterControls.put(controls.emitterName, controls);
        this.emitterBySafeId.put(controls.safeId, controls);
        this.add(controls.active);
        this.add(controls.rate);
        this.add(controls.scale);
        this.add(controls.speed);
    }

    private static List<String> resolveEmitterNames(String effectId)
    {
        if (effectId == null || effectId.isEmpty())
        {
            return List.of();
        }

        VfxEffectMeta meta = VfxCatalog.get(effectId);
        if (meta != null && meta.emitters() != null && !meta.emitters().isEmpty())
        {
            return meta.emitters();
        }

        VfxEffectDef def = VfxAssetManager.get(effectId);
        if (def != null && def.emitters != null && !def.emitters.isEmpty())
        {
            List<String> names = new ArrayList<>(def.emitters.size());
            for (VfxEmitterDef em : def.emitters)
            {
                if (em.name != null && !em.name.isEmpty())
                {
                    names.add(em.name);
                }
            }
            return names;
        }

        return List.of();
    }

    private static String sanitizeEmitterKey(String name)
    {
        StringBuilder sb = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++)
        {
            char c = name.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '-')
            {
                sb.append(c);
            }
            else
            {
                sb.append('_');
            }
        }
        return sb.isEmpty() ? "emitter" : sb.toString();
    }

    @Override
    public void fromData(BaseType data)
    {
        if (data instanceof MapType map)
        {
            if (map.has("effect"))
            {
                String effectId = map.getString("effect");
                this.ensureEmitterControlsForEffect(effectId, false);
            }

            for (String key : map.keys())
            {
                String safeId = extractEmitterSafeId(key);
                if (safeId != null && !this.emitterBySafeId.containsKey(safeId))
                {
                    this.registerEmitterControls(new EmitterControls(safeId, safeId));
                }
            }
        }

        super.fromData(data);
        this.ensureEmitterControlsForEffect(this.effect.get(), true);
    }

    public static String extractEmitterSafeId(String propertyId)
    {
        if (propertyId == null || !propertyId.startsWith(EMITTER_PREFIX))
        {
            return null;
        }

        String rest = propertyId.substring(EMITTER_PREFIX.length());
        for (String suffix : new String[]{EMITTER_ACTIVE_SUFFIX, EMITTER_RATE_SUFFIX, EMITTER_SCALE_SUFFIX, EMITTER_SPEED_SUFFIX})
        {
            if (rest.endsWith(suffix) && rest.length() > suffix.length())
            {
                return rest.substring(0, rest.length() - suffix.length());
            }
        }
        return null;
    }

    public static String extractEmitterPropName(String propertyId)
    {
        if (propertyId == null || !propertyId.startsWith(EMITTER_PREFIX))
        {
            return null;
        }
        if (propertyId.endsWith(EMITTER_ACTIVE_SUFFIX)) return "active";
        if (propertyId.endsWith(EMITTER_RATE_SUFFIX)) return "rate";
        if (propertyId.endsWith(EMITTER_SCALE_SUFFIX)) return "scale";
        if (propertyId.endsWith(EMITTER_SPEED_SUFFIX)) return "speed";
        return null;
    }

    @Override
    protected String getDefaultDisplayName()
    {
        String id = this.effect.get();
        if (id != null && !id.isEmpty())
        {
            VfxEffectMeta meta = VfxCatalog.get(id);
            return meta != null ? meta.displayName() : id;
        }
        return "VFX";
    }

    @Override
    public Icon getIcon()
    {
        return ICON;
    }

    /**
     * Per-emitter keyframeable overrides added directly to {@link VfxForm} so BBS
     * {@code TrackCatalog} and {@code PropertyTrack} resolve them natively.
     */
    public static final class EmitterControls
    {
        public final String emitterName;
        public final String safeId;
        public final ValueBoolean active;
        public final ValueFloat rate;
        public final ValueFloat scale;
        public final ValueFloat speed;

        public EmitterControls(String emitterName, String safeId)
        {
            this.emitterName = emitterName;
            this.safeId = safeId;
            this.active = new ValueBoolean(EMITTER_PREFIX + safeId + EMITTER_ACTIVE_SUFFIX, true);
            this.rate = new ValueFloat(EMITTER_PREFIX + safeId + EMITTER_RATE_SUFFIX, 1F);
            this.scale = new ValueFloat(EMITTER_PREFIX + safeId + EMITTER_SCALE_SUFFIX, 1F);
            this.speed = new ValueFloat(EMITTER_PREFIX + safeId + EMITTER_SPEED_SUFFIX, 1F);
        }
    }
}
