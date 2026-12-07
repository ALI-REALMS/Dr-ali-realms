package com.bbsvfx.vfx.loader;

import com.bbsvfx.vfx.VfxEffectMeta;
import com.bbsvfx.vfx.model.UnityCurve;
import com.bbsvfx.vfx.model.UnityGradient;
import com.bbsvfx.vfx.model.VfxEffectDef;
import com.bbsvfx.vfx.model.VfxEmitterDef;
import com.bbsvfx.vfx.model.VfxMaterialDef;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Lossless JSON serializer/deserializer for {@link VfxEffectDef} presets ({@code .bbsvfx.json}),
 * enabling full saving, duplicating, reloading, and live deep-copying in the VFX Editor.
 */
public final class VfxJsonCodec
{
    private static final Gson GSON = new GsonBuilder()
        .setPrettyPrinting()
        .serializeSpecialFloatingPointValues()
        .create();

    private VfxJsonCodec()
    {}

    public static void write(Path target, VfxEffectDef def) throws IOException
    {
        if (target.getParent() != null)
        {
            Files.createDirectories(target.getParent());
        }
        Files.writeString(target, GSON.toJson(toJson(def)), StandardCharsets.UTF_8);
    }

    public static VfxEffectDef read(Path source) throws IOException
    {
        String txt = Files.readString(source, StandardCharsets.UTF_8);
        return fromJsonString(txt);
    }

    public static String toJsonString(VfxEffectDef def)
    {
        return GSON.toJson(toJson(def));
    }

    public static VfxEffectDef fromJsonString(String txt)
    {
        if (txt == null || txt.isBlank()) return null;
        JsonElement el = JsonParser.parseString(txt);
        return el != null && el.isJsonObject() ? fromJson(el.getAsJsonObject()) : null;
    }

    public static VfxEffectDef deepCopy(VfxEffectDef source, String newId, String newName, String newCategory)
    {
        if (source == null)
        {
            return null;
        }
        JsonObject obj = toJson(source);
        if (newId != null && !newId.isEmpty()) obj.addProperty("id", newId);
        if (newName != null && !newName.isEmpty()) obj.addProperty("name", newName);
        if (newCategory != null && !newCategory.isEmpty()) obj.addProperty("category", newCategory);
        return fromJson(obj);
    }

    public static JsonObject toJson(VfxEffectDef def)
    {
        JsonObject root = new JsonObject();
        root.addProperty("id", def.meta != null ? def.meta.id() : "bbsvfx:custom/untitled");
        root.addProperty("name", def.meta != null ? def.meta.displayName() : "Untitled");
        root.addProperty("scope", def.meta != null ? def.meta.targetScope() : VfxEffectMeta.SCOPE_REPLAY);
        root.addProperty("category", def.meta != null ? def.meta.category() : "Custom VFX");

        JsonArray emittersArr = new JsonArray();
        for (VfxEmitterDef em : def.emitters)
        {
            emittersArr.add(emitterToJson(em));
        }
        root.add("emitters", emittersArr);
        return root;
    }

    public static VfxEffectDef fromJson(JsonObject root)
    {
        if (root == null) return null;
        String id = str(root, "id", "");
        if (id.isEmpty()) return null;
        String name = str(root, "name", id);
        String scope = str(root, "scope", VfxEffectMeta.SCOPE_REPLAY);
        String category = str(root, "category", "Custom VFX");

        List<VfxEmitterDef> emitters = new ArrayList<>();
        if (root.has("emitters") && root.get("emitters").isJsonArray())
        {
            for (JsonElement el : root.getAsJsonArray("emitters"))
            {
                if (el != null && el.isJsonObject())
                {
                    emitters.add(emitterFromJson(el.getAsJsonObject()));
                }
            }
        }
        if (emitters.isEmpty())
        {
            return null;
        }
        return new VfxEffectDef(VfxEffectDef.buildMeta(id, name, scope, category, emitters), emitters);
    }

