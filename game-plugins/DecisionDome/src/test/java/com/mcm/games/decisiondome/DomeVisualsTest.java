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
