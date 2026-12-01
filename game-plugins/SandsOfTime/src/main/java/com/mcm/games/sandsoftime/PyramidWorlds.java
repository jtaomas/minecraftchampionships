package com.mcm.games.sandsoftime;

import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Run copies of the pyramid: one world per team (MCC: "teams enter their own dungeons").
 *
 * The template folder {@value PyramidMap#WORLD} is never loaded and never written; it is only read by the file copy.
 * Copies are named {@code mcc15_sandsoftime_run_<n>}, made off the main thread on one I/O thread (so a delete of the
 * previous game and the copy of the next one never overlap), loaded one per tick, and deleted after the game.
 */
final class PyramidWorlds {
    static final String TEMPLATE = PyramidMap.WORLD;
    static final String RUN_PREFIX = TEMPLATE + "_run_";
    /** Chunks the map covers (x 2080..2239, z -32..143). */
    static final int CX0 = 130, CX1 = 139, CZ0 = -2, CZ1 = 8;

    private static ExecutorService io;

    private PyramidWorlds() {}

    static String name(int n) { return RUN_PREFIX + n; }

    static boolean isRunWorld(World w) { return w != null && w.getName().startsWith(RUN_PREFIX); }

    private static synchronized ExecutorService io() {
        if (io == null || io.isShutdown()) {
            io = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "McmSandsOfTime-worlds");
                t.setDaemon(true);
                return t;
            });
        }
        return io;
    }

    /** Lets queued deletes finish but accepts no new work (plugin disable). */
    static synchronized void shutdown() {
        if (io != null) io.shutdown();
        io = null;
    }

    /** True if the template world folder is installed in the server root. */
    static boolean templateOk() {
        return new File(new File(Bukkit.getWorldContainer(), TEMPLATE), "level.dat").isFile();
    }

    /** Plugin enable: unload any run world still loaded and delete every run folder left by a crash or restart. */
    static void purgeStale(JavaPlugin plugin) {
        List<World> loaded = new ArrayList<>();
        for (World w : Bukkit.getWorlds()) if (isRunWorld(w)) loaded.add(w);
        unload(plugin, loaded, null, false);
        File[] dirs = Bukkit.getWorldContainer().listFiles(f -> f.isDirectory() && f.getName().startsWith(RUN_PREFIX));
        if (dirs == null || dirs.length == 0) return;
        Logger log = plugin.getLogger();
        io().execute(() -> {
            for (File d : dirs) deleteWithRetry(d.toPath(), log);
            log.info("Sands of Time: removed " + dirs.length + " stale pyramid run folder(s).");
        });
    }

    /** Copies the template to run folders 0..count-1 (each deleted first). Completes off the main thread. */
    static CompletableFuture<Void> copyAsync(int count) {
        Path container = Bukkit.getWorldContainer().toPath();
        Path template = container.resolve(TEMPLATE);
        return CompletableFuture.runAsync(() -> {
            try {
                for (int n = 0; n < count; n++) {
                    Path run = container.resolve(name(n));
                    deleteTree(run);
                    copyTree(template, run);
                }
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, io());
    }

    /** Main thread: loads (or returns) run world n with the game's rules. Null if creation failed. */
    static World load(int n) {
        String name = name(n);
        World w = Bukkit.getWorld(name);
        if (w == null) {
            WorldCreator wc = new WorldCreator(name).generator(new VoidGenerator())
                    .environment(World.Environment.NORMAL).generateStructures(false);
            try {
                wc.keepSpawnLoaded(net.kyori.adventure.util.TriState.FALSE);
            } catch (Throwable ignored) {
                // older API: the SPAWN_CHUNK_RADIUS rule below does the same
            }
            w = wc.createWorld();
        }
        if (w == null) return null;
        w.setAutoSave(false);
        w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        w.setGameRule(GameRule.DO_FIRE_TICK, false);
        w.setGameRule(GameRule.MOB_GRIEFING, false);
        w.setGameRule(GameRule.KEEP_INVENTORY, true);
        w.setGameRule(GameRule.NATURAL_REGENERATION, true);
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

    /**
     * Loads the map's chunks asynchronously and gives each a plugin ticket as it arrives (Paper completes the futures on
     * the main thread). The future completes when every chunk is in.
     */
    static CompletableFuture<Void> loadChunks(JavaPlugin plugin, World w) {
        List<CompletableFuture<?>> all = new ArrayList<>();
        for (int cx = CX0; cx <= CX1; cx++) {
            for (int cz = CZ0; cz <= CZ1; cz++) {
                final int x = cx, z = cz;
                all.add(w.getChunkAtAsync(x, z, true).thenAccept(c -> {
                    if (c != null && plugin.isEnabled() && Bukkit.getWorld(w.getUID()) != null) w.addPluginChunkTicket(x, z, plugin);
                }));
            }
        }
        return CompletableFuture.allOf(all.toArray(new CompletableFuture[0]));
    }

    /**
     * Main thread: moves anyone still in these worlds to {@code out} (or the main world's spawn), drops the tickets,
     * unloads without saving and, if asked, deletes the folders on the I/O thread.
     */
    static void unload(JavaPlugin plugin, Collection<World> worlds, Location out, boolean deleteFolders) {
        Location fallback = out;
        if (fallback == null || fallback.getWorld() == null || isRunWorld(fallback.getWorld())) {
            fallback = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0).getSpawnLocation();
        }
        Logger log = plugin.getLogger();
        for (World w : new ArrayList<>(worlds)) {
            if (w == null || Bukkit.getWorld(w.getUID()) == null) continue;
            for (Player p : new ArrayList<>(w.getPlayers())) if (fallback != null) p.teleport(fallback);
            w.removePluginChunkTickets(plugin);
            File dir = w.getWorldFolder();
            boolean ok = Bukkit.unloadWorld(w, false);
            if (!ok) {
                log.warning("Sands of Time: could not unload " + w.getName() + "; its folder is removed on the next start.");
                continue;
            }
            if (deleteFolders && plugin.isEnabled()) {
                Path p = dir.toPath();
                io().execute(() -> deleteWithRetry(p, log));
            }
        }
    }

    private static void deleteWithRetry(Path dir, Logger log) {
        for (int tries = 0; tries < 5; tries++) {
            try {
                deleteTree(dir);
                return;
            } catch (IOException e) {
                try { Thread.sleep(1000L); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); return; }
            }
        }
        log.warning("Sands of Time: could not delete " + dir.getFileName() + " (file still open?); it is removed on the next start.");
    }

    private static void copyTree(Path from, Path to) throws IOException {
        try (Stream<Path> s = Files.walk(from)) {
            for (Path src : (Iterable<Path>) s::iterator) {
                Path rel = from.relativize(src);
                String n = rel.getFileName() == null ? "" : rel.getFileName().toString();
                if (n.equals("uid.dat") || n.equals("session.lock")) continue;
                Path dst = to.resolve(rel.toString());
                if (Files.isDirectory(src)) Files.createDirectories(dst);
                else Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (Stream<Path> s = Files.walk(root)) {
            for (Path p : (Iterable<Path>) s.sorted(Comparator.reverseOrder())::iterator) Files.deleteIfExists(p);
        }
    }
}