    private static JsonObject emitterToJson(VfxEmitterDef e)
    {
        JsonObject o = new JsonObject();
        o.addProperty("name", e.name);
        o.addProperty("enabled", e.enabled);
        o.add("localPos", floatsToJson(e.localPos));
        o.add("localRotQuat", floatsToJson(e.localRotQuat));
        o.add("localScale", floatsToJson(e.localScale));

        o.addProperty("duration", e.duration);
        o.addProperty("looping", e.looping);
        o.addProperty("prewarm", e.prewarm);
        o.addProperty("simulationSpeed", e.simulationSpeed);
        o.add("startDelay", curveToJson(e.startDelay));
        o.add("startLifetime", curveToJson(e.startLifetime));
        o.add("startSpeed", curveToJson(e.startSpeed));
        o.addProperty("startSize3D", e.startSize3D);
        o.add("startSize", curveToJson(e.startSize));
        o.add("startSizeY", curveToJson(e.startSizeY));
        o.add("startSizeZ", curveToJson(e.startSizeZ));
        o.addProperty("startRotation3D", e.startRotation3D);
        o.add("startRotationX", curveToJson(e.startRotationX));
        o.add("startRotationY", curveToJson(e.startRotationY));
        o.add("startRotationZ", curveToJson(e.startRotationZ));
        o.add("startColor", gradientToJson(e.startColor));
        o.add("gravityModifier", curveToJson(e.gravityModifier));
        o.addProperty("localSpace", e.localSpace);
        o.addProperty("scalingMode", e.scalingMode.name());
        o.addProperty("maxParticles", e.maxParticles);
        o.addProperty("randomSeed", e.randomSeed);
        o.addProperty("autoRandomSeed", e.autoRandomSeed);
        o.addProperty("flipRotation", e.flipRotation);

        o.addProperty("inheritVelocityEnabled", e.inheritVelocityEnabled);
        o.addProperty("inheritVelocityMode", e.inheritVelocityMode.name());
        o.add("inheritVelocityCurve", curveToJson(e.inheritVelocityCurve));

        o.addProperty("lifetimeByEmitterSpeedEnabled", e.lifetimeByEmitterSpeedEnabled);
        o.add("lifetimeByEmitterSpeedCurve", curveToJson(e.lifetimeByEmitterSpeedCurve));
        o.addProperty("lifetimeByEmitterSpeedMin", e.lifetimeByEmitterSpeedMin);
        o.addProperty("lifetimeByEmitterSpeedMax", e.lifetimeByEmitterSpeedMax);

        o.addProperty("emissionEnabled", e.emissionEnabled);
        o.add("rateOverTime", curveToJson(e.rateOverTime));
        o.add("rateOverDistance", curveToJson(e.rateOverDistance));
        JsonArray bursts = new JsonArray();
        for (VfxEmitterDef.Burst b : e.bursts)
        {
            JsonObject bo = new JsonObject();
            bo.addProperty("time", b.time);
            bo.add("count", curveToJson(b.count));
            bo.addProperty("cycleCount", b.cycleCount);
            bo.addProperty("repeatInterval", b.repeatInterval);
            bo.addProperty("probability", b.probability);
            bursts.add(bo);
        }
        o.add("bursts", bursts);

        o.addProperty("shapeEnabled", e.shapeEnabled);
        o.addProperty("shapeType", e.shapeType.name());
        o.addProperty("shapeRadius", e.shapeRadius);
        o.addProperty("shapeRadiusThickness", e.shapeRadiusThickness);
        o.addProperty("shapeAngleDeg", e.shapeAngleDeg);
        o.addProperty("shapeLength", e.shapeLength);
        o.addProperty("coneVolume", e.coneVolume);
        o.addProperty("shapeArcDeg", e.shapeArcDeg);
        o.addProperty("donutRadius", e.donutRadius);
        o.addProperty("alignToDirection", e.alignToDirection);
        o.add("shapePos", floatsToJson(e.shapePos));
        o.add("shapeRotDeg", floatsToJson(e.shapeRotDeg));
        o.add("shapeScale", floatsToJson(e.shapeScale));
        o.addProperty("randomDirectionAmount", e.randomDirectionAmount);
        o.addProperty("randomPositionAmount", e.randomPositionAmount);
        o.addProperty("sphericalDirectionAmount", e.sphericalDirectionAmount);

        o.addProperty("velocityOverLifetimeEnabled", e.velocityOverLifetimeEnabled);
        o.addProperty("velocityInWorldSpace", e.velocityInWorldSpace);
        o.add("velX", curveToJson(e.velX));
        o.add("velY", curveToJson(e.velY));
        o.add("velZ", curveToJson(e.velZ));
        o.add("orbitalX", curveToJson(e.orbitalX));
        o.add("orbitalY", curveToJson(e.orbitalY));
        o.add("orbitalZ", curveToJson(e.orbitalZ));
        o.add("orbitalOffsetX", curveToJson(e.orbitalOffsetX));
        o.add("orbitalOffsetY", curveToJson(e.orbitalOffsetY));
        o.add("orbitalOffsetZ", curveToJson(e.orbitalOffsetZ));
        o.add("radialVel", curveToJson(e.radialVel));
        o.add("velocitySpeedModifier", curveToJson(e.velocitySpeedModifier));

        o.addProperty("forceOverLifetimeEnabled", e.forceOverLifetimeEnabled);
        o.addProperty("forceInWorldSpace", e.forceInWorldSpace);
        o.add("forceX", curveToJson(e.forceX));
        o.add("forceY", curveToJson(e.forceY));
        o.add("forceZ", curveToJson(e.forceZ));

        o.addProperty("clampVelocityEnabled", e.clampVelocityEnabled);
        o.addProperty("clampVelocitySeparateAxes", e.clampVelocitySeparateAxes);
        o.addProperty("clampVelocityWorldSpace", e.clampVelocityWorldSpace);
        o.addProperty("dragByVelocity", e.dragByVelocity);
        o.addProperty("dragBySize", e.dragBySize);
        o.add("clampLimit", curveToJson(e.clampLimit));
        o.add("clampX", curveToJson(e.clampX));
        o.add("clampY", curveToJson(e.clampY));
        o.add("clampZ", curveToJson(e.clampZ));
        o.add("clampDrag", curveToJson(e.clampDrag));
        o.addProperty("clampDampen", e.clampDampen);

        o.addProperty("externalForcesEnabled", e.externalForcesEnabled);
        o.addProperty("externalForcesMultiplier", e.externalForcesMultiplier);
        o.addProperty("forceFieldEnabled", e.forceFieldEnabled);
        o.add("forceFieldDirection", floatsToJson(e.forceFieldDirection));
        o.addProperty("forceFieldRadial", e.forceFieldRadial);
        o.addProperty("forceFieldVortex", e.forceFieldVortex);
        o.addProperty("forceFieldDrag", e.forceFieldDrag);
        o.addProperty("forceFieldRange", e.forceFieldRange);

        o.addProperty("sizeOverLifetimeEnabled", e.sizeOverLifetimeEnabled);
        o.addProperty("sizeOverLifetime3D", e.sizeOverLifetime3D);
        o.add("sizeOverLifetime", curveToJson(e.sizeOverLifetime));
        o.add("sizeOverLifetimeY", curveToJson(e.sizeOverLifetimeY));
        o.add("sizeOverLifetimeZ", curveToJson(e.sizeOverLifetimeZ));

        o.addProperty("sizeBySpeedEnabled", e.sizeBySpeedEnabled);
        o.addProperty("sizeBySpeed3D", e.sizeBySpeed3D);
        o.add("sizeBySpeed", curveToJson(e.sizeBySpeed));
        o.add("sizeBySpeedY", curveToJson(e.sizeBySpeedY));
        o.add("sizeBySpeedZ", curveToJson(e.sizeBySpeedZ));
        o.addProperty("sizeBySpeedRangeMin", e.sizeBySpeedRangeMin);
        o.addProperty("sizeBySpeedRangeMax", e.sizeBySpeedRangeMax);

        o.addProperty("colorOverLifetimeEnabled", e.colorOverLifetimeEnabled);
        o.add("colorOverLifetime", gradientToJson(e.colorOverLifetime));

        o.addProperty("colorBySpeedEnabled", e.colorBySpeedEnabled);
        o.add("colorBySpeedGradient", gradientToJson(e.colorBySpeedGradient));
        o.addProperty("colorBySpeedRangeMin", e.colorBySpeedRangeMin);
        o.addProperty("colorBySpeedRangeMax", e.colorBySpeedRangeMax);

        o.addProperty("rotationOverLifetimeEnabled", e.rotationOverLifetimeEnabled);
        o.addProperty("rotationOverLifetime3D", e.rotationOverLifetime3D);
        o.add("rotationOverLifetimeX", curveToJson(e.rotationOverLifetimeX));
        o.add("rotationOverLifetimeY", curveToJson(e.rotationOverLifetimeY));
        o.add("rotationOverLifetimeZ", curveToJson(e.rotationOverLifetimeZ));

        o.addProperty("rotationBySpeedEnabled", e.rotationBySpeedEnabled);
        o.add("rotationBySpeed", curveToJson(e.rotationBySpeed));
        o.addProperty("rotationBySpeedRangeMin", e.rotationBySpeedRangeMin);
        o.addProperty("rotationBySpeedRangeMax", e.rotationBySpeedRangeMax);

        o.addProperty("collisionEnabled", e.collisionEnabled);
        o.add("collisionBounce", curveToJson(e.collisionBounce));
        o.add("collisionDampen", curveToJson(e.collisionDampen));
        o.add("collisionLifetimeLoss", curveToJson(e.collisionLifetimeLoss));
        o.addProperty("collisionRadiusScale", e.collisionRadiusScale);
        o.addProperty("collisionMinSpeed", e.collisionMinSpeed);
        o.addProperty("collisionMaxSpeed", Float.isFinite(e.collisionMaxSpeed) ? e.collisionMaxSpeed : 1e9F);

        o.addProperty("noiseEnabled", e.noiseEnabled);
        o.add("noiseStrength", curveToJson(e.noiseStrength));
        o.addProperty("noiseFrequency", e.noiseFrequency);
        o.add("noiseScrollSpeed", curveToJson(e.noiseScrollSpeed));
        o.addProperty("noiseOctaves", e.noiseOctaves);
        o.addProperty("noiseOctaveMultiplier", e.noiseOctaveMultiplier);
        o.addProperty("noiseOctaveScale", e.noiseOctaveScale);
        o.addProperty("noiseDamping", e.noiseDamping);
        o.addProperty("noisePositionAmount", e.noisePositionAmount);

        o.addProperty("customDataEnabled", e.customDataEnabled);
        o.addProperty("customDataMode0", e.customDataMode0);
        o.add("customDataX", curveToJson(e.customDataX));
        o.add("customDataY", curveToJson(e.customDataY));
        o.add("customDataZ", curveToJson(e.customDataZ));
        o.add("customDataW", curveToJson(e.customDataW));

        o.addProperty("uvAnimEnabled", e.uvAnimEnabled);
        o.addProperty("tilesX", e.tilesX);
        o.addProperty("tilesY", e.tilesY);
        o.add("uvFrameOverTime", curveToJson(e.uvFrameOverTime));
        o.add("uvStartFrame", curveToJson(e.uvStartFrame));
        o.addProperty("uvCycles", e.uvCycles);
        o.addProperty("uvSingleRow", e.uvSingleRow);
        o.addProperty("uvRowMode", e.uvRowMode);
        o.addProperty("uvRowIndex", e.uvRowIndex);
        o.addProperty("uvTimeMode", e.uvTimeMode);
        o.addProperty("uvFps", e.uvFps);
        o.addProperty("uvSpeedMin", e.uvSpeedMin);
        o.addProperty("uvSpeedMax", e.uvSpeedMax);
        o.addProperty("uvFlipU", e.uvFlipU);
        o.addProperty("uvFlipV", e.uvFlipV);

        o.addProperty("trailEnabled", e.trailEnabled);
        o.addProperty("trailMode", e.trailMode.name());
        o.addProperty("trailRatio", e.trailRatio);
        o.addProperty("trailRibbonCount", e.trailRibbonCount);
        o.addProperty("trailSplitSubEmitterRibbons", e.trailSplitSubEmitterRibbons);
        o.addProperty("trailWorldSpace", e.trailWorldSpace);
        o.addProperty("trailInheritParticleColor", e.trailInheritParticleColor);
        o.add("trailLifetime", curveToJson(e.trailLifetime));
        o.add("trailWidthOverTrail", curveToJson(e.trailWidthOverTrail));
        o.add("trailColorOverLifetime", gradientToJson(e.trailColorOverLifetime));
        o.add("trailColorOverTrail", gradientToJson(e.trailColorOverTrail));
        o.addProperty("trailMinVertexDistance", e.trailMinVertexDistance);
        o.addProperty("trailDieWithParticles", e.trailDieWithParticles);

        o.addProperty("isSubEmitter", e.isSubEmitter);
        JsonArray subs = new JsonArray();
        for (VfxEmitterDef.SubEmitterBinding sb : e.subEmitters)
        {
            JsonObject so = new JsonObject();
            so.addProperty("type", sb.type);
            so.addProperty("targetEmitterIndex", sb.targetEmitterIndex);
            so.addProperty("probability", sb.probability);
            subs.add(so);
        }
        o.add("subEmitters", subs);

        o.addProperty("renderMode", e.renderMode.name());
        o.addProperty("renderAlignment", e.renderAlignment.name());
        o.addProperty("meshName", e.meshName);
        JsonArray meshVars = new JsonArray();
        for (String v : e.meshVariants) meshVars.add(v);
        o.add("meshVariants", meshVars);
        o.addProperty("lengthScale", e.lengthScale);
        o.addProperty("velocityScale", e.velocityScale);
        o.addProperty("cameraVelocityScale", e.cameraVelocityScale);
        o.addProperty("normalDirection", e.normalDirection);
        o.addProperty("minParticleSize", e.minParticleSize);
        o.addProperty("maxParticleSize", e.maxParticleSize);
        o.addProperty("sortMode", e.sortMode.name());
        o.addProperty("sortingFudge", e.sortingFudge);
        o.addProperty("sortingOrder", e.sortingOrder);
        o.add("pivot", floatsToJson(e.pivot));
        o.add("flip", floatsToJson(e.flip));

        o.add("material", materialToJson(e.material));
        if (e.trailMaterial != null)
        {
            o.add("trailMaterial", materialToJson(e.trailMaterial));
        }
        return o;
    }

