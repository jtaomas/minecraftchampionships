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
        nodeGoldBlocks.clear();
        for (MapModel.ChestSpot c : m.chests) {
            String tier = "mid".equals(c.variant()) ? "centre" : "spawn".equals(c.variant()) ? "spawn" : "outer";
            put(w, c.x(), baseY + c.y(), c.z(), tier);
        }
        if (m.sky != null) for (SkyModel.Dungeon d : m.sky.dungeons) put(w, d.chestX(), baseY + d.chestY(), d.chestZ(), "outer");
        diamondsUnderGold(w, baseY, m);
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

    /** Gold blocks this class placed beside barrels this round (world coordinates), for {@link #diamondsUnderGold}. */
    private final List<int[]> nodeGoldBlocks = new ArrayList<>();

    /**
     * Skymart gold nodes beside the barrels, MCC's three gold blocks (wiki: gold ore = 5, raw gold = 10, gold block = 25).
     * owner 2026-12-15 ("raw gold blocks must actually be on the map"): spawn barrels get a gold ore and a raw gold block,
     * outer barrels a gold block (as before), centre barrels two raw gold blocks (were two gold ores).
     */
    private void addNodes(World w, int x, int y, int z, String tier) {
        Material[] want = switch (tier) {
            case "outer" -> new Material[]{Material.GOLD_BLOCK};
            case "centre" -> new Material[]{Material.RAW_GOLD_BLOCK, Material.RAW_GOLD_BLOCK};
            default -> new Material[]{Material.GOLD_ORE, Material.RAW_GOLD_BLOCK};
        };
        int placed = 0;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            if (placed >= want.length) break;
            Block n = w.getBlockAt(x + d[0], y, z + d[1]);
            if (!n.getType().isAir()) continue;
            if (!w.getBlockAt(x + d[0], y - 1, z + d[1]).getType().isSolid()) continue;
            Material mat = want[placed];
            n.setType(mat, false);
            placed++;
            if (mat == Material.GOLD_BLOCK) nodeGoldBlocks.add(new int[]{n.getX(), n.getY(), n.getZ()});
            counts.merge(mat == Material.GOLD_ORE ? "gold-ore" : mat == Material.RAW_GOLD_BLOCK ? "raw-gold" : "gold-block", 1, Integer::sum);
        }
    }

    /**
     * owner 2026-12-15: MCC hides a diamond node under (nearly) every large gold deposit. Every deposit = a gold block or a
     * group of touching gold blocks (the map's own gold plus the barrel-side gold blocks); its lowest block whose support
     * is plain solid map floor gets that support swapped for diamond ore (1 diamond, mined like the gold). Deposits that
     * float (nothing solid under them) get none.
     */
    private void diamondsUnderGold(World w, int baseY, MapModel m) {
        Map<Long, int[]> gold = new java.util.HashMap<>();
        m.blocks.forEach((x, y, z, b) -> {
            if (b.endsWith("gold_block") && !b.contains("raw_gold")) gold.put(key(x, baseY + y, z), new int[]{x, baseY + y, z});
        });
        for (int[] g : nodeGoldBlocks) gold.put(key(g[0], g[1], g[2]), g);
        Set<Long> seen = new HashSet<>();
        List<Block> spots = new ArrayList<>();
        for (Map.Entry<Long, int[]> start : gold.entrySet()) {
            if (!seen.add(start.getKey())) continue;
            // flood the deposit (26-neighbourhood)
            List<int[]> dep = new ArrayList<>();
            java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<>();
            todo.add(start.getValue());
            while (!todo.isEmpty()) {
                int[] c = todo.poll();
                dep.add(c);
                for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                    long k = key(c[0] + dx, c[1] + dy, c[2] + dz);
                    int[] n = gold.get(k);
                    if (n != null && seen.add(k)) todo.add(n);
                }
            }
            dep.sort(java.util.Comparator.comparingInt((int[] c) -> c[1]).thenComparingInt(c -> c[0]).thenComparingInt(c -> c[2]));
            for (int[] c : dep) {
                Block g = w.getBlockAt(c[0], c[1], c[2]);
                if (g.getType() != Material.GOLD_BLOCK) continue;
                Block under = g.getRelative(org.bukkit.block.BlockFace.DOWN);
                Material t = under.getType();
                if (!t.isSolid() || !t.isOccluding() || t == Material.BARREL || NODE.contains(t)) continue;
                spots.add(under);
                break;
            }
        }
        // owner 2026-12-18: diamonds were everywhere; only every second deposit (in a fixed map order) gets one
        spots.sort(java.util.Comparator.comparingInt(Block::getX).thenComparingInt(Block::getZ).thenComparingInt(Block::getY));
        for (int i = 0; i < spots.size(); i += 2) {
            spots.get(i).setType(Material.DIAMOND_ORE, false);
            counts.merge("diamond-ore", 1, Integer::sum);
        }
    }

    private static final Set<Material> NODE = Set.of(Material.GOLD_BLOCK, Material.RAW_GOLD_BLOCK, Material.GOLD_ORE,
            Material.DEEPSLATE_GOLD_ORE, Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE, Material.DIAMOND_BLOCK);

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

    /**
     * MCC "Team Barrel" pool (evidence: research/mcc_archive/sky_battle/sb-3/NOTES.md). One table for every barrel:
     * MCC has no spawn/mid tiers. Gear (swords, armour, bows, crossbows) is bought at the Skymart and steak is the
     * start kit, so none of those are loot. Wiki: "potions, golden apples, cobwebs, TNT, creeper eggs, and anvils".
     * Footage (Purpled POV, MCC AZ): barrel = 2 stacks, e.g. 2 creeper eggs + anvil; 1 golden apple + 5 snowballs.
     */
    private static List<E> mccTable() {
        List<E> t = new ArrayList<>();
        t.add(e("creeper", 4, Material.CREEPER_SPAWN_EGG, 2, 2));
        t.add(e("anvil", 3, Material.ANVIL, 1, 1));
        t.add(e("gapple", 4, Material.GOLDEN_APPLE, 1, 1));
        t.add(e("snowball", 4, Material.SNOWBALL, 5, 5));
        t.add(e("cobweb", 3, Material.COBWEB, 4, 6));
        t.add(e("tnt", 3, Material.TNT, 2, 4));
        t.add(e("splash_heal", 2, r -> pot(Material.SPLASH_POTION, PotionType.HEALING)));
        t.add(e("splash_harm", 2, r -> pot(Material.SPLASH_POTION, PotionType.HARMING)));
        return t;
    }

    private static final List<E> TABLE = mccTable();

    /** Roll distinct stacks for a barrel tier ("spawn", "outer", "centre"). */
    List<ItemStack> roll(String tier, Random rnd) {
        List<E> table = TABLE;
        int stacks = rnd.nextInt(10) < 3 ? 3 : 2;   // MCC barrels showed 2 stacks each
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
