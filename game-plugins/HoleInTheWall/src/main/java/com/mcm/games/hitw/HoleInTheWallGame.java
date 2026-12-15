package com.mcm.games.hitw;

import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.*;

/**
 * Hole in the Wall after MCC event HITW (plan: PLAN_MCC_HITW.md): 3 rounds x 3:00 on MCC's Classic platform. Each round
 * ramps from Very Easy to Crazy Extreme on a fixed difficulty table, new wall types join at 0:30 / 1:40 / 2:20, the
 * platform shrinks from the inside at 0:30 and 1:00. A round ends at 3:00 or as soon as one team is left.
 */
public final class HoleInTheWallGame implements McmGame, Listener {
    private enum State { IDLE, COUNTDOWN, PLAYING, BREAK, ENDING }

    /**
     * One multi-wall step (config schedule.steps), only used with single-wall off. From {@code at} seconds into the
     * round: seconds between wall launches and the chance that a launch is two walls (and, of those, three).
     * owner 2026-12-15: the old 'walls' (tier), 'speed' and 'name' of a step are no longer read: the wall difficulty and
     * speed come from one curve ({@link WallCurve}, config difficulty / speed-ramp).
     */
    record Step(int at, double gap, double dbl, double triple) {}

    /**
     * Owner 2026-12-04: single walls only until 1:00; double walls from 1:00, triples from 1:25 (multi-wall mode only).
     */
    private static final List<Step> DEFAULT_STEPS = List.of(
            new Step(0, 6.5, 0.0, 0.0),
            new Step(20, 6.0, 0.0, 0.0),
            new Step(40, 5.5, 0.0, 0.0),
            new Step(60, 5.0, 0.30, 0.0),
            new Step(85, 4.5, 0.40, 0.10),
            new Step(110, 4.0, 0.50, 0.15),
            new Step(140, 3.5, 0.55, 0.20),
            new Step(170, 3.0, 0.60, 0.30));

    // ---- config (re-read at every game start)
    private int rounds = 3;
    private int roundSeconds = 180;
    private int countdownSeconds = 10;
    private int breakSeconds = 20;
    private List<Step> steps = DEFAULT_STEPS;
    private int[] unlockSeconds = {30, 100, 140};
    private int[] shrinkSeconds = {30, 60};
    private int shrinkWarnSeconds = 3;
    private final EnumSet<WallType> enabledTypes = EnumSet.noneOf(WallType.class);
    private double specialChance = 0.5, sikeChance = 0.2, stackChance = 0.15;
    private final Set<String> wallSets = new HashSet<>();
    private boolean typeCaps, announceIncoming, sideswipeHint, ghostPlayers, glowPlayers = true, invisiblePlayers = true, debugWalls;
    /** Owner 2026-12-03 house rule (not MCC): warn when two / three walls at once become possible, and cue each multi-wall launch. */
    private boolean multiWallWarning = true, multiWallLaunchCue = true;
    /** This round: the "DOUBLE WALLS" / "TRIPLE WALLS" warning has been shown. */
    private boolean warnedDouble, warnedTriple;
    // MCC coins (base x1.0, config coins.*; the core applies the event multiplier). See game-plugins/COINS.md.
    private int[] placementBonus = {100, 70, 30};   // MCC: top 3 per round (tied players split the sum of the tied places)
    private int wallCoins = 2;                       // MCC: per wall survived
    private int perElimPoints = 2;                   // MCC: each time a player falls while you stand
    /** owner 2026-12-15 (game-plugins/COINS.md "Scaling"): MCC's field, 40 players; outlive x 39 / (players - 1). 0 = off. */
    private int fieldRef = 0;

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private final HoleInTheWallPlugin plugin;
    private final Arena arena = new Arena();
    private final Random rnd = new Random();
    /**
     * owner 2026-12-15: one weighted wall picker for the whole game (replaces the per-tier shuffle bags), so its
     * repeat memory carries from round to round. Built at the first wall of a game with its own seed.
     */
    private WallPicker picker;
    /** owner 2026-12-15: the round's difficulty + speed curve (config difficulty / speed-ramp). */
    private WallCurve curve = WallCurve.defaults();
    private double unratedRating = 6.0;
    /** Pool of this game (wall-sets, minus walls nobody can pass on the full deck). */
    private List<WallPatterns.Pattern> wallPool = List.of();
    /** wall_ratings.yml (key -> rating 1-10), read with the config. */
    private Map<String, Double> wallRatings = Map.of();
    /** Whole rating points of the target already announced with "Wall difficulty increased!". */
    private int announcedDifficulty;

    private State state = State.IDLE;
    private McmGameContext ctx;
    private BukkitTask loopTask;
    private BukkitTask endTask;

    private final Set<UUID> participants = new LinkedHashSet<>();
    private final Set<UUID> alive = new LinkedHashSet<>();
    private final Map<UUID, String> names = new HashMap<>();
    private final Map<UUID, Location> spawns = new HashMap<>();
    /** Elimination order of this round: each entry is {uuid, tick}. */
    private final List<Map.Entry<UUID, Integer>> eliminations = new ArrayList<>();
    /** Walls dodged this round (paid in one line when the player falls or the round ends, like MCC). */
    private final Map<UUID, Integer> dodged = new HashMap<>();

    private final List<Wall> walls = new ArrayList<>();
    private Map<Long, BlockData> rendered = new HashMap<>();

    private int initialCount;
    private int teamsAtStart;
    private int countdownTicks;
    private int breakLeft;
    private int elapsedTicks;
    /** owner 2026-12-07: one wall at a time (no double/triple waves); the next wall launches once the last one is gone. */
    private boolean singleWall = true;
    private double singleGapSeconds = 0.0;
    private double nextSpeedAlertBps;
    private int launchCooldown;
    private int round = 1;
    private boolean finished;
    private SpectatorGuard guard;
    /** This round's new wall types, one per unlockSeconds entry. */
    private final List<WallType> unlockOrder = new ArrayList<>();
    private int announcedUnlocks;
    /** A type that has just been announced: the next wall launched is that type. */
    private WallType pendingNew;
    private int stepIdx;

