package com.alirealms.impactfx.client;

import com.alirealms.impactfx.ModelClip;
import com.alirealms.impactfx.SlashClip;
import com.alirealms.impactfx.UIModelClip;
import mchorse.bbs_mod.api.client.events.FilmEvents;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.io.File;
import java.io.FileInputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Draws the Blender (.obj) models of ALI model fx clips. */
public final class ModelRenderer
{
    private static final Map<String, ObjModel> MODELS = new HashMap<>();
    private static final Map<String, Identifier> TEXTURES = new HashMap<>();
    private static final Map<String, Long> STAMPS = new HashMap<>();
    private static final SlashClip SCRATCH = new SlashClip();
    private static Identifier white;

    private ModelRenderer() {}

    public static void init()
    {
        FilmEvents.RENDER_AFTER.register((controller, context) ->
        {
            if (!Compat.shadow())
            {
                try
                {
                    render(controller, context);
                }
                catch (Throwable t)
                {
                    /* a broken model file must never break the film render */
                }
            }
        });
    }

    private static ObjModel model(String name)
    {
        File f = new File(UIModelClip.folder(), name + ".obj");
        long stamp = f.isFile() ? f.lastModified() : -1L;
        Long old = STAMPS.get(name);

        if (old == null || old != stamp)
        {
            STAMPS.put(name, stamp);
            MODELS.remove(name);

            if (stamp >= 0)
            {
                try
                {
                    MODELS.put(name, ObjModel.load(f));
                }
                catch (Throwable t)
                {
                    /* unreadable: stays missing */
                }
            }
        }

        return MODELS.get(name);
    }

    private static Identifier texture(String modelName, String override, ObjModel m)
    {
        String file = override != null && !override.trim().isEmpty() ? override.trim() : (!m.mtlTexture.isEmpty() ? m.mtlTexture : modelName + ".png");
        File dir = UIModelClip.folder();
        File f = new File(dir, file);

        if (!f.isFile() && !file.toLowerCase().endsWith(".png"))
        {
            f = new File(dir, file + ".png");
        }

        if (!f.isFile())
        {
            f = new File(dir, modelName + ".png");
        }

        String key = f.getAbsolutePath() + f.lastModified();
        Identifier id = TEXTURES.get(key);

        if (id != null)
        {
            return id;
        }

        MinecraftClient mc = MinecraftClient.getInstance();

        try
        {
            if (f.isFile())
            {
                try (FileInputStream in = new FileInputStream(f))
                {
                    NativeImage img = NativeImage.read(in);

                    id = Identifier.of("impactfx", "model/" + Integer.toHexString(key.hashCode()));
                    mc.getTextureManager().registerTexture(id, new NativeImageBackedTexture(img));
                    TEXTURES.put(key, id);

                    return id;
                }
            }
        }
        catch (Throwable t)
        {
            /* fall back to plain white */
        }

        if (white == null)
        {
            NativeImage img = new NativeImage(NativeImage.Format.RGBA, 1, 1, false);

            img.setColor(0, 0, -1);
            white = Identifier.of("impactfx", "model/white");
            mc.getTextureManager().registerTexture(white, new NativeImageBackedTexture(img));
        }

        TEXTURES.put(key, white);

        return white;
    }

