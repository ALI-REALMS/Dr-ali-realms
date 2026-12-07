package com.bbsvfx.vfx.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Complete Unity Shuriken {@code ParticleSystem} + {@code ParticleSystemRenderer} configuration.
 */
public final class VfxEmitterDef
{
    public enum ShapeType
    {
        POINT,
        SPHERE,
        HEMISPHERE,
        CIRCLE,
        BOX,
        CONE,
        DONUT,
        EDGE
    }

    public enum RenderMode
    {
        BILLBOARD,
        STRETCHED_BILLBOARD,
        HORIZONTAL_BILLBOARD,
        VERTICAL_BILLBOARD,
        MESH,
        NONE
    }

    public enum RenderAlignment
    {
        VIEW,
        WORLD,
        LOCAL,
        FACING,
        VELOCITY
    }

    public enum ScalingMode
    {
        HIERARCHY,
        LOCAL,
        SHAPE
    }

    public enum SortMode
    {
        AUTO,
        BY_DISTANCE,
        OLDEST_IN_FRONT,
        YOUNGEST_IN_FRONT,
        NONE
    }

    public enum InheritVelocityMode
    {
        INITIAL,
        CURRENT
    }

    public enum TrailMode
    {
        PER_PARTICLE,
        RIBBON
    }

    public String name = "Emitter";
    public boolean enabled = true;

    /* Transform relative to effect root (already converted to MC right-handed coordinates) */
    public final float[] localPos = {0F, 0F, 0F};
    public final float[] localRotQuat = {0F, 0F, 0F, 1F}; // x, y, z, w
    public final float[] localScale = {1F, 1F, 1F};

    /* Main Module */
    public float duration = 5F;
    public boolean looping = true;
    public boolean prewarm = false;
    public float simulationSpeed = 1F;
    public UnityCurve startDelay = UnityCurve.constant(0F);
    public UnityCurve startLifetime = UnityCurve.constant(1F);
    public UnityCurve startSpeed = UnityCurve.constant(1F);
    public boolean startSize3D = false;
    public UnityCurve startSize = UnityCurve.constant(0.35F);
    public UnityCurve startSizeY = UnityCurve.constant(0.35F);
    public UnityCurve startSizeZ = UnityCurve.constant(0.35F);
    public boolean startRotation3D = false;
    public UnityCurve startRotationX = UnityCurve.constant(0F);
    public UnityCurve startRotationY = UnityCurve.constant(0F);
    public UnityCurve startRotationZ = UnityCurve.constant(0F);
    public UnityGradient startColor = new UnityGradient();
    public UnityCurve gravityModifier = UnityCurve.constant(0F);
    public boolean localSpace = true;
    public ScalingMode scalingMode = ScalingMode.LOCAL;
    public int maxParticles = 500;
    public long randomSeed = 0L;
    public boolean autoRandomSeed = true;
    public float flipRotation = 0F;

    /* Inherit Velocity & Lifetime by Emitter Speed */
    public boolean inheritVelocityEnabled = false;
    public InheritVelocityMode inheritVelocityMode = InheritVelocityMode.INITIAL;
    public UnityCurve inheritVelocityCurve = UnityCurve.constant(0F);

    public boolean lifetimeByEmitterSpeedEnabled = false;
    public UnityCurve lifetimeByEmitterSpeedCurve = UnityCurve.constant(1F);
    public float lifetimeByEmitterSpeedMin = 0F;
    public float lifetimeByEmitterSpeedMax = 1F;

    /* Emission Module */
    public boolean emissionEnabled = true;
    public UnityCurve rateOverTime = UnityCurve.constant(10F);
    public UnityCurve rateOverDistance = UnityCurve.constant(0F);
    public final List<Burst> bursts = new ArrayList<>();

    /* Shape Module */
    public boolean shapeEnabled = true;
    public ShapeType shapeType = ShapeType.SPHERE;
    public float shapeRadius = 0.5F;
    public float shapeRadiusThickness = 1F;
    public float shapeAngleDeg = 25F;
    public float shapeLength = 1F;
    public boolean coneVolume = false;
    public float shapeArcDeg = 360F;
    public float donutRadius = 0.2F;
    public boolean alignToDirection = false;
    public final float[] shapePos = {0F, 0F, 0F};
    public final float[] shapeRotDeg = {0F, 0F, 0F};
    public final float[] shapeScale = {1F, 1F, 1F};
    public float randomDirectionAmount = 0F;
    public float randomPositionAmount = 0F;
    public float sphericalDirectionAmount = 0F;

