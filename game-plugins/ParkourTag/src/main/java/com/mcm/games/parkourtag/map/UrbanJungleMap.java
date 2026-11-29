package com.mcm.games.parkourtag.map;

import java.util.ArrayList;
import java.util.List;

/**
 * Urban Jungle (MCC 12), recreated from the Zibly block-by-block rebuild's top-down and oblique frames
 * (research/mcc_archive/parkour_tag/pt-3/frames/zib_*) and the MCC 12 stills (pt-2/frames/0157*..0203*,
 * urbanjungle_wiki_render.png), then reworked against Stadium for play (AUDIT_urbanjungle.md).
 *
 * <p>Layout: a 24 x 30 pit (Stadium-like density) inside the painted sky box. North: the dormer facade row with
 * the cage behind it; south: the same row (pink landing). The plan is <b>point-symmetric</b> (180 degrees about the
 * pit centre) so both cages get the same routes: every PLAN line is built twice, once as written (north half) and
 * once rotated (south half). Decoration differs per half (west striped awning / east pink awning, purple / magenta
 * windows). Tiers, feet heights: street 2, low roofs 4-5, houses 6-7, facade rows + spire ring 8, corner towers 9-11.
 * The centre is the black spire on a two-tier brick block with a street-level cross tunnel underneath (the loop
 * under the landmark, like Stadium's tower legs).
 */
public final class UrbanJungleMap implements PtMap {
    static final int M = 8;           // margin around the pit (wall ring, cages)
    static final int W = 24, D = 30;  // pit size
    static final int Y0 = 1;          // street surface block; feet stand at Y0 + 1
    static final int ROW = 6;         // north / south facade row height (cage exit height)

    /**
     * kind name ax0 az0 ax1 az1 h | source. North half only; each line is also built rotated 180 degrees.
     * Rectangles are inclusive; h = height of the walking surface above the street (feet stand at street feet + h).
     */
    public static final String PLAN = """
            house  row          3  0 20  2 6 | zib_1421 dormer facade row with purple windows; cage behind it
            slate  nwTower      0  0  2  3 9 | zib_1424 NW black slate tower, stepped up to the corner
            slate  neTower     21  0 23  3 9 | zib_1424 NE black slate tower
            stripe awning       0  4  3  9 6 | zib_1424 / wiki render: west striped awning house
            house  eastHouse   20  4 23 11 5 | zib_1424 east brick wall houses
            ledge  balcony     11  3 12  3 5 | zib_1421 balcony under the cage: first drop out of the cage
            orange kioskW       5  5  7  7 3 | zib_1424 orange kiosk roof (upper left)
            house  midHouse    10  5 13  8 4 | zib_1424 red-capped brick house (centre north)
            orange kioskE      16  6 18  8 3 | zib_1424 orange kiosk roof (right of centre)
            grey   westGrey     0 10  4 14 4 | zib_1424 west stone-brick building
            orange westTop      0 10  2 11 5 | zib_1424 orange roof on it (step up to the awning)
            dark   darkBox      5 11  7 12 3 | zib_1424 dark grey box with crates
            house  redLong     16 10 18 12 4 | zib_1424 long red slab roof east of the spire
            arch   westBridge   0 15  2 17 5 | zib_1424 brick arch over the west street (rotated: east)
            planter planterN    9 10 10 10 4 | zib_1421 brick planter in front of the spire (jump line)
            crate  crateKW      4  7  4  7 2 | crates: street -> kiosk
            crate  crateKW2     4  8  4  8 1 |
            crate  crateMid     9  6  9  6 3 | crate pile between kiosk and the red-capped house
            crate  crateDark    5 13  5 13 2 | crates: street -> dark box
            crate  crateDark2   6 13  6 13 1 |
            crate  crateKE      15  8 15  8 2 | crates: street -> east kiosk
            crate  crateKE2    15  9 15  9 1 |
            crate  crateRL      19 12 19 12 2 | crates: street -> red long roof
            crate  crateRL2    19 13 19 13 1 |
            chim   chimKE      18  7 18  7 4 | chimney step on the east kiosk (jump to the east houses)
            """;

    record Feature(String kind, String name, int x0, int z0, int x1, int z1, int h, boolean twin) {}

    static final List<Feature> FEATURES = parse();

