package com.mcm.games.meltdown.mcc15;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Block undo log of the run world. Every block the game changes goes through here, so the facility can be put back
 * exactly as it was between rounds (PLAN 5.2). The template world on disk is never touched: this only edits the
 * loaded run copy.
 */
final class Md15Journal {
    private final LinkedHashMap<Long, BlockState> original = new LinkedHashMap<>();

    void set(Block b, BlockData d) { remember(b); b.setBlockData(d, false); }

    void set(Block b, Material m) { remember(b); b.setType(m, false); }

    private void remember(Block b) {
        original.computeIfAbsent(key(b.getX(), b.getY(), b.getZ()), k -> b.getState());   // BlockState keeps tile data
    }

    boolean changed(int x, int y, int z) { return original.containsKey(key(x, y, z)); }

    /** Puts one block back to its original state and forgets it (cages, glass shells). */
    void restore(World w, int x, int y, int z) {
        BlockState s = original.remove(key(x, y, z));
        if (s != null) s.update(true, false);
    }

    /** Restores up to {@code max} blocks, newest first; returns true when the journal is empty. */
    boolean restoreSome(int max) {
        int n = 0;
        while (n < max && !original.isEmpty()) {
            Map.Entry<Long, BlockState> e = original.pollLastEntry();
            e.getValue().update(true, false);
            n++;
        }
        return original.isEmpty();
    }

    int size() { return original.size(); }

    void clear() { original.clear(); }

    static long key(int x, int y, int z) {
        return ((long) x & 0x3FFFFFF) << 38 | ((long) z & 0x3FFFFFF) << 12 | (y & 0xFFF);
    }
}
