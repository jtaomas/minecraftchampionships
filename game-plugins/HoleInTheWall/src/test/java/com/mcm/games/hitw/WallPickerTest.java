package com.mcm.games.hitw;

import junit.framework.TestCase;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * owner 2026-12-15: simulates many games of 3 rounds with the default curve and pool (no server) and checks the
 * wall-picking promises: the mean rating rises over a round, a 9-10 wall can open a round but rarely, no wall comes
 * twice in a row, and round 2 does not open with round 1's walls. Prints a rating histogram per time bucket (the table
 * in WALL_ALGORITHM.md comes from this output).
 *
 * Timing model: the first wall at 1 s, the next one as soon as the last is past the platform (single-wall mode, gap 0),
 * i.e. Wall.EXIT blocks at the curve's speed. Platform shrink and wall types are left out (they do not change the pick).
 */
public class WallPickerTest extends TestCase {
    private static final int GAMES = 2000;
    private static final int ROUNDS = 3;
    private static final double ROUND_SECONDS = 240;
    private static final int[] BUCKETS = {0, 30, 60, 90, 120, 150, 180, 240};

    private static List<WallPatterns.Pattern> pool() {
        List<WallPatterns.Pattern> out = new ArrayList<>();
        for (WallPatterns.Pattern p : WallPatterns.inSets(new HashSet<>(WallPatterns.DEFAULT_SETS)))
            if (WallPatterns.passableOnDeck(p)) out.add(p);
        return out;
    }

    private record Pick(int round, double sec, String name, double rating) {}

    /** One simulated game: every wall of every round. */
    private static List<Pick> game(long seed, List<WallPatterns.Pattern> pool, Map<String, Double> ratings, WallCurve curve) {
        WallPicker picker = new WallPicker(pool, ratings, 6, curve, new Random(seed));
        List<Pick> out = new ArrayList<>();
        for (int r = 0; r < ROUNDS; r++) {
            double t = 1.0;
            while (t < ROUND_SECONDS) {
                picker.setTime(t);
                WallPatterns.Pattern p = picker.next();
                picker.accept(p);
                out.add(new Pick(r, t, p.name(), picker.rating(p.name())));
                t += Wall.EXIT / curve.speed(t);
            }
        }
        return out;
    }

    private static int bucket(double sec) {
        for (int b = BUCKETS.length - 2; b >= 0; b--) if (sec >= BUCKETS[b]) return b;
        return 0;
    }

    public void testPoolAndRatings() {
        List<WallPatterns.Pattern> pool = pool();
        Map<String, Double> ratings = WallPicker.loadRatings();
        assertEquals("every wall of WallPatterns has a rating", WallPatterns.ALL.size(), ratings.size());
        assertTrue("no unrated wall in the pool", WallPicker.unrated(pool, ratings).isEmpty());
        for (WallPatterns.Pattern p : WallPatterns.ALL)
            assertEquals(p.name(), !p.name().equals("Classic D7"), WallPatterns.passableOnDeck(p));
        assertEquals("8 default sets minus Classic D7", 207, pool.size());
    }

    public void testSeededPickerIsReproducible() {
        List<WallPatterns.Pattern> pool = pool();
        Map<String, Double> ratings = WallPicker.loadRatings();
        List<Pick> a = game(42, pool, ratings, WallCurve.defaults());
        List<Pick> b = game(42, pool, ratings, WallCurve.defaults());
        assertEquals(a, b);
    }

    public void testCurveShape() {
        WallCurve c = WallCurve.defaults();
        assertEquals(3.3, c.speed(0), 1e-9);
        assertEquals(8.0, c.speed(180), 1e-9);
        assertTrue(c.speed(300) > c.speed(180));
        assertEquals(3.0, c.target(0), 1e-9);
        assertEquals(7.5, c.target(180), 1e-9);   // end-rating 8 minus speed relief 0.5
        assertEquals("Easy", c.name(0));
        assertEquals("Crazy Extreme", c.name(200));
    }

