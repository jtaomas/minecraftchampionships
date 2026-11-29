package com.mcm.games.skybattle.map;

/**
 * Mid island: "The Archmage's Keep" (our own design, inspired by the MCC centre castle idea, bigger).
 * <ul>
 *   <li>Island ~49 across, the border closes on it.</li>
 *   <li>Round curtain wall (radius ~16.5, 6 high) with battlements and a walkable wall-walk, 4 gates.</li>
 *   <li>4 corner towers on the wall with purple cone roofs: ladder ground -> wall-walk -> top room (chest).</li>
 *   <li>Central keep, 13x13, 3 levels: hall (2 chests), upper floor (2 chests), roof with a spire; stairs inside.</li>
 *   <li>Underground vault under the keep (4 chests): grand stair down from the hall, plus 2 stairwells up into the
 *       courtyard, so it always has 3 exits.</li>
 * </ul>
 * Lore: the keep belongs to an unnamed archmage whose curse makes the island's own blocks unbreakable (runtime rule),
 * so nobody can tunnel into the vault or dig around a fight.
 */
public final class MidKeep {
    private MidKeep() {}

    static final String WALL = "stone_bricks";
    static final String PURPLE = "purple_terracotta", GOLD = "yellow_terracotta";

    public static Tpl build(long seed) {
        Tpl t = new Tpl("mid");
        t.radius = 25;
        Noise.Pal grass = new Noise.Pal("grass_block[snowy=false]", 8, "coarse_dirt", 1, "moss_block", 1);
        Noise.Pal dirt = new Noise.Pal("dirt", 5, "coarse_dirt", 1);
        Noise.Pal rock = new Noise.Pal("stone", 5, "andesite", 3, "cobblestone", 2, "tuff", 1.5, "deepslate", 1);
        Islands.body(t, 25, Islands.round(24.5, 24.5, 0.06, seed), 0, 20, seed, grass, dirt, 2, rock);
        // make sure the ground under the castle is solid down to y -12 (the vault sits at -10)
        for (int x = -16; x <= 16; x++) for (int z = -16; z <= 16; z++)
            if (x * x + z * z <= 16 * 16) for (int y = -12; y <= -1; y++) if (!t.has(x, y, z)) t.set(x, y, z, rock.at(x, y, z, seed));
        Noise.Pal wallP = new Noise.Pal(WALL, 6, "mossy_stone_bricks", 1.5, "cracked_stone_bricks", 1.2, "andesite", 0.5);

        courtyard(t, seed);
        curtainWall(t, seed, wallP);
        int[][] towers = {{12, 12}, {-12, 12}, {12, -12}, {-12, -12}};
        for (int[] c : towers) tower(t, seed, c[0], c[1], wallP);
        keep(t, seed, wallP);
        vault(t, seed);
        // outside: paths from the gates to the rim, boulders, lantern posts, waterfalls
        for (int i = 17; i <= 24; i++)
            for (int w = -1; w <= 1; w++) {
                int[][] cells = {{w, -i}, {w, i}, {-i, w}, {i, w}};
                for (int[] c : cells) if (t.has(c[0], 0, c[1]) && !t.has(c[0], 1, c[1])) t.set(c[0], 0, c[1], "dirt_path");
            }
        Islands.scatterPlants(t, 25, 0.10, seed + 7, "short_grass", "short_grass", "poppy", "cornflower");
        Islands.waterfalls(t, 25, 6, seed + 11);
        Walk.connect(t);
        return t;
    }

    static double d(int x, int z) { return Math.sqrt(x * x + z * z); }

    /** Paved courtyard inside the wall, with an amethyst sigil ring around the keep (the archmage's ward). */
    static void courtyard(Tpl t, long seed) {
        for (int x = -16; x <= 16; x++)
            for (int z = -16; z <= 16; z++) {
                double r = d(x, z);
                if (r >= 15.5) continue;
                for (int y = 1; y <= 30; y++) t.set(x, y, z, null);
                String b;
                if (Math.abs(r - 10.5) < 0.5) b = (x + z & 1) == 0 ? "amethyst_block" : PURPLE;
                else if (Math.abs(r - 9.5) < 0.5 || Math.abs(r - 11.5) < 0.5) b = "polished_deepslate";
                else b = (x + z & 1) == 0 ? "polished_andesite" : Noise.hash01(x, 0, z, seed) < 0.2 ? "cracked_stone_bricks" : WALL;
                t.set(x, 0, z, b);
            }
    }

