package com.mcm.games.skybattlemcc;

import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Sky Battle, 1:1 MCC gameplay (spec game-plugins/SkyBattle/SPEC_1to1.md): 3 rounds x 4:00 of last team standing on the
 * friend's islands map, infinite team blocks, team barrels, closing border (walls + ceiling/floor), overtime without border.
 */
public final class MccSkyBattleGame implements McmGame {
    enum State { IDLE, PREPARING, COUNTDOWN, LIVE, ROUND_END, ENDING }

    private static final ChatColor[] SOLO_COLOURS = {
            ChatColor.RED, ChatColor.GOLD, ChatColor.YELLOW, ChatColor.GREEN, ChatColor.DARK_GREEN, ChatColor.DARK_AQUA,
            ChatColor.AQUA, ChatColor.BLUE, ChatColor.DARK_PURPLE, ChatColor.LIGHT_PURPLE, ChatColor.WHITE, ChatColor.GRAY};

    final JavaPlugin plugin;
    final MapWorld map;
    final MccLoot loot;
    final Skymart skymart;
    private final Random random = new Random();

    McmGameContext ctx;
    State state = State.IDLE;
    Settings settings;
    BorderSchedule border;
    int round;            // 1-based, 0 before the first round
    int elapsed;          // seconds since GO of this round
    boolean overtime;
    int overtimeElapsed;
    private boolean finished;
    private boolean roundScored;
    private int token;
    private BukkitTask tickTask, finishTask, countdownTask, introTask, particleTask, damageTask, roundEndTask, heightTask;
    private int lastSegment = Integer.MIN_VALUE;
    private int countdownLeft;
    private Map<Integer, ChatColor> wedgeColours = new HashMap<>();
    private boolean mapBuilt;

    // identity of the sides (whole game)
    final Map<UUID, String> sideOf = new HashMap<>();
    final Map<String, List<UUID>> sideMembers = new LinkedHashMap<>();
    final Map<String, Integer> sideWedge = new HashMap<>();
    final Map<String, ChatColor> sideColour = new HashMap<>();
    final Map<UUID, String> names = new HashMap<>();
    int totalSides, totalPlayers;
    final Map<UUID, Double> earned = new HashMap<>();
    final Map<UUID, Integer> totalKills = new HashMap<>();

    // state of the current round
    final Set<UUID> alive = new LinkedHashSet<>();
    /** owner 2026-12-15: players alive at the start of this round (the field the outlive coin is scaled to). */
    private int roundPlayers;
    final Set<String> eliminatedSides = new LinkedHashSet<>();
    final Map<String, Integer> sidePlace = new HashMap<>();
    final Map<UUID, Integer> kills = new HashMap<>();
    final Map<UUID, UUID> lastDamager = new HashMap<>();
    final Map<UUID, Long> lastDamageAt = new HashMap<>();
    // championship results: per-round stats (cleared every round)
    final Map<UUID, Double> rDamage = new HashMap<>();
    final Map<UUID, Integer> rDeaths = new HashMap<>(), rVoidDeaths = new HashMap<>(), rVoidKills = new HashMap<>(), rElimOrder = new HashMap<>();
    final Map<UUID, Long> rDiedAt = new HashMap<>();
    private long roundStartMs;
    private int elimCounter;
    private final List<Map<String, Object>> resultRounds = new ArrayList<>();
    private Map<String, Object> curResultRound;

    void award(UUID u, double coins, String reason) {
        if (coins == 0 || ctx == null) return;
        ctx.addCoins(u, coins, reason);
        earned.merge(u, coins, Double::sum);
    }

    void awardKill(UUID killer, double coins, UUID victim, String victimName, String reason) {
        if (coins == 0 || ctx == null) return;
        ctx.addKillCoins(killer, coins, victim, victimName, reason);
        earned.merge(killer, coins, Double::sum);
    }

    public MccSkyBattleGame(JavaPlugin plugin) {
        this.plugin = plugin;
        this.map = new MapWorld(plugin);
        this.loot = new MccLoot();
        this.map.bind(loot);
        this.skymart = new Skymart(this);
        this.teamGlow = new TeamGlow(plugin,
                () -> ctx == null ? List.<Player>of() : ctx.participants(),
                p -> sideOf.get(p.getUniqueId()),
                p -> (state == State.COUNTDOWN || state == State.LIVE) && alive.contains(p.getUniqueId()));
        this.borderBanner = new BorderBanner(plugin, () -> ctx);
    }

    /** Owner 2026-12-07: living teammates glow for each other (per viewer, config team-glow). */
    private final TeamGlow teamGlow;
    /** owner 2026-12-15: crouching 10 s in a row = glowing for 30 s (anti-tunnelling). */
    private final AntiTunnel antiTunnel = new AntiTunnel(this);
    /**
     * owner 2026-12-15: MCC's BORDER SHRINKING! / BORDER LOWERING! banner (refs 08, 10). Rows above ours: the core's
     * timer bar, plus its hotbar-status bar (our gold / diamond counters) where the client shows it.
     */
    private final BorderBanner borderBanner;

    @Override public String id() { return "mccskybattle"; }
    @Override public String displayName() { return "Sky Battle"; }
    /** owner 2026-12-01: pick Blizzard, Coral or Metro from the core map picker (admin menu / /mcm map). */
    @Override public List<String> maps() { return MapWorld.RECREATED; }
    @Override public boolean forceNextMap(String id) {
        String l = id == null ? "" : id.toLowerCase(java.util.Locale.ROOT);
        if (!MapWorld.RECREATED.contains(l) && !l.equals("islands")) return false;
        map.forcedLayout = l;
        return true;
    }
    @Override public String currentMap() { String c = map.currentLayout; return c == null || c.isEmpty() ? null : c; }
    @Override public String currentMapTitle() {
        String c = map.currentLayout;
        if (c == null || c.isEmpty()) return "Sky Battle";
        return c.equals("islands") ? "Sky Islands" : Character.toUpperCase(c.charAt(0)) + c.substring(1);
    }
    @Override public Material icon() { return Material.FEATHER; }
    @Override public String description() { return "MCC Sky Battle: 3 rounds of last team standing on sky islands. Infinite blocks, one-use loot barrels, team Skymart, closing border."; }
    @Override public boolean useCoreScoreboard() { return true; }

    boolean active() { return state != State.IDLE && ctx != null; }
    boolean isAlive(UUID u) { return alive.contains(u); }
    boolean pvpOn() { return state == State.LIVE; }
    boolean sameSide(UUID a, UUID b) {
        String sa = sideOf.get(a), sb = sideOf.get(b);
        return sa != null && sa.equals(sb);
    }
    /** Highest block players may place: the (lowering) ceiling of the border. */
    int buildCapY() {
        if (settings == null || map.model() == null) return 320;
        double c = ceilingY();
        // while the height limit is down, a block may not be placed where standing on it would put you above the limit
        return heightLimitOn() ? (int) Math.floor(c) - 1 : (int) Math.floor(c);
    }
    int voidY() { return map.minWorldY() - (settings == null ? 12 : settings.voidDepth); }

    Settings loadSettings() {
        plugin.reloadConfig();
        return Settings.load(plugin.getConfig(), plugin.getLogger());
    }

    // ================================================================ lifecycle

