package com.mcm.games.bingo;

import junit.framework.TestCase;
import org.bukkit.Material;
import org.bukkit.block.Biome;

import java.util.*;

/** Card generation (MCC 34+ mix: challenges, quantities, caps), quantity counting and challenge requirements. No server. */
public class BingoCardTest extends TestCase {

    static final int[] MIX = {0, 12, 7, 4, 2};
    static final BingoItem.Rules RULES = new BingoItem.Rules(10, 2, 3, 1, 2);
    static final List<String> ALL_STRUCTURES = List.of("village", "desert_pyramid", "jungle_pyramid", "swamp_hut", "igloo",
            "ocean_monument", "stronghold", "trial_chambers", "woodland_mansion", "ancient_city", "trail_ruins", "pillager_outpost",
            "ruined_portal", "buried_treasure", "mineshaft");

    static Env richEnv() {
        List<Biome> all = Arrays.asList(Biome.values());
        return Env.assumingRuntime(all, ALL_STRUCTURES, all);
    }

    /** Every runtime tag except {@code drop}. */
    static List<String> runtimeWithout(String... drop) {
        List<String> t = new ArrayList<>(BingoItem.RUNTIME_TAGS);
        t.removeAll(Arrays.asList(drop));
        return t;
    }

    static final Set<String> WOOD_CHALLENGES = Set.of("fill_composter", "boat_with_mate", "travel_boat", "strip_logs", "hoe_blocks",
            "tune_note_block", "hook_player", "fish_chicken", "catch_fish", "trade_villager", "bow_kill", "shoot_target", "armor_stand_full");

    public void testEveryChallengeIsDetected() {
        Set<String> ids = new HashSet<>();
        for (BingoItem c : BingoItem.CHALLENGES) {
            assertTrue("duplicate challenge " + c.challenge, ids.add(c.challenge));
            assertTrue("no detector for " + c.challenge, ChallengeTracker.HANDLED.contains(c.challenge));
            assertNotNull("no how-to for " + c.challenge, c.hint);
        }
        assertEquals(ChallengeTracker.HANDLED, ids);
        assertTrue("pool of about 40+", ids.size() >= 40);
    }

    public void testPoolKeysUnique() {
        Set<String> keys = new HashSet<>();
        for (BingoItem it : BingoItem.POOL) assertTrue("duplicate " + it.key(), keys.add(it.key()));
        for (BingoItem it : BingoItem.CHALLENGES) assertTrue("duplicate " + it.key(), keys.add(it.key()));
    }

    public void testQuantityCounting() {
        BingoItem bottles = find("3xGLASS_BOTTLE");
        assertEquals(3, bottles.amount);
        assertEquals("3x Glass Bottle", bottles.name);
        assertFalse(bottles.matches(Map.of(Material.GLASS_BOTTLE, 2)));
        assertTrue(bottles.matches(Map.of(Material.GLASS_BOTTLE, 3)));
        assertTrue(bottles.matches(Map.of(Material.GLASS_BOTTLE, 64)));
        assertFalse(bottles.matches(Map.of(Material.GLASS, 5)));
        // a variant square sums its variants; a plain square needs one
        BingoItem concrete = find("WHITE_CONCRETE_POWDER");
        assertTrue(concrete.matches(Map.of(Material.RED_CONCRETE, 1)));
        assertTrue(find("FURNACE").matches(Map.of(Material.FURNACE, 1)));
        // challenges are never completed from the inventory
        for (BingoItem c : BingoItem.CHALLENGES) assertFalse(c.matches(Map.of(c.icon, 64)));
    }

    public void testDistinctFlowers() {
        assertEquals(2, ChallengeTracker.distinctFlowers(Material.POPPY, Material.POPPY, Material.DANDELION, null, Material.DIRT));
        assertEquals(6, ChallengeTracker.distinctFlowers(Material.POPPY, Material.DANDELION, Material.AZURE_BLUET, Material.OXEYE_DAISY,
                Material.CORNFLOWER, Material.RED_TULIP, null, null, null));
    }

