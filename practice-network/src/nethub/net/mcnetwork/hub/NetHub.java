package net.mcnetwork.hub;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** The hub: an empty glass box, a compass that opens the server menu, and nothing else to do. */
public final class NetHub extends JavaPlugin implements Listener {
    private static final String CHANNEL = "netcore:main";
    private static final int BOX = 10;          // half-size of the box (21 x 21 inside)
    private static final int HEIGHT = 7;
    private Location spawn;

    private static final class MenuHolder implements InventoryHolder {
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getMessenger().registerOutgoingPluginChannel(this, CHANNEL);
        Bukkit.getPluginManager().registerEvents(this, this);
        World w = Bukkit.getWorlds().get(0);
        // lobby map (owner 2026-12-13): with lobby.build-box false the world's own build is the lobby, spawn from lobby.spawn
        boolean box = getConfig().getBoolean("lobby.build-box", true);
        if (box) buildBox(w); else spawn = readSpawn(w);
        voidY = getConfig().getInt("lobby.void-y", box ? 90 : w.getMinHeight() - 10);
        w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        w.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        w.setTime(6000);
        w.setStorm(false);
    }

    private int voidY = 90;

    private Location readSpawn(World w) {
        String s = getConfig().getString("lobby.spawn", "");
        try {
            String[] a = s.split(",");
            return new Location(w, Double.parseDouble(a[0].trim()), Double.parseDouble(a[1].trim()), Double.parseDouble(a[2].trim()),
                    a.length > 3 ? Float.parseFloat(a[3].trim()) : 0f, a.length > 4 ? Float.parseFloat(a[4].trim()) : 0f);
        } catch (Exception ex) { return w.getSpawnLocation().add(0.5, 0, 0.5); }
    }

