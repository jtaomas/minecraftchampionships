package com.mcm.games.race.maps.b;

import java.util.ArrayList;
import java.util.List;

/**
 * Kite Festival course plan (pure data, shared by the generator and the offline validator).
 *
 * <p>The course is a canyon folded into the 500 x 500 slot as four legs joined by three 180-degree turns:
 * leg A x -164.5 (+Z, from the gantry), turn 1 round (-109.5, 160), leg B x -54.5 (-Z), turn 2 round (0.5, -160),
 * leg C x 55.5 (+Z), turn 3 round (110.5, 160), leg D x 165.5 (-Z) into the landing field and the finish arch. Canyon
 * interior half width {@link #hw(double)}: 18.5 (37 columns) on the legs, 26 inside the turns (wide chambers, cosine
 * ramp over {@link #RAMP} blocks), turn radius 55 on the centre line. {@code s} = distance along the centre line.
 *
 * <p>Two nominal altitude profiles (feet y over s): SAFE (wide openings) and FAST (tight openings / tunnel / needle).
 * Every screen opening is placed on its line's profile, the canyon floor follows the lowest line 15 below
 * (never rising), the wall crest the highest line 16 above.
 */
public final class KiteCourse {
    private KiteCourse() {}

    public static final double HW = 18.5;
    /** Interior half width inside a turn piece and the length of the cosine ramp before / after it (KITE_VS_TSF_AUDIT N5). */
    public static final double HW_TURN = 26, RAMP = 25;
    public static final double R = 55;
    public static final double LA = -164.5, LB = -54.5, LC = 55.5, LD = 165.5;
    public static final double Z_TOP = 160, Z_BOT = -160, Z_START = -8, Z_END = 60;
    public static final int GANTRY_Y = 173, FIELD_Y = -45;
    /** Line radii in the turns (centre line = 55): safe outside, fast inside. */
    public static final double R_SAFE = 65, R_FAST = 44;

    // ------------------------------------------------------------------ centre line

    /** A straight (x const, z0 -> z1) or a half-circle arc (centre, angle a0 -> a1). */
    public record Piece(String name, boolean arc, double x, double z0, double z1, double cx, double cz, double a0, double a1, double s0, double len) {
        public double s1() { return s0 + len; }
    }

    public static final List<Piece> PIECES = new ArrayList<>();
    public static final double LEN;

    static {
        double s = 0;
        s = add(new Piece("leg A", false, LA, Z_START, Z_TOP, 0, 0, 0, 0, s, Z_TOP - Z_START));
        s = add(new Piece("turn 1", true, 0, 0, 0, -109.5, Z_TOP, Math.PI, 0, s, Math.PI * R));
        s = add(new Piece("leg B", false, LB, Z_TOP, Z_BOT, 0, 0, 0, 0, s, Z_TOP - Z_BOT));
        s = add(new Piece("turn 2", true, 0, 0, 0, 0.5, Z_BOT, Math.PI, 2 * Math.PI, s, Math.PI * R));
        s = add(new Piece("leg C", false, LC, Z_BOT, Z_TOP, 0, 0, 0, 0, s, Z_TOP - Z_BOT));
        s = add(new Piece("turn 3", true, 0, 0, 0, 110.5, Z_TOP, Math.PI, 0, s, Math.PI * R));
        s = add(new Piece("leg D", false, LD, Z_TOP, Z_END, 0, 0, 0, 0, s, Z_TOP - Z_END));
        LEN = s;
    }

    private static double add(Piece p) { PIECES.add(p); return p.s1(); }

    /** Centre-line point {x, z} at s. */
    public static double[] at(double s) {
        for (Piece p : PIECES) {
            if (s > p.s1() && p != PIECES.get(PIECES.size() - 1)) continue;
            double t = Math.max(0, Math.min(p.len(), s - p.s0()));
            if (!p.arc()) return new double[]{p.x(), p.z0() + Math.signum(p.z1() - p.z0()) * t};
            double a = p.a0() + Math.signum(p.a1() - p.a0()) * t / R;
            return new double[]{p.cx() + R * Math.cos(a), p.cz() + R * Math.sin(a)};
        }
        return new double[]{LD, Z_END};
    }

