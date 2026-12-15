package com.mcm.games.gridrunners;

import com.mcm.api.McmBuild;
import com.mcm.api.McmCoins;
import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.data.Ageable;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.MagmaCube;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Snowball;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Grid Runners as played at the MCC x Minecraft 15th Anniversary Party, on the converted Noxcrew map
 * ({@code mcc15_gridrunners}). Every team gets its own copy (lane) of the course and runs it at its own pace: it clears
 * eight challenge rooms in a fixed order (the doors of a team's lane open when THAT team clears a room), then sprints to
 * the finish. All teams share one 12:00 clock. Nobody can be hurt. Coins are team pools paid at the end: a room
 * placement pool for every room a team cleared (ranked by how long the team needed in the room) and a course placement
 * pool for the teams that finished.
 *
 * <p>The original game logic ran on Noxcrew's server and is not in the download (the behaviour pack has only block,
 * item and entity definitions, no functions, scripts or command blocks). The first three rooms are the converted map's;
 * the other five (the "annex", see {@link Mcc15Annex}) are original designs built by code. Behaviour follows the pack's
 * own texts and the MCCxMinecraftReborn reconstruction (github.com/Howie114514/MCCxMinecraftReborn, GPL-3.0, studied for
 * behaviour only; no code copied). Full change list and decisions: PLAN_MCC_FIXES.md.
 */
public final class Mcc15Game implements McmGame {
    public static final String ID = "gridrunners15";

    private enum Phase { IDLE, LOADING, COUNTDOWN, RUNNING, ENDING }

    /** Wave types: {first mob, the other four} (Reborn's list). */
    private static final EntityType[][] WAVES = {
            {EntityType.HUSK, EntityType.ZOMBIE}, {EntityType.SLIME, EntityType.SLIME},
            {EntityType.STRAY, EntityType.SKELETON}, {EntityType.STRAY, EntityType.BOGGED},
            {EntityType.BLAZE, EntityType.MAGMA_CUBE}, {EntityType.WITCH, EntityType.PILLAGER},
            {EntityType.BREEZE, EntityType.BOGGED}};

    private static final String[] ANNEX_KEYS = {"targets", "bridge", "climb", "code", "digits"};

    final GridRunnersPlugin plugin;
    final NamespacedKey laneKey, paintKey, itemKey;
    private final Random rnd = new Random();

    McmGameContext ctx;
    World world;
    private Phase phase = Phase.IDLE;
    final List<Mcc15Lane> lanes = new ArrayList<>();
    final Map<UUID, Mcc15Lane> laneOf = new HashMap<>();
    final Map<UUID, PData> data = new HashMap<>();
    private BukkitTask task, endTask, loadTimeout;
    private SpectatorGuard guard;
    private final Mcc15Annex annex;
    private final Mcc15Rooms rooms;
    int gameTick;
    private int cdTick, countdown, finishedCount, gen;
    private Mcc15Paint[][][] library;   // [painting][row from bottom][col]
    /** Active rooms in order (room kinds); stage s (1..nRooms) is room kind order[s-1], nRooms + 1 is the sprint. */
    private int[] order = {1, 2, 3};
    private int nRooms = 3;
    private boolean annexOk;

    // config (mcc15.* and coins.*)
    private int gameSeconds = 720, introSeconds = 10, beastsWaves = 3, paintingsNeeded = 2, cakesNeeded = 2, broadcastTop = 3, transitSeconds = 3;
    int assistBelow = 4, bridgeAssistSeconds = 8, codeRounds = 3, climbLampSeconds = 20;
    private int beastsBase = 4, beastsPerPlayer = 3, beastsMaxAlive = 12, beastsHidden = 3, beastsGlowSeconds = 20;
    private boolean beastsRavager = true, footerOk = true;
    private double smallTeamScale = 0.75;
    private boolean requireAll = true, annexEnabled = true, personal = false, payImmediate = false, rankByDuration = true;
    private final boolean[] annexRoomOn = {true, true, true, true, true};
    private double roomFirst = 175, roomStep = 17, roomMin = 0;
    private int[] coursePlacement = {500, 400, 320, 255, 200, 155, 120, 95, 75, 55};
    private double cKill = 3, cWave = 10, cPaintBlock = 3, cPainting = 10, cIngredient = 5, cCake = 10, scale = 1.0;

    static final class PData {
        double coins;
        int kills, paintedBlocks, ingredients, cakes, waves, paintings, area;
        boolean finished;
    }

    public Mcc15Game(GridRunnersPlugin plugin) {
        this.plugin = plugin;
        this.teamGlow = new TeamGlow(plugin,
                () -> ctx == null ? List.<Player>of() : ctx.participants(),
                p -> { Mcc15Lane l = laneOf.get(p.getUniqueId()); return l == null ? null : "GR:" + System.identityHashCode(l); },
                p -> (phase == Phase.COUNTDOWN || phase == Phase.RUNNING) && world != null && p.getWorld() == world);
        laneKey = new NamespacedKey(plugin, "gr15_lane");
        paintKey = new NamespacedKey(plugin, "gr15_paint");
        itemKey = new NamespacedKey(plugin, "gr15_item");
        annex = new Mcc15Annex(plugin);
        rooms = new Mcc15Rooms(this);
    }

    @Override public String id() { return ID; }
    @Override public String displayName() { return "Grid Runners (MCC x MC 15)"; }
    @Override public Material icon() { return Material.CAKE; }
    @Override public String description() { return "MCC x Minecraft 15th party course: eight rooms, then a sprint to the finish."; }
    @Override public boolean useCoreScoreboard() { return true; }
    @Override public String currentMap() { return phase == Phase.IDLE ? null : "mcc15_gridrunners"; }
    @Override public String currentMapTitle() { return phase == Phase.IDLE ? null : "MCC x Minecraft 15th Party"; }

    void log(String s) { plugin.getLogger().info("[GR15] " + s); }

    // ------------------------------------------------------------------ world

    static boolean installed() {
        return new File(Bukkit.getWorldContainer(), Mcc15Course.WORLD + "/region/r.4.8.mca").isFile();
    }

    World ensureWorld() {
        if (!installed()) return null;
        World w = McmBuild.voidWorld(Mcc15Course.WORLD);
        if (w == null) return null;
        w.setGameRule(GameRule.DO_MOB_LOOT, false);
        w.setGameRule(GameRule.DO_TILE_DROPS, false);
        w.setGameRule(GameRule.DO_ENTITY_DROPS, false);
        w.setGameRule(GameRule.FALL_DAMAGE, false);
        w.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
        w.setGameRule(GameRule.KEEP_INVENTORY, true);
        w.setGameRule(GameRule.SHOW_DEATH_MESSAGES, false);
        w.setGameRule(GameRule.SPECTATORS_GENERATE_CHUNKS, false);
        w.setDifficulty(Difficulty.NORMAL);
        w.setPVP(false);
        w.setSpawnLocation(2104, 74, 4256);
        return w;
    }

    /** Builds the annex rooms of all 12 lanes in the background (once; no-op when they exist). Called a few seconds after enable. */
    void prewarm() {
        if (phase != Phase.IDLE || annex.busy()) return;
        if (world == null) world = ensureWorld();
        if (world == null) return;
        loadConfig();
        if (!annexEnabled) return;
        annex.ensure(world, Mcc15Course.MAX_LANES, ok -> log("annex pre-warm " + (ok ? "ok" : "incomplete (see log)")));
    }