    private static VfxEmitterDef emitterFromJson(JsonObject o)
    {
        VfxEmitterDef e = new VfxEmitterDef();
        e.name = str(o, "name", "Emitter");
        e.enabled = bool(o, "enabled", true);
        readFloats(o, "localPos", e.localPos);
        readFloats(o, "localRotQuat", e.localRotQuat);
        readFloats(o, "localScale", e.localScale);

        e.duration = flt(o, "duration", 5F);
        e.looping = bool(o, "looping", true);
        e.prewarm = bool(o, "prewarm", false);
        e.simulationSpeed = flt(o, "simulationSpeed", 1F);
        if (o.has("startDelay")) e.startDelay = curveFromJson(o.getAsJsonObject("startDelay"), 0F);
        if (o.has("startLifetime")) e.startLifetime = curveFromJson(o.getAsJsonObject("startLifetime"), 1F);
        if (o.has("startSpeed")) e.startSpeed = curveFromJson(o.getAsJsonObject("startSpeed"), 1F);
        e.startSize3D = bool(o, "startSize3D", false);
        if (o.has("startSize")) e.startSize = curveFromJson(o.getAsJsonObject("startSize"), 0.35F);
        if (o.has("startSizeY")) e.startSizeY = curveFromJson(o.getAsJsonObject("startSizeY"), 0.35F);
        if (o.has("startSizeZ")) e.startSizeZ = curveFromJson(o.getAsJsonObject("startSizeZ"), 0.35F);
        e.startRotation3D = bool(o, "startRotation3D", false);
        if (o.has("startRotationX")) e.startRotationX = curveFromJson(o.getAsJsonObject("startRotationX"), 0F);
        if (o.has("startRotationY")) e.startRotationY = curveFromJson(o.getAsJsonObject("startRotationY"), 0F);
        if (o.has("startRotationZ")) e.startRotationZ = curveFromJson(o.getAsJsonObject("startRotationZ"), 0F);
        if (o.has("startColor")) e.startColor = gradientFromJson(o.getAsJsonObject("startColor"));
        if (o.has("gravityModifier")) e.gravityModifier = curveFromJson(o.getAsJsonObject("gravityModifier"), 0F);
        e.localSpace = bool(o, "localSpace", true);
        try { e.scalingMode = VfxEmitterDef.ScalingMode.valueOf(str(o, "scalingMode", "LOCAL")); } catch (Exception ignored) {}
        e.maxParticles = integer(o, "maxParticles", 500);
        e.randomSeed = o.has("randomSeed") ? o.get("randomSeed").getAsLong() : 0L;
        e.autoRandomSeed = bool(o, "autoRandomSeed", true);
        e.flipRotation = flt(o, "flipRotation", 0F);

        e.inheritVelocityEnabled = bool(o, "inheritVelocityEnabled", false);
        try { e.inheritVelocityMode = VfxEmitterDef.InheritVelocityMode.valueOf(str(o, "inheritVelocityMode", "INITIAL")); } catch (Exception ignored) {}
        if (o.has("inheritVelocityCurve")) e.inheritVelocityCurve = curveFromJson(o.getAsJsonObject("inheritVelocityCurve"), 0F);

        e.lifetimeByEmitterSpeedEnabled = bool(o, "lifetimeByEmitterSpeedEnabled", false);
        if (o.has("lifetimeByEmitterSpeedCurve")) e.lifetimeByEmitterSpeedCurve = curveFromJson(o.getAsJsonObject("lifetimeByEmitterSpeedCurve"), 1F);
        e.lifetimeByEmitterSpeedMin = flt(o, "lifetimeByEmitterSpeedMin", 0F);
        e.lifetimeByEmitterSpeedMax = flt(o, "lifetimeByEmitterSpeedMax", 1F);

        e.emissionEnabled = bool(o, "emissionEnabled", true);
        if (o.has("rateOverTime")) e.rateOverTime = curveFromJson(o.getAsJsonObject("rateOverTime"), 10F);
        if (o.has("rateOverDistance")) e.rateOverDistance = curveFromJson(o.getAsJsonObject("rateOverDistance"), 0F);
        if (o.has("bursts") && o.get("bursts").isJsonArray())
        {
            for (JsonElement el : o.getAsJsonArray("bursts"))
            {
                if (!el.isJsonObject()) continue;
                JsonObject bo = el.getAsJsonObject();
                VfxEmitterDef.Burst b = new VfxEmitterDef.Burst();
                b.time = flt(bo, "time", 0F);
                if (bo.has("count")) b.count = curveFromJson(bo.getAsJsonObject("count"), 10F);
                b.cycleCount = integer(bo, "cycleCount", 1);
                b.repeatInterval = Math.max(0.01F, flt(bo, "repeatInterval", 0.01F));
                b.probability = flt(bo, "probability", 1F);
                e.bursts.add(b);
            }
        }

        e.shapeEnabled = bool(o, "shapeEnabled", true);
        try { e.shapeType = VfxEmitterDef.ShapeType.valueOf(str(o, "shapeType", "SPHERE")); } catch (Exception ignored) {}
        e.shapeRadius = flt(o, "shapeRadius", 0.5F);
        e.shapeRadiusThickness = flt(o, "shapeRadiusThickness", 1F);
        e.shapeAngleDeg = flt(o, "shapeAngleDeg", 25F);
        e.shapeLength = flt(o, "shapeLength", 1F);
        e.coneVolume = bool(o, "coneVolume", false);
        e.shapeArcDeg = flt(o, "shapeArcDeg", 360F);
        e.donutRadius = flt(o, "donutRadius", 0.2F);
        e.alignToDirection = bool(o, "alignToDirection", false);
        readFloats(o, "shapePos", e.shapePos);
        readFloats(o, "shapeRotDeg", e.shapeRotDeg);
        readFloats(o, "shapeScale", e.shapeScale);
        e.randomDirectionAmount = flt(o, "randomDirectionAmount", 0F);
        e.randomPositionAmount = flt(o, "randomPositionAmount", 0F);
        e.sphericalDirectionAmount = flt(o, "sphericalDirectionAmount", 0F);

        e.velocityOverLifetimeEnabled = bool(o, "velocityOverLifetimeEnabled", false);
        e.velocityInWorldSpace = bool(o, "velocityInWorldSpace", false);
        if (o.has("velX")) e.velX = curveFromJson(o.getAsJsonObject("velX"), 0F);
        if (o.has("velY")) e.velY = curveFromJson(o.getAsJsonObject("velY"), 0F);
        if (o.has("velZ")) e.velZ = curveFromJson(o.getAsJsonObject("velZ"), 0F);
        if (o.has("orbitalX")) e.orbitalX = curveFromJson(o.getAsJsonObject("orbitalX"), 0F);
        if (o.has("orbitalY")) e.orbitalY = curveFromJson(o.getAsJsonObject("orbitalY"), 0F);
        if (o.has("orbitalZ")) e.orbitalZ = curveFromJson(o.getAsJsonObject("orbitalZ"), 0F);
        if (o.has("orbitalOffsetX")) e.orbitalOffsetX = curveFromJson(o.getAsJsonObject("orbitalOffsetX"), 0F);
        if (o.has("orbitalOffsetY")) e.orbitalOffsetY = curveFromJson(o.getAsJsonObject("orbitalOffsetY"), 0F);
        if (o.has("orbitalOffsetZ")) e.orbitalOffsetZ = curveFromJson(o.getAsJsonObject("orbitalOffsetZ"), 0F);
        if (o.has("radialVel")) e.radialVel = curveFromJson(o.getAsJsonObject("radialVel"), 0F);
        if (o.has("velocitySpeedModifier")) e.velocitySpeedModifier = curveFromJson(o.getAsJsonObject("velocitySpeedModifier"), 1F);

        e.forceOverLifetimeEnabled = bool(o, "forceOverLifetimeEnabled", false);
        e.forceInWorldSpace = bool(o, "forceInWorldSpace", false);
        if (o.has("forceX")) e.forceX = curveFromJson(o.getAsJsonObject("forceX"), 0F);
        if (o.has("forceY")) e.forceY = curveFromJson(o.getAsJsonObject("forceY"), 0F);
        if (o.has("forceZ")) e.forceZ = curveFromJson(o.getAsJsonObject("forceZ"), 0F);

        e.clampVelocityEnabled = bool(o, "clampVelocityEnabled", false);
        e.clampVelocitySeparateAxes = bool(o, "clampVelocitySeparateAxes", false);
        e.clampVelocityWorldSpace = bool(o, "clampVelocityWorldSpace", false);
        e.dragByVelocity = bool(o, "dragByVelocity", false);
        e.dragBySize = bool(o, "dragBySize", false);
        if (o.has("clampLimit")) e.clampLimit = curveFromJson(o.getAsJsonObject("clampLimit"), 1F);
        if (o.has("clampX")) e.clampX = curveFromJson(o.getAsJsonObject("clampX"), 1F);
        if (o.has("clampY")) e.clampY = curveFromJson(o.getAsJsonObject("clampY"), 1F);
        if (o.has("clampZ")) e.clampZ = curveFromJson(o.getAsJsonObject("clampZ"), 1F);
        if (o.has("clampDrag")) e.clampDrag = curveFromJson(o.getAsJsonObject("clampDrag"), 0F);
        e.clampDampen = flt(o, "clampDampen", 0.1F);

        e.externalForcesEnabled = bool(o, "externalForcesEnabled", false);
        e.externalForcesMultiplier = flt(o, "externalForcesMultiplier", 1F);
        e.forceFieldEnabled = bool(o, "forceFieldEnabled", false);
        readFloats(o, "forceFieldDirection", e.forceFieldDirection);
        e.forceFieldRadial = flt(o, "forceFieldRadial", 0F);
        e.forceFieldVortex = flt(o, "forceFieldVortex", 0F);
        e.forceFieldDrag = flt(o, "forceFieldDrag", 0F);
        e.forceFieldRange = flt(o, "forceFieldRange", 6F);

        e.sizeOverLifetimeEnabled = bool(o, "sizeOverLifetimeEnabled", false);
        e.sizeOverLifetime3D = bool(o, "sizeOverLifetime3D", false);
        if (o.has("sizeOverLifetime")) e.sizeOverLifetime = curveFromJson(o.getAsJsonObject("sizeOverLifetime"), 1F);
        if (o.has("sizeOverLifetimeY")) e.sizeOverLifetimeY = curveFromJson(o.getAsJsonObject("sizeOverLifetimeY"), 1F);
        if (o.has("sizeOverLifetimeZ")) e.sizeOverLifetimeZ = curveFromJson(o.getAsJsonObject("sizeOverLifetimeZ"), 1F);

        e.sizeBySpeedEnabled = bool(o, "sizeBySpeedEnabled", false);
        e.sizeBySpeed3D = bool(o, "sizeBySpeed3D", false);
        if (o.has("sizeBySpeed")) e.sizeBySpeed = curveFromJson(o.getAsJsonObject("sizeBySpeed"), 1F);
        if (o.has("sizeBySpeedY")) e.sizeBySpeedY = curveFromJson(o.getAsJsonObject("sizeBySpeedY"), 1F);
        if (o.has("sizeBySpeedZ")) e.sizeBySpeedZ = curveFromJson(o.getAsJsonObject("sizeBySpeedZ"), 1F);
        e.sizeBySpeedRangeMin = flt(o, "sizeBySpeedRangeMin", 0F);
        e.sizeBySpeedRangeMax = flt(o, "sizeBySpeedRangeMax", 1F);

        e.colorOverLifetimeEnabled = bool(o, "colorOverLifetimeEnabled", false);
        if (o.has("colorOverLifetime")) e.colorOverLifetime = gradientFromJson(o.getAsJsonObject("colorOverLifetime"));

        e.colorBySpeedEnabled = bool(o, "colorBySpeedEnabled", false);
        if (o.has("colorBySpeedGradient")) e.colorBySpeedGradient = gradientFromJson(o.getAsJsonObject("colorBySpeedGradient"));
        e.colorBySpeedRangeMin = flt(o, "colorBySpeedRangeMin", 0F);
        e.colorBySpeedRangeMax = flt(o, "colorBySpeedRangeMax", 1F);

        e.rotationOverLifetimeEnabled = bool(o, "rotationOverLifetimeEnabled", false);
        e.rotationOverLifetime3D = bool(o, "rotationOverLifetime3D", false);
        if (o.has("rotationOverLifetimeX")) e.rotationOverLifetimeX = curveFromJson(o.getAsJsonObject("rotationOverLifetimeX"), 0F);
        if (o.has("rotationOverLifetimeY")) e.rotationOverLifetimeY = curveFromJson(o.getAsJsonObject("rotationOverLifetimeY"), 0F);
        if (o.has("rotationOverLifetimeZ")) e.rotationOverLifetimeZ = curveFromJson(o.getAsJsonObject("rotationOverLifetimeZ"), 0F);

        e.rotationBySpeedEnabled = bool(o, "rotationBySpeedEnabled", false);
        if (o.has("rotationBySpeed")) e.rotationBySpeed = curveFromJson(o.getAsJsonObject("rotationBySpeed"), 0F);
        e.rotationBySpeedRangeMin = flt(o, "rotationBySpeedRangeMin", 0F);
        e.rotationBySpeedRangeMax = flt(o, "rotationBySpeedRangeMax", 1F);

        e.collisionEnabled = bool(o, "collisionEnabled", false);
        if (o.has("collisionBounce")) e.collisionBounce = curveFromJson(o.getAsJsonObject("collisionBounce"), 0.35F);
        if (o.has("collisionDampen")) e.collisionDampen = curveFromJson(o.getAsJsonObject("collisionDampen"), 0.25F);
        if (o.has("collisionLifetimeLoss")) e.collisionLifetimeLoss = curveFromJson(o.getAsJsonObject("collisionLifetimeLoss"), 0F);
        e.collisionRadiusScale = flt(o, "collisionRadiusScale", 1F);
        e.collisionMinSpeed = flt(o, "collisionMinSpeed", 0F);
        float maxCol = flt(o, "collisionMaxSpeed", Float.POSITIVE_INFINITY);
        e.collisionMaxSpeed = maxCol >= 1e8F ? Float.POSITIVE_INFINITY : maxCol;

        e.noiseEnabled = bool(o, "noiseEnabled", false);
        if (o.has("noiseStrength")) e.noiseStrength = curveFromJson(o.getAsJsonObject("noiseStrength"), 0F);
        e.noiseFrequency = flt(o, "noiseFrequency", 0.5F);
        if (o.has("noiseScrollSpeed")) e.noiseScrollSpeed = curveFromJson(o.getAsJsonObject("noiseScrollSpeed"), 0F);
        e.noiseOctaves = integer(o, "noiseOctaves", 1);
        e.noiseOctaveMultiplier = flt(o, "noiseOctaveMultiplier", 0.5F);
        e.noiseOctaveScale = flt(o, "noiseOctaveScale", 2F);
        e.noiseDamping = bool(o, "noiseDamping", true);
        e.noisePositionAmount = flt(o, "noisePositionAmount", 1F);

        e.customDataEnabled = bool(o, "customDataEnabled", false);
        e.customDataMode0 = integer(o, "customDataMode0", 0);
        if (o.has("customDataX")) e.customDataX = curveFromJson(o.getAsJsonObject("customDataX"), 0F);
        if (o.has("customDataY")) e.customDataY = curveFromJson(o.getAsJsonObject("customDataY"), 0F);
        if (o.has("customDataZ")) e.customDataZ = curveFromJson(o.getAsJsonObject("customDataZ"), 0F);
        if (o.has("customDataW")) e.customDataW = curveFromJson(o.getAsJsonObject("customDataW"), 0F);

        e.uvAnimEnabled = bool(o, "uvAnimEnabled", false);
        e.tilesX = Math.max(1, integer(o, "tilesX", 1));
        e.tilesY = Math.max(1, integer(o, "tilesY", 1));
        if (o.has("uvFrameOverTime")) e.uvFrameOverTime = curveFromJson(o.getAsJsonObject("uvFrameOverTime"), 0F);
        if (o.has("uvStartFrame")) e.uvStartFrame = curveFromJson(o.getAsJsonObject("uvStartFrame"), 0F);
        e.uvCycles = Math.max(1, integer(o, "uvCycles", 1));
        e.uvSingleRow = bool(o, "uvSingleRow", false);
        e.uvRowMode = integer(o, "uvRowMode", 0);
        e.uvRowIndex = integer(o, "uvRowIndex", 0);
        e.uvTimeMode = integer(o, "uvTimeMode", 0);
        e.uvFps = flt(o, "uvFps", 30F);
        e.uvSpeedMin = flt(o, "uvSpeedMin", 0F);
        e.uvSpeedMax = flt(o, "uvSpeedMax", 1F);
        e.uvFlipU = bool(o, "uvFlipU", false);
        e.uvFlipV = bool(o, "uvFlipV", false);

        e.trailEnabled = bool(o, "trailEnabled", false);
        try { e.trailMode = VfxEmitterDef.TrailMode.valueOf(str(o, "trailMode", "PER_PARTICLE")); } catch (Exception ignored) {}
        e.trailRatio = flt(o, "trailRatio", 1F);
        e.trailRibbonCount = Math.max(1, integer(o, "trailRibbonCount", 1));
        e.trailSplitSubEmitterRibbons = bool(o, "trailSplitSubEmitterRibbons", false);
        e.trailWorldSpace = bool(o, "trailWorldSpace", true);
        e.trailInheritParticleColor = bool(o, "trailInheritParticleColor", true);
        if (o.has("trailLifetime")) e.trailLifetime = curveFromJson(o.getAsJsonObject("trailLifetime"), 0.35F);
        if (o.has("trailWidthOverTrail")) e.trailWidthOverTrail = curveFromJson(o.getAsJsonObject("trailWidthOverTrail"), 1F);
        if (o.has("trailColorOverLifetime")) e.trailColorOverLifetime = gradientFromJson(o.getAsJsonObject("trailColorOverLifetime"));
        if (o.has("trailColorOverTrail")) e.trailColorOverTrail = gradientFromJson(o.getAsJsonObject("trailColorOverTrail"));
        e.trailMinVertexDistance = flt(o, "trailMinVertexDistance", 0.12F);
        e.trailDieWithParticles = bool(o, "trailDieWithParticles", true);

        e.isSubEmitter = bool(o, "isSubEmitter", false);
        if (o.has("subEmitters") && o.get("subEmitters").isJsonArray())
        {
            for (JsonElement el : o.getAsJsonArray("subEmitters"))
            {
                if (!el.isJsonObject()) continue;
                JsonObject so = el.getAsJsonObject();
                VfxEmitterDef.SubEmitterBinding sb = new VfxEmitterDef.SubEmitterBinding();
                sb.type = integer(so, "type", 0);
                sb.targetEmitterIndex = integer(so, "targetEmitterIndex", -1);
                sb.probability = flt(so, "probability", 1F);
                e.subEmitters.add(sb);
            }
        }

        try { e.renderMode = VfxEmitterDef.RenderMode.valueOf(str(o, "renderMode", "BILLBOARD")); } catch (Exception ignored) {}
        try { e.renderAlignment = VfxEmitterDef.RenderAlignment.valueOf(str(o, "renderAlignment", "VIEW")); } catch (Exception ignored) {}
        e.meshName = str(o, "meshName", "quad");
        if (o.has("meshVariants") && o.get("meshVariants").isJsonArray())
        {
            for (JsonElement el : o.getAsJsonArray("meshVariants")) e.meshVariants.add(el.getAsString());
        }
        e.lengthScale = flt(o, "lengthScale", 2F);
        e.velocityScale = flt(o, "velocityScale", 0F);
        e.cameraVelocityScale = flt(o, "cameraVelocityScale", 0F);
        e.normalDirection = flt(o, "normalDirection", 1F);
        e.minParticleSize = flt(o, "minParticleSize", 0F);
        e.maxParticleSize = flt(o, "maxParticleSize", 8F);
        try { e.sortMode = VfxEmitterDef.SortMode.valueOf(str(o, "sortMode", "AUTO")); } catch (Exception ignored) {}
        e.sortingFudge = flt(o, "sortingFudge", 0F);
        e.sortingOrder = integer(o, "sortingOrder", 0);
        readFloats(o, "pivot", e.pivot);
        readFloats(o, "flip", e.flip);

        if (o.has("material") && o.get("material").isJsonObject())
        {
            e.material = materialFromJson(o.getAsJsonObject("material"));
        }
        if (o.has("trailMaterial") && o.get("trailMaterial").isJsonObject())
        {
            e.trailMaterial = materialFromJson(o.getAsJsonObject("trailMaterial"));
        }
        return e;
    }

