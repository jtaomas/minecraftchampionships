package com.mcm.games.bingo;

import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.type.SculkShrieker;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.plugin.Plugin;

import java.util.*;

/**
 * The runtime half of the challenge requirements (owner 2026-12-18: every challenge that can be drawn must be doable in
 * that world in a 10-minute game). At the card draw, in the chunks the game preloaded:
 * <ul>
 *   <li>{@link #survey} counts the mobs challenges need and looks for the blocks they need (a village bell, an Ancient City
 *       shrieker that can summon, a cave spider spawner), and returns the {@code m:}/{@code r:}/{@code a:} tags that hold;
 *       a mob tag holds when enough of the mob is already there or its home exists (the placed outpost, the village bell,
 *       a biome of the area, lush-cave water, a dark cave pocket) so a few can be put there.</li>
 *   <li>{@link #ensure} spawns, after the draw and only for the challenges on the card, the mobs that were missing:
 *       e.g. 4 pillagers at the outpost (outposts placed with /place get no outpost spawning), an iron golem by the bell,
 *       horses in plains. They are persistent, tagged {@link #TAG}, and removed when the game ends.</li>
 *   <li>{@link #second} keeps a few alive at their home while a card challenge needing them is still open for some side
 *       (every side has to kill its own pillager), never in sight of a player.</li>
 * </ul>
 */
final class Guarantee implements Listener {
    static final String TAG = "mcm_bingo_guarantee";
    private static final int TOP_UP_SECONDS = 30;
    /** Blocks around a structure site in which its mobs count. */
    private static final int SITE_RADIUS = 96;
    /** Blocks around a home in which the top-up counts. */
    private static final int HOME_RADIUS = 48;

    enum Home { OUTPOST, VILLAGE, MONUMENT, LAND, WATER, LUSH, CAVE }

    /**
     * One guaranteed mob: its tag, the type spawned, the types that count, its home, the area biomes it lives in (LAND and
     * WATER homes), how many must be there, how many to spawn if not, and how many to keep alive near the home while a
     * challenge needing it is open (0 = no top-up).
     */
    record Spec(String tag, EntityType spawn, Set<EntityType> counts, Home home, Set<Biome> biomes, int min, int spawnN, int keep) {}

    static final List<Spec> SPECS = List.of(
            new Spec("m:pillager", EntityType.PILLAGER, Set.of(EntityType.PILLAGER), Home.OUTPOST, Set.of(), 2, 4, 3),
            new Spec("m:iron_golem", EntityType.IRON_GOLEM, Set.of(EntityType.IRON_GOLEM), Home.VILLAGE, Set.of(), 1, 1, 1),
            new Spec("m:villager", EntityType.VILLAGER, Set.of(EntityType.VILLAGER), Home.VILLAGE, Set.of(), 2, 2, 0),
            new Spec("m:horse", EntityType.HORSE, Set.of(EntityType.HORSE, EntityType.DONKEY), Home.LAND, biomesOf(BingoItem.HORSES), 2, 3, 2),
            new Spec("m:wolf", EntityType.WOLF, Set.of(EntityType.WOLF), Home.LAND, biomesOf(BingoItem.WOLVES), 2, 3, 2),
            new Spec("m:sheep", EntityType.SHEEP, Set.of(EntityType.SHEEP), Home.LAND, biomesOf(BingoItem.SHEEP), 2, 3, 0),
            new Spec("m:cow", EntityType.COW, Set.of(EntityType.COW, EntityType.MOOSHROOM), Home.LAND, biomesOf(BingoItem.MILK), 2, 3, 0),
            new Spec("m:chicken", EntityType.CHICKEN, Set.of(EntityType.CHICKEN), Home.LAND, biomesOf(BingoItem.FARM), 4, 5, 4),
            new Spec("m:dolphin", EntityType.DOLPHIN, Set.of(EntityType.DOLPHIN), Home.WATER, biomesOf(BingoItem.DOLPHINS), 1, 2, 1),
            new Spec("m:squid", EntityType.SQUID, Set.of(EntityType.SQUID, EntityType.GLOW_SQUID), Home.WATER, biomesOf(BingoItem.SQUID), 2, 3, 2),
            new Spec("m:axolotl", EntityType.AXOLOTL, Set.of(EntityType.AXOLOTL), Home.LUSH, Set.of(), 1, 3, 2),
            new Spec("m:bat", EntityType.BAT, Set.of(EntityType.BAT), Home.CAVE, Set.of(), 1, 3, 2),
            new Spec("m:elder_guardian", EntityType.ELDER_GUARDIAN, Set.of(EntityType.ELDER_GUARDIAN), Home.MONUMENT, Set.of(), 1, 1, 0));

