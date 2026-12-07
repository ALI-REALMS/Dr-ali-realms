package com.bbsvfx.client.render;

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
import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.forms.FormUtilsClient;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.forms.entities.StubEntity;
import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.forms.renderers.FormRenderType;
import mchorse.bbs_mod.forms.renderers.FormRenderingContext;
import mchorse.bbs_mod.graphics.Framebuffer;
import mchorse.bbs_mod.graphics.Renderbuffer;
import mchorse.bbs_mod.graphics.texture.Texture;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.utils.Area;
import mchorse.bbs_mod.utils.MathUtils;
import mchorse.bbs_mod.utils.MatrixStackUtils;
import mchorse.bbs_mod.utils.colors.Colors;
import mchorse.bbs_mod.utils.interps.Lerps;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.DiffuseLighting;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix3d;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Renders live 3D previews inside Choose Effects boxes combining:
 * <ul>
 *     <li>a perspective 3D floor grid on {@code Y = 0},</li>
 *     <li>the selected Replay's 3D {@link Form} standing at {@code (0, 0, 0)}, and</li>
 *     <li>true depth-aware 3D Shuriken particle emitters + trails around it,</li>
 * </ul>
 * with interactive drag-to-orbit rotation that smoothly springs back to the resting angle on release.
 */
public final class VfxUIPreviewRenderer
{
    public static final float DEFAULT_YAW_DEG = 26F;
    public static final float DEFAULT_PITCH_DEG = 18F;

    private static final int MAX_CACHED_PREVIEWS = 256;
    private static final int PREVIEW_FBO_SIZE = 160;
    private static final int PREVIEW_LIST_FBO_SIZE = 72;
    private static final float PITCH_LIMIT_DEG = 72F;
    private static final float SPRING_RETURN_SPEED = 7.5F;
    private static final float DRAG_FOLLOW_SPEED = 28F;
    private static final long PREVIEW_REDRAW_NS = 33_000_000L;
    private static final long ORBIT_REDRAW_NS = 16_000_000L;
    private static final int MAX_IDLE_REDRAWS_PER_FRAME = 2;

    private static int idleRedrawsThisFrame = 0;

    public static void beginPreviewFrame()
    {
        idleRedrawsThisFrame = 0;
    }