    private static void render(BaseFilmController controller, WorldRenderContext context)
    {
        if (controller == null || controller.film == null || controller.film.camera == null || context.matrixStack() == null)
        {
            return;
        }

        List<ModelClip> clips = controller.film.camera.getClips(ModelClip.class);

        if (clips.isEmpty())
        {
            return;
        }

        MinecraftClient mc = MinecraftClient.getInstance();

        if (mc.world == null)
        {
            return;
        }

        int tick = controller.getTick();
        float partial = Gfx.partial(context);
        Vec3d cam = context.camera().getPos();
        List<Replay> replays = controller.film.replays.getList();
        MatrixStack ms = context.matrixStack();
        VertexConsumerProvider.Immediate imm = mc.getBufferBuilders().getEntityVertexConsumers();
        boolean drew = false;

        for (ModelClip clip : clips)
        {
            if (!clip.enabled.get() || !clip.isInside(tick) || clip.model.get().trim().isEmpty())
            {
                continue;
            }

            String name = clip.model.get().trim();
            ObjModel m = model(name);

            if (m == null || m.vertices == 0)
            {
                continue;
            }

            float rel = (tick - clip.tick.get()) + partial;
            int duration = Math.max(1, clip.duration.get());
            float alpha = clip.alpha.get();

            if (clip.fadeIn.get() > 0)
            {
                alpha *= Math.min(1F, rel / clip.fadeIn.get());
            }

            if (clip.fadeOut.get() > 0)
            {
                alpha *= Math.min(1F, (duration - rel) / clip.fadeOut.get());
            }

            if (alpha <= 0.003F)
            {
                continue;
            }

            Matrix4f M;

            if (clip.mode.get() == 0)
            {
                M = new Matrix4f().translation((float) (clip.x.get() - cam.x), (float) (clip.y.get() - cam.y), (float) (clip.z.get() - cam.z));
            }
            else
            {
                int index = clip.actor.get() - 1;

                if (index < 0 || index >= replays.size())
                {
                    continue;
                }

                IEntity entity = controller.getEntities().get(replays.get(index).getId());

                if (entity == null)
                {
                    continue;
                }

                double ex = entity.getPrevX() + (entity.getX() - entity.getPrevX()) * partial;
                double ey = entity.getPrevY() + (entity.getY() - entity.getPrevY()) * partial;
                double ez = entity.getPrevZ() + (entity.getZ() - entity.getPrevZ()) * partial;
                float eyaw = entity.getPrevYaw() + (entity.getYaw() - entity.getPrevYaw()) * partial;

                if (clip.mode.get() == 1)
                {
                    double r = Math.toRadians(eyaw);
                    double fx = -Math.sin(r), fz = Math.cos(r);

                    M = new Matrix4f().translation((float) (ex - cam.x + clip.x.get() * fz + clip.z.get() * fx),
                        (float) (ey - cam.y + clip.y.get()), (float) (ez - cam.z - clip.x.get() * fx + clip.z.get() * fz));
                    M.rotateY((float) Math.toRadians(-eyaw));
                }
                else
                {
                    SCRATCH.bone.set(clip.bone.get());
                    SCRATCH.boneIndex.set(clip.boneIndex.get());

                    M = new Matrix4f(SlashRenderer.boneMatrix(controller, SCRATCH, replays.get(index), entity, cam, partial, ex, ey, ez));
                    M.translate(clip.x.get(), clip.y.get(), clip.z.get());
                }
            }

            M = FxXform.child(M, clip.xform.get());

            if (clip.spin.get() != 0F)
            {
                M.rotateY((float) Math.toRadians(clip.spin.get() * rel));
            }

            float sc = clip.scale.get();

            M.scale(sc, sc, sc);

            Identifier tex = texture(name, clip.texture.get(), m);
            RenderLayer layer = RenderLayer.getEntityTranslucent(tex);
            VertexConsumer vc = imm.getBuffer(layer);
            int tint = clip.tint.get();
            float cr = ((tint >> 16) & 255) / 255F, cg = ((tint >> 8) & 255) / 255F, cb = (tint & 255) / 255F;
            int light = clip.emissive.get() == 1 ? 15728880
                : net.minecraft.client.render.WorldRenderer.getLightmapCoordinates(mc.world, net.minecraft.util.math.BlockPos.ofFloored(M.m30() + cam.x, M.m31() + cam.y + 0.5D, M.m32() + cam.z));
            Matrix4f base = ms.peek().getPositionMatrix();
            org.joml.Vector3f p = new org.joml.Vector3f();
            org.joml.Vector3f n = new org.joml.Vector3f();
            float[] d = m.data;

            for (int i = 0; i < m.vertices; i += 3)
            {
                for (int k = 0; k < 4; k++)
                {
                    int o = (i + Math.min(k, 2)) * 8;

                    M.transformPosition(d[o], d[o + 1], d[o + 2], p);
                    M.transformDirection(d[o + 5], d[o + 6], d[o + 7], n);
                    n.normalize();

                    vc.vertex(base, p.x, p.y, p.z).color(cr, cg, cb, alpha).texture(d[o + 3], d[o + 4])
                        .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(ms.peek(), n.x, n.y, n.z);
                }
            }

            drew = true;
        }

        if (drew)
        {
            imm.draw();
        }
    }
}
