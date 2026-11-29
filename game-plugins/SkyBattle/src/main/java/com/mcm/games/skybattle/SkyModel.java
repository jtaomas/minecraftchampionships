package com.mcm.games.skybattle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java result of the Sky Battle map generator (no Bukkit types): the contract between the generator
 * ({@code com.mcm.games.skybattle.map.SkyBattleMap}) and the game runtime / offline preview tools.
 *
 * <p>Local block coordinates: the mid island centre is x = 0, z = 0 (the point the border closes on); y = 0 is the
 * map reference height (the runtime adds {@code map.base-y}). Team i's spawn island sits at angle
 * {@code i * 360 / teams} degrees from +Z towards -X, always at {@link #spawnRadius} blocks from the centre.
 */
public final class SkyModel {

    /** Island themes (also the loot-table family). */
    public enum Theme { SPAWN, MID, CAVE, DUNGEON, TREASURE, SACRIFICE, ENCHANTING, MAGIC, RUBBLE }

    public record Spawn(int team, double x, double y, double z, float yaw) {}

    /** A chest to fill from loot table {@code table}. {@code area} groups chests for dealing (e.g. "mid"). */
    public record Chest(int x, int y, int z, String table, String area) {}

    /** The log trader on a spawn island (feet position). */
    public record Villager(int team, double x, double y, double z, float yaw) {}

    /** A sacrifice shrine's soul campfire. */
    public record Shrine(int x, int y, int z, String islandId) {}

    /** A dungeon: trigger area, mob spawn points, roster id and the reward chest (locked until cleared). */
    public record Dungeon(String islandId, int cx, int cy, int cz, int triggerRadius, List<int[]> mobSpots,
                          String roster, int chestX, int chestY, int chestZ, String rewardTable) {}

    /** A block the runtime recolours in team {@code team}'s colour; {@code suffix} e.g. "_concrete". */
    public record TeamMarker(int x, int y, int z, int team, String suffix) {}

    /** One placed island, for info, previews and the review page. */
    public record Island(String id, Theme theme, String variant, int x, int y, int z, int radius) {}

    public interface Visitor { void block(int x, int y, int z, String data); }

    /** Sparse block store keyed by packed coordinates. */
    public static final class Blocks {
        private final Map<Long, String> map = new HashMap<>();
        private final Map<String, String> intern = new HashMap<>();

        static long key(int x, int y, int z) {
            return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
        }

        public void set(int x, int y, int z, String b) {
            long k = key(x, y, z);
            if (b == null || b.isEmpty() || b.equals("air") || b.equals("minecraft:air")) { map.remove(k); return; }
            String f = b.indexOf(':') < 0 ? "minecraft:" + b : b;
            map.put(k, intern.computeIfAbsent(f, s -> s));
        }

        public String get(int x, int y, int z) { return map.get(key(x, y, z)); }

        public void forEach(Visitor v) {
            for (Map.Entry<Long, String> e : map.entrySet()) {
                long k = e.getKey();
                v.block((int) (k >> 38) << 6 >> 6, (int) (k & 0xFFF) << 20 >> 20,
                        (int) ((k >> 12) & 0x3FFFFFF) << 6 >> 6, e.getValue());
            }
        }

        public int size() { return map.size(); }
    }

    public final int teams;
    public final long seed;
    public final Blocks blocks = new Blocks();
    public final List<Spawn> spawns = new ArrayList<>();
    public final List<Chest> chests = new ArrayList<>();
    public final List<Villager> villagers = new ArrayList<>();
    public final List<Shrine> shrines = new ArrayList<>();
    public final List<Dungeon> dungeons = new ArrayList<>();
    public final List<TeamMarker> teamMarkers = new ArrayList<>();
    public final List<Island> islands = new ArrayList<>();
    /** Fixed distance from the centre to every spawn island centre (same every game). */
    public int spawnRadius;
    /** Radius of the mid island (the final border target). */
    public int midRadius;
    /** Horizontal radius containing every block. */
    public int mapRadius;
    public int minY, maxY;
    /** Generator notes (gap report etc.). */
    public final Map<String, String> notes = new LinkedHashMap<>();

    public SkyModel(int teams, long seed) {
        this.teams = teams;
        this.seed = seed;
    }

    public List<Spawn> spawnsFor(int team) {
        List<Spawn> out = new ArrayList<>();
        for (Spawn s : spawns) if (s.team() == team) out.add(s);
        return out;
    }
}
