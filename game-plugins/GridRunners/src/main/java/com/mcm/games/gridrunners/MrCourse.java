package com.mcm.games.gridrunners;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.util.BoundingBox;

/**
 * Coordinates of the MCC Grid Runners replica ({@code gridrunnersmcc}, void world {@link #WORLD}), a separate course that
 * is built entirely by code ({@link MrBuild}). Everything here is lane-local: lane k is lane 0 shifted by k * {@link #PITCH}
 * along z. A lane runs along +x: start hall (x 0..23), eight rooms of 31 x 30 blocks (room k interior x x0(k)..x0(k)+30,
 * z 1..30, floor top y 64) separated by wall columns {@link #door}(k) with a 4 x 4 door at z 14..17, then the sprint hall
 * and the finish arch. Layouts follow the MCC frames in research/mcc_archive/grid_runners/mcc_replica/ (see GR_MCC_REPLICA.md).
 */
final class MrCourse {
    private MrCourse() {}

    static final String WORLD = "mcc_gridrunners_replica";
    static final int PITCH = 40, MAX_LANES = 12, Y = 64;
    static final int DOOR_Z0 = 14, DOOR_Z1 = 17, DOOR_H = 4;

    /** Room kinds = their physical slot. 1..8 challenge rooms, 9 = sprint. */
    static final int R_RAVAGER = 1, R_WEST = 2, R_SEWER = 3, R_SAW = 4, R_PYRAMID = 5, R_HOUSE = 6, R_BOOM = 7, R_TOWN = 8, R_SPRINT = 9;
    static final String[] KEYS = {"", "ravager", "wildwest", "sewer", "sawmill", "pyramid", "house", "boom", "townhouse"};
    static final String[] NAME = {"Start", "Ravager's Temple", "Wild West", "Sewer", "Saw Mill", "Stone Pyramid", "Search the House",
            "Temple of BOOM!", "Townhouse Slide", "Weave"};
    /** Big title shown when a team enters the room (what the MCC overlay says). */
    static final String[] TITLE = {"", "Defeat the beasts!", "Shoot the Targets!", "Get to the Exit!", "Push the Gold!", "Unlock the Exit!",
            "Find the Items!", "Defeat the Beasts!", "Shoot the Targets!", "Race to the Finish!"};
    /** Action-bar objective ({n} = progress), MCC wording. */
    static final String[] BAR = {"", "Defeat all monsters to continue ({n})", "Shoot all targets to continue ({n})",
            "Get all players to the exit to continue ({n})", "Push the gold block into the tube to continue ({n})",
            "Open up the exit to continue", "Find all required items to continue ({n})", "Defeat the Beasts to Continue! ({n})",
            "Shoot the Targets to continue ({n})", "Race to the finish line"};

    static int door(int i) { return 24 + 32 * i; }            // i = 0..8: wall column east of room i (0 = start hall)
    static int x0(int k) { return k == R_SPRINT ? 281 : 25 + 32 * (k - 1); }
    static int x1(int k) { return k == R_SPRINT ? 345 : x0(k) + 30; }
    static final int FINISH_X = 338;

    static final BoundingBox LANE_BOX = new BoundingBox(-4, 40, -1, 350, 120, 33);
    /** Pen centres (z) in the start hall, x 4.5. */
    static final double[] PEN_Z = {5.5, 11.5, 17.5, 23.5};
    static final int GATE_X = 8;

    static Location loc(World w, double x, double y, double z, int lane) {
        return new Location(w, x, y, z + (double) lane * PITCH, -90f, 0f);
    }

    static Location roomSpawn(World w, int kind, int lane) {
        if (kind <= 0) return loc(w, 4.5, 64.1, 15.5, lane);
        return loc(w, x0(kind) + 1.5, 64.1, 15.5, lane);
    }

    static Location overview(World w, int lane) {
        Location l = loc(w, 60, 92, 15.5, lane);
        l.setPitch(35f);
        return l;
    }

    static BoundingBox shift(BoundingBox b, int lane) { return b.clone().shift(0, 0, (double) lane * PITCH); }

    static int laneAtZ(double z) {
        int k = (int) Math.floor((z + 1) / PITCH);
        return k < 0 || k >= MAX_LANES ? -1 : k;
    }

    /** Is x in the interior of room {@code kind}? */
    static boolean inRoomX(double x, int kind) { return x >= x0(kind) - 0.5 && x < x1(kind) + 1; }

