package com.mcm.games.battlebox;

import com.mcm.api.McmBuild;
import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import com.mcm.games.battlebox.arena.ArenaGeo;
import com.mcm.games.battlebox.arena.ArenaTheme;
import com.mcm.games.battlebox.arena.Grid;
import com.mcm.games.battlebox.arena.HoldingArea;
import com.mcm.games.battlebox.arena.Themes;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Difficulty;
import org.bukkit.DyeColor;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

/**
 * Battle Box v2. Sides play a round robin; every round each pair gets its own freshly generated arena copy
 * (all copies share the round's theme). Kit select (menu) behind glass gates, a one-life fight (no time limit by
 * default; config fight-seconds > 0 sets one), and a
 * short results phase. Win by filling the 3x3 centre with your team's blocks, or by having more centre blocks
 * at time-out.
 */
public final class BattleBoxGame implements McmGame {
    static final String WORLD_NAME = "mcc_battlebox";

    static final int ARENA_Y = 64;
    static final int ARENA_SPACING = 100;
    static final int HOLD_X = -200, HOLD_Y = 110, HOLD_Z = 0;
    static final int ADMIN_X = 0, ADMIN_Z = -400;

    private static final int INTRO_SECONDS = 10;
    private static final int PRACTICE_ROUNDS = 3;
    private static final int MIN_ROUNDS = 3;

    // MCC coins (base x1.0, config coins.*; the core applies the event multiplier). See game-plugins/COINS.md.
    int killCoins = 15;      // MCC: per personal elimination
    int winCoins = 160;      // MCC: team pool for capturing / holding the most centre (40 each in a team of 4)
    int drawCoins = 60;      // MCC: team pool to both teams on a draw (15 each)
    int byeCoins = 80;       // OURS: MCC has no byes (10 teams, round robin); with an odd team count a bye pays half a round win
    /**
     * owner 2026-12-15 (one coin system at every player count, game-plugins/COINS.md "Scaling"): MCC plays 9 rounds (10 teams,
     * round robin). Our round robin has teams - 1 rounds (7 with 8 teams), so every per-round value is x 9 / rounds played and
     * the game pays MCC's total at any team count. 0 = off.
     */
    int roundsRef = 0;
    private static final long ASSIST_WINDOW_MS = 10_000;

    enum Phase { IDLE, INTRO, BUILDING, KIT, FIGHT, END }

    private final BattleBoxPlugin plugin;
    final Abilities abilities;

    private McmGameContext ctx;
    private World world;
    private Phase phase = Phase.IDLE;
    private boolean running;
    private boolean finished;

    private BukkitTask secondTask, fastTask;
    private McmBuild.BuildQueue queue;
    private McmBuild.BuildQueue adminQueue;
    private int buildToken;
    private int gameToken;
    private boolean buildDone;
    private final Map<Integer, int[]> slotBounds = new HashMap<>();

    // config (read at start)
    private boolean woolMode;
    private boolean rotate;
    private boolean preferImported;
    private String forceTheme;
    private int firstKitSeconds, kitSeconds, fightSeconds, endSeconds, maxRounds;
    /** Seconds since the gates opened (shown instead of a countdown when there is no fight time limit). */
    private int fightElapsed;
    private ArenaGeo geo = new ArenaGeo();

    private final List<Side> sides = new ArrayList<>();
    private final List<List<Side[]>> schedule = new ArrayList<>();
    private final List<Match> matches = new ArrayList<>();
    private final List<Side> byes = new ArrayList<>();
    private final Set<UUID> roster = new HashSet<>();
    /** Players who joined (or came back) after this round's kit phase began: they watch the round, play from the next. */
    private final Set<UUID> watching = new HashSet<>();
    /** The match whose arena a watcher without a place in it stays in. */
    private final Map<UUID, Match> watchMatch = new HashMap<>();
    /** Late team members who join their side's member list when the next round is prepared. */
    private final Map<UUID, Side> pendingSide = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();
    private final Map<UUID, Match> matchOf = new HashMap<>();
    private final Map<UUID, Kit> kitChoice = new HashMap<>();
    private final Map<UUID, Integer> kills = new HashMap<>();
    /** owner 2026-12-12: each team's wins / losses / draws ({w, l, d}) for the end-of-game recap, keyed by coloured label. */
    private final Map<String, int[]> teamRecord = new LinkedHashMap<>();
    private final Map<UUID, UUID> lastAttacker = new HashMap<>();
    private final Map<UUID, Long> lastAttackTime = new HashMap<>();
    /** How many matches each player has sat out so far (fair bench rotation). */
    private final Map<UUID, Integer> benchCount = new HashMap<>();
    /** owner 2026-12-15: base coins each player earned in this round's match (kills + pool), for the bench share. */
    private final Map<UUID, Double> matchBase = new HashMap<>();
    private boolean benchUneven = true;

    private int round;
    private int totalRounds;
    private int secondsLeft;
    private int phaseTotal;
    private ArenaTheme theme;
    private ArenaTheme fixedTheme;
    private ArenaTheme adminTheme;
    private String lastThemeId;
    private String adminNextTheme;   // /mcm map: theme for the next round (one-shot)
    private final Random random = new Random();

    BattleBoxGame(BattleBoxPlugin plugin) {
        this.plugin = plugin;
        this.abilities = new Abilities(plugin, this);
        this.teamGlow = new TeamGlow(plugin, this::players,
                p -> { Match m = matchOf.get(p.getUniqueId()); Side s = m == null ? null : m.sideOf(p.getUniqueId());
                       return s == null ? null : "BB:" + s.label; },
                p -> { Match m = matchOf.get(p.getUniqueId());
                       return (phase == Phase.KIT || phase == Phase.FIGHT) && m != null && !m.done && m.alive.contains(p.getUniqueId()); });
    }

    /** Owner 2026-12-07: living teammates glow for each other (per viewer, config team-glow). */
    private final TeamGlow teamGlow;

    @Override public String id() { return "battlebox"; }
    @Override public String displayName() { return "Battle Box"; }
    @Override public Material icon() { return Material.YELLOW_CONCRETE; }
    @Override public String description() { return "Side vs side: fill the 3x3 centre with your team's blocks."; }
    @Override public boolean useCoreScoreboard() { return true; }

    // =====================================================================
    // lifecycle
    // =====================================================================

    private void readConfig() {
        var c = plugin.getConfig();
        woolMode = "wool".equalsIgnoreCase(c.getString("centre-block", "concrete"));
        Gear.centreToolEfficiency = Math.max(0, Math.min(5, c.getInt("centre-tool-efficiency", 0)));
        rotate = c.getBoolean("rotate-maps-each-round", true);
        preferImported = c.getBoolean("prefer-imported-maps", true);
        forceTheme = c.getString("force-theme", "");
        firstKitSeconds = Math.max(5, c.getInt("first-kit-seconds", 20));
        kitSeconds = Math.max(5, c.getInt("kit-seconds", 15));
        // 0 (default) = no time limit: a round ends only when a side fills the centre, every match is decided
        // (both sides out, or the practice side is out) or an admin skips it. > 0 = limit in seconds (min 15).
        int fs = c.getInt("fight-seconds", 0);
        fightSeconds = fs <= 0 ? 0 : Math.max(15, fs);
        KitMenu.timeLimit = fightSeconds > 0;
        endSeconds = Math.max(3, c.getInt("end-seconds", 5));
        maxRounds = Math.max(1, Math.min(15, c.getInt("max-rounds", 9)));
        killCoins = Math.max(0, c.getInt("coins.elimination", 15));
        winCoins = Math.max(0, c.getInt("coins.round-win", 160));
        drawCoins = Math.max(0, c.getInt("coins.draw", 60));
        byeCoins = Math.max(0, c.getInt("coins.bye", winCoins / 2));   // default: half a round win (the expected win of an even match)
        roundsRef = Math.max(0, c.getInt("coins.rounds-reference", 0));
        benchUneven = c.getBoolean("bench-uneven-teams", true);
        geo = new ArenaGeo();
    }

    @Override
    public void start(McmGameContext context) {
        if (running) stop();
        this.ctx = context;
        this.finished = false;
        this.gameToken++;
        clearState();
        resultRounds.clear();
        curResultRound = null;
        readConfig();

        world = ensureWorld();
        if (world == null) {
            McmGameContext c = ctx;
            ctx = null;
            finished = true;
            c.broadcast(ChatColor.RED + "Battle Box could not create its world.");
            c.finish("Battle Box world failed to load");
            return;
        }
        running = true;
        queue = new McmBuild.BuildQueue(plugin);

        for (Player p : players()) {
            roster.add(p.getUniqueId());
            names.put(p.getUniqueId(), p.getName());
        }
        buildSides();
        buildSchedule();

        // holding area (small, built synchronously so players can be teleported right away)
        McmBuild.BuildQueue hq = new McmBuild.BuildQueue(plugin);
        ArenaPlacer.enqueue(hq, world, HOLD_X, HOLD_Y, HOLD_Z, HoldingArea.generate(), plugin.getLogger());
        hq.flush();
        removeEntities();
        for (Player p : players()) {
            prep(p, GameMode.ADVENTURE);
            p.teleport(holdSpawn());
        }

        phase = Phase.INTRO;
        secondsLeft = phaseTotal = FastTest.secs(INTRO_SECONDS);
        if (totalRounds > 0) prepareRound();
        intro();
        ctx.setTimer(secondsLeft, phaseTotal, barLabel());
        updateHud();
        secondTask = Bukkit.getScheduler().runTaskTimer(plugin, this::secondTick, 20L, 20L);
        fastTask = Bukkit.getScheduler().runTaskTimer(plugin, this::fastTick, 5L, 5L);
        teamGlow.start();
    }

    @Override
    public void stop() {
        cancelTasks();
        gameToken++;
        boolean wasRunning = running;
        running = false;
        phase = Phase.IDLE;
        unpairAll();
        if (wasRunning) {
            if (ctx != null) for (Player p : players()) cleanPlayer(p);
            removeEntities();
        }
        ctx = null;
        clearState();
    }

