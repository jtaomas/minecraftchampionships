package com.mcm.games.gridrunners;

import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import com.mcm.games.gridrunners.rooms.Room;
import com.mcm.games.gridrunners.rooms.RoomType;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

public final class GridRunnersGame implements McmGame {
    public static final String ID = "gridrunners";
    public static final String WORLD = "mcc_" + ID;
    public static final int Y0 = 64;
    public static final int LANE_SPACING = 80;
    public static final int MAX_LANES = 12;
    public static final int GAME_SECONDS = 600;
    public static final int HINT_AT = 60;
    public static final int SKIP_AT = 180;
    // MCC coins (base x1.0, config coins.*; the core applies the event multiplier). Team pools, shared amongst the
    // team (each member gets the MCC per-member share). See game-plugins/COINS.md.
    private int roomFirst = 175, roomStep = 17, roomMin = 0;
    private int[] coursePlacement = {500, 400, 320, 255, 200, 155, 120, 95, 75, 55};

    private enum Phase { IDLE, BUILDING, COUNTDOWN, RUNNING, ENDING }

    private final GridRunnersPlugin plugin;
    private final NamespacedKey roomKey;
    private final NamespacedKey protKey;
    private final NamespacedKey itemKey;

    private McmGameContext ctx;
    private World world;
    private Phase phase = Phase.IDLE;
    private final List<Lane> lanes = new ArrayList<>();
    private final Map<UUID, Lane> laneOf = new HashMap<>();
    private final Map<String, Room> roomById = new HashMap<>();
    private final Map<UUID, Room> lastRoom = new HashMap<>();
    private BukkitTask mainTask, endTask, clearDelayTask, preloadTimeout;
    private SpectatorGuard guard;
    /** Start-of-game clear + build, spread over ticks (~12 ms of block work per tick). */
    private final TickBuilder builder;
    /** Post-game clear, spread over ticks. */
    private final TickBuilder clearer;
    /** Lanes known to be all air (cleared since enable and not built since): skipped by the next clear. */
    private final boolean[] laneClean = new boolean[MAX_LANES];
    /** Chunks known never to have been generated (so there is nothing in them to clear). */
    private final java.util.Set<Long> knownEmptyChunks = new java.util.HashSet<>();
    /** Bumped by every start/stop so stale async chunk callbacks and build callbacks do nothing. */
    private int buildGen;
    private long steps;
    private int countdown;
    private int timeLeft;
    private final int[] roomClears = new int[9];
    private int finishedCount;

    public GridRunnersGame(GridRunnersPlugin plugin) {
        this.plugin = plugin;
        this.roomKey = new NamespacedKey(plugin, "room");
        this.protKey = new NamespacedKey(plugin, "protected");
        this.itemKey = new NamespacedKey(plugin, "item");
        this.builder = new TickBuilder(plugin, "Grid Runners build", 12);
        this.clearer = new TickBuilder(plugin, "Grid Runners arena clear", 8);
    }

    // ------------------------------------------------------------------ McmGame

    @Override public String id() { return ID; }
    @Override public String displayName() { return "Grid Runners"; }
    @Override public Material icon() { return Material.TINTED_GLASS; }
    @Override public String description() { return "Clear a grid of co-op challenge rooms and sprint to the finish."; }
    @Override public boolean useCoreScoreboard() { return true; }