    HoleInTheWallGame(HoleInTheWallPlugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ config

    private void loadConfig() {
        FileConfiguration c = plugin.getConfig();
        rounds = clamp(c.getInt("rounds", 3), 1, 10);
        int rs = c.getInt("round-seconds", 0);   // owner 2026-12-01: 0 = no time limit, the round runs until one team is left
        roundSeconds = rs <= 0 ? 0 : clamp(rs, 30, 900);
        countdownSeconds = clamp(c.getInt("countdown-seconds", 10), 1, 60);
        breakSeconds = clamp(c.getInt("between-rounds-seconds", 20), 0, 120);
        debugWalls = c.getBoolean("debug-walls", false);

        steps = DEFAULT_STEPS;
        // owner 2026-12-15: schedule.steps only drives multi-wall mode now (gap / double / triple); old 'walls', 'speed'
        // and 'name' keys in a step are ignored (wall difficulty and speed come from the difficulty curve below)
        List<Map<?, ?>> raw = c.getMapList("schedule.steps");
        if (!raw.isEmpty()) {
            List<Step> list = new ArrayList<>();
            boolean ok = true;
            for (Map<?, ?> m : raw) {
                try {
                    int at = ((Number) m.get("at")).intValue();
                    double gap = m.get("gap") instanceof Number n ? Math.max(0.5, n.doubleValue()) : 5.0;
                    double dbl = m.get("double") instanceof Number n ? clampD(n.doubleValue()) : 0;
                    double tri = m.get("triple") instanceof Number n ? clampD(n.doubleValue()) : 0;
                    if (!list.isEmpty() && at <= list.get(list.size() - 1).at()) ok = false;
                    list.add(new Step(at, gap, dbl, tri));
                } catch (RuntimeException e) {
                    ok = false;
                }
            }
            if (ok && !list.isEmpty() && list.get(0).at() == 0) steps = list;
            else plugin.getLogger().warning("schedule.steps ignored (needs at/gap, the first at 0, increasing) - using the default");
        }
        int[] un = intList(c, "schedule.new-wall-type-seconds");
        unlockSeconds = un != null ? un : new int[]{30, 100, 140};
        int[] sh = intList(c, "schedule.shrink-seconds");
        shrinkSeconds = sh != null ? sh : new int[]{30, 60};
        shrinkWarnSeconds = clamp(c.getInt("schedule.shrink-warning-seconds", 3), 0, 20);

        enabledTypes.clear();
        for (WallType t : WallType.values()) {
            if (t == WallType.STANDARD || c.getBoolean("wall-types." + t.key, t.defaultOn())) enabledTypes.add(t);
        }
        specialChance = clampD(c.getDouble("wall-mix.special-chance", 0.5));
        sikeChance = clampD(c.getDouble("wall-mix.sike-chance", 0.2));
        stackChance = clampD(c.getDouble("wall-mix.stack-chance", 0.15));
        singleWall = c.getBoolean("single-wall.enabled", true);
        singleGapSeconds = Math.max(0, c.getDouble("single-wall.gap-seconds", 0.0));
        // owner 2026-12-15: one curve for wall difficulty and wall speed (WALL_ALGORITHM.md). Defaults = WallCurve.defaults().
        WallCurve d = WallCurve.defaults();
        double rampSeconds = c.getDouble("difficulty.ramp-seconds", d.rampSeconds);
        curve = new WallCurve(
                rampSeconds,
                c.getDouble("difficulty.curve-power", d.power),
                c.getDouble("difficulty.start-rating", d.startRating),
                c.getDouble("difficulty.end-rating", d.endRating),
                c.getDouble("difficulty.spread", d.spread),
                c.getDouble("difficulty.long-shot", d.longShot),
                c.getDouble("difficulty.speed-relief", d.speedRelief),
                c.getDouble("difficulty.repeat-penalty", d.repeatPenalty),
                c.getInt("difficulty.repeat-memory", d.repeatMemory),
                c.getBoolean("speed-ramp.enabled", true),
                c.getDouble("speed-ramp.start-blocks-per-second", d.speedStart),
                c.getDouble("speed-ramp.end-blocks-per-second", d.speedEnd),
                c.getDouble("speed-ramp.increase-per-second", d.afterRampPerSecond),   // owner 2026-12-15: now only after the ramp
                c.getDouble("speed-ramp.max-blocks-per-second", d.speedMax));
        unratedRating = Math.max(1, Math.min(10, c.getDouble("difficulty.unrated-rating", 6.0)));

        wallSets.clear();
        for (String s : c.getStringList("wall-sets")) wallSets.add(s.toLowerCase(Locale.ROOT));
        if (!c.contains("wall-sets")) wallSets.addAll(WallPatterns.DEFAULT_SETS);
        // owner 2026-12-15: one pool from every listed set; walls nobody can pass on the full deck (Classic D7) are left out
        List<WallPatterns.Pattern> pool = new ArrayList<>();
        List<String> dropped = new ArrayList<>();
        for (WallPatterns.Pattern p : WallPatterns.inSets(wallSets)) {
            if (WallPatterns.passableOnDeck(p)) pool.add(p);
            else dropped.add(p.name());
        }
        wallPool = pool;
        wallRatings = WallPicker.loadRatings();
        List<String> unrated = WallPicker.unrated(pool, wallRatings);
        if (!unrated.isEmpty()) plugin.getLogger().warning("Hole in the Wall: " + unrated.size() + " walls have no rating in wall_ratings.yml"
                + " and count as " + unratedRating + ": " + unrated);
        // the wall pool this server really uses (check in the console if the walls feel repetitive)
        plugin.getLogger().info("Hole in the Wall walls: sets " + wallSets + " -> " + pool.size() + " walls"
                + (dropped.isEmpty() ? "" : " (left out, no passable lane: " + dropped + ")")
                + "; target rating " + curve.startRating + " -> " + curve.endRating + " over " + (int) curve.rampSeconds + " s");

        typeCaps = c.getBoolean("visuals.type-caps", false);
        announceIncoming = c.getBoolean("visuals.announce-incoming", false);
        sideswipeHint = c.getBoolean("visuals.sideswipe-hint", false);
        multiWallWarning = c.getBoolean("visuals.multi-wall-warning", true);
        multiWallLaunchCue = c.getBoolean("visuals.multi-wall-launch-cue", true);
        ghostPlayers = c.getBoolean("players.ghosts", false);
        invisiblePlayers = c.getBoolean("players.invisible", true);
        // a glowing outline would show the whole body of an invisible player
        glowPlayers = !invisiblePlayers && c.getBoolean("players.glow", true);

        perElimPoints = Math.max(0, c.getInt("coins.outlive", 2));
        wallCoins = Math.max(0, c.getInt("coins.wall", 2));
        fieldRef = Math.max(0, c.getInt("coins.field-reference", 0));
        List<Integer> pb = c.getIntegerList("coins.placement");
        placementBonus = pb.isEmpty() ? new int[]{100, 70, 30} : pb.stream().mapToInt(Integer::intValue).toArray();
    }

    private int[] intList(FileConfiguration c, String path) {
        if (!c.contains(path)) return null;
        List<Integer> l = c.getIntegerList(path);
        int[] a = new int[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = Math.max(0, l.get(i));
        Arrays.sort(a);
        return a;
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
    private static double clampD(double v) { return Math.max(0, Math.min(1, v)); }

    // ------------------------------------------------------------------ McmGame

    boolean isRunning() { return state != State.IDLE; }
    Arena arena() { return arena; }

    @Override public String id() { return "hitw"; }
    @Override public String displayName() { return "Hole in the Wall"; }
    @Override public Material icon() { return Material.LIME_CONCRETE; }
    @Override public String description() { return "Dodge walls by slipping through their holes. Last one standing wins."; }
    @Override public boolean useCoreScoreboard() { return true; }

    @Override
    public void start(McmGameContext context) {
        if (state != State.IDLE) stop();
        this.ctx = context;
        this.finished = false;
        resetFields();
        try {
            plugin.reloadConfig();
            loadConfig();
        } catch (Throwable t) {
            plugin.getLogger().warning("Hole in the Wall: bad config, using the MCC defaults: " + t);
            steps = DEFAULT_STEPS;
        }
        round = 1;
        resultRounds.clear();
        if (guard == null) guard = new SpectatorGuard(plugin, this::spectatorZone);

        World w = arena.ensureWorld();
        if (w == null) {
            plugin.getLogger().severe("Could not create world " + Arena.WORLD_NAME);
            finishNow("World could not be created");
            return;
        }
        arena.clear();
        arena.build();
        HitwEdit.applyOverlay(plugin, w);   // saved Map Edit overlay (core /mcm mapedit)

        // spawn spots: MCC has no team pads, everyone stands on the deck; teams are grouped around the ring
        Map<String, List<Player>> sides = context.sides();
        List<List<Player>> groups = new ArrayList<>();
        Set<UUID> placed = new HashSet<>();
        for (Map.Entry<String, List<Player>> e : sides.entrySet()) {
            List<Player> g = new ArrayList<>();
            if (e.getValue() != null) for (Player p : e.getValue()) if (p != null && p.isOnline() && placed.add(p.getUniqueId())) g.add(p);
            if (!g.isEmpty()) groups.add(g);
        }
        for (Player p : new ArrayList<>(context.participants())) if (placed.add(p.getUniqueId())) groups.add(List.of(p));
        List<int[]> cells = arena.spawnCells();
        int total = 0;
        for (List<Player> g : groups) total += g.size();
        int k = 0;
        for (List<Player> g : groups) {
            for (Player p : g) {
                int[] cell = cells.get((int) ((long) k * cells.size() / Math.max(1, total)) % cells.size());
                k++;
                spawns.put(p.getUniqueId(), spawnAt(w, cell, k));
            }
        }

        for (Player p : new ArrayList<>(context.participants())) {
            Location loc = spawns.get(p.getUniqueId());
            if (loc == null) continue;
            participants.add(p.getUniqueId());
            names.put(p.getUniqueId(), coloredName(p));
        }

        context.broadcast("§a§lHole in the Wall §7- " + rounds + " rounds" + (roundSeconds > 0 ? " of " + fmt(roundSeconds) : ", last team standing wins each") + ". Slip through the holes in the walls (some need a jump!) or get pushed off the platform.");
        StringBuilder top = new StringBuilder();
        for (int i = 0; i < placementBonus.length; i++) top.append(i == 0 ? "" : "/").append(placementBonus[i]);
        context.broadcast("§7Coins: §6+" + perElimPoints + "§7 every time a player falls while you stand, §6+" + wallCoins
                + "§7 per wall survived. Each round's top " + placementBonus.length + ": §6" + top + "§7.");
        StringBuilder typeList = new StringBuilder();
        for (WallType t : enabledTypes) {
            if (!t.unlockable()) continue;
            if (typeList.length() > 0) typeList.append("§7, ");
            typeList.append(t.color).append(t.label);
        }
        if (typeList.length() > 0 || enabledTypes.contains(WallType.SIKE)) context.broadcast("§7Wall types this game: §aStandard" + (enabledTypes.contains(WallType.SIKE) ? "§7, §aSike" : "")
                + (typeList.length() > 0 ? "§7, then new types join during each round: " + typeList : "") + "§7.");

        startRoundSetup(true);
        loopTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    private static String fmt(int sec) {
        return sec % 60 == 0 ? (sec / 60) + ":00" : String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60);
    }

    private Location spawnAt(World w, int[] cell, int salt) {
        double px = cell[0] + 0.3 + 0.4 * ((salt * 37 % 10) / 10.0), pz = cell[1] + 0.3 + 0.4 * ((salt * 53 % 10) / 10.0);
        Location loc = new Location(w, px, Arena.FLOOR_Y + 1, pz);
        Vector look = new Vector(-px, 0, -pz);
        loc.setDirection(look.lengthSquared() < 0.01 ? new Vector(0, 0, 1) : look);
        return loc;
    }

    /** Everyone who has a spawn spot and is online back on the full platform, countdown running. */
    private void startRoundSetup(boolean firstRound) {
        walls.clear();
        renderWalls();
        clearGhosts();
        eliminations.clear();
        dodged.clear();
        vengefulTargets.clear();
        alive.clear();
        elapsedTicks = 0;
        stepIdx = 0;
        pendingNew = null;
        if (!firstRound) {
            arena.clear();
            arena.build();
            HitwEdit.applyOverlay(plugin, arena.world());
        }
        for (UUID id : spawns.keySet()) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline() || ctx == null || !ctx.participants().contains(p)) continue;
            alive.add(id);
            preparePlayer(p);
            p.teleport(spawns.get(id));
            p.setFallDistance(0);
        }
        initialCount = alive.size();
        teamsAtStart = aliveTeams();
        syncPlayerLooks();
        pickUnlockOrder();
        state = State.COUNTDOWN;
        countdownTicks = FastTest.secs(countdownSeconds) * 20;
        ctx.setTimer(FastTest.secs(countdownSeconds), FastTest.secs(countdownSeconds) + (firstRound ? 0 : FastTest.secs(breakSeconds)),
                firstRound ? McmGameContext.GAME_STARTING_IN : McmGameContext.NEXT_ROUND_IN);
        updateSidebar();
    }

    @Override
    public void stop() {
        cancelTasks();
        boolean wasRunning = state != State.IDLE;
        state = State.IDLE;
        walls.clear();
        if (wasRunning) {
            renderWalls();
            clearItems();
            clearGhosts();
            clearGlow();
            arena.clear();
        }
        rendered.clear();
        ctx = null;
    }

    // ------------------------------------------------------------------ main loop

    private void tick() {
        if (ctx == null || state == State.IDLE || state == State.ENDING || state == State.BREAK) return;
        World w = arena.world();
        if (w == null) { endRound("Arena world unloaded"); return; }

        refreshAlive();
        if (Bukkit.getCurrentTick() % 5 == 0) syncPlayerLooks();
        maskEquipment();

        if (state == State.COUNTDOWN) {
            // keep people on the platform while counting down
            for (UUID id : new ArrayList<>(alive)) {
                Player p = Bukkit.getPlayer(id);
                if (p != null && (p.getWorld() != w || p.getLocation().getY() < Arena.FLOOR_Y - 4)) {
                    Location s = spawns.get(id);
                    if (s != null) { p.teleport(s); p.setFallDistance(0); }
                }
            }
            if (countdownTicks % 20 == 0) {
                int sec = countdownTicks / 20;
                if (sec > 0) {
                    ctx.setTimer(sec, FastTest.secs(countdownSeconds) + (round <= 1 ? 0 : FastTest.secs(breakSeconds)),
                            round <= 1 ? McmGameContext.GAME_STARTING_IN : McmGameContext.NEXT_ROUND_IN);
                    McmFx.countdownTitle(audience(), "Starting in", sec);   // MCC: "Starting in 10"
                    // FX audit 2026-12-15: MCC's own countdown tick (mcc.countdown) for the last three numbers, like McmFx.countdown
                    List<Player> plainTick = sec <= 3 ? McmFx.packSound(audience(), "mcc.countdown", 1f, 1f) : audience();
                    for (Player tp : plainTick) tp.playSound(tp.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.2f);
                }
            }
            if (alive.isEmpty()) { endRound("Everyone left"); return; }
            if (--countdownTicks <= 0) beginPlay();
            return;
        }

        // ---- PLAYING
        elapsedTicks++;

        // falls
        for (UUID id : new ArrayList<>(alive)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            if (p.getWorld() != w || p.getLocation().getY() < Arena.ELIM_Y) eliminate(p, true);
        }
        if (checkEnd()) return;

        int sec = elapsedTicks / 20;
        boolean onSecond = elapsedTicks % 20 == 0;
        if (onSecond) {
            if (roundSeconds > 0 && sec >= roundSeconds) { endRound("Time is up"); return; }
            scheduledEvents(sec);
        }

        // launches
        if (singleWall) {
            // owner 2026-12-07: never two walls at once - wait until the last wall is gone, then a short gap
            // owner 2026-12-07 (MCC footage): the next wall launches as soon as the last one is fully past the platform,
            // not when it disappears
            boolean clear = true;
            for (Wall x : walls) if (!x.removed && x.progress < Wall.EXIT) { clear = false; break; }
            if (clear && --launchCooldown <= 0) {
                spawnWave();
                launchCooldown = Math.max(1, (int) Math.round(singleGapSeconds * 20));
            }
        } else if (--launchCooldown <= 0 && walls.size() < 8) {
            spawnWave();
            Step st = step();
            launchCooldown = Math.max(10, (int) Math.round(st.gap() * 20 * (0.9 + 0.2 * rnd.nextDouble())));
        }

        // walls
        for (Wall wall : new ArrayList<>(walls)) {
            wall.tick(this);
            if (state != State.PLAYING) return; // round ended inside a callback
        }
        Iterator<Wall> it = walls.iterator();
        while (it.hasNext()) {
            Wall wall = it.next();
            if (!wall.removed) continue;
            it.remove();
            if (wall.reached && !wall.counted) {
                wall.counted = true;
                for (UUID id : alive) dodged.merge(id, 1, Integer::sum);   // MCC: 2 coins per wall survived
            }
        }
        renderWalls();

        if (onSecond) {
            showRoundTimer(sec);
            updateSidebar();
        }
    }

    private void beginPlay() {
        state = State.PLAYING;
        elapsedTicks = 0;
        roundWalls = 0;
        curResultRound = recordRound(null);
        launchCooldown = 20;
        stepIdx = 0;
        announcedUnlocks = 0;
        warnedDouble = false;
        warnedTriple = false;
        for (Player p : audience()) p.clearTitle();   // MCC shows no GO! title (ANIMATIONS C5)
        // FX audit 2026-12-15: MCC's release cue (mcc.go) instead of the vanilla level-up
        for (Player gp : McmFx.packSound(audience(), "mcc.go", 1f, 1f)) gp.playSound(gp.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
        checkMultiWallUnlock();
        showRoundTimer(0);
        updateSidebar();
    }

    /** Top bar: TIME LEFT with a round limit; with none (owner 2026-12-01) the current difficulty instead of a clock. */
    private void showRoundTimer(int sec) {
        if (roundSeconds > 0) { ctx.setTimer(Math.max(0, roundSeconds - sec), roundSeconds, McmGameContext.TIME_LEFT); return; }
        // owner 2026-12-07: a clock in the top bar (time survived this round)
        ctx.setTimer(sec, Math.max(1, sec), "TIME");
    }

    /** Current wall speed in blocks per second (owner 2026-12-15: from the same curve as the wall difficulty). */
    double liveBps() {
        return curve.speed(elapsedTicks / 20.0);
    }

    /** Ticks per block for every moving wall right now, or -1 outside play (the wall's own launch speed). */
    double liveInterval() {
        if (state != State.PLAYING) return -1;
        return 20.0 / liveBps();
    }

    /** Current difficulty step for this second of the round. */
    private Step step() { return steps.get(Math.min(stepIdx, steps.size() - 1)); }

    /** MCC's timed events: difficulty steps (with their chat lines), new wall types, platform shrinks. */
    private void scheduledEvents(int sec) {
        // difficulty step
        while (stepIdx + 1 < steps.size() && sec >= steps.get(stepIdx + 1).at()) stepIdx++;   // multi-wall chances only
        // owner 2026-12-15: "Wall difficulty increased!" each time the target rating passes a whole point
        int whole = (int) Math.floor(curve.rawTarget(sec) + 1e-9);
        if (sec == 0) announcedDifficulty = whole;
        else if (whole > announcedDifficulty) {
            announcedDifficulty = whole;
            alert("Wall difficulty increased!", McmGameContext.BANNER_DIFFICULTY, "WALL DIFFICULTY\nINCREASED!");
            if (debugWalls) plugin.getLogger().info("[walls] " + fmt(sec) + " difficulty " + difficultyName()
                    + String.format(Locale.ROOT, " (target %.2f, %.1f blocks/s)", curve.target(sec), liveBps()));
        }
        checkMultiWallUnlock();
        if (curve.speedRamp) {
            if (sec == 0) nextSpeedAlertBps = Math.floor(curve.speedStart) + 2;
            if (liveBps() >= nextSpeedAlertBps && liveBps() < curve.speedMax + 0.001) {
                alert("Wall speed increased! (" + (int) Math.floor(liveBps()) + " blocks/s)", McmGameContext.BANNER_SPEED, "WALL SPEED\nINCREASED!");
                nextSpeedAlertBps += 2;
            }
        }
        // platform shrink: MCC turns the floor red with "Platform shrinking!", then it goes
        for (int s : shrinkSeconds) {
            if (sec == s && arena.stage() < arena.maxStage()) {
                alert("Platform shrinking!", McmGameContext.BANNER_SHRINK, "PLATFORM\nSHRINKING!");
                arena.warnShrink();
                soundAll(Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.5f);
                if (shrinkWarnSeconds == 0) doShrink();
            } else if (shrinkWarnSeconds > 0 && sec == s + shrinkWarnSeconds) {
                doShrink();
            }
        }
        // new wall type
        while (announcedUnlocks < unlockOrder.size() && announcedUnlocks < unlockSeconds.length && sec >= unlockSeconds[announcedUnlocks]) {
            WallType t = unlockOrder.get(announcedUnlocks++);
            pendingNew = t;
            // MCC: big aqua "Wall Type appearing:" with the type name under it; chat "New Wall Type!" + its description
            titleAll("§b" + "Wall Type appearing:", "§f" + t.label, 5, 50, 10);
            ctx.broadcast("§a[▣] New Wall Type!");
            ctx.broadcast("§7  ↳ §f" + t.label + "§7: " + t.description);
            soundAll(Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.6f);
        }
    }

    /**
     * Owner 2026-12-03 (house rule, config visuals.multi-wall-warning): the first time in a round that two walls at once
     * (then three) can come, a title, a sound and a chat line say so.
     */
    private void checkMultiWallUnlock() {
        if (!multiWallWarning || ctx == null || singleWall) return;
        Step st = step();
        if (!warnedDouble && st.dbl() > 0) {
            warnedDouble = true;
            ctx.banner(audience(), McmGameContext.BANNER_WALL, "DOUBLE\nWALLS!");   // owner 2026-12-16: MCC event banner (was a title)
            ctx.broadcast("§c⚠ Double walls! §fFrom now on two walls can come at once, from two sides.");
            soundAll(Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.3f);
        }
        if (!warnedTriple && st.dbl() > 0 && st.triple() > 0) {
            warnedTriple = true;
            ctx.banner(audience(), McmGameContext.BANNER_WALL, "TRIPLE\nWALLS!");   // owner 2026-12-16: MCC event banner (was a title)
            ctx.broadcast("§4⚠ Triple walls! §fFrom now on three walls can come at once, from three sides.");
            soundAll(Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 0.9f);
        }
    }

    /**
     * A side seen from a player: the wall comes from the side of the platform at (dx, dz) from the centre (one of them 0,
     * the other +-1). Returns e.g. "← LEFT", from where the player looks.
     */
    private static String relSide(Player p, int dx, int dz) {
        double yaw = Math.toRadians(p.getLocation().getYaw());
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        double dot = dx * fx + dz * fz, right = dx * -fz + dz * fx;
        return Math.abs(dot) >= Math.abs(right) ? (dot > 0 ? "↑ FRONT" : "↓ BEHIND") : (right > 0 ? "→ RIGHT" : "← LEFT");
    }

    /** Owner 2026-12-03 (config visuals.multi-wall-launch-cue): "2 WALLS: ← LEFT (West) + ↑ FRONT (North)" on the action bar. */
    private void multiWallCue(List<Wall> launched) {
        if (!multiWallLaunchCue || launched.size() < 2) return;
        for (Player p : audience()) {
            StringBuilder sb = new StringBuilder("§c§l" + launched.size() + " WALLS: ");
            for (int i = 0; i < launched.size(); i++) {
                Wall wl = launched.get(i);
                int dx = wl.axisX ? -wl.dir : 0, dz = wl.axisX ? 0 : -wl.dir;   // centre -> the side it comes from
                if (i > 0) sb.append(" §7+ ");
                sb.append("§f").append(relSide(p, dx, dz)).append(" §7(").append(wl.fromName()).append(")");
            }
            McmFx.actionBar(p, LEGACY.deserialize(sb.toString()));
        }
        soundAll(Sound.BLOCK_NOTE_BLOCK_PLING, 0.9f, 0.7f);
    }

    private void doShrink() {
        if (arena.stage() >= arena.maxStage()) return;
        arena.shrink();
        soundAll(Sound.BLOCK_GLASS_BREAK, 1f, 0.6f);
    }

    /**
     * MCC's red warning line (chat "⚠ Wall speed increased!" etc.) and, owner 2026-12-16 (refs images/88, 89), MCC's event
     * banner at the top (icon box + red two-line text; was a red action bar).
     */
    private void alert(String text, String icon, String banner) {
        ctx.broadcast("§c⚠ " + text);
        ctx.banner(audience(), icon, banner);
        soundAll(Sound.BLOCK_NOTE_BLOCK_BIT, 0.8f, 0.7f);
    }

    int platformStage() { return arena.stage(); }

    boolean[] floorLanes(boolean axisX) { return arena.floorLanes(axisX); }

    /** Sike: is a real wall on the platform right now? */
    boolean otherWallOnPlatform(Wall me) {
        for (Wall x : walls) if (x != me && !x.removed && x.onPlatform()) return true;
        return false;
    }

    // ------------------------------------------------------------------ waves & walls

    private void spawnWave() {
        Step st = step();
        int count = 1;
        if (!singleWall && rnd.nextDouble() < st.dbl()) count = rnd.nextDouble() < st.triple() ? 3 : 2;
        count = Math.min(count, 8 - walls.size());
        if (count <= 0) return;

        // free sides: {axisX ? 1 : 0, dir}; a Sandwich takes both ends of one axis
        List<int[]> dirs = new ArrayList<>(List.of(new int[]{1, 1}, new int[]{1, -1}, new int[]{0, 1}, new int[]{0, -1}));
        Collections.shuffle(dirs, rnd);
        // a wall still leaving the platform blocks its own lane both ways: never launch into its path
        for (Wall x : walls) {
            if (x.removed) continue;
            int ax = x.axisX ? 1 : 0;
            dirs.removeIf(o -> o[0] == ax);
        }
        if (dirs.isEmpty()) return;
        Wall.Wave wave = new Wall.Wave();
        StringBuilder announce = new StringBuilder();
        // owner 2026-12-15: one weighted picker for the whole game, aimed at this moment's target rating
        if (picker == null) {
            long seed = rnd.nextLong();
            picker = new WallPicker(wallPool.isEmpty() ? WallPatterns.ALL : wallPool, wallRatings, unratedRating, curve,
                    new Random(seed));
            if (debugWalls) plugin.getLogger().info("[walls] picker seed " + seed + ", " + picker.size() + " walls");
        }
        picker.setTime(elapsedTicks / 20.0);
        WallPatterns.Source pool = picker;
        int interval = Math.max(1, (int) Math.round(20.0 / liveBps()));   // ticks per block at launch
        List<Wall> launched = new ArrayList<>();
        int made = 0;
        for (int i = 0; i < count && !dirs.isEmpty(); i++) {
            int[] d = dirs.remove(0);
            EnumSet<WallType> types = rollTypes(count > 1 || singleWall);   // single-wall mode: never a Sandwich (two walls)
            // extra walls of a wave come close behind the first (0 - 4 cells later)
            int delay = made == 0 ? 0 : rnd.nextInt(interval * 4 + 1);
            int[] partner = null;
            if (types.contains(WallType.SANDWICH)) {
                for (int[] o : dirs) if (o[0] == d[0] && o[1] == -d[1]) { partner = o; break; }
                if (partner == null || walls.size() + made + 2 > 8) types = EnumSet.of(WallType.STANDARD);
                else dirs.remove(partner);
            }
            Wall wall = new Wall(d[0] == 1, d[1], types, interval, pool, arena.floorLanes(d[0] == 1), delay, wave, rnd);
            addWall(wall);
            launched.add(wall);
            made++;
            if (partner != null) {
                Wall other = new Wall(partner[0] == 1, partner[1], EnumSet.copyOf(types), interval, pool,
                        arena.floorLanes(partner[0] == 1), delay, wave, rnd);
                addWall(other);
                launched.add(other);
                made++;
            }
            if (announce.length() > 0) announce.append("§7, ");
            announce.append(wall.label()).append(" §7from the §f").append(partner != null ? "both sides" : wall.fromName());
        }
        if (announceIncoming && (launched.size() < 2 || !multiWallLaunchCue)) actionBarAll("§e⚠ " + announce);
        multiWallCue(launched);
        soundAll(Sound.BLOCK_PISTON_EXTEND, 0.8f, 0.7f);
    }

    private void addWall(Wall wall) {
        walls.add(wall);
        roundWalls++;
        wall.wave.remaining++;
        logWall(wall);
    }

    /**
     * Types of one wall. A type that was just announced comes first (MCC shows the new type straight away); otherwise
     * plain Standard, a Sike (if on), or one of this round's unlocked types, sometimes with a movement type stacked on.
     */
    private EnumSet<WallType> rollTypes(boolean partOfMulti) {
        List<WallType> pool = new ArrayList<>();
        for (int i = 0; i < announcedUnlocks && i < unlockOrder.size(); i++) pool.add(unlockOrder.get(i));
        if (partOfMulti) pool.remove(WallType.SANDWICH);
        WallType first = null;
        if (pendingNew != null && (!partOfMulti || pendingNew != WallType.SANDWICH)) {
            first = pendingNew;
            pendingNew = null;
        } else if (enabledTypes.contains(WallType.SIKE) && rnd.nextDouble() < sikeChance) {
            return EnumSet.of(WallType.SIKE);
        } else if (!pool.isEmpty() && rnd.nextDouble() < specialChance) {
            first = pool.get(rnd.nextInt(pool.size()));
        }
        if (first == null) return EnumSet.of(WallType.STANDARD);
        EnumSet<WallType> set = EnumSet.of(first);
        if (rnd.nextDouble() < stackChance) {
            List<WallType> second = new ArrayList<>();
            for (WallType t : pool) if (t != first && t.stackable()) second.add(t);
            if (!second.isEmpty()) set.add(second.get(rnd.nextInt(second.size())));
        }
        return set;
    }

    /** This round's new wall types: a random pick of the enabled types, one per {@code schedule.new-wall-type-seconds}. */
    private void pickUnlockOrder() {
        unlockOrder.clear();
        announcedUnlocks = 0;
        List<WallType> left = new ArrayList<>();
        for (WallType t : enabledTypes) if (t.unlockable()) left.add(t);
        Collections.shuffle(left, rnd);
        for (int i = 0; i < unlockSeconds.length && i < left.size(); i++) unlockOrder.add(left.get(i));
    }

    /** MCC-style difficulty name for this moment of the round (owner 2026-12-15: from the difficulty curve). */
    private String difficultyName() {
        return curve.name(elapsedTicks / 20.0);
    }

    private void logWall(Wall wall) {
        if (!debugWalls) return;
        StringBuilder t = new StringBuilder();
        for (WallType x : wall.types) { if (t.length() > 0) t.append('+'); t.append(x.name()); }
        double r = picker == null ? Double.NaN : picker.rating(wall.patternName.replace("+door", ""));
        plugin.getLogger().info("[walls] " + wall.patternName + String.format(Locale.ROOT, " (rating %.0f, target %.2f) ", r,
                picker == null ? Double.NaN : picker.target()) + t + " from " + wall.fromName()
                + String.format(Locale.ROOT, " speed=%.1f blocks/s", liveBps()) + " step=" + difficultyName());
    }

    /** Vengeful walls follow one living player: picked at random when it first looks. */
    private final Map<Wall, UUID> vengefulTargets = new IdentityHashMap<>();

    double vengefulTarget(Wall wall) {
        World w = arena.world();
        if (w == null || alive.isEmpty()) return Double.NaN;
        UUID id = vengefulTargets.get(wall);
        Player p = id == null ? null : Bukkit.getPlayer(id);
        if (p == null || !alive.contains(id)) {
            List<UUID> ids = new ArrayList<>(alive);
            id = ids.get(rnd.nextInt(ids.size()));
            vengefulTargets.put(wall, id);
            p = Bukkit.getPlayer(id);
            if (p == null) return Double.NaN;
        }
        Location l = p.getLocation();
        return wall.axisX ? l.getZ() : l.getX();
    }

    /** Called by a wall after each single-cell step: push anyone it runs into. */
    void onWallStep(Wall wall, int moveDir) {
        if (!wall.whooshed && moveDir == wall.dir && wall.progress == Wall.ENTRY) {
            // owner 2026-12-15: MCC-style wall-pass whoosh (pack event mcc.hole_in_the_wall.wall_pass; players without the pack hear nothing new)
            wall.whooshed = true;
            McmFx.packSound(audience(), "mcc.hole_in_the_wall.wall_pass", 0.55f, 0.92f + rnd.nextFloat() * 0.16f);
        }
        if (moveDir == wall.dir && wall.progress == Wall.EXIT) wall.wave.crossed = true;
        if (wall.progress < Wall.ENTRY - 2 || wall.progress > Wall.EXIT + 1) return;
        int pos = wall.pos();
        World w = arena.world();
        if (w == null) return;
        final double eps = 0.08;
        for (UUID id : new ArrayList<>(alive)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || p.getWorld() != w) continue;
            BoundingBox bb = p.getBoundingBox();
            double aMin = wall.axisX ? bb.getMinX() : bb.getMinZ();
            double aMax = wall.axisX ? bb.getMaxX() : bb.getMaxZ();
            if (aMax - eps <= pos || aMin + eps >= pos + 1) continue;
            double lMin = wall.axisX ? bb.getMinZ() : bb.getMinX();
            double lMax = wall.axisX ? bb.getMaxZ() : bb.getMaxX();
            int laMin = (int) Math.floor(lMin + eps), laMax = (int) Math.floor(lMax - eps);
            int rMin = (int) Math.floor(bb.getMinY() - Arena.WALL_Y + eps);
            int rMax = (int) Math.floor(bb.getMaxY() - Arena.WALL_Y - eps);
            if (rMax < 0 || rMin >= Arena.WALL_H) continue;
            rMin = Math.max(0, rMin);
            rMax = Math.min(Arena.WALL_H - 1, rMax);
            boolean hit = false;
            for (int la = laMin; la <= laMax && !hit; la++) {
                int idx = la + Arena.LANE_OFF;
                if (idx < 0 || idx >= Wall.LANES) continue;
                for (int r = rMin; r <= rMax; r++) if (wall.solid(idx, r)) { hit = true; break; }
            }
            if (!hit) continue;
            push(p, wall, pos, bb, moveDir);
        }
    }

    private void push(Player p, Wall wall, int pos, BoundingBox bb, int moveDir) {
        Location l = p.getLocation();
        double halfW = (wall.axisX ? bb.getWidthX() : bb.getWidthZ()) / 2.0;
        double target = moveDir > 0 ? pos + 1 + halfW + 0.02 : pos - halfW - 0.02;
        if (wall.axisX) l.setX(target); else l.setZ(target);
        p.teleport(l);
        Vector v = wall.axisX ? new Vector(moveDir * 0.45, 0.12, 0) : new Vector(0, 0.12, moveDir * 0.45);
        p.setVelocity(v);
        p.setFallDistance(0);
        p.playSound(p.getLocation(), Sound.ENTITY_SLIME_SQUISH, 0.7f, 0.8f);
    }

    /** Sound / particle cues for special walls (MCC shows no text for these; only the optional hints below). */
    void wallEvent(Wall wall, String what) {
        World w = arena.world();
        if (w == null) return;
        int pos = wall.pos();
        Location c = wall.axisX ? new Location(w, pos + 0.5, Arena.WALL_Y + 2, 0) : new Location(w, 0, Arena.WALL_Y + 2, pos + 0.5);
        double sx = wall.axisX ? 0.3 : 4, sz = wall.axisX ? 4 : 0.3;
        switch (what) {
            case "sike" -> {
                w.spawnParticle(Particle.CLOUD, c, 60, sx, 1.2, sz, 0.02);
                w.playSound(c, Sound.ENTITY_CHICKEN_EGG, 1.5f, 0.6f);
            }
            case "sike-stop" -> w.playSound(c, Sound.BLOCK_PISTON_CONTRACT, 1.2f, 1.2f);
            case "sike-go" -> w.playSound(c, Sound.BLOCK_PISTON_EXTEND, 1.2f, 1.2f);
            case "ender" -> {
                w.spawnParticle(Particle.PORTAL, c, 120, sx, 1.2, sz, 0.3);
                w.playSound(c, Sound.ENTITY_ENDERMAN_TELEPORT, 1.5f, 0.8f);
            }
            case "warp" -> w.playSound(c, Sound.ENTITY_ENDERMAN_TELEPORT, 1.2f, 1.6f);
            case "morph" -> w.playSound(c, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 2f, 0.6f);
            case "trick" -> {
                w.spawnParticle(Particle.BLOCK, c, 160, sx, 1.2, sz, 0.1, Material.SLIME_BLOCK.createBlockData());
                w.playSound(c, Sound.BLOCK_GLASS_BREAK, 1.6f, 0.7f);
            }
            case "sideswipe-from" -> w.spawnParticle(Particle.SWEEP_ATTACK, c, 12, sx, 1, sz, 0);
            case "sideswipe" -> {
                w.spawnParticle(Particle.SWEEP_ATTACK, c, 12, sx, 1, sz, 0);
                w.playSound(c, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 2f, 0.6f);
                if (sideswipeHint) {
                    // owner 2026-12-01 (switch visuals.sideswipe-hint): where it swung round to, relative to where you look
                    int dx = wall.axisX ? -wall.dir : 0, dz = wall.axisX ? 0 : -wall.dir;
                    for (Player p : audience()) {
                        double yaw = Math.toRadians(p.getLocation().getYaw());
                        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
                        double dot = dx * fx + dz * fz, right = dx * -fz + dz * fx;
                        String where = Math.abs(dot) >= Math.abs(right) ? (dot > 0 ? "§f↑ in FRONT of you" : "§f↓ BEHIND you")
                                : (right > 0 ? "§f→ your RIGHT" : "§f← your LEFT");
                        McmFx.title(p, Title.title(LEGACY.deserialize("§9§lSIDESWIPE"), LEGACY.deserialize(where + " §7(" + wall.fromName() + ")"),
                                Title.Times.times(Duration.ZERO, Duration.ofMillis(1500), Duration.ofMillis(400))));
                    }
                }
            }
            case "sandwich" -> w.playSound(c, Sound.BLOCK_PISTON_EXTEND, 1.5f, 1.4f);
            case "dance" -> w.playSound(c, Sound.BLOCK_NOTE_BLOCK_BELL, 1.5f, 0.8f);
            case "frozen" -> w.playSound(c, Sound.BLOCK_GLASS_BREAK, 1.2f, 1.6f);
            case "returning" -> w.playSound(c, Sound.BLOCK_PISTON_CONTRACT, 1.5f, 0.6f);
            default -> { }
        }
    }

    /** Place / remove wall blocks to match the current wall positions (diff against what is in the world). */
    private void renderWalls() {
        World w = arena.world();
        Map<Long, BlockData> want = new HashMap<>();
        for (Wall wall : walls) {
            if (wall.removed || wall.progress < 0 || wall.progress >= Wall.TOTAL) continue;
            int pos = wall.pos();
            WallType capType = typeCaps ? wall.capType() : null;
            BlockData cap = capType == null ? PISTON_UP : capType.capMaterial.createBlockData();
            for (int li = 0; li < Wall.LANES; li++) {
                int lat = li - Arena.LANE_OFF;
                for (int r = 0; r < Arena.WALL_H; r++) {
                    byte c = wall.cells[li][r];
                    BlockData bd = switch (c) {
                        case Wall.SOLID -> SLIME;
                        case Wall.CAP -> cap;
                        // a ladder hangs on the side wall of its hole ('<' = the block at the lower lateral index)
                        case Wall.LADDER_L -> ladder(wall.axisX ? BlockFace.SOUTH : BlockFace.EAST);
                        case Wall.LADDER_R -> ladder(wall.axisX ? BlockFace.NORTH : BlockFace.WEST);
                        default -> null;
                    };
                    if (bd == null) continue;
                    int x = wall.axisX ? pos : lat, z = wall.axisX ? lat : pos;
                    want.merge(key(x, Arena.WALL_Y + r, z), bd, (a, b) -> a.getMaterial() == Material.LADDER ? b : a);
                }
            }
        }
        if (w != null) {
            for (Map.Entry<Long, BlockData> e : rendered.entrySet()) {
                if (!want.containsKey(e.getKey())) setBlock(w, e.getKey(), AIR_DATA);
            }
            for (Map.Entry<Long, BlockData> e : want.entrySet()) {
                if (!e.getValue().equals(rendered.get(e.getKey()))) setBlock(w, e.getKey(), e.getValue());
            }
        }
        rendered = want;
    }

    private static final BlockData SLIME = Material.SLIME_BLOCK.createBlockData();
    private static final BlockData AIR_DATA = Material.AIR.createBlockData();
    private static final BlockData PISTON_UP = Material.PISTON.createBlockData(d -> ((Directional) d).setFacing(BlockFace.UP));
    private static final Map<BlockFace, BlockData> LADDERS = new EnumMap<>(BlockFace.class);

    private static BlockData ladder(BlockFace facing) {
        return LADDERS.computeIfAbsent(facing, f -> Material.LADDER.createBlockData(d -> ((Directional) d).setFacing(f)));
    }

    private static long key(int x, int y, int z) {
        return ((long) (x + 512) << 32) | ((long) (y & 0xFFF) << 16) | (long) (z + 512);
    }

    private static void setBlock(World w, long k, BlockData d) {
        int x = (int) (k >>> 32) - 512;
        int y = (int) ((k >>> 16) & 0xFFF);
        int z = (int) (k & 0xFFFF) - 512;
        w.getBlockAt(x, y, z).setBlockData(d, false);
    }

    // ------------------------------------------------------------------ players

    private void refreshAlive() {
        Set<UUID> online = new HashSet<>();
        for (Player p : ctx.participants()) online.add(p.getUniqueId());
        for (UUID id : new ArrayList<>(alive)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline() || !online.contains(id)) {
                alive.remove(id);
                eliminations.add(Map.entry(id, elapsedTicks));
                if (state == State.PLAYING && ctx != null)
                    ctx.broadcast(names.getOrDefault(id, "Someone") + " §7left the game.");
            }
        }
    }

