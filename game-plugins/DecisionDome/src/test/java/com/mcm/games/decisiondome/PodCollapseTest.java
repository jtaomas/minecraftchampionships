package com.mcm.games.decisiondome;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * owner 2026-12-16: plain-Java checks for the dunk collapse plan and its restore set. The tower model follows the
 * hub's 1:1 "Decision Dome - Recreation" pod (measured from HubRecreation, source y): 5x5 hollow shaft to the base,
 * a 7x7 glass/terracotta band y55..61, open y62..63, the 3x3 + ring floor at y64, the 7x7 crown y65..75 (open y66
 * and y70), the 5x5 ring y76 and the 3x3 cap y77. Run with:
 *   java -cp target/classes;target/test-classes com.mcm.games.decisiondome.PodCollapseTest
 */
public final class PodCollapseTest {
    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        recreationTower();
        neighbourUntouched();
        holeInTheBand();
        restoreRoundTrip();
        poolNeverBelowRescueLine();
        solidGroundPod();
        noFloor();
        sameTwice();
        System.out.println("PodCollapseTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** A sparse world: listed cells are blocks, everything else is air. */
    static final class World implements PodCollapse.Grid {
        final Map<Long, String> blocks = new HashMap<>();
        void set(int x, int y, int z, String b) {
            if (b == null) blocks.remove(PodCollapse.key(x, y, z)); else blocks.put(PodCollapse.key(x, y, z), b);
        }
        String get(int x, int y, int z) { return blocks.get(PodCollapse.key(x, y, z)); }
        @Override public boolean empty(int x, int y, int z) { return !blocks.containsKey(PodCollapse.key(x, y, z)); }
    }

    static void tower(World w, int cx, int cz) {
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) w.set(cx + dx, 26, cz + dz, "gray_concrete");
        for (int y = 27; y <= 77; y++) {
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
                int ax = Math.abs(dx), az = Math.abs(dz), m = Math.max(ax, az);
                boolean cut7 = m == 3 && !(ax == 3 && az == 3);          // 7x7 ring without its corners
                boolean ring5 = m == 2;
                boolean solid;
                if (y <= 54) solid = ring5;
                else if (y <= 61) solid = cut7;
                else if (y <= 63) solid = false;
                else if (y == 64) solid = m <= 2 && !(ax == 2 && az == 2);
                else if (y == 66 || y == 70) solid = false;
                else if (y <= 75) solid = cut7 || (ax == 2 && az == 2);
                else if (y == 76) solid = ring5;
                else solid = m <= 1;
                if (solid) w.set(cx + dx, y, cz + dz, y == 64 && m <= 1 ? "red_concrete" : "red_terracotta");
            }
        }
    }

    private static void recreationTower() {
        World w = new World();
        tower(w, 0, 0);
        // spawn one step toward the dial (here +x), standing on the floor
        PodCollapse.Plan p = PodCollapse.plan(w, 1.7, 65.0, 0.5, 54, null);
        check("tower: planned", p != null, "");
        if (p == null) return;
        check("tower: floor y64", p.floorY == 64, "floorY=" + p.floorY);
        check("tower: centre", p.centreX == 0 && p.centreZ == 0, p.centreX + "," + p.centreZ);
        check("tower: 7x7 footprint", p.minX == -3 && p.maxX == 3 && p.minZ == -3 && p.maxZ == 3,
                p.minX + ".." + p.maxX + " / " + p.minZ + ".." + p.maxZ);
        check("tower: top is the cap (y77)", p.topY == 77, "top=" + p.topY);
        int floor = 0, above = 0;
        for (int[] c : p.collapse) if (c[1] == 64) floor++; else if (c[1] > 64) above++;
        int expectAbove = 0;
        for (int y = 65; y <= 77; y++) for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) if (!w.empty(x, y, z)) expectAbove++;
        check("tower: whole floor collapses (21)", floor == 21, "floor=" + floor);
        check("tower: every block above the floor collapses", above == expectAbove, above + " vs " + expectAbove);
        check("tower: nothing under the floor collapses", p.collapse.stream().allMatch(c -> c[1] >= 64), "");
        check("tower: collapse runs top-down, floor last",
                p.collapse.get(0)[1] == 77 && p.collapse.get(p.collapse.size() - 1)[1] == 64, "");
        check("tower: pool in the glass band, 6 down (y58)", p.poolY == 58, "poolY=" + p.poolY);
        check("tower: 5x5 of water", p.water.size() == 25, "water=" + p.water.size());
        boolean enclosed = true;
        for (int[] c : p.water) enclosed &= Math.abs(c[0]) <= 2 && Math.abs(c[2]) <= 2 && c[1] == 58;
        check("tower: water inside the glass ring", enclosed, "");
        check("tower: a floor under every water cell (y57 is open)", p.holders.size() == 25
                && p.holders.stream().allMatch(c -> c[1] == 57), "holders=" + p.holders.size());
        boolean shaft = true;
        for (int y = 59; y <= 63; y++) shaft &= w.empty(0, y, 0);
        check("tower: open drop from the floor to the pool", shaft, "");
        check("tower: spawn is over the pool", p.inFootprint(1.7, 0.5), "");
    }

    /** Two hub towers (cages 6 and 7) miss one block of their glass band on one side: it gets a glass plug. */
    private static void holeInTheBand() {
        World w = new World();
        tower(w, 0, 0);
        for (int y = 55; y <= 61; y++) w.set(-3, y, 2, null);
        PodCollapse.Plan p = PodCollapse.plan(w, 1.7, 65.0, 0.5, 54, null);
        check("hole: pool still in the band (y58)", p != null && p.poolY == 58 && p.water.size() == 25,
                p == null ? "null" : "poolY=" + p.poolY + " water=" + p.water.size());
        boolean plugged = p != null && p.holders.stream().anyMatch(c -> c[0] == -3 && c[1] == 58 && c[2] == 2);
        check("hole: plugged at the water line", plugged, "");
    }

    private static void neighbourUntouched() {
        World w = new World();
        tower(w, 0, 0);
        tower(w, 10, 0);            // the next pod, as close as two hub pods get (about 9.9 apart)
        PodCollapse.Plan p = PodCollapse.plan(w, 1.7, 65.0, 0.5, 54, null);
        boolean clear = p != null;
        if (p != null) for (int[] c : p.touched()) clear &= c[0] <= 3;
        check("neighbour pod untouched", clear, "");
    }

    private static void restoreRoundTrip() {
        World w = new World();
        tower(w, 0, 0);
        Map<Long, String> before = new HashMap<>(w.blocks);
        PodCollapse.Plan p = PodCollapse.plan(w, 1.7, 65.0, 0.5, 54, null);
        if (p == null) { check("round trip: planned", false, ""); return; }
        // what PodDunks does: save every touched cell, place pool + holders, remove the collapse
        List<int[]> touched = p.touched();
        Map<Long, String> saved = new HashMap<>();
        for (int[] c : touched) saved.put(PodCollapse.key(c[0], c[1], c[2]), w.get(c[0], c[1], c[2]));
        Set<Long> unique = new HashSet<>(saved.keySet());
        check("round trip: no cell saved twice", unique.size() == touched.size(), unique.size() + " vs " + touched.size());
        for (int[] c : p.holders) w.set(c[0], c[1], c[2], "dark_prismarine");
        for (int[] c : p.water) w.set(c[0], c[1], c[2], "water");
        for (int[] c : p.collapse) w.set(c[0], c[1], c[2], null);
        check("round trip: the pod is gone", w.empty(0, 64, 0) && w.empty(0, 77, 0), "");
        check("round trip: water placed", "water".equals(w.get(0, 58, 0)), "");
        // restore in reverse
        for (int i = touched.size() - 1; i >= 0; i--) {
            int[] c = touched.get(i);
            w.set(c[0], c[1], c[2], saved.get(PodCollapse.key(c[0], c[1], c[2])));
        }
        check("round trip: every block back exactly", w.blocks.equals(before), "");
    }

    private static void poolNeverBelowRescueLine() {
        World w = new World();
        tower(w, 0, 0);
        PodCollapse.Plan p = PodCollapse.plan(w, 1.7, 65.0, 0.5, 60, null);
        check("min pool y respected", p != null && p.poolY >= 60, p == null ? "null" : "poolY=" + p.poolY);
    }

    private static void solidGroundPod() {
        // the fallback dome: a 3x3 floor in a solid ground layer, a low rail on one side
        World w = new World();
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) for (int y = 60; y <= 64; y++) w.set(x, y, z, "stone");
        List<int[]> floor = new java.util.ArrayList<>();
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) { w.set(x, 64, z, "polished_deepslate"); floor.add(new int[]{x, 64, z}); }
        for (int z = -1; z <= 1; z++) for (int y = 65; y <= 66; y++) w.set(2, y, z, "stone_brick_wall");
        PodCollapse.Plan p = PodCollapse.plan(w, 0.5, 65.0, 0.5, 58, floor);
        check("ground pod: planned", p != null, "");
        if (p == null) return;
        check("ground pod: the floor becomes the pool", p.poolY == 64 && p.water.size() == 9, "poolY=" + p.poolY + " water=" + p.water.size());
        check("ground pod: the rail collapses", p.collapse.stream().anyMatch(c -> c[0] == 2 && c[1] == 65), "");
        check("ground pod: the ground around the pod stays", p.collapse.stream().noneMatch(c -> c[1] == 64 && Math.abs(c[0]) > 1), "");
        check("ground pod: solid ground holds the water (no extra walls)", p.holders.isEmpty(), "holders=" + p.holders.size());
    }

    private static void noFloor() {
        World w = new World();
        check("no floor under the spawn: no plan", PodCollapse.plan(w, 0.5, 65, 0.5, 50, null) == null, "");
    }

    private static void sameTwice() {
        World w = new World();
        tower(w, 0, 0);
        PodCollapse.Plan a = PodCollapse.plan(w, 1.7, 65.0, 0.5, 54, null);
        PodCollapse.Plan b = PodCollapse.plan(w, 1.7, 65.0, 0.5, 54, null);
        boolean same = a != null && b != null && a.touched().size() == b.touched().size();
        if (same) for (int i = 0; i < a.touched().size(); i++) same &= java.util.Arrays.equals(a.touched().get(i), b.touched().get(i));
        check("same pod plans the same cells", same, "");
    }

    private static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS  " + name); }
        else { failed++; System.out.println("FAIL  " + name + (detail.isEmpty() ? "" : "  (" + detail + ")")); }
    }
}