    // ------------------------------------------------------------------ Ravager's Temple: waves
    /** Mobs per wave (MCC 32 POV: skeletons, vindicators, pillagers, a zombie villager, the ravager last). */
    static final int RAVAGER_WAVES = 3;

    // ------------------------------------------------------------------ Wild West (1-1-1-1)
    /** Four spruce booths at the west end (x0 .. x0+4), walls at z 8 / 16 / 24, spruce-fence railing at x0+4. */
    static final int[] WEST_BAND_C = {4, 12, 20, 27};
    static final int[] WEST_BOOTH_WALL_Z = {8, 16, 24};
    static final int WEST_RAIL_X = 4, WEST_FACADE_X = 24, WEST_TARGETS = 16;
    /** 16 targets shared by the team (any booth may hit any target): 8 on the saloon front, 8 on posts in the street. */
    static int[][] westTargets() {
        int x = x0(R_WEST);
        int f = x + WEST_FACADE_X;
        return new int[][]{
                {f, 66, 4}, {f, 70, 7}, {f, 73, 12}, {f, 66, 10}, {f, 70, 20}, {f, 73, 19}, {f, 66, 25}, {f, 70, 27},
                {x + 9, 65, 5}, {x + 12, 66, 13}, {x + 10, 65, 22}, {x + 15, 65, 28}, {x + 17, 67, 9}, {x + 19, 65, 17},
                {x + 16, 66, 24}, {x + 21, 65, 3}};
    }
    /** Terracotta street hills {x offset, z, height}; the street targets stand on top of some of them. */
    static final int[][] WEST_HILLS = {{9, 5, 1}, {12, 13, 2}, {10, 22, 1}, {15, 28, 1}, {17, 9, 3}, {19, 17, 1}, {16, 24, 2},
            {21, 3, 1}, {7, 15, 1}, {13, 19, 1}, {20, 25, 1}, {14, 3, 2}};
    /** Blind spots (wiki: "some targets are in a blind spot ... the other players must shoot instead"): terracotta mesa ridges
     *  continue the booth walls into the street (x0+5..x0+11 at the booth-wall z, 4 then 3 high), and the saloon front has
     *  porch side walls {z} (x0+19..x0+23, up to y 74) that cut it into bays. Checked with a ray-cast of the 4 booths: each
     *  booth sees 6-8 of the 16 targets, 8 targets are visible from one booth only, every target from at least one
     *  (GR_MCC_REPLICA.md). Teams below mcc.assist-below-players get no rails and can walk around them. */
    static final int WEST_RIDGE_X0 = 5, WEST_RIDGE_X1 = 11;
    static final int[] WEST_PORCH_Z = {6, 11, 13, 18, 22, 26};
    static final int WEST_PORCH_X0 = 19, WEST_PORCH_TOP = 74;

    // ------------------------------------------------------------------ Sewer
    /** Channel x0+5 .. x0+26, z 8..23 (walls at z 7 / 24), water y 59..61. Stepping stones (barriers) at y 63. */
    static final int SEWER_CH_X0 = 5, SEWER_CH_X1 = 26, SEWER_CH_Z0 = 8, SEWER_CH_Z1 = 23, SEWER_STONE_Y = 63;
    /** Glass hint deck over the channel at this y: red glass directly above every stone (MCC: "blue_stained_glass" + red).
     *  An opaque stone-brick ceiling ({@link #SEWER_CEIL_Y}) separates it from the channel, so the path can only be read from
     *  the deck (wiki: "someone must communicate the direction to the crosser(s) using the path shown on the upper part"). */
    static final int SEWER_DECK_Y = 68, SEWER_CEIL_Y = 67;
    /** Stones are on columns x0 + 6, 8, .. 26 (11), rows z 11..20 (clear of the wall pipes). */
    static final int SEWER_COLS = 11, SEWER_Z_MIN = 11, SEWER_Z_MAX = 20;
    /** Exit pad (lime, "Players Required: N") on the far ledge. */
    static final int SEWER_PAD_X0 = 28, SEWER_PAD_X1 = 30, SEWER_PAD_Z0 = 12, SEWER_PAD_Z1 = 19;
    /** Wall pipes {x offset, side(0 = z 7 wall, 1 = z 24 wall), colour}. */
    static final int[][] SEWER_PIPES = {{7, 0, 0}, {10, 1, 1}, {12, 0, 2}, {15, 1, 0}, {17, 0, 1}, {20, 1, 2}, {22, 0, 0}, {24, 1, 1},
            {8, 1, 2}, {19, 0, 2}};
    static final Material[] SEWER_PIPE_COL = {Material.ORANGE_CONCRETE, Material.LIME_CONCRETE, Material.BLUE_CONCRETE};

