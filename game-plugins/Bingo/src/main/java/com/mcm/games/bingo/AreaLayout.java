package com.mcm.games.bingo;

import org.bukkit.block.Biome;

import java.util.*;

import static org.bukkit.block.Biome.*;

/**
 * The biome plan of one game area: 13 chosen surface biomes as warped Voronoi cells around the area centre (4 inner
 * cells meeting at the start point, 9 outer cells reaching the border), lush/dripstone caves under two cells, and the
 * structure sites the plugin places itself. Water keeps the vanilla terrain: where vanilla would put ocean, river or
 * beach, {@link #mapWater} returns the water biome matching the cell's climate.
 *
 * <p>Pure Java (no server calls) except through {@link Sampler}, so the offline check can run it.
 */
public final class AreaLayout {

    /** The vanilla biome at a block position (only used to see where vanilla terrain has water). */
    public interface Sampler { Biome biome(int x, int y, int z); }

    public record Cell(double x, double z, Biome surface, Biome under, boolean inner) {}

    /** A structure to place: kind is the env tag (village, desert_pyramid, ...), id the vanilla structure id. */
    public record Site(String kind, String id, int x, int z, int chunkRadius) {}

    public final int index;
    public final int cx, cz;
    public final int half;
    public final List<Cell> cells;
    public final List<Site> sites;
    /** Surface biomes (and cave biomes) that really occur inside the border, with enough area to find them. */
    public final Set<Biome> biomes;
    /** The part of {@link #biomes} with real area within {@link #NEAR_RADIUS} blocks of the start (walkable in about half a minute). */
    public final Set<Biome> nearBiomes;
    /**
     * Census sample points (x, z; one per 24x24 blocks) of every area biome, water biomes included: where the game can put a
     * mob a challenge needs (horses in plains, dolphins in a warm ocean, ...). Empty for a layout built without a census.
     */
    public final Map<Biome, List<int[]>> biomeSamples;
    private final long warpSeed;

    /** Radius around the start that counts as "near" for easy items. */
    static final int NEAR_RADIUS = 220;
    /** Census samples (24x24 blocks each) a biome needs inside that radius to count as near. */
    static final int NEAR_MIN_SAMPLES = 5;

    private AreaLayout(int index, int cx, int cz, int half, List<Cell> cells, List<Site> sites, Set<Biome> biomes, Set<Biome> nearBiomes,
                       Map<Biome, List<int[]>> biomeSamples, long warpSeed) {
        this.nearBiomes = nearBiomes;
        this.biomeSamples = biomeSamples;
        this.index = index;
        this.cx = cx;
        this.cz = cz;
        this.half = half;
        this.cells = cells;
        this.sites = sites;
        this.biomes = biomes;
        this.warpSeed = warpSeed;
    }

    // ================================================================ lookup (thread-safe, world-gen threads)

    public Cell cellAt(int x, int z) {
        double wx = x + 34 * noise(x, z, warpSeed, 150) + 12 * noise(x, z, warpSeed ^ 0x5bd1e995L, 50);
        double wz = z + 34 * noise(x, z, warpSeed ^ 0x9E3779B9L, 150) + 12 * noise(x, z, warpSeed ^ 0x2545F491L, 50);
        Cell best = cells.get(0);
        double bd = Double.MAX_VALUE;
        for (Cell c : cells) {
            double dx = wx - c.x, dz = wz - c.z;
            double d = dx * dx + dz * dz;
            if (d < bd) { bd = d; best = c; }
        }
        return best;
    }

    /** Value noise in [-1, 1] with lattice size {@code size}. */
    private static double noise(int x, int z, long seed, int size) {
        double fx = Math.floorDiv(x, size), fz = Math.floorDiv(z, size);
        double tx = (x - fx * size) / (double) size, tz = (z - fz * size) / (double) size;
        long ix = (long) fx, iz = (long) fz;
        double a = hash(ix, iz, seed), b = hash(ix + 1, iz, seed), c = hash(ix, iz + 1, seed), d = hash(ix + 1, iz + 1, seed);
        double sx = tx * tx * (3 - 2 * tx), sz = tz * tz * (3 - 2 * tz);
        return (a + (b - a) * sx) + ((c + (d - c) * sx) - (a + (b - a) * sx)) * sz;
    }

