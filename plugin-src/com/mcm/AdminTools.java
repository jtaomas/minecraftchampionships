package com.mcm;

import com.mcm.api.McmApi;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.UUID;
import java.util.List;

/**
 * The ops-only "Admin Tools" feather and its chest menus (fast test, skip wait, skip round, maps, shortcuts).
 * The feather is identified only by a PersistentDataContainer tag, never by name. owner 2026-12-01: ops have ONE copy,
 * put in inventory slot 17 (top-right) when missing (it never overwrites a game item). It can be moved around the
 * player's own inventory like any item; during a game it is kept out of the hotbar. Only right-clicking it while held
 * opens the menu (clicking it in the inventory just picks it up). Everyone else (and de-opped players) have it removed.
 * Every button runs the same code path as the matching /mcm command.
 */
final class AdminTools implements Listener {
    static final int HOTBAR_SLOT = 8;   // lobby uses 0 (team wool) and 4 (compass)
    static final int INV_SLOT = 17;     // top-right of the main inventory
    private static NamespacedKey KEY;

    private final MinecraftMondayPlugin plugin;
    private BukkitTask syncTask;

    AdminTools(MinecraftMondayPlugin plugin) {
        this.plugin = plugin;
        KEY = new NamespacedKey(plugin, "admin_tool");
    }

