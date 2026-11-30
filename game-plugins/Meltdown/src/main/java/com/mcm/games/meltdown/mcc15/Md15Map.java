package com.mcm.games.meltdown.mcc15;

import org.bukkit.entity.EntityType;

import java.util.List;

/**
 * Fixed layout of the converted "MCC x Minecraft 15th Anniversary Party" Meltdown facility (world mcc15_meltdown,
 * Bedrock coordinates kept 1:1 by the conversion).
 *
 * <p>Sources: the door rectangles, spawner blocks ({@code noxcrew.ft:melt_spawner}) and start room were read from
 * the downloaded world itself. The room volumes and the mob roster per room follow the community recreation
 * MCCxMinecraftReborn (Howie114514, GPL-3.0, scripts/data/meltdown.ts); only the map facts were taken, no code.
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
        double cx() { return (x1 + x2 + 1) / 2.0; }
        double cz() { return (z1 + z2 + 1) / 2.0; }
    }

    record Spawner(int x, int y, int z) {}

    /** Where everybody starts (inside room 0). */
    static final double START_X = 56.0, START_Y = 66.0, START_Z = 2169.5;
    static final float START_YAW = 0f; // facing south, towards door 0

    /** The 8 rooms: room 0 is the start room, room 7 the last one. Each volume melts away when its room melts down. */
    static final List<Box> ROOMS = List.of(
            Box.of(48, 65, 2162, 59, 70, 2173),
            Box.of(41, 65, 2177, 70, 82, 2206),
            Box.of(9, 64, 2177, 38, 88, 2206),
            Box.of(-31, 65, 2161, 6, 84, 2198),
            Box.of(-28, 65, 2129, -2, 82, 2148),
            Box.of(-31, 64, 2089, 6, 83, 2126),
            Box.of(9, 64, 2081, 46, 84, 2118),
            Box.of(49, 64, 2082, 94, 84, 2126));

    /** Exit door of room i (two 4x4 layers of iron blocks in the world). Walking through door i (when open) enters room i+1; door 7 is the facility exit. */
    static final List<Box> DOORS = List.of(
            Box.of(54, 66, 2175, 57, 69, 2176),
            Box.of(39, 66, 2190, 40, 69, 2193),
            Box.of(7, 66, 2186, 8, 69, 2189),
            Box.of(-18, 67, 2159, -15, 70, 2160),
            Box.of(-18, 68, 2127, -15, 71, 2128),
            Box.of(7, 68, 2102, 8, 71, 2105),
            Box.of(47, 69, 2094, 48, 72, 2097),
            Box.of(62, 75, 2127, 65, 78, 2128));

    /** Monster spawner blocks of each room (room 0 has none). */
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

    /** Monsters each room spawns (picked at random per spawn), getting tougher further in. */
    static final List<List<EntityType>> MOBS = List.of(
            List.of(),
            List.of(EntityType.ZOMBIE),
            List.of(EntityType.ZOMBIE),
            List.of(EntityType.SPIDER),
            List.of(EntityType.SPIDER, EntityType.SKELETON),
            List.of(EntityType.ZOMBIE, EntityType.BLAZE),
            List.of(EntityType.SKELETON, EntityType.VINDICATOR),
            List.of(EntityType.BLAZE, EntityType.SKELETON, EntityType.VINDICATOR));

    static final int ROOM_COUNT = 8;
    /** Rooms that count as "Meltdowns escaped" (the 7 doors after the start room). */
    static final int ESCAPABLE = 7;
    /** The arena box for spectators and late joiners. */
    static final Box ARENA = Box.of(-40, 50, 2070, 100, 110, 2215);

    private static Spawner sp(int x, int y, int z) { return new Spawner(x, y, z); }
}
