package com.mcm.games.bingo;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;

/**
 * Owns the survival world "mcc_bingo" and its own Nether "mcc_bingo_nether" (owner 2026-12-18: Nether on, never the
 * server's shared world_nether). Both are regenerated with the same fresh random seed at every server start, used one
 * area per game, and deleted at the next start.
 *
 * Deletion is deliberately paranoid: the only folders that can ever be removed are exactly
 * {@code <world container>/mcc_bingo} and {@code <world container>/mcc_bingo_nether}, they must not be symlinks, they
 * must not be loaded, and they must not be (or contain) the server's main world.
 */
public final class BingoWorld {
    public static final String NAME = "mcc_bingo";
    /** The Bingo Nether: portals in mcc_bingo lead here (coordinates / 8) and back (x 8). */
    public static final String NETHER_NAME = NAME + "_nether";
    /** Nether coordinate scale (vanilla). */
    static final int NETHER_SCALE = 8;

    private final Plugin plugin;
    private final Logger log;
    private BukkitTask pendingCleanup;

    public BingoWorld(Plugin plugin) {
        this.plugin = plugin;
        this.log = plugin.getLogger();
    }

    /**
     * Distance between the centres of consecutive game areas. The border is 800 wide, so areas never overlap and
     * every game plays on terrain nobody has touched.
     */
    static final int AREA_SPACING = 4096;
    static final int BORDER = 800;   // owner 2026-11-29: was 1200 (too big); same 13 biomes, same cave rate per chunk

    /** Index of the next game area (area 0 around the world spawn is never used: its chunks predate the layout). */
    private int nextArea = 1;
    private final BingoBiomeProvider biomes = new BingoBiomeProvider();
    private java.util.concurrent.CompletableFuture<AreaLayout> pending;
    private int pendingIndex = -1;
    private Settings settings = new Settings();

    public World get() { return Bukkit.getWorld(NAME); }

    /** The Bingo Nether, or null if it could not be created. */
    public World nether() { return Bukkit.getWorld(NETHER_NAME); }

    /** True for mcc_bingo and mcc_bingo_nether. */
    static boolean isBingoWorld(World w) { return w != null && (NAME.equals(w.getName()) || NETHER_NAME.equals(w.getName())); }

    void settings(Settings s) { this.settings = s; }

    /**
     * Plugin enable: generate a fresh mcc_bingo (random seed) now, at server start. Creating a world at game start
     * stalls the main thread for seconds (world creation + synchronous spawn-area generation), so it is never done
     * then. Each game uses a new area of this world instead (see {@link #nextArea}).
     */
    public World prepare() {
        if (Bukkit.getWorld(NAME) == null) deleteFolderSafely(NAME);
        if (Bukkit.getWorld(NETHER_NAME) == null) deleteFolderSafely(NETHER_NAME);
        World w = createFresh();
        nextArea = 1;
        if (w != null) prefetch(w, nextArea);
        return w;
    }

    /** Starts planning area {@code index} on a background thread (noise sampling only, no chunks). */
    private void prefetch(World w, int index) {
        if (pendingIndex == index && pending != null) return;
        final org.bukkit.generator.BiomeProvider vanilla;
        try { vanilla = w.vanillaBiomeProvider(); } catch (Throwable t) { pending = null; pendingIndex = -1; return; }
        final long seed = w.getSeed();
        final boolean place = settings.placeStructures;
        final double maxOcean = settings.maxOceanPercent / 100.0;
        final org.bukkit.generator.WorldInfo info = w;
        pendingIndex = index;
        java.util.concurrent.CompletableFuture<AreaLayout> f = java.util.concurrent.CompletableFuture.supplyAsync(() -> plan(info, vanilla, seed, index, place, maxOcean));
        pending = f;
        f.thenAccept(l -> {
            if (l == null || !plugin.isEnabled()) return;
            try {
                Bukkit.getScheduler().runTask(plugin, () -> warm(w, l));
            } catch (Throwable ignored) { /* plugin disabling */ }
        });
    }

    /** Chunks a game needs loaded before it can start: around the start and around every structure site. */
    static java.util.Set<Long> preloadKeys(AreaLayout l) { return AreaLayout.preloadKeys(l); }

    // ---- warm-up: the structure and start chunks of the NEXT area are generated while the lobby / previous game is running,
    // so a game does not wait for a minute of world generation when it starts. Held by plugin tickets until that game releases them.
    private final java.util.Map<Integer, java.util.Set<Long>> warm = new java.util.HashMap<>();

    /** True while a game is loading its own area: the next area's warm-up waits so it does not slow that game's start down. */
    private boolean preparing;
    private AreaLayout deferred;

