package com.mcm.games.skybattle.loot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Sky Battle loot, pure Java (no Bukkit): every table, the mid-island dealer, villager trades, sacrifice rewards,
 * spells and dungeon rosters. The runtime turns {@link Stack}s into ItemStacks; the offline review tool prints them.
 *
 * <p>Copper gear does not exist on 1.21.1, so the owner's "copper" tier is vanilla chainmail armour plus stone
 * tools and weapons. Ender pearls and golden apples are reserved for mid (and a few named treasure islands).
 */
public final class Loot {
    private Loot() {}

    /**
     * One rolled item stack. {@code enchants}: enchantment key -> level; {@code potion}: potion type or null;
     * {@code wear}: fraction of durability already used (0 = new).
     */
    public record Stack(String id, int amount, Map<String, Integer> enchants, String potion, double wear) {
        public Stack(String id, int amount) { this(id, amount, Map.of(), null, 0); }

        /** Diamonds this stack is worth (raw diamonds or the diamonds it takes to craft). */
        public int diamondValue() {
            int per = switch (id) {
                case "diamond" -> 1;
                case "diamond_sword", "diamond_hoe" -> 2;
                case "diamond_pickaxe", "diamond_axe" -> 3;
                case "diamond_shovel" -> 1;
                case "diamond_helmet" -> 5;
                case "diamond_chestplate" -> 8;
                case "diamond_leggings" -> 7;
                case "diamond_boots" -> 4;
                default -> 0;
            };
            return per * amount;
        }

        public String label() {
            StringBuilder sb = new StringBuilder();
            sb.append(amount).append("x ").append(id);
            if (potion != null) sb.append(" (").append(potion).append(")");
            if (!enchants.isEmpty()) sb.append(" ").append(enchants);
            if (wear > 0) sb.append(" (").append(Math.round((1 - wear) * 100)).append("% durability)");
            return sb.toString();
        }
    }

    /** A weighted entry: one or more stacks (e.g. a bow with its arrows). */
    public record Entry(String name, int weight, List<Spec> specs) {}

    public record Spec(String id, int min, int max, Map<String, Integer> enchants, String potion, double wear) {
        Stack roll(Random r) {
            return new Stack(id, min + (max > min ? r.nextInt(max - min + 1) : 0), enchants, potion, wear);
        }
    }

    /**
     * Distinct weighted picks. With {@code chance} < 1 the category is a chain: the first pick happens with that
     * chance, and each further pick (up to maxPicks) only if the previous one happened, again with that chance.
     */
    public record Category(String name, int minPicks, int maxPicks, List<Entry> entries, double chance) {}

    /** A chest table: fixed stacks always included, then the categories. */
    public record Table(String id, String title, List<Spec> fixed, List<Category> categories) {}

    // ------------------------------------------------------------------ builders

    static Spec s(String id) { return new Spec(id, 1, 1, Map.of(), null, 0); }
    static Spec s(String id, int n) { return new Spec(id, n, n, Map.of(), null, 0); }
    static Spec s(String id, int min, int max) { return new Spec(id, min, max, Map.of(), null, 0); }
    static Spec worn(String id, double wear) { return new Spec(id, 1, 1, Map.of(), null, wear); }
    static Spec ench(String id, String e, int lvl) { return new Spec(id, 1, 1, Map.of(e, lvl), null, 0); }
    static Spec potion(String id, String type, int n) { return new Spec(id, n, n, Map.of(), type, 0); }
    static Entry e(String name, int w, Spec... specs) { return new Entry(name, w, List.of(specs)); }
    static Entry e(int w, Spec spec) { return new Entry(spec.id(), w, List.of(spec)); }
    static Category cat(String name, int min, int max, Entry... entries) { return new Category(name, min, max, List.of(entries), 1); }
    /** Chained chance category (see {@link Category}). */
    static Category chain(String name, double chance, int max, Entry... entries) { return new Category(name, 0, max, List.of(entries), chance); }
    /** One pick that happens with the given chance. */
    static Category maybe(String name, double chance, Entry... entries) { return new Category(name, 0, 1, List.of(entries), chance); }

