package com.mcm.games.skybattle.map;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Ore Crag (resource island), 3 variants. A big craggy rock (~25 across, ~30 tall) with a peak on one side, worked
 * as a mine: a ladder shaft from the top into a timbered chamber, a timbered tunnel out to a wooden balcony on the
 * side, and a service ladder from that tunnel back up to the top (so there is always a way in and out).
 * <ul>
 *   <li>1 "Headframe": plank deck with railings and a timber headframe over the shaft.</li>
 *   <li>2 "Twin adits": headframe, plus a second tunnel and balcony on the other side.</li>
 *   <li>3 "Quarry": an open stepped quarry pit on top with timber retaining walls and a crane.</li>
 * </ul>
 * Coal and iron show on the chamber and tunnel walls (more hidden in the rock); three diamond ores are sealed
 * in the deepslate keel, a long dig down.
 */
public final class OreCrag {
    private OreCrag() {}

    static final String PLANK = "spruce_planks", FENCE = "spruce_fence", BEAM = "dark_oak_planks";
    static final int CH_FLOOR = -12;     // chamber and tunnel floor block y (feet at -11)
    static final int DECK = 2;           // deck block y (feet at 3)

    static final Set<String> HOST = Set.of("minecraft:stone", "minecraft:andesite", "minecraft:tuff", "minecraft:granite",
            "minecraft:cobblestone");

    public static Tpl build(long seed, int v) {
        Tpl t = new Tpl("cave_crag" + v);
        t.radius = 13;
        double px = v == 1 ? 0.7 : v == 2 ? -0.8 : 0.15, pz = v == 1 ? 0.7 : v == 2 ? 0.6 : 1.0;
        double pl = Math.hypot(px, pz);
        px /= pl;
        pz /= pl;
        double[][] blobs = {
                {0, -7, 0, 9.5, 11, 8.5},
                {px * 5, -3, pz * 5, 6.5, 9.5, 6.5},
                {1, -17, 0, 4.5, 7, 4.5},
                {-pz * 6.5, -6, px * 6.5, 4.5, 6, 4.5},
                {pz * 6, -9, -px * 6, 4, 5, 4},
        };
        Noise.Pal rock = new Noise.Pal("stone", 5, "andesite", 3, "tuff", 1.5, "cobblestone", 0.8);
        Noise.Pal deep = new Noise.Pal("deepslate", 6, "cobbled_deepslate", 1, "tuff", 1);
        for (int x = -14; x <= 14; x++)
            for (int z = -14; z <= 14; z++) {
                double dot = x * px + z * pz;
                int topH = (int) Math.round(Math.max(0, (dot - 3) / 7.0) * 8 + Noise.value2(x * 0.4, z * 0.4, seed + 4) * 1.6);
                for (int y = -27; y <= 11; y++) {
                    if (y > topH) continue;
                    double best = 9;
                    for (double[] b : blobs) {
                        double dx = (x - b[0]) / b[3], dy = (y - b[1]) / b[4], dz = (z - b[2]) / b[5];
                        best = Math.min(best, Math.sqrt(dx * dx + dy * dy + dz * dz));
                    }
                    best += (Noise.value2(x * 0.3 + y * 0.17, z * 0.3, seed + 3) - 0.5) * 0.35;
                    if (best >= 1) continue;
                    t.set(x, y, z, y <= -14 ? deep.at(x, y, z, seed + 1) : rock.at(x, y, z, seed + 2));
                }
            }
        // rock spires on the peak side, leaning slightly outwards
        for (int s = 0; s < 4; s++) {
            double a = Math.atan2(pz, px) + (s - 1.5) * 0.45 + (Noise.hash01(s, 1, 2, seed) - 0.5) * 0.2;
            double d = 7.5 + Noise.hash01(s, 2, 3, seed) * 3;
            int cx = (int) Math.round(Math.cos(a) * d), cz = (int) Math.round(Math.sin(a) * d);
            int base = t.top(cx, cz);
            if (base == Integer.MIN_VALUE) continue;
            int h = 4 + (int) (Noise.hash01(s, 4, 5, seed) * 6);
            for (int y = base - 3; y <= base + h; y++) {
                double k = (double) (y - base + 3) / (h + 3);
                double rad = 2.2 * (1 - k) + 0.6;
                int ox = (int) Math.round(Math.cos(a) * k * 1.5), oz = (int) Math.round(Math.sin(a) * k * 1.5);
                for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++)
                    if (x * x + z * z <= rad * rad) t.set(cx + ox + x, y, cz + oz + z, rock.at(cx + x, y, cz + z, seed + 8));
            }
        }
        // surface dressing on the flatter top
        for (int x = -14; x <= 14; x++)
            for (int z = -14; z <= 14; z++) {
                int top = t.top(x, z);
                if (top < -3 || top == Integer.MIN_VALUE) continue;
                double h = Noise.hash01(x, top, z, seed + 21);
                boolean flat = t.has(x - 1, top, z) && t.has(x + 1, top, z) && t.has(x, top, z - 1) && t.has(x, top, z + 1);
                if (!flat) continue;
                t.set(x, top, z, h < 0.3 ? "moss_block" : h < 0.45 ? "gravel" : h < 0.55 ? "coarse_dirt" : t.get(x, top, z));
            }