    /** Curtain wall ring 15.5..17.5, top at y 6 (feet 7 on the wall-walk), merlons on the outer edge, 4 gates. */
    static void curtainWall(Tpl t, long seed, Noise.Pal wallP) {
        for (int x = -18; x <= 18; x++)
            for (int z = -18; z <= 18; z++) {
                double r = d(x, z);
                if (r < 15.5 || r >= 17.5) continue;
                for (int y = 0; y <= 6; y++) t.set(x, y, z, y == 6 ? "polished_andesite" : y == 5 ? GOLD : wallP.at(x, y, z, seed));
                if (r >= 16.5) {
                    int seg = (int) Math.floor((Math.atan2(z, x) + Math.PI) * 16.5 / 2.0);
                    if ((seg & 1) == 0) t.set(x, 7, z, wallP.at(x, 7, z, seed));
                }
                for (int y = -1; y >= -4; y--) if (!t.has(x, y, z)) t.set(x, y, z, "stone");
            }
        // gates: 3 wide, 4 high, chiseled jambs and a purple banner block over each
        for (int s = -1; s <= 1; s += 2)
            for (int i = 15; i <= 18; i++)
                for (int w = -1; w <= 1; w++)
                    for (int y = 1; y <= 4; y++) {
                        t.set(w, y, s * i, null);
                        t.set(s * i, y, w, null);
                    }
        for (int s = -1; s <= 1; s += 2) {
            for (int y = 1; y <= 5; y++) {
                t.set(-2, y, s * 16, "chiseled_stone_bricks");
                t.set(2, y, s * 16, "chiseled_stone_bricks");
                t.set(s * 16, y, -2, "chiseled_stone_bricks");
                t.set(s * 16, y, 2, "chiseled_stone_bricks");
            }
            for (int w = -1; w <= 1; w++) {
                t.set(w, 0, s * 16, "polished_andesite");
                t.set(s * 16, 0, w, "polished_andesite");
                t.set(w, 0, s * 17, "polished_andesite");
                t.set(s * 17, 0, w, "polished_andesite");
            }
            t.set(0, 5, s * 17, PURPLE);
            t.set(s * 17, 5, 0, PURPLE);
        }
    }