    private static double hash(long x, long z, long seed) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h ^= (h >>> 31); h *= 0xBF58476D1CE4E5B9L; h ^= (h >>> 29); h *= 0x94D049BB133111EBL; h ^= (h >>> 32);
        return ((h >>> 11) * 0x1.0p-53) * 2 - 1;
    }

    // ================================================================ water and climate

    public static boolean isWater(Biome b) {
        if (b == null) return false;
        return switch (b) {
            case OCEAN, DEEP_OCEAN, COLD_OCEAN, DEEP_COLD_OCEAN, LUKEWARM_OCEAN, DEEP_LUKEWARM_OCEAN, WARM_OCEAN,
                 FROZEN_OCEAN, DEEP_FROZEN_OCEAN, RIVER, FROZEN_RIVER, BEACH, SNOWY_BEACH, STONY_SHORE -> true;
            default -> false;
        };
    }

    private static boolean isDeep(Biome b) {
        return b == DEEP_OCEAN || b == DEEP_COLD_OCEAN || b == DEEP_LUKEWARM_OCEAN || b == DEEP_FROZEN_OCEAN;
    }

    /** 0 frozen, 1 cold, 2 temperate, 3 warm, 4 hot. */
    static int climate(Biome b) {
        return switch (b) {
            case SNOWY_PLAINS, ICE_SPIKES, SNOWY_TAIGA, GROVE, SNOWY_SLOPES -> 0;
            case TAIGA, OLD_GROWTH_PINE_TAIGA, OLD_GROWTH_SPRUCE_TAIGA, WINDSWEPT_HILLS, WINDSWEPT_FOREST,
                 WINDSWEPT_GRAVELLY_HILLS -> 1;
            case JUNGLE, SPARSE_JUNGLE, BAMBOO_JUNGLE, SAVANNA, SAVANNA_PLATEAU, MANGROVE_SWAMP, SWAMP -> 3;
            case DESERT, BADLANDS, ERODED_BADLANDS, WOODED_BADLANDS -> 4;
            default -> 2;
        };
    }

    /** The water biome to use where vanilla has {@code v} (ocean/river/beach) inside a cell of {@code cell}. */
    public static Biome mapWater(Biome v, Biome cell) {
        int c = climate(cell);
        if (v == STONY_SHORE) return STONY_SHORE;
        if (v == RIVER || v == FROZEN_RIVER) return c == 0 ? FROZEN_RIVER : RIVER;
        if (v == BEACH || v == SNOWY_BEACH) return c == 0 ? SNOWY_BEACH : BEACH;
        boolean deep = isDeep(v);
        return switch (c) {
            case 0 -> deep ? DEEP_FROZEN_OCEAN : FROZEN_OCEAN;
            case 1 -> deep ? DEEP_COLD_OCEAN : COLD_OCEAN;
            case 3 -> deep ? DEEP_LUKEWARM_OCEAN : LUKEWARM_OCEAN;
            case 4 -> deep ? DEEP_LUKEWARM_OCEAN : WARM_OCEAN;
            default -> deep ? DEEP_OCEAN : OCEAN;
        };
    }

    /** What the world-gen provider returns at the surface of (x, z) given vanilla's biome {@code v} there. */
    public Biome surfaceBiome(int x, int z, Biome v) {
        Cell c = cellAt(x, z);
        return isWater(v) ? mapWater(v, c.surface) : c.surface;
    }

    // ================================================================ planning

    /** Biome families; one biome of each is used, then 2 extras from the leftovers. */
    static final Biome[][] FAMILIES = {
            {PLAINS, PLAINS, SUNFLOWER_PLAINS, MEADOW},
            {FOREST, FLOWER_FOREST, BIRCH_FOREST},
            {DARK_FOREST},
            {TAIGA, OLD_GROWTH_SPRUCE_TAIGA, SNOWY_TAIGA},
            {DESERT},
            {BADLANDS, WOODED_BADLANDS, ERODED_BADLANDS},
            {SNOWY_PLAINS, ICE_SPIKES, GROVE},
            {JUNGLE, BAMBOO_JUNGLE, JUNGLE, SPARSE_JUNGLE},
            {SWAMP, MANGROVE_SWAMP},
            {CHERRY_GROVE, CHERRY_GROVE, CHERRY_GROVE, MUSHROOM_FIELDS},
            {SAVANNA, SAVANNA, SAVANNA_PLATEAU},
    };
    static final Biome[] EXTRAS = {FLOWER_FOREST, BIRCH_FOREST, MEADOW, SUNFLOWER_PLAINS, WINDSWEPT_HILLS, OLD_GROWTH_SPRUCE_TAIGA,
            MANGROVE_SWAMP, SWAMP, BAMBOO_JUNGLE, FOREST, MUSHROOM_FIELDS, CHERRY_GROVE, GROVE};

    static final Set<Biome> TREE_BIOMES = EnumSet.of(FOREST, FLOWER_FOREST, BIRCH_FOREST, DARK_FOREST, TAIGA,
            OLD_GROWTH_SPRUCE_TAIGA, SNOWY_TAIGA, CHERRY_GROVE, SAVANNA, SAVANNA_PLATEAU, JUNGLE, BAMBOO_JUNGLE);

    static String villageFor(Biome b) {
        return switch (b) {
            case PLAINS, SUNFLOWER_PLAINS, MEADOW -> "minecraft:village_plains";
            case DESERT -> "minecraft:village_desert";
            case SAVANNA, SAVANNA_PLATEAU -> "minecraft:village_savanna";
            case TAIGA, OLD_GROWTH_SPRUCE_TAIGA -> "minecraft:village_taiga";
            case SNOWY_PLAINS, SNOWY_TAIGA -> "minecraft:village_snowy";
            default -> null;
        };
    }

    static String portalFor(Biome b) {
        return switch (b) {
            case DESERT, BADLANDS, ERODED_BADLANDS, WOODED_BADLANDS -> "minecraft:ruined_portal_desert";
            case JUNGLE, SPARSE_JUNGLE, BAMBOO_JUNGLE -> "minecraft:ruined_portal_jungle";
            case SWAMP, MANGROVE_SWAMP -> "minecraft:ruined_portal_swamp";
            case WINDSWEPT_HILLS, GROVE -> "minecraft:ruined_portal_mountain";
            default -> "minecraft:ruined_portal";
        };
    }

    /** Sample spacing used for the biome census and site search. */
    static final int STEP = 24;
    /** Minimum census samples (each ~24x24 blocks) for a biome to count as present. */
    static final int MIN_SAMPLES = 8;

    /**
     * Plans area {@code index}: picks a centre near (nominalX, nominalZ) with land at the start, the 13 cells, the
     * census of what really generates (vanilla terrain decides land vs water) and the structure sites.
     * Pure computation from noise; no chunk is touched. Safe off the main thread.
     */
    public static AreaLayout plan(int index, int nominalX, int nominalZ, int half, long seed, Sampler vanilla, boolean placeStructures) {
        return plan(index, nominalX, nominalZ, half, seed, vanilla, placeStructures, 1.0);
    }

    /** Share of the border square (0-1) that is ocean (rivers, beaches and shores do not count), from the last plan. */
    public double oceanShare = -1;

    /** Ocean share of the border square around (cx, cz): sampled every {@link #STEP} blocks, rivers/beaches/shores not counted. */
    static double oceanShare(Sampler v, int cx, int cz, int half) {
        int lim = half - 8, all = 0, sea = 0;
        for (int x = cx - lim; x <= cx + lim; x += STEP)
            for (int z = cz - lim; z <= cz + lim; z += STEP) {
                Biome b = v.biome(x, 64, z);
                all++;
                if (b != null && isWater(b) && b != RIVER && b != FROZEN_RIVER && b != BEACH && b != SNOWY_BEACH && b != STONY_SHORE) sea++;
            }
        return all == 0 ? 0 : (double) sea / all;
    }

    /**
     * owner 2026-12-04: a big ocean ruins Bingo; at most {@code maxOcean} (0-1) of the area may be ocean. Candidate spots
     * spiral out from the nominal centre (1000 blocks apart; areas are 4096 apart on x, so they never overlap) until one
     * fits; if none of them does, the driest one is used.
     */
    public static AreaLayout plan(int index, int nominalX, int nominalZ, int half, long seed, Sampler vanilla, boolean placeStructures, double maxOcean) {
        int[] center = findCenter(vanilla, nominalX, nominalZ);
        double share = oceanShare(vanilla, center[0], center[1], half);
        if (maxOcean < 1.0 && share > maxOcean) {
            int[] best = center; double bestShare = share;
            search:
            for (int ring = 1; ring <= 15; ring++)
                for (int dx = -ring; dx <= ring; dx++)
                    for (int dz = -ring; dz <= ring; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != ring || Math.abs(dx) > 1) continue;   // x stays within +-1000 of the slot
                        int[] c = findCenter(vanilla, nominalX + dx * 1000, nominalZ + dz * 1000);
                        double sh = oceanShare(vanilla, c[0], c[1], half);
                        if (sh < bestShare) { best = c; bestShare = sh; }
                        if (sh <= maxOcean) break search;
                    }
            center = best; share = bestShare;
        }
        AreaLayout out = planAt(index, center, half, seed, vanilla, placeStructures);
        out.oceanShare = share;
        return out;
    }

    private static AreaLayout planAt(int index, int[] center, int half, long seed, Sampler vanilla, boolean placeStructures) {
        Random rnd = new Random(seed * 31 + index * 0x9E3779B97F4A7C15L);
        int cx = center[0], cz = center[1];

        // --- biomes: one per family, then 2 extras not already used
        List<Biome> chosen = new ArrayList<>();
        for (Biome[] fam : FAMILIES) chosen.add(fam[rnd.nextInt(fam.length)]);
        List<Biome> extras = new ArrayList<>(Arrays.asList(EXTRAS));
        Collections.shuffle(extras, rnd);
        for (Biome b : extras) {
            if (chosen.size() >= 13) break;
            if (!chosen.contains(b)) chosen.add(b);
        }
        Collections.shuffle(chosen, rnd);
        // Inner 4 must contain a tree biome and no mushroom fields (no wood there).
        moveInner(chosen, rnd);

        // Cell rings were tuned for a 1200 border (half 600); scale them so every border keeps all 13 biomes.
        double ringScale = half / 600.0;
        List<Cell> cells = new ArrayList<>();
        double rot = rnd.nextDouble() * Math.PI / 2;
        int lushInner = rnd.nextInt(4);
        for (int i = 0; i < 4; i++) {
            double a = rot + Math.PI / 4 + i * Math.PI / 2;
            double r = (95 + rnd.nextInt(30)) * ringScale;
            Biome s = chosen.get(i);
            cells.add(new Cell(cx + Math.cos(a) * r, cz + Math.sin(a) * r, s, i == lushInner ? LUSH_CAVES : null, true));
        }
        int outer = chosen.size() - 4;
        int dripOuter = rnd.nextInt(outer);
        int lushOuter = (dripOuter + 1 + rnd.nextInt(outer - 1)) % outer;
        double rot2 = rnd.nextDouble() * Math.PI * 2;
        for (int i = 0; i < outer; i++) {
            double a = rot2 + i * 2 * Math.PI / outer + (rnd.nextDouble() - 0.5) * 0.3;
            double r = (330 + rnd.nextInt(90)) * ringScale;
            Biome under = i == dripOuter ? DRIPSTONE_CAVES : (i == lushOuter && rnd.nextBoolean() ? LUSH_CAVES : null);
            cells.add(new Cell(cx + Math.cos(a) * r, cz + Math.sin(a) * r, chosen.get(4 + i), under, false));
        }

        AreaLayout pre = new AreaLayout(index, cx, cz, half, List.copyOf(cells), List.of(), Set.of(), Set.of(), Map.of(), rnd.nextLong());

        // --- census: what really generates inside the border (vanilla decides land/water)
        Map<Biome, Integer> counts = new EnumMap<>(Biome.class);
        Map<Biome, Integer> nearCounts = new EnumMap<>(Biome.class);
        Map<Biome, List<int[]>> samples = new EnumMap<>(Biome.class);
        Map<Cell, Integer> landPerCell = new HashMap<>();
        Map<Cell, List<int[]>> landSamples = new HashMap<>();
        List<int[]> beaches = new ArrayList<>(), oceans = new ArrayList<>();
        int lim = half - 8;
        for (int x = cx - lim; x <= cx + lim; x += STEP) {
            for (int z = cz - lim; z <= cz + lim; z += STEP) {
                Biome v = vanilla.biome(x, 64, z);
                Cell c = pre.cellAt(x, z);
                Biome b = isWater(v) ? mapWater(v, c.surface) : c.surface;
                counts.merge(b, 1, Integer::sum);
                samples.computeIfAbsent(b, k -> new ArrayList<>()).add(new int[]{x, z});
                if (Math.hypot(x - cx, z - cz) <= NEAR_RADIUS) nearCounts.merge(b, 1, Integer::sum);
                if (!isWater(v)) {
                    landPerCell.merge(c, 1, Integer::sum);
                    landSamples.computeIfAbsent(c, k -> new ArrayList<>()).add(new int[]{x, z});
                } else if (v == BEACH || v == SNOWY_BEACH) {
                    beaches.add(new int[]{x, z});
                } else if (v != RIVER && v != FROZEN_RIVER && v != STONY_SHORE) {
                    oceans.add(new int[]{x, z, isDeep(v) ? 1 : 0, (v == WARM_OCEAN || v == LUKEWARM_OCEAN || v == DEEP_LUKEWARM_OCEAN) ? 1 : 0});
                }
            }
        }
        Set<Biome> present = EnumSet.noneOf(Biome.class);
        for (Map.Entry<Biome, Integer> e : counts.entrySet()) if (e.getValue() >= MIN_SAMPLES) present.add(e.getKey());
        for (Cell c : cells) if (c.under != null && landPerCell.getOrDefault(c, 0) >= 20) present.add(c.under);
        Set<Biome> near = EnumSet.noneOf(Biome.class);
        for (Map.Entry<Biome, Integer> e : nearCounts.entrySet()) if (e.getValue() >= NEAR_MIN_SAMPLES && present.contains(e.getKey())) near.add(e.getKey());
        for (Cell c : cells) if (c.inner && c.under != null && present.contains(c.under)) near.add(c.under);

        // --- structure sites: every overworld structure type once (villages up to twice), see placeAll
        List<Site> sites = new ArrayList<>();
        if (placeStructures) placeAll(sites, pre, cells, landPerCell, landSamples, beaches, oceans, cx, cz, half, rnd, vanilla);
        Map<Biome, List<int[]>> presentSamples = new EnumMap<>(Biome.class);
        for (Biome b : present) if (samples.containsKey(b)) presentSamples.put(b, List.copyOf(samples.get(b)));
        return new AreaLayout(index, cx, cz, half, pre.cells, List.copyOf(sites), Collections.unmodifiableSet(present), Collections.unmodifiableSet(near),
                Collections.unmodifiableMap(presentSamples), pre.warpSeed);
    }

    // ================================================================ structure sites

    /**
     * Chunks (each way) that must be loaded around a site for the vanilla /place command, which needs every chunk of the
     * structure's bounding box. Values are the largest extent measured on a scratch server (6 placements each) rounded up; the game grows a
     * site's radius by 2 and retries if vanilla still reports an unloaded chunk (a mansion occasionally reaches 8).
     */
    static final Map<String, Integer> RADIUS = Map.ofEntries(
            Map.entry("village", 6), Map.entry("pillager_outpost", 3), Map.entry("desert_pyramid", 2), Map.entry("jungle_pyramid", 2),
            Map.entry("swamp_hut", 2), Map.entry("igloo", 2), Map.entry("ocean_monument", 4), Map.entry("shipwreck", 2),
            Map.entry("ocean_ruin", 3), Map.entry("ruined_portal", 2), Map.entry("buried_treasure", 1), Map.entry("mineshaft", 6),
            Map.entry("mineshaft_mesa", 6), Map.entry("stronghold", 8), Map.entry("trial_chambers", 6), Map.entry("woodland_mansion", 5),
            Map.entry("ancient_city", 8), Map.entry("trail_ruins", 3));
    /** Structure kinds that live underground (their separation only counts against each other). */
    static final Set<String> UNDERGROUND = Set.of("stronghold", "trial_chambers", "ancient_city", "mineshaft", "mineshaft_mesa");

    private static boolean snowy(Biome b) { return b == SNOWY_PLAINS || b == SNOWY_TAIGA || b == ICE_SPIKES || b == GROVE || b == SNOWY_SLOPES; }
    private static boolean jungle(Biome b) { return b == JUNGLE || b == BAMBOO_JUNGLE || b == SPARSE_JUNGLE; }
    private static boolean badlands(Biome b) { return b == BADLANDS || b == ERODED_BADLANDS || b == WOODED_BADLANDS; }

    private static void placeAll(List<Site> sites, AreaLayout pre, List<Cell> cells, Map<Cell, Integer> landPerCell, Map<Cell, List<int[]>> landSamples,
                                 List<int[]> beaches, List<int[]> oceans, int cx, int cz, int half, Random rnd, Sampler vanilla) {
        List<int[]> used = new ArrayList<>();       // surface structures (and the start)
        List<int[]> usedDeep = new ArrayList<>();   // underground structures
        used.add(new int[]{cx, cz});
        List<int[]> allLand = new ArrayList<>();
        for (Cell c : cells) { List<int[]> l = landSamples.get(c); if (l != null) allLand.addAll(l); }
        allLand.sort(Comparator.comparingLong(p -> (long) p[0] * 73856093L ^ (long) p[1] * 19349663L)); // stable, seed-free order
        Collections.shuffle(allLand, rnd);
        Collections.shuffle(beaches, rnd);
        Collections.shuffle(oceans, rnd);
        List<int[]> deepOceans = new ArrayList<>();
        for (int[] o : oceans) if (o[2] == 1) deepOceans.add(o);

        // villages: up to two, of different variants, outer cells preferred; the first within reach of the start
        List<Cell> vCells = new ArrayList<>();
        for (Cell c : cells) if (villageFor(c.surface) != null && landPerCell.getOrDefault(c, 0) >= 30) vCells.add(c);
        vCells.sort(Comparator.comparing((Cell c) -> c.inner));
        Set<String> variants = new HashSet<>();
        for (Cell c : vCells) {
            if (variants.size() >= 2) break;
            String id = villageFor(c.surface);
            if (variants.contains(id)) continue;
            int[] p = bestSample(landSamples.get(c), c, cx, cz, variants.isEmpty() ? 170 : 150, 470, half - 16 * 6 - 8, used, 220);
            if (p != null) { sites.add(new Site("village", id, p[0], p[1], 6)); used.add(p); variants.add(id); }
        }
        // surface structures: preferred biome cells first, any land as the fallback
        place(sites, "pillager_outpost", "minecraft:pillager_outpost",
                land(cells, landSamples, b -> b == DESERT || b == PLAINS || b == SAVANNA || b == TAIGA || b == SNOWY_PLAINS || b == SUNFLOWER_PLAINS),
                allLand, cx, cz, half, 130, 460, 150, used, usedDeep);
        place(sites, "desert_pyramid", "minecraft:desert_pyramid", land(cells, landSamples, b -> b == DESERT), allLand, cx, cz, half, 110, 520, 110, used, usedDeep);
        place(sites, "jungle_pyramid", "minecraft:jungle_pyramid", land(cells, landSamples, AreaLayout::jungle), allLand, cx, cz, half, 110, 520, 110, used, usedDeep);
        place(sites, "swamp_hut", "minecraft:swamp_hut", land(cells, landSamples, b -> b == SWAMP || b == MANGROVE_SWAMP), allLand, cx, cz, half, 90, 520, 90, used, usedDeep);
        place(sites, "igloo", "minecraft:igloo", land(cells, landSamples, AreaLayout::snowy), allLand, cx, cz, half, 90, 520, 90, used, usedDeep);
        place(sites, "woodland_mansion", "minecraft:mansion", land(cells, landSamples, b -> b == DARK_FOREST), allLand, cx, cz, half, 150, 520, 120, used, usedDeep);
        place(sites, "trail_ruins", "minecraft:trail_ruins",
                land(cells, landSamples, b -> b == TAIGA || b == OLD_GROWTH_SPRUCE_TAIGA || b == SNOWY_TAIGA || jungle(b) || b == BIRCH_FOREST),
                allLand, cx, cz, half, 90, 520, 100, used, usedDeep);
        // ruined portal: on land 80-220 blocks from the start, variant by biome
        for (int[] p : allLand) {
            double d = Math.hypot(p[0] - cx, p[1] - cz);
            if (d < 80 || d > 220 || far(p, used, 90) || outside(p, cx, cz, half - 40)) continue;
            sites.add(new Site("ruined_portal", portalFor(pre.cellAt(p[0], p[1]).surface), p[0], p[1], 2));
            used.add(p);
            break;
        }
        // water: shipwreck (beached on a beach, else at sea), ocean monument, ocean ruin, buried treasure
        boolean wrecked = false;
        for (int[] p : beaches) {
            if (Math.hypot(p[0] - cx, p[1] - cz) < 90 || outside(p, cx, cz, half - 40) || far(p, used, 90)) continue;
            sites.add(new Site("shipwreck", "minecraft:shipwreck_beached", p[0], p[1], 2));
            used.add(p);
            wrecked = true;
            break;
        }
        if (!wrecked) {
            for (int[] p : oceans) {
                if (Math.hypot(p[0] - cx, p[1] - cz) < 90 || outside(p, cx, cz, half - 40) || far(p, used, 90)) continue;
                sites.add(new Site("shipwreck", "minecraft:shipwreck", p[0], p[1], 2));
                used.add(p);
                break;
            }
        }
        // the monument only generates where every biome within 29 blocks is ocean or river (vanilla rule), so check a grid around each candidate
        List<int[]> monumentSpots = new ArrayList<>(deepOceans);
        monumentSpots.addAll(oceans);
        for (int[] p : monumentSpots) {
            if (Math.hypot(p[0] - cx, p[1] - cz) < 120 || outside(p, cx, cz, half - 16 * 4 - 8) || far(p, used, 130) || !openWater(vanilla, p[0], p[1], 36)) continue;
            sites.add(new Site("ocean_monument", "minecraft:monument", p[0], p[1], 4));
            used.add(p);
            break;
        }
        for (int[] p : oceans) {
            if (Math.hypot(p[0] - cx, p[1] - cz) < 80 || outside(p, cx, cz, half - 16 * 3 - 8) || far(p, used, 90)) continue;
            sites.add(new Site("ocean_ruin", p[3] == 1 ? "minecraft:ocean_ruin_warm" : "minecraft:ocean_ruin_cold", p[0], p[1], 3));
            used.add(p);
            break;
        }
        for (int[] p : beaches) {
            if (Math.hypot(p[0] - cx, p[1] - cz) < 60 || outside(p, cx, cz, half - 24) || far(p, used, 40)) continue;
            sites.add(new Site("buried_treasure", "minecraft:buried_treasure", p[0], p[1], 1));
            used.add(p);
            break;
        }
        // underground: stronghold, trial chambers, ancient city and the mineshaft sit UNDER big surface structures (their chunks are
        // loaded anyway, which halves the world generation a game needs); each falls back to a spot of its own if it has no host
        underground(sites, "mineshaft", "minecraft:mineshaft", "ruined_portal", 0, 0, allLand, cx, cz, half, 70, 260, used, usedDeep);
        place(sites, "mineshaft_mesa", "minecraft:mineshaft_mesa", land(cells, landSamples, AreaLayout::badlands), List.of(), cx, cz, half, 70, 520, 120, used, usedDeep);
        underground(sites, "stronghold", "minecraft:stronghold", "village", 0, 0, allLand, cx, cz, half, 140, 480, used, usedDeep);
        underground(sites, "trial_chambers", "minecraft:trial_chambers", "woodland_mansion", 0, 0, allLand, cx, cz, half, 120, 420, used, usedDeep);
        underground(sites, "ancient_city", "minecraft:ancient_city", "village", 1, 0, allLand, cx, cz, half, 160, 520, used, usedDeep);
    }

    /**
     * An underground structure at the spot of the {@code nth} site of kind {@code host} (so the loaded chunks are shared), if that
     * is far enough from the start; otherwise on a spot of its own.
     */
    private static void underground(List<Site> sites, String kind, String id, String host, int nth, int unused, List<int[]> fallback,
                                    int cx, int cz, int half, double minD, double maxD, List<int[]> used, List<int[]> usedDeep) {
        int seen = 0;
        int r = RADIUS.get(kind);
        for (Site h : new ArrayList<>(sites)) {
            if (!h.kind.equals(host) || seen++ != nth) continue;
            double d = Math.hypot(h.x - cx, h.z - cz);
            if (d < minD || d > maxD || outside(new int[]{h.x, h.z}, cx, cz, half - 16 * r - 8) || far(new int[]{h.x, h.z}, usedDeep, 100)) continue;
            sites.add(new Site(kind, id, h.x, h.z, r));
            usedDeep.add(new int[]{h.x, h.z});
            return;
        }
        place(sites, kind, id, fallback, fallback, cx, cz, half, minD, maxD, 180, used, usedDeep);
    }

    static final int START_CHUNK_RADIUS = 3;

    static long chunkKey(int cx, int cz) { return ((long) cx << 32) | (cz & 0xFFFFFFFFL); }

    /** Chunk keys around a block position. */
    static Set<Long> chunksAround(int x, int z, int r) {
        Set<Long> out = new LinkedHashSet<>();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) out.add(chunkKey((x >> 4) + dx, (z >> 4) + dz));
        return out;
    }

    /** Chunks loaded around the centre of each lush-cave cell, so the card draw can find cave water for axolotls. */
    static final int LUSH_CHUNK_RADIUS = 1;

    /** Chunks a game needs loaded before it can start: around the start, around every structure site and over each lush cave. */
    static Set<Long> preloadKeys(AreaLayout l) {
        Set<Long> keys = new LinkedHashSet<>(chunksAround(l.cx, l.cz, START_CHUNK_RADIUS));
        for (Site s : l.sites) keys.addAll(chunksAround(s.x(), s.z(), s.chunkRadius()));
        for (int[] c : l.lushCentres()) keys.addAll(chunksAround(c[0], c[1], LUSH_CHUNK_RADIUS));
        return keys;
    }

    /** Block x/z of the centre of every cell with lush caves under it (inner cells first). */
    public List<int[]> lushCentres() {
        List<int[]> out = new ArrayList<>();
        for (boolean inner : new boolean[]{true, false}) {
            for (Cell c : cells) if (c.under() == Biome.LUSH_CAVES && c.inner() == inner) out.add(new int[]{(int) Math.floor(c.x()), (int) Math.floor(c.z())});
        }
        return out;
    }

    /** True if every sample within {@code r} blocks of (x, z) is ocean or river water (no beach, shore or land). */
    private static boolean openWater(Sampler v, int x, int z, int r) {
        for (int dx = -r; dx <= r; dx += 9) for (int dz = -r; dz <= r; dz += 9) {
            Biome b = v.biome(x + dx, 64, z + dz);
            if (b == null || !isWater(b) || b == BEACH || b == SNOWY_BEACH || b == STONY_SHORE) return false;
        }
        return true;
    }

    /** Land samples of every cell whose surface biome matches. */
    private static List<int[]> land(List<Cell> cells, Map<Cell, List<int[]>> landSamples, java.util.function.Predicate<Biome> match) {
        List<int[]> out = new ArrayList<>();
        for (Cell c : cells) if (match.test(c.surface)) { List<int[]> l = landSamples.get(c); if (l != null) out.addAll(l); }
        return out;
    }

    /**
     * Places one structure of {@code kind} on the first sample of {@code preferred} (else of {@code fallback}) that is
     * between {@code minD} and {@code maxD} from the start, keeps its whole footprint inside the border and at least
     * {@code sep} from the others of its layer (surface or underground). Does nothing if there is no such sample.
     */
    private static void place(List<Site> sites, String kind, String id, List<int[]> preferred, List<int[]> fallback, int cx, int cz, int half,
                              double minD, double maxD, double sep, List<int[]> used, List<int[]> usedDeep) {
        int r = RADIUS.get(kind);
        int lim = half - 16 * r - 8;
        List<int[]> layer = UNDERGROUND.contains(kind) ? usedDeep : used;
        for (List<int[]> pool : List.of(preferred, fallback)) {
            for (int[] p : pool) {
                double d = Math.hypot(p[0] - cx, p[1] - cz);
                if (d < minD || d > maxD || outside(p, cx, cz, lim) || far(p, layer, sep)) continue;
                sites.add(new Site(kind, id, p[0], p[1], r));
                layer.add(p);
                return;
            }
        }
    }

    /** True if p is NOT within {@code lim} of the centre on both axes (i.e. outside the allowed square). */
    private static boolean outside(int[] p, int cx, int cz, int lim) {
        return Math.abs(p[0] - cx) > lim || Math.abs(p[1] - cz) > lim;
    }

    /** True if p is closer than {@code minDist} to any used point. */
    private static boolean far(int[] p, List<int[]> used, double minDist) {
        for (int[] u : used) if (Math.hypot(p[0] - u[0], p[1] - u[1]) < minDist) return true;
        return false;
    }

    /** The land sample of a cell closest to the cell seed, within the distance band and the border margin. */
    private static int[] bestSample(List<int[]> samples, Cell c, int cx, int cz, double minD, double maxD, int lim,
                                    List<int[]> used, double minSep) {
        if (samples == null) return null;
        int[] best = null;
        double bd = Double.MAX_VALUE;
        for (int[] p : samples) {
            double d = Math.hypot(p[0] - cx, p[1] - cz);
            if (d < minD || d > maxD || outside(p, cx, cz, lim) || far(p, used, minSep)) continue;
            double k = Math.hypot(p[0] - c.x, p[1] - c.z);
            if (k < bd) { bd = k; best = p; }
        }
        return best;
    }

    private static void moveInner(List<Biome> chosen, Random rnd) {
        // swap mushroom fields out of the inner four
        for (int i = 0; i < 4; i++) {
            if (chosen.get(i) != MUSHROOM_FIELDS) continue;
            for (int j = 4; j < chosen.size(); j++) {
                if (chosen.get(j) != MUSHROOM_FIELDS) { Collections.swap(chosen, i, j); break; }
            }
        }
        boolean tree = false;
        for (int i = 0; i < 4; i++) if (TREE_BIOMES.contains(chosen.get(i))) tree = true;
        if (!tree) {
            for (int j = 4; j < chosen.size(); j++) {
                if (TREE_BIOMES.contains(chosen.get(j))) { Collections.swap(chosen, rnd.nextInt(4), j); break; }
            }
        }
    }

    /**
     * Spiral search (step 96, up to ~500 blocks) for a centre with land at the spot and on a radius-40 ring; among
     * those, prefer one with water (ocean or river) within 450 blocks so water items exist.
     */
    static int[] findCenter(Sampler v, int bx, int bz) {
        int[] firstLand = null, fallback = null, anyWater = null;
        for (int ring = 0; ring <= 5; ring++) {
            for (int dx = -ring; dx <= ring; dx++)
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    int x = bx + dx * 96, z = bz + dz * 96;
                    if (isWater(v.biome(x, 64, z))) continue;
                    if (fallback == null) fallback = new int[]{x, z};
                    boolean ok = true;
                    for (int a = 0; a < 8 && ok; a++) {
                        double ang = Math.PI * a / 4;
                        if (isWater(v.biome(x + (int) Math.round(Math.cos(ang) * 40), 64, z + (int) Math.round(Math.sin(ang) * 40)))) ok = false;
                    }
                    if (!ok) continue;
                    if (firstLand == null) firstLand = new int[]{x, z};
                    boolean water = false;
                    for (int a = 0; a < 16; a++) {
                        double ang = Math.PI * a / 8;
                        for (int r : new int[]{200, 330, 450}) {
                            Biome b = v.biome(x + (int) Math.round(Math.cos(ang) * r), 64, z + (int) Math.round(Math.sin(ang) * r));
                            if (b != null && b != BEACH && b != STONY_SHORE && isWater(b)) water = true;
                        }
                    }
                    if (!water) continue;
                    if (anyWater == null) anyWater = new int[]{x, z};
                    // better still: open sea (an ocean monument needs a patch of ocean about 70 blocks across) inside the border
                    for (int a = 0; a < 16; a++) {
                        double ang = Math.PI * a / 8;
                        for (int r : new int[]{150, 250, 350}) {
                            int px = x + (int) Math.round(Math.cos(ang) * r), pz = z + (int) Math.round(Math.sin(ang) * r);
                            Biome b = v.biome(px, 64, pz);
                            if (b != null && isWater(b) && b != BEACH && b != SNOWY_BEACH && b != STONY_SHORE && b != RIVER && b != FROZEN_RIVER
                                    && openWater(v, px, pz, 36)) return new int[]{x, z};
                        }
                    }
                }
        }
        if (anyWater != null) return anyWater;
        if (firstLand != null) return firstLand;
        return fallback != null ? fallback : new int[]{bx, bz};
    }

    /** Short description for the log. */
    public String describe() {
        StringBuilder sb = new StringBuilder("area ").append(index).append(" at ").append(cx).append(',').append(cz).append(": ");
        for (Cell c : cells) {
            sb.append(c.surface.name().toLowerCase(Locale.ROOT));
            if (c.under != null) sb.append('+').append(c.under.name().toLowerCase(Locale.ROOT));
            sb.append(c.inner ? "* " : " ");
        }
        if (oceanShare >= 0) sb.append("| ocean ").append(Math.round(oceanShare * 100)).append("% ");
        sb.append("| present ").append(biomes.size()).append(" | sites ");
        for (Site s : sites) sb.append(s.kind).append('@').append(s.x).append(',').append(s.z).append(' ');
        return sb.toString();
    }
}
