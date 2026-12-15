package com.mcm.games.skybattle.map;

import com.mcm.games.skybattle.SkyModel;
import com.mcm.games.skybattle.SkyModel.Theme;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * MCC Sky Battle map <b>Blizzard</b> (MCC Absolute Zero), a deterministic recreation from the reference images in
 * {@code game-plugins/research/mcc_archive/sky_battle/map_refs/blizzard/}. Layout plan, sources and guesses:
 * {@code game-plugins/SkyBattle/BLIZZARD_BUILD.md}.
 *
 * <p><b>Permission and credit:</b> Blizzard is an official MCC Sky Battle map built by <b>Noxcrew</b> for the
 * <b>Minecraft Championship</b>. Noxcrew publicly allowed recreations of it; this class is such a recreation.
 * Credit the map to Noxcrew / Minecraft Championship wherever it is shown, named or shipped.
 *
 * <p>Pure Java, same {@link SkyModel} contract as {@link SkyBattleMap}: centre (0,0) is the middle of the castle
 * courtyard, y = 0 is the spawn pad surface block row (players stand at y = 1). The map is fixed: 10 spawn pods at
 * angles {@code k * 36} degrees (from +Z towards -X); fewer teams get evenly spread pods, more than 10 share pods.
 */
public final class BlizzardMap {

    public static final int PODS = 10;

    // ---- layout (blocks; see BLIZZARD_BUILD.md for which image each number comes from)
    static final int POD_R = 70;          // pod centre radius
    static final int GONDOLA_R = 51;      // gondola centre radius (on the pod line, between pod and castle)
    static final int SLOT_R = 57;         // station / lighthouse islands (between pods)
    static final double R_IN = 29.0;      // castle inner face (courtyard radius)
    static final double R_CREST = 33.5;   // crest ridge centre
    static final double R_WALK = 39.0;    // outer ice-brick walkway starts here
    static final double R_EDGE = 43.0;    // outer walkway edge (stepped +-1)
    static final double R_SKIRT = 41.0;   // white outer skirt face
    static final int MAST_R = 33;          // on the crest ridge so the mast stands on the peak
    static final int Y_PARAPET = 18;      // inner parapet / walkway top (castle sits above the pods: frames 0:57, 10:10)
    static final int Y_WALK = 15;         // outer walkway top
    static final int Y_WALL_BOTTOM = 0;
    static final int Y_SKIRT_BOTTOM = -3;

    // ---- palette
    static final String ICE = "packed_ice", BRICK = "blue_ice", CLEAR = "ice", WHITE = "white_concrete",
            SNOW = "snow_block", ICICLE = "white_stained_glass_pane",
            ORANGE = "orange_concrete",
            GREY = "polished_basalt", LIP = "polished_deepslate_stairs",
            YELLOW = "yellow_concrete", GOLD = "gold_block", CORNER_WHITE = "white_concrete",
            BAMBOO = "yellow_concrete", BAMBOO_SL = "bamboo_slab", MOSAIC = "bamboo_mosaic",
            MAST = "black_concrete", CABLE = "black_concrete",
            RED = "bricks", RWHITE = "white_concrete", ROOF = "waxed_cut_copper", ROOF_SL = "waxed_cut_copper_slab",
            BARREL = "barrel[facing=up]", CHAIN = "chain[axis=y]", RAIL = "iron_bars", CURTAIN = "red_wool";

    private static final long SEED = 0x8112_2A2DL;   // fixed: the map is the same every game

    private final SkyModel m;
    private final Random rnd = new Random(SEED);

    private BlizzardMap(SkyModel m) { this.m = m; }

    /** Build Blizzard for {@code teams} teams (seed is ignored: the map is fixed). */
    public static SkyModel generate(int teams, long seed) {
        SkyModel m = new SkyModel(Math.max(1, teams), seed);
        BlizzardMap b = new BlizzardMap(m);
        b.build(Math.max(1, teams));
        Settle.apply(m);   // panes / bars / fences connect, bubble columns (blocks are placed without updates)
        return m;
    }

    // ------------------------------------------------------------------ geometry helpers

    static int px(double angDeg, double r) { return (int) Math.round(-Math.sin(Math.toRadians(angDeg)) * r); }
    static int pz(double angDeg, double r) { return (int) Math.round(Math.cos(Math.toRadians(angDeg)) * r); }

