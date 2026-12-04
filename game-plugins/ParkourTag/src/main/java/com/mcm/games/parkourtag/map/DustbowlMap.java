package com.mcm.games.parkourtag.map;

import java.util.List;

/**
 * The Dustbowl (MCC 21+), recreated from the MCC 21 stills (research/mcc_archive/parkour_tag/pt-2/frames/0222*..0229*,
 * dustbowl_wiki_render.png) and the Noxcrew MCC 21 update flyover (pt-3/frames/u21_*): a street pit inside a stadium.
 *
 * <p>v3 (rewrite 2026-12-04, DUSTBOWL_FIXLIST.md): grey/white stadium with sky-blue glass and red/white checker stands,
 * blue billboard field, a teal chamfered pit rim with black stepped inner stands, terracotta street with sunken mud
 * pits, white vent posts, oak crates, chains between stone-brick pillars, black arch entrances with red columns and
 * blue stairs, the orange kiosk (runner start room, iron-bar window), the black-brick shop and the gate. Pit 32 x 36.
 *
 * <p>Orientation: north (az 0) = commentary booth end, west = PARKOUR TAG billboard, east = MCC logo.
 * Route colour language (MCC): teal/cyan = keep going (stairs, steps), purple/blue/pink toy blocks = jump,
 * oak planks = safe ledge / bridge. (ax, az) are pit coordinates; h = standing height above the street.
 */
public final class DustbowlMap implements PtMap {
    static final int M = 12;          // margin around the pit (walls + stands)
    static final int W = 32, D = 36;  // pit size
    static final int Y0 = 3;          // street surface block; feet stand at Y0 + 1 (mud pits sink to Y0 - 3)
    static final int RIM = 3;         // rim ledge height (standing height above the street)
    static final int CX = 16;         // cage door centre (ax)
    static final int BACK = 12;       // distance of the stadium back wall from the pit

    private static final String BRICK = "polished_blackstone_bricks";
    private static final String TEAL = "cyan_terracotta";
    private static final String RIM_TEAL = "prismarine_bricks"; // the bright mint-teal rim band (022412 crop)
    private static final String GO = "cyan_concrete";
    private static final String DARK = "deepslate_tiles";
    private static final String DARK2 = "polished_deepslate";
    private static final String LIGHT_BRICK = "stone_bricks";
    private static final String PLANK = "oak_planks";
    private static final String LAMP = "sea_lantern";
    private static final String BARS = "iron_bars";

    /** The runners' start rooms are the two orange kiosks (022312, 022316): NE for cage A, its point mirror SW for cage B. */
    private final List<Cage> cages = List.of(kioskCage(false), kioskCage(true));

    private static int kx(int ax, boolean mir) { return mir ? mx(ax) : ax; }
    private static int kz(int az, boolean mir) { return mir ? mz(az) : az; }

    private static Cage kioskCage(boolean mir) {
        List<int[]> door = new java.util.ArrayList<>();
        for (int x = 23; x <= 24; x++) for (int y = 1; y <= 3; y++) door.add(new int[]{M + kx(x, mir), Y0 + y, M + kz(6, mir)});
        List<int[]> carpet = new java.util.ArrayList<>();
        for (int x = 23; x <= 24; x++) for (int z = 3; z <= 5; z++) carpet.add(new int[]{M + kx(x, mir), Y0 + 1, M + kz(z, mir)});
        int[] sign = {M + kx(24, mir), Y0 + 2, M + kz(4, mir)};
        int[][] sp = {{24, 4}, {23, 4}, {24, 3}, {23, 3}, {23, 5}};
        List<double[]> spawns = new java.util.ArrayList<>();
        for (int[] c : sp) spawns.add(new double[]{M + kx(c[0], mir) + 0.5, Y0 + 1, M + kz(c[1], mir) + 0.5});
        return new Cage(M + kx(23, mir), Y0 + 1, M + kz(6, mir), 0, mir ? -1 : 1, "orange_terracotta", "white_concrete",
                new Cage.Custom(door, carpet, sign, spawns));
    }

    @Override public String id() { return "dustbowl"; }
    @Override public String displayName() { return "The Dustbowl"; }
    // owner 2026-12-04: no own hunt length any more; every map uses the 60 s default
    @Override public boolean finished() { return true; }
    @Override public int sizeX() { return W + 2 * M; }
    @Override public int sizeY() { return Y0 + 36; }
    @Override public int sizeZ() { return D + 2 * M; }
    @Override public List<Cage> cages() { return cages; }
    @Override public int[] playBox() { return new int[]{M, M, M + W - 1, M + D - 1}; }
    @Override public double[] spectator() { return new double[]{M + 16.0, Y0 + 22, M + 18.0, 0, 90}; }
    @Override public boolean pitKeep(int x, int y, int z, String block) { return y <= Y0 + 11; }

    /** Top block y for a standing height h above the street. */
    private static int top(int h) { return Y0 + h; }

    @Override
    public void generate(BlockSink sink) {
        Painter p = new Painter(sink, M);
        street(p);
        surround(p);
        rim(p);
        pits(p);
        // north half
        shop(p);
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
        // south half
        southBlock(p);
        toyStair(p);
        ventPosts(p);
        gates(p);
        containment(p);
        for (Cage c : cages) c.build(sink);
    }

    // ------------------------------------------------------------------ helpers

