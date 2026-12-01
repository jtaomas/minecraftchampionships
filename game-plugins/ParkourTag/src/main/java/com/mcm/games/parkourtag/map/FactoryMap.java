package com.mcm.games.parkourtag.map;

import java.util.List;

/**
 * Factory (MCC 14, the first non-box Parkour Tag arena), recreated from the official Noxcrew MCC 14 update shots
 * (research/mcc_archive/parkour_tag/pt-3/frames/m14_041*_factory_*.jpg), the official render and POV stills
 * (pt-1/frames/parkourtag_factory_*.png, 000044/000046/000049) and Zibly's Factory rebuild.
 *
 * <p>Rebuilt after the owner's playtest ("very buggy"; Stadium is the bar), see AUDIT_factory.md. The layout is a
 * chase course, not a trace: a ring of factory buildings around the yard (loading docks, stepped slate / sand roofs,
 * corner blocks, side buildings), the big orange pipe as a bridge across the middle with the street running under
 * it, an orange arch pipe in each half, and red awnings on white posts with crates as the step-ups from the street.
 * Every high route has a way down and every street has a way up, so there are loops at street, awning and roof level.
 *
 * <p>The geometry is 180-degree symmetric about the yard centre so both teams get the same start; the two halves
 * use different themes (north: slate roof, grey/cyan blocks, red-roof house; south: sand roof, green clock block,
 * teal house). Cages: the loading-bay doors in the middle of the north and south walls, opening onto the dock at
 * awning-roof height (h5), like Stadium's raised start rooms.
 *
 * <p>Heights: the street surface is y {@link #Y0}; "h" is a standing surface at y Y0 + h (feet at Y0 + h + 1).
 * Jumps follow the PtPreview rules: up 1 over at most a 1-block gap, level over at most 2, down over at most 2.
 */
public final class FactoryMap implements PtMap {
    static final int M = 8;
    static final int W = 32, D = 30;
    static final int Y0 = 1;
    static final int WALL = 13;
    static final int ROOF = Y0 + 17;

    private final List<Cage> cages = List.of(
            new Cage(M + 15, Y0 + 6, M - 1, 0, 1, "orange_concrete", "black_concrete"),
            new Cage(M + 16, Y0 + 6, M + D, 0, -1, "orange_concrete", "black_concrete"));

    @Override public String id() { return "factory"; }
    @Override public String displayName() { return "Factory"; }
    @Override public int roundSeconds() { return 35; } // owner 2026-12-01: 35 s (was 40; default is now 45)
    @Override public boolean finished() { return true; }
    @Override public int sizeX() { return W + 2 * M; }
    @Override public int sizeY() { return Y0 + 22; }   // covers the pylon top (Y0 + 20) and the barrier roof
    @Override public int sizeZ() { return D + 2 * M; }
    @Override public List<Cage> cages() { return cages; }
    @Override public int[] playBox() { return new int[]{M, M, M + W - 1, M + D - 1}; }
    @Override public double[] spectator() { return new double[]{M + 16.0, ROOF + 3, M + 15.0, 0, 90}; }
    @Override public boolean pitKeep(int x, int y, int z, String b) {
        boolean outside = x < M || x >= M + W || z < M || z >= M + D;
        return !outside || y <= Y0 + 7;
    }

    /** Corner chamfers: the yard is an octagon (the MCC perimeter steps in at the corners). */
    static boolean cut(int x, int z) {
        int c = 4;
        return x + z < c || (W - 1 - x) + z < c || x + (D - 1 - z) < c || (W - 1 - x) + (D - 1 - z) < c;
    }

    /** One half of the yard, drawn in the north frame and optionally turned 180 degrees about the centre. */
    private static final class Half {
        final Painter p;
        final boolean rot;
        final boolean north;

        Half(Painter p, boolean rot) { this.p = p; this.rot = rot; this.north = !rot; }

        void set(int x, int y, int z, String b) {
            if (!rot) { p.set(x, y, z, b); return; }
            p.set(W - 1 - x, y, D - 1 - z, turn(b));
        }

        static String turn(String b) {
            if (!b.contains("facing=")) return b;
            return b.replace("facing=north", "facing=X").replace("facing=south", "facing=north").replace("facing=X", "facing=south")
                    .replace("facing=east", "facing=X").replace("facing=west", "facing=east").replace("facing=X", "facing=west");
        }

