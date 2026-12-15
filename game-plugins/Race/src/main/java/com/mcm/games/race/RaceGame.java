package com.mcm.games.race;

import com.mcm.api.McmBuild;
import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import com.mcm.games.race.model.Kit;
import com.mcm.games.race.model.MapFeatures;
import com.mcm.games.race.model.TgMapData;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** The Race game: 6 rounds on 6 maps, race to punch a chicken. */
final class RaceGame implements McmGame {
    static final String ENT_TAG = "tg_ent";
    static final String CHICKEN_TAG = "tg_chicken";
    static final String DECOY_TAG = "tg_decoy";

    enum Phase { IDLE, LOADING, PRE, RUNNING, INTERMISSION, RESULTS }

    /** Per-player state for one game. */
    static final class Racer {
        final UUID id;
        final String name;
        String side;
        boolean finished;
        int[] places;           // per round; 0 = not finished / not played
        int points;
        int spawnIdx;
        // karma
        double karma, protection;
        long lockUntil;
        UUID lastVictim; long lastVictimTick;
        long lastKnockTick = -1000;
        long lastRespawnTick = -1000;
        boolean glowing;
        Boat boat;
        String tempMsg; long tempUntil;
        // movement tracking (gliding knockback, lethal falls)
        Location lastLoc;
        Vector vel = new Vector();
        double airPeakY = Double.NaN;
        boolean refillPending;
        // elytra maps (owner 2026-12-06): a racer put back at the start after GO is held there (a "closed floor") until holdUntil;
        // glided = has glided since the last spawn (fall damage only counts after that); groundTicks = ticks standing after gliding
        long holdUntil; Location holdAt; boolean glided; int groundTicks;
        boolean quietHold;   // hold on a sliding hatch (no "Dropping in" countdown title)
        // owner 2026-12-07 (TSF respawn-sections): launched into a glide when the hold at a section start ends; highest section announced
        boolean launchOnRelease; int sectionShown;
        // map features (reset every round): highest checkpoint, best bonus tier per gate group, refills taken this attempt
        int checkpoint = -1;
        /** Index (in MapFeatures.checkpoints) of the gate passed for {@link #checkpoint} (alternates differ in spawn) and the line it is on. */
        int cpIdx = -1; String branch;
        final Map<String, Integer> bonus = new LinkedHashMap<>();
        final Set<Integer> rings = new HashSet<>();
        long lastDepotTick = -1000;
        int roundBonus;
        // lap course (MapFeatures.course): current lap, lap start time, off-lane / boatless counters, last good lane position,
        // slow effect after a hit, per-zone and per-mover cooldowns
        int lap = 1;
        long lapStartMs;
        int offTicks, noBoatTicks;
        boolean goodSet;
        double goodX, goodY, goodZ; float goodYaw;
        long slowUntil; double slowFactor = 1;
        /** Respawn / put-back immunity: no mover hit, lane guard or wrong-way check until this tick. */
        long immuneUntil;
        long[] zoneCd = new long[0];
        final Map<String, Long> hitCd = new HashMap<>();
        long lapNoticeUntil;
        /** Wrong-way timer (MapFeatures.wrongWayTicks): ticks in a row flying away from the next checkpoint. */
        int wrongTicks;
        /** Consecutive ticks the boat has been seen above the floor (boatSettle). */
        int airTicks;
        /** Consecutive fresh ticks the boat has rested on the floor (gravity goes off after 3). */
        int settledTicks;
        /** owner 2026-12-07 (position HUD): tick each progress stage (lap * 1000 + checkpoint order) was first reached this round. */
        final java.util.TreeMap<Integer, Long> stages = new java.util.TreeMap<>();
        Racer(UUID id, String name, int rounds) { this.id = id; this.name = name; this.places = new int[rounds]; }
    }

    private final RacePlugin plugin;
    private final Random rnd = new Random();

    private McmGameContext ctx;
    private Settings s;
    private World world;
    private Phase phase = Phase.IDLE;
    private boolean running, finishCalled;

    private final List<MapRegistry.Entry> plan = new ArrayList<>();
    private MapRegistry.Entry forcedNext;
    private int round;                     // 1-based
    private MapRegistry.Entry cur;
    private TgMapData data;
    private Map<String, String> variantChoice = Map.of();
    private final Set<Material> hazardMats = new HashSet<>();

    private final Map<UUID, Racer> racers = new LinkedHashMap<>();
    private final Map<String, List<UUID>> sideMembers = new LinkedHashMap<>();
    /** owner 2026-12-15: each side's credited (boosted) coins when the game started, for the end-of-game team ranking. */
    private final Map<String, Integer> sideStart = new HashMap<>();
    private final List<UUID> finishOrder = new ArrayList<>();
    /** owner 2026-12-04: this round's finish times in finish order, for the MCC chat recap (top 10 times). */
    private final Map<UUID, Long> roundTimes = new LinkedHashMap<>();
    private final Set<String> bonusSides = new java.util.LinkedHashSet<>();   // finish order
    private final Set<Long> placed = new HashSet<>();
    private final List<Entity> spawned = new ArrayList<>();
    private final List<Chicken> chickens = new ArrayList<>();
    private final List<Chicken> decoys = new ArrayList<>();
    private final Map<UUID, Location> decoyHome = new HashMap<>();
    /** Spawn point of chickens.get(i) / decoys.get(i) (index-parallel), for re-spawning one that went missing. */
    private final List<Location> chickenAt = new ArrayList<>(), decoyAt = new ArrayList<>();
    private int chickenRespawns;
    /** Chicken punches this round (for /race info). */
    private int punchAccepted, punchRejected;
    private String lastPunch = "-";

    private BukkitTask tickTask, secondTask, countdownTask, revealTask;
    private final List<BukkitTask> delayed = new ArrayList<>();
    private FeatureRuntime fx;            // movers / toggles of the current round (null = map has none)
    private final CrashCheck crash = new CrashCheck();   // elytra crash rule (MapFeatures.crashKills, feedback 3)
    private long goTick;
    private Paster.Job job;               // paste of the current round's map (null once done)
    private Prebuilt prebuilt;            // next round's map, pasted during this round
    private long loadStarted;
    private BukkitTask waitTask;
    /** Late joiners who are not participants: confined spectators. */
    private final Set<UUID> watchers = new HashSet<>();
    private long tick;
    private int preLeft, timeLeft;
    private boolean timeSkipped;
    private int sinceFirst;               // seconds since the first finisher of this round
    private long goMillis;
    /** Points handed out this round (for /mcm skip: the skipped round pays nothing). */
    private final Map<UUID, Integer> roundPts = new HashMap<>();
    private final Map<String, Integer> roundSidePts = new HashMap<>();
    private final Map<UUID, Integer> sideShare = new HashMap<>();

    RaceGame(RacePlugin plugin) { this.plugin = plugin; }

    @Override public String id() { return "race"; }
    @Override public String displayName() { return "Race"; }
    @Override public Material icon() { return Material.ELYTRA; }
    @Override public String description() { return "Elytra and boat races: cross the finish line first."; }
    @Override public boolean useCoreScoreboard() { return true; }

    boolean isRunning() { return running; }
    World world() { return world; }
    Phase phase() { return phase; }
    Settings settings() { return s; }
    TgMapData data() { return data; }
    MapRegistry.Entry current() { return cur; }
    /** Chat feedback log (core 3.2.0+ optional hook; no @Override so older cores still load us). */
    public String currentMap() { return cur == null ? null : cur.map.id(); }
    /** Map name shown on the sidebar map row (core hook). */
    @Override public String currentMapTitle() { return cur == null ? null : cur.map.displayName(); }

    void forceNext(MapRegistry.Entry e) { forcedNext = e; }

    // ===================================================================== lifecycle

