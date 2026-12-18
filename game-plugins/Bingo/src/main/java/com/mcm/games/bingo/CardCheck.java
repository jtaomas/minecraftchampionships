package com.mcm.games.bingo;

import org.bukkit.Material;
import org.bukkit.block.Biome;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Offline check (no server): for many random areas, plans the layout with a synthetic vanilla terrain (random oceans,
 * rivers and beaches), builds the env the game would use, generates Bingo and Lockout cards and verifies every card:
 * 25 distinct squares, all requirements met by the env, no two squares sharing a group, wood-only cap kept, tier mix
 * as configured (or filled from neighbouring tiers). Also checks every pool item is a real item, and prints an
 * estimate of how many squares a normal and a top team get in 10 minutes (see {@link #estimate}).
 *
 * <p>Run: {@code java -cp target/classes;<paper-api and deps> com.mcm.games.bingo.CardCheck [areas] [-Dmix=12,8,4,1] [md=<file>]}
 * ({@code md=<file>} writes the pool as markdown, the source of BINGO_ITEM_POOL.md).
 */
public final class CardCheck {

    /** Player-minutes of useful work a team of 4 gets in the 10-minute game (40 minus start-up, deaths, searching, mistakes). */
    static final double BUDGET_NORMAL = Double.parseDouble(System.getProperty("budgetNormal", "22")), BUDGET_TOP = Double.parseDouble(System.getProperty("budgetTop", "32")), BUDGET_PERFECT = 40;
    /** Cost of an item in player-minutes: [tier] without a resource gate, and the extra once its gate is open. */
    static final double[] COST_PLAIN = parse("0," + System.getProperty("costPlain", "1.0,2.2,4.0,6.5"));
    static final double[] COST_GATED = parse("0," + System.getProperty("costGated", "1.0,1.2,2.2,4.0"));
    /** One-off trips, in player-minutes: cave (find an entrance, mine and smelt iron), deep ores, diamonds, a village, a lush/dripstone cave. */
    static final double[] GATE_COST = parse(System.getProperty("gates", "5,3.5,3.5,3,3.5"));

    private static double[] parse(String s) {
        String[] p = s.split(",");
        double[] d = new double[p.length];
        for (int i = 0; i < d.length; i++) d[i] = Double.parseDouble(p[i]);
        return d;
    }

    public static void main(String[] args) throws IOException {
        int areas = 500;
        String md = null;
        for (String a : args) {
            if (a.startsWith("md=")) md = a.substring(3);
            else areas = Integer.parseInt(a);
        }
        Settings cfg = new Settings();
        String mixProp = System.getProperty("mix");
        if (mixProp != null) {
            String[] p = mixProp.split(",");
            cfg.bingoMix = new int[]{0, Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])};
        }
        if (md != null) { writeMarkdown(Path.of(md), cfg); }
        int failures = 0, cards = 0;
        int[] poolTier = new int[5], poolBase = new int[5];
        for (BingoItem it : BingoItem.POOL) {
            poolBase[it.baseTier]++;
            // Material.isItem() needs a running server's registry; block-only materials are caught by name instead.
            for (Material m : it.accepted) if (m.isLegacy() || m.name().startsWith("POTTED_") || m.name().endsWith("_WALL_SIGN")
                    || m.name().endsWith("_WALL_BANNER") || m.name().equals("KELP_PLANT")) { System.out.println("NOT AN ITEM: " + m); failures++; }
        }
        Set<String> seen = new HashSet<>();
        for (BingoItem it : BingoItem.POOL) if (!seen.add(it.key())) { System.out.println("DUPLICATE: " + it.key()); failures++; }
        System.out.printf("Pool: %d items (listed easy %d, medium %d, hard %d, very hard %d; %d biome-dependent), wood-only %d%n", BingoItem.POOL.size(),
                poolBase[1], poolBase[2], poolBase[3], poolBase[4], BingoItem.POOL.stream().filter(i -> i.dyn).count(),
                BingoItem.POOL.stream().filter(i -> i.woodOnly).count());
        System.out.println("Card mix (easy, medium, hard, very hard): " + Arrays.toString(Arrays.copyOfRange(cfg.bingoMix, 1, 5)));

        Random master = new Random(12345);
        long bingoPts = 0, lockPts = 0;
        int[] mixSeen = new int[5];
        Map<Integer, Integer> biomeCountHist = new TreeMap<>();
        Map<String, Integer> siteHist = new TreeMap<>();
        Map<Material, Integer> itemHist = new HashMap<>();
        int easyShort = 0, nearAreas = 0;
        double nearSum = 0;
        Est normal = new Est(), top = new Est(), perfect = new Est();
        int bingoCards = 0;
        long preSum = 0, sitesSum = 0; int preMax = 0, structSquares = 0, chalSquares = 0, rawSquares = 0, qtySquares = 0;
        for (int a = 0; a < areas; a++) {
            long seed = master.nextLong();
            AreaLayout.Sampler fake = fakeTerrain(seed, master.nextInt(4));
            AreaLayout l = AreaLayout.plan(1 + a, (1 + a) * BingoWorld.AREA_SPACING, 0, BingoWorld.BORDER / 2, seed, fake, true);
            Set<Biome> surfaces = EnumSet.noneOf(Biome.class);
            for (Biome b : l.biomes) if (!AreaLayout.isWater(b) && b != Biome.LUSH_CAVES && b != Biome.DRIPSTONE_CAVES) surfaces.add(b);
            biomeCountHist.merge(surfaces.size(), 1, Integer::sum);
            if (!l.nearBiomes.isEmpty()) { nearAreas++; nearSum += l.nearBiomes.size(); }
            if (!l.biomes.containsAll(l.nearBiomes)) { System.out.println("NEAR NOT PRESENT: " + l.describe()); failures++; }
            if (Math.abs(l.cx - (1 + a) * BingoWorld.AREA_SPACING) > 520 || Math.abs(l.cz) > 520) {
                System.out.println("CENTRE TOO FAR: " + l.describe()); failures++;
            }
            if (AreaLayout.isWater(fake.biome(l.cx, 64, l.cz))) { System.out.println("START IN WATER: " + l.describe()); failures++; }
            Set<String> structures = new LinkedHashSet<>(Env.ALWAYS_STRUCTURES);
            for (AreaLayout.Site s : l.sites) {
                structures.add(s.kind());
                siteHist.merge(s.kind(), 1, Integer::sum);
                if (Math.abs(s.x() - l.cx) + 16 * s.chunkRadius() > l.half || Math.abs(s.z() - l.cz) + 16 * s.chunkRadius() > l.half) {
                    System.out.println("SITE OUTSIDE BORDER: " + s + " in " + l.describe()); failures++;
                }
            }
            Env env = Env.assumingRuntime(l.biomes, structures, l.nearBiomes);   // runtime checks (mobs, bells) assumed to pass
            int pre = AreaLayout.preloadKeys(l).size();
            preSum += pre; preMax = Math.max(preMax, pre); sitesSum += l.sites.size();
            for (int k = 0; k < 4; k++) {
                boolean lock = (k & 1) == 1;
                int[] mix = lock ? cfg.lockoutMix : cfg.bingoMix;
                List<BingoItem> card = BingoItem.generateCard(new Random(seed + k), env, mix,
                        new BingoItem.Rules(cfg.challenges, cfg.woodCap, cfg.rawCap, cfg.structureCap, cfg.quantityCap), Set.of());
                for (BingoItem it : card) { if (it.isChallenge()) chalSquares++; else if (it.raw) rawSquares++; if (it.amount > 1) qtySquares++; }
                cards++;
                String err = verify(card, env, mix, cfg.woodCap);
                if (err != null) { failures++; System.out.println("BAD CARD (" + err + ") env " + env); }
                int pts = 0;
                int[] tc = new int[5];
                for (BingoItem it : card) {
                    for (Set<String> nd : it.needs) if (nd.stream().anyMatch(t -> t.startsWith("s:"))) { structSquares++; break; }
                    pts += lock ? cfg.lockoutTierPoints[it.tier] : cfg.bingoTierPoints[it.tier];
                    mixSeen[it.tier]++;
                    tc[it.tier]++;
                    itemHist.merge(it.icon, 1, Integer::sum);
                }
                if (lock) lockPts += pts; else {
                    bingoPts += pts;
                    if (tc[1] < mix[1]) easyShort++;
                    bingoCards++;
                    normal.add(card, BUDGET_NORMAL, new Random(seed ^ 77));
                    top.add(card, BUDGET_TOP, new Random(seed ^ 78));
                    perfect.add(card, BUDGET_PERFECT, new Random(seed ^ 79));
                }
            }
            if (a < 3) System.out.println(l.describe());
        }
        int half = cards / 2;
        System.out.printf("Areas %d, cards %d, failures %d%n", areas, cards, failures);
        System.out.printf("Surface biomes present per area: %s; near biomes per area %.1f%n", biomeCountHist, nearSum / Math.max(1, nearAreas));
        System.out.printf("Structure sites planned: %s (of %d areas)%n", siteHist, areas);
        System.out.printf("Squares that need a structure: %.1f per card%n", structSquares / (double) cards);
        System.out.printf("Per card: challenges %.1f, raw items %.1f, quantity squares %.1f%n", chalSquares / (double) cards,
                rawSquares / (double) cards, qtySquares / (double) cards);
        System.out.printf("Sites per area %.1f; chunks a game must load before it starts: mean %.0f, max %d%n", sitesSum / (double) areas, preSum / (double) areas, preMax);
        System.out.printf("Average full-card value: Bingo %.1f (all first finds), Lockout %.1f (all claims)%n",
                bingoPts / (double) half, lockPts / (double) half);
        System.out.printf("Tier mix over all cards (resolved for the area): easy %d, medium %d, hard %d, very hard %d%n", mixSeen[1], mixSeen[2], mixSeen[3], mixSeen[4]);
        System.out.printf("Bingo cards with fewer easy squares than asked: %d of %d%n", easyShort, bingoCards);
        long never = BingoItem.POOL.stream().filter(i -> !itemHist.containsKey(i.icon)).count();
        System.out.printf("Pool items that never appeared: %d%n", never);
        BingoItem.POOL.stream().filter(i -> !itemHist.containsKey(i.icon)).forEach(i -> System.out.println("  never: " + i.name));
        System.out.println("Estimated squares in 10 minutes (perfect planning, 4 players in parallel, budget in useful player-minutes):");
        normal.print("  normal team (" + BUDGET_NORMAL + " pm)");
        top.print("  top team    (" + BUDGET_TOP + " pm)");
        perfect.print("  perfect     (" + BUDGET_PERFECT + " pm, all 40 player-minutes useful)");
        System.exit(failures == 0 ? 0 : 1);
    }

    /** Squares and lines a team gets for a budget; the budget varies log-normally (sigma 0.2) around the median. */
    static final class Est {
        final List<Integer> squares = new ArrayList<>();
        double lines, first4, atLeast20, is25;
        int n;
        void add(List<BingoItem> card, double median, Random rnd) {
            for (int q = 0; q < 9; q++) {
                double z = -1.28 + q * 0.32;                   // 10th to 90th percentile
                double budget = median * Math.exp(0.2 * z);
                boolean[] got = bestSet(card, budget);
                int c = 0;
                for (boolean b : got) if (b) c++;
                squares.add(c);
                int ln = 0;
                for (int[] line : BingoItem.LINES) { boolean all = true; for (int i : line) if (!got[i]) { all = false; break; } if (all) ln++; }
                lines += ln;
                if (c >= 20) atLeast20++;
                if (c == 25) is25++;
                n++;
            }
        }
        void print(String label) {
            List<Integer> s = new ArrayList<>(squares);
            Collections.sort(s);
            double mean = s.stream().mapToInt(i -> i).average().orElse(0);
            System.out.printf("%s: mean %.1f squares (p10 %d, p50 %d, p90 %d), %.1f lines, >=20 squares %.0f%%, full card %.1f%%%n",
                    label, mean, s.get(s.size() / 10), s.get(s.size() / 2), s.get(s.size() * 9 / 10), lines / n, 100 * atLeast20 / n, 100 * is25 / n);
        }
    }

    /** Cheapest-first greedy over every combination of resource gates; returns which card cells are obtained. */
    static boolean[] bestSet(List<BingoItem> card, double budget) {
        boolean[] best = new boolean[25];
        int bestN = -1;
        for (int mask = 0; mask < 32; mask++) {
            double left = budget;
            for (int b = 0; b < 5; b++) if ((mask >> b & 1) != 0) left -= GATE_COST[b];
            if (left < 0) continue;
            List<Integer> idx = new ArrayList<>();
            for (int i = 0; i < 25; i++) if ((card.get(i).gates() & ~mask) == 0) idx.add(i);
            idx.sort(Comparator.comparingDouble(i -> cost(card.get(i))));
            boolean[] got = new boolean[25];
            int n = 0;
            for (int i : idx) {
                double c = cost(card.get(i));
                if (c > left) break;
                left -= c;
                got[i] = true;
                n++;
            }
            if (n > bestN) { bestN = n; best = got; }
        }
        return best;
    }

    static double cost(BingoItem it) { return it.gates() == 0 ? COST_PLAIN[it.tier] : COST_GATED[it.tier]; }

    static void writeMarkdown(Path file, Settings cfg) throws IOException {
        StringBuilder sb = new StringBuilder();
        String[] names = {"", "Easy", "Medium", "Hard", "Very hard"};
        int[] counts = new int[5];
        for (BingoItem it : BingoItem.POOL) counts[it.baseTier]++;
        sb.append("# Bingo item pool (generated from the code)\n\n");
        sb.append("Source: `src/main/java/com/mcm/games/bingo/BingoItem.java`; regenerate with `CardCheck md=<file>`. ");
        sb.append(BingoItem.POOL.size()).append(" items. A card only uses items whose \"needs\" exist in that game's area (biomes / placed structures).\n\n");
        sb.append("Tier is what a team of 4 pooling items needs in 10 minutes (tiers set for Speed I and Efficiency II iron tools; since 2026-12-18 the kit is Efficiency III netherite tools and Saturation, and obsidian moved to hard). "
                + "Quantity squares are listed as e.g. \"3x Glass Bottle\". Challenge squares are in BingoItem.CHALLENGES (not listed here). ");
        sb.append("Items marked **near** are listed one tier lower: they are easy only when their biome lies within 220 blocks of the start, ");
        sb.append("and one tier harder otherwise (the card resolves this per area).\n\n");
        for (int t = 1; t <= 4; t++) {
            sb.append("## ").append(names[t]).append(" (").append(counts[t]).append(" items)\n\n| Item | Needs | Notes |\n|---|---|---|\n");
            for (BingoItem it : BingoItem.POOL) {
                if (it.baseTier != t) continue;
                String needs = it.needs.isEmpty() ? "anywhere" : it.hint;
                List<String> notes = new ArrayList<>();
                if (it.dyn) notes.add("near: easy, else +1 tier");
                if (it.woodOnly) notes.add("wood only");
                int g = it.gates();
                if ((g & BingoItem.G_DIAMOND) != 0) notes.add("diamonds");
                else if ((g & BingoItem.G_DEEP) != 0) notes.add("deep ore");
                else if ((g & BingoItem.G_CAVE) != 0) notes.add("cave");
                if ((g & BingoItem.G_VILLAGE) != 0) notes.add("village");
                sb.append("| ").append(it.name).append(" | ").append(needs).append(" | ").append(String.join(", ", notes)).append(" |\n");
            }
            sb.append('\n');
        }
        Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
    }

    static String verify(List<BingoItem> card, Env env, int[] mix, int woodCap) {
        if (card.size() != 25) return "size " + card.size();
        Set<Material> icons = new HashSet<>();
        for (BingoItem it : card) icons.add(it.icon);
        if (icons.size() != 25) return "duplicate squares";
        Set<String> groups = new HashSet<>();
        int wood = 0;
        int[] tiers = new int[5];
        for (BingoItem it : card) {
            if (!env.satisfies(it)) return "unsatisfiable " + it.name + " needs " + it.needs;
            for (String g : it.groups) if (!groups.add(g)) return "group clash " + g;
            if (it.woodOnly) wood++;
            tiers[it.tier]++;
            if (it.tier != it.tierIn(env)) return "tier not resolved for " + it.name;
        }
        if (wood > woodCap) return "wood " + wood;
        // A poor area may fall short of easy squares (filled from medium), never of hard ones beyond the asked count.
        if (tiers[3] + tiers[4] > mix[3] + mix[4]) return "too many hard items " + Arrays.toString(tiers);
        return null;
    }

    /** Synthetic vanilla: smooth noise decides ocean (deep/shallow), coast beaches and river valleys. */
    static AreaLayout.Sampler fakeTerrain(long seed, int wetness) {
        Random r = new Random(seed);
        double ox = r.nextDouble() * 10000, oz = r.nextDouble() * 10000, rx = r.nextDouble() * 10000, rz = r.nextDouble() * 10000;
        double oceanLevel = -0.75 + wetness * 0.2;
        return (x, y, z) -> {
            double c = smooth((x + ox) / 700.0, (z + oz) / 700.0);
            if (c < oceanLevel - 0.25) return Biome.DEEP_OCEAN;
            if (c < oceanLevel) return Biome.OCEAN;
            if (c < oceanLevel + 0.04) return Biome.BEACH;
            double w = smooth((x + rx) / 260.0, (z + rz) / 260.0);
            if (Math.abs(w) < 0.04) return Biome.RIVER;
            return Biome.PLAINS;
        };
    }

    private static double smooth(double x, double z) {
        return 0.6 * Math.sin(x * 1.7 + Math.cos(z * 1.3)) * Math.cos(z * 1.1 - Math.sin(x * 0.7)) + 0.4 * Math.sin((x + z) * 2.3);
    }
}