        void fill(int x0, int y0, int z0, int x1, int y1, int z1, String b) {
            for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
                for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
                    for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
                        if (!cut(x, z)) set(x, y, z, b);
        }

        /** Solid building: body from the street up, roof layer at h. Window band on the street faces when tall. */
        void block(int x0, int z0, int x1, int z1, int h, String body, String roof, String window) {
            fill(x0, Y0 + 1, z0, x1, Y0 + h - 1, z1, body);
            fill(x0, Y0 + h, z0, x1, Y0 + h, z1, roof);
            if (window == null || h < 4) return;
            for (int x = x0; x <= x1; x++)
                for (int z = z0; z <= z1; z++) {
                    boolean edge = x == x0 || x == x1 || z == z0 || z == z1;
                    boolean wallSide = x == 0 || x == W - 1 || z == 0;
                    if (edge && !wallSide && !cut(x, z) && Math.floorMod(x + z, 3) != 0) set(x, Y0 + h - 2, z, window);
                }
        }

        /** Red awning (MCC: red slab roof on a thin white post). One-block roof at h, post under (px, pz). */
        void awning(int x0, int z0, int x1, int z1, int h, int px, int pz) {
            fill(x0, Y0 + h, z0, x1, Y0 + h, z1, "red_concrete");
            if (px >= 0) fill(px, Y0 + 1, pz, px, Y0 + h - 1, pz, "white_concrete");
        }

        /** Crate stack, h 1 or 2 (spruce body, barrel lid). */
        void crate(int x, int z, int h) {
            fill(x, Y0 + 1, z, x, Y0 + h - 1, z, "spruce_planks");
            set(x, Y0 + h, z, "barrel[facing=up,open=false]");
        }

        /** White vent box with a red top (the MCC "pads"), h 2. */
        void ventBox(int x, int z, int h) {
            fill(x, Y0 + 1, z, x, Y0 + h - 1, z, "white_concrete");
            set(x, Y0 + h, z, "red_concrete");
        }

        /** Ladder from the street to the roof level h; the block behind it must be solid all the way. */
        void ladder(int x, int z, String facing, int h) {
            for (int y = Y0 + 1; y <= Y0 + h; y++) set(x, y, z, "ladder[facing=" + facing + "]");
        }
    }

    @Override
    public void generate(BlockSink sink) {
        Painter p = new Painter(sink, M);
        floor(p);
        enclosure(p);
        for (boolean rot : new boolean[]{false, true}) half(new Half(p, rot));
        pipe(p);
        for (Cage c : cages) {
            for (int l = -3; l <= 3; l++) for (int d = 0; d <= Cage.DEPTH + 1; d++) {
                int[] a = c.at(l, d, 0);
                for (int y = 0; y < a[1] - 1; y++) sink.set(a[0], y, a[2], "stone_bricks");
            }
            c.build(sink);
            // yellow / black loading-bay frame around the door (reference: hazard-check bay frames)
            for (int l = -3; l <= 3; l++) for (int dy = 0; dy <= Cage.HEIGHT; dy++) {
                if (Math.abs(l) != 3 && dy != Cage.HEIGHT) continue;
                int[] a = c.at(l, 0, dy);
                sink.set(a[0], a[1], a[2], Math.floorMod(l + dy, 2) == 0 ? "yellow_concrete" : "black_concrete");
            }
        }
        containment(p);
    }

    private void floor(Painter p) {
        p.fill(0, 0, 0, W - 1, Y0 - 1, D - 1, "stone");
        for (int x = 0; x < W; x++)
            for (int z = 0; z < D; z++) {
                int hsh = Math.floorMod(x * 29 + z * 13, 9);
                String b = hsh == 0 ? "andesite" : (hsh == 1 ? "smooth_stone" : "light_gray_concrete");
                if (hsh >= 2 && (x % 6 == 0 || z % 6 == 0)) b = "polished_andesite";   // paving seams
                p.set(x, Y0, z, b);
            }
    }

