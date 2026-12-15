package com.mcm.games.meltdown.mcc15;

import com.mcm.api.McmBuild;
import com.mcm.api.McmCoins;
import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import com.mcm.api.McmSpectator;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * MCC Meltdown on the converted MCC x Minecraft 15th Anniversary facility map (id meltdown15), team-based PvP as in
 * MC Championship (game-plugins/Meltdown/PLAN_MCC_MELTDOWN.md).
 *
 * <p>Each team waits in a glass cage at its own entrance on the outer ring and is released into the shared lab.
 * Frost bows freeze enemies in one hit, heaters thaw your own teammates, one telepickaxe per team mines coin crates,
 * and a team is out when all its living players are frozen. The rooms melt from the outside in (warning, orange,
 * melting, gone) while the inner ring, the capture crates and the central core open on a timer. 3 rounds of 5:00 +
 * overtime; the facility is restored between rounds through a block journal (the template world is never touched).
 */
public final class Md15Game implements McmGame {
    public enum Phase { IDLE, LOADING, PRE_ROUND, RUNNING, OVERTIME, ROUND_END, ENDING }

    static final String RUN_WORLD = "mcc15_meltdown_run";

    private final JavaPlugin plugin;
    final NamespacedKey roomKey;
    final NamespacedKey itemKey;

    // ---- config (PLAN section 7)
    private String templateName = "mcc15_meltdown";
    int rounds = 3;
    private int firstPreRoundSeconds = 30, preRoundSeconds = 15;
    int roundSeconds = 300;
    private int overtimeSeconds = 30, betweenRoundsSeconds = 10;
    private boolean tutorial = true;
    int warnSeconds = 20, orangeSeconds = 20, meltSeconds = 30, doorCloseSeconds = 10;
    final List<Md15Meltdown.Wave> waves = new ArrayList<>();
    int innerRingAt = 90, captureAt = 100, coreDoorsAt = 150, coreCratesAt = 200, fullMeltdownAt = 250;
    double thawSeconds = 5.0, heaterRadius = 4.0;
    int heaterSeconds = 20, heaterCooldown = 10, pickCooldownSeconds = 3;
    /** Seconds a telepickaxe needs to mine one coin crate (owner 2026-12-04: no insta-mine). */
    double crateMineSeconds = 1.5;
    final Map<String, Integer> cratesPerZone = new LinkedHashMap<>();
    boolean mobsEnabled = false;
    int spawnInterval = 10, maxMobsPerRoom = 40, mobFreezeSeconds = 10;
    double mobDamage = 3.0;
    private boolean packSounds = false;
    double coinsCrate = 10, coinsFreeze = 25, coinsShatter = 3;
    /**
     * owner 2026-12-15 (one coin system at every player count, game-plugins/COINS.md "Scaling"): MCC's tables are made for
     * 10 teams. teams-reference stretches the placement table over the real team count, and the crate pool scales with the
     * teams competing for the map's fixed number of crates (x teams / 10). game-weight is Meltdown's one documented weight on
     * every award (crates, freezes and their takeback, placement, shatter): our Laboratory has far more crates than MCC's map.
     */
    int teamsRef = 0;
    double gameWeight = 1.0;
    int[] placement = {210, 190, 170, 150, 125, 100, 80, 60, 45, 30};

    // ---- state
    McmGameContext ctx;
    Phase phase = Phase.IDLE;
    World world;
    private final Random rng = new Random();
    private BukkitTask secondTask, fastTask, restoreTask;
    private boolean finished = true;
    int round;
    int roundClock;
    private int preLeft, preTotal, breakLeft;
    int initialSides;
    private int lastAliveTotal;
    private final Map<UUID, Integer> roundsSurvived = new HashMap<>();
    private final Set<UUID> rejoined = new HashSet<>();

    final Md15Teams teams = new Md15Teams();
    /** Owner 2026-12-07: living teammates glow for each other (per viewer, config team-glow). */
    private final TeamGlow teamGlow;
    final Md15Journal journal = new Md15Journal();
    final Md15Meltdown meltdown = new Md15Meltdown(this);
    final Md15Combat combat = new Md15Combat(this);
    final Md15Crates crates = new Md15Crates(this);
    final Md15Mobs mobs = new Md15Mobs(this);
    /** owner 2026-12-15: brittle ice floor patches (laboratory). */
    final Md15BrittleIce brittle = new Md15BrittleIce(this);
    /** owner 2026-12-15: door sirens (pack models, alarm and clank). */
    final Md15Sirens sirens = new Md15Sirens(this);
    /** owner 2026-12-15: top-left room minimap (pack players, needs the HUD shader line, see Md15Minimap). */
    final Md15Minimap minimap = new Md15Minimap(this);
    private final Md15FacilityMap mapRenderer = new Md15FacilityMap(this);
    private MapView mapView;
    /** The map being played (facility or laboratory). */
    Md15Layout layout = Md15Layout.facility();
    private final Md15Layout facilityLayout = layout;
    final Md15LabBuild labBuild;
    private String forcedMap;
    private String mapMode = "auto";
    private int labMinSides = 5;

    public Md15Game(JavaPlugin plugin) {
        this.plugin = plugin;
        this.roomKey = new NamespacedKey(plugin, "md15_room");
        this.itemKey = new NamespacedKey(plugin, "md15_item");
        this.labBuild = new Md15LabBuild(plugin);
        this.teamGlow = new TeamGlow(plugin,
                () -> { List<Player> l = new ArrayList<>(); for (UUID id : teams.sideOf.keySet()) { Player p = Bukkit.getPlayer(id); if (p != null) l.add(p); } return l; },
                p -> teams.sideOf.get(p.getUniqueId()),
                p -> (phase == Phase.PRE_ROUND || phase == Phase.RUNNING || phase == Phase.OVERTIME)
                        && teams.alive.contains(p.getUniqueId()) && p.getWorld() == world);
    }