    // ------------------------------------------------------------------ spells

    /**
     * Spell items (custom, ported from Battle Box's Charges and Bursts). Loot ids start with "spell_"; the runtime
     * builds the named item and its effect. Key -> {item it looks like, what it does}.
     */
    public static final Map<String, String[]> SPELLS = new LinkedHashMap<>();
    static {
        SPELLS.put("spell_quickstep", new String[]{"sugar", "Quickstep Charge: right-click, Speed II for 8 s"});
        SPELLS.put("spell_mending", new String[]{"glistering_melon_slice", "Mending Charge: right-click, Regeneration II for 5 s"});
        SPELLS.put("spell_vanish", new String[]{"echo_shard", "Vanish Charge: right-click, Invisibility for 6 s (only your boots stay visible)"});
        SPELLS.put("spell_spring", new String[]{"slime_ball", "Spring Charge: right-click, Jump Boost III for 8 s"});
        SPELLS.put("spell_updraft", new String[]{"feather", "Updraft Charge: right-click, short Levitation II (about 2 blocks up)"});
        SPELLS.put("spell_bloom", new String[]{"heart_of_the_sea", "Bloom Burst: thrown, Regeneration II for 5 s to you and teammates within 3.5 blocks"});
        SPELLS.put("spell_lift", new String[]{"phantom_membrane", "Lift Burst: thrown, enemies within 3.5 blocks float up for 1.5 s (dangerous near the void)"});
        SPELLS.put("spell_flare", new String[]{"glow_ink_sac", "Flare Burst: thrown, enemies within 3.5 blocks glow for 10 s"});
        SPELLS.put("spell_smoke", new String[]{"ink_sac", "Smoke Burst: thrown, enemies within 3.5 blocks get Blindness 4 s + Slowness 2 s"});
    }

    /** One random common spell, for the rare spell drops on dungeons and some treasure islands. */
    static Entry[] commonSpell() {
        return new Entry[]{e(3, s("spell_quickstep")), e(3, s("spell_mending")), e(2, s("spell_spring")),
                e(2, s("spell_flare")), e(1, s("spell_smoke"))};
    }

    // ------------------------------------------------------------------ food helpers

    static Category lowFood(int picks) {
        return cat("low-tier food (guaranteed)", picks, picks,
                e(1, s("apple", 2, 3)), e(1, s("carrot", 2, 4)), e(1, s("baked_potato", 2, 4)));
    }

    static Category highFood(double chance) {
        return maybe("high-tier food", chance,
                e(1, s("cooked_beef", 2, 3)), e(1, s("cooked_mutton", 2, 3)), e(1, s("cooked_chicken", 2, 3)));
    }

    /** Shared part of every themed dungeon: guaranteed cheap food, chances of better food, iron gear and a spell. */
    static List<Category> dungeonBase(List<Category> themed) {
        List<Category> out = new ArrayList<>(themed);
        out.add(lowFood(2));
        out.add(highFood(0.6));
        out.add(maybe("extra food", 0.35, e(1, s("bread", 2, 4)), e(1, s("cooked_beef", 2)), e(1, s("baked_potato", 3, 5))));
        out.add(maybe("iron sword", 0.15, e(1, s("iron_sword"))));
        out.add(chain("iron armour (20%, then 20% for another)", 0.2, 2,
                e(1, s("iron_helmet")), e(1, s("iron_chestplate")), e(1, s("iron_leggings")), e(1, s("iron_boots"))));
        out.add(maybe("spell (rare)", 0.08, commonSpell()));
        return out;
    }

    // ------------------------------------------------------------------ tables

    public static final Map<String, Table> TABLES = new LinkedHashMap<>();

    static void add(Table t) { TABLES.put(t.id(), t); }

