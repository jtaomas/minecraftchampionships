package com.mcm.games.decisiondome;

import java.util.List;

/**
 * owner 2026-12-15: plain-Java checks for the dome cubes / gantry layout, the roll-call timing and the coin
 * modifier mapping. Run with:
 *   java -cp target/classes;target/test-classes com.mcm.games.decisiondome.DomeVisualsTest
 */
public final class DomeVisualsTest {
    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        gantryEight();
        gantrySix();
        gantryFallback();
        hangingBoxes();
        ringVisibleFromEveryPod();
        ringFallsBack();
        liftPath();
        rollCallTiming();
        rollCallDue();
        multiplierText();
        cubeModels();
        System.out.println("DomeVisualsTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void gantryEight() {
        // hub v6 fan: wedges r 1.0 .. 8.3, first bisector at 67.5 degrees
        GantryLayout g = GantryLayout.of(8, Math.toRadians(67.5), 1.0, 8.3);
        check("8 wedges -> 4 arms (a cross)", g.arms() == 4, "arms=" + g.arms());
        int[] perArm = new int[g.arms()];
        for (int s = 0; s < 8; s++) perArm[g.armOf(s)]++;
        boolean two = true;
        for (int c : perArm) two &= c == 2;
        check("each arm carries two cubes", two, java.util.Arrays.toString(perArm));
        // the arm sits on a divider next to the cube's wedge: half a step away from the bisector
        boolean adjacent = true;
        for (int s = 0; s < 8; s++) {
            double d = Math.abs(DialGeometry.normalise(g.armAngle(g.armOf(s)) - g.wedgeAngle(s) + Math.PI) - Math.PI);
            adjacent &= Math.abs(d - g.step / 2.0) < 1e-9;
        }
        check("cube hangs next to its arm", adjacent, "");
        check("cubes inside the dial", g.cubeRadius < 8.3 && g.cubeRadius > 1.0, "r=" + g.cubeRadius);
        check("cube size 1.5..3", g.cubeScale >= 1.5 && g.cubeScale <= 3.0, "s=" + g.cubeScale);
        double minGap = Double.MAX_VALUE;
        for (int s = 0; s < 8; s++) {
            double[] a = g.cube(s), b = g.cube((s + 1) % 8);
            minGap = Math.min(minGap, Math.hypot(a[0] - b[0], a[1] - b[1]) - g.cubeScale);
        }
        check("neighbouring cubes do not touch", minGap > 0.5, "gap=" + minGap);
        check("gantry above the cube lids", g.armY > g.cubeTop && g.cubeTop > g.cubeY, g.armY + " / " + g.cubeTop);
        check("cube bottom clear of the floor", g.cubeY - g.cubeScale / 2.0 > 2.5, "bottom=" + (g.cubeY - g.cubeScale / 2.0));
        check("arms reach past the cubes", g.armLength > g.cubeRadius + g.cubeScale / 2.0, "len=" + g.armLength);
        int[] boards = g.boardArms();
        check("two boards on opposite arms", boards.length == 2 && boards[0] == 0 && boards[1] == 2,
                java.util.Arrays.toString(boards));
        double[] foot = g.bracketFoot(0);
        double along = Math.hypot(foot[0], foot[1]);
        check("bracket foot on the arm, inside it", along > 0 && along < g.armLength, "along=" + along);
    }

    private static void gantrySix() {
        GantryLayout g = GantryLayout.of(6, Math.toRadians(90), 1.0, 8.3);
        check("6 wedges -> 3 arms", g.arms() == 3, "arms=" + g.arms());
        int[] perArm = new int[3];
        for (int s = 0; s < 6; s++) perArm[g.armOf(s)]++;
        check("6 wedges: two cubes per arm", perArm[0] == 2 && perArm[1] == 2 && perArm[2] == 2, java.util.Arrays.toString(perArm));
        int[] boards = g.boardArms();
        check("6 wedges: two different board arms", boards.length == 2 && boards[0] != boards[1], java.util.Arrays.toString(boards));
        GantryLayout odd = GantryLayout.of(5, 0, 1.0, 8.3);
        boolean ok = true;
        for (int s = 0; s < 5; s++) ok &= odd.armOf(s) >= 0 && odd.armOf(s) < odd.arms();
        check("odd wedge count stays in range", ok, "arms=" + odd.arms());
    }

