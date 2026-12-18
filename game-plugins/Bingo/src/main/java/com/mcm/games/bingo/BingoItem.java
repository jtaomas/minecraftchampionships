package com.mcm.games.bingo;

import org.bukkit.Material;
import org.bukkit.block.Biome;

import java.util.*;

import static org.bukkit.Material.*;
import static org.bukkit.block.Biome.*;

/**
 * One square on a bingo card: icon, accepted materials, difficulty tier (1 easy, 2 medium, 3 hard, 4 very hard),
 * exclusion groups (at most one item per group on a card, Fetchr-style categories), a pick weight, whether it can
 * be made from wood alone, and what the world must contain for it to be obtainable ({@link #needs}: every entry must
 * be met; an entry is met if the area has any one of its tags).
 *
 * <p>Pool: base list and groups from Fetchr (NeunEinser/bingo, MIT licence), tiers checked against
 * Extremelyd1/minecraft-bingo (GPL-3.0, reference only). See research/bingo_design.md.
 * Requirements are declared conservatively: only sources that certainly exist in the listed biomes or structures.
 * End items are excluded (End portals stay closed). The Nether is open since 2026-12-18 (each game has its own Nether,
 * mcc_bingo_nether): at most one Nether item per card (group "nether"), very hard, and only where a portal can be built
 * ({@link #NETHER_TRIP}). Mob spawning is on and time runs from sunrise, but a
 * 10-12 minute game ends around dusk, so surface-night-only sources (swamp slimes, phantoms) are not relied on;
 * cave mobs (zombies, skeletons, spiders, creepers, endermen) spawn in dark caves at any time of day, and slimes
 * spawn in slime chunks below y 40 at any time of day.
 *
 * <p>Since 2026-12-18 (MCC 34+ style, see MCC_COMPARE_2026-12-16.md) a square is either an <b>item</b> (optionally a
 * quantity, {@link #amount}) checked from the inventory, or a <b>challenge</b> ({@link #challenge} is its id) that
 * {@link ChallengeTracker} completes the moment the player does it. Challenges live in {@link #CHALLENGES}.
 */
public final class BingoItem {
    public static final String[] TIER_NAMES = {"", "Easy", "Medium", "Hard", "Very hard"};
    public static final String[] TIER_COLORS = {"", "§a", "§e", "§c", "§5"};

    public final Material icon;
    public Set<Material> accepted;
    public final int tier;
    public String name;
    public Set<String> groups = Set.of();
    public int weight = 1;
    public boolean woodOnly;
    public boolean anyVariant;
    public final List<Set<String>> needs = new ArrayList<>();
    /** Player/admin-facing name of each entry of {@link #needs} (same order), for logs and /bingo challenges. */
    final List<String> needNames = new ArrayList<>();
    /** Challenges only: never drawn (not guaranteed achievable); /bingo testcard can still put it on a card. */
    public boolean off;
    public String hint;
    /** True: one tier harder than {@link #tier} unless every requirement is met by a biome near the start. */
    public boolean dyn;
    /** The tier this item was listed at (the card square gets the tier resolved for its area, see {@link #resolved}). */
    public final int baseTier;
    /** Challenge id (see {@link ChallengeTracker}); null for an item square. */
    public final String challenge;
    /** Item squares: how many of the accepted items must be held at once (MCC "3x Glass Bottle"). */
    public int amount = 1;
    /** A raw gathered block, plant or mob drop (MCC keeps these to about 12 % of item squares; capped per card). */
    public boolean raw;

    private BingoItem(int tier, Material icon) {
        this.tier = tier;
        this.baseTier = tier;
        this.icon = icon;
        this.accepted = Set.of(icon);
        this.name = pretty(icon.name());
        this.challenge = null;
    }

    /** A challenge square. */
    private BingoItem(int tier, Material icon, String challenge, String name, String how) {
        this.tier = tier;
        this.baseTier = tier;
        this.icon = icon;
        this.accepted = Set.of();
        this.name = name;
        this.challenge = challenge;
        this.hint = how;
    }

    /** A copy of {@code o} for a card, at the tier {@code tier}. */
    private BingoItem(BingoItem o, int tier) {
        this.tier = tier;
        this.baseTier = o.baseTier;
        this.icon = o.icon;
        this.accepted = o.accepted;
        this.name = o.name;
        this.groups = o.groups;
        this.weight = o.weight;
        this.woodOnly = o.woodOnly;
        this.anyVariant = o.anyVariant;
        this.needs.addAll(o.needs);
        this.needNames.addAll(o.needNames);
        this.off = o.off;
        this.hint = o.hint;
        this.dyn = o.dyn;
        this.challenge = o.challenge;
        this.amount = o.amount;
        this.raw = o.raw;
    }

    public boolean isChallenge() { return challenge != null; }

    /** Name of requirement {@code i} of {@link #needs}. */
    public String needName(int i) { return i < needNames.size() ? needNames.get(i) : String.join("|", new TreeSet<>(needs.get(i))); }

    /** Unique id of this pool entry (recent-card memory, duplicate checks): material, "3x" quantity, or "c:" challenge. */
    public String key() {
        if (challenge != null) return "c:" + challenge;
        return amount > 1 ? amount + "x" + icon.name() : icon.name();
    }

    /** True if every requirement of this square is a structure (village, temple, ...): capped per card, as MCC has none. */
    public boolean structureOnly() {
        for (Set<String> need : needs) {
            boolean allS = !need.isEmpty();
            for (String t : need) if (!t.startsWith("s:")) { allS = false; break; }
            if (allS) return true;
        }
        return false;
    }

    /** The tier of this item in {@code env}: {@link #dyn} items are one tier harder when their biome is not near the start. */
    public int tierIn(Env env) {
        if (!dyn || env == null) return baseTier;
        for (Set<String> need : needs) if (!env.nearHas(need)) return Math.min(4, baseTier + 1);
        return baseTier;
    }

    /** Card copy at the tier this item has in {@code env}. */
    public BingoItem resolved(Env env) { return new BingoItem(this, tierIn(env)); }

    // Resource gates (one-off trips) used only by the offline estimate in CardCheck.
    public static final int G_CAVE = 1, G_DEEP = 2, G_DIAMOND = 4, G_VILLAGE = 8, G_LUSH = 16;

    public int gates() {
        int g = 0;
        for (String s : groups) {
            switch (s) {
                case "iron_a", "iron_b", "iron_c", "copper", "skeleton_drops", "spider", "zombie", "gunpowder", "bow", "mineshaft" -> g |= G_CAVE;
                case "deepslate", "redstone", "gold", "lapis", "gold_redstone", "compass", "piston" -> g |= G_CAVE | G_DEEP;
                case "diamond" -> g |= G_CAVE | G_DEEP | G_DIAMOND;
                case "village" -> g |= G_VILLAGE;
                case "lush_cave", "dripstone_cave" -> g |= G_LUSH;
                default -> { }
            }
        }
        return g;
    }

    /** Item squares: true if {@code held} (material to total count) has {@link #amount} of the accepted items. Challenges: never. */
    public boolean matches(Map<Material, Integer> held) {
        if (challenge != null) return false;
        int n = 0;
        for (Material m : accepted) {
            Integer c = held.get(m);
            if (c != null) n += c;
            if (n >= amount) return true;
        }
        return false;
    }

