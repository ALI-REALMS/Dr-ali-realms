package com.alirealms.impactfx.client;

import com.alirealms.impactfx.SkinClip;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.api.client.events.FilmEvents;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.forms.forms.ModelForm;
import mchorse.bbs_mod.graphics.texture.Texture;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.utils.colors.Color;
import mchorse.bbs_mod.utils.resources.Pixels;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * "ALI skin change": swaps the texture of a replay's model with a colour fade or a pixel dissolve (with a flash).
 * The result is a generated texture that is registered in BBS's texture manager and set as the form's RUNTIME texture,
 * so nothing is written into the film. Before the clip the character wears its "from" skin, after it the "to" skin.
 */
public final class SkinRenderer
{
    /** what the character wore before we touched it, per replay */
    private static final Map<String, Link> original = new HashMap<>();
    private static final Map<String, Texture> dyn = new HashMap<>();
    private static final Map<String, String> lastSig = new HashMap<>();
    /** decoded skins, keyed by the link text (Link objects are not reliable map keys) */
    private static final Map<String, Img> cache = new HashMap<>();

    private static final class Img
    {
        final float[] d;
        final int w, h;

        Img(float[] d, int w, int h)
        {
            this.d = d;
            this.w = w;
            this.h = h;
        }
    }

    /** shown in the clip panel so a failure is visible instead of silent */
    private static String step = "start";
    private static boolean same;
    private static String sameKey = "";
    public static String status = "waiting (play or scrub the film)";

    private SkinRenderer() {}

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
                    /* never break rendering because of a skin change */
                    StackTraceElement[] st = t.getStackTrace();

