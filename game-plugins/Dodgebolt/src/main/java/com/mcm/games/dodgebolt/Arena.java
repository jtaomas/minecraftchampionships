package com.mcm.games.dodgebolt;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Stairs;

import java.util.*;

/**
 * The Dodgebolt stadium, recreated from MCC's Season 6 "pool" arena (research: dodgebolt/db-1, render_s6_current.png,
 * 032137 / 032147 / 032201 / 024533 frames).
 *
 * Layout (block coordinates; deck blocks at y = FLOOR_Y, players stand at FLOOR_Y + 1):
 *  - Deck: x -12..12. Side A z -17..-1, side B z 1..17, the black centre line at z = 0. White deck with a team-coloured
 *    pixel pattern and one black/white 5x5 target pad per side (|x| <= 2, |z| 4..8), where the arrows drop.
 *  - Lava one block below the whole deck. Shrinking removes the deck ring by ring, so the lava ring grows.
 *  - Pool walls at |x| = 13 / |z| = 18: grey stone below deck level, team colour above, a white band on top,
 *    a quartz pillar where the centre line meets the wall. Invisible barrier walls and ceiling keep arrows in.
 *  - Pool rim: grey smooth-stone coping, then a brown granite plaza (|x| <= 17, |z| <= 22) at rim level
 *    (render_s6_current.png, arena_detail_lava-niche_arrow-spawn.jpg, 032237).
 *  - Stands: four tiers of dark wooden benches on stone-brick risers, backed by a castle wall with purple trim,
 *    crenellations and red crown banners (render_s6, 032125, 032201).
 *  - Around the stadium (render_s6, 032201, 032207): the physical "0 0" scoreboards under a wooden hood, giant
 *    team-coloured hanging banners behind each team's end, a big "MCC" sign, white towers with crimson roofs and
 *    purple glass caps at the corners, "SUPPORT MERCH" booths, a spruce forest behind the walls, open daytime sky.
 *    Not built: the floating team mascots (team-specific models).
 * Symmetric: block z mirrors to -z (side A is negative z).
 */
public final class Arena {
    public static final int FLOOR_Y = 64;
    public static final int HALF_X = 12;          // deck |x| <= 12
    public static final int BACK_Z = 17;          // deck |z| <= 17
    public static final int WALL_X = 13, WALL_Z = 18;
    public static final int RIM_Y = FLOOR_Y + 4;  // walkway top block (spectators stand at RIM_Y + 1)
    public static final int WALK_X = 17, WALK_Z = 22;
    public static final int TIERS = 4;
    public static final int OUTER_TOP = RIM_Y + 12;
    public static final int CEILING_Y = FLOOR_Y + 14;
    /** The deck never shrinks by more than this many rings (MCC 6+: "stops after 8 blocks total"). */
    public static final int MAX_SHRINK = 8;
    public static final int PAD_Z = 6;            // target pad centre |z|
    /** Side boundary in real coordinates: side A stays at z <= A_EDGE, side B at z >= B_EDGE (the centre line is between). */
    public static final double A_EDGE = 0.0, B_EDGE = 1.0;

    private final World world;
    private final Random random = new Random();
    private DyeColor dyeA = DyeColor.RED, dyeB = DyeColor.BLUE;
    private int shrunk;

    public Arena(World world) {
        this.world = world;
    }

    public World world() { return world; }

    // ------------------------------------------------------------------ geometry

    /** 0 = side A (negative z), 1 = side B. The centre line (z 0..1) counts as B; callers handle it. */
    public static int sideOfZ(double z) { return z < 0.5 ? 0 : 1; }

    public static boolean onCentreLine(double z) { return z >= 0.0 && z < 1.0; }

    public static boolean isDeck(int x, int z) { return Math.abs(x) <= HALF_X && Math.abs(z) <= BACK_Z; }

    /** Distance of a deck block from the outer edge: 0 = outermost ring. The centre line edge never shrinks. */
    public static int ringOf(int x, int z) {
        return Math.min(HALF_X - Math.abs(x), BACK_Z - Math.abs(z));
    }

    /** Inside the pool (below the barrier ceiling, inside the pool walls). */
    public static boolean inPool(Location l) {
        return Math.abs(l.getX() - 0.5) < WALL_X + 0.5 && Math.abs(l.getZ() - 0.5) < WALL_Z + 0.5
                && l.getY() > FLOOR_Y - 6 && l.getY() < CEILING_Y + 1;
    }

