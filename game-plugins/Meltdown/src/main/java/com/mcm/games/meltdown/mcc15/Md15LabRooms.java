package com.mcm.games.meltdown.mcc15;

/**
 * Room interiors of the Laboratory (pure Java, see {@link Md15LabGen}). Template space: x/z 1..27 inside the walls,
 * template north = z 0. Door lanes (5-wide doorways plus 2 each side, 6 deep) are kept free automatically.
 * Palette and props follow our converted facility (white / light-grey / grey concrete, blue and cyan accents, copper
 * grates, lime tanks) and the MCC Laboratory frames listed in LAB_BUILD.md (orange beams, wooden cover crates,
 * checker capture floors, blue/white platforms).
 */
final class Md15LabRooms {
    private Md15LabRooms() {}

    private static final int F = Md15LabGen.FLOOR, W = Md15LabGen.WALK;

    // ================================================================== props

    /** MCC's big wooden cover crate: 2x2 footprint, h high, oak (light) like every frame shows. */
    static void woodCrate(Md15LabGen.T t, int x, int z, int h) {
        if (!t.area(x, z, x + 1, z + 1) || !clear(t, x, z, x + 1, z + 1, h)) return;
        for (int dx = 0; dx < 2; dx++)
            for (int dz = 0; dz < 2; dz++)
                for (int y = 0; y < h; y++)
                    t.s(x + dx, W + y, z + dz, ((dx + dz + y) & 1) == 0 ? "oak_planks" : "stripped_oak_wood[axis=y]");
    }

