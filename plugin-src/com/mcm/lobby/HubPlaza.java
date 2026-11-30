package com.mcm.lobby;

import java.util.ArrayList;
import java.util.List;

/** Arrival plaza (emblem mosaic, rings, hedges, lamps), player rankings riser, team pads with their column frame, sign gantries, banner gate, red-carpet approach, statues. */
final class HubPlaza {
    final HubGenerator g;
    final Draw d;
    final HubLayout L;
    static final int PX = HubGenerator.PLAZA_X, PZ = HubGenerator.PLAZA_Z, PR = HubGenerator.PLAZA_R;
    static final int Y = HubGenerator.GROUND;          // 70
    static final int AY = HubGenerator.APPROACH_Y;     // 73
    static final int GATE_Z = 33;

    HubPlaza(HubGenerator g) { this.g = g; this.d = g.d; this.L = g.L; }

    static double pr(int x, int z) { return Math.hypot(x + 0.5 - (PX + 0.5), z + 0.5 - (PZ + 0.5)); }
    static double pa(int x, int z) { double a = Math.toDegrees(Math.atan2(z - PZ, x - PX)); return a < 0 ? a + 360 : a; }

    /** Openings in the hedge ring (degrees, half-width). 270 = north (gate). */
    static final double[][] OPENINGS = {{270, 34}, {90, 7}, {0, 6}, {180, 6}, {45, 5}, {135, 5}};

    static boolean opening(double a) {
        for (double[] o : OPENINGS) {
            double diff = Math.abs(((a - o[0]) % 360 + 540) % 360 - 180);
            if (diff < o[1]) return true;
        }
        return false;
    }

    void build() {
        plaza();
        playerRiser();
        teamPads();
        gantries();
        approach();
        gate();
        statues();
        mascot();
        L.spawnX = PX; L.spawnY = Y + 1; L.spawnZ = PZ + 28; L.spawnYaw = 180f;
        L.label(PX + 0.5, Y + 5.2, PZ + 17.5, 0,
                "§6§l✦ MINECRAFT CHAMPIONSHIPS ✦\n§e← PLAYER RANKINGS   §8┃   §d↑ DECISION DOME   §8┃   §bTEAMS →");
        L.fireworkSpots.add(new double[]{PX + 0.5, Y + 40, PZ + 0.5});
        L.fireworkSpots.add(new double[]{PX - 25.5, Y + 35, GATE_Z});
        L.fireworkSpots.add(new double[]{PX + 25.5, Y + 35, GATE_Z});
    }

    // ------------------------------------------------------------------------------------------------ plaza floor
    void plaza() {
        for (int x = PX - PR - 2; x <= PX + PR + 2; x++) for (int z = PZ - PR - 2; z <= PZ + PR + 2; z++) {
            double rr = pr(x, z);
            if (rr > PR + 0.5) continue;
            double a = pa(x, z);
            for (int y = Y - 4; y < Y; y++) d.set(x, y, z, "stone");
            for (int y = Y + 1; y <= Y + 12; y++) d.air(x, y, z);
            d.set(x, Y, z, floor(x, z, rr, a));
            g.paved(x, z, Y);
            // hedge ring with openings
            if (rr > PR - 2.6 && !opening(a)) {
                boolean curb = rr <= PR - 1.9;
                d.set(x, Y, z, "stone_bricks");
                if (curb) { d.set(x, Y + 1, z, "stone_brick_slab[type=bottom]"); continue; }
                d.set(x, Y + 1, z, Draw.leaves(d.rnd(x, 1, z, 61) < 0.3 ? "azalea" : "oak"));
                d.set(x, Y + 2, z, Draw.leaves(d.rnd(x, 2, z, 62) < 0.2 ? "flowering_azalea" : d.rnd(x, 2, z, 63) < 0.3 ? "azalea" : "oak"));
                if (d.rnd(x, 3, z, 64) < 0.35) d.set(x, Y + 3, z, Draw.leaves("flowering_azalea"));
            }
        }
        // lamp posts
        for (int k = 0; k < 24; k++) {
            double a = k * 15.0 + 7.5;
            if (opening(a) || opening(a + 4) || opening(a - 4)) continue;
            int x = (int) Math.floor(PX + 0.5 + Math.cos(Math.toRadians(a)) * (PR - 4.0));
            int z = (int) Math.floor(PZ + 0.5 + Math.sin(Math.toRadians(a)) * (PR - 4.0));
            d.set(x, Y, z, "polished_andesite");
            d.set(x, Y + 1, z, "polished_blackstone_wall");
            d.set(x, Y + 2, z, "polished_blackstone_wall");
            d.set(x, Y + 3, z, "polished_blackstone_wall");
            d.set(x, Y + 4, z, "gold_block");
            d.set(x, Y + 5, z, "lantern[hanging=false]");
        }
        // planters with flowers at r=22 between spokes
        for (int k = 0; k < 8; k++) {
            double a = Math.toRadians(k * 45 + 22.5);
            int cx = (int) Math.floor(PX + 0.5 + Math.cos(a) * 25.5), cz = (int) Math.floor(PZ + 0.5 + Math.sin(a) * 25.5);
            if (k == 5 || k == 6) continue; // keep the north side open toward the gate
            for (int x = cx - 1; x <= cx + 1; x++) for (int z = cz - 1; z <= cz + 1; z++) {
                boolean rim = x != cx || z != cz;
                d.set(x, Y + 1, z, rim ? "stone_brick_wall" : "moss_block");
                if (!rim) {   // no bush in the planters (pfb #56: bushes ruined the plaza circle)
                    d.set(x, Y + 1, z, "moss_block");
                    d.set(x, Y + 2, z, "pink_tulip");
                }
            }
            String[] fl = {"red_tulip", "orange_tulip", "allium", "cornflower"};
            for (int x = cx - 1; x <= cx + 1; x++) for (int z = cz - 1; z <= cz + 1; z++)
                if ((x != cx || z != cz) && (x + z) % 2 == 0) { d.set(x, Y + 1, z, "moss_block"); d.set(x, Y + 2, z, fl[(k + x) & 3]); }
        }
    }

