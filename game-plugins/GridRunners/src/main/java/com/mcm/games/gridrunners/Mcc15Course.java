package com.mcm.games.gridrunners;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.util.BoundingBox;

/**
 * Fixed coordinates of the MCC x Minecraft 15th Anniversary Party Grid Runners course, as converted from the Bedrock
 * world into {@code mcc15_gridrunners/} (lane 0 = the original map). Every other lane is an exact copy shifted by
 * {@link #LANE_DZ} blocks along z, made offline when the world was converted. Coordinates come from the converted map
 * and from the MCCxMinecraftReborn data file {@code mcdata/gr.mcdata} (GPL-3.0, used as a reference only).
 */
final class Mcc15Course {
    private Mcc15Course() {}

    static final String WORLD = "mcc15_gridrunners";
    /** Lane k is lane 0 shifted by k * LANE_DZ blocks along +z (8 chunks). */
    static final int LANE_DZ = 128;
    /** Lanes pre-built in the converted world. */
    static final int MAX_LANES = 12;

    /**
     * Room kinds: 0 = start pens and water slide, 1..3 = the original challenge rooms (along +x), 4..8 = the annex rooms
     * (original designs, built by code beside each lane, see {@link Mcc15Annex}), 9 = sprint hall and finish.
     * A lane's progress is a STAGE (0 = start, 1..N = the active rooms in order, N+1 = sprint), see Mcc15Game.
     */
    static final int ROOM_BEASTS = 1, ROOM_PAINT = 2, ROOM_CAKE = 3, ROOM_TARGETS = 4, ROOM_BRIDGE = 5, ROOM_CLIMB = 6,
            ROOM_CODE = 7, ROOM_DIGITS = 8, ROOM_SPRINT = 9;
    static final String[] ROOM_TITLE = {"Start", "Defeat the Beasts!", "Copy the Painting!", "Bake some Cakes!", "Target Booths!",
            "Hold the Bridge!", "Beacon Climb!", "Code Wall!", "Secret Digits!", "Race to the Finish!"};
    /** Title subtitle / chat line on entry: what to do, and how the team splits up. */
    static final String[] ROOM_TEXT = {
            "",
            "Kill every monster, wave after wave. Some hide in corners: they glow after a while!",
            "Split 2-2: each pair copies one painting. Dip your brush in a pot, then shoot the canvas.",
            "Split up: eggs (chickens), milk (cows + buckets), sugar (cane), wheat. Bring them to the cake!",
            "Everyone gets their own booth: shoot the 3 targets in YOUR range.",
            "Orange plates hold the orange bridge, blue plates the blue one. Then everyone onto the EXIT PAD.",
            "Light all the lamps AT THE SAME TIME: stand on a lamp to light it. Spread out!",
            "READERS see the code, PRESSERS press it. Call out the colours in order!",
            "You each have a secret digit. Press them on the keypad from lowest to highest, each your own.",
            "Race to the finish line!"};
    /** Short objective for the action bar; {n} is replaced by the progress. */
    static final String[] ROOM_BAR = {"", "Defeat all monsters to continue ({n})", "Copy the paintings to continue ({n})", "Bake the cakes to continue ({n})",
            "Shoot all the targets to continue ({n})", "Get all players to the exit pad ({n})", "Light every lamp at once ({n})",
            "Press the code to continue ({n})", "Press the digits, lowest first ({n})", "Race to the Finish!"};

    // ---- start pens: four per lane, a glass gate in front, TNT behind (the TNT launch at GO)
    static final double[][] STARTS = {{2104.5, 73.13, 4266.5}, {2104.5, 73.13, 4259.5}, {2104.5, 73.13, 4252.5}, {2104.5, 73.13, 4245.5}};
    static final int GATE_X = 2106, GATE_Y0 = 73, GATE_Y1 = 75;
    static final int[][] GATE_Z = {{4265, 4267}, {4258, 4260}, {4251, 4253}, {4244, 4246}};
    static final double TNT_X = 2101.5;

    // ---- doors: door i separates room i from room i+1 (door 0 = start -> Beasts). 1 wide (x), 3 high, 2 deep (z).
    static final int[] DOOR_X = {2159, 2191, 2223, 2255};
    static final int DOOR_Y0 = 64, DOOR_Z0 = 4255, DOOR_Z1 = 4256;

    /** Where a room kind's team spawns after a fall or a transit. Faces +x. Index = room kind (0 start ... 9 sprint). */
    static final double[][] ROOM_SPAWN = {
            {2104.5, 73.13, 4256.5},
            {2164.14, 61.0, 4256.07},
            {2195.71, 64.0, 4255.96},
            {2228.08, 64.0, 4256.02},
            {2162.5, 64.0, 4309.0},     // targets: behind the shooting lanes
            {2194.5, 64.0, 4309.0},     // bridge: west ledge
            {2227.5, 64.0, 4309.0},     // climb
            {2257.5, 64.0, 4309.0},     // code wall: lobby
            {2291.5, 64.0, 4309.0},     // digits
            {2259.28, 62.2, 4255.88}};  // sprint

    // ---- room 1: Beasts
    static final double[][] MOB_SPAWNS = {{2176.06, 61.0, 4256.09}, {2173.36, 61.0, 4258.58}, {2178.67, 61.0, 4258.56},
            {2178.45, 61.0, 4253.39}, {2173.48, 61.0, 4253.53}};
    static final BoundingBox BEAST_BOX = new BoundingBox(2160, 55, 4241, 2191, 76, 4271);

