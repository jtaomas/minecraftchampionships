package com.mcm.games.decisiondome;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * owner 2026-12-16: the world side of a dunk. Applies a {@link PodCollapse.Plan}: the pool (water and whatever holds
 * it) goes in at once, then the pod collapses top-down a layer every {@link #LAYER_TICKS} ticks, each removed block
 * tumbling down as a shrinking block display, the floor last. Every block it touches is saved first (memory and
 * {@code dunked-pods.yml}) and put back exactly by {@link #restoreAll}, at the end of the vote, or on the next
 * enable / next vote after a crash ({@link #restorePending}).
 */
final class PodDunks {
    private static final String FILE = "dunked-pods.yml";
    static final int LAYER_TICKS = 2;
    /** Most falling-block displays per dunk (the rest of the blocks just vanish with their layer). */
    private static final int MAX_DEBRIS = 140;

    private final Plugin plugin;
    private final String tag;
    /** pod index -> saved cells, in the order they were changed. */
    private final Map<Integer, Saved> saved = new LinkedHashMap<>();
    private World world;

    private record Saved(PodCollapse.Plan plan, List<int[]> cells, List<String> original) { }

    PodDunks(Plugin plugin, String tag) {
        this.plugin = plugin;
        this.tag = tag;
    }

    boolean dunked(int pod) { return saved.containsKey(pod); }

    PodCollapse.Plan plan(int pod) {
        Saved s = saved.get(pod);
        return s == null ? null : s.plan();
    }

    /**
     * Collapse a pod. Returns the plan, or null when the pod could not be planned (nothing was changed then). A pod
     * that is already collapsed is not collapsed again (its saved originals stay the real ones).
     */
    PodCollapse.Plan collapse(int pod, World w, PodCollapse.Plan plan) {
        if (w == null || plan == null) return null;
        if (saved.containsKey(pod)) return saved.get(pod).plan();
        if (world != null && !world.equals(w)) restoreAll();
        world = w;
        List<int[]> cells = plan.touched();
        List<String> original = new ArrayList<>(cells.size());
        for (int[] c : cells) original.add(w.getBlockAt(c[0], c[1], c[2]).getBlockData().getAsString());
        saved.put(pod, new Saved(plan, cells, original));
        save();

        // the pool first, so it is there when the team lands
        BlockData waterData = Material.WATER.createBlockData();
        BlockData holder = Material.DARK_PRISMARINE.createBlockData();
        BlockData wall = Material.LIGHT_BLUE_STAINED_GLASS.createBlockData();
        java.util.Set<Long> collapsing = new java.util.HashSet<>();
        for (int[] c : plan.collapse) collapsing.add(PodCollapse.key(c[0], c[1], c[2]));
        // a pool cell that is also a collapsing block (a pod on solid ground) is filled when its layer goes
        Map<Long, BlockData> after = new HashMap<>();
        for (int[] c : plan.holders) {
            BlockData d = c[1] < plan.poolY ? holder : wall;   // under the water: a floor; beside it: glass
            long k = PodCollapse.key(c[0], c[1], c[2]);
            if (collapsing.contains(k)) after.put(k, d);
            else w.getBlockAt(c[0], c[1], c[2]).setBlockData(d, false);
        }
        for (int[] c : plan.water) {
            long k = PodCollapse.key(c[0], c[1], c[2]);
            if (collapsing.contains(k)) after.put(k, waterData);
            else w.getBlockAt(c[0], c[1], c[2]).setBlockData(waterData, false);
        }

        // then the collapse, a layer at a time from the top; the floor goes last
        Map<Integer, List<int[]>> layers = new LinkedHashMap<>();
        for (int[] c : plan.collapse) layers.computeIfAbsent(c[1], k -> new ArrayList<>()).add(c);
        int every = Math.max(1, (plan.collapse.size() + MAX_DEBRIS - 1) / MAX_DEBRIS);
        int[] counter = {0};
        int delay = 0;
        for (List<int[]> layer : layers.values()) {
            List<int[]> cellsOfLayer = layer;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!saved.containsKey(pod)) return;     // restored meanwhile
                for (int[] c : cellsOfLayer) {
                    Block b = w.getBlockAt(c[0], c[1], c[2]);
                    BlockData was = b.getBlockData();
                    if (b.getType().isAir()) continue;
                    BlockData then = after.get(PodCollapse.key(c[0], c[1], c[2]));
                    if (then != null) b.setBlockData(then, false);
                    else b.setType(Material.AIR, false);
                    if (counter[0]++ % every == 0) debris(w, c, was);
                }
            }, delay);
            delay += LAYER_TICKS;
        }
        return plan;
    }

    /** Ticks until the floor of a pod with this plan is gone. */
    static int collapseTicks(PodCollapse.Plan plan) {
        if (plan == null) return 0;
        java.util.Set<Integer> ys = new java.util.HashSet<>();
        for (int[] c : plan.collapse) ys.add(c[1]);
        return Math.max(0, (ys.size() - 1) * LAYER_TICKS);
    }

    private void debris(World w, int[] c, BlockData data) {
        try {
            Location at = new Location(w, c[0], c[1], c[2]);
            BlockDisplay d = w.spawn(at, BlockDisplay.class, e -> {
                e.setPersistent(false);
                e.addScoreboardTag(DomeArena.TAG);
                e.addScoreboardTag(tag);
                e.setBlock(data);
                e.setBrightness(new Display.Brightness(15, 15));
            });
            double r = Math.random();
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!d.isValid()) return;
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(16);
                float spin = (float) ((r - 0.5) * 2.2);
                d.setTransformation(new Transformation(
                        new Vector3f((float) (r - 0.5) * 1.6f + 0.4f, -5.5f - (float) r * 2f, (float) (0.5 - r) * 1.6f + 0.4f),
                        new AxisAngle4f(spin, 1f, 0.3f, 0.6f), new Vector3f(0.15f, 0.15f, 0.15f), new AxisAngle4f()));
            }, 2L);
            Bukkit.getScheduler().runTaskLater(plugin, () -> { if (d.isValid()) d.remove(); }, 20L);
        } catch (Throwable ignored) { }
    }

    /** Put every pod back exactly as it was. */
    void restoreAll() {
        if (world != null) {
            List<Integer> pods = new ArrayList<>(saved.keySet());
            java.util.Collections.reverse(pods);
            for (int pod : pods) {
                Saved s = saved.get(pod);
                // water and its holders back first, then the pod, so nothing flows meanwhile
                for (int i = s.cells().size() - 1; i >= 0; i--) {
                    int[] c = s.cells().get(i);
                    try {
                        world.getBlockAt(c[0], c[1], c[2]).setBlockData(Bukkit.createBlockData(s.original().get(i)), false);
                    } catch (IllegalArgumentException ignored) { }
                }
            }
            for (org.bukkit.entity.Entity e : world.getEntities()) if (e.getScoreboardTags().contains(tag)) e.remove();
        }
        saved.clear();
        File f = new File(plugin.getDataFolder(), FILE);
        if (f.exists() && !f.delete()) plugin.getLogger().warning("could not delete " + f);
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("world", world.getName());
        List<String> rows = new ArrayList<>();
        for (Saved s : saved.values()) {
            for (int i = 0; i < s.cells().size(); i++) {
                int[] c = s.cells().get(i);
                rows.add(c[0] + "," + c[1] + "," + c[2] + "|" + s.original().get(i));
            }
        }
        y.set("blocks", rows);
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            y.save(new File(plugin.getDataFolder(), FILE));
        } catch (Exception e) {
            plugin.getLogger().warning("could not save " + FILE + ": " + e.getMessage());
        }
    }

    /** Repair pods left collapsed by a crash or a stop mid-vote. Safe any time; no-op without the file. */
    static void restorePending(Plugin plugin) {
        File f = new File(plugin.getDataFolder(), FILE);
        if (!f.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        World w = Bukkit.getWorld(y.getString("world", ""));
        if (w == null) return;   // world not loaded yet: keep the file for the next try
        List<String> rows = y.getStringList("blocks");
        // a cell saved twice keeps its first (real) original: write in reverse so the first entry wins
        Map<String, String> first = new HashMap<>();
        for (String row : rows) {
            int bar = row.indexOf('|');
            if (bar < 0) continue;
            first.putIfAbsent(row.substring(0, bar), row.substring(bar + 1));
        }
        int n = 0;
        for (Map.Entry<String, String> e : first.entrySet()) {
            String[] p = e.getKey().split(",");
            try {
                w.getBlockAt(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]))
                        .setBlockData(Bukkit.createBlockData(e.getValue()), false);
                n++;
            } catch (RuntimeException ignored) { }
        }
        if (!f.delete()) plugin.getLogger().warning("could not delete " + f);
        plugin.getLogger().info("Decision Dome: put back " + n + " blocks of pods left dunked by an unfinished vote.");
    }
}
