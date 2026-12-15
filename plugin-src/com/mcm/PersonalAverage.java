package com.mcm;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * owner 2026-12-15: pure logic (no Bukkit) behind MCC's end-of-game "Moving Up!" / "Personal Best!" chat message.
 *
 * <p><b>Base coins</b>: a player's coins in one game before the event multiplier and before any team boost (short-team
 * or manual /mcm boost) and the ELO-cap nerf, i.e. what the games themselves paid at x1.0. That makes a game played at
 * x1 comparable with the same game at x3. Taken from the results files ({@code results/mcc<N>.json}), the cleanest
 * value each file has:
 * <ul>
 *   <li>{@code rawRecorded} (MCC 4 on): {@code playerRawCoins / multiplier} - exact.</li>
 *   <li>{@code boostRecorded} (MCC 3): the payments carry "boost" and "nerf"; sum of {@code coins / (boost * nerf)} per
 *       player and game, / multiplier - exact up to the whole-coin rounding of each payment.</li>
 *   <li>neither (MCC 1-2): {@code playerCoins / multiplier}, divided by the short-team boost measured from the payments
 *       exactly like {@code tools/mcc_elo/elo.py short_team_boosts} (fixed-amount payments compared with the usual amount).</li>
 * </ul>
 * Live, the core's RAW coins of the game ({@link TeamScoring#getRawPoints} delta since the game started) are the same
 * definition before the division by the multiplier.
 */
final class PersonalAverage {
    private PersonalAverage() {}

    /** Marks the coin glyph inside message text; the renderer swaps it for the pack coin (or a gold ⛃). */
    static final char COIN = '\u0001';

    // ------------------------------------------------------------------ game ids

    /**
     * Ids that are the same game for the average (variants and replicas of one MCC game share the history).
     * owner 2026-12-15: same grouping as the Decision Dome cubes (DomeCubeModels). Lockout Bingo stays its own game.
     */
    private static final Map<String, String> ALIASES = Map.of(
            "meltdown15", "meltdown",
            "sandsoftime15", "sandsoftime",
            "gridrunners15", "gridrunners",
            "gridrunnersmcc", "gridrunners",
            "skybattle", "mccskybattle",
            "hungergames_sg", "hungergames");

    static String canonical(String id) {
        if (id == null) return "";
        String k = id.trim().toLowerCase(Locale.ROOT);
        return ALIASES.getOrDefault(k, k);
    }

    /** Ids that never carry a personal score: no game, the finale (Dodgebolt, a team duel). */
    static boolean scorable(String id, String finaleId) {
        String c = canonical(id);
        if (c.isEmpty() || c.equals("lobby") || c.equals("unknown") || c.equals("external") || c.equals("dodgebolt")) return false;
        return finaleId == null || finaleId.isBlank() || !c.equals(canonical(finaleId));
    }

    // ------------------------------------------------------------------ history

    /** Base coins per player and canonical game id, in event order. Build it, then only read it. */
    static final class History {
        private final Map<UUID, Map<String, List<Double>>> scores = new HashMap<>();
        private int events, games;

        void add(UUID player, String gameId, double base) {
            scores.computeIfAbsent(player, k -> new HashMap<>()).computeIfAbsent(canonical(gameId), k -> new ArrayList<>()).add(base);
        }

        /** Previous base scores of this player in this game (empty if none). */
        List<Double> of(UUID player, String gameId) {
            Map<String, List<Double>> m = scores.get(player);
            List<Double> l = m == null ? null : m.get(canonical(gameId));
            return l == null ? List.of() : l;
        }

        int events() { return events; }
        int games() { return games; }
        int players() { return scores.size(); }

