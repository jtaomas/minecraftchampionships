package com.mcm.games.parkourtag.map;

import java.util.List;

/**
 * The Dustbowl (MCC 21+), recreated from the MCC 21 stills (research/mcc_archive/parkour_tag/pt-2/frames/0222*..0229*,
 * dustbowl_wiki_render.png) and the Noxcrew MCC 21 update flyover (pt-3/frames/u21_*): a street pit inside a stadium.
 *
 * <p>v2 (playtest audit, AUDIT_dustbowl.md): the pit is 32 x 36 (was 40 x 48, 4.4x the Stadium play area with half of
 * it open street). The layout is point-balanced around the central gate, so both cages are the same distance from
 * every route: north half = NW plank tower, chevron scaffold, orange kiosk, purple lounge; south half = the same
 * shapes as SE teal tower, ice-rink pavilion, dice house, red lounge. Three tiers like Stadium: street / rim h3 and
 * roofs h4-h6 / gate core h8, joined by stairs (easy), 1x1 pillar jumps (skill) and ladders. No loose props.
 *
 * <p>Orientation: north (az 0) = commentary booth end, west = PARKOUR TAG billboard, east = MCC logo.
 * Route colour language (MCC): teal/cyan = keep going (stairs, steps), purple/blue/pink toy blocks = jump,
 * oak planks = safe ledge / bridge. (ax, az) are pit coordinates; h = standing height above the street.
 */
public final class DustbowlMap implements PtMap {
    static final int M = 12;          // margin around the pit (walls + stands)
    static final int W = 32, D = 36;  // pit size
    static final int Y0 = 1;          // street surface block; feet stand at Y0 + 1
    static final int RIM = 3;         // rim ledge height (standing height above the street)
    static final int CX = 16;         // cage door centre (ax)

    private static final String BRICK = "polished_blackstone_bricks";
    private static final String TEAL = "cyan_terracotta";
    private static final String GO = "cyan_concrete";
    private static final String DARK = "deepslate_tiles";
    private static final String DARK2 = "polished_deepslate";
    private static final String LIGHT_BRICK = "stone_bricks";
    private static final String PLANK = "oak_planks";
    private static final String LAMP = "sea_lantern";

    private final List<Cage> cages = List.of(
            new Cage(M + CX, Y0 + RIM + 1, M - 1, 0, 1, BRICK, BRICK),
            new Cage(M + CX, Y0 + RIM + 1, M + D, 0, -1, BRICK, BRICK));

    @Override public String id() { return "dustbowl"; }
    @Override public String displayName() { return "The Dustbowl"; }
    @Override public int roundSeconds() { return 35; } // owner 2026-12-01: 35 s (was 40; default is now 45)
    @Override public boolean finished() { return true; }
    @Override public int sizeX() { return W + 2 * M; }
    @Override public int sizeY() { return Y0 + 36; }
    @Override public int sizeZ() { return D + 2 * M; }
    @Override public List<Cage> cages() { return cages; }
    @Override public int[] playBox() { return new int[]{M, M, M + W - 1, M + D - 1}; }
    @Override public double[] spectator() { return new double[]{M + 16.0, Y0 + 22, M + 18.0, 0, 90}; }

    /** Top block y for a standing height h above the street. */
    private static int top(int h) { return Y0 + h; }

    @Override
    public void generate(BlockSink sink) {
        Painter p = new Painter(sink, M);
        street(p);
        enclosure(p);
        stands(p);
        rim(p);
        // north half
        plankTower(p);
        chevronScaffold(p);
        kiosk(p);
        lounge(p);
        northStair(p);
        // middle band
        louver(p);
        eastPlatform(p);
        bridges(p);
        toyClimbs(p);
        chainPillars(p);
        centralGate(p);
        // south half (same shapes, south themes)
        tealTower(p);
        rinkPavilion(p);
        diceHouse(p);
        redLounge(p);
        toyStair(p);
        highLine(p);
        for (Cage c : cages) c.build(sink);
        cageSteps(p);
        containment(p);
    }

    // ------------------------------------------------------------------ helpers