    /**
     * Round tower centred on the wall at (cx, cz): radius 3.5, floors at y 6 (wall-walk level) and y 12, purple cone
     * roof, ladder on the outer side from the ground to the top room, doors to the courtyard and onto the wall-walk.
     */
    static void tower(Tpl t, long seed, int cx, int cz, Noise.Pal wallP) {
        int sx = Integer.signum(cx), sz = Integer.signum(cz);
        for (int x = -4; x <= 4; x++)
            for (int z = -4; z <= 4; z++) {
                double r = d(x, z);
                if (r >= 3.6) continue;
                boolean ring = r >= 2.5;
                for (int y = 0; y <= 14; y++) {
                    String b;
                    if (ring) b = y == 13 || y == 14 ? (Math.abs(x) + Math.abs(z) == 3 && y == 13 ? "purple_stained_glass" : wallP.at(cx + x, y, cz + z, seed))
                            : y == 5 || y == 11 ? GOLD : wallP.at(cx + x, y, cz + z, seed);
                    else b = y == 0 || y == 6 || y == 12 ? "spruce_planks" : null;
                    t.set(cx + x, y, cz + z, b);
                }
                for (int y = -1; y >= -6; y--) if (!t.has(cx + x, y, cz + z)) t.set(cx + x, y, cz + z, "stone");
            }
        // cone roof
        for (int k = 0; k < 8; k++) {
            double rr = 4.6 - k * 0.55;
            for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
                double r = d(x, z);
                if (r <= rr && r > rr - 1.3) t.set(cx + x, 15 + k, cz + z, k % 3 == 2 ? "blue_terracotta" : "purple_concrete");
            }
        }
        t.set(cx, 22, cz, "purple_concrete");
        t.set(cx, 23, cz, "end_rod[facing=up]");
        // ladder on the outer side (away from the courtyard), through holes in both floors
        int lx = cx + 2 * sx;
        String face = sx > 0 ? "west" : "east";
        for (int y = 1; y <= 12; y++) {
            if (!Bs.fullSolid(t.get(lx + sx, y, cz))) t.set(lx + sx, y, cz, WALL);
            t.set(lx, y, cz, "ladder[facing=" + face + ",waterlogged=false]");
        }
        // courtyard door (towards the centre) and the two wall-walk doors (along the wall ring)
        for (int x = -4; x <= 4; x++)
            for (int z = -4; z <= 4; z++) {
                double r = d(x, z);
                if (r < 2.5 || r >= 3.6) continue;
                double toCentre = -(x * sx + z * sz) / (r * Math.sqrt(2));
                if (toCentre > 0.85) for (int y = 1; y <= 2; y++) t.set(cx + x, y, cz + z, null);
                double R = d(cx + x, cz + z);
                if (R >= 15.5 && R < 17.5 && Math.abs(toCentre) < 0.5) for (int y = 7; y <= 8; y++) t.set(cx + x, y, cz + z, null);
            }
        // top room: chest against the inner wall, lantern
        t.chest(cx - sx, 13, cz - sz, sx > 0 ? "west" : "east", "mid");
        t.set(cx, 14, cz, Islands.HANG_LANTERN);
    }

    /** The keep: 13x13 (walls at |x|,|z| = 6), floors at y 0 / 6 / 12, two staircases, a spire, 4 chests. */
    static void keep(Tpl t, long seed, Noise.Pal wallP) {
        for (int x = -6; x <= 6; x++)
            for (int z = -6; z <= 6; z++) {
                boolean wall = Math.abs(x) == 6 || Math.abs(z) == 6;
                boolean corner = Math.abs(x) == 6 && Math.abs(z) == 6;
                for (int y = 0; y <= 12; y++) {
                    String b;
                    if (wall) b = corner ? "chiseled_stone_bricks" : y == 6 || y == 12 ? GOLD : wallP.at(x, y, z, seed);
                    else b = y == 0 ? ((x + z & 1) == 0 ? "polished_deepslate" : "deepslate_tiles")
                            : y == 6 ? "spruce_planks" : y == 12 ? "polished_andesite" : null;
                    t.set(x, y, z, b);
                }
                // battlements on the roof edge
                if (wall && ((x + z) & 1) == 0) t.set(x, 13, z, wallP.at(x, 13, z, seed));
            }
        // windows and purple "banner" stripes
        for (int s = -1; s <= 1; s += 2)
            for (int w = -3; w <= 3; w += 6)
                for (int y : new int[]{3, 4, 9, 10}) { t.set(w, y, s * 6, "purple_stained_glass"); t.set(s * 6, y, w, "purple_stained_glass"); }
        for (int s = -1; s <= 1; s += 2) for (int y = 7; y <= 11; y++) { t.set(0, y, s * 6, PURPLE); t.set(s * 6, y, 0, PURPLE); }
        // doors: 3 wide, 4 high, front (-z) and back (+z)
        for (int s = -1; s <= 1; s += 2) for (int w = -1; w <= 1; w++) for (int y = 1; y <= 4; y++) t.set(w, y, s * 6, null);
        // stair 1: hall -> upper floor, east side (x 4..5), rising towards +z
        for (int i = 0; i <= 5; i++) {
            for (int x = 4; x <= 5; x++) {
                for (int y = 1; y < 1 + i; y++) t.set(x, y, -4 + i, WALL);
                t.set(x, 1 + i, -4 + i, "stone_brick_stairs[facing=south,half=bottom,shape=straight,waterlogged=false]");
            }
        }
        for (int x = 4; x <= 5; x++) for (int z = -4; z <= 0; z++) t.set(x, 6, z, null);
        // stair 2: upper floor -> roof, west side (x -5..-4), rising towards -z
        for (int i = 0; i <= 5; i++) {
            for (int x = -5; x <= -4; x++) {
                for (int y = 7; y < 7 + i; y++) t.set(x, y, 4 - i, WALL);
                t.set(x, 7 + i, 4 - i, "stone_brick_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]");
            }
        }
        for (int x = -5; x <= -4; x++) for (int z = 0; z <= 4; z++) t.set(x, 12, z, null);
        // grand stair down to the vault: x -1..0, from z -4 (y -1) to z 5 (y -10), rising towards -z
        for (int i = 0; i <= 9; i++)
            for (int x = -1; x <= 0; x++) {
                int z = -4 + i, y = -1 - i;
                t.set(x, 0, z, null);
                for (int yy = y + 1; yy <= 0; yy++) t.set(x, yy, z, null);
                t.set(x, y, z, "deepslate_brick_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]");
                if (!t.has(x, y - 1, z)) t.set(x, y - 1, z, "deepslate_bricks");
            }
        // stairwell sides and a low railing in the hall
        for (int z = -4; z <= 5; z++)
            for (int x = -2; x <= 1; x += 3) {
                for (int y = -10; y <= 0; y++) if (!t.has(x, y, z) || y == 0) t.set(x, y, z, "deepslate_bricks");
                t.set(x, 1, z, "deepslate_brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
            }
        // chests: 2 in the hall, 2 upstairs
        t.chest(-4, 1, 4, "north", "mid");
        t.chest(3, 1, 4, "north", "mid");
        t.chest(2, 7, 5, "north", "mid");
        t.chest(2, 7, -5, "south", "mid");
        t.set(-3, 5, -3, Islands.HANG_LANTERN);
        t.set(3, 5, 3, Islands.HANG_LANTERN);
        t.set(0, 11, 0, Islands.HANG_LANTERN);
        // spire on the roof
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) for (int y = 13; y <= 18; y++) t.set(x, y, z, y == 16 ? GOLD : WALL);
        for (int k = 0; k < 5; k++) {
            double rr = 2.4 - k * 0.5;
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) if (d(x, z) <= rr) t.set(x, 19 + k, z, "purple_concrete");
        }
        t.set(0, 24, 0, "end_rod[facing=up]");
    }

    /** Vault under the keep: interior |x|,|z| <= 7, feet at y -9, 4 high, pillars, 4 chests, 2 stairwells up. */
    static void vault(Tpl t, long seed) {
        for (int x = -8; x <= 8; x++)
            for (int z = -8; z <= 8; z++) {
                boolean wall = Math.abs(x) == 8 || Math.abs(z) == 8;
                for (int y = -10; y <= -5; y++) {
                    String b;
                    if (y == -10) b = (x + z & 1) == 0 ? "polished_deepslate" : "deepslate_tiles";
                    else if (y == -5 || wall) b = "deepslate_bricks";
                    else b = null;
                    if (x >= -2 && x <= 1 && z >= -4 && z <= 5 && y > -10) continue;   // the grand stairwell
                    t.set(x, y, z, b);
                }
            }
        int[][] pillars = {{4, 4}, {-4, 4}, {4, -4}, {-4, -4}};
        for (int[] p : pillars) for (int y = -9; y <= -6; y++) t.set(p[0], y, p[1], "chiseled_deepslate");
        for (int[] p : pillars) t.set(p[0], -6, p[1], "soul_lantern[hanging=false,waterlogged=false]");
        t.chest(-6, -9, 0, "east", "mid");
        t.chest(6, -9, -3, "west", "mid");
        t.chest(-3, -9, -6, "south", "mid");
        t.chest(3, -9, 6, "north", "mid");
        t.set(0, -9, -7, "amethyst_cluster[facing=up,waterlogged=false]");
        // two stairwells from the vault up into the courtyard (east and west), rising towards -z
        for (int s = -1; s <= 1; s += 2) {
            int x0 = s > 0 ? 9 : -10;
            // tunnel from the vault wall to the stair foot at z 1..2
            for (int xx = s > 0 ? 8 : -11; xx <= (s > 0 ? 11 : -8); xx++)
                for (int z = 1; z <= 2; z++) {
                    for (int y = -9; y <= -7; y++) t.set(xx, y, z, null);
                    t.set(xx, -10, z, "polished_deepslate");
                    t.set(xx, -6, z, "deepslate_bricks");
                }
            for (int i = 0; i <= 8; i++)
                for (int x = x0; x <= x0 + 1; x++) {
                    int z = -8 + i, y = -1 - i;
                    for (int yy = y + 1; yy <= 4; yy++) t.set(x, yy, z, null);
                    t.set(x, y, z, "deepslate_brick_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]");
                    if (!t.has(x, y - 1, z)) t.set(x, y - 1, z, "deepslate_bricks");
                }
            // landing at the foot, joining the tunnel
            for (int x = x0; x <= x0 + 1; x++) for (int z = 1; z <= 2; z++) { for (int y = -9; y <= -7; y++) t.set(x, y, z, null); t.set(x, -10, z, "polished_deepslate"); }
            // low wall round the courtyard opening, open at the top end (-z)
            for (int z = -8; z <= 1; z++) {
                t.set(x0 - 1, 1, z, "deepslate_brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
                t.set(x0 + 2, 1, z, "deepslate_brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
            }
            for (int x = x0; x <= x0 + 1; x++) t.set(x, 1, 1, "deepslate_brick_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
        }
    }
}