        chamber(t, seed);
        int mouth = adit(t, seed, 0, -1);               // front tunnel along -z
        serviceLadder(t, 2, mouth + 1, 0, 1);
        for (int y = CH_FLOOR + 1; y <= CH_FLOOR + 2; y++) t.set(1, y, mouth + 1, null);   // no support post in front of it
        if (v == 2) adit(t, seed + 7, 1, 0);              // side tunnel along +x
        if (v == 3) quarry(t, seed);
        else { shaft(t, DECK); deck(t, seed); }
        // timber ledges with framed (dead-end) mine entrances on the sides
        if (v == 1) { ledge(t, 1, 0, -4); ledge(t, -1, 0, -7); }
        if (v == 2) { ledge(t, -1, 0, -3); ledge(t, 0, 1, -6); }
        if (v == 3) { ledge(t, 1, 0, -5); ledge(t, -1, 0, -2); }

        // ores: visible ones on chamber/tunnel walls first, then hidden ones in the rock, diamonds sealed in the keel
        List<int[]> placed = new ArrayList<>();
        // veins: some showing on the chamber/tunnel walls, more hidden in the rock (about 40 coal, 20-25 iron)
        // the chest goes in before the ores so it can never cover a vein's only opening
        t.chest(-3, CH_FLOOR + 1, 0, "east", "cave_cache");
        // every vein touches air (outside faces, chamber, tunnels, quarry); diamonds sit behind exactly one block
        Islands.veins(t, seed + 31, "coal_ore", 10, 5, 8, -13, 6, HOST, 1, 13, placed);
        Islands.veins(t, seed + 33, "iron_ore", 8, 4, 7, -14, 4, HOST, 1, 13, placed);
        Islands.buriedOne(t, seed + 37, "deepslate_diamond_ore", Islands.diamondCount(seed), -26, -13, Islands.DEEP, 10, placed);