    /** Solid column block (ax0..ax1, az0..az1) from the street up to standing height h. */
    private static void col(Painter p, int ax0, int az0, int ax1, int az1, int h, String mat) {
        p.fill(ax0, Y0 + 1, az0, ax1, top(h), az1, mat);
    }

    /** Point mirror through the pit centre (the layout is balanced this way for the two cages). */
    private static int mx(int ax) { return W - 1 - ax; }
    private static int mz(int az) { return D - 1 - az; }

    // ------------------------------------------------------------------ ground, rim, walls, stands

    private void street(Painter p) {
        p.fill(0, 0, 0, W - 1, 0, D - 1, "packed_mud");
        for (int x = 0; x < W; x++)
            for (int z = 0; z < D; z++) {
                // terracotta street, brown worn paths on the ring street round the gate (022412 brown patches)
                boolean path = (z == 10 || z == 11 || z == 24 || z == 25) && x > 5 && x < 26 || (x == 10 || x == 21) && z > 9 && z < 26;
                boolean worn = path && ((x * 7 + z * 13) % 5 != 0);
                p.set(x, Y0, z, worn ? "packed_mud" : "terracotta");
            }
    }

    /** One-block rim ledge at h3 round the whole pit: the outer loop (022640, 022648 teal stepped wall). */
    private void rim(Painter p) {
        for (int x = 0; x < W; x++)
            for (int z = 0; z < D; z++) {
                if (x != 0 && x != W - 1 && z != 0 && z != D - 1) continue;
                p.fill(x, Y0 + 1, z, x, top(RIM) - 1, z, BRICK);
                p.set(x, top(RIM), z, TEAL);
            }
    }

    /** Black brick walls with a teal band, green arrow decals on white (west/east) and blue (north/south) bands. */
    private void enclosure(Painter p) {
        int h = Y0 + 9;
        for (int x = -2; x <= W + 1; x++)
            for (int z = -2; z <= D + 1; z++) {
                if (x >= 0 && x < W && z >= 0 && z < D) continue;
                p.fill(x, 0, z, x, h, z, BRICK);
                p.set(x, Y0 + 5, z, TEAL);
            }
        for (int z = 0; z < D; z++)
            for (int y = Y0 + 6; y <= Y0 + 8; y++) { p.set(-1, y, z, "white_concrete"); p.set(W, y, z, "white_concrete"); }
        for (int z = 2; z < D - 2; z += 6) { arrow(p, -1, z, 0, -1); arrow(p, W, z + 2, 0, 1); }
        for (int x = 0; x < W; x++)
            for (int y = Y0 + 6; y <= Y0 + 8; y++) { p.set(x, y, -1, "blue_concrete"); p.set(x, y, D, "blue_concrete"); }
        for (int x = 2; x < W - 2; x += 6) { if (x + 2 < CX - 4 || x > CX + 4) { arrow(p, x + 2, -1, -1, 0); arrow(p, x, D, 1, 0); } }
    }

    /** A 3x3 chevron arrow on a wall plane; (dx, dz) = the way it points. */
    private void arrow(Painter p, int ax, int az, int dx, int dz) {
        int[][] cells = {{0, 2}, {1, 1}, {0, 0}, {-1, 2}, {0, 1}, {-1, 0}};
        for (int[] c : cells) p.set(ax + dx * c[0], Y0 + 6 + c[1], az + dz * c[0], "lime_concrete");
    }

