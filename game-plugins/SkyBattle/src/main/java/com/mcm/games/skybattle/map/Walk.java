package com.mcm.games.skybattle.map;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Walkability checks on a template (pure Java). A player state is a feet cell. Moves: walk to a neighbour, step up
 * one block (needs head room for the jump), drop up to 3 blocks, climb up or down ladders. Ground must be a block
 * with a top at most 1.0 high (fences and walls do not count as ground).
 */
public final class Walk {
    private Walk() {}

    interface Get { String get(int x, int y, int z); }

    static boolean ground(String b) {
        if (b == null || Bs.isLadder(b)) return false;
        double t = Bs.standTop(b);
        return t > 0 && t <= 1.0;
    }

    static boolean open(String b) { return Bs.passable(b) || Bs.isLadder(b); }

    static boolean ok(Get g, int x, int y, int z) {
        if (!open(g.get(x, y, z)) || !open(g.get(x, y + 1, z))) return false;
        String f = g.get(x, y, z), below = g.get(x, y - 1, z);
        return ground(below) || Bs.isLadder(f) || Bs.isLadder(below);
    }

    static long key(int x, int y, int z) { return Tpl.key(x, y, z); }

    /** Every feet cell reachable from {@code start} within the box |x|,|z| <= r, y in [yMin, yMax]. */
    public static Set<Long> reach(Tpl t, int[] start, int r, int yMin, int yMax) {
        Get g = t::get;
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        if (!ok(g, start[0], start[1], start[2])) return seen;
        q.add(start);
        seen.add(key(start[0], start[1], start[2]));
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            int[] s = q.poll();
            int x = s[0], y = s[1], z = s[2];
            java.util.List<int[]> next = new java.util.ArrayList<>();
            for (int[] d : dirs) {
                int nx = x + d[0], nz = z + d[1];
                if (ok(g, nx, y, nz)) next.add(new int[]{nx, y, nz});
                else if (ok(g, nx, y + 1, nz) && open(g.get(x, y + 2, z)) && ground(g.get(nx, y, nz))) next.add(new int[]{nx, y + 1, nz});
                else if (open(g.get(nx, y, nz)) && open(g.get(nx, y + 1, nz)))
                    for (int dd = 1; dd <= 3; dd++) {
                        if (ok(g, nx, y - dd, nz)) { next.add(new int[]{nx, y - dd, nz}); break; }
                        if (!open(g.get(nx, y - dd, nz))) break;
                    }
            }
            String f = g.get(x, y, z), below = g.get(x, y - 1, z);
            if (Bs.isLadder(f) && open(g.get(x, y + 1, z)) && open(g.get(x, y + 2, z))) next.add(new int[]{x, y + 1, z});
            if ((Bs.isLadder(f) || Bs.isLadder(below)) && ok(g, x, y - 1, z)) next.add(new int[]{x, y - 1, z});
            for (int[] n : next) {
                if (Math.abs(n[0]) > r || Math.abs(n[2]) > r || n[1] < yMin || n[1] > yMax) continue;
                if (seen.add(key(n[0], n[1], n[2]))) q.add(n);
            }
        }
        return seen;
    }

    /** Ladders whose backing block (the block the ladder hangs on) is not a full solid block. */
    public static int badLadders(Tpl t, StringBuilder report) {
        int bad = 0;
        Map<String, int[]> back = new HashMap<>();
        back.put("north", new int[]{0, 1});
        back.put("south", new int[]{0, -1});
        back.put("east", new int[]{-1, 0});
        back.put("west", new int[]{1, 0});
        for (Map.Entry<Long, String> e : t.blocks.entrySet()) {
            if (!Bs.isLadder(e.getValue())) continue;
            int[] d = back.get(Bs.prop(e.getValue(), "facing"));
            long k = e.getKey();
            int x = Tpl.kx(k), y = Tpl.ky(k), z = Tpl.kz(k);
            if (d == null || !Bs.fullSolid(t.get(x + d[0], y, z + d[1]))) {
                bad++;
                report.append("  unsupported ladder at ").append(x).append(',').append(y).append(',').append(z).append('\n');
            }
        }
        return bad;
    }

    /** Sets fence / pane / wall connection states from their neighbours (blocks are placed without physics). */
    public static void connect(Tpl t) {
        int[][] d = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        String[] names = {"north", "east", "south", "west"};
        for (Map.Entry<Long, String> e : new HashMap<>(t.blocks).entrySet()) {
            String b = e.getValue();
            String id = Bs.id(b);
            int kind = Bs.kind(id);
            if (kind == 0 || kind == 4) continue;
            long k = e.getKey();
            int x = Tpl.kx(k), y = Tpl.ky(k), z = Tpl.kz(k);
            String out = b;
            for (int i = 0; i < 4; i++) {
                String n = t.get(x + d[i][0], y, z + d[i][1]);
                boolean join = n != null && (Bs.fullSolid(n) || (Bs.kind(Bs.id(n)) == kind) || (kind == 1 && Bs.kind(Bs.id(n)) == 4));
                if (kind == 3) out = Bs.withProp(out, names[i], join ? "low" : "none");
                else out = Bs.withProp(out, names[i], join ? "true" : "false");
            }
            if (kind == 3) {
                String above = t.get(x, y + 1, z);
                out = Bs.withProp(out, "up", "true");
                if (above == null) out = Bs.withProp(out, "up", "true");
            }
            if (!out.contains("waterlogged")) out = Bs.withProp(out, "waterlogged", "false");
            t.set(x, y, z, out);
        }
    }
}