    /** Angle of a column in the pod convention (0 = +Z, increasing towards -X), 0..360. */
    static double angleOf(double x, double z) {
        double a = Math.toDegrees(Math.atan2(-x, z));
        return a < 0 ? a + 360 : a;
    }

    void set(int x, int y, int z, String b) { m.blocks.set(x, y, z, b); }
    boolean air(int x, int y, int z) { return m.blocks.get(x, y, z) == null; }
    void setIfAir(int x, int y, int z, String b) { if (air(x, y, z)) set(x, y, z, b); }

    double h(int x, int y, int z, long salt) { return Noise.hash01(x, y, z, SEED + salt); }

    /** Pod index used by wedge w (wedges spread evenly over the 10 pods). */
    static int podOf(int wedge, int wedges) {
        if (wedges >= PODS) return wedge % PODS;
        return (int) Math.round(wedge * (double) PODS / wedges) % PODS;
    }

    // ------------------------------------------------------------------ build

    private void build(int teams) {
        castle();
        courtyard();
        int[] owner = new int[PODS];
        java.util.Arrays.fill(owner, -1);
        for (int w = 0; w < teams; w++) if (owner[podOf(w, teams)] < 0) owner[podOf(w, teams)] = w;
        for (int k = 0; k < PODS; k++) {
            double a = k * 36.0;
            mast(a);
            gondola(k, a, owner[k]);
        }
        cablesAlongCrest();
        for (int j = 0; j < PODS; j++) {
            double a = 18 + 36.0 * j;
            if (j % 2 == 0) station(a); else lighthouse(a);
        }
        for (int k = 0; k < PODS; k++) pod(k, k * 36.0, owner[k]);
        // spawns for every wedge (more than 10 wedges share pods)
        for (int w = 0; w < teams; w++) spawnsOnPod(w, podOf(w, teams));
        floes();
        finish();
    }

    // ------------------------------------------------------------------ castle ring

    /** Crest top height for a column of the ring between R_IN and R_WALK. */
    int crestTop(double a0, double r0, int x, int z) {
        // evaluated on 3x3 cells: clean terraces at the masts, flat walkable saddles between (render)
        double cxx = Math.floorDiv(x, 3) * 3 + 1.0, czz = Math.floorDiv(z, 3) * 3 + 1.0;
        double a = angleOf(cxx, czz), r = Math.sqrt(cxx * cxx + czz * czz);
        double d = Math.abs(((a % 36) + 36) % 36);
        d = Math.min(d, 36 - d);                                   // 0 at a mast, 18 midway
        double t = Math.abs(r - R_CREST) / 4.6;
        if (t >= 1) return Integer.MIN_VALUE;
        if (d >= 11) return Y_PARAPET;                                   // flat walkable saddle
        int level = (int) Math.round((1 - d / 11.0) * 5 * (1 - t * t));  // 0..5 terraces
        return Y_PARAPET + 2 * level;                                    // 2-block risers, peak Y_PARAPET+10
    }