    private static JsonObject materialToJson(VfxMaterialDef m)
    {
        JsonObject o = new JsonObject();
        o.addProperty("name", m.name);
        o.addProperty("textureSource", m.textureSource);
        if (m.lutTextureSource != null) o.addProperty("lutTextureSource", m.lutTextureSource);
        o.addProperty("zapLut", m.zapLut);
        o.addProperty("lutAmplitude", m.lutAmplitude);
        o.addProperty("lutOffset", m.lutOffset);
        o.addProperty("textureMultiply", m.textureMultiply);
        o.addProperty("erosionEnabled", m.erosionEnabled);
        o.addProperty("zapErosion", m.zapErosion);
        o.addProperty("erosionSmoothness", m.erosionSmoothness);
        o.addProperty("textureLerp", m.textureLerp);
        o.addProperty("lutErosion", m.lutErosion);
        o.addProperty("lutErosionOffset", m.lutErosionOffset);
        o.addProperty("lutErosionSmoothness", m.lutErosionSmoothness);
        o.addProperty("legacyParticleScale", m.legacyParticleScale);
        o.addProperty("blendMode", m.blendMode.name());
        o.addProperty("explicitBlend", m.explicitBlend);
        o.addProperty("premultipliedAlpha", m.premultipliedAlpha);
        o.addProperty("oneOneAdditive", m.oneOneAdditive);
        o.addProperty("alphaCutoff", m.alphaCutoff);
        o.add("tint", floatsToJson(m.tint));
        o.addProperty("uvScaleX", m.uvScaleX);
        o.addProperty("uvScaleY", m.uvScaleY);
        o.addProperty("uvOffsetX", m.uvOffsetX);
        o.addProperty("uvOffsetY", m.uvOffsetY);
        o.addProperty("uvFlowX", m.uvFlowX);
        o.addProperty("uvFlowY", m.uvFlowY);
        o.addProperty("hdrBrightness", m.hdrBrightness);
        o.addProperty("emissionStrength", m.emissionStrength);
        o.addProperty("zWrite", m.zWrite);
        o.addProperty("doubleSided", m.doubleSided);
        o.addProperty("softParticlesEnabled", m.softParticlesEnabled);
        o.addProperty("softParticlesNearFade", m.softParticlesNearFade);
        o.addProperty("softParticlesFarFade", m.softParticlesFarFade);
        o.addProperty("cameraFadingEnabled", m.cameraFadingEnabled);
        o.addProperty("cameraFadeNear", m.cameraFadeNear);
        o.addProperty("cameraFadeFar", Float.isFinite(m.cameraFadeFar) ? m.cameraFadeFar : 1000F);
        return o;
    }

