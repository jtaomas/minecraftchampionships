package com.mcm.games.skybattle.map;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Every Sky Battle island template (our own designs). Frame: walking surface y = 0, front (towards mid) = -z.
 * Rule from the owner: islands are built from weak blocks (no metal/gem blocks); logs only on the rare
 * enchanting grove. Ores appear only where the theme calls for them (cave islands, the grove's lapis).
 */
public final class Islands {
    private Islands() {}

    static final String LANTERN = "lantern[hanging=false,waterlogged=false]";
    static final String HANG_LANTERN = "lantern[hanging=true,waterlogged=false]";
    static final String SOUL_LANTERN = "soul_lantern[hanging=false,waterlogged=false]";
    static final String WATER = "water[level=0]";

    interface Mask { double m(int x, int z); }   // 0 centre .. 1 edge, >= 1 outside

    static Mask round(double rx, double rz, double wobble, long seed) {
        return (x, z) -> {
            double d = Math.sqrt((x * x) / (rx * rx) + (z * z) / (rz * rz));
            return d + (Noise.value2(x * 0.45, z * 0.45, seed) - 0.5) * wobble;
        };
    }

    /**
     * Floating island body: surface at {@code top}, soil layers, then rock tapering to a point {@code depth}
     * below the surface, with ragged stalactite drips underneath.
     */
    static void body(Tpl t, int r, Mask mask, int top, double depth, long seed,
                     Noise.Pal surface, Noise.Pal soil, int soilDepth, Noise.Pal rock) {
        for (int x = -r - 2; x <= r + 2; x++)
            for (int z = -r - 2; z <= r + 2; z++) {
                double m = mask.m(x, z);
                if (m >= 1) continue;
                double fall = Math.pow(Math.max(0, 1 - m), 0.85);
                int total = 1 + (int) Math.round((soilDepth + depth) * fall
                        + (Noise.value2(x * 0.7 + 3, z * 0.7, seed + 5) - 0.5) * 2.0);
                if (Noise.hash01(x, 7, z, seed + 9) < 0.22 * fall) total += 1 + (int) (Noise.hash01(x, 8, z, seed) * 4);
                int bottom = top - Math.max(1, total);
                for (int y = top; y >= bottom; y--) {
                    String b;
                    if (y == top) b = surface.at(x, y, z, seed);
                    else if (y >= top - soilDepth) b = soil.at(x, y, z, seed + 1);
                    else b = rock.at(x, y, z, seed + 2);
                    t.set(x, y, z, b);
                }
            }
    }

    /** Water source on rim cells that face the void, so a one-block waterfall pours off the edge. */
    static void waterfalls(Tpl t, int r, int count, long seed) {
        List<int[]> rim = new ArrayList<>();
        for (int x = -r - 2; x <= r + 2; x++)
            for (int z = -r - 2; z <= r + 2; z++) {
                if (!t.has(x, 0, z) || t.has(x, 1, z)) continue;
                int open = 0, solid = 0;
                int[][] n = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                for (int[] d : n) { if (t.has(x + d[0], 0, z + d[1])) solid++; else open++; }
                if (open == 1 && solid == 3 && t.has(x, -1, z)) rim.add(new int[]{x, z});
            }
        rim.sort((a, b) -> Double.compare(Noise.hash01(a[0], 3, a[1], seed), Noise.hash01(b[0], 3, b[1], seed)));
        List<int[]> used = new ArrayList<>();
        for (int[] c : rim) {
            if (used.size() >= count) break;
            boolean far = true;
            for (int[] u : used) if (Math.abs(u[0] - c[0]) + Math.abs(u[1] - c[1]) < 6) far = false;
            if (!far) continue;
            t.set(c[0], 0, c[1], WATER);
            used.add(c);
        }
    }

    /** Small flowers / grass on grass blocks (decoration only). */
    static void scatterPlants(Tpl t, int r, double chance, long seed, String... plants) {
        int i = 0;
        for (int x = -r - 1; x <= r + 1; x++)
            for (int z = -r - 1; z <= r + 1; z++) {
                String s = t.get(x, 0, z);
                if (s == null || !s.startsWith("minecraft:grass_block") || t.has(x, 1, z)) continue;
                if (Noise.hash01(x, 1, z, seed) < chance) t.set(x, 1, z, plants[(i++) % plants.length]);
            }
    }

    /**
     * Ore veins: {@code veins} clusters of {@code minSize..maxSize} connected ore blocks, each grown from a start cell
     * through host rock. {@code start}: 1 = the start cell touches air (a vein showing on a cave wall), 2 = the start
     * cell is enclosed (a hidden vein), 0 = either. Veins keep 2 blocks from other ores. Returns blocks placed.
     */
    static int veins(Tpl t, long seed, String ore, int veins, int minSize, int maxSize, int yMin, int yMax,
                     Set<String> host, int start, int maxR, List<int[]> placed) {
        List<int[]> cand = new ArrayList<>();
        for (long k : t.blocks.keySet()) {
            int x = Tpl.kx(k), y = Tpl.ky(k), z = Tpl.kz(k);
            if (y < yMin || y > yMax || Math.abs(x) > maxR || Math.abs(z) > maxR || !host.contains(t.blocks.get(k))) continue;
            boolean enc = enclosed(t, x, y, z);
            if (start == 1 && enc || start == 2 && !enc) continue;
            cand.add(new int[]{x, y, z});
        }
        cand.sort((a, b) -> Double.compare(Noise.hash01(a[0], a[1], a[2], seed), Noise.hash01(b[0], b[1], b[2], seed)));
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        int made = 0, total = 0;
        for (int[] c : cand) {
            if (made >= veins) break;
            boolean near = false;
            for (int[] p : placed) if (Math.abs(p[0] - c[0]) + Math.abs(p[1] - c[1]) + Math.abs(p[2] - c[2]) < 3) { near = true; break; }
            if (near || !isHost(host, t.get(c[0], c[1], c[2]))) continue;
            int size = minSize + (int) (Noise.hash01(c[0], c[1] + 5, c[2], seed) * (maxSize - minSize + 1));
            List<int[]> vein = new ArrayList<>();
            vein.add(c);
            t.set(c[0], c[1], c[2], ore);
            for (int g = 0; vein.size() < size && g < size * 8; g++) {
                int[] from = vein.get((int) (Noise.hash01(g, 1, made, seed) * vein.size()));
                int[] d = dirs[(int) (Noise.hash01(g, 2, made, seed) * 6)];
                int nx = from[0] + d[0], ny = from[1] + d[1], nz = from[2] + d[2];
                if (ny < yMin - 1 || ny > yMax + 1 || !isHost(host, t.get(nx, ny, nz))) continue;
                t.set(nx, ny, nz, ore);
                vein.add(new int[]{nx, ny, nz});
            }
            placed.addAll(vein);
            total += vein.size();
            made++;
        }
        return total;
    }

    /**
     * Single ores buried by exactly one block: the ore is fully enclosed, and along at least one of the 6 directions
     * the next block is rock and the one after it is air (one block to mine before the ore shows).
     */
    static int buriedOne(Tpl t, long seed, String ore, int count, int yMin, int yMax, Set<String> host, int maxR,
                         List<int[]> placed) {
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        List<int[]> cand = new ArrayList<>();
        for (long k : t.blocks.keySet()) {
            int x = Tpl.kx(k), y = Tpl.ky(k), z = Tpl.kz(k);
            if (y < yMin || y > yMax || Math.abs(x) > maxR || Math.abs(z) > maxR || !host.contains(t.blocks.get(k))) continue;
            if (!enclosed(t, x, y, z)) continue;
            boolean one = false;
            for (int[] d : dirs)
                if (t.has(x + d[0], y + d[1], z + d[2]) && !t.has(x + 2 * d[0], y + 2 * d[1], z + 2 * d[2])) one = true;
            if (one) cand.add(new int[]{x, y, z});
        }
        cand.sort((a, b) -> Double.compare(Noise.hash01(a[0], a[1], a[2], seed), Noise.hash01(b[0], b[1], b[2], seed)));
        int n = 0;
        for (int[] c : cand) {
            if (n >= count) break;
            boolean near = false;
            for (int[] p : placed) if (Math.abs(p[0] - c[0]) + Math.abs(p[1] - c[1]) + Math.abs(p[2] - c[2]) < 3) { near = true; break; }
            if (near) continue;
            t.set(c[0], c[1], c[2], ore);
            placed.add(c);
            n++;
        }
        return n;
    }

    static boolean isHost(Set<String> host, String b) { return b != null && host.contains(b); }

    /** Diamond ores in one cave island: 3-6, rolled per island (owner: teams of 4 mine a long time for them). */
    static int diamondCount(long seed) { return 3 + (int) (Noise.hash01(11, 22, 33, seed) * 4); }

    /** True when all 6 neighbours are blocks (ore hidden inside the rock). */
    static boolean enclosed(Tpl t, int x, int y, int z) {
        return t.has(x + 1, y, z) && t.has(x - 1, y, z) && t.has(x, y + 1, z) && t.has(x, y - 1, z)
                && t.has(x, y, z + 1) && t.has(x, y, z - 1);
    }

    /**
     * Replace {@code count} host blocks in the y band with {@code ore}. {@code hidden}: only fully enclosed cells.
     * Cells are chosen by a seeded hash; ores keep {@code spacing} blocks apart.
     */
    static int ores(Tpl t, long seed, String ore, int count, int yMin, int yMax, Set<String> host, boolean hidden,
                    int spacing, List<int[]> placed, int maxR) {
        List<int[]> cand = new ArrayList<>();
        for (long k : t.blocks.keySet()) {
            int x = Tpl.kx(k), y = Tpl.ky(k), z = Tpl.kz(k);
            if (y < yMin || y > yMax || Math.abs(x) > maxR || Math.abs(z) > maxR) continue;
            if (!host.contains(t.blocks.get(k))) continue;
            if (hidden && !enclosed(t, x, y, z)) continue;
            cand.add(new int[]{x, y, z});
        }
        cand.sort((a, b) -> Double.compare(Noise.hash01(a[0], a[1], a[2], seed), Noise.hash01(b[0], b[1], b[2], seed)));
        int n = 0;
        for (int[] c : cand) {
            if (n >= count) break;
            boolean ok = true;
            for (int[] p : placed)
                if (Math.abs(p[0] - c[0]) + Math.abs(p[1] - c[1]) + Math.abs(p[2] - c[2]) < spacing) { ok = false; break; }
            if (!ok) continue;
            t.set(c[0], c[1], c[2], ore);
            placed.add(c);
            n++;
        }
        return n;
    }

    // =================================================================== SPAWN

    /**
     * Team spawn island (~11 across): deep grass/dirt so saplings can go anywhere, one loot chest, and a covered
     * trader's corner at the back for the log-trading villager. Team-coloured concrete roof and front trim.
     */
    public static Tpl spawn(long seed) {
        Tpl t = new Tpl("spawn");
        t.radius = 6;
        Noise.Pal grass = new Noise.Pal("grass_block[snowy=false]", 1);
        Noise.Pal dirt = new Noise.Pal("dirt", 6, "coarse_dirt", 1);
        Noise.Pal rock = new Noise.Pal("stone", 4, "andesite", 2, "dirt", 2, "cobblestone", 1);
        body(t, 6, round(5.6, 5.6, 0.16, seed), 0, 6.5, seed, grass, dirt, 3, rock);
        // trader's corner at the back (+z): stone-brick floor, two wall posts, team-concrete roof, lantern
        for (int x = -1; x <= 1; x++) for (int z = 3; z <= 4; z++) t.set(x, 0, z, "stone_bricks");
        for (int x = -1; x <= 1; x += 2) {
            t.set(x, 1, 4, "cobblestone_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
            t.set(x, 2, 4, "cobblestone_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
        }
        for (int x = -2; x <= 2; x++) for (int z = 3; z <= 5; z++) {
            if (Math.abs(x) == 2 && z == 5) continue;
            t.marker(x, 3, z, "_concrete");
        }
        t.set(0, 2, 3, "chain[axis=y,waterlogged=false]");
        t.set(0, 1, 3, null);
        t.villagers.add(new int[]{0, 1, 4});
        t.set(0, 2, 4, HANG_LANTERN);
        t.set(-1, 1, 3, "potted_dandelion");
        t.set(1, 1, 3, "potted_poppy");
        // loot chest front-right
        t.chest(3, 1, -1, "west", "spawn");
        // team trim at the front rim
        for (int x = -2; x <= 2; x++) {
            int z = -5;
            while (z < 0 && !t.has(x, 0, z)) z++;
            if (t.has(x, 0, z)) t.marker(x, 0, z, "_concrete");
        }
        int[][] sp = {{0, -2}, {-2, -1}, {2, -1}, {-1, 1}, {1, 1}};
        for (int[] s : sp) t.spawns.add(new int[]{s[0], 1, s[1]});
        scatterPlants(t, 6, 0.10, seed + 3, "short_grass", "short_grass", "dandelion");
        return t;
    }

    // =================================================================== MID

    /**
     * The Commons (~31 across): grass outer ring, a patterned stone plaza, a stepped dais with 4 chests, four
     * broken stone pillars with a chest each, boulders for cover, four rim waterfalls. 8 chests (table "mid").
     */
    public static Tpl mid(long seed) {
        Tpl t = new Tpl("mid");
        t.radius = 16;
        Noise.Pal grass = new Noise.Pal("grass_block[snowy=false]", 8, "coarse_dirt", 1, "moss_block", 1);
        Noise.Pal dirt = new Noise.Pal("dirt", 5, "coarse_dirt", 1);
        Noise.Pal rock = new Noise.Pal("stone", 5, "andesite", 3, "cobblestone", 2, "tuff", 1.5, "gravel", 0.5);
        body(t, 16, round(15.5, 15.5, 0.08, seed), 0, 14, seed, grass, dirt, 2, rock);
        // plaza
        for (int x = -9; x <= 9; x++)
            for (int z = -9; z <= 9; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d > 9.3 || !t.has(x, 0, z)) continue;
                String b;
                if (d > 8.4) b = "polished_andesite";
                else if (Math.abs(d - 6) < 0.6) b = "chiseled_stone_bricks";
                else if ((x + z & 1) == 0) b = Noise.hash01(x, 0, z, seed) < 0.2 ? "cracked_stone_bricks" : "stone_bricks";
                else b = Noise.hash01(x, 0, z, seed + 1) < 0.25 ? "mossy_stone_bricks" : "andesite";
                t.set(x, 0, z, b);
            }
        // stepped dais (top at y = 1, |x|,|z| <= 2), stairs all round at y = 1
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) t.set(x, 1, z, (x + z & 1) == 0 ? "polished_andesite" : "stone_bricks");
        for (int i = -2; i <= 2; i++) {
            t.set(i, 1, -3, Bs.stairs("stone_brick", "south", false));
            t.set(i, 1, 3, Bs.stairs("stone_brick", "north", false));
            t.set(-3, 1, i, Bs.stairs("stone_brick", "east", false));
            t.set(3, 1, i, Bs.stairs("stone_brick", "west", false));
        }
        t.chest(0, 2, -2, "north", "mid");
        t.chest(0, 2, 2, "south", "mid");
        t.chest(-2, 2, 0, "west", "mid");
        t.chest(2, 2, 0, "east", "mid");
        t.set(0, 2, 0, "stone_brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
        t.set(0, 3, 0, "stone_brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
        t.set(0, 4, 0, LANTERN);
        // four broken pillars at the diagonals, chest at the foot facing the centre
        int[][] pil = {{7, 7}, {-7, 7}, {7, -7}, {-7, -7}};
        Noise.Pal pp = new Noise.Pal("stone_bricks", 4, "mossy_stone_bricks", 2, "cracked_stone_bricks", 2, "andesite", 1);
        for (int p = 0; p < 4; p++) {
            int px = pil[p][0], pz = pil[p][1];
            int sx = Integer.signum(px), sz = Integer.signum(pz);
            int h = 4 + (int) (Noise.hash01(p, 0, 0, seed) * 4);
            for (int dx = 0; dx <= 1; dx++) for (int dz = 0; dz <= 1; dz++) {
                int hh = h - (dx + dz == 2 ? 2 : dx + dz == 1 ? (int) (Noise.hash01(px + dx, 1, pz + dz, seed) * 2) : 0);
                for (int y = 1; y <= hh; y++) t.set(px + dx * sx, y, pz + dz * sz, pp.at(px + dx, y, pz + dz, seed));
            }
            t.chest(px - sx, 1, pz, sx > 0 ? "west" : "east", "mid");
            t.set(px - sx, 1, pz - sz, "mossy_cobblestone_slab[type=bottom,waterlogged=false]");
        }
        // boulders (cover) on the grass ring between the pillars
        int[][] bould = {{12, 0}, {-12, 1}, {1, 12}, {0, -12}};
        Noise.Pal bp = new Noise.Pal("andesite", 3, "stone", 2, "cobblestone", 2, "mossy_cobblestone", 1);
        for (int[] b : bould)
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = 1; y <= 2; y++) {
                if (y == 2 && Math.abs(dx) + Math.abs(dz) > 1) continue;
                if (Math.abs(dx) + Math.abs(dz) == 2 && Noise.hash01(b[0] + dx, y, b[1] + dz, seed) < 0.5) continue;
                if (t.has(b[0] + dx, 0, b[1] + dz)) t.set(b[0] + dx, y, b[1] + dz, bp.at(b[0] + dx, y, b[1] + dz, seed));
            }
        // lantern posts on the plaza rim
        for (int a = 0; a < 8; a++) {
            double ang = Math.PI / 8 + a * Math.PI / 4;
            int x = (int) Math.round(Math.cos(ang) * 9.6), z = (int) Math.round(Math.sin(ang) * 9.6);
            if (!t.has(x, 0, z) || t.has(x, 1, z)) continue;
            t.set(x, 1, z, "cobblestone_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
            t.set(x, 2, z, LANTERN);
        }
        scatterPlants(t, 16, 0.14, seed + 7, "short_grass", "short_grass", "poppy", "cornflower", "oxeye_daisy");
        waterfalls(t, 16, 4, seed + 11);
        return t;
    }

    // =================================================================== CAVES (ores, no loot chest except a small cache)

    static final Set<String> ROCK = Set.of("minecraft:stone", "minecraft:andesite", "minecraft:tuff", "minecraft:cobblestone",
            "minecraft:diorite", "minecraft:calcite", "minecraft:granite");
    static final Set<String> DEEP = Set.of("minecraft:deepslate", "minecraft:cobbled_deepslate", "minecraft:tuff");

    /** Fills a solid rock lump: rock above {@code deepFrom}, deepslate below. Ellipsoid-ish with noise. */
    static void lump(Tpl t, int rx, int rz, int topY, int botY, long seed, Noise.Pal upper, Noise.Pal deep, int deepFrom) {
        for (int x = -rx - 2; x <= rx + 2; x++)
            for (int z = -rz - 2; z <= rz + 2; z++)
                for (int y = botY - 2; y <= topY; y++) {
                    double hy = y >= 0 ? (double) y / Math.max(1, topY + 1) : (double) y / (botY - 1);
                    double rr = y >= 0 ? 1 - hy * hy * 0.8 : Math.pow(Math.max(0, 1 - hy), 0.75);
                    double d = Math.sqrt((double) x * x / (rx * rx) + (double) z * z / (rz * rz))
                            + (Noise.value2(x * 0.35 + y * 0.2, z * 0.35, seed + 3) - 0.5) * 0.35;
                    if (d >= rr) continue;
                    t.set(x, y, z, y <= deepFrom ? deep.at(x, y, z, seed + 4) : upper.at(x, y, z, seed + 5));
                }
    }

    /**
     * Dripstone Hollow: pale calcite/stone rock (~13 across) with a wide arch in the front into a grotto full of
     * dripstone; coal-rich walls with some iron (no copper: it is useless here), three diamond ores sealed in the deepslate keel.
     */
    public static Tpl caveDripstone(long seed) {
        Tpl t = new Tpl("cave_dripstone");
        t.radius = 7;
        Noise.Pal upper = new Noise.Pal("stone", 3, "calcite", 2, "dripstone_block", 2, "andesite", 1, "diorite", 1);
        Noise.Pal deep = new Noise.Pal("deepslate", 5, "tuff", 2, "cobbled_deepslate", 1);
        lump(t, 6, 6, 2, -16, seed, upper, deep, -9);
        for (long k : new ArrayList<>(t.blocks.keySet())) {
            int x = Tpl.kx(k), y = Tpl.ky(k), z = Tpl.kz(k);
            if (!t.has(x, y + 1, z) && y >= -2) t.set(x, y, z, Noise.hash01(x, y, z, seed + 2) < 0.6 ? "moss_block" : "rooted_dirt");
        }
        // grotto: ellipsoid open to the front (-z)
        for (int x = -4; x <= 4; x++) for (int z = -8; z <= 3; z++) for (int y = -6; y <= 0; y++) {
            double d = Math.sqrt(x * x / 11.0 + (z + 1) * (z + 1) / 13.0 + (y + 3) * (y + 3) / 7.0)
                    + (Noise.value2(x * 0.6, z * 0.6 + y * 0.3, seed + 8) - 0.5) * 0.25;
            if (d < 1) t.set(x, y, z, null);
        }
        // a walk-in floor lip at the front
        for (int x = -2; x <= 2; x++) for (int z = -7; z <= -4; z++) if (!t.has(x, -6, z)) t.set(x, -6, z, "dripstone_block");
        // dripstone formations hanging from the grotto ceiling and rising from the floor
        for (int x = -3; x <= 3; x++) for (int z = -4; z <= 2; z++) {
            double h = Noise.hash01(x, 9, z, seed + 12);
            if (h > 0.25) continue;
            int ceil = -6;
            while (ceil <= 1 && !t.has(x, ceil, z)) ceil++;
            if (ceil > 1 || ceil <= -5) continue;
            t.set(x, ceil - 1, z, "pointed_dripstone[thickness=frustum,vertical_direction=down,waterlogged=false]");
            if (!t.has(x, ceil - 3, z)) t.set(x, ceil - 2, z, "pointed_dripstone[thickness=tip,vertical_direction=down,waterlogged=false]");
        }
        // natural cave-rock top: lumpy ridges of dripstone and tuff instead of a flat disc, with pointed spikes
        Noise.Pal crown = new Noise.Pal("dripstone_block", 4, "tuff", 3, "stone", 2, "calcite", 1, "moss_block", 0.8);
        List<int[]> crest = new ArrayList<>();
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) {
            int top = t.top(x, z);
            if (top < 0 || top > 3) continue;
            double rim = Math.hypot(x, z) / 6.5;
            double n = Noise.fbm2(x * 0.42 + 7, z * 0.42 - 3, seed + 90);
            int extra = (int) Math.floor((n - 0.34) * 7.5 * (1.15 - rim * 0.55));
            if (extra < 0) extra = 0;
            if (extra > 3) extra = 3;
            if (extra == 0) { t.set(x, top, z, crown.at(x, top, z, seed + 91)); continue; }
            for (int y = top; y <= top + extra; y++) t.set(x, y, z, crown.at(x, y, z, seed + 92));
            crest.add(new int[]{x, top + extra, z});
        }
        crest.sort((a, b) -> Double.compare(Noise.hash01(a[0], 4, a[2], seed + 93), Noise.hash01(b[0], 4, b[2], seed + 93)));
        int spikes = 0;
        for (int[] c : crest) {
            if (spikes >= 9) break;
            boolean far = true;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (t.get(c[0] + dx, c[1] + 1, c[2] + dz) != null) far = false;
            if (!far || Math.abs(c[0]) > 5 || c[2] < -5 && Math.abs(c[0]) < 3) continue;
            t.set(c[0], c[1] + 1, c[2], "pointed_dripstone[thickness=" + (spikes % 3 == 0 ? "tip" : "frustum") + ",vertical_direction=up,waterlogged=false]");
            if (spikes % 3 != 0) t.set(c[0], c[1] + 2, c[2], "pointed_dripstone[thickness=tip,vertical_direction=up,waterlogged=false]");
            spikes++;
        }
        List<int[]> placed = new ArrayList<>();
        Set<String> host = Set.of("minecraft:stone", "minecraft:calcite", "minecraft:dripstone_block", "minecraft:andesite", "minecraft:diorite");
        // every vein touches air (outside, grotto or arch); diamonds sit behind exactly one block of rock
        veins(t, seed + 41, "coal_ore", 7, 5, 8, -9, 2, host, 1, 8, placed);
        veins(t, seed + 44, "iron_ore", 6, 4, 7, -10, 1, host, 1, 8, placed);
        buriedOne(t, seed + 46, "deepslate_diamond_ore", diamondCount(seed), -16, -8, DEEP, 7, placed);
        waterfalls(t, 7, 1, seed + 13);
        return t;
    }

    // =================================================================== DUNGEONS

    /**
     * Bone Pit: an open sunken arena (~15 across) of mossy cobble with a broken low wall, skull-topped corner
     * posts and cobwebs. Mobs appear when a player enters; they can be fought or knocked off the edge. The reward
     * chest on the central plinth opens once every mob is gone.
     */
    public static Tpl dungeonPit(long seed) {
        Tpl t = new Tpl("dungeon_pit");
        t.radius = 8;
        Noise.Pal top = new Noise.Pal("mossy_cobblestone", 3, "cobblestone", 3, "gravel", 1);
        Noise.Pal soil = new Noise.Pal("cobblestone", 3, "stone", 2, "andesite", 1);
        Noise.Pal rock = new Noise.Pal("stone", 3, "cobblestone", 2, "andesite", 2, "tuff", 1);
        body(t, 8, round(7.6, 7.6, 0.12, seed), 0, 8, seed, top, soil, 1, rock);
        // sunken 9x9 floor at y = -1
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            t.set(x, 0, z, null);
            t.set(x, -1, z, (x + z & 1) == 0 ? "mossy_stone_bricks" : Noise.hash01(x, 0, z, seed) < 0.3 ? "cracked_stone_bricks" : "stone_bricks");
        }
        // low wall ring at y = 1 with 4 gaps, corner posts with skulls
        String wall = "mossy_cobblestone_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]";
        for (int i = -5; i <= 5; i++) {
            int[][] cells = {{i, -5}, {i, 5}, {-5, i}, {5, i}};
            for (int[] c : cells) {
                if (Math.abs(i) <= 1) continue;                          // entrances
                if (!t.has(c[0], 0, c[1])) continue;
                if (Noise.hash01(c[0], 1, c[1], seed + 3) < 0.25) continue;   // broken bits
                t.set(c[0], 1, c[1], wall);
            }
        }
        int[][] posts = {{-5, -5}, {5, -5}, {-5, 5}, {5, 5}};
        for (int[] p : posts) {
            if (!t.has(p[0], 0, p[1])) t.set(p[0], 0, p[1], "mossy_cobblestone");
            t.set(p[0], 1, p[1], "chiseled_stone_bricks");
            t.set(p[0], 2, p[1], "mossy_stone_bricks");
            t.set(p[0], 3, p[1], "skeleton_skull[rotation=" + (int) (Noise.hash01(p[0], 3, p[1], seed) * 16) + "]");
        }
        t.set(-4, 0, -4, "cobweb");
        t.set(4, 0, 3, "cobweb");
        t.set(3, 0, -4, "bone_block[axis=y]");
        // central plinth with the reward chest
        t.set(0, -1, 0, "chiseled_stone_bricks");
        t.set(0, 0, 0, "chiseled_stone_bricks");
        t.chest(0, 1, 0, "north", "dungeon_bonepit");
        t.rewardChest = t.chests.size() - 1;
        t.set(-1, 0, 0, "stone_brick_slab[type=bottom,waterlogged=false]");
        t.set(1, 0, 0, "stone_brick_slab[type=bottom,waterlogged=false]");
        int[][] mobs = {{-3, 0, -3}, {3, 0, -3}, {-3, 0, 2}, {3, 0, 2}, {0, 0, -3}};
        for (int[] m : mobs) t.mobSpots.add(m);
        t.roster = "bonepit";
        return t;
    }

    /**
     * Ice dungeon, built by skibertum in the islands view (owner 2026-12-03; WorldEdit schematic icedungeon): a hollow
     * packed/blue ice sphere (r ~7) with a snowy floor, hanging sea lanterns, the reward chest set into the floor and a
     * second chest on a snow ledge. Blocks come 1:1 from resources/islands/dungeon_ice.txt (frame: feet on the floor = y 0).
     */
    public static Tpl dungeonIce(long seed) {
        Tpl t = new Tpl("dungeon_ice");
        t.radius = 8;
        try (java.io.InputStream in = Islands.class.getResourceAsStream("/islands/dungeon_ice.txt")) {
            if (in == null) throw new IllegalStateException("missing /islands/dungeon_ice.txt");
            for (String line : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\\R")) {
                line = line.strip();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] p = line.split(" ", 4);
                t.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), p[3]);
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        t.chest(2, 1, -3, "south", "treasure_snow");     // on the snow ledge
        t.chest(2, -1, 1, "west", "dungeon_random");      // set into the floor: the reward
        t.rewardChest = t.chests.size() - 1;
        int[][] mobs = {{-3, 0, 1}, {-2, 0, -1}, {1, 0, 4}, {2, 0, 3}};
        for (int[] m : mobs) t.mobSpots.add(m);
        t.roster = "ice";
        return t;
    }

    private static void box(Tpl t, int x0, int y0, int z0, int x1, int y1, int z1, String b) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) t.set(x, y, z, b);
    }

    private static final String CHAIN = "chain[axis=y,waterlogged=false]";
    private static final String SOUL_HANG = "soul_lantern[hanging=true,waterlogged=false]";

    /**
     * Crypt "The Hanging Ossuary" (r ~17): a ruined mausoleum cut into a floating rock. A skull facade whose mouth is the
     * gate (stairs descend through a sunken forecourt), a pillared nave open to the sky through an oculus and collapsed
     * roof holes (the fight room, 8 mob spots), a broken bell tower with a ladder as the lookout, and in the back wall a
     * doorway into a spiral stair that winds down a chain-hung tube to the reward vault: a lantern-lit pod dangling under
     * the island. The vault is visible from outside but only reachable through the nave.
     */
    public static Tpl dungeonCrypt(long seed) {
        Tpl t = new Tpl("dungeon_crypt");
        t.radius = 17;
        Noise.Pal rock = new Noise.Pal("deepslate", 3, "tuff", 2, "cobbled_deepslate", 2, "stone", 1, "cracked_deepslate_bricks", 0.4);
        Noise.Pal soil = new Noise.Pal("tuff", 2, "cobbled_deepslate", 2, "mossy_cobblestone", 1);
        Noise.Pal plaza = new Noise.Pal("stone_bricks", 3, "mossy_stone_bricks", 2, "cracked_stone_bricks", 1.5, "cobblestone", 1, "moss_block", 0.8, "gravel", 0.5);
        Noise.Pal ground = new Noise.Pal("stone", 3, "moss_block", 2, "mossy_cobblestone", 2, "coarse_dirt", 1, "gravel", 1, "tuff", 1);
        Noise.Pal bricks = new Noise.Pal("deepslate_bricks", 4, "cracked_deepslate_bricks", 1.5, "stone_bricks", 1, "mossy_stone_bricks", 1);
        Noise.Pal tiles = new Noise.Pal("deepslate_tiles", 4, "cracked_deepslate_tiles", 1.5, "polished_deepslate", 1.5, "cobbled_deepslate", 0.5);
        Noise.Pal bone = new Noise.Pal("bone_block[axis=y]", 5, "calcite", 1.2);
        Noise.Pal dark = new Noise.Pal("polished_blackstone_bricks", 4, "cracked_polished_blackstone_bricks", 2, "deepslate_bricks", 1.5, "blackstone", 1);
        String wall = "deepslate_brick_wall";
        String bslab = "deepslate_brick_slab[type=bottom,waterlogged=false]";

        // ---- the floating rock: bulgy bowl, deep centre, ragged underside
        Mask mk = round(15.0, 15.4, 0.12, seed);
        for (int x = -18; x <= 18; x++) for (int z = -18; z <= 18; z++) {
            double m = mk.m(x, z);
            if (m >= 1) continue;
            int thick = 1 + (int) Math.round(9 * Math.pow(1 - Math.pow(m, 2.4), 0.9) + (Noise.value2(x * 0.6 + 3, z * 0.6, seed + 5) - 0.5) * 2.5);
            if (m > 0.35 && Noise.hash01(x, 7, z, seed + 9) < 0.2 * m) thick += 1 + (int) (Noise.hash01(x, 8, z, seed) * 3);
            for (int y = 0; y >= -thick; y--)
                t.set(x, y, z, y == 0 ? (m < 0.6 ? plaza.at(x, y, z, seed) : ground.at(x, y, z, seed)) : y >= -2 ? soil.at(x, y, z, seed + 1) : rock.at(x, y, z, seed + 2));
        }
        // forecourt apron in front of the gate
        for (int x = -5; x <= 5; x++) for (int z = -16; z <= -11; z++) for (int y = 0; y >= -3; y--) if (!t.has(x, y, z)) t.set(x, y, z, y == 0 ? plaza.at(x, 0, z, seed) : rock.at(x, y, z, seed));

        // ---- nave shell, interior, floor, roof deck
        for (int x = -8; x <= 8; x++) for (int z = -11; z <= 6; z++) for (int y = -8; y <= -1; y++) t.set(x, y, z, bricks.at(x, y, z, seed + 20));
        for (int x = -6; x <= 6; x++) for (int z = -9; z <= 5; z++) {
            for (int y = -6; y <= -2; y++) t.set(x, y, z, null);
            t.set(x, -7, z, x == 0 ? "smooth_basalt" : tiles.at(x, -7, z, seed + 21));
        }
        for (int x = -8; x <= 8; x++) for (int z = -9; z <= 6; z++) t.set(x, 0, z, plaza.at(x, 0, z, seed + 22));
        // pillars, sarcophagi, ossuary niches, chandeliers
        for (int sx : new int[]{-4, 4}) for (int z : new int[]{-6, -2, 2}) {
            for (int y = -6; y <= -3; y++) t.set(sx, y, z, "deepslate_bricks");
            t.set(sx, -2, z, "chiseled_deepslate");
        }
        for (int sx : new int[]{-6, 6}) for (int[] zr : new int[][]{{-7, -5}, {-1, 1}, {3, 5}}) {
            for (int z = zr[0]; z <= zr[1]; z++) { t.set(sx, -6, z, "deepslate_bricks"); t.set(sx, -5, z, z == zr[0] ? "chiseled_deepslate" : bslab); }
        }
        int ni = 0;
        for (int sx : new int[]{-7, 7}) for (int z = -7; z <= 3; z += 2) {
            t.set(sx, -5, z, null);
            t.set(sx, -4, z, null);
            if ((ni++ & 1) == 0) t.set(sx, -5, z, "skeleton_skull[rotation=" + (sx > 0 ? 4 : 12) + "]");
            else { t.set(sx, -5, z, "candle[candles=3,lit=true,waterlogged=false]"); t.set(sx, -4, z, "bone_block[axis=y]"); }
        }
        for (int sx : new int[]{-4, 4}) for (int z : new int[]{-4, 0, 4}) {
            t.set(sx, -2, z, CHAIN); t.set(sx, -3, z, CHAIN); t.set(sx, -4, z, SOUL_HANG);
        }
        t.set(-5, -2, -8, "cobweb"); t.set(5, -2, 4, "cobweb"); t.set(-5, -6, 5, "cobweb");
        // oculus and collapsed roof (open to the sky)
        double[][] holes = {{0, -2, 2.7}, {-5, -6, 1.7}, {5, -6, 2.1}, {4.5, 2, 2.4}, {-5, 3, 1.5}};
        for (double[] h : holes) for (int x = -8; x <= 8; x++) for (int z = -10; z <= 6; z++) {
            double d = Math.hypot(x - h[0], z - h[1]);
            if (d <= h[2] + (Noise.hash01(x, 2, z, seed) - 0.5) * 0.8) {
                t.set(x, -1, z, null); t.set(x, 0, z, null);
                if (Noise.hash01(x, 5, z, seed + 3) < 0.35 && Math.abs(x) <= 6 && z >= -9 && z <= 5) t.set(x, -6, z, "cobbled_deepslate");
            }
        }
        for (int x = -4; x <= 4; x++) for (int z = -6; z <= 2; z++) {
            double d = Math.hypot(x, z + 2);
            if (d > 2.9 && d < 3.9 && t.has(x, 0, z) && Noise.hash01(x, 11, z, seed) > 0.25) t.set(x, 1, z, wall);
        }
        t.set(-3, -6, 4, "cobbled_deepslate_slab[type=bottom,waterlogged=false]");
        t.set(2, -6, -8, "bone_block[axis=x]");

        // back wall doorway (to the spiral) with a frame and lamps
        for (int y = -6; y <= -4; y++) t.set(0, y, 6, null);
        for (int y = -6; y <= -3; y++) { t.set(-1, y, 6, "chiseled_deepslate"); t.set(1, y, 6, "chiseled_deepslate"); }
        t.set(0, -3, 6, "chiseled_deepslate");
        t.set(-2, -6, 5, SOUL_LANTERN); t.set(2, -6, 5, SOUL_LANTERN);

        // ---- skull facade; the mouth is the gate
        for (int x = -8; x <= 8; x++) for (int z = -11; z <= -10; z++) for (int y = 0; y <= 3; y++) {
            t.set(x, y, z, Math.abs(x) >= 5 || y <= 1 ? bricks.at(x, y, z, seed + 30) : null);
        }
        for (int sx : new int[]{-8, 8}) { box(t, sx, 4, -11, sx, 5, -10, "deepslate_bricks"); t.set(sx, 6, -11, SOUL_LANTERN); }
        int[][] rows = {{0, 3}, {1, 3}, {2, 4}, {3, 4}, {4, 4}, {5, 4}, {6, 4}, {7, 3}, {8, 2}};
        for (int[] r : rows) for (int x = -r[1]; x <= r[1]; x++) {
            int y = r[0];
            boolean eye = y >= 4 && y <= 6 && Math.abs(x) >= 2 && Math.abs(x) <= 3;
            boolean nose = x == 0 && (y == 2 || y == 3);
            t.set(x, y, -10, "deepslate_bricks");
            if (eye || nose) { t.set(x, y, -11, eye && y == 4 ? SOUL_LANTERN : null); continue; }
            String b = bone.at(x, y, -11, seed);
            if (y == 1) b = Math.abs(x) == 3 ? "bone_block[axis=y]" : "deepslate_tiles";
            if (y == 0) b = (x & 1) == 0 ? "bone_block[axis=y]" : "polished_deepslate";
            t.set(x, y, -11, b);
        }
        // forecourt trench: stairs descend towards the skull's mouth
        for (int z = -14; z <= -9; z++) {
            int sy = -1 - (z + 14);
            for (int x = -2; x <= 2; x++) {
                for (int y = sy + 1; y <= 3; y++) if (!(y >= -1 && z >= -11)) t.set(x, y, z, null);
                t.set(x, sy, z, Bs.stairs("deepslate_brick", "north", false));
            }
        }
        for (int x = -2; x <= 2; x++) {
            t.set(x, -1, -11, x == 0 || Math.abs(x) == 2 ? "bone_block[axis=y]" : "deepslate_bricks");
            t.set(x, -1, -10, "deepslate_bricks");
        }
        for (int z = -14; z <= -12; z++) for (int sx : new int[]{-3, 3}) {
            for (int y = 0; y >= -4; y--) if (!t.has(sx, y, z)) t.set(sx, y, z, "deepslate_bricks");
            t.set(sx, 0, z, "deepslate_bricks");
            if (z != -13) { t.set(sx, 1, z, wall); t.set(sx, 2, z, SOUL_LANTERN); }
        }
        // graveyard (slabs + headstones) either side
        for (int sx : new int[]{-1, 1}) for (int gx = 9; gx <= 13; gx += 2) for (int gz = -12; gz <= 0; gz += 3) {
            int x = sx * gx;
            if (Noise.hash01(x, 12, gz, seed) < 0.25 || !t.has(x, 0, gz) || !t.has(x, 0, gz + 1)) continue;
            t.set(x, 1, gz, "cobbled_deepslate_slab[type=bottom,waterlogged=false]");
            t.set(x, 1, gz + 1, Noise.hash01(x, 13, gz, seed) < 0.5 ? "cobbled_deepslate_wall" : "mossy_cobblestone_wall");
            if (Noise.hash01(x, 14, gz, seed) < 0.3) t.set(x, 2, gz + 1, "skeleton_skull[rotation=" + (int) (Noise.hash01(x, 15, gz, seed) * 16) + "]");
        }
        t.set(-10, 1, -9, "cobweb"); t.set(-12, 1, 6, "cobweb");
        // broken arch ruin (left)
        for (int y = 1; y <= 5; y++) t.set(-11, y, 3, y == 5 ? "chiseled_stone_bricks" : "mossy_stone_bricks");
        for (int y = 1; y <= 3; y++) t.set(-11, y, 8, "cracked_stone_bricks");
        for (int z = 4; z <= 6; z++) t.set(-11, 5, z, Bs.slab("stone_brick", false));
        t.set(-11, 6, 3, SOUL_LANTERN);

        // ---- broken bell tower (10, 4): ladder up the inside
        final int cx = 10, cz = 4;
        for (int x = cx - 2; x <= cx + 2; x++) for (int z = cz - 2; z <= cz + 2; z++) {
            for (int y = -1; y >= -5; y--) if (!t.has(x, y, z)) t.set(x, y, z, bricks.at(x, y, z, seed));
            t.set(x, 0, z, bricks.at(x, 0, z, seed + 5));
            boolean ring = Math.max(Math.abs(x - cx), Math.abs(z - cz)) == 2;
            for (int y = 1; y <= 11; y++) {
                if (!ring) { t.set(x, y, z, null); continue; }
                boolean broken = y >= 8 && Noise.hash01(x, y, z, seed + 8) < 0.16;
                t.set(x, y, z, broken ? null : y <= 2 ? "mossy_stone_bricks" : bricks.at(x, y, z, seed + 6));
            }
            for (int y = 12; y <= 21; y++) t.set(x, y, z, null);
            t.set(x, 12, z, bricks.at(x, 12, z, seed + 7));
        }
        for (int y = 1; y <= 2; y++) t.set(cx - 2, y, cz, null);
        for (int y = 5; y <= 9; y += 4) { t.set(cx, y, cz - 2, null); t.set(cx, y, cz + 2, null); }
        t.set(cx + 2, 12, cz + 2, null); t.set(cx + 1, 12, cz + 2, null);
        for (int y = 1; y <= 13; y++) { t.set(cx + 1, y, cz, "ladder[facing=west,waterlogged=false]"); t.set(cx + 2, y, cz, "deepslate_bricks"); }
        t.set(cx - 1, 1, cz + 1, SOUL_LANTERN);
        int[][] pil = {{-2, -2, 19}, {2, -2, 15}, {-2, 2, 16}, {2, 2, 14}};
        for (int[] p : pil) for (int y = 13; y <= p[2]; y++) t.set(cx + p[0], y, cz + p[1], y == p[2] ? "chiseled_stone_bricks" : "deepslate_bricks");
        for (int i = -1; i <= 1; i++) {
            t.set(cx + i, 13, cz - 2, "deepslate_bricks"); t.set(cx + i, 13, cz + 2, "deepslate_bricks"); t.set(cx + 2, 13, cz + i, "deepslate_bricks");
            if (i != 0) t.set(cx - 2, 13, cz + i, Bs.slab("deepslate_brick", false));
            t.set(cx + i, 16, cz - 2, "deepslate_bricks");
        }
        t.set(cx - 2, 16, cz + 1, "deepslate_bricks");
        t.set(cx, 16, cz - 1, "deepslate_bricks"); t.set(cx, 16, cz, "deepslate_bricks");
        t.set(cx, 15, cz, "bell[attachment=ceiling,facing=north]");
        t.set(cx - 2, 17, cz - 1, Bs.slab("deepslate_brick", false)); t.set(cx - 2, 17, cz, Bs.slab("deepslate_brick", false));
        t.set(cx - 2, 20, cz - 2, wall); t.set(cx - 2, 21, cz - 2, wall);

        // ---- spiral stair tube and the hanging vault pod, centred (0, 8)
        final int px = 0, pz = 8;
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            int ch = Math.max(Math.abs(dx), Math.abs(dz));
            for (int y = -22; y <= -2; y++) {
                if (ch <= 1) t.set(px + dx, y, pz + dz, y == -3 || y == -2 ? "deepslate_bricks" : null);
                else if (y >= -15) t.set(px + dx, y, pz + dz, dark.at(px + dx, y, pz + dz, seed + 40));
            }
        }
        for (int y = -6; y <= -4; y++) t.set(0, y, 6, null);
        for (int y = -6; y <= -3; y++) { t.set(-1, y, 6, "chiseled_deepslate"); t.set(1, y, 6, "chiseled_deepslate"); }
        t.set(0, -3, 6, "chiseled_deepslate");
        int[][] ring = {{0, -1}, {1, -1}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}};
        // pod hull, floor, hall, roof
        for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
            double d = Math.hypot(dx, dz);
            if (d > 6.4) continue;
            int x = px + dx, z = pz + dz, ch = Math.max(Math.abs(dx), Math.abs(dz));
            int bot = -22 - (int) Math.round((6.4 - d) * 0.9 + (d < 1.5 ? 2 : 0) + Noise.hash01(x, 9, z, seed) * 1.5);
            for (int y = -23; y >= bot; y--) t.set(x, y, z, y > bot + 1 ? dark.at(x, y, z, seed + 3) : "blackstone");
            t.set(x, -22, z, d <= 5.2 ? tiles.at(x, -22, z, seed + 41) : "deepslate_bricks");
            for (int y = -21; y <= -17; y++) t.set(x, y, z, d <= 5.2 || ch <= 1 ? null : dark.at(x, y, z, seed + 42));
            if (ch >= 2) t.set(x, -16, z, dark.at(x, -16, z, seed + 43));
            else t.set(x, -16, z, null);
        }
        for (int y = -21; y <= -4; y++) t.set(px, y, pz, (y & 3) == 0 ? "chiseled_deepslate" : "deepslate_bricks");
        for (int k = 0; k <= 14; k++) {
            int[] c = ring[k % 8], pv = ring[(k + 7) % 8];
            int x = px + c[0], z = pz + c[1], y = -7 - k;
            if (k == 0) { t.set(x, y, z, "polished_deepslate"); continue; }
            String f = pv[1] < c[1] ? "north" : pv[1] > c[1] ? "south" : pv[0] > c[0] ? "east" : "west";
            t.set(x, y, z, Bs.stairs("deepslate_brick", f, false));
            if (k % 3 == 1 && k <= 8) {
                String tf = c[0] == -1 ? "east" : c[0] == 1 ? "west" : c[1] == -1 ? "south" : "north";
                t.set(x, y + 2, z, "soul_wall_torch[facing=" + tf + "]");
            }
        }
        for (int sx : new int[]{-4, 4}) { for (int y = -21; y <= -17; y++) t.set(px + sx, y, pz, "deepslate_bricks"); t.set(px + sx, -17, pz, "chiseled_deepslate"); }
        for (int sx : new int[]{-3, 3}) for (int sz : new int[]{-3, 3}) t.set(px + sx, -17, pz + sz, SOUL_HANG);
        // vault dais, chest, lamps
        for (int x = -1; x <= 1; x++) {
            t.set(px + x, -21, pz + 3, Bs.stairs("deepslate_brick", "south", false));
            t.set(px + x, -21, pz + 4, "chiseled_deepslate");
        }
        t.set(px - 2, -21, pz + 4, SOUL_LANTERN); t.set(px + 2, -21, pz + 4, SOUL_LANTERN);
        t.chest(px, -20, pz + 4, "north", "dungeon_random");
        t.rewardChest = t.chests.size() - 1;
        t.set(px - 3, -21, pz + 3, "skeleton_skull[rotation=4]"); t.set(px + 3, -21, pz + 3, "skeleton_skull[rotation=12]");
        // glowing slits all around the pod
        for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) {
            double d = Math.hypot(dx, dz);
            if (d <= 5.3 || d > 6.4) continue;
            double a = (Math.toDegrees(Math.atan2(dz, dx)) % 45 + 45) % 45;
            if ((a < 4 || a > 41) && !(dx == 0 && dz > 0)) {
                t.set(px + dx, -20, pz + dz, null); t.set(px + dx, -19, pz + dz, null);
                int ix = (int) Math.round(dx * 4.6 / d), iz = (int) Math.round(dz * 4.6 / d);
                t.set(px + ix, -21, pz + iz, SOUL_LANTERN);
            }
        }
        // chains from the pod roof up to the rock
        int[][] chains = {{-4, -4}, {4, -4}, {-4, 4}, {4, 4}, {0, -5}, {0, 5}, {-5, 0}, {5, 0}};
        for (int[] c : chains) {
            int x = px + c[0], z = pz + c[1], y = -15;
            while (y < -1 && !t.has(x, y, z)) y++;
            if (y >= -1) continue;
            for (int yy = -15; yy < y; yy++) t.set(x, yy, z, CHAIN);
        }

        // ---- floating debris around the rim
        int[][] chunks = {{-14, -7, -3, 2}, {13, -8, -2, 2}, {-11, 11, -5, 2}, {12, 10, -4, 1}};
        for (int[] c : chunks) for (int x = -3; x <= 3; x++) for (int y = -3; y <= 3; y++) for (int z = -3; z <= 3; z++) {
            double d = Math.sqrt(x * x + z * z + y * y * 1.8) + (Noise.hash01(x + c[0], y, z + c[1], seed) - 0.5) * 1.3;
            if (d > c[3] + 0.3 || t.has(c[0] + x, c[2] + y, c[1] + z)) continue;
            t.set(c[0] + x, c[2] + y, c[1] + z, y == 0 ? plaza.at(x, 0, z, seed + 50) : rock.at(c[0] + x, y, c[1] + z, seed + 51));
        }
        t.set(-14, -2, -7, "skeleton_skull[rotation=6]");

        // ---- mobs: eight spread around the nave
        int[][] mobs = {{-5, -7}, {5, -7}, {-2, -5}, {2, -5}, {-2, 1}, {2, 1}, {-5, 3}, {5, 3}};
        for (int[] m : mobs) t.mobSpots.add(new int[]{m[0], -6, m[1]});
        t.roster = "random";
        Walk.connect(t);
        return t;
    }

    // =================================================================== TREASURE

    /** Clay Mesa: banded terracotta butte with a glazed-terracotta mosaic top. Chest: 3 stacks of terracotta. */
    public static Tpl treasureClay(long seed) {
        Tpl t = new Tpl("treasure_clay");
        t.radius = 5;
        String[] bands = {"orange_terracotta", "terracotta", "yellow_terracotta", "white_terracotta", "red_terracotta", "brown_terracotta", "light_gray_terracotta"};
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            double d = Math.sqrt(x * x + z * z) + (Noise.value2(x * 0.5, z * 0.5, seed) - 0.5) * 0.9;
            if (d >= 5) continue;
            int bottom = -(int) Math.round(2 + (5 - d) * 1.6 + Noise.hash01(x, 0, z, seed) * 2);
            for (int y = 0; y >= bottom; y--) t.set(x, y, z, bands[Math.floorMod(-y + (int) (Noise.value2(x * 0.2, z * 0.2, seed + 1) * 2), bands.length)]);
            // mosaic: glazed terracotta checker in the middle
            if (d < 3.2) {
                String c = ((x + z) & 1) == 0 ? "orange_glazed_terracotta[facing=north]" : "light_blue_glazed_terracotta[facing=east]";
                if (Math.abs(x) + Math.abs(z) <= 1) c = "magenta_glazed_terracotta[facing=south]";
                t.set(x, 0, z, c);
            }
        }
        t.set(3, 1, 1, "dead_bush");
        t.set(-3, 1, -1, "dead_bush");
        t.set(-2, 1, 2, "terracotta");
        t.set(-2, 2, 2, "decorated_pot[cracked=false,facing=north,waterlogged=false]");
        t.chest(1, 1, -2, "north", "treasure_clay");
        return t;
    }

    /** Sunken Shrine: prismarine islet with a small sea-lantern-lit pool and two broken columns. Chest: Loyalty trident. */
    public static Tpl treasurePrismarine(long seed) {
        Tpl t = new Tpl("treasure_prismarine");
        t.radius = 5;
        Noise.Pal top = new Noise.Pal("prismarine_bricks", 3, "prismarine", 2, "dark_prismarine", 1);
        Noise.Pal rock = new Noise.Pal("prismarine", 4, "dark_prismarine", 2, "stone", 1, "gravel", 0.5);
        body(t, 5, round(5.0, 4.5, 0.15, seed), 0, 6, seed, top, rock, 1, rock);
        for (int x = -1; x <= 0; x++) for (int z = 0; z <= 1; z++) t.set(x, 0, z, WATER);
        t.set(-1, -1, 0, "sea_lantern");
        t.set(0, -1, 1, "sea_lantern");
        int[][] cols = {{-3, -2}, {3, 1}};
        for (int[] c : cols) {
            int h = 2 + (int) (Noise.hash01(c[0], 0, c[1], seed) * 2);
            for (int y = 1; y <= h; y++) t.set(c[0], y, c[1], y == h ? "dark_prismarine" : "prismarine_bricks");
            t.set(c[0], h + 1, c[1], "prismarine_slab[type=bottom,waterlogged=false]");
        }
        t.set(2, 1, -2, "sea_pickle[pickles=3,waterlogged=false]");
        t.set(-2, 1, 2, "tube_coral_fan");
        t.chest(1, 1, 2, "north", "treasure_prismarine");
        waterfalls(t, 5, 1, seed + 5);
        return t;
    }

    /** Ember Rock: netherrack and nether-brick ruin with magma cracks and soul-sand wart beds. Chest: Fire Aspect sword. */
    public static Tpl treasureNether(long seed) {
        Tpl t = new Tpl("treasure_nether");
        t.radius = 5;
        Noise.Pal top = new Noise.Pal("netherrack", 5, "crimson_nylium", 2, "magma_block", 0.7);
        Noise.Pal rock = new Noise.Pal("netherrack", 5, "blackstone", 1.5, "basalt[axis=y]", 1, "magma_block", 0.4);
        body(t, 5, round(5.2, 4.8, 0.2, seed), 0, 6.5, seed, top, rock, 1, rock);
        // ruined portal at the back: obsidian + crying obsidian frame, top right collapsed (never complete, cannot be lit)
        for (int x = -2; x <= 1; x++) if (t.has(x, 0, 3)) t.set(x, 0, 3, (x & 1) == 0 ? "netherrack" : "magma_block");
        for (int[] c : new int[][]{{-2, 2}, {-1, 2}, {0, 2}, {-2, 4}, {-1, 4}, {1, 4}, {2, 3}, {-3, 3}}) if (t.has(c[0], 0, c[1])) t.set(c[0], 0, c[1], "netherrack");
        for (int y = 1; y <= 5; y++) t.set(-2, y, 3, y == 3 ? "crying_obsidian" : "obsidian");
        t.set(-1, 1, 3, "obsidian");
        t.set(-1, 5, 3, "obsidian");
        t.set(0, 1, 3, "crying_obsidian");
        t.set(1, 1, 3, "obsidian");
        t.set(1, 2, 3, "obsidian");
        t.set(1, 3, 3, "crying_obsidian");
        // (1,4), (1,5) and (0,5) are missing: no complete frame exists
        t.set(-1, 4, 3, "weeping_vines[age=3]");
        t.set(-1, 3, 3, "weeping_vines[age=2]");
        t.set(-3, 1, 3, "chiseled_polished_blackstone");
        t.set(2, 1, 3, "polished_blackstone_bricks");
        t.set(2, 0, 4, "gold_block");
        t.set(-1, 1, 4, "magma_block");
        String[][] fallen = {{"2", "2", "obsidian"}, {"-1", "5", "crying_obsidian"}, {"0", "4", "obsidian"}, {"3", "4", "polished_blackstone_bricks"}};
        for (String[] f : fallen) {
            int fx = Integer.parseInt(f[0]), fz = Integer.parseInt(f[1]);
            if (t.has(fx, 0, fz) && !t.has(fx, 1, fz)) t.set(fx, 1, fz, f[2]);
        }
        t.set(-3, 1, 0, "nether_brick_fence[east=false,north=false,south=false,waterlogged=false,west=false]");
        t.set(-3, 2, 0, "nether_brick_fence[east=false,north=false,south=false,waterlogged=false,west=false]");
        t.set(-3, 3, 0, SOUL_LANTERN);
        t.set(2, 0, -1, "soul_sand");
        t.set(3, 0, -1, "soul_sand");
        t.set(2, 1, -1, "nether_wart[age=3]");
        t.set(3, 1, -1, "nether_wart[age=2]");
        t.set(-1, 1, -2, "crimson_roots");
        t.set(0, 1, 1, null);
        t.chest(0, 1, 2, "north", "treasure_nether");
        return t;
    }

    /** Dune Spire: sand-topped sandstone rock with a small cut-sandstone obelisk and cactus. Chest: Power bow + arrows. */
    public static Tpl treasureDesert(long seed) {
        Tpl t = new Tpl("treasure_desert");
        t.radius = 5;
        Noise.Pal top = new Noise.Pal("sand", 1);
        Noise.Pal soil = new Noise.Pal("sandstone", 4, "smooth_sandstone", 1);
        Noise.Pal rock = new Noise.Pal("sandstone", 4, "terracotta", 1, "smooth_sandstone", 1); // stone -> smooth sandstone (skibertum, /pfb 2026-11-29)
        body(t, 5, round(5.2, 5.2, 0.18, seed), 0, 6, seed, top, soil, 2, rock);
        for (int y = 1; y <= 5; y++) t.set(-2, y, 2, y == 3 ? "chiseled_sandstone" : y == 5 ? "sandstone_slab[type=bottom,waterlogged=false]" : "cut_sandstone");
        t.set(-1, 1, 2, "sandstone_stairs[facing=west,half=bottom,shape=straight,waterlogged=false]");
        t.set(-2, 1, 1, "sandstone_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]");
        t.set(3, 1, 1, "cactus[age=0]");
        t.set(3, 2, 1, "cactus[age=0]");
        t.set(-3, 1, -2, "dead_bush");
        t.set(1, 1, 3, "dead_bush");
        t.chest(1, 1, -1, "north", "treasure_desert");
        return t;
    }

    /** Frost Cap: snow and packed-ice dome with an ice spike. Chest: ender pearls + snowballs. */
    public static Tpl treasureSnow(long seed) {
        Tpl t = new Tpl("treasure_snow");
        t.radius = 5;
        Noise.Pal top = new Noise.Pal("snow_block", 4, "powder_snow", 0, "packed_ice", 1);
        Noise.Pal soil = new Noise.Pal("snow_block", 2, "packed_ice", 2);
        Noise.Pal rock = new Noise.Pal("packed_ice", 3, "stone", 2, "ice", 1);
        body(t, 5, round(5.0, 5.0, 0.15, seed), 0, 7, seed, top, soil, 1, rock);
        // ice spike
        for (int y = 1; y <= 6; y++) {
            int w = y <= 2 ? 1 : 0;
            for (int x = -w; x <= w; x++) for (int z = -w; z <= w; z++) {
                if (w == 1 && Math.abs(x) + Math.abs(z) == 2) continue;
                t.set(2 + x, y, 2 + z, y >= 5 ? "ice" : "packed_ice");
            }
        }
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++)
            if ("minecraft:snow_block".equals(t.get(x, 0, z)) && !t.has(x, 1, z) && Noise.hash01(x, 1, z, seed) < 0.5)
                t.set(x, 1, z, "snow[layers=1]");
        t.set(-1, 1, -1, null);
        t.chest(-1, 1, -1, "north", "treasure_snow");
        return t;
    }

    /** Mycel Knoll: mycelium hump with one big red mushroom. Chest: golden apples + mushroom stew. */
    public static Tpl treasureMushroom(long seed) {
        Tpl t = new Tpl("treasure_mushroom");
        t.radius = 5;
        Noise.Pal top = new Noise.Pal("mycelium[snowy=false]", 1);
        Noise.Pal soil = new Noise.Pal("dirt", 3, "coarse_dirt", 1);
        Noise.Pal rock = new Noise.Pal("stone", 3, "dirt", 2, "andesite", 1);
        body(t, 5, round(5.0, 5.0, 0.15, seed), 0, 6, seed, top, soil, 2, rock);
        String stem = "mushroom_stem[down=true,east=true,north=true,south=true,up=true,west=true]";
        String cap = "red_mushroom_block[down=true,east=true,north=true,south=true,up=true,west=true]";
        for (int y = 1; y <= 4; y++) t.set(-1, y, 1, stem);
        for (int x = -3; x <= 1; x++) for (int z = -1; z <= 3; z++) {
            int ax = Math.abs(x + 1), az = Math.abs(z - 1);
            if (ax == 2 && az == 2) continue;
            t.set(x, 5, z, cap);
            if ((ax == 2 || az == 2)) t.set(x, 4, z, cap);
        }
        t.set(2, 1, 2, "brown_mushroom");
        t.set(-3, 1, -2, "red_mushroom");
        t.set(3, 1, -1, "brown_mushroom");
        t.chest(1, 1, -2, "north", "treasure_mushroom");
        return t;
    }

    /** Moss Hollow: lush moss islet with azalea bushes, a clay-lined pool and hanging roots. Chest: shield + healing. */
    public static Tpl treasureLush(long seed) {
        Tpl t = new Tpl("treasure_lush");
        t.radius = 5;
        Noise.Pal top = new Noise.Pal("moss_block", 4, "grass_block[snowy=false]", 1);
        Noise.Pal soil = new Noise.Pal("rooted_dirt", 2, "dirt", 2, "clay", 1);
        Noise.Pal rock = new Noise.Pal("stone", 2, "rooted_dirt", 2, "tuff", 1);
        body(t, 5, round(5.2, 4.8, 0.18, seed), 0, 6, seed, top, soil, 2, rock);
        t.set(1, 0, 1, WATER);
        t.set(2, 0, 1, WATER);
        t.set(1, -1, 1, "clay");
        t.set(2, -1, 1, "clay");
        t.set(1, 1, 1, "lily_pad");
        t.set(-2, 1, 1, "azalea");
        t.set(2, 1, -2, "flowering_azalea");
        t.set(-1, 1, -2, "moss_carpet");
        t.set(-3, 1, 0, "moss_carpet");
        t.set(0, 1, 3, "pink_petals[facing=north,flower_amount=3]");
        // hanging roots under the rim
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++)
            if (t.has(x, -1, z) && !t.has(x, -2, z) && Noise.hash01(x, 2, z, seed) < 0.3) t.set(x, -2, z, "hanging_roots[waterlogged=false]");
        t.chest(-1, 1, 2, "north", "treasure_lush");
        return t;
    }

    /** Amethyst Geode: a cracked-open geode shell (basalt, calcite, amethyst) with crystal clusters. Chest: wind charges. */
    public static Tpl treasureGeode(long seed) {
        Tpl t = new Tpl("treasure_geode");
        t.radius = 5;
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) for (int y = -9; y <= 1; y++) {
            double d = Math.sqrt(x * x / 25.0 + z * z / 25.0 + (y + 3) * (y + 3) / 25.0)
                    + (Noise.value2(x * 0.5 + y * 0.3, z * 0.5, seed) - 0.5) * 0.15;
            if (d >= 1) continue;
            String b = d > 0.82 ? "smooth_basalt" : d > 0.66 ? "calcite" : d > 0.5 ? "amethyst_block" : null;
            if (y > 0) continue;
            if (b == null && y < 0) { continue; }
            t.set(x, y, z, b == null ? "calcite" : b);
        }
        // crack the top open so the amethyst bowl shows: hollow inside above y = -4
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int y = -3; y <= 0; y++) {
            double d = Math.sqrt(x * x / 9.0 + z * z / 9.0 + (y + 3) * (y + 3) / 9.0);
            if (d < 1) t.set(x, y, z, null);
        }
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            int y = -4;
            while (y < 0 && t.has(x, y + 1, z)) y++;
            if (t.has(x, y, z) && !t.has(x, y + 1, z) && Noise.hash01(x, y, z, seed + 3) < 0.3)
                t.set(x, y + 1, z, "amethyst_cluster[facing=up,waterlogged=false]");
        }
        t.set(0, -4, 0, "amethyst_block");
        t.chest(0, -3, 0, "north", "treasure_geode");
        return t;
    }

    // =================================================================== SACRIFICE

    /**
     * Soul Altar: soul-soil islet ringed with bone, four basalt pillars with soul lanterns and a soul campfire on a
     * blackstone dais in the centre. Stepping into the fire is the sacrifice (see the review page for the rules).
     */
    public static Tpl sacrifice(long seed) {
        Tpl t = new Tpl("sacrifice");
        t.radius = 6;
        Noise.Pal top = new Noise.Pal("soul_soil", 3, "soul_sand", 1);
        Noise.Pal soil = new Noise.Pal("soul_soil", 2, "basalt[axis=y]", 1);
        Noise.Pal rock = new Noise.Pal("basalt[axis=y]", 3, "blackstone", 2, "stone", 1);
        body(t, 6, round(5.8, 5.8, 0.12, seed), 0, 7, seed, top, soil, 1, rock);
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (Math.abs(d - 3.6) < 0.5 && t.has(x, 0, z)) t.set(x, 0, z, "bone_block[axis=y]");
        }
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) t.set(x, 0, z, Math.abs(x) + Math.abs(z) == 2 ? "polished_blackstone_bricks" : "polished_blackstone");
        t.set(0, 1, 0, "soul_campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]");
        t.shrines.add(new int[]{0, 1, 0});
        int[][] pil = {{-4, -4}, {4, -4}, {-4, 4}, {4, 4}};
        for (int[] p : pil) {
            if (!t.has(p[0], 0, p[1])) t.set(p[0], 0, p[1], "blackstone");
            for (int y = 1; y <= 3; y++) t.set(p[0], y, p[1], "polished_basalt[axis=y]");
            t.set(p[0], 4, p[1], SOUL_LANTERN);
        }
        t.set(-1, 1, 3, "skeleton_skull[rotation=0]");
        t.set(2, 1, 2, "bone_block[axis=x]");
        t.set(-3, 1, -1, "soul_torch");
        return t;
    }

    // =================================================================== ENCHANTING (rare, built from logs)

    /**
     * Scholar's Grove (rare): a raft-island of oak logs on a small stone core that hides lapis ore. Enchanting table
     * with 4 bookshelves, an anvil and a grindstone; chest of XP bottles. The logs are the valuable part: players can
     * strip the island for the log trader.
     */
    public static Tpl enchanting(long seed) {
        Tpl t = new Tpl("enchanting");
        t.radius = 6;
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            double d = Math.sqrt(x * x + z * z) + (Noise.value2(x * 0.5, z * 0.5, seed) - 0.5) * 0.5;
            if (d >= 5.8) continue;
            t.set(x, 0, z, d > 4.7 ? "oak_log[axis=" + (Math.abs(x) > Math.abs(z) ? "z" : "x") + "]" : "stripped_oak_log[axis=" + ((x & 1) == 0 ? "x" : "z") + "]");
            int depth = (int) Math.round((5.8 - d) * 0.9);
            for (int y = -1; y >= -depth; y--) t.set(x, y, z, y == -1 ? "oak_log[axis=y]" : "stone");
        }
        // stone core under the middle with lapis
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = -9; y <= -2; y++) {
            double d = Math.sqrt(x * x + z * z) + (y + 2) * -0.35;
            if (d < 3.2 && y < -1) t.set(x, y, z, Noise.hash01(x, y, z, seed) < 0.3 ? "andesite" : "stone");
        }
        List<int[]> placed = new ArrayList<>();
        ores(t, seed + 51, "lapis_ore", 6, -8, -2, Set.of("minecraft:stone", "minecraft:andesite"), false, 2, placed, 4);
        // furniture
        t.set(0, 1, 1, "enchanting_table");
        t.set(-2, 1, 2, "bookshelf");
        t.set(-1, 1, 3, "bookshelf");
        t.set(1, 1, 3, "bookshelf");
        t.set(2, 1, 2, "bookshelf");
        t.set(-3, 1, -1, "anvil[facing=east]");
        t.set(3, 1, -1, "grindstone[face=floor,facing=north]");
        t.chest(0, 1, -2, "north", "enchanting");
        // log posts with lanterns at four points on the rim
        int[][] posts = {{-4, -2}, {4, -2}, {-3, 3}, {3, 3}};
        for (int[] p : posts) {
            t.set(p[0], 1, p[1], "oak_log[axis=y]");
            t.set(p[0], 2, p[1], "oak_log[axis=y]");
            t.set(p[0], 3, p[1], LANTERN);
        }
        return t;
    }

    // =================================================================== MAGIC (wizard tower, spell items)

    /**
     * Wizard Tower: a round deepslate tower (7 across, ~17 tall) with purple glass windows and a stepped purple
     * roof, on an amethyst-flecked rock. Ground room: spell chest (common spells) and a brewing stand. A ladder climbs
     * to the top room, open on one side as a balcony, with the rare spell chest.
     */
    public static Tpl wizardTower(long seed) {
        Tpl t = new Tpl("wizard_tower");
        t.radius = 6;
        Noise.Pal top = new Noise.Pal("moss_block", 2, "grass_block[snowy=false]", 2, "stone", 1, "amethyst_block", 0.4);
        Noise.Pal rock = new Noise.Pal("stone", 3, "deepslate", 2, "tuff", 1, "calcite", 0.6, "amethyst_block", 0.3);
        body(t, 6, round(6.0, 6.0, 0.14, seed), 0, 8, seed, top, rock, 1, rock);
        Noise.Pal wall = new Noise.Pal("deepslate_bricks", 4, "cracked_deepslate_bricks", 1, "polished_deepslate", 1.5, "deepslate_tiles", 1);
        int h = 13;
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d > 3.4) continue;
            boolean ring = d > 2.3;
            t.set(x, 0, z, ring ? "polished_deepslate" : (x + z & 1) == 0 ? "purple_terracotta" : "deepslate_tiles");
            for (int y = 1; y <= h; y++) {
                if (!ring) { t.set(x, y, z, y == 7 ? ((x + z & 1) == 0 ? "purple_terracotta" : "deepslate_tiles") : null); continue; }
                boolean window = (y == 3 || y == 4 || y == 10 || y == 11) && (x == 0 || z == 0);
                t.set(x, y, z, window ? "purple_stained_glass" : wall.at(x, y, z, seed));
            }
        }
        // door (front, -z) and the balcony opening on the top floor (front)
        t.set(0, 1, -3, null);
        t.set(0, 2, -3, null);
        for (int x = -1; x <= 1; x++) for (int y = 8; y <= 10; y++) t.set(x, y, -3, null);
        t.set(0, 7, -4, "deepslate_tile_slab[type=top,waterlogged=false]");
        t.set(-1, 7, -4, "deepslate_tile_slab[type=top,waterlogged=false]");
        t.set(1, 7, -4, "deepslate_tile_slab[type=top,waterlogged=false]");
        // ladder up the back wall (inside), through a hole in the mid floor
        for (int y = 1; y <= 7; y++) t.set(0, y, 2, "ladder[facing=north,waterlogged=false]");
        // stepped roof cone
        int roofH = 9;
        for (int k = 0; k < roofH; k++) {
            double rr = 4.3 - k * 0.47;
            for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d <= rr && d > rr - 1.4) t.set(x, h + 1 + k, z, k % 3 == 1 ? "blue_terracotta" : "purple_concrete");
            }
        }
        t.set(0, h + roofH, 0, "purple_concrete");
        t.set(0, h + roofH + 1, 0, "end_rod[facing=up]");
        // furniture
        t.set(-1, 1, 1, "brewing_stand[has_bottle_0=false,has_bottle_1=false,has_bottle_2=false]");
        t.set(2, 1, 0, "amethyst_cluster[facing=up,waterlogged=false]");
        t.chest(1, 1, 1, "west", "magic_ground");
        t.chest(0, 8, 1, "north", "magic_top");
        t.set(-1, 8, 1, "bookshelf");
        t.set(1, 8, 1, "bookshelf");
        t.set(0, 12, 0, "chain[axis=y,waterlogged=false]");
        t.set(0, 11, 0, "soul_lantern[hanging=true,waterlogged=false]");
        t.set(0, 6, 0, "chain[axis=y,waterlogged=false]");
        t.set(0, 5, 0, HANG_LANTERN);
        // crystals on the island
        int[][] cr = {{-4, -3}, {4, 2}, {-3, 4}};
        for (int[] c : cr) if (t.has(c[0], 0, c[1]) && !t.has(c[0], 1, c[1])) {
            t.set(c[0], 0, c[1], "amethyst_block");
            t.set(c[0], 1, c[1], "amethyst_cluster[facing=up,waterlogged=false]");
        }
        waterfalls(t, 6, 1, seed + 4);
        return t;
    }

    // =================================================================== RUBBLE (filler, no chest)

    public static Tpl rubbleGravel(long seed) {
        Tpl t = new Tpl("rubble_gravel");
        t.radius = 3;
        Noise.Pal top = new Noise.Pal("gravel", 3, "cobblestone", 2, "andesite", 1);
        Noise.Pal rock = new Noise.Pal("cobblestone", 3, "stone", 2, "gravel", 1);
        body(t, 3, round(2.8, 2.4, 0.2, seed), 0, 3.5, seed, top, rock, 1, rock);
        return t;
    }

    public static Tpl rubbleSand(long seed) {
        Tpl t = new Tpl("rubble_sand");
        t.radius = 3;
        Noise.Pal top = new Noise.Pal("sand", 1);
        Noise.Pal rock = new Noise.Pal("sandstone", 3, "stone", 1);
        body(t, 3, round(2.6, 3.0, 0.2, seed), 0, 3.5, seed, top, rock, 1, rock);
        return t;
    }

    /** Snow drift: snow-block hump with snow layers and a little powder-free crust. */
    public static Tpl rubbleSnow(long seed) {
        Tpl t = new Tpl("rubble_snow");
        t.radius = 3;
        Noise.Pal top = new Noise.Pal("snow_block", 1);
        Noise.Pal rock = new Noise.Pal("snow_block", 2, "packed_ice", 1, "stone", 1);
        body(t, 3, round(2.8, 2.6, 0.2, seed), 0, 3.5, seed, top, rock, 1, rock);
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++)
            if (t.has(x, 0, z) && !t.has(x, 1, z) && Noise.hash01(x, 1, z, seed) < 0.6)
                t.set(x, 1, z, "snow[layers=" + (1 + (int) (Noise.hash01(x, 2, z, seed) * 2)) + "]");
        return t;
    }

    /** Ice shard: a jagged chunk of packed and blue ice with one leaning spike. */
    public static Tpl rubbleIce(long seed) {
        Tpl t = new Tpl("rubble_ice");
        t.radius = 3;
        Noise.Pal top = new Noise.Pal("packed_ice", 3, "ice", 1);
        Noise.Pal rock = new Noise.Pal("packed_ice", 3, "blue_ice", 1);
        body(t, 3, round(2.6, 2.4, 0.3, seed), 0, 4, seed, top, rock, 1, rock);
        for (int y = 1; y <= 4; y++) {
            int ox = y / 2;
            t.set(-1 + ox, y, 0, y >= 3 ? "blue_ice" : "packed_ice");
            if (y <= 2) t.set(-1 + ox, y, 1, "packed_ice");
        }
        return t;
    }

    /** Prismarine chunk: a broken block of prismarine bricks with a sea lantern and a sliver of water. */
    public static Tpl rubblePrismarine(long seed) {
        Tpl t = new Tpl("rubble_prismarine");
        t.radius = 3;
        Noise.Pal top = new Noise.Pal("prismarine_bricks", 2, "prismarine", 2, "dark_prismarine", 1);
        Noise.Pal rock = new Noise.Pal("prismarine", 3, "dark_prismarine", 1, "gravel", 1);
        body(t, 3, round(2.7, 2.5, 0.25, seed), 0, 3.5, seed, top, rock, 1, rock);
        t.set(0, 0, 0, "sea_lantern");
        t.set(1, 0, 0, WATER);
        t.set(-1, 1, 1, "prismarine_brick_slab[type=bottom,waterlogged=false]");
        return t;
    }

    /** Oasis: a sandy ring around a small pool with sugar cane, a lily pad and dead bushes. */
    public static Tpl rubbleOasis(long seed) {
        Tpl t = new Tpl("rubble_oasis");
        t.radius = 4;
        Noise.Pal top = new Noise.Pal("sand", 3, "grass_block[snowy=false]", 1);
        Noise.Pal soil = new Noise.Pal("sand", 2, "sandstone", 1);
        Noise.Pal rock = new Noise.Pal("sandstone", 3, "stone", 1);
        body(t, 4, round(3.6, 3.4, 0.2, seed), 0, 4, seed, top, soil, 1, rock);
        for (int x = -1; x <= 0; x++) for (int z = -1; z <= 1; z++) { t.set(x, 0, z, WATER); t.set(x, -1, z, "clay"); }
        t.set(-1, 1, 0, "lily_pad");
        t.set(1, 0, 0, "sand");
        t.set(1, 1, 0, "sugar_cane[age=0]");
        t.set(1, 2, 0, "sugar_cane[age=0]");
        t.set(-2, 0, 1, "sand");
        t.set(-2, 1, 1, "sugar_cane[age=0]");
        t.set(2, 1, -2, "dead_bush");
        t.set(-2, 1, -2, "short_grass");
        return t;
    }

    public static Tpl rubbleDirt(long seed) {
        Tpl t = new Tpl("rubble_dirt");
        t.radius = 3;
        Noise.Pal top = new Noise.Pal("grass_block[snowy=false]", 1);
        Noise.Pal soil = new Noise.Pal("dirt", 1);
        Noise.Pal rock = new Noise.Pal("dirt", 2, "stone", 2);
        body(t, 3, round(2.5, 2.5, 0.2, seed), 0, 3, seed, top, soil, 1, rock);
        scatterPlants(t, 3, 0.4, seed, "short_grass", "fern");
        return t;
    }

    /** Every template by id (for previews and the map). */
    public static Tpl byId(String id, long seed) {
        return switch (id) {
            case "spawn" -> spawn(seed);
            case "mid" -> MidKeep.build(seed);
            case "cave_crag1" -> OreCrag.build(seed, 1);
            case "cave_crag2" -> OreCrag.build(seed, 2);
            case "cave_crag3" -> OreCrag.build(seed, 3);
            case "cave_dripstone" -> caveDripstone(seed);
            case "dungeon_pit" -> dungeonPit(seed);
            case "dungeon_crypt" -> dungeonCrypt(seed);
            case "dungeon_ice" -> dungeonIce(seed);
            case "treasure_clay" -> treasureClay(seed);
            case "treasure_prismarine" -> treasurePrismarine(seed);
            case "treasure_nether" -> treasureNether(seed);
            case "treasure_desert" -> treasureDesert(seed);
            case "treasure_snow" -> treasureSnow(seed);
            case "treasure_mushroom" -> treasureMushroom(seed);
            case "treasure_lush" -> treasureLush(seed);
            case "treasure_geode" -> treasureGeode(seed);
            case "sacrifice" -> sacrifice(seed);
            case "enchanting" -> enchanting(seed);
            case "wizard_tower" -> wizardTower(seed);
            case "rubble_gravel" -> rubbleGravel(seed);
            case "rubble_sand" -> rubbleSand(seed);
            case "rubble_dirt" -> rubbleDirt(seed);
            case "rubble_snow" -> rubbleSnow(seed);
            case "rubble_ice" -> rubbleIce(seed);
            case "rubble_prismarine" -> rubblePrismarine(seed);
            case "rubble_oasis" -> rubbleOasis(seed);
            default -> throw new IllegalArgumentException("unknown island " + id);
        };
    }

    public static final String[] ALL = {"spawn", "mid", "cave_crag1", "cave_crag2", "cave_crag3", "cave_dripstone", "dungeon_pit", "dungeon_crypt",
            "dungeon_ice", "treasure_clay", "treasure_prismarine", "treasure_nether", "treasure_desert", "treasure_snow",
            "treasure_mushroom", "treasure_lush", "treasure_geode", "sacrifice", "enchanting", "wizard_tower",
            "rubble_gravel", "rubble_sand", "rubble_dirt", "rubble_snow", "rubble_ice", "rubble_prismarine", "rubble_oasis"};
    public static final String[] TREASURES = {"treasure_clay", "treasure_prismarine", "treasure_nether", "treasure_desert",
            "treasure_snow", "treasure_mushroom", "treasure_lush", "treasure_geode"};
}