    /** Point at s on a turn at radius r (safe / fast line in the turn): {x, z}. */
    public static double[] atRadius(Piece p, double t, double r) {
        double a = p.a0() + Math.signum(p.a1() - p.a0()) * t / R;
        return new double[]{p.cx() + r * Math.cos(a), p.cz() + r * Math.sin(a)};
    }

    /** Nearest centre-line point: {s, distance, piece index, cap} (cap = 1 behind the start / beyond the end). */
    public static double[] nearest(double x, double z) {
        double best = 1e9, bd = 1e9, bs = 0, bp = -1, cap = 0;
        for (int i = 0; i < PIECES.size(); i++) {
            Piece p = PIECES.get(i);
            double dist, s, c = 0;
            if (!p.arc()) {
                double dir = Math.signum(p.z1() - p.z0());
                double t = (z - p.z0()) * dir;
                if (t < 0) {
                    if (i != 0) continue;
                    dist = Math.abs(x - p.x()); s = 0; c = -t;
                } else if (t > p.len()) {
                    if (i != PIECES.size() - 1) continue;
                    dist = Math.abs(x - p.x()); s = p.s1(); c = t - p.len();
                } else { dist = Math.abs(x - p.x()); s = p.s0() + t; }
            } else {
                double a = Math.atan2(z - p.cz(), x - p.cx());
                double lo = Math.min(p.a0(), p.a1()), hi = Math.max(p.a0(), p.a1());
                if (hi > Math.PI + 1e-9 && a < 0) a += 2 * Math.PI;
                if (a < lo - 1e-9 || a > hi + 1e-9) continue;
                dist = Math.abs(Math.hypot(x - p.cx(), z - p.cz()) - R);
                s = p.s0() + Math.abs(a - p.a0()) * R;
            }
            double cmp = Math.max(dist, c);
            if (cmp < best) { best = cmp; bd = dist; bs = s; bp = i; cap = c; }
        }
        return new double[]{bs, bd, bp, cap};
    }

    /** s of a leg position (straight legs only). */
    public static double sOn(int leg, double z) {
        Piece p = PIECES.get(leg * 2);
        return p.s0() + (z - p.z0()) * Math.signum(p.z1() - p.z0());
    }

    public static double legX(int leg) { return PIECES.get(leg * 2).x(); }

    /** Interior half width at s: 18.5 on the legs, 26 in the turns, cosine ramp over RAMP blocks before and after each turn. */
    public static double hw(double s) {
        double w = 0;
        for (int i = 1; i < PIECES.size(); i += 2) {
            Piece p = PIECES.get(i);
            double a = p.s0() - RAMP, b = p.s1() + RAMP;
            if (s <= a || s >= b) continue;
            double t = s < p.s0() ? (s - a) / RAMP : s > p.s1() ? (b - s) / RAMP : 1;
            w = Math.max(w, 0.5 - 0.5 * Math.cos(Math.PI * t));
        }
        return HW + (HW_TURN - HW) * w;
    }

    // ------------------------------------------------------------------ altitude plan

    /** Nominal feet y of the safe line: control points (s, y). */
    static final double[][] SAFE = {{14.5, 174}, {40, 162}, {65, 154}, {146, 140}, {341, 112}, {439, 98},
            {543, 83}, {661, 66}, {834, 39}, {1000, 15}, {1154, -4}, {1326, -32}, {1362, -37}, {1415, -44}};
    /** Nominal feet y of the fast line. */
    static final double[][] FAST = {{14.5, 174}, {40, 171}, {88, 167}, {116, 162}, {146, 157}, {168, 152}, {200, 146}, {260, 134}, {341, 114},
            {369, 112}, {439, 108}, {465, 111}, {491, 107.5}, {517, 104}, {543, 100}, {600, 93}, {661, 82}, {760, 66}, {834, 50},
            {846, 50}, {858, 52.5}, {884, 49}, {910, 45.4}, {936, 41.8}, {964, 38.3}, {992, 35.5}, {1018, 30}, {1048, 26}, {1078, 22.5},
            {1108, 19}, {1154, 12}, {1326, -21}, {1362, -36}, {1415, -44}};

