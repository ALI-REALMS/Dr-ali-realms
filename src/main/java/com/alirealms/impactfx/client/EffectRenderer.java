package com.alirealms.impactfx.client;

import com.alirealms.impactfx.EffectClip;
import mchorse.bbs_mod.api.client.events.FilmEvents;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.List;

/** Draws the stand-alone effects of ALI effect fx clips (Matrix void). */
public final class EffectRenderer
{
    private EffectRenderer() {}

    public static String label(int i)
    {
        if (i >= 10 && i < 13)
        {
            return new String[] {"Dissolve: top-down (character)", "Dissolve: slices (character)", "Dissolve: hologram (character)"}[i - 10];
        }

        /* effect fx values: 1-10 Free Game VFX, 11-13 dissolve, 14 Seen vortex */
        return i == 13 ? Vfx.LABELS[10] : i >= 0 && i < 10 ? Vfx.LABELS[i] : "?";
    }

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
                    /* never break the film render */
                }
            }
        });
    }

    private static void render(BaseFilmController controller, WorldRenderContext context)
    {
        if (controller == null || controller.film == null || controller.film.camera == null || context.matrixStack() == null)
        {
            return;
        }

        List<EffectClip> clips = controller.film.camera.getClips(EffectClip.class);

        if (clips.isEmpty())
        {
            return;
        }

        int tick = controller.getTick();
        float partial = Gfx.partial(context);
        Vec3d cam = context.camera().getPos();
        List<Replay> replays = controller.film.replays.getList();
        boolean began = false;

        context.camera().getRotation().transform(1F, 0F, 0F, PowerRenderer.camRight);
        context.camera().getRotation().transform(0F, 1F, 0F, PowerRenderer.camUp);

        Matrix4f base = context.matrixStack().peek().getPositionMatrix();
        Matrix4f view = base;

        for (EffectClip clip : clips)
        {
            PowerRenderer.m = base;

            if (!clip.enabled.get() || !clip.isInside(tick))
            {
                continue;
            }

            int duration = Math.max(1, clip.duration.get());
            float rel = (tick - clip.tick.get()) + partial;
            float amount = clip.envelope.factorEnabled(duration, rel);

            if (amount <= 0.001F)
            {
                continue;
            }

            double x = clip.x.get(), y = clip.y.get(), z = clip.z.get();
            double ax = 0, ay = 0, az = 0;

            if (clip.mode.get() == 1)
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

                ax = entity.getPrevX() + (entity.getX() - entity.getPrevX()) * partial;
                ay = entity.getPrevY() + (entity.getY() - entity.getPrevY()) * partial;
                az = entity.getPrevZ() + (entity.getZ() - entity.getPrevZ()) * partial;
                x += ax;
                y += ay;
                z += az;
            }

            if (clip.fx.get() >= 11 && clip.fx.get() <= 13)
            {
                /* character dissolve (Free Dissolve Shader Pack): a screen pass on the real silhouette of the picked replay; touches nothing else */
                ImpactRenderer.dbg(0, "effect fx dissolve: mode " + clip.mode.get() + " actor " + clip.actor.get() + " pos " + (long) ax + "," + (long) ay + "," + (long) az);

                if (clip.mode.get() == 1 && !Double.isNaN(ax + ay + az))
                {
                    float p = Math.min(1F, Math.max(0F, (rel / duration) * clip.speed.get()));

                    ImpactRenderer.addDissolve(view, (float) (ax - cam.x), (float) (ay - cam.y), (float) (az - cam.z), clip.height.get(), clip.fx.get() - 11, p,
                        clip.radius.get() * 0.01F, 10F * clip.size.get(), clip.core.get(), clip.edge.get(), clip.intensity.get() * amount, rel / 20F, clip.count.get(),
                        clip.seed.get(), 0.35F, 0.08F);
                }

                continue;
            }

            if (!began)
            {
                Gfx.setup();
                began = true;
            }

            float[] c = new float[3];

            PowerRenderer.unpack(clip.core.get(), c);
            PowerRenderer.cr = c[0]; PowerRenderer.cg = c[1]; PowerRenderer.cb = c[2];
            PowerRenderer.unpack(clip.edge.get(), c);
            PowerRenderer.er = c[0]; PowerRenderer.eg = c[1]; PowerRenderer.eb = c[2];
            PowerRenderer.gain = clip.intensity.get() * amount;

            float time = rel / 20F * clip.speed.get();
            float progress = Math.min(1F, Math.max(0F, rel / duration));

            if (clip.fx.get() > 0)
            {
                Vfx v = Vfx.get(clip.fx.get() == 14 ? 10 : clip.fx.get() - 1);

                if (v != null)
                {
                    Vfx.render(base, v, (float) (x - cam.x), (float) (y - cam.y), (float) (z - cam.z), (float) Math.toRadians(clip.yaw.get()), clip.size.get(), time,
                        Math.min(1F, clip.intensity.get() * amount / 1.2F), new float[] {PowerRenderer.camRight.x, PowerRenderer.camRight.y, PowerRenderer.camRight.z}, new float[] {PowerRenderer.camUp.x, PowerRenderer.camUp.y, PowerRenderer.camUp.z});
                }

                continue;
            }

            MatrixFx.run(base, (float) (x - cam.x), (float) (y - cam.y), (float) (z - cam.z), progress, time, clip.radius.get(), clip.height.get(), clip.count.get(),
                clip.seed.get(), PowerRenderer.gain, view, false, 0F, 0.5F, clip.core.get(), clip.edge.get());
        }

        if (began)
        {
            Gfx.cleanup();
        }
    }
}