    /** A game has finished loading its area (or was cancelled): start any warm-up that was waiting. */
    void donePreparing() {
        preparing = false;
        AreaLayout l = deferred;
        deferred = null;
        World w = get();
        if (l != null && w != null) warm(w, l);
    }

    private void warm(World w, AreaLayout l) {
        try {
            if (preparing) { deferred = l; return; }
            if (!settings.warmNextArea || !plugin.isEnabled() || Bukkit.getWorld(NAME) != w || warm.containsKey(l.index)) return;
            biomes.register(l);   // the biomes of that area must be known before any of its chunks generate
            java.util.Set<Long> keys = preloadKeys(l);
            warm.put(l.index, keys);
            log.info("Warming " + keys.size() + " chunks of the next Bingo area (" + l.index + ") in the background.");
            for (long k : keys) {
                final int cx = (int) (k >> 32), cz = (int) k;
                w.getChunkAtAsync(cx, cz, true).thenAccept(c -> {
                    if (c != null && warm.containsKey(l.index)) w.addPluginChunkTicket(cx, cz, plugin);
                });
            }
        } catch (Throwable t) {
            log.warning("Warm-up of the next area failed (the game will generate it when it starts): " + t);
        }
    }

    /** Releases the warm-up tickets of area {@code index} (its game is over the preparation phase). */
    void releaseWarm(int index) {
        java.util.Set<Long> keys = warm.remove(index);
        World w = Bukkit.getWorld(NAME);
        if (keys == null || w == null) return;
        for (long k : keys) w.removePluginChunkTicket((int) (k >> 32), (int) k, plugin);
    }

    private static AreaLayout plan(org.bukkit.generator.WorldInfo info, org.bukkit.generator.BiomeProvider vanilla,
                                   long seed, int index, boolean place, double maxOcean) {
        AreaLayout.Sampler s = (x, y, z) -> vanilla.getBiome(info, x, y, z);
        return AreaLayout.plan(index, index * AREA_SPACING, 0, BORDER / 2, seed, s, place, maxOcean);
    }

    /**
     * The plan of a fresh, never-visited area for the next game, with the border moved there and its layout handed
     * to the biome provider (before any of its chunks generate). Usually planned in the background already; if not,
     * planned now (a few thousand noise samples, tens of milliseconds). Null if the world is missing.
     */
    public AreaLayout nextArea() {
        cancelPendingCleanup();
        World w = get();
        if (w == null) {
            w = createFresh(); // only if something unloaded it; normally created at enable
            if (w == null) return null;
            nextArea = 1;
        }
        configure(w);
        preparing = true;   // released by BingoGame (donePreparing) once the chunks of this game are loaded
        int index = nextArea++;
        AreaLayout layout = null;
        long t0 = System.nanoTime();
        if (pending != null && pendingIndex == index) {
            try { layout = pending.get(); } catch (Exception e) { log.warning("Area planning failed: " + e); }
        }
        if (layout == null) {
            try { layout = plan(w, w.vanillaBiomeProvider(), w.getSeed(), index, settings.placeStructures, settings.maxOceanPercent / 100.0); }
            catch (Throwable t) { log.severe("Could not plan Bingo area: " + t); return null; }
        }
        pending = null;
        pendingIndex = -1;
        if (!(w.getGenerator() == null && biomesAttached(w))) {
            log.warning(NAME + " was not created by this plugin instance; the biome layout may not apply.");
        }
        biomes.register(layout);
        log.info("Bingo " + layout.describe() + String.format(" (%.0f ms wait)", (System.nanoTime() - t0) / 1e6));
        WorldBorder border = w.getWorldBorder();
        border.setCenter(layout.cx + 0.5, layout.cz + 0.5);
        border.setSize(BORDER);
        border.setWarningDistance(16);
        World n = nether();
        if (n == null) n = createNether(w.getSeed());
        if (n != null) {
            configureNether(n);
            WorldBorder nb = n.getWorldBorder();   // the overworld border / 8, centre / 8
            nb.setCenter(Math.floorDiv(layout.cx, NETHER_SCALE) + 0.5, Math.floorDiv(layout.cz, NETHER_SCALE) + 0.5);
            nb.setSize(BORDER / (double) NETHER_SCALE);
            nb.setWarningDistance(4);
        }
        prefetch(w, nextArea);
        return layout;
    }

    private boolean biomesAttached(World w) {
        return w.getBiomeProvider() == biomes;
    }