    static {
        // Spawn island: exactly the owner's list. "2 sets of wood tools" = sword, pickaxe, axe, shovel x2.
        add(new Table("spawn", "Spawn island chest (every team, identical)", List.of(
                s("wooden_sword", 2), s("wooden_pickaxe", 2), s("wooden_axe", 2), s("wooden_shovel", 2),
                s("lava_bucket"), s("ice"), s("cooked_beef", 8), s("oak_sapling", 2)), List.of()));

        // Ore Crag miner's cache: a stone pickaxe so the ores can be mined straight away.
        add(new Table("cave_cache", "Ore Crag - miner's cache (in the chamber)", List.of(
                s("stone_pickaxe"), s("torch", 8), s("bread", 3)), List.of()));

        // Bone Pit: the easy early-game dungeon (a few skeletons), poor loot.
        add(new Table("dungeon_bonepit", "Bone Pit reward (easy dungeon)", List.of(
                worn("bow", 0.75), s("arrow", 3, 5), s("bone_meal", 3, 6), s("bone", 2, 3)), List.of(
                lowFood(1))));

        // Themed dungeons: each has its own themed items on top of the shared base (food, iron, rare spell).
        // Only the Bone Pit gives a bow.
        add(new Table("dungeon_jungle", "Jungle Temple reward", List.of(
                s("arrow", 8), potion("lingering_potion", "poison", 1), s("vine", 4, 8), s("iron_ingot", 2, 4)), dungeonBase(List.of(
                maybe("jungle extra", 0.6, e(2, s("melon_slice", 4, 6)), e(2, s("cocoa_beans", 3, 5)),
                        e(1, potion("lingering_potion", "poison", 1)), e(1, s("bamboo", 8, 12)))))));
        add(new Table("dungeon_fortress", "Nether Fortress reward", List.of(
                s("blaze_rod", 1, 2), s("fire_charge", 2, 3), s("gold_ingot", 2, 4), s("nether_wart", 2, 4)), dungeonBase(List.of(
                maybe("fortress extra", 0.5, e(2, potion("potion", "fire_resistance", 1)), e(2, s("magma_cream", 2)),
                        e(1, s("golden_sword")), e(1, s("nether_bricks", 16)))))));
        add(new Table("dungeon_ice", "Ice Caves reward", List.of(
                s("snowball", 16, 24), s("blue_ice", 4), s("iron_ingot", 2, 3)), dungeonBase(List.of(
                maybe("ice extra", 0.6, e(2, s("powder_snow_bucket")), e(2, potion("splash_potion", "slowness", 1)),
                        e(1, s("leather_boots")), e(1, s("packed_ice", 8)))))));
        add(new Table("dungeon_trial", "Trial Chamber reward", List.of(
                s("wind_charge", 4, 6), s("breeze_rod", 1), s("iron_ingot", 2, 4)), dungeonBase(List.of(
                maybe("trial extra", 0.6, e(2, s("honey_bottle", 2)), e(2, s("golden_carrot", 3)),
                        e(1, s("iron_nugget", 6, 9)), e(1, s("crossbow")))))));

        add(new Table("treasure_clay", "Clay Mesa", List.of(
                s("terracotta", 16, 48), s("orange_terracotta", 16, 48), s("white_terracotta", 16, 48), s("cobweb", 6)), List.of()));
        add(new Table("treasure_prismarine", "Sunken Shrine", List.of(
                ench("trident", "loyalty", 1)), List.of(
                maybe("fish", 0.75, e(1, s("cod", 3, 5)), e(1, s("salmon", 3, 5)), e(1, s("cooked_cod", 2, 4)), e(1, s("cooked_salmon", 2, 4))),
                maybe("second trident", 0.5, e(1, ench("trident", "loyalty", 1))))));
        add(new Table("treasure_nether", "Ember Rock", List.of(
                ench("iron_sword", "fire_aspect", 1)), List.of(
                maybe("second Fire Aspect sword", 0.5, e(1, ench("iron_sword", "fire_aspect", 1))),
                maybe("flint and steel", 0.5, e(1, s("flint_and_steel"))),
                maybe("obsidian", 0.5, e(1, s("obsidian", 1, 3))))));
        // Dune Spire (proposal): an archaeology dig site. The chest gives a brush; suspicious sand on the island hides
        // one roll each from "dig_site".
        add(new Table("treasure_desert", "Dune Spire chest (dig site: brush the suspicious sand)", List.of(
                s("brush")), List.of()));
        add(new Table("dig_site", "Dune Spire - one suspicious sand block (4 per island)", List.of(), List.of(
                cat("find", 1, 1,
                        e(4, s("iron_nugget", 4, 8)), e(3, s("gold_ingot", 1, 2)), e(3, s("arrow", 3, 5)),
                        e(3, s("bread", 2, 3)), e(2, s("tnt", 1)), e(2, s("spell_quickstep")),
                        e(1, s("iron_ingot", 2)), e(1, s("diamond", 1))))));
        add(new Table("treasure_snow", "Frost Cap", List.of(
                s("ender_pearl", 3), s("snowball", 16), s("snowball", 16)), List.of()));
        add(new Table("treasure_mushroom", "Mycel Knoll (plus 1-3 mooshrooms on the island)", List.of(
                s("golden_apple", 1, 3), s("bowl", 3, 4)), List.of()));
        add(new Table("treasure_lush", "Moss Hollow", List.of(
                potion("splash_potion", "strong_healing", 2), s("spectral_arrow", 4, 8), s("glow_berries", 6, 10)), List.of(
                maybe("spell (rare)", 0.25, e(1, s("spell_mending")), e(1, s("spell_spring"))))));
        add(new Table("treasure_geode", "Amethyst Geode", List.of(
                s("iron_ingot", 2, 4), s("gold_ingot", 1, 3), s("coal", 4, 8)), List.of(
                chain("diamond (40%, then 40% for a second)", 0.4, 2, e(1, s("diamond")), e(1, s("diamond"))))));

        add(new Table("enchanting", "Scholar's Grove chest (rare island)", List.of(
                s("experience_bottle", 16)), List.of(
                cat("book", 1, 1,
                        e(1, ench("enchanted_book", "sharpness", 1)),
                        e(1, ench("enchanted_book", "protection", 1)),
                        e(1, ench("enchanted_book", "power", 1)),
                        e(1, ench("enchanted_book", "unbreaking", 1))))));

        add(new Table("magic_ground", "Wizard Tower - ground floor chest (common spells)", List.of(), List.of(
                cat("spells", 2, 2,
                        e(4, s("spell_quickstep", 2)),
                        e(4, s("spell_mending", 1)),
                        e(3, s("spell_spring", 2)),
                        e(3, s("spell_flare", 2)),
                        e(2, s("spell_smoke", 1))),
                cat("extra", 1, 1,
                        e(2, s("experience_bottle", 3)),
                        e(2, potion("potion", "swiftness", 1)),
                        e(1, s("golden_carrot", 3))))));
        add(new Table("magic_top", "Wizard Tower - top floor chest (rare spells, up the ladder)", List.of(), List.of(
                cat("spells", 2, 2,
                        e(3, s("spell_vanish", 1)),
                        e(3, s("spell_lift", 2)),
                        e(3, s("spell_bloom", 1)),
                        e(2, s("spell_updraft", 2)),
                        e(2, s("spell_quickstep", 3))),
                cat("extra", 0, 1,
                        e(2, s("ender_pearl", 1)),
                        e(1, s("golden_apple", 1))))));
    }