    /** Inside the whole stadium (spectators are kept in here). */
    public static boolean inStadium(Location l) {
        return Math.abs(l.getX() - 0.5) < WALK_X + TIERS + 1 && Math.abs(l.getZ() - 0.5) < WALK_Z + TIERS + 1
                && l.getY() > RIM_Y - 1 && l.getY() < OUTER_TOP + 30;
    }

    public int shrunk() { return shrunk; }

    /** Starting spot of player index of count on a side: the back of their half, facing the centre line. */
    public Location spawn(int side, int index, int count) {
        int n = Math.max(1, Math.min(count, 12));
        double x = -9 + 18.0 * ((index % n) + 0.5) / n;
        int bz = 14 + (index / 12) % 2;
        Location l = new Location(world, Math.floor(x) + 0.5, FLOOR_Y + 1, (side == 0 ? -bz : bz) + 0.5);
        l.setYaw(side == 0 ? 0 : 180);
        return l;
    }

    /** Where an arrow drops in for a side: just above the middle of that side's target pad. */
    public Location arrowSpot(int side) {
        int z = side == 0 ? -PAD_Z : PAD_Z;
        return new Location(world, 0.5, FLOOR_Y + 2.5, z + 0.5);
    }

    /** A seat in the stands (crowd players stand here), facing the pool. */
    public Location seat(int i) {
        Random r = new Random(i * 7919L + 13);
        int tier = 1 + r.nextInt(TIERS);
        boolean longSide = r.nextInt(3) != 0;
        int x, z;
        if (longSide) {
            x = (r.nextBoolean() ? 1 : -1) * (WALK_X + tier);
            z = -WALK_Z + 2 + r.nextInt(2 * WALK_Z - 3);
        } else {
            z = (r.nextBoolean() ? 1 : -1) * (WALK_Z + tier);
            x = -WALK_X + 2 + r.nextInt(2 * WALK_X - 3);
        }
        return facePool(new Location(world, x + 0.5, RIM_Y + tier + 1, z + 0.5));
    }

    /** A rim spot behind a side's half for eliminated finalists. */
    public Location rimSpot(int side, int i) {
        int x = -10 + Math.floorMod(i * 5, 21);
        int z = side == 0 ? -(WALL_Z + 2) : WALL_Z + 2;
        return facePool(new Location(world, x + 0.5, RIM_Y + 1, z + 0.5));
    }

    private static Location facePool(Location l) {
        double dx = 0.5 - l.getX(), dz = 0.5 - l.getZ();
        l.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
        l.setPitch(25f);
        return l;
    }

    // ------------------------------------------------------------------ building

    public void setDyes(DyeColor a, DyeColor b) { dyeA = a; dyeB = b; }

    public DyeColor dye(int side) { return side == 0 ? dyeA : dyeB; }

    static Material mat(DyeColor d, String suffix) {
        Material m = Material.matchMaterial(d.name() + "_" + suffix);
        return m == null ? Material.matchMaterial("WHITE_" + suffix) : m;
    }

    private void set(int x, int y, int z, Material m) {
        world.getBlockAt(x, y, z).setType(m, false);
    }

    private void set(int x, int y, int z, BlockData d) {
        world.getBlockAt(x, y, z).setBlockData(d, false);
    }

    private static final int MIN_X = -(WALK_X + TIERS + 1), MIN_Z = -(WALK_Z + TIERS + 1);
    /** Scenery (towers, banners, forest) reaches this far beyond the outer wall. */
    private static final int SCENERY = 16;
    /** Top of the castle wall behind the stands; the crenellations sit one above it. */
    private static final int WALL_TOP = RIM_Y + TIERS + 6;

    /** Wipe the whole build region, scenery included. */
    public void clearAll() {
        for (int x = MIN_X - SCENERY; x <= -MIN_X + SCENERY; x++)
            for (int z = MIN_Z - SCENERY; z <= -MIN_Z + SCENERY; z++)
                for (int y = FLOOR_Y - 4; y <= RIM_Y + 48; y++) {
                    Block b = world.getBlockAt(x, y, z);
                    if (b.getType() != Material.AIR) b.setType(Material.AIR, false);
                }
    }

