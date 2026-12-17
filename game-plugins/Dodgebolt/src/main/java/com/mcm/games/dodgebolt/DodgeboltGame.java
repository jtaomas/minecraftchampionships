package com.mcm.games.dodgebolt;

import com.mcm.api.McmApi;
import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.*;

/**
 * Dodgebolt, the championship finale, following MCC's rules (research: game-plugins/research/mcc_archive/dodgebolt/db-1):
 * two sides on either half of a pool arena, one bow each, only two arrows ("bolts") in play, one hit eliminates,
 * the deck shrinks into the lava as kills happen and shots are fired, first to 3 round wins.
 */
public final class DodgeboltGame implements McmGame, Listener {

    public static final String ID = "dodgebolt";
    public static final String WORLD = "mcc_" + ID;
    /** custom_model_data values the server pack maps to the Dodgebolt bow and bolt models (build_pack.py, "Dodgebolt" section). */
    public static final int BOW_MODEL = 7301, BOLT_MODEL = 7302, HOLDER_MODEL = 7303;
    private static final String TAG = "mcm_dodgebolt";

    private enum State { IDLE, COUNTDOWN, LIVE, ROUND_END, CELEBRATE }

    /** One of the two finalist groups. key is a ctx side key, or null if a single side was split in two. */
    private static final class Group {
        final String key;
        final String name;
        final ChatColor color;
        final DyeColor dye;
        final List<UUID> members = new ArrayList<>();
        Group(String key, String name, ChatColor color, DyeColor dye) {
            this.key = key; this.name = name; this.color = color; this.dye = dye;
        }
        String label() { return color + "" + ChatColor.BOLD + name + ChatColor.RESET; }
    }

    private final DodgeboltPlugin plugin;
    private final NamespacedKey arrowKey;
    private final Random random = new Random();

    private McmGameContext ctx;
    private State state = State.IDLE;
    private World world;
    private Arena arena;
    private final Group[] groups = new Group[2];
    private final Map<UUID, Integer> groupOf = new HashMap<>();
    /** When one side was split into two finalist halves: that side's key (a late member of it joins a half). */
    private String splitKey;
    private final Set<UUID> alive = new HashSet<>();
    /**
     * owner 2026-12-17 (Pink Parrots may have 6 players): a finalist side bigger than a full team ({@code teams.size}) sits
     * its extra players out each round, so 6 vs 4 is played 4v4. Normal 3-4 player teams never bench (4 vs 3 stays 4v3).
     * Who sits out rotates: the fewest rounds benched first, random among them.
     */
    private final Set<UUID> benched = new HashSet<>();
    private final Map<UUID, Integer> benchCount = new HashMap<>();
    /** Players a side may field this round (a late finalist does not join past it). */
    private final int[] roundCap = {Integer.MAX_VALUE, Integer.MAX_VALUE};
    private final Set<UUID> arrowItems = new HashSet<>();
    private final Set<UUID> arrowEntities = new HashSet<>();
    private final Map<UUID, ItemDisplay> indicators = new HashMap<>();
    private final List<BukkitTask> tasks = new ArrayList<>();
    private final int[] score = new int[2];
    private final int[] matchElims = new int[2];
    private final Map<UUID, Integer> kills = new HashMap<>();
    // match log for the championship results page (McmApi.putResultDetail)
    private final List<Map<String, Object>> roundLog = new ArrayList<>();
    private List<Map<String, Object>> roundEvents = new ArrayList<>();
    private final Map<UUID, Integer> shotsBy = new HashMap<>(), deathsBy = new HashMap<>(), roundsSurvived = new HashMap<>();
    private final Map<UUID, String> nameOf = new HashMap<>();
    private int roundShotsA, roundShotsB;
    private String champion;
    private boolean testMode;      // one group empty (e.g. an admin testing alone)
    private boolean finished;
    private boolean checkQueued;
    private int round, roundsPlayed, phaseSeconds, elapsed, roundKills, roundShots, tickCount, seatCounter;
    private long generation;
    private SpectatorGuard guard;

    // shrink controller (MCC: warning, red edge, ring drops into the lava, 1 s between consecutive shrinks)
    private int pendingShrinks, shrinkWarnTicks, shrinkGapTicks, lastShrinkRequest;
    private boolean ringMarked;

    // config
    private int roundsToWin, maxRounds, roundSeconds, countdownSeconds, intermissionSeconds, arrowsInPlay;
    private int shotsPerShrink, shrinkAfterThird, maxShrink, warnTicks, blinkTicks, gapTicks, idleShrinkSeconds;
    private List<Integer> killShrinks;
    private int shrinkFullPlayers, shotsThisShrink;
    // Shrink sounds: "sound-key volume pitch" entries (vanilla or resource-pack keys), config "sounds.*".
    private static final List<String> DEFAULT_SHRINK_WARNING = List.of("minecraft:block.note_block.pling 0.8 1.2");
    private static final List<String> DEFAULT_SHRINK_DROP = List.of("minecraft:block.stone.break 1.0 0.6",
            "minecraft:block.lava.pop 0.8 0.7");
    private List<String> shrinkWarnSounds = DEFAULT_SHRINK_WARNING, shrinkDropSounds = DEFAULT_SHRINK_DROP;
    private int ptsElim, ptsRound, ptsMatch;
    private boolean declareWinner = true;
    private boolean winByTwo, crowdInStands, glowingBolts;

    public DodgeboltGame(DodgeboltPlugin plugin) {
        this.plugin = plugin;
        this.arrowKey = new NamespacedKey(plugin, "bolt");
    }

    @Override public String id() { return ID; }
    @Override public String displayName() { return "Dodgebolt"; }
    @Override public Material icon() { return Material.BOW; }
    @Override public String description() { return "The finale: top two sides duel with bows. Only two arrows, one hit and you're out, the arena shrinks. First to 3 rounds."; }
    @Override public boolean useCoreScoreboard() { return true; }

    // =================================================================== lifecycle

    /** Called at plugin enable so the world exists at startup (LESSONS: per-world combat settings). */
    void prepareWorld() {
        try { ensureWorld(); } catch (RuntimeException ex) { plugin.getLogger().warning("Could not prepare " + WORLD + ": " + ex.getMessage()); }
    }