    /** Stepped stands with banded wool seats on all four sides, billboard (west), MCC logo (east), booth (north). */
    private void stands(Painter p) {
        String[] seat = {"red_wool", "lime_wool", "yellow_wool", "purple_wool", "magenta_wool", "light_blue_wool", "orange_wool"};
        for (int r = 0; r < 7; r++) {
            int y = Y0 + 10 + r;
            int lo = -3 - r, hiX = W + 2 + r, hiZ = D + 2 + r;
            for (int x = lo; x <= hiX; x++)
                for (int z = lo; z <= hiZ; z++) {
                    boolean ring = x == lo || x == hiX || z == lo || z == hiZ;
                    if (!ring) continue;
                    p.fill(x, Y0 + 9, z, x, y - 1, z, "light_gray_concrete");
                    int band = Math.floorMod((x + z) / 4, seat.length);
                    p.set(x, y, z, r == 0 ? "white_concrete" : seat[(band + r) % seat.length]);
                }
        }
        for (int x = -3; x <= W + 2; x++) { p.set(x, Y0 + 11, -3, "white_stained_glass_pane[east=true,west=true]"); p.set(x, Y0 + 11, D + 2, "white_stained_glass_pane[east=true,west=true]"); }
        for (int z = -2; z <= D + 1; z++) { p.set(-3, Y0 + 11, z, "white_stained_glass_pane[north=true,south=true]"); p.set(W + 2, Y0 + 11, z, "white_stained_glass_pane[north=true,south=true]"); }

        int back = -10;
        for (int x = back; x <= W + 9; x++)
            for (int z = back; z <= D + 9; z++)
                if (x == back || x == W + 9 || z == back || z == D + 9) p.fill(x, Y0 + 9, z, x, Y0 + 17, z, "white_concrete");

        // PARKOUR TAG billboard on the west back wall: red field, white block letters, blue shadow (022552, 022648)
        p.fill(back, Y0 + 15, -6, back, Y0 + 34, D + 5, "red_concrete");
        p.fill(back + 1, Y0 + 15, -6, back + 1, Y0 + 15, D + 5, "white_concrete");
        p.text("PARKOUR", back, Y0 + 32, D + 3, 0, -1, "white_concrete", "blue_concrete");
        p.text("TAG", back, Y0 + 23, D / 2 + 8, 0, -1, "white_concrete", "blue_concrete");

        // MCC logo on the east back wall: yellow field, white letters (022420, 022632)
        p.fill(W + 9, Y0 + 15, 2, W + 9, Y0 + 28, D - 3, "yellow_concrete");
        p.text("MCC", W + 9, Y0 + 25, D / 2 - 8, 0, 1, "white_concrete", "orange_concrete");

        // commentary booth over the north stands: white box, red/white awning, windows, checker floor (022304, 022632)
        int bz0 = back, bz1 = -5, bx0 = CX - 10, bx1 = CX + 9;
        for (int x = bx0; x <= bx1; x++) for (int z = bz0; z <= bz1; z++) p.set(x, Y0 + 17, z, (x + z) % 2 == 0 ? "white_concrete" : "black_concrete");
        p.walls(bx0, Y0 + 18, bz0, bx1, Y0 + 23, bz1, "white_concrete");
        p.fill(bx0 + 1, Y0 + 19, bz1, bx1 - 1, Y0 + 21, bz1, "light_blue_stained_glass");
        p.fill(bx0, Y0 + 24, bz0, bx1, Y0 + 24, bz1, "smooth_quartz");
        for (int x = bx0; x <= bx1; x++) p.set(x, Y0 + 23, bz1 + 1, x % 2 == 0 ? "red_concrete" : "white_concrete");
        p.fill(bx0 + 3, Y0 + 24, bz1 - 1, bx0 + 23, Y0 + 32, bz1 - 1, "red_concrete");
        p.text("MCC", bx0 + 5, Y0 + 31, bz1, 1, 0, "white_concrete", "white_concrete");

        // red brick stadium pillars (wiki render top edge)
        int[][] cols = {{-9, -9}, {W + 8, -9}, {-9, D + 8}, {W + 8, D + 8}};
        for (int[] c : cols) {
            p.fill(c[0] - 1, Y0 + 9, c[1] - 1, c[0] + 1, Y0 + 30, c[1] + 1, "bricks");
            p.fill(c[0] - 1, Y0 + 31, c[1] - 1, c[0] + 1, Y0 + 31, c[1] + 1, "red_nether_bricks");
        }
    }

    // ------------------------------------------------------------------ north half