    /** Build the whole stadium for a match (team colours change per match), then a full deck. */
    public void buildAll() {
        clearAll();
        for (int x = MIN_X; x <= -MIN_X; x++)
            for (int z = MIN_Z; z <= -MIN_Z; z++) buildColumn(x, z);
        buildGround();
        buildScoreboards();
        buildCrowns();
        buildCrownBanners();
        buildTeamBanners();
        buildMccSign();
        for (int sx = -1; sx <= 1; sx += 2)
            for (int sz = -1; sz <= 1; sz += 2) buildTower(sx * (-MIN_X + 5), sz * (-MIN_Z + 5));
        buildMerchBooth(1);
        buildMerchBooth(-1);
        buildForest();
        setScore(0, 0);
        resetFloor();
    }

    /** Stable per-block noise for material mixes (same look every build). */
    private static int hash(int x, int y, int z) {
        int h = x * 73428767 ^ y * 912931 ^ z * 19349663;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        return (h ^ (h >>> 15)) & 0x7fffffff;
    }

    /** The brown plaza around the pool (render_s6 / arena_detail: speckled red-brown ground). */
    private static Material plaza(int x, int z) {
        int h = hash(x, 0, z) % 10;
        return h < 6 ? Material.GRANITE : h < 9 ? Material.POLISHED_GRANITE : Material.COARSE_DIRT;
    }

    private static Material castleStone(int x, int y, int z) {
        int h = hash(x, y, z) % 12;
        return h == 0 ? Material.CRACKED_STONE_BRICKS : h == 1 ? Material.MOSSY_STONE_BRICKS : Material.STONE_BRICKS;
    }

    private void buildColumn(int x, int z) {
        int ax = Math.abs(x), az = Math.abs(z);
        int side = z < 0 ? 0 : 1;
        if (ax <= HALF_X && az <= BACK_Z) {                       // pool: base, lava (deck by resetFloor)
            set(x, FLOOR_Y - 3, z, Material.STONE);
            set(x, FLOOR_Y - 2, z, Material.STONE);
            set(x, FLOOR_Y - 1, z, Material.LAVA);
            set(x, CEILING_Y, z, Material.BARRIER);
        } else if (ax <= WALL_X && az <= WALL_Z) {                // pool wall: team colour, white band, grey coping
            for (int y = FLOOR_Y - 3; y <= RIM_Y; y++) {
                Material m;
                if (y == RIM_Y) m = Material.SMOOTH_STONE;
                else if (z == 0) m = Material.QUARTZ_PILLAR;
                else if (y <= FLOOR_Y) m = Material.STONE_BRICKS;
                else if (y == RIM_Y - 1) m = Material.WHITE_CONCRETE;
                else m = mat(dye(side), "CONCRETE");
                set(x, y, z, m);
            }
            for (int y = RIM_Y + 1; y <= CEILING_Y; y++) set(x, y, z, Material.BARRIER);
        } else if (ax <= WALK_X && az <= WALK_Z) {                // rim level: coping ring, then the brown plaza
            for (int y = RIM_Y - 3; y < RIM_Y; y++) set(x, y, z, Material.STONE_BRICKS);
            boolean coping = ax == WALL_X + 1 || az == WALL_Z + 1;
            set(x, RIM_Y, z, coping ? Material.SMOOTH_STONE : plaza(x, z));
        } else {
            int e = Math.max(ax - WALK_X, az - WALK_Z);
            if (e <= TIERS) {                                     // stepped seating: dark wooden benches on stone
                int top = RIM_Y + e;
                for (int y = RIM_Y - 3; y < top; y++) set(x, y, z, castleStone(x, y, z));
                int ex = ax - WALK_X, ez = az - WALK_Z;
                if (ex == ez) {
                    set(x, top, z, Material.DARK_OAK_PLANKS);
                } else {
                    BlockFace back = ex > ez ? (x > 0 ? BlockFace.EAST : BlockFace.WEST) : (z > 0 ? BlockFace.SOUTH : BlockFace.NORTH);
                    Stairs st = (Stairs) Material.DARK_OAK_STAIRS.createBlockData();
                    st.setFacing(back);
                    set(x, top, z, st);
                }
            } else {                                              // castle wall behind the stands
                for (int y = RIM_Y - 3; y <= WALL_TOP; y++) {
                    Material m = castleStone(x, y, z);
                    if (y == RIM_Y + TIERS + 1 && Math.floorMod(x + z, 4) < 2) m = Material.PURPLE_CONCRETE;   // purple trim (032201)
                    else if (y == WALL_TOP - 1) m = Material.POLISHED_ANDESITE;
                    set(x, y, z, m);
                }
                int k = Math.floorMod(ax == -MIN_X ? z : x, 4);
                if (k < 2) set(x, WALL_TOP + 1, z, Material.STONE_BRICKS);              // crenellations
                else if (k == 2) set(x, WALL_TOP + 1, z, Material.STONE_BRICK_SLAB);
            }
        }
    }

