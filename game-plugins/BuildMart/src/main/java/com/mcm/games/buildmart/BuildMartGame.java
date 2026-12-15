package com.mcm.games.buildmart;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.*;
import org.bukkit.event.world.PortalCreateEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;

import java.io.File;
import java.time.Duration;
import java.util.*;
import java.util.logging.Level;

/**
 * Big Sales at Build Mart, Classic Mall version (MCC 3 to 13).
 *
 * Old rules (MCC 13 tutorial, bm-1/frames/021550..021640): 12 minutes; each team has a private build zone with templates
 * of THREE builds to copy on the neighbouring plots; as you complete builds new ones spawn; run or ride your trolley through
 * Build Mart to collect resources and bring them back through the portal; falling in a hole loses everything you carry.
 * Scoring (021640): each build is worth 30 coins per player to begin with and 2 less every time a team completes it; at the
 * very end the % of your unfinished builds you filled in is paid too. These are the real MCC coins (config coins.*,
 * game-plugins/COINS.md); the core applies the event multiplier.
 */
public final class BuildMartGame implements McmGame, Listener, CommandExecutor {
    static final String WORLD = "mcc_buildmart";
    static final String ENT_TAG = "bm_ent";

    // ---------------------------------------------------------------- config
    private int gameSeconds, pregameSeconds, regrowTicks, coinBase, coinDecay, coinMin, coinPerStar;
    private double partialShare = 1.0;
    // owner 2026-12-09: the copy plot is a straight copy of the reference build (same blocks in the same places, same
    // facing). The old 180-degree turn (copy-plot-turned: true) made builds look flipped. Config copy-plot-turned.
    private boolean copyTurned = false;
    private int[] eotm = {100, 50, 25};               // [MCC] Employee of the Month, top 3 teams per category (team pool)
    private List<Integer> rampCaps = List.of(16, 30);   // gallery.ramp-max-blocks: size cap of the 1st, 2nd... stocking
    private int stockNo;
    private boolean bookEnabled, fast;
    // Blueprint Gallery (MCC Pride 25 "Blueprint Update") and Gold Builds (MCC 14+), see BUILDS.md
    private boolean galleryEnabled, goldEnabled;
    private int galleryRestockSeconds, galleryAppearTicks, goldFirstSeconds, goldEverySeconds, goldWindowSeconds,
            goldStars, goldBonus;
    private List<Integer> galleryTiers = List.of(1, 1, 2, 2, 3, 4, 5);

    // ---------------------------------------------------------------- state
    final JavaPlugin plugin;
    final NamespacedKey kitKey, bookKey;
    private final Random random = new Random();
    private List<BuildDef> builds = new ArrayList<>();
    private World world;
    private MallMap map;
    final Trolley trolley;
    final Locator locator;

    private McmGameContext ctx;
    private boolean running, playing;
    private BukkitTask task;
    private long tick;
    private int secondsLeft, pregameLeft;
    private final List<Entity> entities = new ArrayList<>();
    private final Set<Long> forced = new HashSet<>();
    private final Map<Long, Long> regrow = new HashMap<>();
    private final Map<String, Team> teams = new LinkedHashMap<>();
    private final Map<UUID, String> sideOf = new HashMap<>();
    private final List<BuildDef> deck = new ArrayList<>();
    private final Map<String, Integer> completions = new HashMap<>();
    private final Set<Long> dirty = new HashSet<>();      // room*3+slot
    private final Map<UUID, Long> portalCd = new HashMap<>();
    private final Map<UUID, Long> counterCd = new HashMap<>();

    // gallery + gold
    private final List<GalleryPad> gallery = new ArrayList<>();
    private final Map<Long, GalleryPad> padPosts = new HashMap<>();          // selection post block -> pad
    private final Map<Integer, LinkedList<BuildDef>> tierPools = new HashMap<>();
    private final List<BuildDef> allPool = new ArrayList<>();
    private Set<String> goldIds = new HashSet<>();                          // "gold": true in the build JSONs
    private final LinkedList<BuildDef> goldPool = new LinkedList<>();
    private final Map<UUID, BossBar> goldBars = new HashMap<>();
    private BuildDef goldBuild;
    private boolean goldOpen;
    private long goldUntilTick, goldNextTick, galleryRestockTick, goldCountdownFrom;

    static final class Team {
        final String side; final int room;
        final BuildDef[] slot = new BuildDef[3];
        final boolean[] goldSlot = new boolean[3];     // this slot is the live Gold Build: no reference copy
        final TextDisplay[] holo = new TextDisplay[3];
        int next, built, coins, points;
        int stars;                                     // [MCC] stars of completed builds (gold = gold.stars), for Employee of the Month
        /** Owner 2026-12-04: ids of every blueprint this team has had on a plot this game; a team can't pick one twice. */
        final java.util.Set<String> picked = new java.util.HashSet<>();
        Team(String side, int room) { this.side = side; this.room = room; }
    }

    /** One blueprint pad in the plaza gallery: seven builds plus the gold pad. */
    static final class GalleryPad {
        final int index, x, z;
        int tier;                                        // 1-5 = blueprint tier, 7 = the Gold Build pad
        BuildDef build, pending;
        TextDisplay holo, floorHolo;
        long appearTick;
        GalleryPad(int index, int x, int z) { this.index = index; this.x = x; this.z = z; }
        boolean gold() { return tier == 7; }
    }

    record Progress(int correct, int total, int wrong) {
        boolean complete() { return total > 0 && correct == total && wrong == 0; }
    }

    public BuildMartGame(JavaPlugin plugin) {
        this.plugin = plugin;
        kitKey = new NamespacedKey(plugin, "kit");
        bookKey = new NamespacedKey(plugin, "book");
        trolley = new Trolley(plugin, this);
        locator = new Locator(plugin, this);
        teamGlow = new TeamGlow(plugin, this::online, p -> sideOf.get(p.getUniqueId()),
                p -> running && world != null && p.getWorld() == world);
        loadConfig();
    }

    /** Owner 2026-12-07: teammates glow for each other (per viewer, config team-glow). */
    private final TeamGlow teamGlow;

