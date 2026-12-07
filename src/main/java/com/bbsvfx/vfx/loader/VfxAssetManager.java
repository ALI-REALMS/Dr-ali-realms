package com.bbsvfx.vfx.loader;

import com.bbsvfx.BBSVfxAddon;
import com.bbsvfx.vfx.VfxCatalog;
import com.bbsvfx.vfx.VfxEffectMeta;
import com.bbsvfx.vfx.model.VfxEffectDef;
import com.bbsvfx.vfx.model.VfxEmitterDef;
import com.bbsvfx.vfx.model.VfxMaterialDef;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Loads and indexes all available VFX definitions from {@code <gameDir>/bbs/vfx},
 * {@code <configDir>/bbs/vfx}, and an optional Unity Assets folder, and manages safe
 * Trash / Restore / Permanent Delete and Duplication.
 */
public final class VfxAssetManager
{
    public record TrashEntry(
        String id,
        String displayName,
        String category,
        String scope,
        String sourcePath,
        String customPath,
        String trashFileName,
        boolean customOnly,
        long deletedAtMs
    ) {}

    private static final Gson TRASH_GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Pattern META_GUID = Pattern.compile("(?m)^guid:\\s*([0-9a-fA-F]{32})\\s*$");
    private static final Map<String, VfxEffectDef> EFFECTS = new LinkedHashMap<>();
    private static final Map<String, Path> CUSTOM_FILES = new LinkedHashMap<>();
    private static final Map<String, Path> SOURCE_FILES = new LinkedHashMap<>();
    private static final Map<String, TrashEntry> TRASH_ENTRIES = new LinkedHashMap<>();
    private static final Set<String> PERMANENTLY_DELETED = new LinkedHashSet<>();
    private static final Map<String, UnityRuntimePack.Preset> RUNTIME = new LinkedHashMap<>();
    private static final Set<String> DISCOVERED_TEXTURES = new LinkedHashSet<>();
    private static final Set<String> DISCOVERED_MESHES = new LinkedHashSet<>();

    private static String extraUnityFolder = "";

    private VfxAssetManager()
    {}

    public static void setExtraUnityFolder(String path)
    {
        extraUnityFolder = path == null ? "" : path.trim();
    }

    private static Path resolveConfigDir()
    {
        try
        {
            return FabricLoader.getInstance().getConfigDir();
        }
        catch (Throwable t)
        {
            return Path.of("config");
        }
    }

    private static Path resolveGameDir()
    {
        try
        {
            return FabricLoader.getInstance().getGameDir();
        }
        catch (Throwable t)
        {
            return Path.of(".");
        }
    }

    public static Path getCustomVfxFolder()
    {
        return resolveConfigDir().resolve("bbs").resolve("vfx").resolve("custom");
    }

    public static Path getTrashFolder()
    {
        return resolveConfigDir().resolve("bbs").resolve("vfx").resolve("trash");
    }

    public static Path getVfxFolder()
    {
        if (!extraUnityFolder.isEmpty())
        {
            Path p = Path.of(extraUnityFolder);
            if (Files.isDirectory(p)) return p;
        }
        Path gameVfx = resolveGameDir().resolve("bbs").resolve("vfx");
        if (Files.isDirectory(gameVfx)) return gameVfx;
        Path cfgVfx = resolveConfigDir().resolve("bbs").resolve("vfx");
        try { Files.createDirectories(cfgVfx); } catch (IOException ignored) {}
        return cfgVfx;
    }

    public static synchronized void reloadAll()
    {
        EFFECTS.clear();
        CUSTOM_FILES.clear();
        SOURCE_FILES.clear();
        RUNTIME.clear();
        DISCOVERED_TEXTURES.clear();
        DISCOVERED_MESHES.clear();
        loadTrashState();

        List<Path> roots = new ArrayList<>();
        Path gameDir = resolveGameDir();
        roots.add(gameDir.resolve("bbs").resolve("vfx"));
        roots.add(resolveConfigDir().resolve("bbs").resolve("vfx"));

        if (!extraUnityFolder.isEmpty())
        {
            roots.add(Path.of(extraUnityFolder));
        }

        for (Path root : roots)
        {
            if (Files.isDirectory(root))
            {
                scanUnityFolder(root);
            }
        }

        for (Path root : roots)
        {
            if (Files.isDirectory(root))
            {
                scanJsonFolder(root);
            }
        }

        syncCatalogFromEffects();

        BBSVfxAddon.LOGGER.info("Loaded {} Unity VFX effects into BBS VFX catalog ({} in Trash).", EFFECTS.size(), TRASH_ENTRIES.size());
    }