    @Override
    public void start(McmGameContext context) {
        if (state != State.IDLE) cleanup();
        this.ctx = context;
        this.finished = false;
        generation++;
        loadConfig();
        if (guard == null) guard = new SpectatorGuard(plugin, this::spectatorZone);

        world = ensureWorld();
        arena = new Arena(world);

        pickGroups();
        arena.setDyes(groups[0].dye, groups[1].dye);
        long t0 = System.nanoTime();
        arena.buildAll();
        plugin.getLogger().info("Dodgebolt arena built in " + (System.nanoTime() - t0) / 1_000_000 + " ms");

        Arrays.fill(score, 0);
        Arrays.fill(matchElims, 0);
        kills.clear();
        roundLog.clear(); roundEvents = new ArrayList<>();
        shotsBy.clear(); deathsBy.clear(); roundsSurvived.clear(); nameOf.clear();
        champion = null;
        round = 0;
        roundsPlayed = 0;
        seatCounter = 0;
        benched.clear();
        benchCount.clear();
        Arrays.fill(roundCap, Integer.MAX_VALUE);
        publishDetail();

        // Everyone not in the finale watches from the stands.
        for (Player p : new ArrayList<>(ctx.participants())) {
            if (!groupOf.containsKey(p.getUniqueId())) toCrowd(p, null);
        }
        String vs = groups[0].label() + ChatColor.GRAY + "  vs  " + groups[1].label();
        ctx.broadcast(ChatColor.GOLD + "" + ChatColor.BOLD + "THE FINAL DUEL: DODGEBOLT! " + vs);
        ctx.broadcast(ChatColor.GRAY + "Eliminate each other with 1-shot-kill arrows. There are only ever " + arrowsInPlay
                + " arrows in play. The arena shrinks as more arrows are fired, so don't fall. First to " + roundsToWin
                + " round wins takes the crown.");
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!McmFx.packSound(p, "mcc.crowd.cheer", 0.7f, 1f)) p.playSound(p.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 0.6f, 1f);
        }
        if (testMode) ctx.broadcast(ChatColor.YELLOW + "Only one finalist group: running in test mode (rounds end on the timer).");

        repeat(this::secondTick, 20L, 20L);
        repeat(this::tick, 1L, 1L);
        startRound();
    }

    @Override
    public void stop() {
        cleanup();
    }

    private void loadConfig() {
        plugin.reloadConfig();
        FileConfiguration c = plugin.getConfig();
        roundsToWin = Math.max(1, c.getInt("rounds-to-win", 3));
        winByTwo = c.getBoolean("win-by-two", false);
        maxRounds = Math.max(roundsToWin * 2 - 1, c.getInt("max-rounds", 7));
        roundSeconds = Math.max(30, c.getInt("round-seconds", 180));
        countdownSeconds = Math.max(1, c.getInt("countdown-seconds", 3));
        intermissionSeconds = Math.max(2, c.getInt("intermission-seconds", 15));
        arrowsInPlay = Math.max(1, c.getInt("arrows-in-play", 2));
        killShrinks = c.getIntegerList("shrink.first-kills");
        if (killShrinks.isEmpty()) killShrinks = List.of(2, 2, 1);
        shrinkAfterThird = Math.max(0, c.getInt("shrink.per-later-kill", 1));
        shotsPerShrink = Math.max(0, c.getInt("shrink.shots-per-shrink", 8));
        shrinkFullPlayers = Math.max(1, c.getInt("shrink.shots-scale-players", 1));
        maxShrink = Math.max(0, Math.min(Arena.MAX_SHRINK, c.getInt("shrink.max-blocks", 8)));
        // owner 2026-12-04: MCC footage (db-3): warning = 3 half-seconds (red, off, red) = 30 ticks, ~0.6 s to the next ring
        warnTicks = Math.max(1, c.getInt("shrink.warning-ticks", 30));
        blinkTicks = Math.max(0, c.getInt("shrink.blink-ticks", 10));
        gapTicks = Math.max(0, c.getInt("shrink.gap-ticks", 12));
        idleShrinkSeconds = Math.max(0, c.getInt("shrink.idle-seconds", 30));
        shrinkWarnSounds = soundList(c, "sounds.shrink-warning", DEFAULT_SHRINK_WARNING);
        shrinkDropSounds = soundList(c, "sounds.shrink-drop", DEFAULT_SHRINK_DROP);
        crowdInStands = c.getBoolean("crowd-in-stands", true);
        glowingBolts = c.getBoolean("glowing-bolts", true);
        // MCC: "No coins are awarded in Dodgebolt. This one's for the win!" - the winner wins the event (COINS.md).
        ptsElim = c.getInt("coins.elimination", 0);
        ptsRound = c.getInt("coins.round-win", 0);
        ptsMatch = c.getInt("coins.match-win", 0);
        declareWinner = c.getBoolean("coins.winner-wins-event", true);
    }

    /** Cancel everything, remove our entities. Safe to call repeatedly. Never calls finish. */
    private void cleanup() {
        hideBanner();
        for (BukkitTask t : tasks) t.cancel();
        tasks.clear();
        removeIndicators();
        removeGameEntities();
        if (world != null) {
            for (Player p : world.getPlayers()) {
                p.getInventory().clear();
                p.setGlowing(false);
                p.setFireTicks(0);
            }
        }
        state = State.IDLE;
        alive.clear();
        groupOf.clear();
        arrowItems.clear();
        arrowEntities.clear();
        checkQueued = false;
        resetShrink();
        // The stadium stays standing between games (it is rebuilt in the match colours on the next start).
    }

    private void removeGameEntities() {
        if (world == null || Bukkit.getWorld(WORLD) == null) return;
        for (Entity e : world.getEntities()) {
            if (e instanceof Item || e instanceof AbstractArrow || e instanceof Firework
                    || (e instanceof Display && e.getScoreboardTags().contains(TAG))) e.remove();
        }
    }

    private void finishOnce(String reason) {
        if (finished) return;
        finished = true;
        McmGameContext c = ctx;
        cleanup();
        if (c != null) c.finish(reason);
    }

    private World ensureWorld() {
        World w = Bukkit.getWorld(WORLD);
        if (w == null) {
            w = new WorldCreator(WORLD).generator(new VoidGenerator()).environment(World.Environment.NORMAL)
                    .generateStructures(false).createWorld();
        }
        if (w == null) throw new IllegalStateException("Could not create world " + WORLD);
        w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        w.setGameRule(GameRule.DO_FIRE_TICK, false);
        w.setGameRule(GameRule.FALL_DAMAGE, false);
        w.setGameRule(GameRule.KEEP_INVENTORY, true);
        w.setGameRule(GameRule.ANNOUNCE_ADVANCEMENTS, false);
        w.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
        w.setGameRule(GameRule.NATURAL_REGENERATION, false);
        w.setTime(6000);
        w.setStorm(false);
        w.setThundering(false);
        w.setSpawnLocation(0, Arena.RIM_Y + 1, -(Arena.WALL_Z + 2));
        return w;
    }

    // =================================================================== picking the finalists

    private void pickGroups() {
        groupOf.clear();
        splitKey = null;
        Map<String, List<Player>> sides = ctx.sides();
        List<String> top;
        try {
            top = new ArrayList<>(ctx.topSides(2));
        } catch (Throwable t) { // older core without topSides: fall back to the two biggest sides
            top = new ArrayList<>(sides.keySet());
            top.sort((a, b) -> Integer.compare(sides.get(b).size(), sides.get(a).size()));
            if (top.size() > 2) top = top.subList(0, 2);
        }
        top.removeIf(k -> sides.get(k) == null || sides.get(k).isEmpty());

        if (top.size() >= 2) {
            for (int g = 0; g < 2; g++) {
                String key = top.get(g);
                groups[g] = makeGroup(key, ChatColor.stripColor(ctx.sideLabel(key)), colorOfSide(key), g == 1 ? groups[0] : null);
                for (Player p : sides.get(key)) groups[g].members.add(p.getUniqueId());
            }
        } else {
            // Only one side present: split its players into two halves.
            List<Player> all = new ArrayList<>(ctx.participants());
            String key = top.isEmpty() ? null : top.get(0);
            splitKey = key;
            if (key != null) all = new ArrayList<>(sides.get(key));
            String base = key == null ? "Finalists" : ChatColor.stripColor(ctx.sideLabel(key));
            ChatColor col = key == null ? ChatColor.WHITE : colorOfSide(key);
            groups[0] = makeGroup(null, base + " West", col, null);
            groups[1] = makeGroup(null, base + " East", col, groups[0]);
            Collections.shuffle(all, random);
            for (int i = 0; i < all.size(); i++) groups[i % 2].members.add(all.get(i).getUniqueId());
        }
        for (int g = 0; g < 2; g++) for (UUID u : groups[g].members) groupOf.put(u, g);
        testMode = groups[0].members.isEmpty() || groups[1].members.isEmpty();
    }

    private ChatColor colorOfSide(String key) {
        if (key.startsWith("TEAM:")) {
            ChatColor c = ctx.teamColor(key.substring(5));
            return c == null ? ChatColor.WHITE : c;
        }
        return ChatColor.WHITE;
    }

    private Group makeGroup(String key, String name, ChatColor color, Group other) {
        DyeColor dye = dyeOf(color);
        if (dye == DyeColor.WHITE || dye == DyeColor.BLACK || dye == DyeColor.LIGHT_GRAY) {
            // A white/black side would vanish on the white deck: use the classic orange vs blue.
            dye = other == null ? DyeColor.ORANGE : DyeColor.LIGHT_BLUE;
        }
        if (other != null && other.dye == dye) {
            boolean bluish = dye == DyeColor.BLUE || dye == DyeColor.LIGHT_BLUE || dye == DyeColor.CYAN;
            dye = bluish ? DyeColor.ORANGE : DyeColor.LIGHT_BLUE;
            color = bluish ? ChatColor.GOLD : ChatColor.AQUA;
        } else if (color == ChatColor.WHITE || color == ChatColor.BLACK || color == ChatColor.GRAY) {
            color = dye == DyeColor.ORANGE ? ChatColor.GOLD : ChatColor.AQUA;
        }
        return new Group(key, name, color, dye);
    }

    private static DyeColor dyeOf(ChatColor c) {
        switch (c) {
            case RED: case DARK_RED: return DyeColor.RED;
            case GOLD: return DyeColor.ORANGE;
            case YELLOW: return DyeColor.YELLOW;
            case GREEN: return DyeColor.LIME;
            case DARK_GREEN: return DyeColor.GREEN;
            case DARK_AQUA: return DyeColor.CYAN;
            case AQUA: return DyeColor.LIGHT_BLUE;
            case BLUE: case DARK_BLUE: return DyeColor.BLUE;
            case DARK_PURPLE: return DyeColor.PURPLE;
            case LIGHT_PURPLE: return DyeColor.PINK;
            case GRAY: return DyeColor.LIGHT_GRAY;
            case DARK_GRAY: return DyeColor.GRAY;
            case BLACK: return DyeColor.BLACK;
            default: return DyeColor.WHITE;
        }
    }

    // =================================================================== rounds

    private List<Player> onlineMembers(int g) {
        List<Player> out = new ArrayList<>();
        Set<UUID> present = new HashSet<>();
        for (Player p : ctx.participants()) present.add(p.getUniqueId());
        for (UUID u : groups[g].members) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.isOnline() && present.contains(u)) out.add(p);
        }
        return out;
    }

    private void startRound() {
        removeIndicators();
        removeGameEntities();
        arrowItems.clear();
        arrowEntities.clear();
        alive.clear();
        resetShrink();
        arena.resetFloor();

        List<Player> a = onlineMembers(0), b = onlineMembers(1);
        if (a.isEmpty() && b.isEmpty()) { finishOnce("No finalists left"); return; }
        if (!testMode && (a.isEmpty() || b.isEmpty())) {
            int winner = a.isEmpty() ? 1 : 0;
            ctx.broadcast(groups[1 - winner].label() + ChatColor.GRAY + " has no players left and forfeits the finale.");
            celebrate(winner);
            return;
        }
        assignBench(a, b);

        round++;
        try { if (ctx != null) ctx.hudRoundStart(); } catch (NoSuchMethodError | AbstractMethodError ignored) { }   // owner 2026-12-15: top HUD kills / crossed-out teams are per round
        clutchShown.clear();
        roundKills = 0;
        roundShots = 0;
        roundShotsA = 0; roundShotsB = 0;
        roundEvents = new ArrayList<>();
        elapsed = 0;
        for (int g = 0; g < 2; g++) {
            List<Player> list = g == 0 ? a : b;
            for (int i = 0; i < list.size(); i++) {
                Player p = list.get(i);
                preparePlayer(p, g);
                p.teleport(arena.spawn(g, i, list.size()));
                alive.add(p.getUniqueId());
                groupOf.put(p.getUniqueId(), g);   // a late finalist (joined after the round before) is a finalist from here on
            }
        }
        state = State.COUNTDOWN;
        phaseSeconds = FastTest.secs(countdownSeconds);
        McmFx.title(world.getPlayers(), ChatColor.GOLD + "" + ChatColor.BOLD + "Round " + round, scoreLine(), 5, 40, 10);
        updateSidebar();
    }

    /**
     * owner 2026-12-17: a side above a full team ({@code ctx.fullTeamSize()}) plays at most max(full team, the other side's
     * size) this round; its extra players sit out in the stands (removed from {@code a} / {@code b}). Two real teams only
     * (not a split side, not test mode).
     */
    private void assignBench(List<Player> a, List<Player> b) {
        for (UUID u : benched) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.isOnline()) p.sendMessage(ChatColor.GREEN + "You play this round.");
        }
        benched.clear();
        Arrays.fill(roundCap, Integer.MAX_VALUE);
        if (testMode || groups[0].key == null || groups[1].key == null) return;
        int full;
        try { full = Math.max(1, ctx.fullTeamSize()); } catch (Throwable t) { full = 4; }
        for (int g = 0; g < 2; g++) {
            List<Player> mine = g == 0 ? a : b, other = g == 0 ? b : a;
            int cap = Math.max(full, other.size());
            if (mine.size() <= cap) continue;
            roundCap[g] = cap;
            List<Player> left = new ArrayList<>(mine);
            List<String> sitting = new ArrayList<>();
            while (mine.size() > cap && !left.isEmpty()) {
                int min = Integer.MAX_VALUE;
                for (Player p : left) min = Math.min(min, benchCount.getOrDefault(p.getUniqueId(), 0));
                List<Player> cands = new ArrayList<>();
                for (Player p : left) if (benchCount.getOrDefault(p.getUniqueId(), 0) == min) cands.add(p);
                Player pick = cands.get(random.nextInt(cands.size()));
                left.remove(pick);
                mine.remove(pick);
                benched.add(pick.getUniqueId());
                benchCount.merge(pick.getUniqueId(), 1, Integer::sum);
                sitting.add(pick.getName());
            }
            for (UUID u : benched) {
                Player p = Bukkit.getPlayer(u);
                if (p == null || groupOf.getOrDefault(u, -1) != g) continue;
                toCrowd(p, null);
                McmFx.title(p, ChatColor.GRAY + "" + ChatColor.BOLD + "You're sitting out this round",
                        ChatColor.WHITE + "Your team has " + (sitting.size() + cap) + " players - " + cap + " play each round", 5, 60, 10);
            }
            ctx.broadcast(ChatColor.YELLOW + String.join(", ", sitting) + ChatColor.GRAY + " (" + groups[g].label() + ChatColor.GRAY
                    + ") sit" + (sitting.size() == 1 ? "s" : "") + " out round " + (round + 1) + ": " + cap + "v" + other.size() + ".");
        }
    }

    /** Online members of a group who play this round (benched players left out). */
    private List<Player> playing(int g) {
        List<Player> out = onlineMembers(g);
        out.removeIf(p -> benched.contains(p.getUniqueId()));
        return out;
    }

    private void preparePlayer(Player p, int g) {
        p.setGameMode(GameMode.ADVENTURE);
        p.getInventory().clear();
        p.setItemOnCursor(null);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setAllowFlight(false);
        p.setFlying(false);
        AttributeInstance max = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        p.setHealth(max == null ? 20.0 : max.getValue());
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setGlowing(false);
        for (org.bukkit.potion.PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        p.getInventory().setItem(0, bow(g));
        p.getInventory().setHeldItemSlot(0);
    }

    private ItemStack bow(int g) {
        ItemStack bow = new ItemStack(Material.BOW);
        ItemMeta m = bow.getItemMeta();
        m.setDisplayName(groups[g].color + "" + ChatColor.BOLD + "Dodgebolt Bow");
        m.setUnbreakable(true);
        m.setCustomModelData(BOW_MODEL);
        m.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);
        bow.setItemMeta(m);
        return bow;
    }

    /** A bolt is a spectral-arrow item with the bolt model, so the custom look never touches normal arrows. */
    private ItemStack boltStack(int amount) {
        ItemStack s = new ItemStack(Material.SPECTRAL_ARROW, amount);
        ItemMeta m = s.getItemMeta();
        m.setDisplayName(ChatColor.WHITE + "" + ChatColor.BOLD + "Bolt");
        m.setCustomModelData(BOLT_MODEL);
        m.getPersistentDataContainer().set(arrowKey, PersistentDataType.BYTE, (byte) 1);
        s.setItemMeta(m);
        return s;
    }

    private static boolean isAmmo(ItemStack s) {
        return s != null && (s.getType() == Material.SPECTRAL_ARROW || s.getType() == Material.ARROW || s.getType() == Material.TIPPED_ARROW);
    }

    private static int boltsHeld(Player p) {
        int n = 0;
        for (ItemStack s : p.getInventory().getContents()) if (isAmmo(s)) n += s.getAmount();
        if (isAmmo(p.getItemOnCursor())) n += p.getItemOnCursor().getAmount();
        return n;
    }

    private void goLive() {
        state = State.LIVE;
        elapsed = 0;
        lastShrinkRequest = 0;
        // Owner 2026-12-01: a 1v1 final shrank to the minimum in ~2 minutes, because with 2 players each always holds
        // an arrow and "1 block per 6 shots" (tuned for MCC's 4v4) fires every few seconds. Scale it by players.
        int players = aliveCount(0) + aliveCount(1);
        shotsThisShrink = shotsPerShrink <= 0 ? 0
                : shotsPerShrink * Math.max(1, Math.round(shrinkFullPlayers / (float) Math.max(1, players)));
        // MCC 22+: the side behind on score gets both arrows on their side; tied = one arrow on each side.
        if (score[0] != score[1]) {
            int loser = score[0] < score[1] ? 0 : 1;
            for (int i = 0; i < arrowsInPlay; i++) spawnArrow(loser);
            ctx.broadcast(groups[loser].label() + ChatColor.GRAY + " is behind, so both arrows drop on their side.");
        } else {
            for (int i = 0; i < arrowsInPlay; i++) spawnArrow(i % 2);
        }
        for (Player p : world.getPlayers()) p.clearTitle();   // MCC shows no GO! title (ANIMATIONS C5/G8)
        playAll("mcc.go", Sound.ENTITY_ENDER_DRAGON_GROWL, 0.8f, 1.6f);
        gameSound(world.getPlayers(), "round_start", 0.65f, 1f, null, 0f, 1f);
    }

    private void secondTick() {
        if (ctx == null || finished) return;
        switch (state) {
            case COUNTDOWN -> {
                if (phaseSeconds <= 0) { goLive(); break; }
                McmFx.countdownTitle(world.getPlayers(), "Starting in", phaseSeconds);   // MCC: cyan "Starting in" + number
                playAll("mcc.countdown", Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1f);
                ctx.setTimer(phaseSeconds, countdownSeconds, round <= 1 ? McmGameContext.GAME_STARTING_IN : McmGameContext.ROUND_STARTS_IN);
                phaseSeconds--;
            }
            case LIVE -> liveSecond();
            case ROUND_END -> {
                if (phaseSeconds > intermissionSeconds) break; // match decided, celebration pending
                // MCC: "NEXT ROUND IN: 00:17" is the top bar under the banner (frame 032733), not an action bar
                ctx.setTimer(Math.max(0, phaseSeconds), intermissionSeconds, McmGameContext.NEXT_ROUND_IN);
                if (phaseSeconds-- <= 0) startRound();
            }
            default -> { }
        }
        updateSidebar();
    }

    private void liveSecond() {
        elapsed++;
        ctx.setTimer(Math.max(0, roundSeconds - elapsed), roundSeconds, McmGameContext.TIME_LEFT);
        // Not an MCC rule (labelled default): if nothing has shrunk the arena for a while, it shrinks anyway,
        // so a round where nobody shoots still closes in.
        if (idleShrinkSeconds > 0 && elapsed - lastShrinkRequest >= idleShrinkSeconds) requestShrink(1);
        if (elapsed >= roundSeconds) endRoundByTime();
    }

    private void endRoundByTime() {
        int a = aliveCount(0), b = aliveCount(1);
        if (testMode) { endRound(a > 0 ? 0 : (b > 0 ? 1 : -1), "Time!"); return; }
        if (a > b) endRound(0, "Time! More players standing.");
        else if (b > a) endRound(1, "Time! More players standing.");
        else endRound(-1, "Time! Equal players standing.");
    }

    private int aliveCount(int g) {
        int n = 0;
        for (UUID u : alive) {
            Integer gg = groupOf.get(u);
            Player p = Bukkit.getPlayer(u);
            if (gg != null && gg == g && p != null && p.isOnline()) n++;
        }
        return n;
    }

    private void queueCheck() {
        if (checkQueued) return;
        checkQueued = true;
        later(() -> { checkQueued = false; checkRoundEnd(); }, 1L);
    }

    private void checkRoundEnd() {
        if (state != State.LIVE && state != State.COUNTDOWN) return;
        int a = aliveCount(0), b = aliveCount(1);
        boolean aOut = a == 0 && !groups[0].members.isEmpty();
        boolean bOut = b == 0 && !groups[1].members.isEmpty();
        if (aOut && bOut) endRound(-1, "Both sides wiped out!");
        else if (aOut) endRound(1, null);
        else if (bOut) endRound(0, null);
        else if (state == State.LIVE) {
            if (a == 1 && b >= 1 && !testMode) clutchNotice(0, b);
            if (b == 1 && a >= 1 && !testMode) clutchNotice(1, a);
        }
    }

    private final Set<String> clutchShown = new HashSet<>();
    private void clutchNotice(int g, int vs) {
        String k = round + ":" + g;
        if (vs < 2 || !clutchShown.add(k)) return;
        for (UUID u : alive) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && groupOf.get(u) == g) McmFx.title(p, "", ChatColor.GOLD + "Last one standing! 1v" + vs, 0, 30, 10);
        }
        gameSound(world.getPlayers(), "last_standing", 0.7f, 1f, null, 0f, 1f);
    }

    private void clearRoundObjects() {
        resetShrink();
        removeIndicators();
        removeGameEntities();
        arrowItems.clear();
        arrowEntities.clear();
        for (UUID u : alive) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) { p.getInventory().clear(); p.setItemOnCursor(null); }
        }
    }

    /** winner: 0/1, or -1 for a drawn round. */
    private void endRound(int winner, String reason) {
        if (state != State.LIVE && state != State.COUNTDOWN) return;
        state = State.ROUND_END;
        roundsPlayed++;
        clearRoundObjects();

        String sub;
        recordRound(winner, reason, false);
        if (winner >= 0) {
            score[winner]++;
            arena.setScore(score[0], score[1]);
            awardSide(winner, ptsRound, "Dodgebolt round win");
            boolean flawless = aliveCount(winner) == playing(winner).size() && !testMode;
            sub = groups[winner].label() + ChatColor.WHITE + " win the round!  " + scoreLine() + (flawless ? ChatColor.GOLD + "  FLAWLESS" : "");
            ctx.broadcast(ChatColor.GOLD + "" + groups[winner].label() + ChatColor.WHITE + " win round " + round + "!"
                    + ChatColor.GRAY + "  (" + ChatColor.stripColor(scoreLine()) + ")" + (reason != null ? ChatColor.GRAY + " " + reason : ""));
            playAll("mcc.crowd.cheer", Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1f);
            // Round sting (MCC plays its round-end music here): the winning side hears the big success cue.
            for (Player wp : onlineMembers(winner)) {
                if (!McmFx.packSound(wp, "mcc.victory.big_success", 0.45f, 1f)) wp.playSound(wp.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1f);
                McmFx.packSound(wp, GS + "round_win", 0.85f, 1f);
            }
            gameSound(onlineMembers(1 - winner), "round_lose", 0.8f, 1f, null, 0f, 1f);
            List<Player> stands = new ArrayList<>(world.getPlayers());
            stands.removeAll(onlineMembers(winner));
            stands.removeAll(onlineMembers(1 - winner));
            gameSound(stands, "round_win", 0.5f, 1f, null, 0f, 1f);
            // Match point: the crowd roars again a beat later and the title says so.
            if (!testMode && matchWinner() < 0 && score[winner] == roundsToWin - 1 && score[winner] > score[1 - winner]) {
                sub += ChatColor.RED + "" + ChatColor.BOLD + "  MATCH POINT";
                later(() -> playAll("mcc.crowd.cheer", Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 0.8f), 30L);
                later(() -> gameSound(world.getPlayers(), "match_point", 0.9f, 1f, null, 0f, 1f), 40L);
            }
        } else {
            sub = ChatColor.GRAY + "Draw. " + (reason == null ? "" : reason + " ") + scoreLine();
            ctx.broadcast(ChatColor.GOLD + "» " + ChatColor.GRAY + "Round " + round + " is a draw. " + (reason == null ? "" : reason));
        }
        // MCC: "Round Over!" in big pink letters, then "NEXT ROUND IN: 00:17".
        McmFx.title(world.getPlayers(), ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "Round Over!", sub, 5, 50, 10);
        playAll(null, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);

        int champ = matchWinner();
        if (champ >= 0) {
            phaseSeconds = Integer.MAX_VALUE; // never start another round
            later(() -> celebrate(champ), FastTest.ticks(50L));
            return;
        }
        phaseSeconds = FastTest.secs(intermissionSeconds);
        updateSidebar();
    }

    // ------------------------------------------------------------------ admin testing hooks
    // (/mcm skipwait | skip; no @Override so the jar still loads on an older core)

    private String celebrateReason = "Dodgebolt over";

    /** Ends the round countdown, the intermission, the pause before the celebration, or the celebration. */
    public boolean skipWait() {
        if (ctx == null || finished) return false;
        switch (state) {
            case COUNTDOWN -> {
                phaseSeconds = 0;
                secondTick();   // normal GO transition
                return true;
            }
            case ROUND_END -> {
                if (phaseSeconds > intermissionSeconds) {   // match decided: celebrate now (the pending call is then a no-op)
                    int champ = matchWinner();
                    if (champ < 0) return false;
                    celebrate(champ);
                } else {
                    phaseSeconds = 0;
                    secondTick();   // normal next-round transition
                }
                return true;
            }
            case CELEBRATE -> {
                finishOnce(celebrateReason);
                return true;
            }
            default -> { return false; }
        }
    }

    /** Ends the current round now: no winner, no score, no points; the next round starts (first-to-N, so no "last" round). */
    public boolean skipRound() {
        if (ctx == null || finished) return false;
        if (state == State.ROUND_END) return phaseSeconds <= intermissionSeconds && skipWait();
        if (state != State.COUNTDOWN && state != State.LIVE) return false;
        state = State.ROUND_END;
        clearRoundObjects();
        ctx.broadcast(ChatColor.GRAY + "Round " + round + " was skipped by an admin (no score, no coins).");
        recordRound(-1, "Skipped by an admin", true);
        phaseSeconds = 0;
        secondTick();   // the normal intermission end: startRound()
        return true;
    }

    /** Returns the champion index if the match is decided, else -1. */
    private int matchWinner() {
        for (int g = 0; g < 2; g++) {
            int lead = score[g] - score[1 - g];
            if (score[g] >= roundsToWin && (!winByTwo || lead >= 2)) return g;
        }
        if (roundsPlayed >= maxRounds) {
            if (score[0] != score[1]) return score[0] > score[1] ? 0 : 1;
            if (matchElims[0] != matchElims[1]) return matchElims[0] > matchElims[1] ? 0 : 1;
            if (groups[0].key != null && groups[1].key != null) {
                int pa = ctx.sidePoints(groups[0].key), pb = ctx.sidePoints(groups[1].key);
                if (pa != pb) return pa > pb ? 0 : 1;
            }
            return 0;
        }
        return -1;
    }

    // ------------------------------------------------------------------ results page log

    /** One finished round for the results page. Called before the score is updated (score[] is the score before it). */
    private void recordRound(int winner, String reason, boolean skipped) {
        try {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("round", round);
            r.put("winner", winner >= 0 ? groups[winner].name : null);
            r.put("skipped", skipped);
            if (reason != null) r.put("reason", org.bukkit.ChatColor.stripColor(reason));
            int a = score[0] + (winner == 0 ? 1 : 0), b = score[1] + (winner == 1 ? 1 : 0);
            r.put("score", new ArrayList<>(List.of(a, b)));
            r.put("seconds", elapsed);
            r.put("shots", new ArrayList<>(List.of(roundShotsA, roundShotsB)));
            List<Object> left = new ArrayList<>();
            for (int g = 0; g < 2; g++) {
                List<Object> names = new ArrayList<>();
                for (Player p : onlineMembers(g)) if (alive.contains(p.getUniqueId())) {
                    names.add(p.getName());
                    roundsSurvived.merge(p.getUniqueId(), 1, Integer::sum);
                }
                left.add(names);
            }
            r.put("standing", left);
            r.put("flawless", winner >= 0 && !testMode && aliveCount(winner) == playing(winner).size());
            r.put("events", roundEvents);
            roundLog.add(r);
            roundEvents = new ArrayList<>();
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Dodgebolt: could not log round " + round + ": " + ex.getMessage());
        }
        publishDetail();
    }

    /** The whole match so far, for results/mcc<N>.json (games[i].detail). */
    private void publishDetail() {
        try {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("type", "dodgebolt");
            List<Object> sides = new ArrayList<>();
            for (int g = 0; g < 2; g++) {
                Group gr = groups[g];
                if (gr == null) { sides.add(null); continue; }
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("key", gr.key);
                m.put("name", gr.name);
                m.put("color", gr.color.name());
                m.put("roundsWon", score[g]);
                m.put("eliminations", matchElims[g]);
                List<Object> pl = new ArrayList<>();
                for (Map.Entry<UUID, Integer> e : groupOf.entrySet()) {
                    if (e.getValue() != g) continue;
                    UUID u = e.getKey();
                    String n = nameOf.get(u);
                    if (n == null) { OfflinePlayer op = Bukkit.getOfflinePlayer(u); n = op.getName(); if (n != null) nameOf.put(u, n); }
                    Map<String, Object> pm = new LinkedHashMap<>();
                    pm.put("uuid", u.toString());
                    pm.put("name", n == null ? u.toString().substring(0, 8) : n);
                    pm.put("kills", kills.getOrDefault(u, 0));
                    pm.put("deaths", deathsBy.getOrDefault(u, 0));
                    pm.put("shots", shotsBy.getOrDefault(u, 0));
                    pm.put("roundsSurvived", roundsSurvived.getOrDefault(u, 0));
                    pl.add(pm);
                }
                m.put("players", pl);
                sides.add(m);
            }
            d.put("sides", sides);
            d.put("roundsToWin", roundsToWin);
            d.put("maxRounds", maxRounds);
            d.put("champion", champion);
            d.put("rounds", new ArrayList<>(roundLog));
            McmApi.putResultDetail(ID, d);
        } catch (Throwable t) {
            plugin.getLogger().warning("Dodgebolt: could not publish the match log: " + t.getMessage());
        }
    }

    private void celebrate(int w) {
        if (state == State.CELEBRATE || finished) return;
        state = State.CELEBRATE;
        clearRoundObjects();
        awardSide(w, ptsMatch, "Dodgebolt champions");
        champion = groups[w].name;
        publishDetail();
        if (declareWinner && groups[w].key != null) ctx.setEventWinner(groups[w].key);
        Group g = groups[w];
        String bar = g.color + "" + ChatColor.BOLD + "==============================";
        ctx.broadcast(bar);
        ctx.broadcast(ChatColor.GOLD + "" + ChatColor.BOLD + "  ♛ " + g.label() + ChatColor.GOLD + ChatColor.BOLD + " TAKE THE CROWN!");
        ctx.broadcast(ChatColor.GRAY + "  Final score " + ChatColor.stripColor(scoreLine()));
        UUID best = null;
        for (Map.Entry<UUID, Integer> e : kills.entrySet()) if (best == null || e.getValue() > kills.get(best)) best = e.getKey();
        if (best != null) {
            OfflinePlayer bp = Bukkit.getOfflinePlayer(best);
            ctx.broadcast(ChatColor.GRAY + "  Sharpest shot: " + ChatColor.WHITE + bp.getName() + ChatColor.GRAY + " (" + kills.get(best) + " eliminations)");
        }
        ctx.broadcast(bar);
        // MCC: gold crown above the team name in team colour, "TAKE THE CROWN" underneath, over the live arena.
        McmFx.title(Bukkit.getOnlinePlayers(), ChatColor.GOLD + "♛ " + g.label() + ChatColor.GOLD + " ♛",
                ChatColor.GOLD + "" + ChatColor.BOLD + "TAKE THE CROWN", 10, 120, 20);
        for (Player p : Bukkit.getOnlinePlayers()) {
            McmFx.packSound(p, GS + "champion", 1f, 1f);   // fanfare + confetti cannons + roar; the MCC win music, crowd and success cue sit under it
            if (!McmFx.packSound(p, "mcc.victory.win", 0.8f, 1f)) p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            McmFx.packSound(p, "mcc.crowd.cheer", 0.6f, 1f);
            McmFx.packSound(p, "mcc.victory.big_success", 0.4f, 1f);
        }
        for (int k = 1; k <= 3; k++) {
            later(() -> { for (Player p : Bukkit.getOnlinePlayers()) McmFx.packSound(p, "mcc.crowd.cheer", 0.5f, 1f); }, 60L * k);
        }
        // The champions stand in the middle of their half for the fireworks; everyone else stays in the stands.
        List<Player> champs = onlineMembers(w);
        arena.resetFloor();
        for (int i = 0; i < champs.size(); i++) {
            Player p = champs.get(i);
            p.getInventory().clear();
            p.setGameMode(GameMode.ADVENTURE);
            p.setGlowing(true);
            Location l = arena.spawn(w, i, champs.size()).clone();
            l.setZ(w == 0 ? -9.5 : 10.5);
            p.teleport(l);
        }
        final Color c1 = g.dye.getFireworkColor();
        final int[] n = {0};
        repeat(() -> {
            if (n[0]++ >= 16) return;
            for (int k = 0; k < 3; k++) {
                double x = -10 + random.nextDouble() * 20;
                double z = (random.nextBoolean() ? -1 : 1) * (3 + random.nextDouble() * 12);
                launchFirework(new Location(world, x, Arena.FLOOR_Y + 1, z), c1);
            }
        }, 5L, 10L);
        celebrateReason = ChatColor.stripColor(g.name) + " won Dodgebolt " + score[w] + "-" + score[1 - w];
        later(() -> finishOnce(celebrateReason), FastTest.ticks(200L));
        updateSidebar();
    }

    private void launchFirework(Location l, Color c) {
        try {
            McmFx.teamFirework(l, c, random.nextBoolean());
        } catch (Throwable t) { // older core
            Firework fw = l.getWorld().spawn(l, Firework.class);
            FireworkMeta m = fw.getFireworkMeta();
            m.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL_LARGE).withColor(c).withFade(Color.WHITE).trail(true).build());
            m.setPower(1);
            fw.setFireworkMeta(m);
        }
    }

    private void awardSide(int g, int perPlayer, String reason) {
        if (perPlayer <= 0) return;
        Group grp = groups[g];
        List<Player> online = onlineMembers(g);
        if (online.isEmpty()) return;
        if (grp.key != null) {
            List<Player> sideNow = ctx.sides().get(grp.key);
            int n = sideNow == null ? online.size() : Math.max(1, sideNow.size());
            ctx.addSidePoints(grp.key, perPlayer * n, reason);
        } else {
            for (Player p : online) ctx.addPoints(p.getUniqueId(), perPlayer, reason);
        }
    }

    // =================================================================== eliminations

    private void eliminate(Player victim, Player shooter, boolean fell) {
        UUID v = victim.getUniqueId();
        if (!alive.remove(v)) return;
        Integer g = groupOf.get(v);
        if (g == null) return;
        roundKills++;
        removeIndicator(v);
        // Arrows the victim was holding drop back into play on their own side.
        int held = boltsHeld(victim);
        victim.getInventory().clear();
        victim.setItemOnCursor(null);
        Location at = victim.getLocation();
        for (int i = 0; i < held; i++) {
            if (fell) spawnArrow(g);
            else dropBolt(at.clone().add(0, 0.3, 0), -1, false);
        }

        world.spawnParticle(Particle.FIREWORK, at.clone().add(0, 1, 0), 40, 0.3, 0.6, 0.3, 0.05);
        world.spawnParticle(Particle.WAX_OFF, at.clone().add(0, 1, 0), 20, 0.4, 0.6, 0.4, 0.5);
        if (fell) gameSoundAt(at, "lava_fall", 0.9f, 1f, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1.5f, 1f);
        else gameSoundAt(at, "arrow_hit", 1f, jitter(1f), Sound.ENTITY_FIREWORK_ROCKET_BLAST, 1.5f, 1f);
        gameSoundAt(at, "player_out", 0.7f, 1f, null, 0f, 1f);   // everyone in the arena hears the knock-out
        String vName = groups[g].color + victim.getName();
        try {
            nameOf.put(v, victim.getName());
            deathsBy.merge(v, 1, Integer::sum);
            Map<String, Object> ev = new LinkedHashMap<>();
            ev.put("t", elapsed);
            ev.put("victim", victim.getName());
            ev.put("victimSide", groups[g].name);
            if (shooter != null) {
                nameOf.put(shooter.getUniqueId(), shooter.getName());
                Integer sg0 = groupOf.get(shooter.getUniqueId());
                ev.put("by", shooter.getName());
                ev.put("bySide", sg0 == null ? null : groups[sg0].name);
                ev.put("how", "shot");
            } else ev.put("how", fell ? "lava" : "out");
            roundEvents.add(ev);
        } catch (RuntimeException ignored) { }
        if (shooter != null) {
            Integer sg = groupOf.get(shooter.getUniqueId());
            if (sg != null) matchElims[sg]++;
            kills.merge(shooter.getUniqueId(), 1, Integer::sum);
            if (ptsElim > 0) ctx.addKillCoins(shooter.getUniqueId(), ptsElim, v, victim.getName(), "You eliminated " + victim.getName());
            String sName = (sg == null ? ChatColor.WHITE : groups[sg].color) + shooter.getName();
            ctx.broadcast(ChatColor.DARK_GRAY + "☠ " + vName + ChatColor.GRAY + " was tagged by " + sName);
            if (ptsElim <= 0) McmFx.title(shooter, "", ChatColor.GREEN + "Eliminated " + vName, 0, 25, 5);
            // MCC kill cue: the shooter hears the kill confirm, the shooter's teammates a softer "teammate down" cue.
            if (!McmFx.packSound(shooter, "mcc.kill", 1f, 1f)) shooter.playSound(shooter.getLocation(), Sound.ENTITY_ARROW_HIT_PLAYER, 1f, 1f);
            if (sg != null) for (Player mate : onlineMembers(sg)) {
                if (!mate.getUniqueId().equals(shooter.getUniqueId())) McmFx.packSound(mate, "mcc.teammate_down", 0.8f, 1f);
            }
        } else {
            matchElims[1 - g]++;
            ctx.broadcast(ChatColor.DARK_GRAY + "☠ " + vName + ChatColor.GRAY + (fell ? " fell into the lava" : " is out"));
        }
        if (!McmFx.packSound(victim, "mcc.death", 1f, 1f)) victim.playSound(victim.getLocation(), Sound.ENTITY_PLAYER_HURT, 1f, 0.8f);
        McmFx.packSound(victim, GS + "player_out_self", 0.6f, 1f);   // the victim also gets a low "you're out" drop
        // The stands react to every elimination (spectators and finalists hear it, quieter than the cheer for a round).
        if (state == State.LIVE) for (Player sp : world.getPlayers()) {
            if (!sp.equals(victim)) McmFx.packSound(sp, "mcc.crowd.cheer", 0.3f, 1.15f);
        }
        // MCC has no victim title (HUD audit, Dodgebolt "Elimination title"): the chat line + sound are the feedback
        victim.setFireTicks(0);
        toCrowd(victim, arena.rimSpot(g, seatCounter++));

        // MCC: the arena shrinks for kills (2, 2, 1 for the first three, then 1 per kill), capped at 8 blocks.
        if (state == State.LIVE) {
            int n = roundKills <= killShrinks.size() ? killShrinks.get(roundKills - 1) : shrinkAfterThird;
            requestShrink(n);
        }
        queueCheck();
        updateSidebar();
    }

    /** Out players, non-finalists and late joiners watch from the stands (or in spectator mode if crowd-in-stands is off). */
    private void toCrowd(Player p, Location at) {
        if (p == null || !p.isOnline()) return;
        removeIndicator(p.getUniqueId());
        Location spot = at != null ? at : arena.seat(seatCounter++);
        if (!crowdInStands) {
            SpectatorGuard.makeSpectator(p, overview());
            return;
        }
        p.closeInventory();
        p.getInventory().clear();
        p.setItemOnCursor(null);
        for (org.bukkit.potion.PotionEffect pe : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(pe.getType());
        p.setFireTicks(0);
        p.setFallDistance(0f);
        p.setGlowing(false);
        if (p.isInsideVehicle()) p.leaveVehicle();
        p.setVelocity(new Vector());
        p.setGameMode(GameMode.ADVENTURE);
        p.setAllowFlight(false);
        p.teleport(spot);
        // Spectators can see who carries an arrow.
        for (ItemDisplay d : indicators.values()) p.showEntity(plugin, d);
    }

    /** Spectator-mode fallback: above the stands opposite the scoreboards. */
    private Location overview() {
        return new Location(world, -(Arena.WALK_X + 2) + 0.5, Arena.RIM_Y + 9, 0.5, -90f, 30f);
    }

    private SpectatorGuard.Zone spectatorZone(Player p) {
        if (state == State.IDLE || world == null || !p.getWorld().equals(world)) return null;
        org.bukkit.util.BoundingBox box = new org.bukkit.util.BoundingBox(
                -Arena.WALK_X - Arena.TIERS - 1, Arena.FLOOR_Y - 4, -Arena.WALK_Z - Arena.TIERS - 1,
                Arena.WALK_X + Arena.TIERS + 2, Arena.OUTER_TOP + 25, Arena.WALK_Z + Arena.TIERS + 2);
        return new SpectatorGuard.Zone(world, box, overview());
    }

    // =================================================================== shrinking

    private void resetShrink() {
        pendingShrinks = 0;
        shrinkWarnTicks = 0;
        shrinkGapTicks = 0;
        ringMarked = false;
    }

    /** Queue n one-block shrinks (never beyond the cap). */
    private void requestShrink(int n) {
        if (state != State.LIVE || n <= 0 || arena == null) return;
        lastShrinkRequest = elapsed;
        int queued = arena.shrunk() + (ringMarked ? 1 : 0) + pendingShrinks;
        pendingShrinks += Math.max(0, Math.min(n, maxShrink - queued));
    }

    private void shrinkTick() {
        if (state != State.LIVE) return;
        if (ringMarked) {
            if (--shrinkWarnTicks > 0) {
                // owner 2026-12-04: MCC Pride 25 POV (db-3): red ring on 10 ticks, off 10, on 10, then it drops at once.
                int el = warnTicks - shrinkWarnTicks;
                if (blinkTicks > 0 && el % blinkTicks == 0) {
                    boolean red = (el / blinkTicks) % 2 == 0;
                    arena.flashRing(red);
                    if (red) playShrinkSounds(shrinkWarnSounds, "shrink_warning", 0.7f);       // one beep per red pulse
                }
                return;
            }
            arena.dropRing(plugin);
            ringMarked = false;
            shrinkGapTicks = gapTicks;
            playShrinkSounds(shrinkDropSounds, "shrink", 0.9f);
            updateSidebar();
            return;
        }
        if (shrinkGapTicks > 0) { shrinkGapTicks--; return; }
        if (pendingShrinks <= 0) return;
        pendingShrinks--;
        if (arena.shrunk() >= maxShrink || !arena.markNextRing()) { pendingShrinks = 0; return; }
        ringMarked = true;
        shrinkWarnTicks = warnTicks;
        // MCC chat line, sent once per one-block shrink (so twice in a row for a two-block shrink).
        for (Player p : world.getPlayers()) p.sendMessage(ChatColor.RED + "⚠ " + ChatColor.RED + "The arena is about to shrink!");
        ctx.banner(world.getPlayers(), McmGameContext.BANNER_SHRINK, "ARENA\nSHRINKING!");   // owner 2026-12-16: MCC event banner
        // (the first red pulse beeps here, with the chat line; the second at tick 2 x blink-ticks)
        playShrinkSounds(shrinkWarnSounds, "shrink_warning", 0.7f);
    }

    private static List<String> soundList(FileConfiguration c, String path, List<String> def) {
        if (!c.contains(path)) return def;
        List<String> l = c.isList(path) ? c.getStringList(path) : List.of(String.valueOf(c.getString(path, "")));
        List<String> out = new ArrayList<>();
        for (String e : l) if (e != null && !e.isBlank()) out.add(e.trim());
        return out;
    }

    /** Shrink cue: the pack sound for players who have it, the configured vanilla entries (sounds.shrink-*) for everyone else. */
    private void playShrinkSounds(List<String> vanillaEntries, String moment, float vol) {
        if (world == null) return;
        List<Player> plain = McmFx.packSound(world.getPlayers(), GS + moment, vol, 1f);
        if (!plain.isEmpty()) playSounds(vanillaEntries, plain);
    }


    /** Plays each "key volume pitch" entry to the given players (heard the same everywhere). */
    private void playSounds(List<String> entries, Collection<? extends Player> to) {
        if (world == null) return;
        for (String e : entries) {
            String[] parts = e.split("\\s+");
            float vol = 1f, pitch = 1f;
            try {
                if (parts.length > 1) vol = Float.parseFloat(parts[1]);
                if (parts.length > 2) pitch = Float.parseFloat(parts[2]);
            } catch (NumberFormatException ignored) { }
            for (Player p : to) p.playSound(p.getLocation(), parts[0], SoundCategory.MASTER, vol, pitch);
        }
    }

    // =================================================================== arrows

    private void spawnArrow(int side) {
        if (arena == null || world == null) return;
        Location l = arena.arrowSpot(side);
        dropBolt(l, -1, true);
    }

    /** Drop a single bolt item. lastSide = side that last fired it (-1 unknown). */
    private Item dropBolt(Location l, int lastSide, boolean effect) {
        Item it = world.dropItem(l, boltStack(1));
        it.setVelocity(new Vector(0, 0, 0));
        it.setGlowing(glowingBolts);
        it.setUnlimitedLifetime(true);
        it.setPickupDelay(5);
        it.addScoreboardTag(TAG);
        if (lastSide >= 0) it.getPersistentDataContainer().set(arrowKey, PersistentDataType.INTEGER, lastSide);
        arrowItems.add(it.getUniqueId());
        if (effect) {
            world.spawnParticle(Particle.END_ROD, l, 15, 0.2, 0.4, 0.2, 0.02);
            gameSoundAt(l, "arrow_spawn", 0.75f, 1f, Sound.ENTITY_ITEM_PICKUP, 1f, 0.5f);
        }
        return it;
    }

    private int countArrows() {
        int n = 0;
        for (UUID u : arrowItems) { Entity e = Bukkit.getEntity(u); if (e instanceof Item i && e.isValid()) n += i.getItemStack().getAmount(); }
        for (UUID u : arrowEntities) { Entity e = Bukkit.getEntity(u); if (e != null && e.isValid()) n++; }
        for (UUID u : alive) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) n += boltsHeld(p);
        }
        return n;
    }

    private int fewerArrowsSide() {
        int[] c = new int[2];
        for (UUID u : arrowItems) {
            Entity e = Bukkit.getEntity(u);
            if (e != null && e.isValid()) c[Arena.sideOfZ(e.getLocation().getZ())]++;
        }
        for (UUID u : alive) {
            Player p = Bukkit.getPlayer(u);
            Integer g = groupOf.get(u);
            if (p != null && g != null) c[g] += boltsHeld(p);
        }
        return c[0] <= c[1] ? 0 : 1;
    }

    /** Side an arrow lost at l goes back to: the half it was lost over, or the side that did not shoot it. */
    private int homeSide(Location l, Integer lastShooterSide) {
        if (Math.abs(l.getX() - 0.5) <= Arena.WALL_X + 1 && !Arena.onCentreLine(l.getZ())) return Arena.sideOfZ(l.getZ());
        return lastShooterSide != null ? 1 - lastShooterSide : fewerArrowsSide();
    }

    private static boolean inLava(Entity e) {
        Location l = e.getLocation();
        return l.getY() < Arena.FLOOR_Y + 0.5 || l.getBlock().getType() == Material.LAVA;
    }

    /** Every tick: shrink timing, arrow trails, holder indicators; every 5 ticks: arrow and player upkeep. */
    private void tick() {
        if (ctx == null || world == null || state == State.IDLE) return;
        tickCount++;
        shrinkTick();
        if (state == State.LIVE) {
            for (UUID u : arrowEntities) {
                Entity e = Bukkit.getEntity(u);
                if (e instanceof AbstractArrow a && a.isValid() && !a.isInBlock())
                    world.spawnParticle(Particle.END_ROD, a.getLocation(), 1, 0, 0, 0, 0);
            }
            updateIndicators();
        }
        if (tickCount % 5 == 0) upkeep();
    }

    private void upkeep() {
        if (state == State.LIVE) {
            for (Iterator<UUID> it = arrowItems.iterator(); it.hasNext(); ) {
                Entity e = Bukkit.getEntity(it.next());
                if (e == null || !e.isValid()) { it.remove(); continue; }
                Location l = e.getLocation();
                if (inLava(e) || !Arena.inPool(l)) {
                    Integer last = e.getPersistentDataContainer().get(arrowKey, PersistentDataType.INTEGER);
                    int amount = ((Item) e).getItemStack().getAmount();
                    int to = homeSide(l, last);
                    e.remove();
                    it.remove();
                    for (int i = 0; i < amount; i++) spawnArrow(to);
                }
            }
            for (UUID u : new ArrayList<>(arrowEntities)) {
                Entity e = Bukkit.getEntity(u);
                if (e == null || !e.isValid()) { arrowEntities.remove(u); continue; }
                if (e.getTicksLived() > 200 || inLava(e) || !Arena.inPool(e.getLocation())) {
                    Integer last = e.getPersistentDataContainer().get(arrowKey, PersistentDataType.INTEGER);
                    arrowEntities.remove(u);
                    Location l = e.getLocation();
                    e.remove();
                    spawnArrow(homeSide(l, last));
                }
            }
            // "There are only ever 2 arrows in play": top up if one was lost some other way.
            if (tickCount % 20 == 0) for (int have = countArrows(); have < arrowsInPlay; have++) spawnArrow(fewerArrowsSide());
        }
        for (Player p : new ArrayList<>(world.getPlayers())) {
            UUID u = p.getUniqueId();
            if (alive.contains(u)) {
                if (state == State.LIVE && p.getLocation().getY() < Arena.FLOOR_Y + 0.8) eliminate(p, null, true);
                else if (p.getLocation().getY() < Arena.FLOOR_Y - 4) {
                    Integer g = groupOf.get(u);
                    if (g != null) p.teleport(arena.spawn(g, 0, 1));
                }
                continue;
            }
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            // Crowd: keep them in the stands (out of the pool, inside the stadium).
            Location l = p.getLocation();
            boolean overPool = Math.abs(l.getX() - 0.5) < Arena.WALL_X + 0.5 && Math.abs(l.getZ() - 0.5) < Arena.WALL_Z + 0.5;
            if (!Arena.inStadium(l) || (overPool && l.getY() < Arena.RIM_Y + 0.5) || l.getY() < Arena.RIM_Y - 1) {
                toCrowd(p, arena.seat(seatCounter++));
            }
            if (p.getFireTicks() > 0) p.setFireTicks(0);
        }
    }

    // ------------------------------------------------------------------ arrow-holder indicator (spectators only)

    private void updateIndicators() {
        for (UUID u : alive) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            boolean has = boltsHeld(p) > 0;
            ItemDisplay d = indicators.get(u);
            if (has && (d == null || !d.isValid())) {
                indicators.put(u, spawnIndicator(p));
            } else if (!has && d != null) {
                removeIndicator(u);
            } else if (d != null) {
                d.teleport(p.getLocation().add(0, 2.55, 0));
            }
        }
    }

    /** MCC's arrow-holder badge (violet speech-pin with a white arrow): a billboarded item with the pack's holder model. */
    private ItemDisplay spawnIndicator(Player p) {
        ItemStack badge = new ItemStack(Material.SPECTRAL_ARROW);
        ItemMeta bm = badge.getItemMeta();
        bm.setCustomModelData(HOLDER_MODEL);
        badge.setItemMeta(bm);
        ItemDisplay d = world.spawn(p.getLocation().add(0, 2.55, 0), ItemDisplay.class, t -> {
            t.setPersistent(false);
            t.addScoreboardTag(TAG);
            t.setItemStack(badge);
            t.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GUI);
            t.setBillboard(Display.Billboard.CENTER);
            t.setTeleportDuration(2);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.9f, 0.9f, 0.9f), new AxisAngle4f()));
            t.setVisibleByDefault(true);
        });
        // MCC: only spectators can see it, so hide it from everyone still playing.
        for (UUID u : alive) {
            Player q = Bukkit.getPlayer(u);
            if (q != null) q.hideEntity(plugin, d);
        }
        return d;
    }

    private void removeIndicator(UUID u) {
        ItemDisplay d = indicators.remove(u);
        if (d != null) d.remove();
    }

    private void removeIndicators() {
        for (ItemDisplay d : indicators.values()) d.remove();
        indicators.clear();
    }

    // =================================================================== HUD

    private String scoreLine() {
        return groups[0].color + "" + ChatColor.BOLD + score[0] + ChatColor.GRAY + " - " + groups[1].color + ChatColor.BOLD + score[1];
    }

    private String pips(int g) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < roundsToWin; i++) sb.append(i < score[g] ? ChatColor.GOLD + "●" : ChatColor.DARK_GRAY + "○");
        return sb.toString();
    }

    private String heads(int g) {
        StringBuilder sb = new StringBuilder();
        int tot = playing(g).size();
        int al = (state == State.LIVE || state == State.COUNTDOWN || state == State.ROUND_END) ? aliveCount(g) : tot;
        for (int i = 0; i < tot; i++) sb.append(i < al ? groups[g].color + "■" : ChatColor.DARK_GRAY + "☠");
        return sb.toString();
    }

    private void updateSidebar() {
        if (ctx == null || groups[0] == null) return;
        List<String> lines = new ArrayList<>();
        // The FINAL DUEL banner, round pips and heads are MCC's red top strip (updateBanner, frame DBtop); players
        // without the pack still get them here.
        // owner 2026-12-04: MCC Dodgebolt sidebar = the two finalists' EVENT totals (core coin block, EVENT_TOTALS mode) and
        // nothing else; Round / Arrows in play / Arena shrunk / CHAMPIONS DECIDED are not MCC (round pips are the top strip)
        if (!allHavePack()) {
            lines.add(ChatColor.WHITE + "Round " + Math.max(1, round) + "/" + maxRounds);
            lines.add(groups[0].color + short12(groups[0].name) + " " + pips(0) + ChatColor.GOLD + " ♛ " + pips(1) + " " + groups[1].color + short12(groups[1].name));
            lines.add(heads(0) + ChatColor.GRAY + "  vs  " + heads(1));
        }
        try {
            ctx.setSidebarCoinBlock(McmGameContext.CoinBlock.EVENT_TOTALS);
            ctx.setSidebarCoinSides(groups[0].key != null && groups[1].key != null ? List.of(groups[0].key, groups[1].key)
                    : splitKey != null ? List.of(splitKey) : null);
        } catch (Throwable ignored) { }
        ctx.setSidebarLines(lines);
        updateBanner();
    }

    // ------------------------------------------------------------------ MCC top banner (HUD audit #4, frame DBtop)
    private final net.kyori.adventure.bossbar.BossBar bannerBar = net.kyori.adventure.bossbar.BossBar.bossBar(Component.empty(), 0f,
            net.kyori.adventure.bossbar.BossBar.Color.RED, net.kyori.adventure.bossbar.BossBar.Overlay.PROGRESS);
    private final net.kyori.adventure.bossbar.BossBar pipsBar = net.kyori.adventure.bossbar.BossBar.bossBar(Component.empty(), 0f,
            net.kyori.adventure.bossbar.BossBar.Color.RED, net.kyori.adventure.bossbar.BossBar.Overlay.PROGRESS);
    private final Set<UUID> bannerViewers = new HashSet<>();
    /** Pack glyphs in minecraft:default (resourcepack/src/overlay_pvp.py): round pips, crown medallion, player pip. */
    private static final char PIP_EMPTY = '\ue0a0', PIP_WON = '\ue0a1', CROWN = '\ue0a2', PLAYER_PIP = '\ue0a4';

    private boolean allHavePack() {
        if (world == null) return true;
        for (Player p : world.getPlayers()) if (!McmFx.hasPack(p)) return false;
        return true;
    }

    private static String eventName() {
        org.bukkit.plugin.Plugin core = Bukkit.getPluginManager().getPlugin("MinecraftMondayCore");
        String ev = core == null ? null : core.getConfig().getString("hud.event-name");
        return (ev == null || ev.isBlank() ? "MCC" : ev).toUpperCase(Locale.ROOT);
    }

    /**
     * MCC's red strip at the top: "<EVENT>: THE FINAL DUEL" in yellow on red, and under it each side's players
     * (team colour, grey when out), round-win pips (won pips fill from the outside in) and the gold crown in the
     * middle. Two boss bars above the core's timer bar ("NEXT ROUND IN" sits under the banner in frame 032733).
     */
    private void updateBanner() {
        if (world == null || groups[0] == null || state == State.IDLE) { hideBanner(); return; }
        String title = eventName() + ": THE FINAL DUEL";
        Component t = Component.text(title, NamedTextColor.YELLOW).font(McmFx.HUD_FONT);
        bannerBar.name(McmFx.plate(t, McmFx.hudWidth(title), net.kyori.adventure.text.format.TextColor.color(0xC8202A), true, 14, -1f, null));
        Component row = Component.empty();
        for (int g = 0; g < 2; g++) {
            Component heads = Component.empty(), pip = Component.empty();
            List<Player> ms = playing(g);
            int tot = ms.size();
            boolean live = state == State.LIVE || state == State.COUNTDOWN || state == State.ROUND_END;
            int al = live ? aliveCount(g) : tot;
            // owner 2026-12-16 ("make this show but with the player heads instead of just the default characters"): each
            // player's real skin face (McmFx.head), a skull once they are out; the old player pip if the core cannot draw heads
            ms.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (int i = 0; i < tot; i++) {
                Player m = ms.get(i);
                boolean out = live && !alive.contains(m.getUniqueId());
                Component h = McmFx.head(m, out);
                if (h != null) heads = heads.append(h).append(Component.text(" "));
                else heads = heads.append(Component.text(String.valueOf(PLAYER_PIP),
                        i < al ? net.kyori.adventure.text.format.TextColor.color(McmFx.colorOf(groups[g].color).asRGB()) : NamedTextColor.DARK_GRAY));
            }
            for (int i = 0; i < roundsToWin; i++) {
                boolean won = g == 0 ? i < score[0] : i >= roundsToWin - score[1];
                pip = pip.append(Component.text(String.valueOf(won ? PIP_WON : PIP_EMPTY), NamedTextColor.WHITE));
            }
            row = g == 0 ? row.append(heads).append(Component.text("  ")).append(pip).append(Component.text(" "))
                    .append(Component.text(String.valueOf(CROWN), NamedTextColor.WHITE)).append(Component.text(" "))
                    : row.append(pip).append(Component.text("  ")).append(heads);
        }
        pipsBar.name(row);
        for (Player p : world.getPlayers()) {
            if (!McmFx.hasPack(p) || bannerViewers.contains(p.getUniqueId())) continue;
            // boss bars stack in the order they were shown: re-show the core's timer after the banner so it sits below
            List<net.kyori.adventure.bossbar.BossBar> before = new ArrayList<>();
            for (net.kyori.adventure.bossbar.BossBar b : p.activeBossBars()) before.add(b);
            for (net.kyori.adventure.bossbar.BossBar b : before) p.hideBossBar(b);
            p.showBossBar(bannerBar);
            p.showBossBar(pipsBar);
            for (net.kyori.adventure.bossbar.BossBar b : before) p.showBossBar(b);
            bannerViewers.add(p.getUniqueId());
        }
        bannerViewers.removeIf(u -> {
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.getWorld() == world) return false;
            if (p != null) { p.hideBossBar(bannerBar); p.hideBossBar(pipsBar); }
            return true;
        });
    }

    private void hideBanner() {
        for (UUID u : bannerViewers) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) { p.hideBossBar(bannerBar); p.hideBossBar(pipsBar); }
        }
        bannerViewers.clear();
    }

    private static String short12(String s) { return s.length() > 12 ? s.substring(0, 12) : s; }

    /** Pack sound for players with the server pack, the vanilla sound for everyone else (packKey null = vanilla only). */
    private void playAll(String packKey, Sound fallback, float vol, float pitch) {
        for (Player p : world.getPlayers()) {
            if (packKey != null && McmFx.packSound(p, packKey, vol, pitch)) continue;
            if (fallback != null) p.playSound(p.getLocation(), fallback, vol, pitch);
        }
    }

    // owner 2026-12-15: MCC-style game sounds from the pack (events mcc.dodgebolt.<moment>, see resourcepack/src/add_game_sounds.py)
    private static final String GS = "mcc.dodgebolt.";

    /** Pack game sound at a spot for everyone in the arena world who has the pack; the rest hear the vanilla fallback (may be null). */
    private void gameSoundAt(Location at, String moment, float vol, float pitch, Sound fallback, float fvol, float fpitch) {
        if (world == null || at == null) return;
        for (Player p : world.getPlayers()) {
            if (McmFx.hasPack(p)) p.playSound(at, "minecraft:" + GS + moment, SoundCategory.MASTER, vol, pitch);
            else if (fallback != null) p.playSound(at, fallback, fvol, fpitch);
        }
    }

    /** Pack game sound for these players (heard at their own position); players without the pack get the vanilla fallback (may be null). */
    private void gameSound(Collection<? extends Player> to, String moment, float vol, float pitch, Sound fallback, float fvol, float fpitch) {
        if (to == null) return;
        for (Player p : McmFx.packSound(to, GS + moment, vol, pitch)) {
            if (fallback != null) p.playSound(p.getLocation(), fallback, fvol, fpitch);
        }
    }

    private float jitter(float base) { return base * (0.96f + random.nextFloat() * 0.08f); }

    // =================================================================== scheduling

    private void repeat(Runnable r, long delay, long period) {
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, r, delay, period));
    }

    private void later(Runnable r, long delay) {
        tasks.add(Bukkit.getScheduler().runTaskLater(plugin, r, delay));
    }

    // =================================================================== listeners (only while running, only in our world)

    private boolean active(World w) {
        return state != State.IDLE && world != null && w != null && w.equals(world);
    }

    private boolean isAlive(Player p) { return alive.contains(p.getUniqueId()); }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!active(p.getWorld()) || !isAlive(p)) return;
        Location to = e.getTo();
        Location from = e.getFrom();
        if (state == State.COUNTDOWN) {
            if (to.getX() != from.getX() || to.getZ() != from.getZ()) {
                Location back = from.clone();
                back.setYaw(to.getYaw());
                back.setPitch(to.getPitch());
                e.setTo(back);
            }
            return;
        }
        Integer g = groupOf.get(p.getUniqueId());
        if (g == null) return;
        if (state == State.LIVE && to.getY() < Arena.FLOOR_Y + 0.8) {
            // Fell off the deck into the lava: eliminate next tick (no teleport from inside the move event).
            Bukkit.getScheduler().runTask(plugin, () -> { if (state == State.LIVE && isAlive(p)) eliminate(p, null, true); });
            return;
        }
        // Players can't cross into the other team's half (the black centre line).
        boolean wrong = g == 0 ? to.getZ() > Arena.A_EDGE : to.getZ() < Arena.B_EDGE;
        if (wrong) {
            Location back = from.clone();
            if (g == 0 ? back.getZ() > Arena.A_EDGE : back.getZ() < Arena.B_EDGE) back.setZ(g == 0 ? Arena.A_EDGE - 0.05 : Arena.B_EDGE + 0.05);
            back.setYaw(to.getYaw());
            back.setPitch(to.getPitch());
            e.setTo(back);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDamage(EntityDamageEvent e) {
        if (!active(e.getEntity().getWorld())) return;
        if (e.getEntity() instanceof Player || e.getEntity() instanceof Item || e.getEntity() instanceof Display) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCombust(EntityCombustEvent e) {
        if (active(e.getEntity().getWorld()) && (e.getEntity() instanceof Player || e.getEntity() instanceof Item)) e.setCancelled(true);
    }

    @EventHandler
    public void onFood(FoodLevelChangeEvent e) {
        if (active(e.getEntity().getWorld())) e.setCancelled(true);
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (active(e.getBlock().getWorld())) e.setCancelled(true);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (active(e.getBlock().getWorld())) e.setCancelled(true);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (!active(e.getPlayer().getWorld())) return;
        if (e.getClickedBlock() != null && e.getAction() == org.bukkit.event.block.Action.PHYSICAL) e.setCancelled(true);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        Player p = e.getPlayer();
        if (!active(p.getWorld())) return;
        Item it = e.getItemDrop();
        if (state == State.LIVE && isAlive(p) && isAmmo(it.getItemStack())) {
            it.setItemStack(boltStack(it.getItemStack().getAmount()));
            it.setGlowing(glowingBolts);
            it.setUnlimitedLifetime(true);
            it.addScoreboardTag(TAG);
            arrowItems.add(it.getUniqueId());
        } else {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPickup(EntityPickupItemEvent e) {
        if (!active(e.getEntity().getWorld())) return;
        if (e.getEntity() instanceof Player p && state == State.LIVE && isAlive(p) && arrowItems.contains(e.getItem().getUniqueId())) {
            e.setCancelled(false);
            arrowItems.remove(e.getItem().getUniqueId());
            gameSound(List.of(p), "arrow_pickup", 0.85f, jitter(1f), Sound.ENTITY_ITEM_PICKUP, 1f, 1.4f);
            return;
        }
        e.setCancelled(true);
    }

    @EventHandler
    public void onPickupArrow(PlayerPickupArrowEvent e) {
        if (active(e.getPlayer().getWorld())) e.setCancelled(true);
    }

    @EventHandler
    public void onMerge(ItemMergeEvent e) {
        if (active(e.getEntity().getWorld())) e.setCancelled(true);
    }

    @EventHandler
    public void onDespawn(ItemDespawnEvent e) {
        if (active(e.getEntity().getWorld())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onShoot(EntityShootBowEvent e) {
        if (!active(e.getEntity().getWorld())) return;
        if (!(e.getEntity() instanceof Player p) || state != State.LIVE || !isAlive(p)) { e.setCancelled(true); return; }
        Integer g = groupOf.get(p.getUniqueId());
        if (g == null || !(e.getProjectile() instanceof AbstractArrow arrow)) { e.setCancelled(true); return; }
        arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        arrow.setGlowing(true);
        if (arrow instanceof SpectralArrow sa) sa.setGlowingTicks(0);
        arrow.addScoreboardTag(TAG);
        arrow.getPersistentDataContainer().set(arrowKey, PersistentDataType.INTEGER, g);
        arrowEntities.add(arrow.getUniqueId());
        gameSoundAt(p.getLocation(), "arrow_shot", 0.9f, jitter(1f), Sound.ENTITY_ARROW_SHOOT, 1f, 0.8f);
        // MCC 6+: the arena shrinks one block for every 6 shots fired.
        roundShots++;
        if (g == 0) roundShotsA++; else roundShotsB++;
        shotsBy.merge(p.getUniqueId(), 1, Integer::sum);
        nameOf.put(p.getUniqueId(), p.getName());
        if (shotsThisShrink > 0 && roundShots % shotsThisShrink == 0) requestShrink(1);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onHit(ProjectileHitEvent e) {
        if (!active(e.getEntity().getWorld())) return;
        if (!(e.getEntity() instanceof AbstractArrow arrow)) return;
        Integer side = arrow.getPersistentDataContainer().get(arrowKey, PersistentDataType.INTEGER);
        if (side == null || !arrowEntities.contains(arrow.getUniqueId())) {
            // Not one of ours: just get rid of it.
            if (e.getHitEntity() instanceof Player) e.setCancelled(true);
            arrow.remove();
            return;
        }
        Entity hit = e.getHitEntity();
        if (hit != null) {
            if (hit instanceof Player victim && isAlive(victim) && state == State.LIVE) {
                Integer vg = groupOf.get(victim.getUniqueId());
                if (vg != null && !vg.equals(side)) {
                    e.setCancelled(true);
                    arrowEntities.remove(arrow.getUniqueId());
                    arrow.remove();
                    Player shooter = arrow.getShooter() instanceof Player sp ? sp : null;
                    Location drop = victim.getLocation().add(0, 0.3, 0);
                    // Impact: white/gold sparkle burst (032911).
                    world.spawnParticle(Particle.FIREWORK, drop.clone().add(0, 1, 0), 30, 0.3, 0.5, 0.3, 0.08);
                    world.spawnParticle(Particle.WAX_ON, drop.clone().add(0, 1, 0), 15, 0.4, 0.5, 0.4, 0.5);
                    eliminate(victim, shooter, false);
                    if (state == State.LIVE) dropBolt(drop, side, false);
                    return;
                }
            }
            e.setCancelled(true); // teammates / crowd: the arrow passes through
            return;
        }
        // Hit a block: it becomes a pick-up-able bolt right here.
        arrowEntities.remove(arrow.getUniqueId());
        Location l = arrow.getLocation();
        Vector v = arrow.getVelocity();
        if (v.lengthSquared() > 1.0E-4) l.subtract(v.clone().normalize().multiply(0.3));
        arrow.remove();
        world.spawnParticle(Particle.FIREWORK, l, 8, 0.1, 0.1, 0.1, 0.03);
        for (Player sp : world.getPlayers()) if (McmFx.hasPack(sp)) sp.playSound(l, "minecraft:" + GS + "arrow_stick", SoundCategory.MASTER, 0.5f, jitter(1f));
        if (state == State.LIVE) {
            Item it = dropBolt(l, side, false);
            it.setVelocity(new Vector(0, 0, 0));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        removeIndicator(p.getUniqueId());
        if (state == State.IDLE || !alive.contains(p.getUniqueId())) return;
        Integer g = groupOf.get(p.getUniqueId());
        alive.remove(p.getUniqueId());
        int held = boltsHeld(p);
        p.getInventory().clear();
        if (g != null && state == State.LIVE) for (int i = 0; i < held; i++) spawnArrow(g);
        if (ctx != null) ctx.broadcast(ChatColor.GRAY + p.getName() + " left the finale.");
        queueCheck();
    }

    /** owner 2026-12-15: the finalist group a side key plays in (the smaller half for a split side), or -1. */
    private int groupForKey(String key) {
        if (key == null || groups[0] == null || groups[1] == null) return -1;
        if (key.equals(groups[0].key)) return 0;
        if (key.equals(groups[1].key)) return 1;
        if (groups[0].key == null && key.equals(splitKey)) return groups[0].members.size() <= groups[1].members.size() ? 0 : 1;
        return -1;
    }

    /** owner 2026-12-15: a finalist who is not on the deck right now joins his group's round while it is still counting down. */
    private boolean joinCountdown(Player p, int g) {
        if (state != State.COUNTDOWN || g < 0 || alive.contains(p.getUniqueId())) return false;
        if (benched.contains(p.getUniqueId()) || aliveCount(g) >= roundCap[g]) return false;   // owner 2026-12-17: sitting out / side already full
        int idx = aliveCount(g);
        preparePlayer(p, g);
        p.teleport(arena.spawn(g, idx, Math.max(idx + 1, onlineMembers(g).size())));
        alive.add(p.getUniqueId());
        groupOf.put(p.getUniqueId(), g);
        updateSidebar();
        return true;
    }

    /**
     * owner 2026-12-15: an admin moved a player to another team mid-game. Moved between the two finalist teams while the
     * round counts down, he switches sides at once. In a live round he leaves the deck (his bolts go back to his old
     * side, no elimination coins), watches from the stands and fights for his new team from the next round. Moved to
     * a team that is not in the finale, he watches. If he was the last one alive on his old side, that side loses the
     * round like on a quit.
     */
    @Override
    public boolean onTeamChange(Player p, String oldSideKey, String newSideKey, McmGameContext c) {
        if (state == State.IDLE || arena == null || groups[0] == null || groups[1] == null || newSideKey == null) return false;
        UUID u = p.getUniqueId();
        int oldG = -1;
        for (int g = 0; g < 2; g++) if (groups[g].members.contains(u)) oldG = g;
        if (oldG >= 0 && groups[oldG].key == null && newSideKey.equals(splitKey)) return true;   // stays in the split side
        if (oldG >= 0) groups[oldG].members.remove(u);
        int newG = groupForKey(newSideKey);
        if (newG >= 0 && newG == oldG) { groups[oldG].members.add(u); return true; }
        if (newG >= 0) groups[newG].members.add(u);
        plugin.getLogger().info("Dodgebolt team change: " + p.getName() + " " + oldSideKey + " -> " + newSideKey + " (group " + oldG + " -> " + newG + ", " + state + ")");
        try {
            boolean wasAlive = alive.contains(u);
            if (wasAlive && state == State.COUNTDOWN && newG >= 0) {
                alive.remove(u);
                joinCountdown(p, newG);
                p.sendMessage(ChatColor.GOLD + "You were moved to " + groups[newG].label() + ChatColor.GOLD + " - you fight for them this round.");
            } else {
                if (wasAlive) {
                    alive.remove(u);
                    int held = boltsHeld(p);
                    p.getInventory().clear();
                    p.setItemOnCursor(null);
                    if (oldG >= 0 && state == State.LIVE) for (int i = 0; i < held; i++) spawnArrow(oldG);
                    toCrowd(p, null);
                }
                if (newG >= 0) groupOf.put(u, newG); else groupOf.remove(u);
                p.sendMessage(ChatColor.GOLD + "You were moved to " + c.sideLabel(newSideKey) + ChatColor.GOLD
                        + (newG >= 0 ? " - you fight for them from the next round." : " - they are not in the finale, you watch from the stands."));
            }
            if (oldG >= 0 && wasAlive && (state == State.LIVE || state == State.COUNTDOWN) && !testMode) {
                final int og = oldG;
                later(() -> {
                    if ((state == State.LIVE || state == State.COUNTDOWN) && aliveCount(og) == 0 && groups[og].members.isEmpty())
                        endRound(1 - og, null);   // nobody left on the old side at all: it loses the round
                    else queueCheck();
                }, 1L);
            }
            updateSidebar();
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Dodgebolt team change of " + p.getName() + " failed: " + ex);
        }
        return true;
    }

    /**
     * A player who joins while the finale runs. owner 2026-12-15: a member of a finalist team plays: in the current
     * round if it is still counting down, otherwise from the next round (startRound takes every online member).
     */
    @Override
    public boolean onLateJoin(Player player, McmGameContext context) {
        if (state == State.IDLE || arena == null) return false;
        UUID u = player.getUniqueId();
        boolean finalist = false;
        int myG = -1;
        for (int g = 0; g < 2; g++) if (groups[g] != null && groups[g].members.contains(u)) { finalist = true; myG = g; }
        if (finalist && groups[myG].key != null) {
            // owner 2026-12-15: moved to another team while offline: re-file him under his current team
            String key = null;
            try { key = McmFx.sideKeyOf(context, player); } catch (RuntimeException ignored) { }
            if (key != null && !key.equals(groups[myG].key)) { groups[myG].members.remove(u); groupOf.remove(u); finalist = false; myG = -1; }
        }
        if (!finalist && ctx != null && context.participants().contains(player)) {
            // Only the two finalist teams play the finale: a late team member is a finalist only if his team is one of
            // them (or the side that was split into two halves, where he joins the smaller half).
            String key = McmFx.sideKeyOf(context, player);
            int target = -1;
            if (groups[0] != null && groups[1] != null) {
                if (key.equals(groups[0].key)) target = 0;
                else if (key.equals(groups[1].key)) target = 1;
                else if (groups[0].key == null && key.equals(splitKey)) target = groups[0].members.size() <= groups[1].members.size() ? 0 : 1;
            }
            if (target >= 0) {
                groups[target].members.add(u);
                finalist = true;
                myG = target;
                plugin.getLogger().info("Dodgebolt late join: " + player.getName() + " is a finalist for " + ChatColor.stripColor(groups[target].name));
            }
        }
        if (finalist && context.participants().contains(player) && joinCountdown(player, myG)) {
            player.sendMessage(ChatColor.GOLD + "You're in! " + ChatColor.GRAY + "You fight for " + groups[myG].label() + ChatColor.GRAY + " this round.");
            return true;
        }
        if (alive.contains(u)) return true;
        toCrowd(player, null);
        player.sendMessage(ChatColor.GOLD + (finalist
                ? "The Dodgebolt finale is under way - watch this round from the stands, you fight from the next round."
                : "The Dodgebolt finale is in progress - you are watching from the stands."));
        return true;
    }
}
