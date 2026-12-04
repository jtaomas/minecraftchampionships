package com.mcm.games.parkourtag.map;

import java.util.ArrayList;
import java.util.List;

/**
 * Urban Jungle (MCC 12), recreated from the MCC 12 stills (research/mcc_archive/parkour_tag/pt-2/frames/0157*..0203*,
 * urbanjungle_wiki_render.png) and the Zibly block-by-block rebuild's frames (pt-3/frames/zib_1412..1424).
 *
 * <p>v2 (rewrite 2026-12-04, URBANJUNGLE_FIXLIST.md): an asymmetric 30 x 38 street pit with an open plaza and the thin
 * 2 x 2 black spire. North end: the tall brick facade with its flat walkway, three dormers (the middle one is the
 * runners' start corridor, the cage window sits in the sky wall behind it), purple team-colour frames, black stair-profile
 * slate roofs NW / NE. South end: the low pink porch on a brown deck, grey bench, the second cage window, painted trees
 * and the grass strip. West: striped awning house, orange awnings, grey stone-brick buildings, tall SW brick towers.
 * East: red roofs, white terraces, brick wall houses; SE: the stepped hat roof and the grey wall buildings with the
 * black corner slate. Everything stands in a painted sky box (light-blue walls, clouds, lime/white checker rim).
 *
 * <p>Coordinates (X, Z) are pit cells, +x east, +z south. h = walking surface above the street surface block (feet
 * stand at street feet + h). Tiers: 1 benches/planters, 3 orange kiosks, 4 red-capped houses, 5-7 grey/striped houses,
 * 8 facade walkway, 9-13 dormers, 11 SW towers, 18-21 spire.
 */
public final class UrbanJungleMap implements PtMap {
    static final int M = 8;           // margin around the pit (wall ring, cages)
    static final int W = 30, D = 38;  // pit size
    static final int Y0 = 1;          // street surface block; feet stand at Y0 + 1
    static final int WALL = 30;       // sky wall height above Y0
    static final int WALK = 8;        // north facade walkway height (cage floor)
    static final int PORCH = 2;       // south porch height (cage floor)
    static final int CX = 15;         // cage centre column

    private final List<Cage> cages = List.of(
            new Cage(M + CX, top(WALK) + 1, M - 1, 0, 1, "red_concrete", "spruce_planks"),
            new Cage(M + CX, top(PORCH) + 1, M + D, 0, -1, "red_concrete", "spruce_planks"));

    @Override public String id() { return "urbanjungle"; }
    @Override public String displayName() { return "Urban Jungle"; }
    @Override public boolean finished() { return true; }
    @Override public int sizeX() { return W + 2 * M; }
    @Override public int sizeY() { return Y0 + WALL + 4; }
    @Override public int sizeZ() { return D + 2 * M; }
    @Override public List<Cage> cages() { return cages; }
    @Override public int[] playBox() { return new int[]{M, M, M + W - 1, M + D - 1}; }
    @Override public double[] spectator() { return new double[]{M + 15.0, Y0 + 26, M + 19.0, 0, 90}; }
    @Override public boolean pitKeep(int x, int y, int z, String b) {
        boolean outside = x < M || x >= M + W || z < M || z >= M + D;
        return !(outside && (b.contains("light_blue_concrete") || b.contains("white_concrete")
                || b.contains("light_gray_concrete") || b.contains("lime_concrete") || b.contains("brown_concrete")
                || b.contains("green_concrete")));
    }

    private static int top(int h) { return Y0 + h; }

    @Override
    public void generate(BlockSink sink) {
        Painter p = new Painter(sink, M);
        street(p);
        enclosure(p);
        B b = new B(p);
        north(b);
        west(b);
        centre(b);
        east(b);
        south(b);
        b.dress();
        spire(b);
        for (Cage c : cages) {
            frame(p, c);
            c.build(sink);
            cageLook(sink, c);
        }
        containment(p);
    }

    // ------------------------------------------------------------------ ground and sky box