    // ------------------------------------------------------------------ deck

    /** Deck material at (x, z): centre line, team stripes, target pad, pixel pattern. Pure, so tools can render it. */
    public static char deckCode(int x, int z) {
        int ax = Math.abs(x), az = Math.abs(z);
        if (z == 0) return 'K';                                    // black centre line
        if (az == 1) return 'T';                                   // team stripe along the line
        // owner 2026-12-04: pad is 5x5 in the MCC Pride 25 POV (db-3): black centre, white ring, black ring
        if (ax <= 2 && az >= PAD_Z - 2 && az <= PAD_Z + 2) {
            int ring = Math.max(ax, Math.abs(az - PAD_Z));
            return ring == 1 ? 'W' : 'K';
        }
        if (az == 11 && ax <= 9) return 'K';                        // thin black lane stripe behind the pad
        // Bold team-colour pixel art on a mostly white deck (024533, 032237): a diamond ring with a centre dot on
        // each back corner, a 2-wide diagonal step band from the pad outwards, and a lane stripe along each side.
        int dd = Math.abs(ax - 7) + Math.abs(az - 14);
        if (dd == 3 || dd == 4 || dd == 0) return 'T';
        int diag = ax - az;
        if (ax >= 5 && ax <= 10 && az >= 3 && az <= 9 && (diag == 1 || diag == 2)) return 'T';
        if (ax == HALF_X - 1 && az >= 2 && az <= 9) return 'T';
        if (az == BACK_Z - 1 && ax <= 2) return 'T';
        return 'W';
    }

    // Owner 2026-12-01: like MCC, the deck is ice with the pattern laid on top as carpet. Packed ice, because
    // plain ice melts from the lava light underneath.
    private static final Material DECK = Material.PACKED_ICE;

    /** Carpet laid on the deck at (x, z). */
    private Material deckMat(int x, int z) {
        char c = deckCode(x, z);
        return switch (c) {
            case 'K' -> Material.BLACK_CARPET;
            case 'T' -> mat(dye(z < 0 ? 0 : 1), "CARPET");
            default -> Material.WHITE_CARPET;
        };
    }

    /** Restore the full deck (start of every round). Lava under it is left as it is. */
    public void resetFloor() {
        shrunk = 0;
        for (int x = -HALF_X; x <= HALF_X; x++)
            for (int z = -BACK_Z; z <= BACK_Z; z++) {
                set(x, FLOOR_Y, z, DECK);
                if (world.getBlockAt(x, FLOOR_Y - 1, z).getType() != Material.LAVA) set(x, FLOOR_Y - 1, z, Material.LAVA);
                for (int y = FLOOR_Y + 2; y <= FLOOR_Y + 3; y++) {
                    Block b = world.getBlockAt(x, y, z);
                    if (b.getType() != Material.AIR) b.setType(Material.AIR, false);
                }
                set(x, FLOOR_Y + 1, z, deckMat(x, z));
            }
    }

    /** The blocks of the next ring to go (empty when the deck is at its minimum). */
    private List<Block> ringBlocks(int r) {
        List<Block> out = new ArrayList<>();
        for (int x = -HALF_X; x <= HALF_X; x++)
            for (int z = -BACK_Z; z <= BACK_Z; z++)
                if (ringOf(x, z) == r) out.add(world.getBlockAt(x, FLOOR_Y, z));
        return out;
    }

    /** Warning stage: the outer ring turns red (MCC shows a red edge before it goes). False if no more shrinking. */
    public boolean markNextRing() {
        if (shrunk >= MAX_SHRINK) return false;
        flashRing(true);
        return true;
    }

    /** Warning flash: the marked ring's carpet toggles between red and its normal pattern colour. */
    public void flashRing(boolean red) {
        if (shrunk >= MAX_SHRINK) return;
        for (Block b : ringBlocks(shrunk)) {
            if (b.getType() == Material.AIR) continue;
            b.getRelative(0, 1, 0).setType(red ? Material.RED_CARPET : deckMat(b.getX(), b.getZ()), false);
        }
    }

