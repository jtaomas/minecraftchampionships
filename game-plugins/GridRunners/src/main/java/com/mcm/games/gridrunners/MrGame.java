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
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Display;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Grid Runners, MCC replica ({@code gridrunnersmcc}): a close recreation of the real Noxcrew course built by code in its own
 * void world (see {@link MrCourse}, {@link MrBuild}). Eight real MCC rooms (Ravager's Temple, Wild West, Sewer, Saw Mill,
 * Stone Pyramid, Search the House, Temple of BOOM!, Townhouse Slide), then the Weave sprint and the FINISH arch. Same flow
 * and scoring as {@link Mcc15Game}: every team has its own lane, doors open when THAT team clears a room, one 12:00 clock,
 * nobody can be hurt (except the creepers of Temple of BOOM!, where a death only costs time), team-pool coins paid at the end.
 * Sources and reference images: research/mcc_archive/grid_runners/mcc_replica/ and GR_MCC_REPLICA.md.
 */
public final class MrGame implements McmGame {
    public static final String ID = "gridrunnersmcc";

    private enum Phase { IDLE, LOADING, COUNTDOWN, RUNNING, ENDING }

    final GridRunnersPlugin plugin;
    final NamespacedKey laneKey;
    McmGameContext ctx;
    World world;
    private Phase phase = Phase.IDLE;
    final List<MrLane> lanes = new ArrayList<>();
    final Map<UUID, MrLane> laneOf = new HashMap<>();
    final Map<UUID, PData> data = new HashMap<>();
    private BukkitTask task, endTask, loadTimeout;
    private SpectatorGuard guard;
    private final MrBuild build;
    private final MrRooms rooms;
    int gameTick;
    private int cdTick, countdown, finishedCount, gen;
    private int[] order = {1, 2, 3, 4, 5, 6, 7, 8};
    private int nRooms = 8;

    private int gameSeconds = 720, introSeconds = 10, broadcastTop = 3;
    int assistBelow = 4;
    // room difficulty / team scaling (mcc.rooms.*, N = active players of the lane when the room is entered)
    int ravBase = 4, ravPer = 3, ravMax = 16, ravAlive = 12, ravHpBase = 30, ravHpPer = 12, ravGlowTicks = 400;
    int boomBase = 4, boomPer = 2;
    boolean sewerHint = true, pyrSoloLatch = true, houseShuffle = true, townShaftOnly = true;
    int sawSteps = MrCourse.SAW_STEPS, sawPushback = 1, pyrHoldTicks = 100;
    final NamespacedKey shaftKey;
    private boolean requireAll = true, payImmediate = false, rankByDuration = true;
    private final boolean[] roomOn = new boolean[9];
    private double roomFirst = 175, roomStep = 17, roomMin = 0;
    private int[] coursePlacement = {500, 400, 320, 255, 200, 155, 120, 95, 75, 55};

    static final class PData {
        int area;
        boolean finished;
    }

    public MrGame(GridRunnersPlugin plugin) {
        this.plugin = plugin;
        this.teamGlow = new TeamGlow(plugin,
                () -> ctx == null ? List.<Player>of() : ctx.participants(),
                p -> { MrLane l = laneOf.get(p.getUniqueId()); return l == null ? null : "GR:" + System.identityHashCode(l); },
                p -> (phase == Phase.COUNTDOWN || phase == Phase.RUNNING) && world != null && p.getWorld() == world);
        laneKey = new NamespacedKey(plugin, "grmcc_lane");
        shaftKey = new NamespacedKey(plugin, "grmcc_shaft");
        build = new MrBuild(plugin);
        rooms = new MrRooms(this);
    }

    @Override public String id() { return ID; }
    @Override public String displayName() { return "Grid Runners (MCC replica)"; }
    @Override public Material icon() { return Material.GOLD_BLOCK; }
    @Override public String description() { return "Replica of the real MCC Grid Runners: eight Noxcrew rooms, then the Weave sprint to the FINISH arch."; }
    @Override public boolean useCoreScoreboard() { return true; }
    @Override public String currentMap() { return phase == Phase.IDLE ? null : MrCourse.WORLD; }
    @Override public String currentMapTitle() { return phase == Phase.IDLE ? null : "MCC Grid Runners (replica)"; }

    void log(String s) { plugin.getLogger().info("[GRMCC] " + s); }

    // ------------------------------------------------------------------ world and config

    World ensureWorld() {
        World w = McmBuild.voidWorld(MrCourse.WORLD);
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
        w.setSpawnLocation(4, 65, 15);
        return w;
    }

    /** Builds the geometry of all 12 lanes in the background (once; no-op when it exists). */
    void prewarm() {
        if (phase != Phase.IDLE || build.busy()) return;
        if (world == null) world = ensureWorld();
        if (world == null) return;
        build.ensure(world, MrCourse.MAX_LANES, ok -> log("course pre-build " + (ok ? "ok" : "incomplete (see log)")));
    }