    void loadConfig() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration c = plugin.getConfig();
        gameSeconds = c.getInt("game-seconds", 720);
        pregameSeconds = c.getInt("pregame-seconds", 20);
        regrowTicks = (int) Math.round(c.getDouble("regrow-seconds", 3) * 20);
        coinBase = c.getInt("coins.per-build", 30);
        coinDecay = c.getInt("coins.decay-per-completion", 2);
        coinMin = c.getInt("coins.min-per-build", 10);
        coinPerStar = Math.max(0, c.getInt("coins.per-star", 20));                  // [MCC] 20 per star
        goldBonus = Math.max(0, c.getInt("coins.gold-bonus", 30));
        partialShare = Math.max(0, Math.min(1, c.getDouble("coins.partial-share", 1.0)));   // [MCC] full % of the star value
        copyTurned = c.getBoolean("copy-plot-turned", false);
        eotm = com.mcm.api.McmCoins.toIntArray(c.getList("coins.employee-of-the-month"), new int[]{100, 50, 25});
        bookEnabled = c.getBoolean("shopping-list-book", true);
        galleryEnabled = c.getBoolean("gallery.enabled", true);
        rampCaps = c.getIntegerList("gallery.ramp-max-blocks");
        galleryRestockSeconds = Math.max(20, c.getInt("gallery.restock-seconds", 90));
        galleryAppearTicks = (int) Math.round(Math.max(0, c.getDouble("gallery.appear-delay-seconds", 2)) * 20);
        List<Integer> tiers = c.getIntegerList("gallery.tiers");
        List<Integer> valid = new ArrayList<>();
        for (int t : tiers) if (t >= 1 && t <= 5) valid.add(t);
        galleryTiers = valid.size() == 7 ? valid : List.of(1, 1, 2, 2, 3, 4, 5);
        goldEnabled = c.getBoolean("gold.enabled", true);
        goldFirstSeconds = Math.max(10, c.getInt("gold.first-at-seconds", 240));
        goldEverySeconds = Math.max(20, c.getInt("gold.every-seconds", 120));
        goldWindowSeconds = Math.max(20, c.getInt("gold.window-seconds", 180));
        goldStars = Math.min(7, Math.max(1, c.getInt("gold.stars", 7)));
    }

    @Override public String id() { return "buildmart"; }
    @Override public String displayName() { return "Build Mart"; }
    @Override public Material icon() { return Material.CHEST_MINECART; }   // owner: a new icon - the shopping cart
    @Override public String description() { return "Big Sales at Build Mart (Classic Mall): shop with your trolley, copy the builds."; }
    @Override public List<String> maps() { return List.of("classic"); }
    @Override public boolean forceNextMap(String id) { return "classic".equalsIgnoreCase(id); }
    @Override public String currentMap() { return "classic"; }

    // ================================================================= world

    void enable() {
        builds = BuildDef.loadAll(pluginFile(), plugin.getLogger());
        goldIds = loadGoldIds();
        ensureWorld();
    }

    private File pluginFile() {
        try {
            var m = JavaPlugin.class.getDeclaredMethod("getFile");
            m.setAccessible(true);
            return (File) m.invoke(plugin);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    World ensureWorld() {
        World w = Bukkit.getWorld(WORLD);
        if (w == null) {
            w = new WorldCreator(WORLD).generator(new VoidGenerator()).environment(World.Environment.NORMAL)
                    .generateStructures(false).createWorld();
        }
        if (w == null) return null;
        w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        w.setGameRule(GameRule.FALL_DAMAGE, false);
        w.setGameRule(GameRule.KEEP_INVENTORY, true);
        w.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
        w.setGameRule(GameRule.DO_FIRE_TICK, false);
        w.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        w.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
        w.setGameRule(GameRule.DO_TILE_DROPS, false);
        w.setGameRule(GameRule.MOB_GRIEFING, false);
        w.setTime(6000);
        w.setStorm(false);
        w.setDifficulty(Difficulty.PEACEFUL);
        w.setSpawnLocation(0, MallMap.FY + 1, 30);
        world = w;
        map = new MallMap(w);
        NamespacedKey vk = new NamespacedKey(plugin, "mall_version");
        Integer v = w.getPersistentDataContainer().get(vk, PersistentDataType.INTEGER);
        if (v == null || v != MallMap.VERSION) {
            long t0 = System.currentTimeMillis();
            long n = map.generate();
            w.getPersistentDataContainer().set(vk, PersistentDataType.INTEGER, MallMap.VERSION);
            w.save();
            plugin.getLogger().info("Generated the Classic Mall v" + MallMap.VERSION + ": " + n + " blocks in "
                    + (System.currentTimeMillis() - t0) + " ms");
        } else {
            map.index();
        }
        if (galleryEnabled) buildGallery();
        return w;
    }

    // ================================================================= lifecycle

    @Override
    public void start(McmGameContext context) {
        stop();
        this.ctx = context;
        try {
            if (ensureWorld() == null) throw new IllegalStateException("world " + WORLD + " unavailable");
            if (builds.size() < 4) throw new IllegalStateException("only " + builds.size() + " builds loaded");
            tick = 0;
            resultRounds.clear();
            resultBuilds.clear();
            openBuilds.clear();
            secondsLeft = fast ? Math.min(gameSeconds, 240) : gameSeconds;
            pregameLeft = fast ? 3 : pregameSeconds;
            for (long k : map.chunks(MallMap.ROOMS)) {
                int cx = (int) (k >> 32), cz = (int) k;
                world.setChunkForceLoaded(cx, cz, true);
                forced.add(k);
            }
            resetStock();
            clearAllRooms();
            spawnLabels();
            deck.clear();
            deck.addAll(builds);
            Collections.shuffle(deck, random);
            completions.clear();
            startGallery();

            int i = 0;
            for (var e : context.sides().entrySet()) {
                if (e.getValue() == null || e.getValue().isEmpty()) continue;
                if (i >= MallMap.ROOMS) {
                    plugin.getLogger().warning("Build Mart has " + MallMap.ROOMS + " build zones; " + e.getKey() + " spectates");
                    continue;
                }
                Team t = new Team(e.getKey(), i++);
                teams.put(t.side, t);
                for (Player p : e.getValue()) sideOf.put(p.getUniqueId(), t.side);
            }
            for (Team t : teams.values()) {
                for (int s = 0; s < 3; s++) setSlot(t, s, galleryEnabled ? null : nextBuild(t), false);
            }
            running = true;
            playing = false;
            for (Player p : new ArrayList<>(context.participants())) {
                Team t = teamOf(p);
                if (t == null) { p.setGameMode(GameMode.SPECTATOR); p.teleport(arrive()); continue; }
                preparePlayer(p);
                p.teleport(roomSpawn(t));
            }
            tutorial();
            context.setTimer(pregameLeft, pregameLeft, McmGameContext.GAME_STARTING_IN);   // MCC "GAME STARTING IN" bar [BM05]
            updateSidebar();
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::tickLoop, 1L, 1L);
            teamGlow.start();
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Build Mart failed to start", t);
            McmGameContext c = ctx;
            stop();
            if (c != null) Bukkit.getScheduler().runTask(plugin, () -> c.finish("Build Mart failed to start"));
        }
    }

    @Override
    public void stop() {
        running = false;
        playing = false;
        if (task != null) { task.cancel(); task = null; }
        teamGlow.stop();
        removeGoldBars();
        resetPlayers();
        cleanup();
        ctx = null;
    }

    @Override
    public boolean skipWait() {
        if (running && !playing && pregameLeft > 0) { pregameLeft = 1; return true; }
        return false;
    }

    @Override
    public boolean onLateJoin(Player p, McmGameContext c) {
        if (!running) return false;
        String side = sideFor(c, McmFx.sideKeyOf(c, p), c.participants().contains(p));
        if (side == null) return false;
        sideOf.put(p.getUniqueId(), side);
        preparePlayer(p);
        p.teleport(roomSpawn(teams.get(side)));
        p.sendMessage("§aYou're in! §7You build with your team."); // owner 2026-12-15
        updateSidebar();
        return true;
    }

    /**
     * The build zone side for {@code key}: the team's zone, or (when {@code mayOpen}) the next free zone for a team that
     * had nobody online at the start. Null for solo players or when every zone is taken.
     */
    private String sideFor(McmGameContext c, String key, boolean mayOpen) {
        if (key == null || !key.startsWith("TEAM:")) return null;
        if (teams.containsKey(key)) return key;
        if (!mayOpen || teams.size() >= MallMap.ROOMS) return null;
        // the whole team was missing at the start: it gets the next free build zone now
        Team t = new Team(key, teams.size());
        teams.put(key, t);
        for (int s = 0; s < 3; s++) setSlot(t, s, galleryEnabled ? null : nextBuild(t), false);
        plugin.getLogger().info("Build Mart: " + key + " gets build zone " + t.room);
        return key;
    }

    /**
     * owner 2026-12-15: an admin moved a player to another team mid-game; the move counts at once. He keeps the blocks
     * he carries, gets the new team's shopping list and goes to the new team's build zone (a team with no zone yet gets
     * the next free one). With no zone for the new side (solo, or all zones taken) he spectates in the mall.
     */
    @Override
    public boolean onTeamChange(Player p, String oldSideKey, String newSideKey, McmGameContext c) {
        if (!running) return true;
        UUID id = p.getUniqueId();
        if (!sideOf.containsKey(id)) return true;          // not in this game: the core's late join takes him in
        try {
            trolley.reclaim(p, false);
            locator.clear(p);
            if (roomFliers.remove(id)) { p.setFlying(false); p.setAllowFlight(false); }
            String side = sideFor(c, newSideKey, true);
            if (side == null) {
                sideOf.remove(id);
                p.getInventory().clear();
                p.setGameMode(GameMode.SPECTATOR);
                p.teleport(arrive());
                p.sendMessage("§7Your new team has no build zone in this game - you spectate.");
            } else {
                sideOf.put(id, side);
                Team t = teams.get(side);
                if (p.getGameMode() == GameMode.SPECTATOR) preparePlayer(p);
                else {
                    trolley.giveBack(p);
                    if (bookEnabled) p.getInventory().setItem(8, book(t));
                }
                p.teleport(roomSpawn(t));
                p.sendMessage("§aYou now build for " + c.sideLabel(side) + "§a.");
            }
            updateSidebar();
            plugin.getLogger().info("Build Mart team change: " + p.getName() + " " + oldSideKey + " -> " + newSideKey);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Build Mart team change of " + p.getName() + " failed", t);
        }
        return true;
    }

    private void endGame(String reason) {
        if (!running || ctx == null) return;
        McmGameContext c = ctx;
        running = false;
        playing = false;
        if (task != null) { task.cancel(); task = null; }
        teamGlow.stop();
        try { payPartials(c); } catch (Throwable t) { plugin.getLogger().log(Level.WARNING, "partial pay failed", t); }
        resetPlayers();
        ctx = null;
        try { c.finish(reason); } finally { cleanup(); }
    }

    private void resetPlayers() {
        trolley.removeAll();
        locator.clearAll();
        for (UUID id : new ArrayList<>(sideOf.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            if (p.getVehicle() != null) p.leaveVehicle();
            p.getInventory().clear();
            p.setItemOnCursor(null);
            p.setAllowFlight(false);
            p.setFlying(false);
        }
    }

    private void cleanup() {
        roomFliers.clear(); // owner 2026-12-04
        removeGoldBars();
        for (Entity e : entities) if (e != null && e.isValid()) e.remove();
        entities.clear();
        if (world != null) {
            for (Entity e : world.getEntities()) {
                if (e.getScoreboardTags().contains(ENT_TAG) || e instanceof Item || (e instanceof Boat && !(e.getPassengers().stream().anyMatch(x -> x instanceof Player))))
                    e.remove();
            }
            if (map != null) { clearAllRooms(); resetStock(); }
            for (long k : forced) world.setChunkForceLoaded((int) (k >> 32), (int) k, false);
        }
        forced.clear();
        teams.clear();
        sideOf.clear();
        regrow.clear();
        dirty.clear();
        portalCd.clear();
    }

    // ================================================================= players

    private Location roomSpawn(Team t) {
        double[] s = MallMap.roomSpawn(t.room);
        return new Location(world, s[0], s[1], s[2], (float) s[3], 0);
    }

    private Location arrive() {
        double[] a = MallMap.MALL_ARRIVE;
        return new Location(world, a[0], a[1], a[2], (float) a[3], 0);
    }

    Team teamOf(Player p) { String s = sideOf.get(p.getUniqueId()); return s == null ? null : teams.get(s); }

    World world() { return world; }
    MallMap map() { return map; }
    boolean playing() { return playing; }
    long tickNow() { return tick; }

    /**
     * What the team's three plots still need, per shopping item: the build's list minus the correct blocks already placed
     * (a wrongly placed block does not count; it has to be fixed). Items nobody needs any more are left out.
     */
    Map<Material, Integer> remaining(Team t) {
        Map<Material, Integer> out = new LinkedHashMap<>();
        for (int s = 0; s < 3; s++) {
            BuildDef d = t.slot[s];
            if (d == null) continue;
            for (var e : d.materials.entrySet()) out.merge(e.getKey(), e.getValue(), Integer::sum);
            int px = MallMap.plotX(t.room, s) - 3, pz = MallMap.copyZ() - 3;
            for (int y = 0; y < d.height; y++)
                for (int z = 0; z < 7; z++)
                    for (int x = 0; x < 7; x++) {
                        BlockData want = (copyTurned ? d.cellsR : d.cells)[y][z][x];
                        if (want == null) continue;
                        Material item = BuildDef.shopItem(want);
                        if (item == null) continue;
                        String have = Canonical.of(world.getBlockAt(px + x, MallMap.PLOT_FLOOR_Y + 1 + y, pz + z).getBlockData());
                        if (have.equals((copyTurned ? d.canonR : d.canon)[y][z][x])) out.merge(item, -BuildDef.shopCount(want), Integer::sum);
                    }
        }
        out.values().removeIf(n -> n <= 0);
        return out;
    }

    boolean isParticipant(Player p) { return running && sideOf.containsKey(p.getUniqueId()); }

    boolean trolleyAllowed(Player p) {
        return playing && isParticipant(p) && p.getWorld() == world && MallMap.inMall(p.getLocation().getX(), p.getLocation().getZ());
    }

    ItemStack kit(Material m, String name) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text(name).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        meta.setUnbreakable(true);
        if (m.name().endsWith("_PICKAXE") || m.name().endsWith("_AXE") || m.name().endsWith("_SHOVEL"))
            meta.addEnchant(Enchantment.EFFICIENCY, 4, true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(kitKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(meta);
        return it;
    }

    boolean isKit(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(kitKey, PersistentDataType.BYTE);
    }

    void preparePlayer(Player p) {
        if (p.getVehicle() != null) p.leaveVehicle();
        p.setGameMode(GameMode.SURVIVAL);
        p.getInventory().clear();
        p.setItemOnCursor(null);
        p.setHealth(Math.min(20, p.getHealth() <= 0 ? 20 : 20));
        p.setFoodLevel(20);
        p.setSaturation(20);
        p.setFireTicks(0);
        p.setAllowFlight(false);
        p.setFlying(false);
        giveKit(p);
    }

    void giveKit(Player p) {
        // MCC 13 hotbar (cart/frames/ref/11, 12): pickaxe, axe, shovel, shears, Shopping Cart in slot 5
        p.getInventory().setItem(0, kit(Material.DIAMOND_PICKAXE, "Pickaxe"));
        p.getInventory().setItem(1, kit(Material.DIAMOND_AXE, "Axe"));
        p.getInventory().setItem(2, kit(Material.DIAMOND_SHOVEL, "Shovel"));
        p.getInventory().setItem(3, kit(Material.SHEARS, "Shears"));
        p.getInventory().setItem(Trolley.SLOT, trolley.item());
        p.getInventory().setItem(Locator.SLOT, locator.item());
        Team t = teamOf(p);
        if (bookEnabled && t != null) p.getInventory().setItem(8, book(t));
    }

    /** Fell in a hole: lose every carried resource, keep the kit, back to your build zone. */
    private void fall(Player p) {
        Team t = teamOf(p);
        if (t == null) return;
        trolley.reclaim(p, false);
        p.closeInventory();
        p.setItemOnCursor(null);
        int lost = 0;
        ItemStack[] inv = p.getInventory().getContents();
        for (int i = 0; i < inv.length; i++) {
            if (inv[i] != null && !isKit(inv[i])) { lost += inv[i].getAmount(); p.getInventory().setItem(i, null); }
        }
        trolley.giveBack(p);
        p.setFallDistance(0);
        p.setVelocity(new org.bukkit.util.Vector());
        p.teleport(roomSpawn(t));
        broadcast(colorOf(t) + p.getName() + " §fwas thrown out by security!");
        McmFx.title(p, Title.title(lc("§cYou fell!"), lc("§7You lost the resources you were carrying"),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1600), Duration.ofMillis(400))));
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
        plugin.getLogger().info("[bm] " + p.getName() + " fell into a pit, lost " + lost + " items");
    }

    private String colorOf(Team t) {
        if (t.side.startsWith("TEAM:")) return ctx.teamColor(t.side.substring(5)).toString();
        return "§f";
    }

    // ================================================================= loop

    /** owner 2026-12-04 (MCC): fly like creative inside your own team's build room; never in the mall where you mine. */
    private final java.util.Set<UUID> roomFliers = new java.util.HashSet<>();

    private void roomFlight(Player p, Location l) {
        Team t = teamOf(p);
        boolean inRoom = playing && t != null && p.getGameMode() != GameMode.SPECTATOR
                && MallMap.roomAt(l.getX(), l.getZ()) == t.room && l.getY() > MallMap.FY && l.getY() < MallMap.ROOM_ROOF;
        if (inRoom) {
            if (roomFliers.add(p.getUniqueId()) || !p.getAllowFlight()) p.setAllowFlight(true);
        } else if (roomFliers.remove(p.getUniqueId())) {
            p.setFlying(false);
            p.setAllowFlight(false);
        }
    }

    private void tickLoop() {
        if (!running) return;
        tick++;
        if (!dirty.isEmpty()) {
            for (Long k : new ArrayList<>(dirty)) {
                dirty.remove(k);
                Team t = teamByRoom((int) (k / 3));
                if (t != null) check(t, (int) (k % 3));
            }
        }
        if (tick % 2 == 0) {
            for (UUID id : new ArrayList<>(sideOf.keySet())) {
                Player p = Bukkit.getPlayer(id);
                if (p == null || p.getWorld() != world || p.getGameMode() == GameMode.SPECTATOR) continue;
                Location l = p.getLocation();
                if (l.getY() < MallMap.FALL_Y && MallMap.inMall(l.getX(), l.getZ())) { fall(p); continue; }
                if (l.getY() < 0) { p.teleport(roomSpawn(teamOf(p))); continue; }
                if (playing) portal(p);
                roomFlight(p, l);
            }
        }
        locator.tick(tick);
        if (tick % 4 == 0) blockTitles();
        if (tick % 10 == 0 && !map.leds.isEmpty()) {
            // data-centre status lights: a few rack lamps flicker on and off
            for (int i = 0; i < 6; i++) {
                long[] l = map.leds.get(random.nextInt(map.leds.size()));
                Block lb = world.getBlockAt((int) l[0], (int) l[1], (int) l[2]);
                if (lb.getBlockData() instanceof org.bukkit.block.data.Lightable lt) { lt.setLit(!lt.isLit()); lb.setBlockData(lt, false); }
            }
        }
        if (!regrow.isEmpty()) {
            Iterator<Map.Entry<Long, Long>> it = regrow.entrySet().iterator();
            while (it.hasNext()) {
                var e = it.next();
                if (e.getValue() > tick) continue;
                it.remove();
                long k = e.getKey();
                BlockData bd = map.stock.get(k);
                Block b = blockAt(k);
                if (bd != null && b.getType().isAir()) b.setBlockData(bd, false);
                else if (bd != null) regrow.put(k, tick + 20);     // someone stands in the spot: try again
            }
        }
        if (tick % 20 == 0) second();
        if (tick % 10 == 0 && galleryEnabled && playing) postHints();
        if (tick % 10 == 0 && running) pondHop();
    }

    /**
     * pfb #53: build ponds (Fancy Flamingos and the other water builds, on gallery pads and team plots) are one deep
     * with a bank you can't climb. Anyone standing in shallow water gets hopped up and toward where they look, so
     * walking at the bank gets you out.
     */
    private void pondHop() {
        for (Player p : online()) {
            if (p.getWorld() != world || p.getGameMode() == GameMode.SPECTATOR || p.isFlying()) continue;
            Block feet = p.getLocation().getBlock();
            if (feet.getType() != Material.WATER) continue;
            if (feet.getRelative(0, -1, 0).getType() == Material.WATER) continue;   // deep water swims normally
            org.bukkit.util.Vector dir = p.getLocation().getDirection().setY(0);
            if (dir.lengthSquared() < 1e-4) continue;
            dir.normalize();
            Block ahead = p.getLocation().add(dir.clone().multiply(0.8)).getBlock();
            if (!ahead.getRelative(0, 1, 0).getType().isSolid()) continue;           // only when facing a bank
            if (ahead.getRelative(0, 2, 0).getType().isSolid()) continue;            // a wall, not a bank
            p.setVelocity(dir.multiply(0.3).setY(0.8));   // bank top is 2 above the pond floor
        }
    }

    /**
     * pfb #52 (picking a blueprint wasn't obvious): every half second the selection posts throw a red/gold sparkle at
     * the button, and a racer standing within 3 blocks of a post gets an action-bar prompt naming that build.
     */
    private void postHints() {
        for (GalleryPad pad : gallery) {
            Location top = new Location(world, pad.x + 0.5, MallMap.FY + 3.6, pad.z + 5.5);
            boolean live = pad.gold() ? goldOpen && goldBuild != null : pad.build != null;
            if (live) {
                world.spawnParticle(Particle.DUST, top, 6, 0.35, 0.35, 0.35, 0,
                        new Particle.DustOptions((tick / 10) % 2 == 0 ? Color.RED : Color.YELLOW, 1.2f));
            }
        }
        for (Player p : online()) {
            if (!isParticipant(p) || p.getWorld() != world) continue;
            Location l = p.getLocation();
            for (GalleryPad pad : gallery) {
                double dx = l.getX() - (pad.x + 0.5), dz = l.getZ() - (pad.z + 5.5);
                if (dx * dx + dz * dz > 9 || Math.abs(l.getY() - (MallMap.FY + 1)) > 3) continue;
                BuildDef d = pad.gold() ? (goldOpen ? goldBuild : null) : pad.build;
                if (d == null) break;
                actionBar(p, "§e§lRIGHT-CLICK §ethe §cred post §eto pick §f" + d.name
                        + (pad.gold() ? " §6(x" + goldStars + " ★)" : " §e(x" + d.stars + " ★)"));
                break;
            }
        }
    }

    private void second() {
        if (!playing) {
            pregameLeft--;
            if (ctx != null) ctx.setTimer(Math.max(0, pregameLeft), fast ? 3 : pregameSeconds, McmGameContext.GAME_STARTING_IN);
            if (pregameLeft <= 5 && pregameLeft > 0) {
                McmFx.countdownTitle(online(), "Starting in", pregameLeft);   // shared MCC countdown style
                for (Player p : online()) {
                    if (!McmFx.packSound(p, "mcc.countdown", 1f, 1f)) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f);
                }
            }
            if (pregameLeft <= 0) {
                playing = true;
                recordRound("Classic Mall");
                galleryRestockTick = tick + galleryRestockSeconds * 20L;
                goldNextTick = tick + goldFirst() * 20L;
                goldCountdownFrom = tick;
                for (Player p : online()) {
                    p.clearTitle();   // MCC shows no GO! title (ANIMATIONS C5)
                    McmFx.actionBar(p, "§7Head through the portal into Build Mart");
                    if (!McmFx.packSound(p, "mcc.go", 1f, 1f)) p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
                }
            }
            return;
        }
        secondsLeft--;
        if (ctx != null) ctx.setTimer(Math.max(0, secondsLeft), fast ? 240 : gameSeconds, McmGameContext.TIME_LEFT);
        for (Team t : teams.values()) for (int s = 0; s < 3; s++) check(t, s);
        refreshHolos();
        gallerySecond();
        updateSidebar();
        if (secondsLeft == 60 || secondsLeft == 30 || secondsLeft == 10) broadcast("§e" + secondsLeft + " seconds left!");
        if (secondsLeft <= 0) endGame("Time's up");
    }

    private List<Player> online() {
        List<Player> out = new ArrayList<>();
        for (UUID id : sideOf.keySet()) { Player p = Bukkit.getPlayer(id); if (p != null) out.add(p); }
        return out;
    }

    private Team teamByRoom(int room) {
        for (Team t : teams.values()) if (t.room == room) return t;
        return null;
    }

    private void portal(Player p) {
        Block feet = p.getLocation().getBlock();
        if (feet.getType() != Material.NETHER_PORTAL && p.getEyeLocation().getBlock().getType() != Material.NETHER_PORTAL) return;
        Long cd = portalCd.get(p.getUniqueId());
        if (cd != null && cd > tick) return;
        Location l = p.getLocation();
        Team t = teamOf(p);
        if (t == null) return;
        if (MallMap.inMall(l.getX(), l.getZ()) && MallMap.MALL_PORTAL.in(feet.getX(), feet.getZ())) {
            trolley.reclaim(p, true);
            portalCd.put(p.getUniqueId(), tick + 40);
            p.teleport(roomSpawn(t));
            p.playSound(p.getLocation(), Sound.BLOCK_PORTAL_TRAVEL, 0.25f, 1.6f);
        } else if (MallMap.roomAt(l.getX(), l.getZ()) >= 0 && MallMap.roomPortal(MallMap.roomAt(l.getX(), l.getZ())).in(feet.getX(), feet.getZ())) {
            portalCd.put(p.getUniqueId(), tick + 40);
            p.teleport(arrive());
            p.playSound(p.getLocation(), Sound.BLOCK_PORTAL_TRAVEL, 0.25f, 1.6f);
        }
    }

    /** MCC 7 "block titles": the name of the block you look at, in green above the hotbar; your plot progress on your plot. */
    private void blockTitles() {
        for (Player p : online()) {
            if (p.getWorld() != world || locator.has(p)) continue;
            Team t = teamOf(p);
            String msg = null;
            if (t != null && playing) {
                Location l = p.getLocation();
                for (int s = 0; s < 3; s++) {
                    int px = MallMap.plotX(t.room, s), pz = MallMap.copyZ();
                    if (Math.abs(l.getX() - (px + 0.5)) <= 5.5 && Math.abs(l.getZ() - (pz + 0.5)) <= 5.5 && t.slot[s] != null) {
                        Progress pr = evaluate(t, s);
                        msg = "§f" + t.slot[s].name + " §7• §a" + pr.correct + "/" + pr.total
                                + (pr.wrong > 0 ? " §7• §c" + pr.wrong + " wrong" : "");
                    }
                }
            }
            if (msg == null) {
                RayTraceResult r = p.rayTraceBlocks(6);
                if (r != null && r.getHitBlock() != null) msg = "§a" + Canonical.nice(r.getHitBlock().getType());
            }
            if (msg != null) actionBar(p, msg);
        }
    }

    // ================================================================= plots

    private BuildDef nextBuild(Team t) {
        for (int guard = 0; guard < deck.size(); guard++) {
            BuildDef d = deck.get(t.next++ % deck.size());
            boolean dup = t.picked.contains(d.id);
            for (BuildDef a : t.slot) if (a == d) dup = true;
            if (!dup) return d;
        }
        return deck.get(t.next++ % deck.size());
    }

    private void clearVolume(int px, int pz, boolean floorToo) {
        for (int x = px - 3; x <= px + 3; x++)
            for (int z = pz - 3; z <= pz + 3; z++) {
                for (int y = MallMap.PLOT_FLOOR_Y + BuildDef.MAX_H + 2; y > MallMap.PLOT_FLOOR_Y; y--)
                    world.getBlockAt(x, y, z).setType(Material.AIR, false);
                if (floorToo) world.getBlockAt(x, MallMap.PLOT_FLOOR_Y, z).setType(Material.SMOOTH_QUARTZ, false);
            }
    }

    private void placeFloor(int px, int pz, BuildDef d, boolean turned) {
        BlockData[][] f = turned ? d.floorR : d.floor;
        for (int z = 0; z < 7; z++) for (int x = 0; x < 7; x++)
            world.getBlockAt(px - 3 + x, MallMap.PLOT_FLOOR_Y, pz - 3 + z).setBlockData(f[z][x], false);
    }

    private void placeFloorAt(int x0, int y, int z0, BuildDef d) {
        for (int z = 0; z < 7; z++) for (int x = 0; x < 7; x++)
            world.getBlockAt(x0 + x, y, z0 + z).setBlockData(d.floor[z][x], false);
    }

    private void placeBuildAt(int x0, int y, int z0, BuildDef d) {
        for (int ly = 0; ly < d.height; ly++)
            for (int z = 0; z < 7; z++)
                for (int x = 0; x < 7; x++) {
                    BlockData bd = d.cells[ly][z][x];
                    if (bd == null) continue;
                    bd = bd.clone();
                    if (bd instanceof Leaves l) l.setPersistent(true);
                    world.getBlockAt(x0 + x, y + ly, z0 + z).setBlockData(bd, false);
                }
    }

    private void clearBox(int x0, int y0, int z0, int sx, int sy, int sz) {
        for (int x = 0; x < sx; x++)
            for (int z = 0; z < sz; z++)
                for (int y = 0; y < sy; y++)
                    world.getBlockAt(x0 + x, y0 + y, z0 + z).setType(Material.AIR, false);
    }

    void placeBuild(int px, int pz, BuildDef d, String rotateFirstStair, boolean turned) {
        boolean rotated = false;
        for (int y = 0; y < d.height; y++)
            for (int z = 0; z < 7; z++)
                for (int x = 0; x < 7; x++) {
                    BlockData bd = (turned ? d.cellsR : d.cells)[y][z][x];
                    if (bd == null) continue;
                    bd = bd.clone();
                    if (bd instanceof Leaves l) l.setPersistent(true);
                    if (rotateFirstStair != null && !rotated && bd instanceof org.bukkit.block.data.type.Stairs st) {
                        st.setFacing(st.getFacing() == org.bukkit.block.BlockFace.NORTH ? org.bukkit.block.BlockFace.SOUTH
                                : org.bukkit.block.BlockFace.NORTH);
                        rotated = true;
                    }
                    world.getBlockAt(px - 3 + x, MallMap.PLOT_FLOOR_Y + 1 + y, pz - 3 + z).setBlockData(bd, false);
                }
    }

    void setSlot(Team t, int s, BuildDef d) { setSlot(t, s, d, false); }

    /** @param gold true for the Gold Build: it gets only the build plot, never a reference copy (MCC P25). */
    void setSlot(Team t, int s, BuildDef d, boolean gold) {
        int px = MallMap.plotX(t.room, s);
        clearVolume(px, MallMap.templateZ(), true);
        clearVolume(px, MallMap.copyZ(), true);
        t.slot[s] = d;
        t.goldSlot[s] = d != null && gold;
        if (d != null) t.picked.add(d.id);
        recordSelected(t, s, d);
        if (d != null) {
            placeFloor(px, MallMap.copyZ(), d, copyTurned);
            if (!t.goldSlot[s]) {
                placeFloor(px, MallMap.templateZ(), d, false);
                placeBuild(px, MallMap.templateZ(), d, null, false);
            }
        }
        if (t.holo[s] == null || !t.holo[s].isValid()) {
            t.holo[s] = world.spawn(new Location(world, px + 0.5, MallMap.FY + 3.2, MallMap.ROOM_Z + 0.5), TextDisplay.class, e -> {
                e.setBillboard(Display.Billboard.CENTER);
                e.setPersistent(false);
                e.setShadowed(true);
                e.addScoreboardTag(ENT_TAG);
            });
            entities.add(t.holo[s]);
        }
        holoText(t, s);
        refreshBooks(t);
    }

    private void holoText(Team t, int s) {
        BuildDef d = t.slot[s];
        String txt;
        if (d == null) {
            txt = "§f§lPlot #" + (s + 1) + "\n§7Empty\n§8pick a blueprint";
        } else if (t.goldSlot[s]) {
            txt = "§6§l" + d.name + "\n§6" + "★".repeat(goldStars) + "\n§eGolden Build\n§7No reference — copy it\n§7from the Blueprint Gallery";
        } else {
            txt = "§f§l" + d.name + "\n§e" + d.starString() + "\n§6[+" + coinValue(d) + "⛃]\n§7Completions: "
                    + completions.getOrDefault(d.id, 0);
        }
        t.holo[s].text(lc(txt));
    }

    private void refreshHolos() {
        for (Team t : teams.values()) for (int s = 0; s < 3; s++) if (t.holo[s] != null && t.holo[s].isValid()) holoText(t, s);
    }

    /**
     * Owner 2026-12-01: every build pays the same no matter which team finishes it first: stars x coins.per-star to each
     * player (gold = gold.stars x per-star), so the team with the most stars has the most coins. coins.per-star 0 falls
     * back to the old MCC value that decays with every completion.
     */
    int coinValue(BuildDef d) {
        if (coinPerStar > 0) return coinPerStar * Math.max(1, d.stars);
        return Math.max(coinMin, coinBase - coinDecay * completions.getOrDefault(d.id, 0));
    }

    Progress evaluate(Team t, int s) {
        BuildDef d = t.slot[s];
        if (d == null) return new Progress(0, 0, 0);
        int px = MallMap.plotX(t.room, s) - 3, pz = MallMap.copyZ() - 3;
        int correct = 0, total = 0, wrong = 0;
        for (int y = 0; y < BuildDef.MAX_H; y++)
            for (int z = 0; z < 7; z++)
                for (int x = 0; x < 7; x++) {
                    String want = y < d.height ? (copyTurned ? d.canonR : d.canon)[y][z][x] : Canonical.AIR;
                    String have = Canonical.of(world.getBlockAt(px + x, MallMap.PLOT_FLOOR_Y + 1 + y, pz + z).getBlockData());
                    if (!want.equals(Canonical.AIR)) {
                        total++;
                        if (want.equals(have)) correct++;
                        else if (!have.equals(Canonical.AIR)) wrong++;
                    } else if (!have.equals(Canonical.AIR)) wrong++;
                }
        return new Progress(correct, total, wrong);
    }

    private void check(Team t, int s) {
        if (!playing || t.slot[s] == null) return;
        if (evaluate(t, s).complete()) completeBuild(t, s);
    }

    private static String ordinalOf(int n) {
        int m = n % 100;
        if (m >= 11 && m <= 13) return n + "th";
        return n + switch (n % 10) { case 1 -> "st"; case 2 -> "nd"; case 3 -> "rd"; default -> "th"; };
    }

    private void completeBuild(Team t, int s) {
        BuildDef d = t.slot[s];
        boolean gold = t.goldSlot[s];
        // MCC 14: a Golden build pays double a regular build, so it earns the build value plus coins.gold-bonus.
        int coins = gold && coinPerStar > 0 ? coinPerStar * goldStars : coinValue(d) + (gold ? goldBonus : 0);
        completions.merge(d.id, 1, Integer::sum);
        recordCompleted(t, s, completions.get(d.id));
        t.built++;
        t.stars += gold ? goldStars : Math.max(1, d.stars);
        t.coins += coins;
        List<Player> members = members(t);
        // MCC (MCC 3-13): the build value is paid to EACH player of the team (30 coins per player at first)
        if (ctx != null && coins > 0) {
            String why = gold ? "Your team memorised the Golden Build " + d.name
                    : coinPerStar > 0 ? "Your team completed " + d.name + " (" + d.stars + " stars)"
                    : "Your team was " + ordinalOf(completions.get(d.id)) + " to complete " + d.name;
            for (Player p : members) ctx.addCoins(p.getUniqueId(), coins, why);
            t.points += coins * members.size();
        }
        for (Player p : members) {
            p.sendMessage(lc(gold ? "§6Your team memorised the Golden Build §e" + d.name + " §7(§6" + "★".repeat(goldStars) + "§7)"
                    : "§fYour team was §e" + ordinalOf(completions.get(d.id)) + " §fto complete §e" + d.name));   // MCC chat: "Your team was 6th to complete <build>"
            // MCC [BM05]: "BUILD COMPLETED!" is the dark objective box (green over the white build name), not a title
            if (gold) McmFx.title(p, Title.title(lc("§6§lGOLDEN BUILD!"), lc("§f" + d.name),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1500), Duration.ofMillis(300))));
            else if (ctx != null) ctx.showObjectiveBanner(p.getUniqueId(), "BUILD COMPLETED!", d.name);
            // owner 2026-12-15: MCC-style build-complete chime from the pack (mcc.build_mart.build_complete, a little higher for a golden build)
            if (!McmFx.packSound(p, "mcc.build_mart.build_complete", 0.85f, gold ? 1.12f : 1f))
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, gold ? 1.5f : 1.2f);
        }
        if (gold) broadcast("§6§lGOLDEN BUILD! §r" + (ctx == null ? "" : ctx.sideLabel(t.side)) + " §fmemorised §e" + d.name + "§f!");
        else {
            // MCC chat for everyone else: "<team> were 5th to complete <build>"
            String line = (ctx == null ? "" : ctx.sideLabel(t.side)) + " §fwere §e" + ordinalOf(completions.get(d.id)) + " §fto complete §e" + d.name;
            if (ctx == null) broadcast(line);
            else for (Player o : ctx.participants()) if (!members.contains(o)) o.sendMessage(lc(line));
        }
        plugin.getLogger().info("[bm] " + t.side + " completed " + d.id + (gold ? " (GOLD)" : "") + " slot " + (s + 1)
                + " for " + coins + " coins (" + coins * members.size() + " team coins)");
        int px = MallMap.plotX(t.room, s), pz = MallMap.copyZ();
        world.spawnParticle(Particle.TOTEM_OF_UNDYING, px + 0.5, MallMap.FY + 5, pz + 0.5, 80, 2, 2, 2, 0.4);
        if (gold) world.spawnParticle(Particle.FIREWORK, px + 0.5, MallMap.FY + 6, pz + 0.5, 120, 3, 3, 3, 0.5);
        // MCC P25: a completed build frees its plot; the team picks the next blueprint in the gallery.
        setSlot(t, s, galleryEnabled ? null : nextBuild(t), false);
        dirty.remove((long) t.room * 3 + s);
    }

    private void payPartials(McmGameContext c) {
        for (Team t : teams.values()) {
            List<Player> members = members(t);
            int coins = 0;
            for (int s = 0; s < 3; s++) {
                if (t.slot[s] == null) continue;
                if (t.goldSlot[s]) continue;         // MCC (since BG): gold builds are excluded from the end-of-game %
                Progress pr = evaluate(t, s);
                if (pr.total == 0) continue;
                markFilled(t, s, pr.correct > 0);
                // Partial credit: the share of the build's value (coins.partial-share, below 1 so finishing is clearly better)
                // times the fraction of its blocks that are right. Owner 2026-12-01: wrong blocks no longer cancel right ones
                // (only right blocks count, so spamming blocks still earns nothing).
                double frac = Math.max(0, pr.correct) / (double) pr.total;
                coins += (int) Math.round(frac * partialShare * coinValue(t.slot[s]));
            }
            if (coins > 0) {
                for (Player p : members) c.addCoins(p.getUniqueId(), coins, "Unfinished builds filled in");
                t.points += coins * members.size();
            }
            t.coins += coins;
        }
        payEmployeeOfTheMonth(c);
        publishResultDetail();
        List<Team> order = new ArrayList<>(teams.values());
        order.sort((a, b) -> b.built != a.built ? b.built - a.built : b.coins - a.coins);
        c.broadcast("§6§lBuild Mart §7- builds completed:");
        for (Team t : order) c.broadcast("  " + c.sideLabel(t.side) + "§7: §f" + t.built + " §7(" + t.coins + "⛃)");
    }

    /**
     * [MCC] Employee of the Month: in each category the top 3 teams get coins.employee-of-the-month (100 / 50 / 25) as a
     * team pool. Categories: most stars (Entrepreneur), most builds (Line Cook), highest average stars per completed build
     * (Quality Assurance). Only teams with at least one completed build rank; tied teams split the sum of their places.
     */
    private void payEmployeeOfTheMonth(McmGameContext c) {
        if (eotm.length == 0) return;
        eotmCategory(c, "Entrepreneur", "most stars", t -> t.stars);
        eotmCategory(c, "Line Cook", "most builds", t -> t.built);
        eotmCategory(c, "Quality Assurance", "highest average stars", t -> t.built > 0 ? t.stars / (double) t.built : 0);
    }

    private void eotmCategory(McmGameContext c, String title, String what, java.util.function.ToDoubleFunction<Team> score) {
        List<Team> ranked = new ArrayList<>();
        for (Team t : teams.values()) if (t.built > 0 && score.applyAsDouble(t) > 0) ranked.add(t);
        ranked.sort((a, b) -> Double.compare(score.applyAsDouble(b), score.applyAsDouble(a)));
        int place = 1, i = 0;
        List<String> lines = new ArrayList<>();
        while (i < ranked.size() && place <= eotm.length) {
            double v = score.applyAsDouble(ranked.get(i));
            int j = i;
            while (j < ranked.size() && Math.abs(score.applyAsDouble(ranked.get(j)) - v) < 1e-9) j++;
            int tied = j - i;
            double pool = com.mcm.api.McmCoins.tiedShare(eotm, place, tied);
            for (int k = i; k < j; k++) {
                Team t = ranked.get(k);
                if (pool > 0) {
                    c.addTeamCoins(t.side, pool, "Employee of the Month: " + title + " #" + place);
                    t.points += (int) Math.round(pool);
                }
                lines.add("  §e#" + place + " " + c.sideLabel(t.side) + " §7(+" + com.mcm.api.McmCoins.format(pool) + " team coins)");
            }
            place += tied;
            i = j;
        }
        if (lines.isEmpty()) return;
        c.broadcast("§6§lEmployee of the Month §7- §e" + title + " §7(" + what + "):");
        for (String l : lines) c.broadcast(l);
    }

    private List<Player> members(Team t) {
        List<Player> out = new ArrayList<>();
        for (var e : sideOf.entrySet()) if (e.getValue().equals(t.side)) { Player p = Bukkit.getPlayer(e.getKey()); if (p != null) out.add(p); }
        return out;
    }

    /** room, slot of a copy plot build volume containing the block, or null. */
    private int[] copyPlotAt(Block b) {
        int y = b.getY();
        if (y <= MallMap.PLOT_FLOOR_Y || y > MallMap.PLOT_FLOOR_Y + BuildDef.MAX_H) return null;
        int room = MallMap.roomAt(b.getX(), b.getZ());
        if (room < 0) return null;
        if (Math.abs(b.getZ() - MallMap.copyZ()) > 3) return null;
        for (int s = 0; s < 3; s++) if (Math.abs(b.getX() - MallMap.plotX(room, s)) <= 3) return new int[]{room, s};
        return null;
    }

    private boolean ownPlot(Player p, Block b) {
        Team t = teamOf(p);
        int[] at = copyPlotAt(b);
        return t != null && at != null && at[0] == t.room && t.slot[at[1]] != null;
    }

    // ================================================================= stock

    private Block blockAt(long k) {
        int x = (int) (k >> 38), z = (int) ((k << 26) >> 38), y = (int) (k & 0xFFF);
        if (y >= 2048) y -= 4096;
        return world.getBlockAt(x, y, z);
    }

    private void resetStock() {
        for (var e : map.stock.entrySet()) {
            Block b = blockAt(e.getKey());
            if (!b.getBlockData().equals(e.getValue())) b.setBlockData(e.getValue(), false);
        }
        regrow.clear();
    }

    private void clearAllRooms() {
        for (int r = 0; r < MallMap.ROOMS; r++) {
            for (int s = 0; s < 3; s++) {
                clearVolume(MallMap.plotX(r, s), MallMap.templateZ(), true);
                clearVolume(MallMap.plotX(r, s), MallMap.copyZ(), true);
                Block c = world.getBlockAt(MallMap.plotX(r, s) - 6, MallMap.FY + 1, MallMap.copyZ() + 6);
                if (c.getState() instanceof Container ct) ct.getInventory().clear();
            }
            MallMap.Box b = MallMap.roomBox(r);
            for (int z = b.z1(); z <= b.z2(); z++) {
                Block f = world.getBlockAt(b.x2() - 1, MallMap.FY + 1, z);
                if (f.getState() instanceof Container ct) ct.getInventory().clear();
            }
        }
    }

    private void spawnLabels() {
        for (MallMap.Label l : map.labels) {
            TextDisplay td = world.spawn(new Location(world, l.x(), l.y(), l.z()), TextDisplay.class, e -> {
                e.setBillboard(Display.Billboard.CENTER);
                e.setPersistent(false);
                e.addScoreboardTag(ENT_TAG);
                e.text(lc(l.text()));
                e.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(), new org.joml.AxisAngle4f(),
                        new org.joml.Vector3f(l.scale(), l.scale(), l.scale()), new org.joml.AxisAngle4f()));
                if (l.text().startsWith("§0")) e.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            });
            entities.add(td);
        }
    }

    // ================================================================= blueprint gallery + gold builds

    /*
     * MCC Pride 25 "Blueprint Update" (bm-3/downloads/big_sales.wikitext, bm-2/notes.md §2-§5, BUILDS.md):
     *   - seven blueprint pads in the central hall, restocked every 90 s with 2x1*, 2x2*, 1x3*, 1x4*, 1x5* builds
     *   - pick a build by pressing the button on the gold post in front of its pad; three builds at a time
     *   - a pad whose build is already on a team's plot does not rotate out (that is how MCC lets you repeat a build)
     *   - a Gold Build pad next to them: 7 stars, first one 4:00 in, rotated every 2:00, no reference copy, two minutes
     *     to finish it or the placed blocks are removed (MCC 14 added golds, P25 gave them their own plot).
     *
     * Where: the classic mall has no gallery (MCC 3-13 had none), so it goes in the mall plaza, the central hall
     * (bm-1 §3: "central plaza ... giant MCC facade over the build-zone entrance"), as a 3x3 pad lattice flush with the
     * floor: 7 blueprints + the gold pad + one decorative checkered pad, exactly MCC's 3x3 (bm-2/frames/gallery/01,05).
     * The blueprints keep their own themed floor and the same models as the team plots (bm-2/frames/gallery/03).
     */

    static final int GAL_X0 = -24, GAL_Z0 = 8, GAL_PITCH = 12;      // 3x3 lattice in the plaza (x -28..4, z 4..36)
    /** column,row of the nine pads in the 3x3: seven blueprints, the gold pad at (1,2), nothing at (1,1). */
    private static final int[][] GAL_SPOTS = {{0, 0}, {1, 0}, {2, 0}, {0, 1}, {2, 1}, {0, 2}, {1, 2}, {2, 2}};

    private int goldFirst() { return fast ? 30 : goldFirstSeconds; }
    private int goldEvery() { return fast ? 60 : goldEverySeconds; }
    private int goldWindow() { return fast ? 45 : goldWindowSeconds; }

    private GalleryPad goldPad() {
        for (GalleryPad p : gallery) if (p.gold()) return p;
        return null;
    }

    /** The 14 builds MCC used as Golden Builds: the "gold": true flag the build files carry (bm-3 build list). */
    private Set<String> loadGoldIds() {
        Set<String> out = new HashSet<>();
        try (var jar = new java.util.jar.JarFile(pluginFile())) {
            for (var en = jar.entries(); en.hasMoreElements(); ) {
                var entry = en.nextElement();
                if (!entry.getName().startsWith("builds/") || !entry.getName().endsWith(".json")) continue;
                try (var in = jar.getInputStream(entry)) {
                    JsonObject o = JsonParser.parseReader(new java.io.InputStreamReader(in,
                            java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                    if (o.has("gold") && o.get("gold").getAsBoolean() && o.has("id")) out.add(o.get("id").getAsString());
                } catch (Exception ignored) {
                    // one unreadable build file must not stop the game
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Build Mart: could not read the golden-build flags (" + e + "); any build can be gold");
        }
        return out;
    }

    private static int[] galCentre(int index) {
        int[] s = GAL_SPOTS[index];
        return new int[]{GAL_X0 + s[0] * GAL_PITCH, GAL_Z0 + s[1] * GAL_PITCH};
    }

    /** Static gallery structure: 9x9 pads flush with the plaza floor, the selection posts, the gold arch, a sign. */
    private void buildGallery() {
        if (world == null) return;
        gallery.clear();
        padPosts.clear();
        for (int i = 0; i < GAL_SPOTS.length; i++) {
            int[] c = galCentre(i);
            GalleryPad p = new GalleryPad(i, c[0], c[1]);
            p.tier = GAL_SPOTS[i][0] == 1 && GAL_SPOTS[i][1] == 2 ? 7 : 1;
            gallery.add(p);
        }
        int k = 0;
        for (GalleryPad p : gallery) if (!p.gold()) p.tier = galleryTiers.get(k++);
        for (GalleryPad p : gallery) {
            for (int dx = -4; dx <= 4; dx++)
                for (int dz = -4; dz <= 4; dz++) {
                    boolean rim = Math.abs(dx) == 4 || Math.abs(dz) == 4;
                    Material m = rim ? (p.gold() ? Material.GOLD_BLOCK : Material.STONE_BRICKS) : Material.GRAY_CONCRETE;
                    world.getBlockAt(p.x + dx, MallMap.FY, p.z + dz).setType(m, false);
                }
            post(p);
            if (p.gold()) goldArch(p);
        }
        // the ninth pad of MCC's 3x3 is decorative: a black/white checkered patch (bm-2/frames/gallery/01)
        int dx = GAL_X0 + GAL_PITCH, dz = GAL_Z0 + GAL_PITCH;
        for (int x = -4; x <= 4; x++)
            for (int z = -4; z <= 4; z++) {
                boolean rim = Math.abs(x) == 4 || Math.abs(z) == 4;
                Material m = rim ? Material.SMOOTH_QUARTZ : ((x + z) & 1) == 0 ? Material.BLACK_CONCRETE : Material.WHITE_CONCRETE;
                world.getBlockAt(dx + x, MallMap.FY, dz + z).setType(m, false);
            }
        setCurtain(true);
    }

    /** The selection post: gold frame, red body, big red button cap (bm-2/frames/gallery/09). */
    private void post(GalleryPad p) {
        int x = p.x, z = p.z + 5;
        world.getBlockAt(x, MallMap.FY + 1, z).setType(Material.GOLD_BLOCK, false);
        world.getBlockAt(x, MallMap.FY + 2, z).setType(Material.RED_CONCRETE, false);
        world.getBlockAt(x, MallMap.FY + 3, z).setType(Material.RED_CONCRETE, false);
        for (int y = MallMap.FY + 1; y <= MallMap.FY + 3; y++) padPosts.put(MallMap.key(x, y, z), p);
    }

    /**
     * pfb #52: make the post read as the thing to click - a glowing red outline on the button cap and a
     * "RIGHT-CLICK" label floating just in front of it (text displays have no hitbox, so clicks still reach the post).
     */
    private void postMarkers(GalleryPad p) {
        int x = p.x, z = p.z + 5;
        BlockDisplay cap = world.spawn(new Location(world, x - 0.01, MallMap.FY + 3 - 0.01, z - 0.01), BlockDisplay.class, e -> {
            e.setBlock(Material.RED_CONCRETE.createBlockData());
            e.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(), new org.joml.AxisAngle4f(),
                    new org.joml.Vector3f(1.02f, 1.02f, 1.02f), new org.joml.AxisAngle4f()));
            e.setGlowing(true);
            e.setGlowColorOverride(p.gold() ? Color.YELLOW : Color.RED);
            e.setPersistent(false);
            e.addScoreboardTag(ENT_TAG);
        });
        entities.add(cap);
        holo(x + 0.5, MallMap.FY + 1.6, z + 1.4).text(lc("§e§l▶ RIGHT-CLICK ◀\n§fthe red post to pick"));
    }

    /** Red/white striped arch behind the gold pad, with the purple "???" curtain MCC keeps closed between golds. */
    private void goldArch(GalleryPad p) {
        int z = p.z - 5;
        for (int dx = -4; dx <= 4; dx++) {
            if (Math.abs(dx) == 4)
                for (int y = MallMap.FY + 1; y <= MallMap.FY + 5; y++)
                    world.getBlockAt(p.x + dx, y, z).setType(Material.QUARTZ_PILLAR, false);
            world.getBlockAt(p.x + dx, MallMap.FY + 6, z)
                    .setType((dx & 1) == 0 ? Material.RED_CONCRETE : Material.WHITE_CONCRETE, false);
        }
    }

    private void setCurtain(boolean closed) {
        GalleryPad p = goldPad();
        if (p == null || world == null) return;
        int z = p.z - 5;
        for (int dx = -3; dx <= 3; dx++)
            for (int y = MallMap.FY + 1; y <= MallMap.FY + 4; y++)
                world.getBlockAt(p.x + dx, y, z).setType(closed ? Material.PURPLE_STAINED_GLASS : Material.AIR, false);
    }

    private TextDisplay holo(double x, double y, double z) {
        TextDisplay td = world.spawn(new Location(world, x, y, z), TextDisplay.class, e -> {
            e.setBillboard(Display.Billboard.CENTER);
            e.setPersistent(false);
            e.setShadowed(true);
            e.addScoreboardTag(ENT_TAG);
        });
        entities.add(td);
        return td;
    }

    /** Stock the seven pads, reset the gold cycle and spawn the pad holograms. Called from start(). */
    private void startGallery() {
        if (!galleryEnabled) return;
        buildGallery();
        allPool.clear();
        allPool.addAll(builds);
        Collections.shuffle(allPool, random);
        stockNo = 0;
        tierPools.clear();
        goldPool.clear();
        List<BuildDef> gl = new ArrayList<>();
        for (BuildDef d : builds) if (goldIds.contains(d.id)) gl.add(d);
        Collections.shuffle(gl, random);
        goldPool.addAll(gl);
        goldBuild = null;
        goldOpen = false;
        goldUntilTick = 0;
        goldNextTick = 0;
        for (GalleryPad p : gallery) {
            p.build = p.gold() ? null : draw(p.tier, null);
            p.pending = null;
            p.appearTick = 0;
            placePad(p);
        }
        setCurtain(true);
        for (GalleryPad p : gallery) {
            postMarkers(p);
            p.holo = holo(p.x + 0.5, MallMap.FY + 4.2, p.z + 3.8);
            if (p.gold()) p.floorHolo = holo(p.x + 0.5, MallMap.FY + 1.2, p.z + 4.3);
        }
        holo(GAL_X0 + GAL_PITCH + 0.5, MallMap.FY + 8.0, GAL_Z0 + 2.0)
                .text(lc("§b§lBLUEPRINT GALLERY\n§7right-click the red button\n§7to pick a build"));
        for (GalleryPad p : gallery) galleryHolo(p);
    }

    /** Put the pad's build (floor + model) on the plaza floor, or leave the grey empty pad. */
    private void placePad(GalleryPad p) {
        int x0 = p.x - 3, z0 = p.z - 3;
        clearBox(x0, MallMap.FY, z0, 7, BuildDef.MAX_H + 2, 7);
        if (p.build == null) {
            for (int x = 0; x < 7; x++)
                for (int z = 0; z < 7; z++)
                    world.getBlockAt(x0 + x, MallMap.FY, z0 + z).setType(Material.GRAY_CONCRETE, false);
            return;
        }
        placeFloorAt(x0, MallMap.FY, z0, p.build);
        placeBuildAt(x0, MallMap.FY + 1, z0, p.build);
        // Gallery display only: an invisible lid over open water/lava in the floor, so nobody falls into a pond
        // they cannot climb out of (Fancy Flamingos: water 2 below the rim). The model itself is unchanged.
        for (int z = 0; z < 7; z++)
            for (int x = 0; x < 7; x++) {
                Material fm = p.build.floor[z][x].getMaterial();
                if (fm != Material.WATER && fm != Material.LAVA) continue;
                if (world.getBlockAt(x0 + x, MallMap.FY + 1, z0 + z).getType().isAir())
                    world.getBlockAt(x0 + x, MallMap.FY + 1, z0 + z).setType(Material.BARRIER, false);
            }
    }

    private void galleryHolo(GalleryPad p) {
        if (p.holo == null || !p.holo.isValid()) return;
        if (p.gold()) {
            int in = goldNextTick > 0 ? secondsToGold() : goldFirst();
            if (!goldEnabled)
                p.holo.text(lc("§8§l???\n§6Golden Build\n§8disabled"));
            else if (goldOpen && goldBuild != null)
                p.holo.text(lc("§f§l" + goldBuild.name + "\n§6Golden Build\n§e★×" + goldStars));
            else
                p.holo.text(lc("§8§l???\n§6Golden Build\n§7in §f" + mmss(in)));
            if (p.floorHolo != null && p.floorHolo.isValid())
                p.floorHolo.text(lc(!goldEnabled ? "§8gold builds are off"
                        : goldOpen ? "§e★×" + goldStars + " §7- §f" + mmss(secondsToGoldLeft()) + " §7left"
                        : "§7Golden Build in §f" + mmss(in)));
            return;
        }
        if (p.build == null) {
            p.holo.text(lc("§7This blueprint\n§7will appear soon..."));
            return;
        }
        StringBuilder sb = new StringBuilder("§f§l").append(p.build.name).append("\n§e").append(p.build.starString());
        sb.append("\n§7Materials:");
        int n = 0;
        for (var e : p.build.materials.entrySet()) {
            if (n++ == 10) { sb.append("\n§8+").append(p.build.materials.size() - 10).append(" more"); break; }
            sb.append("\n§f").append(Canonical.nice(e.getKey())).append(" §8").append(e.getValue()).append('x');
        }
        p.holo.text(lc(sb.toString()));
    }

    private BuildDef draw(int tier, BuildDef avoid) {
        // Easy start: the first stockings only offer small builds (gallery.ramp-max-blocks), then the normal tiers apply.
        if (stockNo < rampCaps.size() && tier != 7) {
            int cap = rampCaps.get(stockNo);
            List<BuildDef> small = new ArrayList<>();
            for (BuildDef d : builds) if (d.blockCount <= cap && d != avoid && !onAnyPad(d) && !inUse(d)) small.add(d);
            if (!small.isEmpty()) return small.get(random.nextInt(small.size()));
        }
        // owner 2026-12-04 ("I kept seeing the same ones"): the catalogue has a single 1-star build, so the second
        // 1-star pad used to fall through to allPool in the same order every restock. Now an empty/used-up tier
        // borrows from the nearest tier (1 -> 2, 5 -> 4 -> 3 ...), each tier a rotating shuffled pool.
        for (int dist = 0; dist <= 4; dist++) {
            for (int t : dist == 0 ? new int[]{tier} : new int[]{tier + dist, tier - dist}) {
                if (t < 1 || t > 5) continue;
                LinkedList<BuildDef> pool = tierPools.computeIfAbsent(t, k -> {
                    List<BuildDef> l = new ArrayList<>();
                    for (BuildDef d : builds) if (d.stars == k) l.add(d);
                    Collections.shuffle(l, random);
                    return new LinkedList<>(l);
                });
                for (int i = 0; i < pool.size(); i++) {
                    BuildDef d = pool.pollFirst();
                    pool.addLast(d);
                    if (d != avoid && !onAnyPad(d) && !inUse(d)) return d;
                }
            }
        }
        for (BuildDef d : allPool) if (d != avoid && !onAnyPad(d) && !inUse(d)) return d;   // nothing free anywhere
        return allPool.isEmpty() ? null : allPool.get(0);
    }

    private BuildDef drawGold() {
        if (goldPool.isEmpty()) {                       // no gold flags in the catalogue: any build can be the gold
            List<BuildDef> l = new ArrayList<>(builds);
            Collections.shuffle(l, random);
            goldPool.addAll(l);
        }
        for (int i = 0; i < goldPool.size(); i++) {
            BuildDef d = goldPool.pollFirst();
            goldPool.addLast(d);
            if (d != goldBuild && !onAnyPad(d) && !inUse(d)) return d;
        }
        return goldPool.isEmpty() ? null : goldPool.peekFirst();
    }

    private boolean onAnyPad(BuildDef d) {
        for (GalleryPad p : gallery) if (p.build == d || p.pending == d) return true;
        return false;
    }

    private boolean inUse(BuildDef d) {
        for (Team t : teams.values()) for (int s = 0; s < 3; s++) if (t.slot[s] == d) return true;
        return false;
    }

    private void restockGallery() {
        galleryRestockTick += galleryRestockSeconds * 20L;
        stockNo++;
        int n = 0;
        for (GalleryPad p : gallery) {
            if (p.gold() || p.pending != null || p.build == null) continue;
            if (inUse(p.build)) continue;                         // MCC: a build on a team plot does not rotate out
            BuildDef old = p.build;
            p.build = null;
            placePad(p);                                          // model removed, pad greyed
            p.pending = draw(p.tier, old);
            p.appearTick = tick + galleryAppearTicks;
            n++;
        }
        if (n > 0) broadcast("§bBlueprint pads now have new builds!");
    }

    /** Once a second: the gold cycle, restocks, the "appears soon" pause, the holograms and the gold bar. */
    private void gallerySecond() {
        if (!galleryEnabled) return;
        goldSecond();
        if (galleryRestockTick > 0 && tick >= galleryRestockTick) restockGallery();
        for (GalleryPad p : gallery) {
            if (p.pending != null && tick >= p.appearTick) {
                p.build = p.pending;
                p.pending = null;
                placePad(p);
            }
            galleryHolo(p);
        }
        updateGoldBar();
    }

    private int secondsToGold() {
        if (goldNextTick <= 0) return goldFirst();
        return (int) Math.max(0, (goldNextTick - tick + 19) / 20);
    }
    private int secondsToGoldLeft() { return (int) Math.max(0, (goldUntilTick - tick + 19) / 20); }

    private void goldSecond() {
        if (!goldEnabled) return;
        if (goldOpen && tick >= goldUntilTick) expireGold();
        if (!goldOpen && goldNextTick > 0 && tick >= goldNextTick) openGold();
    }

    /** The Gold Build appears on its pad: 7 stars, gold look, no reference copy, two minutes (MCC P25). */
    private void openGold() {
        BuildDef d = drawGold();
        GalleryPad pad = goldPad();
        if (d == null || pad == null) return;
        goldBuild = d;
        goldOpen = true;
        goldUntilTick = tick + goldWindow() * 20L;
        goldNextTick = goldUntilTick + galleryAppearTicks;
        goldCountdownFrom = tick;
        pad.build = d;
        pad.pending = null;
        placePad(pad);
        setCurtain(false);
        broadcast("§6§lGolden Build! §e" + d.name + " §7(" + "★".repeat(goldStars) + "§7) is on the gold pad in the "
                + "Blueprint Gallery — " + mmss(goldWindow()) + " to copy it from memory!");
        for (Player p : online()) {
            if (!McmFx.packSound(p, "mcc.build_mart.golden_build", 0.8f, 1f)) p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
            McmFx.title(p, Title.title(lc("§6§lGOLDEN BUILD!"), lc("§e" + d.name + " §7— " + mmss(goldWindow())),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2000), Duration.ofMillis(400))));
        }
    }

    /** The gold's two minutes are up: every unfinished gold plot is cleared and its slot freed (MCC P25). */
    private void expireGold() {
        BuildDef d = goldBuild;
        goldOpen = false;
        goldBuild = null;
        goldCountdownFrom = tick;
        if (d != null) {
            for (Team t : teams.values()) {
                for (int s = 0; s < 3; s++) {
                    if (!t.goldSlot[s] || t.slot[s] != d) continue;
                    setSlot(t, s, null, false);
                    dirty.remove((long) t.room * 3 + s);
                    for (Player p : members(t)) {
                        p.sendMessage(lc("§cThe Golden Build §e" + d.name
                                + " §cwas removed — a gold build can't be finished after its 2 minutes."));
                        p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.6f, 0.7f);
                    }
                }
            }
            broadcast("§7The Golden Build §e" + d.name + " §7is gone. The next one is in " + mmss(goldEvery()) + ".");
        }
        GalleryPad pad = goldPad();
        if (pad != null) {
            pad.build = null;
            pad.pending = null;
            placePad(pad);
        }
        setCurtain(true);
    }

    private void updateGoldBar() {
        if (!goldEnabled || !playing) return;
        String text;
        double progress;
        if (goldOpen && goldBuild != null) {
            text = "§6GOLDEN BUILD: §f" + goldBuild.name + " §7- §e" + mmss(secondsToGoldLeft());   // MCC top-bar colours
            progress = Math.max(0, Math.min(1, (goldUntilTick - tick) / (double) (goldWindow() * 20)));
        } else {
            text = "§fGOLDEN BUILD IN: §e" + mmss(secondsToGold());   // MCC: white label, yellow time
            long span = Math.max(20, goldNextTick - goldCountdownFrom);
            progress = Math.max(0, Math.min(1, 1 - (goldNextTick - tick) / (double) span));
        }
        for (Player p : online()) {
            BossBar b = goldBars.get(p.getUniqueId());
            if (b == null) {
                b = Bukkit.createBossBar(text, BarColor.YELLOW, BarStyle.SOLID);
                goldBars.put(p.getUniqueId(), b);
            }
            if (!b.getPlayers().contains(p)) b.addPlayer(p);
            b.setTitle(text);
            b.setProgress(progress);
        }
    }

    private void removeGoldBars() {
        for (BossBar b : goldBars.values()) b.removeAll();
        goldBars.clear();
    }

    /** Right-clicked a selection post: send that blueprint to the team's first free plot (MCC P25). */
    private void select(Player p, GalleryPad pad) {
        if (!playing) { actionBar(p, "§7The gallery opens when the game starts"); return; }
        Team t = teamOf(p);
        if (t == null) return;
        if (pad.gold() && !goldOpen) {
            actionBar(p, "§6No Golden Build right now §7- the next one is in " + mmss(secondsToGold()));
            return;
        }
        BuildDef d = pad.build;
        if (d == null) { actionBar(p, "§7This blueprint will appear soon..."); return; }
        for (int s = 0; s < 3; s++)
            if (t.slot[s] == d) { actionBar(p, "§eYour team is already working on " + d.name); return; }
        if (t.picked.contains(d.id)) {
            actionBar(p, "§cYour team has already built " + d.name + " §7- pick a different blueprint");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1f);
            return;
        }
        int free = -1;
        for (int s = 0; s < 3; s++) if (t.slot[s] == null) { free = s; break; }
        if (free < 0) { actionBar(p, "§cAll 3 plots are busy - finish a build first!"); return; }
        setSlot(t, free, d, pad.gold());
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.6f);
        p.sendMessage(lc("§b" + d.name + " §7" + (pad.gold() ? "(§6★×" + goldStars + "§7 gold)" : "(" + d.starString() + "§7)")
                + " §f-> plot #" + (free + 1) + (pad.gold() ? " §7- no reference, copy it from the gallery!" : "")));
        for (Player o : members(t)) if (o != p)
            o.sendMessage(lc("§b" + p.getName() + " §fpicked §e" + d.name + " §7for plot #" + (free + 1)));
    }

    private static String mmss(int seconds) {
        int s = Math.max(0, seconds);
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    // ================================================================= book

    private ItemStack book(Team t) {
        ItemStack it = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta m = (BookMeta) it.getItemMeta();
        m.setTitle("Shopping List");
        m.setAuthor("Build Mart");
        m.displayName(lc("§eShopping List").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        List<Component> pages = new ArrayList<>();
        for (int s = 0; s < 3; s++) {
            BuildDef d = t.slot[s];
            if (d == null) continue;
            List<String> lines = new ArrayList<>();
            for (var e : d.materials.entrySet()) lines.add("§0" + Canonical.nice(e.getKey()) + " §8" + e.getValue() + "x");
            int i = 0;
            boolean first = true;
            do {
                StringBuilder sb = new StringBuilder();
                if (first) {
                    sb.append("§l").append(d.name).append("§r\n");
                    if (t.goldSlot[s]) sb.append("§0Golden Build §6★×").append(goldStars).append("\n");
                    else sb.append("§6").append(d.starString()).append("\n");
                    sb.append("§0Materials:\n");
                }
                int max = first ? 9 : 12;
                for (int k = 0; k < max && i < lines.size(); k++) sb.append(lines.get(i++)).append('\n');
                pages.add(lc(sb.toString()));
                first = false;
            } while (i < lines.size());
        }
        if (pages.isEmpty()) pages.add(lc("§7Your plots are empty.\n§0Pick a blueprint in the Blueprint Gallery (mall plaza)."));
        m.pages(pages);
        m.getPersistentDataContainer().set(bookKey, PersistentDataType.BYTE, (byte) 1);
        m.getPersistentDataContainer().set(kitKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    private void refreshBooks(Team t) {
        if (!bookEnabled || !running) return;
        for (Player p : members(t)) {
            ItemStack[] inv = p.getInventory().getContents();
            int at = 8;
            for (int i = 0; i < inv.length; i++)
                if (inv[i] != null && inv[i].hasItemMeta() && inv[i].getItemMeta().getPersistentDataContainer().has(bookKey)) {
                    at = i; p.getInventory().setItem(i, null);
                }
            if (p.getInventory().getItem(at) == null) p.getInventory().setItem(at, book(t));
            else p.getInventory().addItem(book(t));
        }
    }

    // ================================================================= HUD

    private void updateSidebar() {
        if (ctx == null) return;
        // MCC (bm-2 ui/02, pfb #51): no builds-completed ranking; the coins block then each team's BUILD SLOTS
        List<String> lines = new ArrayList<>();
        // owner 2026-12-04: no "Gold in:" row in the sidebar (not MCC; the gold gallery is announced in chat / the top bar)
        ctx.setSidebarLines(lines);
        ctx.setSidebarFooter(this::buildSlotLines);
    }

    /** MCC sidebar: {@code BUILD SLOTS:} then {@code ↳ Empty Plot #n} or {@code ↳ <build> (x<stars> ★)} for the player's team. */
    private List<String> buildSlotLines(java.util.UUID id) {
        String side = sideOf.get(id);
        Team t = side == null ? null : teams.get(side);
        if (t == null) return List.of();
        List<String> out = new ArrayList<>();
        out.add("§aBUILD SLOTS:");
        for (int s = 0; s < 3; s++) {
            BuildDef d = t.slot[s];
            if (d == null) out.add("§7 ↳ §fEmpty Plot §7#" + (s + 1));
            else out.add("§7 ↳ §f" + d.name + (t.goldSlot[s] ? " §6(x" + goldStars + " ★)" : " §e(x" + d.stars + " ★)"));
        }
        return out;
    }

    void actionBar(Player p, String s) { McmFx.actionBar(p, lc(s)); }

    private void broadcast(String s) {
        if (ctx != null) ctx.broadcast(s); else Bukkit.broadcast(lc(s));
    }

    static Component lc(String s) { return LegacyComponentSerializer.legacySection().deserialize(s); }

    private void tutorial() {
        // MCC 13 how-to-play card, word for word (bm-1/frames/021550, 021610, 021620)
        broadcast("§e§lWelcome to Big Sales at Build Mart!");
        broadcast("§fBuild Mart is a speed-building challenge! You have " + (secondsLeft / 60) + " minutes to run out into Build Mart, "
                + "collect resources, bring them back to your plot, and build as many monuments as you can!");
        broadcast("§fEach team has their own private build zone. You'll have templates of §lthree§f different builds "
                + "that you must copy in the neighbouring build plots. As you complete builds, new ones will spawn.");
        broadcast("§fUse your trolley to make traversing Build Mart faster. "
                + "§c- But be careful you don't fall in any holes, as you'll lose all the resources you're carrying.");
        broadcast("§b§lBlock Finder§f: right-click the compass in slot 6, pick a block your plots still need, and it glows on "
                + "its shelf for you (arrow, distance and department in the action bar). You still have to walk there and mine it.");
        broadcast("§7Extra tips: use the provided furnaces and crafting tables to create anything you can't find around Build Mart.");
        // MCC Pride 25 Blueprint Update + MCC 14 gold builds (big_sales.wikitext, bm-2/notes.md)
        broadcast("§b§lBlueprint Gallery§f: the pads in the mall plaza. Right-click the red button on the post in front of a "
                + "pad to send that build to your first free plot. Three builds at a time — a finished plot frees up.");
        broadcast("§6§lGolden Builds§f: one appears on the gold pad 4:00 in, then every 2:00. It is worth 7 stars, has no "
                + "reference copy, and if you don't finish it within 2 minutes the blocks are removed.");
    }

    // ================================================================= events

    private boolean ours(World w) { return running && w == world; }

    /** owner 2026-12-15: the build-room furnaces smelt instantly (1 tick per item). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFurnaceStart(org.bukkit.event.inventory.FurnaceStartSmeltEvent e) {
        if (ours(e.getBlock().getWorld())) e.setTotalCookTime(1);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (!ours(p.getWorld())) return;
        if (!isParticipant(p)) { if (p.getGameMode() != GameMode.CREATIVE) e.setCancelled(true); return; }
        e.setCancelled(true);
        if (!playing) return;
        Block b = e.getBlock();
        long k = MallMap.key(b.getX(), b.getY(), b.getZ());
        BlockData st = map.stock.get(k);
        if (st != null) {
            ItemStack drop = new ItemStack(BuildDef.itemOf(st));
            if (!p.getInventory().addItem(drop).isEmpty()) { actionBar(p, "§cYour inventory is full!"); return; }
            b.setType(Material.AIR, false);
            regrow.put(k, tick + regrowTicks);
            p.playSound(b.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.4f, 1.4f);
            return;
        }
        if (ownPlot(p, b)) {
            BlockData bd = b.getBlockData();
            Material item = BuildDef.itemOf(bd);
            boolean giveBack = bd.getMaterial() != Material.NETHER_PORTAL && bd.getMaterial() != Material.WATER
                    && bd.getMaterial() != Material.LAVA && item != Material.BARRIER;
            b.setType(Material.AIR, true);
            if (giveBack) p.getInventory().addItem(new ItemStack(item));
            int[] at = copyPlotAt(b);
            dirty.add((long) at[0] * 3 + at[1]);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        if (!ours(p.getWorld())) return;
        if (!isParticipant(p)) { if (p.getGameMode() != GameMode.CREATIVE) e.setCancelled(true); return; }
        Block b = e.getBlockPlaced();
        if (!playing || !ownPlot(p, b)) {
            e.setCancelled(true);
            if (playing) actionBar(p, "§cYou can only build on your team's build plots!");
            return;
        }
        int[] at = copyPlotAt(b);
        dirty.add((long) at[0] * 3 + at[1]);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent e) {
        if (!ours(e.getPlayer().getWorld())) return;
        Block b = e.getBlockClicked().getRelative(e.getBlockFace());
        if (!playing || !ownPlot(e.getPlayer(), b)) { e.setCancelled(true); return; }
        int[] at = copyPlotAt(b);
        dirty.add((long) at[0] * 3 + at[1]);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        if (!ours(e.getPlayer().getWorld())) return;
        if (!playing || !ownPlot(e.getPlayer(), e.getBlockClicked())) e.setCancelled(true);
        else { int[] at = copyPlotAt(e.getBlockClicked()); dirty.add((long) at[0] * 3 + at[1]); }
    }

    @EventHandler(ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        if (!ours(e.getBlock().getWorld())) return;
        if (e.getPlayer() == null || copyPlotAt(e.getBlock()) == null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPortalCreate(PortalCreateEvent e) {
        if (!ours(e.getWorld())) return;
        for (var st : e.getBlocks()) if (copyPlotAt(st.getBlock()) == null) { e.setCancelled(true); return; }
        for (var st : e.getBlocks()) { int[] at = copyPlotAt(st.getBlock()); dirty.add((long) at[0] * 3 + at[1]); }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        if (e.getBlock().getWorld() != world) return;
        int[] to = copyPlotAt(e.getToBlock());
        if (to == null) { e.setCancelled(true); return; }
        dirty.add((long) to[0] * 3 + to[1]);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFade(BlockFadeEvent e) { if (e.getBlock().getWorld() == world) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onForm(BlockFormEvent e) { if (e.getBlock().getWorld() == world) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) { if (e.getBlock().getWorld() == world) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onDecay(LeavesDecayEvent e) { if (e.getBlock().getWorld() == world) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent e) { if (e.getFrom().getWorld() == world) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onEntityPortal(EntityPortalEvent e) { if (e.getFrom().getWorld() == world) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player && e.getEntity().getWorld() == world && running) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) { if (e.getEntity().getWorld() == world && running) e.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (ours(e.getPlayer().getWorld()) && isKit(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || !ours(p.getWorld())) return;
        if (e.getView().getTopInventory().getType() == InventoryType.CRAFTING) return;
        if (isKit(e.getCurrentItem()) || isKit(e.getCursor())
                || (e.getHotbarButton() >= 0 && isKit(p.getInventory().getItem(e.getHotbarButton())))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!ours(p.getWorld()) || e.getClickedBlock() == null || e.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) return;
        Block b = e.getClickedBlock();
        GalleryPad pad = padPosts.get(MallMap.key(b.getX(), b.getY(), b.getZ()));
        if (pad != null) {
            e.setCancelled(true);
            select(p, pad);
            return;
        }
        for (MallMap.Counter c : map.counters) {
            if (b.getX() == c.x() && b.getY() == c.y() && b.getZ() == c.z()) {
                e.setCancelled(true);
                if (!playing || !isParticipant(p)) return;
                Long cd = counterCd.get(p.getUniqueId());
                if (cd != null && cd > tick) return;
                counterCd.put(p.getUniqueId(), tick + 10);
                if (c.item() != Material.COAL && p.getInventory().contains(c.item())) { actionBar(p, "§eYou already have " + c.name()); return; }
                p.getInventory().addItem(new ItemStack(c.item(), c.item() == Material.COAL ? 8 : 1));
                p.playSound(b.getLocation(), Sound.BLOCK_BARREL_OPEN, 0.6f, 1.2f);
                return;
            }
        }
        if (b.getType() == Material.CHEST && isParticipant(p)) {
            Team t = teamOf(p);
            if (t == null || MallMap.roomAt(b.getX(), b.getZ()) != t.room) e.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (running) trolley.reclaim(e.getPlayer(), true);
        BossBar b = goldBars.remove(e.getPlayer().getUniqueId());
        if (b != null) b.removeAll();
    }

    // ================================================================= admin command

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] a) {
        if (a.length == 0) {
            say(sender, "/bm status | fast | fill <team> <slot> [rotate] | clear <team> <slot> | assign <team> <build> | "
                    + "list | stock | needcheck | regen | tp <mall|room> [n] | dump <mall|room|plot> | preview <build> [slot] | kit <player> | "
                    + "gallery [restock] | gold [now|clear] | reload");
            return true;
        }
        try {
            switch (a[0].toLowerCase(Locale.ROOT)) {
                case "stock" -> {
                    Map<Material, Integer> n = new TreeMap<>();
                    for (BlockData bd : map.stock.values()) n.merge(bd.getMaterial(), 1, Integer::sum);
                    StringBuilder sb = new StringBuilder("stock: " + map.stock.size() + " blocks, " + n.size() + " materials, "
                            + map.labels.size() + " labels, " + map.leds.size() + " blinking lamps: ");
                    sb.append(map.stockSummary());
                    n.forEach((m, c) -> sb.append(' ').append(m.name().toLowerCase()).append('=').append(c));
                    say(sender, sb.toString());
                    plugin.getLogger().info(sb.toString());
                }
                case "needcheck" -> {
                    // every build's shopping list (BuildDef.materials, the game's own canonical item) against the mall stock + counters
                    Set<Material> have = new TreeSet<>();
                    for (BlockData bd : map.stock.values()) have.add(BuildDef.itemOf(bd));
                    for (MallMap.Counter c : map.counters) have.add(c.item());
                    Map<Material, List<String>> miss = new TreeMap<>();
                    Set<Material> needed = new HashSet<>();
                    for (BuildDef d : builds)
                        for (Material m : d.materials.keySet()) {
                            needed.add(m);
                            if (!have.contains(m)) miss.computeIfAbsent(m, k -> new ArrayList<>()).add(d.id);
                        }
                    StringBuilder sb = new StringBuilder("needcheck: " + builds.size() + " builds need " + needed.size()
                            + " items, mall sells " + have.size() + ", MISSING " + miss.size());
                    miss.forEach((m, ids) -> sb.append(" | ").append(m.name().toLowerCase()).append(" <- ").append(String.join(",", ids)));
                    sb.append(" || ").append(map.stockSummary());
                    say(sender, sb.toString());
                    plugin.getLogger().info(sb.toString());
                }
                case "debug" -> { trolley.debug = !trolley.debug; say(sender, "trolley debug " + trolley.debug); }
                case "fast" -> { fast = !fast; say(sender, "Build Mart fast mode " + (fast ? "ON (3 s pregame, 4 min game)" : "OFF")); }
                case "reload" -> { loadConfig(); builds = BuildDef.loadAll(pluginFile(), plugin.getLogger()); say(sender, "reloaded, " + builds.size() + " builds"); }
                case "list" -> {
                    for (BuildDef d : builds) say(sender, d.id + " §7" + d.name + " " + d.starString() + " " + d.blockCount + " blocks "
                            + d.materials.size() + " materials" + (goldIds.contains(d.id) ? " §6GOLD" : ""));
                }
                case "gallery" -> {
                    if (a.length > 1 && a[1].equalsIgnoreCase("restock")) {
                        restockGallery();
                        say(sender, "gallery restocked - " + gallerySummary());
                    } else {
                        for (GalleryPad p : gallery) say(sender, (p.gold() ? "§6gold pad" : "pad " + (p.index + 1) + " (" + p.tier + "*)")
                                + " §7at " + p.x + "," + p.z + " -> " + (p.build == null ? "§8(empty)" : "§f" + p.build.id)
                                + (p.pending != null ? " §7appears soon: " + p.pending.id : ""));
                        say(sender, gallerySummary());
                    }
                }
                case "gold" -> {
                    String what = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "status";
                    switch (what) {
                        case "now" -> {
                            if (goldOpen) expireGold();
                            goldNextTick = tick;
                            openGold();
                            say(sender, "gold now: " + (goldBuild == null ? "none (gallery disabled?)" : goldBuild.id));
                        }
                        case "clear" -> { expireGold(); say(sender, "gold cleared"); }
                        default -> say(sender, "gold open=" + goldOpen + " build=" + (goldBuild == null ? "-" : goldBuild.id)
                                + " left=" + secondsToGoldLeft() + "s next=" + secondsToGold() + "s stars=" + goldStars
                                + " bonus=" + goldBonus + " (gold builds known: " + goldIds.size() + ")");
                    }
                }
                case "status" -> {
                    say(sender, "running=" + running + " playing=" + playing + " secondsLeft=" + secondsLeft + " trolleys=" + trolley.count());
                    for (Team t : teams.values()) {
                        StringBuilder sb = new StringBuilder("team " + t.room + " " + t.side + " built=" + t.built + " coins=" + t.coins + " points=" + t.points + " |");
                        for (int s = 0; s < 3; s++) {
                            BuildDef d = t.slot[s];
                            if (d == null) { sb.append(" [").append(s + 1).append(": empty]"); continue; }
                            Progress pr = evaluate(t, s);
                            sb.append(" [").append(s + 1).append(": ").append(d.id).append(' ').append(pr.correct).append('/').append(pr.total)
                                    .append(" wrong=").append(pr.wrong).append(']');
                        }
                        say(sender, sb.toString());
                    }
                }
                case "fill" -> {
                    Team t = team(sender, a[1]);
                    int s = Integer.parseInt(a[2]) - 1;
                    if (t.slot[s] == null) { say(sender, "slot empty"); return true; }
                    int px = MallMap.plotX(t.room, s);
                    clearVolume(px, MallMap.copyZ(), false);
                    placeBuild(px, MallMap.copyZ(), t.slot[s], a.length > 3 && a[3].equalsIgnoreCase("rotate") ? "rotate" : null, copyTurned);
                    dirty.add((long) t.room * 3 + s);
                    say(sender, "filled team " + t.room + " slot " + (s + 1) + " with " + t.slot[s].id + (a.length > 3 ? " (one stair rotated)" : ""));
                }
                case "clear" -> {
                    Team t = team(sender, a[1]);
                    int s = Integer.parseInt(a[2]) - 1;
                    setSlot(t, s, null);
                    say(sender, "cleared team " + t.room + " slot " + (s + 1));
                }
                case "assign" -> {
                    Team t = team(sender, a[1]);
                    BuildDef d = builds.stream().filter(x -> x.id.equalsIgnoreCase(a[2])).findFirst().orElse(null);
                    if (d == null) { say(sender, "unknown build " + a[2]); return true; }
                    int free = -1;
                    for (int s = 0; s < 3; s++) if (t.slot[s] == null) { free = s; break; }
                    if (free < 0) { say(sender, "REFUSED: all 3 plots of team " + t.room + " are busy - finish a build first"); return true; }
                    setSlot(t, free, d);
                    say(sender, "assigned " + d.id + " to team " + t.room + " slot " + (free + 1));
                }
                case "regen" -> {
                    NamespacedKey vk = new NamespacedKey(plugin, "mall_version");
                    if (world != null) world.getPersistentDataContainer().remove(vk);
                    ensureWorld();
                    say(sender, "regenerated");
                }
                case "tp" -> {
                    if (!(sender instanceof Player p)) { say(sender, "players only"); return true; }
                    if (a[1].equalsIgnoreCase("mall")) p.teleport(arrive());
                    else {
                        double[] s = MallMap.roomSpawn(a.length > 2 ? Integer.parseInt(a[2]) : 0);
                        p.teleport(new Location(world, s[0], s[1], s[2], (float) s[3], 0));
                    }
                }
                case "kit" -> { Player p = Bukkit.getPlayerExact(a[1]); if (p != null) giveKit(p); }
                case "preview" -> {
                    BuildDef d = builds.stream().filter(x -> x.id.equalsIgnoreCase(a[1])).findFirst().orElse(null);
                    if (d == null) { say(sender, "unknown build"); return true; }
                    int s = a.length > 2 ? Integer.parseInt(a[2]) - 1 : 0;
                    int px = MallMap.plotX(MallMap.ROOMS - 1, s);
                    clearVolume(px, MallMap.templateZ(), true);
                    placeFloor(px, MallMap.templateZ(), d, false);
                    placeBuild(px, MallMap.templateZ(), d, null, false);
                    say(sender, "preview " + d.id + " on room " + (MallMap.ROOMS - 1) + " template " + (s + 1) + " at " + px + "," + MallMap.templateZ());
                }
                case "fdump" -> {
                    // full-state dump for the preview renderers: bm fdump x1,y1,z1,x2,y2,z2 <name>
                    String[] c = a[1].split(",");
                    int x1 = Integer.parseInt(c[0]), y1 = Integer.parseInt(c[1]), z1 = Integer.parseInt(c[2]);
                    int x2 = Integer.parseInt(c[3]), y2 = Integer.parseInt(c[4]), z2 = Integer.parseInt(c[5]);
                    File dir = new File(plugin.getDataFolder(), "dumps");
                    dir.mkdirs();
                    File out = new File(dir, a[2] + ".mcmdump.gz");
                    try (var w = new java.io.PrintWriter(new java.io.OutputStreamWriter(new java.util.zip.GZIPOutputStream(
                            new java.io.FileOutputStream(out)), java.nio.charset.StandardCharsets.UTF_8))) {
                        w.println("MCMDUMP 1 " + (x2 - x1 + 1) + " " + (y2 - y1 + 1) + " " + (z2 - z1 + 1));
                        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) {
                            BlockData bd = world.getBlockAt(x, y, z).getBlockData();
                            if (!bd.getMaterial().isAir()) w.println((x - x1) + " " + (y - y1) + " " + (z - z1) + " " + bd.getAsString());
                        }
                    }
                    say(sender, "dumped " + out.getAbsolutePath());
                }
                case "dump" -> {
                    File dir = new File(plugin.getDataFolder(), "dumps");
                    dir.mkdirs();
                    String what = a[1].toLowerCase(Locale.ROOT);
                    Location lo, hi;
                    switch (what) {
                        case "mall" -> { MallMap.Box b = MallMap.MALL_BOUNDS;
                            lo = new Location(world, b.x1() - 1, 62, b.z1() - 1);
                            hi = new Location(world, b.x2() + 1, 91, b.z2() + 1); }
                        case "room" -> { MallMap.Box b = MallMap.roomBox(a.length > 2 ? Integer.parseInt(a[2]) : 0);
                            lo = new Location(world, b.x1(), 62, b.z1()); hi = new Location(world, b.x2(), 82, b.z2()); }
                        case "plot" -> { int px = MallMap.plotX(MallMap.ROOMS - 1, a.length > 2 ? Integer.parseInt(a[2]) - 1 : 0);
                            lo = new Location(world, px - 7, 63, MallMap.templateZ() - 6); hi = new Location(world, px + 7, 78, MallMap.templateZ() + 9); }
                        default -> {
                            String[] c = a[2].split(",");
                            lo = new Location(world, Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]));
                            hi = new Location(world, Integer.parseInt(c[3]), Integer.parseInt(c[4]), Integer.parseInt(c[5]));
                        }
                    }
                    File out = new File(dir, what + (a.length > 2 && !what.equals("mall") ? "_" + a[2].replace(',', '_') : "") + ".mcmdump.gz");
                    com.mcm.api.McmBuild.dumpRegion(world, lo, hi, out, r -> say(sender, "dumped " + out.getAbsolutePath()));
                }
                default -> say(sender, "unknown subcommand");
            }
        } catch (Exception ex) {
            say(sender, "error: " + ex);
        }
        return true;
    }

    private String gallerySummary() {
        StringBuilder sb = new StringBuilder("gallery:");
        for (GalleryPad p : gallery)
            sb.append(' ').append(p.gold() ? "GOLD" : p.tier + "*").append('=')
                    .append(p.build == null ? "-" : p.build.id);
        return sb.toString();
    }

    private Team team(CommandSender sender, String arg) {
        Player p = Bukkit.getPlayerExact(arg);
        if (p != null && teamOf(p) != null) return teamOf(p);
        int room = Integer.parseInt(arg);
        Team t = teamByRoom(room);
        if (t == null) throw new IllegalArgumentException("no team in room " + room);
        return t;
    }

    private void say(CommandSender s, String msg) {
        s.sendMessage(lc("§e[▶] §f" + msg));
        if (!(s instanceof org.bukkit.command.ConsoleCommandSender)) plugin.getLogger().info("[bm] " + msg.replaceAll("§.", ""));
    }

    // ---- championship results: exact per-round record (McmApi.putResultDetail, results page)
    private final java.util.List<java.util.Map<String, Object>> resultRounds = new java.util.ArrayList<>();
    private java.util.Map<String, Object> resultBadge;

    /** Records a round that just started (players released); returns its map so callers can add fields. */
    private java.util.Map<String, Object> recordRound(String map) {
        java.util.Map<String, Object> r = new java.util.LinkedHashMap<>();
        r.put("start", System.currentTimeMillis());
        if (map != null && !map.isEmpty()) r.put("map", map);
        resultRounds.add(r);
        publishResultDetail();
        return r;
    }

    // Per-build timing for the results page: one entry per (team, build) pick.
    private final java.util.List<java.util.Map<String, Object>> resultBuilds = new java.util.ArrayList<>();
    private final java.util.Map<Long, java.util.Map<String, Object>> openBuilds = new java.util.HashMap<>();

    private static String bareTeam(String side) {
        return side != null && side.startsWith("TEAM:") ? side.substring(5) : String.valueOf(side);
    }

    /** A build was put on a team's plot (picked from the gallery, assigned, or dealt): its timer starts now. */
    private void recordSelected(Team t, int s, BuildDef d) {
        long key = (long) t.room * 3 + s;
        openBuilds.remove(key);   // a replaced, unfinished build stays in the list with completed = null
        if (d == null) return;
        java.util.Map<String, Object> b = new java.util.LinkedHashMap<>();
        b.put("team", bareTeam(t.side));
        b.put("build", d.name);
        b.put("selected", System.currentTimeMillis());
        b.put("completed", null);
        b.put("place", null);
        b.put("filled", false);
        resultBuilds.add(b);
        openBuilds.put(key, b);
        publishResultDetail();
    }

    private void recordCompleted(Team t, int s, int place) {
        java.util.Map<String, Object> b = openBuilds.remove((long) t.room * 3 + s);
        if (b == null) return;
        b.put("completed", System.currentTimeMillis());
        b.put("place", place);
        publishResultDetail();
    }

    private void markFilled(Team t, int s, boolean filled) {
        java.util.Map<String, Object> b = openBuilds.get((long) t.room * 3 + s);
        if (b != null) b.put("filled", filled);
    }

    private void publishResultDetail() {
        try {
            java.util.Map<String, Object> d = new java.util.LinkedHashMap<>();
            d.put("rounds", new java.util.ArrayList<>(resultRounds));
            if (resultBadge != null) d.put("badge", resultBadge);
            d.put("builds", new java.util.ArrayList<>(resultBuilds));
            com.mcm.api.McmApi.putResultDetail("buildmart", d);
        } catch (NoSuchMethodError | NoClassDefFoundError | RuntimeException ignored) { }
    }
}