    /** Stone-brick facade walls (blue banner bands north/south, green west, grey windows east); corners solid. */
    private void enclosure(Painter p) {
        int h = Y0 + WALL;
        for (int x = -2; x <= W + 1; x++)
            for (int z = -2; z <= D + 1; z++) {
                boolean inside = x >= 0 && x < W && z >= 0 && z < D && !cut(x, z);
                if (!inside) p.fill(x, 0, z, x, h, z, "stone_bricks");
            }
        for (int x = 0; x < W; x++) for (int z = 0; z < D; z++) if (cut(x, z)) p.set(x, h, z, "light_gray_concrete");
        for (int x = 0; x < W; x++)
            for (int y = Y0 + 7; y <= Y0 + 10; y++) {
                p.set(x, y, -1, "blue_concrete");
                p.set(x, y, D, "blue_concrete");
            }
        for (int z = 0; z < D; z++)
            for (int y = Y0 + 7; y <= Y0 + 12; y++) {
                p.set(-1, y, z, "green_concrete");
                if (y <= Y0 + 10) p.set(W, y, z, z % 4 == 1 ? "black_stained_glass" : "light_gray_concrete");
            }
        // MCC lettering on the green west wall, above every building (the north / south walls hold the bay doors)
        p.text("MCC", -1, Y0 + 12, 23, 0, -1, "white_concrete", null);
        // the blue pylon landmark, built into the east wall above the wall top (outside the play area)
        p.fill(W + 1, Y0 + 1, 14, W + 2, Y0 + 20, 15, "white_concrete");
        p.fill(W, Y0 + WALL + 1, 13, W, Y0 + 20, 16, "blue_concrete");
        p.fill(W, Y0 + 20, 12, W + 2, Y0 + 20, 17, "orange_concrete");
    }

    /**
     * The giant orange pipe: a 2-wide bridge across the yard (z 14-15) at h5, the street runs underneath (3 high).
     * It enters both side walls. Two orange risers with ladders and two white posts hold it up.
     */
    private void pipe(Painter p) {
        for (int x = 0; x < W; x++) {
            boolean flange = x % 6 == 3;
            for (int z = 14; z <= 15; z++) {
                p.set(x, Y0 + 4, z, flange ? "orange_terracotta" : "orange_concrete");
                p.set(x, Y0 + 5, z, flange ? "orange_terracotta" : "orange_concrete");
            }
        }
        // risers (orange pipe columns, ladder on the street side) and white posts, point-symmetric
        p.fill(15, Y0 + 1, 14, 15, Y0 + 3, 14, "orange_terracotta");
        p.fill(16, Y0 + 1, 15, 16, Y0 + 3, 15, "orange_terracotta");
        for (int y = Y0 + 1; y <= Y0 + 5; y++) {
            p.set(15, y, 13, "ladder[facing=north]");
            p.set(16, y, 16, "ladder[facing=south]");
        }
        p.fill(7, Y0 + 1, 14, 7, Y0 + 3, 14, "white_concrete");
        p.fill(24, Y0 + 1, 15, 24, Y0 + 3, 15, "white_concrete");
    }