    /** NW: brick tower h5 with an oak deck and white trim, oak stair down to the street (022412 top-left). */
    private void plankTower(Painter p) {
        col(p, 1, 1, 5, 4, 5, BRICK);
        p.fill(1, top(5), 1, 5, top(5), 4, PLANK);
        for (int x = 1; x <= 5; x++) { p.set(x, top(5), 1, "white_concrete"); }
        for (int k = 0; k < 4; k++) col(p, 1, 5 + k, 5, 5 + k, 4 - k, PLANK);  // h4 .. h1 going south
    }

    /** Black scaffold deck h5 on posts, yellow/black chevron fascia, open underneath (022412, 022640, 022648). */
    private void chevronScaffold(Painter p) {
        int deck = top(5);
        for (int x : new int[]{7, 12}) for (int z : new int[]{1, 5}) p.fill(x, Y0 + 1, z, x, deck - 1, z, "polished_blackstone");
        p.fill(7, deck, 1, 12, deck, 5, "black_concrete");
        for (int x = 7; x <= 12; x++) p.set(x, deck - 1, 5, Math.floorMod(x, 4) < 2 ? "yellow_concrete" : "black_concrete");
        for (int x = 7; x <= 12; x += 5) p.set(x, deck, 3, "yellow_concrete");
        // toy stair up to the deck from the south (blue / purple = jump colours, but these are plain steps)
        String[] c = {"blue_wool", "purple_wool", "blue_wool", "purple_wool"};
        for (int k = 0; k < 4; k++) col(p, 9, 6 + k, 10, 6 + k, 4 - k, c[k]);
    }

    /** Orange terracotta kiosk h6, white parapet, walk-through ground floor, ladder on the east face (022412, 022312). */
    private void kiosk(Painter p) {
        int x0 = 19, x1 = 24, z0 = 1, z1 = 6;
        p.walls(x0, Y0 + 1, z0, x1, top(6) - 1, z1, "orange_terracotta");
        p.walls(x0, top(3), z0, x1, top(3), z1, "white_terracotta");
        p.fill(x0, top(6), z0, x1, top(6), z1, "smooth_stone");
        p.walls(x0, top(7), z0, x1, top(7), z1, "white_concrete");
        p.clear(21, Y0 + 1, z1, 22, Y0 + 3, z1);                       // south door
        p.clear(x0, Y0 + 1, 3, x0, Y0 + 3, 4);                         // west door
        p.fill(20, top(4), z1, 20, top(5), z1, "iron_bars[east=false,west=false,north=false,south=false]");
        p.fill(23, top(4), z1, 23, top(5), z1, "iron_bars[east=false,west=false,north=false,south=false]");
        p.set(23, Y0 + 1, 2, "barrel[facing=up]");
        p.set(21, top(6), 3, LAMP);
        p.set(22, top(6), 4, LAMP);
        for (int y = Y0 + 1; y <= top(7); y++) p.set(x1 + 1, y, 3, "ladder[facing=east]");
        // the 1-wide gap to the lounge north of the ladder is filled up to the rim (no 2-cell dead end behind it)
        p.fill(x1 + 1, Y0 + 1, 1, x1 + 1, top(RIM) - 1, 2, BRICK);
        p.fill(x1 + 1, top(RIM), 1, x1 + 1, top(RIM), 2, TEAL);
        // oak crate in the street west of the gate arm: breaks the 28-block sprint line along ax 11
        p.set(11, Y0 + 1, 9, PLANK);
    }

    /** NE dark lounge h5, purple interior, open west and south, bed shape set into the roof (022456, 022828, 022640). */
    private void lounge(Painter p) {
        int x0 = 26, x1 = 30, z0 = 1, z1 = 8;
        p.walls(x0, Y0 + 1, z0, x1, top(4), z1, DARK2);
        p.fill(x0, top(5), z0, x1, top(5), z1, DARK);
        p.fill(x0 + 1, Y0, z0 + 1, x1 - 1, Y0, z1 - 1, "purple_wool");
        p.clear(x0, Y0 + 1, 5, x0, Y0 + 3, 6);                       // west opening (clear of the kiosk ladder)
        p.clear(28, Y0 + 1, z1, 29, Y0 + 3, z1);                     // south opening
        p.fill(28, Y0 + 1, 2, 29, Y0 + 1, 2, "blue_wool");           // sofa against the back wall
        p.set(28, top(4), 5, LAMP);
        p.fill(27, top(5), 3, 28, top(5), 3, "yellow_terracotta");   // bed, flush with the roof
        p.fill(27, top(5), 4, 28, top(5), 5, "white_wool");
    }

