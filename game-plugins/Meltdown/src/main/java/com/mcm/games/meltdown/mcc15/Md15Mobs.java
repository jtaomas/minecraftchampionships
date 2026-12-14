package com.mcm.games.meltdown.mcc15;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Blaze;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The old 15th-anniversary PvE monsters, kept behind {@code mcc15.mobs.enabled} (default off; not part of MCC
 * Meltdown). Ring rooms that are not melting spawn monsters; the bow freezes them and a punch shatters a frozen one.
 */
final class Md15Mobs {
    static final String MOB_TAG = "md15_mob";

    private static final class Frozen {
        final BlockDisplay ice;
        int thawAt;
        Frozen(BlockDisplay ice, int thawAt) { this.ice = ice; this.thawAt = thawAt; }
    }

    private final Md15Game g;
    private final Map<UUID, Frozen> frozen = new HashMap<>();
    final Map<UUID, Integer> shattered = new HashMap<>();

    Md15Mobs(Md15Game g) { this.g = g; }

    static boolean isOurMob(Entity e) { return e != null && e.getScoreboardTags().contains(MOB_TAG); }

    boolean isFrozen(Entity e) { return e != null && frozen.containsKey(e.getUniqueId()); }

    void resetRound() {
        for (Frozen f : frozen.values()) if (f.ice != null) f.ice.remove();
        frozen.clear();
    }

    /** Each second while the round runs. */
    void second(int clock) {
        if (!g.mobsEnabled || g.world == null || g.layout.spawners.isEmpty()) return;
        if (clock > 0 && clock % g.spawnInterval == 0) {
            for (int i = 1; i < g.layout.spawners.size() && i < g.meltdown.zones.size(); i++) {
                Md15Zone z = g.meltdown.zones.get(i);
                if (z.stage.ordinal() >= Md15Zone.Stage.MELTING.ordinal()) continue;
                spawnWave(i);
            }
        }
        for (Entity e : new ArrayList<>(g.world.getEntities())) {
            if (!isOurMob(e)) continue;
            if (e.getLocation().getY() < 60 || e.getLocation().getBlock().getType() == Material.LAVA) { remove(e); continue; }
            Frozen f = frozen.get(e.getUniqueId());
            if (f != null) {
                if (clock >= f.thawAt) thaw(e);
                else e.setFreezeTicks(Math.max(e.getFreezeTicks(), 140));
            } else if (e instanceof Blaze bz) {
                for (Entity n : bz.getNearbyEntities(1.5, 1.5, 1.5)) if (isOurMob(n) && frozen.containsKey(n.getUniqueId())) thaw(n);
            }
        }
    }

    private void spawnWave(int room) {
        List<EntityType> types = room < g.layout.mobs.size() ? g.layout.mobs.get(room) : List.of();
        if (types.isEmpty()) return;
        int have = 0;
        for (Entity e : g.world.getEntities()) if (roomOf(e) == room) have++;
        for (Md15Map.Spawner s : g.layout.spawners.get(room)) {
            if (have >= g.maxMobsPerRoom) break;
            Location at = spawnSpot(s);
            if (at == null) continue;
            EntityType t = types.get(g.rng().nextInt(types.size()));
            Entity e = g.world.spawnEntity(at, t, CreatureSpawnEvent.SpawnReason.CUSTOM, en -> prepare(en, room));
            if (e != null) have++;
        }
    }

    private void prepare(Entity en, int room) {
        en.addScoreboardTag(MOB_TAG);
        en.getPersistentDataContainer().set(g.roomKey, PersistentDataType.INTEGER, room);
        if (en instanceof Mob m) {
            m.setRemoveWhenFarAway(false);
            m.setCanPickupItems(false);
            AttributeInstance dmg = m.getAttribute(Attribute.GENERIC_ATTACK_DAMAGE);
            if (dmg != null) dmg.setBaseValue(g.mobDamage);
            if (m.getEquipment() != null) for (EquipmentSlot sl : EquipmentSlot.values()) m.getEquipment().setDropChance(sl, 0f);
        }
        if (en instanceof Zombie z) z.setAdult();
    }

    private Location spawnSpot(Md15Map.Spawner s) {
        int[][] off = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};
        for (int[] o : off) {
            int x = s.x() + o[0], z = s.z() + o[1];
            for (int dy = 0; dy >= -1; dy--) {
                int y = s.y() + dy;
                if (passable(x, y, z) && passable(x, y + 1, z) && g.world.getBlockAt(x, y - 1, z).getType().isSolid())
                    return new Location(g.world, x + 0.5, y, z + 0.5, g.rng().nextFloat() * 360f, 0f);
            }
        }
        return null;
    }

    private boolean passable(int x, int y, int z) {
        Block b = g.world.getBlockAt(x, y, z);
        return b.isPassable() && b.getType() != Material.LAVA;
    }

    private int roomOf(Entity e) {
        if (!isOurMob(e)) return -1;
        Integer r = e.getPersistentDataContainer().get(g.roomKey, PersistentDataType.INTEGER);
        return r == null ? -1 : r;
    }

    void freeze(Entity e) {
        Frozen f = frozen.get(e.getUniqueId());
        if (f != null) { f.thawAt = g.roundClock + g.mobFreezeSeconds; return; }
        if (!(e instanceof LivingEntity le)) return;
        if (le instanceof Mob m) { m.setTarget(null); m.setAI(false); }
        float w = (float) Math.max(0.7, e.getWidth() + 0.2), h = (float) (e.getHeight() + 0.1);
        Location l = e.getLocation().clone();
        l.setYaw(0f);
        l.setPitch(0f);
        BlockDisplay ice = g.world.spawn(l, BlockDisplay.class, d -> {
            d.setBlock(Material.ICE.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(-w / 2, 0, -w / 2), new AxisAngle4f(), new Vector3f(w, h, w), new AxisAngle4f()));
            d.setPersistent(false);
            d.addScoreboardTag(Md15Combat.FX_TAG);
        });
        frozen.put(e.getUniqueId(), new Frozen(ice, g.roundClock + g.mobFreezeSeconds));
        g.world.playSound(e.getLocation(), Sound.BLOCK_GLASS_PLACE, 1f, 1.4f);
    }

    private void thaw(Entity e) {
        Frozen f = frozen.remove(e.getUniqueId());
        if (f != null && f.ice != null) f.ice.remove();
        if (e instanceof Mob m) m.setAI(true);
        if (e instanceof LivingEntity le) le.setFreezeTicks(0);
    }

    private void remove(Entity e) {
        Frozen f = frozen.remove(e.getUniqueId());
        if (f != null && f.ice != null) f.ice.remove();
        e.remove();
    }

    void shatter(Player p, Entity e) {
        Location l = e.getLocation().add(0, e.getHeight() / 2, 0);
        remove(e);
        g.world.spawnParticle(Particle.BLOCK, l, 40, 0.3, 0.5, 0.3, Material.ICE.createBlockData());
        g.world.playSound(l, Sound.BLOCK_GLASS_BREAK, 1f, 1.2f);
        shattered.merge(p.getUniqueId(), 1, Integer::sum);
        if (g.coinsShatter > 0) g.ctx.addCoins(p.getUniqueId(), g.shatterCoins(), "Shattered a frozen " + e.getType().name().toLowerCase().replace('_', ' '));
    }
}