        /**
         * Adds one parsed results file (a JSON object as Maps / Lists / Numbers, e.g. from Gson). Returns false and adds
         * nothing when it is not a usable results file. Games that cannot be scored (Dodgebolt, voided games with no
         * coins, between-games coins) are skipped.
         */
        boolean addEvent(Map<?, ?> root, String finaleId) {
            if (root == null || !(root.get("games") instanceof List<?> gl)) return false;
            boolean raw = Boolean.TRUE.equals(root.get("rawRecorded"));
            boolean boostRec = Boolean.TRUE.equals(root.get("boostRecorded"));
            List<?> pays = root.get("payments") instanceof List<?> l ? l : List.of();
            Map<String, Double> measured = (raw || boostRec) ? Map.of() : shortTeamBoosts(pays);
            Map<String, Double> exact = (!raw && boostRec) ? unboostedFromPayments(pays) : Map.of();
            // collect first, add only when the whole file parsed
            List<Object[]> out = new ArrayList<>();
            int added = 0;
            for (Object o : gl) {
                if (!(o instanceof Map<?, ?> g)) continue;
                String id = str(g.get("id"));
                if (!scorable(id, finaleId)) continue;
                double mult = num(g.get("multiplier"), 1.0);
                if (!(mult > 0)) continue;
                int index = (int) num(g.get("index"), -1);
                Map<?, ?> pc = map(g.get("playerCoins"));
                Map<?, ?> rc = map(g.get("playerRawCoins"));
                Map<?, ?> pt = map(g.get("playerTeams"));
                double sum = 0;
                for (Object v : pc.values()) sum += num(v, 0);
                if (pc.isEmpty() || sum <= 0) continue;                  // voided / unscored (Ace Race MCC 1)
                Map<String, Double> base = new LinkedHashMap<>();
                if (raw && !rc.isEmpty()) {
                    for (Object k : pc.keySet()) base.put(str(k), num(rc.get(k), 0));
                    for (Object k : rc.keySet()) base.putIfAbsent(str(k), num(rc.get(k), 0));
                } else if (boostRec) {
                    for (Object k : pc.keySet()) {
                        Double e = exact.get(index + "|" + str(k));
                        base.put(str(k), e != null ? e : num(pc.get(k), 0));
                    }
                } else {
                    for (Map.Entry<?, ?> e : pc.entrySet()) {
                        String team = str(pt.get(e.getKey()));
                        base.put(str(e.getKey()), num(e.getValue(), 0) / measured.getOrDefault(index + "|" + team, 1.0));
                    }
                }
                for (Map.Entry<String, Double> e : base.entrySet()) {
                    UUID u;
                    try { u = UUID.fromString(e.getKey()); } catch (IllegalArgumentException ex) { continue; }
                    out.add(new Object[]{u, id, e.getValue() / mult});
                }
                added++;
            }
            for (Object[] a : out) add((UUID) a[0], (String) a[1], (Double) a[2]);
            if (added > 0) { events++; games += added; }
            return true;
        }
    }

    /** MCC 3 style: {index|uuid: sum of coins / (boost * nerf)} from payments that carry the factors. */
    static Map<String, Double> unboostedFromPayments(List<?> pays) {
        Map<String, Double> out = new HashMap<>();
        for (Object o : pays) {
            if (!(o instanceof Map<?, ?> p)) continue;
            double f = num(p.get("boost"), 1.0) * num(p.get("nerf"), 1.0);
            if (!(f > 0)) f = 1.0;
            out.merge((int) num(p.get("game"), -1) + "|" + str(p.get("uuid")), num(p.get("coins"), 0) / f, Double::sum);
        }
        return out;
    }

    /**
     * MCC 1-2 (no factor recorded): {index|team: factor} of the short-team boost, measured. Port of
     * tools/mcc_elo/elo.py short_team_boosts: payments with a fixed amount for everyone are compared with the usual
     * (most common) amount for that reason; a team paid ~1.33x or more was boosted, snapped to 4/3, 2 or 4.
     */
    static Map<String, Double> shortTeamBoosts(List<?> pays) {
        Map<String, List<Double>> amts = new LinkedHashMap<>();
        for (Object o : pays) {
            if (!(o instanceof Map<?, ?> p)) continue;
            amts.computeIfAbsent((int) num(p.get("game"), -1) + "|" + str(p.get("reason")), k -> new ArrayList<>()).add(num(p.get("coins"), 0));
        }
        Map<String, Double> base = new HashMap<>();
        for (Map.Entry<String, List<Double>> e : amts.entrySet()) {
            if (e.getValue().size() < 5) continue;
            double m = mode(e.getValue());
            if (m > 0) base.put(e.getKey(), m);
        }
        Map<String, List<Double>> ratios = new LinkedHashMap<>();
        for (Object o : pays) {
            if (!(o instanceof Map<?, ?> p)) continue;
            int g = (int) num(p.get("game"), -1);
            Double b = base.get(g + "|" + str(p.get("reason")));
            if (b != null) ratios.computeIfAbsent(g + "|" + str(p.get("team")), k -> new ArrayList<>()).add(num(p.get("coins"), 0) / b);
        }
        Map<String, Double> out = new HashMap<>();
        for (Map.Entry<String, List<Double>> e : ratios.entrySet()) {
            if (e.getValue().size() < 8) continue;
            double m = median(e.getValue());
            if (m < 1.2) continue;
            double[] snap = m < 1.7 ? new double[]{4.0 / 3, 2.0, 4.0} : new double[]{2.0, 4.0};
            double best = snap[0];
            for (double s : snap) if (Math.abs(s - m) < Math.abs(best - m)) best = s;
            out.put(e.getKey(), best);
        }
        return out;
    }