    private static String ordinalOf(int n) {
        int m = n % 100;
        if (m >= 11 && m <= 13) return n + "th";
        return n + switch (n % 10) { case 1 -> "st"; case 2 -> "nd"; case 3 -> "rd"; default -> "th"; };
    }

    /** MCC-style joke death lines (MCC prints one per fall with the coins for everyone still standing). */
    private static final String[] DEATH_LINES = {
            "%s §7got yeeted by a moving wall.",
            "%s §7missed the Hole in the Wall!",
            "%s §7tried to play hole in the floor.",
            "%s §7didn't see that wall coming...",
            "%s §7got beaten by a wall - sad!",
            "%s §7didn't quite fit through the hole in the wall.",
            "%s §7bounced too much.",
            "%s §7tried to bounce back... and missed.",
            // FX audit 2026-12-15: more real MCC kill-feed lines (VOD frames 020525, 011252)
            "%s §7was too swole for the wall.",
            "%s §7is still falling to this day.",
            "%s §7didn't quite stick the landing."};

    private void eliminate(Player p, boolean award) {
        UUID id = p.getUniqueId();
        if (!alive.remove(id)) return;
        eliminations.add(Map.entry(id, elapsedTicks));
        unGhost(p);
        p.setGlowing(false);
        payDodges(id);
        Location spec = arena.spectatorPoint();
        SpectatorGuard.makeSpectator(p, spec.getWorld() != null ? spec : null);
        int remaining = alive.size();
        String name = names.getOrDefault(id, p.getName());
        // FX audit 2026-12-15: MCC's shared elimination sound (mcc.death) for the player who fell
        if (!McmFx.packSound(p, "mcc.death", 1f, 1f)) p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_HURT, 1f, 0.7f);
        ctx.broadcast("§7[☠] " + String.format(DEATH_LINES[rnd.nextInt(DEATH_LINES.length)], name));
        if (award && perElimPoints > 0) {
            double outlive = outliveCoins();   // owner 2026-12-15: MCC 2 x 39 / (players - 1)
            for (UUID other : new ArrayList<>(alive)) {
                if (Bukkit.getPlayer(other) == null) continue;
                ctx.addCoins(other, outlive, "Outlived " + p.getName());
            }
        }
        // MCC: "<Name>, you achieved 2nd Place!", "<Team> was eliminated.", "Only 3 players remain!"
        p.sendMessage(name + "§f, you achieved " + ordinalOf(remaining + 1) + " Place!");
        String team = ctx.teamOf(id);
        if (team != null) {
            boolean teamLeft = false;
            for (UUID o : alive) if (team.equals(ctx.teamOf(o))) { teamLeft = true; break; }
            if (!teamLeft) {
                ChatColor tc = ctx.teamColor(team);
                ctx.broadcast("§7[☠] " + (tc == null ? "§f" : tc.toString()) + team + " §7was eliminated.");
                // FX audit 2026-12-15: MCC tells the team itself "Your team was eliminated, you achieved Nth Place!" (frame 011316)
                Set<String> teamsLeft = new HashSet<>();
                for (UUID o : alive) { String ot = ctx.teamOf(o); teamsLeft.add(ot != null ? "T:" + ot : "P:" + o); }
                String teamPlace = ordinalOf(teamsLeft.size() + 1);
                for (UUID o : names.keySet()) {
                    if (o.equals(id) || !team.equals(ctx.teamOf(o))) continue;
                    Player mate = Bukkit.getPlayer(o);
                    if (mate != null) mate.sendMessage("§7[☠] §fYour team was eliminated, you achieved " + teamPlace + " Place!");
                }
                p.sendMessage("§7[☠] §fYour team was eliminated, you achieved " + teamPlace + " Place!");
            }
        }
        if (remaining >= 2 && remaining <= 5) ctx.broadcast("§e[☠] Only " + remaining + " players remain!");
    }

    /**
     * owner 2026-12-15: MCC's outlive coin is made for 40 players; each player sees N - 1 falls, so at N players it pays
     * (N - 1) / 39 of MCC. Scaled back: outlive x (field-reference - 1) / (players at the round start - 1).
     */
    private double outliveCoins() {
        if (fieldRef <= 1 || initialCount <= 1) return perElimPoints;
        return perElimPoints * (fieldRef - 1) / (double) (initialCount - 1);
    }

    /** Pays the walls dodged this round when you fall or the round ends. */
    private void payDodges(UUID id) {
        Integer n = dodged.remove(id);
        if (n == null || n <= 0 || wallCoins <= 0 || ctx == null) return;
        Player p = Bukkit.getPlayer(id);
        if (p == null) return;
        // owner 2026-12-13: only the core's "[+48] Dodged 4 walls" line; the extra "You received ... coins" line is gone
        ctx.addPoints(id, n * wallCoins, "Dodged " + n + " walls");
    }

    private int aliveTeams() {
        Set<String> keys = new HashSet<>();
        for (UUID id : alive) {
            String t = ctx == null ? null : ctx.teamOf(id);
            keys.add(t != null ? "T:" + t : "P:" + id);
        }
        return keys.size();
    }

    // ------------------------------------------------------------------ player looks

    private static final String GHOST_TEAM = "hitw_ghost";

    /**
     * MCC shows the living players normally with a glowing outline (config players.glow) and they pass through each
     * other (collision is off server-wide in TAB). The old see-through "ghost" look (invisible + a shared scoreboard
     * team that shows friendly invisibles) is config players.ghosts, off by default.
     */
    private void syncPlayerLooks() {
        if (glowPlayers) for (UUID id : alive) { Player p = Bukkit.getPlayer(id); if (p != null && !p.isGlowing()) p.setGlowing(true); }
        if (ghostPlayers || invisiblePlayers) syncGhosts();
    }

    private void syncGhosts() {
        List<String> ghostNames = new ArrayList<>();
        List<Player> living = new ArrayList<>();
        for (UUID id : alive) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline()) continue;
            living.add(p);
            ghostNames.add(p.getName());
            if (!p.hasPotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY))
                p.addPotionEffect(new PotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY,
                        PotionEffect.INFINITE_DURATION, 0, false, false, false));
        }
        // owner 2026-12-04 (players.invisible): fully invisible apart from the team boots; vanilla hides the name tag
        // of an invisible player. Only the old ghost look puts them on a team that sees each other see-through.
        // players.invisible wins over the old see-through ghost look (which showed bodies and name tags)
        if (!ghostPlayers || invisiblePlayers) {
            hideTeamTags(true);
            return;
        }
        org.bukkit.scoreboard.Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        for (Player v : living) {
            org.bukkit.scoreboard.Scoreboard sb = v.getScoreboard();
            if (sb == null || sb == main) continue;   // never touch the main scoreboard
            org.bukkit.scoreboard.Team t = sb.getTeam(GHOST_TEAM);
            if (t == null) {
                t = sb.registerNewTeam(GHOST_TEAM);
                t.setOption(org.bukkit.scoreboard.Team.Option.COLLISION_RULE, org.bukkit.scoreboard.Team.OptionStatus.NEVER);
                t.setCanSeeFriendlyInvisibles(true);
                t.setAllowFriendlyFire(false);
            }
            for (String n : ghostNames) if (!t.hasEntry(n)) t.addEntry(n);
            for (String n : new ArrayList<>(t.getEntries())) if (!ghostNames.contains(n)) t.removeEntry(n);
        }
    }

    /**
     * Owner 2026-12-04: the core's name-tag teams (mcmn_*) let teammates see each other see-through and read the name
     * tag; while players are invisible, nobody sees anyone's body or tag. {@code hide=false} puts the defaults back.
     */
    /** Non-core teams whose see-invisibles / name-tag options {@link #hideTeamTags} changed (put back afterwards). */
    private final Set<String> tagTeamsTouched = new HashSet<>();

    private void hideTeamTags(boolean hide) {
        org.bukkit.scoreboard.Team.OptionStatus tags = hide ? org.bukkit.scoreboard.Team.OptionStatus.NEVER : org.bukkit.scoreboard.Team.OptionStatus.ALWAYS;
        java.util.Set<org.bukkit.scoreboard.Scoreboard> done = new java.util.HashSet<>();
        for (Player v : Bukkit.getOnlinePlayers()) {
            org.bukkit.scoreboard.Scoreboard sb = v.getScoreboard();
            if (sb == null || !done.add(sb)) continue;
            for (org.bukkit.scoreboard.Team t : sb.getTeams()) {
                // the core's mcmn_* teams, plus any other team that holds a living player (a team left behind by
                // another game would otherwise "see friendly invisibles": see-through body + name tag)
                if (!t.getName().startsWith("mcmn_")) {
                    boolean touched = tagTeamsTouched.contains(t.getName());
                    if (hide && !touched) {
                        boolean holdsAlive = false;
                        for (UUID id : alive) { Player ap = Bukkit.getPlayer(id); if (ap != null && t.hasEntry(ap.getName())) { holdsAlive = true; break; } }
                        if (!holdsAlive) continue;
                        tagTeamsTouched.add(t.getName());
                    } else if (!touched) continue;
                }
                try {
                    if (t.canSeeFriendlyInvisibles() == hide) t.setCanSeeFriendlyInvisibles(!hide);
                    if (t.getOption(org.bukkit.scoreboard.Team.Option.NAME_TAG_VISIBILITY) != tags)
                        t.setOption(org.bukkit.scoreboard.Team.Option.NAME_TAG_VISIBILITY, tags);
                } catch (IllegalStateException ignored) { }
            }
        }
    }

    // ---- boots only: hands and other armour masked for every other viewer (per-viewer equipment packets) ----

    private static final org.bukkit.inventory.EquipmentSlot[] MASKED_SLOTS = {
            org.bukkit.inventory.EquipmentSlot.HAND, org.bukkit.inventory.EquipmentSlot.OFF_HAND,
            org.bukkit.inventory.EquipmentSlot.HEAD, org.bukkit.inventory.EquipmentSlot.CHEST,
            org.bukkit.inventory.EquipmentSlot.LEGS};
    private static final double MASK_RANGE_SQ = 160.0 * 160.0;
    private final Map<UUID, String> equipSig = new HashMap<>();
    private final Map<UUID, Integer> maskTicks = new HashMap<>();

    /** A viewer started tracking a living player: the spawn packets carry the real equipment, so mask again. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTrack(io.papermc.paper.event.player.PlayerTrackEntityEvent e) {
        if (!invisiblePlayers || ctx == null || state == State.IDLE) return;
        if (e.getEntity() instanceof Player t && alive.contains(t.getUniqueId())) maskTicks.put(t.getUniqueId(), 3);
    }

    private static String itemSig(ItemStack it) {
        return it == null || it.getType().isAir() ? "-" : it.getType().name() + "x" + it.getAmount() + "#" + it.hashCode();
    }

    private static String equipSig(Player p) {
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        return inv.getHeldItemSlot() + "|" + itemSig(inv.getItemInMainHand()) + "|" + itemSig(inv.getItemInOffHand()) + "|"
                + itemSig(inv.getHelmet()) + "|" + itemSig(inv.getChestplate()) + "|" + itemSig(inv.getLeggings());
    }

    /**
     * Every tick while players are invisible: everyone else is told a living player's hands, helmet, chestplate and
     * leggings are empty (boots stay real), so only the team boots float around. Re-sent for 3 ticks after a change or
     * a re-track (the server's own packet goes out later in the tick) and once a second for all. Never sent to the
     * player himself, so his own view is normal. Also strips glow, stuck arrows, bee stingers and fire, which would
     * render on an invisible body, and makes sure he still has his boots.
     */
    private void maskEquipment() {
        if (!invisiblePlayers) return;
        boolean full = Bukkit.getCurrentTick() % 20 == 0;
        List<Player> send = new ArrayList<>();
        for (UUID id : alive) {
            Player t = Bukkit.getPlayer(id);
            if (t == null || !t.isOnline() || t.getGameMode() == GameMode.SPECTATOR) continue;
            String sig = equipSig(t);
            if (!sig.equals(equipSig.put(id, sig))) maskTicks.put(id, 3);
            Integer left = maskTicks.get(id);
            if (left != null) { if (left <= 1) maskTicks.remove(id); else maskTicks.put(id, left - 1); }
            if (full) {
                if (t.isGlowing()) t.setGlowing(false);
                if (t.getArrowsInBody() > 0) t.setArrowsInBody(0, false);
                if (t.getBeeStingersInBody() > 0) t.setBeeStingersInBody(0);
                if (t.getFireTicks() > 0) t.setFireTicks(0);
                ItemStack b = t.getInventory().getBoots();
                if (b == null || b.getType().isAir()) t.getInventory().setBoots(teamBoots(t));
            }
            if (full || left != null) send.add(t);
        }
        if (send.isEmpty()) return;
        Map<org.bukkit.inventory.EquipmentSlot, ItemStack> masked = new EnumMap<>(org.bukkit.inventory.EquipmentSlot.class);
        for (org.bukkit.inventory.EquipmentSlot slot : MASKED_SLOTS) masked.put(slot, new ItemStack(Material.AIR));
        for (Player t : send) {
            Location tl = t.getLocation();
            for (Player v : t.getWorld().getPlayers()) {
                if (v == t || v.getLocation().distanceSquared(tl) > MASK_RANGE_SQ) continue;
                try { v.sendEquipmentChange(t, masked); } catch (RuntimeException ignored) { }
            }
        }
    }

    /** One player stops being a ghost: effect off, name out of the team on every board. */
    private void unGhost(Player p) {
        if (p == null || (!ghostPlayers && !invisiblePlayers)) return;
        p.removePotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY);
        org.bukkit.scoreboard.Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        for (Player v : Bukkit.getOnlinePlayers()) {
            org.bukkit.scoreboard.Scoreboard sb = v.getScoreboard();
            if (sb == null || sb == main) continue;
            org.bukkit.scoreboard.Team t = sb.getTeam(GHOST_TEAM);
            if (t != null && t.hasEntry(p.getName())) t.removeEntry(p.getName());
        }
    }

    /** Round / game end: nobody is a ghost any more. */
    private void clearGhosts() {
        if (!ghostPlayers && !invisiblePlayers) return;
        if (invisiblePlayers) { hideTeamTags(false); tagTeamsTouched.clear(); }
        equipSig.clear();
        maskTicks.clear();
        for (UUID id : participants) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.removePotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY);
        }
        org.bukkit.scoreboard.Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        for (Player v : Bukkit.getOnlinePlayers()) {
            org.bukkit.scoreboard.Scoreboard sb = v.getScoreboard();
            if (sb == null || sb == main) continue;
            org.bukkit.scoreboard.Team t = sb.getTeam(GHOST_TEAM);
            if (t != null) try { t.unregister(); } catch (IllegalStateException ignored) { }
        }
    }

    private void clearGlow() {
        for (UUID id : participants) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.setGlowing(false);
        }
    }

    // ------------------------------------------------------------------ spectators

    /** Spectators stay around the platform (the cleared build box plus some room). */
    private static final BoundingBox WATCH_BOX = new BoundingBox(-40, Arena.ELIM_Y - 15, -40, 41, Arena.WALL_Y + 40, 41);

    private SpectatorGuard.Zone spectatorZone(Player p) {
        World w = arena.world();
        if (state == State.IDLE || w == null || !p.getWorld().equals(w)) return null;
        return new SpectatorGuard.Zone(w, WATCH_BOX, arena.spectatorPoint());
    }

    /**
     * owner 2026-12-15: an admin moved a player to another team mid-game. The game reads teams live (ctx.teamOf) for
     * "last team standing", so it only has to refresh what it cached: his coloured name, his team boots and his spawn
     * spot (next to a new teammate from the next round on). If he was the last one of his old team still standing,
     * that team is out - the same line a fall prints. All of that runs a tick later, once the core has applied the move.
     */
    @Override
    public boolean onTeamChange(Player player, String oldSideKey, String newSideKey, McmGameContext context) {
        if (state == State.IDLE || ctx == null) return false;
        final UUID id = player.getUniqueId();
        final String oldTeam = oldSideKey != null && oldSideKey.startsWith("TEAM:") ? oldSideKey.substring(5) : null;
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                if (state == State.IDLE || ctx == null) return;
                Player p = Bukkit.getPlayer(id);
                if (p == null) return;
                if (names.containsKey(id)) names.put(id, coloredName(p));
                if (alive.contains(id)) {
                    p.getInventory().setBoots(teamBoots(p));
                    maskTicks.put(id, 3);
                }
                String team = ctx.teamOf(id);
                if (team != null && spawns.containsKey(id)) {
                    for (Map.Entry<UUID, Location> e : spawns.entrySet()) {
                        if (!e.getKey().equals(id) && team.equals(ctx.teamOf(e.getKey()))) { spawns.put(id, e.getValue().clone()); break; }
                    }
                }
                if (oldTeam != null && alive.contains(id) && (state == State.PLAYING || state == State.COUNTDOWN)) {
                    boolean left = false;
                    for (UUID o : alive) if (oldTeam.equals(ctx.teamOf(o))) { left = true; break; }
                    if (!left && state == State.PLAYING) {
                        ChatColor tc = ctx.teamColor(oldTeam);
                        ctx.broadcast("§7[☠] " + (tc == null ? "§f" : tc.toString()) + oldTeam + " §7was eliminated.");
                    }
                }
                if (state == State.COUNTDOWN) teamsAtStart = aliveTeams();
                updateSidebar();
                if (state == State.PLAYING) checkEnd();
            } catch (Throwable t) { plugin.getLogger().warning("Hole in the Wall team change failed: " + t); }
        });
        plugin.getLogger().info("Hole in the Wall team change: " + player.getName() + " " + oldSideKey + " -> " + newSideKey);
        return true;
    }

    /** Late joiners and rejoiners (the core no longer counts them) spectate from the overview. */
    @Override
    public boolean onLateJoin(Player player, McmGameContext context) {
        if (state == State.IDLE || arena.world() == null) return false;
        UUID id = player.getUniqueId();
        // owner 2026-12-15: during the last round (or after it) there is no round left to play: the core makes him a
        // spectator who sits out, which does not cancel his team's short-team boost
        boolean noRoundLeft = round >= rounds && state != State.COUNTDOWN;
        if (!spawns.containsKey(id) && noRoundLeft && context.participants().contains(player)) return false;
        if (!spawns.containsKey(id) && context.participants().contains(player)) {
            // A team member who was not online at the start: he gets a spawn spot (beside a teammate's if one is
            // there) so every later round puts him on the platform like everyone else. The round that is already
            // running is not fair to join, unless the walls have not started yet.
            String team = context.teamOf(id);
            Location base = null;
            if (team != null) {
                for (Map.Entry<UUID, Location> e : spawns.entrySet()) {
                    if (team.equals(context.teamOf(e.getKey()))) { base = e.getValue(); break; }
                }
            }
            World w = arena.world();
            Location loc;
            if (base != null) {
                loc = base.clone();
                loc.setWorld(w);
            } else {
                List<int[]> cells = arena.spawnCells();
                loc = spawnAt(w, cells.get(rnd.nextInt(cells.size())), rnd.nextInt(100));
            }
            spawns.put(id, loc);
            participants.add(id);
            names.put(id, coloredName(player));
            if (state == State.COUNTDOWN) {
                alive.add(id);
                initialCount++;
                teamsAtStart = aliveTeams();
                preparePlayer(player);
                player.teleport(loc);
                syncPlayerLooks();
                updateSidebar();
                player.sendMessage("§a§lHole in the Wall §7- you're in! The walls have not started yet.");
                plugin.getLogger().info("Hole in the Wall late join: " + player.getName() + " joins round " + round + " before the walls");
                return true;
            }
            plugin.getLogger().info("Hole in the Wall late join: " + player.getName() + " watches round " + round + ", plays from the next");
            SpectatorGuard.makeSpectator(player, arena.spectatorPoint());
            keepSpectating(player);
            player.sendMessage("§a§lHole in the Wall §7is in progress — you're in! You watch this round and play from round §e" + (round + 1) + "§7.");
            return true;
        }
        if (spawns.containsKey(id) && state == State.COUNTDOWN && !alive.contains(id) && context.participants().contains(player)) {
            // owner 2026-12-15: a player of this game who comes back before the walls start plays this round
            names.put(id, coloredName(player));
            alive.add(id);
            initialCount = Math.max(initialCount, alive.size());
            teamsAtStart = aliveTeams();
            preparePlayer(player);
            player.teleport(spawns.get(id));
            syncPlayerLooks();
            updateSidebar();
            player.sendMessage("§a§lHole in the Wall §7- welcome back! The walls have not started yet.");
            return true;
        }
        SpectatorGuard.makeSpectator(player, arena.spectatorPoint());
        player.sendMessage("§a§lHole in the Wall §7is in progress — you are spectating.");
        return true;
    }

    /** Multiverse re-applies the arena world's own game mode a few ticks after a world change: put a watcher back. */
    private void keepSpectating(Player p) {
        final UUID id = p.getUniqueId();
        for (long delay : new long[]{3L, 12L, 40L}) Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player q = Bukkit.getPlayer(id);
            if (q != null && state != State.IDLE && !alive.contains(id) && q.getGameMode() != GameMode.SPECTATOR) {
                SpectatorGuard.makeSpectator(q, arena.spectatorPoint());
            }
        }, delay);
    }

    /** MCC: the round ends at once when only one team is left (or one player / nobody). */
    private boolean checkEnd() {
        if (alive.isEmpty()) { endRound("Everyone fell"); return true; }
        if (teamsAtStart >= 2 && aliveTeams() <= 1) { endRound(alive.size() == 1 ? "Last one standing" : "Only one team left"); return true; }
        if (initialCount >= 2 && alive.size() <= 1) { endRound("Last one standing"); return true; }
        return false;
    }

    private void endRound(String reason) {
        if (state == State.IDLE || state == State.ENDING || state == State.BREAK || ctx == null) return;
        boolean wasPlaying = state == State.PLAYING;
        state = State.ENDING;
        if (curResultRound != null && wasPlaying) { curResultRound.put("text", new ArrayList<>(List.of("Walls: " + roundWalls))); publishResultDetail(); }
        curResultRound = null;
        walls.clear();
        renderWalls();
        clearGhosts();
        // survivors: the walls they dodged
        for (UUID id : new ArrayList<>(alive)) payDodges(id);

        // placements: survivors first (tied), then in reverse elimination order grouped by tick
        List<List<UUID>> groups = new ArrayList<>();
        if (!alive.isEmpty()) groups.add(new ArrayList<>(alive));
        for (int i = eliminations.size() - 1; i >= 0; ) {
            int t = eliminations.get(i).getValue();
            List<UUID> g = new ArrayList<>();
            while (i >= 0 && eliminations.get(i).getValue() == t) { g.add(eliminations.get(i).getKey()); i--; }
            groups.add(g);
        }
        int place = 0;
        List<String> podium = new ArrayList<>();
        for (List<UUID> g : groups) {
            if (place >= placementBonus.length) break;
            int sum = 0;
            for (int k = place; k < Math.min(placementBonus.length, place + g.size()); k++) sum += placementBonus[k];
            int each = (int) Math.round(sum / (double) g.size());   // MCC: tied players split the sum of the tied places
            StringBuilder sb = new StringBuilder();
            for (UUID id : g) {
                if (Bukkit.getPlayer(id) != null && each > 0) ctx.addPoints(id, each, "Round " + round + ": " + ordinalOf(place + 1) + " place");
                if (sb.length() > 0) sb.append("§7, ");
                sb.append(names.getOrDefault(id, "?"));
            }
            // MCC style "(+140 coins)": the coins actually paid (event multiplier; a lone player's short-team bonus too)
            double factor = ctx.coinMultiplier() * (g.size() == 1 ? ctx.teamCoinFactor(g.get(0)) : 1.0);
            podium.add("§e#" + (place + 1) + " " + sb + " §7(§6+" + Math.round(each * factor) + " coins§7)");
            place += g.size();
        }
        if (wasPlaying) {
            for (UUID id : alive) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) p.sendMessage(names.getOrDefault(id, p.getName()) + "§f, you achieved 1st Place!");
            }
        }
        String winner = groups.isEmpty() ? "Nobody" : namesOf(groups.get(0));
        ctx.broadcast("§f[▣] The winner of this round is " + winner + "§f!");
        for (String line : podium) ctx.broadcast(line);
        endReason = reason;
        boolean last = round >= rounds || audience().isEmpty();
        // MCC: big red "Round Over!", then "NEXT ROUND IN" on the top bar (AZ frame 011316)
        titleAll("§c§lRound Over!", "", 5, 50, 15);
        // FX audit 2026-12-15: those still standing get MCC's win sting (mcc.victory.win, quiet), everyone else the toast
        for (Player rp : audience()) {
            boolean won = alive.contains(rp.getUniqueId()) && wasPlaying;
            if (!(won && McmFx.packSound(rp, "mcc.victory.win", 0.6f, 1f))) rp.playSound(rp.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        }
        ctx.broadcast("§7Round " + round + "/" + rounds + " over (" + reason.toLowerCase(Locale.ROOT) + ")" + (last ? " - game over." : "."));
        for (UUID id : alive) { Player p = Bukkit.getPlayer(id); if (p != null) p.setGlowing(false); }
        if (loopTask != null) { loopTask.cancel(); loopTask = null; }

        if (last) {
            ctx.setTimer(0, 4, McmGameContext.TIME_LEFT);
            endTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                endTask = null;
                if (state == State.ENDING) finishNow(endReason);
            }, FastTest.ticks(80L));
            return;
        }
        // break: NEXT ROUND IN counts down over the break and then over the "Starting in" countdown on the platform
        state = State.BREAK;
        breakLeft = FastTest.secs(breakSeconds);
        int total = breakLeft + FastTest.secs(countdownSeconds);
        ctx.setTimer(total, total, McmGameContext.NEXT_ROUND_IN);
        endTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (state != State.BREAK || ctx == null) return;
            breakLeft--;
            if (breakLeft > 0) {
                ctx.setTimer(breakLeft + FastTest.secs(countdownSeconds), total, McmGameContext.NEXT_ROUND_IN);
                return;
            }
            if (endTask != null) { endTask.cancel(); endTask = null; }
            nextRound();
        }, 20L, 20L);
    }

    /** Fresh platform, everyone back on their spawn spot, countdown, new wall types for this round. */
    private void nextRound() {
        if (ctx == null) return;
        round++;
        startRoundSetup(false);
        loopTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    // ------------------------------------------------------------------ admin testing hooks
    // (/mcm skipwait | skip; no @Override so the jar still loads on an older core)

    private String endReason = "Hole in the Wall over";

    /** Ends the start countdown (walls start next tick), the break between rounds, or the results screen. */
    public boolean skipWait() {
        if (ctx == null) return false;
        if (state == State.COUNTDOWN) {
            countdownTicks = 1;   // the next tick runs the normal start
            return true;
        }
        if (state == State.BREAK) {
            if (endTask != null) { endTask.cancel(); endTask = null; }
            nextRound();
            return true;
        }
        if (state == State.ENDING && endTask != null) {
            endTask.cancel();
            endTask = null;
            finishNow(endReason);
            return true;
        }
        return false;
    }

    /** Ends the round that is being played (survivors tie for 1st). */
    public boolean skipRound() {
        if (ctx == null || state != State.PLAYING) return false;
        endRound("Round skipped");
        return true;
    }

    private void finishNow(String reason) {
        if (finished) return;
        finished = true;
        McmGameContext c = ctx;
        cancelTasks();
        walls.clear();
        renderWalls();
        clearItems();
        clearGhosts();
        clearGlow();
        state = State.IDLE;
        ctx = null;
        try {
            if (c != null) c.finish(reason);
        } finally {
            rendered.clear();
            arena.clear();
        }
    }

    private void cancelTasks() {
        if (loopTask != null) { loopTask.cancel(); loopTask = null; }
        if (endTask != null) { endTask.cancel(); endTask = null; }
    }

    private void resetFields() {
        picker = null;   // owner 2026-12-15: a new game gets a new picker (new seed, empty repeat memory)
        participants.clear();
        alive.clear();
        names.clear();
        spawns.clear();
        eliminations.clear();
        dodged.clear();
        walls.clear();
        rendered.clear();
        initialCount = 0;
        teamsAtStart = 0;
        elapsedTicks = 0;
        launchCooldown = 0;
        stepIdx = 0;
        pendingNew = null;
        vengefulTargets.clear();
    }

    private void preparePlayer(Player p) {
        p.setGameMode(GameMode.ADVENTURE);
        p.getInventory().clear();
        for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        AttributeInstance max = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        p.setHealth(max != null ? max.getValue() : 20.0);
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setVelocity(new Vector());
        p.setAllowFlight(false);
        p.setFlying(false);
        p.getInventory().setHeldItemSlot(0);
        p.getInventory().setBoots(teamBoots(p));
        p.setGlowing(false);
        p.setArrowsInBody(0, false);
        p.setBeeStingersInBody(0);
        maskTicks.put(p.getUniqueId(), 3);
    }

    /** Owner request: everyone wears leather boots dyed in their team colour. */
    private ItemStack teamBoots(Player p) {
        ItemStack boots = new ItemStack(Material.LEATHER_BOOTS);
        if (boots.getItemMeta() instanceof org.bukkit.inventory.meta.LeatherArmorMeta meta) {
            ChatColor c = ctx == null ? ChatColor.WHITE : ctx.teamColor(ctx.teamOf(p.getUniqueId()));
            meta.setColor(bootColor(c));
            meta.setUnbreakable(true);
            meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_UNBREAKABLE, org.bukkit.inventory.ItemFlag.HIDE_DYE);
            boots.setItemMeta(meta);
        }
        return boots;
    }

    private static Color bootColor(ChatColor c) {
        if (c == null) return Color.WHITE;
        return switch (c) {
            case RED -> Color.fromRGB(0xFF5555);
            case DARK_RED -> Color.fromRGB(0xAA0000);
            case GOLD -> Color.fromRGB(0xFFAA00);
            case YELLOW -> Color.fromRGB(0xFFFF55);
            case GREEN -> Color.fromRGB(0x55FF55);
            case DARK_GREEN -> Color.fromRGB(0x00AA00);
            case AQUA -> Color.fromRGB(0x55FFFF);
            case DARK_AQUA -> Color.fromRGB(0x00AAAA);
            case BLUE -> Color.fromRGB(0x5555FF);
            case DARK_BLUE -> Color.fromRGB(0x0000AA);
            case LIGHT_PURPLE -> Color.fromRGB(0xFF55FF);
            case DARK_PURPLE -> Color.fromRGB(0xAA00AA);
            case GRAY -> Color.fromRGB(0xAAAAAA);
            case DARK_GRAY -> Color.fromRGB(0x555555);
            case BLACK -> Color.fromRGB(0x1D1D21);
            default -> Color.WHITE;
        };
    }

    private void clearItems() {
        for (UUID id : participants) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.getInventory().clear();
        }
    }

    private String coloredName(Player p) {
        String team = ctx.teamOf(p.getUniqueId());
        ChatColor c = ctx.teamColor(team);
        return (c == null ? "§f" : c.toString()) + p.getName();
    }

    private String namesOf(List<UUID> ids) {
        StringBuilder sb = new StringBuilder();
        for (UUID id : ids) {
            if (sb.length() > 0) sb.append("§7, ");
            sb.append(names.getOrDefault(id, "?"));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ HUD helpers

    /** MCC [HITW0315/1555]: ROUNDS (n/3), PLAYERS REMAINING: x/y, DIFFICULTY: NAME. */
    private void updateSidebar() {
        if (ctx == null) return;
        List<String> lines = new ArrayList<>();
        lines.add("§fRounds: §e" + round + "/" + rounds);
        lines.add("§fPlayers Remaining: §e" + alive.size() + "/" + initialCount);
        lines.add("§fDifficulty: §e" + difficultyName());
        ctx.setSidebarLines(lines);
    }

    private List<Player> audience() {
        List<Player> out = new ArrayList<>();
        for (UUID id : participants) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) out.add(p);
        }
        return out;
    }

    private void titleAll(String title, String sub, int in, int stay, int out) {
        Title t = Title.title(LEGACY.deserialize(title), LEGACY.deserialize(sub),
                Title.Times.times(Duration.ofMillis(in * 50L), Duration.ofMillis(stay * 50L), Duration.ofMillis(out * 50L)));
        for (Player p : audience()) McmFx.title(p, t);   // MCC pixel font (HUD audit #2)
    }

    private void actionBarAll(String msg) {
        Component c = LEGACY.deserialize(msg);
        for (Player p : audience()) McmFx.actionBar(p, c);
    }

    private void soundAll(Sound s, float vol, float pitch) {
        for (Player p : audience()) p.playSound(p.getLocation(), s, vol, pitch);
    }

    // ------------------------------------------------------------------ rules (only while running, only in our world)

    private boolean active() { return state != State.IDLE; }

    private static boolean inWorld(Entity e) {
        return e != null && e.getWorld().getName().equals(Arena.WORLD_NAME);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamage(EntityDamageEvent e) {
        if (!active() || !inWorld(e.getEntity())) return;
        e.setCancelled(true);
        // Owner feedback: no player-vs-player hitting in this game; all damage and knockback is cancelled.
    }

    @EventHandler(ignoreCancelled = true)
    public void onFood(FoodLevelChangeEvent e) {
        if (active() && inWorld(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (active() && inWorld(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (active() && inWorld(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (active() && inWorld(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (active() && inWorld(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryClick(org.bukkit.event.inventory.InventoryClickEvent e) {
        if (active() && e.getWhoClicked() instanceof Player p && inWorld(p)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (active() && inWorld(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (active() && inWorld(e.getPlayer()) && e.getAction() == org.bukkit.event.block.Action.PHYSICAL) e.setCancelled(true);
    }

    // ---- championship results: exact per-round record (McmApi.putResultDetail, results page)
    private int roundWalls;
    private java.util.Map<String, Object> curResultRound;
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

    private void publishResultDetail() {
        try {
            java.util.Map<String, Object> d = new java.util.LinkedHashMap<>();
            d.put("rounds", new java.util.ArrayList<>(resultRounds));
            if (resultBadge != null) d.put("badge", resultBadge);
            com.mcm.api.McmApi.putResultDetail("hitw", d);
        } catch (NoSuchMethodError | NoClassDefFoundError | RuntimeException ignored) { }
    }
}