    private static final Map<String, PreviewEntry> CACHE = new LinkedHashMap<>(32, 0.75F, true)
    {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, PreviewEntry> eldest)
        {
            if (size() > MAX_CACHED_PREVIEWS)
            {
                if (RenderSystem.isOnRenderThread())
                {
                    eldest.getValue().dispose();
                }
                return true;
            }
            return false;
        }
    };

    private static final Camera CAMERA = new Camera();
    private static final IEntity STUB_ENTITY = new StubEntity();
    private static final Area TMP_VP_AREA = new Area();
    private static final Vector3d TMP_CAM_OFFSET = new Vector3d();
    private static final Matrix3d TMP_ROT_MAT = new Matrix3d();
    private static final Matrix3f TMP_INV_VIEW = new Matrix3f();

    private static final Vector3f CAM_RIGHT = new Vector3f();
    private static final Vector3f CAM_UP = new Vector3f();
    private static final Vector3f CAM_FORWARD = new Vector3f();
    private static final Vector3f TMP_AXIS_U = new Vector3f();
    private static final Vector3f TMP_AXIS_V = new Vector3f();
    private static final Vector3f TMP_NORMAL = new Vector3f();
    private static final Vector3f TMP_VEL = new Vector3f();
    private static final Vector3f TMP_SIDE = new Vector3f();
    private static final Vector3f TMP_POS = new Vector3f();
    private static final Vector3f TMP_P0 = new Vector3f();
    private static final Vector3f TMP_P1 = new Vector3f();
    private static final Vector3f LIGHT_DIR_A = new Vector3f(0F, 0.85F, -1F).normalize();
    private static final Vector3f LIGHT_DIR_B = new Vector3f(0F, 0.85F, 1F).normalize();

    private VfxUIPreviewRenderer()
    {}

    private static String buildCacheKey(String effectId, int fbSize, boolean showGrid, boolean hasReplay, Form replayForm)
    {
        int replayHash = hasReplay ? System.identityHashCode(replayForm) : 0;
        return effectId + "|" + fbSize + "|" + (showGrid ? 1 : 0) + "|" + replayHash;
    }

    public static void invalidate(String effectId)
    {
        if (effectId == null) return;
        var it = CACHE.entrySet().iterator();
        while (it.hasNext())
        {
            var e = it.next();
            if (effectId.equals(e.getValue().effectId))
            {
                if (RenderSystem.isOnRenderThread())
                {
                    e.getValue().dispose();
                }
                it.remove();
            }
        }
    }

    public static void clearCache()
    {
        if (RenderSystem.isOnRenderThread())
        {
            for (PreviewEntry entry : CACHE.values())
            {
                entry.dispose();
            }
        }
        CACHE.clear();
    }

    public static void beginDrag(String effectId)
    {
        if (effectId == null) return;
        for (PreviewEntry entry : CACHE.values())
        {
            if (effectId.equals(entry.effectId))
            {
                entry.dragging = true;
            }
        }
    }

    public static void dragBy(String effectId, float dx, float dy)
    {
        if (effectId == null) return;
        for (PreviewEntry entry : CACHE.values())
        {
            if (effectId.equals(entry.effectId))
            {
                entry.dragging = true;
                entry.targetYawDeg += dx * 1.15F;
                entry.targetPitchDeg = MathUtils.clamp(entry.targetPitchDeg + dy * 0.95F, -PITCH_LIMIT_DEG, PITCH_LIMIT_DEG);
            }
        }
    }

    public static void endDrag(String effectId)
    {
        if (effectId == null) return;
        for (PreviewEntry entry : CACHE.values())
        {
            if (effectId.equals(entry.effectId))
            {
                entry.dragging = false;
                entry.targetYawDeg = DEFAULT_YAW_DEG;
                entry.targetPitchDeg = DEFAULT_PITCH_DEG;
            }
        }
    }

    /**
     * Renders a full 3D perspective preview containing the 3D floor grid, Replay {@link Form},
     * and live 3D Shuriken particles/trails inside the clipped UI rectangle.
     */
    public static void renderBoxPreview(
        UIContext context,
        String effectId,
        Form replayForm,
        int x1, int y1, int x2, int y2,
        boolean showReplay,
        boolean showGrid,
        boolean animate
    )
    {
        renderBoxPreview(context, effectId, replayForm, x1, y1, x2, y2, showReplay, showGrid, animate, false);
    }

    public static void renderBoxPreview(
        UIContext context,
        String effectId,
        Form replayForm,
        int x1, int y1, int x2, int y2,
        boolean showReplay,
        boolean showGrid,
        boolean animate,
        boolean prioritize
    )
    {
        int w = x2 - x1;
        int h = y2 - y1;

        if (w <= 4 || h <= 4 || context == null || context.batcher == null || !RenderSystem.isOnRenderThread())
        {
            return;
        }

        long nowNs = System.nanoTime();
        VfxEffectDef def = VfxAssetManager.get(effectId);
        boolean hasReplay = showReplay && replayForm != null;
        int targetFbSize = Math.max(w, h) <= 36 ? PREVIEW_LIST_FBO_SIZE : PREVIEW_FBO_SIZE;
        String cacheKey = buildCacheKey(effectId, targetFbSize, showGrid, hasReplay, replayForm);
        PreviewEntry entry = getPreviewEntry(cacheKey, effectId, def, nowNs);
        if (entry == null)
        {
            return;
        }
        boolean stateDirty = entry.fbo == null
            || entry.fbSize != targetFbSize
            || entry.lastHasReplay != hasReplay
            || entry.lastShowGrid != showGrid
            || entry.lastReplayForm != replayForm;

        boolean orbitingOrSpringing = entry.dragging
            || Math.abs(entry.yawDeg - DEFAULT_YAW_DEG) > 0.05F
            || Math.abs(entry.pitchDeg - DEFAULT_PITCH_DEG) > 0.05F;
        long ageNs = nowNs - entry.lastRenderNs;

        boolean shouldRedraw = stateDirty;
        if (!shouldRedraw)
        {
            if (orbitingOrSpringing)
            {
                shouldRedraw = ageNs >= ORBIT_REDRAW_NS;
            }
            else if (animate && ageNs >= PREVIEW_REDRAW_NS
                && (prioritize || idleRedrawsThisFrame < MAX_IDLE_REDRAWS_PER_FRAME))
            {
                shouldRedraw = true;
                if (!prioritize) idleRedrawsThisFrame++;
            }
        }

        if (!animate)
        {
            entry.lastSimNs = nowNs;
        }
        if (shouldRedraw)
        {
            if (animate)
            {
                entry.instance.stepPreview((nowNs - entry.lastSimNs) / 1_000_000_000F);
                entry.lastSimNs = nowNs;
            }
            renderIntoEntryFbo(context, entry, replayForm, hasReplay, showGrid, targetFbSize);
            entry.lastRenderNs = nowNs;
            entry.lastHasReplay = hasReplay;
            entry.lastShowGrid = showGrid;
            entry.lastReplayForm = replayForm;
        }

        if (entry.fbo != null && !entry.fbo.textures.isEmpty())
        {
            blitFboToUi(context, entry.fbo, x1, y1, w, h);
        }
    }

    /**
     * Renders an arbitrary {@link VfxEffectInstance} directly inside the VFX Editor's resizable
     * 3D viewport with full orbit/zoom/pan camera and non-square aspect ratio support.
     */
    public static void renderLiveViewport(
        UIContext context,
        VfxEffectInstance instance,
        ViewportFbo viewportFbo,
        int x1, int y1, int x2, int y2,
        float yawDeg, float pitchDeg, float distance,
        float focusX, float focusY, float focusZ,
        Form dummyForm, boolean showDummy, boolean showGrid
    )
    {
        int w = x2 - x1;
        int h = y2 - y1;
        if (w <= 8 || h <= 8 || context == null || context.batcher == null || !RenderSystem.isOnRenderThread())
        {
            return;
        }
        int fbW = Math.min(1024, Math.max(128, w * 2));
        int fbH = Math.min(1024, Math.max(128, h * 2));
        viewportFbo.ensureSize(fbW, fbH);
        renderIntoFbo(
            context, viewportFbo.fbo, fbW, fbH, instance,
            yawDeg, pitchDeg, Math.max(0.8F, distance),
            focusX, focusY, focusZ, dummyForm, showDummy && dummyForm != null, showGrid
        );
        if (viewportFbo.fbo != null && !viewportFbo.fbo.textures.isEmpty())
        {
            blitFboToUi(context, viewportFbo.fbo, x1, y1, w, h);
        }
    }

    public record PickedParticle(
        int emitterIndex,
        int particleIndex,
        VfxEmitterInstance emitter,
        VfxParticle particle,
        float screenX,
        float screenY,
        float screenRadius,
        float depth
    ) {}

    private static void setupViewportCamera(
        int vpW, int vpH,
        float yawDeg, float pitchDeg, float distance,
        float focusX, float focusY, float focusZ
    )
    {
        CAMERA.fov = (float) Math.toRadians(48D);
        CAMERA.near = 0.05F;
        CAMERA.far = 96F;
        CAMERA.rotation.set(MathUtils.toRad(pitchDeg), MathUtils.toRad(yawDeg), 0F);
        setupOrbitPosition(CAMERA, focusX, focusY, focusZ, Math.max(0.8F, distance));
        int fbW = Math.min(1024, Math.max(128, vpW * 2));
        int fbH = Math.min(1024, Math.max(128, vpH * 2));
        CAMERA.updatePerspectiveProjection(fbW, fbH);
        CAMERA.updateView();
    }

    public static boolean projectWorldPoint(
        int vpX, int vpY, int vpW, int vpH,
        float yawDeg, float pitchDeg, float distance,
        float focusX, float focusY, float focusZ,
        float wx, float wy, float wz,
        Vector3f outScreenAndDepth
    )
    {
        if (vpW <= 8 || vpH <= 8) return false;
        setupViewportCamera(vpW, vpH, yawDeg, pitchDeg, distance, focusX, focusY, focusZ);
        return projectPointInternal(vpX, vpY, vpW, vpH, wx, wy, wz, outScreenAndDepth);
    }

    private static boolean projectPointInternal(
        int vpX, int vpY, int vpW, int vpH,
        float wx, float wy, float wz,
        Vector3f outScreenAndDepth
    )
    {
        Vector4f v = new Vector4f(
            (float) (wx - CAMERA.position.x),
            (float) (wy - CAMERA.position.y),
            (float) (wz - CAMERA.position.z),
            1F
        );
        CAMERA.view.transform(v);
        float depth = -v.z;
        if (depth <= CAMERA.near) return false;
        CAMERA.projection.transform(v);
        if (Math.abs(v.w) < 1e-5F) return false;
        float ndcX = v.x / v.w;
        float ndcY = v.y / v.w;
        if (ndcX < -1.15F || ndcX > 1.15F || ndcY < -1.15F || ndcY > 1.15F) return false;
        outScreenAndDepth.x = vpX + (ndcX * 0.5F + 0.5F) * vpW;
        outScreenAndDepth.y = vpY + (0.5F - ndcY * 0.5F) * vpH;
        outScreenAndDepth.z = depth;
        return true;
    }

    public static PickedParticle pickParticleAt(
        VfxEffectInstance sim,
        int vpX, int vpY, int vpW, int vpH,
        float yawDeg, float pitchDeg, float distance,
        float focusX, float focusY, float focusZ,
        int mouseX, int mouseY,
        int soloEmitterIdx
    )
    {
        if (sim == null || vpW <= 8 || vpH <= 8) return null;
        setupViewportCamera(vpW, vpH, yawDeg, pitchDeg, distance, focusX, focusY, focusZ);
        float projScaleY = Math.abs(CAMERA.projection.m11()) * vpH * 0.5F;

        PickedParticle best = null;
        float bestScore = Float.MAX_VALUE;
        Vector3f worldPt = new Vector3f();
        Vector3f scr = new Vector3f();

        for (int eIdx = 0; eIdx < sim.emitters.size(); eIdx++)
        {
            if (soloEmitterIdx >= 0 && soloEmitterIdx != eIdx) continue;
            VfxEmitterInstance em = sim.emitters.get(eIdx);
            if (!em.def.enabled || em.def.renderMode == VfxEmitterDef.RenderMode.NONE) continue;
            Matrix4f emMat = em.getEmitterWorldMatrix();

            for (int pIdx = 0; pIdx < em.particles.size(); pIdx++)
            {
                VfxParticle p = em.particles.get(pIdx);
                worldPt.set(p.x, p.y, p.z);
                if (em.def.localSpace)
                {
                    emMat.transformPosition(worldPt);
                }
                if (!projectPointInternal(vpX, vpY, vpW, vpH, worldPt.x, worldPt.y, worldPt.z, scr))
                {
                    continue;
                }
                float worldRadius = Math.max(0.06F, Math.min(2.5F, Math.max(p.sizeX, Math.max(p.sizeY, p.sizeZ)) * 0.5F));
                float rPx = Math.max(7F, Math.min(48F, (worldRadius * projScaleY) / Math.max(0.15F, scr.z)));
                float dx = mouseX - scr.x;
                float dy = mouseY - scr.y;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                float hitLimit = Math.max(10F, rPx + 4F);
                if (dist <= hitLimit)
                {
                    float score = dist * 0.65F + scr.z * 0.35F;
                    if (score < bestScore)
                    {
                        bestScore = score;
                        best = new PickedParticle(eIdx, pIdx, em, p, scr.x, scr.y, rPx, scr.z);
                    }
                }
            }
        }
        return best;
    }

    public static void moveParticleByScreenDelta(
        VfxEmitterInstance emitter, VfxParticle p,
        int vpW, int vpH,
        float yawDeg, float pitchDeg, float distance,
        float focusX, float focusY, float focusZ,
        float dx, float dy
    )
    {
        if (emitter == null || p == null || vpW <= 8 || vpH <= 8) return;
        setupViewportCamera(vpW, vpH, yawDeg, pitchDeg, distance, focusX, focusY, focusZ);

        Vector3f worldPt = new Vector3f(p.x, p.y, p.z);
        if (emitter.def.localSpace)
        {
            emitter.getEmitterWorldMatrix().transformPosition(worldPt);
        }
        Vector4f viewPt = new Vector4f(
            (float) (worldPt.x - CAMERA.position.x),
            (float) (worldPt.y - CAMERA.position.y),
            (float) (worldPt.z - CAMERA.position.z),
            1F
        );
        CAMERA.view.transform(viewPt);
        float depth = Math.max(0.35F, -viewPt.z);

        float worldPerPxX = (2F * depth) / (Math.max(0.1F, CAMERA.projection.m00()) * vpW);
        float worldPerPxY = (2F * depth) / (Math.max(0.1F, CAMERA.projection.m11()) * vpH);
        Vector3f camRight = new Vector3f(CAMERA.view.m00(), CAMERA.view.m10(), CAMERA.view.m20());
        Vector3f camUp = new Vector3f(CAMERA.view.m01(), CAMERA.view.m11(), CAMERA.view.m21());

        Vector3f delta = new Vector3f()
            .fma(dx * worldPerPxX, camRight)
            .fma(-dy * worldPerPxY, camUp);
        if (emitter.def.localSpace)
        {
            new Matrix4f(emitter.getEmitterWorldMatrix()).invert().transformDirection(delta);
        }
        p.x += delta.x;
        p.y += delta.y;
        p.z += delta.z;
        p.prevX = p.x;
        p.prevY = p.y;
        p.prevZ = p.z;
    }

    public static void moveEmitterByScreenDelta(
        VfxEmitterDef def,
        int vpW, int vpH,
        float yawDeg, float pitchDeg, float distance,
        float focusX, float focusY, float focusZ,
        float dx, float dy
    )
    {
        if (def == null || vpW <= 8 || vpH <= 8) return;
        setupViewportCamera(vpW, vpH, yawDeg, pitchDeg, distance, focusX, focusY, focusZ);

        Vector4f viewPt = new Vector4f(
            (float) (def.localPos[0] - CAMERA.position.x),
            (float) (def.localPos[1] - CAMERA.position.y),
            (float) (def.localPos[2] - CAMERA.position.z),
            1F
        );
        CAMERA.view.transform(viewPt);
        float depth = Math.max(0.5F, -viewPt.z);

        float worldPerPxX = (2F * depth) / (Math.max(0.1F, CAMERA.projection.m00()) * vpW);
        float worldPerPxY = (2F * depth) / (Math.max(0.1F, CAMERA.projection.m11()) * vpH);
        Vector3f camRight = new Vector3f(CAMERA.view.m00(), CAMERA.view.m10(), CAMERA.view.m20());
        Vector3f camUp = new Vector3f(CAMERA.view.m01(), CAMERA.view.m11(), CAMERA.view.m21());

        Vector3f delta = new Vector3f()
            .fma(dx * worldPerPxX, camRight)
            .fma(-dy * worldPerPxY, camUp);
        def.localPos[0] += delta.x;
        def.localPos[1] += delta.y;
        def.localPos[2] += delta.z;
    }

    public record GroupBounds(float minX, float minY, float maxX, float maxY, float originX, float originY, boolean hasOrigin) {}

    public static GroupBounds computeGroupScreenBounds(
        VfxEmitterInstance em,
        int vpX, int vpY, int vpW, int vpH,
        float yawDeg, float pitchDeg, float distance,
        float focusX, float focusY, float focusZ
    )
    {
        if (em == null || vpW <= 8 || vpH <= 8) return null;
        setupViewportCamera(vpW, vpH, yawDeg, pitchDeg, distance, focusX, focusY, focusZ);
        float projScaleY = Math.abs(CAMERA.projection.m11()) * vpH * 0.5F;

        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        boolean any = false;

        Vector3f scr = new Vector3f();
        Vector3f origin = new Vector3f();
        Matrix4f emMat = em.getEmitterWorldMatrix();
        emMat.getTranslation(origin);
        boolean hasOrigin = projectPointInternal(vpX, vpY, vpW, vpH, origin.x, origin.y, origin.z, scr);
        float ox = scr.x;
        float oy = scr.y;
        if (hasOrigin)
        {
            minX = Math.min(minX, ox - 8F);
            minY = Math.min(minY, oy - 8F);
            maxX = Math.max(maxX, ox + 8F);
            maxY = Math.max(maxY, oy + 8F);
            any = true;
        }

        Vector3f wp = new Vector3f();
        for (int i = 0; i < em.particles.size(); i++)
        {
            VfxParticle p = em.particles.get(i);
            wp.set(p.x, p.y, p.z);
            if (em.def.localSpace)
            {
                emMat.transformPosition(wp);
            }
            if (!projectPointInternal(vpX, vpY, vpW, vpH, wp.x, wp.y, wp.z, scr)) continue;
            float worldR = Math.max(0.06F, Math.min(2.5F, Math.max(p.sizeX, Math.max(p.sizeY, p.sizeZ)) * 0.5F));
            float rPx = Math.max(6F, Math.min(44F, (worldR * projScaleY) / Math.max(0.15F, scr.z)));
            minX = Math.min(minX, scr.x - rPx);
            minY = Math.min(minY, scr.y - rPx);
            maxX = Math.max(maxX, scr.x + rPx);
            maxY = Math.max(maxY, scr.y + rPx);
            any = true;
        }

        if (!any) return null;
        return new GroupBounds(
            Math.max(vpX + 2F, minX),
            Math.max(vpY + 2F, minY),
            Math.min(vpX + vpW - 2F, maxX),
            Math.min(vpY + vpH - 2F, maxY),
            ox, oy, hasOrigin
        );
    }

    public static void moveEmitterGroupByScreenDelta(
        VfxEmitterInstance em,
        int vpW, int vpH,
        float yawDeg, float pitchDeg, float distance,
        float focusX, float focusY, float focusZ,
        float dx, float dy
    )
    {
        if (em == null || vpW <= 8 || vpH <= 8) return;
        setupViewportCamera(vpW, vpH, yawDeg, pitchDeg, distance, focusX, focusY, focusZ);

        Vector4f viewPt = new Vector4f(
            (float) (em.def.localPos[0] - CAMERA.position.x),
            (float) (em.def.localPos[1] - CAMERA.position.y),
            (float) (em.def.localPos[2] - CAMERA.position.z),
            1F
        );
        CAMERA.view.transform(viewPt);
        float depth = Math.max(0.5F, -viewPt.z);

        float worldPerPxX = (2F * depth) / (Math.max(0.1F, CAMERA.projection.m00()) * vpW);
        float worldPerPxY = (2F * depth) / (Math.max(0.1F, CAMERA.projection.m11()) * vpH);
        Vector3f camRight = new Vector3f(CAMERA.view.m00(), CAMERA.view.m10(), CAMERA.view.m20());
        Vector3f camUp = new Vector3f(CAMERA.view.m01(), CAMERA.view.m11(), CAMERA.view.m21());

        Vector3f delta = new Vector3f()
            .fma(dx * worldPerPxX, camRight)
            .fma(-dy * worldPerPxY, camUp);
        em.def.localPos[0] += delta.x;
        em.def.localPos[1] += delta.y;
        em.def.localPos[2] += delta.z;
        em.getEmitterWorldMatrix().translate(delta);

        if (!em.def.localSpace)
        {
            for (VfxParticle p : em.particles)
            {
                p.x += delta.x;
                p.y += delta.y;
                p.z += delta.z;
                p.prevX = p.x;
                p.prevY = p.y;
                p.prevZ = p.z;
            }
        }
    }

    private static void blitFboToUi(UIContext context, Framebuffer fbo, int x1, int y1, int w, int h)
    {
        Texture tex = fbo.getMainTexture();
        context.batcher.flush();
        try
        {
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
            RenderSystem.blendFunc(GlStateManager.SrcFactor.ONE, GlStateManager.DstFactor.ZERO);
            context.batcher.texturedBox(
                GameRenderer::getPositionTexColorProgram,
                tex.id,
                Colors.WHITE,
                x1, y1, w, h,
                0, tex.height, tex.width, 0,
                tex.width, tex.height
            );
            context.batcher.flush();
        }
        finally
        {
            RenderSystem.defaultBlendFunc();
        }
    }

    private static Framebuffer createOrResizeFbo(Framebuffer existing, int width, int height)
    {
        int prevDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int prevReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int prevActiveTex = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int prevRbo = GL11.glGetInteger(GL30.GL_RENDERBUFFER_BINDING);
        try
        {
            if (existing == null)
            {
                Texture tex = new Texture();
                tex.setSize(width, height);
                tex.setFilter(GL11.GL_LINEAR);
                tex.setWrap(GL12.GL_CLAMP_TO_EDGE);

                Renderbuffer depth = new Renderbuffer();
                depth.resize(width, height);

                Framebuffer created = new Framebuffer().deleteTextures();
                created.attach(tex, GL30.GL_COLOR_ATTACHMENT0);
                created.attach(depth);
                return created;
            }
            existing.resize(width, height);
            return existing;
        }
        finally
        {
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, prevRbo);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            RenderSystem.bindTexture(prevTex);
            RenderSystem.activeTexture(prevActiveTex);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDrawFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevReadFbo);
        }
    }

    public static final class ViewportFbo
    {
        private Framebuffer fbo;
        private int w;
        private int h;

        public void ensureSize(int width, int height)
        {
            if (this.fbo != null && this.w == width && this.h == height)
            {
                return;
            }
            this.fbo = createOrResizeFbo(this.fbo, width, height);
            this.w = width;
            this.h = height;
        }

        public void dispose()
        {
            if (this.fbo != null)
            {
                if (RenderSystem.isOnRenderThread())
                {
                    this.fbo.delete();
                }
                this.fbo = null;
                this.w = 0;
                this.h = 0;
            }
        }
    }

    private static void renderIntoEntryFbo(
        UIContext context,
        PreviewEntry entry,
        Form replayForm,
        boolean hasReplay,
        boolean showGrid,
        int fbSize
    )
    {
        entry.ensureFbo(fbSize);
        float focusY = hasReplay ? 0.92F : 0.65F;
        float distance = computePreviewDistance(entry.approxSpan, hasReplay);
        renderIntoFbo(
            context, entry.fbo, fbSize, fbSize, entry.instance,
            entry.yawDeg, entry.pitchDeg, distance,
            0F, focusY, 0F, replayForm, hasReplay, showGrid
        );
    }

    private static void renderIntoFbo(
        UIContext context,
        Framebuffer fbo,
        int fbW,
        int fbH,
        VfxEffectInstance instance,
        float yawDeg,
        float pitchDeg,
        float distance,
        float focusX,
        float focusY,
        float focusZ,
        Form replayForm,
        boolean hasReplay,
        boolean showGrid
    )
    {
        context.batcher.flush();
        int prevDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int prevReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int[] previousViewport = new int[4];
        int[] previousScissor = new int[4];
        float[] previousClearColor = new float[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, previousViewport);
        GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, previousScissor);
        GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, previousClearColor);
        boolean scissorWasEnabled = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        var previousShader = RenderSystem.getShader();
        int prevActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int prevTextureBinding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int prevShaderTexture = RenderSystem.getShaderTexture(0);
        if (scissorWasEnabled)
        {
            GlStateManager._disableScissorTest();
        }

        MatrixStack stack = context.batcher.getContext().getMatrices();
        MatrixStackUtils.cacheMatrices();

        try
        {
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo.id);
            RenderSystem.viewport(0, 0, fbW, fbH);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            GL11.glClearColor(0.068F, 0.075F, 0.105F, 1.0F);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);

            CAMERA.fov = (float) Math.toRadians(48D);
            CAMERA.near = 0.05F;
            CAMERA.far = 96F;
            CAMERA.rotation.set(MathUtils.toRad(pitchDeg), MathUtils.toRad(yawDeg), 0F);
            setupOrbitPosition(CAMERA, focusX, focusY, focusZ, distance);
            CAMERA.updatePerspectiveProjection(fbW, fbH);
            CAMERA.updateView();

            RenderSystem.setProjectionMatrix(CAMERA.projection, VertexSorter.BY_Z);
            TMP_INV_VIEW.set(CAMERA.view).invert();
            RenderSystem.setInverseViewRotationMatrix(TMP_INV_VIEW);

            stack.push();
            stack.loadIdentity();
            MatrixStackUtils.multiply(stack, CAMERA.view);
            stack.translate(-CAMERA.position.x, -CAMERA.position.y, -CAMERA.position.z);

            RenderSystem.setupLevelDiffuseLighting(LIGHT_DIR_A, LIGHT_DIR_B, CAMERA.view);

            try
            {
                if (showGrid)
                {
                    renderGrid3D(stack);
                }

                if (hasReplay)
                {
                    STUB_ENTITY.setAge((int) context.getTick());
                    FormRenderingContext formContext = new FormRenderingContext()
                        .set(
                            FormRenderType.PREVIEW,
                            STUB_ENTITY,
                            stack,
                            LightmapTextureManager.pack(15, 15),
                            OverlayTexture.DEFAULT_UV,
                            context.getTransition()
                        )
                        .camera(CAMERA)
                        .modelRenderer(context.getTick());

                    FormUtilsClient.render(replayForm, formContext);
                }

                DiffuseLighting.disableGuiDepthLighting();
                RenderSystem.enableDepthTest();
                RenderSystem.depthFunc(GL11.GL_LEQUAL);

                if (instance != null)
                {
                    /* Lock FBO alpha at 1.0 while compositing particles so soft-alpha materials
                     * never drop FBO alpha below 1.0 before the UI box blit. */
                    RenderSystem.colorMask(true, true, true, false);
                    try
                    {
                        renderVfx3D(instance, stack);
                    }
                    finally
                    {
                        RenderSystem.colorMask(true, true, true, true);
                    }
                }
            }
            finally
            {
                DiffuseLighting.disableGuiDepthLighting();
                stack.pop();
            }
        }
        finally
        {
            BufferRenderer.resetCurrentVertexBuffer();
            GL11.glClearColor(previousClearColor[0], previousClearColor[1], previousClearColor[2], previousClearColor[3]);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDrawFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevReadFbo);
            RenderSystem.viewport(previousViewport[0], previousViewport[1], previousViewport[2], previousViewport[3]);
            MatrixStackUtils.restoreMatrices();

            GlStateManager._scissorBox(previousScissor[0], previousScissor[1], previousScissor[2], previousScissor[3]);
            if (scissorWasEnabled) GlStateManager._enableScissorTest();
            else GlStateManager._disableScissorTest();

            RenderSystem.setShader(() -> previousShader);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            RenderSystem.bindTexture(prevTextureBinding);
            RenderSystem.setShaderTexture(0, prevShaderTexture);
            RenderSystem.activeTexture(prevActiveTexture);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            RenderSystem.depthFunc(GL11.GL_ALWAYS);
            RenderSystem.disableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
        }
    }

    private static PreviewEntry getPreviewEntry(String cacheKey, String effectId, VfxEffectDef def, long nowNs)
    {
        if (cacheKey == null || effectId == null)
        {
            return null;
        }

        PreviewEntry entry = CACHE.get(cacheKey);

        if (entry == null || (def != null && entry.def != def))
        {
            if (def == null)
            {
                return null;
            }

            if (entry != null)
            {
                entry.dispose();
            }

            long seed = 0x4B1D55L ^ (effectId.hashCode() * 31L);
            entry = new PreviewEntry(effectId, def, new VfxEffectInstance(def, seed), nowNs, estimateWorldSpan(def));
            entry.lastSimNs = nowNs;
            entry.instance.stepPreview(0.05F);
            CACHE.put(cacheKey, entry);
            return entry;
        }

        float dt = Math.max(0F, Math.min(0.05F, (nowNs - entry.lastNs) / 1_000_000_000F));
        entry.lastNs = nowNs;

        if (dt > 0.0001F)
        {
            if (entry.dragging || Math.abs(entry.yawDeg - DEFAULT_YAW_DEG) > 0.05F || Math.abs(entry.pitchDeg - DEFAULT_PITCH_DEG) > 0.05F)
            {
                updateOrbitSmoothing(entry, dt);
            }

        }

        return entry;
    }

    private static void updateOrbitSmoothing(PreviewEntry entry, float dt)
    {
        if (!entry.dragging)
        {
            entry.targetYawDeg = DEFAULT_YAW_DEG;
            entry.targetPitchDeg = DEFAULT_PITCH_DEG;
            float factor = 1F - (float) Math.exp(-SPRING_RETURN_SPEED * dt);

            entry.yawDeg = Lerps.lerp(entry.yawDeg, entry.targetYawDeg, factor);
            entry.pitchDeg = Lerps.lerp(entry.pitchDeg, entry.targetPitchDeg, factor);
        }
        else
        {
            float factor = 1F - (float) Math.exp(-DRAG_FOLLOW_SPEED * dt);

            entry.yawDeg = Lerps.lerp(entry.yawDeg, entry.targetYawDeg, factor);
            entry.pitchDeg = Lerps.lerp(entry.pitchDeg, entry.targetPitchDeg, factor);
        }
    }

    private static float computePreviewDistance(float approxSpan, boolean hasReplay)
    {
        float minDist = hasReplay ? 3.25F : 2.5F;

        return Math.max(minDist, Math.min(7.8F, approxSpan * 1.12F));
    }

    private static void setupOrbitPosition(Camera camera, float targetX, float targetY, float targetZ, float distance)
    {
        TMP_CAM_OFFSET.set(0D, 0D, -distance);
        TMP_ROT_MAT.identity().rotateX(camera.rotation.x);
        TMP_ROT_MAT.transform(TMP_CAM_OFFSET);
        TMP_ROT_MAT.identity().rotateY(MathUtils.PI - camera.rotation.y);
        TMP_ROT_MAT.transform(TMP_CAM_OFFSET);

        camera.position.set(
            targetX + TMP_CAM_OFFSET.x,
            targetY + TMP_CAM_OFFSET.y,
            targetZ + TMP_CAM_OFFSET.z
        );
    }

    private static float estimateWorldSpan(VfxEffectDef def)
    {
        float maxRadius = 2.6F;

        for (VfxEmitterDef em : def.emitters)
        {
            if (!em.enabled)
            {
                continue;
            }

            float shapeExtent = Math.max(
                Math.abs(em.shapeRadius),
                Math.max(em.shapeScale[0], Math.max(em.shapeScale[1], em.shapeScale[2])) * 0.5F
            );
            float offsetExtent = (float) Math.sqrt(
                em.localPos[0] * em.localPos[0] + em.localPos[1] * em.localPos[1] + em.localPos[2] * em.localPos[2]
            );
            float sizeExtent = Math.max(Math.abs(em.startSize.evaluate(0F, 1F)), Math.abs(em.startSizeY.evaluate(0F, 1F))) * 0.75F;
            float est = (shapeExtent + offsetExtent + sizeExtent) * 1.85F;

            if (est > maxRadius)
            {
                maxRadius = est;
            }
        }

        return Math.min(7.2F, Math.max(2.6F, maxRadius));
    }

    private static void renderGrid3D(MatrixStack stack)
    {
        Matrix4f matrix = stack.peek().getPositionMatrix();
        BufferBuilder builder = Tessellator.getInstance().getBuffer();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.lineWidth(1.0F);
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);

        builder.begin(VertexFormat.DrawMode.DEBUG_LINES, VertexFormats.POSITION_COLOR);

        final float half = 3.0F;
        final float step = 0.5F;
        int steps = Math.round((half * 2F) / step);

        for (int i = 0; i <= steps; i++)
        {
            float coord = -half + i * step;
            boolean center = Math.abs(coord) < 1e-4F;
            boolean major = Math.abs(coord - Math.round(coord)) < 1e-4F;

            if (center)
            {
                /* Z axis line (blue) */
                builder.vertex(matrix, coord, 0F, -half).color(0.28F, 0.52F, 0.95F, 0.9F).next();
                builder.vertex(matrix, coord, 0F, half).color(0.28F, 0.52F, 0.95F, 0.9F).next();

                /* X axis line (red) */
                builder.vertex(matrix, -half, 0F, coord).color(0.92F, 0.30F, 0.32F, 0.9F).next();
                builder.vertex(matrix, half, 0F, coord).color(0.92F, 0.30F, 0.32F, 0.9F).next();
            }
            else
            {
                float c = major ? 0.38F : 0.25F;
                float a = major ? 0.70F : 0.42F;

                builder.vertex(matrix, coord, 0F, -half).color(c, c, c + 0.04F, a).next();
                builder.vertex(matrix, coord, 0F, half).color(c, c, c + 0.04F, a).next();

                builder.vertex(matrix, -half, 0F, coord).color(c, c, c + 0.04F, a).next();
                builder.vertex(matrix, half, 0F, coord).color(c, c, c + 0.04F, a).next();
            }
        }

        BufferRenderer.drawWithGlobalProgram(builder.end());
    }

    private static final class SortParticleEntry
    {
        VfxEmitterInstance emitter;
        VfxParticle particle;
        VfxMaterialDef mat;
        VfxMaterialDef.BlendMode blend;
        boolean isMesh;
        float distSq;
        float subKey;
    }

    private static final List<SortParticleEntry> PREVIEW_ENTRY_POOL = new ArrayList<>();
    private static final List<SortParticleEntry> PREVIEW_TRANSLUCENT_SCRATCH = new ArrayList<>();
    private static final List<VfxParticle> PREVIEW_SLICE_SCRATCH = new ArrayList<>();
    private static final Comparator<SortParticleEntry> PREVIEW_FAR_TO_NEAR = (a, b) ->
    {
        int cmp = Float.compare(b.distSq, a.distSq);
        if (cmp != 0) return cmp;
        if (a.emitter == b.emitter) return Float.compare(b.subKey, a.subKey);
        return Integer.compare(a.emitter.def.sortingOrder, b.emitter.def.sortingOrder);
    };

    private static void renderVfx3D(VfxEffectInstance instance, MatrixStack stack)
    {
        /* Derive true 3D camera basis vectors directly from the preview view matrix */
        CAM_RIGHT.set(1F, 0F, 0F).mul(TMP_INV_VIEW).normalize();
        CAM_UP.set(0F, 1F, 0F).mul(TMP_INV_VIEW).normalize();
        CAM_FORWARD.set(0F, 0F, -1F).mul(TMP_INV_VIEW).normalize();

        Matrix4f viewMatrix = stack.peek().getPositionMatrix();
        BufferBuilder builder = Tessellator.getInstance().getBuffer();
        float clipTintMax = instance.getClipTintMaxRgb();
        float camX = (float) CAMERA.position.x;
        float camY = (float) CAMERA.position.y;
        float camZ = (float) CAMERA.position.z;

        var particleShader = VfxWorldRenderer.getParticleShader();
        if (particleShader != null)
        {
            particleShader.unbind();
        }
        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(VfxWorldRenderer::getParticleShader);

        /* Pass 1: Opaque depth-writing meshes first so translucent particles occlusion-test cleanly */
        for (VfxEmitterInstance emitter : instance.emitters)
        {
            if (emitter.particles.isEmpty() || emitter.def.renderMode == VfxEmitterDef.RenderMode.NONE)
            {
                continue;
            }

            VfxMaterialDef mat = emitter.def.material;
            VfxMaterialDef.BlendMode effectiveBlend = VfxWorldRenderer.resolveEffectiveBlendMode(mat, clipTintMax);
            boolean isMesh = emitter.def.renderMode == VfxEmitterDef.RenderMode.MESH;

            if ((isMesh || mat.alphaCutoff >= 0.1F) && mat.zWrite && effectiveBlend == VfxMaterialDef.BlendMode.ALPHA)
            {
                drawParticleSlice3D(emitter, emitter.particles, mat, effectiveBlend, isMesh, builder, viewMatrix);
            }
        }

        /* Pass 2: Cross-emitter back-to-front sorted ALPHA and MULTIPLY particles */
        PREVIEW_TRANSLUCENT_SCRATCH.clear();
        int poolIdx = 0;

        for (VfxEmitterInstance emitter : instance.emitters)
        {
            if (emitter.particles.isEmpty() || emitter.def.renderMode == VfxEmitterDef.RenderMode.NONE)
            {
                continue;
            }

            VfxMaterialDef mat = emitter.def.material;
            VfxMaterialDef.BlendMode effectiveBlend = VfxWorldRenderer.resolveEffectiveBlendMode(mat, clipTintMax);
            boolean isMesh = emitter.def.renderMode == VfxEmitterDef.RenderMode.MESH;

            if (((isMesh || mat.alphaCutoff >= 0.1F) && mat.zWrite && effectiveBlend == VfxMaterialDef.BlendMode.ALPHA)
                || effectiveBlend == VfxMaterialDef.BlendMode.ADDITIVE)
            {
                continue;
            }

            Matrix4f emMat = emitter.getEmitterWorldMatrix();
            VfxEmitterDef.SortMode sortMode = emitter.def.sortMode;
            float fudge = emitter.def.sortingFudge;
            float emitterSortDist = 0F;
            if (sortMode != VfxEmitterDef.SortMode.AUTO && sortMode != VfxEmitterDef.SortMode.BY_DISTANCE)
            {
                emMat.getTranslation(TMP_POS);
                float edx = TMP_POS.x - camX;
                float edy = TMP_POS.y - camY;
                float edz = TMP_POS.z - camZ;
                emitterSortDist = (float) Math.sqrt(edx * edx + edy * edy + edz * edz) + fudge;
            }

            for (VfxParticle p : emitter.particles)
            {
                float sortKey;
                float subKey = 0F;
                if (sortMode == VfxEmitterDef.SortMode.AUTO || sortMode == VfxEmitterDef.SortMode.BY_DISTANCE)
                {
                    TMP_POS.set(p.x, p.y, p.z);
                    if (emitter.def.localSpace)
                    {
                        emMat.transformPosition(TMP_POS);
                    }

                    float dx = TMP_POS.x - camX;
                    float dy = TMP_POS.y - camY;
                    float dz = TMP_POS.z - camZ;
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

                SortParticleEntry entry;
                if (poolIdx < PREVIEW_ENTRY_POOL.size())
                {
                    entry = PREVIEW_ENTRY_POOL.get(poolIdx);
                }
                else
                {
                    entry = new SortParticleEntry();
                    PREVIEW_ENTRY_POOL.add(entry);
                }
                poolIdx++;

                entry.emitter = emitter;
                entry.particle = p;
                entry.mat = mat;
                entry.blend = effectiveBlend;
                entry.isMesh = isMesh;
                entry.distSq = sortKey;
                entry.subKey = subKey;
                PREVIEW_TRANSLUCENT_SCRATCH.add(entry);
            }
        }

        if (!PREVIEW_TRANSLUCENT_SCRATCH.isEmpty())
        {
            PREVIEW_TRANSLUCENT_SCRATCH.sort(PREVIEW_FAR_TO_NEAR);

            int count = PREVIEW_TRANSLUCENT_SCRATCH.size();
            int i = 0;
            while (i < count)
            {
                SortParticleEntry first = PREVIEW_TRANSLUCENT_SCRATCH.get(i);
                PREVIEW_SLICE_SCRATCH.clear();
                PREVIEW_SLICE_SCRATCH.add(first.particle);
                int j = i + 1;
                while (j < count && PREVIEW_TRANSLUCENT_SCRATCH.get(j).emitter == first.emitter)
                {
                    PREVIEW_SLICE_SCRATCH.add(PREVIEW_TRANSLUCENT_SCRATCH.get(j).particle);
                    j++;
                }

                drawParticleSlice3D(
                    first.emitter, PREVIEW_SLICE_SCRATCH,
                    first.mat, first.blend, first.isMesh,
                    builder, viewMatrix
                );
                i = j;
            }
            PREVIEW_SLICE_SCRATCH.clear();
            PREVIEW_TRANSLUCENT_SCRATCH.clear();
        }

        /* Pass 3: Additive particles */
        for (VfxEmitterInstance emitter : instance.emitters)
        {
            if (emitter.particles.isEmpty() || emitter.def.renderMode == VfxEmitterDef.RenderMode.NONE)
            {
                continue;
            }

            VfxMaterialDef mat = emitter.def.material;
            VfxMaterialDef.BlendMode effectiveBlend = VfxWorldRenderer.resolveEffectiveBlendMode(mat, clipTintMax);
            boolean isMesh = emitter.def.renderMode == VfxEmitterDef.RenderMode.MESH;

            if (effectiveBlend == VfxMaterialDef.BlendMode.ADDITIVE)
            {
                drawParticleSlice3D(emitter, emitter.particles, mat, effectiveBlend, isMesh, builder, viewMatrix);
            }
        }

        /* Pass 4: Particle trails */
        for (VfxEmitterInstance emitter : instance.emitters)
        {
            if (!emitter.particles.isEmpty() && emitter.def.trailEnabled)
            {
                drawEmitterTrails3D(emitter, clipTintMax, builder, viewMatrix);
            }
        }

        if (particleShader != null)
        {
            particleShader.unbind();
        }
    }

    private static final float[] TMP_RGB = new float[3];

    private static void drawParticleSlice3D(
        VfxEmitterInstance emitter,
        List<VfxParticle> slice,
        VfxMaterialDef mat,
        VfxMaterialDef.BlendMode effectiveBlend,
        boolean isMesh,
        BufferBuilder builder,
        Matrix4f viewMatrix
    )
    {
        VfxTextureStore.resolveAndBind(mat);

        Matrix4f emMat = emitter.getEmitterWorldMatrix();
        int tilesX = Math.max(1, emitter.def.uvAnimEnabled ? emitter.def.tilesX : 1);
        int tilesY = Math.max(1, emitter.def.uvAnimEnabled ? emitter.def.tilesY : 1);
        float tileW = 1F / tilesX;
        float tileH = 1F / tilesY;
        float flowU = mat.uvFlowX * emitter.getEmitterAge();
        float flowV = mat.uvFlowY * emitter.getEmitterAge();
        VfxMeshLibrary.MeshData mesh = isMesh ? VfxMeshLibrary.get(emitter.def.meshName) : null;

        boolean began = false;
        int activeBucket = Integer.MIN_VALUE;

        for (VfxParticle p : slice)
        {
            float alpha = Math.max(0F, Math.min(1F, p.rgba[3] * mat.tint[3]));
            if (alpha <= 0.002F)
            {
                continue;
            }

            int bucket = VfxWorldRenderer.quantizeErosionBucket(emitter, p);
            if (!began || bucket != activeBucket)
            {
                if (began)
                {
                    VfxWorldRenderer.submitBuffer(builder, mat, effectiveBlend, isMesh, activeBucket >= 0 ? activeBucket / 20F : -1F);
                }
                builder.begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_TEXTURE_COLOR);
                began = true;
                activeBucket = bucket;
            }

            TMP_POS.set(p.x, p.y, p.z);
            if (emitter.def.localSpace)
            {
                emMat.transformPosition(TMP_POS);
            }

            float rawR = Math.max(0F, p.rgba[0] * mat.tint[0] * mat.hdrBrightness);
            float rawG = Math.max(0F, p.rgba[1] * mat.tint[1] * mat.hdrBrightness);
            float rawB = Math.max(0F, p.rgba[2] * mat.tint[2] * mat.hdrBrightness);

            VfxWorldRenderer.tonemapRgb(rawR, rawG, rawB, TMP_RGB);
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
                VfxWorldRenderer.emitMeshTriangles(
                    builder, viewMatrix, p.meshIndex == 0 ? mesh : VfxMeshLibrary.getParticleMesh(emitter.def, p.meshIndex), emitter, p,
                    TMP_POS.x, TMP_POS.y, TMP_POS.z,
                    (float) CAMERA.position.x, (float) CAMERA.position.y, (float) CAMERA.position.z,
                    CAM_RIGHT, CAM_UP, CAM_FORWARD,
                    u0, v0, u1, v1, r, g, b, alpha,
                    effectiveBlend == VfxMaterialDef.BlendMode.ADDITIVE
                );
            }
            else
            {
                float hw = Math.min(3.5F, Math.max(0.02F, p.sizeX * 0.5F));
                float hh = Math.min(3.5F, Math.max(0.02F, p.sizeY * 0.5F));

                VfxWorldRenderer.computeQuadAxes(
                    emitter, p, hw, hh,
                    (float) (TMP_POS.x - CAMERA.position.x),
                    (float) (TMP_POS.y - CAMERA.position.y),
                    (float) (TMP_POS.z - CAMERA.position.z),
                    CAM_RIGHT, CAM_UP, CAM_FORWARD,
                    TMP_AXIS_U, TMP_AXIS_V, TMP_NORMAL,
                    TMP_VEL, TMP_SIDE
                );

                float px = TMP_POS.x + TMP_AXIS_U.x * (emitter.def.pivot[0] * 2F) + TMP_AXIS_V.x * (emitter.def.pivot[1] * 2F);
                float py = TMP_POS.y + TMP_AXIS_U.y * (emitter.def.pivot[0] * 2F) + TMP_AXIS_V.y * (emitter.def.pivot[1] * 2F);
                float pz = TMP_POS.z + TMP_AXIS_U.z * (emitter.def.pivot[0] * 2F) + TMP_AXIS_V.z * (emitter.def.pivot[1] * 2F);

                emitQuad3D(builder, viewMatrix, px, py, pz, TMP_AXIS_U, TMP_AXIS_V, u0, v0, u1, v1, r, g, b, alpha);
            }
        }

        if (began)
        {
            VfxWorldRenderer.submitBuffer(builder, mat, effectiveBlend, isMesh, activeBucket >= 0 ? activeBucket / 20F : -1F);
        }

        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
    }

    private static void drawEmitterTrails3D(VfxEmitterInstance emitter, float clipTintMax, BufferBuilder builder, Matrix4f viewMatrix)
    {
        VfxWorldRenderer.drawEmitterTrails(emitter, clipTintMax, builder, viewMatrix, 0F, 0F, 0F, CAM_FORWARD);
    }

    private static void emitQuad3D(
        BufferBuilder builder, Matrix4f matrix,
        float cx, float cy, float cz,
        Vector3f u, Vector3f v,
        float u0, float v0, float u1, float v1,
        float r, float g, float b, float a
    )
    {
        float x0 = cx - u.x - v.x, y0 = cy - u.y - v.y, z0 = cz - u.z - v.z;
        float x1 = cx + u.x - v.x, y1 = cy + u.y - v.y, z1 = cz + u.z - v.z;
        float x2 = cx + u.x + v.x, y2 = cy + u.y + v.y, z2 = cz + u.z + v.z;
        float x3 = cx - u.x + v.x, y3 = cy - u.y + v.y, z3 = cz - u.z + v.z;

        builder.vertex(matrix, x0, y0, z0).texture(u0, v1).color(r, g, b, a).next();
        builder.vertex(matrix, x1, y1, z1).texture(u1, v1).color(r, g, b, a).next();
        builder.vertex(matrix, x2, y2, z2).texture(u1, v0).color(r, g, b, a).next();

        builder.vertex(matrix, x0, y0, z0).texture(u0, v1).color(r, g, b, a).next();
        builder.vertex(matrix, x2, y2, z2).texture(u1, v0).color(r, g, b, a).next();
        builder.vertex(matrix, x3, y3, z3).texture(u0, v0).color(r, g, b, a).next();
    }

    private static void applyBlendMode(VfxMaterialDef.BlendMode mode)
    {
        if (mode == VfxMaterialDef.BlendMode.ADDITIVE)
        {
            RenderSystem.blendFunc(GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE);
        }
        else if (mode == VfxMaterialDef.BlendMode.MULTIPLY)
        {
            RenderSystem.blendFunc(GlStateManager.SrcFactor.DST_COLOR, GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA);
        }
        else
        {
            RenderSystem.defaultBlendFunc();
        }
    }

    private static final class PreviewEntry
    {
        private final String effectId;
        private final VfxEffectDef def;
        private final VfxEffectInstance instance;
        private long lastNs;
        private final float approxSpan;

        private float yawDeg = DEFAULT_YAW_DEG;
        private float pitchDeg = DEFAULT_PITCH_DEG;
        private float targetYawDeg = DEFAULT_YAW_DEG;
        private float targetPitchDeg = DEFAULT_PITCH_DEG;
        private boolean dragging = false;
        private long lastSimNs;
        private Framebuffer fbo;
        private int fbSize = 0;
        private long lastRenderNs = 0L;
        private boolean lastHasReplay = false;
        private boolean lastShowGrid = false;
        private Form lastReplayForm = null;

        private PreviewEntry(String effectId, VfxEffectDef def, VfxEffectInstance instance, long lastNs, float approxSpan)
        {
            this.effectId = effectId;
            this.def = def;
            this.instance = instance;
            this.lastNs = lastNs;
            this.approxSpan = approxSpan;
        }

        private void ensureFbo(int size)
        {
            if (this.fbo != null && this.fbSize == size)
            {
                return;
            }
            this.fbo = createOrResizeFbo(this.fbo, size, size);
            this.fbSize = size;
        }

        private void dispose()
        {
            if (this.fbo != null)
            {
                this.fbo.delete();
                this.fbo = null;
                this.fbSize = 0;
            }
        }
    }
}
