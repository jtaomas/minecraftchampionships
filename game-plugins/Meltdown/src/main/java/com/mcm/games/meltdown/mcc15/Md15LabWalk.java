package com.mcm.games.meltdown.mcc15;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Owner 2026-12-18 (tournament test: "u can't leave" spots in the Storage Bay and next to a door girder): an offline
 * walkability check of the generated Laboratory (pure Java, no Bukkit). Every column gets its collision intervals from
 * the block states (slabs, stairs, fences 1.5 high, panes, trapdoors, small props), every standable surface (1.8 clear
 * above, not in lava) is a node, and a player moves between 4-neighbours by walking, stepping (0.6, stairs 1), jumping
 * (1.25, with head room) or dropping. Doors (shutters treated as open) and spawns are the seeds; a node that can be reached
 * from a seed but cannot get back to one is a trap. Used by {@code Md15LabWalkTest} and {@code tools/LabPreview}.
 */
public final class Md15LabWalk {
    private static final double JUMP = 1.25, STEP = 0.6, HEAD = 1.8, EPS = 1e-6;

    /** A trapped node: feet position (surface height) and the room it is in. */
    public record Trap(int x, double y, int z, String room) {}

    private final Md15LabGen g;
    private final Map<Long, double[]> cols = new HashMap<>();
    private final Map<Long, boolean[]> stairTop = new HashMap<>();
    private final Map<String, double[]> shape = new HashMap<>();

    private Md15LabWalk(Md15LabGen g) { this.g = g; }

    /** Every trapped node of the map (empty when every reachable spot can get back to a door). */
    public static List<Trap> traps(Md15LabGen g) { return new Md15LabWalk(g).run(); }