    @Override
    public void start(McmGameContext context) {
        if (state != State.IDLE) stop();
        this.ctx = context;
        this.finished = false;
        resetAll();
        // owner 2026-12-01: your gold and diamonds in the sidebar (top right)
        context.setSidebarFooter(u -> {
            if (skymart == null) return List.of();
            int[] w = skymart.walletOf(u);
            return List.of(ChatColor.GOLD + "Team Gold: " + ChatColor.WHITE + w[0], ChatColor.AQUA + "Diamonds: " + ChatColor.WHITE + w[1]);
        });
        settings = loadSettings();
        final int myToken = ++token;

        World w = map.ensureWorld();
        if (w == null) {
            context.broadcast(ChatColor.RED + "Could not create the world.");
            finishOnce("World could not be created");
            return;
        }
        applyWorldRules(w);

        Map<String, List<Player>> sides = context.sides();
        List<String> keys = new ArrayList<>(sides.keySet());
        int wedges = Math.max(settings.minWedges, Math.min(settings.maxWedges, Math.max(1, keys.size())));
        wedgeColours = new HashMap<>();
        int solo = 0;
        for (int i = 0; i < keys.size(); i++) {
            String k = keys.get(i);
            List<UUID> members = new ArrayList<>();
            for (Player p : sides.get(k)) {
                members.add(p.getUniqueId());
                sideOf.put(p.getUniqueId(), k);
                names.put(p.getUniqueId(), p.getName());
            }
            sideMembers.put(k, members);
            int wedge = i % wedges;
            sideWedge.put(k, wedge);
            ChatColor c = k.startsWith("TEAM:") ? context.teamColor(k.substring(5)) : SOLO_COLOURS[solo++ % SOLO_COLOURS.length];
            sideColour.put(k, c);
            wedgeColours.putIfAbsent(wedge, c);
        }
        totalSides = keys.size();
        totalPlayers = sideOf.size();
        if (keys.size() > wedges) {
            plugin.getLogger().warning("Sky Battle: " + keys.size() + " sides but only " + wedges + " islands; some sides share a spawn island");
        }
        if (sideOf.isEmpty()) {
            context.broadcast(ChatColor.RED + "Nobody to play.");
            finishOnce("No players");
            return;
        }
        state = State.PREPARING;
        teamGlow.start();
        context.setTimer(1, 1, McmGameContext.GAME_STARTING_IN);
        updateSidebar();
        context.broadcast(ChatColor.AQUA + "Generating the map...");

        final long seed = settings.seed != 0 ? settings.seed : random.nextLong();
        final int fw = wedges;
        wedgeCount = wedges;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            MapModel m;
            try {
                m = map.generate(fw, seed, plugin.getLogger());
            } catch (Throwable t) {
                plugin.getLogger().log(Level.SEVERE, "Sky Battle: map generation failed", t);
                m = null;
            }
            final MapModel model = m;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (myToken != token || state != State.PREPARING) return;
                if (model == null) {
                    ctx.broadcast(ChatColor.RED + "Map generation failed.");
                    finishOnce("Map generation failed");
                    return;
                }
                generated = model;
                plugin.getLogger().info("Sky Battle: map generated in " + map.generateMs() + " ms (islands " + fw + ", seed " + seed + ", "
                        + model.blocks.size() + " blocks, " + model.chests.size() + " barrels, " + model.spawns.size() + " spawns)");
                buildMap(myToken, true);
            });
        });
    }

    /** (Re)build the map from the model, then start the next round. */
    private void buildMap(int myToken, boolean first) {
        state = State.PREPARING;
        MapModel model = map.model() != null && !first ? map.model() : pendingModel();
        map.build(model, settings, random, wedgeColours,
                p -> { if (myToken == token && ctx != null) McmFx.actionBar(ctx.participants(), ChatColor.AQUA + "Building the sky... " + ChatColor.WHITE + (int) Math.round(p * 100) + "%"); },
                () -> { if (myToken == token && state == State.PREPARING) beginRound(); });
    }

    private MapModel generated;
    private MapModel pendingModel() { return generated; }
    /** Islands (wedges) of this game, so later rounds generate their map for the same teams. */
    private int wedgeCount = 1;

    private void applyWorldRules(World w) {
        w.setDifficulty(settings.difficulty);
        // owner 2026-12-01: spawn eggs work (server.properties spawn-monsters=false would block monster eggs);
        // natural mob spawning stays off (DO_MOB_SPAWNING false + the CreatureSpawn guard in GameListener)
        w.setSpawnFlags(true, true);
        w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        w.setGameRule(GameRule.NATURAL_REGENERATION, settings.naturalRegen);
        w.setGameRule(GameRule.FALL_DAMAGE, settings.fallDamage);
        w.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
        w.setGameRule(GameRule.KEEP_INVENTORY, false);
        w.setPVP(true);
        resetBorder();
    }

    /** Teleport everybody to their island, give the kit, run the frozen countdown. */
    private void beginRound() {
        round++;
        try { if (ctx != null) ctx.hudRoundStart(); } catch (NoSuchMethodError | AbstractMethodError ignored) { }   // owner 2026-12-15: top HUD kills / crossed-out teams are per round
        state = State.COUNTDOWN;
        elapsed = 0;
        overtime = false;
        overtimeElapsed = 0;
        roundScored = true;
        lastSegment = Integer.MIN_VALUE;
        alive.clear(); eliminatedSides.clear(); sidePlace.clear(); kills.clear(); lastDamager.clear(); lastDamageAt.clear();
        rDamage.clear(); rDeaths.clear(); rVoidDeaths.clear(); rVoidKills.clear(); rElimOrder.clear(); rDiedAt.clear(); elimCounter = 0; curResultRound = null;
        skymart.resetRound();
        MapModel m = map.model();
        border = settings.border(map.mapRadius(), map.model().castleRadius);

        Map<Integer, Integer> nextSpawn = new HashMap<>();
        for (Map.Entry<String, List<UUID>> e : sideMembers.entrySet()) {
            int wedge = sideWedge.getOrDefault(e.getKey(), 0);
            List<MapModel.Spawn> spawns = m.spawnsFor(wedge);
            for (UUID u : e.getValue()) {
                Player p = Bukkit.getPlayer(u);
                if (p == null || !p.isOnline()) continue;
                alive.add(u);
                Location to;
                if (spawns.isEmpty()) {
                    plugin.getLogger().warning("Sky Battle: island " + wedge + " has no spawns; using the centre");
                    to = map.castleCentre();
                } else {
                    int i = nextSpawn.merge(wedge, 1, Integer::sum) - 1;
                    MapModel.Spawn s = spawns.get(i % spawns.size());
                    to = map.toWorld(s.x(), s.y(), s.z());
                    to.setYaw(s.yaw());
                }
                preparePlayer(p);
                p.teleport(to);
                giveKit(p);
            }
        }
        for (Player p : ctx.participants()) {
            if (!alive.contains(p.getUniqueId())) makeSpectator(p, map.overview());
        }
        roundPlayers = alive.size();
        skymart.pushHudAll();   // owner 2026-12-15: gold / diamond counters (round start: 0 / 0)
        // owner 2026-12-09: MCC's border is particles, not a vanilla world border (which blocks building outside it and is
        // buggy 1 block from the edge). The walls are tracked here: centre + BorderSchedule radius; the vanilla border stays off.
        Location c = map.castleCentre();
        borderCx = c.getX();
        borderCz = c.getZ();
        resetBorder();

        List<Player> players = new ArrayList<>(ctx.participants());
        McmFx.titleCard(players, ChatColor.GOLD + "" + ChatColor.BOLD + "Round " + round,
                ChatColor.GRAY + "Last team standing wins");
        ctx.broadcast(ChatColor.GOLD + "" + ChatColor.BOLD + "Round " + round + "/" + settings.rounds + ChatColor.GRAY
                + " - last team standing. Barrels can be looted once - first to open it gets it; mine gold for the team Skymart.");
        updateSidebar();
        final int myToken = token;
        final int cd = Math.max(1, FastTest.secs(settings.countdownSeconds));
        countdownLeft = cd;
        ctx.setTimer(cd, cd, McmGameContext.ROUND_STARTS_IN);
        introTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            introTask = null;
            if (myToken != token || state != State.COUNTDOWN) return;
            countdownTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                if (myToken != token || state != State.COUNTDOWN) { cancelCountdown(); return; }
                if (countdownLeft <= 0) { cancelCountdown(); go(); return; }
                ctx.setTimer(countdownLeft, cd, McmGameContext.ROUND_STARTS_IN);
                if (countdownLeft <= 5) {
                    McmFx.countdownTitle(ctx.participants(), "Starting in", countdownLeft);
                    McmFx.sound(ctx.participants(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f + (5 - countdownLeft) * 0.1f);
                }
                countdownLeft--;
            }, 0L, 20L);
        }, FastTest.ticks(60L));
    }

    private void cancelCountdown() {
        if (countdownTask != null) { countdownTask.cancel(); countdownTask = null; }
    }

    void go() {
        if (state != State.COUNTDOWN) return;
        cancelCountdown();
        if (introTask != null) { introTask.cancel(); introTask = null; }
        state = State.LIVE;
        elapsed = 0;
        roundStartMs = System.currentTimeMillis();
        curResultRound = recordRound();
        plugin.getLogger().info("[SBM] round " + round + "/" + settings.rounds + " GO, " + alive.size() + " players, " + aliveSides().size() + " teams");
        McmFx.title(ctx.participants(), "", "", 0, 5, 5);
        if (!McmFx.packSound(ctx.participants(), "mcc.go", 1f, 1f).isEmpty())
            McmFx.sound(ctx.participants(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.4f);
        lastSegment = Integer.MIN_VALUE;
        updateBorder();
        // owner 2026-12-15: the banner bar gets its row now (under the core's timer + status bars), anti-tunnelling starts
        borderBanner.prepare(ctx.participants());
        antiTunnel.start();
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
        damageTask = Bukkit.getScheduler().runTaskTimer(plugin, this::borderDamage, settings.borderDamageTicks, settings.borderDamageTicks);
        lastSecondAt = System.currentTimeMillis();
        heightDoneAnnounced = false;
        heightTickCount = 0;
        hideHeightBar();
        if (heightTask != null) heightTask.cancel();
        heightTask = Bukkit.getScheduler().runTaskTimer(plugin, this::heightTick, HEIGHT_TICK, HEIGHT_TICK);
        if (settings.borderEnabled && settings.particlesDistance > 0) {
            particleTask = Bukkit.getScheduler().runTaskTimer(plugin, this::borderParticles, 10L, 10L);
        }
        ctx.setTimer(1, 1);
        ctx.setTimerLabel("LAST TEAM STANDING", false);   // owner 2026-12-01: no round time limit
        updateSidebar();
    }

    @Override
    public void stop() {
        token++;
        cancelTasks();
        boolean wasActive = state != State.IDLE;
        state = State.IDLE;
        try { resetPlayersInWorld(); } catch (Throwable t) { plugin.getLogger().warning("Sky Battle: reset players failed: " + t); }
        resetBorder();
        map.cancel();
        if (wasActive && plugin.isEnabled()) {
            try { map.wipe(null); } catch (Throwable t) { plugin.getLogger().warning("Sky Battle: wipe failed: " + t); }
        }
        ctx = null;
        resetAll();
    }

    private void cancelTasks() {
        for (BukkitTask t : new BukkitTask[]{tickTask, finishTask, countdownTask, introTask, particleTask, damageTask, roundEndTask, heightTask}) {
            if (t != null) try { t.cancel(); } catch (Throwable ignored) {}
        }
        tickTask = finishTask = countdownTask = introTask = particleTask = damageTask = roundEndTask = heightTask = null;
        teamGlow.stop();
        hideHeightBar();
        antiTunnel.stop();
        borderBanner.clear();
        // owner 2026-12-15: the Item Shop button must not reach anyone's inventory after the game
        if (ctx != null) for (Player p : ctx.participants()) { skymart.button.clear(p); skymart.button.sweep(p); }
    }

    private void resetAll() {
        sideOf.clear(); sideMembers.clear(); sideWedge.clear(); sideColour.clear(); names.clear();
        alive.clear(); eliminatedSides.clear(); sidePlace.clear(); kills.clear(); totalKills.clear(); earned.clear();
        lastDamager.clear(); lastDamageAt.clear();
        rDamage.clear(); rDeaths.clear(); rVoidDeaths.clear(); rVoidKills.clear(); rElimOrder.clear(); rDiedAt.clear(); elimCounter = 0;
        resultRounds.clear(); curResultRound = null;
        totalSides = 0; totalPlayers = 0; round = 0; elapsed = 0; overtime = false; overtimeElapsed = 0;
        lastSegment = Integer.MIN_VALUE;
        skymart.resetAll();
    }

    // ---- championship results: exact per-round record (McmApi.putResultDetail, results page)
    private String resultTeamName(String side) {
        if (side == null) return "?";
        if (side.startsWith("TEAM:")) return side.substring(5);
        List<UUID> m = sideMembers.get(side);
        String n = m == null || m.isEmpty() ? null : names.get(m.get(0));
        return n != null ? n : ChatColor.stripColor(ctx.sideLabel(side));
    }

    private Map<String, Object> recordRound() {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("start", System.currentTimeMillis());
        try { r.put("map", currentMapTitle()); } catch (RuntimeException ignored) { }
        resultRounds.add(r);
        publishResultDetail();
        return r;
    }

    private void fillResultRound(String winner, List<UUID> survivors) {
        Map<String, Object> r = curResultRound;
        if (r == null) return;
        Map<String, Object> places = new LinkedHashMap<>();
        List<Map.Entry<String, Integer>> placed = new ArrayList<>(sidePlace.entrySet());
        placed.sort(Map.Entry.comparingByValue());
        for (Map.Entry<String, Integer> e : placed) places.put(resultTeamName(e.getKey()), e.getValue());
        r.put("places", places);
        if (winner != null) r.put("winner", resultTeamName(winner));
        List<String> surv = new ArrayList<>();
        for (UUID u : survivors) surv.add(names.getOrDefault(u, "?"));
        r.put("survivors", surv);
        long now = System.currentTimeMillis();
        Map<String, Object> players = new LinkedHashMap<>();
        for (Map.Entry<UUID, String> e : sideOf.entrySet()) {
            UUID u = e.getKey();
            Map<String, Object> pm = new LinkedHashMap<>();
            pm.put("team", resultTeamName(e.getValue()));
            pm.put("kills", kills.getOrDefault(u, 0));
            pm.put("deaths", rDeaths.getOrDefault(u, 0));
            pm.put("voidDeaths", rVoidDeaths.getOrDefault(u, 0));
            pm.put("voidKills", rVoidKills.getOrDefault(u, 0));
            pm.put("damage", (int) Math.round(rDamage.getOrDefault(u, 0.0)));
            boolean sv = alive.contains(u);
            pm.put("survived", sv);
            long end = sv ? now : rDiedAt.getOrDefault(u, now);
            pm.put("aliveSeconds", (int) Math.max(0, (end - roundStartMs) / 1000));
            Integer eo = rElimOrder.get(u);
            if (eo != null) pm.put("elimOrder", eo);
            players.put(names.getOrDefault(u, u.toString()), pm);
        }
        r.put("players", players);
        publishResultDetail();
    }

    private void publishResultDetail() {
        try {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("rounds", new ArrayList<>(resultRounds));
            com.mcm.api.McmApi.putResultDetail(id(), d);
        } catch (NoSuchMethodError | NoClassDefFoundError | RuntimeException ignored) { }
    }

    void resetBorder() {
        World w = map.world();
        if (w == null) return;
        WorldBorder wb = w.getWorldBorder();
        wb.setCenter(0, 0);
        wb.setSize(59_999_968);
        wb.setDamageAmount(0);
    }

    private void finishOnce(String reason) {
        if (finished || ctx == null) return;
        finished = true;
        McmGameContext c = ctx;
        token++;
        // owner 2026-12-12: the game's top 5 killers in the core's end-of-game recap
        if (!totalKills.isEmpty()) {
            List<String> tk = new ArrayList<>();
            totalKills.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(5).forEach(e -> {
                String n = names.get(e.getKey());
                if (n == null) n = Bukkit.getOfflinePlayer(e.getKey()).getName();
                tk.add("§f" + (tk.size() + 1) + ". " + McmFx.sideColor(c, sideOf.get(e.getKey())) + (n == null ? "?" : n)
                        + " §7- §f" + e.getValue() + (e.getValue() == 1 ? " kill" : " kills"));
            });
            try { c.recapBlock("Top killers this game:", tk, false); } catch (Throwable ignored) { }
        }
        cancelTasks();
        state = State.IDLE;
        try { resetPlayersInWorld(); } catch (Throwable t) { plugin.getLogger().warning("Sky Battle: reset players failed: " + t); }
        try { c.finish(reason); }
        finally {
            resetBorder();
            if (plugin.isEnabled()) map.wipe(null);
            ctx = null;
            resetAll();
        }
    }

    // ================================================================ tick

    private void tick() {
        if (state != State.LIVE || ctx == null) return;
        if (overtime) {
            overtimeElapsed++;
            skymart.tick();
            guardPlayers();
            updateSidebar();
            if (overtimeElapsed >= settings.overtimeCapSeconds) endRound("Overtime limit reached", true);
            return;
        }
        elapsed++;
        lastSecondAt = System.currentTimeMillis();
        skymart.tick();
        updateBorder();
        guardPlayers();
        updateSidebar();
        // owner 2026-12-01: no time limit and no overtime: the round ends when one team is left (the border closes
        // completely in the end, so it always does).
    }

    private void startOvertime() {
        plugin.getLogger().info("[SBM] round " + round + " OVERTIME starts");
        overtime = true;
        overtimeElapsed = 0;
        ctx.setTimerLabel("OVERTIME!", false);
        List<Player> all = new ArrayList<>(ctx.participants());
        ctx.banner(all, McmGameContext.BANNER_CLOCK, "OVERTIME!");   // owner 2026-12-16: MCC event banner (was a title)
        ctx.broadcast(ChatColor.RED + "" + ChatColor.BOLD + "OVERTIME! " + ChatColor.GRAY + "The border is gone. Last team standing wins the round.");
        McmFx.sound(all, Sound.ENTITY_ENDER_DRAGON_GROWL, 0.7f, 1.0f);
        lastSegment = Integer.MIN_VALUE;
    }

    // ---------------------------------------------------------------- border

    /** Fixed build ceiling before the height limit comes down: the map's highest block + map.build-height-above-map. */
    private double buildCeilingY() { return map.maxWorldY() + settings.buildAbove; }

    /**
     * Ceiling y (world) right now: the fixed build ceiling, or the (lower) MCC height limit once it is coming down.
     * Players above it take height-limit damage; blocks cannot be placed above it.
     */
    double ceilingY() {
        double base = buildCeilingY();
        if (!heightLimitOn()) return base;
        return Math.min(base, heightLimitY());
    }

    /** True while the height limit is in play this round (from the moment the walls reach the mid island). */
    boolean heightLimitOn() {
        return settings != null && settings.borderEnabled && settings.heightEnabled && !overtime && state == State.LIVE
                && map.model() != null && elapsed >= heightStartAt();
    }

    /** owner 2026-12-11: synced maps (height-limit.sync-with-walls, Blizzard) lower the limit from the moment the walls start. */
    private boolean heightSynced() {
        return map.model() != null && settings.heightSync.contains(map.model().notes.getOrDefault("layout", ""));
    }

    /** Second (after GO) the height limit starts coming down. */
    private int heightStartAt() {
        // owner 2026-12-18: synced maps wait height-limit.sync-delay-seconds (default 90) after the walls start
        return heightSynced() ? Math.min(settings.wallMid - 1, settings.wallStart + settings.heightSyncDelay) : settings.wallMid;
    }

    /** Height limit start y (world): above the highest build point. */
    private double heightStartY() { return map.maxWorldY() + settings.heightStartAboveMapTop; }

    /**
     * Height limit end y (world): 4 above the map's raised centre ring (height-limit.end-y, owner 2026-12-09), so the
     * walls, not the height limit, push players into the centre. Other layouts: just above the centre island floor.
     */
    private double heightEndY() {
        Double y = settings.heightEndY.get(map.model().notes.getOrDefault("layout", ""));
        return map.baseY() + (y != null ? y : map.model().castleY + settings.heightEndAboveFloor);
    }

    /** Seconds the height limit takes from start to end: at blocks-per-second, but never longer than max-seconds. */
    private double heightSeconds() {
        if (heightSynced()) return Math.max(1, settings.wallMid - heightStartAt());   // reaches end-y as the walls reach the middle
        return oldHeightSeconds();
    }

    /** The unsynced schedule (from walls-at-mid at blocks-per-second, capped); the rising floor always follows it. */
    private double oldHeightSeconds() {
        double drop = Math.max(0, heightStartY() - heightEndY());
        return Math.max(1, Math.min(settings.heightMaxSeconds, drop / settings.heightBlocksPerSecond));
    }

    /** Height limit y (world) right now (start y before it starts). */
    double heightLimitY() {
        return lerp(heightStartY(), Math.min(heightStartY(), heightEndY()), vFrac());
    }

    /** Floor y (world): rises from "no floor" to the mid island top - offset, together with the height limit. */
    double floorY() {
        double start = map.minWorldY() - settings.voidDepth - 1000;
        if (!heightLimitOn()) return start;
        double end = map.baseY() + map.model().castleY - settings.floorEndBelow;
        double f = floorFrac();
        if (f <= 0) return start;
        double bottom = map.minWorldY() - settings.voidDepth;
        return lerp(bottom, end, f);
    }

    private long lastSecondAt;

    /** Height-limit progress 0..1 (smooth between the 1-second ticks). */
    private double vFrac() {
        if (!heightLimitOn()) return 0;
        double sub = Math.max(0, Math.min(1, (System.currentTimeMillis() - lastSecondAt) / 1000.0));
        int s0 = heightStartAt();
        double t = elapsed - s0 + (elapsed > s0 ? sub : 0);
        return Math.max(0, Math.min(1, t / heightSeconds()));
    }

    /** Rising-floor progress 0..1: from walls-at-mid over the unsynced height schedule (unchanged for synced maps). */
    private double floorFrac() {
        if (!heightLimitOn() || elapsed < settings.wallMid) return 0;
        double sub = Math.max(0, Math.min(1, (System.currentTimeMillis() - lastSecondAt) / 1000.0));
        double t = elapsed - settings.wallMid + (elapsed > settings.wallMid ? sub : 0);
        return Math.max(0, Math.min(1, t / oldHeightSeconds()));
    }

    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    /** owner 2026-12-15: chat line + MCC's BORDER SHRINKING! / BORDER LOWERING! banner with the border sound. */
    private void borderNotice(String chat, BorderBanner.Kind kind) {
        plugin.getLogger().info("[SBM] border banner at " + elapsed + "s: " + kind);
        ctx.broadcast(ChatColor.RED + "" + ChatColor.BOLD + chat);
        borderBanner.show(ctx.participants(), kind);
    }

    /** owner 2026-12-16: chat line + the core's MCC event banner (was a red subtitle) + the border sound. */
    private void banner(String chat, String icon, String title) {
        plugin.getLogger().info("[SBM] banner at " + elapsed + "s: " + title);
        List<Player> all = new ArrayList<>(ctx.participants());
        ctx.broadcast(ChatColor.RED + "" + ChatColor.BOLD + chat);
        ctx.banner(all, icon, title);
        McmFx.sound(all, Sound.BLOCK_BEACON_DEACTIVATE, 0.8f, 0.7f);
    }

    private void updateBorder() {
        World w = map.world();
        if (w == null || border == null) return;
        if (!settings.borderEnabled) return;
        // owner 2026-12-15: MCC banner (refs 08/10) instead of the title; synced maps (height + walls together) also get LOWERING
        if (elapsed == Math.max(1, settings.wallStart)) { borderNotice("BORDER SHRINKING!", BorderBanner.Kind.SHRINKING); ctx.setTimerLabel("BORDER SHRINKING", false); }
        if (heightSynced() && elapsed == Math.max(1, heightStartAt()) + (heightStartAt() <= settings.wallStart ? 4 : 0)) borderNotice("THE HEIGHT LIMIT IS COMING DOWN!", BorderBanner.Kind.LOWERING);
        if (heightSynced() && elapsed == Math.max(1, heightStartAt()))
            plugin.getLogger().info("[SBM] height limit (synced) y " + Math.round(heightStartY()) + " -> " + Math.round(heightEndY())
                    + " over " + Math.round(heightSeconds()) + "s");
        if (elapsed == settings.wallMid) {
            if (heightLimitOn() && !heightSynced()) {
                borderNotice("THE BORDER REACHED THE MIDDLE! The height limit is coming down - get low!", BorderBanner.Kind.LOWERING);
                ctx.setTimerLabel("HEIGHT LIMIT LOWERING", false);
                plugin.getLogger().info("[SBM] height limit y " + Math.round(heightStartY()) + " -> " + Math.round(heightEndY())
                        + " over " + Math.round(heightSeconds()) + "s");
            } else banner("THE BORDER REACHED THE MIDDLE!", McmGameContext.BANNER_SHRINK, "BORDER REACHED\nTHE MIDDLE!");
        }
        if (heightLimitOn() && !heightSynced() && !heightDoneAnnounced && elapsed >= settings.wallMid + heightSeconds()) {
            heightDoneAnnounced = true;
            banner("THE HEIGHT LIMIT REACHED THE MIDDLE ISLAND! Final fight!", McmGameContext.BANNER_SWORDS, "FINAL\nFIGHT!");
        }
        if (elapsed == settings.wallFinalStart) { borderNotice("THE BORDER IS CLOSING IN!", BorderBanner.Kind.SHRINKING); ctx.setTimerLabel("BORDER CLOSING IN", false); }
        if (elapsed == settings.finalEnd) ctx.setTimerLabel("LAST TEAM STANDING", false);
        lastSegment = border.segmentAt(elapsed);
    }

    /** Centre of the particle walls (the centre island), set each round. */
    private double borderCx, borderCz;

    /**
     * Half-width of the particle walls right now (smooth between the 1-second ticks); effectively infinite when the walls
     * are off (no round running, overtime, border disabled).
     */
    double wallRadius() {
        if (border == null || settings == null || !settings.borderEnabled || overtime || state != State.LIVE) return 1e9;
        double sub = Math.max(0, Math.min(1, (System.currentTimeMillis() - lastSecondAt) / 1000.0));
        return border.radiusAt(elapsed + sub);
    }

    /** Blocks outside the walls (> 0 = outside), Chebyshev distance: the wall is a square, like MCC's. */
    double outsideBy(Location l) {
        if (map.world() == null) return -1;
        return Math.max(Math.abs(l.getX() - borderCx), Math.abs(l.getZ() - borderCz)) - wallRadius();
    }

    private static final org.bukkit.Particle.DustOptions WALL_DUST =
            new org.bukkit.Particle.DustOptions(org.bukkit.Color.fromRGB(0x40E0E8), 2.0f);

    /** Cyan particle wall on the border edges near each player in the world (only that player sees it). */
    private void borderParticles() {
        World w = map.world();
        if (w == null || state != State.LIVE || settings == null || overtime) return;
        double cx = borderCx, cz = borderCz, r = wallRadius();
        int near = settings.particlesDistance;
        for (Player p : w.getPlayers()) {
            Location l = p.getLocation();
            double px = l.getX(), py = l.getY(), pz = l.getZ();
            double[][] edges = {{cx + r, 0}, {cx - r, 0}, {cz + r, 1}, {cz - r, 1}};
            for (double[] e : edges) {
                boolean alongZ = e[1] == 0;
                double d = Math.abs((alongZ ? px : pz) - e[0]);
                if (d > near) continue;
                double centre = alongZ ? pz : px;
                for (int t = -14; t <= 14; t += 2) {
                    double a = Math.floor(centre) + t;
                    if (Math.abs(a - (alongZ ? cz : cx)) > r) continue;
                    for (int dy = -5; dy <= 7; dy += 2) {   // taller since the particles are now the only wall (no vanilla border)
                        double x = alongZ ? e[0] : a, z = alongZ ? a : e[0];
                        p.spawnParticle(org.bukkit.Particle.DUST, x, py + dy, z, 1, 0.3, 0.3, 0.3, 0, WALL_DUST);
                    }
                }
            }
            // floor plane (cyan) once it has started to rise
            if (floorFrac() > 0) {
                double fy = floorY();
                if (Math.abs(fy - py) <= 6) {
                    for (int dx = -8; dx <= 8; dx += 4) for (int dz = -8; dz <= 8; dz += 4)
                        p.spawnParticle(org.bukkit.Particle.DUST, Math.floor(px) + dx, fy, Math.floor(pz) + dz, 1, 0.3, 0, 0.3, 0, WALL_DUST);
                }
            }
        }
        heightParticles();
    }

    private static final org.bukkit.Particle.DustOptions LIMIT_DUST =
            new org.bukkit.Particle.DustOptions(org.bukkit.Color.fromRGB(0xFF2020), 1.6f);

    /** Red particle layer at the height limit around everyone in the world who is near it (spectators see it too). */
    private void heightParticles() {
        World w = map.world();
        if (w == null || !heightLimitOn()) return;
        double hy = heightLimitY();
        int reach = 12;
        for (Player p : w.getPlayers()) {
            Location l = p.getLocation();
            if (Math.abs(hy - l.getY()) > 14) continue;
            double bx = Math.floor(l.getX()), bz = Math.floor(l.getZ());
            for (int dx = -reach; dx <= reach; dx += 2) for (int dz = -reach; dz <= reach; dz += 2) {
                if (dx * dx + dz * dz > reach * reach) continue;
                p.spawnParticle(org.bukkit.Particle.DUST, bx + dx + 0.5, hy, bz + dz + 0.5, 1, 0.4, 0, 0.4, 0, LIMIT_DUST);
            }
        }
    }

    // ---------------------------------------------------------------- height limit HUD + damage

    private final net.kyori.adventure.bossbar.BossBar heightBar = net.kyori.adventure.bossbar.BossBar.bossBar(
            net.kyori.adventure.text.Component.empty(), 1f,
            net.kyori.adventure.bossbar.BossBar.Color.RED, net.kyori.adventure.bossbar.BossBar.Overlay.NOTCHED_10);
    private final Set<UUID> heightBarViewers = new HashSet<>();
    private boolean heightDoneAnnounced;

    /** Every few ticks: boss bar with the current limit, warnings near it, damage for living players above it. */
    private void heightTick() {
        if (!heightLimitOn() || ctx == null) { hideHeightBar(); return; }
        double hy = heightLimitY();
        double frac = vFrac();
        int shown = (int) Math.floor(hy);
        net.kyori.adventure.text.Component title = net.kyori.adventure.text.Component.text(
                "\u26A0 HEIGHT LIMIT: Y " + shown + (frac >= 1 ? (heightSynced() ? "" : "  - FINAL FIGHT") : "  \u25BC"),
                net.kyori.adventure.text.format.NamedTextColor.RED, net.kyori.adventure.text.format.TextDecoration.BOLD);
        heightBar.name(title);
        heightBar.progress((float) Math.max(0, Math.min(1, 1 - frac)));
        for (Player p : ctx.participants()) {
            if (p.getWorld() != map.world()) continue;
            if (heightBarViewers.add(p.getUniqueId())) p.showBossBar(heightBar);
        }
        double cap = ceilingY();
        boolean damageNow = ++heightTickCount % Math.max(1, settings.heightDamageTicks / HEIGHT_TICK) == 0;
        for (UUID u : new ArrayList<>(alive)) {
            Player p = Bukkit.getPlayer(u);
            if (p == null || p.getWorld() != map.world() || p.isDead()) continue;
            GameMode gm = p.getGameMode();
            if (gm != GameMode.SURVIVAL && gm != GameMode.ADVENTURE) continue;   // spectators / dead are never hurt
            double y = p.getLocation().getY();
            if (y > cap) {
                if (outsideBy(p.getLocation()) > 0) continue;   // the wall damage already covers them
                McmFx.actionBar(p, ChatColor.RED + "" + ChatColor.BOLD + "\u26A0 ABOVE THE HEIGHT LIMIT" + ChatColor.RESET + ChatColor.RED
                        + " - get below Y " + (int) Math.floor(cap) + "!");
                if (damageNow && settings.heightDamageHp > 0) {
                    try { p.damage(settings.heightDamageHp, DamageSource.builder(DamageType.OUTSIDE_BORDER).build()); }
                    catch (Throwable t) { p.damage(settings.heightDamageHp); }
                }
            } else if (cap - (y + 1.8) <= settings.heightWarnDistance && outsideBy(p.getLocation()) <= -settings.warnDistance) {
                McmFx.actionBar(p, ChatColor.GOLD + "\u26A0 Height limit " + Math.max(0, (int) Math.floor(cap - y)) + " blocks above you");
            }
        }
    }

    private static final int HEIGHT_TICK = 5;
    private int heightTickCount;

    /** Remove the height-limit boss bar from everyone who was shown it (round end, stop, finish). */
    private void hideHeightBar() {
        if (heightBarViewers.isEmpty()) return;
        for (UUID u : heightBarViewers) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.hideBossBar(heightBar);
        }
        heightBarViewers.clear();
    }

    /** Border damage (spec: fast and consistent) every few ticks, plus the action-bar warnings. */
    private void borderDamage() {
        if (state != State.LIVE || settings == null) return;
        boolean moving = border != null && border.movingAt(elapsed);
        for (UUID u : new ArrayList<>(alive)) {
            Player p = Bukkit.getPlayer(u);
            if (p == null || p.getWorld() != map.world()) continue;
            if (overtime || !settings.borderEnabled) continue;
            Location l = p.getLocation();
            double out = outsideBy(l);
            // above the height limit: heightTick (own damage + warning). Before it comes down, the fixed build ceiling
            // still hurts like the walls.
            boolean above = !heightLimitOn() && l.getY() > ceilingY() + 0.5, below = vFrac() > 0 && l.getY() < floorY();
            if (out > 0 || above || below) {
                String what = out > 0 ? "OUTSIDE THE BORDER" : above ? "ABOVE THE CEILING" : "BELOW THE FLOOR";
                McmFx.actionBar(p, ChatColor.RED + "" + ChatColor.BOLD + "⚠ " + what + ChatColor.RESET + ChatColor.RED + " - get back in!");
                try {
                    p.damage(settings.borderDamageHp, DamageSource.builder(DamageType.OUTSIDE_BORDER).build());
                } catch (Throwable t) {
                    p.damage(settings.borderDamageHp);
                }
            } else if (out > -settings.warnDistance && !(heightLimitOn() && l.getY() > ceilingY())) {
                McmFx.actionBar(p, ChatColor.GOLD + "⚠ Border " + (int) Math.ceil(-out) + " blocks away");
            }
        }
        if (moving && elapsed % 4 == 0) { /* status text is on the banner; nothing more per tick */ }
    }

    /** Void check (backup for the move listener) and spectator confinement. */
    private void guardPlayers() {
        World w = map.world();
        if (w == null) return;
        for (Player p : new ArrayList<>(w.getPlayers())) {
            UUID u = p.getUniqueId();
            if (alive.contains(u)) {
                map.markDirtyBlock(p.getLocation().getBlockX(), p.getLocation().getBlockZ());
                if (p.getLocation().getY() < voidY()) eliminate(u, p, "fell out of the world", true);
            } else if (p.getGameMode() == GameMode.SPECTATOR) {
                confineSpectator(p);
            }
        }
    }

    void confineSpectator(Player p) {
        Location l = p.getLocation();
        Location c = map.castleCentre();
        double max = map.mapRadius() + settings.spectatorMargin;
        double dx = l.getX() - c.getX(), dz = l.getZ() - c.getZ();
        double d = Math.sqrt(dx * dx + dz * dz);
        double minY = map.minWorldY() - settings.spectatorMargin, maxY = map.maxWorldY() + settings.spectatorMargin * 2;
        if (d <= max && l.getY() >= minY && l.getY() <= maxY) return;
        Location to = l.clone();
        if (d > max) { to.setX(c.getX() + dx / d * (max - 2)); to.setZ(c.getZ() + dz / d * (max - 2)); }
        to.setY(Math.max(minY + 2, Math.min(maxY - 2, l.getY())));
        p.teleport(to);
    }

    void updateSidebar() {
        if (ctx == null || settings == null) return;
        List<String> lines = new ArrayList<>();
        MapModel mm = map == null ? null : map.model();
        lines.add(ChatColor.WHITE + "Rounds: " + ChatColor.YELLOW + Math.max(1, round) + ChatColor.GRAY + "/" + settings.rounds);
        lines.add(ChatColor.WHITE + "Players Remaining: " + ChatColor.YELLOW + alive.size() + ChatColor.GRAY + "/" + totalPlayers);
        // owner 2026-12-04: MCC Sky Battle = ROUNDS + PLAYERS REMAINING (Teams Alive and Top kills are not MCC)
        ctx.setSidebarLines(lines);
    }

    // ================================================================ deaths & scoring

    UUID creditFor(UUID victim) {
        UUID k = lastDamager.get(victim);
        Long at = lastDamageAt.get(victim);
        if (k == null || at == null) return null;
        if (System.currentTimeMillis() - at > settings.killCreditSeconds * 1000L) return null;
        if (k.equals(victim)) return null;
        return k;
    }

    void recordHit(UUID victim, UUID attacker) {
        lastDamager.put(victim, attacker);
        lastDamageAt.put(victim, System.currentTimeMillis());
    }

    void eliminate(UUID victim, Player p, String cause, boolean voidDeath) { eliminate(victim, p, cause, voidDeath, true); }

    void recordDamage(UUID attacker, double hp) {
        if (hp > 0) rDamage.merge(attacker, hp, Double::sum);
    }

    void eliminate(UUID victim, Player p, String cause, boolean voidDeath, boolean spectate) {
        if (ctx == null || !alive.remove(victim)) return;
        String side = sideOf.get(victim);
        UUID killer = creditFor(victim);
        if (state == State.LIVE) {
            rDeaths.merge(victim, 1, Integer::sum);
            if (voidDeath) rVoidDeaths.merge(victim, 1, Integer::sum);
            if (voidDeath && killer != null && !sameSide(killer, victim)) rVoidKills.merge(killer, 1, Integer::sum);
            rElimOrder.put(victim, ++elimCounter);
            rDiedAt.put(victim, System.currentTimeMillis());
        }
        boolean scoring = state == State.LIVE && roundScored;
        boolean enemyKill = killer != null && !sameSide(killer, victim);
        if (enemyKill) {
            kills.merge(killer, 1, Integer::sum);
            totalKills.merge(killer, 1, Integer::sum);
            if (scoring) {
                awardKill(killer, settings.killCoins, victim, names.getOrDefault(victim, "a player"), "You eliminated " + names.getOrDefault(victim, "a player"));
                skymart.onKill(killer);
            }
        }
        Player kp = killer == null ? null : Bukkit.getPlayer(killer);
        if (kp != null && enemyKill && !McmFx.packSound(kp, "mcc.kill", 1f, 1f))
            kp.playSound(kp.getLocation(), Sound.ENTITY_ARROW_HIT_PLAYER, 1f, 1f);

        String death = coloured(victim) + ChatColor.GRAY + " " + cause
                + (killer != null && enemyKill ? (cause.startsWith("was ") ? " by " : " whilst fighting ") + coloured(killer) : "");
        boolean survivePays = scoring && settings.surviveDeathCoins != 0;
        List<UUID> survivors = new ArrayList<>(alive);
        double outlive = settings.surviveDeath(roundPlayers);   // owner 2026-12-15: MCC 2 x 39 / (players - 1)
        if (scoring) for (UUID u : survivors) award(u, outlive, ChatColor.stripColor(death));
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (survivePays && survivors.contains(o.getUniqueId())) continue;
            o.sendMessage("§7[☠] " + death);
        }
        if (p != null && p.isOnline()) {
            McmFx.title(p, ChatColor.RED + "" + ChatColor.BOLD + "ELIMINATED", kp != null && enemyKill ? ChatColor.GRAY + "by " + coloured(killer) : "", 0, 40, 15);
            if (!McmFx.packSound(p, "mcc.death", 1f, 1f)) McmFx.sound(p, Sound.ENTITY_ITEM_BREAK, 1f, 0.6f);
            McmFx.burst(p.getLocation().add(0, 1, 0), McmFx.colorOf(side == null ? ChatColor.WHITE : sideColour.getOrDefault(side, ChatColor.WHITE)), 40);
        }
        if (settings.announceRemaining.contains(alive.size()) && alive.size() > 0 && aliveSides().size() > 1) {
            ctx.broadcast(ChatColor.YELLOW + "[▶] " + alive.size() + " PLAYERS REMAIN!");
        }

        if (p != null && p.isOnline()) {
            World w = map.world();
            boolean inWorld = w != null && p.getWorld() == w;
            Location deathAt = p.getLocation();
            // no graves, no drops (spec: GUESS items vanish)
            p.getInventory().clear();
            skymart.button.clear(p);   // owner 2026-12-15: no Item Shop button for the eliminated
            p.setLevel(0);
            p.setExp(0);
            for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
            p.setFireTicks(0);
            p.setFallDistance(0);
            skymart.onDeath(p);
            if (!p.isDead()) heal(p);
            if (spectate && inWorld) {
                Location to = voidDeath || deathAt.getY() < map.minWorldY() ? map.overview() : deathAt.clone().add(0, 2, 0);
                makeSpectator(p, to);
                p.sendMessage("§e[▶] " + ChatColor.GRAY + "You are now spectating. " + (settings.skymart ? "Use /skymart to shop for your team." : ""));
            }
        }

        checkSideOut(side);
        updateSidebar();
        checkEnd();
    }

    /** The side has nobody left alive: it is out of this round (placement + "team eliminated" messages). */
    private void checkSideOut(String side) {
        if (side != null && !eliminatedSides.contains(side)) {
            boolean any = false;
            for (UUID u : sideMembers.getOrDefault(side, List.of())) if (alive.contains(u)) { any = true; break; }
            if (!any) {
                eliminatedSides.add(side);
                sidePlace.put(side, aliveSides().size() + 1);
                McmFx.teamEliminated(side, ctx);
                // MCC: "Your team was eliminated, you achieved 3rd Place!" to every member (endgame_chat frames)
                for (UUID u : sideMembers.getOrDefault(side, List.of())) {
                    Player tp = Bukkit.getPlayer(u);
                    if (tp != null) tp.sendMessage(ChatColor.AQUA + "[⚠] Your team was eliminated, you achieved " + ordinal(aliveSides().size() + 1) + " Place!");
                }
            }
        }
    }

    List<String> aliveSides() {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, List<UUID>> e : sideMembers.entrySet()) {
            for (UUID u : e.getValue()) if (alive.contains(u)) { out.add(e.getKey()); break; }
        }
        return out;
    }

    private void checkEnd() {
        if (state == State.COUNTDOWN || state == State.PREPARING) {
            if (aliveSides().size() < 2 && totalSides >= 2 && state == State.COUNTDOWN) { finishOnce("Not enough teams"); }
            return;
        }
        if (state != State.LIVE) return;
        int n = aliveSides().size();
        if (n == 0) endRound("Everyone was eliminated", false);
        else if (totalSides >= 2 && n == 1) endRound("Last team standing", false);
    }

    /** End of a round: pay survival + team placement, then either rebuild for the next round or finish the game. */
    private void endRound(String reason, boolean capOrTimeout) {
        if (ctx == null || state != State.LIVE) return;
        state = State.ROUND_END;
        if (tickTask != null) { tickTask.cancel(); tickTask = null; }
        if (damageTask != null) { damageTask.cancel(); damageTask = null; }
        if (particleTask != null) { particleTask.cancel(); particleTask = null; }
        if (heightTask != null) { heightTask.cancel(); heightTask = null; }
        hideHeightBar();
        List<String> remaining = rankSides(aliveSides());
        for (int i = 0; i < remaining.size(); i++) {
            int place = i + 1;
            if (i > 0 && compareSides(remaining.get(i - 1), remaining.get(i)) == 0) place = sidePlace.getOrDefault(remaining.get(i - 1), place);
            sidePlace.put(remaining.get(i), place);
        }
        String winner = remaining.isEmpty() ? null : remaining.get(0);
        List<UUID> survivors = new ArrayList<>();
        if (winner != null) for (UUID u : sideMembers.get(winner)) if (alive.contains(u)) survivors.add(u);

        if (roundScored) {
            if (!survivors.isEmpty() && settings.aliveAtEndCoins != 0) {
                double each = settings.aliveAtEndCoins / survivors.size();
                for (UUID u : survivors) award(u, each, "Sky Battle round survived");
            }
            for (String side : sideMembers.keySet()) {
                Integer place = sidePlace.get(side);
                if (place == null || settings.teamBonus.isEmpty()) continue;
                double pool = settings.teamBonusFor(place, sideMembers.size());   // owner 2026-12-15: MCC table stretched over the teams
                ctx.addTeamCoins(side, pool, "Sky Battle team placement (" + ordinal(place) + ")");
            }
        }

        try { fillResultRound(winner, survivors); } catch (RuntimeException ex) { plugin.getLogger().warning("Sky Battle: result detail failed: " + ex); }
        plugin.getLogger().info("[SBM] round " + round + " END (" + reason + ") winner=" + winner + " places=" + sidePlace + " scored=" + roundScored);
        String head = winner == null ? ChatColor.GRAY + "No winner" : ctx.sideLabel(winner) + ChatColor.GOLD + " wins the round!";
        boolean last = round >= settings.rounds;
        // MCC: cyan "The winner of this round is <team>!" (endgame_chat frames); the reason stays in the server log
        if (winner != null) ctx.broadcast(ChatColor.AQUA + "[▣] The winner of this round is " + ctx.sideLabel(winner) + ChatColor.AQUA + "!");
        else ctx.broadcast(ChatColor.GRAY + "[▣] Round " + round + " ended with no winner (" + reason + ").");
        // owner 2026-12-12: the round's top 5 team placements
        List<Map.Entry<String, Integer>> placed = new ArrayList<>(sidePlace.entrySet());
        placed.sort(Map.Entry.comparingByValue());
        List<String> pl = new ArrayList<>();
        for (int i = 0; i < Math.min(5, placed.size()); i++) pl.add("§f" + ordinal(placed.get(i).getValue()) + " " + ctx.sideLabel(placed.get(i).getKey()));
        if (!pl.isEmpty()) try { ctx.recapBlock("Round " + round + " team placements:", pl, true); } catch (Throwable ignored) { }
        List<Player> everyone = new ArrayList<>(ctx.participants());
        McmFx.title(everyone, ChatColor.GOLD + "" + ChatColor.BOLD + (last ? "Game Over!" : "Round Over!"), head, 5, 60, 15);
        for (Player p : McmFx.packSound(everyone, "mcc.victory.big_success", 0.5f, 1f)) McmFx.sound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1f);
        for (Player p : onlineOf(alive)) p.setInvulnerable(true);
        List<Player> winnerPlayers = new ArrayList<>();
        if (winner != null) for (UUID u : sideMembers.get(winner)) { Player p = Bukkit.getPlayer(u); if (p != null && alive.contains(u)) winnerPlayers.add(p); }
        if (!winnerPlayers.isEmpty()) {
            McmFx.celebrate(plugin, winnerPlayers, McmFx.colorOf(sideColour.getOrDefault(winner, ChatColor.GOLD)));
        }
        for (Map.Entry<UUID, String> e : sideOf.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) continue;
            Integer place = sidePlace.get(e.getValue());
            if (place != null && place == 1) p.sendMessage(ChatColor.AQUA + "[⚠] " + p.getName() + ", you achieved 1st Place!");
            if (last) p.sendMessage("§e[▶] " + ChatColor.YELLOW + "You eliminated " + totalKills.getOrDefault(e.getKey(), 0) + " opponents in total.");
        }
        updateSidebar();
        final int myToken = token;
        final int pause = last ? settings.endDelaySeconds : settings.roundEndSeconds;
        final int wait = Math.max(1, FastTest.secs(pause));
        ctx.setTimer(wait, wait, last ? McmGameContext.BACK_TO_HUB_IN : McmGameContext.NEXT_ROUND_IN);
        final int[] left = {wait};
        roundEndTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (myToken != token || ctx == null) { if (roundEndTask != null) roundEndTask.cancel(); return; }
            left[0]--;
            if (left[0] > 0) { ctx.setTimer(left[0], wait, last ? McmGameContext.BACK_TO_HUB_IN : McmGameContext.NEXT_ROUND_IN); return; }
            roundEndTask.cancel();
            roundEndTask = null;
            if (last) { state = State.ENDING; finishOnce("Sky Battle over"); }
            else nextRound();
        }, 20L, 20L);
    }

    private void nextRound() {
        plugin.getLogger().info("[SBM] rebuilding map for round " + (round + 1));
        // everyone spectates above the map while it is rebuilt
        Location ov = map.overview();
        for (Player p : ctx.participants()) { p.setInvulnerable(false); makeSpectator(p, ov); }
        alive.clear();
        resetBorder();
        ctx.setTimer(1, 1, McmGameContext.NEXT_ROUND_IN);
        if (!map.rotatesEachRound()) {
            ctx.broadcast(ChatColor.AQUA + "Rebuilding the map for round " + (round + 1) + "...");
            buildMap(token, false);
            return;
        }
        // owner 2026-12-09: every round is the next map of the rotation (Blizzard -> Coral -> Metro), not the same map 3 times
        state = State.PREPARING;
        final int myToken = token;
        final String layout = map.nextRoundLayout();
        final int fw = Math.max(1, wedgeCount);
        final long seed = settings.seed != 0 ? settings.seed : random.nextLong();
        ctx.broadcast(ChatColor.AQUA + "Round " + (round + 1) + ": building " + ChatColor.WHITE + currentMapTitle() + ChatColor.AQUA + "...");
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            MapModel m;
            try {
                m = map.generate(fw, seed, layout, plugin.getLogger());
            } catch (Throwable t) {
                plugin.getLogger().log(Level.SEVERE, "Sky Battle: map generation failed for round " + (round + 1), t);
                m = null;
            }
            final MapModel model = m;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (myToken != token || state != State.PREPARING || ctx == null) return;
                if (model != null) generated = model;
                else ctx.broadcast(ChatColor.RED + "Could not build " + layout + "; replaying the last map.");
                buildMap(myToken, model != null);
            });
        });
    }

    // ================================================================ admin testing hooks

    /** Ends the pre-round countdown or the pause between rounds. */
    public boolean skipWait() {
        if (ctx == null) return false;
        if (state == State.COUNTDOWN) { go(); return true; }
        if (state == State.ROUND_END && roundEndTask != null) {
            // collapse the pause: next tick of the timer fires immediately
            roundEndTask.cancel();
            roundEndTask = null;
            if (round >= settings.rounds) { state = State.ENDING; finishOnce("Sky Battle over"); } else nextRound();
            return true;
        }
        return false;
    }

    /** Ends the running round with no coins and moves on. */
    public boolean skipRound() {
        if (ctx == null || state != State.LIVE) return false;
        roundScored = false;
        endRound("Skipped by an admin", false);
        return true;
    }

    private int aliveCount(String side) {
        int n = 0;
        for (UUID u : sideMembers.getOrDefault(side, List.of())) if (alive.contains(u)) n++;
        return n;
    }

    private int sideKills(String side) {
        int n = 0;
        for (UUID u : sideMembers.getOrDefault(side, List.of())) n += kills.getOrDefault(u, 0);
        return n;
    }

    private int compareSides(String a, String b) {
        int r = Integer.compare(aliveCount(b), aliveCount(a));
        if (r != 0) return r;
        return Integer.compare(sideKills(b), sideKills(a));
    }

    private List<String> rankSides(List<String> sides) {
        List<String> out = new ArrayList<>(sides);
        out.sort(this::compareSides);
        return out;
    }

    // ================================================================ players, kit, barrels

    void preparePlayer(Player p) {
        p.setGameMode(GameMode.SURVIVAL);
        p.setInvulnerable(false);
        p.getInventory().clear();
        for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        heal(p);
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setExhaustion(0);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setLevel(0);
        p.setExp(0);
        p.setAllowFlight(false);
        p.setFlying(false);
    }

    ChatColor colourOfPlayer(UUID u) {
        String side = sideOf.get(u);
        return side == null ? ChatColor.WHITE : sideColour.getOrDefault(side, ChatColor.WHITE);
    }

    Material blockMaterial(UUID u) { return McmFx.concreteOf(colourOfPlayer(u)); }

    /** Start kit (spec section 2): wooden sword, leather boots, iron pickaxe Efficiency III, team concrete (owner 2026-12-15: no leggings, MCC sells Leather Pants for 30). */
    void giveKit(Player p) {
        skymart.applyKit(p);
    }

    /** Infinite blocks: put the team block stack back to 64 in that slot (next tick). */
    void refillBlocks(Player p, org.bukkit.inventory.EquipmentSlot hand) {
        Material mat = blockMaterial(p.getUniqueId());
        final int slot = hand == org.bukkit.inventory.EquipmentSlot.OFF_HAND ? 40 : p.getInventory().getHeldItemSlot();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline() || !alive.contains(p.getUniqueId())) return;
            ItemStack cur = p.getInventory().getItem(slot);
            if (cur == null || cur.getType().isAir() || cur.getType() == mat) p.getInventory().setItem(slot, new ItemStack(mat, 64));
        });
    }

    /**
     * owner 2026-12-01: a barrel can be looted ONCE and then vanishes; owner 2026-12-04: like MCC's "Team Barrel"
     * every living teammate of the opener gets loot. Coral and Metro got extra barrels so there is enough loot to go round.
     */
    void openBarrel(Player opener, Block barrel) {
        if (state != State.LIVE || !alive.contains(opener.getUniqueId())) return;
        String tier = loot.tierOf(barrel);
        if (tier == null) return;
        loot.forget(barrel);
        Location at = barrel.getLocation().add(0.5, 0.5, 0.5);
        barrel.setType(Material.AIR, false);
        // owner 2026-12-04 (MCC "Team Barrel"): every living teammate gets their own roll, wherever they are
        String side = sideOf.get(opener.getUniqueId());
        List<Player> team = new ArrayList<>();
        for (UUID id : alive) {
            Player m = Bukkit.getPlayer(id);
            if (m != null && m.isOnline() && (m.equals(opener) || (side != null && side.equals(sideOf.get(id))))) team.add(m);
        }
        if (!team.contains(opener)) team.add(opener);
        for (Player m : team) {
            for (ItemStack it : loot.roll(tier, random)) {
                Map<Integer, ItemStack> left = m.getInventory().addItem(it.clone());
                for (ItemStack rest : left.values()) m.getWorld().dropItemNaturally(m.getLocation(), rest);
            }
            if (m.equals(opener)) m.sendMessage("§e[▶] " + ChatColor.GOLD + "You opened a Team Barrel! " + ChatColor.GRAY + "Your team got loot too.");
            else {
                m.sendMessage("§e[▶] " + ChatColor.GOLD + "You received loot from a Team Barrel opened by " + ChatColor.WHITE + opener.getName() + ChatColor.GOLD + "!");
                McmFx.sound(m, Sound.ENTITY_ITEM_PICKUP, 1f, 1.2f);
            }
        }
        opener.getWorld().spawnParticle(org.bukkit.Particle.CLOUD, at, 12, 0.3, 0.3, 0.3, 0.02);
        opener.getWorld().playSound(at, Sound.BLOCK_BARREL_OPEN, 1f, 1f);
        McmFx.sound(opener, Sound.ENTITY_ITEM_PICKUP, 1f, 1.2f);
    }

    private static void heal(Player p) {
        AttributeInstance max = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        p.setHealth(max == null ? 20 : max.getValue());
    }

    void makeSpectator(Player p, Location to) {
        p.getInventory().clear();
        p.setGameMode(GameMode.SPECTATOR);
        if (to != null && to.getWorld() != null) p.teleport(to);
    }

    private void resetPlayersInWorld() {
        World w = map.world();
        if (w == null) return;
        for (Player p : new ArrayList<>(w.getPlayers())) {
            p.getInventory().clear();
            for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
            p.setInvulnerable(false);
            p.setFireTicks(0);
            p.setFallDistance(0);
            skymart.onDeath(p);
            heal(p);
            p.setFoodLevel(20);
            p.setLevel(0);
            p.setExp(0);
            p.setGameMode(GameMode.SURVIVAL);
        }
    }

    /**
     * owner 2026-12-15: a team member who joins (or is put on a team) while Sky Battle runs gets to PLAY: during the
     * pre-round countdown he spawns on his team's island with the kit right away; once the fight is on (no mid-fight
     * drop-ins) he spectates and plays from the next round. In the last round there is no next round: return false so
     * the core makes him a non-participant spectator (his team keeps its short-team boost).
     */
    @Override
    public boolean onLateJoin(Player player, McmGameContext context) {
        if (state == State.IDLE || state == State.ENDING || ctx == null) return false;
        UUID u = player.getUniqueId();
        String side = null;
        try { side = McmFx.sideKeyOf(context, player); } catch (RuntimeException ignored) { }
        boolean member = sideOf.containsKey(u);
        if (!member && (side == null || !context.participants().contains(player))) {
            // not on a team: plain spectator (old behaviour)
            if (state == State.PREPARING || map.world() == null || map.model() == null) return false;
            player.getInventory().clear();
            makeSpectator(player, map.overview());
            player.sendMessage("§e[▶] " + ChatColor.GRAY + "Sky Battle is running - you are spectating.");
            return true;
        }
        boolean nextRoundExists = round < settings.rounds || state == State.PREPARING || round == 0;
        boolean canJoinNow = state == State.COUNTDOWN || state == State.PREPARING;
        if (!canJoinNow && !nextRoundExists) {
            plugin.getLogger().info("[SBM] late join: " + player.getName() + " - last round running, sits out");
            if (member) {   // owner 2026-12-15: a returning member keeps watching, as before
                if (map.world() == null || map.model() == null) return false;
                player.getInventory().clear();
                makeSpectator(player, map.overview());
                player.sendMessage("§e[▶] " + ChatColor.GRAY + "This is the last round - you are spectating.");
                return true;
            }
            return false;
        }
        if (!member) {
            addToSide(u, side == null ? "SOLO:" + u : side);
            names.put(u, player.getName());
            totalPlayers++;
        } else if (side != null && !side.equals(sideOf.get(u))) {
            moveSide(u, sideOf.get(u), side);
        }
        if (state == State.COUNTDOWN && map.model() != null && !alive.contains(u)) {
            // the fight has not started: spawn on the team's island now
            alive.add(u);
            roundPlayers++;
            String s = sideOf.get(u);
            if (s != null && eliminatedSides.remove(s)) sidePlace.remove(s);   // quit in the countdown and came back
            preparePlayer(player);
            player.teleport(spawnFor(sideOf.get(u)));
            giveKit(player);
            updateSidebar();
            player.sendMessage("§a[▶] You're in! " + ChatColor.GRAY + "You play this round with your team.");
            plugin.getLogger().info("[SBM] late join: " + player.getName() + " plays round " + round + " (" + sideOf.get(u) + ")");
            return true;
        }
        if (state == State.PREPARING) {
            // the map is being built: beginRound() puts him on his island with everybody else
            if (map.world() != null && map.model() != null) makeSpectator(player, map.overview());
            player.sendMessage("§a[▶] You're in! " + ChatColor.GRAY + "You play from the next round.");
            plugin.getLogger().info("[SBM] late join: " + player.getName() + " queued for the next round (map building)");
            return true;
        }
        if (alive.contains(u)) return true;   // still playing (should not happen: quitters are eliminated)
        if (map.world() != null && map.model() != null) { player.getInventory().clear(); makeSpectator(player, map.overview()); }
        player.sendMessage("§a[▶] You're in! " + ChatColor.GRAY + "You play from round " + (round + 1) + " - spectating until then.");
        plugin.getLogger().info("[SBM] late join: " + player.getName() + " queued for round " + (round + 1));
        return true;
    }

    /**
     * owner 2026-12-15: an admin moved a player to another team mid-game: he plays for the new team at once (sides,
     * Team Barrel, glow, Skymart wallet and kit colours follow sideOf). Before the fight he is moved to the new team's
     * island; in the fight he keeps fighting where he stands for the new team, unless the new team is already out of
     * this round (then he spectates and plays for it from the next round). If he was the last one alive on his old
     * team, that team is eliminated like on a death.
     */
    @Override
    public boolean onTeamChange(Player p, String oldSideKey, String newSideKey, McmGameContext context) {
        if (state == State.IDLE || ctx == null || newSideKey == null) return false;
        UUID u = p.getUniqueId();
        String old = sideOf.get(u);
        if (old == null) {
            if (!context.participants().contains(p)) return true;
            addToSide(u, newSideKey);
            names.put(u, p.getName());
            totalPlayers++;
            return true;
        }
        if (old.equals(newSideKey)) return true;
        ChatColor oldColour = colourOfPlayer(u);
        boolean newTeamAlive = !eliminatedSides.contains(newSideKey) && aliveCount(newSideKey) > 0;
        moveSide(u, old, newSideKey);
        plugin.getLogger().info("[SBM] team change: " + p.getName() + " " + old + " -> " + newSideKey + " (state " + state + ")");
        if (!alive.contains(u)) return true;   // spectating / between rounds: he plays for the new team next round
        try {
            if (state == State.COUNTDOWN && map.model() != null) {
                p.teleport(spawnFor(newSideKey));
                giveKit(p);
                p.sendMessage(ChatColor.AQUA + "[▶] You were moved to " + ctx.sideLabel(newSideKey) + ChatColor.AQUA + " - you start on their island.");
            } else if (state == State.LIVE && !newTeamAlive) {
                // the new team is already out of this round: he sits out the rest of it (no coins, no death)
                alive.remove(u);
                p.getInventory().clear();
                makeSpectator(p, map.overview());
                p.sendMessage(ChatColor.AQUA + "[▶] You were moved to " + ctx.sideLabel(newSideKey) + ChatColor.AQUA + " - they are out of this round; you play with them from the next round.");
            } else {
                recolourKit(p, oldColour);
                p.sendMessage(ChatColor.AQUA + "[▶] You were moved to " + ctx.sideLabel(newSideKey) + ChatColor.AQUA + " - you now fight for them.");
            }
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Sky Battle: team change of " + p.getName() + " failed: " + ex);
        }
        if (state == State.LIVE) {
            checkSideOut(old);
            updateSidebar();
            checkEnd();
        } else if (state == State.COUNTDOWN) {
            updateSidebar();
        }
        return true;
    }

    /** owner 2026-12-15: add a player to a side (creating it with an island + colour if this game has not seen it). */
    private void addToSide(UUID u, String side) {
        if (!sideMembers.containsKey(side)) {
            sideMembers.put(side, new ArrayList<>());
            sideWedge.put(side, (sideMembers.size() - 1) % Math.max(1, wedgeCount));
            ChatColor c = side.startsWith("TEAM:") && ctx != null ? ctx.teamColor(side.substring(5)) : SOLO_COLOURS[sideMembers.size() % SOLO_COLOURS.length];
            sideColour.put(side, c == null ? ChatColor.WHITE : c);
            totalSides++;
        }
        List<UUID> list = sideMembers.get(side);
        if (!list.contains(u)) list.add(u);
        sideOf.put(u, side);
    }

    /** owner 2026-12-15: move a player's entry from one side list to another. */
    private void moveSide(UUID u, String from, String to) {
        if (from != null) { List<UUID> l = sideMembers.get(from); if (l != null) l.remove(u); }
        addToSide(u, to);
    }

    /** owner 2026-12-15: a spawn point on the side's island (centre of the map if it has none). */
    private Location spawnFor(String side) {
        MapModel m = map.model();
        int wedge = sideWedge.getOrDefault(side, 0);
        List<MapModel.Spawn> spawns = m == null ? List.of() : m.spawnsFor(wedge);
        if (spawns.isEmpty()) return map.castleCentre();
        MapModel.Spawn s = spawns.get(random.nextInt(spawns.size()));
        Location to = map.toWorld(s.x(), s.y(), s.z());
        to.setYaw(s.yaw());
        return to;
    }

    /** owner 2026-12-15: a moved player's leather armour and team blocks take the new team's colour. */
    private void recolourKit(Player p, ChatColor oldColour) {
        Material oldMat = McmFx.concreteOf(oldColour == null ? ChatColor.WHITE : oldColour);
        Material newMat = blockMaterial(p.getUniqueId());
        org.bukkit.Color newCol = McmFx.colorOf(colourOfPlayer(p.getUniqueId()));
        var inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it == null) continue;
            if (it.getType() == oldMat && oldMat != newMat) inv.setItem(i, new ItemStack(newMat, it.getAmount()));
            else if (it.getItemMeta() instanceof org.bukkit.inventory.meta.LeatherArmorMeta lm) { lm.setColor(newCol); it.setItemMeta(lm); }
        }
    }

    // ================================================================ helpers

    String coloured(UUID u) {
        return colourOfPlayer(u) + names.getOrDefault(u, "?");
    }

    static List<Player> onlineOf(Collection<UUID> ids) {
        List<Player> out = new ArrayList<>();
        for (UUID u : ids) { Player p = Bukkit.getPlayer(u); if (p != null) out.add(p); }
        return out;
    }

    static String ordinal(int n) {
        int m = n % 100;
        String suf = (m >= 11 && m <= 13) ? "th" : switch (n % 10) { case 1 -> "st"; case 2 -> "nd"; case 3 -> "rd"; default -> "th"; };
        return n + suf;
    }

    static String fmt(int secs) {
        secs = Math.max(0, secs);
        return (secs / 60) + ":" + String.format(Locale.ROOT, "%02d", secs % 60);
    }

    // ---------------------------------------------------------------- admin helpers

    /** /sbm build: generate + place a map outside a game for inspection. */
    void adminBuild(Player admin, int wedges, long seed) {
        if (state != State.IDLE) { admin.sendMessage(ChatColor.RED + "A game is running."); return; }
        Settings s = loadSettings();
        World w = map.ensureWorld();
        if (w == null) { admin.sendMessage(ChatColor.RED + "World missing."); return; }
        long sd = seed != 0 ? seed : random.nextLong();
        admin.sendMessage(ChatColor.GRAY + "Generating " + wedges + " teams, seed " + sd + "...");
        MapModel m = map.generate(wedges, sd, plugin.getLogger());
        Map<Integer, ChatColor> cols = new HashMap<>();
        for (int i = 0; i < wedges; i++) cols.put(i, SOLO_COLOURS[i % SOLO_COLOURS.length]);
        UUID id = admin.getUniqueId();
        map.build(m, s, random, cols, p -> {
            Player a = Bukkit.getPlayer(id);
            if (a != null) McmFx.actionBar(a, ChatColor.AQUA + "Building... " + (int) Math.round(p * 100) + "%");
        }, () -> {
            Player a = Bukkit.getPlayer(id);
            if (a == null) return;
            a.sendMessage(ChatColor.GREEN + "Built map in " + map.generateMs() + " ms: " + m.blocks.size() + " blocks, barrels " + map.chestCounts()
                    + ", spawns " + m.spawns.size() + ", y " + m.minY + ".." + m.maxY + ", radius " + m.mapRadius + ". /sbm tp to visit, /sbm clear to wipe.");
        });
    }
}