    private static VfxMaterialDef materialFromJson(JsonObject o)
    {
        VfxMaterialDef m = new VfxMaterialDef();
        m.name = str(o, "name", "default");
        m.textureSource = str(o, "textureSource", m.textureSource);
        if (o.has("lutTextureSource") && !o.get("lutTextureSource").isJsonNull())
        {
            m.lutTextureSource = o.get("lutTextureSource").getAsString();
        }
        m.zapLut = bool(o, "zapLut", false);
        m.lutAmplitude = flt(o, "lutAmplitude", 1F);
        m.lutOffset = flt(o, "lutOffset", 0F);
        m.textureMultiply = flt(o, "textureMultiply", 0F);
        m.erosionEnabled = bool(o, "erosionEnabled", false);
        m.zapErosion = bool(o, "zapErosion", false);
        m.erosionSmoothness = Math.max(0.001F, flt(o, "erosionSmoothness", 0.01F));
        m.textureLerp = flt(o, "textureLerp", 0F);
        m.lutErosion = flt(o, "lutErosion", 0F);
        m.lutErosionOffset = flt(o, "lutErosionOffset", 0F);
        m.lutErosionSmoothness = Math.max(0.001F, flt(o, "lutErosionSmoothness", 0.01F));
        m.legacyParticleScale = bool(o, "legacyParticleScale", false);
        try { m.blendMode = VfxMaterialDef.BlendMode.valueOf(str(o, "blendMode", "ADDITIVE")); } catch (Exception ignored) {}
        m.explicitBlend = bool(o, "explicitBlend", true);
        m.premultipliedAlpha = bool(o, "premultipliedAlpha", false);
        m.oneOneAdditive = bool(o, "oneOneAdditive", false);
        m.alphaCutoff = flt(o, "alphaCutoff", 0.002F);
        readFloats(o, "tint", m.tint);
        m.uvScaleX = flt(o, "uvScaleX", 1F);
        m.uvScaleY = flt(o, "uvScaleY", 1F);
        m.uvOffsetX = flt(o, "uvOffsetX", 0F);
        m.uvOffsetY = flt(o, "uvOffsetY", 0F);
        m.uvFlowX = flt(o, "uvFlowX", 0F);
        m.uvFlowY = flt(o, "uvFlowY", 0F);
        m.hdrBrightness = flt(o, "hdrBrightness", 1F);
        m.emissionStrength = flt(o, "emissionStrength", 1F);
        m.zWrite = bool(o, "zWrite", false);
        m.doubleSided = bool(o, "doubleSided", true);
        m.softParticlesEnabled = bool(o, "softParticlesEnabled", false);
        m.softParticlesNearFade = flt(o, "softParticlesNearFade", 0F);
        m.softParticlesFarFade = flt(o, "softParticlesFarFade", 1F);
        m.cameraFadingEnabled = bool(o, "cameraFadingEnabled", false);
        m.cameraFadeNear = flt(o, "cameraFadeNear", 0F);
        m.cameraFadeFar = flt(o, "cameraFadeFar", 1000F);
        return m;
    }

