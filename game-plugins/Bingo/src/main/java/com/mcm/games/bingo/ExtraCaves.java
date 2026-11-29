package com.mcm.games.bingo;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.generator.BlockPopulator;
import org.bukkit.generator.LimitedRegion;
import org.bukkit.generator.WorldInfo;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Cave systems for mcc_bingo (owner: "abundant and massive", "every cave entrance leads into a big cave system").
 * Vanilla cave density lives in the noise settings, which only a datapack can change, so this world populator digs
 * additional systems after vanilla decoration. Every system is:
 * <ul>
 *   <li>one large cavern room (a cluster of 5 to 8 overlapping ellipsoids, 10 to 17 blocks of radius, flat floor),</li>
 *   <li>2 to 4 long wide tunnels (3 to 5.5 blocks of radius, 110 to 180 blocks, some branching, many ending in a second room),</li>
 *   <li>on average {@code entrances} surface entrances: a ramp (about 8 blocks wide) that follows the terrain down from the
 *       surface and ends inside the cavern, so every entrance this populator makes leads into a big cavern,</li>
 *   <li>ore veins on the walls (iron most, then coal, copper, a little gold, redstone, lapis and, deep down, diamonds).</li>
 * </ul>
 *
 * <p>Deterministic from the world seed and chunk position: every chunk may start one system (chance
 * {@code perChunk}); every chunk replays the systems that start within {@link #REACH} chunks and carves only the blocks inside
 * itself, so results agree across chunk borders whatever order chunks generate in. All random draws of a system are made
 * whether or not the chunk is touched, and positions only depend on the seed (and, for entrance ramps, on the terrain
 * height under the ramp, read from the region). Only natural ground blocks are replaced, never logs, leaves, structure
 * blocks or geodes, and a block is left alone when water or lava is in or next to it. Runs on world-gen threads; holds no state.
 */
final class ExtraCaves extends BlockPopulator {
    /** Farthest a system reaches from its start chunk (ramp 130 + room 16, or tunnel 10 + 180 + end room 12), in blocks. */
    private static final int MAX_REACH = 215;
    static final int REACH = (MAX_REACH + 15) / 16;
    private static final int NO_GROUND = Integer.MIN_VALUE;

    private static final Set<Material> CARVABLE = EnumSet.of(
            Material.STONE, Material.DEEPSLATE, Material.GRANITE, Material.DIORITE, Material.ANDESITE, Material.TUFF,
            Material.DIRT, Material.COARSE_DIRT, Material.ROOTED_DIRT, Material.GRASS_BLOCK, Material.PODZOL,
            Material.MYCELIUM, Material.SNOW_BLOCK, Material.MUD, Material.CLAY, Material.DRIPSTONE_BLOCK,
            Material.MOSS_BLOCK, Material.SANDSTONE, Material.RED_SANDSTONE, Material.SAND, Material.RED_SAND,
            Material.GRAVEL, Material.TERRACOTTA,
            Material.WHITE_TERRACOTTA, Material.ORANGE_TERRACOTTA, Material.YELLOW_TERRACOTTA, Material.RED_TERRACOTTA,
            Material.BROWN_TERRACOTTA, Material.LIGHT_GRAY_TERRACOTTA, Material.PACKED_ICE);
    private static final Set<Material> LIQUID = EnumSet.of(Material.WATER, Material.LAVA, Material.SEAGRASS,
            Material.TALL_SEAGRASS, Material.KELP, Material.KELP_PLANT, Material.BUBBLE_COLUMN);
    private static final Set<Material> STONE_HOST = EnumSet.of(Material.STONE, Material.GRANITE, Material.DIORITE, Material.ANDESITE);
    private static final Set<Material> DEEP_HOST = EnumSet.of(Material.DEEPSLATE, Material.TUFF);

    private enum Ore {
        COAL(Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE, 3, 6),
        IRON(Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE, 3, 5),
        COPPER(Material.COPPER_ORE, Material.DEEPSLATE_COPPER_ORE, 3, 5),
        GOLD(Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE, 2, 3),
        REDSTONE(Material.REDSTONE_ORE, Material.DEEPSLATE_REDSTONE_ORE, 3, 5),
        LAPIS(Material.LAPIS_ORE, Material.DEEPSLATE_LAPIS_ORE, 2, 3),
        DIAMOND(Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE, 1, 2);
        final Material stone, deep;
        final int min, max;
        Ore(Material stone, Material deep, int min, int max) { this.stone = stone; this.deep = deep; this.min = min; this.max = max; }
    }

    /** Draw weights for the ore of a vein at height y (iron most, then coal and copper; the rare ores only low down). */
    private static Ore oreAt(double roll, int y) {
        double iron = 40, coal = y > 20 ? 30 : 18, copper = y > 0 ? 18 : 14;
        double gold = y < 30 ? 2.5 : 0, redstone = y < 16 ? 4.5 : 0, lapis = y < 30 ? 2.5 : 0, diamond = y < -8 ? 1.4 : 0;
        double total = iron + coal + copper + gold + redstone + lapis + diamond;
        double r = roll * total;
        if ((r -= iron) < 0) return Ore.IRON;
        if ((r -= coal) < 0) return Ore.COAL;
        if ((r -= copper) < 0) return Ore.COPPER;
        if ((r -= gold) < 0) return Ore.GOLD;
        if ((r -= redstone) < 0) return Ore.REDSTONE;
        if ((r -= lapis) < 0) return Ore.LAPIS;
        return Ore.DIAMOND;
    }

    private final double perChunk;
    private final double entrances;
    private final double oreScale;

    /**
     * @param perChunk  chance per chunk that a cave system starts there (0 = off)
     * @param entrances average surface entrances per system
     * @param oreScale  multiplier on the wall ore veins (1 = the tuned amount, 0 = none)
     */
    ExtraCaves(double perChunk, double entrances, double oreScale) {
        this.perChunk = Math.max(0, Math.min(0.2, perChunk));
        this.entrances = Math.max(0, Math.min(4, entrances));
        this.oreScale = Math.max(0, Math.min(5, oreScale));
    }

    /** Test-only timing: -Dmcmbingo.stats=true logs the populator's average time per chunk every 64 chunks. */
    static final class Stats {
        static final boolean ON = Boolean.getBoolean("mcmbingo.stats");
        static final java.util.concurrent.atomic.AtomicLong NS = new java.util.concurrent.atomic.AtomicLong(), N = new java.util.concurrent.atomic.AtomicLong();
        static void add(long ns) {
            if (!ON) return;
            long n = N.incrementAndGet(), t = NS.addAndGet(ns);
            if (n % 64 == 0) java.util.logging.Logger.getLogger("McmBingo").info(String.format("[cavestats] %d chunks, populator avg %.2f ms/chunk", n, t / 1e6 / n));
        }
    }

    @Override
    public void populate(WorldInfo info, Random unused, int chunkX, int chunkZ, LimitedRegion region) {
        if (perChunk <= 0) return;
        long t0 = System.nanoTime();
        try { populate0(info, chunkX, chunkZ, region); } finally { Stats.add(System.nanoTime() - t0); }
    }

    // ------------------------------------------------------------------ per chunk

    /** What one chunk is working on. */
    private static final class Ctx {
        final LimitedRegion region;
        final int minX, minZ, minY, maxY;
        final List<Vein> veins = new ArrayList<>();
        /** Blocks this chunk turned into cave air, packed as ((y - minY) << 8) | (z << 4) | x. */
        int[] carved = new int[4096];
        int nCarved;
        void addCarved(int x, int y, int z) {
            if (nCarved == carved.length) carved = java.util.Arrays.copyOf(carved, nCarved * 2);
            carved[nCarved++] = ((y - minY) << 8) | ((z - minZ) << 4) | (x - minX);
        }
        Ctx(LimitedRegion region, int minX, int minZ, int minY, int maxY) {
            this.region = region; this.minX = minX; this.minZ = minZ; this.minY = minY; this.maxY = maxY;
        }
        boolean touches(double x, double z, double r) {
            return x + r + 1 >= minX && x - r - 1 < minX + 16 && z + r + 1 >= minZ && z - r - 1 < minZ + 16;
        }

        /** Blocks with liquid in or next to them (this chunk plus a 1-block margin, up to y 100), built once per chunk on first use. */
        private boolean[] unsafe;
        private static final int TOP = 100;

        private void buildUnsafe() {
            int h = TOP - minY + 1;
            unsafe = new boolean[18 * 18 * h];
            for (int x = -1; x <= 16; x++)
                for (int z = -1; z <= 16; z++)
                    for (int y = minY; y <= TOP; y++) {
                        int wx = minX + x, wz = minZ + z;
                        if (!region.isInRegion(wx, y, wz)) continue;
                        if (!LIQUID.contains(region.getType(wx, y, wz))) continue;
                        mark(x, y, z, h);
                        mark(x + 1, y, z, h); mark(x - 1, y, z, h); mark(x, y + 1, z, h); mark(x, y - 1, z, h); mark(x, y, z + 1, h); mark(x, y, z - 1, h);
                    }
        }

        private void mark(int x, int y, int z, int h) {
            if (x < -1 || x > 16 || z < -1 || z > 16 || y < minY || y > TOP) return;
            unsafe[((x + 1) * 18 + (z + 1)) * h + (y - minY)] = true;
        }

        /** True if there is water or lava in or next to the block (x, y, z), which must lie in this chunk. */
        boolean nearLiquid(int x, int y, int z) {
            if (y > TOP) return false;
            if (unsafe == null) buildUnsafe();
            return unsafe[((x - minX + 1) * 18 + (z - minZ + 1)) * (TOP - minY + 1) + (y - minY)];
        }

        /** Highest natural ground block of the column, or {@link #NO_GROUND} (outside the region, water or lava on top). */
        int groundY(int x, int z) {
            if (!region.isInRegion(x, 64, z)) return NO_GROUND;
            for (int y = Math.min(maxY - 1, 210); y > 30; y--) {
                Material t = region.getType(x, y, z);
                if (t.isAir()) continue;
                if (t == Material.WATER || t == Material.LAVA) return NO_GROUND;
                if (!t.isSolid() || t == Material.SNOW || Tag.LEAVES.isTagged(t) || Tag.LOGS.isTagged(t)) continue;
                return y;
            }
            return NO_GROUND;
        }
    }

    private record Vein(int x, int y, int z, Ore ore, long seed, int size) {}

    private void populate0(WorldInfo info, int chunkX, int chunkZ, LimitedRegion region) {
        long seed = info.getSeed();
        Ctx c = new Ctx(region, chunkX << 4, chunkZ << 4, Math.max(info.getMinHeight() + 6, -52), Math.min(info.getMaxHeight(), 250));
        for (int ox = -REACH; ox <= REACH; ox++) {
            for (int oz = -REACH; oz <= REACH; oz++) {
                int sx = chunkX + ox, sz = chunkZ + oz;
                SplittableRandom r = new SplittableRandom(mix(seed, sx, sz));
                if (r.nextDouble() >= perChunk) continue;
                system(c, r, sx, sz);
            }
        }
        thinWalls(c, seed);
        for (Vein v : c.veins) placeVein(c, v);
    }

    private static long mix(long seed, int x, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL) ^ 0x5DEECE66DL;
        h ^= h >>> 31; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 29; h *= 0x94D049BB133111EBL; h ^= h >>> 32;
        return h;
    }

    // ------------------------------------------------------------------ one system

    private void system(Ctx c, SplittableRandom r, int sx, int sz) {
        double cx = (sx << 4) + r.nextInt(16), cz = (sz << 4) + r.nextInt(16);
        double cy = -12 + r.nextInt(28);
        SplittableRandom rc = new SplittableRandom(r.nextLong());   // main cavern
        SplittableRandom ro = new SplittableRandom(r.nextLong());   // ore rolls
        cavern(c, rc, ro, cx, cy, cz, 5 + rc.nextInt(4), 10, 17, 18);
        int nt = 2 + r.nextInt(3);
        for (int t = 0; t < nt; t++) tunnel(c, new SplittableRandom(r.nextLong()), ro, cx, cy, cz, true);
        double n = entrances;
        int ne = (int) n + (r.nextDouble() < n - (int) n ? 1 : 0);
        for (int e = 0; e < ne; e++) ramp(c, new SplittableRandom(r.nextLong()), ro, cx, cy, cz);
    }

    /** {@code blobs} overlapping ellipsoids around (cx, cy, cz), horizontal radius between rhMin and rhMax, spread {@code spread} blocks. */
    private void cavern(Ctx c, SplittableRandom r, SplittableRandom ro, double cx, double cy, double cz, int blobs, double rhMin, double rhMax, double spread) {
        for (int b = 0; b < blobs; b++) {
            double bx = cx, by = cy, bz = cz;
            if (b > 0) {
                double a = r.nextDouble() * Math.PI * 2, d = r.nextDouble() * spread;
                bx += StrictMath.cos(a) * d; bz += StrictMath.sin(a) * d; by += (r.nextDouble() - 0.5) * 7;
            }
            double rh = rhMin + r.nextDouble() * (rhMax - rhMin);
            double rv = rh * (0.5 + 0.2 * r.nextDouble());
            double phase = r.nextDouble() * 6.283;
            carve(c, bx, by, bz, rh, rv, rv * 0.7, phase);
            int veinRolls = 5 + (int) (rh / 3);
            for (int k = 0; k < veinRolls; k++) wallVein(c, ro, bx, by, bz, rh, rv, 0.3);
        }
    }

    /** A long wide tunnel leaving the cavern; may branch once and may end in a smaller room. */
    private void tunnel(Ctx c, SplittableRandom r, SplittableRandom ro, double cx, double cy, double cz, boolean mayBranch) {
        double yaw = r.nextDouble() * Math.PI * 2, pitch = (r.nextDouble() - 0.5) * 0.3;
        int len = 110 + r.nextInt(70);
        double baseR = 3.3 + r.nextDouble() * 2.0;
        double phase = r.nextDouble() * 6.283;
        int branchAt = mayBranch && r.nextDouble() < 0.5 ? len / 6 + r.nextInt(len / 6) : -1;
        long branchSeed = r.nextLong();
        boolean endRoom = r.nextDouble() < 0.65;
        long endSeed = r.nextLong();
        double x = cx + StrictMath.cos(yaw) * 10, z = cz + StrictMath.sin(yaw) * 10, y = cy;
        int steps = len / 2;
        for (int i = 0; i < steps; i++) {
            double rad = baseR * (0.75 + 0.3 * StrictMath.sin(Math.PI * (i + 1) / (steps + 1))) * (1 + 0.15 * StrictMath.sin(i * 0.35 + phase));
            x += StrictMath.cos(yaw) * StrictMath.cos(pitch) * 2;
            z += StrictMath.sin(yaw) * StrictMath.cos(pitch) * 2;
            y += StrictMath.sin(pitch) * 2;
            yaw += (r.nextDouble() - 0.5) * 0.32;
            pitch = pitch * 0.85 + (r.nextDouble() - 0.5) * 0.16;
            if (y < c.minY + 10) pitch = Math.abs(pitch) + 0.04;
            if (y > 30) pitch = -Math.abs(pitch) - 0.04;
            carve(c, x, y, z, rad, rad * 0.8, rad * 0.65, 0);
            wallVein(c, ro, x, y, z, rad, rad * 0.8, 0.10);
            if (i == branchAt) {
                SplittableRandom br = new SplittableRandom(branchSeed);
                sideTunnel(c, br, ro, x, y, z, yaw + (br.nextBoolean() ? 1.2 : -1.2));
            }
        }
        if (endRoom) {
            SplittableRandom er = new SplittableRandom(endSeed);
            cavern(c, er, ro, x, y, z, 2 + er.nextInt(2), 6, 10, 7);
        }
    }

    /** A side tunnel (shorter, no further branches, no end room). */
    private void sideTunnel(Ctx c, SplittableRandom r, SplittableRandom ro, double x, double y, double z, double yaw) {
        double pitch = (r.nextDouble() - 0.5) * 0.3, baseR = 2.6 + r.nextDouble() * 1.2;
        int steps = (50 + r.nextInt(40)) / 2;
        for (int i = 0; i < steps; i++) {
            double rad = baseR * (0.7 + 0.3 * StrictMath.sin(Math.PI * (i + 1) / (steps + 1)));
            x += StrictMath.cos(yaw) * StrictMath.cos(pitch) * 2;
            z += StrictMath.sin(yaw) * StrictMath.cos(pitch) * 2;
            y += StrictMath.sin(pitch) * 2;
            yaw += (r.nextDouble() - 0.5) * 0.32;
            pitch = pitch * 0.85 + (r.nextDouble() - 0.5) * 0.16;
            if (y < c.minY + 10) pitch = Math.abs(pitch) + 0.04;
            if (y > 30) pitch = -Math.abs(pitch) - 0.04;
            carve(c, x, y, z, rad, rad * 0.8, rad * 0.65, 0);
            wallVein(c, ro, x, y, z, rad, rad * 0.8, 0.10);
        }
    }

    /**
     * A surface entrance: a wide ramp that starts on the terrain 90 to 130 blocks from the cavern, follows the ground at first
     * and then descends with a gentle slope, ending in the cavern. Its height is relative to the ground under it
     * (read from the region where the chunk is touched), so it opens at the surface wherever the terrain is.
     */
    private void ramp(Ctx c, SplittableRandom r, SplittableRandom ro, double cx, double cy, double cz) {
        double yaw = r.nextDouble() * Math.PI * 2;
        double dist = 90 + r.nextDouble() * 40;
        double rad = 3.6 + r.nextDouble() * 1.0;
        double phase = r.nextDouble() * 6.283, sway = 3 + r.nextDouble() * 4;
        double sx = cx + StrictMath.cos(yaw) * dist, sz = cz + StrictMath.sin(yaw) * dist;
        double px = -StrictMath.sin(yaw), pz = StrictMath.cos(yaw);   // sideways
        double endY = cy + 2;
        int steps = (int) (dist / 2);
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            double w = sway * StrictMath.sin(t * Math.PI * 2 + phase) * (1 - t);
            double x = sx + (cx - sx) * t + px * w, z = sz + (cz - sz) * t + pz * w;
            double veinRoll = ro.nextDouble();                         // same draws whether or not this chunk is touched
            double veinDir = ro.nextDouble();
            long veinSeed = ro.nextLong();
            if (!c.touches(x, z, rad + 2)) continue;
            int g = c.groundY((int) Math.floor(x), (int) Math.floor(z));
            if (g == NO_GROUND) continue;
            double s = Math.max(0, Math.min(1, (t - 0.08) / 0.85));
            double y = (g + 1) + (endY - (g + 1)) * s;
            carve(c, x, y, z, rad, rad * 0.8, rad * 0.65, 0);
            if (veinRoll < 0.06 * oreScale && s > 0.15) wallVeinAt(c, veinSeed, veinDir, x, y, z, rad, rad * 0.8);
        }
    }

    // ------------------------------------------------------------------ ore on the walls

    /** One vein attempt on the wall of an ellipsoid (probability {@code p} x the ore scale). All draws are made regardless of the chunk. */
    private void wallVein(Ctx c, SplittableRandom ro, double cx, double cy, double cz, double rh, double rv, double p) {
        double roll = ro.nextDouble(), dir = ro.nextDouble();
        long seed = ro.nextLong();
        if (roll >= p * oreScale) return;
        if (!c.touches(cx, cz, rh + 3)) return;
        wallVeinAt(c, seed, dir, cx, cy, cz, rh, rv);
    }

    private void wallVeinAt(Ctx c, long seed, double dir, double cx, double cy, double cz, double rh, double rv) {
        SplittableRandom vr = new SplittableRandom(seed);
        double a = vr.nextDouble() * Math.PI * 2;
        double uy = (vr.nextDouble() * 2 - 1) * 0.85;                     // not straight up or down: those are the roof and floor
        double hk = StrictMath.sqrt(1 - uy * uy);
        double ux = StrictMath.cos(a) * hk, uz = StrictMath.sin(a) * hk;
        double ru = 1 / StrictMath.sqrt((ux * ux + uz * uz) / (rh * rh) + uy * uy / (rv * rv));
        int x = (int) Math.floor(cx + ux * (ru + 0.55)), y = (int) Math.floor(cy + uy * (ru + 0.55)), z = (int) Math.floor(cz + uz * (ru + 0.55));
        Ore ore = oreAt(dir, y);
        int size = ore.min + vr.nextInt(ore.max - ore.min + 1);
        if (x >= c.minX - 6 && x < c.minX + 22 && z >= c.minZ - 6 && z < c.minZ + 22) c.veins.add(new Vein(x, y, z, ore, vr.nextLong(), size));
    }

    /**
     * Vanilla ore that the new caves cut open would be about 4x what vanilla caves show (they have twice the wall of vanilla's);
     * the owner wants 1.5 to 2x. So a share of the ore blocks that touch cave air this chunk dug is turned back into stone:
     * the share is 1 - keep x oreScale for each ore type (iron kept most, diamonds least), decided by a hash of the block.
     */
    private void thinWalls(Ctx c, long seed) {
        if (c.nCarved == 0 || oreScale >= 2) return;
        for (int i = 0; i < c.nCarved; i++) {
            int p = c.carved[i];
            int x = c.minX + (p & 15), z = c.minZ + ((p >> 4) & 15), y = c.minY + (p >> 8);
            for (int d = 0; d < 6; d++) {
                int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0), ny = y + (d == 2 ? 1 : d == 3 ? -1 : 0), nz = z + (d == 4 ? 1 : d == 5 ? -1 : 0);
                if (nx < c.minX || nx >= c.minX + 16 || nz < c.minZ || nz >= c.minZ + 16 || ny < c.minY || ny >= c.maxY) continue;
                Material t = c.region.getType(nx, ny, nz);
                double keep = keepShare(t);
                if (keep < 0) continue;
                double thin = Math.max(0, 1 - keep * oreScale);
                if (thin <= 0 || hash01(seed, nx, ny, nz) >= thin) continue;
                c.region.setType(nx, ny, nz, t.name().startsWith("DEEPSLATE_") ? Material.DEEPSLATE : Material.STONE);
            }
        }
    }

    /** Share of exposed vanilla ore of this type that is kept at ore scale 1 (-1 = not an ore we thin). */
    private static double keepShare(Material t) {
        return switch (t) {
            case IRON_ORE, DEEPSLATE_IRON_ORE -> 0.50;
            case COAL_ORE, DEEPSLATE_COAL_ORE -> 0.58;
            case COPPER_ORE, DEEPSLATE_COPPER_ORE -> 0.48;
            case GOLD_ORE, DEEPSLATE_GOLD_ORE -> 0.40;
            case REDSTONE_ORE, DEEPSLATE_REDSTONE_ORE -> 0.50;
            case LAPIS_ORE, DEEPSLATE_LAPIS_ORE -> 0.36;
            case DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE -> 0.22;
            default -> -1;
        };
    }

    private static double hash01(long seed, int x, int y, int z) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L);
        h ^= h >>> 32; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53;
    }

    private void placeVein(Ctx c, Vein v) {
        SplittableRandom vr = new SplittableRandom(v.seed);
        int x = v.x, y = v.y, z = v.z;
        for (int k = 0; k < v.size; k++) {
            if (x >= c.minX && x < c.minX + 16 && z >= c.minZ && z < c.minZ + 16 && y >= c.minY && y < c.maxY) {
                Material t = c.region.getType(x, y, z);
                if (STONE_HOST.contains(t)) c.region.setType(x, y, z, v.ore.stone);
                else if (DEEP_HOST.contains(t)) c.region.setType(x, y, z, v.ore.deep);
            }
            x += vr.nextInt(3) - 1; y += vr.nextInt(3) - 1; z += vr.nextInt(3) - 1;
        }
    }

    // ------------------------------------------------------------------ carving

    /**
     * Carves an ellipsoid (horizontal radius rh, vertical radius rvUp above and rvDown below the centre, so floors are flatter than
     * roofs; {@code wobble} 0 for tunnels or a phase for the lumpy outline of a room) inside this chunk. Blocks with water or
     * lava in or next to them stay. Only natural ground blocks are replaced.
     */
    private void carve(Ctx c, double cx, double cy, double cz, double rh, double rvUp, double rvDown, double wobble) {
        double rhMax = rh * 1.15;
        if (!c.touches(cx, cz, rhMax)) return;
        int x0 = Math.max(c.minX, (int) Math.floor(cx - rhMax)), x1 = Math.min(c.minX + 15, (int) Math.ceil(cx + rhMax));
        int z0 = Math.max(c.minZ, (int) Math.floor(cz - rhMax)), z1 = Math.min(c.minZ + 15, (int) Math.ceil(cz + rhMax));
        int y0 = Math.max(c.minY, (int) Math.floor(cy - rvDown)), y1 = Math.min(c.maxY, (int) Math.ceil(cy + rvUp));
        if (x0 > x1 || z0 > z1 || y0 > y1) return;
        LimitedRegion region = c.region;
        for (int x = x0; x <= x1; x++) {
            double dx = x + 0.5 - cx;
            for (int z = z0; z <= z1; z++) {
                double dz = z + 0.5 - cz;
                double rr = rh;
                if (wobble != 0) rr = rh * (1 + 0.12 * StrictMath.sin(3 * Math.atan2(dz, dx) + wobble));
                double h = (dx * dx + dz * dz) / (rr * rr);
                if (h >= 1) continue;
                for (int y = y0; y <= y1; y++) {
                    double dy = y + 0.5 - cy;
                    double ry = dy >= 0 ? rvUp : rvDown;
                    if (h + (dy * dy) / (ry * ry) >= 1) continue;
                    if (!region.isInRegion(x, y, z)) continue;
                    if (CARVABLE.contains(region.getType(x, y, z)) && !c.nearLiquid(x, y, z)) {
                        region.setType(x, y, z, y > 50 ? Material.AIR : Material.CAVE_AIR);
                        c.addCarved(x, y, z);
                    }
                }
            }
        }
    }
}