    /** Plugin enable: build (or check) the Laboratory world in the background so it is ready for the first game. */
    public void onEnable() {
        if (!plugin.getConfig().getBoolean("mcc15.laboratory.enabled", true)) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> labBuild.ensure(null), 100L);
    }

    public void onDisable() { labBuild.cancel(); }

    // Owner 2026-12-01: the game menu opens a map picker: the Laboratory or the 15th Anniversary facility.
    @Override public List<String> maps() { return List.of("laboratory", "15th_anniversary"); }

    @Override
    public boolean forceNextMap(String id) {
        if (id == null) return false;
        String k = id.trim().toLowerCase();
        if (k.equals("lab")) k = "laboratory";
        if (k.equals("15th_anniversary") || k.equals("15th") || k.equals("anniversary")) k = "facility";
        if (!k.equals("laboratory") && !k.equals("facility")) return false;
        forcedMap = k;
        if (k.equals("laboratory")) labBuild.ensure(null);
        return true;
    }

    /** facility or laboratory for this game: forced map, else config mcc15.map, else auto (laboratory for more than 4 teams). */
    private Md15Layout pickLayout(int sides) {
        String want = forcedMap != null ? forcedMap : mapMode;
        forcedMap = null;
        boolean lab = switch (want) {
            case "laboratory", "lab" -> true;
            case "facility" -> false;
            default -> sides >= labMinSides;
        };
        if (!lab) return facilityLayout;
        if (!plugin.getConfig().getBoolean("mcc15.laboratory.enabled", true)) return facilityLayout;
        if (!labBuild.ready() || labBuild.layout() == null) {
            String why = labBuild.building() ? "is still being built (" + labBuild.progress() + "%)" : "is not built";
            plugin.getLogger().warning("Meltdown 15: the Laboratory " + why + "; playing the facility instead");
            if (ctx != null) ctx.broadcast("§6§lMeltdown §7» §fThe Laboratory map " + why + " - playing the Facility this time.");
            labBuild.ensure(null);
            return facilityLayout;
        }
        return labBuild.layout();
    }

    String worldName() { return layout.persistent ? labBuild.worldName() : RUN_WORLD; }

    boolean isGameWorldName(String name) { return name.equals(RUN_WORLD) || name.equals(labBuild.worldName()); }

    @Override public String id() { return "meltdown15"; }
    @Override public String displayName() { return "Meltdown"; }
    @Override public Material icon() { return Material.MAGMA_BLOCK; }
    @Override public String description() { return "MCC Meltdown: freeze enemy teams, mine coin crates, outrun the meltdown. 3 rounds."; }
    @Override public boolean useCoreScoreboard() { return true; }
    @Override public String currentMap() { return phase == Phase.IDLE ? null : layout.mapKey; }
    @Override public String currentMapTitle() { return phase == Phase.IDLE ? null : layout.title; }

    // ================================================================== lifecycle

    @Override
    public void start(McmGameContext ctx) {
        if (phase != Phase.IDLE) stop();
        this.ctx = ctx;
        this.finished = false;
        loadConfig();
        teams.clear();
        journal.clear();
        combat.resetGame();
        crates.resetGame();
        mobs.shattered.clear();
        roundsSurvived.clear();
        resultRounds.clear();
        curResultRound = null;
        rejoined.clear();

        for (Map.Entry<String, List<Player>> e : ctx.sides().entrySet()) {
            Md15Teams.Side side = null;
            for (Player p : e.getValue()) {
                if (p == null || !p.isOnline()) continue;
                if (side == null) side = new Md15Teams.Side(e.getKey(), McmFx.sideColor(ctx, e.getKey()));
                side.members.add(p.getUniqueId());
                teams.sideOf.put(p.getUniqueId(), e.getKey());
            }
            if (side != null) teams.sides.put(side.key, side);
        }
        for (Player p : new ArrayList<>(ctx.participants())) {
            if (teams.sideOf.containsKey(p.getUniqueId())) continue;
            String key = "SOLO:" + p.getUniqueId();
            Md15Teams.Side side = new Md15Teams.Side(key, ChatColor.WHITE);
            side.members.add(p.getUniqueId());
            teams.sides.put(key, side);
            teams.sideOf.put(p.getUniqueId(), key);
        }
        for (UUID id : teams.sideOf.keySet()) {
            Player p = Bukkit.getPlayer(id);
            teams.names.put(id, p == null ? "?" : p.getName());
        }
        if (teams.sideOf.isEmpty()) {
            phase = Phase.ENDING;
            Bukkit.getScheduler().runTask(plugin, () -> finishOnce("No players"));
            return;
        }

        phase = Phase.LOADING;
        layout = pickLayout(teams.sides.size());
        loadSchedule();
        world = layout.persistent ? prepareLabWorld() : prepareWorld();
        if (world == null) {
            phase = Phase.ENDING;
            ctx.broadcast("§cMeltdown: the " + layout.title + " map is missing on this server.");
            Bukkit.getScheduler().runTask(plugin, () -> finishOnce("Meltdown map missing"));
            return;
        }
        ctx.broadcast("§6§lMeltdown §7» §fMap: §e" + layout.title + (layout.persistent ? " §7(31 rooms)" : ""));
        meltdown.init(layout);
        long t0 = System.currentTimeMillis();
        meltdown.scanLamps();
        crates.computeCandidates();
        plugin.getLogger().info("Meltdown 15: " + layout.id + " scanned in " + (System.currentTimeMillis() - t0) + " ms");
        setupMapView();
        teams.shuffle(rng);
        round = 1;
        secondTask = Bukkit.getScheduler().runTaskTimer(plugin, this::second, 20L, 20L);
        fastTask = Bukkit.getScheduler().runTaskTimer(plugin, this::fastTick, 2L, 2L);
        teamGlow.start();
        beginPreRound();
    }

    @Override
    public void stop() {
        cancelTasks();
        if (phase != Phase.IDLE) cleanupPlayers();
        combat.resetGame();
        mobs.resetRound();
        resetWorldBlocks();
        phase = Phase.IDLE;
        finished = true;
        scheduleWorldUnload();
    }

    @Override
    public boolean skipWait() {
        switch (phase) {
            case PRE_ROUND -> { if (preLeft > 1) { preLeft = 1; return true; } }
            case RUNNING, OVERTIME -> {
                int next = meltdown.nextEventAfter(roundClock);
                if (next > roundClock + 1) { roundClock = next - 1; return true; }
            }
            case ROUND_END -> { if (breakLeft > 1) { breakLeft = 1; return true; } }
            default -> { }
        }
        return false;
    }

    @Override
    public boolean skipRound() {
        if (phase == Phase.RUNNING || phase == Phase.OVERTIME) { endRound("Round skipped"); return true; }
        if (phase == Phase.ROUND_END) { breakLeft = 1; return true; }
        return false;
    }

    @Override
    public boolean onLateJoin(Player player, McmGameContext c) {
        UUID id = player.getUniqueId();
        if (phase == Phase.IDLE || phase == Phase.ENDING || world == null) return false;
        if (!teams.sideOf.containsKey(id)) {
            // owner 2026-12-15: a team member who was not online at the start (the core made him a participant) plays
            // too: in this round's entrance cage if it has not been released yet, otherwise from the next round. With
            // no round left for him he is not taken in (false: he spectates and does not cancel his team's boost).
            if (c == null || !c.participants().contains(player)) return false;
            boolean roundLeft = round < rounds || phase == Phase.LOADING || phase == Phase.PRE_ROUND;
            if (!roundLeft) return false;
            String key = McmFx.sideKeyOf(c, player);
            if (key == null) return false;
            joinSide(id, key);
            plugin.getLogger().info("Meltdown 15 late join: " + player.getName() + " joins the game on " + key);
        }
        teams.names.put(id, player.getName());
        rejoined.add(id);
        // owner 2026-12-15: before the cages open he goes straight into his team's cage
        if (phase == Phase.PRE_ROUND && placeInCage(player)) {
            player.sendMessage("§6§lMeltdown §7» §aYou're in! §fYou play this round with your team.");
            return true;
        }
        McmSpectator.makeSpectator(player, overview());
        player.sendMessage(round < rounds || phase == Phase.LOADING
                ? "§6§lMeltdown §7» §fYou're in! You join your team from round §e" + (phase == Phase.LOADING ? round : round + 1) + "§f."
                : "§6§lMeltdown §7» §fYou spectate the last round.");
        return true;
    }

    /** owner 2026-12-15: adds {@code id} to side {@code key} (creating the side if its team was not in the game yet). */
    private Md15Teams.Side joinSide(UUID id, String key) {
        Md15Teams.Side s = teams.sides.get(key);
        if (s == null) {
            s = new Md15Teams.Side(key, McmFx.sideColor(ctx, key));
            teams.sides.put(key, s);
        }
        if (!teams.order.contains(key)) teams.order.add(key);
        if (!s.members.contains(id)) s.members.add(id);
        teams.sideOf.put(id, key);
        return s;
    }

    /**
     * owner 2026-12-15: pre-round only - puts the player into his side's entrance cage with the kit and marks him alive,
     * if his side plays this round (has a cage). False if it does not.
     */
    private boolean placeInCage(Player p) {
        Md15Teams.Side s = teams.side(p.getUniqueId());
        if (phase != Phase.PRE_ROUND || s == null || !s.playing || s.spawnId == null) return false;
        int slot = 0;
        for (UUID m : s.members) if (teams.alive.contains(m) && !m.equals(p.getUniqueId())) slot++;
        teams.alive.add(p.getUniqueId());
        cleanupPlayer(p);
        p.setGameMode(GameMode.ADVENTURE);
        p.teleport(teams.cageSpot(world, s, slot % 9));
        giveKit(p);
        return true;
    }

    /**
     * owner 2026-12-15: an admin moved a player to another team mid-game; the move counts at once. Between rounds he
     * simply belongs to the new side. Before the release he moves into the new team's cage (or sits the round out if
     * that team is not in this round). During the round he keeps playing for the new team if it is still in the round
     * (armour recoloured, telepickaxe handed back); otherwise he is taken out of this round and plays for it from the
     * next one. If he was his old team's last unfrozen player the old team is wiped like on a freeze/quit.
     */
    @Override
    public boolean onTeamChange(Player p, String oldSideKey, String newSideKey, McmGameContext c) {
        if (phase == Phase.IDLE || newSideKey == null) return true;
        UUID id = p.getUniqueId();
        Md15Teams.Side old = teams.side(id);
        if (old == null) return true;                     // not in this game: the core's late join takes him in
        if (old.key.equals(newSideKey)) return true;
        try {
            Md15Teams.Side nu = teams.sides.get(newSideKey);
            boolean alive = teams.alive.contains(id);
            if (alive && live()) {
                boolean newInRound = nu != null && nu.playing && !nu.eliminated && teams.hasAlive(nu);
                if (!newInRound) {
                    combat.eliminate(id, Md15Combat.Why.MOVED);   // out of this round for the old team (wipe check inside)
                    alive = false;
                } else {
                    crates.releasePick(id);
                }
            }
            old.members.remove(id);
            nu = joinSide(id, newSideKey);
            if (alive && live()) {
                recolourArmour(p, nu);
                combat.checkSideWipe(old);
                combat.checkSideWipe(nu);
                checkRoundEnd();
                p.sendMessage("§6§lMeltdown §7» §fYou now play for " + ctx.sideLabel(newSideKey) + "§f.");
            } else if (alive && phase == Phase.PRE_ROUND) {
                teams.alive.remove(id);
                if (!placeInCage(p)) {
                    McmSpectator.makeSpectator(p, overview());
                    p.sendMessage("§6§lMeltdown §7» §fYour new team is not in this round: you join it from the next round.");
                } else p.sendMessage("§6§lMeltdown §7» §fYou now play for " + ctx.sideLabel(newSideKey) + "§f.");
            } else if (round < rounds || phase == Phase.LOADING) {
                p.sendMessage("§6§lMeltdown §7» §fYou play for " + ctx.sideLabel(newSideKey) + " §ffrom the next round.");
            }
            plugin.getLogger().info("Meltdown 15 team change: " + p.getName() + " " + oldSideKey + " -> " + newSideKey);
        } catch (Throwable t) {
            plugin.getLogger().warning("Meltdown 15: team change of " + p.getName() + " failed: " + t);
        }
        return true;
    }

    /** owner 2026-12-15: dyes the worn leather armour in the side's colour (white for solo players). */
    private void recolourArmour(Player p, Md15Teams.Side s) {
        Color color = s == null || s.solo() ? Color.WHITE : s.color;
        PlayerInventory inv = p.getInventory();
        ItemStack[] armour = inv.getArmorContents();
        for (int i = 0; i < armour.length; i++) {
            ItemStack it = armour[i];
            if (it == null || !(it.getItemMeta() instanceof LeatherArmorMeta meta)) continue;
            it = it.clone();
            meta.setColor(color);
            it.setItemMeta(meta);
            armour[i] = it;
        }
        inv.setArmorContents(armour);
    }

    private void loadConfig() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        ConfigurationSection c = plugin.getConfig().getConfigurationSection("mcc15");
        waves.clear();
        cratesPerZone.clear();
        if (c != null) {
            templateName = c.getString("template-world", templateName);
            rounds = Math.max(1, c.getInt("rounds", 3));
            firstPreRoundSeconds = Math.max(1, c.getInt("first-pre-round-seconds", 30));
            preRoundSeconds = Math.max(1, c.getInt("pre-round-seconds", 15));
            roundSeconds = Math.max(30, c.getInt("round-seconds", 300));
            overtimeSeconds = Math.max(0, c.getInt("overtime-seconds", 30));
            betweenRoundsSeconds = Math.max(3, c.getInt("between-rounds-seconds", 10));
            tutorial = c.getBoolean("tutorial", true);
            warnSeconds = Math.max(1, c.getInt("warn-seconds", 20));
            orangeSeconds = Math.max(1, c.getInt("orange-seconds", 20));
            meltSeconds = Math.max(13, c.getInt("melt-seconds", 30));
            doorCloseSeconds = Math.max(1, Math.min(meltSeconds, c.getInt("door-close-seconds", 10)));
            mapMode = c.getString("map", "auto").trim().toLowerCase();
            labMinSides = Math.max(1, c.getInt("laboratory.min-teams", 5));
            innerRingAt = c.getInt("schedule.inner-ring", 90);
            captureAt = c.getInt("schedule.capture-crates", 100);
            coreDoorsAt = c.getInt("schedule.core-doors", 150);
            coreCratesAt = c.getInt("schedule.core-crates", 200);
            fullMeltdownAt = c.getInt("schedule.full-meltdown", 250);
            thawSeconds = Math.max(0.1, c.getDouble("freeze.thaw-seconds", 5.0));
            heaterRadius = Math.max(1, c.getDouble("freeze.heater-radius", 4.0));
            heaterSeconds = Math.max(1, c.getInt("freeze.heater-seconds", 20));
            heaterCooldown = Math.max(0, c.getInt("freeze.heater-cooldown-seconds", 10));
            pickCooldownSeconds = Math.max(0, c.getInt("telepickaxe.call-cooldown-seconds", 3));
            crateMineSeconds = Math.max(0.05, c.getDouble("telepickaxe.mine-seconds", 1.5));
            mobsEnabled = c.getBoolean("mobs.enabled", false);
            spawnInterval = Math.max(2, c.getInt("mobs.spawn-interval-seconds", c.getInt("spawn-interval-seconds", 10)));
            maxMobsPerRoom = Math.max(0, c.getInt("mobs.max-mobs-per-room", c.getInt("max-mobs-per-room", 40)));
            mobFreezeSeconds = Math.max(1, c.getInt("mobs.freeze-seconds", c.getInt("freeze-seconds", 10)));
            mobDamage = Math.max(0, c.getDouble("mobs.mob-damage", c.getDouble("mob-damage", 3.0)));
            packSounds = c.getBoolean("pack-sounds", true);
            brittle.enabled = c.getBoolean("brittle-ice.enabled", true);
            minimap.enabled = c.getBoolean("minimap.enabled", false);
            minimap.top = Math.max(0, Math.min(150, c.getInt("minimap.top", 24)));
            brittle.patches = Math.max(0, c.getInt("brittle-ice.patches", 14));
            brittle.crackTicks = Math.max(2, c.getInt("brittle-ice.crack-ticks", 24));
            coinsCrate = c.getDouble("coins.crate", 10);
            coinsFreeze = c.getDouble("coins.freeze", 25);
            coinsShatter = Math.max(0, c.getDouble("coins.shatter", 3));
            teamsRef = Math.max(0, c.getInt("coins.teams-reference", 0));
            gameWeight = Math.max(0, c.getDouble("coins.game-weight", 1.0));
            List<Integer> pl = c.getIntegerList("coins.placement");
            if (!pl.isEmpty()) placement = McmCoins.toIntArray(pl, placement);
        }
    }

    /**
     * Melt waves and coin crates for the chosen map. Facility: mcc15.schedule.waves / mcc15.crates.per-zone.
     * Laboratory: mcc15.laboratory.schedule.waves / mcc15.laboratory.crates.per-type (SPAWN, OUTER, INNER, CAPTURE,
     * ARM, CORE) with mcc15.laboratory.crates.per-zone overrides (L03 .. L63, CORE). Missing = built-in defaults.
     */
    private void loadSchedule() {
        waves.clear();
        cratesPerZone.clear();
        ConfigurationSection c = plugin.getConfig().getConfigurationSection("mcc15");
        String base = layout.persistent ? "laboratory." : "";
        if (c != null) {
            for (Map<?, ?> m : c.getMapList(base + "schedule.waves")) {
                Object warn = m.get("warn"), zs = m.get("zones"), hold = m.get("hold-melt-until");
                if (!(warn instanceof Number wn) || !(zs instanceof List<?> zl)) continue;
                List<String> ids = new ArrayList<>();
                for (Object o : zl) ids.add(String.valueOf(o).trim().toUpperCase());
                waves.add(new Md15Meltdown.Wave(wn.intValue(), ids, hold instanceof Number hn ? hn.intValue() : 0));
            }
        }
        if (waves.isEmpty()) waves.addAll(layout.defaultWaves);
        cratesPerZone.putAll(layout.defaultCrates);
        if (c != null) {
            ConfigurationSection pt = c.getConfigurationSection(base + "crates.per-type");
            if (pt != null && layout.persistent) {
                for (String k : pt.getKeys(false))
                    for (Map.Entry<String, String> e : layout.zoneType.entrySet())
                        if (e.getValue().equalsIgnoreCase(k)) cratesPerZone.put(e.getKey(), Math.max(0, pt.getInt(k)));
            }
            ConfigurationSection pz = c.getConfigurationSection(base + "crates.per-zone");
            if (pz != null) {
                if (!layout.persistent) cratesPerZone.clear();
                for (String k : pz.getKeys(false)) cratesPerZone.put(k.toUpperCase(), Math.max(0, pz.getInt(k)));
            }
        }
        // unknown zone ids in a wave are ignored by the meltdown; zones in no wave never melt
    }

    private void cancelTasks() {
        if (secondTask != null) { secondTask.cancel(); secondTask = null; }
        if (fastTask != null) { fastTask.cancel(); fastTask = null; }
        if (restoreTask != null) { restoreTask.cancel(); restoreTask = null; }
        teamGlow.stop();
    }

    private void finishOnce(String reason) {
        if (finished) return;
        finished = true;
        cancelTasks();
        cleanupPlayers();
        combat.resetGame();
        resetWorldBlocks();
        phase = Phase.IDLE;
        McmGameContext c = ctx;
        if (c != null) c.finish(reason);
        scheduleWorldUnload();
    }

    // ================================================================== world

    /**
     * Game over: the facility run copy is simply thrown away; the persistent laboratory gets every journaled block
     * back (synchronously) and loses its dirty marker.
     */
    private void resetWorldBlocks() {
        if (layout.persistent && world != null && journal.size() > 0) {
            removeFx();
            int n = journal.size();
            journal.restoreSome(Integer.MAX_VALUE);
            plugin.getLogger().info("Meltdown 15: laboratory restored (" + n + " blocks)");
        }
        if (layout.persistent && world != null) labBuild.markDirty(false);
        journal.clear();
    }

    /** The built laboratory world: game rules, chunk tickets, dirty marker (cleared once the journal is restored). */
    private World prepareLabWorld() {
        World w = Bukkit.getWorld(labBuild.worldName());
        if (w == null) return null;
        applyRules(w);
        labBuild.markDirty(true);
        return w;
    }

    private void applyRules(World w) {
        w.setAutoSave(false);
        w.setGameRule(GameRule.KEEP_INVENTORY, true);
        w.setGameRule(GameRule.DO_TILE_DROPS, false);
        w.setGameRule(GameRule.DO_ENTITY_DROPS, false);
        w.setGameRule(GameRule.DO_MOB_LOOT, false);
        w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        w.setGameRule(GameRule.NATURAL_REGENERATION, false);
        w.setGameRule(GameRule.FALL_DAMAGE, false);
        w.setGameRule(GameRule.DO_IMMEDIATE_RESPAWN, true);
        w.setGameRule(GameRule.SHOW_DEATH_MESSAGES, false);
        w.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
        w.setGameRule(GameRule.SPECTATORS_GENERATE_CHUNKS, false);
        w.setDifficulty(Difficulty.NORMAL);
        w.setPVP(true);
        w.setSpawnLocation((int) layout.ovX, (int) layout.ovY, (int) layout.ovZ);
        Md15Map.Box a = layout.arena;
        for (int cx = a.x1() >> 4; cx <= a.x2() >> 4; cx++)
            for (int cz = a.z1() >> 4; cz <= a.z2() >> 4; cz++) w.addPluginChunkTicket(cx, cz, plugin);
        for (Entity e : w.getEntities()) if (!(e instanceof Player)) e.remove();
    }

    /** Copies the converted template world to a fresh run world and loads it (void generator around it). */
    private World prepareWorld() {
        File container = Bukkit.getWorldContainer();
        Path template = new File(container, templateName).toPath();
        if (!Files.isRegularFile(template.resolve("level.dat")) || !Files.isDirectory(template.resolve("region"))) {
            plugin.getLogger().severe("Meltdown 15: template world missing at " + template.toAbsolutePath());
            return null;
        }
        World old = Bukkit.getWorld(RUN_WORLD);
        if (old != null) {
            Location out = lobbyOrSpawn();
            for (Player p : old.getPlayers()) if (out != null) p.teleport(out);
            if (!Bukkit.unloadWorld(old, false)) {
                plugin.getLogger().severe("Meltdown 15: could not unload the previous run world");
                return null;
            }
        }
        Path run = new File(container, RUN_WORLD).toPath();
        try {
            deleteTree(run);
            copyTree(template, run);
        } catch (IOException e) {
            plugin.getLogger().severe("Meltdown 15: could not copy the template world: " + e);
            return null;
        }
        World w = McmBuild.voidWorld(RUN_WORLD);
        if (w == null) return null;
        applyRules(w);
        if (!mobsEnabled) removeSpawners(w);
        return w;
    }

    /**
     * The converted facility still has the Bedrock PvE "melt_spawner" machines as 57 empty vanilla mob-spawner cages.
     * Team Meltdown has no monsters (mobs.enabled false), so they only confused players: take them out of this run
     * copy (the template is never touched; Md15Map.SPAWNERS keeps their positions for the optional PvE mode).
     */
    private void removeSpawners(World w) {
        Md15Map.Box a = layout.arena;
        int n = 0;
        for (int cx = a.x1() >> 4; cx <= a.x2() >> 4; cx++)
            for (int cz = a.z1() >> 4; cz <= a.z2() >> 4; cz++)
                for (org.bukkit.block.BlockState st : w.getChunkAt(cx, cz).getTileEntities()) {
                    if (!(st instanceof org.bukkit.block.CreatureSpawner)) continue;
                    st.getBlock().setType(Material.AIR, false);
                    n++;
                }
        if (n > 0) plugin.getLogger().info("Meltdown 15: removed " + n + " leftover PvE spawner cages from the run world");
    }

    private void scheduleWorldUnload() {
        final boolean persistent = layout.persistent;
        final String name = worldName();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (phase != Phase.IDLE) return;  // a new game started in the meantime
            World w = Bukkit.getWorld(name);
            if (w == null) return;
            Location out = lobbyOrSpawn();
            for (Player p : w.getPlayers()) if (out != null) p.teleport(out);
            w.removePluginChunkTickets(plugin);
            // the laboratory stays loaded (restored, unchanged); the facility run copy is dropped
            if (!persistent) Bukkit.unloadWorld(w, false);
            world = null;
        }, 100L);
    }

    private static void copyTree(Path from, Path to) throws IOException {
        try (Stream<Path> s = Files.walk(from)) {
            for (Path src : (Iterable<Path>) s::iterator) {
                Path rel = from.relativize(src);
                String n = rel.getFileName() == null ? "" : rel.getFileName().toString();
                if (n.equals("uid.dat") || n.equals("session.lock")) continue;
                Path dst = to.resolve(rel.toString());
                if (Files.isDirectory(src)) Files.createDirectories(dst);
                else Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (Stream<Path> s = Files.walk(root)) {
            for (Path p : (Iterable<Path>) s.sorted(Comparator.reverseOrder())::iterator) Files.deleteIfExists(p);
        }
    }

    private void setupMapView() {
        if (mapView == null) mapView = Bukkit.createMap(world);
        int half = 64 * layout.mapScale;
        for (MapRenderer r : new ArrayList<>(mapView.getRenderers())) mapView.removeRenderer(r);
        mapView.setWorld(world);
        mapView.setTrackingPosition(false);
        mapView.setUnlimitedTracking(false);
        mapView.setCenterX(layout.mapOriginX + half);
        mapView.setCenterZ(layout.mapOriginZ + half);
        mapView.setScale(MapView.Scale.CLOSEST);
        mapRenderer.reset();
        mapView.addRenderer(mapRenderer);
    }

    private void removeFx() {
        if (world == null) return;
        for (Entity e : new ArrayList<>(world.getEntities())) if (!(e instanceof Player)) e.remove();
    }

    Location lobbyOrSpawn() {
        try {
            if (ctx != null && ctx.lobby() != null) return ctx.lobby();
        } catch (Throwable ignored) {
            // stale context
        }
        for (World w : Bukkit.getWorlds()) if (!isGameWorldName(w.getName())) return w.getSpawnLocation();
        return null;
    }

    Location overview() {
        return new Location(world, layout.ovX, layout.ovY, layout.ovZ, layout.ovYaw, layout.ovPitch);
    }

    // ================================================================== rounds

    private void beginPreRound() {
        if (restoreTask != null) { restoreTask.cancel(); restoreTask = null; }
        if (journal.size() > 0) {
            int n = journal.size();
            journal.restoreSome(Integer.MAX_VALUE);
            plugin.getLogger().info("Meltdown 15: restored the last " + n + " blocks before round " + round);
        }
        removeFx();
        combat.resetRound();
        mobs.resetRound();
        meltdown.resetRound();
        phase = Phase.PRE_ROUND;
        roundClock = 0;

        Set<UUID> present = new HashSet<>();
        for (Player p : ctx.participants()) present.add(p.getUniqueId());
        teams.alive.clear();
        List<Md15Teams.Side> playing = new ArrayList<>();
        for (String key : teams.order) {
            Md15Teams.Side s = teams.sides.get(key);
            s.eliminated = false;
            s.place = 0;
            s.pickHolder = null;
            s.pickCooldownUntil = 0;
            s.spawnId = null;
            s.cage.clear();
            for (UUID m : s.members) {
                Player p = Bukkit.getPlayer(m);
                if (p != null && p.isOnline() && present.contains(m)) teams.alive.add(m);
            }
            s.playing = teams.hasAlive(s);
            if (s.playing) playing.add(s);
        }
        rejoined.clear();
        teams.assignSpawns(layout, round, playing, plugin.getLogger());
        if (layout.cages) for (Md15Teams.Side s : playing) teams.buildCage(world, journal, s);
        crates.setupRound();
        brittle.setupRound();
        sirens.setupRound();

        for (Md15Teams.Side s : playing) {
            int slot = 0;
            for (UUID m : s.members) {
                if (!teams.alive.contains(m)) continue;
                Player p = Bukkit.getPlayer(m);
                if (p == null) continue;
                cleanupPlayer(p);
                p.setGameMode(GameMode.ADVENTURE);
                p.teleport(teams.cageSpot(world, s, slot++ % 9));
                giveKit(p);
            }
        }
        // everyone else in the run world (eliminated last round, late joiners) watches from the overview
        for (UUID id : teams.sideOf.keySet()) {
            if (teams.alive.contains(id)) continue;
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.getWorld() == world && p.getGameMode() != GameMode.SPECTATOR) McmSpectator.makeSpectator(p, overview());
        }
        preTotal = round == 1 ? firstPreRoundSeconds : preRoundSeconds;
        preLeft = preTotal;
        ctx.setTimer(preLeft, preTotal, round == 1 ? McmGameContext.GAME_STARTING_IN : McmGameContext.ROUND_STARTS_IN);
        if (round > 1) ctx.broadcast("§6§lMeltdown §7» §fRound §a" + round + "§7/" + rounds + " §fis about to begin. Your team has a new entrance.");
        preRoundTick();
        updateHud();
    }

    private static final String[][] TUTORIAL = {
            {"§f§lBows will freeze enemies in one-shot.", "§fTo eliminate a team, all members must be frozen at once. However, players can unfreeze their own teammates using the heater."},
            {"§e§lThe central areas of the lab contain large capture points of coin crates.", "§7Use the map to navigate to these.", "§fAs the game progresses, more of the inner labs will open, leading to the central core."},
            {"§c§lGradually, rooms of the labs will begin to meltdown. An alarm will warn you.", "§fBecause of this, it's best to keep moving, as falling into the lava will eliminate you with no chance of saviour."},
            {"§e§lExtra tips:", "§f• The map shows you coin crate rooms, as well as the state of the meltdown.", "§f• Enemy heaters can be broken with a punch.", "§f• Orange girders on the walls show you all the exits of a room."},
            {"§e§lHow coins are scored in Meltdown:", "§f• Capturing coin crates", "§f• Freezing enemy players", "§c• Coins are deducted if the player unfreezes"}};

    /** Pre-round second: round-1 tutorial texts (one every 5 s), "Starting in" for the last 5. */
    private void preRoundTick() {
        int elapsed = preTotal - preLeft;
        if (round == 1 && tutorial) {
            int step = Math.max(1, Math.min(5, (preTotal - 5) / TUTORIAL.length));
            if (elapsed % step == 0 && elapsed / step < TUTORIAL.length) {
                ctx.broadcast(" ");
                for (String line : TUTORIAL[elapsed / step]) ctx.broadcast(line);
                ctx.broadcast(" ");
            }
        }
        if (preLeft <= 5 && preLeft > 0) {
            List<Player> ps = onlineAlive();
            McmFx.countdownTitle(ps, "Starting in", preLeft);
            // FX audit 2026-12-15: MCC's countdown tick (mcc.countdown) for the last three numbers, like McmFx.countdown
            List<Player> plainTick = preLeft <= 3 ? McmFx.packSound(ps, "mcc.countdown", 1f, 1f) : ps;
            for (Player p : plainTick) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.2f);
        }
    }

    private void startRound() {
        for (Md15Teams.Side s : teams.sides.values()) teams.removeCage(world, journal, s);
        try { ctx.hudRoundStart(); } catch (NoSuchMethodError | AbstractMethodError ignored) { }   // owner 2026-12-15: core HUD row reset
        meltdown.release();
        phase = Phase.RUNNING;
        roundClock = 0;
        initialSides = 0;
        for (Md15Teams.Side s : teams.sides.values()) {
            s.playing = s.playing && teams.hasAlive(s);
            if (s.playing) initialSides++;
        }
        lastAliveTotal = teams.alive.size();
        recordRound();
        for (Player p : onlineAlive()) {
            p.clearTitle();
            p.setGameMode(GameMode.SURVIVAL);           // survival: punching heaters and mining crates (all other breaks are cancelled)
            if (!packSound(p, "md.meltdown_entrance")) p.playSound(p.getLocation(), Sound.BLOCK_IRON_DOOR_OPEN, 1f, 0.6f);
        }
        // a one-player side has nobody to share the telepickaxe with: hand it over straight away
        for (Md15Teams.Side s : teams.sides.values()) {
            if (!s.playing || s.pickHolder != null) continue;
            Player only = null;
            int n = 0;
            for (UUID m : s.members) if (teams.alive.contains(m)) { n++; only = Bukkit.getPlayer(m); }
            if (n == 1 && only != null) crates.onCall(only);
        }
        ctx.setTimer(roundSeconds, roundSeconds, McmGameContext.TIME_LEFT);
        updateHud();
        checkRoundEnd();
    }

    void checkRoundEnd() {
        if ((phase != Phase.RUNNING && phase != Phase.OVERTIME) || combat.busy()) return;
        List<Md15Teams.Side> aliveSides = teams.aliveSides();
        Md15Zone core = meltdown.byId.get("CORE");
        if (core.gone()) { endRound("The facility has melted down"); return; }
        if (initialSides >= 2) {
            if (aliveSides.size() > 1) return;
            // owner 2026-12-15 (bug): the round ends the moment one team is left, as in MCC. Was: the last team kept playing
            // while core crates remained ("last team standing, but core crates remain!") and mined the whole core alone.
            endRound(aliveSides.isEmpty() ? "Nobody survived" : "Last team standing");
        } else if (aliveSides.isEmpty()) {
            endRound("Round over");
        }
    }

    /** Called by the meltdown when a zone is gone; the core going means everyone left falls into the lava. */
    void onZoneGone(Md15Zone z) {
        if (!"CORE".equals(z.id) || (phase != Phase.RUNNING && phase != Phase.OVERTIME)) return;
        combat.beginBatch();
        try {
            for (UUID id : new ArrayList<>(teams.alive)) combat.eliminate(id, Md15Combat.Why.GONE);
        } finally {
            combat.endBatch();
        }
        checkRoundEnd();
    }

    private void endRound(String reason) {
        if (phase != Phase.RUNNING && phase != Phase.OVERTIME) return;
        phase = Phase.ROUND_END;
        List<Md15Teams.Side> aliveSides = teams.aliveSides();
        double pool = placementShare(1, aliveSides.size());
        for (Md15Teams.Side s : aliveSides) {
            s.place = 1;
            awardPlacement(s, pool, 1);
        }
        List<String> survivors = new ArrayList<>();
        for (UUID id : teams.alive) {
            survivors.add(teams.coloredName(id));
            roundsSurvived.merge(id, 1, Integer::sum);
        }
        ctx.broadcast(" ");
        // FX audit 2026-12-15: MCC prints "[Meltdown]: The survivors of this round are ..." (VOD frame 015935), gold tag
        if (survivors.isEmpty()) ctx.broadcast("§6[Meltdown]§f: Nobody survived this round.");
        else ctx.broadcast("§6[Meltdown]§f: The survivors of this round are " + joinNames(survivors) + "§f!");
        ctx.broadcast("§f§lTeam placements:");
        List<Md15Teams.Side> placed = new ArrayList<>();
        for (Md15Teams.Side s : teams.sides.values()) if (s.playing) placed.add(s);
        placed.sort(Comparator.comparingInt(s -> s.place <= 0 ? Integer.MAX_VALUE : s.place));
        for (Md15Teams.Side s : placed) ctx.broadcast("§f" + (s.place <= 0 ? "-" : s.place) + ". " + ctx.sideLabel(s.key));

        for (UUID id : teams.sideOf.keySet()) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            // FX audit 2026-12-15: MCC's big red "Round Over!" (no subtitle); survivors get the pack's room-clear sting
            McmFx.title(p, "§c§lRound Over!", "", 5, 50, 15);
            if (!(teams.alive.contains(id) && packSound(p, "md.room_clear")))
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1f);
        }
        roundSummary();
        fillResultRound();
        combat.resetRound();
        brittle.resetRound();
        sirens.resetRound();
        minimap.hideAll();
        mobs.resetRound();
        for (UUID id : new ArrayList<>(teams.alive)) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) { p.setGlowing(false); p.setFreezeTicks(0); McmSpectator.makeSpectator(p, overview()); }
        }
        teams.alive.clear();
        removeFx();
        breakLeft = betweenRoundsSeconds;
        boolean last = round >= rounds;
        ctx.setTimer(breakLeft, betweenRoundsSeconds, last ? McmGameContext.BACK_TO_HUB_IN : McmGameContext.NEXT_ROUND_IN);
        if (last) finalSummary();
        else startRestore();
        updateHud();
    }

    // ---- championship results: exact per-round record (McmApi.putResultDetail, results page)
    private final List<Map<String, Object>> resultRounds = new ArrayList<>();
    private Map<String, Object> curResultRound;
    private Map<UUID, Integer> baseFreezes = new HashMap<>(), baseFrozen = new HashMap<>(), baseThaws = new HashMap<>(),
            baseCrates = new HashMap<>(), baseHeaters = new HashMap<>(), baseShatters = new HashMap<>();

    private String resultTeamName(String side) {
        if (side == null) return "?";
        if (side.startsWith("TEAM:")) return side.substring(5);
        for (Map.Entry<UUID, String> e : teams.sideOf.entrySet())
            if (side.equals(e.getValue())) { String n = teams.names.get(e.getKey()); if (n != null) return n; }
        return org.bukkit.ChatColor.stripColor(ctx.sideLabel(side));
    }

    /** Records the round that just started and snapshots the cumulative counters. */
    private void recordRound() {
        baseFreezes = new HashMap<>(combat.freezes);
        baseFrozen = new HashMap<>(combat.frozenCount);
        baseThaws = new HashMap<>(combat.thawsDone);
        baseCrates = new HashMap<>(crates.mined);
        baseHeaters = new HashMap<>(combat.heatersPlaced);
        baseShatters = new HashMap<>(mobs.shattered);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("start", System.currentTimeMillis());
        r.put("map", "Round " + round);
        resultRounds.add(r);
        curResultRound = r;
        publishResultDetail();
    }

    private static int delta(Map<UUID, Integer> now, Map<UUID, Integer> base, UUID id) {
        return Math.max(0, now.getOrDefault(id, 0) - base.getOrDefault(id, 0));
    }

    /** Fills places, survivors and per-player stats of the round that is ending (call before the combat reset). */
    private void fillResultRound() {
        Map<String, Object> r = curResultRound;
        if (r == null) return;
        List<Md15Teams.Side> placed = new ArrayList<>();
        for (Md15Teams.Side s : teams.sides.values()) if (s.playing) placed.add(s);
        placed.sort(Comparator.comparingInt(s -> s.place <= 0 ? Integer.MAX_VALUE : s.place));
        Map<String, Object> places = new LinkedHashMap<>();
        for (Md15Teams.Side s : placed) places.put(resultTeamName(s.key), s.place <= 0 ? placed.size() : s.place);
        r.put("places", places);
        List<String> surv = new ArrayList<>();
        for (UUID id : teams.alive) surv.add(teams.names.getOrDefault(id, "?"));
        r.put("survivors", surv);
        Map<String, Object> players = new LinkedHashMap<>();
        for (Map.Entry<UUID, String> e : teams.sideOf.entrySet()) {
            UUID id = e.getKey();
            Md15Teams.Side s = teams.sides.get(e.getValue());
            if (s == null || !s.playing) continue;
            Map<String, Object> pm = new LinkedHashMap<>();
            pm.put("freezes", delta(combat.freezes, baseFreezes, id));
            pm.put("frozen", delta(combat.frozenCount, baseFrozen, id));
            pm.put("thaws", delta(combat.thawsDone, baseThaws, id));
            pm.put("crates", delta(crates.mined, baseCrates, id));
            pm.put("heaters", delta(combat.heatersPlaced, baseHeaters, id));
            pm.put("shatters", delta(mobs.shattered, baseShatters, id));
            pm.put("aliveSeconds", Math.max(0, combat.diedAt.getOrDefault(id, roundClock)));
            pm.put("team", resultTeamName(e.getValue()));
            players.put(teams.names.getOrDefault(id, id.toString()), pm);
        }
        r.put("players", players);
        publishResultDetail();
    }

    private void publishResultDetail() {
        try {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("rounds", new ArrayList<>(resultRounds));
            d.put("badge", resultRounds.size() + (resultRounds.size() == 1 ? " round" : " rounds"));
            com.mcm.api.McmApi.putResultDetail("meltdown15", d);
        } catch (NoSuchMethodError | NoClassDefFoundError | RuntimeException ignored) { }
    }

    private static String joinNames(List<String> names) {
        if (names.size() == 1) return names.get(0);
        return String.join("§f, ", names.subList(0, names.size() - 1)) + " §fand " + names.get(names.size() - 1);
    }

    /** Puts the facility back while the "NEXT ROUND IN" timer runs (25k blocks a tick, forced after 8 s). */
    private void startRestore() {
        if (restoreTask != null) restoreTask.cancel();
        final int[] ticks = {0};
        restoreTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            ticks[0]++;
            boolean done = journal.restoreSome(25_000);
            if (!done && ticks[0] >= 160) {
                int n = journal.size();
                journal.restoreSome(Integer.MAX_VALUE);
                plugin.getLogger().warning("Meltdown 15: map restore forced synchronously (" + n + " blocks left)");
                done = true;
            }
            if (done) {
                removeFx();
                if (restoreTask != null) { restoreTask.cancel(); restoreTask = null; }
            }
        }, 1L, 1L);
    }

    /**
     * owner 2026-12-15: MCC's per-round chat summary, 1:1 with meltdown_refs/round_summary_chat.png:
     * aqua "[icon] Here's how you did this round:" then grey "  ↳ [sword] Eliminated N players." / "  ↳ [ice] Froze N players.".
     * Icons are glyphs of the pack font mcmmd:chat; without the pack the client would show boxes, so plain text is sent.
     * Call before combat.resetRound() (it reads the round's eliminations and the freeze snapshot).
     */
    private void roundSummary() {
        for (UUID id : teams.sideOf.keySet()) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            boolean pack = McmFx.hasPack(p);
            int elims = combat.roundElims.getOrDefault(id, 0), froze = delta(combat.freezes, baseFreezes, id);
            p.sendMessage(Md15Chat.header(pack));
            p.sendMessage(Md15Chat.line(pack, Md15Chat.SWORD, "Eliminated " + elims + (elims == 1 ? " player." : " players.")));
            p.sendMessage(Md15Chat.line(pack, Md15Chat.ICE, "Froze " + froze + (froze == 1 ? " player." : " players.")));
        }
    }

    private void finalSummary() {
        for (UUID id : teams.sideOf.keySet()) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            p.sendMessage("§6§lMeltdown §7» §fCrates: §e" + crates.mined.getOrDefault(id, 0) + " §8| §fFreezes: §b"
                    + combat.freezes.getOrDefault(id, 0) + " §8| §fRounds survived: §a" + roundsSurvived.getOrDefault(id, 0) + "/" + rounds);
        }
    }

    /** owner 2026-12-15: one coin crate's team pool: MCC 10 x teams / teams-reference x game-weight. */
    double crateCoins() {
        double scale = teamsRef > 0 && initialSides > 0 ? initialSides / (double) teamsRef : 1.0;
        return coinsCrate * scale * gameWeight;
    }

    /** owner 2026-12-15: a freeze (and its takeback when thawed): MCC 25 x game-weight. */
    double freezeCoins() { return coinsFreeze * gameWeight; }

    /** owner 2026-12-15: shatter (OURS, monsters) x game-weight. */
    double shatterCoins() { return coinsShatter * gameWeight; }

    /**
     * owner 2026-12-15: the placement pool of {@code count} sides tied at {@code place}. MCC's table (10 places for 10 teams) is
     * stretched over the teams at the start (place p of T reads entry floor((p - 1) x 10 / T)), then x game-weight.
     */
    double placementShare(int place, int count) {
        int[] table = placement;
        int teams = initialSides;
        if (teamsRef > 0 && teams > 0 && table.length > 0) {
            int[] t = new int[teams];
            for (int i = 0; i < teams; i++) t[i] = table[Math.min(table.length - 1, (int) Math.floor(i * (double) table.length / teams))];
            table = t;
        }
        return McmCoins.tiedShare(table, place, count) * gameWeight;
    }

    /** Pays a placement pool to a side: each online member gets the core's per-member share. */
    void awardPlacement(Md15Teams.Side side, double pool, int place) {
        if (pool <= 0) return;
        List<UUID> on = new ArrayList<>();
        for (UUID m : side.members) if (Bukkit.getPlayer(m) != null) on.add(m);
        if (on.isEmpty()) return;
        double each = ctx.teamShare(pool, on.size());
        for (UUID m : on) if (each > 0) ctx.addCoins(m, each, "Placed #" + place);
    }

    // ================================================================== ticking

    private void second() {
        if (ctx == null || world == null) return;
        switch (phase) {
            case PRE_ROUND -> {
                preLeft--;
                ctx.setTimer(Math.max(0, preLeft), preTotal, round == 1 ? McmGameContext.GAME_STARTING_IN : McmGameContext.ROUND_STARTS_IN);
                if (preLeft <= 0) startRound();
                else preRoundTick();
                updateHud();
            }
            case RUNNING, OVERTIME -> runningSecond();
            case ROUND_END -> {
                breakLeft--;
                boolean last = round >= rounds;
                ctx.setTimer(Math.max(0, breakLeft), betweenRoundsSeconds, last ? McmGameContext.BACK_TO_HUB_IN : McmGameContext.NEXT_ROUND_IN);
                if (breakLeft > 0) { keepSpectators(); return; }
                if (last) {
                    phase = Phase.ENDING;
                    finishOnce("Meltdown over");
                } else {
                    round++;
                    beginPreRound();
                }
            }
            default -> { }
        }
    }

    private void runningSecond() {
        combat.beginBatch();
        try {
            roundClock++;
            for (UUID id : new ArrayList<>(teams.alive)) {
                Player p = Bukkit.getPlayer(id);
                if (p == null || !p.isOnline() || p.getWorld() != world) combat.eliminate(id, Md15Combat.Why.QUIT);
            }
            if (phase == Phase.RUNNING && roundClock >= roundSeconds) {
                phase = Phase.OVERTIME;
                ctx.broadcast("§e[▶] §c§lOVERTIME! §fThe central core is melting down.");
                if (world != null) ctx.banner(world.getPlayers(), McmGameContext.BANNER_CLOCK, "OVERTIME!");   // owner 2026-12-16
                // FX audit 2026-12-15: the alarm sting marks overtime (pack: meltdown alarm, PACK_ASSETS.md suggests it)
                if (world != null) for (Player op : world.getPlayers()) alarm(op, true);
            }
            meltdown.second(roundClock);
            if (phase != Phase.RUNNING && phase != Phase.OVERTIME) return;
            combat.second();
            crates.enforceSingle();
            crates.sweepSkins();
            mobs.second(roundClock);
        } finally {
            combat.endBatch();
        }
        if (phase != Phase.RUNNING && phase != Phase.OVERTIME) return;
        if (phase == Phase.OVERTIME) {
            ctx.setTimer(0, roundSeconds);
            ctx.setTimerLabel("OVERTIME!", false);
        } else {
            ctx.setTimer(Math.max(0, roundSeconds - roundClock), roundSeconds, McmGameContext.TIME_LEFT);
        }
        keepSpectators();
        updateHud();
        checkRoundEnd();
        if ((phase == Phase.RUNNING || phase == Phase.OVERTIME) && roundClock >= roundSeconds + overtimeSeconds + 15) endRound("Time up");
    }

    private void fastTick() {
        if (phase != Phase.RUNNING && phase != Phase.OVERTIME) return;
        combat.fastTick();
        meltdown.fastTick();
        brittle.fastTick();
        sirens.fastTick();
        minimap.fastTick();
        combat.beginBatch();
        try {
            for (UUID id : new ArrayList<>(teams.alive)) {
                Player p = Bukkit.getPlayer(id);
                if (p == null || p.getWorld() != world) continue;
                p.setFoodLevel(20);
                Location l = p.getLocation();
                if (l.getY() < layout.deathY || l.getBlock().getType() == Material.LAVA) combat.eliminate(id, Md15Combat.Why.LAVA);
            }
        } finally {
            combat.endBatch();
        }
    }

    /** Spectators in the run world stay inside the arena box. */
    private void keepSpectators() {
        Md15Map.Box a = layout.arena;
        for (Player p : world.getPlayers()) {
            if (p.getGameMode() != GameMode.SPECTATOR) continue;
            Location l = p.getLocation();
            if (!a.contains(l.getBlockX(), Math.max(a.y1(), Math.min(a.y2(), l.getBlockY())), l.getBlockZ()) || l.getY() < a.y1() - 20 || l.getY() > a.y2() + 40)
                p.teleport(overview());
        }
    }

    void playersRemainCall() {
        if (phase != Phase.RUNNING && phase != Phase.OVERTIME) return;
        int n = teams.alive.size(), prev = lastAliveTotal;
        lastAliveTotal = n;
        if (n >= prev || n <= 0) return;
        if (n <= 5) {
            ctx.broadcast("§e[▶] §b§lOnly " + n + (n == 1 ? " player remains!" : " players remain!"));
            return;
        }
        for (int m : new int[]{10, 20, 30}) {
            if (prev > m && n <= m) { ctx.broadcast("§e[▶] §b§l" + m + " players remain!"); return; }
        }
    }

    // ================================================================== HUD

    private void updateHud() {
        if (ctx == null) return;
        List<String> lines = new ArrayList<>();
        lines.add("§fRound: §a" + round + "/" + rounds);
        // owner 2026-12-04: MCC Meltdown: Round + the Team dots row only (Teams alive / Players alive / Next are not MCC)
        ctx.setSidebarLines(lines);
        // owner 2026-12-15: the team dots go into the per-viewer rows, not the footer. While a footer is set the core cuts
        // the coin block down to the viewer's own team (that is why Meltdown only showed "your" coins); with rows the
        // coin block stays the normal "Game Coins" standings of every other game.
        try {
            ctx.setSidebarFooter(null);
            ctx.setSidebarRows(id -> teams.sideOf.containsKey(id) ? List.of(teams.dots(id, combat::isFrozen)) : List.of());
        } catch (AbstractMethodError | NoSuchMethodError ignored) {
            // older core
        }
        if (phase != Phase.RUNNING && phase != Phase.OVERTIME) return;
        for (Player p : onlineAlive()) {
            UUID id = p.getUniqueId();
            if (combat.isFrozen(id)) continue;           // the heat bar owns their action bar
            Md15Zone z = meltdown.zoneOf(p);
            StringBuilder sb = new StringBuilder("§7Room: §f").append(z == null ? "Corridor" : z.name);
            if (z != null) {
                sb.append(" §8| ").append(switch (z.stage) {
                    case SAFE -> "§aSafe";
                    case WARN -> "§e⚠ Meltdown in " + Math.max(0, z.meltAt - roundClock) + "s";
                    case ORANGE -> "§6⚠ Meltdown in " + Math.max(0, z.meltAt - roundClock) + "s";
                    case MELTING, GONE -> "§c§l⚠ MELTING - GET OUT";
                });
            }
            Md15Teams.Side s = teams.side(id);
            if (s != null && id.equals(s.pickHolder)) sb.append(" §8| §6Telepickaxe");
            Integer back = combat.heaterReturnAt.get(id);
            if (back != null) sb.append(" §8| §7Heater ").append(Math.max(0, back - roundClock)).append("s");
            McmFx.actionBar(p, sb.toString());
        }
    }

    // ================================================================== kit & helpers

    ItemStack tagged(Material m, String id, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(McmFx.text(name).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(McmFx.text(s).decoration(TextDecoration.ITALIC, false));
        meta.lore(l);
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, id);
        Integer cmd = PACK_MODELS.get(id);
        if (cmd != null) meta.setCustomModelData(cmd);   // pack art (PACK_ASSETS.md); pack-less clients see the base item
        it.setItemMeta(meta);
        return it;
    }

    /** custom_model_data of the kit items in the live pack (models/item/bow|campfire|diamond_pickaxe|stone_pickaxe.json). */
    private static final Map<String, Integer> PACK_MODELS = Map.of("bow", 15101, "heater", 15102, "pick", 15103, "pick_call", 15104);

    String itemId(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING);
    }

    boolean hasItem(Player p, String id) {
        for (ItemStack it : p.getInventory().getContents()) if (id.equals(itemId(it))) return true;
        return false;
    }

    ItemStack heaterItem() {
        return tagged(Material.CAMPFIRE, "heater", "§6Heater", "§7Place it to thaw frozen teammates (4 blocks).", "§7Enemies can break it with one punch.");
    }

    private ItemStack mapItem() {
        ItemStack it = tagged(Material.FILLED_MAP, "map", "§9Facility Map", "§7Room meltdown states and capture crates.");
        if (mapView != null && it.getItemMeta() instanceof MapMeta mm) {
            mm.setMapView(mapView);
            it.setItemMeta(mm);
        }
        return it;
    }

    private void giveKit(Player p) {
        PlayerInventory inv = p.getInventory();
        inv.clear();
        ItemStack bow = tagged(Material.BOW, "bow", "§bFrost Bow", "§7One hit freezes an enemy.");
        ItemMeta bm = bow.getItemMeta();
        bm.addEnchant(Enchantment.INFINITY, 1, true);
        bow.setItemMeta(bm);
        inv.setItem(0, bow);
        inv.setItem(1, heaterItem());
        inv.setItem(2, crates.callItem());
        inv.setItem(3, mapItem());
        inv.setItem(9, new ItemStack(Material.ARROW));
        Md15Teams.Side s = teams.side(p.getUniqueId());
        Color color = s == null || s.solo() ? Color.WHITE : s.color;
        inv.setChestplate(leather(Material.LEATHER_CHESTPLATE, color));
        inv.setLeggings(leather(Material.LEATHER_LEGGINGS, color));
        inv.setBoots(leather(Material.LEATHER_BOOTS, color));
        inv.setHeldItemSlot(0);
        setBreakSpeed(p, CRATE_VANILLA_SECONDS / crateMineSeconds);
    }

    /** A diamond pickaxe breaks the crate block (raw gold, hardness 5) in 19 ticks in vanilla survival. */
    private static final double CRATE_VANILLA_SECONDS = 19 / 20.0;

    private static void setBreakSpeed(Player p, double v) {
        AttributeInstance a = p.getAttribute(Attribute.PLAYER_BLOCK_BREAK_SPEED);
        if (a != null) a.setBaseValue(v);
    }

    private ItemStack leather(Material m, Color c) {
        ItemStack it = new ItemStack(m);
        LeatherArmorMeta meta = (LeatherArmorMeta) it.getItemMeta();
        meta.setColor(c);
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_DYE);
        it.setItemMeta(meta);
        return it;
    }

    void cleanupPlayer(Player p) {
        p.getInventory().clear();
        for (PotionEffect e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());
        p.setFireTicks(0);
        p.setFreezeTicks(0);
        p.setGlowing(false);
        p.setFallDistance(0f);
        AttributeInstance a = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        p.setHealth(Math.max(1.0, a == null ? 20.0 : a.getValue()));
        p.setFoodLevel(20);
        p.setSaturation(5f);
        setBreakSpeed(p, 1.0);
    }

    private void cleanupPlayers() {
        for (UUID id : new ArrayList<>(teams.sideOf.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                cleanupPlayer(p);
                if (p.getGameMode() != GameMode.SURVIVAL) p.setGameMode(GameMode.SURVIVAL);
            }
        }
    }

    /** Broadcast an MCC event line ({@code [▶] ...}) with a sound for everyone in the facility. */
    void announce(String text, Sound sound) { announce(text, sound, null, null); }

    /** owner 2026-12-16: {@link #announce} plus MCC's event banner (refs images/88, 89) for everyone in the facility. */
    void announce(String text, Sound sound, String icon, String banner) {
        ctx.broadcast("§e[▶] " + text);
        if (banner != null && world != null) ctx.banner(world.getPlayers(), icon, banner);
        if (world != null && sound != null) for (Player p : world.getPlayers()) p.playSound(p.getLocation(), sound, 0.8f, 1f);
    }

    void alarm(Player p, boolean start) {
        if (packSound(p, start ? "md.meltdown_alarm_start" : "md.meltdown_alarm_loop")) return;
        if (start) p.playSound(p.getLocation(), Sound.BLOCK_BELL_USE, 1f, 0.5f);
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1f, start ? 0.5f : 0.7f);
    }

    /** Plays mcc15.&lt;key&gt; (minecraft-namespace mirror of mcc15:md.*, see PACK_ASSETS.md) when pack-sounds is on; callers keep a vanilla fallback. */
    boolean packSound(Player p, String key) {
        return packSounds && p != null && McmFx.packSound(p, "mcc15." + key, 1f, 1f);
    }

    /** FX audit 2026-12-15: a positional sound at {@code at} for the facility's players within {@code range}: the pack sound
     *  {@code md.<key>} for players who have it, the vanilla fallback for the rest. */
    void worldSound(Location at, String packKey, Sound fallback, float vol, float pitch, double range) {
        if (world == null || at == null || at.getWorld() != world) return;
        double r2 = range * range;
        for (Player p : world.getPlayers()) {
            if (p.getLocation().distanceSquared(at) > r2) continue;
            if (packSounds && McmFx.hasPack(p)) p.playSound(at, "minecraft:mcc15." + packKey, org.bukkit.SoundCategory.MASTER, vol, pitch);
            else if (fallback != null) p.playSound(at, fallback, vol, pitch);
        }
    }

    /** owner 2026-12-15: MCC-style game sound {@code mcc.meltdown.<moment>} (resourcepack/src/add_game_sounds.py) at a spot for the
     *  facility's players within {@code range} who have the pack; callers keep their vanilla sound for everyone else. */
    void gameSoundAt(Location at, String moment, float vol, double range) {
        if (world == null || at == null || at.getWorld() != world) return;
        double r2 = range * range;
        for (Player p : world.getPlayers()) {
            if (!McmFx.hasPack(p) || p.getLocation().distanceSquared(at) > r2) continue;
            p.playSound(at, "minecraft:mcc.meltdown." + moment, org.bukkit.SoundCategory.MASTER, vol, 1f);
        }
    }

    boolean isParticipantNow(UUID id) {
        if (ctx == null) return false;
        for (Player p : ctx.participants()) if (p.getUniqueId().equals(id)) return true;
        return false;
    }

    private List<Player> onlineAlive() {
        List<Player> list = new ArrayList<>();
        for (UUID id : teams.alive) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) list.add(p);
        }
        return list;
    }

    Random rng() { return rng; }

    // ================================================================== queries for the listener

    boolean active() { return phase != Phase.IDLE && world != null; }
    /** Round is being played (freezing, heaters, crates). */
    boolean live() { return phase == Phase.RUNNING || phase == Phase.OVERTIME; }
    boolean inWorld(Entity e) { return world != null && e.getWorld() == world; }
    boolean isAlive(UUID id) { return teams.alive.contains(id); }
    boolean isParticipant(UUID id) { return teams.sideOf.containsKey(id); }
    JavaPlugin plugin() { return plugin; }
}
