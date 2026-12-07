package com.bbsvfx.client.render;

import com.bbsvfx.BBSVfxAddon;
import com.bbsvfx.client.compat.VfxCompat;
import com.bbsvfx.vfx.IVfxFilmAccess;
import com.bbsvfx.vfx.PowersFXClip;
import com.bbsvfx.vfx.loader.VfxAssetManager;
import com.bbsvfx.vfx.model.VfxEffectDef;
import com.bbsvfx.vfx.model.VfxEmitterDef;
import com.bbsvfx.vfx.model.VfxMaterialDef;
import com.bbsvfx.vfx.model.VfxMeshLibrary;
import com.bbsvfx.vfx.sim.VfxEffectInstance;
import com.bbsvfx.vfx.sim.VfxEmitterInstance;
import com.bbsvfx.vfx.sim.VfxParticle;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.VertexSorter;
import mchorse.bbs_mod.api.client.events.FilmEvents;
import mchorse.bbs_mod.client.BBSRendering;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.FilmMatrices;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.utils.Pair;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.Clips;
import mchorse.bbs_mod.utils.interps.Lerps;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.resource.ResourceFactory;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Renders active {@link PowersFXClip} Unity VFX simulations inside BBS's world/film pass
 * using the film camera and the Unity particle material.
 */
public final class VfxWorldRenderer
{
    private static final Map<BaseFilmController, Map<PowersFXClip, CachedInstance>> CONTROLLERS = new IdentityHashMap<>();

    private static final Vector3f CAM_RIGHT = new Vector3f();
    private static final Vector3f CAM_UP = new Vector3f();
    private static final Vector3f CAM_FORWARD = new Vector3f();
    private static final Vector3f TMP_POS = new Vector3f();
    private static final Vector3f TMP_VEL = new Vector3f();
    private static final Vector3f TMP_SIDE = new Vector3f();
    private static final Vector3f TMP_AXIS_U = new Vector3f();
    private static final Vector3f TMP_AXIS_V = new Vector3f();
    private static final Vector3f TMP_NORMAL = new Vector3f();
    private static final Vector3f TMP_BASE_U = new Vector3f();
    private static final Vector3f TMP_BASE_V = new Vector3f();
    private static final Vector3f TMP_BASE_N = new Vector3f();
    private static final Vector3f TMP_LU = new Vector3f();
    private static final Vector3f TMP_LV = new Vector3f();
    private static final Vector3f TMP_P0 = new Vector3f();
    private static final Vector3f TMP_P1 = new Vector3f();
    private static final Vector3f TMP_P2 = new Vector3f();
    private static final Vector3f TMP_E1 = new Vector3f();
    private static final Vector3f TMP_E2 = new Vector3f();
    private static final Quaternionf TMP_QUAT = new Quaternionf();
    private static final Matrix4f TMP_MESH_MAT = new Matrix4f();
    private static final List<SortableParticle> SORT_SCRATCH = new ArrayList<>();
    private static final List<VfxParticle> ORDERED_SCRATCH = new ArrayList<>();
    private static final List<TranslucentItem> TRANSLUCENT_SCRATCH = new ArrayList<>();
    private static final float[] TMP_RGB = new float[3];
    static final float[] TMP_TRAIL_RGBA = new float[4];

    private static final ArrayDeque<List<FilmDraw>> WORLD_DRAWS = new ArrayDeque<>();
    private static ShaderProgram vfxParticleShader;
    private static boolean shaderAttempted = false;
    private static boolean eventsRegistered = false;
    private static int softDepthFbo = 0;
    private static int softDepthTex = 0;
    private static int softDepthW = 0;
    private static int softDepthH = 0;
    private static boolean softDepthActive = false;
    private static final List<VfxParticle> RIBBON_SCRATCH = new ArrayList<>();
    private static final Comparator<VfxParticle> RIBBON_ORDER = (a, b) -> Integer.compare(a.id, b.id);

    private VfxWorldRenderer()
    {}

    public static void reloadParticleShader(ResourceManager manager)
    {
        shaderAttempted = true;
        if (vfxParticleShader != null)
        {
            vfxParticleShader.close();
            vfxParticleShader = null;
        }
        if (manager == null)
        {
            VfxBloom.reloadShader(null);
            VfxUnityRenderer.reloadShader(null);
            return;
        }

        ResourceFactory factory = (id) ->
        {
            if (id.getPath().contains("/core/"))
            {
                return manager.getResource(new Identifier(BBSVfxAddon.MOD_ID, id.getPath()));
            }
            return manager.getResource(id);
        };
        VfxBloom.reloadShader(factory);
        VfxUnityRenderer.reloadShader(factory);
        try
        {
            vfxParticleShader = new ShaderProgram(factory, "vfx_particle", VertexFormats.POSITION_TEXTURE_COLOR);
        }
        catch (Exception e)
        {
            BBSVfxAddon.LOGGER.warn("Failed loading soft VFX particle shader; falling back to vanilla: {}", e.getMessage());
            vfxParticleShader = null;
        }
    }

    public static ShaderProgram getParticleShader()
    {
        if (!shaderAttempted && RenderSystem.isOnRenderThread())
        {
            reloadParticleShader(MinecraftClient.getInstance().getResourceManager());
        }
        return vfxParticleShader != null ? vfxParticleShader : GameRenderer.getPositionTexColorProgram();
    }

    public static void register()
    {
        if (eventsRegistered)
        {
            return;
        }
        eventsRegistered = true;

        FilmEvents.CREATED.register((controller) -> CONTROLLERS.computeIfAbsent(controller, (k) -> new IdentityHashMap<>()));
        FilmEvents.RENDER_AFTER.register(VfxWorldRenderer::onFilmRender);
        FilmEvents.SHUTDOWN.register((controller) ->
        {
            CONTROLLERS.remove(controller);
            for (List<FilmDraw> frame : WORLD_DRAWS)
            {
                frame.removeIf(draw -> draw.controller == controller);
            }
        });
    }

    private static void onFilmRender(BaseFilmController controller, WorldRenderContext context)
    {
        /* Never render particle VFX into Iris shadow maps or while film is missing */
        if (controller == null || context == null || BBSRendering.isIrisShadowPass())
        {
            return;
        }

        Film film = controller.film;
        if (!(film instanceof IVfxFilmAccess access))
        {
            return;
        }

        Clips vfxClips = access.bbsvfx$getVfxClips();
        if (vfxClips == null || vfxClips.get().isEmpty())
        {
            return;
        }

        Map<PowersFXClip, CachedInstance> clipMap = CONTROLLERS.computeIfAbsent(controller, (k) -> new IdentityHashMap<>());
        float transition = controller.paused ? 0F : context.tickDelta();
        float filmTick = controller.getTick() + transition;

        Camera camera = context.camera();
        Vec3d camPos = camera.getPos();
        Quaternionf camRot = camera.getRotation();

        /* Prune clips no longer in the film */
        Iterator<Map.Entry<PowersFXClip, CachedInstance>> pruneIt = clipMap.entrySet().iterator();
        while (pruneIt.hasNext())
        {
            PowersFXClip key = pruneIt.next().getKey();
            if (!vfxClips.get().contains(key))
            {
                pruneIt.remove();
            }
        }

        MatrixStack stack = context.matrixStack();
        if (stack == null)
        {
            return;
        }

        Matrix4f view = stack.peek().getPositionMatrix();
        List<FilmDraw> deferred = BBSRendering.isIrisShadersEnabled() ? WORLD_DRAWS.peek() : null;
        VfxBlockCollision collision = context.world() == null ? null : new VfxBlockCollision(context.world());
        int unityScene = 31 * System.identityHashCode(controller) + System.identityHashCode(context.world());
        List<FilmEffect> draws = new ArrayList<>();

        for (Clip rawClip : vfxClips.get())
        {
            if (!(rawClip instanceof PowersFXClip clip) || !clip.enabled.get())
            {
                continue;
            }

            int startTick = clip.tick.get();
            int duration = clip.duration.get();

            if (filmTick < startTick || filmTick >= startTick + duration)
            {
                CachedInstance cached = clipMap.get(clip);
                if (cached != null)
                {
                    cached.instance.reset();
                }
                continue;
            }

            String replayId = clip.targetReplayId.get();
            String effectId = clip.effectId.get();

            if (replayId == null || replayId.isEmpty() || effectId == null || effectId.isEmpty())
            {
                continue;
            }

            IEntity entity = controller.getEntities().get(replayId);
            VfxEffectDef def = VfxAssetManager.get(effectId);

            if (entity == null || def == null)
            {
                continue;
            }

            long seed = 0x5A17C0DEL ^ effectId.hashCode() ^ (replayId.hashCode() * 31L);
            CachedInstance cached = clipMap.get(clip);
            if (cached == null || cached.effectDef != def)
            {
                cached = new CachedInstance(def, new VfxEffectInstance(def, seed));
                clipMap.put(clip, cached);
            }

            boolean paused = controller.paused;
            double worldX = paused ? entity.getX() : Lerps.lerp(entity.getPrevX(), entity.getX(), transition);
            double worldY = paused ? entity.getY() : Lerps.lerp(entity.getPrevY(), entity.getY(), transition);
            double worldZ = paused ? entity.getZ() : Lerps.lerp(entity.getPrevZ(), entity.getZ(), transition);
            float bodyYaw = paused ? entity.getBodyYaw() : Lerps.lerp(entity.getPrevBodyYaw(), entity.getBodyYaw(), transition);

            var anchor = VfxCompat.getAnchor(entity);
            if (anchor != null && anchor.hasTarget())
            {
                float renderT = paused ? 1F : transition;
                Matrix4f defaultMat = FilmMatrices.getMatrixForRenderWithRotation(entity, 0D, 0D, 0D, renderT);
                Pair<Matrix4f, Float> anchorPair = FilmMatrices.getTotalMatrix(
                    controller.getEntities(), anchor, defaultMat, 0D, 0D, 0D, renderT, 0, false
                );
                if (anchorPair != null && anchorPair.a != null)
                {
                    anchorPair.a.getTranslation(TMP_POS);
                    worldX = TMP_POS.x;
                    worldY = TMP_POS.y;
                    worldZ = TMP_POS.z;
                }
            }

            cached.instance.setWorldCollision(collision);
            cached.instance.syncTo(clip, filmTick - startTick, worldX, worldY, worldZ, bodyYaw);

            draws.add(new FilmEffect(cached.instance, null));
        }

        if (draws.isEmpty())
        {
            return;
        }

        if (deferred != null)
        {
            deferred.removeIf(draw -> draw.controller != null && draw.controller == controller);
            deferred.add(new FilmDraw(controller, unityScene, draws, camPos, new Quaternionf(camRot),
                new Matrix4f(view), new Matrix4f(RenderSystem.getModelViewMatrix()),
                new Matrix4f(RenderSystem.getProjectionMatrix()), RenderSystem.getVertexSorting()));
        }
        else
        {
            renderFilm(draws, view, camPos, camRot, unityScene);
        }
    }

