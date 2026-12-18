package com.mcm.games.decisiondome;

import com.mcm.api.McmFx;
import com.mcm.api.McmApi;
import com.mcm.api.McmVoteRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.block.BlockFace;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;

import static com.mcm.games.decisiondome.DomeArena.c;

/**
 * One complete vote: teams, pods, eggs, chickens, power-ups, the phase clock and the exactly-once
 * callback. All methods run on the server main thread.
 */
final class DomeSession {
    private final DecisionDomePlugin plugin;
    private final DomeController controller;
    private final McmVoteRequest request;
    private final DomeVenue venue;
    private final DomeSettings settings;
    private final boolean testMode;
    private final Consumer<String> callback;
    private final String sessionId;
    private final long seed;

    private final AtomicBoolean delivered = new AtomicBoolean(false);
    private final PlayerStateService players = new PlayerStateService();
    private final List<TeamPod> pods = new ArrayList<>();
    private final Map<UUID, TeamPod> podOf = new LinkedHashMap<>();
    private final LinkedHashSet<UUID> baseEggGranted = new LinkedHashSet<>();
    private final LinkedHashSet<UUID> thrownEggs = new LinkedHashSet<>();

    private VoteEngine engine;
    private Dial dial;
    private BossBar bar;
    private EggService eggs;
    private ChickenService chickens;
    private PowerUpService powerUps;
    private DomeLog log;
    private Phase lastPhase = Phase.IDLE;
    private int lastHudSecond = Integer.MIN_VALUE;
    private int pendingNameAt = -1;
    private boolean running;
    private boolean cleaned;
    private String winner;
    private long startedMillis;
    private int fireworkAt = -1;
    // owner 2026-12-15: roll call, coin multiplier and roster sync (REPORT 7.3 step 3; late joiners / team moves)
    private RollCall rollCall = new RollCall(List.of(), 0, 1);
    private int rollCallFlips;
    private double coinMultiplier = 1.0;
    private boolean multiplierShown;
    private boolean teamed;
    private final Map<UUID, String> rosterBaseline = new java.util.HashMap<>();
    // owner 2026-12-16: collapsed pods (restored at cleanup) and when each dunk happened (to keep the team in its pool)
    private PodDunks podDunks;
    private final Map<Integer, Integer> dunkedAt = new java.util.HashMap<>();
    // owner 2026-12-18: everyone floats up into the top of the dome before the game (DomeLift)
    private DomeLift lift;

    DomeSession(DecisionDomePlugin plugin, DomeController controller, McmVoteRequest request,
                DomeVenue venue, DomeSettings settings, boolean testMode, Consumer<String> callback,
                long seed) {
        this.plugin = plugin;
        this.controller = controller;
        this.request = request == null ? McmVoteRequest.simple(List.of()) : request;
        this.venue = venue;
        this.settings = settings;
        this.testMode = testMode;
        this.callback = callback;
        this.seed = seed;
        this.sessionId = Long.toHexString((seed ^ System.nanoTime()) & 0xFFFFFFFFFFFFL);
    }

    String sessionId() { return sessionId; }
    boolean testMode() { return testMode; }
    boolean running() { return running; }
    VoteEngine engine() { return engine; }
    DomeVenue venue() { return venue; }
    List<TeamPod> pods() { return pods; }
    String winner() { return winner; }

    // ---------------------------------------------------------------------------------------------
    // Start
    // ---------------------------------------------------------------------------------------------

    void start() {
        startedMillis = System.currentTimeMillis();
        log = new DomeLog(plugin, sessionId);
        int capacity = request.dialCapacity() == 6 ? 6 : settings.dialCapacity;
        if (capacity < 6 || capacity > 8) capacity = settings.dialCapacity;
        List<String> ids = VoteEngine.normaliseIds(request.gameIds());
        if (ids.size() > settings.maxGames) ids = new ArrayList<>(ids.subList(0, settings.maxGames));
        int blankSlots = blankSlots(capacity, request.eventIndex(), ids.size(), settings.refillVote);
        venue.configure(capacity);
        List<String> board = testMode ? null : controller.rememberedBoard(request.eventIndex(), capacity);
        List<String> added = new ArrayList<>();
        if (board != null) {
            // same board as the last vote: the game just played leaves a blank wedge where it was
            dial = Dial.fromLayout(board, ids, capacity, request.eventIndex() >= settings.refillVote,
                    venue.geometry(), added);
        } else {
            // No board from an earlier vote (Game 1 was not a dome vote, or the server restarted): there is no
            // "where the played game was", so every wedge gets a game (owner: "one of the wedges doesn't have a
            // game in it"). A blank only appears when there are not enough games left.
            dial = new Dial(ids, capacity, testMode ? blankSlots : Math.max(0, capacity - Math.min(capacity, ids.size())), venue.geometry());
        }

        boolean powerUpsAllowed = testMode
                ? settings.powerUps && !request.audienceVote()
                : settings.powerUpsFor(request.eventIndex(), request.audienceVote());
        engine = new VoteEngine(dial, request.teams(), seed, powerUpsAllowed,
                request.audienceVote(), request.eventIndex(), FastTest.on());
        engine.refillAfterRemoval(false);
        for (Map.Entry<Phase, Integer> e : settings.phaseTicks().entrySet()) {
            engine.overrideDuration(e.getKey(), e.getValue());
        }
        // owner 2026-12-15: games already on the previous vote's dial keep their revealed cube; every other live game
        // is called one by one in OPENING (all of them on the first vote, the topped-up game later on). OPENING grows
        // only by what the roll call and the coin multiplier title need (8 games: about +8 s, 1 game: about +1.5 s).
        java.util.Set<Integer> shown = new java.util.HashSet<>();
        List<Integer> toCall = new ArrayList<>();
        for (Wedge w : dial.wedges()) {
            if (!w.live()) continue;
            String before = board == null || w.slot() >= board.size() ? null : board.get(w.slot());
            if (before != null && before.equalsIgnoreCase(w.gameId())) shown.add(w.slot());
            else toCall.add(w.slot());
        }
        int interval = RollCall.interval(toCall.size(), DomeSettings.ticks(settings.rollcallSecondsPerGame),
                DomeSettings.ticks(settings.rollcallMaxSeconds), 20);
        int lead = DomeSettings.ticks(settings.rollcallLeadSeconds);
        rollCall = new RollCall(toCall, lead, interval);
        engine.overrideDuration(Phase.OPENING, RollCall.openingTicks(DomeSettings.ticks(settings.openingSeconds),
                toCall.size(), interval, lead, DomeSettings.ticks(settings.multiplierTitleSeconds)));
        engine.start();

        if (!venue.prepare(dial, shown)) {
            throw new IllegalStateException("Dome venue could not be prepared");
        }
        venue.setDividers(0.0);
        // owner 2026-12-15: the next slot's coin multiplier on both Coin Modifier boards from the start
        java.util.LinkedHashSet<String> candidates = new java.util.LinkedHashSet<>(dial.onDialGames());
        candidates.addAll(ids);
        coinMultiplier = testMode ? 1.0 : CoreBridge.nextCoinMultiplier(candidates, request.eventIndex());
        venue.setCoinMultiplier(coinMultiplier);

        eggs = new EggService(plugin, sessionId);
        chickens = new ChickenService(plugin, sessionId);
        DomeRng powerRng = new DomeRng(DomeRng.mix(seed, 0x5057, 9));
        powerUps = new PowerUpService(plugin, sessionId, settings, eggs, engine, venue, powerRng,
                new PowerUpService.Hooks() {
                    @Override public boolean throwExtraEgg(Player player, Egg.Kind kind) {
                        return throwEgg(player, kind, true);
                    }
                    @Override public void grantEggItem(Player player, Egg.Kind kind) { giveEgg(player, kind, false); }
                    @Override public void announce(String message) { rawSay(message); }
                    @Override public void tell(Player player, String message) { if (player != null) player.sendMessage(c(message)); }
                    @Override public void dunked(TeamPod pod, TeamPod by, Player byPlayer) { dunkShow(pod, by, byPlayer); }
                }, podOf);
        PodDunks.restorePending(plugin);
        podDunks = new PodDunks(plugin, DomeArena.TAG + ":" + sessionId + ":fx");

        buildPods();
        teleportAndPrepare();

        bar = Bukkit.createBossBar("§e§lGET READY TO VOTE...", BarColor.YELLOW, BarStyle.SOLID);
        for (Player p : Bukkit.getOnlinePlayers()) bar.addPlayer(p);

        running = true;
        lastPhase = engine.phase();
        updateHud(true);
        domeSay("The dome is open. Throw your egg at the game you want.");
        if (engine.confirmation()) {
            String only = engine.bestKnownResult();
            domeSay("Confirmation Dome: §e" + McmApi.displayName(only) + " §fis the only game left. No vote.");
        } else {
            domeSay("§e30 seconds §fto vote. One egg each; the chicken's wedge at tally is the vote.");
            if (!added.isEmpty()) announceNewGames(added);
            for (TeamPod pod : pods) {
                if (pod.members().isEmpty()) continue;
                for (UUID uuid : pod.members()) {
                    Player p = Bukkit.getPlayer(uuid);
                    if (p != null && p.isOnline()) {
                        giveEgg(p, Egg.Kind.CHICKEN, true);
                        baseEggGranted.add(uuid);
                    }
                }
            }
            if (powerUpsAllowed) powerUps.grant(pods);
        }
        log.event("start", "seed=" + seed + " ids=" + ids + " capacity=" + capacity
                + " venue=" + venue.id() + " v" + venue.apiVersion() + " confirmation=" + engine.confirmation());
    }

