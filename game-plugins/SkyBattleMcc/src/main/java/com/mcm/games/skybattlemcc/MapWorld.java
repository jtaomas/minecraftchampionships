package com.mcm.games.skybattlemcc;

import com.mcm.api.McmBuild;
import com.mcm.api.McmFx;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.DoubleConsumer;
import java.util.logging.Level;
import java.util.stream.Stream;

/**
 * Owns the Sky Battle world: picks the generator, places a {@link MapModel}, fills chests, and wipes every chunk
 * the map or the players touched so each game starts from a fresh map.
 */
final class MapWorld {
    static final String WORLD_NAME = "mcc_skybattlemcc";

    private final JavaPlugin plugin;
    private World world;
    private MapModel model;
    private int baseY = 100;
    /** Chunks that may contain non-air blocks (map footprint + anything players/physics changed). */
    private final Set<Long> dirty = new HashSet<>();
    /** Blocks players placed this round (owner 2026-12-01: only these and the gold/diamond nodes can be mined). */
    final Set<Long> placed = new HashSet<>();
    static long blockKey(Block b) { return ((long) (b.getX() & 0x3FFFFFF) << 38) | ((long) (b.getZ() & 0x3FFFFFF) << 12) | (b.getY() & 0xFFF); }
    private McmBuild.BuildQueue queue;
    private BukkitTask clearTask;
    private int generation;
    private final Map<String, BlockData> dataCache = new HashMap<>();
    private MccLoot loot;
    private long generateMs;

    MapWorld(JavaPlugin plugin) { this.plugin = plugin; }

    World world() { return world; }
    MapModel model() { return model; }
    int baseY() { return baseY; }
    Map<String, Integer> chestCounts() { return loot == null ? Map.of() : loot.counts(); }
    void bind(MccLoot loot) { this.loot = loot; }
    long generateMs() { return generateMs; }
    boolean busy() { return (queue != null && queue.isRunning()) || clearTask != null; }

    // ------------------------------------------------------------------ world

    /** Load or create the void world. The first time per server start a stale folder is deleted (clean map). */
    World ensureWorld() {
        World w = Bukkit.getWorld(WORLD_NAME);
        // Multiverse may have loaded the folder as a normal world (vanilla terrain around the map): drop it and
        // re-create it void, like TGTTOS does.
        if (w != null) {
            org.bukkit.generator.ChunkGenerator gen = w.getGenerator();
            if (gen == null || !gen.getClass().getSimpleName().contains("Void")) {
                plugin.getLogger().warning("Sky Battle: world " + WORLD_NAME + " was loaded with generator "
                        + (gen == null ? "vanilla" : gen.getClass().getName()) + "; unloading it to re-create it as a void world.");
                for (org.bukkit.entity.Player p : new java.util.ArrayList<>(w.getPlayers())) {
                    p.teleport(Bukkit.getWorlds().get(0).getSpawnLocation());
                }
                if (!Bukkit.unloadWorld(w, false)) {
                    plugin.getLogger().severe("Sky Battle: could not unload " + WORLD_NAME + "; terrain may show around the map.");
                }
                w = null;
            }
        }
        if (w == null) {
            File folder = new File(Bukkit.getWorldContainer(), WORLD_NAME);
            if (folder.exists()) deleteFolder(folder.toPath());
            w = McmBuild.voidWorld(WORLD_NAME);
        } else {
            McmBuild.voidWorld(WORLD_NAME); // re-apply gamerules
        }
        world = w;
        if (w != null) {
            w.setGameRule(GameRule.KEEP_INVENTORY, false);
            w.setGameRule(GameRule.DO_TILE_DROPS, true);
            w.setGameRule(GameRule.DO_ENTITY_DROPS, true);
            w.setGameRule(GameRule.SPECTATORS_GENERATE_CHUNKS, false);
            w.setGameRule(GameRule.SHOW_DEATH_MESSAGES, false);
            w.setPVP(true);
            w.setAutoSave(false);
        }
        return w;
    }