    public static double safeY(double s) { return interp(SAFE, s); }
    public static double fastY(double s) { return interp(FAST, s); }

    static double interp(double[][] t, double s) {
        if (s <= t[0][0]) return t[0][1];
        for (int i = 1; i < t.length; i++)
            if (s <= t[i][0]) return t[i - 1][1] + (t[i][1] - t[i - 1][1]) * (s - t[i - 1][0]) / (t[i][0] - t[i - 1][0]);
        return t[t.length - 1][1];
    }

    // ------------------------------------------------------------------ screens

    /**
     * Opening kinds. Owner (feedback 3): three lines, one colour each - SAFE = EASY (lime, 9-11), FAST = MEDIUM
     * (orange, 5-7), NEEDLE / BRUTAL = HARD (red, 3x3 rings and 1-wide slots). FINISH is only a colour entry now (the finish is the arch across the whole canyon).
     */
    public enum K {
        SAFE(0), FAST(1), NEEDLE(2), FINISH(0), BRUTAL(2);
        /** Line-bonus tier: 0 easy, 1 medium, 2 hard. */
        public final int tier;
        K(int tier) { this.tier = tier; }
        public String label() { return tier == 0 ? "EASY" : tier == 1 ? "MEDIUM" : "HARD"; }
    }

    /** Opening: cells x0..x0+w-1, y0..y0+h-1 (y0 = Integer.MIN_VALUE: full-height slot of a mast row). */
    public record Hole(int x0, int y0, int w, int h, K k) {
        public boolean slot() { return y0 == Integer.MIN_VALUE; }
        public double cx() { return x0 + w / 2.0; }
        /** Feet window of a gliding player (0.6 high box). */
        public double feetMin() { return y0 + 0.05; }
        public double feetMax() { return y0 + h - 0.65; }
        public double feetMid() { return y0 + (h - 0.6) / 2.0; }
    }

    /** style 0 = kite banner screen, 1 = mast row (slots), 2 = tunnel mouth wall, 3 = finish frame. */
    public record Screen(String seg, String name, int leg, int z, int style, List<Hole> holes) {
        public double s() { return sOn(leg, z); }
        public Hole get(K k) { for (Hole h : holes) if (h.k() == k) return h; return null; }
    }

    /** Tunnel tube: inner size, path points {z, centre x, bottom y}. */
    public record Tube(String name, K k, int inner, int leg, double[][] path) {
        /** {centre x, bottom y} at z (linear between path points). */
        public double[] at(double z) {
            for (int i = 1; i < path.length; i++) {
                double za = path[i - 1][0], zb = path[i][0];
                if ((z - za) * (z - zb) <= 0) {
                    double t = (z - za) / (zb - za);
                    return new double[]{path[i - 1][1] + (path[i][1] - path[i - 1][1]) * t, path[i - 1][2] + (path[i][2] - path[i - 1][2]) * t};
                }
            }
            double[] l = path[path.length - 1];
            return new double[]{l[1], l[2]};
        }
        public int x0(double z) { return (int) Math.round(at(z)[0] - inner / 2.0); }
        public int y0(double z) { return (int) Math.round(at(z)[1]); }
    }

    public static final List<Screen> SCREENS = new ArrayList<>();
    public static final List<Tube> TUBES = new ArrayList<>();

    static int x0(int leg, double dx, int w) { return (int) Math.round(legX(leg) + dx - w / 2.0); }

    static Hole slot(int leg, K k, double dx, int w) { return new Hole(x0(leg, dx, w), Integer.MIN_VALUE, w, 0, k); }