    /** Binding between a film's {@link BaseFilmController} and the {@link Replay} owning an entity. */
    public record ReplayBinding(BaseFilmController controller, Replay replay) {}

    /**
     * Resolves the active film controller and replay for {@code entity}, or {@code null} when
     * rendering outside a Replay (such as a Model Block, UI preview, or morphed player).
     */
    public static ReplayBinding findReplayBinding(IEntity entity)
    {
        if (entity == null || CONTROLLERS.isEmpty())
        {
            return null;
        }

        for (BaseFilmController controller : CONTROLLERS.keySet())
        {
            if (controller == null || controller.film == null)
            {
                continue;
            }
            for (Replay replay : controller.film.replays.getList())
            {
                if (controller.entities.get(replay.getId()) == entity)
                {
                    return new ReplayBinding(controller, replay);
                }
            }
        }
        return null;
    }

    /**
     * Renders a standalone {@link VfxEffectInstance} (such as from {@code VfxFormRenderer})
     * in either the world pass (deferring past Iris composite if active) or directly in UI/preview space.
     */
    public static void renderFormEffect(
        VfxEffectInstance instance,
        Matrix4f view,
        Vec3d camPos,
        Quaternionf camRot,
        boolean allowIrisDefer
    )
    {
        if (instance == null || view == null || camPos == null || camRot == null)
        {
            return;
        }
        List<FilmDraw> deferred = allowIrisDefer ? WORLD_DRAWS.peek() : null;
        List<FilmEffect> single = List.of(new FilmEffect(instance, null));
        if (deferred != null)
        {
            deferred.add(new FilmDraw(null, 0, single, camPos, new Quaternionf(camRot),
                new Matrix4f(view), new Matrix4f(RenderSystem.getModelViewMatrix()),
                new Matrix4f(RenderSystem.getProjectionMatrix()), RenderSystem.getVertexSorting()));
        }
        else
        {
            renderFilm(single, view, camPos, camRot, 0, allowIrisDefer);
        }
    }

    public static void beginWorldFrame()
    {
        // Portal renders can enter WorldRenderer again before the parent reaches Iris's final pass.
        WORLD_DRAWS.push(new ArrayList<>());
    }

    public static void endWorldFrame()
    {
        List<FilmDraw> deferred = WORLD_DRAWS.poll();
        if (deferred == null || deferred.isEmpty() || BBSRendering.isIrisShadowPass())
        {
            return;
        }

        Matrix4f previousProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var previousSorting = RenderSystem.getVertexSorting();
        MatrixStack modelViewStack = RenderSystem.getModelViewStack();
        modelViewStack.push();

        try
        {
            for (FilmDraw draw : deferred)
            {
                modelViewStack.peek().getPositionMatrix().set(draw.modelView);
                RenderSystem.applyModelViewMatrix();
                RenderSystem.setProjectionMatrix(draw.projection, draw.sorting);
                renderFilm(draw.effects, draw.view, draw.cameraPos, draw.cameraRotation, draw.unityScene);
            }
        }
        finally
        {
            modelViewStack.pop();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(previousProjection, previousSorting);
        }
    }

    private static void renderFilm(List<FilmEffect> draws, Matrix4f view, Vec3d camPos, Quaternionf camRot, int unityScene)
    {
        renderFilm(draws, view, camPos, camRot, unityScene, true);
    }

    private static void renderFilm(List<FilmEffect> draws, Matrix4f view, Vec3d camPos, Quaternionf camRot, int unityScene, boolean allowBloom)
    {
        CAM_RIGHT.set(1F, 0F, 0F).rotate(camRot);
        CAM_UP.set(0F, 1F, 0F).rotate(camRot);
        CAM_FORWARD.set(0F, 0F, -1F).rotate(camRot);

        float[] shaderColor = RenderSystem.getShaderColor().clone();
        ShaderProgram previousShader = RenderSystem.getShader();
        ShaderProgram particleShader = getParticleShader();
        int previousTexture = RenderSystem.getShaderTexture(0);
        if (particleShader != null)
        {
            // Iris FinalPassRenderer leaves GL program 0 bound without resetting ShaderProgram.activeProgramGlRef.
            particleShader.unbind();
        }
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        softDepthActive = allowBloom && hasAnySoftParticle(draws) && captureSoftDepth();
        try
        {
            List<VfxEffectInstance> local = new ArrayList<>(draws.size());
            for (FilmEffect draw : draws)
            {
                local.add(draw.instance);
                renderEffect(draw.instance, view, camPos);
            }
            if (allowBloom && vfxParticleShader != null && local.stream().anyMatch(VfxBloom::hasEmission))
            {
                VfxBloom.WORLD.render(() ->
                {
                    for (VfxEffectInstance effect : local)
                    {
                        drawEmission(effect, view, camPos);
                    }
                });
            }
        }
        finally
        {
            softDepthActive = false;
            RenderSystem.setShaderTexture(1, 0);
            BufferRenderer.resetCurrentVertexBuffer();
            if (particleShader != null)
            {
                particleShader.unbind();
            }
            RenderSystem.setShader(() -> previousShader);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            RenderSystem.bindTexture(previousTexture);
            RenderSystem.setShaderTexture(0, previousTexture);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
        }
    }

    private static void drawEmission(VfxEffectInstance effect, Matrix4f view, Vec3d camPos)
    {
        BufferBuilder builder = Tessellator.getInstance().getBuffer();
        float tint = effect.getClipTintMaxRgb();
        for (VfxEmitterInstance emitter : effect.emitters)
        {
            if (emitter.particles.isEmpty() || emitter.def.renderMode == VfxEmitterDef.RenderMode.NONE)
            {
                continue;
            }
            if (VfxBloom.hasBloom(emitter.def.material, tint))
            {
                drawEmitterParticles(emitter, tint, builder, view, camPos);
            }
            VfxMaterialDef trail = emitter.def.trailMaterial == null ? emitter.def.material : emitter.def.trailMaterial;
            if (emitter.def.trailEnabled && VfxBloom.hasBloom(trail, tint))
            {
                drawEmitterTrails(emitter, tint, builder, view, camPos);
            }
        }
    }

    private static void renderEffect(VfxEffectInstance instance, Matrix4f viewMatrix, Vec3d camPos)
    {
        BufferBuilder builder = Tessellator.getInstance().getBuffer();
        float clipTintMax = instance.getClipTintMaxRgb();

        int translucentCount = 0;

        /* Pass 1: Depth-writing emitters; collect translucent ALPHA/MULTIPLY particles */
        for (VfxEmitterInstance emitter : instance.emitters)
        {
            if (emitter.particles.isEmpty() || emitter.def.renderMode == VfxEmitterDef.RenderMode.NONE)
            {
                continue;
            }

            VfxMaterialDef mat = emitter.def.material;
            VfxMaterialDef.BlendMode effectiveBlend = resolveEffectiveBlendMode(mat, clipTintMax);
            boolean isMesh = emitter.def.renderMode == VfxEmitterDef.RenderMode.MESH;

            if ((isMesh || mat.alphaCutoff >= 0.1F) && mat.zWrite && effectiveBlend == VfxMaterialDef.BlendMode.ALPHA)
            {
                drawEmitterParticles(emitter, clipTintMax, builder, viewMatrix, camPos);
            }
            else if (effectiveBlend != VfxMaterialDef.BlendMode.ADDITIVE)
            {
                Matrix4f emMat = emitter.getEmitterWorldMatrix();
                VfxEmitterDef.SortMode sortMode = emitter.def.sortMode;
                float fudge = emitter.def.sortingFudge;
                float emitterSortDist = 0F;
                if (sortMode != VfxEmitterDef.SortMode.AUTO && sortMode != VfxEmitterDef.SortMode.BY_DISTANCE)
                {
                    emMat.getTranslation(TMP_POS);
                    float edx = (float) (TMP_POS.x - camPos.x);
                    float edy = (float) (TMP_POS.y - camPos.y);
                    float edz = (float) (TMP_POS.z - camPos.z);
                    emitterSortDist = (float) Math.sqrt(edx * edx + edy * edy + edz * edz) + fudge;
                }

                for (int i = 0; i < emitter.particles.size(); i++)
                {
                    VfxParticle p = emitter.particles.get(i);
                    float alpha = p.rgba[3] * mat.tint[3];
                    if (alpha <= 0.002F)
                    {
                        continue;
                    }
                    float sortKey;
                    float subKey = 0F;
                    if (sortMode == VfxEmitterDef.SortMode.AUTO || sortMode == VfxEmitterDef.SortMode.BY_DISTANCE)
                    {
                        TMP_POS.set(p.x, p.y, p.z);
                        if (emitter.def.localSpace)
                        {
                            emMat.transformPosition(TMP_POS);
                        }
                        float dx = (float) (TMP_POS.x - camPos.x);
                        float dy = (float) (TMP_POS.y - camPos.y);
                        float dz = (float) (TMP_POS.z - camPos.z);
                        sortKey = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) + fudge;
                    }
                    else
                    {
                        sortKey = emitterSortDist;
                        subKey = switch (sortMode)
                        {
                            case OLDEST_IN_FRONT -> -p.age;
                            case YOUNGEST_IN_FRONT -> p.age;
                            default -> -p.id;
                        };
                    }

                    while (TRANSLUCENT_SCRATCH.size() <= translucentCount)
                    {
                        TRANSLUCENT_SCRATCH.add(new TranslucentItem());
                    }
                    TranslucentItem item = TRANSLUCENT_SCRATCH.get(translucentCount++);
                    item.emitter = emitter;
                    item.particle = p;
                    item.distSq = sortKey;
                    item.subKey = subKey;
                }
            }
        }