    private static List<Feature> parse() {
        List<Feature> out = new ArrayList<>();
        for (String line : PLAN.split("\n")) {
            String[] parts = line.split("\\|")[0].trim().split("\\s+");
            if (parts.length < 7) continue;
            int x0 = Integer.parseInt(parts[2]), z0 = Integer.parseInt(parts[3]), x1 = Integer.parseInt(parts[4]), z1 = Integer.parseInt(parts[5]);
            int h = Integer.parseInt(parts[6]);
            out.add(new Feature(parts[0], parts[1], x0, z0, x1, z1, h, false));
            out.add(new Feature(parts[0], parts[1] + "'", W - 1 - x1, D - 1 - z1, W - 1 - x0, D - 1 - z0, h, true));
        }
        return out;
    }

    private final List<Cage> cages = List.of(
            new Cage(M + 12, Y0 + ROW + 1, M - 1, 0, 1, "red_concrete", "spruce_planks"),
            new Cage(M + W - 1 - 12, Y0 + ROW + 1, M + D, 0, -1, "red_concrete", "spruce_planks"));

    @Override public String id() { return "urbanjungle"; }
    @Override public String displayName() { return "Urban Jungle"; }
    @Override public boolean finished() { return true; }
    @Override public int sizeX() { return W + 2 * M; }
    @Override public int sizeY() { return Y0 + 34; }
    @Override public int sizeZ() { return D + 2 * M; }
    @Override public List<Cage> cages() { return cages; }
    @Override public int[] playBox() { return new int[]{M, M, M + W - 1, M + D - 1}; }
    @Override public double[] spectator() { return new double[]{M + 12.0, Y0 + 22, M + 15.0, 0, 90}; }
    @Override public boolean pitKeep(int x, int y, int z, String b) {
        boolean outside = x < M || x >= M + W || z < M || z >= M + D;
        return !(outside && (b.contains("light_blue_concrete") || b.contains("white_concrete")));
    }

    private static int top(int h) { return Y0 + h; }

    @Override
    public void generate(BlockSink sink) {
        Painter p = new Painter(sink, M);
        street(p);
        enclosure(p);
        for (Feature f : FEATURES) building(p, f);
        spire(p);
        details(p);
        for (Cage c : cages) {
            // brick pedestal under each cage (it sits in the sky wall behind the facade row)
            for (int l = -3; l <= 3; l++) for (int d = 0; d <= Cage.DEPTH + 1; d++) {
                int[] a = c.at(l, d, 0);
                for (int y = 1; y < a[1] - 1; y++) sink.set(a[0], y, a[2], "bricks");
            }
            c.build(sink);
        }
        containment(p);
    }

    // ------------------------------------------------------------------ symmetric helpers

    /** Sets a block in the north half and its 180-degree twin in the south half. */
    private static void set2(Painter p, int x, int y, int z, String b) {
        p.set(x, y, z, b);
        p.set(W - 1 - x, y, D - 1 - z, rot(b));
    }