    private static void gantryFallback() {
        GantryLayout g = GantryLayout.of(8, Math.PI / 2.0, DomeArena.HUB_R, DomeArena.WEDGE_R);
        check("fallback dial: cube over the wedge", g.cubeRadius > DomeArena.HUB_R && g.cubeRadius < DomeArena.WEDGE_R,
                "r=" + g.cubeRadius);
        check("fallback dial: full-size cubes", Math.abs(g.cubeScale - 3.0) < 1e-9, "s=" + g.cubeScale);
    }

    /** The hub's eight ceiling boxes (dial-local centres, from the recreation data): pairs either side of each axis. */
    static final double[][] HUB_BOXES = {{-7, -2}, {-7, 2}, {7, -2}, {7, 2}, {-2, -7}, {2, -7}, {-2, 7}, {2, 7}};

    private static void hangingBoxes() {
        double[] ang = new double[HUB_BOXES.length];
        for (int i = 0; i < ang.length; i++) ang[i] = Math.atan2(HUB_BOXES[i][1], HUB_BOXES[i][0]);
        double base8 = Math.toRadians(67.5);
        int[] slot8 = GantryLayout.assign(ang, 8, base8);
        boolean inside = slot8 != null;
        java.util.Set<Integer> distinct = new java.util.HashSet<>();
        for (int s = 0; slot8 != null && s < 8; s++) {
            distinct.add(slot8[s]);
            inside &= GantryLayout.angDist(ang[slot8[s]], base8 + s * Math.PI / 4.0) < Math.PI / 8.0;
        }
        check("8 wedges: every wedge gets the box inside it", inside && distinct.size() == 8, java.util.Arrays.toString(slot8));
        int[] slot6 = GantryLayout.assign(ang, 6, Math.toRadians(90));
        distinct.clear();
        boolean near = slot6 != null;
        for (int s = 0; slot6 != null && s < 6; s++) {
            distinct.add(slot6[s]);
            near &= GantryLayout.angDist(ang[slot6[s]], Math.toRadians(90) + s * Math.PI / 3.0) < Math.PI / 6.0;
        }
        check("6 wedges: six different boxes, each inside its wedge", near && distinct.size() == 6, java.util.Arrays.toString(slot6));
        check("too few boxes -> gantry", GantryLayout.assign(new double[]{0, 1}, 8, base8) == null, "");

        double[][] spots = new double[8][];
        for (int s = 0; s < 8; s++) spots[s] = HUB_BOXES[slot8[s]];
        GantryLayout g = GantryLayout.hanging(8, base8, spots, 3.0, 14.5);
        check("hanging: cube at its box", g.hanging() && g.cube(3)[0] == spots[3][0] && g.cube(3)[1] == spots[3][1], "");
        check("hanging: lid at the box top", Math.abs(g.cubeTop - 14.5) < 1e-9 && Math.abs(g.cubeY + 3.0 * 8.5 / 16.0 - 14.5) < 1e-9,
                "y=" + g.cubeY);
        boolean aligned = true;
        for (int s = 0; s < 8; s++) {
            double q = g.faceAngle(s) / (Math.PI / 2.0);
            aligned &= Math.abs(q - Math.round(q)) < 1e-9;
        }
        check("hanging: cubes stay block-aligned", aligned, "");
        double[] boards = g.boardAngles();
        check("hanging: two boards on opposite axes", boards.length == 2
                        && Math.abs(GantryLayout.angDist(boards[0], boards[1]) - Math.PI) < 1e-6
                        && Math.abs(Math.sin(2 * boards[0])) < 1e-6,
                Math.toDegrees(boards[0]) + " / " + Math.toDegrees(boards[1]));
        double[] b0 = g.boardPoint(0);
        check("hanging: board just outside its box pair, above the lids", Math.abs(Math.hypot(b0[0], b0[2]) - 8.75) < 1e-6
                && b0[1] > g.cubeTop, java.util.Arrays.toString(b0));
    }

    // ------------------------------------------------------------------------------------------------- owner 2026-12-18

    /** Hub dial centre (world) and dial floor surface; the boxes' top face is y81 (see HUB_BOXES). */
    static final double HUB_CX = 0.5, HUB_CZ = -61.5, HUB_FLOOR = 66.5;
    static final int HUB_BOX_TOP = 81;
    /** HubVenue.CAGE_SRC: recreation cage centres; world = (x + 3, z - 78). */
    static final int[][] CAGE_SRC = {{-18, 21}, {-18, 11}, {-12, 3}, {-3, 0}, {6, 3}, {12, 11}, {12, 21}, {6, 29}, {-3, 32}, {-12, 29}};