                    status = "ERROR@" + step + ": " + t + (st.length > 0 ? " at " + st[0].getClassName().replaceAll(".*\\.", "") + "." + st[0].getMethodName() + ":" + st[0].getLineNumber() : "");
                    t.printStackTrace();
                }
            }
        });
    }

    private static void render(BaseFilmController controller, WorldRenderContext context)
    {
        if (controller == null || controller.film == null || controller.film.camera == null)
        {
            return;
        }

        step = "clips";
        List<SkinClip> clips = controller.film.camera.getClips(SkinClip.class);

        if (clips.isEmpty())
        {
            return;
        }

        step = "time";
        float now = controller.getTick() + Gfx.partial(context);
        List<Replay> replays = controller.film.replays.getList();

        for (int a = 0; a < replays.size(); a++)
        {
            step = "pick";
            List<SkinClip> mine = new ArrayList<>();

            for (SkinClip c : clips)
            {
                if (c.enabled.get() && c.actor.get() == a + 1 && c.toLink() != null)
                {
                    mine.add(c);
                }
            }

            if (mine.isEmpty())
            {
                continue;
            }

            step = "sort";
            mine.sort(Comparator.comparingInt((SkinClip c) -> c.tick.get()));

            step = "entity";
            Replay replay = replays.get(a);
            IEntity entity = controller.getEntities().get(replay.getId());
            Form form = entity == null ? null : entity.getForm();

            if (entity == null)
            {
                status = "replay " + (a + 1) + " has no entity yet";
            }

            if (!(form instanceof ModelForm))
            {
                status = "replay " + (a + 1) + " has no model form (" + (form == null ? "null" : form.getClass().getSimpleName()) + ")";

                continue;
            }

            step = "apply";
            apply((ModelForm) form, replay.getId(), mine, now);
        }
    }

    private static void apply(ModelForm form, String key, List<SkinClip> mine, float now)
    {
        step = "apply-start";
        Link dynLink = new Link("alirealms", "skinfx/" + key);
        Link cur = form.texture.get();

        if (cur != null && !cur.equals(dynLink))
        {
            original.put(key, cur);
        }

        step = "find-last";
        SkinClip last = null;

        for (SkinClip c : mine)
        {
            if (c.tick.get() <= now)
            {
                last = c;
            }
        }

        step = "want";
        Link want;

        if (last == null)
        {
            /* before the first clip: the character wears its starting skin */
            SkinClip first = mine.get(0);

            want = first.fromLink() != null ? first.fromLink() : original.get(key);
        }
        else
        {
            float p = (now - last.tick.get()) / Math.max(1, last.duration.get());

            if (p >= 1F)
            {
                want = last.toLink();
            }
            else
            {
                Link from = last.fromLink() != null ? last.fromLink() : original.get(key);

                if (from == null)
                {
                    status = "no 'From skin': pick one (the character has no skin file of its own)";

                    return;
                }

                if (!dissolve(key, dynLink, last, from, p))
                {
                    return;
                }

                status = same ? "From and To are the SAME picture - pick a different To skin" : "dissolving " + (int) (p * 100) + "%";

                want = dynLink;
            }
        }

        step = "set-texture";
        if (want != null && !want.equals(form.texture.get()))
        {
            form.texture.setRuntimeValue(want);
        }

        if (last == null || (now - last.tick.get()) / Math.max(1, last.duration.get()) >= 1F)
        {
            status = "idle: skin = " + want;
        }
    }

    private static Img pixels(Link link)
    {
        String k = String.valueOf(link);
        Img img = cache.get(k);

        if (img != null)
        {
            return img;
        }

        try
        {
            Pixels px = BBSModClient.getTextures().getPixels(link);

            if (px == null)
            {
                status = "skin not found: " + link;

                return null;
            }

            int w = px.width, h = px.height;
            float[] data = new float[w * h * 4];

            for (int y = 0; y < h; y++)
            {
                for (int x = 0; x < w; x++)
                {
                    Color c = px.getColor(x, y);
                    int i = (y * w + x) * 4;

                    data[i] = c.r;
                    data[i + 1] = c.g;
                    data[i + 2] = c.b;
                    data[i + 3] = c.a;
                }
            }

            img = new Img(data, w, h);
            cache.put(k, img);

            return img;
        }
        catch (Throwable t)
        {
            status = "cannot read skin " + link + ": " + t;

            return null;
        }
    }

    private static float hash(int x, int y, int seed)
    {
        int h = x * 374761393 + y * 668265263 + seed * 1274126177;

        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;

        return (h & 0xFFFFFF) / (float) 0x1000000;
    }

    private static boolean dissolve(String key, Link dynLink, SkinClip c, Link from, float p)
    {
        step = "read-from";
        Img ia = pixels(from);
        step = "read-to";
        Img ib = pixels(c.toLink());

        if (ia == null || ib == null)
        {
            return false;
        }

        float[] A = ia.d, B = ib.d;
        String sk = from + "|" + c.toLink();

        if (!sk.equals(sameKey))
        {
            sameKey = sk;
            same = ia.w == ib.w && ia.h == ib.h && java.util.Arrays.equals(A, B);
        }

        int[] sb = {ib.w, ib.h};
        int w = ia.w, h = ia.h;

        String sig = from + "|" + c.toLink() + "|" + (int) (p * 1000F) + "|" + c.tween.get() + c.block.get() + c.spread.get() + c.originX.get() + c.originY.get()
            + c.seed.get() + c.flash.get() + c.flashColor.get() + c.flashWidth.get() + c.emission.get() + c.emissionPct.get();
        Texture tex = dyn.get(key);

        if (tex != null && tex.width == w && tex.height == h && sig.equals(lastSig.get(key)))
        {
            return true;
        }

        step = "build";
        int bs = Math.max(1, c.block.get());
        float spread = c.spread.get();
        float ox = c.originX.get(), oy = c.originY.get();
        float fw = Math.max(0.02F, c.flashWidth.get());
        boolean flash = c.flash.get() && c.tween.get() == 1;
        float bright = c.emission.get() ? c.emissionPct.get() / 100F : 0.6F;
        int fc = c.flashColor.get();
        float fr = ((fc >> 16) & 255) / 255F * bright, fg = ((fc >> 8) & 255) / 255F * bright, fb = (fc & 255) / 255F * bright;
        float q = p * (1F + (flash ? fw : 0F));
        float smooth = p * p * (3F - 2F * p);
        /* a fresh buffer every time: BBS frees the buffer itself when it uploads it, so it cannot be reused */
        Pixels out = Pixels.fromSize(w, h);

        Color col = new Color();

        for (int y = 0; y < h; y++)
        {
            for (int x = 0; x < w; x++)
            {
                int i = (y * w + x) * 4;
                int bx = Math.min(sb[0] - 1, x * sb[0] / w), by = Math.min(sb[1] - 1, y * sb[1] / h);
                int j = (by * sb[0] + bx) * 4;
                float r, g, b, al;

                if (c.tween.get() == 0)
                {
                    r = A[i] + (B[j] - A[i]) * smooth;
                    g = A[i + 1] + (B[j + 1] - A[i + 1]) * smooth;
                    b = A[i + 2] + (B[j + 2] - A[i + 2]) * smooth;
                    al = A[i + 3] + (B[j + 3] - A[i + 3]) * smooth;
                }
                else
                {
                    int cx = x / bs, cy = y / bs;
                    float rnd = hash(cx, cy, c.seed.get());
                    float dx = (cx * bs + bs * 0.5F) / w - ox, dy = (cy * bs + bs * 0.5F) / h - oy;
                    float d = Math.min(1F, (float) Math.sqrt(dx * dx + dy * dy) / 1.4142F);
                    float th = rnd * (1F - spread) + d * spread;
                    float s = q - th;

                    if (s < 0F)
                    {
                        r = A[i]; g = A[i + 1]; b = A[i + 2]; al = A[i + 3];
                    }
                    else if (flash && s < fw)
                    {
                        float k = 1F - s / fw;

                        r = B[j] * (1F - k) + fr * k;
                        g = B[j + 1] * (1F - k) + fg * k;
                        b = B[j + 2] * (1F - k) + fb * k;
                        al = Math.max(B[j + 3], A[i + 3] * k);
                    }
                    else
                    {
                        r = B[j]; g = B[j + 1]; b = B[j + 2]; al = B[j + 3];
                    }
                }

                /* BBS's Color read/write swap green and blue in this round trip (yellow came out magenta), so swap them back */
                out.setColor(x, y, col.set(Math.min(1F, r), Math.min(1F, b), Math.min(1F, g), al));
            }
        }

        step = "upload";

        try
        {
            out.rewindBuffer();

            if (tex == null || tex.width != w || tex.height != h)
            {
                if (tex != null)
                {
                    BBSModClient.getTextures().textures.remove(dynLink);
                    tex.delete();
                }

                tex = Texture.textureFromPixels(out, 9728);
                tex.setClearable(false);
                tex.width = w;
                tex.height = h;
                dyn.put(key, tex);
                BBSModClient.getTextures().textures.put(dynLink, tex);
            }
            else
            {
                tex.bind();
                tex.updateTexture(out);
                tex.unbind();
            }

            lastSig.put(key, sig);
        }
        finally
        {
            /* free it only if BBS did not already do it */
            if (out.getBuffer() != null)
            {
                out.delete();
            }
        }

        return true;
    }
}
