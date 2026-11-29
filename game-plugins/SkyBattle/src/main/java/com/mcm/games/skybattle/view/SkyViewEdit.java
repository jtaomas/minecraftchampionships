package com.mcm.games.skybattle.view;

import com.mcm.api.McmEditSpace;
import com.mcm.api.McmMapEditable;
import com.mcm.api.McmMapOverlay;
import com.mcm.games.skybattle.SkyModel;
import com.mcm.games.skybattle.map.Islands;
import com.mcm.games.skybattle.map.SkyBattleMap;
import com.mcm.games.skybattle.map.Tpl;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import org.bukkit.block.Biome;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.stream.Stream;

/**
 * View-only Sky Battle maps in {@code /mcm mapedit} (game id {@code skybattle}):
 * <ul>
 * <li>{@code generated}: {@code SkyBattleMap.generate(teams, seed)} pasted into the void world {@code skybattle_view}
 * (local y = 0 at {@code view.base-y}), with a floating label above every island.</li>
 * <li>{@code islands}: every template of {@code Islands.ALL} on a grid in the superflat world {@code skybattle_islands},
 * each floating {@code view.lift} blocks above the flat, with a sign post and a floating label.</li>
 * </ul>
 * Nothing here is game logic: chests stay empty, no mobs, no spawners that work, nothing enters a game pool. The world
 * is rebuilt from scratch at every open, never saved, deleted after it unloads, and any overlay the core writes is deleted.
 */
public final class SkyViewEdit implements McmMapEditable, Listener {
    public static final String GAME = "skybattle";
    static final String GENERATED = "generated", ISLANDS = "islands", DOWNLOADED = "downloaded";
    static final String W_GEN = "skybattle_view", W_ISL = "skybattle_islands";
    /** Downloaded world folder in the server root (1.17 chunks, upgraded in memory when loaded; never deleted or saved). */
    static final String W_DL = "skybattle_downloaded";
    private static final int R = 40, DOWN = 16, UP = 48;

    private final Plugin plugin;
    private final LootChests loot;
    private volatile boolean building;

    public SkyViewEdit(Plugin plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        this.loot = new LootChests(plugin);
    }

    // ------------------------------------------------------------------ config
    private long seed() { return plugin.getConfig().getLong("view.seed", 20261125L); }
    private int teams() { return Math.max(2, plugin.getConfig().getInt("view.teams", 10)); }
    private int baseY() { return plugin.getConfig().getInt("view.base-y", 100); }
    private int perTick() { return Math.max(1000, plugin.getConfig().getInt("view.blocks-per-tick", 40000)); }
    private int flatY() { return plugin.getConfig().getInt("view.flat-y", 64); }
    private int lift() { return plugin.getConfig().getInt("view.lift", 8); }

    // ------------------------------------------------------------------ McmMapEditable
    @Override public List<String> editableMaps() { return List.of(GENERATED, ISLANDS, DOWNLOADED); }

    /** Map Edit menu name (core with editableGameName(); harmless on older cores). No @Override on purpose. */
    public String editableGameName() { return "Sky Battle"; }

    @Override
    public String editableMapName(String id) {
        return switch (id) {
            case GENERATED -> "Generated map (seed " + seed() + ")";
            case ISLANDS -> "Every island (superflat)";
            case DOWNLOADED -> "Downloaded arena (daniellaur)";
            default -> id;
        };
    }

    @Override public Material editableMapIcon(String id) { return GENERATED.equals(id) ? Material.FILLED_MAP : DOWNLOADED.equals(id) ? Material.PINK_WOOL : Material.GRASS_BLOCK; }

    @Override
    public String editBlockedReason(String id) {
        if (DOWNLOADED.equals(id)) {
            File f = new File(Bukkit.getWorldContainer(), W_DL);
            if (!new File(f, "level.dat").isFile() || !new File(f, "region").isDirectory())
                return "view-only map: world folder " + W_DL + " is not in the server folder";
            return building ? "a Sky Battle view map is still being built" : null;
        }
        if (!GENERATED.equals(id) && !ISLANDS.equals(id)) return "unknown map";
        if (building) return "a Sky Battle view map is still being built";
        return null;
    }

    private String worldName(String id) { return GENERATED.equals(id) ? W_GEN : DOWNLOADED.equals(id) ? W_DL : W_ISL; }