    private void street(Painter p) {
        p.fill(0, 0, 0, W - 1, 0, D - 1, "stone");
        for (int x = 0; x < W; x++)
            for (int z = 0; z < D; z++)
                p.set(x, Y0, z, "light_gray_concrete");
    }

    /** Light-blue sky walls, clouds, lime/white checker rim, grass strip and painted trees. */
    private void enclosure(Painter p) {
        int h = Y0 + WALL;
        for (int x = -2; x <= W + 1; x++)
            for (int z = -2; z <= D + 1; z++) {
                if (x >= 0 && x < W && z >= 0 && z < D) continue;
                p.fill(x, 0, z, x, h, z, "light_blue_concrete");
            }
        // solid wall behind each cage window (the cage sits inside the wall)
        p.fill(-2, 0, -6, W + 1, h, -1, "light_blue_concrete");
        p.fill(-2, 0, D, W + 1, h, D + 5, "light_blue_concrete");
        // checker rim on all four inner faces
        for (int i = -1; i <= Math.max(W, D); i++)
            for (int r = 0; r < 2; r++) {
                String c = (i + r) % 2 == 0 ? "lime_concrete" : "white_concrete";
                int y = h - r;
                if (i >= 0 && i < W) { p.set(i, y, -1, c); p.set(i, y, D, c); }
                if (i >= 0 && i < D) { p.set(-1, y, i, c); p.set(W, y, i, c); }
            }
        // clouds: white top row over a light-grey row, 8-12 long (face, start, y)
        int[][] n = {{1, 9, 19}, {20, 9, 24}, {3, 8, 25}};
        int[][] s = {{2, 10, 14}, {17, 11, 22}, {4, 8, 25}};
        int[][] w = {{3, 10, 13}, {20, 12, 20}, {8, 9, 25}, {28, 8, 16}};
        int[][] e = {{2, 9, 22}, {14, 11, 14}, {26, 10, 24}};
        for (int[] c : n) cloud(p, c[0], Y0 + c[2], -1, true, c[1]);
        for (int[] c : s) cloud(p, c[0], Y0 + c[2], D, true, c[1]);
        for (int[] c : w) cloud(p, c[0], Y0 + c[2], -1, false, c[1]);
        for (int[] c : e) cloud(p, c[0], Y0 + c[2], W, false, c[1]);
        // grass strip at the south wall base and two painted trees
        for (int x : new int[]{3, 4, 5, 6, 7, 8, 9, 12, 13, 14, 15, 16, 17, 18, 20, 21, 22, 23, 24, 25, 26})
            p.set(x, Y0 + 1, D, "lime_concrete");
        // painted brown building facade each side of the cage frame, 2 dark windows, flat trees outside them
        for (int[] fx : new int[][]{{5, 8, 6}, {22, 25, 23}}) {
            p.fill(fx[0], Y0 + 2, D, fx[1], Y0 + 9, D, "brown_terracotta");
            p.fill(fx[2], Y0 + 5, D, fx[2] + 1, Y0 + 7, D, "black_concrete");
        }
        for (int c : new int[]{2, 28}) {
            p.set(c, Y0 + 3, D, "brown_concrete");
            p.set(c, Y0 + 4, D, "brown_concrete");
            for (int dx = -2; dx <= 2; dx++) for (int y = Y0 + 5; y <= Y0 + 6; y++) p.set(c + dx, y, D, "green_concrete");
            for (int dx = -1; dx <= 1; dx++) for (int y = Y0 + 7; y <= Y0 + 8; y++) p.set(c + dx, y, D, "green_concrete");
        }
    }

    private void cloud(Painter p, int start, int y, int plane, boolean alongX, int len) {
        for (int k = 0; k < len; k++) {
            int a = start + k;
            if (alongX) { p.set(a, y, plane, "light_gray_concrete"); p.set(a, y + 1, plane, "white_concrete"); if (k > 1 && k < len - 1) p.set(a, y + 2, plane, "white_concrete"); }
            else { p.set(plane, y, a, "light_gray_concrete"); p.set(plane, y + 1, a, "white_concrete"); if (k > 1 && k < len - 1) p.set(plane, y + 2, a, "white_concrete"); }
        }
    }

