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
        return new Env(all, ALL_STRUCTURES, all);
    }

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
        Env env = new Env(List.of(Biome.PLAINS, Biome.FOREST), Env.ALWAYS_STRUCTURES, List.of(Biome.PLAINS));
        Set<String> banned = Set.of("kill_iron_golem", "trade_villager", "ring_bell", "shoot_target", "kill_pillager", "freeze",
                "break_ice", "dolphins_grace", "mining_fatigue", "darkness", "catch_axolotl", "kill_snow_golem", "travel_boat", "catch_fish");
        for (int seed = 0; seed < 300; seed++) {
            List<BingoItem> card = BingoItem.generateCard(new Random(seed), env, MIX, RULES, Set.of());
            check(card, env);
            for (BingoItem it : card) if (it.isChallenge()) assertFalse("needs a missing biome/structure: " + it.challenge, banned.contains(it.challenge));
        }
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