    static void screen(String seg, String name, int leg, int z, int style, Hole... hs) { SCREENS.add(new Screen(seg, name, leg, z, style, List.of(hs))); }

    /**
     * Opening sizes (KITE_VS_TSF_AUDIT N3): the lime line is a big 15 x 15 square (TSF's tightest easy squeeze is 17 x 19),
     * the orange line 9 x 9 directly above it, the red 3 x 3 (owner's hard line) beside it.
     */
    public static final int WE = 15, WM = 9, WH = 3;
    /** Minimum clear wall between two openings of a screen (edge to edge, sideways or vertically). */
    public static final int GAP = 5;
    /** Sideways offset of the red 3 x 3 (and the orange slot of a mast row) from the leg centre. */
    public static final double RED_DX = 14;
    /** Cells above which a hole is too close to the 178 build cap (the orange then moves beside). */
    static final int CREST_CAP = 178;

    private static boolean redLeft;

    /**
     * One three-line gate: lime on the safe line at dx {@code limeDx}, orange directly above it (on the fast line, pushed
     * up to lime top + GAP), red 3 x 3 beside the lime at its centre height at dx +-14 (side alternates per gate; the lime of
     * a "slalom" gate slides 3 the other way).
     */
    static void gate(String seg, String name, int leg, int z, boolean slalom) {
        redLeft = !redLeft;
        int side = redLeft ? -1 : 1;
        double limeDx = slalom ? -side * 3.0 : 0;
        double s = sOn(leg, z);
        int ly0 = (int) Math.round(safeY(s) - (WE - 0.6) / 2.0);
        Hole lime = new Hole(x0(leg, limeDx, WE), ly0, WE, WE, K.SAFE);
        int oy = (int) Math.max(Math.round(fastY(s) - (WM - 0.6) / 2.0), ly0 + WE + GAP);
        Hole orange = new Hole(x0(leg, limeDx, WM), oy, WM, WM, K.FAST);
        Hole red = new Hole(x0(leg, side * RED_DX, WH), ly0 + (WE - WH) / 2, WH, WH, K.NEEDLE);
        screen(seg, name, leg, z, 0, lime, orange, red);
    }

    /** Mast row: full-height slots side by side (lime 13 centred, orange 5 at dx -+14, brutal 1 at dx +-12 on the other side). */
    static void masts(String seg, String name, int leg, int z) {
        redLeft = !redLeft;
        int side = redLeft ? -1 : 1;
        screen(seg, name, leg, z, 1, slot(leg, K.SAFE, 0, 13), slot(leg, K.FAST, -side * 14.0, 5), slot(leg, K.BRUTAL, side * 12.0, 1));
    }