    public void testChallengeShare() {
        int[] cw = BingoItem.challengeShare(MIX, 10);
        assertEquals(10, cw[1] + cw[2] + cw[3] + cw[4]);
        assertEquals(5, cw[1]);   // 12/25 of 10 = 4.8
        assertEquals(0, BingoItem.challengeShare(MIX, 0)[1]);
    }

    public void testCardMixInRichArea() {
        Env env = richEnv();
        int challenges = 0, qty = 0, cards = 300;
        for (int seed = 0; seed < cards; seed++) {
            List<BingoItem> card = BingoItem.generateCard(new Random(seed), env, MIX, RULES, Set.of());
            check(card, env);
            int[] tiers = new int[5];
            int c = 0, raw = 0, struct = 0, q = 0, wood = 0;
            for (BingoItem it : card) {
                tiers[it.tier]++;
                if (it.isChallenge()) c++;
                else {
                    if (it.raw) raw++;
                    if (it.structureOnly()) struct++;
                    if (it.amount > 1) q++;
                    if (it.woodOnly) wood++;
                }
            }
            assertEquals("tier mix, seed " + seed, List.of(12, 7, 4, 2), List.of(tiers[1], tiers[2], tiers[3], tiers[4]));
            assertEquals("challenges, seed " + seed, 10, c);
            assertTrue("raw " + raw, raw <= 3);
            assertTrue("structure items " + struct, struct <= 1);
            assertTrue("quantity " + q, q <= 2);
            assertTrue("wood " + wood, wood <= 2);
            challenges += c;
            qty += q;
        }
        assertTrue("about 1-2 quantity squares per card, got " + qty / (double) cards, qty >= cards);
    }

    /** A bare area (plains + mineshafts only): every square must be obtainable there; no village/snow/ocean challenges. */
    public void testChallengesRespectArea() {
        Env env = Env.assumingRuntime(List.of(Biome.PLAINS, Biome.FOREST), Env.ALWAYS_STRUCTURES, List.of(Biome.PLAINS));
        Set<String> banned = Set.of("kill_iron_golem", "trade_villager", "ring_bell", "shoot_target", "kill_pillager", "freeze",
                "break_ice", "dolphins_grace", "mining_fatigue", "darkness", "catch_axolotl", "kill_snow_golem", "travel_boat", "catch_fish",
                "visit_biomes", "write_book", "light_portal", "fill_cauldron", "drink_water", "break_panes");
        for (int seed = 0; seed < 300; seed++) {
            List<BingoItem> card = BingoItem.generateCard(new Random(seed), env, MIX, RULES, Set.of());
            check(card, env);
            for (BingoItem it : card) if (it.isChallenge()) assertFalse("needs a missing biome/structure: " + it.challenge, banned.contains(it.challenge));
        }
    }

    // ---------------------------------------------------------------- requirement audit 2026-12-18

    /** No trees in the area: nothing that needs planks, sticks, slabs or a boat. */
    public void testNoTreesNoWoodChallenges() {
        List<Biome> bare = List.of(Biome.DESERT, Biome.BADLANDS, Biome.ERODED_BADLANDS, Biome.SNOWY_PLAINS, Biome.ICE_SPIKES,
                Biome.RIVER, Biome.BEACH, Biome.WARM_OCEAN, Biome.LUSH_CAVES, Biome.DRIPSTONE_CAVES);
        Env env = Env.assumingRuntime(bare, ALL_STRUCTURES, bare);
        for (String id : WOOD_CHALLENGES) assertFalse(id + " drawable without trees", env.satisfies(BingoItem.challenge(id)));
        for (int seed = 0; seed < 300; seed++) {
            for (BingoItem it : BingoItem.generateCard(new Random(seed), env, MIX, RULES, Set.of())) {
                if (it.isChallenge()) assertFalse("needs wood: " + it.challenge, WOOD_CHALLENGES.contains(it.challenge));
            }
        }
        // one tree biome is enough
        List<Biome> withForest = new ArrayList<>(bare);
        withForest.add(Biome.FOREST);
        Env treed = Env.assumingRuntime(withForest, ALL_STRUCTURES, withForest);
        assertTrue(treed.satisfies(BingoItem.challenge("strip_logs")));
    }