    static String pretty(String enumName) {
        StringBuilder sb = new StringBuilder();
        for (String w : enumName.toLowerCase(Locale.ROOT).split("_")) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            if (w.equals("of") || w.equals("the") || w.equals("a") || w.equals("on")) sb.append(w);
            else sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ fluent setup (static init only)

    private BingoItem g(String... gs) { groups = Set.of(gs); return this; }
    private BingoItem w(int weight) { this.weight = weight; return this; }
    private BingoItem wood() { woodOnly = true; return this; }
    private BingoItem dyn() { dyn = true; return this; }
    private BingoItem raw() { raw = true; return this; }
    /** A quantity square: {@code n} of the item at once (MCC "3x", "20x"). */
    private BingoItem qty(int n) { amount = n; name = n + "x " + name; return this; }
    /** Any colour of a dyed block family, e.g. family "CONCRETE_POWDER" or "GLAZED_TERRACOTTA". */
    private BingoItem anyColour(String... families) {
        List<Material> more = new ArrayList<>();
        for (String c : new String[]{"WHITE", "ORANGE", "MAGENTA", "LIGHT_BLUE", "YELLOW", "LIME", "PINK", "GRAY", "LIGHT_GRAY",
                "CYAN", "PURPLE", "BLUE", "BROWN", "GREEN", "RED", "BLACK"}) {
            for (String f : families) more.add(Material.valueOf(c + "_" + f));
        }
        return alt(more.toArray(new Material[0]));
    }
    private BingoItem n(String name) { this.name = name; return this; }
    private BingoItem need(Set<String> anyOf, String hint) {
        needs.add(anyOf);
        needNames.add(hint);
        if (this.hint == null) this.hint = hint;
        return this;
    }
    private BingoItem need(Req r) { return need(r.tags, r.hint); }
    private BingoItem alt(Material... more) {
        Set<Material> s = new LinkedHashSet<>(accepted);
        s.addAll(Arrays.asList(more));
        accepted = Collections.unmodifiableSet(s);
        anyVariant = true;
        return this;
    }

    /** A requirement: any one of these tags, with a short player-facing hint. */
    record Req(Set<String> tags, String hint) {
        Req or(Req other) {
            Set<String> t = new HashSet<>(tags);
            t.addAll(other.tags);
            return new Req(Set.copyOf(t), hint + " or " + other.hint);
        }
        Req named(String h) { return new Req(tags, h); }
    }

    static Req biomes(String hint, Biome... bs) {
        Set<String> t = new HashSet<>();
        for (Biome b : bs) t.add(Env.biomeTag(b));
        return new Req(Set.copyOf(t), hint);
    }

    static Req structure(String id, String hint) { return new Req(Set.of("s:" + id), hint); }

    // ------------------------------------------------------------------ requirement vocabulary

    static final Req OAK = biomes("Oak trees", FOREST, FLOWER_FOREST, PLAINS, SUNFLOWER_PLAINS, DARK_FOREST, SWAMP,
            SAVANNA, SAVANNA_PLATEAU, WOODED_BADLANDS, MEADOW, WINDSWEPT_HILLS, WINDSWEPT_FOREST);
    static final Req APPLE_TREES = biomes("Oak or dark oak trees", FOREST, FLOWER_FOREST, PLAINS, SUNFLOWER_PLAINS,
            DARK_FOREST, SWAMP, WOODED_BADLANDS, MEADOW, WINDSWEPT_FOREST);
    static final Req BIRCH = biomes("Birch trees", BIRCH_FOREST, OLD_GROWTH_BIRCH_FOREST, FOREST, FLOWER_FOREST, DARK_FOREST, MEADOW);
    static final Req SPRUCE = biomes("Spruce trees (taiga)", TAIGA, SNOWY_TAIGA, OLD_GROWTH_PINE_TAIGA, OLD_GROWTH_SPRUCE_TAIGA,
            GROVE, WINDSWEPT_HILLS, WINDSWEPT_FOREST, WINDSWEPT_GRAVELLY_HILLS);
    static final Req DARK_OAK = biomes("Dark Forest", DARK_FOREST);
    static final Req ACACIA = biomes("Savanna", SAVANNA, SAVANNA_PLATEAU, WINDSWEPT_SAVANNA);
    static final Req JUNGLE_B = biomes("Jungle", JUNGLE, SPARSE_JUNGLE, BAMBOO_JUNGLE);
    /** owner 2026-12-18: cocoa only grows on the big jungle trees of Jungle / Bamboo Jungle, never Sparse Jungle (nobody could find any). */
    static final Req COCOA_B = biomes("Jungle (not Sparse Jungle)", JUNGLE, BAMBOO_JUNGLE);
    static final Req BAMBOO_B = biomes("Jungle / Bamboo Jungle", JUNGLE, BAMBOO_JUNGLE);
    static final Req CHERRY = biomes("Cherry Grove", CHERRY_GROVE);
    static final Req MANGROVE = biomes("Mangrove Swamp", MANGROVE_SWAMP);
    static final Req SWAMP_B = biomes("Swamp", SWAMP);
    static final Req VINES = biomes("Jungle or swamp", JUNGLE, SPARSE_JUNGLE, BAMBOO_JUNGLE, SWAMP, MANGROVE_SWAMP);
    static final Req DESERT_B = biomes("Desert", DESERT);
    static final Req CACTUS_B = biomes("Desert or badlands", DESERT, BADLANDS, ERODED_BADLANDS, WOODED_BADLANDS);
    static final Req BADLANDS_B = biomes("Badlands", BADLANDS, ERODED_BADLANDS, WOODED_BADLANDS);
    static final Req SNOWY = biomes("Snowy biome", SNOWY_PLAINS, ICE_SPIKES, SNOWY_TAIGA, GROVE, SNOWY_SLOPES);
    static final Req POWDER = biomes("Grove (powder snow)", GROVE, SNOWY_SLOPES);
    static final Req BERRIES = biomes("Taiga (not snowy)", TAIGA, OLD_GROWTH_PINE_TAIGA, OLD_GROWTH_SPRUCE_TAIGA);
    static final Req FERNS = biomes("Taiga or jungle", TAIGA, SNOWY_TAIGA, OLD_GROWTH_PINE_TAIGA, OLD_GROWTH_SPRUCE_TAIGA,
            JUNGLE, SPARSE_JUNGLE, BAMBOO_JUNGLE);
    static final Req PLAINS_FLOWERS = biomes("Plains, meadow or flower forest", PLAINS, SUNFLOWER_PLAINS, FLOWER_FOREST, MEADOW);
    static final Req ALLIUM_B = biomes("Flower forest or meadow", FLOWER_FOREST, MEADOW);
    static final Req FLOWER_F = biomes("Flower Forest", FLOWER_FOREST);
    static final Req TALL_FLOWERS = biomes("Forest or flower forest", FOREST, FLOWER_FOREST);
    static final Req SUNFLOWER_B = biomes("Sunflower Plains", SUNFLOWER_PLAINS);
    static final Req FARM = biomes("Cows, sheep, pigs, chickens", PLAINS, SUNFLOWER_PLAINS, FOREST, FLOWER_FOREST, BIRCH_FOREST,
            DARK_FOREST, TAIGA, OLD_GROWTH_PINE_TAIGA, OLD_GROWTH_SPRUCE_TAIGA, SWAMP, SAVANNA, SAVANNA_PLATEAU,
            WINDSWEPT_HILLS, WINDSWEPT_FOREST);
    static final Req SHEEP = FARM.or(biomes("meadow", MEADOW));
    static final Req MILK = FARM.or(biomes("mooshrooms", MUSHROOM_FIELDS));
    static final Req RABBITS = biomes("Rabbits (desert, snow, taiga, meadow, cherry)", DESERT, SNOWY_PLAINS, ICE_SPIKES,
            FLOWER_FOREST, MEADOW, CHERRY_GROVE, TAIGA, SNOWY_TAIGA, GROVE, OLD_GROWTH_PINE_TAIGA, OLD_GROWTH_SPRUCE_TAIGA);
    static final Req ARMADILLO = biomes("Armadillos (savanna, badlands)", SAVANNA, SAVANNA_PLATEAU, WINDSWEPT_SAVANNA,
            BADLANDS, ERODED_BADLANDS, WOODED_BADLANDS);
    static final Biome[] OCEANS = {OCEAN, DEEP_OCEAN, COLD_OCEAN, DEEP_COLD_OCEAN, LUKEWARM_OCEAN, DEEP_LUKEWARM_OCEAN,
            WARM_OCEAN, FROZEN_OCEAN, DEEP_FROZEN_OCEAN};
    static final Req OCEAN_ANY = biomes("Ocean", OCEANS);
    static final Req RIVER_ANY = biomes("River", RIVER, FROZEN_RIVER);
    static final Req WATER = OCEAN_ANY.or(RIVER_ANY).or(biomes("swamp/beach water", SWAMP, MANGROVE_SWAMP, BEACH, SNOWY_BEACH));
    static final Req SQUID = OCEAN_ANY.or(RIVER_ANY);
    static final Req COD = biomes("Ocean (cod)", OCEAN, DEEP_OCEAN, COLD_OCEAN, DEEP_COLD_OCEAN, LUKEWARM_OCEAN, DEEP_LUKEWARM_OCEAN);
    static final Req SALMON = biomes("River or cold ocean", RIVER, FROZEN_RIVER, COLD_OCEAN, DEEP_COLD_OCEAN, FROZEN_OCEAN, DEEP_FROZEN_OCEAN);
    static final Req TROPICAL = biomes("Warm ocean or mangrove", WARM_OCEAN, LUKEWARM_OCEAN, DEEP_LUKEWARM_OCEAN, MANGROVE_SWAMP);
    static final Req PUFFER = biomes("Warm ocean", WARM_OCEAN, LUKEWARM_OCEAN, DEEP_LUKEWARM_OCEAN);
    static final Req KELP_B = biomes("Ocean (kelp)", OCEAN, DEEP_OCEAN, COLD_OCEAN, DEEP_COLD_OCEAN, LUKEWARM_OCEAN, DEEP_LUKEWARM_OCEAN);
    static final Req PICKLE = biomes("Warm Ocean", WARM_OCEAN);
    static final Req SAND = biomes("Sand (desert, beach, river)", DESERT, BEACH, SNOWY_BEACH, RIVER, OCEAN, DEEP_OCEAN,
            LUKEWARM_OCEAN, DEEP_LUKEWARM_OCEAN, WARM_OCEAN, COLD_OCEAN, DEEP_COLD_OCEAN);
    static final Req GLASS_SRC = SAND.or(BADLANDS_B);
    static final Req CLAY = WATER.or(biomes("lush caves", LUSH_CAVES));
    static final Req LUSH = biomes("Lush Caves", LUSH_CAVES);
    static final Req DRIP = biomes("Dripstone Caves", DRIPSTONE_CAVES);
    static final Req MUSHROOM_F = biomes("Mushroom Fields", MUSHROOM_FIELDS);
    static final Req VILLAGE = structure("village", "Village");
    static final Req EMERALD_SRC = VILLAGE.or(biomes("mountain biome", WINDSWEPT_HILLS, WINDSWEPT_GRAVELLY_HILLS,
            WINDSWEPT_FOREST, MEADOW, GROVE, CHERRY_GROVE, SNOWY_SLOPES, JAGGED_PEAKS, FROZEN_PEAKS, STONY_PEAKS));
    static final Req PYRAMID = structure("desert_pyramid", "Desert Temple");
    static final Req PORTAL = structure("ruined_portal", "Ruined Portal");
    static final Req TREASURE = structure("buried_treasure", "Buried Treasure");
    static final Req MINESHAFT = structure("mineshaft", "Mineshaft");
    static final Req OUTPOST = structure("pillager_outpost", "Pillager Outpost");
    static final Req JUNGLE_T = structure("jungle_pyramid", "Jungle Temple");
    static final Req HUT = structure("swamp_hut", "Witch Hut");
    static final Req IGLOO = structure("igloo", "Igloo");
    static final Req MONUMENT = structure("ocean_monument", "Ocean Monument");
    static final Req STRONGHOLD = structure("stronghold", "Stronghold");
    static final Req TRIAL = structure("trial_chambers", "Trial Chambers");
    static final Req MANSION = structure("woodland_mansion", "Woodland Mansion");
    static final Req CITY = structure("ancient_city", "Ancient City");
    static final Req TRAIL = structure("trail_ruins", "Trail Ruins");
    /** This game has its own Nether (mcc_bingo_nether was created; the game adds it at the draw). */
    static final Req NETHER_OPEN = new Req(Set.of("a:nether"), "The Bingo Nether is open");
    /**
     * A Nether portal can be built: water for obsidian (water on lava; lava is in every area's caves, the kit has a
     * netherite pickaxe) or a placed ruined portal to repair.
     */
    static final Req NETHER_TRIP = WATER.or(PORTAL).named("Water (obsidian from lava) or a Ruined Portal");

    // ------------------------------------------------------------------ pool

    public static final List<BingoItem> POOL = new ArrayList<>();

    private static BingoItem add(int tier, Material m) {
        BingoItem it = new BingoItem(tier, m);
        POOL.add(it);
        return it;
    }

    static {
        // Re-tiered 2026-12-01 from MCC 1 (9 teams; how many teams got each item and when the first did). Rubric:
        //   1 Easy: surface, wood/stone tools, about 1-3 min; most teams (7-9 of 9) get it.
        //   2 Medium: one detour (a cave for iron/copper/mob drops, water, a lush cave, a village, a 2nd smelt/craft
        //     chain, or a limited resource teams compete for); about 3-6 min; about half the teams.
        //   3 Hard: a deep resource (gold, redstone, diamond) or a long chain of several resources; 6+ min; 1-3 teams.
        //   4 Very hard: several hard steps at once (3+ diamonds, a gold block, 31 iron, a far structure).
        // Mob drops assume MobBoost (mobs spawn in daylight). Tiers are what a team of 4 (pooling items) needs in a 10-minute game with Speed I, Efficiency II iron tools and 64
        // steak. Easy: about a player-minute, no cave, no iron, a nearby biome. Medium: one trip (a cave for iron/copper/mob
        // drops, a far biome, water, a village). Hard: gold, redstone, diamonds, lapis, multi-step or multi-resource chains,
        // a far structure. Very hard: several of those at once. dyn(): easy only if the biome is within ~220 blocks of
        // the start, one tier up otherwise. See BINGO_ITEM_POOL.md.

        // ======================= tier 1: easy, anywhere
        add(1, SMOOTH_STONE).g("smooth");
        add(1, CRACKED_STONE_BRICKS).g("stone_bricks");
        add(2, POLISHED_GRANITE).g("pol_granite");
        add(2, POLISHED_DIORITE).g("pol_diorite");
        add(2, POLISHED_ANDESITE).g("pol_andesite");
        add(1, FLINT).g("flint").raw();
        add(1, FLETCHING_TABLE).g("flint");
        add(2, GRINDSTONE).g("grindstone");
        add(1, CHARCOAL).g("fuel");
        add(1, TORCH).g("fuel");
        add(1, CAMPFIRE).g("fuel");
        add(1, FURNACE).g("furnace");
        add(1, SMOKER).g("furnace");
        add(1, COARSE_DIRT).g("dirt");
        add(1, COBBLESTONE_WALL).g("cobble");
        // 2026-12-18, MCC-style crafted/processed squares (MCC_COMPARE_2026-12-16.md 2b: ~82 % of MCC item squares are crafted)
        add(1, CHISELED_STONE_BRICKS).g("stone_bricks");
        add(1, TORCH).g("fuel").qty(16).w(4);
        add(1, COOKED_PORKCHOP).g("pork").need(FARM).dyn();
        add(1, COOKED_MUTTON).g("mutton").need(SHEEP).dyn();
        add(1, COOKED_CHICKEN).g("chicken").need(FARM).dyn();
        add(1, GLASS_BOTTLE).g("sand").qty(3).w(4).need(GLASS_SRC).dyn();
        add(2, ARMOR_STAND).g("armor_stand");
        // wood-only crafts: at most a couple per card (owner: "about 10 items crafted from wood alone")
        add(1, CHISELED_BOOKSHELF).g("bookshelf").wood();
        add(1, COMPOSTER).g("composter").wood();
        add(1, LADDER).g("ladder").wood();
        add(1, BARREL).g("barrel").wood();

        // ======================= tier 1 near / tier 2 far: biome items (easy only if the biome is near the start)
        add(1, OAK_SAPLING).g("oak").need(OAK).dyn().raw();
        add(1, BIRCH_SAPLING).g("birch").need(BIRCH).dyn().raw();
        add(1, SPRUCE_SAPLING).g("taiga").need(SPRUCE).dyn().raw();
        add(1, DARK_OAK_SAPLING).g("dark_oak").need(DARK_OAK).dyn().raw();
        add(1, ACACIA_SAPLING).g("savanna").need(ACACIA).dyn().raw();
        add(1, JUNGLE_SAPLING).g("jungle").need(JUNGLE_B).dyn().raw();
        add(1, CHERRY_SAPLING).g("cherry_grove").need(CHERRY).dyn().raw();
        add(1, MANGROVE_PROPAGULE).g("mangrove").need(MANGROVE).dyn().raw();
        add(1, PINK_PETALS).g("cherry_grove").need(CHERRY).dyn().raw();
        add(2, SWEET_BERRIES).g("taiga").need(BERRIES).dyn().raw();
        add(1, COCOA_BEANS).g("jungle").need(COCOA_B).dyn().raw();
        add(1, BROWN_DYE).g("jungle").need(COCOA_B).dyn();
        add(1, MELON_SLICE).g("jungle").need(JUNGLE_B).dyn().raw();
        add(1, BAMBOO).g("bamboo").need(BAMBOO_B).dyn().raw();
        add(1, CACTUS).g("warm_biome").need(CACTUS_B).dyn().raw();
        add(1, GREEN_DYE).g("warm_biome").need(CACTUS_B).dyn();
        add(1, RED_SAND).g("badlands").need(BADLANDS_B).dyn().raw();
        add(1, ORANGE_TERRACOTTA).g("badlands").need(BADLANDS_B).dyn().raw();
        add(1, YELLOW_TERRACOTTA).g("badlands").need(BADLANDS_B).dyn().raw();
        add(1, RED_SANDSTONE).g("badlands").need(BADLANDS_B).dyn().raw();
        add(1, SNOWBALL).g("snowy_biomes").need(SNOWY).dyn().raw();
        add(1, SNOW_BLOCK).g("snowy_biomes").need(SNOWY).dyn().raw();
        add(1, SNOW).g("snowy_biomes").n("Snow (layer)").need(SNOWY).dyn().raw();
        add(1, BLUE_ORCHID).g("swamp").need(SWAMP_B).dyn().raw();
        add(1, LILY_PAD).g("swamp").need(SWAMP_B).dyn().raw();
        add(1, MANGROVE_ROOTS).g("mangrove").need(MANGROVE).dyn().raw();
        add(1, AZURE_BLUET).g("flower_white").need(PLAINS_FLOWERS).dyn().raw();
        add(1, OXEYE_DAISY).g("flower_white").need(PLAINS_FLOWERS).dyn().raw();
        add(1, CORNFLOWER).g("flower_blue").need(PLAINS_FLOWERS).dyn().raw();
        add(1, ALLIUM).g("flower_magenta").need(ALLIUM_B).dyn().raw();
        add(1, LILY_OF_THE_VALLEY).g("flower_white").need(FLOWER_F).dyn().raw();
        add(1, ORANGE_TULIP).g("tulip").need(FLOWER_F).dyn().raw();
        add(1, PINK_TULIP).g("tulip").need(FLOWER_F).dyn().raw();
        add(1, LILAC).g("tall_flower").need(TALL_FLOWERS).dyn().raw();
        add(1, PEONY).g("tall_flower").need(TALL_FLOWERS).dyn().raw();
        add(1, ROSE_BUSH).g("tall_flower").need(TALL_FLOWERS).dyn().raw();
        add(1, SUNFLOWER).g("tall_flower").need(SUNFLOWER_B).dyn().raw();
        add(1, FEATHER).g("chicken").need(FARM).dyn().raw();
        add(1, LEATHER).g("leather").need(FARM).dyn().raw();
        add(1, ITEM_FRAME).g("leather").need(FARM).dyn();
        add(1, ORANGE_DYE).g("dye_mix").need(FARM).dyn();
        add(1, PAINTING).g("wool").need(SHEEP).dyn();
        add(1, GLASS).g("sand").need(GLASS_SRC).dyn();
        add(1, SMOOTH_SANDSTONE).g("sand").need(SAND).dyn();
        add(1, MUDDY_MANGROVE_ROOTS).g("mangrove").need(MANGROVE).dyn().raw();
        add(1, BIRCH_BOAT).g("birch").wood().need(BIRCH).dyn();
        add(1, SPRUCE_TRAPDOOR).g("taiga").wood().need(SPRUCE).dyn();
        add(1, DARK_OAK_FENCE).g("dark_oak").wood().need(DARK_OAK).dyn();
        add(1, ACACIA_FENCE_GATE).g("savanna").wood().need(ACACIA).dyn();
        add(1, JUNGLE_DOOR).g("jungle").wood().need(JUNGLE_B).dyn();
        add(1, CHERRY_CHEST_BOAT).g("cherry_grove").wood().need(CHERRY).dyn();
        add(1, MANGROVE_TRAPDOOR).g("mangrove").wood().need(MANGROVE).dyn();
        add(1, BAMBOO_MOSAIC).g("bamboo").wood().need(BAMBOO_B).dyn();
        add(1, BAMBOO_RAFT).g("bamboo").wood().need(BAMBOO_B).dyn();
        add(1, STRIPPED_CHERRY_LOG).g("cherry_grove").wood().need(CHERRY).dyn();
        add(1, STRIPPED_ACACIA_LOG).g("savanna").wood().need(ACACIA).dyn();

        // ======================= tier 2: medium (one trip: cave iron/copper/mob drops, far biome, water, village)
        add(2, ARROW).g("skeleton_drops").raw();
        add(2, BONE).g("skeleton_drops").raw();
        add(2, STRING).g("spider").raw();
        add(2, SPIDER_EYE).g("spider").raw();
        add(2, ROTTEN_FLESH).g("zombie").raw();
        add(2, GUNPOWDER).g("gunpowder").raw();
        add(2, BOW).g("bow");
        add(2, FISHING_ROD).g("spider");
        add(2, LOOM).g("spider");
        add(2, LANTERN).g("iron_a");
        add(2, CHAIN).g("iron_a");
        add(2, STONECUTTER).g("iron_a");
        add(2, CAULDRON).g("iron_a");
        add(2, RAIL).g("iron_a");
        add(2, SHEARS).g("iron_a");
        add(2, IRON_TRAPDOOR).g("iron_b");
        add(2, SMITHING_TABLE).g("iron_b");
        add(2, TRIPWIRE_HOOK).g("iron_b");
        add(2, HOPPER).g("iron_b");
        add(2, TRAPPED_CHEST).g("iron_b");
        add(2, FLINT_AND_STEEL).g("iron_c", "flint");
        add(2, SHIELD).g("iron_c");
        add(2, BUCKET).g("iron_c");
        add(2, WATER_BUCKET).g("iron_c").need(WATER);
        add(2, MILK_BUCKET).g("iron_c", "milk").need(MILK).dyn();
        add(2, CHEST_MINECART).g("iron_c");
        add(2, FURNACE_MINECART).g("iron_c", "furnace");
        add(2, BLAST_FURNACE).g("iron_c", "smooth");
        add(2, COPPER_INGOT).g("copper");
        add(2, LIGHTNING_ROD).g("copper");
        add(2, RAW_COPPER_BLOCK).g("copper");
        add(2, COBBLED_DEEPSLATE).g("deepslate").raw();
        add(2, DEEPSLATE).g("deepslate").n("Deepslate (smelted)");
        add(2, TUFF).g("deepslate").raw();
        add(2, NOTE_BLOCK).g("redstone");
        add(2, DROPPER).g("redstone");
        add(2, LAPIS_LAZULI).g("lapis").raw();
        add(2, GLOW_LICHEN).g("shearable").raw();
        add(2, DEAD_BUSH).g("shearable").need(CACTUS_B).dyn().raw();
        add(2, FERN).g("shearable").need(FERNS).dyn().raw();
        add(2, VINE).g("shearable").need(VINES).dyn().raw();
        add(2, SEAGRASS).g("shearable").need(WATER).dyn().raw();
        add(2, BROWN_MUSHROOM).g("mushroom").raw();
        add(2, RED_MUSHROOM).g("mushroom").raw();
        add(2, MUSHROOM_STEW).g("mushroom");
        add(1, SUGAR_CANE).g("paper").need(WATER).dyn().raw();
        add(2, CARTOGRAPHY_TABLE).g("paper").need(WATER).dyn();
        add(2, DRIED_KELP).g("kelp").need(KELP_B).dyn();
        add(1, INK_SAC).g("ink").need(SQUID).dyn().raw();
        add(1, BLACK_DYE).g("ink").need(SQUID).dyn();
        add(2, COOKED_COD).g("fish").need(WATER).dyn();
        add(2, COOKED_SALMON).g("fish").need(WATER).dyn();
        add(2, BRICK).g("clay").need(CLAY).dyn();
        add(2, TERRACOTTA).g("clay").need(CLAY.or(BADLANDS_B)).dyn();
        add(2, MELON).g("jungle").n("Melon (block)").need(JUNGLE_B).dyn().raw();
        add(3, SCAFFOLDING).g("bamboo", "spider").need(BAMBOO_B);
        add(2, CHISELED_SANDSTONE).g("sand").need(DESERT_B).dyn();
        add(3, CHISELED_RED_SANDSTONE).g("badlands").need(BADLANDS_B);
        add(3, CHERRY_HANGING_SIGN).g("cherry_grove", "iron_a").need(CHERRY);
        add(3, ACACIA_HANGING_SIGN).g("savanna", "iron_a").need(ACACIA);
        add(2, COOKED_RABBIT).g("rabbit").need(RABBITS).dyn();
        add(2, RABBIT_HIDE).g("rabbit").need(RABBITS).dyn().raw();
        add(2, RED_BED).g("wool").need(SHEEP).dyn();
        add(2, LIGHT_GRAY_WOOL).g("wool").need(SHEEP).dyn();
        add(1, LIGHT_BLUE_DYE).g("swamp").need(SWAMP_B).dyn();
        add(2, CARROT).g("village").need(VILLAGE).raw();
        add(2, BAKED_POTATO).g("village").need(VILLAGE);
        add(2, BEETROOT).g("village").need(VILLAGE).raw();
        add(2, BREAD).g("village").need(VILLAGE);
        add(2, BELL).g("village").need(VILLAGE);
        // 2026-12-18 quantity squares (MCC averages about 2 per card; capped by card.max-quantity-squares)
        add(2, SNOW_BLOCK).g("snowy_biomes").qty(20).w(4).need(POWDER.or(biomes("snowy biome", SNOWY_PLAINS, ICE_SPIKES, SNOWY_TAIGA))).dyn();
        add(2, DRIED_KELP).g("kelp").qty(3).w(4).need(KELP_B).dyn();
        add(2, PAPER).g("paper").qty(9).w(4).need(WATER).dyn();
        add(2, COBBLED_DEEPSLATE).g("deepslate").qty(32).w(4);
        add(2, BRICK).g("clay").qty(10).w(4).need(CLAY).dyn();
        add(2, GLOW_LICHEN).g("shearable").qty(5).w(4);
        add(2, FLOWER_POT).g("clay").qty(4).w(4).need(CLAY);
        add(2, WHITE_CONCRETE_POWDER).g("concrete").n("Concrete or Concrete Powder").anyColour("CONCRETE_POWDER", "CONCRETE").need(SAND).dyn();
        add(2, DARK_OAK_LOG).g("outpost").need(OUTPOST.or(DARK_OAK).or(MANSION)).raw();
        add(2, BLUE_TERRACOTTA).g("temple").need(PYRAMID);
        add(1, WHITE_CARPET).g("wool").need(SHEEP).dyn();
        add(1, OAK_FENCE).g("fence").wood().need(OAK).dyn();   // any oak tree; MCC 1: 9/9 teams by 3:11
        add(1, NETHERRACK).g("ruined_portal").need(PORTAL).raw();
        add(2, NETHER_BRICK).g("ruined_portal").n("Nether Brick (item)").need(PORTAL);
        add(2, MOSS_BLOCK).g("lush_cave").need(LUSH).dyn().raw();
        add(2, FLOWERING_AZALEA).g("lush_cave").need(LUSH).dyn().raw();
        add(2, BIG_DRIPLEAF).g("lush_cave").need(LUSH).dyn().raw();
        add(2, ROOTED_DIRT).g("lush_cave").need(LUSH).dyn().raw();
        add(2, GLOW_BERRIES).g("lush_cave").need(LUSH).dyn().raw();

        // ======================= tier 3: hard (gold, redstone, diamond, lapis, several resources, far structures, rare mobs)
        add(3, GOLD_INGOT).g("gold");
        add(3, GOLDEN_SHOVEL).g("gold");
        add(3, GOLDEN_SWORD).g("gold");
        add(3, GOLDEN_CARROT).g("village", "gold").need(VILLAGE);
        add(3, GLISTERING_MELON_SLICE).g("jungle", "gold").need(JUNGLE_B);
        add(3, CLOCK).g("gold_redstone");
        add(3, COMPASS).g("compass");
        add(3, REPEATER).g("redstone");
        add(3, PISTON).g("piston");
        add(3, REDSTONE_BLOCK).g("redstone");
        add(3, DETECTOR_RAIL).g("rail");
        add(3, ACTIVATOR_RAIL).g("rail");
        add(3, DISPENSER).g("bow", "redstone");
        add(3, CRAFTER).g("iron_b", "redstone");
        add(3, DIAMOND).g("diamond");
        add(3, JUKEBOX).g("diamond");
        add(3, DIAMOND_SHOVEL).g("diamond");
        add(3, LAPIS_BLOCK).g("lapis");
        add(2, LAVA_BUCKET).g("iron_c");
        add(3, HOPPER_MINECART).g("iron_b", "iron_c");
        add(3, IRON_BLOCK).g("iron_a");
        add(2, COPPER_BLOCK).g("copper");
        add(3, CUT_COPPER).g("copper");
        add(2, BRUSH).g("copper", "chicken").need(FARM);
        add(2, BOOK).g("paper", "leather").need(FARM).need(WATER);
        add(3, BEETROOT_SOUP).g("village").need(VILLAGE);
        add(3, CARROT_ON_A_STICK).g("village", "spider").need(VILLAGE);
        add(2, HAY_BLOCK).g("village").need(VILLAGE);
        add(3, COBWEB).g("mineshaft", "shearable").need(MINESHAFT).raw();
        add(3, MOSSY_COBBLESTONE_STAIRS).g("moss").need(JUNGLE_T);
        add(3, PRISMARINE_BRICKS).g("monument").need(MONUMENT);
        add(3, DARK_PRISMARINE).g("monument").need(MONUMENT);
        add(3, COPPER_BULB).g("trial").alt(WAXED_COPPER_BULB, EXPOSED_COPPER_BULB, WAXED_EXPOSED_COPPER_BULB, WEATHERED_COPPER_BULB,
                WAXED_WEATHERED_COPPER_BULB, OXIDIZED_COPPER_BULB, WAXED_OXIDIZED_COPPER_BULB).need(TRIAL);
        add(3, RED_CARPET).g("mansion").need(MANSION);
        add(3, MUD_BRICKS).g("trail").alt(MUD_BRICK_SLAB, MUD_BRICK_STAIRS, MUD_BRICK_WALL).need(TRAIL);
        add(3, POWDER_SNOW_BUCKET).g("snowy_biomes", "iron_c").need(POWDER);
        add(3, TROPICAL_FISH_BUCKET).g("fish", "iron_c").need(TROPICAL);
        add(3, PUFFERFISH_BUCKET).g("fish", "iron_c").need(PUFFER);
        add(2, COD_BUCKET).g("fish", "iron_c").need(COD);
        add(2, SALMON_BUCKET).g("fish", "iron_c").need(SALMON);
        add(3, SEA_PICKLE).g("warm_biome").need(PICKLE).raw();
        add(3, TNT).g("gunpowder").need(SAND.or(PYRAMID));
        add(2, BONE_BLOCK).g("skeleton_drops");
        add(3, CROSSBOW).g("bow", "iron_b");
        add(3, WHITE_GLAZED_TERRACOTTA).g("glazed").n("Glazed Terracotta (any colour)").anyColour("GLAZED_TERRACOTTA").need(CLAY.or(BADLANDS_B));
        add(3, GOLDEN_APPLE).g("gold", "apple").need(APPLE_TREES);
        add(3, CAKE).g("village", "milk", "iron_c").need(VILLAGE).need(FARM);
        add(3, BOOK).g("paper", "leather").qty(3).need(FARM).need(WATER);
        // netherite pickaxe in the kit (2026-12-18): obsidian no longer needs diamonds, only lava + water
        add(3, OBSIDIAN).g("obsidian");
        add(3, POINTED_DRIPSTONE).g("dripstone_cave").need(DRIP).raw();
        add(3, DRIPSTONE_BLOCK).g("dripstone_cave").need(DRIP).raw();
        add(3, CRACKED_DEEPSLATE_BRICKS).g("deepslate");
        add(3, TUFF_BRICKS).g("deepslate");
        add(2, MOSSY_COBBLESTONE).g("moss").need(VINES.or(LUSH));
        add(2, MOSSY_STONE_BRICKS).g("moss").need(VINES.or(LUSH).or(STRONGHOLD));
        add(2, FLOWER_POT).g("clay").need(CLAY);
        add(2, DECORATED_POT).g("clay").need(CLAY);
        add(2, SPORE_BLOSSOM).g("lush_cave").need(LUSH).dyn().raw();
        add(2, HANGING_ROOTS).g("lush_cave", "shearable").need(LUSH).dyn().raw();

        // ======================= tier 4: very hard (3+ diamonds, a block of gold, 31 iron)
        add(4, DIAMOND_PICKAXE).g("diamond");
        add(4, DIAMOND_SWORD).g("diamond");
        add(4, DIAMOND_HOE).g("diamond");
        add(4, GOLD_BLOCK).g("gold");
        add(4, ENCHANTING_TABLE).g("diamond", "obsidian", "enchant").need(FARM).need(WATER);
        add(3, GOLDEN_HELMET).g("gold");
        add(4, POWERED_RAIL).g("gold_redstone", "rail");
        add(4, ANVIL).g("iron_a");
        add(4, TOTEM_OF_UNDYING).g("mansion").need(MANSION);
        add(4, SOUL_LANTERN).g("city").need(CITY);
        add(4, HEART_OF_THE_SEA).g("treasure").need(TREASURE);
        // owner 2026-12-18: the Nether is on; one very hard square needs the trip (build a portal, go through). Group
        // "nether": at most one Nether square per card. Quartz ore and glowstone are in every Nether biome.
        add(4, QUARTZ).g("nether").n("Nether Quartz").need(NETHER_OPEN).need(NETHER_TRIP).raw();
        add(4, GLOWSTONE_DUST).g("nether").need(NETHER_OPEN).need(NETHER_TRIP).raw();
    }

    // ------------------------------------------------------------------ challenges (MCC 34+; see MCC_COMPARE_2026-12-16.md 2a)

    // Thresholds shared with ChallengeTracker (the names on the card quote them).
    public static final int PLACE_HIGH_Y = 160, PLACE_LOW_Y = 0, STRIP_LOGS = 20, HOE_BLOCKS = 50, HOSTILES = 5, CHICKENS = 4,
            GLASS_PANES = 10, ICE_BLOCKS = 32, BOAT_BLOCKS = 100, MINECART_BLOCKS = 15, BIOMES = 5, FLOWERS = 6;

    static final Req HORSES = biomes("Plains, savanna or meadow (horses, donkeys)", PLAINS, SUNFLOWER_PLAINS, SAVANNA, SAVANNA_PLATEAU, MEADOW);
    static final Req WOLVES = biomes("Forest or taiga (wolves)", FOREST, TAIGA, OLD_GROWTH_PINE_TAIGA, OLD_GROWTH_SPRUCE_TAIGA, SNOWY_TAIGA,
            GROVE, WOODED_BADLANDS, SPARSE_JUNGLE, SAVANNA_PLATEAU);
    static final Req ICE_B = biomes("Ice Spikes or a frozen river/ocean", ICE_SPIKES, FROZEN_RIVER, FROZEN_OCEAN, DEEP_FROZEN_OCEAN);
    static final Req DOLPHINS = biomes("Ocean (dolphins; not cold)", OCEAN, DEEP_OCEAN, LUKEWARM_OCEAN, DEEP_LUKEWARM_OCEAN, WARM_OCEAN);

    // ---- challenge requirements added 2026-12-18 (every drawn challenge must be doable in this world in a 10-minute game)
    /** Any tree: logs for planks, sticks, slabs, boats (the kit has no wood). */
    static final Req WOOD = OAK.or(BIRCH).or(SPRUCE).or(DARK_OAK).or(ACACIA).or(JUNGLE_B).or(CHERRY).or(MANGROVE)
            .or(biomes("trees", AreaLayout.TREE_BIOMES.toArray(new Biome[0]))).named("Trees (wood)");
    static Req fact(String tag, String hint) { return new Req(Set.of(tag), hint); }
    /** The area has at least {@link #BIOMES} biomes (Env adds it from the biome count). */
    static final Req MANY_BIOMES = fact(Env.MANY_BIOMES, BIOMES + "+ biomes in the area");
    /** Natural hostile spawning is on (world.mob-spawning): zombies, skeletons (bones, arrows), spiders (string), creepers. */
    static final Req HOSTILE = fact("a:hostiles", "Hostile mob spawning on");
    /** Every side has at least two players (boat with a teammate). */
    static final Req TEAMMATES = fact("a:teammates", "Every side has 2+ players");
    /** At least two players in the game (share a flower, hook a player). */
    static final Req OTHERS = fact("a:others", "2+ players in the game");
    /** Food can be eaten (Saturation kit off): spider eyes, pufferfish, rotten flesh give effects. */
    static final Req CAN_EAT = fact("a:eat_effects", "Food can be eaten (no Saturation) and hostiles spawn");
    static final Req R_BELL = fact("r:bell", "A bell found in a placed village");
    static final Req SHRIEKER = fact("r:shrieker", "A warden-summoning shrieker found in the Ancient City");
    static final Req SPIDER_SPAWNER = fact("r:cave_spider_spawner", "A cave spider spawner found in a loaded mineshaft");
    // mobs: there (counted in the preloaded chunks) or spawned at their home after the draw, see Guarantee
    static final Req M_PILLAGER = fact("m:pillager", "Pillagers at the outpost");
    static final Req M_GOLEM = fact("m:iron_golem", "An iron golem at the village");
    static final Req M_VILLAGER = fact("m:villager", "Villagers at the village");
    static final Req M_HORSE = fact("m:horse", "Horses");
    static final Req M_WOLF = fact("m:wolf", "Wolves");
    static final Req M_SHEEP = fact("m:sheep", "Sheep");
    static final Req M_COW = fact("m:cow", "Cows");
    static final Req M_CHICKEN = fact("m:chicken", "Chickens");
    static final Req M_DOLPHIN = fact("m:dolphin", "Dolphins");
    static final Req M_SQUID = fact("m:squid", "Squid");
    static final Req M_AXOLOTL = fact("m:axolotl", "Axolotls in lush-cave water");
    static final Req M_BAT = fact("m:bat", "Bats in a cave");
    static final Req M_ELDER = fact("m:elder_guardian", "Elder guardian at the monument");
    /** Poison without eating (the Saturation kit keeps hunger full): a cave spider bite, a pufferfish sting, or eating if allowed. */
    static final Req POISON_SRC = SPIDER_SPAWNER.or(PUFFER).or(CAN_EAT).named("Cave spider spawner, pufferfish or edible food");
    /** Any status effect besides the kit's. */
    static final Req EFFECT_SRC = POISON_SRC.or(M_ELDER).or(SHRIEKER).or(M_DOLPHIN).named("Poison source, elder guardian, shrieker or dolphin");

    /** Every runtime tag a challenge can need (an offline estimate assumes them all, see {@link Env#assumingRuntime}). */
    public static final List<String> RUNTIME_TAGS = List.of("a:hostiles", "a:teammates", "a:others", "a:eat_effects", "r:bell", "r:shrieker",
            "r:cave_spider_spawner", "m:pillager", "m:iron_golem", "m:villager", "m:horse", "m:wolf", "m:sheep", "m:cow", "m:chicken",
            "m:dolphin", "m:squid", "m:axolotl", "m:bat", "m:elder_guardian", "a:nether");

    /** Challenge squares. Completed by {@link ChallengeTracker} (one player of the side does it), never by inventory. */
    public static final List<BingoItem> CHALLENGES = new ArrayList<>();

    private static BingoItem ch(int tier, String id, Material icon, String name, String how) {
        BingoItem it = new BingoItem(tier, icon, id, name, how);
        CHALLENGES.add(it);
        return it;
    }

    /** {@code need} for a challenge, keeping its own "how" text (an item's hint is the requirement's "where"). */
    private BingoItem cneed(Req r) { needs.add(r.tags); needNames.add(r.hint); return this; }
    /** Not drawn (see {@link #off}). */
    private BingoItem off() { off = true; return this; }

    static {
        // Requirements audited 2026-12-18 (owner: every challenge that can be drawn must be doable in that world in 10 minutes).
        // Kit: netherite pickaxe/axe/shovel, Speed, Saturation (hunger stays full, so food can't be eaten), Cave Finder, /top.
        // Iron, coal, gravel/flint, redstone, lapis, diamonds, lava and mineshafts are in every area's caves; everything else is
        // declared. m:/r:/a: tags are checked in the world at the draw (Guarantee), which also spawns missing mobs at their home.

        // ======================= tier 1: easy
        ch(1, "place_high", PHANTOM_MEMBRANE, "Place a block at y " + PLACE_HIGH_Y + " or higher", "Pillar up (F3 shows your y)").g("c_height");
        ch(1, "place_low", DEEPSLATE_BRICKS, "Place a block below y " + PLACE_LOW_Y, "Dig down into the deepslate and place any block").g("c_dig");
        ch(1, "fill_composter", BONE_MEAL, "Fill a Composter", "Craft one (7 wooden slabs), right-click seeds, saplings or leaves into it until full")
                .g("composter").cneed(WOOD);
        ch(1, "slay_hostiles", ZOMBIE_HEAD, "Slay " + HOSTILES + " hostile mobs", "Caves are full of them (one player)").g("c_hostile").cneed(HOSTILE);
        ch(1, "boat_with_mate", OAK_BOAT, "Sit in a boat with a teammate", "Place a boat (works on land) and both get in").g("c_boat")
                .cneed(WOOD).cneed(TEAMMATES);
        ch(1, "travel_boat", SPRUCE_BOAT, "Travel " + BOAT_BLOCKS + " blocks in a boat", "Row along a river or ocean").g("c_boat").cneed(WOOD).cneed(WATER).dyn();
        ch(1, "share_flower", POPPY, "Share a flower with another player", "Drop (Q) any flower and let another player pick it up").g("c_flower_share")
                .cneed(FARM.or(PLAINS_FLOWERS)).cneed(OTHERS);
        ch(1, "strip_logs", STRIPPED_OAK_LOG, "Strip " + STRIP_LOGS + " logs", "Right-click logs with an axe (one player)").g("c_strip").cneed(WOOD);
        ch(1, "hoe_blocks", STONE_HOE, "Hoe " + HOE_BLOCKS + " blocks", "Right-click grass or dirt with a hoe (one player)").g("c_hoe").cneed(WOOD);
        ch(1, "breed_animals", WHEAT, "Breed two animals", "Seeds (break grass) for chickens; wheat for cows and sheep, carrots for pigs").g("c_breed")
                .cneed(FARM).cneed(M_CHICKEN).dyn();
        ch(1, "kill_chickens", EGG, "Defeat " + CHICKENS + " chickens", "One player").g("c_chicken").cneed(FARM).cneed(M_CHICKEN).dyn();
        ch(1, "visit_biomes", MAP, "Visit " + BIOMES + " different biomes", "Each player counts their own (cave biomes count)").g("c_biomes").cneed(MANY_BIOMES);
        ch(1, "drink_water", POTION, "Stay hydrated", "Fill a glass bottle with water and drink it").g("c_bottle").cneed(GLASS_SRC).cneed(WATER).dyn();

        // ======================= tier 2: medium
        ch(2, "touch_bedrock", BEDROCK, "Touch Bedrock", "Dig to the bottom of the world and stand on (or hit) bedrock").g("c_dig");
        ch(2, "tune_note_block", NOTE_BLOCK, "Tune a Note Block", "8 planks + redstone (deep caves); right-click it").g("redstone").cneed(WOOD);
        ch(2, "drink_milk", MILK_BUCKET, "Drink Milk", "Bucket (3 iron) on a cow, then drink it").g("milk").cneed(MILK).cneed(M_COW).dyn();
        ch(2, "get_poisoned", POISONOUS_POTATO, "Get poisoned", "Get bitten by a cave spider (mineshaft spawners) or stung by a pufferfish")
                .g("c_poison").cneed(POISON_SRC);
        ch(2, "status_effect", SUSPICIOUS_STEW, "Get a status effect",
                "Anything but the kit's Speed and Saturation: a cave spider bite, a pufferfish sting, a dolphin, an elder guardian").g("c_effect").cneed(EFFECT_SRC);
        ch(2, "freeze", BLUE_ICE, "Freeze in Powder Snow", "Stand in powder snow (groves, snowy slopes) until you take damage").g("c_powder").cneed(POWDER).dyn();
        ch(2, "tame_horse", SADDLE, "Tame a Horse", "Empty hand, right-click a horse or donkey until it stops bucking").g("c_tame").cneed(HORSES).cneed(M_HORSE).dyn();
        ch(2, "tame_wolf", WOLF_SPAWN_EGG, "Tame a Wolf", "Feed it bones (skeletons in caves)").g("c_tame").cneed(WOLVES).cneed(M_WOLF).cneed(HOSTILE).dyn();
        ch(2, "kill_iron_golem", IRON_GOLEM_SPAWN_EGG, "Kill an Iron Golem", "Every village has one by its bell").g("c_golem").cneed(VILLAGE).cneed(M_GOLEM);
        ch(2, "hook_player", FISHING_ROD, "Hook another player with a Fishing Rod", "Rod = 3 sticks + 2 string (spiders); cast at a player and reel in")
                .g("c_rod").cneed(WOOD).cneed(HOSTILE).cneed(OTHERS);
        ch(2, "fish_chicken", CHICKEN_SPAWN_EGG, "Fish a Chicken", "Hook a chicken with a fishing rod and reel in").g("c_rod")
                .cneed(WOOD).cneed(HOSTILE).cneed(FARM).cneed(M_CHICKEN);
        ch(2, "catch_fish", Material.COD, "Catch a fish", "Fishing rod in any water").g("c_fish").cneed(WOOD).cneed(HOSTILE).cneed(WATER).dyn();
        ch(2, "travel_minecart", MINECART, "Travel " + MINECART_BLOCKS + " blocks in a Minecart", "Mineshafts have rails; a minecart is 5 iron").g("c_minecart");
        ch(2, "six_flowers", DANDELION, "Have " + FLOWERS + " different flowers in your hotbar", "Plains, meadows and flower forests have the most").g("c_flowers").cneed(PLAINS_FLOWERS).dyn();
        // owner audit 2026-12-18: village windows are not in every village variant, so the panes are crafted (sand -> glass)
        ch(2, "break_panes", GLASS_PANE, "Smash " + GLASS_PANES + " Glass Panes", "Craft them from 6 glass (sand in a furnace), place and break them (one player)")
                .g("c_glass").cneed(GLASS_SRC);
        ch(2, "break_ice", ICE, "Break " + ICE_BLOCKS + " Ice blocks", "Ice, packed or blue ice (one player)").g("c_ice").cneed(ICE_B).dyn();
        ch(2, "trade_villager", EMERALD, "Trade with a Villager", "Fletchers buy 32 sticks, farmers buy wheat, potatoes or carrots").g("c_trade")
                .cneed(VILLAGE).cneed(M_VILLAGER).cneed(WOOD);
        ch(2, "fill_cauldron", CAULDRON, "Fill a Cauldron with water", "Empty a water bucket into a cauldron").g("c_cauldron").cneed(WATER);
        ch(2, "ignite_creeper", CREEPER_HEAD, "Manually ignite a Creeper", "Right-click a creeper with flint and steel, then run").g("c_creeper").cneed(HOSTILE);
        ch(2, "shear_sheep", WHITE_WOOL, "Shear a Sheep", "Shears are 2 iron").g("c_shear").cneed(SHEEP).cneed(M_SHEEP).dyn();
        ch(2, "bow_kill", SPECTRAL_ARROW, "Kill a mob with an arrow", "Bow (3 string + 3 sticks), arrows from skeletons; any mob").g("c_bow")
                .cneed(WOOD).cneed(HOSTILE);
        ch(2, "punch_bat", BAT_SPAWN_EGG, "Punch a Bat", "Bats fly in dark caves").g("c_bat").cneed(M_BAT);
        ch(2, "ring_bell", BELL, "Ring a Bell", "Every village has one in its centre").g("c_bell").cneed(VILLAGE).cneed(R_BELL);
        ch(2, "kill_pillager", PILLAGER_SPAWN_EGG, "Kill a Pillager", "At the Pillager Outpost").g("c_pillager").cneed(OUTPOST).cneed(M_PILLAGER);

        // ======================= tier 3: hard
        ch(3, "shoot_target", TARGET, "Shoot a Target block with an Arrow", "Target = hay bale (villages) + 4 redstone; bow and arrows")
                .g("c_target").cneed(VILLAGE).cneed(WOOD).cneed(HOSTILE);
        // owner audit 2026-12-18: a carved pumpkin needs a pumpkin patch (about 1 per 300 chunks), not findable for sure in 10 minutes
        ch(3, "kill_snow_golem", CARVED_PUMPKIN, "Kill a Snow Golem", "Build one: 2 snow blocks + a carved pumpkin (shear a pumpkin)").g("c_golem")
                .cneed(SNOWY).off();
        ch(3, "armor_stand_full", ARMOR_STAND, "Give an Armor Stand all armor pieces", "Helmet, chestplate, leggings and boots (any material)")
                .g("armor_stand", "c_armor").cneed(WOOD);
        ch(3, "wear_armor", IRON_CHESTPLATE, "Wear a full set of armor", "Helmet, chestplate, leggings and boots, any material").g("c_armor");
        ch(3, "dolphins_grace", DOLPHIN_SPAWN_EGG, "Get Dolphin's Grace", "Swim next to a dolphin").g("c_dolphin").cneed(DOLPHINS).cneed(M_DOLPHIN).dyn();
        ch(3, "mining_fatigue", PRISMARINE_SHARD, "Get Mining Fatigue", "Swim within 50 blocks of the Ocean Monument's elder guardian").g("monument")
                .cneed(MONUMENT).cneed(M_ELDER);
        ch(3, "darkness", SCULK_SHRIEKER, "Receive Darkness", "Set off a sculk shrieker in the Ancient City").g("city").cneed(CITY).cneed(SHRIEKER);
        ch(3, "catch_axolotl", AXOLOTL_BUCKET, "Catch an Axolotl", "Water bucket on an axolotl in a lush cave").g("c_axolotl").cneed(LUSH).cneed(M_AXOLOTL);
        ch(3, "write_book", WRITABLE_BOOK, "Write in a Book and Quill", "Book (3 paper + leather) + ink sac (squid) + feather; write anything, click Done")
                .g("c_book").cneed(FARM).cneed(WATER).cneed(SQUID).cneed(M_SQUID).cneed(M_COW).cneed(M_CHICKEN);

        // ======================= tier 4: very hard
        ch(4, "light_portal", CRYING_OBSIDIAN, "Light a Nether Portal",
                "10 obsidian (water on lava, netherite pickaxe) + flint and steel; it leads to this game's own Nether").g("obsidian").cneed(WATER);
        ch(4, "enchant_item", ENCHANTED_BOOK, "Enchant an item", "Enchanting table: 2 diamonds, 4 obsidian, a book; lapis from deep caves")
                .g("enchant").cneed(FARM).cneed(WATER).cneed(M_COW);
    }

    /** The challenge with id {@code id}, or null. */
    public static BingoItem challenge(String id) {
        for (BingoItem c : CHALLENGES) if (c.challenge.equals(id)) return c;
        return null;
    }

    /** Points per tier, index 1..4 (filled from config by the game). */
    static int clampTier(int t) { return Math.max(1, Math.min(4, t)); }

    /**
     * Per-card limits (MCC_COMPARE_2026-12-16.md section 5): {@code challenges} squares are challenges (spread over the tiers
     * in proportion to the mix), at most {@code woodCap} wood-only items, {@code rawCap} raw gathered items,
     * {@code structureCap} items that need a structure, {@code quantityCap} quantity items.
     */
    public record Rules(int challenges, int woodCap, int rawCap, int structureCap, int quantityCap) {
        public static Rules itemsOnly(int woodCap) { return new Rules(0, woodCap, 25, 25, 0); }
    }

    /** The old items-only generator (offline checks). */
    public static List<BingoItem> generateCard(Random rnd, Env env, int[] perTier, int woodCap) {
        return generateCard(rnd, env, perTier, Rules.itemsOnly(woodCap), Collections.emptySet());
    }

    /**
     * Builds a 25-square card: {@code perTier[t]} squares of tier t (t = 1..4), of which about {@code rules.challenges()}
     * (spread over the tiers in proportion) are challenges. Only squares {@code env} satisfies, never two sharing a
     * group or an icon, the caps of {@code rules} kept. Inside a tier, picks are weighted (weight, doubled for squares with a
     * requirement); squares whose key is in {@code recent} are only used when nothing else fits. Shortfalls in a tier are
     * filled from the tier below; a card still short relaxes the caps, then the groups.
     */
    public static List<BingoItem> generateCard(Random rnd, Env env, int[] perTier, Rules rules, Set<String> recent) {
        List<BingoItem> card = new ArrayList<>(25);
        Set<String> usedGroups = new HashSet<>();
        int[] caps = {rules.woodCap(), rules.rawCap(), rules.structureCap(), rules.quantityCap()};
        int[] want = new int[5];
        for (int t = 1; t <= 4; t++) want[t] = t < perTier.length ? Math.max(0, perTier[t]) : 0;
        int total = 0;
        for (int t = 1; t <= 4; t++) total += want[t];
        if (total != 25) { // keep the mix proportions sane if config is off
            want[1] += 25 - total;
            if (want[1] < 0) { want[2] += want[1]; want[1] = 0; }
        }
        int[] cw = challengeShare(want, Math.max(0, Math.min(25, rules.challenges())));
        int cCarry = 0, iCarry = 0;
        for (int t = 4; t >= 1; t--) {
            int needC = cw[t] + cCarry;
            int gotC = pick(rnd, env, CHALLENGES, t, needC, card, usedGroups, caps, recent, false);
            cCarry = needC - gotC;
            int needI = want[t] - cw[t] + iCarry;
            int gotI = pick(rnd, env, POOL, t, needI, card, usedGroups, caps, recent, false);
            iCarry = needI - gotI;
        }
        // Still short (easy squares ran out): fill from the next tier up, easiest first; then relax the caps; then the groups.
        for (int t = 1; t <= 4 && card.size() < 25; t++) {
            pick(rnd, env, POOL, t, 25 - card.size(), card, usedGroups, caps, recent, false);
            pick(rnd, env, CHALLENGES, t, 25 - card.size(), card, usedGroups, caps, recent, false);
        }
        for (int t = 1; t <= 4 && card.size() < 25; t++) pick(rnd, env, POOL, t, 25 - card.size(), card, usedGroups, caps, recent, true);
        if (card.size() < 25) {
            for (BingoItem it : POOL) {
                if (card.size() >= 25) break;
                if (!card.contains(it) && env.satisfies(it) && !iconUsed(card, it.icon)) card.add(it);
            }
        }
        List<BingoItem> out = new ArrayList<>(card.size());
        for (BingoItem it : card) out.add(it.resolved(env));
        Collections.shuffle(out, rnd);
        return out;
    }

    // ------------------------------------------------------------------ one-shot test card (owner 2026-12-18)

    /** Challenges the owner wants on a test card first (the riskiest to detect), then the rest of the pool in tier order. */
    static final List<String> TEST_FIRST = List.of("fill_composter", "strip_logs", "hoe_blocks", "tune_note_block", "armor_stand_full",
            "ignite_creeper", "light_portal", "shoot_target", "boat_with_mate", "share_flower", "travel_boat", "travel_minecart", "visit_biomes");

    /** A test card and the challenges left out of it, each with what this area is missing for it. */
    public record TestCard(List<BingoItem> card, int challenges, List<String> leftOut) {}

    /**
     * A test card: up to {@code size} challenge squares, only ones {@code env} satisfies (biomes, structures and the runtime
     * mob/block checks), {@link #TEST_FIRST} first, then the rest by tier; tier mix and group caps do not apply. Disabled
     * challenges (the snow golem) are allowed here when the area satisfies them. Squares left over are easy single items.
     */
    public static TestCard testCard(Env env, int size, Random rnd) {
        int want = Math.max(0, Math.min(25, size));
        List<BingoItem> order = new ArrayList<>();
        for (String id : TEST_FIRST) { BingoItem c = challenge(id); if (c != null) order.add(c); }
        List<BingoItem> rest = new ArrayList<>(CHALLENGES);
        rest.sort(Comparator.comparingInt(c -> c.baseTier));   // stable: pool order inside a tier
        for (BingoItem c : rest) if (!order.contains(c)) order.add(c);
        List<BingoItem> card = new ArrayList<>(25);
        List<String> left = new ArrayList<>();
        for (BingoItem c : order) {
            List<String> miss = env.missing(c);
            if (!miss.isEmpty()) { left.add(c.challenge + " [needs " + String.join("; ", miss) + "]"); continue; }
            if (card.size() >= want) { left.add(c.challenge + " [card full]"); continue; }
            card.add(c.resolved(env));
        }
        int nChallenges = card.size();
        Set<Material> icons = EnumSet.noneOf(Material.class);
        for (BingoItem c : card) icons.add(c.icon);
        for (int t = 1; t <= 4 && card.size() < 25; t++) {   // easy single items first
            List<BingoItem> tier = new ArrayList<>();
            for (BingoItem it : POOL) if (it.tierIn(env) == t && it.amount == 1 && env.satisfies(it)) tier.add(it);
            Collections.shuffle(tier, rnd);
            for (BingoItem it : tier) {
                if (card.size() >= 25) break;
                if (icons.add(it.icon)) card.add(it.resolved(env));
            }
        }
        return new TestCard(card, nChallenges, left);
    }

    /** {@code c} challenges spread over the tiers in proportion to {@code want} (largest remainder). */
    static int[] challengeShare(int[] want, int c) {
        int[] cw = new int[5];
        double[] rem = new double[5];
        int sum = 0, total = 0;
        for (int t = 1; t <= 4; t++) total += want[t];
        if (total <= 0 || c <= 0) return cw;
        for (int t = 1; t <= 4; t++) {
            double exact = (double) c * want[t] / total;
            cw[t] = (int) Math.floor(exact);
            rem[t] = exact - cw[t];
            sum += cw[t];
        }
        while (sum < c) {
            int best = 1;
            for (int t = 2; t <= 4; t++) if (rem[t] > rem[best]) best = t;
            cw[best]++;
            rem[best] = -1;
            sum++;
        }
        return cw;
    }

    private static boolean iconUsed(List<BingoItem> card, Material icon) {
        for (BingoItem c : card) if (c.icon == icon) return true;
        return false;
    }

    private static int pick(Random rnd, Env env, List<BingoItem> source, int tier, int count, List<BingoItem> card, Set<String> usedGroups,
                            int[] caps, Set<String> recent, boolean ignoreCaps) {
        int got = 0;
        while (got < count && card.size() < 25) {
            List<BingoItem> fresh = new ArrayList<>();
            List<BingoItem> fallback = new ArrayList<>();
            int freshW = 0, fallbackW = 0;
            for (BingoItem it : source) {
                if (it.off || it.tierIn(env) != tier || card.contains(it) || !env.satisfies(it) || iconUsed(card, it.icon)) continue;
                if (!ignoreCaps) {
                    if (it.woodOnly && caps[0] <= 0) continue;
                    if (it.raw && caps[1] <= 0) continue;
                    if (!it.isChallenge() && it.structureOnly() && caps[2] <= 0) continue;
                    if (it.amount > 1 && caps[3] <= 0) continue;
                }
                boolean clash = false;
                for (String g : it.groups) if (usedGroups.contains(g)) { clash = true; break; }
                if (clash) continue;
                int w = effWeight(it);
                if (recent != null && recent.contains(it.key())) {
                    fallback.add(it);
                    fallbackW += w;
                } else {
                    fresh.add(it);
                    freshW += w;
                }
            }
            List<BingoItem> cands = fresh.isEmpty() ? fallback : fresh;
            int totalW = fresh.isEmpty() ? fallbackW : freshW;
            if (cands.isEmpty()) break;
            int r = rnd.nextInt(totalW);
            BingoItem chosen = cands.get(cands.size() - 1);
            for (BingoItem it : cands) { r -= effWeight(it); if (r < 0) { chosen = it; break; } }
            card.add(chosen);
            usedGroups.addAll(chosen.groups);
            if (chosen.woodOnly) caps[0]--;
            if (chosen.raw) caps[1]--;
            if (!chosen.isChallenge() && chosen.structureOnly()) caps[2]--;
            if (chosen.amount > 1) caps[3]--;
            got++;
        }
        return got;
    }

    static int effWeight(BingoItem it) { return it.weight * (it.needs.isEmpty() ? 1 : 2); }

    /** The 12 lines of a 5x5 card: 5 rows, 5 columns, 2 diagonals (cell index = row*5+col). */
    public static final int[][] LINES;
    static {
        List<int[]> lines = new ArrayList<>();
        for (int r = 0; r < 5; r++) { int[] l = new int[5]; for (int c = 0; c < 5; c++) l[c] = r * 5 + c; lines.add(l); }
        for (int c = 0; c < 5; c++) { int[] l = new int[5]; for (int r = 0; r < 5; r++) l[r] = r * 5 + c; lines.add(l); }
        int[] d1 = new int[5], d2 = new int[5];
        for (int i = 0; i < 5; i++) { d1[i] = i * 5 + i; d2[i] = i * 5 + (4 - i); }
        lines.add(d1); lines.add(d2);
        LINES = lines.toArray(new int[0][]);
    }

    public static String lineName(int idx) {
        if (idx < 5) return "Row " + (idx + 1);
        if (idx < 10) return "Column " + (idx - 4);
        return idx == 10 ? "Diagonal \\" : "Diagonal /";
    }
}