    static Spec spec(String tag) {
        for (Spec s : SPECS) if (s.tag.equals(tag)) return s;
        return null;
    }

    static Set<Biome> biomesOf(BingoItem.Req r) {
        Set<Biome> out = EnumSet.noneOf(Biome.class);
        for (String t : r.tags()) {
            if (!t.startsWith("b:")) continue;
            try { out.add(Biome.valueOf(t.substring(2).toUpperCase(Locale.ROOT))); } catch (IllegalArgumentException ignored) { }
        }
        return out;
    }

    /**
     * The mob tags that must be spawned for {@code it}: for each requirement not already met by something that is simply
     * there ({@code present}: biomes, structures, found blocks, mobs counted in sufficient numbers), the first spawnable mob
     * tag of that requirement. Pure (no server).
     */
    static Set<String> spawnPlan(BingoItem it, Set<String> present, Set<String> spawnable) {
        Set<String> out = new LinkedHashSet<>();
        for (Set<String> need : it.needs) {
            boolean free = false;
            for (String t : need) if (present.contains(t)) { free = true; break; }
            if (free) continue;
            for (String t : new TreeSet<>(need)) if (t.startsWith("m:") && spawnable.contains(t)) { out.add(t); break; }
        }
        return out;
    }

    /** Every mob tag {@code it} relies on (top-up while its square is open). */
    static Set<String> mobTags(BingoItem it) {
        Set<String> out = new TreeSet<>();
        for (Set<String> need : it.needs) if (need.size() == 1) for (String t : need) if (t.startsWith("m:")) out.add(t);
        return out;
    }

    // ---------------------------------------------------------------- state

    /** Entities spawned by any Bingo game that are still wanted (shared: the bingo and the lockout game each have a Guarantee). */
    private static final Set<UUID> OURS = new HashSet<>();

    private final Plugin plugin;
    private World world;
    private AreaLayout layout;
    private int gen;
    private int seconds;
    /** m: tags with enough mobs already in the loaded chunks. */
    private final Set<String> counted = new HashSet<>();
    /** m: tags that can be spawned (home found). */
    private final Set<String> spawnable = new HashSet<>();
    /** Tags (biomes, structures, r:, a:, counted m:) that are simply there. */
    private final Set<String> present = new HashSet<>();
    private final Map<String, Integer> counts = new HashMap<>();
    /** Ready spawn spots (structure, lush-cave and cave homes). */
    private final Map<String, List<Location>> spots = new HashMap<>();
    /** Census columns (x, z) of the biome homes, best first. */
    private final Map<String, List<int[]>> columns = new HashMap<>();
    /** Where each mob was put (or its structure home): the top-up place. */
    private final Map<String, Location> home = new HashMap<>();
    /** Challenge id to the mob tags it relies on. */
    private final Map<String, Set<String>> byChallenge = new HashMap<>();
    private final List<Entity> mine = new ArrayList<>();

    Guarantee(Plugin plugin) { this.plugin = plugin; }

