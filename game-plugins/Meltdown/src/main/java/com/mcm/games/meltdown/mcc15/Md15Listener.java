package com.mcm.games.meltdown.mcc15;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.*;
import org.bukkit.projectiles.ProjectileSource;

import java.util.UUID;

/** Rules of the MCC15 Meltdown run world. Everything is gated on the run world, so the classic Meltdown is untouched. */
public final class Md15Listener implements Listener {
    private final Md15Game game;

    public Md15Listener(Md15Game game) { this.game = game; }

    private boolean ours(Entity e) { return e != null && game.active() && game.inWorld(e); }
    private boolean oursBlock(Block b) { return game.active() && game.world != null && b.getWorld() == game.world; }

    // ------------------------------------------------------------------ world protection

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent e) { if (oursBlock(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(BlockPlaceEvent e) { if (oursBlock(e.getBlock())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) { if (oursBlock(e.getBlock())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) { if (oursBlock(e.getBlock())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) { if (oursBlock(e.getBlock())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) { if (oursBlock(e.getBlock())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onForm(BlockFormEvent e) { if (oursBlock(e.getBlock())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onFade(BlockFadeEvent e) { if (oursBlock(e.getBlock())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onPhysics(BlockPhysicsEvent e) {
        // keeps lit warning lamps lit and lava/banners/signs in place while the rooms melt around them
        if (oursBlock(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) { if (ours(e.getEntity())) e.blockList().clear(); }

    @EventHandler(ignoreCancelled = true)
    public void onHanging(HangingBreakEvent e) { if (ours(e.getEntity())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onChangeBlock(EntityChangeBlockEvent e) { if (oursBlock(e.getBlock())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!ours(e.getEntity())) return;
        if (e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSpawner(SpawnerSpawnEvent e) { if (ours(e.getEntity())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onCombust(EntityCombustEvent e) {
        if (ours(e.getEntity()) && Md15Game.isOurMob(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent e) {
        if (!ours(e.getEntity()) || e.getEntity() instanceof Player) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetEvent e) {
        if (!ours(e.getEntity()) || !Md15Game.isOurMob(e.getEntity())) return;
        if (e.getTarget() == null) return;
        if (game.isFrozenMob(e.getEntity()) || !(e.getTarget() instanceof Player p) || !game.isAlive(p.getUniqueId())) e.setCancelled(true);
    }

    // ------------------------------------------------------------------ combat

    @EventHandler(priority = EventPriority.HIGH)
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p) || !ours(p)) return;
        if (!game.running() || !game.isAlive(p.getUniqueId())) { e.setCancelled(true); return; }
        if (e.getProjectile() instanceof AbstractArrow a) a.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onProjectileHit(ProjectileHitEvent e) {
        Projectile proj = e.getEntity();
        if (!ours(proj)) return;
        Entity hit = e.getHitEntity();
        if (proj.getShooter() instanceof Player shooter) {
            e.setCancelled(true);
            if (hit != null && Md15Game.isOurMob(hit) && game.running() && game.isAlive(shooter.getUniqueId())) game.freeze(hit, shooter);
            proj.remove();
            return;
        }
        if (proj instanceof AbstractArrow && hit == null) proj.remove();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamageBy(EntityDamageByEntityEvent e) {
        Entity victim = e.getEntity();
        if (!ours(victim)) return;
        Entity damager = e.getDamager();
        Entity source = damager;
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Entity sh) source = sh;

        if (Md15Game.isOurMob(victim)) {
            e.setCancelled(true);
            // punching a frozen monster shatters it; everything else does nothing (freeze it first)
            if (damager instanceof Player p && game.running() && game.isAlive(p.getUniqueId()) && game.isFrozenMob(victim)) game.shatter(p, victim);
            return;
        }
        if (victim instanceof Player) {
            if (source instanceof Player) { e.setCancelled(true); return; }   // no PvP
            if (Md15Game.isOurMob(source)) {
                if (game.isFrozenMob(source)) { e.setCancelled(true); return; }
                e.setDamage(Math.min(e.getDamage(), game.mobDamage()));
            }
        }
        if (victim.getType().name().contains("DISPLAY")) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        Entity en = e.getEntity();
        if (!ours(en)) return;
        if (Md15Game.isOurMob(en)) {
            if (!(e instanceof EntityDamageByEntityEvent)) e.setCancelled(true);
            return;
        }
        if (!(en instanceof Player p)) return;
        UUID id = p.getUniqueId();
        if (!game.running() || !game.isAlive(id)) { e.setCancelled(true); return; }
        if (e.getCause() == EntityDamageEvent.DamageCause.LAVA) {
            e.setCancelled(true);
            game.eliminate(id, "melted in the lava", false);
            return;
        }
        if (e.getFinalDamage() >= p.getHealth()) {
            e.setCancelled(true);
            String why = switch (e.getCause()) {
                case FALL -> "fell to their doom";
                case FIRE, FIRE_TICK, HOT_FLOOR -> "burned up";
                case ENTITY_ATTACK, PROJECTILE, ENTITY_SWEEP_ATTACK -> "was overwhelmed by monsters";
                default -> "melted";
            };
            game.eliminate(id, why, false);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onFood(FoodLevelChangeEvent e) {
        if (!ours(e.getEntity())) return;
        e.setCancelled(true);
        e.getEntity().setFoodLevel(20);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (!ours(p)) return;
        e.setKeepInventory(true);
        e.getDrops().clear();
        e.setDroppedExp(0);
        if (game.isAlive(p.getUniqueId())) game.eliminate(p.getUniqueId(), "melted", false);
    }

    // ------------------------------------------------------------------ items & interaction

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (!ours(e.getPlayer())) return;
        if (e.getAction() == org.bukkit.event.block.Action.PHYSICAL) { e.setCancelled(true); return; }
        if (e.getClickedBlock() != null) e.setUseInteractedBlock(Event.Result.DENY);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractEntityEvent e) { if (ours(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) { if (ours(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent e) { if (ours(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPickup(EntityPickupItemEvent e) { if (ours(e.getEntity())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPickupArrow(PlayerPickupArrowEvent e) { if (ours(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSwap(PlayerSwapHandItemsEvent e) { if (ours(e.getPlayer())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !ours(p) || !game.isParticipant(p.getUniqueId())) return;
        if (e.getSlotType() == InventoryType.SlotType.ARMOR) e.setCancelled(true);
    }

    // ------------------------------------------------------------------ movement & connection

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!ours(p) || !game.isAlive(p.getUniqueId())) return;
        if (game.phase != Md15Game.Phase.COUNTDOWN && game.phase != Md15Game.Phase.LOADING) return;
        if (!e.hasChangedPosition()) return;
        Location fixed = e.getFrom().clone();
        fixed.setYaw(e.getTo().getYaw());
        fixed.setPitch(e.getTo().getPitch());
        e.setTo(fixed);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (!game.active() || !game.isParticipant(p.getUniqueId())) return;
        if (game.isAlive(p.getUniqueId())) game.eliminate(p.getUniqueId(), "left the game", true);
        else game.cleanupPlayer(p);
    }

    /** Someone who logged out inside the run world and comes back after the game: back to the lobby. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!p.getWorld().getName().equals(Md15Game.RUN_WORLD)) return;
        org.bukkit.Bukkit.getScheduler().runTaskLater(game.plugin(), () -> {
            if (!p.isOnline() || !p.getWorld().getName().equals(Md15Game.RUN_WORLD) || game.active()) return;
            Location lobby = game.lobbyOrSpawn();
            if (lobby != null) {
                p.getInventory().clear();
                p.setGameMode(org.bukkit.GameMode.SURVIVAL);
                p.teleport(lobby);
            }
        }, 5L);
    }
}