    private static JsonObject curveToJson(UnityCurve c)
    {
        JsonObject o = new JsonObject();
        o.addProperty("mode", c.mode);
        o.addProperty("scalar", c.scalar);
        o.addProperty("minScalar", c.minScalar);
        o.add("maxCurve", animCurveToJson(c.maxCurve));
        o.add("minCurve", animCurveToJson(c.minCurve));
        return o;
    }

    private static UnityCurve curveFromJson(JsonObject o, float defScalar)
    {
        UnityCurve c = new UnityCurve();
        if (o == null) return UnityCurve.constant(defScalar);
        c.mode = integer(o, "mode", 0);
        c.scalar = flt(o, "scalar", defScalar);
        c.minScalar = flt(o, "minScalar", defScalar);
        if (o.has("maxCurve")) animCurveFromJson(o.getAsJsonObject("maxCurve"), c.maxCurve);
        if (o.has("minCurve")) animCurveFromJson(o.getAsJsonObject("minCurve"), c.minCurve);
        return c;
    }

    private static JsonObject animCurveToJson(UnityCurve.Curve c)
    {
        JsonObject o = new JsonObject();
        o.addProperty("preInfinity", c.preInfinity);
        o.addProperty("postInfinity", c.postInfinity);
        JsonArray keys = new JsonArray();
        for (UnityCurve.Keyframe kf : c.keys)
        {
            JsonObject ko = new JsonObject();
            ko.addProperty("t", kf.time);
            ko.addProperty("v", kf.value);
            ko.addProperty("in", kf.inSlope);
            ko.addProperty("out", kf.outSlope);
            keys.add(ko);
        }
        o.add("keys", keys);
        return o;
    }

