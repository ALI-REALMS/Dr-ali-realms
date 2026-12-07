package com.bbsvfx.vfx.loader;

import com.bbsvfx.BBSVfxAddon;
import com.google.gson.Gson;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

/** Indexes the AssetBundles built by the Unity project, keyed by the prefab's existing effect ID. */
public final class UnityRuntimePack
{
    private static final Gson JSON = new Gson();

    public record Preset(Path bundle, String asset, String name) {}

    private record Entry(String id, String asset, String name) {}
    private record Manifest(int version, String bundle, Entry[] effects) {}

    private UnityRuntimePack()
    {}

    public static Map<String, Preset> scan(Path root)
    {
        Map<String, Preset> presets = new LinkedHashMap<>();
        try (Stream<Path> files = Files.walk(root))
        {
            for (Path file : files.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".bbsvfx.json")).sorted().toList())
            {
                try (var reader = Files.newBufferedReader(file))
                {
                    Manifest manifest = JSON.fromJson(reader, Manifest.class);
                    if (manifest == null || manifest.version != 1 || manifest.bundle == null || manifest.effects == null)
                    {
                        continue;
                    }
                    Path bundle = file.getParent().resolve(manifest.bundle).toRealPath();
                    if (!bundle.startsWith(root.toRealPath()) || !Files.isRegularFile(bundle)
                        || !bundle.getFileName().toString().endsWith(".bbsvfxbundle"))
                    {
                        continue;
                    }
                    for (Entry entry : manifest.effects)
                    {
                        if (entry != null && entry.id != null && entry.id.startsWith("bbsvfx:unity/")
                            && entry.asset != null && !entry.asset.isBlank() && entry.name != null)
                        {
                            presets.put(entry.id, new Preset(bundle, entry.asset, entry.name));
                        }
                    }
                }
                catch (IOException | RuntimeException error)
                {
                    BBSVfxAddon.LOGGER.warn("Could not load Unity runtime pack {}", file, error);
                }
            }
        }
        catch (IOException error)
        {
            BBSVfxAddon.LOGGER.warn("Could not index Unity runtime packs under {}", root, error);
        }
        return presets;
    }
}