    private void loadConfig() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        var c = plugin.getConfig();
        gameSeconds = Math.max(30, c.getInt("mcc.game-seconds", 720));
        introSeconds = Math.max(3, c.getInt("mcc.intro-seconds", 10));
        requireAll = c.getBoolean("mcc.finish.require-all", true);
        assistBelow = Math.max(0, c.getInt("mcc.assist-below-players", 4));
        broadcastTop = Math.max(0, c.getInt("mcc.chat.broadcast-top", 3));
        for (int k = 1; k <= 8; k++) roomOn[k] = c.getBoolean("mcc.rooms." + MrCourse.KEYS[k] + ".enabled", true);
        ravBase = Math.max(1, c.getInt("mcc.rooms.ravager.mobs-base", 4));
        ravPer = Math.max(0, c.getInt("mcc.rooms.ravager.mobs-per-player", 3));
        ravMax = Math.max(1, Math.min(40, c.getInt("mcc.rooms.ravager.mobs-max", 16)));
        ravAlive = Math.max(3, Math.min(40, c.getInt("mcc.rooms.ravager.max-alive", 12)));
        ravHpBase = Math.max(1, c.getInt("mcc.rooms.ravager.ravager-hp-base", 30));
        ravHpPer = Math.max(0, c.getInt("mcc.rooms.ravager.ravager-hp-per-player", 12));
        ravGlowTicks = 20 * Math.max(0, c.getInt("mcc.rooms.ravager.glow-after-seconds", 20));
        boomBase = Math.max(1, c.getInt("mcc.rooms.boom.creepers-base", 4));
        boomPer = Math.max(0, c.getInt("mcc.rooms.boom.creepers-per-player", 2));
        sewerHint = c.getBoolean("mcc.rooms.sewer.step-hint", true);
        sawSteps = Math.max(1, Math.min(MrCourse.SAW_TRACK_LEN, c.getInt("mcc.rooms.sawmill.steps", MrCourse.SAW_STEPS)));
        sawPushback = Math.max(0, c.getInt("mcc.rooms.sawmill.wrong-pushback", 1));
        pyrHoldTicks = (int) Math.round(20 * Math.max(0, c.getDouble("mcc.rooms.pyramid.hold-seconds", 5)));
        pyrSoloLatch = c.getBoolean("mcc.rooms.pyramid.solo-latch", true);
        houseShuffle = c.getBoolean("mcc.rooms.house.shuffle", true);
        townShaftOnly = c.getBoolean("mcc.rooms.townhouse.shaft-only", true);
        roomFirst = c.getDouble("coins.room-first", 175);
        roomStep = c.getDouble("coins.room-step", 17);
        roomMin = c.getDouble("coins.room-minimum", 0);
        coursePlacement = McmCoins.toIntArray(c.getList("coins.course-placement"), new int[]{500, 400, 320, 255, 200, 155, 120, 95, 75, 55});
        rankByDuration = !"clear-order".equalsIgnoreCase(c.getString("coins.room-rank", "duration"));
        // owner 2026-12-01: the replica pays each room the moment the team clears it (own key; gridrunners15 keeps coins.pay-timing)
        payImmediate = !"end".equalsIgnoreCase(c.getString("mcc.pay-timing", "immediate"));
    }

    // ------------------------------------------------------------------ stages

    int kind(int stage) {
        if (stage <= 0) return 0;
        if (stage <= nRooms) return order[stage - 1];
        return MrCourse.R_SPRINT;
    }

    int kindOfLane(MrLane l) { return kind(l.stage); }

    private void computeOrder() {
        List<Integer> o = new ArrayList<>();
        for (int k = 1; k <= 8; k++) if (roomOn[k]) o.add(k);
        if (o.isEmpty()) o.add(1);
        order = o.stream().mapToInt(Integer::intValue).toArray();
        nRooms = order.length;
    }

    private static String roomName(int kind) { return MrCourse.NAME[kind].replace("!", ""); }

    private static String mmss(int ticks) {
        int s = Math.max(0, ticks) / 20;
        return String.format("%02d:%02d", s / 60, s % 60);
    }

    private boolean inRegion(Location loc, MrLane l, int stage) {
        int k = kind(stage);
        if (k <= 0) return false;
        double lz = loc.getZ() - l.dz();
        return lz >= 0 && lz <= 32 && MrCourse.inRoomX(loc.getX(), k);
    }

    private Location spawnLoc(MrLane l, int stage) { return MrCourse.roomSpawn(world, kind(stage), l.index); }

    // ------------------------------------------------------------------ start

    @Override
    public void start(McmGameContext context) {
        stop();
        ctx = context;
        loadConfig();
        world = ensureWorld();
        if (world == null) {
            McmGameContext c = ctx;
            ctx = null;
            c.finish("Grid Runners (MCC replica) world could not be created");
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
        phase = Phase.LOADING;
        teamGlow.start();
        final int g = ++gen;
        ctx.setSidebarLines(List.of("§7Building the course..."));
        build.ensure(world, lanes.size(), ok -> {
            if (g != gen || phase != Phase.LOADING) return;
            if (!ok) log("course geometry incomplete for some lane (see log)");
            computeOrder();
            loadChunks(g);
        });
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
        for (MrLane lane : lanes)
            for (int cx = -1; cx <= 21; cx++)
                for (int cz = (lane.dz() - 1) >> 4; cz <= (lane.dz() + 33) >> 4; cz++) {
                    final int fx = cx, fz = cz;
                    pending[0]++;
                    world.getChunkAtAsync(fx, fz, true).whenComplete((ch, err) -> {
                        if (g != gen) return;
                        if (ch != null) world.addPluginChunkTicket(fx, fz, plugin);
                        if (--pending[0] <= 0) go.run();
                    });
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
            MrLane l = new MrLane(0, "§fRunners");
            lanes.add(l);
            for (Player p : ctx.participants()) { l.members.add(p.getUniqueId()); laneOf.put(p.getUniqueId(), l); }
        }
    }

    private void addSide(String key, List<Player> players) {
        MrLane lane;
        if (lanes.size() < MrCourse.MAX_LANES) {
            lane = new MrLane(lanes.size(), ctx.sideLabel(key));
            lanes.add(lane);
        } else {
            lane = lanes.stream().min(Comparator.comparingInt(l -> l.members.size())).orElse(lanes.get(0));
            log("more teams than lanes: " + key + " shares lane " + lane.index);
        }
        lane.sideKeys.add(key);
        for (Player p : players) {
            if (laneOf.containsKey(p.getUniqueId())) continue;
            lane.members.add(p.getUniqueId());
            laneOf.put(p.getUniqueId(), lane);
        }
    }

    private void beginCountdown() {
        if (ctx == null) return;
        rooms.newGame();   // Search the House: this game's 5 items and prop spots (same for every lane)
        for (MrLane lane : lanes) resetLane(lane);
        Map<MrLane, Integer> pen = new HashMap<>();
        for (Player p : new ArrayList<>(ctx.participants())) {
            MrLane lane = laneOf.get(p.getUniqueId());
            if (lane == null) {
                lane = lanes.get(0);
                lane.members.add(p.getUniqueId());
                laneOf.put(p.getUniqueId(), lane);
                data.put(p.getUniqueId(), new PData());
            }
            int k = pen.merge(lane, 1, Integer::sum) - 1;
            preparePlayer(p, MrCourse.loc(world, 4.5, 64.1, MrCourse.PEN_Z[k % 4], lane.index));
            Msg.send(p, "§6§lGrid Runners §7- Complete §e" + nRooms + " rooms§7, then race to the finish! You have §e12 minutes§7.");
            Msg.send(p, "§7Faster rooms and finishing earlier earns more coins for your team.");
        }
        phase = Phase.COUNTDOWN;
        countdown = FastTest.secs(introSeconds);
        cdTick = 0;
        McmFx.title(ctx.participants(), "§6§lGrid Runners", "§eClear " + nRooms + " rooms, then sprint!", 5, 50, 10);
        try { ctx.setSidebarFooter(this::footer); } catch (Throwable t) { log("core has no sidebar footer: " + t); }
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
        setAttackSpeed(p, 4.0); // owner 2026-12-01: normal Java 1.9+ combat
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
            it.setItemMeta(meta);
        }
        return it;
    }

    // ------------------------------------------------------------------ lane blocks

    Block b(MrLane l, int x, int y, int z) { return world.getBlockAt(x, y, z + l.dz()); }

    private void resetLane(MrLane l) {
        for (int pz = 0; pz < 4; pz++)
            for (int z = 3 + 6 * pz; z <= 7 + 6 * pz; z++)
                for (int y = 64; y <= 66; y++) b(l, MrCourse.GATE_X, y, z).setType(Material.GLASS, false);
        for (int d = 0; d <= 8; d++) setDoor(l, d, false);
        rooms.restoreAll(l);
        l.entities.clear();
        world.spawn(new Location(world, MrCourse.FINISH_X + 0.5, 78.5, 15.5 + l.dz()), TextDisplay.class, t -> {
            t.getPersistentDataContainer().set(laneKey, PersistentDataType.INTEGER, l.index);
            t.setPersistent(false);   // not in l.entities: it stays when a room is cleaned up
            t.text(Msg.c("§f§lFINISH"));
            t.setBillboard(Display.Billboard.CENTER);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(8f, 8f, 8f), new AxisAngle4f()));
        });
    }

    private void setDoor(MrLane l, int d, boolean open) {
        int x = MrCourse.door(d);
        for (int z = MrCourse.DOOR_Z0; z <= MrCourse.DOOR_Z1; z++)
            for (int y = 0; y < MrCourse.DOOR_H; y++) b(l, x, 64 + y, z).setType(open ? Material.AIR : Material.LIGHT_GRAY_CONCRETE, false);   // MCC: light grey doors
        if (open && d > 0 && phase == Phase.RUNNING) GrSounds.DOOR_OPEN.play(online(l));
    }

    <T extends Entity> T tag(T e, MrLane l) {
        e.getPersistentDataContainer().set(laneKey, PersistentDataType.INTEGER, l.index);
        e.setPersistent(false);
        l.entities.add(e.getUniqueId());
        return e;
    }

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
        for (MrLane l : lanes) laneTick(l);
        if (phase != Phase.RUNNING) return;
        if (gameTick % 20 == 0) ctx.setTimer(Math.max(0, gameSeconds - gameTick / 20), gameSeconds, McmGameContext.TIME_LEFT);
        if (gameTick % 10 == 0) updateSidebar();
        if (allLanesDone()) { endGame("Every team finished the course"); return; }
        if (gameTick >= gameSeconds * 20) endGame("Time is up");
    }

    private void playerTick(Player p) {
        if (p.getWorld() != world || p.getGameMode() == GameMode.SPECTATOR) return;
        MrLane l = laneOf.get(p.getUniqueId());
        PData d = data.get(p.getUniqueId());
        if (l == null || d == null || d.finished) return;
        Location loc = p.getLocation();
        if (loc.getY() < 45 || !MrCourse.shift(MrCourse.LANE_BOX, l.index).contains(loc.toVector())) {
            p.teleport(spawnLoc(l, Math.max(1, l.stage)));
            p.setFallDistance(0);
            p.setVelocity(new Vector());
            Msg.bar(p, "§7Back in the room!");
            return;
        }
        int st = l.stage, k = kind(st);
        if (st >= 1 && d.area != st && inRegion(loc, l, st)) {
            if (l.enterTick < 0) l.enterTick = gameTick;
            enterArea(p, d, l, st);
        }
        if (st >= 1 && d.area == st) rooms.playerTick(p, l, k);
        if (gameTick % 10 == 0) {
            String bar = barText(l);
            if (!bar.isEmpty()) Msg.bar(p, bar);
        }
        if (k == MrCourse.R_SPRINT && MrCourse.shift(new BoundingBox(MrCourse.FINISH_X + 0.3, 60, 1, 346, 90, 31), l.index).contains(loc.toVector()))
            crossFinish(p, l, d);
    }

    private void enterArea(Player p, PData d, MrLane l, int stage) {
        d.area = stage;
        int k = kind(stage);
        var inv = p.getInventory();
        for (int s = 0; s < 36; s++) inv.setItem(s, null);
        switch (k) {
            case MrCourse.R_RAVAGER, MrCourse.R_BOOM -> {
                inv.setItem(0, unbreakable(Material.IRON_SWORD, "§fSword"));
                inv.setItem(1, bow());
                inv.setItem(9, new ItemStack(Material.ARROW));
            }
            case MrCourse.R_WEST, MrCourse.R_TOWN -> {
                inv.setItem(0, bow());
                inv.setItem(9, new ItemStack(Material.ARROW));
            }
            case MrCourse.R_HOUSE -> {   // MCC 34: everyone gets an iron pickaxe and an iron axe in the house
                inv.setItem(0, unbreakable(Material.IRON_PICKAXE, "§fIron Pickaxe"));
                inv.setItem(1, unbreakable(Material.IRON_AXE, "§fIron Axe"));
            }
            default -> { }
        }
        switch (k) {
            case MrCourse.R_HOUSE -> Msg.send(p, "§7Break the pictured items with the right tool: §fpickaxe§7 for stone and metal, §faxe§7 for wood and plants. Wrong tool or wrong item = 2.5s penalty.");
            case MrCourse.R_TOWN -> { if (townShaftOnly) Msg.send(p, "§7Targets only count when you shoot from §finside a honey shaft§7: slide down and take the lifts back up."); }
            case MrCourse.R_PYRAMID -> {
                int n = activePlayers(l).size();
                if (n <= 1 && pyrSoloLatch) Msg.send(p, "§7Solo: step on all three plates once, they stay pressed. Then climb the pistons.");
                else Msg.send(p, "§7Each plate (§fLeft§7, §fRight§7, §fFar§7) pushes out only its own pistons and pulls the others in: the climber calls the next plate."
                        + (n < assistBelow ? " §7A plate stays pressed §f" + (pyrHoldTicks / 20.0) + "s§7 after you step off." : ""));
            }
            default -> { }
        }
        inv.setHeldItemSlot(0);
        rooms.enter(l, k);
        Msg.title(p, "§e" + MrCourse.TITLE[k], "", 5, 40, 10);
        Msg.send(p, "§6§l! §r" + MrCourse.BAR[k].replace(" ({n})", ""));
        GrSounds.ROOM_ENTER.play(p);
    }

    private ItemStack bow() {
        ItemStack bow = unbreakable(Material.BOW, "§fBow §7(unlimited arrows)");
        bow.addUnsafeEnchantment(Enchantment.INFINITY, 1);
        return bow;
    }

    private void laneTick(MrLane l) {
        if (l.finished || l.stage < 1 || l.stage > nRooms) {
            if (!l.finished && l.stage == nRooms + 1 && gameTick % 20 == 0) checkLaneFinish(l);
            return;
        }
        rooms.tick(l, kind(l.stage));
    }

    private void go() {
        phase = Phase.RUNNING;
        gameTick = 0;
        for (MrLane l : lanes) {
            l.stage = 1;
            l.enterTick = -1;
            for (int pz = 0; pz < 4; pz++)
                for (int z = 3 + 6 * pz; z <= 7 + 6 * pz; z++)
                    for (int y = 64; y <= 66; y++) b(l, MrCourse.GATE_X, y, z).setType(Material.AIR, false);
            rooms.prepare(l, kind(1));
            openDoors(l, 0, kind(1));
            world.playSound(new Location(world, MrCourse.GATE_X, 65, 15 + l.dz()), Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 1.2f);
        }
        for (Player p : new ArrayList<>(ctx.participants())) {
            p.clearTitle();
            GrSounds.GO.play(p);
        }
        ctx.setTimer(gameSeconds, gameSeconds, McmGameContext.TIME_LEFT);
        updateSidebar();
    }

    /** Opens doors {@code from} .. {@code toKind - 1}: the door after a cleared room and the doors of rooms switched off. */
    private void openDoors(MrLane l, int from, int toKind) {
        for (int d = from; d < Math.min(toKind, 9); d++) setDoor(l, d, true);
    }

    // ------------------------------------------------------------------ progression

    void clearStage(MrLane l) {
        if (phase != Phase.RUNNING || l.stageClearing || l.finished || l.stage < 1 || l.stage > nRooms) return;
        l.stageClearing = true;
        int s = l.stage, k = kind(s);
        l.roomTicks[s] = gameTick - Math.max(l.enterTick, 0);
        l.clearTick[s] = gameTick;
        l.cleared[s] = true;
        int place = placeOf(l, s);
        log("lane " + l.index + " cleared stage " + s + " (" + roomName(k) + ") in " + mmss(l.roomTicks[s]) + " (tick " + gameTick + ")");
        roomFeedback(l, s, k, place);
        rooms.cleanup(l, k);
        for (Player p : online(l)) {
            var inv = p.getInventory();
            for (int i = 0; i < 36; i++) inv.setItem(i, null);
            inv.setItemInOffHand(null);
        }
        l.stage++;
        l.enterTick = -1;
        int nk = kind(l.stage);
        if (nk >= 1 && nk <= 8) rooms.prepare(l, nk);
        openDoors(l, k, nk);
        l.stageClearing = false;
        updateSidebar();
    }

    private void roomFeedback(MrLane l, int s, int k, int place) {
        String name = roomName(k);
        String time = mmss(l.roomTicks[s]);
        List<Player> team = online(l);
        for (Player p : team)
            Msg.send(p, "§aYour team completed §e[" + name + "] §ain §f" + time + " §7in §6[" + Msg.ordinal(place) + "] §7place");
        if (payImmediate) {
            // the core prints "+N coins (Room 3 cleared, 2nd)" per player and shows the ROOM COMPLETED! banner
            GrCoins.payPool(ctx, team, GrCoins.roomPool(roomFirst, roomStep, place, roomMin), "ROOM COMPLETED!", GrCoins.roomReason(s, place));
        } else for (Player p : team) ctx.showObjectiveBanner(p.getUniqueId(), "ROOM COMPLETED!", name.toUpperCase(Locale.ROOT));
        GrSounds.ROOM_COMPLETE.play(team);
        if (place <= broadcastTop) {
            for (Player p : new ArrayList<>(ctx.participants())) {
                if (laneOf.get(p.getUniqueId()) == l) continue;
                Msg.send(p, l.label + " §7have completed §e[" + name + "] §7in §6[" + Msg.ordinal(place) + "] §7place");
            }
        }
        if (payImmediate) l.paid[s] = true;
    }

    /** Temple of BOOM!: a death only costs time. */
    void died(Player p, MrLane l) { died(p, l, MrCourse.R_BOOM); }

    /** A death in a combat room only costs time: full health, back to that room's entrance. */
    void died(Player p, MrLane l, int kind) {
        var max = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        p.setHealth(max == null ? 20 : max.getValue());
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setVelocity(new Vector());
        p.teleport(MrCourse.roomSpawn(world, kind, l.index));
        p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 50, 0, false, false));
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 6, false, false));
        Msg.title(p, "§cYou Died!", "§7Back to the entrance", 0, 40, 10);
        if (!McmFx.packSound(p, "mcc.death", 1f, 1f)) p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_DEATH, 1f, 1f);
    }

    private void crossFinish(Player p, MrLane l, PData d) {
        if (d.finished) return;
        d.finished = true;
        GrSounds.CROSSED.play(p);
        McmFx.burst(p.getLocation().add(0, 1, 0), Color.ORANGE, 30);
        SpectatorGuard.makeSpectator(p, MrCourse.overview(world, l.index));
        if (!requireAll || activePlayers(l).isEmpty()) finishLane(l);
        else Msg.bar(p, "§aYou crossed the line! Waiting for the rest of your team...");
    }

    private void checkLaneFinish(MrLane l) {
        if (l.finished) return;
        boolean any = false;
        for (UUID u : l.members) { PData d = data.get(u); if (d != null && d.finished) any = true; }
        if (any && activePlayers(l).isEmpty()) finishLane(l);
    }

    private void finishLane(MrLane l) {
        if (l.finished) return;
        l.finished = true;
        l.place = ++finishedCount;
        l.finishTick = gameTick;
        for (Player p : online(l)) {
            PData d = data.get(p.getUniqueId());
            if (d != null) d.finished = true;
            if (p.getGameMode() != GameMode.SPECTATOR) SpectatorGuard.makeSpectator(p, MrCourse.overview(world, l.index));
            if (!payImmediate) ctx.showObjectiveBanner(p.getUniqueId(), "COURSE COMPLETED!", Msg.ordinal(l.place) + " place");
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
        for (MrLane l : lanes) if (!l.finished && !activePlayers(l).isEmpty()) return false;
        return true;
    }

    // ------------------------------------------------------------------ coins (team pools)

    private int placeOf(MrLane l, int s) {
        int place = 1;
        for (MrLane o : lanes) {
            if (o == l || !o.cleared[s]) continue;
            if (rankByDuration ? (o.roomTicks[s] < l.roomTicks[s] || (o.roomTicks[s] == l.roomTicks[s] && o.clearTick[s] < l.clearTick[s]))
                    : o.clearTick[s] < l.clearTick[s]) place++;
        }
        return place;
    }

    private void payCourse(MrLane l, boolean banner) {
        if (l.finishPaid || !l.finished) return;
        l.finishPaid = true;
        GrCoins.payPool(ctx, online(l), GrCoins.coursePool(coursePlacement, l.place), banner ? "COURSE COMPLETED!" : null,
                GrCoins.courseReason(l.place));
    }

    private void payAll() {
        for (MrLane l : lanes) {
            for (int s = 1; s <= nRooms; s++) {
                if (!l.cleared[s] || l.paid[s]) continue;
                l.paid[s] = true;
                int place = placeOf(l, s);
                GrCoins.payPool(ctx, online(l), GrCoins.roomPool(roomFirst, roomStep, place, roomMin), null, GrCoins.roomReason(s, place));
            }
            payCourse(l, false);
        }
    }

    // ------------------------------------------------------------------ room actions (called by the listener)

    boolean isRunning() { return phase == Phase.RUNNING && ctx != null; }

    boolean isLive() { return phase != Phase.IDLE && ctx != null; }

    boolean isParticipant(Player p) { return ctx != null && laneOf.containsKey(p.getUniqueId()) && data.containsKey(p.getUniqueId()); }

    void setupMob(Entity e, MrLane l) {
        tag(e, l);
        l.mobs.add(e.getUniqueId());
        if (e instanceof LivingEntity le) {
            le.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, PotionEffect.INFINITE_DURATION, 0, false, false));
            le.setRemoveWhenFarAway(false);
            if (le.getEquipment() != null) for (EquipmentSlot s : EquipmentSlot.values()) {
                try { le.getEquipment().setDropChance(s, 0f); } catch (IllegalArgumentException ignored) { }
            }
        }
        if (e instanceof Mob m) m.setCanPickupItems(false);
    }

    void arrowHit(Player shooter, Block hit, Entity arrow) {
        MrLane l = shooter == null ? null : laneOf.get(shooter.getUniqueId());
        if (l == null || !isRunning() || hit.getType() != Material.TARGET) return;
        int k = kindOfLane(l);
        if (k == MrCourse.R_TOWN && townShaftOnly && !arrow.getPersistentDataContainer().has(shaftKey, PersistentDataType.BYTE)) {
            if (rooms.isUnlitTarget(l, k, hit)) {
                GrSounds.WRONG.play(shooter);
                Msg.bar(shooter, "§cOnly shots from inside a honey shaft count! §7Slide down and shoot.");
            }
            return;
        }
        if (k == MrCourse.R_WEST || k == MrCourse.R_TOWN) rooms.arrowHit(l, k, hit);
    }

    /** Townhouse Slide: remember on the arrow whether it was fired from inside a honey shaft. */
    void arrowLaunched(Player shooter, Entity arrow) {
        MrLane l = laneOf.get(shooter.getUniqueId());
        if (l == null || !isRunning() || l.finished || kindOfLane(l) != MrCourse.R_TOWN) return;
        if (rooms.inTownShaft(shooter, l)) arrow.getPersistentDataContainer().set(shaftKey, PersistentDataType.BYTE, (byte) 1);
    }

    /** Right-click on a block (buttons, chest, lock). */
    void clickBlock(Player p, Block bl) {
        MrLane l = laneOf.get(p.getUniqueId());
        PData d = data.get(p.getUniqueId());
        if (l == null || d == null || d.finished || !isRunning() || l.stageClearing) return;
        if (MrCourse.laneAtZ(bl.getZ()) != l.index) return;
        int k = kindOfLane(l);
        if (Tag_BUTTON(bl)) rooms.press(p, l, k, bl);
        else rooms.click(p, l, k, bl);
    }

    /** Left-click on a block: starting to mine a Search the House prop with the wrong tool costs the 2.5 s penalty. */
    void leftClickBlock(Player p, Block bl) {
        MrLane l = laneOf.get(p.getUniqueId());
        PData d = data.get(p.getUniqueId());
        if (l == null || d == null || d.finished || !isRunning() || l.stageClearing) return;
        if (MrCourse.laneAtZ(bl.getZ()) != l.index || kindOfLane(l) != MrCourse.R_HOUSE) return;
        rooms.houseDig(p, l, bl, false);
    }

    /** A block was mined (the break itself is always cancelled): Search the House props are taken this way (MCC 34). */
    void breakBlock(Player p, Block bl) {
        MrLane l = laneOf.get(p.getUniqueId());
        PData d = data.get(p.getUniqueId());
        if (l == null || d == null || d.finished || !isRunning() || l.stageClearing) return;
        if (MrCourse.laneAtZ(bl.getZ()) != l.index || kindOfLane(l) != MrCourse.R_HOUSE) return;
        rooms.houseDig(p, l, bl, true);
    }

    private static boolean Tag_BUTTON(Block bl) { return org.bukkit.Tag.BUTTONS.isTagged(bl.getType()); }

    MrLane laneByIndex(Integer i) { return i == null || i < 0 || i >= lanes.size() ? null : lanes.get(i); }

    void creeperExploded(org.bukkit.entity.Creeper c) {
        MrLane l = laneOf(c);
        if (l != null && l.mobs.contains(c.getUniqueId())) rooms.creeperExploded(l, c.getLocation());
    }

    MrLane laneOf(Entity e) { return laneByIndex(e.getPersistentDataContainer().get(laneKey, PersistentDataType.INTEGER)); }

    MrLane laneOfPlayer(UUID u) { return laneOf.get(u); }

    // ------------------------------------------------------------------ HUD

    private int clearedCount(MrLane l) {
        int n = 0;
        for (int s = 1; s <= nRooms; s++) if (l.cleared[s]) n++;
        return n;
    }

    /** The shared sidebar part stays empty while running: everything is in the per-player footer ({@link GrHud}). */
    private void updateSidebar() {
        if (ctx == null) return;
        // owner 2026-12-04: Grid Runners shows its own "Rooms Completed" standings; no Game Coins block (no stray team row)
        try { ctx.setSidebarCoinBlock(McmGameContext.CoinBlock.HIDDEN); } catch (Throwable ignored) { }
        if (phase != Phase.RUNNING && phase != Phase.ENDING) { ctx.setSidebarLines(List.of("§7Get ready!")); return; }
        ctx.setSidebarLines(List.of());
    }

    private List<MrLane> sortedLanes() {
        List<MrLane> sorted = new ArrayList<>(lanes);
        sorted.sort((a, b2) -> {
            if (a.finished != b2.finished) return a.finished ? -1 : 1;
            if (a.finished) return Integer.compare(a.place, b2.place);
            int c = Integer.compare(clearedCount(b2), clearedCount(a));
            return c != 0 ? c : Integer.compare(a.index, b2.index);
        });
        return sorted;
    }

    /** Per-player sidebar under the coin block: "Room 3/8: Sewer", "Room Time: 00:41", then the compact team list. */
    private List<String> footer(UUID u) {
        MrLane l = laneOf.get(u);
        if (l == null || phase == Phase.IDLE) return List.of();
        List<String> out = new ArrayList<>();
        if (phase != Phase.RUNNING && phase != Phase.ENDING) {
            out.add(GrHud.roomLine(0, nRooms, "Start"));
            out.add(GrHud.timeLine("Room Time", -1));
        } else if (l.finished) {
            out.add("§aCourse completed! §f" + Msg.ordinal(l.place));
            out.add(GrHud.timeLine("Course Time", l.finishTick));
        } else {
            int k = kind(l.stage);
            String name = k == MrCourse.R_SPRINT ? "Weave" : roomName(k);
            int number = Math.min(Math.max(l.stage, 1), nRooms);
            out.add(k == MrCourse.R_SPRINT ? "§bFinal sprint: §f" + name : GrHud.roomLine(number, nRooms, name));
            out.add(GrHud.timeLine("Room Time", l.enterTick < 0 ? -1 : gameTick - l.enterTick));
        }
        out.add("");
        List<GrHud.Row> rows = new ArrayList<>();
        for (MrLane o : sortedLanes())
            rows.add(new GrHud.Row(o.label, clearedCount(o), nRooms, o.finished, o.place, o.dnf, o == l));
        out.addAll(GrHud.teamList(rows, 5));
        return out;
    }

    private String barText(MrLane l) {
        int k = kind(l.stage);
        if (k <= 0) return "";
        return "§f" + MrCourse.BAR[k].replace("{n}", rooms.progress(l, k));
    }

    List<Player> online(MrLane l) {
        List<Player> out = new ArrayList<>();
        for (UUID u : l.members) { Player p = Bukkit.getPlayer(u); if (p != null && p.isOnline() && p.getWorld() == world) out.add(p); }
        return out;
    }

    List<Player> activePlayers(MrLane l) {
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
        int dnf = 0;
        for (MrLane l : lanes) if (!l.finished && !l.members.isEmpty()) { l.dnf = true; dnf++; }
        log((gameTick >= gameSeconds * 20 ? "time up" : "game over") + ", " + dnf + " DNF");
        payAll();
        ctx.broadcast("§6§lGrid Runners §7- " + reason);
        for (MrLane l : sortedLanes())
            ctx.broadcast(" " + l.label + "§7: " + (l.finished ? "§a" + Msg.ordinal(l.place) + " §7" + mmss(l.finishTick) + " §8(" + clearedCount(l) + "/" + nRooms + " rooms)"
                    : "§cDNF §7(" + clearedCount(l) + "/" + nRooms + " rooms)"));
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
        for (MrLane l : lanes) { l.mobs.clear(); l.entities.clear(); }
    }

    @Override
    public void stop() { cleanup(); }

    @Override
    public boolean onLateJoin(Player player, McmGameContext context) {
        if (world == null || lanes.isEmpty() || phase == Phase.IDLE) return false;
        MrLane own = laneOf.get(player.getUniqueId());
        PData d = data.get(player.getUniqueId());
        if (own == null) {
            // owner 2026-12-15: a team member who was not online at the start (the core made him a participant) runs
            // with his team's lane if it is still on the course; a team with no lane (not in this game) or a lane that
            // already finished cannot take him (false: he spectates without cancelling his team's boost)
            if (context == null || !context.participants().contains(player) || phase == Phase.ENDING) return false;
            MrLane lane = laneFor(McmFx.sideKeyOf(context, player));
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
        SpectatorGuard.makeSpectator(player, MrCourse.overview(world, own.index));
        Msg.send(player, "§7Grid Runners is in progress - you are spectating.");
        return true;
    }

    /** owner 2026-12-15: the lane that runs side {@code key}, or null if that side is not in this game. */
    private MrLane laneFor(String key) {
        if (key == null) return null;
        for (MrLane l : lanes) if (l.sideKeys.contains(key)) return l;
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
        MrLane old = laneOf.get(id);
        if (old == null) return true;                      // not in this game: the core's late join takes him in
        try {
            MrLane nu = laneFor(newSideKey);
            if (nu == old) return true;
            old.members.remove(id);
            laneOf.remove(id);
            PData d = data.computeIfAbsent(id, k -> new PData());
            if (nu == null) {
                d.finished = true;
                if (phase != Phase.LOADING) SpectatorGuard.makeSpectator(p, MrCourse.overview(world, old.index));
                Msg.send(p, "§7Your new team is not in this Grid Runners game - you spectate.");
            } else {
                nu.members.add(id);
                laneOf.put(id, nu);
                d.area = 0;
                if (nu.finished) {
                    d.finished = true;
                    if (phase != Phase.LOADING) SpectatorGuard.makeSpectator(p, MrCourse.overview(world, nu.index));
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
        MrLane own = laneOf.get(p.getUniqueId());
        if (own != null) return new SpectatorGuard.Zone(world, MrCourse.shift(MrCourse.LANE_BOX, own.index), MrCourse.overview(world, own.index));
        return new SpectatorGuard.Zone(world, MrCourse.LANE_BOX.clone().union(MrCourse.shift(MrCourse.LANE_BOX, lanes.size() - 1)), MrCourse.overview(world, 0));
    }

    @Override
    public boolean skipWait() {
        if (ctx == null) return false;
        if (phase == Phase.COUNTDOWN) { go(); return true; }
        if (phase == Phase.ENDING && endTask != null) { endTask.cancel(); endTask = null; finishNow("Grid Runners over"); return true; }
        return false;
    }

    @Override
    public boolean skipRound() {
        if (!isRunning()) return false;
        for (MrLane l : new ArrayList<>(lanes)) {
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
        build.cancel();
    }
}
