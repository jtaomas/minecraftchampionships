package com.mcm.games.sandsoftime;

import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Chest;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.ShieldMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Sands of Time on the converted MCC x Minecraft 15th Anniversary pyramid (game id {@code sandsoftime15}), played
 * with the Java MCC (Noxcrew) team rules; see PLAN_MCC_SANDS.md and README.md.
 *
 * Every team runs its own copy of the pyramid ({@link PyramidWorlds}, {@link PyramidInstance}) against one team sand
 * timer ({@link PyramidTeam}, shown only by the physical {@link HourglassGauge}): 30 s grace, then 1:50, cap 2:00,
 * +10 s per Sand of Time deposited at the hourglass. Coins are carried until they are banked at the Sphinx (20 % fee,
 * you stay inside) or by walking out of the exit portal (100 %, you cannot return). Death entombs you under the
 * Sphinx (a teammate pays 1 sand to free you) and leaves a grave with 80 % of your carried coins plus your sand and
 * keys. When the timer runs out, the team's exit and Sphinx close and everyone still inside is locked in: their
 * carried coins are lost, the banked pool is kept. At the end the core splits each team's banked pool evenly.
 *
 * Team logic (state model, timer drain, ticks, deposit, bank, revive) is ported from the classic
 * {@link SandsOfTimeGame}, which stays unregistered.
 */
final class PyramidGame implements McmGame, Listener {
    // ---- fixed map points (block coordinates from the map; see README "Sands of Time: Pyramid")
    private static final double START_X = 2160.25, START_Y = 51.0, START_Z = 79.17;   // entrance hall, facing north
    private static final double LOBBY_X = 2160.0, LOBBY_Y = 61.0, LOBBY_Z = 100.0;     // waiting room above the hall
    /** The purple exit portal behind the start (x 2155..2164, y 51..55, z 86) plus the light-block gap behind it. */
    private static final BoundingBox EXIT = new BoundingBox(2155, 51, 86, 2165, 56, 88);
    /** Everything a spectator may see; anything below MIN_Y is the void. */
    private static final BoundingBox ARENA = new BoundingBox(2088, 18, -18, 2232, 100, 136);
    private static final double MIN_Y = 20;

    static final String[] KEY_NAMES = {"§fIron Key", "§6Gold Key", "§bDiamond Key", "§5Netherite Key"};
    private static final Color[] KEY_GLOW = {Color.fromRGB(0xE0E0E0), Color.fromRGB(0xFFC832), Color.fromRGB(0x4EE6E6), Color.fromRGB(0x8A4FD0)};
    private static final Material[] MARKER_EXTRA = {Material.WHITE_CARPET, Material.BLACK_CARPET, Material.LIGHT_GRAY_CARPET,
            Material.GRAY_CARPET, Material.BROWN_CARPET, Material.PINK_CARPET, Material.CYAN_CARPET, Material.PURPLE_CARPET};

    /** The five MCC start cards (sot-2 notes 9.1, frames 30-34 and 38): heading, body lines, red italic tail. */
    private static final String[][] CARDS = {
            {"Sands of Time is a teamwork based PvE game!",
                    "As a team, you must delve into a dangerous dungeon and escape with as many coins as you can find.",
                    "Careful you don't get locked in though!"},
            {"Banking:",
                    "At any point, you can walk out the dungeon and bank the coins you're carrying. But you cannot return after doing so. On game end, you only win the coins that you banked.",
                    "Alternatively, you can stay inside and bank your coins at a Sphinx in your hub room, but this comes at a 20% fee.",
                    ""},
            {"Vaults:",
                    "You will find large amounts of treasure in locked chests.",
                    "They need a matching key.",
                    "Communicate with your teammates to keep track of these.",
                    ""},
            {"Extra Tips:",
                    "- Each team member has a unique 'Marker' item. You can use these to help each other navigate through the dungeon.",
                    "- The dungeon is filled with extra loot that will help you. Look out for it scattered around on the floor.",
                    "- Health Regeneration is increased outside of combat.",
                    ""},
            {"Timer:",
                    "The only way to keep track of time is the physical sand timer itself. Keep your eyes on it!",
                    "The timer can be filled to a maximum of 2 minutes.",
                    "Each sand block is worth 10 seconds.",
                    "Running out of time closes both the exit and the Sphinx."},
    };

    // ---- config (PLAN_MCC_SANDS.md Phase 8; W = MCC wiki, G = guide, D = default)
    int graceSec = 30, startSec = 110, capSec = 120, sandSec = 10, holdSec = 30, exitGrace = 3, hardCap = 1200;
    boolean hudTimer;
    int[] coinValues = {30, 5, 20, 30};             // by coin_stack variant 0..3
    int[] chestValues = {50, 100, 200, 400};        // iron, gold, diamond, netherite chest
    int killCoins = 3, sacrificeCost = 2, sacrificeCoins = 25, reviveCost = 1, soloAutoRevive = 20;
    double sphinxFee = 0.20, deathKeep = 0.80, perCoin = 1.0, escapeBonus = 0;
    boolean splitEvenly = true;
    List<Double> placement = new ArrayList<>();
    int instancesMax = 12, waveSeconds = 10, mobLifeSeconds = 45, maxMobs = 16;
    double[] ptHourglass = {2160.0, 49.5, 64.0}, ptSphinx = {2168.5, 51.0, 51.5}, ptExitLabel = {2160.0, 56.4, 85.3};
    List<double[]> ptTombs = new ArrayList<>(), ptAltars = new ArrayList<>();
    boolean debug;

    enum Phase { PREPARING, HOLD, GRACE, PLAYING, ENDING }

    enum Status { ACTIVE, ENTOMBED, ESCAPED, TRAPPED, OFFLINE }

    static final class Run {
        final UUID id; final String name; final int memberIdx;
        PyramidTeam team;                   // owner 2026-12-15: not final - an admin may move the player to another team
        Status status = Status.ACTIVE;
        Status beforeOffline;               // status to restore on rejoin
        boolean entered;                    // teleported into the dungeon at GO
        int carried;                        // coins carried (unbanked), base coins
        int bankedOwn;                      // this player's own contribution to the bank (split-banked-evenly: false)
        int kills, sands, stacks, chests, revivesGiven;
        int tombSlot = -1, entombedAtSec, exitReadyAt;
        Location lastSafe;                  // last on-ground spot inside the dungeon (grave position)
        ItemStack[] savedInv, savedArmor; ItemStack savedOff; double savedHealth; Location savedLoc;   // OFFLINE
        long lastHint, lastDamageMs;
        Material marker = Material.WHITE_CARPET;

        Run(UUID id, String name, PyramidTeam team, int memberIdx) { this.id = id; this.name = name; this.team = team; this.memberIdx = memberIdx; }

        boolean inside() {
            return status == Status.ACTIVE || status == Status.ENTOMBED
                    || (status == Status.OFFLINE && beforeOffline != Status.ESCAPED && beforeOffline != Status.TRAPPED);
        }
    }

    /** One placed collectible: its map spot and the display entities a team stops seeing once it took it. */
    static final class Pickup {
        final int idx; final PyramidMap.Spot spot; final Location at;
        final List<Entity> shown = new ArrayList<>();
        final List<Display> spin = new ArrayList<>();
        Pickup(int idx, PyramidMap.Spot spot, Location at) { this.idx = idx; this.spot = spot; this.at = at; }
    }

    /** A dead player's loot at the spot they died: 80 % of their carried coins plus their sand and keys. */
    static final class Grave {
        final PyramidTeam team; final String owner; final Location at; final int coins; final List<ItemStack> items;
        final List<Entity> shown = new ArrayList<>();
        ItemDisplay icon;
        Grave(PyramidTeam team, String owner, Location at, int coins, List<ItemStack> items) {
            this.team = team; this.owner = owner; this.at = at; this.coins = coins; this.items = items;
        }
    }

    private final SandsOfTimePlugin plugin;
    private final PyramidMap map;
    private final NamespacedKey keyTag, keyIdxTag, pointTag, freezeSpeed, freezeJump;
    private final Random rnd = new Random();
    private McmGameContext ctx;
    private boolean running, prepared;
    private int gen, worldGen;
    private Phase phase;
    private int holdLeft, holdTotal, graceLeft, playSec, cardIdx, tick2;
    private SpectatorGuard guard;
    private final List<BukkitTask> tasks = new ArrayList<>();
    private final Map<UUID, Run> runs = new LinkedHashMap<>();
    private final Map<String, PyramidTeam> teams = new LinkedHashMap<>();
    private final List<PyramidInstance> instances = new ArrayList<>();
    private final Map<UUID, PyramidInstance> byWorld = new HashMap<>();
    /** Run worlds loaded by this plugin and not yet unloaded (survives cleanup until the delayed unload). */
    private final List<World> liveWorlds = new ArrayList<>();
    private final List<Grave> graves = new ArrayList<>();
    private float spinAngle;
    private String endReason = "Sands of Time over";

    PyramidGame(SandsOfTimePlugin plugin) {
        this.plugin = plugin;
        this.map = new PyramidMap(plugin);
        this.keyTag = new NamespacedKey(plugin, "pyramid_key");
        this.keyIdxTag = new NamespacedKey(plugin, "pyramid_key_idx");
        this.pointTag = new NamespacedKey(plugin, "sot_point");
        this.freezeSpeed = new NamespacedKey(plugin, "tomb_speed");
        this.freezeJump = new NamespacedKey(plugin, "tomb_jump");
        this.teamGlow = new TeamGlow(plugin,
                () -> { List<Player> l = new ArrayList<>(); for (UUID id : runs.keySet()) { Player p = Bukkit.getPlayer(id); if (p != null) l.add(p); } return l; },
                p -> { Run r = runs.get(p.getUniqueId()); return r == null ? null : r.team.sideKey; },
                p -> { Run r = runs.get(p.getUniqueId());
                       return running && (phase == Phase.HOLD || phase == Phase.GRACE || phase == Phase.PLAYING)
                               && r != null && r.status == Status.ACTIVE; });
    }

    /** Owner 2026-12-07: active teammates glow for each other (per viewer, config team-glow). */
    private final TeamGlow teamGlow;

    boolean templateOk() { return PyramidMap.templateOk(plugin); }

    @Override public String id() { return "sandsoftime15"; }
    @Override public String displayName() { return "Sands of Time: Pyramid"; }
    @Override public Material icon() { return Material.CHISELED_RED_SANDSTONE; }
    @Override public String description() { return "MCC Sands of Time on the MCC x Minecraft pyramid: one dungeon per team, one sand timer per team, bank before you get locked in."; }
    @Override public boolean useCoreScoreboard() { return true; }
    @Override public String currentMap() { return running ? "mcc15_pyramid" : null; }
    @Override public String currentMapTitle() { return running ? "MCC x Minecraft Pyramid" : null; }

    // ================================================================== config

    private void readConfig() {
        var c = plugin.getConfig();
        graceSec = Math.max(0, c.getInt("pyramid.grace-seconds", 30));
        capSec = Math.max(10, c.getInt("pyramid.cap-seconds", 120));
        startSec = Math.max(5, Math.min(capSec, c.getInt("pyramid.start-seconds", 110)));
        sandSec = Math.max(1, c.getInt("pyramid.sand-seconds", 10));
        holdSec = Math.max(1, c.contains("pyramid.hold-seconds") ? c.getInt("pyramid.hold-seconds", 30)
                : c.getInt("pyramid.countdown-seconds", 30));
        exitGrace = Math.max(0, c.getInt("pyramid.exit-grace-seconds", 3));
        hardCap = Math.max(60, c.getInt("pyramid.hard-cap-seconds", 1200));
        hudTimer = c.getBoolean("pyramid.hud-timer", false);
        List<Integer> cv = c.getIntegerList("pyramid.coin-stack-values");
        if (cv.size() == 4) for (int i = 0; i < 4; i++) coinValues[i] = cv.get(i);
        List<Integer> ch = c.getIntegerList("pyramid.chest-values");
        if (ch.size() == 4) for (int i = 0; i < 4; i++) chestValues[i] = ch.get(i);
        killCoins = Math.max(0, c.getInt("pyramid.kill-coins", 3));
        sphinxFee = clamp01(c.getDouble("pyramid.sphinx-fee", 0.20));
        deathKeep = clamp01(c.getDouble("pyramid.death-keep", 0.80));
        sacrificeCost = Math.max(1, c.getInt("pyramid.sacrifice-cost", 2));
        sacrificeCoins = Math.max(0, c.getInt("pyramid.sacrifice-coins", 25));
        reviveCost = Math.max(1, c.getInt("pyramid.revive-cost", 1));
        soloAutoRevive = Math.max(0, c.getInt("pyramid.solo-auto-revive-seconds", 20));
        perCoin = Math.max(0, c.getDouble("pyramid.points-per-coin", 1.0));
        instancesMax = Math.max(1, c.getInt("pyramid.instances.max", 12));
        waveSeconds = Math.max(2, c.getInt("pyramid.mob-wave-seconds", 10));
        mobLifeSeconds = Math.max(5, c.getInt("pyramid.mob-life-seconds", 45));
        maxMobs = Math.max(0, c.getInt("pyramid.max-mobs", 16));
        ptHourglass = vec(c.getList("pyramid.points.hourglass"), new double[]{2160.0, 49.5, 64.0});
        ptSphinx = vec(c.getList("pyramid.points.sphinx"), new double[]{2168.5, 51.0, 51.5});
        ptExitLabel = vec(c.getList("pyramid.points.exit-label"), new double[]{2160.0, 56.4, 85.3});
        ptTombs = vecs(c.getList("pyramid.points.tomb"), new double[][]{{2147.5, 51.0, 49.5}, {2149.5, 51.0, 49.5}, {2151.5, 51.0, 49.5}, {2153.5, 51.0, 49.5}});
        ptAltars = vecs(c.getList("pyramid.points.sacrifice"), new double[][]{{2165.5, 51.0, 50.5}, {2171.5, 51.0, 50.5}});
        debug = c.getBoolean("pyramid.debug", false);
        splitEvenly = c.getBoolean("coins.split-banked-evenly", true);
        escapeBonus = Math.max(0, c.getDouble("coins.escape-bonus", 0));
        placement = new ArrayList<>(c.getDoubleList("coins.placement"));
    }