    /**
     * Themed building blocks in every chest (owner rule): one soft and one hard stack, 16-32 each (32-64 in total).
     * Not on the sacrifice reward, and not on the single dig-site finds (the Dune Spire chest has them instead).
     * Clay Mesa keeps its 3 terracotta stacks as its blocks.
     */
    public static final Map<String, String[]> BLOCKS = new LinkedHashMap<>();
    static {
        BLOCKS.put("spawn", new String[]{"dirt", "cobblestone"});
        BLOCKS.put("cave_cache", new String[]{"gravel", "cobbled_deepslate"});
        BLOCKS.put("dungeon_bonepit", new String[]{"gravel", "mossy_cobblestone"});
        BLOCKS.put("dungeon_jungle", new String[]{"moss_block", "mossy_stone_bricks"});
        BLOCKS.put("dungeon_fortress", new String[]{"netherrack", "nether_bricks"});
        BLOCKS.put("dungeon_ice", new String[]{"snow_block", "packed_ice"});
        BLOCKS.put("dungeon_trial", new String[]{"packed_mud", "tuff_bricks"});
        BLOCKS.put("treasure_prismarine", new String[]{"sand", "prismarine"});
        BLOCKS.put("treasure_nether", new String[]{"netherrack", "blackstone"});
        BLOCKS.put("treasure_desert", new String[]{"sandstone", "bone_block"});
        BLOCKS.put("treasure_snow", new String[]{"snow_block", "packed_ice"});
        BLOCKS.put("treasure_mushroom", new String[]{"red_mushroom_block", "cobblestone"});
        BLOCKS.put("treasure_lush", new String[]{"moss_block", "mossy_cobblestone"});
        BLOCKS.put("treasure_geode", new String[]{"calcite", "smooth_basalt"});
        BLOCKS.put("enchanting", new String[]{"white_wool", "stone_bricks"});
        BLOCKS.put("magic_ground", new String[]{"purple_wool", "deepslate_bricks"});
        BLOCKS.put("magic_top", new String[]{"purple_wool", "deepslate_bricks"});
        for (Map.Entry<String, String[]> b : BLOCKS.entrySet()) {
            Table t = TABLES.get(b.getKey());
            List<Spec> fixed = new ArrayList<>(t.fixed());
            fixed.add(s(b.getValue()[0], 16, 32));
            fixed.add(s(b.getValue()[1], 16, 32));
            TABLES.put(t.id(), new Table(t.id(), t.title(), fixed, t.categories()));
        }
    }