    /**
     * Remove the marked ring. owner 2026-12-04: in the MCC footage (db-3, 1080p60 POV) the red ring is gone from one
     * frame to the next and the lava edge is simply there: no falling blocks. So the ring vanishes at once (the
     * lava one block below shows), with a few lava pops along the new edge. plugin is unused (kept for callers).
     */
    public void dropRing(org.bukkit.plugin.Plugin plugin) {
        if (shrunk >= MAX_SHRINK) return;
        for (Block b : ringBlocks(shrunk)) {
            if (b.getType() == Material.AIR) continue;
            Location at = b.getLocation();
            b.getRelative(0, 1, 0).setType(Material.AIR, false);
            b.setType(Material.AIR, false);
            if (random.nextInt(4) == 0) world.spawnParticle(Particle.LAVA, at.clone().add(0.5, 0.2, 0.5), 1, 0.2, 0.1, 0.2, 0);
        }
        shrunk++;
    }

    // ------------------------------------------------------------------ physical scoreboard (032201: two white boards, red digits)

    private static final String[] DIGITS = {
            "01110,10001,10011,10101,11001,10001,01110", "00100,01100,00100,00100,00100,00100,01110",
            "01110,10001,00001,00010,00100,01000,11111", "11110,00001,00001,01110,00001,00001,11110",
            "00010,00110,01010,10010,11111,00010,00010", "11111,10000,11110,00001,00001,10001,01110",
            "00110,01000,10000,11110,10001,10001,01110", "11111,00001,00010,00100,01000,01000,01000",
            "01110,10001,10001,01110,10001,10001,01110", "01110,10001,10001,01111,00001,00010,01100"};
    private static final int BOARD_X = WALK_X + TIERS + 1;   // on the +x outer wall, read from the -x stands
    private static final int BOARD_BOTTOM = RIM_Y + TIERS + 3, BOARD_W = 12, BOARD_H = 16;

    private int boardZ0(int side) { return side == 0 ? -BOARD_W - 1 : 2; }

    private void buildScoreboards() {
        for (int side = 0; side < 2; side++) {
            int z0 = boardZ0(side);
            for (int dz = -1; dz <= BOARD_W; dz++) {
                set(BOARD_X, BOARD_BOTTOM + BOARD_H, z0 + dz, Material.DARK_OAK_PLANKS);
                set(BOARD_X - 1, BOARD_BOTTOM + BOARD_H, z0 + dz, Material.DARK_OAK_SLAB);
                set(BOARD_X + 1, BOARD_BOTTOM + BOARD_H + 1, z0 + dz, Material.DARK_OAK_PLANKS);
            }
            for (int dz = 0; dz < BOARD_W; dz++)
                for (int dy = 0; dy < BOARD_H; dy++) {
                    set(BOARD_X, BOARD_BOTTOM + dy, z0 + dz, Material.WHITE_CONCRETE);
                    set(BOARD_X + 1, BOARD_BOTTOM + dy, z0 + dz, Material.DARK_OAK_PLANKS);
                }
        }
    }

    /** Write the round score on the two boards (left board = side A as seen from the opposite stands). */
    public void setScore(int a, int b) {
        drawDigit(0, a);
        drawDigit(1, b);
    }

    private void drawDigit(int side, int value) {
        String[] rows = DIGITS[Math.max(0, Math.min(9, value))].split(",");
        int z0 = boardZ0(side);
        for (int dz = 1; dz < BOARD_W - 1; dz++)
            for (int dy = 1; dy < BOARD_H - 1; dy++) set(BOARD_X, BOARD_BOTTOM + dy, z0 + dz, Material.WHITE_CONCRETE);
        for (int r = 0; r < 7; r++)
            for (int c = 0; c < 5; c++) {
                if (rows[r].charAt(c) != '1') continue;
                for (int sz = 0; sz < 2; sz++)
                    for (int sy = 0; sy < 2; sy++)
                        set(BOARD_X, BOARD_BOTTOM + BOARD_H - 2 - 2 * r - sy, z0 + 1 + 2 * c + sz, Material.RED_CONCRETE);
            }
    }

    // ------------------------------------------------------------------ scenery around the stadium

