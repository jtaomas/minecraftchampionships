package com.mcm.games.hungergames;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Chest loot for 1.21.1 MCC Survival Games / Hunger Games (id: hungergames).
 *
 * <p>Balanced for modern 1.21 combat across {@link Tier#OUTER}, {@link Tier#GOOD}, and {@link Tier#CORNUCOPIA}:
 * includes shields, axes, crossbows, tipped arrows, wind charges, chorus fruit, ender pearls, XP bottles,
 * enchanted books/gear, varied splash/lingering/regeneration potions, tactical TNT, and Heavy Mace.
 * Each chest rolls distinct items with at most one piece per armour slot.
 */
public final class LootTable {
    public enum Tier {
        /** Outer chests: everything outside the central Cornucopia (distance &gt; 20 from the map centre). */
        OUTER,
        /** Cornucopia / centre chests (distance &lt;= 20 from the map centre). */
        CORNUCOPIA,
        /** "Good" chests (tower tops, hidden nooks, far edges): stronger than OUTER, below CORNUCOPIA. */
        GOOD
    }

    private record Entry(String id, int outerWeight, int goodWeight, int centreWeight,
                         java.util.function.Function<ThreadLocalRandom, ItemStack> make) {
        /**
         * Weights in quarter units. owner 2026-12-01: everything the centre chests can give can also turn up in the
         * other chests, at (at least) 1/4 of its centre weight.
         */
        int weight(Tier tier) {
            return switch (tier) {
                case OUTER -> Math.max(outerWeight * 4, centreWeight);
                case GOOD -> Math.max(goodWeight * 4, centreWeight);
                case CORNUCOPIA -> centreWeight * 4;
            };
        }
    }

    private static final int OUTER_MIN = 5, OUTER_MAX = 7;
    private static final int GOOD_MIN = 6, GOOD_MAX = 8;
    private static final int CENTRE_MIN = 7, CENTRE_MAX = 10;
    public static final double HEAVY_MACE_CHANCE = 0.06;
    /**
     * Owner 2026-12-07: each diamond piece (sword, helmet, chestplate, leggings, boots) is a flat 2 % extra in every
     * chest (was 5 %, ~23 % of chests with a piece; now ~10 %). Config: loot.diamond-piece-chance.
     */
    public static final double DEFAULT_DIAMOND_PIECE_CHANCE = 0.02;
    /** Owner 2026-12-07: the Loyalty I trident is a really rare flat extra (~1 % per chest), not in the weighted pool. */
    public static final double DEFAULT_TRIDENT_CHANCE = 0.01;
    /** Owner 2026-12-07: Multishot I book, flat ~2 % per chest. */
    public static final double DEFAULT_MULTISHOT_BOOK_CHANCE = 0.02;
    private static final Material[] DIAMOND_PIECES = {Material.DIAMOND_SWORD, Material.DIAMOND_HELMET,
            Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS};

    /** A raw crafting resource rolled as its own flat extra in every chest (on top of the normal item count). */
    public record RawExtra(String key, Material material, double chance, int min, int max) {}

    /**
     * Owner 2026-12-07: raw resources buffed a lot and made flat independent extras (like the diamond pieces).
     * Owner 2026-12-18: iron nerfed (too strong); gold and leather much more common than iron (weak gear); diamonds unchanged.
     * Defaults; config.yml loot.raw.&lt;key&gt;: {chance, min, max} overrides them (read at every round start).
     */
    public static final List<RawExtra> DEFAULT_RAW = List.of(
            new RawExtra("sticks", Material.STICK, 0.60, 3, 8),
            new RawExtra("iron-ingots", Material.IRON_INGOT, 0.20, 4, 7),
            new RawExtra("gold-ingots", Material.GOLD_INGOT, 0.40, 4, 8),
            new RawExtra("leather", Material.LEATHER, 0.40, 6, 10),
            new RawExtra("string", Material.STRING, 0.15, 3, 5),
            new RawExtra("feathers", Material.FEATHER, 0.15, 4, 7),
            new RawExtra("flint", Material.FLINT, 0.12, 2, 4),
            new RawExtra("lapis", Material.LAPIS_LAZULI, 0.12, 2, 4),
            new RawExtra("diamonds", Material.DIAMOND, 0.04, 1, 2));

    private static volatile double diamondPieceChance = DEFAULT_DIAMOND_PIECE_CHANCE;
    private static volatile double tridentChance = DEFAULT_TRIDENT_CHANCE;
    private static volatile double multishotBookChance = DEFAULT_MULTISHOT_BOOK_CHANCE;
    private static volatile List<RawExtra> raw = DEFAULT_RAW;

    /**
     * Reads the tunable flat chances from config.yml's {@code loot:} section (null = defaults). Missing keys keep
     * their defaults; chances are clamped to 0..1 and amounts to 1..64.
     */
    public static void configure(ConfigurationSection loot) {
        if (loot == null) {
            diamondPieceChance = DEFAULT_DIAMOND_PIECE_CHANCE;
            tridentChance = DEFAULT_TRIDENT_CHANCE;
            multishotBookChance = DEFAULT_MULTISHOT_BOOK_CHANCE;
            raw = DEFAULT_RAW;
            return;
        }
        diamondPieceChance = clamp01(loot.getDouble("diamond-piece-chance", DEFAULT_DIAMOND_PIECE_CHANCE));
        tridentChance = clamp01(loot.getDouble("trident-chance", DEFAULT_TRIDENT_CHANCE));
        multishotBookChance = clamp01(loot.getDouble("multishot-book-chance", DEFAULT_MULTISHOT_BOOK_CHANCE));
        ConfigurationSection rs = loot.getConfigurationSection("raw");
        List<RawExtra> out = new ArrayList<>();
        for (RawExtra d : DEFAULT_RAW) {
            ConfigurationSection c = rs == null ? null : rs.getConfigurationSection(d.key());
            if (c == null) { out.add(d); continue; }
            int min = Math.max(1, Math.min(64, c.getInt("min", d.min())));
            int max = Math.max(min, Math.min(64, c.getInt("max", d.max())));
            out.add(new RawExtra(d.key(), d.material(), clamp01(c.getDouble("chance", d.chance())), min, max));
        }
        raw = List.copyOf(out);
    }

    private static double clamp01(double v) { return Double.isNaN(v) ? 0.0 : Math.max(0.0, Math.min(1.0, v)); }

    public static double diamondPieceChance() { return diamondPieceChance; }
    public static double tridentChance() { return tridentChance; }
    public static double multishotBookChance() { return multishotBookChance; }
    public static List<RawExtra> raw() { return raw; }

    private static final List<Entry> ENTRIES = new ArrayList<>();

    private static void add(String id, int outerW, int goodW, int centreW,
                            java.util.function.Function<ThreadLocalRandom, ItemStack> make) {
        ENTRIES.add(new Entry(id, outerW, goodW, centreW, make));
    }

    private static void add(String id, int outerW, int goodW, int centreW, Material m) {
        add(id, outerW, goodW, centreW, r -> new ItemStack(m));
    }

    private static int between(ThreadLocalRandom r, int lo, int hi) {
        return lo + r.nextInt(hi - lo + 1);
    }

    static {
        // ---- weapons & ranged (1.21 swords, axes, shields, bows, crossbows, tipped arrows, trident)
        add("stone_sword", 4, 2, 1, Material.STONE_SWORD);
        add("iron_sword", 1, 3, 4, Material.IRON_SWORD);
        add("iron_sword_sharp", 0, 1, 2, r -> enchanted(Material.IRON_SWORD, Enchantment.SHARPNESS, 1)); 
        add("stone_axe", 2, 1, 0, Material.STONE_AXE);
        add("iron_axe", 1, 2, 3, Material.IRON_AXE);
        add("shield", 1, 2, 2, Material.SHIELD);
        add("bow", 2, 2, 2, Material.BOW);
        add("bow_power", 0, 1, 2, r -> enchanted(Material.BOW, Enchantment.POWER, 1));
        add("crossbow", 1, 2, 2, Material.CROSSBOW);
        add("crossbow_qc", 0, 1, 2, r -> enchanted(Material.CROSSBOW, Enchantment.QUICK_CHARGE, 1));
        add("arrows", 3, 3, 4, r -> new ItemStack(Material.ARROW, between(r, 8, 16)));
        add("spectral_arrows", 1, 2, 2, r -> new ItemStack(Material.SPECTRAL_ARROW, between(r, 4, 8)));
        add("tipped_slowness", 0, 1, 2, r -> tippedArrow(PotionType.SLOWNESS, between(r, 4, 6))); 
        // trident: no longer weighted; a flat ~1 % extra (owner 2026-12-07), see tridentChance
        add("fishing_rod", 1, 1, 1, Material.FISHING_ROD);

        // ---- armour (distinct slot per chest; 1.21 tiers & enchantments)
        add("leather_helmet", 2, 0, 0, Material.LEATHER_HELMET);
        add("leather_chestplate", 2, 0, 0, Material.LEATHER_CHESTPLATE);
        add("leather_leggings", 2, 0, 0, Material.LEATHER_LEGGINGS);
        add("leather_boots", 2, 0, 0, Material.LEATHER_BOOTS);
        add("chain_helmet", 2, 2, 1, Material.CHAINMAIL_HELMET);
        add("chain_chestplate", 2, 2, 1, Material.CHAINMAIL_CHESTPLATE);
        add("chain_leggings", 2, 2, 1, Material.CHAINMAIL_LEGGINGS);
        add("chain_boots", 2, 2, 1, Material.CHAINMAIL_BOOTS);
        add("iron_helmet", 1, 3, 3, Material.IRON_HELMET);
        add("iron_chestplate", 0, 2, 3, Material.IRON_CHESTPLATE);
        add("iron_leggings", 1, 3, 3, Material.IRON_LEGGINGS);
        add("iron_boots", 1, 3, 3, r -> r.nextDouble() < 0.35
                ? enchanted(Material.IRON_BOOTS, Enchantment.FEATHER_FALLING, 1)
                : new ItemStack(Material.IRON_BOOTS));    

        // ---- food & healing consumables
        add("steak", 3, 3, 2, r -> new ItemStack(Material.COOKED_BEEF, between(r, 2, 5)));
        add("porkchop", 3, 3, 2, r -> new ItemStack(Material.COOKED_PORKCHOP, between(r, 2, 5)));
        add("bread", 2, 1, 1, r -> new ItemStack(Material.BREAD, between(r, 3, 5)));
        add("golden_carrot", 1, 3, 3, r -> new ItemStack(Material.GOLDEN_CARROT, between(r, 2, 4)));
        // cake removed 2026-12-15: players are in adventure mode and cannot place it
        add("golden_apple", 1, 2, 3, r -> new ItemStack(Material.GOLDEN_APPLE, between(r, 1, 2))); 

        // ---- potions (balanced 1.21 variety; no splash-harming flood)
        add("pot_healing", 1, 1, 1, r -> potion(Material.POTION, PotionType.HEALING));
        add("splash_healing", 1, 2, 3, r -> potion(Material.SPLASH_POTION, PotionType.STRONG_HEALING));
        add("splash_regen", 1, 2, 2, r -> potion(Material.SPLASH_POTION, PotionType.REGENERATION));
        add("splash_swiftness", 1, 2, 2, r -> potion(Material.SPLASH_POTION, PotionType.SWIFTNESS));
        add("splash_harming", 1, 2, 2, r -> potion(Material.SPLASH_POTION, PotionType.HARMING));
        add("splash_slow_fall", 0, 1, 1, r -> potion(Material.SPLASH_POTION, PotionType.SLOW_FALLING));
        add("lingering_poison", 0, 1, 1, r -> potion(Material.LINGERING_POTION, PotionType.POISON));

        // ---- mobility, enchanting, utility & blocks
        add("wind_charge", 2, 3, 3, r -> new ItemStack(Material.WIND_CHARGE, between(r, 4, 8)));
        add("ender_pearl", 0, 1, 2, r -> new ItemStack(Material.ENDER_PEARL, between(r, 1, 2)));
        add("xp_bottle", 1, 2, 3, r -> new ItemStack(Material.EXPERIENCE_BOTTLE, between(r, 2, 4)));
        add("book_prot", 0, 1, 2, r -> book(Enchantment.PROTECTION, 1));
        add("book_sharp", 0, 1, 2, r -> book(Enchantment.SHARPNESS, 1));
        add("book_power", 0, 1, 1, r -> book(Enchantment.POWER, 1));
        add("book_qc", 0, 1, 1, r -> book(Enchantment.QUICK_CHARGE, 1));
        add("book_flame", 0, 1, 1, r -> book(Enchantment.FLAME, 1));   // owner 2026-12-07: same weights as Power I / Quick Charge I
        add("book_loyalty", 0, 1, 1, r -> book(Enchantment.LOYALTY, 1));   // owner 2026-12-07: Loyalty I book, same weights as Power I / Flame I
        add("oak_planks", 2, 2, 0, r -> new ItemStack(Material.OAK_PLANKS, between(r, 8, 14)));
        add("cobblestone", 2, 2, 0, r -> new ItemStack(Material.COBBLESTONE, between(r, 8, 14))); 
        add("snowball", 2, 1, 1, r -> new ItemStack(Material.SNOWBALL, between(r, 4, 8))); 
        // crafting materials (iron, gold, leather, string, sticks, feathers, flint, lapis, diamonds) are flat
        // extras since 2026-12-07, see DEFAULT_RAW / loot.raw
        add("tactical_tnt", 0, 1, 2, r -> tacticalTnt(between(r, 1, 2)));
    }

    private LootTable() {}

    public static int totalWeight(Tier tier) {
        int sum = 0;
        for (Entry e : ENTRIES) sum += e.weight(tier);
        return sum;
    }

    public static int tntWeight(Tier tier) {
        for (Entry e : ENTRIES) {
            if ("tactical_tnt".equals(e.id)) return e.weight(tier);
        }
        return 0;
    }

    public static int minItems(Tier tier) { return tier == Tier.OUTER ? OUTER_MIN : tier == Tier.GOOD ? GOOD_MIN : CENTRE_MIN; }

    public static int maxItems(Tier tier) { return tier == Tier.OUTER ? OUTER_MAX : tier == Tier.GOOD ? GOOD_MAX : CENTRE_MAX; }

    /** Fills a chest from scratch (start of game). */
    public static void fill(Inventory inv, Tier tier) {
        inv.clear();
        place(inv, tier, false);
    }

    /** Refill that keeps whatever players stashed: new loot only goes into empty slots. */
    public static void refill(Inventory inv, Tier tier) {
        place(inv, tier, true);
    }

    private static void place(Inventory inv, Tier tier, boolean onlyEmptySlots) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        int count = between(rng, minItems(tier), maxItems(tier));

        List<Integer> slots = new ArrayList<>(inv.getSize());
        for (int s = 0; s < inv.getSize(); s++) {
            if (!onlyEmptySlots || inv.getItem(s) == null) slots.add(s);
        }
        Collections.shuffle(slots, rng);

        int idx = 0;
        double maceChance = tier == Tier.CORNUCOPIA ? HEAVY_MACE_CHANCE : HEAVY_MACE_CHANCE / 4.0;   // 1/4 outside the centre
        if (idx < slots.size() && rng.nextDouble() < maceChance) {
            inv.setItem(slots.get(idx++), heavyMace());
        }
        Set<String> usedIds = new HashSet<>();
        Set<String> usedArmour = new HashSet<>();
        // Flat extras on top of the normal roll (they do not use up the chest's item count). They go into the slots
        // after the first `count`, so they never overwrite a rolled item; worst case 10 + 5 + 2 + 9 = 26 < 27, and the
        // size check below stops them early if a refill only has a few empty slots.
        int extra = count;
        for (Material d : DIAMOND_PIECES) {
            if (rng.nextDouble() < diamondPieceChance && extra < slots.size()) {
                inv.setItem(slots.get(extra++), new ItemStack(d));
                String arm = armourSlot(d.name().toLowerCase(java.util.Locale.ROOT));
                if (arm != null) usedArmour.add(arm);
            }
        }
        if (rng.nextDouble() < tridentChance && extra < slots.size()) {
            inv.setItem(slots.get(extra++), enchanted(Material.TRIDENT, Enchantment.LOYALTY, 1));
        }
        if (rng.nextDouble() < multishotBookChance && extra < slots.size()) {
            inv.setItem(slots.get(extra++), book(Enchantment.MULTISHOT, 1));
        }
        for (RawExtra rx : raw) {
            if (rng.nextDouble() < rx.chance() && extra < slots.size()) {
                inv.setItem(slots.get(extra++), new ItemStack(rx.material(), between(rng, rx.min(), rx.max())));
            }
        }
        for (; idx < count && idx < slots.size(); idx++) {
            Entry e = rollDistinct(rng, tier, usedIds, usedArmour);
            if (e == null) break;
            usedIds.add(e.id);
            String arm = armourSlot(e.id);
            if (arm != null) usedArmour.add(arm);
            inv.setItem(slots.get(idx), e.make.apply(rng));
        }
    }

    private static String armourSlot(String id) {
        if (id.endsWith("_helmet")) return "helmet";
        if (id.endsWith("_chestplate")) return "chestplate";
        if (id.endsWith("_leggings")) return "leggings";
        if (id.endsWith("_boots")) return "boots";
        return null;
    }

    private static Entry rollDistinct(ThreadLocalRandom rng, Tier tier, Set<String> usedIds, Set<String> usedArmour) {
        int sum = 0;
        for (Entry e : ENTRIES) {
            int w = e.weight(tier);
            if (w <= 0 || usedIds.contains(e.id)) continue;
            String arm = armourSlot(e.id);
            if (arm != null && usedArmour.contains(arm)) continue;
            sum += w;
        }
        if (sum <= 0) {
            for (Entry e : ENTRIES) sum += e.weight(tier);
            if (sum <= 0) return null;
            int pick = rng.nextInt(sum);
            for (Entry e : ENTRIES) {
                int w = e.weight(tier);
                if (pick < w) return e;
                pick -= w;
            }
            return null;
        }
        int pick = rng.nextInt(sum);
        for (Entry e : ENTRIES) {
            int w = e.weight(tier);
            if (w <= 0 || usedIds.contains(e.id)) continue;
            String arm = armourSlot(e.id);
            if (arm != null && usedArmour.contains(arm)) continue;
            if (pick < w) return e;
            pick -= w;
        }
        return null;
    }

    private static ItemStack enchanted(Material m, Enchantment ench, int level) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.addEnchant(ench, level, true);
            it.setItemMeta(meta);
        }
        return it;
    }

    private static ItemStack book(Enchantment ench, int level) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        if (book.getItemMeta() instanceof EnchantmentStorageMeta meta) {
            meta.addStoredEnchant(ench, level, true);
            book.setItemMeta(meta);
        }
        return book;
    }

    private static ItemStack tippedArrow(PotionType type, int amount) {
        ItemStack it = new ItemStack(Material.TIPPED_ARROW, amount);
        if (it.getItemMeta() instanceof PotionMeta meta) {
            meta.setBasePotionType(type);
            it.setItemMeta(meta);
        }
        return it;
    }

    private static ItemStack potion(Material m, PotionType type) {
        ItemStack pot = new ItemStack(m);
        if (pot.getItemMeta() instanceof PotionMeta meta) {
            meta.setBasePotionType(type);
            pot.setItemMeta(meta);
        }
        return pot;
    }

    private static ItemStack tacticalTnt(int amount) {
        ItemStack tnt = new ItemStack(Material.TNT, amount);
        ItemMeta meta = tnt.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.RED + "Tactical TNT");
            meta.setLore(List.of(ChatColor.GRAY + "Auto-ignites on place • No terrain grief"));
            tnt.setItemMeta(meta);
        }
        return tnt;
    }

    private static ItemStack heavyMace() {
        ItemStack mace = new ItemStack(Material.MACE);
        ItemMeta meta = mace.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.LIGHT_PURPLE + "Heavy Mace");
            meta.setLore(List.of(ChatColor.GRAY + "Rare 1.21 smash weapon (capped damage)"));
            mace.setItemMeta(meta);
        }
        return mace;
    }
}
