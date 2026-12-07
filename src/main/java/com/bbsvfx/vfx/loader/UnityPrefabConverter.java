package com.bbsvfx.vfx.loader;

import com.bbsvfx.vfx.VfxEffectMeta;
import com.bbsvfx.vfx.model.UnityCurve;
import com.bbsvfx.vfx.model.UnityGradient;
import com.bbsvfx.vfx.model.VfxEffectDef;
import com.bbsvfx.vfx.model.VfxEmitterDef;
import com.bbsvfx.vfx.model.VfxMaterialDef;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Converts text-serialized Unity {@code .prefab} + {@code .mat} + {@code .meta} assets
 * into runtime {@link VfxEffectDef} instances.
 */
public final class UnityPrefabConverter
{
    private UnityPrefabConverter()
    {}

    public static VfxEffectDef convertPrefab(
        Path prefabFile,
        String id,
        String displayName,
        String scope,
        String category,
        Map<String, Path> guidIndex
    ) throws Exception
    {
        List<UnityYamlParser.UnityDocument> docs = UnityYamlParser.parse(prefabFile);

        Map<Long, UnityYamlParser.UnityDocument> byId = new HashMap<>();
        Map<Long, UnityYamlParser.UnityDocument> transformByGo = new HashMap<>();
        Map<Long, UnityYamlParser.UnityDocument> rendererByGo = new HashMap<>();
        List<UnityYamlParser.UnityDocument> particleSystems = new ArrayList<>();

        for (UnityYamlParser.UnityDocument doc : docs)
        {
            byId.put(doc.fileId, doc);
            if (doc.classId == 4)
            {
                long goId = fileIdOf(doc.root.get("m_GameObject"));
                if (goId != 0L) transformByGo.put(goId, doc);
            }
            else if (doc.classId == 199)
            {
                long goId = fileIdOf(doc.root.get("m_GameObject"));
                if (goId != 0L) rendererByGo.put(goId, doc);
            }
            else if (doc.classId == 198)
            {
                particleSystems.add(doc);
            }
        }

        if (particleSystems.isEmpty())
        {
            return null;
        }

        List<VfxEmitterDef> emitters = new ArrayList<>();
        Map<Long, VfxEmitterDef> psIdToEmitter = new HashMap<>();
        List<PendingSubRef> pendingSubs = new ArrayList<>();

        for (UnityYamlParser.UnityDocument psDoc : particleSystems)
        {
            long goId = fileIdOf(psDoc.root.get("m_GameObject"));
            UnityYamlParser.UnityDocument goDoc = byId.get(goId);

            if (goDoc != null && intVal(goDoc.root.get("m_IsActive"), 1) == 0)
            {
                continue;
            }

            UnityYamlParser.UnityDocument rendererDoc = rendererByGo.get(goId);
            if (rendererDoc != null && intVal(rendererDoc.root.get("m_Enabled"), 1) == 0)
            {
                continue;
            }

            VfxEmitterDef emitter = new VfxEmitterDef();
            emitter.name = goDoc != null ? strVal(goDoc.root.get("m_Name"), "Emitter") : "Emitter";

            /* Accumulate local transform relative to prefab root (Unity LH -> MC RH: z -> -z) */
            resolveTransformChain(goId, transformByGo, byId, emitter);

            Map<String, Object> ps = psDoc.root;
            emitter.duration = floatVal(ps.get("lengthInSec"), 5F);
            emitter.simulationSpeed = floatVal(ps.get("simulationSpeed"), 1F);
            emitter.looping = intVal(ps.get("looping"), 1) != 0;
            emitter.prewarm = intVal(ps.get("prewarm"), 0) != 0;
            // Modern assets store a simulation-space enum in this legacy-named field.
            emitter.localSpace = ps.containsKey("moveWithCustomTransform")
                ? intVal(ps.get("moveWithTransform"), 0) != 1
                : intVal(ps.get("moveWithTransform"), 1) != 0;
            emitter.autoRandomSeed = intVal(ps.get("autoRandomSeed"), 1) != 0;
            emitter.randomSeed = longVal(ps.get("randomSeed"), 0L);
            emitter.scalingMode = switch (intVal(ps.get("scalingMode"), 1))
            {
                case 0 -> VfxEmitterDef.ScalingMode.HIERARCHY;
                case 2 -> VfxEmitterDef.ScalingMode.SHAPE;
                default -> VfxEmitterDef.ScalingMode.LOCAL;
            };
            emitter.startDelay = parseCurve(ps.get("startDelay"), 0F);

            Map<String, Object> init = mapVal(ps.get("InitialModule"));
            if (init != null)
            {
                emitter.startLifetime = parseCurve(init.get("startLifetime"), 1F);
                emitter.startSpeed = parseCurve(init.get("startSpeed"), 1F);
                emitter.startSize3D = intVal(init.get("size3D"), 0) != 0;
                emitter.startSize = parseCurve(init.get("startSize"), 0.5F);
                emitter.startSizeY = parseCurve(init.get("startSizeY"), 1F);
                emitter.startSizeZ = parseCurve(init.get("startSizeZ"), 1F);
                emitter.startRotation3D = intVal(init.get("rotation3D"), 0) != 0;
                emitter.startRotationX = negateCurve(parseCurve(init.get("startRotationX"), 0F));
                emitter.startRotationY = negateCurve(parseCurve(init.get("startRotationY"), 0F));
                emitter.startRotationZ = parseCurve(init.get("startRotation"), 0F);
                emitter.startColor = parseGradient(init.get("startColor"));
                emitter.gravityModifier = parseCurve(init.get("gravityModifier"), 0F);
                emitter.maxParticles = Math.max(1, Math.min(4000, intVal(init.get("maxNumParticles"), 500)));
                emitter.flipRotation = floatVal(init.get("randomizeRotationDirection"), floatVal(init.get("flipRotation"), 0F));
            }

            Map<String, Object> emission = mapVal(ps.get("EmissionModule"));
            if (emission != null)
            {
                emitter.emissionEnabled = intVal(emission.get("enabled"), 1) != 0;
                emitter.rateOverTime = parseCurve(emission.get("rateOverTime"), 10F);
                emitter.rateOverDistance = parseCurve(emission.get("rateOverDistance"), 0F);

                List<Object> bursts = listVal(emission.get("m_Bursts"));
                if (bursts != null)
                {
                    for (Object bObj : bursts)
                    {
                        Map<String, Object> bm = mapVal(bObj);
                        if (bm != null)
                        {
                            VfxEmitterDef.Burst burst = new VfxEmitterDef.Burst();
                            burst.time = floatVal(bm.get("time"), 0F);
                            burst.count = parseCurve(bm.get("countCurve"), floatVal(bm.get("minCount"), 10F));
                            int cycles = intVal(bm.get("cycleCount"), 1);
                            burst.cycleCount = cycles <= 0 ? Integer.MAX_VALUE : cycles;
                            burst.repeatInterval = Math.max(0.01F, floatVal(bm.get("repeatInterval"), 0.01F));
                            burst.probability = floatVal(bm.get("probability"), 1F);
                            emitter.bursts.add(burst);
                        }
                    }
                }
            }

            Map<String, Object> shape = mapVal(ps.get("ShapeModule"));
            if (shape != null)
            {
                emitter.shapeEnabled = intVal(shape.get("enabled"), 1) != 0;
                int shapeType = intVal(shape.get("type"), 0);
                emitter.shapeType = mapShapeType(shapeType);
                emitter.coneVolume = shapeType == 8 || shapeType == 9;
                emitter.shapeRadius = shapeScalar(shape.get("radius"), 0.5F);
                emitter.shapeRadiusThickness = floatVal(shape.get("radiusThickness"), 1F);
                if (shapeType == 1 || shapeType == 3 || shapeType == 7 || shapeType == 9 || shapeType == 11)
                {
                    emitter.shapeRadiusThickness = 0F;
                }
                emitter.shapeAngleDeg = floatVal(shape.get("angle"), 25F);
                emitter.shapeLength = floatVal(shape.get("length"), 1F);
                emitter.shapeArcDeg = shapeScalar(shape.get("arc"), 360F);
                emitter.donutRadius = floatVal(shape.get("donutRadius"), 0.2F);
                emitter.alignToDirection = intVal(shape.get("alignToDirection"), 0) != 0;
                emitter.randomDirectionAmount = floatVal(shape.get("randomDirectionAmount"), 0F);
                emitter.randomPositionAmount = Math.max(0F, floatVal(shape.get("randomPositionAmount"), 0F));
                emitter.sphericalDirectionAmount = floatVal(shape.get("sphericalDirectionAmount"), 0F);

                float[] pos = vec3Val(shape.get("m_Position"), 0F, 0F, 0F);
                emitter.shapePos[0] = pos[0];
                emitter.shapePos[1] = pos[1];
                emitter.shapePos[2] = -pos[2];

                float[] srot = vec3Val(shape.get("m_Rotation"), 0F, 0F, 0F);
                emitter.shapeRotDeg[0] = -srot[0];
                emitter.shapeRotDeg[1] = -srot[1];
                emitter.shapeRotDeg[2] = srot[2];

                float[] scl = vec3Val(shape.get("m_Scale"), 1F, 1F, 1F);
                emitter.shapeScale[0] = scl[0];
                emitter.shapeScale[1] = scl[1];
                emitter.shapeScale[2] = scl[2];
            }

            Map<String, Object> vel = mapVal(ps.get("VelocityModule"));
            if (vel != null && intVal(vel.get("enabled"), 0) != 0)
            {
                emitter.velocityOverLifetimeEnabled = true;
                emitter.velocityInWorldSpace = intVal(vel.get("inWorldSpace"), 0) != 0;
                emitter.velX = parseCurve(vel.get("x"), 0F);
                emitter.velY = parseCurve(vel.get("y"), 0F);
                emitter.velZ = negateCurve(parseCurve(vel.get("z"), 0F));
                emitter.orbitalX = negateCurve(parseCurve(vel.get("orbitalX"), 0F));
                emitter.orbitalY = negateCurve(parseCurve(vel.get("orbitalY"), 0F));
                emitter.orbitalZ = parseCurve(vel.get("orbitalZ"), 0F);
                emitter.orbitalOffsetX = parseCurve(vel.get("orbitalOffsetX"), 0F);
                emitter.orbitalOffsetY = parseCurve(vel.get("orbitalOffsetY"), 0F);
                emitter.orbitalOffsetZ = negateCurve(parseCurve(vel.get("orbitalOffsetZ"), 0F));
                emitter.radialVel = parseCurve(vel.get("radial"), 0F);
                emitter.velocitySpeedModifier = parseCurve(vel.get("speedModifier"), 1F);
            }

            Map<String, Object> force = mapVal(ps.get("ForceModule"));
            if (force != null && intVal(force.get("enabled"), 0) != 0)
            {
                emitter.forceOverLifetimeEnabled = true;
                emitter.forceInWorldSpace = intVal(force.get("inWorldSpace"), 0) != 0;
                emitter.forceX = parseCurve(force.get("x"), 0F);
                emitter.forceY = parseCurve(force.get("y"), 0F);
                emitter.forceZ = negateCurve(parseCurve(force.get("z"), 0F));
            }

            Map<String, Object> inheritVel = mapVal(ps.get("InheritVelocityModule"));
            if (inheritVel != null && intVal(inheritVel.get("enabled"), 0) != 0)
            {
                emitter.inheritVelocityEnabled = true;
                emitter.inheritVelocityMode = intVal(inheritVel.get("m_Mode"), 0) == 1
                    ? VfxEmitterDef.InheritVelocityMode.CURRENT
                    : VfxEmitterDef.InheritVelocityMode.INITIAL;
                emitter.inheritVelocityCurve = parseCurve(inheritVel.get("m_Curve"), 0F);
            }

            Map<String, Object> lifeBySpeed = mapVal(ps.get("LifetimeByEmitterSpeedModule"));
            if (lifeBySpeed != null && intVal(lifeBySpeed.get("enabled"), 0) != 0)
            {
                emitter.lifetimeByEmitterSpeedEnabled = true;
                emitter.lifetimeByEmitterSpeedCurve = parseCurve(lifeBySpeed.get("m_Curve"), 1F);
                float[] lRange = vec2Val(lifeBySpeed.get("m_Range"), 0F, 1F);
                emitter.lifetimeByEmitterSpeedMin = lRange[0];
                emitter.lifetimeByEmitterSpeedMax = lRange[1];
            }

            Map<String, Object> extForce = mapVal(ps.get("ExternalForcesModule"));
            if (extForce != null && intVal(extForce.get("enabled"), 0) != 0)
            {
                emitter.externalForcesEnabled = true;
                emitter.externalForcesMultiplier = floatVal(extForce.get("multiplier"), 1F);
            }

            Map<String, Object> clamp = mapVal(ps.get("ClampVelocityModule"));
            if (clamp != null && intVal(clamp.get("enabled"), 0) != 0)
            {
                emitter.clampVelocityEnabled = true;
                emitter.clampVelocitySeparateAxes = intVal(clamp.get("separateAxis"), 0) != 0;
                emitter.clampVelocityWorldSpace = intVal(clamp.get("inWorldSpace"), 0) != 0;
                emitter.dragByVelocity = intVal(clamp.get("multiplyDragByParticleVelocity"), 0) != 0;
                emitter.dragBySize = intVal(clamp.get("multiplyDragByParticleSize"), 0) != 0;
                emitter.clampLimit = parseCurve(clamp.get("magnitude"), 1F);
                emitter.clampX = parseCurve(clamp.get("x"), 1F);
                emitter.clampY = parseCurve(clamp.get("y"), 1F);
                emitter.clampZ = parseCurve(clamp.get("z"), 1F);
                emitter.clampDrag = parseCurve(clamp.get("drag"), 0F);
                emitter.clampDampen = floatVal(clamp.get("dampen"), 0.1F);
            }

            Map<String, Object> size = mapVal(ps.get("SizeModule"));
            if (size != null && intVal(size.get("enabled"), 0) != 0)
            {
                emitter.sizeOverLifetimeEnabled = true;
                emitter.sizeOverLifetime3D = intVal(size.get("separateAxes"), 0) != 0;
                Object xObj = size.containsKey("x") ? size.get("x") : size.get("curve");
                emitter.sizeOverLifetime = parseCurve(xObj, 1F);
                emitter.sizeOverLifetimeY = parseCurve(size.get("y"), 1F);
                emitter.sizeOverLifetimeZ = parseCurve(size.get("z"), 1F);
            }

            Map<String, Object> sizeBySpeed = mapVal(ps.get("SizeBySpeedModule"));
            if (sizeBySpeed != null && intVal(sizeBySpeed.get("enabled"), 0) != 0)
            {
                emitter.sizeBySpeedEnabled = true;
                emitter.sizeBySpeed3D = intVal(sizeBySpeed.get("separateAxes"), 0) != 0;
                Object sxObj = sizeBySpeed.containsKey("x") ? sizeBySpeed.get("x") : sizeBySpeed.get("curve");
                emitter.sizeBySpeed = parseCurve(sxObj, 1F);
                emitter.sizeBySpeedY = parseCurve(sizeBySpeed.get("y"), 1F);
                emitter.sizeBySpeedZ = parseCurve(sizeBySpeed.get("z"), 1F);
                float[] range = vec2Val(sizeBySpeed.get("range"), 0F, 1F);
                emitter.sizeBySpeedRangeMin = range[0];
                emitter.sizeBySpeedRangeMax = range[1];
            }

            Map<String, Object> color = mapVal(ps.get("ColorModule"));
            if (color != null && intVal(color.get("enabled"), 0) != 0)
            {
                emitter.colorOverLifetimeEnabled = true;
                emitter.colorOverLifetime = parseGradient(color.get("gradient"));
            }

            Map<String, Object> colorBySpeed = mapVal(ps.get("ColorBySpeedModule"));
            if (colorBySpeed != null && intVal(colorBySpeed.get("enabled"), 0) != 0)
            {
                emitter.colorBySpeedEnabled = true;
                emitter.colorBySpeedGradient = parseGradient(colorBySpeed.get("gradient"));
                float[] cRange = vec2Val(colorBySpeed.get("range"), 0F, 1F);
                emitter.colorBySpeedRangeMin = cRange[0];
                emitter.colorBySpeedRangeMax = cRange[1];
            }

            Map<String, Object> rot = mapVal(ps.get("RotationModule"));
            if (rot != null && intVal(rot.get("enabled"), 0) != 0)
            {
                emitter.rotationOverLifetimeEnabled = true;
                emitter.rotationOverLifetime3D = intVal(rot.get("separateAxes"), 0) != 0;
                emitter.rotationOverLifetimeX = negateCurve(parseCurve(rot.get("x"), 0F));
                emitter.rotationOverLifetimeY = negateCurve(parseCurve(rot.get("y"), 0F));
                Object rzObj = rot.containsKey("z") ? rot.get("z") : rot.get("curve");
                emitter.rotationOverLifetimeZ = parseCurve(rzObj, 0F);
            }

            Map<String, Object> rotBySpeed = mapVal(ps.get("RotationBySpeedModule"));
            if (rotBySpeed != null && intVal(rotBySpeed.get("enabled"), 0) != 0)
            {
                emitter.rotationBySpeedEnabled = true;
                emitter.rotationBySpeed = parseCurve(rotBySpeed.get("curve"), 0F);
                float[] range = vec2Val(rotBySpeed.get("range"), 0F, 1F);
                emitter.rotationBySpeedRangeMin = range[0];
                emitter.rotationBySpeedRangeMax = range[1];
            }

            Map<String, Object> collision = mapVal(ps.get("CollisionModule"));
            if (collision != null && intVal(collision.get("enabled"), 0) != 0
                && intVal(collision.get("type"), 0) == 1 && intVal(collision.get("collisionMode"), 0) == 0)
            {
                emitter.collisionEnabled = true;
                emitter.collisionBounce = parseCurve(collision.get("m_Bounce"), 0.35F);
                emitter.collisionDampen = parseCurve(collision.get("m_Dampen"), 0.25F);
                Object lifetimeLoss = collision.getOrDefault("m_EnergyLossOnCollision", collision.get("m_LifetimeLoss"));
                emitter.collisionLifetimeLoss = parseCurve(lifetimeLoss, 0F);
                emitter.collisionRadiusScale = Math.max(0F, floatVal(collision.get("radiusScale"), 1F));
                emitter.collisionMinSpeed = Math.max(0F, floatVal(collision.get("minKillSpeed"), 0F));
                emitter.collisionMaxSpeed = floatVal(collision.get("maxKillSpeed"), Float.POSITIVE_INFINITY);
            }

            Map<String, Object> noise = mapVal(ps.get("NoiseModule"));
            if (noise != null && intVal(noise.get("enabled"), 0) != 0)
            {
                emitter.noiseEnabled = true;
                emitter.noiseStrength = parseCurve(noise.get("strength"), 0.5F);
                emitter.noiseFrequency = floatVal(noise.get("frequency"), 0.5F);
                emitter.noiseScrollSpeed = parseCurve(noise.get("scrollSpeed"), 0F);
                emitter.noiseOctaves = Math.max(1, Math.min(4, intVal(noise.get("octaves"), 1)));
                emitter.noiseOctaveMultiplier = floatVal(noise.get("octaveMultiplier"), 0.5F);
                emitter.noiseOctaveScale = floatVal(noise.get("octaveScale"), 2F);
                emitter.noiseDamping = intVal(noise.get("damping"), 1) != 0;
                emitter.noisePositionAmount = floatVal(noise.get("positionAmount"), 1F);
            }

            Map<String, Object> customData = mapVal(ps.get("CustomDataModule"));
            if (customData != null && intVal(customData.get("enabled"), 0) != 0)
            {
                emitter.customDataEnabled = true;
                emitter.customDataMode0 = intVal(customData.get("mode0"), 0);
                if (emitter.customDataMode0 == 1)
                {
                    int comps = Math.max(1, Math.min(4, intVal(customData.get("vectorComponentCount0"), 4)));
                    if (comps >= 1) emitter.customDataX = parseCurve(customData.get("vector0_0"), 0F);
                    if (comps >= 2) emitter.customDataY = parseCurve(customData.get("vector0_1"), 0F);
                    if (comps >= 3) emitter.customDataZ = parseCurve(customData.get("vector0_2"), 0F);
                    if (comps >= 4) emitter.customDataW = parseCurve(customData.get("vector0_3"), 0F);
                }
            }

            Map<String, Object> uv = mapVal(ps.get("UVModule"));
            if (uv != null && intVal(uv.get("enabled"), 0) != 0)
            {
                emitter.uvAnimEnabled = intVal(uv.get("mode"), 0) == 0;
                emitter.tilesX = Math.max(1, Math.min(256, intVal(uv.get("tilesX"), 1)));
                emitter.tilesY = Math.max(1, Math.min(256, intVal(uv.get("tilesY"), 1)));
                emitter.uvFrameOverTime = parseCurve(uv.get("frameOverTime"), 0F);
                emitter.uvStartFrame = parseCurve(uv.get("startFrame"), 0F);
                emitter.uvCycles = Math.max(1, intVal(uv.get("cycles"), 1));
                emitter.uvSingleRow = intVal(uv.get("animationType"), 0) == 1;
                emitter.uvRowMode = intVal(uv.get("rowMode"), 0);
                emitter.uvRowIndex = intVal(uv.get("rowIndex"), 0);
                emitter.uvTimeMode = intVal(uv.get("timeMode"), 0);
                emitter.uvFps = Math.max(0F, floatVal(uv.get("fps"), 30F));
                float[] uvSpeedRange = vec2Val(uv.get("speedRange"), 0F, 1F);
                emitter.uvSpeedMin = uvSpeedRange[0];
                emitter.uvSpeedMax = uvSpeedRange[1];
                emitter.uvFlipU = intVal(uv.get("flipU"), 0) != 0;
                emitter.uvFlipV = intVal(uv.get("flipV"), 0) != 0;
            }

            Map<String, Object> sub = mapVal(ps.get("SubModule"));
            if (sub != null && intVal(sub.get("enabled"), 0) != 0)
            {
                List<Object> subList = listVal(sub.get("subEmitters"));
                if (subList != null)
                {
                    for (Object sObj : subList)
                    {
                        Map<String, Object> sm = mapVal(sObj);
                        if (sm == null) continue;
                        long targetPsId = fileIdOf(sm.get("emitter"));
                        if (targetPsId != 0L)
                        {
                            int sType = intVal(sm.get("type"), 0);
                            float prob = floatVal(sm.get("emitProbability"), 1F);
                            pendingSubs.add(new PendingSubRef(emitter, targetPsId, sType, prob));
                        }
                    }
                }
            }

            Map<String, Object> trail = mapVal(ps.get("TrailModule"));
            if (trail != null && intVal(trail.get("enabled"), 0) != 0)
            {
                emitter.trailEnabled = true;
                emitter.trailMode = intVal(trail.get("mode"), 0) == 1
                    ? VfxEmitterDef.TrailMode.RIBBON
                    : VfxEmitterDef.TrailMode.PER_PARTICLE;
                emitter.trailRatio = Math.max(0F, Math.min(1F, floatVal(trail.get("ratio"), 1F)));
                emitter.trailRibbonCount = Math.max(1, Math.min(64, intVal(trail.get("ribbonCount"), 1)));
                emitter.trailSplitSubEmitterRibbons = intVal(trail.get("splitSubEmitterRibbons"), 0) != 0;
                emitter.trailWorldSpace = intVal(trail.get("worldSpace"), 1) != 0;
                emitter.trailInheritParticleColor = intVal(trail.get("inheritParticleColor"), 1) != 0;
                emitter.trailLifetime = parseCurve(trail.get("lifetime"), 0.35F);
                emitter.trailWidthOverTrail = parseCurve(trail.get("widthOverTrail"), 1F);
                emitter.trailColorOverLifetime = parseGradient(trail.get("colorOverLifetime"));
                if (trail.containsKey("colorOverTrail"))
                {
                    emitter.trailColorOverTrail = parseGradient(trail.get("colorOverTrail"));
                }
                emitter.trailMinVertexDistance = floatVal(trail.get("minVertexDistance"), 0.12F);
                emitter.trailDieWithParticles = intVal(trail.get("dieWithParticles"), 1) != 0;
            }

            if (rendererDoc != null)
            {
                emitter.renderMode = mapRenderMode(intVal(rendererDoc.root.get("m_RenderMode"), 0));
                emitter.renderAlignment = mapRenderAlignment(intVal(rendererDoc.root.get("m_RenderAlignment"), 0));
                emitter.sortMode = switch (intVal(rendererDoc.root.get("m_SortMode"), 0))
                {
                    case 1 -> VfxEmitterDef.SortMode.BY_DISTANCE;
                    case 2 -> VfxEmitterDef.SortMode.OLDEST_IN_FRONT;
                    case 3 -> VfxEmitterDef.SortMode.YOUNGEST_IN_FRONT;
                    default -> VfxEmitterDef.SortMode.AUTO;
                };
                emitter.sortingFudge = floatVal(rendererDoc.root.get("m_SortingFudge"), 0F);
                emitter.lengthScale = floatVal(rendererDoc.root.get("m_LengthScale"), 2F);
                emitter.velocityScale = floatVal(rendererDoc.root.get("m_VelocityScale"), 0F);
                emitter.cameraVelocityScale = floatVal(rendererDoc.root.get("m_CameraVelocityScale"), 0F);
                emitter.normalDirection = floatVal(rendererDoc.root.get("m_NormalDirection"), 1F);
                emitter.minParticleSize = floatVal(rendererDoc.root.get("m_MinParticleSize"), 0F);
                emitter.maxParticleSize = floatVal(rendererDoc.root.get("m_MaxParticleSize"), 8F);
                emitter.sortingOrder = intVal(rendererDoc.root.get("m_SortingOrder"), 0);

                float[] pvt = vec3Val(rendererDoc.root.get("m_Pivot"), 0F, 0F, 0F);
                emitter.pivot[0] = pvt[0];
                emitter.pivot[1] = pvt[1];
                emitter.pivot[2] = -pvt[2];

                float[] flp = vec3Val(rendererDoc.root.get("m_Flip"), 0F, 0F, 0F);
                emitter.flip[0] = flp[0];
                emitter.flip[1] = flp[1];
                emitter.flip[2] = flp[2];

                emitter.meshName = resolveMesh(rendererDoc.root.get("m_Mesh"), guidIndex);
                if (emitter.renderMode == VfxEmitterDef.RenderMode.MESH)
                {
                    for (int slot = 1; slot <= 3; slot++)
                    {
                        Object mesh = rendererDoc.root.get("m_Mesh" + slot);
                        if (fileIdOf(mesh) != 0)
                        {
                            emitter.meshVariants.add(resolveMesh(mesh, guidIndex));
                        }
                    }
                }

                List<Object> mats = listVal(rendererDoc.root.get("m_Materials"));
                if (mats != null && !mats.isEmpty())
                {
                    String matGuid = guidOf(mats.get(0));
                    if (matGuid != null)
                    {
                        emitter.material = loadMaterial(matGuid, guidIndex);
                    }
                    if (mats.size() > 1)
                    {
                        String trailGuid = guidOf(mats.get(1));
                        if (trailGuid != null)
                        {
                            emitter.trailMaterial = loadMaterial(trailGuid, guidIndex);
                        }
                    }
                }
            }

            psIdToEmitter.put(psDoc.fileId, emitter);
            emitters.add(emitter);
        }

        if (emitters.isEmpty())
        {
            return null;
        }

        emitters.sort((a, b) -> Integer.compare(a.sortingOrder, b.sortingOrder));

        for (PendingSubRef ref : pendingSubs)
        {
            VfxEmitterDef target = psIdToEmitter.get(ref.targetPsId);
            if (target != null && target != ref.parent)
            {
                int targetIdx = emitters.indexOf(target);
                if (targetIdx >= 0)
                {
                    target.isSubEmitter = true;
                    VfxEmitterDef.SubEmitterBinding binding = new VfxEmitterDef.SubEmitterBinding();
                    binding.type = ref.type;
                    binding.targetEmitterIndex = targetIdx;
                    binding.probability = ref.probability;
                    ref.parent.subEmitters.add(binding);
                }
            }
        }

        VfxEffectMeta meta = VfxEffectDef.buildMeta(id, displayName, scope, category, emitters);
        return new VfxEffectDef(meta, emitters);
    }

