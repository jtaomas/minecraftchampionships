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

    /** Room numbers: 0 = start pens and water slide, 1..3 = challenge rooms, 4 = sprint. */
    static final int ROOM_BEASTS = 1, ROOM_PAINT = 2, ROOM_CAKE = 3, ROOM_SPRINT = 4;
    static final String[] ROOM_TITLE = {"Start", "Defeat the Beasts!", "Copy the Painting!", "Bake some Cakes!", "Sprint!"};
    static final String[] ROOM_TEXT = {
            "",
            "Defeat as many monsters as you can before the timer ends!",
            "Use the colored paint pots and copy the paintings!",
            "Gather ingredients for cake and deposit them at the center!",
            "Get to the finish line!"};

    // ---- start pens: four per lane, a glass gate in front, TNT behind (the TNT launch at GO)
    static final double[][] STARTS = {{2104.5, 73.13, 4266.5}, {2104.5, 73.13, 4259.5}, {2104.5, 73.13, 4252.5}, {2104.5, 73.13, 4245.5}};
    static final int GATE_X = 2106, GATE_Y0 = 73, GATE_Y1 = 75;
    static final int[][] GATE_Z = {{4265, 4267}, {4258, 4260}, {4251, 4253}, {4244, 4246}};
    static final double TNT_X = 2101.5;

    // ---- doors: door i separates room i from room i+1 (door 0 = start -> Beasts). 1 wide (x), 3 high, 2 deep (z).
    static final int[] DOOR_X = {2159, 2191, 2223, 2255};
    static final int DOOR_Y0 = 64, DOOR_Z0 = 4255, DOOR_Z1 = 4256;

    /** Where room n's stragglers are teleported (and its spawn after a defeat / fall). Faces +x. */
    static final double[][] ROOM_SPAWN = {
            {2104.5, 73.13, 4256.5},
            {2164.14, 61.0, 4256.07},
            {2195.71, 64.0, 4255.96},
            {2228.08, 64.0, 4256.02},
            {2259.28, 62.2, 4255.88}};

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
    /** Chunks a lane keeps loaded while a game runs (cx, cz ranges of lane 0). */
    static final int TICKET_CX0 = 130, TICKET_CX1 = 145, TICKET_CZ0 = 265, TICKET_CZ1 = 267;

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

    /** Lane index from a z coordinate (nearest lane centre), or -1 if outside every lane. */
    static int laneAtZ(double z) {
        int k = (int) Math.round((z - 4256.0) / LANE_DZ);
        if (k < 0 || k >= MAX_LANES) return -1;
        double local = z - (double) k * LANE_DZ;
        return local >= LANE_BOX.getMinZ() && local <= LANE_BOX.getMaxZ() ? k : -1;
    }

    /** Room area of an x coordinate: 0 before door 0, n after door n-1. */
    static int areaAtX(double x) {
        int a = 0;
        for (int d : DOOR_X) if (x > d + 0.5) a++;
        return a;
    }
}
