package com.mcm.games.skybattle.map;

import com.mcm.games.skybattle.SkyModel;
import com.mcm.games.skybattle.SkyModel.Theme;

/**
 * MCC Sky Battle map <b>Coral</b> (MCC Ender Cup), a deterministic recreation from the reference images in
 * {@code game-plugins/research/mcc_archive/sky_battle/sb-1/frames/*coral*}, the wiki render {@code SBA-Coral.png} and
 * {@code game-plugins/research/mcc_archive/sky_battle/map_refs/coral/}. Layout plan, sources and guesses:
 * {@code game-plugins/SkyBattle/CORAL_BUILD.md}.
 *
 * <p><b>Permission and credit:</b> Coral is an official MCC Sky Battle map built by <b>Noxcrew</b> for the
 * <b>Minecraft Championship</b>. Noxcrew publicly allowed recreations of every Sky Battle map they built; this class
 * is such a recreation. Credit the map to Noxcrew / Minecraft Championship wherever it is shown, named or shipped.
 *
 * <p>Pure Java, same {@link SkyModel} contract as {@link BlizzardMap}: centre (0,0) is the middle of the sunken mid
 * bowl, y = 0 is the spawn island sand surface (players stand at y = 1). The map is fixed: 10 sand reef spawn islands
 * at angles {@code k * 36} degrees (from +Z towards -X), 5 watchtower grass islands on the even spawn lines, 5 ships
 * moored under the mid rim on the odd spawn lines, a flat sand seabed far below. Fewer teams get evenly spread
 * spawn islands, more than 10 share them.
 */
public final class CoralMap {

    public static final int SPAWNS = 10;

    // ---- layout (blocks; see CORAL_BUILD.md for which image each number comes from)
    static final int SPAWN_R = 96;        // spawn island centre radius
    static final int TOWER_R = 56;        // watchtower island centre radius (angles TOWER_A0 + 72 k)
    // owner 2026-12-09: the towers sat on every other spawn line (0, 72, ...), so the 5 teams between them were ~61 blocks
    // from the nearest one and the others ~41. Turned by half a spawn gap: every spawn is now ~47 blocks from one tower.
    static final double TOWER_A0 = 18;
    static final int SHIP_R = 30;         // ship centre radius (angles 36, 108, ...); hull lies along the rim
    static final double MID_R = 27.0;     // mid rim outer radius (+-lobes)
    static final double BOWL_SAND = 10.0; // sunken sand floor radius
    static final double BOWL_WATER = 13.0;// water ring outer radius
    static final double BOWL_SLOPE = 17.0;// stone slope outer radius (grass rim starts here)
    static final int Y_RIM = 4;           // mid grass rim top
    static final int Y_SAND = -1;         // sunken sand floor of the mid bowl
    static final int Y_TOWER = 3;         // watchtower island grass top
    static final int Y_DECK = -4;         // ship deck
    static final int Y_SEABED = -40;      // sand floor far below
    static final int SEABED_R = 118;
    static final int Y_RING = 38;         // red ring in the sky

    // ---- palette
    static final String SAND = "sand", SST = "sandstone", SMOOTH = "smooth_sandstone", CUT = "cut_sandstone",
            STONE = "stone", ANDESITE = "andesite", COBBLE = "cobblestone", MOSSY = "mossy_cobblestone",
            TERRA = "terracotta", GRASS = "grass_block", DIRT = "dirt", COARSE = "coarse_dirt", PATH = "dirt_path",
            WATER = "water", DOAK = "dark_oak_planks", DLOG = "dark_oak_log", DFENCE = "dark_oak_fence",
            DSLAB_TOP = "dark_oak_slab[type=top]", DSLAB = "dark_oak_slab[type=bottom]",
            OAK = "oak_planks", OLOG = "oak_log", OFENCE = "oak_fence", BIRCH = "birch_planks",
            SPRUCE = "spruce_planks", OAK_LEAVES = "oak_leaves[persistent=true]",
            JUNGLE_LEAVES = "jungle_leaves[persistent=true]", KELP = "green_concrete",
            PURPLE = "purple_concrete", BARREL = "barrel[facing=up]", LANTERN_HANG = "lantern[hanging=true]",
            RED_BAND = "red_concrete", MAGENTA_BAND = "magenta_concrete", YELLOW_BAND = "yellow_concrete",
            BLUE_BAND = "blue_concrete", RING = "red_concrete";
    static final String[] FANS = {"tube_coral_fan", "brain_coral_fan", "bubble_coral_fan", "fire_coral_fan",
            "horn_coral_fan", "tube_coral", "bubble_coral", "fire_coral", "horn_coral", "brain_coral"};

    private static final long SEED = 0xC0_2A_11L;   // fixed: the map is the same every game

    private final SkyModel m;

    private CoralMap(SkyModel m) { this.m = m; }

    /** Build Coral for {@code teams} teams (seed is ignored: the map is fixed). */
    public static SkyModel generate(int teams, long seed) {
        SkyModel m = new SkyModel(Math.max(1, teams), seed);
        new CoralMap(m).build(Math.max(1, teams));
        Settle.apply(m);   // panes / bars / fences connect, bubble columns (blocks are placed without updates)
        return m;
    }

    // ------------------------------------------------------------------ geometry helpers

    static int px(double angDeg, double r) { return (int) Math.round(-Math.sin(Math.toRadians(angDeg)) * r); }
    static int pz(double angDeg, double r) { return (int) Math.round(Math.cos(Math.toRadians(angDeg)) * r); }

    static double angleOf(double x, double z) {
        double a = Math.toDegrees(Math.atan2(-x, z));
        return a < 0 ? a + 360 : a;
    }

    /** Local frame around a radial line: u along the radius (outward), v along the tangent. */
    static final class Frame {
        final double rx, rz, tx, tz, cx, cz;
        Frame(double angDeg, double r0) { this(angDeg, r0, angDeg); }
        /** Centre on the radial line at angDeg, axes turned to orientDeg (snapped frames keep block grids hole-free). */
        Frame(double angDeg, double r0, double orientDeg) {
            double a = Math.toRadians(orientDeg), c = Math.toRadians(angDeg);
            rx = -Math.sin(a); rz = Math.cos(a);
            tx = Math.cos(a); tz = Math.sin(a);
            cx = Math.round(-Math.sin(c) * r0); cz = Math.round(Math.cos(c) * r0);
        }
        /** Same centre, axes snapped to the nearest 90 degrees. */
        static Frame snapped(double angDeg, double r0) { return new Frame(angDeg, r0, Math.round(angDeg / 90.0) * 90.0); }
        int x(double u, double v) { return (int) Math.round(cx + rx * u + tx * v); }
        int z(double u, double v) { return (int) Math.round(cz + rz * u + tz * v); }
        double u(double x, double z) { return (x - cx) * rx + (z - cz) * rz; }
        double v(double x, double z) { return (x - cx) * tx + (z - cz) * tz; }
    }