    @Override
    public boolean onCommand(org.bukkit.command.CommandSender sender, org.bukkit.command.Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p) || !p.isOp()) { sender.sendMessage(ChatColor.RED + "Ops only, in game."); return true; }
        Location l = p.getLocation();
        spawn = l.clone();
        getConfig().set("lobby.spawn", String.format(java.util.Locale.ROOT, "%.2f, %.2f, %.2f, %.1f, %.1f", l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch()));
        saveConfig();
        l.getWorld().setSpawnLocation(l);
        p.sendMessage(ChatColor.GREEN + "Hub spawn set here.");
        return true;
    }

    private void buildBox(World w) {
        int y0 = 100;
        Material floor = Material.SMOOTH_QUARTZ, wall = Material.WHITE_STAINED_GLASS, light = Material.SEA_LANTERN;
        for (int x = -BOX - 1; x <= BOX + 1; x++) {
            for (int z = -BOX - 1; z <= BOX + 1; z++) {
                boolean edge = Math.abs(x) == BOX + 1 || Math.abs(z) == BOX + 1;
                set(w, x, y0, z, (x % 5 == 0 && z % 5 == 0 && !edge) ? light : floor);
                set(w, x, y0 + HEIGHT + 1, z, wall);
                for (int y = y0 + 1; y <= y0 + HEIGHT; y++) set(w, x, y, z, edge ? wall : Material.AIR);
            }
        }
        spawn = new Location(w, 0.5, y0 + 1, 0.5, 180f, 0f);
        w.setSpawnLocation(spawn);
    }

    private static void set(World w, int x, int y, int z, Material m) {
        Block b = w.getBlockAt(x, y, z);
        if (b.getType() != m) b.setType(m, false);
    }

    // ------------------------------------------------------------------ players

    private ItemStack compass() {
        ItemStack it = new ItemStack(Material.COMPASS);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName(ChatColor.GREEN + "" + ChatColor.BOLD + "Server Selector " + ChatColor.GRAY + "(right-click)");
        it.setItemMeta(m);
        return it;
    }

    private boolean isCompass(ItemStack it) {
        return it != null && it.getType() == Material.COMPASS && it.hasItemMeta() && it.getItemMeta().getDisplayName().contains("Server Selector");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        e.setJoinMessage(null);
        p.teleport(spawn);
        p.setGameMode(GameMode.ADVENTURE);
        p.getInventory().clear();
        p.getInventory().setItem(4, compass());
        p.getInventory().setHeldItemSlot(4);
        p.setHealth(p.getMaxHealth());
        p.setFoodLevel(20);
        p.sendTitle(ChatColor.AQUA + "" + ChatColor.BOLD + "Welcome", ChatColor.GRAY + "Right-click the compass to pick a server", 10, 60, 20);
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) { e.setQuitMessage(null); }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (e.getTo() != null && e.getTo().getY() < voidY) e.getPlayer().teleport(spawn);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (isCompass(e.getItem()) && e.getAction().name().startsWith("RIGHT")) {
            e.setCancelled(true);
            openMenu(e.getPlayer());
        }
    }

    // ------------------------------------------------------------------ menu

    private void openMenu(Player p) {
        MenuHolder h = new MenuHolder();
        Inventory inv = Bukkit.createInventory(h, 27, ChatColor.DARK_GRAY + "Pick a server");
        h.inv = inv;
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta(); pm.setDisplayName(" "); pane.setItemMeta(pm);
        for (int i = 0; i < 27; i++) inv.setItem(i, pane);
        ConfigurationSection servers = getConfig().getConfigurationSection("servers");
        if (servers != null) for (String id : servers.getKeys(false)) {
            ConfigurationSection s = servers.getConfigurationSection(id);
            inv.setItem(s.getInt("slot"), serverItem(id, s));
        }
        p.openInventory(inv);
    }

    private ItemStack serverItem(String id, ConfigurationSection s) {
        Material mat = Material.matchMaterial(s.getString("item", "STONE"));
        ItemStack it = new ItemStack(mat == null ? Material.STONE : mat);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName(ChatColor.translateAlternateColorCodes('&', s.getString("name", id)));
        List<String> lore = new ArrayList<>();
        for (String l : s.getStringList("lore")) lore.add(ChatColor.translateAlternateColorCodes('&', l));
        lore.add("");
        boolean up = isUp(s.getInt("port"));
        if (s.getBoolean("locked-until-open", false) && !new File(getConfig().getString("state-dir", "."), "mcc-open").exists()) {
            lore.add(ChatColor.RED + "Closed" + ChatColor.GRAY + " - opens when an event is running");
        } else if (up) {
            lore.add(ChatColor.GREEN + "Online" + ChatColor.GRAY + " - click to join");
        } else if (s.getBoolean("on-demand", true)) {
            lore.add(ChatColor.YELLOW + "Asleep" + ChatColor.GRAY + " - click to wake it (about 30 s)");
        } else {
            lore.add(ChatColor.RED + "Offline");
        }
        String v = s.getString("version-note", "");
        if (!v.isEmpty()) lore.add(ChatColor.translateAlternateColorCodes('&', v));
        lore.add(ChatColor.DARK_GRAY + "id: " + id);
        m.setLore(lore);
        it.setItemMeta(m);
        return it;
    }

    private static boolean isUp(int port) {
        try (Socket so = new Socket()) {
            so.connect(new InetSocketAddress("127.0.0.1", port), 250);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof MenuHolder) {
            e.setCancelled(true);
            if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
            ConfigurationSection servers = getConfig().getConfigurationSection("servers");
            if (servers == null) return;
            for (String id : servers.getKeys(false)) {
                if (servers.getInt(id + ".slot") == e.getSlot()) {
                    p.closeInventory();
                    p.sendMessage(ChatColor.GRAY + "Connecting...");
                    p.sendPluginMessage(this, CHANNEL, ("connect " + id).getBytes(StandardCharsets.UTF_8));
                }
            }
            return;
        }
        if (!e.getWhoClicked().isOp() || e.getWhoClicked().getGameMode() != GameMode.CREATIVE) e.setCancelled(true);
    }

    @EventHandler public void onDrag(InventoryDragEvent e) { if (e.getView().getTopInventory().getHolder() instanceof MenuHolder) e.setCancelled(true); }

    // ------------------------------------------------------------------ keep the hub tidy

    @EventHandler public void onDamage(EntityDamageEvent e) { if (e.getEntity() instanceof Player) e.setCancelled(true); }
    @EventHandler public void onFood(FoodLevelChangeEvent e) { e.setCancelled(true); }
    @EventHandler public void onDrop(PlayerDropItemEvent e) { e.setCancelled(true); }
    @EventHandler public void onSwap(PlayerSwapHandItemsEvent e) { e.setCancelled(true); }
    @EventHandler public void onBreak(BlockBreakEvent e) { if (!(e.getPlayer().isOp() && e.getPlayer().getGameMode() == GameMode.CREATIVE)) e.setCancelled(true); }
    @EventHandler public void onPlace(BlockPlaceEvent e) { if (!(e.getPlayer().isOp() && e.getPlayer().getGameMode() == GameMode.CREATIVE)) e.setCancelled(true); }
}