        /* Pass 2: Cross-emitter back-to-front sorted translucent particles (batches same emitter runs) */
        if (translucentCount > 0)
        {
            List<TranslucentItem> slice = TRANSLUCENT_SCRATCH.subList(0, translucentCount);
            slice.sort((a, b) ->
            {
                int cmp = Float.compare(b.distSq, a.distSq);
                if (cmp != 0)
                {
                    return cmp;
                }
                if (a.emitter == b.emitter)
                {
                    return Float.compare(b.subKey, a.subKey);
                }
                return Integer.compare(a.emitter.def.sortingOrder, b.emitter.def.sortingOrder);
            });

            int runStart = 0;
            while (runStart < translucentCount)
            {
                VfxEmitterInstance runEmitter = TRANSLUCENT_SCRATCH.get(runStart).emitter;
                int runEnd = runStart + 1;
                while (runEnd < translucentCount && TRANSLUCENT_SCRATCH.get(runEnd).emitter == runEmitter)
                {
                    runEnd++;
                }
                drawParticleSlice(runEmitter, TRANSLUCENT_SCRATCH, runStart, runEnd, clipTintMax, builder, viewMatrix, camPos);
                runStart = runEnd;
            }
        }

        /* Pass 3: Additive & premultiplied HDR glow emitters on top */
        for (VfxEmitterInstance emitter : instance.emitters)
        {
            if (emitter.particles.isEmpty() || emitter.def.renderMode == VfxEmitterDef.RenderMode.NONE)
            {
                continue;
            }

            VfxMaterialDef mat = emitter.def.material;
            VfxMaterialDef.BlendMode effectiveBlend = resolveEffectiveBlendMode(mat, clipTintMax);
            if (effectiveBlend == VfxMaterialDef.BlendMode.ADDITIVE)
            {
                drawEmitterParticles(emitter, clipTintMax, builder, viewMatrix, camPos);
            }
        }