    private static final String[] CROWN = {"1000100010", "1101110110", "1111111111", "1111111111", "0111111110"};

    /** Gold crown emblems on the stone of each end wall, behind the top row of seats (render_s6: crown on stone). */
    private void buildCrowns() {
        for (int side = 0; side < 2; side++) {
            int z = side == 0 ? MIN_Z : -MIN_Z;
            int y0 = RIM_Y + TIERS + 2;
            for (int r = 0; r < CROWN.length; r++)
                for (int c = 0; c < 10; c++)
                    if (CROWN[r].charAt(c) == '1') set(c - 5, y0 + 4 - r, z, r == CROWN.length - 1 ? Material.GOLD_BLOCK : Material.YELLOW_CONCRETE);
        }
    }

    /** Red crown banners hanging on the castle wall behind the crowd (render_s6, 032125). */
    private void buildCrownBanners() {
        int y = RIM_Y + TIERS + 3;
        int in = -MIN_X - 1, inZ = -MIN_Z - 1;
        for (int z = MIN_Z + 4; z <= -MIN_Z - 4; z += 6) {
            if (Math.abs(z) <= 14) continue;                       // keep the scoreboard / MCC sign walls clear
            hangBanner(in, y, z, BlockFace.WEST);
            hangBanner(-in, y, z, BlockFace.EAST);
        }
        for (int x = MIN_X + 4; x <= -MIN_X - 4; x += 6) {
            if (Math.abs(x) <= 6) continue;                        // the crown emblem is in the middle
            hangBanner(x, y, inZ, BlockFace.NORTH);
            hangBanner(x, y, -inZ, BlockFace.SOUTH);
        }
    }

    private void hangBanner(int x, int y, int z, BlockFace facing) {
        Block b = world.getBlockAt(x, y, z);
        org.bukkit.block.data.Directional d = (org.bukkit.block.data.Directional) Material.RED_WALL_BANNER.createBlockData();
        d.setFacing(facing);
        b.setBlockData(d, false);
        if (b.getState() instanceof org.bukkit.block.Banner banner) {
            // A gold crown on red (approximation): zig-zag points over a band, red border.
            banner.addPattern(new org.bukkit.block.banner.Pattern(DyeColor.YELLOW, org.bukkit.block.banner.PatternType.TRIANGLES_TOP));
            banner.addPattern(new org.bukkit.block.banner.Pattern(DyeColor.YELLOW, org.bukkit.block.banner.PatternType.STRIPE_MIDDLE));
            banner.addPattern(new org.bukkit.block.banner.Pattern(DyeColor.RED, org.bukkit.block.banner.PatternType.BORDER));
            banner.update(true, false);
        }
    }

    /**
     * Giant team-coloured cloth banners hanging behind each team's end (render_s6: the blue banners with white pixel
     * swirls behind the blue half). Three per end, hung from a dark wooden beam.
     */
    private void buildTeamBanners() {
        for (int side = 0; side < 2; side++) {
            int sgn = side == 0 ? -1 : 1;
            int z = sgn * (-MIN_Z + 2);
            Material team = mat(dye(side), "CONCRETE");
            int top = WALL_TOP + 20, bottom = RIM_Y + TIERS + 3;
            for (int x = -13; x <= 13; x++) set(x, top + 1, z, Material.DARK_OAK_LOG);
            for (int y = RIM_Y; y <= top; y++) { set(-13, y, z, Material.DARK_OAK_LOG); set(13, y, z, Material.DARK_OAK_LOG); }
            for (int b = -1; b <= 1; b++) {
                int xc = b * 8;
                for (int dx = -3; dx <= 3; dx++)
                    for (int y = bottom; y <= top; y++) {
                        int fromTop = top - y;
                        if (y == bottom && Math.abs(dx) <= 1) continue;                 // swallow-tail notch
                        if (y == bottom + 1 && dx == 0) continue;
                        boolean white = Math.abs(dx) == 3 && fromTop % 6 == 0           // border ticks
                                || fromTop == 1 && Math.abs(dx) <= 2                    // band under the beam
                                || swirl(dx, fromTop, b);
                        set(xc + dx, y, z, white ? Material.WHITE_CONCRETE : team);
                    }
            }
        }
    }