    private void loadConfig() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        var c = plugin.getConfig();
        gameSeconds = Math.max(30, c.getInt("mcc15.game-seconds", 720));
        introSeconds = Math.max(3, c.getInt("mcc15.intro-seconds", 10));
        requireAll = c.getBoolean("mcc15.finish.require-all", true);
        beastsWaves = Math.max(1, c.getInt("mcc15.rooms.beasts-waves", 3));
        paintingsNeeded = Math.max(1, Math.min(2, c.getInt("mcc15.rooms.paintings", 2)));
        cakesNeeded = Math.max(1, c.getInt("mcc15.rooms.cakes", 2));
        smallTeamScale = Math.max(0.1, Math.min(1.0, c.getDouble("mcc15.rooms.small-team-scale", 0.75)));
        codeRounds = Math.max(1, Math.min(3, c.getInt("mcc15.rooms.code.rounds", 3)));
        climbLampSeconds = Math.max(3, c.getInt("mcc15.rooms.climb.lamp-seconds", 20));
        beastsBase = Math.max(1, c.getInt("mcc15.rooms.beasts.mobs-base", 4));
        beastsPerPlayer = Math.max(0, c.getInt("mcc15.rooms.beasts.mobs-per-player", 3));
        beastsMaxAlive = Math.max(3, Math.min(40, c.getInt("mcc15.rooms.beasts.max-alive", 12)));
        beastsHidden = Math.max(0, c.getInt("mcc15.rooms.beasts.hidden-per-wave", 3));
        beastsGlowSeconds = Math.max(0, c.getInt("mcc15.rooms.beasts.glow-after-seconds", 20));
        beastsRavager = c.getBoolean("mcc15.rooms.beasts.ravager", true);
        assistBelow = Math.max(0, c.getInt("mcc15.assist-below-players", 4));
        bridgeAssistSeconds = Math.max(1, c.getInt("mcc15.rooms.bridge.assist-seconds", 8));
        annexEnabled = c.getBoolean("mcc15.annex.enabled", true);
        for (int i = 0; i < ANNEX_KEYS.length; i++) annexRoomOn[i] = c.getBoolean("mcc15.rooms." + ANNEX_KEYS[i] + ".enabled", true);
        transitSeconds = Math.max(1, c.getInt("mcc15.transit-seconds", 3));
        broadcastTop = Math.max(0, c.getInt("mcc15.chat.broadcast-top", 3));
        personal = c.getBoolean("mcc15.coins.personal", false);
        cKill = c.getDouble("mcc15.coins.kill", 3);
        cWave = c.getDouble("mcc15.coins.wave", 10);
        cPaintBlock = c.getDouble("mcc15.coins.paint-block", 3);
        cPainting = c.getDouble("mcc15.coins.painting", 10);
        cIngredient = c.getDouble("mcc15.coins.ingredient", 5);
        cCake = c.getDouble("mcc15.coins.cake", 10);
        scale = c.getDouble("mcc15.coins.scale", 1.0);
        roomFirst = c.getDouble("coins.room-first", 175);
        roomStep = c.getDouble("coins.room-step", 17);
        roomMin = c.getDouble("coins.room-minimum", 0);
        coursePlacement = McmCoins.toIntArray(c.getList("coins.course-placement"), new int[]{500, 400, 320, 255, 200, 155, 120, 95, 75, 55});
        rankByDuration = !"clear-order".equalsIgnoreCase(c.getString("coins.room-rank", "duration"));
        payImmediate = !"end".equalsIgnoreCase(c.getString("coins.pay-timing", "immediate"));
    }

    // ------------------------------------------------------------------ rooms / stages

    /** Room kind of a stage number: 0 = start, 1..nRooms = the active rooms, nRooms + 1 = sprint. */
    int kind(int stage) {
        if (stage <= 0) return 0;
        if (stage <= nRooms) return order[stage - 1];
        return Mcc15Course.ROOM_SPRINT;
    }

    int kindOfLane(Mcc15Lane l) { return kind(l.stage); }

    private int sprintStage() { return nRooms + 1; }

    private void computeOrder() {
        List<Integer> o = new ArrayList<>(List.of(1, 2, 3));
        if (annexOk) for (int i = 0; i < 5; i++) if (annexRoomOn[i]) o.add(4 + i);
        order = o.stream().mapToInt(Integer::intValue).toArray();
        nRooms = order.length;
    }

    private static String roomName(int kind) { return Mcc15Course.ROOM_TITLE[kind].replace("!", ""); }

    private static String mmss(int ticks) {
        int s = Math.max(0, ticks) / 20;
        return String.format("%02d:%02d", s / 60, s % 60);
    }

    /** Is a player inside the physical region of stage {@code stage} of lane {@code l}? */
    private boolean inRegion(Location loc, Mcc15Lane l, int stage) {
        int k = kind(stage);
        if (k <= 0) return false;
        double lz = loc.getZ() - l.dz();
        if (k >= Mcc15Course.ROOM_TARGETS && k <= Mcc15Course.ROOM_DIGITS) {
            if (!Mcc15Course.inAnnexZ(lz)) return false;
            double x0 = Mcc15Course.annexX0(k);
            return loc.getX() >= x0 && loc.getX() < x0 + 31;
        }
        if (Mcc15Course.inAnnexZ(lz)) return false;
        return Mcc15Course.areaAtX(loc.getX()) == (k == Mcc15Course.ROOM_SPRINT ? 4 : k);
    }

    private Location spawnLoc(Mcc15Lane l, int stage) {
        int k = kind(stage);
        if (k <= 0) return Mcc15Course.loc(world, Mcc15Course.STARTS[0], l.index);
        return Mcc15Course.roomSpawn(world, k, l.index);
    }

    // ------------------------------------------------------------------ start

    @Override
    public void start(McmGameContext context) {
        stop();
        ctx = context;
        loadConfig();
        world = ensureWorld();
        if (world == null) {
            plugin.getLogger().severe("Grid Runners (MCC15): world folder " + Mcc15Course.WORLD + " is not installed.");
            McmGameContext c = ctx;
            ctx = null;
            c.finish("Grid Runners (MCC15) world is not installed");
            return;
        }
        if (guard == null) guard = new SpectatorGuard(plugin, this::spectatorZone);
        removeEntities();
        lanes.clear();
        laneOf.clear();
        data.clear();
        gameTick = 0;
        finishedCount = 0;
        buildLanes();
        for (UUID u : laneOf.keySet()) data.put(u, new PData());
        readLibrary();
        phase = Phase.LOADING;
        teamGlow.start();
        final int g = ++gen;
        if (annexEnabled) {
            ctx.setSidebarLines(List.of("§7Building new rooms..."));
            annex.ensure(world, lanes.size(), ok -> {
                if (g != gen || phase != Phase.LOADING) return;
                annexOk = ok;
                if (!ok) log("annex missing for some lane: this game has " + 3 + " rooms + sprint");
                computeOrder();
                loadChunks(g);
            });
        } else {
            annexOk = false;
            computeOrder();
            loadChunks(g);
        }
    }

    private void loadChunks(int g) {
        ctx.setSidebarLines(List.of("§7Loading the course..."));
        int[] pending = {0};
        boolean[] fired = {false};
        Runnable go = () -> {
            if (fired[0] || g != gen || phase != Phase.LOADING) return;
            fired[0] = true;
            if (loadTimeout != null) { loadTimeout.cancel(); loadTimeout = null; }
            beginCountdown();
        };
        for (Mcc15Lane lane : lanes) {
            for (int cx = Mcc15Course.TICKET_CX0; cx <= Mcc15Course.TICKET_CX1; cx++)
                for (int cz = Mcc15Course.TICKET_CZ0; cz <= Mcc15Course.TICKET_CZ1; cz++) {
                    final int fx = cx, fz = cz + lane.dz() / 16;
                    pending[0]++;
                    world.getChunkAtAsync(fx, fz, false).whenComplete((ch, err) -> {
                        if (g != gen) return;
                        if (ch != null) world.addPluginChunkTicket(fx, fz, plugin);
                        if (--pending[0] <= 0) go.run();
                    });
                }
        }
        loadTimeout = Bukkit.getScheduler().runTaskLater(plugin, go, 20L * 20);
    }

    private void buildLanes() {
        Map<String, List<Player>> sides = ctx.sides();
        List<String> teams = new ArrayList<>(), solos = new ArrayList<>();
        for (var e : sides.entrySet()) {
            if (e.getValue() == null || e.getValue().isEmpty()) continue;
            (e.getKey().startsWith("TEAM:") ? teams : solos).add(e.getKey());
        }
        Collections.sort(teams);
        for (String k : teams) addSide(k, sides.get(k));
        for (String k : solos) addSide(k, sides.get(k));
        if (lanes.isEmpty()) {
            Mcc15Lane l = new Mcc15Lane(0, "§fRunners");
            lanes.add(l);
            for (Player p : ctx.participants()) { l.members.add(p.getUniqueId()); laneOf.put(p.getUniqueId(), l); }
        }
    }

    private void addSide(String key, List<Player> players) {
        Mcc15Lane lane;
        if (lanes.size() < Mcc15Course.MAX_LANES) {
            lane = new Mcc15Lane(lanes.size(), ctx.sideLabel(key));
            lanes.add(lane);
        } else {
            lane = lanes.stream().min(Comparator.comparingInt(l -> l.members.size())).orElse(lanes.get(0));
            log("more teams than lanes: " + key + " shares lane " + lane.index + " (finish and place are shared)");
        }
        lane.sideKeys.add(key);
        for (Player p : players) {
            if (laneOf.containsKey(p.getUniqueId())) continue;
            lane.members.add(p.getUniqueId());
            laneOf.put(p.getUniqueId(), lane);
        }
    }

    /** Reads the ten reference paintings stored under the painting room of lane 0. */
    private void readLibrary() {
        library = new Mcc15Paint[Mcc15Course.PAINTINGS][Mcc15Course.PAINT_H][Mcc15Course.PAINT_W];
        for (int id = 0; id < Mcc15Course.PAINTINGS; id++)
            for (int r = 0; r < Mcc15Course.PAINT_H; r++)
                for (int c = 0; c < Mcc15Course.PAINT_W; c++) {
                    Material m = world.getBlockAt(Mcc15Course.REF_X0 + c, Mcc15Course.STORE_Y0 + r, Mcc15Course.STORE_Z0 + 2 * id).getType();
                    Mcc15Paint p = Mcc15Paint.ofConcrete(m);
                    library[id][r][c] = p == null ? Mcc15Paint.WHITE : p;
                }
    }

    private void beginCountdown() {
        if (ctx == null) return;
        for (Mcc15Lane lane : lanes) resetLane(lane);
        Map<Mcc15Lane, Integer> pen = new HashMap<>();
        for (Player p : new ArrayList<>(ctx.participants())) {
            Mcc15Lane lane = laneOf.get(p.getUniqueId());
            if (lane == null) {
                lane = lanes.get(0);
                lane.members.add(p.getUniqueId());
                laneOf.put(p.getUniqueId(), lane);
                data.put(p.getUniqueId(), new PData());
            }
            int k = pen.merge(lane, 1, Integer::sum) - 1;
            preparePlayer(p, Mcc15Course.loc(world, Mcc15Course.STARTS[k % 4], lane.index));
            Msg.send(p, "§6§lGrid Runners §7- Complete §e" + nRooms + " rooms§7, then race to the finish! You have §e12 minutes§7.");
            Msg.send(p, "§7Faster rooms and finishing earlier earns more coins for your team.");
        }
        phase = Phase.COUNTDOWN;
        countdown = FastTest.secs(introSeconds);
        cdTick = 0;
        McmFx.title(ctx.participants(), "§6§lGrid Runners", "§eClear " + nRooms + " rooms, then sprint!", 5, 50, 10);
        try { ctx.setSidebarFooter(this::footer); footerOk = true; } catch (Throwable t) { footerOk = false; log("core has no sidebar footer: " + t); }
        ctx.setTimer(Math.max(0, countdown), FastTest.secs(introSeconds), McmGameContext.GAME_STARTING_IN);
        updateSidebar();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    private void preparePlayer(Player p, Location at) {
        p.teleport(at);
        p.setGameMode(GameMode.SURVIVAL);
        p.setAllowFlight(false);
        p.getInventory().clear();
        for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        var max = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        p.setHealth(max == null ? 20 : max.getValue());
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFireTicks(0);
        p.setFallDistance(0);
        setAttackSpeed(p, 4.0); // owner 2026-12-01: normal Java 1.9+ combat (attack cooldown), not 1.8/Bedrock-style
        p.getInventory().setChestplate(unbreakable(Material.IRON_CHESTPLATE, null));
        p.getInventory().setLeggings(unbreakable(Material.IRON_LEGGINGS, null));
        p.getInventory().setBoots(unbreakable(Material.IRON_BOOTS, null));
    }

    private static void setAttackSpeed(Player p, double v) {
        var a = p.getAttribute(Attribute.GENERIC_ATTACK_SPEED);
        if (a != null) a.setBaseValue(v);
    }

    ItemStack unbreakable(Material m, String name) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            if (name != null) meta.displayName(Msg.c(name).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            meta.setUnbreakable(true);
            meta.getPersistentDataContainer().set(itemKey, PersistentDataType.BYTE, (byte) 1);
            it.setItemMeta(meta);
        }
        return it;
    }

    ItemStack brush(Mcc15Paint c) {
        // pack art (GridRunners/PACK_ASSETS.md): brush models 15210 (empty) and 15211.. in Mcc15Paint order on the vanilla Brush.
        // Pack-less clients keep the coloured dye so they can still tell the colours apart.
        ItemStack it = c == null ? withModel(unbreakable(Material.BRUSH, "§fPaintbrush §7(right-click a paint pot)"), 15210)
                : unbreakable(c.dye, c.code + c.nice + " Paintbrush §7(right-click to paint)");
        if (c != null) {
            ItemMeta m = it.getItemMeta();
            m.getPersistentDataContainer().set(paintKey, PersistentDataType.INTEGER, c.ordinal());
            it.setItemMeta(m);
        }
        return it;
    }

    /** The coloured brush for this player: the pack's painted Brush model if they have the pack, the dye otherwise. */
    ItemStack brush(Player p, Mcc15Paint c) {
        ItemStack it = brush(c);
        if (c == null || !McmFx.hasPack(p)) return it;
        ItemStack b = it.withType(Material.BRUSH);
        return withModel(b, 15211 + c.ordinal());
    }

    static ItemStack withModel(ItemStack it, int cmd) {
        ItemMeta m = it.getItemMeta();
        if (m != null) { m.setCustomModelData(cmd); it.setItemMeta(m); }
        return it;
    }

    /** Room bow with the pack's target-room bow art (bow CMD 15201, draw states included). */
    ItemStack roomBow() {
        ItemStack bow = withModel(unbreakable(Material.BOW, "§fBow §7(unlimited arrows)"), 15201);
        bow.addUnsafeEnchantment(Enchantment.INFINITY, 1);
        return bow;
    }

    // ------------------------------------------------------------------ lane setup / blocks

    Block b(Mcc15Lane l, int x, int y, int z) { return world.getBlockAt(x, y, z + l.dz()); }

    private void resetLane(Mcc15Lane l) {
        for (int g = 0; g < 4; g++)
            for (int z = Mcc15Course.GATE_Z[g][0]; z <= Mcc15Course.GATE_Z[g][1]; z++)
                for (int y = Mcc15Course.GATE_Y0; y <= Mcc15Course.GATE_Y1; y++) b(l, Mcc15Course.GATE_X, y, z).setType(Material.GLASS, false);
        for (int d = 0; d < 4; d++) setDoor(l, d, false);
        if (annexOk) for (int k = Mcc15Course.ROOM_TARGETS; k < Mcc15Course.ROOM_DIGITS; k++) setAnnexDoor(l, k, false);
        for (int w = 0; w < 2; w++) blankWall(l, w);
        resetFarm(l, 0);
        spawnPots(l);
        spawnCake(l);
    }

    private void setDoor(Mcc15Lane l, int d, boolean open) {
        int x = Mcc15Course.DOOR_X[d];
        for (int z = Mcc15Course.DOOR_Z0; z <= Mcc15Course.DOOR_Z1; z++)
            for (int y = 0; y < 3; y++)
                b(l, x, Mcc15Course.DOOR_Y0 + y, z).setType(open ? Material.AIR : y == 1 ? Material.IRON_BLOCK : Material.NETHERITE_BLOCK, false);
        if (open) {
            world.playSound(new Location(world, x, Mcc15Course.DOOR_Y0 + 1, Mcc15Course.DOOR_Z0 + 1 + l.dz()), Sound.BLOCK_PISTON_CONTRACT, 1f, 1f);
            if (d > 0) GrSounds.DOOR_OPEN.play(online(l));   // door 0 opens with the start gun
        }
    }

    /** Exit door of annex room {@code kind} (4..7). */
    private void setAnnexDoor(Mcc15Lane l, int kind, boolean open) {
        int x = Mcc15Course.annexDoorX(kind);
        for (int z = Mcc15Course.ANNEX_DOOR_Z0; z <= Mcc15Course.ANNEX_DOOR_Z1; z++)
            for (int y = 0; y < 3; y++)
                b(l, x, Mcc15Course.DOOR_Y0 + y, z).setType(open ? Material.AIR : y == 1 ? Material.IRON_BLOCK : Material.NETHERITE_BLOCK, false);
        if (open) {
            world.playSound(new Location(world, x, Mcc15Course.DOOR_Y0 + 1, Mcc15Course.ANNEX_DOOR_Z1 + l.dz()), Sound.BLOCK_PISTON_CONTRACT, 1f, 1f);
            GrSounds.DOOR_OPEN.play(online(l));
        }
    }

    private void blankWall(Mcc15Lane l, int w) {
        int z = Mcc15Course.WALL_Z[w];
        for (int r = 0; r < Mcc15Course.PAINT_H; r++)
            for (int c = 0; c < Mcc15Course.PAINT_W; c++) {
                b(l, Mcc15Course.REF_X0 + c, Mcc15Course.WALL_Y0 + r, z).setType(Mcc15Course.CANVAS, false);
                b(l, Mcc15Course.CANVAS_X0 + c, Mcc15Course.WALL_Y0 + r, z).setType(Mcc15Course.CANVAS, false);
            }
        l.painting[w] = -1;
        l.paintedCount[w] = 0;
        l.wallDone[w] = false;
    }

    private void placePainting(Mcc15Lane l, int w) {
        int other = l.painting[1 - w], own = l.painting[w], id;
        do id = rnd.nextInt(Mcc15Course.PAINTINGS); while (id == own || id == other);
        l.painting[w] = id;
        l.paintedCount[w] = 0;
        l.wallDone[w] = false;
        int z = Mcc15Course.WALL_Z[w];
        for (int r = 0; r < Mcc15Course.PAINT_H; r++)
            for (int c = 0; c < Mcc15Course.PAINT_W; c++) {
                l.painted[w][r][c] = false;
                b(l, Mcc15Course.REF_X0 + c, Mcc15Course.WALL_Y0 + r, z).setType(library[id][r][c].concrete, false);
                b(l, Mcc15Course.CANVAS_X0 + c, Mcc15Course.WALL_Y0 + r, z).setType(Mcc15Course.CANVAS, false);
            }
    }

    /** Wheat to {@code age}, sugar cane 3 tall, chest full of buckets. */
    private void resetFarm(Mcc15Lane l, int age) {
        for (int[] w : Mcc15Course.WHEAT)
            for (int x = w[0]; x <= w[3]; x++)
                for (int z = w[2]; z <= w[4]; z++) setWheat(l, x, w[1], z, age);
        for (int[] r : Mcc15Course.REEDS)
            for (int y = 0; y < 3; y++) b(l, r[0], r[1] + y, r[2]).setType(Material.SUGAR_CANE, false);
        if (b(l, Mcc15Course.CHEST[0], Mcc15Course.CHEST[1], Mcc15Course.CHEST[2]).getState() instanceof Chest ch) {
            ch.getBlockInventory().clear();
            for (int s = 0; s < ch.getBlockInventory().getSize(); s++) ch.getBlockInventory().setItem(s, new ItemStack(Material.BUCKET, 16));
        }
    }

    private void setWheat(Mcc15Lane l, int x, int y, int z, int age) {
        Block below = b(l, x, y - 1, z);
        if (below.getType() != Material.FARMLAND) below.setType(Material.FARMLAND, false);
        Block c = b(l, x, y, z);
        if (c.getType() != Material.WHEAT) c.setType(Material.WHEAT, false);
        if (c.getBlockData() instanceof Ageable a) {
            a.setAge(Math.min(age, a.getMaximumAge()));
            c.setBlockData(a, false);
        }
    }

    <T extends Entity> T tag(T e, Mcc15Lane l) { return tagged(e, l); }

    private <T extends Entity> T tagged(T e, Mcc15Lane l) {
        e.getPersistentDataContainer().set(laneKey, PersistentDataType.INTEGER, l.index);
        e.setPersistent(false);
        return e;
    }

    private void spawnPots(Mcc15Lane l) {
        l.pots.clear();
        for (int i = 0; i < Mcc15Course.POTS.length; i++) {
            Mcc15Paint c = Mcc15Course.POT_COLOURS[i];
            Location at = new Location(world, Mcc15Course.POTS[i][0], Mcc15Course.POT_Y, Mcc15Course.POTS[i][1] + l.dz());
            world.spawn(at, BlockDisplay.class, d -> {
                tagged(d, l);
                d.setBlock(Material.CAULDRON.createBlockData());
                d.setTransformation(new Transformation(new Vector3f(-0.4f, 0f, -0.4f), new AxisAngle4f(), new Vector3f(0.8f, 0.8f, 0.8f), new AxisAngle4f()));
            });
            world.spawn(at, BlockDisplay.class, d -> {
                tagged(d, l);
                d.setBlock(c.concrete.createBlockData());
                d.setTransformation(new Transformation(new Vector3f(-0.3f, 0.62f, -0.3f), new AxisAngle4f(), new Vector3f(0.6f, 0.08f, 0.6f), new AxisAngle4f()));
            });
            Interaction hit = world.spawn(at, Interaction.class, it -> {
                tagged(it, l);
                it.setInteractionWidth(0.9f);
                it.setInteractionHeight(0.9f);
                it.setResponsive(true);
            });
            world.spawn(at.clone().add(0, 1.1, 0), TextDisplay.class, t -> {
                tagged(t, l);
                t.text(Msg.c(c.code + "§l" + c.nice.toUpperCase(Locale.ROOT)));
                t.setBillboard(Display.Billboard.CENTER);
                t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.6f, 0.6f, 0.6f), new AxisAngle4f()));
            });
            l.pots.put(hit.getUniqueId(), c);
        }
    }

    private void spawnCake(Mcc15Lane l) {
        Location at = Mcc15Course.loc(world, Mcc15Course.CAKE, l.index);
        at.setYaw(0);
        world.spawn(at, BlockDisplay.class, d -> {
            tagged(d, l);
            d.setBlock(Material.CAKE.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(-1.25f, 0f, -1.25f), new AxisAngle4f(), new Vector3f(2.5f, 2.5f, 2.5f), new AxisAngle4f()));
        });
        l.cakeHit = world.spawn(at, Interaction.class, it -> {
            tagged(it, l);
            it.setInteractionWidth(2.6f);
            it.setInteractionHeight(1.5f);
            it.setResponsive(true);
        }).getUniqueId();
        l.cakeText = world.spawn(at.clone().add(0, 2.2, 0), TextDisplay.class, t -> {
            tagged(t, l);
            t.setBillboard(Display.Billboard.CENTER);
        }).getUniqueId();
        l.eggs = l.milk = l.sugar = l.wheat = 0;
        l.cooking = false;
        updateCakeText(l);
    }

    void updateCakeText(Mcc15Lane l) {
        if (!(Bukkit.getEntity(l.cakeText) instanceof TextDisplay t)) return;
        t.text(Msg.c("§d§lBIRTHDAY CAKE\n" + need("Eggs", l.eggs) + "  " + need("Milk", l.milk) + "\n"
                + need("Sugar", l.sugar) + "  " + need("Wheat", l.wheat)));
    }

    private static String need(String what, int n) { return (n >= 2 ? "§a" : "§f") + what + " " + Math.min(n, 2) + "/2"; }

    // ------------------------------------------------------------------ loop

    private void tick() {
        if (ctx == null) return;
        if (phase == Phase.COUNTDOWN) {
            if (++cdTick % 20 != 0) return;
            countdown--;
            ctx.setTimer(Math.max(0, countdown), FastTest.secs(introSeconds), McmGameContext.GAME_STARTING_IN);
            if (countdown > 0 && countdown <= 3) {
                McmFx.countdownTitle(ctx.participants(), "Starting in", countdown);
                // the pack's countdown file says "3, 2, 1" by itself: play it once at 3; vanilla ticks for the rest
                for (Player p : ctx.participants()) {
                    if (McmFx.hasPack(p)) { if (countdown == 3) GrSounds.COUNTDOWN.play(p); }
                    else p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.4f - 0.2f * (countdown - 1));
                }
            }
            if (countdown <= 0) go();
            return;
        }
        if (phase != Phase.RUNNING) return;
        if (ctx.participants().isEmpty()) { endGame("Everyone left"); return; }
        gameTick++;
        for (Player p : new ArrayList<>(ctx.participants())) playerTick(p);
        if (phase != Phase.RUNNING) return;
        for (Mcc15Lane l : lanes) laneTick(l);
        if (phase != Phase.RUNNING) return;
        if (gameTick % 20 == 0) {
            ctx.setTimer(Math.max(0, gameSeconds - gameTick / 20), gameSeconds, McmGameContext.TIME_LEFT);
            flushPaint();
        }
        if (gameTick % 10 == 0) updateSidebar();
        if (allLanesDone()) { endGame("Every team finished the course"); return; }
        if (gameTick >= gameSeconds * 20) endGame("Time is up");
    }

    private void playerTick(Player p) {
        if (p.getWorld() != world || p.getGameMode() == GameMode.SPECTATOR) return;
        Mcc15Lane l = laneOf.get(p.getUniqueId());
        PData d = data.get(p.getUniqueId());
        if (l == null || d == null || d.finished) return;
        Location loc = p.getLocation();
        if (loc.getY() < 45 || !Mcc15Course.shift(Mcc15Course.LANE_ALL, l.index).contains(loc.toVector())) {
            p.teleport(spawnLoc(l, Math.max(1, l.stage)));
            p.setFallDistance(0);
            p.setVelocity(new Vector());
            Msg.bar(p, "§7Back in the room!");
            return;
        }
        if (!Mcc15Course.inAnnexZ(loc.getZ() - l.dz())) speedPad(p, loc);
        int st = l.stage;
        int k = kind(st);
        if (st >= 1 && d.area != st && inRegion(loc, l, st)) {
            if (l.enterTick < 0) l.enterTick = gameTick;
            enterArea(p, d, st);
        }
        if (k == Mcc15Course.ROOM_BEASTS) {
            p.removePotionEffect(PotionEffectType.POISON);
            p.removePotionEffect(PotionEffectType.SLOWNESS);
        }
        if (gameTick % 10 == 0) {
            String bar = barText(l, p);
            if (!bar.isEmpty()) Msg.bar(p, bar);
        }
        if (k == Mcc15Course.ROOM_SPRINT && Mcc15Course.shift(Mcc15Course.FINISH, l.index).contains(loc.toVector())) crossFinish(p, l, d);
    }

    private final Map<UUID, Integer> padCooldown = new HashMap<>();

    /**
     * Speed pads: the Bedrock map's noxcrew.ft:speed_pad blocks arrive in the converted world as magenta glazed terracotta
     * (flanking every door at y 63, in every lane). Stepping on one launches the player along the pad's arrow; the arrow
     * points opposite to the block's "facing" (facing=west -> runs +x, towards the next room). The finish-stage pads
     * (x > 2300) are decoration and ignored.
     */
    private void speedPad(Player p, Location loc) {
        if (!p.isOnGround() || loc.getX() > 2300) return;
        Block under = world.getBlockAt(loc.getBlockX(), (int) Math.floor(loc.getY() - 0.2), loc.getBlockZ());
        if (under.getType() != Material.MAGENTA_GLAZED_TERRACOTTA || !(under.getBlockData() instanceof org.bukkit.block.data.Directional dr)) return;
        int now = gameTick;
        Integer last = padCooldown.get(p.getUniqueId());
        if (last != null && now - last < 12) return;
        padCooldown.put(p.getUniqueId(), now);
        var f = dr.getFacing().getOppositeFace();
        Vector v = new Vector(f.getModX() * 1.5, 0.3, f.getModZ() * 1.5);
        p.setVelocity(v);
        p.getWorld().playSound(loc, Sound.ENTITY_BREEZE_WIND_BURST, 1f, 1.2f);
        p.getWorld().playSound(loc, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.6f, 1.5f);
        world.spawnParticle(Particle.CLOUD, loc.clone().add(0, 0.2, 0), 10, 0.3, 0.1, 0.3, 0.05);
    }

    /** Kit, title and sound when a player walks into (or is moved into) the room of his team's current stage. */
    private void enterArea(Player p, PData d, int stage) {
        d.area = stage;
        int k = kind(stage);
        var inv = p.getInventory();
        inv.setItemInMainHand(null);
        for (int s = 0; s < 36; s++) inv.setItem(s, null);
        switch (k) {
            case Mcc15Course.ROOM_BEASTS -> {
                inv.setItem(0, unbreakable(Material.IRON_SWORD, "§fSword"));
                ItemStack bow = roomBow();
                inv.setItem(1, bow);
                inv.setItem(9, new ItemStack(Material.ARROW));
            }
            case Mcc15Course.ROOM_PAINT -> inv.setItem(0, brush(null));
            case Mcc15Course.ROOM_TARGETS -> {
                ItemStack bow = roomBow();
                inv.setItem(0, bow);
                inv.setItem(9, new ItemStack(Material.ARROW));
            }
            default -> { }
        }
        inv.setHeldItemSlot(0);
        if (k >= 1) {
            String head = k == Mcc15Course.ROOM_SPRINT ? "§e§lRace to the Finish!" : "§7Room " + stage + "/" + nRooms + " §8- §e§l" + roomName(k);
            Msg.title(p, head, k == Mcc15Course.ROOM_SPRINT ? "" : "§f" + Mcc15Course.ROOM_BAR[k].replace(" ({n})", ""), 5, 50, 10);
            if (k != Mcc15Course.ROOM_SPRINT) Msg.send(p, "§e§l! §eRoom " + stage + "/" + nRooms + " " + roomName(k) + ": §f" + Mcc15Course.ROOM_TEXT[k]);
            GrSounds.ROOM_ENTER.play(p);
            Mcc15Lane l = laneOf.get(p.getUniqueId());
            if (l != null && k >= Mcc15Course.ROOM_TARGETS && k <= Mcc15Course.ROOM_DIGITS) rooms.onEnter(p, l, k);
        }
    }

    private void laneTick(Mcc15Lane l) {
        if (l.finished || l.stage < 1) return;
        if (l.transitAt >= 0 && gameTick >= l.transitAt) doTransit(l);
        int k = kind(l.stage);
        int t = gameTick;
        switch (k) {
            case Mcc15Course.ROOM_BEASTS -> { if (t % 5 == 0 && l.enterTick >= 0) beastTick(l); }
            case Mcc15Course.ROOM_CAKE -> cakeTick(l);
            case Mcc15Course.ROOM_SPRINT -> { if (t % 20 == 0) checkLaneFinish(l); }
            default -> { if (k >= Mcc15Course.ROOM_TARGETS) rooms.tick(l, k); }
        }
    }

    private void cakeTick(Mcc15Lane l) {
        int t = gameTick;
        if (t % 5 == 0)
            for (int[] w : Mcc15Course.WHEAT)
                for (int x = w[0]; x <= w[3]; x++)
                    for (int z = w[2]; z <= w[4]; z++) {
                        Block c = b(l, x, w[1], z);
                        int age = c.getBlockData() instanceof Ageable ag && c.getType() == Material.WHEAT ? ag.getAge() + 1 : 0;
                        setWheat(l, x, w[1], z, age);
                    }
        if (t % 10 == 0)
            for (int[] r : Mcc15Course.REEDS)
                for (int y = 0; y < 3; y++) {
                    Block c = b(l, r[0], r[1] + y, r[2]);
                    if (c.getType() != Material.SUGAR_CANE) { c.setType(Material.SUGAR_CANE, false); break; }
                }
        if (t % 20 == 0)
            for (UUID u : new ArrayList<>(l.animals))
                if (Bukkit.getEntity(u) instanceof Chicken ch && ch.isValid()) {
                    Item egg = tagged(world.dropItem(ch.getLocation(), withModel(new ItemStack(Material.EGG), 15220)), l);
                    egg.setVelocity(new Vector());
                    Bukkit.getScheduler().runTaskLater(plugin, () -> { if (egg.isValid()) egg.remove(); }, 200L);
                }
    }

    private int wavesNeeded(Mcc15Lane l) {
        return online(l).size() <= 2 ? Math.max(1, (int) Math.round(beastsWaves * smallTeamScale)) : beastsWaves;
    }

    /** Mobs in one wave: {@code beasts.mobs-base + beasts.mobs-per-player x online players} (4 players: 16). */
    private int waveSize(Mcc15Lane l) {
        return Math.max(3, beastsBase + beastsPerPlayer * Math.max(1, activePlayers(l).size()));
    }

    /**
     * Wave line-up in the style of MCC's Jungle Temple / Ravager's Temple: wave 1 temple guards (zombies, husks, spiders,
     * skeletons), wave 2 crawlers and archers (strays, bogged, cave spiders, slimes), the LAST wave the Ravager's Temple
     * (vindicators, pillagers and one ravager). Extra waves pick a random line-up.
     */
    private List<EntityType> waveTypes(Mcc15Lane l, int wave, int size) {
        boolean last = wave >= wavesNeeded(l);
        EntityType[] pool;
        if (last) pool = new EntityType[]{EntityType.VINDICATOR, EntityType.PILLAGER, EntityType.VINDICATOR, EntityType.ZOMBIE};
        else if (wave == 1) pool = new EntityType[]{EntityType.ZOMBIE, EntityType.HUSK, EntityType.SPIDER, EntityType.SKELETON, EntityType.ZOMBIE};
        else if (wave == 2) pool = new EntityType[]{EntityType.STRAY, EntityType.BOGGED, EntityType.CAVE_SPIDER, EntityType.SLIME, EntityType.HUSK};
        else { EntityType[] w = WAVES[rnd.nextInt(WAVES.length)]; pool = new EntityType[]{w[0], w[1], w[1], EntityType.ZOMBIE}; }
        List<EntityType> out = new ArrayList<>();
        if (last && beastsRavager) out.add(EntityType.RAVAGER);
        while (out.size() < size) out.add(pool[out.size() % pool.length]);
        Collections.shuffle(out, rnd);
        if (last && beastsRavager) { out.remove(EntityType.RAVAGER); out.add(0, EntityType.RAVAGER); }   // the boss comes first
        return out;
    }

    private void beastTick(Mcc15Lane l) {
        var box = Mcc15Course.shift(Mcc15Course.BEAST_BOX, l.index);
        l.mobs.removeIf(u -> !(Bukkit.getEntity(u) instanceof LivingEntity e) || e.isDead() || !e.isValid());
        for (UUID u : l.mobs) {
            Entity e = Bukkit.getEntity(u);
            if (e != null && !box.contains(e.getLocation().toVector())) e.teleport(Mcc15Course.loc(world, Mcc15Course.MOB_SPAWNS[0], l.index));
        }
        // reinforcements: the wave spawns as fast as the alive cap allows (performance: at most beasts.max-alive per lane)
        if (l.waveQueue > 0) {
            int room = Math.min(4, beastsMaxAlive - l.mobs.size());
            for (int i = 0; i < room && l.waveQueue > 0; i++) spawnBeast(l);
        }
        // hidden stragglers: everything left glows after a while so nobody searches forever
        if (beastsGlowSeconds > 0 && l.waveQueue == 0 && gameTick - l.waveStartTick == beastsGlowSeconds * 20 && !l.mobs.isEmpty()) {
            for (UUID u : l.mobs) if (Bukkit.getEntity(u) instanceof LivingEntity e) e.setGlowing(true);
            for (Player p : online(l)) Msg.bar(p, "§eThe last " + l.mobs.size() + " monsters are glowing now - find them!");
        }
        if (!l.mobs.isEmpty() || l.waveQueue > 0) return;
        if (l.waves > 0) {
            l.wavesDone++;
            int need = wavesNeeded(l);
            for (Player p : online(l)) {
                PData d = data.get(p.getUniqueId());
                if (d == null || d.area < 1) continue;
                d.waves++;
                if (personal) { d.coins += cWave * scale; ctx.addObjectiveCoins(p.getUniqueId(), cWave * scale, null, "Monster wave defeated"); }
                if (l.wavesDone < need) {
                    Msg.title(p, "§aWave " + l.wavesDone + "/" + need + " defeated!", "§fThe next wave is coming...", 0, 30, 10);
                    GrSounds.STEP_DONE.play(p);
                }
            }
            if (l.wavesDone >= need) { clearStage(l); return; }
        }
        l.waves++;
        int size = waveSize(l);
        l.waveTypes = waveTypes(l, l.waves, size);
        l.waveQueue = size;
        l.waveStartTick = gameTick;
        boolean last = l.waves >= wavesNeeded(l);
        for (Player p : online(l))
            if (l.waves > 1 || last)
                Msg.title(p, last ? "§c§lFinal wave: the Ravager's Temple!" : "§6Wave " + l.waves + "/" + wavesNeeded(l), "§f" + size + " monsters - split up!", 0, 40, 10);
        log("lane " + l.index + " beasts wave " + l.waves + "/" + wavesNeeded(l) + ": " + size + " mobs");
    }

    /** Spawns the next mob of the lane's wave; the last {@code beasts.hidden-per-wave} of a wave spawn in random corners. */
    private void spawnBeast(Mcc15Lane l) {
        int idx = l.waveTypes.size() - l.waveQueue;
        EntityType type = idx >= 0 && idx < l.waveTypes.size() ? l.waveTypes.get(idx) : EntityType.ZOMBIE;
        l.waveQueue--;
        boolean hidden = l.waveQueue < beastsHidden && type != EntityType.RAVAGER;
        Location at;
        if (hidden) at = hiddenSpot(l);
        else {
            double[] sp = Mcc15Course.MOB_SPAWNS[rnd.nextInt(Mcc15Course.MOB_SPAWNS.length)];
            at = Mcc15Course.loc(world, sp, l.index).add(rnd.nextDouble() * 2 - 1, 0, rnd.nextDouble() * 2 - 1);
            if (!at.getBlock().isPassable()) at = Mcc15Course.loc(world, sp, l.index);
        }
        Entity e = world.spawnEntity(at, type);
        setupMob(e, l);
        if (e instanceof LivingEntity le && type == EntityType.RAVAGER) {
            var max = le.getAttribute(Attribute.GENERIC_MAX_HEALTH);
            if (max != null) { max.setBaseValue(30 + 12 * Math.max(1, activePlayers(l).size())); le.setHealth(max.getValue()); }
            le.setGlowing(true);
        }
    }

    /** A random free spot on the floor or a ledge of the Beasts room (2 blocks of air over a solid block). */
    private Location hiddenSpot(Mcc15Lane l) {
        for (int tries = 0; tries < 16; tries++) {
            int x = 2162 + rnd.nextInt(28), z = 4243 + rnd.nextInt(27);
            for (int y = 61; y <= 68; y++) {
                Block feet = world.getBlockAt(x, y, z + l.dz());
                if (feet.isPassable() && !feet.isLiquid() && feet.getRelative(0, 1, 0).isPassable() && feet.getRelative(0, -1, 0).getType().isSolid())
                    return feet.getLocation().add(0.5, 0, 0.5);
            }
        }
        return Mcc15Course.loc(world, Mcc15Course.MOB_SPAWNS[0], l.index);
    }

    void setupMob(Entity e, Mcc15Lane l) {
        tagged(e, l);
        l.mobs.add(e.getUniqueId());
        if (e instanceof MagmaCube m) m.setSize(2);
        else if (e instanceof Slime s) s.setSize(1);
        if (e instanceof LivingEntity le) {
            le.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, PotionEffect.INFINITE_DURATION, 0, false, false));
            le.setRemoveWhenFarAway(false);
            if (le.getEquipment() != null) for (EquipmentSlot s : EquipmentSlot.values()) {
                try { le.getEquipment().setDropChance(s, 0f); } catch (IllegalArgumentException ignored) { }
            }
        }
        if (e instanceof Mob m) m.setCanPickupItems(false);
    }

    private void go() {
        phase = Phase.RUNNING;
        gameTick = 0;
        for (Mcc15Lane l : lanes) {
            l.stage = 1;
            l.enterTick = -1;
            for (int g = 0; g < 4; g++)
                for (int z = Mcc15Course.GATE_Z[g][0]; z <= Mcc15Course.GATE_Z[g][1]; z++)
                    for (int y = Mcc15Course.GATE_Y0; y <= Mcc15Course.GATE_Y1; y++) b(l, Mcc15Course.GATE_X, y, z).setType(Material.AIR, false);
            setDoor(l, 0, true);
            Location boom = new Location(world, Mcc15Course.TNT_X, 74, 4256 + l.dz());
            world.spawnParticle(Particle.EXPLOSION_EMITTER, boom, 2);
            world.playSound(boom, Sound.ENTITY_GENERIC_EXPLODE, 2f, 1f);
        }
        for (Player p : new ArrayList<>(ctx.participants())) {
            p.clearTitle();
            GrSounds.GO.play(p);
            GrSounds.LAUNCH.play(p, 0.7f, 1f);
            if (p.getWorld() == world && p.getLocation().getX() < Mcc15Course.GATE_X) p.setVelocity(new Vector(1.3, 0.55, 0));
        }
        ctx.setTimer(gameSeconds, gameSeconds, McmGameContext.TIME_LEFT);
        updateSidebar();
    }

    // ------------------------------------------------------------------ progression

    /** The team's current room is done: placement, feedback, clean up, open the way on. Idempotent per stage. */
    void clearStage(Mcc15Lane l) {
        if (phase != Phase.RUNNING || l.stageClearing || l.finished || l.stage < 1 || l.stage > nRooms) return;
        l.stageClearing = true;
        int s = l.stage, k = kind(s);
        flushPaint();
        l.roomTicks[s] = gameTick - Math.max(l.enterTick, 0);
        l.clearTick[s] = gameTick;
        int place = 1;
        for (Mcc15Lane o : lanes) if (o != l && o.cleared[s] && o.roomTicks[s] < l.roomTicks[s]) place++;
        l.cleared[s] = true;
        log("lane " + l.index + " cleared stage " + s + " (" + roomName(k) + ") in " + mmss(l.roomTicks[s]) + " (tick " + gameTick + ")");
        roomFeedback(l, s, k, place);
        // clean up this room for the lane only
        if (k == Mcc15Course.ROOM_BEASTS) {
            for (UUID u : l.mobs) { Entity e = Bukkit.getEntity(u); if (e != null) e.remove(); }
            l.mobs.clear();
            l.waveQueue = 0;
        } else if (k == Mcc15Course.ROOM_CAKE) {
            for (UUID u : l.animals) { Entity e = Bukkit.getEntity(u); if (e != null) e.remove(); }
            l.animals.clear();
            for (Item it : world.getEntitiesByClass(Item.class))
                if (Mcc15Course.shift(Mcc15Course.CAKE_ROOM_BOX, l.index).contains(it.getLocation().toVector())) it.remove();
        } else if (k >= Mcc15Course.ROOM_TARGETS) {
            rooms.cleanup(l, k);
        }
        for (Player p : online(l)) {
            var inv = p.getInventory();
            for (int i = 0; i < 36; i++) inv.setItem(i, null);
            inv.setItemInOffHand(null);
        }
        l.stage++;
        l.enterTick = -1;
        // prepare and open the way on
        int nk = kind(l.stage);
        if (nk == Mcc15Course.ROOM_PAINT) { l.paintingsDone = 0; placePainting(l, 0); placePainting(l, 1); }
        else if (nk == Mcc15Course.ROOM_CAKE) startCakeRoom(l);
        else if (nk >= Mcc15Course.ROOM_TARGETS && nk <= Mcc15Course.ROOM_DIGITS) rooms.reset(l, nk);
        if (nk == Mcc15Course.ROOM_SPRINT) {
            if (k <= Mcc15Course.ROOM_CAKE) setDoor(l, k, true); else startTransit(l);
        } else if (nk <= Mcc15Course.ROOM_CAKE) {
            setDoor(l, k, true);
        } else if (k >= Mcc15Course.ROOM_TARGETS && nk == k + 1) {
            setAnnexDoor(l, k, true);
        } else {
            startTransit(l);
        }
        l.stageClearing = false;
        updateSidebar();
    }

    /**
     * Room cleared: banner, chat line, sound for the team; MCC-style line for the other teams. With
     * {@code coins.pay-timing: immediate} (default) the room placement pool is paid NOW (provisional place = rank among
     * the teams that cleared this room so far, by time in the room) through the core's objective-coins API, so every
     * member sees the ROOM COMPLETED banner and the core's chat line "+44 coins (Room 3 cleared, 2nd)".
     */
    private void roomFeedback(Mcc15Lane l, int s, int k, int place) {
        String name = roomName(k);
        String time = mmss(l.roomTicks[s]);
        List<Player> team = online(l);
        if (payImmediate) {
            double pool = GrCoins.roomPool(roomFirst, roomStep, place, roomMin);
            double each = GrCoins.payPool(ctx, team, pool, "ROOM COMPLETED!", GrCoins.roomReason(s, place));
            l.paid[s] = true;
            log("pay lane " + l.index + ": room " + s + " " + Math.round(pool) + " (" + Msg.ordinal(place) + "), " + fmt(each) + " each x" + team.size() + " (immediate)");
            if (each <= 0) for (Player p : team) ctx.showObjectiveBanner(p.getUniqueId(), "ROOM COMPLETED!", name);
        } else {
            for (Player p : team) ctx.showObjectiveBanner(p.getUniqueId(), "ROOM COMPLETED!", name);
        }
        for (Player p : team) Msg.send(p, "§aYour team completed §e[" + name + "] §ain §f" + time + " §7in §6[" + Msg.ordinal(place) + "] §7place");
        GrSounds.ROOM_COMPLETE.play(team);
        if (place <= broadcastTop) {
            for (Player p : new ArrayList<>(ctx.participants())) {
                if (laneOf.get(p.getUniqueId()) == l) continue;
                Msg.send(p, l.label + " §7have completed §e[" + name + "] §7in §6[" + Msg.ordinal(place) + "] §7place");
            }
        }
    }

    private void startTransit(Mcc15Lane l) {
        l.transitAt = gameTick + transitSeconds * 20;
        for (Player p : online(l)) {
            PData d = data.get(p.getUniqueId());
            if (d == null || d.finished) continue;
            Msg.title(p, "§eTeleporting to the next room", "§7" + roomName(kind(l.stage)), 5, transitSeconds * 20 - 5, 5);
        }
    }

    private void doTransit(Mcc15Lane l) {
        l.transitAt = -1;
        Location to = spawnLoc(l, l.stage);
        for (Player p : activePlayers(l)) {
            p.teleport(to);
            p.setFallDistance(0);
            p.setVelocity(new Vector());
            GrSounds.TELEPORT.play(p);
        }
        if (kind(l.stage) == Mcc15Course.ROOM_SPRINT) setDoor(l, 3, true);
    }

    private void startCakeRoom(Mcc15Lane l) {
        resetFarm(l, 0);
        l.eggs = l.milk = l.sugar = l.wheat = 0;
        l.cakesBaked = 0;
        l.cooking = false;
        updateCakeText(l);
        for (int i = 0; i < 3; i++)
            l.animals.add(tagged(world.spawn(Mcc15Course.loc(world, Mcc15Course.CHICKEN_SPAWN, l.index), Chicken.class, c -> {
                c.setInvulnerable(true);
                c.setEggLayTime(Integer.MAX_VALUE);
            }), l).getUniqueId());
        for (int i = 0; i < 2; i++)
            l.animals.add(tagged(world.spawn(Mcc15Course.loc(world, Mcc15Course.COW_SPAWN, l.index), Cow.class, c -> c.setInvulnerable(true)), l).getUniqueId());
    }

    /** A player crossed the finish line. */
    private void crossFinish(Player p, Mcc15Lane l, PData d) {
        if (d.finished) return;
        d.finished = true;
        GrSounds.CROSSED.play(p);
        McmFx.burst(p.getLocation().add(0, 1, 0), Color.ORANGE, 30);
        SpectatorGuard.makeSpectator(p, Mcc15Course.overview(world, l.index));
        if (!requireAll || activePlayers(l).isEmpty()) finishLane(l);
        else Msg.bar(p, "§aYou crossed the line! Waiting for the rest of your team...");
    }

    private void checkLaneFinish(Mcc15Lane l) {
        if (l.finished) return;
        boolean any = false;
        for (UUID u : l.members) { PData d = data.get(u); if (d != null && d.finished) any = true; }
        if (any && activePlayers(l).isEmpty()) finishLane(l);
    }

    /** The whole team has completed the course. */
    private void finishLane(Mcc15Lane l) {
        if (l.finished) return;
        l.finished = true;
        l.place = ++finishedCount;
        l.finishTick = gameTick;
        for (Player p : online(l)) {
            PData d = data.get(p.getUniqueId());
            if (d != null) d.finished = true;
            if (p.getGameMode() != GameMode.SPECTATOR) SpectatorGuard.makeSpectator(p, Mcc15Course.overview(world, l.index));
            ctx.showObjectiveBanner(p.getUniqueId(), "COURSE COMPLETED!", Msg.ordinal(l.place) + " place");
            Msg.send(p, "§aYour team completed the course in §f" + mmss(l.finishTick) + " §7in §6[" + Msg.ordinal(l.place) + "] §7place");
            GrSounds.COURSE_COMPLETE.play(p);
        }
        for (Player p : new ArrayList<>(ctx.participants())) {
            if (laneOf.get(p.getUniqueId()) == l) continue;
            Msg.send(p, l.label + " §7have completed the course in §f" + mmss(l.finishTick) + " §7in §6[" + Msg.ordinal(l.place) + "] §7place");
        }
        log("lane " + l.index + " finished the course in " + mmss(l.finishTick) + " (place " + l.place + ")");
        if (payImmediate) payCourse(l, true);
        updateSidebar();
    }

    private boolean allLanesDone() {
        for (Mcc15Lane l : lanes) if (!l.finished && !activePlayers(l).isEmpty()) return false;
        return true;
    }

    // ------------------------------------------------------------------ coins (team pools)

    /** Rank of a lane among the lanes that cleared stage s: by time in the room (default) or by clear order. */
    private int placeOf(Mcc15Lane l, int s) {
        int place = 1;
        for (Mcc15Lane o : lanes) {
            if (o == l || !o.cleared[s]) continue;
            if (rankByDuration ? (o.roomTicks[s] < l.roomTicks[s] || (o.roomTicks[s] == l.roomTicks[s] && o.clearTick[s] < l.clearTick[s]))
                    : o.clearTick[s] < l.clearTick[s]) place++;
        }
        return place;
    }

    private void payCourse(Mcc15Lane l, boolean now) {
        if (l.finishPaid || !l.finished) return;
        l.finishPaid = true;
        double pool = GrCoins.coursePool(coursePlacement, l.place);
        List<Player> on = online(l);
        double each = GrCoins.payPool(ctx, on, pool, null, GrCoins.courseReason(l.place));
        log("pay lane " + l.index + ": course " + Math.round(pool) + " (" + Msg.ordinal(l.place) + "), " + fmt(each) + " each x" + on.size() + (now ? " (at the finish)" : ""));
    }

    /** End of the game: every room placement and course placement not paid yet, ranked now. */
    private void payAll() {
        for (Mcc15Lane l : lanes) {
            for (int s = 1; s <= nRooms; s++) {
                if (!l.cleared[s] || l.paid[s]) continue;
                l.paid[s] = true;
                int place = placeOf(l, s);
                List<Player> on = online(l);
                double pool = GrCoins.roomPool(roomFirst, roomStep, place, roomMin);
                double each = GrCoins.payPool(ctx, on, pool, null, GrCoins.roomReason(s, place));
                log("pay lane " + l.index + ": room " + s + " " + Math.round(pool) + " (" + Msg.ordinal(place) + "), " + fmt(each) + " each x" + on.size());
            }
            payCourse(l, false);
        }
    }

    // ------------------------------------------------------------------ room actions (called by the listener)

    boolean isRunning() { return phase == Phase.RUNNING && ctx != null; }

    boolean isLive() { return phase != Phase.IDLE && ctx != null; }

    boolean isParticipant(Player p) { return ctx != null && laneOf.containsKey(p.getUniqueId()) && data.containsKey(p.getUniqueId()); }

    /** Personal coins (off by default: MCC pays none here). Pays at once through the core. */
    void award(Player p, double coins, String reason) {
        if (!personal) return;
        PData d = data.get(p.getUniqueId());
        if (d != null) d.coins += coins * scale;
        ctx.addCoins(p.getUniqueId(), coins * scale, reason);
    }

    private final Map<UUID, Integer> pendingPaint = new HashMap<>();

    /** Painted blocks are batched into one payment per second (one chat line per block would flood the chat). */
    private void flushPaint() {
        if (pendingPaint.isEmpty() || ctx == null) return;
        if (personal)
            for (var e : pendingPaint.entrySet()) {
                Player p = Bukkit.getPlayer(e.getKey());
                if (p != null) award(p, cPaintBlock * e.getValue(), "Painting");
            }
        pendingPaint.clear();
    }

    void onKill(Player killer, Entity victim) {
        PData d = data.get(killer.getUniqueId());
        if (d == null) return;
        d.kills++;
        if (personal) {
            ctx.addKillCoins(killer.getUniqueId(), cKill * scale, null, victim.getName(), "Monster defeated");
            d.coins += cKill * scale;
        }
        world.spawnParticle(Particle.HAPPY_VILLAGER, victim.getLocation().add(0, 0.6, 0), 12, 0.3, 0.3, 0.3);
        killer.playSound(killer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
    }

    void pickColour(Player p, Mcc15Paint c) {
        p.getInventory().setItemInMainHand(brush(p, c));
        GrSounds.PAINTPOT.play(p);
        Msg.bar(p, "§7Brush colour: " + c.code + "§l" + c.nice);
    }

    void shoot(Player p, Mcc15Paint c) {
        Mcc15Lane l = laneOf.get(p.getUniqueId());
        if (l == null) return;
        Snowball s = p.launchProjectile(Snowball.class, p.getEyeLocation().getDirection().multiply(2.0));
        s.setItem(new ItemStack(c.dye));
        s.getPersistentDataContainer().set(paintKey, PersistentDataType.INTEGER, c.ordinal());
        tagged(s, l);
        GrSounds.PAINTBRUSH.play(p);
    }

    /** Paint hit: every unpainted block of this colour in a 4x4 square around the hit block turns into paint. */
    void paintHit(Player shooter, Mcc15Lane l, Mcc15Paint c, Block hit) {
        if (kindOfLane(l) != Mcc15Course.ROOM_PAINT || l.stageClearing) return;
        int lz = hit.getZ() - l.dz(), w = lz == Mcc15Course.WALL_Z[0] ? 0 : lz == Mcc15Course.WALL_Z[1] ? 1 : -1;
        if (w < 0 || l.painting[w] < 0 || l.wallDone[w]) return;
        PData d = shooter == null ? null : data.get(shooter.getUniqueId());
        int got = 0;
        for (int i = -2; i < 2; i++)
            for (int j = -2; j < 2; j++) {
                int col = hit.getX() + i - Mcc15Course.CANVAS_X0, row = hit.getY() + j - Mcc15Course.WALL_Y0;
                if (col < 0 || col >= Mcc15Course.PAINT_W || row < 0 || row >= Mcc15Course.PAINT_H) continue;
                if (l.painted[w][row][col] || library[l.painting[w]][row][col] != c) continue;
                l.painted[w][row][col] = true;
                l.paintedCount[w]++;
                got++;
                world.getBlockAt(hit.getX() + i, hit.getY() + j, hit.getZ()).setType(c.concrete, false);
            }
        if (got == 0) return;
        world.spawnParticle(Particle.HAPPY_VILLAGER, hit.getLocation().add(0.5, 0.5, 0.5), 8, 0.6, 0.6, 0.3);
        if (d != null) {
            d.paintedBlocks += got;
            pendingPaint.merge(shooter.getUniqueId(), got, Integer::sum);
        }
        if (l.paintedCount[w] >= Mcc15Course.PAINT_W * Mcc15Course.PAINT_H) {
            l.wallDone[w] = true;
            l.paintingsDone++;
            for (Player p : online(l)) {
                PData pd = data.get(p.getUniqueId());
                if (pd == null || pd.finished) continue;
                pd.paintings++;
                if (personal) { pd.coins += cPainting * scale; ctx.addObjectiveCoins(p.getUniqueId(), cPainting * scale, null, "Painting completed"); }
                Msg.bar(p, "§aPainting matched! (" + Math.min(l.paintingsDone, paintingsFor(l)) + "/" + paintingsFor(l) + ")");
                GrSounds.STEP_DONE.play(p);
            }
            if (l.paintingsDone >= paintingsFor(l)) clearStage(l);
        }
    }

    /** Right-click on the giant cake with an ingredient: the whole stack goes in (max 48 of each). */
    void deposit(Player p, Mcc15Lane l) {
        if (kindOfLane(l) != Mcc15Course.ROOM_CAKE) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        Material m = hand.getType();
        int amt = hand.getAmount();
        int before;
        switch (m) {
            case EGG -> { before = l.eggs; l.eggs = Math.min(48, l.eggs + amt); }
            case MILK_BUCKET -> { before = l.milk; l.milk = Math.min(48, l.milk + amt); }
            case SUGAR -> { before = l.sugar; l.sugar = Math.min(48, l.sugar + amt); }
            case WHEAT -> { before = l.wheat; l.wheat = Math.min(48, l.wheat + amt); }
            default -> { Msg.bar(p, "§7Bring §feggs, milk, sugar §7and §fwheat §7to the cake!"); return; }
        }
        if (before >= 48) { Msg.bar(p, "§cThe cake has enough of that already!"); return; }
        PData d = data.get(p.getUniqueId());
        if (d != null) d.ingredients++;
        award(p, cIngredient, "Ingredient added");
        p.getInventory().setItemInMainHand(null);
        GrSounds.INGREDIENT.play(online(l));
        bake(l);
    }

    private void bake(Mcc15Lane l) {
        if (kindOfLane(l) != Mcc15Course.ROOM_CAKE) return;
        updateCakeText(l);
        if (l.cooking || l.eggs < 2 || l.milk < 2 || l.sugar < 2 || l.wheat < 2) return;
        l.eggs -= 2; l.milk -= 2; l.sugar -= 2; l.wheat -= 2;
        l.cooking = true;
        l.cakesBaked++;
        Location at = Mcc15Course.loc(world, Mcc15Course.CAKE, l.index).add(0, 1.5, 0);
        world.spawnParticle(Particle.TOTEM_OF_UNDYING, at, 40, 1, 0.8, 1, 0.3);
        for (Player p : online(l)) {
            PData d = data.get(p.getUniqueId());
            if (d == null || d.finished) continue;
            d.cakes++;
            if (personal) { d.coins += cCake * scale; ctx.addObjectiveCoins(p.getUniqueId(), cCake * scale, null, "Cake baked"); }
            Msg.bar(p, "§aCake baked! (" + Math.min(l.cakesBaked, cakesFor(l)) + "/" + cakesFor(l) + ")");
            GrSounds.CAKE_BAKED.play(p);
        }
        updateCakeText(l);
        if (l.cakesBaked >= cakesFor(l)) { clearStage(l); return; }
        Bukkit.getScheduler().runTaskLater(plugin, () -> { l.cooking = false; if (isRunning()) bake(l); }, 60L);
    }

    /** Sugar cane broken: the cane from there up disappears and drops that much sugar (regrows 1 block / 0.5 s). */
    boolean breakCane(Mcc15Lane l, Block bl) {
        if (kindOfLane(l) != Mcc15Course.ROOM_CAKE) return false;
        int n = 0;
        for (Block c = bl; c.getType() == Material.SUGAR_CANE; c = c.getRelative(0, 1, 0)) { c.setType(Material.AIR, false); n++; }
        if (n > 0) tagged(world.dropItemNaturally(bl.getLocation().add(0.5, 0.5, 0.5), new ItemStack(Material.SUGAR, n)), l);
        return true;
    }

    boolean breakWheat(Mcc15Lane l, Block bl) {
        if (kindOfLane(l) != Mcc15Course.ROOM_CAKE || !(bl.getBlockData() instanceof Ageable a) || a.getAge() < a.getMaximumAge()) return false;
        bl.setType(Material.AIR, false);
        tagged(world.dropItemNaturally(bl.getLocation().add(0.5, 0.3, 0.5), new ItemStack(Material.WHEAT)), l);
        return true;
    }

    /** An arrow of a player hit a block (Target Booths). */
    void arrowHit(Player shooter, Block hit) {
        Mcc15Lane l = shooter == null ? null : laneOf.get(shooter.getUniqueId());
        if (l == null || !isRunning() || kindOfLane(l) != Mcc15Course.ROOM_TARGETS || hit.getType() != Material.TARGET) return;
        rooms.arrowHit(l, hit);
    }

    /** A right-click on a button in the annex. */
    void pressButton(Player p, Block bl) {
        Mcc15Lane l = laneOf.get(p.getUniqueId());
        PData d = data.get(p.getUniqueId());
        if (l == null || d == null || d.finished || !isRunning() || l.stageClearing) return;
        if (Mcc15Course.laneAtZ(bl.getZ()) != l.index) return;
        rooms.press(p, l, bl);
    }

    Mcc15Lane laneByIndex(Integer i) { return i == null || i < 0 || i >= lanes.size() ? null : lanes.get(i); }

    Mcc15Lane laneOf(Entity e) {
        return laneByIndex(e.getPersistentDataContainer().get(laneKey, PersistentDataType.INTEGER));
    }

    Mcc15Lane laneOfPlayer(UUID u) { return laneOf.get(u); }

    // ------------------------------------------------------------------ HUD

    private int clearedCount(Mcc15Lane l) {
        int n = 0;
        for (int s = 1; s <= nRooms; s++) if (l.cleared[s]) n++;
        return n;
    }

    /** Lanes best first: finished teams by place, then by rooms cleared (ties: lane order). */
    private List<Mcc15Lane> rankedLanes() {
        List<Mcc15Lane> sorted = new ArrayList<>(lanes);
        sorted.sort((a, b2) -> {
            if (a.finished != b2.finished) return a.finished ? -1 : 1;
            if (a.finished) return Integer.compare(a.place, b2.place);
            int c = Integer.compare(clearedCount(b2), clearedCount(a));
            return c != 0 ? c : Integer.compare(a.index, b2.index);
        });
        return sorted;
    }

    /**
     * Shared sidebar lines. Everything Grid Runners shows lives in the per-player footer ({@link #footer}), so the shared
     * block stays empty; a core without footers gets the team list here instead.
     */
    private void updateSidebar() {
        if (ctx == null) return;
        // owner 2026-12-04: Grid Runners shows its own "Rooms Completed" standings; no Game Coins block (no stray team row)
        try { ctx.setSidebarCoinBlock(McmGameContext.CoinBlock.HIDDEN); } catch (Throwable ignored) { }
        if (footerOk) { ctx.setSidebarLines(List.of()); return; }
        List<String> lines = new ArrayList<>(GrHud.teamList(rows(null), 3));
        ctx.setSidebarLines(lines);
    }

    private List<GrHud.Row> rows(Mcc15Lane own) {
        List<GrHud.Row> rows = new ArrayList<>();
        for (Mcc15Lane l : rankedLanes())
            rows.add(new GrHud.Row(l.label, clearedCount(l), nRooms, l.finished, l.place, l.dnf, l == own));
        return rows;
    }

    /**
     * Per-player sidebar under the coin block (MCC GR sidebar, sentence case):
     * <pre>
     * Room 3/8: Bake some Cakes
     * Room Time: 00:41
     * Goal: 1/2 cakes
     *
     * Rooms Completed:
     * 1. Red Rabbits ...... 5/8
     * ...
     * </pre>
     */
    private List<String> footer(UUID u) {
        Mcc15Lane l = laneOf.get(u);
        if (l == null || phase == Phase.IDLE) return List.of();
        List<String> out = new ArrayList<>();
        if (phase == Phase.LOADING || phase == Phase.COUNTDOWN) {
            out.add("§bRoom 0/" + nRooms + ": §fStart");
            out.add("§bRoom Time: §f--:--");
            out.add("§bGoal: §f" + nRooms + " rooms, then sprint");
        } else if (l.finished) {
            out.add("§a§lCourse completed! §f" + Msg.ordinal(l.place));
            out.add(GrHud.timeLine("Course Time", l.finishTick));
            out.add("§bRooms: §f" + clearedCount(l) + "§7/" + nRooms);
        } else {
            int k = kind(l.stage);
            if (k == Mcc15Course.ROOM_SPRINT) {
                out.add("§bFinal Sprint: §fRace to the finish!");
                out.add(GrHud.timeLine("Course Time", gameTick));
                out.add("§bRooms: §f" + clearedCount(l) + "§7/" + nRooms + " §a✔");
            } else if (k <= 0) {
                out.add("§bRoom 0/" + nRooms + ": §fStart");
                out.add("§bRoom Time: §f--:--");
                out.add("§bGoal: §fhead into room 1");
            } else {
                out.add(GrHud.roomLine(l.stage, nRooms, roomName(k)));
                out.add(GrHud.timeLine("Room Time", l.enterTick < 0 ? -1 : gameTick - l.enterTick));
                out.add("§bGoal: §f" + (l.transitAt >= 0 ? "teleporting..." : goalText(l, k)));
            }
        }
        out.add("");
        out.addAll(GrHud.teamList(rows(l), 4));
        return out;
    }

    /** Short progress for the sidebar "Goal:" line, with units. */
    private String goalText(Mcc15Lane l, int k) {
        return switch (k) {
            case Mcc15Course.ROOM_BEASTS -> l.waves == 0 ? "defeat " + wavesNeeded(l) + " waves"
                    : "wave " + Math.max(1, Math.min(l.waves, wavesNeeded(l))) + "/" + wavesNeeded(l) + ", " + (l.mobs.size() + l.waveQueue) + " left";
            case Mcc15Course.ROOM_PAINT -> l.paintingsDone + "/" + paintingsFor(l) + " paintings";
            case Mcc15Course.ROOM_CAKE -> l.cakesBaked + "/" + cakesFor(l) + " cakes";
            case Mcc15Course.ROOM_TARGETS -> rooms.progress(l, k) + " targets";
            case Mcc15Course.ROOM_BRIDGE -> rooms.progress(l, k);
            case Mcc15Course.ROOM_CLIMB -> rooms.progress(l, k) + " lamps lit";
            case Mcc15Course.ROOM_CODE -> rooms.progress(l, k);
            case Mcc15Course.ROOM_DIGITS -> rooms.progress(l, k) + " digits";
            default -> "";
        };
    }

    /** Action bar of one player: his job in the room if it has one, else the objective ("" = none). */
    private String barText(Mcc15Lane l, Player p) {
        int k = kind(l.stage);
        if (k <= 0) return "";
        if (l.transitAt >= 0) return "§eTeleporting to the next room...";
        if (!inRegion(p.getLocation(), l, l.stage) && k != Mcc15Course.ROOM_SPRINT && l.enterTick < 0) return "§7Head into the next room";
        if (k >= Mcc15Course.ROOM_TARGETS && k <= Mcc15Course.ROOM_DIGITS) {
            String role = rooms.role(l, p, k);
            if (!role.isEmpty()) return role;
        }
        String n = switch (k) {
            case Mcc15Course.ROOM_BEASTS -> Math.min(Math.max(l.wavesDone, 0), wavesNeeded(l)) + "/" + wavesNeeded(l) + " waves";
            case Mcc15Course.ROOM_PAINT -> l.paintingsDone + "/" + paintingsFor(l);
            case Mcc15Course.ROOM_CAKE -> l.cakesBaked + "/" + cakesFor(l);
            default -> k >= Mcc15Course.ROOM_TARGETS && k <= Mcc15Course.ROOM_DIGITS ? goalText(l, k) : "";
        };
        return "§f" + Mcc15Course.ROOM_BAR[k].replace("{n}", n);
    }

    static String fmt(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v); }

    /** Paintings to copy: the configured number, 1 for a solo player (one painting per pair of players). */
    private int paintingsFor(Mcc15Lane l) { return activePlayers(l).size() >= 2 ? paintingsNeeded : 1; }

    /** Cakes to bake: the configured number, one less for teams of 1-2 (min 1). */
    private int cakesFor(Mcc15Lane l) { return activePlayers(l).size() >= 3 ? cakesNeeded : Math.max(1, cakesNeeded - 1); }

    /** Members of the lane that are online in the course world. */
    List<Player> online(Mcc15Lane l) {
        List<Player> out = new ArrayList<>();
        for (UUID u : l.members) { Player p = Bukkit.getPlayer(u); if (p != null && p.isOnline() && p.getWorld() == world) out.add(p); }
        return out;
    }

    /** Online members that are still playing (not past the finish line, not spectating). */
    List<Player> activePlayers(Mcc15Lane l) {
        List<Player> out = new ArrayList<>();
        for (Player p : online(l)) {
            PData d = data.get(p.getUniqueId());
            if (d != null && !d.finished && p.getGameMode() != GameMode.SPECTATOR) out.add(p);
        }
        return out;
    }

    // ------------------------------------------------------------------ end

    private void endGame(String reason) {
        if (phase == Phase.ENDING || phase == Phase.IDLE || ctx == null) return;
        phase = Phase.ENDING;
        if (task != null) { task.cancel(); task = null; }
        removeEntities();
        flushPaint();
        int dnf = 0;
        for (Mcc15Lane l : lanes) if (!l.finished && !l.members.isEmpty()) { l.dnf = true; dnf++; }
        log((gameTick >= gameSeconds * 20 ? "time up" : "game over") + ", " + dnf + " DNF");
        payAll();
        ctx.broadcast("§6§lGrid Runners §7- " + reason);
        List<Mcc15Lane> sorted = new ArrayList<>(lanes);
        sorted.sort((a, b2) -> {
            if (a.finished != b2.finished) return a.finished ? -1 : 1;
            if (a.finished) return Integer.compare(a.place, b2.place);
            int c = Integer.compare(clearedCount(b2), clearedCount(a));
            return c != 0 ? c : Integer.compare(a.index, b2.index);
        });
        for (Mcc15Lane l : sorted) {
            ctx.broadcast(" " + l.label + "§7: " + (l.finished ? "§a" + Msg.ordinal(l.place) + " §7" + mmss(l.finishTick) + " §8(" + clearedCount(l) + "/" + nRooms + " rooms)"
                    : "§cDNF §7(" + clearedCount(l) + "/" + nRooms + " rooms)"));
        }
        McmFx.title(ctx.participants(), "§6Grid Runners over", "§7" + reason, 5, 50, 10);
        updateSidebar();
        endTask = Bukkit.getScheduler().runTaskLater(plugin, () -> { endTask = null; finishNow(reason); }, FastTest.ticks(100L));
    }

    private void finishNow(String reason) {
        McmGameContext c = ctx;
        if (c == null) return;
        cleanup();
        c.finish(reason);
    }

    /** Owner 2026-12-07: teammates (lane mates) glow for each other (per viewer, config team-glow). */
    private final TeamGlow teamGlow;

    private void cleanup() {
        gen++;
        teamGlow.stop();
        if (task != null) { task.cancel(); task = null; }
        if (endTask != null) { endTask.cancel(); endTask = null; }
        if (loadTimeout != null) { loadTimeout.cancel(); loadTimeout = null; }
        if (ctx != null) {
            try { ctx.setSidebarFooter(null); } catch (Throwable ignored) { }
            for (Player p : new ArrayList<>(ctx.participants())) {
                setAttackSpeed(p, 4.0);
                if (p.getWorld() != world) continue;
                p.getInventory().clear();
                for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
                p.setGameMode(GameMode.SURVIVAL);
            }
        }
        removeEntities();
        if (world != null) world.removePluginChunkTickets(plugin);
        phase = Phase.IDLE;
        ctx = null;
    }

    private void removeEntities() {
        if (world == null) return;
        for (Entity e : new ArrayList<>(world.getEntities())) if (!(e instanceof Player)) e.remove();
        for (Mcc15Lane l : lanes) { l.mobs.clear(); l.animals.clear(); l.roomEntities.clear(); }
    }

    @Override
    public void stop() { cleanup(); }

    @Override
    public boolean onLateJoin(Player player, McmGameContext context) {
        if (world == null || lanes.isEmpty() || phase == Phase.IDLE) return false;
        Mcc15Lane own = laneOf.get(player.getUniqueId());
        PData d = data.get(player.getUniqueId());
        if (own == null) {
            // owner 2026-12-15: a team member who was not online at the start (the core made him a participant) runs
            // with his team's lane if it is still on the course; a team with no lane (not in this game) or a lane that
            // already finished cannot take him (false: he spectates without cancelling his team's boost)
            if (context == null || !context.participants().contains(player) || phase == Phase.ENDING) return false;
            Mcc15Lane lane = laneFor(McmFx.sideKeyOf(context, player));
            if (lane == null || lane.finished) return false;
            lane.members.add(player.getUniqueId());
            laneOf.put(player.getUniqueId(), lane);
            d = new PData();
            data.put(player.getUniqueId(), d);
            log("late join: " + player.getName() + " joins lane " + lane.index);
            if (phase == Phase.LOADING) {
                Msg.send(player, "§aYou're in! §7You run with your team when the game starts.");
                return true;   // beginCountdown places every participant
            }
            preparePlayer(player, spawnLoc(lane, phase == Phase.COUNTDOWN ? 0 : lane.stage));
            d.area = 0;
            Msg.send(player, "§aYou're in! §7You join your team's run.");
            return true;
        }
        if (d != null && !d.finished && !own.finished && (phase == Phase.RUNNING || phase == Phase.COUNTDOWN)) {
            preparePlayer(player, spawnLoc(own, phase == Phase.COUNTDOWN ? 0 : own.stage));
            d.area = 0;
            Msg.send(player, "§7Welcome back! You are back in your team's room.");
            return true;
        }
        SpectatorGuard.makeSpectator(player, Mcc15Course.overview(world, own.index));
        Msg.send(player, "§7Grid Runners is in progress - you are spectating.");
        return true;
    }

    /** owner 2026-12-15: the lane that runs side {@code key}, or null if that side is not in this game. */
    private Mcc15Lane laneFor(String key) {
        if (key == null) return null;
        for (Mcc15Lane l : lanes) if (l.sideKeys.contains(key)) return l;
        return null;
    }

    /**
     * owner 2026-12-15: an admin moved a player to another team mid-game; the move counts at once. He leaves his old
     * lane and joins the new team's lane in its current room (fresh kit, like a reconnect); if the new team's lane has
     * already finished he spectates it, and if the new team has no lane in this game he sits the game out. The old
     * lane is checked for "everyone left has crossed the finish".
     */
    @Override
    public boolean onTeamChange(Player p, String oldSideKey, String newSideKey, McmGameContext c) {
        if (world == null || lanes.isEmpty() || phase == Phase.IDLE) return true;
        UUID id = p.getUniqueId();
        Mcc15Lane old = laneOf.get(id);
        if (old == null) return true;                      // not in this game: the core's late join takes him in
        try {
            Mcc15Lane nu = laneFor(newSideKey);
            if (nu == old) return true;
            old.members.remove(id);
            laneOf.remove(id);
            PData d = data.computeIfAbsent(id, k -> new PData());
            if (nu == null) {
                d.finished = true;
                if (phase != Phase.LOADING) SpectatorGuard.makeSpectator(p, Mcc15Course.overview(world, old.index));
                Msg.send(p, "§7Your new team is not in this Grid Runners game - you spectate.");
            } else {
                nu.members.add(id);
                laneOf.put(id, nu);
                d.area = 0;
                if (nu.finished) {
                    d.finished = true;
                    if (phase != Phase.LOADING) SpectatorGuard.makeSpectator(p, Mcc15Course.overview(world, nu.index));
                    Msg.send(p, "§7Your new team has already finished the course - you spectate.");
                } else {
                    d.finished = false;
                    if (phase == Phase.RUNNING || phase == Phase.COUNTDOWN) preparePlayer(p, spawnLoc(nu, phase == Phase.COUNTDOWN ? 0 : nu.stage));
                    Msg.send(p, "§aYou now run with " + nu.label + "§a.");
                }
            }
            if (phase == Phase.RUNNING) checkLaneFinish(old);
            log("team change: " + p.getName() + " " + oldSideKey + " -> " + newSideKey + " (lane " + old.index + " -> " + (nu == null ? "none" : nu.index) + ")");
        } catch (Throwable t) {
            log("team change of " + p.getName() + " failed: " + t);
        }
        return true;
    }

    private SpectatorGuard.Zone spectatorZone(Player p) {
        if (phase == Phase.IDLE || world == null || lanes.isEmpty() || p.getWorld() != world) return null;
        Mcc15Lane own = laneOf.get(p.getUniqueId());
        if (own != null) return new SpectatorGuard.Zone(world, Mcc15Course.shift(Mcc15Course.LANE_ALL, own.index), Mcc15Course.overview(world, own.index));
        return new SpectatorGuard.Zone(world, Mcc15Course.LANE_ALL.clone().union(Mcc15Course.shift(Mcc15Course.LANE_ALL, lanes.size() - 1)),
                Mcc15Course.overview(world, 0));
    }

    /** /mcm skipwait: countdown -> GO now; results wait -> finish now. */
    @Override
    public boolean skipWait() {
        if (ctx == null) return false;
        if (phase == Phase.COUNTDOWN) { go(); return true; }
        if (phase == Phase.ENDING && endTask != null) { endTask.cancel(); endTask = null; finishNow("Grid Runners over"); return true; }
        return false;
    }

    /** /mcm skip: every team's current room is cleared now; a team in the sprint is finished. */
    @Override
    public boolean skipRound() {
        if (!isRunning()) return false;
        for (Mcc15Lane l : new ArrayList<>(lanes)) {
            if (l.finished) continue;
            if (l.stage <= nRooms) clearStage(l);
            else {
                for (Player p : online(l)) { PData d = data.get(p.getUniqueId()); if (d != null) d.finished = true; }
                finishLane(l);
            }
        }
        return true;
    }

    void shutdown() {
        cleanup();
        annex.cancel();
    }
}