    /** Solid column block (ax0..ax1, az0..az1) from the street up to standing height h. */
    private static void col(Painter p, int ax0, int az0, int ax1, int az1, int h, String mat) {
        p.fill(ax0, Y0 + 1, az0, ax1, top(h), az1, mat);
    }

    /** Point mirror through the pit centre (the layout is balanced this way for the two cages). */
    private static int mx(int ax) { return W - 1 - ax; }
    private static int mz(int az) { return D - 1 - az; }

    private static int rectDist(int x, int z) { return Math.max(Math.max(-x, x - (W - 1)), Math.max(-z, z - (D - 1))); }

    /** Distance outside the chamfered pit: 0 or less = pit (street or rim ledge), 1 = the wall next to it. */
    private static int oct(int x, int z) {
        int s = Math.min(Math.min(x + z, (W - 1 - x) + z), Math.min(x + (D - 1 - z), (W - 1 - x) + (D - 1 - z)));
        return Math.max(rectDist(x, z), Math.floorDiv(3 - s, 2));
    }

    private static boolean inRect(int x, int z) { return x >= 0 && x < W && z >= 0 && z < D; }

    /** Rim ledge cell: the border of the rectangle with its 3x3 corners cut into a diagonal staircase. */
    private static boolean isRim(int x, int z) {
        if (!inRect(x, z)) return false;
        int dx = Math.min(x, W - 1 - x), dz = Math.min(z, D - 1 - z);
        return ((dx == 0 || dz == 0) && dx + dz >= 2) || (dx == 1 && dz == 1);
    }

    // ------------------------------------------------------------------ ground, rim, stadium

    private void street(Painter p) {
        p.fill(0, 0, 0, W - 1, Y0 - 1, D - 1, "terracotta");
        // worn street (every close frame): darker brown packed-mud patches and a few lighter orange strips
        for (int x = 0; x < W; x++)
            for (int z = 0; z < D; z++) {
                int h = Math.floorMod((x / 2) * 31 + (z / 2) * 17 + (x / 2) * (z / 2) * 7 + (x + z) % 3, 20);
                String b = h < 3 ? "brown_terracotta" : h < 5 ? "orange_terracotta" : "terracotta";
                if (Math.floorMod(x * 13 + z * 29 + (x / 3) * (z / 3), 23) == 0) b = "brown_terracotta";
                p.set(x, Y0, z, b);
            }
    }

    /** One-block teal rim ledge at h3 with chamfered corners (022412, 022648, 022632). */
    private void rim(Painter p) {
        for (int x = 0; x < W; x++)
            for (int z = 0; z < D; z++) {
                if (!isRim(x, z)) continue;
                p.fill(x, Y0, z, x, top(RIM) - 1, z, BRICK);
                p.set(x, top(RIM), z, RIM_TEAL);
            }
    }

    /**
     * Everything outside the pit by distance d from the chamfered pit: d1-2 the pit wall (teal top, banded faces),
     * d3-5 black stepped inner stands with an iron railing, d6-11 red/white checker seats, then the grey back wall
     * with sky-blue glass and a blue stripe. Corners follow the chamfer.
     */
    private void surround(Painter p) {
        int lo = -BACK, hiX = W - 1 + BACK, hiZ = D - 1 + BACK;
        for (int x = lo; x <= hiX; x++)
            for (int z = lo; z <= hiZ; z++) {
                int d = oct(x, z);
                if (d < 1) continue;
                int sd = stadDist(x, z);
                if (sd > BACK) continue;                      // cut corner of the stadium (stepped diagonal)
                if (sd >= BACK) { backWall(p, x, z); continue; }
                if (d <= 5) {
                    int topY = d <= 2 ? Y0 + 9 : Y0 + 7 + d;
                    p.fill(x, 0, z, x, topY, z, BRICK);
                    p.set(x, topY, z, d <= 2 ? RIM_TEAL : (d == 4 ? DARK2 : DARK));
                    if (d == 5) p.set(x, topY + 1, z, BARS);
                } else {
                    int r = Math.min(d, 11) - 6;
                    int topY = Y0 + 12 + r;
                    p.fill(x, Y0 + 4, z, x, topY - 1, z, "light_gray_concrete");
                    p.set(x, topY, z, seat(x, z));
                    if (r <= 4 && Math.floorMod(x * 5 + z * 3, 11) == 0) p.set(x, topY + 1, z, mascot(x, z));   // mascot heads on the stands (0331, 022508)
                }
            }
        // pit faces (022412 left, u21_0335, wiki top): black brick with slab ribs, only two white stripes per long wall,
        // blue / grey stripes on the N and S faces
        for (int z = 2; z <= D - 3; z++) {
            boolean white = (z >= 3 && z <= 9) || (z >= 24 && z <= 30);
            for (int y = Y0 + 4; y <= Y0 + 8; y++) {
                String b = (y - Y0) % 2 == 0 ? BRICK : "polished_blackstone_brick_slab[type=top]";
                if (white && y >= Y0 + 6 && y <= Y0 + 7) b = "white_concrete";
                p.set(-1, y, z, b); p.set(W, y, z, b);
            }
        }
        for (int x = 2; x <= W - 3; x++)
            for (int y = Y0 + 4; y <= Y0 + 8; y++) {
                String b = (y - Y0) % 2 == 0 ? BRICK : "polished_blackstone_brick_slab[type=top]";
                if (y == Y0 + 6) b = "blue_concrete";
                if (y == Y0 + 8) b = "gray_concrete";
                p.set(x, y, -1, b); p.set(x, y, D, b);
            }
        // camera discs: a 3x3 black disc with a red dot (0335 left, 022316)
        for (int z : new int[]{5, 13, 22, 30}) { disc(p, -1, Y0 + 6, z, 1, 0); disc(p, W, Y0 + 6, z + 1, -1, 0); }
        for (int x : new int[]{5, 10, 22, 27}) { disc(p, x, Y0 + 6, -1, 0, 1); disc(p, x + 1, Y0 + 6, D, 0, -1); }
        // hedges on the teal ledge (022412 left and top, 022648)
        for (int[] h : new int[][]{{-2, 5}, {-2, 6}, {-2, 7}, {-2, 12}, {-2, 13}, {-2, 14}, {-2, 20}, {-2, 21}, {-2, 22}})
            p.set(h[0], Y0 + 10, h[1], "oak_leaves[persistent=true]");
        for (int[] h : new int[][]{{6, -2}, {7, -2}, {8, -2}, {23, -2}, {24, -2}, {25, -2}})
            p.set(h[0], Y0 + 10, h[1], "oak_leaves[persistent=true]");
        furniture(p);
    }