    // ------------------------------------------------------------------ Saw Mill
    /** Buttons: pillar (x offset, z, base y); the button sits on the north face (z - 1). Colours lime, pink, blue, red. */
    static final int[][] SAW_BUTTONS = {{6, 21, 67}, {12, 12, 64}, {20, 21, 64}, {25, 12, 64}};
    static final Material[] SAW_COL = {Material.LIME_CONCRETE, Material.PINK_CONCRETE, Material.BLUE_CONCRETE, Material.RED_CONCRETE};
    static final String[] SAW_COL_NAME = {"§aLime", "§dPink", "§9Blue", "§cRed"};
    /** Gold track: from x0 + SAW_START over SAW_TRACK_LEN blocks into the tube; mcc.rooms.sawmill.steps presses (default 12). */
    static final int SAW_TRACK_Z0 = 15, SAW_TRACK_Z1 = 16, SAW_STEPS = 12, SAW_TRACK_LEN = 24, SAW_START = 2;

    // ------------------------------------------------------------------ Stone Pyramid
    /** Stepped pyramid base x0+7..x0+23, z 7..23, six 1-high tiers (top floor block y 69); a stone pillar at (15, 15) with
     *  a spiral of pistons (y 70..79) that only extend while the matching pressure plate is held; chest with the key on top. */
    static final int PYR_CX = 15, PYR_CZ = 15, PYR_PISTON_Y0 = 70, PYR_PISTONS = 10;
    static final int PYR_CHEST_X = 15, PYR_CHEST_Y = 80, PYR_CHEST_Z = 15;
    /** Oak pressure plates {x offset, z}: plate i extends the pistons with index % 3 == i (and retracts the other groups). */
    static final int[][] PYR_PLATES = {{3, 4}, {3, 27}, {27, 27}};
    static final String[] PYR_PLATE_NAME = {"Left", "Right", "Far"};

    // ------------------------------------------------------------------ Search the House
    /** Five framed slots with a hopper under each, on the red wall (z = 1) at x0 + 1 .. x0 + 9. */
    static final int HOUSE_PANEL_X = 1;
    static int houseSlotX(int i) { return HOUSE_PANEL_X + 2 * i; }
    /** Pool of required items: the first five are MCC 34's (frames in the footage); every game picks 5 of them
     *  (mcc.rooms.house.shuffle). Props must be broken with the right tool: axe for wood and plants, pickaxe for the rest. */
    static final Material[] HOUSE_POOL = {Material.LANTERN, Material.EMERALD_BLOCK, Material.MANGROVE_PROPAGULE, Material.OAK_DOOR,
            Material.DISPENSER, Material.CRAFTING_TABLE, Material.JACK_O_LANTERN, Material.CHISELED_BOOKSHELF, Material.LODESTONE,
            Material.GOLD_BLOCK};
    static final String[] HOUSE_POOL_NAME = {"Lantern", "Block of Emerald", "Mangrove Propagule", "Oak Door", "Dispenser",
            "Crafting Table", "Jack o'Lantern", "Chiseled Bookshelf", "Lodestone", "Block of Gold"};
    /** Lookalikes of each pool item (decoys). */
    static final Material[][] HOUSE_LOOK = {
            {Material.SOUL_LANTERN, Material.SOUL_LANTERN}, {Material.SLIME_BLOCK, Material.MOSS_BLOCK},
            {Material.OAK_SAPLING, Material.AZALEA}, {Material.SPRUCE_DOOR, Material.BIRCH_DOOR},
            {Material.DROPPER, Material.OBSERVER, Material.FURNACE}, {Material.FLETCHING_TABLE, Material.CARTOGRAPHY_TABLE},
            {Material.CARVED_PUMPKIN, Material.PUMPKIN}, {Material.LECTERN, Material.LOOM},
            {Material.CHISELED_STONE_BRICKS, Material.CHISELED_POLISHED_BLACKSTONE}, {Material.RAW_GOLD_BLOCK, Material.HONEYCOMB_BLOCK}};
    /** The MCC 34 layout (shuffle off): the 5 required props, then 12 decoys, in {@link #HOUSE_SPOTS} order. */
    static final Material[] HOUSE_DECOY = {Material.SOUL_LANTERN, Material.SLIME_BLOCK, Material.OAK_SAPLING, Material.SPRUCE_DOOR,
            Material.DROPPER, Material.OBSERVER, Material.SOUL_LANTERN, Material.MOSS_BLOCK, Material.AZALEA, Material.BIRCH_DOOR,
            Material.DROPPER, Material.FURNACE};
    /** Every prop spot {x offset, y, z}; all of them hold a prop every game (5 required + decoys). The first 5 are MCC 34's
     *  required spots, the next 12 its decoy spots. Doors only go on floor spots (y 64). */
    static final int[][] HOUSE_SPOTS = {
            {22, 66, 4}, {14, 66, 28}, {27, 65, 13}, {19, 64, 22}, {28, 64, 27},
            {4, 66, 28}, {24, 66, 4}, {7, 65, 22}, {13, 64, 16}, {25, 64, 27}, {22, 64, 27}, {16, 66, 9}, {9, 66, 28}, {27, 65, 17},
            {19, 64, 9}, {28, 64, 23}, {16, 66, 2},
            {3, 66, 19}, {4, 64, 26}, {8, 64, 12}, {17, 64, 15}, {14, 65, 21}, {18, 64, 5}, {12, 64, 10}, {23, 64, 8}, {27, 65, 4},
            {29, 67, 8}, {30, 65, 16}, {24, 65, 29}, {23, 64, 20}, {6, 64, 8}};

