package com.mcm.games.meltdown.mcc15;

import org.bukkit.entity.EntityType;

import java.util.List;

/**
 * Fixed layout of the converted "MCC x Minecraft 15th Anniversary Party" Meltdown facility (world mcc15_meltdown,
 * Bedrock coordinates kept 1:1 by the conversion), set up for team-based MCC Meltdown
 * (game-plugins/Meltdown/PLAN_MCC_MELTDOWN.md section 3).
 *
 * <p>Sources: the door rectangles, spawner blocks ({@code noxcrew.ft:melt_spawner}) were read from the downloaded
 * world itself. The room volumes and the mob roster per room follow the community recreation MCCxMinecraftReborn
 * (Howie114514, GPL-3.0, scripts/data/meltdown.ts); only the map facts were taken, no code. Zones, new doorways,
 * team spawns, capture points and the core come from the walkable-surface analysis in
 * research/mcc_archive/meltdown/map_analysis/.
 */
final class Md15Map {
    private Md15Map() {}

    /** Inclusive block box. */
    record Box(int x1, int y1, int z1, int x2, int y2, int z2) {
        static Box of(int ax, int ay, int az, int bx, int by, int bz) {
            return new Box(Math.min(ax, bx), Math.min(ay, by), Math.min(az, bz), Math.max(ax, bx), Math.max(ay, by), Math.max(az, bz));
        }
        boolean contains(int x, int y, int z) {
            return x >= x1 && x <= x2 && y >= y1 && y <= y2 && z >= z1 && z <= z2;
        }
        boolean containsXZ(int x, int z) { return x >= x1 && x <= x2 && z >= z1 && z <= z2; }
        /** Chebyshev distance in x/z from a column to this box (0 inside). */
        int distXZ(int x, int z) {
            int dx = x < x1 ? x1 - x : x > x2 ? x - x2 : 0;
            int dz = z < z1 ? z1 - z : z > z2 ? z - z2 : 0;
            return Math.max(dx, dz);
        }
        double cx() { return (x1 + x2 + 1) / 2.0; }
        double cz() { return (z1 + z2 + 1) / 2.0; }
        int height() { return y2 - y1 + 1; }
    }

    record Spawner(int x, int y, int z) {}

    /** A melt unit. {@code lavaFill}: there is no lava sea under it, so melted columns get lava at y60..62. */
    record ZoneDef(String id, String name, Box box, boolean lavaFill) {}

    enum DoorKind { RING, LOCKED, CUT, CORE }

    record DoorDef(String id, Box box, String zoneA, String zoneB, DoorKind kind) {}

    /** Team entrance: feet block position. */
    record Spawn(String id, String zone, int x, int y, int z) {}

    /** A 3x3x2 crate stack centred on (x, z), bottom layer at y. */
    record CapturePoint(String id, int x, int y, int z, String zone) {}

    /**
     * Zones in ownership order: a block belongs to the FIRST zone whose box contains it (ring rooms first, so the
     * R3/R5 boxes win over A_W where they overlap at x 0..6).
     */
    static final List<ZoneDef> ZONES = List.of(
            new ZoneDef("R0", "Control Room", Box.of(48, 65, 2162, 59, 70, 2173), false),
            new ZoneDef("R1", "Lab 1", Box.of(41, 65, 2177, 70, 82, 2206), false),
            new ZoneDef("R2", "Lab 2", Box.of(9, 64, 2177, 38, 88, 2206), false),
            new ZoneDef("R3", "Lab 3", Box.of(-31, 65, 2161, 6, 84, 2198), false),
            new ZoneDef("R4", "Lab 4", Box.of(-28, 65, 2129, -2, 82, 2148), false),
            new ZoneDef("R5", "Lab 5", Box.of(-31, 64, 2089, 6, 83, 2126), false),
            new ZoneDef("R6", "Lab 6", Box.of(9, 64, 2081, 46, 84, 2118), false),
            new ZoneDef("R7", "Lab 7", Box.of(49, 64, 2082, 94, 84, 2126), false),
            new ZoneDef("CORE", "Central Core", Box.of(15, 63, 2139, 30, 79, 2154), true),
            new ZoneDef("A_E", "Garden Atrium", Box.of(48, 63, 2128, 95, 79, 2175), true),
            new ZoneDef("A_W", "Main Atrium", Box.of(0, 63, 2121, 47, 79, 2175), true));

