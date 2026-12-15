package com.mcm;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Championship results log. While a qualifying championship runs, every coin that {@link TeamScoring} credits is
 * recorded (player, team, game, map, coins after the multiplier and team bonus, reason, time). At the end it writes
 * {@code plugins/MinecraftMondayCore/results/mcc<N>.json} for the static page generator
 * ({@code tools/mcc_results/build_page.py}).
 *
 * <ul>
 *   <li>Only MCC championships are logged (config {@code results.include-minecraft-monday} adds Minecraft Monday ones,
 *       files {@code mm<N>.json}), and only with at least {@code results.min-players} (24) online non-spectator players
 *       on teams at the start. Below that nothing is written; one console line says why.</li>
 *   <li>Progress is saved to {@code results/in_progress.json} after every game (crash safety).</li>
 *   <li>The next number is {@code results/next.txt} (MM: {@code next_mm.txt}), default {@code results.first-number} (1).
 *       It only advances when a championship completes. An aborted one becomes {@code mcc<N>_incomplete.json}.</li>
 *   <li>Authoritative team totals are the core's own team points ({@link TeamScoring#getTeamPoints}); the summed coin
 *       log is stored beside them with a match flag. The winner is the finale's declared side when there is one
 *       (Dodgebolt), else the highest core team total.</li>
 * </ul>
 * Coins recorded are the whole coins actually credited to the player's score (fraction carry included), so the sums
 * equal the core's points. All file I/O runs off the main thread.
 */
final class ChampionshipResults {
    private static final class Pl { String name; String team; }
    private static final class Game {
        int index; String id = "", name = "", map = ""; int round = 1; double mult = 1.0;
        long startMs, endMs; boolean ended;
        Object detail;                    // optional game-supplied data (McmApi.putResultDetail), e.g. the Dodgebolt match
        final Map<UUID, Integer> players = new LinkedHashMap<>();
        /** owner 2026-12-09: raw coins (no team boost, no ELO nerf) per player in this game - for ELO and individual rankings. */
        final Map<UUID, Integer> raw = new LinkedHashMap<>();
        /** The team each player was on when they earned coins in this game (players can switch teams mid-event). */
        final Map<UUID, String> teamOf = new LinkedHashMap<>();
    }
    /** boost: short-team factor applied to this payment (1.0 = none); coins / boost = the coins without the boost. */
    private record Pay(long ms, UUID id, int game, int round, int coins, int raw, String reason, String team, double boost, double nerf) { }