    private static void animCurveFromJson(JsonObject o, UnityCurve.Curve out)
    {
        if (o == null) return;
        out.preInfinity = integer(o, "preInfinity", 2);
        out.postInfinity = integer(o, "postInfinity", 2);
        if (o.has("keys") && o.get("keys").isJsonArray())
        {
            for (JsonElement el : o.getAsJsonArray("keys"))
            {
                if (!el.isJsonObject()) continue;
                JsonObject ko = el.getAsJsonObject();
                UnityCurve.Keyframe kf = new UnityCurve.Keyframe();
                kf.time = flt(ko, "t", 0F);
                kf.value = flt(ko, "v", 1F);
                kf.inSlope = flt(ko, "in", 0F);
                kf.outSlope = flt(ko, "out", 0F);
                out.keys.add(kf);
            }
        }
    }

    private static JsonObject gradientToJson(UnityGradient g)
    {
        JsonObject o = new JsonObject();
        o.addProperty("mode", g.mode);
        o.add("minColor", floatsToJson(g.minColor));
        o.add("maxColor", floatsToJson(g.maxColor));
        o.add("maxGradient", singleGradToJson(g.maxGradient));
        o.add("minGradient", singleGradToJson(g.minGradient));
        return o;
    }

    private static UnityGradient gradientFromJson(JsonObject o)
    {
        UnityGradient g = new UnityGradient();
        if (o == null) return g;
        g.mode = integer(o, "mode", 0);
        readFloats(o, "minColor", g.minColor);
        readFloats(o, "maxColor", g.maxColor);
        if (o.has("maxGradient")) singleGradFromJson(o.getAsJsonObject("maxGradient"), g.maxGradient);
        if (o.has("minGradient")) singleGradFromJson(o.getAsJsonObject("minGradient"), g.minGradient);
        return g;
    }

