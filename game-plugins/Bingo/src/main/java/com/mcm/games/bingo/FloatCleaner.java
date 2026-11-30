package com.mcm.games.bingo;

import org.bukkit.Material;
import org.bukkit.generator.BlockPopulator;
import org.bukkit.generator.LimitedRegion;
import org.bukkit.generator.WorldInfo;

import java.util.EnumSet;
import java.util.Random;
import java.util.Set;

/**
 * Safety net for the bingo_caves datapack: bigger caves leave a few single stray blocks of rock with air on all six
 * sides, and the vanilla ore pass sometimes turns one of those into an ore ("floating ore"). After decoration this
 * removes every such isolated natural block (rock, ore, dirt, gravel) by turning it into air. It only ever deletes a
 * block that is already surrounded by air, so it cannot change anything that is connected to the terrain, and it never
 * touches ore that is attached to rock (ore amounts and placement are vanilla).
 */
final class FloatCleaner extends BlockPopulator {
    private static final Set<Material> NATURAL = EnumSet.noneOf(Material.class);
    static {
        for (Material m : Material.values()) {
            if (m.isLegacy()) continue;
            String n = m.name();
            if (n.endsWith("_ORE") || n.equals("STONE") || n.equals("DEEPSLATE") || n.equals("TUFF") || n.equals("ANDESITE")
                    || n.equals("DIORITE") || n.equals("GRANITE") || n.equals("DIRT") || n.equals("GRAVEL")
                    || n.equals("CALCITE") || n.equals("SMOOTH_BASALT") || n.equals("COPPER_ORE")) NATURAL.add(m);
        }
    }

    private static boolean air(LimitedRegion r, int x, int y, int z) {
        if (!r.isInRegion(x, y, z)) return false;     // unknown = not air: keep the block
        Material m = r.getType(x, y, z);
        return m == Material.AIR || m == Material.CAVE_AIR;
    }

    @Override
    public void populate(WorldInfo info, Random random, int chunkX, int chunkZ, LimitedRegion region) {
        int bx = chunkX << 4, bz = chunkZ << 4;
        int minY = Math.max(info.getMinHeight(), -64), maxY = 128;
        for (int x = bx; x < bx + 16; x++) {
            for (int z = bz; z < bz + 16; z++) {
                for (int y = minY; y < maxY; y++) {
                    if (!air(region, x, y + 1, z)) continue;           // cheap early exit: almost every block fails here
                    Material m = region.getType(x, y, z);
                    if (!NATURAL.contains(m)) continue;
                    if (air(region, x, y - 1, z) && air(region, x + 1, y, z) && air(region, x - 1, y, z)
                            && air(region, x, y, z + 1) && air(region, x, y, z - 1)) {
                        region.setType(x, y, z, Material.AIR);
                    }
                }
            }
        }
    }
}
