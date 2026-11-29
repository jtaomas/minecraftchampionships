package com.mcm.games.hungergames;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Chest loot for MCC Survival Games (id: hungergames).
 *
 * <h2>Source of every entry</h2>
 * Everything in {@link #ENTRIES} is traceable to the saved MCC research. MCC has never published item weights, stack
 * sizes, per-tier chest counts or enchant levels, so those cannot be copied; where a number is ours it is marked
 * "ours" below and in the README section "Loot table sources". Source tags:
 * <ul>
 *   <li><b>SG1</b> = research/mcc_archive/survival_games/sg-1/notes.md section 1 "Loot" (MCC 31 + Hermit Takeover
 *       frames: iron helmet / iron armour pieces, chainmail, leather, stone/iron sword, bow, arrows "8+", fishing rod,
 *       steak, cooked porkchop, bread, cake, golden apple, healing potion, splash potion, oak planks, cobblestone) and
 *       its HUD section (water bucket in the hotbar).</li>
 *   <li><b>SG2</b> = sg-2/REFERENCE_IMAGES.md frame 020210 "inventory-spectral-arrow" (spectral arrows in the loot set).</li>
 *   <li><b>W31</b> = wiki History MCC 31 "iron chestplates and iron axes have been removed, and the frequency of other
 *       armour types and splash damage potions are increased".</li>
 *   <li><b>WTCC</b> = wiki History The Copper Crown "loot pool refreshed ... wind charges, chorus fruit and golden
 *       apples. Fire Aspect book is no longer included". (The copper armour, "sparks" and "orbs" of that update are not
 *       in Minecraft 1.21.1 or not identifiable, so they are not implemented; Fire Aspect is simply absent.)</li>
 *   <li><b>W19</b> = wiki History MCC 19 "Snowballs can now be found in chests".</li>
 *   <li><b>W14</b> = wiki History MCC 14 "Added boat to the chest lootable".</li>
 *   <li><b>W3</b> = wiki History MCC 3 "Elytra is removed from the chest lootable" (so none).</li>
 *   <li><b>HOUSE</b> = not MCC. Kept on the owner's instruction: Tactical TNT and the Heavy Mace.</li>
 * </ul>
 * Not in any MCC source, so removed from the old table: enchanted books, enchanted/plain crossbows, tipped arrows,
 * shields, ender pearls, diamond gear, golden/ gold armour, axes, cobwebs, lapis, swiftness/regeneration/wind-charged
 * potions, golden carrots. No chest item is enchanted, because no source gives an enchant level (players enchant at
 * the map's tables with infinite XP).
 */
public final class LootTable {
    public enum Tier {
        /** Outer chests: everything outside the central Cornucopia (distance &gt; 20 from the map centre). */
        OUTER,
        /** Cornucopia / centre chests (distance &lt;= 20 from the map centre). */
        CORNUCOPIA,
        /** "Good" chests (tower tops, hidden nooks, far edges): better than OUTER, below the centre. */
        GOOD
    }

    /** weights: {outer, centre}. Weight 0 = never in that tier. All weights are ours (MCC publishes none). */
    private record Entry(String source, int outerWeight, int centreWeight, java.util.function.Function<ThreadLocalRandom, ItemStack> make) {
        /** GOOD = the better of the two weights, except house TNT which stays centre-only. */
        int weight(Tier tier) {
            return switch (tier) {
                case OUTER -> outerWeight;
                case CORNUCOPIA -> centreWeight;
                case GOOD -> source.startsWith("HOUSE") ? 0 : Math.max(outerWeight, centreWeight);
            };
        }
    }

    /** Items per chest (ours; MCC publishes no counts). */
    private static final int OUTER_MIN = 4, OUTER_MAX = 7;
    private static final int CENTRE_MIN = 6, CENTRE_MAX = 9;
    private static final int GOOD_MIN = 5, GOOD_MAX = 8;
    /** HOUSE: Heavy Mace chance per centre chest fill (unchanged from the old table). */
    public static final double HEAVY_MACE_CHANCE = 0.04;

    private static final List<Entry> ENTRIES = new ArrayList<>();

    private static void add(String source, int outerWeight, int centreWeight, java.util.function.Function<ThreadLocalRandom, ItemStack> make) {
        ENTRIES.add(new Entry(source, outerWeight, centreWeight, make));
    }

    private static void add(String source, int outerWeight, int centreWeight, Material m) {
        add(source, outerWeight, centreWeight, r -> new ItemStack(m));
    }

    private static int between(ThreadLocalRandom r, int lo, int hi) {
        return lo + r.nextInt(hi - lo + 1);
    }

    static {
        // ---- weapons (SG1: "stone/iron sword, bow, arrows (stack of 8+), fishing rod"; SG2: spectral arrows)
        add("SG1 stone sword", 3, 1, Material.STONE_SWORD);
        add("SG1 iron sword", 1, 3, Material.IRON_SWORD);
        add("SG1 bow", 2, 2, Material.BOW);
        add("SG1 arrows (stack 8+; count 8-16 ours)", 3, 3, r -> new ItemStack(Material.ARROW, between(r, 8, 16)));
        add("SG2 spectral arrows (count 3-6 ours)", 1, 1, r -> new ItemStack(Material.SPECTRAL_ARROW, between(r, 3, 6)));
        add("SG1 fishing rod", 1, 1, Material.FISHING_ROD);

        // ---- armour (SG1: iron/chain/leather pieces; W31: no iron chestplate, other armour more frequent)
        add("SG1 leather helmet", 2, 1, Material.LEATHER_HELMET);
        add("SG1 leather chestplate", 2, 1, Material.LEATHER_CHESTPLATE);
        add("SG1 leather leggings", 2, 1, Material.LEATHER_LEGGINGS);
        add("SG1 leather boots", 2, 1, Material.LEATHER_BOOTS);
        add("SG1 chainmail helmet", 2, 2, Material.CHAINMAIL_HELMET);
        add("SG1 chainmail chestplate", 2, 2, Material.CHAINMAIL_CHESTPLATE);
        add("SG1 chainmail leggings", 2, 2, Material.CHAINMAIL_LEGGINGS);
        add("SG1 chainmail boots", 2, 2, Material.CHAINMAIL_BOOTS);
        add("SG1 iron helmet", 1, 2, Material.IRON_HELMET);
        add("SG1 iron leggings", 1, 2, Material.IRON_LEGGINGS);
        add("SG1 iron boots", 1, 2, Material.IRON_BOOTS);
        // W31: iron chestplate and iron axe are intentionally absent.

        // ---- food (SG1: steak, cooked porkchop, bread, cake; golden apple SG1 + WTCC). Counts ours.
        add("SG1 steak (count 2-4 ours)", 3, 2, r -> new ItemStack(Material.COOKED_BEEF, between(r, 2, 4)));
        add("SG1 cooked porkchop (count 2-4 ours)", 3, 2, r -> new ItemStack(Material.COOKED_PORKCHOP, between(r, 2, 4)));
        add("SG1 bread (count 3-5 ours)", 2, 1, r -> new ItemStack(Material.BREAD, between(r, 3, 5)));
        add("SG1 cake", 1, 1, Material.CAKE);
        add("SG1+WTCC golden apple", 1, 2, Material.GOLDEN_APPLE);

        // ---- potions (SG1: healing potion + splash potion; W31: splash damage potions more frequent => harming x2)
        add("SG1 healing potion", 1, 1, r -> potion(Material.POTION, PotionType.HEALING));
        add("SG1 splash healing", 1, 2, r -> potion(Material.SPLASH_POTION, PotionType.HEALING));
        add("W31 splash harming (weight doubled for 'increased frequency')", 2, 4, r -> potion(Material.SPLASH_POTION, PotionType.HARMING));

        // ---- blocks / utility (SG1: planks, cobblestone, water bucket; W19 snowballs; W14 boat; WTCC wind charge, chorus fruit)
        add("SG1 oak planks (count 6-10 ours)", 3, 1, r -> new ItemStack(Material.OAK_PLANKS, between(r, 6, 10)));
        add("SG1 cobblestone (count 6-10 ours)", 3, 1, r -> new ItemStack(Material.COBBLESTONE, between(r, 6, 10)));
        add("SG1 water bucket", 1, 1, Material.WATER_BUCKET);
        add("W19 snowballs (count 4-8 ours)", 2, 1, r -> new ItemStack(Material.SNOWBALL, between(r, 4, 8)));
        add("W14 oak boat", 1, 0, Material.OAK_BOAT);
        add("WTCC wind charges (count 3-6 ours)", 1, 1, r -> new ItemStack(Material.WIND_CHARGE, between(r, 3, 6)));
        add("WTCC chorus fruit (count 2-3 ours)", 1, 1, r -> new ItemStack(Material.CHORUS_FRUIT, between(r, 2, 3)));

        // ---- HOUSE (not MCC): Tactical TNT, centre chests only. Weight 1 of 0 outer / (total centre weight) per pick.
        add("HOUSE tactical TNT (count 1-2)", 0, 1, r -> tacticalTnt(between(r, 1, 2)));
    }

    private LootTable() {}

    /** Total weight of a tier, for odds reporting. */
    public static int totalWeight(Tier tier) {
        int sum = 0;
        for (Entry e : ENTRIES) sum += e.weight(tier);
        return sum;
    }

    /** Weight of the Tactical TNT entry in a tier. */
    public static int tntWeight(Tier tier) {
        for (Entry e : ENTRIES) {
            if (e.source.startsWith("HOUSE tactical TNT")) return tier == Tier.OUTER ? e.outerWeight : e.centreWeight;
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
        // HOUSE: Heavy Mace, centre chests only.
        if (tier == Tier.CORNUCOPIA && idx < slots.size() && rng.nextDouble() < HEAVY_MACE_CHANCE) {
            inv.setItem(slots.get(idx++), heavyMace());
        }
        int total = totalWeight(tier);
        for (; idx < count && idx < slots.size(); idx++) {
            inv.setItem(slots.get(idx), roll(rng, tier, total));
        }
    }

    private static ItemStack roll(ThreadLocalRandom rng, Tier tier, int total) {
        int pick = rng.nextInt(total);
        for (Entry e : ENTRIES) {
            int w = e.weight(tier);
            if (pick < w) return e.make.apply(rng);
            pick -= w;
        }
        return new ItemStack(Material.BREAD);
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