    /* Velocity & Force Modules */
    public boolean velocityOverLifetimeEnabled = false;
    public boolean velocityInWorldSpace = false;
    public UnityCurve velX = UnityCurve.constant(0F);
    public UnityCurve velY = UnityCurve.constant(0F);
    public UnityCurve velZ = UnityCurve.constant(0F);
    public UnityCurve orbitalX = UnityCurve.constant(0F);
    public UnityCurve orbitalY = UnityCurve.constant(0F);
    public UnityCurve orbitalZ = UnityCurve.constant(0F);
    public UnityCurve orbitalOffsetX = UnityCurve.constant(0F);
    public UnityCurve orbitalOffsetY = UnityCurve.constant(0F);
    public UnityCurve orbitalOffsetZ = UnityCurve.constant(0F);
    public UnityCurve radialVel = UnityCurve.constant(0F);
    public UnityCurve velocitySpeedModifier = UnityCurve.constant(1F);

    public boolean forceOverLifetimeEnabled = false;
    public boolean forceInWorldSpace = false;
    public UnityCurve forceX = UnityCurve.constant(0F);
    public UnityCurve forceY = UnityCurve.constant(0F);
    public UnityCurve forceZ = UnityCurve.constant(0F);

    public boolean clampVelocityEnabled = false;
    public boolean clampVelocitySeparateAxes = false;
    public boolean clampVelocityWorldSpace = false;
    public boolean dragByVelocity = false;
    public boolean dragBySize = false;
    public UnityCurve clampLimit = UnityCurve.constant(1F);
    public UnityCurve clampX = UnityCurve.constant(1F);
    public UnityCurve clampY = UnityCurve.constant(1F);
    public UnityCurve clampZ = UnityCurve.constant(1F);
    public UnityCurve clampDrag = UnityCurve.constant(0F);
    public float clampDampen = 0.1F;

    /* External Forces & Force Field Module */
    public boolean externalForcesEnabled = false;
    public float externalForcesMultiplier = 1F;
    public boolean forceFieldEnabled = false;
    public final float[] forceFieldDirection = {0F, 0F, 0F};
    public float forceFieldRadial = 0F;
    public float forceFieldVortex = 0F;
    public float forceFieldDrag = 0F;
    public float forceFieldRange = 6F;

    /* Lifetime Curves */
    public boolean sizeOverLifetimeEnabled = false;
    public boolean sizeOverLifetime3D = false;
    public UnityCurve sizeOverLifetime = UnityCurve.constant(1F);
    public UnityCurve sizeOverLifetimeY = UnityCurve.constant(1F);
    public UnityCurve sizeOverLifetimeZ = UnityCurve.constant(1F);

    public boolean sizeBySpeedEnabled = false;
    public boolean sizeBySpeed3D = false;
    public UnityCurve sizeBySpeed = UnityCurve.constant(1F);
    public UnityCurve sizeBySpeedY = UnityCurve.constant(1F);
    public UnityCurve sizeBySpeedZ = UnityCurve.constant(1F);
    public float sizeBySpeedRangeMin = 0F;
    public float sizeBySpeedRangeMax = 1F;

    public boolean colorOverLifetimeEnabled = false;
    public UnityGradient colorOverLifetime = new UnityGradient();

    public boolean colorBySpeedEnabled = false;
    public UnityGradient colorBySpeedGradient = new UnityGradient();
    public float colorBySpeedRangeMin = 0F;
    public float colorBySpeedRangeMax = 1F;

    public boolean rotationOverLifetimeEnabled = false;
    public boolean rotationOverLifetime3D = false;
    public UnityCurve rotationOverLifetimeX = UnityCurve.constant(0F);
    public UnityCurve rotationOverLifetimeY = UnityCurve.constant(0F);
    public UnityCurve rotationOverLifetimeZ = UnityCurve.constant(0F);

    public boolean rotationBySpeedEnabled = false;
    public UnityCurve rotationBySpeed = UnityCurve.constant(0F);
    public float rotationBySpeedRangeMin = 0F;
    public float rotationBySpeedRangeMax = 1F;

