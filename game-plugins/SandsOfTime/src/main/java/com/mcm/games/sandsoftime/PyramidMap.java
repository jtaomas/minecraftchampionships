package com.mcm.games.sandsoftime;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The converted MCC x Minecraft 15th Anniversary "Sands of Time" world ({@value #WORLD}) and its map data.
 *
 * The world folder is a pre-built map (Bedrock world converted with Chunker, custom blocks mapped to vanilla, Paper
 * 1.21.1 upgrade). It is a template only: it is never loaded or written; each game plays on run copies of it.
 * The collectibles and mob anchors come from {@code pyramid_map.yml} (generated from the map's own entities).
 */
final class PyramidMap {
    static final String WORLD = "mcc15_sandsoftime";

    /** One collectible from the map: type, position, yaw and its variant/unlock type. */
    record Spot(String type, double x, double y, double z, float yaw, int variant) {}

    /** A place where the original server's mobs stood; {@code type} is an EntityType name or ANY. */
    record Anchor(String type, int x, int y, int z) {}

    final List<Spot> spots = new ArrayList<>();
    final List<Anchor> anchors = new ArrayList<>();

    PyramidMap(JavaPlugin plugin) {
        try (InputStream in = plugin.getResource("pyramid_map.yml")) {
            if (in == null) throw new IllegalStateException("pyramid_map.yml missing from the jar");
            YamlConfiguration y = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String s : y.getStringList("collectibles")) {
                String[] p = s.trim().split("\\s+");
                spots.add(new Spot(p[0], Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                        Float.parseFloat(p[4]), Integer.parseInt(p[5])));
            }
            for (String s : y.getStringList("mob-anchors")) {
                String[] p = s.trim().split("\\s+");
                anchors.add(new Anchor(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])));
            }
        } catch (Exception e) {
            plugin.getLogger().severe("Sands of Time (Pyramid): could not read pyramid_map.yml: " + e);
        }
    }

    /**
     * True if the template world folder is installed in the server root. The template is never loaded as a world any
     * more: every game copies it to one run world per team ({@link PyramidWorlds}).
     */
    static boolean templateOk(JavaPlugin plugin) {
        if (PyramidWorlds.templateOk()) return true;
        plugin.getLogger().warning("Sands of Time (Pyramid): world folder '" + WORLD + "' not found in "
                + Bukkit.getWorldContainer().getAbsolutePath() + "; the pyramid mode cannot start until it is copied there.");
        return false;
    }
}