    static {
        final int A = 0, B = 1, C = 2, D = 3;
        K S = K.SAFE, F = K.FAST;
        // Drop Gate Run: the two letterbox walls are gone (audit N2): the first gate is "drop 3", the canyon is open at the start
        gate("Drop Gate Run", "drop 3", A, 80, false);
        gate("Canyon Slalom", "slalom 1", A, 108, true);
        gate("Canyon Slalom", "slalom 2", A, 138, true);
        // Tunnel Split (leg B runs -Z): easy 15 x 15 tube on the outside, medium 7 x 7 tube on the other side (min 5 rock between)
        Tube safeT = new Tube("safe tube", S, 15, B, new double[][]{
                {132, LB + 9, 0}, {110, LB + 9, 0}, {85, LB + 7, 0}, {62, LB + 9, 0}});
        Tube fastT = new Tube("fast tube", F, 7, B, new double[][]{
                {132, LB - 12, 0}, {118, LB - 12, 0}, {104, LB - 13, 0}, {90, LB - 13, 0}, {76, LB - 12, 0}, {62, LB - 12, 0}});
        for (Tube t : new Tube[]{safeT, fastT})
            for (double[] p : t.path()) {
                double s = sOn(B, p[0]);
                p[2] = Math.round((t.k() == S ? safeY(s) : fastY(s)) - (t.inner() - 0.6) / 2.0);
            }
        TUBES.add(safeT);
        TUBES.add(fastT);
        screen("Tunnel Split", "tunnel mouth", B, 132, 2, tubeHole(safeT, 132), tubeHole(fastT, 132));
        screen("Tunnel Split", "tunnel exit", B, 62, 2, tubeHole(safeT, 62), tubeHole(fastT, 62));
        gate("Lift Hill", "lift 1", B, 36, true);
        gate("Lift Hill", "lift 2", B, 10, false);
        gate("Lift Hill", "lift 3", B, -16, true);
        gate("Ring Stack", "ring stack", B, -42, false);
        // Tether Forest: mast rows of full-height slots
        masts("Tether Forest", "masts 1", B, -68);
        masts("Tether Forest", "masts 2", B, -98);
        masts("Tether Forest", "masts 3", B, -128);
        // Dive & Pull-up (leg C, +Z)
        gate("Dive & Pull-up", "low arch", C, -136, false);
        gate("Dive & Pull-up", "pull-up 1", C, -110, false);
        gate("Dive & Pull-up", "pull-up 2", C, -84, false);
        gate("Needle", "needle 1", C, -58, false);
        gate("Needle", "needle 2", C, -30, false);
        gate("Needle", "needle 3", C, -2, false);
        // S-Canyon
        gate("S-Canyon", "swing 1", C, 24, true);
        gate("S-Canyon", "swing 2", C, 54, false);
        gate("S-Canyon", "swing 3", C, 84, true);
        gate("S-Canyon", "swing 4", C, 114, false);
        // no last wall (audit N8): the finish is a full-width arch at leg D z 124, built by KiteFestival.finishArch
    }

    static Hole tubeHole(Tube t, int z) { return new Hole(t.x0(z), t.y0(z), t.inner(), t.inner(), t.k()); }

    // ------------------------------------------------------------------ chambers: pillars + arches (audit N5)

    /** Leg D z of the finish arch (whole canyon cross-section, pen z 122..126). */
    public static final int FINISH_Z = 124;
    /** s of the rock arches (two per hairpin, after the split pillar and before the exit), each 6 blocks deep along s. */
    public static final double[] ARCH_S = {230, 300, 720, 790, 1210, 1280};
    public static final double ARCH_HALF = 3, PILLAR_R = 4;

    /** Underside of a rock arch at s: 9 above the higher of the two lines. */
    public static double archBottom(double s) { return Math.max(safeY(s), fastY(s)) + 9; }

    public static boolean inArch(double s) {
        for (double a : ARCH_S) if (s >= a - ARCH_HALF && s < a + ARCH_HALF) return true;
        return false;
    }

    /** Split pillars: {x, z, s} on the centre line 20% into each turn (the safe line passes outside, the fast line inside). */
    public static List<double[]> pillars() {
        List<double[]> r = new ArrayList<>();
        for (int i = 1; i < PIECES.size(); i += 2) {
            Piece p = PIECES.get(i);
            double s = p.s0() + 0.2 * p.len();
            double[] c = at(s);
            r.add(new double[]{c[0], c[1], s});
        }
        return r;
    }

    // ------------------------------------------------------------------ boost rings + checkpoints (audit N6 / N7)

    /** Direction of travel along z on a leg: +1 on legs A and C, -1 on B and D. */
    public static int travel(int leg) { return leg == 0 || leg == 2 ? 1 : -1; }

    public static Screen screenNamed(String name) {
        for (Screen sc : SCREENS) if (sc.name().equals(name)) return sc;
        throw new IllegalStateException(name);
    }

    /**
     * Air boost ring (Clouds 2 feel): centre (cx, cy, cz), travel direction (dirX, dirZ), radius 7.5. Seven are the lime openings
     * below, three are freestanding frames at the hairpin exits (centred ~5 above the safe line so both lines can use them).
     */
    public record Ring(String name, double cx, double cy, double cz, double dirX, double dirZ, boolean freestanding, int leg) {}