    /** Diagnostics: the shortest walk from a door or spawn to the node at (x, y, z) ("x y z" per step), empty if none. */
    public static List<String> pathTo(Md15LabGen g, int x, double y, int z) {
        Md15LabWalk w = new Md15LabWalk(g);
        w.run();
        Integer goal = w.nodeId.get(nkey(x, z, y));
        List<String> out = new ArrayList<>();
        if (goal == null) return out;
        int[] prev = new int[w.nodeXZ.size()];
        java.util.Arrays.fill(prev, -2);
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int s : w.seeds) if (prev[s] == -2) { prev[s] = -1; q.add(s); }
        while (!q.isEmpty()) {
            int u = q.poll();
            if (u == goal) break;
            for (int v : w.fwd.get(u)) if (prev[v] == -2) { prev[v] = u; q.add(v); }
        }
        if (prev[goal] == -2) return out;
        for (int u = goal; u >= 0; u = prev[u]) out.add(0, w.nodeXZ.get(u)[0] + " " + w.nodeY.get(u) + " " + w.nodeXZ.get(u)[1]);
        return out;
    }

    // ------------------------------------------------------------------ block shapes

    /** Collision of a block state inside its cell as {lo, hi} (fractions; hi may be 1.5), or null when it has none. */
    static double[] shapeOf(String st) {
        String n = st.startsWith("minecraft:") ? st.substring(10) : st;
        String b = n.contains("[") ? n.substring(0, n.indexOf('[')) : n;
        if (b.equals("air") || b.equals("cave_air") || b.equals("light") || b.equals("lava") || b.equals("water")) return null;
        for (String p : new String[]{"torch", "button", "sign", "banner", "pressure_plate", "rail", "lever", "redstone_wire",
                "tripwire", "cobweb", "vine", "short_grass", "tall_grass", "fern", "_sapling", "dandelion", "poppy", "tulip",
                "orchid", "allium", "bluet", "daisy", "cornflower", "lily_of_the_valley", "rose", "_flower", "dripleaf",
                "glow_lichen", "sculk_vein", "hanging_roots", "spore_blossom", "moss_carpet_none", "structure_void", "nether_portal"})
            if (b.contains(p)) return null;
        if (b.endsWith("carpet")) return new double[]{0, 0.0625};
        if (b.endsWith("_slab")) {
            if (n.contains("type=top")) return new double[]{0.5, 1};
            if (n.contains("type=double")) return new double[]{0, 1};
            return new double[]{0, 0.5};
        }
        if (b.endsWith("_trapdoor")) {
            if (n.contains("open=true")) return null;   // a thin flap on one side: the cell stays passable
            return n.contains("half=top") ? new double[]{0.8125, 1} : new double[]{0, 0.1875};
        }
        if (b.endsWith("_fence") || b.endsWith("_wall") || b.endsWith("fence_gate")) {
            if (b.endsWith("fence_gate") && n.contains("open=true")) return null;
            return new double[]{0, 1.5};
        }
        if (b.equals("brewing_stand") || b.equals("chest") || b.equals("trapped_chest") || b.equals("ender_chest") || b.equals("lectern"))
            return new double[]{0, 0.875};
        if (b.equals("flower_pot") || b.startsWith("potted_") || b.endsWith("candle") || b.equals("daylight_detector"))
            return new double[]{0, 0.375};
        if (b.endsWith("_bed")) return new double[]{0, 0.5625};
        if (b.equals("lantern") || b.equals("soul_lantern")) return n.contains("hanging=true") ? new double[]{0.0625, 0.5625 + 0.4375} : new double[]{0, 0.5625};
        if (b.endsWith("_head") || b.endsWith("_skull")) return new double[]{0, 0.5};
        if (b.equals("campfire") || b.equals("soul_campfire")) return new double[]{0, 0.4375};
        if (b.equals("enchanting_table")) return new double[]{0, 0.75};
        if (b.equals("snow")) return null;
        return new double[]{0, 1};
    }

    private double[] shape(String st) { return shape.computeIfAbsent(st, s -> { double[] v = shapeOf(s); return v == null ? new double[0] : v; }); }

    private boolean inDoor(int x, int y, int z) {
        for (Md15LabGen.Door d : g.doors) {
            int[] b = d.box;
            if (x >= b[0] && x <= b[3] && y >= b[1] && y <= b[4] && z >= b[2] && z <= b[5]) return true;
        }
        return false;
    }

    /** Merged collision intervals of a column, flattened {lo0, hi0, lo1, hi1, ...} in world y. */
    private double[] col(int x, int z) {
        long k = key(x, z);
        double[] c = cols.get(k);
        if (c != null) return c;
        List<double[]> iv = new ArrayList<>();
        List<Boolean> stair = new ArrayList<>();
        for (int y = Md15LabGen.MIN_Y; y <= Md15LabGen.MAX_Y; y++) {
            if (g.air(x, y, z)) continue;
            String st = g.get(x, y, z);
            if (y >= Md15LabGen.WALK && y <= Md15LabGen.DOOR_TOP && inDoor(x, y, z)) continue;   // shutters / entrance glass open
            double[] s = shape(st);
            if (s.length == 0) continue;
            double lo = y + s[0], hi = y + s[1];
            if (!iv.isEmpty() && lo <= iv.get(iv.size() - 1)[1] + EPS) {
                double[] last = iv.get(iv.size() - 1);
                if (hi > last[1]) { last[1] = hi; stair.set(stair.size() - 1, st.contains("_stairs")); }
            } else { iv.add(new double[]{lo, hi}); stair.add(st.contains("_stairs")); }
        }
        c = new double[iv.size() * 2];
        boolean[] sb = new boolean[iv.size()];
        for (int i = 0; i < iv.size(); i++) { c[2 * i] = iv.get(i)[0]; c[2 * i + 1] = iv.get(i)[1]; sb[i] = stair.get(i); }
        cols.put(k, c);
        stairTop.put(k, sb);
        return c;
    }

    /** True when the column has no collision strictly inside (lo, hi). */
    private boolean clear(double[] c, double lo, double hi) {
        for (int i = 0; i < c.length; i += 2) if (c[i] < hi - EPS && c[i + 1] > lo + EPS) return false;
        return true;
    }

    private boolean lavaAt(int x, double s, int z) {
        int y = (int) Math.floor(s + EPS);
        return g.get(x, y, z).equals("minecraft:lava");
    }

    // ------------------------------------------------------------------ graph

    private final Map<Long, Integer> nodeId = new HashMap<>();
    private List<List<Integer>> fwd = new ArrayList<>(), back;
    private final List<Integer> seeds = new ArrayList<>();
    private boolean[] f, r;
    private final List<int[]> nodeXZ = new ArrayList<>();
    private final List<Double> nodeY = new ArrayList<>();

    private static long key(int x, int z) { return ((long) x << 32) | (z & 0xffffffffL); }

    private static long nkey(int x, int z, double s) { return key(x, z) * 4096 + Math.round(s * 16); }

    /** Standable surfaces of a column. */
    private double[] surfaces(int x, int z) {
        double[] c = col(x, z);
        List<Double> out = new ArrayList<>();
        for (int i = 0; i < c.length; i += 2) {
            double t = c[i + 1];
            if (i + 2 < c.length && c[i + 2] < t + HEAD - EPS) continue;
            if (lavaAt(x, t, z)) continue;
            out.add(t);
        }
        double[] r = new double[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }

    private int node(int x, int z, double s) {
        long k = nkey(x, z, s);
        Integer id = nodeId.get(k);
        if (id != null) return id;
        id = nodeXZ.size();
        nodeId.put(k, id);
        nodeXZ.add(new int[]{x, z});
        nodeY.add(s);
        return id;
    }

    private boolean isStairTop(int x, int z, double s) {
        double[] c = col(x, z);
        boolean[] sb = stairTop.get(key(x, z));
        for (int i = 0; i < c.length; i += 2) if (Math.abs(c[i + 1] - s) < EPS) return sb[i / 2];
        return false;
    }

    /** Can a player at surface s1 of column A move to surface s2 of the neighbouring column B. */
    private boolean move(int ax, int az, double s1, int bx, int bz, double s2) {
        double rise = s2 - s1;
        if (rise > JUMP + EPS) return false;
        double[] a = col(ax, az), b = col(bx, bz);
        double top = Math.max(s1, s2) + HEAD;
        boolean step = rise <= STEP + EPS || (rise <= 1 + EPS && isStairTop(bx, bz, s2));
        if (!step) top = s2 + HEAD;   // a jump: head room over A up to where the feet land
        return clear(a, s1, top) && clear(b, s2, top);
    }

    private List<Trap> run() {
        int x1 = Md15LabGen.MIN_X + 1, x2 = Md15LabGen.MAX_X - 1, z1 = Md15LabGen.MIN_Z + 1, z2 = Md15LabGen.MAX_Z - 1;
        // nodes and edges, only inside room boxes, doorways and stubs (the roofs and the lava sea are never walked on)
        List<int[]> areas = new ArrayList<>();
        for (Md15LabGen.Room rm : g.rooms.values()) areas.add(new int[]{rm.box[0], rm.box[2], rm.box[3], rm.box[5]});
        for (Md15LabGen.Door d : g.doors) areas.add(new int[]{d.box[0] - 1, d.box[2] - 1, d.box[3] + 1, d.box[5] + 1});
        for (int[] st : g.stubs) areas.add(st);
        int roofCap = Md15LabGen.CORE_ROOF;
        List<int[]> edges = new ArrayList<>();
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        boolean[][] seen = new boolean[x2 - x1 + 1][z2 - z1 + 1];
        for (int[] ar : areas)
            for (int x = Math.max(x1, ar[0]); x <= Math.min(x2, ar[2]); x++)
                for (int z = Math.max(z1, ar[1]); z <= Math.min(z2, ar[3]); z++) {
                    if (seen[x - x1][z - z1]) continue;
                    seen[x - x1][z - z1] = true;
                    for (double s1 : surfaces(x, z)) {
                        if (s1 >= roofCap) continue;
                        int a = node(x, z, s1);
                        for (int[] d : dirs) {
                            int bx = x + d[0], bz = z + d[1];
                            if (bx < x1 || bx > x2 || bz < z1 || bz > z2) continue;
                            for (double s2 : surfaces(bx, bz))
                                if (s2 < roofCap && move(x, z, s1, bx, bz, s2)) edges.add(new int[]{a, node(bx, bz, s2)});
                        }
                    }
                }
        int n = nodeXZ.size();
        back = new ArrayList<>();
        for (int i = 0; i < n; i++) { fwd.add(new ArrayList<>()); back.add(new ArrayList<>()); }
        for (int[] e : edges) { fwd.get(e[0]).add(e[1]); back.get(e[1]).add(e[0]); }
        // seeds: the floor of every doorway and every spawn
        for (Md15LabGen.Door d : g.doors)
            for (int x = d.box[0]; x <= d.box[3]; x++)
                for (int z = d.box[2]; z <= d.box[5]; z++) {
                    Integer id = nodeId.get(nkey(x, z, Md15LabGen.WALK));
                    if (id != null) seeds.add(id);
                }
        for (Md15LabGen.Spawn sp : g.spawns) {
            Integer id = nodeId.get(nkey(sp.x(), sp.z(), sp.y()));
            if (id != null) seeds.add(id);
        }
        f = bfs(seeds, fwd, n);
        r = bfs(seeds, back, n);
        List<Trap> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (!f[i] || r[i]) continue;
            int[] xz = nodeXZ.get(i);
            out.add(new Trap(xz[0], nodeY.get(i), xz[1], roomAt(xz[0], xz[1])));
        }
        return out;
    }

    /**
     * One plugging round (see {@link Md15LabGen#plugTraps}): every trap cluster of at most {@code maxCluster} nodes gets its
     * columns filled from the feet up, to 1 below the lowest neighbouring surface that leads back to a door (or by one block
     * when there is none yet), with the most common full block beside it. Crate spots inside a filled cell are dropped.
     * Returns the number of trapped nodes found (0: nothing left to do).
     */
    static int plug(Md15LabGen g, int maxCluster) {
        Md15LabWalk w = new Md15LabWalk(g);
        List<Trap> traps = w.run();
        if (traps.isEmpty()) return 0;
        int n = w.nodeXZ.size();
        // clusters of trapped nodes joined by moves either way
        int[] comp = new int[n];
        java.util.Arrays.fill(comp, -1);
        List<Integer> sizes = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (!w.f[i] || w.r[i] || comp[i] >= 0) continue;
            int id = sizes.size(), size = 0;
            ArrayDeque<Integer> q = new ArrayDeque<>();
            q.add(i);
            comp[i] = id;
            while (!q.isEmpty()) {
                int u = q.poll();
                size++;
                for (List<Integer> adj : List.of(w.fwd.get(u), w.back.get(u)))
                    for (int v : adj) if (w.f[v] && !w.r[v] && comp[v] < 0) { comp[v] = id; q.add(v); }
            }
            sizes.add(size);
        }
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int i = 0; i < n; i++) {
            if (comp[i] < 0 || sizes.get(comp[i]) > maxCluster) continue;
            int x = w.nodeXZ.get(i)[0], z = w.nodeXZ.get(i)[1];
            double s = w.nodeY.get(i), target = Double.MAX_VALUE;
            for (int[] d : dirs)
                for (double t : w.surfaces(x + d[0], z + d[1])) {
                    Integer id = w.nodeId.get(nkey(x + d[0], z + d[1], t));
                    if (id != null && w.r[id] && t > s + EPS && t < target) target = t;
                }
            int y0 = (int) Math.ceil(s - EPS);
            int y1 = target == Double.MAX_VALUE ? y0 : Math.max(y0, (int) Math.ceil(target - 1 - EPS) - 1);
            for (int y = y0; y <= y1; y++) {
                if (shapeOf(g.get(x, y, z)) != null) break;
                g.set(x, y, z, w.filler(x, y, z));
                g.plugged.add(new int[]{x, y, z});
                for (Md15LabGen.Room rm : g.rooms.values()) rm.crates.removeIf(c -> c[0] == x && c[2] == z && c[1] >= y0 && c[1] <= y1 + 1);
            }
        }
        return traps.size();
    }

    /** The most common full block beside (x, y, z) (the wall rather than a girder), else grey concrete. */
    private String filler(int x, int y, int z) {
        Map<String, Integer> count = new HashMap<>();
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            String st = g.get(x + d[0], y, z + d[1]);
            double[] sh = shapeOf(st);
            if (sh == null || sh[0] != 0 || sh[1] != 1 || st.contains("[") || st.contains("glass") || st.contains("lamp") || st.contains("lantern")) continue;
            count.merge(st, st.endsWith("orange_concrete") ? 1 : 10, Integer::sum);   // girders only when nothing else is there
        }
        String best = "minecraft:gray_concrete";
        int most = 0;
        for (Map.Entry<String, Integer> e : count.entrySet()) if (e.getValue() > most) { most = e.getValue(); best = e.getKey(); }
        return best;
    }

    private String roomAt(int x, int z) {
        for (Md15LabGen.Room rm : g.rooms.values())
            if (x >= rm.box[0] && x <= rm.box[3] && z >= rm.box[2] && z <= rm.box[5]) return rm.id;
        return "-";
    }

    private static boolean[] bfs(List<Integer> seeds, List<List<Integer>> adj, int n) {
        boolean[] v = new boolean[n];
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int s : seeds) if (!v[s]) { v[s] = true; q.add(s); }
        while (!q.isEmpty()) {
            int u = q.poll();
            for (int w : adj.get(u)) if (!v[w]) { v[w] = true; q.add(w); }
        }
        return v;
    }
}