    /** Dial-local eye {x, height, z} of each pod's spawn (HubVenue.recreationAnchors: 1.2 toward the dial, feet y73). */
    static double[][] podEyes() {
        double[][] out = new double[CAGE_SRC.length][];
        for (int i = 0; i < CAGE_SRC.length; i++) {
            double ox = CAGE_SRC[i][0] + 3 + 0.5, oz = CAGE_SRC[i][1] - 78 + 0.5;
            double dx = HUB_CX - ox, dz = HUB_CZ - oz, len = Math.hypot(dx, dz);
            out[i] = new double[]{ox + dx / len * 1.2 - HUB_CX, 73 + 1.62 - HUB_FLOOR, oz + dz / len * 1.2 - HUB_CZ};
        }
        return out;
    }

    /**
     * Share of cube i that an eye sees: rays from a 4x4x4 grid of points inside the cube to the eye, blocked by any
     * other cube (axis-aligned, edge {@code size}). 1 = nothing in front of it.
     */
    static double visible(double[][] cubes, double size, double[] eye, int i) {
        int n = 4, ok = 0, all = 0;
        double[] c = cubes[i];
        for (int a = 0; a < n; a++) for (int b = 0; b < n; b++) for (int k = 0; k < n; k++) {
            double[] p = {c[0] + ((a + 0.5) / n - 0.5) * size, c[1] + ((b + 0.5) / n - 0.5) * size, c[2] + ((k + 0.5) / n - 0.5) * size};
            double[] d = {eye[0] - p[0], eye[1] - p[1], eye[2] - p[2]};
            boolean blocked = false;
            for (int j = 0; j < cubes.length && !blocked; j++) if (j != i) blocked = hits(p, d, cubes[j], size);
            all++;
            if (!blocked) ok++;
        }
        return ok / (double) all;
    }

    private static boolean hits(double[] o, double[] d, double[] c, double size) {
        double t0 = 1e-4, t1 = 1.0;
        for (int k = 0; k < 3; k++) {
            double lo = c[k] - size / 2, hi = c[k] + size / 2;
            if (Math.abs(d[k]) < 1e-12) {
                if (o[k] < lo || o[k] > hi) return false;
                continue;
            }
            double a = (lo - o[k]) / d[k], b = (hi - o[k]) / d[k];
            t0 = Math.max(t0, Math.min(a, b));
            t1 = Math.min(t1, Math.max(a, b));
            if (t0 > t1) return false;
        }
        return true;
    }

    /** Worst visibility of any cube from any pod. */
    static double worst(GantryLayout g) {
        double[][] cubes = new double[g.n][];
        for (int s = 0; s < g.n; s++) cubes[s] = new double[]{g.cube(s)[0], g.cubeY, g.cube(s)[1]};
        double min = 1.0;
        for (double[] eye : podEyes()) for (int s = 0; s < g.n; s++) min = Math.min(min, visible(cubes, g.cubeScale, eye, s));
        return min;
    }

    private static GantryLayout hubRing(int n, double base, GantryLayout.CellTest test) {
        GantryLayout.Ring r = GantryLayout.pickRing(n, base, HUB_CX, HUB_CZ, 3, HUB_BOX_TOP, test);
        if (r == null) return null;
        return GantryLayout.ringed(n, base, GantryLayout.ringSpots(r, HUB_CX, HUB_CZ, 3), 3, HUB_BOX_TOP + r.lift() - HUB_FLOOR);
    }