    /** Search the House tool rule: axe for wood and plants, pickaxe for stone and metal. */
    static boolean houseAxe(Material m) {
        return org.bukkit.Tag.MINEABLE_AXE.isTagged(m) || org.bukkit.Tag.SAPLINGS.isTagged(m) || m == Material.MANGROVE_PROPAGULE;
    }

    // ------------------------------------------------------------------ Temple of BOOM!
    static final int[][] LAVA = {{12, 8}, {20, 22}, {8, 23}};
    /** Creeper spawn points {x offset, z} (mcc.rooms.boom: creepers-base + creepers-per-player x N, cycled when more). */
    static final int[][] BOOM_SPAWN = {{18, 9}, {22, 16}, {18, 28}, {9, 15}, {23, 28}, {12, 20}, {25, 5}, {28, 21}, {15, 4}, {4, 27},
            {5, 10}, {17, 15}, {29, 12}, {24, 25}};

    // ------------------------------------------------------------------ Townhouse Slide
    /** Facade front at z 25 (building z 26..30) up to y 86; hanging targets at z 25. Top deck y 81 (stand 82) over z 1..9;
     *  honey shafts (2 x 2, x0 + SHAFTS[i] .. +1, z 8..9) down to the courtyard; glass lift tubes {x offset, z} (2 x 2,
     *  x .. x+1, z 11..12) in front of the purple wall carry players back up to the deck. */
    static final int TOWN_FACADE_Z = 26, TOWN_DECK_Y = 81;
    static final int[] TOWN_SHAFTS = {5, 10, 15, 20, 24};
    static final int[][] TOWN_LIFTS = {{1, 11}, {28, 11}};
    /** A shot counts only when the shooter was inside a honey shaft (lane-local z from .. to, y at least) when it was fired. */
    static final double TOWN_SHAFT_Z0 = 8, TOWN_SHAFT_Z1 = 10.9, TOWN_SHAFT_MIN_Y = 65.5;
    static int[][] townTargets() {
        int x = x0(R_TOWN), z = TOWN_FACADE_Z - 1;
        return new int[][]{{x + 4, 67, z}, {x + 11, 70, z}, {x + 18, 67, z}, {x + 26, 71, z}, {x + 7, 74, z}, {x + 15, 76, z},
                {x + 22, 74, z}, {x + 3, 79, z}, {x + 12, 81, z}, {x + 19, 80, z}, {x + 27, 78, z}, {x + 9, 84, z}};
    }

    // ------------------------------------------------------------------ Weave (sprint)
    /** Six coloured wool chevrons over water {start x, top y}: blue low, cyan high, lime low, yellow high, orange low, red high. */
    static final int[][] WEAVE = {{286, 63}, {292, 65}, {299, 63}, {305, 65}, {312, 63}, {318, 65}};
    static final Material[] WEAVE_COL = {Material.BLUE_WOOL, Material.CYAN_WOOL, Material.LIME_WOOL, Material.YELLOW_WOOL,
            Material.ORANGE_WOOL, Material.RED_WOOL};
    static final int WEAVE_DEPTH = 4, WEAVE_POOL_X0 = 285, WEAVE_POOL_X1 = 323;
    /** Chevron offset: the arrow points +x, the wings trail back. */
    static int weaveShift(int z) { return -Math.abs(2 * z - 31) / 6; }
}