    /** Stadium distance: the pit-aligned rectangle distance, with the corners cut diagonally (about 8 blocks). */
    private static int stadDist(int x, int z) {
        int ox = Math.max(0, Math.max(-x, x - (W - 1))), oz = Math.max(0, Math.max(-z, z - (D - 1)));
        return Math.max(Math.max(ox, oz), (3 * (ox + oz) + 3) / 4);
    }

    /** Black camera disc with a red centre on a wall plane; (nx, nz) is the wall's outward-facing direction into the pit. */
    private void disc(Painter p, int ax, int cy, int az, int nx, int nz) {
        for (int a = -1; a <= 1; a++)
            for (int b = -1; b <= 1; b++) {
                int x = ax + (nx != 0 ? 0 : a), z = az + (nz != 0 ? 0 : a);
                p.set(x, cy + b, z, a == 0 && b == 0 ? "red_concrete" : "black_concrete");
            }
    }

    private static String seat(int x, int z) {
        if (Math.floorMod(x * 7 + z * 13, 17) == 0) return new String[]{"lime_wool", "yellow_wool", "purple_wool"}[Math.floorMod(x + z, 3)];
        int sec = Math.floorMod(Math.floorDiv(x + 40, 8) + Math.floorDiv(z + 40, 9), 3);
        if (sec == 1) return ((x / 2 + z / 2) & 1) == 0 ? "light_gray_concrete" : "white_concrete";   // grey / white diagonal sector
        if (sec == 2 && ((x + z) & 3) != 0) return ((x / 2) & 1) == 0 ? "blue_concrete" : "white_concrete"; // navy stripe sector
        return ((x + z) & 1) == 0 ? "red_concrete" : "white_concrete";
    }

    private static String mascot(int x, int z) {
        String[] c = {"lime_concrete", "lime_concrete", "yellow_concrete", "lime_concrete", "light_blue_concrete", "magenta_concrete"};
        return c[Math.floorMod(x + 2 * z, c.length)];
    }

    private void backWall(Painter p, int x, int z) {
        p.fill(x, Y0 + 4, z, x, Y0 + 11, z, "light_gray_concrete");
        for (int yy = 0; yy <= 10; yy++) {
            String b = yy <= 2 ? "light_gray_concrete" : yy <= 5 ? "light_blue_stained_glass" : yy == 6 ? "blue_concrete" : yy <= 8 ? "white_concrete" : yy == 9 ? "light_blue_stained_glass" : "smooth_stone";
            p.set(x, Y0 + 12 + yy, z, b);
        }
    }

    /** Standing-slope top block y of a stand cell (west/east stands, d = 6..11). */
    private static int standTop(int d) { return Y0 + 12 + Math.min(d, 11) - 6; }

    /** Stadium furniture: lettering laid onto the stepped W/E stands, the UFO commentary booth with its two red banners. */
    private void furniture(Painter p) {
        // west stand: blue field with white block letters laid on the slope (022632, 022640), rows 7..12 west of the pit
        for (int x = -11; x <= -6; x++)
            for (int z = -3; z <= D + 2; z++) p.set(x, standTop(-x), z, "blue_concrete");
        int[] rows = {0, 1, 2, 3, 4, 6};   // the 7-row glyph squeezed onto the 6 stand rows
        slopeText(p, "PARKOUR", 37, -1, -11, 1, rows, "white_concrete", true);
        // east stand: yellow field with the MCC letters (022632 top right, 022420)
        for (int x = W + 5; x <= W + 10; x++)
            for (int z = -3; z <= D + 2; z++) p.set(x, standTop(x - (W - 1)), z, "yellow_concrete");
        slopeText(p, "MCC", 9, 1, W + 10, -1, rows, "white_concrete", false);
        booth(p);
    }

    /** Letters on a stand slope: row k of the glyph sits on x = x0 + dxRow * k, columns advance along z by dz. */
    private void slopeText(Painter p, String t, int z0, int dz, int x0, int dxRow, int[] rows, String ink, boolean west) {
        int col = 0;
        for (char ch : t.toCharArray()) {
            String[] g = Painter.glyph(ch);
            for (int k = 0; k < rows.length; k++)
                for (int c = 0; c < 5; c++)
                    if (g[rows[k]].charAt(c) == '#') {
                        int x = x0 + dxRow * k, z = z0 + dz * (col + c);
                        int d = west ? -x : x - (W - 1);
                        p.set(x, standTop(d) + 1, z, ink);
                    }
            col += 6;
        }
    }