    private record PendingSubRef(VfxEmitterDef parent, long targetPsId, int type, float probability) {}

    private static float shapeScalar(Object o, float def)
    {
        Map<String, Object> m = mapVal(o);
        if (m != null)
        {
            return floatVal(m.get("value"), def);
        }
        return floatVal(o, def);
    }

    private static String resolveMesh(Object meshRefObj, Map<String, Path> guidIndex)
    {
        long fileId = fileIdOf(meshRefObj);
        String guid = guidOf(meshRefObj);

        if ("0000000000000000e000000000000000".equals(guid) || (fileId != 0L && (guid == null || guid.isEmpty())))
        {
            return switch ((int) fileId)
            {
                case 10202 -> "cube";
                case 10206 -> "cylinder";
                case 10207 -> "sphere";
                case 10208 -> "capsule";
                case 10209 -> "plane";
                case 10210 -> "quad";
                default -> "quad";
            };
        }

        if (guid != null && !guid.isEmpty())
        {
            Path path = guidIndex.get(guid);
            if (path != null && Files.exists(path))
            {
                if (path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".obj"))
                {
                    String group = resolveObjGroup(path, fileId);
                    if (group != null)
                    {
                        return path.toAbsolutePath() + "|" + group;
                    }
                }
                return path.toAbsolutePath().toString();
            }
        }