    private void finishGame(String reason) {
        if (finished || ctx == null) return;
        finished = true;
        McmGameContext c = ctx;
        publishResultDetail();
        List<Map.Entry<UUID, Integer>> top = new ArrayList<>(kills.entrySet());
        top.sort((x, y) -> y.getValue() - x.getValue());
        c.broadcast(ChatColor.GOLD + "" + ChatColor.BOLD + "Battle Box" + ChatColor.YELLOW + " is over! Top fighters:");
        for (int i = 0; i < Math.min(3, top.size()); i++) {
            Map.Entry<UUID, Integer> e = top.get(i);
            c.broadcast(ChatColor.GRAY + " #" + (i + 1) + " " + ChatColor.WHITE + names.getOrDefault(e.getKey(), "?")
                    + ChatColor.GRAY + " - " + ChatColor.YELLOW + e.getValue() + " eliminations");
        }
        // owner 2026-12-12 (results site Team stats): every team's wins / losses / draws in the end-of-game recap
        if (!teamRecord.isEmpty()) {
            List<Map.Entry<String, int[]>> rec = new ArrayList<>(teamRecord.entrySet());
            rec.sort((x, y) -> x.getValue()[0] != y.getValue()[0] ? y.getValue()[0] - x.getValue()[0] : x.getValue()[1] - y.getValue()[1]);
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < rec.size(); i++) {
                int[] r = rec.get(i).getValue();
                lines.add("§f" + (i + 1) + ". " + rec.get(i).getKey() + " §7- §a" + r[0] + "W §c" + r[1] + "L §e" + r[2] + "D");
            }
            try { c.recapBlock("Team results (wins / losses / draws):", lines, false); } catch (Throwable ignored) { }
        }
        cancelTasks();
        running = false;
        phase = Phase.IDLE;
        unpairAll();
        for (Player p : players()) cleanPlayer(p);
        removeEntities();
        ctx = null;
        clearState();
        c.finish(reason);
    }

    private void clearState() {
        sides.clear();
        schedule.clear();
        matches.clear();
        byes.clear();
        roster.clear();
        watching.clear();
        watchMatch.clear();
        pendingSide.clear();
        names.clear();
        matchOf.clear();
        kitChoice.clear();
        kills.clear();
        teamRecord.clear();
        lastAttacker.clear();
        lastAttackTime.clear();
        benchCount.clear();
        round = 0;
        totalRounds = 0;
        theme = null;
        fixedTheme = null;
        lastThemeId = null;
        adminNextTheme = null;
        buildDone = false;
    }

    private void cancelTasks() {
        cancel(secondTask);
        cancel(fastTask);
        secondTask = fastTask = null;
        teamGlow.stop();
        buildToken++;
        if (queue != null) { queue.cancel(); queue = null; }
        abilities.cancelAll();
    }

    private static void cancel(BukkitTask t) {
        if (t != null) { try { t.cancel(); } catch (Throwable ignored) { } }
    }

    World ensureWorld() {
        World w = Bukkit.getWorld(WORLD_NAME);
        if (w == null) {
            try {
                w = new WorldCreator(WORLD_NAME).generator(new VoidGenerator()).environment(World.Environment.NORMAL)
                        .generateStructures(false).createWorld();
            } catch (Throwable t) {
                plugin.getLogger().severe("Could not create world " + WORLD_NAME + ": " + t);
                return null;
            }
        }
        if (w == null) return null;
        w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        w.setGameRule(GameRule.KEEP_INVENTORY, true);
        w.setGameRule(GameRule.FALL_DAMAGE, false);
        w.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
        w.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        w.setGameRule(GameRule.SHOW_DEATH_MESSAGES, false);
        w.setGameRule(GameRule.DO_TILE_DROPS, false);
        w.setGameRule(GameRule.DO_ENTITY_DROPS, false);
        w.setGameRule(GameRule.DO_FIRE_TICK, false);
        w.setGameRule(GameRule.MOB_GRIEFING, false);
        w.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
        w.setGameRule(GameRule.DO_INSOMNIA, false);
        w.setGameRule(GameRule.DO_PATROL_SPAWNING, false);
        w.setGameRule(GameRule.DO_TRADER_SPAWNING, false);
        w.setGameRule(GameRule.DO_WARDEN_SPAWNING, false);
        w.setGameRule(GameRule.SPAWN_RADIUS, 0);
        w.setGameRule(GameRule.NATURAL_REGENERATION, true);
        w.setTime(6000);
        w.setStorm(false);
        w.setThundering(false);
        w.setDifficulty(Difficulty.NORMAL);
        w.setPVP(true);
        w.setAutoSave(false);
        w.setSpawnLocation(HOLD_X, HOLD_Y + 1, HOLD_Z);
        return w;
    }

    // =====================================================================
    // sides and schedule
    // =====================================================================

    private static final DyeColor[] SQUAD_COLOURS = {
            DyeColor.RED, DyeColor.BLUE, DyeColor.LIME, DyeColor.ORANGE, DyeColor.PURPLE, DyeColor.CYAN,
            DyeColor.PINK, DyeColor.YELLOW, DyeColor.LIGHT_BLUE, DyeColor.GREEN, DyeColor.MAGENTA, DyeColor.BROWN,
            DyeColor.LIGHT_GRAY, DyeColor.GRAY, DyeColor.BLACK
    };

    private void buildSides() {
        Map<String, List<Player>> raw = ctx.sides();
        Set<DyeColor> used = EnumSet.noneOf(DyeColor.class);
        List<Player> solos = new ArrayList<>();
        List<String> pendingKeys = new ArrayList<>();
        List<List<UUID>> pendingMembers = new ArrayList<>();
        for (Map.Entry<String, List<Player>> e : new ArrayList<>(raw.entrySet())) {
            List<Player> list = e.getValue() == null ? List.of() : new ArrayList<>(e.getValue());
            if (list.isEmpty()) continue;
            String key = e.getKey();
            if (key != null && key.startsWith("TEAM:")) {
                String team = key.substring(5);
                DyeColor dye = Side.dyeForTeam(team);
                List<UUID> ids = new ArrayList<>();
                for (Player p : list) ids.add(p.getUniqueId());
                if (dye == null || dye == DyeColor.WHITE || used.contains(dye)) {
                    pendingKeys.add(key);
                    pendingMembers.add(ids);
                    continue;
                }
                used.add(dye);
                ChatColor chat = ctx.teamColor(team);
                Side s = new Side(ctx.sideLabel(key), chat == null ? Side.chatFor(dye) : chat, dye, false);
                s.teamKey = key;
                s.members.addAll(ids);
                sides.add(s);
            } else {
                solos.addAll(list);
            }
        }
        for (int i = 0; i < pendingKeys.size(); i++) {
            DyeColor dye = nextColour(used);
            Side s = new Side(ctx.sideLabel(pendingKeys.get(i)), Side.chatFor(dye), dye, false);
            s.teamKey = pendingKeys.get(i);
            s.members.addAll(pendingMembers.get(i));
            sides.add(s);
        }
        if (!solos.isEmpty()) {
            // squads with a target size of 4; at least two squads when there is no tournament team
            int n = solos.size();
            int groups = Math.max((n + 3) / 4, (sides.isEmpty() && n >= 2) ? 2 : 1);
            Collections.shuffle(solos, random);
            List<List<Player>> grouped = new ArrayList<>();
            for (int g = 0; g < groups; g++) grouped.add(new ArrayList<>());
            for (int i = 0; i < n; i++) grouped.get(i % groups).add(solos.get(i));
            for (List<Player> g : grouped) {
                if (g.isEmpty()) continue;
                DyeColor dye = nextColour(used);
                ChatColor chat = Side.chatFor(dye);
                String label = g.size() == 1 ? chat + g.get(0).getName() : chat + Side.niceName(dye) + " Squad";
                Side s = new Side(label, chat, dye, false);
                for (Player p : g) s.members.add(p.getUniqueId());
                sides.add(s);
            }
        }
        if (sides.size() == 1 && sides.get(0).members.size() >= 2) {
            // everyone on one team: split it so there is someone to fight
            Side only = sides.get(0);
            DyeColor dyeB = nextColour(used);
            Side a = new Side(only.label + " A", only.chat, only.dye, false);
            Side b = new Side(Side.chatFor(dyeB) + ChatColor.stripColor(only.label) + " B", Side.chatFor(dyeB), dyeB, false);
            a.teamKey = b.teamKey = only.teamKey;
            List<UUID> m = new ArrayList<>(only.members);
            Collections.shuffle(m, random);
            for (int i = 0; i < m.size(); i++) (i % 2 == 0 ? a : b).members.add(m.get(i));
            sides.clear();
            sides.add(a);
            sides.add(b);
        }
    }

    private DyeColor nextColour(Set<DyeColor> used) {
        for (DyeColor c : SQUAD_COLOURS) if (!used.contains(c)) { used.add(c); return c; }
        return SQUAD_COLOURS[random.nextInt(SQUAD_COLOURS.length)];
    }

    private void buildSchedule() {
        schedule.clear();
        if (sides.isEmpty()) { totalRounds = 0; return; }
        if (sides.size() == 1) {
            Side dummy = new Side(ChatColor.GRAY + "Practice Dummy", ChatColor.GRAY,
                    sides.get(0).dye == DyeColor.BLUE ? DyeColor.RED : DyeColor.BLUE, true);
            for (int r = 0; r < PRACTICE_ROUNDS; r++) {
                List<Side[]> pairs = new ArrayList<>();
                pairs.add(new Side[]{sides.get(0), dummy});
                schedule.add(pairs);
            }
        } else {
            List<Side> list = new ArrayList<>(sides);
            Collections.shuffle(list, random);
            if (list.size() % 2 == 1) {
                plugin.getLogger().warning("Battle Box: " + list.size() + " sides is an odd number (an event normally has an even"
                        + " number of teams); one side gets a bye each round.");
                list.add(null); // bye slot
            }
            int n = list.size();
            int want = Math.min(maxRounds, Math.max(n - 1, MIN_ROUNDS));
            for (int r = 0; r < want; r++) {
                List<Side[]> pairs = new ArrayList<>();
                for (int i = 0; i < n / 2; i++) {
                    Side x = list.get(i), y = list.get(n - 1 - i);
                    pairs.add(r % 2 == 0 ? new Side[]{x, y} : new Side[]{y, x});
                }
                schedule.add(pairs);
                Side last = list.remove(n - 1);   // circle method: keep the first, rotate the rest
                list.add(1, last);
            }
        }
        totalRounds = schedule.size();
    }

    // =====================================================================
    // admin testing hooks (/mcm skipwait | skip | map); no @Override so older cores still load this jar
    // =====================================================================

    /** End the intro, kit selection or round-results wait now. */
    public boolean skipWait() {
        if (!running || ctx == null) return false;
        if (phase != Phase.INTRO && phase != Phase.KIT && phase != Phase.END) return false;
        secondsLeft = 1;
        secondTick();   // same transition as the timer running out
        return true;
    }

    /** End the current round now with no points for it, then go on to the next round (or finish after the last). */
    public boolean skipRound() {
        if (!running || ctx == null) return false;
        if (phase != Phase.KIT && phase != Phase.FIGHT && phase != Phase.END) return false;
        if (phase != Phase.END) {
            for (Match m : matches) {
                if (m.done) continue;
                m.done = true;          // no winner, no points
                m.result = "skipped by admin";
            }
            ctx.broadcast(ChatColor.GRAY + "Round " + (round + 1) + " was skipped by an admin (no coins).");
            phase = Phase.END;
            fillRoundResult();
        }
        secondsLeft = 1;
        secondTick();   // the normal END -> next round / finish path
        return true;
    }

    public List<String> maps() { return Themes.ids(); }

    public boolean forceNextMap(String id) {
        ArenaTheme t = Themes.byId(id);
        if (t == null) return false;
        adminNextTheme = t.id();
        return true;
    }

    // =====================================================================
    // round flow
    // =====================================================================

    private ArenaTheme pickTheme() {
        if (adminNextTheme != null) {
            ArenaTheme a = Themes.byId(adminNextTheme);
            adminNextTheme = null;
            if (a != null) return a;
        }
        ArenaTheme forced = Themes.byId(forceTheme);
        if (forced != null && forceTheme != null && !forceTheme.isBlank()) return forced;
        List<ArenaTheme> imported = Themes.imported();
        List<ArenaTheme> all = (preferImported && !imported.isEmpty()) ? imported : Themes.all();
        if (!rotate) {
            if (fixedTheme == null) fixedTheme = all.get(random.nextInt(all.size()));
            return fixedTheme;
        }
        List<ArenaTheme> pool = new ArrayList<>();
        for (ArenaTheme t : all) if (!t.id().equals(lastThemeId)) pool.add(t);
        if (pool.isEmpty()) pool = all;
        return pool.get(random.nextInt(pool.size()));
    }

    // ------------------------------------------------------------ map pickups (owner 2026-12-12)
    // MCC (Courtyard official still, Canal notes): a floating "Potion of Harming" on the left and the right side of the
    // arena, level with the centre so neither team is closer. One each per round; the first player to touch it keeps it.
    private final Map<Integer, List<org.bukkit.entity.Item>> pickups = new HashMap<>();
    private org.bukkit.NamespacedKey pickupKey;

    boolean isMapPickup(org.bukkit.entity.Item it) {
        return pickupKey != null && it.getPersistentDataContainer().has(pickupKey, org.bukkit.persistence.PersistentDataType.BYTE);
    }

    private void clearPickups(Match m) {
        List<org.bukkit.entity.Item> l = pickups.remove(m.arena);
        if (l != null) for (org.bukkit.entity.Item it : l) if (it.isValid()) it.remove();
    }

    private void spawnPickups(Match m) {
        clearPickups(m);
        if (!plugin.getConfig().getBoolean("pickups.harming", true) || world == null) return;
        if (pickupKey == null) pickupKey = new org.bukkit.NamespacedKey(plugin, "bb_pickup");
        Location o = arenaOrigin(world, m.arena);
        double cx = theme != null ? theme.centreX() + 0.5 : 0.5, cz = theme != null ? theme.centreZ() + 0.5 : 0.5;
        double[] sa = theme != null ? theme.spawn(geo, false, 0) : geo.spawn(false, 0);
        double[] sb = theme != null ? theme.spawn(geo, true, 0) : geo.spawn(true, 0);
        double ax = sb[0] - sa[0], az = sb[2] - sa[2], len = Math.hypot(ax, az);
        if (len < 1) return;
        double px = -az / len, pz = ax / len;   // perpendicular to the spawn-to-spawn axis: the two side walls
        int cy = theme != null ? theme.centreY(geo) : geo.CENTRE_Y;
        List<org.bukkit.entity.Item> made = new ArrayList<>();
        for (int sign : new int[]{-1, 1}) {
            Location best = null;
            for (int t = 5; t <= 30; t++) {
                int x = o.getBlockX() + (int) Math.floor(cx + sign * px * t), z = o.getBlockZ() + (int) Math.floor(cz + sign * pz * t);
                Location here = null;
                for (int y = o.getBlockY() + cy + 10; y >= o.getBlockY() + cy - 4; y--) {
                    Block b = world.getBlockAt(x, y, z);
                    if (b.getType().isSolid() && world.getBlockAt(x, y + 1, z).isPassable() && world.getBlockAt(x, y + 2, z).isPassable()
                            && !world.getBlockAt(x, y + 1, z).isLiquid()) { here = new Location(world, x + 0.5, y + 1.6, z + 0.5); break; }
                }
                if (here == null) { if (best != null) break; else continue; }   // reached the wall (or a gap before any floor)
                best = here;
            }
            if (best == null) continue;
            ItemStack pot = Gear.splash(org.bukkit.potion.PotionType.HARMING, ChatColor.LIGHT_PURPLE + "Potion of Harming (enemies only)");
            org.bukkit.entity.Item it = world.dropItem(best, pot);
            it.setGravity(false);
            it.setVelocity(new org.bukkit.util.Vector());
            it.setPickupDelay(0);
            it.setUnlimitedLifetime(true);
            it.setPersistent(false);
            it.setCustomName(ChatColor.LIGHT_PURPLE + "Potion of Harming");
            it.setCustomNameVisible(true);
            it.getPersistentDataContainer().set(pickupKey, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
            made.add(it);
        }
        if (!made.isEmpty()) pickups.put(m.arena, made);
    }

    static Location arenaOrigin(World w, int slot) {
        return new Location(w, slot * ARENA_SPACING, ARENA_Y, 0);
    }

    private Location local(int slot, double x, double y, double z, float yaw, float pitch) {
        Location o = arenaOrigin(world, slot);
        return new Location(world, o.getX() + x, o.getY() + y, o.getZ() + z, yaw, pitch);
    }

    /** Spectator overview high above a side's half of an arena copy, looking down at the centre. */
    private Location overview(int slot, boolean sideB, int i) {
        double[] v = theme != null ? theme.overview(geo, sideB, i) : geo.overview(sideB, i);
        return local(slot, v[0], v[1], v[2], (float) v[3], (float) v[4]);
    }

    /** Keep spectating players inside their own arena's box (teleport back to the overview if they leave). */
    private void keepSpectatorsInside() {
        if (phase != Phase.KIT && phase != Phase.FIGHT && phase != Phase.END) return;
        for (Player p : players()) {
            if (p.getGameMode() != GameMode.SPECTATOR || !p.getWorld().equals(world) || !roster.contains(p.getUniqueId())) continue;
            Match m = matchOf.get(p.getUniqueId());
            if (m == null) m = watchMatch.get(p.getUniqueId());
            int slot = m == null ? 0 : m.arena;
            boolean b = m != null && m.isB(m.sideOf(p.getUniqueId()));
            Location o = arenaOrigin(world, slot);
            Location l = p.getLocation();
            double lx = l.getX() - o.getX(), ly = l.getY() - o.getY(), lz = l.getZ() - o.getZ();
            boolean inside = theme != null ? theme.inSpectatorBox(geo, lx, ly, lz) : geo.inSpectatorBox(lx, ly, lz);
            if (!inside) {
                p.teleport(overview(slot, b, 0));
                McmFx.actionBar(p, ChatColor.GRAY + "Spectators stay inside their arena.");
            }
        }
    }

    private Location holdSpawn() {
        return new Location(world, HOLD_X + 0.5, HOLD_Y + 1, HOLD_Z + 0.5, random.nextFloat() * 360f, 0f);
    }

    /** Create this round's matches and queue their arena copies. startKit runs when the build is done. */
    private void prepareRound() {
        // late team members who arrived during the last round join their side now: they play from this round on
        for (Map.Entry<UUID, Side> e : pendingSide.entrySet()) {
            if (!e.getValue().members.contains(e.getKey())) e.getValue().members.add(e.getKey());
        }
        pendingSide.clear();
        watching.clear();
        watchMatch.clear();
        unpairAll();
        matches.clear();
        byes.clear();
        matchOf.clear();
        kitChoice.clear();
        lastAttacker.clear();
        lastAttackTime.clear();
        theme = pickTheme();
        lastThemeId = theme.id();
        int arena = 0;
        for (Side[] pair : schedule.get(round)) {
            if (pair[0] != null && pair[1] != null) {
                Match m = new Match(arena++, pair[0], pair[1]);
                matches.add(m);
                for (UUID u : m.a.members) matchOf.put(u, m);
                for (UUID u : m.b.members) matchOf.put(u, m);
            } else if (pair[0] != null) byes.add(pair[0]);
            else if (pair[1] != null) byes.add(pair[1]);
        }
        buildDone = false;
        final int token = ++buildToken;
        if (queue != null) queue.cancel();
        queue = new McmBuild.BuildQueue(plugin);
        long seed = random.nextLong();
        BbOverlay.Layer layer = BbOverlay.of(theme, geo);   // Map Edit overlay, same for every arena copy
        for (Match m : matches) {
            Grid g = theme.generate(geo, seed, Side.colourName(m.dyeA), Side.colourName(m.dyeB),
                    Side.centreBlock(m.neutral, woolMode).getKey().getKey());
            Location o = arenaOrigin(world, m.arena);
            ArenaPlacer.enqueue(queue, world, o.getBlockX(), o.getBlockY(), o.getBlockZ(), g,
                    slotBounds.get(m.arena), plugin.getLogger(), layer);
            slotBounds.put(m.arena, ArenaPlacer.footprint(g, layer));
        }
        queue.then(() -> {
            if (!running || token != buildToken) return;
            buildDone = true;
            if (phase == Phase.BUILDING) startKit();
        }).start();
    }

    private void intro() {
        ctx.broadcast(ChatColor.GOLD + "" + ChatColor.BOLD + "Battle Box" + ChatColor.GRAY + " - " + sides.size()
                + " sides, " + totalRounds + " round" + (totalRounds == 1 ? "" : "s") + ", a new arena every round.");
        ctx.broadcast(ChatColor.YELLOW + " Pick a kit, then the gates open. One life per round"
                + (fightSeconds > 0 ? ", " + fightSeconds + " seconds." : ", no time limit."));
        ctx.broadcast(ChatColor.YELLOW + " Fill the " + ChatColor.WHITE + "centre pad" + ChatColor.YELLOW
                + " with your " + (woolMode ? "wool" : "concrete") + " to win"
                + (fightSeconds > 0 ? " instantly; at time-out the most centre blocks wins." : " - the round lasts until a side does."));
        ctx.broadcast(ChatColor.GRAY + " Coins: " + fmt(perRound(killCoins)) + " per elimination, " + fmt(perRound(winCoins))
                + " shared by the team for a round win, " + fmt(perRound(drawCoins)) + " shared for a draw, " + fmt(perRound(byeCoins))
                + " shared for a bye" + (perRound(1) != 1 ? " (MCC values x " + roundsRef + "/" + totalRounds + " rounds)" : "") + ".");
        if (benchUneven) ctx.broadcast(ChatColor.GRAY + " Uneven teams: the bigger team sits random players out, so every match is even"
                + " (everyone sits out in turn; sitting out earns no coins).");
        if (sides.size() == 1) ctx.broadcast(ChatColor.GRAY + " Only one side: practice rounds against an empty arena.");
        McmFx.titleCard(players(), ChatColor.GOLD + "" + ChatColor.BOLD + "Battle Box", ChatColor.YELLOW + "Fill the centre with your colour!");
    }

    private void secondTick() {
        if (!running || ctx == null) return;
        boolean untimedFight = phase == Phase.FIGHT && fightSeconds <= 0;
        if (untimedFight) {
            fightElapsed++;
            ctx.setTimer(fightElapsed, Math.max(1, fightElapsed), barLabel());   // boss bar counts up, bar stays full
        } else {
            if (phase != Phase.BUILDING) secondsLeft--;
            ctx.setTimer(Math.max(0, secondsLeft), Math.max(1, phaseTotal), barLabel());
        }
        switch (phase) {
            case INTRO -> {
                if (secondsLeft <= 0) {
                    if (totalRounds == 0) { finishGame("Battle Box had no players"); return; }
                    if (buildDone) startKit();
                    else phase = Phase.BUILDING;
                }
            }
            case KIT -> {
                if (secondsLeft > 0 && secondsLeft <= 3) {
                    McmFx.countdownTitle(inMatches(), "Starting in", secondsLeft);   // MCC countdown style
                    for (Player p : inMatches()) {
                        if (!McmFx.packSound(p, "mcc.countdown", 1f, 1f)) McmFx.sound(p, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.4f - 0.2f * (secondsLeft - 1));
                    }
                }
                if (secondsLeft <= 0) startFight();
            }
            case FIGHT -> {
                if (untimedFight) break;   // no limit: only the win conditions (endMatch) end the round
                if (secondsLeft == 30 || secondsLeft == 10) {
                    for (Player p : inMatches()) {
                        McmFx.sound(p, Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1f);
                    }
                }
                if (secondsLeft > 0 && secondsLeft <= 5) for (Player p : inMatches()) McmFx.sound(p, Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.5f);
                if (secondsLeft <= 0) startEnd();
            }
            case END -> {
                if (secondsLeft <= 0) {
                    round++;
                    if (round >= totalRounds) { finishGame("Battle Box complete"); return; }
                    try { if (ctx != null) ctx.hudRoundStart(); } catch (NoSuchMethodError | AbstractMethodError ignored) { }   // owner 2026-12-15: top HUD kills / crossed-out teams are per round
                    toHolding();
                    phase = Phase.BUILDING;
                    secondsLeft = phaseTotal = 1;
                    prepareRound();
                }
            }
            default -> { }
        }
        if (running) updateHud();
    }

    private void toHolding() {
        removeEntities();
        for (Player p : players()) {
            if (!roster.contains(p.getUniqueId())) continue;
            prep(p, GameMode.ADVENTURE);
            p.teleport(holdSpawn());
            McmFx.actionBar(p, ChatColor.GRAY + "Building the next arena...");
        }
    }

    /**
     * Uneven sides: the bigger side benches (bigger - smaller) random players for this match, so it is played at the
     * smaller side's size. Players who have sat out the fewest times go first, random among them.
     */
    private void assignBench() {
        matchBase.clear();
        for (Match m : matches) {
            m.benched.clear();
            m.bigSize = m.smallSize = 0;
        }
        if (!benchUneven) return;
        Set<UUID> online = onlineIds();
        for (Match m : matches) {
            if (m.a.dummy || m.b.dummy) continue;
            List<UUID> la = new ArrayList<>(), lb = new ArrayList<>();
            for (UUID u : m.a.members) if (online.contains(u)) la.add(u);
            for (UUID u : m.b.members) if (online.contains(u)) lb.add(u);
            int small = Math.min(la.size(), lb.size());
            if (small == 0 || la.size() == lb.size()) continue;
            List<UUID> bigger = la.size() > lb.size() ? la : lb;
            Side biggerSide = la.size() > lb.size() ? m.a : m.b;
            m.bigSize = bigger.size();
            m.smallSize = small;
            List<String> sitting = new ArrayList<>();
            for (UUID u : pickBench(bigger, bigger.size() - small)) {
                m.benched.add(u);
                sitting.add(names.getOrDefault(u, "?"));
            }
            String msg = ChatColor.YELLOW + String.join(", ", sitting) + ChatColor.GRAY + " (" + biggerSide.label + ChatColor.GRAY
                    + ") sit" + (sitting.size() == 1 ? "s" : "") + " out this round: team size " + m.bigSize + " vs " + m.smallSize
                    + ", so it is " + m.smallSize + "v" + m.smallSize + ".";
            for (UUID u : m.a.members) { Player p = online.contains(u) ? Bukkit.getPlayer(u) : null; if (p != null) p.sendMessage(msg); }
            for (UUID u : m.b.members) { Player p = online.contains(u) ? Bukkit.getPlayer(u) : null; if (p != null) p.sendMessage(msg); }
        }
    }

    private List<UUID> pickBench(List<UUID> pool, int count) {
        List<UUID> left = new ArrayList<>(pool), out = new ArrayList<>();
        while (out.size() < count && !left.isEmpty()) {
            int min = Integer.MAX_VALUE;
            for (UUID u : left) min = Math.min(min, benchCount.getOrDefault(u, 0));
            List<UUID> cands = new ArrayList<>();
            for (UUID u : left) if (benchCount.getOrDefault(u, 0) == min) cands.add(u);
            UUID pick = cands.get(random.nextInt(cands.size()));
            left.remove(pick);
            out.add(pick);
            benchCount.merge(pick, 1, Integer::sum);
        }
        return out;
    }

    private void sitOut(Player p, Match m) {
        UUID u = p.getUniqueId();
        Side s = m.sideOf(u);
        prep(p, GameMode.SPECTATOR);
        p.teleport(overview(m.arena, m.isB(s), Math.floorMod(u.hashCode(), 3)));
        String size = "team size " + m.bigSize + " vs " + m.smallSize;
        McmFx.title(p, ChatColor.GRAY + "" + ChatColor.BOLD + "You're sitting out this round",
                ChatColor.WHITE + size + ChatColor.GRAY + " - watch your team", 5, 70, 10);
        p.sendMessage(ChatColor.GRAY + "You're sitting out this round (" + size + "). Watch your team's arena - no coins this match,"
                + " you play again next round.");
        McmFx.sound(p, Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 1f);
    }

    private void startKit() {
        if (!running) return;
        phase = Phase.KIT;
        removeEntities();
        assignBench();
        Map<Side, Integer> spawnIdx = new HashMap<>();
        for (Player p : players()) {
            UUID u = p.getUniqueId();
            if (!roster.contains(u)) continue;
            Match m = matchOf.get(u);
            if (m != null && m.benched.contains(u)) {
                sitOut(p, m);
            } else if (m != null) {
                Side s = m.sideOf(u);
                int idx = spawnIdx.merge(s, 1, Integer::sum) - 1;
                prep(p, GameMode.ADVENTURE);
                dress(p, m.dyeOf(s), kitChoice.get(u) != Kit.RUNNER && kitChoice.get(u) != Kit.MARKSMAN);
                p.getInventory().setItem(4, Gear.custom(Gear.Custom.MENU, 1));
                p.getInventory().setHeldItemSlot(4);
                double[] sp = theme != null ? theme.spawn(geo, m.isB(s), idx) : geo.spawn(m.isB(s), idx);
                p.teleport(local(m.arena, sp[0], sp[1], sp[2], (float) sp[3], 0f));
                Side opp = m.opponent(s);
                McmFx.title(p, ChatColor.GOLD + "" + ChatColor.BOLD + "Round " + (round + 1),
                        ChatColor.WHITE + theme.displayName() + ChatColor.GRAY + " - vs " + opp.label, 5, 50, 10);
                p.sendMessage(ChatColor.GOLD + "Round " + (round + 1) + "/" + totalRounds + ChatColor.GRAY + " - "
                        + ChatColor.WHITE + theme.displayName() + ChatColor.GRAY + ": you are " + s.label + ChatColor.GRAY
                        + " vs " + opp.label + ChatColor.GRAY + ". Pick a kit (menu or the star in your hotbar).");
                if (theme != null && theme.credit() != null) {
                    p.sendMessage(ChatColor.DARK_GRAY + "Map by " + theme.credit() + ".");
                }
                McmFx.sound(p, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.2f);
                final int gt = gameToken;
                final int r = round;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (running && gameToken == gt && round == r && phase == Phase.KIT && p.isOnline() && matchOf.get(u) == m) openKitMenu(p);
                }, 10L);
            } else if (sides.stream().noneMatch(s -> s.members.contains(u))) {
                // owner 2026-12-15: moved mid-game to a team that has no matches in this Battle Box
                prep(p, GameMode.SPECTATOR);
                p.teleport(overview(0, false, 0));
                p.sendMessage(ChatColor.GRAY + "Your team has no matches in this Battle Box - you spectate.");
            } else {
                prep(p, GameMode.SPECTATOR);
                p.teleport(overview(0, false, 0));
                McmFx.title(p, ChatColor.GRAY + "Bye round", ChatColor.WHITE + "Your side sits this one out (+" + fmt(perRound(byeCoins)) + " team coins)", 5, 50, 10);
                p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "BYE ROUND! " + ChatColor.GRAY + "There is an odd number of teams, so your team sits out round "
                        + (round + 1) + " and spectates a live match. It still earns " + fmt(perRound(byeCoins)) + " shared team coins. Every team gets one bye.");
            }
        }
        secondsLeft = phaseTotal = FastTest.secs((round == 0) ? firstKitSeconds : kitSeconds);
        ctx.setTimer(secondsLeft, phaseTotal, barLabel());
        updateHud();
    }

    private void startFight() {
        phase = Phase.FIGHT;
        curResultRound = recordRound(theme == null ? null : theme.displayName());
        fightElapsed = 0;
        secondsLeft = phaseTotal = fightSeconds;
        if (fightSeconds > 0) ctx.setTimer(secondsLeft, phaseTotal, barLabel());
        else ctx.setTimer(0, 1, barLabel());
        Set<UUID> online = activeIds();   // benched players stay spectators: no kit, no fight
        for (Match m : matches) {
            openGates(m);
            if (!m.b.dummy) pair(m);   // head-to-head fairness: a short-handed side gives the other team its coin bonus
            for (Side s : new Side[]{m.a, m.b}) {
                if (s.dummy) continue;
                for (UUID u : s.members) {
                    if (!online.contains(u)) continue;
                    Player p = Bukkit.getPlayer(u);
                    if (p == null) continue;
                    Kit k = kitChoice.get(u);
                    if (k == null) {
                        k = randomFreeKit(s, online);
                        kitChoice.put(u, k);
                        p.sendMessage(ChatColor.GRAY + "You didn't pick a kit, so you got " + k.colored() + ChatColor.GRAY + ".");
                    }
                    p.closeInventory();
                    m.alive.add(u);
                    prep(p, GameMode.SURVIVAL);   // survival: the centre tool must be able to break blocks
                    giveKit(p, k, m.dyeOf(s));
                    p.clearTitle();   // MCC shows no GO!/FIGHT! title: the countdown just ends with the go cue (ANIMATIONS C5)
                    if (!McmFx.packSound(p, "mcc.go", 1f, 1f)) McmFx.sound(p, Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.5f);
                    McmFx.sound(p, Sound.BLOCK_PISTON_EXTEND, 1f, 0.7f);
                }
            }
        }
        for (Side s : byes) awardTeam(s, online, perRound(byeCoins), "bye");
        for (Match m : new ArrayList<>(matches)) checkAlive(m);
        updateHud();
    }

    // owner 2026-12-15: MCC-style game sounds from the pack (mcc.battle_box.*, see resourcepack/src/add_game_sounds.py)
    private static final String GS = "mcc.battle_box.";

    /** Gate drop at a spot: the pack's gate sound for players with the pack, the old glass/piston/bell sting (and horn) for the rest. */
    private void gateSound(Location at, float glassVol, boolean horn) {
        if (world == null) return;
        for (Player p : world.getPlayers()) {
            if (McmFx.hasPack(p)) { p.playSound(at, "minecraft:" + GS + "gate_open", org.bukkit.SoundCategory.MASTER, 1.2f, 1f); continue; }
            p.playSound(at, Sound.BLOCK_GLASS_BREAK, glassVol, glassVol > 1.6f ? 0.7f : 0.8f);
            p.playSound(at, Sound.BLOCK_PISTON_CONTRACT, 1.5f, 0.6f);
            p.playSound(at, Sound.BLOCK_NOTE_BLOCK_BELL, 1.5f, 1.4f);
            if (horn) p.playSound(at, Sound.ITEM_GOAT_HORN_SOUND_0, 2f, 1.2f);
        }
    }

    /** A team block went into the centre (GameListener): soft pack "wool" cue for players within earshot who have the pack. */
    void woolPlaced(Player p, Block placed) {
        if (world == null || placed == null) return;
        Location at = placed.getLocation().add(0.5, 0.5, 0.5);
        for (Player o : world.getPlayers()) {
            if (!McmFx.hasPack(o) || o.getLocation().distanceSquared(at) > 40 * 40) continue;
            o.playSound(at, "minecraft:" + GS + "wool_place", org.bukkit.SoundCategory.MASTER, o.equals(p) ? 0.7f : 0.45f, 0.95f + (float) Math.random() * 0.1f);
        }
    }

    /** One side filled all the centre cells: bright "fill" chime for everyone in that match who has the pack. */
    private void fillSound(Match m) {
        for (Player p : players()) if (m.contains(p.getUniqueId())) McmFx.packSound(p, GS + "wool_fill", 0.9f, 1f);
    }

    /**
     * Drop both gates of a match: every gate cell (team stained glass) vanishes with block particles, then a
     * glass-break + piston + bell sting. A gate cell that is not stained glass is logged (and cleared anyway, so
     * nobody is ever locked in).
     */
    private void openGates(Match m) {
        try { spawnPickups(m); } catch (Throwable t) { plugin.getLogger().warning("Battle Box: pickups failed: " + t); }
        Location o = arenaOrigin(world, m.arena);
        if (theme != null && theme.isImported()) {
            for (boolean b : new boolean[]{false, true}) {
                for (int[] box : theme.gates(b)) {
                    for (int x = box[0]; x <= box[3]; x++)
                        for (int y = box[1]; y <= box[4]; y++)
                            for (int z = box[2]; z <= box[5]; z++) {
                                Block gb = world.getBlockAt(o.getBlockX() + x, o.getBlockY() + y, o.getBlockZ() + z);
                                if (gb.getType().isAir()) continue;
                                Location c = gb.getLocation().add(0.5, 0.5, 0.5);
                                world.spawnParticle(Particle.BLOCK, c, 6, 0.3, 0.3, 0.3, 0.1, gb.getBlockData());
                                gb.setType(Material.AIR, false);
                            }
                }
                double[] sp = theme.spawn(geo, b, 0);
                Location g = o.clone().add(sp[0], sp[1] + 1.0, sp[2]);
                world.spawnParticle(Particle.CLOUD, g, 12, 0.6, 0.6, 0.6, 0.04);
                gateSound(g, 1.5f, false);
            }
            Location horn = o.clone().add(theme.centreX() + 0.5, theme.centreY(geo) + 3, theme.centreZ() + 0.5);
            for (Player hp : world.getPlayers()) if (!McmFx.hasPack(hp)) hp.playSound(horn, Sound.ITEM_GOAT_HORN_SOUND_0, 2f, 1.2f);
            return;
        }
        int missing = 0;
        for (int sg = -1; sg <= 1; sg += 2) {
            for (int x = -geo.GATE_HALF; x <= geo.GATE_HALF; x++)
                for (int y = 1; y <= geo.GATE_TOP; y++) {
                    Block b = world.getBlockAt(o.getBlockX() + x, o.getBlockY() + y, o.getBlockZ() + sg * geo.W);
                    Material t = b.getType();
                    if (!t.name().endsWith("_STAINED_GLASS")) {
                        missing++;
                        plugin.getLogger().warning("Battle Box: gate block at " + b.getX() + "," + b.getY() + "," + b.getZ()
                                + " (arena " + m.arena + ") was " + t + ", expected team stained glass");
                        if (t.isAir()) continue;
                    }
                    Location c = b.getLocation().add(0.5, 0.5, 0.5);
                    world.spawnParticle(Particle.BLOCK, c, 14, 0.3, 0.3, 0.3, 0.1, b.getBlockData());
                    if (y == 2) world.spawnParticle(Particle.CLOUD, c, 2, 0.2, 0.2, 0.2, 0.02);
                    b.setType(Material.AIR, false);
                }
            Location g = o.clone().add(0.5, 2, sg * geo.W + 0.5);
            gateSound(g, 2f, false);
        }
        if (missing > 0) plugin.getLogger().warning("Battle Box: " + missing + " gate block(s) in arena " + m.arena + " were not glass.");
        Location horn = o.clone().add(0.5, 4, 0.5);
        for (Player hp : world.getPlayers()) if (!McmFx.hasPack(hp)) hp.playSound(horn, Sound.ITEM_GOAT_HORN_SOUND_0, 2f, 1.2f);
    }

    private Kit randomFreeKit(Side s, Set<UUID> online) {
        int[] used = new int[Kit.values().length];
        for (UUID o : s.members) { Kit k = kitChoice.get(o); if (k != null && online.contains(o)) used[k.ordinal()]++; }
        int min = Integer.MAX_VALUE;
        for (int v : used) min = Math.min(min, v);
        List<Kit> pool = new ArrayList<>();
        for (Kit k : Kit.enabled()) if (used[k.ordinal()] == min) pool.add(k);
        return pool.get(random.nextInt(pool.size()));
    }

    private void giveKit(Player p, Kit k, DyeColor dye) {
        PlayerInventory inv = p.getInventory();
        inv.clear();
        dress(p, dye, k != Kit.RUNNER && k != Kit.MARKSMAN);
        int slot = 0;
        for (ItemStack it : Loadouts.items(theme.id(), k)) {
            if (it.getType() == Material.ARROW) inv.setItem(9, it);
            else inv.setItem(slot++, it);
        }
        inv.setItem(7, Gear.centreTool(woolMode));
        inv.setItem(8, Gear.centreBlocks(dye, woolMode, 16));
        inv.setHeldItemSlot(0);
    }

    private static void dress(Player p, DyeColor dye) {
        dress(p, dye, true);
    }

    /** Owner: team leather helmet + chest, iron leggings + boots - Runner and Marksman (owner 2026-12-11) wear full team leather. */
    private static void dress(Player p, DyeColor dye, boolean ironLegs) {
        PlayerInventory inv = p.getInventory();
        inv.setHelmet(Gear.leather(Material.LEATHER_HELMET, dye));
        inv.setChestplate(Gear.leather(Material.LEATHER_CHESTPLATE, dye));
        if (ironLegs) {
            inv.setLeggings(Gear.iron(Material.IRON_LEGGINGS));
            inv.setBoots(Gear.iron(Material.IRON_BOOTS));
        } else {
            inv.setLeggings(Gear.leather(Material.LEATHER_LEGGINGS, dye));
            inv.setBoots(Gear.leather(Material.LEATHER_BOOTS, dye));
        }
    }

    private void startEnd() {
        if (phase == Phase.END || !running) return;
        phase = Phase.END;
        secondsLeft = phaseTotal = FastTest.secs(endSeconds);
        ctx.setTimer(secondsLeft, phaseTotal, barLabel());
        for (Match m : new ArrayList<>(matches)) {
            if (m.done) continue;
            int[] c = centreCounts(m);
            if (m.b.dummy) { endMatch(m, c[0] == centreCells() ? m.a : null, "time ran out (" + c[0] + "/" + centreCells() + " centre)"); continue; }
            int aa = m.aliveOf(m.a), ab = m.aliveOf(m.b);
            if (c[0] != c[1]) endMatch(m, c[0] > c[1] ? m.a : m.b, "more centre blocks (" + Math.max(c[0], c[1]) + " vs " + Math.min(c[0], c[1]) + ")");
            else if (aa > 0 && ab == 0) endMatch(m, m.a, "centre tied - last side standing");
            else if (ab > 0 && aa == 0) endMatch(m, m.b, "centre tied - last side standing");
            else endMatch(m, null, "centre tied " + c[0] + "-" + c[1]);
        }
        ctx.broadcast(ChatColor.GOLD + "" + ChatColor.BOLD + "Round " + (round + 1) + " results " + ChatColor.GRAY + "(" + theme.displayName() + ")");
        for (Match m : matches) {
            ctx.broadcast(ChatColor.GRAY + " " + m.a.label + ChatColor.GRAY + " vs " + m.b.label + ChatColor.GRAY + ": "
                    + (m.winner == null ? ChatColor.YELLOW + "draw" : m.winner.label + ChatColor.GREEN + " won")
                    + ChatColor.DARK_GRAY + " (" + m.result + ")");
        }
        for (Side s : byes) ctx.broadcast(ChatColor.GRAY + " " + s.label + ChatColor.GRAY + " had a bye.");
        fillRoundResult();
        updateHud();
    }

    // =====================================================================
    // match logic
    // =====================================================================

    private int centreSizeX() { return theme != null ? theme.centreSizeX() : 3; }

    private int centreSizeZ() { return theme != null ? theme.centreSizeZ() : 3; }

    /** Number of centre cells of the current arena (9 for the 3x3 pad). */
    private int centreCells() { return centreSizeX() * centreSizeZ(); }

    int[] centreCounts(Match m) {
        int ca = 0, cb = 0;
        Location o = arenaOrigin(world, m.arena);
        int cx = theme != null ? theme.centreX() : 0;
        int cy = theme != null ? theme.centreY(geo) : geo.CENTRE_Y;
        int cz = theme != null ? theme.centreZ() : 0;
        int x0 = theme != null ? theme.centreMinX() : -1;
        int z0 = theme != null ? theme.centreMinZ() : -1;
        for (int x = 0; x < centreSizeX(); x++)
            for (int z = 0; z < centreSizeZ(); z++) {
                Block b = world.getBlockAt(o.getBlockX() + x0 + x, o.getBlockY() + cy, o.getBlockZ() + z0 + z);
                DyeColor d = Side.dyeOfCentre(b.getType());
                if (d == null) continue;
                if (d == m.dyeA) ca++;
                else if (d == m.dyeB) cb++;
            }
        return new int[]{ca, cb};
    }

    private void checkAlive(Match m) {
        if (m.done || phase != Phase.FIGHT) return;
        int a = m.aliveOf(m.a), b = m.aliveOf(m.b);
        if (m.b.dummy) {
            if (a == 0) endMatch(m, null, "no players left");
            return;
        }
        if (a == 0 && b == 0) {
            int[] c = centreCounts(m);
            if (c[0] != c[1]) endMatch(m, c[0] > c[1] ? m.a : m.b, "both sides out - more centre blocks");
            else endMatch(m, null, "both sides out");
        } else if (a == 0 || b == 0) {
            Side out = a == 0 ? m.a : m.b;
            for (Player p : players()) {
                if (!m.contains(p.getUniqueId())) continue;
                p.sendMessage(out.label + ChatColor.GRAY + " is wiped out - fill the centre!");   // chat, so it never replaces the kill banner
            }
        }
    }

    void checkCentre(Match m) {
        if (!running || m.done || phase != Phase.FIGHT || world == null) return;
        int[] c = centreCounts(m);
        if (c[0] == centreCells()) { fillSound(m); endMatch(m, m.a, "filled the centre"); }
        else if (c[1] == centreCells() && !m.b.dummy) { fillSound(m); endMatch(m, m.b, "filled the centre"); }
    }

    private void endMatch(Match m, Side winner, String reason) {
        if (m.done) return;
        m.done = true;
        clearPickups(m);
        m.winner = winner;
        m.result = reason;
        snapshotAlive(m);
        Set<UUID> online = onlineIds();
        Set<UUID> active = activeIds();   // coins only for players who actually played this match
        if (!m.b.dummy && !m.a.dummy) {
            for (Side s : new Side[]{m.a, m.b}) {
                int[] r = teamRecord.computeIfAbsent(s.chat + s.label, k -> new int[3]);
                r[winner == null ? 2 : winner == s ? 0 : 1]++;
            }
        }
        if (m.b.dummy) {
            // practice round: no tournament points
        } else if (winner != null) {
            awardTeam(winner, active, perRound(winCoins), "round win");
        } else {
            for (Side s : new Side[]{m.a, m.b}) awardTeam(s, active, perRound(drawCoins), "draw");
        }
        if (!m.b.dummy) payBenchShare(m, online);
        unpair(m);   // after the pool is paid
        for (Side s : new Side[]{m.a, m.b}) {
            for (UUID u : s.members) {
                if (!online.contains(u)) continue;
                Player p = Bukkit.getPlayer(u);
                if (p == null) continue;
                if (winner == null) {
                    McmFx.title(p, ChatColor.YELLOW + "" + ChatColor.BOLD + "DRAW", ChatColor.GRAY + reason, 5, 50, 10);
                    p.sendMessage("§e[▶] §fRound drawn against " + (s == m.a ? m.b : m.a).label + "§f.");   // owner 2026-12-12
                    McmFx.sound(p, Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 1f);
                } else if (winner == s) {
                    McmFx.title(p, ChatColor.GREEN + "" + ChatColor.BOLD + "ROUND WON!", ChatColor.GRAY + reason, 5, 50, 10);
                    p.sendMessage("§f[▣] §aYou won the round against " + (s == m.a ? m.b : m.a).label + "§a!");
                    if (!McmFx.packSound(p, "mcc.victory.big_success", 0.7f, 1f)) McmFx.sound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1f);
                } else {
                    McmFx.title(p, ChatColor.RED + "" + ChatColor.BOLD + "ROUND LOST", winner.label + ChatColor.GRAY + " " + reason, 5, 50, 10);
                    p.sendMessage("§e[▶] §cYou lost the round to " + winner.label + "§c.");
                    McmFx.sound(p, Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                }
                if (m.benched.contains(u)) p.sendMessage(ChatColor.GRAY + "You sat out this match: you get your team's average coins from it (team total only).");
                if (m.alive.contains(u) && p.getGameMode() == GameMode.SURVIVAL) p.setGameMode(GameMode.ADVENTURE);
            }
        }
        if (winner != null) {
            int cx = theme != null ? theme.centreX() : 0;
            int cy = theme != null ? theme.centreY(geo) : geo.CENTRE_Y;
            int cz = theme != null ? theme.centreZ() : 0;
            Location c = arenaOrigin(world, m.arena).add(cx + 0.5, cy + 5, cz + 0.5);
            DyeColor d = m.dyeOf(winner);
            final int gt = gameToken;
            final int r = round;
            for (int i = 0; i < 4; i++) {
                final int k = i;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!running || gameToken != gt || round != r) return;
                    McmFx.teamFirework(c.clone().add((k % 2 == 0 ? 4 : -4), k, (k < 2 ? 4 : -4)), d.getColor(), k == 0);
                }, 4L * i);
            }
        }
        boolean allDone = true;
        for (Match x : matches) if (!x.done) { allDone = false; break; }
        if (allDone && phase == Phase.FIGHT) startEnd();
    }

    // head-to-head pairing (core API 3.8.0; an older core lacks it and the bonus just stays per team)
    private void pair(Match m) {
        if (ctx == null || m.a == null || m.b == null || m.a.teamKey == null || m.b.teamKey == null) return;
        try { ctx.setOpponents(m.a.teamKey, m.b.teamKey); } catch (NoSuchMethodError | AbstractMethodError ignored) { }
    }

    private void unpair(Match m) {
        if (ctx == null || m.a == null || m.b == null || m.a.teamKey == null || m.b.teamKey == null) return;
        try { ctx.clearOpponents(m.a.teamKey, m.b.teamKey); } catch (NoSuchMethodError | AbstractMethodError ignored) { }
    }

    private void unpairAll() {
        for (List<org.bukkit.entity.Item> l : pickups.values()) for (org.bukkit.entity.Item it : l) if (it.isValid()) it.remove();
        pickups.clear();
        if (ctx == null) return;
        try { ctx.clearOpponents(); } catch (NoSuchMethodError | AbstractMethodError ignored) { }
    }

    /** Personal coins; the core prints "+N coins (Battle Box ...)" with the event multiplier applied. */
    private void award(UUID u, int coins, String reason) {
        if (ctx == null || coins <= 0) return;
        ctx.addCoins(u, coins, "Battle Box " + reason);
    }

    /** owner 2026-12-15: an MCC per-round value x 9 / rounds played (coins.rounds-reference; unchanged when off). */
    double perRound(int base) {
        if (roundsRef <= 0 || totalRounds <= 0 || sides.size() < 2) return base;
        return base * roundsRef / (double) totalRounds;
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(java.util.Locale.ROOT, "%.1f", v);
    }

    /**
     * MCC team pool ("160 coins, 40 for each member"): every member who played the match gets the MCC per-member share
     * (pool / 4). owner 2026-12-15 (uneven teams): this is per player, so a trio's players earn exactly what a full team's
     * players earn for the same result; the core gives a short team its own boost (a duo x2, a trio x4/3) so its team total
     * matches a full team's, and the bigger side's benched players get a bench share ({@link #payBenchShare}).
     */
    private void awardTeam(Side s, Set<UUID> online, double pool, String reason) {
        if (ctx == null || pool <= 0 || s == null || s.dummy) return;
        List<UUID> on = new ArrayList<>();
        for (UUID u : s.members) if (online.contains(u)) on.add(u);
        double each = ctx.teamShare(pool, on.size());
        for (UUID u : on) {
            ctx.addCoins(u, each, "Battle Box " + reason);
            matchBase.merge(u, each, Double::sum);
        }
    }

    /**
     * owner 2026-12-15 (bench share): a player benched so an uneven match is played even gets the average base coins of the
     * teammates who played that match (kills + round win/draw). It counts for the team total but not for their individual
     * coin count. With the short team's own boost (core) both sides of the match then earn the same for the same result:
     * a duo that wins 2v2 = 2 x (40 + 15) x 2 = 220; a full team that wins it = 2 x 55 played + 2 x 55 bench share = 220.
     */
    private void payBenchShare(Match m, Set<UUID> online) {
        if (ctx == null || m.benched.isEmpty() || m.a.dummy || m.b.dummy) return;
        for (Side s : new Side[]{m.a, m.b}) {
            List<UUID> bench = new ArrayList<>();
            double sum = 0;
            int played = 0;
            for (UUID u : s.members) {
                if (!online.contains(u)) continue;
                if (m.benched.contains(u)) bench.add(u);
                else { sum += matchBase.getOrDefault(u, 0.0); played++; }
            }
            if (bench.isEmpty() || played == 0 || sum <= 0) continue;
            double avg = sum / played;
            for (UUID u : bench) {
                try { ctx.addTeamOnlyCoins(u, avg, "Battle Box bench share"); }
                catch (NoSuchMethodError | AbstractMethodError e) { ctx.addCoins(u, avg, "Battle Box bench share"); }
            }
        }
    }

    void markAttack(Player victim, Player attacker) {
        if (attacker == null || victim.getUniqueId().equals(attacker.getUniqueId())) return;
        lastAttacker.put(victim.getUniqueId(), attacker.getUniqueId());
        lastAttackTime.put(victim.getUniqueId(), System.currentTimeMillis());
    }

    private void eliminate(Player victim, Player killer, boolean dead) {
        UUID vu = victim.getUniqueId();
        Match m = matchOf.get(vu);
        if (m == null || !m.alive.remove(vu)) return;
        if (killer == null) {
            UUID la = lastAttacker.get(vu);
            Long t = lastAttackTime.get(vu);
            if (la != null && t != null && System.currentTimeMillis() - t <= ASSIST_WINDOW_MS) {
                Player k = Bukkit.getPlayer(la);
                if (k != null && roster.contains(la)) killer = k;
            }
        }
        if (killer != null && killer.getUniqueId().equals(vu)) killer = null;
        McmFx.eliminated(victim, killer, ctx);
        if (killer != null) {
            kills.merge(killer.getUniqueId(), 1, Integer::sum);
            // MCC kill confirm for the killer (pack sound mcc.kill, vanilla ding without the pack)
            if (!McmFx.packSound(killer, "mcc.kill", 1f, 1f)) killer.playSound(killer.getLocation(), org.bukkit.Sound.ENTITY_ARROW_HIT_PLAYER, 1f, 1f);
            if (ctx != null && killCoins > 0) {
                ctx.addKillCoins(killer.getUniqueId(), perRound(killCoins), vu, victim.getName(), "You eliminated " + victim.getName());
                matchBase.merge(killer.getUniqueId(), perRound(killCoins), Double::sum);
            }
        }
        if (!dead) toSpectator(victim, m);
        checkAlive(m);
    }

    private void toSpectator(Player p, Match m) {
        prep(p, GameMode.SPECTATOR);
        int i = Math.floorMod(p.getUniqueId().hashCode(), 3);
        p.teleport(overview(m.arena, m.isB(m.sideOf(p.getUniqueId())), i));
        p.sendMessage(ChatColor.GRAY + "You are spectating your arena until the next round. Fly around freely - you stay inside your arena.");
    }

    // =====================================================================
    // listener hooks
    // =====================================================================

    boolean isActive() { return running && world != null && ctx != null; }

    World world() { return world; }

    boolean handles(Player p) {
        return isActive() && p.getWorld().equals(world) && roster.contains(p.getUniqueId());
    }

    boolean inWorld(World w) { return isActive() && w != null && w.equals(world); }

    Phase phase() { return phase; }

    Match matchOf(UUID u) { return matchOf.get(u); }

    boolean woolMode() { return woolMode; }

    boolean freezeMovementDuringKit() {
        return phase == Phase.KIT && theme != null && theme.isImported() && !theme.hasGates();
    }

    boolean isAliveFighter(Player p) {
        Match m = matchOf.get(p.getUniqueId());
        return phase == Phase.FIGHT && m != null && !m.done && m.alive.contains(p.getUniqueId());
    }

    void onDamage(Player victim, EntityDamageEvent e) {
        UUID vu = victim.getUniqueId();
        if (!isAliveFighter(victim)) {
            e.setCancelled(true);
            if (e.getCause() == EntityDamageEvent.DamageCause.VOID) rescue(victim);
            return;
        }
        Match m = matchOf.get(vu);
        Player attacker = null;
        if (e instanceof EntityDamageByEntityEvent ed) {
            if (McmFx.isFxFirework(ed.getDamager())) { e.setCancelled(true); return; }
            attacker = playerSource(ed.getDamager());
            if (attacker != null) {
                if (attacker.getUniqueId().equals(vu)) { e.setCancelled(true); return; }
                Match am = matchOf.get(attacker.getUniqueId());
                if (am != m || !m.alive.contains(attacker.getUniqueId()) || m.sideOf(attacker.getUniqueId()) == m.sideOf(vu)) {
                    e.setCancelled(true);  // no friendly fire, no cross-arena damage, no damage from the eliminated
                    return;
                }
                markAttack(victim, attacker);
                // melee hit with a Charge in hand: apply it to the enemy
                if (ed.getDamager() == attacker) {
                    Gear.Custom c = Gear.customOf(attacker.getInventory().getItemInMainHand());
                    if (c != null && c.kind == Gear.Kind.CHARGE) abilities.chargeHit(attacker, victim, c);
                }
            }
        }
        if (e.isCancelled()) return;
        if (victim.getHealth() + victim.getAbsorptionAmount() - e.getFinalDamage() <= 0.0) {
            e.setCancelled(true);
            eliminate(victim, attacker, false);
        }
    }

    static Player playerSource(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player p) return p;
        if (damager instanceof AreaEffectCloud c && c.getSource() instanceof Player p) return p;
        if (damager instanceof TNTPrimed t && t.getSource() instanceof Player p) return p;
        return null;
    }

    boolean sameSide(Player a, Player b) {
        if (a.getUniqueId().equals(b.getUniqueId())) return true;
        Match m = matchOf.get(a.getUniqueId());
        if (m == null || m != matchOf.get(b.getUniqueId())) return false;
        return m.sideOf(a.getUniqueId()) == m.sideOf(b.getUniqueId());
    }

    void onDeath(Player p) {
        if (isAliveFighter(p)) eliminate(p, null, true);
    }

    Location respawnLocation(Player p) {
        Match m = matchOf.get(p.getUniqueId());
        if (m != null) return overview(m.arena, m.isB(m.sideOf(p.getUniqueId())), 0);
        return holdSpawn();
    }

    void afterRespawn(Player p) {
        if (!handles(p)) return;
        if (phase == Phase.FIGHT || matchOf.get(p.getUniqueId()) == null) prep(p, GameMode.SPECTATOR);
    }

    /** owner 2026-12-15: the (smallest) side of this game built from the tournament side key, or null if it does not play. */
    private Side teamSideFor(String key) {
        if (key == null) return null;
        Side side = null;
        for (Side s : sides) {
            if (s.dummy || s.teamKey == null || !s.teamKey.equals(key)) continue;
            if (side == null || s.members.size() < side.members.size()) side = s;
        }
        return side;
    }

    /**
     * owner 2026-12-15: an admin moved a player to another team mid-game. Before the round's kit phase he simply plays
     * for the new team in the coming round. Once the round is fixed (kit / fight / results) he leaves his old match at
     * once (if he was the last one alive there, his old side is wiped out like on a death), watches the new team's
     * arena and plays for it from the next round (bench rotation as usual). A team that is not in this Battle Box's
     * schedule (nobody online at the start) cannot get a match: he spectates until the game ends.
     */
    @Override
    public boolean onTeamChange(Player p, String oldSideKey, String newSideKey, McmGameContext c) {
        if (!isActive() || phase == Phase.IDLE || sides.isEmpty() || newSideKey == null) return false;
        UUID u = p.getUniqueId();
        try {
            Side oldSide = null;
            for (Side s : sides) if (s.members.contains(u)) { oldSide = s; break; }
            if (oldSide == null) oldSide = pendingSide.get(u);
            Side newSide = teamSideFor(newSideKey);
            if (oldSide != null && newSideKey.equals(oldSide.teamKey)) return true;   // same team (split sides)
            if (oldSide != null) oldSide.members.remove(u);
            pendingSide.remove(u);
            roster.add(u);
            names.put(u, p.getName());
            Match m = matchOf.remove(u);
            kitChoice.remove(u);
            plugin.getLogger().info("Battle Box team change: " + p.getName() + " " + oldSideKey + " -> " + newSideKey
                    + " (" + phase + ", new side " + (newSide == null ? "not in the schedule" : ChatColor.stripColor(newSide.label)) + ")");
            if (newSide == null) {
                if (m != null) { boolean wasAlive = m.alive.remove(u); m.benched.remove(u); if (wasAlive) checkAlive(m); }
                watching.add(u);
                if (m != null) watchMatch.put(u, m);
                prep(p, GameMode.SPECTATOR);
                p.teleport(m != null ? overview(m.arena, false, 0) : (phase == Phase.INTRO || phase == Phase.BUILDING ? holdSpawn() : overview(0, false, 0)));
                p.sendMessage(ChatColor.AQUA + "You were moved to " + c.sideLabel(newSideKey) + ChatColor.AQUA
                        + " - they have no matches in this Battle Box, so you spectate.");
                return true;
            }
            boolean roundNotStarted = phase == Phase.INTRO || phase == Phase.BUILDING;
            if (roundNotStarted) {
                if (!newSide.members.contains(u)) newSide.members.add(u);
                for (Match x : matches) if (x.a == newSide || x.b == newSide) matchOf.put(u, x);
                p.sendMessage(ChatColor.AQUA + "You were moved to " + newSide.label + ChatColor.AQUA + " - you play for them in the coming round.");
                return true;
            }
            // the round is fixed (even teams, kits, alive lists): leave the old match now, play for the new side next round
            if (m != null) {
                boolean wasAlive = m.alive.remove(u);
                m.benched.remove(u);
                if (wasAlive) checkAlive(m);
            }
            pendingSide.put(u, newSide);
            watching.add(u);
            Match wm = null;
            for (Match x : matches) if (x.a == newSide || x.b == newSide) { wm = x; break; }
            if (wm == null) wm = m;
            prep(p, GameMode.SPECTATOR);
            if (wm != null) {
                watchMatch.put(u, wm);
                p.teleport(overview(wm.arena, wm.isB(newSide), Math.floorMod(u.hashCode(), 3)));
            } else {
                p.teleport(overview(0, false, 0));
            }
            p.sendMessage(ChatColor.AQUA + "You were moved to " + newSide.label + ChatColor.AQUA + "! " + ChatColor.GRAY
                    + "This round is already under way - watch it, you play for them from the next round.");
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Battle Box team change of " + p.getName() + " failed: " + ex);
        }
        return true;
    }

    /**
     * A player who joins while the game runs: a team member who was not online at the start (or came back after a
     * crash) takes part. Between rounds and before the round's kit phase he is put into his side's match at once; once
     * the kit phase has begun the round is fixed (even teams, kits, alive lists), so he watches his side's arena and
     * plays from the next round start. A side that had nobody online at the start is not in the schedule: no entry.
     */
    @Override
    public boolean onLateJoin(Player p, McmGameContext c) {
        if (!isActive() || phase == Phase.IDLE || sides.isEmpty()) return false;
        UUID u = p.getUniqueId();
        Side side = null;
        for (Side s : sides) if (s.members.contains(u)) { side = s; break; }
        boolean newMember = false;
        String key = null;
        try { key = McmFx.sideKeyOf(c, p); } catch (RuntimeException ignored) { }
        if (side != null && side.teamKey != null && key != null && key.startsWith("TEAM:") && !side.teamKey.equals(key)) {
            // owner 2026-12-15: moved to another team while he was offline: he comes back on the new team
            side.members.remove(u);
            Match old = matchOf.get(u);
            if (old != null) { old.alive.remove(u); old.benched.remove(u); matchOf.remove(u); }
            side = null;
        }
        if (side == null) {
            side = pendingSide.get(u);
            if (side != null && (side.teamKey == null || !side.teamKey.equals(key))) side = null;
            if (side == null) side = teamSideFor(key);
            newMember = true;
        }
        if (side == null) return false;
        roster.add(u);
        names.put(u, p.getName());
        boolean roundNotStarted = phase == Phase.INTRO || phase == Phase.BUILDING;
        if (roundNotStarted) {
            if (newMember) {
                side.members.add(u);
                for (Match m : matches) if (m.a == side || m.b == side) matchOf.put(u, m);
            }
            prep(p, GameMode.ADVENTURE);
            p.teleport(holdSpawn());
            p.sendMessage(ChatColor.GREEN + "You're in! " + ChatColor.GRAY + "You are on " + side.label + ChatColor.GRAY + " for the coming round.");
            plugin.getLogger().info("Battle Box late join: " + p.getName() + " joins " + side.label + " before round " + (round + 1));
            return true;
        }
        // kit / fight / end of a round: watch it, play from the next round on
        Match m = matchOf.get(u);
        if (m == null) for (Match x : matches) if (x.a == side || x.b == side) { m = x; break; }
        if (newMember) pendingSide.put(u, side);
        watching.add(u);
        if (m != null) {
            watchMatch.put(u, m);
            prep(p, GameMode.SPECTATOR);
            p.teleport(overview(m.arena, m.isB(side), Math.floorMod(u.hashCode(), 3)));
        } else {
            prep(p, GameMode.SPECTATOR);
            p.teleport(overview(0, false, 0));
        }
        p.sendMessage(ChatColor.GREEN + "You're on " + side.label + ChatColor.GREEN + "! " + ChatColor.GRAY
                + "This round is already under way - watch it, you play from the next round.");
        plugin.getLogger().info("Battle Box late join: " + p.getName() + " watches round " + (round + 1) + ", plays from round " + (round + 2));
        return true;
    }

    void onQuit(Player p) {
        UUID u = p.getUniqueId();
        if (!isActive() || !roster.remove(u)) return;
        Match m = matchOf.get(u);
        if (m != null && m.alive.remove(u)) {
            Side s = m.sideOf(u);
            String msg = (s != null ? s.chat : ChatColor.WHITE) + p.getName() + ChatColor.GRAY + " left the game.";
            for (Player o : players()) if (m.contains(o.getUniqueId()) && !o.getUniqueId().equals(u)) o.sendMessage(msg);
            Bukkit.getScheduler().runTask(plugin, () -> { if (isActive()) checkAlive(m); });
        }
    }

    /** Is (b) one of the 9 centre cells of this match's arena? */
    boolean isCentreCell(Match m, Block b) {
        if (m == null || b == null || !b.getWorld().equals(world)) return false;
        Location o = arenaOrigin(world, m.arena);
        int lx = b.getX() - o.getBlockX(), ly = b.getY() - o.getBlockY(), lz = b.getZ() - o.getBlockZ();
        return theme != null ? theme.isCentreCell(geo, lx, ly, lz) : geo.isCentreCell(lx, ly, lz);
    }

    /**
     * Placement rule: alive fighter, own team's centre block, onto one of the 9 centre cells only, and only into
     * an empty cell (the cells start filled with neutral blocks, so something has to be broken first).
     */
    boolean canPlace(Player p, Block placed, Material type, boolean replacedEmpty) {
        if (!isAliveFighter(p) || !replacedEmpty) return false;
        Match m = matchOf.get(p.getUniqueId());
        DyeColor d = Side.dyeOfCentre(type);
        if (d == null || d != m.dyeOf(m.sideOf(p.getUniqueId()))) return false;
        if (woolMode != type.name().endsWith("_WOOL")) return false;
        return isCentreCell(m, placed);
    }

    /** Break rule: alive fighter, a neutral or enemy concrete/wool block on one of the 9 centre cells (not your own). */
    boolean canBreak(Player p, Block b) {
        if (!isAliveFighter(p)) return false;
        Match m = matchOf.get(p.getUniqueId());
        DyeColor d = Side.dyeOfCentre(b.getType());
        if (d == null || d == m.dyeOf(m.sideOf(p.getUniqueId()))) return false;
        if (woolMode != b.getType().name().endsWith("_WOOL")) return false;
        return isCentreCell(m, b);
    }

    void afterCentreChange(Player p) {
        Match m = matchOf.get(p.getUniqueId());
        if (m != null) Bukkit.getScheduler().runTask(plugin, () -> { checkCentre(m); updateActionBars(); });
    }

    // ---------- kit menu

    void openKitMenu(Player p) {
        Match m = matchOf.get(p.getUniqueId());
        if (m == null || phase != Phase.KIT || theme == null || m.benched.contains(p.getUniqueId())) return;
        Side s = m.sideOf(p.getUniqueId());
        Map<Kit, String> taken = new EnumMap<>(Kit.class);
        Set<UUID> online = activeIds();
        int cap = kitCap(s, online);
        Map<Kit, List<String>> holders = new EnumMap<>(Kit.class);
        for (UUID o : s.members) {
            if (o.equals(p.getUniqueId()) || !online.contains(o)) continue;
            Kit k = kitChoice.get(o);
            if (k != null) holders.computeIfAbsent(k, x -> new ArrayList<>()).add(names.getOrDefault(o, "?"));
        }
        for (Map.Entry<Kit, List<String>> e : holders.entrySet())
            if (e.getValue().size() >= cap) taken.put(e.getKey(), String.join(", ", e.getValue()));
        KitMenu.open(p, theme.id(), theme.displayName(), woolMode, m.dyeOf(s), taken, kitChoice.get(p.getUniqueId()), false);
    }

    private int kitCap(Side s, Set<UUID> online) {
        int n = 0;
        for (UUID o : s.members) if (online.contains(o)) n++;
        return Math.max(1, (n + 4) / 5);
    }

    void selectKit(Player p, Kit k) {
        if (phase != Phase.KIT) return;
        UUID u = p.getUniqueId();
        Match m = matchOf.get(u);
        if (m == null || m.benched.contains(u)) return;
        Side s = m.sideOf(u);
        if (s == null) return;
        if (kitChoice.get(u) == k) return;
        Set<UUID> online = activeIds();
        int taken = 0;
        for (UUID o : s.members) if (!o.equals(u) && online.contains(o) && kitChoice.get(o) == k) taken++;
        if (taken >= kitCap(s, online)) {
            p.sendMessage(ChatColor.RED + "A teammate already has " + k.display + ". Pick another kit.");
            McmFx.sound(p, Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            return;
        }
        kitChoice.put(u, k);
        // show the kit's items right away (they can't be used until the gates open)
        PlayerInventory inv = p.getInventory();
        inv.clear();
        DyeColor dye = m.dyeOf(s);
        dress(p, dye, k != Kit.RUNNER && k != Kit.MARKSMAN);
        int slot = 0;
        for (ItemStack it : Loadouts.items(theme.id(), k)) {
            if (it.getType() == Material.ARROW) inv.setItem(9, it); else inv.setItem(slot++, it);
        }
        inv.setItem(7, Gear.centreTool(woolMode));
        inv.setItem(8, Gear.custom(Gear.Custom.MENU, 1));
        inv.setItem(17, Gear.centreBlocks(dye, woolMode, 16));
        McmFx.sound(p, Sound.ITEM_ARMOR_EQUIP_IRON, 1f, 1f);
        p.sendMessage(ChatColor.GREEN + "You picked " + k.colored() + ChatColor.GRAY + " (" + k.role + ").");
        for (UUID o : s.members) {
            if (o.equals(u) || !online.contains(o)) continue;
            Player t = Bukkit.getPlayer(o);
            if (t == null) continue;
            t.sendMessage(s.chat + p.getName() + ChatColor.GRAY + " picked " + k.colored());
            if (t.getOpenInventory().getTopInventory().getHolder() instanceof KitMenu km && !km.inspect) openKitMenu(t);
        }
        p.closeInventory();
        updateActionBars();
    }

    // ---------- admin helpers

    /** Admin {@code /bb status}: one line for logs and bot tests. */
    String adminStatus() {
        if (!running) return "[BB] not running";
        StringBuilder sb = new StringBuilder("[BB] phase=" + phase + " round=" + (round + 1) + "/" + totalRounds + " matches=" + matches.size());
        for (Match m : matches) {
            sb.append(" | ").append(ChatColor.stripColor(m.a.label)).append(" vs ").append(ChatColor.stripColor(m.b.label))
                    .append(" alive=").append(m.aliveOf(m.a)).append("/").append(m.aliveOf(m.b)).append(" bench=");
            for (UUID u : m.benched) sb.append(names.getOrDefault(u, "?")).append(",");
            sb.append(m.done ? " done" : "");
        }
        return sb.toString();
    }

    String currentThemeId() { return theme == null ? null : theme.id(); }
    /** Chat feedback log (core 3.2.0+ optional hook; no @Override so older cores still load us). */
    public String currentMap() { return currentThemeId(); }

    /** Build one arena copy of a theme at the admin spot and teleport the player into it. */
    void adminArena(Player p, ArenaTheme t) {
        World w = ensureWorld();
        if (w == null) { p.sendMessage(ChatColor.RED + "World unavailable."); return; }
        if (adminQueue != null) adminQueue.cancel();
        adminQueue = new McmBuild.BuildQueue(plugin);
        adminTheme = t;
        ArenaGeo g = new ArenaGeo();
        Grid grid = t.generate(g, System.nanoTime(), "red", "blue", "white_concrete");
        BbOverlay.Layer layer = BbOverlay.of(t, g);
        ArenaPlacer.enqueue(adminQueue, w, ADMIN_X, ARENA_Y, ADMIN_Z, grid, slotBounds.get(-1), plugin.getLogger(), layer);
        slotBounds.put(-1, ArenaPlacer.footprint(grid, layer));
        long n = grid.count();
        p.sendMessage(ChatColor.YELLOW + "Building " + t.displayName() + " (" + n + " blocks, " + grid.distinctIds() + " block types)...");
        adminQueue.then(() -> {
            if (!p.isOnline()) return;
            double[] pv = t.previewLocation(g);
            p.teleport(new Location(w, ADMIN_X + pv[0], ARENA_Y + pv[1], ADMIN_Z + pv[2], (float) pv[3], (float) pv[4]));
            p.sendMessage(ChatColor.GREEN + "Built " + t.displayName() + ". " + ChatColor.GRAY + t.layoutNotes());
        }).start();
    }

    Location adminMin() {
        ArenaGeo g = new ArenaGeo();
        int[] mn = adminTheme != null ? adminTheme.minBounds(g) : new int[]{g.minX, g.minY, g.minZ};
        return new Location(ensureWorld(), ADMIN_X + mn[0], ARENA_Y + mn[1], ADMIN_Z + mn[2]);
    }

    Location adminMax() {
        ArenaGeo g = new ArenaGeo();
        int[] mx = adminTheme != null ? adminTheme.maxBounds(g) : new int[]{g.maxX, g.maxY, g.maxZ};
        return new Location(ensureWorld(), ADMIN_X + mx[0], ARENA_Y + mx[1], ADMIN_Z + mx[2]);
    }

    void cancelAdmin() {
        if (adminQueue != null) { adminQueue.cancel(); adminQueue = null; }
    }

    // =====================================================================
    // ticking + HUD
    // =====================================================================

    private void fastTick() {
        if (!running || world == null) return;
        keepSpectatorsInside();
        int voidY = ARENA_Y + (theme != null ? theme.voidY() : -8);
        if (phase == Phase.FIGHT) {
            for (Match m : new ArrayList<>(matches)) {
                if (m.done) continue;
                for (UUID u : new ArrayList<>(m.alive)) {
                    Player p = Bukkit.getPlayer(u);
                    if (p == null) continue;
                    if (!p.getWorld().equals(world)) { m.alive.remove(u); checkAlive(m); continue; }
                    if (p.getLocation().getY() < voidY) eliminate(p, null, false);
                }
            }
        } else {
            for (Player p : players()) {
                if (!p.getWorld().equals(world) || p.getGameMode() == GameMode.SPECTATOR) continue;
                double y = p.getLocation().getY();
                if (y < voidY || (y < HOLD_Y - 10 && p.getLocation().getX() < HOLD_X + 40 && p.getLocation().getX() > HOLD_X - 40)) rescue(p);
            }
        }
        updateActionBars();
    }

    private void rescue(Player p) {
        Match m = matchOf.get(p.getUniqueId());
        if (m != null && phase == Phase.KIT) {
            Side s = m.sideOf(p.getUniqueId());
            double[] sp = theme != null ? theme.spawn(geo, m.isB(s), 0) : geo.spawn(m.isB(s), 0);
            p.teleport(local(m.arena, sp[0], sp[1], sp[2], (float) sp[3], 0f));
        } else if (m != null && (phase == Phase.FIGHT || phase == Phase.END)) {
            p.teleport(overview(m.arena, m.isB(m.sideOf(p.getUniqueId())), 0));
        } else {
            p.teleport(holdSpawn());
        }
        p.setFallDistance(0);
    }

    /** MCC top-bar label per phase (HUD audit #1): GAME STARTING IN, KIT SELECTION, TIME LEFT, NEXT ROUND IN. */
    private String barLabel() {
        return switch (phase) {
            case IDLE, INTRO, BUILDING -> McmGameContext.GAME_STARTING_IN;
            case KIT -> "KIT SELECTION";
            case FIGHT -> fightSeconds > 0 ? McmGameContext.TIME_LEFT : "ROUND TIME";
            case END -> round + 1 >= totalRounds ? McmGameContext.BACK_TO_HUB_IN : McmGameContext.NEXT_ROUND_IN;
        };
    }

    private void updateHud() {
        if (ctx == null) return;
        // owner 2026-12-04: MCC Battle Box sidebar = ROUNDS [n/N] only (map and coins come from the core). The phase text,
        // match rows and "Top:" are not MCC; the matchup is on the action bar and the phase on the top bar.
        List<String> lines = new ArrayList<>();
        if (phase != Phase.INTRO && phase != Phase.BUILDING) lines.add(ChatColor.WHITE + "Round " + (round + 1) + "/" + totalRounds);
        ctx.setSidebarLines(lines);
    }

    private void updateActionBars() {
        if (ctx == null || world == null) return;
        Map<Match, int[]> centre = new HashMap<>();
        if (phase == Phase.FIGHT || phase == Phase.END) for (Match m : matches) centre.put(m, centreCounts(m));
        Set<UUID> online = activeIds();
        for (Player p : players()) {
            UUID u = p.getUniqueId();
            if (!roster.contains(u)) continue;
            Match m = matchOf.get(u);
            String bar;
            if (phase == Phase.INTRO || phase == Phase.BUILDING) continue;   // top bar already shows the phase
            if (watching.contains(u)) bar = ChatColor.GRAY + "You joined during this round - watching, you play next round";
            else if (m == null) bar = ChatColor.GRAY + "Bye round - spectating";
            else if (m.benched.contains(u)) bar = ChatColor.GRAY + "Sitting out this round (team size " + m.bigSize + " vs " + m.smallSize
                    + ") - watching " + m.opponent(m.sideOf(u)).label;
            else {
                Side s = m.sideOf(u);
                Side opp = m.opponent(s);
                if (phase == Phase.KIT) {
                    StringBuilder sb = new StringBuilder();
                    Kit mine = kitChoice.get(u);
                    sb.append(ChatColor.WHITE).append("You: ").append(mine == null ? ChatColor.GRAY + "pick a kit!" : mine.colored());
                    for (UUID o : s.members) {
                        if (o.equals(u) || !online.contains(o)) continue;
                        Kit k = kitChoice.get(o);
                        sb.append(ChatColor.DARK_GRAY).append(" | ").append(ChatColor.GRAY).append(names.getOrDefault(o, "?")).append(": ")
                                .append(k == null ? ChatColor.DARK_GRAY + "-" : k.colored());
                    }
                    bar = sb.toString();
                } else {
                    int[] c = centre.getOrDefault(m, new int[]{0, 0});
                    int mine = m.isB(s) ? c[1] : c[0];
                    int theirs = m.isB(s) ? c[0] : c[1];
                    ChatColor my = Side.chatFor(m.dyeOf(s)), th = Side.chatFor(m.dyeOf(opp));
                    StringBuilder sq = new StringBuilder();
                    sq.append(my).append("■".repeat(mine)).append(ChatColor.DARK_GRAY).append("□".repeat(Math.max(0, centreCells() - mine - theirs)))
                            .append(th).append("■".repeat(theirs));
                    bar = ChatColor.WHITE + "vs " + opp.label + ChatColor.DARK_GRAY + " | " + ChatColor.WHITE + "⚔ " + ChatColor.YELLOW
                            + kills.getOrDefault(u, 0) + ChatColor.DARK_GRAY + " | " + my + mine + " " + sq + " " + th + theirs;
                }
            }
            McmFx.actionBar(p, bar);
        }
    }

    private String matchLine(Match m) {
        String a = shortLabel(m.a), b = shortLabel(m.b);
        int[] c = (phase == Phase.FIGHT || phase == Phase.END) ? centreCounts(m) : new int[]{0, 0};
        String tail = "";
        if (m.done) tail = m.winner == null ? ChatColor.YELLOW + " =" : (m.winner == m.a ? ChatColor.GREEN + " ◀" : ChatColor.GREEN + " ▶");
        return a + " " + ChatColor.WHITE + c[0] + ChatColor.GRAY + "-" + ChatColor.WHITE + c[1] + " " + b + tail;
    }

    private static String shortLabel(Side s) {
        String plain = ChatColor.stripColor(s.label);
        if (plain.endsWith(" Team")) plain = plain.substring(0, plain.length() - 5);
        if (plain.length() > 9) plain = plain.substring(0, 9);
        return s.chat + plain;
    }

    // =====================================================================
    // helpers
    // =====================================================================

    private List<Player> players() {
        if (ctx == null) return List.of();
        return new ArrayList<>(ctx.participants());
    }

    private Set<UUID> onlineIds() {
        Set<UUID> s = new HashSet<>();
        for (Player p : players()) if (roster.contains(p.getUniqueId())) s.add(p.getUniqueId());
        return s;
    }

    /** Online players who are actually playing a match this round (benched players excluded). */
    private Set<UUID> activeIds() {
        Set<UUID> s = onlineIds();
        for (Match m : matches) s.removeAll(m.benched);
        s.removeAll(watching);   // joined after the kit phase began: watching this round, no kit, no fight, no coins
        return s;
    }

    private List<Player> inMatches() {
        List<Player> out = new ArrayList<>();
        for (Player p : players()) {
            Match m = matchOf.get(p.getUniqueId());
            if (m != null && !m.benched.contains(p.getUniqueId())) out.add(p);
        }
        return out;
    }

    private void removeEntities() {
        if (world == null) return;
        for (Entity e : new ArrayList<>(world.getEntities())) if (!(e instanceof Player)) e.remove();
    }

    static void prep(Player p, GameMode mode) {
        p.getInventory().clear();
        p.setItemOnCursor(null);
        p.closeInventory();
        p.setGameMode(mode);
        for (PotionEffect e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());
        AttributeInstance max = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        p.setHealth(max != null ? max.getValue() : 20.0);
        p.setFoodLevel(20);
        p.setSaturation(5f);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setAbsorptionAmount(0);
        p.setArrowsInBody(0);
    }

    private static void cleanPlayer(Player p) {
        p.getInventory().clear();
        p.setItemOnCursor(null);
        p.closeInventory();
        for (PotionEffect e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());
        p.setFireTicks(0);
        if (p.getGameMode() == GameMode.SPECTATOR) p.setGameMode(GameMode.SURVIVAL);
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

    private void publishResultDetail() {
        try {
            java.util.Map<String, Object> d = new java.util.LinkedHashMap<>();
            d.put("rounds", new java.util.ArrayList<>(resultRounds));
            if (resultBadge != null) d.put("badge", resultBadge);
            com.mcm.api.McmApi.putResultDetail("battlebox", d);
        } catch (NoSuchMethodError | NoClassDefFoundError | RuntimeException ignored) { }
    }

    // ---- championship results: matches, winners and survivors of each round
    private java.util.Map<String, Object> curResultRound;

    /** Bare team name as the core uses it ("Red"), or the squad label for ad-hoc squads. */
    private static String resultTeamName(Side s) {
        if (s.teamKey != null && s.teamKey.startsWith("TEAM:")) return s.teamKey.substring(5);
        return ChatColor.stripColor(s.label);
    }

    private String resultPlayerName(UUID u) {
        String n = names.get(u);
        if (n == null) { Player p = Bukkit.getPlayer(u); if (p != null) n = p.getName(); }
        if (n == null) n = Bukkit.getOfflinePlayer(u).getName();
        return n == null ? u.toString().substring(0, 8) : n;
    }

    /** Who was still alive on each side the moment the match was decided. */
    private void snapshotAlive(Match m) {
        try {
            m.endAliveA = new ArrayList<>();
            m.endAliveB = new ArrayList<>();
            for (UUID u : m.alive) {
                if (m.a.members.contains(u)) m.endAliveA.add(resultPlayerName(u));
                else if (m.b.members.contains(u)) m.endAliveB.add(resultPlayerName(u));
            }
        } catch (RuntimeException ignored) { }
    }

    /** Writes this round's matches and byes into the round entry and republishes the cumulative record. */
    private void fillRoundResult() {
        try {
            if (curResultRound == null) return;
            List<Object> ms = new ArrayList<>();
            List<Object> notes = new ArrayList<>();
            for (Match m : matches) {
                if (m.b.dummy || m.a.dummy) continue;              // practice match
                if ("skipped by admin".equals(m.result)) continue;
                String ta = resultTeamName(m.a), tb = resultTeamName(m.b);
                List<String> aa = m.endAliveA != null ? m.endAliveA : new ArrayList<>();
                List<String> ab = m.endAliveB != null ? m.endAliveB : new ArrayList<>();
                if (ta.equals(tb) || (m.a.teamKey != null && m.a.teamKey.equals(m.b.teamKey))) {
                    notes.add(ChatColor.stripColor(m.a.label) + " vs " + ChatColor.stripColor(m.b.label) + " (split team): "
                            + (m.winner == null ? "draw" : ChatColor.stripColor(m.winner.label) + " won"));
                    continue;
                }
                Map<String, Object> e = new java.util.LinkedHashMap<>();
                e.put("teams", new ArrayList<Object>(List.of(ta, tb)));
                e.put("winner", m.winner == null ? null : resultTeamName(m.winner));
                Map<String, Object> alive = new java.util.LinkedHashMap<>();
                alive.put(ta, new ArrayList<Object>(aa));
                alive.put(tb, new ArrayList<Object>(ab));
                e.put("alive", alive);
                ms.add(e);
            }
            List<Object> by = new ArrayList<>();
            for (Side s : byes) if (!s.dummy) by.add(resultTeamName(s));
            curResultRound.put("matches", ms);
            curResultRound.put("byes", by);
            if (!notes.isEmpty()) curResultRound.put("text", notes);
            publishResultDetail();
        } catch (RuntimeException ignored) { }
    }
}
