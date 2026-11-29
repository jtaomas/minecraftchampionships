package com.mcm.games.hungergames;

import com.mcm.api.McmEditSpace;
import com.mcm.api.McmMapEditable;
import com.mcm.api.McmMapOverlay;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Difficulty;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.entity.Player;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * View-only classic Survival Games maps in {@code /mcm mapedit} (Hunger Games entry). Each map is a complete, already
 * upgraded 1.21 world folder {@code sgview_<id>} in the server root (not pasted block by block, so opening is fast).
 * Opening a map loads that world (void generator, no mobs / fire / weather, daylight fixed), hands the core an edit
 * space at the map's spawn and unloads the world, without saving it, when the session ends.
 *
 * <p>These maps have no chests, spawn pads or map.yml and never enter the Survival Games random pool: that pool is
 * built from {@code plugins/McmSurvivalGames/worlds/<id>/map.yml} only. Saving is harmless: the tracked box is small,
 * the world is never saved and any overlay file the core writes for these maps is deleted again.
 *
 * <p>Metadata (names, authors, icons, spawn) comes from the bundled {@code viewmaps.yml}.
 */
final class SgViewEdit implements McmMapEditable, org.bukkit.event.Listener {
    static final String WORLD_PREFIX = "sgview_";
    /** Edits are tracked within this many blocks of the spawn (x and z); y from -16 to +32. */
    private static final int R = 24, DOWN = 16, UP = 32;

    private record Meta(String id, String name, String author, Material icon, int x, int y, int z, float yaw) {}

    private final Plugin plugin;
    private final Map<String, Meta> maps = new LinkedHashMap<>();

