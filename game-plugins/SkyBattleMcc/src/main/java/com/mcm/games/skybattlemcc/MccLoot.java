package com.mcm.games.skybattlemcc;

import com.mcm.games.skybattle.SkyModel;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Directional;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Sky Battle barrels (1.21.1 MCC-style team loot barrels). Opening one distributes distinct rolled stacks
 * to every living teammate. Supports spawn, outer belt, and centre tiers with modern combat &amp; utility gear.
 */
final class MccLoot {
    private record E(String key, int weight, Function<Random, ItemStack> make) {}

    private final Map<Long, String> barrels = new java.util.HashMap<>();
    private final Map<String, Integer> counts = new TreeMap<>();

    Map<String, Integer> counts() { return counts; }

    static long key(int x, int y, int z) { return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF); }

    String sample() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Long, String> e : barrels.entrySet()) {
            if (!"spawn".equals(e.getValue())) continue;
            long k = e.getKey();
            int x = (int) (k >> 38) << 6 >> 6, z = (int) ((k >> 12) & 0x3FFFFFF) << 6 >> 6, y = (int) (k & 0xFFF) << 20 >> 20;
            sb.append(e.getValue()).append("@").append(x).append(",").append(y).append(",").append(z).append(" ");
        }
        return sb.toString();
    }

    boolean isBarrel(Block b) { return b != null && barrels.containsKey(key(b.getX(), b.getY(), b.getZ())); }
    String tierOf(Block b) { return barrels.get(key(b.getX(), b.getY(), b.getZ())); }
    void remove(Block b) { barrels.remove(key(b.getX(), b.getY(), b.getZ())); }

    /** After the map is placed: turn every chest spot into a barrel. */
    private int generation;
    /** Bumped each time the barrels are placed again (a new round's map), so per-player opens reset. */
    int generation() { return generation; }

    /** The barrel was looted (it vanishes): stop treating that spot as a barrel. */
    void forget(org.bukkit.block.Block b) { barrels.remove(key(b.getX(), b.getY(), b.getZ())); }

    void onBuilt(World w, int baseY, MapModel m, Random rnd) {
        generation++;
        barrels.clear();
        counts.clear();
        for (MapModel.ChestSpot c : m.chests) {
            String tier = "mid".equals(c.variant()) ? "centre" : "spawn".equals(c.variant()) ? "spawn" : "outer";
            put(w, c.x(), baseY + c.y(), c.z(), tier);
        }
        if (m.sky != null) for (SkyModel.Dungeon d : m.sky.dungeons) put(w, d.chestX(), baseY + d.chestY(), d.chestZ(), "outer");
    }

    private void put(World w, int x, int y, int z, String tier) {
        Block b = w.getBlockAt(x, y, z);
        b.setType(Material.BARREL, false);
        if (b.getBlockData() instanceof Directional d) {
            d.setFacing(org.bukkit.block.BlockFace.UP);
            b.setBlockData(d, false);
        }
        barrels.put(key(x, y, z), tier);
        addNodes(w, x, y, z, tier);
        counts.merge(tier, 1, Integer::sum);
    }

    /** Skymart gold nodes beside the barrels (gold block = 25 gold, gold ore = 5 gold). */
    private void addNodes(World w, int x, int y, int z, String tier) {
        int placed = 0, want = "outer".equals(tier) ? 1 : "centre".equals(tier) ? 2 : 1;
        Material mat = "outer".equals(tier) ? Material.GOLD_BLOCK : Material.GOLD_ORE;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            if (placed >= want) break;
            Block n = w.getBlockAt(x + d[0], y, z + d[1]);
            if (!n.getType().isAir()) continue;
            if (!w.getBlockAt(x + d[0], y - 1, z + d[1]).getType().isSolid()) continue;
            n.setType(mat, false);
            placed++;
            counts.merge("gold-node", 1, Integer::sum);
        }
    }

    // ------------------------------------------------------------------ tables (1.21 MCC variety)

    private static E e(String key, int w, Material m, int min, int max) {
        return new E(key, w, r -> new ItemStack(m, min + (max > min ? r.nextInt(max - min + 1) : 0)));
    }

    private static E e(String key, int w, Function<Random, ItemStack> f) { return new E(key, w, f); }

    private static ItemStack pot(Material kind, PotionType t) {
        ItemStack it = new ItemStack(kind);
        if (it.getItemMeta() instanceof PotionMeta pm) { pm.setBasePotionType(t); it.setItemMeta(pm); }
        return it;
    }

    private static ItemStack tipped(PotionType t, int min, int max, Random r) {
        ItemStack it = new ItemStack(Material.TIPPED_ARROW, min + (max > min ? r.nextInt(max - min + 1) : 0));
        if (it.getItemMeta() instanceof PotionMeta pm) { pm.setBasePotionType(t); it.setItemMeta(pm); }
        return it;
    }

    private static ItemStack ench(Material m, Enchantment en, int lvl) {
        ItemStack it = new ItemStack(m);
        ItemMeta im = it.getItemMeta();
        if (im != null) { im.addEnchant(en, lvl, true); it.setItemMeta(im); }
        return it;
    }

    private static List<E> spawnTable() {
        List<E> t = new ArrayList<>();
        t.add(e("stone_sword", 2, Material.STONE_SWORD, 1, 1));
        t.add(e("stone_axe", 2, Material.STONE_AXE, 1, 1));
        t.add(e("arrows", 4, Material.ARROW, 8, 16));
        t.add(e("snowball", 3, Material.SNOWBALL, 8, 16));
        t.add(e("wind_charge", 3, Material.WIND_CHARGE, 3, 6));
        t.add(e("tnt", 3, Material.TNT, 2, 4));
        t.add(e("creeper", 2, Material.CREEPER_SPAWN_EGG, 1, 2));
        t.add(e("cobweb", 3, Material.COBWEB, 4, 6));
        t.add(e("scaffolding", 2, Material.SCAFFOLDING, 8, 14));
        t.add(e("iron_helmet", 1, Material.IRON_HELMET, 1, 1));
        t.add(e("iron_leggings", 2, Material.IRON_LEGGINGS, 1, 1));
        t.add(e("iron_boots", 2, r -> r.nextDouble() < 0.35
                ? ench(Material.IRON_BOOTS, Enchantment.FEATHER_FALLING, 1)
                : new ItemStack(Material.IRON_BOOTS)));
        t.add(e("steak", 2, Material.COOKED_BEEF, 3, 5));
        t.add(e("splash_heal", 2, r -> pot(Material.SPLASH_POTION, PotionType.HEALING)));
        return t;
    }

    private static List<E> outerTable() {
        List<E> t = new ArrayList<>(spawnTable());
        t.add(e("iron_sword", 3, Material.IRON_SWORD, 1, 1));
        t.add(e("iron_axe", 2, Material.IRON_AXE, 1, 1));
        t.add(e("iron_chestplate", 2, Material.IRON_CHESTPLATE, 1, 1));
        t.add(e("shield", 2, Material.SHIELD, 1, 1));
        t.add(e("bow", 2, Material.BOW, 1, 1));
        t.add(e("crossbow", 2, r -> ench(Material.CROSSBOW, Enchantment.QUICK_CHARGE, 1)));
        t.add(e("tipped_harm", 2, r -> tipped(PotionType.HARMING, 3, 6, r)));
        t.add(e("ender_pearl", 2, Material.ENDER_PEARL, 1, 2));
        t.add(e("gapple", 3, Material.GOLDEN_APPLE, 1, 2));
        t.add(e("anvil", 1, Material.ANVIL, 1, 1));
        t.add(e("splash_buff", 2, r -> pot(Material.SPLASH_POTION, r.nextBoolean() ? PotionType.SWIFTNESS : PotionType.REGENERATION)));
        t.add(e("splash_debuff", 2, r -> pot(Material.SPLASH_POTION, r.nextBoolean() ? PotionType.HARMING : PotionType.POISON)));
        t.add(e("fishing_rod", 2, Material.FISHING_ROD, 1, 1));
        return t;
    }

    private static List<E> centreTable() {
        List<E> t = new ArrayList<>();
        t.add(e("dia_helmet", 2, r -> ench(Material.DIAMOND_HELMET, Enchantment.PROTECTION, 1)));
        t.add(e("dia_chestplate", 3, Material.DIAMOND_CHESTPLATE, 1, 1));
        t.add(e("dia_leggings", 2, Material.DIAMOND_LEGGINGS, 1, 1));
        t.add(e("dia_boots", 2, r -> ench(Material.DIAMOND_BOOTS, Enchantment.FEATHER_FALLING, 2)));
        t.add(e("dia_sword", 2, Material.DIAMOND_SWORD, 1, 1));
        t.add(e("kb_sword", 2, r -> ench(Material.IRON_SWORD, Enchantment.KNOCKBACK, 1)));
        t.add(e("dia_axe", 2, Material.DIAMOND_AXE, 1, 1));
        t.add(e("bow_pwr", 2, r -> ench(Material.BOW, Enchantment.POWER, 1)));
        t.add(e("crossbow_ms", 2, r -> ench(Material.CROSSBOW, Enchantment.MULTISHOT, 1)));
        t.add(e("arrows", 3, Material.ARROW, 12, 20));
        t.add(e("tipped_harm", 2, r -> tipped(PotionType.HARMING, 5, 8, r)));
        t.add(e("ender_pearl", 4, Material.ENDER_PEARL, 2, 4));
        t.add(e("gapple", 3, Material.GOLDEN_APPLE, 2, 3));
        t.add(e("totem", 1, Material.TOTEM_OF_UNDYING, 1, 1));
        t.add(e("wind_charge", 3, Material.WIND_CHARGE, 6, 10));
        t.add(e("tnt", 3, Material.TNT, 5, 9));
        t.add(e("creeper", 2, Material.CREEPER_SPAWN_EGG, 2, 3));
        t.add(e("scaffolding", 2, Material.SCAFFOLDING, 16, 16));
        t.add(e("lava", 2, Material.LAVA_BUCKET, 1, 1));
        t.add(e("splash_heal2", 3, r -> pot(Material.SPLASH_POTION, PotionType.STRONG_HEALING)));
        t.add(e("splash_harm2", 2, r -> pot(Material.SPLASH_POTION, PotionType.STRONG_HARMING)));
        t.add(e("lingering_regen", 1, r -> pot(Material.LINGERING_POTION, PotionType.REGENERATION)));
        return t;
    }

    private static final List<E> SPAWN = spawnTable(), OUTER = outerTable(), CENTRE = centreTable();

    /** Roll distinct stacks for a barrel tier ("spawn", "outer", "centre"). */
    List<ItemStack> roll(String tier, Random rnd) {
        List<E> table;
        int stacks;
        switch (tier) {
            case "centre" -> { table = CENTRE; stacks = 5 + rnd.nextInt(3); }
            case "spawn" -> { table = SPAWN; stacks = 4 + rnd.nextInt(2); }
            default -> { table = OUTER; stacks = 5 + rnd.nextInt(2); }
        }
        Set<String> picked = new HashSet<>();
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < stacks; i++) {
            int total = 0;
            for (E x : table) if (!picked.contains(x.key)) total += x.weight;
            if (total <= 0) break;
            int r = rnd.nextInt(total);
            for (E x : table) {
                if (picked.contains(x.key)) continue;
                r -= x.weight;
                if (r < 0) {
                    picked.add(x.key);
                    out.add(x.make.apply(rnd));
                    break;
                }
            }
        }
        return out;
    }
}
