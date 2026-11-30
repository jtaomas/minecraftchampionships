package com.mcm.games.bingo;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.logging.Logger;

/**
 * Installs the bingo_caves worldgen datapack (bigger cheese/spaghetti/noodle caves, vanilla ores) into the MAIN world's
 * datapacks folder. The pack is only read at server start, so a freshly installed pack takes effect after the NEXT
 * restart (copy bingo_caves.zip into world/datapacks before the first restart to need just one).
 *
 * <p>The pack affects the Bingo world ONLY: it adds its own noise settings (bingo:caves) and points the vanilla
 * "large biomes" world preset at them. {@link BingoWorld} creates mcc_bingo with WorldType.LARGE_BIOMES, and only when
 * {@link #active()}; every other world uses the normal overworld preset and is unchanged. Without the pack the Bingo
 * world is a plain NORMAL world, so a missing pack can never give real large-biomes terrain.
 */
final class CavePack {
    static final String FILE = "bingo_caves.zip";
    private CavePack() {}

    /** True if the datapack is loaded in this server run (so WorldType.LARGE_BIOMES means "bingo:caves"). */
    static boolean active() {
        try {
            for (var p : Bukkit.getDatapackManager().getEnabledPacks()) if (p.getName().contains("bingo_caves")) return true;
        } catch (Throwable ignored) { }
        return false;
    }

    static void ensureInstalled(Plugin plugin) {
        Logger log = plugin.getLogger();
        try {
            File mainWorld = Bukkit.getWorlds().isEmpty() ? new File(Bukkit.getWorldContainer(), "world") : Bukkit.getWorlds().get(0).getWorldFolder();
            File dir = new File(mainWorld, "datapacks");
            File target = new File(dir, FILE);
            byte[] bytes;
            try (InputStream in = plugin.getResource(FILE)) {
                if (in == null) { log.warning("bingo_caves.zip is missing from the plugin jar."); return; }
                bytes = in.readAllBytes();
            }
            boolean same = target.isFile() && java.util.Arrays.equals(Files.readAllBytes(target.toPath()), bytes);
            if (!same) {
                dir.mkdirs();
                File tmp = new File(dir, FILE + ".tmp");
                Files.write(tmp.toPath(), bytes);
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                log.warning("Installed the bingo_caves datapack into " + dir + ". RESTART the server once to get the bigger caves (this run uses vanilla caves).");
                return;
            }
            if (active()) log.info("bingo_caves datapack is active (bigger caves, Bingo world only).");
            else log.warning("bingo_caves datapack is in " + dir + " but not enabled; check /datapack list and restart.");
        } catch (Throwable t) {
            log.warning("Could not install the bingo_caves datapack: " + t);
        }
    }
}