    /** Blocky white swirl motif on the giant banners (a hook shape repeating every 8 rows, mirrored per banner). */
    private static boolean swirl(int dx, int fromTop, int banner) {
        int row = Math.floorMod(fromTop - 3, 8), x = banner == 0 ? dx : (banner < 0 ? -dx : dx);
        if (fromTop < 3) return false;
        return switch (row) {
            case 0 -> x >= -1 && x <= 1;
            case 1, 2 -> x == 1;
            case 3 -> x >= -1 && x <= 1;
            case 4, 5 -> x == -1;
            default -> false;
        };
    }

    private static final String[] LETTER_M = {"10001", "11011", "10101", "10101", "10001", "10001", "10001"};
    private static final String[] LETTER_C = {"01111", "10000", "10000", "10000", "10000", "10000", "01111"};

    /** The big "MCC" sign above the -x stands (render_s6: yellow frame, white letters, orange and blue streamers). */
    private void buildMccSign() {
        int x = MIN_X;
        int y0 = WALL_TOP - 2, w = 25, h = 11, half = w / 2;
        for (int dz = -half; dz <= half; dz++)
            for (int dy = 0; dy < h; dy++) {
                boolean frame = Math.abs(dz) == half || dy == 0 || dy == h - 1;
                set(x, y0 + dy, dz, frame ? Material.YELLOW_CONCRETE : Material.ORANGE_CONCRETE);
                set(x - 1, y0 + dy, dz, Material.YELLOW_CONCRETE);
            }
        for (int dz = -half; dz <= half; dz += 3) set(x, y0 + h, dz, Material.GOLD_BLOCK);
        // Seen from the pool (looking towards -x) +z is on the left, so the text runs from +z to -z.
        String[][] word = {LETTER_M, LETTER_C, LETTER_C};
        for (int l = 0; l < 3; l++)
            for (int r = 0; r < 7; r++)
                for (int c = 0; c < 5; c++)
                    if (word[l][r].charAt(c) == '1') set(x, y0 + h - 3 - r, (half - 3) - (l * 7 + c), Material.WHITE_CONCRETE);
        // Streamers hanging below the sign: orange on the left, light blue on the right.
        for (int y = RIM_Y + TIERS + 2; y < y0; y++)
            for (int dz = 0; dz < 3; dz++) {
                boolean stripe = (y - RIM_Y) % 3 == 0;
                set(x, y, 6 + dz, stripe ? Material.WHITE_CONCRETE : Material.ORANGE_CONCRETE);
                set(x, y, -8 + dz, stripe ? Material.WHITE_CONCRETE : Material.LIGHT_BLUE_CONCRETE);
            }
    }

