package com.mcm.games.hitw;

import org.bukkit.*;
import org.bukkit.block.Block;

import java.util.ArrayList;
import java.util.List;

/**
 * The mcc_hitw void world and the floating platform built in it.
 *
 * Platform = MCC's Classic platform (MCC R+ / MCC 18 onward), read cell by cell from the MCC wiki shrink diagrams
 * (research/mcc_archive/hole_in_the_wall/hitw-1/frames/classic_platform_shape_mccR.gif = hitw-2 evt_HITWPlatform-Classic4.gif):
 * a 12 x 12 octagonal ring of grey tiles with black rims and a hole in the middle. It shrinks twice from the inside out.
 * Cells x/z -6..5 (the centre of the platform is the block corner 0,0).
 *
 * Walls are 14 lanes wide (the MCC diagram width = the platform plus one lane on each side), lateral -7..6.
 */
final class Arena {
    static final String WORLD_NAME = "mcc_hitw";
    /** Platform width in cells (x/z -PLAT/2 .. PLAT/2-1). */
    static final int PLAT = 12;
    static final int PLAT_MIN = -PLAT / 2, PLAT_MAX = PLAT / 2 - 1;
    /** Wall width in lanes; lane li sits at lateral li - LANE_OFF. */
    static final int LANES = 14;
    static final int LANE_OFF = 7;
    static final int FLOOR_Y = 99;
    /** Lowest wall row; walls occupy WALL_Y .. WALL_Y + WALL_H - 1. */
    static final int WALL_Y = 100;
    static final int WALL_H = 5;
    /** Walls start this many cells from the centre and travel to the same distance on the other side. */
    static final int START = 14;
    /** Players below this Y are out. */
    static final double ELIM_Y = 90;

    /** Covers the cosmetic enclosure ({@link HitwEnclosure}: back walls at +-24/25, floor y 84, top y 114). */
    private static final int CLEAR_R = 27;
    private static final int CLEAR_MIN_Y = 78, CLEAR_MAX_Y = 116;

    /**
     * The three Classic platform states (full, after shrink 1, after shrink 2), north row first, west column first.
     * {@code o} grey tile, {@code #} black rim, {@code .} air.
     */
    static final String[][] SHAPES = {
            {
                    "...######...",
                    "..#oooooo#..",
                    ".#oooooooo#.",
                    "#oooo##oooo#",
                    "#ooo#..#ooo#",
                    "#oo#....#oo#",
                    "#oo#....#oo#",
                    "#ooo#..#ooo#",
                    "#oooo##oooo#",
                    ".#oooooooo#.",
                    "..#oooooo#..",
                    "...######..."},
            {
                    "...######...",
                    "..#oooooo#..",
                    ".#ooo##ooo#.",
                    "#ooo#..#ooo#",
                    "#oo#....#oo#",
                    "#o#......#o#",
                    "#o#......#o#",
                    "#oo#....#oo#",
                    "#ooo#..#ooo#",
                    ".#ooo##ooo#.",
                    "..#oooooo#..",
                    "...######..."},
            {
                    "...######...",
                    "..#oooooo#..",
                    ".#oo####oo#.",
                    "#oo#....#oo#",
                    "#o#......#o#",
                    "#o#......#o#",
                    "#o#......#o#",
                    "#o#......#o#",
                    "#oo#....#oo#",
                    ".#oo####oo#.",
                    "..#oooooo#..",
                    "...######..."}};

    /** Index of the current shape in {@link #SHAPES}. */
    private int stage;

    World world() { return Bukkit.getWorld(WORLD_NAME); }

    int stage() { return stage; }

    int maxStage() { return SHAPES.length - 1; }

    World ensureWorld() {
        World w = Bukkit.getWorld(WORLD_NAME);
        if (w == null) {
            WorldCreator wc = new WorldCreator(WORLD_NAME)
                    .environment(World.Environment.NORMAL)
                    .generator(new VoidGenerator())
                    .generateStructures(false);
            w = wc.createWorld();
        }
        if (w == null) return null;
        w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        w.setGameRule(GameRule.FALL_DAMAGE, false);
        w.setGameRule(GameRule.KEEP_INVENTORY, true);
        w.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        w.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
        w.setGameRule(GameRule.DO_FIRE_TICK, false);
        w.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
        w.setGameRule(GameRule.DO_TRADER_SPAWNING, false);
        w.setGameRule(GameRule.DO_PATROL_SPAWNING, false);
        w.setGameRule(GameRule.DO_INSOMNIA, false);
        w.setTime(6000);
        w.setStorm(false);
        w.setThundering(false);
        w.setDifficulty(Difficulty.PEACEFUL);
        w.setPVP(true);
        w.setSpawnLocation(0, FLOOR_Y + 1, PLAT_MIN + 1);
        return w;
    }

    /** Remove everything we could have built. Safe if the world is not loaded. */
    void clear() {
        World w = world();
        if (w == null) return;
        for (int x = -CLEAR_R; x <= CLEAR_R; x++)
            for (int z = -CLEAR_R; z <= CLEAR_R; z++)
                for (int y = CLEAR_MIN_Y; y <= CLEAR_MAX_Y; y++) {
                    Block b = w.getBlockAt(x, y, z);
                    if (b.getType() != Material.AIR) b.setType(Material.AIR, false);
                }
    }

    /** Shape character of cell (x, z) in stage {@code st}; '.' outside. */
    static char cell(int st, int x, int z) {
        int c = x - PLAT_MIN, r = z - PLAT_MIN;
        if (c < 0 || r < 0 || c >= PLAT || r >= PLAT) return '.';
        return SHAPES[st][r].charAt(c);
    }

    boolean floorAt(int x, int z) { return cell(stage, x, z) != '.'; }