    /** Clears this game's state and removes every mob it spawned (game end, cleanup). */
    void clear() {
        gen++;
        for (Entity e : mine) {
            OURS.remove(e.getUniqueId());
            // a mob that went through a Nether portal is a new entity object (same UUID) in mcc_bingo_nether
            Entity now = e.isValid() ? e : org.bukkit.Bukkit.getEntity(e.getUniqueId());
            if (now != null && now.isValid()) now.remove();
        }
        mine.clear();
        counted.clear();
        spawnable.clear();
        present.clear();
        counts.clear();
        spots.clear();
        columns.clear();
        home.clear();
        byChallenge.clear();
        world = null;
        layout = null;
        seconds = 0;
    }

    /** Our mobs left in chunks that were unloaded when the game ended are removed when those chunks load again. */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) {
            if (en.getScoreboardTags().contains(TAG) && !OURS.contains(en.getUniqueId())) en.remove();
        }
    }

    // ---------------------------------------------------------------- survey (card draw)

    /**
     * Checks the world (preloaded chunks {@code chunkKeys}) and returns the runtime tags that hold. {@code minSide}: players
     * in the smallest side; {@code players}: players in the game.
     */
    Set<String> survey(World w, AreaLayout l, List<AreaLayout.Site> placed, Collection<Long> chunkKeys, Settings cfg, int minSide, int players) {
        clear();
        this.world = w;
        this.layout = l;
        long t0 = System.nanoTime();
        Set<String> tags = new TreeSet<>();
        if (cfg.mobSpawning) tags.add("a:hostiles");
        if (minSide >= 2) tags.add("a:teammates");
        if (players >= 2) tags.add("a:others");
        if (cfg.mobSpawning && !cfg.saturation) tags.add("a:eat_effects");

        AreaLayout.Site outpost = first(placed, "pillager_outpost"), monument = first(placed, "ocean_monument"), city = first(placed, "ancient_city");
        List<AreaLayout.Site> villages = new ArrayList<>();
        for (AreaLayout.Site s : placed) if (s.kind().equals("village")) villages.add(s);

        // ---- blocks: bells, shriekers, cave spider spawners (tile entities, no block scan)
        Location bell = null;
        double bellD = Double.MAX_VALUE;
        boolean shrieker = false, spiderSpawner = false;
        Set<Material> wanted = EnumSet.of(Material.SPAWNER, Material.BELL, Material.SCULK_SHRIEKER);
        for (long k : chunkKeys) {
            int cx = (int) (k >> 32), cz = (int) k;
            if (!w.isChunkLoaded(cx, cz)) continue;
            for (BlockState st : w.getChunkAt(cx, cz).getTileEntities(b -> wanted.contains(b.getType()), false)) {
                Location at = st.getLocation();
                if (st instanceof CreatureSpawner sp && sp.getSpawnedType() == EntityType.CAVE_SPIDER) spiderSpawner = true;
                else if (st.getType() == Material.BELL) {
                    for (AreaLayout.Site v : villages) {
                        double d = Math.hypot(at.getX() - v.x(), at.getZ() - v.z());
                        if (d < 64 && d < bellD) { bellD = d; bell = at.clone().add(0.5, 0, 0.5); }
                    }
                } else if (st.getType() == Material.SCULK_SHRIEKER && city != null) {
                    BlockData bd = st.getBlockData();
                    if (bd instanceof SculkShrieker ss && ss.isCanSummon() && Math.hypot(at.getX() - city.x(), at.getZ() - city.z()) < 160) shrieker = true;
                }
            }
        }
        if (bell != null) tags.add("r:bell");
        if (shrieker) tags.add("r:shrieker");
        if (spiderSpawner) tags.add("r:cave_spider_spawner");

        // ---- mobs already there (loaded entities inside the border)
        for (Entity e : w.getEntities()) {
            Location at = e.getLocation();
            if (Math.abs(at.getX() - l.cx) > l.half || Math.abs(at.getZ() - l.cz) > l.half) continue;
            if (e instanceof Tameable tm && tm.isTamed()) continue;
            if (e instanceof Villager v && (!v.isAdult() || v.getProfession() == Villager.Profession.NITWIT)) continue;
            for (Spec s : SPECS) {
                if (!s.counts.contains(e.getType())) continue;
                boolean inHome = switch (s.home) {
                    case OUTPOST -> near(at, outpost, SITE_RADIUS);
                    case MONUMENT -> near(at, monument, SITE_RADIUS);
                    case VILLAGE -> { boolean any = false; for (AreaLayout.Site v : villages) any |= near(at, v, SITE_RADIUS); yield any; }
                    default -> true;
                };
                if (inHome) counts.merge(s.tag, 1, Integer::sum);
            }
        }

        // ---- homes
        // beside the bell (on the meeting-point plaza), never in the bell block itself; without a bell, around the village centre
        Location villageHome = bell != null ? ground(bell.getBlockX(), bell.getBlockZ(), 4, false)
                : (villages.isEmpty() ? null : ground(villages.get(0).x(), villages.get(0).z(), 6, false));
        for (Spec s : SPECS) {
            int n = counts.getOrDefault(s.tag, 0);
            if (n >= s.min) counted.add(s.tag);
            boolean canSpawn = switch (s.home) {
                case OUTPOST -> outpost != null && putSpot(s.tag, ground(outpost.x(), outpost.z(), 10, false));   // around the tower's foot
                case VILLAGE -> putSpot(s.tag, villageHome);
                case MONUMENT -> monument != null && putSpot(s.tag, monumentWater(monument));
                case LAND, WATER -> putColumns(s);
                case LUSH -> putSpots(s.tag, lushWater(w, l));
                case CAVE -> putSpots(s.tag, caveAir(w, l));
            };
            if (canSpawn) spawnable.add(s.tag);
            if (counted.contains(s.tag) || canSpawn) tags.add(s.tag);
            List<Location> sp = spots.get(s.tag);
            if (sp != null && !sp.isEmpty() && (s.home == Home.OUTPOST || s.home == Home.VILLAGE || s.home == Home.MONUMENT)) home.put(s.tag, sp.get(0));
        }
        present.addAll(tags);
        present.removeIf(t -> t.startsWith("m:") && !counted.contains(t));
        for (Biome b : l.biomes) present.add(Env.biomeTag(b));
        for (AreaLayout.Site s : placed) present.add("s:" + s.kind());
        for (String s : Env.ALWAYS_STRUCTURES) present.add("s:" + s);

        StringBuilder sb = new StringBuilder("Bingo runtime checks (" + String.format(Locale.ROOT, "%.0f ms", (System.nanoTime() - t0) / 1e6) + "): ");
        sb.append(tags.stream().filter(t -> !t.startsWith("m:")).toList());
        for (Spec s : SPECS) {
            sb.append(' ').append(s.tag.substring(2)).append('=').append(counts.getOrDefault(s.tag, 0));
            sb.append(counted.contains(s.tag) ? "(ok)" : spawnable.contains(s.tag) ? "(spawnable)" : "(none)");
        }
        plugin.getLogger().info(sb.toString());
        return tags;
    }

    private static AreaLayout.Site first(List<AreaLayout.Site> placed, String kind) {
        for (AreaLayout.Site s : placed) if (s.kind().equals(kind)) return s;
        return null;
    }

    private static boolean near(Location at, AreaLayout.Site s, int r) {
        return s != null && Math.hypot(at.getX() - s.x(), at.getZ() - s.z()) <= r;
    }

    private boolean putSpot(String tag, Location l) {
        if (l == null) return false;
        spots.computeIfAbsent(tag, k -> new ArrayList<>()).add(l);
        return true;
    }

    private boolean putSpots(String tag, List<Location> ls) {
        if (ls.isEmpty()) return false;
        spots.computeIfAbsent(tag, k -> new ArrayList<>()).addAll(ls);
        return true;
    }

    /** Census columns of the spec's biomes, nearest to the start first (beyond 40 blocks, so nothing pops up at the start). */
    private boolean putColumns(Spec s) {
        List<int[]> cols = new ArrayList<>();
        for (Biome b : s.biomes) {
            List<int[]> l = layout.biomeSamples.get(b);
            if (l != null) cols.addAll(l);
        }
        if (cols.isEmpty()) return false;
        int cx = layout.cx, cz = layout.cz;
        cols.sort(Comparator.comparingDouble(p -> {
            double d = Math.hypot(p[0] - cx, p[1] - cz);
            return d < 40 ? 10_000 + d : d;
        }));
        columns.put(s.tag, cols);
        return true;
    }

    // ---------------------------------------------------------------- spots

    /**
     * A standing spot on the ground near (x, z): (x, z) itself if {@code centre}, then points {@code ring} and {@code ring}/2
     * blocks out. Null if the chunk is not loaded or nothing fits.
     */
    private Location ground(int x, int z, int ring, boolean centre) {
        int[][] offs = {{0, 0}, {ring, 0}, {-ring, 0}, {0, ring}, {0, -ring}, {ring, ring}, {-ring, -ring}, {ring, -ring}, {-ring, ring},
                {ring / 2, 0}, {0, ring / 2}, {-ring / 2, 0}, {0, -ring / 2}};
        for (int[] o : offs) {
            if (!centre && o[0] == 0 && o[1] == 0) continue;
            Location l = standAt(x + o[0], z + o[1]);
            if (l != null) return l;
        }
        return null;
    }

    private Location standAt(int x, int z) {
        if (world == null || !world.isChunkLoaded(x >> 4, z >> 4)) return null;
        Block top = world.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        Material t = top.getType();
        if (top.isLiquid() || !t.isSolid() || t == Material.ICE || t == Material.PACKED_ICE || t == Material.BLUE_ICE || t.name().endsWith("LEAVES")) return null;
        Block feet = top.getRelative(BlockFace.UP);
        if (!feet.isPassable() || feet.isLiquid() || !feet.getRelative(BlockFace.UP).isPassable()) return null;
        return feet.getLocation().add(0.5, 0, 0.5);
    }

    /** A water spot at least 3 deep at (x, z), just under the surface. */
    private Location waterAt(int x, int z) {
        if (world == null || !world.isChunkLoaded(x >> 4, z >> 4)) return null;
        Block surf = world.getHighestBlockAt(x, z, HeightMap.WORLD_SURFACE);
        if (surf.getType() != Material.WATER) return null;
        for (int d = 1; d <= 3; d++) if (surf.getRelative(0, -d, 0).getType() != Material.WATER) return null;
        return surf.getLocation().add(0.5, -1.5, 0.5);
    }

    /** Water inside the monument (its rooms are flooded) near the site's centre. */
    private Location monumentWater(AreaLayout.Site s) {
        if (world == null || !world.isChunkLoaded(s.x() >> 4, s.z() >> 4)) return null;
        for (int[] o : new int[][]{{0, 0}, {6, 0}, {-6, 0}, {0, 6}, {0, -6}}) {
            for (int y = 52; y >= 40; y--) {
                Block b = world.getBlockAt(s.x() + o[0], y, s.z() + o[1]);
                if (b.getType() == Material.WATER && b.getRelative(BlockFace.UP).getType() == Material.WATER) return b.getLocation().add(0.5, 0, 0.5);
            }
        }
        return null;
    }

    /** Still water in lush caves under each lush cell (its chunks are preloaded), a few spots spread out. */
    private static List<Location> lushWater(World w, AreaLayout l) {
        List<Location> out = new ArrayList<>();
        for (int[] c : l.lushCentres()) {
            for (long k : AreaLayout.chunksAround(c[0], c[1], AreaLayout.LUSH_CHUNK_RADIUS)) {
                int cx = (int) (k >> 32), cz = (int) k;
                if (!w.isChunkLoaded(cx, cz)) continue;
                ChunkSnapshot snap = w.getChunkAt(cx, cz).getChunkSnapshot(false, true, false);
                found:
                for (int x = 1; x < 16; x += 3) for (int z = 1; z < 16; z += 3) {
                    for (int y = -2; y >= w.getMinHeight() + 6; y--) {
                        if (snap.getBlockType(x, y, z) != Material.WATER || snap.getBiome(x, y, z) != Biome.LUSH_CAVES) continue;
                        if (!(snap.getBlockData(x, y, z) instanceof Levelled lv) || lv.getLevel() != 0) continue;
                        Material up = snap.getBlockType(x, y + 1, z);
                        if (up != Material.WATER && !up.isAir()) continue;
                        out.add(new Location(w, (cx << 4) + x + 0.5, y, (cz << 4) + z + 0.5));
                        break found;
                    }
                }
                if (out.size() >= 6) return out;
            }
        }
        return out;
    }

    /** Dark cave air (no sky or block light, solid floor, 2 high) under the start: where bats roost. */
    private static List<Location> caveAir(World w, AreaLayout l) {
        List<Location> out = new ArrayList<>();
        for (long k : AreaLayout.chunksAround(l.cx, l.cz, 2)) {
            int cx = (int) (k >> 32), cz = (int) k;
            if (!w.isChunkLoaded(cx, cz)) continue;
            ChunkSnapshot snap = w.getChunkAt(cx, cz).getChunkSnapshot(false, false, false);
            found:
            for (int x = 2; x < 16; x += 4) for (int z = 2; z < 16; z += 4) {
                for (int y = 40; y >= w.getMinHeight() + 8; y--) {
                    if (!snap.getBlockType(x, y, z).isAir() || !snap.getBlockType(x, y + 1, z).isAir()) continue;
                    if (!snap.getBlockType(x, y - 1, z).isSolid() || snap.getBlockSkyLight(x, y, z) > 0 || snap.getBlockEmittedLight(x, y, z) > 0) continue;
                    out.add(new Location(w, (cx << 4) + x + 0.5, y, (cz << 4) + z + 0.5));
                    break found;
                }
            }
            if (out.size() >= 4) break;
        }
        return out;
    }

    // ---------------------------------------------------------------- after the draw

    /**
     * Spawns the mobs the card's challenges need that are not there yet. {@code forced} (admin test card): squares the area
     * doesn't satisfy are on the card anyway; their mobs are spawned where a home exists, the rest is logged.
     */
    void ensure(List<BingoItem> card, boolean forced) {
        if (world == null) return;
        int g = gen;
        Map<String, String> why = new TreeMap<>();
        for (BingoItem it : card) {
            if (!it.isChallenge()) continue;
            byChallenge.put(it.challenge, mobTags(it));
            for (String tag : spawnPlan(it, present, spawnable)) why.merge(tag, it.challenge, (a, b) -> a + "," + b);
            if (forced) {
                for (String tag : mobTags(it)) {
                    if (!counted.contains(tag) && !spawnable.contains(tag)) plugin.getLogger().warning("Bingo test card: " + it.challenge + " needs " + tag + " but it has no home here");
                }
            }
        }
        for (Map.Entry<String, String> e : why.entrySet()) {
            Spec s = spec(e.getKey());
            if (s == null) continue;
            int need = Math.max(s.spawnN, s.min - counts.getOrDefault(s.tag, 0));
            plugin.getLogger().info("Bingo: spawning " + need + " " + s.tag.substring(2) + " for " + e.getValue());
            spawn(s, need, g, 0);
        }
    }

    /** Spawns {@code n} of {@code s} at its home; LAND/WATER homes load their census column asynchronously, trying the next if it doesn't fit. */
    private void spawn(Spec s, int n, int g, int attempt) {
        if (g != gen || world == null) return;
        List<Location> ready = spots.get(s.tag);
        if (ready != null && !ready.isEmpty()) {
            for (int i = 0; i < n; i++) put(s, ready.get(i % ready.size()));
            home.putIfAbsent(s.tag, ready.get(0));
            return;
        }
        List<int[]> cols = columns.get(s.tag);
        if (cols == null || attempt >= Math.min(12, cols.size())) {
            plugin.getLogger().warning("Bingo: no spot found for " + s.tag + " (" + attempt + " tried)");
            return;
        }
        int[] c = cols.get(attempt);
        World w = world;
        w.getChunkAtAsync(c[0] >> 4, c[1] >> 4, true).thenAccept(chunk -> {
            if (g != gen || world != w) return;
            Location at = s.home == Home.WATER ? waterAt(c[0], c[1]) : ground(c[0], c[1], 4, true);
            if (at == null) { spawn(s, n, g, attempt + 1); return; }
            for (int i = 0; i < n; i++) put(s, at.clone().add((i % 3) - 1, 0, (i / 3) - 0.5));
            home.putIfAbsent(s.tag, at);
            plugin.getLogger().info("Bingo: " + n + " " + s.tag.substring(2) + " at " + at.getBlockX() + "," + at.getBlockY() + "," + at.getBlockZ());
        });
    }

    private void put(Spec s, Location at) {
        EntityType type = s.spawn;
        if (s.tag.equals("m:cow") && at.getBlock().getBiome() == Biome.MUSHROOM_FIELDS) type = EntityType.MOOSHROOM;
        Class<? extends Entity> cls = type.getEntityClass();
        if (cls == null) return;
        final EntityType t = type;
        Entity e = world.spawn(at, cls, en -> {
            en.addScoreboardTag(TAG);
            en.setPersistent(true);
            if (en instanceof LivingEntity le) le.setRemoveWhenFarAway(false);
            if (en instanceof Villager v) {
                // a job and a little experience: keeps the job without a workstation; fletchers buy sticks, farmers crops
                v.setProfession(coin() ? Villager.Profession.FLETCHER : Villager.Profession.FARMER);
                v.setVillagerLevel(1);
                v.setVillagerExperience(1);
            }
            if (en instanceof Ageable a && t != EntityType.VILLAGER) a.setAdult();
        });
        OURS.add(e.getUniqueId());
        mine.add(e);
    }

    private static boolean coin() { return java.util.concurrent.ThreadLocalRandom.current().nextBoolean(); }

    // ---------------------------------------------------------------- during the game

    /** Once per second while playing: every {@value #TOP_UP_SECONDS} s, keeps the mobs of still-open challenges alive at their home. */
    void second(Set<String> openChallenges) {
        if (world == null || ++seconds % TOP_UP_SECONDS != 0) return;
        Set<String> active = new TreeSet<>();
        for (String id : openChallenges) active.addAll(byChallenge.getOrDefault(id, Set.of()));
        for (String tag : active) {
            Spec s = spec(tag);
            Location h = home.get(tag);
            if (s == null || s.keep <= 0 || h == null || !world.isChunkLoaded(h.getBlockX() >> 4, h.getBlockZ() >> 4)) continue;
            boolean watched = false;
            for (Player p : world.getPlayers()) if (p.getLocation().distanceSquared(h) < 24 * 24) { watched = true; break; }
            if (watched) continue;
            int n = 0;
            for (Entity e : world.getNearbyEntities(h, HOME_RADIUS, HOME_RADIUS, HOME_RADIUS)) {
                if (!s.counts.contains(e.getType()) || !e.isValid()) continue;
                if (e instanceof Tameable tm && tm.isTamed()) continue;
                n++;
            }
            for (int i = n; i < s.keep; i++) put(s, h);
            if (n < s.keep) plugin.getLogger().info("Bingo: topped up " + (s.keep - n) + " " + tag.substring(2));
        }
    }

    /** Status line for /bingo challenges. */
    String describe(String tag) {
        if (!tag.startsWith("m:")) return "";
        return tag.substring(2) + " " + counts.getOrDefault(tag, 0) + (counted.contains(tag) ? " there" : spawnable.contains(tag) ? " (spawnable)" : " (none)");
    }
}