    @Override
    public void start(McmGameContext ctx) {
        if (running) stop();
        this.ctx = ctx;
        plugin.reloadConfig();
        s = Settings.load(plugin.getConfig());
        BoatGlide.configure(plugin.getConfig());
        plugin.placer().baseY = s.baseY;
        plugin.placer().spacing = s.spacing;
        world = plugin.world();
        running = true;
        finishCalled = false;
        phase = Phase.LOADING;
        racers.clear(); sideMembers.clear(); placed.clear(); spawned.clear(); chickens.clear(); decoys.clear(); decoyHome.clear();
        round = 0;
        resultRounds.clear();
        watchers.clear();
        prebuilt = null; job = null;
        plugin.applyDebug();
        if (world == null) { abort("§cRace: game world could not be created."); return; }
        if (!plugin.registry().ready()) {
            // maps are still being generated off-thread (plugin just enabled / reloaded): wait, never block a tick
            ctx.broadcast("§7Race: the maps are still being built, the game starts in a moment...");
            long t0 = System.currentTimeMillis();
            waitTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                if (!running) { waitTask.cancel(); waitTask = null; return; }
                if (plugin.registry().ready()) { waitTask.cancel(); waitTask = null; beginGame(); }
                else if (System.currentTimeMillis() - t0 > 120_000) { waitTask.cancel(); waitTask = null; abort("§cRace: maps did not finish building."); }
            }, 10L, 10L);
            return;
        }
        beginGame();
    }

    private void beginGame() {
        List<MapRegistry.Entry> pool = new ArrayList<>(plugin.registry().playable());
        List<MapRegistry.Entry> real = new ArrayList<>();
        for (MapRegistry.Entry e : pool) if (!e.stub) real.add(e);
        if (real.size() >= s.rounds) pool = real;
        // maps marked out of rotation (imported map.yml "rotation: false") are only played when forced with /race map
        List<MapRegistry.Entry> rot = new ArrayList<>();
        for (MapRegistry.Entry e : pool) if (e.map.inRotation()) rot.add(e);
        if (!rot.isEmpty()) pool = rot;
        if (pool.isEmpty()) { abort("§cRace: no playable maps are installed."); return; }
        Collections.shuffle(pool, rnd);
        if (forcedNext != null && !forcedNext.broken) { pool.remove(forcedNext); pool.add(0, forcedNext); }
        forcedNext = null;
        plan.clear();
        for (int i = 0; i < s.rounds; i++) plan.add(pool.get(i % pool.size()));
        if (pool.size() < s.rounds)
            plugin.getLogger().warning("Race: only " + pool.size() + " playable maps for " + s.rounds + " rounds; maps repeat.");

        for (Player p : ctx.participants()) {
            Racer r = new Racer(p.getUniqueId(), p.getName(), s.rounds);
            r.side = McmFx.sideKeyOf(ctx, p);
            racers.put(p.getUniqueId(), r);
        }
        for (Map.Entry<String, List<Player>> e : ctx.sides().entrySet()) {
            List<UUID> ids = new ArrayList<>();
            for (Player p : e.getValue()) ids.add(p.getUniqueId());
            sideMembers.put(e.getKey(), ids);
        }
        sideStart.clear();
        for (String k : ctx.sides().keySet()) sideStart.put(k, ctx.sidePoints(k));
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::onTick, 1L, 1L);
        secondTask = Bukkit.getScheduler().runTaskTimer(plugin, this::onSecond, 20L, 20L);
        ctx.broadcast("§6§lRace §7- " + s.rounds + " rounds. " + (s.finishLine ? "First across the §efinish line§7 wins!" : "Cross the map and §ewhack a chicken§7!"));
        prepareRound(1);
    }

    private void abort(String msg) {
        ctx.broadcast(msg);
        plugin.getLogger().warning(msg);
        delay(1, this::endGame);
    }

    @Override
    public void stop() {
        if (!running) return;
        running = false;
        cancelTasks();
        cleanupRound();
        plugin.paster().releaseAll();           // after the cleanup, so the chickens' chunks are still loaded for it
        resetPlayers();
        phase = Phase.IDLE;
    }

    private void cancelTasks() {
        for (BukkitTask t : new BukkitTask[]{tickTask, secondTask, countdownTask, revealTask}) if (t != null) t.cancel();
        tickTask = secondTask = countdownTask = revealTask = null;
        for (BukkitTask t : delayed) t.cancel();
        delayed.clear();
        if (waitTask != null) { waitTask.cancel(); waitTask = null; }
        if (job != null) { plugin.paster().cancel(job); job = null; }
        if (prebuilt != null) { plugin.paster().cancel(prebuilt.job); prebuilt = null; }
    }

    private void endGame() {
        if (finishCalled) return;
        finishCalled = true;
        boolean wasRunning = running;
        running = false;
        cancelTasks();
        cleanupRound();
        plugin.paster().releaseAll();
        resetPlayers();
        phase = Phase.IDLE;
        if (wasRunning || ctx != null) ctx.finish("Race finished");
    }

    private void delay(long ticks, Runnable r) {
        BukkitTask[] ref = new BukkitTask[1];
        ref[0] = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            delayed.remove(ref[0]);
            if (running) r.run();
        }, ticks);
        delayed.add(ref[0]);
    }

    // ===================================================================== rounds

    /** A map pasted ahead of its round (into its own slot, while the current round is played). */
    private static final class Prebuilt {
        final MapRegistry.Entry entry; final TgMapData data; final Map<String, String> choice; final Paster.Job job;
        Prebuilt(MapRegistry.Entry entry, TgMapData data, Map<String, String> choice, Paster.Job job) {
            this.entry = entry; this.data = data; this.choice = choice; this.job = job;
        }
    }

    /**
     * The map data for an entry: the validated fixed-seed build, or (random-seeds) a fresh build on the worker
     * thread. {@code then} runs on the main thread; with null data if the map could not be built at all.
     */
    private void obtainData(MapRegistry.Entry e, java.util.function.Consumer<TgMapData> then) {
        if (!s.randomSeeds && e.cached != null) { then.accept(e.cached); return; }
        long seed = rnd.nextLong();
        plugin.worker().execute(() -> {
            TgMapData d;
            try { d = Overlays.apply(e.map.id(), e.map.build(seed)); }
            catch (Throwable t) { plugin.getLogger().severe("Race: map " + e.map.id() + " failed to build: " + t); d = e.cached; }
            TgMapData out = d;
            Bukkit.getScheduler().runTask(plugin, () -> then.accept(out));
        });
    }

    private void prepareRound(int n) {
        if (!running) return;
        round = n;
        if (forcedNext != null && !forcedNext.broken) { plan.set(n - 1, forcedNext); forcedNext = null; }
        cur = plan.get(n - 1);
        phase = Phase.LOADING;
        for (Racer r : racers.values()) {
            r.finished = false; r.karma = 0; r.protection = 0; r.lockUntil = 0;
            r.airPeakY = Double.NaN; r.lastLoc = null; r.vel = new Vector(); r.refillPending = false;
            r.checkpoint = -1; r.cpIdx = -1; r.branch = null; r.bonus.clear(); r.rings.clear(); r.roundBonus = 0;
            r.sectionShown = 0; r.launchOnRelease = false;
            r.lap = 1; r.lapStartMs = 0; r.offTicks = 0; r.noBoatTicks = 0; r.goodSet = false; r.slowUntil = 0; r.slowFactor = 1;
            r.zoneCd = new long[0]; r.hitCd.clear(); r.stages.clear();
        }
        punchAccepted = punchRejected = 0;
        lastPunch = "-";
        finishOrder.clear();
        roundTimes.clear();
        bonusSides.clear();
        roundPts.clear(); roundSidePts.clear(); sideShare.clear();
        timeSkipped = false;
        sinceFirst = 0;
        loadStarted = System.currentTimeMillis();
        ctx.setSidebarLines(sidebar());
        ctx.setTimer(s.preRoundSeconds, s.preRoundSeconds, round <= 1 ? McmGameContext.GAME_STARTING_IN : McmGameContext.ROUND_STARTS_IN);
        Prebuilt pb = prebuilt;
        prebuilt = null;
        if (pb != null && pb.entry == cur && !pb.job.cancelled) {
            data = pb.data;
            variantChoice = pb.choice;
            job = pb.job;
            onDataReady(n, true);
            return;
        }
        if (pb != null) plugin.paster().cancel(pb.job);
        obtainData(cur, d -> {
            if (!running || round != n || phase != Phase.LOADING) return;
            if (d == null) { abort("§cRace: map " + cur.map.displayName() + " could not be built."); return; }
            data = d;
            variantChoice = Variants.pick(data, rnd);
            job = plugin.paster().paste("round " + n + " " + cur.map.id(), world, cur.slot, data, variantChoice);
            onDataReady(n, false);
        });
    }

    /** Data chosen and its paste started (or finished, if it was pre-built): start the round once every block is set. */
    private void onDataReady(int n, boolean prebuiltUsed) {
        hazardMats.clear();
        hazardMats.add(Material.LAVA);
        for (String h : data.hazardBlocks) {
            String b = h; int i = b.indexOf('['); if (i > 0) b = b.substring(0, i);
            Material m = Material.matchMaterial(b);
            if (m != null) hazardMats.add(m);
        }
        if (!variantChoice.isEmpty())
            plugin.getLogger().info("Race round " + n + " " + cur.map.id() + " variants: " + Variants.summary(data, variantChoice));
        Paster.Job j = job;
        if (prebuiltUsed)
            plugin.getLogger().info("Race round " + n + " " + cur.map.id() + ": using the map pre-built during the last round ("
                    + (j.done ? "ready" : Math.round(j.progress() * 100) + "% done, waiting") + ")");
        j.then(() -> {
            if (!running || round != n || phase != Phase.LOADING || job != j) return;
            job = null;
            if (j.failed) { abort("§cRace: map " + cur.map.displayName() + " could not be pasted."); return; }
            plugin.getLogger().info("Race round " + n + " " + cur.map.id() + ": map ready " + (System.currentTimeMillis() - loadStarted) + " ms after the round was called");
            beginPre();
        });
    }

    /** Paste the next round's map now, into its own slot, while this round is played (no visible wait later). */
    private void prebuildNext() {
        if (round >= plan.size() || prebuilt != null) return;
        MapRegistry.Entry nx = plan.get(round);
        if (nx == cur || nx.slot == cur.slot || nx.broken) return;    // same slot: can only be pasted after this round
        int r = round;
        obtainData(nx, d -> {
            if (!running || round != r || d == null || prebuilt != null || plan.get(r) != nx) return;
            Map<String, String> choice = Variants.pick(d, rnd);
            prebuilt = new Prebuilt(nx, d, choice, plugin.paster().paste("pre-build round " + (r + 1) + " " + nx.map.id(), world, nx.slot, d, choice));
        });
    }
    private void beginPre() {
        phase = Phase.PRE;
        plugin.paster().release(Set.of(cur.slot));     // older slots' chunks may unload now; this map's stay loaded
        preLeft = fastTest() ? 1 : s.preRoundSeconds;
        spawnChickens();
        MapFeatures mf = cur.map.features();
        if (mf != null && !mf.isEmpty()) {
            fx = new FeatureRuntime(world, cur.slot, mf, plugin.placer(), data, spawned, plugin);
            fx.begin();
        }
        List<Player> online = racingPlayers();
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < data.startSpawns.size(); i++) idx.add(i);
        Collections.shuffle(idx, rnd);
        int k = 0;
        for (Player p : online) {
            Racer r = racers.get(p.getUniqueId());
            r.spawnIdx = idx.isEmpty() ? 0 : idx.get(k++ % idx.size());
            placeAtStart(p, r, r.spawnIdx, true);
        }
        Kit kit = cur.map.kit();
        if (fastTest()) {
            McmFx.title(online, "§6§l" + cur.map.displayName(), "", 0, 20, 0);
            countdownTask = McmFx.countdown(plugin, online, 1, "§7Chaos begins in...", () -> { countdownTask = null; go(); });
        } else McmFx.titleCard(online, "§6§l" + cur.map.displayName(), "§7Round " + round + "/" + s.rounds + " §8- §e" + cur.map.type().label());
        ctx.broadcast("§6Round " + round + "/" + s.rounds + ": §e§l" + cur.map.displayName() + " §7(" + cur.map.type().label() + ") §8- §7" + kitText(kit, online.isEmpty() ? null : online.get(0))
                + (cur.map.credit() != null ? " §8(Map by §7" + cur.map.credit() + "§8)" : ""));
        ctx.setTimer(preLeft, s.preRoundSeconds, round <= 1 ? McmGameContext.GAME_STARTING_IN : McmGameContext.ROUND_STARTS_IN);
        ctx.setSidebarLines(sidebar());
    }

    /**
     * Round announcement of the kit, counted from what a racer actually holds after {@link #giveKit} (base kit +
     * the map's extraItems), so it can't drift from the real inventory.
     */
    private String kitText(Kit kit, Player sample) {
        Map<Material, Integer> have = new LinkedHashMap<>();
        if (sample != null) {
            for (ItemStack it : sample.getInventory().getContents())
                if (it != null && !it.getType().isAir()) have.merge(it.getType(), it.getAmount(), Integer::sum);
        } else {
            // nobody online to look at: same computation as giveKit
            if (kit.bridging()) { have.put(Material.WHITE_CONCRETE, s.concrete); have.put(s.pickaxe, 1); }
            if (kit != Kit.ELYTRA_FIREWORKS && s.snowballs > 0 && s.raceSnowballs) have.put(Material.SNOWBALL, s.snowballs);
            if (kit == Kit.ELYTRA_FIREWORKS) { have.put(Material.ELYTRA, 1); if (kitRockets() > 0) have.put(Material.FIREWORK_ROCKET, kitRockets()); }
            for (String x : data.extraItems) { ItemStack it = parseItem(x); if (it != null) have.merge(it.getType(), it.getAmount(), Integer::sum); }
        }
        List<String> parts = new ArrayList<>();
        if (kit == Kit.BOAT) parts.add("You start in a boat");
        if (kit == Kit.ELYTRA_FIREWORKS || have.containsKey(Material.ELYTRA)) parts.add("Elytra");
        int concrete = 0;
        for (Iterator<Map.Entry<Material, Integer>> it = have.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Material, Integer> e = it.next();
            if (e.getKey().name().endsWith("_CONCRETE")) { concrete += e.getValue(); it.remove(); }
        }
        if (concrete > 0) parts.add((s.infiniteBlocks ? "endless" : String.valueOf(concrete)) + " team concrete");
        have.remove(Material.ELYTRA);
        for (Map.Entry<Material, Integer> e : have.entrySet()) parts.add(itemText(e.getKey(), e.getValue()));
        String list = parts.isEmpty() ? "No items" : String.join(", ", parts);
        String tail = switch (kit) {
            case CONCRETE_PICKAXE_SNOWBALLS -> " Break rival bridges!";
            case SNOWBALLS_ONLY -> " No building on this one.";
            case BOAT -> "";
            case ELYTRA_FIREWORKS -> " The floor drops " + (s.elytraFloorDelaySeconds > 0 ? s.elytraFloorDelaySeconds + " s after GO - shove!" : "at GO!");
        };
        String fall = cur.map.lethalFallHeight() > 0 ? " §cBig falls only end well in water!" : "";
        MapFeatures mf = cur.map.features();
        StringBuilder ft = new StringBuilder();
        if (mf != null && !mf.isEmpty()) {
            if (!mf.refills.isEmpty()) ft.append(" §6Gold rings refill rockets.");
            if (!mf.depots.isEmpty()) ft.append(" §bLost your boat? Depots give a fresh one.");
            boolean air = kit == Kit.ELYTRA_FIREWORKS;
            if (mf.course != null && mf.course.mandatory()) ft.append(" §e" + mf.laps + (mf.laps == 1 ? " lap" : " laps") + "§b: "
                    + (air ? "fly through the rings in order - missing one sends you back!" : "pass the glowing checkpoints in order - skipping one sends you back!")
                    + (mf.zones.stream().anyMatch(z -> z.kind() == MapFeatures.ZoneKind.BOOST) ? " Boost zones push you along the lane." : "")
                    + (mf.zones.stream().anyMatch(z -> z.kind() == MapFeatures.ZoneKind.AIR_BOOST) ? " Every ring boosts you (§6orange§b = surge, §alime§b = lift)." : "")
                    + (mf.laneGuard != null ? " Leaving the ice sends you back." : ""));
            else if (!mf.sections.isEmpty()) ft.append(" §b" + mf.sections.size() + " sections: dying sends you back to the start of your section"
                    + (mf.respawnRockets > 0 ? " with one weak rocket." : "."));
            else if (!mf.checkpoints.isEmpty() && !mf.respawnAtStart) ft.append(" §bCheckpoints save your progress.");
            if (!mf.gates.isEmpty() && s.bonusEnabled) ft.append(" §aLime = easy§7, §6orange = medium +" + coins(s.tierPoints(1)) + "§7, §cred = hard +" + coins(s.tierPoints(2))
                    + " §7per section (best per section, max " + coins(s.bonusCap) + " coins, paid if you finish)!");
            if (cur.map.kit() == Kit.ELYTRA_FIREWORKS) ft.append(" §cYou have one heart: crashing into a wall or a hard landing sends you back to "
                    + (!mf.sections.isEmpty() ? "the start of your section!" : mf.respawnAtStart ? "the start!" : "your checkpoint!"));
            else if (mf.crashKills && s.crashKills) ft.append(" §cCrashing into a wall or a hard landing sends you back to your checkpoint!");
            if (!mf.movers.isEmpty() || !mf.toggles.isEmpty()) ft.append(" §cMind the moving traps.");
        }
        return list + "." + tail + fall + ft;
    }

    private static String itemText(Material m, int n) {
        String name = switch (m) {
            case FIREWORK_ROCKET -> "firework";
            case SNOWBALL -> "snowball";
            default -> m.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        };
        if (m.getMaxStackSize() == 1 && n == 1) return name;
        return n + " " + name + (n == 1 || name.endsWith("s") ? "" : "s");
    }

    /** Round length: the map's own {@code roundSeconds()} if it sets one (imported maps), else config round-seconds. */
    private int roundSecs() {
        Integer o = cur == null ? null : s.roundSecondsByMap.get(cur.map.id());
        if (o != null && o > 0) return o;
        int m = cur == null ? 0 : cur.map.roundSeconds();
        int v = m > 0 ? m : s.roundSeconds;
        return s.maxRoundSeconds > 0 ? Math.min(v, s.maxRoundSeconds) : v;
    }

    private void go() {
        if (!running || phase != Phase.PRE) return;
        phase = Phase.RUNNING;
        timeLeft = roundSecs();
        goMillis = System.currentTimeMillis();
        goTick = tick;
        for (Racer r : racers.values()) { r.stages.clear(); markStage(r); }   // owner 2026-12-07: position HUD, everyone at the start stage
        recordRound(cur.map.displayName());
        int ox = plugin.placer().ox(cur.slot), oy = plugin.placer().oy(), oz = plugin.placer().oz(cur.slot);
        for (TgMapData.Pos p : data.startBarrier) world.getBlockAt(ox + p.x(), oy + p.y(), oz + p.z()).setType(Material.AIR, false);
        // elytra maps: the gantry floor stays a few seconds after GO so racers can punch each other off it
        boolean holdFloor = cur.map.kit() == Kit.ELYTRA_FIREWORKS && s.elytraFloorDelaySeconds > 0 && !data.dropFloor.isEmpty();
        if (holdFloor) {
            int r = round;
            TgMapData d = data;
            delay(s.elytraFloorDelaySeconds * 20L, () -> { if (phase == Phase.RUNNING && round == r && data == d) dropFloor(); });
        } else dropFloor();
        if (!data.startBarrier.isEmpty()) {
            TgMapData.Pos p = data.startBarrier.get(data.startBarrier.size() / 2);
            McmFx.soundAt(new Location(world, ox + p.x(), oy + p.y(), oz + p.z()), Sound.BLOCK_GLASS_BREAK, 2f, 0.8f);
        } else if (data.startBarrier.isEmpty() && data.dropFloor.isEmpty()) {
            plugin.getLogger().warning("Race map " + cur.map.id() + " has no start barrier; players were only held by the strip check.");
        }
        ctx.setTimer(timeLeft, roundSecs(), McmGameContext.TIME_LEFT);
        ctx.setSidebarLines(sidebar());
        if (fx != null && fx.features().course != null) {
            for (Racer r : racers.values()) r.lapStartMs = goMillis;
            McmFx.title(racingPlayers(), "§e§lLAP 1/" + fx.features().laps, "§7Pass every glowing checkpoint in order", 2, 30, 10);
        }
        prebuildNext();
    }

    private void dropFloor() {
        if (data.dropFloor.isEmpty()) return;
        int ox = plugin.placer().ox(cur.slot), oy = plugin.placer().oy(), oz = plugin.placer().oz(cur.slot);
        if (data.dropSlideAxis == 0) {
            for (TgMapData.Pos p : data.dropFloor) world.getBlockAt(ox + p.x(), oy + p.y(), oz + p.z()).setType(Material.AIR, false);
            McmFx.sound(racingPlayers(), Sound.BLOCK_PISTON_CONTRACT, 1f, 0.6f);
            return;
        }
        // owner 2026-12-06 (TSF, like MCC): the hatch slides open - rows retract one by one away from the seam, step-ticks apart.
        // Every racer standing on it is held on the spot until the last cell under their feet has opened.
        TreeMap<Integer, List<TgMapData.Pos>> byTick = new TreeMap<>();
        for (TgMapData.Pos p : data.dropFloor) byTick.computeIfAbsent(data.dropOpenTicks(p), k -> new ArrayList<>()).add(p);
        for (Player pl : racingPlayers()) {
            Racer r = racers.get(pl.getUniqueId());
            if (r == null || !pl.getWorld().equals(world)) continue;
            Location l = pl.getLocation();
            double x = lx(l.getX()), y = ly(l.getY()), z = lz(l.getZ());
            int wait = -1;
            for (TgMapData.Pos p : data.dropFloor) {
                if (y < p.y() + 0.5 || y > p.y() + 2.5) continue;                       // feet within two blocks above the floor
                if (x + 0.3 < p.x() || x - 0.3 > p.x() + 1 || z + 0.3 < p.z() || z - 0.3 > p.z() + 1) continue;
                wait = Math.max(wait, data.dropOpenTicks(p));
            }
            if (wait > 0) { r.holdUntil = tick + wait; r.holdAt = l; r.quietHold = true; }
        }
        int r0 = round;
        TgMapData d0 = data;
        for (Map.Entry<Integer, List<TgMapData.Pos>> e : byTick.entrySet()) {
            List<TgMapData.Pos> cells = e.getValue();
            boolean first = e.getKey() == byTick.firstKey(), last = e.getKey().equals(byTick.lastKey());
            Runnable open = () -> {
                if (phase != Phase.RUNNING || round != r0 || data != d0) return;
                for (TgMapData.Pos p : cells) world.getBlockAt(ox + p.x(), oy + p.y(), oz + p.z()).setType(Material.AIR, false);
                if (first) McmFx.sound(racingPlayers(), Sound.BLOCK_PISTON_CONTRACT, 1f, 0.6f);
                if (last) McmFx.sound(racingPlayers(), Sound.BLOCK_IRON_TRAPDOOR_OPEN, 1f, 0.7f);
            };
            if (e.getKey() <= 0) open.run(); else delay(e.getKey(), open);
        }
    }

    private void endRound(String why) {
        if (!running || (phase != Phase.RUNNING && phase != Phase.PRE)) return;
        phase = Phase.INTERMISSION;
        if (countdownTask != null) { countdownTask.cancel(); countdownTask = null; }
        List<Player> online = participants();
        McmFx.title(online, "§c§lRound Over!", "§7" + why, 5, 40, 10);
        McmFx.sound(online, Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 0.7f);
        // owner 2026-12-04: MCC chat recap, top 10 finish times of the round (core 3.9.0+); older cores keep the plain top-5 list
        boolean timesShown = false;
        if (!roundTimes.isEmpty()) {
            try {
                // owner 2026-12-12: top 5 per round (MCC)
                Map<UUID, Long> top5 = new LinkedHashMap<>();
                for (Map.Entry<UUID, Long> e : roundTimes.entrySet()) { if (top5.size() >= 5) break; top5.put(e.getKey(), e.getValue()); }
                ctx.recapTimes("Round " + round + " fastest times (" + cur.map.displayName() + "):", top5, true);
                timesShown = true;
            } catch (Throwable ignored) { }
        }
        StringBuilder sb = new StringBuilder(timesShown ? "" : "§6Round " + round + " results §8(" + cur.map.displayName() + ")§7:");
        for (int i = 0; !timesShown && i < Math.min(5, finishOrder.size()); i++) {
            Racer r = racers.get(finishOrder.get(i));
            sb.append("\n §e").append(ordinal(i + 1)).append(" §f").append(r.name);
            if (r.roundBonus > 0) sb.append(" §6+").append(coins(r.roundBonus)).append(" line");
        }
        List<String> bl = new ArrayList<>();
        for (UUID id : finishOrder) { Racer r = racers.get(id); if (r != null && r.roundBonus > 0) bl.add(r.name + " +" + coins(r.roundBonus)); }
        if (!bl.isEmpty()) sb.append("\n §6Line bonus: §e").append(String.join("§7, §e", bl));
        int dnf = 0;
        for (Player p : online) { Racer r = racers.get(p.getUniqueId()); if (r != null && !r.finished) dnf++; }
        if (finishOrder.isEmpty()) sb.append("\n §7Nobody made it to the other side.");
        if (dnf > 0) sb.append("\n §8").append(dnf).append(" did not finish (0 coins)");
        String extraLines = sb.toString().strip();
        if (!extraLines.isEmpty()) ctx.broadcast(extraLines);
        // owner 2026-12-12 (results site "Whole team finished")
        if (!bonusSides.isEmpty()) {
            List<String> wl = new ArrayList<>();
            for (String side : bonusSides) wl.add(McmFx.sideLabel(ctx, side));
            ctx.broadcast("§e[▶] §fWhole team made it: " + String.join("§f, ", wl));
        }
        // owner 2026-12-12 (MCC): the round winner in one chat line
        if (!finishOrder.isEmpty() && racers.get(finishOrder.get(0)) != null)
            ctx.broadcast("§bThe winner of this round is " + McmFx.sideColor(ctx, racers.get(finishOrder.get(0)).side) + racers.get(finishOrder.get(0)).name + "§b!");   // owner 2026-12-15 (MCC wording, cyan)
        for (Player p : online) {
            Racer r = racers.get(p.getUniqueId());
            if (r == null) continue;
            if (p.isInsideVehicle()) p.leaveVehicle();
            p.getInventory().clear();
            p.setGlowing(false);
            p.removePotionEffect(PotionEffectType.SLOWNESS);
            r.glowing = false;
            if (p.getWorld().equals(world)) p.setGameMode(GameMode.SPECTATOR);
        }
        cleanupRound();
        ctx.setSidebarLines(sidebar());
        long wait = fastTest() ? 10L : s.intermissionSeconds * 20L;
        if (round < plan.size()) delay(wait, () -> prepareRound(round + 1));
        else delay(wait, this::finalResults);
    }

    private void finalResults() {
        phase = Phase.RESULTS;
        // owner 2026-12-15: team ranking = coins credited to each team this game (with the short-team boost),
        // the same numbers as the sidebar and the end-of-game recap
        Map<String, Integer> sidePts = new HashMap<>();
        for (Racer r : racers.values()) if (r.side != null) sidePts.put(r.side, ctx.sidePoints(r.side) - sideStart.getOrDefault(r.side, 0));
        List<String> order = new ArrayList<>(sidePts.keySet());
        order.sort((a, b) -> Integer.compare(sidePts.get(b), sidePts.get(a)));
        List<String> det = new ArrayList<>();
        for (String k : order) det.add(sidePts.get(k) + " coins");
        List<Racer> top = new ArrayList<>(racers.values());
        top.sort((a, b) -> Integer.compare(b.points, a.points));
        // owner 2026-12-15: keep this top-5 list (owner likes it)
        StringBuilder sb = new StringBuilder("§6§lRace - final §7(coins this game):");
        for (int i = 0; i < Math.min(5, top.size()); i++)
            sb.append("\n §e#").append(i + 1).append(" §f").append(top.get(i).name).append(" §7- §6").append(coins(top.get(i).points));
        ctx.broadcast(sb.toString());
        for (Player p : participants()) {
            Racer r = racers.get(p.getUniqueId());
            if (r != null) p.sendMessage("§7Your rounds: " + placesText(r) + " §8| §7coins: §6" + coins(r.points));
        }
        if (fastTest()) { delay(10, this::endGame); return; }
        revealTask = McmFx.placementReveal(plugin, ctx, order, det, () -> { revealTask = null; endGame(); });
    }

    // ===================================================================== players

    private List<Player> participants() {
        List<Player> out = new ArrayList<>();
        if (ctx == null) return out;
        for (Player p : ctx.participants()) if (p.isOnline() && racers.containsKey(p.getUniqueId())) out.add(p);
        return out;
    }

    /** Online participants in the game world (racing or not). */
    private List<Player> racingPlayers() {
        return participants();
    }

    private void placeAtStart(Player p, Racer r, int spawnIdx, boolean first) {
        TgMapData.Spawn sp = data.startSpawns.get(Math.floorMod(spawnIdx, data.startSpawns.size()));
        List<TgMapData.Spawn> bs = data.boatSpawns.isEmpty() ? data.startSpawns : data.boatSpawns;
        placeAt(p, r, sp, bs.get(Math.floorMod(spawnIdx, bs.size())), first);
    }

    /** Put a racer at {@code sp} (boat maps: seated in a fresh boat at {@code boatSp}) with a fresh kit. */
    private void placeAt(Player p, Racer r, TgMapData.Spawn sp, TgMapData.Spawn boatSp, boolean first) {
        if (p.isInsideVehicle()) p.leaveVehicle();
        removeBoat(r);
        Location l = plugin.placer().loc(world, cur.slot, sp);
        p.setFallDistance(0f);
        p.setVelocity(new Vector());
        p.setFireTicks(0);
        r.airPeakY = Double.NaN;
        r.lastLoc = null;
        r.vel = new Vector();
        r.glided = false; r.groundTicks = 0; r.holdUntil = 0; r.holdAt = null; r.quietHold = false; r.launchOnRelease = false;
        Kit kit = cur.map.kit();
        if (kit == Kit.ELYTRA_FIREWORKS) { oneHeart(p, true); p.setHealth(maxHealth(p)); } else oneHeart(p, false);
        if (first) {
            p.setGameMode(kit.bridging() ? GameMode.SURVIVAL : GameMode.ADVENTURE);
            p.setAllowFlight(false);
            p.setFlying(false);
            p.setHealth(Math.max(1, maxHealth(p)));
            p.setFoodLevel(20);
            p.setSaturation(20f);
            for (PotionEffect pe : p.getActivePotionEffects()) p.removePotionEffect(pe.getType());
            p.setGlowing(false);
            r.glowing = false;
        } else if (p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE) {
            p.setGameMode(kit.bridging() ? GameMode.SURVIVAL : GameMode.ADVENTURE);
        }
        // Client-side pushing is off through the per-viewer COLLISION_RULE NEVER teams (ScoreTeams / core mcmn_*). Those live on the
        // players' own scoreboards, which the SERVER's push logic never reads (it reads the main scoreboard), so with hide-racers the
        // racer is also made non-collidable (no server push either). Snowball games keep it collidable: on Paper setCollidable(false)
        // also makes a living entity un-pickable, so projectiles would fly straight through it.
        p.setCollidable(racerCollidable());
        if (p.isGliding()) p.setGliding(false);
        if (kit == Kit.BOAT) {
            seatInBoat(p, r, boatSp == null ? sp : boatSp);
        } else {
            p.teleport(l);
        }
        giveKit(p, kit);
        r.offTicks = 0; r.noBoatTicks = 0; r.goodSet = false;
        if (fx != null) refreshMarker(p, r);
    }

    /** Course maps: show this racer (only) the glowing marker of their next gate. */
    private void refreshMarker(Player p, Racer r) {
        if (fx == null || fx.features().course == null || !fx.features().course.mandatory() || fx.markerCount() == 0) return;
        if (r.finished) { fx.showMarkers(p, java.util.Set.of()); return; }
        fx.showMarkers(p, fx.markersFor(Math.max(0, r.checkpoint) + 1));       // every alternate of the next order (or the lap line)
    }

    /** Respawn immunity (ticks): no mover hit, lane guard or wrong-way check right after a respawn / put-back. */
    private static final int IMMUNE_TICKS = 60;
    /** Elytra map, put back at the start after GO: held on the spot this long before dropping (respawn-at-start). */
    private static final int START_HOLD_TICKS = 40;
    /** Elytra map with respawn-sections: held at a section start this long, then launched at SECTION_LAUNCH_SPEED (blocks / tick). */
    private static final int SECTION_HOLD_TICKS = 30;
    private static final double SECTION_LAUNCH_SPEED = 0.9;
    /** Elytra map: touching the ground after having glided (no rockets) sends the racer back. Owner 2026-12-06: instant, like
     *  MCC's Terra Swoop Force (2 ticks only so a one-tick skim of a block edge is not a landing). */
    private static final int LANDED_TICKS = 2;

    /** Course heading (Minecraft yaw) of the nearest map route point within 12 blocks of the local position, else {@code fallback}. */
    float courseYaw(double lxp, double lzp, float fallback) {
        MapFeatures mf = cur == null ? null : cur.map.features();
        if (mf == null) return fallback;
        double best = 1e9; float yaw = fallback;
        for (MapFeatures.Route rt : mf.routes) {
            double[] h = rt.heading(lxp, lzp, 12.0);
            if (h != null && h[1] < best) { best = h[1]; yaw = (float) h[0]; }
        }
        return yaw;
    }

    /**
     * Where a boat may sit at {@code l}: the top of the highest solid block from 1 above to 6 below (+ a hair), so a boat
     * is never spawned inside or below the floor and never hovers. Same x / z / yaw.
     */
    private Location onSurface(Location l) {
        int bx = l.getBlockX(), bz = l.getBlockZ();
        int top = (int) Math.floor(l.getY()) + 1;     // NOT +2: under a bridge (Frozen Canal) the deck is 2 above the lane and a +2 scan seated the boat on top of it
        for (int y = top; y >= top - 6; y--) {
            Block b = world.getBlockAt(bx, y, bz);
            if (b.isPassable() || b.isLiquid()) continue;
            double sy = b.getBoundingBox().getMaxY();
            if (sy <= 0) continue;
            Location out = l.clone();
            // Vanilla boats only get FLOOR friction (ice 0.98) when their bottom is within 0.001 of the block top (Boat#getStatus ON_LAND);
            // otherwise status IN_AIR = 0.9 drag, i.e. "ice feels like water". Boats here have gravity OFF (boatNoCollide) so they never settle:
            // the old +0.02 hover therefore stayed in the air for good. Sit 0.0004 above the surface, inside the 0.001 window.
            out.setY(sy + 0.0004);
            return out;
        }
        return l;
    }

    /** Fresh boat at {@code b} (on the surface block there, facing along the course), racer seated in it (their previous boat is removed). */
    private void seatInBoat(Player p, Racer r, TgMapData.Spawn b) {
        Location bl = plugin.placer().loc(world, cur.slot, b);
        bl.setYaw(phase == Phase.RUNNING ? courseYaw(b.x(), b.z(), b.yaw()) : b.yaw());
        bl.setPitch(0f);
        seatInBoatAt(p, r, bl);
    }

    /** Boat at the world location {@code at} (surface-corrected), yaw as given; the racer is placed with the same yaw, then mounted. */
    private void seatInBoatAt(Player p, Racer r, Location at) {
        if (p.isInsideVehicle()) p.leaveVehicle();
        removeBoat(r);
        Location bl = onSurface(at);
        bl.setYaw(at.getYaw()); bl.setPitch(0f);
        p.teleport(bl);                                           // client gets position and yaw first
        Boat boat = world.spawn(bl, Boat.class, e -> {
            e.addScoreboardTag(ENT_TAG);
            e.setPersistent(false);
            e.setRotation(bl.getYaw(), 0f);
            boatNoCollide(e);
        });
        spawned.add(boat);
        r.boat = boat;
        boat.addPassenger(p);
        if (s.hideRacers) hideRacersSync();
        r.immuneUntil = tick + IMMUNE_TICKS;
        r.offTicks = 0; r.noBoatTicks = 0;
        r.airTicks = 0; r.settledTicks = 0; glide.reset(p.getUniqueId());   // a new boat starts with no grounded speed to restore
        if (plugin.getConfig().getBoolean("debug-hits", false))
            plugin.getLogger().info(String.format("Race seat: %s boat at local (%.1f, %.2f, %.1f) yaw %.0f", p.getName(), lx(bl.getX()), ly(bl.getY()), lz(bl.getZ()), bl.getYaw()));
    }

    /** Scoreboard team (main scoreboard: the server's entity push logic reads it) with collision rule NEVER: boats pass through each other. */
    static final String BOAT_TEAM = "race_boats_nc";

    private void boatNoCollide(Boat b) {
        MapFeatures mf = cur == null ? null : cur.map.features();
        if (mf != null && mf.boatCollision) return;                    // map switch boat-collision: true
        // Pass-through needs setNoPhysics(true) (without it the server-side boats bump: bot test T8). But a no-physics boat on the SERVER keeps
        // applying gravity (-0.04 / tick) with no floor collision: it sinks into the ice while the passenger's client drives its own copy, then the
        // server's "moved wrongly" check snaps the client's boat down into the floor ("boat glitches into the floor"). So gravity is off too.
        b.setNoPhysics(true);
        b.setGravity(false);
        // owner 2026-12-06 ("invisible boats you get stuck inside"): a boat is a HARD collider (like a shulker: Boat#canBeCollidedWith is
        // always true), and the server checks every client boat move against hard colliders (ServerGamePacketListenerImpl
        // handleMoveVehicle -> hasNewCollision -> CollisionUtil.getEntityHardCollisions). Neither hideEntity (client only), the
        // COLLISION_RULE team (push only) nor setNoPhysics (the boat's own server move) covers that check, so a racer driving into a
        // hidden boat was snapped back every packet. Clearing the hard-collider flag BEFORE the boat is added to the world (this runs
        // in the spawn consumer) keeps it out of the hard-collision lists for its whole life, so race boats never block anything.
        noHardCollision(b);
        org.bukkit.scoreboard.Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
        org.bukkit.scoreboard.Team t = sb.getTeam(BOAT_TEAM);
        if (t == null) {
            t = sb.registerNewTeam(BOAT_TEAM);
            t.setOption(org.bukkit.scoreboard.Team.Option.COLLISION_RULE, org.bukkit.scoreboard.Team.OptionStatus.NEVER);
        }
        t.addEntry(b.getUniqueId().toString());
    }

    private static java.lang.reflect.Field hardField;
    private static boolean hardFieldFailed;

    /**
     * Paper 1.21.1 (Moonrise): NMS Entity.isHardColliding (private final, set in the constructor) decides whether an entity is put in
     * the chunk sections' hard-collider lists and whether its own moves query every entity. Must be called before the entity is
     * added to the world (spawn consumer), so add / remove from those lists stay consistent. Reflection on the Mojang-mapped
     * server; logs once and does nothing if the field is not there (another server version).
     */
    private void noHardCollision(Entity e) {
        if (hardFieldFailed) return;
        try {
            Object h = e.getClass().getMethod("getHandle").invoke(e);
            if (hardField == null) {
                Class<?> c = h.getClass();
                while (c != null && hardField == null) {
                    try { hardField = c.getDeclaredField("isHardColliding"); } catch (NoSuchFieldException ignored) { c = c.getSuperclass(); }
                }
                if (hardField == null) throw new NoSuchFieldException("isHardColliding");
                hardField.setAccessible(true);
            }
            hardField.setBoolean(h, false);
        } catch (Throwable t) {
            hardFieldFailed = true;
            plugin.getLogger().warning("Race: cannot clear the boat hard-collision flag (" + t + "); hidden boats may still block each other on this server version");
        }
    }

    /** Racers never interact physically: race.hide-racers on and the map has not asked for real boat collisions. */
    boolean noRacerCollisions() {
        if (s == null || !s.hideRacers) return false;
        MapFeatures mf = cur == null ? null : cur.map.features();
        return mf == null || !mf.boatCollision;
    }

    /**
     * Player pushing: off on the client through the NEVER teams (ScoreTeams, core mcmn_*); setCollidable(false) also stops the server's
     * own push logic (Paper LivingEntity#isPushable / canCollideWithBukkit). It stays on when snowballs or punching are in play, because a
     * non-collidable player is not hit by projectiles (and is not pickable).
     */
    private boolean racerCollidable() { return !noRacerCollisions() || s.raceSnowballs || s.punching; }

    boolean isRaceBoat(Entity e) { return e instanceof Boat && e.getScoreboardTags().contains(ENT_TAG); }

    /** Per-racer grounded speed and the in-air speed restore for race boats (boatSettle). */
    private final BoatGlide glide = new BoatGlide();

    /**
     * Boats have gravity OFF (boatNoCollide), so after a step down or a slope a client-driven boat would hover where it was ("my boat is
     * floating"). The client simulates its own boat with the synced NoGravity flag, and a hovering boat is status IN_AIR (0.9 drag per tick),
     * so the old rule (gravity on after 2 ticks seen above the floor, plus the ping before the flag arrives) bled half the speed before the
     * boat even started to fall (owner 2026-12-06: "every time a boat goes down a block it loses its momentum").
     * Now: gravity goes on as soon as the boat is above the floor OR a lower floor / gap is on its path within the next 2 + ping ticks, so the
     * flag is on the client before the boat leaves the edge and it drops at once like a vanilla boat (gravity on a ridden boat is client-only
     * physics: the server never simulates a ridden boat). It goes off again only once the boat rests on the floor (not falling) with no drop
     * ahead, keeping the 0.0004 seat inside the 0.001 floor-friction window. While airborne, BoatGlide gives the boat back its grounded
     * horizontal speed (never more), cancelling vanilla's 0.9 in-air drag. Boats over water are left alone.
     */
    private void boatSettle(Player p, Racer r) {
        if (!(p.getVehicle() instanceof Boat boat) || !boat.getScoreboardTags().contains(ENT_TAG)) { r.airTicks = 0; glide.reset(p.getUniqueId()); return; }
        MapFeatures mf = cur == null ? null : cur.map.features();
        if (mf != null && mf.boatCollision) return;                    // vanilla physics boats settle by themselves
        Location bl = boat.getLocation();
        double sy = BoatGlide.floorTop(world, bl.getX(), bl.getY(), bl.getZ());
        if (sy == BoatGlide.LIQUID) return;
        double gap = Double.isNaN(sy) ? 13.0 : bl.getY() - sy;          // no floor within 12 blocks: a deep drop, fall
        int rtt = Math.max(0, Math.min(6, (int) Math.round(p.getPing() / 50.0)));
        // owner 2026-12-09 (rubber banding "half the time for me, every time for others"): a tick with no move packet from the
        // client (network jitter: 0 packets one tick, 2 the next) reads as "standing still". At an edge that made dropAhead false
        // and switched gravity OFF a tick after it was switched on, so the NoGravity flag flickered and the client's boat could
        // hover off the edge with in-air drag. Such a tick now changes nothing, and gravity only goes off after 3 grounded ticks.
        boolean fresh = r.vel.lengthSquared() > 1e-8;
        boolean gravBefore = boat.hasGravity();
        if (fresh) {
            boolean ahead = BoatGlide.dropAhead(world, bl.getX(), bl.getY(), bl.getZ(), r.vel.getX(), r.vel.getZ(), 2 + rtt);
            if (gap > 0.12 || ahead) {
                r.airTicks++;
                r.settledTicks = 0;
                if (!boat.hasGravity()) boat.setGravity(true);
            } else if (gap <= 0.03 && Math.abs(r.vel.getY()) < 0.01) {
                r.airTicks = 0;
                if (++r.settledTicks >= 3 && boat.hasGravity()) boat.setGravity(false);
            } else r.settledTicks = 0;
        }
        boolean pushed = glide.step(boat, p.getUniqueId(), r.vel, gap, rtt, tick >= r.slowUntil);
        // debug-hits: one line per notable tick (push sent, gravity flag change, airborne tick with no move packet) with the
        // racer's ping, so a playtest log shows whether a rubber band lines up with missed packets / high ping
        if (plugin.getConfig().getBoolean("debug-hits", false) && (pushed || gravBefore != boat.hasGravity() || (!fresh && gap > 0.05)))
            plugin.getLogger().info(String.format(Locale.ROOT, "Race glide: %s ping %dms gap %.2f vel %.2f,%.2f,%.2f%s%s%s tick %d", p.getName(), p.getPing(), gap,
                    r.vel.getX(), r.vel.getY(), r.vel.getZ(), pushed ? " PUSH" : "", gravBefore != boat.hasGravity() ? (boat.hasGravity() ? " GRAV-ON" : " GRAV-OFF") : "",
                    fresh ? "" : " NO-PACKET", tick - goTick));
    }

    /**
     * owner 2026-12-07 (/pfb #95/#96 "my boat randomly stops"): a ridden boat's motion goes to its rider only, never through
     * setVelocity. The server zeroes a ridden boat's motion every tick, so after a setVelocity the entity tracker later sends that
     * zero to the client (boats: on their 10-tick motion update) and the boat stops dead. See BoatGlide#sendToRider.
     */
    static void pushVehicle(org.bukkit.entity.Entity ve, Vector v) {
        if (ve instanceof Boat b && BoatGlide.sendToRider(b, v)) return;
        ve.setVelocity(v);
    }

    private static void boatTeamDrop(Boat b) {
        org.bukkit.scoreboard.Team t = Bukkit.getScoreboardManager().getMainScoreboard().getTeam(BOAT_TEAM);
        if (t != null && b != null) t.removeEntry(b.getUniqueId().toString());
    }

    private static void boatTeamClear() {
        org.bukkit.scoreboard.Team t = Bukkit.getScoreboardManager().getMainScoreboard().getTeam(BOAT_TEAM);
        if (t != null) try { t.unregister(); } catch (IllegalStateException ignored) {}
    }

    private static double maxHealth(Player p) {
        AttributeInstance a = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        return a == null ? 20 : a.getValue();
    }

    private static final org.bukkit.NamespacedKey ONE_HEART = new org.bukkit.NamespacedKey("mcmrace", "one_heart");

    /**
     * owner 2026-12-06: racers on an elytra map have one heart (2 HP) during the round, so a real collision (vanilla kinetic
     * FLY_INTO_WALL / FALL damage) is lethal; see {@link #elytraImpact}. A transient modifier (never saved with the player), so
     * a crash or restart cannot leave anyone at one heart; removed for finishers, spectators and at the end of the round.
     */
    static void oneHeart(Player p, boolean on) {
        AttributeInstance a = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        if (a == null) return;
        boolean has = a.getModifier(ONE_HEART) != null;
        if (on == has) return;
        if (on) {
            a.addTransientModifier(new org.bukkit.attribute.AttributeModifier(ONE_HEART, 2.0 - a.getBaseValue(),
                    org.bukkit.attribute.AttributeModifier.Operation.ADD_NUMBER));
            p.setHealth(Math.min(p.getHealth(), a.getValue()));
        } else {
            a.removeModifier(ONE_HEART);
            p.setHealth(a.getValue());
        }
    }

    private void giveKit(Player p, Kit kit) {
        PlayerInventory inv = p.getInventory();
        inv.clear();
        inv.setArmorContents(null);
        switch (kit) {
            case CONCRETE_PICKAXE_SNOWBALLS -> {
                ChatColor c = McmFx.sideColor(ctx, McmFx.sideKeyOf(ctx, p));
                Material concrete = McmFx.concreteOf(c);
                int left = s.concrete, slot = 0;
                while (left > 0 && slot < 9) {
                    int n = Math.min(64, left);
                    inv.setItem(slot == 1 ? 3 : slot, new ItemStack(concrete, n));
                    left -= n; slot = slot == 0 ? 3 : slot + 1;
                }
                inv.setItem(1, unbreakable(new ItemStack(s.pickaxe)));
                giveSnowballs(inv, 2);
            }
            case SNOWBALLS_ONLY, BOAT -> {
                giveSnowballs(inv, 0);
            }
            case ELYTRA_FIREWORKS -> {
                inv.setChestplate(unbreakable(new ItemStack(Material.ELYTRA)));
                if (kitRockets() > 0) inv.setItem(0, new ItemStack(Material.FIREWORK_ROCKET, kitRockets()));
            }
        }
        for (String x : data.extraItems) {
            ItemStack it = parseItem(x);
            if (it != null) inv.addItem(it);
        }
        inv.setHeldItemSlot(0);
        p.updateInventory();
    }

    /** Firework rockets in the elytra kit: the map's own count (MapFeatures.kitRockets) or config kit.fireworks. */
    private int kitRockets() {
        MapFeatures mf = cur == null ? null : cur.map.features();
        return mf != null && mf.kitRockets != null ? Math.max(0, mf.kitRockets) : s.fireworks;
    }

    /** E3: top a racer up to the map's rocket floor (MapFeatures.minRockets). */
    private void topUpRockets(Player p, Racer r) {
        MapFeatures mf = cur == null ? null : cur.map.features();
        if (mf == null || mf.minRockets <= 0 || cur.map.kit() == Kit.BOAT) return;
        int have = 0;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && it.getType() == Material.FIREWORK_ROCKET) have += it.getAmount();
        if (have >= mf.minRockets) return;
        p.getInventory().addItem(new ItemStack(Material.FIREWORK_ROCKET, mf.minRockets - have));
        temp(r, "§6Rockets topped up");
    }

    /** E2: put the racer into a glide one tick later (a teleported player is not gliding; Ace Race scheduleGlide). */
    private void glideNextTick(Player p) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || !running || p.isGliding()) return;
            @SuppressWarnings("deprecation") boolean ground = p.isOnGround();
            ItemStack chest = p.getInventory().getChestplate();
            if (!ground && chest != null && chest.getType() == Material.ELYTRA) p.setGliding(true);
        }, 1L);
    }

    private static final float[] AIM_YAW = {0, 8, -8, 16, -16, 25, -25, 35, -35, 50, -50, 70, -70, 90, -90, 120, -120, 150, -150, 180};
    private static final float[] AIM_PITCH_DELTA = {0, -10, 10, -20};
    private static final double AIM_RANGE = 24;

    /** {yaw, pitch, clear distance}: the checkpoint's aim when 24 blocks ahead are clear, else the clearest aim near it. */
    private double[] clearestAim(Location at, float yaw, float pitch) {
        double best = -1e9, by = yaw, bp = pitch, bd = 0;
        for (float dp : AIM_PITCH_DELTA)
            for (float dy : AIM_YAW) {
                float py = Math.max(-30f, Math.min(35f, pitch + dp));
                double d = clearDistance(at, yaw + dy, py);
                if (dy == 0 && dp == 0 && d >= AIM_RANGE) return new double[]{yaw, pitch, d};
                double score = d - Math.abs(dy) * 0.04 - Math.abs(dp) * 0.05;
                if (score > best) { best = score; by = yaw + dy; bp = py; bd = d; }
            }
        return new double[]{by, bp, bd};
    }

    /** Blocks a gliding racer (0.6 x 0.6) can fly from {@code at} along yaw / pitch before touching a solid block. */
    private double clearDistance(Location at, float yaw, float pitch) {
        Vector d = dirFromYawPitch(yaw, pitch);
        Vector side = new Vector(-d.getZ(), 0, d.getX());
        if (side.lengthSquared() < 1e-6) side = new Vector(1, 0, 0);
        side.normalize().multiply(0.35);
        World w = at.getWorld();
        for (double t = 0.5; t <= AIM_RANGE; t += 0.5) {
            double x = at.getX() + d.getX() * t, y = at.getY() + d.getY() * t, z = at.getZ() + d.getZ() * t;
            for (int k = 0; k < 4; k++) {
                double ox = k == 1 ? side.getX() : k == 2 ? -side.getX() : 0, oz = k == 1 ? side.getZ() : k == 2 ? -side.getZ() : 0;
                double oy = k == 3 ? 0.6 : 0.1;
                if (!w.getBlockAt((int) Math.floor(x + ox), (int) Math.floor(y + oy), (int) Math.floor(z + oz)).isPassable()) return t;
            }
        }
        return AIM_RANGE;
    }

    /** Unit vector of a Minecraft yaw / pitch (degrees). */
    static Vector dirFromYawPitch(float yaw, float pitch) {
        double ry = Math.toRadians(yaw), rp = Math.toRadians(pitch);
        return new Vector(-Math.sin(ry) * Math.cos(rp), -Math.sin(rp), Math.cos(ry) * Math.cos(rp));
    }

    /** kit.snowballs snowballs: a stack of 16 in the kit slot, the rest in the next free slots (snowballs stack to 16). */
    private void giveSnowballs(PlayerInventory inv, int slot) {
        if (!s.raceSnowballs) return;   // Race: no snowballs by default (race.snowballs)
        int left = s.snowballs;
        if (left <= 0) return;
        inv.setItem(slot, new ItemStack(Material.SNOWBALL, Math.min(16, left)));
        left -= Math.min(16, left);
        while (left > 0) { int n = Math.min(16, left); inv.addItem(new ItemStack(Material.SNOWBALL, n)); left -= n; }
    }

    private ItemStack parseItem(String spec) {
        if (spec == null || spec.isBlank()) return null;
        String sp = spec.trim();
        int count = 1;
        int last = sp.lastIndexOf(':');
        if (last > 0) {
            try { count = Integer.parseInt(sp.substring(last + 1)); sp = sp.substring(0, last); } catch (NumberFormatException ignored) {}
        }
        Material m = Material.matchMaterial(sp);
        if (m == null || !m.isItem()) { plugin.getLogger().warning("Race: unknown extra item '" + spec + "'"); return null; }
        return unbreakable(new ItemStack(m, Math.max(1, Math.min(m.getMaxStackSize(), count))));
    }

    private static ItemStack unbreakable(ItemStack it) {
        ItemMeta meta = it.getItemMeta();
        if (meta != null && it.getType().getMaxDurability() > 0) { meta.setUnbreakable(true); it.setItemMeta(meta); }
        return it;
    }

    private void removeBoat(Racer r) {
        if (r.boat != null) {
            for (Entity e : r.boat.getPassengers()) r.boat.removePassenger(e);
            boatTeamDrop(r.boat);
            r.boat.remove();
            spawned.remove(r.boat);
            r.boat = null;
        }
    }

    /** #86: a small death cue only the dying racer sees and hears (no world-broadcast particles or sounds). */
    private static void deathCue(Player p) {
        Location at = p.getLocation().add(0, 1, 0);
        p.playSound(at, Sound.ENTITY_PLAYER_HURT, 0.35f, 0.9f);
        p.spawnParticle(org.bukkit.Particle.SMOKE, at, 4, 0.2, 0.2, 0.2, 0.01);
    }

    /** Void / hazard / out of bounds: back to the start with the starting kit. */
    void respawn(Player p, boolean hazard) { respawn(p, hazard, null); }

    /** @param fallLine chat line for a lethal fall (null = a void/hazard pun). */
    private void respawn(Player p, boolean hazard, String fallLine) { respawn(p, hazard, fallLine, null, null); }

    /** @param title when set: a silent respawn with this title / subtitle instead of the chat pun (missed checkpoint, off the lane). */
    private void respawn(Player p, boolean hazard, String fallLine, String title, String sub) {
        Racer r = racers.get(p.getUniqueId());
        if (r == null || data == null) return;
        if (tick - r.lastRespawnTick < 5) return;
        r.lastRespawnTick = tick;
        Location died = p.getLocation();
        r.rings.clear();                        // a new attempt: refills can be taken again
        java.util.Arrays.fill(r.zoneCd, 0L);    // ... and every boost ring boosts again (an air respawn flies through its ring)
        r.wrongTicks = 0;
        if (fx != null) fx.arrowsReset(p);
        r.slowUntil = 0;
        // owner 2026-12-06 (TSF, respawn-at-start: "they have to redo the whole map, it's more fun"): no checkpoint / lap-start respawn
        // owner 2026-12-07 (TSF respawn-sections): back to the start of the racer's current section, never to a fine checkpoint
        boolean bySection = fx != null && !fx.features().sections.isEmpty();
        MapFeatures.Section sec = phase == Phase.RUNNING && bySection ? sectionOf(r) : null;
        boolean atStart = fx != null && (fx.features().respawnAtStart || bySection);
        MapFeatures.Checkpoint cp = phase == Phase.RUNNING && !atStart ? checkpointOf(r) : null;
        MapFeatures.Course course = fx != null && !atStart ? fx.features().course : null;
        if (plugin.getConfig().getBoolean("debug-hits", false) && phase == Phase.RUNNING)
            plugin.getLogger().info("Race respawn: " + p.getName() + " -> " + (sec != null ? "section " + sec.name() : cp != null ? "checkpoint " + cp.order() + " " + cp.name() : (course != null && course.lapSpawn() != null ? "lap start" : "start")) + (title != null ? " (" + title.replaceAll("§.", "") + ")" : "") + " tick " + (tick - goTick));
        if (sec != null && sec.spawn() != null) {
            // a section start: held in the air on the spot for a moment (like the start), then launched into a glide down the route
            placeAt(p, r, sec.spawn(), sec.spawn(), false);
            r.holdUntil = tick + SECTION_HOLD_TICKS; r.holdAt = p.getLocation(); r.quietHold = false; r.launchOnRelease = true;
            r.immuneUntil = tick + SECTION_HOLD_TICKS + IMMUNE_TICKS;
        } else if (cp != null && !cp.spawns().isEmpty()) {
            TgMapData.Spawn sp = cp.spawns().get(rnd.nextInt(cp.spawns().size()));
            TgMapData.Spawn bs = cp.boats().isEmpty() ? sp : cp.boats().get(rnd.nextInt(cp.boats().size()));
            placeAt(p, r, sp, bs, false);
            if (cp.airSpeed() > 0 && cur.map.kit() != Kit.BOAT) {          // E2: mid-air respawn, gliding, facing the next ring
                // owner 2026-12-01 (Kite Festival): a respawn aimed at a wall launched racers straight into it again and again.
                // Aim at the clearest direction near the checkpoint's own aim; with nothing clear, no push at all.
                Location at = p.getLocation();
                double[] aim = clearestAim(at, sp.yaw(), sp.pitch());
                if ((float) aim[0] != sp.yaw() || (float) aim[1] != sp.pitch()) {
                    at.setYaw((float) aim[0]); at.setPitch((float) aim[1]);
                    p.teleport(at);
                }
                double speed = aim[2] >= 8 ? cp.airSpeed() : aim[2] >= 4 ? cp.airSpeed() * 0.35 : 0.0;
                p.setVelocity(dirFromYawPitch((float) aim[0], (float) aim[1]).multiply(speed));
                glideNextTick(p);
                r.immuneUntil = tick + IMMUNE_TICKS;
            }
        } else if (phase == Phase.RUNNING && course != null && course.lapSpawn() != null) {
            placeAt(p, r, course.lapSpawn(), course.lapSpawn(), false);            // lap start: just past the lap line
        } else {
            int idx = rnd.nextInt(Math.max(1, data.startSpawns.size()));
            placeAtStart(p, r, idx, false);
            // elytra start after GO: the start floor has already opened, so the racer is held on the spot for 2 s (a floor that
            // opens again under them) instead of dropping the instant they appear; see the hold in onTick
            if (phase == Phase.RUNNING && cur.map.kit() == Kit.ELYTRA_FIREWORKS && !data.dropFloor.isEmpty()) {
                r.holdUntil = tick + START_HOLD_TICKS; r.holdAt = p.getLocation(); r.quietHold = false;
            }
        }
        if (phase == Phase.RUNNING) topUpRockets(p, r);
        if (phase == Phase.RUNNING) giveRespawnRocket(p);
        boolean elytra = cur.map.kit() == Kit.ELYTRA_FIREWORKS;
        // owner 2026-12-06 (#86 "remove the particles when people die ... really loud and big"): the E6 TSF death burst (40 dust + 3 EXPLOSION
        // particles + a firework blast for everyone within 50 blocks) is gone; crashes cluster at the same spots, so it fired over and over.
        // The dying racer gets only the quiet private cue from deathCue (already played by the crash / kill paths).
        if (phase == Phase.RUNNING && hazard && elytra && died.getWorld() == world) { /* no world effect */ }
        if (phase == Phase.RUNNING && title != null) {
            McmFx.title(p, title, sub == null ? "" : sub, 0, 40, 10);
            McmFx.sound(p, Sound.ENTITY_VILLAGER_NO, 1f, 0.9f);
            temp(r, sec != null ? "§cBack to §f" + sec.name() : cp != null ? "§cBack at checkpoint §f" + cp.name() : "§cBack at the start line");
        } else if (phase == Phase.RUNNING) {
            String name = McmFx.sideColor(ctx, r.side) + p.getName() + "§7";
            if (fallLine != null) {
                ctx.broadcast("§8☠ " + name + " " + fallLine);
                if (cur.map.lethalFallHeight() > 0) p.sendMessage("§cYou missed the water! §7A fall that big only ends well in water. Back to the start.");
            } else {
                List<String> lines = hazard ? s.punsHazard : s.punsVoid;
                String line = lines.get(rnd.nextInt(lines.size()));
                ctx.broadcast("§8☠ §7" + (line.contains("%s") ? String.format(line, name) : name + " " + line));
            }
            if (!elytra) McmFx.sound(p, Sound.ENTITY_CHICKEN_HURT, 1f, 0.8f);
            temp(r, sec != null ? "§cBack to the start of §f" + sec.name() + "§c!" + (fx.features().respawnRockets > 0 ? " §7+1 weak rocket." : "")
                    : cp != null ? "§cBack to checkpoint §f" + cp.name() + "§c! §7Kit refilled." : "§cBack to the start! §7Kit refilled.");
        }
    }

    /**
     * Lethal falls (map rule {@code lethalFallHeight() > 0}): tracks the highest point since the racer last stood,
     * swam, climbed, glided or rode; landing on a non-water block after a drop of at least {@code height} blocks
     * fails the racer (respawn at the start). Never deals damage.
     */
    private void checkFall(Player p, Racer r, double y, int height) {
        boolean reset = p.isInWater() || p.isGliding() || p.isInsideVehicle() || p.isClimbing() || p.isFlying()
                || p.hasPotionEffect(PotionEffectType.LEVITATION) || p.hasPotionEffect(PotionEffectType.SLOW_FALLING);
        if (reset) { r.airPeakY = Double.NaN; return; }
        @SuppressWarnings("deprecation") boolean ground = p.isOnGround();
        if (!ground) {
            if (Double.isNaN(r.airPeakY) || y > r.airPeakY) r.airPeakY = y;
            return;
        }
        double peak = r.airPeakY;
        r.airPeakY = Double.NaN;
        if (Double.isNaN(peak)) return;
        double drop = peak - y;
        if (drop < height) return;
        Block under = p.getLocation().clone().add(0, -0.2, 0).getBlock();
        if (under.getType() == Material.WATER || p.getLocation().getBlock().getType() == Material.WATER) return;
        plugin.getLogger().info("Race lethal fall: " + p.getName() + " fell " + String.format("%.1f", drop)
                + " blocks onto " + under.getType() + " (limit " + height + ") -> back to start");
        respawn(p, false, "§7fell §c" + (int) Math.round(drop) + " blocks §7and missed the water.");
    }

    /** respawn-sections: the section the racer is in (the last one whose opening checkpoint they have passed). */
    private MapFeatures.Section sectionOf(Racer r) {
        List<MapFeatures.Section> l = fx.features().sections;
        MapFeatures.Section best = l.get(0);
        for (MapFeatures.Section sc : l) if (sc.fromCheckpoint() <= Math.max(0, r.checkpoint)) best = sc;
        return best;
    }

    /**
     * Owner 2026-12-07 (TSF): "if someone dies they get given a single firework, but a nerfed firework ... max 1 firework in the
     * inventory at all times". Tops the racer up to map.yml respawn-rocket.amount rockets and trims anything above it. The nerf itself
     * (a short boost) is in onElytraBoost.
     */
    private void giveRespawnRocket(Player p) {
        MapFeatures mf = fx == null ? null : fx.features();
        if (mf == null || mf.respawnRockets <= 0 || cur.map.kit() != Kit.ELYTRA_FIREWORKS) return;
        int max = mf.respawnRockets, have = 0;
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType() != Material.FIREWORK_ROCKET) continue;
            int keep = Math.max(0, Math.min(it.getAmount(), max - have));
            have += keep;
            if (keep == 0) inv.setItem(i, null); else if (keep < it.getAmount()) it.setAmount(keep);
        }
        if (have < max) {
            ItemStack rk = new ItemStack(Material.FIREWORK_ROCKET, max - have);
            if (rk.getItemMeta() instanceof org.bukkit.inventory.meta.FireworkMeta fm) {
                fm.setPower(0);
                fm.setDisplayName("§6Weak Rocket");
                fm.setLore(List.of("§7A short boost - use it to climb", "§7out of a low spot after a respawn."));
                rk.setItemMeta(fm);
            }
            if (inv.getItem(0) == null) inv.setItem(0, rk); else inv.addItem(rk);
        }
        p.updateInventory();
    }

    /** Elytra boost length (ticks) for racers on this map: map.yml respawn-rocket.boost-ticks, 0 = vanilla. */
    int rocketBoostTicks(Player p) {
        if (cur == null || fx == null || !isRacing(p)) return 0;
        return fx.features().respawnRocketBoostTicks;
    }

    private MapFeatures.Checkpoint checkpointOf(Racer r) {
        if (fx == null || r.checkpoint < 0) return null;
        List<MapFeatures.Checkpoint> cps = fx.features().checkpoints;
        if (r.cpIdx >= 0 && r.cpIdx < cps.size() && cps.get(r.cpIdx).order() == r.checkpoint) return cps.get(r.cpIdx);   // the alternate actually passed
        MapFeatures.Checkpoint best = null;
        for (MapFeatures.Checkpoint c : cps) if (c.order() == r.checkpoint) best = c;
        return best;
    }

    /** Line bonus a racer has earned this round (best tier per group, capped at bonus.cap). */
    private int bonusTotal(Racer r) {
        int t = 0;
        for (int tier : r.bonus.values()) t += s.tierPoints(tier);
        return Math.min(s.bonusCap, t);
    }

    private String bonusText(Racer r) {
        List<String> l = new ArrayList<>();
        for (Map.Entry<String, Integer> e : r.bonus.entrySet()) l.add(e.getKey() + " " + TIER_NAME[Math.min(3, e.getValue())]);
        return String.join(", ", l) + (bonusTotal(r) >= s.bonusCap ? ", capped at " + coins(s.bonusCap) : "");
    }

    /** Does the segment a-b (local) pass through the box (block-inclusive region)? */
    private static boolean through(TgMapData.Region b, double x0, double y0, double z0, double x1, double y1, double z1) {
        if (Math.max(x0, x1) < b.minX() || Math.min(x0, x1) >= b.maxX() + 1 || Math.max(y0, y1) < b.minY() || Math.min(y0, y1) >= b.maxY() + 1
                || Math.max(z0, z1) < b.minZ() || Math.min(z0, z1) >= b.maxZ() + 1) return false;
        double len = Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0));
        int n = Math.max(1, (int) Math.ceil(len / 0.25));
        for (int k = 0; k <= n; k++) {
            double u = k / (double) n;
            if (b.contains(x0 + (x1 - x0) * u, y0 + (y1 - y0) * u, z0 + (z1 - z0) * u)) return true;
        }
        return false;
    }

    /** Gliding racers: does their (0.6 x 0.6 x 0.6) hitbox, shrunk by 0.05, touch a hazard block (fire ring, lava curtain)? */
    private boolean boxTouches(Player p) {
        org.bukkit.util.BoundingBox bb = p.getBoundingBox().expand(-0.05);
        for (int x = (int) Math.floor(bb.getMinX()); x <= (int) Math.floor(bb.getMaxX()); x++)
            for (int y = (int) Math.floor(bb.getMinY()); y <= (int) Math.floor(bb.getMaxY()); y++)
                for (int z = (int) Math.floor(bb.getMinZ()); z <= (int) Math.floor(bb.getMaxZ()); z++)
                    if (hazardMats.contains(world.getBlockAt(x, y, z).getType())) return true;
        return false;
    }

    private static final String[] TIER_COL = {"§a", "§6", "§c", "§5"};
    private static final String[] TIER_NAME = {"easy", "medium", "hard", "hard"};

    /**
     * Movers, checkpoints, refills, bonus gates and depots for one racer this tick (running, not finished).
     * Returns true if the racer was sent back (hit by a mover).
     */
    private boolean featureStep(Player p, Racer r, Location prev, Location now) {
        MapFeatures mf = fx.features();
        double off = p.isGliding() ? 0.3 : p.isInsideVehicle() ? 0.5 : 0.9;
        double x1 = lx(now.getX()), y1 = ly(now.getY()) + off, z1 = lz(now.getZ());
        double x0 = x1, y0 = y1, z0 = z1;
        if (prev != null && prev.getWorld() == now.getWorld() && prev.distanceSquared(now) < 100) {
            x0 = lx(prev.getX()); y0 = ly(prev.getY()) + off; z0 = lz(prev.getZ());
        }
        fx.arrowsStep(p, x1, z1);
        // owner 2026-12-06: no proximity / ring-edge crash on elytra maps any more ("fly slightly too close to a block and you die");
        // a real collision is vanilla kinetic / fall damage at one heart (elytraImpact). CrashCheck stays for any non-elytra use.
        if (mf.crashKills && s.crashKills && !p.isInsideVehicle() && cur.map.kit() != Kit.ELYTRA_FIREWORKS) {
            boolean fresh = prev == null || tick - r.lastRespawnTick < 10 || tick - goTick < 10;
            String why = crash.step(p, r.vel, fresh, s, mf, new double[]{x1, ly(now.getY()), z1});
            if (why != null && plugin.getConfig().getBoolean("debug-hits", false))
                plugin.getLogger().info(String.format("Race crash: %s %s [%s] vel %.2f,%.2f,%.2f tick %d", p.getName(), why, crash.lastHit, r.vel.getX(), r.vel.getY(), r.vel.getZ(), tick - goTick));
            if (why != null) {
                deathCue(p);                     // #86: no world burst / loud world sound (crashes pile up at the same spot)
                p.sendMessage("§c✖ Crash! §7You " + why + ". §7Fly through the openings - walls, nose dives and big falls send you back.");
                respawn(p, true, "§7" + why + "§7.");
                return true;
            }
        }
        boolean immune = tick < r.immuneUntil;
        if (!mf.movers.isEmpty()) {
            // a racer in a boat is tested with a boat-wide sphere (hull half width 0.69) at hull height and again at rider height, so a boom / slab
            // that visibly touches the boat or the rider's body is a hit (rev 3: the rotating boom missed about half of the time with 0.4)
            double rad = p.isGliding() ? 0.35 : p.isInsideVehicle() && cur.map.kit() == Kit.BOAT ? 0.6 : 0.4;
            FeatureRuntime.HitResult hr = fx.hit(x0, y0, z0, x1, y1, z1, rad, immune);
            if (hr == null && !p.isGliding()) hr = fx.hit(x0, y0 + 0.8, z0, x1, y1 + 0.8, z1, rad, immune);
            if (hr != null) {
                MapFeatures.Mover m = hr.mover();
                if (m.fx().hit() == MapFeatures.HitMode.KILL || p.getVehicle() == null && cur.map.kit() != Kit.BOAT) {
                    if (plugin.getConfig().getBoolean("debug-hits", false)) plugin.getLogger().info("Race hit: " + p.getName() + " KILL by " + m.name() + " tick " + (tick - goTick));
                    deathCue(p);
                    respawn(p, true, "§7was flattened by the §c" + m.name() + "§7.");
                    return true;
                }
                hitEffect(p, r, m, hr, now, x1, z1);
            }
        }
        if (tick < r.slowUntil && p.getVehicle() != null) {              // after a hit: damp the boat for a moment
            pushVehicle(p.getVehicle(), r.vel.clone().multiply(r.slowFactor));
        }
        if (!mf.zones.isEmpty() && zoneStep(p, r, now, x0, y0, z0, x1, y1, z1)) return false;
        MapFeatures.Course course = mf.course;
        if (course != null && course.mandatory()) {
            if (courseStep(p, r, now, x0, y0, z0, x1, y1, z1)) return true;
        } else {
            for (int ci = 0; ci < mf.checkpoints.size(); ci++) {
                MapFeatures.Checkpoint c = mf.checkpoints.get(ci);
                if (c.order() > r.checkpoint && through(c.trigger(), x0, y0, z0, x1, y1, z1)) {
                    r.checkpoint = c.order(); r.cpIdx = ci; r.branch = c.branch(); markStage(r);
                    if (!mf.sections.isEmpty()) {
                        // owner 2026-12-07: the fine gates only feed the place / gap HUD; only a new section is announced
                        int si = mf.sections.indexOf(sectionOf(r));
                        if (si > r.sectionShown) {
                            r.sectionShown = si;
                            // owner 2026-12-07: the big title was "so big and so annoying" - a short action-bar line instead
                            r.tempMsg = "§b✔ Checkpoint " + (si + 1) + "/" + mf.sections.size() + " §8- §7" + mf.sections.get(si).name();
                            r.tempUntil = tick + 50;
                            actionBars(List.of(p));
                            McmFx.sound(p, Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 1.4f);
                        }
                        topUpRockets(p, r);
                        continue;
                    }
                    temp(r, "§b✔ Checkpoint: §f" + c.name());
                    McmFx.sound(p, Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 1.4f);
                    topUpRockets(p, r);
                }
            }
            // owner 2026-12-06 (TSF 1-4 "literally no functioning ending"): with course.mandatory: false nothing ever tested the lap line
            // (only courseStep did), and the plain pen finish in onTick is skipped for every map with a course: section, so nobody could
            // finish. Free courses: crossing the lap line forwards finishes (laps: 1) or counts a lap once the last gate was passed.
            if (course != null && freeLapStep(p, r, mf, course, x0, y0, z0, x1, y1, z1)) return true;
        }
        if (!immune) for (MapFeatures.Gate g : mf.noReverse)
            if (g.through(x0, y0, z0, x1, y1, z1) && !g.forward(x0, z0, x1, z1)) {
                McmFx.soundAt(now, Sound.ENTITY_VILLAGER_NO, 1f, 0.9f);
                respawn(p, false, null, "§c§lWRONG WAY", "§7Do not drive back into a branch - back to your last checkpoint");
                return true;
            }
        if (immune) { r.offTicks = 0; r.noBoatTicks = 0; }
        else if (mf.laneGuard != null && cur.map.kit() == Kit.BOAT && laneGuardStep(p, r, now, x1, ly(now.getY()), z1)) return true;
        for (int i = 0; i < mf.refills.size(); i++) {
            MapFeatures.Refill rf = mf.refills.get(i);
            if (r.rings.contains(i) || !through(rf.box(), x0, y0, z0, x1, y1, z1)) continue;
            r.rings.add(i);
            p.getInventory().addItem(new ItemStack(Material.FIREWORK_ROCKET, rf.rockets()));
            temp(r, "§6+" + rf.rockets() + " rockets §7(" + rf.name() + ")");
            McmFx.sound(p, Sound.ENTITY_ITEM_PICKUP, 1f, 0.8f);
        }
        for (MapFeatures.BonusGate g : s.bonusEnabled ? mf.gates : List.<MapFeatures.BonusGate>of()) {   // bonus off: no "+0 line" notices (2026-12-07)
            if (!through(g.box(), x0, y0, z0, x1, y1, z1)) continue;
            int had = r.bonus.getOrDefault(g.group(), 0);
            int tier = Math.min(3, g.tier());
            if (g.tier() <= had) {   // this section is already paid at this tier or better: still say so
                temp(r, TIER_COL[tier] + "✔ " + TIER_NAME[tier] + " gate §7(" + g.group() + " already paid) §8| §7bonus §f" + bonusTotal(r) + "/" + s.bonusCap);
                continue;
            }
            int before = bonusTotal(r);
            r.bonus.put(g.group(), g.tier());
            int after = bonusTotal(r);
            temp(r, TIER_COL[tier] + "§l+" + (after - before) + " " + TIER_NAME[tier] + " line §7(" + g.group() + ") §8| §7bonus §f" + after + "/" + s.bonusCap
                    + " §8(paid at the finish)");
            McmFx.sound(p, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 0.7f + 0.25f * tier);
        }
        if (cur.map.kit() == Kit.BOAT && !p.isInsideVehicle() && tick - r.lastDepotTick > 20)
            for (MapFeatures.Depot d : mf.depots)
                if (d.area().contains(x1, ly(now.getY()) + 0.1, z1)) {
                    r.lastDepotTick = tick;
                    seatInBoat(p, r, d.boat());
                    temp(r, "§bFresh boat §7(" + d.name() + ")");
                    McmFx.sound(p, Sound.ENTITY_BOAT_PADDLE_WATER, 1f, 1f);
                    break;
                }
        return false;
    }

    // ===================================================================== lap course, hit modes, zones, lane guard

    /** Shove / slow a racer that touched a mover (never a respawn): per-mover cooldown so one bump is one bump. */
    private void hitEffect(Player p, Racer r, MapFeatures.Mover m, FeatureRuntime.HitResult hr, Location now, double x1, double z1) {
        Long until = r.hitCd.get(m.name());
        if (until != null && tick < until) return;
        r.hitCd.put(m.name(), tick + 14);
        MapFeatures.Fx f = m.fx();
        double vx = r.vel.getX(), vz = r.vel.getZ();
        double dx = 0, dz = 0;
        if (f.hit() == MapFeatures.HitMode.SHOVE) {
            if (hr.point() != null) { dx = x1 - hr.point()[0]; dz = z1 - hr.point()[2]; } else { dx = -vx; dz = -vz; }
            double len = Math.sqrt(dx * dx + dz * dz);
            if (len < 0.05) { double sp = Math.sqrt(vx * vx + vz * vz); dx = sp > 0.01 ? -vx / sp : 0; dz = sp > 0.01 ? -vz / sp : 1; len = 1; }
            dx /= len; dz /= len;
        }
        if (p.getVehicle() instanceof Boat boat) {
            // A boat with a player at the helm is client-authoritative: server velocity is ignored (and a server teleport of the boat
            // is not applied by the client). What the client does honour is a player teleport: so a hit puts the racer into a FRESH
            // boat (speed 0) at the shoved position: SHOVE = knocked back about 3.5 blocks away from the hazard, SLOW = stopped dead.
            Location bl = boat.getLocation();
            Location dest = bl;
            if (f.hit() == MapFeatures.HitMode.SHOVE) {
                double vl = Math.sqrt(vx * vx + vz * vz);
                // directions to try, best first: away from the hazard, against the travel direction, then sideways either way
                double[][] dirs = {{dx, dz}, vl > 0.01 ? new double[]{-vx / vl, -vz / vl} : new double[]{dx, dz}, {-dz, dx}, {dz, -dx}};
                search:
                for (double d : new double[]{3.5, 2.2, 1.2})
                    for (double[] dir : dirs) {
                        Location c = bl.clone().add(dir[0] * d, 0, dir[1] * d);
                        if (boatSpotOk(c)) { dest = c; break search; }
                    }
            }
            float yaw = bl.getYaw();
            dest.setYaw(yaw);
            seatInBoatAt(p, r, dest);
            r.immuneUntil = tick + 25;                    // the shove must not chain into the same / the next trap at once
            r.vel = new Vector();
            r.lastLoc = null;
        } else {
            org.bukkit.entity.Entity ve = p;
            if (f.hit() == MapFeatures.HitMode.SHOVE) ve.setVelocity(new Vector(dx * f.shove() + vx * 0.25, 0.0, dz * f.shove() + vz * 0.25));
            else ve.setVelocity(r.vel.clone().multiply(0.5));
        }
        r.slowUntil = 0;
        McmFx.soundAt(now, f.hit() == MapFeatures.HitMode.SHOVE ? Sound.BLOCK_WOOD_BREAK : Sound.BLOCK_SLIME_BLOCK_HIT, 1.4f, 0.7f);
        McmFx.burst(now.clone().add(0, 0.6, 0), Color.ORANGE, 12);
        temp(r, (f.hit() == MapFeatures.HitMode.SHOVE ? "\u00a76Bump! \u00a77You hit the " : "\u00a76Slowed! \u00a77You touched the ") + "\u00a7f" + m.name());
        if (plugin.getConfig().getBoolean("debug-hits", false))
            plugin.getLogger().info("Race hit: " + p.getName() + " " + f.hit() + " by " + m.name() + " tick " + (tick - goTick));
    }

    /** Is there room for a boat at {@code c}: solid floor under it, nothing solid in the 3 x 3 cells at boat height. */
    private boolean boatSpotOk(Location c) {
        Location s = onSurface(c);
        if (Math.abs(s.getY() - c.getY()) > 0.6) return false;
        int bx = c.getBlockX(), bz = c.getBlockZ(), by = (int) Math.floor(s.getY() + 0.01);
        MapFeatures.LaneGuard g = fx.features().laneGuard;
        Block under = world.getBlockAt(bx, by - 1, bz);
        if (g != null && !g.blocks().contains(under.getType().getKey().toString())) return false;
        for (int ddx = -1; ddx <= 1; ddx++) for (int ddz = -1; ddz <= 1; ddz++)
            for (int yy = by; yy <= by + 1; yy++) if (!world.getBlockAt(bx + ddx, yy, bz + ddz).isPassable()) return false;
        return true;
    }

    /** Boost / slow zones. Returns true when a zone consumed this tick (nothing else uses it). */
    private boolean zoneStep(Player p, Racer r, Location now, double x0, double y0, double z0, double x1, double y1, double z1) {
        MapFeatures mf = fx.features();
        if (r.zoneCd.length != mf.zones.size()) r.zoneCd = new long[mf.zones.size()];
        for (int i = 0; i < mf.zones.size(); i++) {
            MapFeatures.Zone z = mf.zones.get(i);
            if (z.kind() == MapFeatures.ZoneKind.AIR_BOOST) { airBoost(p, r, i, z, now, x0, y0, z0, x1, y1, z1); continue; }
            org.bukkit.entity.Entity ve = p.getVehicle();
            if (ve == null) continue;
            if (z.kind() == MapFeatures.ZoneKind.BOOST) {
                if (tick < r.zoneCd[i] || !z.gate().through(x0, y0, z0, x1, y1, z1) || !z.gate().forward(x0, z0, x1, z1)) continue;
                r.zoneCd[i] = tick + z.cooldownTicks();
                double along = r.vel.getX() * z.gate().dirX() + r.vel.getZ() * z.gate().dirZ();
                double sp = Math.min(z.cap(), Math.max(along, 0.6) + z.push());
                double lat = (-r.vel.getX() * z.gate().dirZ() + r.vel.getZ() * z.gate().dirX()) * 0.35;
                Vector v = new Vector(z.gate().dirX() * sp - z.gate().dirZ() * lat, 0.0, z.gate().dirZ() * sp + z.gate().dirX() * lat);
                pushVehicle(ve, v);
                r.slowUntil = 0;
                McmFx.soundAt(now, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.2f, 1.3f);
                if (z.sound() != null) now.getWorld().playSound(now, z.sound(), org.bukkit.SoundCategory.BLOCKS, 1f, 1f);
                McmFx.burst(now.clone().add(0, 0.5, 0), Color.AQUA, 14);
                temp(r, "§b§l» BOOST »");
                if (plugin.getConfig().getBoolean("debug-hits", false))
                    plugin.getLogger().info("Race boost: " + p.getName() + " " + z.name() + " speed " + String.format("%.2f", sp) + " b/tick");
            } else if (z.on(tick - goTick) && z.gate().contains(x1, y1, z1)) {
                pushVehicle(ve, r.vel.clone().multiply(z.factor()));
                if (tick > r.lapNoticeUntil) { r.lapNoticeUntil = tick + 30; temp(r, "§7Slush! §8You are slowed"); }
            }
        }
        return false;
    }

    /**
     * E1 elytra boost ring (Clouds 2 feel): a gliding racer (no vehicle) crossing the ring plane forwards, within the ring radius of its
     * centre, once per cooldown: velocity = normalize(look weight x look + (1 - look weight) x ring axis) x min(cap, max(target, |v|)),
     * then the zone's lift is added on y (lift rings).
     */
    private void airBoost(Player p, Racer r, int i, MapFeatures.Zone z, Location now, double x0, double y0, double z0, double x1, double y1, double z1) {
        MapFeatures.Gate g = z.gate();
        if (p.getVehicle() != null || !p.isGliding() || tick < r.zoneCd[i]) return;
        if (!g.through(x0, y0, z0, x1, y1, z1) || !g.forward(x0, z0, x1, z1)) return;
        double a0 = g.along(x0, z0), a1 = g.along(x1, z1);                  // crossing point on the plane (along = 0): a disc test
        double u = Math.abs(a1 - a0) < 1e-6 ? 1 : Math.max(0, Math.min(1, a0 / (a0 - a1)));
        double cx = x0 + (x1 - x0) * u, cyy = y0 + (y1 - y0) * u, cz = z0 + (z1 - z0) * u;
        if (Math.hypot(g.across(cx, cz), cyy - z.cy()) > g.halfW()) return;
        r.zoneCd[i] = tick + z.cooldownTicks();
        Vector look = p.getLocation().getDirection();
        Vector dir = look.multiply(z.factor()).add(new Vector(g.dirX(), 0, g.dirZ()).multiply(1 - z.factor()));
        if (dir.lengthSquared() < 1e-6) dir = new Vector(g.dirX(), 0, g.dirZ());
        dir.normalize();
        double speed = Math.min(z.cap(), Math.max(z.push(), r.vel.length()));
        Vector v = dir.multiply(speed);
        if (z.lift() != 0) v.setY(Math.max(v.getY(), 0) + z.lift());
        p.setVelocity(v);
        r.wrongTicks = 0;
        McmFx.soundAt(now, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1.0f, z.lift() > 0 ? 1.5f : 1.2f);
        if (z.sound() != null) now.getWorld().playSound(now, z.sound(), org.bukkit.SoundCategory.PLAYERS, 1f, 1f);
        McmFx.burst(now, z.lift() > 0 ? Color.LIME : z.push() >= 2.6 ? Color.ORANGE : Color.AQUA, 20);
        temp(r, z.lift() > 0 ? "§a§l▲ LIFT ▲" : z.push() >= 2.6 ? "§6§l»» SURGE »»" : "§b§l» BOOST »");
        if (plugin.getConfig().getBoolean("debug-hits", false))
            plugin.getLogger().info(String.format("Race air boost: %s %s speed %.2f lift %.2f b/tick tick %d", p.getName(), z.name(), speed, z.lift(), tick - goTick));
    }

    /** Index of the next gate for the HUD / marker: 0-based checkpoint list index, N = the lap line. */

    /**
     * Mandatory ordered checkpoints and laps (Clouds 2 WorldRace style): passing the next checkpoint advances you; a later one
     * ("skipped") or the lap line too early = MISSED CHECKPOINT and back to your last checkpoint; the lap line after the last
     * checkpoint counts a lap, and after the final lap it finishes the race. Returns true if the racer was sent back / finished.
     */
    /** strict-gates: how far around the opening (blocks) a forward crossing of the gate plane still counts as a miss. */
    private static final double STRICT_SLACK = 12;

    private boolean courseStep(Player p, Racer r, Location now, double x0, double y0, double z0, double x1, double y1, double z1) {
        MapFeatures mf = fx.features();
        MapFeatures.Course course = mf.course;
        int n = mf.lastOrder();
        int curCp = Math.max(0, r.checkpoint);
        // gates of one order are alternates: passing any of them (the right way round) satisfies it. A gate of a later order = skipped one.
        int hit = -1;
        for (int ci = 0; ci < mf.checkpoints.size(); ci++) {
            MapFeatures.Checkpoint c = mf.checkpoints.get(ci);
            if (c.gate() == null || c.order() <= curCp || !c.gate().through(x0, y0, z0, x1, y1, z1) || !c.gate().forward(x0, z0, x1, z1)) continue;
            if (c.order() == curCp + 1) { if (hit < 0) hit = ci; }
            else { missed(p, r, curCp + 1); return true; }
        }
        int nextOrder = curCp + 1, nextGates = 0;
        for (MapFeatures.Checkpoint c : mf.checkpoints) if (c.gate() != null && c.order() == nextOrder) nextGates++;
        if (hit < 0 && course.strict() && nextGates == 1) {
            // strict-gates: forward through the plane of the one next gate, near it but not through its opening = missed at once
            for (MapFeatures.Checkpoint c : mf.checkpoints) {
                MapFeatures.Gate g = c.gate();
                if (g == null || c.order() != nextOrder) continue;
                double a0 = g.along(x0, z0), a1 = g.along(x1, z1), ac = g.across(x1, z1);
                if (a0 < 0 && a1 >= 0 && Math.abs(ac) <= g.halfW() + STRICT_SLACK && y1 >= g.y0() - STRICT_SLACK && y1 <= g.y1() + STRICT_SLACK) {
                    missed(p, r, curCp + 1);
                    return true;
                }
            }
        }
        if (hit >= 0) {
            MapFeatures.Checkpoint c = mf.checkpoints.get(hit);
            r.checkpoint = c.order(); r.cpIdx = hit; r.branch = c.branch(); markStage(r);
            if (c.branch() != null) lineTaken.merge(c.branch(), 1, Integer::sum);
            if (plugin.getConfig().getBoolean("debug-hits", false))
                plugin.getLogger().info("Race checkpoint: " + p.getName() + " order " + c.order() + " lap " + r.lap + " gate " + c.name() + (c.branch() != null ? " branch " + c.branch() : "") + " tick " + (tick - goTick)
                        + String.format(" step (%.1f,%.1f)->(%.1f,%.1f)", x0, z0, x1, z1));
            curCp = r.checkpoint;
            temp(r, "§b✔ Checkpoint §f" + c.order() + "§7/" + n + " §8| §7lap " + r.lap + "/" + mf.laps + (c.branch() != null ? " §8| §e" + c.branch() : ""));
            McmFx.sound(p, Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 1.4f);
            refreshMarker(p, r);
            topUpRockets(p, r);
            r.wrongTicks = 0;
        }
        if (mf.wrongWayTicks > 0 && wrongWayStep(p, r, mf, curCp, x1, y1, z1)) return true;
        MapFeatures.Gate ll = course.lapLine();
        if (ll != null && ll.through(x0, y0, z0, x1, y1, z1) && ll.forward(x0, z0, x1, z1)) {
            if (curCp >= n) {
                long now2 = System.currentTimeMillis();
                long lapMs = now2 - (r.lapStartMs > 0 ? r.lapStartMs : goMillis);
                if (r.lap >= mf.laps) { whack(p, null); return true; }
                r.lap++;
                if (plugin.getConfig().getBoolean("debug-hits", false)) plugin.getLogger().info("Race lap: " + p.getName() + " starts lap " + r.lap + " tick " + (tick - goTick));
                r.checkpoint = 0; r.cpIdx = -1; r.branch = null; markStage(r);
                r.lapStartMs = now2;
                fx.arrowsReset(p);
                McmFx.title(p, "§e§lLAP " + r.lap + "/" + mf.laps, "§7Last lap: §f" + time(lapMs), 2, 35, 10);
                McmFx.sound(p, Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
                temp(r, "§e§lLAP " + r.lap + "/" + mf.laps);
                refreshMarker(p, r);
            } else if (curCp >= 1) {
                missed(p, r, curCp + 1);
                return true;
            }
        }
        return false;
    }

    /**
     * Wrong-way timer (MapFeatures.wrongWayTicks): a gliding racer whose velocity points more than 120 degrees away from their next gate
     * gets WRONG WAY after half the time and is sent back to the last checkpoint after the full time. Returns true if sent back.
     */
    private boolean wrongWayStep(Player p, Racer r, MapFeatures mf, int curCp, double x, double y, double z) {
        if (!p.isGliding() || tick < r.immuneUntil) { r.wrongTicks = 0; return false; }
        MapFeatures.Gate g = null;
        for (MapFeatures.Checkpoint c : mf.checkpoints) if (c.order() == curCp + 1 && c.gate() != null) { g = c.gate(); break; }
        if (g == null) g = mf.course.lapLine();
        if (g == null) return false;
        double tx = g.cx() - x, ty = (g.y0() + g.y1()) / 2 - y, tz = g.cz() - z, tl = Math.sqrt(tx * tx + ty * ty + tz * tz);
        double vl = r.vel.length();
        if (tl < 8 || vl < 0.25) { r.wrongTicks = Math.max(0, r.wrongTicks - 2); return false; }
        double cos = (r.vel.getX() * tx + r.vel.getY() * ty + r.vel.getZ() * tz) / (vl * tl);
        if (cos > -0.5) { r.wrongTicks = Math.max(0, r.wrongTicks - 2); return false; }
        r.wrongTicks++;
        if (r.wrongTicks == mf.wrongWayTicks / 2) {
            McmFx.title(p, "§c§lWRONG WAY", "§7Turn around - the next ring is behind you", 0, 25, 5);
            McmFx.sound(p, Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.6f);
        }
        if (r.wrongTicks < mf.wrongWayTicks) return false;
        r.wrongTicks = 0;
        respawn(p, false, null, "§c§lWRONG WAY", "§7Back to your last ring");
        return true;
    }

    /**
     * Finish / laps on a course with {@code mandatory: false} (gates only set the respawn): the lap line crossed forwards finishes the
     * last lap; on an earlier lap it counts only after the lap's last gate (no lapping by hovering over the line). No lap line = the
     * map's pen volume finishes. Returns true if the racer finished.
     */
    private boolean freeLapStep(Player p, Racer r, MapFeatures mf, MapFeatures.Course course,
                                double x0, double y0, double z0, double x1, double y1, double z1) {
        MapFeatures.Gate ll = course.lapLine();
        if (ll == null) {
            if (data.pen == null) return false;
            TgMapData.Region fv = finishVolume(data.pen);
            if (fv.contains(x1, y1, z1) || through(fv, x0, y0, z0, x1, y1, z1)) { whack(p, null); return true; }
            return false;
        }
        if (!ll.through(x0, y0, z0, x1, y1, z1) || !ll.forward(x0, z0, x1, z1)) return false;
        if (r.lap >= mf.laps) {
            if (plugin.getConfig().getBoolean("debug-hits", false))
                plugin.getLogger().info("Race finish (free course): " + p.getName() + " lap " + r.lap + " gate " + r.checkpoint + "/" + mf.lastOrder() + " tick " + (tick - goTick));
            whack(p, null);
            return true;
        }
        if (r.checkpoint < mf.lastOrder()) return false;
        long now2 = System.currentTimeMillis();
        long lapMs = now2 - (r.lapStartMs > 0 ? r.lapStartMs : goMillis);
        r.lap++;
        r.checkpoint = 0; r.cpIdx = -1; r.branch = null; markStage(r);
        r.lapStartMs = now2;
        fx.arrowsReset(p);
        McmFx.title(p, "§e§lLAP " + r.lap + "/" + mf.laps, "§7Last lap: §f" + time(lapMs), 2, 35, 10);
        McmFx.sound(p, Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
        temp(r, "§e§lLAP " + r.lap + "/" + mf.laps);
        return false;
    }

    private void missed(Player p, Racer r, int expected) {
        MapFeatures.Course course = fx.features().course;
        respawn(p, false, null, "§c§l" + course.missedTitle() + " " + expected, "§7Follow the course - back to your last checkpoint");
    }

    /**
     * Lane guard (boat maps): a boat whose centre is not over a lane surface block for {@code ticks} in a row, or a racer out
     * of their boat for {@code boatlessTicks}, is put back (in a fresh boat, facing along the lane) at the last position where
     * it was on the lane. Returns true if the racer was moved.
     */
    private boolean laneGuardStep(Player p, Racer r, Location now, double lx1, double ly1, double lz1) {
        MapFeatures.LaneGuard g = fx.features().laneGuard;
        if (!(p.getVehicle() instanceof Boat boat)) {
            if (++r.noBoatTicks >= g.boatlessTicks() && r.goodSet) return lanePutBack(p, r, "§cOut of your boat!");
            return false;
        }
        r.noBoatTicks = 0;
        Block under = world.getBlockAt(now.getBlockX(), (int) Math.floor(now.getY() - 0.15), now.getBlockZ());
        boolean ok = g.blocks().contains(under.getType().getKey().toString());
        if (ok) {
            r.offTicks = 0;
            if (tick % 4 == 0) {
                r.goodSet = true; r.goodX = lx1; r.goodY = ly1; r.goodZ = lz1;
                double sp = Math.sqrt(r.vel.getX() * r.vel.getX() + r.vel.getZ() * r.vel.getZ());
                r.goodYaw = sp > 0.25 ? (float) Math.toDegrees(Math.atan2(-r.vel.getX(), r.vel.getZ())) : boat.getLocation().getYaw();
            }
            return false;
        }
        if (g.ticks() <= 0) { r.offTicks = 0; return false; }   // lane-guard seconds: 0 = boatless check only (Hylur one-way maps: drops, slides, kerbs never send you back)
        r.offTicks++;
        if (r.offTicks == 12) temp(r, "§c§lBack on the ice! §7Leaving the lane sends you back");
        if (r.offTicks >= g.ticks() && r.goodSet) return lanePutBack(p, r, "§cOff the lane!");
        return false;
    }

    private boolean lanePutBack(Player p, Racer r, String title) {
        TgMapData.Spawn sp = new TgMapData.Spawn(r.goodX, r.goodY, r.goodZ, r.goodYaw);
        r.offTicks = 0; r.noBoatTicks = 0;
        seatInBoat(p, r, sp);                 // yaw = course heading at that point (map routes), else the travel direction
        r.vel = new Vector();
        McmFx.title(p, title, "§7Stay on the ice - back on the lane", 0, 30, 10);
        McmFx.sound(p, Sound.ENTITY_VILLAGER_NO, 1f, 1.1f);
        if (plugin.getConfig().getBoolean("debug-hits", false)) plugin.getLogger().info("Race lane guard: " + p.getName() + " put back (" + title + ")");
        return true;
    }

    /** Is any racer (or their boat) inside this world box? (toggles never set a solid block into an occupied cell) */
    private boolean occupied(org.bukkit.util.BoundingBox box) {
        for (Player p : participants()) {
            if (!p.getWorld().equals(world)) continue;
            if (p.getBoundingBox().overlaps(box)) return true;
            if (p.getVehicle() != null && p.getVehicle().getBoundingBox().overlaps(box)) return true;
        }
        return false;
    }

    private void temp(Racer r, String msg) { r.tempMsg = msg; r.tempUntil = tick + 40; }

    // ===================================================================== owner 2026-12-07: position HUD (place + gap to the leader)

    private static int stageKey(Racer r) { return r.lap * 1000 + Math.max(0, r.checkpoint); }

    /** Records the tick the racer first reached his current progress stage (lap, checkpoint) this round. */
    private void markStage(Racer r) { r.stages.putIfAbsent(stageKey(r), tick); }

    private static double dist(double x, double y, double z, double tx, double ty, double tz) {
        return Math.sqrt((x - tx) * (x - tx) + (y - ty) * (y - ty) + (z - tz) * (z - tz));
    }

    private static double distTo(TgMapData.Region b, double x, double y, double z) {
        double cx = Math.max(b.minX(), Math.min(b.maxX() + 1, x)), cy = Math.max(b.minY(), Math.min(b.maxY() + 1, y)), cz = Math.max(b.minZ(), Math.min(b.maxZ() + 1, z));
        return dist(x, y, z, cx, cy, cz);
    }

    /** Distance (local blocks) to the racer's next checkpoint (nearest alternate), else the lap line, else the finish volume. */
    private double toNext(Player p, Racer r) {
        Location l = p.getLocation();
        if (world == null || !l.getWorld().equals(world) || cur == null) return Double.MAX_VALUE;
        double x = lx(l.getX()), y = ly(l.getY()), z = lz(l.getZ());
        double best = Double.MAX_VALUE;
        MapFeatures mf = fx == null ? null : fx.features();
        if (mf != null) {
            int cp = Math.max(0, r.checkpoint), next = Integer.MAX_VALUE;
            for (MapFeatures.Checkpoint c : mf.checkpoints) if (c.order() > cp) next = Math.min(next, c.order());
            for (MapFeatures.Checkpoint c : mf.checkpoints) {
                if (c.order() != next) continue;
                MapFeatures.Gate g = c.gate();
                if (g != null) best = Math.min(best, dist(x, y, z, g.cx(), (g.y0() + g.y1()) / 2, g.cz()));
                else if (c.trigger() != null) best = Math.min(best, distTo(c.trigger(), x, y, z));
            }
            if (best == Double.MAX_VALUE && mf.course != null && mf.course.lapLine() != null) {
                MapFeatures.Gate g = mf.course.lapLine();
                best = dist(x, y, z, g.cx(), (g.y0() + g.y1()) / 2, g.cz());
            }
        }
        if (best == Double.MAX_VALUE && data != null && data.pen != null) best = distTo(data.pen, x, y, z);
        return best;
    }

    /**
     * Split gap to the leader in ms: when the racer reached his current stage minus when the leader reached it (or the first stage
     * past it the leader reached). Null at the start stretch or when it cannot be compared.
     */
    private Long splitGap(Racer r, Racer leader) {
        if (leader == null || r == leader) return null;
        Map.Entry<Integer, Long> mine = r.stages.floorEntry(stageKey(r));
        if (mine == null || mine.getKey() <= 1000) return null;
        Map.Entry<Integer, Long> his = leader.stages.ceilingEntry(mine.getKey());
        if (his == null) return null;
        return Math.max(0L, mine.getValue() - his.getValue()) * 50L;
    }

    /** "3rd • +4.2s" / "1st" (colour coded); null gap = place only. */
    static String posText(int place, Long gapMs) {
        String col = place == 1 ? "§6" : place == 2 ? "§f" : place == 3 ? "§c" : "§e";
        return col + "§l" + ordinal(place) + (gapMs == null ? "" : " §7• §f+" + gap(gapMs));
    }

    /** 4.2s, 1:04.2 over a minute. */
    static String gap(long ms) {
        long tenths = Math.max(0, ms) / 100;
        if (tenths < 600) return (tenths / 10) + "." + (tenths % 10) + "s";
        long sec = tenths / 10;
        return (sec / 60) + ":" + String.format(Locale.ROOT, "%02d", sec % 60) + "." + (tenths % 10);
    }

    /**
     * Place + gap text per racer while a round runs (hud.position). Finished racers rank by finish order (gap = finish time behind
     * the winner); the rest by lap, checkpoint, then distance to their next checkpoint (gap = split at the last stage reached).
     */
    private Map<UUID, String> positionTexts(List<Player> on) {
        Map<UUID, String> out = new HashMap<>();
        if (!s.hudPosition || phase != Phase.RUNNING) return out;
        List<Racer> live = new ArrayList<>();
        Map<Racer, Double> d = new HashMap<>();
        for (Player p : on) {
            Racer r = racers.get(p.getUniqueId());
            if (r == null || r.finished || p.getGameMode() == GameMode.SPECTATOR) continue;
            live.add(r);
            d.put(r, toNext(p, r));
        }
        live.sort((a, b) -> {
            int ka = stageKey(a), kb = stageKey(b);
            if (ka != kb) return Integer.compare(kb, ka);
            return Double.compare(d.get(a), d.get(b));
        });
        Racer leader = !finishOrder.isEmpty() ? racers.get(finishOrder.get(0)) : live.isEmpty() ? null : live.get(0);
        for (int i = 0; i < live.size(); i++) out.put(live.get(i).id, posText(finishOrder.size() + i + 1, splitGap(live.get(i), leader)));
        Long first = finishOrder.isEmpty() ? null : roundTimes.get(finishOrder.get(0));
        for (int i = 0; i < finishOrder.size(); i++) {
            Long t = roundTimes.get(finishOrder.get(i));
            out.put(finishOrder.get(i), posText(i + 1, i == 0 || t == null || first == null ? null : t - first));
        }
        return out;
    }

    /**
     * Any punch on a Race chicken (goal or decoy), from the listener. Decides, logs why, and finishes the racer
     * when it is a real goal chicken. {@code via} = which event saw it ("attack" or "damage").
     */
    void chickenPunched(Player p, Chicken c, String via) {
        boolean decoy = isDecoy(c);
        Racer r = racers.get(p.getUniqueId());
        String why;
        if (decoy) {
            why = "decoy chicken (does nothing)";
            Long last = decoyMsgTick.get(p.getUniqueId());
            if (last == null || tick - last > 10) {
                decoyMsgTick.put(p.getUniqueId(), tick);
                p.sendMessage(s.decoyMessage);
                McmFx.soundAt(c.getLocation(), Sound.ENTITY_CHICKEN_AMBIENT, 1.4f, 1.8f);
                McmFx.sound(p, Sound.ENTITY_VILLAGER_NO, 0.8f, 1.3f);
            }
        }
        else if (!running) why = "no game running";
        else if (phase != Phase.RUNNING) why = "round not running (phase " + phase + ")";
        else if (r == null) why = "not a participant";
        else if (r.finished) why = "already finished";
        else if (!p.getWorld().equals(world)) why = "not in the game world";
        else if (p.getGameMode() == GameMode.SPECTATOR) why = "spectator";
        else why = null;
        String where = c.isValid() && data != null && data.pen != null
                ? (data.pen.contains(lx(c.getLocation().getX()), ly(c.getLocation().getY()), lz(c.getLocation().getZ())) ? "in pen" : "OUTSIDE pen")
                : "?";
        if (why != null) {
            punchRejected++;
            lastPunch = p.getName() + " rejected: " + why;
            if (s != null && s.logPunches)
                plugin.getLogger().info("Race chicken punch by " + p.getName() + " (" + p.getGameMode() + ", via " + via + ", "
                        + where + ") REJECTED: " + why);
            return;
        }
        punchAccepted++;
        lastPunch = p.getName() + " accepted (" + ordinal(finishOrder.size() + 1) + ")";
        if (s.logPunches)
            plugin.getLogger().info("Race chicken punch by " + p.getName() + " (" + p.getGameMode() + ", via " + via + ", "
                    + where + ") ACCEPTED -> finishes " + ordinal(finishOrder.size() + 1) + " on " + cur.map.id());
        whack(p, c);
    }

    /** Finishes a racer (goal chicken punched). Use {@link #chickenPunched} from listeners. */
    void whack(Player p, Chicken chicken) {
        if (!running || phase != Phase.RUNNING) return;
        Racer r = racers.get(p.getUniqueId());
        if (r == null || r.finished) return;
        r.finished = true;
        finishOrder.add(r.id);
        int place = finishOrder.size();
        long ms = System.currentTimeMillis() - goMillis;
        roundTimes.put(r.id, ms); // owner 2026-12-04
        recordFinish(r.name, ms);   // owner 2026-12-15: exact finish time for the results page
        int pts = s.placementPoints(place, racers.size()) + s.top10Bonus(place, racers.size());   // owner 2026-12-15: MCC ladder stretched to the field, x 6 / rounds
        r.places[round - 1] = place;
        r.points += pts;
        ctx.addPoints(r.id, pts, (chicken != null ? "You whacked a chicken, finishing in " : "You crossed the finish line, finishing in ") + ordinal(place) + " Place!");
        roundPts.merge(r.id, pts, Integer::sum);
        int bonus = fx == null ? 0 : bonusTotal(r);
        r.roundBonus = bonus;
        if (bonus > 0) {
            r.points += bonus;
            ctx.addPoints(r.id, bonus, "Line bonus: " + bonusText(r));
            roundPts.merge(r.id, bonus, Integer::sum);
        }
        String col = place == 1 ? "§6" : place == 2 ? "§f" : place == 3 ? "§c" : "§e";
        // owner 2026-12-15 (MCC): no title at a finish, only the chat line, the coin burst and the hit; the time stays on the action bar
        McmFx.actionBar(p, col + "§l" + ordinal(place) + " Place §7- " + time(ms));
        McmFx.sound(p, place <= 3 ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        Location cl = chicken != null ? chicken.getLocation() : p.getLocation();
        if (chicken != null) McmFx.soundAt(cl, Sound.ENTITY_CHICKEN_HURT, 1.5f, 1.2f);
        McmFx.soundAt(cl, chicken != null ? Sound.ENTITY_PLAYER_ATTACK_CRIT : Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1f, 1f);
        McmFx.burst(cl.clone().add(0, 0.5, 0), Color.WHITE, 24);
        McmFx.teamFirework(cl.clone().add(0, 1.5, 0), McmFx.sideColor(ctx, r.side), place <= 3);
        if (chicken != null) spawnWhackText(cl.clone().add(0, 1.3, 0));
        announceFinishToOthers(p, r, place, chicken != null);   // owner 2026-12-15 (MCC): everyone else reads "Name whacked ..., finishing in 2nd Place!"
        if (bonus > 0) p.sendMessage("§6+" + bonus + " line bonus §7(" + bonusText(r) + ")");
        // to spectator, confined to the map
        if (p.isInsideVehicle()) p.leaveVehicle();
        removeBoat(r);
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        p.setGlowing(false);
        r.glowing = false;
        p.removePotionEffect(PotionEffectType.SLOWNESS);
        p.setGameMode(GameMode.SPECTATOR);
        if (fx != null) fx.showMarker(p, -1);
        checkTeamBonus();
        ctx.setSidebarLines(sidebar());
        checkRoundEnd();
    }

    private static final net.kyori.adventure.key.Key MCC_ICON_FONT = net.kyori.adventure.key.Key.key("mcc", "icon");
    private static final String[] MCC_TEAMS = {"Red", "Orange", "Yellow", "Lime", "Green", "Cyan", "Aqua", "Blue", "Purple", "Pink"};

    /** owner 2026-12-15 (MCC): "[icon] <team icon> Name whacked a chicken, finishing in 2nd Place!" to everyone but the finisher (cyan, no coin prefix). */
    private void announceFinishToOthers(Player finisher, Racer r, int place, boolean chicken) {
        net.kyori.adventure.text.format.NamedTextColor aqua = net.kyori.adventure.text.format.NamedTextColor.AQUA;
        String team = ctx == null ? null : ctx.teamOf(r.id);
        int ti = team == null ? -1 : java.util.Arrays.asList(MCC_TEAMS).indexOf(team);
        java.awt.Color ac = McmFx.sideColor(ctx, r.side).asBungee().getColor();
        net.kyori.adventure.text.format.TextColor nc = ac == null ? net.kyori.adventure.text.format.NamedTextColor.WHITE
                : net.kyori.adventure.text.format.TextColor.color(ac.getRGB() & 0xFFFFFF);
        Set<Player> to = new java.util.LinkedHashSet<>(world.getPlayers());
        to.addAll(participants());
        to.remove(finisher);
        for (Player v : to) {
            net.kyori.adventure.text.Component icon;
            if (McmFx.hasPack(v)) {
                char glyph = ti < 0 ? '\uE00B' : (char) ('\uE010' + ti);
                icon = net.kyori.adventure.text.Component.text(String.valueOf(glyph), net.kyori.adventure.text.format.NamedTextColor.WHITE).font(MCC_ICON_FONT);
            } else icon = net.kyori.adventure.text.Component.text("\u25A0", nc);
            v.sendMessage(net.kyori.adventure.text.Component.text("[\u25B6] ", aqua)
                    .append(icon).append(net.kyori.adventure.text.Component.space())
                    .append(net.kyori.adventure.text.Component.text(finisher.getName(), nc))
                    .append(net.kyori.adventure.text.Component.text((chicken ? " whacked a chicken" : " crossed the finish line")
                            + ", finishing in " + ordinal(place) + " Place!", aqua)));
        }
    }

    private void spawnWhackText(Location l) {
        TextDisplay td = world.spawn(l, TextDisplay.class, e -> {
            e.text(McmFx.text("§c§lWhack!"));
            e.setBillboard(Display.Billboard.CENTER);
            e.addScoreboardTag(ENT_TAG);
            e.setPersistent(false);
        });
        spawned.add(td);
        Bukkit.getScheduler().runTaskLater(plugin, () -> { td.remove(); spawned.remove(td); }, 30L);
    }

    private void checkTeamBonus() {
        if (bonusSides.size() >= s.teamBonusPlaces(sideMembers.size())) return;
        Set<UUID> online = new HashSet<>();
        for (Player p : participants()) online.add(p.getUniqueId());
        for (Map.Entry<String, List<UUID>> e : sideMembers.entrySet()) {
            if (bonusSides.contains(e.getKey())) continue;
            int on = 0; boolean all = true;
            for (UUID u : e.getValue()) {
                if (!online.contains(u)) continue;
                on++;
                Racer r = racers.get(u);
                if (r == null || !r.finished) { all = false; break; }
            }
            if (!all || on < 2) continue;
            double pool = s.teamBonusPool(bonusSides.size(), sideMembers.size());   // owner 2026-12-15: first 4 of 10 teams stretched to the team count, x 6 / rounds
            int bonus = (int) Math.round(pool);
            bonusSides.add(e.getKey());
            if (bonus <= 0) continue;
            // MCC team pool "shared amongst team members": each online member gets the MCC share (pool / 4)
            int share = (int) Math.round(ctx.teamShare(pool, on));
            int total = share * on;
            ctx.addSidePoints(e.getKey(), total, "Your whole team finished the race!");
            roundSidePts.merge(e.getKey(), total, Integer::sum);
            for (UUID u : e.getValue()) { Racer r = racers.get(u); if (r != null && online.contains(u)) { r.points += share; sideShare.merge(u, share, Integer::sum); } }
            ctx.broadcast("§b★ " + McmFx.sideLabel(ctx, e.getKey()) + " §7all made it! §bTeam bonus +" + bonus + " §8(split)");
            if (bonusSides.size() >= s.teamBonusPlaces(sideMembers.size())) return;
        }
    }

    private void checkRoundEnd() {
        if (phase != Phase.RUNNING) return;
        List<Player> on = participants();
        boolean any = false;
        for (Player p : on) { Racer r = racers.get(p.getUniqueId()); if (r != null && !r.finished) { any = true; break; } }
        if (!any) delay(10, () -> endRound(on.isEmpty() ? "Everyone left" : "Everyone made it!"));
    }

    void onQuit(Player p) {
        if (!running) return;
        Racer r = racers.get(p.getUniqueId());
        if (r != null) removeBoat(r);
        oneHeart(p, false);
        p.setGlowing(false);
        p.setCollidable(true);
        for (Player o : Bukkit.getOnlinePlayers()) { if (o != p && !o.canSee(p)) o.showPlayer(plugin, p); if (o != p && !p.canSee(o)) p.showPlayer(plugin, o); }
        // participants() drops the player after this event; re-check next tick
        delay(2, () -> {
            if (phase == Phase.RUNNING) { checkTeamBonus(); checkRoundEnd(); }
            if (participants().isEmpty() && (phase == Phase.PRE || phase == Phase.RUNNING)) endRound("Everyone left");
        });
    }

    // ===================================================================== chickens & cleanup

    /**
     * Goal chickens and decoys. The pen can be far outside every player's view distance (Kite Festival: ~350 blocks
     * from the gantry, Frozen Canal: ~120), so the chunks of every chicken spot get their own plugin ticket for the
     * whole round ({@link Paster#hold}, released with the slot) before anything is spawned, and the chickens are
     * persistent (a non-persistent entity is discarded when its chunk unloads - the cause of the empty Kite pen).
     * {@link #checkChickens} re-spawns any that still go missing.
     */
    private void spawnChickens() {
        chickenAt.clear(); decoyAt.clear(); chickenRespawns = 0;
        if (s.finishLine) return;   // Race: the finish is a line / gate volume (TgMapData.pen), no chickens
        if (data.chickenSpawns.isEmpty()) return;
        // owner (feedback 3): the finish is a whole row of chickens - one chicken on every spot of the row
        int n = Math.min(40, Math.max(data.chickenSpawns.size(), Math.min(s.chickenCount, 40)));
        for (int i = 0; i < n; i++) chickenAt.add(plugin.placer().loc(world, cur.slot, data.chickenSpawns.get(i % data.chickenSpawns.size())));
        int bad = 0;
        for (int[] dp : decoySpots()) {
            if (dp == null || dp.length < 3) { bad++; continue; }
            Location l = plugin.placer().loc(world, cur.slot, dp[0] + 0.5, dp[1], dp[2] + 0.5);
            l.setYaw(rnd.nextFloat() * 360f - 180f);
            decoyAt.add(l);
        }
        Set<Long> held = new HashSet<>();
        int unloaded = 0;
        List<Location> all = new ArrayList<>(chickenAt); all.addAll(decoyAt);
        for (Location l : all)
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {   // the spot's chunk and its neighbours (wandering)
                int cx = (l.getBlockX() >> 4) + dx, cz = (l.getBlockZ() >> 4) + dz;
                if (!held.add((((long) cx) << 32) | (cz & 0xFFFFFFFFL))) continue;
                if (!world.isChunkLoaded(cx, cz)) unloaded++;
                plugin.paster().hold(world, cur.slot, cx, cz);
            }
        if (unloaded > 0) plugin.getLogger().info("Race round " + round + " " + cur.map.id() + ": loaded " + unloaded + " chicken chunks that were not loaded");
        for (int i = 0; i < chickenAt.size(); i++) chickens.add(spawnGoal(chickenAt.get(i)));
        for (int i = 0; i < decoyAt.size(); i++) decoys.add(spawnDecoy(decoyAt.get(i)));
        if (bad > 0) plugin.getLogger().warning("Race map " + cur.map.id() + ": " + bad + " decoy chicken entries are not {x,y,z}");
        int ok = 0;
        for (Chicken c : chickens) if (c.isValid()) ok++;
        if (ok < chickens.size()) plugin.getLogger().warning("Race round " + round + " " + cur.map.id() + ": only " + ok + "/" + chickens.size() + " goal chickens are valid right after spawning");
        if (s.logPunches)
            plugin.getLogger().info("Race round " + round + " " + cur.map.id() + ": spawned " + chickens.size() + " goal chickens"
                    + (decoys.isEmpty() ? "" : " + " + decoys.size() + " decoys") + " (" + held.size() + " chunks held)");
    }

    /** Decoy feet blocks for this round (local). */
    private List<int[]> decoySpots() {
        if (!s.decoysEnabled) return List.of();   // owner (feedback 3): no fakes - decoys off by default
        List<int[]> l = cur.map.decoyChickens();
        if (l != null && !l.isEmpty()) return l;
        if (!cur.map.scatterDecoys()) return List.of();
        return decoyCache.computeIfAbsent(data, d -> com.mcm.games.race.model.DecoySpots.pick(d, com.mcm.games.race.model.DecoySpots.DEFAULT_COUNT, d.seed));
    }
    private final Map<TgMapData, List<int[]>> decoyCache = new java.util.WeakHashMap<>();
    private final Map<UUID, Long> decoyMsgTick = new HashMap<>();

    private Chicken spawnGoal(Location l) {
        Chicken c = world.spawn(l, Chicken.class, e -> {
            e.addScoreboardTag(ENT_TAG);
            e.addScoreboardTag(CHICKEN_TAG);
            e.setInvulnerable(true);
            e.setPersistent(true);              // survives a chunk unload; removed by tag at round end / on load
            e.setRemoveWhenFarAway(false);
            e.setCollidable(false);
            e.setAdult();
            e.setAgeLock(true);
            e.setAI(s.chickenWander);
            e.setSilent(false);
            e.customName(McmFx.text(s.chickenName));
            e.setCustomNameVisible(true);
        });
        spawned.add(c);
        return c;
    }

    private Chicken spawnDecoy(Location l) {
        Chicken c = world.spawn(l, Chicken.class, e -> {
            e.addScoreboardTag(ENT_TAG);
            e.addScoreboardTag(DECOY_TAG);
            e.setInvulnerable(true);
            e.setPersistent(true);
            e.setRemoveWhenFarAway(false);
            e.setCollidable(false);
            e.setAdult();
            e.setAgeLock(true);
            e.setAI(true);                      // wanders; put back home when further than goal.decoy-leash-radius
            e.setSilent(false);
            e.customName(McmFx.text(s.chickenName));   // same "Punch me!" tag as the real ones (owner, playtest 2)
            e.setCustomNameVisible(true);
        });
        decoyHome.put(c.getUniqueId(), l);
        spawned.add(c);
        return c;
    }

    /** Once a second (pre-round and running): re-spawn any goal chicken or decoy that is gone, with a warning. */
    private void checkChickens() {
        if (world == null || cur == null) return;
        for (int i = 0; i < chickens.size() && i < chickenAt.size(); i++) {
            Chicken c = chickens.get(i);
            if (c.isValid()) continue;
            Location at = chickenAt.get(i);
            boolean loaded = world.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4);
            plugin.getLogger().warning("Race round " + round + " " + cur.map.id() + ": goal chicken " + i + " is gone (dead=" + c.isDead()
                    + ", chunk loaded=" + loaded + "); re-spawning it in the pen");
            if (!loaded) plugin.paster().hold(world, cur.slot, at.getBlockX() >> 4, at.getBlockZ() >> 4);
            spawned.remove(c);
            chickens.set(i, spawnGoal(at));
            chickenRespawns++;
        }
        for (int i = 0; i < decoys.size() && i < decoyAt.size(); i++) {
            Chicken c = decoys.get(i);
            if (c.isValid()) continue;
            Location at = decoyAt.get(i);
            boolean loaded = world.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4);
            plugin.getLogger().warning("Race round " + round + " " + cur.map.id() + ": decoy " + i + " is gone (chunk loaded=" + loaded + "); re-spawning it");
            if (!loaded) plugin.paster().hold(world, cur.slot, at.getBlockX() >> 4, at.getBlockZ() >> 4);
            spawned.remove(c);
            decoyHome.remove(c.getUniqueId());
            decoys.set(i, spawnDecoy(at));
            chickenRespawns++;
        }
    }

    /** A chunk of our world loaded its entities: drop Race entities left over from an earlier round (persistent chickens). */
    void onEntitiesLoad(List<Entity> list) {
        for (Entity e : list)
            if (e.getScoreboardTags().contains(ENT_TAG) && !spawned.contains(e)) e.remove();
    }

    /** Fork stats: how often each line's checkpoint gate was passed this round (logged at the end of the round). */
    private final Map<String, Integer> lineTaken = new java.util.TreeMap<>();

    private void cleanupRound() {
        if (!lineTaken.isEmpty()) { plugin.getLogger().info("Race fork lines taken this round (gate passes): " + lineTaken); lineTaken.clear(); }
        boatTeamClear();
        if (fx != null) { fx.stop(); fx = null; }
        crash.clear();
        for (Entity e : new ArrayList<>(spawned)) if (e != null && e.isValid()) e.remove();
        spawned.clear();
        chickens.clear();
        decoys.clear();
        decoyHome.clear();
        chickenAt.clear(); decoyAt.clear();
        flying.clear(); flyingLast.clear(); flyingSince.clear(); snowDone.clear();
        for (Racer r : racers.values()) r.boat = null;
        if (world != null) {
            for (long k : placed) {
                Block b = world.getBlockAt(TgMapData.SparseBlocks.kx(k), TgMapData.SparseBlocks.ky(k), TgMapData.SparseBlocks.kz(k));
                if (b.getType().name().endsWith("_CONCRETE")) b.setType(Material.AIR, false);
            }
            for (Entity e : world.getEntities()) {
                if (e instanceof Player) continue;
                if (e.getScoreboardTags().contains(ENT_TAG) || e instanceof org.bukkit.entity.Item
                        || e instanceof org.bukkit.entity.Projectile || e instanceof Boat) e.remove();
            }
        }
        placed.clear();
    }

    /**
     * Racers cannot see each other's boats (hidden entities are never sent, so boats cannot bump client-side). In elytra
     * races everyone else is a glowing outline (invisible + glowing, elytra hidden); in boat races racers are hidden and
     * shown as glowing ghost markers (updateGhosts); in the other races racers are fully hidden. Player collisions are off through the tg_nc team either way.
     */
    private void hideRacersSync() {
        List<Player> on = participants();
        Kit kit = cur == null || cur.map == null ? null : cur.map.kit();
        boolean ghost = kit == Kit.ELYTRA_FIREWORKS;   // boat races use updateGhosts (markers) instead
        if (ghost) {
            PotionEffect inv = new PotionEffect(PotionEffectType.INVISIBILITY, 200, 0, false, false, false);
            for (Player o : on) {
                PotionEffect have = o.getPotionEffect(PotionEffectType.INVISIBILITY);
                if (have == null || have.getDuration() < 100) o.addPotionEffect(inv);
                if (!o.isGlowing()) o.setGlowing(true);
            }
        }
        // owner 2026-12-06 (Frozen Canal: "I can see other people's boats ... collisions are on"): the viewers used to be the
        // participants only, so anyone else in the race world who is not a spectator (a late joiner / admin in creative, often in a
        // boat of their own) still saw every race boat, and their client collided with them. Every non-spectator in the world is a
        // viewer now; spectators cannot collide and keep seeing everything.
        List<Player> viewers = new ArrayList<>(on);
        if (world != null) for (Player p : world.getPlayers())
            if (p.getGameMode() != GameMode.SPECTATOR && !viewers.contains(p)) viewers.add(p);
        for (Player v : viewers) {
            // every race boat that is not the viewer's own (also a boat no longer linked to its racer)
            Racer rv = racers.get(v.getUniqueId());
            Entity own = rv == null ? null : rv.boat;
            for (Entity e : spawned)
                if (e instanceof Boat b && b != own && b.isValid() && !b.getPassengers().contains(v) && v.canSee(b)) v.hideEntity(plugin, b);
            for (Player o : on) {
                if (o == v) continue;
                if (ghost) {
                    if (!v.canSee(o)) v.showPlayer(plugin, o);
                    // invisibility does not hide worn items: show the others with nothing on
                    try {
                        java.util.Map<org.bukkit.inventory.EquipmentSlot, ItemStack> none = new java.util.EnumMap<>(org.bukkit.inventory.EquipmentSlot.class);
                        ItemStack air = new ItemStack(Material.AIR);
                        for (org.bukkit.inventory.EquipmentSlot slot : new org.bukkit.inventory.EquipmentSlot[]{
                                org.bukkit.inventory.EquipmentSlot.HEAD, org.bukkit.inventory.EquipmentSlot.CHEST,
                                org.bukkit.inventory.EquipmentSlot.LEGS, org.bukkit.inventory.EquipmentSlot.FEET,
                                org.bukkit.inventory.EquipmentSlot.HAND, org.bukkit.inventory.EquipmentSlot.OFF_HAND}) none.put(slot, air);
                        v.sendEquipmentChange(o, none);
                    } catch (RuntimeException ignored) { }
                } else if (v.canSee(o)) v.hidePlayer(plugin, o);
                Racer ro = racers.get(o.getUniqueId());
                if (ro != null && ro.boat != null && ro.boat.isValid() && ro.boat != v.getVehicle() && v.canSee(ro.boat)) v.hideEntity(plugin, ro.boat);
            }
        }
    }

    /** Boat races: racers and boats are hidden (a passenger only moves with its vehicle, so a hidden boat would freeze a
     *  visible rider). Each racer gets a glowing ghost instead: their head plus name, following them, with no collision. */
    private final Map<UUID, Display[]> ghosts = new HashMap<>();

    private void updateGhosts(List<Player> on) {
        Kit kit = cur == null || cur.map == null ? null : cur.map.kit();
        if (kit != Kit.BOAT || world == null) { clearGhosts(); return; }
        Set<UUID> keep = new HashSet<>();
        for (Player o : on) {
            if (!o.getWorld().equals(world) || o.getGameMode() == GameMode.SPECTATOR || !racers.containsKey(o.getUniqueId())) continue;
            keep.add(o.getUniqueId());
            try {
                Location eye = o.getEyeLocation();
                Location headAt = eye.clone();
                headAt.setPitch(0f);
                Location nameAt = eye.clone().add(0, 0.55, 0);
                Display[] g = ghosts.get(o.getUniqueId());
                if (g == null || !g[0].isValid() || !g[1].isValid()) {
                    if (g != null) for (Display d : g) if (d != null && d.isValid()) d.remove();
                    ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
                    org.bukkit.inventory.meta.SkullMeta sm = (org.bukkit.inventory.meta.SkullMeta) skull.getItemMeta();
                    sm.setOwningPlayer(o);
                    skull.setItemMeta(sm);
                    org.bukkit.entity.ItemDisplay head = world.spawn(headAt, org.bukkit.entity.ItemDisplay.class, d -> {
                        d.setItemStack(skull);
                        d.setItemDisplayTransform(org.bukkit.entity.ItemDisplay.ItemDisplayTransform.HEAD);
                        d.setGlowing(true);
                        d.setTeleportDuration(2);
                        d.setPersistent(false);
                        d.addScoreboardTag("race_ghost");
                    });
                    TextDisplay name = world.spawn(nameAt, TextDisplay.class, d -> {
                        d.setText(o.getName());
                        d.setBillboard(Display.Billboard.CENTER);
                        d.setSeeThrough(true);
                        d.setTeleportDuration(2);
                        d.setPersistent(false);
                        d.addScoreboardTag("race_ghost");
                    });
                    o.hideEntity(plugin, head);
                    o.hideEntity(plugin, name);
                    g = new Display[]{head, name};
                    ghosts.put(o.getUniqueId(), g);
                } else {
                    g[0].teleport(headAt);
                    g[1].teleport(nameAt);
                }
            } catch (RuntimeException ignored) { }
        }
        ghosts.entrySet().removeIf(e -> {
            if (keep.contains(e.getKey())) return false;
            for (Display d : e.getValue()) if (d != null && d.isValid()) d.remove();
            return true;
        });
    }

    private void clearGhosts() {
        if (ghosts.isEmpty()) return;
        for (Display[] g : ghosts.values()) for (Display d : g) if (d != null && d.isValid()) d.remove();
        ghosts.clear();
    }

    /** Undo hideRacersSync for everyone online (round end, stop, quit). */
    private void showRacers() {
        for (Player v : Bukkit.getOnlinePlayers())
            for (Player o : Bukkit.getOnlinePlayers())
                if (o != v && !v.canSee(o)) v.showPlayer(plugin, o);
    }

    private void resetPlayers() {
        clearGhosts();
        showRacers();
        if (ctx == null) return;
        List<Player> all = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (racers.containsKey(p.getUniqueId()) || (world != null && p.getWorld().equals(world))) all.add(p);
        for (Player p : all) {
            if (p.isInsideVehicle()) p.leaveVehicle();
            oneHeart(p, false);                     // elytra maps: health back to normal after the round
            p.setGlowing(false);
            p.setCollidable(true);
            p.removePotionEffect(PotionEffectType.INVISIBILITY);
            p.removePotionEffect(PotionEffectType.SLOWNESS);
            if (world != null && p.getWorld().equals(world)) {
                p.getInventory().clear();
                p.getInventory().setArmorContents(null);
                if (p.isGliding()) p.setGliding(false);
            }
        }
        ScoreTeams.clear(Bukkit.getOnlinePlayers());
    }

    // ===================================================================== blocks

    static long key(Block b) { return TgMapData.SparseBlocks.key(b.getX(), b.getY(), b.getZ()); }

    /** May this player place a block here? (bridging maps, racing, concrete, inside build bounds, into air) */
    boolean canPlace(Player p, Block b, Material type, Material replaced) {
        if (phase != Phase.RUNNING || data == null || !cur.map.kit().bridging()) return false;
        Racer r = racers.get(p.getUniqueId());
        if (r == null || r.finished) return false;
        if (!type.name().endsWith("_CONCRETE")) return false;
        if (!(replaced == Material.AIR || replaced == Material.CAVE_AIR || replaced == Material.VOID_AIR)) return false;
        TgMapData.Region box = data.buildBounds != null ? data.buildBounds : data.playBounds;
        return box == null || box.contains(lx(b.getX() + 0.5), ly(b.getY() + 0.5), lz(b.getZ() + 0.5));
    }

    void onPlaced(Player p, Block b) {
        placed.add(key(b));
        if (s.infiniteBlocks) scheduleRefill(p, b.getType());
    }

    /** Infinite bridging blocks: top the player's concrete back up to kit.concrete (one pending refill per player). */
    private void scheduleRefill(Player p, Material m) {
        Racer r = racers.get(p.getUniqueId());
        if (r == null || r.refillPending) return;
        r.refillPending = true;
        UUID id = p.getUniqueId();
        delay(s.refillDelayTicks, () -> {
            r.refillPending = false;
            Player q = Bukkit.getPlayer(id);
            if (q != null && q.isOnline() && isRacing(q) && cur.map.kit().bridging()) refill(q, m);
        });
    }

    /** Counts every stack of {@code m} (main inventory + off hand) so a refill never adds a second full stack. */
    private void refill(Player p, Material m) {
        PlayerInventory inv = p.getInventory();
        int total = 0;
        for (int i = 0; i < 36; i++) { ItemStack it = inv.getItem(i); if (it != null && it.getType() == m) total += it.getAmount(); }
        ItemStack off = inv.getItemInOffHand();
        if (off.getType() == m) total += off.getAmount();
        int need = s.concrete - total;
        if (need <= 0) return;
        if (off.getType() == m && off.getAmount() < 64) {
            int add = Math.min(need, 64 - off.getAmount());
            off.setAmount(off.getAmount() + add);
            inv.setItemInOffHand(off);
            need -= add;
        }
        for (int i = 0; i < 36 && need > 0; i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType() != m || it.getAmount() >= 64) continue;
            int add = Math.min(need, 64 - it.getAmount());
            it.setAmount(it.getAmount() + add);
            inv.setItem(i, it);
            need -= add;
        }
        // stack used up completely: put it back in its kit slot (0, then 3, 4, ...) or the first free slot
        int[] pref = {0, 3, 4, 5, 6, 7, 8};
        for (int i = 0; i < pref.length && need > 0; i++) {
            ItemStack it = inv.getItem(pref[i]);
            if (it != null && !it.getType().isAir()) continue;
            int n = Math.min(64, need);
            inv.setItem(pref[i], new ItemStack(m, n));
            need -= n;
        }
        if (need > 0) inv.addItem(new ItemStack(m, Math.min(64, need)));
    }

    /** Only player-placed concrete can be broken (anyone's), only while racing. */
    boolean canBreak(Player p, Block b) {
        if (phase != Phase.RUNNING || data == null || !cur.map.kit().bridging()) return false;
        Racer r = racers.get(p.getUniqueId());
        if (r == null || r.finished) return false;
        return placed.contains(key(b));
    }

    void onBroken(Block b) { placed.remove(key(b)); }

    double lx(double wx) { return plugin.placer().lx(cur.slot, wx); }
    double ly(double wy) { return plugin.placer().ly(wy); }
    double lz(double wz) { return plugin.placer().lz(cur.slot, wz); }

    // ===================================================================== combat & karma

    /** Move packet of a participant (GameListener): feeds the elytra crash rule with every position, not just the one sampled per tick. */
    void onMove(Player p, Location from, Location to) {
        if (fx == null || !isRacing(p) || p.isInsideVehicle() || !p.isGliding()) return;
        MapFeatures mf = fx.features();
        if (!mf.crashKills || !s.crashKills || cur.map.kit() == Kit.ELYTRA_FIREWORKS) return;   // owner 2026-12-06: see featureStep
        Racer r = racers.get(p.getUniqueId());
        if (r == null || tick - r.lastRespawnTick < 10 || tick - goTick < 10) return;
        crash.moveContact(p, from, to, mf, new double[]{lx(to.getX()), ly(to.getY()), lz(to.getZ())});
    }

    /**
     * owner 2026-12-06 (every elytra map): racers have one heart and die only from a real collision - vanilla elytra kinetic damage
     * (FLY_INTO_WALL) or a hard landing (FALL, only once they have glided since their last spawn, so the start drop and a gentle
     * touch-down never count). Lethal damage is cancelled and becomes a normal Race crash (no death screen); smaller damage is
     * vanilla. Returns true when the event was handled here (GameListener then leaves it alone).
     */
    boolean elytraImpact(Player p, org.bukkit.event.entity.EntityDamageEvent e) {
        org.bukkit.event.entity.EntityDamageEvent.DamageCause c = e.getCause();
        if (c != org.bukkit.event.entity.EntityDamageEvent.DamageCause.FLY_INTO_WALL && c != org.bukkit.event.entity.EntityDamageEvent.DamageCause.FALL) return false;
        if (cur == null || cur.map.kit() != Kit.ELYTRA_FIREWORKS || !isRacing(p)) return false;
        Racer r = racers.get(p.getUniqueId());
        e.setCancelled(true);
        if (r == null || tick < r.holdUntil || tick - r.lastRespawnTick < 10 || tick - goTick < 10) return true;
        if (c == org.bukkit.event.entity.EntityDamageEvent.DamageCause.FALL && !r.glided) return true;
        if (e.getFinalDamage() < p.getHealth()) { e.setCancelled(false); return true; }     // survivable: vanilla (half a heart left)
        p.setFallDistance(0f);
        deathCue(p);
        boolean wall = c == org.bukkit.event.entity.EntityDamageEvent.DamageCause.FLY_INTO_WALL;
        p.sendMessage("§c✖ Crash! §7You " + (wall ? "flew into a wall" : "hit the ground too hard") + ". §7Back to "
                + (fx != null && !fx.features().sections.isEmpty() ? "the start of your section." : fx != null && fx.features().respawnAtStart ? "the start." : "your checkpoint."));
        respawn(p, true, wall ? "§7flew into a wall." : "§7hit the ground too hard.");
        return true;
    }

    boolean isRacing(Player p) {
        if (!running || phase != Phase.RUNNING) return false;
        Racer r = racers.get(p.getUniqueId());
        return r != null && !r.finished && p.getWorld().equals(world) && p.getGameMode() != GameMode.SPECTATOR;
    }

    boolean isParticipant(Player p) { return racers.containsKey(p.getUniqueId()); }
    boolean isFinished(Player p) { Racer r = racers.get(p.getUniqueId()); return r != null && r.finished; }

    /** A racer punched another racer. Returns false if punching is locked by karma. */
    /** The finish volume: the map's goal region grown by 1 block each way (a fast flyer or boat cannot skip it in one tick... mostly; see README). */
    private static TgMapData.Region finishVolume(TgMapData.Region pen) {
        return TgMapData.Region.of(pen.minX() - 1, pen.minY() - 1, pen.minZ() - 1, pen.maxX() + 1, pen.maxY() + 1, pen.maxZ() + 1);
    }

    void punch(Player attacker, Player victim) {
        if (!s.punching) return;   // Race: punching off by default (race.punching)
        Racer a = racers.get(attacker.getUniqueId()), v = racers.get(victim.getUniqueId());
        if (a == null || v == null) return;
        if (s.kEnabled && a.lockUntil > tick) {
            temp(a, "§4Karma lock! §7You can't punch for " + Math.max(1, (a.lockUntil - tick + 19) / 20) + " s.");
            McmFx.sound(attacker, Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f);
            return;
        }
        if (tick - v.lastKnockTick < s.hitCooldownTicks) return;
        // karma: punching a high-karma player gives none; repeat victims give more
        if (s.kEnabled && v.karma < s.kGlowFrom) {
            double gain = s.kPerPunch;
            if (victim.getUniqueId().equals(a.lastVictim) && tick - a.lastVictimTick <= s.kSameSeconds * 20L) gain += s.kSameBonus;
            a.karma += gain;
        }
        a.lastVictim = victim.getUniqueId();
        a.lastVictimTick = tick;
        if (s.kEnabled && a.karma >= s.kLockFrom && a.lockUntil <= tick) {
            a.lockUntil = tick + s.kLockSeconds * 20L;
            temp(a, "§4Karma lock! §7Too much punching - " + s.kLockSeconds + " s cooldown.");
            McmFx.sound(attacker, Sound.ENTITY_VILLAGER_NO, 1f, 0.8f);
        }
        float cd = attacker.getAttackCooldown();
        double h = s.kbPunchH * (cd < 0.9f ? 0.7 : 1.0) + (attacker.isSprinting() && cd >= 0.9f ? s.kbSprint : 0);
        double yaw = Math.toRadians(attacker.getLocation().getYaw());
        Vector dir = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        knock(victim, v, dir, h, s.kbPunchV);
        if (s.kEnabled) v.protection = Math.min(s.protMax, v.protection + s.protPerHit);
    }

    // ------------------------------------------------------------------ snowballs

    /** Racers' snowballs in flight: id -> snowball, and its position at the previous sweep. */
    private final Map<UUID, org.bukkit.entity.Snowball> flying = new HashMap<>();
    private final Map<UUID, Vector> flyingLast = new HashMap<>();
    private final Map<UUID, Long> flyingSince = new HashMap<>();
    /** Snowballs whose hit was already decided (the three detection paths may all see the same one). */
    private final Set<UUID> snowDone = new HashSet<>();

    void trackSnowball(org.bukkit.entity.Snowball sb) {
        if (!running) return;
        flying.put(sb.getUniqueId(), sb);
        flyingLast.put(sb.getUniqueId(), sb.getLocation().toVector());
        flyingSince.put(sb.getUniqueId(), tick);
    }

    /**
     * Our own hit test, every tick: the segment each racer snowball moved since the last tick against every other
     * racer's (slightly grown) hitbox. Does not depend on vanilla projectile picking or on a damage event.
     */
    private void sweepSnowballs() {
        if (flying.isEmpty()) return;
        List<Player> targets = new ArrayList<>();
        for (Player p : participants()) if (isRacing(p)) targets.add(p);
        for (java.util.Iterator<Map.Entry<UUID, org.bukkit.entity.Snowball>> it = flying.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, org.bukkit.entity.Snowball> en = it.next();
            UUID id = en.getKey();
            org.bukkit.entity.Snowball sb = en.getValue();
            Vector last = flyingLast.get(id);
            if (!sb.isValid() || snowDone.contains(id) || tick - flyingSince.getOrDefault(id, tick) > 200 || !sb.getWorld().equals(world)) {
                it.remove(); flyingLast.remove(id); flyingSince.remove(id);
                continue;
            }
            Vector now = sb.getLocation().toVector();
            flyingLast.put(id, now);
            if (last == null) continue;
            Vector seg = now.clone().subtract(last);
            double len = seg.length();
            UUID shooter = sb.getShooter() instanceof Player sp ? sp.getUniqueId() : null;
            for (Player p : targets) {
                if (p.getUniqueId().equals(shooter)) continue;
                org.bukkit.util.BoundingBox bb = p.getBoundingBox().expand(0.3);
                boolean hit = len < 1e-4 ? bb.contains(now) : bb.rayTrace(last, seg.clone().multiply(1 / len), len) != null;
                if (!hit) continue;
                snowballHit(sb, p, "sweep");
                sb.remove();
                break;
            }
        }
    }

    /** A snowball touched a player (from the hit event, the damage event or the sweep). Decides, logs, knocks back. */
    void snowballHit(org.bukkit.entity.Snowball sb, Player victim, String via) {
        if (!snowDone.add(sb.getUniqueId())) return;
        Player shooter = sb.getShooter() instanceof Player sp ? sp : null;
        Racer v = racers.get(victim.getUniqueId());
        String why;
        if (!running || phase != Phase.RUNNING) why = "round not running (phase " + phase + ")";
        else if (shooter != null && shooter.equals(victim)) why = "own snowball";
        else if (shooter != null && !isRacing(shooter)) why = "thrower not racing (finished / spectator / not a participant)";
        else if (v == null) why = "victim not a participant";
        else if (!isRacing(victim)) why = "victim not racing (finished / spectator)";
        else why = null;
        String who = (shooter == null ? "?" : shooter.getName()) + " -> " + victim.getName();
        if (why != null) {
            if (s != null && s.logSnowballs) plugin.getLogger().info("Race snowball " + who + " (via " + via + ") REJECTED: " + why);
            return;
        }
        Vector dir = sb.getVelocity().clone().setY(0);
        if (dir.lengthSquared() < 1e-6) {
            Vector last = flyingLast.get(sb.getUniqueId());
            if (last != null) dir = sb.getLocation().toVector().subtract(last).setY(0);
        }
        if (dir.lengthSquared() < 1e-6 && shooter != null)
            dir = victim.getLocation().toVector().subtract(shooter.getLocation().toVector()).setY(0);
        String mode = victim.isInsideVehicle() ? "boat" : victim.isGliding() ? "gliding" : "on foot";
        if (s.logSnowballs) plugin.getLogger().info("Race snowball " + who + " (via " + via + ", " + mode + ") ACCEPTED");
        knock(victim, v, dir, s.kbSnowH, s.kbSnowV);
        if (s.kEnabled) v.protection = Math.min(s.protMax, v.protection + s.protPerHit);
        McmFx.soundAt(victim.getLocation(), Sound.BLOCK_SNOW_BREAK, 1f, 1.2f);
        if (s.kEnabled && s.snowKarma && shooter != null) {
            Racer a = racers.get(shooter.getUniqueId());
            if (a != null && v.karma < s.kGlowFrom) {
                a.karma += s.kPerPunch;
                if (a.karma >= s.kLockFrom && a.lockUntil <= tick) {
                    a.lockUntil = tick + s.kLockSeconds * 20L;
                    temp(a, "§4Karma lock! §7Too much punching - " + s.kLockSeconds + " s cooldown.");
                }
            }
        }
    }

    private void knock(Player victim, Racer v, Vector dirIn, double h, double up) {
        if (dirIn.lengthSquared() < 1e-6) return;
        Vector dir = dirIn.clone().normalize();
        double mult = takenMult(v);
        Entity veh = victim.getVehicle();
        if (victim.isGliding() && veh == null) {
            // Elytra: the server does not know a glider's real velocity (the client flies it), and setVelocity
            // replaces it. Add the shove to the measured flight velocity instead of wiping it out.
            Vector fly = v.vel.clone();
            if (fly.lengthSquared() > 9) fly.normalize().multiply(3);
            double gm = s.glideKbMult;
            victim.setVelocity(new Vector(fly.getX() + dir.getX() * h * mult * gm,
                    fly.getY() + up * 0.6 * Math.min(1.25, mult),
                    fly.getZ() + dir.getZ() * h * mult * gm));
            v.lastKnockTick = tick;
            victim.playHurtAnimation(0);
            McmFx.soundAt(victim.getLocation(), Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.8f, 1f);
            return;
        }
        Vector cur = victim.getVelocity();
        Vector out = new Vector(cur.getX() * 0.5 + dir.getX() * h * mult,
                Math.min(0.45, Math.max(cur.getY() * 0.5, 0) + up * Math.min(1.25, mult)),
                cur.getZ() * 0.5 + dir.getZ() * h * mult);
        if (veh != null) pushVehicle(veh, out.clone().setY(Math.min(0.2, out.getY())));
        else victim.setVelocity(out);
        v.lastKnockTick = tick;
        victim.playHurtAnimation(0);
        McmFx.soundAt(victim.getLocation(), Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.8f, 1f);
    }

    private double takenMult(Racer v) {
        if (!s.kEnabled) return 1.0;          // owner (playtest 2): karma off = always full knockback
        double m = 1.0;
        if (v.karma > s.kMoreFrom) m = Math.min(s.kMaxMult, 1 + s.kPerKarma * (v.karma - s.kMoreFrom));
        return m * (1 - Math.max(0, Math.min(0.95, v.protection)));
    }

    private String karmaText(Racer r) {
        if (r.lockUntil > tick) return "§4Locked";
        if (r.karma >= s.kGlowFrom) return "§cMenace";
        if (r.karma > s.kMoreFrom) return "§eRowdy";
        return "§aCalm";
    }

    // ===================================================================== ticks

    private void onTick() {
        if (!running) return;
        tick++;
        if (data == null || cur == null) return;
        List<Player> on = participants();
        if (tick % 5 == 0) {
            List<String> names = new ArrayList<>();
            Set<String> red = new HashSet<>();
            for (Racer r : racers.values()) { names.add(r.name); if (r.glowing) red.add(r.name); }
            for (Chicken c : chickens) names.add(c.getUniqueId().toString());
            for (Chicken c : decoys) names.add(c.getUniqueId().toString());
            List<Player> viewers = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) if (p.getWorld().equals(world)) viewers.add(p);
            ScoreTeams.sync(viewers, names, red);
        }
        if (s.hideRacers && tick % 5 == 0) hideRacersSync();
        if (s.hideRacers) updateGhosts(on);
        if (phase == Phase.RUNNING && s.hudPosition && tick % s.hudRefreshTicks == 0) actionBars(on);   // owner 2026-12-07: live place + gap
        if (phase != Phase.PRE && phase != Phase.RUNNING && phase != Phase.INTERMISSION) return;
        int lethalFall = cur.map.lethalFallHeight();
        if (phase == Phase.RUNNING) sweepSnowballs();
        if (phase == Phase.RUNNING && fx != null) {
            List<Location> near = new ArrayList<>();
            for (Player p : on) if (p.getWorld().equals(world) && p.getGameMode() != GameMode.SPECTATOR) near.add(p.getLocation());
            fx.tick(tick - goTick, near, this::occupied);
        }
        for (UUID w : watchers) {
            Player p = Bukkit.getPlayer(w);
            if (p != null && p.isOnline() && p.getWorld().equals(world) && p.getGameMode() == GameMode.SPECTATOR) confine(p);
        }
        for (Player p : on) {
            if (!p.getWorld().equals(world)) continue;
            Racer r = racers.get(p.getUniqueId());
            Location l = p.getLocation();
            double x = lx(l.getX()), y = ly(l.getY()), z = lz(l.getZ());
            // measured velocity (blocks/tick) for gliding knockback
            Location prevLoc = r.lastLoc;
            if (r.lastLoc != null && r.lastLoc.getWorld() == l.getWorld() && r.lastLoc.distanceSquared(l) < 64)
                r.vel = l.toVector().subtract(r.lastLoc.toVector());
            else r.vel = new Vector();
            r.lastLoc = l;
            if (p.getGameMode() == GameMode.SPECTATOR) { oneHeart(p, false); confine(p); continue; }
            if (phase == Phase.PRE) {
                boolean out = data.startStrip != null && !data.startStrip.contains(x, y, z) && !p.isInsideVehicle();
                if (out || y < data.voidY) placeAtStart(p, r, r.spawnIdx, false);
                continue;
            }
            if (phase == Phase.RUNNING) boatSettle(p, r);
            if (r != null && r.finished) oneHeart(p, false);
            if (phase != Phase.RUNNING || r.finished) continue;
            if (cur.map.kit() == Kit.ELYTRA_FIREWORKS) {
                // owner 2026-12-06: put back at the start after GO = held on the spot for START_HOLD_TICKS, then the "floor" opens
                if (r.holdUntil > tick && r.holdAt != null) {
                    if (l.getWorld() != r.holdAt.getWorld() || l.distanceSquared(r.holdAt) > 0.04) {
                        Location h = r.holdAt.clone(); h.setYaw(l.getYaw()); h.setPitch(l.getPitch());
                        p.teleport(h);
                    }
                    p.setVelocity(new Vector()); p.setFallDistance(0f);
                    if (!r.quietHold && (r.holdUntil - tick) % 20 == 0) McmFx.title(p, "", "§7Dropping in §f" + (r.holdUntil - tick) / 20 + "§7...", 0, 22, 4);
                    continue;
                }
                if (r.launchOnRelease) {
                    // owner 2026-12-07 (respawn-sections): off the section start into a glide, facing down the route, slightly nose down
                    r.launchOnRelease = false;
                    float yaw = r.holdAt != null ? r.holdAt.getYaw() : l.getYaw();
                    p.setVelocity(dirFromYawPitch(yaw, 12f).multiply(SECTION_LAUNCH_SPEED));
                    glideNextTick(p);
                }
                // no rockets: a racer who has glided and then stands on the ground has no way up again - back to the start after a moment
                @SuppressWarnings("deprecation") boolean ground = p.isOnGround();
                if (p.isGliding()) { r.glided = true; r.groundTicks = 0; }
                else if (r.glided && kitRockets() == 0 && (ground || p.isInWater()) && ++r.groundTicks >= LANDED_TICKS) {
                    respawn(p, false, null, "§c§lLANDED", "§7Keep flying - touching the ground sends you back");
                    continue;
                } else if (!ground) r.groundTicks = 0;
            }
            if (y < data.voidY || (data.playBounds != null && !data.playBounds.contains(x, y, z))) { respawn(p, false); continue; }
            // Race finish: crossing the finish line / gate volume (the map's pen region, 1 block of slack all round)
            if (s.finishLine && data.pen != null && (fx == null || fx.features().course == null) && (finishVolume(data.pen).contains(x, y, z)                          // E5: swept test (a fast glider can skip a thin volume)
                    || prevLoc != null && prevLoc.getWorld() == l.getWorld() && prevLoc.distanceSquared(l) < 100
                       && through(finishVolume(data.pen), lx(prevLoc.getX()), ly(prevLoc.getY()), lz(prevLoc.getZ()), x, y, z))) { whack(p, null); continue; }
            boolean hz = false;
            for (TgMapData.Region hr : data.hazardRegions) if (hr.contains(x, y, z)) { hz = true; break; }
            if (!hz && !hazardMats.isEmpty()) {
                Block feet = l.getBlock();
                hz = hazardMats.contains(feet.getType()) || hazardMats.contains(l.clone().add(0, -0.2, 0).getBlock().getType());
            }
            if (!hz && p.isGliding() && !hazardMats.isEmpty()) hz = boxTouches(p);
            if (hz) { respawn(p, true); continue; }
            if (fx != null && tick % 8 == 0) fx.markerParticles(p);
            if (fx != null && featureStep(p, r, prevLoc, l)) continue;
            if (lethalFall > 0) checkFall(p, r, y, lethalFall);
            if (p.getFireTicks() > 0) p.setFireTicks(0);
        }
    }

    /** Spectators stay inside the current map's play box (clamped back to its nearest point). */
    private void confine(Player p) {
        if (data == null || data.playBounds == null) return;
        Location l = p.getLocation();
        double x = lx(l.getX()), y = ly(l.getY()), z = lz(l.getZ());
        if (data.playBounds.contains(x, y, z)) return;
        TgMapData.Region b = data.playBounds;
        double cx = Math.max(b.minX() + 0.5, Math.min(b.maxX() + 0.5, x));
        double cy = Math.max(b.minY() + 0.5, Math.min(b.maxY() + 0.5, y));
        double cz = Math.max(b.minZ() + 0.5, Math.min(b.maxZ() + 0.5, z));
        p.teleport(plugin.placer().loc(world, cur.slot, cx, cy, cz).setDirection(l.getDirection()));
    }

    /** May a spectator teleport (spectate menu) to {@code to}? Only inside the current map's play box. */
    boolean spectatorMayGo(Location to) {
        if (to == null || !inWorld(to.getWorld())) return false;
        if (data == null || data.playBounds == null || cur == null
                || (phase != Phase.PRE && phase != Phase.RUNNING && phase != Phase.INTERMISSION)) return true;
        return data.playBounds.contains(lx(to.getX()), ly(to.getY()), lz(to.getZ()));
    }

    boolean isWatcher(Player p) { return watchers.contains(p.getUniqueId()); }

    /**
     * Core hook: a player joined mid-game. A participant who had not finished this round races again from the map
     * start (fresh kit) while the round is in its pre-round or running phase; everyone else becomes a spectator at
     * the current map's overview point, confined to its play box. Between rounds (map still loading) the core default
     * is used; participants are placed automatically when the next round starts.
     */
    /** owner 2026-12-15: a racer's own coins (the game's points times the game's coin multiplier; no team boost). */
    private int coins(int pts) {
        return (int) Math.round(pts * (ctx == null ? 1.0 : ctx.coinMultiplier()));
    }

    /**
     * owner 2026-12-15: an admin moved a player to another team mid-game. The race only keeps a racer's side (team
     * finish bonus, colours), so it moves him at once; coins he already earned stay with his old team.
     */
    @Override
    public boolean onTeamChange(Player p, String oldSideKey, String newSideKey, McmGameContext c) {
        if (!running) return false;
        if (newSideKey != null && ctx != null) sideStart.putIfAbsent(newSideKey, ctx.sidePoints(newSideKey));
        Racer r = racers.get(p.getUniqueId());
        if (r == null) return true;
        if (r.side != null) { List<UUID> old = sideMembers.get(r.side); if (old != null) old.remove(p.getUniqueId()); }
        r.side = newSideKey;
        if (newSideKey != null) {
            List<UUID> ids = sideMembers.computeIfAbsent(newSideKey, k -> new ArrayList<>());
            if (!ids.contains(p.getUniqueId())) ids.add(p.getUniqueId());
        }
        plugin.getLogger().info("Race team change: " + p.getName() + " " + oldSideKey + " -> " + newSideKey);
        // owner 2026-12-15: his old team may now be complete without him (whole-team bonus); sidebar shows the new team
        if (phase == Phase.RUNNING) { try { checkTeamBonus(); } catch (Throwable t) { plugin.getLogger().warning("Race team bonus after move: " + t); } }
        try { ctx.setSidebarLines(sidebar()); } catch (Throwable ignored) { }
        return true;
    }

    @Override
    public boolean onLateJoin(Player p, McmGameContext c) {
        if (!running || world == null) return false;
        // owner 2026-12-15: the next round's map still loading (LOADING, also round 1) used to return false, which
        // dropped a team member from the game for good; he is registered now and beginPre() places him.
        if (phase != Phase.LOADING && phase != Phase.PRE && phase != Phase.RUNNING && phase != Phase.INTERMISSION) return false;
        Racer r = racers.get(p.getUniqueId());
        boolean fresh = false;
        // owner 2026-12-15: a racer whose team was changed while he was offline gets his current team back here
        if (r != null) {
            String side = McmFx.sideKeyOf(c, p);
            if (side != null && !side.equals(r.side)) onTeamChange(p, r.side, side, c);
        }
        // owner 2026-12-15: after the last round there is nothing left to race: the core makes him a spectator who
        // sits out (that does not cancel his team's short-team boost)
        if (r == null && phase == Phase.INTERMISSION && round >= plan.size()) return false;
        if (r == null && c.participants().contains(p)) {
            // owner 2026-12-15: a team member who was not here when the game started (late joiner, substitute put on a
            // team) becomes a new racer: this round if it has not ended, otherwise from the next round on. This only
            // made him a watcher before, so he spectated the rest of the game.
            fresh = true;
            r = new Racer(p.getUniqueId(), p.getName(), s.rounds);
            r.side = McmFx.sideKeyOf(c, p);
            racers.put(p.getUniqueId(), r);
            if (r.side != null) {
                List<UUID> ids = sideMembers.computeIfAbsent(r.side, k -> new ArrayList<>());
                if (!ids.contains(p.getUniqueId())) ids.add(p.getUniqueId());
                sideStart.putIfAbsent(r.side, ctx.sidePoints(r.side));
            }
            watchers.remove(p.getUniqueId());
            if (phase == Phase.RUNNING) {
                // the round already started: same per-racer start state go() gives everyone
                markStage(r);
                if (fx != null && fx.features().course != null) r.lapStartMs = goMillis;
            }
            plugin.getLogger().info("Race late join: " + p.getName() + " joins the game as a new racer (" + r.side + ")");
        }
        if (r != null && !r.finished && data != null && cur != null && (phase == Phase.PRE || phase == Phase.RUNNING)) {
            placeAtStart(p, r, rnd.nextInt(Math.max(1, data.startSpawns.size())), true);
            p.sendMessage(fresh ? "§aYou're in! §7You race from the start of §e" + cur.map.displayName() + "§7."
                    : "§aWelcome back! §7You rejoin the race from the start of §e" + cur.map.displayName() + "§7.");
            plugin.getLogger().info("Race late join: " + p.getName() + " races on " + cur.map.id());
            ctx.setSidebarLines(sidebar());
            return true;
        }
        if (phase == Phase.LOADING || data == null || cur == null) {
            // owner 2026-12-15: the next map is still loading: wait as a spectator, beginPre() places him at its start
            if (r == null) return false;
            p.getInventory().clear();
            p.getInventory().setArmorContents(null);
            p.setGameMode(GameMode.SPECTATOR);
            if (!p.getWorld().equals(world)) p.teleport(world.getSpawnLocation());
            p.sendMessage("§aYou're in! §7You race from round §e" + Math.max(1, round) + "§7 (starting in a moment).");
            plugin.getLogger().info("Race late join: " + p.getName() + " waits for round " + round + " (map loading)");
            return true;
        }
        if (r == null) watchers.add(p.getUniqueId());
        p.getInventory().clear();
        p.getInventory().setArmorContents(null);
        p.setGameMode(GameMode.SPECTATOR);
        TgMapData.Spawn sp = !data.overviewPoints.isEmpty() ? data.overviewPoints.get(0) : data.startSpawns.get(0);
        p.teleport(plugin.placer().loc(world, cur.slot, sp));
        // owner 2026-12-15: a racer waiting for the next round is told so (not "you already finished")
        if (r == null || round >= plan.size()) p.sendMessage("§7You are spectating §e" + cur.map.displayName() + "§7.");
        else if (r.finished) p.sendMessage("§7You are spectating §e" + cur.map.displayName() + "§7 (you already finished this round).");
        else p.sendMessage("§aYou're in! §7You race from round §e" + Math.min(s.rounds, round + 1) + "§7.");
        plugin.getLogger().info("Race late join: " + p.getName() + " spectates " + cur.map.id() + (r == null ? " (not a participant)" : r.finished ? " (finished)" : " (races from the next round)"));
        return true;
    }

    private void onSecond() {
        if (!running) return;
        List<Player> on = participants();
        switch (phase) {
            case PRE -> {
                preLeft--;
                ctx.setTimer(Math.max(0, preLeft), s.preRoundSeconds, round <= 1 ? McmGameContext.GAME_STARTING_IN : McmGameContext.ROUND_STARTS_IN);
                if (preLeft == 3 && countdownTask == null) {
                    countdownTask = McmFx.countdown(plugin, on, 3, "§7Chaos begins in...", () -> { countdownTask = null; go(); });
                }
                if (preLeft <= -2 && phase == Phase.PRE && countdownTask == null) go(); // safety
                checkChickens();
            }
            case RUNNING -> {
                timeLeft--;
                if (s.timeSkip && !timeSkipped && timeLeft > s.timeSkipSeconds && on.size() >= 2) {
                    int fin = 0;
                    for (Player p : on) if (isFinished(p)) fin++;
                    if (fin >= Math.ceil(on.size() * s.timeSkipFraction)) {
                        timeSkipped = true;
                        timeLeft = s.timeSkipSeconds;
                        ctx.broadcast("§6⏩ Time skip! §7" + Math.round(s.timeSkipFraction * 100) + "% have finished - §e" + s.timeSkipSeconds + " s left!");
                        McmFx.sound(on, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 0.5f);
                    }
                }
                if (s.timeSkip && on.size() >= 2 && timeLeft > 0) {
                    int fin2 = 0;
                    for (Player p : on) if (isFinished(p)) fin2++;
                    if (s.timeSkipSeconds2 > 0 && timeLeft > s.timeSkipSeconds2 && fin2 >= Math.ceil(on.size() * s.timeSkipFraction2)) {
                        timeSkipped = true;
                        timeLeft = s.timeSkipSeconds2;
                        ctx.broadcast("§6⏩ Time skip! §7" + Math.round(s.timeSkipFraction2 * 100) + "% have finished - §e" + s.timeSkipSeconds2 + " s left!");
                    }
                    if (s.afterFirstSeconds > 0 && !finishOrder.isEmpty()) {
                        sinceFirst++;
                        int cap = Math.max(0, s.afterFirstSeconds - sinceFirst);
                        if (timeLeft > cap) {
                            if (!timeSkipped) ctx.broadcast("§6⏩ Time skip! §7The round ends §e" + cap + " s§7 after the first finisher!");
                            timeSkipped = true;
                            timeLeft = cap;
                        }
                    }
                }
                ctx.setTimer(Math.max(0, timeLeft), roundSecs(), McmGameContext.TIME_LEFT);
                if (timeLeft <= 5 && timeLeft > 0) McmFx.sound(on, Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.5f);
                karmaSecond(on);
                checkChickens();
                leashChickens();
                if (timeLeft <= 0) { endRound("Time's up!"); return; }
            }
            default -> { }
        }
        ctx.setSidebarLines(sidebar());
        if (!(phase == Phase.RUNNING && s.hudPosition)) actionBars(on);   // while racing with hud.position the tick loop refreshes it
    }

    private void karmaSecond(List<Player> on) {
        if (!s.kEnabled) return;
        for (Player p : on) {
            Racer r = racers.get(p.getUniqueId());
            if (r == null) continue;
            if (r.lockUntil > 0 && r.lockUntil <= tick) {
                r.lockUntil = 0;
                r.karma = Math.min(r.karma, (s.kMoreFrom + s.kGlowFrom) / 2.0);
                temp(r, "§aYou can punch again.");
            }
            r.karma = Math.max(0, r.karma - s.kDecay);
            r.protection = Math.max(0, r.protection - s.protDecay * s.protPerHit);
            boolean glow = !r.finished && (r.karma >= s.kGlowFrom || r.lockUntil > tick);
            if (glow != r.glowing) { r.glowing = glow; p.setGlowing(glow); }
            if (glow && s.kSlowness) p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, 0, false, false, true));
        }
    }

    private void leashChickens() {
        if (data.pen == null) return;
        for (int ci = 0; ci < chickens.size(); ci++) {
            Chicken c = chickens.get(ci);
            if (!c.isValid()) continue;
            Location l = c.getLocation();
            if (!data.pen.contains(lx(l.getX()), ly(l.getY()), lz(l.getZ()))) {
                TgMapData.Spawn sp = data.chickenSpawns.get(ci % data.chickenSpawns.size());   // back to its own spot in the row
                c.teleport(plugin.placer().loc(world, cur.slot, sp));
                c.setVelocity(new Vector());
            }
        }
        for (Chicken c : decoys) {
            if (!c.isValid()) continue;
            Location home = decoyHome.get(c.getUniqueId());
            if (home != null && (c.getLocation().distanceSquared(home) > (double) s.decoyRadius * s.decoyRadius || c.getLocation().getY() < home.getY() - 3)) {
                c.teleport(home);
                c.setVelocity(new Vector());
            }
        }
    }

    private void actionBars(List<Player> on) {
        Map<UUID, String> pos = positionTexts(on);   // owner 2026-12-07: "3rd • +4.2s" in front of the race line
        for (Player p : on) {
            Racer r = racers.get(p.getUniqueId());
            if (r == null) continue;
            String msg;
            String ps = pos.get(r.id);
            if (r.tempMsg != null && r.tempUntil > tick) msg = r.tempMsg;   // crash / landed / checkpoint / hit notices win
            else if (phase == Phase.RUNNING && r.finished && ps != null) msg = "§aFinished " + ps + " §8| §7Rounds: " + placesText(r);
            else if (phase == Phase.RUNNING && ps != null && fx != null && fx.features().course != null) {
                MapFeatures mf = fx.features();
                int n = mf.lastOrder(), cp = Math.max(0, r.checkpoint);
                msg = ps + " §8| §e§lLAP " + r.lap + "/" + mf.laps + " §8| §f" + (cp >= n ? "§alap line next" : "checkpoint " + cp + "/" + n)
                        + (r.branch != null ? " §8| §e" + r.branch : "") + " §8| §7Rounds: " + placesText(r);
            }
            else if (phase == Phase.RUNNING && ps != null) msg = ps + " §8| " + (s.kEnabled ? "§7Karma: " + karmaText(r) + " §8| " : "")
                    + (fx != null && !fx.features().gates.isEmpty() && s.bonusEnabled ? "§6Line bonus §f" + coins(bonusTotal(r)) + "§7/" + coins(s.bonusCap) + " §8| " : "")
                    + "§7Rounds: " + placesText(r);
            else if (phase == Phase.LOADING) {
                Paster.Job j = job;
                msg = "§7Preparing the next map" + (cur == null ? "" : " §e" + cur.map.displayName()) + "§7... §f"
                        + (j == null ? "0" : String.valueOf(Math.round(j.progress() * 100))) + "%";
            }
            else if (phase == Phase.PRE) msg = "§7Map: §f" + cur.map.displayName();   // countdown lives on the top bar only
            else if (phase == Phase.RUNNING && r.finished) msg = "§aFinished " + ordinal(r.places[round - 1]) + " §8| §7Rounds: " + placesText(r);
            else if (phase == Phase.RUNNING && fx != null && fx.features().course != null) {
                MapFeatures mf = fx.features();
                int n = mf.lastOrder(), cp = Math.max(0, r.checkpoint);
                msg = "§e§lLAP " + r.lap + "/" + mf.laps + " §8| §f" + (cp >= n ? "§alap line next" : "checkpoint " + cp + "/" + n)
                        + (r.branch != null ? " §8| §e" + r.branch : "") + " §8| §7Rounds: " + placesText(r);
            }
            else if (phase == Phase.RUNNING) msg = (s.kEnabled ? "§7Karma: " + karmaText(r) + " §8| " : "")
                    + (fx != null && !fx.features().gates.isEmpty() && s.bonusEnabled ? "§6Line bonus §f" + coins(bonusTotal(r)) + "§7/" + coins(s.bonusCap) + " §8| " : "")
                    + "§7Rounds: " + placesText(r);
            else msg = "§7Rounds: " + placesText(r) + " §8| §7Coins: §6" + coins(r.points);
            McmFx.actionBar(p, msg);
        }
    }

    private List<String> sidebar() {
        List<String> l = new ArrayList<>();
        l.add("§7Round §f" + Math.max(1, round) + "§7/§f" + s.rounds);
        l.add("§7Map: §b" + (cur == null ? "-" : cur.map.displayName()));
        int n = participants().size();
        l.add("§7Players Finished: §a" + finishOrder.size() + "§7/§f" + n);
        switch (phase) {
            case LOADING -> l.add("§7Building map...");
            case PRE -> { }
            case RUNNING -> { if (timeSkipped) l.add("§6Time skip!"); }
            case INTERMISSION -> l.add(round < plan.size() ? "§7Next map soon..." : "§7Final results soon...");
            default -> l.add("§7Results");
        }
        return l;
    }

    private String placesText(Racer r) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(round, r.places.length); i++) {
            if (sb.length() > 0) sb.append(' ');
            int pl = r.places[i];
            boolean live = i == round - 1 && (phase == Phase.PRE || phase == Phase.RUNNING || phase == Phase.LOADING) && pl == 0;
            sb.append(live ? "§8…" : pl == 0 ? "§8-" : (pl <= 3 ? "§6" : "§f") + ordinal(pl));
        }
        return sb.length() == 0 ? "§8-" : sb.toString();
    }

    static String ordinal(int n) {
        int m100 = n % 100, m10 = n % 10;
        String suf = (m100 >= 11 && m100 <= 13) ? "th" : m10 == 1 ? "st" : m10 == 2 ? "nd" : m10 == 3 ? "rd" : "th";
        return n + suf;
    }

    static String time(long ms) {
        long s = ms / 1000, t = (ms % 1000) / 100;
        return (s / 60) + ":" + String.format("%02d", s % 60) + "." + t;
    }

    static String clock(int sec) { return (sec / 60) + ":" + String.format("%02d", sec % 60); }

    // ===================================================================== admin testing hooks (core 3.2.x; no @Override on purpose)

    /** McmApi.isFastTest() via reflection (false on an older core). */
    static boolean fastTest() {
        try {
            Object o = Class.forName("com.mcm.api.McmApi").getMethod("isFastTest").invoke(null);
            return o instanceof Boolean b && b;
        } catch (Throwable t) {
            return false;
        }
    }

    /** /mcm skipwait: end the pre-round, intermission or results wait now. */
    public boolean skipWait() {
        if (!running) return false;
        switch (phase) {
            case PRE -> {
                if (countdownTask != null) { countdownTask.cancel(); countdownTask = null; }
                go();
                return true;
            }
            case INTERMISSION -> {
                for (BukkitTask t : delayed) t.cancel();
                delayed.clear();
                if (round < plan.size()) prepareRound(round + 1); else finalResults();
                return true;
            }
            case RESULTS -> {
                if (revealTask != null) { revealTask.cancel(); revealTask = null; }
                for (BukkitTask t : delayed) t.cancel();
                delayed.clear();
                endGame();
                return true;
            }
            default -> { return false; }
        }
    }

    /** /mcm skip: end the current round now, take back its points, go to the next map (or finish normally). */
    public boolean skipRound() {
        if (!running || phase == Phase.RESULTS || phase == Phase.IDLE) return false;
        if (countdownTask != null) { countdownTask.cancel(); countdownTask = null; }
        for (BukkitTask t : delayed) t.cancel();
        delayed.clear();
        if (job != null) { plugin.paster().cancel(job); job = null; }   // a pre-built next map is kept
        if (phase != Phase.INTERMISSION) {
            for (Map.Entry<UUID, Integer> e : roundPts.entrySet()) {
                Racer r = racers.get(e.getKey());
                if (e.getValue() != 0) ctx.addPoints(e.getKey(), -e.getValue(), "Race round skipped");
                if (r != null) r.points -= e.getValue();
            }
            for (Map.Entry<UUID, Integer> e : sideShare.entrySet()) {
                Racer r = racers.get(e.getKey());
                if (r != null) r.points -= e.getValue();
            }
            for (Map.Entry<String, Integer> e : roundSidePts.entrySet())
                ctx.addSidePoints(e.getKey(), -e.getValue(), "Race round skipped");
            for (Racer r : racers.values()) if (round >= 1 && round <= r.places.length) r.places[round - 1] = 0;
            roundPts.clear(); roundSidePts.clear(); sideShare.clear();
            finishOrder.clear();
        roundTimes.clear();
            ctx.broadcast("§c§lRound " + round + " skipped by an admin §7(no coins).");
            for (Player p : participants()) {
                Racer r = racers.get(p.getUniqueId());
                if (p.isInsideVehicle()) p.leaveVehicle();
                p.getInventory().clear();
                p.getInventory().setArmorContents(null);
                p.setGlowing(false);
                p.removePotionEffect(PotionEffectType.SLOWNESS);
                if (r != null) r.glowing = false;
                if (p.getWorld().equals(world)) p.setGameMode(GameMode.SPECTATOR);
            }
            cleanupRound();
        }
        phase = Phase.INTERMISSION;
        if (round < plan.size()) delay(1, () -> prepareRound(round + 1)); else delay(1, this::finalResults);
        return true;
    }

    /** /mcm map: ids of the playable maps. */
    public List<String> maps() {
        List<String> out = new ArrayList<>();
        for (MapRegistry.Entry e : plugin.registry().playable()) out.add(e.map.id());
        return out;
    }

    /** /mcm map &lt;id&gt;: the next round (or the first round of the next game) uses this map. */
    public boolean forceNextMap(String id) {
        MapRegistry.Entry e = plugin.registry().byId(id);
        if (e == null || e.broken) return false;
        forceNext(e);
        return true;
    }


    // ===================================================================== listener helpers

    boolean inWorld(World w) { return running && w != null && w.equals(world); }

    /** Goal chicken or decoy (both protected). */
    boolean isGameChicken(Entity e) {
        return e instanceof Chicken && (e.getScoreboardTags().contains(CHICKEN_TAG) || e.getScoreboardTags().contains(DECOY_TAG));
    }

    boolean isDecoy(Entity e) { return e.getScoreboardTags().contains(DECOY_TAG); }

    /** /race info (no map): live goal chickens and punch log for the running round. */
    List<String> liveStatus() {
        List<String> out = new ArrayList<>();
        if (!running || cur == null || data == null) { out.add("§7No Race game running."); return out; }
        out.add("§6Live: §fround " + round + "/" + plan.size() + " §7on §e" + cur.map.id() + " §7(slot " + cur.slot + "), phase §f" + phase);
        int alive = 0, inPen = 0;
        for (Chicken c : chickens) {
            if (!c.isValid()) continue;
            alive++;
            Location l = c.getLocation();
            if (data.pen != null && data.pen.contains(lx(l.getX()), ly(l.getY()), lz(l.getZ()))) inPen++;
        }
        int dAlive = 0;
        for (Chicken c : decoys) if (c.isValid()) dAlive++;
        out.add("§7Goal chickens: §a" + alive + "§7/" + chickens.size() + " alive, " + inPen + " in pen §8| §7decoys: " + dAlive + "/" + decoys.size()
                + " §8| §7lethal fall: " + (cur.map.lethalFallHeight() > 0 ? cur.map.lethalFallHeight() + " blocks" : "off"));
        if (fx != null) out.addAll(fx.status());
        out.add("§7Chicken chunks held by ticket; re-spawned this round: §f" + chickenRespawns);
        for (int i = 0; i < chickens.size(); i++) out.add(chickenLine("goal", i, chickens.get(i), i < chickenAt.size() ? chickenAt.get(i) : null));
        for (int i = 0; i < decoys.size(); i++) out.add(chickenLine("decoy", i, decoys.get(i), i < decoyAt.size() ? decoyAt.get(i) : null));
        out.add("§7Chicken punches this round: §a" + punchAccepted + " accepted§7, §c" + punchRejected + " rejected§7; last: §f" + lastPunch);
        out.add("§7Finished: " + finishOrder.size() + "/" + participants().size());
        return out;
    }

    /** One /race info line per chicken: valid, ticking, its chunk loaded / load level / ticket held, where it is. */
    private String chickenLine(String kind, int i, Chicken c, Location home) {
        Location l = c.isValid() ? c.getLocation() : home;
        if (l == null) return "§8 - " + kind + " " + i + " §c(no location)";
        int cx = l.getBlockX() >> 4, cz = l.getBlockZ() >> 4;
        boolean loaded = world.isChunkLoaded(cx, cz);
        String level = loaded ? world.getChunkAt(cx, cz).getLoadLevel().name() : "UNLOADED";
        boolean inPen = data.pen != null && data.pen.contains(lx(l.getX()), ly(l.getY()), lz(l.getZ()));
        return String.format("§8 - %s %d: %s%s §7chunk %d,%d %s%s §8| §7local %.1f %.1f %.1f%s%s", kind, i,
                c.isValid() ? "§avalid" : "§cGONE", c.isValid() && !c.isTicking() ? " §e(not ticking)" : "",
                cx, cz, loaded ? "§aloaded §7" + level : "§cNOT loaded", plugin.paster().holds(cur.slot, cx, cz) ? " §7ticket" : " §cno ticket",
                lx(l.getX()), ly(l.getY()), lz(l.getZ()), kind.equals("goal") ? (inPen ? " §7in pen" : " §cOUTSIDE pen") : "",
                c.isValid() && !c.isInvulnerable() ? " §cNOT invulnerable" : "");
    }

    boolean isOwnBoat(Player p, Entity vehicle) {
        Racer r = racers.get(p.getUniqueId());
        return r != null && r.boat != null && r.boat.equals(vehicle);
    }

    Collection<Racer> racers() { return racers.values(); }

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

    /** owner 2026-12-15: the current round's exact finish times (player name -> ms since the round started), shown on the results page. */
    @SuppressWarnings("unchecked")
    private void recordFinish(String name, long ms) {
        if (resultRounds.isEmpty() || name == null) return;
        java.util.Map<String, Object> r = resultRounds.get(resultRounds.size() - 1);
        ((java.util.Map<String, Object>) r.computeIfAbsent("times", k -> new java.util.LinkedHashMap<String, Object>())).put(name, ms);
        publishResultDetail();
    }

    private void publishResultDetail() {
        try {
            java.util.Map<String, Object> d = new java.util.LinkedHashMap<>();
            d.put("rounds", new java.util.ArrayList<>(resultRounds));
            if (resultBadge != null) d.put("badge", resultBadge);
            com.mcm.api.McmApi.putResultDetail("race", d);
        } catch (NoSuchMethodError | NoClassDefFoundError | RuntimeException ignored) { }
    }
}