    /**
     * Commentary booth (022632, 022640, 022220): a round UFO disc with a red/white rim over the north stands, a glass-fronted
     * pod with a wood bar and red door, grey X braces out to the stand corners, and two vertical red MCC banners flanking a
     * blue / white window tower.
     */
    private void booth(Painter p) {
        int cx = CX, cz = -8, by = Y0 + 18, R = 8;
        for (int x = cx - R; x <= cx + R; x++)
            for (int z = -BACK; z <= -3; z++) {
                double r = Math.sqrt((x - cx) * (x - cx) + (z - cz) * (z - cz));
                if (r > R) continue;
                boolean rim = r > R - 1.5;
                p.set(x, by, z, rim ? (((x + z) & 1) == 0 ? "red_concrete" : "white_concrete") : (((x + z) & 1) == 0 ? "white_concrete" : "black_concrete"));
                if (rim) p.set(x, by + 1, z, ((x + z) & 1) == 0 ? "white_concrete" : "red_concrete");
                if (r <= R - 2) p.set(x, by - 1, z, "light_gray_concrete");
                if (r <= R - 4) p.set(x, by - 2, z, "gray_concrete");
            }
        // pod: white walls, glass front, red door, wood bar, quartz roof with a red/white fringe
        p.walls(cx - 4, by + 1, -BACK, cx + 4, by + 3, -6, "white_concrete");
        p.fill(cx - 3, by + 2, -6, cx + 3, by + 2, -6, "light_blue_stained_glass");
        p.fill(cx - 3, by + 3, -6, cx + 3, by + 3, -6, "light_blue_stained_glass");
        p.fill(cx, by + 1, -6, cx, by + 2, -6, "red_concrete");
        p.fill(cx - 2, by + 1, -8, cx + 2, by + 1, -8, "oak_planks");
        p.fill(cx - 4, by + 4, -BACK, cx + 4, by + 4, -6, "smooth_quartz");
        for (int x = cx - 4; x <= cx + 4; x++) p.set(x, by + 4, -5, ((x + cx) & 1) == 0 ? "red_concrete" : "white_concrete");
        // two red banners with M C C stacked top to bottom, blue / white window tower between them
        int zb = -11;
        for (int[] bx : new int[][]{{cx - 6, cx - 2}, {cx + 2, cx + 6}}) {
            p.fill(bx[0], by + 5, zb, bx[1], by + 17, zb, "red_concrete");
            String[][] gl = {{"#.#", "###", "#.#"}, {"###", "#..", "###"}, {"###", "#..", "###"}};
            for (int k = 0; k < 3; k++)
                for (int r = 0; r < 3; r++)
                    for (int c = 0; c < 3; c++)
                        if (gl[k][r].charAt(c) == '#') p.set(bx[0] + 1 + c, by + 16 - k * 4 - r, zb + 1, "white_concrete");
        }
        p.fill(cx - 1, by + 5, zb, cx + 1, by + 17, zb, "blue_concrete");
        p.fill(cx - 1, by + 5, zb - 1, cx + 1, by + 17, zb - 1, "blue_concrete");
        for (int y = by + 10; y <= by + 16; y += 2) { p.set(cx - 1, y, zb + 1, "white_concrete"); p.set(cx, y, zb + 1, "black_concrete"); p.set(cx + 1, y, zb + 1, "white_concrete");
            p.set(cx - 1, y + 1, zb + 1, "black_concrete"); p.set(cx, y + 1, zb + 1, "white_concrete"); p.set(cx + 1, y + 1, zb + 1, "black_concrete"); }
        // X lattice braces from the disc to the stand corners
        for (int i = 0; i <= 8; i++)
            for (int s : new int[]{-1, 1}) {
                int x = cx + s * (R + i);
                p.set(x, by + 1 + i, zb + 1, "light_gray_concrete");
                p.set(x, by + 9 - i, zb + 1, "light_gray_concrete");
            }
    }

    // ------------------------------------------------------------------ sunken mud pits