    /** owner 2026-12-18: "the cube on the very right behind Race, you can't see it" - no cube hides behind another. */
    private static void ringVisibleFromEveryPod() {
        double base8 = Math.toRadians(67.5);
        GantryLayout.Ring r8 = GantryLayout.pickRing(8, base8, HUB_CX, HUB_CZ, 3, HUB_BOX_TOP, (x, y, z) -> true);
        check("ring: widest radius, raised two blocks when there is room", r8 != null && r8.radius() == GantryLayout.RING_MAX
                && r8.lift() == 2, r8 == null ? "null" : r8.radius() + " / " + r8.lift());
        GantryLayout ring = hubRing(8, base8, (x, y, z) -> true);
        double w = worst(ring);
        check("ring of 8: every cube >= 90% visible from every pod", w >= 0.9, "worst=" + w);

        double[][] spots = new double[8][];
        int[] slot8 = GantryLayout.assign(angles(HUB_BOXES), 8, base8);
        for (int s = 0; s < 8; s++) spots[s] = HUB_BOXES[slot8[s]];
        double old = worst(GantryLayout.hanging(8, base8, spots, 3.0, HUB_BOX_TOP - HUB_FLOOR));
        check("old box pairs: a cube was mostly hidden (the bug)", old < 0.6, "worst=" + old);

        GantryLayout six = hubRing(6, Math.toRadians(90), (x, y, z) -> true);
        check("ring of 6: every cube >= 90% visible from every pod", six != null && worst(six) >= 0.9,
                six == null ? "null" : "worst=" + worst(six));

        boolean even = true, bisector = true;
        for (int s = 0; s < 8; s++) {
            double[] p = ring.cube(s);
            even &= Math.abs(Math.hypot(p[0], p[1]) - 11.0) < 1.0;
            bisector &= GantryLayout.angDist(Math.atan2(p[1], p[0]), base8 + s * Math.PI / 4.0) < Math.toRadians(8);
        }
        check("ring: cubes on their wedge bisectors, evenly out", even && bisector, "");
        check("ring: block-aligned faces", Math.abs(ring.faceAngle(1) / (Math.PI / 2) - Math.round(ring.faceAngle(1) / (Math.PI / 2))) < 1e-9, "");
        check("ring: one board, over the centre above the cubes", ring.boardAngles().length == 1
                && ring.boardPoint(0)[0] == 0 && ring.boardPoint(0)[2] == 0 && ring.boardPoint(0)[1] > ring.cubeTop,
                java.util.Arrays.toString(ring.boardPoint(0)));
    }

    private static double[] angles(double[][] spots) {
        double[] a = new double[spots.length];
        for (int i = 0; i < a.length; i++) a[i] = Math.atan2(spots[i][1], spots[i][0]);
        return a;
    }

    /** The ring shrinks / drops when blocks are in the way, never puts a cube in a block, and gives up cleanly. */
    private static void ringFallsBack() {
        double base8 = Math.toRadians(67.5);
        // pods' glass from r 9.6 out (block centres)
        GantryLayout.CellTest walls = (x, y, z) -> Math.hypot(x + 0.5 - HUB_CX, z + 0.5 - HUB_CZ) < 9.6;
        GantryLayout.Ring r = GantryLayout.pickRing(8, base8, HUB_CX, HUB_CZ, 3, HUB_BOX_TOP, walls);
        boolean inside = r != null;
        for (int s = 0; r != null && s < 8; s++) {
            int[] k = r.corners()[s];
            for (int x = 0; x < 3; x++) for (int y = 0; y < 3; y++) for (int z = 0; z < 3; z++)
                inside &= walls.free(k[0] + x, k[1] + y, k[2] + z);
        }
        check("ring: pulled in when the outside is blocked, every block free", inside && r.radius() < GantryLayout.RING_MAX,
                r == null ? "null" : "r=" + r.radius());
        GantryLayout.Ring low = GantryLayout.pickRing(8, base8, HUB_CX, HUB_CZ, 3, HUB_BOX_TOP, (x, y, z) -> y < 82);
        check("ring: stays one block up when the second is blocked", low != null && low.lift() == 1
                && low.corners()[0][1] == HUB_BOX_TOP + 1 - 3, low == null ? "null" : "lift=" + low.lift());
        check("ring: nothing free -> null (box layout is used)",
                GantryLayout.pickRing(8, base8, HUB_CX, HUB_CZ, 3, HUB_BOX_TOP, (x, y, z) -> false) == null, "");
        GantryLayout.Ring tight = GantryLayout.pickRing(8, base8, HUB_CX, HUB_CZ, 3, HUB_BOX_TOP,
                (x, y, z) -> Math.hypot(x + 0.5 - HUB_CX, z + 0.5 - HUB_CZ) < 6.0);
        boolean apart = true;
        for (int a = 0; tight != null && a < 8; a++) for (int b = 0; b < a; b++) {
            int[] p = tight.corners()[a], q = tight.corners()[b];
            apart &= Math.max(Math.abs(p[0] - q[0]), Math.abs(p[2] - q[2])) >= 4;
        }
        check("ring: cubes never touch each other", apart, "");
    }