    SgViewEdit(Plugin plugin) {
        this.plugin = plugin;
        try (Reader r = new InputStreamReader(plugin.getResource("viewmaps.yml"), StandardCharsets.UTF_8)) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(r);
            ConfigurationSection sec = y.getConfigurationSection("maps");
            if (sec != null) {
                for (String id : sec.getKeys(false)) {
                    ConfigurationSection m = sec.getConfigurationSection(id);
                    if (m == null) continue;
                    List<Integer> sp = m.getIntegerList("spawn");
                    if (sp.size() < 3) continue;
                    Material icon = Material.matchMaterial(m.getString("icon", "MAP"));
                    maps.put(id, new Meta(id, m.getString("name", id), m.getString("credit", ""),
                            icon == null ? Material.MAP : icon, sp.get(0), sp.get(1), sp.get(2), (float) m.getDouble("yaw", 0)));
                }
            }
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "SG view maps: could not read viewmaps.yml", t);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        plugin.getLogger().info("SG view maps: " + maps.size() + " view-only map(s) listed in Map Edit");
    }

    /** Safety net: whatever the world files still hold, no entity (old mobs, items, projectiles) ever lives in a view world. */
    @org.bukkit.event.EventHandler
    public void onEntitiesLoad(org.bukkit.event.world.EntitiesLoadEvent e) {
        if (!e.getWorld().getName().startsWith(WORLD_PREFIX)) return;
        for (org.bukkit.entity.Entity en : e.getEntities()) if (!(en instanceof Player)) en.remove();
    }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.LOWEST)
    public void onSpawn(org.bukkit.event.entity.EntitySpawnEvent e) {
        if (e.getLocation().getWorld() != null && e.getLocation().getWorld().getName().startsWith(WORLD_PREFIX) && !(e.getEntity() instanceof Player)) e.setCancelled(true);
    }

    private File folder(String id) { return new File(Bukkit.getWorldContainer(), WORLD_PREFIX + id); }

    private File overlayFile(String id) { return McmMapOverlay.file(plugin, id); }

    @Override public List<String> editableMaps() { return new ArrayList<>(maps.keySet()); }

    @Override
    public String editableMapName(String id) {
        Meta m = maps.get(id);
        if (m == null) return id;
        return m.author.isEmpty() ? m.name : m.name + ChatColor.RESET + " " + ChatColor.DARK_GRAY + "- " + ChatColor.GRAY + m.author;
    }

    @Override public Material editableMapIcon(String id) { Meta m = maps.get(id); return m == null ? null : m.icon; }

    @Override
    public String editBlockedReason(String id) {
        if (!maps.containsKey(id)) return "unknown view map";
        File f = folder(id);
        if (!new File(f, "level.dat").isFile() || !new File(f, "region").isDirectory())
            return "view-only map: world folder " + WORLD_PREFIX + id + " is not in the server folder";
        return null;
    }

    @Override
    public void buildForEdit(String id, Consumer<McmEditSpace> done) {
        Meta m = maps.get(id);
        if (m == null) { done.accept(null); return; }
        long t0 = System.nanoTime();
        try {
            // an overlay the core may have written for this map earlier is never wanted (view only)
            File of = overlayFile(id);
            if (of.isFile()) of.delete();
            McmMapOverlay.invalidate(of);

            String wn = WORLD_PREFIX + id;
            World w = Bukkit.getWorld(wn);
            if (w == null) {
                WorldCreator wc = new WorldCreator(wn);
                wc.environment(World.Environment.NORMAL);
                wc.generateStructures(false);
                wc.generator(new VoidGen());
                w = wc.createWorld();
            }
            if (w == null) { plugin.getLogger().warning("SG view map " + id + ": the server could not load " + wn); done.accept(null); return; }
            configure(w, m);
            Location spawn = new Location(w, m.x + 0.5, m.y, m.z + 0.5, m.yaw, 0f);
            McmEditSpace sp = new McmEditSpace(w, m.x, m.y, m.z, -R, -DOWN, -R, R, UP, R, spawn);
            sp.note("View-only map: the original world, no chests or game setup. Changes are never kept.");
            sp.note("The world is unloaded without saving when you leave. Spawn: " + m.x + " " + m.y + " " + m.z);
            plugin.getLogger().info("SG view map " + id + " loaded in " + (System.nanoTime() - t0) / 1_000_000L + " ms");
            done.accept(sp);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "SG view map " + id + ": could not build", t);
            done.accept(null);
        }
    }

    private static void configure(World w, Meta m) {
        w.setDifficulty(Difficulty.PEACEFUL);
        w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        w.setGameRule(GameRule.DO_FIRE_TICK, false);
        w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        w.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
        w.setGameRule(GameRule.MOB_GRIEFING, false);
        w.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        w.setTime(6000L);
        w.setStorm(false);
        w.setThundering(false);
        w.setAutoSave(false);
        w.setKeepSpawnInMemory(false);
        w.setSpawnLocation(m.x, m.y, m.z);
    }

    @Override public void overlayChanged(String id) { }

    @Override
    public void editClosed(String id, McmEditSpace space) {
        // the world is never saved; also drop whatever overlay the core just wrote (view only)
        try {
            File of = overlayFile(id);
            if (of.isFile()) of.delete();
            McmMapOverlay.invalidate(of);
        } catch (Throwable ignored) { }
        World w = space == null ? null : space.world;
        if (w == null) return;
        unloadSoon(w, 0);
    }

    private void unloadSoon(World w, int attempt) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (Bukkit.getWorld(w.getName()) == null) return;
            World lobby = Bukkit.getWorlds().get(0);
            for (Player p : new ArrayList<>(w.getPlayers())) {
                if (attempt < 3) { p.teleport(lobby.getSpawnLocation()); }
            }
            boolean ok = false;
            try { ok = w.getPlayers().isEmpty() && Bukkit.unloadWorld(w, false); } catch (Throwable ignored) { }
            if (ok) plugin.getLogger().info("SG view map world " + w.getName() + " unloaded (not saved)");
            else if (attempt < 5) unloadSoon(w, attempt + 1);
            else plugin.getLogger().warning("SG view map world " + w.getName() + " could not be unloaded");
        }, attempt == 0 ? 5L : 20L);
    }

    /** Called when the plugin is disabled: unload every view world without saving. */
    void shutdown() {
        for (String id : maps.keySet()) {
            World w = Bukkit.getWorld(WORLD_PREFIX + id);
            if (w == null) continue;
            try {
                for (Player p : new ArrayList<>(w.getPlayers())) p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
                Bukkit.unloadWorld(w, false);
            } catch (Throwable ignored) { }
        }
    }

    /** Empty chunks where the original world has none (the maps are finite). */
    private static final class VoidGen extends ChunkGenerator {
        @Override public boolean shouldGenerateNoise() { return false; }
        @Override public boolean shouldGenerateSurface() { return false; }
        @Override public boolean shouldGenerateCaves() { return false; }
        @Override public boolean shouldGenerateDecorations() { return false; }
        @Override public boolean shouldGenerateMobs() { return false; }
        @Override public boolean shouldGenerateStructures() { return false; }
    }
}
