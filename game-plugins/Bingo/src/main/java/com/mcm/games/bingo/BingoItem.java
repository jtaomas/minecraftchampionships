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
 * Nether and End items are excluded (portals are disabled). Mob spawning is on and time runs from sunrise, but a
 * 10-12 minute game ends around dusk, so surface-night-only sources (swamp slimes, phantoms) are not relied on;
 * cave mobs (zombies, skeletons, spiders, creepers, endermen) spawn in dark caves at any time of day, and slimes
 * spawn in slime chunks below y 40 at any time of day.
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
    public String hint;
    /** True: one tier harder than {@link #tier} unless every requirement is met by a biome near the start. */
    public boolean dyn;
    /** The tier this item was listed at (the card square gets the tier resolved for its area, see {@link #resolved}). */
    public final int baseTier;

    private BingoItem(int tier, Material icon) {
        this.tier = tier;
        this.baseTier = tier;
        this.icon = icon;
        this.accepted = Set.of(icon);
        this.name = pretty(icon.name());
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
        this.hint = o.hint;
        this.dyn = o.dyn;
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

    public boolean matches(Set<Material> held) {
        for (Material m : accepted) if (held.contains(m)) return true;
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
    private BingoItem n(String name) { this.name = name; return this; }
    private BingoItem need(Set<String> anyOf, String hint) {
        needs.add(anyOf);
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
        add(1, FLINT).g("flint");
        add(1, FLETCHING_TABLE).g("flint");
        add(2, GRINDSTONE).g("grindstone");
        add(1, CHARCOAL).g("fuel");
        add(1, TORCH).g("fuel");
        add(1, CAMPFIRE).g("fuel");
        add(1, FURNACE).g("furnace");
        add(1, SMOKER).g("furnace");
        add(1, COARSE_DIRT).g("dirt");
        add(1, COBBLESTONE_WALL).g("cobble");
        add(2, ARMOR_STAND).g("armor_stand");
        // wood-only crafts: at most a couple per card (owner: "about 10 items crafted from wood alone")
        add(1, CHISELED_BOOKSHELF).g("bookshelf").wood();
        add(1, COMPOSTER).g("composter").wood();
        add(1, LADDER).g("ladder").wood();
        add(1, BARREL).g("barrel").wood();

        // ======================= tier 1 near / tier 2 far: biome items (easy only if the biome is near the start)
        add(1, OAK_SAPLING).g("oak").need(OAK).dyn();
        add(1, BIRCH_SAPLING).g("birch").need(BIRCH).dyn();
        add(1, SPRUCE_SAPLING).g("taiga").need(SPRUCE).dyn();
        add(1, DARK_OAK_SAPLING).g("dark_oak").need(DARK_OAK).dyn();
        add(1, ACACIA_SAPLING).g("savanna").need(ACACIA).dyn();
        add(1, JUNGLE_SAPLING).g("jungle").need(JUNGLE_B).dyn();
        add(1, CHERRY_SAPLING).g("cherry_grove").need(CHERRY).dyn();
        add(1, MANGROVE_PROPAGULE).g("mangrove").need(MANGROVE).dyn();
        add(1, PINK_PETALS).g("cherry_grove").need(CHERRY).dyn();
        add(2, SWEET_BERRIES).g("taiga").need(BERRIES).dyn();
        add(1, COCOA_BEANS).g("jungle").need(JUNGLE_B).dyn();
        add(1, BROWN_DYE).g("jungle").need(JUNGLE_B).dyn();
        add(1, MELON_SLICE).g("jungle").need(JUNGLE_B).dyn();
        add(1, BAMBOO).g("bamboo").need(BAMBOO_B).dyn();
        add(1, CACTUS).g("warm_biome").need(CACTUS_B).dyn();
        add(1, GREEN_DYE).g("warm_biome").need(CACTUS_B).dyn();
        add(1, RED_SAND).g("badlands").need(BADLANDS_B).dyn();
        add(1, ORANGE_TERRACOTTA).g("badlands").need(BADLANDS_B).dyn();
        add(1, YELLOW_TERRACOTTA).g("badlands").need(BADLANDS_B).dyn();
        add(1, RED_SANDSTONE).g("badlands").need(BADLANDS_B).dyn();
        add(1, SNOWBALL).g("snowy_biomes").need(SNOWY).dyn();
        add(1, SNOW_BLOCK).g("snowy_biomes").need(SNOWY).dyn();
        add(1, SNOW).g("snowy_biomes").n("Snow (layer)").need(SNOWY).dyn();
        add(1, BLUE_ORCHID).g("swamp").need(SWAMP_B).dyn();
        add(1, LILY_PAD).g("swamp").need(SWAMP_B).dyn();
        add(1, MANGROVE_ROOTS).g("mangrove").need(MANGROVE).dyn();
        add(1, AZURE_BLUET).g("flower_white").need(PLAINS_FLOWERS).dyn();
        add(1, OXEYE_DAISY).g("flower_white").need(PLAINS_FLOWERS).dyn();
        add(1, CORNFLOWER).g("flower_blue").need(PLAINS_FLOWERS).dyn();
        add(1, ALLIUM).g("flower_magenta").need(ALLIUM_B).dyn();
        add(1, LILY_OF_THE_VALLEY).g("flower_white").need(FLOWER_F).dyn();
        add(1, ORANGE_TULIP).g("tulip").need(FLOWER_F).dyn();
        add(1, PINK_TULIP).g("tulip").need(FLOWER_F).dyn();
        add(1, LILAC).g("tall_flower").need(TALL_FLOWERS).dyn();
        add(1, PEONY).g("tall_flower").need(TALL_FLOWERS).dyn();
        add(1, ROSE_BUSH).g("tall_flower").need(TALL_FLOWERS).dyn();
        add(1, SUNFLOWER).g("tall_flower").need(SUNFLOWER_B).dyn();
        add(1, FEATHER).g("chicken").need(FARM).dyn();
        add(1, LEATHER).g("leather").need(FARM).dyn();
        add(1, ITEM_FRAME).g("leather").need(FARM).dyn();
        add(1, ORANGE_DYE).g("dye_mix").need(FARM).dyn();
        add(1, PAINTING).g("wool").need(SHEEP).dyn();
        add(1, GLASS).g("sand").need(GLASS_SRC).dyn();
        add(1, SMOOTH_SANDSTONE).g("sand").need(SAND).dyn();
        add(1, MUDDY_MANGROVE_ROOTS).g("mangrove").need(MANGROVE).dyn();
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
        add(2, ARROW).g("skeleton_drops");
        add(2, BONE).g("skeleton_drops");
        add(2, STRING).g("spider");
        add(2, SPIDER_EYE).g("spider");
        add(2, ROTTEN_FLESH).g("zombie");
        add(2, GUNPOWDER).g("gunpowder");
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
        add(2, COBBLED_DEEPSLATE).g("deepslate");
        add(2, DEEPSLATE).g("deepslate").n("Deepslate (smelted)");
        add(2, TUFF).g("deepslate");
        add(2, NOTE_BLOCK).g("redstone");
        add(2, DROPPER).g("redstone");
        add(2, LAPIS_LAZULI).g("lapis");
        add(2, GLOW_LICHEN).g("shearable");
        add(2, DEAD_BUSH).g("shearable").need(CACTUS_B).dyn();
        add(2, FERN).g("shearable").need(FERNS).dyn();
        add(2, VINE).g("shearable").need(VINES).dyn();
        add(2, SEAGRASS).g("shearable").need(WATER).dyn();
        add(2, BROWN_MUSHROOM).g("mushroom");
        add(2, RED_MUSHROOM).g("mushroom");
        add(2, MUSHROOM_STEW).g("mushroom");
        add(1, SUGAR_CANE).g("paper").need(WATER).dyn();
        add(2, CARTOGRAPHY_TABLE).g("paper").need(WATER).dyn();
        add(2, DRIED_KELP).g("kelp").need(KELP_B).dyn();
        add(1, INK_SAC).g("ink").need(SQUID).dyn();
        add(1, BLACK_DYE).g("ink").need(SQUID).dyn();
        add(2, COOKED_COD).g("fish").need(WATER).dyn();
        add(2, COOKED_SALMON).g("fish").need(WATER).dyn();
        add(2, BRICK).g("clay").need(CLAY).dyn();
        add(2, TERRACOTTA).g("clay").need(CLAY.or(BADLANDS_B)).dyn();
        add(2, MELON).g("jungle").n("Melon (block)").need(JUNGLE_B).dyn();
        add(3, SCAFFOLDING).g("bamboo", "spider").need(BAMBOO_B);
        add(2, CHISELED_SANDSTONE).g("sand").need(DESERT_B).dyn();
        add(3, CHISELED_RED_SANDSTONE).g("badlands").need(BADLANDS_B);
        add(3, CHERRY_HANGING_SIGN).g("cherry_grove", "iron_a").need(CHERRY);
        add(3, ACACIA_HANGING_SIGN).g("savanna", "iron_a").need(ACACIA);
        add(2, COOKED_RABBIT).g("rabbit").need(RABBITS).dyn();
        add(2, RABBIT_HIDE).g("rabbit").need(RABBITS).dyn();
        add(2, RED_BED).g("wool").need(SHEEP).dyn();
        add(2, LIGHT_GRAY_WOOL).g("wool").need(SHEEP).dyn();
        add(1, LIGHT_BLUE_DYE).g("swamp").need(SWAMP_B).dyn();
        add(2, CARROT).g("village").need(VILLAGE);
        add(2, BAKED_POTATO).g("village").need(VILLAGE);
        add(2, BEETROOT).g("village").need(VILLAGE);
        add(2, BREAD).g("village").need(VILLAGE);
        add(2, BELL).g("village").need(VILLAGE);
        add(2, DARK_OAK_LOG).g("outpost").need(OUTPOST.or(DARK_OAK).or(MANSION));
        add(2, BLUE_TERRACOTTA).g("temple").need(PYRAMID);
        add(1, WHITE_CARPET).g("wool").need(SHEEP).dyn();
        add(1, OAK_FENCE).g("fence").wood().need(OAK).dyn();   // any oak tree; MCC 1: 9/9 teams by 3:11
        add(1, NETHERRACK).g("ruined_portal").need(PORTAL);
        add(2, NETHER_BRICK).g("ruined_portal").n("Nether Brick (item)").need(PORTAL);
        add(2, MOSS_BLOCK).g("lush_cave").need(LUSH).dyn();
        add(2, FLOWERING_AZALEA).g("lush_cave").need(LUSH).dyn();
        add(2, BIG_DRIPLEAF).g("lush_cave").need(LUSH).dyn();
        add(2, ROOTED_DIRT).g("lush_cave").need(LUSH).dyn();
        add(2, GLOW_BERRIES).g("lush_cave").need(LUSH).dyn();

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
        add(3, COBWEB).g("mineshaft", "shearable").need(MINESHAFT);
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
        add(3, SEA_PICKLE).g("warm_biome").need(PICKLE);
        add(3, TNT).g("gunpowder").need(SAND.or(PYRAMID));
        add(2, BONE_BLOCK).g("skeleton_drops");
        add(3, CROSSBOW).g("bow", "iron_b");
        add(3, POINTED_DRIPSTONE).g("dripstone_cave").need(DRIP);
        add(3, DRIPSTONE_BLOCK).g("dripstone_cave").need(DRIP);
        add(3, CRACKED_DEEPSLATE_BRICKS).g("deepslate");
        add(3, TUFF_BRICKS).g("deepslate");
        add(2, MOSSY_COBBLESTONE).g("moss").need(VINES.or(LUSH));
        add(2, MOSSY_STONE_BRICKS).g("moss").need(VINES.or(LUSH).or(STRONGHOLD));
        add(2, FLOWER_POT).g("clay").need(CLAY);
        add(2, DECORATED_POT).g("clay").need(CLAY);
        add(2, SPORE_BLOSSOM).g("lush_cave").need(LUSH).dyn();
        add(2, HANGING_ROOTS).g("lush_cave", "shearable").need(LUSH).dyn();

        // ======================= tier 4: very hard (3+ diamonds, a block of gold, 31 iron)
        add(4, DIAMOND_PICKAXE).g("diamond");
        add(4, DIAMOND_SWORD).g("diamond");
        add(4, DIAMOND_HOE).g("diamond");
        add(4, OBSIDIAN).g("diamond");
        add(4, GOLD_BLOCK).g("gold");
        add(3, GOLDEN_HELMET).g("gold");
        add(4, POWERED_RAIL).g("gold_redstone", "rail");
        add(4, ANVIL).g("iron_a");
        add(4, TOTEM_OF_UNDYING).g("mansion").need(MANSION);
        add(4, SOUL_LANTERN).g("city").need(CITY);
        add(4, HEART_OF_THE_SEA).g("treasure").need(TREASURE);
    }

    /** Points per tier, index 1..4 (filled from config by the game). */
    static int clampTier(int t) { return Math.max(1, Math.min(4, t)); }

    /**
     * Builds a 25-square card: {@code perTier[t]} items of tier t (t = 1..4), only items {@code env} satisfies, never
     * two items sharing a group, at most {@code woodCap} wood-only items. Inside a tier, picks are weighted (item weight,
     * doubled for items with a biome/structure requirement). Shortfalls in a tier are filled from neighbouring tiers.
     */
    public static List<BingoItem> generateCard(Random rnd, Env env, int[] perTier, int woodCap) {
        return generateCard(rnd, env, perTier, woodCap, Collections.emptySet());
    }

    public static List<BingoItem> generateCard(Random rnd, Env env, int[] perTier, int woodCap, Set<Material> recentItems) {
        List<BingoItem> card = new ArrayList<>(25);
        Set<String> usedGroups = new HashSet<>();
        int[] woodLeft = {woodCap};
        int[] want = new int[5];
        for (int t = 1; t <= 4; t++) want[t] = t < perTier.length ? Math.max(0, perTier[t]) : 0;
        int total = 0;
        for (int t = 1; t <= 4; t++) total += want[t];
        if (total != 25) { // keep the mix proportions sane if config is off
            want[1] += 25 - total;
            if (want[1] < 0) { want[2] += want[1]; want[1] = 0; }
        }
        int shortfall = 0;
        for (int t = 4; t >= 1; t--) {
            int got = pick(rnd, env, t, want[t] + shortfall, card, usedGroups, woodLeft, recentItems);
            shortfall = want[t] + shortfall - got;
        }
        // Still short (easy items ran out): fill from the next tier up, easiest first, then relax groups.
        for (int t = 1; t <= 4 && card.size() < 25; t++) pick(rnd, env, t, 25 - card.size(), card, usedGroups, woodLeft, recentItems);
        if (card.size() < 25) {
            for (BingoItem it : POOL) {
                if (card.size() >= 25) break;
                if (!card.contains(it) && env.satisfies(it)) card.add(it);
            }
        }
        List<BingoItem> out = new ArrayList<>(card.size());
        for (BingoItem it : card) out.add(it.resolved(env));
        Collections.shuffle(out, rnd);
        return out;
    }

    private static int pick(Random rnd, Env env, int tier, int count, List<BingoItem> card, Set<String> usedGroups, int[] woodLeft, Set<Material> recentItems) {
        int got = 0;
        while (got < count && card.size() < 25) {
            List<BingoItem> fresh = new ArrayList<>();
            List<BingoItem> fallback = new ArrayList<>();
            int freshW = 0, fallbackW = 0;
            for (BingoItem it : POOL) {
                if (it.tierIn(env) != tier || card.contains(it) || !env.satisfies(it)) continue;
                if (it.woodOnly && woodLeft[0] <= 0) continue;
                boolean clash = false;
                for (String g : it.groups) if (usedGroups.contains(g)) { clash = true; break; }
                if (clash) continue;
                int w = effWeight(it);
                if (recentItems != null && recentItems.contains(it.icon)) {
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
            if (chosen.woodOnly) woodLeft[0]--;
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