    /** Unload + delete any previous mcc_bingo, then generate a new one with a random seed (enable only). */
    private World createFresh() {
        cancelPendingCleanup();
        unloadAndDelete();
        World existing = Bukkit.getWorld(NAME);
        if (existing != null) {
            log.warning("Could not unload the old " + NAME + "; reusing it.");
            configure(existing);
            return existing;
        }
        long seed = Long.getLong("mcmbingo.seed", ThreadLocalRandom.current().nextLong()); // property: tests only
        WorldCreator wc = new WorldCreator(NAME)
                .environment(World.Environment.NORMAL)
                .type(WorldType.NORMAL)
                .generateStructures(true)
                .biomeProvider(biomes)
                .seed(seed);
        World w = wc.createWorld();
        if (w == null) {
            log.severe("Failed to create world " + NAME);
            return null;
        }
        biomes.attachVanilla(w.vanillaBiomeProvider());
        if (settings.cleanFloaters) w.getPopulators().add(new FloatCleaner());   // removes stray rock/ore with air on all 6 sides
        if (settings.caveSystems > 0)   // 0 = vanilla caves only (default)
            w.getPopulators().add(new ExtraCaves(settings.caveSystems, settings.caveEntrances, settings.caveOre));
        log.info("Generated " + NAME + " with seed " + seed);
        configure(w);
        // Don't keep spawn chunks loaded and ticking for the whole session; each game preloads its own area.
        w.setGameRule(GameRule.SPAWN_CHUNK_RADIUS, 0);
        createNether(seed);
        return w;
    }

    /**
     * The Bingo Nether (same seed). Only its spawn area is generated now; each game's Nether area (the overworld border
     * / 8, about 7x7 chunks) is generated in the background once that game is running (see BingoGame).
     */
    private World createNether(long seed) {
        World existing = Bukkit.getWorld(NETHER_NAME);
        if (existing != null) { configureNether(existing); return existing; }
        long t0 = System.nanoTime();
        World n;
        try {
            n = new WorldCreator(NETHER_NAME).environment(World.Environment.NETHER).generateStructures(true).seed(seed).createWorld();
        } catch (Throwable t) {
            log.severe("Failed to create " + NETHER_NAME + ": " + t);
            return null;
        }
        if (n == null) { log.severe("Failed to create " + NETHER_NAME + " (the Nether stays closed in Bingo)"); return null; }
        n.setGameRule(GameRule.SPAWN_CHUNK_RADIUS, 0);
        configureNether(n);
        log.info(String.format("Generated %s with seed %d (%.0f ms)", NETHER_NAME, seed, (System.nanoTime() - t0) / 1e6));
        return n;
    }

    /** Game rules of the Bingo Nether: like mcc_bingo (keep inventory, instant respawn, PvP), vanilla Nether mob caps. */
    private void configureNether(World n) {
        Settings s = settings;
        n.setGameRule(GameRule.KEEP_INVENTORY, true);
        n.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
        n.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        n.setGameRule(GameRule.DO_INSOMNIA, false);
        n.setGameRule(GameRule.DO_MOB_SPAWNING, s.mobSpawning);
        n.setGameRule(GameRule.DO_TRADER_SPAWNING, false);
        n.setGameRule(GameRule.DO_PATROL_SPAWNING, false);
        n.setGameRule(GameRule.NATURAL_REGENERATION, true);
        n.setGameRule(GameRule.SPAWN_RADIUS, 0);
        n.setSpawnFlags(s.mobSpawning, s.mobSpawning);   // server.properties spawn-monsters=false would empty the Nether otherwise
        n.setPVP(true);
        n.setDifficulty(Difficulty.NORMAL);
        n.setAutoSave(false);
    }