    /** Map draw order (atrium first, ring rooms on top). */
    static final List<String> DRAW_ORDER = List.of("A_E", "A_W", "CORE", "R0", "R1", "R2", "R3", "R4", "R5", "R6", "R7");

    /** Doors. RING: opened at release. LOCKED: inner-ring event. CUT: wall cut at the inner-ring event. CORE: core-doors event (laboratory). */
    static final List<DoorDef> DOORS = List.of(
            new DoorDef("D0", Box.of(54, 66, 2175, 57, 69, 2176), "R0", "R1", DoorKind.RING),
            new DoorDef("D1", Box.of(39, 66, 2190, 40, 69, 2193), "R1", "R2", DoorKind.RING),
            new DoorDef("D2", Box.of(7, 66, 2186, 8, 69, 2189), "R2", "R3", DoorKind.RING),
            new DoorDef("D3", Box.of(-18, 67, 2159, -15, 70, 2160), "R3", "R4", DoorKind.RING),
            new DoorDef("D4", Box.of(-18, 68, 2127, -15, 71, 2128), "R4", "R5", DoorKind.RING),
            new DoorDef("D5", Box.of(7, 68, 2102, 8, 71, 2105), "R5", "R6", DoorKind.RING),
            new DoorDef("D6", Box.of(47, 69, 2094, 48, 72, 2097), "R6", "R7", DoorKind.RING),
            new DoorDef("D7", Box.of(62, 75, 2127, 65, 78, 2128), "R7", "A_E", DoorKind.LOCKED),
            new DoorDef("N1", Box.of(63, 66, 2176, 66, 69, 2176), "R1", "A_E", DoorKind.CUT),
            new DoorDef("N2", Box.of(22, 66, 2176, 25, 69, 2176), "R2", "A_W", DoorKind.CUT),
            new DoorDef("N3", Box.of(7, 66, 2169, 8, 69, 2172), "R3", "A_W", DoorKind.CUT),
            new DoorDef("N4", Box.of(-1, 68, 2134, 0, 71, 2135), "R4", "A_W", DoorKind.CUT),
            new DoorDef("N6", Box.of(26, 69, 2118, 29, 72, 2120), "R6", "A_W", DoorKind.CUT),
            new DoorDef("N7", Box.of(79, 69, 2127, 84, 72, 2127), "R7", "A_E", DoorKind.CUT));

    /** Team entrances (PLAN 3.3 - T9/T10 are the corrected positions, not the ones in the layout image). */
    static final List<Spawn> SPAWNS = List.of(
            new Spawn("T1", "R1", 68, 66, 2197),
            new Spawn("T2", "R2", 14, 66, 2194),
            new Spawn("T3", "R3", -14, 66, 2193),
            new Spawn("T4", "R4", -19, 68, 2134),
            new Spawn("T5", "R5", -26, 66, 2096),
            new Spawn("T6", "R6", 27, 69, 2094),
            new Spawn("T7", "R7", 76, 66, 2104),
            new Spawn("T8", "R7", 54, 69, 2103),
            new Spawn("T9", "R3", -3, 66, 2171),
            new Spawn("T10", "R5", -1, 66, 2115));

    /** Spawn use order (spread out first). */
    static final List<String> SPAWN_ORDER = List.of("T1", "T5", "T7", "T3", "T6", "T2", "T4", "T8", "T9", "T10");

    static final List<CapturePoint> CAPTURE_POINTS = List.of(
            new CapturePoint("CP_N", 29, 64, 2127, "A_W"),
            new CapturePoint("CP_S", 32, 64, 2168, "A_W"),
            new CapturePoint("CP_W", 7, 64, 2144, "A_W"),
            new CapturePoint("CP_E", 72, 64, 2153, "A_E"));
    static final CapturePoint CORE_STACK = new CapturePoint("CORE", 22, 63, 2146, "CORE");

    /** The purple glass display case in the atrium (its panes are removed at the core-doors event). */
    static final Box CORE_CASE = Box.of(19, 63, 2143, 25, 71, 2149);
    /** Inside of the case, cleared at round setup (removes the pink sculpture). */
    static final Box CORE_INTERIOR = Box.of(20, 63, 2144, 24, 72, 2148);
    /** Light-blue inner shell around the core stack (removed at the core-crates event). */
    static final Box CORE_SHELL = Box.of(20, 63, 2144, 24, 65, 2148);