    /** A corner tower (render_s6, 032201): stone base, crimson roof brim, white upper storeys, purple glass cap. */
    private void buildTower(int cx, int cz) {
        int base = RIM_Y - 3, brim = RIM_Y + 13, whiteTop = RIM_Y + 27;
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++) {
                boolean face = Math.abs(dx) == 3 || Math.abs(dz) == 3;
                for (int y = base; y < brim; y++) {
                    Material m = castleStone(cx + dx, y, cz + dz);
                    if (face && (y == RIM_Y + 7 || y == RIM_Y + 8) && (Math.abs(dx) == 1 || Math.abs(dz) == 1)
                            && Math.abs(dx) != Math.abs(dz)) m = Material.BLACK_CONCRETE;       // dark window slits
                    set(cx + dx, y, cz + dz, m);
                }
            }
        for (int dx = -4; dx <= 4; dx++)
            for (int dz = -4; dz <= 4; dz++) {
                set(cx + dx, brim, cz + dz, Material.CRIMSON_PLANKS);
                if (Math.abs(dx) == 4 || Math.abs(dz) == 4) set(cx + dx, brim - 1, cz + dz, Material.CRIMSON_SLAB);
            }
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++)
                for (int y = brim + 1; y <= whiteTop; y++) {
                    boolean face = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                    boolean window = face && Math.abs(dx) != Math.abs(dz) && dx * dz == 0 && Math.floorMod(y - brim, 5) >= 2 && Math.floorMod(y - brim, 5) <= 3;
                    Material m = window ? Material.GRAY_STAINED_GLASS : (hash(cx + dx, y, cz + dz) % 5 == 0 ? Material.WHITE_CONCRETE : Material.CALCITE);
                    set(cx + dx, y, cz + dz, m);
                }
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++) set(cx + dx, whiteTop + 1, cz + dz, Material.DARK_OAK_PLANKS);
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++)
                for (int y = whiteTop + 2; y <= whiteTop + 6; y++) {
                    boolean core = Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && y >= whiteTop + 3 && y <= whiteTop + 5;
                    set(cx + dx, y, cz + dz, core ? Material.AMETHYST_BLOCK : Material.PURPLE_STAINED_GLASS);
                }
    }

    /** "SUPPORT MERCH" booth in a plaza corner (render_s6: blue/white striped awning, wooden counter, sign). */
    private void buildMerchBooth(int sgn) {
        int x0 = sgn * (WALK_X - 1), z0 = sgn * (WALK_Z - 1);
        int y = RIM_Y + 1;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                int x = x0 + dx, z = z0 + dz;
                boolean front = (sgn > 0 ? dx == -1 : dx == 1) || (sgn > 0 ? dz == -1 : dz == 1);
                if (front) set(x, y, z, Material.SPRUCE_PLANKS);
                if (Math.abs(dx) == 1 && Math.abs(dz) == 1) for (int h = 0; h < 3; h++) set(x, y + h, z, Material.SPRUCE_FENCE);
                set(x, y + 3, z, Math.floorMod(sgn > 0 ? dx : dz, 2) == 0 ? Material.BLUE_WOOL : Material.WHITE_WOOL);
            }
        // Sign on the awning, facing the pool.
        int sx = x0 - sgn * 2, sz = z0;
        Block b = world.getBlockAt(sx, y + 3, sz);
        org.bukkit.block.data.Directional d = (org.bukkit.block.data.Directional) Material.SPRUCE_WALL_SIGN.createBlockData();
        d.setFacing(sgn > 0 ? BlockFace.WEST : BlockFace.EAST);
        b.setBlockData(d, false);
        if (b.getState() instanceof org.bukkit.block.Sign sign) {
            org.bukkit.block.sign.SignSide front = sign.getSide(org.bukkit.block.sign.Side.FRONT);
            front.setLine(1, "SUPPORT");
            front.setLine(2, "MERCH");
            front.setGlowingText(true);
            front.setColor(DyeColor.WHITE);
            sign.update(true, false);
        }
    }

    private static final int INNER_X = -MIN_X + 1, INNER_Z = -MIN_Z + 1, OUTER_X = -MIN_X + SCENERY - 2, OUTER_Z = -MIN_Z + SCENERY - 2;

    /** Grass ring behind the castle walls, at plaza level (built before the towers and banner posts stand on it). */
    private void buildGround() {
        for (int x = -OUTER_X; x <= OUTER_X; x++)
            for (int z = -OUTER_Z; z <= OUTER_Z; z++) {
                if (Math.abs(x) < INNER_X && Math.abs(z) < INNER_Z) continue;
                set(x, RIM_Y - 1, z, Material.DIRT);
                set(x, RIM_Y, z, hash(x, 7, z) % 7 == 0 ? Material.PODZOL : Material.GRASS_BLOCK);
            }
    }

    /** Spruce forest on the grass ring (render_s6: tall spruces above the stands). */
    private void buildForest() {
        int inner = INNER_X, outerX = OUTER_X, innerZ = INNER_Z, outerZ = OUTER_Z;
        Random r = new Random(4242);
        TreeType[] kinds = {TreeType.REDWOOD, TreeType.TALL_REDWOOD, TreeType.TALL_REDWOOD, TreeType.MEGA_REDWOOD};
        for (int x = -outerX + 2; x <= outerX - 2; x += 5)
            for (int z = -outerZ + 2; z <= outerZ - 2; z += 5) {
                int tx = x + r.nextInt(3) - 1, tz = z + r.nextInt(3) - 1;
                int ax = Math.abs(tx), az = Math.abs(tz);
                if (ax < inner + 2 && az < innerZ + 2) continue;                        // right against the wall
                if (ax >= -MIN_X && az >= -MIN_Z) {                                      // corner towers
                    if (Math.abs(ax - (-MIN_X + 5)) <= 6 && Math.abs(az - (-MIN_Z + 5)) <= 6) continue;
                }
                if (az >= innerZ && ax <= 15) continue;                                  // behind the giant team banners
                if (tx <= -inner && az <= 14) continue;                                  // behind the MCC sign
                TreeType t = kinds[r.nextInt(kinds.length)];
                world.generateTree(new Location(world, tx, RIM_Y + 1, tz), r, t);
            }
    }
}