    /* World Collision Module */
    public boolean collisionEnabled = false;
    public UnityCurve collisionBounce = UnityCurve.constant(0.35F);
    public UnityCurve collisionDampen = UnityCurve.constant(0.25F);
    public UnityCurve collisionLifetimeLoss = UnityCurve.constant(0F);
    public float collisionRadiusScale = 1F;
    public float collisionMinSpeed = 0F;
    public float collisionMaxSpeed = Float.POSITIVE_INFINITY;

    /* Noise Module */
    public boolean noiseEnabled = false;
    public UnityCurve noiseStrength = UnityCurve.constant(0F);
    public float noiseFrequency = 0.5F;
    public UnityCurve noiseScrollSpeed = UnityCurve.constant(0F);
    public int noiseOctaves = 1;
    public float noiseOctaveMultiplier = 0.5F;
    public float noiseOctaveScale = 2F;
    public boolean noiseDamping = true;
    public float noisePositionAmount = 1F;

    /* Custom Data Module (Custom1 float stream fed into URP/Vefects shaders) */
    public boolean customDataEnabled = false;
    public int customDataMode0 = 0; // 0 = Disabled, 1 = Vector, 2 = Color
    public UnityCurve customDataX = UnityCurve.constant(0F);
    public UnityCurve customDataY = UnityCurve.constant(0F);
    public UnityCurve customDataZ = UnityCurve.constant(0F);
    public UnityCurve customDataW = UnityCurve.constant(0F);

    /* Texture Sheet Animation */
    public boolean uvAnimEnabled = false;
    public int tilesX = 1;
    public int tilesY = 1;
    public UnityCurve uvFrameOverTime = UnityCurve.constant(0F);
    public UnityCurve uvStartFrame = UnityCurve.constant(0F);
    public int uvCycles = 1;
    public boolean uvSingleRow = false;
    public int uvRowMode = 0; // 0 = Custom, 1 = Random, 2 = Mesh index
    public int uvRowIndex = 0;
    public int uvTimeMode = 0; // 0 = Lifetime, 1 = Speed, 2 = FPS
    public float uvFps = 30F;
    public float uvSpeedMin = 0F;
    public float uvSpeedMax = 1F;
    public boolean uvFlipU = false;
    public boolean uvFlipV = false;

    /* Trails Module */
    public boolean trailEnabled = false;
    public TrailMode trailMode = TrailMode.PER_PARTICLE;
    public float trailRatio = 1F;
    public int trailRibbonCount = 1;
    public boolean trailSplitSubEmitterRibbons = false;
    public boolean trailWorldSpace = true;
    public boolean trailInheritParticleColor = true;
    public UnityCurve trailLifetime = UnityCurve.constant(0.35F);
    public UnityCurve trailWidthOverTrail = UnityCurve.constant(1F);
    public UnityGradient trailColorOverLifetime = new UnityGradient();
    public UnityGradient trailColorOverTrail = new UnityGradient();
    public float trailMinVertexDistance = 0.12F;
    public boolean trailDieWithParticles = true;

    /* Sub-Emitters */
    public boolean isSubEmitter = false;
    public final List<SubEmitterBinding> subEmitters = new ArrayList<>();

    /* Renderer */
    public RenderMode renderMode = RenderMode.BILLBOARD;
    public RenderAlignment renderAlignment = RenderAlignment.VIEW;
    public String meshName = "quad";
    public final List<String> meshVariants = new ArrayList<>();
    public float lengthScale = 2F;
    public float velocityScale = 0F;
    public float cameraVelocityScale = 0F;
    public float normalDirection = 1F;
    public float minParticleSize = 0F;
    public float maxParticleSize = 8F;
    public SortMode sortMode = SortMode.AUTO;
    public float sortingFudge = 0F;
    public int sortingOrder = 0;
    public final float[] pivot = {0F, 0F, 0F};
    public final float[] flip = {0F, 0F, 0F};
    public VfxMaterialDef material = new VfxMaterialDef();
    public VfxMaterialDef trailMaterial = null;

    public static final class SubEmitterBinding
    {
        public int type; // 0 = Birth, 1 = Collision, 2 = Death
        public int targetEmitterIndex = -1;
        public float probability = 1F;
    }

    public static final class Burst
    {
        public float time = 0F;
        public UnityCurve count = UnityCurve.constant(10F);
        public int cycleCount = 1;
        public float repeatInterval = 0.01F;
        public float probability = 1F;
    }
}
