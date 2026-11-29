package com.mcm.games.skybattle.loot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

/**
 * Exact odds of every Sky Battle chest table, pure Java. For each table it lists every item that can appear with its
 * chance to be in a chest, its amount range and average (given that it appears) and the rule that produces it.
 * Chances are computed by enumerating the real roll rules of {@link Loot} (weights, picks without repeats, chained
 * chances); the mid-island bag (dealt across chests) is simulated with the real dealer instead.
 */
public final class LootOdds {
    private LootOdds() {}

    /** One possible item of a chest. {@code chance}: probability it is in a given chest (0..1). */
    public record Line(String id, Map<String, Integer> enchants, String potion, double wear,
                       double chance, int min, int max, double avg, List<String> notes) {
        public boolean guaranteed() { return chance > 0.99999; }
    }

    /** One loot table's catalogue: summary lines of its roll rules and every possible item. */
    public record Section(String table, String title, List<String> summary, List<Line> lines) {}

    static final long MID_SEED = 20261129L;
    static final int MID_DEALS = 20000;

    // ------------------------------------------------------------------ public entry points

    /** The sections shown in one chest of table id {@code tableId} (mid needs the chest and team count). */
    public static List<Section> forChest(String tableId, int midChests, int teams) {
        List<Section> out = new ArrayList<>();
        switch (tableId) {
            case "mid" -> out.add(mid(midChests, teams));
            case "dungeon_random" -> {
                for (String r : new String[]{"jungle", "fortress", "ice", "trial"}) out.add(of(Loot.TABLES.get("dungeon_" + r)));
            }
            case "treasure_desert" -> {
                out.add(of(Loot.TABLES.get("treasure_desert")));
                out.add(of(Loot.TABLES.get("dig_site")));
            }
            default -> {
                Loot.Table t = Loot.TABLES.get(tableId);
                if (t != null) out.add(of(t));
            }
        }
        return out;
    }

    /** Analytic catalogue of a plain table. */
    public static Section of(Loot.Table t) {
        Map<String, Acc> acc = new LinkedHashMap<>();
        List<String> summary = new ArrayList<>();
        summary.add(t.title());
        if (!t.fixed().isEmpty()) summary.add(t.fixed().size() + " guaranteed stack" + (t.fixed().size() == 1 ? "" : "s"));
        for (Loot.Spec sp : t.fixed()) {
            Acc a = acc.computeIfAbsent(key(sp), k -> new Acc(sp));
            a.addSource(1, (sp.min() + sp.max()) / 2.0, sp.min(), sp.max(), "Guaranteed" + (sp.min() == sp.max() ? "" : " (amount rolled)"));
        }
        for (Loot.Category c : t.categories()) {
            summary.add(c.name() + ": " + rule(c));
            addCategory(acc, c);
        }
        return new Section(t.id(), t.title(), summary, lines(acc));
    }

