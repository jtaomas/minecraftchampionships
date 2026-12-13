package net.mcnetwork.hub;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** The hub: the lobby map (or a glass box), a compass that opens the server menu, flight, and server NPCs. */
public final class NetHub extends JavaPlugin implements Listener {
    private static final String CHANNEL = "netcore:main";
    private static final int BOX = 10;          // half-size of the box (21 x 21 inside)
    private static final int HEIGHT = 7;
    private static final String NPC_TAG = "nethub_npc";
    private Location spawn;
    private boolean flight;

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
        // owner 2026-12-13: everyone may fly (double-jump) in the hub; kept on by a sweep
        flight = getConfig().getBoolean("lobby.flight", true);
        Bukkit.getScheduler().runTaskTimer(this, () -> { for (Player p : Bukkit.getOnlinePlayers()) applyFlight(p); }, 40L, 40L);
        // owner 2026-12-13: Hypixel-style NPCs in front of the purple pillars of the plaza
        Bukkit.getScheduler().runTask(this, this::spawnAllNpcs);
        // live player counts (2026-12-13): Server List Ping of every backend off the main thread every 3 s, cached;
        // the NPC labels and any open server menu are updated from the cache after each round
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, this::pingAll, 20L, 60L);
    }

    @Override
    public void onDisable() {
        removeAllNpcs();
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
        if (cmd.getName().equalsIgnoreCase("hubnpc")) return npcCommand(sender, args);
        if (!(sender instanceof Player p) || !p.isOp()) { sender.sendMessage(ChatColor.RED + "Ops only, in game."); return true; }
        Location l = p.getLocation();
        spawn = l.clone();
        getConfig().set("lobby.spawn", String.format(Locale.ROOT, "%.2f, %.2f, %.2f, %.1f, %.1f", l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch()));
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

    /** Hub flight: allowFlight for everyone in adventure/survival (creative/spectator fly anyway). */
    private void applyFlight(Player p) {
        if (!flight || !p.isOnline()) return;
        GameMode gm = p.getGameMode();
        if ((gm == GameMode.ADVENTURE || gm == GameMode.SURVIVAL) && !p.getAllowFlight()) p.setAllowFlight(true);
    }

    private void flightLater(Player p) { Bukkit.getScheduler().runTaskLater(this, () -> applyFlight(p), 2L); }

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
        applyFlight(p);
        flightLater(p);
        p.sendTitle(ChatColor.AQUA + "" + ChatColor.BOLD + "Welcome", ChatColor.GRAY + "Right-click the compass to pick a server", 10, 60, 20);
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) { e.setQuitMessage(null); lastNpcClick.remove(e.getPlayer().getUniqueId()); }
    @EventHandler(priority = EventPriority.MONITOR) public void onRespawn(PlayerRespawnEvent e) { flightLater(e.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR) public void onWorldChange(PlayerChangedWorldEvent e) { flightLater(e.getPlayer()); }
    @EventHandler(priority = EventPriority.MONITOR) public void onGameMode(PlayerGameModeChangeEvent e) { flightLater(e.getPlayer()); }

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

    private static final int HEADER_SLOT = 4;

    private void openMenu(Player p) {
        MenuHolder h = new MenuHolder();
        Inventory inv = Bukkit.createInventory(h, 27, ChatColor.DARK_GRAY + "Pick a server " + ChatColor.GRAY + "(" + networkTotal() + " online)");
        h.inv = inv;
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta(); pm.setDisplayName(" "); pane.setItemMeta(pm);
        for (int i = 0; i < 27; i++) inv.setItem(i, pane);
        fillMenu(inv);
        p.openInventory(inv);
    }

    /** Server items + the network header; called on open and again for open menus after every ping round. */
    private void fillMenu(Inventory inv) {
        ConfigurationSection servers = getConfig().getConfigurationSection("servers");
        boolean headerTaken = false;
        if (servers != null) for (String id : servers.getKeys(false)) {
            ConfigurationSection s = servers.getConfigurationSection(id);
            if (s == null) continue;
            if (s.getInt("slot") == HEADER_SLOT) headerTaken = true;
            inv.setItem(s.getInt("slot"), serverItem(id, s));
        }
        if (!headerTaken) inv.setItem(HEADER_SLOT, headerItem());
    }

    private ItemStack headerItem() {
        ItemStack it = new ItemStack(Material.NETHER_STAR);
        ItemMeta m = it.getItemMeta();
        int total = networkTotal();
        m.setDisplayName(ChatColor.AQUA + "" + ChatColor.BOLD + "MCC Network");
        m.setLore(List.of(ChatColor.GREEN + "" + total + (total == 1 ? " player" : " players") + " online now",
                ChatColor.GRAY + "Hub: " + ChatColor.WHITE + Bukkit.getOnlinePlayers().size()));
        it.setItemMeta(m);
        return it;
    }

    // ------------------------------------------------------------------ live player counts (Server List Ping)

    /** Last ping result per server id: up = port answered, online = players.online (-1 = unknown). */
    private record Ping(boolean up, int online) { }
    private final Map<String, Ping> pings = new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicBoolean pinging = new java.util.concurrent.atomic.AtomicBoolean();

    /** Hub players + every backend's players.online (servers counted only while their port answers). */
    private int networkTotal() {
        int t = Bukkit.getOnlinePlayers().size();
        for (Ping p : pings.values()) if (p.up() && p.online() > 0) t += p.online();
        return t;
    }

    /** Async: pings every configured server, then (main thread) NPC labels and open menus. */
    private void pingAll() {
        if (!pinging.compareAndSet(false, true)) return;
        try {
            Map<String, Integer> ports = new HashMap<>();
            ConfigurationSection servers = getConfig().getConfigurationSection("servers");
            if (servers != null) for (String id : servers.getKeys(false)) ports.put(id, servers.getInt(id + ".port"));
            Map<String, Ping> fresh = new HashMap<>();
            for (Map.Entry<String, Integer> e : ports.entrySet()) fresh.put(e.getKey(), ping(e.getValue()));
            pings.keySet().retainAll(fresh.keySet());
            pings.putAll(fresh);
        } finally {
            pinging.set(false);
        }
        try {
            if (isEnabled()) Bukkit.getScheduler().runTask(this, () -> { refreshNpcStatus(); refreshOpenMenus(); });
        } catch (IllegalStateException ignored) { }   // disabled meanwhile (IllegalPluginAccessException)
    }

    private void refreshOpenMenus() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            Inventory top = p.getOpenInventory().getTopInventory();
            if (top.getHolder() instanceof MenuHolder) fillMenu(top);
        }
    }

    /** Status request (handshake + status) to 127.0.0.1:port; falls back to a plain port check if the ping fails. */
    private static Ping ping(int port) {
        if (port <= 0) return new Ping(false, -1);
        try (Socket so = new Socket()) {
            so.connect(new InetSocketAddress("127.0.0.1", port), 300);
            so.setSoTimeout(700);
            java.io.DataOutputStream out = new java.io.DataOutputStream(so.getOutputStream());
            java.io.DataInputStream in = new java.io.DataInputStream(so.getInputStream());
            java.io.ByteArrayOutputStream hs = new java.io.ByteArrayOutputStream();
            java.io.DataOutputStream h = new java.io.DataOutputStream(hs);
            writeVarInt(h, 0x00);            // handshake
            writeVarInt(h, 767);             // protocol (1.21.1; any value works for a status request)
            byte[] host = "127.0.0.1".getBytes(StandardCharsets.UTF_8);
            writeVarInt(h, host.length); h.write(host);
            h.writeShort(port);
            writeVarInt(h, 1);               // next state: status
            writeVarInt(out, hs.size()); out.write(hs.toByteArray());
            out.writeByte(1); out.writeByte(0x00);   // status request
            out.flush();
            int len = readVarInt(in);
            int id = readVarInt(in);
            if (id != 0x00 || len <= 0) return new Ping(true, -1);
            int strLen = readVarInt(in);
            if (strLen <= 0 || strLen > 1 << 20) return new Ping(true, -1);
            byte[] buf = new byte[strLen];
            in.readFully(buf);
            String json = new String(buf, StandardCharsets.UTF_8);
            int online = -1;
            try {
                com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
                if (o.has("players")) online = o.getAsJsonObject("players").get("online").getAsInt();
            } catch (Exception ignored) { }
            return new Ping(true, online);
        } catch (Exception e) {
            return new Ping(isUp(port), -1);
        }
    }

    private static void writeVarInt(java.io.DataOutputStream out, int v) throws java.io.IOException {
        while ((v & ~0x7F) != 0) { out.writeByte((v & 0x7F) | 0x80); v >>>= 7; }
        out.writeByte(v);
    }

    private static int readVarInt(java.io.DataInputStream in) throws java.io.IOException {
        int v = 0, n = 0, b;
        do {
            b = in.readUnsignedByte();
            v |= (b & 0x7F) << (7 * n);
            if (++n > 5) throw new java.io.IOException("VarInt too big");
        } while ((b & 0x80) != 0);
        return v;
    }

    /** Cached ping of a server (absent before the first round: a quick port check). */
    private Ping cached(String id, int port) {
        Ping p = pings.get(id);
        return p != null ? p : new Ping(isUp(port), -1);
    }

    private enum Status { CLOSED, ONLINE, ASLEEP, OFFLINE }

    /** The menu's status logic (Closed / Online / Asleep / Offline); {@code up} = the server's port answers. */
    private Status status(ConfigurationSection s, boolean up) {
        if (s.getBoolean("locked-until-open", false) && !new File(getConfig().getString("state-dir", "."), "mcc-open").exists()) return Status.CLOSED;
        if (up) return Status.ONLINE;
        return s.getBoolean("on-demand", true) ? Status.ASLEEP : Status.OFFLINE;
    }

    private ItemStack serverItem(String id, ConfigurationSection s) {
        Material mat = Material.matchMaterial(s.getString("item", "STONE"));
        ItemStack it = new ItemStack(mat == null ? Material.STONE : mat);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName(ChatColor.translateAlternateColorCodes('&', s.getString("name", id)));
        List<String> lore = new ArrayList<>();
        for (String l : s.getStringList("lore")) lore.add(ChatColor.translateAlternateColorCodes('&', l));
        lore.add("");
        Ping ping = cached(id, s.getInt("port"));
        switch (status(s, ping.up())) {
            case CLOSED -> lore.add(ChatColor.RED + "Closed" + ChatColor.GRAY + " - opens when an event is running");
            case ONLINE -> {
                lore.add(ChatColor.GREEN + "Online" + ChatColor.GRAY + " - click to join");
                if (ping.online() >= 0) lore.add(ChatColor.GREEN + "" + ping.online() + " playing now");
            }
            case ASLEEP -> lore.add(ChatColor.YELLOW + "Asleep" + ChatColor.GRAY + " - click to wake it (about 30 s)");
            default -> lore.add(ChatColor.RED + "Offline");
        }
        String v = s.getString("version-note", "");
        if (!v.isEmpty()) lore.add(ChatColor.translateAlternateColorCodes('&', v));
        lore.add(ChatColor.DARK_GRAY + "id: " + id);
        m.setLore(lore);
        it.setItemMeta(m);
        return it;
    }

    private static boolean isUp(int port) {
        if (port <= 0) return false;
        try (Socket so = new Socket()) {
            so.connect(new InetSocketAddress("127.0.0.1", port), 250);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Sends the player to a server through the proxy (the proxy handles waking, the MCC lock and its messages). */
    private void connect(Player p, String id) {
        p.sendMessage(ChatColor.GRAY + "Connecting...");
        p.sendPluginMessage(this, CHANNEL, ("connect " + id).getBytes(StandardCharsets.UTF_8));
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
                    connect(p, id);
                }
            }
            return;
        }
        if (!e.getWhoClicked().isOp() || e.getWhoClicked().getGameMode() != GameMode.CREATIVE) e.setCancelled(true);
    }

    @EventHandler public void onDrag(InventoryDragEvent e) { if (e.getView().getTopInventory().getHolder() instanceof MenuHolder) e.setCancelled(true); }

    // ------------------------------------------------------------------ NPCs (owner 2026-12-13)
    // One player-shaped NPC per configured entry (npcs.<id>: server, x, y, z, yaw, skin, lines, show-status) with a text
    // display above it. 26.x mannequin entity when the server has it, else an armour stand with a head and leather armour.
    // NPCs are never saved with the world (non-persistent, chunks kept loaded by a plugin ticket) and anything still tagged
    // nethub_npc that is not one of the current NPCs is removed when it loads, so there are never duplicates.

    private static final class Npc {
        final String id; String server; Location loc; List<String> lines; String skin; boolean showStatus;
        UUID body, label;
        Npc(String id) { this.id = id; }
    }

    private final Map<String, Npc> npcs = new LinkedHashMap<>();
    private final Map<String, Status> npcStatus = new ConcurrentHashMap<>();
    private final Map<String, Integer> npcCount = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastNpcClick = new HashMap<>();
    private final Set<UUID> npcEntities = new HashSet<>();
    private boolean warnedFallback;

    private void loadNpcs(World w) {
        npcs.clear();
        ConfigurationSection sec = getConfig().getConfigurationSection("npcs");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(id);
            if (s == null) continue;
            Npc n = new Npc(id);
            n.server = s.getString("server", id);
            n.loc = new Location(w, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"), (float) s.getDouble("yaw", 180), 0f);
            n.lines = s.getStringList("lines");
            if (n.lines.isEmpty()) n.lines = List.of(getConfig().getString("servers." + n.server + ".name", n.server), "&7Click to join");
            n.skin = s.getString("skin", "");
            n.showStatus = s.getBoolean("show-status", true);
            npcs.put(id, n);
        }
    }

    private void spawnAllNpcs() {
        World w = Bukkit.getWorlds().get(0);
        removeAllNpcs();
        loadNpcs(w);
        for (Npc n : npcs.values()) spawnNpc(n);
        refreshNpcStatus();
        getLogger().info("NPCs: " + npcs.size() + " spawned (" + (mannequinClass() != null ? "mannequin" : "armour stand") + ")");
    }

    private void removeAllNpcs() {
        for (World w : Bukkit.getWorlds()) for (Entity e : w.getEntities()) if (e.getScoreboardTags().contains(NPC_TAG)) e.remove();
        npcEntities.clear();
        for (Npc n : npcs.values()) { n.body = null; n.label = null; }
    }

    private void despawn(Npc n) {
        for (UUID u : new UUID[]{n.body, n.label}) {
            if (u == null) continue;
            Entity e = Bukkit.getEntity(u);
            if (e != null) e.remove();
            npcEntities.remove(u);
        }
        n.body = null; n.label = null;
        // stragglers with this NPC's tag (e.g. from before a restart)
        String tag = NPC_TAG + "_" + n.id;
        for (Entity e : n.loc.getWorld().getEntities()) if (e.getScoreboardTags().contains(tag)) e.remove();
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends Entity> mannequinClass() {
        try { return (Class<? extends Entity>) Class.forName("org.bukkit.entity.Mannequin"); } catch (Throwable t) { return null; }
    }

    private void spawnNpc(Npc n) {
        despawn(n);
        World w = n.loc.getWorld();
        int cx = n.loc.getBlockX() >> 4, cz = n.loc.getBlockZ() >> 4;
        w.getChunkAt(cx, cz);                 // load now
        w.addPluginChunkTicket(cx, cz, this);  // and keep loaded while the hub runs (NPCs are not saved)
        String tag = NPC_TAG + "_" + n.id;
        Entity body = null;
        Class<? extends Entity> mc = mannequinClass();
        if (mc != null) {
            try {
                body = w.spawn(n.loc, mc);
                setupMannequin(body, n.skin);
            } catch (Throwable t) {
                getLogger().warning("mannequin NPC failed (" + t + "), using an armour stand");
                if (body != null) body.remove();
                body = null;
            }
        }
        if (body == null) {
            if (!warnedFallback) { warnedFallback = true; getLogger().info("NPCs use armour stands (no mannequin entity on this server)"); }
            body = spawnArmorStand(n);
        }
        body.addScoreboardTag(NPC_TAG);
        body.addScoreboardTag(tag);
        body.setInvulnerable(true);
        body.setGravity(false);
        body.setSilent(true);
        body.setPersistent(false);
        body.setRotation(n.loc.getYaw(), 0f);
        if (body instanceof LivingEntity le) {
            le.setCollidable(false);
            le.setRemoveWhenFarAway(false);
            try { le.setBodyYaw(n.loc.getYaw()); } catch (Throwable ignored) { }
        }
        n.body = body.getUniqueId();
        npcEntities.add(n.body);

        double h = body instanceof ArmorStand ? 2.0 : 1.95;
        TextDisplay td = w.spawn(n.loc.clone().add(0, h, 0), TextDisplay.class);
        td.addScoreboardTag(NPC_TAG);
        td.addScoreboardTag(tag);
        td.setPersistent(false);
        td.setBillboard(Display.Billboard.CENTER);
        td.setShadowed(true);
        td.setDefaultBackground(false);
        td.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
        td.setAlignment(TextDisplay.TextAlignment.CENTER);
        n.label = td.getUniqueId();
        npcEntities.add(n.label);
        updateLabel(n);
    }

    /** Mannequin setup through reflection (the plugin is compiled against the 1.21.1 API, which has no Mannequin). */
    private void setupMannequin(Entity m, String skin) throws Exception {
        Class<?> c = mannequinClass();
        c.getMethod("setImmovable", boolean.class).invoke(m, true);
        Class<?> comp = Class.forName("net.kyori.adventure.text.Component");
        c.getMethod("setDescription", comp).invoke(m, (Object) null);   // hide the "NPC" line under the name
        if (skin != null && !skin.isBlank()) {
            try {
                Class<?> rp = Class.forName("io.papermc.paper.datacomponent.item.ResolvableProfile");
                Class<?> rb = Class.forName("io.papermc.paper.datacomponent.item.ResolvableProfile$Builder");
                Object b = rp.getMethod("resolvableProfile").invoke(null);
                rb.getMethod("name", String.class).invoke(b, skin.trim());
                Method build = Class.forName("io.papermc.paper.datacomponent.DataComponentBuilder").getMethod("build");
                c.getMethod("setProfile", rp).invoke(m, build.invoke(b));
            } catch (Throwable t) {
                getLogger().warning("NPC skin '" + skin + "' not set: " + t);
            }
        }
    }

    private ArmorStand spawnArmorStand(Npc n) {
        ArmorStand a = n.loc.getWorld().spawn(n.loc, ArmorStand.class);
        a.setBasePlate(false);
        a.setArms(true);
        a.setCanPickupItems(false);
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (n.skin != null && !n.skin.isBlank()) {
            try {
                org.bukkit.inventory.meta.SkullMeta sm = (org.bukkit.inventory.meta.SkullMeta) head.getItemMeta();
                sm.setOwningPlayer(Bukkit.getOfflinePlayer(n.skin.trim()));
                head.setItemMeta(sm);
            } catch (Throwable ignored) { }
        }
        Color col = switch (n.server) {
            case "mcmonday" -> Color.YELLOW;
            case "practice" -> Color.AQUA;
            case "mcc" -> Color.ORANGE;
            case "smp" -> Color.LIME;
            default -> Color.PURPLE;
        };
        a.getEquipment().setHelmet(head);
        a.getEquipment().setChestplate(leather(Material.LEATHER_CHESTPLATE, col));
        a.getEquipment().setLeggings(leather(Material.LEATHER_LEGGINGS, col));
        a.getEquipment().setBoots(leather(Material.LEATHER_BOOTS, col));
        for (EquipmentSlot s : EquipmentSlot.values()) {
            try { a.addEquipmentLock(s, ArmorStand.LockType.REMOVING_OR_CHANGING); } catch (Throwable ignored) { }
        }
        return a;
    }

    private static ItemStack leather(Material m, Color c) {
        ItemStack it = new ItemStack(m);
        LeatherArmorMeta lm = (LeatherArmorMeta) it.getItemMeta();
        lm.setColor(c);
        it.setItemMeta(lm);
        return it;
    }

    private void updateLabel(Npc n) {
        if (n.label == null) return;
        Entity e = Bukkit.getEntity(n.label);
        if (!(e instanceof TextDisplay td)) return;
        StringBuilder sb = new StringBuilder();
        for (String l : n.lines) { if (sb.length() > 0) sb.append('\n'); sb.append(ChatColor.translateAlternateColorCodes('&', l)); }
        Status st = npcStatus.get(n.server);
        if (n.showStatus && st != null) {
            sb.append('\n').append(switch (st) {
                case ONLINE -> {
                    Integer c = npcCount.get(n.server);
                    yield ChatColor.GREEN + "● Online" + (c != null && c >= 0 ? " · " + c + " playing" : "");
                }
                case ASLEEP -> ChatColor.YELLOW + "● Asleep " + ChatColor.GRAY + "(click to wake it, ~30 s)";
                case CLOSED -> ChatColor.RED + "● Closed " + ChatColor.GRAY + "(opens when an event is running)";
                default -> ChatColor.RED + "● Offline";
            });
        }
        String text = sb.toString();
        td.text(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().deserialize(text));
    }

    /**
     * Main thread, after every ping round (every 3 s) and on spawn: status + player count from the ping cache, labels
     * updated and killed NPCs put back. Before the first ping round the status is left unknown (no status line).
     */
    private void refreshNpcStatus() {
        if (npcs.isEmpty()) return;
        for (Npc n : npcs.values()) {
            ConfigurationSection s = getConfig().getConfigurationSection("servers." + n.server);
            Ping ping = pings.get(n.server);
            if (s != null && ping != null) { npcStatus.put(n.server, status(s, ping.up())); npcCount.put(n.server, ping.online()); }
        }
        for (Npc n : npcs.values()) {
            Entity b = n.body == null ? null : Bukkit.getEntity(n.body), l = n.label == null ? null : Bukkit.getEntity(n.label);
            if (b == null || !b.isValid() || l == null || !l.isValid()) spawnNpc(n);
            else updateLabel(n);
        }
    }

    private Npc npcOf(Entity e) {
        if (e == null || !e.getScoreboardTags().contains(NPC_TAG)) return null;
        for (Npc n : npcs.values()) if (e.getUniqueId().equals(n.body) || e.getUniqueId().equals(n.label)) return n;
        return null;
    }

    private void clickNpc(Player p, Npc n) {
        long now = System.currentTimeMillis();
        Long last = lastNpcClick.get(p.getUniqueId());
        if (last != null && now - last < 1000) return;
        lastNpcClick.put(p.getUniqueId(), now);
        connect(p, n.server);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onNpcInteract(PlayerInteractEntityEvent e) {
        if (!e.getRightClicked().getScoreboardTags().contains(NPC_TAG)) return;
        e.setCancelled(true);
        Npc n = npcOf(e.getRightClicked());
        if (n != null && e.getHand() == EquipmentSlot.HAND) clickNpc(e.getPlayer(), n);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onNpcInteractAt(PlayerInteractAtEntityEvent e) {
        if (!e.getRightClicked().getScoreboardTags().contains(NPC_TAG)) return;
        e.setCancelled(true);
        Npc n = npcOf(e.getRightClicked());
        if (n != null && e.getHand() == EquipmentSlot.HAND) clickNpc(e.getPlayer(), n);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onNpcAttack(io.papermc.paper.event.player.PrePlayerAttackEntityEvent e) {
        if (!e.getAttacked().getScoreboardTags().contains(NPC_TAG)) return;
        e.setCancelled(true);
        Npc n = npcOf(e.getAttacked());
        if (n != null) clickNpc(e.getPlayer(), n);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onNpcHit(EntityDamageByEntityEvent e) {
        if (!e.getEntity().getScoreboardTags().contains(NPC_TAG)) return;
        e.setCancelled(true);
        Npc n = npcOf(e.getEntity());
        if (n != null && e.getDamager() instanceof Player p) clickNpc(p, n);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onNpcArmorStand(PlayerArmorStandManipulateEvent e) {
        if (e.getRightClicked().getScoreboardTags().contains(NPC_TAG)) e.setCancelled(true);
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) if (en.getScoreboardTags().contains(NPC_TAG) && !npcEntities.contains(en.getUniqueId())) en.remove();
    }

    private boolean npcCommand(org.bukkit.command.CommandSender sender, String[] args) {
        if (!sender.isOp()) { sender.sendMessage(ChatColor.RED + "Ops only."); return true; }
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";
        if (sub.equals("respawn") || sub.equals("reload")) {
            reloadConfig();
            flight = getConfig().getBoolean("lobby.flight", true);
            spawnAllNpcs();
            sender.sendMessage(ChatColor.GREEN + "Config reloaded, " + npcs.size() + " NPCs respawned.");
            return true;
        }
        if (sub.equals("list")) {
            for (Npc n : npcs.values()) sender.sendMessage(ChatColor.YELLOW + n.id + ChatColor.GRAY + " -> " + n.server + String.format(Locale.ROOT, " at %.2f, %.2f, %.2f yaw %.1f", n.loc.getX(), n.loc.getY(), n.loc.getZ(), n.loc.getYaw()));
            return true;
        }
        if (sub.equals("set") && args.length >= 2) {
            if (!(sender instanceof Player p)) { sender.sendMessage(ChatColor.RED + "In game only."); return true; }
            String server = args[1].toLowerCase(Locale.ROOT);
            String id = null;
            for (Npc n : npcs.values()) if (n.server.equalsIgnoreCase(server) || n.id.equalsIgnoreCase(server)) { id = n.id; break; }
            if (id == null) {
                if (getConfig().getConfigurationSection("servers." + server) == null) { sender.sendMessage(ChatColor.RED + "Unknown server " + server + "."); return true; }
                id = server;
                getConfig().set("npcs." + id + ".server", server);
                getConfig().set("npcs." + id + ".lines", List.of(getConfig().getString("servers." + server + ".name", server), "&7Click to join"));
            }
            Location l = p.getLocation();
            String path = "npcs." + id + ".";
            getConfig().set(path + "x", round(l.getX()));
            getConfig().set(path + "y", round(l.getY()));
            getConfig().set(path + "z", round(l.getZ()));
            getConfig().set(path + "yaw", round(l.getYaw()));
            saveConfig();
            loadNpcs(p.getWorld());
            Npc n = npcs.get(id);
            if (n != null) spawnNpc(n);
            refreshNpcStatus();
            p.sendMessage(ChatColor.GREEN + "NPC " + id + " (-> " + server + ") moved here, facing where you face. Saved.");
            return true;
        }
        sender.sendMessage(ChatColor.GRAY + "/hubnpc set <server>" + ChatColor.DARK_GRAY + " - move that NPC to where you stand (faces your direction)");
        sender.sendMessage(ChatColor.GRAY + "/hubnpc list" + ChatColor.DARK_GRAY + " - NPC positions");
        sender.sendMessage(ChatColor.GRAY + "/hubnpc respawn" + ChatColor.DARK_GRAY + " - reload config.yml and respawn all NPCs");
        return true;
    }

    private static double round(double v) { return Math.round(v * 100.0) / 100.0; }

    @Override
    public List<String> onTabComplete(org.bukkit.command.CommandSender sender, org.bukkit.command.Command cmd, String alias, String[] args) {
        if (!cmd.getName().equalsIgnoreCase("hubnpc")) return List.of();
        if (args.length == 1) return List.of("set", "list", "respawn");
        if (args.length == 2 && args[0].equalsIgnoreCase("set")) {
            ConfigurationSection s = getConfig().getConfigurationSection("servers");
            return s == null ? List.of() : new ArrayList<>(s.getKeys(false));
        }
        return List.of();
    }

    // ------------------------------------------------------------------ keep the hub tidy

    @EventHandler public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player || e.getEntity().getScoreboardTags().contains(NPC_TAG)) e.setCancelled(true);
    }
    @EventHandler public void onFood(FoodLevelChangeEvent e) { e.setCancelled(true); }
    @EventHandler public void onDrop(PlayerDropItemEvent e) { e.setCancelled(true); }
    @EventHandler public void onSwap(PlayerSwapHandItemsEvent e) { e.setCancelled(true); }
    @EventHandler public void onBreak(BlockBreakEvent e) { if (!(e.getPlayer().isOp() && e.getPlayer().getGameMode() == GameMode.CREATIVE)) e.setCancelled(true); }
    @EventHandler public void onPlace(BlockPlaceEvent e) { if (!(e.getPlayer().isOp() && e.getPlayer().getGameMode() == GameMode.CREATIVE)) e.setCancelled(true); }
}