    private void castle() {
        int R = (int) Math.ceil(R_EDGE + 2);
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            double r = Math.sqrt(x * x + z * z);
            if (r < R_IN || r > R_EDGE + 1.5) continue;
            double a = angleOf(x, z);
            int top, bottom;
            // ragged underside
            double rag = Noise.value2(a * 0.6, r * 0.5, SEED + 11);
            if (r < R_WALK - 1) {
                top = Math.max(Y_PARAPET, crestTop(a, r, x, z));
                bottom = Y_WALL_BOTTOM - (int) Math.round(rag * 4);
            } else if (r <= R_SKIRT) {
                top = Math.max(Y_WALK, crestTop(a, r, x, z));
                bottom = Y_SKIRT_BOTTOM + (int) Math.round(rag * 3);
            } else {
                top = Y_WALK;
                bottom = Y_WALK - 2;
            }
            for (int y = bottom; y <= top; y++) {
                if (y > Y_WALK && r > R_WALK + 0.5) continue;
                // stepped outer ledge: alternate courses stick out
                if (r > R_EDGE - 1) {
                    double edge = R_EDGE + (y == Y_WALK - 1 ? 1.0 : 0);
                    if (r > edge) continue;
                }
                set(x, y, z, ringMat(x, y, z, r, a, top, bottom));
            }
            // icicles under the ring (inner part only, the skirt bottom is plain)
            if (r < R_WALK - 2 && h(x, 1, z, 31) < 0.10) icicle(x, bottom - 1, z, 1 + (int) (h(x, 2, z, 31) * 3));
        }
        // alcoves in the inner face (white snow floor + barrel), between the wall decks
        for (int i = 0; i < 5; i++) alcove(36 + 72 * i);
    }

    String ringMat(int x, int y, int z, double r, double a, int top, int bottom) {
        int col = (int) Math.floor(a * 1.6);        // ~1 block wide angular columns at the faces
        if (r < R_IN + 1.2) {                           // inner face
            if (y >= Y_PARAPET - 2 && y <= Y_PARAPET) return BRICK;
            if (y >= Y_PARAPET - 6 && y <= Y_PARAPET - 3) {
                int drip = (int) (Noise.hash01(col, 7, 0, SEED) * 2.6);   // packed ice tongues into the white band
                return (Y_PARAPET - 3 - y) < drip ? ICE : (((col & 1) == 0) ? WHITE : "snow_block");
            }
            if (y < Y_PARAPET - 6) return Noise.hash01(col, 9, 0, SEED) < 0.33 ? BRICK : ICE;
            return ICE;
        }
        if (r > R_WALK - 0.5) {                         // outer walkway + skirt
            if (y >= Y_WALK - 3 && y <= Y_WALK) return BRICK;
            if (r > R_SKIRT - 1.3 && y < Y_WALK - 3) {
                double hd = Noise.hash01(col, 13, 0, SEED);
                int drip = (int) (hd * 3);   // short tongues only; white runs down to the skirt bottom
                if (y > bottom) return (Y_WALK - 4 - y) < drip ? ICE : (((col & 1) == 0) ? WHITE : "snow_block");
                return ICE;
            }
            return ICE;
        }
        return ICE;                                     // crest + core
    }

    private void alcove(double a) {
        int cx = px(a, R_IN + 1), cz = pz(a, R_IN + 1);
        int floor = Y_PARAPET - 9;   // -5
        for (int x = cx - 3; x <= cx + 3; x++) for (int z = cz - 3; z <= cz + 3; z++) {
            double r = Math.sqrt(x * x + z * z);
            if (r < R_IN - 0.5 || r > R_IN + 3.2) continue;
            // 3 wide along the tangent
            double ang = angleOf(x, z);
            double da = Math.abs(ang - a); if (da > 180) da = 360 - da;
            if (da * Math.PI / 180 * r > 1.6) continue;
            if (r < R_IN) continue;
            set(x, floor, z, SNOW);
            for (int y = floor + 1; y <= floor + 3; y++) set(x, y, z, null);
        }
        // little white sill sticking into the courtyard (render: white blocks under the barrels)
        int sx = px(a, R_IN - 0.5), sz = pz(a, R_IN - 0.5);
        set(sx, floor, sz, SNOW);
        int bx = px(a, R_IN + 2), bz = pz(a, R_IN + 2);
        set(bx, floor + 1, bz, BARREL);
        m.chests.add(new SkyModel.Chest(bx, floor + 1, bz, "mid", "mid"));
    }

    // ------------------------------------------------------------------ courtyard decks

    private void courtyard() {
        // two big central decks (render: centre, side by side, low) and a small gold + barrel chunk between them
        deck(-9, 3, 9.0, 7.5, Y_PARAPET - 5, 2, true);
        deck(9, -2, 9.5, 8.0, Y_PARAPET - 4, 2, true);
        // best loot sits on the two central decks
        set(-9, Y_PARAPET - 4, 3, BARREL);
        m.chests.add(new SkyModel.Chest(-9, Y_PARAPET - 4, 3, "mid", "mid"));
        set(9, Y_PARAPET - 3, -2, BARREL);
        m.chests.add(new SkyModel.Chest(9, Y_PARAPET - 3, -2, "mid", "mid"));
        int gx = 1, gz = 11, gy = Y_PARAPET - 8;
        for (int x = gx - 1; x <= gx + 1; x++) for (int z = gz - 1; z <= gz + 1; z++) {
            set(x, gy, z, ICE);
            set(x, gy - 1, z, ICE);
        }
        set(gx, gy - 2, gz, ICE);
        icicle(gx, gy - 3, gz, 2);
        set(gx, gy + 1, gz, BARREL);
        m.chests.add(new SkyModel.Chest(gx, gy + 1, gz, "mid", "mid"));
        set(gx + 1, gy + 1, gz, GOLD); set(gx - 1, gy + 1, gz, GOLD); set(gx, gy + 1, gz + 1, GOLD); set(gx, gy + 1, gz - 1, GOLD);
        // wall decks near the inner face (render: far left / far right decks, frame 3:30 ledge decks), gold on top
        for (int i = 0; i < 5; i++) {
            double a = 72 * i;
            int cx = px(a, 24.5), cz = pz(a, 24.5);
            int top = Y_PARAPET - 2;
            deck(cx, cz, 6.5, 6.5, top, 2, false);
            set(cx, top + 1, cz, BARREL);
            m.chests.add(new SkyModel.Chest(cx, top + 1, cz, "mid", "mid"));
            // a gold plus (render: 5 gold in a plus on the far-left deck)
            int gx2 = px(a + 7, 24), gz2 = pz(a + 7, 24);
            set(gx2, top + 1, gz2, GOLD);
            set(gx2 + 1, top + 1, gz2, GOLD);
            set(gx2, top + 1, gz2 + 1, GOLD);
        }
    }

    /** Floating ice deck: flat packed-ice top at {@code top}, rounded edge, tapered underside with icicles. */
    private void deck(int cx, int cz, double rx, double rz, int top, int thick, boolean wobble) {
        int R = (int) Math.ceil(Math.max(rx, rz)) + 2;
        for (int x = cx - R; x <= cx + R; x++) for (int z = cz - R; z <= cz + R; z++) {
            double qx = Math.floorDiv(x - cx, 2) * 2 + 1, qz = Math.floorDiv(z - cz, 2) * 2 + 1;   // 2x2 cells
            double dx = qx / rx, dz = qz / rz;
            double d = Math.sqrt(dx * dx + dz * dz);
            double edge = 1 + (Noise.value2(x * 0.45, z * 0.45, SEED + 41) - 0.5) * 0.2;
            if (d > edge) continue;
            int depth = thick + (d < 0.5 * edge ? 1 : 0);
            for (int y = top - depth; y <= top; y++) set(x, y, z, ICE);
            if (d > 0.7 * edge && h(x, 3, z, 47) < 0.5) icicle(x, top - depth - 1, z, 1 + (int) (h(x, 4, z, 47) * 3));
        }
    }

    /** Hanging icicle: packed ice then a thin pane tip. */
    private void icicle(int x, int y, int z, int len) {
        for (int i = 0; i < len; i++) {
            int yy = y - i;
            if (!air(x, yy, z)) return;
            set(x, yy, z, i == len - 1 ? ICICLE : (i == 0 && len > 2 ? ICE : ICICLE));
        }
    }

    // ------------------------------------------------------------------ masts + cables

    int mastTop(double a) { return Y_PARAPET + 14; }   // 4-5 blocks above the Y_PARAPET+10 peak (render)

    private void mast(double a) {
        // single black post standing on the peak (render: thin dark posts, ~4-5 blocks proud of the ice)
        int x0 = px(a, MAST_R), z0 = pz(a, MAST_R);
        int top = mastTop(a);
        for (int y = Y_PARAPET; y <= top; y++) if (air(x0, y, z0)) set(x0, y, z0, MAST);
    }

    /**
     * Hanging cable: one block thick, stepped, with a parabolic sag (render: the black lines dip between masts, down
     * towards the saddles). Consecutive blocks always share a face so it reads as one line.
     */
    private void cable(int x0, int y0, int z0, int x1, int y1, int z1, double sag) {
        int dx = x1 - x0, dz = z1 - z0;
        int n = Math.max(1, Math.max(Math.abs(dx), Math.abs(dz)));
        int px = x0, pz = z0, py = y0;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            int x = (int) Math.round(x0 + dx * t), z = (int) Math.round(z0 + dz * t);
            int y = (int) Math.round(y0 + (y1 - y0) * t - sag * 4 * t * (1 - t));
            if (i > 0 && x != px && z != pz) setIfAir(x, py, pz, CABLE);    // no diagonal-only joins
            int lo = Math.min(py, y), hi = Math.max(py, y);
            if (i == 0) lo = hi = y;
            for (int yy = lo; yy <= hi; yy++) setIfAir(x, yy, z, CABLE);     // vertical steps stay connected
            px = x; pz = z; py = y;
        }
    }

    private void cablesAlongCrest() {
        for (int k = 0; k < PODS; k++) {
            double a0 = k * 36, a1 = (k + 1) * 36;
            int t = mastTop(a0);
            // sag the chord down to ~4 above the flat saddle
            cable(px(a0, MAST_R), t, pz(a0, MAST_R), px(a1, MAST_R), t, pz(a1, MAST_R), t - (Y_PARAPET + 4));
        }
    }

    // ------------------------------------------------------------------ pods

    private void pod(int k, double a, int wedge) {
        int cx = px(a, POD_R), cz = pz(a, POD_R);
        for (int u = -5; u <= 5; u++) for (int v = -5; v <= 5; v++) {
            int x = cx + u, z = cz + v;
            int c = Math.max(Math.abs(u), Math.abs(v));
            if (c <= 2) {
                set(x, 0, z, "white_wool");
                if (wedge >= 0) m.teamMarkers.add(new SkyModel.TeamMarker(x, 0, z, wedge, "_wool"));
                else set(x, 0, z, "light_gray_wool");
                set(x, -1, z, ORANGE);
            } else if (c == 3) {
                String facing = Math.abs(u) == 3 && Math.abs(v) == 3 ? null
                        : Math.abs(v) == 3 ? (v > 0 ? "south" : "north") : (u > 0 ? "east" : "west");
                set(x, 0, z, GREY);
                set(x, 1, z, facing == null ? CORNER_WHITE : LIP + "[facing=" + facing + ",half=bottom]");
            } else {
                // orange rim (2 wide), grey band below, yellow/gold corners
                boolean corner = Math.abs(u) >= 4 && Math.abs(v) >= 4;
                if (corner) {
                    set(x, 1, z, Math.abs(u) == 5 && Math.abs(v) == 5 ? GOLD : YELLOW);
                } else {
                    set(x, 1, z, ORANGE);
                }
                set(x, 0, z, GREY);
                set(x, -1, z, GREY);
            }
        }
        // orange basket / cone under the pod (frame 1:16: acacia steps tapering to a blunt point)
        int[] half = {4, 4, 3, 2, 1};
        for (int i = 0; i < half.length; i++) {
            int y = -2 - i, hw = half[i];
            for (int u = -hw; u <= hw; u++) for (int v = -hw; v <= hw; v++) {
                int x = cx + u, z = cz + v;
                set(x, y, z, ORANGE);
            }
        }
        set(cx, -7, cz, ORANGE);
        // the pod's own spawn barrel: on the pad, castle side (team-shared loot; an unowned pod's barrel is open to anyone)
        int bx = px(a, POD_R - 2), bz = pz(a, POD_R - 2);
        set(bx, 1, bz, BARREL);
        m.chests.add(new SkyModel.Chest(bx, 1, bz, "spawn", wedge >= 0 ? "spawn:" + wedge : "outer"));
        m.islands.add(new SkyModel.Island("pod" + k, Theme.SPAWN, "blizzard_pod", cx, 0, cz, 6));
    }

    private void spawnsOnPod(int wedge, int pod) {
        double a = pod * 36.0;
        int cx = px(a, POD_R), cz = pz(a, POD_R);
        float yaw = (float) ((a + 180) % 360);
        if (yaw > 180) yaw -= 360;
        int[][] off = {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}};
        for (int[] o : off) m.spawns.add(new SkyModel.Spawn(wedge, cx + o[0] + 0.5, 1, cz + o[1] + 0.5, yaw));
    }

    // ------------------------------------------------------------------ gondolas (yellow cabins on the pod line)

    private void gondola(int k, double a, int wedge) {
        int cx = px(a, GONDOLA_R), cz = pz(a, GONDOLA_R);
        int top = -2;  // basket rim (frame 0:57: basket just below the pod players' eye line)
        for (int u = -3; u <= 3; u++) for (int v = -3; v <= 3; v++) {
            set(cx + u, top, cz + v, GREY);
            set(cx + u, top - 1, cz + v, GREY);
            set(cx + u, top - 2, cz + v, ORANGE);
            set(cx + u, top - 3, cz + v, ORANGE);
        }
        for (int u = -2; u <= 2; u++) for (int v = -2; v <= 2; v++) set(cx + u, top - 4, cz + v, ORANGE);
        set(cx, top - 5, cz, ORANGE);
        // bright yellow hanger box with mosaic at the face centres (frame 0:57)
        for (int y = top + 1; y <= top + 4; y++) for (int u = -2; u <= 2; u++) for (int v = -2; v <= 2; v++) {
            boolean faceCentre = (Math.abs(u) == 2 && v == 0) || (Math.abs(v) == 2 && u == 0);
            set(cx + u, y, cz + v, faceCentre ? MOSAIC : BAMBOO);
        }
        // slot facing the castle and facing out
        int sx = Math.abs(Math.sin(Math.toRadians(a))) > 0.7 ? 1 : 0, sz = 1 - sx;
        for (int y = top + 2; y <= top + 3; y++) {
            set(cx + 2 * sx, y, cz + 2 * sz, MOSAIC);
            set(cx - 2 * sx, y, cz - 2 * sz, MOSAIC);
        }
        set(cx, top + 5, cz, BAMBOO_SL + "[type=bottom]");
        // short black arm from the outer walkway edge out over the gondola, then a chain drop
        // (frame 12:50: a dark beam leaves the castle and the gondola hangs under it; the render shows no
        // mast-to-gondola lines on the near side, so the masts only carry the crest chords)
        int hookY = Y_WALK + 1;
        for (double r = R_EDGE - 1; r <= GONDOLA_R; r += 0.5) setIfAir(px(a, r), hookY, pz(a, r), CABLE);
        for (int y = top + 6; y < hookY; y++) set(cx, y, cz, CHAIN);
        // gondola barrel (GUESS: no barrel is visible on the pods themselves). It hangs 19 blocks off the pod, so it is an
        // "outer" (belt) barrel; each pod gets its own reachable spawn barrel in pod().
        int bx = cx + (sx == 1 ? 0 : 3), bz = cz + (sx == 1 ? 3 : 0);
        set(bx, top + 1, bz, BARREL);
        m.chests.add(new SkyModel.Chest(bx, top + 1, bz, "outer", "outer"));
    }

    // ------------------------------------------------------------------ outer belt: ice islands

    /** Flat-topped ice island with a hanging icicle fringe (frames 0:52, 1:30). */
    private void iceIsland(int cx, int cz, double rx, double rz, int top, int depth) {
        int R = (int) Math.ceil(Math.max(rx, rz)) + 2;
        for (int x = cx - R; x <= cx + R; x++) for (int z = cz - R; z <= cz + R; z++) {
            double dx = (x - cx) / rx, dz = (z - cz) / rz;
            double d = Math.sqrt(dx * dx + dz * dz);
            double edge = 1 + (Noise.value2(x * 0.4, z * 0.4, SEED + 61) - 0.5) * 0.4;
            if (d > edge) continue;
            double f = 1 - d / edge;
            int dep = 1 + (int) Math.round(depth * Math.sqrt(f) * (0.6 + 0.6 * Noise.value2(x * 0.5, z * 0.5, SEED + 63)));
            for (int y = top - dep; y <= top; y++) set(x, y, z, y == top && h(x, 5, z, 65) < 0.12 ? SNOW : ICE);
            if (h(x, 6, z, 67) < 0.35) icicle(x, top - dep - 1, z, 1 + (int) (h(x, 7, z, 67) * 4));
        }
    }

    /** Orange lozenge platform with a grey underside (frames 1:30, 1:40). */
    private void orangePad(int cx, int y, int cz, int hu, int hv) {
        for (int u = -hu; u <= hu; u++) for (int v = -hv; v <= hv; v++) {
            boolean corner = Math.abs(u) == hu && Math.abs(v) == hv;
            if (corner) continue;
            boolean edge = Math.abs(u) == hu || Math.abs(v) == hv;
            if (edge) {
                set(cx + u, y - 2, cz + v, GREY);
                set(cx + u, y - 1, cz + v, ORANGE);
            } else {
                set(cx + u, y - 1, cz + v, GREY);
                set(cx + u, y, cz + v, ORANGE);
            }
        }
    }

    /** Red/white banded pillar (2x2), bands of 2 (frames 1:30, 2:15). */
    private void pillar(int x, int z, int y0, int y1) {
        for (int y = y0; y <= y1; y++) {
            String b = (((y - y0) / 2) % 2 == 0) ? RWHITE : RED;
            for (int u = 0; u <= 1; u++) for (int v = 0; v <= 1; v++) set(x + u, y, z + v, b);
        }
    }

    /** Copper-roofed lift station: ice island, two orange pads, red/white pillars, cut copper grid roof. */
    private void station(double a) {
        int cx = px(a, SLOT_R), cz = pz(a, SLOT_R);
        int top = -3;
        iceIsland(cx, cz, 9.5, 8.0, top, 6);
        // the pads sit along the tangent so the roof spans across them
        boolean alongX = Math.abs(Math.cos(Math.toRadians(a))) > 0.7;   // pod line mostly along z -> tangent along x
        int du = alongX ? 1 : 0, dv = 1 - du;
        for (int s = -1; s <= 1; s += 2) {
            int ox = cx + s * 4 * du, oz = cz + s * 4 * dv;
            orangePad(ox, top + 2, oz, alongX ? 3 : 2, alongX ? 2 : 3);
            pillar(ox - 1 + (alongX ? -1 : 0), oz - 1 + (alongX ? 0 : -1), top + 3, top + 9);
            pillar(ox + (alongX ? 1 : 0), oz + (alongX ? 0 : 1), top + 3, top + 9);
        }
        // roof: cut copper grid with a yellow bamboo stripe along the middle
        int ry = top + 10;
        int hu = alongX ? 8 : 4, hv = alongX ? 4 : 8;
        for (int u = -hu; u <= hu; u++) for (int v = -hv; v <= hv; v++) {
            boolean mid = alongX ? Math.abs(v) <= 1 : Math.abs(u) <= 1;
            boolean rim = Math.abs(u) == hu || Math.abs(v) == hv;
            set(cx + u, ry, cz + v, mid ? BAMBOO : ROOF);
            if (rim) set(cx + u, ry - 1, cz + v, mid ? BAMBOO_SL + "[type=top]" : ROOF_SL + "[type=top]");
        }
        // chains hanging from the roof down to a gold node between the pads (frame 1:30)
        for (int y = ry - 1; y >= top + 4; y--) set(cx, y, cz, CHAIN);
        set(cx, top + 1, cz, GOLD);
        set(cx + du, top + 1, cz + dv, GOLD);
        set(cx - du, top + 1, cz - dv, "gold_ore");
        // barrel under the roof, on the castle side, with a red curtain behind it (frame 2:15)
        int bx = px(a, SLOT_R - 4), bz = pz(a, SLOT_R - 4);
        set(bx, top + 1, bz, BARREL);
        m.chests.add(new SkyModel.Chest(bx, top + 1, bz, "outer", "outer"));
        int kx = px(a, SLOT_R + 5), kz = pz(a, SLOT_R + 5);
        for (int y = top + 1; y <= top + 5; y++) for (int s = -1; s <= 1; s++) set(kx + s * du, y, kz + s * dv, CURTAIN);
        m.islands.add(new SkyModel.Island("station" + Math.round(a), Theme.RUBBLE, "blizzard_station", cx, top, cz, 10));
    }

    /** Red/white striped lighthouse on a small ice island (frames 0:57, 0:66, 10:10). */
    private void lighthouse(double a) {
        int cx = px(a, SLOT_R + 2), cz = pz(a, SLOT_R + 2);
        int top = -2;
        iceIsland(cx, cz, 6.5, 6.5, top, 5);
        orangePad(cx, top + 2, cz, 4, 4);
        int y0 = top + 3, y1 = top + 19;
        for (int y = y0; y <= y1; y++) {
            String b = (((y - y0) / 3) % 2 == 0) ? RWHITE : RED;
            for (int u = -2; u <= 2; u++) for (int v = -2; v <= 2; v++) {
                if (Math.abs(u) == 2 && Math.abs(v) == 2) continue;
                boolean shell = Math.abs(u) == 2 || Math.abs(v) == 2 || (Math.abs(u) == 1 && Math.abs(v) == 1 && false);
                set(cx + u, y, cz + v, shell || y == y0 ? b : null);
            }
        }
        // balcony: cut copper ring + iron bars rail, yellow lamp room, copper cap
        int by = y1 + 1;
        for (int u = -4; u <= 4; u++) for (int v = -4; v <= 4; v++) {
            if (Math.abs(u) == 4 && Math.abs(v) == 4) continue;
            set(cx + u, by, cz + v, ROOF);
            if (Math.abs(u) == 4 || Math.abs(v) == 4) set(cx + u, by + 1, cz + v, RAIL);
        }
        for (int y = by + 1; y <= by + 3; y++) for (int u = -1; u <= 1; u++) for (int v = -1; v <= 1; v++)
            set(cx + u, y, cz + v, (Math.abs(u) == 1 && Math.abs(v) == 1) ? BAMBOO : (u == 0 && v == 0 ? "glowstone" : "yellow_stained_glass"));
        for (int u = -2; u <= 2; u++) for (int v = -2; v <= 2; v++) if (Math.abs(u) + Math.abs(v) <= 3) set(cx + u, by + 4, cz + v, ROOF);
        for (int u = -1; u <= 1; u++) for (int v = -1; v <= 1; v++) set(cx + u, by + 5, cz + v, ROOF);
        set(cx, by + 6, cz, RED);
        // barrel + gold on the balcony (castle side)
        int bx = px(a, SLOT_R - 1), bz = pz(a, SLOT_R - 1);
        set(bx, by + 1, bz, BARREL);
        m.chests.add(new SkyModel.Chest(bx, by + 1, bz, "outer", "outer"));
        int gx = px(a + 4, SLOT_R - 1), gz = pz(a + 4, SLOT_R - 1);
        if (air(gx, by + 1, gz)) set(gx, by + 1, gz, GOLD);
        m.islands.add(new SkyModel.Island("lighthouse" + Math.round(a), Theme.RUBBLE, "blizzard_lighthouse", cx, top, cz, 7));
    }

    // ------------------------------------------------------------------ ice floe field

    private void floes() {
        List<int[]> placed = new ArrayList<>();
        int want = 160, tries = 0;
        while (placed.size() < want && tries++ < 20000) {
            double r = 45 + rnd.nextDouble() * 26;
            double a = rnd.nextDouble() * 360;
            int x = px(a, r), z = pz(a, r);
            if (!clearForFloe(x, z)) continue;
            int y = -6 + rnd.nextInt(7);
            boolean ok = true;
            for (int[] p : placed) if (Math.abs(p[0] - x) + Math.abs(p[2] - z) < 5 && Math.abs(p[1] - y) < 3) { ok = false; break; }
            if (!ok) continue;
            int w = 2 + rnd.nextInt(2);   // chunky w x w clump with a (w-1) x (w-1) layer underneath
            for (int u = 0; u < w; u++) for (int v = 0; v < w; v++) {
                set(x + u, y, z + v, ICE);
                if (u < w - 1 && v < w - 1) set(x + u, y - 1, z + v, ICE);
            }
            if (rnd.nextDouble() < 0.3) set(x + rnd.nextInt(w), y, z + rnd.nextInt(w), SNOW);
            if (rnd.nextDouble() < 0.3) {
                int iu = rnd.nextInt(w - 1), iv = rnd.nextInt(w - 1);
                icicle(x + iu, y - 2, z + iv, 1 + rnd.nextInt(2));
            }
            placed.add(new int[]{x, y, z});
        }
        m.notes.put("blizzard.floes", String.valueOf(placed.size()));
    }

    private boolean clearForFloe(int x, int z) {
        for (int k = 0; k < PODS; k++) {
            double a = k * 36;
            if (dist(x, z, px(a, POD_R), pz(a, POD_R)) < 9) return false;
            if (dist(x, z, px(a, GONDOLA_R), pz(a, GONDOLA_R)) < 6) return false;
            double s = 18 + 36 * k;
            int sr = k % 2 == 0 ? SLOT_R : SLOT_R + 2;
            if (dist(x, z, px(s, sr), pz(s, sr)) < (k % 2 == 0 ? 13 : 9)) return false;
        }
        return Math.sqrt(x * x + z * z) > R_EDGE + 2.5;
    }

    static double dist(int x0, int z0, int x1, int z1) { return Math.sqrt((x0 - x1) * (x0 - x1) + (z0 - z1) * (z0 - z1)); }

    // ------------------------------------------------------------------ bounds + notes

    private void finish() {
        int[] b = {Integer.MAX_VALUE, Integer.MIN_VALUE};
        double[] r = {0};
        m.blocks.forEach((x, y, z, s) -> {
            b[0] = Math.min(b[0], y);
            b[1] = Math.max(b[1], y);
            r[0] = Math.max(r[0], x * x + z * z);
        });
        m.minY = b[0];
        m.maxY = b[1];
        m.mapRadius = (int) Math.ceil(Math.sqrt(r[0]));
        m.spawnRadius = POD_R;
        m.midRadius = (int) Math.round(R_IN);
        m.islands.add(new SkyModel.Island("castle", Theme.MID, "blizzard_castle", 0, Y_PARAPET, 0, (int) R_EDGE));
        m.notes.put("map", "Blizzard (MCC Sky Battle) - recreation; map by Noxcrew / Minecraft Championship");
        m.notes.put("centre.y", String.valueOf(Y_PARAPET - 4));   // top of the two central courtyard decks (spectator / border centre)
        m.notes.put("map.name", "Blizzard");
        m.notes.put("blizzard.pods", String.valueOf(PODS));
        m.notes.put("blizzard.barrels", String.valueOf(m.chests.size()));
    }
}