    void enable() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        syncTask = Bukkit.getScheduler().runTaskTimer(plugin, this::syncAll, 20L, 10L);
    }

    void disable() {
        if (syncTask != null) { syncTask.cancel(); syncTask = null; }
        HandlerList.unregisterAll(this);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu) p.closeInventory();
        }
    }

    // ------------------------------------------------------------------ item

    static boolean isTool(ItemStack is) {
        if (KEY == null || is == null || is.getType() != Material.FEATHER || !is.hasItemMeta()) return false;
        ItemMeta m = is.getItemMeta();
        return m != null && m.getPersistentDataContainer().has(KEY, PersistentDataType.BYTE);
    }

    private static ItemStack makeTool() {
        ItemStack is = new ItemStack(Material.FEATHER);
        ItemMeta m = is.getItemMeta();
        m.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Admin Tools " + ChatColor.GRAY + "(Right-Click)");
        m.setLore(List.of(ChatColor.GRAY + "Fast test, skip wait, skip round, maps,",
                ChatColor.GRAY + "start/stop games, lobbies. Ops only.",
                ChatColor.DARK_GRAY + "Right-click while holding it, or /mcm tools"));
        m.addItemFlags(ItemFlag.values());
        m.getPersistentDataContainer().set(KEY, PersistentDataType.BYTE, (byte) 1);
        is.setItemMeta(m);
        return is;
    }

    private boolean shouldHave(Player p) { return p.isOp() && plugin.adminToolsItemEnabled(); }

    private void syncAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            try { sync(p); } catch (Throwable ignored) { }
        }
    }

    /**
     * Keep exactly the allowed copies for ops; strip it from everyone else. Its own LOWEST-priority interact handler
     * cancels the click before any game sees it. Games listed in admin-tools-hidden-in-games: no copy at all.
     */
    private void sync(Player p) {
        PlayerInventory inv = p.getInventory();
        boolean allowed = shouldHave(p) && !plugin.toolHiddenForRunningGame();
        boolean ownView = p.getOpenInventory().getTopInventory().getType() == org.bukkit.event.inventory.InventoryType.CRAFTING;
        // A copy on the cursor while the player is moving it in their own inventory counts as their copy.
        boolean onCursor = isTool(p.getItemOnCursor());
        if (onCursor && !(allowed && ownView)) { p.setItemOnCursor(null); onCursor = false; }
        boolean inGame = plugin.anyGameRunning();
        ItemStack[] contents = inv.getContents();
        int keep = -1;
        if (!onCursor && allowed) {
            // owner 2026-12-01: wherever the op put it (storage or hotbar, in games too); it only opens on a right-click
            for (int i = 9; i < 36 && keep < 0; i++) if (isTool(contents[i])) keep = i;
            for (int i = 0; i < 9 && keep < 0; i++) if (isTool(contents[i])) keep = i;
        }
        boolean hadHotbarCopy = false;
        for (int i = 0; i < contents.length; i++) {
            if (!isTool(contents[i]) || i == keep) continue;
            if (i < 9) hadHotbarCopy = true;
            inv.setItem(i, null);
        }
        if (!allowed || onCursor) return;
        if (keep >= 0) {
            if (contents[keep].getAmount() != 1) contents[keep].setAmount(1);
            return;
        }
        int slot = isEmpty(inv.getItem(INV_SLOT)) ? INV_SLOT : firstEmpty(inv, 9, 36);
        if (slot >= 0) inv.setItem(slot, makeTool());
        else if (hadHotbarCopy && !inGame) { /* no free storage slot: nothing to do */ }
    }

    private static int firstEmpty(PlayerInventory inv, int from, int to) {
        for (int i = to - 1; i >= from; i--) if (isEmpty(inv.getItem(i))) return i;   // from the right end: away from game items
        return -1;
    }

    private static boolean isEmpty(ItemStack is) { return is == null || is.getType() == Material.AIR || is.getAmount() <= 0; }

    // ------------------------------------------------------------------ protection + opening

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent e) {
        if (!isTool(e.getItem())) return;
        e.setCancelled(true);
        e.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        e.setUseInteractedBlock(org.bukkit.event.Event.Result.DENY);
        if (e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) {
            if (e.getHand() == org.bukkit.inventory.EquipmentSlot.HAND) openLater(e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        ItemStack hand = e.getPlayer().getInventory().getItem(e.getHand());
        if (!isTool(hand)) return;
        e.setCancelled(true);
        if (e.getHand() == org.bukkit.inventory.EquipmentSlot.HAND) openLater(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent e) {
        if (isTool(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (isTool(e.getMainHandItem()) || isTool(e.getOffHandItem())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent e) {
        if (isTool(e.getItemInHand())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        e.getDrops().removeIf(AdminTools::isTool);
        e.getItemsToKeep().removeIf(AdminTools::isTool);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onItemSpawn(ItemSpawnEvent e) {
        Item it = e.getEntity();
        if (isTool(it.getItemStack())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) sync(p); });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent e) {
        if (!isTool(e.getOldCursor()) && !isTool(e.getCursor())) return;
        boolean ownView = e.getView().getTopInventory().getType() == org.bukkit.event.inventory.InventoryType.CRAFTING;
        boolean ok = ownView;
        for (int raw : e.getRawSlots()) if (raw < 9 || raw >= 45) ok = false;
        if (!ok) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        Inventory top = e.getView().getTopInventory();
        if (top.getHolder() instanceof Menu menu) {
            e.setCancelled(true);
            if (e.getClickedInventory() == top && p.isOp()) {
                int slot = e.getRawSlot();
                boolean right = e.isRightClick();
                boolean shift = e.isShiftClick();
                Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) { lastShift = shift; menuClick(p, menu, slot, right); } });
            }
            return;
        }
        boolean involves = isTool(e.getCurrentItem()) || isTool(e.getCursor());
        if (!involves && e.getClick() == ClickType.NUMBER_KEY && e.getHotbarButton() >= 0) {
            involves = isTool(p.getInventory().getItem(e.getHotbarButton()));
        }
        if (!involves && (e.getClick() == ClickType.SWAP_OFFHAND || e.getAction() == InventoryAction.HOTBAR_SWAP)) {
            involves = isTool(p.getInventory().getItemInOffHand());
        }
        if (!involves) return;
        // owner 2026-12-01: it moves like a normal item inside the player's own inventory (no menu on click).
        // Not allowed: other containers, the crafting grid, armour/offhand slots, the offhand key, dropping.
        boolean ownView = top.getType() == org.bukkit.event.inventory.InventoryType.CRAFTING;
        int raw = e.getRawSlot();
        boolean badSlot = raw < 9 || raw >= 45;   // CRAFTING view: 0-4 crafting, 5-8 armour, 45 offhand, outside = -999
        boolean badClick = e.getClick() == ClickType.SWAP_OFFHAND || e.getClick() == ClickType.DROP
                || e.getClick() == ClickType.CONTROL_DROP || e.getClick() == ClickType.DOUBLE_CLICK
                || e.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY && !ownView;
        if (!ownView || badSlot || badClick) e.setCancelled(true);
    }

    /**
     * Owner 2026-12-01: games that lock the inventory must not pin the feather. A click in the player's own inventory
     * that only moves the feather to or from an empty slot (or picks it up / puts it down) is allowed again.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClickAllowTool(InventoryClickEvent e) {
        if (!e.isCancelled() || !(e.getWhoClicked() instanceof Player p)) return;
        Inventory top = e.getView().getTopInventory();
        if (top.getHolder() instanceof Menu || top.getType() != org.bukkit.event.inventory.InventoryType.CRAFTING) return;
        int raw = e.getRawSlot();
        if (raw < 9 || raw >= 45) return;
        ItemStack cur = e.getCurrentItem(), cursor = e.getCursor();
        ClickType c = e.getClick();
        boolean ok;
        if (c == ClickType.LEFT || c == ClickType.RIGHT) {
            ok = (isTool(cur) && isEmpty(cursor)) || (isTool(cursor) && isEmpty(cur));
        } else if (c == ClickType.NUMBER_KEY && e.getHotbarButton() >= 0) {
            ItemStack hb = p.getInventory().getItem(e.getHotbarButton());
            ok = (isTool(cur) && isEmpty(hb)) || (isTool(hb) && isEmpty(cur));
        } else ok = false;
        if (ok) e.setCancelled(false);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDragAllowTool(InventoryDragEvent e) {
        if (!e.isCancelled() || !isTool(e.getOldCursor())) return;
        if (e.getView().getTopInventory().getType() != org.bukkit.event.inventory.InventoryType.CRAFTING) return;
        for (int raw : e.getRawSlots()) if (raw < 9 || raw >= 45) return;
        if (e.getRawSlots().size() == 1) e.setCancelled(false);
    }

    // ------------------------------------------------------------------ menus

    private enum Kind { MAIN, START_PICK, MAP_GAME_PICK, MAPS, MOVE_PLAYER, MOVE_UNTEAMED, MOVE_TEAM, BOOST }

    private static final class Menu implements InventoryHolder {
        final Kind kind;
        final String gameId;
        final List<String> ids = new ArrayList<>();
        final java.util.Map<Integer, String> slots = new java.util.HashMap<>();   // slot -> player name / team id
        Inventory inv;
        Menu(Kind kind, String gameId) { this.kind = kind; this.gameId = gameId; }
        @Override public Inventory getInventory() { return inv; }
    }

    private boolean lastShift;

    private static final String T_MAIN = ChatColor.DARK_RED + "" + ChatColor.BOLD + "Admin Tools";
    private static final int BACK_SLOT = 49;

    private void openLater(Player p) {
        Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline() && p.isOp()) openMain(p); });
    }

    private static ItemStack button(Material m, String name, String... lore) {
        ItemStack is = new ItemStack(m);
        ItemMeta im = is.getItemMeta();
        im.setDisplayName(name);
        List<String> l = new ArrayList<>();
        for (String s : lore) if (s != null && !s.isEmpty()) l.add(s);
        im.setLore(l);
        im.addItemFlags(ItemFlag.values());
        is.setItemMeta(im);
        return is;
    }

    void openMain(Player p) {
        if (!p.isOp()) { p.sendMessage(ChatColor.RED + "Only tournament admins (OPs) can use the Admin Tools."); return; }
        Menu m = new Menu(Kind.MAIN, null);
        Inventory inv = Bukkit.createInventory(m, 36, T_MAIN);
        m.inv = inv;
        boolean fast = McmApi.isFastTest();
        String running = plugin.runningGameId();
        String wait = plugin.pendingWaitDescription();
        inv.setItem(4, button(Material.PAPER, ChatColor.WHITE + "" + ChatColor.BOLD + "Status",
                ChatColor.GRAY + "Game: " + ChatColor.WHITE + (running == null ? "none (lobby)" : McmApi.displayName(running)),
                ChatColor.GRAY + "Waiting on: " + ChatColor.WHITE + (wait == null ? "nothing" : wait),
                ChatColor.GRAY + "Fast test: " + (fast ? ChatColor.GREEN + "ON" : ChatColor.RED + "OFF")));
        inv.setItem(10, button(fast ? Material.LIME_DYE : Material.GRAY_DYE,
                ChatColor.AQUA + "" + ChatColor.BOLD + "Fast test: " + (fast ? ChatColor.GREEN + "ON" : ChatColor.RED + "OFF"),
                ChatColor.GRAY + "Cuts every countdown, vote, intermission and", ChatColor.GRAY + "results wait to 1 s. Saved across restarts.",
                ChatColor.YELLOW + "Click to turn " + (fast ? "OFF" : "ON") + ChatColor.DARK_GRAY + "  (/mcm fast)"));
        inv.setItem(11, button(Material.CLOCK, ChatColor.GREEN + "" + ChatColor.BOLD + "Skip wait",
                ChatColor.GRAY + "Finish the briefing / countdown / vote /", ChatColor.GRAY + "intermission / reveal running right now.",
                ChatColor.DARK_GRAY + "/mcm skipwait"));
        inv.setItem(12, button(Material.SPECTRAL_ARROW, ChatColor.GOLD + "" + ChatColor.BOLD + "Skip round / map",
                ChatColor.GRAY + "End only the current round or map (no coins)", ChatColor.GRAY + "and go on to the next one.",
                ChatColor.DARK_GRAY + "/mcm skip"));
        inv.setItem(13, button(Material.FILLED_MAP, ChatColor.AQUA + "" + ChatColor.BOLD + "Maps",
                ChatColor.GRAY + "Pick the map the next round uses.",
                ChatColor.GRAY + (running == null ? "No game running: pick a game first." : "Game: " + McmApi.displayName(running)),
                ChatColor.DARK_GRAY + "/mcm map"));
        inv.setItem(14, button(Material.ARROW, ChatColor.GOLD + "" + ChatColor.BOLD + "Skip whole game",
                ChatColor.GRAY + "End the entire current game/event and", ChatColor.GRAY + "advance the championship.",
                ChatColor.DARK_GRAY + "/mcm next"));
        inv.setItem(15, button(Material.NETHER_STAR, ChatColor.YELLOW + "" + ChatColor.BOLD + "Start a game",
                ChatColor.GRAY + "Play one game on its own (stops the current one).", ChatColor.DARK_GRAY + "/mcm play <game>"));
        inv.setItem(16, button(Material.BARRIER, ChatColor.RED + "" + ChatColor.BOLD + "Stop game",
                ChatColor.GRAY + "Stop everything and return to the lobby.", ChatColor.DARK_GRAY + "/mcm stop"));
        inv.setItem(18, button(Material.DIAMOND_PICKAXE, ChatColor.GREEN + "" + ChatColor.BOLD + "Map Edit",
                ChatColor.GRAY + "Open a game map in creative; your changes are", ChatColor.GRAY + "saved as an overlay the game plays.", ChatColor.DARK_GRAY + "/mcm mapedit"));
        inv.setItem(19, button(Material.BEACON, ChatColor.GOLD + "" + ChatColor.BOLD + "Start tournament",
                ChatColor.GRAY + "Starts the full championship: Decision Dome vote,",
                ChatColor.GRAY + "then 8 games picked in the dome, Dodgebolt finale.",
                ChatColor.DARK_GRAY + "/mcm start"));
        inv.setItem(21, button(Material.WHITE_BANNER, ChatColor.GOLD + "" + ChatColor.BOLD + "Teams",
                ChatColor.GRAY + "Print every team and its registered players",
                ChatColor.GRAY + "(online or not) to chat.",
                ChatColor.DARK_GRAY + "/mcm team list"));
        inv.setItem(23, button(Material.GLASS_PANE, ChatColor.AQUA + "" + ChatColor.BOLD + "Spectator / staff toggle",
                ChatColor.GRAY + "Toggle yourself between player and staff.",
                ChatColor.GRAY + "Staff are never put on a team or into a side.",
                ChatColor.DARK_GRAY + "/mcm spectate on|off"));
        inv.setItem(20, button(Material.GRASS_BLOCK, ChatColor.GREEN + "" + ChatColor.BOLD + "MM lobby",
                ChatColor.GRAY + "Teleport to the Minecraft Monday lobby.", ChatColor.DARK_GRAY + "/mcm lobby mm"));
        inv.setItem(22, button(Material.COMPASS, ChatColor.GOLD + "" + ChatColor.BOLD + "Tournament Controller",
                ChatColor.GRAY + "Open the full /mcm controller (championship, teams, scores)."));
        if (plugin.hasHub()) {
            inv.setItem(24, button(Material.ENDER_EYE, ChatColor.GOLD + "" + ChatColor.BOLD + "MCC lobby",
                    ChatColor.GRAY + "Teleport to the MCC hub island.", ChatColor.DARK_GRAY + "/mcm lobby tp"));
        }
        // Teams row: count, size, auto-balance (locked while a championship runs)
        int count = plugin.adminTeamCount(), size = plugin.adminTeamSize();
        String lock = plugin.adminTeamsLocked() ? ChatColor.RED + "Locked while the championship runs." : "";
        inv.setItem(29, button(Material.CYAN_BANNER, ChatColor.AQUA + "" + ChatColor.BOLD + "Teams in event: " + ChatColor.YELLOW + count,
                ChatColor.GRAY + "In: " + plugin.adminTeamNames(0, count),
                count < 10 ? ChatColor.DARK_GRAY + "Out: " + ChatColor.stripColor(plugin.adminTeamNames(count, 10)) : "",
                ChatColor.GRAY + "Teams are used in colour order; closed teams' players", ChatColor.GRAY + "are unteamed.",
                ChatColor.YELLOW + "Left-click: +1   Right-click: -1" + ChatColor.DARK_GRAY + "  (/mcm team count)", lock));
        inv.setItem(31, button(Material.REPEATER, ChatColor.AQUA + "" + ChatColor.BOLD + "Team size: " + ChatColor.YELLOW + plugin.adminTeamSizeLabel(),
                ChatColor.GRAY + "Players per full team (1-5).",
                ChatColor.YELLOW + "Left-click: +1   Right-click: -1" + ChatColor.DARK_GRAY + "  (/mcm teamsize)", lock));
        inv.setItem(35, button(Material.LEAD, ChatColor.GOLD + "" + ChatColor.BOLD + "Team swap",
                ChatColor.GRAY + "Every team with its players (online or not).",
                ChatColor.GRAY + "Click a player, then the team to move them to.",
                ChatColor.GRAY + "Their coins so far stay with their old team.",
                ChatColor.GRAY + "Works while the championship runs; ignores", ChatColor.GRAY + "the team size. Players cannot switch themselves.",
                ChatColor.DARK_GRAY + "/mcm team set <player> <team|none> force",
                ChatColor.DARK_GRAY + "/mcm team import [confirm]: load the website teams"));
        inv.setItem(27, button(Material.GOLD_INGOT, ChatColor.GOLD + "" + ChatColor.BOLD + "Coin boosts",
                ChatColor.GRAY + "Boost any team's coins (short or not):",
                ChatColor.GRAY + "x1.2 for a weaker team, x0.9 for a strong one.",
                ChatColor.GRAY + "Team coins only; individual boards stay raw.",
                ChatColor.DARK_GRAY + "/mcm boost <team> <0.1-10|auto>"));
        inv.setItem(33, button(Material.RED_WOOL, ChatColor.GREEN + "" + ChatColor.BOLD + "Auto-balance teams",
                ChatColor.GRAY + "Spread every online non-staff player across the",
                ChatColor.GRAY + "" + count + " teams in use, up to " + size + " each.",
                ChatColor.YELLOW + "Click to balance", lock));
        p.openInventory(inv);
    }

    private void openGamePicker(Player p, Kind kind) {
        Menu m = new Menu(kind, null);
        String title = kind == Kind.START_PICK ? ChatColor.DARK_RED + "Admin Tools " + ChatColor.DARK_GRAY + "- Start a game"
                : ChatColor.DARK_RED + "Admin Tools " + ChatColor.DARK_GRAY + "- Maps: pick a game";
        Inventory inv = Bukkit.createInventory(m, 54, title);
        m.inv = inv;
        int i = 0;
        for (String id : plugin.gameIds()) {
            if (i >= 45) break;
            m.ids.add(id);
            String extra = kind == Kind.MAP_GAME_PICK
                    ? (plugin.mapsOf(id).isEmpty() ? ChatColor.DARK_GRAY + "no selectable maps" : ChatColor.GRAY + "" + plugin.mapsOf(id).size() + " maps")
                    : ChatColor.YELLOW + "Click to play";
            inv.setItem(i++, button(plugin.gameIcon(id), ChatColor.AQUA + "" + ChatColor.BOLD + McmApi.displayName(id),
                    ChatColor.DARK_GRAY + "id: " + id, extra));
        }
        inv.setItem(BACK_SLOT, button(Material.OAK_DOOR, ChatColor.WHITE + "Back"));
        p.openInventory(inv);
    }

    /**
     * Team swap board (owner 2026-12-01): one column per team, the team's wool on top and its players' heads below
     * (online first, logged-out greyed). A chest is 9 wide, so teams 1-9 are columns and team 10 runs along the bottom
     * row. Click a head to choose that player's new team.
     */
    private void openMovePlayer(Player p) {
        Menu m = new Menu(Kind.MOVE_PLAYER, null);
        Inventory inv = Bukkit.createInventory(m, 54, ChatColor.DARK_RED + "Team swap " + ChatColor.DARK_GRAY + "- click a player");
        m.inv = inv;
        List<String> teams = plugin.adminAllTeams();
        int size = plugin.adminTeamSize();
        for (int ti = 0; ti < teams.size() && ti < 10; ti++) {
            String t = teams.get(ti);
            List<UUID> mem = plugin.adminTeamMembers(t);
            int header = ti < 9 ? ti : 45;
            ItemStack hd = teamItem(t, mem, size, null);
            if (mem.size() > 4) {
                ItemMeta im = hd.getItemMeta();
                List<String> lore = new ArrayList<>(im.getLore() == null ? List.of() : im.getLore());
                lore.add(ChatColor.RED + "+" + (mem.size() - 4) + " more not shown: use /mcm team set");
                im.setLore(lore);
                hd.setItemMeta(im);
            }
            inv.setItem(header, hd);
            for (int k = 0; k < mem.size() && k < 4; k++) {
                int slot = ti < 9 ? ti + 9 * (k + 1) : 46 + k;
                UUID u = mem.get(k);
                String name = plugin.adminNameOf(u);
                m.slots.put(slot, name);
                inv.setItem(slot, headItem(u, name, t, "Click to move to another team"));
            }
        }
        inv.setItem(51, button(Material.BARRIER, ChatColor.YELLOW + "" + ChatColor.BOLD + "Players without a team",
                ChatColor.GRAY + "Online players on no team.", ChatColor.YELLOW + "Click to list them"));
        inv.setItem(53, button(Material.OAK_DOOR, ChatColor.WHITE + "Back"));
        p.openInventory(inv);
    }

    private void openUnteamed(Player p) {
        Menu m = new Menu(Kind.MOVE_UNTEAMED, null);
        Inventory inv = Bukkit.createInventory(m, 54, ChatColor.DARK_RED + "Team swap " + ChatColor.DARK_GRAY + "- no team");
        m.inv = inv;
        int i = 0;
        for (Player t : Bukkit.getOnlinePlayers()) {
            if (i >= 45) break;
            if (plugin.adminTeamOf(t.getUniqueId()) != null) continue;
            m.slots.put(i, t.getName());
            inv.setItem(i++, headItem(t.getUniqueId(), t.getName(), null, "Click to choose a team"));
        }
        inv.setItem(BACK_SLOT, button(Material.OAK_DOOR, ChatColor.WHITE + "Back"));
        p.openInventory(inv);
    }

    private ItemStack headItem(UUID u, String name, String team, String action) {
        Player on = Bukkit.getPlayer(u);
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof org.bukkit.inventory.meta.SkullMeta sm) {
            sm.setOwningPlayer(on != null ? on : Bukkit.getOfflinePlayer(u));
            ChatColor c = team == null ? ChatColor.WHITE : plugin.adminTeamColor(team);
            sm.setDisplayName(on != null ? c + "" + ChatColor.BOLD + name
                    : ChatColor.GRAY + name + ChatColor.DARK_GRAY + " (logged out)");
            sm.setLore(List.of(ChatColor.GRAY + "Team: " + (team == null ? ChatColor.WHITE + "none" : c + team),
                    on != null ? ChatColor.GREEN + "Online" : ChatColor.RED + "Logged out",
                    ChatColor.YELLOW + action));
            head.setItemMeta(sm);
        }
        return head;
    }

    /**
     * A team's wool with its roster. Highlighted (glint) when it is short: fewer registered players than the team size
     * ("NEEDS PLAYERS"), or full on paper but someone is logged out ("OFFLINE": they may not come back).
     */
    private ItemStack teamItem(String t, List<UUID> mem, int size, String movingName) {
        int online = 0;
        for (UUID u : mem) if (Bukkit.getPlayer(u) != null) online++;
        boolean active = plugin.adminTeamActive(t);
        boolean shortReg = mem.size() < size;
        boolean shortOnline = !shortReg && online < mem.size();
        ChatColor c = plugin.adminTeamColor(t);
        int need = size - mem.size(), off = mem.size() - online;
        String tag = !active ? ChatColor.DARK_GRAY + "  (not in use)"
                : shortReg ? ChatColor.GREEN + "  NEEDS " + need + (need == 1 ? " PLAYER" : " PLAYERS")
                : shortOnline ? ChatColor.GOLD + "  " + off + " OFFLINE" : "";
        List<String> lore = new ArrayList<>();
        lore.add(ChatColor.GRAY + "" + mem.size() + "/" + size + " players, " + ChatColor.WHITE + online + ChatColor.GRAY + " online");
        for (UUID u : mem) {
            boolean on = Bukkit.getPlayer(u) != null;
            lore.add((on ? ChatColor.GREEN + " + " + ChatColor.WHITE : ChatColor.RED + " - " + ChatColor.GRAY)
                    + plugin.adminNameOf(u) + (on ? "" : ChatColor.DARK_GRAY + " (logged out)"));
        }
        if (active && shortReg) lore.add(ChatColor.GREEN + "Short team: only " + mem.size() + " registered.");
        if (active && shortOnline) lore.add(ChatColor.GOLD + "Full, but " + off + " logged out (may not return).");
        if (!active) lore.add(ChatColor.DARK_GRAY + "Not one of this event's teams.");
        if (movingName != null) lore.add(ChatColor.YELLOW + "Click to move " + movingName + " here");
        ItemStack is = button(plugin.adminTeamWool(t), c + "" + ChatColor.BOLD + t + " Team" + tag, lore.toArray(new String[0]));
        if (active && (shortReg || shortOnline)) {
            ItemMeta im = is.getItemMeta();
            im.addEnchant(org.bukkit.enchantments.Enchantment.UNBREAKING, 1, true);
            im.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            is.setItemMeta(im);
        }
        return is;
    }

    /** Target team for one player: all 10 teams (2 rows of 5); short teams glow; the player's own team is marked. */
    private void openMoveTeam(Player p, String playerName) {
        Menu m = new Menu(Kind.MOVE_TEAM, playerName);
        Inventory inv = Bukkit.createInventory(m, 54, ChatColor.DARK_RED + "Move " + ChatColor.DARK_GRAY + playerName + " to...");
        m.inv = inv;
        List<String> teams = plugin.adminAllTeams();
        int size = plugin.adminTeamSize();
        String cur = null;
        for (String t : teams) for (UUID u : plugin.adminTeamMembers(t)) if (playerName.equalsIgnoreCase(plugin.adminNameOf(u))) cur = t;
        int[] layout = {11, 12, 13, 14, 15, 20, 21, 22, 23, 24};
        for (int i = 0; i < teams.size() && i < layout.length; i++) {
            String t = teams.get(i);
            boolean mine = t.equals(cur);
            ItemStack it = teamItem(t, plugin.adminTeamMembers(t), size, mine ? null : playerName);
            if (mine) {
                ItemMeta im = it.getItemMeta();
                List<String> lore = new ArrayList<>(im.getLore() == null ? List.of() : im.getLore());
                lore.add(ChatColor.AQUA + "" + ChatColor.BOLD + playerName + "'s current team");
                im.setLore(lore);
                it.setItemMeta(im);
            } else {
                m.slots.put(layout[i], t);
            }
            inv.setItem(layout[i], it);
        }
        inv.setItem(31, button(Material.GLOWSTONE_DUST, ChatColor.YELLOW + "Glowing = short team",
                ChatColor.GREEN + "NEEDS PLAYERS" + ChatColor.GRAY + ": fewer registered than the team size",
                ChatColor.GOLD + "OFFLINE" + ChatColor.GRAY + ": full, but someone is logged out"));
        m.slots.put(40, "none");
        inv.setItem(40, button(Material.BARRIER, ChatColor.RED + "" + ChatColor.BOLD + "No team", ChatColor.GRAY + "Remove " + playerName + " from their team"));
        inv.setItem(BACK_SLOT, button(Material.OAK_DOOR, ChatColor.WHITE + "Back"));
        p.openInventory(inv);
    }

    private void openMaps(Player p, String gameId) {
        List<String> maps = plugin.mapsOf(gameId);
        String name = McmApi.displayName(gameId);
        if (maps.isEmpty()) {
            p.sendMessage(ChatColor.YELLOW + name + " has no selectable maps.");
        }
        Menu m = new Menu(Kind.MAPS, gameId);
        Inventory inv = Bukkit.createInventory(m, 54, ChatColor.DARK_RED + "Admin Tools " + ChatColor.DARK_GRAY + "- " + ChatColor.stripColor(name));
        m.inv = inv;
        int i = 0;
        for (String id : maps) {
            if (i >= 45) break;
            m.ids.add(id);
            inv.setItem(i++, button(Material.MAP, ChatColor.AQUA + "" + ChatColor.BOLD + id,
                    ChatColor.GRAY + "Next round of " + name + " uses this map.", ChatColor.YELLOW + "Click to select"));
        }
        if (maps.isEmpty()) {
            inv.setItem(22, button(Material.BARRIER, ChatColor.RED + "No selectable maps",
                    ChatColor.GRAY + name + " does not expose any maps."));
        }
        inv.setItem(BACK_SLOT, button(Material.OAK_DOOR, ChatColor.WHITE + "Back"));
        p.openInventory(inv);
    }

    private void menuClick(Player p, Menu m, int slot, boolean right) {
        if (!p.isOp()) { p.closeInventory(); return; }
        switch (m.kind) {
            case MAIN -> {
                switch (slot) {
                    case 10 -> { plugin.cmdFast(p, null); openMain(p); }
                    case 11 -> { p.closeInventory(); plugin.cmdSkipWait(p); }
                    case 12 -> { p.closeInventory(); plugin.cmdSkipRound(p); }
                    case 13 -> {
                        String running = plugin.runningGameId();
                        if (running != null) openMaps(p, running); else openGamePicker(p, Kind.MAP_GAME_PICK);
                    }
                    case 14 -> { p.closeInventory(); plugin.cmdSkipEvent(p); }
                    case 15 -> openGamePicker(p, Kind.START_PICK);
                    case 16 -> { p.closeInventory(); plugin.cmdStop(p); }
                    case 18 -> plugin.openMapEdit(p);
                    case 19 -> { p.closeInventory(); plugin.adminStartChampionship(p); }
                    case 21 -> plugin.adminTeamList(p);
                    case 23 -> { plugin.adminToggleSpectate(p); openMain(p); }
                    case 20 -> plugin.goMm(p);
                    case 22 -> plugin.openController(p);
                    case 24 -> { if (plugin.hasHub()) plugin.goHub(p); }
                    case 29 -> { plugin.adminSetTeamCount(plugin.adminTeamCount() + (right ? -1 : 1)); openMain(p); }
                    case 31 -> { plugin.adminSetTeamSize(plugin.adminTeamSize() + (right ? -1 : 1)); openMain(p); }
                    case 33 -> { p.closeInventory(); plugin.adminAutoBalance(); }
                    case 35 -> openMovePlayer(p);
                    case 27 -> openBoost(p);
                    default -> { return; }
                }
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
            }
            case START_PICK, MAP_GAME_PICK -> {
                if (slot == BACK_SLOT) { openMain(p); return; }
                if (slot < 0 || slot >= m.ids.size()) return;
                String id = m.ids.get(slot);
                if (m.kind == Kind.START_PICK) { p.closeInventory(); plugin.adminStart(p, id); }
                else openMaps(p, id);
            }
            case MOVE_PLAYER -> {
                if (slot == 53) { openMain(p); return; }
                if (slot == 51) { openUnteamed(p); return; }
                String name = m.slots.get(slot);
                if (name != null) openMoveTeam(p, name);
            }
            case MOVE_UNTEAMED -> {
                if (slot == BACK_SLOT) { openMovePlayer(p); return; }
                String name = m.slots.get(slot);
                if (name != null) openMoveTeam(p, name);
            }
            case MOVE_TEAM -> {
                if (slot == BACK_SLOT) { openMovePlayer(p); return; }
                String t = m.slots.get(slot);
                if (t == null) return;
                p.closeInventory();
                plugin.adminMoveTeam(p, m.gameId, t.equals("none") ? null : t);
                Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) openMovePlayer(p); }, 2L);
            }
            case BOOST -> {
                if (slot == 22) { openMain(p); return; }
                if (slot == 20) { plugin.adminBoostClear(); openBoost(p); return; }
                String t = m.slots.get(slot);
                if (t == null) return;
                if (lastShift) plugin.adminSetBoost(t, null);
                else {
                    Double cur = plugin.adminBoostOverride(t);
                    double base = cur != null ? cur : plugin.adminAutoBoost(t);
                    double next = Math.round((base + (right ? -0.05 : 0.05)) * 100.0) / 100.0;
                    plugin.adminSetBoost(t, Math.max(TeamScoring.MIN_BOOST, Math.min(TeamScoring.MAX_BOOST, next)));   // owner 2026-12-09: any team, below x1 too
                }
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
                openBoost(p);
            }
            case MAPS -> {
                if (slot == BACK_SLOT) {
                    if (plugin.runningGameId() != null) openMain(p); else openGamePicker(p, Kind.MAP_GAME_PICK);
                    return;
                }
                if (slot < 0 || slot >= m.ids.size()) return;
                if (plugin.forceMap(p, m.gameId, m.ids.get(slot))) p.closeInventory();
            }
        }
    }

    /** owner 2026-12-07 / 2026-12-09: per-team coin boost, any team, x0.1-x10 (same as /mcm boost). */
    private void openBoost(Player p) {
        Menu m = new Menu(Kind.BOOST, null);
        Inventory inv = Bukkit.createInventory(m, 27, ChatColor.DARK_RED + "Admin Tools " + ChatColor.DARK_GRAY + "- Coin boosts");
        m.inv = inv;
        Material[] wools = TeamScoring.TEAM_WOOLS;
        for (int i = 0; i < TeamScoring.TEAM_NAMES.length && i < 10; i++) {
            String t = TeamScoring.TEAM_NAMES[i];
            int slot = i < 5 ? 2 + i : 11 + (i - 5) - 2 + 2;   // two rows of five: 2-6, 11-15
            if (i >= 5) slot = 11 + (i - 5);
            double auto = plugin.adminAutoBoost(t);
            Double o = plugin.adminBoostOverride(t);
            String live = plugin.adminTeamLive(t);
            m.slots.put(slot, t);
            inv.setItem(slot, button(wools[i], ChatColor.WHITE + "" + ChatColor.BOLD + t
                            + (o != null ? ChatColor.AQUA + "  x" + String.format(java.util.Locale.ROOT, "%.2f", o) : ChatColor.GRAY + "  auto"),
                    ChatColor.GRAY + "Playing: " + live,
                    ChatColor.GRAY + "Automatic boost now: x" + String.format(java.util.Locale.ROOT, "%.2f", auto),
                    o != null ? ChatColor.AQUA + "Your boost: x" + String.format(java.util.Locale.ROOT, "%.2f", o) + " (in use)"
                            : ChatColor.GRAY + "Your boost: none (automatic)",
                    ChatColor.YELLOW + "Left-click +0.05   Right-click -0.05",
                    ChatColor.YELLOW + "Shift-click: back to automatic"));
        }
        inv.setItem(20, button(Material.MILK_BUCKET, ChatColor.GREEN + "" + ChatColor.BOLD + "All automatic", ChatColor.GRAY + "Clear every team's boost (/mcm boost clear)"));
        inv.setItem(22, button(Material.OAK_DOOR, ChatColor.WHITE + "Back"));
        p.openInventory(inv);
    }

    /** Re-render open main menus (e.g. after /mcm fast). */
    void refreshOpenMenus() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu m && m.kind == Kind.MAIN && p.isOp()) {
                Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) openMain(p); });
            }
        }
    }
}