    /** White picture frame (2 thick: white outside, light grey inside) around a cage window, red wall inside it. */
    private void frame(Painter p, Cage c) {
        for (int l = -6; l <= 6; l++)
            for (int dy = -4; dy <= 6; dy++) {
                int a = Math.max(Math.abs(l) - 0, 0);
                boolean outer = Math.abs(l) == 6 || dy == -4 || dy == 6;
                boolean ring2 = Math.abs(l) == 5 || dy == -3 || dy == 5;
                int[] q = c.at(l, 0, dy);
                String blk = outer ? "white_concrete" : (ring2 ? "light_gray_concrete" : "red_concrete");
                p.set(q[0] - M, q[1], q[2] - M, blk);
            }
    }

    /** Spruce stripes on the ceiling, brick skirt along the back wall, a hanging lantern (zib_1412). */
    private void cageLook(BlockSink s, Cage c) {
        for (int l = -2; l <= 2; l += 2)
            for (int d = 1; d <= Cage.DEPTH; d++) {
                if (l == 0 && d == 2) continue;
                int[] q = c.at(l, d, Cage.HEIGHT);
                s.set(q[0], q[1], q[2], "spruce_planks");
            }
        for (int l = -2; l <= 2; l++) {
            int[] q = c.at(l, Cage.DEPTH, 0);
            s.set(q[0], q[1], q[2], "bricks");
        }
        int[] lamp = c.at(0, 1, 2);
        s.set(lamp[0], lamp[1], lamp[2], "lantern[hanging=true]");
    }

    /** Barrier roof over the sky box (players cannot leave; spectators fly through). */
    private void containment(Painter p) {
        int roof = Y0 + WALL + 1;
        for (int x = -1; x <= W; x++)
            for (int z = -1; z <= D; z++) p.set(x, roof, z, "barrier");
    }

    // ------------------------------------------------------------------ builder

    private record Bld(int x0, int z0, int x1, int z1, int h, String eaves, boolean windows, boolean band) {}

    private final class B {
        final Painter p;
        final int[][] hg = new int[W][D];   // surface height; -1 = ladder cell (keep clear)
        final List<Bld> dress = new ArrayList<>();
        final List<int[]> chim = new ArrayList<>();

        B(Painter p) { this.p = p; }

        void mark(int x0, int z0, int x1, int z1, int h) {
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) if (x >= 0 && x < W && z >= 0 && z < D) hg[x][z] = h;
        }

        /** Solid block: body to h-1, roof at h. */
        void box(int x0, int z0, int x1, int z1, int h, String body, String roof) {
            p.fill(x0, Y0 + 1, z0, x1, top(h) - 1, z1, body);
            p.fill(x0, top(h), z0, x1, top(h), z1, roof);
            mark(x0, z0, x1, z1, h);
        }

        void house(int x0, int z0, int x1, int z1, int h, String body, String roof, String eaves, boolean win, boolean band) {
            box(x0, z0, x1, z1, h, body, roof);
            dress.add(new Bld(x0, z0, x1, z1, h, eaves, win, band));
        }