        /* Pass 4: Particle trails */
        for (VfxEmitterInstance emitter : instance.emitters)
        {
            if (emitter.def.trailEnabled && !emitter.particles.isEmpty())
            {
                drawEmitterTrails(emitter, clipTintMax, builder, viewMatrix, camPos);
            }
        }
    }

    private static void drawParticleSlice(
        VfxEmitterInstance emitter,
        List<TranslucentItem> items,
        int startIdx,
        int endIdx,
        float clipTintMax,
        BufferBuilder builder,
        Matrix4f viewMatrix,
        Vec3d camPos
    )
    {
        VfxMaterialDef mat = emitter.def.material;
        VfxMaterialDef.BlendMode effectiveBlend = resolveEffectiveBlendMode(mat, clipTintMax);
        VfxTextureStore.resolveAndBind(mat);

        Matrix4f emMat = emitter.getEmitterWorldMatrix();
        int tilesX = Math.max(1, emitter.def.uvAnimEnabled ? emitter.def.tilesX : 1);
        int tilesY = Math.max(1, emitter.def.uvAnimEnabled ? emitter.def.tilesY : 1);
        float tileW = 1F / tilesX;
        float tileH = 1F / tilesY;
        float flowU = mat.uvFlowX * emitter.getEmitterAge();
        float flowV = mat.uvFlowY * emitter.getEmitterAge();
        boolean isMesh = emitter.def.renderMode == VfxEmitterDef.RenderMode.MESH;
        VfxMeshLibrary.MeshData mesh = isMesh ? VfxMeshLibrary.get(emitter.def.meshName) : null;

        boolean began = false;
        int activeBucket = Integer.MIN_VALUE;
        for (int i = startIdx; i < endIdx; i++)
        {
            VfxParticle p = items.get(i).particle;
            int bucket = quantizeErosionBucket(emitter, p);
            if (!began || bucket != activeBucket)
            {
                if (began)
                {
                    submitBuffer(builder, mat, effectiveBlend, isMesh, activeBucket >= 0 ? activeBucket / 20F : -1F);
                }
                builder.begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_TEXTURE_COLOR);
                began = true;
                activeBucket = bucket;
            }
            emitSingleParticleGeometry(
                emitter, p, mat, effectiveBlend,
                emMat, tilesX, tilesY, tileW, tileH, flowU, flowV, isMesh, mesh,
                builder, viewMatrix, camPos
            );
        }
        if (began)
        {
            submitBuffer(builder, mat, effectiveBlend, isMesh, activeBucket >= 0 ? activeBucket / 20F : -1F);
        }
    }

    private static void drawEmitterParticles(
        VfxEmitterInstance emitter,
        float clipTintMax,
        BufferBuilder builder,
        Matrix4f viewMatrix,
        Vec3d camPos
    )
    {
        VfxMaterialDef mat = emitter.def.material;
        VfxMaterialDef.BlendMode effectiveBlend = resolveEffectiveBlendMode(mat, clipTintMax);
        VfxTextureStore.resolveAndBind(mat);

        Matrix4f emMat = emitter.getEmitterWorldMatrix();

        int tilesX = Math.max(1, emitter.def.uvAnimEnabled ? emitter.def.tilesX : 1);
        int tilesY = Math.max(1, emitter.def.uvAnimEnabled ? emitter.def.tilesY : 1);
        float tileW = 1F / tilesX;
        float tileH = 1F / tilesY;
        float flowU = mat.uvFlowX * emitter.getEmitterAge();
        float flowV = mat.uvFlowY * emitter.getEmitterAge();
        boolean isMesh = emitter.def.renderMode == VfxEmitterDef.RenderMode.MESH;
        VfxMeshLibrary.MeshData mesh = isMesh ? VfxMeshLibrary.get(emitter.def.meshName) : null;

        List<VfxParticle> order = effectiveBlend == VfxMaterialDef.BlendMode.ALPHA && !VfxBloom.isCapturing()
            ? sortParticlesBackToFront(emitter.particles, emMat, emitter.def.localSpace, (float) camPos.x, (float) camPos.y, (float) camPos.z)
            : emitter.particles;

        boolean began = false;
        int activeBucket = Integer.MIN_VALUE;

        for (VfxParticle p : order)
        {
            float alpha = Math.max(0F, Math.min(1F, p.rgba[3] * mat.tint[3]));
            if (alpha <= 0.002F)
            {
                continue;
            }

            int bucket = quantizeErosionBucket(emitter, p);
            if (!began || bucket != activeBucket)
            {
                if (began)
                {
                    submitBuffer(builder, mat, effectiveBlend, isMesh, activeBucket >= 0 ? activeBucket / 20F : -1F);
                }
                builder.begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_TEXTURE_COLOR);
                began = true;
                activeBucket = bucket;
            }

            emitSingleParticleGeometry(
                emitter, p, mat, effectiveBlend,
                emMat, tilesX, tilesY, tileW, tileH, flowU, flowV, isMesh, mesh,
                builder, viewMatrix, camPos
            );
        }

        if (!began)
        {
            return;
        }

        submitBuffer(builder, mat, effectiveBlend, isMesh, activeBucket >= 0 ? activeBucket / 20F : -1F);
    }

    private static void emitSingleParticleGeometry(
        VfxEmitterInstance emitter,
        VfxParticle p,
        VfxMaterialDef mat,
        VfxMaterialDef.BlendMode effectiveBlend,
        Matrix4f emMat,
        int tilesX,
        int tilesY,
        float tileW,
        float tileH,
        float flowU,
        float flowV,
        boolean isMesh,
        VfxMeshLibrary.MeshData mesh,
        BufferBuilder builder,
        Matrix4f viewMatrix,
        Vec3d camPos
    )
    {
        float alpha = Math.max(0F, Math.min(1F, p.rgba[3] * mat.tint[3]));

        TMP_POS.set(p.x, p.y, p.z);
        if (emitter.def.localSpace)
        {
            emMat.transformPosition(TMP_POS);
        }

        float cx = (float) (TMP_POS.x - camPos.x);
        float cy = (float) (TMP_POS.y - camPos.y);
        float cz = (float) (TMP_POS.z - camPos.z);

        float rawR = Math.max(0F, p.rgba[0] * mat.tint[0] * mat.hdrBrightness);
        float rawG = Math.max(0F, p.rgba[1] * mat.tint[1] * mat.hdrBrightness);
        float rawB = Math.max(0F, p.rgba[2] * mat.tint[2] * mat.hdrBrightness);

        tonemapRgb(rawR, rawG, rawB, TMP_RGB);
        float r = TMP_RGB[0];
        float g = TMP_RGB[1];
        float b = TMP_RGB[2];

        int tileX = p.uvTileIndex % tilesX;
        int tileY = p.uvTileIndex / tilesX;
        float u0 = tileX * tileW * mat.uvScaleX + mat.uvOffsetX + flowU;
        float v0 = tileY * tileH * mat.uvScaleY + mat.uvOffsetY + flowV;
        float u1 = (tileX + 1) * tileW * mat.uvScaleX + mat.uvOffsetX + flowU;
        float v1 = (tileY + 1) * tileH * mat.uvScaleY + mat.uvOffsetY + flowV;

        boolean flipU = emitter.def.uvFlipU ^ (p.randUv < emitter.def.flip[0]);
        boolean flipV = emitter.def.uvFlipV ^ (p.randSize < emitter.def.flip[1]);
        if (flipU) { float tmp = u0; u0 = u1; u1 = tmp; }
        if (flipV) { float tmp = v0; v0 = v1; v1 = tmp; }

        if (isMesh && mesh != null)
        {
            if (p.meshIndex != 0)
            {
                mesh = VfxMeshLibrary.getParticleMesh(emitter.def, p.meshIndex);
            }
            emitMeshTriangles(
                builder, viewMatrix, mesh, emitter, p,
                cx, cy, cz, 0F, 0F, 0F, CAM_RIGHT, CAM_UP, CAM_FORWARD,
                u0, v0, u1, v1, r, g, b, alpha,
                effectiveBlend == VfxMaterialDef.BlendMode.ADDITIVE
            );
        }
        else
        {
            float hw = p.sizeX * 0.5F;
            float hh = p.sizeY * 0.5F;
            boolean screenSized = emitter.def.renderMode != VfxEmitterDef.RenderMode.HORIZONTAL_BILLBOARD
                && emitter.def.renderAlignment != VfxEmitterDef.RenderAlignment.WORLD
                && emitter.def.renderAlignment != VfxEmitterDef.RenderAlignment.LOCAL;
            if (screenSized)
            {
                float dist = Math.max(0.25F, (float) Math.sqrt(cx * cx + cy * cy + cz * cz));
                if (emitter.def.maxParticleSize > 0F)
                {
                    float maxH = Math.max(0.35F, dist * emitter.def.maxParticleSize * 0.72F);
                    hw = Math.min(hw, maxH);
                    hh = Math.min(hh, maxH);
                }
                if (emitter.def.minParticleSize > 0F)
                {
                    float minH = dist * emitter.def.minParticleSize * 0.5F;
                    hw = Math.max(hw, minH);
                    hh = Math.max(hh, minH);
                }
            }

            computeQuadAxes(
                emitter, p, hw, hh,
                cx, cy, cz,
                CAM_RIGHT, CAM_UP, CAM_FORWARD,
                TMP_AXIS_U, TMP_AXIS_V, TMP_NORMAL,
                TMP_VEL, TMP_SIDE
            );

            float px = cx + TMP_AXIS_U.x * (emitter.def.pivot[0] * 2F) + TMP_AXIS_V.x * (emitter.def.pivot[1] * 2F);
            float py = cy + TMP_AXIS_U.y * (emitter.def.pivot[0] * 2F) + TMP_AXIS_V.y * (emitter.def.pivot[1] * 2F);
            float pz = cz + TMP_AXIS_U.z * (emitter.def.pivot[0] * 2F) + TMP_AXIS_V.z * (emitter.def.pivot[1] * 2F);

            emitQuad(
                builder, viewMatrix,
                px, py, pz, TMP_AXIS_U, TMP_AXIS_V,
                u0, v0, u1, v1, r, g, b, alpha
            );
        }
    }

    private static void drawEmitterTrails(
        VfxEmitterInstance emitter,
        float clipTintMax,
        BufferBuilder builder,
        Matrix4f viewMatrix,
        Vec3d camPos
    )
    {
        drawEmitterTrails(emitter, clipTintMax, builder, viewMatrix, (float) camPos.x, (float) camPos.y, (float) camPos.z, CAM_FORWARD);
    }

    public static void drawEmitterTrails(
        VfxEmitterInstance emitter,
        float clipTintMax,
        BufferBuilder builder,
        Matrix4f viewMatrix,
        float camX, float camY, float camZ,
        Vector3f camForward
    )
    {
        if (emitter.def.trailMode == VfxEmitterDef.TrailMode.RIBBON)
        {
            drawEmitterRibbons(emitter, clipTintMax, builder, viewMatrix, camX, camY, camZ, camForward);
            return;
        }

        VfxMaterialDef mat = emitter.def.trailMaterial != null ? emitter.def.trailMaterial : emitter.def.material;
        VfxMaterialDef.BlendMode effectiveBlend = resolveEffectiveBlendMode(mat, clipTintMax);
        VfxTextureStore.resolveAndBind(mat);

        Matrix4f emMat = emitter.getEmitterWorldMatrix();
        boolean began = false;

        for (VfxParticle p : emitter.particles)
        {
            if (!p.hasTrail || p.trail.size() < 2)
            {
                continue;
            }

            VfxParticle.TrailPoint prev = null;
            int idx = 0;
            int count = p.trail.size() - 1;

            for (VfxParticle.TrailPoint cur : p.trail)
            {
                if (prev != null)
                {
                    Vector3f p0 = TMP_P0.set(prev.x, prev.y, prev.z);
                    Vector3f p1 = TMP_P1.set(cur.x, cur.y, cur.z);

                    if (emitter.def.localSpace)
                    {
                        emMat.transformPosition(p0);
                        emMat.transformPosition(p1);
                    }

                    p0.sub(camX, camY, camZ);
                    p1.sub(camX, camY, camZ);

                    TMP_VEL.set(p1).sub(p0);
                    TMP_SIDE.set(TMP_VEL).cross(camForward);

                    if (TMP_SIDE.lengthSquared() > 1e-6F)
                    {
                        if (!began)
                        {
                            builder.begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_TEXTURE_COLOR);
                            began = true;
                        }

                        TMP_SIDE.normalize();
                        float t0 = (float) (idx - 1) / count;
                        float t1 = (float) idx / count;
                        float w0 = prev.width * emitter.def.trailWidthOverTrail.evaluate(t0, p.randSize);
                        float w1 = cur.width * emitter.def.trailWidthOverTrail.evaluate(t1, p.randSize);

                        float a0 = Math.max(0F, Math.min(1F, (emitter.def.trailInheritParticleColor ? prev.a : 1F) * mat.tint[3]));
                        float a1 = Math.max(0F, Math.min(1F, (emitter.def.trailInheritParticleColor ? cur.a : 1F) * mat.tint[3]));

                        float tr0 = emitter.def.trailInheritParticleColor ? prev.r : 1F;
                        float tg0 = emitter.def.trailInheritParticleColor ? prev.g : 1F;
                        float tb0 = emitter.def.trailInheritParticleColor ? prev.b : 1F;
                        float tr1 = emitter.def.trailInheritParticleColor ? cur.r : 1F;
                        float tg1 = emitter.def.trailInheritParticleColor ? cur.g : 1F;
                        float tb1 = emitter.def.trailInheritParticleColor ? cur.b : 1F;
                        if (emitter.def.trailColorOverLifetime != null)
                        {
                            emitter.def.trailColorOverLifetime.evaluate(t0, p.randColor, TMP_TRAIL_RGBA);
                            tr0 *= TMP_TRAIL_RGBA[0]; tg0 *= TMP_TRAIL_RGBA[1]; tb0 *= TMP_TRAIL_RGBA[2];
                            a0 *= TMP_TRAIL_RGBA[3];
                            emitter.def.trailColorOverLifetime.evaluate(t1, p.randColor, TMP_TRAIL_RGBA);
                            tr1 *= TMP_TRAIL_RGBA[0]; tg1 *= TMP_TRAIL_RGBA[1]; tb1 *= TMP_TRAIL_RGBA[2];
                            a1 *= TMP_TRAIL_RGBA[3];
                        }
                        if (emitter.def.trailColorOverTrail != null)
                        {
                            emitter.def.trailColorOverTrail.evaluate(t0, p.randColor, TMP_TRAIL_RGBA);
                            tr0 *= TMP_TRAIL_RGBA[0]; tg0 *= TMP_TRAIL_RGBA[1]; tb0 *= TMP_TRAIL_RGBA[2];
                            a0 *= TMP_TRAIL_RGBA[3];
                            emitter.def.trailColorOverTrail.evaluate(t1, p.randColor, TMP_TRAIL_RGBA);
                            tr1 *= TMP_TRAIL_RGBA[0]; tg1 *= TMP_TRAIL_RGBA[1]; tb1 *= TMP_TRAIL_RGBA[2];
                            a1 *= TMP_TRAIL_RGBA[3];
                        }

                        float x0a = p0.x - TMP_SIDE.x * w0, y0a = p0.y - TMP_SIDE.y * w0, z0a = p0.z - TMP_SIDE.z * w0;
                        float x0b = p0.x + TMP_SIDE.x * w0, y0b = p0.y + TMP_SIDE.y * w0, z0b = p0.z + TMP_SIDE.z * w0;
                        float x1a = p1.x - TMP_SIDE.x * w1, y1a = p1.y - TMP_SIDE.y * w1, z1a = p1.z - TMP_SIDE.z * w1;
                        float x1b = p1.x + TMP_SIDE.x * w1, y1b = p1.y + TMP_SIDE.y * w1, z1b = p1.z + TMP_SIDE.z * w1;

                        tonemapRgb(tr0 * mat.tint[0] * mat.hdrBrightness, tg0 * mat.tint[1] * mat.hdrBrightness, tb0 * mat.tint[2] * mat.hdrBrightness, TMP_RGB);
                        float r0 = TMP_RGB[0], g0 = TMP_RGB[1], b0 = TMP_RGB[2];
                        tonemapRgb(tr1 * mat.tint[0] * mat.hdrBrightness, tg1 * mat.tint[1] * mat.hdrBrightness, tb1 * mat.tint[2] * mat.hdrBrightness, TMP_RGB);
                        float r1 = TMP_RGB[0], g1 = TMP_RGB[1], b1 = TMP_RGB[2];

                        emitVertex(builder, viewMatrix, x0a, y0a, z0a, t0, 0F, r0, g0, b0, a0);
                        emitVertex(builder, viewMatrix, x0b, y0b, z0b, t0, 1F, r0, g0, b0, a0);
                        emitVertex(builder, viewMatrix, x1b, y1b, z1b, t1, 1F, r1, g1, b1, a1);

                        emitVertex(builder, viewMatrix, x0a, y0a, z0a, t0, 0F, r0, g0, b0, a0);
                        emitVertex(builder, viewMatrix, x1b, y1b, z1b, t1, 1F, r1, g1, b1, a1);
                        emitVertex(builder, viewMatrix, x1a, y1a, z1a, t1, 0F, r1, g1, b1, a1);
                    }
                }

                prev = cur;
                idx++;
            }
        }

        if (!began)
        {
            return;
        }

        submitBuffer(builder, mat, effectiveBlend, false);
    }

    private static void drawEmitterRibbons(
        VfxEmitterInstance emitter,
        float clipTintMax,
        BufferBuilder builder,
        Matrix4f viewMatrix,
        float camX, float camY, float camZ,
        Vector3f camForward
    )
    {
        if (emitter.particles.size() < 2)
        {
            return;
        }

        VfxMaterialDef mat = emitter.def.trailMaterial != null ? emitter.def.trailMaterial : emitter.def.material;
        VfxMaterialDef.BlendMode effectiveBlend = resolveEffectiveBlendMode(mat, clipTintMax);
        VfxTextureStore.resolveAndBind(mat);
        Matrix4f emMat = emitter.getEmitterWorldMatrix();
        int lanes = Math.max(1, emitter.def.trailRibbonCount);
        boolean began = false;

        for (int lane = 0; lane < lanes; lane++)
        {
            RIBBON_SCRATCH.clear();
            for (int i = 0; i < emitter.particles.size(); i++)
            {
                VfxParticle p = emitter.particles.get(i);
                if (p.hasTrail && (lanes == 1 || p.ribbonId == lane))
                {
                    RIBBON_SCRATCH.add(p);
                }
            }
            if (RIBBON_SCRATCH.size() < 2)
            {
                continue;
            }
            RIBBON_SCRATCH.sort(RIBBON_ORDER);
            int count = RIBBON_SCRATCH.size() - 1;
            VfxParticle prev = RIBBON_SCRATCH.get(0);
            for (int i = 1; i < RIBBON_SCRATCH.size(); i++)
            {
                VfxParticle cur = RIBBON_SCRATCH.get(i);
                Vector3f p0 = TMP_P0.set(prev.x, prev.y, prev.z);
                Vector3f p1 = TMP_P1.set(cur.x, cur.y, cur.z);
                if (emitter.def.localSpace)
                {
                    emMat.transformPosition(p0);
                    emMat.transformPosition(p1);
                }
                p0.sub(camX, camY, camZ);
                p1.sub(camX, camY, camZ);

                TMP_VEL.set(p1).sub(p0);
                TMP_SIDE.set(TMP_VEL).cross(camForward);
                if (TMP_SIDE.lengthSquared() > 1e-6F)
                {
                    if (!began)
                    {
                        builder.begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_TEXTURE_COLOR);
                        began = true;
                    }
                    TMP_SIDE.normalize();
                    float t0 = (float) (i - 1) / count;
                    float t1 = (float) i / count;
                    float w0 = Math.max(0.015F, Math.max(prev.sizeX, prev.sizeY) * 0.5F * emitter.def.trailWidthOverTrail.evaluate(t0, prev.randSize));
                    float w1 = Math.max(0.015F, Math.max(cur.sizeX, cur.sizeY) * 0.5F * emitter.def.trailWidthOverTrail.evaluate(t1, cur.randSize));

                    float tr0 = emitter.def.trailInheritParticleColor ? prev.rgba[0] : 1F;
                    float tg0 = emitter.def.trailInheritParticleColor ? prev.rgba[1] : 1F;
                    float tb0 = emitter.def.trailInheritParticleColor ? prev.rgba[2] : 1F;
                    float a0 = Math.max(0F, Math.min(1F, (emitter.def.trailInheritParticleColor ? prev.rgba[3] : 1F) * mat.tint[3]));

                    float tr1 = emitter.def.trailInheritParticleColor ? cur.rgba[0] : 1F;
                    float tg1 = emitter.def.trailInheritParticleColor ? cur.rgba[1] : 1F;
                    float tb1 = emitter.def.trailInheritParticleColor ? cur.rgba[2] : 1F;
                    float a1 = Math.max(0F, Math.min(1F, (emitter.def.trailInheritParticleColor ? cur.rgba[3] : 1F) * mat.tint[3]));

                    if (emitter.def.trailColorOverTrail != null)
                    {
                        emitter.def.trailColorOverTrail.evaluate(t0, prev.randColor, TMP_TRAIL_RGBA);
                        tr0 *= TMP_TRAIL_RGBA[0]; tg0 *= TMP_TRAIL_RGBA[1]; tb0 *= TMP_TRAIL_RGBA[2];
                        a0 *= TMP_TRAIL_RGBA[3];
                        emitter.def.trailColorOverTrail.evaluate(t1, cur.randColor, TMP_TRAIL_RGBA);
                        tr1 *= TMP_TRAIL_RGBA[0]; tg1 *= TMP_TRAIL_RGBA[1]; tb1 *= TMP_TRAIL_RGBA[2];
                        a1 *= TMP_TRAIL_RGBA[3];
                    }

                    tonemapRgb(tr0 * mat.tint[0] * mat.hdrBrightness, tg0 * mat.tint[1] * mat.hdrBrightness, tb0 * mat.tint[2] * mat.hdrBrightness, TMP_RGB);
                    float r0 = TMP_RGB[0], g0 = TMP_RGB[1], b0 = TMP_RGB[2];
                    tonemapRgb(tr1 * mat.tint[0] * mat.hdrBrightness, tg1 * mat.tint[1] * mat.hdrBrightness, tb1 * mat.tint[2] * mat.hdrBrightness, TMP_RGB);
                    float r1 = TMP_RGB[0], g1 = TMP_RGB[1], b1 = TMP_RGB[2];

                    float s0x = TMP_SIDE.x * w0, s0y = TMP_SIDE.y * w0, s0z = TMP_SIDE.z * w0;
                    float s1x = TMP_SIDE.x * w1, s1y = TMP_SIDE.y * w1, s1z = TMP_SIDE.z * w1;

                    emitVertex(builder, viewMatrix, p0.x - s0x, p0.y - s0y, p0.z - s0z, t0, 0F, r0, g0, b0, a0);
                    emitVertex(builder, viewMatrix, p0.x + s0x, p0.y + s0y, p0.z + s0z, t0, 1F, r0, g0, b0, a0);
                    emitVertex(builder, viewMatrix, p1.x + s1x, p1.y + s1y, p1.z + s1z, t1, 1F, r1, g1, b1, a1);

                    emitVertex(builder, viewMatrix, p0.x - s0x, p0.y - s0y, p0.z - s0z, t0, 0F, r0, g0, b0, a0);
                    emitVertex(builder, viewMatrix, p1.x + s1x, p1.y + s1y, p1.z + s1z, t1, 1F, r1, g1, b1, a1);
                    emitVertex(builder, viewMatrix, p1.x - s1x, p1.y - s1y, p1.z - s1z, t1, 0F, r1, g1, b1, a1);
                }
                prev = cur;
            }
        }
        RIBBON_SCRATCH.clear();

        if (began)
        {
            submitBuffer(builder, mat, effectiveBlend, false);
        }
    }

    public static VfxMaterialDef.BlendMode resolveEffectiveBlendMode(VfxMaterialDef mat, float clipTintMaxRgb)
    {
        if (mat == null)
        {
            return VfxMaterialDef.BlendMode.ADDITIVE;
        }

        float matMax = Math.max(mat.tint[0], Math.max(mat.tint[1], mat.tint[2]));
        if (!mat.explicitBlend && mat.blendMode == VfxMaterialDef.BlendMode.ADDITIVE)
        {
            if (clipTintMaxRgb * matMax < 0.25F)
            {
                return VfxMaterialDef.BlendMode.ALPHA;
            }
        }

        return mat.blendMode;
    }

    public static void tonemapRgb(float rawR, float rawG, float rawB, float[] out)
    {
        rawR = Math.max(0F, rawR);
        rawG = Math.max(0F, rawG);
        rawB = Math.max(0F, rawB);
        float maxRaw = Math.max(rawR, Math.max(rawG, rawB));

        if (maxRaw > 1.0F)
        {
            float inv = 1.0F / maxRaw;
            float lift = Math.min(0.45F, (maxRaw - 1.0F) * 0.14F);
            out[0] = Math.min(1F, rawR * inv * (1F - lift) + lift);
            out[1] = Math.min(1F, rawG * inv * (1F - lift) + lift);
            out[2] = Math.min(1F, rawB * inv * (1F - lift) + lift);
        }
        else
        {
            out[0] = rawR;
            out[1] = rawG;
            out[2] = rawB;
        }
    }

    public static List<VfxParticle> sortParticlesBackToFront(
        List<VfxParticle> particles,
        Matrix4f emitterWorld,
        boolean localSpace,
        float camX, float camY, float camZ
    )
    {
        int n = particles.size();
        while (SORT_SCRATCH.size() < n)
        {
            SORT_SCRATCH.add(new SortableParticle());
        }

        int active = 0;
        for (int i = 0; i < n; i++)
        {
            VfxParticle p = particles.get(i);
            if (p.rgba[3] <= 0.002F)
            {
                continue;
            }
            TMP_P0.set(p.x, p.y, p.z);
            if (localSpace && emitterWorld != null)
            {
                emitterWorld.transformPosition(TMP_P0);
            }
            float dx = TMP_P0.x - camX;
            float dy = TMP_P0.y - camY;
            float dz = TMP_P0.z - camZ;
            SortableParticle sp = SORT_SCRATCH.get(active++);
            sp.particle = p;
            sp.distSq = dx * dx + dy * dy + dz * dz;
        }

        if (active == 0)
        {
            ORDERED_SCRATCH.clear();
            return ORDERED_SCRATCH;
        }

        List<SortableParticle> sub = SORT_SCRATCH.subList(0, active);
        sub.sort((a, b) -> Float.compare(b.distSq, a.distSq));

        ORDERED_SCRATCH.clear();
        for (int i = 0; i < active; i++)
        {
            ORDERED_SCRATCH.add(SORT_SCRATCH.get(i).particle);
        }
        return ORDERED_SCRATCH;
    }

    private static final class SortableParticle
    {
        VfxParticle particle;
        float distSq;
    }

    public static void emitMeshTriangles(
        BufferBuilder builder,
        Matrix4f matrix,
        VfxMeshLibrary.MeshData mesh,
        VfxEmitterInstance emitter,
        VfxParticle p,
        float cx, float cy, float cz,
        float eyeX, float eyeY, float eyeZ,
        Vector3f camRight, Vector3f camUp, Vector3f camForward,
        float u0, float v0, float u1, float v1,
        float r, float g, float b, float a,
        boolean additive
    )
    {
        Matrix4f local = TMP_MESH_MAT.identity();
        if (p.shapeRotation != null)
        {
            if (emitter.def.localSpace)
            {
                local.set(emitter.getEmitterWorldMatrix()).setTranslation(0F, 0F, 0F);
            }
            else if (emitter.def.scalingMode != VfxEmitterDef.ScalingMode.SHAPE)
            {
                local.scale(emitter.def.localScale[0], emitter.def.localScale[1], emitter.def.localScale[2]);
            }
            local.rotate(p.shapeRotation).rotateYXZ(p.rotY, p.rotX, p.rotZ);
        }
        else if (emitter.def.renderAlignment == VfxEmitterDef.RenderAlignment.LOCAL)
        {
            local.set(emitter.getEmitterWorldMatrix());
            local.setTranslation(0F, 0F, 0F);
            local.rotateYXZ(p.rotY, p.rotX, p.rotZ);
        }
        else if (emitter.def.renderAlignment == VfxEmitterDef.RenderAlignment.VIEW)
        {
            local.set(
                camRight.x, camRight.y, camRight.z, 0F,
                camUp.x, camUp.y, camUp.z, 0F,
                -camForward.x, -camForward.y, -camForward.z, 0F,
                0F, 0F, 0F, 1F
            );
            local.rotateYXZ(p.rotY, p.rotX, p.rotZ);
            if (emitter.def.scalingMode != VfxEmitterDef.ScalingMode.SHAPE)
            {
                local.scale(emitter.def.localScale[0], emitter.def.localScale[1], emitter.def.localScale[2]);
            }
        }
        else if (emitter.def.renderAlignment == VfxEmitterDef.RenderAlignment.FACING)
        {
            TMP_BASE_N.set(eyeX - cx, eyeY - cy, eyeZ - cz);
            if (TMP_BASE_N.lengthSquared() < 1e-6F)
            {
                TMP_BASE_N.set(camForward).negate();
            }
            else
            {
                TMP_BASE_N.normalize();
            }
            TMP_BASE_U.set(camUp).cross(TMP_BASE_N);
            if (TMP_BASE_U.lengthSquared() < 1e-6F)
            {
                TMP_BASE_U.set(camRight);
            }
            else
            {
                TMP_BASE_U.normalize();
            }
            TMP_BASE_V.set(TMP_BASE_N).cross(TMP_BASE_U).normalize();
            local.set(
                TMP_BASE_U.x, TMP_BASE_U.y, TMP_BASE_U.z, 0F,
                TMP_BASE_V.x, TMP_BASE_V.y, TMP_BASE_V.z, 0F,
                TMP_BASE_N.x, TMP_BASE_N.y, TMP_BASE_N.z, 0F,
                0F, 0F, 0F, 1F
            );
            local.rotateYXZ(p.rotY, p.rotX, p.rotZ);
            if (emitter.def.scalingMode != VfxEmitterDef.ScalingMode.SHAPE)
            {
                local.scale(emitter.def.localScale[0], emitter.def.localScale[1], emitter.def.localScale[2]);
            }
        }
        else if (emitter.def.renderAlignment == VfxEmitterDef.RenderAlignment.VELOCITY)
        {
            TMP_VEL.set(p.moveX, p.moveY, p.moveZ);
            if (emitter.def.localSpace)
            {
                emitter.getEmitterWorldMatrix().transformDirection(TMP_VEL);
            }
            if (TMP_VEL.lengthSquared() > 1e-8F)
            {
                TMP_VEL.normalize();
                TMP_BASE_U.set(0F, 1F, 0F);
                if (Math.abs(TMP_VEL.y) > 0.999F)
                {
                    TMP_BASE_U.set(1F, 0F, 0F);
                }
                local.rotateTowards(TMP_VEL, TMP_BASE_U);
            }
            local.rotateYXZ(p.rotY, p.rotX, p.rotZ);
            if (emitter.def.scalingMode != VfxEmitterDef.ScalingMode.SHAPE)
            {
                local.scale(emitter.def.localScale[0], emitter.def.localScale[1], emitter.def.localScale[2]);
            }
        }
        else
        {
            local.rotateYXZ(p.rotY, p.rotX, p.rotZ);
            if (emitter.def.scalingMode != VfxEmitterDef.ScalingMode.SHAPE)
            {
                local.scale(emitter.def.localScale[0], emitter.def.localScale[1], emitter.def.localScale[2]);
            }
        }

        local.scale(p.sizeX, p.sizeY, p.sizeZ);
        local.translate(emitter.def.pivot[0], emitter.def.pivot[1], emitter.def.pivot[2]);
        boolean mirrored = local.determinant3x3() < 0F;

        float[] verts = mesh.verts;
        int[] tris = mesh.tris;
        float du = u1 - u0;
        float dv = v1 - v0;
        boolean volumetricShell = "sphere".equals(emitter.def.meshName)
            || "capsule".equals(emitter.def.meshName)
            || "cylinder".equals(emitter.def.meshName);

        for (int i = 0; i + 2 < tris.length; i += 3)
        {
            int vi0 = tris[i] * 5;
            int vi1 = tris[i + (mirrored ? 2 : 1)] * 5;
            int vi2 = tris[i + (mirrored ? 1 : 2)] * 5;
            if (vi0 < 0 || vi1 < 0 || vi2 < 0 || vi0 + 4 >= verts.length || vi1 + 4 >= verts.length || vi2 + 4 >= verts.length)
            {
                continue;
            }

            TMP_P0.set(verts[vi0], verts[vi0 + 1], verts[vi0 + 2]);
            TMP_P1.set(verts[vi1], verts[vi1 + 1], verts[vi1 + 2]);
            TMP_P2.set(verts[vi2], verts[vi2 + 1], verts[vi2 + 2]);
            local.transformPosition(TMP_P0);
            local.transformPosition(TMP_P1);
            local.transformPosition(TMP_P2);

            TMP_E1.set(TMP_P1).sub(TMP_P0);
            TMP_E2.set(TMP_P2).sub(TMP_P0);
            TMP_NORMAL.set(TMP_E1).cross(TMP_E2);
            if (TMP_NORMAL.lengthSquared() > 1e-10F)
            {
                TMP_NORMAL.normalize();
            }
            else
            {
                TMP_NORMAL.set(0F, 1F, 0F);
            }

            /* Compute Fresnel rim against camera view vector for true Unity 3D energy depth */
            float midX = cx + (TMP_P0.x + TMP_P1.x + TMP_P2.x) * 0.333333F;
            float midY = cy + (TMP_P0.y + TMP_P1.y + TMP_P2.y) * 0.333333F;
            float midZ = cz + (TMP_P0.z + TMP_P1.z + TMP_P2.z) * 0.333333F;
            TMP_SIDE.set(eyeX - midX, eyeY - midY, eyeZ - midZ);
            float ndotv = 1F;
            if (TMP_SIDE.lengthSquared() > 1e-8F)
            {
                TMP_SIDE.normalize();
                ndotv = Math.abs(TMP_NORMAL.dot(TMP_SIDE));
            }
            float fresnel = (float) Math.pow(Math.max(0F, 1F - ndotv), 1.65D);

            float lightDot = Math.max(0F, Math.min(1F, 0.52F + 0.32F * TMP_NORMAL.y + 0.22F * TMP_NORMAL.x + 0.16F * TMP_NORMAL.z));
            float shade;
            float triAlpha = a;

            if (additive)
            {
                shade = volumetricShell ? (0.55F + 0.55F * fresnel + 0.12F * lightDot) : (0.78F + 0.28F * fresnel + 0.12F * lightDot);
                triAlpha = volumetricShell ? Math.min(1F, a * (0.42F + 0.68F * fresnel)) : a;
            }
            else
            {
                shade = Math.min(1.12F, 0.52F + 0.45F * lightDot + 0.20F * fresnel);
                if (volumetricShell)
                {
                    triAlpha = Math.min(1F, a * (0.48F + 0.58F * fresnel));
                }
            }

            float sr = Math.min(1F, r * shade);
            float sg = Math.min(1F, g * shade);
            float sb = Math.min(1F, b * shade);

            float tu0 = u0 + du * verts[vi0 + 3];
            float tv0 = v0 + dv * (1F - verts[vi0 + 4]);
            float tu1 = u0 + du * verts[vi1 + 3];
            float tv1 = v0 + dv * (1F - verts[vi1 + 4]);
            float tu2 = u0 + du * verts[vi2 + 3];
            float tv2 = v0 + dv * (1F - verts[vi2 + 4]);

            emitVertex(builder, matrix, cx + TMP_P0.x, cy + TMP_P0.y, cz + TMP_P0.z, tu0, tv0, sr, sg, sb, triAlpha);
            emitVertex(builder, matrix, cx + TMP_P1.x, cy + TMP_P1.y, cz + TMP_P1.z, tu1, tv1, sr, sg, sb, triAlpha);
            emitVertex(builder, matrix, cx + TMP_P2.x, cy + TMP_P2.y, cz + TMP_P2.z, tu2, tv2, sr, sg, sb, triAlpha);
        }
    }

    public static void computeQuadAxes(
        VfxEmitterInstance emitter,
        VfxParticle p,
        float hw,
        float hh,
        float cx,
        float cy,
        float cz,
        Vector3f camRight,
        Vector3f camUp,
        Vector3f camForward,
        Vector3f outU,
        Vector3f outV,
        Vector3f outNormal,
        Vector3f tmpVel,
        Vector3f tmpSide
    )
    {
        switch (emitter.def.renderMode)
        {
            case HORIZONTAL_BILLBOARD:
            {
                float cos = (float) Math.cos(p.rotZ);
                float sin = (float) Math.sin(p.rotZ);
                /* (+X) x (-Z) = +Y upward front face so single-sided top view renders properly */
                outU.set(cos * hw, 0F, sin * hw);
                outV.set(sin * hh, 0F, -cos * hh);
                outNormal.set(0F, 1F, 0F);
                break;
            }

            case VERTICAL_BILLBOARD:
                outU.set(camRight.x, 0F, camRight.z);
                if (outU.lengthSquared() < 1e-6F) outU.set(1F, 0F, 0F);
                outU.normalize().mul(hw);
                outV.set(0F, hh, 0F);
                outNormal.set(camForward).negate();
                break;

            case STRETCHED_BILLBOARD:
                tmpVel.set(p.moveX, p.moveY, p.moveZ);
                if (emitter.def.localSpace)
                {
                    emitter.getEmitterWorldMatrix().transformDirection(tmpVel);
                }
                float velLen = tmpVel.length();
                if (velLen > 1e-6F)
                {
                    tmpVel.div(velLen);
                    // Unity aligns the texture's U axis along motion. Preserve that orientation even at low speeds.
                    tmpSide.set(tmpVel).cross(camForward);
                    if (tmpSide.lengthSquared() < 1e-6F) tmpSide.set(camUp);
                    else tmpSide.normalize();

                    float stretchHalf = Math.max(0F, hw * emitter.def.lengthScale + velLen * emitter.def.velocityScale * 0.5F);
                    outU.set(tmpVel).mul(stretchHalf);
                    outV.set(tmpSide).mul(hh);
                    outNormal.set(camForward).negate();
                    return;
                }
                /* Fall through to standard billboard if truly zero */

            case BILLBOARD:
            default:
                Vector3f baseU = TMP_BASE_U;
                Vector3f baseV = TMP_BASE_V;
                Vector3f baseN = TMP_BASE_N;

                if (p.shapeRotation != null)
                {
                    p.shapeRotation.transform(baseU.set(1F, 0F, 0F));
                    p.shapeRotation.transform(baseV.set(0F, 1F, 0F));
                    if (emitter.def.localSpace)
                    {
                        Matrix4f emMat = emitter.getEmitterWorldMatrix();
                        baseU.mulDirection(emMat).normalize();
                        baseV.mulDirection(emMat).normalize();
                    }
                    baseN.set(baseU).cross(baseV).normalize();
                }
                else if (emitter.def.renderAlignment == VfxEmitterDef.RenderAlignment.LOCAL)
                {
                    Matrix4f emMat = emitter.getEmitterWorldMatrix();
                    baseU.set(1F, 0F, 0F).mulDirection(emMat);
                    baseV.set(0F, 1F, 0F).mulDirection(emMat);
                    if (baseU.lengthSquared() < 1e-8F) baseU.set(1F, 0F, 0F);
                    else baseU.normalize();
                    if (baseV.lengthSquared() < 1e-8F) baseV.set(0F, 1F, 0F);
                    else baseV.normalize();
                    baseN.set(baseU).cross(baseV);
                    if (baseN.lengthSquared() < 1e-8F) baseN.set(0F, 0F, 1F);
                    else baseN.normalize();
                }
                else if (emitter.def.renderAlignment == VfxEmitterDef.RenderAlignment.WORLD)
                {
                    baseU.set(1F, 0F, 0F);
                    baseV.set(0F, 1F, 0F);
                    baseN.set(0F, 0F, 1F);
                }
                else if (emitter.def.renderAlignment == VfxEmitterDef.RenderAlignment.FACING)
                {
                    baseN.set(-cx, -cy, -cz);
                    if (baseN.lengthSquared() < 1e-6F) baseN.set(camForward).negate();
                    else baseN.normalize();
                    baseU.set(camUp).cross(baseN);
                    if (baseU.lengthSquared() < 1e-6F) baseU.set(camRight);
                    else baseU.normalize();
                    baseV.set(baseN).cross(baseU).normalize();
                }
                else if (emitter.def.renderAlignment == VfxEmitterDef.RenderAlignment.VELOCITY)
                {
                    tmpVel.set(p.moveX, p.moveY, p.moveZ);
                    if (emitter.def.localSpace)
                    {
                        emitter.getEmitterWorldMatrix().transformDirection(tmpVel);
                    }
                    if (tmpVel.lengthSquared() > 1e-8F)
                    {
                        baseV.set(tmpVel).normalize();
                        baseU.set(camForward).cross(baseV);
                        if (baseU.lengthSquared() < 1e-6F) baseU.set(camRight);
                        else baseU.normalize();
                        baseN.set(baseU).cross(baseV).normalize();
                    }
                    else
                    {
                        baseU.set(camRight);
                        baseV.set(camUp);
                        baseN.set(camForward).negate();
                    }
                }
                else
                {
                    baseU.set(camRight);
                    baseV.set(camUp);
                    baseN.set(camForward).negate();
                }

                if (p.rotX != 0F || p.rotY != 0F)
                {
                    TMP_QUAT.identity().rotateYXZ(p.rotY, p.rotX, p.rotZ);
                    Vector3f lu = TMP_LU.set(hw, 0F, 0F).rotate(TMP_QUAT);
                    Vector3f lv = TMP_LV.set(0F, hh, 0F).rotate(TMP_QUAT);
                    outU.set(
                        baseU.x * lu.x + baseV.x * lu.y + baseN.x * lu.z,
                        baseU.y * lu.x + baseV.y * lu.y + baseN.y * lu.z,
                        baseU.z * lu.x + baseV.z * lu.y + baseN.z * lu.z
                    );
                    outV.set(
                        baseU.x * lv.x + baseV.x * lv.y + baseN.x * lv.z,
                        baseU.y * lv.x + baseV.y * lv.y + baseN.y * lv.z,
                        baseU.z * lv.x + baseV.z * lv.y + baseN.z * lv.z
                    );
                }
                else
                {
                    float cos = (float) Math.cos(p.rotZ);
                    float sin = (float) Math.sin(p.rotZ);
                    outU.set(
                        (baseU.x * cos - baseV.x * sin) * hw,
                        (baseU.y * cos - baseV.y * sin) * hw,
                        (baseU.z * cos - baseV.z * sin) * hw
                    );
                    outV.set(
                        (baseU.x * sin + baseV.x * cos) * hh,
                        (baseU.y * sin + baseV.y * cos) * hh,
                        (baseU.z * sin + baseV.z * cos) * hh
                    );
                }
                outNormal.set(baseN);
                break;
        }
    }

    private static void emitQuad(
        BufferBuilder builder, Matrix4f matrix,
        float cx, float cy, float cz,
        Vector3f axisU, Vector3f axisV,
        float u0, float v0, float u1, float v1,
        float r, float g, float b, float a
    )
    {
        float x0 = cx - axisU.x - axisV.x, y0 = cy - axisU.y - axisV.y, z0 = cz - axisU.z - axisV.z;
        float x1 = cx + axisU.x - axisV.x, y1 = cy + axisU.y - axisV.y, z1 = cz + axisU.z - axisV.z;
        float x2 = cx + axisU.x + axisV.x, y2 = cy + axisU.y + axisV.y, z2 = cz + axisU.z + axisV.z;
        float x3 = cx - axisU.x + axisV.x, y3 = cy - axisU.y + axisV.y, z3 = cz - axisU.z + axisV.z;

        emitVertex(builder, matrix, x0, y0, z0, u0, v1, r, g, b, a);
        emitVertex(builder, matrix, x1, y1, z1, u1, v1, r, g, b, a);
        emitVertex(builder, matrix, x2, y2, z2, u1, v0, r, g, b, a);

        emitVertex(builder, matrix, x0, y0, z0, u0, v1, r, g, b, a);
        emitVertex(builder, matrix, x2, y2, z2, u1, v0, r, g, b, a);
        emitVertex(builder, matrix, x3, y3, z3, u0, v0, r, g, b, a);
    }

    private static void emitVertex(
        BufferBuilder builder, Matrix4f matrix,
        float x, float y, float z, float u, float v, float r, float g, float b, float a
    )
    {
        builder.vertex(matrix, x, y, z).texture(u, v).color(r, g, b, a).next();
    }

    static int quantizeErosionBucket(VfxEmitterInstance emitter, VfxParticle p)
    {
        if (emitter == null || emitter.def.material == null
            || !emitter.def.material.erosionEnabled || !emitter.def.customDataEnabled)
        {
            return -1;
        }
        return Math.max(0, Math.min(24, Math.round(p.custom1X * 20F)));
    }

    static void submitBuffer(BufferBuilder builder, VfxMaterialDef mat, VfxMaterialDef.BlendMode effectiveBlend, boolean isMesh)
    {
        submitBuffer(builder, mat, effectiveBlend, isMesh, -1F);
    }

    static void submitBuffer(BufferBuilder builder, VfxMaterialDef mat, VfxMaterialDef.BlendMode effectiveBlend, boolean isMesh, float erosionThreshold)
    {
        ShaderProgram shader = getParticleShader();
        RenderSystem.setShader(() -> shader);
        // Bind first because ShaderProgram applies its JSON blend state on bind.
        if (shader != null)
        {
            shader.bind();
        }
        var materialOptions = shader == null ? null : shader.getUniform("MaterialOptions");
        var bloomEmission = shader == null ? null : shader.getUniform("BloomEmission");
        var erosionParams = shader == null ? null : shader.getUniform("ErosionParams");
        var fadeParams = shader == null ? null : shader.getUniform("FadeParams");
        boolean capturing = VfxBloom.isCapturing();
        if (bloomEmission != null)
        {
            bloomEmission.set(capturing ? mat.bloomStrength(effectiveBlend) : 0F);
        }
        else if (capturing)
        {
            builder.end().release();
            return;
        }
        boolean usePremultipliedAlpha = effectiveBlend == VfxMaterialDef.BlendMode.ALPHA
            && mat.premultipliedAlpha && materialOptions != null;
        boolean oneOneAdditive = effectiveBlend == VfxMaterialDef.BlendMode.ADDITIVE
            && mat.oneOneAdditive && materialOptions != null;
        if (materialOptions != null)
        {
            materialOptions.set(mat.alphaCutoff, usePremultipliedAlpha ? 1F : 0F, oneOneAdditive ? 1F : 0F,
                effectiveBlend == VfxMaterialDef.BlendMode.MULTIPLY ? 1F : 0F);
        }
        if (erosionParams != null)
        {
            if (mat != null && mat.erosionEnabled && erosionThreshold >= -0.5F)
            {
                erosionParams.set(erosionThreshold, mat.erosionSmoothness,
                    mat.zapErosion ? 0F : mat.textureLerp, mat.zapErosion ? 1F : 2F);
            }
            else
            {
                erosionParams.set(0F, 0.01F, 0F, 0F);
            }
        }
        boolean softActive = !capturing && softDepthActive && softDepthTex != 0 && mat != null && mat.softParticlesEnabled;
        if (fadeParams != null)
        {
            float softInvRange = softActive
                ? 1F / Math.max(0.05F, mat.softParticlesFarFade - mat.softParticlesNearFade)
                : 0F;
            float softNear = softActive ? mat.softParticlesNearFade : 0F;
            float camInvRange = 0F;
            float camNear = 0F;
            if (!capturing && mat != null && mat.cameraFadingEnabled)
            {
                camNear = Math.max(0.05F, mat.cameraFadeNear);
                float camSpan = Math.max(0.25F, Math.min(2.5F, mat.cameraFadeFar - camNear));
                camInvRange = 1F / camSpan;
            }
            fadeParams.set(softInvRange, softNear, camInvRange, camNear);
        }
        if (softActive && shader != null)
        {
            RenderSystem.setShaderTexture(1, softDepthTex);
            shader.addSampler("Sampler1", softDepthTex);
        }

        applyMaterialState(mat, effectiveBlend, usePremultipliedAlpha, oneOneAdditive, isMesh);
        if (capturing)
        {
            RenderSystem.depthMask(false);
            VfxBloom.applyAdditiveBlend();
        }
        BufferRenderer.drawWithGlobalProgram(builder.end());
    }

    private static void applyMaterialState(VfxMaterialDef mat, VfxMaterialDef.BlendMode effectiveBlend, boolean premultHdr, boolean oneOneAdditive, boolean isMesh)
    {
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.enableBlend();

        boolean allowDepthWrite = (isMesh || mat.alphaCutoff >= 0.1F) && mat.zWrite && effectiveBlend == VfxMaterialDef.BlendMode.ALPHA;
        RenderSystem.depthMask(allowDepthWrite);

        if (isMesh && !mat.doubleSided)
        {
            RenderSystem.enableCull();
        }
        else
        {
            RenderSystem.disableCull();
        }

        /* Keep alpha separate (ZERO, ONE) so offscreen FBOs preserve alpha=1.0 */
        if (premultHdr)
        {
            RenderSystem.blendFuncSeparate(
                GlStateManager.SrcFactor.ONE, GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SrcFactor.ZERO, GlStateManager.DstFactor.ONE
            );
        }
        else if (effectiveBlend == VfxMaterialDef.BlendMode.ADDITIVE)
        {
            RenderSystem.blendFuncSeparate(
                oneOneAdditive ? GlStateManager.SrcFactor.ONE : GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE,
                GlStateManager.SrcFactor.ZERO, GlStateManager.DstFactor.ONE
            );
        }
        else if (effectiveBlend == VfxMaterialDef.BlendMode.MULTIPLY)
        {
            RenderSystem.blendFuncSeparate(
                GlStateManager.SrcFactor.DST_COLOR, GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SrcFactor.ZERO, GlStateManager.DstFactor.ONE
            );
        }
        else
        {
            RenderSystem.blendFuncSeparate(
                GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SrcFactor.ZERO, GlStateManager.DstFactor.ONE
            );
        }
    }

    private static boolean hasAnySoftParticle(List<FilmEffect> draws)
    {
        for (int i = 0; i < draws.size(); i++)
        {
            VfxEffectInstance inst = draws.get(i).instance;
            if (inst == null) continue;
            for (int j = 0; j < inst.emitters.size(); j++)
            {
                VfxEmitterInstance em = inst.emitters.get(j);
                if (em.particles.isEmpty()) continue;
                if (em.def.material != null && em.def.material.softParticlesEnabled) return true;
                if (em.def.trailEnabled && em.def.trailMaterial != null && em.def.trailMaterial.softParticlesEnabled) return true;
            }
        }
        return false;
    }

    private static boolean captureSoftDepth()
    {
        int sceneFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (sceneFbo == 0) return false;
        int depthType = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
            GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);
        if (depthType != GL11.GL_TEXTURE && depthType != GL30.GL_RENDERBUFFER) return false;

        int[] vp = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);
        int w = vp[2];
        int h = vp[3];
        if (w < 4 || h < 4 || vp[0] != 0 || vp[1] != 0) return false;

        int prevRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        try
        {
            if (softDepthFbo == 0 || softDepthW != w || softDepthH != h)
            {
                if (softDepthFbo != 0)
                {
                    GL30.glDeleteFramebuffers(softDepthFbo);
                    GlStateManager._deleteTexture(softDepthTex);
                }
                softDepthTex = GlStateManager._genTexture();
                RenderSystem.bindTexture(softDepthTex);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH_COMPONENT24, w, h, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, (java.nio.ByteBuffer) null);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
                softDepthFbo = GL30.glGenFramebuffers();
                GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, softDepthFbo);
                GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, softDepthTex, 0);
                softDepthW = w;
                softDepthH = h;
            }
            if (scissor) GlStateManager._disableScissorTest();
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, sceneFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, softDepthFbo);
            GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
            return GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE;
        }
        finally
        {
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, sceneFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevRead);
            if (scissor) GlStateManager._enableScissorTest();
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            RenderSystem.bindTexture(prevTex);
            RenderSystem.activeTexture(prevActive);
        }
    }

    private static final class TranslucentItem
    {
        VfxEmitterInstance emitter;
        VfxParticle particle;
        float distSq;
        float subKey;
    }

    private record FilmEffect(VfxEffectInstance instance, VfxUnityRenderer.Effect nativeEffect) {}

    private record FilmDraw(BaseFilmController controller, int unityScene, List<FilmEffect> effects, Vec3d cameraPos,
                            Quaternionf cameraRotation, Matrix4f view, Matrix4f modelView, Matrix4f projection,
                            VertexSorter sorting) {}

    private record CachedInstance(VfxEffectDef effectDef, VfxEffectInstance instance) {}
}