    String floor(int x, int z, double rr, double a) {
        // emblem mosaic (seen from above: gold top at the north)
        int S = 27;
        int c = x - PX + S / 2, r = z - PZ + S / 2;
        if (c >= 0 && c < S && r >= 0 && r < S) {
            String e = HubVenue.emblem(c, r, S);
            if (e != null) return e;
        }
        if (rr <= 15.0) return rr > 14.0 ? "gold_block" : (Math.floorMod(x + z, 2) == 0 ? "blue_terracotta" : "blue_concrete");
        if (rr <= 16.5) return Math.floorMod((int) Math.round(a / 7.5), 2) == 0 ? "polished_blackstone" : "ochre_froglight";
        if (rr <= 33.5) {
            // flush guide runners: South spawn -> centre, West -> leaderboard, East -> team booths
            if (x == PX && z >= PZ + 15 && z <= PZ + 27) {
                return Math.floorMod(z, 4) == 0 ? "ochre_froglight" : "gold_block";
            }
            if (z == PZ && ((x >= PX - 29 && x <= PX - 17) || (x >= PX + 17 && x <= PX + 26))) {
                return Math.floorMod(x, 4) == 0 ? "sea_lantern" : "gold_block";
            }
            // light points
            if ((rr > 21.4 && rr < 22.6 || rr > 29.4 && rr < 30.6) && Math.floorMod((int) Math.round(a / 2.5), 12) == 0) return "ochre_froglight";
            // radial spokes every 30 deg
            double spoke = Math.abs(((a % 30) + 30) % 30 - 15);
            if (spoke > 15 - 18.0 / Math.max(rr, 1)) return "smooth_stone";
            if (rr > 24.5 && rr < 25.5) return "polished_granite";
            // herringbone-ish brick/terracotta field
            int hb = Math.floorMod((x + 2 * z) / 2 + (Math.floorMod(z, 2) == 0 ? 0 : 1), 4);
            return switch (hb) {
                case 0 -> "bricks";
                case 1 -> d.pick(x, Y, z, 63, "terracotta", 3, "red_terracotta", 1);
                case 2 -> "granite";
                default -> d.pick(x, Y, z, 64, "orange_terracotta", 1, "terracotta", 2, "bricks", 1);
            };
        }
        if (rr <= 34.5) return "gold_block";
        return d.pick(x, Y, z, 65, "smooth_sandstone", 2, "cut_sandstone", 2, "stone_bricks", 1);
    }

    // ------------------------------------------------------------------------------------------------ player rankings riser
    /** One riser plinth: radial band, centre angle (deg, +z = south; 180 = west), half width (blocks), height above the floor. */
    record PSlot(double r0, double r1, double aDeg, double halfW, int h, int tier) {}

    static final PSlot[] RISER = {
            new PSlot(29.5, 33.5, 180.0, 2.4, 5, 0),     // 1st
            new PSlot(29.5, 33.5, 169.5, 2.4, 4, 0),     // 2nd (south = left, seen from inside the ring)
            new PSlot(29.5, 33.5, 190.5, 2.4, 3, 0),     // 3rd (north)
            new PSlot(25.0, 28.5, 166.5, 2.0, 2, 1),     // 4th..7th, south to north
            new PSlot(25.0, 28.5, 175.5, 2.0, 2, 1),
            new PSlot(25.0, 28.5, 184.5, 2.0, 2, 1),
            new PSlot(25.0, 28.5, 193.5, 2.0, 2, 1),
            new PSlot(21.0, 24.5, 167.4, 2.4, 1, 2),     // 8th..10th
            new PSlot(21.0, 24.5, 180.0, 2.4, 1, 2),
            new PSlot(21.0, 24.5, 192.6, 2.4, 1, 2)};
    /** "Your Placement" pillar: polar position (r, deg) on the brick field at the south end of the wing. */
    static final double PLACE_R = 27.5, PLACE_A = 146.0;

    private final java.util.Set<Long> colSet = new java.util.HashSet<>();