        return "quad";
    }

    private static String resolveObjGroup(Path meshPath, long fileId)
    {
        try
        {
            Map<String, Object> meta = UnityYamlParser.parseMetadata(Path.of(meshPath + ".meta"));
            Map<String, Object> importer = mapVal(meta.get("ModelImporter"));
            Map<String, Object> names = importer == null ? null : mapVal(importer.get("fileIDToRecycleName"));
            return names == null ? null : strVal(names.get(Long.toString(fileId)), null);
        }
        catch (java.io.IOException ignored)
        {}
        return null;
    }

    private static VfxEmitterDef.RenderAlignment mapRenderAlignment(int align)
    {
        return switch (align)
        {
            case 1 -> VfxEmitterDef.RenderAlignment.WORLD;
            case 2 -> VfxEmitterDef.RenderAlignment.LOCAL;
            case 3 -> VfxEmitterDef.RenderAlignment.FACING;
            case 4 -> VfxEmitterDef.RenderAlignment.VELOCITY;
            default -> VfxEmitterDef.RenderAlignment.VIEW;
        };
    }

    private static VfxMaterialDef loadMaterial(String matGuid, Map<String, Path> guidIndex)
    {
        VfxMaterialDef def = new VfxMaterialDef();
        Path matPath = guidIndex.get(matGuid);

        if (matPath == null || !Files.exists(matPath))
        {
            return def;
        }

        try
        {
            List<UnityYamlParser.UnityDocument> docs = UnityYamlParser.parse(matPath);
            if (docs.isEmpty()) return def;

            Map<String, Object> mat = docs.get(0).root;
            def.name = strVal(mat.get("m_Name"), matPath.getFileName().toString());
            long shaderFileId = fileIdOf(mat.get("m_Shader"));
            String shaderGuid = guidOf(mat.get("m_Shader"));

            Map<String, Object> saved = mapVal(mat.get("m_SavedProperties"));
            if (saved != null)
            {
                boolean hasSrcBlend = false;
                boolean hasDstBlend = false;
                boolean hasZWrite = false;
                int srcBlend = 5;
                int dstBlend = 10;
                int mode = 2;
                int surface = -1;
                int urpBlend = -1;
                float emissiveIntensity = 1.0F;
                int texMultiply = -1;
                boolean alphaClip = false;
                float cutoff = 0.5F;
                boolean hasErosionProp = false;

                List<Object> floats = listVal(saved.get("m_Floats"));
                if (floats != null)
                {
                    for (Object fObj : floats)
                    {
                        Map<String, Object> entry = mapVal(fObj);
                        if (entry == null) continue;
                        if (entry.containsKey("_SrcBlend")) { srcBlend = Math.round(floatVal(entry.get("_SrcBlend"), 5)); hasSrcBlend = true; }
                        if (entry.containsKey("_DstBlend")) { dstBlend = Math.round(floatVal(entry.get("_DstBlend"), 10)); hasDstBlend = true; }
                        if (entry.containsKey("_Src") && !hasSrcBlend) { srcBlend = Math.round(floatVal(entry.get("_Src"), 5)); hasSrcBlend = true; }
                        if (entry.containsKey("_Dst") && !hasDstBlend) { dstBlend = Math.round(floatVal(entry.get("_Dst"), 10)); hasDstBlend = true; }
                        if (entry.containsKey("_Mode")) mode = Math.round(floatVal(entry.get("_Mode"), 2));
                        if (entry.containsKey("_Surface")) surface = Math.round(floatVal(entry.get("_Surface"), 0F));
                        if (entry.containsKey("_Blend")) urpBlend = Math.round(floatVal(entry.get("_Blend"), 0F));
                        if (entry.containsKey("_ZWrite")) { def.zWrite = floatVal(entry.get("_ZWrite"), 0F) > 0.5F; hasZWrite = true; }
                        if (entry.containsKey("_Cull")) def.doubleSided = floatVal(entry.get("_Cull"), 0F) < 0.5F;
                        if (entry.containsKey("_AlphaClip")) alphaClip = floatVal(entry.get("_AlphaClip"), 0F) > 0.5F;
                        if (entry.containsKey("_Cutoff")) cutoff = floatVal(entry.get("_Cutoff"), 0.5F);
                        if (entry.containsKey("_AlphaCutoff")) cutoff = floatVal(entry.get("_AlphaCutoff"), 0.5F);
                        if (entry.containsKey("_EmissiveIntensity")) emissiveIntensity = Math.max(0.5F, floatVal(entry.get("_EmissiveIntensity"), 1.0F));
                        if (entry.containsKey("_TextureMultiply")) texMultiply = Math.round(floatVal(entry.get("_TextureMultiply"), 0F));
                        if (entry.containsKey("_LUTAmplitude")) def.lutAmplitude = floatVal(entry.get("_LUTAmplitude"), 1F);
                        if (entry.containsKey("_LUTOffset")) def.lutOffset = floatVal(entry.get("_LUTOffset"), 0F);
                        if (entry.containsKey("_ErosionSmoothness")) { def.erosionSmoothness = Math.max(0.001F, floatVal(entry.get("_ErosionSmoothness"), 0.01F)); hasErosionProp = true; }
                        if (entry.containsKey("_TextureLerp")) { def.textureLerp = Math.max(0F, Math.min(1F, floatVal(entry.get("_TextureLerp"), 0F))); hasErosionProp = true; }
                        if (entry.containsKey("_LUTErosion")) def.lutErosion = Math.max(0F, Math.min(1F, floatVal(entry.get("_LUTErosion"), 0F)));
                        if (entry.containsKey("_LUTErosionOffset")) def.lutErosionOffset = floatVal(entry.get("_LUTErosionOffset"), 0F);
                        if (entry.containsKey("_LUTErosionSmoothness")) def.lutErosionSmoothness = Math.max(0.001F, floatVal(entry.get("_LUTErosionSmoothness"), 0.01F));
                        if (entry.containsKey("_SoftParticlesEnabled")) def.softParticlesEnabled = floatVal(entry.get("_SoftParticlesEnabled"), 0F) > 0.5F;
                        if (entry.containsKey("_SoftParticlesNearFadeDistance")) def.softParticlesNearFade = Math.max(0F, floatVal(entry.get("_SoftParticlesNearFadeDistance"), 0F));
                        if (entry.containsKey("_SoftParticlesFarFadeDistance")) def.softParticlesFarFade = Math.max(0.01F, floatVal(entry.get("_SoftParticlesFarFadeDistance"), 1F));
                        if (entry.containsKey("_CameraFadingEnabled")) def.cameraFadingEnabled = floatVal(entry.get("_CameraFadingEnabled"), 0F) > 0.5F;
                        if (entry.containsKey("_CameraNearFadeDistance")) def.cameraFadeNear = Math.max(0F, floatVal(entry.get("_CameraNearFadeDistance"), 0F));
                        if (entry.containsKey("_CameraFarFadeDistance")) def.cameraFadeFar = Math.max(0.1F, floatVal(entry.get("_CameraFarFadeDistance"), 1000F));
                    }
                }

                boolean keywordAdditive = false;
                boolean keywordMultiply = false;
                boolean keywordPremultiply = false;
                List<Object> validKeywords = listVal(mat.get("m_ValidKeywords"));
                if (validKeywords != null)
                {
                    for (Object kwObj : validKeywords)
                    {
                        String kw = kwObj == null ? "" : kwObj.toString().toUpperCase(Locale.ROOT);
                        if (kw.contains("ADDITIVE") || kw.equals("_SURFACE_TYPE_TRANSPARENT_ADD")) keywordAdditive = true;
                        else if (kw.contains("MULTIPLY")) keywordMultiply = true;
                        keywordPremultiply |= kw.equals("_ALPHAPREMULTIPLY_ON");
                        alphaClip |= kw.equals("_ALPHATEST_ON");
                        def.softParticlesEnabled |= kw.equals("_SOFTPARTICLES_ON");
                        def.cameraFadingEnabled |= kw.equals("_FADING_ON");
                    }
                }
                String legacyKeywords = strVal(mat.get("m_ShaderKeywords"), "");
                if (!legacyKeywords.isEmpty())
                {
                    for (String tok : legacyKeywords.trim().split("\\s+"))
                    {
                        String kw = tok.toUpperCase(Locale.ROOT);
                        if (kw.contains("ADDITIVE")) keywordAdditive = true;
                        else if (kw.contains("MULTIPLY")) keywordMultiply = true;
                        keywordPremultiply |= kw.equals("_ALPHAPREMULTIPLY_ON");
                        alphaClip |= kw.equals("_ALPHATEST_ON");
                        def.softParticlesEnabled |= kw.equals("_SOFTPARTICLES_ON");
                        def.cameraFadingEnabled |= kw.equals("_FADING_ON");
                    }
                }

                boolean isZapShader = "739a90ed99c5eba44ab73a3522877127".equals(shaderGuid);
                boolean isExtraParticlesShader = "2f0556927627246438e217cc4efd848d".equals(shaderGuid);
                def.erosionEnabled = isZapShader || isExtraParticlesShader || hasErosionProp;
                def.zapErosion = isZapShader;
                if (!hasZWrite && hasSrcBlend && hasDstBlend && srcBlend == 1 && dstBlend == 0)
                {
                    def.zWrite = true;
                }

                String lowerName = def.name != null ? def.name.toLowerCase(Locale.ROOT) : "";
                boolean hasShaderGraphAdditiveHint = !hasDstBlend && !hasSrcBlend
                    && (lowerName.contains("_add") || lowerName.contains("additive")
                        || (emissiveIntensity >= 1.2F && texMultiply != 1));

                def.explicitBlend = hasSrcBlend && hasDstBlend;
                def.alphaCutoff = alphaClip ? Math.max(0.002F, Math.min(1F, cutoff)) : 0.002F;
                def.textureMultiply = Math.max(0F, Math.min(1F, texMultiply));
                def.legacyParticleScale = shaderFileId >= 200L && shaderFileId <= 209L && !(srcBlend == 1 && dstBlend == 0);
                boolean additive = def.explicitBlend ? dstBlend == 1
                    : mode == 3 || (surface >= 1 && urpBlend == 2) || keywordAdditive || hasShaderGraphAdditiveHint;
                boolean multiply = def.explicitBlend ? srcBlend == 2 && dstBlend == 0
                    : (surface >= 1 && urpBlend == 3) || keywordMultiply;
                if (additive)
                {
                    def.blendMode = VfxMaterialDef.BlendMode.ADDITIVE;
                    def.oneOneAdditive = def.explicitBlend && srcBlend == 1;
                }
                else if (multiply)
                {
                    def.blendMode = VfxMaterialDef.BlendMode.MULTIPLY;
                }
                else
                {
                    def.blendMode = VfxMaterialDef.BlendMode.ALPHA;
                    def.premultipliedAlpha = def.explicitBlend ? srcBlend == 1 && dstBlend == 10
                        : (surface >= 1 && urpBlend == 1) || keywordPremultiply;
                }

                List<Object> colors = listVal(saved.get("m_Colors"));
                if (colors != null)
                {
                    float[] chosen = null;
                    float[] emisFallback = null;
                    for (Object cObj : colors)
                    {
                        Map<String, Object> entry = mapVal(cObj);
                        if (entry == null) continue;
                        if (entry.containsKey("_TintColor"))
                        {
                            chosen = colorVal(entry.get("_TintColor"));
                            break;
                        }
                        if (chosen == null && entry.containsKey("_Color"))
                        {
                            chosen = colorVal(entry.get("_Color"));
                        }
                        else if (chosen == null && (entry.containsKey("_BaseColor") || entry.containsKey("_Base_Color") || entry.containsKey("_MainColor")))
                        {
                            Object colVal = entry.containsKey("_BaseColor")
                                ? entry.get("_BaseColor")
                                : (entry.containsKey("_Base_Color") ? entry.get("_Base_Color") : entry.get("_MainColor"));
                            chosen = colorVal(colVal);
                        }
                        else if (emisFallback == null && (entry.containsKey("_EmisColor") || entry.containsKey("_EmissionColor")))
                        {
                            float[] ec = colorVal(entry.containsKey("_EmisColor") ? entry.get("_EmisColor") : entry.get("_EmissionColor"));
                            if (ec[0] + ec[1] + ec[2] > 0.02F)
                            {
                                emisFallback = ec;
                            }
                        }
                        if (entry.containsKey("_CameraFadeParams"))
                        {
                            float[] cf = colorVal(entry.get("_CameraFadeParams"));
                            def.cameraFadeNear = Math.max(0F, cf[0]);
                            if (Float.isFinite(cf[1]) && cf[1] > def.cameraFadeNear) def.cameraFadeFar = cf[1];
                        }
                        if (entry.containsKey("_SoftParticleFadeParams"))
                        {
                            float[] sp = colorVal(entry.get("_SoftParticleFadeParams"));
                            def.softParticlesNearFade = Math.max(0F, sp[0]);
                            if (sp[1] > 1e-4F && Float.isFinite(sp[1])) def.softParticlesFarFade = def.softParticlesNearFade + (1F / sp[1]);
                        }
                    }

                    if (chosen == null)
                    {
                        chosen = emisFallback;
                    }

                    if (chosen != null)
                    {
                        float maxC = Math.max(chosen[0], Math.max(chosen[1], chosen[2]));
                        def.emissionStrength = Math.max(def.emissionStrength, maxC);
                        if (maxC > 1.0F)
                        {
                            float inv = 1.0F / maxC;
                            def.tint[0] = chosen[0] * inv;
                            def.tint[1] = chosen[1] * inv;
                            def.tint[2] = chosen[2] * inv;
                            def.hdrBrightness = Math.min(2.2F, 1.0F + (float) Math.log(maxC) * 0.45F);
                        }
                        else
                        {
                            def.tint[0] = Math.max(0F, chosen[0]);
                            def.tint[1] = Math.max(0F, chosen[1]);
                            def.tint[2] = Math.max(0F, chosen[2]);
                            def.hdrBrightness = 1.0F;
                        }
                        def.tint[3] = (hasSrcBlend && hasDstBlend && srcBlend == 1 && dstBlend == 0)
                            ? 1.0F
                            : Math.max(0F, Math.min(1F, chosen[3] * (def.legacyParticleScale ? 2.0F : 1.0F)));
                    }
                }

                if (emissiveIntensity > 1.05F)
                {
                    def.emissionStrength = Math.max(def.emissionStrength, emissiveIntensity);
                    float eBoost = 1.0F + (float) Math.log(emissiveIntensity) * 0.42F;
                    def.hdrBrightness = Math.min(2.35F, Math.max(def.hdrBrightness, eBoost));
                }

                List<Object> texEnvs = listVal(saved.get("m_TexEnvs"));
                if (texEnvs != null)
                {
                    String[] mainCandidates = {"_MainTex", "_BaseMap", "_Texture", "_ZapTexture", "_ParticleTexture", "_Base_Texture", "_Diffuse", "_TextureSample0", "_EmissionMap"};
                    int bestPriority = Integer.MAX_VALUE;
                    Map<String, Object> bestTexMap = null;

                    for (Object tObj : texEnvs)
                    {
                        Map<String, Object> entry = mapVal(tObj);
                        if (entry == null) continue;

                        if (entry.containsKey("_LUT"))
                        {
                            Map<String, Object> lutMap = mapVal(entry.get("_LUT"));
                            if (lutMap != null)
                            {
                                String lutGuid = guidOf(lutMap.get("m_Texture"));
                                if (lutGuid != null)
                                {
                                    Path lutPath = guidIndex.get(lutGuid);
                                    if (lutPath != null && Files.exists(lutPath))
                                    {
                                        def.lutTextureSource = lutPath.toAbsolutePath().toString();
                                    }
                                }
                            }
                        }

                        for (int pIdx = 0; pIdx < mainCandidates.length; pIdx++)
                        {
                            if (pIdx >= bestPriority)
                            {
                                break;
                            }
                            Map<String, Object> cand = mapVal(entry.get(mainCandidates[pIdx]));
                            if (cand != null)
                            {
                                String texGuid = guidOf(cand.get("m_Texture"));
                                if (texGuid != null)
                                {
                                    Path texPath = guidIndex.get(texGuid);
                                    if (texPath != null && Files.exists(texPath))
                                    {
                                        bestPriority = pIdx;
                                        bestTexMap = cand;
                                        def.zapLut = mainCandidates[pIdx].equals("_ZapTexture");
                                        def.textureSource = texPath.toAbsolutePath().toString();
                                        break;
                                    }
                                }
                            }
                        }
                    }

                    if (bestTexMap != null)
                    {
                        float[] scale = vec2Val(bestTexMap.get("m_Scale"), 1F, 1F);
                        float[] offset = vec2Val(bestTexMap.get("m_Offset"), 0F, 0F);
                        def.uvScaleX = scale[0];
                        def.uvScaleY = scale[1];
                        def.uvOffsetX = offset[0];
                        def.uvOffsetY = 1F - scale[1] - offset[1];
                    }
                }
            }
        }
        catch (Exception ignored)
        {}

        return def;
    }

    private static void resolveTransformChain(
        long goId,
        Map<Long, UnityYamlParser.UnityDocument> transformByGo,
        Map<Long, UnityYamlParser.UnityDocument> byId,
        VfxEmitterDef emitter
    )
    {
        UnityYamlParser.UnityDocument tr = transformByGo.get(goId);
        if (tr == null) return;

        List<UnityYamlParser.UnityDocument> chain = new ArrayList<>();
        UnityYamlParser.UnityDocument cursor = tr;
        int guard = 0;

        while (cursor != null && guard++ < 16)
        {
            chain.add(cursor);
            long fatherId = fileIdOf(cursor.root.get("m_Father"));
            cursor = fatherId == 0L ? null : byId.get(fatherId);
        }

        Vector3f totalPos = new Vector3f();
        Quaternionf totalRot = new Quaternionf();
        Vector3f totalScale = new Vector3f(1F, 1F, 1F);

        /* Skip root node (last element in chain) translation so prefab sits at Replay origin */
        for (int i = chain.size() - 1; i >= 0; i--)
        {
            Map<String, Object> m = chain.get(i).root;
            float[] lp = i == chain.size() - 1 ? new float[] {0F, 0F, 0F} : vec3Val(m.get("m_LocalPosition"), 0F, 0F, 0F);
            float[] lq = quatVal(m.get("m_LocalRotation"));
            float[] ls = vec3Val(m.get("m_LocalScale"), 1F, 1F, 1F);

            /* Unity LH -> MC RH: flip Z position and Z/W-relative handedness (x, y, -z) */
            Vector3f pMc = new Vector3f(lp[0], lp[1], -lp[2]).mul(totalScale);
            totalRot.transform(pMc);
            totalPos.add(pMc);

            Quaternionf qMc = new Quaternionf(-lq[0], -lq[1], lq[2], lq[3]).normalize();
            totalRot.mul(qMc);
            totalScale.mul(ls[0], ls[1], ls[2]);
        }

        emitter.localPos[0] = totalPos.x;
        emitter.localPos[1] = totalPos.y;
        emitter.localPos[2] = totalPos.z;
        emitter.localRotQuat[0] = totalRot.x;
        emitter.localRotQuat[1] = totalRot.y;
        emitter.localRotQuat[2] = totalRot.z;
        emitter.localRotQuat[3] = totalRot.w;
        emitter.localScale[0] = totalScale.x;
        emitter.localScale[1] = totalScale.y;
        emitter.localScale[2] = totalScale.z;
    }

    private static VfxEmitterDef.ShapeType mapShapeType(int unityType)
    {
        return switch (unityType)
        {
            case 0, 1 -> VfxEmitterDef.ShapeType.SPHERE;
            case 2, 3 -> VfxEmitterDef.ShapeType.HEMISPHERE;
            case 4, 7, 8, 9 -> VfxEmitterDef.ShapeType.CONE;
            case 5, 15, 16 -> VfxEmitterDef.ShapeType.BOX;
            case 10, 11 -> VfxEmitterDef.ShapeType.CIRCLE;
            case 12 -> VfxEmitterDef.ShapeType.EDGE;
            case 17 -> VfxEmitterDef.ShapeType.DONUT;
            default -> VfxEmitterDef.ShapeType.SPHERE;
        };
    }

    private static VfxEmitterDef.RenderMode mapRenderMode(int mode)
    {
        return switch (mode)
        {
            case 1 -> VfxEmitterDef.RenderMode.STRETCHED_BILLBOARD;
            case 2 -> VfxEmitterDef.RenderMode.HORIZONTAL_BILLBOARD;
            case 3 -> VfxEmitterDef.RenderMode.VERTICAL_BILLBOARD;
            case 4 -> VfxEmitterDef.RenderMode.MESH;
            case 5 -> VfxEmitterDef.RenderMode.NONE;
            default -> VfxEmitterDef.RenderMode.BILLBOARD;
        };
    }

    private static UnityCurve parseCurve(Object obj, float defaultScalar)
    {
        Map<String, Object> m = mapVal(obj);
        if (m == null) return UnityCurve.constant(defaultScalar);

        UnityCurve curve = new UnityCurve();
        curve.mode = intVal(m.get("minMaxState"), 0);
        curve.scalar = floatVal(m.get("scalar"), defaultScalar);
        curve.minScalar = floatVal(m.get("minScalar"), defaultScalar);

        parseAnimCurve(mapVal(m.get("maxCurve")), curve.maxCurve);
        parseAnimCurve(mapVal(m.get("minCurve")), curve.minCurve);
        return curve;
    }

    private static void parseAnimCurve(Map<String, Object> m, UnityCurve.Curve out)
    {
        if (m == null) return;
        out.preInfinity = intVal(m.get("preInfinity"), 2);
        out.postInfinity = intVal(m.get("postInfinity"), 2);
        List<Object> keys = listVal(m.get("m_Curve"));
        if (keys == null) return;

        for (Object kObj : keys)
        {
            Map<String, Object> km = mapVal(kObj);
            if (km == null) continue;
            UnityCurve.Keyframe kf = new UnityCurve.Keyframe();
            kf.time = floatVal(km.get("time"), 0F);
            kf.value = floatVal(km.get("value"), 1F);
            kf.inSlope = floatVal(km.get("inSlope"), 0F);
            kf.outSlope = floatVal(km.get("outSlope"), 0F);
            out.keys.add(kf);
        }
    }

    private static UnityCurve negateCurve(UnityCurve c)
    {
        c.scalar = -c.scalar;
        c.minScalar = -c.minScalar;
        return c;
    }

    private static UnityGradient parseGradient(Object obj)
    {
        UnityGradient g = new UnityGradient();
        Map<String, Object> m = mapVal(obj);
        if (m == null) return g;

        g.mode = intVal(m.get("minMaxState"), 0);
        System.arraycopy(colorVal(m.get("minColor")), 0, g.minColor, 0, 4);
        System.arraycopy(colorVal(m.get("maxColor")), 0, g.maxColor, 0, 4);
        parseSingleGradient(mapVal(m.get("maxGradient")), g.maxGradient);
        parseSingleGradient(mapVal(m.get("minGradient")), g.minGradient);
        return g;
    }

    private static void parseSingleGradient(Map<String, Object> m, UnityGradient.Gradient out)
    {
        if (m == null) return;
        out.gradientMode = intVal(m.get("m_Mode"), 0);
        int numColors = Math.min(8, intVal(m.get("m_NumColorKeys"), 0));
        int numAlphas = Math.min(8, intVal(m.get("m_NumAlphaKeys"), 0));

        for (int i = 0; i < numColors; i++)
        {
            float[] c = colorVal(m.get("key" + i));
            float t = floatVal(m.get("ctime" + i), 0F) / 65535F;
            out.colorKeys.add(new UnityGradient.ColorKey(t, c[0], c[1], c[2]));
        }

        for (int i = 0; i < numAlphas; i++)
        {
            float[] c = colorVal(m.get("key" + i));
            float t = floatVal(m.get("atime" + i), 0F) / 65535F;
            out.alphaKeys.add(new UnityGradient.AlphaKey(t, c[3]));
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapVal(Object o)
    {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> listVal(Object o)
    {
        return o instanceof List<?> l ? (List<Object>) l : null;
    }

    private static String strVal(Object o, String def)
    {
        return o == null ? def : o.toString();
    }

    private static int intVal(Object o, int def)
    {
        if (o == null) return def;
        try { return Integer.parseInt(o.toString().trim()); }
        catch (NumberFormatException e) { return def; }
    }

    private static long longVal(Object o, long def)
    {
        if (o == null) return def;
        try { return Long.parseLong(o.toString().trim()); }
        catch (NumberFormatException e) { return def; }
    }

    private static float floatVal(Object o, float def)
    {
        if (o == null) return def;
        String s = o.toString().trim();
        if ("Infinity".equalsIgnoreCase(s)) return Float.POSITIVE_INFINITY;
        if ("-Infinity".equalsIgnoreCase(s)) return Float.NEGATIVE_INFINITY;
        try { return Float.parseFloat(s); }
        catch (NumberFormatException e) { return def; }
    }

    private static long fileIdOf(Object o)
    {
        Map<String, Object> m = mapVal(o);
        return m == null ? 0L : longVal(m.get("fileID"), 0L);
    }

    private static String guidOf(Object o)
    {
        Map<String, Object> m = mapVal(o);
        if (m == null) return null;
        Object g = m.get("guid");
        return g == null ? null : g.toString().trim().toLowerCase(Locale.ROOT);
    }

    private static float[] vec2Val(Object o, float dx, float dy)
    {
        Map<String, Object> m = mapVal(o);
        if (m == null) return new float[] {dx, dy};
        return new float[] {floatVal(m.get("x"), dx), floatVal(m.get("y"), dy)};
    }

    private static float[] vec3Val(Object o, float dx, float dy, float dz)
    {
        Map<String, Object> m = mapVal(o);
        if (m == null) return new float[] {dx, dy, dz};
        return new float[] {floatVal(m.get("x"), dx), floatVal(m.get("y"), dy), floatVal(m.get("z"), dz)};
    }

    private static float[] quatVal(Object o)
    {
        Map<String, Object> m = mapVal(o);
        if (m == null) return new float[] {0F, 0F, 0F, 1F};
        return new float[] {
            floatVal(m.get("x"), 0F),
            floatVal(m.get("y"), 0F),
            floatVal(m.get("z"), 0F),
            floatVal(m.get("w"), 1F)
        };
    }

    private static float[] colorVal(Object o)
    {
        Map<String, Object> m = mapVal(o);
        if (m == null) return new float[] {1F, 1F, 1F, 1F};
        return new float[] {
            floatVal(m.get("r"), 1F),
            floatVal(m.get("g"), 1F),
            floatVal(m.get("b"), 1F),
            floatVal(m.get("a"), 1F)
        };
    }
}
