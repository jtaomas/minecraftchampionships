package com.mcm.games.hitw;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * owner 2026-12-15: picks every wall from ONE pool (all enabled wall sets) by weighted chance instead of per-tier shuffle
 * bags. Each wall has a difficulty rating 1-10 (wall_ratings.yml, see WALL_RATINGS.md). The round's {@link WallCurve}
 * gives a target rating that rises over the round; a wall's weight is a bell (Gaussian) around that target plus a small
 * "long shot" weight every wall keeps, so a 9-10 wall can open a round (rarely) and an easy wall can still come late.
 * The wall just played never comes straight back, and a wall seen recently has its weight cut (fading out over
 * {@code repeatMemory} walls). One picker lives for the whole game, so round 2 does not open with round 1's walls.
 * No Bukkit here: the unit test drives it with a seeded Random.
 */
final class WallPicker implements WallPatterns.Source {
    private final List<WallPatterns.Pattern> pool;
    private final double[] rating;
    private final Map<String, Integer> index = new HashMap<>();
    private final WallCurve curve;
    private final Random rnd;
    /** Accept number of the last time each wall was played (-1 = not yet this game). */
    private final long[] lastSeen;
    private long accepted;
    private int last = -1;
    private double target;
    private final double[] w;

    WallPicker(List<WallPatterns.Pattern> pool, Map<String, Double> ratings, double unratedRating, WallCurve curve, Random rnd) {
        if (pool.isEmpty()) throw new IllegalArgumentException("empty wall pool");
        this.pool = List.copyOf(pool);
        this.curve = curve;
        this.rnd = rnd;
        this.rating = new double[this.pool.size()];
        this.lastSeen = new long[this.pool.size()];
        this.w = new double[this.pool.size()];
        for (int i = 0; i < this.pool.size(); i++) {
            WallPatterns.Pattern p = this.pool.get(i);
            Double r = ratings.get(key(p));
            rating[i] = r != null ? r : unratedRating;
            lastSeen[i] = -1;
            index.put(p.name(), i);
        }
        this.target = curve.target(0);
    }

    /** wall_ratings.yml key: "Classic E1" -> classic_e1, "Ice Palace D3" -> ice_palace_d3. */
    static String key(WallPatterns.Pattern p) {
        return p.name().toLowerCase(Locale.ROOT).replace(' ', '_');
    }

    /** Pool walls that have no rating (they get the default; the game logs a warning). */
    static List<String> unrated(Collection<WallPatterns.Pattern> pool, Map<String, Double> ratings) {
        List<String> out = new ArrayList<>();
        for (WallPatterns.Pattern p : pool) if (!ratings.containsKey(key(p))) out.add(p.name());
        return out;
    }

    /** Reads wall_ratings.yml from the jar ("  key: n" lines under "ratings:"); empty map if it is missing. */
    static Map<String, Double> loadRatings() {
        Map<String, Double> out = new HashMap<>();
        try (InputStream in = WallPicker.class.getResourceAsStream("/wall_ratings.yml")) {
            if (in == null) return out;
            BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            Pattern line = Pattern.compile("^\\s+([a-z0-9_]+):\\s*([0-9]+(?:\\.[0-9]+)?)\\s*(#.*)?$");
            boolean inRatings = false;
            for (String s; (s = br.readLine()) != null; ) {
                if (s.startsWith("ratings:")) { inRatings = true; continue; }
                if (!s.isEmpty() && !Character.isWhitespace(s.charAt(0)) && !s.startsWith("#")) inRatings = false;
                if (!inRatings) continue;
                Matcher m = line.matcher(s);
                if (m.matches()) out.put(m.group(1), Double.parseDouble(m.group(2)));
            }
        } catch (IOException | RuntimeException e) {
            return out;
        }
        return out;
    }

    /** Aim at the curve's target for this many seconds into the round (called before each launch). */
    void setTime(double sec) { target = curve.target(sec); }

    /** Aim at a rating directly (tests). */
    void setTarget(double t) { target = t; }

    double target() { return target; }

    double rating(String patternName) {
        Integer i = index.get(patternName);
        return i == null ? Double.NaN : rating[i];
    }

    @Override
    public int size() { return pool.size(); }

    /** Weight of wall i right now (0 for the wall just played). */
    double weight(int i) {
        if (i == last && pool.size() > 1) return 0;   // owner 2026-12-15: never the same wall twice in a row
        double d = rating[i] - target;
        double wt = Math.exp(-d * d / (2 * curve.spread * curve.spread)) + curve.longShot;
        if (lastSeen[i] >= 0) {
            long age = accepted - lastSeen[i];   // 1 = the wall just before this one
            if (age <= curve.repeatMemory) wt *= 1 - curve.repeatPenalty * (1 - (age - 1) / (double) curve.repeatMemory);
        }
        return Math.max(wt, 1e-9);
    }

    @Override
    public WallPatterns.Pattern next() {
        double total = 0;
        for (int i = 0; i < w.length; i++) { w[i] = weight(i); total += w[i]; }
        double x = rnd.nextDouble() * total;
        for (int i = 0; i < w.length; i++) {
            x -= w[i];
            if (x < 0 && w[i] > 0) return pool.get(i);
        }
        for (int i = w.length - 1; i >= 0; i--) if (w[i] > 0) return pool.get(i);
        return pool.get(0);
    }

    @Override
    public void accept(WallPatterns.Pattern p) {
        Integer i = index.get(p.name());
        if (i == null) return;
        accepted++;
        lastSeen[i] = accepted;
        last = i;
    }
}