    /** Set a block and record its column for the in-place patch (HubPatches.STANDINGS). */
    private void s(int x, int y, int z, String b) {
        d.set(x, y, z, b);
        if (colSet.add(((long) x << 32) ^ (z & 0xffffffffL))) L.standingsCols.add(new int[]{x, z});
    }

    private static double angDiff(double a, double b) { return ((a - b) % 360 + 540) % 360 - 180; }

    private static boolean inSlot(PSlot ps, double r, double a) {
        if (r < ps.r0() || r >= ps.r1()) return false;
        return Math.abs(r * Math.sin(Math.toRadians(angDiff(a, ps.aDeg())))) <= ps.halfW();
    }

    /** Arc riser for the top-10 players on the west wing (r 21..33.5: never touches the black or the gold ring). */
    void playerRiser() {
        double cx = PX + 0.5, cz = PZ + 0.5;
        String[] metal = {"gold_block", "iron_block", "copper_block"};
        for (int k = 0; k < RISER.length; k++) {
            PSlot ps = RISER[k];
            List<int[]> cells = new ArrayList<>();
            for (int x = PX - 36; x <= PX - 16; x++) for (int z = PZ - 28; z <= PZ + 28; z++) {
                double dx = x + 0.5 - cx, dz = z + 0.5 - cz;
                double r = Math.hypot(dx, dz);
                double a = Math.toDegrees(Math.atan2(dz, dx)); if (a < 0) a += 360;
                if (!inSlot(ps, r, a)) continue;
                boolean taken = false;
                for (int j = 0; j < k; j++) if (inSlot(RISER[j], r, a)) { taken = true; break; }
                if (!taken) cells.add(new int[]{x, z});
            }
            java.util.Set<Long> own = new java.util.HashSet<>();
            for (int[] c : cells) own.add(((long) c[0] << 32) ^ (c[1] & 0xffffffffL));
            // trim metal by place (anemioa pfb #50): gold 1st, iron 2nd, copper 3rd; 4th+ plain quartz bricks
            String trim = k < 3 ? metal[k] : "quartz_bricks";
            for (int[] c : cells) {
                // trim around the WHOLE top edge (anemioa pfb #48; was the plaza-facing edge only)
                boolean edge = false;
                for (int[] dd : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
                    if (!own.contains(((long) (c[0] + dd[0]) << 32) ^ ((c[1] + dd[1]) & 0xffffffffL))) { edge = true; break; }
                for (int y = Y + 1; y <= Y + ps.h(); y++) {
                    String b = y == Y + ps.h() ? (edge ? trim : "smooth_quartz") : "cut_sandstone";
                    s(c[0], y, c[1], b);
                }
            }
            if (k < 3) {   // medal on the plaza-facing wall: a plus of metal around a chiselled quartz heart
                int[] f0 = faceCell(cells, ps, 0.0), fl = faceCell(cells, ps, -1.2), fr = faceCell(cells, ps, 1.2);
                for (int y = Y + 1; y <= Y + Math.min(ps.h(), 3); y++) s(f0[0], y, f0[1], y == Y + 2 ? "chiseled_quartz_block" : metal[k]);
                s(fl[0], Y + 2, fl[1], metal[k]);
                s(fr[0], Y + 2, fr[1], metal[k]);
            }
            double rc = (ps.r0() + ps.r1()) / 2;
            double sx = cx + Math.cos(Math.toRadians(ps.aDeg())) * rc, sz = cz + Math.sin(Math.toRadians(ps.aDeg())) * rc;
            L.playerSlots.add(new double[]{sx, Y + ps.h() + 1, sz, yawToward(sx, sz, cx, cz), ps.tier()});
        }
        // Your Placement: quartz pillar with a yellow cap on a 3x3 gold plate
        double pa = Math.toRadians(PLACE_A);
        int bx = (int) Math.floor(cx + Math.cos(pa) * PLACE_R), bz = (int) Math.floor(cz + Math.sin(pa) * PLACE_R);
        for (int x = bx - 1; x <= bx + 1; x++) for (int z = bz - 1; z <= bz + 1; z++)
            s(x, Y, z, (x == bx || z == bz) ? "gold_block" : "polished_blackstone");
        s(bx, Y + 1, bz, "quartz_pillar[axis=y]");
        s(bx, Y + 2, bz, "quartz_pillar[axis=y]");
        s(bx, Y + 3, bz, "chiseled_quartz_block");
        s(bx, Y + 4, bz, "yellow_concrete");
        L.placementSlot[0] = bx + 0.5; L.placementSlot[1] = Y + 5; L.placementSlot[2] = bz + 0.5;
        L.placementSlot[3] = yawToward(bx + 0.5, bz + 0.5, cx, cz);
        // the old wall's text board is gone: a zero anchor makes HubManager skip it
        L.leaderboard[0] = 0; L.leaderboard[1] = 0; L.leaderboard[2] = 0; L.leaderboard[3] = 0;
    }

    /** The cell of a slot on its inner (plaza-facing) edge nearest to tangential offset {@code t}. */
    private int[] faceCell(List<int[]> cells, PSlot ps, double t) {
        double cx = PX + 0.5, cz = PZ + 0.5;
        int[] best = cells.get(0);
        double bs = 1e9;
        for (int[] c : cells) {
            double dx = c[0] + 0.5 - cx, dz = c[1] + 0.5 - cz, r = Math.hypot(dx, dz);
            double a = Math.toDegrees(Math.atan2(dz, dx)); if (a < 0) a += 360;
            double tt = r * Math.sin(Math.toRadians(angDiff(a, ps.aDeg())));
            double sc = Math.abs(r - (ps.r0() + 0.5)) * 2 + Math.abs(tt - t);
            if (sc < bs) { bs = sc; best = c; }
        }
        return best;
    }

    /** Minecraft yaw (0 = south, 90 = west) of a statue at (x, z) looking at (tx, tz). */
    static float yawToward(double x, double z, double tx, double tz) {
        return (float) Math.toDegrees(Math.atan2(-(tx - x), tz - z));
    }

    // ------------------------------------------------------------------------------------------------ sign gantries
    /** 3x5 letters for PLAYER RANKINGS (the N is 5 wide); 5x5 letters for TEAMS. '#' = lit. */
    static final java.util.Map<Character, String[]> F3 = new java.util.HashMap<>();
    static final java.util.Map<Character, String[]> F5 = new java.util.HashMap<>();
    static {
        F3.put('P', new String[]{"###", "#.#", "###", "#..", "#.."});
        F3.put('L', new String[]{"#..", "#..", "#..", "#..", "###"});
        F3.put('A', new String[]{"###", "#.#", "###", "#.#", "#.#"});
        F3.put('Y', new String[]{"#.#", "#.#", ".#.", ".#.", ".#."});
        F3.put('E', new String[]{"###", "#..", "###", "#..", "###"});
        F3.put('R', new String[]{"###", "#.#", "##.", "#.#", "#.#"});
        F3.put('N', new String[]{"#...#", "##..#", "#.#.#", "#..##", "#...#"});
        F3.put('K', new String[]{"#.#", "#.#", "##.", "#.#", "#.#"});
        F3.put('I', new String[]{"###", ".#.", ".#.", ".#.", "###"});
        F3.put('G', new String[]{"###", "#..", "#.#", "#.#", "###"});
        F3.put('S', new String[]{"###", "#..", "###", "..#", "###"});
        F5.put('T', new String[]{"#####", "..#..", "..#..", "..#..", "..#.."});
        F5.put('E', new String[]{"#####", "#....", "####.", "#....", "#####"});
        F5.put('A', new String[]{".###.", "#...#", "#####", "#...#", "#...#"});
        F5.put('M', new String[]{"#...#", "##.##", "#.#.#", "#...#", "#...#"});
        F5.put('S', new String[]{".####", "#....", ".###.", "....#", "####."});
    }

    /**
     * Write a word in the plane x = {@code plane}: glyph columns run along z (from the reader's left to right),
     * rows from {@code yTop} downwards. {@code dz} is +1 when the reader's left is the low-z side.
     */
    private void word(String w, java.util.Map<Character, String[]> font, int plane, int zc, int yTop, int dz, String block) {
        int width = w.length() - 1;
        for (char ch : w.toCharArray()) width += font.get(ch)[0].length();
        int z0 = zc - dz * ((width - 1) / 2);
        int at = 0;
        for (int ci = 0; ci < w.length(); ci++) {
            String[] g = font.get(w.charAt(ci));
            int gw = g[0].length();
            for (int row = 0; row < g.length; row++) for (int col = 0; col < gw; col++) {
                if (g[row].charAt(col) != '#') continue;
                s(plane, yTop - row, z0 + dz * (at + col), block);
            }
            at += gw + 1;
        }
    }

    /**
     * A sign gantry just outside the hedge: two 3-wide posts from the ground, a board of {@code board} with a gold border and
     * white letters on the plaza side, and a gold crown on top. {@code face} is +1 when the letters face +x (the west gantry).
     */
    private void gantry(int xBoard, int face, int zHalf, int y0, int y1, String board, String[] words, boolean big) {
        int zc = PZ;
        int xBack = xBoard - face, xLetters = xBoard + face;
        for (int z = zc - zHalf; z <= zc + zHalf; z++) for (int y = y0; y <= y1; y++) {
            boolean border = z == zc - zHalf || z == zc + zHalf || y == y0 || y == y1;
            s(xBack, y, z, "polished_blackstone");
            s(xBoard, y, z, border ? "gold_block" : board);
        }
        // letters (rows listed top to bottom, 5 high, 1 gap)
        int y = y1 - 2;
        int dz = face > 0 ? -1 : 1;
        for (String w : words) {
            word(w, big ? F5 : F3, xLetters, zc, y, dz, "white_concrete");
            y -= 6;
        }
        // posts: from the terrain up to the board
        for (int sgn : new int[]{-1, 1}) for (int dx = 0; dx <= 1; dx++) for (int dzp = -1; dzp <= 1; dzp++) {
            int x = xBoard - face * dx, z = zc + sgn * (zHalf + 2) + dzp;
            int ground = Math.max(g.hAt(x, z), Y - 8);
            for (int yy = ground - 1; yy < y0; yy++) s(x, yy, z, (yy % 5 == 4) ? "gold_block" : "polished_blackstone_bricks");
            for (int yy = y0; yy <= y1; yy++) s(x, yy, z, "polished_blackstone_bricks");
            g.reserve(x, z);
        }
        for (int z = zc - zHalf; z <= zc + zHalf; z++) for (int x = xBoard - 2; x <= xBoard + 2; x++) g.reserve(x, z);
        // crown
        for (int z = zc - 4; z <= zc + 4; z++) s(xBoard, y1 + 1, z, "gold_block");
        for (int z = zc - 4; z <= zc + 4; z += 2) s(xBoard, y1 + 2, z, "gold_block");
        for (int z = zc - 4; z <= zc + 4; z += 4) s(xBoard, y1 + 3, z, "sea_lantern");
        s(xBoard, y1 + 3, zc, "yellow_concrete");
    }

    /** PLAYER RANKINGS over the west hedge, TEAMS over the east one; the posts stand outside the hedge (r about 43). */
    void gantries() {
        gantry(-39, +1, 19, 86, 100, "red_concrete", new String[]{"PLAYER", "RANKINGS"}, false);
        gantry(39, -1, 16, 92, 100, "cyan_concrete", new String[]{"TEAMS"}, true);
        L.teamsSignText[0] = 38.5; L.teamsSignText[1] = 90.3; L.teamsSignText[2] = PZ + 0.5; L.teamsSignText[3] = 90;
    }

    // ------------------------------------------------------------------------------------------------ team pads
    void teamPads() {
        for (int i = 0; i < 10; i++) {
            double a = Math.toRadians(-49.5 + i * 11.0);
            double cx = PX + 0.5 + Math.cos(a) * 29.5, cz = PZ + 0.5 + Math.sin(a) * 29.5;
            int bx = (int) Math.floor(cx), bz = (int) Math.floor(cz);
            String dye = Draw.TEAM_DYES[i];
            for (int x = bx - 1; x <= bx + 1; x++) for (int z = bz - 1; z <= bz + 1; z++) {
                boolean center = x == bx && z == bz;
                boolean edge = x == bx || z == bz;
                d.set(x, Y, z, center ? "sea_lantern" : edge ? dye + "_concrete" : "gold_block");
            }
            // Neutral frame behind each pad: base plate + invisible 3x3x15 sleeve. The booth (state 1) and the
            // column (state 2) are BlockDisplays driven by HubStandings, so no team colour is built in here.
            int ox = (int) Math.floor(PX + 0.5 + Math.cos(a) * 32.8), oz = (int) Math.floor(PZ + 0.5 + Math.sin(a) * 32.8);
            int orient = Math.abs(Math.cos(a)) >= Math.abs(Math.sin(a)) ? 0 : 1;
            for (int x = ox - 1; x <= ox + 1; x++) for (int z = oz - 1; z <= oz + 1; z++) {
                boolean corner = x != ox && z != oz;
                s(x, Y, z, corner ? "gold_block" : "polished_blackstone");
                for (int y = Y + 1; y <= Y + 15; y++) s(x, y, z, "barrier");
                s(x, Y + 16, z, null);
                s(x, Y + 17, z, null);
            }
            L.teamSlots.add(new int[]{ox - 1, oz - 1, orient, i});
            L.teamPads.add(new double[]{bx + 0.5, Y + 1, bz + 0.5});
        }
        L.teamsJoinHint[0] = PX + 29.5; L.teamsJoinHint[1] = Y + 9.2; L.teamsJoinHint[2] = PZ + 0.5; L.teamsJoinHint[3] = 90;
    }

    // ------------------------------------------------------------------------------------------------ approach
    void approach() {
        int zA = HubVenue.CZ + 60; // -2 (just past the venue steps)
        for (int x = -31; x <= 31; x++) for (int z = zA; z <= GATE_Z + 4; z++) {
            int ax = Math.abs(x);
            for (int y = AY - 5; y < AY; y++) d.set(x, y, z, "stone");
            for (int y = AY + 1; y <= AY + 10; y++) d.air(x, y, z);
            String b;
            if (ax <= 2) b = "red_wool";
            else if (ax == 3) b = "gold_block";
            else if (ax == 4) b = "polished_blackstone";
            else if (ax >= 29) b = "stone_bricks";
            else if (Math.floorMod(z, 8) == 0 && ax % 4 == 1) b = "ochre_froglight";
            else b = (Math.floorMod(x / 2 + z / 2, 2) == 0) ? "polished_andesite" : d.pick(x, AY, z, 71, "stone_bricks", 3, "andesite", 1);
            d.set(x, AY, z, b);
            g.paved(x, z, AY);
        }
        // braziers and flags along the carpet
        int k = 0;
        for (int z = zA + 4; z <= GATE_Z - 4; z += 7, k++) {
            d.brazier(-7, AY + 1, z, k % 3 == 2);
            d.brazier(7, AY + 1, z, k % 3 == 2);
            d.flag(-13, AY + 1, z, 9, Draw.TEAM_DYES[(k * 2) % 10], true, true);
            d.flag(13, AY + 1, z, 9, Draw.TEAM_DYES[(k * 2 + 1) % 10], true, false);
        }
        // hedge planters between flags
        for (int z = zA + 2; z <= GATE_Z - 2; z++) for (int x : new int[]{-21, -20, 20, 21}) {
            if (Math.floorMod(z - zA, 7) == 4) continue;
            d.set(x, AY + 1, z, Draw.leaves(d.rnd(x, 0, z, 72) < 0.2 ? "flowering_azalea" : "oak"));
            if (Math.abs(x) == 20) d.set(x, AY, z, "moss_block");
        }
        // retaining walls with hedges on top (terraces at y 77 behind)
        for (int s : new int[]{-1, 1}) {
            for (int z = zA - 8; z <= GATE_Z + 4; z++) {
                for (int w = 30; w <= 31; w++) {
                    int x = s * w;
                    for (int y = AY; y <= 77; y++) {
                        String b = (Math.floorMod(z, 6) == 0) ? (y == 76 ? "chiseled_stone_bricks" : "stone_bricks")
                                : d.pick(x, y, z, 73, "stone_bricks", 5, "mossy_stone_bricks", 2, "cracked_stone_bricks", 1);
                        if (y == 77) b = "polished_andesite";
                        d.set(x, y, z, b);
                    }
                    d.set(x, 78, z, Draw.leaves(d.rnd(x, 3, z, 74) < 0.2 ? "azalea" : "oak"));
                    if (w == 31) d.set(x, 79, z, Draw.leaves("oak"));
                    g.paved(x, z, 79);
                }
                // buttress + lantern facing the approach
                if (Math.floorMod(z, 6) == 0) {
                    int x = s * 29;
                    for (int y = AY + 1; y <= 75; y++) d.set(x, y, z, "stone_bricks");
                    d.set(x, 76, z, "stone_brick_wall");
                    d.set(x, 77, z, "lantern[hanging=false]");
                }
            }
            // terrace surface behind the walls
            for (int x = 32; x <= 50; x++) for (int z = zA - 10; z <= GATE_Z + 4; z++) {
                int xx = s * x;
                if (g.hAt(xx, z) < 74) continue;
                int top = g.hAt(xx, z);
                if (top >= 76 && top <= 78) {
                    for (int y = top + 1; y <= 77; y++) d.set(xx, y, z, "dirt");
                    d.set(xx, 77, z, "grass_block[snowy=false]");
                    for (int y = 78; y <= 80; y++) if (d.id(xx, y, z) != null && !d.id(xx, y, z).contains("leaves")) d.air(xx, y, z);
                    g.h[g.idx(xx, z)] = 77;
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ gate
    void gate() {
        // gate floor + steps down to the plaza
        for (int x = -27; x <= 27; x++) {
            for (int z = GATE_Z - 3; z <= GATE_Z + 4; z++) {
                d.set(x, AY, z, Math.abs(x) <= 2 ? "red_wool" : Math.abs(x) == 3 ? "gold_block" : "smooth_quartz");
                g.paved(x, z, AY);
            }
            if (Math.abs(x) <= 22) d.set(x, Y, GATE_Z + 8, Math.abs(x) <= 2 ? "red_wool" : "smooth_quartz");
        }
        // steps down to the plaza: plaza floor (y 70, z 41) up to the gate floor (y 73, z 37)
        g.staircase("plaza gate", 0, Y, GATE_Z + 8, 0, AY, GATE_Z + 4, "north", 45,
                x -> Math.abs(x) <= 2 ? "red_nether_brick" : "quartz", x -> Math.abs(x) <= 2 ? "red_nether_bricks" : "quartz_block");
        // towers
        HubVenue hv = new HubVenue(g);
        for (int s : new int[]{-1, 1}) {
            int tx = s * 25;
            for (int x = tx - 2; x <= tx + 2; x++) for (int z = GATE_Z - 2; z <= GATE_Z + 2; z++) for (int y = Y - 2; y < AY; y++) d.set(x, y, z, "stone_bricks");
            hv.tower(tx, GATE_Z, AY, 104, true);
            L.fireworkSpots.add(new double[]{tx + 0.5, 125, GATE_Z + 0.5});
        }
        // low white wall / stage segments either side of the passage
        for (int x = -22; x <= 22; x++) {
            int ax = Math.abs(x);
            if (ax <= 8) continue;
            for (int z = GATE_Z - 2; z <= GATE_Z + 2; z++) for (int y = AY + 1; y <= AY + 6; y++) {
                boolean face = z == GATE_Z + 2 || z == GATE_Z - 2;
                String b = y == AY + 6 ? "quartz_block"
                        : y == AY + 5 ? "gold_block" : face && ax % 4 == 0 ? "quartz_pillar[axis=y]" : face ? (y == AY + 1 ? "polished_blackstone" : "calcite") : "white_concrete";
                d.set(x, y, z, b);
            }
            if (ax % 4 == 2) d.set(x, AY + 7, GATE_Z + 2, "lantern[hanging=false]");
            if (ax % 4 == 0) d.set(x, AY + 7, GATE_Z - 2, "end_rod[facing=up]");
        }
        // cross beam between towers
        for (int x = -23; x <= 23; x++) for (int z = GATE_Z - 1; z <= GATE_Z + 1; z++) for (int y = 101; y <= 103; y++) {
            boolean mid = z == GATE_Z;
            String b = y == 102 && !mid ? (Math.floorMod(x, 3) == 0 ? "ochre_froglight" : "gold_block") : "polished_blackstone";
            if (y == 103) b = mid ? "polished_blackstone" : "polished_blackstone_slab[type=bottom]";
            d.set(x, y, z, b);
        }
        // hanging team banners in rainbow order (10 x 3 wide), bottom pointed
        for (int i = 0; i < 10; i++) {
            int x0 = -19 + i * 4;
            String dye = Draw.TEAM_DYES[i];
            for (int c = 0; c < 3; c++) {
                int x = x0 + c;
                int bottom = 86 + (c == 1 ? 0 : 1);
                for (int y = bottom; y <= 100; y++) {
                    String b;
                    if (y == 100) b = "gold_block";
                    else if (y == 99) b = dye + "_wool";
                    else if (y == 96 || y == 92) b = "white_wool";
                    else if (y == 94 && c == 1) b = "yellow_wool";
                    else b = dye + "_wool";
                    d.set(x, y, GATE_Z, b);
                }
            }
            d.set(x0 + 1, 85, GATE_Z, "end_rod[facing=down]");
        }
        L.label(0.5, 108.5, GATE_Z + 0.5, 0, "§6§lMINECRAFT §e§lCHAMPIONSHIPS");
    }

    // ------------------------------------------------------------------------------------------------ statues
    void statues() {
        // giant trophy on the west terrace
        trophy(-42, 77, 8, 1.0);
        // giant emblem cube on the east terrace (floating above a pedestal)
        int cx = 42, cz = 8, by = 77;
        for (int x = cx - 4; x <= cx + 4; x++) for (int z = cz - 4; z <= cz + 4; z++) {
            int m = Math.max(Math.abs(x - cx), Math.abs(z - cz));
            for (int y = by + 1; y <= by + (m >= 4 ? 1 : m >= 3 ? 2 : 3); y++) d.set(x, y, z, m >= 4 ? "polished_blackstone_bricks" : m == 3 ? "quartz_block" : "gold_block");
            g.reserve(x, z);
        }
        d.set(cx, by + 4, cz, "end_rod[facing=up]");
        int cy = by + 7, s = 4;
        for (int x = -s; x <= s; x++) for (int y = -s; y <= s; y++) for (int z = -s; z <= s; z++) {
            boolean edge = (Math.abs(x) == s ? 1 : 0) + (Math.abs(y) == s ? 1 : 0) + (Math.abs(z) == s ? 1 : 0) >= 2;
            String b;
            if (y == s) b = edge ? "orange_concrete" : (Math.abs(x) + Math.abs(z) < 3 ? "yellow_concrete" : "gold_block");
            else if (edge) b = y == -s ? "black_concrete" : "polished_blackstone";
            else if (Math.abs(x) == s) b = x < 0 ? "red_concrete" : "blue_concrete";
            else if (Math.abs(z) == s) b = z > 0 ? "red_concrete" : "blue_concrete";
            else b = y == -s ? "black_concrete" : "black_concrete";
            d.set(cx + x, cy + s + y, cz + z, b);
        }
        L.label(cx + 0.5, cy + 2 * s + 3, cz + 0.5, 0, "§e§lTHE MCC CROWN CUBE");
    }

    void trophy(int cx, int by, int cz, double sc) {
        double x0 = cx + 0.5, z0 = cz + 0.5;
        for (int x = cx - 4; x <= cx + 4; x++) for (int z = cz - 4; z <= cz + 4; z++) {
            int m = Math.max(Math.abs(x - cx), Math.abs(z - cz));
            for (int y = by + 1; y <= by + (m >= 4 ? 1 : 2); y++) d.set(x, y, z, m >= 4 ? "polished_blackstone_bricks" : (m == 3 ? "quartz_block" : "smooth_quartz"));
            g.reserve(x, z);
        }
        int b = by + 3;
        d.disc(x0, b, z0, 3.0, "polished_blackstone");
        d.disc(x0, b + 1, z0, 2.5, "gold_block");
        for (int y = b + 2; y <= b + 5; y++) d.disc(x0, y, z0, y == b + 4 ? 1.6 : 1.0, "gold_block");
        int c0 = b + 6;
        for (int y = c0; y <= c0 + 7; y++) {
            double t = (y - c0) / 7.0;
            double rr = 1.6 + 3.2 * Math.sqrt(t);
            d.ring(x0, y, z0, y == c0 ? -1 : rr - 1.05, rr, y % 2 == 0 ? "gold_block" : "raw_gold_block");
        }
        for (int s : new int[]{-1, 1}) for (int k = 0; k <= 8; k++) {
            double t = k / 8.0 * Math.PI;
            d.set((int) Math.floor(x0 + s * (4.1 + 2.0 * Math.sin(t))), (int) Math.floor(c0 + 1 + 4.0 * (1 - Math.cos(t)) / 2.0 * 1.3), cz, "gold_block");
        }
        d.set(cx, c0 + 1, cz, "ochre_froglight");
        L.label(x0, c0 + 11, z0, 0, "§6§lCHAMPIONS' CUP");
    }

    /** Original mascot "Bloxy": a cube-headed showman with a red jacket, blue trousers and a gold star. */
    void mascot() {
        int cx = PX - 50, cz = PZ + 20, by = Y;
        // pedestal
        for (int x = cx - 5; x <= cx + 5; x++) for (int z = cz - 5; z <= cz + 5; z++) {
            int m = Math.max(Math.abs(x - cx), Math.abs(z - cz));
            int top = g.hAt(x, z);
            for (int y = Math.min(top, by) - 2; y <= by + (m >= 5 ? 0 : 1); y++) d.set(x, y, z, m >= 5 ? "stone_bricks" : m == 4 ? "polished_andesite" : "smooth_quartz");
            g.paved(x, z, by + 1);
        }
        int y0 = by + 2;
        // legs (blue) + shoes (black)
        for (int sx : new int[]{-2, 1}) {
            d.fill(cx + sx, y0, cz - 1, cx + sx + 1, y0, cz + 1, "black_concrete");
            d.fill(cx + sx, y0 + 1, cz - 1, cx + sx + 1, y0 + 5, cz, "blue_concrete");
        }
        // body (red jacket, gold buttons, white collar)
        d.fill(cx - 3, y0 + 6, cz - 2, cx + 3, y0 + 12, cz + 1, "red_concrete");
        d.fill(cx - 3, y0 + 6, cz - 2, cx + 3, y0 + 6, cz + 1, "black_concrete");
        d.fill(cx - 3, y0 + 7, cz - 2, cx + 3, y0 + 7, cz + 1, "gold_block");
        for (int y = y0 + 9; y <= y0 + 11; y += 2) d.set(cx, y, cz + 2, "gold_block");
        d.fill(cx - 2, y0 + 12, cz - 2, cx + 2, y0 + 12, cz + 1, "white_concrete");
        // arms: left down, right raised waving
        d.fill(cx - 5, y0 + 8, cz - 1, cx - 4, y0 + 12, cz, "red_concrete");
        d.fill(cx - 5, y0 + 7, cz - 1, cx - 4, y0 + 7, cz, "white_concrete");
        d.fill(cx + 4, y0 + 11, cz - 1, cx + 5, y0 + 16, cz, "red_concrete");
        d.fill(cx + 4, y0 + 17, cz - 1, cx + 5, y0 + 18, cz, "white_concrete");
        // star in the raised hand
        int sx = cx + 5, sy = y0 + 21;
        for (int k = -2; k <= 2; k++) { d.set(sx + k, sy, cz, "gold_block"); d.set(sx, sy + k, cz, "gold_block"); }
        d.set(sx, sy, cz + 1, "ochre_froglight");
        d.set(sx + 1, sy + 1, cz, "yellow_concrete"); d.set(sx - 1, sy - 1, cz, "yellow_concrete");
        d.set(sx + 1, sy - 1, cz, "yellow_concrete"); d.set(sx - 1, sy + 1, cz, "yellow_concrete");
        // head: the cube emblem as a head with a face on the front (+Z)
        int hy = y0 + 13;
        for (int x = -4; x <= 4; x++) for (int y = 0; y <= 8; y++) for (int z = -4; z <= 4; z++) {
            boolean shell = Math.abs(x) == 4 || y == 0 || y == 8 || Math.abs(z) == 4;
            if (!shell) continue;
            String b = y == 8 ? (Math.abs(x) == 4 || Math.abs(z) == 4 ? "orange_concrete" : "gold_block") : x < 0 ? "red_concrete" : "blue_concrete";
            if (z == 4 && y > 0 && y < 8) b = "white_concrete";
            d.set(cx + x, hy + y, cz + z, b);
        }
        // face
        for (int ex : new int[]{-2, 2}) { d.set(cx + ex, hy + 5, cz + 4, "black_concrete"); d.set(cx + ex, hy + 4, cz + 4, "black_concrete"); }
        d.set(cx - 1, hy + 2, cz + 4, "black_concrete"); d.set(cx, hy + 2, cz + 4, "black_concrete"); d.set(cx + 1, hy + 2, cz + 4, "black_concrete");
        d.set(cx - 2, hy + 3, cz + 4, "black_concrete"); d.set(cx + 2, hy + 3, cz + 4, "black_concrete");
        d.set(cx - 3, hy + 3, cz + 4, "pink_concrete"); d.set(cx + 3, hy + 3, cz + 4, "pink_concrete");
        L.label(cx + 0.5, by + 3.2, cz + 6.2, 0, "§c§lBLOXY §7the MCC mascot");
    }
}
