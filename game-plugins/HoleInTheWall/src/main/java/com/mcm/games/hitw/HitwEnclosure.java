package com.mcm.games.hitw;

import org.bukkit.Material;

/**
 * Purely cosmetic MCC-style arena box (owner 2026-12-15): the platform sits in a square pit; on each of the four sides
 * a bay holds a big letter panel (N / E / S / W) so players can call "north!" when a wall comes from there.
 * Reference: MCC Classic arena (research/mcc_archive/hole_in_the_wall/hitw-1/frames/classic_arena_mcci_topdown.png):
 * red/white frames, a coloured bay per side (N blue, E yellow, S purple, W green) and a letter panel on the far wall.
 *
 * Direction convention = {@link Wall#fromName()}: Minecraft north is -Z, east +X, south +Z, west -X. A wall with
 * axisX=false, dir +1 starts at -Z ("North"); axisX=false, dir -1 at +Z ("South"); axisX=true, dir +1 at -X ("West");
 * axisX=true, dir -1 at +X ("East"). The panel of a side stands on that same side of the centre, so a wall that
 * "comes from the North" comes out of the bay labelled N.
 *
 * Nothing here is ever placed inside the wall corridors (lateral -9..8, axis -16..15, y 97..108, both axes) or on the
 * platform; {@link #clashes} is checked for every block as a hard guard. Gameplay is untouched. The pit floor is at
 * y 84, below {@link Arena#ELIM_Y}, so nobody can ever stand on it.
 */
final class HitwEnclosure {
    private HitwEnclosure() {}

    /** Block receiver (a world, or a dump writer for previews). */
    interface Sink { void set(int x, int y, int z, Material m); }

    /** Inner face of the back wall: axis cell 24 on the + side, -25 on the - side (inside = -24..23); the panel has a backing layer at 25 / -26. */
    static final int K = 24;
    static final int FLOOR = 84;
    static final int TOP = 114;
    /** Bay partitions stand this far (lateral, in the viewer's frame) from the centre line. */
    private static final int PART_LO = -12, PART_HI = 11;
    private static final int BAY_START = 15;

    /** Side index 0..3 = N, E, S, W. */
    static final String[] NAMES = {"NORTH", "EAST", "SOUTH", "WEST"};
    private static final int[] OUT_X = {0, 1, 0, -1};
    private static final int[] OUT_Z = {-1, 0, 1, 0};
    /** Which way the viewer's right hand points when standing on the platform facing outward at that side. */
    private static final int[] RIGHT_X = {1, 0, -1, 0};
    private static final int[] RIGHT_Z = {0, 1, 0, -1};
    private static final Material[] TEAM = {Material.BLUE_CONCRETE, Material.YELLOW_CONCRETE, Material.PURPLE_CONCRETE, Material.GREEN_CONCRETE};
    /** Letter colours: brighter than the team colour so they read on the black plate. */
    private static final Material[] LETTER = {Material.LIGHT_BLUE_CONCRETE, Material.YELLOW_CONCRETE, Material.MAGENTA_CONCRETE, Material.LIME_CONCRETE};

    /** 5 x 7 bold block font, drawn at double size (10 x 14 blocks). */
    private static final String[][] GLYPH = {
            {"#...#", "##..#", "#.#.#", "#.#.#", "#..##", "#...#", "#...#"},   // N
            {"#####", "#....", "#....", "####.", "#....", "#....", "#####"},   // E
            {".####", "#....", "#....", ".###.", "....#", "....#", "####."},   // S
            {"#...#", "#...#", "#...#", "#.#.#", "#.#.#", "##.##", "#...#"}};  // W

    /** True if a block here would sit in a wall corridor, the gates or the platform (never allowed). */
    static boolean clashes(int x, int y, int z) {
        boolean corridorX = x >= -16 && x <= 15 && z >= -9 && z <= 8;   // walls sliding along X (+ the gates)
        boolean corridorZ = z >= -16 && z <= 15 && x >= -9 && x <= 8;   // walls sliding along Z
        if ((corridorX || corridorZ) && y >= 97 && y <= 108) return true;
        // the platform and its hull
        return x >= Arena.PLAT_MIN - 1 && x <= Arena.PLAT_MAX + 1 && z >= Arena.PLAT_MIN - 1 && z <= Arena.PLAT_MAX + 1
                && y >= Arena.FLOOR_Y - 1 && y <= Arena.WALL_Y + Arena.WALL_H + 1;
    }

