package com.mcm.games.decisiondome;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * owner 2026-12-15 (2nd pass): "its supposed to be where those things are up there not a separate one on the bottom"
 * and "theyre supposed to be solid blocks as well".
 *
 * <p>The hub dome (the 1:1 "Decision Dome - Recreation" interior) has eight hanging game boxes in its ceiling: 3x3
 * boxes, gold top and bottom course, grey concrete between, hung in pairs from the white quartz cross and its chains.
 * This class finds them in the world at runtime (no coordinate is hard-coded), and while a vote's cubes are up it
 * swaps each used box for barrier blocks: the top {@code width} courses become barrier (the cube's volume, so the cube
 * is solid), any course under that becomes air (the cube display covers the rest). Afterwards the exact original
 * block states are put back.</p>
 *
 * <p>The original states are also written to {@code hidden-fixtures.yml} before a box is touched, so a crash or a
 * stop mid-vote is repaired on the next enable / next vote ({@link #restorePending}).</p>
 */
final class CeilingFixtures {
    private static final String FILE = "hidden-fixtures.yml";
    /** Search box around the dial centre: dial-local radius and height above the dial floor. */
    private static final int REACH = 14;
    private static final int MIN_DY = 3;
    private static final int MAX_DY = 26;

    /** One hanging box: inclusive block bounds. */
    record Fixture(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        int width() { return Math.min(maxX - minX + 1, maxZ - minZ + 1); }
        double centreX() { return (minX + maxX + 1) / 2.0; }
        double centreZ() { return (minZ + maxZ + 1) / 2.0; }
        /** World y of the top of the box (top face of its highest course). */
        int topFace() { return maxY + 1; }
    }

    private final Plugin plugin;
    private final World world;
    private final List<int[]> cells = new ArrayList<>();
    private final List<String> original = new ArrayList<>();

    private CeilingFixtures(Plugin plugin, World world) {
        this.plugin = plugin;
        this.world = world;
    }

    // ------------------------------------------------------------------------------------------------- scan

    /** Every hanging box within reach of the dial: a full gold rectangle (2..5 wide) on grey concrete. */
    static List<Fixture> scan(World w, double cx, double cz, double floorY) {
        List<Fixture> out = new ArrayList<>();
        if (w == null) return out;
        int bx = (int) Math.floor(cx), bz = (int) Math.floor(cz);
        int y0 = (int) Math.floor(floorY) + MIN_DY, y1 = (int) Math.floor(floorY) + MAX_DY;
        int size = REACH * 2 + 1;
        for (int y = y0; y <= y1; y++) {
            boolean[][] cap = new boolean[size][size];
            boolean any = false;
            for (int i = 0; i < size; i++) for (int k = 0; k < size; k++) {
                int x = bx - REACH + i, z = bz - REACH + k;
                if (w.getBlockAt(x, y, z).getType() == Material.GOLD_BLOCK
                        && w.getBlockAt(x, y - 1, z).getType() == Material.GRAY_CONCRETE) {
                    cap[i][k] = true;
                    any = true;
                }
            }
            if (!any) continue;
            boolean[][] seen = new boolean[size][size];
            for (int i = 0; i < size; i++) for (int k = 0; k < size; k++) {
                if (!cap[i][k] || seen[i][k]) continue;
                // flood the 4-connected cap
                int minI = i, maxI = i, minK = k, maxK = k, count = 0;
                java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
                q.add(new int[]{i, k});
                seen[i][k] = true;
                while (!q.isEmpty()) {
                    int[] c = q.poll();
                    count++;
                    minI = Math.min(minI, c[0]); maxI = Math.max(maxI, c[0]);
                    minK = Math.min(minK, c[1]); maxK = Math.max(maxK, c[1]);
                    int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                    for (int[] d : nb) {
                        int a = c[0] + d[0], b = c[1] + d[1];
                        if (a < 0 || b < 0 || a >= size || b >= size || seen[a][b] || !cap[a][b]) continue;
                        seen[a][b] = true;
                        q.add(new int[]{a, b});
                    }
                }
                int wx = maxI - minI + 1, wz = maxK - minK + 1;
                if (count != wx * wz || wx < 2 || wz < 2 || wx > 5 || wz > 5) continue;
                int x0 = bx - REACH + minI, x1 = bx - REACH + maxI, z0 = bz - REACH + minK, z1 = bz - REACH + maxK;
                // grey courses under the cap, then an optional gold bottom course
                int yy = y - 1;
                while (yy > y0 - MIN_DY && layerIs(w, x0, x1, z0, z1, yy, Material.GRAY_CONCRETE)) yy--;
                int bottom = layerIs(w, x0, x1, z0, z1, yy, Material.GOLD_BLOCK) ? yy : yy + 1;
                if (bottom >= y) continue;
                out.add(new Fixture(x0, bottom, z0, x1, y, z1));
            }
        }
        return out;
    }

    private static boolean layerIs(World w, int x0, int x1, int z0, int z1, int y, Material m) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            if (w.getBlockAt(x, y, z).getType() != m) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------------------------------------- swap

    /**
     * Swap the given boxes for the cubes' collision: the top {@code width} courses (the cube's volume) become barrier,
     * any course under them becomes air. Original states are saved to disk first.
     */
    static CeilingFixtures hide(Plugin plugin, World w, List<Fixture> boxes) {
        CeilingFixtures h = new CeilingFixtures(plugin, w);
        if (w == null || boxes == null || boxes.isEmpty()) return h;
        for (Fixture f : boxes) {
            for (int y = f.minY(); y <= f.maxY(); y++) for (int x = f.minX(); x <= f.maxX(); x++) for (int z = f.minZ(); z <= f.maxZ(); z++) {
                h.cells.add(new int[]{x, y, z, y > f.maxY() - f.width() ? 1 : 0});
                h.original.add(w.getBlockAt(x, y, z).getBlockData().getAsString());
            }
        }
        h.save();
        BlockData barrier = Material.BARRIER.createBlockData();
        BlockData air = Material.AIR.createBlockData();
        for (int[] c : h.cells) w.getBlockAt(c[0], c[1], c[2]).setBlockData(c[3] == 1 ? barrier : air, false);
        return h;
    }

    /**
     * owner 2026-12-18: ring mode. Every given box is cleared to air (the cubes no longer sit in them) and every given
     * cube block becomes barrier (the cubes stay solid). Original states are saved to disk first, as in {@link #hide}.
     */
    static CeilingFixtures swap(Plugin plugin, World w, List<Fixture> clear, List<int[]> barrier) {
        CeilingFixtures h = new CeilingFixtures(plugin, w);
        if (w == null) return h;
        java.util.Map<Long, Integer> at = new java.util.HashMap<>();
        java.util.function.BiConsumer<int[], Integer> put = (xyz, kind) -> {
            long key = ((long) xyz[0] & 0x3FFFFFFL) << 38 | ((long) xyz[2] & 0x3FFFFFFL) << 12 | (xyz[1] & 0xFFFL);
            Integer i = at.get(key);
            if (i != null) { h.cells.get(i)[3] = Math.max(h.cells.get(i)[3], kind); return; }
            at.put(key, h.cells.size());
            h.cells.add(new int[]{xyz[0], xyz[1], xyz[2], kind});
            h.original.add(w.getBlockAt(xyz[0], xyz[1], xyz[2]).getBlockData().getAsString());
        };
        if (clear != null) for (Fixture f : clear) {
            for (int y = f.minY(); y <= f.maxY(); y++) for (int x = f.minX(); x <= f.maxX(); x++) for (int z = f.minZ(); z <= f.maxZ(); z++) {
                put.accept(new int[]{x, y, z}, 0);
            }
        }
        if (barrier != null) for (int[] c : barrier) put.accept(c, 1);
        if (h.cells.isEmpty()) return h;
        h.save();
        BlockData bar = Material.BARRIER.createBlockData();
        BlockData air = Material.AIR.createBlockData();
        for (int[] c : h.cells) w.getBlockAt(c[0], c[1], c[2]).setBlockData(c[3] == 1 ? bar : air, false);
        return h;
    }

    /** Put every swapped block back exactly as it was. */
    void restore() {
        if (world != null) {
            for (int i = 0; i < cells.size(); i++) {
                int[] c = cells.get(i);
                try {
                    world.getBlockAt(c[0], c[1], c[2]).setBlockData(Bukkit.createBlockData(original.get(i)), false);
                } catch (IllegalArgumentException ignored) { }
            }
        }
        cells.clear();
        original.clear();
        File f = new File(plugin.getDataFolder(), FILE);
        if (f.exists() && !f.delete()) plugin.getLogger().warning("could not delete " + f);
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("world", world.getName());
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) {
            int[] c = cells.get(i);
            rows.add(c[0] + "," + c[1] + "," + c[2] + "|" + original.get(i));
        }
        y.set("blocks", rows);
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            y.save(new File(plugin.getDataFolder(), FILE));
        } catch (Exception e) {
            plugin.getLogger().warning("could not save " + FILE + ": " + e.getMessage());
        }
    }

    /** Repair boxes left swapped by a crash or a stop mid-vote. Safe to call any time; no-op without the file. */
    static void restorePending(Plugin plugin) {
        File f = new File(plugin.getDataFolder(), FILE);
        if (!f.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        World w = Bukkit.getWorld(y.getString("world", ""));
        if (w == null) return;   // world not loaded yet: keep the file for the next try
        int n = 0;
        for (String row : y.getStringList("blocks")) {
            int bar = row.indexOf('|');
            if (bar < 0) continue;
            String[] p = row.substring(0, bar).split(",");
            try {
                w.getBlockAt(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]))
                        .setBlockData(Bukkit.createBlockData(row.substring(bar + 1)), false);
                n++;
            } catch (RuntimeException ignored) { }
        }
        if (!f.delete()) plugin.getLogger().warning("could not delete " + f);
        plugin.getLogger().info("Decision Dome: put back " + n + " ceiling box blocks left from an unfinished vote.");
    }
}