    void set(int x, int y, int z, String b) { m.blocks.set(x, y, z, b); }
    String get(int x, int y, int z) { return m.blocks.get(x, y, z); }
    boolean air(int x, int y, int z) { return m.blocks.get(x, y, z) == null; }
    void setIfAir(int x, int y, int z, String b) { if (air(x, y, z)) set(x, y, z, b); }
    void setL(Frame f, double u, int y, double v, String b) { set(f.x(u, v), y, f.z(u, v), b); }

    double h(int x, int y, int z, long salt) { return Noise.hash01(x, y, z, SEED + salt); }

    static int spawnOf(int wedge, int wedges) {
        if (wedges >= SPAWNS) return wedge % SPAWNS;
        return (int) Math.round(wedge * (double) SPAWNS / wedges) % SPAWNS;
    }

    static String yawFacing(double angDeg) {
        // horizontal facing that points from the spawn line back towards the centre
        double a = ((angDeg % 360) + 360) % 360;
        if (a < 45 || a >= 315) return "north";   // spawn at +Z looks to -Z
        if (a < 135) return "east";               // spawn at -X looks to +X
        if (a < 225) return "south";
        return "west";
    }

    // ------------------------------------------------------------------ build

    private void build(int teams) {
        // owner 2026-12-01: no seabed, just void below (falling off kills, as on the other maps)
        // seabed();
        mid();
        for (int j = 0; j < 5; j++) towerIsland(TOWER_A0 + 72.0 * j);
        for (int j = 0; j < 5; j++) ship(36 + 72.0 * j);
        int[] owner = new int[SPAWNS];
        java.util.Arrays.fill(owner, -1);
        for (int w = 0; w < teams; w++) if (owner[spawnOf(w, teams)] < 0) owner[spawnOf(w, teams)] = w;
        for (int k = 0; k < SPAWNS; k++) spawnIsland(k, k * 36.0, owner[k]);
        for (int w = 0; w < teams; w++) spawnsOn(w, spawnOf(w, teams));
        for (int k = 0; k < SPAWNS; k++) {
            coralChunk(k * 36.0 - 11, SPAWN_R + 6, 15, 0);
            coralChunk(k * 36.0 + 12, SPAWN_R + 1, 19, 1);
            coralChunk(k * 36.0 + 18, SPAWN_R - 13, 22, 2);
            jellyfish(k * 36.0 + 4, SPAWN_R - 3, 19 + (k % 2) * 3, k % 2);
        }
        ring();
        settle();
        finish();
    }

    // ------------------------------------------------------------------ seabed (solid ground far below)

    private void seabed() {
        for (int x = -SEABED_R; x <= SEABED_R; x++) for (int z = -SEABED_R; z <= SEABED_R; z++) {
            double r = Math.sqrt(x * x + z * z);
            double edge = SEABED_R - 3 + Noise.value2(angleOf(x, z) * 0.15, 0, SEED + 3) * 3;
            if (r > edge) continue;
            set(x, Y_SEABED, z, SAND);
            set(x, Y_SEABED - 1, z, SST);
            if (r > edge - 4) set(x, Y_SEABED - 2, z, SST);
            double d = h(x, 1, z, 5);
            if (d < 0.02) set(x, Y_SEABED + 1, z, "seagrass");
            else if (d < 0.026) set(x, Y_SEABED + 1, z, FANS[(int) (h(x, 2, z, 5) * FANS.length)]);
            // low coral heads on the floor (flat bright colour, see CORAL_BUILD.md: concrete, not dying coral blocks)
            if (h(x >> 3, 3, z >> 3, 7) < 0.06 && h(x, 4, z, 7) < 0.35)
                set(x, Y_SEABED + 1, z, new String[]{RED_BAND, MAGENTA_BAND, YELLOW_BAND, BLUE_BAND}[(int) (h(x >> 3, 5, z >> 3, 7) * 4)]);
        }
    }

    // ------------------------------------------------------------------ mid: sunken sand bowl in a grass ring

    double rimR(double a) {
        double lobes = Math.sin(Math.toRadians(a * 3 + 40)) * 2.5 + Math.sin(Math.toRadians(a * 7 + 10)) * 1.5;
        return MID_R + lobes + (Noise.value2(a * 0.35, 0.5, SEED + 21) - 0.5) * 5;
    }

    /** Extra height (0..2) of the outer grass band: grass terraces on the rim (000928, RENDER). */
    int rimLift(int x, int z, double r) {
        if (r < BOWL_SLOPE + 5) return 0;                       // keep the lamp/barrel ring at BOWL_SLOPE + 3 flat
        double n = Noise.value2(x * 0.15, z * 0.15, SEED + 26);
        return n > 0.78 ? 2 : n > 0.6 ? 1 : 0;
    }

    /** Top of the mid surface at radius r (bowl profile, 000928). */
    int midTop(double r) {
        if (r < BOWL_SAND) return Y_SAND + (r < BOWL_SAND * 0.35 ? 2 : r < BOWL_SAND * 0.7 ? 1 : 0);   // sand mound with ripple rings
        if (r < BOWL_WATER) return Y_SAND - 1;              // water surface
        if (r < BOWL_SLOPE) return Y_SAND + (int) Math.round((r - BOWL_WATER) / (BOWL_SLOPE - BOWL_WATER) * (Y_RIM - 1 - Y_SAND));
        return Y_RIM;
    }

