package com.mcm.lobby;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Lobby flight (owner 2026-12-07): every player in a lobby world (default: the MCC hub) gets an elytra in the chest slot
 * and a stack of fireworks that is topped up to 64, while the core is in its lobby phase (no game, no Decision Dome
 * vote). Both items carry a tag; as soon as a player is not eligible any more (other world, a game started, the vote
 * began, creative/spectator) every tagged item is removed from the whole inventory, so nothing leaks into a game.
 * A chest slot that already holds something else is never overwritten.
 * <p>
 * Owner 2026-12-07 ("forcing it back on is a bit mean"): the elytra can be taken off and kept anywhere in the player's
 * own inventory (and a chestplate or nothing worn instead); a new one is only handed out when the player has no lobby
 * elytra at all (worn, inventory, off hand or cursor). Fireworks are only topped up where the stack is; a fresh stack
 * only comes when there is none. Dropping, death drops, containers, item frames and armour stands stay blocked.
 * The kit is stripped at once (and any glide stopped) on every teleport or world change that ends the lobby phase for
 * the player, on joins, and for everyone the moment the Decision Dome vote starts ({@link LobbyExtras#stripAllFlightKits}).
 */
final class LobbyFlight implements Listener {
    private final LobbyExtras x;
    private final NamespacedKey key;
    private BukkitTask task;
    private boolean enabled;
    private Set<String> worlds = new HashSet<>();
    private int fireworkSlot;
    private int flightDuration;

    LobbyFlight(LobbyExtras x) {
        this.x = x;
        this.key = new NamespacedKey(x.plugin, "lobby_flight");
    }

    void enable() {
        enabled = x.cfg.getBoolean("lobby.flight.enabled", true);
        worlds = new HashSet<>(x.cfg.getStringList("lobby.flight.worlds"));
        fireworkSlot = Math.max(0, Math.min(35, x.cfg.getInt("lobby.flight.firework-slot", 2)));
        flightDuration = Math.max(1, Math.min(3, x.cfg.getInt("lobby.flight.firework-flight-duration", 1)));
        long period = Math.max(2, x.cfg.getInt("lobby.flight.check-ticks", 10));
        Bukkit.getPluginManager().registerEvents(this, x.plugin);
        // runs even when disabled: it then only strips kits handed out before the toggle was switched off
        task = Bukkit.getScheduler().runTaskTimer(x.plugin, this::sweep, 20L, period);
        x.plugin.getLogger().info("[lobby] flight " + (enabled ? "on in " + worlds : "off"));
    }

    void disable() {
        HandlerList.unregisterAll(this);
        if (task != null) task.cancel();
        task = null;
        for (Player p : Bukkit.getOnlinePlayers()) strip(p);
    }

    // -----------------------------------------------------------------------------------------------------------

    private void sweep() {
        for (Player p : Bukkit.getOnlinePlayers()) check(p);
    }

    void check(Player p) {
        if (p == null || !p.isOnline()) return;
        if (eligible(p)) equip(p); else strip(p);
    }

    boolean eligible(Player p) {
        if (!enabled || p.isDead()) return false;
        GameMode gm = p.getGameMode();
        if (gm != GameMode.ADVENTURE && gm != GameMode.SURVIVAL) return false;
        World w = p.getWorld();
        if (w == null || !worlds.contains(w.getName())) return false;
        HubManager hub = x.hubOrNull();
        if (hub != null && hub.isHubWorld(w) && !hub.isReady()) return false;
        if (x.parkour != null && x.parkour.inRun(p)) return false;   // owner 2026-12-07: no flying the parkour
        return x.inLobbyPhase();
    }

    boolean isKit(ItemStack it) {
        if (it == null || it.getType().isAir() || !it.hasItemMeta()) return false;
        Byte b = it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.BYTE);
        return b != null && b == 1;
    }

    private ItemStack elytra() {
        ItemStack it = new ItemStack(Material.ELYTRA);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName(ChatColor.AQUA + "" + ChatColor.BOLD + "Lobby Elytra");
        m.setLore(List.of(ChatColor.GRAY + "Jump, then press jump again in the air to glide.",
                ChatColor.GRAY + "Only in the lobby."));
        m.setUnbreakable(true);
        m.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);
        m.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    private ItemStack fireworks() {
        ItemStack it = new ItemStack(Material.FIREWORK_ROCKET, 64);
        FireworkMeta m = (FireworkMeta) it.getItemMeta();
        m.setPower(flightDuration);          // no stars: a plain boost rocket never explodes or hurts anyone
        m.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Lobby Fireworks " + ChatColor.GRAY + "(never run out)");
        m.setLore(List.of(ChatColor.GRAY + "Right-click while gliding for a boost."));
        m.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    private void equip(Player p) {
        PlayerInventory inv = p.getInventory();
        ItemStack cursor = p.getItemOnCursor();
        // elytra: wherever the player keeps it (worn, inventory, off hand, cursor) it is left alone; only one is kept
        boolean haveElytra = isKit(inv.getChestplate()) && inv.getChestplate().getType() == Material.ELYTRA;
        if (isKit(cursor) && cursor.getType() == Material.ELYTRA) haveElytra = true;
        for (int i = 0; i < 36; i++) {
            ItemStack it = inv.getItem(i);
            if (!isKit(it) || it.getType() != Material.ELYTRA) continue;
            if (haveElytra) inv.setItem(i, null); else haveElytra = true;
        }
        ItemStack offE = inv.getItemInOffHand();
        if (isKit(offE) && offE.getType() == Material.ELYTRA) { if (haveElytra) inv.setItemInOffHand(null); else haveElytra = true; }
        if (!haveElytra) {
            ItemStack chest = inv.getChestplate();
            if (chest == null || chest.getType().isAir()) inv.setChestplate(elytra());
            else { int free = inv.firstEmpty(); if (free >= 0) inv.setItem(free, elytra()); }
        }
        // fireworks: one tagged stack, topped up to 64 where it is; extra tagged stacks (e.g. split by the player) go
        int found = (isKit(cursor) && cursor.getType() == Material.FIREWORK_ROCKET) ? 99 : -1;
        for (int i = 0; i < 36; i++) {
            ItemStack it = inv.getItem(i);
            if (!isKit(it) || it.getType() != Material.FIREWORK_ROCKET) continue;
            if (found < 0) { found = i; if (it.getAmount() != 64) it.setAmount(64); }
            else inv.setItem(i, null);
        }
        ItemStack off = inv.getItemInOffHand();
        if (isKit(off) && off.getType() == Material.FIREWORK_ROCKET) {
            if (found >= 0) inv.setItemInOffHand(null);
            else { if (off.getAmount() != 64) off.setAmount(64); found = 40; }
        }
        if (found >= 0) return;   // never pushed back into a slot the player cleared; a new stack only when there is none
        int slot = fireworkSlot;
        ItemStack at = inv.getItem(slot);
        if (at != null && !at.getType().isAir()) slot = inv.firstEmpty();
        if (slot >= 0) inv.setItem(slot, fireworks());
    }

    /** Remove every tagged item (chest slot, main inventory, off hand, cursor). */
    void strip(Player p) {
        if (p == null) return;
        PlayerInventory inv = p.getInventory();
        boolean changed = false;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (isKit(it)) { inv.setItem(i, null); changed = true; }
        }
        if (isKit(inv.getChestplate())) { inv.setChestplate(null); changed = true; }
        if (isKit(inv.getItemInOffHand())) { inv.setItemInOffHand(null); changed = true; }
        if (isKit(p.getItemOnCursor())) { p.setItemOnCursor(null); changed = true; }
        if (changed && p.isGliding()) p.setGliding(false);
    }

    private void later(Player p, long ticks) {
        Bukkit.getScheduler().runTaskLater(x.plugin, () -> check(p), ticks);
    }

    // ------------------------------------------------------------------------------------------------ events

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        // leaving the lobby world: strip at once (before any game hands out its kit), then re-check next tick
        if (!eligible(e.getPlayer())) strip(e.getPlayer());
        later(e.getPlayer(), 2L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        if (e.getTo() == null || e.getTo().getWorld() == null) return;
        // any teleport out of the lobby, or while a game / the Decision Dome vote runs (the hub dome is in the lobby
        // world, so the world alone is not enough): strip now, not on the next sweep
        if (!worlds.contains(e.getTo().getWorld().getName()) || !x.inLobbyPhase()) strip(e.getPlayer());
        later(e.getPlayer(), 2L);
    }

    /** Everyone, now (the Decision Dome vote started). */
    void stripAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            strip(p);
            if (p.isGliding()) p.setGliding(false);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(org.bukkit.event.entity.PlayerDeathEvent e) {
        e.getDrops().removeIf(this::isKit);
        e.getItemsToKeep().removeIf(this::isKit);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityInteract(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof org.bukkit.entity.ItemFrame) && !(e.getRightClicked() instanceof org.bukkit.entity.ArmorStand)
                && !(e.getRightClicked() instanceof org.bukkit.entity.Allay)) return;
        ItemStack hand = e.getHand() == org.bukkit.inventory.EquipmentSlot.OFF_HAND ? e.getPlayer().getInventory().getItemInOffHand()
                : e.getPlayer().getInventory().getItemInMainHand();
        if (isKit(hand)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArmorStand(org.bukkit.event.player.PlayerArmorStandManipulateEvent e) {
        if (isKit(e.getPlayerItem())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        strip(e.getPlayer());           // never trust a kit saved in the player file
        later(e.getPlayer(), 5L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent e) { later(e.getPlayer(), 2L); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent e) { strip(e.getPlayer()); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent e) {
        if (isKit(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || p.getGameMode() == GameMode.CREATIVE) return;
        // owner 2026-12-07: the kit may be moved freely inside the player's own inventory (elytra off, chestplate on);
        // it never goes into another inventory (chests, furnaces, ...)
        ItemStack cur = e.getCurrentItem(), cursor = e.getCursor();
        boolean otherInv = e.getView().getTopInventory().getType() != org.bukkit.event.inventory.InventoryType.CRAFTING;
        if (otherInv && (isKit(cur) || isKit(cursor))) e.setCancelled(true);
        if (otherInv && e.getHotbarButton() >= 0 && isKit(p.getInventory().getItem(e.getHotbarButton()))) e.setCancelled(true);
        if (otherInv && e.getClick() == org.bukkit.event.inventory.ClickType.SWAP_OFFHAND && isKit(p.getInventory().getItemInOffHand())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || p.getGameMode() == GameMode.CREATIVE) return;
        boolean otherInv = e.getView().getTopInventory().getType() != org.bukkit.event.inventory.InventoryType.CRAFTING;
        if (otherInv && isKit(e.getOldCursor())) e.setCancelled(true);
    }
}