    /** "Visit 5 biomes" needs at least 5 biomes in the area (cave biomes count). */
    public void testVisitBiomesNeedsFiveBiomes() {
        BingoItem visit = BingoItem.challenge("visit_biomes");
        List<Biome> four = List.of(Biome.PLAINS, Biome.FOREST, Biome.RIVER, Biome.LUSH_CAVES);
        Env small = Env.assumingRuntime(four, ALL_STRUCTURES, four);
        assertFalse(small.satisfies(visit));
        for (int seed = 0; seed < 300; seed++) {
            for (BingoItem it : BingoItem.generateCard(new Random(seed), small, MIX, RULES, Set.of())) assertFalse("visit_biomes".equals(it.challenge));
        }
        List<Biome> five = new ArrayList<>(four);
        five.add(Biome.DESERT);
        assertTrue(Env.assumingRuntime(five, ALL_STRUCTURES, five).satisfies(visit));
    }

    /** No outpost: no "Kill a Pillager"; an outpost without pillagers that can't be spawned: neither. */
    public void testPillagerNeedsOutpostAndPillagers() {
        BingoItem kill = BingoItem.challenge("kill_pillager");
        List<Biome> all = Arrays.asList(Biome.values());
        List<String> noOutpost = new ArrayList<>(ALL_STRUCTURES);
        noOutpost.remove("pillager_outpost");
        Env env = Env.assumingRuntime(all, noOutpost, all);
        assertFalse(env.satisfies(kill));
        for (int seed = 0; seed < 300; seed++) {
            for (BingoItem it : BingoItem.generateCard(new Random(seed), env, MIX, RULES, Set.of())) assertFalse("kill_pillager".equals(it.challenge));
        }
        assertFalse(new Env(all, ALL_STRUCTURES, all, runtimeWithout("m:pillager")).satisfies(kill));
        assertTrue(new Env(all, ALL_STRUCTURES, all, BingoItem.RUNTIME_TAGS).satisfies(kill));
    }

    /** Every runtime tag a challenge requires on its own really gates it (removing the tag makes the challenge undrawable). */
    public void testRuntimeTagsGate() {
        List<Biome> all = Arrays.asList(Biome.values());
        for (BingoItem c : BingoItem.CHALLENGES) {
            for (Set<String> need : c.needs) {
                if (need.size() != 1) continue;
                String t = need.iterator().next();
                if (!BingoItem.RUNTIME_TAGS.contains(t)) continue;
                assertFalse(c.challenge + " without " + t, new Env(all, ALL_STRUCTURES, all, runtimeWithout(t)).satisfies(c));
            }
        }
        // poison: a cave spider spawner, a pufferfish ocean, or edible food
        BingoItem poison = BingoItem.challenge("get_poisoned");
        List<Biome> land = List.of(Biome.PLAINS, Biome.FOREST, Biome.RIVER, Biome.DESERT, Biome.TAIGA);
        assertFalse(new Env(land, ALL_STRUCTURES, land, runtimeWithout("r:cave_spider_spawner", "a:eat_effects")).satisfies(poison));
        assertTrue(new Env(land, ALL_STRUCTURES, land, List.of("r:cave_spider_spawner")).satisfies(poison));
        List<Biome> warm = new ArrayList<>(land);
        warm.add(Biome.WARM_OCEAN);
        assertTrue(new Env(warm, ALL_STRUCTURES, warm, List.of()).satisfies(poison));
        // solo sides: no boat with a teammate; a lone player: nobody to hook or share with
        assertFalse(new Env(all, ALL_STRUCTURES, all, runtimeWithout("a:teammates")).satisfies(BingoItem.challenge("boat_with_mate")));
        assertFalse(new Env(all, ALL_STRUCTURES, all, runtimeWithout("a:others")).satisfies(BingoItem.challenge("hook_player")));
        assertFalse(new Env(all, ALL_STRUCTURES, all, runtimeWithout("a:hostiles")).satisfies(BingoItem.challenge("slay_hostiles")));
    }

