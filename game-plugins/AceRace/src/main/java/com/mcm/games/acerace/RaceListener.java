package com.mcm.games.acerace;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;

/** World-only guards: no damage, no editing, no item moves, start-pen freeze, spectator confinement. */
public final class RaceListener implements Listener {
    private final AceRacePlugin plugin;
    private final RaceGame game;

    public RaceListener(AceRacePlugin plugin, RaceGame game) {
        this.plugin = plugin;
        this.game = game;
    }

    private boolean active(org.bukkit.World w) {
        return game.isRunning() && game.isRaceWorld(w);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (active(e.getEntity().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        if (active(e.getEntity().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (active(e.getBlock().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (active(e.getBlock().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (active(e.getPlayer().getWorld())) e.setCancelled(true);
    }

    /**
     * owner 2026-12-17: riptiding into another racer stopped you dead. Damage is already cancelled, but vanilla still
     * flips the riptider's motion (x -0.2) right after the touch attack. Keep the speed he had going into the hit and
     * put it back on the next tick, so other racers no longer act as walls.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onRiptideTouch(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof Player)) return;
        if (!active(p.getWorld()) || !p.isRiptiding()) return;
        final org.bukkit.util.Vector v = p.getVelocity().clone();
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline() && active(p.getWorld())) p.setVelocity(v); });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (active(e.getEntity().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (active(e.getPlayer().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventory(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p && active(p.getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) {
        if (!active(e.getPlayer().getWorld()) || e.getPlayer().getGameMode() == GameMode.SPECTATOR) return;
        // Riptide: allow the trident's right-click in water/rain; everything else stays locked.
        if (e.getPlayer().getInventory().getItemInMainHand().getType() == org.bukkit.Material.TRIDENT
                && (e.getPlayer().isInWater() || e.getPlayer().getWorld().hasStorm())) {
            return;
        }
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!game.isRunning() || !game.isRaceWorld(e.getPlayer().getWorld())) return;
        Player p = e.getPlayer();
        if (game.isPre() && game.isParticipant(p)) {
            e.setTo(e.getFrom());
            return;
        }
        if (p.getGameMode() == GameMode.SPECTATOR) {
            game.confineSpectator(p);
            return;
        }
        riptideBounceGuard(p, e.getFrom(), e.getTo());
    }

    /** Last movement of each player while riptiding (per move event), for {@link #riptideBounceGuard}. */
    private final java.util.Map<java.util.UUID, org.bukkit.util.Vector> riptideMove = new java.util.HashMap<>();

    /**
     * owner 2026-12-17: the riptide bounce off another player also happens on the riptider's own client, so the server
     * may never see the touch. If a player who was riptiding a moment ago suddenly moves backwards (against his riptide
     * direction) with another racer within 2.5 blocks, give him his riptide speed back.
     */
    private void riptideBounceGuard(Player p, org.bukkit.Location from, org.bukkit.Location to) {
        if (to == null || from.getWorld() != to.getWorld()) { riptideMove.remove(p.getUniqueId()); return; }
        org.bukkit.util.Vector d = to.toVector().subtract(from.toVector());
        if (p.isRiptiding()) {
            if (d.lengthSquared() > 0.04) riptideMove.put(p.getUniqueId(), d);
            return;
        }
        org.bukkit.util.Vector last = riptideMove.remove(p.getUniqueId());
        if (last == null || d.dot(last) >= 0) return;
        for (Player o : p.getWorld().getPlayers()) {
            if (o == p || o.getGameMode() == GameMode.SPECTATOR) continue;
            if (o.getLocation().distanceSquared(to) <= 6.25) {
                org.bukkit.util.Vector v = last.clone();
                if (v.length() > 3.5) v.normalize().multiply(3.5);
                p.setVelocity(v);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (!game.isRunning() || !game.isRaceWorld(e.getPlayer().getWorld())) return;
        if (e.getPlayer().getGameMode() == GameMode.SPECTATOR
                && !game.isInsideSpectator(e.getTo())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        riptideMove.remove(e.getPlayer().getUniqueId());
        game.onQuit(e.getPlayer());
    }
}
