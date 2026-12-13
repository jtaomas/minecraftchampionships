package net.mcnetwork.practice;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;

import java.util.*;

/**
 * MCC practice server core: the lobby, the practice menu (compass), who is in which mode, and shared helpers.
 * Modes are separate plugins that depend on this one and call {@link #register(PracticeMode)} in onEnable.
 */
public final class PracticeCore extends JavaPlugin implements Listener {
    private static PracticeCore instance;
    private final Map<String, PracticeMode> modes = new LinkedHashMap<>();
    private final Map<UUID, PracticeMode> current = new HashMap<>();
    private Location lobby;

    public static PracticeCore get() { return instance; }

    // ------------------------------------------------------------------ API for modes

    public void register(PracticeMode m) { modes.put(m.id(), m); getLogger().info("Practice mode registered: " + m.id()); }
    public Collection<PracticeMode> modes() { return Collections.unmodifiableCollection(modes.values()); }
    public PracticeMode modeOf(Player p) { return current.get(p.getUniqueId()); }
    public boolean inLobby(Player p) { return !current.containsKey(p.getUniqueId()); }
    public Location lobbySpawn() { return lobby.clone(); }

    /** Marks the player as being in this mode (leaving any previous mode first) and resets them. The mode then teleports/equips them. */
    public void enter(Player p, PracticeMode m) {
        PracticeMode old = current.remove(p.getUniqueId());
        if (old != null) safeLeave(old, p);
        current.put(p.getUniqueId(), m);
        reset(p, GameMode.ADVENTURE);
    }

    /** Back to the practice lobby (the current mode cleans up first). */
    public void toLobby(Player p) {
        PracticeMode old = current.remove(p.getUniqueId());
        if (old != null) safeLeave(old, p);
        reset(p, GameMode.ADVENTURE);
        p.teleport(lobby);
        giveLobbyItems(p);
    }

    /** Clears inventory, effects, health, flight, glowing, visibility... and sets the game mode. */
    public void reset(Player p, GameMode gm) {
        if (p.isInsideVehicle()) p.leaveVehicle();
        p.closeInventory();
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        p.getInventory().setItemInOffHand(null);
        p.setItemOnCursor(null);
        for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        p.setGameMode(gm);
        var maxHp = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        if (maxHp != null) { maxHp.setBaseValue(20.0); p.setHealth(20.0); }
        p.setFoodLevel(20); p.setSaturation(5f); p.setExhaustion(0f);
        p.setFireTicks(0); p.setFallDistance(0f); p.setFreezeTicks(0);
        p.setLevel(0); p.setExp(0f);
        p.setAllowFlight(false); p.setFlying(false);
        p.setGlowing(false); p.setInvisible(false); p.setCollidable(true);
        p.setVelocity(new org.bukkit.util.Vector());
        showEveryone(p);
    }

