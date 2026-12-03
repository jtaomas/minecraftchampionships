package com.mcm.games.meltdown.mcc15;

import com.mcm.api.McmBuild;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Builds the Laboratory ({@link Md15LabGen}) into its own void world (default {@code mcc_meltdown_lab}) in the
 * background: the model is generated off the main thread, then pasted column by column with a time budget per tick
 * ({@code mcc15.laboratory.build-ms-per-tick}). The world counts as built when {@code lab-world.version} in the plugin
 * folder equals {@link Md15LabGen#VERSION} and no {@code lab-world.dirty} marker exists. A game writes the dirty marker
 * while it plays and removes it once the block journal has put every block back; a version change or a leftover dirty
 * marker (crash mid-game) deletes the world folder and builds it again. Template worlds are never touched.
 */
final class Md15LabBuild {
    private final JavaPlugin plugin;
    private Md15LabGen model;
    private Md15Layout layout;
    private CompletableFuture<Md15LabGen> generating;
    private BukkitTask task;
    private boolean ready;
    private boolean building;
    private int progress;            // percent
    private final List<Consumer<World>> waiting = new ArrayList<>();

    Md15LabBuild(JavaPlugin plugin) { this.plugin = plugin; }

    String worldName() { return plugin.getConfig().getString("mcc15.laboratory.world", "mcc_meltdown_lab"); }

    private File marker() { return new File(plugin.getDataFolder(), "lab-world.version"); }

    private File dirtyMarker() { return new File(plugin.getDataFolder(), "lab-world.dirty"); }

    boolean ready() { return ready && Bukkit.getWorld(worldName()) != null; }

    boolean building() { return building; }

    int progress() { return progress; }

    /** The laboratory layout (needs the model; null until generated). */
    Md15Layout layout() { return layout; }

    void markDirty(boolean dirty) {
        try {
            plugin.getDataFolder().mkdirs();
            if (dirty) Files.writeString(dirtyMarker().toPath(), "a game is running; the world is rebuilt if this file is left behind");
            else Files.deleteIfExists(dirtyMarker().toPath());
        } catch (IOException e) {
            plugin.getLogger().warning("Meltdown lab: could not write the dirty marker: " + e);
        }
    }

    private int markerVersion() {
        try { return Integer.parseInt(Files.readString(marker().toPath()).trim()); } catch (Exception e) { return 0; }
    }

    /** Starts the model generation (async) and, if needed, the world build; calls back on the main thread with the world (null on failure). */
    void ensure(Consumer<World> done) {
        if (ready()) { if (done != null) done.accept(Bukkit.getWorld(worldName())); return; }
        if (done != null) waiting.add(done);
        if (building) return;
        building = true;
        progress = 0;
        if (generating == null) generating = CompletableFuture.supplyAsync(Md15LabGen::generate);
        generating.whenComplete((g, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (err != null || g == null) {
                plugin.getLogger().severe("Meltdown lab: generation failed: " + err);
                finish(null);
                return;
            }
            model = g;
            layout = Md15Layout.laboratory(g, worldName());
            prepare();
        }));
    }

    private void prepare() {
        String name = worldName();
        File folder = new File(Bukkit.getWorldContainer(), name);
        boolean current = markerVersion() == Md15LabGen.VERSION && !dirtyMarker().exists()
                && new File(folder, "level.dat").isFile();
        if (current) {
            World w = load(name);
            if (w != null) {
                plugin.getLogger().info("Meltdown lab: world " + name + " is up to date (version " + Md15LabGen.VERSION + ")");
                finish(w);
                return;
            }
        }
        plugin.getLogger().info("Meltdown lab: building world " + name + " (version " + Md15LabGen.VERSION
                + (dirtyMarker().exists() ? ", left dirty by an interrupted game" : "") + ")...");
        World old = Bukkit.getWorld(name);
        if (old != null) {
            Location out = Bukkit.getWorlds().get(0).getSpawnLocation();
            for (Player p : old.getPlayers()) p.teleport(out);
            if (!Bukkit.unloadWorld(old, false)) {
                plugin.getLogger().severe("Meltdown lab: could not unload " + name + " for the rebuild");
                finish(null);
                return;
            }
        }
        try {
            deleteTree(folder.toPath());
            Files.deleteIfExists(marker().toPath());
        } catch (IOException e) {
            plugin.getLogger().severe("Meltdown lab: could not delete the old world: " + e);
            finish(null);
            return;
        }
        World w = load(name);
        if (w == null) { finish(null); return; }
        paste(w);
    }

    private World load(String name) {
        World w = McmBuild.voidWorld(name);
        if (w == null) {
            plugin.getLogger().severe("Meltdown lab: could not create/load world " + name);
            return null;
        }
        w.setAutoSave(false);
        w.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
        w.setGameRule(GameRule.DO_FIRE_TICK, false);
        w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        w.setTime(6000);
        return w;
    }

    private void paste(World w) {
        long t0 = System.currentTimeMillis();
        Md15LabGen g = model;
        List<String> pal = g.palette();
        BlockData[] data = new BlockData[pal.size()];
        for (int i = 1; i < pal.size(); i++) {
            try {
                data[i] = Bukkit.createBlockData(pal.get(i));
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Meltdown lab: unknown block state " + pal.get(i) + ", using stone");
                data[i] = Bukkit.createBlockData("minecraft:stone");
            }
        }
        int cx0 = Md15LabGen.MIN_X >> 4, cx1 = Md15LabGen.MAX_X >> 4, cz0 = Md15LabGen.MIN_Z >> 4, cz1 = Md15LabGen.MAX_Z >> 4;
        List<CompletableFuture<?>> loads = new ArrayList<>();
        for (int cx = cx0; cx <= cx1; cx++)
            for (int cz = cz0; cz <= cz1; cz++) {
                w.addPluginChunkTicket(cx, cz, plugin);
                loads.add(w.getChunkAtAsync(cx, cz, true));
            }
        long budgetNs = Math.max(2, plugin.getConfig().getInt("mcc15.laboratory.build-ms-per-tick", 15)) * 1_000_000L;
        int total = (Md15LabGen.MAX_X - Md15LabGen.MIN_X + 1);
        final int[] x = {Md15LabGen.MIN_X};
        final long[] placed = {0};
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (CompletableFuture<?> f : loads) if (!f.isDone()) return;
            long end = System.nanoTime() + budgetNs;
            while (x[0] <= Md15LabGen.MAX_X && System.nanoTime() < end) {
                int xx = x[0]++;
                for (int z = Md15LabGen.MIN_Z; z <= Md15LabGen.MAX_Z; z++)
                    for (int y = Md15LabGen.MIN_Y; y <= Md15LabGen.MAX_Y; y++) {
                        int i = g.raw(xx, y, z);
                        if (i == 0) continue;
                        w.getBlockAt(xx, y, z).setBlockData(data[i], false);
                        placed[0]++;
                    }
            }
            progress = (int) (100L * (x[0] - Md15LabGen.MIN_X) / total);
            if (x[0] <= Md15LabGen.MAX_X) return;
            task.cancel();
            task = null;
            w.setSpawnLocation((int) layout.ovX, Md15LabGen.MAX_Y + 1, (int) layout.ovZ);   // above the core roof
            w.save();
            for (int cx = cx0; cx <= cx1; cx++) for (int cz = cz0; cz <= cz1; cz++) w.removePluginChunkTicket(cx, cz, plugin);
            try {
                plugin.getDataFolder().mkdirs();
                Files.writeString(marker().toPath(), Integer.toString(Md15LabGen.VERSION));
                Files.deleteIfExists(dirtyMarker().toPath());
            } catch (IOException e) {
                plugin.getLogger().warning("Meltdown lab: could not write the version marker: " + e);
            }
            plugin.getLogger().info("Meltdown lab: built " + placed[0] + " blocks in " + (System.currentTimeMillis() - t0) / 1000.0 + " s");
            finish(w);
        }, 1L, 1L);
    }

    private void finish(World w) {
        building = false;
        ready = w != null;
        if (ready) progress = 100;
        List<Consumer<World>> cbs = new ArrayList<>(waiting);
        waiting.clear();
        for (Consumer<World> c : cbs) {
            try { c.accept(w); } catch (Throwable t) { plugin.getLogger().warning("Meltdown lab: callback failed: " + t); }
        }
    }

    void cancel() {
        if (task != null) { task.cancel(); task = null; }
        building = false;
        waiting.clear();
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (Stream<Path> s = Files.walk(root)) {
            for (Path p : (Iterable<Path>) s.sorted(Comparator.reverseOrder())::iterator) Files.deleteIfExists(p);
        }
    }
}
