package com.mcm.games.sandsoftime;

import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRule;
import org.bukkit.World;
import org.bukkit.WorldCreator;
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
 * 1.21.1 upgrade). It is loaded read-only: autosave is off and players are in adventure mode, so it never changes.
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
     * Load the staged world if its folder exists in the server root (world container). Returns null if it is missing.
     * Generator = void, so nothing is ever generated around the 128x135 map.
     */
    static World load(JavaPlugin plugin) {
        World w = Bukkit.getWorld(WORLD);
        if (w == null) {
            File folder = new File(Bukkit.getWorldContainer(), WORLD);
            if (!new File(folder, "level.dat").isFile()) {
                plugin.getLogger().warning("Sands of Time (Pyramid): world folder '" + WORLD + "' not found in "
                        + Bukkit.getWorldContainer().getAbsolutePath() + "; the pyramid mode cannot start until it is copied there.");
                return null;
            }
            w = new WorldCreator(WORLD).generator(new VoidGenerator()).environment(World.Environment.NORMAL)
                    .generateStructures(false).createWorld();
        }
        if (w == null) return null;
        w.setAutoSave(false);
        w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        w.setGameRule(GameRule.DO_FIRE_TICK, false);
        w.setGameRule(GameRule.MOB_GRIEFING, false);
        w.setGameRule(GameRule.KEEP_INVENTORY, true);
        w.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
        w.setGameRule(GameRule.DO_MOB_LOOT, false);
        w.setGameRule(GameRule.DO_TILE_DROPS, false);
        w.setGameRule(GameRule.DO_ENTITY_DROPS, false);
        w.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        w.setGameRule(GameRule.SHOW_DEATH_MESSAGES, false);
        w.setGameRule(GameRule.DO_PATROL_SPAWNING, false);
        w.setGameRule(GameRule.DO_TRADER_SPAWNING, false);
        w.setGameRule(GameRule.DO_INSOMNIA, false);
        w.setGameRule(GameRule.DO_WARDEN_SPAWNING, false);
        w.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
        w.setGameRule(GameRule.SPAWN_CHUNK_RADIUS, 0);
        w.setGameRule(GameRule.SPECTATORS_GENERATE_CHUNKS, false);
        w.setDifficulty(Difficulty.NORMAL);
        w.setPVP(false);
        w.setStorm(false);
        w.setThundering(false);
        w.setTime(6000);
        w.setSpawnLocation(2160, 61, 98);
        return w;
    }
}