    public static final String[] BOOST_SCREENS = {"slalom 1", "tunnel exit", "lift 2", "ring stack", "low arch", "needle 2", "swing 2"};
    public static final List<Ring> RINGS = new ArrayList<>();
    public static final double RING_R = 7.5, RING_SPEED = 2.0;

    /** Checkpoint plan: kind 0 = a plane across the canyon at leg z (screen / ring), 1 = a radial cut in a hairpin (arch). */
    public record Cp(String name, double s, int kind, int leg, int z, double cx, double cy) {}

    public static final List<Cp> CPS = new ArrayList<>();
    /** Rockets a racer is topped up to at every checkpoint (MapFeatures.minRockets) and the air speed of the respawn (blocks / tick). */
    public static final int MIN_ROCKETS = 2;
    public static final double CP_AIR_SPEED = 1.2;
    public static final float CP_PITCH = 10f;

    static {
        for (String n : BOOST_SCREENS) {
            Screen sc = screenNamed(n);
            Hole h = sc.get(K.SAFE);
            RINGS.add(new Ring(n, h.cx(), h.y0() + h.h() / 2.0, sc.z() + 0.5, 0, travel(sc.leg()), false, sc.leg()));
        }
        for (int t = 1; t < PIECES.size(); t += 2) {
            Piece p = PIECES.get(t);
            int leg = (t + 1) / 2;
            Piece lp = PIECES.get(leg * 2);
            double s = p.s1() + 12;
            int z = (int) Math.round(lp.z0() + Math.signum(lp.z1() - lp.z0()) * 12);
            int y0 = (int) Math.round(safeY(s) + 4.0 - WE / 2.0);
            RINGS.add(new Ring("turn " + ((t + 1) / 2) + " exit ring", legX(leg), y0 + WE / 2.0, z + 0.5, 0, travel(leg), true, leg));
        }
        // 11 checkpoints in course order
        CPS.add(cpScreen("slalom 1"));
        CPS.add(cpArch("turn 1 arch", ARCH_S[0]));
        CPS.add(cpRing("turn 1 exit ring"));
        CPS.add(cpScreen("tunnel exit"));
        CPS.add(cpScreen("masts 1"));
        CPS.add(cpArch("turn 2 arch", ARCH_S[2]));
        CPS.add(cpRing("turn 2 exit ring"));
        CPS.add(cpScreen("needle 1"));
        CPS.add(cpScreen("swing 2"));
        CPS.add(cpArch("turn 3 arch", ARCH_S[4]));
        CPS.add(cpRing("turn 3 exit ring"));
    }

    private static Cp cpScreen(String name) {
        Screen sc = screenNamed(name);
        Hole h = sc.get(K.SAFE);
        return new Cp(name, sc.s(), 0, sc.leg(), sc.z(), h.cx(), h.slot() ? safeY(sc.s()) + 0.3 : h.feetMid());
    }

    private static Cp cpRing(String name) {
        for (Ring r : RINGS) if (r.name().equals(name)) return new Cp(name, sOn(r.leg(), r.cz() - 0.5), 0, r.leg(), (int) Math.floor(r.cz()), r.cx(), safeY(sOn(r.leg(), r.cz() - 0.5) + 6) + 0.3);
        throw new IllegalStateException(name);
    }

    private static Cp cpArch(String name, double s) { return new Cp(name, s, 1, -1, 0, 0, 0); }

