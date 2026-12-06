package com.alirealms.impactfx.client;

import com.mojang.blaze3d.systems.RenderSystem;
import mchorse.bbs_mod.forms.entities.IEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/**
 * Character dissolve with shader packs. The pack owns the picture, so a screen pass cannot find the character: instead the
 * character is cut while it is drawn (a screen scissor above the dissolve line) and not drawn at all, with its shadow, once gone.
 */
public final class IrisCut
{
    private static final List<double[]> cuts = new ArrayList<>();
    private static boolean scissored, wasOn;
    private static final int[] oldBox = new int[4];

    private IrisCut() {}

    /** x, y, z (world), height, mode, amount, time(ms) */
    static void add(double ox, double oy, double oz, float height, int mode, float amount)
    {
        Vec3d cam = MinecraftClient.getInstance().gameRenderer.getCamera().getPos();
        double x = cam.x + ox, y = cam.y + oy, z = cam.z + oz;
        long now = System.nanoTime() / 1000000L;

        synchronized (cuts)
        {
            cuts.removeIf((c) -> now - c[6] > 250L || (Math.abs(c[0] - x) < 0.4 && Math.abs(c[2] - z) < 0.4 && Math.abs(c[1] - y) < 1.5));
            cuts.add(new double[] {x, y, z, height, mode, amount, now});
        }
    }

    private static double[] find(IEntity e)
    {
        long now = System.nanoTime() / 1000000L;

        synchronized (cuts)
        {
            double[] best = null;
            double bd = 1.2;

            for (double[] c : cuts)
            {
                double d = Math.sqrt(Math.pow(c[0] - e.getX(), 2) + Math.pow(c[2] - e.getZ(), 2)) + Math.abs(c[1] - e.getY()) * 0.5;

                if (now - c[6] <= 250L && d < bd)
                {
                    bd = d;
                    best = c;
                }
            }

            return best;
        }
    }

    /** @return true when the character is gone and must not be drawn at all */
    public static boolean begin(IEntity e, Camera camera)
    {
        scissored = false;

        if (e == null || camera == null)
        {
            return false;
        }

        double[] c = find(e);

        if (c == null || c[5] <= 0.0005)
        {
            return false;
        }

        float amt = (float) Math.min(1.0, c[5]);
        double H = Math.max(c[3], 0.2);
        /* the line sweeps from above the head down to below the feet */
        double line = (1.12 + 0.0) + (-0.12 - 1.12) * amt;
        double lineH = line * H;

        if (lineH <= 0.0)
        {
            return true;
        }

        if (lineH >= H * 1.1 || Compat.shadow())
        {
            return false;
        }

        try
        {
            Vec3d cp = camera.getPos();
            Matrix4f view = new Matrix4f().rotation(new Quaternionf(camera.getRotation()).conjugate());
            Vector4f v = new Vector4f((float) (c[0] - cp.x), (float) (c[1] + lineH - cp.y), (float) (c[2] - cp.z), 1F);

            view.transform(v);
            RenderSystem.getProjectionMatrix().transform(v);

            if (v.w <= 0.0001F)
            {
                return false;
            }

            float ndc = v.y / v.w;
            int[] vp = new int[4];

            GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);

            int top = vp[1] + (int) Math.floor((Math.max(-1F, Math.min(1F, ndc)) * 0.5F + 0.5F) * vp[3]);

            wasOn = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, oldBox);

            int x0 = vp[0], y0 = vp[1], x1 = vp[0] + vp[2], y1 = Math.min(top, vp[1] + vp[3]);

            if (wasOn)
            {
                x0 = Math.max(x0, oldBox[0]);
                y0 = Math.max(y0, oldBox[1]);
                x1 = Math.min(x1, oldBox[0] + oldBox[2]);
                y1 = Math.min(y1, oldBox[1] + oldBox[3]);
            }

            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0));
            scissored = true;
        }
        catch (Throwable t)
        {
            scissored = false;
        }

        return false;
    }

    public static void end()
    {
        if (!scissored)
        {
            return;
        }

        scissored = false;

        if (wasOn)
        {
            GL11.glScissor(oldBox[0], oldBox[1], oldBox[2], oldBox[3]);
        }
        else
        {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        }
    }
}