    /** Food items (doubled on every island, owner 2026-11-29). Golden apples count as rare items, not food. */
    static final java.util.Set<String> FOOD = java.util.Set.of("apple", "carrot", "baked_potato", "cooked_beef", "cooked_mutton",
            "cooked_chicken", "bread", "melon_slice", "glow_berries", "cod", "salmon", "cooked_cod", "cooked_salmon",
            "golden_carrot", "honey_bottle");
    /** Never scaled as "miscellaneous": rare items and gear the owner set exact amounts for. */
    static final java.util.Set<String> NOT_MISC = java.util.Set.of("golden_apple", "diamond", "trident", "iron_sword", "bow",
            "brush", "shield", "flint_and_steel", "terracotta", "orange_terracotta", "white_terracotta");

    static Spec scaled(Spec sp, double f) {
        int min = Math.max(1, (int) Math.round(sp.min() * f)), max = Math.max(min, (int) Math.round(sp.max() * f));
        return new Spec(sp.id(), min, max, sp.enchants(), sp.potion(), sp.wear());
    }

    /** Food x2 on every table; on treasure islands (and the dig site) other stackable items x1.5, blocks excluded. */
    static Spec adjust(String table, Spec sp) {
        if (FOOD.contains(sp.id())) return scaled(sp, 2);
        boolean treasure = table.startsWith("treasure_") || table.equals("dig_site");
        String[] blocks = BLOCKS.get(table);
        boolean block = blocks != null && (sp.id().equals(blocks[0]) || sp.id().equals(blocks[1]));
        if (treasure && !block && sp.max() > 1 && !NOT_MISC.contains(sp.id()) && !sp.id().startsWith("spell_")) return scaled(sp, 1.5);
        return sp;
    }