    /**
     * Mid island: the island's bag is dealt across {@code chests} chests (simulated with the real dealer, 20000 deals,
     * fixed seed), plus the per-chest categories (exact).
     */
    public static Section mid(int chests, int teams) {
        Map<String, Acc> acc = new LinkedHashMap<>();
        Set<String> perChestIds = new java.util.HashSet<>();
        for (Loot.Category c : Loot.MID_PER_CHEST) for (Loot.Entry e : c.entries()) for (Loot.Spec sp : e.specs()) perChestIds.add(sp.id());

        // bag items: simulation of the real dealer
        Map<String, Integer> bagTotal = new TreeMap<>();
        for (Loot.Stack s : Loot.midBag(teams, new Random(1))) bagTotal.merge(s.id(), s.amount(), Integer::sum);
        Random r = new Random(MID_SEED);
        Map<String, int[]> seen = new LinkedHashMap<>();   // id -> {chests with it, amount sum, min, max}
        Map<String, Loot.Spec> sample = new HashMap<>();
        for (int g = 0; g < MID_DEALS; g++) {
            for (List<Loot.Stack> chest : Loot.dealMid(chests, teams, r)) {
                Map<String, Integer> sum = new HashMap<>();
                for (Loot.Stack st : chest) if (!perChestIds.contains(st.id())) {
                    sum.merge(st.id(), st.amount(), Integer::sum);
                    sample.putIfAbsent(st.id(), new Loot.Spec(st.id(), 1, 1, st.enchants(), st.potion(), st.wear()));
                }
                for (Map.Entry<String, Integer> e : sum.entrySet()) {
                    int[] a = seen.computeIfAbsent(e.getKey(), k -> new int[]{0, 0, Integer.MAX_VALUE, 0});
                    a[0]++; a[1] += e.getValue(); a[2] = Math.min(a[2], e.getValue()); a[3] = Math.max(a[3], e.getValue());
                }
            }
        }
        double chestSamples = MID_DEALS * (double) chests;
        for (Map.Entry<String, int[]> e : seen.entrySet()) {
            int[] a = e.getValue();
            Loot.Spec sp = sample.get(e.getKey());
            Acc ac = acc.computeIfAbsent(key(sp), k -> new Acc(sp));
            int total = bagTotal.getOrDefault(e.getKey(), 0);
            ac.addSource(a[0] / chestSamples, a[1] / chestSamples, a[2], a[3],
                    "Dealt from the island's bag: " + total + " in total across the " + chests + " chests (" + teams + " teams)");
        }
        List<String> summary = new ArrayList<>();
        summary.add("Mid island chests (" + chests + " chests, same table)");
        summary.add("Bag: armour, weapons, tools and arrows are dealt out across all " + chests + " chests ("
                + teams + " teams), at most one piece per armour slot in a chest");
        for (Loot.Category c : Loot.MID_PER_CHEST) {
            summary.add(c.name() + ": " + rule(c));
            addCategory(acc, c);
        }
        return new Section("mid", "Mid island chest", summary, lines(acc));
    }

    // ------------------------------------------------------------------ accumulation

    static String key(Loot.Spec s) { return s.id() + "|" + new TreeMap<>(s.enchants()) + "|" + s.potion() + "|" + s.wear(); }

    /** All the ways one item key can end up in a chest; sources are independent of each other. */
    static final class Acc {
        final Loot.Spec spec;
        double missAll = 1;        // probability that no source gives the item
        double expected = 0;       // expected total amount (unconditional)
        int minGuaranteed = 0, minAny = Integer.MAX_VALUE, maxSum = 0;
        boolean anyGuaranteed;
        final List<String> notes = new ArrayList<>();

        Acc(Loot.Spec spec) { this.spec = spec; }

        void addSource(double p, double expAmount, int min, int max, String note) {
            missAll *= (1 - p);
            expected += expAmount;
            if (p > 0.99999) { anyGuaranteed = true; minGuaranteed += min; }
            minAny = Math.min(minAny, min);
            maxSum += max;
            if (!notes.contains(note)) notes.add(note);
        }
    }

    static void addCategory(Map<String, Acc> acc, Loot.Category c) {
        Map<String, double[]> per = new LinkedHashMap<>();    // key -> {p, expected, min, max}
        Map<String, Loot.Spec> specOf = new LinkedHashMap<>();
        double[] pn = new double[c.maxPicks() + 1];
        if (c.chance() < 1) {
            double reach = 1;
            for (int n = 0; n <= c.maxPicks(); n++) {
                if (n < c.maxPicks()) { pn[n] = reach * (1 - c.chance()); reach *= c.chance(); } else pn[n] = reach;
            }
        } else {
            int span = c.maxPicks() - c.minPicks() + 1;
            for (int n = c.minPicks(); n <= c.maxPicks(); n++) pn[n] = 1.0 / span;
        }
        for (int n = 0; n <= c.maxPicks(); n++) {
            if (pn[n] <= 0) continue;
            walk(c.entries(), n, pn[n], new ArrayList<>(), (prob, chosen) -> {
                Map<String, double[]> one = new HashMap<>();   // {avg, min, max}
                for (Loot.Entry e : chosen)
                    for (Loot.Spec sp : e.specs()) {
                        specOf.putIfAbsent(key(sp), sp);
                        double[] a = one.computeIfAbsent(key(sp), k -> new double[3]);
                        a[0] += (sp.min() + sp.max()) / 2.0; a[1] += sp.min(); a[2] += sp.max();
                    }
                for (Map.Entry<String, double[]> e : one.entrySet()) {
                    double[] t = per.computeIfAbsent(e.getKey(), k -> new double[]{0, 0, Double.MAX_VALUE, 0});
                    t[0] += prob;
                    t[1] += prob * e.getValue()[0];
                    t[2] = Math.min(t[2], e.getValue()[1]);
                    t[3] = Math.max(t[3], e.getValue()[2]);
                }
            });
        }
        int total = 0;
        for (Loot.Entry e : c.entries()) total += e.weight();
        for (Map.Entry<String, double[]> e : per.entrySet()) {
            Loot.Spec sp = specOf.get(e.getKey());
            Acc a = acc.computeIfAbsent(e.getKey(), k -> new Acc(sp));
            double[] t = e.getValue();
            a.addSource(t[0], t[1], (int) t[2], (int) t[3], noteFor(c, e.getKey(), total));
        }
    }