    private void deleteFolder(Path root) {
        try (Stream<Path> s = Files.walk(root)) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored) {} });
        } catch (IOException e) {
            plugin.getLogger().warning("Sky Battle: could not delete old world folder: " + e);
        }
    }

    // ------------------------------------------------------------------ generator

    /** The MCC Sky Battle recreations (maps by Noxcrew / Minecraft Championship). */
    static final List<String> RECREATED = List.of("blizzard", "coral", "metro");
    /** Every value map.layout accepts. */
    static final List<String> LAYOUTS = List.of("rotate", "random", "blizzard", "coral", "metro", "islands");
    private int rotation = new Random().nextInt(RECREATED.size());
    private String lastLayout = "";
    /** Set by the core map picker (/mcm map, admin menu): the next game plays this map once. */
    volatile String forcedLayout;
    /** The layout of the game being played (or last built). */
    volatile String currentLayout = "";

    /** Maps already played in the current game (per-round rotation). */
    private final java.util.Set<String> playedThisGame = new java.util.HashSet<>();

    /** True when map.layout makes each round a different map (rotate / random and map.rotate-each-round). */
    boolean rotatesEachRound() {
        String l = plugin.getConfig().getString("map.layout", "rotate").toLowerCase(java.util.Locale.ROOT);
        return plugin.getConfig().getBoolean("map.rotate-each-round", true) && (l.equals("rotate") || l.equals("random"))
                && RECREATED.contains(currentLayout);
    }

    /**
     * owner 2026-12-09 ("Coral was played 3 times"): the map for the next round of the same game. map.layout rotate = the next of
     * Blizzard, Coral, Metro after the one just played; random = one not yet played this game. A fixed map.layout (or
     * map.rotate-each-round: false) keeps the current map.
     */
    String nextRoundLayout() {
        String c = currentLayout;
        if (!rotatesEachRound()) return c;
        String l = plugin.getConfig().getString("map.layout", "rotate").toLowerCase(java.util.Locale.ROOT);
        String pick;
        if (l.equals("random")) {
            List<String> pool = new ArrayList<>(RECREATED);
            pool.removeAll(playedThisGame);
            if (pool.isEmpty()) { playedThisGame.clear(); pool.addAll(RECREATED); pool.remove(c); }
            pick = pool.get(new Random().nextInt(pool.size()));
        } else {
            int i = RECREATED.indexOf(c);
            pick = RECREATED.get(Math.floorMod(i + 1, RECREATED.size()));
            rotation = i + 2;                                   // the next game starts on the map after this one
        }
        playedThisGame.add(pick);
        lastLayout = pick;
        currentLayout = pick;
        return pick;
    }

    /**
     * map.layout: a map name, "rotate" (Blizzard, Coral, Metro in turn) or "random" (any of the three, never the same one twice
     * in a row). Called once per game for round 1; later rounds use {@link #nextRoundLayout()}.
     */
    String resolveLayout() {
        playedThisGame.clear();
        String l = plugin.getConfig().getString("map.layout", "rotate").toLowerCase(java.util.Locale.ROOT);
        String pick;
        String f = forcedLayout;
        forcedLayout = null;
        if (f != null) pick = f;
        else if (l.equals("rotate")) pick = RECREATED.get(Math.floorMod(rotation++, RECREATED.size()));
        else if (l.equals("random")) {
            List<String> pool = new ArrayList<>(RECREATED);
            pool.remove(lastLayout);
            pick = pool.get(new Random().nextInt(pool.size()));
        } else pick = l;
        lastLayout = pick;
        currentLayout = pick;
        playedThisGame.add(pick);
        return pick;
    }

    /** Generate a Sky Battle map (pure Java, safe off the main thread). Bounds are re-measured. */
    MapModel generate(int wedges, long seed, java.util.logging.Logger log) {
        return generate(wedges, seed, resolveLayout(), log);
    }

    /** Generate the given layout (pure Java, safe off the main thread). Bounds are re-measured. */
    MapModel generate(int wedges, long seed, String layout, java.util.logging.Logger log) {
        long t0 = System.nanoTime();
        log.info("Sky Battle: map layout " + layout);
        MapModel m = SbMap.generate(wedges, seed, layout);
        measure(m, log);
        generateMs = (System.nanoTime() - t0) / 1_000_000L;
        return m;
    }

    /** Re-measure minY/maxY/mapRadius from the actual blocks (the runtime relies on them for void, build cap, border). */
    static void measure(MapModel m, java.util.logging.Logger log) {
        int[] b = {Integer.MAX_VALUE, Integer.MIN_VALUE};
        double[] r = {0};
        m.blocks.forEach((x, y, z, s) -> {
            if (y < b[0]) b[0] = y;
            if (y > b[1]) b[1] = y;
            double dx = x - m.castleX, dz = z - m.castleZ;
            double d = dx * dx + dz * dz;
            if (d > r[0]) r[0] = d;
        });
        if (b[0] == Integer.MAX_VALUE) { log.warning("Sky Battle: generated map has no blocks"); return; }
        if (b[0] != m.minY || b[1] != m.maxY) { m.minY = b[0]; m.maxY = b[1]; }
        int rad = (int) Math.ceil(Math.sqrt(r[0]));
        if (rad > m.mapRadius) {
            log.info("Sky Battle: map blocks reach radius " + rad + " (model said " + m.mapRadius + "); using " + rad);
            m.mapRadius = rad;
        }
        if (m.spawns.isEmpty()) log.warning("Sky Battle: generated map has no spawns");
    }

    // ------------------------------------------------------------------ coordinates

    Location toWorld(double x, double y, double z) { return new Location(world, x, baseY + y, z); }

    Location castleCentre() {
        if (model == null) return new Location(world, 0.5, baseY + 1, 0.5);
        return new Location(world, model.castleX + 0.5, baseY + model.castleY + 1, model.castleZ + 0.5);
    }

    Location overview() {
        Location l = castleCentre().add(0, 30, 0);
        l.setPitch(60);
        return l;
    }

    int minWorldY() { return model == null ? baseY - 40 : baseY + model.minY; }
    int maxWorldY() { return model == null ? baseY + 80 : baseY + model.maxY; }
    int mapRadius() { return model == null ? 170 : model.mapRadius; }

    static long chunkKey(int cx, int cz) { return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL); }

    void markDirtyBlock(int x, int z) { dirty.add(chunkKey(x >> 4, z >> 4)); }

    void markDirty(Block b) { if (b != null) markDirtyBlock(b.getX(), b.getZ()); }

    // ------------------------------------------------------------------ build

    /**
     * Wipe the old map, then place the model, recolour team markers, fill chests and brewing stands, kick fluids.
     * {@code wedgeColours} maps wedge index to its owner's colour. Runs over several ticks; {@code done} on the main thread.
     */
    void build(MapModel m, Settings s, Random rnd, Map<Integer, ChatColor> wedgeColours,
               DoubleConsumer progress, Runnable done) {
        cancel();
        if (world == null) ensureWorld();
        if (world == null) { plugin.getLogger().severe("Sky Battle: world missing, cannot build"); return; }
        this.model = m;
        this.baseY = s.baseY;
        final int gen = ++generation;
        final long tBuild = System.nanoTime();
        clear(progress == null ? null : p -> progress.accept(p * 0.4), () -> {
            if (gen != generation) return;
            plugin.getLogger().info("Sky Battle: old map wiped in " + (System.nanoTime() - tBuild) / 1_000_000L + " ms");
            place(m, s, rnd, wedgeColours, progress, done, gen);
        });
    }

    private void place(MapModel m, Settings s, Random rnd, Map<Integer, ChatColor> wedgeColours,
                       DoubleConsumer progress, Runnable done, int gen) {
        World w = world;
        final long tPlace = System.nanoTime();
        queue = new McmBuild.BuildQueue(plugin, s.blocksPerTick);
        final McmBuild.BuildQueue q = queue;
        List<int[]> fluids = new ArrayList<>();
        final int by = baseY;
        m.blocks.forEach((x, y, z, b) -> {
            int wy = by + y;
            if (wy < w.getMinHeight() || wy >= w.getMaxHeight()) return;
            dirty.add(chunkKey(x >> 4, z >> 4));
            q.set(w, x, wy, z, data(b));
            if (b.startsWith("minecraft:water") || b.startsWith("minecraft:lava")) fluids.add(new int[]{x, wy, z});
        });
        for (MapModel.TeamMarker tm : m.teamMarkers) {
            ChatColor c = wedgeColours.getOrDefault(tm.wedge(), ChatColor.WHITE);
            String dye = McmFx.dyeOf(c).name().toLowerCase(java.util.Locale.ROOT);
            q.set(w, tm.x(), by + tm.y(), tm.z(), data("minecraft:" + dye + tm.suffix()));
        }
        q.run(() -> {
            long t0 = System.nanoTime();
            placed.clear();
            loot.onBuilt(w, by, m, rnd);
            plugin.getLogger().info("[SBM] barrel sample: " + loot.sample());
            plugin.getLogger().info("Sky Battle: barrels placed in " + (System.nanoTime() - t0) / 1_000_000L + " ms (" + loot.counts() + ")");
        });
        if (s.fluidPhysics && !fluids.isEmpty()) q.run(() -> kickFluids(fluids));
        q.then(() -> {
            if (gen != generation) return;
            plugin.getLogger().info("Sky Battle: map placed " + m.blocks.size() + " blocks in " + (System.nanoTime() - tPlace) / 1_000_000L + " ms");
            if (progress != null) progress.accept(1.0);
            if (done != null) done.run();
        });
        if (progress != null) {
            BukkitTask[] t = new BukkitTask[1];
            t[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                if (gen != generation || !q.isRunning()) { t[0].cancel(); return; }
                progress.accept(0.4 + 0.6 * q.progress());
            }, 5L, 10L);
        }
        q.start();
    }

    BlockData data(String s) {
        BlockData d = dataCache.get(s);
        if (d != null) return d;
        try {
            d = Bukkit.createBlockData(s);
        } catch (IllegalArgumentException e) {
            int i = s.indexOf('[');
            try { d = Bukkit.createBlockData(i > 0 ? s.substring(0, i) : s); }
            catch (IllegalArgumentException e2) { d = Material.STONE.createBlockData(); }
            plugin.getLogger().warning("Sky Battle: bad block state '" + s + "', using " + d.getAsString());
        }
        dataCache.put(s, d);
        return d;
    }

    /** Re-place fluids with physics so they start flowing (cobblestone generators). */
    private void kickFluids(List<int[]> fluids) {
        BlockData air = Material.AIR.createBlockData();
        for (int[] p : fluids) {
            Block b = world.getBlockAt(p[0], p[1], p[2]);
            BlockData d = b.getBlockData();
            Material t = d.getMaterial();
            if (t != Material.WATER && t != Material.LAVA) continue;
            b.setBlockData(air, false);
            b.setBlockData(d, true);
        }
    }

    // ------------------------------------------------------------------ cleanup

    /** Wipe every dirty chunk (all non-air blocks, block entities and non-player entities). */
    void clear(java.util.function.DoubleConsumer progress, Runnable done) {
        if (clearTask != null) { clearTask.cancel(); clearTask = null; }
        if (world == null) { if (done != null) done.run(); return; }
        final World w = world;
        final int minH = w.getMinHeight(), maxH = w.getMaxHeight();
        final List<Long> todo = new ArrayList<>(dirty);
        final int total = Math.max(1, todo.size());
        final long budget = Math.max(2, plugin.getConfig().getInt("map.clear-ms-per-tick", 20)) * 1_000_000L;
        for (Entity e : new ArrayList<>(w.getEntities())) if (!(e instanceof Player)) e.remove();
        final Iterator<Long> it = todo.iterator();
        final int[] doneCount = {0};
        clearTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long end = System.nanoTime() + budget;
            while (it.hasNext() && System.nanoTime() < end) {
                long k = it.next();
                int cx = (int) (k >> 32), cz = (int) k;
                try {
                    clearChunk(w, cx, cz, minH, maxH);
                    dirty.remove(k);
                } catch (Throwable t) {
                    plugin.getLogger().warning("Sky Battle: failed to clear chunk " + cx + "," + cz + ": " + t);
                }
                doneCount[0]++;
            }
            if (progress != null) progress.accept(doneCount[0] / (double) total);
            if (!it.hasNext()) {
                if (clearTask != null) { clearTask.cancel(); clearTask = null; }
                for (Entity e : new ArrayList<>(w.getEntities())) if (!(e instanceof Player)) e.remove();
                if (done != null) {
                    try { done.run(); } catch (Throwable t) { plugin.getLogger().log(Level.SEVERE, "Sky Battle: after-clear step failed", t); }
                }
            }
        }, 1L, 1L);
    }

    private static void clearChunk(World w, int cx, int cz, int minH, int maxH) {
        Chunk ch = w.getChunkAt(cx, cz);
        for (Entity e : ch.getEntities()) if (!(e instanceof Player)) e.remove();
        ChunkSnapshot snap = ch.getChunkSnapshot(false, false, false);
        int sections = (maxH - minH) >> 4;
        for (int sy = 0; sy < sections; sy++) {
            if (snap.isSectionEmpty(sy)) continue;
            int y0 = minH + (sy << 4);
            for (int y = y0; y < y0 + 16; y++) for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                if (!snap.getBlockType(x, y, z).isAir()) ch.getBlock(x, y, z).setType(Material.AIR, false);
            }
        }
    }

    /** Stop any build/clear in progress (the dirty set is kept, so the next clear still wipes everything). */
    void cancel() {
        generation++;
        if (queue != null) { queue.cancel(); queue = null; }
        if (clearTask != null) { clearTask.cancel(); clearTask = null; }
    }

    /** Cancel and wipe the world (between games). */
    void wipe(Runnable done) {
        cancel();
        final long t0 = System.nanoTime();
        clear(null, () -> {
            plugin.getLogger().info("Sky Battle: map wiped in " + (System.nanoTime() - t0) / 1_000_000L + " ms");
            if (done != null) done.run();
        });
    }
}