    private static JsonObject singleGradToJson(UnityGradient.Gradient g)
    {
        JsonObject o = new JsonObject();
        o.addProperty("mode", g.gradientMode);
        JsonArray ck = new JsonArray();
        for (UnityGradient.ColorKey k : g.colorKeys)
        {
            JsonObject ko = new JsonObject();
            ko.addProperty("t", k.time());
            ko.addProperty("r", k.r());
            ko.addProperty("g", k.g());
            ko.addProperty("b", k.b());
            ck.add(ko);
        }
        JsonArray ak = new JsonArray();
        for (UnityGradient.AlphaKey k : g.alphaKeys)
        {
            JsonObject ko = new JsonObject();
            ko.addProperty("t", k.time());
            ko.addProperty("a", k.a());
            ak.add(ko);
        }
        o.add("colorKeys", ck);
        o.add("alphaKeys", ak);
        return o;
    }

    private static void singleGradFromJson(JsonObject o, UnityGradient.Gradient out)
    {
        if (o == null) return;
        out.gradientMode = integer(o, "mode", 0);
        if (o.has("colorKeys") && o.get("colorKeys").isJsonArray())
        {
            for (JsonElement el : o.getAsJsonArray("colorKeys"))
            {
                if (!el.isJsonObject()) continue;
                JsonObject ko = el.getAsJsonObject();
                out.colorKeys.add(new UnityGradient.ColorKey(
                    flt(ko, "t", 0F), flt(ko, "r", 1F), flt(ko, "g", 1F), flt(ko, "b", 1F)
                ));
            }
        }
        if (o.has("alphaKeys") && o.get("alphaKeys").isJsonArray())
        {
            for (JsonElement el : o.getAsJsonArray("alphaKeys"))
            {
                if (!el.isJsonObject()) continue;
                JsonObject ko = el.getAsJsonObject();
                out.alphaKeys.add(new UnityGradient.AlphaKey(
                    flt(ko, "t", 0F), flt(ko, "a", 1F)
                ));
            }
        }
    }

    private static JsonArray floatsToJson(float[] arr)
    {
        JsonArray a = new JsonArray();
        for (float v : arr) a.add(v);
        return a;
    }

    private static void readFloats(JsonObject o, String key, float[] dst)
    {
        if (!o.has(key) || !o.get(key).isJsonArray()) return;
        JsonArray arr = o.getAsJsonArray(key);
        for (int i = 0; i < Math.min(dst.length, arr.size()); i++)
        {
            dst[i] = arr.get(i).getAsFloat();
        }
    }

    private static String str(JsonObject o, String k, String def)
    {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : def;
    }

    private static boolean bool(JsonObject o, String k, boolean def)
    {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsBoolean() : def;
    }

    private static int integer(JsonObject o, String k, int def)
    {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsInt() : def;
    }

    private static float flt(JsonObject o, String k, float def)
    {
        if (!o.has(k) || o.get(k).isJsonNull()) return def;
        float v = o.get(k).getAsFloat();
        return Float.isNaN(v) ? def : v;
    }
}