    /** Every mob tag has a spawn spec with a home; biome homes list biomes. */
    public void testEveryMobTagHasASpec() {
        for (String t : BingoItem.RUNTIME_TAGS) {
            if (!t.startsWith("m:")) continue;
            Guarantee.Spec s = Guarantee.spec(t);
            assertNotNull("no spawn spec for " + t, s);
            if (s.home() == Guarantee.Home.LAND || s.home() == Guarantee.Home.WATER) assertFalse("no biomes for " + t, s.biomes().isEmpty());
            assertTrue(s.spawnN() >= s.min());
        }
        for (Guarantee.Spec s : Guarantee.SPECS) assertTrue("spec not a runtime tag: " + s.tag(), BingoItem.RUNTIME_TAGS.contains(s.tag()));
    }

    /** What gets spawned after the draw: only mobs that are missing, and for an any-of requirement only if nothing else meets it. */
    public void testSpawnPlan() {
        BingoItem kill = BingoItem.challenge("kill_pillager");
        Set<String> spawnable = Set.of("m:pillager", "m:dolphin", "m:elder_guardian");
        assertEquals(Set.of("m:pillager"), Guarantee.spawnPlan(kill, Set.of("s:pillager_outpost"), spawnable));
        assertEquals(Set.of(), Guarantee.spawnPlan(kill, Set.of("s:pillager_outpost", "m:pillager"), spawnable));
        BingoItem effect = BingoItem.challenge("status_effect");
        assertEquals(Set.of(), Guarantee.spawnPlan(effect, Set.of("r:cave_spider_spawner"), spawnable));
        assertEquals(1, Guarantee.spawnPlan(effect, Set.of(), spawnable).size());
        assertEquals(Set.of("m:pillager"), Guarantee.mobTags(kill));
    }

    /** Disabled challenges (snow golem: pumpkins are not guaranteed) are never drawn. */
    public void testDisabledNeverDrawn() {
        assertTrue(BingoItem.challenge("kill_snow_golem").off);
        Env env = richEnv();
        for (int seed = 0; seed < 500; seed++) {
            for (BingoItem it : BingoItem.generateCard(new Random(seed), env, MIX, RULES, Set.of())) assertFalse(it.off);
        }
    }

    // ---------------------------------------------------------------- Nether (owner 2026-12-18)

    static List<BingoItem> netherItems() {
        List<BingoItem> out = new ArrayList<>();
        for (BingoItem it : BingoItem.POOL) if (it.groups.contains("nether")) out.add(it);
        return out;
    }

    /** Nether Quartz is very hard and needs the Bingo Nether plus a way to build a portal (water for obsidian, or a ruined portal). */
    public void testNetherQuartzRequirement() {
        BingoItem quartz = find("QUARTZ");
        assertEquals(4, quartz.tier);
        assertTrue(quartz.groups.contains("nether"));
        List<Biome> dry = List.of(Biome.DESERT, Biome.BADLANDS, Biome.SAVANNA);
        List<Biome> wet = List.of(Biome.DESERT, Biome.RIVER, Biome.PLAINS);
        assertFalse("no water, no ruined portal", new Env(dry, Env.ALWAYS_STRUCTURES, dry, List.of("a:nether")).satisfies(quartz));
        assertTrue("water", new Env(wet, Env.ALWAYS_STRUCTURES, wet, List.of("a:nether")).satisfies(quartz));
        assertTrue("ruined portal", new Env(dry, List.of("mineshaft", "ruined_portal"), dry, List.of("a:nether")).satisfies(quartz));
        assertFalse("Nether not created", new Env(wet, ALL_STRUCTURES, wet, List.of()).satisfies(quartz));
        for (int seed = 0; seed < 300; seed++) {
            for (BingoItem it : BingoItem.generateCard(new Random(seed), new Env(dry, Env.ALWAYS_STRUCTURES, dry, BingoItem.RUNTIME_TAGS), MIX, RULES, Set.of())) {
                assertFalse("Nether square without a way to build a portal", it.groups.contains("nether"));
            }
        }
    }