    /**
     * How many wedges are blank before this vote. Before the refill vote the chosen slots stay blank;
     * from the refill vote on, the dial is topped up from the remaining pool as slots free up.
     */
    static int blankSlots(int capacity, int eventIndex, int remaining, int refillVote) {
        int all = Math.max(0, capacity - Math.min(capacity, remaining));
        if (eventIndex <= 1) return all;
        if (eventIndex < refillVote) return Math.min(capacity, eventIndex - 1);
        return all;
    }

    private void announceNewGames(List<String> ids) {
        StringBuilder names = new StringBuilder();
        for (String id : ids) {
            if (id == null) continue;
            if (names.length() > 0) names.append("§7, §f");
            names.append(McmApi.displayName(id));
        }
        if (names.length() > 0) domeSay("§6New Game Added! §f" + names + " §7topped up the dial.");
    }

    private void buildPods() {
        Map<String, List<UUID>> groups = new LinkedHashMap<>();
        // The core's request lists every player of a team (staff and unteamed players are left out when teams exist):
        // whoever is not in it is a spectator and gets no pod, so no "Solos"/"Mixed" pod appears next to eight teams.
        boolean teamed = false;
        for (String t : request.teams().values()) if (t != null && !t.isBlank()) { teamed = true; break; }
        this.teamed = teamed;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.isDead() || p.getGameMode() == org.bukkit.GameMode.SPECTATOR) continue;
            String team = request.teams().get(p.getUniqueId());
            if (team == null || team.isBlank()) {
                if (teamed) continue;
                team = "Solos";
            }
            groups.computeIfAbsent(team, k -> new ArrayList<>()).add(p.getUniqueId());
        }
        List<String> keys = new ArrayList<>(groups.keySet());
        keys.sort((a, b) -> a.equals("Solos") ? 1 : b.equals("Solos") ? -1 : a.compareToIgnoreCase(b));
        int max = Math.max(1, Math.min(10, settings.podCount));
        // only the colour cages up to the last team in play are used: red..blue = 8 pods for an 8-team event
        int top = -1;
        boolean allNamed = !keys.isEmpty();
        for (String k : keys) {
            int s = teamSlot(k);
            if (s < 0) allNamed = false; else top = Math.max(top, s);
        }
        if (allNamed && top >= 0) max = Math.min(max, top + 1);
        if (keys.size() > max) {
            List<String> merged = new ArrayList<>(keys.subList(0, max - 1));
            List<UUID> rest = new ArrayList<>();
            for (String k : keys.subList(max - 1, keys.size())) rest.addAll(groups.get(k));
            groups.put("Mixed", rest);
            keys = merged;
            keys.add("Mixed");
        }
        // Each named team gets the cage of its own colour (the venue's pods are built in team order
        // red .. pink); any other group takes the next free cage.
        String[] slotKey = new String[max];
        List<String> unplaced = new ArrayList<>();
        for (String key : keys) {
            int slot = teamSlot(key);
            if (slot >= 0 && slot < max && slotKey[slot] == null) slotKey[slot] = key;
            else unplaced.add(key);
        }
        for (String key : unplaced) {
            for (int i = 0; i < max; i++) if (slotKey[i] == null) { slotKey[i] = key; break; }
        }
        // Keep ten visual pods even with fewer teams, so the dial ring matches the venue.
        plugin.getLogger().info("Dome pods: " + max + " (" + keys.size() + " groups " + keys + ")");
        for (int i = 0; i < max; i++) {
            String key = slotKey[i] == null ? "Empty" : slotKey[i];
            TeamPod pod = new TeamPod(i, key, i);
            if (slotKey[i] != null) {
                for (UUID uuid : groups.getOrDefault(key, List.of())) {
                    pod.addMember(uuid);
                    podOf.put(uuid, pod);
                }
            }
            pods.add(pod);
        }
        for (TeamPod pod : pods) {
            venue.setPodColor(pod.index(), pod.colorIndex());
            venue.setPodGate(pod.index(), true);
            venue.setPodState(pod.index(), "normal");
        }
    }

    /** Venue pod index of a core team name (Red .. Pink, matching the hub's cage colours), or -1. */
    static int teamSlot(String team) {
        if (team == null) return -1;
        return switch (team.trim().toLowerCase(Locale.ROOT)) {
            case "red" -> 0; case "orange" -> 1; case "yellow" -> 2; case "lime" -> 3; case "green" -> 4;
            case "cyan" -> 5; case "aqua", "light_blue", "light blue" -> 6; case "blue" -> 7;
            case "purple" -> 8; case "pink" -> 9;
            default -> -1;
        };
    }

    private void teleportAndPrepare() {
        for (TeamPod pod : pods) {
            Location spawn = venue.podSpawn(pod.index());
            for (UUID uuid : pod.members()) {
                Player p = Bukkit.getPlayer(uuid);
                if (p == null || !p.isOnline()) continue;
                players.capture(p);
                players.prepare(p, spawn);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Tick
    // ---------------------------------------------------------------------------------------------

    void tickSafe() {
        if (!running) return;
        try {
            tick();
        } catch (Throwable t) {
            plugin.getLogger().log(Level.SEVERE, "Decision Dome tick failed", t);
            try {
                String best = engine == null ? null : engine.bestKnownResult();
                finishOnce(best);
            } catch (Throwable ignored) {
                abort();
            }
        }
    }

    private void tick() {
        if (!running || engine == null) return;
        Phase before = engine.phase();
        engine.tick();
        chickenSync();
        if (engine.totalTick() % 4 == 0) powerUps.tick();
        venue.tick(engine.totalTick());
        Phase after = engine.phase();
        if (after != before) {
            lastPhase = after;
            log.phase(after, engine.totalTick());
            onPhaseEnter(before, after);
        }
        updateHud(false);
        if (lift != null) lift.tick();
        if (engine.totalTick() % 10 == 3) keepDunkedInPools();
        rollCallTick();
        if (!testMode && engine.totalTick() % 20 == 7) syncRoster();
        fireworkTick();
        if (pendingNameAt > 0 && engine.totalTick() >= pendingNameAt) {
            pendingNameAt = -1;
            announceWinnerName();
        }
        if (engine.finished()) {
            finishOnce(engine.winnerGame());
        }
    }

    private int tintTick;
    private void chickenSync() {
        chickens.sync(engine, venue);
        if (++tintTick % 20 == 0) chickens.refreshTints(); // owner 2026-12-15: late joiners / swapped boards see the team glow too
    }

    private void onPhaseEnter(Phase from, Phase to) {
        switch (to) {
            case VOTING -> {
                // owner 2026-12-15: OPENING ended before the roll call did (fast-test, skip): show every game now
                for (int slot : rollCall.rest()) callGame(slot, false);
                if (!multiplierShown) showMultiplierTitle();
                domeSay("§aVoting is open. §fThrow your egg into a wedge!");
                for (TeamPod pod : pods) if (!pod.dunked()) venue.setPodGate(pod.index(), true);   // a collapsed pod is left alone
            }
            case SETTLE -> {
                for (TeamPod pod : pods) if (!pod.dunked()) venue.setPodGate(pod.index(), false);
                domeSay("Voting has closed. §7Chickens still count during the settle.");
            }
            case DIVIDERS -> {
                // the glass fence rises in two steps (lower pane, then upper pane), as in the broadcast
                venue.setDividers(0.5);
                playAll(Sound.BLOCK_GLASS_PLACE, 1f, 0.7f);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (running && !cleaned) {
                        venue.setDividers(1.0);
                        playAll(Sound.BLOCK_GLASS_PLACE, 1f, 0.9f);
                    }
                }, 8L);
                log.event("dividers", "raised");
            }
            case TALLY -> {
                domeSay("§6Counting chickens...");
                log.tally(engine.tally());
            }
            case REVEAL -> beginReveal();
            case REMOVE -> removeWinnerVisual();
            case REFILL -> announceRefill();
            case TELEPORT -> {
                domeSay("§eTeleporting soon...");
                startLift();
            }
            default -> { }
        }
    }

    /**
     * owner 2026-12-18: when the game is chosen, every voter floats out of their pod and up into the top of the dome
     * (hub dome only: its centre is open above the cross), then the core teleports them to the game as before.
     */
    private void startLift() {
        if (lift != null || venue == null || !"hub".equals(venue.id())) return;
        Location centre = venue.center();
        if (centre == null || centre.getWorld() == null) return;
        List<Player> riders = new ArrayList<>();
        for (TeamPod pod : pods) {
            for (UUID uuid : pod.members()) {
                Player p = Bukkit.getPlayer(uuid);
                if (p == null || !p.isOnline() || !isVenueWorld(p.getWorld())) continue;
                if (p.getGameMode() == org.bukkit.GameMode.SPECTATOR || p.getGameMode() == org.bukkit.GameMode.CREATIVE) continue;
                riders.add(p);
            }
        }
        if (riders.isEmpty()) return;
        int ticks = Math.max(40, Math.min(110, engine.durationOf(Phase.TELEPORT) - 30));
        lift = new DomeLift(DomeArena.TAG + ":" + sessionId + ":lift", centre.getWorld(), centre.getX(), centre.getZ(), centre.getY());
        try {
            lift.start(riders, ticks);
            playAll(Sound.ENTITY_ILLUSIONER_CAST_SPELL, 0.8f, 1.2f);
            log.event("lift", riders.size() + " players over " + ticks + " ticks");
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Dome: lift failed", t);
        }
    }

    /** True while this player's lift seat must not be left (the dismount is cancelled). */
    boolean liftHolds(Entity passenger) { return lift != null && lift.holds(passenger); }

    private void beginReveal() {
        VoteTally tally = engine.tally();
        if (tally == null) tally = engine.forceTally();
        winner = tally == null ? null : tally.winnerGameId();
        int slot = tally == null ? -1 : tally.winnerSlot();
        if (winner == null || slot < 0) {
            domeSay("§cNo game could be chosen.");
            return;
        }
        venue.reveal(slot, winner, tally);
        showCounts(tally);
        String name = McmApi.displayName(winner);
        if (engine.confirmation()) {
            domeSay("§6Confirmation Dome: §e" + name + " §fis the only game left.");
        } else {
            domeSay("§6The chosen game is...");
            if (tally.tie()) domeSay("§eVote tied! §fPicking a game from the ones voted for.");
        }
        pendingNameAt = engine.totalTick() + 10;
        // owner 2026-12-15: MCC reveal (frames 06/29): big white game name, yellow "Teleporting soon...", no fireworks
        // owner 2026-12-18: pack players get the game's logo card popping in over the name (DomeReveal)
        List<Player> viewers = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (isVenueWorld(p.getWorld())) viewers.add(p);
        DomeReveal.play(plugin, viewers, winner);
        log.winner(winner, tally);
    }

    private void announceWinnerName() {
        if (winner == null) return;
        if (engine.confirmation()) return;
        domeSay("§6§l" + McmApi.displayName(winner) + "!");
        // owner 2026-12-15: the winning count in chat, same signed number and breakdown as the dial label
        VoteTally t = engine.tally();
        VoteTally.Line line = t == null ? null : t.line(t.winnerSlot());
        if (line != null && !t.emptyVotes()) {
            String detail = line.breakdown();
            domeSay("§e" + line.score() + (line.score() == 1 ? " vote" : " votes")
                    + (detail.isEmpty() ? "" : " §7(" + detail + ")"));
        }
        playAll(Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
    }

    private void removeWinnerVisual() {
        VoteTally tally = engine.tally();
        if (tally == null || tally.winnerSlot() < 0) return;
        int slot = tally.winnerSlot();
        venue.setWedge(slot, Wedge.State.REMOVED, null, slot);
        venue.updateLabel(slot, null, 0, false);
        // owner 2026-12-15: the game just played turns back to "?" (MCC: its cube goes back to a question mark)
        venue.flipCube(slot, null, false, true);
        domeSay("§7" + McmApi.displayName(tally.winnerGameId()) + " has been removed from the dial.");
    }

    private void announceRefill() {
        List<String> added = engine.lastRefilled();
        if (added == null || added.isEmpty()) return;
        StringBuilder names = new StringBuilder();
        for (String id : added) {
            if (names.length() > 0) names.append("§7, §f");
            names.append(McmApi.displayName(id));
        }
        domeSay("§6New Game Added! §f" + names + " §7added to the dome.");
        for (Wedge w : dial.wedges()) {
            if (w.live() && added.contains(w.gameId())) venue.flipCube(w.slot(), w.gameId(), true, true);
            if (w.live()) {
                venue.setWedge(w.slot(), Wedge.State.ACTIVE, w.gameId(), w.colorIndex());
                venue.updateLabel(w.slot(), w.gameId(), 0, false);
            }
        }
    }

    private void showCounts(VoteTally tally) {
        for (VoteTally.Line line : tally.lines()) {
            if (line.gameId() == null) {
                venue.updateLabel(line.slot(), null, 0, false);
            } else {
                // owner 2026-12-15: the label shows the signed total the winner was picked on plus its breakdown
                venue.updateLabel(line.slot(), line.gameId(), line.score(), true, line.breakdown());
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // HUD
    // ---------------------------------------------------------------------------------------------

    private void updateHud(boolean force) {
        if (bar == null || engine == null) return;
        Phase p = engine.phase();
        String label = engine.confirmation() && p == Phase.OPENING ? "GAME CHOSEN IN" : p.hudLabel();
        int seconds = groupSecondsRemaining();
        int total = groupSecondsTotal();
        double progress = total <= 0 ? 0 : Math.max(0.0, Math.min(1.0, seconds / (double) total));
        bar.setProgress(progress);
        if (label != null) {
            bar.setTitle("§f" + label + ": §e" + mmss(seconds));   // MCC [HoFdd]: white label, yellow time
            bar.setColor(seconds <= 5 && p == Phase.VOTING ? BarColor.RED : BarColor.YELLOW);
        }
        if (force || seconds != lastHudSecond) {
            lastHudSecond = seconds;
            venue.showCountdown(seconds);
        }
    }

    private int groupSecondsRemaining() {
        Phase p = engine.phase();
        int ticks = engine.remainingTicks();
        if (p == Phase.SETTLE) ticks += engine.durationOf(Phase.DIVIDERS) + engine.durationOf(Phase.TALLY);
        else if (p == Phase.DIVIDERS) ticks += engine.durationOf(Phase.TALLY);
        else if (p == Phase.REVEAL) ticks += engine.durationOf(Phase.REMOVE) + engine.durationOf(Phase.REFILL) + engine.durationOf(Phase.TELEPORT);
        else if (p == Phase.REMOVE) ticks += engine.durationOf(Phase.REFILL) + engine.durationOf(Phase.TELEPORT);
        else if (p == Phase.REFILL) ticks += engine.durationOf(Phase.TELEPORT);
        return Math.max(0, (ticks + 19) / 20);
    }

    private int groupSecondsTotal() {
        Phase p = engine.phase();
        if (p == null) return 0;
        return switch (p) {
            case OPENING -> seconds(engine.durationOf(Phase.OPENING));
            case VOTING -> seconds(engine.durationOf(Phase.VOTING));
            case SETTLE -> seconds(engine.durationOf(Phase.SETTLE) + engine.durationOf(Phase.DIVIDERS) + engine.durationOf(Phase.TALLY));
            case DIVIDERS -> seconds(engine.durationOf(Phase.DIVIDERS) + engine.durationOf(Phase.TALLY));
            case TALLY -> seconds(engine.durationOf(Phase.TALLY));
            case REVEAL -> seconds(engine.durationOf(Phase.REVEAL) + engine.durationOf(Phase.REMOVE) + engine.durationOf(Phase.REFILL) + engine.durationOf(Phase.TELEPORT));
            case REMOVE -> seconds(engine.durationOf(Phase.REMOVE) + engine.durationOf(Phase.REFILL) + engine.durationOf(Phase.TELEPORT));
            case REFILL -> seconds(engine.durationOf(Phase.REFILL) + engine.durationOf(Phase.TELEPORT));
            case TELEPORT -> seconds(engine.durationOf(Phase.TELEPORT));
            default -> 0;
        };
    }

    private static int seconds(int ticks) { return Math.max(0, (ticks + 19) / 20); }

    static String mmss(int seconds) {
        int s = Math.max(0, seconds);
        return String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60);
    }

    // ---------------------------------------------------------------------------------------------
    // Eggs and interactions
    // ---------------------------------------------------------------------------------------------

    boolean tryThrowEgg(Player player, ItemStack item) {
        if (settings.debug) {
            plugin.getLogger().info("[dome-debug] tryThrow " + player.getName()
                    + " running=" + running + " phase=" + (engine == null ? "null" : engine.phase())
                    + " isEgg=" + (eggs != null && eggs.isEgg(item))
                    + " pod=" + podOf.containsKey(player.getUniqueId()));
        }
        if (!running || engine == null || !eggs.isEgg(item)) return false;
        if (engine.phase() != Phase.VOTING) {
            tell(player, "§7Voting is closed.");
            return true;
        }
        TeamPod pod = podOf.get(player.getUniqueId());
        if (pod == null) {
            tell(player, "§cYou are not in a team pod.");
            return true;
        }
        if (pod.dunked()) {
            tell(player, "§cYour pod has been dunked.");
            return true;
        }
        if (pod.frozen(engine.totalTick())) {
            tell(player, "§bYour pod is frozen.");
            return true;
        }
        // owner 2026-12-16: Curse of Entrapment: a caged team can't throw until the cage lifts
        if (pod.caged(engine.totalTick())) {
            tell(player, "§7Your pod is caged.");
            return true;
        }
        boolean inPod = inPod(player, pod);
        if (settings.debug) plugin.getLogger().info("[dome-debug] podCheck " + player.getName()
                + " pod=" + pod.index() + " inPod=" + inPod + " pos=" + player.getLocation().toVector()
                + " spawn=" + (venue.podSpawn(pod.index()) == null ? "null" : venue.podSpawn(pod.index()).toVector()));
        if (!inPod) {
            tell(player, "§7Return to your pod to throw.");
            return true;
        }
        Egg.Kind kind = eggs.kindOf(item);
        consumeOne(player, item);
        if (!throwEgg(player, kind, false)) {
            giveEgg(player, kind, false);
        }
        return true;
    }

    private boolean throwEgg(Player player, Egg.Kind kind, boolean extra) {
        if (!running || engine == null || engine.phase() != Phase.VOTING) return false;
        TeamPod pod = podOf.get(player.getUniqueId());
        String team = pod == null ? request.teams().getOrDefault(player.getUniqueId(), "") : pod.teamKey();
        Location c = venue.center();
        double lx = player.getLocation().getX() - (c == null ? 0 : c.getX());
        double lz = player.getLocation().getZ() - (c == null ? 0 : c.getZ());
        Egg logical = engine.throwEgg(player.getUniqueId(), team, kind, lx, lz);
        if (logical == null) return false;
        org.bukkit.entity.Egg projectile = eggs.launch(player, logical);
        if (projectile == null) {
            engine.cancelEgg(logical.id());
            return false;
        }
        thrownEggs.add(player.getUniqueId());
        log.throwEgg(logical);
        return true;
    }

    boolean usePowerUp(Player player, ItemStack item) {
        if (!running) return false;
        return powerUps.use(player, item);
    }

    /** Handle the impact of one of this session's egg projectiles. */
    boolean handleEggHit(Projectile projectile, ProjectileHitEvent event) {
        if (!running || engine == null || !eggs.owns(projectile)) return false;
        Egg logical = eggs.logical(projectile);
        Location hit = projectile.getLocation().clone();
        if (event != null) {
            BlockFace face = event.getHitBlockFace();
            if (face != null) hit.add(new Vector(face.getModX() * 0.12, face.getModY() * 0.12, face.getModZ() * 0.12));
        }
        eggs.remove(projectile);
        projectile.remove();
        if (logical == null) return true;
        Location c = venue.center();
        double lx = hit.getX() - (c == null ? 0 : c.getX());
        double lz = hit.getZ() - (c == null ? 0 : c.getZ());
        DialGeometry g = venue.geometry();
        // only an egg that lands on the dial or its rim wall hatches (the chicken is pulled onto the wedge):
        // not on a cage roof, the crown or the terrace
        double hr = Math.hypot(lx, lz);
        // owner 2026-12-18 (MCC): an egg that hits a game cube hanging over the dial (the cubes are solid through barrier
        // blocks, CeilingFixtures) drops onto the wedge straight below it; landEgg keeps the angle and pulls it onto the dial
        boolean cubeHit = event != null && event.getHitBlock() != null && event.getHitBlock().getType() == org.bukkit.Material.BARRIER
                && hit.getY() > g.floorY() + 4.0 && hr <= g.outerRadius() + 2.3;
        if (!cubeHit && (hit.getY() < g.floorY() - 1.5 || hit.getY() > g.floorY() + 4.0 || hr > g.outerRadius() + 2.3)) {
            engine.loseEgg(logical.id());
            try { log.event("miss", String.format(Locale.ROOT, "x=%.2f y=%.2f z=%.2f r=%.2f block=%s", lx, hit.getY(), lz, hr,
                    event == null || event.getHitBlock() == null ? "entity/none" : event.getHitBlock().getType() + "@" + event.getHitBlock().getY())); } catch (Throwable ignored) { }
            Player thrower = Bukkit.getPlayer(logical.owner());
            // owner 2026-12-15: always give the missed egg back. The old "&& !hasDomeEgg(thrower)" check meant a missed
            // Frog/Mega egg was silently lost while the thrower still held their normal egg (and the other way round).
            if (thrower != null && thrower.isOnline() && engine.phase() == Phase.VOTING) {
                thrower.sendMessage(c("§7Your egg missed the dial. §eHere's another one, aim for the wedges."));
                giveEgg(thrower, logical.kind(), false);
            }
            return true;
        }
        Chicken chicken = engine.landEgg(logical.id(), lx, lz);
        if (chicken != null) {
            chickens.spawn(chicken, venue);
            log.hatch(chicken);
        }
        return true;
    }

    boolean ownsProjectile(Projectile projectile) { return running && eggs != null && eggs.owns(projectile); }

    boolean isVoteEntity(Entity entity) { return running && chickens != null && chickens.isVoteEntity(entity); }

    boolean isVenueWorld(World world) { return venue != null && venue.isVenueWorld(world); }

    void onJoin(Player player) {
        if (!running || player == null) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!running || !player.isOnline()) return;
            TeamPod pod = podOf.get(player.getUniqueId());
            if (pod == null) {
                String team = request.teams().get(player.getUniqueId());
                // owner 2026-12-15: a rejoiner who changed team while offline goes to his current team's pod
                if (!testMode && request.teams().containsKey(player.getUniqueId())) {
                    try { team = CoreBridge.teamOf(player.getUniqueId()); } catch (IllegalStateException ignored) { }
                }
                if (team != null && !team.isBlank()) {
                    for (TeamPod candidate : pods) {
                        if (team.equals(candidate.teamKey())) { pod = candidate; break; }
                    }
                }
                if (pod == null && team != null && !team.isBlank()) pod = podForTeam(team);
                // owner 2026-12-15: a player without a team no longer lands in some other team's pod (was: the last
                // pod); he gets a pod as soon as he picks a team (syncRoster). Solo/test votes keep the old behaviour.
                if (pod == null && !teamed && !pods.isEmpty()) pod = pods.get(pods.size() - 1);
                if (pod != null) {
                    pod.addMember(player.getUniqueId());
                    podOf.put(player.getUniqueId(), pod);
                }
            }
            if (pod == null) return;
            if (!players.has(player.getUniqueId())) players.capture(player);
            players.prepare(player, returnPoint(pod));
            if (powerUps != null) powerUps.giveHeld(player, pod);   // owner 2026-12-16: the team's power-ups too
            if (bar != null) bar.addPlayer(player);
            if (engine.phase() == Phase.OPENING || engine.phase() == Phase.VOTING) {
                boolean needs = !baseEggGranted.contains(player.getUniqueId())
                        || (!thrownEggs.contains(player.getUniqueId()) && !hasDomeEgg(player));
                if (needs && !pod.dunked()) {
                    giveEgg(player, Egg.Kind.CHICKEN, true);
                    baseEggGranted.add(player.getUniqueId());
                }
            }
        }, 5L);
    }

    // ---------------------------------------------------------------------------------------------
    // owner 2026-12-15: roll call, coin multiplier, late joiners and team moves
    // ---------------------------------------------------------------------------------------------

    private void rollCallTick() {
        if (engine.phase() != Phase.OPENING) return;
        int elapsed = engine.durationOf(Phase.OPENING) - engine.remainingTicks();
        for (int slot : rollCall.due(elapsed)) callGame(slot, true);
        if (!multiplierShown && rollCall.done() && elapsed >= rollCall.titleTick()) showMultiplierTitle();
    }

    /** One roll-call step: the cube flips from "?" to the game, the wedge turns white, a chat line and a chime. */
    private void callGame(int slot, boolean announce) {
        Wedge w = dial.wedge(slot);
        if (w == null || !w.live()) return;
        venue.flipCube(slot, w.gameId(), true, true);
        if (!announce) return;
        domeSay("§f" + McmApi.displayName(w.gameId()) + "!");
        float pitch = Math.min(2.0f, 0.8f + 0.1f * rollCallFlips++);
        playAll(Sound.BLOCK_NOTE_BLOCK_CHIME, 1f, pitch);
        playAll(Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.6f, 1.2f);
    }

    /** Full-screen COIN MULTIPLIER title before voting (MCC frame 11), same value as the two boards. */
    private void showMultiplierTitle() {
        multiplierShown = true;
        String value = RollCall.multiplier(coinMultiplier);
        // owner 2026-12-16: the core's animated COIN MULTIPLIER splash (pack font mcc:coinmult, coins bursting out)
        // owner 2026-12-18: in the dome it always plays (it only played when the value changed from the last game's, so
        // a first game at x1.0 got the plain title); the splash itself gives players without the pack a plain title
        List<Player> viewers = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (isVenueWorld(p.getWorld())) viewers.add(p);
        try {
            if (com.mcm.api.CoinMultiplierSplash.play(plugin, viewers, coinMultiplier) != null || viewers.isEmpty()) {
                domeSay("Coin multiplier for the next game: §6§l" + value);
                return;
            }
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Dome: coin multiplier splash failed, plain title instead", t);
        }
        Title title = Title.title(c("§b§lCOIN MULTIPLIER"), c("§6§l" + value),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(1600), Duration.ofMillis(300)));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isVenueWorld(p.getWorld())) continue;
            McmFx.title(p, title);
            if (!McmFx.packSound(p, "mcc.ui.coins_small", 1f, 1f)) p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
        }
        domeSay("Coin multiplier for the next game: §6§l" + value);
    }

    private TeamPod podForTeam(String team) {
        for (TeamPod candidate : pods) if (team.equalsIgnoreCase(candidate.teamKey())) return candidate;
        // the team's own cage colour is unused this vote (nobody of that team was online at the start): take it
        int slot = teamSlot(team);
        if (slot >= 0 && slot < pods.size() && pods.get(slot).members().isEmpty() && "Empty".equals(pods.get(slot).teamKey())) {
            TeamPod pod = new TeamPod(slot, team, slot);
            pods.set(slot, pod);
            venue.setPodColor(slot, slot);
            venue.setPodGate(slot, true);
            return pod;
        }
        return null;
    }

    /**
     * The dome is a vote provider, not an McmGame: during a vote the core is in its lobby state and calls neither
     * onLateJoin nor onTeamChange. So once a second the dome compares every online player's team with his pod:
     * a player who picked a team mid-dome (late joiner) gets that team's pod, eggs and boss bar; a player an admin
     * moved goes to the new team's pod. It also hands back a base egg the core's lobby items overwrote
     * (picking a team mid-dome refreshes everyone's hotbar slot 1).
     */
    private void syncRoster() {
        if (!running || engine == null) return;
        boolean canVote = engine.phase() == Phase.OPENING || engine.phase() == Phase.VOTING;
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            String team;
            try { team = CoreBridge.teamOf(id); } catch (IllegalStateException e) { return; }
            TeamPod cur = podOf.get(id);
            // only a real change counts: the baseline is the team the vote started with (the request), or the team the
            // player had when first seen. So staff / marked spectators the core left out stay out, and "Mixed"/"Solos"
            // pods are not reshuffled.
            if (!rosterBaseline.containsKey(id)) {
                rosterBaseline.put(id, request.teams().containsKey(id) ? request.teams().get(id) : team);
            }
            String baseline = rosterBaseline.get(id);
            boolean changed = !java.util.Objects.equals(baseline == null ? null : baseline.toLowerCase(Locale.ROOT),
                    team == null ? null : team.toLowerCase(Locale.ROOT));
            if (changed) rosterBaseline.put(id, team);
            if (team == null || team.isBlank()) {
                if (changed && cur != null && teamed) {
                    cur.removeMember(id);
                    podOf.remove(id);
                    tell(p, "§7You no longer have a team: you can't vote in this dome.");
                }
                continue;
            }
            if (p.getGameMode() == org.bukkit.GameMode.SPECTATOR && cur == null) continue;
            if (changed && (cur == null || !team.equalsIgnoreCase(cur.teamKey()))) {
                TeamPod target = podForTeam(team);
                if (target == null || target == cur) continue;
                if (cur != null) cur.removeMember(id);
                target.addMember(id);
                podOf.put(id, target);
                Location spawn = returnPoint(target);
                if (cur == null) {
                    if (!players.has(id)) players.capture(p);
                    players.prepare(p, spawn);
                    if (bar != null) bar.addPlayer(p);
                } else if (spawn != null) {
                    p.teleport(spawn);
                }
                if (powerUps != null) powerUps.giveHeld(p, target);   // owner 2026-12-16
                tell(p, "§eYou're in the §f" + team + " §epod now.");
                log.event("roster", p.getName() + " -> " + team + (cur == null ? " (joined)" : " (moved from " + cur.teamKey() + ")"));
            }
            TeamPod pod = podOf.get(id);
            if (canVote && pod != null && !pod.dunked() && !engine.confirmation() && !thrownEggs.contains(id) && !hasDomeEgg(p)) {
                giveEgg(p, Egg.Kind.CHICKEN, true);
                baseEggGranted.add(id);
            }
        }
    }

    void onQuit(Player player) {
        if (bar != null && player != null) bar.removePlayer(player);
    }

    void onRespawn(Player player) {
        if (!running || player == null) return;
        TeamPod pod = podOf.get(player.getUniqueId());
        if (pod == null) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Location back = returnPoint(pod);
            if (running && player.isOnline() && back != null) player.teleport(back);
        }, 2L);
    }

    /** owner 2026-12-16: where a voter who fell is put back: his pod, or the pool of a dunked pod. */
    Location returnPoint(TeamPod pod) {
        if (pod == null) return null;
        PodCollapse.Plan plan = podDunks == null ? null : podDunks.plan(pod.index());
        if (pod.dunked() && plan != null) {
            double[] c = plan.poolCentre();
            Location spawn = venue.podSpawn(pod.index());
            return new Location(venue.world(), c[0], c[1] + 0.1, c[2], spawn == null ? 0f : spawn.getYaw(), 0f);
        }
        return venue.podSpawn(pod.index());
    }

    private boolean inPod(Player player, TeamPod pod) {
        Location spawn = venue.podSpawn(pod.index());
        if (spawn == null || spawn.getWorld() == null) return true;
        if (!spawn.getWorld().equals(player.getWorld())) return false;
        if (Math.abs(spawn.getY() - player.getY()) > 4) return false;
        return spawn.distanceSquared(player.getLocation()) <= 64.0;
    }

    private void giveEgg(Player player, Egg.Kind kind, boolean base) {
        if (player == null || !player.isOnline() || eggs == null) return;
        ItemStack item = eggs.makeEgg(kind, player.getUniqueId());
        Map<Integer, ItemStack> left = player.getInventory().addItem(item);
        for (ItemStack drop : left.values()) player.getWorld().dropItemNaturally(player.getLocation(), drop);
    }

    private void consumeOne(Player player, ItemStack item) {
        if (item.getAmount() > 1) item.setAmount(item.getAmount() - 1);
        else player.getInventory().removeItem(item);
    }

    private boolean hasDomeEgg(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (eggs.isEgg(item)) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------------------------------------
    // Admin / result
    // ---------------------------------------------------------------------------------------------

    void endVoting() {
        if (engine != null && engine.phase() == Phase.VOTING) engine.endVoting();
    }

    boolean skipWait() {
        if (!running || engine == null) return false;
        String result = engine.finishNow();
        finishOnce(result);
        return true;
    }

    /** Admin cancel: a test returns players; a real vote lets the core continue in playlist order. */
    void adminCancel() {
        if (!running) return;
        if (testMode) abort();
        else finishOnce(null);
    }

    void error(Throwable t) {
        plugin.getLogger().log(Level.SEVERE, "Decision Dome session failed", t);
        String best = null;
        try { best = engine == null ? null : engine.bestKnownResult(); } catch (Throwable ignored) { }
        finishOnce(best);
    }

    void abort() {
        if (delivered.getAndSet(true)) return;
        running = false;
        cleanup();
        controller.sessionFinished(this);
    }

    private void finishOnce(String id) {
        if (!delivered.compareAndSet(false, true)) return;
        winner = id;
        running = false;
        if (!testMode && dial != null) {
            try {
                List<String> layout = dial.layout();
                for (int i = 0; i < layout.size(); i++) if (id != null && id.equalsIgnoreCase(layout.get(i))) layout.set(i, null);
                controller.rememberBoard(layout, request.eventIndex());
            } catch (Throwable ignored) { }
        }
        try { log.winner(id, engine == null ? null : engine.tally()); } catch (Throwable ignored) { }
        try { cleanup(); } catch (Throwable t) { plugin.getLogger().log(Level.WARNING, "Dome cleanup failed", t); }
        controller.sessionFinished(this);
        if (callback != null) {
            try {
                callback.accept(id);
            } catch (Throwable t) {
                plugin.getLogger().log(Level.SEVERE, "onChosen callback threw", t);
            }
        }
    }

    private void cleanup() {
        if (cleaned) return;
        cleaned = true;
        running = false;
        if (bar != null) {
            bar.removeAll();
            bar = null;
        }
        // owner 2026-12-18: everyone off the lift seats before any teleport or state restore below
        List<UUID> lifted = lift == null ? List.of() : lift.lifted();
        try { if (lift != null) lift.stop(); } catch (Throwable t) { plugin.getLogger().log(Level.WARNING, "Dome: lift stop failed", t); }
        try { if (chickens != null) chickens.removeAll(venue == null ? null : venue.world()); } catch (Throwable ignored) { }
        try { if (eggs != null) eggs.clear(); } catch (Throwable ignored) { }
        try { if (powerUps != null) powerUps.clear(); } catch (Throwable ignored) { }
        // owner 2026-12-16: collapsed pods come back exactly as they were before the venue repaints its pod states;
        // a dunked team standing in its pool goes back onto its restored floor (the pool's air is a deep shaft again)
        try {
            if (podDunks != null) {
                podDunks.restoreAll();
                for (TeamPod pod : pods) {
                    if (!pod.dunked()) continue;
                    Location spawn = venue.podSpawn(pod.index());
                    for (UUID uuid : pod.members()) {
                        Player p = Bukkit.getPlayer(uuid);
                        if (p == null || !p.isOnline() || spawn == null || !isVenueWorld(p.getWorld())) continue;
                        p.setFallDistance(0f);
                        p.teleport(spawn);
                    }
                }
            }
        } catch (Throwable t) { plugin.getLogger().log(Level.WARNING, "Dome: could not restore dunked pods", t); }
        try {
            if (venue != null) {
                for (TeamPod pod : pods) {
                    venue.setPodGate(pod.index(), true);
                    venue.setPodState(pod.index(), "normal");
                }
                venue.clearRuntime();
            }
        } catch (Throwable ignored) { }
        try {
            if (venue != null && venue.world() != null) {
                String tag = DomeArena.TAG + ":" + sessionId;
                for (Entity e : venue.world().getEntities()) {
                    boolean remove = false;
                    for (String t : e.getScoreboardTags()) {
                        if (t.startsWith(tag)) { remove = true; break; }
                    }
                    if (remove) e.remove();
                }
            }
        } catch (Throwable ignored) { }
        try { players.restoreAll(testMode); } catch (Throwable ignored) { }
        // lifted players hang high over the dial until the core's teleport: no fall if it comes a moment later
        if (!testMode) for (UUID id : lifted) DomeLift.cushion(Bukkit.getPlayer(id));
        if (log != null) log.event("cleanup", "winner=" + winner + " elapsed=" + (System.currentTimeMillis() - startedMillis) + "ms");
    }

    // ---------------------------------------------------------------------------------------------
    // owner 2026-12-16: the dunk show
    // ---------------------------------------------------------------------------------------------

    /**
     * A pod was dunked (Coin of Fate's bad side, or another team's Curse of Dunking). MCC: the pod collapses, the team
     * drops into the water below and sits there for the rest of the vote; a big "<dunker> dunked <team>" title for
     * everyone, "Decision Dome: <team> got dunked by <dunker>!" in chat, dark smoke and a splash.
     */
    private void dunkShow(TeamPod pod, TeamPod by, Player byPlayer) {
        World w = venue.world();
        Location spawn = venue.podSpawn(pod.index());
        venue.setPodGate(pod.index(), false);
        PodCollapse.Plan plan = null;
        if (w != null && spawn != null) {
            try {
                int minPool = (int) Math.floor(venue.geometry().floorY()) - 4;   // stay above the hub's pit rescue
                plan = PodCollapse.plan((x, y, z) -> w.getBlockAt(x, y, z).getType().isAir(),
                        spawn.getX(), spawn.getY(), spawn.getZ(), minPool, venue.podFloor(pod.index()));
                plan = podDunks.collapse(pod.index(), w, plan);
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING, "Dome: pod collapse failed", t);
                plan = null;
            }
        }
        // without a collapse (no floor found) the venue's own "dunked" look is the fallback
        if (plan == null) venue.setPodState(pod.index(), "dunked");
        dunkedAt.put(pod.index(), engine.totalTick());
        log.event("dunk", pod.teamKey() + " by " + (by == null ? "?" : by.teamKey())
                + (plan == null ? " (no collapse)" : " collapse=" + plan.collapse.size() + " pool=" + plan.water.size() + "@y" + plan.poolY));

        // smoke, debris and a splash at the pod; the splash again when the floor goes
        if (w != null && spawn != null) {
            Location mid = spawn.clone().add(0, 1.5, 0);
            w.spawnParticle(Particle.EXPLOSION, mid, 4, 1.4, 0.8, 1.4, 0);
            w.spawnParticle(Particle.LARGE_SMOKE, mid, 70, 2.0, 1.5, 2.0, 0.03);
            w.spawnParticle(Particle.SQUID_INK, mid, 60, 2.2, 1.6, 2.2, 0.04);
            w.spawnParticle(Particle.ASH, mid, 120, 3.0, 2.5, 3.0, 0);
            Location pool = plan == null ? spawn : new Location(w, plan.poolCentre()[0], plan.poolCentre()[1] + 1.0, plan.poolCentre()[2]);
            int splashAt = PodDunks.collapseTicks(plan) + 10;
            for (int i = 0; i < 3; i++) {
                int at = splashAt + i * 6;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!running) return;
                    w.spawnParticle(Particle.SPLASH, pool, 160, 1.6, 0.6, 1.6, 0.4);
                    w.spawnParticle(Particle.BUBBLE_POP, pool, 40, 1.4, 0.5, 1.4, 0.05);
                    w.spawnParticle(Particle.SQUID_INK, pool.clone().add(0, 1.5, 0), 25, 1.5, 1.0, 1.5, 0.02);
                    w.playSound(pool, Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, 2f, 0.8f + 0.1f * (at % 3));
                }, at);
            }
        }

        // sounds: everyone hears the crash and the splash; the dunked team gets the loud one
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isVenueWorld(p.getWorld())) continue;
            boolean own = pod.members().contains(p.getUniqueId());
            p.playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, own ? 1f : 0.7f, 0.7f);
            p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_LAND, own ? 0.9f : 0.5f, 0.5f);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, own ? 1.2f : 0.8f, 0.9f);
            }, PodDunks.collapseTicks(plan) + 10L);
            if (own) {
                if (!McmFx.packSound(p, "mcc.team_eliminated", 1f, 1f)) {
                    p.playSound(p.getLocation(), Sound.ENTITY_WITHER_BREAK_BLOCK, 1f, 0.8f);
                }
                p.playSound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 1f, 0.6f);
            }
        }

        // the big title and the chat line; the dunker comes first in the title
        boolean self = by == null || by == pod;
        String target = pod.teamKey();
        String dunker = by == null ? target : by.teamKey();
        net.kyori.adventure.text.format.NamedTextColor white = net.kyori.adventure.text.format.NamedTextColor.WHITE;
        if (self) {
            DomeText.title(v -> DomeText.team(v, target).append(Component.text(" dunked themselves", white)), 60);
            DomeText.broadcast(v -> DomeText.team(v, target).append(Component.text(" flipped the Coin of Fate and got dunked!", white)));
        } else {
            DomeText.title(v -> DomeText.team(v, dunker).append(Component.text(" dunked ", white)).append(DomeText.team(v, target)), 60);
            DomeText.broadcast(v -> DomeText.team(v, target).append(Component.text(" got dunked by ", white))
                    .append(DomeText.team(v, dunker)).append(Component.text("!", white)));
        }
        for (UUID uuid : pod.members()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) {
                p.sendMessage(c("§cYour pod was dunked: §7your eggs and power-ups are gone for this vote."));
                p.setFallDistance(0f);
                // no egg left to throw: the dunked team sits this vote out (eggs in the air still land)
                for (ItemStack item : p.getInventory().getContents()) {
                    if (eggs != null && eggs.isEgg(item)) p.getInventory().removeItem(item);
                }
            }
        }
    }

    /**
     * owner 2026-12-16: a dunked team "just has to sit in the water at the bottom". Once the floor is gone (plus a
     * moment to land), anyone of that team who is not in the pool is put back into it.
     */
    private void keepDunkedInPools() {
        if (podDunks == null || (lift != null && lift.active())) return;
        for (TeamPod pod : pods) {
            if (!pod.dunked()) continue;
            PodCollapse.Plan plan = podDunks.plan(pod.index());
            Integer at = dunkedAt.get(pod.index());
            if (plan == null || at == null || engine.totalTick() < at + PodDunks.collapseTicks(plan) + 40) continue;
            for (UUID uuid : pod.members()) {
                Player p = Bukkit.getPlayer(uuid);
                if (p == null || !p.isOnline() || !isVenueWorld(p.getWorld())) continue;
                if (p.getGameMode() == org.bukkit.GameMode.SPECTATOR || p.getGameMode() == org.bukkit.GameMode.CREATIVE) continue;
                Location l = p.getLocation();
                boolean inPool = plan.inFootprint(l.getX(), l.getZ()) && l.getY() >= plan.poolY - 0.5 && l.getY() <= plan.poolY + 2.5;
                if (inPool) continue;
                Location back = returnPoint(pod);
                if (back == null) continue;
                p.setFallDistance(0f);
                p.setVelocity(new Vector(0, 0, 0));
                p.teleport(back);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Presentation helpers
    // ---------------------------------------------------------------------------------------------

    private void domeSay(String message) {
        Bukkit.getServer().sendMessage(c("§e[▶] §f" + message));
    }

    private void rawSay(String message) {
        Bukkit.getServer().sendMessage(c(message));
    }

    private void tell(Player player, String message) {
        if (player != null) player.sendMessage(c(message));
    }

    private void playAll(Sound sound, float volume, float pitch) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (isVenueWorld(p.getWorld())) p.playSound(p.getLocation(), sound, volume, pitch);
        }
    }

    void fireworkTick() {
        if (!running || fireworkAt < 0) return;
        if (engine.totalTick() - fireworkAt > 60) { fireworkAt = -1; return; }
        if ((engine.totalTick() - fireworkAt) % 12 != 0) return;
        Location l = venue.revealLocation();
        if (l == null || l.getWorld() == null) return;
        spawnFirework(l.clone().add(0, 4, 0), winner);
    }

    private void spawnFirework(Location l, String gameId) {
        World w = l.getWorld();
        if (w == null) return;
        try {
            Firework fw = w.spawn(l, Firework.class, f -> {
                f.setPersistent(false);
                f.addScoreboardTag(DomeArena.TAG + ":" + sessionId + ":fx");
                FireworkMeta meta = f.getFireworkMeta();
                meta.addEffect(FireworkEffect.builder().withColor(Color.YELLOW, Color.ORANGE, Color.WHITE)
                        .with(FireworkEffect.Type.BALL_LARGE).withFlicker().build());
                meta.setPower(1);
                f.setFireworkMeta(meta);
            });
            Bukkit.getScheduler().runTaskLater(plugin, () -> { if (fw.isValid()) fw.detonate(); }, 12L);
        } catch (Throwable ignored) { }
    }

    String status() {
        if (engine == null) return "starting";
        VoteTally t = engine.tally();
        return "session=" + sessionId + " phase=" + engine.phase() + " tick=" + engine.totalTick()
                + " seed=" + seed + " venue=" + venue.id() + "/v" + venue.apiVersion()
                + " dial=" + dial.liveCount() + "/" + dial.size() + "+" + dial.pool().size()
                + " chickens=" + engine.chickenCount() + " eggs=" + engine.eggCount()
                + " powerups=" + (powerUps == null ? 0 : powerUps.heldCount())
                + (t == null ? "" : " tally=" + t.debug());
    }
}