    // ---- room 2: Copy the Painting. Wall 0 (north, z 4242) and wall 1 (south, z 4269); reference 8x5 at x 2198..2205,
    //      canvas 8x5 at x 2210..2217, both y 65..69. Ten reference paintings are stored under the floor at
    //      x 2198..2205, y 55..59, z 4242 + 2 * id (concrete).
    static final int PAINT_W = 8, PAINT_H = 5, PAINTINGS = 10;
    static final int REF_X0 = 2198, CANVAS_X0 = 2210, WALL_Y0 = 65, STORE_Y0 = 55, STORE_Z0 = 4242;
    static final int[] WALL_Z = {4242, 4269};
    static final Material CANVAS = Material.WHITE_TERRACOTTA;
    /** Paint pot centres (x, z) at y 64 and their colour (the concrete under each pot in the map). */
    static final double[][] POTS = {{2196.5, 4251.5}, {2205.5, 4251.5}, {2210.5, 4251.5}, {2219.5, 4251.5},
            {2196.5, 4260.5}, {2205.5, 4260.5}, {2210.5, 4260.5}, {2219.5, 4260.5}};
    static final Mcc15Paint[] POT_COLOURS = {Mcc15Paint.WHITE, Mcc15Paint.PURPLE, Mcc15Paint.GREEN, Mcc15Paint.BLUE,
            Mcc15Paint.RED, Mcc15Paint.YELLOW, Mcc15Paint.BROWN, Mcc15Paint.BLACK};
    static final double POT_Y = 64.0;

    // ---- room 3: Bake some Cakes
    static final double[] CAKE = {2240.0, 66.0, 4256.0};
    static final int[] CHEST = {2249, 64, 4260};
    static final double[] CHICKEN_SPAWN = {2229.48, 67.0, 4245.05};
    static final double[] COW_SPAWN = {2250.53, 65.0, 4263.52};
    /** Sugar cane spots (the lowest cane block; grows to 3 tall). */
    static final int[][] REEDS = {{2251, 64, 4242}, {2252, 64, 4243}, {2253, 64, 4244}, {2253, 64, 4245},
            {2243, 64, 4268}, {2242, 64, 4269}, {2240, 64, 4269}, {2239, 64, 4269}};
    /** Wheat 2x2 patches {x0, y, z0, x1, z1} (y = crop level, farmland below). */
    static final int[][] WHEAT = {{2236, 67, 4243, 2237, 4244}, {2227, 68, 4264, 2228, 4265},
            {2227, 68, 4267, 2228, 4268}, {2240, 66, 4245, 2241, 4246}};
    static final BoundingBox CAKE_ROOM_BOX = new BoundingBox(2224, 55, 4241, 2255, 80, 4271);

    // ---- room 4: sprint, finish line
    static final BoundingBox FINISH = new BoundingBox(2300.3, 60.73, 4251.3, 2340, 68.2, 4260.7);

    /** Spectator overview point inside the lane, above the painting room, looking down the course. */
    static final double[] OVERVIEW = {2176.5, 79.0, 4256.5};
    /** Whole lane incl. start building and finish stage (for spectators and void checks). */
    static final BoundingBox LANE_BOX = new BoundingBox(2078, 40, 4232, 2342, 100, 4292);
    /** The annex strip (z 4293..4324 of lane 0 is the only empty band in the lane's 128-block slot; the map's scenery is at z >= 4325). */
    static final int ANNEX_Z0 = 4293, ANNEX_Z1 = 4324, ANNEX_X0 = 2159;
    static final BoundingBox ANNEX_BOX = new BoundingBox(2150, 55, 4290, 2330, 100, 4330);
    /** Main lane plus annex: where a team's players must stay (void and out-of-bounds check). */
    static final BoundingBox LANE_ALL = new BoundingBox(2078, 40, 4232, 2342, 100, 4330);
    /** Annex room k (kind 4..8) spans x annexX0(k) .. annexX0(k) + 30; its east wall column / exit door is at annexDoorX(k). */
    static int annexX0(int kind) { return 2160 + 32 * (kind - 4); }
    static int annexDoorX(int kind) { return 2191 + 32 * (kind - 4); }
    static final int ANNEX_DOOR_Z0 = 4308, ANNEX_DOOR_Z1 = 4309;
    /** Chunks a lane keeps loaded while a game runs (cx, cz ranges of lane 0). */
    static final int TICKET_CX0 = 130, TICKET_CX1 = 145, TICKET_CZ0 = 265, TICKET_CZ1 = 270;

    static Location loc(World w, double[] p, int lane) {
        return new Location(w, p[0], p[1], p[2] + (double) lane * LANE_DZ, -90f, 0f);
    }

    static Location roomSpawn(World w, int room, int lane) { return loc(w, ROOM_SPAWN[room], lane); }

    static Location overview(World w, int lane) {
        Location l = loc(w, OVERVIEW, lane);
        l.setPitch(25f);
        return l;
    }

    static BoundingBox shift(BoundingBox b, int lane) { return b.clone().shift(0, 0, (double) lane * LANE_DZ); }

    /** Lane index from a z coordinate (main lane or its annex), or -1 if outside every lane. */
    static int laneAtZ(double z) {
        int k = (int) Math.floor((z - LANE_ALL.getMinZ()) / LANE_DZ);
        if (k < 0 || k >= MAX_LANES) return -1;
        double local = z - (double) k * LANE_DZ;
        return local >= LANE_ALL.getMinZ() && local <= LANE_ALL.getMaxZ() ? k : -1;
    }

    /** True if a lane-local z is in the annex strip. */
    static boolean inAnnexZ(double localZ) { return localZ >= ANNEX_Z0 - 0.5; }

    /** Room area of an x coordinate: 0 before door 0, n after door n-1. */
    static int areaAtX(double x) {
        int a = 0;
        for (int d : DOOR_X) if (x > d + 0.5) a++;
        return a;
    }
}