    /** Spectator overview point. */
    static final double OVERVIEW_X = 28.5, OVERVIEW_Y = 100, OVERVIEW_Z = 2150.5;
    static final float OVERVIEW_YAW = 0f, OVERVIEW_PITCH = 70f;

    /** Facility Map: canvas pixel (0,0) is world (MAP_ORIGIN_X, MAP_ORIGIN_Z), 1 px = 1 block. */
    static final int MAP_ORIGIN_X = -32, MAP_ORIGIN_Z = 2080;

    /** Monster spawner blocks per ring room R0..R7 (only used with mobs.enabled). */
    static final List<List<Spawner>> SPAWNERS = List.of(
            List.of(),
            List.of(sp(44, 66, 2203), sp(46, 66, 2182), sp(49, 72, 2202), sp(56, 66, 2203), sp(65, 66, 2194), sp(67, 69, 2205), sp(69, 72, 2197)),
            List.of(sp(12, 72, 2201), sp(15, 72, 2178), sp(17, 66, 2184), sp(26, 66, 2192), sp(28, 72, 2192), sp(30, 66, 2199), sp(32, 72, 2179), sp(35, 66, 2204)),
            List.of(sp(-25, 72, 2183), sp(-19, 66, 2169), sp(-19, 70, 2174), sp(-13, 73, 2194), sp(-10, 66, 2187), sp(-1, 73, 2176), sp(0, 66, 2170), sp(2, 73, 2189)),
            List.of(sp(-21, 75, 2135), sp(-17, 67, 2146), sp(-5, 73, 2146), sp(-29, 68, 2135), sp(-30, 72, 2144), sp(-26, 67, 2154), sp(-17, 73, 2152)),
            List.of(sp(-28, 68, 2123), sp(-25, 72, 2103), sp(-20, 66, 2101), sp(-18, 68, 2113), sp(-8, 66, 2100), sp(-2, 75, 2097),
                    sp(-1, 66, 2118), sp(1, 72, 2114), sp(3, 68, 2090), sp(4, 68, 2109)),
            List.of(sp(11, 73, 2095), sp(12, 75, 2114), sp(19, 68, 2117), sp(27, 77, 2082), sp(28, 80, 2118), sp(34, 71, 2096),
                    sp(34, 71, 2106), sp(41, 69, 2083), sp(41, 74, 2084), sp(42, 69, 2102), sp(42, 69, 2114), sp(43, 75, 2114)),
            List.of(sp(53, 69, 2085), sp(54, 71, 2123), sp(71, 66, 2104), sp(71, 70, 2084), sp(93, 70, 2094)));

    /** Monsters each ring room spawns (only used with mobs.enabled). */
    static final List<List<EntityType>> MOBS = List.of(
            List.of(),
            List.of(EntityType.ZOMBIE),
            List.of(EntityType.ZOMBIE),
            List.of(EntityType.SPIDER),
            List.of(EntityType.SPIDER, EntityType.SKELETON),
            List.of(EntityType.ZOMBIE, EntityType.BLAZE),
            List.of(EntityType.SKELETON, EntityType.VINDICATOR),
            List.of(EntityType.BLAZE, EntityType.SKELETON, EntityType.VINDICATOR));

    /** The arena box for spectators and late joiners. */
    static final Box ARENA = Box.of(-40, 50, 2070, 100, 110, 2215);

    static ZoneDef zoneDef(String id) {
        for (ZoneDef z : ZONES) if (z.id().equals(id)) return z;
        return null;
    }

    static Spawn spawn(String id) {
        for (Spawn s : SPAWNS) if (s.id().equals(id)) return s;
        return null;
    }

    /** Index of the zone owning a block (first box that contains it), or -1. */
    static int ownerIndex(int x, int y, int z) {
        for (int i = 0; i < ZONES.size(); i++) if (ZONES.get(i).box().contains(x, y, z)) return i;
        return -1;
    }

    static boolean inAnyDoor(int x, int y, int z) {
        for (DoorDef d : DOORS) if (d.box().contains(x, y, z)) return true;
        return false;
    }

    private static Spawner sp(int x, int y, int z) { return new Spawner(x, y, z); }
}