    /**
     * A stepped mud pit (u21_0335 right, u21_0331 bottom): the outer ring is a terracotta step one block below the street,
     * the next ring one more, down to a packed-mud floor (maxDepth blocks below the street surface).
     */
    private void pit(Painter p, int x0, int z0, int x1, int z1, int maxDepth) {
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                int ring = Math.min(Math.min(x - x0, x1 - x), Math.min(z - z0, z1 - z));
                int dd = Math.min(ring + 1, maxDepth);
                p.fill(x, Y0 - dd + 1, z, x, Y0, z, "air");
                p.set(x, Y0 - dd, z, dd == maxDepth ? "packed_mud" : "terracotta");
            }
    }

    private void pits(Painter p) {
        pit(p, 20, 29, 24, 33, 3);   // south, right of the gate: 3 steps down
        pit(p, 2, 2, 5, 6, 2);       // north-west corner
        pit(p, 2, 26, 5, 28, 2);     // west, south of the louver
        // white vent post with ice cap standing on the floor of the south pit (u21_0335, wiki render bottom right)
        p.set(22, Y0 - 2, 31, "polished_blackstone"); p.set(22, Y0 - 1, 31, "white_concrete");
    }

    // ------------------------------------------------------------------ north half

    /**
     * NW shop: a solid black-brick building h5 (walls 2 thick on the west and south, 2-wide doors), yellow interior lining,
     * checker floor, grey stone-brick counter with a white vent box, two columns of oak barrels, blue screen in a black frame,
     * and a roof of black beams with yellow / black hazard stripes (022508, 022320, 022412 top). Toy steps up from the south.
     */
    private void shop(Painter p) {
        // shell: x6..12, z1..6, walls Y0+1..Y0+4, roof Y0+5
        for (int x = 6; x <= 12; x++)
            for (int z = 1; z <= 6; z++) {
                boolean wall = x <= 7 || x == 12 || z <= 1 || z >= 5;
                if (wall) p.fill(x, Y0 + 1, z, x, Y0 + 4, z, BRICK);
                else p.fill(x, Y0 + 1, z, x, Y0 + 4, z, "air");
                p.set(x, Y0, z, wall ? BRICK : ((x + z) % 2 == 0 ? "white_concrete" : "black_concrete"));
                // roof: black beams with yellow hazard stripes on top
                p.set(x, top(5), z, ((x + z) / 2) % 2 == 0 ? "yellow_concrete" : "black_concrete");
            }
        p.clear(6, Y0 + 1, 3, 7, Y0 + 3, 4);            // west door, 2 wide
        p.clear(10, Y0 + 1, 5, 11, Y0 + 3, 6);          // south door, 2 wide
        for (int x = 6; x <= 7; x++) for (int z = 3; z <= 4; z++) p.set(x, Y0, z, (x + z) % 2 == 0 ? "white_concrete" : "black_concrete");
        for (int x = 10; x <= 11; x++) for (int z = 5; z <= 6; z++) p.set(x, Y0, z, (x + z) % 2 == 0 ? "white_concrete" : "black_concrete");
        p.fill(8, Y0 + 1, 2, 11, Y0 + 4, 2, "yellow_concrete");        // yellow lining on the back wall
        p.fill(12, Y0 + 2, 3, 12, Y0 + 3, 3, BARS);                    // iron-bar window onto the east street
        // grey stone-brick counter with a white vent box on its corner
        p.fill(8, Y0 + 1, 4, 9, Y0 + 1, 4, LIGHT_BRICK);
        p.set(9, Y0 + 2, 4, "white_concrete"); p.set(9, Y0 + 3, 4, "iron_bars");
        // two columns of oak barrels, 2 high
        for (int z : new int[]{2, 3}) for (int y = 1; y <= 2; y++) p.set(10, Y0 + y, z, "barrel[facing=up]");
        // blue screen in a black frame on the yellow wall
        p.fill(8, Y0 + 2, 2, 9, Y0 + 4, 2, "black_concrete");
        p.fill(8, Y0 + 3, 2, 9, Y0 + 3, 2, "blue_concrete");
        // white awning over the south door
        p.fill(10, Y0 + 4, 7, 11, Y0 + 4, 7, "white_concrete");
        // toy steps up to the roof from the south
        String[] c = {"blue_wool", "purple_wool", "blue_wool", "purple_wool"};
        for (int k = 0; k < 4; k++) col(p, 8, 7 + k, 9, 7 + k, 4 - k, c[k]);
    }

    /**
     * The orange kiosk (022312, 022316), the runners' start room: white floor, quartz stairs up to a white 2nd floor,
     * iron-bar window towards the pit and an iron-bar door (opens at round start, see Cage.Custom). The NE one is
     * cage A, the point-mirrored SW one cage B.
     */
    private void kiosk(Painter p) {
        kiosk(p, false);
        kiosk(p, true);
        // oak crate in the street west of the gate arm: breaks the long sprint line along ax 11
        p.set(10, Y0 + 1, 9, PLANK);
    }

    /** Rectangle outline at one height, corners in any order (Painter.walls needs ordered corners). */
    private static void ring(Painter p, int xa, int y, int za, int xb, int zb, String b) {
        int x0 = Math.min(xa, xb), x1 = Math.max(xa, xb), z0 = Math.min(za, zb), z1 = Math.max(za, zb);
        p.walls(x0, y, z0, x1, y, z1, b);
    }

    private void kiosk(Painter p, boolean mir) {
        int x0 = 20, x1 = 25, z0 = 1, z1 = 6;
        String w = mir ? "west" : "east", e = mir ? "east" : "west";
        // A: orange brick-textured walls (alternating terracotta / powder rows); B (the owner's mirror start) is a black-brick building
        String w1 = mir ? BRICK : "orange_terracotta", w2 = mir ? "polished_blackstone" : "orange_concrete_powder";
        for (int y = Y0 + 1; y <= top(6); y++) ring(p, kx(x0, mir), y, kz(z0, mir), kx(x1, mir), kz(z1, mir), (y & 1) == 0 ? w1 : w2);
        ring(p, kx(x0, mir), top(7), kz(z0, mir), kx(x1, mir), kz(z1, mir), mir ? "yellow_concrete" : "white_concrete");
        p.fill(kx(x0 + 1, mir), Y0, kz(z0 + 1, mir), kx(x1 - 1, mir), Y0, kz(z1 - 1, mir), "white_concrete");
        // 2nd floor (feet h4) over the west half, flight of quartz stairs up the north strip
        p.fill(kx(21, mir), Y0 + 1, kz(2, mir), kx(22, mir), Y0 + 3, kz(5, mir), "white_concrete");
        p.set(kx(24, mir), Y0 + 1, kz(2, mir), "quartz_stairs[facing=" + e + "]");
        p.set(kx(23, mir), Y0 + 1, kz(2, mir), "white_concrete");
        p.set(kx(23, mir), Y0 + 2, kz(2, mir), "quartz_stairs[facing=" + e + "]");
        // iron-bar door (closed; the game clears it at round start) and the 1x2 bar window with a white slab sill and an oak band (022312)
        p.fill(kx(23, mir), Y0 + 1, kz(z1, mir), kx(24, mir), Y0 + 3, kz(z1, mir), BARS);
        p.fill(kx(22, mir), Y0 + 4, kz(z1, mir), kx(22, mir), Y0 + 5, kz(z1, mir), BARS);
        p.set(kx(22, mir), Y0 + 3, kz(z1, mir), "quartz_slab[type=top]");
        p.fill(kx(21, mir), top(6), kz(z1, mir), kx(22, mir), top(6), kz(z1, mir), PLANK);
        // a bar window at feet height beside the spawn cells, looking onto the street
        p.fill(kx(25, mir), Y0 + 2, kz(5, mir), kx(25, mir), Y0 + 3, kz(5, mir), BARS);
        p.set(kx(25, mir), Y0 + 1, kz(5, mir), "quartz_slab[type=top]");
        p.set(kx(22, mir), top(5), kz(z0, mir), LAMP);                          // lamp set into the north wall
        p.set(kx(24, mir), Y0 + 2, kz(4, mir), "oak_wall_sign[facing=" + e + "]");        // "Select Hunter:" sign on the east wall
        for (int y = Y0 + 1; y <= top(7); y++) p.set(kx(x1 + 1, mir), y, kz(3, mir), "ladder[facing=" + w + "]");
    }

    /** NE dark lounge h5, purple strip, teal-edged roof with the bed set into it (022456, 022828, 022640). */
    private void lounge(Painter p) {
        int x0 = 27, x1 = 30, z0 = 2, z1 = 8;
        p.walls(x0, Y0 + 1, z0, x1, top(4), z1, DARK2);
        p.fill(x0, top(5), z0, x1, top(5), z1, DARK);
        p.walls(x0, top(5), z0, x1, top(5), z1, TEAL);
        p.fill(x0 + 1, Y0, z0 + 1, x1 - 1, Y0, z1 - 1, "purple_concrete");
        p.clear(x0, Y0 + 1, 5, x0, Y0 + 3, 6);                       // west opening (clear of the kiosk ladder)
        p.clear(28, Y0 + 1, z1, 29, Y0 + 3, z1);                     // south opening
        p.fill(x0, top(4), z1, x1, top(4), z1, "purple_concrete");   // purple strip
        p.fill(28, Y0 + 1, 3, 29, Y0 + 1, 3, "blue_wool");           // sofa against the back wall
        p.set(28, top(4), 5, LAMP);
        p.fill(28, top(5), 3, 29, top(5), 3, "yellow_terracotta");   // bed, flush with the roof
        p.fill(28, top(5), 4, 29, top(5), 5, "white_wool");
    }

    /** Toy stair from the north plaza (h1) up to the gate core (h8): purple / blue / pink blocks (022640). */
    private void northStair(Painter p) {
        int[][] st = stairCells();
        String[] cs = {"purple_wool", "blue_wool", "magenta_wool", "light_blue_wool", "purple_wool", GO, "blue_wool"};
        for (int i = 0; i < st.length; i++) col(p, mx(st[i][2]), mz(st[i][3]), mx(st[i][0]), mz(st[i][1]), i + 1, cs[i]);
    }

    /** South toy stair cells {ax0, az0, ax1, az1}, h = index + 1; the north stair is the point mirror. */
    private static int[][] stairCells() {
        return new int[][]{{13, 30, 14, 31}, {13, 28, 14, 29}, {15, 27, 16, 28}, {17, 26, 18, 27}, {17, 24, 18, 25}, {15, 24, 16, 25}};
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

    /** East: dark platform h4 over a lit ice tunnel N-S and a cross tunnel to the street (u21_0339). */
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
        // light-blue squares on the roof (022412): concrete, not ice, so runners do not slide off
        p.fill(27, top(4), 15, 29, top(4), 16, "light_blue_concrete");
        p.fill(27, top(4), 19, 29, top(4), 20, "light_blue_concrete");
        // the white / yellow bed lies on the north end of the roof (022412 right)
        p.fill(28, top(4), z0, 29, top(4), z0, "yellow_terracotta");
        p.fill(28, top(4), z0 + 1, 29, top(4), z0 + 2, "white_wool");
        // street-face steps (mirror of the louver steps) and ladder
        for (int k = 0; k < 3; k++) col(p, mx(6), mz(13 + k), mx(6), mz(13 + k), k + 1, GO);
        for (int y = Y0 + 1; y <= top(4); y++) p.set(mx(6), y, mz(22), "ladder[facing=west]");
    }

    /** Oak decks on posts: east platform to the NE lounge roof, louver to the SW street (h4, walk underneath). */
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
        p.fill(11, top(6), 15, 11, top(6), 17, PLANK);
        p.fill(11, top(6), 15, 13, top(6), 15, PLANK);                       // on to the north face tower
        p.fill(mx(11), top(6), mz(17), mx(11), top(6), mz(15), PLANK);
        p.fill(mx(13), top(6), mz(15), mx(11), top(6), mz(15), PLANK);       // ... and to the south face tower
    }

    /** White vent box: a black 1-wide plinth, a grille neck and a white box on top (0335, 0331, wiki). */
    private void vent(Painter p, int x, int z, int h) {
        p.fill(x, Y0 + 1, z, x, top(h) - 1, z, "polished_blackstone");
        if (h >= 3) p.set(x, top(h) - 1, z, BARS);
        p.set(x, top(h), z, "white_concrete");
    }

    private void pillar(Painter p, int x, int z, int h) {
        p.fill(x, Y0 + 1, z, x, top(h) - 1, z, LIGHT_BRICK);
        if (h >= 3) p.set(x, top(h) - 1, z, BARS);
        p.set(x, top(h), z, "white_concrete");
    }

    /**
     * Skill route: light stone-brick 1x1 pillars h1..h6 with white vent caps and chains between them, one-block gaps,
     * up to the gate piers (u21_0327, 0331, 0335, 0342). South-west run, and its point mirror in the north-east.
     */
    private void chainPillars(Painter p) {
        int[][] ps = {{6, 27, 1}, {8, 27, 2}, {10, 27, 3}, {10, 25, 4}, {12, 25, 5}, {12, 27, 4}, {8, 25, 3}, {14, 25, 6}};
        for (int[] q : ps) { pillar(p, q[0], q[1], q[2]); pillar(p, mx(q[0]), mz(q[1]), q[2]); }
        int[][] links = {{0, 1}, {1, 2}, {2, 3}, {3, 4}, {2, 5}, {5, 4}, {6, 3}, {4, 7}};
        for (int[] l : links) {
            int[] a = ps[l[0]], b = ps[l[1]];
            int lo = Math.min(a[2], b[2]);
            if (lo < 3) continue;
            int gx = (a[0] + b[0]) / 2, gz = (a[1] + b[1]) / 2;
            String ax = a[1] == b[1] ? "x" : "z";
            p.set(gx, top(lo), gz, "chain[axis=" + ax + "]");
            p.set(mx(gx), top(lo), mz(gz), "chain[axis=" + ax + "]");
        }
        p.set(12, top(5), 24, "chain[axis=z]");
        p.set(mx(12), top(5), mz(24), "chain[axis=z]");
    }

    /**
     * Black-brick goal frame (0335 left and centre, 0327 left, wiki left): two posts h4, a lintel with a white vent box on
     * it, teal steps beside it and a toy-block stair (h3, h2, h1) in the +z direction up to the lintel.
     */
    private void frame(Painter p, int x, int z) {
        for (int y = 1; y <= 4; y++) { p.set(x, Y0 + y, z, BRICK); p.set(x + 3, Y0 + y, z, BRICK); }
        p.fill(x + 1, top(4), z, x + 2, top(4), z, BRICK);
        p.set(x + 1, top(4) + 1, z, "white_concrete");
        col(p, x + 2, z + 1, x + 2, z + 1, 3, GO);
        col(p, x + 2, z + 2, x + 2, z + 2, 2, GO);
        col(p, x + 2, z + 3, x + 2, z + 3, 1, GO);
    }

    /**
     * Blackstone gate (wiki render centre, d018): two compact 4x4 black-brick face towers h6 (white eyes, teeth under, on the
     * street-facing side), 1-wide black-brick piers h5 beside them, and a 3-wide ice arch between light stone-brick walls
     * through the middle at street level (u21_0339). The toy stairs reach the tower tops, teal steps join the piers.
     */
    private void centralGate(Painter p) {
        // towers: north x14..17 z12..15, south (point mirror) x14..17 z20..23
        col(p, 14, 12, 17, 15, 6, BRICK);
        col(p, 14, 20, 17, 23, 6, BRICK);
        p.fill(14, top(6), 12, 17, top(6), 15, DARK);
        p.fill(14, top(6), 20, 17, top(6), 23, DARK);
        p.fill(15, top(6), 13, 16, top(6), 14, "cyan_stained_glass");
        p.fill(15, top(6), 21, 16, top(6), 22, "cyan_stained_glass");
        // arch at az 16..18, 3 high, light stone-brick walls and ceiling, ice floor
        p.clear(12, Y0 + 1, 16, 19, Y0 + 3, 18);
        p.fill(12, Y0, 16, 19, Y0, 18, "packed_ice");
        p.fill(12, Y0 + 1, 15, 13, Y0 + 5, 15, LIGHT_BRICK);
        p.fill(18, Y0 + 1, 15, 19, Y0 + 3, 15, LIGHT_BRICK);
        p.fill(12, Y0 + 1, 19, 17, Y0 + 3, 19, LIGHT_BRICK);
        p.fill(18, Y0 + 1, 19, 19, Y0 + 3, 19, LIGHT_BRICK);
        p.fill(12, Y0 + 4, 16, 19, Y0 + 4, 18, LIGHT_BRICK);
        p.fill(18, Y0 + 1, 20, 19, Y0 + 5, 20, LIGHT_BRICK);      // beam support (point mirror of x12..13, z15)
        p.set(13, Y0 + 4, 17, LAMP); p.set(18, Y0 + 4, 17, LAMP); p.set(15, Y0 + 4, 16, LAMP); p.set(16, Y0 + 4, 18, LAMP);
        // faces on the west side of the north tower and the east side of the south tower: eyes on top, teeth under
        for (int[] f : new int[][]{{14, 12, -1}, {17, 20, 1}}) {
            int fx = f[0], z0 = f[1];
            p.set(fx, Y0 + 5, z0 + 1, "white_concrete"); p.set(fx, Y0 + 5, z0 + 2, "white_concrete");
            for (int z = z0; z <= z0 + 3; z++) p.set(fx, Y0 + 3, z, z % 2 == 0 ? "white_concrete" : "black_concrete");
        }
        // 1-wide piers (the skill route ends on them) and a teal step up to each tower
        col(p, 12, 20, 12, 23, 5, BRICK);
        col(p, mx(12), mz(23), mx(12), mz(20), 5, BRICK);
        col(p, 13, 21, 13, 21, 6, GO);
        col(p, mx(13), mz(21), mx(13), mz(21), 6, GO);
    }

    // ------------------------------------------------------------------ south half

    /** SE: a plain dark block h4 with a teal edge (022412 bottom right), teal steps up from the street. */
    private void southBlock(Painter p) {
        col(p, 26, 30, 29, 33, 4, DARK2);
        p.fill(26, top(4), 30, 29, top(4), 33, DARK);
        p.walls(26, top(4), 30, 29, top(4), 33, TEAL);
        col(p, 25, 33, 25, 33, 1, GO);
        col(p, 25, 32, 25, 32, 2, GO);
        col(p, 25, 31, 25, 31, 3, GO);
    }

    /** The big toy-block staircase from the south plaza (h1) up to the gate core (h7 -> h8) (022412, 022640). */
    private void toyStair(Painter p) {
        int[][] st = stairCells();
        String[] cs = {"purple_wool", "blue_wool", "magenta_wool", "light_blue_wool", "purple_wool", GO, "blue_wool"};
        for (int i = 0; i < st.length; i++) col(p, st[i][0], st[i][1], st[i][2], st[i][3], i + 1, cs[i]);
    }

    /** White vent boxes on black plinths (h2/h3) with an oak crate stepping up to each (022632 bottom, 022828, u21_0331), plus loose boxes and goal frames. */
    private void ventPosts(Painter p) {
        // {crate x, z, post h2 x, z, post h3 x, z}
        int[][] runs = {
                {2, 32, 2, 30, 4, 30},
                {24, 28, 24, 26, 22, 26},
                {2, 9, 4, 9, 4, 7},
                {28, 27, 28, 29, 26, 28},
        };
        for (int[] r : runs) {
            p.set(r[0], Y0 + 1, r[1], PLANK);
            vent(p, r[2], r[3], 2);
            vent(p, r[4], r[5], 3);
        }
        // more boxes in the real empty zones: N plaza, W plaza, S centre, SE (and their point mirrors where free)
        int[][] more = {{20, 9, 2}, {7, 17, 2}, {21, 14, 3}, {9, 13, 3}, {3, 28, 2}, {14, 33, 2}, {18, 3, 2}};
        for (int[] v : more) vent(p, v[0], v[1], v[2]);
        // loose crates (022632, 022828)
        for (int[] c : new int[][]{{20, 26}, {16, 33}, {8, 12}, {26, 7}, {13, 32}}) p.set(c[0], Y0 + 1, c[1], PLANK);
        // black-brick goal frames in the north half (they also stand as doors)
        frame(p, 21, 10);
        frame(p, 3, 12);
        // two more 3x3 toy stacks on the east street (wiki right, 022412)
        col(p, 22, 13, 24, 15, 3, "blue_wool");
        col(p, 23, 21, 25, 23, 2, "purple_wool");
    }

    // ------------------------------------------------------------------ entrances, containment

    /** Black arch gate with red columns and blue stairs down to the street at both cage doors (022440, 022444, u21_0335). */
    private void gates(Painter p) {
        for (int side = 0; side < 2; side++) {
            int za = side == 0 ? 1 : D - 3, zb = side == 0 ? 2 : D - 2;
            for (int x : new int[]{14, 18}) col(p, x, za, x, zb, 4, LIGHT_BRICK);   // light stone-brick walls flank the stairs (022440, 0327)
            p.fill(14, top(7), za, 18, top(7), zb, BRICK);
            p.fill(14, top(6), side == 0 ? za : zb, 18, top(6), side == 0 ? za : zb, "polished_blackstone");
            col(p, 13, za, 13, zb, 7, "red_concrete");
            col(p, 19, za, 19, zb, 7, "red_concrete");
            for (int x = CX - 1; x <= CX + 1; x++) {
                col(p, x, side == 0 ? 1 : D - 2, x, side == 0 ? 1 : D - 2, 2, "blue_concrete");
                col(p, x, side == 0 ? 2 : D - 3, x, side == 0 ? 2 : D - 3, 1, "blue_concrete");
            }
        }
    }

    /** Barrier ring on the wall tops and a barrier roof over the pit (players cannot leave; spectators fly through). */
    private void containment(Painter p) {
        int roof = Y0 + 26;
        for (int x = -3; x <= W + 2; x++)
            for (int z = -3; z <= D + 2; z++) {
                int d = oct(x, z);
                if (d == 1) p.fill(x, Y0 + 10, z, x, roof, z, "barrier");
                else if (d <= 0) p.set(x, roof, z, "barrier");
            }
    }
}
