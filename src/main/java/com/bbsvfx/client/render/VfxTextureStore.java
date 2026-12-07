package com.bbsvfx.client.render;

import com.bbsvfx.BBSVfxAddon;
import com.bbsvfx.vfx.loader.UnityYamlParser;
import com.bbsvfx.vfx.model.VfxMaterialDef;
import com.mojang.blaze3d.systems.RenderSystem;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.graphics.texture.Texture;
import mchorse.bbs_mod.graphics.texture.TextureManager;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.utils.resources.Pixels;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Loads, caches, and binds VFX textures safely for both Vanilla and Iris shader pipelines.
 */
public final class VfxTextureStore
{
    private static final int MAX_VFX_TEXTURE_DIM = 512;
    private static final Map<String, Link> CACHE = new HashMap<>();
    private static final Map<String, Texture> OWNED = new HashMap<>();

    private VfxTextureStore()
    {}

    public static Texture resolveAndBind(VfxMaterialDef mat)
    {
        if (mat == null)
        {
            return resolveAndBind((String) null);
        }
        if (mat.lutTextureSource == null || mat.lutTextureSource.isEmpty())
        {
            return resolveAndBind(mat.textureSource);
        }

        String lutKey = mat.textureSource + "|lut=" + mat.lutTextureSource + "|" + mat.zapLut
            + "|" + mat.lutAmplitude + "|" + mat.lutOffset + "|" + mat.textureMultiply;
        Texture cached = getCachedIfValid(lutKey);
        if (cached != null)
        {
            bindTexture(cached);
            return cached;
        }

        Texture loaded = null;
        try
        {
            Pixels mainPx = decodeSourcePixels(mat.textureSource);
            Pixels lutPx = decodeSourcePixels(mat.lutTextureSource);
            if (mainPx != null && lutPx != null)
            {
                Pixels mapped = applyLutRamp(downsampleIfNeeded(mainPx), lutPx, mat);
                lutPx.delete();
                loaded = Texture.textureFromPixels(mapped, GL11.GL_LINEAR);
                loaded.bind();
                loaded.generateMipmap();
                loaded.setParameter(GL30.GL_TEXTURE_MAX_LEVEL, 4);
                loaded.setParameter(GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
                loaded.setParameter(GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
                loaded.setWrap(GL11.GL_REPEAT);
                loaded.unbind();
                registerTexture(lutKey, loaded);
            }
            else
            {
                if (mainPx != null) mainPx.delete();
                if (lutPx != null) lutPx.delete();
            }
        }
        catch (Exception e)
        {
            BBSVfxAddon.LOGGER.warn("Failed applying LUT texture {}: {}", lutKey, e.getMessage());
        }

        if (loaded == null)
        {
            return resolveAndBind(mat.textureSource);
        }

        bindTexture(loaded);
        return loaded;
    }

    public static Texture resolveAndBind(String source)
    {
        Texture tex = getOrLoad(source);
        if (tex == null || !tex.isValid())
        {
            tex = getOrLoad("bbsvfx:procedural/glow");
        }

        if (tex != null && tex.isValid())
        {
            bindTexture(tex);
        }

        return tex;
    }

    private static void bindTexture(Texture tex)
    {
        RenderSystem.setShaderTexture(0, tex.id);
        BBSModClient.getTextures().bindTexture(tex);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        RenderSystem.bindTexture(tex.id);
    }

    private static Texture getCachedIfValid(String key)
    {
        Link cachedLink = CACHE.get(key);
        TextureManager tm = BBSModClient.getTextures();
        if (cachedLink != null && tm != null)
        {
            Texture existing = tm.textures.get(cachedLink);
            if (existing != null && existing.isValid())
            {
                return existing;
            }
        }
        return null;
    }

    private static void registerTexture(String key, Texture loaded)
    {
        TextureManager tm = BBSModClient.getTextures();
        String keyHash = Integer.toHexString(key.hashCode());
        Link link = Link.create("bbsvfx:vfx_tex/" + keyHash);
        CACHE.put(key, link);
        OWNED.put(key, loaded);
        if (tm != null)
        {
            tm.textures.put(link, loaded);
        }
    }

    public static void preloadLinearIcon(Link link, String resourcePath)
    {
        if (!RenderSystem.isOnRenderThread())
        {
            return;
        }

        TextureManager tm = BBSModClient.getTextures();
        if (tm == null || link == null || resourcePath == null)
        {
            return;
        }

        try (InputStream in = VfxTextureStore.class.getClassLoader().getResourceAsStream(resourcePath))
        {
            if (in == null)
            {
                return;
            }

            Texture existing = tm.textures.remove(link);
            if (existing != null && existing.isValid())
            {
                existing.delete();
            }

            Pixels px = Pixels.fromPNGStream(in);
            Texture loaded = Texture.textureFromPixels(px, GL11.GL_LINEAR);
            loaded.bind();
            loaded.generateMipmap();
            loaded.setParameter(GL30.GL_TEXTURE_MAX_LEVEL, 4);
            loaded.setParameter(GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            loaded.setParameter(GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            loaded.setWrap(GL12.GL_CLAMP_TO_EDGE);
            loaded.unbind();
            tm.textures.put(link, loaded);
        }
        catch (Exception e)
        {
            BBSVfxAddon.LOGGER.warn("Failed preloading custom icon {}: {}", resourcePath, e.getMessage());
        }
    }

    public static void clear()
    {
        TextureManager tm = BBSModClient.getTextures();

        for (Map.Entry<String, Link> entry : CACHE.entrySet())
        {
            if (tm != null)
            {
                tm.textures.remove(entry.getValue());
            }
        }

        for (Texture tex : OWNED.values())
        {
            if (tex != null && tex.isValid())
            {
                tex.delete();
            }
        }

        CACHE.clear();
        OWNED.clear();
    }

    private static Texture getOrLoad(String source)
    {
        if (source == null || source.isEmpty())
        {
            source = "bbsvfx:procedural/glow";
        }

        Link cachedLink = CACHE.get(source);
        TextureManager tm = BBSModClient.getTextures();

        if (cachedLink != null && tm != null)
        {
            Texture existing = tm.textures.get(cachedLink);
            if (existing != null && existing.isValid())
            {
                return existing;
            }
        }

        Texture loaded = null;

        try
        {
            if (source.startsWith("bbsvfx:procedural/"))
            {
                Pixels px = generateProcedural(source);
                loaded = Texture.textureFromPixels(px, GL11.GL_LINEAR);
                loaded.bind();
                loaded.setWrap(GL12.GL_CLAMP_TO_EDGE);
                loaded.unbind();
            }
            else if (source.startsWith("bbsvfx:"))
            {
                String rel = source.substring("bbsvfx:".length());
                try (InputStream in = VfxTextureStore.class.getClassLoader().getResourceAsStream("assets/bbsvfx/" + rel))
                {
                    if (in != null)
                    {
                        loaded = uploadNormalizedTexture(Pixels.fromPNGStream(in), GL11.GL_REPEAT, false);
                    }
                }
            }
            else
            {
                Path disk = Path.of(source);
                if (Files.isRegularFile(disk))
                {
                    boolean grayscaleAlpha = usesUnityGrayscaleAlpha(disk);
                    String lower = disk.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (lower.endsWith(".tif") || lower.endsWith(".tiff"))
                    {
                        Pixels tiffPx = loadTiffPixels(disk);
                        if (tiffPx != null)
                        {
                            loaded = uploadNormalizedTexture(tiffPx, GL11.GL_REPEAT, grayscaleAlpha);
                        }
                    }
                    else
                    {
                        try (InputStream in = Files.newInputStream(disk))
                        {
                            loaded = uploadNormalizedTexture(Pixels.fromPNGStream(in), GL11.GL_REPEAT, grayscaleAlpha);
                        }
                    }
                }
            }
        }
        catch (Exception e)
        {
            BBSVfxAddon.LOGGER.warn("Failed loading VFX texture {} (caching fallback): {}", source, e.getMessage());
        }

        if (loaded == null)
        {
            if (!"bbsvfx:procedural/glow".equals(source))
            {
                Texture fallback = getOrLoad("bbsvfx:procedural/glow");
                Link fallbackLink = CACHE.get("bbsvfx:procedural/glow");
                if (fallbackLink != null)
                {
                    CACHE.put(source, fallbackLink);
                }
                return fallback;
            }
            return null;
        }

        String keyHash = Integer.toHexString(source.hashCode());
        Link link = Link.create("bbsvfx:vfx_tex/" + keyHash);

        CACHE.put(source, link);
        OWNED.put(source, loaded);

        if (tm != null)
        {
            tm.textures.put(link, loaded);
        }

        return loaded;
    }

    private static Pixels generateProcedural(String id)
    {
        int size = 64;
        Pixels px = Pixels.fromSize(size, size);
        float half = (size - 1) * 0.5F;

        for (int y = 0; y < size; y++)
        {
            for (int x = 0; x < size; x++)
            {
                float nx = (x - half) / half;
                float ny = (y - half) / half;
                float dist = (float) Math.sqrt(nx * nx + ny * ny);
                float alpha;

                if (id.endsWith("/ring"))
                {
                    float ring = Math.max(0F, 1F - Math.abs(dist - 0.78F) * 5.2F);
                    alpha = Math.min(1F, ring * ring);
                }
                else if (id.endsWith("/spark"))
                {
                    float radial = Math.max(0F, 1F - dist);
                    float cross = Math.max(
                        Math.max(0F, 1F - Math.abs(nx) * 6F) * radial,
                        Math.max(0F, 1F - Math.abs(ny) * 6F) * radial
                    );
                    alpha = Math.min(1F, radial * radial * 0.8F + cross * 0.7F);
                }
                else
                {
                    float falloff = Math.max(0F, 1F - dist);
                    alpha = falloff * falloff;
                }

                px.color.set(1F, 1F, 1F, Math.max(0F, Math.min(1F, alpha)));
                px.setColor(x, y, px.color);
            }
        }

        px.rewindBuffer();
        return px;
    }

    private static Pixels decodeSourcePixels(String source)
    {
        if (source == null || source.isEmpty())
        {
            return null;
        }
        try
        {
            if (source.startsWith("bbsvfx:procedural/"))
            {
                return generateProcedural(source);
            }
            if (source.startsWith("bbsvfx:"))
            {
                String rel = source.substring("bbsvfx:".length());
                try (InputStream in = VfxTextureStore.class.getClassLoader().getResourceAsStream("assets/bbsvfx/" + rel))
                {
                    return in != null ? Pixels.fromPNGStream(in) : null;
                }
            }
            Path disk = Path.of(source);
            if (Files.isRegularFile(disk))
            {
                String lower = disk.getFileName().toString().toLowerCase(Locale.ROOT);
                if (lower.endsWith(".tif") || lower.endsWith(".tiff"))
                {
                    return loadTiffPixels(disk);
                }
                try (InputStream in = Files.newInputStream(disk))
                {
                    return Pixels.fromPNGStream(in);
                }
            }
        }
        catch (Exception ignored)
        {}
        return null;
    }

    private static Pixels applyLutRamp(Pixels mainPx, Pixels lutPx, VfxMaterialDef mat)
    {
        if (mainPx == null || lutPx == null || lutPx.width <= 0 || lutPx.height <= 0 || mainPx.bits < 3 || lutPx.bits < 3)
        {
            return mainPx;
        }

        int w = mainPx.width;
        int h = mainPx.height;
        int count = w * h;
        int sStride = mainPx.bits;
        int lStride = lutPx.bits;
        int lutRow = (lutPx.height / 2) * lutPx.width;
        int lutMaxX = lutPx.width - 1;

        ByteBuffer srcBuf = mainPx.getBuffer();
        ByteBuffer lutBuf = lutPx.getBuffer();
        Pixels out = Pixels.fromSize(w, h);
        ByteBuffer dstBuf = out.getBuffer();

        for (int i = 0; i < count; i++)
        {
            int sOff = i * sStride;
            int r = srcBuf.get(sOff) & 0xFF;
            int g = srcBuf.get(sOff + 1) & 0xFF;
            int b = srcBuf.get(sOff + 2) & 0xFF;
            int srcA = sStride == 4 ? (srcBuf.get(sOff + 3) & 0xFF) : 255;

            int intensity = mat.zapLut ? g : Math.max(r, Math.max(g, b));
            float t = intensity / 255.0F;
            float lutCoord = Math.max(0F, Math.min(1F, t * mat.lutAmplitude + mat.lutOffset));
            int lx = Math.round(lutCoord * lutMaxX);
            int row = mat.zapLut ? Math.round((1F - lutCoord) * (lutPx.height - 1)) * lutPx.width : lutRow;
            int lOff = (row + lx) * lStride;

            int lr = lutBuf.get(lOff) & 0xFF;
            int lg = lutBuf.get(lOff + 1) & 0xFF;
            int lb = lutBuf.get(lOff + 2) & 0xFF;
            int la = lStride == 4 ? (lutBuf.get(lOff + 3) & 0xFF) : 255;

            int outA = Math.min(255, Math.round(intensity * (srcA / 255F) * (la > 8 ? la / 255F : 1F)));
            float gain = 1F - mat.textureMultiply + mat.textureMultiply * t;
            int dOff = i * 4;
            dstBuf.put(dOff, (byte) Math.round(lr * gain));
            dstBuf.put(dOff + 1, (byte) Math.round(lg * gain));
            dstBuf.put(dOff + 2, (byte) Math.round(lb * gain));
            dstBuf.put(dOff + 3, (byte) outA);
        }

        mainPx.delete();
        out.rewindBuffer();
        return out;
    }

    private static Pixels loadTiffPixels(Path file)
    {
        try (InputStream in = Files.newInputStream(file))
        {
            BufferedImage img = ImageIO.read(in);
            if (img == null || img.getWidth() <= 0 || img.getHeight() <= 0)
            {
                return null;
            }

            int srcW = img.getWidth();
            int srcH = img.getHeight();
            int[] argb = img.getRGB(0, 0, srcW, srcH, null, 0, srcW);
            Pixels px = Pixels.fromSize(srcW, srcH);
            ByteBuffer dst = px.getBuffer();

            for (int i = 0; i < argb.length; i++)
            {
                int c = argb[i];
                int off = i * 4;
                dst.put(off, (byte) ((c >>> 16) & 0xFF));
                dst.put(off + 1, (byte) ((c >>> 8) & 0xFF));
                dst.put(off + 2, (byte) (c & 0xFF));
                dst.put(off + 3, (byte) ((c >>> 24) & 0xFF));
            }
            px.rewindBuffer();
            return px;
        }
        catch (Exception e)
        {
            BBSVfxAddon.LOGGER.warn("Failed decoding TIFF texture {}: {}", file.getFileName(), e.getMessage());
            return null;
        }
    }

    private static Pixels downsampleIfNeeded(Pixels src)
    {
        if (src == null || (src.width <= MAX_VFX_TEXTURE_DIM && src.height <= MAX_VFX_TEXTURE_DIM) || (src.bits != 3 && src.bits != 4))
        {
            return src;
        }

        float scale = Math.min((float) MAX_VFX_TEXTURE_DIM / src.width, (float) MAX_VFX_TEXTURE_DIM / src.height);
        int dstW = Math.max(1, Math.round(src.width * scale));
        int dstH = Math.max(1, Math.round(src.height * scale));
        Pixels dstPx = Pixels.fromSize(dstW, dstH);
        ByteBuffer srcBuf = src.getBuffer();
        ByteBuffer dstBuf = dstPx.getBuffer();
        int stride = src.bits;

        for (int y = 0; y < dstH; y++)
        {
            int sy0 = Math.min(src.height - 1, (y * src.height) / dstH);
            int sy1 = Math.max(sy0 + 1, Math.min(src.height, ((y + 1) * src.height + dstH - 1) / dstH));
            for (int x = 0; x < dstW; x++)
            {
                int sx0 = Math.min(src.width - 1, (x * src.width) / dstW);
                int sx1 = Math.max(sx0 + 1, Math.min(src.width, ((x + 1) * src.width + dstW - 1) / dstW));
                int aSum = 0;
                int wr = 0;
                int wg = 0;
                int wb = 0;
                int rr = 0;
                int rg = 0;
                int rb = 0;
                int total = 0;

                for (int sy = sy0; sy < sy1; sy++)
                {
                    int row = sy * src.width;
                    for (int sx = sx0; sx < sx1; sx++)
                    {
                        int sOff = (row + sx) * stride;
                        int r = srcBuf.get(sOff) & 0xFF;
                        int g = srcBuf.get(sOff + 1) & 0xFF;
                        int b = srcBuf.get(sOff + 2) & 0xFF;
                        int a = stride == 4 ? (srcBuf.get(sOff + 3) & 0xFF) : 255;
                        aSum += a;
                        wr += r * a;
                        wg += g * a;
                        wb += b * a;
                        rr += r;
                        rg += g;
                        rb += b;
                        total++;
                    }
                }

                int dOff = (y * dstW + x) * 4;
                int avgA = Math.min(255, Math.round((float) aSum / Math.max(1, total)));
                int outR = aSum > 0 ? Math.min(255, Math.round((float) wr / aSum)) : Math.min(255, rr / Math.max(1, total));
                int outG = aSum > 0 ? Math.min(255, Math.round((float) wg / aSum)) : Math.min(255, rg / Math.max(1, total));
                int outB = aSum > 0 ? Math.min(255, Math.round((float) wb / aSum)) : Math.min(255, rb / Math.max(1, total));
                dstBuf.put(dOff, (byte) outR);
                dstBuf.put(dOff + 1, (byte) outG);
                dstBuf.put(dOff + 2, (byte) outB);
                dstBuf.put(dOff + 3, (byte) avgA);
            }
        }

        src.delete();
        dstPx.rewindBuffer();
        return dstPx;
    }

    static boolean usesUnityGrayscaleAlpha(Path texture)
    {
        Path meta = texture.resolveSibling(texture.getFileName() + ".meta");
        if (!Files.isRegularFile(meta))
        {
            return false;
        }
        try
        {
            Object importer = UnityYamlParser.parseMetadata(meta).get("TextureImporter");
            return importer instanceof Map<?, ?> settings
                && ("2".equals(String.valueOf(settings.get("alphaUsage")))
                    || "1".equals(String.valueOf(settings.get("grayScaleToAlpha"))));
        }
        catch (java.io.IOException ignored)
        {
            return false;
        }
    }

    private static Texture uploadNormalizedTexture(Pixels raw, int wrapMode, boolean grayscaleAlpha)
    {
        Pixels sized = downsampleIfNeeded(grayscaleAlpha ? applyGrayscaleAlpha(raw) : raw);
        Pixels normalized = grayscaleAlpha ? sized : normalizeBlackBackgroundAlpha(sized);
        bleedTransparentEdgeRgb(normalized);
        Texture loaded = Texture.textureFromPixels(normalized, GL11.GL_LINEAR);
        loaded.bind();
        loaded.generateMipmap();
        loaded.setParameter(GL30.GL_TEXTURE_MAX_LEVEL, 4);
        loaded.setParameter(GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        loaded.setParameter(GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        loaded.setWrap(wrapMode);
        loaded.unbind();
        return loaded;
    }

    static Pixels applyGrayscaleAlpha(Pixels source)
    {
        if (source.bits != 3 && source.bits != 4)
        {
            return source;
        }
        Pixels result = Pixels.fromSize(source.width, source.height);
        ByteBuffer input = source.getBuffer();
        ByteBuffer output = result.getBuffer();
        for (int i = 0; i < source.width * source.height; i++)
        {
            int index = i * source.bits;
            byte red = input.get(index);
            byte green = input.get(index + 1);
            byte blue = input.get(index + 2);
            int alpha = Math.round(0.299F * (red & 255) + 0.587F * (green & 255) + 0.114F * (blue & 255));
            int dest = i * 4;
            output.put(dest, red);
            output.put(dest + 1, green);
            output.put(dest + 2, blue);
            output.put(dest + 3, (byte) alpha);
        }
        source.delete();
        result.rewindBuffer();
        return result;
    }

    /**
     * Fills RGB of fully-transparent (A <= 4) texels next to bright sprites using neighbor RGB so
     * bilinear filtering and mipmaps do not bleed black fringes into soft alpha smoke edges.
     */
    private static void bleedTransparentEdgeRgb(Pixels src)
    {
        if (src == null || src.bits != 4 || src.width <= 2 || src.height <= 2)
        {
            return;
        }

        int w = src.width;
        int h = src.height;
        int count = w * h;
        ByteBuffer buf = src.getBuffer();

        long opaqueMaxSum = 0L;
        int opaqueCount = 0;
        boolean hasDarkZeroAlpha = false;

        for (int i = 0; i < count; i++)
        {
            int off = i * 4;
            int r = buf.get(off) & 0xFF;
            int g = buf.get(off + 1) & 0xFF;
            int b = buf.get(off + 2) & 0xFF;
            int a = buf.get(off + 3) & 0xFF;
            int m = Math.max(r, Math.max(g, b));

            if (a > 20)
            {
                opaqueMaxSum += m;
                opaqueCount++;
            }
            else if (a <= 8 && m < 24)
            {
                hasDarkZeroAlpha = true;
            }
        }

        if (!hasDarkZeroAlpha || opaqueCount == 0 || (opaqueMaxSum / opaqueCount) < 40L)
        {
            src.rewindBuffer();
            return;
        }

        byte[] copy = new byte[count * 4];
        buf.position(0);
        buf.get(copy);

        for (int pass = 0; pass < 3; pass++)
        {
            boolean changed = false;
            byte[] next = copy.clone();

            for (int y = 0; y < h; y++)
            {
                int y0 = Math.max(0, y - 1);
                int y1 = Math.min(h - 1, y + 1);
                for (int x = 0; x < w; x++)
                {
                    int off = (y * w + x) * 4;
                    int a = copy[off + 3] & 0xFF;
                    int r = copy[off] & 0xFF;
                    int g = copy[off + 1] & 0xFF;
                    int b = copy[off + 2] & 0xFF;

                    if (a > 4 || Math.max(r, Math.max(g, b)) >= 24)
                    {
                        continue;
                    }

                    int sumR = 0, sumG = 0, sumB = 0, hits = 0;
                    int x0 = Math.max(0, x - 1);
                    int x1 = Math.min(w - 1, x + 1);

                    for (int ny = y0; ny <= y1; ny++)
                    {
                        for (int nx = x0; nx <= x1; nx++)
                        {
                            int nOff = (ny * w + nx) * 4;
                            int na = copy[nOff + 3] & 0xFF;
                            int nr = copy[nOff] & 0xFF;
                            int ng = copy[nOff + 1] & 0xFF;
                            int nb = copy[nOff + 2] & 0xFF;
                            if (na > 8 || Math.max(nr, Math.max(ng, nb)) >= 24)
                            {
                                sumR += nr;
                                sumG += ng;
                                sumB += nb;
                                hits++;
                            }
                        }
                    }

                    if (hits > 0)
                    {
                        next[off] = (byte) (sumR / hits);
                        next[off + 1] = (byte) (sumG / hits);
                        next[off + 2] = (byte) (sumB / hits);
                        changed = true;
                    }
                }
            }

            copy = next;
            if (!changed)
            {
                break;
            }
        }

        buf.position(0);
        buf.put(copy);
        src.rewindBuffer();
    }

    /**
     * Converts opaque additive-on-black PNG textures (no alpha channel or solid A=255 everywhere)
     * into smooth feathered RGBA textures so they render without black boxes under both
     * alpha/dark-tint blending and Iris shaderpacks.
     */
    private static Pixels normalizeBlackBackgroundAlpha(Pixels src)
    {
        if (src == null || (src.bits != 3 && src.bits != 4) || src.width <= 0 || src.height <= 0)
        {
            return src;
        }

        ByteBuffer buf = src.getBuffer();
        int count = src.width * src.height;
        int stride = src.bits;

        boolean hasTransparency = false;
        if (stride == 4)
        {
            for (int i = 0; i < count; i++)
            {
                int a = buf.get(i * 4 + 3) & 0xFF;
                if (a < 248)
                {
                    hasTransparency = true;
                    break;
                }
            }
        }

        if (hasTransparency)
        {
            src.rewindBuffer();
            return src;
        }

        /* Verify corners look like dark/black backdrop before keying luminance */
        int maxCornerLuma = 0;
        int[] cornerIdx = {
            0,
            src.width - 1,
            (src.height - 1) * src.width,
            count - 1
        };
        for (int idx : cornerIdx)
        {
            int off = idx * stride;
            int r = buf.get(off) & 0xFF;
            int g = buf.get(off + 1) & 0xFF;
            int b = buf.get(off + 2) & 0xFF;
            maxCornerLuma = Math.max(maxCornerLuma, Math.max(r, Math.max(g, b)));
        }

        if (maxCornerLuma > 36)
        {
            src.rewindBuffer();
            return src;
        }

        Pixels out = Pixels.fromSize(src.width, src.height);
        ByteBuffer dst = out.getBuffer();

        for (int i = 0; i < count; i++)
        {
            int sOff = i * stride;
            int r = buf.get(sOff) & 0xFF;
            int g = buf.get(sOff + 1) & 0xFF;
            int b = buf.get(sOff + 2) & 0xFF;
            int maxRgb = Math.max(r, Math.max(g, b));

            int a = maxRgb == 0 ? 0 : Math.min(255, (int) Math.round(Math.pow(maxRgb / 255.0D, 0.85D) * 255.0D));
            int outR = 0;
            int outG = 0;
            int outB = 0;

            if (maxRgb > 0)
            {
                float inv = 255F / maxRgb;
                outR = Math.min(255, Math.round(r * inv));
                outG = Math.min(255, Math.round(g * inv));
                outB = Math.min(255, Math.round(b * inv));
            }

            int dOff = i * 4;
            dst.put(dOff, (byte) outR);
            dst.put(dOff + 1, (byte) outG);
            dst.put(dOff + 2, (byte) outB);
            dst.put(dOff + 3, (byte) a);
        }

        src.delete();
        out.rewindBuffer();
        return out;
    }
}
