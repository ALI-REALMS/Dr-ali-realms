package com.bbsvfx.client.render;

import com.bbsvfx.vfx.VfxForm;
import com.bbsvfx.vfx.VfxIcons;
import com.bbsvfx.vfx.loader.VfxAssetManager;
import com.bbsvfx.vfx.model.VfxEffectDef;
import com.bbsvfx.vfx.sim.VfxEffectInstance;
import com.mojang.blaze3d.systems.RenderSystem;
import mchorse.bbs_mod.client.BBSRendering;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.forms.renderers.FormRenderType;
import mchorse.bbs_mod.forms.renderers.FormRenderer;
import mchorse.bbs_mod.forms.renderers.FormRenderingContext;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.utils.colors.Color;
import mchorse.bbs_mod.utils.colors.Colors;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * Renders {@link VfxForm} inside BBS Form Picker (showing the VFX Editor icon when unconfigured
 * or live 3D VFX box preview when assigned), Form Editor viewports, Model Blocks, and Replays.
 */
public class VfxFormRenderer extends FormRenderer<VfxForm>
{
    private static final Matrix4f IDENTITY = new Matrix4f();

    private String loadedEffectId;
    private VfxEffectDef loadedDef;
    private VfxEffectInstance instance;
    private long lastStepNs = 0L;

    public VfxFormRenderer(VfxForm form)
    {
        super(form);
    }

    private void ensureInstance()
    {
        String effectId = this.form.effect.get();
        if (effectId == null || effectId.isEmpty())
        {
            this.loadedEffectId = null;
            this.loadedDef = null;
            this.instance = null;
            return;
        }

        VfxEffectDef def = VfxAssetManager.get(effectId);
        if (def == null)
        {
            this.loadedEffectId = effectId;
            this.loadedDef = null;
            this.instance = null;
            return;
        }

        if (this.instance == null || !effectId.equals(this.loadedEffectId) || this.loadedDef != def)
        {
            this.loadedEffectId = effectId;
            this.loadedDef = def;
            this.instance = new VfxEffectInstance(def, 0x51F00DL ^ effectId.hashCode());
            this.lastStepNs = 0L;
        }
    }

    @Override
    protected void renderInUI(UIContext context, int x1, int y1, int x2, int y2)
    {
        String effectId = this.form.effect.get();
        if (effectId != null && !effectId.isEmpty() && VfxAssetManager.get(effectId) != null)
        {
            VfxUIPreviewRenderer.renderBoxPreview(
                context, effectId, null, x1, y1, x2, y2, false, true, true, false
            );
            return;
        }

        int size = Math.max(16, Math.min(36, Math.min(x2 - x1, y2 - y1) - 10));
        float cx = (x1 + x2) * 0.5F - size * 0.5F;
        float cy = (y1 + y2) * 0.5F - size * 0.5F;
        context.batcher.scaledIcon(VfxIcons.VFX_EDITOR, Colors.WHITE, cx, cy, size);
    }

    @Override
    public void render3D(FormRenderingContext context)
    {
        this.ensureInstance();
        if (this.instance == null || context == null || context.isPicking() || BBSRendering.isIrisShadowPass())
        {
            return;
        }

        long now = System.nanoTime();
        boolean playing = this.form.playing.get();
        boolean inWorld = !context.ui && !context.modelRenderer
            && (context.type == FormRenderType.ENTITY || context.type == FormRenderType.MODEL_BLOCK);

        if (inWorld)
        {
            MinecraftClient mc = MinecraftClient.getInstance();
            IEntity entity = context.entity;
            var world = (entity != null && entity.getWorld() != null) ? entity.getWorld() : mc.world;
            this.instance.setWorldCollision(world != null ? new VfxBlockCollision(world) : null);

            Camera cam = mc.gameRenderer.getCamera();
            Vec3d camPos = cam != null ? cam.getPos() : new Vec3d(context.camera.position.x, context.camera.position.y, context.camera.position.z);
            Matrix3f invView = cam != null ? new Matrix3f().rotation(new org.joml.Quaternionf(cam.getRotation())) : new Matrix3f();

            /* Derive exact world transform from context.stack (works for Model Blocks whose StubEntity sits at 0,0,0,
             * as well as Entities, Actors, Replays, and nested BodyParts). */
            Matrix4f worldMat = new Matrix4f(invView).mul(context.stack.peek().getPositionMatrix());
            worldMat.m30(worldMat.m30() + (float) camPos.x);
            worldMat.m31(worldMat.m31() + (float) camPos.y);
            worldMat.m32(worldMat.m32() + (float) camPos.z);

            VfxWorldRenderer.ReplayBinding binding = context.type == FormRenderType.ENTITY
                ? VfxWorldRenderer.findReplayBinding(entity)
                : null;
            if (binding != null)
            {
                float timelineTick = Math.max(0F, binding.replay().getTick(binding.controller().getTick()) + context.transition);
                String formPath = VfxEffectInstance.resolveFormPath(this.form);
                this.instance.syncToReplay(binding.replay(), this.form, timelineTick, worldMat, formPath);
            }
            else
            {
                float dt = this.lastStepNs == 0L ? 0.016F : Math.max(0F, Math.min(0.05F, (now - this.lastStepNs) / 1_000_000_000F));
                this.lastStepNs = now;
                this.instance.stepWithForm(playing ? dt : 0F, worldMat, playing, this.form, false);
            }

            Matrix4f view = new Matrix4f(invView).invert();
            Quaternionf camRot = cam != null ? new Quaternionf(cam.getRotation()) : view.getNormalizedRotation(new Quaternionf());
            VfxWorldRenderer.renderFormEffect(this.instance, view, camPos, camRot, true);
        }
        else
        {
            float dt = this.lastStepNs == 0L ? 0.05F : Math.max(0F, Math.min(0.05F, (now - this.lastStepNs) / 1_000_000_000F));
            this.lastStepNs = now;
            this.instance.setWorldCollision(null);
            this.instance.stepWithForm(playing ? dt : 0F, IDENTITY, playing, this.form, true);

            Matrix4f view = context.stack.peek().getPositionMatrix();
            Matrix3f rotSource = new Matrix3f(view);
            if (Math.abs(rotSource.determinant()) > 1e-6F)
            {
                rotSource.invert();
            }
            else
            {
                rotSource.identity();
            }
            Quaternionf camRot = rotSource.getNormalizedRotation(new Quaternionf());
            VfxWorldRenderer.renderFormEffect(this.instance, view, Vec3d.ZERO, camRot, false);
        }
    }
}