    private void configure(World w) {
        Settings s = settings;
        w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, s.daylightCycle);
        w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        w.setGameRule(GameRule.KEEP_INVENTORY, true);
        w.setGameRule(GameRule.DO_INSOMNIA, false);
        w.setGameRule(GameRule.DO_MOB_SPAWNING, s.mobSpawning);
        // server.properties has spawn-animals/spawn-monsters=false; Bukkit applies that to every world as spawn flags.
        w.setSpawnFlags(s.mobSpawning, s.mobSpawning);
        MobBoost.apply(w, s);
        w.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        w.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
        w.setGameRule(GameRule.SPAWN_RADIUS, 0);
        w.setGameRule(GameRule.DO_TRADER_SPAWNING, false);
        w.setGameRule(GameRule.DO_PATROL_SPAWNING, false);
        w.setGameRule(GameRule.NATURAL_REGENERATION, true);
        w.setTime(s.startTime);
        w.setStorm(false);
        w.setThundering(false);
        w.setClearWeatherDuration(20 * 60 * 60);
        w.setPVP(true);
        w.setDifficulty(Difficulty.NORMAL);
        w.setAutoSave(false);
    }

    /**
     * After a game: wait for the core to move players out, then send anyone still in mcc_bingo to the main world.
     * The world itself stays loaded (unloading/creating worlds mid-session stalls the server); the next game
     * uses a new area of it, and the folder is deleted at the next server start.
     */
    public void scheduleCleanup(long delayTicks) {
        cancelPendingCleanup();
        if (!plugin.isEnabled()) return;
        pendingCleanup = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            pendingCleanup = null;
            World w = Bukkit.getWorld(NAME);
            if (w != null) evacuate(w);
            World n = Bukkit.getWorld(NETHER_NAME);
            if (n != null) evacuate(n);
        }, delayTicks);
    }

    public void cancelPendingCleanup() {
        if (pendingCleanup != null) {
            pendingCleanup.cancel();
            pendingCleanup = null;
        }
    }

    /** Unload only (used on plugin disable, where scheduling is not allowed). */
    public void unloadNow() {
        cancelPendingCleanup();
        for (String name : new String[]{NETHER_NAME, NAME}) {
            World w = Bukkit.getWorld(name);
            if (w == null) continue;
            evacuate(w);
            Bukkit.unloadWorld(w, false);
        }
    }

    public void unloadAndDelete() {
        for (String name : new String[]{NETHER_NAME, NAME}) {
            World w = Bukkit.getWorld(name);
            if (w != null) {
                evacuate(w);
                if (!Bukkit.unloadWorld(w, false)) {
                    log.warning("Bukkit refused to unload " + name + "; not deleting it.");
                    continue;
                }
            }
            deleteFolderSafely(name);
        }
    }

    private void evacuate(World w) {
        World fallback = null;
        for (World other : Bukkit.getWorlds()) {   // never into the other Bingo world
            if (!other.equals(w) && !isBingoWorld(other)) { fallback = other; break; }
        }
        if (fallback == null) return;
        for (Player p : new ArrayList<>(w.getPlayers())) {
            p.teleport(fallback.getSpawnLocation());
        }
    }

    /** Deletes exactly {@code <worldContainer>/mcc_bingo} or {@code <worldContainer>/mcc_bingo_nether} and nothing else. */
    public void deleteFolderSafely(String name) {
        if (!NAME.equals(name) && !NETHER_NAME.equals(name)) { refuse("not a Bingo world: " + name); return; }
        try {
            File container = Bukkit.getWorldContainer().getCanonicalFile();
            File target = new File(container, name).getCanonicalFile();

            // 1. Name and location must be exactly <container>/<name>.
            if (!name.equals(target.getName())) { refuse("name mismatch: " + target); return; }
            File parent = target.getParentFile();
            if (parent == null || !parent.getCanonicalFile().equals(container)) { refuse("not directly inside world container: " + target); return; }
            if (target.equals(container)) { refuse("target is the world container"); return; }
            if (!target.exists()) return;

            Path targetPath = target.toPath();
            // 2. Never follow a symlink / junction out of the container.
            if (Files.isSymbolicLink(targetPath) || !targetPath.toRealPath().equals(targetPath.toAbsolutePath().normalize())) {
                refuse("target is a link: " + target); return;
            }
            if (!target.isDirectory()) { refuse("target is not a directory: " + target); return; }

            // 3. Must not be any loaded world (including the main one), nor contain one.
            for (World w : Bukkit.getWorlds()) {
                File wf = w.getWorldFolder().getCanonicalFile();
                if (w.getName().equals(name) || wf.equals(target) || wf.toPath().startsWith(targetPath)) {
                    refuse("folder belongs to loaded world " + w.getName()); return;
                }
            }
            String mainWorld = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0).getName();
            if (name.equals(mainWorld)) { refuse(name + " is the main world"); return; }

            // 4. Walk and delete. walkFileTree does not follow links, so a link inside is removed as a file.
            Files.walkFileTree(targetPath, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    if (!file.toAbsolutePath().normalize().startsWith(targetPath)) return FileVisitResult.CONTINUE;
                    Files.deleteIfExists(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                    if (dir.toAbsolutePath().normalize().startsWith(targetPath)) Files.deleteIfExists(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
            log.info("Deleted old " + name + " folder.");
        } catch (IOException e) {
            log.warning("Could not fully delete " + name + " folder (will retry next game): " + e.getMessage());
        }
    }

    private void refuse(String why) {
        log.severe("Refusing to delete world folder (" + why + ")");
    }
}