        /** Red awning roof on posts: back wall on side 'n/s/e/w' stays brick, two posts at the front corners, open below.
         *  The west column of the roof is a thin orange lip. */
        void awning(int x0, int z0, int x1, int z1, int h, char back) {
            box(x0, z0, x1, z1, h, "bricks", "red_concrete");
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
                boolean backRow = switch (back) { case 'n' -> z == z0; case 's' -> z == z1; case 'w' -> x == x0; default -> x == x1; };
                boolean front = switch (back) { case 'n' -> z == z1; case 's' -> z == z0; case 'w' -> x == x1; default -> x == x0; };
                boolean corner = (x == x0 || x == x1) && (z == z0 || z == z1);
                if (backRow || (front && corner)) continue;
                p.clear(x, Y0 + 1, z, x, top(h) - 1, z);
            }
            for (int z = z0; z <= z1; z++) p.set(x0, top(h), z, "orange_concrete");
        }

        void crate(int x, int z, int h) {
            p.fill(x, Y0 + 1, z, x, top(h) - 1, z, "spruce_planks");
            p.set(x, top(h), z, "barrel[facing=up]");
            mark(x, z, x, z, h);
        }

        void ladder(int x, int z, int h, String facing) {
            p.fill(x, Y0 + 1, z, x, top(h), z, "ladder[facing=" + facing + "]");
            hg[x][z] = -1;
        }

        void planter(int x0, int z0, int x1, int z1) {
            p.fill(x0, Y0 + 1, z0, x1, Y0 + 1, z1, "moss_block");
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++)
                if (Math.floorMod(x + z, 3) == 0) p.set(x, Y0 + 2, z, "oak_leaves[persistent=true]");
            mark(x0, z0, x1, z1, 1);
        }

        boolean free(int x, int z) { return x >= 0 && x < W && z >= 0 && z < D && hg[x][z] == 0; }

        /** Eaves, windows, white bands and chimneys, after every building is placed. */
        void dress() {
            for (Bld d : dress) {
                int h = d.h();
                for (char s : d.eaves().toCharArray()) {
                    int x0 = d.x0(), x1 = d.x1(), z0 = d.z0(), z1 = d.z1();
                    for (int i = 0; i < Math.max(x1 - x0, z1 - z0) + 1; i++) {
                        int x, z;
                        switch (s) {
                            case 'n' -> { x = x0 + i; z = z0 - 1; if (x > x1) continue; }
                            case 's' -> { x = x0 + i; z = z1 + 1; if (x > x1) continue; }
                            case 'w' -> { x = x0 - 1; z = z0 + i; if (z > z1) continue; }
                            default -> { x = x1 + 1; z = z0 + i; if (z > z1) continue; }
                        }
                        if (free(x, z)) p.set(x, top(h), z, "red_concrete");
                    }
                }
                if (!d.windows() && !d.band()) continue;
                for (int side = 0; side < 4; side++) {
                    int len = side < 2 ? d.x1() - d.x0() + 1 : d.z1() - d.z0() + 1;
                    for (int i = 0; i < len; i++) {
                        int x, z, ox, oz;
                        switch (side) {
                            case 0 -> { x = d.x0() + i; z = d.z0(); ox = x; oz = z - 1; }
                            case 1 -> { x = d.x0() + i; z = d.z1(); ox = x; oz = z + 1; }
                            case 2 -> { x = d.x0(); z = d.z0() + i; ox = x - 1; oz = z; }
                            default -> { x = d.x1(); z = d.z0() + i; ox = x + 1; oz = z; }
                        }
                        if (!free(ox, oz)) continue;
                        if (d.band() && h >= 5) p.set(x, top(h) - 1, z, i % 2 == 1 ? "black_concrete" : "white_concrete");
                        if (d.band() && h >= 9) p.set(x, top(h) - 4, z, i % 2 == 1 ? "black_concrete" : "white_concrete");
                        if (d.windows() && h >= 4 && i % 3 == 1) {
                            int hi = Math.min(Y0 + 3, top(h) - 2);
                            for (int y = Y0 + 2; y <= hi; y++) p.set(x, y, z, "black_concrete");
                            if (h >= 8) for (int y = Y0 + 6; y <= Y0 + 7; y++) p.set(x, y, z, "black_concrete");
                            for (int k = -1; k <= 1; k += 2) {      // oak leaves either side of the ground-floor window
                                int j = i + k;
                                if (j < 0 || j >= len) continue;
                                int lx2 = side < 2 ? d.x0() + j : x, lz2 = side < 2 ? z : d.z0() + j;
                                for (int y = Y0 + 2; y <= hi; y++) p.set(lx2, y, lz2, "oak_leaves[persistent=true]");
                            }
                        }
                    }
                }
            }
            for (int[] c : chim) {
                p.set(c[0], top(c[2]) + 1, c[1], "bricks");
                p.set(c[0], top(c[2]) + 2, c[1], "bricks");
                p.set(c[0], top(c[2]) + 3, c[1], "gray_concrete");
            }
        }
    }

    // ------------------------------------------------------------------ north: facade, dormers, slate roofs

    private void north(B b) {
        Painter p = b.p;
        // facade: brick wall X5-25, Z3-5, with the dormer floor Z0-2 at the same height (h8)
        b.box(5, 0, 25, 5, WALK, "bricks", "bricks");
        for (int cx : new int[]{8, 15, 22}) dormer(b, cx, cx == CX);
        // iron-bar rail along Z3 (openings at the cage dormer and the first gap), flower pots on the gap rails
        int rail = top(WALK) + 1;
        for (int x : new int[]{5, 6, 7, 8, 9, 10, 13, 17, 20, 21, 22, 23, 24, 25}) p.set(x, rail, 3, "iron_bars");
        p.set(12, rail, 3, "potted_red_tulip");
        p.set(18, rail, 3, "potted_dandelion");
        // team-colour window frames set into the street face (Z5)
        frame5(p, 5, 8);
        frame5(p, 12, 18);
        frame5(p, 21, 25);
        // slate stair-profile roofs: a route from the striped roof (W) / red roofs (E) up to the walkway
        int[] hw = {12, 12, 11, 10, 9, 8, 7, 6};   // Z0..Z7
        int[] he = {11, 11, 10, 9, 8, 7, 6, 5};
        for (int z = 0; z < 8; z++) {
            for (int x = 0; x <= 4; x++) slate(b, x, z, hw[z]);
            for (int x = 26; x <= 29; x++) slate(b, x, z, he[z]);
            if (z <= 2) { slate(b, 5, z, 9); slate(b, 25, z, 9); }   // slate corners one block wider, merged with the walkway
        }
        // brick post in front of the centre frame, orange kiosk A with its crate steps
        b.box(12, 6, 13, 7, 4, "bricks", "bricks");
        b.awning(14, 6, 16, 8, 3, 'n');
        b.crate(13, 9, 1);
        b.crate(13, 8, 2);
        b.planter(6, 6, 8, 7);
        b.planter(17, 6, 18, 8);
        // NE red roofs
        b.house(23, 6, 25, 8, 4, "bricks", "red_concrete", "ws", false, false);
        b.house(25, 9, 28, 10, 4, "bricks", "red_concrete", "", false, false);
        b.chim.add(new int[]{21, 9, 3});
        // NE wood deck and leaf planter behind the red roofs
        p.fill(26, top(1), 8, 28, top(1), 8, "spruce_planks");
        b.mark(26, 8, 28, 8, 1);
        b.planter(29, 8, 29, 8);
    }

    private void slate(B b, int x, int z, int h) {
        b.p.fill(x, Y0 + 1, z, x, top(h) - 1, z, "blackstone");
        b.p.set(x, top(h), z, "polished_blackstone_bricks");
        b.hg[x][z] = h;
    }

    /** One dormer: 1-wide brick piers, 3 x 3 dark opening, blackstone gable. The centre one is the cage corridor. */
    private void dormer(B b, int cx, boolean cage) {
        Painter p = b.p;
        int f = top(WALK);
        for (int z = 0; z <= 2; z++) {
            p.fill(cx - 2, f + 1, z, cx - 2, f + 4, z, "bricks");
            p.fill(cx + 2, f + 1, z, cx + 2, f + 4, z, "bricks");
            p.fill(cx - 1, f + 4, z, cx + 1, f + 4, z, "bricks");   // lintel
            if (cage) p.clear(cx - 1, f + 1, z, cx + 1, f + 3, z);
            else p.fill(cx - 1, f + 1, z, cx + 1, f + 3, z, "black_concrete");
            if (!cage) { p.set(cx - 1, f + 3, z, "blackstone"); p.set(cx + 1, f + 3, z, "blackstone"); }   // arched opening
            p.fill(cx - 3, f + 5, z, cx + 3, f + 5, z, "blackstone");
            p.fill(cx - 2, f + 6, z, cx + 2, f + 6, z, "blackstone");
            p.fill(cx - 1, f + 7, z, cx + 1, f + 7, z, "blackstone");
            p.set(cx, f + 8, z, "blackstone");
        }
        if (!cage) for (int x = cx - 3; x <= cx + 3; x++) p.set(x, f, 3, "polished_blackstone");   // balcony ledge
    }

    private void frame5(Painter p, int x0, int x1) {
        for (int x = x0; x <= x1; x++)
            for (int y = Y0 + 3; y <= Y0 + 6; y++) {
                boolean edge = x == x0 || x == x1 || y == Y0 + 3 || y == Y0 + 6;
                p.set(x, y, 5, edge ? "purple_concrete" : "purple_stained_glass");
            }
    }

    // ------------------------------------------------------------------ west side

    private void west(B b) {
        // striped awning house: one 5 x 7 rectangle (white / red stripes per Z row)
        b.house(0, 8, 4, 14, 6, "bricks", "white_concrete", "", false, false);
        for (int z = 8; z <= 14; z++) for (int x = 0; x <= 4; x++)
            b.p.set(x, top(6), z, z % 2 == 0 ? "white_concrete" : "red_concrete");
        b.ladder(5, 11, 6, "east");
        b.chim.add(new int[]{0, 12, 6});
        // NW triple orange awning with its crate steps
        b.box(5, 8, 7, 10, 3, "bricks", "orange_concrete");
        b.crate(8, 9, 1);
        b.crate(8, 8, 2);
        // dark grey box with crates
        b.box(5, 12, 7, 15, 3, "gray_concrete", "polished_andesite");
        b.crate(8, 14, 1);
        b.crate(8, 13, 2);
        b.crate(7, 11, 1);
        // red awning B on posts with stone-brick steps
        b.awning(9, 10, 11, 12, 3, 'w');
        b.box(12, 14, 12, 14, 1, "mossy_stone_bricks", "mossy_stone_bricks");
        b.box(12, 13, 12, 13, 1, "mossy_stone_bricks", "mossy_stone_bricks");
        b.box(12, 12, 12, 12, 2, "mossy_stone_bricks", "mossy_stone_bricks");
        b.box(12, 11, 12, 11, 2, "mossy_stone_bricks", "mossy_stone_bricks");
        // grey stone-brick buildings with the white perforated band and red cap rows
        b.house(0, 16, 4, 18, 5, "stone_bricks", "stone_bricks", "", true, true);
        b.house(5, 17, 10, 21, 4, "stone_bricks", "stone_bricks", "e", true, true);
        for (int x = 0; x <= 4; x++) b.p.set(x, top(5), 16, "red_concrete");
        for (int x = 5; x <= 10; x++) b.p.set(x, top(4), 17, "red_concrete");
        for (int y = Y0 + 1; y <= Y0 + 3; y++) b.p.set(5, y, 20, "black_concrete");   // door slit
        b.awning(0, 19, 3, 22, 3, 'w');
        b.crate(4, 21, 1);
        b.crate(4, 20, 2);
        b.crate(4, 19, 1);
        b.planter(0, 23, 1, 24);
        b.ladder(11, 19, 4, "east");
        b.chim.add(new int[]{5, 17, 4});
        b.chim.add(new int[]{10, 21, 4});
        b.awning(6, 22, 10, 25, 3, 's');
        b.crate(11, 24, 1);
        b.crate(11, 23, 2);
        // SW: low stepped brick block with a spruce deck and leaf planter, white / red cubes, two slim brick towers
        b.box(3, 26, 7, 26, 1, "bricks", "bricks");
        b.box(3, 27, 7, 27, 2, "bricks", "bricks");
        b.box(3, 28, 7, 30, 3, "bricks", "bricks");
        b.p.fill(5, top(3), 28, 6, top(3), 29, "spruce_planks");
        b.p.set(7, top(3), 29, "moss_block");
        b.box(0, 28, 1, 29, 2, "white_concrete", "white_concrete");
        b.box(2, 28, 2, 29, 2, "red_concrete", "red_concrete");
        tower(b, 9, 28, 11, 30, 11, 8, 29, "west", "s");
        for (int x : new int[]{9, 11}) for (int y = top(8); y <= top(9); y++) b.p.set(x, y, 28, "black_concrete");   // two slits
        b.house(4, 31, 6, 33, 10, "bricks", "bricks", "", true, true);
        b.p.fill(5, top(11), 31, 5, top(11), 33, "bricks");
        b.mark(5, 31, 5, 33, 11);
        b.ladder(7, 32, 10, "east");
    }

    private void tower(B b, int x0, int z0, int x1, int z1, int h, int lx, int lz, String lface, String eaves) {
        b.house(x0, z0, x1, z1, h, "bricks", "gray_concrete", eaves, true, true);
        for (int x = x0 - 1; x <= x1 + 1; x++) for (int z = z0 - 1; z <= z1 + 1; z++) {
            if (x < 0 || x >= W || z < 0 || z >= D) continue;
            if (x >= x0 && x <= x1 && z >= z0 && z <= z1) continue;
            if (x == lx && z == lz) continue;
            if (b.hg[x][z] > 3) continue;
            b.p.set(x, top(h), z, "gray_concrete");
        }
        b.p.set((x0 + x1) / 2, top(h) + 1, (z0 + z1) / 2, "light_gray_concrete");
        b.ladder(lx, lz, h, lface);
    }

    // ------------------------------------------------------------------ centre plaza

    private void centre(B b) {
        // red-capped brick house: bricks on top, red end rows, eaves on both long sides
        b.house(13, 10, 16, 15, 4, "bricks", "bricks", "ew", true, false);
        for (int x = 13; x <= 16; x++) { b.p.set(x, top(4), 10, "red_concrete"); b.p.set(x, top(4), 15, "red_concrete"); }
        b.chim.add(new int[]{16, 10, 4});
        // red roof D and orange kiosk C share a crate stair
        b.box(19, 9, 21, 11, 3, "bricks", "red_concrete");
        b.awning(18, 13, 21, 15, 3, 'e');
        b.crate(21, 12, 1);
        b.crate(20, 12, 2);
        b.crate(17, 14, 1);
        b.crate(17, 13, 2);
        b.planter(22, 16, 22, 16);
        // low red bench near the spire, red long roof east of it
        b.box(14, 23, 16, 23, 1, "bricks", "red_concrete");
        b.house(18, 18, 20, 23, 4, "bricks", "red_concrete", "w", false, false);
        b.ladder(17, 20, 4, "west");
    }

    // ------------------------------------------------------------------ east side

    private void east(B b) {
        b.house(26, 11, 29, 13, 9, "bricks", "bricks", "w", true, false);
        b.box(29, 14, 29, 20, 9, "bricks", "bricks");
        b.house(26, 21, 29, 23, 9, "bricks", "bricks", "w", true, false);
        for (int z = 14; z <= 16; z++) slate(b, 29, z, 10);                 // black slate cap with two dark windows
        for (int z : new int[]{15, 17, 19}) for (int y = Y0 + 6; y <= Y0 + 7; y++) b.p.set(29, y, z, "black_concrete");
        b.ladder(25, 12, 9, "west");
        b.ladder(25, 22, 9, "west");
        b.chim.add(new int[]{28, 12, 9});
        // white terraces climbing east
        int[] ht = new int[W];
        ht[21] = 1; ht[22] = 2; ht[23] = 3; ht[24] = 3; ht[25] = 4; ht[26] = 4; ht[27] = 4; ht[28] = 4;
        for (int x = 21; x <= 28; x++)
            for (int z = 14; z <= 22; z++) {
                boolean in = (z == 17) || (z >= 18 && x <= 24) || (z <= 16 && x >= 23);
                if (!in) continue;
                if (x >= 25 && z >= 18) continue;   // red roofs there
                b.p.fill(x, Y0 + 1, z, x, top(ht[x]) - 1, z, "stone_bricks");
                b.p.set(x, top(ht[x]), z, "white_concrete");
                b.hg[x][z] = ht[x];
            }
        b.box(25, 18, 28, 20, 4, "bricks", "red_concrete");
        // dark grey box with steps, grey steps
        b.box(22, 23, 24, 25, 3, "gray_concrete", "polished_andesite");
        b.box(18, 26, 21, 26, 1, "mossy_stone_bricks", "mossy_stone_bricks");
        b.box(18, 25, 21, 25, 2, "mossy_stone_bricks", "mossy_stone_bricks");
    }

    // ------------------------------------------------------------------ south end

    private void south(B b) {
        Painter p = b.p;
        // grey bench in two tiers, pink porch with a white strip, brown deck with barrels
        b.box(13, 32, 17, 32, 1, "stone_bricks", "stone_bricks");
        b.box(13, 31, 17, 31, 2, "stone_bricks", "stone_bricks");
        b.box(12, 33, 18, 34, PORCH, "stone_bricks", "pink_concrete");
        for (int x = 13; x <= 17; x++) p.set(x, top(PORCH), 33, "white_concrete");
        b.box(11, 35, 19, 37, 1, "stone_bricks", "light_gray_concrete");   // street-level apron (the brown building is painted on the wall)
        // SE: grey wall buildings (tall tower), black slate corner, stepped brick hat roof
        b.house(26, 26, 29, 33, 10, "stone_bricks", "stone_bricks", "", true, true);
        b.ladder(28, 25, 10, "north");
        for (int x = 26; x <= 29; x++) for (int z = 34; z <= 37; z++) slate(b, x, z, 7);
        p.fill(19, Y0 + 1, 28, 24, top(9), 32, "stone_bricks");
        p.fill(19, top(10), 27, 25, top(10), 32, "bricks");
        p.fill(20, top(11), 28, 24, top(11), 31, "bricks");
        p.fill(21, top(12), 29, 23, top(12), 30, "bricks");
        b.mark(19, 27, 25, 32, 10);
        b.mark(20, 28, 24, 31, 11);
        b.mark(21, 29, 23, 30, 12);
        for (int z = 28; z <= 32; z++) if (z != 30) p.set(18, top(5), z, "spruce_planks");   // balcony ledge on the west face
        for (int x = 19; x <= 24; x++) p.set(x, top(5), 27, "spruce_planks");               // ... and the north face
        b.ladder(18, 30, 10, "west");
    }

    // ------------------------------------------------------------------ spire

    /** Brick base 4 x 4 with a grey cap at h6, 2 x 2 dark shaft to h18, brick tip, redstone torch. */
    private void spire(B b) {
        Painter p = b.p;
        for (int x = 12; x <= 17; x++) for (int z = 16; z <= 21; z++)      // dark cap ring overhanging the base by 1
            if ((x < 13 || x > 16 || z < 17 || z > 20) && !(x == 12 && z == 18) && !(x == 17 && z == 20)) p.set(x, top(6), z, "black_concrete");
        b.box(13, 17, 16, 20, 6, "bricks", "gray_concrete");
        for (int[] w : new int[][]{{13, 19}, {16, 18}, {14, 17}, {15, 20}})
            for (int y = Y0 + 3; y <= Y0 + 4; y++) p.set(w[0], y, w[1], "iron_bars");
        p.fill(14, top(6) + 1, 18, 15, top(18), 19, "black_concrete");
        p.fill(14, top(19), 18, 15, top(21), 19, "bricks");
        p.set(14, top(21) + 1, 18, "redstone_torch");
        b.ladder(12, 18, 6, "west");
    }
}
