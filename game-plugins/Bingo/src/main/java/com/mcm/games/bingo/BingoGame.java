package com.mcm.games.bingo;

import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CompassMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Bingo but Fast (shared card, tier points scaled by completion order, line bonuses) and, with {@code lockout = true},
 * Lockout Bingo (first side to obtain an item claims its square, tier points).
 *
 * <p>Flow: start → PREPARING (async chunk loads for the shared start and the structure sites, then structures placed
 * one per tick) → card generated from what this area really has → COUNTDOWN → PLAYING.
 */
public final class BingoGame implements McmGame, Listener {

    // ---------------------------------------------------------------- fixed tuning
    private static final int BINGO_SECONDS = 600;
    private static final int LOCKOUT_SECONDS = 720;
    private static final int COUNTDOWN_SECONDS = 5;

    private enum Phase { IDLE, PREPARING, COUNTDOWN, PLAYING }

    /** Keys ({@link BingoItem#key}) of the last two cards' squares: avoided on the next card when anything else fits. */
    private static final Deque<Set<String>> RECENT_CARDS = new ArrayDeque<>();

    private final BingoPlugin plugin;
    private final BingoWorld worldMgr;
    private final boolean lockout;
    private final CaveFinder finder;

    // ---------------------------------------------------------------- per-game state
    private McmGameContext ctx;
    private World world;
    /** This game's Nether (mcc_bingo_nether), null if it could not be created: portals then stay closed. */
    private World nether;
    private Settings cfg = new Settings();
    private Phase phase = Phase.IDLE;
    private BukkitTask task, placeTask;
    private MobBoost mobBoost;
    private boolean halfSecond;
    private int countdown;
    private int secondsLeft;
    private int totalSeconds;

    private AreaLayout layout;
    private Env env;
    private final List<AreaLayout.Site> placed = new ArrayList<>();
    private List<BingoItem> card = List.of();
    /** Challenge ids on this card (ChallengeTracker only counts these). */
    private final Set<String> cardChallenges = new HashSet<>();
    private final ChallengeTracker challenges;
    /** Runtime half of the challenge requirements: mobs counted / spawned at their home, bells, shriekers (owner 2026-12-18). */
    private final Guarantee guarantee;
    private final Map<String, boolean[]> got = new HashMap<>();
    private final Map<String, Set<Integer>> linesDone = new HashMap<>();
    private final Map<String, Boolean> fullCard = new HashMap<>();
    private int[] completions = new int[25];
    private String[] claimedBy = new String[25];
    private final Map<UUID, String> sideOf = new HashMap<>();
    private final List<String> sideOrder = new ArrayList<>();
    private final Map<UUID, Long> tpCooldown = new HashMap<>();
    private final Map<UUID, Long> topCooldown = new HashMap<>();
    private final Map<UUID, Long> combatUntil = new HashMap<>();
    private final Map<UUID, Long> finderCooldown = new HashMap<>();
    private final Set<UUID> finderBusy = new HashSet<>();
    /** Centre of this game's area (Y not meaningful until the chunks are loaded) and the shared start point. */
    private Location areaCenter, startSpot;
    /** Spots within a few blocks of the start, handed out round-robin so players don't stack. */
    private final List<Location> startSpots = new ArrayList<>();
    private int spotIdx;
    /** Bumped by every start and cleanup so stale async chunk callbacks do nothing. */
    private int prepGen;
    private BukkitTask prepTimeout, ticketRelease;
    /** Chunks this game holds a plugin ticket for (only these are released; the next area's warm-up tickets stay). */
    private final Set<Long> myTickets = new HashSet<>();
    /** Chunks of this game's Nether area held loaded for the whole game (generated in the background after the start). */
    private final Set<Long> netherTickets = new HashSet<>();
    private SpectatorGuard guard;
    /** This game draws the one-shot test card (config test-card-next-game, id not used yet; owner 2026-12-18). */
    private boolean testPending;
    /** Structures a test card needs most (villages, outpost, monument, ancient city carry the most challenges): placed harder. */
    private static final Set<String> TEST_PRIORITY = Set.of("village", "pillager_outpost", "ocean_monument", "ancient_city");

    public BingoGame(BingoPlugin plugin, BingoWorld worldMgr, boolean lockout) {
        this.plugin = plugin;
        this.worldMgr = worldMgr;
        this.lockout = lockout;
        this.finder = new CaveFinder(plugin);
        this.challenges = new ChallengeTracker(this);
        this.cardMapKey = new NamespacedKey(plugin, lockout ? "lockout_card_map" : "bingo_card_map");
        this.cardHud = new CardHud(plugin);
        Bukkit.getPluginManager().registerEvents(challenges, plugin);
        this.guarantee = new Guarantee(plugin);
        Bukkit.getPluginManager().registerEvents(guarantee, plugin);
        this.teamGlow = new TeamGlow(plugin,
                () -> ctx == null ? List.<Player>of() : ctx.participants(),
                p -> sideOf.get(p.getUniqueId()),
                p -> (phase == Phase.COUNTDOWN || phase == Phase.PLAYING) && inGame(p.getWorld()));
    }

    /** Owner 2026-12-07: teammates glow for each other (per viewer, config team-glow). */
    private final TeamGlow teamGlow;
    /** The offhand card map (owner 2026-12-18, MCC's Bingo Card): one map per game mode, drawn per viewer by CardMap. */
    private org.bukkit.map.MapView cardMapView;
    private final NamespacedKey cardMapKey;
    /** owner 2026-12-18: the card in the bottom-right corner of every player's screen (pack HUD, CardHud). */
    private final CardHud cardHud;

    // ================================================================ McmGame

    @Override public String id() { return lockout ? "lockout" : "bingo"; }

    @Override public String displayName() { return lockout ? "Lockout Bingo" : "Bingo but Fast"; }

    @Override public Material icon() { return lockout ? Material.IRON_BARS : Material.KNOWLEDGE_BOOK; }

    @Override
    public String description() {
        return lockout
                ? "Survival race: the first side to get an item or do a challenge claims its square."
                : "Survival race: collect the items and do the challenges on the shared card; early finds and lines pay more.";
    }

    @Override public boolean useCoreScoreboard() { return true; }

    @Override
    public void start(McmGameContext ctx) {
        if (phase != Phase.IDLE) cleanup(false);
        this.ctx = ctx;
        resetState();
        cardHud.reset();
        cfg = plugin.loadSettings();
        testPending = !cfg.testCardId.isEmpty() && !plugin.testCardUsed(cfg.testCardId);
        if (testPending) plugin.getLogger().info("Bingo: this game draws the one-shot test card '" + cfg.testCardId + "'");
        if (guard == null) guard = new SpectatorGuard(plugin, this::spectatorZone);

        layout = worldMgr.nextArea();
        world = layout == null ? null : worldMgr.get();
        nether = world == null ? null : worldMgr.nether();
        if (world == null) {
            worldMgr.donePreparing();
            McmGameContext c = this.ctx;
            this.ctx = null;
            c.broadcast("§c[" + displayName() + "] Could not prepare the world, skipping.");
            c.finish("World generation failed");
            return;
        }

        totalSeconds = lockout ? LOCKOUT_SECONDS : BINGO_SECONDS;
        secondsLeft = totalSeconds;

        for (Map.Entry<String, List<Player>> e : ctx.sides().entrySet()) {
            if (e.getValue() == null || e.getValue().isEmpty()) continue;
            String key = e.getKey();
            sideOrder.add(key);
            for (Player p : e.getValue()) sideOf.put(p.getUniqueId(), key);
        }
        for (Player p : new ArrayList<>(ctx.participants())) {
            if (!sideOf.containsKey(p.getUniqueId())) {
                String key = "SOLO:" + p.getUniqueId();
                sideOrder.add(key);
                sideOf.put(p.getUniqueId(), key);
            }
        }
        for (String s : sideOrder) {
            got.put(s, new boolean[25]);
            linesDone.put(s, new HashSet<>());
            fullCard.put(s, false);
        }

        areaCenter = new Location(world, layout.cx + 0.5, 64, layout.cz + 0.5);
        phase = Phase.PREPARING;
        ctx.setTimer(totalSeconds, totalSeconds);
        ctx.setTimerLabel("PREPARING THE WORLD...", false);
        ctx.setSidebarLines(List.of("§7Preparing the world..."));
        ctx.broadcast("§6" + displayName() + " §7- preparing a fresh area of the world, one moment...");
        teamGlow.start();
        preloadArea(++prepGen);
    }

    // ================================================================ preparing

    /** Chunk keys around a block position. */
    static Set<Long> chunksAround(int x, int z, int r) { return AreaLayout.chunksAround(x, z, r); }

    /**
     * Loads (generating as needed) the chunks around the shared start and around every structure site,
     * asynchronously, with a plugin ticket each. Nothing here blocks the main thread; when the last chunk arrives
     * (or after 60 s) the structures are placed one per tick, then {@link #beginAfterPreload} runs.
     */
    private void preloadArea(int gen) {
        final World w = world;
        final long t0 = System.nanoTime();
        Set<Long> keys = BingoWorld.preloadKeys(layout);
        final int[] pending = {keys.size()};
        final boolean[] fired = {false};
        final Runnable fire = () -> {
            if (fired[0]) return;
            fired[0] = true;
            if (prepTimeout != null) { prepTimeout.cancel(); prepTimeout = null; }
            if (cfg.debugTiming) plugin.getLogger().info(String.format("[debug-timing] %s area preload: %d chunks in %.0f ms (%d unanswered)",
                    displayName(), keys.size(), (System.nanoTime() - t0) / 1e6, pending[0]));
            placeStructures(gen);
        };
        for (long k : keys) {
            final int cx = (int) (k >> 32), cz = (int) k;
            w.getChunkAtAsync(cx, cz, true).whenComplete((chunk, err) -> {
                // Paper completes chunk futures on the main thread.
                if (chunk != null && gen == prepGen && phase == Phase.PREPARING) { w.addPluginChunkTicket(cx, cz, plugin); myTickets.add(k); }
                if (--pending[0] <= 0) fire.run();
            });
        }
        if (keys.isEmpty()) fire.run();
        else if (!fired[0]) prepTimeout = Bukkit.getScheduler().runTaskLater(plugin, fire, 2400L);
    }

    /** A site waiting to be placed; {@code waits} counts ticks spent waiting for its chunks. */
    private record Job(AreaLayout.Site site, int waits, boolean wide) {
        Job(AreaLayout.Site site, int waits) { this(site, waits, false); }
    }

    /** Result of trying to place one site: where it ended up, or whether vanilla said a chunk of its footprint was not loaded. */
    private record Outcome(AreaLayout.Site placed, boolean unloaded) {}

    /** Largest chunk radius the placement will grow to when vanilla reports that part of a structure's footprint is unloaded. */
    private static final int MAX_SITE_RADIUS = 10;

