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
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Sky Battle barrels (spec section 3). The generator's chest spots become barrels; opening one gives the rolled loot to
 * the whole team of the opener (see {@link MccSkyBattleGame#openBarrel}). Tables are the spec's proposed (GUESS) tables.
 */
final class MccLoot {
    private record E(int weight, Function<Random, ItemStack> make) {}

    private final Map<Long, String> barrels = new java.util.HashMap<>();
    private final Map<String, Integer> counts = new TreeMap<>();

    Map<String, Integer> counts() { return counts; }

    static long key(int x, int y, int z) { return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF); }

    String sample() { StringBuilder sb = new StringBuilder(); int n = 0; for (Map.Entry<Long, String> e : barrels.entrySet()) { if (!"spawn".equals(e.getValue())) continue; long k = e.getKey(); int x = (int) (k >> 38) << 6 >> 6, z = (int) ((k >> 12) & 0x3FFFFFF) << 6 >> 6, y = (int) (k & 0xFFF) << 20 >> 20; sb.append(e.getValue()).append("@").append(x).append(",").append(y).append(",").append(z).append(" "); } return sb.toString(); }
    boolean isBarrel(Block b) { return b != null && barrels.containsKey(key(b.getX(), b.getY(), b.getZ())); }
    String tierOf(Block b) { return barrels.get(key(b.getX(), b.getY(), b.getZ())); }
    void remove(Block b) { barrels.remove(key(b.getX(), b.getY(), b.getZ())); }

    /** After the map is placed: turn every chest spot into a barrel. */
    void onBuilt(World w, int baseY, MapModel m, Random rnd) {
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


    /** Skymart gold nodes beside the barrels (the generated map has almost no gold): block = 25 gold, ore = 5 gold. */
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
    // ------------------------------------------------------------------ tables

    private static E e(int w, Material m, int min, int max) {
        return new E(w, r -> new ItemStack(m, min + (max > min ? r.nextInt(max - min + 1) : 0)));
    }

    private static E e(int w, Function<Random, ItemStack> f) { return new E(w, f); }

    private static ItemStack pot(Material kind, PotionType t) {
        ItemStack it = new ItemStack(kind);
        if (it.getItemMeta() instanceof PotionMeta pm) { pm.setBasePotionType(t); it.setItemMeta(pm); }
        return it;
    }

    private static ItemStack ench(Material m, Enchantment en, int lvl) {
        ItemStack it = new ItemStack(m);
        ItemMeta im = it.getItemMeta();
        im.addEnchant(en, lvl, true);
        it.setItemMeta(im);
        return it;
    }

    private static List<E> spawnTable() {
        List<E> t = new ArrayList<>();
        t.add(e(3, Material.ARROW, 8, 16));
        t.add(e(3, Material.SNOWBALL, 8, 16));
        t.add(e(2, Material.TNT, 2, 4));
        t.add(e(2, Material.CREEPER_SPAWN_EGG, 1, 2));
        t.add(e(2, Material.COBWEB, 4, 8));
        t.add(e(1, Material.IRON_LEGGINGS, 1, 1));
        t.add(e(1, Material.IRON_BOOTS, 1, 1));
        t.add(e(1, r -> pot(Material.SPLASH_POTION, PotionType.HEALING)));
        return t;
    }

    private static List<E> outerTable() {
        List<E> t = spawnTable();
        t.add(e(1, Material.IRON_SWORD, 1, 1));
        t.add(e(1, Material.GOLDEN_APPLE, 1, 1));
        t.add(e(1, Material.ANVIL, 1, 1));
        t.add(e(1, r -> pot(Material.POTION, r.nextBoolean() ? PotionType.SWIFTNESS : PotionType.STRENGTH)));
        t.add(e(1, Material.FISHING_ROD, 1, 1));
        return t;
    }

    private static List<E> centreTable() {
        List<E> t = new ArrayList<>();
        t.add(e(2, Material.DIAMOND_CHESTPLATE, 1, 1));
        t.add(e(2, Material.DIAMOND_LEGGINGS, 1, 1));
        t.add(e(2, Material.DIAMOND_BOOTS, 1, 1));
        t.add(e(1, r -> ench(Material.BOW, Enchantment.POWER, 1)));
        t.add(e(1, Material.CROSSBOW, 1, 1));
        t.add(e(2, Material.ENDER_PEARL, 2, 4));
        t.add(e(2, Material.GOLDEN_APPLE, 2, 3));
        t.add(e(2, Material.TNT, 6, 10));
        t.add(e(1, Material.SCAFFOLDING, 16, 16));
        t.add(e(1, Material.LAVA_BUCKET, 1, 1));
        t.add(e(2, Material.ARROW, 12, 20));
        return t;
    }

    private static final List<E> SPAWN = spawnTable(), OUTER = outerTable(), CENTRE = centreTable();

    /** Roll the barrel of a tier ("spawn", "outer", "centre") into ready item stacks. */
    List<ItemStack> roll(String tier, Random rnd) {
        List<E> table;
        int stacks;
        switch (tier) {
            case "centre" -> { table = CENTRE; stacks = 4 + rnd.nextInt(3); }
            case "spawn" -> { table = SPAWN; stacks = 3 + rnd.nextInt(3); }
            default -> { table = OUTER; stacks = 4 + rnd.nextInt(3); }
        }
        int total = 0;
        for (E x : table) total += x.weight;
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < stacks; i++) {
            int r = rnd.nextInt(total);
            for (E x : table) {
                r -= x.weight;
                if (r < 0) { out.add(x.make.apply(rnd)); break; }
            }
        }
        return out;
    }
}
