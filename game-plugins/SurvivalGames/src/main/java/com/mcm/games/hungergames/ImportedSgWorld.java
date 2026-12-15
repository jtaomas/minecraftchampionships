package com.mcm.games.hungergames;

import org.bukkit.Location;
import org.bukkit.World;

import java.nio.file.Path;
import java.util.List;

/**
 * Immutable descriptor for a real-world Survival Games map loaded from plugins/McmSurvivalGames/worlds/<id>/map.yml.
 */
public record ImportedSgWorld(
        String id,
        String displayName,
        int centerX,
        int centerY,
        int centerZ,
        int radius,
        boolean boatRecommended,
        int minY,
        int maxY,
        Path templateDir,
        List<PadSpec> pads,
        List<ChestSpec> chests,
        List<int[]> crateSites,
        List<CartSpec> carts,
        List<int[]> borderSchedule,
        List<BlockSpec> anvils,
        List<BlockSpec> enchantingTables,
        List<BlockSpec> craftingTables,   // owner 2026-12-15: map.yml crafting_tables
        int extraSeconds    // owner 2026-12-14: map.yml extra_seconds, a big map plays this much longer (border + Last Stand + timer)
) {
    /** A block the plugin adds to the round's world copy at round start (map.yml {@code anvils:} / {@code enchanting_tables:}). */
    public record BlockSpec(int x, int y, int z, String facing) {}

    /**
     * A fixed team pad built into the map: centre block (cx, y, cz) is the top surface; half 2 = 5x5. {@code blocks}
     * false (map.yml {@code spawn_mode: drop}) = only a spawn spot, the map's floor is not recoloured to team concrete.
     */
    public record PadSpec(int cx, int y, int cz, int half, float yaw, boolean blocks) {}

    /** A station minecart (map.yml {@code carts:}): rail cell (x, y, z) and the push direction when someone sits in it. */
    public record CartSpec(int x, int y, int z, double pushX, double pushZ) {}

    /** A chest of the map plan with its loot tier. */
    public record ChestSpec(int x, int y, int z, LootTable.Tier tier) {}

    public Location centerLocation(World world) {
        return new Location(world, centerX + 0.5, centerY, centerZ + 0.5);
    }
}