    /**
     * Places the planned structures with the vanilla /place command, one per tick, only where all chunks are loaded.
     * The command needs every chunk of the structure's bounding box; the planned radius covers the usual size, and if vanilla
     * still says "unloaded" (big structures, e.g. a mansion, can reach 8 chunks) the radius grows by 2 and the site is retried.
     */
    private void placeStructures(int gen) {
        if (gen != prepGen || phase != Phase.PREPARING || world == null) return;
        Deque<Job> queue = new ArrayDeque<>();
        for (AreaLayout.Site s : layout.sites) queue.add(new Job(s, 0));
        placeTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (gen != prepGen || phase != Phase.PREPARING || world == null) {
                if (placeTask != null) { placeTask.cancel(); placeTask = null; }
                return;
            }
            Job job = queue.poll();
            if (job == null) {
                if (placeTask != null) { placeTask.cancel(); placeTask = null; }
                beginAfterPreload(gen);
                return;
            }
            AreaLayout.Site s = job.site();
            if (!allLoaded(s)) {
                if (job.waits() < 1200) queue.add(new Job(s, job.waits() + 1, job.wide()));   // still generating: look again in a moment
                else plugin.getLogger().warning("Bingo: skipped " + s.kind() + " (chunks not loaded in time)");
                return;
            }
            long t0 = System.nanoTime();
            Outcome o = job.wide() ? placeWide(s) : placeOne(s);
            if (o.placed() == null && o.unloaded() && !job.wide() && s.chunkRadius() + 2 <= MAX_SITE_RADIUS) {
                AreaLayout.Site bigger = new AreaLayout.Site(s.kind(), s.id(), s.x(), s.z(), s.chunkRadius() + 2);
                plugin.getLogger().info("Bingo: " + s.id() + " is bigger than " + s.chunkRadius() + " chunks, loading " + bigger.chunkRadius());
                loadMore(bigger);
                queue.add(new Job(bigger, 0));
                return;
            }
            if (o.placed() == null && !job.wide() && testPending && TEST_PRIORITY.contains(s.kind())) {
                // test card: the challenge structures get a second, wider search (up to 48 blocks away, more chunks loaded)
                AreaLayout.Site wider = new AreaLayout.Site(s.kind(), s.id(), s.x(), s.z(), s.chunkRadius() + WIDE_EXTRA_CHUNKS);
                plugin.getLogger().info("Bingo test card: " + s.id() + " refused at " + s.x() + "," + s.z() + ", searching wider");
                loadMore(wider);
                queue.add(new Job(wider, 0, true));
                return;
            }
            if (o.placed() != null) placed.add(o.placed());
            plugin.getLogger().info(String.format("Bingo: %s %s at %d,%d (%s, %.0f ms)", o.placed() != null ? "placed" : "could not place",
                    s.id(), o.placed() != null ? o.placed().x() : s.x(), o.placed() != null ? o.placed().z() : s.z(), s.kind(), (System.nanoTime() - t0) / 1e6));
        }, 1L, 1L);
    }

    /** Loads (and holds) the chunks of a site whose radius grew. */
    private void loadMore(AreaLayout.Site s) {
        final int gen = prepGen;
        final World w = world;
        for (long k : chunksAround(s.x(), s.z(), s.chunkRadius())) {
            final int cx = (int) (k >> 32), cz = (int) k;
            w.getChunkAtAsync(cx, cz, true).thenAccept(chunk -> {
                if (chunk != null && gen == prepGen && phase == Phase.PREPARING) { w.addPluginChunkTicket(cx, cz, plugin); myTickets.add(k); }
            });
        }
    }

    private boolean allLoaded(AreaLayout.Site s) {
        for (long k : chunksAround(s.x(), s.z(), s.chunkRadius())) if (!world.isChunkLoaded((int) (k >> 32), (int) k)) return false;
        return true;
    }

    /** Spots tried in turn (block offsets from the planned site): vanilla refuses some positions (e.g. a desert temple on a slope). */
    private static final int[][] NUDGES = {{0, 0}, {16, 0}, {-16, 0}, {0, 16}, {0, -16}, {32, 0}, {-32, 0}, {0, 32}, {0, -32}};

    /** Places the site, nudging it by whole chunks if vanilla refuses. */
    private Outcome placeOne(AreaLayout.Site s) {
        boolean unloaded = false;
        for (int[] n : NUDGES) {
            AreaLayout.Site t = n[0] == 0 && n[1] == 0 ? s : new AreaLayout.Site(s.kind(), s.id(), s.x() + n[0], s.z() + n[1], s.chunkRadius());
            if (!allLoaded(t)) continue;
            int r = placeAt(t);
            if (r == 1) return new Outcome(t, false);
            if (r == 2) unloaded = true;
        }
        return new Outcome(null, unloaded);
    }

    /** Extra chunks loaded around a test-card structure for its wide search (covers the largest wide nudge, 48 blocks). */
    private static final int WIDE_EXTRA_CHUNKS = 3;
    /** Wide search offsets (blocks): 32 and 48 blocks out in 8 directions, nearest first. */
    private static final int[][] WIDE_NUDGES;
    static {
        List<int[]> l = new ArrayList<>();
        for (int d : new int[]{32, 48})
            for (int[] dir : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) l.add(new int[]{dir[0] * d, dir[1] * d});
        WIDE_NUDGES = l.toArray(new int[0][]);
    }

    /** Test card: tries the wide offsets of a site whose chunk radius was grown by {@link #WIDE_EXTRA_CHUNKS}. */
    private Outcome placeWide(AreaLayout.Site s) {
        int r = Math.max(1, s.chunkRadius() - WIDE_EXTRA_CHUNKS);
        for (int[] n : WIDE_NUDGES) {
            AreaLayout.Site t = new AreaLayout.Site(s.kind(), s.id(), s.x() + n[0], s.z() + n[1], r);
            if (!allLoaded(t)) continue;
            if (placeAt(t) == 1) return new Outcome(t, false);
        }
        return new Outcome(null, false);
    }

    /** 1 = placed, 0 = refused, 2 = part of the structure's footprint is not loaded. */
    private int placeAt(AreaLayout.Site s) {
        String cmd = "execute in " + world.getKey().asString() + " run place structure " + s.id() + " " + s.x() + " 64 " + s.z();
        List<String> keys = new ArrayList<>();
        try {
            CommandSender snd = Bukkit.createCommandSender(c -> collectKeys(c, keys));
            Bukkit.dispatchCommand(snd, cmd);
        } catch (Throwable t) {
            plugin.getLogger().warning("Bingo: /place failed: " + t);
            return 0;
        }
        boolean success = false, failure = false, unloaded = false;
        for (String k : keys) {
            if (k.startsWith("commands.place.structure.success")) success = true;
            else if (k.startsWith("argument.pos.unloaded")) { unloaded = true; failure = true; }
            else if (k.startsWith("commands.") || k.startsWith("argument") || k.contains("failed") || k.contains("invalid")) failure = true;
        }
        if (!success && !failure && keys.isEmpty()) {
            plugin.getLogger().warning("Bingo: /place gave no feedback for " + s.id() + "; assuming it worked.");
            return 1;
        }
        if (!success) plugin.getLogger().fine("Bingo: /place feedback for " + s.id() + " at " + s.x() + "," + s.z() + ": " + keys);
        return success ? 1 : unloaded ? 2 : 0;
    }

    private static void collectKeys(Component c, List<String> out) {
        if (c instanceof TranslatableComponent tc) {
            out.add(tc.key());
            for (Component a : tc.args()) collectKeys(a, out);
        }
        for (Component ch : c.children()) collectKeys(ch, out);
    }

    static long chunkKey(int cx, int cz) { return AreaLayout.chunkKey(cx, cz); }

    private void releaseTickets() {
        if (ticketRelease != null) { ticketRelease.cancel(); ticketRelease = null; }
        World w = Bukkit.getWorld(BingoWorld.NAME);
        if (w != null) {
            for (long k : myTickets) w.removePluginChunkTicket((int) (k >> 32), (int) k, plugin);
            if (layout != null) worldMgr.releaseWarm(layout.index);   // the warm-up tickets of this game's own area
        }
        myTickets.clear();
    }

    /**
     * Generates this game's Nether area (the overworld border / 8: about 7x7 chunks) in the background once the game has
     * started, and holds it loaded until the game ends, so the first trip through a portal does not wait for world generation.
     */
    private void preloadNether(int gen) {
        final World n = nether;
        if (n == null || layout == null || gen != prepGen || !running()) return;
        int ncx = Math.floorDiv(layout.cx, BingoWorld.NETHER_SCALE), ncz = Math.floorDiv(layout.cz, BingoWorld.NETHER_SCALE);
        int h = BingoWorld.BORDER / (2 * BingoWorld.NETHER_SCALE) + 1;
        final long t0 = System.nanoTime();
        final int[] left = {0};
        for (int cx = (ncx - h) >> 4; cx <= (ncx + h) >> 4; cx++) {
            for (int cz = (ncz - h) >> 4; cz <= (ncz + h) >> 4; cz++) {
                final int x = cx, z = cz;
                left[0]++;
                n.getChunkAtAsync(x, z, true).whenComplete((chunk, err) -> {
                    if (chunk != null && gen == prepGen && running() && n.equals(nether)) {
                        n.addPluginChunkTicket(x, z, plugin);
                        netherTickets.add(chunkKey(x, z));
                    }
                    if (--left[0] == 0) plugin.getLogger().info(String.format("Bingo: Nether area ready (%d chunks, %.0f ms)",
                            netherTickets.size(), (System.nanoTime() - t0) / 1e6));
                });
            }
        }
    }

    private void releaseNetherTickets() {
        World n = Bukkit.getWorld(BingoWorld.NETHER_NAME);
        if (n != null) for (long k : netherTickets) n.removePluginChunkTicket((int) (k >> 32), (int) k, plugin);
        netherTickets.clear();
    }

    /** True for this game's overworld and its Nether while it runs. */
    private boolean inGame(World w) { return w != null && world != null && (w.equals(world) || w.equals(nether)); }

    /** The shared start point (surface), for respawns, the card teleport and late joiners. */
    private Location start() {
        return startSpot != null ? startSpot.clone() : (areaCenter != null ? areaCenter.clone() : world.getSpawnLocation());
    }

    /** One of the spread-out spots around the start. */
    private Location nextStartSpot() {
        if (startSpots.isEmpty()) return start();
        Location l = startSpots.get(spotIdx++ % startSpots.size()).clone();
        l.setYaw(ThreadLocalRandom.current().nextFloat() * 360f);
        return l;
    }

    private void beginAfterPreload(int gen) {
        if (gen != prepGen || phase != Phase.PREPARING || ctx == null || world == null) return;
        worldMgr.donePreparing();
        McmGameContext ctx = this.ctx;
        long t0 = System.nanoTime();
        computeStart();

        Set<String> structures = new LinkedHashSet<>(Env.ALWAYS_STRUCTURES);
        for (AreaLayout.Site s : placed) structures.add(s.kind());
        int minSide = Integer.MAX_VALUE;
        Map<String, Integer> sizes = new HashMap<>();
        for (Player p : ctx.participants()) { String sd = sideOf.get(p.getUniqueId()); if (sd != null) sizes.merge(sd, 1, Integer::sum); }
        for (int n : sizes.values()) minSide = Math.min(minSide, n);
        if (sizes.isEmpty()) minSide = 0;
        Set<String> runtime = new TreeSet<>(guarantee.survey(world, layout, placed, BingoWorld.preloadKeys(layout), cfg, minSide, ctx.participants().size()));
        if (nether != null) runtime.add("a:nether");   // Nether squares only when this game's Nether exists
        env = new Env(layout.biomes, structures, layout.nearBiomes, runtime);
        Random rnd = ThreadLocalRandom.current();
        Set<String> recent = new HashSet<>();
        for (Set<String> prev : RECENT_CARDS) recent.addAll(prev);
        BingoItem.TestCard test = null;
        if (testPending) {
            test = BingoItem.testCard(env, cfg.testCardSize, rnd);
            card = test.card();
            plugin.markTestCardUsed(cfg.testCardId);   // one game only
            testPending = false;
        } else {
            card = BingoItem.generateCard(rnd, env, lockout ? cfg.lockoutMix : cfg.bingoMix,
                    new BingoItem.Rules(cfg.challenges, cfg.woodCap, cfg.rawCap, cfg.structureCap, cfg.quantityCap), recent);
        }
        Set<String> used = new HashSet<>(25);
        cardChallenges.clear();
        for (BingoItem it : card) {
            used.add(it.key());
            if (it.isChallenge()) cardChallenges.add(it.challenge);
        }
        challenges.reset();
        RECENT_CARDS.addLast(used);
        while (RECENT_CARDS.size() > 2) RECENT_CARDS.removeFirst();
        plugin.getLogger().info("Bingo card env " + env);
        logDraw();
        if (test != null) announceTestCard(test);
        guarantee.ensure(card, false);
        if (cfg.debugTiming) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < card.size(); i++) sb.append(i).append('=').append(card.get(i).key()).append("(T").append(card.get(i).tier).append(") ");
            plugin.getLogger().info("[debug-timing] card: " + sb);
        }

        world.setTime(cfg.startTime);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, cfg.daylightCycle);
        world.setGameRule(GameRule.DO_MOB_SPAWNING, cfg.mobSpawning);
        world.setSpawnFlags(cfg.mobSpawning, cfg.mobSpawning);
        MobBoost.apply(world, cfg);
        mobBoost = new MobBoost(cfg);
        for (Player p : new ArrayList<>(ctx.participants())) {
            preparePlayer(p);
            p.teleport(nextStartSpot());
            McmFx.title(p, Title.title(txt("§6§l" + displayName()),
                    txt(lockout ? "§fFirst to get a square claims it!" : "§fItems and challenges on your card!"),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(3000), Duration.ofMillis(500))));
        }

        ctx.broadcast("§6§l" + displayName() + "§r§7 - " + (lockout
                ? "Get items and do challenges before anyone else to claim their squares."
                : "Collect the items and do the challenges on the card; early finds and full lines pay more.")
                + " §7Click your card to see it. PvP is on (keep inventory). §f/top§7 takes you to the surface.");

        phase = Phase.COUNTDOWN;
        countdown = FastTest.secs(COUNTDOWN_SECONDS);
        halfSecond = false;
        ctx.setTimer(countdown, countdown, McmGameContext.GAME_STARTING_IN);
        updateSidebar();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, 10L);
        // Players hold their own chunks now; drop ours once everyone has arrived.
        ticketRelease = Bukkit.getScheduler().runTaskLater(plugin, () -> { ticketRelease = null; releaseTickets(); }, 200L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> preloadNether(gen), 100L);   // after everyone has arrived
        if (cfg.debugTiming) plugin.getLogger().info(String.format("[debug-timing] %s card + spawn + teleport tick: %.2f ms",
                displayName(), (System.nanoTime() - t0) / 1e6));
    }

    /** Finds a dry, solid start near the centre and up to 16 spread spots within 3 blocks of it. */
    private void computeStart() {
        startSpots.clear();
        spotIdx = 0;
        int bx = areaCenter.getBlockX(), bz = areaCenter.getBlockZ();
        Location s = null;
        Random r = ThreadLocalRandom.current();
        for (int attempt = 0; attempt < 60 && s == null; attempt++) {
            int spread = attempt == 0 ? 0 : Math.min(40, 2 + attempt);
            int x = bx + (attempt == 0 ? 0 : r.nextInt(-spread, spread + 1));
            int z = bz + (attempt == 0 ? 0 : r.nextInt(-spread, spread + 1));
            if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
            if (safeGround(x, z)) s = new Location(world, x + 0.5, world.getHighestBlockYAt(x, z) + 1, z + 0.5);
        }
        if (s == null) s = new Location(world, bx + 0.5, world.getHighestBlockYAt(bx, bz) + 1, bz + 0.5);
        startSpot = s;
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++) {
                int x = s.getBlockX() + dx, z = s.getBlockZ() + dz;
                if (!safeGround(x, z)) continue;
                int y = world.getHighestBlockYAt(x, z) + 1;
                if (Math.abs(y - s.getBlockY()) > 2) continue;
                startSpots.add(new Location(world, x + 0.5, y, z + 0.5));
            }
        Collections.shuffle(startSpots, r);
        if (startSpots.isEmpty()) startSpots.add(s.clone());
    }

    private boolean safeGround(int x, int z) {
        Block b = world.getHighestBlockAt(x, z);
        Material t = b.getType();
        return t.isSolid() && !t.name().endsWith("_LEAVES") && t != Material.MAGMA_BLOCK && t != Material.CACTUS
                && t != Material.POWDER_SNOW;
    }

    @Override
    public void stop() {
        if (phase == Phase.IDLE && ctx == null) return;
        cleanup(true);
    }

    /** Plugin disable: like stop, but without scheduling anything. */
    public void shutdown() {
        if (phase == Phase.IDLE && ctx == null) return;
        cleanup(false);
    }

    @Override
    public boolean onLateJoin(Player player, McmGameContext ctx) {
        if (phase == Phase.IDLE || world == null || ctx == null) return false;
        UUID id = player.getUniqueId();
        if (phase == Phase.PREPARING) {
            // owner 2026-12-15: the world is still preparing - this returned false, which dropped a team member from the
            // game for good. He gets his side now; the start loop kits and spreads everyone in ctx.participants().
            if (!ctx.participants().contains(player)) return false;
            if (!sideOf.containsKey(id)) {
                String key = com.mcm.api.McmFx.sideKeyOf(ctx, player);
                addSide(key);
                sideOf.put(id, key);
            }
            player.closeInventory();
            player.getInventory().clear();
            player.setGameMode(GameMode.SPECTATOR);
            player.sendMessage(txt("§aYou're in! §7You start with everyone once the world is ready."));
            plugin.getLogger().info("Bingo late join: " + player.getName() + " waits for the start (" + sideOf.get(id) + ")");
            return true;
        }
        if (sideOf.containsKey(id) && (phase == Phase.COUNTDOWN || phase == Phase.PLAYING) && ctx.participants().contains(player)) {
            // owner 2026-12-15: a player of this game who reconnects collects again (he only spectated the rest
            // before); moved to another team while offline -> his current team
            String key = com.mcm.api.McmFx.sideKeyOf(ctx, player);
            if (key != null && !key.equals(sideOf.get(id))) { addSide(key); sideOf.put(id, key); }
            String side = sideOf.get(id);
            if (!Boolean.TRUE.equals(fullCard.get(side))) {
                if (inGame(player.getWorld())) {   // reconnected in the overworld or the Nether: carries on there
                    player.setGameMode(GameMode.SURVIVAL);
                    applySpeed(player);
                } else {
                    preparePlayer(player);
                    player.teleport(nextStartSpot());
                }
                player.sendMessage(txt("§aWelcome back! §7You collect for your team again."));
                plugin.getLogger().info("Bingo rejoin: " + player.getName() + " collects again (" + side + ")");
                updateSidebar();
                return true;
            }
        }
        if (!sideOf.containsKey(id) && (phase == Phase.COUNTDOWN || phase == Phase.PLAYING)
                && ctx != null && ctx.participants().contains(player)) {
            // A team member who was not online when the game started: he collects for his team from now on, with the
            // same kit and spawn spread as everyone else (his side gets its card if the whole team was missing).
            String key = com.mcm.api.McmFx.sideKeyOf(ctx, player);
            addSide(key);
            if (fullCard.get(key)) {
                // owner 2026-12-15: his team already has the whole card - nothing to collect; he sits out as the core's
                // spectator (false), which does not cancel his team's short-team boost
                return false;
            }
            {
                sideOf.put(id, key);
                preparePlayer(player);
                player.teleport(nextStartSpot());
                player.sendMessage(txt("§aYou're in! §7You collect for your team from now on."));
                plugin.getLogger().info("Bingo late join: " + player.getName() + " joins " + key + " (" + phase + ")");
                updateSidebar();
                return true;
            }
        }
        SpectatorGuard.makeSpectator(player, overview());
        player.sendMessage(txt("§7You joined mid-game and are spectating " + displayName() + "."));
        return true;
    }

    /** owner 2026-12-15: a side (team) gets its card state the first time one of its players is in the game. */
    private void addSide(String key) {
        if (key == null) return;
        if (!sideOrder.contains(key)) sideOrder.add(key);
        got.putIfAbsent(key, new boolean[25]);
        linesDone.putIfAbsent(key, new HashSet<>());
        fullCard.putIfAbsent(key, false);
    }

    /**
     * owner 2026-12-15: an admin moved a player to another team mid-game. Bingo caches each player's side (sideOf:
     * which card he collects for, team glow, sidebar); it moves to the new team now, and from now on what he holds
     * counts for the new team. Squares his old team already has stay with it. If the new team has finished the whole
     * card he has nothing left to collect and watches, like his teammates.
     */
    @Override
    public boolean onTeamChange(Player player, String oldSideKey, String newSideKey, McmGameContext c) {
        if (phase == Phase.IDLE || ctx == null) return false;
        try {
            UUID id = player.getUniqueId();
            if (newSideKey != null && sideOf.containsKey(id)) {
                addSide(newSideKey);
                sideOf.put(id, newSideKey);
                if ((phase == Phase.COUNTDOWN || phase == Phase.PLAYING) && Boolean.TRUE.equals(fullCard.get(newSideKey))
                        && player.getGameMode() != GameMode.SPECTATOR) {
                    SpectatorGuard.makeSpectator(player, overview());
                    player.sendMessage(txt("§7Your new team completed the card - you are spectating until " + displayName() + " ends."));
                }
            }
            plugin.getLogger().info("Bingo team change: " + player.getName() + " " + oldSideKey + " -> " + newSideKey);
            Bukkit.getScheduler().runTask(plugin, () -> { if (ctx != null && phase != Phase.IDLE && phase != Phase.PREPARING) updateSidebar(); });
        } catch (Throwable t) { plugin.getLogger().warning("Bingo team change failed: " + t); }
        return true;
    }

    /** How far (blocks, horizontally) from the area centre spectators may fly. */
    private static final double WATCH_RADIUS = 320;

    /** Above the start, looking out over it. */
    private Location overview() {
        Location l = start().add(0, 15, 0);
        l.setPitch(35f);
        return l;
    }

    /**
     * The spectator box of the world {@code p} is in (this game's overworld or Nether); the other one is allowed too, so
     * spectators can follow players through a portal.
     */
    private SpectatorGuard.Zone spectatorZone(Player p) {
        if (!running() || areaCenter == null || !inGame(p.getWorld())) return null;
        boolean inNether = p.getWorld().equals(nether);
        SpectatorGuard.Zone over = overworldZone(null), under = netherZone(null);
        if (inNether) return under == null ? null : netherZone(over);
        return overworldZone(under);
    }

    private SpectatorGuard.Zone overworldZone(SpectatorGuard.Zone also) {
        double cx = areaCenter.getX(), cz = areaCenter.getZ();
        return new SpectatorGuard.Zone(world, new org.bukkit.util.BoundingBox(cx - WATCH_RADIUS, world.getMinHeight() - 16,
                cz - WATCH_RADIUS, cx + WATCH_RADIUS, world.getMaxHeight() + 64, cz + WATCH_RADIUS), overview(), also);
    }

    private SpectatorGuard.Zone netherZone(SpectatorGuard.Zone also) {
        if (nether == null) return null;
        double r = WATCH_RADIUS / BingoWorld.NETHER_SCALE + 16;
        double cx = Math.floorDiv(areaCenter.getBlockX(), BingoWorld.NETHER_SCALE) + 0.5, cz = Math.floorDiv(areaCenter.getBlockZ(), BingoWorld.NETHER_SCALE) + 0.5;
        Location home = new Location(nether, cx, 100, cz, 0f, 35f);
        return new SpectatorGuard.Zone(nether, new org.bukkit.util.BoundingBox(cx - r, nether.getMinHeight() - 16, cz - r,
                cx + r, nether.getMaxHeight() + 64, cz + r), home, also);
    }

    /** A side that completed the whole card has nothing left to collect: its members watch the rest (owner rule). */
    private void finishedSideSpectates(String side) {
        for (Player m : members(side)) {
            SpectatorGuard.makeSpectator(m, overview());
            m.sendMessage(txt("§7Your side completed the card - you are spectating until " + displayName() + " ends."));
        }
    }

    // ================================================================ lifecycle helpers

    private void resetState() {
        got.clear();
        linesDone.clear();
        fullCard.clear();
        completions = new int[25];
        claimedBy = new String[25];
        sideOf.clear();
        sideOrder.clear();
        tpCooldown.clear();
        topCooldown.clear();
        combatUntil.clear();
        finderCooldown.clear();
        finderBusy.clear();
        placed.clear();
        startSpots.clear();
        card = List.of();
        cardChallenges.clear();
        if (challenges != null) challenges.reset();
        areaCenter = null;
        startSpot = null;
        testPending = false;
        layout = null;
        env = null;
    }

    private void cleanup(boolean scheduleWorldCleanup) {
        prepGen++;
        if (prepTimeout != null) { prepTimeout.cancel(); prepTimeout = null; }
        if (placeTask != null) { placeTask.cancel(); placeTask = null; }
        releaseTickets();
        worldMgr.donePreparing();
        if (task != null) { task.cancel(); task = null; }
        teamGlow.stop();
        guarantee.clear();
        cardHud.hideAll();
        phase = Phase.IDLE;
        McmGameContext c = ctx;
        ctx = null;
        List<Player> players = new ArrayList<>();
        if (c != null) players.addAll(c.participants());
        if (world != null) for (Player p : world.getPlayers()) if (!players.contains(p)) players.add(p);
        if (nether != null) for (Player p : nether.getPlayers()) if (!players.contains(p)) players.add(p);
        for (Player p : players) resetPlayer(p);
        releaseNetherTickets();
        world = null;
        nether = null;
        if (scheduleWorldCleanup) worldMgr.scheduleCleanup(100L);
        resetState();
    }

    private void endGame(String reason) {
        if (phase == Phase.IDLE || ctx == null) return;
        McmGameContext c = ctx;
        if (task != null) { task.cancel(); task = null; }
        phase = Phase.IDLE;
        cardHud.hideAll();

        List<String> ranking = ranking();
        if (lockout) {
            int place = 0, prevCount = -1, idx = 0;
            for (String s : ranking) {
                int n = count(s);
                idx++;
                if (n != prevCount) { place = idx; prevCount = n; }
                if (n == 0 || place > cfg.lockoutPlacement.length) continue;
                awardSide(c, s, cfg.lockoutPlacement[place - 1], "Lockout " + ordinal(place) + " place");
            }
        }

        c.broadcast("§6§l" + displayName() + " results §7(" + reason + ")");
        int shown = 0;
        for (String s : ranking) {
            if (shown++ >= 5) break;
            c.broadcast("§e" + shown + ". " + c.sideLabel(s) + " §7- §f" + count(s) + " items§7, §e"
                    + linesDone.getOrDefault(s, Set.of()).size() + " lines");
            // owner 2026-12-12 (results site): which lines the team completed
            List<String> ln = new ArrayList<>();
            for (int li : new java.util.TreeSet<>(linesDone.getOrDefault(s, Set.of()))) ln.add(BingoItem.lineName(li));
            if (!ln.isEmpty()) c.broadcast("   §7" + String.join(", ", ln));
        }

        try {
            java.util.List<Object> rows = new ArrayList<>();
            for (String s : ranking) {
                String nm = s.startsWith("TEAM:") ? s.substring(5) : org.bukkit.ChatColor.stripColor(c.sideLabel(s));
                rows.add(new ArrayList<Object>(List.of(nm, count(s), linesDone.getOrDefault(s, Set.of()).size())));
            }
            java.util.Map<String, Object> sec = new java.util.LinkedHashMap<>();
            sec.put("title", "Card");
            sec.put("sub", "items collected and lines completed");
            sec.put("cols", new ArrayList<Object>(List.of("Team", "Items", "Lines")));
            sec.put("rows", rows);
            resultSections = new ArrayList<>(List.of(sec));
            java.util.Map<String, Object> ex = new java.util.LinkedHashMap<>();
            List<Object> board = new ArrayList<>();
            for (BingoItem it : card) board.add(it.name);
            ex.put("board", board);
            java.util.Map<String, Object> gotM = new java.util.LinkedHashMap<>();
            java.util.Map<String, Object> linesM = new java.util.LinkedHashMap<>();
            for (String s : ranking) {
                String nm = s.startsWith("TEAM:") ? s.substring(5) : org.bukkit.ChatColor.stripColor(c.sideLabel(s));
                List<Object> gi = new ArrayList<>();
                boolean[] g = got.get(s);
                if (g != null) for (int i = 0; i < g.length && i < card.size(); i++) if (g[i]) gi.add(card.get(i).name);
                gotM.put(nm, gi);
                List<Object> ln = new ArrayList<>();
                for (int li : new java.util.TreeSet<>(linesDone.getOrDefault(s, Set.of()))) ln.add(BingoItem.lineName(li));
                linesM.put(nm, ln);
            }
            ex.put("got", gotM);
            ex.put("lines", linesM);
            resultExtra = ex;
            publishResultDetail();
        } catch (RuntimeException ignored) { }
        for (Player p : new ArrayList<>(c.participants())) resetPlayer(p);
        guarantee.clear();
        releaseTickets();
        releaseNetherTickets();
        ctx = null;
        world = null;
        nether = null;
        resetState();
        worldMgr.scheduleCleanup(200L);
        c.finish(reason);
    }

    private void preparePlayer(Player p) {
        p.closeInventory();
        p.setGameMode(GameMode.SURVIVAL);
        p.getInventory().clear();
        p.setItemOnCursor(null);
        for (PotionEffect pe : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(pe.getType());
        AttributeInstance max = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        p.setHealth(max != null ? max.getValue() : 20.0);
        p.setFoodLevel(20);
        p.setSaturation(5f);
        p.setExhaustion(0f);
        p.setLevel(0);
        p.setExp(0f);
        p.setFireTicks(0);
        p.setFallDistance(0f);
        clearBingoRespawn(p);
        giveKit(p);
        applySpeed(p);
    }

    private void resetPlayer(Player p) {
        if (p == null || !p.isOnline()) return;
        if (p.getOpenInventory().getTopInventory().getHolder() instanceof CardMenu) p.closeInventory();
        p.getInventory().clear();
        p.setItemOnCursor(null);
        for (PotionEffect pe : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(pe.getType());
        p.setLevel(0);
        p.setExp(0f);
        p.setFireTicks(0);
        clearBingoRespawn(p);
    }

    /** A bed set in an earlier Bingo area must not pull the player out of this one. */
    private static void clearBingoRespawn(Player p) {
        try {
            Location r = p.getRespawnLocation();
            if (r != null && BingoWorld.isBingoWorld(r.getWorld())) p.setRespawnLocation(null);
        } catch (Throwable ignored) { }
    }

    /** Kit effects (MCC: "speed and saturation"): Speed I and Saturation (no food needed), re-applied every second (milk clears them). */
    private void applySpeed(Player p) {
        if (!p.hasPotionEffect(PotionEffectType.SPEED)) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, PotionEffect.INFINITE_DURATION, 0, false, false, true));
        }
        if (cfg.saturation && !p.hasPotionEffect(PotionEffectType.SATURATION)) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SATURATION, PotionEffect.INFINITE_DURATION, 0, false, false, false));
        }
    }

    /** MCC kit (since MCC AF): enchanted netherite tools. Elytra and rockets are left out (owner 2026-12-18). */
    private ItemStack tool(Material m) {
        ItemStack it = new ItemStack(m);
        it.addUnsafeEnchantment(Enchantment.EFFICIENCY, cfg.toolEfficiency);
        ItemMeta meta = it.getItemMeta();
        meta.setUnbreakable(true);
        it.setItemMeta(meta);
        return it;
    }

    private void giveKit(Player p) {
        p.getInventory().setItem(0, tool(Material.NETHERITE_PICKAXE));
        p.getInventory().setItem(1, tool(Material.NETHERITE_AXE));
        p.getInventory().setItem(2, tool(Material.NETHERITE_SHOVEL));
        if (cfg.beef > 0) p.getInventory().setItem(3, new ItemStack(Material.COOKED_BEEF, cfg.beef));
        p.getInventory().setItem(7, finderItem());
        p.getInventory().setItem(8, cardItem());
        p.getInventory().setItemInOffHand(cardMapItem());   // MCC: the card map in the off hand, readable at all times
    }

    // ================================================================ main loop

    // admin testing hooks (/mcm skipwait | skip; no @Override so the jar still loads on an older core)

    /** Ends the start countdown: GO on the next half-second tick. */
    public boolean skipWait() {
        if (ctx == null || phase != Phase.COUNTDOWN) return false;
        countdown = 0;
        halfSecond = true;   // the next tick runs the once-per-second part (the normal GO transition)
        return true;
    }

    /** A single round: nothing to skip to. */
    public boolean skipRound() { return false; }

    private void tick() {
        if (phase == Phase.IDLE || ctx == null) return;
        if (ctx.participants().isEmpty()) { endGame("No players left"); return; }

        if (phase == Phase.PLAYING) poll();
        if (phase == Phase.IDLE) return; // poll may have ended the game
        refreshHud();

        halfSecond = !halfSecond;
        if (halfSecond) return; // the rest runs once per second
        if (phase == Phase.PLAYING && mobBoost != null) mobBoost.second(world, ctx.participants());
        if (phase == Phase.PLAYING) guarantee.second(openChallenges());

        if (phase == Phase.COUNTDOWN) {
            if (countdown > 0) {
                McmFx.countdownTitle(ctx.participants(), "Starting in", countdown);   // shared MCC countdown style
                for (Player p : ctx.participants()) {
                    if (!McmFx.packSound(p, "mcc.countdown", 1f, 1f)) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f);
                }
                countdown--;
            } else {
                phase = Phase.PLAYING;
                resultRounds.clear(); resultSections = null; resultExtra = null;
                recordRound(null);
                for (Player p : ctx.participants()) {
                    p.clearTitle();   // MCC shows no GO! title (ANIMATIONS C5)
                    McmFx.actionBar(p, txt("§7Click your card to see it"));
                    if (!McmFx.packSound(p, "mcc.go", 1f, 1f)) p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
                }
            }
            if (phase == Phase.COUNTDOWN) ctx.setTimer(Math.max(0, countdown), FastTest.secs(COUNTDOWN_SECONDS), McmGameContext.GAME_STARTING_IN);
            else ctx.setTimer(totalSeconds, totalSeconds, McmGameContext.TIME_LEFT);
            updateSidebar();
            return;
        }

        // PLAYING, once per second
        secondsLeft--;
        ctx.setTimer(Math.max(0, secondsLeft), totalSeconds, McmGameContext.TIME_LEFT);
        if (world != null && !cfg.daylightCycle) world.setTime(cfg.startTime);
        for (Player p : new ArrayList<>(ctx.participants())) {
            if (!p.isDead() && playing(p)) applySpeed(p);
            String side = sideOf.get(p.getUniqueId());
            if (side == null || finderBusy.contains(p.getUniqueId())) continue;
            McmFx.actionBar(p, txt("§a" + count(side) + "§7/25 squares  §e" + linesDone.get(side).size()
                    + "§7 lines  §8|  §fClick your card"));
        }
        updateSidebar();
        if (secondsLeft == 60 || secondsLeft == 30 || secondsLeft == 10) {
            ctx.broadcast("§e" + secondsLeft + " seconds left in " + displayName() + "!");
        }
        if (secondsLeft <= 0) endGame("Time's up");
    }

    private void poll() {
        boolean changed = false;
        for (Player p : new ArrayList<>(ctx.participants())) {
            if (phase != Phase.PLAYING) return;
            if (!p.isOnline() || p.isDead() || world == null || !inGame(p.getWorld())) continue;   // the Nether counts too
            String side = sideOf.get(p.getUniqueId());
            if (side == null) continue;

            Map<Material, Integer> held = new EnumMap<>(Material.class);
            boolean hasCard = false, hasFinder = false, hasMap = false;
            for (ItemStack it : p.getInventory().getContents()) {
                if (it == null || it.getType().isAir() || isAdminTool(it)) continue;
                if (isCard(it)) { hasCard = true; continue; }
                if (isFinder(it)) { hasFinder = true; continue; }
                if (isCardMap(it)) { hasMap = true; continue; }
                held.merge(it.getType(), it.getAmount(), Integer::sum);
            }
            ItemStack cursor = p.getItemOnCursor();
            if (cursor != null && !cursor.getType().isAir() && !isAdminTool(cursor)) {
                if (isCard(cursor)) hasCard = true;
                else if (isFinder(cursor)) hasFinder = true;
                else if (isCardMap(cursor)) hasMap = true;
                else held.merge(cursor.getType(), cursor.getAmount(), Integer::sum);
            }
            if (playing(p)) {   // survival, or creative/adventure for testing (owner 2026-12-18); not spectators
                if (!hasCard) p.getInventory().addItem(cardItem());
                if (!hasFinder) p.getInventory().addItem(finderItem());
                if (!hasMap) {
                    ItemStack off = p.getInventory().getItemInOffHand();
                    if (off == null || off.getType().isAir()) p.getInventory().setItemInOffHand(cardMapItem());
                    else p.getInventory().addItem(cardMapItem());
                }
                if (!cardChallenges.isEmpty()) {
                    challenges.poll(p);   // state challenges (bedrock, hotbar flowers, armor, biomes, boat with a teammate)
                    if (ctx == null || phase != Phase.PLAYING) return;
                }
            }
            if (held.isEmpty()) continue;

            boolean[] mine = got.get(side);
            for (int i = 0; i < 25 && i < card.size() && phase == Phase.PLAYING; i++) {
                if (mine[i]) continue;
                if (lockout && claimedBy[i] != null) continue;
                if (!card.get(i).matches(held)) continue;
                if (lockout) claim(side, i, p); else complete(side, i, p);
                changed = true;
                if (ctx == null) return;
            }
        }
        if (changed && phase == Phase.PLAYING) {
            refreshMenus();
            updateSidebar();
            checkEnd();
        }
    }

    // ================================================================ challenge requirements: draw log, open squares, admin test card

    /** Console: which challenges are on the card, which could not be drawn here and why, which were eligible but not picked. */
    private void logDraw() {
        List<String> drawn = new ArrayList<>(), rejected = new ArrayList<>(), idle = new ArrayList<>();
        for (BingoItem c : BingoItem.CHALLENGES) {
            if (cardChallenges.contains(c.challenge)) { drawn.add(c.challenge + "(T" + c.tierIn(env) + ")"); continue; }
            if (c.off) { rejected.add(c.challenge + " [disabled]"); continue; }
            List<String> miss = env.missing(c);
            if (miss.isEmpty()) idle.add(c.challenge);
            else rejected.add(c.challenge + " [needs " + String.join("; ", miss) + "]");
        }
        plugin.getLogger().info("Bingo challenges drawn (" + drawn.size() + "): " + String.join(", ", drawn));
        plugin.getLogger().info("Bingo challenges rejected (" + rejected.size() + "): " + String.join(", ", rejected));
        plugin.getLogger().info("Bingo challenges eligible, not drawn (" + idle.size() + "): " + String.join(", ", idle));
    }

    /** Test card: ops (chat) and the console get the count and every challenge left out with what was missing. */
    private void announceTestCard(BingoItem.TestCard t) {
        List<String> lines = new ArrayList<>();
        lines.add("§d§lTEST CARD (one-off): §f" + t.challenges() + " challenges" + (t.challenges() < 25 ? " §7+ " + (25 - t.challenges()) + " easy items" : ""));
        if (t.leftOut().isEmpty()) lines.add("§7Nothing left out.");
        else {
            lines.add("§7Left out (" + t.leftOut().size() + "):");
            for (String l : t.leftOut()) lines.add("§8 - §7" + l);
        }
        for (String l : lines) plugin.getLogger().info(org.bukkit.ChatColor.stripColor(l));
        for (Player op : Bukkit.getOnlinePlayers()) if (op.isOp()) for (String l : lines) op.sendMessage(txt(l));
    }

    /** Challenge ids on the card that some side can still complete (Bingo) or nobody has claimed (Lockout). */
    private Set<String> openChallenges() {
        Set<String> out = new HashSet<>();
        for (int i = 0; i < card.size(); i++) {
            BingoItem it = card.get(i);
            if (!it.isChallenge()) continue;
            if (lockout) { if (claimedBy[i] == null) out.add(it.challenge); continue; }
            for (String side : sideOrder) {
                boolean[] g = got.get(side);
                if (g != null && !g[i] && !Boolean.TRUE.equals(fullCard.get(side))) { out.add(it.challenge); break; }
            }
        }
        return out;
    }

    /** True while this game has a card (countdown or playing). */
    boolean hasCard() { return (phase == Phase.COUNTDOWN || phase == Phase.PLAYING) && ctx != null && world != null && !card.isEmpty(); }

    /**
     * Admin (/bingo testcard): replaces the running card with exactly these challenges (even ones this area would not
     * draw; their mobs are spawned where a home exists) and easy items for the rest; every side starts the new card from zero.
     */
    boolean testCard(CommandSender sender, List<String> ids) {
        if (!hasCard()) { sender.sendMessage(txt("§cNo " + displayName() + " game with a card is running.")); return false; }
        List<BingoItem> chosen = new ArrayList<>();
        for (String id : ids) {
            BingoItem c = BingoItem.challenge(id);
            if (c == null) { sender.sendMessage(txt("§cUnknown challenge: " + id + " §7(/bingo challenges)")); return false; }
            if (!chosen.contains(c)) chosen.add(c);
        }
        if (chosen.isEmpty() || chosen.size() > 25) { sender.sendMessage(txt("§cGive 1 to 25 challenge ids.")); return false; }
        List<BingoItem> next = new ArrayList<>(25);
        Set<Material> icons = EnumSet.noneOf(Material.class);
        for (BingoItem c : chosen) { next.add(c.resolved(env)); icons.add(c.icon); }
        List<BingoItem> easy = new ArrayList<>();   // easiest items first (shuffled within a tier), single items only
        for (int t = 1; t <= 4; t++) {
            List<BingoItem> tier = new ArrayList<>();
            for (BingoItem it : BingoItem.POOL) if (it.tierIn(env) == t && it.amount == 1 && env.satisfies(it)) tier.add(it);
            Collections.shuffle(tier, ThreadLocalRandom.current());
            easy.addAll(tier);
        }
        for (BingoItem it : easy) {
            if (next.size() >= 25) break;
            if (icons.add(it.icon)) next.add(it.resolved(env));
        }
        if (next.size() < 25) { sender.sendMessage(txt("§cNot enough easy items to fill the card.")); return false; }
        card = next;
        cardChallenges.clear();
        for (BingoItem it : card) if (it.isChallenge()) cardChallenges.add(it.challenge);
        for (String side : sideOrder) {
            got.put(side, new boolean[25]);
            linesDone.put(side, new HashSet<>());
            fullCard.put(side, false);
        }
        completions = new int[25];
        claimedBy = new String[25];
        challenges.reset();
        guarantee.ensure(card, true);
        List<String> notHere = new ArrayList<>();
        for (BingoItem c : chosen) {
            List<String> miss = env.missing(c);
            if (!miss.isEmpty() || c.off) notHere.add(c.challenge + (c.off ? " [disabled]" : "") + (miss.isEmpty() ? "" : " [" + String.join("; ", miss) + "]"));
        }
        plugin.getLogger().info("Bingo test card by " + sender.getName() + ": " + chosen.stream().map(c -> c.challenge).toList()
                + (notHere.isEmpty() ? "" : "; not normally drawable here: " + notHere));
        sender.sendMessage(txt("§aTest card set: §f" + chosen.size() + "§a challenge(s) + " + (25 - chosen.size()) + " easy items. Open your card."));
        if (!notHere.isEmpty()) sender.sendMessage(txt("§eNot normally drawable in this area: §7" + String.join(", ", notHere)));
        refreshMenus();
        updateSidebar();
        return true;
    }

    /** Admin (/bingo challenges): every challenge id, its tier and requirements; with a game running, whether this area meets them. */
    void listChallenges(CommandSender sender) {
        boolean live = hasCard() && env != null;
        sender.sendMessage(txt("§6Bingo challenges §7(" + BingoItem.CHALLENGES.size() + ")" + (live ? " - in this area:" : "")));
        for (BingoItem c : BingoItem.CHALLENGES) {
            List<String> needs = new ArrayList<>();
            for (int i = 0; i < c.needs.size(); i++) needs.add(c.needName(i));
            String state = "";
            if (c.off) state = " §8[disabled]";
            else if (live) {
                List<String> miss = env.missing(c);
                state = cardChallenges.contains(c.challenge) ? " §a[on card]" : miss.isEmpty() ? " §2[ok]" : " §c[missing " + String.join("; ", miss) + "]";
            }
            StringBuilder mobs = new StringBuilder();
            if (live) for (String t : Guarantee.mobTags(c)) mobs.append(" §8").append(guarantee.describe(t));
            sender.sendMessage(txt(BingoItem.TIER_COLORS[c.baseTier] + c.challenge + " §7T" + c.baseTier + " " + c.name
                    + (needs.isEmpty() ? "" : " §8needs: " + String.join(", ", needs)) + state + mobs));
        }
    }

    // ================================================================ challenges (ChallengeTracker calls these)

    BingoPlugin plugin() { return plugin; }

    /** The side key of a player in this game, or null. */
    String sideKey(Player p) { return sideOf.get(p.getUniqueId()); }

    /** True if challenge {@code id} is on this card, the game is running and {@code p} is a surviving player of it in its world. */
    boolean challengeWanted(Player p, String id) {
        if (phase != Phase.PLAYING || ctx == null || world == null || !cardChallenges.contains(id)) return false;
        if (!sideOf.containsKey(p.getUniqueId()) || !p.isOnline() || !playing(p) || !inGame(p.getWorld())) return false;
        boolean[] mine = got.get(sideOf.get(p.getUniqueId()));
        for (int i = 0; i < card.size(); i++) {
            if (!id.equals(card.get(i).challenge)) continue;
            return mine != null && !mine[i] && !(lockout && claimedBy[i] != null);
        }
        return false;
    }

    /** {@code p} just did challenge {@code id}: completes (or, in Lockout, claims) its square for their side, once. */
    void challengeDone(Player p, String id) {
        if (!challengeWanted(p, id)) return;
        String side = sideOf.get(p.getUniqueId());
        for (int i = 0; i < card.size(); i++) {
            if (!id.equals(card.get(i).challenge)) continue;
            if (lockout) claim(side, i, p); else complete(side, i, p);
            break;
        }
        if (ctx == null || phase != Phase.PLAYING) return;
        refreshMenus();
        updateSidebar();
        checkEnd();
    }

    /** Bingo points for a square of {@code tier} completed {@code place}-th. */
    private int bingoPoints(int tier, int place) {
        int base = cfg.bingoTierPoints[BingoItem.clampTier(tier)];
        double[] pct = cfg.placementPercent;
        double p = pct.length == 0 ? 100 : pct[Math.min(place, pct.length) - 1];
        return Math.max(1, (int) Math.round(base * p / 100.0));
    }

    private int lockoutPoints(int tier) { return cfg.lockoutTierPoints[BingoItem.clampTier(tier)]; }

    private void complete(String side, int cell, Player finder) {
        boolean[] mine = got.get(side);
        mine[cell] = true;
        completions[cell]++;
        int place = completions[cell];
        BingoItem item = card.get(cell);
        int pts = bingoPoints(item.tier, place);
        double each = awardSide(ctx, side, pts, "Bingo: " + item.name);
        String verb = item.isChallenge() ? " completed §dchallenge§a " : " got ";
        for (Player m : members(side)) {
            m.sendMessage(txt("§a✔ " + (m.equals(finder) ? "You" : finder.getName()) + "§a" + verb + BingoItem.TIER_COLORS[item.tier]
                    + item.name + " §7(" + ordinal(place) + ", +" + pts + " team coins)"));
            m.playSound(m.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.4f);
            if (item.isChallenge()) McmFx.actionBar(m, txt("§d✔ Challenge: §f" + item.name));
        }
        if (place == 1) ctx.broadcast("§7" + ctx.sideLabel(side) + " §7was first to " + (item.isChallenge() ? "complete " : "get ")
                + BingoItem.TIER_COLORS[item.tier] + item.name + "§7!");
        checkLines(side);
        if (count(side) == 25 && !fullCard.get(side)) {
            fullCard.put(side, true);
            awardSide(ctx, side, cfg.bingoFullCard, "Bingo: full card");
            ctx.broadcast("§6§lFULL CARD! " + ctx.sideLabel(side) + " §6completed the entire card!");
            for (Player m : members(side)) {
                McmFx.title(m, Title.title(txt("§6§lFULL CARD!"), txt("§f+" + cfg.bingoFullCard + " team coins"),
                        Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(2500), Duration.ofMillis(500))));
                if (!McmFx.packSound(m, "mcc.victory.big_success", 1f, 1f)) m.playSound(m.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            }
            finishedSideSpectates(side);
        }
    }

    private void claim(String side, int cell, Player finder) {
        got.get(side)[cell] = true;
        claimedBy[cell] = side;
        BingoItem item = card.get(cell);
        int pts = lockoutPoints(item.tier);
        awardSide(ctx, side, pts, "Lockout: " + item.name);
        ctx.broadcast("§7" + ctx.sideLabel(side) + " §7claimed " + (item.isChallenge() ? "§dchallenge§7 " : "") + BingoItem.TIER_COLORS[item.tier] + item.name
                + " §7(" + finder.getName() + ", +" + pts + ")");
        for (Player p : ctx.participants()) {
            boolean mineSide = side.equals(sideOf.get(p.getUniqueId()));
            p.playSound(p.getLocation(), mineSide ? Sound.ENTITY_EXPERIENCE_ORB_PICKUP : Sound.BLOCK_NOTE_BLOCK_BASS,
                    1f, mineSide ? 1.4f : 0.8f);
        }
        checkLines(side);
    }

    private void checkLines(String side) {
        boolean[] mine = got.get(side);
        Set<Integer> done = linesDone.get(side);
        for (int li = 0; li < BingoItem.LINES.length; li++) {
            if (done.contains(li)) continue;
            boolean all = true;
            for (int c : BingoItem.LINES[li]) if (!mine[c]) { all = false; break; }
            if (!all) continue;
            done.add(li);
            int pts = lockout ? cfg.lockoutLine : (done.size() <= 4 ? cfg.bingoLineFirst4 : cfg.bingoLineLater);
            if (!lockout && done.size() > cfg.bingoLineMaxPaid) pts = 0;   // OURS: cap on paid lines per team (blowout limiter)
            double each = pts > 0 ? awardSide(ctx, side, pts, "Bingo line: " + BingoItem.lineName(li)) : 0;
            lineCelebration(side, li, done.size(), pts, each);
        }
    }

    /** Makes a completed line impossible to miss: title, sound and chat for the team, chat, action bar and a soft sound for everyone else. */
    private void lineCelebration(String side, int li, int lineNo, int pool, double each) {
        String name = BingoItem.lineName(li);
        String label = ctx.sideLabel(side);
        String count = lineNo + (lineNo == 1 ? " line" : " lines");
        for (Player m : members(side)) {
            McmFx.title(m, Title.title(txt("§6§l★ LINE! ★"), txt("§f" + name + " §7- §a+" + pool + " team coins"),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(2600), Duration.ofMillis(600))));
            m.sendMessage(txt("§6§l★ LINE! §e" + name + " §7complete - §a+" + pool + " team coins §7(each member's share is in the coins line; "
                    + count + " so far)"));
            m.playSound(m.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1.1f);
            m.playSound(m.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.8f, 1f);
            m.spawnParticle(Particle.TOTEM_OF_UNDYING, m.getLocation().add(0, 1.2, 0), 40, 0.5, 0.8, 0.5, 0.3);
        }
        for (Player o : ctx.participants()) {
            if (side.equals(sideOf.get(o.getUniqueId()))) continue;
            o.sendMessage(txt("§6§l★ LINE! " + label + " §6completed " + name + " §7(" + count + ")"));
            McmFx.actionBar(o, txt("§6★ " + label + " §6completed " + name));
            o.playSound(o.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.3f);
        }
    }

    private void checkEnd() {
        if (phase != Phase.PLAYING || ctx == null) return;
        if (lockout) {
            for (String s : claimedBy) if (s == null) return;
            endGame("Every square claimed");
            return;
        }
        Set<String> active = new HashSet<>();
        for (Player p : ctx.participants()) {
            String s = sideOf.get(p.getUniqueId());
            if (s != null) active.add(s);
        }
        if (active.isEmpty()) return;
        for (String s : active) if (!fullCard.getOrDefault(s, false)) return;
        endGame("Every side completed the card");
    }

    // ================================================================ scoring / HUD helpers

    /** MCC team pool ("1st team to complete: 50"): each online member gets the MCC per-member share. */
    private double awardSide(McmGameContext c, String side, int pts, String reason) {
        if (c == null || pts <= 0) return 0;
        List<Player> on = new ArrayList<>();
        for (Player p : new ArrayList<>(c.participants())) if (side.equals(sideOf.get(p.getUniqueId()))) on.add(p);
        double each = c.teamShare(pts, on.size());
        for (Player p : on) c.addCoins(p.getUniqueId(), each, reason);
        return each;
    }

    /** Coins as shown to players: whole numbers without a decimal point. */
    private static String coins(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v); }

    private List<Player> members(String side) {
        List<Player> out = new ArrayList<>();
        if (ctx == null) return out;
        for (Player p : ctx.participants()) if (side.equals(sideOf.get(p.getUniqueId()))) out.add(p);
        return out;
    }

    private int count(String side) {
        boolean[] g = got.get(side);
        if (g == null) return 0;
        int n = 0;
        for (boolean b : g) if (b) n++;
        return n;
    }

    private List<String> ranking() {
        List<String> r = new ArrayList<>(sideOrder);
        r.sort(Comparator.<String>comparingInt(this::count).reversed()
                .thenComparing(Comparator.<String>comparingInt(s -> linesDone.getOrDefault(s, Set.of()).size()).reversed()));
        return r;
    }

    private void updateSidebar() {
        if (ctx == null) return;
        List<String> lines = new ArrayList<>();
        if (lockout) {
            int open = 0;
            for (String s : claimedBy) if (s == null) open++;
            lines.add("§7Unclaimed: §f" + open + "§7/25");
        } else {
            lines.add("§7Items §8| §eLines");
        }
        Set<String> online = new HashSet<>();
        for (Player p : ctx.participants()) { String s = sideOf.get(p.getUniqueId()); if (s != null) online.add(s); }
        for (String s : ranking()) {
            if (lines.size() >= 6) break;
            if (!online.contains(s)) continue;
            String label = ctx.sideLabel(s);
            if (label.length() > 20) label = label.substring(0, 20);
            lines.add(label + " §f" + count(s) + " §8| §e" + linesDone.get(s).size());
        }
        ctx.setSidebarLines(lines);
        refreshHud();
    }

    private static String ordinal(int n) {
        int mod100 = n % 100;
        if (mod100 >= 11 && mod100 <= 13) return n + "th";
        return switch (n % 10) { case 1 -> n + "st"; case 2 -> n + "nd"; case 3 -> n + "rd"; default -> n + "th"; };
    }

    static Component txt(String legacy) {
        return LegacyComponentSerializer.legacySection().deserialize(legacy).decoration(TextDecoration.ITALIC, false);
    }

    // ================================================================ kit items

    private ItemStack cardItem() {
        ItemStack it = new ItemStack(Material.KNOWLEDGE_BOOK);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(txt("§6§lBingo Card §7(click)"));
        meta.lore(List.of(txt(lockout ? "§7Lockout: first side to get an item claims it." : "§7Collect the items on the card."),
                txt("§7Right-click in hand, or click it in your inventory,"),
                txt("§7to view the card and teleport.")));
        meta.getPersistentDataContainer().set(plugin.cardKey(), PersistentDataType.BYTE, (byte) 1);
        meta.setEnchantmentGlintOverride(true);
        it.setItemMeta(meta);
        return it;
    }

    private boolean isCard(ItemStack it) {
        if (it == null || it.getType() != Material.KNOWLEDGE_BOOK || !it.hasItemMeta()) return false;
        return it.getItemMeta().getPersistentDataContainer().has(plugin.cardKey(), PersistentDataType.BYTE);
    }

    private ItemStack finderItem() {
        ItemStack it = new ItemStack(Material.COMPASS);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(txt("§b§lCave Finder §7(right-click)"));
        meta.lore(List.of(txt("§7Points to the nearest entrance of a big cave"), txt("§7around you (distance, direction, depth)."),
                txt("§8Does not count as a Compass for the card.")));
        meta.getPersistentDataContainer().set(plugin.toolKey(), PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(meta);
        return it;
    }

    private boolean isFinder(ItemStack it) {
        if (it == null || it.getType() != Material.COMPASS || !it.hasItemMeta()) return false;
        return it.getItemMeta().getPersistentDataContainer().has(plugin.toolKey(), PersistentDataType.BYTE);
    }

    // ================================================================ offhand card map (MCC Bingo Card, owner 2026-12-18)

    /** This mode's card map: created once per server run on the main world (it holds no terrain), drawn by CardMap. */
    private org.bukkit.map.MapView cardMapView() {
        if (cardMapView != null) return cardMapView;
        org.bukkit.map.MapView v = Bukkit.createMap(Bukkit.getWorlds().get(0));
        for (org.bukkit.map.MapRenderer r : new ArrayList<>(v.getRenderers())) v.removeRenderer(r);
        v.setTrackingPosition(false);
        v.setUnlimitedTracking(false);
        v.setLocked(true);
        v.addRenderer(new CardMap.Renderer(this::cardSnapshot));
        cardMapView = v;
        return v;
    }

    private ItemStack cardMapItem() {
        ItemStack it = new ItemStack(Material.FILLED_MAP);
        org.bukkit.inventory.meta.MapMeta meta = (org.bukkit.inventory.meta.MapMeta) it.getItemMeta();
        meta.setMapView(cardMapView());
        meta.displayName(txt("§6§lBingo Card Map"));
        meta.lore(List.of(txt("§7The whole card, always up to date."), txt("§7Keep it in your off hand (F) or hotbar."),
                txt("§eYellow bar§7: coins left  §a✔§7: your team has it")));
        meta.getPersistentDataContainer().set(cardMapKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(meta);
        return it;
    }

    private boolean isCardMap(ItemStack it) {
        if (it == null || it.getType() != Material.FILLED_MAP || !it.hasItemMeta()) return false;
        return it.getItemMeta().getPersistentDataContainer().has(cardMapKey, PersistentDataType.BYTE);
    }

    /**
     * owner 2026-12-18: the bottom-right HUD card (CardHud) for everyone in this game: participants see their own team's
     * card, a spectator watching a player sees that player's team's card, anyone else sees none. Runs every half second
     * and on every card change (ticks, values, Lockout claims, /bingo testcard); a bar is renamed only when its card changed.
     */
    private void refreshHud() {
        if (ctx == null || card.size() < 25 || (phase != Phase.COUNTDOWN && phase != Phase.PLAYING)) { cardHud.hideAll(); return; }
        Map<Player, CardHud.View> view = new LinkedHashMap<>();
        Set<Player> everyone = new LinkedHashSet<>(ctx.participants());
        if (world != null) everyone.addAll(world.getPlayers());
        if (nether != null) everyone.addAll(nether.getPlayers());
        for (Player p : everyone) {
            Player as = null;
            if (p.getGameMode() == GameMode.SPECTATOR && p.getSpectatorTarget() instanceof Player t && sideOf.containsKey(t.getUniqueId())) as = t;
            else if (ctx.participants().contains(p) || sideOf.containsKey(p.getUniqueId())) as = p;
            view.put(p, as == null ? null : new CardHud.View(cardSnapshot(as),
                    new CardHud.Header(as.getName(), sideRgb(sideOf.get(as.getUniqueId())), CardHud.face(as))));
        }
        cardHud.update(view);
    }

    /** What {@code viewer}'s card map shows now (null: no card). The key covers everything drawn, so it redraws only on change. */
    CardMap.Snapshot cardSnapshot(Player viewer) {
        if (card.size() < 25 || ctx == null) return null;
        final List<BingoItem> c = card;
        final String side = viewer == null ? null : sideOf.get(viewer.getUniqueId());
        final boolean[] mine = side == null ? new boolean[25] : got.getOrDefault(side, new boolean[25]).clone();
        final int[] comp = completions.clone();
        final String[] claim = claimedBy.clone();
        String key = System.identityHashCode(c) + "|" + side + "|" + Arrays.toString(mine) + Arrays.toString(comp) + Arrays.toString(claim);
        return new CardMap.Snapshot(key, () -> {
            List<CardMap.Square> out = new ArrayList<>(25);
            int maxBingo = bingoPoints(4, 1), maxLock = lockoutPoints(4);
            for (int i = 0; i < 25; i++) {
                BingoItem it = c.get(i);
                double bar;
                CardMap.Mark mark = mine[i] ? CardMap.Mark.MINE : CardMap.Mark.NONE;
                int rgb = 0;
                if (lockout) {
                    bar = claim[i] == null ? lockoutPoints(it.tier) / (double) maxLock : 0;
                    if (claim[i] != null && !claim[i].equals(side)) { mark = CardMap.Mark.OTHER; rgb = sideRgb(claim[i]); }
                } else {
                    bar = bingoPoints(it.tier, comp[i] + 1) / (double) maxBingo;
                }
                out.add(new CardMap.Square(it.icon, it.amount, it.challenge, it.name, bar, mark, rgb));
            }
            return out;
        });
    }

    static int sideRgb(String side) {
        if (side == null || !side.startsWith("TEAM:")) return 0x9A9A9A;
        return switch (side.substring(5).toLowerCase(Locale.ROOT)) {
            case "red" -> 0xC83232; case "orange" -> 0xE07B1A; case "yellow" -> 0xD8C21E; case "lime" -> 0x6CC22E;
            case "green" -> 0x2E7D2E; case "cyan" -> 0x1F9C9C; case "aqua" -> 0x4FB3E6; case "blue" -> 0x2F4FC8;
            case "purple" -> 0x8A3FC0; case "pink" -> 0xE07AB0; default -> 0x9A9A9A;
        };
    }

    // ================================================================ cave finder

    private void useFinder(Player p) {
        if (phase != Phase.PLAYING) { McmFx.actionBar(p, txt("§7The Cave Finder works once the game has started.")); return; }
        if (nether != null && p.getWorld().equals(nether)) { McmFx.actionBar(p, txt("§7The Cave Finder only works in the Overworld.")); return; }
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        long until = finderCooldown.getOrDefault(id, 0L);
        if (now < until) { McmFx.actionBar(p, txt("§cCave Finder recharging: " + ((until - now) / 1000 + 1) + "s")); return; }
        if (finderBusy.contains(id)) return;
        finderCooldown.put(id, now + cfg.finderCooldown * 1000L);
        finderBusy.add(id);
        p.setCooldown(Material.COMPASS, cfg.finderCooldown * 20);
        McmFx.actionBar(p, txt("§bScanning for caves..."));
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.8f);
        final int gen = prepGen;
        finder.find(p, cfg.finderRadiusChunks, (res, ms) -> {
            finderBusy.remove(id);
            if (gen != prepGen || !isPlayer(p) || !p.getWorld().equals(world)) return;   // overworld only (went through a portal: drop it)
            if (cfg.debugTiming) plugin.getLogger().info(String.format("[debug-timing] cave finder scan %.1f ms (async), from %s result %s", ms,
                    p.getLocation().toVector().toBlockVector(), res));
            if (res == null) {
                int r = cfg.finderRadiusChunks * 16 + 8;
                McmFx.actionBar(p, txt("§7No big cave within about " + r + " blocks. Walk about 100 blocks and try again."));
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.7f);
                return;
            }
            showCave(p, res);
        });
    }

    private void showCave(Player p, CaveFinder.Result res) {
        Location target = new Location(p.getWorld(), res.x(), res.y(), res.z());
        Location eye = p.getEyeLocation();
        Vector d = target.toVector().subtract(eye.toVector());
        double horiz = Math.hypot(d.getX(), d.getZ());
        int dy = (int) Math.round(target.getY() - p.getLocation().getY());
        String vert = dy < -1 ? "§f" + (-dy) + " below you" : dy > 1 ? "§f" + dy + " above you" : "§fat your level";
        String size = res.volume() >= 20000 ? "huge" : res.volume() >= 10000 ? "large" : "big";
        String what = res.inside() ? (res.entrance() ? "§bWay out of this " + size + " cave: " : "§bYou are in a " + size + " cave, no exit in range")
                : res.entrance() ? "§bBig cave entrance: " : "§bBig cave (no entrance in range): ";
        String tail = res.inside() && !res.entrance() ? ""
                : "§f" + Math.round(horiz) + " blocks " + CaveFinder.compass(d) + "§7, " + vert + "§7, cave " + res.depth() + " deep";
        McmFx.actionBar(p, txt(what + tail));
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1f, 1.2f);
        // Point the compass needle there.
        for (ItemStack it : p.getInventory().getContents()) {
            if (!isFinder(it)) continue;
            if (it.getItemMeta() instanceof CompassMeta cm) {
                cm.setLodestone(target);
                cm.setLodestoneTracked(false);
                it.setItemMeta(cm);
            }
        }
        // A short particle trail from the player towards the cave, visible only to them.
        final int[] runs = {0};
        final BukkitTask[] t = {null};
        t[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline() || !p.getWorld().equals(target.getWorld()) || ++runs[0] > 8) { t[0].cancel(); return; }
            Location from = p.getEyeLocation();
            Vector dir = target.toVector().subtract(from.toVector());
            double len = dir.length();
            if (len < 0.5) { t[0].cancel(); return; }
            dir.multiply(1.0 / len);
            for (double s = 1.5; s <= Math.min(8, len); s += 0.75) {
                p.spawnParticle(Particle.END_ROD, from.clone().add(dir.clone().multiply(s)), 1, 0, 0, 0, 0);
            }
        }, 0L, 8L);
    }

    // ================================================================ /top

    /** Handles /top for a player of this game; false if the player isn't in this game. */
    public boolean handleTop(Player p) {
        if (!isPlayer(p)) return false;
        if (phase != Phase.PLAYING || !inGame(p.getWorld()) || !playing(p)) {
            p.sendMessage(txt("§c/top works while the game is running."));
            return true;
        }
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        if (cfg.topBlockedInCombat && now < combatUntil.getOrDefault(id, 0L)) {
            p.sendMessage(txt("§cYou were just hit by a player - /top is blocked for "
                    + ((combatUntil.get(id) - now) / 1000 + 1) + "s."));
            return true;
        }
        long until = topCooldown.getOrDefault(id, 0L);
        if (now < until) {
            p.sendMessage(txt("§c/top on cooldown for " + ((until - now) / 1000 + 1) + "s."));
            return true;
        }
        Location l = p.getLocation();
        int x = l.getBlockX(), z = l.getBlockZ();
        Location dest;
        if (p.getWorld().equals(nether)) {
            dest = netherTop(l);   // never onto the bedrock roof
            if (dest == null) {
                p.sendMessage(txt("§7No safe open spot above you below the Nether roof."));
                return true;
            }
        } else {
            Block top = world.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            if (top.getY() < l.getBlockY()) {
                p.sendMessage(txt("§7You are already at the surface."));
                return true;
            }
            Material t = top.getType();
            if (t == Material.LAVA || t == Material.MAGMA_BLOCK || t == Material.FIRE || t == Material.CAMPFIRE) {
                p.sendMessage(txt("§cThe surface above you isn't safe."));
                return true;
            }
            dest = new Location(world, x + 0.5, top.getY() + 1, z + 0.5, l.getYaw(), l.getPitch());
        }
        topCooldown.put(id, now + cfg.topCooldown * 1000L);
        p.setFallDistance(0f);
        p.teleport(dest);
        p.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1.2f);
        return true;
    }

    /** Highest ground block of a Nether /top: the bedrock roof starts at y 123, so feet at most y 122, head at most y 123. */
    static final int NETHER_TOP_GROUND_Y = 121;

    /**
     * Nether /top: the highest safe spot above {@code l} in its column below the roof (solid, non-bedrock ground that is not
     * magma or a campfire, two blocks of air above it with no lava or fire), or null.
     */
    private static Location netherTop(Location l) {
        World n = l.getWorld();
        int x = l.getBlockX(), z = l.getBlockZ();
        for (int y = NETHER_TOP_GROUND_Y; y >= l.getBlockY(); y--) {
            Block g = n.getBlockAt(x, y, z);
            Material m = g.getType();
            if (!m.isSolid() || m == Material.BEDROCK || m == Material.MAGMA_BLOCK || m == Material.CAMPFIRE || m == Material.SOUL_CAMPFIRE) continue;
            Block feet = g.getRelative(0, 1, 0), head = g.getRelative(0, 2, 0);
            if (!openAir(feet) || !openAir(head)) continue;
            return new Location(n, x + 0.5, y + 1, z + 0.5, l.getYaw(), l.getPitch());
        }
        return null;
    }

    private static boolean openAir(Block b) {
        Material m = b.getType();
        return b.isPassable() && !b.isLiquid() && m != Material.FIRE && m != Material.SOUL_FIRE && m != Material.LAVA && m != Material.POWDER_SNOW;
    }

    // ================================================================ card GUI

    private static final class CardMenu implements InventoryHolder {
        final BingoGame game;
        final UUID viewer;
        final Map<Integer, UUID> tpTargets = new HashMap<>();
        Inventory inv;
        int page;

        CardMenu(BingoGame game, UUID viewer) { this.game = game; this.viewer = viewer; }

        @Override public Inventory getInventory() { return inv; }
    }

    /**
     * Owner 2026-12-18: column 0 is the menu, column 1 an empty gap, the 5x5 card sits in columns 2-6, column 7 is a second
     * gap and column 8 the structure list (5 per page). The bottom row: start teleport, column markers under the card,
     * teammate heads. cardTitle() shifts the pack's tint squares to match.
     */
    static final int CARD_COL0 = 2;
    /** Structure list slots, nearest first (column 8). */
    static final int[] STRUCT_SLOTS = {8, 17, 26, 35, 44};
    /** Teammate teleport heads (bottom row, beside the column markers). */
    static final int[] MATE_SLOTS = {52, 53, 46};
    static final int START_SLOT = 45, STRUCT_PAGE_SLOT = 18;

    static int cellSlot(int cell) { return (cell / 5) * 9 + CARD_COL0 + (cell % 5); }

    private void openCard(Player p) {
        if (!isPlayer(p) || card.isEmpty()) return;
        CardMenu m = new CardMenu(this, p.getUniqueId());
        m.inv = Bukkit.createInventory(m, 54, cardTitle(p));
        render(m, p);
        p.openInventory(m.inv);
    }

    /**
     * With the server pack the title also draws a difficulty-coloured square behind every card cell (font mcc:card,
     * see build_pack.py); items render above title text, so the tint sits behind each item. Without it: plain title.
     */
    private Component cardTitle(Player p) {
        Component title = txt("§8" + displayName() + " card");
        if (!com.mcm.api.McmFx.hasPack(p) || card.size() < 25) return title;
        int[] tiers = new int[25];
        for (int i = 0; i < 25; i++) tiers[i] = card.get(i).tier;
        String sb = tintString(tiers);
        return Component.empty()
                .append(Component.text(sb.toString(), NamedTextColor.WHITE).font(Key.key("mcc", "card")))
                .append(title);
    }

    /** The mcc:card font string that puts a tier tint behind every card cell (see cardTitle; tested in BingoCardTest). */
    static String tintString(int[] tiers) {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < 5; r++) {
            // Pack advances (resourcepack/src/build.py, mcc:card): U+E1F1 = +1 px, U+E1F2 = -126 px; a tint glyph + U+E1F1 = 18 px,
            // one slot. Lead-in moves the first tint to card column CARD_COL0 (2: past the menu column and the gap);
            // after the row (-126 px), step forward again so every row starts back at x = 0.
            sb.append("\ue1f1".repeat(18 * CARD_COL0));
            for (int c = 0; c < 5; c++) {
                int tier = BingoItem.clampTier(tiers[r * 5 + c]);
                sb.append((char) (0xE100 + (tier - 1) * 5 + r)).append('\ue1f1');
            }
            sb.append('\ue1f2').append("\ue1f1".repeat(36 - 18 * CARD_COL0));
        }
        return sb.toString();
    }

    private void refreshMenus() {
        if (ctx == null) return;
        for (Player p : ctx.participants()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof CardMenu m && m.game == this) render(m, p);
        }
    }

    /** Arrow for a target at (dx, dz) relative to a player facing {@code yaw} (Minecraft yaw: 0 = +Z, 90 = -X). */
    static String arrow(float yaw, double dx, double dz) {
        double target = Math.toDegrees(Math.atan2(-dx, dz)); // same convention as yaw
        double rel = ((target - yaw) % 360 + 540) % 360 - 180; // -180..180, 0 = straight ahead, + = to the right
        String[] a = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
        return a[(int) Math.round((rel + 360) % 360 / 45) % 8];
    }

    static String structureName(AreaLayout.Site s) {
        return switch (s.kind()) {
            case "village" -> "Village" + (s.id().contains("desert") ? " (desert)" : s.id().contains("savanna") ? " (savanna)"
                    : s.id().contains("taiga") ? " (taiga)" : s.id().contains("snowy") ? " (snowy)" : " (plains)");
            case "pillager_outpost" -> "Pillager Outpost";
            case "desert_pyramid" -> "Desert Temple";
            case "jungle_pyramid" -> "Jungle Temple";
            case "swamp_hut" -> "Witch Hut";
            case "igloo" -> "Igloo";
            case "ocean_monument" -> "Ocean Monument";
            case "shipwreck" -> "Shipwreck";
            case "ocean_ruin" -> "Ocean Ruins";
            case "ruined_portal" -> "Ruined Portal";
            case "buried_treasure" -> "Buried Treasure";
            case "mineshaft" -> "Mineshaft";
            case "mineshaft_mesa" -> "Badlands Mineshaft";
            case "stronghold" -> "Stronghold";
            case "trial_chambers" -> "Trial Chambers";
            case "woodland_mansion" -> "Woodland Mansion";
            case "ancient_city" -> "Ancient City";
            case "trail_ruins" -> "Trail Ruins";
            default -> BingoItem.pretty(s.kind());
        };
    }

    static Material structureIcon(String kind) {
        return switch (kind) {
            case "village" -> Material.BELL;
            case "pillager_outpost" -> Material.CROSSBOW;
            case "desert_pyramid" -> Material.CHISELED_SANDSTONE;
            case "jungle_pyramid" -> Material.MOSSY_COBBLESTONE;
            case "swamp_hut" -> Material.CAULDRON;
            case "igloo" -> Material.SNOW_BLOCK;
            case "ocean_monument" -> Material.PRISMARINE_BRICKS;
            case "shipwreck" -> Material.OAK_BOAT;
            case "ocean_ruin" -> Material.NAUTILUS_SHELL;
            case "ruined_portal" -> Material.CRYING_OBSIDIAN;
            case "mineshaft", "mineshaft_mesa" -> Material.RAIL;
            case "stronghold" -> Material.END_PORTAL_FRAME;
            case "trial_chambers" -> Material.TRIAL_KEY;
            case "woodland_mansion" -> Material.TOTEM_OF_UNDYING;
            case "ancient_city" -> Material.SCULK;
            case "trail_ruins" -> Material.BRUSH;
            default -> Material.COMPASS;
        };
    }

    private void render(CardMenu m, Player viewer) {
        Inventory inv = m.inv;
        inv.clear();
        m.tpTargets.clear();
        String side = sideOf.get(viewer.getUniqueId());
        ItemStack frame = simple(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int row = 0; row < 5; row++) {
            for (int col : new int[]{0, 8}) inv.setItem(row * 9 + col, frame);   // columns 1 and 7: left empty (the gaps)
        }
        for (int s = 45; s < 54; s++) inv.setItem(s, simple(Material.GRAY_STAINED_GLASS_PANE, " ", List.of()));

        // Info column
        if (side != null && ctx != null) {
            inv.setItem(0, simple(Material.NETHER_STAR, ctx.sideLabel(side), List.of(
                    "§7Items: §a" + count(side) + "§7/25",
                    "§7Lines: §e" + linesDone.get(side).size() + "§7/12",
                    "§7Time left: §f" + (secondsLeft / 60) + ":" + String.format("%02d", Math.max(0, secondsLeft % 60)))));
        }
        int[] tp = lockout ? cfg.lockoutTierPoints : cfg.bingoTierPoints;
        List<String> scoring = new ArrayList<>();
        scoring.add("§7Team coins per square (shared):");
        for (int t = 1; t <= 4; t++) scoring.add("  " + BingoItem.TIER_COLORS[t] + BingoItem.TIER_NAMES[t] + "§7: §f+" + tp[t]);
        if (lockout) {
            scoring.add("§6★ Own a full line: §f+" + cfg.lockoutLine);
            scoring.add("§7Final placement: §f+" + join(cfg.lockoutPlacement, " / +"));
        } else {
            scoring.add("§7Later finders get " + joinPct(cfg.placementPercent) + "%");
            scoring.add("§6★ Line §7(row, column, diagonal): first 4 §f+" + cfg.bingoLineFirst4 + "§7, then §f+" + cfg.bingoLineLater + "§7 (max " + cfg.bingoLineMaxPaid + " paid lines)");
            scoring.add("  §8team pool, each member gets a quarter");
            if (cfg.bingoFullCard > 0) scoring.add("§7Full card: §f+" + cfg.bingoFullCard);
        }
        scoring.add("§7Items count while in your inventory.");
        scoring.add("§dChallenges §7count the moment you do them.");
        inv.setItem(9, simple(Material.OAK_HANGING_SIGN, "§eScoring", scoring));
        // Structures: the right-hand column (slots 8, 17, ...), 5 per page, nearest first; click the map (slot 18) for the
        // next page. Mineshafts are underground everywhere.
        Location here = viewer.getLocation();
        List<AreaLayout.Site> shown = new ArrayList<>();
        for (AreaLayout.Site s : placed) {
            // the buried treasure chest is at block 9,9 of its chunk, under the sand or gravel (the Heart of the Sea square needs it)
            shown.add(s.kind().equals("buried_treasure") ? new AreaLayout.Site(s.kind(), s.id(), ((s.x() >> 4) << 4) + 9, ((s.z() >> 4) << 4) + 9, s.chunkRadius()) : s);
        }
        shown.sort(Comparator.comparingDouble(s -> Math.hypot(s.x() + 0.5 - here.getX(), s.z() + 0.5 - here.getZ())));
        int[] structSlots = STRUCT_SLOTS;
        int pages = Math.max(1, (shown.size() + structSlots.length - 1) / structSlots.length);
        if (m.page >= pages) m.page = 0;
        for (int i = 0; i < structSlots.length && m.page * structSlots.length + i < shown.size(); i++) {
            AreaLayout.Site s = shown.get(m.page * structSlots.length + i);
            double dx = s.x() + 0.5 - here.getX(), dz = s.z() + 0.5 - here.getZ();
            long dist = Math.round(Math.hypot(dx, dz));
            Vector d = new Vector(dx, 0, dz);
            String dir = dist < 8 ? "§aYou are here" : "§f" + arrow(here.getYaw(), dx, dz) + " " + CaveFinder.compass(d) + "§7  ·  §f" + dist + " blocks";
            boolean deep = AreaLayout.UNDERGROUND.contains(s.kind());
            inv.setItem(structSlots[i], simple(structureIcon(s.kind()), "§e§l" + structureName(s), List.of(
                    dir,
                    "§8x " + s.x() + ",  z " + s.z() + (deep ? "  §7(underground)" : s.kind().equals("buried_treasure") ? "  §7(dig down here)" : ""))));
        }
        List<String> sHead = new ArrayList<>();
        sHead.add(shown.isEmpty() ? "§7None placed in this area." : "§7" + shown.size() + " in this area, nearest first, on the far right.");
        if (pages > 1) sHead.add("§eClick for the next page §7(" + (m.page + 1) + "/" + pages + ")");
        sHead.add("§7Arrows: from the way you faced");
        sHead.add("§7when you opened this menu.");
        sHead.add("§7Mineshafts: underground everywhere.");
        inv.setItem(STRUCT_PAGE_SLOT, simple(Material.FILLED_MAP, "§e§lStructures", sHead));
        List<String> bl = new ArrayList<>();
        if (layout != null) {
            List<String> names = new ArrayList<>();
            for (AreaLayout.Cell c : layout.cells) {
                if (!layout.biomes.contains(c.surface())) continue;
                names.add(BingoItem.pretty(c.surface().name()) + (c.inner() ? " §7(near start)" : "") + "§f");
            }
            for (int i = 0; i < names.size(); i += 2) bl.add("§f" + names.get(i) + (i + 1 < names.size() ? "§7, §f" + names.get(i + 1) : ""));
            if (layout.biomes.contains(org.bukkit.block.Biome.LUSH_CAVES)) bl.add("§aLush caves §7underground");
            if (layout.biomes.contains(org.bukkit.block.Biome.DRIPSTONE_CAVES)) bl.add("§6Dripstone caves §7underground");
        }
        inv.setItem(27, simple(Material.GRASS_BLOCK, "§eBiomes in this area", bl));

        // Completed lines: gold markers beside rows and under columns, a summary item, and a star on every square of a line.
        Set<Integer> myLines = side == null ? Set.of() : linesDone.getOrDefault(side, Set.of());
        boolean[] inLine = new boolean[25];
        List<List<String>> lineNamesOf = new ArrayList<>();
        for (int i = 0; i < 25; i++) lineNamesOf.add(new ArrayList<>());
        for (int li : new TreeSet<>(myLines)) for (int c : BingoItem.LINES[li]) { inLine[c] = true; lineNamesOf.get(c).add(BingoItem.lineName(li)); }
        List<String> lineLore = new ArrayList<>();
        for (int li = 0; li < BingoItem.LINES.length; li++) {
            boolean[] g = side == null ? new boolean[25] : got.getOrDefault(side, new boolean[25]);
            int have = 0;
            for (int c : BingoItem.LINES[li]) if (g[c]) have++;
            boolean fin = myLines.contains(li);
            lineLore.add((fin ? "§6★ §e" : "§8  §7") + BingoItem.lineName(li) + (fin ? " §a✔" : " §8" + have + "/5"));
            // Row markers were in column 1 (now the card): finished rows show as gold stars on their squares and in the
            // Lines item (slot 36). Column markers stay in the bottom row, under their column.
            if (li >= 5 && li < 10) {
                inv.setItem(45 + CARD_COL0 + (li - 5), fin ? simple(Material.GOLD_BLOCK, "§6§l★ " + BingoItem.lineName(li) + " complete", List.of("§7Gold squares are part of a finished line"))
                        : simple(Material.GRAY_STAINED_GLASS_PANE, " ", List.of()));
            }
        }
        inv.setItem(36, simple(myLines.isEmpty() ? Material.IRON_INGOT : Material.GOLD_INGOT,
                "§6★ Lines: §e" + myLines.size() + "§7/12", lineLore));

        // Cells
        for (int i = 0; i < 25 && i < card.size(); i++) {
            BingoItem item = card.get(i);
            boolean mine = side != null && got.containsKey(side) && got.get(side)[i];
            List<String> lore = new ArrayList<>();
            lore.add(item.isChallenge() ? "§d§lChallenge §8(do it; nothing to collect)" : item.amount > 1
                    ? "§bItem §7- hold §f" + item.amount + "§7 at once" : "§bItem");
            lore.add("§7Difficulty: " + BingoItem.TIER_COLORS[item.tier] + BingoItem.TIER_NAMES[item.tier]);
            // owner 2026-12-18: no "How:"/"Where:" hint line in the tooltip (hints stay for /bingo challenges)
            if (item.anyVariant) lore.add("§7Any of: §f" + (item.accepted.size() > 8 ? "any colour" : variants(item)));
            ItemStack icon;
            if (lockout) {
                String owner = claimedBy[i];
                if (owner == null) {
                    lore.add("§7Worth: §f+" + lockoutPoints(item.tier));
                    lore.add("§fUnclaimed §7- first to get it claims it!");
                    icon = simple(item.icon, "§f" + item.name + " §7(+" + lockoutPoints(item.tier) + ")", lore);
                } else if (owner.equals(side)) {
                    lore.add("§aClaimed by your side");
                    if (inLine[i]) lore.add("§6★ In line: §e" + String.join(", ", lineNamesOf.get(i)));
                    icon = simple(item.icon, (inLine[i] ? "§6★ " : "") + "§a✔ " + item.name, lore);
                    glint(icon);
                } else {
                    lore.add("§cClaimed by " + (ctx != null ? ctx.sideLabel(owner) : owner));
                    icon = simple(paneFor(owner), "§c✖ " + item.name, lore);
                }
            } else {
                int n = completions[i];
                lore.add("§7Sides with it: §f" + n);
                if (mine) {
                    lore.add("§aObtained by your side");
                    if (inLine[i]) lore.add("§6★ In line: §e" + String.join(", ", lineNamesOf.get(i)));
                    icon = simple(item.icon, (inLine[i] ? "§6★ " : "") + "§a✔ " + item.name, lore);
                    glint(icon);
                } else {
                    int worth = bingoPoints(item.tier, n + 1);
                    lore.add("§7Worth now: §f+" + worth + " §8(full value +" + bingoPoints(item.tier, 1) + ")");
                    icon = simple(item.icon, "§f" + item.name + " §7(+" + worth + ")", lore);
                }
            }
            if (item.amount > 1) icon.setAmount(Math.min(icon.getMaxStackSize(), item.amount));
            if (item.icon == Material.POTION && icon.getItemMeta() instanceof org.bukkit.inventory.meta.PotionMeta pm) {
                pm.setBasePotionType(org.bukkit.potion.PotionType.WATER);
                icon.setItemMeta(pm);
            }
            inv.setItem(cellSlot(i), icon);
        }

        // Teleports
        inv.setItem(START_SLOT, simple(Material.ENDER_PEARL, "§bTeleport to the start point",
                List.of("§7Cooldown: " + cfg.teleportCooldown + "s")));
        if (side != null) {
            int[] mateSlots = MATE_SLOTS;   // bottom row beside the column markers
            int mi = 0;
            for (Player mate : members(side)) {
                if (mi >= mateSlots.length) break;
                if (mate.equals(viewer)) continue;
                int slot = mateSlots[mi++];
                ItemStack head = new ItemStack(Material.PLAYER_HEAD);
                SkullMeta sm = (SkullMeta) head.getItemMeta();
                sm.setOwningPlayer(mate);
                sm.displayName(txt("§bTeleport to " + mate.getName()));
                sm.lore(List.of(txt("§7Cooldown: " + cfg.teleportCooldown + "s")));
                head.setItemMeta(sm);
                inv.setItem(slot, head);
                m.tpTargets.put(slot, mate.getUniqueId());
            }
        }
    }

    private static String variants(BingoItem item) {
        List<String> n = new ArrayList<>();
        for (Material mat : item.accepted) n.add(BingoItem.pretty(mat.name()));
        return String.join(", ", n);
    }

    private static String joinPct(double[] a) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < a.length; i++) b.append(i == 0 ? "" : "% / ").append(coins(a[i]));
        return b.toString();
    }

    private static String join(int[] a, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) { if (i > 0) sb.append(sep); sb.append(a[i]); }
        return sb.toString();
    }

    private static ItemStack simple(Material mat, String name, List<String> lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.displayName(txt(name));
            List<Component> l = new ArrayList<>();
            for (String s : lore) l.add(txt(s));
            meta.lore(l);
            meta.addItemFlags(ItemFlag.values());
            it.setItemMeta(meta);
        }
        return it;
    }

    private static void glint(ItemStack it) {
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return;
        meta.setEnchantmentGlintOverride(true);
        it.setItemMeta(meta);
    }

    private static Material paneFor(String side) {
        if (side == null || !side.startsWith("TEAM:")) return Material.WHITE_STAINED_GLASS_PANE;
        return switch (side.substring(5).toLowerCase(Locale.ROOT)) {
            case "red" -> Material.RED_STAINED_GLASS_PANE;
            case "orange" -> Material.ORANGE_STAINED_GLASS_PANE;
            case "yellow" -> Material.YELLOW_STAINED_GLASS_PANE;
            case "lime" -> Material.LIME_STAINED_GLASS_PANE;
            case "green" -> Material.GREEN_STAINED_GLASS_PANE;
            case "cyan" -> Material.CYAN_STAINED_GLASS_PANE;
            case "aqua" -> Material.LIGHT_BLUE_STAINED_GLASS_PANE;
            case "blue" -> Material.BLUE_STAINED_GLASS_PANE;
            case "purple" -> Material.PURPLE_STAINED_GLASS_PANE;
            case "pink" -> Material.PINK_STAINED_GLASS_PANE;
            default -> Material.WHITE_STAINED_GLASS_PANE;
        };
    }

    /**
     * A click in the card menu. Runs one tick after the click (never inside the click event: closing the inventory
     * and teleporting during InventoryClickEvent is unreliable), and every refusal tells the player why.
     */
    private void handleMenuClick(Player p, CardMenu m, int slot) {
        if (slot == STRUCT_PAGE_SLOT) {   // the structures map: next page
            m.page++;
            if (p.getOpenInventory().getTopInventory().getHolder() == m) render(m, p);
            return;
        }
        boolean isStart = slot == START_SLOT;
        UUID mateId = m.tpTargets.get(slot);
        if (!isStart && mateId == null) return; // not a button
        if (world == null || !isPlayer(p)) { deny(p, "§cTeleports only work for players in this game."); return; }
        if (phase != Phase.PLAYING) { deny(p, "§cTeleports work once the game has started."); return; }
        if (!playing(p) || p.isDead()) { deny(p, "§cYou can't teleport right now."); return; }
        if (!inGame(p.getWorld())) { deny(p, "§cYou are not in the Bingo world."); return; }
        String side = sideOf.get(p.getUniqueId());
        Location dest;
        if (isStart) {
            dest = nextStartSpot();
        } else {
            Player mate = Bukkit.getPlayer(mateId);
            if (mate == null || !mate.isOnline() || mate.isDead() || !inGame(mate.getWorld())   // a teammate in the Nether too
                    || !playing(mate) || !side.equals(sideOf.get(mate.getUniqueId()))) {
                deny(p, "§cThat teammate can't be reached right now.");
                return;
            }
            dest = mate.getLocation();
        }
        if (dest == null || dest.getWorld() == null) { deny(p, "§cNo start point yet - try again in a moment."); return; }
        long now = System.currentTimeMillis();
        long until = tpCooldown.getOrDefault(p.getUniqueId(), 0L);
        if (now < until) { deny(p, "§cTeleport on cooldown for " + ((until - now) / 1000 + 1) + "s."); return; }
        long combat = combatUntil.getOrDefault(p.getUniqueId(), 0L);
        if (cfg.topBlockedInCombat && now < combat) {
            deny(p, "§cYou were just hit by a player - teleports are blocked for " + ((combat - now) / 1000 + 1) + "s.");
            return;
        }
        final Location target = dest.clone();
        final int gen = prepGen;
        p.closeInventory();
        p.setFallDistance(0f);
        // teleportAsync loads the target chunk off the main thread first (the start area may have unloaded).
        p.teleportAsync(target).whenComplete((ok, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            if (Boolean.TRUE.equals(ok) && err == null) {
                if (gen == prepGen) tpCooldown.put(p.getUniqueId(), System.currentTimeMillis() + cfg.teleportCooldown * 1000L);
                p.setFallDistance(0f);
                p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
            } else {
                plugin.getLogger().warning("Bingo: card teleport of " + p.getName() + " failed" + (err != null ? ": " + err : " (cancelled by a listener)"));
                deny(p, "§cThe teleport didn't go through - try again.");
            }
        }));
    }

    private static void deny(Player p, String msg) {
        if (p == null || !p.isOnline()) return;
        p.sendMessage(txt(msg));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.6f);
    }

    // ================================================================ listeners (only act while running, only in our world)

    private boolean running() { return phase != Phase.IDLE && ctx != null && world != null; }

    private boolean isPlayer(Player p) { return running() && sideOf.containsKey(p.getUniqueId()); }

    private boolean inWorld(Entity e) { return running() && inGame(e.getWorld()); }

    /** In the game, not watching: survival, or creative/adventure (owner 2026-12-18: challenges are tested by hand in creative). */
    private static boolean playing(Player p) { return p.getGameMode() != GameMode.SPECTATOR; }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (!running()) return;
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack it = e.getItem();
        if (isCard(it)) {
            e.setCancelled(true);
            if (isPlayer(e.getPlayer())) openCard(e.getPlayer());
        } else if (isFinder(it)) {
            e.setCancelled(true);
            if (isPlayer(e.getPlayer()) && e.getHand() == org.bukkit.inventory.EquipmentSlot.HAND) useFinder(e.getPlayer());
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (!running()) return;
        ItemStack it = e.getItemDrop().getItemStack();
        if (isCard(it) || isFinder(it) || isCardMap(it)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent e) {
        if (!isPlayer(e.getPlayer())) return;
        if (isCard(e.getMainHandItem()) || isCard(e.getOffHandItem())) e.setCancelled(true);
    }

    /** No crafting with the kit items (the Cave Finder is a compass; it must not become a Map). */
    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        if (!running()) return;
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (isFinder(it) || isCard(it) || isCardMap(it)) { e.getInventory().setResult(null); return; }
        }
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (e.getInventory().getHolder() instanceof CardMenu m && m.game == this) {
            e.setCancelled(true);
            if (!(e.getWhoClicked() instanceof Player p)) return;
            // Top-inventory slots are raw slots 0..size-1 (no identity check on inventory wrappers).
            int raw = e.getRawSlot();
            if (raw < 0 || raw >= m.inv.getSize()) return;
            Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) handleMenuClick(p, m, raw); });
            return;
        }
        // Any click on the card in the player's own inventory opens the card; the card never moves.
        if (!(e.getWhoClicked() instanceof Player p) || !isPlayer(p)) return;
        if (cardMapLeaves(e, p)) { e.setCancelled(true); return; }
        boolean onCard = isCard(e.getCurrentItem());
        boolean touchesCard = onCard || isCard(e.getCursor())
                || (e.getClick() == ClickType.NUMBER_KEY && e.getHotbarButton() >= 0 && isCard(p.getInventory().getItem(e.getHotbarButton())))
                || (e.getClick() == ClickType.SWAP_OFFHAND && isCard(p.getInventory().getItemInOffHand()));
        if (!touchesCard) return;
        e.setCancelled(true);
        if (onCard && e.getClickedInventory() != null && e.getClickedInventory().getType() == org.bukkit.event.inventory.InventoryType.PLAYER) {
            Bukkit.getScheduler().runTask(plugin, () -> { if (isPlayer(p) && p.isOnline()) openCard(p); });
        }
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof CardMenu m && m.game == this) { e.setCancelled(true); return; }
        if (e.getWhoClicked() instanceof Player p && isPlayer(p) && isCard(e.getOldCursor())) e.setCancelled(true);
        // the card map may be dragged around the player's own inventory (off hand included), never into another one
        if (e.getWhoClicked() instanceof Player p && isPlayer(p) && isCardMap(e.getOldCursor())) {
            int top = e.getView().getTopInventory().getSize();
            for (int raw : e.getRawSlots()) if (raw < top) { e.setCancelled(true); return; }
        }
    }

    /**
     * True if this click would take the card map out of the player's own inventory: into a chest, furnace, crafting grid,
     * cartography table or any other top inventory, or out of the window. Moving it between hotbar, inventory and off hand
     * is fine (owner: players keep it in the off hand or the hotbar).
     */
    private boolean cardMapLeaves(InventoryClickEvent e, Player p) {
        org.bukkit.inventory.Inventory clicked = e.getClickedInventory();
        boolean clickedOwn = clicked != null && clicked.getType() == org.bukkit.event.inventory.InventoryType.PLAYER;
        ItemStack cur = e.getCurrentItem(), cursor = e.getCursor();
        ItemStack hot = e.getClick() == ClickType.NUMBER_KEY && e.getHotbarButton() >= 0 ? p.getInventory().getItem(e.getHotbarButton()) : null;
        ItemStack off = e.getClick() == ClickType.SWAP_OFFHAND ? p.getInventory().getItemInOffHand() : null;
        boolean involved = isCardMap(cur) || isCardMap(cursor) || isCardMap(hot) || isCardMap(off);
        if (!involved) return false;
        if (clicked == null) return true;                          // outside the window: would drop it
        if (e.getClick() == ClickType.DROP || e.getClick() == ClickType.CONTROL_DROP) return isCardMap(cur);
        if (!clickedOwn) return isCardMap(cursor) || isCardMap(hot) || isCardMap(off) || isCardMap(cur);
        // shift-click from the own inventory moves it into the open container (not in the plain inventory screen)
        if (e.isShiftClick() && isCardMap(cur)) {
            org.bukkit.event.inventory.InventoryType top = e.getView().getTopInventory().getType();
            return top != org.bukkit.event.inventory.InventoryType.CRAFTING && top != org.bukkit.event.inventory.InventoryType.CREATIVE;
        }
        return false;
    }

    /** The card map never goes into an item frame, onto an armor stand or to an allay. */
    @EventHandler(ignoreCancelled = true)
    public void onCardMapEntity(PlayerInteractEntityEvent e) {
        if (!isPlayer(e.getPlayer())) return;
        Entity t = e.getRightClicked();
        if (!(t instanceof ItemFrame || t instanceof ArmorStand || t instanceof Allay)) return;
        if (isCardMap(e.getPlayer().getInventory().getItem(e.getHand()))) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onCardMapStand(org.bukkit.event.player.PlayerArmorStandManipulateEvent e) {
        if (isPlayer(e.getPlayer()) && isCardMap(e.getPlayerItem())) e.setCancelled(true);
    }

    private static Player attackerOf(Entity d) {
        if (d instanceof Player p) return p;
        if (d instanceof Projectile pr) {
            ProjectileSource src = pr.getShooter();
            if (src instanceof Player p) return p;
        }
        if (d instanceof TNTPrimed tnt && tnt.getSource() instanceof Player p) return p;
        return null;
    }

    /** PvP between sides while playing; no friendly fire; nothing during the countdown. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPvp(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim) || !inWorld(victim)) return;
        Player attacker = attackerOf(e.getDamager());
        if (attacker == null || attacker.equals(victim)) return;
        String vs = sideOf.get(victim.getUniqueId()), as = sideOf.get(attacker.getUniqueId());
        if (phase != Phase.PLAYING || vs == null || as == null || vs.equals(as)) { e.setCancelled(true); return; }
        combatUntil.put(victim.getUniqueId(), System.currentTimeMillis() + cfg.combatSeconds * 1000L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (phase != Phase.COUNTDOWN) return;
        if (e.getEntity() instanceof Player p && inWorld(p)) e.setCancelled(true);
    }

    /** Keep inventory and levels, nothing drops (no items for the killer). */
    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (!isPlayer(p) || !inGame(p.getWorld())) return;
        e.setKeepInventory(true);
        e.getDrops().clear();
        e.setKeepLevel(true);
        e.setDroppedExp(0);
        Player killer = p.getKiller();
        if (killer != null && cfg.killPoints > 0 && phase == Phase.PLAYING && ctx != null) {   // OURS, 0 = off
            String ks = sideOf.get(killer.getUniqueId());
            if (ks != null && !ks.equals(sideOf.get(p.getUniqueId()))) {
                if (!com.mcm.api.McmFx.packSound(killer, "mcc.kill", 1f, 1f)) killer.playSound(killer.getLocation(), org.bukkit.Sound.ENTITY_ARROW_HIT_PLAYER, 1f, 1f);
                ctx.addKillCoins(killer.getUniqueId(), cfg.killPoints, p.getUniqueId(), p.getName(), "You eliminated " + p.getName());
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!running() || !inGame(e.getLocation().getWorld())) return;
        if (e.getEntityType() == EntityType.PHANTOM) e.setCancelled(true);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        if (!isPlayer(p)) return;
        Location r = e.getRespawnLocation();
        boolean ownSpawn = (e.isBedSpawn() || e.isAnchorSpawn()) && r != null && world.equals(r.getWorld())
                && world.getWorldBorder().isInside(r);
        if (!ownSpawn) e.setRespawnLocation(nextStartSpot());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (isPlayer(p) && p.isOnline()) applySpeed(p);
        }, 2L);
    }

    // ---- portals (owner 2026-12-18: Nether on). A Nether portal in this game's overworld leads to this game's Nether
    // (mcc_bingo_nether, coordinates / 8) and back (x 8), never to the server's shared world_nether. End portals stay closed.

    /** Paper: picks the destination world before vanilla scales the coordinates and clamps them to that world's border. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortalReady(io.papermc.paper.event.entity.EntityPortalReadyEvent e) {
        World from = e.getEntity().getWorld();
        if (!running() || !inGame(from)) return;
        World target = e.getPortalType() == PortalType.NETHER ? portalTarget(from) : null;
        if (target == null) e.setCancelled(true);
        else e.setTargetWorld(target);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent e) {
        if (!running() || !inGame(e.getFrom().getWorld())) return;
        Location to = e.getCause() == PlayerTeleportEvent.TeleportCause.NETHER_PORTAL ? portalDestination(e.getFrom(), e.getTo()) : null;
        if (to == null) {
            e.setCancelled(true);
            McmFx.actionBar(e.getPlayer(), txt(nether == null ? "§cThe Nether is closed in " + displayName() : "§cOnly Nether portals work in " + displayName()));
            return;
        }
        routePortal(to, e::setTo, e::setSearchRadius, e::setCanCreatePortal, e::setCreationRadius);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityPortal(EntityPortalEvent e) {
        if (!running() || !inGame(e.getFrom().getWorld())) return;
        Location to = e.getPortalType() == PortalType.NETHER ? portalDestination(e.getFrom(), e.getTo()) : null;
        if (to == null) { e.setCancelled(true); return; }
        routePortal(to, e::setTo, e::setSearchRadius, e::setCanCreatePortal, e::setCreationRadius);
    }

    /** The other half of this game's world pair, or null (no Nether). */
    private World portalTarget(World from) {
        if (nether == null || world == null) return null;
        if (from.equals(world)) return nether;
        return from.equals(nether) ? world : null;
    }

    /**
     * Where a Nether portal at {@code from} leads: the vanilla destination when Paper already routed it into the right world,
     * otherwise {@code from} scaled (/ 8 into the Nether, x 8 out of it); kept inside the target's border and build height.
     */
    private Location portalDestination(Location from, Location given) {
        World target = portalTarget(from.getWorld());
        if (target == null) return null;
        Location to;
        if (given != null && target.equals(given.getWorld())) to = given.clone();
        else {
            double f = target.equals(nether) ? 1.0 / BingoWorld.NETHER_SCALE : BingoWorld.NETHER_SCALE;
            to = new Location(target, from.getX() * f, from.getY(), from.getZ() * f, from.getYaw(), from.getPitch());
        }
        WorldBorder b = target.getWorldBorder();
        double half = b.getSize() / 2, margin = Math.min(8, half / 4);
        to.setX(Math.max(b.getCenter().getX() - half + margin, Math.min(b.getCenter().getX() + half - margin, to.getX())));
        to.setZ(Math.max(b.getCenter().getZ() - half + margin, Math.min(b.getCenter().getZ() + half - margin, to.getZ())));
        int top = target.equals(nether) ? NETHER_TOP_GROUND_Y : target.getMaxHeight() - 2;
        to.setY(Math.max(target.getMinHeight() + 1, Math.min(top, to.getY())));
        return to;
    }

    /** Vanilla finds a linked portal near {@code to} (16 blocks in the Nether, 128 in the overworld) or builds one within 16. */
    private void routePortal(Location to, java.util.function.Consumer<Location> setTo, java.util.function.IntConsumer search,
                             java.util.function.Consumer<Boolean> create, java.util.function.IntConsumer creation) {
        setTo.accept(to);
        search.accept(to.getWorld().equals(nether) ? 16 : 128);
        create.accept(true);
        creation.accept(16);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (phase != Phase.COUNTDOWN || !isPlayer(e.getPlayer())) return;
        Location from = e.getFrom(), to = e.getTo();
        if (from.getX() != to.getX() || from.getZ() != to.getZ()) {
            Location fixed = from.clone();
            fixed.setYaw(to.getYaw());
            fixed.setPitch(to.getPitch());
            e.setTo(fixed);
        }
    }

    // ---- championship results: exact per-round record (McmApi.putResultDetail, results page)
    private final java.util.List<java.util.Map<String, Object>> resultRounds = new java.util.ArrayList<>();
    private java.util.Map<String, Object> resultBadge;
    private java.util.List<Object> resultSections;
    private java.util.Map<String, Object> resultExtra;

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
            if (resultSections != null) d.put("sections", resultSections);
            if (resultExtra != null) d.putAll(resultExtra);
            com.mcm.api.McmApi.putResultDetail(id(), d);
        } catch (NoSuchMethodError | NoClassDefFoundError | RuntimeException ignored) { }
    }

    /** The core's Admin Tools feather (ops only): never a game item, never counted, never put in a grave. */
    private static boolean isAdminTool(org.bukkit.inventory.ItemStack it) {
        if (it == null || it.getType() != org.bukkit.Material.FEATHER || !it.hasItemMeta()) return false;
        org.bukkit.NamespacedKey k = org.bukkit.NamespacedKey.fromString("minecraftmondaycore:admin_tool");
        return k != null && it.getItemMeta().getPersistentDataContainer().has(k, org.bukkit.persistence.PersistentDataType.BYTE);
    }
}