    void build() {
        World w = world();
        if (w == null) return;
        stage = 0;
        paintStage(w, 0);

        // wall "launch gates" on all four sides (no floor parts, so nobody lands on them)
        int latMin = -LANE_OFF - 2, latMax = LANES - LANE_OFF + 1;
        for (int side = 0; side < 4; side++) {
            boolean axisX = side < 2;
            int a = (side % 2 == 0) ? START + 1 : -START - 2;
            for (int lat = latMin; lat <= latMax; lat++) setAxis(w, axisX, a, WALL_Y + WALL_H + 1, lat, Material.POLISHED_BLACKSTONE);
            for (int y = WALL_Y - 3; y <= WALL_Y + WALL_H + 1; y++) {
                setAxis(w, axisX, a, y, latMin, Material.POLISHED_BLACKSTONE_BRICKS);
                setAxis(w, axisX, a, y, latMax, Material.POLISHED_BLACKSTONE_BRICKS);
            }
            setAxis(w, axisX, a, WALL_Y + WALL_H + 2, latMin, Material.SEA_LANTERN);
            setAxis(w, axisX, a, WALL_Y + WALL_H + 2, latMax, Material.SEA_LANTERN);
            setAxis(w, axisX, a, WALL_Y + WALL_H + 2, 0, Material.LIME_STAINED_GLASS);
        }

        // corner pillars
        for (int x : new int[]{-13, 12})
            for (int z : new int[]{-13, 12}) {
                for (int y = FLOOR_Y - 14; y <= WALL_Y + 3; y++) w.getBlockAt(x, y, z).setType(Material.QUARTZ_PILLAR, false);
                w.getBlockAt(x, WALL_Y + 4, z).setType(Material.SEA_LANTERN, false);
            }

        // cosmetic MCC-style box with a NORTH / EAST / SOUTH / WEST letter bay on each side (never in a wall path)
        HitwEnclosure.build((x, y, z, m) -> w.getBlockAt(x, y, z).setType(m, false));
    }

    private void paintStage(World w, int st) {
        for (int x = PLAT_MIN; x <= PLAT_MAX; x++)
            for (int z = PLAT_MIN; z <= PLAT_MAX; z++) {
                char ch = cell(st, x, z);
                Material top = ch == 'o' ? Material.SMOOTH_STONE : ch == '#' ? Material.BLACK_CONCRETE : Material.AIR;
                w.getBlockAt(x, FLOOR_Y, z).setType(top, false);
                w.getBlockAt(x, FLOOR_Y - 1, z).setType(ch == '.' ? Material.AIR : Material.QUARTZ_BLOCK, false);
            }
    }

    private static void setAxis(World w, boolean axisX, int axis, int y, int lat, Material m) {
        if (axisX) w.getBlockAt(axis, y, lat).setType(m, false);
        else w.getBlockAt(lat, y, axis).setType(m, false);
    }

    /** MCC "Platform shrinking!": the floor that goes in the next step turns red. */
    void warnShrink() {
        World w = world();
        if (w == null || stage >= maxStage()) return;
        for (int x = PLAT_MIN; x <= PLAT_MAX; x++)
            for (int z = PLAT_MIN; z <= PLAT_MAX; z++)
                if (cell(stage, x, z) != '.' && cell(stage + 1, x, z) == '.')
                    w.getBlockAt(x, FLOOR_Y, z).setType(Material.RED_CONCRETE, false);
    }

    /** Next shrink step: the red floor goes, the new inner rim turns black. */
    void shrink() {
        World w = world();
        if (w == null || stage >= maxStage()) return;
        int from = stage;
        stage++;
        for (int x = PLAT_MIN; x <= PLAT_MAX; x++)
            for (int z = PLAT_MIN; z <= PLAT_MAX; z++)
                if (cell(from, x, z) != '.' && cell(stage, x, z) == '.' && ((x + z) & 1) == 0)
                    w.spawnParticle(Particle.CLOUD, x + 0.5, FLOOR_Y + 0.5, z + 0.5, 2, 0.2, 0.2, 0.2, 0.01);
        paintStage(w, stage);
    }

    /** Wall lanes (index 0..LANES-1) that have platform floor under them right now. */
    boolean[] floorLanes(boolean axisX) {
        boolean[] out = new boolean[LANES];
        for (int li = 0; li < LANES; li++) {
            int lat = li - LANE_OFF;
            for (int a = PLAT_MIN; a <= PLAT_MAX && !out[li]; a++)
                out[li] = axisX ? floorAt(a, lat) : floorAt(lat, a);
        }
        return out;
    }

    /** Floor cells of the full platform (spawn spots), sorted by angle around the centre. */
    List<int[]> spawnCells() {
        List<int[]> out = new ArrayList<>();
        for (int x = PLAT_MIN; x <= PLAT_MAX; x++)
            for (int z = PLAT_MIN; z <= PLAT_MAX; z++)
                if (cell(0, x, z) != '.') out.add(new int[]{x, z});
        out.sort((a, b) -> Double.compare(Math.atan2(a[1] + 0.5, a[0] + 0.5), Math.atan2(b[1] + 0.5, b[0] + 0.5)));
        return out;
    }

    /** Floor cells of the current stage. */
    List<int[]> floorCells() {
        List<int[]> out = new ArrayList<>();
        for (int x = PLAT_MIN; x <= PLAT_MAX; x++)
            for (int z = PLAT_MIN; z <= PLAT_MAX; z++)
                if (floorAt(x, z)) out.add(new int[]{x, z});
        return out;
    }

    Location spectatorPoint() {
        World w = world();
        return new Location(w, 0, WALL_Y + 12, -START - 8.5, 0f, 32f);
    }
}
