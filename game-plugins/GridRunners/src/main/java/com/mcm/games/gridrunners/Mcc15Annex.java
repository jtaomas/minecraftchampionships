package com.mcm.games.gridrunners;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Switch;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * The five extra challenge rooms (stages 4..8) of every lane. They are ORIGINAL designs in the style of the real
 * course (not copies of any MCC room) and are built by code, never pasted from a file, into the only empty band of each
 * lane's 128-block slot: lane-local z 4293..4324, x 2159..2319 (the map scenery starts at z 4325). Room k (kind 4..8)
 * spans x annexX0(k) .. +30 with a shared wall column every 32 blocks; floor top y 63 (players stand at y 64), ceiling y 80.
 *
 * <p>Version 2 (2026-12-01, owner feedback "the annex rooms are confusing / made for one person"): sealed shooting
 * booths (1-1-1-1), colour-coded bridge plates (2-2), numbered lamps, a Code Wall split into a READERS side and a
 * PRESSERS side with numbered code slots, progress lamps and four big colour buttons, a framed keypad with progress lamps.
 *
 * <p>Building is a one-time job per lane and version: a lane is "built" when its floor corners are smooth stone AND the
 * version block above the ceiling corner ({@link #VERSION_BLOCK}) is there. An older version of our own annex is cleared
 * and rebuilt automatically; a footprint that holds anything else is refused (the lane then plays without the annex).
 * Runs through a {@link TickBuilder} (20 ms per tick).
 */
final class Mcc15Annex {
    static final int VERSION = 2;
    /** Block at (2159, 81, 4293) of a lane that marks annex version {@link #VERSION}; bump both together. */
    static final Material VERSION_BLOCK = Material.EMERALD_BLOCK;
    static final int MARK_X = 2159, MARK_Y = 81, MARK_Z = 4293;

    // =============================================================== room 4: Target Booths (1-1-1-1)
    /** Four sealed booths at the west end (x 2160..2163), one long range per booth, divided by full-height walls. */
    static final int BOOTHS = 4;
    static final int[][] BOOTH_Z = {{4294, 4299}, {4301, 4306}, {4308, 4315}, {4317, 4323}};
    /** Aim centre of each booth's range (window centre, lamp, label). */
    static final int[] BOOTH_C = {4297, 4303, 4312, 4320};
    static final int[] DIVIDER_Z = {4300, 4307, 4316};
    static final int BOOTH_X0 = 2160, BOOTH_X1 = 2163, BOOTH_FRONT_X = 2164, DIVIDER_X1 = 2186, TARGET_X = 2190;
    /** 12 targets: booth b owns TARGETS[3b .. 3b+2], all on the far wall of its own range. */
    static final int[][] TARGETS = new int[12][];
    static {
        for (int b = 0; b < BOOTHS; b++) {
            int c = BOOTH_C[b];
            TARGETS[b * 3] = new int[]{TARGET_X, 65, c - 2};
            TARGETS[b * 3 + 1] = new int[]{TARGET_X, 68, c};
            TARGETS[b * 3 + 2] = new int[]{TARGET_X, 65, c + 2};
        }
    }

    // =============================================================== room 5: Hold the Bridge (2-2)
    /** Plates (x, z). ORANGE plates (west ledge W, island west edge IW) hold the orange bridge; BLUE plates (island east
     *  edge IE, east ledge E) hold the blue bridge. Island x 2207..2208, z 4306..4311; bridges 2 wide (z 4308..4309). */
    static final int[][] W_PLATES = {{2196, 4300}, {2196, 4317}}, IW_PLATES = {{2207, 4306}, {2207, 4311}},
            IE_PLATES = {{2208, 4306}, {2208, 4311}}, E_PLATES = {{2216, 4300}, {2216, 4317}};
    static final int CHASM_X0 = 2200, CHASM_X1 = 2214, ISLAND_X0 = 2207, ISLAND_X1 = 2208, ISLAND_Z0 = 4306, ISLAND_Z1 = 4311;
    static final int BRIDGE1_X0 = 2200, BRIDGE1_X1 = 2206, BRIDGE2_X0 = 2209, BRIDGE2_X1 = 2214;
    static final int PAD_X0 = 2219, PAD_X1 = 2222, PAD_Z0 = 4307, PAD_Z1 = 4310;
    static final Material BRIDGE1_GLASS = Material.ORANGE_STAINED_GLASS, BRIDGE2_GLASS = Material.LIGHT_BLUE_STAINED_GLASS;

    // =============================================================== room 6: Beacon Climb
    /** 3x3 pillars {x0, z0, top block y}; the lamp is the centre block of the top. Pillar i is i+1 blocks high. */
    static final int[][] CLIMB = new int[6][];
    static {
        for (int i = 0; i < 6; i++) {
            double a = Math.toRadians(180 + i * 30);
            int cx = (int) Math.round(2239 + 8 * Math.cos(a)), cz = (int) Math.round(4309 + 8 * Math.sin(a));
            CLIMB[i] = new int[]{cx - 1, cz - 1, 64 + i};
        }
    }

    // =============================================================== room 7: Code Wall (2-2: readers / pressers)
    /** Partition (2 thick, full height) between the READERS side (west, x 2256..2269) and the PRESSERS side (east). */
    static final int CODE_PART_X0 = 2270, CODE_PART_X1 = 2271;
    /** Up to 5 code slots: 3x3 colour block centred on z SLOT_Z[i], y 66..68 on the readers' face (x 2270). */
    static final int[] SLOT_Z = {4297, 4303, 4309, 4315, 4321};
    static final int SLOT_Y0 = 66, READER_LAMP_Y = 65, PRESSER_LAMP_Y = 65, PRESSER_MIRROR_Y0 = 67;
    /** Doorway in the partition opened when the room is cleared (between slots 3 and 4). */
    static final int CODE_GAP_Z0 = 4312, CODE_GAP_Z1 = 4313;
    /** Colour buttons on the south wall of the pressers' side: panel centre x, button at (x, 65, 4323) facing north. */
    static final int[] CODE_BUTTON_X = {2273, 2277, 2281, 2285};
    static final Material[] CODE_COLOURS = {Material.RED_CONCRETE, Material.BLUE_CONCRETE, Material.YELLOW_CONCRETE, Material.LIME_CONCRETE};
    static final String[] CODE_NAMES = {"§c§lRED", "§9§lBLUE", "§e§lYELLOW", "§a§lGREEN"};
    static final double[] PRESSER_SPAWN = {2274.5, 64.0, 4309.5};

    // =============================================================== room 8: Secret Digits (1-1-1-1)
    /** Keypad on the east wall (x 2319), buttons at x 2318; digit n = row-major from the top-left. */
    static final int[] KEY_Y = {69, 67, 65}, KEY_Z = {4305, 4309, 4313};
    /** Progress lamps above the keypad (x 2319, y 72), one per digit. */
    static final int[] DIGIT_LAMP_Z = {4304, 4307, 4311, 4314};
    static final int DIGIT_LAMP_Y = 72;

    private final Plugin plugin;
    private TickBuilder builder;
    private boolean running;
    private final List<Runnable> waiting = new ArrayList<>();
    private final Set<Integer> failed = new HashSet<>();

    Mcc15Annex(Plugin plugin) {
        this.plugin = plugin;
    }

    boolean busy() { return running; }

    boolean failed(int lane) { return failed.contains(lane); }

    private static boolean shell(World w, int lane) {
        int dz = lane * Mcc15Course.LANE_DZ;
        return w.getBlockAt(2160, 62, 4294 + dz).getType() == Material.SMOOTH_STONE
                && w.getBlockAt(2318, 62, 4323 + dz).getType() == Material.SMOOTH_STONE;
    }

    /** True if lane's annex of THIS version is there (floor corners + version block). */
    boolean built(World w, int lane) {
        int dz = lane * Mcc15Course.LANE_DZ;
        return shell(w, lane) && w.getBlockAt(MARK_X, MARK_Y, MARK_Z + dz).getType() == VERSION_BLOCK;
    }

    private File marker() { return new File(plugin.getDataFolder(), "annex.version"); }

    void cancel() {
        if (builder != null) builder.cancel();
        running = false;
        waiting.clear();
    }

    /** Builds the annex of lanes 0..lanes-1 that is missing or outdated; {@code done(true)} when every one of them exists afterwards. */
    void ensure(World w, int lanes, Consumer<Boolean> done) {
        if (running) { waiting.add(() -> ensure(w, lanes, done)); return; }
        List<Integer> need = new ArrayList<>();
        for (int l = 0; l < lanes; l++) if (!built(w, l)) need.add(l);
        if (need.isEmpty()) { done.accept(true); return; }
        running = true;
        failed.clear();
        long t0 = System.currentTimeMillis();
        int[] blocks = {0};
        builder = new TickBuilder(plugin, "gr15-annex", 20);
        for (int lane : need) addLane(w, lane, blocks);
        builder.start(() -> {
            running = false;
            boolean ok = failed.isEmpty();
            if (ok) {
                try { plugin.getDataFolder().mkdirs(); Files.writeString(marker().toPath(), Integer.toString(VERSION)); }
                catch (Exception e) { plugin.getLogger().warning("[GR15] could not write annex.version: " + e); }
            }
            plugin.getLogger().info("[GR15] annex v" + VERSION + " built (" + need.size() + " lanes, " + blocks[0] + " blocks, "
                    + (System.currentTimeMillis() - t0) / 1000 + " s)" + (ok ? "" : ", lanes failed: " + failed));
            for (int l : need) if (!built(w, l)) ok = false;
            done.accept(ok);
            List<Runnable> w2 = new ArrayList<>(waiting);
            waiting.clear();
            for (Runnable r : w2) r.run();
        }, false);
    }

    private void addLane(World w, int lane, int[] blocks) {
        int dz = lane * Mcc15Course.LANE_DZ;
        List<CompletableFuture<?>> loads = new ArrayList<>();
        boolean[] ours = {false};
        builder.addStep(deadline -> {
            if (loads.isEmpty()) {
                for (int cx = 134; cx <= 145; cx++)
                    for (int cz = (4293 + dz) >> 4; cz <= (4324 + dz) >> 4; cz++) {
                        w.addPluginChunkTicket(cx, cz, plugin);
                        loads.add(w.getChunkAtAsync(cx, cz, true));
                    }
            }
            for (CompletableFuture<?> f : loads) if (!f.isDone()) return false;
            return true;
        });
        builder.add(() -> {
            ours[0] = shell(w, lane);   // an older version of our own annex: clear and rebuild without the scan
            if (ours[0]) return;
            for (int x = 2159; x <= 2320; x += 8)
                for (int z = 4293; z <= 4324; z += 7)
                    for (int y = 55; y <= 82; y += 3) {
                        Material m = w.getBlockAt(x, y, z + dz).getType();
                        if (m != Material.AIR && m != Material.VOID_AIR && m != Material.CAVE_AIR && !ours(m)) {
                            plugin.getLogger().warning("[GR15] annex footprint lane " + lane + " not empty at " + x + "," + y + "," + (z + dz) + " (" + m + "); lane skipped");
                            failed.add(lane);
                            return;
                        }
                    }
        });
        // clear the whole strip first (shared wall columns: every room must be cleared before any is built)
        for (int x = 2159; x <= 2319; x += 4) {
            final int fx = x;
            builder.add(() -> { if (!failed.contains(lane)) blocks[0] += clear(w, fx, Math.min(fx + 3, 2319), dz); });
        }
        for (int i = 0; i < 5; i++) {
            final int kind = 4 + i;
            builder.add(() -> { if (!failed.contains(lane)) blocks[0] += floor(w, kind, dz); });
            builder.add(() -> { if (!failed.contains(lane)) blocks[0] += walls(w, kind, dz); });
            builder.add(() -> { if (!failed.contains(lane)) blocks[0] += ceiling(w, kind, dz); });
            builder.add(() -> { if (!failed.contains(lane)) blocks[0] += decor(w, kind, dz); });
        }
        builder.add(() -> {
            if (!failed.contains(lane)) w.getBlockAt(MARK_X, MARK_Y, MARK_Z + dz).setType(VERSION_BLOCK, false);
            for (int cx = 134; cx <= 145; cx++)
                for (int cz = (4293 + dz) >> 4; cz <= (4324 + dz) >> 4; cz++) w.removePluginChunkTicket(cx, cz, plugin);
            plugin.getLogger().info("[GR15] annex build lane " + (lane + 1) + (failed.contains(lane) ? " FAILED" : " done"));
        });
    }

    // ------------------------------------------------------------------ geometry

    /** Materials this class places (an interrupted earlier build may have left some). */
    private static boolean ours(Material m) {
        String n = m.name();
        return m == Material.SMOOTH_STONE || m == Material.QUARTZ_BLOCK || m == Material.SEA_LANTERN || n.endsWith("_CONCRETE")
                || m == Material.TARGET || n.endsWith("_STAINED_GLASS") || m == Material.LIGHT_WEIGHTED_PRESSURE_PLATE
                || m == Material.QUARTZ_PILLAR || m == Material.SMOOTH_QUARTZ || m == Material.REDSTONE_LAMP
                || m == Material.STONE_BUTTON || m == Material.POLISHED_BLACKSTONE_BUTTON || m == Material.GLOWSTONE
                || m == VERSION_BLOCK || m == Material.IRON_BLOCK || m == Material.NETHERITE_BLOCK;
    }

    private static int set(World w, int x, int y, int z, Material m) {
        w.getBlockAt(x, y, z).setType(m, false);
        return 1;
    }

    private static int clear(World w, int x0, int x1, int dz) {
        int n = 0;
        for (int x = x0; x <= x1; x++)
            for (int z = Mcc15Course.ANNEX_Z0; z <= Mcc15Course.ANNEX_Z1; z++)
                for (int y = 62; y <= 81; y++) {
                    var b = w.getBlockAt(x, y, z + dz);
                    if (!b.getType().isAir()) { b.setType(Material.AIR, false); n++; }
                }
        return n;
    }

    private static boolean chasm(int kind, int x, int z) {
        if (kind != Mcc15Course.ROOM_BRIDGE || x < CHASM_X0 || x > CHASM_X1) return false;
        return !(x >= ISLAND_X0 && x <= ISLAND_X1 && z >= ISLAND_Z0 && z <= ISLAND_Z1);
    }

    private static int floor(World w, int kind, int dz) {
        int xa = Mcc15Course.annexX0(kind) - 1, xb = Mcc15Course.annexDoorX(kind), n = 0;
        for (int x = xa; x <= xb; x++)
            for (int z = Mcc15Course.ANNEX_Z0; z <= Mcc15Course.ANNEX_Z1; z++) {
                if (chasm(kind, x, z)) continue;
                n += set(w, x, 62, z + dz, Material.SMOOTH_STONE);
                boolean interior = x > xa && x < xb && z > Mcc15Course.ANNEX_Z0 && z < Mcc15Course.ANNEX_Z1;
                if (interior) n += set(w, x, 63, z + dz, ((x + z) & 1) == 0 ? Material.WHITE_CONCRETE : Material.LIGHT_GRAY_CONCRETE);
            }
        return n;
    }

    static Material accent(int kind) {
        return switch (kind) {
            case Mcc15Course.ROOM_TARGETS -> Material.ORANGE_CONCRETE;
            case Mcc15Course.ROOM_BRIDGE -> Material.LIGHT_BLUE_CONCRETE;
            case Mcc15Course.ROOM_CLIMB -> Material.LIME_CONCRETE;
            case Mcc15Course.ROOM_CODE -> Material.PURPLE_CONCRETE;
            default -> Material.YELLOW_CONCRETE;
        };
    }

    private static int walls(World w, int kind, int dz) {
        int xa = Mcc15Course.annexX0(kind) - 1, xb = Mcc15Course.annexDoorX(kind), n = 0;
        Material acc = accent(kind);
        for (int y = 63; y <= 79; y++) {
            Material m = y == 64 || y == 79 ? acc : Material.QUARTZ_BLOCK;
            for (int x = xa; x <= xb; x++) {
                n += set(w, x, y, Mcc15Course.ANNEX_Z0 + dz, m);
                n += set(w, x, y, Mcc15Course.ANNEX_Z1 + dz, m);
            }
            for (int z = Mcc15Course.ANNEX_Z0 + 1; z < Mcc15Course.ANNEX_Z1; z++) {
                n += set(w, xa, y, z + dz, m);
                n += set(w, xb, y, z + dz, m);
            }
        }
        return n;
    }

    private static int ceiling(World w, int kind, int dz) {
        int xa = Mcc15Course.annexX0(kind) - 1, xb = Mcc15Course.annexDoorX(kind), n = 0;
        for (int x = xa; x <= xb; x++)
            for (int z = Mcc15Course.ANNEX_Z0; z <= Mcc15Course.ANNEX_Z1; z++) {
                boolean lamp = (x - xa) % 6 == 3 && (z - Mcc15Course.ANNEX_Z0) % 6 == 3;
                n += set(w, x, 80, z + dz, lamp ? Material.SEA_LANTERN : Material.WHITE_CONCRETE);
            }
        return n;
    }

    static Switch button(Material type, BlockFace facing) {
        Switch s = (Switch) type.createBlockData();
        s.setFace(Switch.Face.WALL);
        s.setFacing(facing);
        return s;
    }

    static Switch button(BlockFace facing) { return button(Material.STONE_BUTTON, facing); }

    /** Room-specific static decor (the dynamic parts are set by Mcc15Rooms.reset each time a team enters). */
    private static int decor(World w, int kind, int dz) {
        int n = 0;
        switch (kind) {
            case Mcc15Course.ROOM_TARGETS -> {
                // full-height dividers: each booth sees only its own range
                for (int dzz : DIVIDER_Z)
                    for (int x = BOOTH_X0; x <= DIVIDER_X1; x++)
                        for (int y = 64; y <= 79; y++) n += set(w, x, y, dzz + dz, Material.QUARTZ_BLOCK);
                for (int b = 0; b < BOOTHS; b++) {
                    // booth floor colour, the "next booth" button on the back wall, a frame around the range end
                    for (int x = BOOTH_X0; x <= BOOTH_X1; x++)
                        for (int z = BOOTH_Z[b][0]; z <= BOOTH_Z[b][1]; z++) n += set(w, x, 63, z + dz, Material.ORANGE_CONCRETE);
                    w.getBlockAt(BOOTH_X0, 65, BOOTH_C[b] + dz).setBlockData(button(Material.POLISHED_BLACKSTONE_BUTTON, BlockFace.EAST), false);
                    n++;
                }
                for (int[] t : TARGETS) n += set(w, t[0], t[1], t[2] + dz, Material.TARGET);
            }
            case Mcc15Course.ROOM_BRIDGE -> {
                for (int[] p : W_PLATES) n += plate(w, p, dz, Material.ORANGE_CONCRETE);
                for (int[] p : IW_PLATES) n += plate(w, p, dz, Material.ORANGE_CONCRETE);
                for (int[] p : IE_PLATES) n += plate(w, p, dz, Material.LIGHT_BLUE_CONCRETE);
                for (int[] p : E_PLATES) n += plate(w, p, dz, Material.LIGHT_BLUE_CONCRETE);
                // bridge abutments in the bridge colour
                for (int z = Mcc15Course.ANNEX_DOOR_Z0; z <= Mcc15Course.ANNEX_DOOR_Z1; z++) {
                    n += set(w, BRIDGE1_X0 - 1, 63, z + dz, Material.ORANGE_CONCRETE);
                    n += set(w, ISLAND_X0, 63, z + dz, Material.ORANGE_CONCRETE);
                    n += set(w, ISLAND_X1, 63, z + dz, Material.LIGHT_BLUE_CONCRETE);
                    n += set(w, BRIDGE2_X1 + 1, 63, z + dz, Material.LIGHT_BLUE_CONCRETE);
                }
                for (int x = PAD_X0; x <= PAD_X1; x++)
                    for (int z = PAD_Z0; z <= PAD_Z1; z++) n += set(w, x, 63, z + dz, Material.LIME_CONCRETE);
            }
            case Mcc15Course.ROOM_CLIMB -> {
                for (int[] c : CLIMB)
                    for (int x = c[0]; x < c[0] + 3; x++)
                        for (int z = c[1]; z < c[1] + 3; z++)
                            for (int y = 64; y <= c[2]; y++) n += set(w, x, y, z + dz, y == c[2] ? Material.SMOOTH_QUARTZ : Material.QUARTZ_PILLAR);
                for (int[] c : CLIMB) n += set(w, c[0] + 1, c[2], c[1] + 1 + dz, Material.REDSTONE_LAMP);
            }
            case Mcc15Course.ROOM_CODE -> {
                for (int x = CODE_PART_X0; x <= CODE_PART_X1; x++)
                    for (int z = Mcc15Course.ANNEX_Z0 + 1; z < Mcc15Course.ANNEX_Z1; z++)
                        for (int y = 64; y <= 79; y++) n += set(w, x, y, z + dz, y == 79 ? Material.PURPLE_CONCRETE : Material.QUARTZ_BLOCK);
                // readers' side floor purple, pressers' side floor magenta checker (who is where is obvious)
                for (int x = 2256; x <= 2269; x++)
                    for (int z = 4294; z <= 4323; z++) if (((x + z) & 1) == 0) n += set(w, x, 63, z + dz, Material.PURPLE_CONCRETE);
                for (int x = 2272; x <= 2286; x++)
                    for (int z = 4294; z <= 4323; z++) if (((x + z) & 1) == 0) n += set(w, x, 63, z + dz, Material.MAGENTA_CONCRETE);
                for (int j = 0; j < 4; j++) {
                    int bx = CODE_BUTTON_X[j];
                    for (int x = bx - 1; x <= bx + 1; x++)
                        for (int y = 64; y <= 66; y++) n += set(w, x, y, Mcc15Course.ANNEX_Z1 + dz, CODE_COLOURS[j]);
                    w.getBlockAt(bx, 65, Mcc15Course.ANNEX_Z1 - 1 + dz).setBlockData(button(BlockFace.NORTH), false);
                    n++;
                }
            }
            case Mcc15Course.ROOM_DIGITS -> {
                for (int z = 4302; z <= 4316; z++)
                    for (int y = 63; y <= 73; y++) n += set(w, 2319, y, z + dz, Material.BLACK_CONCRETE);
                for (int r = 0; r < 3; r++)
                    for (int c = 0; c < 3; c++) {
                        n += set(w, 2319, KEY_Y[r], KEY_Z[c] + dz, Material.YELLOW_CONCRETE);
                        w.getBlockAt(2318, KEY_Y[r], KEY_Z[c] + dz).setBlockData(button(BlockFace.WEST), false);
                        n++;
                    }
                for (int z : DIGIT_LAMP_Z) n += set(w, 2319, DIGIT_LAMP_Y, z + dz, Material.REDSTONE_LAMP);
            }
            default -> { }
        }
        return n;
    }

    private static int plate(World w, int[] p, int dz, Material under) {
        w.getBlockAt(p[0], 63, p[1] + dz).setType(under, false);
        w.getBlockAt(p[0], 64, p[1] + dz).setType(Material.LIGHT_WEIGHTED_PRESSURE_PLATE, false);
        return 2;
    }
}