    /** At most one Nether square per card, and it does get drawn where it can be. */
    public void testAtMostOneNetherSquare() {
        assertTrue(netherItems().size() >= 1 && netherItems().size() <= 2);
        for (BingoItem it : netherItems()) assertEquals(4, it.tier);
        Env env = richEnv();
        int withNether = 0;
        for (int seed = 0; seed < 1000; seed++) {
            int n = 0;
            for (BingoItem it : BingoItem.generateCard(new Random(seed), env, MIX, RULES, Set.of())) if (it.groups.contains("nether")) n++;
            assertTrue("two Nether squares, seed " + seed, n <= 1);
            if (n == 1) withNether++;
        }
        assertTrue("Nether square never drawn", withNether > 0);
    }

    // ---------------------------------------------------------------- one-shot test card (owner 2026-12-18)

    /** Rich area: 25 distinct challenges, no item squares, the risky ones first. */
    public void testTestCardRich() {
        Env env = richEnv();
        BingoItem.TestCard t = BingoItem.testCard(env, 25, new Random(1));
        assertEquals(25, t.card().size());
        assertEquals(25, t.challenges());
        Set<String> ids = new HashSet<>();
        for (BingoItem it : t.card()) {
            assertTrue("item square on a full test card: " + it.key(), it.isChallenge());
            assertTrue("duplicate " + it.challenge, ids.add(it.challenge));
            assertTrue(env.satisfies(it));
        }
        assertTrue(ids.containsAll(BingoItem.TEST_FIRST));
        for (String l : t.leftOut()) assertTrue(l, l.endsWith("[card full]"));
    }

    /** Poor area: only satisfied challenges, the rest easy items; every left-out challenge says what was missing. */
    public void testTestCardPoor() {
        List<Biome> bare = List.of(Biome.PLAINS, Biome.FOREST);
        Env env = new Env(bare, Env.ALWAYS_STRUCTURES, bare, List.of());
        BingoItem.TestCard t = BingoItem.testCard(env, 25, new Random(2));
        assertEquals(25, t.card().size());
        assertTrue("some challenges", t.challenges() > 0);
        assertTrue("some items", t.challenges() < 25);
        Set<String> keys = new HashSet<>();
        Set<Material> itemIcons = EnumSet.noneOf(Material.class);
        int items = 0;
        for (BingoItem it : t.card()) {
            assertTrue("duplicate " + it.key(), keys.add(it.key()));
            assertTrue("unsatisfiable " + it.key(), env.satisfies(it));
            if (!it.isChallenge()) { items++; assertEquals(1, it.amount); assertTrue(itemIcons.add(it.icon)); }
        }
        assertEquals(25 - t.challenges(), items);
        assertFalse(t.leftOut().isEmpty());
        for (String l : t.leftOut()) assertTrue(l, l.contains("[needs "));
        // the first challenges are the owner's risky list, in order, wherever the area allows them
        List<String> firsts = new ArrayList<>();
        for (String id : BingoItem.TEST_FIRST) if (env.satisfies(BingoItem.challenge(id))) firsts.add(id);
        for (int i = 0; i < firsts.size(); i++) assertEquals(firsts.get(i), t.card().get(i).challenge);
    }

    public void testRecentSquaresAvoided() {
        Env env = richEnv();
        List<BingoItem> first = BingoItem.generateCard(new Random(1), env, MIX, RULES, Set.of());
        Set<String> recent = new HashSet<>();
        for (BingoItem it : first) recent.add(it.key());
        List<BingoItem> second = BingoItem.generateCard(new Random(2), env, MIX, RULES, recent);
        int repeats = 0;
        for (BingoItem it : second) if (recent.contains(it.key())) repeats++;
        assertTrue("repeats " + repeats, repeats <= 3);
    }

    private static void check(List<BingoItem> card, Env env) {
        assertEquals(25, card.size());
        Set<String> keys = new HashSet<>(), groups = new HashSet<>();
        Set<Material> icons = EnumSet.noneOf(Material.class);
        for (BingoItem it : card) {
            assertTrue("duplicate " + it.key(), keys.add(it.key()));
            assertTrue("duplicate icon " + it.icon, icons.add(it.icon));
            assertTrue("unsatisfiable " + it.key(), env.satisfies(it));
            for (String g : it.groups) assertTrue("group clash " + g, groups.add(g));
        }
    }

    private static BingoItem find(String key) {
        for (BingoItem it : BingoItem.POOL) if (it.key().equals(key)) return it;
        throw new AssertionError("no " + key);
    }
}