    /**
     * Owner 2026-12-18 (capture lab "this room is cooked"): floor crates were stamped over the raised corners' stairs.
     * A crate is only built where nothing stands yet, h high from the floor.
     */
    static boolean clear(Md15LabGen.T t, int x1, int z1, int x2, int z2, int h) {
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) for (int y = W; y < W + h; y++) if (!t.empty(x, y, z)) return false;
        return true;
    }

    /** A 2x2 oak crate standing on a deck or platform: bottom at y0, h high (audit 2: MCC stacks crates on its ledges). */
    static void deckCrate(Md15LabGen.T t, int x, int y0, int z, int h) {
        for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) if (!t.free(x + dx, z + dz) || !t.empty(x + dx, y0, z + dz)) return;
        for (int dx = 0; dx < 2; dx++)
            for (int dz = 0; dz < 2; dz++)
                for (int y = 0; y < h; y++)
                    t.s(x + dx, y0 + y, z + dz, ((dx + dz + y) & 1) == 0 ? "oak_planks" : "stripped_oak_wood[axis=y]");
    }

    /** Cover for a corner whose big prop was cut by a double doorway: a crate stack and two lab tanks just outside the door lanes. */
    static void cornerCover(Md15LabGen.T t, int cx, int cz) {
        int x = cx < 14 ? 7 : 20, z = cz < 14 ? 7 : 20;
        woodCrate(t, x, z, 2);
        tank(t, cx < 14 ? x + 2 : x - 1, z, "lime_concrete", "lime_stained_glass");
        tank(t, x, cz < 14 ? z + 2 : z - 1, "light_blue_concrete", "light_blue_stained_glass");
    }

    /** Lab tank: grey foot, fluid, glass, dark cap (frames 015526 / 015756). */
    static void tank(Md15LabGen.T t, int x, int z, String fluid, String glass) {
        if (!t.free(x, z)) return;
        t.s(x, W, z, "gray_concrete");
        t.s(x, W + 1, z, fluid);
        t.s(x, W + 2, z, glass);
        t.s(x, W + 3, z, glass);
        t.s(x, W + 4, z, "polished_blackstone");
    }

    /** Lab bench: white body, quartz slab top. */
    static void bench(Md15LabGen.T t, int x1, int z1, int x2, int z2) {
        if (!t.area(x1, z1, x2, z2)) return;
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                boolean end = x == x1 || x == x2;
                t.s(x, W, z, end ? "light_gray_concrete" : "white_concrete");
                t.s(x, W + 1, z, "smooth_quartz_slab[type=bottom]");
            }
    }

    /** Platform of solid blocks h high with a white top and blue sides. */
    static void platform(Md15LabGen.T t, int x1, int z1, int x2, int z2, int h, String side, String top) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++)
                for (int y = 0; y < h; y++) {
                    boolean edge = x == Math.min(x1, x2) || x == Math.max(x1, x2) || z == Math.min(z1, z2) || z == Math.max(z1, z2);
                    t.s(x, W + y, z, y == h - 1 && !edge ? top : side);
                }
    }

    /** A stair at (x, y, z) ascending towards {@code facing}. */
    static void stair(Md15LabGen.T t, int x, int y, int z, String facing, String mat) {
        t.s(x, y, z, mat + "_stairs[facing=" + facing + ",half=bottom,shape=straight]");
    }

    static void hazardFloor(Md15LabGen.T t, int x1, int z1, int x2, int z2) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++)
                t.s(x, F, z, ((x + z) / 2 & 1) == 0 ? "yellow_concrete" : "black_concrete");
    }

    static void pipeX(Md15LabGen.T t, int x1, int x2, int y, int z, String mat) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) t.s(x, y, z, (x % 4 == 0) ? "smooth_quartz" : mat);
    }

    static void pipeZ(Md15LabGen.T t, int z1, int z2, int y, int x, String mat) {
        for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) t.s(x, y, z, (z % 4 == 0) ? "smooth_quartz" : mat);
    }

    /** Server rack row along x: 2 deep, 4 high, light strip. */
    static void rack(Md15LabGen.T t, int x1, int x2, int z) {
        if (!t.area(x1, z, x2, z + 1)) return;
        for (int x = x1; x <= x2; x++)
            for (int dz = 0; dz < 2; dz++) {
                boolean end = x == x1 || x == x2;
                t.s(x, W, z + dz, "gray_concrete");
                t.s(x, W + 1, z + dz, end ? "gray_concrete" : "black_concrete");
                t.s(x, W + 2, z + dz, end ? "gray_concrete" : (x & 1) == 0 ? "light_blue_stained_glass" : "black_concrete");
                t.s(x, W + 3, z + dz, "gray_concrete");
            }
    }

    // ================================================================== spawn rooms (10)

    /**
     * Spawn (entrance) lab, rebuilt 2026-12-15 against previews/rebuild_refs/spawn (MCC 26/28/31 frames lab_mcc28a/004-025,
     * lab_mcc28c/006-012, lab_mcc31a/005-007, rules_000337/000340, 015505): drawn on the whole room ({@code new T(rm, true)},
     * 33 x 33 or 45 x 33) in entrance coordinates a (along the entrance wall) and b (depth, 0 = entrance wall).
     * <ul>
     * <li>a dark entrance alcove behind the 3x3 team door (board 1, 4);</li>
     * <li>a wide white quartz staircase climbing to a +5 balcony along the back wall, white-railed balconies down both side
     *     walls (board 2, 3, 5-9), quartz posts with an open colonnade below;</li>
     * <li>a row of 9 lime tanks on a ledge along the back balcony (board 10, 12), two 2x2 lime tank columns;</li>
     * <li>the cyan pipe meander on the floor, a hazard machine and a dark crate corner by the entrance (board 11).</li>
     * </ul>
     */
    static void spawn(Md15LabGen g, Md15LabGen.T t) {
        Frame f = new Frame(t, t.rm.entranceSide);
        int Lw = f.L, Dp = f.D, ca = Lw / 2, deck = W + 4, back = Dp - 9;   // back balcony b back..Dp-3 (7 deep)
        // ---- dark entrance alcove: blackstone floor, side pillars, low ceiling
        for (int a = ca - 3; a <= ca + 3; a++) for (int b = 2; b <= 4; b++) f.sf(a, F, b, (a + b) % 2 == 0 ? "polished_blackstone" : "polished_deepslate");   // b 1 is the door sill
        for (int a = ca - 3; a <= ca + 3; a++) for (int b = 2; b <= 4; b++) f.sf(a, W + 5, b, "polished_blackstone_bricks");
        for (int a : new int[]{ca - 4, ca + 4}) for (int b = 1; b <= 4; b++) for (int y = W; y <= W + 5; y++) f.s(a, y, b, y == W + 2 && b == 4 ? "sea_lantern" : "polished_blackstone_bricks");
        // ---- back balcony and side balconies at +5 (decks forced over door lanes), quartz posts, white rails
        for (int a = 2; a <= Lw - 3; a++)            // depth 1 left free on every wall: door portals stand there
            for (int b = 8; b <= Dp - 3; b++) {
                boolean backBand = b >= back, sideBand = a <= 5 || a >= Lw - 6;
                if (!backBand && !sideBand) continue;
                f.sf(a, deck, b, b == Dp - 3 || a == 2 || a == Lw - 3 ? "light_gray_concrete" : "smooth_quartz");
                boolean frontB = b == back && !(a <= 5 || a >= Lw - 6), frontA = !backBand && (a == 5 || a == Lw - 6), endA = b == 8 && sideBand;
                boolean stairGap = b == back && a >= ca - 3 && a <= ca + 2;
                if ((frontB || frontA || endA) && !stairGap) f.sf(a, deck + 1, b, "white_stained_glass_pane");
                if ((frontB || frontA) && (a + b) % 4 == 0) for (int y = W; y < deck; y++) f.s(a, y, b, "quartz_pillar");
            }
        // lime tanks on a ledge along the back balcony
        for (int i = -4; i <= 4; i++) {
            int a = ca + 2 * i;
            f.sf(a, deck + 1, Dp - 3, "smooth_quartz_slab[type=bottom]");
            f.sf(a, deck + 2, Dp - 3, "lime_concrete");
            f.sf(a, deck + 3, Dp - 3, "lime_stained_glass");
            f.sf(a, deck + 4, Dp - 3, "lime_stained_glass");
            f.sf(a, deck + 5, Dp - 3, "polished_blackstone");
        }
        // ---- the wide quartz staircase (6 wide) up to the middle of the back balcony
        for (int k = 0; k < 5; k++) {
            int b = back - 5 + k;
            for (int a = ca - 3; a <= ca + 2; a++) {
                for (int y = W; y < W + k; y++) f.s(a, y, b, "smooth_quartz");
                f.stair(a, W + k, b, Frame.AWAY, a == ca - 3 || a == ca + 2 ? "stone_brick" : "quartz");
            }
            // audit 2 (spawn board 2, 3, 6, 7): MCC's staircase runs between solid navy balustrades with a white cap, not open sides
            for (int a : new int[]{ca - 4, ca + 3}) {
                for (int y = W; y <= W + k; y++) f.s(a, y, b, "blue_concrete");
                f.s(a, W + k + 1, b, "smooth_quartz_slab[type=bottom]");
            }
        }
        // 2x2 lime tank columns either side of the staircase
        for (int a0 : new int[]{ca - 7, ca + 5}) for (int da = 0; da < 2; da++) for (int db = 0; db < 2; db++) f.bigTank(a0 + da, back - 4 + db);
        // lab bench rows between the side balconies and the meander
        for (int[] seg : new int[][]{{6, ca - 7}, {ca + 7, Lw - 7}})
            if (seg[1] - seg[0] >= 2)   // two bench rows each side
                for (int a = seg[0]; a <= seg[1]; a++)
                    for (int b : new int[]{back - 10, back - 9, back - 6, back - 5}) { f.s(a, W, b, "white_concrete"); f.s(a, W + 1, b, b == back - 5 ? "light_blue_stained_glass" : "smooth_quartz_slab[type=bottom]"); }
        if (Lw > 40) {                                   // wide rooms: two more tank columns and crate stacks
            for (int a0 : new int[]{ca - 12, ca + 11}) for (int da = 0; da < 2; da++) for (int db = 0; db < 2; db++) f.bigTank(a0 + da, back - 3 + db);
            f.woodCrate(7, back - 2, 2); f.woodCrate(Lw - 9, back - 2, 2);
        }
        // ---- cyan pipe meander on the floor (1 high, jumpable)
        int m1 = 7, m2 = back - 7;
        for (int b = m1; b <= m2; b++) { f.s(ca - 6, W, b, b % 4 == 0 ? "smooth_quartz" : "cyan_concrete"); f.s(ca + 6, W, b, b % 4 == 0 ? "smooth_quartz" : "cyan_concrete"); }
        for (int a = ca - 6; a <= ca + 6; a++) if (Math.abs(a - ca) > 1) f.s(a, W, m1, a % 4 == 0 ? "smooth_quartz" : "cyan_concrete");
        for (int a = ca - 6; a <= ca - 2; a++) f.s(a, W, m2, "cyan_concrete");
        for (int a = ca + 2; a <= ca + 6; a++) f.s(a, W, m2, "cyan_concrete");
        // ---- hazard machine (left of the entrance) and a dark crate corner (right)
        for (int a = 6; a <= 10; a++)
            for (int b = 2; b <= 6; b++) {
                boolean rim = a == 6 || a == 10 || b == 2 || b == 6;
                if (rim) { f.s(a, F, b, ((a + b) & 1) == 0 ? "yellow_concrete" : "black_concrete"); continue; }
                for (int y = W; y <= W + 3; y++) f.s(a, y, b, y == W + 3 ? "gray_concrete" : y == W + 1 && a == 8 ? "redstone_lamp[lit=true]" : "yellow_concrete");
            }
        f.woodCrate(Lw - 9, 3, 2); f.woodCrate(Lw - 7, 3, 1); f.woodCrate(Lw - 9, 5, 1);
        for (int a = Lw - 11; a <= Lw - 10; a++) f.stair(a, W, 4, Frame.TOWARD, "dark_oak");
        // ---- coin crate spots: floor, balconies, under the back balcony
        f.crate(ca - 4, W, m1 + 2); f.crate(ca + 4, W, m1 + 2); f.crate(ca, W, m2 - 1);
        f.crate(ca - 5, W + 5, Dp - 4); f.crate(ca + 5, W + 5, Dp - 4); f.crate(3, W + 5, 12); f.crate(Lw - 4, W + 5, 12);
        f.crate(6, W, Dp - 3); f.crate(Lw - 7, W, Dp - 3);
    }

    /**
     * Writer in a room's entrance frame on an unrotated whole-room T: a runs along the entrance wall (left to right seen
     * from the entrance), b is the depth from it. Used by {@link #spawn}.
     */
    static final class Frame {
        static final int TOWARD = 0, AWAY = 1, LEFT = 2, RIGHT = 3;
        final Md15LabGen.T t; final int side, L, D;
        Frame(Md15LabGen.T t, int side) {
            this.t = t; this.side = side;
            boolean ns = side == Md15LabGen.N || side == Md15LabGen.SO;
            L = ns ? t.nx : t.nz; D = ns ? t.nz : t.nx;
        }
        int x(int a, int b) {
            return switch (side) { case Md15LabGen.N -> a; case Md15LabGen.SO -> t.nx - 1 - a; case Md15LabGen.W -> b; default -> t.nx - 1 - b; };
        }
        int z(int a, int b) {
            return switch (side) { case Md15LabGen.N -> b; case Md15LabGen.SO -> t.nz - 1 - b; case Md15LabGen.W -> t.nz - 1 - a; default -> a; };
        }
        void s(int a, int y, int b, String st) { t.s(x(a, b), y, z(a, b), st); }
        void sf(int a, int y, int b, String st) { t.sf(x(a, b), y, z(a, b), st); }
        void crate(int a, int y, int b) { t.crate(x(a, b), y, z(a, b)); }
        void bigTank(int a, int b) { Md15LabRooms.bigTank(t, x(a, b), z(a, b)); }
        void woodCrate(int a, int b, int h) {
            int x1 = Math.min(x(a, b), x(a + 1, b + 1)), z1 = Math.min(z(a, b), z(a + 1, b + 1));
            Md15LabRooms.woodCrate(t, x1, z1, h);
        }
        /** A stair at (a, y, b) climbing in frame direction dir (TOWARD the entrance, AWAY, LEFT, RIGHT). */
        void stair(int a, int y, int b, int dir, String mat) {
            int[] d = switch (dir) { case TOWARD -> new int[]{0, -1}; case AWAY -> new int[]{0, 1}; case LEFT -> new int[]{-1, 0}; default -> new int[]{1, 0}; };
            int dx = x(a + d[0], b + d[1]) - x(a, b), dz = z(a + d[0], b + d[1]) - z(a, b);
            String f = dx > 0 ? "east" : dx < 0 ? "west" : dz > 0 ? "south" : "north";
            Md15LabRooms.stair(t, x(a, b), y, z(a, b), f, mat);
        }
    }

    // ================================================================== capture rooms (4)

    /**
     * Capture lab, MCC 26 style, rebuilt 2026-12-15 against previews/rebuild_refs/capture_mcc26 (frames 015647-015732,
     * mcc30_000026/042, mcctcc_000008/012, lab_mcc28b/019-047): drawn on the whole room ({@code new T(rm, true)}).
     * Stone-brick floor, the dark capture pad with white tiles round the stack, a low coffered ceiling at +8, two big
     * raised corners at +5 with stone stairs, a glass-walled office booth (window wall) and a partitioned office instead of
     * the other two corner platforms, big oak crates and a low cyan pipe ring round the pad.
     */
    static void capture(Md15LabGen g, Md15LabGen.T t) {
        int n = t.nx, c = n / 2, e = n - 2;
        for (int x = 1; x <= e; x++)
            for (int z = 1; z <= e; z++) {
                String cur = g.get(t.wx(x, z), F, t.wz(x, z));
                if (cur.contains("yellow_concrete") || cur.contains("black_concrete")) continue;
                t.sf(x, F, z, ((x * 7 + z * 13) % 11) == 0 ? "cracked_stone_bricks" : "stone_bricks");
            }
        capturePad(t, c);
        // low coffered ceiling at +8
        for (int x = 1; x <= e; x++)
            for (int z = 1; z <= e; z++) {
                int mx = Math.floorMod(x - c, 4), mz = Math.floorMod(z - c, 4);
                t.sf(x, W + 8, z, mx == 2 || mz == 2 ? "gray_concrete" : mx == 0 && mz == 0 ? "sea_lantern" : "light_gray_concrete");
            }
        // two big raised corners (NW, SE) at +5, 3-wide stone stairs along the wall, glass rails
        raisedCorner(t, 2, 2, 12, 12, 1);
        raisedCorner(t, e - 10, e - 10, e - 1, e - 1, -1);
        // floor-to-ceiling posts at the office and booth corners
        for (int y = W; y < W + 8; y++) { t.s(e - 9, y, 11, "gray_concrete"); t.s(11, y, e - 9, "gray_concrete"); }
        // NE: partitioned office - an L of white half walls with a glass top, benches and screens inside
        int ox = e - 9;
        for (int x = ox; x <= e - 1; x++) partition(t, x, 11);
        for (int z = 2; z <= 11; z++) if (z < 5 || z > 7) partition(t, ox, z);
        for (int x = ox + 2; x <= e - 2; x++) { benchCell(t, x, 3); benchCell(t, x, 4); benchCell(t, x, 6); benchCell(t, x, 8); benchCell(t, x, 9); }
        // SW: office booth behind a window wall (blue base, glass panes, white cap), a doorway, lime tanks inside
        int bz = e - 9;
        for (int x = 2; x <= 11; x++) windowWall(t, x, bz);
        for (int z = bz; z <= e - 1; z++) if (z < e - 5 || z > e - 4) windowWall(t, 11, z);
        for (int x = 3; x <= 10; x++) tank(t, x, e - 1, "lime_concrete", "lime_stained_glass");
        for (int z = bz + 1; z <= e - 2; z++) tank(t, 2, z, "light_blue_concrete", "light_blue_stained_glass");
        for (int z = 2; z <= 10; z++) server(t, e - 1, z);
        for (int x = ox + 2; x <= e - 2; x += 2) tank(t, x, 10, "lime_concrete", "lime_stained_glass");
        for (int x = ox + 4; x <= e - 1; x++) tank(t, x, 12, "light_blue_concrete", "light_blue_stained_glass");   // tank row outside the partition
        for (int x = 3; x <= 9; x++) { benchCell(t, x, bz + 3); benchCell(t, x, bz + 4); benchCell(t, x, bz + 6); benchCell(t, x, bz + 7); }
        // low cyan pipe ring round the pad (1 high, gaps on the axes)
        for (int k = -6; k <= 6; k++) {
            if (Math.abs(k) <= 1) continue;
            String p = Math.abs(k) % 3 == 0 ? "smooth_quartz" : "cyan_concrete";
            // owner 2026-12-18: never through the raised corners' stairs (the ring used to cut the NW stair's foot)
            for (int[] q : new int[][]{{c + k, c - 6}, {c + k, c + 6}, {c - 6, c + k}, {c + 6, c + k}})
                if (t.empty(q[0], W, q[1])) t.s(q[0], W, q[1], p);
        }
        // dark low walls (1 high) between the ring and the offices
        for (int k = 0; k < 3; k++) {
            t.s(c + 7 + k, W, c - 8, "polished_deepslate"); t.s(c - 9 + k, W, c + 8, "polished_deepslate");
        }
        // big oak crates (3x3) and 2x2 crates round the ring
        bigCrate(t, c - 9, c - 2, 2); bigCrate(t, c + 7, c - 2, 2);
        bigCrate(t, c + 2, c - 9, 2); bigCrate(t, c - 4, c + 7, 2);
        woodCrate(t, c - 9, c + 3, 1); woodCrate(t, c + 8, c - 4, 1);
        woodCrate(t, c + 4, c + 3, 1); woodCrate(t, c - 2, c - 9, 1);
        woodCrate(t, c - 5, c - 5, 1); woodCrate(t, c + 4, c - 5, 2); woodCrate(t, c - 5, c + 4, 2); woodCrate(t, c + 1, c + 7, 1);
        for (int k : new int[]{-1, 1}) tank(t, c - 8 + k, c + 2, "lime_concrete", "lime_stained_glass");
        // crate spots: floor, raised corners, offices
        t.crate(c - 5, W, c + 3); t.crate(c + 5, W, c - 1); t.crate(c, W, c - 5); t.crate(c + 1, W, c + 5);
        t.crate(5, W + 5, 5); t.crate(e - 4, W + 5, e - 4);
        t.crate(e - 2, W, 5); t.crate(3, W, bz + 5);
    }

    /**
     * Greenhouse capture lab (MCC 27/28), new 2026-12-15 after previews/rebuild_refs/capture_greenhouse (frames
     * lab_mcc28a/028-038, lab_mcc28c/019-030, 013457): blue walls with big windows and a glass roof (the 12+ ceiling,
     * walls in {@link Md15LabGen}), a mud and grass floor with moss, small azalea trees and bushes, wooden planters, the
     * same capture pad, and +5 balconies on two walls reached by wide white quartz stairs. Used for 2 of the 4 capture rooms.
     */
    static void captureGreenhouse(Md15LabGen g, Md15LabGen.T t) {
        int n = t.nx, c = n / 2, e = n - 2;
        for (int x = 1; x <= e; x++)
            for (int z = 1; z <= e; z++) {
                String cur = g.get(t.wx(x, z), F, t.wz(x, z));
                if (cur.contains("yellow_concrete") || cur.contains("black_concrete")) continue;
                int patch = Math.floorMod(x / 3 * 5 + z / 4 * 3 + (x * z) % 3, 7), h = Math.floorMod(x * 31 + z * 17, 13);
                // audit 2 (capture_greenhouse 3-6, 9, 12): the floor is mostly orange terracotta and packed mud in big
                // patches, with grass and moss between
                int big = Math.floorMod(x / 5 * 7 + z / 5 * 11 + (x / 5) * (z / 5), 5);
                t.sf(x, F, z, patch == 0 ? "grass_block" : patch == 1 ? "moss_block" : big <= 1 ? (h < 2 ? "terracotta" : "orange_terracotta")
                        : h < 3 ? "mud_bricks" : h < 5 ? "coarse_dirt" : "packed_mud");
            }
        capturePad(t, c);
        // glass greenhouse roof
        for (int x = 1; x <= e; x++)
            for (int z = 1; z <= e; z++)
                t.sf(x, Md15LabGen.ROOF, z, Math.floorMod(x - c, 4) == 0 || Math.floorMod(z - c, 4) == 0 ? "white_concrete" : "light_blue_stained_glass");
        // balconies at +5 on the north and south walls (depth 1 stays clear for the door portals), quartz posts, glass rails
        for (int[] b : new int[][]{{2, 7, 7, 4, 8}, {e - 6, e - 1, e - 6, e - 8, e - 4}}) {
            int z1 = b[0], z2 = b[1], front = b[2], s1 = b[3], s2 = b[4];
            for (int x = 2; x <= e - 1; x++)
                for (int z = z1; z <= z2; z++) {
                    t.sf(x, W + 4, z, z == front ? "smooth_quartz" : "white_concrete");
                    boolean stairGap = x >= s1 && x <= s2;
                    if (z == front && !stairGap) t.sf(x, W + 5, z, "iron_bars");   // audit 2: dark railings (board 2, 5, 9)
                    if (z == front && x % 4 == 1) for (int y = W; y < W + 4; y++) t.s(x, y, z, "quartz_pillar");
                }
            // wide white quartz stairs (5 wide) down into the room
            int dir = front == z2 ? 1 : -1;
            for (int k = 0; k < 5; k++) {
                int z = front + dir * (5 - k);
                for (int x = s1; x <= s2; x++) {
                    for (int y = W; y < W + k; y++) t.s(x, y, z, "smooth_quartz");
                    stair(t, x, W + k, z, dir == 1 ? "north" : "south", "quartz");
                }
            }
            // potted plants and benches under the balcony
            for (int x = 3; x <= e - 2; x += 3) t.s(x, W, front == z2 ? z1 + 1 : z2 - 1, "flowering_azalea");
        }
        // small trees, planters and bushes
        int[][] trees = {{c + 9, c - 6}, {c - 9, c + 6}, {c - 5, c + 6}, {c + 5, c - 6}};   // owner 2026-12-15: none in the stairs
        for (int i = 0; i < trees.length; i++) if (i < 2) oakTree(g, t, trees[i][0], trees[i][1], 6); else smallTree(t, trees[i][0], trees[i][1], 4);
        // cacti on sand beds (board 4)
        for (int[] p : new int[][]{{c - 6, c - 2}, {c + 6, c + 2}, {c + 2, c + 6}}) {
            if (!t.area(p[0] - 1, p[1] - 1, p[0] + 1, p[1] + 1)) continue;
            boolean clear = true;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = W; y <= W + 2; y++) if (!t.empty(p[0] + dx, y, p[1] + dz)) clear = false;
            if (!clear) continue;
            t.s(p[0], F, p[1], "sand");
            for (int y = W; y < W + 2 + (p[0] & 1); y++) t.s(p[0], y, p[1], "cactus");
        }
        planter(t, c - 3, c - 9); planter(t, c + 1, c + 7); planter(t, c + 7, c - 1); planter(t, c - 9, c - 1);
        for (int x = 2; x <= e - 1; x++)
            for (int z = 9; z <= e - 9; z++) {
                if (Math.abs(x - c) <= 4 && Math.abs(z - c) <= 4) continue;
                if (Math.floorMod(x * 13 + z * 7, 17) == 0 && t.free(x, z)) { t.s(x, F, z, "moss_block"); t.s(x, W, z, "azalea"); }
            }
        woodCrate(t, c - 2, c + 10, 2); woodCrate(t, c + 3, c - 11, 1);
        // crate spots: floor, balconies
        t.crate(c - 7, W, c + 4); t.crate(c + 4, W, c + 1); t.crate(c, W, c - 7); t.crate(c - 1, W, c + 7);
        t.crate(c - 6, W + 5, 4); t.crate(c + 6, W + 5, e - 3);
    }

    /** The capture pad: 7x7 dark, white tiles on alternating cells outside the stack's 3x3. */
    static void capturePad(Md15LabGen.T t, int c) {
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++) {
                boolean tile = Math.max(Math.abs(dx), Math.abs(dz)) >= 2 && ((dx + dz) & 1) == 0;
                t.sf(c + dx, F, c + dz, tile ? "white_concrete" : "gray_concrete");
            }
    }

    /** A raised corner (deck at +4, stand at +5) with a 3-wide stone stair down its inner face along z (dir +1: corner at low x/z). */
    static void raisedCorner(Md15LabGen.T t, int x1, int z1, int x2, int z2, int dir) {
        // audit 2 (capture_mcc26 3, 8, 15): a dark ledge (deepslate faces, a stone-brick deck with a dark border), not a
        // flat grey block
        platform(t, x1, z1, x2, z2, 5, "deepslate_bricks", "stone_bricks");
        for (int x = x1 + 1; x < x2; x++)
            for (int z = z1 + 1; z < z2; z++)
                if (x == x1 + 1 || x == x2 - 1 || z == z1 + 1 || z == z2 - 1) t.s(x, W + 4, z, "polished_deepslate");
                else if (((x * 7 + z * 13) % 11) == 0) t.s(x, W + 4, z, "cracked_stone_bricks");
        // crates and a barrel cluster on the ledge, in the wall-side corner (the crate spot and the stair landing stay clear)
        int wx = dir > 0 ? x1 : x2 - 1, wz = dir > 0 ? z1 : z2 - 1;
        deckCrate(t, wx, W + 5, wz, 2);
        deckCrate(t, wx + (dir > 0 ? 3 : -3), W + 5, wz, 1);
        deckCrate(t, wx, W + 5, wz + (dir > 0 ? 3 : -3), 1);
        for (int k = 0; k < 3; k++) t.s(wx + (dir > 0 ? 6 + k : -6 - k), W + 5, wz, "barrel[facing=up]");
        int sx1 = dir > 0 ? x2 - 3 : x1 + 1, edge = dir > 0 ? z2 : z1;
        for (int k = 0; k < 5; k++) {
            int z = edge + dir * (5 - k);
            for (int x = sx1; x < sx1 + 3; x++) {
                for (int y = W; y < W + k; y++) t.s(x, y, z, "stone_bricks");
                stair(t, x, W + k, z, dir > 0 ? "north" : "south", "stone_brick");
            }
        }
        int fx = dir > 0 ? x2 : x1;
        for (int z = z1; z <= z2; z++) t.s(fx, W + 5, z, "light_gray_stained_glass_pane");
        for (int x = x1; x <= x2; x++) if (x < sx1 || x >= sx1 + 3) t.s(x, W + 5, edge, "light_gray_stained_glass_pane");
    }

    /** One server rack cell: dark body with lit panels, 4 high. */
    static void server(Md15LabGen.T t, int x, int z) {
        for (int y = W; y < W + 4; y++) t.s(x, y, z, (y + z) % 2 == 0 ? "polished_blackstone" : "light_blue_stained_glass");
        t.s(x, W + 4, z, "gray_concrete");
    }

    /** One cell of a white office partition: grey foot, white, glass pane top. */
    static void partition(Md15LabGen.T t, int x, int z) {
        t.s(x, W, z, "gray_concrete"); t.s(x, W + 1, z, "white_concrete"); t.s(x, W + 2, z, "white_concrete");
        t.s(x, W + 3, z, "white_stained_glass_pane");
    }

    /** One cell of a window wall: blue base, two glass panes, white cap. */
    static void windowWall(Md15LabGen.T t, int x, int z) {
        t.s(x, W, z, "blue_concrete"); t.s(x, W + 1, z, "blue_concrete");
        t.s(x, W + 2, z, "light_blue_stained_glass_pane"); t.s(x, W + 3, z, "light_blue_stained_glass_pane");
        t.s(x, W + 4, z, "white_concrete");
    }

    /** One cell of a desk: white body, quartz slab top. */
    static void benchCell(Md15LabGen.T t, int x, int z) {
        t.s(x, W, z, "white_concrete"); t.s(x, W + 1, z, "smooth_quartz_slab[type=bottom]");
    }

    /** Big oak crate, 3x3, h high. */
    static void bigCrate(Md15LabGen.T t, int x, int z, int h) {
        if (!t.area(x, z, x + 2, z + 2) || !clear(t, x, z, x + 2, z + 2, h)) return;
        for (int dx = 0; dx < 3; dx++)
            for (int dz = 0; dz < 3; dz++)
                for (int y = 0; y < h; y++)
                    t.s(x + dx, W + y, z + dz, dx == 1 && dz == 1 ? "oak_planks" : (dx != 1 && dz != 1) ? "stripped_oak_wood[axis=y]" : "oak_planks");
    }

    /** Small azalea tree: oak trunk h high, a 3x3 leaf crown on the top two levels, one leaf on top. */
    static void smallTree(Md15LabGen.T t, int x, int z, int h) {
        if (!t.area(x - 1, z - 1, x + 1, z + 1)) return;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = W; y <= W + h + 1; y++) if (!t.free(x + dx, z + dz) || !t.empty(x + dx, y, z + dz)) return;   // never in stairs or props
        t.s(x, F, z, "grass_block");
        for (int y = 0; y < h; y++) t.s(x, W + y, z, "oak_log[axis=y]");
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                for (int y = h - 1; y <= h; y++) {
                    if (dx == 0 && dz == 0 && y < h) continue;
                    t.s(x + dx, W + y, z + dz, Math.floorMod(dx + dz + y, 3) == 0 ? "flowering_azalea_leaves[persistent=true]" : "azalea_leaves[persistent=true]");
                }
        t.s(x, W + h + 1, z, "azalea_leaves[persistent=true]");
    }

    /** Oak tree (audit 2, capture_greenhouse 3-5, 10-12): trunk h high, a round 5x5 crown on the top three levels, 3x3 cap. */
    static void oakTree(Md15LabGen g, Md15LabGen.T t, int x, int z, int h) {
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int y = W + h - 3; y <= W + h + 1; y++)
            if (!t.free(x + dx, z + dz) || !(t.empty(x + dx, y, z + dz) || g.get(t.wx(x + dx, z + dz), y, t.wz(x + dx, z + dz)).startsWith("minecraft:light")))
                { smallTree(t, x, z, Math.min(h, 4)); return; }
        for (int y = W; y < W + h - 3; y++) if (!t.empty(x, y, z)) return;
        t.s(x, F, z, "grass_block");
        for (int y = 0; y < h; y++) t.s(x, W + y, z, "oak_log[axis=y]");
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++)
                for (int y = h - 3; y <= h + 1; y++) {
                    int r = Math.abs(dx) + Math.abs(dz);
                    boolean in = y <= h - 1 ? r <= 3 : y == h ? r <= 2 : r <= 1;
                    if (!in || (dx == 0 && dz == 0 && y < h)) continue;
                    t.s(x + dx, W + y, z + dz, Math.floorMod(dx * 3 + dz + y, 5) == 0 ? "azalea_leaves[persistent=true]" : "oak_leaves[persistent=true]");
                }
    }

    /** Wooden planter 3x3, 2 high, with moss and leaves on top. */
    static void planter(Md15LabGen.T t, int x, int z) {
        if (!t.area(x, z, x + 2, z + 2)) return;
        for (int dx = 0; dx < 3; dx++)
            for (int dz = 0; dz < 3; dz++) {
                t.s(x + dx, W, z + dz, dx == 1 && dz == 1 ? "moss_block" : "spruce_planks");
                t.s(x + dx, W + 1, z + dz, dx == 1 && dz == 1 ? "azalea_leaves[persistent=true]" : "moss_carpet");
            }
    }

    // ================================================================== core

    /**
     * Central Core (MCC 26+ "fan" room): a 45x45 hall, 30 blocks tall. Version 3 follows the YouTube frames in
     * research/mcc_archive/meltdown/frames/lab_yt (MCC 30, 31, BC, TCC) and lab_vod (MCC 26):
     * <ul>
     * <li>a ROUND lava pit (radius 17.5) inside the square hall, its rim two dark blackstone steps down to the lava
     *     (mcc31_000042/000046/000048 round rim); the floor outside the circle (big corners), 7-deep landings at the 4 doors;</li>
     * <li>12 white columns standing on the floor just outside the rim, up to the roof (mcc31_000046, lab_vod/015838);</li>
     * <li>the hub: a 15x15 dark deck with cut corners one block up, white squares, hazard mouths, stepped dark base and a
     *     leg into the lava, the 3x3x2 core stack in the middle (placed by the game); no corner pillars (those belong to
     *     the older "stool" core: mcc35_000044, mcc34_000148);</li>
     * <li>4 white fan blades in a pinwheel from the hub to the rim, their decks made of 2x2 iron grates over the lava
     *     (orange) or over a dark underlay, between white ribs (mcc31_000024, mccbc_000142, mcctcc_000046);</li>
     * <li>walls: navy lower storey with white-framed niches, white band, upper gallery storey white with grey niches,
     *     navy top storey, orange girders up the walls every 8 blocks, a dark ceiling with a light-grey girder X
     *     (mcc31_000036/000042, mccbc_000150, mcc30_000154); the upper gallery round the hall with a white parapet and
     *     two wall stairs (NE, SW) as in v2 (lab_vod/015838 / 015844).</li>
     * </ul>
     * Removed from v2 because no footage shows them: the hanging coolant crown, chained lanterns, skylight, the hub's
     * quartz corner pillars and the dark ledge columns.
     */
    static void core(Md15LabGen g, Md15LabGen.T t) {
        int n = t.n, c = n / 2, last = n - 2, top = Md15LabGen.CORE_ROOF;
        // --- floor + door landings, round stepped rim, pit
        boolean[][] ledge = new boolean[n][n];
        for (int x = 1; x <= last; x++)
            for (int z = 1; z <= last; z++) ledge[x][z] = coreLedge(x, z, c, n);
        int[][] dist = new int[n][n];
        for (int x = 1; x <= last; x++)
            for (int z = 1; z <= last; z++) {
                if (ledge[x][z]) continue;
                dist[x][z] = near(ledge, x, z) ? 1 : 3;
            }
        for (int x = 1; x <= last; x++)
            for (int z = 1; z <= last; z++)
                if (dist[x][z] == 3 && nearDist1(dist, x, z)) dist[x][z] = 2;
        for (int x = 1; x <= last; x++)
            for (int z = 1; z <= last; z++) {
                if (ledge[x][z]) {
                    boolean rim = false;
                    for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (!ledge[x + d[0]][z + d[1]] && x + d[0] >= 1 && x + d[0] <= last && z + d[1] >= 1 && z + d[1] <= last) rim = true;
                    if (rim) { t.sf(x, F, z, "polished_blackstone"); t.sf(x, F - 1, z, "gray_concrete"); }
                    continue;
                }
                t.sf(x, F, z, "air");
                String out = outward(x - c, z - c);
                if (dist[x][z] == 1) {
                    t.sf(x, F - 1, z, "polished_blackstone_stairs[facing=" + out + ",half=bottom,shape=straight]");
                    t.sf(x, F - 2, z, "polished_deepslate");
                } else {
                    t.sf(x, F - 1, z, "air");
                    if (dist[x][z] == 2) t.sf(x, F - 2, z, "polished_blackstone_stairs[facing=" + out + ",half=bottom,shape=straight]");
                    else t.sf(x, F - 2, z, "air");
                }
            }
        // --- the hub
        int h = 7;
        for (int dx = -h; dx <= h; dx++)
            for (int dz = -h; dz <= h; dz++) {
                int ax = Math.abs(dx), az = Math.abs(dz), m = Math.max(ax, az), sum = ax + az;
                if (sum > 12) continue;                       // cut corners
                int x = c + dx, z = c + dz;
                boolean edge = m == h || sum == 12;
                t.sf(x, F, z, "gray_concrete");
                t.sf(x, F - 1, z, m <= h - 1 && sum <= 11 ? "polished_blackstone" : "air");
                t.sf(x, F - 2, z, m <= h - 2 && sum <= 10 ? "polished_deepslate" : "air");
                if (m <= 3) for (int y = Md15LabGen.LAVA_LO; y <= F - 3; y++) t.sf(x, y, z, m == 3 ? "polished_deepslate" : "gray_concrete");
                String st;
                if (edge) st = "polished_blackstone";
                else if (m == h - 1) st = "light_gray_concrete";
                else if (m <= 1) st = "black_concrete";
                else st = (dx & 1) == 0 && (dz & 1) == 0 ? "white_concrete" : "black_concrete";
                t.sf(x, W, z, st);
            }
        // --- 4 fan blades in a pinwheel (u = out from the centre, v = across, -7..-1) up to the rim:
        //     white ribs every 3 blocks along and in the middle, 2x2 iron grates between them over the lava or a dark underlay
        String[] towards = {"south", "west", "north", "east"};
        for (int k = 0; k < 4; k++)
            for (int u = h + 1; u <= c - 1; u++)
                for (int v = -h; v <= -1; v++) {
                    int[] p = blade(k, u, v, c);
                    if (ledge[p[0]][p[1]]) continue;
                    boolean rim = v == -h || v == -1;
                    boolean rib = rim || v == -4 || u % 3 == 0 || u <= h + 2;
                    if (rib) {
                        t.sf(p[0], F, p[1], rim ? "smooth_quartz" : "white_concrete");
                        t.sf(p[0], F - 1, p[1], "light_gray_concrete");
                        t.sf(p[0], F - 2, p[1], rim ? "air" : "gray_concrete");
                    } else {
                        boolean lava = ((u / 3) & 1) == 1;
                        t.sf(p[0], F, p[1], "iron_trapdoor[facing=north,half=top,open=false]");
                        t.sf(p[0], F - 1, p[1], lava ? "air" : "black_concrete");
                        t.sf(p[0], F - 2, p[1], "air");
                    }
                    if (u == h + 1 && v >= -5) t.sf(p[0], W, p[1], "smooth_quartz_stairs[facing=" + towards[k] + ",half=bottom,shape=straight]");
                }
        // hazard-striped mouths where the blades meet the hub
        for (int k = 0; k < 4; k++)
            for (int v = -5; v <= -1; v++) {
                int[] p = blade(k, h, v, c);
                t.sf(p[0], W, p[1], (v & 1) == 0 ? "yellow_concrete" : "black_concrete");
            }
        // --- upper gallery: floor 3 deep at y71 (stand at 72), white parapet with a quartz cap, dark band under its edge
        int gy = W + 7;
        for (int x = 1; x <= last; x++)
            for (int z = 1; z <= last; z++) {
                int d = Math.min(Math.min(x, z), Math.min(n - 1 - x, n - 1 - z));
                if (d <= 3) t.sf(x, gy, z, ((x + z) & 3) == 0 ? "light_gray_concrete" : "smooth_stone");
                else if (d == 4) {
                    t.sf(x, gy - 1, z, "gray_concrete");
                    t.sf(x, gy, z, "gray_concrete");
                    t.sf(x, gy + 1, z, "white_concrete");
                    t.sf(x, gy + 2, z, "smooth_quartz_slab[type=bottom]");
                }
            }
        // orange girders up the walls every 8 blocks (depth 1; door lanes skip themselves, the wall stairs are left free)
        for (int i = 6; i <= last; i += 8) {
            boolean stairN = i >= c + 6 && i <= c + 15, stairS = n - 1 - i >= c + 6 && n - 1 - i <= c + 15;
            for (int y = W; y < top; y++) {
                if (!stairN) t.s(i, y, 1, "orange_concrete");
                if (!stairS) t.s(i, y, last, "orange_concrete");
                t.s(1, y, i, "orange_concrete");
                t.s(last, y, i, "orange_concrete");
            }
        }
        // two wall stairs up to the gallery: NE along the north wall (ascending east), SW along the south wall (ascending west)
        for (int k = 0; k <= 7; k++)
            for (int z : new int[]{1, 2}) {
                int x = c + 7 + k, xs = n - 1 - x, zs = n - 1 - z;
                for (int y = W; y < W + k; y++) { t.s(x, y, z, "light_gray_concrete"); t.s(xs, y, zs, "light_gray_concrete"); }
                stair(t, x, W + k, z, "east", "smooth_quartz");
                stair(t, xs, W + k, zs, "west", "smooth_quartz");
                if (k < 7) { t.sf(x, gy, z, "air"); t.sf(xs, gy, zs, "air"); }       // headroom through the gallery floor
            }
        // 12 white columns on the floor just outside the rim (not where a blade lands), up to the roof
        for (int a = 0; a < 12; a++) {
            double ang = Math.toRadians(15 + 30 * a);
            double cr = n / 2.0 - 3.5;                       // owner 2026-12-15: 19 at the old 45-wide core, scales with CS
            int x = c + (int) Math.round(cr * Math.cos(ang)), z = c + (int) Math.round(cr * Math.sin(ang));
            if (!ledge[x][z] || bladeEnd(x, z, c)) continue;
            for (int y = W; y < top; y++)
                t.s(x, y, z, y == gy || y == gy + 1 ? "light_gray_concrete" : y == top - 1 ? "gray_concrete" : "white_concrete");
        }
        // ceiling: dark, the lamp grid of the shell stays; a light-grey girder X under it
        for (int x = 1; x <= last; x++)
            for (int z = 1; z <= last; z++)
                if (!g.get(t.wx(x, z), top, t.wz(x, z)).equals("minecraft:sea_lantern")) t.sf(x, top, z, "gray_concrete");
        for (int i = 1; i <= last; i++) { t.sf(i, top - 1, i, "light_gray_concrete"); t.sf(i, top - 1, n - 1 - i, "light_gray_concrete"); }
    }

    /** Stair facing that ascends away from the centre (towards the floor round the pit). */
    private static String outward(int dx, int dz) {
        if (Math.abs(dx) >= Math.abs(dz)) return dx > 0 ? "east" : "west";
        return dz > 0 ? "south" : "north";
    }

    /** True near the outer end of a fan blade (a column there would stand in the blade's exit). */
    private static boolean bladeEnd(int x, int z, int c) {
        for (int k = 0; k < 4; k++) {
            int u, v;
            switch (k) {
                case 0 -> { v = x - c; u = c - z; }
                case 1 -> { u = x - c; v = z - c; }
                case 2 -> { v = c - x; u = z - c; }
                default -> { u = c - x; v = c - z; }
            }
            if (u > 0 && v >= -9 && v <= 1) return true;
        }
        return false;
    }

    /** Floor: everything outside the round pit (radius 17.5) and a 3-block band along the walls, plus a 9-wide landing 7 deep at each door. */
    private static boolean coreLedge(int x, int z, int c, int n) {
        int d = Math.min(Math.min(x, z), Math.min(n - 1 - x, n - 1 - z));
        if (d <= 3) return true;
        int dx = x - c, dz = z - c;
        double rr = (n - 10) / 2.0;                           // owner 2026-12-15: pit radius scales with the core (17.5 at 45, 12.5 at 35)
        if (dx * dx + dz * dz >= rr * rr) return true;
        boolean midX = x >= c - 4 && x <= c + 4, midZ = z >= c - 4 && z <= c + 4;
        return midX && (z <= 7 || z >= n - 8) || midZ && (x <= 7 || x >= n - 8);
    }

    private static boolean near(boolean[][] ledge, int x, int z) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (ledge[x + dx][z + dz]) return true;
        return false;
    }

    private static boolean nearDist1(int[][] dist, int x, int z) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (dist[x + dx][z + dz] == 1) return true;
        return false;
    }

    /** Blade k (0 north, 1 east, 2 south, 3 west) cell at distance u from the centre, v across (pinwheel offset). */
    private static int[] blade(int k, int u, int v, int c) {
        return switch (k) {
            case 0 -> new int[]{c + v, c - u};
            case 1 -> new int[]{c + u, c + v};
            case 2 -> new int[]{c - v, c + u};
            default -> new int[]{c - u, c - v};
        };
    }

    // ================================================================== plus arms (4)

    /**
     * Reactor Wing (plus arm), rebuilt 2026-12-15 against previews/rebuild_refs/arm (MCC 27/28 frames lab_mcc28a/072-078,
     * lab_mcc28c/041-045, 013345): drawn on the whole hall ({@code new T(rm, true)}, 45 x 33 or 33 x 45), in hall
     * coordinates a (along, 0..44) and b (across, 0..32); doors in the middle of all four sides.
     * <ul>
     * <li>+5 galleries along both long walls, their fronts a glass-fronted lab bench row (light-blue glass over white
     *     counters), a lime tank strip on the rail (board 2, 5, 6, 8);</li>
     * <li>dark stair runs up to each gallery (board 5, 6), a bridge across the middle from gallery to gallery;</li>
     * <li>lab bench islands and cyan coolant conduits in the four quarters, oak crates.</li>
     * </ul>
     * Kept clear: the 5-wide path along the hall and the one across it under the bridge.
     */
    static void arm(Md15LabGen g, Md15LabGen.T t) {
        boolean along = t.nx >= t.nz;                         // a runs along x when the hall is 45 wide
        int L = Math.max(t.nx, t.nz), D = Math.min(t.nx, t.nz), ca = L / 2, cb = D / 2, deck = W + 4;
        Hall h = new Hall(t, along);
        for (int side = 0; side < 2; side++) {
            final int sd = side;
            java.util.function.IntUnaryOperator B = b -> sd == 0 ? b : D - 1 - b;
            // ---- gallery b 2..5 along the long wall, deck forced over the door lane
            for (int a = 1; a <= L - 2; a++)
                for (int b = 2; b <= 5; b++) {
                    h.sf(a, deck, B.applyAsInt(b), b == 2 ? "light_gray_concrete" : "smooth_quartz");
                    if (b != 5) continue;
                    h.s(a, W, B.applyAsInt(b), "white_concrete");
                    h.s(a, W + 1, B.applyAsInt(b), "smooth_quartz_slab[type=bottom]");
                    h.s(a, W + 2, B.applyAsInt(b), "light_blue_stained_glass");
                    h.s(a, W + 3, B.applyAsInt(b), a % 4 == 0 ? "light_gray_concrete" : "light_blue_stained_glass");
                    boolean landing = a <= 4 || a >= L - 5;
                    if (landing) continue;
                    if (a % 4 == 2) {
                        h.sf(a, deck + 1, B.applyAsInt(b), "gray_concrete");
                        h.sf(a, deck + 2, B.applyAsInt(b), "lime_stained_glass");
                        h.sf(a, deck + 3, B.applyAsInt(b), "polished_blackstone");
                    } else h.sf(a, deck + 1, B.applyAsInt(b), "iron_bars");
                }
            // ---- dark stairs at both ends, climbing towards the wall
            for (int sa : new int[]{2, L - 4})
                for (int k = 0; k < 5; k++) {
                    int b = 10 - k;
                    for (int a = sa; a <= sa + 1; a++) {
                        for (int y = W; y < W + k; y++) h.s(a, y, B.applyAsInt(b), "polished_blackstone");
                        h.stair(a, W + k, B.applyAsInt(b), sd == 0 ? -1 : 1, "polished_blackstone");
                    }
                }
            // ---- quarters: lab bench island (b 8..9) and a coolant conduit (b 11..12) either side of the cross
            for (int q = 0; q < 2; q++) {
                int a1 = q == 0 ? 6 : ca + 4, a2 = q == 0 ? ca - 4 : L - 7;
                for (int a = a1; a <= a2; a++) {
                    int b1 = B.applyAsInt(8), b2 = B.applyAsInt(9);
                    h.s(a, W, b1, "white_concrete"); h.s(a, W + 1, b1, "smooth_quartz_slab[type=bottom]");
                    h.s(a, W, b2, "white_concrete"); h.s(a, W + 1, b2, "white_concrete");
                    h.s(a, W + 2, b2, a % 3 == 0 ? "brewing_stand" : "light_blue_stained_glass");
                    for (int b = 11; b <= 12; b++)
                        for (int y = W; y <= W + 2; y++) {
                            boolean mid = y == W + 1;
                            h.s(a, y, B.applyAsInt(b), mid ? (a % 3 == 0 ? "sea_lantern" : "light_blue_stained_glass") : y == W + 2 ? "light_gray_concrete" : "cyan_terracotta");
                        }
                }
                h.crate(q == 0 ? a1 + 3 : a2 - 3, W, B.applyAsInt(10));
            }
            h.crate(5, W + 5, B.applyAsInt(3)); h.crate(L - 6, W + 5, B.applyAsInt(3));
            // audit 2 (arm 4, 5): a dark navy floor band along the long wall under the gallery, ragged at its edge
            for (int a = 1; a <= L - 2; a++)
                for (int b = 2; b <= 6 + (Md15LabGen.hash(a, sd, 3) % 3 == 0 ? 1 : 0); b++) h.s(a, F, B.applyAsInt(b), "blue_terracotta");
            // oak crates on the gallery deck (arm 1, 7)
            for (int a : new int[]{ca - 9, ca + 7}) {
                int b1 = Math.min(B.applyAsInt(2), B.applyAsInt(3));
                deckCrate(t, along ? a : b1, W + 5, along ? b1 : a, a < ca ? 2 : 1);
            }
        }
        // ---- bridge across the middle from gallery to gallery (4 clear below)
        for (int a = ca - 2; a <= ca + 2; a++)
            for (int b = 6; b <= D - 7; b++) {
                boolean edge = Math.abs(a - ca) == 2;
                h.sf(a, deck, b, edge ? "light_gray_concrete" : "smooth_quartz");
                if (edge) h.sf(a, deck + 1, b, "iron_bars");
            }
        h.crate(ca, W + 5, cb);
        // oak crates at the ends of the hall, clear of the end door lanes
        h.woodCrate(7, cb - 5, 2); h.woodCrate(L - 9, cb + 4, 2);
    }

    /** Hall-coordinate writer for {@link #arm}: a along the hall, b across it, on an unrotated whole-room T. */
    static final class Hall {
        final Md15LabGen.T t; final boolean along;
        Hall(Md15LabGen.T t, boolean along) { this.t = t; this.along = along; }
        int x(int a, int b) { return along ? a : b; }
        int z(int a, int b) { return along ? b : a; }
        void s(int a, int y, int b, String st) { t.s(x(a, b), y, z(a, b), st); }
        void sf(int a, int y, int b, String st) { t.sf(x(a, b), y, z(a, b), st); }
        void crate(int a, int y, int b) { t.crate(x(a, b), y, z(a, b)); }
        void woodCrate(int a, int b, int hgt) { Md15LabRooms.woodCrate(t, x(a, b), z(a, b), hgt); }
        /** A stair climbing towards b - 1 (db = -1) or b + 1 (db = 1). */
        void stair(int a, int y, int b, int db, String mat) {
            String f = along ? (db < 0 ? "north" : "south") : (db < 0 ? "west" : "east");
            Md15LabRooms.stair(t, x(a, b), y, z(a, b), f, mat);
        }
    }

    // ================================================================== ring rooms (12, 6 templates)

    /**
     * Chemistry lab, rebuilt 2026-12-15 against previews/rebuild_refs/ring_chem (MCC 28 frames lab_mcc28b/006-009,
     * lab_mcc28a/042-047): full room size ({@code t.m} = 33, interior 1..31), template north = the doorless outer wall.
     * <ul>
     * <li>a white gallery at +5 (deck at WALK+4) along the north wall with arms down both side walls, quartz columns, iron
     *     railings, two quartz stair runs (board 1, 2);</li>
     * <li>fume hoods under the gallery, a lime tank row on it;</li>
     * <li>a blue reactor block in the middle on a hazard-striped apron with a teal copper chimney 10 high (board 1, 2, 4);</li>
     * <li>a long lab bench, a white office with 2x2 window grids (board 3, 5) and a red-brick lab (board 4, 6, 7) in the
     *     south corners, each with a 3-wide doorway;</li>
     * <li>big oak crates; coin crate spots on the floor, on the gallery and in both sub-rooms.</li>
     * </ul>
     * Kept clear: the cross from every door to the reactor apron (door lanes are skipped by {@code t.s} anyway).
     */
    static void chem(Md15LabGen g, Md15LabGen.T t) {
        int n = t.m, c = n / 2, last = n - 2;          // 33: c 16, last 31
        int deck = W + 4, arm = 11;                      // gallery deck height and how far its side arms reach south
        // ---- gallery: north band z 1..4, side arms x 1..4 / last-3..last down to z = arm; columns hold its front edge
        for (int x = 1; x <= last; x++)
            for (int z = 1; z <= arm; z++) {
                boolean north = z <= 4, side = x <= 4 || x >= last - 3;
                if (!north && !side) continue;
                t.sf(x, deck, z, z == 1 || x == 1 || x == last ? "light_gray_concrete" : "smooth_quartz");
                boolean front = (north && z == 4 && x > 4 && x < last - 3) || (!north && (x == 4 || x == last - 3)) || (z == arm && side);
                if (front) t.sf(x, deck + 1, z, "iron_bars");
            }
        for (int x : new int[]{5, 11, c - 1, c + 1, n - 12, n - 6}) for (int y = W; y < deck; y++) t.s(x, y, 4, "smooth_quartz");
        for (int z : new int[]{7, arm}) for (int y = W; y < deck; y++) { t.s(4, y, z, "smooth_quartz"); t.s(last - 3, y, z, "smooth_quartz"); }
        // two stair runs up to the gallery front (open the railing where they land)
        for (int sx : new int[]{7, n - 9})
            for (int k = 0; k < 5; k++) {
                int z = 9 - k;                            // z 9 (floor step) .. z 5 (top step, level with the deck)
                for (int x = sx; x <= sx + 1; x++) {
                    for (int y = W; y < W + k; y++) t.s(x, y, z, "smooth_quartz");
                    stair(t, x, W + k, z, "north", "quartz");
                    if (k == 4) t.sf(x, deck + 1, 4, "air");
                }
            }
        // fume hoods under the gallery (north wall), a walkway behind the columns
        for (int x = 2; x <= last - 1; x++) {
            t.s(x, W, 1, "white_concrete");
            t.s(x, W + 1, 1, x % 3 == 0 ? "brewing_stand" : x % 3 == 1 ? "cauldron" : "smooth_quartz_slab[type=bottom]");
            t.s(x, W, 2, "white_concrete");
            t.s(x, W + 1, 2, "light_blue_stained_glass");
            t.s(x, W + 2, 2, "light_blue_stained_glass");
            t.s(x, W + 3, 1, "light_gray_concrete");
            t.s(x, W + 3, 2, "light_gray_concrete");
        }
        // lime tank row on the gallery, against the north wall
        for (int x = 3; x <= last - 2; x += 2) {
            t.sf(x, deck + 1, 1, "gray_concrete");
            t.sf(x, deck + 2, 1, "lime_concrete");
            t.sf(x, deck + 3, 1, "lime_stained_glass");
            t.sf(x, deck + 4, 1, "lime_stained_glass");
            t.sf(x, deck + 5, 1, "polished_blackstone");
        }
        // ---- the reactor: hazard apron 9x9, white base 5x5, blue body, glass tank, teal copper chimney (10 high)
        for (int x = c - 4; x <= c + 4; x++)
            for (int z = c - 4; z <= c + 4; z++)
                if (Math.max(Math.abs(x - c), Math.abs(z - c)) == 4) t.s(x, F, z, ((x + z) / 2 & 1) == 0 ? "yellow_concrete" : "black_concrete");
        for (int x = c - 2; x <= c + 2; x++)
            for (int z = c - 2; z <= c + 2; z++) {
                boolean rim = Math.max(Math.abs(x - c), Math.abs(z - c)) == 2;
                t.s(x, W, z, rim ? "white_concrete" : "light_gray_concrete");
                if (rim) continue;
                boolean mid = x == c && z == c;
                t.s(x, W + 1, z, "blue_concrete");
                t.s(x, W + 2, z, mid ? "sea_lantern" : "blue_concrete");
                t.s(x, W + 3, z, mid ? "sea_lantern" : "light_blue_stained_glass");
                t.s(x, W + 4, z, mid ? "sea_lantern" : "light_blue_stained_glass");
                t.s(x, W + 5, z, "gray_concrete");
            }
        // audit 2 (ring_chem 2): a 3x3 teal column from the reactor to the ceiling, not a 1-wide chimney; copper bands
        // with cyan glass windows, a light ring every 4
        for (int y = W + 6; y < Md15LabGen.ROOF; y++)
            for (int x = c - 1; x <= c + 1; x++)
                for (int z = c - 1; z <= c + 1; z++) {
                    boolean mid = x == c && z == c, ring = (y - W) % 4 == 2;
                    t.sf(x, y, z, mid ? "sea_lantern" : ring ? "light_gray_concrete"
                            : (x == c || z == c) && (y - W) % 4 != 0 ? "cyan_stained_glass" : "waxed_oxidized_cut_copper");
                }
        // orange L-beams across the four upper corners (ring_chem 2, 3, 9), 2 high, under the niche storey's top
        for (int cx2 : new int[]{0, 1})
            for (int cz2 : new int[]{0, 1})
                for (int k = 1; k <= 9; k++)
                    for (int y = W + 11; y <= W + 12; y++) {
                        int bx = cx2 == 0 ? 9 : n - 10, bz = cz2 == 0 ? 9 : n - 10;
                        t.sf(cx2 == 0 ? k : n - 1 - k, y, bz, "orange_concrete");
                        t.sf(bx, y, cz2 == 0 ? k : n - 1 - k, "orange_concrete");
                    }
        // ---- the long lab bench between the stairs, in front of the gallery
        int b1 = 11, b2 = n - 12;
        if (t.area(b1, 6, b2, 7)) {
            bench(t, b1, 6, b2, 7);
            // owner 2026-12-18 ("brewing stand floating"): on a slab top they hovered half a block; full quartz under them
            for (int x = b1 + 1; x < b2; x += 3) {
                t.s(x, W + 1, 6, "smooth_quartz"); t.s(x, W + 2, 6, "brewing_stand");
                t.s(x + 1, W + 1, 7, "smooth_quartz"); t.s(x + 1, W + 2, 7, "flower_pot");
            }
        }
        // ---- south corners: a white office (west) and a red-brick lab (east), 10x11, 3-wide doorway in the north face
        subRoom(t, 2, c + 5, c - 5, last, false);
        subRoom(t, c + 5, c + 5, last - 1, last, true);
        // ---- chemical drums beside each stair, shelves along the side walls between the door lanes and the sub-rooms
        for (int x : new int[]{9, 10, n - 11, n - 10})
            for (int z = 5; z <= 8; z++) { t.s(x, W, z, "barrel[facing=up]"); if (z <= 6) t.s(x, W + 1, z, "barrel[facing=up]"); }
        for (int x : new int[]{1, 2, last - 1, last})
            for (int z = c + 4; z <= c + 4; z++) for (int y = W; y <= W + 2; y++) t.s(x, y, z, y == W + 1 ? "barrel[facing=up]" : "spruce_slab[type=top]");
        // ---- big oak crates
        woodCrate(t, 2, 8, 1);
        woodCrate(t, last - 2, 8, 1);
        woodCrate(t, 8, c + 3, 2);
        woodCrate(t, n - 10, c + 3, 3);
        // ---- coin crate spots: floor, gallery (deck top = W+5), inside both sub-rooms
        t.crate(c - 4, W, 10); t.crate(c + 4, W, 10); t.crate(c, W, c + 6); t.crate(6, W, c - 4); t.crate(n - 7, W, c - 4);
        t.crate(c - 3, W, c + 6); t.crate(c + 3, W, c + 6);
        t.crate(3, W + 5, 3); t.crate(last - 2, W + 5, 3); t.crate(c, W + 5, 3); t.crate(2, W + 5, 9); t.crate(last - 1, W + 5, 9);
        t.crate(6, W, n - 5); t.crate(n - 7, W, n - 5);
    }

    /**
     * A 9x9 lab sub-room (x1..x2, z1..z2): walls 5 high with a 3-wide doorway in the middle of its north face, a flat roof
     * at WALK+5. White with 2x2 glass windows (office, ring_chem 3/5) or red brick with darker pilasters (ring_chem 4/6/7).
     */
    static void subRoom(Md15LabGen.T t, int x1, int z1, int x2, int z2, boolean brick) {
        if (!t.area(x1, z1, x2, z2)) return;
        int mx = (x1 + x2) / 2;
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++) {
                boolean edge = x == x1 || x == x2 || z == z1 || z == z2;
                t.s(x, W + 5, z, edge ? (brick ? "red_terracotta" : "smooth_quartz") : (brick ? "gray_concrete" : "light_gray_concrete"));
                if (!edge) continue;
                boolean door = z == z1 && Math.abs(x - mx) <= 1;
                for (int y = W; y < W + 5; y++) {
                    if (door && y <= W + 2) continue;
                    int along = (z == z1 || z == z2) ? x - x1 : z - z1;
                    String st;
                    if (brick) st = along % 3 == 0 || y == W + 4 ? "red_terracotta" : "red_concrete";
                    else {
                        boolean corner = (x == x1 || x == x2) && (z == z1 || z == z2);
                        boolean win = !corner && (y == W + 1 || y == W + 2) && along % 3 != 0;
                        st = win ? "glass" : y == W ? "light_gray_concrete" : "white_concrete";
                    }
                    t.s(x, y, z, st);
                }
            }
        // inside: a bench along the back wall and a tank (office) or two oak crates (brick lab)
        if (brick) { woodCrate(t, x1 + 1, z2 - 2, 2); tank(t, x2 - 1, z2 - 1, "lime_concrete", "lime_stained_glass"); tank(t, x2 - 2, z2 - 1, "lime_concrete", "lime_stained_glass"); }
        else { bench(t, x1 + 1, z2 - 1, x2 - 1, z2 - 1); tank(t, x1 + 1, z1 + 2, "light_blue_concrete", "light_blue_stained_glass"); }
        hazardFloor(t, mx - 2, z1 - 1, mx + 2, z1 - 1);
    }

    /** Server room: rack rows in the four corners, a central console ring round a hologram column. */
    /**
     * Server room, rebuilt 2026-12-15 against previews/rebuild_refs/ring_server (MCC 28 frames lab_mcc28c/047-070):
     * full room size ({@code t.m} = 33), template north = the doorless outer wall.
     * <ul>
     * <li>four long white server benches 3 high with a yellow band, blue glass panel tops in grey frames and black server
     *     towers on their ends (board 1-4, 6-8); dark stairs up onto each;</li>
     * <li>a white gallery at +5 along the north wall with purple-faced arms down both side walls and a lime light strip
     *     on the far wall, reached by a wide dark central stair (board 2-4);</li>
     * <li>orange square pipes along the side walls (board 2-4), a console ring round a hologram column in the middle,
     *     rack rows along the south wall.</li>
     * </ul>
     * Kept clear: the cross from every door to the console (door lanes are skipped by {@code t.s} anyway).
     */
    static void server(Md15LabGen g, Md15LabGen.T t) {
        int n = t.m, c = n / 2, last = n - 2;          // 33: c 16, last 31
        int deck = W + 4, arm = 12;
        // ---- gallery: north band z 1..4, purple-faced arms x 1..4 / last-3..last down to z = arm
        for (int x = 1; x <= last; x++)
            for (int z = 1; z <= arm; z++) {
                boolean north = z <= 4, westArm = x <= 4, eastArm = x >= last - 3;
                if (!north && !westArm && !eastArm) continue;
                t.sf(x, deck, z, z == 1 || x == 1 || x == last ? "light_gray_concrete" : "smooth_quartz");
                boolean face = (north && z == 4 && !westArm && !eastArm) || (!north && (x == 4 || x == last - 3)) || (z == arm && (westArm || eastArm));
                if (!face) continue;
                for (int y = W; y < deck; y++) {
                    boolean win = (y == W + 1 || y == W + 2) && (x + z) % 3 == 0;
                    t.s(x, y, z, y == W ? "gray_concrete" : win ? "light_blue_stained_glass" : "purple_concrete");
                }
                if (!(north && x >= c - 1 && x <= c + 1)) t.sf(x, deck + 1, z, "iron_bars");
            }
        for (int x = 2; x <= last - 1; x++) t.sf(x, deck + 2, 1, x % 2 == 0 ? "verdant_froglight" : "lime_stained_glass");
        // wide dark stair from the floor up to the middle of the gallery front
        for (int k = 0; k < 5; k++) {
            int z = 9 - k;
            for (int x = c - 1; x <= c + 1; x++) {
                for (int y = W; y < W + k; y++) t.s(x, y, z, "polished_deepslate");
                stair(t, x, W + k, z, "north", "polished_deepslate");
            }
        }
        // ---- server benches: x 8..13 / n-14..n-9, z 7..11 / n-12..n-8
        for (int[] b : new int[][]{{8, 7}, {n - 14, 7}, {8, n - 12}, {n - 14, n - 12}}) {
            int x1 = b[0], x2 = b[0] + 5, z1 = b[1], z2 = b[1] + 4;
            boolean west = x1 < c;
            for (int x = x1; x <= x2; x++)
                for (int z = z1; z <= z2; z++) {
                    boolean edge = x == x1 || x == x2 || z == z1 || z == z2;
                    t.s(x, W, z, "light_gray_concrete");
                    t.s(x, W + 1, z, edge ? "yellow_concrete" : "white_concrete");
                    t.s(x, W + 2, z, edge ? "white_concrete" : (x - x1) % 3 == 0 ? "gray_concrete" : "blue_stained_glass");
                }
            // black server towers on both ends (4 high on the bench)
            for (int tx : new int[]{x1 + 1, x2 - 1})
                for (int y = W + 3; y <= W + 6; y++) {
                    t.s(tx, y, z1 + 1, y == W + 6 ? "gray_concrete" : "black_concrete");
                    t.s(tx, y, z2 - 1, y == W + 6 ? "gray_concrete" : y == W + 4 ? "light_blue_stained_glass" : "black_concrete");
                }
            // two-step dark stair onto the outer end
            int sx = west ? x1 - 1 : x2 + 1, ox = west ? x1 - 2 : x2 + 2;
            String up = west ? "east" : "west";
            for (int z = z1 + 2; z <= z1 + 2; z++) {
                t.s(sx, W, z, "polished_deepslate");
                stair(t, sx, W + 1, z, up, "polished_deepslate");
                stair(t, ox, W, z, up, "polished_deepslate");
            }
        }
        // ---- console ring round a hologram column in the middle
        for (int x = c - 2; x <= c + 2; x++)
            for (int z = c - 2; z <= c + 2; z++) {
                int r = Math.max(Math.abs(x - c), Math.abs(z - c));
                if (r == 2 && x != c && z != c) { t.s(x, W, z, "light_gray_concrete"); t.s(x, W + 1, z, "daylight_detector"); }
                else if (r == 1) t.s(x, F, z, "black_concrete");
            }
        // audit 2 (ring_server 2-4): a 3x3 black server tower with lit blue panels instead of the hologram column (no frame
        // shows one), stepped: 7 high in the middle, 5 at the sides, 3 at the corners
        for (int x = c - 1; x <= c + 1; x++)
            for (int z = c - 1; z <= c + 1; z++) {
                int hgt = x == c && z == c ? 7 : x == c || z == c ? 5 : 3;
                for (int y = W; y < W + hgt; y++)
                    t.s(x, y, z, y == W + hgt - 1 ? "gray_concrete" : (y - W) % 2 == 1 && (x == c || z == c) ? "light_blue_stained_glass" : "black_concrete");
            }
        // ---- rack rows along the south wall
        rack(t, 2, 12, last - 1); rack(t, n - 13, last - 1, last - 1);
        rack(t, 2, 12, last - 4); rack(t, n - 13, last - 1, last - 4);
        // ---- orange square pipes along the side walls, with drops to the floor
        pipeZ(t, 2, last - 1, W + 8, 1, "orange_concrete");
        pipeZ(t, 2, last - 1, W + 8, last, "orange_concrete");
        for (int z : new int[]{arm + 10, last - 2})
            for (int y = W; y < W + 8; y++) { t.s(1, y, z, "orange_concrete"); t.s(last, y, z, "orange_concrete"); }
        // ---- oak crates for cover between the benches and the walls
        woodCrate(t, 5, c + 5, 2);
        woodCrate(t, last - 5, c + 5, 2);
        woodCrate(t, c - 5, 13, 1);
        woodCrate(t, c + 4, c + 3, 1);
        woodCrate(t, 2, last - 7, 2);
        woodCrate(t, last - 2, last - 7, 2);
        // ---- coin crate spots: floor, bench tops, gallery
        t.crate(c - 4, W, c - 4); t.crate(c + 4, W, c - 3); t.crate(c - 4, W, c + 4); t.crate(c + 6, W, c + 3);
        t.crate(10, W, last - 5); t.crate(n - 11, W, last - 5);
        t.crate(10, W + 3, 9); t.crate(n - 11, W + 3, 9); t.crate(10, W + 3, n - 10); t.crate(n - 11, W + 3, n - 10);
        t.crate(3, W + 5, 3); t.crate(last - 2, W + 5, 3); t.crate(c - 5, W + 5, 2); t.crate(2, W + 5, 10); t.crate(last - 1, W + 5, 10);
    }

    /**
     * Tank Hall, rebuilt 2026-12-15 against previews/rebuild_refs/ring_tank (MCC 28/31 frames lab_mcc28b/053-056,
     * lab_mcc31b/001-004, 015526, 015756): drawn on the whole room ({@code new T(rm, true)}, 33 x 33 or 45 x 33), doors on all sides.
     * <ul>
     * <li>a lime pool in the middle with a quartz rim and iron railings on its long sides, a walkway round it (board 2, 3);</li>
     * <li>a cyan pipe arching over the pool (board 3);</li>
     * <li>dark-green machines with grey caps either side of the north door path (board 2, 5, 6);</li>
     * <li>a white gallery at +5 along the north wall with railings, two stair runs (board 4);</li>
     * <li>2x2 lime tank columns either side of the south door path (board 7-9) and two raised catwalk platforms in the
     *     south corners; oak crates.</li>
     * </ul>
     * Kept clear: a 5-wide path from the north and south doors to the pool walkway, and the walkway itself.
     */
    static void tank(Md15LabGen g, Md15LabGen.T t) {
        int w = t.nx, d = t.nz, cx = w / 2, cz = d / 2;      // 33 x 33: cx 16 / 45 x 33: cx 22
        int deck = W + 4, hx = (w - 5) / 4, hz = 5;           // pool half-length 7 (33) / 10 (45), half-depth 5
        // ---- lime pool: rim at WALK, lime glass surface over lime concrete
        for (int x = cx - hx; x <= cx + hx; x++)
            for (int z = cz - hz; z <= cz + hz; z++) {
                boolean rimX = x == cx - hx || x == cx + hx, rimZ = z == cz - hz || z == cz + hz;
                if (rimX || rimZ) {
                    t.s(x, W, z, "smooth_quartz");
                    t.s(x, W + 1, z, rimZ && !rimX ? "iron_bars" : "smooth_quartz_slab[type=bottom]");
                } else {
                    t.s(x, F, z, "lime_concrete");
                    t.s(x, W, z, "lime_stained_glass");
                }
            }
        // cyan pipe arching over the pool, legs on the walkway
        for (int px : new int[]{cx - hx + 3, cx + hx - 3}) {
            for (int y = W; y <= W + 4; y++) { t.s(px, y, cz - hz - 1, "cyan_concrete"); t.s(px, y, cz + hz + 1, "cyan_concrete"); }
            for (int z = cz - hz - 1; z <= cz + hz + 1; z++) t.s(px, W + 5, z, z == cz ? "light_blue_stained_glass" : "cyan_concrete");
        }
        // ---- gallery at +5 along the north wall (z 2..4), deck over the door lane too
        for (int x = 1; x <= w - 2; x++)
            for (int z = 2; z <= 4; z++) {
                t.sf(x, deck, z, z == 2 ? "light_gray_concrete" : "smooth_quartz");
                if (z == 4) {
                    t.sf(x, deck + 1, z, "iron_bars");
                    t.sf(x, deck - 1, z, "white_concrete");
                }
            }
        for (int sx : new int[]{8, w - 10})
            for (int k = 0; k < 5; k++) {
                int z = 9 - k;
                for (int x = sx; x <= sx + 1; x++) {
                    for (int y = W; y < W + k; y++) t.s(x, y, z, "smooth_quartz");
                    stair(t, x, W + k, z, "north", "quartz");
                    if (k == 4) t.sf(x, deck + 1, 4, "air");
                }
            }
        // ---- dark-green machines either side of the north door path
        for (int mx : new int[]{cx - 6, cx + 4}) machine(t, mx, 5, mx + 2, 8, 3);   // clear of the 7-wide north door lane
        if (w > 40) { machine(t, 12, cz - 9, 15, cz - 6, 4); machine(t, w - 16, cz - 9, w - 13, cz - 6, 4); }
        // ---- south: lime tank columns by the door path, catwalk platforms in the corners
        for (int tx : new int[]{cx - 4, cx + 3}) for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) bigTank(t, tx + dx, cz + hz + 2 + dz);
        int pz1 = d - 8, pz2 = d - 3;
        for (int x : new int[]{cx - 5, cx - 4, cx + 4, cx + 5}) for (int z = pz1 + 1; z <= pz2; z++) bigTank(t, x, z);   // tank rows between the catwalks and the door path
        for (int[] p : new int[][]{{2, cx - 6}, {cx + 6, w - 3}}) {
            if (!t.area(p[0], pz1, p[1], pz2)) continue;
            platform(t, p[0], pz1, p[1], pz2, 3, "gray_concrete", "polished_andesite");
            for (int x = p[0]; x <= p[1]; x++) t.s(x, W + 3, pz1, "light_gray_stained_glass");
            int sx = (p[0] + p[1]) / 2;       // two-step stair up the north face
            t.s(sx, W + 3, pz1, "air"); t.s(sx + 1, W + 3, pz1, "air");
            for (int x = sx; x <= sx + 1; x++) {
                t.s(x, W, pz1 - 1, "gray_concrete");
                stair(t, x, W + 1, pz1 - 1, "south", "polished_andesite");
                stair(t, x, W, pz1 - 2, "south", "polished_andesite");
            }
        }
        // ---- machines along the side walls north of the door lanes, oak crates
        machine(t, 2, 6, 4, 10, 2);
        machine(t, w - 5, 6, w - 3, 10, 2);
        machine(t, 2, cz - 2, 4, cz + 2, 3);          // only where that side has no centre door
        machine(t, w - 5, cz - 2, w - 3, cz + 2, 3);
        woodCrate(t, cx - hx - 4, cz + hz + 2, 2);
        woodCrate(t, cx + hx + 3, cz + hz + 2, 2);
        woodCrate(t, cx - hx - 4, cz - hz - 3, 1);
        woodCrate(t, cx + hx + 3, cz - hz - 3, 1);
        // ---- coin crate spots: floor, gallery, catwalks
        t.crate(cx - 2, W, cz - hz - 2); t.crate(cx + 2, W, cz - hz - 2); t.crate(cx - hx - 2, W, cz); t.crate(cx + hx + 2, W, cz);
        t.crate(cx - 3, W, d - 4); t.crate(cx + 3, W, d - 4);
        t.crate(3, W + 5, 3); t.crate(w - 4, W + 5, 3); t.crate(cx, W + 5, 3);
        t.crate(4, W + 3, d - 5); t.crate(w - 5, W + 3, d - 5);
    }

    /** A dark-green machine block (green concrete, grey cap, a lever panel), h high. */
    static void machine(Md15LabGen.T t, int x1, int z1, int x2, int z2, int h) {
        if (!t.area(x1, z1, x2, z2)) return;
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++)
                for (int y = 0; y < h; y++) {
                    boolean edge = x == x1 || x == x2 || z == z1 || z == z2;
                    t.s(x, W + y, z, y == h - 1 ? "gray_concrete" : edge && y == 1 && (x + z) % 2 == 0 ? "green_terracotta" : "green_concrete");
                }
    }

    /** One cell of a 2x2 lime tank column: grey base, lime glass 5 high, black cap. */
    static void bigTank(Md15LabGen.T t, int x, int z) {
        if (!t.free(x, z)) return;
        t.s(x, W, z, "gray_concrete");
        for (int y = W + 1; y <= W + 5; y++) t.s(x, y, z, y == W + 1 ? "lime_concrete" : "lime_stained_glass");
        t.s(x, W + 6, z, "polished_blackstone");
    }

    /** Floor spots that top up a room whose props or crate spots were cut by doorways. */
    static final int[][] FALLBACK = {{11, 11}, {17, 17}, {11, 17}, {17, 11}, {7, 14}, {21, 14}, {14, 7}, {14, 21},
            {8, 8}, {20, 20}, {8, 20}, {20, 8}, {4, 4}, {24, 24}, {4, 24}, {24, 4}};

    /**
     * Storage Bay, rebuilt 2026-12-15 against previews/rebuild_refs/ring_store (MCC 26/28/31 frames lab_mcc28a/048-050,
     * lab_mcc31a/012-021, 015532-015547, 013442): drawn on the whole room ({@code new T(rm, true)}, 33 x 33 or 45 x 33),
     * doors on all sides.
     * <ul>
     * <li>an oak mezzanine at +5 in each corner on log posts, with a white office front (2x2 window grids), oak crate stacks
     *     and teal wall panels under it, spruce railings and an oak stair (board 2-5);</li>
     * <li>lime tanks along the wall on the north mezzanines (board 10);</li>
     * <li>barrel shelves along the north and south walls, a yellow pillar on a low oak island at the crossing (board 7).</li>
     * </ul>
     * Kept clear: a 5-wide cross from the doors to the middle (only the 3x3 island sits in it); door lanes are skipped by
     * {@code t.s}, the mezzanine decks pass over them (forced, 2 above the door tops).
     */
    static void store(Md15LabGen g, Md15LabGen.T t) {
        int w = t.nx, d = t.nz, cx = w / 2, cz = d / 2;
        int deck = W + 4, ex = cx - 6, ez = cz - 5;           // corner mezzanine x 2..ex, z 2..ez (33: 10 / 11)
        for (int corner = 0; corner < 4; corner++) {
            boolean mx = (corner & 1) != 0, mz = (corner & 2) != 0;
            java.util.function.IntUnaryOperator X = x -> mx ? w - 1 - x : x, Z = z -> mz ? d - 1 - z : z;
            // deck (forced over door lanes), posts, railings
            // owner 2026-12-18 ("u can't leave"): the deck reaches the walls (it stopped 1 short, and players fell through
            // that slot into the closed room under it); the wall row skips door lanes and the girders standing there
            for (int k = 1; k <= Math.max(ex, ez); k++)
                for (int[] q : new int[][]{{k, 1}, {1, k}})
                    if (q[0] <= ex && q[1] <= ez && t.free(X.applyAsInt(q[0]), Z.applyAsInt(q[1])) && t.empty(X.applyAsInt(q[0]), deck, Z.applyAsInt(q[1])))
                        t.s(X.applyAsInt(q[0]), deck, Z.applyAsInt(q[1]), "spruce_planks");
            for (int x = 2; x <= ex; x++)
                for (int z = 2; z <= ez; z++) {
                    boolean edge = x == ex || z == ez;
                    t.sf(X.applyAsInt(x), deck, Z.applyAsInt(z), edge || x % 4 == 0 ? "spruce_planks" : "oak_planks");   // audit 2: plank seams (ring_store 4)
                    boolean landing = z == ez && x >= ex - 2;
                    if (edge && !landing) t.sf(X.applyAsInt(x), deck + 1, Z.applyAsInt(z), "spruce_fence");
                    boolean post = (x == ex || x == 2) && (z == ez || z == 2 || z % 4 == 2) || (z == ez && x % 4 == 2);
                    if (x == ex && z == ez - 1) post = false;   // owner 2026-12-18: the way out from under the deck, past the barrel shelves
                    if (post) for (int y = W; y < deck; y++) t.s(X.applyAsInt(x), y, Z.applyAsInt(z), "stripped_oak_log[axis=y]");
                    else if (z == ez && x < ex - 2)       // white office front with 2x2 window grids
                        for (int y = W; y < deck; y++) t.s(X.applyAsInt(x), y, Z.applyAsInt(z), (y == W + 1 || y == W + 2) && x % 4 != 0 ? "glass" : "white_concrete");
                    else if (x == 2 || X.applyAsInt(x) == 1)
                        for (int y = W + 1; y < deck; y++) t.s(X.applyAsInt(1), y, Z.applyAsInt(z), "cyan_terracotta");
                }
            // oak crate stacks under the deck
            for (int[] c : new int[][]{{3, 3}, {3, 6}, {6, 3}}) woodCrate(t, Math.min(X.applyAsInt(c[0]), X.applyAsInt(c[0] + 1)), Math.min(Z.applyAsInt(c[1]), Z.applyAsInt(c[1] + 1)), 3);
            // oak stair along x, south of the deck, climbing towards the wall
            String up = mx ? "east" : "west";
            for (int k = 0; k < 5; k++) {
                int x = ex + 3 - k;
                for (int z = ez + 1; z <= ez + 2; z++) {
                    for (int y = W; y < W + k; y++) t.s(X.applyAsInt(x), y, Z.applyAsInt(z), "oak_planks");
                    stair(t, X.applyAsInt(x), W + k, Z.applyAsInt(z), up, "oak");
                }
            }
            // lime tanks along the wall on the north mezzanines
            if (!mz) for (int x = 3; x <= ex - 1; x += 2) {
                int tx = X.applyAsInt(x);
                t.sf(tx, deck + 1, 2, "gray_concrete"); t.sf(tx, deck + 2, 2, "lime_concrete");
                t.sf(tx, deck + 3, 2, "lime_stained_glass"); t.sf(tx, deck + 4, 2, "lime_stained_glass"); t.sf(tx, deck + 5, 2, "polished_blackstone");
            }
            // barrel shelves on the wall between the mezzanine and the door path
            for (int x = ex + 1; x <= cx - 4; x++)
                for (int z = 2; z <= ez - 2; z++)
                    for (int y = W; y <= W + 1; y++) t.s(X.applyAsInt(x), y, Z.applyAsInt(z), y == W ? "barrel[facing=up]" : z % 2 == 0 ? "barrel[facing=up]" : "spruce_slab[type=bottom]");
            // audit 2 (ring_store 2, 5): the mezzanines carry crate stacks and barrels too, not bare planks
            deckCrate(t, Math.min(X.applyAsInt(7), X.applyAsInt(8)), W + 5, Math.min(Z.applyAsInt(6), Z.applyAsInt(7)), 2);
            for (int[] b : new int[][]{{3, 8}, {3, 9}, {4, 9}}) if (t.free(X.applyAsInt(b[0]), Z.applyAsInt(b[1]))) t.s(X.applyAsInt(b[0]), W + 5, Z.applyAsInt(b[1]), "barrel[facing=up]");
            // coin crate spots: on the deck, under it
            t.crate(X.applyAsInt(5), W + 5, Z.applyAsInt(5));
            t.crate(X.applyAsInt(6), W, Z.applyAsInt(6));
        }
        // ---- the crossing: low oak island with a yellow pillar to the roof
        for (int x = cx - 1; x <= cx + 1; x++) for (int z = cz - 1; z <= cz + 1; z++) t.s(x, W, z, x == cx && z == cz ? "yellow_concrete" : "oak_planks");
        for (int y = W + 1; y <= W + 13; y++) t.s(cx, y, cz, y % 4 == 0 ? "yellow_terracotta" : "yellow_concrete");
        t.crate(cx - 1, W + 1, cz); t.crate(cx + 1, W + 1, cz);
    }

    /**
     * Generator Room, rebuilt 2026-12-15 against previews/rebuild_refs/ring_gen (MCC 28 frames lab_mcc28c/056-065):
     * drawn on the whole room ({@code new T(rm, true)}, 33 x 33 or 33 x 45).
     * <ul>
     * <li>yellow-and-white generator blocks on hazard-striped aprons with blue solar panels on top, in the NE and SW
     *     quarters (board 1-8);</li>
     * <li>hollow red-brick buildings with white window frames in the NW and SE quarters, their roofs part of dark grey
     *     walkways at +5 along the north and south walls; an oak stair up each (board 2-6);</li>
     * <li>orange cross beams overhead (board 3-7), big 2x2x2 oak crates (board 2, 4).</li>
     * </ul>
     * Kept clear: a 5-wide cross from the doors to the middle. A door lane cut into a building becomes its side entrance.
     */
    static void gen(Md15LabGen g, Md15LabGen.T t) {
        int w = t.nx, d = t.nz, cx = w / 2, cz = d / 2;
        int deck = W + 4, ex = cx - 4, ez = cz - 5;          // quarter features x 2..ex, z 5..ez
        // ---- walkways along the north and south walls (deck forced over the door lanes)
        for (int side = 0; side < 2; side++)
            for (int x = 1; x <= w - 2; x++)
                for (int k = 2; k <= 4; k++) {
                    int z = side == 0 ? k : d - 1 - k;
                    t.sf(x, deck, z, k == 2 ? "light_gray_concrete" : "gray_concrete");
                    if (k != 4) continue;
                    for (int y = W; y < deck; y++) t.s(x, y, z, y == W ? "polished_andesite" : "stone_bricks");
                    boolean onRoof = side == 0 ? x <= ex : x >= w - 1 - ex;
                    if (!onRoof) t.sf(x, deck + 1, z, "iron_bars");
                }
        for (int corner = 0; corner < 4; corner++) {
            boolean mx = (corner & 1) != 0, mz = (corner & 2) != 0, building = corner == 0 || corner == 3;
            java.util.function.IntUnaryOperator X = x -> mx ? w - 1 - x : x, Z = z -> mz ? d - 1 - z : z;
            if (building) {
                // hollow brick building x 2..ex, z 5..ez; roof joins the walkway
                for (int x = 2; x <= ex; x++)            // x 1 left free: door portals stand at depth 1
                    for (int z = 5; z <= ez; z++) {
                        boolean wall = x == ex || z == ez || x == 2 || z == 5;
                        t.sf(X.applyAsInt(x), deck, Z.applyAsInt(z), x == ex || z == ez ? "red_terracotta" : "gray_concrete");
                        if (x == ex || z == ez) t.sf(X.applyAsInt(x), deck + 1, Z.applyAsInt(z), "iron_bars");
                        if (!wall) continue;
                        boolean door = x == ex && Math.abs(z - (5 + ez) / 2) <= 1;
                        int along = x == ex ? z : x;
                        for (int y = W; y < deck; y++) {
                            if (door && y <= W + 2) continue;
                            boolean frame = along % 3 == 0;
                            boolean win = !frame && (y == W + 1 || y == W + 2) && !(z == 5);
                            t.s(X.applyAsInt(x), y, Z.applyAsInt(z), win ? "glass" : frame && y > W ? "white_concrete" : y == W + 3 ? "white_concrete" : "bricks");
                        }
                    }
                t.sf(X.applyAsInt(ex - 2), deck + 1, Z.applyAsInt(ez), "air"); t.sf(X.applyAsInt(ex - 3), deck + 1, Z.applyAsInt(ez), "air");
                woodCrate(t, Math.min(X.applyAsInt(2), X.applyAsInt(3)), Math.min(Z.applyAsInt(6), Z.applyAsInt(7)), 2);
                for (int z = 6; z <= ez - 1; z += 2) t.s(X.applyAsInt(2), W, Z.applyAsInt(z + 3 <= ez - 1 ? z + 3 : z), "barrel[facing=up]");
                // oak stair along x in front of the building, climbing towards the wall
                String up = mx ? "east" : "west";
                for (int k = 0; k < 5; k++) {
                    int x = ex - k;
                    for (int z = ez + 1; z <= ez + 2; z++) {
                        for (int y = W; y < W + k; y++) t.s(X.applyAsInt(x), y, Z.applyAsInt(z), "oak_planks");
                        stair(t, X.applyAsInt(x), W + k, Z.applyAsInt(z), up, "oak");
                    }
                }
                t.crate(X.applyAsInt(5), W + 5, Z.applyAsInt(8));
                t.crate(X.applyAsInt(5), W, Z.applyAsInt(ez - 1));
            } else {
                // generator: hazard apron x 2..ex, z 5..ez; yellow base, white top, solar panels
                for (int x = 2; x <= ex; x++)
                    for (int z = 5; z <= ez; z++) {
                        int tx = X.applyAsInt(x), tz = Z.applyAsInt(z);
                        boolean apron = x == 2 || x == ex || z == 5 || z == ez;
                        if (apron) { if (t.free(tx, tz)) t.s(tx, F, tz, ((tx + tz) / 2 & 1) == 0 ? "yellow_concrete" : "black_concrete"); continue; }
                        for (int y = W; y <= W + 5; y++) {
                            boolean edge = x == 3 || x == ex - 1 || z == 6 || z == ez - 1;
                            // audit 2 (ring_gen 1, 5): yellow/black hazard stripes round the foot of the machine
                            String foot = edge && y == W ? (((tx + tz) / 2 & 1) == 0 ? "yellow_concrete" : "black_concrete") : null;
                            t.s(tx, y, tz, foot != null ? foot : y <= W + 2 ? (y == W + 2 && edge ? "orange_concrete" : "yellow_concrete") : "white_concrete");
                        }
                        // blue solar panels in a grey frame grid (ring_gen 1), not pale daylight detectors
                        t.s(tx, W + 6, tz, x % 3 == 0 || z % 3 == 0 ? "light_gray_concrete" : "blue_stained_glass");
                    }
                woodCrate(t, Math.min(X.applyAsInt(ex - 2), X.applyAsInt(ex - 1)), Math.min(Z.applyAsInt(ez + 1), Z.applyAsInt(ez + 2)), 2);
                woodCrate(t, Math.min(X.applyAsInt(3), X.applyAsInt(4)), Math.min(Z.applyAsInt(ez + 1), Z.applyAsInt(ez + 2)), 2);
                t.crate(X.applyAsInt(ex - 4), W, Z.applyAsInt(ez + 1));
            }
        }
        // ---- the long sides between the quarters (33 x 45 rooms): more crates and a low machine
        for (int z = ez + 3; z <= d - 1 - ez - 3; z++) if (z < cz - 2 || z > cz + 2) { /* the cross stays clear */ }
        if (d - 2 * ez > 20) {
            machine(t, 2, ez + 3, 4, cz - 4, 2);
            machine(t, w - 5, cz + 4, w - 3, d - 1 - ez - 3, 2);
            woodCrate(t, w - 4, ez + 3, 2);
            woodCrate(t, 2, d - 1 - ez - 4, 2);
        }
        // ---- orange cross beams overhead
        for (int x = 1; x <= w - 2; x++) for (int z : new int[]{cz - 7, cz + 7}) { t.sf(x, W + 11, z, "orange_concrete"); t.sf(x, W + 12, z, "orange_concrete"); }
        for (int z = 1; z <= d - 2; z++) for (int x : new int[]{cx - 7, cx + 7}) t.sf(x, W + 13, z, "orange_concrete");
        // ---- coin crate spots on the walkways
        t.crate(cx, W + 5, 3); t.crate(cx, W + 5, d - 4); t.crate(w - 4, W + 5, 3); t.crate(3, W + 5, d - 4);
    }

    /**
     * Bio Lab, rebuilt 2026-12-15 against previews/rebuild_refs/ring_bio (MCC 27/28 frames lab_mcc28a/051-058, 013224):
     * drawn on the whole room ({@code new T(rm, true)}, 33 x 33 or 33 x 45).
     * <ul>
     * <li>+5 galleries along the north and south walls with moss and leaf planters on their front edge (board 1, 3, 5);</li>
     * <li>a big green-and-lime stepped ramp up to the gallery in each quarter, against the side wall where it is free of
     *     doors (board 5, 6);</li>
     * <li>white-panelled planter boxes with moss and leaves on top, a row of 1x1 lime tubes in quartz bases (board 3, 4),
     *     hazard sills, oak crates, a planted island at the crossing under a glass-railed catwalk from gallery to gallery.</li>
     * </ul>
     * Kept clear: a 5-wide cross from the doors to the middle (only the 3x3 island sits in it).
     */
    static void bio(Md15LabGen g, Md15LabGen.T t) {
        int w = t.nx, d = t.nz, cx = w / 2, cz = d / 2;
        int deck = W + 4, ex = cx - 4, ez = cz - 3;
        // ---- galleries (forced over the door lanes) with planters on the front edge
        for (int side = 0; side < 2; side++)
            for (int x = 1; x <= w - 2; x++)
                for (int k = 2; k <= 4; k++) {
                    int z = side == 0 ? k : d - 1 - k;
                    t.sf(x, deck, z, k == 2 ? "light_gray_concrete" : "smooth_quartz");
                    if (k != 4) continue;
                    for (int y = W; y < deck; y++) t.s(x, y, z, y == W ? "light_gray_concrete" : x % 4 == 0 ? "light_gray_concrete" : "white_concrete");
                    t.sf(x, deck + 1, z, x % 3 == 0 ? "moss_block" : "azalea_leaves[persistent=true]");
                }
        for (int corner = 0; corner < 4; corner++) {
            boolean mx = (corner & 1) != 0, mz = (corner & 2) != 0;
            java.util.function.IntUnaryOperator X = x -> mx ? w - 1 - x : x, Z = z -> mz ? d - 1 - z : z;
            // ramp: against the side wall (x 2..6) or, where a door lane is there, one column further in (x 7..11)
            int rx = t.area(Math.min(X.applyAsInt(2), X.applyAsInt(6)), Math.min(Z.applyAsInt(5), Z.applyAsInt(9)),
                    Math.max(X.applyAsInt(2), X.applyAsInt(6)), Math.max(Z.applyAsInt(5), Z.applyAsInt(9))) ? 2 : 7;
            String up = mz ? "south" : "north";
            for (int k = 0; k < 5; k++) {
                int z = 9 - k;
                for (int x = rx; x <= rx + 4; x++) {
                    for (int y = W; y < W + k; y++) t.s(X.applyAsInt(x), y, Z.applyAsInt(z), (x + y) % 2 == 0 ? "lime_concrete" : "green_concrete");
                    stair(t, X.applyAsInt(x), W + k, Z.applyAsInt(z), up, "prismarine");          // teal-green treads (board 6)
                    if (k == 4) t.sf(X.applyAsInt(x), deck + 1, Z.applyAsInt(4), "air");
                }
            }
            for (int x = rx; x <= rx + 4; x++) if (t.free(X.applyAsInt(x), Z.applyAsInt(10))) t.s(X.applyAsInt(x), F, Z.applyAsInt(10), (x & 1) == 0 ? "yellow_concrete" : "black_concrete");
            // planter boxes (skipped where the ramp moved in)
            for (int pz = 6; pz + 4 <= ez - 2; pz += 7)
                if (rx == 2 || pz > 10) planterBox(t, X, Z, 8, pz, ex, pz + 4);
            // lime tubes in quartz bases
            for (int x = 7; x <= ex; x++) {
                int tx = X.applyAsInt(x), tz = Z.applyAsInt(ez - 1);
                if (!t.free(tx, tz)) continue;
                t.s(tx, W, tz, "quartz_block");
                for (int y = W + 1; y <= W + 5; y++) t.s(tx, y, tz, "lime_stained_glass");
                t.s(tx, W + 6, tz, "quartz_slab[type=bottom]");
            }
            woodCrate(t, Math.min(X.applyAsInt(2), X.applyAsInt(3)), Math.min(Z.applyAsInt(ez - 2), Z.applyAsInt(ez - 1)), 2);
            t.crate(X.applyAsInt(4), W + 5, Z.applyAsInt(3));
            t.crate(X.applyAsInt(5), W, Z.applyAsInt(ez - 1));
        }
        // ---- planted island at the crossing
        for (int x = cx - 1; x <= cx + 1; x++) for (int z = cz - 1; z <= cz + 1; z++) t.s(x, W, z, x == cx && z == cz ? "moss_block" : "white_concrete");
        t.s(cx, W + 1, cz, "flowering_azalea");
        // ---- catwalk over the middle from gallery to gallery (4 clear below), glass-railed
        for (int z = 5; z <= d - 6; z++)
            for (int x = cx - 2; x <= cx + 2; x++) {
                boolean edge = Math.abs(x - cx) == 2;
                t.sf(x, deck, z, edge ? "light_gray_concrete" : "smooth_quartz");
                if (edge) t.sf(x, deck + 1, z, "light_gray_stained_glass_pane");
            }
        t.crate(cx, W + 5, 3); t.crate(cx, W + 5, d - 4); t.crate(cx, W + 5, cz);
        // audit 2 (ring_bio 1, 3, 5, 8): moss and leaves overgrow the top of the walls, hanging in clumps down the niche storey
        for (int i = 1; i <= Math.max(w, d) - 2; i++)
            for (int[] p : new int[][]{{i, 1}, {i, d - 2}, {1, i}, {w - 2, i}}) {
                if (p[0] < 1 || p[0] > w - 2 || p[1] < 1 || p[1] > d - 2) continue;
                int hsh = Md15LabGen.hash(t.wx(p[0], p[1]), 5, t.wz(p[0], p[1])) % 6;
                for (int y = W + 13; y >= W + 13 - hsh / 2 && y >= W + 11; y--)
                    if (t.empty(p[0], y, p[1])) t.sf(p[0], y, p[1], y == W + 13 && hsh % 2 == 0 ? "moss_block" : "azalea_leaves[persistent=true]");
            }
    }

    /** White-panelled planter box x1..x2 / z1..z2 (template, mirrored by X/Z): 3 high, moss top, a leaf rim. */
    static void planterBox(Md15LabGen.T t, java.util.function.IntUnaryOperator X, java.util.function.IntUnaryOperator Z, int x1, int z1, int x2, int z2) {
        if (!t.area(Math.min(X.applyAsInt(x1), X.applyAsInt(x2)), Math.min(Z.applyAsInt(z1), Z.applyAsInt(z2)),
                Math.max(X.applyAsInt(x1), X.applyAsInt(x2)), Math.max(Z.applyAsInt(z1), Z.applyAsInt(z2)))) return;
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++) {
                int tx = X.applyAsInt(x), tz = Z.applyAsInt(z);
                boolean rim = x == x1 || x == x2 || z == z1 || z == z2;
                for (int y = W; y <= W + 2; y++) t.s(tx, y, tz, y == W ? "light_gray_concrete" : (x + z) % 3 == 0 ? "light_gray_concrete" : "white_concrete");
                t.s(tx, W + 3, tz, rim ? "azalea_leaves[persistent=true]" : "moss_block");
                if (!rim && (x + z) % 4 == 0) t.s(tx, W + 4, tz, "azalea");
            }
    }

}