    /** Respawn point {x, y, z, yaw, pitch} of a checkpoint: 6 blocks past its plane on the safe line, facing along the course. */
    public static double[] cpSpawn(Cp c) {
        if (c.kind() == 0) {
            int tr = travel(c.leg());
            return new double[]{c.cx(), c.cy(), c.z() + 0.5 + tr * 6.0, tr > 0 ? 0 : 180, CP_PITCH};
        }
        double s = c.s() + 6;
        double[] a = at(s), b = at(s + 1);
        double yaw = Math.toDegrees(Math.atan2(-(b[0] - a[0]), b[1] - a[1]));
        return new double[]{a[0], safeY(s) + 6.3, a[1], yaw, CP_PITCH};   // a little above the safe line: a slow respawn glide loses height
    }

    // ------------------------------------------------------------------ floor / crest

    private static int[] floorArr, crestArr;

    /** Canyon floor (top block y) at s: 15 below the lowest line (12 below the lowest opening edge) within the next 40 blocks, never rising, >= the field. */
    public static int floorY(double s) { ensure(); return floorArr[idx(s)]; }

    /** Wall / screen crest (top block y) at s: 12 above the highest line or opening within +-30, capped. */
    public static int crestY(double s) { ensure(); return crestArr[idx(s)]; }

    private static int idx(double s) { return (int) Math.max(0, Math.min(floorArr.length - 1, Math.round(s))); }

    private static synchronized void ensure() {
        if (floorArr != null) return;
        int n = (int) Math.ceil(LEN) + 1;
        double[] hi = new double[n], lo = new double[n];
        for (int i = 0; i < n; i++) { hi[i] = Math.max(safeY(i), fastY(i)); lo[i] = Math.min(safeY(i), fastY(i)) - 15; }
        for (Screen sc : SCREENS)
            for (Hole h : sc.holes()) {
                if (h.slot()) continue;
                int i = (int) Math.round(sc.s());
                hi[i] = Math.max(hi[i], h.y0() + h.h());
                lo[i] = Math.min(lo[i], h.y0() - 1 - 12);   // floor: 15 below the lowest line, 12 below the lowest opening edge
            }
        int[] f = new int[n], c = new int[n];
        double[] fm = new double[n];
        double prev = 1e9;
        double sf = sOn(3, FINISH_Z) - 2;
        for (int i = 0; i < n; i++) {
            double m = 1e9;
            for (int j = i; j <= Math.min(n - 1, i + 40); j++) m = Math.min(m, lo[j]);
            prev = Math.min(prev, Math.floor(m));
            fm[i] = i >= sf ? FIELD_Y : Math.max(FIELD_Y, prev);
        }
        // never steeper than 1 block per 4 along the course (no cliffs in the meadow, walls stay closed)
        for (int i = n - 2; i >= 0; i--) fm[i] = Math.min(fm[i], fm[i + 1] + 0.25);
        for (int i = 0; i < n; i++) {
            f[i] = (int) Math.floor(fm[i]);
            double mx = -1e9;
            for (int j = Math.max(0, i - 30); j <= Math.min(n - 1, i + 30); j++) mx = Math.max(mx, hi[j]);
            int cr = (int) Math.ceil(mx + 12);   // audit N4: the crest is 12 above the highest line / opening (was 16)
            if (i < 40) cr = Math.min(cr, 171);
            c[i] = Math.min(CREST_CAP, cr);
        }
        floorArr = f;
        crestArr = c;
    }

    /** Segment name at s (for reports). */
    public static String segment(double s) {
        String[][] seg = {{"0", "Launch Gantry"}, {"16", "Drop Gate Run"}, {"92", "Canyon Slalom"}, {"168", "Turn 1 (chamber, pillar, arches)"},
                {"352", "Tunnel Split"}, {"441", "Lift Hill"}, {"530", "Ring Stack"}, {"556", "Tether Forest"},
                {"661", "Turn 2 (chamber, pillar, arches)"}, {"834", "Dive & Pull-up"}, {"915", "Needle"}, {"995", "S-Canyon"},
                {"1154", "Turn 3 (chamber, pillar, arches)"}, {"1326", "Finish & Field"}};
        String r = seg[0][1];
        for (String[] x : seg) if (s >= Double.parseDouble(x[0])) r = x[1];
        return r;
    }
}
