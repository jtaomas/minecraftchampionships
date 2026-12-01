package com.mcm.games.bingo;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Slime;

import java.util.Collection;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Owner 2026-12-01: mob drops (leather, feathers, wool, string, bones, gunpowder, rotten flesh ...) were too hard to get.
 * Two parts:
 * <ul>
 *   <li>Higher natural mob caps and animal spawn rate for the bingo world ({@link #apply}).</li>
 *   <li>A top-up every few seconds: around each player with too few animals nearby, a farm animal is spawned on a lit grass
 *       block 20-40 blocks away; with too few hostiles nearby, a hostile is spawned in a dark cave spot at the
 *       same distance. Never in sight-range closer than 20 blocks, never inside water or the world border's outside.</li>
 * </ul>
 */
final class MobBoost {
    private static final EntityType[] ANIMALS = {EntityType.COW, EntityType.SHEEP, EntityType.PIG, EntityType.CHICKEN,
            EntityType.COW, EntityType.SHEEP, EntityType.CHICKEN, EntityType.RABBIT};
    private static final EntityType[] HOSTILES = {EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER, EntityType.CREEPER,
            EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER};

    private final Settings s;
    private int seconds;

    MobBoost(Settings s) { this.s = s; }

    static void apply(World w, Settings s) {
        if (!s.mobSpawning) return;
        w.setSpawnLimit(org.bukkit.entity.SpawnCategory.MONSTER, s.monsterCap);
        w.setSpawnLimit(org.bukkit.entity.SpawnCategory.ANIMAL, s.animalCap);
        w.setTicksPerSpawns(org.bukkit.entity.SpawnCategory.ANIMAL, s.animalSpawnTicks);
        w.setTicksPerSpawns(org.bukkit.entity.SpawnCategory.MONSTER, 1);
    }

    /** Called once per second while a game is playing. */
    void second(World w, Collection<? extends Player> players) {
        if (!s.mobSpawning || !s.topUp || w == null) return;
        if (++seconds % Math.max(1, s.topUpSeconds) != 0) return;
        for (Player p : players) {
            if (p == null || !p.isOnline() || !w.equals(p.getWorld()) || p.isDead()) continue;
            int animals = 0, hostiles = 0;
            for (Entity e : p.getNearbyEntities(48, 32, 48)) {
                if (e instanceof Animals) animals++;
                else if (e instanceof Monster || e instanceof Slime) hostiles++;
            }
            for (int i = 0; i < 2 && animals < s.animalsNearPlayer; i++) if (spawnAnimal(w, p)) animals++;
            for (int i = 0; i < 2 && hostiles < s.hostilesNearPlayer; i++) if (spawnHostile(w, p)) hostiles++;
        }
    }

    private boolean spawnAnimal(World w, Player p) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int tries = 0; tries < 6; tries++) {
            Location at = around(p.getLocation(), r);
            if (!w.getWorldBorder().isInside(at) || !w.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) continue;
            Block ground = w.getHighestBlockAt(at);
            if (ground.getType() != Material.GRASS_BLOCK) continue;
            Block feet = ground.getRelative(0, 1, 0);
            if (!feet.isEmpty() || !feet.getRelative(0, 1, 0).isEmpty() || feet.getLightLevel() < 9) continue;
            Location spawn = feet.getLocation().add(0.5, 0, 0.5);
            if (tooClose(w, spawn)) continue;
            w.spawnEntity(spawn, ANIMALS[r.nextInt(ANIMALS.length)]);
            return true;
        }
        return false;
    }

    private boolean spawnHostile(World w, Player p) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int py = p.getLocation().getBlockY();
        for (int tries = 0; tries < 8; tries++) {
            Location at = around(p.getLocation(), r);
            if (!w.getWorldBorder().isInside(at) || !w.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) continue;
            int x = at.getBlockX(), z = at.getBlockZ();
            int top = Math.min(w.getMaxHeight() - 3, py + 16), bottom = Math.max(w.getMinHeight() + 1, py - 16);
            for (int y = top; y >= bottom; y--) {
                Block feet = w.getBlockAt(x, y, z), below = feet.getRelative(0, -1, 0), head = feet.getRelative(0, 1, 0);
                if (!feet.isEmpty() || !head.isEmpty() || !below.getType().isSolid() || below.getType() == Material.BEDROCK) continue;
                if (feet.getLightLevel() > 0) break; // any sky or block light: not a cave spot (the surface at night is left to natural spawning)
                Location spawn = feet.getLocation().add(0.5, 0, 0.5);
                if (tooClose(w, spawn)) break;
                w.spawnEntity(spawn, HOSTILES[r.nextInt(HOSTILES.length)]);
                return true;
            }
        }
        return false;
    }

    private static Location around(Location c, ThreadLocalRandom r) {
        double a = r.nextDouble(Math.PI * 2), d = 20 + r.nextDouble(20);
        return new Location(c.getWorld(), c.getX() + Math.cos(a) * d, c.getY(), c.getZ() + Math.sin(a) * d);
    }

    /** No spawn within 20 blocks of any player (so mobs never pop into view right next to someone). */
    private static boolean tooClose(World w, Location l) {
        for (Player o : w.getPlayers()) if (o.getLocation().distanceSquared(l) < 400) return true;
        return false;
    }
}