    @Override
    public void start(McmGameContext context) {
        stop();
        cancelArenaClear();
        if (guard == null) guard = new SpectatorGuard(plugin, this::spectatorZone);
        this.ctx = context;
        plugin.saveDefaultConfig();
        var cfg = plugin.getConfig();
        roomFirst = Math.max(0, cfg.getInt("coins.room-first", 175));
        roomStep = Math.max(0, cfg.getInt("coins.room-step", 17));
        roomMin = Math.max(0, cfg.getInt("coins.room-minimum", 0));
        coursePlacement = com.mcm.api.McmCoins.toIntArray(cfg.getList("coins.course-placement"), coursePlacement);
        this.world = Arena.ensureWorld();
        if (world == null) {
            plugin.getLogger().severe("Could not create world " + WORLD);
            McmGameContext c = ctx;
            ctx = null;
            c.finish("Grid Runners world failed to load");
            return;
        }
        removeWorldEntities();
        lanes.clear();
        laneOf.clear();
        roomById.clear();
        lastRoom.clear();
        Arrays.fill(roomClears, 0);
        finishedCount = 0;
        steps = 0;
        timeLeft = GAME_SECONDS;

        buildLanes();
        long seed = new Random().nextLong();
        List<RoomType> pool = new ArrayList<>(List.of(RoomType.MOB_PIT, RoomType.PLATES, RoomType.PARKOUR,
                RoomType.SEARCH, RoomType.LAMPS, RoomType.SHEEP, RoomType.HOPPER, RoomType.MAZE,
                RoomType.LEVERS, RoomType.DEFEND));
        Collections.shuffle(pool, new Random(seed));
        List<RoomType> layout = new ArrayList<>(pool.subList(0, 8));
        layout.add(RoomType.FINISH);
        for (Lane lane : lanes) {
            for (int i = 0; i < 9; i++) {
                Room r = layout.get(i).create(this, lane, i % 3, i / 3, seed);
                lane.rooms[i] = r;
                roomById.put(r.id, r);
            }
            lane.rooms[0].state = Room.State.OPEN;
        }
        phase = Phase.BUILDING;
        ctx.setTimer(GAME_SECONDS, GAME_SECONDS, McmGameContext.GAME_STARTING_IN);
        ctx.setSidebarLines(List.of("§7Building the grid..."));
        ctx.broadcast("§6Grid Runners §7- preparing the arena...");
        final int gen = ++buildGen;
        final boolean debug = debugTiming();
        // 1. load (and ticket) every chunk the clear/build touches, asynchronously; 2. clear + build spread
        //    over ticks; 3. only then teleport players and start the countdown.
        preloadChunks(gen, debug, () -> queueBuild(gen, debug));
    }

    private boolean debugTiming() {
        try {
            plugin.reloadConfig();
            return plugin.getConfig().getBoolean("debug-timing", false);
        } catch (Throwable t) {
            return false;
        }
    }

