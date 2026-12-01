package com.mcm.games.gridrunners;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityDropItemEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Events for {@link MrGame}; everything is limited to the replica world. */
final class MrListener implements Listener {
    private final MrGame g;

    MrListener(MrGame g) { this.g = g; }

    private boolean here(World w) { return w != null && w == g.world; }

    private boolean live(World w) { return g.isLive() && here(w); }

    private boolean player(Entity e) { return e instanceof Player p && g.isParticipant(p) && live(p.getWorld()); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!player(p)) return;
        if (e.getAction() == Action.PHYSICAL) { e.setCancelled(true); return; }
        Block b = e.getClickedBlock();
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && b != null) {
            e.setUseInteractedBlock(Event.Result.DENY);
            if (e.getHand() == EquipmentSlot.HAND && g.isRunning()) g.clickBlock(p, b);   // buttons, chest, lock: all handled in code
            if (b.getType() == Material.CHEST || b.getType() == Material.HOPPER) e.setCancelled(true);
        } else if (e.getAction() == Action.LEFT_CLICK_BLOCK && b != null && e.getHand() == EquipmentSlot.HAND && g.isRunning()) {
            g.leftClickBlock(p, b);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        if (!player(p)) return;
        e.setCancelled(true);
    }

    @EventHandler
    public void onBucketFill(PlayerBucketFillEvent e) { if (player(e.getPlayer())) e.setCancelled(true); }

    @EventHandler
    public void onBucketEmpty(PlayerBucketEmptyEvent e) { if (player(e.getPlayer())) e.setCancelled(true); }

    @EventHandler
    public void onConsume(PlayerItemConsumeEvent e) { if (player(e.getPlayer())) e.setCancelled(true); }

    @EventHandler
    public void onLaunch(ProjectileLaunchEvent e) {
        if (!live(e.getEntity().getWorld())) return;
        if (e.getEntity() instanceof AbstractArrow a && a.getShooter() instanceof Player sp && g.isParticipant(sp)) {
            a.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
            a.setPersistent(false);
            g.arrowLaunched(sp, a);
            Bukkit.getScheduler().runTaskLater(g.plugin, () -> { if (a.isValid()) a.remove(); }, 100L);
        }
    }

    @EventHandler
    public void onHit(ProjectileHitEvent e) {
        Projectile pr = e.getEntity();
        if (pr instanceof AbstractArrow && here(pr.getWorld())) {
            if (e.getHitBlock() != null && pr.getShooter() instanceof Player sp && g.isParticipant(sp)) g.arrowHit(sp, e.getHitBlock(), pr);
            if (e.getHitEntity() == null) pr.remove();
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamage(EntityDamageEvent e) {
        if (!live(e.getEntity().getWorld())) return;
        if (e.getEntity() instanceof Interaction) { e.setCancelled(true); return; }
        if (!(e.getEntity() instanceof Player p) || !g.isParticipant(p)) return;
        if (e instanceof EntityDamageByEntityEvent ed) {
            Entity src = ed.getDamager();
            if (src instanceof Projectile pr && pr.getShooter() instanceof Entity sh) src = sh;
            if (src instanceof Player) { e.setCancelled(true); return; }
            // Temple of BOOM!: creepers hurt; Ravager's Temple (owner 2026-12-01): its mobs hurt too. A death only costs time.
            MrLane l = g.laneOfPlayer(p.getUniqueId());
            int kind = l == null || l.finished ? -1 : g.kindOfLane(l);
            boolean hurts = (kind == MrCourse.R_BOOM && src instanceof Creeper)
                    || (kind == MrCourse.R_RAVAGER && src instanceof org.bukkit.entity.Monster || kind == MrCourse.R_RAVAGER && src instanceof org.bukkit.entity.Ravager);
            if (hurts) {
                if (p.getHealth() - e.getFinalDamage() <= 0.5) { e.setCancelled(true); g.died(p, l, kind); }
                return;
            }
        }
        e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        if (!live(e.getEntity().getWorld())) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
    }

    @EventHandler
    public void onExplode(EntityExplodeEvent e) {
        if (!here(e.getEntity().getWorld())) return;
        e.blockList().clear();
        if (e.getEntity() instanceof Creeper c && g.isLive()) g.creeperExploded(c);
    }

    @EventHandler
    public void onSpawn(CreatureSpawnEvent e) {
        if (!here(e.getLocation().getWorld())) return;
        CreatureSpawnEvent.SpawnReason r = e.getSpawnReason();
        if (r != CreatureSpawnEvent.SpawnReason.CUSTOM && r != CreatureSpawnEvent.SpawnReason.DEFAULT
                && r != CreatureSpawnEvent.SpawnReason.COMMAND) e.setCancelled(true);
    }

    @EventHandler
    public void onCombust(EntityCombustEvent e) {
        if (live(e.getEntity().getWorld()) && !(e.getEntity() instanceof Player)) e.setCancelled(true);
    }

    @EventHandler
    public void onEntityDrop(EntityDropItemEvent e) {
        if (here(e.getEntity().getWorld()) && !(e.getEntity() instanceof Player)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent e) {
        if (!player(e.getPlayer())) return;
        e.setCancelled(true);   // nothing really breaks; Search the House props are taken in code
        if (g.isRunning()) g.breakBlock(e.getPlayer(), e.getBlock());
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) { if (player(e.getPlayer())) e.setCancelled(true); }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) { if (player(e.getPlayer())) e.setCancelled(true); }

    @EventHandler
    public void onFood(FoodLevelChangeEvent e) {
        if (player(e.getEntity())) { e.setCancelled(true); e.getEntity().setFoodLevel(20); }
    }

    @EventHandler
    public void onChangeBlock(EntityChangeBlockEvent e) {
        if (here(e.getBlock().getWorld()) && !(e.getEntity() instanceof Player)) e.setCancelled(true);
    }

    @EventHandler public void onDecay(LeavesDecayEvent e) { if (here(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler public void onFade(BlockFadeEvent e) { if (here(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler public void onSpread(BlockSpreadEvent e) { if (here(e.getBlock().getWorld())) e.setCancelled(true); }
    @EventHandler public void onForm(BlockFormEvent e) { if (here(e.getBlock().getWorld())) e.setCancelled(true); }
}
