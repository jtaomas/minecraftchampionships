package com.mcm.games.decisiondome;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * owner 2026-12-16: "when the thing gets dunked ... all the blocks above that got dunked, their whole thing got cooked,
 * and they just have to sit in the water at the bottom". Pure planner (no Bukkit) for what a dunk does to one pod:
 * which blocks collapse, where the water pool goes and which blocks hold it.
 *
 * <p>Nothing is hard-coded. From the pod spawn it finds the pod floor (the solid layer under the spawn, flooded
 * 4-connected within reach of the spawn, or the venue's own floor cells), takes the floor's bounds plus one block as
 * the pod's footprint, and collapses the floor and every block above it inside that footprint up to the pod's top
 * (two empty layers in a row end the pod). Under the floor it looks for the lowest layer, at most {@link #MAX_DROP}
 * down and never under {@code minPoolY}, that the open shaft reaches and that holds water: the air there, flooded
 * from the pod centre inside the footprint's outer ring, must be walled by that ring. That air becomes water, with a floor under any cell
 * that has none; up to {@link #MAX_PLUGS} holes in the wall ring at that layer get a glass plug. With no such layer the floor cells themselves become the pool, walled where open at that level.</p>
 *
 * <p>In the hub (the 1:1 "Decision Dome - Recreation" towers) that is: the 3x3 cap + ring the team stands on, the
 * 7x7 glass/terracotta/concrete crown above it, and a 5x5 pool six blocks down inside the tower's white glass band,
 * so the dunked team is visible through the glass and stays above the core's pit rescue line.</p>
 */
final class PodCollapse {
    /** What the planner needs to know about the world. */
    interface Grid {
        /** True for air (nothing to remove, water can flow there). */
        boolean empty(int x, int y, int z);
    }

    /** Horizontal reach (blocks) from the spawn when flooding the floor. */
    static final int REACH = 5;
    /** Deepest pool below the floor. */
    static final int MAX_DROP = 6;
    /** Most holes a basin layer may have in its wall ring (each gets a glass plug). */
    static final int MAX_PLUGS = 3;
    private static final int[][] NB = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    /** Highest the pod may rise above its floor. */
    static final int MAX_HEIGHT = 20;

    /** One planned dunk. Cells are {x, y, z}. */
    static final class Plan {
        final int floorY;
        final int centreX, centreZ;
        final int minX, maxX, minZ, maxZ;
        final int topY;
        /** Blocks to remove, ordered top layer first (the collapse animation runs top-down, the floor goes last). */
        final List<int[]> collapse;
        /** Water source cells. */
        final List<int[]> water;
        /** Cells that get a solid block so the water stays put (pool floor, or a wall around a fallback pool). */
        final List<int[]> holders;
        final int poolY;

        Plan(int floorY, int centreX, int centreZ, int minX, int maxX, int minZ, int maxZ, int topY,
             List<int[]> collapse, List<int[]> water, List<int[]> holders, int poolY) {
            this.floorY = floorY;
            this.centreX = centreX;
            this.centreZ = centreZ;
            this.minX = minX; this.maxX = maxX; this.minZ = minZ; this.maxZ = maxZ;
            this.topY = topY;
            this.collapse = Collections.unmodifiableList(collapse);
            this.water = Collections.unmodifiableList(water);
            this.holders = Collections.unmodifiableList(holders);
            this.poolY = poolY;
        }

        /** Every cell the dunk changes (collapse + water + holders), without duplicates. */
        List<int[]> touched() {
            List<int[]> out = new ArrayList<>();
            Set<Long> seen = new HashSet<>();
            for (List<int[]> l : List.of(collapse, water, holders)) {
                for (int[] c : l) if (seen.add(key(c[0], c[1], c[2]))) out.add(c);
            }
            return out;
        }

        /** Centre of the pool surface (where a dunked player is put back if he strays). */
        double[] poolCentre() { return new double[]{centreX + 0.5, poolY, centreZ + 0.5}; }

        boolean inFootprint(double x, double z) {
            return x >= minX - 0.5 && x < maxX + 1.5 && z >= minZ - 0.5 && z < maxZ + 1.5;
        }
    }

    private PodCollapse() {}

    static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    /**
     * Plan the dunk of the pod whose spawn is at the given point. {@code floorCells} may carry the venue's own floor
     * cells ({x, y, z}); null = scan. Returns null when there is no floor under the spawn.
     */
    static Plan plan(Grid g, double spawnX, double spawnY, double spawnZ, int minPoolY, List<int[]> floorCells) {
        if (g == null) return null;
        int sx = (int) Math.floor(spawnX), sz = (int) Math.floor(spawnZ);
        List<int[]> floor = new ArrayList<>();
        int floorY;
        if (floorCells != null && !floorCells.isEmpty()) {
            floorY = floorCells.get(0)[1];
            for (int[] c : floorCells) if (c[1] == floorY && !g.empty(c[0], c[1], c[2])) floor.add(new int[]{c[0], c[1], c[2]});
        } else {
            floorY = (int) Math.floor(spawnY - 0.01);   // the block the spawn stands on
            if (g.empty(sx, floorY, sz)) {
                // the spawn may stand a little high: take the first solid block within two below
                if (!g.empty(sx, floorY - 1, sz)) floorY--;
                else return null;
            }
            floor = flood(g, sx, floorY, sz, sx - REACH, sx + REACH, sz - REACH, sz + REACH, false);
        }
        if (floor.isEmpty()) return null;

        int fMinX = Integer.MAX_VALUE, fMaxX = Integer.MIN_VALUE, fMinZ = Integer.MAX_VALUE, fMaxZ = Integer.MIN_VALUE;
        double sumX = 0, sumZ = 0;
        for (int[] c : floor) {
            fMinX = Math.min(fMinX, c[0]); fMaxX = Math.max(fMaxX, c[0]);
            fMinZ = Math.min(fMinZ, c[2]); fMaxZ = Math.max(fMaxZ, c[2]);
            sumX += c[0]; sumZ += c[2];
        }
        int cx = (int) Math.floor(sumX / floor.size() + 0.5), cz = (int) Math.floor(sumZ / floor.size() + 0.5);
        int minX = fMinX - 1, maxX = fMaxX + 1, minZ = fMinZ - 1, maxZ = fMaxZ + 1;

        // the pod above its floor: every non-empty cell of the footprint up to two empty layers in a row
        int topY = floorY;
        int emptyRun = 0;
        for (int y = floorY + 1; y <= floorY + MAX_HEIGHT; y++) {
            boolean any = false;
            for (int x = minX; x <= maxX && !any; x++) for (int z = minZ; z <= maxZ; z++) {
                if (!g.empty(x, y, z)) { any = true; break; }
            }
            if (any) { topY = y; emptyRun = 0; }
            else if (++emptyRun >= 2) break;
        }
        List<int[]> collapse = new ArrayList<>();
        Set<Long> gone = new HashSet<>();
        for (int y = topY; y > floorY; y--) {
            for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
                if (!g.empty(x, y, z)) { collapse.add(new int[]{x, y, z}); gone.add(key(x, y, z)); }
            }
        }
        for (int[] c : floor) { collapse.add(new int[]{c[0], c[1], c[2]}); gone.add(key(c[0], c[1], c[2])); }
        Grid after = (x, y, z) -> gone.contains(key(x, y, z)) || g.empty(x, y, z);

        // the pool: the lowest enclosed layer the open shaft under the floor reaches
        List<int[]> water = null;
        List<int[]> plugs = List.of();
        int poolY = Integer.MIN_VALUE;
        for (int d = 1; d <= MAX_DROP; d++) {
            int y = floorY - d;
            if (y < minPoolY) break;
            if (!after.empty(cx, y, cz)) break;          // the shaft is blocked here: nothing lower is reachable
            // the air inside the footprint's wall ring, and the holes in that ring (the recreation's band misses a block
            // on some towers): a few holes get a glass plug, a wide-open layer is no basin
            List<int[]> cells = flood(after, cx, y, cz, minX + 1, maxX - 1, minZ + 1, maxZ - 1, true);
            if (cells.isEmpty()) continue;
            List<int[]> holes = new ArrayList<>();
            Set<Long> seenHole = new HashSet<>();
            for (int[] c : cells) for (int[] n : NB) {
                int x = c[0] + n[0], z = c[2] + n[1];
                if (x > minX && x < maxX && z > minZ && z < maxZ) continue;
                if (after.empty(x, y, z) && seenHole.add(key(x, y, z))) holes.add(new int[]{x, y, z});
            }
            if (holes.size() > MAX_PLUGS) continue;
            water = cells;
            plugs = holes;
            poolY = y;
        }
        List<int[]> holders = new ArrayList<>();
        if (water != null) {
            for (int[] c : water) if (after.empty(c[0], c[1] - 1, c[2])) holders.add(new int[]{c[0], c[1] - 1, c[2]});
            holders.addAll(plugs);
        } else {
            // no basin under the floor (a pod on solid ground): the floor cells become the pool, walled where open
            poolY = floorY;
            water = new ArrayList<>();
            Set<Long> pool = new HashSet<>();
            for (int[] c : floor) { water.add(new int[]{c[0], floorY, c[2]}); pool.add(key(c[0], floorY, c[2])); }
            int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            Set<Long> walled = new HashSet<>();
            for (int[] c : water) {
                if (after.empty(c[0], floorY - 1, c[2])) holders.add(new int[]{c[0], floorY - 1, c[2]});
                for (int[] n : nb) {
                    int x = c[0] + n[0], z = c[2] + n[1];
                    if (pool.contains(key(x, floorY, z))) continue;
                    if (after.empty(x, floorY, z) && walled.add(key(x, floorY, z))) holders.add(new int[]{x, floorY, z});
                }
            }
        }
        return new Plan(floorY, cx, cz, minX, maxX, minZ, maxZ, topY, collapse, water, holders, poolY);
    }

    /**
     * 4-connected flood at one layer. {@code wantEmpty}: flood empty cells (a basin), else non-empty ones (a floor).
     */
    private static List<int[]> flood(Grid g, int x0, int y, int z0, int minX, int maxX, int minZ, int maxZ, boolean wantEmpty) {
        List<int[]> out = new ArrayList<>();
        if (g.empty(x0, y, z0) != wantEmpty) return out;
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[]{x0, z0});
        seen.add(key(x0, y, z0));
        int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int[] c = q.poll();
            out.add(new int[]{c[0], y, c[1]});
            for (int[] n : nb) {
                int x = c[0] + n[0], z = c[1] + n[1];
                if (x < minX || x > maxX || z < minZ || z > maxZ) continue;
                if (g.empty(x, y, z) != wantEmpty || !seen.add(key(x, y, z))) continue;
                q.add(new int[]{x, z});
            }
        }
        return out;
    }
}