    private static double clamp01(double v) { return Math.max(0, Math.min(1, v)); }

    private static double[] vec(List<?> l, double[] def) {
        if (l == null || l.size() != 3) return def;
        double[] out = new double[3];
        for (int i = 0; i < 3; i++) {
            if (!(l.get(i) instanceof Number n)) return def;
            out[i] = n.doubleValue();
        }
        return out;
    }

    private static List<double[]> vecs(List<?> l, double[][] def) {
        List<double[]> out = new ArrayList<>();
        if (l != null) for (Object o : l) if (o instanceof List<?> sub) { double[] v = vec(sub, null); if (v != null) out.add(v); }
        if (out.isEmpty()) for (double[] d : def) out.add(d.clone());
        return out;
    }

    // ================================================================== lifecycle

    @Override
    public void start(McmGameContext ctx) {
        if (running) stop();
        if (!PyramidMap.templateOk(plugin)) {
            ctx.broadcast("§cSands of Time: Pyramid — the map world '" + PyramidMap.WORLD + "' is not installed.");
            ctx.finish("Map world missing");
            return;
        }
        if (map.spots.isEmpty()) {
            ctx.finish("Map data missing");
            return;
        }
        this.ctx = ctx;
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        readConfig();
        if (guard == null) guard = new SpectatorGuard(plugin, this::spectatorZone);
        // anything left from a previous game is unloaded now (no delete: the copy below overwrites the folders)
        worldGen++;
        PyramidWorlds.unload(plugin, liveWorlds, lobbyOrSpawn(), false);
        liveWorlds.clear();
        resetState();
        running = true;
        gen++;
        final int g = gen;

        // ---- teams (sides with at least one online participant) and players
        for (Map.Entry<String, List<Player>> e : ctx.sides().entrySet()) {
            List<Player> online = new ArrayList<>();
            for (Player p : e.getValue()) if (p != null && p.isOnline()) online.add(p);
            if (online.isEmpty()) continue;
            String key = e.getKey();
            ChatColor col = key.startsWith("TEAM:") ? ctx.teamColor(ctx.teamOf(online.get(0).getUniqueId())) : ChatColor.WHITE;
            PyramidTeam t = new PyramidTeam(key, ctx.sideLabel(key), col);
            int reg;
            try { reg = ctx.registeredTeamSize(key); } catch (Throwable ex) { reg = key.startsWith("SOLO:") ? 1 : online.size(); }
            t.solo = reg == 1;
            teams.put(key, t);
            Material teamCarpet = key.startsWith("TEAM:") ? McmFx.carpetOf(col) : Material.WHITE_CARPET;
            List<Material> palette = new ArrayList<>();
            palette.add(teamCarpet);
            for (Material m : MARKER_EXTRA) if (m != teamCarpet) palette.add(m);
            int idx = 0;
            for (Player p : online) {
                Run r = new Run(p.getUniqueId(), p.getName(), t, idx);
                r.marker = palette.get(idx % palette.size());
                idx++;
                t.members.add(p.getUniqueId());
                runs.put(p.getUniqueId(), r);
            }
        }
        if (runs.isEmpty()) {
            running = false;
            ctx.finish("No players");
            return;
        }
        int count = Math.min(teams.size(), instancesMax);
        phase = Phase.PREPARING;
        teamGlow.start();
        holdTotal = holdSec;
        ctx.setTimer(holdTotal, holdTotal, McmGameContext.GAME_STARTING_IN);
        ctx.setSidebarLines(List.of("§ePreparing the pyramids…", "§7" + teams.size() + " team" + (teams.size() == 1 ? "" : "s")
                + " · " + count + " dungeon" + (count == 1 ? "" : "s")));
        ctx.broadcast("§6§lSands of Time: Pyramid §7— every team gets its own pyramid. Preparing " + count + " dungeon"
                + (count == 1 ? "" : "s") + "…");
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::slowTick, 20L, 20L));
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::fastTick, 2L, 2L));
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::spin, 5L, 20L));
        long t0 = System.currentTimeMillis();
        PyramidWorlds.copyAsync(count).whenComplete((v, err) -> {
            if (!plugin.isEnabled()) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (g != gen || !running) return;
                if (err != null) {
                    plugin.getLogger().warning("Sands of Time: copying the pyramid failed: " + err);
                    fail("could not copy the map world");
                    return;
                }
                if (debug) plugin.getLogger().info("Pyramid: copied " + count + " run world(s) in " + (System.currentTimeMillis() - t0) + " ms");
                loadWorlds(g, count);
            });
        });
    }

    private void resetState() {
        runs.clear();
        teams.clear();
        instances.clear();
        byWorld.clear();
        graves.clear();
        prepared = false;
        playSec = 0;
        cardIdx = 0;
    }

    /** Loads one run world per tick (a world load is the long part), then waits for the chunks. */
    private void loadWorlds(int g, int count) {
        final int[] next = {0};
        final List<CompletableFuture<Void>> chunkLoads = new ArrayList<>();
        final BukkitTask[] task = new BukkitTask[1];
        task[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (g != gen || !running) { task[0].cancel(); return; }
            int n = next[0]++;
            long t0 = System.nanoTime();
            World w = PyramidWorlds.load(n);
            if (w == null) { task[0].cancel(); fail("could not load " + PyramidWorlds.name(n)); return; }
            liveWorlds.add(w);
            for (Entity e : w.getEntities()) if (!(e instanceof Player)) e.remove();
            PyramidInstance inst = new PyramidInstance(n, w);
            instances.add(inst);
            byWorld.put(w.getUID(), inst);
            chunkLoads.add(PyramidWorlds.loadChunks(plugin, w));
            if (debug) plugin.getLogger().info(String.format("Pyramid: loaded %s in %.1f ms", w.getName(), (System.nanoTime() - t0) / 1e6));
            if (next[0] >= count) {
                task[0].cancel();
                CompletableFuture.allOf(chunkLoads.toArray(new CompletableFuture[0])).whenComplete((v, err) -> {
                    if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, () -> populate(g));
                });
                // safety: never wait more than 30 s for chunks
                tasks.add(Bukkit.getScheduler().runTaskLater(plugin, () -> populate(g), 600L));
            }
        }, 1L, 1L);
        tasks.add(task[0]);
    }

    /** Assigns teams to instances and spawns each instance's pickups and props, one instance per tick. */
    private void populate(int g) {
        if (g != gen || !running || phase != Phase.PREPARING || prepared) return;
        prepared = true;
        int i = 0;
        for (PyramidTeam t : teams.values()) {
            PyramidInstance inst = instances.get(i % instances.size());
            t.inst = inst;
            inst.teams.add(t);
            t.ticksLeft = startSec * 20;
            i++;
        }
        final int[] next = {0};
        final BukkitTask[] task = new BukkitTask[1];
        task[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (g != gen || !running) { task[0].cancel(); return; }
            if (next[0] < instances.size()) {
                long t0 = System.nanoTime();
                PyramidInstance inst = instances.get(next[0]++);
                for (Entity e : inst.world.getEntities()) if (!(e instanceof Player)) e.remove();
                spawnPickups(inst);
                HubProps.spawn(inst, pointTag, ptHourglass, ptSphinx, ptTombs, ptAltars, ptExitLabel, sphinxFee, sacrificeCost);
                inst.gauge = new HourglassGauge(inst.world, new Location(inst.world, ptHourglass[0], ptHourglass[1], ptHourglass[2]));
                inst.gauge.update(startSec, false);
                if (debug) plugin.getLogger().info(String.format("Pyramid: populated %s (%d pickups) in %.1f ms",
                        inst.world.getName(), inst.pickups.size(), (System.nanoTime() - t0) / 1e6));
                return;
            }
            task[0].cancel();
            enterHold();
        }, 1L, 1L);
        tasks.add(task[0]);
    }

    private void fail(String why) {
        if (ctx != null) ctx.broadcast("§cSands of Time: Pyramid — " + why + ".");
        McmGameContext c = ctx;
        cleanup();
        unloadNow(true);
        if (c != null) c.finish("Map world missing");
    }

    @Override
    public void stop() {
        if (!running) { unloadNow(plugin.isEnabled()); return; }
        cleanup();
        unloadNow(plugin.isEnabled());
    }

    private void unloadNow(boolean delete) {
        worldGen++;
        PyramidWorlds.unload(plugin, liveWorlds, lobbyOrSpawn(), delete);
        liveWorlds.clear();
    }

    /** Unload + delete the run worlds 5 s after ctx.finish (everyone is back in the lobby by then). */
    private void scheduleUnload() {
        final int wg = worldGen;
        final List<World> list = new ArrayList<>(liveWorlds);
        if (!plugin.isEnabled()) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (wg != worldGen) return;
            PyramidWorlds.unload(plugin, list, lobbyOrSpawn(), true);
            liveWorlds.removeAll(list);
        }, 100L);
    }

    private Location lobbyOrSpawn() {
        try {
            if (ctx != null && ctx.lobby() != null) return ctx.lobby();
        } catch (Throwable ignored) {
            // stale context
        }
        for (World w : Bukkit.getWorlds()) if (!PyramidWorlds.isRunWorld(w)) return w.getSpawnLocation();
        return null;
    }

    private void cleanup() {
        running = false;
        gen++;
        phase = null;
        for (BukkitTask t : tasks) t.cancel();
        tasks.clear();
        teamGlow.stop();
        for (Grave gr : graves) for (Entity e : gr.shown) if (e.isValid()) e.remove();
        graves.clear();
        for (PyramidInstance inst : instances) {
            for (Pickup pk : inst.pickups) for (Entity e : pk.shown) if (e.isValid()) e.remove();
            for (Entity e : inst.decor) if (e.isValid()) e.remove();
            for (Entity e : inst.points) if (e.isValid()) e.remove();
            if (inst.gauge != null) inst.gauge.remove();
            for (UUID id : inst.mobs.keySet()) { Entity e = Bukkit.getEntity(id); if (e != null) e.remove(); }
            inst.mobs.clear();
            for (Player p : new ArrayList<>(inst.world.getPlayers())) { unfreeze(p); reset(p, GameMode.SURVIVAL); }
        }
        for (Run r : runs.values()) { Player p = Bukkit.getPlayer(r.id); if (p != null) unfreeze(p); }
        if (ctx != null) {
            try { ctx.setSidebarFooter(null); } catch (Throwable ignored) { /* core < 3.8 */ }
        }
        resetState();
    }

    private void endGame(String reason) {
        if (phase == Phase.ENDING || !running) return;
        phase = Phase.ENDING;
        for (PyramidInstance inst : instances) removeMobs(inst);
        List<PyramidTeam> order = new ArrayList<>(teams.values());
        order.sort(Comparator.comparingDouble((PyramidTeam t) -> -t.banked));
        ctx.broadcast("§6§lSands of Time: Pyramid §7— " + reason);
        int shown = 0;
        for (PyramidTeam t : order) {
            int esc = 0, trapped = 0;
            for (UUID id : t.members) {
                Run r = runs.get(id);
                if (r == null) continue;
                if (r.status == Status.ESCAPED || (r.status == Status.OFFLINE && r.beforeOffline == Status.ESCAPED)) esc++;
                if (r.status == Status.TRAPPED) trapped++;
            }
            if (shown++ < 10) {
                ctx.broadcast("§e#" + shown + " " + t.color + ChatColor.stripColor(t.label) + " §7— §6" + Math.round(t.banked)
                        + " banked §8(escaped " + esc + "/" + t.members.size() + ", trapped " + trapped + ")");
            }
        }
        payout(order);
        endReason = reason;
        ctx.setTimer(5, 5, McmGameContext.BACK_TO_HUB_IN);
        hud();
        final int g = gen;
        tasks.add(Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (g != gen || !running) return;
            finishNow();
        }, FastTest.ticks(100L)));
    }

    private void finishNow() {
        McmGameContext c = ctx;
        cleanup();
        if (c != null) c.finish(endReason);
        scheduleUnload();
    }

    /** Phase 5: pay each team's banked pool once (MCC 8+: split evenly; the core applies /4 and the short-team bonus). */
    private void payout(List<PyramidTeam> order) {
        if (perCoin <= 0) return;
        for (int n = 0; n < order.size(); n++) {
            PyramidTeam t = order.get(n);
            double pool = t.banked * perCoin;
            if (pool > 0) {
                if (splitEvenly) {
                    if (t.isSoloSide()) {
                        UUID id = t.members.isEmpty() ? null : t.members.get(0);
                        if (id != null) ctx.addCoins(id, pool, "Sands of Time: banked " + Math.round(t.banked) + " coins");
                    } else {
                        ctx.addTeamCoins(t.sideKey, pool, "Sands of Time: banked team coins (split evenly)");
                    }
                } else {
                    for (UUID id : t.members) {
                        Run r = runs.get(id);
                        if (r != null && r.bankedOwn > 0) ctx.addCoins(id, r.bankedOwn * perCoin, "Sands of Time: coins you banked");
                    }
                }
            }
            if (escapeBonus > 0) {
                for (UUID id : t.members) {
                    Run r = runs.get(id);
                    boolean esc = r != null && (r.status == Status.ESCAPED || (r.status == Status.OFFLINE && r.beforeOffline == Status.ESCAPED));
                    if (esc) ctx.addCoins(id, escapeBonus, "Sands of Time: escaped");
                }
            }
            if (n < placement.size() && placement.get(n) > 0 && t.banked > 0) {
                double p = placement.get(n);
                if (t.isSoloSide()) { if (!t.members.isEmpty()) ctx.addCoins(t.members.get(0), p, "Sands of Time: #" + (n + 1)); }
                else ctx.addTeamCoins(t.sideKey, p, "Sands of Time: #" + (n + 1) + " by banked coins");
            }
        }
    }

    @Override
    public boolean skipWait() {
        if (!running || ctx == null) return false;
        if (phase == Phase.HOLD) { holdLeft = 0; slowTick(); return true; }
        if (phase == Phase.ENDING) { finishNow(); return true; }
        return false;
    }

    @Override public boolean skipRound() { return false; }

    // ================================================================== joins / quits

    @Override
    public boolean onLateJoin(Player player, McmGameContext context) {
        if (!running) return false;
        Run r = runs.get(player.getUniqueId());
        if (r == null && context != null && context.participants().contains(player)) {
            // owner 2026-12-15: a team member who was not online at the start (the core made him a participant) joins
            // his team's run: into its pyramid now if the team is still inside, otherwise he is not taken in (false:
            // he spectates without cancelling his team's boost). A team that was not in the game cannot take him.
            PyramidTeam t = teams.get(McmFx.sideKeyOf(context, player));
            if (t == null || t.state != PyramidTeam.State.INSIDE || phase == Phase.ENDING) return false;
            r = new Run(player.getUniqueId(), player.getName(), t, t.members.size());
            runs.put(r.id, r);
            joinTeam(r, player, t);
            plugin.getLogger().info("Sands of Time late join: " + player.getName() + " joins " + t.sideKey + " (" + phase + ")");
            return true;
        }
        if (r == null) {
            if (instances.isEmpty() || phase == Phase.PREPARING) return false;
            SpectatorGuard.makeSpectator(player, home(instances.get(0)));
            player.sendMessage("§6Sands of Time: Pyramid §7is in progress — you are spectating.");
            return true;
        }
        PyramidInstance inst = r.team.inst;
        if (r.status == Status.OFFLINE && r.team.state == PyramidTeam.State.INSIDE && phase != Phase.ENDING) {
            if (inst == null || phase == Phase.PREPARING) {
                r.status = r.beforeOffline == null ? Status.ACTIVE : r.beforeOffline;
                r.beforeOffline = null;
                return true;   // stays in the lobby; the hold teleports everyone online
            }
            restore(r, player);
            return true;
        }
        if (inst == null) return false;
        SpectatorGuard.makeSpectator(player, home(inst));
        player.sendMessage("§6Sands of Time: Pyramid §7— " + (r.status == Status.TRAPPED ? "§cyour team was locked in" : "you are out")
                + "§7; you are spectating.");
        return true;
    }

    /**
     * owner 2026-12-15: puts run {@code r} on team {@code t} (members, marker colour) and into the game at once: before
     * the hold he waits (the hold teleports everyone), during the hold he goes to the team's lobby, once the run is on
     * he enters the team's pyramid at the start with a fresh kit.
     */
    private void joinTeam(Run r, Player p, PyramidTeam t) {
        r.team = t;
        if (!t.members.contains(r.id)) t.members.add(r.id);
        r.marker = t.sideKey.startsWith("TEAM:") ? McmFx.carpetOf(t.color) : Material.WHITE_CARPET;
        if (r.marker == null) r.marker = Material.WHITE_CARPET;
        r.status = Status.ACTIVE;
        r.beforeOffline = null;
        r.entered = false;
        r.carried = 0;
        r.tombSlot = -1;
        if (phase == Phase.PREPARING || t.inst == null) {
            p.sendMessage("§6Sands of Time: Pyramid §7— §aYou're in! §7You run with " + t.label + "§7.");
        } else if (phase == Phase.HOLD) {
            reset(p, GameMode.ADVENTURE);
            p.teleport(lobby(t.inst));
            p.sendMessage("§6Sands of Time: Pyramid §7— §aYou're in! §7You run with " + t.label + "§7.");
        } else {
            enterDungeon(r, p);
            p.sendMessage("§6Sands of Time: Pyramid §7— §aYou're in! §7You run with " + t.label + "§7.");
            teamMsg(t, "§f" + r.name + " §7joined the run.", r.id);
        }
        hud();
    }

    /**
     * owner 2026-12-15: an admin moved a player to another team mid-game; the move counts at once. What he carries
     * (unbanked coins, sand, keys) stays with his old team as a loot pile where he stood (like a death, but all of it);
     * his own banked coins and escape bonus are paid to the old team now (split-evenly off). If the new team is still
     * inside its pyramid he enters it at the start with a fresh kit; otherwise (team not in the game, done or locked
     * in) he spectates. The old team is checked for "everyone has left the pyramid".
     */
    @Override
    public boolean onTeamChange(Player p, String oldSideKey, String newSideKey, McmGameContext c) {
        if (!running) return true;
        Run r = runs.get(p.getUniqueId());
        if (r == null) return true;                       // not in this game: the core's late join takes him in
        PyramidTeam old = r.team, nu = teams.get(newSideKey);
        if (nu == old) return true;
        try {
            boolean live = phase == Phase.GRACE || phase == Phase.PLAYING;
            if (live && r.status == Status.ACTIVE && r.entered && old.inst != null) {
                List<ItemStack> loot = takeLoot(p);
                if (r.carried > 0 || !loot.isEmpty()) {
                    Location at = r.lastSafe != null && r.lastSafe.getWorld() != null && r.lastSafe.getWorld().equals(old.inst.world) ? r.lastSafe : p.getLocation();
                    spawnGrave(old, r.name, at.clone(), r.carried, loot);
                    teamMsg(old, "§e" + r.name + " §7moved to another team — their loot lies where they stood.", r.id);
                }
            }
            if (r.status == Status.ENTOMBED) { freeTomb(r); unfreeze(p); }
            r.carried = 0;
            if (perCoin > 0 && !splitEvenly && r.bankedOwn > 0) {
                ctx.addCoins(r.id, r.bankedOwn * perCoin, "Sands of Time: coins you banked");
                r.bankedOwn = 0;
            }
            if (escapeBonus > 0 && r.status == Status.ESCAPED) ctx.addCoins(r.id, escapeBonus, "Sands of Time: escaped");
            old.members.remove(r.id);
            if (nu == null || nu.state != PyramidTeam.State.INSIDE || phase == Phase.ENDING) {
                runs.remove(r.id);
                PyramidInstance at = nu != null && nu.inst != null ? nu.inst : old.inst != null ? old.inst : instances.isEmpty() ? null : instances.get(0);
                if (at != null) SpectatorGuard.makeSpectator(p, home(at));
                p.sendMessage("§6Sands of Time: Pyramid §7— your new team is not in a pyramid any more; you are spectating.");
            } else {
                joinTeam(r, p, nu);
            }
            if (live) checkTeamDone(old);
            hud();
            plugin.getLogger().info("Sands of Time team change: " + p.getName() + " " + oldSideKey + " -> " + newSideKey);
        } catch (Throwable t) {
            plugin.getLogger().warning("Sands of Time: team change of " + p.getName() + " failed: " + t);
        }
        return true;
    }

    /** MCC 18+: a reconnecting player is back where they were, with their gear, loot, coins and health. */
    private void restore(Run r, Player p) {
        PyramidInstance inst = r.team.inst;
        Status back = r.beforeOffline == null ? Status.ACTIVE : r.beforeOffline;
        r.beforeOffline = null;
        reset(p, GameMode.ADVENTURE);
        if (phase == Phase.HOLD) {
            r.status = Status.ACTIVE;
            p.teleport(lobby(inst));
            return;
        }
        if (!r.entered) {
            r.status = Status.ACTIVE;
            enterDungeon(r, p);
            teamMsg(r.team, "§f" + r.name + " §7joined the run.");
            return;
        }
        PlayerInventory inv = p.getInventory();
        if (r.savedInv != null) inv.setContents(r.savedInv);
        if (r.savedArmor != null) inv.setArmorContents(r.savedArmor);
        inv.setItemInOffHand(r.savedOff);
        r.savedInv = null; r.savedArmor = null; r.savedOff = null;
        r.status = back;
        if (back == Status.ENTOMBED) {
            placeInTomb(p, r);
        } else {
            Location to = r.savedLoc != null && r.savedLoc.getWorld() != null && r.savedLoc.getWorld().equals(inst.world) ? r.savedLoc : start(inst);
            p.teleport(to);
            AttributeInstance a = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
            double max = a == null ? 20.0 : a.getValue();
            p.setHealth(Math.max(1.0, Math.min(max, r.savedHealth <= 0 ? max : r.savedHealth)));
        }
        p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 100, 4, false, false));
        rehide(r, p);
        teamMsg(r.team, "§f" + r.name + " §7reconnected.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (!running || phase == Phase.ENDING) return;
        Player p = e.getPlayer();
        Run r = runs.get(p.getUniqueId());
        if (r == null || r.status == Status.OFFLINE || !r.inside()) return;
        r.beforeOffline = r.status;
        r.status = Status.OFFLINE;
        PlayerInventory inv = p.getInventory();
        r.savedInv = cloneAll(inv.getContents());
        r.savedArmor = cloneAll(inv.getArmorContents());
        ItemStack off = inv.getItemInOffHand();
        r.savedOff = off == null ? null : off.clone();
        r.savedHealth = p.getHealth();
        r.savedLoc = p.getLocation().clone();
        unfreeze(p);
        inv.clear();
        teamMsg(r.team, "§f" + r.name + " §7disconnected.");
    }

    private static ItemStack[] cloneAll(ItemStack[] in) {
        ItemStack[] out = new ItemStack[in.length];
        for (int i = 0; i < in.length; i++) out[i] = in[i] == null ? null : in[i].clone();
        return out;
    }

    // ================================================================== locations / zones

    private static Location home(PyramidInstance inst) { return new Location(inst.world, START_X, START_Y + 2, START_Z - 2, 180f, 10f); }

    private static Location start(PyramidInstance inst) { return new Location(inst.world, START_X, START_Y, START_Z, 180f, 0f); }

    private static Location lobby(PyramidInstance inst) { return new Location(inst.world, LOBBY_X, LOBBY_Y, LOBBY_Z, 0f, 0f); }

    private PyramidInstance instanceOf(World w) { return w == null ? null : byWorld.get(w.getUID()); }

    private boolean inWorld(World w) { return running && instanceOf(w) != null; }

    private SpectatorGuard.Zone spectatorZone(Player p) {
        if (!running) return null;
        PyramidInstance inst = instanceOf(p.getWorld());
        return inst == null ? null : new SpectatorGuard.Zone(inst.world, ARENA, home(inst));
    }

    // ================================================================== pickups

    private void spawnPickups(PyramidInstance inst) {
        World world = inst.world;
        int i = 0;
        for (PyramidMap.Spot s : map.spots) {
            if (s.type().equals("hourglass")) continue;   // the gauge replaces the old label
            Location at = new Location(world, s.x(), s.y(), s.z());
            Pickup pk = new Pickup(i++, s, at);
            switch (s.type()) {
                case "coin" -> {
                    int v = Math.max(0, Math.min(3, s.variant()));
                    Material m = v == 1 ? Material.GOLD_NUGGET : v == 2 ? Material.GOLD_INGOT : Material.GOLD_BLOCK;
                    float sc = v == 1 ? 0.7f : v == 2 ? 0.8f : 0.45f;
                    pk.spin.add(item(world, at.clone().add(0, 0.45, 0), new ItemStack(m), sc, null));
                }
                case "sand" -> pk.spin.add(item(world, at.clone().add(0, 0.45, 0), new ItemStack(Material.SAND), 0.45f, null));
                case "armor" -> {
                    int v = Math.max(0, Math.min(2, s.variant()));
                    Material m = v == 0 ? Material.IRON_CHESTPLATE : v == 1 ? Material.IRON_LEGGINGS : Material.IRON_BOOTS;
                    pk.spin.add(item(world, at.clone().add(0, 0.9, 0), new ItemStack(m), 0.8f, Color.fromRGB(0xD8D8D8)));
                    inst.decor.add(pedestal(world, at));
                }
                case "key" -> {
                    int v = Math.max(0, Math.min(3, s.variant()));
                    pk.spin.add(item(world, at.clone().add(0, 1.0, 0), keyItem(v, -1), 0.75f, KEY_GLOW[v]));
                    inst.decor.add(pedestal(world, at));
                }
                case "chest" -> {
                    int v = Math.max(0, Math.min(3, s.variant()));
                    Chest cd = (Chest) Material.CHEST.createBlockData();
                    cd.setFacing(BlockFace.SOUTH);
                    BlockDisplay bd = world.spawn(at.clone(), BlockDisplay.class, d -> {
                        d.setBlock(cd);
                        d.setRotation(s.yaw(), 0f);
                        d.setTransformation(new Transformation(new Vector3f(-0.45f, 0f, -0.45f), new AxisAngle4f(),
                                new Vector3f(0.9f, 0.9f, 0.9f), new AxisAngle4f()));
                        d.setGlowing(true);
                        d.setGlowColorOverride(KEY_GLOW[v]);
                        d.setPersistent(false);
                    });
                    pk.shown.add(bd);
                    TextDisplay label = world.spawn(at.clone().add(0, 1.35, 0), TextDisplay.class, d -> {
                        d.text(Items.legacy("§7Treasure §8— needs " + KEY_NAMES[v] + "\n§6+" + chestValues[v] + " coins"));
                        d.setBillboard(Display.Billboard.CENTER);
                        d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.6f, 0.6f, 0.6f), new AxisAngle4f()));
                        d.setPersistent(false);
                    });
                    pk.shown.add(label);
                }
                default -> { i--; continue; }
            }
            pk.shown.addAll(pk.spin);
            inst.pickups.add(pk);
        }
    }

    private static ItemDisplay item(World world, Location at, ItemStack st, float scale, Color glow) {
        return world.spawn(at, ItemDisplay.class, d -> {
            d.setItemStack(st);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale, scale, scale), new AxisAngle4f()));
            d.setBillboard(Display.Billboard.FIXED);
            if (glow != null) { d.setGlowing(true); d.setGlowColorOverride(glow); }
            d.setPersistent(false);
        });
    }

    private static BlockDisplay pedestal(World world, Location at) {
        return world.spawn(at.clone(), BlockDisplay.class, d -> {
            d.setBlock(Material.CHISELED_SANDSTONE.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(-0.25f, 0f, -0.25f), new AxisAngle4f(),
                    new Vector3f(0.5f, 0.55f, 0.5f), new AxisAngle4f()));
            d.setPersistent(false);
        });
    }

    /** Marks a pickup taken (or back) for a team: invisible for everyone in its own copy, per member in a shared one. */
    private void setTaken(PyramidTeam t, Pickup pk, boolean taken) {
        if (taken) t.got.add(pk.idx); else t.got.remove(pk.idx);
        PyramidInstance inst = t.inst;
        if (inst == null) return;
        if (!inst.shared()) {
            for (Entity e : pk.shown) if (e.isValid()) e.setVisibleByDefault(!taken);
            return;
        }
        for (UUID id : t.members) {
            Player m = Bukkit.getPlayer(id);
            if (m == null) continue;
            for (Entity e : pk.shown) {
                if (!e.isValid()) continue;
                if (taken) m.hideEntity(plugin, e); else m.showEntity(plugin, e);
            }
        }
    }

    /** Shared instance only: hides again what the player's team took (hidden entities reset on relog). */
    private void rehide(Run r, Player p) {
        PyramidInstance inst = r.team.inst;
        if (inst == null || !inst.shared()) return;
        for (Pickup pk : inst.pickups) {
            if (!r.team.got.contains(pk.idx)) continue;
            for (Entity e : pk.shown) if (e.isValid()) p.hideEntity(plugin, e);
        }
        for (int n : r.team.sacrificed) if (n < inst.altarSand.size()) p.hideEntity(plugin, inst.altarSand.get(n));
    }

    private Pickup pickup(PyramidInstance inst, int idx) {
        for (Pickup pk : inst.pickups) if (pk.idx == idx) return pk;
        return null;
    }

    /** A key goes back to its podium for its team (escaped with it, or it was destroyed in lava/void). */
    private void returnKey(PyramidTeam t, int idx) {
        if (idx < 0 || t.inst == null) return;
        Pickup pk = pickup(t.inst, idx);
        if (pk != null) setTaken(t, pk, false);
    }

    /** Collectibles turn a quarter turn per second, only near an active player of that copy (tick cost with 10 copies). */
    private void spin() {
        if (!running || instances.isEmpty()) return;
        spinAngle += (float) (Math.PI / 2);
        org.joml.Quaternionf rot = new org.joml.Quaternionf(new AxisAngle4f(spinAngle, 0, 1, 0));
        for (PyramidInstance inst : instances) {
            List<Location> near = new ArrayList<>();
            for (Player p : inst.world.getPlayers()) {
                Run r = runs.get(p.getUniqueId());
                if (r != null && r.status == Status.ACTIVE) near.add(p.getLocation());
            }
            if (near.isEmpty()) continue;
            for (Pickup pk : inst.pickups) {
                boolean allTook = true;
                for (PyramidTeam t : inst.teams) if (!t.got.contains(pk.idx)) { allTook = false; break; }
                if (allTook || !close(near, pk.at, 32)) continue;
                for (Display d : pk.spin) turn(d, rot);
            }
            for (Grave gr : graves) if (gr.icon != null && gr.team.inst == inst && close(near, gr.at, 32)) turn(gr.icon, rot);
        }
    }

    private static boolean close(List<Location> near, Location at, double r) {
        for (Location l : near) {
            double dx = l.getX() - at.getX(), dz = l.getZ() - at.getZ(), dy = l.getY() - at.getY();
            if (dx * dx + dy * dy + dz * dz <= r * r) return true;
        }
        return false;
    }

    private static void turn(Display d, org.joml.Quaternionf rot) {
        if (!d.isValid()) return;
        Transformation t = d.getTransformation();
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(20);
        d.setTransformation(new Transformation(t.getTranslation(), rot, t.getScale(), t.getRightRotation()));
    }

    ItemStack keyItem(int tier, int pickupIdx) {
        ItemStack st = new ItemStack(Material.TRIAL_KEY);
        ItemMeta m = st.getItemMeta();
        m.displayName(Items.legacy(KEY_NAMES[tier]));
        m.lore(List.of(Items.legacy("§7Opens a treasure chest that needs a " + KEY_NAMES[tier]),
                Items.legacy("§7Any teammate can carry it.")));
        m.setCustomModelData(15001 + tier);   // optional resource-pack model (key_iron/gold/diamond/netherite)
        m.getPersistentDataContainer().set(keyTag, PersistentDataType.INTEGER, tier);
        m.getPersistentDataContainer().set(keyIdxTag, PersistentDataType.INTEGER, pickupIdx);
        m.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        st.setItemMeta(m);
        return st;
    }

    private Integer keyTier(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(keyTag, PersistentDataType.INTEGER);
    }

    private int keyIdx(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return -1;
        Integer i = it.getItemMeta().getPersistentDataContainer().get(keyIdxTag, PersistentDataType.INTEGER);
        return i == null ? -1 : i;
    }

    private boolean takeKey(Player p, int tier) {
        PlayerInventory inv = p.getInventory();
        for (int s = 0; s < inv.getSize(); s++) {
            ItemStack it = inv.getItem(s);
            Integer t = keyTier(it);
            if (t != null && t == tier) {
                it.setAmount(it.getAmount() - 1);
                inv.setItem(s, it.getAmount() <= 0 ? null : it);
                return true;
            }
        }
        return false;
    }

    private boolean hasKey(Player p, int tier) {
        for (ItemStack it : p.getInventory().getContents()) {
            Integer t = keyTier(it);
            if (t != null && t == tier) return true;
        }
        return false;
    }

    private static int countSand(Player p) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (Items.SAND.equals(Items.kind(it))) n += it.getAmount();
        return n;
    }

    /** Removes up to {@code n} Sand of Time from the inventory (main hand first); returns how many were taken. */
    private static int takeSand(Player p, int n) {
        PlayerInventory inv = p.getInventory();
        int left = n;
        int held = inv.getHeldItemSlot();
        List<Integer> order = new ArrayList<>();
        order.add(held);
        for (int s = 0; s < inv.getSize(); s++) if (s != held) order.add(s);
        for (int s : order) {
            if (left <= 0) break;
            ItemStack it = inv.getItem(s);
            if (!Items.SAND.equals(Items.kind(it))) continue;
            int use = Math.min(left, it.getAmount());
            it.setAmount(it.getAmount() - use);
            inv.setItem(s, it.getAmount() <= 0 ? null : it);
            left -= use;
        }
        return n - left;
    }

    /** Takes every Sand of Time and key out of the inventory (death: they go into the grave). */
    private List<ItemStack> takeLoot(Player p) {
        List<ItemStack> out = new ArrayList<>();
        PlayerInventory inv = p.getInventory();
        for (int s = 0; s < inv.getSize(); s++) {
            ItemStack it = inv.getItem(s);
            if (it == null) continue;
            if (Items.SAND.equals(Items.kind(it)) || keyTier(it) != null) {
                out.add(it.clone());
                inv.setItem(s, null);
            }
        }
        return out;
    }

    // ================================================================== ticking

    private void slowTick() {
        if (!running || phase == null) return;
        switch (phase) {
            case PREPARING -> { }
            case HOLD -> holdTick();
            case GRACE, PLAYING -> playTick();
            case ENDING -> { }
        }
    }

    private void enterHold() {
        phase = Phase.HOLD;
        holdTotal = FastTest.secs(holdSec);
        holdLeft = holdTotal;
        cardIdx = 0;
        for (Run r : runs.values()) {
            Player p = Bukkit.getPlayer(r.id);
            if (p == null || !p.isOnline() || r.status == Status.OFFLINE) continue;
            reset(p, GameMode.ADVENTURE);
            p.teleport(lobby(r.team.inst).add(rnd.nextDouble() * 4 - 2, 0, rnd.nextDouble() * 4 - 2));
        }
        // staff / spectators (the core put them in spectator mode): watch instance 0
        PyramidInstance first = instances.get(0);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (runs.containsKey(p.getUniqueId()) || p.getGameMode() != GameMode.SPECTATOR) continue;
            if (ctx.participants().contains(p)) continue;
            SpectatorGuard.makeSpectator(p, home(first));
        }
        ctx.broadcast("§6§lSands of Time: Pyramid §7— your team has its own pyramid and one sand timer. Bank coins at the "
                + "§6Sphinx §7(" + Math.round(sphinxFee * 100) + "% fee) or walk out the §5exit§7 before the sand runs out.");
        slowTick();
    }

    private void holdTick() {
        if (holdLeft <= 0) { go(); return; }
        int elapsed = holdTotal - holdLeft;
        if (elapsed % 6 == 0 && cardIdx < CARDS.length && holdLeft > 3) showCard(cardIdx++);
        if (holdLeft <= 3) {
            McmFx.countdownTitle(online(), "Starting in", holdLeft);
            for (Player p : online()) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f);
        }
        ctx.setTimer(holdLeft, holdTotal, McmGameContext.GAME_STARTING_IN);
        holdLeft--;
        hud();
    }

    /** One MCC start card as a bordered chat panel (green rules, white heading, grey body, red italic warning). */
    private void showCard(int i) {
        String[] c = CARDS[i];
        String rule = "§a§m                                                                    ";
        List<String> lines = new ArrayList<>();
        lines.add(rule);
        lines.add("§f§l" + c[0]);
        for (int k = 1; k < c.length - 1; k++) lines.add("§7" + c[k]);
        String tail = c[c.length - 1];
        if (!tail.isEmpty()) lines.add("§c§o" + tail);
        lines.add(rule);
        for (Player p : online()) {
            for (String l : lines) p.sendMessage(l);
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.6f, 1.2f);
        }
    }

    private void go() {
        phase = graceSec > 0 ? Phase.GRACE : Phase.PLAYING;
        playSec = 0;
        graceLeft = graceSec;
        for (PyramidTeam t : teams.values()) {
            t.ticksLeft = startSec * 20;
            t.draining = false;
        }
        for (Run r : runs.values()) {
            if (r.status == Status.OFFLINE) continue;
            Player p = Bukkit.getPlayer(r.id);
            if (p == null || !p.isOnline()) continue;
            enterDungeon(r, p);
        }
        updateGauges();
        if (graceSec > 0) ctx.setTimer(graceSec, graceSec, "SAND TIMER STARTS");
        else startDrain();
        hud();
    }

    private void enterDungeon(Run r, Player p) {
        PyramidInstance inst = r.team.inst;
        reset(p, GameMode.ADVENTURE);
        giveKit(p, r);
        Location s = start(inst).add(rnd.nextDouble() * 6 - 3, 0, rnd.nextDouble() * 2 - 1);
        p.teleport(s);
        r.entered = true;
        r.lastSafe = s.clone();
        r.exitReadyAt = playSec + exitGrace;
        rehide(r, p);
        p.clearTitle();
        McmFx.title(p, Title.title(Items.legacy("§6§lGO!"), Items.legacy(phase == Phase.GRACE
                        ? "§7The sand timer starts in §e" + fmt(graceLeft) : "§7The sand is running!"),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(1500), Duration.ofMillis(400))));
        p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.5f, 1.6f);
    }

    private void startDrain() {
        phase = Phase.PLAYING;
        for (PyramidTeam t : teams.values()) if (t.state == PyramidTeam.State.INSIDE) t.draining = true;
        try { ctx.setTimerLabel("", false); } catch (Throwable ignored) { /* core < 3.7 */ }
        List<Player> in = new ArrayList<>();
        for (Run r : runs.values()) { Player p = Bukkit.getPlayer(r.id); if (p != null && r.inside()) in.add(p); }
        for (int k = 0; k < 3; k++) {
            final int kk = k;
            tasks.add(Bukkit.getScheduler().runTaskLater(plugin, () -> {
                for (Player p : in) if (p.isOnline()) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASEDRUM, 1.2f, kk == 2 ? 1.0f : 0.8f);
            }, k * 5L));
        }
        ctx.banner(in, McmGameContext.BANNER_CLOCK, "SAND TIMER\nSTARTED!");   // owner 2026-12-16: MCC event banner (was an action bar)
    }

    private void playTick() {
        playSec++;
        if (phase == Phase.GRACE) {
            graceLeft--;
            if (graceLeft <= 0) startDrain();
            else ctx.setTimer(graceLeft, graceSec, "SAND TIMER STARTS");
        }
        for (PyramidTeam t : teams.values()) {
            if (t.state != PyramidTeam.State.INSIDE || !t.draining) continue;
            t.ticksLeft = Math.max(0, t.ticksLeft - 20);
            tickSound(t);
            if (t.ticksLeft <= 0) lockIn(t);
        }
        updateGauges();
        int left = hardCap - playSec;
        if (left <= 60 && left > 0) {
            ctx.setTimer(left, 60, "PYRAMID SEALS IN");
            if (left == 60 || left == 30) {
                ctx.broadcast("§6Sands of Time: Pyramid §7— every pyramid seals in §c" + left + "s§7!");
                ctx.banner(ctx.participants(), McmGameContext.BANNER_DOOR, "PYRAMIDS SEAL\nIN " + left + "S!");   // owner 2026-12-16
            }
        }
        if (left <= 0) {
            for (PyramidTeam t : teams.values()) if (t.state == PyramidTeam.State.INSIDE) lockIn(t);
            endGame("The pyramids have sealed shut!");
            return;
        }
        if (playSec % waveSeconds == 0) for (PyramidInstance inst : instances) mobWave(inst);
        for (PyramidInstance inst : instances) ageMobs(inst);
        long now = System.currentTimeMillis();
        for (Run r : runs.values()) {
            Player p = Bukkit.getPlayer(r.id);
            if (p == null) continue;
            if (r.status == Status.ENTOMBED && r.team.solo && soloAutoRevive > 0 && playSec - r.entombedAtSec >= soloAutoRevive) {
                revive(r, p, "the sands");
                continue;
            }
            if (r.status == Status.ACTIVE && now - r.lastDamageMs > 5000) {
                AttributeInstance a = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
                if (a != null && p.getHealth() < a.getValue() && !p.hasPotionEffect(PotionEffectType.REGENERATION))
                    p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 50, 0, true, false));
            }
        }
        hud();
        boolean anyInside = false;
        for (PyramidTeam t : teams.values()) if (t.state == PyramidTeam.State.INSIDE) { anyInside = true; break; }
        if (!anyInside) endGame("Every team is out of the pyramid.");
    }

    private void updateGauges() {
        for (PyramidInstance inst : instances) {
            PyramidTeam o = inst.owner();
            if (inst.gauge != null && o != null) inst.gauge.update(o.seconds(), o.state == PyramidTeam.State.LOCKED);
        }
    }

    /** Port of the classic tickSound: a drum every 10 s, deeper at 30 and 20, every second under 10; only to the team inside. */
    private void tickSound(PyramidTeam t) {
        int s = t.seconds();
        if (s <= 0) return;
        if (!(s % 10 == 0 || s <= 10)) return;
        float pitch = s <= 10 ? 1.4f : (s == 30 || s == 20 ? 0.5f : 0.8f);
        for (UUID id : t.members) {
            Run r = runs.get(id);
            Player p = Bukkit.getPlayer(id);
            if (r == null || p == null || !r.inside() || r.status == Status.OFFLINE) continue;
            if ((s == 30 || s == 20 || s == 10) && McmFx.packSound(p, "mcc.sot.timer_" + s, 1f, 1f)) { /* MCC timer cue */ }
            else {
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASEDRUM, 1.2f, pitch);
                if (s <= 10) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 0.8f);
            }
            if (s == 30 || s == 10) McmFx.actionBar(p, Items.legacy("§e⌛ The sand is running low!"));
        }
    }

    private void fastTick() {
        if (!running || (phase != Phase.GRACE && phase != Phase.PLAYING)) return;
        tick2++;
        boolean bar = tick2 % 5 == 0;
        for (Run r : runs.values()) {
            Player p = Bukkit.getPlayer(r.id);
            if (p == null || !p.isOnline()) continue;
            PyramidInstance inst = r.team.inst;
            if (inst == null || !p.getWorld().equals(inst.world)) continue;
            if (r.status == Status.ENTOMBED) {
                Location slot = tombLoc(inst, r.tombSlot);
                if (p.getLocation().distanceSquared(slot) > 0.36) p.teleport(slot);
                if (bar) actionBar(p, r);
                continue;
            }
            if (r.status != Status.ACTIVE) { if (bar) actionBar(p, r); continue; }
            Location l = p.getLocation();
            if (l.getY() < MIN_Y) { entomb(r, p, EntityDamageEvent.DamageCause.VOID); continue; }
            if (p.isOnGround() && l.getBlock().getType() != Material.LAVA && p.getFireTicks() <= 0) r.lastSafe = l.clone();
            if (EXIT.contains(l.getX(), l.getY(), l.getZ())) {
                if (r.team.state == PyramidTeam.State.LOCKED) {
                    p.setVelocity(new Vector(0, 0.1, -0.6));
                    McmFx.actionBar(p, Items.legacy("§cThe exit is sealed"));
                } else if (playSec >= r.exitReadyAt) {
                    escape(r, p);
                    continue;
                } else {
                    p.setVelocity(new Vector(0, 0.1, -0.6));
                }
            }
            for (Pickup pk : inst.pickups) {
                if (r.team.got.contains(pk.idx)) continue;
                double dx = l.getX() - pk.at.getX(), dz = l.getZ() - pk.at.getZ(), dy = l.getY() - pk.at.getY();
                double reach = pk.spot.type().equals("chest") ? 1.6 : 1.1;
                if (dx * dx + dz * dz > reach * reach || dy < -1.4 || dy > 1.3) continue;
                collect(p, r, pk);
            }
            for (Iterator<Grave> it = graves.iterator(); it.hasNext(); ) {
                Grave gr = it.next();
                if (gr.team != r.team) continue;
                double dx = l.getX() - gr.at.getX(), dz = l.getZ() - gr.at.getZ(), dy = l.getY() - gr.at.getY();
                if (dx * dx + dz * dz > 1.69 || dy < -1.5 || dy > 2.0) continue;
                it.remove();
                collectGrave(p, r, gr);
            }
            if (bar) actionBar(p, r);
        }
    }

    private void collect(Player p, Run r, Pickup pk) {
        PyramidMap.Spot s = pk.spot;
        PyramidTeam t = r.team;
        switch (s.type()) {
            case "coin" -> {
                int v = coinValues[Math.max(0, Math.min(3, s.variant()))];
                r.carried += v; r.stacks++;
                sfx(p, "mcc.sot.sparkle_set", Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, v >= 20 ? 1.0f : 1.4f);
                McmFx.actionBar(p, Items.legacy("§6+" + v + " ⛃"));
            }
            case "sand" -> {
                p.getInventory().addItem(Items.sandOfTime(1, sandSec));
                r.sands++;
                if (!McmFx.packSound(p, "mcc.sot.sand_place", 1f, 1f)) {
                    p.playSound(p.getLocation(), Sound.BLOCK_SAND_PLACE, 1f, 1.2f);
                    p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.4f);
                }
                p.spawnParticle(Particle.FALLING_DUST, pk.at.clone().add(0, 0.6, 0), 12, 0.25, 0.25, 0.25, Material.SAND.createBlockData());
                McmFx.actionBar(p, Items.legacy("§e+1 Sand of Time §7— deposit it at the hourglass"));
            }
            case "key" -> {
                int v = Math.max(0, Math.min(3, s.variant()));
                p.getInventory().addItem(keyItem(v, pk.idx));
                sfx(p, "mcc.sot.key_gold", Sound.ENTITY_PLAYER_LEVELUP, 1f, v == 3 ? 0.8f : 1.5f);
                McmFx.title(p, Title.title(Items.legacy(""), Items.legacy("§7Key collected: " + KEY_NAMES[v]),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(1200), Duration.ofMillis(300))));
                teamMsg(t, "§f" + r.name + " §7found the " + KEY_NAMES[v]);
            }
            case "armor" -> {
                int v = Math.max(0, Math.min(2, s.variant()));
                PlayerInventory inv = p.getInventory();
                if (v == 0) inv.setChestplate(unbreakable(Material.IRON_CHESTPLATE));
                else if (v == 1) inv.setLeggings(unbreakable(Material.IRON_LEGGINGS));
                else inv.setBoots(unbreakable(Material.IRON_BOOTS));
                sfx(p, "mcc.gameplay.armor_upgrade", Sound.ITEM_ARMOR_EQUIP_IRON, 1f, 1f);
                McmFx.title(p, Title.title(Items.legacy(""), Items.legacy("§7Armour upgraded!"),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(1000), Duration.ofMillis(300))));
            }
            case "chest" -> {
                int v = Math.max(0, Math.min(3, s.variant()));
                if (!hasKey(p, v)) {
                    long now = System.currentTimeMillis();
                    if (now - r.lastHint > 2500) {
                        r.lastHint = now;
                        McmFx.actionBar(p, Items.legacy("§cLocked §7— this chest needs a " + KEY_NAMES[v]));
                        sfx(p, "mcc.sot.chest_wrong", Sound.BLOCK_CHEST_LOCKED, 1f, 1f);
                    }
                    return;
                }
                takeKey(p, v);
                int c = chestValues[v];
                r.carried += c; r.chests++;   // MCC: vault coins are carried, you still have to bank them
                if (!McmFx.packSound(p, "mcc.sot.chest_open", 1f, 1f)) {
                    p.playSound(p.getLocation(), Sound.BLOCK_CHEST_OPEN, 1f, 1f);
                    p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
                }
                p.spawnParticle(Particle.WAX_OFF, pk.at.clone().add(0, 0.8, 0), 20, 0.4, 0.3, 0.4, 0.5);
                for (UUID id : t.members) {
                    Player m = Bukkit.getPlayer(id);
                    if (m != null) McmFx.title(m, Title.title(Items.legacy(""), Items.legacy("§6Treasure! §e+" + c + " ⛃ §7(" + r.name + ")"),
                            Title.Times.times(Duration.ZERO, Duration.ofMillis(1200), Duration.ofMillis(300))));
                }
                if (v >= 1) ctx.broadcast(t.bracket() + " §eopened a vault!");   // sot-2 47: global, team colour + yellow
            }
            default -> { return; }
        }
        setTaken(t, pk, true);
    }

    private void collectGrave(Player p, Run r, Grave gr) {
        for (Entity e : gr.shown) if (e.isValid()) e.remove();
        r.carried += gr.coins;
        for (ItemStack it : gr.items) p.getInventory().addItem(it);
        p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1f, 0.8f);
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.0f);
        McmFx.actionBar(p, Items.legacy("§6+" + gr.coins + " ⛃ §7from " + gr.owner + "'s loot"));
        if (!p.getName().equals(gr.owner)) teamMsg(r.team, "§f" + r.name + " §7recovered §f" + gr.owner + "§7's loot.");
    }

    private void actionBar(Player p, Run r) {
        String msg = switch (r.status) {
            case ACTIVE -> "§6⛃ " + r.carried + "   §eSand " + countSand(p)
                    + (hudTimer ? "   §e⌛ " + fmt(r.team.seconds()) + (r.team.draining ? "" : " §7(paused)") : "");
            case ENTOMBED -> r.team.solo && soloAutoRevive > 0
                    ? "§cEntombed §7— the sands free you in " + Math.max(0, soloAutoRevive - (playSec - r.entombedAtSec)) + "s"
                    : "§cEntombed §7— waiting for 1 Sand at the tomb";
            default -> "§6" + Math.round(r.team.banked) + " banked";
        };
        McmFx.actionBar(p, Items.legacy(msg));
    }

    // ================================================================== hub actions

    private void deposit(Player p, Run r) {
        PyramidTeam t = r.team;
        if (t.state == PyramidTeam.State.LOCKED) { McmFx.actionBar(p, Items.legacy("§cThe sand has run out")); return; }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!Items.SAND.equals(Items.kind(hand))) {
            McmFx.actionBar(p, Items.legacy(countSand(p) > 0 ? "§7Hold your §eSand of Time §7and right-click the hourglass."
                    : "§7Find §eSand of Time §7in the pyramid to refill the hourglass."));
            return;
        }
        int cap = capSec * 20, per = sandSec * 20;
        int room = (int) Math.ceil((cap - t.ticksLeft) / (double) per);
        int use = Math.min(hand.getAmount(), Math.max(0, room));
        if (use <= 0) {
            McmFx.actionBar(p, Items.legacy("§eThe hourglass is full"));
            p.playSound(p.getLocation(), Sound.BLOCK_SAND_HIT, 1f, 1f);
            return;
        }
        hand.setAmount(hand.getAmount() - use);
        p.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);
        t.ticksLeft = Math.min(cap, t.ticksLeft + use * per);
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.BLOCK_SAND_PLACE, 1f, 0.8f);
        w.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
        if (t.inst != null && t.inst.gauge != null) {
            Location g = t.inst.gauge.base().add(0, 3.5, 0);
            w.spawnParticle(Particle.FALLING_DUST, g, 30, 1.6, 2.5, 0.6, Material.SAND.createBlockData());
        }
        McmFx.actionBar(p, Items.legacy("§fSand was added to timer"));
        teamMsg(t, "§f" + p.getName() + " §7added §e+" + (use * sandSec) + "s §7to the hourglass");
        updateGauges();
    }

    /** MCC pack sound for players with the server pack (mcc.* in the minecraft namespace), vanilla otherwise. */
    private static void sfx(Player p, String packKey, Sound fallback, float volume, float pitch) {
        if (!McmFx.packSound(p, packKey, volume, 1f)) p.playSound(p.getLocation(), fallback, volume, pitch);
    }

    private void bank(Player p, Run r) {
        PyramidTeam t = r.team;
        if (t.state == PyramidTeam.State.LOCKED) { McmFx.actionBar(p, Items.legacy("§cThe Sphinx is sealed")); return; }
        if (r.carried <= 0) {
            McmFx.actionBar(p, Items.legacy("§7The Sphinx wants coins. You carry none. §8(banked " + Math.round(t.banked) + ")"));
            return;
        }
        int fee = (int) Math.round(r.carried * sphinxFee);
        int add = r.carried - fee;
        t.banked += add;
        r.bankedOwn += add;
        r.carried = 0;
        if (!McmFx.packSound(p, "mcc.sot.team_vault", 1f, 1f)) p.getWorld().playSound(p.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1f, 0.8f);
        p.sendMessage("§6The Sphinx accepts your offering: §e+" + add + " banked §7(fee " + fee + ")");
        teamMsg(t, "§f" + r.name + " §7banked §6" + add + " §7at the Sphinx §8(team " + Math.round(t.banked) + ")", r.id);
        hud();
    }

    private void tombClick(Player p, Run r, int slot) {
        PyramidTeam t = r.team;
        PyramidInstance inst = t.inst;
        if (t.state == PyramidTeam.State.LOCKED) return;
        Run target = null;
        UUID occ = inst.tombs.get(slot);
        Run o = occ == null ? null : runs.get(occ);
        if (o != null && o.team == t && o.status == Status.ENTOMBED) target = o;
        if (target == null) {
            for (UUID id : t.members) {
                Run c = runs.get(id);
                if (c != null && c.status == Status.ENTOMBED && Bukkit.getPlayer(id) != null
                        && (target == null || c.entombedAtSec < target.entombedAtSec)) target = c;
            }
        }
        if (target == null) { McmFx.actionBar(p, Items.legacy("§7Nobody on your team is entombed.")); return; }
        tryRevive(p, r, target);
    }

    private void tryRevive(Player p, Run by, Run target) {
        if (countSand(p) < reviveCost) {
            McmFx.actionBar(p, Items.legacy("§7Offer §e" + reviveCost + " Sand of Time §7to free §f" + target.name));
            return;
        }
        Player tp = Bukkit.getPlayer(target.id);
        if (tp == null) return;
        takeSand(p, reviveCost);
        by.revivesGiven++;
        revive(target, tp, by.name);
    }

    private void sacrifice(Player p, Run r, int n) {
        PyramidTeam t = r.team;
        if (t.state == PyramidTeam.State.LOCKED) return;
        if (t.sacrificed.contains(n)) { McmFx.actionBar(p, Items.legacy("§7Your team already made this sacrifice.")); return; }
        if (countSand(p) < sacrificeCost) {
            McmFx.actionBar(p, Items.legacy("§7Sacrifice §e" + sacrificeCost + " Sand of Time §7here for coins."));
            return;
        }
        takeSand(p, sacrificeCost);
        t.sacrificed.add(n);
        r.carried += sacrificeCoins;
        PyramidInstance inst = t.inst;
        if (n < inst.altarSand.size()) {
            ItemDisplay sand = inst.altarSand.get(n);
            if (!inst.shared()) sand.setVisibleByDefault(false);
            else for (UUID id : t.members) { Player m = Bukkit.getPlayer(id); if (m != null) m.hideEntity(plugin, sand); }
        }
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_CHEST_OPEN, 1f, 1f);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 0.9f);
        McmFx.actionBar(p, Items.legacy("§6+" + sacrificeCoins + " ⛃ §7for " + sacrificeCost + " sand"));
        teamMsg(t, "§f" + r.name + " §7sacrificed §e" + sacrificeCost + " sand §7for §6" + sacrificeCoins + " coins", r.id);
    }

    private void escape(Run r, Player p) {
        PyramidTeam t = r.team;
        int got = r.carried;
        t.banked += got;
        r.bankedOwn += got;
        r.carried = 0;
        r.status = Status.ESCAPED;
        stripGameItems(p, r);
        McmFx.title(p, Title.title(Items.legacy("§a§lESCAPED!"), Items.legacy("§7+" + got + " coins banked"),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(2500), Duration.ofMillis(500))));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1f);
        ctx.broadcast(t.color + r.name + " §aescaped §7with §6" + got + " coins");
        final UUID id = r.id;
        final PyramidInstance inst = t.inst;
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player q = Bukkit.getPlayer(id);
            if (q != null && running) SpectatorGuard.makeSpectator(q, home(inst));
        });
        checkTeamDone(t);
        hud();
    }

    /** Escape: keys go back to their podium for the team, sand is lost. */
    private void stripGameItems(Player p, Run r) {
        for (ItemStack it : p.getInventory().getContents()) {
            if (keyTier(it) != null) for (int k = 0; k < it.getAmount(); k++) returnKey(r.team, keyIdx(it));
        }
        p.getInventory().clear();
    }

    // ================================================================== death / tomb / revive

    private void entomb(Run r, Player p, EntityDamageEvent.DamageCause cause) {
        if (r.status != Status.ACTIVE) return;
        PyramidTeam t = r.team;
        PyramidInstance inst = t.inst;
        boolean destroyed = cause == EntityDamageEvent.DamageCause.LAVA || cause == EntityDamageEvent.DamageCause.FIRE
                || cause == EntityDamageEvent.DamageCause.FIRE_TICK || cause == EntityDamageEvent.DamageCause.HOT_FLOOR
                || cause == EntityDamageEvent.DamageCause.VOID || p.getLocation().getY() < MIN_Y;
        int carried = r.carried;
        int keep = (int) Math.floor(carried * deathKeep);
        List<ItemStack> loot = takeLoot(p);
        if (destroyed) {
            for (ItemStack it : loot) if (keyTier(it) != null) for (int k = 0; k < it.getAmount(); k++) returnKey(t, keyIdx(it));
        } else if (keep > 0 || !loot.isEmpty()) {
            Location at = r.lastSafe != null && r.lastSafe.getWorld() != null && r.lastSafe.getWorld().equals(inst.world) ? r.lastSafe : p.getLocation();
            spawnGrave(t, r.name, at.clone(), keep, loot);
        }
        r.carried = 0;
        r.status = Status.ENTOMBED;
        r.entombedAtSec = playSec;
        int slot = 0;
        while (inst.tombs.containsKey(slot)) slot++;
        r.tombSlot = slot;
        inst.tombs.put(slot, r.id);
        p.getWorld().spawnParticle(Particle.POOF, p.getLocation().add(0, 1, 0), 20, 0.3, 0.6, 0.3, 0.02);
        placeInTomb(p, r);
        McmFx.title(p, Title.title(Items.legacy("§c§lENTOMBED"), Items.legacy(t.solo && soloAutoRevive > 0
                        ? "§7The sands free you in " + soloAutoRevive + "s" : "§7— a teammate can free you with 1 Sand at the tomb"),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(2500), Duration.ofMillis(500))));
        p.playSound(p.getLocation(), Sound.ENTITY_WITHER_HURT, 0.8f, 1f);
        teamMsg(t, "§c" + r.name + " died §7— " + (destroyed ? "their loot is lost. " : "their loot lies where they fell. ")
                + "§e1 Sand §7at the tomb revives them.");
        if (debug) plugin.getLogger().info("Pyramid: " + r.name + " entombed (" + cause + ") carrying " + carried + ", grave " + (destroyed ? "none" : keep));
        hud();
    }

    private Location tombLoc(PyramidInstance inst, int slot) {
        int n = ptTombs.size();
        double[] b = slot < n ? ptTombs.get(slot) : ptTombs.get(n - 1);
        double off = slot < n ? 0 : 0.6 * (slot - n + 1);
        return new Location(inst.world, b[0] + off, b[1], b[2], 0f, 0f);   // facing south, out of the niche
    }

    /** Puts an entombed player into their tomb slot: frozen (no walk, no jump), invulnerable, barriers around. */
    private void placeInTomb(Player p, Run r) {
        PyramidInstance inst = r.team.inst;
        Location at = tombLoc(inst, r.tombSlot);
        p.setFireTicks(0);
        p.setFallDistance(0);
        for (PotionEffect pe : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(pe.getType());
        AttributeInstance a = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        p.setHealth(Math.max(1.0, a == null ? 20.0 : a.getValue()));
        p.setGameMode(GameMode.ADVENTURE);
        p.setVelocity(new Vector());
        p.teleport(at);
        freeze(p);
        if (r.tombSlot < ptTombs.size()) {
            List<Block> old = inst.tombBarriers.remove(r.tombSlot);   // rejoin/respawn: barriers may still stand
            if (old != null) for (Block b : old) if (b.getType() == Material.BARRIER) b.setType(Material.AIR, false);
            List<Block> placed = new ArrayList<>();
            Block feet = at.getBlock();
            for (int dy = 0; dy <= 1; dy++) {
                for (BlockFace f : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
                    Block b = feet.getRelative(0, dy, 0).getRelative(f);
                    if (b.getType().isAir()) { b.setType(Material.BARRIER, false); placed.add(b); }
                }
            }
            inst.tombBarriers.put(r.tombSlot, placed);
            if (r.tombSlot < inst.tombLabels.size()) inst.tombLabels.get(r.tombSlot).text(Items.legacy("§c☠ " + r.name + " §7— right-click with Sand"));
        }
    }

    private void freeTomb(Run r) {
        PyramidInstance inst = r.team.inst;
        if (inst == null || r.tombSlot < 0) return;
        inst.tombs.remove(r.tombSlot);
        List<Block> placed = inst.tombBarriers.remove(r.tombSlot);
        if (placed != null) for (Block b : placed) if (b.getType() == Material.BARRIER) b.setType(Material.AIR, false);
        if (r.tombSlot < inst.tombLabels.size()) inst.tombLabels.get(r.tombSlot).text(Items.legacy("§7Tomb"));
        r.tombSlot = -1;
    }

    private void revive(Run r, Player p, String byName) {
        if (r.status != Status.ENTOMBED) return;
        PyramidInstance inst = r.team.inst;
        freeTomb(r);
        r.status = Status.ACTIVE;
        unfreeze(p);
        AttributeInstance a = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        p.setHealth(Math.max(1.0, a == null ? 20.0 : a.getValue()));
        p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 4, false, false));
        Location s = start(inst);
        p.teleport(s);
        r.lastSafe = s.clone();
        r.exitReadyAt = playSec + exitGrace;
        r.lastDamageMs = 0;
        McmFx.title(p, Title.title(Items.legacy("§a§lRevived"), Items.legacy("§7by " + byName),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1500), Duration.ofMillis(400))));
        p.playSound(p.getLocation(), Sound.ITEM_TOTEM_USE, 0.6f, 1.2f);
        teamMsg(r.team, "§a" + r.name + " §7was revived by §f" + byName);
        hud();
    }

    private void freeze(Player p) {
        unfreeze(p);
        AttributeInstance sp = p.getAttribute(Attribute.GENERIC_MOVEMENT_SPEED);
        if (sp != null) sp.addModifier(new AttributeModifier(freezeSpeed, -1.0, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
        AttributeInstance jp = p.getAttribute(Attribute.GENERIC_JUMP_STRENGTH);
        if (jp != null) jp.addModifier(new AttributeModifier(freezeJump, -1.0, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
    }

    private void unfreeze(Player p) {
        AttributeInstance sp = p.getAttribute(Attribute.GENERIC_MOVEMENT_SPEED);
        if (sp != null) for (AttributeModifier m : new ArrayList<>(sp.getModifiers())) if (freezeSpeed.equals(m.getKey())) sp.removeModifier(m);
        AttributeInstance jp = p.getAttribute(Attribute.GENERIC_JUMP_STRENGTH);
        if (jp != null) for (AttributeModifier m : new ArrayList<>(jp.getModifiers())) if (freezeJump.equals(m.getKey())) jp.removeModifier(m);
    }

    private void spawnGrave(PyramidTeam t, String owner, Location at, int coins, List<ItemStack> items) {
        World w = at.getWorld();
        Grave gr = new Grave(t, owner, at, coins, items);
        int sand = 0, keys = 0;
        for (ItemStack it : items) { if (keyTier(it) != null) keys += it.getAmount(); else sand += it.getAmount(); }
        gr.icon = item(w, at.clone().add(0, 0.6, 0), new ItemStack(Material.GOLD_BLOCK), 0.5f, Color.fromRGB(0xFFC832));
        gr.shown.add(gr.icon);
        TextDisplay label = HubProps.text(w, at.getX(), at.getY() + 1.3, at.getZ(),
                "§6" + owner + "'s loot §7(" + coins + " ⛃, " + sand + " sand, " + keys + " key" + (keys == 1 ? "" : "s") + ")",
                0.7f, Display.Billboard.CENTER);
        gr.shown.add(label);
        PyramidInstance inst = t.inst;
        if (inst != null && inst.shared()) {
            // only this team sees its own graves in a shared copy
            for (Entity e : gr.shown) {
                e.setVisibleByDefault(false);
                for (UUID id : t.members) { Player m = Bukkit.getPlayer(id); if (m != null) m.showEntity(plugin, e); }
            }
        }
        graves.add(gr);
    }

    private void removeGraves(PyramidTeam t) {
        for (Iterator<Grave> it = graves.iterator(); it.hasNext(); ) {
            Grave gr = it.next();
            if (gr.team != t) continue;
            for (Entity e : gr.shown) if (e.isValid()) e.remove();
            it.remove();
        }
    }

    // ================================================================== lock-in / team done

    private void lockIn(PyramidTeam t) {
        if (t.state == PyramidTeam.State.LOCKED) return;
        t.state = PyramidTeam.State.LOCKED;
        t.draining = false;
        t.ticksLeft = 0;
        int trapped = 0;
        for (UUID id : t.members) {
            Run r = runs.get(id);
            if (r == null || !r.inside()) continue;
            trapped++;
            r.carried = 0;
            freeTomb(r);
            r.status = Status.TRAPPED;
            r.beforeOffline = null;
            r.savedInv = null; r.savedArmor = null; r.savedOff = null;
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            unfreeze(p);
            p.sendMessage("§e[▶] §cThe sands of time have sunken, and you got locked in! Don't be so greedy next time...");
            McmFx.title(p, Title.title(Items.legacy("§4§lLOCKED IN!"), Items.legacy("§7Your carried coins are lost. Banked coins are kept."),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(3000), Duration.ofMillis(600))));
            p.playSound(p.getLocation(), Sound.BLOCK_END_PORTAL_SPAWN, 0.6f, 1f);
            SpectatorGuard.makeSpectator(p, home(t.inst));
        }
        removeGraves(t);
        updateGauges();
        ctx.broadcast(t.bracket() + " §cwas locked in! §7" + trapped + " trapped");
        hud();
    }

    private void checkTeamDone(PyramidTeam t) {
        if (t.state != PyramidTeam.State.INSIDE) return;
        for (UUID id : t.members) { Run r = runs.get(id); if (r != null && r.inside()) return; }
        t.state = PyramidTeam.State.DONE;
        t.draining = false;
        ctx.broadcast(t.bracket() + " §7has left the pyramid with §6" + Math.round(t.banked) + " banked coins");
    }

    // ================================================================== HUD

    private void hud() {
        if (ctx == null || !running) return;
        List<PyramidTeam> order = new ArrayList<>(teams.values());
        order.sort(Comparator.comparingDouble((PyramidTeam t) -> -t.banked));
        List<String> lines = new ArrayList<>();
        int max = order.size() > 6 ? 5 : order.size();
        for (int n = 0; n < max; n++) {
            PyramidTeam t = order.get(n);
            String st = switch (t.state) {
                case INSIDE -> "§eINSIDE " + insideCount(t);
                case DONE -> "§aOUT";
                case LOCKED -> "§4LOCKED";
            };
            lines.add(t.color + ChatColor.stripColor(t.label) + " §6" + Math.round(t.banked) + " §7· " + st);
        }
        if (order.size() > 6) lines.add("§7+" + (order.size() - 5) + " more");
        ctx.setSidebarLines(lines);
        try {
            ctx.setSidebarFooter(this::footer);
        } catch (Throwable ignored) {
            // core < 3.8.0: no per-player footer
        }
    }

    private int insideCount(PyramidTeam t) {
        int n = 0;
        for (UUID id : t.members) { Run r = runs.get(id); if (r != null && r.inside()) n++; }
        return n;
    }

    /** MCC sidebar wording [O sot-2 39, mcc_audit 000012]: Your / Team / Banked Team Coins, then one status per teammate. */
    private List<String> footer(UUID viewer) {
        Run me = runs.get(viewer);
        if (me == null || !running) return List.of();
        PyramidTeam t = me.team;
        int team = 0;
        for (UUID id : t.members) { Run r = runs.get(id); if (r != null && r.inside()) team += r.carried; }
        List<String> out = new ArrayList<>();
        out.add("§eYOUR COINS: §f" + me.carried);
        out.add("§eTEAM COINS: §f" + team);
        out.add("§aBANKED TEAM COINS: §f" + Math.round(t.banked));
        for (UUID id : t.members) {
            Run r = runs.get(id);
            if (r == null) continue;
            String icon = switch (r.status) {
                case ACTIVE -> "§a✔";
                case ENTOMBED -> "§c☠";
                case ESCAPED -> "§b⇧";
                case TRAPPED -> "§4✖";
                case OFFLINE -> "§7…";
            };
            out.add("§f" + r.name + " " + icon);
        }
        return out;
    }

    // ================================================================== kit

    private void giveKit(Player p, Run r) {
        PlayerInventory inv = p.getInventory();
        ChatColor col = r.team.color;
        inv.setItem(0, kitItem(Material.IRON_SWORD));
        inv.setItem(1, kitItem(Material.BOW));
        inv.setItem(2, new ItemStack(Material.ARROW, 16));
        ItemStack potion = new ItemStack(Material.POTION);
        if (potion.getItemMeta() instanceof PotionMeta pm) {
            pm.setBasePotionType(PotionType.HEALING);
            potion.setItemMeta(pm);
        }
        inv.setItem(3, potion);
        inv.setItem(8, Items.marker(r.marker, 32));
        ItemStack shield = kitItem(Material.SHIELD);
        try {
            if (shield.getItemMeta() instanceof ShieldMeta sm) {
                DyeColor dye = r.team.isSoloSide() ? DyeColor.WHITE : McmFx.dyeOf(col);
                sm.setBaseColor(dye);
                shield.setItemMeta(sm);
            }
        } catch (Throwable ignored) {
            // plain shield
        }
        inv.setItemInOffHand(shield);
        Color c = r.team.isSoloSide() ? Color.fromRGB(0xD8C9A3) : McmFx.colorOf(col);
        inv.setChestplate(dyed(Material.LEATHER_CHESTPLATE, c));
        inv.setLeggings(dyed(Material.LEATHER_LEGGINGS, c));
        inv.setBoots(dyed(Material.LEATHER_BOOTS, c));
    }

    private static ItemStack kitItem(Material m) {
        ItemStack st = new ItemStack(m);
        ItemMeta meta = st.getItemMeta();
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE);
        st.setItemMeta(meta);
        return st;
    }

    private static ItemStack dyed(Material m, Color c) {
        ItemStack st = kitItem(m);
        if (st.getItemMeta() instanceof LeatherArmorMeta lm) {
            lm.setColor(c);
            st.setItemMeta(lm);
        }
        return st;
    }

    private static ItemStack unbreakable(Material m) {
        ItemStack st = new ItemStack(m);
        ItemMeta meta = st.getItemMeta();
        meta.setUnbreakable(true);
        st.setItemMeta(meta);
        return st;
    }

    // ================================================================== mobs (per instance)

    private static final EntityType[] ANY = {EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER};

    private void mobWave(PyramidInstance inst) {
        if (maxMobs <= 0 || map.anchors.isEmpty()) return;
        List<Player> inside = new ArrayList<>();
        for (Player p : inst.world.getPlayers()) {
            Run r = runs.get(p.getUniqueId());
            if (r != null && r.status == Status.ACTIVE) inside.add(p);
        }
        if (inside.isEmpty()) return;
        inst.mobs.keySet().removeIf(id -> { Entity e = Bukkit.getEntity(id); return e == null || !e.isValid(); });
        int cap = Math.min(maxMobs, 4 + 3 * inside.size());
        int want = Math.min(cap - inst.mobs.size(), 2 + inside.size() / 2);
        World world = inst.world;
        for (int n = 0; n < want; n++) {
            PyramidMap.Anchor a = pickAnchor(inside);
            if (a == null) break;
            EntityType t = a.type().equals("ANY") ? ANY[rnd.nextInt(ANY.length)] : typeOf(a.type());
            Location loc = new Location(world, a.x() + 0.5, a.y(), a.z() + 0.5, rnd.nextFloat() * 360f, 0f);
            Entity e = world.spawnEntity(loc, t, CreatureSpawnEvent.SpawnReason.CUSTOM, en -> {
                en.setPersistent(false);
                if (en instanceof LivingEntity le) { le.setRemoveWhenFarAway(false); le.setCanPickupItems(false); }
                if (en instanceof Zombie z) { z.setAdult(); z.setShouldBurnInDay(false); }
                if (en instanceof AbstractSkeleton sk) sk.setShouldBurnInDay(false);
                if (en instanceof Mob m && m.getEquipment() != null) {
                    for (EquipmentSlot sl : EquipmentSlot.values()) {
                        try { m.getEquipment().setDropChance(sl, 0f); } catch (IllegalArgumentException ignored) { }
                    }
                }
            });
            inst.mobs.put(e.getUniqueId(), playSec);
            if (debug) plugin.getLogger().info("Pyramid[" + inst.index + "]: spawned " + t + " at " + a.x() + " " + a.y() + " " + a.z());
            world.spawnParticle(Particle.CLOUD, loc.clone().add(0, 1, 0), 8, 0.3, 0.5, 0.3, 0.02);
        }
    }

    /** Anchor types from the map; evoker fangs are not in MCC Sands of Time, so evokers become husks (MCC has husks). */
    private static EntityType typeOf(String s) {
        if (s.equals("EVOKER")) return EntityType.HUSK;
        try { return EntityType.valueOf(s); } catch (IllegalArgumentException e) { return EntityType.ZOMBIE; }
    }

    /** A random anchor 10-36 blocks from some player inside, and never within 8 blocks of the start/exit. */
    private PyramidMap.Anchor pickAnchor(List<Player> inside) {
        for (int tries = 0; tries < 30; tries++) {
            PyramidMap.Anchor a = map.anchors.get(rnd.nextInt(map.anchors.size()));
            double sx = a.x() - START_X, sz = a.z() - START_Z;
            if (sx * sx + sz * sz < 64 && Math.abs(a.y() - START_Y) < 4) continue;
            double best = Double.MAX_VALUE;
            for (Player p : inside) {
                Location l = p.getLocation();
                double dx = l.getX() - a.x(), dy = l.getY() - a.y(), dz = l.getZ() - a.z();
                best = Math.min(best, dx * dx + dy * dy * 4 + dz * dz);
            }
            if (best >= 100 && best <= 36 * 36) return a;
        }
        return null;
    }

    /** Mobs live mobLifeSeconds, longer while an active player is close (they are mid-fight). */
    private void ageMobs(PyramidInstance inst) {
        inst.mobs.entrySet().removeIf(en -> {
            Entity e = Bukkit.getEntity(en.getKey());
            if (e == null || !e.isValid()) return true;
            if (playSec - en.getValue() < mobLifeSeconds) return false;
            for (Player p : e.getWorld().getPlayers()) {
                Run r = runs.get(p.getUniqueId());
                if (r != null && r.status == Status.ACTIVE && p.getLocation().distanceSquared(e.getLocation()) < 144) return false;
            }
            e.getWorld().spawnParticle(Particle.CLOUD, e.getLocation().add(0, 1, 0), 6, 0.3, 0.5, 0.3, 0.02);
            e.remove();
            return true;
        });
    }

    private void removeMobs(PyramidInstance inst) {
        for (UUID id : inst.mobs.keySet()) { Entity e = Bukkit.getEntity(id); if (e != null) e.remove(); }
        inst.mobs.clear();
    }

    // ================================================================== helpers

    private Run activeRun(Player p) {
        Run r = runs.get(p.getUniqueId());
        return r != null && r.status == Status.ACTIVE ? r : null;
    }

    private boolean live() { return running && (phase == Phase.GRACE || phase == Phase.PLAYING); }

    private List<Player> online() {
        List<Player> out = new ArrayList<>();
        for (Run r : runs.values()) { Player p = Bukkit.getPlayer(r.id); if (p != null && p.isOnline()) out.add(p); }
        return out;
    }

    private void teamMsg(PyramidTeam t, String msg) { teamMsg(t, msg, null); }

    private void teamMsg(PyramidTeam t, String msg, UUID except) {
        for (UUID id : t.members) {
            if (id.equals(except)) continue;
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.sendMessage(msg);
        }
    }

    static String fmt(int s) { return (s / 60) + ":" + String.format("%02d", s % 60); }

    private static void reset(Player p, GameMode mode) {
        p.getInventory().clear();
        p.setItemOnCursor(null);
        AttributeInstance a = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        p.setHealth(Math.max(1.0, a == null ? 20.0 : a.getValue()));
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setFoodLevel(20);
        p.setSaturation(5f);
        for (PotionEffect pe : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(pe.getType());
        p.setGameMode(mode);
    }

    // ================================================================== listeners

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || !inWorld(p.getWorld())) return;
        Run r = activeRun(p);
        if (r == null || !live()) { e.setCancelled(true); return; }
        if (e instanceof EntityDamageByEntityEvent ed) {
            Entity d = ed.getDamager();
            if (d instanceof Projectile pr && pr.getShooter() instanceof Entity sh) d = sh;
            if (d instanceof Player) { e.setCancelled(true); return; }   // PvE only
        }
        r.lastDamageMs = System.currentTimeMillis();
        if (p.getHealth() - e.getFinalDamage() <= 0) {
            e.setCancelled(true);
            entomb(r, p, e.getCause());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (!inWorld(p.getWorld())) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        e.setKeepInventory(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent e) {
        Run r = running ? runs.get(e.getPlayer().getUniqueId()) : null;
        if (r == null || r.team.inst == null) return;
        PyramidInstance inst = r.team.inst;
        e.setRespawnLocation(home(inst));
        final UUID id = r.id;
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !running) return;
            if (r.status == Status.ACTIVE && live()) entomb(r, p, EntityDamageEvent.DamageCause.CUSTOM);
            else if (r.status == Status.ENTOMBED) placeInTomb(p, r);
            else if (r.status != Status.ACTIVE) SpectatorGuard.makeSpectator(p, home(inst));
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onMobDeath(EntityDeathEvent e) {
        if (e instanceof PlayerDeathEvent) return;
        PyramidInstance inst = running ? instanceOf(e.getEntity().getWorld()) : null;
        if (inst == null) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        inst.mobs.remove(e.getEntity().getUniqueId());
        Player k = e.getEntity().getKiller();
        Run r = k == null ? null : activeRun(k);
        if (r != null && killCoins > 0) {
            r.carried += killCoins; r.kills++;
            McmFx.actionBar(k, Items.legacy("§6+" + killCoins + " ⛃ §7(kill)"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTarget(EntityTargetEvent e) {
        if (!inWorld(e.getEntity().getWorld())) return;
        if (e.getTarget() instanceof Player p && activeRun(p) == null) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!inWorld(e.getLocation().getWorld())) return;
        if (e.getEntityType() == EntityType.VEX) e.setCancelled(true);   // vexes fly through the pyramid walls
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onFood(FoodLevelChangeEvent e) {
        if (inWorld(e.getEntity().getWorld())) { e.setCancelled(true); e.getEntity().setFoodLevel(20); }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(BlockPlaceEvent e) { if (inWorld(e.getBlock().getWorld())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent e) { if (inWorld(e.getBlock().getWorld())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        PyramidInstance inst = running ? instanceOf(p.getWorld()) : null;
        if (inst == null) return;
        Run r = runs.get(p.getUniqueId());
        if (r != null && r.status == Status.ENTOMBED) { e.setCancelled(true); return; }   // no bow / potion in the tomb
        Block b = e.getClickedBlock();
        if (b == null) return;
        if (e.getAction() == Action.PHYSICAL) {
            Material m = b.getType();
            if (m == Material.FARMLAND || m == Material.TURTLE_EGG) e.setCancelled(true);
            return;
        }
        boolean act = r != null && r.status == Status.ACTIVE && live();
        // marker carpets: place on a solid top face, break your team's again
        if (e.getAction() == Action.LEFT_CLICK_BLOCK && act && inst.markers.contains(b)) {
            Material m = b.getType();
            b.setType(Material.AIR, false);
            inst.markers.remove(b);
            if (m == r.marker) p.getInventory().addItem(Items.marker(r.marker, 1));
            e.setCancelled(true);
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (e.getHand() != EquipmentSlot.HAND) return;   // off hand = the shield; actions fire once, for the main hand
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (act && Items.MARKER.equals(Items.kind(hand))) {
            e.setCancelled(true);
            Block target = e.getBlockFace() == BlockFace.UP ? b.getRelative(BlockFace.UP) : null;
            if (target != null && target.getType().isAir() && b.getType().isSolid()) {
                target.setType(hand.getType(), false);
                inst.markers.add(target);
                hand.setAmount(hand.getAmount() - 1);
                p.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);
                p.playSound(target.getLocation(), Sound.BLOCK_WOOL_PLACE, 1f, 1f);
            }
            return;
        }
        // the hourglass pedestal itself also takes sand
        if (act && Math.abs(b.getX() + 0.5 - ptHourglass[0]) <= 3.1 && Math.abs(b.getZ() + 0.5 - ptHourglass[2]) <= 3.1
                && b.getY() >= ptHourglass[1] - 4 && b.getY() <= ptHourglass[1] + 8) {
            e.setCancelled(true);
            deposit(p, r);
            return;
        }
        Material m = b.getType();
        // map props stay as they are: containers, books, cake, pots, flower pots
        if (b.getState() instanceof org.bukkit.inventory.InventoryHolder || m == Material.CHISELED_BOOKSHELF || m == Material.CAKE
                || m == Material.DECORATED_POT || m.name().startsWith("POTTED_") || m == Material.FLOWER_POT
                || m.name().endsWith("CANDLE") || m == Material.LECTERN) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        if (!inWorld(p.getWorld())) return;
        Entity clicked = e.getRightClicked();
        if (e.getHand() != EquipmentSlot.HAND) {
            if (clicked instanceof Interaction || clicked instanceof Player) e.setCancelled(true);
            return;
        }
        Run r = runs.get(p.getUniqueId());
        if (clicked instanceof Player tp) {
            e.setCancelled(true);
            Run t = runs.get(tp.getUniqueId());
            if (r != null && t != null && live() && r.status == Status.ACTIVE && t.team == r.team && t.status == Status.ENTOMBED
                    && r.team.state != PyramidTeam.State.LOCKED) tryRevive(p, r, t);
            return;
        }
        if (!(clicked instanceof Interaction it)) return;
        String id = it.getPersistentDataContainer().get(pointTag, PersistentDataType.STRING);
        if (id == null) return;
        e.setCancelled(true);
        if (r == null || r.status != Status.ACTIVE || !live()) return;
        if (id.equals("hourglass")) deposit(p, r);
        else if (id.equals("sphinx")) bank(p, r);
        else if (id.startsWith("tomb:")) tombClick(p, r, parse(id));
        else if (id.startsWith("sacrifice:")) sacrifice(p, r, parse(id));
    }

    private static int parse(String id) {
        try { return Integer.parseInt(id.substring(id.indexOf(':') + 1)); } catch (RuntimeException e) { return 0; }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPortal(PlayerPortalEvent e) { if (inWorld(e.getFrom().getWorld())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityPortal(EntityPortalEvent e) { if (inWorld(e.getFrom().getWorld())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPickup(EntityPickupItemEvent e) { if (inWorld(e.getEntity().getWorld())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent e) { if (inWorld(e.getPlayer().getWorld())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onChangeBlock(EntityChangeBlockEvent e) { if (inWorld(e.getBlock().getWorld())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onExplode(EntityExplodeEvent e) { if (inWorld(e.getLocation().getWorld())) e.blockList().clear(); }
}