    /** Toy stair from the north plaza (h1) up to the gate core (h8): purple / blue / pink blocks (022640). */
    private void northStair(Painter p) {
        int[][] st = stairCells();
        String[] cs = {"purple_wool", "blue_wool", "magenta_wool", "light_blue_wool", "purple_wool", GO, "blue_wool"};
        for (int i = 0; i < st.length; i++) col(p, mx(st[i][2]), mz(st[i][3]), mx(st[i][0]), mz(st[i][1]), i + 1, cs[i]);
    }

    /** South toy stair cells {ax0, az0, ax1, az1}, h = index + 1; the north stair is the point mirror. */
    private static int[][] stairCells() {
        return new int[][]{{13, 30, 14, 31}, {13, 28, 14, 29}, {15, 27, 16, 28}, {17, 26, 18, 27}, {17, 24, 18, 25}, {15, 24, 16, 25}, {14, 23, 17, 23}};
    }

    // ------------------------------------------------------------------ middle band

    /** West: long white building h4 with a black/white louver roof (022412 left), steps + ladder up its east face. */
    private void louver(Painter p) {
        int x0 = 1, x1 = 5, z0 = 11, z1 = 24;
        col(p, x0, z0, x1, z1, 3, "white_concrete");
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) p.set(x, top(4), z, (x % 2 == 0) ? "black_concrete" : "white_concrete");
        for (int z = z0 + 2; z <= z1 - 2; z += 4) p.set(3, top(4), z, LAMP);
        p.fill(x1, Y0 + 1, 15, x1, Y0 + 2, 20, "gray_concrete");      // shutters on the street face
        for (int k = 0; k < 3; k++) col(p, 6, 13 + k, 6, 13 + k, k + 1, GO);
        for (int y = Y0 + 1; y <= top(4); y++) p.set(6, y, 22, "ladder[facing=east]");
    }

    /** East: dark platform h4 (the louver's mirror) over a lit ice tunnel N-S and a cross tunnel to the street (u21_0339). */
    private void eastPlatform(Painter p) {
        int x0 = 26, x1 = 30, z0 = 11, z1 = 24;
        col(p, x0, z0, x1, z1, 3, DARK2);
        p.fill(x0, top(4), z0, x1, top(4), z1, DARK);
        p.fill(x0, Y0 + 2, z0 + 1, x0, Y0 + 3, z1 - 1, "purple_concrete");
        p.fill(x0, Y0 + 1, z0 + 1, x0, Y0 + 1, z1 - 1, TEAL);
        // tunnels: N-S x27..29 the whole length, E-W z17..18 out to the street; packed ice floor
        p.clear(27, Y0 + 1, z0, 29, Y0 + 3, z1);
        p.fill(27, Y0, z0, 29, Y0, z1, "packed_ice");
        p.clear(x0, Y0 + 1, 17, 29, Y0 + 3, 18);
        p.fill(x0, Y0, 17, 29, Y0, 18, "packed_ice");
        for (int z : new int[]{13, 21}) { p.set(28, top(4), z, LAMP); }
        p.set(30, Y0 + 2, 15, LAMP); p.set(30, Y0 + 2, 20, LAMP);
        // light-blue ice squares on the roof (022412): concrete, not ice, so runners do not slide off
        p.fill(27, top(4), 15, 29, top(4), 16, "light_blue_concrete");
        p.fill(27, top(4), 19, 29, top(4), 20, "light_blue_concrete");
        // street-face steps (mirror of the louver steps) and ladder
        for (int k = 0; k < 3; k++) col(p, mx(6), mz(13 + k), mx(6), mz(13 + k), k + 1, GO);
        for (int y = Y0 + 1; y <= top(4); y++) p.set(mx(6), y, mz(22), "ladder[facing=west]");
    }

    /** Oak decks on posts: east platform to the NE lounge roof, louver to the SW lounge roof (h4, walk underneath). */
    private void bridges(Painter p) {
        p.fill(26, top(4), 9, 28, top(4), 10, PLANK);
        p.fill(26, Y0 + 1, 9, 26, top(4) - 1, 9, "oak_log");
        p.fill(mx(28), top(4), mz(10), mx(26), top(4), mz(9), PLANK);
        p.fill(mx(26), Y0 + 1, mz(9), mx(26), top(4) - 1, mz(9), "oak_log");
    }

    /**
     * Toy-block climbs (022412 left-centre, d026): six 2x2 stacks h1..h6 winding up to a teal column with an oak belt,
     * an oak beam from it to the gate arm. West one, and its point mirror in the east street.
     */
    private void toyClimbs(Painter p) {
        int[][] cubes = {{7, 23, 1}, {9, 22, 2}, {9, 20, 3}, {7, 19, 4}, {7, 17, 5}, {9, 16, 6}};
        String[] cs = {GO, "purple_wool", "blue_wool", "magenta_wool", "purple_wool", GO};
        for (int i = 0; i < cubes.length; i++) {
            int[] c = cubes[i];
            col(p, c[0], c[1], c[0] + 1, c[1] + 1, c[2], cs[i]);
            col(p, mx(c[0] + 1), mz(c[1] + 1), mx(c[0]), mz(c[1]), c[2], cs[i]);
        }
        // oak belt on the teal columns (d026) and the oak beam on to the gate arm
        p.fill(9, top(3), 16, 10, top(3), 17, PLANK);
        p.fill(mx(10), top(3), mz(17), mx(9), top(3), mz(16), PLANK);
        p.fill(11, top(6), 16, 11, top(6), 17, PLANK);
        p.fill(mx(11), top(6), mz(17), mx(11), top(6), mz(16), PLANK);
    }

    /** Skill route: light brick 1x1 pillars h1..h4 with chains, 1-block gaps, up to the gate arm (d010, d026, u21_0342). */
    private void chainPillars(Painter p) {
        int[][] ps = {{8, 27, 1}, {10, 27, 2}, {10, 25, 3}, {12, 25, 4}};
        for (int[] q : ps) {
            for (int m = 0; m < 2; m++) {
                int x = m == 0 ? q[0] : mx(q[0]), z = m == 0 ? q[1] : mz(q[1]);
                p.fill(x, Y0 + 1, z, x, top(q[2]) - 1, z, LIGHT_BRICK);
                p.set(x, top(q[2]), z, "chiseled_stone_bricks");
            }
        }
        p.set(9, top(1), 27, "chain[axis=x]");
        p.set(10, top(2), 26, "chain[axis=z]");
        p.set(11, top(3), 25, "chain[axis=x]");
        p.set(mx(9), top(1), mz(27), "chain[axis=x]");
        p.set(mx(10), top(2), mz(26), "chain[axis=z]");
        p.set(mx(11), top(3), mz(25), "chain[axis=x]");
    }

    /**
     * Blackstone gate (wiki render centre, d018): core h8 with a face on both ends, arms h5, an E-W ice arch through
     * everything at street level (the main chokepoint, loops on both sides of it), teal steps from each arm to the core.
     */
    private void centralGate(Painter p) {
        col(p, 12, 12, 13, 23, 5, BRICK);
        col(p, 18, 12, 19, 23, 5, BRICK);
        p.fill(12, top(5), 12, 13, top(5), 23, DARK);
        p.fill(18, top(5), 12, 19, top(5), 23, DARK);
        col(p, 14, 13, 17, 22, 8, BRICK);
        p.fill(14, top(8), 13, 17, top(8), 22, DARK);
        p.fill(15, top(8), 17, 16, top(8), 18, "cyan_stained_glass");
        // arch at az 17..18, 3 high, lit ceiling, ice floor
        p.clear(12, Y0 + 1, 17, 19, Y0 + 3, 18);
        p.fill(12, Y0, 17, 19, Y0, 18, "packed_ice");
        p.fill(12, Y0 + 4, 17, 19, Y0 + 4, 18, LIGHT_BRICK);
        p.set(13, Y0 + 4, 17, LAMP); p.set(18, Y0 + 4, 18, LAMP); p.set(15, Y0 + 4, 18, LAMP); p.set(16, Y0 + 4, 17, LAMP);
        // faces: white eyes and teeth set flush into both end walls (north and south)
        for (int z : new int[]{13, 22}) {
            p.set(14, top(7), z, "white_concrete"); p.set(17, top(7), z, "white_concrete");
            for (int x = 14; x <= 17; x++) p.set(x, top(5), z, x % 2 == 0 ? "white_concrete" : "smooth_quartz");
        }
        // arm -> core steps (teal = keep going): west arm south part, east arm north part (point mirror)
        col(p, 12, 21, 13, 21, 6, GO);
        col(p, 12, 20, 13, 20, 7, GO);
        col(p, mx(13), mz(21), mx(12), mz(21), 6, GO);
        col(p, mx(13), mz(20), mx(12), mz(20), 7, GO);
    }

    // ------------------------------------------------------------------ south half

    /** SE: the NW tower's mirror, dark block h5 with teal top and teal stairs (022412 bottom-right). */
    private void tealTower(Painter p) {
        col(p, mx(5), mz(4), mx(1), mz(1), 5, DARK2);
        p.fill(mx(5), top(5), mz(4), mx(1), top(5), mz(1), TEAL);
        for (int x = mx(5); x <= mx(1); x++) p.set(x, top(5), mz(1), "white_concrete");
        for (int k = 0; k < 4; k++) col(p, mx(5), mz(5 + k), mx(1), mz(5 + k), 4 - k, GO);
    }

    /** The scaffold's mirror: a black deck h5 on posts roofing the blue-ice rink with its quartz kerb (022700, 022704). */
    private void rinkPavilion(Painter p) {
        int x0 = mx(12), x1 = mx(7), z0 = mz(5), z1 = mz(1), deck = top(5);
        p.fill(x0, Y0, z0, x1, Y0, z1, "blue_ice");
        for (int x = x0; x <= x1; x++) { p.set(x, Y0 + 1, z0 - 1, (x + 1) % 3 == 0 ? "air" : "quartz_slab[type=bottom]"); }
        for (int x : new int[]{x0, x1}) for (int z : new int[]{z0, z1}) p.fill(x, Y0 + 1, z, x, deck - 1, z, "polished_blackstone");
        p.fill(x0, deck, z0, x1, deck, z1, "black_concrete");
        for (int x = x0; x <= x1; x++) p.set(x, deck - 1, z0, Math.floorMod(x, 4) < 2 ? "light_blue_concrete" : "white_concrete");
        String[] c = {"magenta_wool", "light_blue_wool", "magenta_wool", "light_blue_wool"};
        for (int k = 0; k < 4; k++) col(p, mx(10), mz(6 + k), mx(9), mz(6 + k), 4 - k, c[k]);
    }

    /** The kiosk's mirror: white dice house h6 with black dots and a quartz parapet, walk-through, ladder west (022412). */
    private void diceHouse(Painter p) {
        int x0 = mx(24), x1 = mx(19), z0 = mz(6), z1 = mz(1);
        p.walls(x0, Y0 + 1, z0, x1, top(6) - 1, z1, "smooth_quartz");
        p.fill(x0, top(6), z0, x1, top(6), z1, "smooth_quartz");
        p.walls(x0, top(7), z0, x1, top(7), z1, "quartz_bricks");
        for (int[] d : new int[][]{{x0 + 1, z0 + 1}, {x1 - 1, z1 - 1}, {x0 + 1, z1 - 1}, {x1 - 1, z0 + 1}, {(x0 + x1) / 2, (z0 + z1) / 2}})
            p.set(d[0], top(6), d[1], "polished_blackstone");          // dots on the roof die face
        for (int z = z0 + 1; z <= z1 - 1; z += 3) { p.set(x0, top(4), z, "polished_blackstone"); }
        p.clear(mx(22), Y0 + 1, z0, mx(21), Y0 + 3, z0);                // north door (mirror of the kiosk's south door)
        p.clear(x1, Y0 + 1, mz(4), x1, Y0 + 3, mz(3));                   // east door
        p.set(mx(21), top(6), mz(3), LAMP);
        for (int y = Y0 + 1; y <= top(7); y++) p.set(x0 - 1, y, mz(3), "ladder[facing=west]");
        p.fill(x0 - 1, Y0 + 1, mz(2), x0 - 1, top(RIM) - 1, mz(1), BRICK);
        p.fill(x0 - 1, top(RIM), mz(2), x0 - 1, top(RIM), mz(1), TEAL);
        p.set(mx(11), Y0 + 1, mz(9), PLANK);
    }

    /** The lounge's mirror: teal-walled lounge h5 with a red carpet floor (022412 bottom-left red band + teal steps). */
    private void redLounge(Painter p) {
        int x0 = mx(30), x1 = mx(26), z0 = mz(8), z1 = mz(1);
        p.walls(x0, Y0 + 1, z0, x1, top(4), z1, TEAL);
        p.fill(x0, top(5), z0, x1, top(5), z1, GO);
        p.fill(x0 + 1, Y0, z0 + 1, x1 - 1, Y0, z1 - 1, "red_concrete");
        p.clear(x1, Y0 + 1, mz(6), x1, Y0 + 3, mz(5));                   // east opening
        p.clear(mx(29), Y0 + 1, z0, mx(28), Y0 + 3, z0);                 // north opening
        p.set(mx(28), top(4), mz(5), LAMP);
        p.fill(x0, Y0, z0 - 2, x1 + 7, Y0, z0 - 1, "red_concrete");     // red carpet band in the street (022412)
    }

    /** The big toy-block staircase from the south plaza (h1) up to the gate core (h7 -> h8) (022412, 022640). */
    private void toyStair(Painter p) {
        int[][] st = stairCells();
        String[] cs = {"purple_wool", "blue_wool", "magenta_wool", "light_blue_wool", "purple_wool", GO, "blue_wool"};
        for (int i = 0; i < st.length; i++) col(p, st[i][0], st[i][1], st[i][2], st[i][3], i + 1, cs[i]);
    }

    /**
     * Overhead high line (Stadium's top tier): an oak beam at h7 from the kiosk parapet over the north plaza to the
     * gate core's north landing, and its mirror from the dice house to the south landing. 4+ blocks of air under it.
     */
    private void highLine(Painter p) {
        int[][] beam = {{19, 7}, {18, 7}, {18, 8}, {18, 9}, {18, 10}, {18, 11}, {17, 11}};
        for (int[] b : beam) {
            p.set(b[0], top(7), b[1], PLANK);
            p.set(mx(b[0]), top(7), mz(b[1]), PLANK);
        }
        for (int z : new int[]{8, 10}) { p.set(18, top(7) - 1, z, "chain[axis=y]"); p.set(mx(18), top(7) - 1, mz(z), "chain[axis=y]"); }
    }

    // ------------------------------------------------------------------ cages, containment

    /** Blue steps down from each cage door to the street (022440). */
    private void cageSteps(Painter p) {
        for (int x = CX - 1; x <= CX + 1; x++) {
            col(p, x, 1, x, 1, 2, "blue_concrete");
            col(p, x, 2, x, 2, 1, "blue_concrete");
            col(p, x, D - 2, x, D - 2, 2, "blue_concrete");
            col(p, x, D - 3, x, D - 3, 1, "blue_concrete");
        }
    }

    /** Barrier ring on the wall top and a barrier roof over the pit (players cannot leave; spectators fly through). */
    private void containment(Painter p) {
        int roof = Y0 + 26;
        for (int x = -1; x <= W; x++)
            for (int z = -1; z <= D; z++) {
                boolean ring = x == -1 || x == W || z == -1 || z == D;
                if (ring) p.fill(x, Y0 + 10, z, x, roof, z, "barrier");
                p.set(x, roof, z, "barrier");
            }
    }
}