    /** Most common value; ties go to the value seen first (as Python's statistics.mode). */
    static double mode(List<Double> v) {
        Map<Double, Integer> c = new LinkedHashMap<>();
        for (Double d : v) c.merge(d, 1, Integer::sum);
        double best = v.get(0); int n = -1;
        for (Map.Entry<Double, Integer> e : c.entrySet()) if (e.getValue() > n) { n = e.getValue(); best = e.getKey(); }
        return best;
    }

    static double median(List<Double> v) {
        List<Double> s = new ArrayList<>(v);
        s.sort(Double::compare);
        int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2.0;
    }

    static double average(Collection<Double> v) {
        double s = 0;
        for (double d : v) s += d;
        return v.isEmpty() ? 0 : s / v.size();
    }

    // ------------------------------------------------------------------ the verdict

    enum Kind { NONE, MOVING_UP, PERSONAL_BEST }

    /**
     * {@code shown}: this game's coins as the player saw them (raw coins at this game's multiplier); {@code average} /
     * {@code previousBest}: the history at this game's multiplier, rounded.
     */
    record Verdict(Kind kind, int shown, int average, int previousBest, int history) { }

    /**
     * MCC only says something positive: "Moving Up!" above the average, "Personal Best!" above every previous score.
     * Compared on the shown (rounded) numbers, so the message never reads "373, more than your average (373)".
     * @param rawNow this game's raw coins (multiplier included, no team boost / nerf)
     */
    static Verdict judge(List<Double> previousBase, int rawNow, double multiplier, int minHistory) {
        int n = previousBase == null ? 0 : previousBase.size();
        if (n < Math.max(1, minHistory) || rawNow <= 0) return new Verdict(Kind.NONE, rawNow, 0, 0, n);
        double mult = multiplier > 0 ? multiplier : 1.0;
        double best = Double.NEGATIVE_INFINITY;
        for (double d : previousBase) best = Math.max(best, d);
        int avg = (int) Math.round(average(previousBase) * mult);
        int pb = (int) Math.round(best * mult);
        Kind k = rawNow > pb ? Kind.PERSONAL_BEST : rawNow > avg ? Kind.MOVING_UP : Kind.NONE;
        return new Verdict(k, rawNow, avg, pb, n);
    }

    static String title(Kind k) {
        return k == Kind.PERSONAL_BEST ? "Personal Best!" : k == Kind.MOVING_UP ? "Moving Up!" : "";
    }

    /**
     * The grey text as two sentences (MCC breaks after the game name):
     * "You scored 373¤ in this game of Railroad Rush," / "that's more than your average! (354¤)".
     */
    static String[] sentences(Verdict v, String gameName) {
        String first = "You scored " + v.shown() + COIN + " in this game of " + gameName + ",";
        String second = v.kind() == Kind.PERSONAL_BEST
                ? "that's your best ever! (previous best " + v.previousBest() + COIN + ")"
                : "that's more than your average! (" + v.average() + COIN + ")";
        return new String[]{first, second};
    }

    /** Body lines: each sentence on its own line, word-wrapped to {@code maxPx} (chat is 320 px wide by default). */
    static List<String> bodyLines(Verdict v, String gameName, int maxPx, ToIntFunction<String> width) {
        List<String> out = new ArrayList<>();
        for (String s : sentences(v, gameName)) out.addAll(wrap(s, maxPx, width));
        return out;
    }

    /** Greedy word wrap on spaces; a single word wider than the line stays whole. */
    static List<String> wrap(String text, int maxPx, ToIntFunction<String> width) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String w : text.split(" ")) {
            String cand = line.length() == 0 ? w : line + " " + w;
            if (line.length() > 0 && width.applyAsInt(cand) > maxPx) { out.add(line.toString()); line = new StringBuilder(w); }
            else { line.setLength(0); line.append(cand); }
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    // ------------------------------------------------------------------ parsing helpers

    private static String str(Object o) { return o == null ? "" : String.valueOf(o); }

    private static double num(Object o, double def) {
        if (o instanceof Number n) return n.doubleValue();
        if (o instanceof String s) { try { return Double.parseDouble(s.trim()); } catch (NumberFormatException ignored) { } }
        return def;
    }

    private static Map<?, ?> map(Object o) { return o instanceof Map<?, ?> m ? m : Map.of(); }
}