    static {
        for (Table t : new ArrayList<>(TABLES.values())) {
            List<Spec> fixed = new ArrayList<>();
            for (Spec sp : t.fixed()) fixed.add(adjust(t.id(), sp));
            List<Category> cats = new ArrayList<>();
            for (Category c : t.categories()) {
                List<Entry> es = new ArrayList<>();
                for (Entry e : c.entries()) {
                    List<Spec> specs = new ArrayList<>();
                    for (Spec sp : e.specs()) specs.add(adjust(t.id(), sp));
                    es.add(new Entry(e.name(), e.weight(), specs));
                }
                cats.add(new Category(c.name(), c.minPicks(), c.maxPicks(), es, c.chance()));
            }
            TABLES.put(t.id(), new Table(t.id(), t.title(), fixed, cats));
        }
    }

    /** Sacrifice reward when every player on the team is alive: one weighted pick. */
    public static final Category SACRIFICE_REWARD = cat("sacrifice", 1, 1,
            e("3 diamonds", 4, s("diamond", 3)),
            e("2 diamonds + golden apple", 3, s("diamond", 2), s("golden_apple", 1)),
            e("mace", 2, s("mace")),
            e("3 golden apples", 2, s("golden_apple", 3)),
            e("4 wind charges + 2 pearls", 2, s("wind_charge", 4), s("ender_pearl", 2)));

    /** The log trader on every spawn island: 10 oak logs for one of these, unlimited uses. */
    public static final List<String[]> TRADES = List.of(
            new String[]{"oak_log", "10", "lava_bucket", "1"},
            new String[]{"oak_log", "10", "ice", "1"},
            new String[]{"oak_log", "10", "oak_sapling", "1"});

    /** Dungeon mob groups by dungeon type (text form; the runtime builds the mobs). */
    public static final Map<String, List<String>> ROSTERS = new LinkedHashMap<>();
    static {
        ROSTERS.put("bonepit", List.of("5x Skeleton (bow, no armour)"));
        ROSTERS.put("jungle", List.of("2x Bogged (poison arrows)", "2x Cave Spider"));
        ROSTERS.put("fortress", List.of("2x Wither Skeleton (stone sword)", "1x Blaze"));
        ROSTERS.put("ice", List.of("3x Stray (slowness arrows)", "1x Zombie (leather armour)"));
        ROSTERS.put("trial", List.of("1x Breeze", "2x Zombie (iron helmet)"));
    }

    // ------------------------------------------------------------------ mid dealer

    /** Mid-island per-chest categories (added after the dealt bag). Diamonds never exceed 4 per chest. */
    public static final List<Category> MID_PER_CHEST = List.of(
            cat("diamonds", 1, 1,
                    e("nothing", 25),
                    e(30, s("diamond", 1)),
                    e(25, s("diamond", 2)),
                    e(10, s("diamond", 3)),
                    e(4, s("diamond", 4)),
                    e(3, s("diamond_sword")),
                    e("diamond boots (very rare)", 1, s("diamond_boots"))),
            cat("food", 1, 1,
                    e(3, s("cooked_beef", 8, 12)), e(2, s("bread", 8, 12)), e(2, s("baked_potato", 8, 12))),
            cat("soft blocks", 1, 1, e(1, s("oak_planks", 16, 32))),
            cat("hard blocks", 1, 1, e(1, s("stone_bricks", 16, 32))),
            cat("utility", 0, 1,
                    e(3, s("ender_pearl", 1)), e(2, s("golden_apple", 1)), e(3, s("cobweb", 3)),
                    e(3, s("water_bucket")), e(2, s("lava_bucket")), e(2, potion("splash_potion", "healing", 1))));