    public void testDistribution() {
        List<WallPatterns.Pattern> pool = pool();
        Map<String, Double> ratings = WallPicker.loadRatings();
        WallCurve curve = WallCurve.defaults();
        int nb = BUCKETS.length - 1;
        long[][] hist = new long[nb][11];
        long[] n = new long[nb];
        double[] sum = new double[nb];
        long backToBack = 0, sameOpener = 0, totalWalls = 0;
        double openerOverlap = 0, withinRoundRepeats = 0, roundCount = 0;
        for (int g = 0; g < GAMES; g++) {
            List<Pick> picks = game(1000L + g, pool, ratings, curve);
            totalWalls += picks.size();
            List<List<String>> byRound = new ArrayList<>();
            for (int r = 0; r < ROUNDS; r++) byRound.add(new ArrayList<>());
            for (int i = 0; i < picks.size(); i++) {
                Pick p = picks.get(i);
                if (i > 0 && picks.get(i - 1).name().equals(p.name())) backToBack++;
                int b = bucket(p.sec());
                hist[b][(int) Math.round(p.rating())]++;
                n[b]++;
                sum[b] += p.rating();
                byRound.get(p.round()).add(p.name());
            }
            for (int r = 1; r < ROUNDS; r++) {
                List<String> prev = byRound.get(r - 1), now = byRound.get(r);
                if (prev.get(0).equals(now.get(0))) sameOpener++;
                Set<String> a = new HashSet<>(prev.subList(0, 5));
                int ov = 0;
                for (String s : now.subList(0, 5)) if (a.contains(s)) ov++;
                openerOverlap += ov;
            }
            for (List<String> rw : byRound) {
                withinRoundRepeats += rw.size() - new HashSet<>(rw).size();
                roundCount++;
            }
        }

        // the table for WALL_ALGORITHM.md
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT, "%n%d games x %d rounds, %d walls in the pool, %.1f walls per %d s round%n",
                GAMES, ROUNDS, pool.size(), totalWalls / (double) (GAMES * ROUNDS), (int) ROUND_SECONDS));
        sb.append("| Time | Target | Speed | Mean | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 | 9-10 | 1-3 |\n");
        sb.append("|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|\n");
        double[] mean = new double[nb];
        for (int b = 0; b < nb; b++) {
            mean[b] = sum[b] / n[b];
            double mid = (BUCKETS[b] + BUCKETS[b + 1]) / 2.0;
            sb.append(String.format(Locale.ROOT, "| %d:%02d-%d:%02d | %.1f | %.1f | **%.2f** |", BUCKETS[b] / 60, BUCKETS[b] % 60,
                    BUCKETS[b + 1] / 60, BUCKETS[b + 1] % 60, curve.target(mid), curve.speed(mid), mean[b]));
            for (int r = 1; r <= 10; r++) sb.append(String.format(Locale.ROOT, " %.1f |", 100.0 * hist[b][r] / n[b]));
            sb.append(String.format(Locale.ROOT, " %.1f%% | %.1f%% |%n", 100.0 * (hist[b][9] + hist[b][10]) / n[b],
                    100.0 * (hist[b][1] + hist[b][2] + hist[b][3]) / n[b]));
        }
        sb.append(String.format(Locale.ROOT, "back-to-back repeats: %d; same opener as the round before: %.2f%%; "
                        + "shared walls among the first 5 of consecutive rounds: %.3f; repeats within a round: %.2f%n",
                backToBack, 100.0 * sameOpener / (GAMES * (ROUNDS - 1)), openerOverlap / (GAMES * (ROUNDS - 1)),
                withinRoundRepeats / roundCount));
        System.out.println(sb);

        // mean rating rises over the ramp
        for (int b = 1; b < nb - 1; b++) assertTrue("mean rises at bucket " + b, mean[b] > mean[b - 1] + 0.2);
        assertTrue("late walls much harder than early ones", mean[nb - 2] > mean[0] + 2.5);
        // early 9-10 walls: rare but possible
        double early910 = (double) (hist[0][9] + hist[0][10]) / n[0];
        assertTrue("early 9-10 walls happen: " + early910, early910 > 0.005);
        assertTrue("early 9-10 walls are rare: " + early910, early910 < 0.06);
        // late easy walls: rare but possible
        double late13 = (double) (hist[nb - 2][1] + hist[nb - 2][2] + hist[nb - 2][3]) / n[nb - 2];
        assertTrue("late 1-3 walls happen: " + late13, late13 > 0.002);
        assertTrue("late 1-3 walls are rare: " + late13, late13 < 0.06);
        // no back-to-back repeats; rounds open differently
        assertEquals(0, backToBack);
        assertTrue("round openers differ", sameOpener < 0.02 * GAMES * (ROUNDS - 1));
        assertTrue("first walls of consecutive rounds mostly differ", openerOverlap / (GAMES * (ROUNDS - 1)) < 0.5);
    }
}