    /** Blocks the guard refused in the last {@link #build}; the design keeps this at 0 (checked by the preview tool). */
    static int skipped;

    static void build(Sink out) {
        skipped = 0;
        // pit floor: four coloured triangles, one per side
        for (int x = -K; x < K; x++)
            for (int z = -K; z < K; z++) put(out, x, FLOOR, z, floorColour(x, z));
        for (int side = 0; side < 4; side++) buildSide(out, side);
    }

    private static Material floorColour(int x, int z) {
        double ax = x + 0.5, az = z + 0.5;
        if (Math.abs(az) >= Math.abs(ax)) return az < 0 ? TEAM[0] : TEAM[2];
        return ax > 0 ? TEAM[1] : TEAM[3];
    }

    private static void buildSide(Sink out, int side) {
        // back wall (also closes the corners): u = lateral in the viewer's frame, -K-1 .. K
        for (int u = -K - 1; u <= K; u++)
            for (int y = FLOOR + 1; y <= TOP; y++) {
                Material m = Material.GRAY_CONCRETE;
                if (y <= FLOOR + 2) m = Material.BLACK_CONCRETE;
                else if (y == TOP) m = Material.RED_CONCRETE;
                else if (y == TOP - 1) m = Material.WHITE_CONCRETE;
                else if (u == -K - 1 || u == K) m = Material.RED_CONCRETE;
                set(out, side, K, u, y, m);
            }

        // plain backing behind the panel so the letters are not visible (mirrored) from outside the box
        for (int u = -11; u <= 10; u++)
            for (int y = 91; y <= 112; y++) set(out, side, K + 1, u, y, Material.GRAY_CONCRETE);

        // letter panel: red ring, team ring, white field, black plate with the letter and two team diamonds
        Material team = TEAM[side];
        for (int u = -11; u <= 10; u++)
            for (int y = 91; y <= 112; y++) {
                boolean ring0 = u == -11 || u == 10 || y == 91 || y == 112;
                boolean ring1 = u == -10 || u == 9 || y == 92 || y == 111;
                set(out, side, K, u, y, ring0 ? Material.RED_CONCRETE : ring1 ? team : Material.WHITE_CONCRETE);
            }
        for (int u = -6; u <= 5; u++)
            for (int y = 94; y <= 109; y++) set(out, side, K, u, y, Material.BLACK_CONCRETE);
        String[] g = GLYPH[side];
        for (int r = 0; r < 7; r++)
            for (int c = 0; c < 5; c++) {
                if (g[r].charAt(c) != '#') continue;
                for (int dy = 0; dy < 2; dy++)
                    for (int du = 0; du < 2; du++) set(out, side, K, -5 + 2 * c + du, 108 - 2 * r - dy, LETTER[side]);
            }
        for (int cu : new int[]{-8, 7}) {   // MCC-style diamonds either side of the letter
            for (int d = -1; d <= 1; d++) {
                set(out, side, K, cu + d, 102, team);
                set(out, side, K, cu + d, 101, team);
                set(out, side, K, cu, 103, team);
                set(out, side, K, cu, 100, team);
            }
        }

        // bay partitions: team coloured side walls from the gate back to the panel, red-capped
        for (int k = BAY_START; k < K; k++)
            for (int y = FLOOR + 1; y <= 110; y++)
                for (int u : new int[]{PART_LO, PART_HI}) set(out, side, k, u, y, y == 110 ? Material.RED_CONCRETE : team);
    }

    /** Place the block at (axis depth k, viewer-right lateral u, y) of {@code side}. */
    private static void set(Sink out, int side, int k, int u, int y, Material m) {
        int a = (OUT_X[side] + OUT_Z[side]) > 0 ? k : -1 - k;     // outward axis cell
        int w = (RIGHT_X[side] + RIGHT_Z[side]) > 0 ? u : -1 - u; // lateral cell
        int x = OUT_X[side] != 0 ? a : w;
        int z = OUT_X[side] != 0 ? w : a;
        put(out, x, y, z, m);
    }

    private static void put(Sink out, int x, int y, int z, Material m) {
        if (clashes(x, y, z)) { skipped++; return; }
        out.set(x, y, z, m);
    }
}