    private final MinecraftMondayPlugin plugin;
    private final TeamScoring scoring;
    private final File dir;
    private final Object ioLock = new Object();
    /** One thread for all file I/O: writes stay in order and never touch the main thread. */
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "mcc-results-io"); t.setDaemon(true); return t; });

    private boolean active, finishing, mcc;
    private long finishingSince;
    private int number, playerCount;
    private long startMs;
    private String prefix = "mcc";
    private final Map<UUID, Pl> roster = new LinkedHashMap<>();
    private final List<Game> games = new ArrayList<>();
    private final List<Pay> payments = new ArrayList<>();
    private int cur;                      // index of the game currently being played (0-based)
    private int unteamedPayments;
    private BukkitTask watchdog;

    ChampionshipResults(MinecraftMondayPlugin plugin, TeamScoring scoring) {
        this.plugin = plugin;
        this.scoring = scoring;
        this.dir = new File(plugin.getDataFolder(), "results");
    }

    boolean enabled() { return plugin.getConfig().getBoolean("results.enabled", true); }

    // owner 2026-12-15: a real (logged) championship is running - gate for the personal-average message
    synchronized boolean isLogging() { return active; }

    /** owner 2026-12-15: run on the I/O thread after a championship's results file was written (reloads personal averages). */
    private volatile Runnable afterSave;
    void setAfterSave(Runnable r) { afterSave = r; }

    // ------------------------------------------------------------------ hooks

    /** Championship start (after the scores were reset). */
    synchronized void begin(boolean isMcc) {
        try {
            if (active) abort("a new championship was started");
            if (!enabled()) return;
            if (!isMcc && !plugin.getConfig().getBoolean("results.include-minecraft-monday", false)) {
                plugin.getLogger().info("Championship results: not logged (Minecraft Monday championship, results.include-minecraft-monday is off).");
                return;
            }
            Map<UUID, Pl> r = new LinkedHashMap<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                String t = scoring.getTeam(p.getUniqueId());
                if (t == null || plugin.isStaff(p)) continue;
                Pl pl = new Pl(); pl.name = p.getName(); pl.team = t;
                r.put(p.getUniqueId(), pl);
            }
            int min = Math.max(1, plugin.getConfig().getInt("results.min-players", 24));
            if (r.size() < min) {
                plugin.getLogger().info("Championship results: NOT logged - only " + r.size() + " non-spectator players on teams, "
                        + "at least " + min + " (results.min-players) are needed for an official event.");
                return;
            }
            mcc = isMcc;
            prefix = isMcc ? "mcc" : "mm";
            number = readNext();
            roster.clear(); roster.putAll(r);
            playerCount = r.size();
            games.clear(); payments.clear();
            cur = 0; unteamedPayments = 0; finishing = false;
            startMs = System.currentTimeMillis();
            active = true;
            gameFor(0).startMs = startMs;
            startWatchdog();
            plugin.getLogger().info("Championship results: logging " + prefix.toUpperCase(Locale.ROOT) + number + " (" + playerCount + " players).");
            saveProgress();
        } catch (Throwable t) {
            active = false;
            plugin.getLogger().log(Level.WARNING, "Championship results: begin failed", t);
        }
    }

    /** Every credit made by TeamScoring (whole coins actually added to the player's score, may be negative). */
    synchronized void onCoins(UUID id, int coins, int raw, String reason, double boost, double nerf) {
        if (!active || (coins == 0 && raw == 0) || id == null) return;
        try {
            String team = scoring.getTeam(id);
            if (team == null) { unteamedPayments++; return; }
            Pl pl = roster.get(id);
            if (pl == null) { pl = new Pl(); roster.put(id, pl); }
            pl.team = team;
            pl.name = scoring.nameOf(id);
            Game g = gameFor(cur);
            String gid = plugin.feedbackGameId();
            if (g.id.isEmpty() && realId(gid)) fillGame(g);
            g.players.merge(id, coins, Integer::sum);
            g.raw.merge(id, raw, Integer::sum);
            g.teamOf.put(id, team);
            payments.add(new Pay(System.currentTimeMillis(), id, cur, plugin.feedbackRound(), coins, raw, reason == null ? "" : reason, team, boost, nerf));
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Championship results: could not record a coin payment", t);
        }
    }

    /** A game (not a sub-round) just ended: called first in endCurrentEvent while the game is still current. */
    synchronized void gameEnded() {
        if (!active || finishing) return;
        try {
            String gid = plugin.feedbackGameId();
            if ("lobby".equals(gid) || "unknown".equals(gid)) return;
            Game g = gameFor(cur);
            if (g.id.isEmpty()) fillGame(g);
            Object det = com.mcm.api.McmApi.takeResultDetail(g.id.isEmpty() ? gid : g.id);
            if (det != null) g.detail = det;
            g.endMs = System.currentTimeMillis();
            g.ended = true;
            cur++;
            gameFor(cur).startMs = g.endMs;
            saveProgress();
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Championship results: gameEnded failed", t);
        }
    }

    /** The last game finished; the champion announcement (finish) follows after the reveal. */
    synchronized void championshipEnding() {
        if (!active) return;
        finishing = true;
        finishingSince = System.currentTimeMillis();
    }

    /** Champion announced: write mcc&lt;N&gt;.json. {@code declaredSide} is the finale's winner ("TEAM:Red") or null. */
    synchronized void finish(String declaredSide) {
        if (!active) return;
        try {
            String json = build(true, declaredSide);
            String fileName = prefix + number + ".json";
            int next = number + 1;
            active = false; finishing = false;
            stopWatchdog();
            write(fileName, json, true);
            writeNext(next);
            deleteProgress();
            final Runnable as = afterSave;   // owner 2026-12-15: same single I/O thread, so it runs after the write
            if (as != null) submit(() -> { try { as.run(); } catch (Throwable t) { plugin.getLogger().warning("Championship results: after-save hook failed: " + t); } });
            if (plugin.getConfig().getBoolean("results.auto-publish", true)) {
                final List<String> files = List.of(fileName, "index.html", prefix.equals("mcc") ? "next.txt" : "next_mm.txt");
                final String msg = (prefix.equals("mcc") ? "MCC " : "Minecraft Monday ") + number + " results";
                submit(() -> ResultsPublisher.publish(plugin.getLogger(), dir, files, msg));
            }
            plugin.getLogger().info("Championship results: saved " + fileName + " (" + playerCount + " players, "
                    + games.size() + " games). Next number: " + next + ".");
        } catch (Throwable t) {
            active = false;
            plugin.getLogger().log(Level.WARNING, "Championship results: finish failed", t);
        }
    }

    /** Championship stopped early: keep what was logged as mcc&lt;N&gt;_incomplete.json; the number stays. */
    synchronized void abort(String why) {
        if (!active) return;
        try {
            active = false; finishing = false;
            stopWatchdog();
            String base = prefix + number + "_incomplete";
            String fileName = base + ".json";
            for (int k = 2; new File(dir, fileName).exists(); k++) fileName = base + "_" + k + ".json";
            write(fileName, build(false, null), true);
            deleteProgress();
            plugin.getLogger().info("Championship results: championship ended early (" + why + "), kept as " + fileName
                    + "; the number " + number + " is not used up.");
        } catch (Throwable t) {
            active = false;
            plugin.getLogger().log(Level.WARNING, "Championship results: abort failed", t);
        }
    }

    /** Plugin disable: persist progress synchronously (async tasks cannot start any more). */
    synchronized void shutdown() {
        stopWatchdog();
        if (!active) { io.shutdown(); return; }
        try { write("in_progress.json", build(false, null), false); } catch (Throwable ignored) { }
        io.shutdown();
        try { io.awaitTermination(5, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
    }

    // ------------------------------------------------------------------ internals

    private void startWatchdog() {
        stopWatchdog();
        watchdog = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            synchronized (ChampionshipResults.this) {
                if (!active) return;
                if (finishing) {
                    if (System.currentTimeMillis() - finishingSince > 120_000L) finish(null);
                } else if (!plugin.feedbackChampionship()) {
                    abort("championship stopped");
                } else {
                    Game g = gameFor(cur);
                    if (g.id.isEmpty() && realId(plugin.feedbackGameId())) fillGame(g);
                }
            }
        }, 20L, 20L);
    }

    private void stopWatchdog() {
        if (watchdog != null) { try { watchdog.cancel(); } catch (Throwable ignored) { } watchdog = null; }
    }

    private Game gameFor(int index) {
        while (games.size() <= index) { Game g = new Game(); g.index = games.size() + 1; games.add(g); }
        return games.get(index);
    }

    private static boolean realId(String id) {
        return id != null && !id.isEmpty() && !id.equals("lobby") && !id.equals("unknown") && !id.equals("external");
    }

    /** Takes the running game's identity (only while it is really identifiable; a game that already ended reports "external"). */
    /** The team a player earned under in a game (falls back to their current team for old progress files). */
    private String teamIn(Game g, UUID u) {
        String t = g.teamOf.get(u);
        if (t != null) return t;
        Pl pl = roster.get(u);
        return pl == null ? null : pl.team;
    }

    private void fillGame(Game g) {
        if (!realId(plugin.feedbackGameId())) return;
        g.id = plugin.feedbackGameId();
        g.name = plugin.feedbackGameName();
        g.map = plugin.feedbackMapName();
        g.round = plugin.feedbackRound();
        g.mult = plugin.currentCoinMultiplier();
    }

    private void submit(Runnable r) {
        try { io.execute(r); } catch (Throwable t) { r.run(); }
    }

    private void saveProgress() {
        try { write("in_progress.json", build(false, null), true); }
        catch (Throwable t) { plugin.getLogger().log(Level.WARNING, "Championship results: progress save failed", t); }
    }

    private void deleteProgress() {
        final File f = new File(dir, "in_progress.json");
        Runnable r = () -> { synchronized (ioLock) { f.delete(); regenPage(); } };
        submit(r);
    }

    /** Rebuilds results/index.html from the template resource plus every mcc<N>.json and in_progress.json. Runs on the I/O thread. */
    private void regenPage() {
        try {
            String tpl;
            try (InputStream in = plugin.getResource("results/page.html")) {
                if (in == null) return;
                tpl = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            File[] fs = dir.listFiles((d, n) -> n.matches("(mcc|mm)\\d+\\.json") || n.equals("in_progress.json"));
            if (fs == null) return;
            java.util.Arrays.sort(fs, java.util.Comparator.comparing(File::getName));
            StringBuilder arr = new StringBuilder("[");
            boolean first = true;
            for (File f : fs) {
                String j = Files.readString(f.toPath(), StandardCharsets.UTF_8).trim();
                if (!j.startsWith("{") || !j.endsWith("}")) continue;
                if (!first) arr.append(',');
                first = false;
                arr.append(j);
            }
            arr.append(']');
            String out = tpl.replace("/*MCC_DATA*/[]", arr.toString().replace("</", "<\\/"));
            File tmp = new File(dir, "index.html.tmp");
            Files.writeString(tmp.toPath(), out, StandardCharsets.UTF_8);
            Files.move(tmp.toPath(), new File(dir, "index.html").toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Throwable t) {
            plugin.getLogger().warning("Championship results: page rebuild failed: " + t);
        }
    }

    private int readNext() {
        int first = Math.max(1, plugin.getConfig().getInt("results.first-number", 1));
        File f = new File(dir, prefix.equals("mcc") ? "next.txt" : "next_mm.txt");
        int n = prefix.equals("mcc") ? first : 1;
        try {
            if (f.isFile()) n = Math.max(1, Integer.parseInt(Files.readString(f.toPath(), StandardCharsets.UTF_8).trim()));
        } catch (Throwable ignored) { }
        // never reuse a number that already has a result file
        while (new File(dir, prefix + n + ".json").exists()) n++;
        return n;
    }

    private void writeNext(int next) {
        final File f = new File(dir, prefix.equals("mcc") ? "next.txt" : "next_mm.txt");
        final String s = String.valueOf(next);
        Runnable r = () -> {
            synchronized (ioLock) {
                try { dir.mkdirs(); Files.writeString(f.toPath(), s, StandardCharsets.UTF_8); }
                catch (Throwable t) { plugin.getLogger().warning("Championship results: next.txt write failed: " + t); }
            }
        };
        submit(r);
    }

    /** Writes the file via a temp file + move. {@code async}: off the main thread when the plugin is enabled. */
    private void write(String name, String json, boolean async) {
        final File f = new File(dir, name);
        Runnable r = () -> {
            synchronized (ioLock) {
                try {
                    dir.mkdirs();
                    File tmp = new File(dir, name + ".tmp");
                    Files.writeString(tmp.toPath(), json, StandardCharsets.UTF_8);
                    Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    regenPage();
                } catch (Throwable t) {
                    plugin.getLogger().warning("Championship results: write of " + name + " failed: " + t);
                }
            }
        };
        if (!async) { r.run(); return; }
        submit(r);
    }

    // ------------------------------------------------------------------ JSON

    private String build(boolean complete, String declaredSide) {
        // games actually played (drop an empty trailing placeholder; name late coins that fell between games)
        List<Game> gl = new ArrayList<>(games);
        if (!gl.isEmpty()) {
            Game last = gl.get(gl.size() - 1);
            if (!last.ended && last.id.isEmpty()) {
                if (last.players.isEmpty()) gl.remove(gl.size() - 1);
                else { last.id = "lobby"; last.name = "Between games"; last.map = ""; }
            }
        }
        // per-team / per-player sums from the payment log
        Map<String, Integer> teamSum = new LinkedHashMap<>();
        for (Pl p : roster.values()) teamSum.putIfAbsent(p.team, 0);
        Map<UUID, Integer> playerSum = new LinkedHashMap<>();
        Map<UUID, Integer> rawSum = new LinkedHashMap<>();
        for (UUID u : roster.keySet()) { playerSum.put(u, 0); rawSum.put(u, 0); }
        for (Pay p : payments) {
            playerSum.merge(p.id(), p.coins(), Integer::sum);
            rawSum.merge(p.id(), p.raw(), Integer::sum);
            if (p.team() != null) teamSum.merge(p.team(), p.coins(), Integer::sum);   // the team at the time of the payment
        }
        // the core's own totals are authoritative
        Map<String, Integer> core = new LinkedHashMap<>();
        for (String t : teamSum.keySet()) core.put(t, scoring.getTeamPoints(t));
        List<Object> mismatch = new ArrayList<>();
        for (String t : teamSum.keySet()) if (!core.get(t).equals(teamSum.get(t))) mismatch.add(t + " core=" + core.get(t) + " log=" + teamSum.get(t));
        for (UUID u : playerSum.keySet()) {
            int c = scoring.getPlayerPoints(u);
            if (c != playerSum.get(u)) mismatch.add(roster.get(u).name + " core=" + c + " log=" + playerSum.get(u));
        }

        List<String> teamOrder = new ArrayList<>(core.keySet());
        teamOrder.sort((a, b) -> core.get(b).intValue() != core.get(a).intValue() ? Integer.compare(core.get(b), core.get(a))
                : Integer.compare(scoring.teamIndex(a), scoring.teamIndex(b)));

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("v", 1);
        // owner 2026-12-04: payments carry "boost" (short-team factor) when it was not 1; the page shows coins without it
        root.put("boostRecorded", true);
        root.put("teamSize", scoring.getMaxTeamSize());
        // owner 2026-12-07: ELO-cap nerf: payments carry "nerf" (factor, 0.9 = -10%) when it was not 1; teams carry eloOver / eloNerfPercent
        root.put("nerfRecorded", true);
        // owner 2026-12-09: exact raw coins (no team boost - short-team or manual - and no ELO nerf): players carry rawTotal /
        // rawPerGame, games carry playerRawCoins, payments carry "raw" when it differs from "coins". ELO uses these.
        root.put("rawRecorded", true);
        root.put("complete", complete);
        root.put("number", number);
        root.put("title", prefix.toUpperCase(Locale.ROOT) + number);
        root.put("mcc", mcc);
        root.put("startTime", Instant.ofEpochMilli(startMs).toString());
        root.put("endTime", complete ? Instant.now().toString() : null);
        root.put("playerCount", playerCount);
        root.put("teamCount", core.size());
        root.put("authoritativeTotals", "core team points (TeamScoring.getTeamPoints)");
        root.put("coinsMatchCore", mismatch.isEmpty());
        root.put("mismatches", mismatch);
        root.put("unteamedPayments", unteamedPayments);

        // winner
        Map<String, Object> win = new LinkedHashMap<>();
        String wTeam = null, by = "coins";
        if (declaredSide != null && declaredSide.startsWith("TEAM:") && core.containsKey(declaredSide.substring(5))) {
            wTeam = declaredSide.substring(5); by = "finale";
        } else if (!teamOrder.isEmpty()) wTeam = teamOrder.get(0);
        win.put("team", wTeam);
        win.put("by", by);
        win.put("coins", wTeam == null ? 0 : core.get(wTeam));
        boolean tie = by.equals("coins") && teamOrder.size() > 1 && core.get(teamOrder.get(0)).equals(core.get(teamOrder.get(1)));
        win.put("tie", tie);
        win.put("topCoinTeam", teamOrder.isEmpty() ? null : teamOrder.get(0));
        root.put("winner", win);

        // teams
        List<Object> teams = new ArrayList<>();
        for (String t : teamOrder) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", t);
            m.put("total", core.get(t));
            m.put("coinSum", teamSum.get(t));
            if (scoring.eloNerfPercent(t) > 0) { m.put("eloOver", scoring.eloOverOf(t)); m.put("eloNerfPercent", scoring.eloNerfPercent(t)); }
            List<Object> members = new ArrayList<>();
            for (Map.Entry<UUID, Pl> e : roster.entrySet()) if (t.equals(e.getValue().team)) members.add(e.getValue().name);
            m.put("players", members);
            List<Object> per = new ArrayList<>();
            for (Game g : gl) {
                int s = 0;
                for (Map.Entry<UUID, Integer> e : g.players.entrySet()) { String gt = teamIn(g, e.getKey()); if (t.equals(gt)) s += e.getValue(); }
                per.add(s);
            }
            m.put("perGame", per);
            teams.add(m);
        }
        root.put("teams", teams);

        // players, ranked
        List<UUID> pOrder = new ArrayList<>(playerSum.keySet());
        pOrder.sort((a, b) -> playerSum.get(b).equals(playerSum.get(a)) ? roster.get(a).name.compareToIgnoreCase(roster.get(b).name)
                : Integer.compare(playerSum.get(b), playerSum.get(a)));
        List<Object> players = new ArrayList<>();
        for (UUID u : pOrder) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("uuid", u.toString());
            m.put("name", roster.get(u).name);
            m.put("team", roster.get(u).team);
            m.put("total", playerSum.get(u));
            m.put("rawTotal", rawSum.getOrDefault(u, 0));
            List<Object> per = new ArrayList<>();
            List<Object> rawPer = new ArrayList<>();
            for (Game g : gl) { per.add(g.players.getOrDefault(u, 0)); rawPer.add(g.raw.getOrDefault(u, 0)); }
            m.put("perGame", per);
            m.put("rawPerGame", rawPer);
            players.add(m);
        }
        root.put("players", players);

        // games
        List<Object> gms = new ArrayList<>();
        for (Game g : gl) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("index", g.index);
            m.put("id", g.id);
            m.put("name", g.name);
            m.put("map", g.map);
            m.put("round", g.round);
            m.put("multiplier", g.mult);
            m.put("start", g.startMs == 0 ? null : Instant.ofEpochMilli(g.startMs).toString());
            m.put("end", g.endMs == 0 ? null : Instant.ofEpochMilli(g.endMs).toString());
            Map<String, Object> tc = new LinkedHashMap<>();
            for (String t : teamOrder) tc.put(t, 0);
            Map<String, Object> pc = new TreeMap<>();
            Map<String, Object> pt = new TreeMap<>();
            for (Map.Entry<UUID, Integer> e : g.players.entrySet()) {
                String gt = teamIn(g, e.getKey());
                if (gt == null) continue;
                tc.merge(gt, e.getValue(), (a, b) -> (Integer) a + (Integer) b);
                pc.put(e.getKey().toString(), e.getValue());
                pt.put(e.getKey().toString(), gt);
            }
            Map<String, Object> rc = new TreeMap<>();
            for (Map.Entry<UUID, Integer> e : g.raw.entrySet()) if (pt.containsKey(e.getKey().toString())) rc.put(e.getKey().toString(), e.getValue());
            m.put("teamCoins", tc);
            m.put("playerCoins", pc);
            m.put("playerRawCoins", rc);
            m.put("playerTeams", pt);
            Object det = g.detail;
            if (det == null && !g.ended && !g.id.isEmpty()) {
                // the finale may still be running when the champion is announced: take what it reported so far
                det = com.mcm.api.McmApi.takeResultDetail(g.id);
                if (det != null) { g.detail = det; }
            }
            if (det != null) m.put("detail", det);
            gms.add(m);
        }
        root.put("games", gms);

        // raw payments
        List<Object> pays = new ArrayList<>();
        for (Pay p : payments) {
            if (p.game() >= games.size() || !gl.contains(games.get(p.game()))) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("t", Instant.ofEpochMilli(p.ms()).toString());
            m.put("uuid", p.id().toString());
            m.put("game", p.game() + 1);
            m.put("round", p.round());
            m.put("coins", p.coins());
            if (p.raw() != p.coins()) m.put("raw", p.raw());
            m.put("reason", p.reason());
            m.put("team", p.team());
            if (Math.abs(p.boost() - 1.0) > 1e-9) m.put("boost", Math.round(p.boost() * 10000) / 10000.0);
            if (Math.abs(p.nerf() - 1.0) > 1e-9) m.put("nerf", Math.round(p.nerf() * 10000) / 10000.0);
            pays.add(m);
        }
        root.put("payments", pays);
        StringBuilder b = new StringBuilder(8192);
        json(b, root, 0);
        b.append('\n');
        return b.toString();
    }

    @SuppressWarnings("unchecked")
    private static void json(StringBuilder b, Object v, int depth) {
        if (v == null) b.append("null");
        else if (v instanceof Boolean || v instanceof Integer || v instanceof Long) b.append(v);
        else if (v instanceof Number n) {
            double d = n.doubleValue();
            b.append(Double.isNaN(d) || Double.isInfinite(d) ? "0" : String.valueOf(d));
        } else if (v instanceof Map<?, ?> m) {
            b.append('{');
            boolean first = true;
            for (Map.Entry<String, Object> e : ((Map<String, Object>) m).entrySet()) {
                if (!first) b.append(',');
                first = false;
                if (depth <= 1) b.append('\n').append("  ".repeat(depth + 1));
                quote(b, e.getKey()); b.append(':');
                json(b, e.getValue(), depth + 1);
            }
            b.append('}');
        } else if (v instanceof List<?> l) {
            b.append('[');
            boolean first = true;
            for (Object o : l) {
                if (!first) b.append(',');
                first = false;
                if (depth <= 1) b.append('\n').append("  ".repeat(depth + 1));
                json(b, o, depth + 1);
            }
            b.append(']');
        } else quote(b, String.valueOf(v));
    }

    private static void quote(StringBuilder b, String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) b.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    else b.append(c);
                }
            }
        }
        b.append('"');
    }
}