    /** One half (north frame: z 0..13). The south half is the same geometry turned 180 degrees, other theme. */
    private void half(Half t) {
        boolean n = t.north;
        String roofStep = n ? "polished_deepslate" : "cut_sandstone";
        String bodyStep = n ? "deepslate_tiles" : "smooth_sandstone";
        String cornerBody = n ? "stone_bricks" : "green_concrete";
        String cornerRoof = n ? "light_gray_concrete" : "green_terracotta";
        String houseBody = n ? "white_concrete" : "white_concrete";
        String houseRoof = n ? "red_terracotta" : "cyan_terracotta";
        String sideBody = n ? "cyan_concrete" : "light_gray_concrete";
        String sideRoof = n ? "light_gray_concrete" : "stone_bricks";
        String sideWin = n ? "black_stained_glass" : "cyan_stained_glass";
        String westBody = n ? "white_concrete" : "cyan_concrete";

        // ---- ring: dock, wings, stepped roof, corner block, side buildings
        // loading dock in front of the cage (h5), hazard face
        t.block(12, 0, 18, 1, 5, "stone_bricks", "polished_andesite", null);
        for (int x = 12; x <= 18; x++) for (int y = Y0 + 1; y <= Y0 + 4; y++)
            t.set(x, y, 1, Math.floorMod(x + y, 2) == 0 ? "yellow_concrete" : "black_concrete");
        // west wing shelf (h4) and the house (h4) in the corner
        t.block(9, 0, 11, 1, 4, "stone_bricks", "polished_andesite", null);
        t.block(0, 0, 8, 5, 4, houseBody, houseRoof, "black_stained_glass");
        // yellow awning on the house's yard face, crate steps up to it
        t.fill(4, Y0 + 3, 6, 7, Y0 + 3, 6, "yellow_concrete");
        t.crate(5, 8, 1);
        t.crate(5, 7, 2);
        // west building with vent dots (h5), on the side wall
        t.block(0, 6, 2, 12, 5, westBody, "light_gray_concrete", null);
        for (int z = 7; z <= 12; z += 2) t.set(2, Y0 + 3, z, "light_gray_concrete");
        t.ladder(3, 10, "east", 5);
        // stepped roof rising east from the dock (h5 -> h7), z 0..4
        int[] stepH = {5, 5, 6, 6, 7, 7, 7};
        for (int i = 0; i < stepH.length; i++) {
            int x = 19 + i;
            t.fill(x, Y0 + 1, 0, x, Y0 + stepH[i] - 1, 4, bodyStep);
            t.fill(x, Y0 + stepH[i], 0, x, Y0 + stepH[i], 4, roofStep);
        }
        t.ladder(24, 5, "south", 7);
        // corner block (h7): north grey with cyan strip and fan vent, south green with clock faces
        t.block(26, 0, 31, 6, 7, cornerBody, cornerRoof, n ? "cyan_concrete" : "white_concrete");
        t.ladder(27, 7, "south", 7);
        if (n) {
            t.fill(28, Y0 + 8, 1, 30, Y0 + 8, 3, "chiseled_stone_bricks");
            t.set(29, Y0 + 8, 2, "iron_block");
        } else {
            for (int[] c : new int[][]{{27, 3}, {30, 2}}) {   // clock faces on the roof
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                    t.set(c[0] + dx, Y0 + 7, c[1] + dz, (dx == 0 && dz == 0) ? "black_concrete" : "white_concrete");
            }
        }
        // side building off the wall (h6), the street goes round it (x 31 alley, z 7-8 and z 13)
        t.block(27, 9, 30, 12, 6, sideBody, sideRoof, sideWin);
        t.ladder(26, 10, "west", 6);

        // ---- yard: workshop, awnings, arch pipe, crates
        // workshop (h4) with a ladder; the house jumps to it, it jumps to the awning by the pipe
        t.block(8, 7, 11, 10, 4, "polished_andesite", "light_gray_concrete", "black_stained_glass");
        t.ladder(12, 9, "east", 4);
        t.awning(10, 12, 11, 12, 4, 10, 12);
        // awnings below the dock: drop from the dock, hop across to the stepped roof
        t.awning(13, 3, 14, 4, 3, 13, 3);
        t.awning(16, 4, 17, 5, 4, 17, 5);
        t.crate(12, 6, 1);
        t.ventBox(13, 6, 2);
        // orange arch pipe over the street (h5): stepped roof -> arch -> big pipe
        t.fill(21, Y0 + 5, 6, 22, Y0 + 5, 11, "orange_concrete");
        t.fill(21, Y0 + 1, 6, 22, Y0 + 4, 6, "orange_terracotta");
        t.fill(21, Y0 + 1, 11, 22, Y0 + 4, 11, "orange_terracotta");
        // the red/white box in the middle of the yard (h6): ladder up, catwalk to the big pipe, drops to the awnings
        t.block(14, 8, 16, 10, 6, "white_concrete", "red_concrete", "black_stained_glass");
        t.ladder(17, 9, "east", 6);
        t.fill(13, Y0 + 5, 11, 14, Y0 + 5, 13, "polished_andesite");
        // leaf bush and crates in the east yard: crate -> vent box -> awning -> big pipe
        t.fill(24, Y0 + 1, 9, 25, Y0 + 2, 10, "oak_leaves[persistent=true]");
        t.crate(24, 11, 1);
        t.crate(19, 8, 1);
        t.crate(19, 9, 2);
        t.ventBox(19, 10, 3);
        t.awning(19, 12, 20, 12, 4, 20, 12);
        // hazard tape on the street
        for (int x = 3; x <= 6; x++) t.set(x, Y0, 12, Math.floorMod(x, 2) == 0 ? "yellow_concrete" : "black_concrete");
        if (!n) for (int x = 13; x <= 16; x++) t.set(x, Y0, 2, Math.floorMod(x, 2) == 0 ? "yellow_concrete" : "black_concrete");
    }

    private void containment(Painter p) {
        for (int x = -1; x <= W; x++)
            for (int z = -1; z <= D; z++) {
                boolean ring = x == -1 || x == W || z == -1 || z == D;
                if (ring) p.fill(x, Y0 + WALL + 1, z, x, ROOF, z, "barrier");
                p.set(x, ROOF, z, "barrier");
            }
    }
}