    private void mid() {
        int R = (int) MID_R + 8;   // rim can reach MID_R + 4 + 2.5
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            double r = Math.sqrt(x * x + z * z), a = angleOf(x, z);
            double rim = rimR(a);
            // keep the rim inside the ship line so the masts (v = 0, r = SHIP_R) never cut through the mid
            double ds = Math.abs(((a - 36) % 72 + 72) % 72 - 36);    // angular distance to the nearest ship line
            if (36 - ds < 16) rim = Math.min(rim, SHIP_R - 2.5);
            if (r > rim) continue;
            int top = midTop(r);
            if (r >= BOWL_SLOPE + 0.6) top += rimLift(x, z, r);
            // underside: deep in the middle, thin at the rim (rim must clear the ship rails at y 0..1)
            double t = r / rim;
            int bottom = (int) Math.round(-13 + 15 * t * t - Noise.value2(x * 0.35, z * 0.35, SEED + 23) * 3);
            bottom = Math.min(bottom, top - 2);
            if (t > 0.8) bottom = Math.max(bottom, Y_DECK + 3);
            for (int y = bottom; y <= top; y++) {
                String b;
                if (r < BOWL_SAND) b = y >= top - 1 ? SAND : (y > bottom + 2 ? SST : undersideMat(x, y, z));
                else if (r < BOWL_WATER) b = y == top ? WATER : (y == top - 1 ? SAND : undersideMat(x, y, z));
                else if (r < BOWL_SLOPE + 0.6) b = y >= top - 2 ? slopeMat(x, y, z) : undersideMat(x, y, z);
                else b = y == top ? GRASS : (y >= top - 2 ? DIRT : undersideMat(x, y, z));
                set(x, y, z, b);
            }
            // sand ripple contour: the step edges of the mound show as darker rings (000928)
            double rip = r + (Noise.value2(x * 0.25, z * 0.25, SEED + 24) - 0.5) * 2.2;
            if (r < BOWL_SAND - 0.5 && (Math.abs(rip - BOWL_SAND * 0.35) < 0.45 || Math.abs(rip - BOWL_SAND * 0.7) < 0.45)) set(x, top, z, SMOOTH);
            // grass rim detail
            if (r >= BOWL_SLOPE + 0.6 && r < rim - 0.8) {
                double d = h(x, 7, z, 25);
                if (d < 0.22) set(x, top + 1, z, "short_grass");
                else if (d < 0.25) set(x, top + 1, z, d < 0.235 ? "dandelion" : "orange_tulip");
            }
        }
        // cobblestone wall ring on the bowl edge, in segments with gaps (000925)
        for (double a = 0; a < 360; a += 0.6) {
            double seg = ((a + 50 - TOWER_A0 + 360) % 72);              // gaps follow the tower lines
            if (seg > 46) continue;                                       // long segments (000925)
            double rr = BOWL_SLOPE + 1.2;
            int x = px(a, rr), z = pz(a, rr);
            int hgt = 3 + (int) (Noise.value2(a * 0.2, 2, SEED + 27) * 2.5);
            int base = Y_RIM + rimLift(x, z, rr);
            for (int y = base + 1; y <= base + hgt; y++) set(x, y, z, h(x, y, z, 29) < 0.3 ? MOSSY : COBBLE);
            set(x, base, z, COBBLE);
        }
        // oak plank boardwalks from the rim edge into the bowl on the tower lines (000925 boardwalk, 000928)
        for (int j = 0; j < 5; j++) {
            double ta = TOWER_A0 + 72 * j;
            Frame f = new Frame(ta, 0);
            for (double u = BOWL_WATER - 1; u <= rimR(ta) - 0.5; u += 0.5) for (int v = -1; v <= 1; v++) {
                int x = f.x(u, v), z = f.z(u, v);
                double r = Math.sqrt(x * x + z * z);
                double lo = BOWL_WATER - 1, hi = BOWL_SLOPE + 2;
                int y = r >= hi ? Y_RIM : Y_SAND + (int) Math.round(Math.max(0, r - lo) / (hi - lo) * (Y_RIM - Y_SAND));
                for (int yy = y + 1; yy <= Y_RIM + 5; yy++) if (!air(x, yy, z) && r < BOWL_SLOPE + 2.5) set(x, yy, z, null);
                set(x, y, z, v == 0 ? OAK : "oak_log[axis=y]");
                if (get(x, y - 1, z) == null) set(x, y - 1, z, OFENCE);
            }
        }
        // lamp posts on the rim (tall post with a lamp head: 000925, render; head block GUESS)
        for (int j = 0; j < 10; j++) {
            double a = 18 + 36 * j + 7;
            int x = px(a, BOWL_SLOPE + 3), z = pz(a, BOWL_SLOPE + 3);
            for (int y = Y_RIM + 1; y <= Y_RIM + 5; y++) set(x, y, z, OFENCE);
            set(x, Y_RIM + 6, z, "bee_nest[facing=south]");
        }
        // oak trees on the rim (000449, 000337-style round canopy)
        for (int j = 0; j < 5; j++) {
            double a = 36 + 72 * j + 14;
            int tx = px(a, MID_R - 5), tz = pz(a, MID_R - 5);
            oakTree(tx, Y_RIM + 1 + rimLift(tx, tz, MID_R - 5), tz, 5);
        }
        hut(180 + 28, MID_R - 5);              // oak plank hut with cobblestone corners (000649, 000925)
        gazebo(36 + 72 * 3 - 20, MID_R - 5);  // small dark-oak dome on the rim (render, centre of the mid)
        // mid barrels: bowl centre + rim (000434 barrel on the rim path)
        set(0, Y_SAND + 3, 0, BARREL);
        m.chests.add(new SkyModel.Chest(0, Y_SAND + 3, 0, "mid", "mid"));
        for (int j = 0; j < 5; j++) {
            double a = TOWER_A0 + 72 * j - 10;   // clear of the rim lamp posts (25 + 36 k)
            int x = px(a, BOWL_SLOPE + 3), z = pz(a, BOWL_SLOPE + 3);
            set(x, Y_RIM + 1, z, BARREL);
            m.chests.add(new SkyModel.Chest(x, Y_RIM + 1, z, "mid", "mid"));
        }
    }

    String slopeMat(int x, int y, int z) {
        double d = Noise.hash01(x >> 1, y, z >> 1, SEED + 31);
        return d < 0.45 ? COBBLE : d < 0.7 ? STONE : d < 0.88 ? ANDESITE : MOSSY;
    }

    String undersideMat(int x, int y, int z) {
        double d = Noise.value2(x * 0.3 + y * 0.2, z * 0.3, SEED + 33);
        return d < 0.55 ? DIRT : d < 0.7 ? COARSE : STONE;
    }

    private void oakTree(int x, int y, int z, int trunk) {
        for (int i = 0; i < trunk; i++) set(x, y + i, z, OLOG);
        int cy = y + trunk;
        for (int dx = -3; dx <= 3; dx++) for (int dy = -2; dy <= 2; dy++) for (int dz = -3; dz <= 3; dz++) {
            double d = dx * dx / 9.5 + dy * dy / 4.5 + dz * dz / 9.5;
            if (d > 1.0) continue;
            if (d > 0.75 && h(x + dx, cy + dy, z + dz, 41) < 0.4) continue;
            setIfAir(x + dx, cy + dy, z + dz, OAK_LEAVES);
        }
    }

    private void hut(double a, double r) {
        Frame f = Frame.snapped(a, r);
        int y0 = Y_RIM + 1;
        for (int u = -3; u <= 3; u++) for (int v = -3; v <= 3; v++) for (int y = Y_RIM + 1; y <= Y_RIM + 2; y++) setL(f, u, y, v, null);
        for (int u = -2; u <= 2; u++) for (int v = -2; v <= 2; v++) {
            boolean corner = Math.abs(u) == 2 && Math.abs(v) == 2, wall = Math.abs(u) == 2 || Math.abs(v) == 2;
            for (int y = y0; y <= y0 + 3; y++) {
                String b = corner ? COBBLE : wall ? OAK : null;
                if (wall && !corner && y == y0 + 1 && (u == 0 || v == 0)) b = "glass_pane";
                if (u == -2 && v == 0 && y <= y0 + 1) b = null;                     // door to the bowl
                setL(f, u, y, v, b);
            }
            setL(f, u, y0 - 1, v, OAK);
            setL(f, u, y0 + 4, v, "oak_slab[type=bottom]");
        }
        for (int u = -3; u <= 3; u++) for (int v = -3; v <= 3; v++)
            if (Math.abs(u) == 3 || Math.abs(v) == 3) setL(f, u, y0 + 3, v, "oak_slab[type=top]");
        int bx = f.x(1, 1), bz = f.z(1, 1);
        set(bx, y0, bz, BARREL);
        m.chests.add(new SkyModel.Chest(bx, y0, bz, "mid", "mid"));
    }

    private void gazebo(double a, double r) {
        Frame f = Frame.snapped(a, r);
        int y0 = Y_RIM + 1;
        for (int u = -4; u <= 4; u++) for (int v = -4; v <= 4; v++) for (int y = Y_RIM + 1; y <= Y_RIM + 2; y++) setL(f, u, y, v, null);
        for (int u = -3; u <= 3; u++) for (int v = -3; v <= 3; v++) if (Math.abs(u) + Math.abs(v) <= 4) setL(f, u, Y_RIM, v, COBBLE);
        for (int s = -1; s <= 1; s += 2) for (int y = y0; y <= y0 + 3; y++) { setL(f, 0, y, 3 * s, DLOG); setL(f, 0, y, 2 * s, y == y0 + 3 ? DOAK : null); }
        // dome: arched dark oak roof over the pair of posts
        int[][] arch = {{-4, 3}, {-3, 4}, {-2, 5}, {-1, 5}, {0, 6}, {1, 5}, {2, 5}, {3, 4}, {4, 3}};
        for (int[] p : arch) for (int u = -2; u <= 2; u++) {
            int y = y0 + p[1] - (Math.abs(u) == 2 ? 1 : 0);
            setL(f, u, y, p[0], DOAK);
            if (Math.abs(p[0]) >= 3) setL(f, u, y - 1, p[0], DSLAB_TOP);
        }
        setL(f, 0, y0 + 4, 0, LANTERN_HANG);
    }

    // ------------------------------------------------------------------ watchtower islands

    private void towerIsland(double a) {
        Frame f = new Frame(a, TOWER_R);
        int R = 21;
        int top = Y_TOWER;
        for (int x = (int) f.cx - R; x <= (int) f.cx + R; x++) for (int z = (int) f.cz - R; z <= (int) f.cz + R; z++) {
            double uu = f.u(x, z), vv = f.v(x, z);
            double d = Math.sqrt(uu * uu / (17.0 * 17.0) + vv * vv / (16.0 * 16.0));
            double edge = 1 + (Noise.value2(x * 0.3, z * 0.3, SEED + 51) - 0.5) * 0.25;
            if (d > edge) continue;
            double t = 1 - d / edge;
            int depth = 2 + (int) Math.round(11 * Math.sqrt(t) * (0.7 + 0.5 * Noise.value2(x * 0.4, z * 0.4, SEED + 53)));
            for (int y = top - depth; y <= top; y++)
                set(x, y, z, y == top ? GRASS : y >= top - 2 ? DIRT : (h(x, y, z, 55) < 0.25 ? STONE : undersideMat(x, y, z)));
            // grass overhang tufts at the edge (000707)
            if (t < 0.12 && h(x, 0, z, 57) < 0.3) set(x, top - 1, z, GRASS);
        }
        // orange dirt path from the tower door towards the mid, plus a side spur (000322, 000337)
        for (double u = -17; u <= 0; u += 0.5) for (int v = -1; v <= 1; v++) {
            int x = f.x(u, v), z = f.z(u, v);
            if (get(x, top, z) != null && get(x, top, z).equals(GRASS) && h(x, 1, z, 59) < 0.85) set(x, top, z, PATH);
        }
        for (double v = 2; v <= 10; v += 0.5) {
            int x = f.x(-6, v), z = f.z(-6, v);
            if (GRASS.equals(get(x, top, z))) set(x, top, z, PATH);
            x = f.x(-5, v); z = f.z(-5, v);
            if (GRASS.equals(get(x, top, z)) && h(x, 2, z, 59) < 0.6) set(x, top, z, PATH);
        }
        // grass, flowers
        for (int x = (int) f.cx - R; x <= (int) f.cx + R; x++) for (int z = (int) f.cz - R; z <= (int) f.cz + R; z++) {
            if (!GRASS.equals(get(x, top, z)) || !air(x, top + 1, z)) continue;
            double d = h(x, 9, z, 61);
            if (d < 0.25) set(x, top + 1, z, "short_grass");
            else if (d < 0.28) set(x, top + 1, z, d < 0.265 ? "dandelion" : "poppy");
        }
        tower(Frame.snapped(a, TOWER_R + 5), top);   // tower sits towards the outer edge, long path from the mid side (000322)
        oakTree(f.x(-6, -10), top + 1, f.z(-6, -10), 5);
        oakTree(f.x(5, 11), top + 1, f.z(5, 11), 4);
        oakTree(f.x(-12, 7), top + 1, f.z(-12, 7), 4);
        // campfire beside the path (render smoke, 000340)
        set(f.x(-10, -3), top + 1, f.z(-10, -3), "campfire[lit=true]");
        m.islands.add(new SkyModel.Island("tower" + Math.round(a), Theme.RUBBLE, "coral_tower", f.x(0, 0), top, f.z(0, 0), 15));
    }

    /** Watchtower (render near tower; 000222, 000310): cobble plinth with arches, dark oak body, deck, mushroom roof. */
    private void tower(Frame f, int g) {
        int y0 = g + 1;
        // plinth 9x9 cobblestone, 3 high, arched openings on each side; birch floor inside (render)
        for (int u = -4; u <= 4; u++) for (int v = -4; v <= 4; v++) {
            setL(f, u, g, v, Math.abs(u) <= 3 && Math.abs(v) <= 3 ? BIRCH : COBBLE);
            boolean ring = Math.abs(u) >= 3 || Math.abs(v) >= 3;
            for (int y = y0; y <= y0 + 2; y++) {
                if (!ring) { setL(f, u, y, v, null); continue; }
                boolean opening = (Math.abs(u) <= 1 || Math.abs(v) <= 1) && y <= y0 + 1;
                setL(f, u, y, v, opening ? null : COBBLE);
            }
        }
        // corner posts (dark oak logs standing just outside the plinth corners)
        for (int su = -1; su <= 1; su += 2) for (int sv = -1; sv <= 1; sv += 2) {
            for (int y = y0; y <= y0 + 2; y++) setL(f, 5 * su, y, 5 * sv, DLOG);
            setL(f, 5 * su, y0 + 3, 5 * sv, DSLAB);
            for (int y = y0; y <= y0 + 1; y++) { setL(f, 5 * su, y, 2 * sv, DLOG); setL(f, 2 * su, y, 5 * sv, DLOG); }
        }
        // dark ledge on top of the plinth
        int ly = y0 + 3;
        for (int u = -4; u <= 4; u++) for (int v = -4; v <= 4; v++) setL(f, u, ly, v, Math.abs(u) == 4 || Math.abs(v) == 4 ? DSLAB : DOAK);
        // body 7x7, dark oak planks with log corners, cobble bands, arched windows
        int b0 = ly + 1, b1 = b0 + 6;
        for (int u = -3; u <= 3; u++) for (int v = -3; v <= 3; v++) {
            boolean edge = Math.abs(u) == 3 || Math.abs(v) == 3, corner = Math.abs(u) == 3 && Math.abs(v) == 3;
            if (!edge) continue;
            for (int y = b0; y <= b1; y++) {
                int along = Math.abs(u) == 3 ? v : u;
                String b = corner ? DLOG : DOAK;
                if (!corner && Math.abs(along) == 2) b = DLOG;
                if (y >= b1) b = COBBLE;   // grey band only under the deck (render: brown body, grey plinth + band)
                // narrow arched window (render: dark 1-2 wide arches, the body reads solid brown, not see-through)
                if (!corner && y >= b0 + 2 && y <= b0 + 4 && along == 0) b = null;
                setL(f, u, y, v, b);
            }
        }
        // deck 11x11 with cobble corners, fence crenellation, hanging lanterns
        int dy = b1 + 1;
        for (int u = -5; u <= 5; u++) for (int v = -5; v <= 5; v++) {
            boolean corner3 = Math.abs(u) >= 4 && Math.abs(v) >= 4;
            setL(f, u, dy, v, corner3 ? COBBLE : DOAK);
            boolean rim = Math.abs(u) == 5 || Math.abs(v) == 5;
            if (rim && ((u + v) & 1) == 0) setL(f, u, dy + 1, v, DFENCE);
            if (rim && (Math.abs(u) == 2 || Math.abs(v) == 2) && !(Math.abs(u) == 5 && Math.abs(v) == 5)) setL(f, u, dy - 1, v, LANTERN_HANG);
        }
        // 4 tall columns: the cap sits high above the deck (RENDER: open pavilion ~5 blocks)
        int r0 = dy + 6;
        for (int su = -1; su <= 1; su += 2) for (int sv = -1; sv <= 1; sv += 2)
            for (int y = dy + 1; y < r0; y++) setL(f, 4 * su, y, 4 * sv, DLOG);
        // mushroom cap (RENDER, 000310, 000222): low dome, brim 2 wider than the deck, edge hanging down in scallops
        for (int u = -7; u <= 7; u++) for (int v = -7; v <= 7; v++) {
            int au = Math.abs(u), av = Math.abs(v);
            int c = Math.max(au, av), s = au + av;
            if (s > 12) continue;                                   // rounded corners
            int along = Math.min(au, av);                           // 0 = middle of a face
            if (c <= 7) setL(f, u, r0, v, DOAK);                    // brim
            if (c <= 6 && s <= 10) setL(f, u, r0 + 1, v, DOAK);
            if (c <= 4 && s <= 7) setL(f, u, r0 + 2, v, DOAK);
            if (c <= 2 && s <= 3) setL(f, u, r0 + 3, v, DOAK);      // crown
            boolean rimEdge = c == 7 || s == 12;
            if (rimEdge) {
                setL(f, u, r0 - 1, v, DOAK);                        // whole edge drops 1
                if (along <= 2 || along >= 5) setL(f, u, r0 - 2, v, DOAK);   // scallops: face middles + corners
                if (along <= 1) setL(f, u, r0 - 3, v, DSLAB_TOP);   // deepest curl at the face middle
            }
            if (c == 6 && s <= 11) setL(f, u, r0 - 1, v, DSLAB_TOP); // inner lip under the brim (curl)
        }
        // barrel on the deck (outer loot) and one in the plinth
        int bx = f.x(-4, 2), bz = f.z(-4, 2);
        set(bx, dy + 1, bz, BARREL);
        m.chests.add(new SkyModel.Chest(bx, dy + 1, bz, "outer", "outer"));
        // ladder up the inside of the body (access to the deck)
        for (int y = g + 1; y < dy; y++) setL(f, 2, y, 2, "ladder[facing=" + ladderFacing(f) + "]");
        setL(f, 2, dy, 2, null);
    }

    static String ladderFacing(Frame f) {
        // ladder at local (u=2) sits against the wall at u=3, facing -u
        double fx = -f.rx, fz = -f.rz;
        if (Math.abs(fx) > Math.abs(fz)) return fx > 0 ? "east" : "west";
        return fz > 0 ? "south" : "north";
    }

    // ------------------------------------------------------------------ ships under the mid rim

    /** Half beam of the hull at position u along the keel (-11 stern .. +11 bow). */
    static double beam(double u) {
        if (u < -9) return 3.0;
        if (u <= 3) return 4.5;
        double t = (u - 3) / 9.0;
        return 4.5 * Math.sqrt(Math.max(0, 1 - t * t));
    }

    private void ship(double a) {
        Frame f = new Frame(a, SHIP_R, a + 90);   // keel along the tangent (render, 000316, 000319)
        int R = 15;
        for (int x = (int) f.cx - R; x <= (int) f.cx + R; x++) for (int z = (int) f.cz - R; z <= (int) f.cz + R; z++) {
            double uu = f.u(x, z), vv = f.v(x, z);
            if (uu < -11.5 || uu > 12) continue;
            double w = beam(uu);
            if (Math.abs(vv) > w + 0.3) continue;
            int deck = uu > 6 ? Y_DECK + 1 : Y_DECK;
            int keel = Y_DECK - 7 + (int) Math.round(Math.abs(uu) / 2.5);
            for (int y = keel; y <= deck; y++) {
                double wy = w - (deck - y) * 0.45;
                if (Math.abs(vv) > wy + 0.3) continue;
                boolean shell = Math.abs(vv) > wy - 0.8 || y == keel;
                String b = y == deck ? OAK : shell ? (y == deck - 1 ? DOAK : SPRUCE) : null;
                if (b != null) set(x, y, z, b);
            }
            // dark oak rail along the edge (000404, 000407)
            if (Math.abs(vv) > w - 0.8) set(x, deck + 1, z, DFENCE);
        }
        // masts with yards (000120 crosses, render)
        Frame g = Frame.snapped(a + 90, SHIP_R);
        int[][] masts = {{-5, 10}, {3, 12}};
        for (int[] mm : masts) {
            int u = mm[0], top = mm[1];
            for (int y = Y_DECK + 1; y <= top; y++) setL(f, u, y, 0, DLOG);
            int mx = f.x(u, 0), mz = f.z(u, 0);
            String ax = "dark_oak_log[axis=" + tangentAxis(g) + "]";
            for (int v = -3; v <= 3; v++) if (v != 0) set(mx + (int) Math.round(g.tx * v), top - 4, mz + (int) Math.round(g.tz * v), ax);
            for (int v = -2; v <= 2; v++) if (v != 0) set(mx + (int) Math.round(g.tx * v), top - 1, mz + (int) Math.round(g.tz * v), ax);
        }
        // bowsprit
        for (int u = 12; u <= 14; u++) setL(f, u, Y_DECK + 2 + (u - 12) / 2, 0, DLOG);
        // deck chest (000200)
        int bx = f.x(2, 0), bz = f.z(2, 0);
        set(bx, Y_DECK + 1, bz, BARREL);
        m.chests.add(new SkyModel.Chest(bx, Y_DECK + 1, bz, "outer", "outer"));
        m.islands.add(new SkyModel.Island("ship" + Math.round(a), Theme.RUBBLE, "coral_ship", f.x(0, 0), Y_DECK, f.z(0, 0), 12));
    }

    static String tangentAxis(Frame f) { return Math.abs(f.tx) > Math.abs(f.tz) ? "x" : "z"; }

    // ------------------------------------------------------------------ spawn reef islands

    private void spawnIsland(int k, double a, int wedge) {
        Frame f = new Frame(a, SPAWN_R);
        long s = 100 + k;   // salt per island: same layout shape, different noise
        int R = 20;
        // main body: sand top at y 0, sandstone sides; lower outer lobe at y -2 (render bottom right, 000010)
        for (int x = (int) f.cx - R; x <= (int) f.cx + R; x++) for (int z = (int) f.cz - R; z <= (int) f.cz + R; z++) {
            double uu = f.u(x, z), vv = f.v(x, z);
            double nse = (Noise.value2(x * 0.28, z * 0.28, SEED + 71) - 0.5) * 0.3;
            double dMain = Math.sqrt(uu * uu / 121.0 + vv * vv / 196.0);
            double dLobe = Math.sqrt((uu - 8) * (uu - 8) / 49.0 + (vv + 4) * (vv + 4) / 100.0);
            int top;
            double d;
            double dIn = Math.sqrt((uu + 11) * (uu + 11) / 25.0 + (vv - 3) * (vv - 3) / 49.0);
            if (dMain <= 1 + nse) { top = 0; d = dMain; }
            else if (dLobe <= 1 + nse) { top = -2; d = dLobe; }
            else if (dIn <= 1 + nse) { top = -1; d = dIn; }
            else continue;
            double t = Math.max(0, 1 - d / (1 + nse));
            int depth = 2 + (int) Math.round(8 * Math.sqrt(t) * (0.6 + 0.6 * Noise.value2(x * 0.35, z * 0.35, SEED + 73)));
            for (int y = top - depth; y <= top; y++) {
                String b = y == top ? SAND : (y == top - 1 ? (t < 0.2 ? SST : SAND) : SST);
                if (t < 0.15 && y < top && y >= top - 2) b = h(x, y, z, 75) < 0.5 ? SMOOTH : SST;
                set(x, y, z, b);
            }
            // coral bands on the outer faces (render bottom right: red / magenta / yellow strips)
            if (t < 0.18) {
                int band = (int) (Noise.value2(angleOf(x - f.cx, z - f.cz) * 0.08, top, SEED + 77) * 5);
                String col = band == 0 ? RED_BAND : band == 1 ? MAGENTA_BAND : band == 2 ? YELLOW_BAND : null;
                if (col != null) set(x, top - 2, z, col);
            }
        }
        f = Frame.snapped(a, SPAWN_R);   // props on a hole-free grid
        // terraces (000030, 000301, 000749): back third 3 high, middle band 1-2, front flat; spawn pad stays flat
        for (int u = -14; u <= 14; u++) for (int v = -16; v <= 16; v++) {
            int x = f.x(u, v), z = f.z(u, v);
            if (!SAND.equals(get(x, 0, z))) continue;
            if (u >= -2 && u <= 2 && v >= 0 && v <= 4) continue;         // spawn points (spawnsOn: u +-1, v 1..3)
            // finer noise: the real spawns are broken up everywhere into 1-block sandstone ledges (000010, 000749)
            double n = Noise.value2(x * 0.18, z * 0.18, SEED + 97 + k);
            double n2 = Noise.value2(x * 0.42, z * 0.42, SEED + 98 + k);
            int lv = u >= 6 ? 3 : u >= 2 ? (n > 0.45 ? 2 : 1) : (n > 0.72 ? 1 : 0);
            if (n2 > 0.58) lv++;                                           // scattered ledge blocks
            if (lv > 0 && u < 6 && n2 < 0.22) lv--;                        // and dips between them
            for (int y = 1; y <= lv; y++) {
                String b = y == lv ? (n2 > 0.66 ? CUT : SAND) : (h(x, y, z, 99) < 0.35 ? STONE : SST);
                set(x, y, z, b);
            }
        }
        // stone cliff walls 4-6 high on the back corners and one flank (000030, 000301)
        int[][] walls = {{7, -9, 4, 3, 6}, {7, 6, 4, 4, 5}, {-1, 10, 5, 2, 4}};   // u0, v0, length(v), depth(u), height
        for (int[] w : walls) for (int du = 0; du < w[3]; du++) for (int dv = 0; dv < w[2]; dv++) {
            int x = f.x(w[0] + du, w[1] + dv), z = f.z(w[0] + du, w[1] + dv);
            if (get(x, 0, z) == null) continue;
            int hh = w[4] - (h(x, 3, z, 101) < 0.3 ? 1 : 0);
            for (int y = 1; y <= hh; y++) set(x, y, z, y > hh - 2 && h(x, y, z, 103) < 0.5 ? SST : (h(x, y, z, 105) < 0.3 ? ANDESITE : STONE));
        }
        // terracotta floor in front of the walls (000301, 000030: the reddish-brown floor)
        for (int u = 1; u <= 5; u++) for (int v = -8; v <= -3; v++) {
            int x = f.x(u, v), z = f.z(u, v);
            int gy = groundY(x, z);
            if (gy != Integer.MIN_VALUE && gy <= 2 && h(x, 0, z, 107) < 0.85) set(x, gy, z, TERRA);
        }
        // stone outcrop with a blast furnace (000450) and a water pool rimmed with stone (000219)
        for (int u = -2; u <= 0; u++) for (int v = 7; v <= 9; v++) {
            int hgt = (u == -2 ? 2 : 4) - (v == 9 ? 1 : 0);
            for (int y = 1; y <= hgt; y++) setL(f, u, y, v, (u + v + y) % 3 == 0 ? ANDESITE : STONE);
        }
        setL(f, -3, 1, 8, "blast_furnace[facing=" + yawFacing(a) + "]");
        for (int u = -10; u <= 0; u++) for (int v = -11; v <= 0; v++)
            if (SAND.equals(get(f.x(u, v), 0, f.z(u, v))) && h(f.x(u, v), 0, f.z(u, v), 87) < 0.9) setL(f, u, 0, v, (u * 5 + v) % 4 == 0 ? ANDESITE : STONE);
        for (int u = -8; u <= -1; u++) for (int v = -9; v <= -1; v++) {
            boolean rim = u == -8 || u == -1 || v == -9 || v == -1;
            if (rim) setL(f, u, 0, v, (u + v) % 3 == 0 ? ANDESITE : STONE);
            else {
                setL(f, u, 0, v, WATER);
                setL(f, u, -1, v, SAND);
                setL(f, u, -2, v, SST);
                if (((u * 7 + v * 3 + k) & 3) == 0) setL(f, u, -1, v, FANS[(u * 3 + v + k * 7 + 50) % 5].replace("_fan", "") + "[waterlogged=true]");
            }
        }
        // terracotta steps beside the pool (000030, 000219, 000310)
        int[][] terr = {{0, -3, 1}, {1, -3, 2}, {1, -4, 1}, {0, -2, 1}, {2, -3, 1}};
        for (int[] t : terr) for (int y = 1; y <= t[2]; y++) setL(f, t[0], y, t[1], TERRA);
        // bushes (jungle leaves) and giant kelp (000010, 000030, 000222)
        bush(f, 5, 9, 2);
        bush(f, -10, 8, 1);
        bush(f, 10, -4, 2);
        bush(f, 4, -12, 1);       // more jungle-leaf bushes on the ledges (000010, 000749)
        bush(f, -6, 12, 2);
        bush(f, 8, 2, 1);
        kelp(f, 8, -5, 10, 0);
        kelp(f, 9, -3, 7, 1);
        kelp(f, 2, 11, 9, 1);
        kelp(f, -9, 4, 8, 0);
        // coral plants on the sand (000100, 000301): fans and plants; dead bush
        for (int u = -12; u <= 12; u++) for (int v = -15; v <= 15; v++) {
            int x = f.x(u, v), z = f.z(u, v);
            for (int y = 3; y >= -2; y--) {
                if (!SAND.equals(get(x, y, z)) || !air(x, y + 1, z)) continue;
                double d = h(x, y, z, 83);
                if (d < 0.07) set(x, y + 1, z, FANS[(int) (h(x, y, z, 85) * FANS.length)]);
                else if (d < 0.085) set(x, y + 1, z, "dead_bush");
                break;
            }
        }
        // crafting table + spawn barrel near the pool (000237 / Grian spawn)
        setL(f, -3, 1, -11, "crafting_table");
        int bx = f.x(-2, -11), bz = f.z(-2, -11);
        set(bx, 1, bz, BARREL);
        m.chests.add(new SkyModel.Chest(bx, 1, bz, "spawn", wedge >= 0 ? "spawn:" + wedge : "outer"));
        m.islands.add(new SkyModel.Island("spawn" + k, Theme.SPAWN, "coral_reef", f.x(0, 0), 0, f.z(0, 0), 14));
    }

    private void bush(Frame f, int u0, int v0, int r) {
        for (int du = -r; du <= r; du++) for (int dv = -r; dv <= r; dv++) for (int dy = 1; dy <= r + 1; dy++) {
            if (Math.abs(du) + Math.abs(dv) + (dy - 1) > r + 1) continue;
            int x = f.x(u0 + du, v0 + dv), z = f.z(u0 + du, v0 + dv);
            int base = groundY(x, z);
            if (base == Integer.MIN_VALUE) continue;
            setIfAir(x, base + dy, z, JUNGLE_LEAVES);
        }
    }

    int groundY(int x, int z) {
        for (int y = 6; y >= -4; y--) if (!air(x, y, z)) return y;
        return Integer.MIN_VALUE;
    }

    /** Giant kelp: zigzag column of green blocks (000030, 000222, 000310). */
    private void kelp(Frame f, int u0, int v0, int hgt, int dir) {
        int x0 = f.x(u0, v0), z0 = f.z(u0, v0);
        int base = groundY(x0, z0);
        if (base == Integer.MIN_VALUE) return;
        int off = 0;
        for (int i = 1; i <= hgt; i++) {
            if (i % 3 == 0) off = off == 0 ? 1 : 0;
            int x = f.x(u0, v0 + (dir == 0 ? off : -off)), z = f.z(u0, v0 + (dir == 0 ? off : -off));
            set(x, base + i, z, KELP);
            if (i % 3 == 2 && i < hgt - 1) {
                int lx = f.x(u0 + 1, v0 + (dir == 0 ? off : -off)), lz = f.z(u0 + 1, v0 + (dir == 0 ? off : -off));
                set(lx, base + i, lz, KELP);   // leaf blade
            }
        }
    }

    private void spawnsOn(int wedge, int k) {
        double a = k * 36.0;
        Frame f = new Frame(a, SPAWN_R);
        float yaw = (float) ((a + 180) % 360);
        if (yaw > 180) yaw -= 360;
        int[][] off = {{-1, 1}, {1, 1}, {-1, 3}, {1, 3}};
        for (int[] o : off) {
            int x = f.x(o[0], o[1]), z = f.z(o[0], o[1]);
            m.spawns.add(new SkyModel.Spawn(wedge, x + 0.5, 1, z + 0.5, yaw));
        }
    }

    // ------------------------------------------------------------------ floating coral chunks, jellyfish, ring

    /** Small floating sand chunk with tall purple coral "trees" (000010, 000030, 000237). */
    private void coralChunk(double a, double r, int y, int variant) {
        Frame f = Frame.snapped(a, r);
        for (int u = -3; u <= 3; u++) for (int v = -3; v <= 3; v++) {
            int x = f.x(u, v), z = f.z(u, v);
            double d = Math.sqrt(f.u(x, z) * f.u(x, z) + f.v(x, z) * f.v(x, z));
            if (d > 2.6 + h(x, 0, z, 91) * 0.6) continue;
            set(x, y, z, SAND);
            set(x, y - 1, z, d < 1.8 ? SST : SMOOTH);
            if (d < 1.2) set(x, y - 2, z, SST);
        }
        int[][] trees = variant == 0 ? new int[][]{{-1, -1, 4}, {1, 0, 5}, {0, 2, 3}}
                : variant == 1 ? new int[][]{{0, -1, 5}, {-1, 1, 3}, {1, 2, 4}} : new int[][]{{0, 0, 4}, {1, -2, 3}};
        for (int[] t : trees) {
            int x = f.x(t[0], t[1]), z = f.z(t[0], t[1]);
            for (int i = 1; i <= t[2]; i++) set(x, y + i, z, PURPLE);
            int bx = f.x(t[0] + 1, t[1]), bz = f.z(t[0] + 1, t[1]);
            set(bx, y + t[2] - 1, bz, PURPLE);
            set(bx, y + t[2], bz, PURPLE);
        }
        set(f.x(-2, 1), y + 1, f.z(-2, 1), "tube_coral_fan");
        set(f.x(2, -1), y + 1, f.z(2, -1), "brain_coral_fan");
    }

    /** Floating jellyfish (000030, 000237, 000310): round cap, glassy skirt, hanging tentacles. */
    private void jellyfish(double a, double r, int y, int type) {
        int cx = px(a, r), cz = pz(a, r);
        String cap = type == 0 ? PURPLE : "black_concrete";
        String spot = type == 0 ? "magenta_concrete" : "pink_concrete";
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 0; dy <= 2; dy++) {
            double d = dx * dx / 5.0 + dz * dz / 5.0 + dy * dy / 6.0;
            if (d > 1.05) continue;
            boolean shell = d > 0.45 || dy == 0;
            if (!shell) continue;
            String b = dy == 0 ? "lime_stained_glass" : (h(cx + dx, y + dy, cz + dz, 93) < 0.2 ? spot : cap);
            set(cx + dx, y + dy, cz + dz, b);
        }
        int[][] tent = {{-1, -1}, {1, 1}, {-1, 1}, {1, -1}, {0, 0}};
        for (int[] t : tent) {
            int len = 3 + (Math.abs(t[0] + t[1]) % 2);
            for (int i = 1; i <= len; i++) set(cx + t[0], y - i, cz + t[1], "lime_stained_glass_pane");
        }
    }

    /** The red diamond ring hanging in the sky over the mid (render, 000120, 000310, 000450). */
    private void ring() {
        int hd = 7;
        for (int x = -hd - 1; x <= hd + 1; x++) for (int z = -hd - 1; z <= hd + 1; z++) {
            int d = Math.abs(x) + Math.abs(z);
            if (d == hd || d == hd - 1) set(x, Y_RING, z, RING);
            if (d == hd) set(x, Y_RING + 1, z, RING);
        }
    }

    // ------------------------------------------------------------------ physics safety

    /**
     * Gravity and fluid safety: sand with air below gets sandstone under it; water may only touch solid blocks or
     * water (it is placed without physics, but any neighbour update would let an open edge flow).
     */
    private void settle() {
        java.util.List<int[]> sand = new java.util.ArrayList<>(), water = new java.util.ArrayList<>();
        m.blocks.forEach((x, y, z, b) -> {
            if (b.equals(SAND) || b.equals("gravel")) sand.add(new int[]{x, y, z});
            if (b.equals(WATER)) water.add(new int[]{x, y, z});
        });
        for (int[] p : sand) if (air(p[0], p[1] - 1, p[2])) set(p[0], p[1] - 1, p[2], SST);
        int[][] nb = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}};
        for (int[] p : water) for (int[] n : nb) {
            String b = get(p[0] + n[0], p[1] + n[1], p[2] + n[2]);
            if (b == null || (!b.equals(WATER) && !solid(b))) {
                set(p[0] + n[0], p[1] + n[1], p[2] + n[2], n[1] < 0 ? SAND : STONE);
            }
        }
        // coral plants / fans / seagrass / dead bush / flowers need a full block below
        java.util.List<int[]> plants = new java.util.ArrayList<>();
        m.blocks.forEach((x, y, z, b) -> { if (isPlant(b)) plants.add(new int[]{x, y, z}); });
        for (int[] p : plants) { String b = get(p[0], p[1] - 1, p[2]); if (b == null || !solid(b)) set(p[0], p[1], p[2], null); }
    }

    static boolean isPlant(String b) {
        return b.contains("coral") && !b.contains("block") || b.startsWith("seagrass") || b.equals("dead_bush")
                || b.equals("short_grass") || b.equals("dandelion") || b.equals("poppy") || b.equals("orange_tulip");
    }

    static boolean solid(String b) {
        return !(isPlant(b) || b.startsWith(WATER) || b.contains("fence") || b.contains("pane") || b.contains("slab")
                || b.contains("leaves") || b.contains("lantern") || b.contains("ladder") || b.contains("campfire"));
    }

    // ------------------------------------------------------------------ bounds + notes

    private void finish() {
        int[] b = {Integer.MAX_VALUE, Integer.MIN_VALUE};
        double[] r = {0};
        m.blocks.forEach((x, y, z, s) -> {
            b[0] = Math.min(b[0], y);
            b[1] = Math.max(b[1], y);
            if (y > Y_SEABED + 2) r[0] = Math.max(r[0], x * x + z * z);   // the seabed does not set the play radius
        });
        m.minY = b[0];
        m.maxY = b[1];
        m.mapRadius = (int) Math.ceil(Math.sqrt(r[0]));
        m.spawnRadius = SPAWN_R;
        m.midRadius = (int) Math.round(BOWL_SLOPE);
        m.islands.add(new SkyModel.Island("mid", Theme.MID, "coral_mid", 0, Y_RIM, 0, (int) MID_R));
        m.notes.put("map", "Coral (MCC Sky Battle) - recreation; map by Noxcrew / Minecraft Championship");
        m.notes.put("centre.y", String.valueOf(Y_SAND));   // sand floor of the bowl (spectator / border centre)
        m.notes.put("map.name", "Coral");
        m.notes.put("coral.spawns", String.valueOf(SPAWNS));
        m.notes.put("coral.seabed.y", String.valueOf(Y_SEABED));
        m.notes.put("coral.barrels", String.valueOf(m.chests.size()));
    }
}