    /** Undo any hideEntity/hidePlayer a mode did, both ways. */
    public void showEveryone(Player p) {
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (o == p) continue;
            p.showPlayer(this, o);
            o.showPlayer(this, p);
        }
    }

    /** The "Back to lobby" item; modes put it in a hotbar slot (right-click = back to the practice lobby). */
    public ItemStack leaveItem() {
        return Menu.item(Material.RED_BED, "&c&lBack to lobby &7(right-click)", "&7Leave this practice mode.");
    }

    public boolean isLeaveItem(ItemStack it) {
        return it != null && it.getType() == Material.RED_BED && it.hasItemMeta() && it.getItemMeta().getDisplayName().contains("Back to lobby");
    }

    /** Loads (or creates) an empty void world for a mode. */
    public World voidWorld(String name) {
        World w = Bukkit.getWorld(name);
        if (w != null) return w;
        w = new WorldCreator(name).generator(new VoidGenerator()).generateStructures(false).createWorld();
        tidyRules(w);
        return w;
    }

    /** Daylight, no weather, no mobs, no advancement spam: what every practice world wants. */
    public static void tidyRules(World w) {
        w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        w.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        w.setGameRule(GameRule.DO_FIRE_TICK, false);
        w.setGameRule(GameRule.MOB_GRIEFING, false);
        w.setGameRule(GameRule.KEEP_INVENTORY, true);
        w.setGameRule(GameRule.SHOW_DEATH_MESSAGES, false);
        w.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
        w.setTime(6000);
        w.setStorm(false);
        w.setThundering(false);
    }

    public void openPracticeMenu(Player p) {
        Menu m = new Menu(ChatColor.DARK_GRAY + "MCC Practice", 3);
        for (PracticeMode mode : modes.values()) {
            List<String> lore = new ArrayList<>(mode.description());
            lore.add("");
            lore.add("&eClick to open");
            m.button(mode.menuSlot(), Menu.item(mode.icon(), "&b&l" + mode.displayName(), lore), e -> {
                p.closeInventory();
                mode.open(p);
            });
        }
        m.fill(Material.GRAY_STAINED_GLASS_PANE).open(p);
    }

    // ------------------------------------------------------------------ lobby

    @Override
    public void onEnable() {
        instance = this;
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getPluginManager().registerEvents(new Menu.Clicks(), this);
        World w = Bukkit.getWorlds().get(0);
        tidyRules(w);
        buildLobby(w);
    }

    @Override
    public void onDisable() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            PracticeMode m = current.remove(p.getUniqueId());
            if (m != null) safeLeave(m, p);
        }
    }

    private void safeLeave(PracticeMode m, Player p) {
        try { m.onLeave(p); } catch (Throwable t) { getLogger().warning("Mode " + m.id() + " failed to clean up for " + p.getName() + ": " + t); }
    }

    private void buildLobby(World w) {
        int y = 100, r = 14;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d > r + 0.5) continue;
            Material m = d > r - 1.5 ? Material.CYAN_TERRACOTTA : ((x + z) % 2 == 0 ? Material.LIGHT_GRAY_CONCRETE : Material.WHITE_CONCRETE);
            if (x == 0 && z == 0) m = Material.SEA_LANTERN;
            set(w, x, y, z, m);
            if (d > r - 0.5) set(w, x, y + 1, z, Material.CYAN_STAINED_GLASS);
        }
        lobby = new Location(w, 0.5, y + 1, 0.5, 0f, 0f);
        w.setSpawnLocation(lobby);
    }

    private static void set(World w, int x, int y, int z, Material m) {
        Block b = w.getBlockAt(x, y, z);
        if (b.getType() != m) b.setType(m, false);
    }

    private ItemStack menuItem() {
        return Menu.item(Material.COMPASS, "&a&lPractice Menu &7(right-click)", "&7Pick something to practise.");
    }

    private void giveLobbyItems(Player p) {
        p.getInventory().setItem(4, menuItem());
        p.getInventory().setHeldItemSlot(4);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        e.setJoinMessage(null);
        Player p = e.getPlayer();
        toLobby(p);
        p.sendTitle(Menu.color("&b&lMCC Practice"), Menu.color("&7Right-click the compass to start"), 10, 50, 15);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        e.setQuitMessage(null);
        PracticeMode m = current.remove(e.getPlayer().getUniqueId());
        if (m != null) safeLeave(m, e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (!e.getAction().name().startsWith("RIGHT")) return;
        ItemStack it = e.getItem();
        if (isLeaveItem(it)) { e.setCancelled(true); toLobby(e.getPlayer()); return; }
        if (it != null && it.getType() == Material.COMPASS && it.hasItemMeta() && it.getItemMeta().getDisplayName().contains("Practice Menu")) {
            e.setCancelled(true);
            openPracticeMenu(e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        if (isLeaveItem(e.getPlayer().getInventory().getItemInMainHand())) { e.setCancelled(true); toLobby(e.getPlayer()); }
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        if (!(s instanceof Player p)) { s.sendMessage("Players only."); return true; }
        if (cmd.getName().equalsIgnoreCase("practice")) openPracticeMenu(p); else toLobby(p);
        return true;
    }

    // lobby rules: only while not in a mode (modes handle their own worlds)
    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) { if (e.getEntity() instanceof Player p && inLobby(p)) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) { if (e.getEntity() instanceof Player p && inLobby(p)) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) { if (inLobby(e.getPlayer()) || isLeaveItem(e.getItemDrop().getItemStack())) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) { if (inLobby(e.getPlayer()) && !builder(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) { if (inLobby(e.getPlayer()) && !builder(e.getPlayer())) e.setCancelled(true); }
    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (e.getTo() != null && inLobby(e.getPlayer()) && e.getTo().getWorld() == lobby.getWorld() && e.getTo().getY() < 80) e.getPlayer().teleport(lobby);
    }
    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        if (inLobby(e.getPlayer())) { e.setRespawnLocation(lobby); Bukkit.getScheduler().runTask(this, () -> giveLobbyItems(e.getPlayer())); }
    }

    private static boolean builder(Player p) { return p.isOp() && p.getGameMode() == GameMode.CREATIVE; }

    /** Sends a coloured action-bar message. */
    public static void actionBar(Player p, String msg) {
        p.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR, net.md_5.bungee.api.chat.TextComponent.fromLegacyText(Menu.color(msg)));
    }

    /** Formats milliseconds as m:ss.mmm. */
    public static String time(long ms) {
        return String.format(Locale.ROOT, "%d:%02d.%03d", ms / 60000, (ms / 1000) % 60, ms % 1000);
    }

    @SuppressWarnings("unused") private static void unused(Entity e) { }
}