    @Override
    public void buildForEdit(String id, Consumer<McmEditSpace> done) {
        if (DOWNLOADED.equals(id)) { buildDownloaded(done); return; }
        if (!GENERATED.equals(id) && !ISLANDS.equals(id)) { done.accept(null); return; }
        long t0 = System.nanoTime();
        try {
            File of = overlayFile(id);
            if (of.isFile()) of.delete();
            McmMapOverlay.invalidate(of);

            String wn = worldName(id);
            if (!dropWorld(wn)) { plugin.getLogger().warning("Sky Battle view " + id + ": previous world " + wn + " is still loaded"); done.accept(null); return; }
            building = true;
            final boolean gen = GENERATED.equals(id);
            final long seed = seed();
            final int teams = teams(), base = baseY(), flat = flatY(), lift = lift(), per = perTick();
            plugin.getLogger().info("Sky Battle view " + id + ": generating (seed " + seed + (gen ? ", teams " + teams : "") + ")...");
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                Object prepared;
                try {
                    prepared = gen ? prepareGenerated(teams, seed, base) : prepareIslands(seed, flat, lift);
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.SEVERE, "Sky Battle view " + id + ": generator failed", t);
                    Bukkit.getScheduler().runTask(plugin, () -> { building = false; done.accept(null); });
                    return;
                }
                final Object prep = prepared;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    try {
                        World w = createWorld(wn, gen);
                        if (w == null) { building = false; done.accept(null); return; }
                        Prepared p = (Prepared) prep;
                        long tGen = (System.nanoTime() - t0) / 1_000_000L;
                        paste(w, p.batch, per, () -> {
                            try {
                                p.finish(w);
                                Location spawn = p.spawn(w);
                                McmEditSpace sp = new McmEditSpace(w, p.originX, p.originY, p.originZ,
                                        p.sx - R - p.originX, p.sy - DOWN - p.originY, p.sz - R - p.originZ,
                                        p.sx + R - p.originX, p.sy + UP - p.originY, p.sz + R - p.originZ, spawn);
                                for (Map.Entry<String, Location> a : p.anchors(w).entrySet()) sp.anchor(a.getKey(), a.getValue());
                                for (String n : p.notes) sp.note(n);
                                sp.note("View-only: the world is rebuilt at every open and deleted afterwards, changes are never kept. /pfb works here.");
                                plugin.getLogger().info("Sky Battle view " + id + " ready in " + (System.nanoTime() - t0) / 1_000_000L
                                        + " ms (generate+prepare " + tGen + " ms), world " + wn);
                                building = false;
                                done.accept(sp);
                            } catch (Throwable t) {
                                plugin.getLogger().log(Level.SEVERE, "Sky Battle view " + id + ": finishing failed", t);
                                building = false;
                                done.accept(null);
                            }
                        });
                    } catch (Throwable t) {
                        plugin.getLogger().log(Level.SEVERE, "Sky Battle view " + id + ": build failed", t);
                        building = false;
                        done.accept(null);
                    }
                });
            });
        } catch (Throwable t) {
            building = false;
            plugin.getLogger().log(Level.SEVERE, "Sky Battle view " + id + ": could not build", t);
            done.accept(null);
        }
    }

    @Override public void overlayChanged(String id) { }

    @Override
    public void editClosed(String id, McmEditSpace space) {
        try {
            File of = overlayFile(id);
            if (of.isFile()) of.delete();
            McmMapOverlay.invalidate(of);
        } catch (Throwable ignored) { }
        World w = space == null ? null : space.world;
        if (w == null) w = Bukkit.getWorld(worldName(id));
        if (w == null) return;
        unloadSoon(w, 0);
    }

    private File overlayFile(String id) { return McmMapOverlay.file(plugin, id); }

    // ------------------------------------------------------------------ world handling
    private World createWorld(String wn, boolean gen) {
        WorldCreator wc = new WorldCreator(wn);
        wc.environment(World.Environment.NORMAL);
        wc.generateStructures(false);
        wc.generator(gen ? new VoidGen() : new FlatGen(flatY()));
        wc.biomeProvider(new PlainsOnly());
        World w = wc.createWorld();
        if (w == null) { plugin.getLogger().warning("Sky Battle view: the server could not create " + wn); return null; }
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
        return w;
    }

    /** Unload (without saving) and delete a leftover world of this name. False when it cannot be removed. */
    private boolean dropWorld(String wn) {
        World w = Bukkit.getWorld(wn);
        if (w != null) {
            try {
                for (Player p : new ArrayList<>(w.getPlayers())) p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
                w.removePluginChunkTickets(plugin);
                if (!Bukkit.unloadWorld(w, false)) return false;
            } catch (Throwable t) { return false; }
        }
        deleteFolder(new File(Bukkit.getWorldContainer(), wn));
        return true;
    }

    private void deleteFolder(File f) {
        if (!f.exists() || f.getName().equals(W_DL)) return; // the downloaded world is a source folder: never deleted
        try (Stream<Path> s = Files.walk(f.toPath())) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored) { } });
        } catch (Throwable t) {
            plugin.getLogger().warning("Sky Battle view: could not delete " + f.getName() + ": " + t);
        }
    }

    private void unloadSoon(World w, int attempt) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (Bukkit.getWorld(w.getName()) == null) { deleteFolder(new File(Bukkit.getWorldContainer(), w.getName())); return; }
            World lobby = Bukkit.getWorlds().get(0);
            for (Player p : new ArrayList<>(w.getPlayers())) if (attempt < 3) p.teleport(lobby.getSpawnLocation());
            boolean ok = false;
            try {
                w.removePluginChunkTickets(plugin);
                ok = w.getPlayers().isEmpty() && Bukkit.unloadWorld(w, false);
            } catch (Throwable ignored) { }
            if (ok) {
                plugin.getLogger().info("Sky Battle view world " + w.getName() + " unloaded (not saved)");
                deleteFolder(new File(Bukkit.getWorldContainer(), w.getName()));
            } else if (attempt < 5) unloadSoon(w, attempt + 1);
            else plugin.getLogger().warning("Sky Battle view world " + w.getName() + " could not be unloaded");
        }, attempt == 0 ? 5L : 20L);
    }

    /** Plugin disable: unload both view worlds without saving and delete them. */
    public void shutdown() {
        for (String wn : new String[]{W_GEN, W_ISL}) {
            try { dropWorld(wn); } catch (Throwable ignored) { }
        }
        World dl = Bukkit.getWorld(W_DL);
        if (dl != null) {
            try {
                for (Player p : new ArrayList<>(dl.getPlayers())) p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
                Bukkit.unloadWorld(dl, false);
            } catch (Throwable ignored) { }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSpawn(EntitySpawnEvent e) {
        if (e.getLocation().getWorld() == null) return;
        String n = e.getLocation().getWorld().getName();
        if (!n.equals(W_GEN) && !n.equals(W_ISL) && !n.equals(W_DL)) return;
        if (n.equals(W_DL) && !(e.getEntity() instanceof Player)) { e.setCancelled(true); return; }
        if (e.getEntity() instanceof LivingEntity && !(e.getEntity() instanceof Player) && !(e.getEntity() instanceof org.bukkit.entity.ArmorStand)) e.setCancelled(true);
    }

    // ------------------------------------------------------------------ downloaded arena
    /** Arena box of the downloaded map (world coordinates): the build lives at x 1961..2039, z -39..39, y 11..42; the lobby above at y 57..80. */
    private static final int DX0 = 1948, DX1 = 2052, DY0 = 0, DY1 = 80, DZ0 = -52, DZ1 = 52;

    /** Loads the world folder skybattle_downloaded (original 1.17 chunks of the arena, upgraded when loaded), removes command blocks
     * and (config view.downloaded-strip-barriers, default true) the invisible barrier walls, and hands the core the edit space. */
    private void buildDownloaded(Consumer<McmEditSpace> done) {
        long t0 = System.nanoTime();
        try {
            File of = overlayFile(DOWNLOADED);
            if (of.isFile()) of.delete();
            McmMapOverlay.invalidate(of);
            World w = Bukkit.getWorld(W_DL);
            if (w == null) {
                WorldCreator wc = new WorldCreator(W_DL);
                wc.environment(World.Environment.NORMAL);
                wc.generateStructures(false);
                wc.generator(new VoidGen());
                wc.biomeProvider(new PlainsOnly());
                w = wc.createWorld();
            }
            if (w == null) { plugin.getLogger().warning("Sky Battle view downloaded: the server could not load " + W_DL); done.accept(null); return; }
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
            w.setSpawnLocation(1970, 23, 0);
            final boolean strip = plugin.getConfig().getBoolean("view.downloaded-strip-barriers", true);
            int cmds = 0, barriers = 0;
            for (int cx = DX0 >> 4; cx <= DX1 >> 4; cx++) {
                for (int cz = DZ0 >> 4; cz <= DZ1 >> 4; cz++) {
                    org.bukkit.Chunk ch = w.getChunkAt(cx, cz);
                    for (org.bukkit.entity.Entity en : ch.getEntities()) if (!(en instanceof Player)) en.remove();
                    for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                        int wx = (cx << 4) + x, wz = (cz << 4) + z;
                        if (wx < DX0 || wx > DX1 || wz < DZ0 || wz > DZ1) continue;
                        for (int y = DY0; y <= DY1; y++) {
                            Block b = w.getBlockAt(wx, y, wz);
                            Material t = b.getType();
                            if (t == Material.COMMAND_BLOCK || t == Material.CHAIN_COMMAND_BLOCK || t == Material.REPEATING_COMMAND_BLOCK) { b.setType(Material.AIR, false); cmds++; }
                            else if (strip && t == Material.BARRIER) { b.setType(Material.AIR, false); barriers++; }
                        }
                    }
                }
            }
            Location spawn = new Location(w, 1970.5, 23, 0.5, -90f, 20f);
            McmEditSpace sp = new McmEditSpace(w, 2000, 0, 0, DX0 - 2000, DY0, DZ0, DX1 - 2000, DY1, DZ1, spawn);
            sp.anchor("red", spawn);
            sp.anchor("green", new Location(w, 2030.5, 23, 0.5, 90f, 20f));
            sp.anchor("blue", new Location(w, 2000.5, 23, 30.5, 180f, 20f));
            sp.anchor("yellow", new Location(w, 2000.5, 23, -29.5, 0f, 20f));
            sp.anchor("centre", new Location(w, 2000.5, 31, 0.5, 0f, 30f));
            sp.anchor("lobby", new Location(w, 2000.5, 78, 0.5, 0f, 0f));
            sp.note("View-only: daniellaur's minigames v3 - the 4-team Sky Battle arena (gift boxes, balloons, covered ring, mid). Changes are never kept.");
            sp.note("Original chests/shulkers/barrels keep their loot. Command blocks removed" + (strip ? ", invisible barrier walls removed" : "") + ".");
            plugin.getLogger().info("Sky Battle view downloaded ready in " + (System.nanoTime() - t0) / 1_000_000L + " ms (command blocks removed: " + cmds + ", barriers removed: " + barriers + ")");
            done.accept(sp);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Sky Battle view downloaded: could not build", t);
            done.accept(null);
        }
    }

    /** Whatever the downloaded world still holds, no entity except players lives there. */
    @EventHandler
    public void onEntitiesLoad(org.bukkit.event.world.EntitiesLoadEvent e) {
        if (!e.getWorld().getName().equals(W_DL)) return;
        for (org.bukkit.entity.Entity en : e.getEntities()) if (!(en instanceof Player)) en.remove();
    }

    // ------------------------------------------------------------------ prepared builds
    /** Everything computed off-thread; the main thread pastes the batch, then {@link #finish}. */
    abstract static class Prepared {
        Batch batch;
        int originX, originY, originZ;
        int sx, sy, sz;           // spawn block (world coordinates)
        float yaw;
        final List<String> notes = new ArrayList<>();
        LootChests loot;
        int teams, midChests;
        /** world x, y, z, loot table of every chest to fill with the loot catalogue */
        final List<Object[]> chestList = new ArrayList<>();

        /** Fill every chest with its loot catalogue. Returns how many were filled. */
        int fillChests(World w) {
            int n = 0;
            for (Object[] c : chestList)
                if (loot.fill(w, (int) c[0], (int) c[1], (int) c[2], (String) c[3], midChests, teams)) n++;
            return n;
        }

        Location spawn(World w) { return new Location(w, sx + 0.5, sy, sz + 0.5, yaw, 0f); }
        Map<String, Location> anchors(World w) { return Map.of(); }
        abstract void finish(World w);
    }

    private Prepared prepareGenerated(int teams, long seed, int base) {
        long t0 = System.nanoTime();
        SkyModel m = SkyBattleMap.generate(teams, seed);
        long tg = (System.nanoTime() - t0) / 1_000_000L;
        Batch b = new Batch(m.blocks.size() + 16);
        m.blocks.forEach((x, y, z, s) -> b.add(x, y + base, z, s));
        b.sort();
        Gen g = new Gen();
        g.batch = b;
        g.model = m;
        g.base = base;
        g.loot = loot;
        g.teams = teams;
        int mc = 0;
        for (SkyModel.Chest c : m.chests) {
            g.chestList.add(new Object[]{c.x(), c.y() + base, c.z(), c.table()});
            if (c.table().equals("mid")) mc++;
        }
        for (SkyModel.Dungeon d : m.dungeons) g.chestList.add(new Object[]{d.chestX(), d.chestY() + base, d.chestZ(), d.rewardTable()});
        g.midChests = Math.max(1, mc);
        for (Object[] c : g.chestList) loot.sections((String) c[3], g.midChests, teams);   // odds computed here, off the main thread
        g.originX = 0; g.originY = base; g.originZ = 0;
        int top = Integer.MIN_VALUE;
        for (int y = m.maxY + 2; y >= m.minY - 2; y--) if (m.blocks.get(0, y, 0) != null) { top = y; break; }
        if (top == Integer.MIN_VALUE) top = 0;
        g.sx = 0; g.sy = base + top + 1; g.sz = 0;
        g.yaw = 0;
        Map<String, Integer> themes = new LinkedHashMap<>();
        for (SkyModel.Island i : m.islands) themes.merge(i.theme().name(), 1, Integer::sum);
        g.notes.add("Generated map: " + m.blocks.size() + " blocks, " + m.islands.size() + " islands " + themes + ", radius " + m.mapRadius
                + ", teams " + m.teams + ", y " + (m.minY + base) + ".." + (m.maxY + base) + ", generated in " + tg + " ms.");
        g.notes.add("Spawn on top of the mid island. /mcm mapedit tp mid | team1.." + m.teams + " | Chests are empty, no mobs, no game logic.");
        return g;
    }

    private static final class Gen extends Prepared {
        SkyModel model;
        int base;

        @Override Map<String, Location> anchors(World w) {
            Map<String, Location> a = new LinkedHashMap<>();
            a.put("mid", spawn(w));
            for (SkyModel.Spawn s : model.spawns) {
                String k = "team" + (s.team() + 1);
                if (!a.containsKey(k)) a.put(k, new Location(w, s.x(), s.y() + base, s.z(), s.yaw(), 0f));
            }
            return a;
        }

        @Override void finish(World w) {
            int filled = fillChests(w);
            int labels = 0;
            for (SkyModel.Island i : model.islands) {
                boolean mid = i.theme() == SkyModel.Theme.MID;
                Location at = new Location(w, i.x() + 0.5, base + i.y() + (mid ? 48 : 14), i.z() + 0.5);
                List<String> tables = new ArrayList<>();
                for (Object[] c : chestList) {
                    // the island whose centre is closest (and within its radius) owns the chest
                    SkyModel.Island best = null;
                    double bd = Double.MAX_VALUE;
                    for (SkyModel.Island o : model.islands) {
                        double dh = Math.hypot((int) c[0] - o.x(), (int) c[2] - o.z());
                        double dy = Math.abs((int) c[1] - base - o.y());
                        if (dh <= o.radius() + 4 && dy <= 40 && dh < bd) { bd = dh; best = o; }
                    }
                    if (best == i) tables.add((String) c[3]);
                }
                label(w, at, i.id(), i.theme().name().toLowerCase() + (i.variant() == null || i.variant().isEmpty() ? "" : " / " + i.variant()),
                        LootChests.chestLabel(tables), 3f);
                labels++;
            }
            notes.add("Labels: " + labels + " floating text displays (id + theme + chest tables).");
            notes.add("Loot catalogue: " + filled + " chests hold one stack of every possible item; hover an item for its chance and amount.");
        }
    }

    private Prepared prepareIslands(long seed, int flat, int lift) {
        long t0 = System.nanoTime();
        final int MAXW = 560;
        Isl p = new Isl();
        p.loot = loot;
        p.teams = teams();
        p.midChests = 14;
        List<String> cellLog = new ArrayList<>();
        Batch b = new Batch(1 << 20);
        int cursorX = 0, cursorZ = 0, lineH = 0;
        String fam = null;
        for (String id : Islands.ALL) {
            Tpl t = Islands.byId(id, seed);
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            for (long k : t.blocks.keySet()) {
                int x = Tpl.kx(k), y = Tpl.ky(k), z = Tpl.kz(k);
                minX = Math.min(minX, x); maxX = Math.max(maxX, x); minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
            }
            if (t.blocks.isEmpty()) { minX = maxX = minY = maxY = minZ = maxZ = 0; }
            int half = Math.max(Math.max(-minX, maxX), Math.max(-minZ, maxZ));
            int cell = 2 * half + 20;
            String f = family(id);
            if (fam != null && (!f.equals(fam) || (cursorX > 0 && cursorX + cell > MAXW))) { cursorX = 0; cursorZ += lineH; lineH = 0; }
            fam = f;
            int cx = cursorX + cell / 2, cz = cursorZ + cell / 2;
            int oy = flat + lift - minY;
            final int fx = cx, fz = cz;
            for (Map.Entry<Long, String> e : t.blocks.entrySet()) {
                long k = e.getKey();
                b.add(Tpl.kx(k) + fx, Tpl.ky(k) + oy, Tpl.kz(k) + fz, e.getValue());
            }
            Isl.Cell c = new Isl.Cell(id, f, cx, cz, oy, minY, maxY, minZ, maxZ, half, t.blocks.size(), t.chests.size());
            p.cells.add(c);
            if (id.equals("mid")) p.midChests = Math.max(1, t.chests.size());
            for (Object[] ch : t.chests) {
                p.chestList.add(new Object[]{(int) ch[0] + fx, (int) ch[1] + oy, (int) ch[2] + fz, (String) ch[3]});
                c.tables.add((String) ch[3]);
            }
            cellLog.add(id + " @" + cx + "," + cz + " r=" + half + " blocks=" + t.blocks.size() + " chests=" + t.chests.size());
            cursorX += cell;
            lineH = Math.max(lineH, cell);
        }
        b.sort();
        for (Object[] c : p.chestList) loot.sections((String) c[3], p.midChests, p.teams);   // odds computed here, off the main thread
        p.batch = b;
        p.flat = flat;
        p.originX = 0; p.originY = flat; p.originZ = 0;
        p.sx = -8; p.sy = flat + 2; p.sz = -8;
        p.yaw = -45f;
        int total = 0;
        for (Isl.Cell c : p.cells) total += c.blocks;
        plugin.getLogger().info("Sky Battle view islands grid (" + cellLog.size() + " islands, x 0.." + MAXW + ", z 0.." + (cursorZ + lineH) + "): " + String.join("; ", cellLog));
        p.notes.add("Every island: " + p.cells.size() + " templates (Islands.ALL), " + total + " blocks, seed " + seed + ", built in " + (System.nanoTime() - t0) / 1_000_000L + " ms.");
        p.notes.add("Grid sorted by family (core, caves, dungeons, treasure, magic, rubble); each island floats " + lift + " above the flat, front (-z) has the sign post. /mcm mapedit tp <island id>");
        return p;
    }

    private static String family(String id) {
        if (id.equals("spawn") || id.equals("mid")) return "core";
        if (id.startsWith("cave")) return "cave";
        if (id.startsWith("dungeon")) return "dungeon";
        if (id.startsWith("treasure")) return "treasure";
        if (id.startsWith("rubble")) return "rubble";
        return "magic";
    }

    private static final class Isl extends Prepared {
        record Cell(String id, String family, int cx, int cz, int oy, int minY, int maxY, int minZ, int maxZ, int half, int blocks, int chests,
                    List<String> tables) {
            Cell(String id, String family, int cx, int cz, int oy, int minY, int maxY, int minZ, int maxZ, int half, int blocks, int chests) {
                this(id, family, cx, cz, oy, minY, maxY, minZ, maxZ, half, blocks, chests, new ArrayList<>());
            }
        }
        final List<Cell> cells = new ArrayList<>();
        int flat;

        @Override Map<String, Location> anchors(World w) {
            Map<String, Location> a = new LinkedHashMap<>();
            for (Cell c : cells) a.put(c.id, new Location(w, c.cx + 0.5, flat + 12, c.cz + c.minZ - 9.5, 0f, 10f));
            return a;
        }

        @Override void finish(World w) {
            int filled = fillChests(w);
            notes.add("Loot catalogue: " + filled + " chests hold one stack of every possible item; hover an item for its chance and amount.");
            for (Cell c : cells) {
                // sign post in front (north, -z) of the island on the flat
                int px = c.cx, pz = c.cz + c.minZ - 5;
                Block g = w.getBlockAt(px, flat + 1, pz);
                g.setBlockData(Bukkit.createBlockData("minecraft:oak_fence"), false);
                w.getBlockAt(px, flat + 2, pz).setBlockData(Bukkit.createBlockData("minecraft:oak_fence"), false);
                Block sb = w.getBlockAt(px, flat + 3, pz);
                sb.setBlockData(Bukkit.createBlockData("minecraft:oak_sign[rotation=8]"), false);
                if (sb.getState() instanceof Sign s) {
                    String[] parts = c.id.split("_", 2);
                    SignSide f = s.getSide(Side.FRONT);
                    f.line(0, Component.text(parts[0]));
                    f.line(1, Component.text(parts.length > 1 ? parts[1] : ""));
                    f.line(2, Component.text(c.blocks + " blocks"));
                    f.line(3, Component.text(c.chests + " chest" + (c.chests == 1 ? "" : "s")));
                    s.setWaxed(true);
                    s.update(true, false);
                }
                label(w, new Location(w, c.cx + 0.5, c.oy + c.maxY + 7, c.cz + 0.5), c.id,
                        c.family + " | " + c.blocks + " blocks | " + c.chests + " chests | r=" + c.half, LootChests.chestLabel(c.tables), 2f);
            }
        }
    }

    // ------------------------------------------------------------------ labels
    static void label(World w, Location at, String title, String sub, String chest, float scale) {
        w.spawn(at, TextDisplay.class, td -> {
            Component text = Component.text(title, NamedTextColor.WHITE, TextDecoration.BOLD).append(Component.newline())
                    .append(Component.text(sub, NamedTextColor.GRAY));
            if (chest != null) text = text.append(Component.newline()).append(Component.text(chest, NamedTextColor.GOLD));
            td.text(text);
            td.setBillboard(Display.Billboard.CENTER);
            td.setSeeThrough(true);
            td.setViewRange(4f);
            td.setPersistent(false);
            td.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale, scale, scale), new AxisAngle4f()));
        });
    }

    // ------------------------------------------------------------------ block batch + paste
    /** Growable block list (x, y, z, palette index) with a palette of vanilla block-data strings. */
    static final class Batch {
        int[] x, y, z, s;
        int n;
        final List<String> states = new ArrayList<>();
        final Map<String, Integer> index = new HashMap<>();
        long[] order;

        Batch(int cap) { x = new int[cap]; y = new int[cap]; z = new int[cap]; s = new int[cap]; }

        void add(int px, int py, int pz, String state) {
            if (n == x.length) {
                int c = n + (n >> 1) + 64;
                x = Arrays.copyOf(x, c); y = Arrays.copyOf(y, c); z = Arrays.copyOf(z, c); s = Arrays.copyOf(s, c);
            }
            Integer i = index.get(state);
            if (i == null) { i = states.size(); states.add(state); index.put(state, i); }
            x[n] = px; y[n] = py; z[n] = pz; s[n] = i;
            n++;
        }

        /** Order by chunk so every chunk is touched once. */
        void sort() {
            order = new long[n];
            for (int i = 0; i < n; i++) {
                long ck = (((x[i] >> 4) + 0x800L) & 0xFFF) << 12 | (((z[i] >> 4) + 0x800L) & 0xFFF);
                order[i] = ck << 32 | i;
            }
            Arrays.sort(order);
        }
    }

    private void paste(World w, Batch b, int perTick, Runnable done) {
        BlockData[] pal = new BlockData[b.states.size()];
        int bad = 0, fallback = 0;
        for (int i = 0; i < pal.length; i++) {
            String st = b.states.get(i);
            try { pal[i] = Bukkit.createBlockData(st); }
            catch (Throwable t) {
                // generator bug tolerance: retry with the block's default state (e.g. fences written with wall-style "north=none")
                int br = st.indexOf('[');
                try {
                    if (br > 0) { pal[i] = Bukkit.createBlockData(st.substring(0, br)); fallback++; plugin.getLogger().warning("Sky Battle view: invalid state '" + st + "', placed default state instead"); }
                    else throw t;
                } catch (Throwable t2) { bad++; plugin.getLogger().warning("Sky Battle view: unknown block state '" + st + "' skipped"); }
            }
        }
        final int badStates = bad;
        final int minH = w.getMinHeight(), maxH = w.getMaxHeight();
        final int[] cur = {0, 0, 0};          // index, placed, skipped
        final int[] lastCk = {-1};
        final org.bukkit.Chunk[] chunk = {null};
        final long start = System.nanoTime();
        final int[] ticks = {0};
        final org.bukkit.scheduler.BukkitTask[] task = new org.bukkit.scheduler.BukkitTask[1];
        task[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            try {
                long deadline = System.nanoTime() + 30_000_000L;
                int cnt = 0;
                ticks[0]++;
                while (cur[0] < b.n && cnt < perTick) {
                    long o = b.order[cur[0]];
                    int idx = (int) (o & 0xFFFFFFFFL);
                    int ck = (int) (o >>> 32);
                    int px = b.x[idx], py = b.y[idx], pz = b.z[idx];
                    if (ck != lastCk[0]) {
                        lastCk[0] = ck;
                        chunk[0] = w.getChunkAt(px >> 4, pz >> 4);
                        w.addPluginChunkTicket(px >> 4, pz >> 4, plugin);
                    }
                    BlockData d = pal[b.s[idx]];
                    if (d != null && py >= minH && py < maxH) { chunk[0].getBlock(px & 15, py, pz & 15).setBlockData(d, false); cur[1]++; }
                    else cur[2]++;
                    cur[0]++;
                    cnt++;
                    if ((cnt & 511) == 0 && System.nanoTime() > deadline) break;
                }
                if (cur[0] >= b.n) {
                    task[0].cancel();
                    int mism = verify(w, b, pal);
                    plugin.getLogger().info("Sky Battle view " + w.getName() + ": pasted " + cur[1] + " of " + b.n + " blocks in " + ticks[0] + " ticks / "
                            + (System.nanoTime() - start) / 1_000_000L + " ms (skipped " + cur[2] + ", unknown states " + badStates + ", sample mismatches " + mism + "/2000)");
                    done.run();
                }
            } catch (Throwable t) {
                task[0].cancel();
                plugin.getLogger().log(Level.SEVERE, "Sky Battle view paste failed", t);
                building = false;
                // the core's 3 minute timeout closes the session; unload the half-built world
                unloadSoon(w, 0);
            }
        }, 1L, 1L);
    }

    /** Re-read 2000 random placed blocks and compare with what was meant to be placed. */
    private int verify(World w, Batch b, BlockData[] pal) {
        if (b.n == 0) return 0;
        Random r = new Random(1);
        int bad = 0;
        for (int i = 0; i < 2000; i++) {
            int idx = r.nextInt(b.n);
            BlockData want = pal[b.s[idx]];
            if (want == null) continue;
            if (b.y[idx] < w.getMinHeight() || b.y[idx] >= w.getMaxHeight()) continue;
            BlockData got = w.getBlockAt(b.x[idx], b.y[idx], b.z[idx]).getBlockData();
            // later entries can overwrite earlier ones only if two entries share a cell (never for one model)
            if (!got.getMaterial().equals(want.getMaterial())) bad++;
        }
        return bad;
    }

    // ------------------------------------------------------------------ generators
    private static final class VoidGen extends ChunkGenerator {
        @Override public boolean shouldGenerateNoise() { return false; }
        @Override public boolean shouldGenerateSurface() { return false; }
        @Override public boolean shouldGenerateCaves() { return false; }
        @Override public boolean shouldGenerateDecorations() { return false; }
        @Override public boolean shouldGenerateMobs() { return false; }
        @Override public boolean shouldGenerateStructures() { return false; }
    }

    /** Superflat: bedrock, stone, two dirt, grass on top at {@code top}. */
    private static final class FlatGen extends ChunkGenerator {
        private final int top;
        FlatGen(int top) { this.top = top; }

        @Override
        public void generateSurface(WorldInfo wi, Random r, int cx, int cz, ChunkData d) {
            int min = wi.getMinHeight();
            d.setRegion(0, min, 0, 16, min + 1, 16, Material.BEDROCK);
            d.setRegion(0, min + 1, 0, 16, top - 2, 16, Material.STONE);
            d.setRegion(0, top - 2, 0, 16, top, 16, Material.DIRT);
            d.setRegion(0, top, 0, 16, top + 1, 16, Material.GRASS_BLOCK);
        }
        @Override public boolean shouldGenerateNoise() { return false; }
        @Override public boolean shouldGenerateSurface() { return false; }
        @Override public boolean shouldGenerateCaves() { return false; }
        @Override public boolean shouldGenerateDecorations() { return false; }
        @Override public boolean shouldGenerateMobs() { return false; }
        @Override public boolean shouldGenerateStructures() { return false; }
    }

    private static final class PlainsOnly extends BiomeProvider {
        @Override public Biome getBiome(WorldInfo wi, int x, int y, int z) { return Biome.PLAINS; }
        @Override public List<Biome> getBiomes(WorldInfo wi) { return List.of(Biome.PLAINS); }
    }
}
