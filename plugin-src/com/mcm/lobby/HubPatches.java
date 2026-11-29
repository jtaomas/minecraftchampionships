package com.mcm.lobby;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.logging.Level;

/**
 * One-off in-place fixes for a hub that was already built by the current generator version, so a generator
 * change does not force a full rebuild (which would wipe every hand edit in the world). A patch re-places only the
 * columns it names, from the freshly generated (deterministic) blocks, and only where they differ from the world;
 * it is recorded in {@code mcm_hub_patches.txt} in the world folder so it runs once. A hub that is (re)built from
 * scratch already contains every patch, so {@link #markAll} records them all at the end of a build.
 */
final class HubPatches {
    private HubPatches() {}

    static final String FILE = "mcm_hub_patches.txt";
    /** The dome ring: the 6-7 block deep moat around the drum and the notches beside the gatehouse are filled in. */
    static final String RING_FILL = "ring-fill-v1";
    /**
     * The plaza standings: the old leaderboard wall is removed, the player riser (with Your Placement), the ten team base
     * plates with their invisible 3x3x15 sleeves (the old booths go) and both sign gantries are placed. Only the columns the
     * generator recorded in {@link HubLayout#standingsCols} plus the old wall's footprint are re-placed.
     */
    static final String STANDINGS = "standings-v1";
    private static final String[] ALL = {RING_FILL, STANDINGS};

    static boolean applied(File worldFolder, String id) {
        try {
            File f = new File(worldFolder, FILE);
            return f.exists() && Files.readAllLines(f.toPath(), StandardCharsets.UTF_8).stream().anyMatch(l -> l.trim().equals(id));
        } catch (Throwable t) { return false; }
    }

    static void markApplied(File worldFolder, String id) {
        try {
            Files.writeString(new File(worldFolder, FILE).toPath(), id + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Throwable ignored) {}
    }

    /** A freshly built hub already has every patch. */
    static void markAll(File worldFolder) {
        for (String id : ALL) if (!applied(worldFolder, id)) markApplied(worldFolder, id);
    }

    /** Columns (x, z) re-placed by {@link #RING_FILL}: the ring around the drum (plus a 1.5 block margin) and the gatehouse notch rows. */
    static List<int[]> ringColumns() {
        List<int[]> cols = new ArrayList<>();
        int cx = HubGenerator.DOME_X, cz = HubGenerator.DOME_Z;
        for (int x = cx - 74; x <= cx + 74; x++) for (int z = cz - 74; z <= HubVenue.FRONT_Z + 3; z++) {
            double rr = HubVenue.r(x, z);
            boolean ring = rr > HubVenue.R_TERRACE && rr <= HubVenue.RING_OUT + 1.5 && z <= HubVenue.FRONT_Z;
            boolean notch = (z == HubVenue.FRONT_Z + 1 || z == HubVenue.FRONT_Z + 2) && Math.abs(x) >= 17 && Math.abs(x) <= 31;
            if (ring || notch) cols.add(new int[]{x, z});
        }
        return cols;
    }

    /** Old leaderboard wall footprint (x -34..-31, z 69..91, crest up to y 94) plus the new standings columns. */
    static List<int[]> standingsColumns(HubLayout layout) {
        java.util.Set<Long> seen = new java.util.HashSet<>();
        List<int[]> cols = new ArrayList<>();
        for (int x = HubPlaza.PX - 34; x <= HubPlaza.PX - 31; x++) for (int z = HubPlaza.PZ - 11; z <= HubPlaza.PZ + 11; z++)
            if (seen.add(((long) x << 32) ^ (z & 0xffffffffL))) cols.add(new int[]{x, z});
        for (int[] c : layout.standingsCols) if (seen.add(((long) c[0] << 32) ^ (c[1] & 0xffffffffL))) cols.add(c);
        return cols;
    }

    private record Job(String id, String what, List<int[]> cols) {}

    /**
     * Run every patch that this world has not had yet, one after the other. {@code vox} is the generator output for the
     * current version (identical to what built the world, apart from the patched columns).
     */
    static void applyPending(JavaPlugin plugin, World world, Vox vox, HubLayout layout, int minY, int maxY, Function<String, BlockData> data) {
        File folder = world.getWorldFolder();
        List<Job> jobs = new ArrayList<>();
        if (!applied(folder, RING_FILL)) jobs.add(new Job(RING_FILL, "around the Decision Dome", ringColumns()));
        if (!applied(folder, STANDINGS)) jobs.add(new Job(STANDINGS, "for the plaza standings", standingsColumns(layout)));
        if (jobs.isEmpty()) return;
        runJob(plugin, world, vox, minY, maxY, data, jobs, 0);
    }

    private static void runJob(JavaPlugin plugin, World world, Vox vox, int minY, int maxY, Function<String, BlockData> data, List<Job> jobs, int idx) {
        if (idx >= jobs.size()) return;
        final Job job = jobs.get(idx);
        final File folder = world.getWorldFolder();
        final List<int[]> cols = job.cols();
        plugin.getLogger().info("[hub] patch " + job.id() + ": re-placing " + cols.size() + " columns " + job.what());
        final int y0 = Math.max(minY, world.getMinHeight()), y1 = Math.min(maxY, world.getMaxHeight() - 1);
        final BlockData air = Material.AIR.createBlockData();
        final int[] cursor = {0};
        final int[] changed = {0};
        final BukkitTask[] task = new BukkitTask[1];
        task[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            try {
                long end = System.nanoTime() + 20_000_000L;      // at most ~20 ms of the tick
                while (cursor[0] < cols.size() && System.nanoTime() < end) {
                    int[] c = cols.get(cursor[0]++);
                    for (int y = y0; y <= y1; y++) {
                        String s = vox.get(c[0], y, c[1]);
                        BlockData want = s == null ? air : data.apply(s);
                        Block b = world.getBlockAt(c[0], y, c[1]);
                        if (!b.getBlockData().equals(want)) { b.setBlockData(want, false); changed[0]++; }
                    }
                }
                if (cursor[0] >= cols.size()) {
                    task[0].cancel();
                    markApplied(folder, job.id());
                    plugin.getLogger().info("[hub] patch " + job.id() + " done: " + changed[0] + " blocks changed");
                    runJob(plugin, world, vox, minY, maxY, data, jobs, idx + 1);
                }
            } catch (Throwable t) {
                task[0].cancel();
                plugin.getLogger().log(Level.WARNING, "[hub] patch " + job.id() + " failed", t);
            }
        }, 20L, 1L);
    }
}