    private static void fill2(Painter p, int x0, int y0, int z0, int x1, int y1, int z1, String b) {
        for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
            for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
                for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) set2(p, x, y, z, b);
    }

    /** Rotates a facing property by 180 degrees. */
    private static String rot(String b) {
        if (!b.contains("facing=")) return b;
        if (b.contains("facing=north")) return b.replace("facing=north", "facing=south");
        if (b.contains("facing=south")) return b.replace("facing=south", "facing=north");
        if (b.contains("facing=east")) return b.replace("facing=east", "facing=west");
        return b.replace("facing=west", "facing=east");
    }

    // ------------------------------------------------------------------ ground and sky walls

    private void street(Painter p) {
        p.fill(0, 0, 0, W - 1, 0, D - 1, "stone");
        for (int x = 0; x < W; x++)
            for (int z = 0; z < D; z++) {
                int hsh = Math.floorMod(x * 31 + z * 17, 11);
                p.set(x, Y0, z, hsh < 2 ? "polished_andesite" : (hsh == 2 ? "andesite" : "light_gray_concrete"));
            }
    }

    /** Light-blue sky walls with white clouds and a white frame around each cage window (MCC: painted sky box). */
    private void enclosure(Painter p) {
        int h = Y0 + 17;
        for (int x = -2; x <= W + 1; x++)
            for (int z = -2; z <= D + 1; z++) {
                if (x >= 0 && x < W && z >= 0 && z < D) continue;
                p.fill(x, 0, z, x, h, z, "light_blue_concrete");
            }
        for (int i = 0; i < 22; i++) {
            int a = 2 + (i * 7) % (W - 5), b = 2 + (i * 11) % (D - 5);
            int y = Y0 + 10 + (i * 5) % 6;
            for (int k = 0; k < 3 + i % 3; k++) {
                if (i % 4 == 0) p.set(a + k, y, -1, "white_concrete");
                else if (i % 4 == 1) p.set(a + k, y, D, "white_concrete");
                else if (i % 4 == 2) p.set(-1, y, b + k, "white_concrete");
                else p.set(W, y, b + k, "white_concrete");
            }
        }
        // white picture frames around the cage windows (the cage front sits in the frame)
        for (int x = 7; x <= 17; x++) for (int y = Y0 + 6; y <= Y0 + 12; y++) {
            boolean edge = x == 7 || x == 17 || y == Y0 + 6 || y == Y0 + 12;
            if (edge) { p.set(x, y, -1, "white_concrete"); p.set(W - 1 - x, y, D, "white_concrete"); }
        }
    }

    // ------------------------------------------------------------------ buildings

    private void building(Painter p, Feature f) {
        int h = f.h();
        switch (f.kind()) {
            case "crate" -> {
                for (int x = f.x0(); x <= f.x1(); x++)
                    for (int z = f.z0(); z <= f.z1(); z++)
                        for (int y = Y0 + 1; y <= top(h); y++) p.set(x, y, z, y == top(h) ? "barrel[facing=up]" : "spruce_planks");
            }
            case "ledge" -> {   // a stone balcony slab on brackets: the street passes under it
                p.fill(f.x0(), top(h), f.z0(), f.x1(), top(h), f.z1(), "stone_bricks");
                p.fill(f.x0(), top(h) - 1, f.z0(), f.x1(), top(h) - 1, f.z1(), "stone_brick_wall");
            }
            case "planter" -> {
                p.fill(f.x0(), Y0 + 1, f.z0(), f.x1(), top(h) - 1, f.z1(), "bricks");
                p.fill(f.x0(), top(h), f.z0(), f.x1(), top(h), f.z1(), "moss_block");
            }
            case "chim" -> {   // chimney step: one brick block on a roof (a 1-block hop)
                p.set(f.x0(), top(h), f.z0(), "bricks");
            }
            case "slate" -> slate(p, f);
            case "dark" -> {
                p.fill(f.x0(), Y0 + 1, f.z0(), f.x1(), top(h), f.z1(), "gray_concrete");
                p.fill(f.x0(), top(h), f.z0(), f.x1(), top(h), f.z1(), "polished_andesite");
            }
            case "arch" -> {   // brick bridge deck on the wall-side pier; the street runs under it (3+ high)
                boolean westSide = f.x0() == 0;
                int pier = westSide ? f.x0() : f.x1();
                p.fill(pier, Y0 + 1, f.z0(), pier, top(h), f.z1(), "bricks");
                p.fill(f.x0(), top(h), f.z0(), f.x1(), top(h), f.z1(), "red_concrete");
            }
            default -> {
                String body = f.kind().equals("grey") ? "stone_bricks" : "bricks";
                String roof = switch (f.kind()) {
                    case "orange" -> "orange_concrete";
                    case "grey" -> "light_gray_concrete";
                    default -> "red_concrete";
                };
                p.fill(f.x0(), Y0 + 1, f.z0(), f.x1(), top(h) - 1, f.z1(), body);
                for (int x = f.x0(); x <= f.x1(); x++)
                    for (int z = f.z0(); z <= f.z1(); z++) {
                        String r = roof;
                        if (f.kind().equals("stripe")) r = (z % 2 == 0) ? "white_concrete" : (f.twin() ? "pink_concrete" : "red_concrete");
                        p.set(x, top(h), z, r);
                    }
                // windows on the street faces, white cornice band under the roof of taller houses
                for (int x = f.x0(); x <= f.x1(); x++)
                    for (int z = f.z0(); z <= f.z1(); z++) {
                        boolean edge = x == f.x0() || x == f.x1() || z == f.z0() || z == f.z1();
                        if (!edge) continue;
                        if (h >= 3 && Math.floorMod(x + z, 3) == 1) p.set(x, Y0 + 2, z, "black_concrete");
                        if (h >= 5 && Math.floorMod(x + z, 3) == 1) p.set(x, Y0 + 4, z, "black_concrete");
                        if (h >= 4) p.set(x, top(h) - 1, z, f.kind().equals("grey") ? "polished_andesite" : "white_concrete");
                    }
            }
        }
    }

    /** Black slate corner tower: stepped, one block per column, highest at the corner wall. */
    private void slate(Painter p, Feature f) {
        boolean west = (f.x0() + f.x1()) / 2 < W / 2;
        int cols = f.x1() - f.x0() + 1;
        for (int i = 0; i < cols; i++) {
            int x = west ? f.x0() + i : f.x1() - i;
            int h = f.h() - i;
            p.fill(x, Y0 + 1, f.z0(), x, top(h) - 1, f.z1(), "blackstone");
            for (int z = f.z0(); z <= f.z1(); z++) p.set(x, top(h), z, "polished_blackstone_bricks");
        }
    }

    /**
     * The landmark: a 6 x 6 brick block (walk on it at feet 6) with a street-level cross tunnel through it, a 4 x 4
     * upper ring (feet 8) around the black spire column, and two brick steps (one per side) from the block to the ring.
     */
    private void spire(Painter p) {
        int x0 = 9, z0 = 12, x1 = 14, z1 = 17;
        p.fill(x0, Y0 + 1, z0, x1, top(4) - 1, z1, "bricks");
        p.fill(x0, top(4), z0, x1, top(4), z1, "red_concrete");
        // cross tunnel (3 high) under the block: N-S at x 11-12, E-W at z 14-15
        p.clear(11, Y0 + 1, z0, 12, top(4) - 1, z1);
        p.clear(x0, Y0 + 1, 14, x1, top(4) - 1, 15);
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++)
            if ((x == 11 || x == 12) && (z == z0 || z == z1) || (z == 14 || z == 15) && (x == x0 || x == x1))
                p.set(x, top(4), z, "polished_blackstone_bricks");   // dark band over each tunnel mouth (tunnel stays 3 high)
        // upper ring
        p.fill(10, top(5), 13, 13, top(6), 16, "bricks");
        for (int x = 10; x <= 13; x++) for (int z = 13; z <= 16; z++) p.set(x, top(6), z, "red_concrete");
        // steps from the block to the ring (point-symmetric)
        set2(p, 10, top(5), 12, "bricks");
        // the spire: dark column with a red cap
        p.fill(11, top(6) + 1, 14, 12, top(16), 15, "gray_concrete");
        p.fill(11, top(17), 14, 12, top(17), 15, "red_concrete");
        p.set(11, top(18), 14, "red_concrete");
        p.set(11, top(19), 14, "redstone_lamp[lit=true]");
    }

    private void details(Painter p) {
        // purple glowing windows on the street face of the north row, magenta on the south row
        for (int[] w : new int[][]{{5, 7}, {10, 13}, {16, 18}})
            for (int x = w[0]; x <= w[1]; x++) for (int y = Y0 + 3; y <= Y0 + 4; y++) {
                p.set(x, y, 2, "purple_stained_glass");
                p.set(W - 1 - x, y, D - 3, "magenta_stained_glass");
            }
        // dormers on the rows: black slate caps (a 1-block step, centre 2)
        for (int[] d : new int[][]{{5, 7}, {16, 18}}) {
            fill2(p, d[0], top(ROW) + 1, 0, d[1], top(ROW) + 1, 1, "polished_blackstone_bricks");
            fill2(p, d[0] + 1, top(ROW) + 2, 0, d[0] + 1, top(ROW) + 2, 1, "polished_blackstone_bricks");
        }
        // cage landings: brown (north) and pink (south, MCC pink awning) in front of each cage door
        for (int x = 9; x <= 14; x++) for (int z = 0; z <= 2; z++) {
            p.set(x, top(ROW), z, "brown_terracotta");
            p.set(W - 1 - x, top(ROW), D - 1 - z, "pink_concrete");
        }
        // chimneys with grey caps at roof corners (pivots, never on a route line)
        int[][] chim = {{13, 5, 4}, {23, 11, 5}, {0, 14, 4}};
        for (int[] c : chim) { set2(p, c[0], top(c[2]) + 1, c[1], "bricks"); set2(p, c[0], top(c[2]) + 2, c[1], "gray_concrete"); }
        // planters on the street (moss + leaves, 1 high: decoration that is also a step)
        int[][] plants = {{8, 3}, {15, 3}, {14, 10}};
        for (int[] c : plants) { set2(p, c[0], Y0 + 1, c[1], "moss_block"); set2(p, c[0], Y0 + 2, c[1], "oak_leaves[persistent=true]"); }
        // ladders: street -> red-capped house (west face) and street -> spire block (west face, north of the tunnel)
        for (int y = Y0 + 1; y <= top(4); y++) {
            set2(p, 9, y, 8, "ladder[facing=west]");
            set2(p, 8, y, 13, "ladder[facing=west]");
        }
    }

    /** Barrier ring on the wall top and a barrier roof over the pit (players cannot leave; spectators fly through). */
    private void containment(Painter p) {
        int roof = Y0 + 28;
        for (int x = -1; x <= W; x++)
            for (int z = -1; z <= D; z++) {
                boolean ring = x == -1 || x == W || z == -1 || z == D;
                if (ring) p.fill(x, Y0 + 18, z, x, roof, z, "barrier");
                p.set(x, roof, z, "barrier");
            }
    }
}