    private static long chunkKey(int cx, int cz) { return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL); }

    private boolean isKnownEmpty(int cx, int cz) { return knownEmptyChunks.contains(chunkKey(cx, cz)); }

    /**
     * Asynchronously loads the footprint chunks of every lane that will be built (generating them if needed) and of
     * every unused lane that is not known to be clean (without generating: a never-generated chunk has nothing to
     * clear). Each loaded chunk gets a plugin ticket so it stays loaded for the build, the game and the post-game
     * clear (removed when that clear finishes). Runs {@code then} once everything has answered (or after 30 s).
     */
    private void preloadChunks(int gen, boolean debug, Runnable then) {
        final World w = world;
        final long t0 = System.nanoTime();
        final int[] pending = {0};
        final boolean[] fired = {false};
        final Runnable fire = () -> {
            if (fired[0]) return;
            fired[0] = true;
            if (preloadTimeout != null) { preloadTimeout.cancel(); preloadTimeout = null; }
            if (gen != buildGen || phase != Phase.BUILDING) return;
            if (debug) plugin.getLogger().info(String.format("[debug-timing] Grid Runners chunk preload: %.0f ms (%d left unanswered)",
                    (System.nanoTime() - t0) / 1e6, pending[0]));
            then.run();
        };
        for (int t = 0; t < MAX_LANES; t++) {
            final boolean used = t < lanes.size();
            if (!used && laneClean[t]) continue;
            for (int[] c : Arena.laneChunks(t)) {
                final int cx = c[0], cz = c[1];
                pending[0]++;
                w.getChunkAtAsync(cx, cz, used).whenComplete((chunk, err) -> {
                    // Paper completes chunk futures on the main thread.
                    if (gen == buildGen && err == null) {
                        if (chunk != null) {
                            w.addPluginChunkTicket(cx, cz, plugin); // already loaded: no sync load here
                            knownEmptyChunks.remove(chunkKey(cx, cz));
                        } else if (!used) {
                            knownEmptyChunks.add(chunkKey(cx, cz));
                        }
                    }
                    if (--pending[0] == 0) fire.run();
                });
            }
        }
        if (pending[0] == 0) fire.run();
        else if (!fired[0]) preloadTimeout = Bukkit.getScheduler().runTaskLater(plugin, fire, 600L);
    }

    /** Clear every lane that is not known clean, then build the used lanes; all spread over ticks. */
    private void queueBuild(int gen, boolean debug) {
        final World w = world;
        builder.cancel();
        for (int t = 0; t < MAX_LANES; t++) {
            if (laneClean[t]) continue;
            final int lt = t;
            builder.addStep(Arena.clearLaneStep(w, t, this::isKnownEmpty, () -> laneClean[lt] = true, () -> {}));
        }
        for (Lane lane : lanes) {
            builder.add(() -> {
                laneClean[lane.index] = false;
                Arena.buildShell(w, lane);
            });
            for (Room r : lane.rooms) builder.add(r::buildContent);
        }
        builder.start(() -> {
            if (gen == buildGen && phase == Phase.BUILDING) beginCountdown();
        }, debug);
    }

    private void cancelArenaClear() {
        if (clearDelayTask != null) { clearDelayTask.cancel(); clearDelayTask = null; }
        clearer.cancel();
    }

    /** Plugin disable: drop pending clears and our chunk tickets (the core also drops them on disable). */
    void shutdown() {
        cancelArenaClear();
        builder.cancel();
        if (preloadTimeout != null) { preloadTimeout.cancel(); preloadTimeout = null; }
        if (world != null) world.removePluginChunkTickets(plugin);
    }

    @Override
    public void stop() {
        buildGen++;
        builder.cancel();
        if (preloadTimeout != null) { preloadTimeout.cancel(); preloadTimeout = null; }
        if (mainTask != null) { mainTask.cancel(); mainTask = null; }
        if (endTask != null) { endTask.cancel(); endTask = null; }
        boolean wasActive = phase != Phase.IDLE;
        if (ctx != null) cleanupPlayers();
        cleanupWorld();
        phase = Phase.IDLE;
        ctx = null;
        if (wasActive) scheduleArenaClear();
    }

    @Override
    public boolean onLateJoin(Player player, McmGameContext context) {
        if (world == null || lanes.isEmpty() || phase == Phase.IDLE) return false;
        Lane own = laneOf.get(player.getUniqueId());
        SpectatorGuard.makeSpectator(player, (own != null ? own : lanes.get(0)).overview(world));
        Msg.send(player, "§7Grid Runners is in progress - you are spectating.");
        return true;
    }

    /** Box around one lane's 3x3 grid (with the start hall in front and room above). */
    private static org.bukkit.util.BoundingBox laneBox(Lane l) {
        return new org.bukkit.util.BoundingBox(l.x0 - 14, Y0 - 8, l.z0 - 12, l.x0 + 60, Y0 + 40, l.z0 + 58);
    }

    /** Finished teams watch their own lane; late joiners without a lane may look at every lane. */
    private SpectatorGuard.Zone spectatorZone(Player p) {
        if (phase == Phase.IDLE || world == null || lanes.isEmpty() || p.getWorld() != world) return null;
        Lane own = laneOf.get(p.getUniqueId());
        if (own != null) return new SpectatorGuard.Zone(world, laneBox(own), own.overview(world));
        org.bukkit.util.BoundingBox all = laneBox(lanes.get(0)).union(laneBox(lanes.get(lanes.size() - 1)));
        return new SpectatorGuard.Zone(world, all, lanes.get(0).overview(world));
    }

    // ------------------------------------------------------------------ setup

    private static DyeColor teamDye(String team) {
        if (team == null) return DyeColor.WHITE;
        return switch (team.toLowerCase(Locale.ROOT)) {
            case "red" -> DyeColor.RED;
            case "orange" -> DyeColor.ORANGE;
            case "yellow" -> DyeColor.YELLOW;
            case "lime" -> DyeColor.LIME;
            case "green" -> DyeColor.GREEN;
            case "cyan" -> DyeColor.CYAN;
            case "aqua" -> DyeColor.LIGHT_BLUE;
            case "blue" -> DyeColor.BLUE;
            case "purple" -> DyeColor.PURPLE;
            case "pink" -> DyeColor.PINK;
            default -> DyeColor.WHITE;
        };
    }

    private static final DyeColor[] SOLO_DYES = {DyeColor.WHITE, DyeColor.LIGHT_GRAY, DyeColor.MAGENTA,
            DyeColor.BROWN, DyeColor.GRAY, DyeColor.BLACK, DyeColor.ORANGE, DyeColor.LIME, DyeColor.CYAN,
            DyeColor.PINK, DyeColor.YELLOW, DyeColor.BLUE};

    private void buildLanes() {
        Map<String, List<Player>> sides = ctx.sides();
        List<String> teamKeys = new ArrayList<>();
        List<String> soloKeys = new ArrayList<>();
        for (String k : sides.keySet()) {
            if (sides.get(k) == null || sides.get(k).isEmpty()) continue;
            if (k.startsWith("TEAM:")) teamKeys.add(k); else soloKeys.add(k);
        }
        Collections.sort(teamKeys);
        int soloIdx = 0;
        for (String k : teamKeys) {
            if (lanes.size() >= MAX_LANES) { soloKeys.add(k); continue; }
            Lane lane = new Lane(lanes.size(), teamDye(k.substring(5)), ctx.sideLabel(k));
            addSide(lane, k, sides.get(k));
            lanes.add(lane);
        }
        for (String k : soloKeys) {
            if (lanes.size() < MAX_LANES) {
                Lane lane = new Lane(lanes.size(), SOLO_DYES[soloIdx++ % SOLO_DYES.length], ctx.sideLabel(k));
                addSide(lane, k, sides.get(k));
                lanes.add(lane);
            } else {
                Lane smallest = lanes.stream().min(Comparator.comparingInt(l -> l.members.size())).orElse(lanes.get(0));
                addSide(smallest, k, sides.get(k));
            }
        }
        if (lanes.isEmpty()) {
            Lane lane = new Lane(0, DyeColor.WHITE, "§fRunners");
            for (Player p : ctx.participants()) { lane.members.add(p.getUniqueId()); laneOf.put(p.getUniqueId(), lane); }
            lanes.add(lane);
        }
    }

    private void addSide(Lane lane, String key, List<Player> players) {
        lane.sideKeys.add(key);
        for (Player p : players) {
            if (laneOf.containsKey(p.getUniqueId())) continue;
            lane.members.add(p.getUniqueId());
            laneOf.put(p.getUniqueId(), lane);
        }
    }

    private ItemStack kitItem(Material m, String name) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.displayName(Msg.c(name));
            meta.setUnbreakable(true);
            it.setItemMeta(meta);
        }
        return it;
    }

    private void preparePlayer(Player p, Lane lane) {
        p.teleport(lane.spawn(world));
        p.setGameMode(GameMode.ADVENTURE);
        p.getInventory().clear();
        for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        p.setHealth(p.getMaxHealth());
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setGlowing(false);
        p.getInventory().setItem(0, kitItem(Material.STONE_SWORD, "§fRunner's Sword"));
        p.getInventory().setItem(1, kitItem(Material.SHEARS, "§fRunner's Shears"));
    }

    private void beginCountdown() {
        if (ctx == null) return;
        phase = Phase.COUNTDOWN;
        countdown = FastTest.secs(5);
        for (Player p : new ArrayList<>(ctx.participants())) {
            Lane lane = laneOf.get(p.getUniqueId());
            if (lane == null) {
                lane = lanes.get(0);
                lane.members.add(p.getUniqueId());
                laneOf.put(p.getUniqueId(), lane);
            }
            preparePlayer(p, lane);
            Msg.send(p, "§6§lGrid Runners §7- clear the 3x3 grid of challenge rooms with your team.");
            Msg.send(p, "§7Each cleared room opens the doors next to it. Clear all 8 to unlock the §6gold §7final room, then sprint to the finish.");
            Msg.send(p, "§7Hints appear after §e60s§7 in a room; a room auto-skips after §e3 min§7 for no points.");
            Msg.title(p, "§6Grid Runners", "§eWork together - clear every room!", 5, 50, 10);
        }
        updateSidebar();
        mainTask = Bukkit.getScheduler().runTaskTimer(plugin, this::step, 5L, 5L);
    }

    // ------------------------------------------------------------------ loop

    private void step() {
        if (ctx == null) return;
        steps++;
        if (ctx.participants().isEmpty()) { endGame("Everyone left"); return; }
        if (phase == Phase.COUNTDOWN) {
            if (steps % 4 == 0) {
                if (countdown > 0) {
                    ctx.setTimer(countdown, FastTest.secs(5), McmGameContext.GAME_STARTING_IN);
                    McmFx.countdownTitle(ctx.participants(), "Starting in", countdown);   // MCC countdown style
                    for (Player p : new ArrayList<>(ctx.participants())) {
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f);
                    }
                    countdown--;
                } else {
                    startRunning();
                }
            }
            return;
        }
        if (phase != Phase.RUNNING) return;
        fast();
        if (phase == Phase.RUNNING && steps % 4 == 0) second();
    }

    private void startRunning() {
        phase = Phase.RUNNING;
        timeLeft = GAME_SECONDS;
        for (Lane lane : lanes) Arena.openStartDoor(world, lane);
        for (Player p : new ArrayList<>(ctx.participants())) {
            p.clearTitle();   // MCC: no GO! title, the cages just open (ANIMATIONS C5)
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
        }
        ctx.setTimer(timeLeft, GAME_SECONDS, McmGameContext.TIME_LEFT);
    }

    private void fast() {
        for (Player p : new ArrayList<>(ctx.participants())) {
            if (phase != Phase.RUNNING) return;
            if (p.getWorld() != world || p.getGameMode() == GameMode.SPECTATOR) continue;
            Lane lane = laneOf.get(p.getUniqueId());
            if (lane == null || lane.finished) continue;
            if (p.getLocation().getY() < Y0 - 6) {
                p.teleport(lane.spawn(world));
                p.setFallDistance(0);
                continue;
            }
            Room r = lane.roomAt(p.getLocation());
            if (r == null) continue;
            if (r.state == Room.State.OPEN) activate(r);
            if (lastRoom.get(p.getUniqueId()) != r) {
                lastRoom.put(p.getUniqueId(), r);
                if (r.state == Room.State.ACTIVE) {
                    Msg.title(p, "§e" + r.title(), "§f" + r.objective(), 3, 40, 10);
                }
            }
            if (r.state == Room.State.ACTIVE) r.onPlayerFast(p);
        }
        for (Lane lane : lanes) {
            if (phase != Phase.RUNNING) return;
            if (lane.finished || online(lane).isEmpty()) continue;
            for (Room r : lane.rooms) if (r.state == Room.State.ACTIVE) r.fastTick();
        }
    }

    private void activate(Room r) {
        r.state = Room.State.ACTIVE;
        r.activeSeconds = 0;
        r.hinted = false;
        r.onActivate();
    }

    private void second() {
        timeLeft--;
        ctx.setTimer(Math.max(0, timeLeft), GAME_SECONDS);
        if (timeLeft == 60 || timeLeft == 30 || timeLeft == 10) {
            ctx.broadcast("§e" + timeLeft + " seconds left in Grid Runners!");
        }
        for (Lane lane : lanes) {
            if (phase != Phase.RUNNING) return;
            List<Player> on = online(lane);
            if (on.isEmpty() || lane.finished) continue;
            for (Room r : lane.rooms) {
                if (r.state != Room.State.ACTIVE) continue;
                r.activeSeconds++;
                r.secondTick();
                if (r.state != Room.State.ACTIVE || r.type == RoomType.FINISH) continue;
                if (r.activeSeconds == HINT_AT) {
                    r.hinted = true;
                    for (Player p : on) {
                        Msg.send(p, "§6[Hint] §e" + r.title() + "§7: §f" + r.hintText());
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, 1.2f);
                    }
                    r.onHint();
                }
                if (r.hinted) r.hintTick();
                if (r.activeSeconds >= SKIP_AT && r.state == Room.State.ACTIVE) roomCompleted(r, true);
            }
            for (Player p : on) actionBar(p, lane);
        }
        if (phase != Phase.RUNNING) return;
        updateSidebar();
        if (allLanesDone()) endGame("All courses complete");
        else if (timeLeft <= 0) endGame("Time's up");
    }

    private void actionBar(Player p, Lane lane) {
        if (p.getGameMode() == GameMode.SPECTATOR) return;
        Room r = lane.roomAt(p.getLocation());
        if (r != null && r.state == Room.State.ACTIVE) {
            String extra = "";
            if (r.type != RoomType.FINISH) {
                if (r.activeSeconds >= SKIP_AT - 60) extra = " §7| §cskip in " + (SKIP_AT - r.activeSeconds) + "s";
                else if (!r.hinted) extra = " §7| hint in " + (HINT_AT - r.activeSeconds) + "s";
            }
            String prog = r.progress();
            Msg.bar(p, "§e" + r.name() + (prog.isEmpty() ? "" : " §7| §f" + prog) + extra);
        } else if (lane.finalOpen) {
            Msg.bar(p, "§6Final room is open - sprint to the gold finish!");
        } else {
            Msg.bar(p, "§7Rooms done: §f" + lane.done() + "/8");
        }
    }

    private boolean allLanesDone() {
        for (Lane lane : lanes) if (!lane.finished && !online(lane).isEmpty()) return false;
        return true;
    }

    private void updateSidebar() {
        if (ctx == null) return;
        // owner 2026-12-04: Grid Runners shows its own "Rooms Completed" standings; no Game Coins block (no stray team row)
        try { ctx.setSidebarCoinBlock(McmGameContext.CoinBlock.HIDDEN); } catch (Throwable ignored) { }
        List<Lane> sorted = new ArrayList<>(lanes);
        sorted.sort((a, b) -> {
            if (a.finished != b.finished) return a.finished ? -1 : 1;
            if (a.finished) return Integer.compare(a.place, b.place);
            return Integer.compare(b.done(), a.done());
        });
        List<String> lines = new ArrayList<>();
        lines.add("§eRooms Completed:");   // MCC wording (grid_runners gr-1 notes)
        int max = sorted.size() > 5 ? 4 : 5;
        for (int i = 0; i < sorted.size() && i < max; i++) {
            Lane l = sorted.get(i);
            String state = l.finished ? "§a✔ " + Msg.ordinal(l.place) : "§f" + l.cleared + (l.skipped > 0 ? "§7+" + l.skipped : "") + "§7/8";
            lines.add(l.label + "§7: " + state);
        }
        if (sorted.size() > max) lines.add("§7...and " + (sorted.size() - max) + " more");
        ctx.setSidebarLines(lines);
    }

    // ------------------------------------------------------------------ progression

    public void roomCompleted(Room room, boolean skipped) {
        if (phase != Phase.RUNNING || ctx == null) return;
        if (room.state != Room.State.ACTIVE && room.state != Room.State.OPEN) return;
        room.state = skipped ? Room.State.SKIPPED : Room.State.DONE;
        room.cleanup();
        Lane lane = room.lane;
        List<Player> on = online(lane);
        if (!skipped) {
            lane.cleared++;
            int place = ++roomClears[room.index];
            int pts = (int) com.mcm.api.McmCoins.linear(roomFirst, roomStep, place, roomMin);   // MCC 175, 158, 141, ...
            double each = ctx.teamShare(pts, on.size());
            for (Player p : on) {
                if (each > 0) ctx.addObjectiveCoins(p.getUniqueId(), each, "ROOM COMPLETED!",
                        "Your team completed " + room.name() + " in " + Msg.ordinal(place) + " place");
                else Msg.title(p, "§aRoom Cleared!", "§7" + Msg.ordinal(place) + " team to clear " + room.name(), 3, 35, 10);
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
            }
        } else {
            lane.skipped++;
            for (Player p : on) {
                Msg.send(p, "§7" + room.title() + " was auto-skipped after 3 minutes §8(no coins)§7. The doors are open.");
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.6f);
            }
        }
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            Room n = lane.room(room.col + d[0], room.row + d[1]);
            if (n == null || n.type == RoomType.FINISH) continue;
            Arena.openDoor(world, lane, room, n);
            if (n.state == Room.State.LOCKED) n.state = Room.State.OPEN;
        }
        if (!lane.finalOpen && lane.allChallengesDone()) {
            lane.finalOpen = true;
            Room fin = lane.rooms[8];
            for (int[] d : dirs) {
                Room n = lane.room(fin.col + d[0], fin.row + d[1]);
                if (n != null) Arena.openDoor(world, lane, fin, n);
            }
            if (fin.state == Room.State.LOCKED) fin.state = Room.State.OPEN;
            for (Player p : on) {
                Msg.title(p, "§6Final Room Unlocked!", "§eSprint to the golden finish pad!", 5, 40, 10);
                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            }
        }
        updateSidebar();
    }

    public void laneFinished(Lane lane) {
        if (phase != Phase.RUNNING || ctx == null || lane.finished) return;
        lane.finished = true;
        lane.place = ++finishedCount;
        lane.finishSeconds = GAME_SECONDS - timeLeft;
        int pts = com.mcm.api.McmCoins.placementOrLast(coursePlacement, lane.place);   // MCC 500, 400, 320, ...
        lane.rooms[8].state = Room.State.DONE;
        List<Player> fin = online(lane);
        double each = ctx.teamShare(pts, fin.size());
        for (Player p : fin) {
            if (each > 0) ctx.addObjectiveCoins(p.getUniqueId(), each, null, "Your team finished in " + Msg.ordinal(lane.place) + " place");
            Msg.title(p, "§a§lCOURSE COMPLETED!", "§e" + Msg.ordinal(lane.place) + " place", 5, 60, 15);
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            SpectatorGuard.makeSpectator(p, lane.overview(world));
        }
        ctx.broadcast(lane.label + " §afinished Grid Runners in §e" + Msg.time(lane.finishSeconds)
                + " §7(" + Msg.ordinal(lane.place) + ", " + lane.cleared + "/8 rooms cleared)");
        updateSidebar();
    }

    private void endGame(String reason) {
        if (phase == Phase.ENDING || phase == Phase.IDLE || ctx == null) return;
        phase = Phase.ENDING;
        if (mainTask != null) { mainTask.cancel(); mainTask = null; }
        builder.cancel();
        for (Lane lane : lanes) for (Room r : lane.rooms) r.cleanup();
        List<Lane> sorted = new ArrayList<>(lanes);
        sorted.sort((a, b) -> {
            if (a.finished != b.finished) return a.finished ? -1 : 1;
            if (a.finished) return Integer.compare(a.place, b.place);
            return Integer.compare(b.cleared, a.cleared);
        });
        ctx.broadcast("§6§lGrid Runners §7- " + reason);
        for (Lane l : sorted) {
            ctx.broadcast(" " + l.label + "§7: " + (l.finished ? "§afinished " + Msg.ordinal(l.place) + " §7in " + Msg.time(l.finishSeconds)
                    : "§fdid not finish") + " §7- " + l.cleared + " rooms cleared");
        }
        for (Player p : new ArrayList<>(ctx.participants())) Msg.title(p, "§6Grid Runners over", "§7" + reason, 5, 50, 10);
        endReason = reason;
        endTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            endTask = null;
            finishNow(reason);
        }, FastTest.ticks(60L));
    }

    private void finishNow(String reason) {
        McmGameContext c = ctx;
        if (c == null || phase != Phase.ENDING) return;
        cleanupPlayers();
        cleanupWorld();
        phase = Phase.IDLE;
        ctx = null;
        c.finish(reason);
        scheduleArenaClear();
    }

    // ------------------------------------------------------------------ admin testing hooks
    // (/mcm skipwait | skip; no @Override so the jar still loads on an older core)

    private String endReason = "Grid Runners over";

    /** Ends the start countdown (doors open now) or the results wait. */
    public boolean skipWait() {
        if (ctx == null) return false;
        if (phase == Phase.COUNTDOWN) {
            startRunning();
            return true;
        }
        if (phase == Phase.ENDING && endTask != null) {
            endTask.cancel();
            endTask = null;
            finishNow(endReason);
            return true;
        }
        return false;
    }

    /**
     * Grid Runners is one round; "skip" skips every challenge room that is active right now, exactly like the
     * 3-minute auto-skip (no points, doors open).
     */
    public boolean skipRound() {
        if (ctx == null || phase != Phase.RUNNING) return false;
        List<Room> active = new ArrayList<>();
        for (Lane lane : lanes) {
            if (lane.finished) continue;
            for (Room r : lane.rooms) if (r.state == Room.State.ACTIVE && r.type != RoomType.FINISH) active.add(r);
        }
        if (active.isEmpty()) return false;
        ctx.broadcast("§7An admin skipped the active room(s) (no points).");
        for (Room r : active) roomCompleted(r, true);
        return true;
    }

    // ------------------------------------------------------------------ cleanup

    private void cleanupPlayers() {
        if (ctx == null) return;
        for (Player p : new ArrayList<>(ctx.participants())) {
            if (p.getWorld() != world) continue;
            p.getInventory().clear();
            for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
            p.setGlowing(false);
            p.setGameMode(GameMode.SURVIVAL);
        }
    }

    private void cleanupWorld() {
        for (Lane lane : lanes) for (Room r : lane.rooms) if (r != null) r.cleanup();
        // Chunk tickets stay until the post-game clear has finished (clearing unticketed chunks would load them
        // synchronously); scheduleArenaClear removes them.
        if (world != null) removeWorldEntities();
    }

    private void removeWorldEntities() {
        if (world == null) return;
        for (Entity e : new ArrayList<>(world.getEntities())) if (!(e instanceof Player)) e.remove();
    }

    private void scheduleArenaClear() {
        if (world == null) return;
        final World w = world;
        if (!plugin.isEnabled()) { w.removePluginChunkTickets(plugin); return; }
        cancelArenaClear();
        // Only lanes that were built (or are not known clean) are cleared; ~8 ms of work per tick.
        clearDelayTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            clearDelayTask = null;
            if (phase != Phase.IDLE) return;
            for (int t = 0; t < MAX_LANES; t++) {
                if (laneClean[t]) continue;
                final int lt = t;
                clearer.addStep(Arena.clearLaneStep(w, t, this::isKnownEmpty, () -> laneClean[lt] = true, () -> {}));
            }
            clearer.add(() -> w.removePluginChunkTickets(plugin));
            clearer.start(null, debugTiming());
        }, 20L);
    }

    // ------------------------------------------------------------------ queries used by rooms / listener

    public World world() { return world; }

    public boolean isLive() { return phase != Phase.IDLE && ctx != null; }

    public boolean isRunning() { return phase == Phase.RUNNING; }

    public List<Player> online(Lane lane) {
        List<Player> out = new ArrayList<>();
        if (ctx == null) return out;
        for (Player p : ctx.participants()) if (laneOf.get(p.getUniqueId()) == lane) out.add(p);
        return out;
    }

    public Lane laneOf(UUID u) { return laneOf.get(u); }

    public Room roomAt(org.bukkit.Location l) {
        if (l == null || l.getWorld() != world) return null;
        int idx = Math.floorDiv(l.getBlockX() + 15, LANE_SPACING);
        if (idx < 0 || idx >= lanes.size()) return null;
        return lanes.get(idx).roomAt(l);
    }

    public void tag(Entity e, String roomId) {
        e.getPersistentDataContainer().set(roomKey, PersistentDataType.STRING, roomId);
    }

    public void protect(Entity e) {
        e.getPersistentDataContainer().set(protKey, PersistentDataType.BYTE, (byte) 1);
    }

    public Room roomOf(Entity e) {
        if (e == null) return null;
        String id = e.getPersistentDataContainer().get(roomKey, PersistentDataType.STRING);
        return id == null ? null : roomById.get(id);
    }

    public boolean isProtected(Entity e) {
        return e != null && e.getPersistentDataContainer().has(protKey, PersistentDataType.BYTE);
    }

    public ItemStack crystal(int amount) {
        ItemStack it = new ItemStack(Material.AMETHYST_SHARD, amount);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.displayName(Msg.c("§dPower Crystal"));
            meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, "crystal");
            it.setItemMeta(meta);
        }
        return it;
    }

    public boolean isCrystal(ItemStack it) {
        if (it == null || it.getType() != Material.AMETHYST_SHARD || !it.hasItemMeta()) return false;
        return "crystal".equals(it.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING));
    }

    public void rescue(Player p) {
        p.setHealth(p.getMaxHealth());
        p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 4, false, false, true));
        p.playSound(p.getLocation(), Sound.ITEM_TOTEM_USE, 0.5f, 1.5f);
        Msg.title(p, "§cKnocked down!", "§7You got back up - keep going", 0, 25, 8);
    }

    public GridRunnersPlugin plugin() { return plugin; }
}
