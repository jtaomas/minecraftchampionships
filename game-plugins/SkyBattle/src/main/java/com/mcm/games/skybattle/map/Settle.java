package com.mcm.games.skybattle.map;

import com.mcm.games.skybattle.SkyModel;

import java.util.ArrayList;
import java.util.List;

/**
 * Final "block update" pass for the recreated maps (Blizzard, Coral, Metro). The runtime places every block with
 * {@code setBlockData(data, false)}: no physics and no neighbour updates, so states that vanilla derives from the
 * neighbours never appear on their own. This pass writes them into the model the way the game would:
 * <ul>
 *   <li>glass panes and iron bars, fences and walls get their north/east/south/west connections (and walls their
 *       {@code up} post), instead of standing as lone posts;</li>
 *   <li>water above soul sand (or magma) becomes {@code bubble_column[drag=false]} ({@code drag=true} over magma) up
 *       to the last water cell, so elevators work without a block update.</li>
 * </ul>
 * Pure Java and deterministic; run it once after a map is complete.
 */
public final class Settle {
    private Settle() {}

    private static final int[][] D = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
    private static final String[] N = {"north", "east", "south", "west"};

    /** Run both passes on a finished model. */
    public static void apply(SkyModel m) {
        bubbleColumns(m);
        connect(m);
    }

    // ------------------------------------------------------------------ bubble columns

    static boolean isSourceWater(String b) {
        if (b == null) return false;
        String id = Bs.id(b);
        if (id.equals("bubble_column")) return true;
        if (!id.equals("water")) return false;
        String lv = Bs.prop(b, "level");
        return lv == null || lv.equals("0");
    }

    /** Water source cells above soul sand / magma (and above each other) become an upward / downward bubble column. */
    public static int bubbleColumns(SkyModel m) {
        List<int[]> bases = new ArrayList<>();
        m.blocks.forEach((x, y, z, b) -> {
            String id = Bs.id(b);
            if (id.equals("soul_sand") || id.equals("magma_block")) bases.add(new int[]{x, y, z, id.equals("soul_sand") ? 0 : 1});
        });
        int n = 0;
        for (int[] p : bases) {
            String col = "minecraft:bubble_column[drag=" + (p[3] == 0 ? "false" : "true") + "]";
            for (int y = p[1] + 1; isSourceWater(m.blocks.get(p[0], y, p[2])); y++) {
                m.blocks.set(p[0], y, p[2], col);
                n++;
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ connections

    /** True if a fence / pane / wall of kind {@code kind} attaches to neighbour {@code n} on that side. */
    static boolean attaches(int kind, String self, String n) {
        if (n == null) return false;
        String nid = Bs.id(n);
        int nk = Bs.kind(nid);
        if (Bs.fullSolid(n)) return true;
        switch (kind) {
            case 1:   // fence: other fences of the same family (wood with wood, nether brick alone) and fence gates
                if (nk == 1) return Bs.id(self).equals("nether_brick_fence") == nid.equals("nether_brick_fence");
                return nk == 4;
            case 2:   // pane / iron bars: panes, bars and walls
                return nk == 2 || nk == 3;
            case 3:   // wall: walls, panes / bars and fence gates
                return nk == 3 || nk == 2 || nk == 4;
            default:
                return false;
        }
    }

    /** Sets the connection states of every pane, iron bar, fence and wall from its neighbours. */
    public static int connect(SkyModel m) {
        List<long[]> cells = new ArrayList<>();
        List<String> states = new ArrayList<>();
        m.blocks.forEach((x, y, z, b) -> {
            int k = Bs.kind(Bs.id(b));
            if (k == 1 || k == 2 || k == 3) { cells.add(new long[]{x, y, z}); states.add(b); }
        });
        // decide every state from the unchanged model first, then write (walls read the post state above)
        String[] out = new String[cells.size()];
        for (int i = 0; i < cells.size(); i++) {
            int x = (int) cells.get(i)[0], y = (int) cells.get(i)[1], z = (int) cells.get(i)[2];
            String b = states.get(i);
            int kind = Bs.kind(Bs.id(b));
            boolean[] j = new boolean[4];
            String o = b;
            for (int d = 0; d < 4; d++) {
                j[d] = attaches(kind, b, m.blocks.get(x + D[d][0], y, z + D[d][1]));
                if (kind == 3) {
                    // tall side when a full block sits on top of the wall
                    boolean tall = j[d] && Bs.fullSolid(m.blocks.get(x, y + 1, z));
                    o = Bs.withProp(o, N[d], j[d] ? (tall ? "tall" : "low") : "none");
                } else {
                    o = Bs.withProp(o, N[d], j[d] ? "true" : "false");
                }
            }
            if (kind == 3) {
                boolean straight = (j[0] && j[2] && !j[1] && !j[3]) || (j[1] && j[3] && !j[0] && !j[2]);
                String above = m.blocks.get(x, y + 1, z);
                boolean postAbove = above != null && (Bs.fullSolid(above) == false && !Bs.isAir(above))
                        && (Bs.id(above).contains("torch") || Bs.id(above).contains("lantern") || Bs.kind(Bs.id(above)) == 3);
                o = Bs.withProp(o, "up", (!straight || postAbove) ? "true" : "false");
            }
            if (Bs.prop(o, "waterlogged") == null) o = Bs.withProp(o, "waterlogged", "false");
            out[i] = o;
        }
        for (int i = 0; i < cells.size(); i++) {
            long[] c = cells.get(i);
            m.blocks.set((int) c[0], (int) c[1], (int) c[2], out[i]);
        }
        return cells.size();
    }
}