        Walk.connect(t);
        return t;
    }

    /** Visible ores: host blocks with an air neighbour, near the middle (chamber and tunnel walls). */
    static void ores(Tpl t, long seed, String ore, int count, int yMin, int yMax, boolean exposed, List<int[]> placed) {
        List<int[]> cand = new ArrayList<>();
        for (long k : t.blocks.keySet()) {
            int x = Tpl.kx(k), y = Tpl.ky(k), z = Tpl.kz(k);
            if (y < yMin || y > yMax || Math.abs(x) > 8 || Math.abs(z) > 8 || !HOST.contains(t.blocks.get(k))) continue;
            boolean air = !t.has(x + 1, y, z) || !t.has(x - 1, y, z) || !t.has(x, y, z + 1) || !t.has(x, y, z - 1) || !t.has(x, y + 1, z);
            if (exposed != air) continue;
            cand.add(new int[]{x, y, z});
        }
        cand.sort((a, b) -> Double.compare(Noise.hash01(a[0], a[1], a[2], seed), Noise.hash01(b[0], b[1], b[2], seed)));
        int n = 0;
        for (int[] c : cand) {
            if (n >= count) break;
            boolean ok = true;
            for (int[] p : placed) if (Math.abs(p[0] - c[0]) + Math.abs(p[1] - c[1]) + Math.abs(p[2] - c[2]) < 3) ok = false;
            if (!ok) continue;
            t.set(c[0], c[1], c[2], ore);
            placed.add(c);
            n++;
        }
    }

    /** Timbered chamber around (0, -10, 0): feet at y -11, 4 high, posts and ceiling beams, lanterns. */
    static void chamber(Tpl t, long seed) {
        for (int x = -6; x <= 6; x++)
            for (int z = -5; z <= 5; z++) {
                double e = x * x / 30.0 + z * z / 22.0 + (Noise.value2(x * 0.5, z * 0.5, seed + 9) - 0.5) * 0.2;
                if (e >= 1) continue;
                for (int y = CH_FLOOR + 1; y <= CH_FLOOR + 4; y++) t.set(x, y, z, null);
                if (x * x / 14.0 + z * z / 10.0 < 1) t.set(x, CH_FLOOR + 5, z, null);
                if (!t.has(x, CH_FLOOR, z)) t.set(x, CH_FLOOR, z, "stone");
                if (Noise.hash01(x, CH_FLOOR, z, seed + 2) < 0.2) t.set(x, CH_FLOOR, z, "gravel");
            }
        for (int sx = -1; sx <= 1; sx += 2)
            for (int sz = -1; sz <= 1; sz += 2) {
                for (int y = CH_FLOOR + 1; y <= CH_FLOOR + 3; y++) t.set(3 * sx, y, 2 * sz, FENCE);
            }
        for (int x = -4; x <= 4; x++) for (int sz = -1; sz <= 1; sz += 2) t.set(x, CH_FLOOR + 4, 2 * sz, BEAM);
        t.set(-2, CH_FLOOR + 3, -2, Islands.HANG_LANTERN);
        t.set(2, CH_FLOOR + 3, 2, Islands.HANG_LANTERN);
        t.set(4, CH_FLOOR + 1, -1, "cobweb");
        t.set(-1, CH_FLOOR + 1, -3, "torch");
    }

    /**
     * Timbered tunnel from the chamber outwards along (dx, dz), 3 wide and 3 high, supports every 3 blocks, and a
     * wooden balcony with railings where it leaves the rock. Returns the last tunnel cell inside the rock along the axis.
     */
    static int adit(Tpl t, long seed, int dx, int dz) {
        int lastRock = 0, empty = 0, step = 3;
        int s;
        for (s = 3; s <= 18; s++) {
            boolean rock = false;
            for (int w = -1; w <= 1; w++)
                for (int y = CH_FLOOR + 1; y <= CH_FLOOR + 3; y++) {
                    int x = dx * s + (dz != 0 ? w : 0), z = dz * s + (dx != 0 ? w : 0);
                    if (t.has(x, y, z)) rock = true;
                    t.set(x, y, z, null);
                }
            if (rock) { lastRock = s; empty = 0; } else if (++empty >= 2) break;
            for (int w = -1; w <= 1; w++) {
                int x = dx * s + (dz != 0 ? w : 0), z = dz * s + (dx != 0 ? w : 0);
                if (rock && !t.has(x, CH_FLOOR, z)) t.set(x, CH_FLOOR, z, "stone");
            }
            if (rock && s % step == 1 && s > 3) {
                for (int w = -1; w <= 1; w += 2) {
                    int x = dx * s + (dz != 0 ? w : 0), z = dz * s + (dx != 0 ? w : 0);
                    t.set(x, CH_FLOOR + 1, z, FENCE);
                    t.set(x, CH_FLOOR + 2, z, FENCE);
                }
                for (int w = -1; w <= 1; w++) {
                    int x = dx * s + (dz != 0 ? w : 0), z = dz * s + (dx != 0 ? w : 0);
                    t.set(x, CH_FLOOR + 3, z, BEAM);
                }
            }
        }
        // clear the overhang just outside the mouth so the balcony has head room
        for (int o = 1; o <= 3; o++)
            for (int w = -2; w <= 2; w++)
                for (int y = CH_FLOOR + 1; y <= CH_FLOOR + 4; y++) {
                    int x = dx * (lastRock + o) + (dz != 0 ? w : 0), z = dz * (lastRock + o) + (dx != 0 ? w : 0);
                    t.set(x, y, z, null);
                }
        // balcony: 3 deep, 5 wide, at floor level, railings on the outer sides, braces underneath
        for (int o = 1; o <= 3; o++)
            for (int w = -2; w <= 2; w++) {
                int x = dx * (lastRock + o) + (dz != 0 ? w : 0), z = dz * (lastRock + o) + (dx != 0 ? w : 0);
                t.set(x, CH_FLOOR, z, PLANK);
                boolean outer = o == 3 || Math.abs(w) == 2;
                if (outer) t.set(x, CH_FLOOR + 1, z, FENCE);
                if (o == 3 && Math.abs(w) == 2) {
                    t.set(x, CH_FLOOR + 2, z, Islands.LANTERN);
                    for (int y = CH_FLOOR - 1; y >= CH_FLOOR - 3; y--) t.set(x, y, z, FENCE);
                }
                if (o == 3 && Math.abs(w) < 2) {
                    String face = dz < 0 ? "south" : dz > 0 ? "north" : dx > 0 ? "west" : "east";
                    t.set(x, CH_FLOOR - 1, z, "spruce_stairs[facing=" + face + ",half=top,shape=straight,waterlogged=false]");
                }
            }
        // the tunnel mouth gets a heavier frame
        for (int w = -2; w <= 2; w += 4) {
            int x = dx * lastRock + (dz != 0 ? w : 0), z = dz * lastRock + (dx != 0 ? w : 0);
            for (int y = CH_FLOOR + 1; y <= CH_FLOOR + 3; y++) t.set(x, y, z, "stripped_spruce_log[axis=y]");
        }
        for (int w = -2; w <= 2; w++) {
            int x = dx * lastRock + (dz != 0 ? w : 0), z = dz * lastRock + (dx != 0 ? w : 0);
            t.set(x, CH_FLOOR + 4, z, "stripped_spruce_log[axis=" + (dz != 0 ? "x" : "z") + "]");
        }
        return dz != 0 ? dz * lastRock : dx * lastRock;
    }

    /**
     * A timber ledge stuck to the rock face along (dx, dz) at floor height y: 4 wide, 2 deep, railings, posts and
     * braces underneath, and a framed mine entrance (a short dead-end notch with a cobweb) in the face behind it.
     */
    static void ledge(Tpl t, int dx, int dz, int y) {
        int face = 0;
        for (int s = 0; s <= 16; s++) if (t.has(dx * s, y + 1, dz * s) || t.has(dx * s, y, dz * s)) face = s;
        if (face < 4) return;
        int wx = dz != 0 ? 1 : 0, wz = dx != 0 ? 1 : 0;
        String braceFace = dz < 0 ? "south" : dz > 0 ? "north" : dx > 0 ? "west" : "east";
        for (int o = 1; o <= 2; o++)
            for (int w = -2; w <= 1; w++) {
                int x = dx * (face + o) + wx * w, z = dz * (face + o) + wz * w;
                for (int yy = y + 1; yy <= y + 3; yy++) t.set(x, yy, z, null);
                t.set(x, y, z, PLANK);
                if (o == 2 || w == -2 || w == 1) t.set(x, y + 1, z, FENCE);
                if (o == 2 && (w == -2 || w == 1)) for (int yy = y - 1; yy >= y - 4; yy--) t.set(x, yy, z, FENCE);
                if (o == 2 && w > -2 && w < 1) t.set(x, y - 1, z, "spruce_stairs[facing=" + braceFace + ",half=top,shape=straight,waterlogged=false]");
            }
        t.set(dx * (face + 2) + wx * -2, y + 2, dz * (face + 2) + wz * -2, Islands.LANTERN);
        // entrance notch 2 deep into the face, framed with stripped logs
        for (int d = 0; d <= 1; d++)
            for (int yy = y + 1; yy <= y + 2; yy++) t.set(dx * (face - d), yy, dz * (face - d), null);
        if (!t.has(dx * face, y, dz * face)) t.set(dx * face, y, dz * face, PLANK);
        t.set(dx * (face - 1), y + 1, dz * (face - 1), "cobweb");
        for (int w = -1; w <= 1; w += 2)
            for (int yy = y + 1; yy <= y + 2; yy++) t.set(dx * face + wx * w, yy, dz * face + wz * w, "stripped_spruce_log[axis=y]");
        for (int w = -1; w <= 1; w++)
            t.set(dx * face + wx * w, y + 3, dz * face + wz * w, "stripped_spruce_log[axis=" + (dz != 0 ? "x" : "z") + "]");
    }

    /**
     * Ladder in a 1x1 shaft at (x, z), from the tunnel floor up to the surface. The ladder hangs on the block at
     * (x + bx, z + bz), which is forced solid all the way up.
     */
    static void serviceLadder(Tpl t, int x, int z, int bx, int bz) {
        int top = CH_FLOOR + 1;
        for (int y = CH_FLOOR + 1; y <= 12; y++) if (t.has(x, y, z) || t.has(x + bx, y, z + bz)) top = y;
        String face = bz > 0 ? "north" : bz < 0 ? "south" : bx > 0 ? "west" : "east";
        for (int y = CH_FLOOR + 1; y <= top; y++) {
            if (!Bs.fullSolid(t.get(x + bx, y, z + bz))) t.set(x + bx, y, z + bz, "stone");
            t.set(x, y, z, "ladder[facing=" + face + ",waterlogged=false]");
            // close the shaft sides so it reads as a shaft, not a slot
            int[][] side = bx == 0 ? new int[][]{{1, 0}, {-1, 0}} : new int[][]{{0, 1}, {0, -1}};
            if (y > CH_FLOOR + 3) for (int[] sd : side) if (!t.has(x + sd[0], y, z + sd[1])) t.set(x + sd[0], y, z + sd[1], PLANK);
        }
        for (int y = top + 1; y <= top + 2; y++) t.set(x, y, z, null);
        if (!t.has(x + bx, top + 1, z + bz)) t.set(x + bx, top + 1, z + bz, null);
        // a little landing on the surface side of the exit
        if (!Bs.fullSolid(t.get(x + bx, top, z + bz))) t.set(x + bx, top, z + bz, PLANK);
    }

    /** Ladder shaft from the chamber up to deck level {@code topY}: cells x -1..0, z 0..1, ladder on (0, *, 1). */
    static void shaft(Tpl t, int topY) {
        for (int y = CH_FLOOR + 1; y <= topY + 4; y++)
            for (int x = -1; x <= 0; x++) for (int z = 0; z <= 1; z++) t.set(x, y, z, null);
        for (int y = CH_FLOOR + 1; y <= topY; y++) {
            if (!Bs.fullSolid(t.get(0, y, 2))) t.set(0, y, 2, y <= CH_FLOOR + 4 ? PLANK : "stone");
            t.set(0, y, 1, "ladder[facing=north,waterlogged=false]");
        }
    }

    /** Plank deck over the shaft with railings, posts down to the rock, and a timber headframe with a hanging lantern. */
    static void deck(Tpl t, long seed) {
        for (int x = -3; x <= 2; x++)
            for (int z = -2; z <= 3; z++) {
                for (int y = DECK + 1; y <= DECK + 6; y++) if (!(x == 0 && z == 1)) t.set(x, y, z, null);
                boolean shaft = x >= -1 && x <= 0 && z >= 0 && z <= 1;
                if (!shaft) t.set(x, DECK, z, PLANK);
                if (x == -3 || x == 2 || z == -2 || z == 3) {
                    boolean gap = (z == -2 && (x == -1 || x == 0)) || (x == 2 && (z == 0 || z == 1)) || (x == -3 && (z == 0 || z == 1));
                    if (!gap && !shaft) t.set(x, DECK + 1, z, FENCE);
                }
            }
        int[][] corners = {{-3, -2}, {2, -2}, {-3, 3}, {2, 3}};
        for (int[] c : corners) for (int y = DECK - 1; y >= DECK - 8 && !t.has(c[0], y, c[1]); y--) t.set(c[0], y, c[1], FENCE);
        // steps down from the deck gaps to the rock around it
        int[][] gaps = {{-1, -3}, {0, -3}, {3, 0}, {3, 1}, {-4, 0}, {-4, 1}};
        for (int[] g : gaps) {
            int top = t.top(g[0], g[1]);
            if (top < DECK - 1 && top > DECK - 4) t.set(g[0], top + 1, g[1], PLANK);
        }
        // headframe
        int[][] posts = {{-2, -1}, {1, -1}, {-2, 2}, {1, 2}};
        for (int[] p : posts) for (int y = DECK + 1; y <= DECK + 4; y++) t.set(p[0], y, p[1], FENCE);
        for (int x = -2; x <= 1; x++) { t.set(x, DECK + 5, -1, BEAM); t.set(x, DECK + 5, 2, BEAM); }
        for (int z = 0; z <= 1; z++) { t.set(-2, DECK + 5, z, BEAM); t.set(1, DECK + 5, z, BEAM); }
        t.set(-1, DECK + 5, 0, BEAM);
        t.set(-1, DECK + 4, 0, "chain[axis=y,waterlogged=false]");
        t.set(-1, DECK + 3, 0, Islands.HANG_LANTERN);
        t.set(-1, DECK + 6, 0, "dark_oak_slab[type=bottom,waterlogged=false]");
    }

    /** Variant 3: open stepped quarry on top (floors at 0, -2, -4), timber retaining walls, stair steps, a crane. */
    static void quarry(Tpl t, long seed) {
        int[] floorOf = new int[3];
        floorOf[0] = 0;
        floorOf[1] = -2;
        floorOf[2] = -4;
        for (int x = -8; x <= 8; x++)
            for (int z = -8; z <= 8; z++) {
                double r = Math.hypot(x, z);
                if (r >= 6.5) continue;
                int ring = r < 2.5 ? 2 : r < 4.5 ? 1 : 0;
                int f = floorOf[ring];
                for (int y = f + 1; y <= 12; y++) t.set(x, y, z, null);
                if (!t.has(x, f, z)) t.set(x, f, z, "stone");
                if (Noise.hash01(x, f, z, seed + 5) < 0.35) t.set(x, f, z, "gravel");
            }
        // timber facing on the terrace walls (the 2-high step faces)
        for (int x = -7; x <= 7; x++)
            for (int z = -7; z <= 7; z++) {
                double r = Math.hypot(x, z);
                if (r >= 6.5 && r < 7.6) {
                    for (int y = 1; y <= 2; y++) if (t.has(x, y, z)) t.set(x, y, z, (x + z & 1) == 0 ? PLANK : "stripped_spruce_log[axis=y]");
                } else if (r >= 4.5 && r < 5.5) {
                    for (int y = -1; y <= 0; y++) if (t.has(x, y, z)) t.set(x, y, z, (x + z & 1) == 0 ? PLANK : "stripped_spruce_log[axis=y]");
                } else if (r >= 2.5 && r < 3.5) {
                    for (int y = -3; y <= -2; y++) if (t.has(x, y, z)) t.set(x, y, z, (x + z & 1) == 0 ? PLANK : "stripped_spruce_log[axis=y]");
                }
            }
        // stair steps between terraces (front side), ascending towards -z
        t.set(0, -1, -4, "spruce_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]");
        t.set(0, -3, -2, "spruce_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]");
        t.set(0, 1, -6, "spruce_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]");
        // shaft from the quarry floor
        shaft(t, -4);
        // crane: tall post on the back rim with an arm over the pit
        for (int y = 1; y <= 8; y++) t.set(0, y, 7, "stripped_spruce_log[axis=y]");
        for (int z = 2; z <= 7; z++) t.set(0, 9, z, "stripped_spruce_log[axis=z]");
        t.set(0, 8, 2, "chain[axis=y,waterlogged=false]");
        t.set(0, 7, 2, "chain[axis=y,waterlogged=false]");
        t.set(0, 6, 2, Islands.HANG_LANTERN);
        // rim railing with gaps at the stairs
        for (int x = -7; x <= 7; x++)
            for (int z = -7; z <= 7; z++) {
                double r = Math.hypot(x, z);
                if (r < 6.5 || r >= 7.3 || Math.abs(x) <= 1 && z < 0) continue;
                int top = t.top(x, z);
                if (top >= 0 && top <= 2 && !t.has(x, top + 1, z) && Noise.hash01(x, 1, z, seed) < 0.7) t.set(x, top + 1, z, FENCE);
            }
    }
}
