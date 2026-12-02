package com.alirealms.impactfx.client;

import com.alirealms.impactfx.CustomClip;
import mchorse.bbs_mod.api.client.events.FilmEvents;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.OverlayVertexConsumer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.ModelLoader;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/** Draws the blocks of ALI custom fx clips, with the Minecraft break (crack) animation on them. */
public final class CustomRenderer
{
    private CustomRenderer() {}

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
                    /* never break the film render because of a bad block id etc. */
                }
            }
        });
    }

    private static float clamp01(float x)
    {
        return Math.max(0F, Math.min(1F, x));
    }

    private static float hash(int a, int b, int c, int seed)
    {
        int h = a * 73856093 ^ b * 19349663 ^ c * 83492791 ^ seed * 668265263;

        h ^= h >>> 13;
        h *= 1274126177;
        h ^= h >>> 16;

        return (h & 0xFFFFFF) / (float) 0x1000000;
    }

    private static BlockState state(String id)
    {
        Identifier i = Identifier.tryParse(id == null ? "" : id.trim());

        if (i == null || !Registries.BLOCK.containsId(i))
        {
            return Registries.BLOCK.get(Identifier.of("minecraft", "stone")).getDefaultState();
        }

        Block b = Registries.BLOCK.get(i);

        return b.getDefaultState();
    }

    /** real blocks placed by a clip: position -> block that was there before */
    private static final java.util.Map<CustomClip, java.util.Map<BlockPos, BlockState>> PLACED = new java.util.HashMap<>();

    private static final java.util.Map<CustomClip, Integer> SWING = new java.util.HashMap<>();
    /** cells that already broke / changed (real blocks) */
    private static final java.util.Map<CustomClip, java.util.Set<BlockPos>> DONE = new java.util.HashMap<>();

    private static int crackId(BlockPos pos)
    {
        return 1000000 + (int) (Math.abs(pos.asLong() * 31L) % 1000000L);
    }

    private static void place(MinecraftClient mc, CustomClip clip, BlockState st, BlockState to, double ox, double oy, double oz, int cols, int layers, int rows,
                              float sp, float sc, float rel, int breakTime)
    {
        java.util.Map<BlockPos, BlockState> map = PLACED.computeIfAbsent(clip, (k) -> new java.util.HashMap<>());
        java.util.Set<BlockPos> done = DONE.computeIfAbsent(clip, (k) -> new java.util.HashSet<>());
        final net.minecraft.registry.RegistryKey<net.minecraft.world.World> key = mc.world.getRegistryKey();
        int endMode = clip.endMode.get();
        int seed = clip.seed.get();
        float stagger = clip.stagger.get();

        for (int i = 0; i < cols; i++)
        {
            for (int j = 0; j < layers; j++)
            {
                for (int k = 0; k < rows; k++)
                {
                    final BlockPos pos = BlockPos.ofFloored(ox + (i - (cols - 1) * 0.5F) * sp + sc * 0.5F, oy + j * sp + sc * 0.5F, oz + (k - (rows - 1) * 0.5F) * sp + sc * 0.5F);
                    float h = hash(i, j, k, seed);
                    float local = clip.stage.get() == -2 ? -1F : (rel - clip.startDelay.get() - h * stagger * breakTime * 0.6F) / breakTime;
                    float p = clamp01(local);
                    float shaped = clip.curve.get() == 1 ? p * p : clip.curve.get() == 2 ? 1F - (1F - p) * (1F - p) : p;
                    boolean broken = clip.stage.get() == -1 && local >= 1F;
                    int stage = clip.stage.get() >= 0 ? clip.stage.get() : (p <= 0F ? -1 : Math.min(9, (int) (shaped * 10F)));

                    if (!map.containsKey(pos))
                    {
                        map.put(pos, mc.world.getBlockState(pos));

                        mc.getServer().execute(() ->
                        {
                            net.minecraft.server.world.ServerWorld w = mc.getServer().getWorld(key);

                            if (w != null)
                            {
                                w.setBlockState(pos, st);
                            }
                        });
                    }

                    if (!broken && done.remove(pos))
                    {
                        /* scrubbed back before the break: bring the block back */
                        mc.getServer().execute(() ->
                        {
                            net.minecraft.server.world.ServerWorld w = mc.getServer().getWorld(key);

                            if (w != null)
                            {
                                w.setBlockState(pos, st);
                            }
                        });
                    }

                    if (broken)
                    {
                        if (done.add(pos))
                        {
                            mc.worldRenderer.setBlockBreakingInfo(crackId(pos), pos, 10);

                            final int xp = clip.xp.get();

                            mc.getServer().execute(() ->
                            {
                                net.minecraft.server.world.ServerWorld w = mc.getServer().getWorld(key);

                                if (w == null)
                                {
                                    return;
                                }

                                if (endMode == 2)
                                {
                                    w.setBlockState(pos, to);
                                }
                                else if (endMode == 1 || endMode == 3)
                                {
                                    /* real break: particles, sound and an item the player can pick up */
                                    w.breakBlock(pos, true);

                                    if (xp > 0)
                                    {
                                        net.minecraft.entity.ExperienceOrbEntity.spawn(w, net.minecraft.util.math.Vec3d.ofCenter(pos), xp);
                                    }
                                }
                            });
                        }

                        if (endMode == 0)
                        {
                            mc.worldRenderer.setBlockBreakingInfo(crackId(pos), pos, 9);
                        }
                    }
                    else if (stage >= 0)
                    {
                        mc.worldRenderer.setBlockBreakingInfo(crackId(pos), pos, stage);
                    }
                    else
                    {
                        mc.worldRenderer.setBlockBreakingInfo(crackId(pos), pos, 10);
                    }
                }
            }
        }
    }

    /** puts back what was in the world before the clip placed its real blocks */
    private static void release(MinecraftClient mc, CustomClip clip)
    {
        java.util.Map<BlockPos, BlockState> map = PLACED.remove(clip);
        DONE.remove(clip);

        if (map != null && mc.worldRenderer != null)
        {
            for (BlockPos bp : map.keySet())
            {
                mc.worldRenderer.setBlockBreakingInfo(crackId(bp), bp, 10);
            }
        }

        if (map == null || mc.getServer() == null || mc.world == null)
        {
            return;
        }

        final net.minecraft.registry.RegistryKey<net.minecraft.world.World> key = mc.world.getRegistryKey();

        mc.getServer().execute(() ->
        {
            net.minecraft.server.world.ServerWorld w = mc.getServer().getWorld(key);

            if (w == null)
            {
                return;
            }

            for (java.util.Map.Entry<BlockPos, BlockState> e : map.entrySet())
            {
                /* only if it is still our block (not mined by the player) */
                if (!w.getBlockState(e.getKey()).isAir())
                {
                    w.setBlockState(e.getKey(), e.getValue());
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

        List<CustomClip> clips = controller.film.camera.getClips(CustomClip.class);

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
        BlockRenderManager brm = mc.getBlockRenderManager();
        VertexConsumerProvider.Immediate imm = mc.getBufferBuilders().getEntityVertexConsumers();
        boolean drew = false;

        for (CustomClip clip : clips)
        {
            /* a real block already stands in the world before the clip starts (it is only broken at its time) */
            boolean realMode = clip.real.get() == 1 && mc.getServer() != null;
            boolean on = clip.enabled.get(), in = realMode ? tick < clip.tick.get() + clip.duration.get() : clip.isInside(tick);

            if (!on || !in || clip.real.get() == 0)
            {
                release(mc, clip);
            }

            if (!on || !in)
            {
                continue;
            }

            float rel = (tick - clip.tick.get()) + partial;
            int duration = Math.max(1, clip.duration.get());
            double ox = clip.x.get(), oy = clip.y.get(), oz = clip.z.get();
            float yawBase = clip.yaw.get();

            int actor = clip.actor.get();
            double shiftY = 0;

            if (clip.mode.get() == 0)
            {
                /* look direction from the camera yaw / pitch (Minecraft: yaw 0 looks along +Z) */
                double yr = Math.toRadians(context.camera().getYaw()), pr = Math.toRadians(context.camera().getPitch());
                double lx = -Math.sin(yr) * Math.cos(pr), ly = -Math.sin(pr), lz = Math.cos(yr) * Math.cos(pr);
                double fxh = -Math.sin(yr), fzh = Math.cos(yr);
                double d = clip.distance.get();

                /* x = to the right of the camera, z = further away */
                ox = cam.x + lx * d + clip.x.get() * -fzh + clip.z.get() * fxh;
                oy = cam.y + ly * d + clip.y.get();
                oz = cam.z + lz * d + clip.x.get() * fxh + clip.z.get() * fzh;
                shiftY = -clip.layers.get() * clip.spacing.get() * clip.scale.get() * 0.5D;
            }
            else if (clip.mode.get() == 2)
            {
                if (actor > replays.size())
                {
                    continue;
                }

                IEntity entity = controller.getEntities().get(replays.get(actor - 1).getId());

                if (entity == null)
                {
                    continue;
                }

                double ex = entity.getPrevX() + (entity.getX() - entity.getPrevX()) * partial;
                double ey = entity.getPrevY() + (entity.getY() - entity.getPrevY()) * partial;
                double ez = entity.getPrevZ() + (entity.getZ() - entity.getPrevZ()) * partial;
                float eyaw = entity.getPrevYaw() + (entity.getYaw() - entity.getPrevYaw()) * partial;
                double r = Math.toRadians(eyaw + yawBase);
                double fx = -Math.sin(r), fz = Math.cos(r);

                /* x = right, z = forward of the replay */
                ox = ex + clip.x.get() * fz - clip.z.get() * fx;
                oy = ey + clip.y.get();
                oz = ez - clip.x.get() * fx + clip.z.get() * fz;
                yawBase += eyaw;
            }

            BlockState from = state(clip.block.get());
            BlockState to = clip.endMode.get() == 2 ? state(clip.toBlock.get()) : from;

            int breakTime = clip.breakTime.get() > 0 ? clip.breakTime.get() : Math.max(1, duration - clip.startDelay.get());
            int cols = clip.cols.get(), layers = clip.layers.get(), rows = clip.rows.get();
            float sp = clip.spacing.get() * clip.scale.get();
            float sc = clip.scale.get();
            int mode = clip.endMode.get();
            int seed = clip.seed.get();
            float stagger = clip.stagger.get();

            /* a replay swings its arm while the cracks grow (mining animation) */
            if (clip.swingActor.get() > 0 && clip.swingActor.get() <= replays.size() && clip.stage.get() == -1)
            {
                float t0 = rel - clip.startDelay.get();

                if (t0 >= 0F && t0 <= breakTime && clip.swingEvery.get() > 0)
                {
                    int n = (int) (t0 / clip.swingEvery.get());
                    Integer last = SWING.get(clip);

                    if (last == null || last != n)
                    {
                        SWING.put(clip, n);

                        IEntity sw = controller.getEntities().get(replays.get(clip.swingActor.get() - 1).getId());

                        if (sw != null)
                        {
                            sw.swingArm();
                        }
                    }
                }
            }

            if (clip.real.get() == 1 && mc.getServer() != null)
            {
                place(mc, clip, from, to, ox, oy, oz, cols, layers, rows, sp, sc, rel, breakTime);

                continue;
            }

            for (int i = 0; i < cols; i++)
            {
                for (int j = 0; j < layers; j++)
                {
                    for (int k = 0; k < rows; k++)
                    {
                        float h = hash(i, j, k, seed);
                        float local = clip.stage.get() == -2 ? -1F : (rel - clip.startDelay.get() - h * stagger * breakTime * 0.6F) / breakTime;
                        float p = clamp01(local);
                        float shaped = clip.curve.get() == 1 ? p * p : clip.curve.get() == 2 ? 1F - (1F - p) * (1F - p) : p;
                        int stage = clip.stage.get() >= 0 ? clip.stage.get() : (p <= 0F ? -1 : Math.min(9, (int) (shaped * 10F)));
                        boolean broken = local >= 1F;
                        float after = broken ? (rel - clip.startDelay.get() - h * stagger * breakTime * 0.6F - breakTime) : 0F;

                        BlockState st = from;
                        float size = sc;
                        double px = (i - (cols - 1) * 0.5F) * sp;
                        double py = j * sp;
                        double pz = (k - (rows - 1) * 0.5F) * sp;
                        float spin = 0F;

                        if (broken && clip.stage.get() == -1)
                        {
                            if (mode == 1)
                            {
                                continue;
                            }
                            else if (mode == 2)
                            {
                                st = to;
                                stage = -1;
                            }
                            else if (mode == 3)
                            {
                                float t = clamp01(after / clip.debrisTime.get());

                                if (t >= 1F)
                                {
                                    continue;
                                }

                                float ang = hash(k, i, j, seed + 7) * 6.2831853F;
                                float v = clip.burst.get() * (0.4F + hash(j, k, i, seed + 3));
                                float tt = after / 20F;

                                px += Math.cos(ang) * v * tt * 2F;
                                pz += Math.sin(ang) * v * tt * 2F;
                                py += (0.6F + hash(i, k, j, seed + 11)) * v * tt * 2F - 9.8F * tt * tt * 0.5F;
                                size = sc * (1F - t * t);
                                spin = t * 360F * (hash(i, j, k, seed + 5) - 0.5F);
                                stage = 9;
                            }
                            else
                            {
                                stage = 9;
                            }
                        }

                        if (size <= 0.001F)
                        {
                            continue;
                        }

                        float shk = clip.shake.get() * (1F - p) * 0F + clip.shake.get() * (p > 0F && !broken ? shaped : 0F);
                        double sx = Math.sin((rel + h * 50F) * 2.7F) * 0.04F * shk * sc;
                        double sz = Math.cos((rel + h * 50F) * 3.1F) * 0.04F * shk * sc;

                        ms.push();
                        ms.translate(ox - cam.x, oy - cam.y, oz - cam.z);
                        ms.multiply(new org.joml.Quaternionf().rotateY((float) Math.toRadians(-yawBase)));
                        ms.translate(px + sx, py + shiftY, pz + sz);
                        ms.translate(size * 0.5F, size * 0.5F, size * 0.5F);

                        if (spin != 0F)
                        {
                            ms.multiply(new org.joml.Quaternionf().rotateXYZ((float) Math.toRadians(spin), (float) Math.toRadians(spin * 0.7F), 0F));
                        }

                        ms.scale(size, size, size);
                        ms.translate(-0.5F, -0.5F, -0.5F);

                        int light = WorldRenderer.getLightmapCoordinates(mc.world, BlockPos.ofFloored(ox + px, oy + py + 0.5F, oz + pz));

                        brm.renderBlockAsEntity(st, ms, imm, light, OverlayTexture.DEFAULT_UV);

                        if (stage >= 0)
                        {
                            VertexConsumer vc = new OverlayVertexConsumer(imm.getBuffer(ModelLoader.BLOCK_DESTRUCTION_RENDER_LAYERS.get(stage)), ms.peek(), 1F);
                            BakedModel model = brm.getModel(st);

                            brm.getModelRenderer().render(ms.peek(), vc, st, model, 1F, 1F, 1F, light, OverlayTexture.DEFAULT_UV);
                        }

                        ms.pop();
                        drew = true;
                    }
                }
            }
        }

        if (drew)
        {
            imm.draw();
        }

    }
}