    /**
     * What the whole mid island holds, dealt across its chests: lots of chainmail ("copper" tier) and stone weapons,
     * a few iron sets. Scales with team count.
     */
    public static List<Stack> midBag(int teams, Random r) {
        List<Stack> bag = new ArrayList<>();
        int chain = Math.max(2, teams);
        for (String p : new String[]{"helmet", "chestplate", "leggings", "boots"})
            for (int i = 0; i < chain; i++) bag.add(new Stack("chainmail_" + p, 1));
        int ironSets = teams >= 6 ? 3 : 2;
        for (String p : new String[]{"helmet", "chestplate", "leggings", "boots"})
            for (int i = 0; i < ironSets; i++) bag.add(new Stack("iron_" + p, 1));
        for (int i = 0; i < Math.max(2, teams); i++) bag.add(new Stack("stone_sword", 1));
        for (int i = 0; i < Math.max(1, (teams + 1) / 2); i++) { bag.add(new Stack("stone_axe", 1)); bag.add(new Stack("stone_pickaxe", 1)); }
        bag.add(new Stack("iron_sword", 1));
        bag.add(new Stack("iron_sword", 1));
        bag.add(new Stack("iron_pickaxe", 1));
        bag.add(new Stack("bow", 1));
        bag.add(new Stack("bow", 1));
        bag.add(new Stack("arrow", 12));
        bag.add(new Stack("arrow", 12));
        Collections.shuffle(bag, r);
        return bag;
    }

    static String armourSlot(String id) {
        for (String p : new String[]{"helmet", "chestplate", "leggings", "boots"}) if (id.endsWith("_" + p)) return p;
        return null;
    }

    /** Deal the mid island: the bag spread evenly (no chest gets two pieces for one armour slot), then per-chest picks. */
    public static List<List<Stack>> dealMid(int chests, int teams, Random r) {
        List<List<Stack>> out = new ArrayList<>();
        for (int i = 0; i < chests; i++) out.add(new ArrayList<>());
        for (Stack st : midBag(teams, r)) {
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < chests; i++) order.add(i);
            Collections.shuffle(order, r);
            order.sort((a, b) -> Integer.compare(out.get(a).size(), out.get(b).size()));
            String slot = armourSlot(st.id());
            int pick = order.get(0);
            if (slot != null)
                for (int c : order) {
                    boolean clash = false;
                    for (Stack o : out.get(c)) if (slot.equals(armourSlot(o.id()))) clash = true;
                    if (!clash) { pick = c; break; }
                }
            out.get(pick).add(st);
        }
        for (List<Stack> chest : out) for (Category c : MID_PER_CHEST) chest.addAll(rollCategory(c, r));
        return out;
    }

    // ------------------------------------------------------------------ rolling

    public static List<Stack> roll(Table t, Random r) {
        List<Stack> out = new ArrayList<>();
        for (Spec sp : t.fixed()) out.add(sp.roll(r));
        for (Category c : t.categories()) out.addAll(rollCategory(c, r));
        return out;
    }

    public static List<Stack> rollCategory(Category c, Random r) {
        List<Stack> out = new ArrayList<>();
        int picks;
        if (c.chance() < 1) {
            picks = 0;
            while (picks < c.maxPicks() && r.nextDouble() < c.chance()) picks++;
        } else {
            picks = c.minPicks() + (c.maxPicks() > c.minPicks() ? r.nextInt(c.maxPicks() - c.minPicks() + 1) : 0);
        }
        List<Entry> left = new ArrayList<>(c.entries());
        for (int p = 0; p < picks && !left.isEmpty(); p++) {
            int total = 0;
            for (Entry e : left) total += e.weight();
            if (total <= 0) break;
            int x = r.nextInt(total);
            Entry chosen = left.get(left.size() - 1);
            for (Entry e : left) { x -= e.weight(); if (x < 0) { chosen = e; break; } }
            left.remove(chosen);
            for (Spec sp : chosen.specs()) out.add(sp.roll(r));
        }
        return out;
    }
}