    interface Leaf { void leaf(double prob, List<Loot.Entry> chosen); }

    /** Enumerate {@code n} picks without replacement, weighted. */
    static void walk(List<Loot.Entry> left, int n, double prob, List<Loot.Entry> chosen, Leaf out) {
        if (n == 0 || left.isEmpty()) { out.leaf(prob, chosen); return; }
        int total = 0;
        for (Loot.Entry e : left) total += e.weight();
        if (total <= 0) { out.leaf(prob, chosen); return; }
        for (int i = 0; i < left.size(); i++) {
            Loot.Entry e = left.get(i);
            if (e.weight() <= 0) continue;
            List<Loot.Entry> rest = new ArrayList<>(left);
            rest.remove(i);
            List<Loot.Entry> ch = new ArrayList<>(chosen);
            ch.add(e);
            walk(rest, n - 1, prob * e.weight() / total, ch, out);
        }
    }

    static List<Line> lines(Map<String, Acc> acc) {
        List<Line> out = new ArrayList<>();
        for (Acc a : acc.values()) {
            double p = 1 - a.missAll;
            if (p < 1e-9) continue;
            int min = a.anyGuaranteed ? a.minGuaranteed : a.minAny;
            out.add(new Line(a.spec.id(), a.spec.enchants(), a.spec.potion(), a.spec.wear(), p, min, Math.max(min, a.maxSum),
                    a.expected / p, List.copyOf(a.notes)));
        }
        out.sort(Comparator.comparingDouble((Line l) -> -l.chance()));
        return out;
    }

    // ------------------------------------------------------------------ rule text

    /** Short plain-language rule of a category. */
    public static String rule(Loot.Category c) {
        if (c.chance() < 1) {
            String p = pct(c.chance());
            return c.maxPicks() > 1 ? p + "% chance, then " + p + "% again for each further pick (up to " + c.maxPicks() + ")" : p + "% chance of one pick";
        }
        if (c.entries().size() == 1 && c.minPicks() >= 1) return "always included";
        String n = c.minPicks() == c.maxPicks() ? String.valueOf(c.minPicks()) : c.minPicks() + "-" + c.maxPicks();
        return n + " weighted pick" + (c.maxPicks() == 1 ? "" : "s") + " of " + c.entries().size()
                + " options" + (c.maxPicks() > 1 ? ", no repeats" : "");
    }

    static String noteFor(Loot.Category c, String key, int totalWeight) {
        int w = 0;
        for (Loot.Entry e : c.entries()) for (Loot.Spec sp : e.specs()) if (key(sp).equals(key)) w += e.weight();
        if (c.chance() < 1) return c.name() + ": " + rule(c);
        return c.name() + ": " + rule(c) + (totalWeight > 0 && c.entries().size() > 1 ? ", this one has weight " + w + " of " + totalWeight : "");
    }

    /** Percent text without a useless decimal: 35, 12.5, 0.4. */
    public static String pct(double p) {
        double v = p * 100;
        if (v >= 99.95) return "100";
        if (Math.abs(v - Math.round(v)) < 0.05) return String.valueOf(Math.round(v));
        return String.format(java.util.Locale.ROOT, v < 1 ? "%.2f" : "%.1f", v);
    }
}
