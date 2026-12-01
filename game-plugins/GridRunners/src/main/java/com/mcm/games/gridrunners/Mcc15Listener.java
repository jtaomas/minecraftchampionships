package com.mcm.games.gridrunners;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.Bukkit;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Snowball;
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
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.Event;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Events for {@link Mcc15Game}; everything is limited to the mcc15_gridrunners world. */
final class Mcc15Listener implements Listener {
    private final Mcc15Game g;
    private final Map<UUID, Long> lastShot = new HashMap<>();

    Mcc15Listener(Mcc15Game g) { this.g = g; }

    private boolean here(World w) { return w != null && w == g.world; }

    private boolean live(World w) { return g.isLive() && here(w); }

    private boolean player(Entity e) { return e instanceof Player p && g.isParticipant(p) && live(p.getWorld()); }

    private Mcc15Paint brushColour(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        Integer i = it.getItemMeta().getPersistentDataContainer().get(g.paintKey, PersistentDataType.INTEGER);
        return i == null || i < 0 || i >= Mcc15Paint.values().length ? null : Mcc15Paint.values()[i];
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!player(p)) return;
        if (e.getAction() == Action.PHYSICAL) { e.setCancelled(true); return; }   // farmland trampling, plates
        Block b = e.getClickedBlock();
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && b != null && b.getType() != Material.CHEST) e.setUseInteractedBlock(Event.Result.DENY);
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && b != null && e.getHand() == EquipmentSlot.HAND && Tag.BUTTONS.isTagged(b.getType())) {
            if (g.isRunning()) g.pressButton(p, b);   // Code Wall / Secret Digits: the button is handled here, it never powers anything
            return;
        }
        if (e.getHand() != EquipmentSlot.HAND) { if (e.getAction().isRightClick()) e.setUseItemInHand(Event.Result.DENY); return; }
        ItemStack it = e.getItem();
        if (it == null || !e.getAction().isRightClick()) return;
        Mcc15Paint c = brushColour(it);
        if (c != null || it.getType() == Material.BRUSH) {
            e.setUseItemInHand(Event.Result.DENY);
            e.setUseInteractedBlock(Event.Result.DENY);
            if (c == null) { Msg.bar(p, "§7Right-click a §fpaint pot §7to pick a colour"); return; }
            long now = System.currentTimeMillis();
            Long last = lastShot.get(p.getUniqueId());
            if (last != null && now - last < 150) return;
            lastShot.put(p.getUniqueId(), now);
            Mcc15Lane pl = g.laneOfPlayer(p.getUniqueId());
            if (g.isRunning() && pl != null && g.kindOfLane(pl) == Mcc15Course.ROOM_PAINT) g.shoot(p, c);
            return;
        }
        if (it.getType() == Material.EGG || it.getType() == Material.MILK_BUCKET || it.getType() == Material.WHEAT
                || it.getType() == Material.SUGAR || it.getType() == Material.BUCKET) {
            if (it.getType() != Material.BUCKET || b == null) e.setUseItemInHand(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        if (!player(p)) return;
        if (e.getHand() != EquipmentSlot.HAND) { e.setCancelled(true); return; }
        Entity t = e.getRightClicked();
        Mcc15Lane l = g.laneOf(t);
        if (t instanceof Interaction && l != null) {
            e.setCancelled(true);
            if (l != g.laneOfPlayer(p.getUniqueId()) || !g.isRunning()) return;
            Mcc15Paint pot = l.pots.get(t.getUniqueId());
            if (pot != null) {
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (hand.getType() == Material.BRUSH || brushColour(hand) != null) g.pickColour(p, pot);
                else Msg.bar(p, "§7Hold your §fpaintbrush §7to dip it in the paint");
                return;
            }
            if (t.getUniqueId().equals(l.cakeHit)) g.deposit(p, l);
            return;
        }
        if (t instanceof Cow && p.getInventory().getItemInMainHand().getType() == Material.BUCKET) return;   // milking
        e.setCancelled(true);
    }

    @EventHandler
    public void onBucketFill(PlayerBucketFillEvent e) {
        if (player(e.getPlayer()) && (e.getItemStack() == null || e.getItemStack().getType() != Material.MILK_BUCKET)) e.setCancelled(true);
    }

    @EventHandler
    public void onBucketEmpty(PlayerBucketEmptyEvent e) { if (player(e.getPlayer())) e.setCancelled(true); }

    @EventHandler
    public void onConsume(PlayerItemConsumeEvent e) { if (player(e.getPlayer())) e.setCancelled(true); }

    @EventHandler
    public void onLaunch(ProjectileLaunchEvent e) {
        if (!live(e.getEntity().getWorld())) return;
        if (e.getEntity() instanceof org.bukkit.entity.Egg) { e.setCancelled(true); return; }
        if (e.getEntity() instanceof AbstractArrow a && a.getShooter() instanceof Player sp && g.isParticipant(sp)) {
            a.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
            a.setPersistent(false);
            Bukkit.getScheduler().runTaskLater(g.plugin, () -> { if (a.isValid()) a.remove(); }, 100L);
        }
    }

    @EventHandler
    public void onHit(ProjectileHitEvent e) {
        Projectile pr = e.getEntity();
        if (pr instanceof AbstractArrow && here(pr.getWorld())) {
            if (e.getHitBlock() == null) return;   // an arrow hitting a mob must still deal its damage (Beasts room bow)
            if (pr.getShooter() instanceof Player sp && g.isParticipant(sp)) g.arrowHit(sp, e.getHitBlock());
            pr.remove();
            return;
        }
        if (!(pr instanceof Snowball) || !here(pr.getWorld())) return;
        Integer c = pr.getPersistentDataContainer().get(g.paintKey, PersistentDataType.INTEGER);
        if (c == null) return;
        e.setCancelled(true);
        pr.remove();
        Mcc15Lane l = g.laneOf(pr);
        if (l != null && e.getHitBlock() != null && g.isRunning())
            g.paintHit(pr.getShooter() instanceof Player sp ? sp : null, l, Mcc15Paint.values()[c], e.getHitBlock());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamage(EntityDamageEvent e) {
        if (!live(e.getEntity().getWorld())) return;
        if (e.getEntity() instanceof Interaction || e.getEntity() instanceof Chicken || e.getEntity() instanceof Cow) { e.setCancelled(true); return; }
        if (!(e.getEntity() instanceof Player p) || !g.isParticipant(p)) return;
        if (e instanceof EntityDamageByEntityEvent ed) {
            Entity src = ed.getDamager();
            if (src instanceof Projectile pr && pr.getShooter() instanceof Entity sh) src = sh;
            if (src instanceof Player) { e.setCancelled(true); return; }
        }
        e.setCancelled(true);   // nobody can be hurt in Grid Runners (MCC): no fall, mob, fire or void damage
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        if (!live(e.getEntity().getWorld())) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        LivingEntity v = e.getEntity();
        Player k = v.getKiller();
        Mcc15Lane l = g.laneOf(v);
        if (k != null && l != null && l.mobs.contains(v.getUniqueId()) && g.isParticipant(k)) g.onKill(k, v);
    }

    @EventHandler
    public void onSpawn(CreatureSpawnEvent e) {
        if (!here(e.getLocation().getWorld())) return;
        CreatureSpawnEvent.SpawnReason r = e.getSpawnReason();
        if (r == CreatureSpawnEvent.SpawnReason.SLIME_SPLIT && g.isRunning()) {
            int lane = Mcc15Course.laneAtZ(e.getLocation().getZ());
            Mcc15Lane l = g.laneByIndex(lane);
            if (l != null) { g.setupMob(e.getEntity(), l); return; }
        }
        if (r != CreatureSpawnEvent.SpawnReason.CUSTOM && r != CreatureSpawnEvent.SpawnReason.DEFAULT
                && r != CreatureSpawnEvent.SpawnReason.COMMAND) e.setCancelled(true);
    }

    @EventHandler
    public void onCombust(EntityCombustEvent e) {
        if (live(e.getEntity().getWorld()) && !(e.getEntity() instanceof Player)) e.setCancelled(true);
    }

    @EventHandler
    public void onTransform(EntityTransformEvent e) { if (here(e.getEntity().getWorld())) e.setCancelled(true); }

    @EventHandler
    public void onEntityDrop(EntityDropItemEvent e) {
        if (here(e.getEntity().getWorld()) && !(e.getEntity() instanceof Player)) e.setCancelled(true);   // vanilla egg laying
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (!player(p)) return;
        e.setCancelled(true);
        Mcc15Lane l = g.laneOfPlayer(p.getUniqueId());
        Block b = e.getBlock();
        if (l == null || !g.isRunning()) return;
        if (b.getType() == Material.SUGAR_CANE) g.breakCane(l, b);
        else if (b.getType() == Material.WHEAT) g.breakWheat(l, b);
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
