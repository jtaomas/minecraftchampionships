package com.mcm.games.meltdown.mcc15;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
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
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;

import java.util.UUID;

/** Rules of the MCC15 Meltdown run world (PLAN 6.11). Everything is gated on the run world, so the classic Meltdown is untouched. */
public final class Md15Listener implements Listener {
    private final Md15Game game;

    public Md15Listener(Md15Game game) { this.game = game; }

    private boolean ours(Entity e) { return e != null && game.active() && game.inWorld(e); }
    private boolean oursBlock(Block b) { return game.active() && game.world != null && b.getWorld() == game.world; }
    /** The laboratory world keeps its lava, lamps and leaves still even between games. */
    private boolean labBlock(Block b) { return oursBlock(b) || b.getWorld().getName().equals(game.labBuild.worldName()); }

    private boolean frozen(Player p) { return game.combat.isFrozen(p.getUniqueId()); }

    /** Alive, unfrozen participant during a live round. */
    private boolean canAct(Player p) { return game.live() && game.isAlive(p.getUniqueId()) && !frozen(p); }

    // ------------------------------------------------------------------ blocks

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent e) {
        if (!oursBlock(e.getBlock())) return;
        e.setCancelled(true);
        e.setDropItems(false);
        Md15Combat.Heater h = game.combat.heaterAt(e.getBlock());
        if (h != null) {
            if (canAct(e.getPlayer())) game.combat.punchHeater(e.getPlayer(), h);
            return;
        }
        game.crates.onBreak(e);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlockDamage(BlockDamageEvent e) {
        if (!oursBlock(e.getBlock())) return;
        Player p = e.getPlayer();
        if (frozen(p)) { e.setCancelled(true); return; }
        Md15Combat.Heater h = game.combat.heaterAt(e.getBlock());
        if (h != null) {
            e.setCancelled(true);
            if (canAct(p)) game.combat.punchHeater(p, h);
            return;
        }
        if (game.crates.onDamage(e)) return;
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(BlockPlaceEvent e) {
        if (!oursBlock(e.getBlock())) return;
        e.setCancelled(true);
        if (!"heater".equals(game.itemId(e.getItemInHand()))) return;
        if (!canAct(e.getPlayer())) return;
        Block target = e.getBlockPlaced();
        EquipmentSlot hand = e.getHand();
        // place it ourselves one tick later (through the journal) once the cancelled vanilla placement has been reverted
        Bukkit.getScheduler().runTask(game.plugin(), () -> {
            if (e.getPlayer().isOnline() && canAct(e.getPlayer())) game.combat.onHeaterPlace(e.getPlayer(), target, hand);
        });
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) { if (labBlock(e.getBlock())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) { if (oursBlock(e.getBlock())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) { if (oursBlock(e.getBlock())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) { if (oursBlock(e.getBlock())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onForm(BlockFormEvent e) { if (labBlock(e.getBlock())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onFade(BlockFadeEvent e) { if (labBlock(e.getBlock())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onPhysics(BlockPhysicsEvent e) {
        // keeps lit warning lamps lit and lava/banners/signs in place while the rooms melt around them
        if (labBlock(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) { if (ours(e.getEntity())) e.blockList().clear(); }

    @EventHandler(ignoreCancelled = true)
    public void onHanging(HangingBreakEvent e) { if (ours(e.getEntity())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onChangeBlock(EntityChangeBlockEvent e) { if (oursBlock(e.getBlock())) e.setCancelled(true); }

    // ------------------------------------------------------------------ mobs (only with mobs.enabled)

    @EventHandler(priority = EventPriority.HIGH)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!ours(e.getEntity())) return;
        if (!game.mobsEnabled || e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSpawner(SpawnerSpawnEvent e) { if (ours(e.getEntity())) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onCombust(EntityCombustEvent e) {
        if (ours(e.getEntity()) && Md15Mobs.isOurMob(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent e) {
        if (!ours(e.getEntity()) || e.getEntity() instanceof Player) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetEvent e) {
        if (!ours(e.getEntity()) || !Md15Mobs.isOurMob(e.getEntity()) || e.getTarget() == null) return;
        if (game.mobs.isFrozen(e.getEntity()) || !(e.getTarget() instanceof Player p) || !game.isAlive(p.getUniqueId())) e.setCancelled(true);
    }

    // ------------------------------------------------------------------ combat

    @EventHandler(priority = EventPriority.HIGH)
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p) || !ours(p)) return;
        if (!canAct(p)) { e.setCancelled(true); return; }
        if (e.getProjectile() instanceof AbstractArrow a) a.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onProjectileHit(ProjectileHitEvent e) {
        Projectile proj = e.getEntity();
        if (!ours(proj)) return;
        Entity hit = e.getHitEntity();
        if (proj.getShooter() instanceof Player shooter) {
            e.setCancelled(true);                         // no damage, no knockback: arrows only freeze
            proj.remove();
            if (hit instanceof Player victim && canAct(shooter) && canAct(victim)
                    && !game.teams.sameSide(shooter.getUniqueId(), victim.getUniqueId())) {
                game.combat.freeze(victim, shooter);      // teammates and frozen targets: nothing
            } else if (hit != null && game.mobsEnabled && Md15Mobs.isOurMob(hit) && canAct(shooter)) {
                game.mobs.freeze(hit);
            }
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
        if (Md15Mobs.isOurMob(victim)) {
            e.setCancelled(true);
            if (damager instanceof Player p && canAct(p) && game.mobs.isFrozen(victim)) game.mobs.shatter(p, victim);
            return;
        }
        if (victim instanceof Player) {
            if (source instanceof Player) { e.setCancelled(true); return; }   // no melee/arrow damage between players
            if (Md15Mobs.isOurMob(source)) {
                if (!game.mobsEnabled || game.mobs.isFrozen(source)) { e.setCancelled(true); return; }
                e.setDamage(Math.min(e.getDamage(), game.mobDamage));
                return;
            }
            e.setCancelled(true);
            return;
        }
        e.setCancelled(true);                             // displays and anything else
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        Entity en = e.getEntity();
        if (!ours(en)) return;
        if (Md15Mobs.isOurMob(en)) {
            if (!(e instanceof EntityDamageByEntityEvent)) e.setCancelled(true);
            return;
        }
        if (!(en instanceof Player p)) return;
        UUID id = p.getUniqueId();
        if (!game.live() || !game.isAlive(id)) { e.setCancelled(true); return; }
        EntityDamageEvent.DamageCause cause = e.getCause();
        if (cause == EntityDamageEvent.DamageCause.LAVA || cause == EntityDamageEvent.DamageCause.VOID) {
            e.setCancelled(true);
            p.setFireTicks(0);
            game.combat.eliminate(id, Md15Combat.Why.LAVA);
            return;
        }
        boolean mobHit = e instanceof EntityDamageByEntityEvent by && Md15Mobs.isOurMob(by.getDamager() instanceof Projectile pr
                && pr.getShooter() instanceof Entity sh ? sh : by.getDamager());
        if (!mobHit || !game.mobsEnabled) {
            e.setCancelled(true);                         // freeze, fall, fire, campfire, suffocation...: nothing hurts but the lava
            if (cause == EntityDamageEvent.DamageCause.FIRE || cause == EntityDamageEvent.DamageCause.FIRE_TICK) p.setFireTicks(0);
            return;
        }
        if (e.getFinalDamage() >= p.getHealth()) {
            e.setCancelled(true);
            game.combat.eliminate(id, Md15Combat.Why.LAVA);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRegain(EntityRegainHealthEvent e) {
        if (!ours(e.getEntity())) return;
        if (e.getRegainReason() == EntityRegainHealthEvent.RegainReason.SATIATED || e.getRegainReason() == EntityRegainHealthEvent.RegainReason.REGEN) e.setCancelled(true);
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
        if (game.isAlive(p.getUniqueId())) game.combat.eliminate(p.getUniqueId(), Md15Combat.Why.LAVA);
    }

    // ------------------------------------------------------------------ items & interaction

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!ours(p)) return;
        if (e.getAction() == org.bukkit.event.block.Action.PHYSICAL) { e.setCancelled(true); return; }
        if (frozen(p)) { e.setCancelled(true); return; }
        // Right-clicks only (doors, barrels, trapdoors...). Never DENY a LEFT_CLICK_BLOCK: PlayerInteractEvent.isCancelled() is
        // "useInteractedBlock == DENY", and the server aborts the dig on a cancelled left click before BlockDamageEvent, so
        // the telepickaxe could not mine a single coin crate and enemy heaters could not be punched (owner test 2026-12-01).
        if (e.getClickedBlock() != null && e.getAction() == org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) {
            e.setUseInteractedBlock(Event.Result.DENY);
            // owner 2026-12-04 (twice): heaters could not be placed through vanilla block placement, so the heater is
            // placed here directly on the clicked face (next tick, through the journal) and the vanilla use is cancelled
            if ("heater".equals(game.itemId(e.getItem()))) {
                e.setCancelled(true);
                if (e.getHand() == EquipmentSlot.HAND && canAct(p)) {
                    org.bukkit.block.Block c = e.getClickedBlock();
                    org.bukkit.block.Block target = c.getType().isAir() || c.isReplaceable() ? c : c.getRelative(e.getBlockFace());
                    Bukkit.getScheduler().runTask(game.plugin(), () -> {
                        if (p.isOnline() && canAct(p)) game.combat.onHeaterPlace(p, target, EquipmentSlot.HAND);
                    });
                }
                return;
            }
        }
        // punching a heater (its hitbox is a barrier, which may not fire BlockDamageEvent)
        if (e.getAction() == org.bukkit.event.block.Action.LEFT_CLICK_BLOCK && e.getClickedBlock() != null) {
            Md15Combat.Heater h = game.combat.heaterAt(e.getClickedBlock());
            if (h != null && canAct(p)) game.combat.punchHeater(p, h);
            return;
        }
        boolean right = e.getAction() == org.bukkit.event.block.Action.RIGHT_CLICK_AIR || e.getAction() == org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK;
        if (!right || e.getHand() != EquipmentSlot.HAND) return;
        String id = game.itemId(e.getItem());
        if ("pick_call".equals(id)) {
            e.setCancelled(true);
            game.crates.onCall(p);
        } else if ("pick".equals(id)) {
            e.setCancelled(true);
            p.sendMessage("§7You have your team's telepickaxe.");
        }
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
        if (e.getSlotType() == InventoryType.SlotType.ARMOR || frozen(p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(InventoryDragEvent e) {
        if (e.getWhoClicked() instanceof Player p && ours(p) && frozen(p)) e.setCancelled(true);
    }

    // ------------------------------------------------------------------ movement & connection

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!ours(p) || !game.isAlive(p.getUniqueId()) || !e.hasChangedPosition()) return;
        if (game.phase == Md15Game.Phase.PRE_ROUND || game.phase == Md15Game.Phase.LOADING) {
            Location fixed = e.getFrom().clone();
            fixed.setYaw(e.getTo().getYaw());
            fixed.setPitch(e.getTo().getPitch());
            e.setTo(fixed);
            return;
        }
        if (!game.live()) return;
        if (frozen(p)) {
            // frozen: no sideways movement, but they still fall when the floor melts away
            Location to = e.getTo().clone();
            to.setX(e.getFrom().getX());
            to.setZ(e.getFrom().getZ());
            if (to.getY() > e.getFrom().getY()) to.setY(e.getFrom().getY());
            e.setTo(to);
        }
        Location to = e.getTo();
        if (to.getY() < game.layout.deathY || to.getBlock().getType() == org.bukkit.Material.LAVA) {
            Bukkit.getScheduler().runTask(game.plugin(), () -> {
                if (game.live() && game.isAlive(p.getUniqueId())) game.combat.eliminate(p.getUniqueId(), Md15Combat.Why.LAVA);
            });
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        if (!game.active() || !game.isParticipant(p.getUniqueId())) return;
        UUID id = p.getUniqueId();
        if (game.isAlive(id)) {
            if (game.live()) game.combat.eliminate(id, Md15Combat.Why.QUIT);
            else game.teams.alive.remove(id);             // pre-round / break: just out of this round
        }
        game.cleanupPlayer(p);
        if (p.getGameMode() == GameMode.SPECTATOR) p.setGameMode(GameMode.SURVIVAL);
    }

    /** Someone who logged out inside the run world and comes back after the game: back to the lobby. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (!game.isGameWorldName(p.getWorld().getName())) return;
        Bukkit.getScheduler().runTaskLater(game.plugin(), () -> {
            if (!p.isOnline() || !game.isGameWorldName(p.getWorld().getName()) || game.active()) return;
            Location lobby = game.lobbyOrSpawn();
            if (lobby != null) {
                p.getInventory().clear();
                p.setGameMode(GameMode.SURVIVAL);
                p.teleport(lobby);
            }
        }, 5L);
    }
}