    /** owner 2026-12-18: the lift goes in under the cubes, then straight up between the cross arms. */
    private static void liftPath() {
        GantryLayout ring = hubRing(8, Math.toRadians(67.5), (x, y, z) -> true);
        double cubeBottom = ring.cubeY - ring.cubeScale / 2.0;
        boolean under = true, ends = true, clearOfArms = true;
        double[][] eyes = podEyes();
        for (int i = 0; i < eyes.length; i++) {
            double[] from = {eyes[i][0], eyes[i][1] - 1.62, eyes[i][2]};
            for (int k = 0; k < 6; k++) {
                double[] to = LiftPath.target(i * 4 + k, from[0], from[2]);
                for (int step = 0; step <= 100; step++) {
                    double[] p = LiftPath.path(from, to, step / 100.0);
                    double r = Math.hypot(p[0], p[2]);
                    // where the cube ring is, the player's head stays under the cubes
                    if (r > 11.0 - 2.5 && r < 11.0 + 2.5) under &= p[1] + 1.8 < cubeBottom;
                }
                double[] end = LiftPath.path(from, to, 1.0);
                ends &= Math.abs(end[1] - to[1]) < 1e-9 && to[1] >= LiftPath.TOP && Math.hypot(end[0], end[2]) < 4.5;
                clearOfArms &= Math.abs(to[0]) > 0.8 && Math.abs(to[2]) > 0.8;
            }
        }
        check("lift: head under the cube ring while moving in", under, "bottom=" + cubeBottom);
        check("lift: ends at the top of the dome, near the centre", ends, "");
        check("lift: hover spots between the cross arms", clearOfArms, "");
    }

    private static void rollCallTiming() {
        int perGame = 50, max = 180;
        check("8 games: interval shrinks to fit 9 s", RollCall.interval(8, perGame, max, 20) == 22,
                "i=" + RollCall.interval(8, perGame, max, 20));
        check("2 games: full 2.5 s each", RollCall.interval(2, perGame, max, 20) == 50, "");
        check("never below the floor", RollCall.interval(40, perGame, max, 20) == 20, "");
        int opening = RollCall.openingTicks(80, 8, 22, 20, 40);
        check("first vote: OPENING grows by ~8 s at most", opening == 20 + 8 * 22 + 40 && opening - 80 <= 160,
                "opening=" + opening);
        check("one new game: OPENING stays as configured", RollCall.openingTicks(80, 1, 50, 20, 40) <= 120 - 10,
                "opening=" + RollCall.openingTicks(80, 1, 50, 20, 40));
        check("nothing to call: configured length", RollCall.openingTicks(80, 0, 50, 20, 40) == 80, "");
    }

    private static void rollCallDue() {
        RollCall rc = new RollCall(List.of(3, 0, 5), 20, 50);
        check("nothing before the lead-in", rc.due(19).isEmpty(), "");
        check("first flip at the lead-in", rc.due(20).equals(List.of(3)), "");
        check("not twice", rc.due(21).isEmpty(), "");
        check("a late tick catches up", rc.due(130).equals(List.of(0, 5)), "");
        check("done after all", rc.done(), "");
        RollCall early = new RollCall(List.of(1, 2, 4), 20, 50);
        early.due(25);
        check("rest() flips what is left", early.rest().equals(List.of(2, 4)) && early.done(), "");
        check("title after the last flip", rc.titleTick() > 20 + 2 * 50, "t=" + rc.titleTick());
    }

    private static void multiplierText() {
        check("x1.0", RollCall.multiplier(1.0).equals("×1.0"), RollCall.multiplier(1.0));
        check("x2.5", RollCall.multiplier(2.5).equals("×2.5"), RollCall.multiplier(2.5));
        check("x1.25 keeps two decimals", RollCall.multiplier(1.25).equals("×1.25"), RollCall.multiplier(1.25));
    }

    private static void cubeModels() {
        check("hidden cube model", DomeCubeModels.HIDDEN == 16000, "");
        check("every board value has a model", DomeCubeModels.board(1.0) > 0 && DomeCubeModels.board(1.5) > 0
                && DomeCubeModels.board(2.0) > 0 && DomeCubeModels.board(2.5) > 0 && DomeCubeModels.board(3.0) > 0, "");
        check("unknown multiplier -> blank board + text", DomeCubeModels.board(1.25) < 0, "");
        check("known game cube", DomeCubeModels.cube("tgttos") > 16000, "");
        check("alias game cube", DomeCubeModels.cube("meltdown15") == DomeCubeModels.cube("meltdown"), "");
        check("unknown game -> fallback", DomeCubeModels.cube("nope") < 0, "");
        check("null game -> fallback", DomeCubeModels.cube(null) < 0, "");
    }

    private static void check(String name, boolean ok, String detail) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL " + name + (detail == null || detail.isEmpty() ? "" : " (" + detail + ")"));
        }
    }
}
