package com.mcm.games.skybattle.map;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * An island template in its own frame: centred on x = z = 0, walking surface at y = 0, front (towards the mid
 * island) = -z (north). The map places it with a translation and a quarter turn, so blocks stay exact.
 */
public final class Tpl {
    public final String name;
    public final Map<Long, String> blocks = new HashMap<>();
    /** local x, y, z + loot table */
    public final List<Object[]> chests = new ArrayList<>();
    public final List<int[]> spawns = new ArrayList<>();
    public final List<int[]> villagers = new ArrayList<>();
    public final List<int[]> shrines = new ArrayList<>();
    public final List<int[]> mobSpots = new ArrayList<>();
    public final List<Object[]> markers = new ArrayList<>();     // x, y, z, suffix
    /** Dungeon reward chest (index into chests), -1 = none. */
    public int rewardChest = -1;
    public String roster;
    /** Horizontal footprint radius (for spacing). */
    public int radius;

    public Tpl(String name) { this.name = name; }

    static long key(int x, int y, int z) {
        return ((long) (x & 0xFFFFF) << 40) | ((long) (z & 0xFFFFF) << 20) | (y & 0xFFFFF);
    }

    public static long key2(int x, int y, int z) { return key(x, y, z); }

    public static int kx(long k) { return (int) (k >> 40) << 12 >> 12; }
    public static int kz(long k) { return (int) ((k >> 20) & 0xFFFFF) << 12 >> 12; }
    public static int ky(long k) { return (int) (k & 0xFFFFF) << 12 >> 12; }

    public void set(int x, int y, int z, String b) {
        if (Bs.isAir(b)) blocks.remove(key(x, y, z));
        else blocks.put(key(x, y, z), Bs.full(b));
    }

    public String get(int x, int y, int z) { return blocks.get(key(x, y, z)); }

    public boolean has(int x, int y, int z) { return blocks.containsKey(key(x, y, z)); }

    /** Set only where empty. */
    void fill(int x, int y, int z, String b) { if (!has(x, y, z)) set(x, y, z, b); }

    void chest(int x, int y, int z, String facing, String table) {
        set(x, y, z, "chest[facing=" + facing + ",type=single,waterlogged=false]");
        chests.add(new Object[]{x, y, z, table});
    }

    void marker(int x, int y, int z, String suffix) {
        set(x, y, z, "white" + suffix);
        markers.add(new Object[]{x, y, z, suffix});
    }

    /** Highest block y in a column, or Integer.MIN_VALUE. */
    int top(int x, int z) {
        int best = Integer.MIN_VALUE;
        for (long k : blocks.keySet()) if (kx(k) == x && kz(k) == z) best = Math.max(best, ky(k));
        return best;
    }

    int minY() { int m = Integer.MAX_VALUE; for (long k : blocks.keySet()) m = Math.min(m, ky(k)); return m; }
    int maxY() { int m = Integer.MIN_VALUE; for (long k : blocks.keySet()) m = Math.max(m, ky(k)); return m; }
}
