package com.bbsvfx.vfx.loader;

import com.bbsvfx.BBSVfxAddon;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The effects that ship inside the jar (assets/bbsvfx/builtin_vfx/*): Magic circles, Crystals, Freeze / Healing circle,
 * Ground AOE and Red energy explosion. They are copied once into config/bbs/vfx so the normal loader finds them
 * (and the user can edit or trash them like any other effect).
 */
public final class BuiltinPacks
{
    private static final String ROOT = "assets/bbsvfx/builtin_vfx";
    private static final String MARKER = ".builtin_installed_v1";

    private BuiltinPacks()
    {}

    public static void install()
    {
        try
        {
            Path target = FabricLoader.getInstance().getConfigDir().resolve("bbs").resolve("vfx");
            Path marker = target.resolve(MARKER);

            if (Files.exists(marker))
            {
                return;
            }

            Path source = FabricLoader.getInstance().getModContainer(BBSVfxAddon.MOD_ID).flatMap((c) -> c.findPath(ROOT)).orElse(null);

            if (source == null || !Files.isDirectory(source))
            {
                return;
            }

            Files.createDirectories(target);

            List<Path> files;

            try (Stream<Path> walk = Files.walk(source))
            {
                files = walk.filter(Files::isRegularFile).collect(Collectors.toList());
            }

            int copied = 0;

            for (Path file : files)
            {
                Path out = target;

                for (Path part : source.relativize(file))
                {
                    out = out.resolve(part.toString());
                }

                if (Files.exists(out))
                {
                    continue;
                }

                Files.createDirectories(out.getParent());
                Files.copy(file, out, StandardCopyOption.REPLACE_EXISTING);
                copied++;
            }

            Files.writeString(marker, "installed\n");
            BBSVfxAddon.LOGGER.info("Installed {} files of the built-in VFX packs into {}", copied, target);
        }
        catch (IOException | RuntimeException e)
        {
            BBSVfxAddon.LOGGER.warn("Could not install the built-in VFX packs", e);
        }
    }
}