    private static void syncCatalogFromEffects()
    {
        List<VfxEffectMeta> metas = new ArrayList<>(EFFECTS.size());
        for (VfxEffectDef def : EFFECTS.values())
        {
            metas.add(def.meta);
        }
        VfxCatalog.clearDynamicAndReseed(metas);
    }

    public static synchronized UnityRuntimePack.Preset getRuntimePreset(String id)
    {
        return RUNTIME.get(id);
    }

    public static synchronized VfxEffectDef get(String id)
    {
        if (EFFECTS.isEmpty())
        {
            reloadAll();
        }
        return id == null ? null : EFFECTS.get(id);
    }

    private static void scanUnityFolder(Path root)
    {
        Map<String, Path> guidIndex = new HashMap<>();

        try (Stream<Path> walk = Files.walk(root))
        {
            walk.filter(Files::isRegularFile).forEach((file) ->
            {
                String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                if (name.endsWith(".png") || name.endsWith(".tif") || name.endsWith(".tiff"))
                {
                    DISCOVERED_TEXTURES.add(file.toAbsolutePath().toString());
                }
                else if (name.endsWith(".fbx") || name.endsWith(".obj"))
                {
                    DISCOVERED_MESHES.add(file.toAbsolutePath().toString());
                }
                else if (name.endsWith(".meta"))
                {
                    try
                    {
                        String text = Files.readString(file, StandardCharsets.UTF_8);
                        Matcher m = META_GUID.matcher(text);
                        if (m.find())
                        {
                            String assetPathStr = file.toString();
                            Path assetFile = Path.of(assetPathStr.substring(0, assetPathStr.length() - 5));
                            if (Files.exists(assetFile))
                            {
                                guidIndex.put(m.group(1).toLowerCase(Locale.ROOT), assetFile);
                            }
                        }
                    }
                    catch (IOException ignored)
                    {}
                }
            });
        }
        catch (IOException e)
        {
            BBSVfxAddon.LOGGER.warn("Failed indexing .meta files under {}", root, e);
            return;
        }

        Path trashDir = getTrashFolder().toAbsolutePath().normalize();
        try (Stream<Path> walk = Files.walk(root))
        {
            walk.filter(Files::isRegularFile)
                .filter((p) -> !p.toAbsolutePath().normalize().startsWith(trashDir))
                .filter((p) -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".prefab"))
                .forEach((prefab) ->
                {
                    try
                    {
                        Path rel = root.relativize(prefab);
                        String relStr = rel.toString().replace('\\', '/');
                        String rawName = prefab.getFileName().toString();
                        String displayName = rawName.substring(0, rawName.length() - ".prefab".length());
                        String id = "bbsvfx:unity/" + relStr.substring(0, relStr.length() - ".prefab".length())
                            .toLowerCase(Locale.ROOT)
                            .replace(' ', '_');
                        String category = inferCategory(relStr);
                        String scope = inferScope(relStr, category);

                        SOURCE_FILES.put(id, prefab);
                        if (TRASH_ENTRIES.containsKey(id) || PERMANENTLY_DELETED.contains(id))
                        {
                            return;
                        }

                        VfxEffectDef def = UnityPrefabConverter.convertPrefab(prefab, id, displayName, scope, category, guidIndex);
                        if (def != null)
                        {
                            EFFECTS.put(def.meta.id(), def);
                        }
                    }
                    catch (Exception e)
                    {
                        BBSVfxAddon.LOGGER.warn("Failed converting prefab {}", prefab, e);
                    }
                });
        }
        catch (IOException e)
        {
            BBSVfxAddon.LOGGER.warn("Failed scanning prefabs under {}", root, e);
        }
    }

    private static void scanJsonFolder(Path root)
    {
        Path trashDir = getTrashFolder().toAbsolutePath().normalize();
        Path customDir = getCustomVfxFolder().toAbsolutePath().normalize();
        try (Stream<Path> walk = Files.walk(root))
        {
            walk.filter(Files::isRegularFile)
                .filter((p) -> !p.toAbsolutePath().normalize().startsWith(trashDir))
                .filter((p) -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".bbsvfx.json"))
                .forEach((file) ->
                {
                    try
                    {
                        VfxEffectDef def = VfxJsonCodec.read(file);
                        if (def != null)
                        {
                            Path packDir = file.getParent();
                            resolveRelativeAssets(def, packDir);

                            String id = def.meta.id();
                            boolean inCustomDir = file.toAbsolutePath().normalize().startsWith(customDir);
                            if (!inCustomDir && EFFECTS.containsKey(id))
                            {
                                Path existingSrc = SOURCE_FILES.get(id);
                                if (existingSrc == null || !existingSrc.toAbsolutePath().normalize().equals(file.toAbsolutePath().normalize()))
                                {
                                    String folderSlug = packDir != null && packDir.getFileName() != null
                                        ? slugify(packDir.getFileName().toString(), "imported")
                                        : "imported";
                                    String candidate = "bbsvfx:imported/" + folderSlug;
                                    int n = 2;
                                    while (EFFECTS.containsKey(candidate) || TRASH_ENTRIES.containsKey(candidate))
                                    {
                                        candidate = "bbsvfx:imported/" + folderSlug + "_" + n++;
                                    }
                                    id = candidate;
                                    def = new VfxEffectDef(
                                        VfxEffectDef.buildMeta(
                                            id,
                                            def.meta.displayName(),
                                            def.meta.targetScope(),
                                            def.meta.category(),
                                            def.emitters
                                        ),
                                        def.emitters
                                    );
                                }
                            }

                            CUSTOM_FILES.put(id, file);
                            SOURCE_FILES.putIfAbsent(id, file);
                            if (TRASH_ENTRIES.containsKey(id) || PERMANENTLY_DELETED.contains(id))
                            {
                                return;
                            }
                            EFFECTS.put(id, def);
                        }
                    }
                    catch (Exception e)
                    {
                        BBSVfxAddon.LOGGER.warn("Failed reading VFX JSON {}", file, e);
                    }
                });
        }
        catch (IOException e)
        {
            BBSVfxAddon.LOGGER.warn("Failed scanning VFX JSON files under {}", root, e);
        }
    }

    public static synchronized boolean saveCustomEffect(VfxEffectDef def)
    {
        if (def == null || def.meta == null) return false;
        try
        {
            Path target = CUSTOM_FILES.get(def.meta.id());
            if (target == null)
            {
                String safe = def.meta.id().replaceAll("[^a-zA-Z0-9._-]", "_");
                target = getCustomVfxFolder().resolve(safe + ".bbsvfx.json");
            }
            VfxEffectDef toWrite = relativizeForDirectory(def, target.getParent());
            VfxJsonCodec.write(target, toWrite);
            EFFECTS.put(def.meta.id(), def);
            CUSTOM_FILES.put(def.meta.id(), target);
            SOURCE_FILES.putIfAbsent(def.meta.id(), target);
            VfxCatalog.register(def.meta);
            return true;
        }
        catch (Exception e)
        {
            BBSVfxAddon.LOGGER.error("Failed saving VFX {}", def.meta.id(), e);
            return false;
        }
    }

    /**
     * Exports a VFX preset into a self-contained subfolder under {@code destinationParentDir},
     * placing all referenced textures (plus LUTs and Unity {@code .meta} sidecars) into
     * {@code textures/}, any external {@code .fbx}/{@code .obj} meshes into {@code meshes/}, and
     * a portable {@code .bbsvfx.json} that works directly when pasted into any BBS {@code vfx/} folder.
     */
    public static synchronized Path exportEffectToDirectory(String effectId, Path destinationParentDir)
    {
        VfxEffectDef def = get(effectId);
        return exportEffectToDirectory(def, destinationParentDir);
    }

    public static synchronized Path exportEffectToDirectory(VfxEffectDef sourceDef, Path destinationParentDir)
    {
        if (sourceDef == null || sourceDef.meta == null || destinationParentDir == null)
        {
            return null;
        }

        try
        {
            Files.createDirectories(destinationParentDir);
            String folderBase = sanitizeFolderName(sourceDef.meta.displayName(), "exported_vfx");
            Path exportDir = destinationParentDir.resolve(folderBase);
            int n = 2;
            while (Files.exists(exportDir))
            {
                exportDir = destinationParentDir.resolve(folderBase + "_" + n++);
            }
            Files.createDirectories(exportDir);

            Path texturesDir = exportDir.resolve("textures");
            Files.createDirectories(texturesDir);
            Path sourceBaseDir = resolveSourceBaseDir(sourceDef.meta.id());

            VfxEffectDef exported = VfxJsonCodec.deepCopy(sourceDef, null, null, null);
            Map<String, String> copiedTextures = new HashMap<>();
            Set<String> usedTexNames = new LinkedHashSet<>();
            Map<String, String> copiedMeshes = new HashMap<>();
            Set<String> usedMeshNames = new LinkedHashSet<>();

            for (VfxEmitterDef em : exported.emitters)
            {
                if (em.material != null)
                {
                    em.material.textureSource = exportTextureAsset(em.material.textureSource, sourceBaseDir, texturesDir, copiedTextures, usedTexNames);
                    em.material.lutTextureSource = exportTextureAsset(em.material.lutTextureSource, sourceBaseDir, texturesDir, copiedTextures, usedTexNames);
                }
                if (em.trailMaterial != null)
                {
                    em.trailMaterial.textureSource = exportTextureAsset(em.trailMaterial.textureSource, sourceBaseDir, texturesDir, copiedTextures, usedTexNames);
                    em.trailMaterial.lutTextureSource = exportTextureAsset(em.trailMaterial.lutTextureSource, sourceBaseDir, texturesDir, copiedTextures, usedTexNames);
                }
                em.meshName = exportMeshAsset(em.meshName, sourceBaseDir, exportDir, copiedMeshes, usedMeshNames);
                for (int i = 0; i < em.meshVariants.size(); i++)
                {
                    em.meshVariants.set(i, exportMeshAsset(em.meshVariants.get(i), sourceBaseDir, exportDir, copiedMeshes, usedMeshNames));
                }
            }

            String jsonSlug = slugify(sourceDef.meta.displayName(), "exported_vfx");
            VfxJsonCodec.write(exportDir.resolve(jsonSlug + ".bbsvfx.json"), exported);
            return exportDir;
        }
        catch (Exception e)
        {
            BBSVfxAddon.LOGGER.error("Failed exporting VFX {}", sourceDef.meta.id(), e);
            return null;
        }
    }

    private static Path resolveSourceBaseDir(String effectId)
    {
        if (effectId == null) return null;
        Path custom = CUSTOM_FILES.get(effectId);
        if (custom != null && custom.getParent() != null) return custom.getParent();
        Path src = SOURCE_FILES.get(effectId);
        return src != null ? src.getParent() : null;
    }

    private static String exportTextureAsset(
        String source,
        Path sourceBaseDir,
        Path texturesDir,
        Map<String, String> copiedTextures,
        Set<String> usedTexNames
    ) throws IOException
    {
        if (source == null || source.isEmpty() || source.startsWith("bbsvfx:procedural/"))
        {
            return source;
        }

        String cached = copiedTextures.get(source);
        if (cached != null)
        {
            return cached;
        }

        if (source.startsWith("bbsvfx:"))
        {
            String rel = source.substring("bbsvfx:".length());
            try (InputStream in = VfxAssetManager.class.getClassLoader().getResourceAsStream("assets/bbsvfx/" + rel))
            {
                if (in != null)
                {
                    String rawName = Path.of(rel.replace('\\', '/')).getFileName().toString();
                    String unique = allocateUniqueFileName(rawName, usedTexNames);
                    Files.copy(in, texturesDir.resolve(unique), StandardCopyOption.REPLACE_EXISTING);
                    String relOut = "textures/" + unique;
                    copiedTextures.put(source, relOut);
                    return relOut;
                }
            }
            return source;
        }

        Path disk = resolveExistingPath(source, sourceBaseDir);
        if (disk != null)
        {
            String canon = disk.toAbsolutePath().normalize().toString();
            String byCanon = copiedTextures.get(canon);
            if (byCanon != null)
            {
                copiedTextures.put(source, byCanon);
                return byCanon;
            }

            String unique = allocateUniqueFileName(disk.getFileName().toString(), usedTexNames);
            Path dest = texturesDir.resolve(unique);
            Files.copy(disk, dest, StandardCopyOption.REPLACE_EXISTING);

            Path metaSidecar = disk.resolveSibling(disk.getFileName() + ".meta");
            if (Files.isRegularFile(metaSidecar))
            {
                Files.copy(metaSidecar, texturesDir.resolve(unique + ".meta"), StandardCopyOption.REPLACE_EXISTING);
            }

            String relOut = "textures/" + unique;
            copiedTextures.put(source, relOut);
            copiedTextures.put(canon, relOut);
            return relOut;
        }

        return source;
    }

    private static String exportMeshAsset(
        String meshRef,
        Path sourceBaseDir,
        Path exportDir,
        Map<String, String> copiedMeshes,
        Set<String> usedMeshNames
    ) throws IOException
    {
        if (meshRef == null || meshRef.isEmpty() || isBuiltInMesh(meshRef))
        {
            return meshRef;
        }

        int bar = meshRef.indexOf('|');
        String filePart = bar < 0 ? meshRef : meshRef.substring(0, bar);
        String groupSuffix = bar < 0 ? "" : meshRef.substring(bar);

        String cached = copiedMeshes.get(filePart);
        if (cached != null)
        {
            return cached + groupSuffix;
        }

        Path disk = resolveExistingPath(filePart, sourceBaseDir);
        if (disk != null)
        {
            Path meshesDir = exportDir.resolve("meshes");
            Files.createDirectories(meshesDir);
            String unique = allocateUniqueFileName(disk.getFileName().toString(), usedMeshNames);
            Files.copy(disk, meshesDir.resolve(unique), StandardCopyOption.REPLACE_EXISTING);
            Path metaSidecar = disk.resolveSibling(disk.getFileName() + ".meta");
            if (Files.isRegularFile(metaSidecar))
            {
                Files.copy(metaSidecar, meshesDir.resolve(unique + ".meta"), StandardCopyOption.REPLACE_EXISTING);
            }
            String relOut = "meshes/" + unique;
            copiedMeshes.put(filePart, relOut);
            return relOut + groupSuffix;
        }

        return meshRef;
    }

    private static void resolveRelativeAssets(VfxEffectDef def, Path baseDir)
    {
        if (def == null || baseDir == null) return;
        for (VfxEmitterDef em : def.emitters)
        {
            if (em.material != null)
            {
                em.material.textureSource = resolveRelativeTexture(em.material.textureSource, baseDir);
                em.material.lutTextureSource = resolveRelativeTexture(em.material.lutTextureSource, baseDir);
            }
            if (em.trailMaterial != null)
            {
                em.trailMaterial.textureSource = resolveRelativeTexture(em.trailMaterial.textureSource, baseDir);
                em.trailMaterial.lutTextureSource = resolveRelativeTexture(em.trailMaterial.lutTextureSource, baseDir);
            }
            em.meshName = resolveRelativeMesh(em.meshName, baseDir);
            for (int i = 0; i < em.meshVariants.size(); i++)
            {
                em.meshVariants.set(i, resolveRelativeMesh(em.meshVariants.get(i), baseDir));
            }
        }
    }

    private static String resolveRelativeTexture(String source, Path baseDir)
    {
        if (source == null || source.isEmpty() || source.startsWith("bbsvfx:"))
        {
            return source;
        }
        Path resolved = resolveExistingPath(source, baseDir);
        return resolved != null ? resolved.toAbsolutePath().normalize().toString() : source;
    }

    private static String resolveRelativeMesh(String meshRef, Path baseDir)
    {
        if (meshRef == null || meshRef.isEmpty() || isBuiltInMesh(meshRef))
        {
            return meshRef;
        }
        int bar = meshRef.indexOf('|');
        String filePart = bar < 0 ? meshRef : meshRef.substring(0, bar);
        String groupSuffix = bar < 0 ? "" : meshRef.substring(bar);
        Path resolved = resolveExistingPath(filePart, baseDir);
        return resolved != null ? (resolved.toAbsolutePath().normalize().toString() + groupSuffix) : meshRef;
    }

    private static VfxEffectDef relativizeForDirectory(VfxEffectDef def, Path baseDir)
    {
        if (def == null || baseDir == null) return def;
        Path normBase = baseDir.toAbsolutePath().normalize();
        VfxEffectDef copy = VfxJsonCodec.deepCopy(def, null, null, null);
        for (VfxEmitterDef em : copy.emitters)
        {
            if (em.material != null)
            {
                em.material.textureSource = relativizePathString(em.material.textureSource, normBase);
                em.material.lutTextureSource = relativizePathString(em.material.lutTextureSource, normBase);
            }
            if (em.trailMaterial != null)
            {
                em.trailMaterial.textureSource = relativizePathString(em.trailMaterial.textureSource, normBase);
                em.trailMaterial.lutTextureSource = relativizePathString(em.trailMaterial.lutTextureSource, normBase);
            }
            em.meshName = relativizeMeshString(em.meshName, normBase);
            for (int i = 0; i < em.meshVariants.size(); i++)
            {
                em.meshVariants.set(i, relativizeMeshString(em.meshVariants.get(i), normBase));
            }
        }
        return copy;
    }

    private static String relativizePathString(String source, Path normBase)
    {
        if (source == null || source.isEmpty() || source.startsWith("bbsvfx:")) return source;
        try
        {
            Path p = Path.of(source).toAbsolutePath().normalize();
            if (p.startsWith(normBase))
            {
                return normBase.relativize(p).toString().replace('\\', '/');
            }
        }
        catch (Exception ignored)
        {}
        return source;
    }

    private static String relativizeMeshString(String meshRef, Path normBase)
    {
        if (meshRef == null || meshRef.isEmpty() || isBuiltInMesh(meshRef)) return meshRef;
        int bar = meshRef.indexOf('|');
        String filePart = bar < 0 ? meshRef : meshRef.substring(0, bar);
        String groupSuffix = bar < 0 ? "" : meshRef.substring(bar);
        return relativizePathString(filePart, normBase) + groupSuffix;
    }

    private static Path resolveExistingPath(String rawPath, Path baseDir)
    {
        if (rawPath == null || rawPath.isBlank()) return null;
        try
        {
            String normalized = rawPath.replace('\\', '/');
            Path p = Path.of(normalized);
            if (!p.isAbsolute() && baseDir != null)
            {
                Path rel = baseDir.resolve(normalized).normalize();
                if (Files.isRegularFile(rel)) return rel;
            }
            if (Files.isRegularFile(p)) return p;
        }
        catch (Exception ignored)
        {}
        return null;
    }

    private static boolean isBuiltInMesh(String meshRef)
    {
        String lower = meshRef.toLowerCase(Locale.ROOT);
        return lower.equals("quad") || lower.equals("plane") || lower.equals("ring")
            || lower.equals("sphere") || lower.equals("cube") || lower.equals("cylinder") || lower.equals("capsule");
    }

    private static String allocateUniqueFileName(String rawName, Set<String> usedLower)
    {
        String clean = sanitizeFolderName(rawName, "asset.bin");
        String lower = clean.toLowerCase(Locale.ROOT);
        if (usedLower.add(lower))
        {
            return clean;
        }
        int dot = clean.lastIndexOf('.');
        String stem = dot > 0 ? clean.substring(0, dot) : clean;
        String ext = dot > 0 ? clean.substring(dot) : "";
        int n = 2;
        while (true)
        {
            String candidate = stem + "_" + n++ + ext;
            if (usedLower.add(candidate.toLowerCase(Locale.ROOT)))
            {
                return candidate;
            }
        }
    }

    private static String sanitizeFolderName(String raw, String fallback)
    {
        if (raw == null || raw.isBlank()) return fallback;
        String s = raw.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
        while (s.endsWith(".") || s.endsWith(" ")) s = s.substring(0, s.length() - 1);
        return s.isEmpty() ? fallback : s;
    }

    private static String slugify(String raw, String fallback)
    {
        if (raw == null) return fallback;
        String s = raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]+", "_").replaceAll("^_+|_+$", "");
        return s.isEmpty() ? fallback : s;
    }

    public static synchronized VfxEffectDef duplicateEffect(String sourceId)
    {
        VfxEffectDef source = get(sourceId);
        if (source == null) return null;

        String newName = source.meta.displayName() + " Copy";
        String slug = newName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]+", "_").replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) slug = "vfx_copy";
        String newId = "bbsvfx:custom/" + slug;
        int n = 2;
        while (EFFECTS.containsKey(newId) || TRASH_ENTRIES.containsKey(newId))
        {
            newId = "bbsvfx:custom/" + slug + "_" + n++;
        }

        VfxEffectDef copy = VfxJsonCodec.deepCopy(source, newId, newName, source.meta.category());
        if (saveCustomEffect(copy))
        {
            return copy;
        }
        return null;
    }

    public static synchronized boolean moveToTrash(String id)
    {
        if (id == null || TRASH_ENTRIES.containsKey(id)) return false;
        VfxEffectDef def = EFFECTS.get(id);
        if (def == null) return false;

        try
        {
            Path trashDir = getTrashFolder();
            Files.createDirectories(trashDir);

            Path customFile = CUSTOM_FILES.get(id);
            Path sourceFile = SOURCE_FILES.get(id);
            boolean customOnly = (sourceFile == null || sourceFile.equals(customFile));

            String trashFileName = null;
            if (customFile != null && Files.isRegularFile(customFile))
            {
                String safe = id.replaceAll("[^a-zA-Z0-9._-]", "_");
                trashFileName = safe + ".bbsvfx.json";
                Path dest = trashDir.resolve(trashFileName);
                Files.move(customFile, dest, StandardCopyOption.REPLACE_EXISTING);
            }

            TrashEntry entry = new TrashEntry(
                id,
                def.meta.displayName(),
                def.meta.category(),
                def.meta.targetScope(),
                sourceFile != null ? sourceFile.toAbsolutePath().toString() : null,
                customFile != null ? customFile.toAbsolutePath().toString() : null,
                trashFileName,
                customOnly,
                System.currentTimeMillis()
            );
            TRASH_ENTRIES.put(id, entry);
            saveTrashState();

            EFFECTS.remove(id);
            CUSTOM_FILES.remove(id);
            syncCatalogFromEffects();
            return true;
        }
        catch (Exception e)
        {
            BBSVfxAddon.LOGGER.error("Failed moving VFX {} to trash", id, e);
            return false;
        }
    }

    public static synchronized boolean restoreFromTrash(String id)
    {
        if (id == null) return false;
        TrashEntry entry = TRASH_ENTRIES.remove(id);
        if (entry == null) return false;

        try
        {
            if (entry.trashFileName() != null && entry.customPath() != null)
            {
                Path trashedFile = getTrashFolder().resolve(entry.trashFileName());
                if (Files.isRegularFile(trashedFile))
                {
                    Path restoreTarget = Path.of(entry.customPath());
                    if (restoreTarget.getParent() != null)
                    {
                        Files.createDirectories(restoreTarget.getParent());
                    }
                    Files.move(trashedFile, restoreTarget, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            PERMANENTLY_DELETED.remove(id);
            saveTrashState();
            reloadAll();
            return true;
        }
        catch (Exception e)
        {
            TRASH_ENTRIES.put(id, entry);
            BBSVfxAddon.LOGGER.error("Failed restoring VFX {} from trash", id, e);
            return false;
        }
    }

    public static synchronized boolean deleteFromTrashPermanently(String id)
    {
        if (id == null) return false;
        TrashEntry entry = TRASH_ENTRIES.remove(id);
        if (entry == null) return false;

        try
        {
            if (entry.trashFileName() != null)
            {
                Files.deleteIfExists(getTrashFolder().resolve(entry.trashFileName()));
            }
            boolean deletedAssetFromDisk = false;
            if (entry.sourcePath() != null)
            {
                Path src = Path.of(entry.sourcePath());
                deletedAssetFromDisk = Files.deleteIfExists(src);
                if (entry.sourcePath().toLowerCase(Locale.ROOT).endsWith(".prefab"))
                {
                    Files.deleteIfExists(Path.of(entry.sourcePath() + ".meta"));
                }
            }
            if (!deletedAssetFromDisk && entry.sourcePath() != null && Files.exists(Path.of(entry.sourcePath())))
            {
                PERMANENTLY_DELETED.add(id);
            }
            saveTrashState();
            reloadAll();
            return true;
        }
        catch (Exception e)
        {
            BBSVfxAddon.LOGGER.error("Failed permanently deleting VFX {}", id, e);
            return false;
        }
    }

    public static synchronized void restoreAllFromTrash()
    {
        List<String> ids = new ArrayList<>(TRASH_ENTRIES.keySet());
        for (String id : ids)
        {
            TrashEntry entry = TRASH_ENTRIES.remove(id);
            if (entry == null) continue;
            try
            {
                if (entry.trashFileName() != null && entry.customPath() != null)
                {
                    Path trashedFile = getTrashFolder().resolve(entry.trashFileName());
                    if (Files.isRegularFile(trashedFile))
                    {
                        Path restoreTarget = Path.of(entry.customPath());
                        if (restoreTarget.getParent() != null) Files.createDirectories(restoreTarget.getParent());
                        Files.move(trashedFile, restoreTarget, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
                PERMANENTLY_DELETED.remove(id);
            }
            catch (Exception e)
            {
                BBSVfxAddon.LOGGER.warn("Failed restoring {} during Restore All: {}", id, e.getMessage());
            }
        }
        saveTrashState();
        reloadAll();
    }

    public static synchronized void emptyTrashPermanently()
    {
        List<String> ids = new ArrayList<>(TRASH_ENTRIES.keySet());
        for (String id : ids)
        {
            TrashEntry entry = TRASH_ENTRIES.remove(id);
            if (entry == null) continue;
            try
            {
                if (entry.trashFileName() != null)
                {
                    Files.deleteIfExists(getTrashFolder().resolve(entry.trashFileName()));
                }
                boolean deletedAssetFromDisk = false;
                if (entry.sourcePath() != null)
                {
                    Path src = Path.of(entry.sourcePath());
                    deletedAssetFromDisk = Files.deleteIfExists(src);
                    if (entry.sourcePath().toLowerCase(Locale.ROOT).endsWith(".prefab"))
                    {
                        Files.deleteIfExists(Path.of(entry.sourcePath() + ".meta"));
                    }
                }
                if (!deletedAssetFromDisk && entry.sourcePath() != null && Files.exists(Path.of(entry.sourcePath())))
                {
                    PERMANENTLY_DELETED.add(id);
                }
            }
            catch (Exception e)
            {
                BBSVfxAddon.LOGGER.warn("Failed deleting {} during Empty Trash: {}", id, e.getMessage());
            }
        }
        saveTrashState();
        reloadAll();
    }

    public static synchronized List<TrashEntry> getTrashEntries()
    {
        if (EFFECTS.isEmpty() && TRASH_ENTRIES.isEmpty())
        {
            loadTrashState();
        }
        return Collections.unmodifiableList(new ArrayList<>(TRASH_ENTRIES.values()));
    }

    public static synchronized int getTrashCount()
    {
        return TRASH_ENTRIES.size();
    }

    private static void loadTrashState()
    {
        TRASH_ENTRIES.clear();
        PERMANENTLY_DELETED.clear();
        Path manifest = getTrashFolder().resolve("trash.json");
        if (!Files.isRegularFile(manifest)) return;
        try
        {
            String json = Files.readString(manifest, StandardCharsets.UTF_8);
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (root.has("trashed") && root.get("trashed").isJsonArray())
            {
                for (JsonElement el : root.getAsJsonArray("trashed"))
                {
                    TrashEntry entry = TRASH_GSON.fromJson(el, TrashEntry.class);
                    if (entry != null && entry.id() != null)
                    {
                        TRASH_ENTRIES.put(entry.id(), entry);
                    }
                }
            }
            if (root.has("permanentlyDeleted") && root.get("permanentlyDeleted").isJsonArray())
            {
                for (JsonElement el : root.getAsJsonArray("permanentlyDeleted"))
                {
                    PERMANENTLY_DELETED.add(el.getAsString());
                }
            }
        }
        catch (Exception e)
        {
            BBSVfxAddon.LOGGER.warn("Failed reading trash manifest {}", manifest, e);
        }
    }

    private static void saveTrashState()
    {
        try
        {
            Path trashDir = getTrashFolder();
            Files.createDirectories(trashDir);
            JsonObject root = new JsonObject();
            JsonArray arr = new JsonArray();
            for (TrashEntry e : TRASH_ENTRIES.values())
            {
                arr.add(TRASH_GSON.toJsonTree(e));
            }
            root.add("trashed", arr);
            JsonArray perm = new JsonArray();
            for (String s : PERMANENTLY_DELETED)
            {
                perm.add(s);
            }
            root.add("permanentlyDeleted", perm);
            Files.writeString(trashDir.resolve("trash.json"), TRASH_GSON.toJson(root), StandardCharsets.UTF_8);
        }
        catch (Exception e)
        {
            BBSVfxAddon.LOGGER.warn("Failed writing trash manifest", e);
        }
    }

    public static synchronized boolean hasCustomOverride(String id)
    {
        Path p = CUSTOM_FILES.get(id);
        return p != null && Files.isRegularFile(p);
    }

    public static synchronized boolean resetCustomEffect(String id)
    {
        Path p = CUSTOM_FILES.remove(id);
        if (p != null && Files.isRegularFile(p))
        {
            try
            {
                Files.deleteIfExists(p);
                reloadAll();
                return true;
            }
            catch (IOException e)
            {
                BBSVfxAddon.LOGGER.warn("Failed deleting custom VFX {}: {}", p, e.getMessage());
            }
        }
        return false;
    }

    public static synchronized VfxEffectDef createBlankEffect(String displayName)
    {
        String clean = (displayName == null || displayName.isBlank()) ? "New VFX" : displayName.trim();
        String slug = clean.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]+", "_").replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) slug = "new_vfx";
        String id = "bbsvfx:custom/" + slug;
        int n = 2;
        while (EFFECTS.containsKey(id) || TRASH_ENTRIES.containsKey(id))
        {
            id = "bbsvfx:custom/" + slug + "_" + n++;
        }

        VfxEmitterDef em = new VfxEmitterDef();
        em.name = "Core";
        em.duration = 4F;
        em.looping = true;
        em.material = new VfxMaterialDef();
        em.material.name = "Glow";
        em.material.textureSource = "bbsvfx:procedural/glow";
        em.material.blendMode = VfxMaterialDef.BlendMode.ADDITIVE;
        em.material.hdrBrightness = 1.6F;
        em.material.emissionStrength = 2.0F;

        List<VfxEmitterDef> list = List.of(em);
        return new VfxEffectDef(VfxEffectDef.buildMeta(id, clean, VfxEffectMeta.SCOPE_REPLAY, "Custom VFX", list), list);
    }

    public static synchronized List<String> getDiscoveredTextures()
    {
        return Collections.unmodifiableList(new ArrayList<>(DISCOVERED_TEXTURES));
    }

    public static synchronized List<String> getDiscoveredMeshes()
    {
        return Collections.unmodifiableList(new ArrayList<>(DISCOVERED_MESHES));
    }

    private static String inferCategory(String relPath)
    {
        String lower = relPath.toLowerCase(Locale.ROOT);
        if (lower.contains("character aura")) return "Character Auras";
        if (lower.contains("status and aura")) return "Status & Auras";
        if (lower.contains("magic circle")) return "Magic Circles";
        if (lower.contains("magic shield")) return "Magic Shields";
        if (lower.contains("slash")) return "Slash Effects";
        if (lower.contains("sparks")) return "Sparks";
        if (lower.contains("smoke")) return "Smoke Effects";
        if (lower.contains("hit") || lower.contains("explosion")) return "Hits & Explosions";
        if (lower.contains("aoe")) return "AoE Effects";
        if (lower.contains("portal")) return "Portals";
        if (lower.contains("environment")) return "Environment";

        Path parent = Path.of(relPath).getParent();
        return parent != null ? parent.getFileName().toString() : "Custom VFX";
    }

    private static String inferScope(String relPath, String category)
    {
        /* Expose Environment & Portal prefabs on PowersFX Replay clips too so no pack VFX is hidden */
        return VfxEffectMeta.SCOPE_REPLAY;
    }
}
