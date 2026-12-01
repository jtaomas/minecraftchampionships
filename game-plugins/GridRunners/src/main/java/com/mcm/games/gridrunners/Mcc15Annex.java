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
 * spans x annexX0(k) .. +30 with a shared wall column every 32 blocks; floor top y 64, ceiling y 80.
 *
 * <p>Building is a one-time job (marker file {@code annex.version} in the plugin folder + a sampled block test): it runs
 * through a {@link TickBuilder} (20 ms per tick), scans the footprint first and refuses to build over anything that is
 * not air (unless this very plugin built an older version).
 */
final class Mcc15Annex {
    static final int VERSION = 1;

    // ---- lane-local coordinates shared with Mcc15Rooms
    /** Room 4, shooting lanes: lane centres (z); each lane has 3 targets on the east wall (x 2190). */
    static final int[] TARGET_LANE_Z = {4297, 4303, 4314, 4320};
    static final int[] DIVIDER_Z = {4300, 4306, 4311, 4317};
    static final int[][] TARGETS = new int[12][];
    static {
        for (int l = 0; l < 4; l++) {
            int c = TARGET_LANE_Z[l];
            TARGETS[l * 3] = new int[]{2190, 65, c - 2};
            TARGETS[l * 3 + 1] = new int[]{2190, 67, c};
            TARGETS[l * 3 + 2] = new int[]{2190, 65, c + 2};
        }
    }
    /** Room 5: plates (x, z), chasm and bridges. Island x 2207..2208, z 4306..4311; bridges are 2 wide (z 4308..4309). */
    /** Every bridge has a plate pair at BOTH ends (holding either end keeps it up), so the team can leapfrog across. */
    static final int[][] W_PLATES = {{2196, 4300}, {2196, 4317}}, IW_PLATES = {{2207, 4306}, {2207, 4311}},
            IE_PLATES = {{2208, 4306}, {2208, 4311}}, E_PLATES = {{2216, 4300}, {2216, 4317}};
    static final int CHASM_X0 = 2200, CHASM_X1 = 2214, ISLAND_X0 = 2207, ISLAND_X1 = 2208, ISLAND_Z0 = 4306, ISLAND_Z1 = 4311;
    static final int BRIDGE1_X0 = 2200, BRIDGE1_X1 = 2206, BRIDGE2_X0 = 2209, BRIDGE2_X1 = 2214;
    static final int PAD_X0 = 2219, PAD_X1 = 2222, PAD_Z0 = 4307, PAD_Z1 = 4310;
    /** Room 6: 3x3 pillars {x0, z0, top block y}; the lamp is the centre block of the top. */
    static final int[][] CLIMB = new int[6][];
    static {
        for (int i = 0; i < 6; i++) {
            double a = Math.toRadians(180 + i * 30);
            int cx = (int) Math.round(2239 + 8 * Math.cos(a)), cz = (int) Math.round(4309 + 8 * Math.sin(a));
            CLIMB[i] = new int[]{cx - 1, cz - 1, 64 + i};
        }
    }
    /** Room 7: colour blocks (south wall z 4324, button one block in front) and display cells on both walls. */
    static final int[] CODE_BUTTON_X = {2266, 2271, 2276, 2281};
    static final Material[] CODE_COLOURS = {Material.RED_CONCRETE, Material.BLUE_CONCRETE, Material.YELLOW_CONCRETE, Material.LIME_CONCRETE};
    static final String[] CODE_NAMES = {"§cRed", "§9Blue", "§eYellow", "§aGreen"};
    static final int CODE_DISPLAY_X0 = 2266, CODE_DISPLAY_STEP = 3, CODE_DISPLAY_Y = 68, CODE_WALL_Z = 4309;
    /** Room 8: keypad on the east wall col (x 2319), buttons at x 2318, digit n = row-major from the top-left. */
    static final int[] KEY_Y = {69, 67, 65}, KEY_Z = {4305, 4309, 4313};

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

    /** True if lane's annex shell is there (sampled: floor corner blocks). */
    boolean built(World w, int lane) {
        int dz = lane * Mcc15Course.LANE_DZ;
        return w.getBlockAt(2160, 62, 4294 + dz).getType() == Material.SMOOTH_STONE
                && w.getBlockAt(2318, 62, 4323 + dz).getType() == Material.SMOOTH_STONE;
    }

    private File marker() { return new File(plugin.getDataFolder(), "annex.version"); }

    private int markerVersion() {
        try { return Integer.parseInt(Files.readString(marker().toPath()).trim()); } catch (Exception e) { return 0; }
    }

    void cancel() {
        if (builder != null) builder.cancel();
        running = false;
        waiting.clear();
    }

    /** Builds the annex of lanes 0..lanes-1 that is missing; {@code done(true)} when every one of them exists afterwards. */
    void ensure(World w, int lanes, Consumer<Boolean> done) {
        if (running) { waiting.add(() -> ensure(w, lanes, done)); return; }
        List<Integer> need = new ArrayList<>();
        for (int l = 0; l < lanes; l++) if (!built(w, l)) need.add(l);
        if (need.isEmpty()) { done.accept(true); return; }
        int old = markerVersion();
        boolean mayOverwrite = old > 0 && old < VERSION;
        running = true;
        failed.clear();
        long t0 = System.currentTimeMillis();
        int[] blocks = {0};
        builder = new TickBuilder(plugin, "gr15-annex", 20);
        for (int lane : need) addLane(w, lane, mayOverwrite, blocks);
        builder.start(() -> {
            running = false;
            boolean ok = failed.isEmpty();
            if (ok) {
                try { plugin.getDataFolder().mkdirs(); Files.writeString(marker().toPath(), Integer.toString(VERSION)); }
                catch (Exception e) { plugin.getLogger().warning("[GR15] could not write annex.version: " + e); }
            }
            plugin.getLogger().info("[GR15] annex built (" + need.size() + " lanes, " + blocks[0] + " blocks, "
                    + (System.currentTimeMillis() - t0) / 1000 + " s)" + (ok ? "" : ", lanes failed: " + failed));
            for (int l : need) if (!built(w, l)) ok = false;
            done.accept(ok);
            List<Runnable> w2 = new ArrayList<>(waiting);
            waiting.clear();
            for (Runnable r : w2) r.run();
        }, false);
    }

    private void addLane(World w, int lane, boolean mayOverwrite, int[] blocks) {
        int dz = lane * Mcc15Course.LANE_DZ;
        List<CompletableFuture<?>> loads = new ArrayList<>();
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
            if (mayOverwrite) return;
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
        for (int i = 0; i < 5; i++) {
            final int kind = 4 + i;
            builder.add(() -> { if (!failed.contains(lane)) blocks[0] += floor(w, kind, dz); });
            builder.add(() -> { if (!failed.contains(lane)) blocks[0] += walls(w, kind, dz); });
            builder.add(() -> { if (!failed.contains(lane)) blocks[0] += ceiling(w, kind, dz); });
            builder.add(() -> { if (!failed.contains(lane)) blocks[0] += decor(w, kind, dz); });
        }
        builder.add(() -> {
            for (int cx = 134; cx <= 145; cx++)
                for (int cz = (4293 + dz) >> 4; cz <= (4324 + dz) >> 4; cz++) w.removePluginChunkTicket(cx, cz, plugin);
            plugin.getLogger().info("[GR15] annex build lane " + (lane + 1) + "/" + Mcc15Course.MAX_LANES + (failed.contains(lane) ? " FAILED" : " done"));
        });
    }

    // ------------------------------------------------------------------ geometry

    /** Materials this class places (an interrupted earlier build may have left some). */
    private static boolean ours(Material m) {
        return m == Material.SMOOTH_STONE || m == Material.QUARTZ_BLOCK || m == Material.SEA_LANTERN || m.name().endsWith("_CONCRETE")
                || m == Material.TARGET || m == Material.GRAY_STAINED_GLASS || m == Material.LIGHT_WEIGHTED_PRESSURE_PLATE
                || m == Material.QUARTZ_PILLAR || m == Material.SMOOTH_QUARTZ || m == Material.REDSTONE_LAMP;
    }

    private static int set(World w, int x, int y, int z, Material m) {
        w.getBlockAt(x, y, z).setType(m, false);
        return 1;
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

    private static Material accent(int kind) {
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

    static Switch button(BlockFace facing) {
        Switch s = (Switch) Material.STONE_BUTTON.createBlockData();
        s.setFace(Switch.Face.WALL);
        s.setFacing(facing);
        return s;
    }

    /** Room-specific static decor. */
    private static int decor(World w, int kind, int dz) {
        int n = 0;
        switch (kind) {
            case Mcc15Course.ROOM_TARGETS -> {
                for (int dzz : DIVIDER_Z)
                    for (int x = 2164; x <= 2188; x++)
                        for (int y = 64; y <= 66; y++) n += set(w, x, y, dzz + dz, Material.GRAY_STAINED_GLASS);
                for (int[] t : TARGETS) n += set(w, t[0], t[1], t[2] + dz, Material.TARGET);
            }
            case Mcc15Course.ROOM_BRIDGE -> {
                for (int[] p : W_PLATES) n += set(w, p[0], 64, p[1] + dz, Material.LIGHT_WEIGHTED_PRESSURE_PLATE);
                for (int[] p : IW_PLATES) n += set(w, p[0], 64, p[1] + dz, Material.LIGHT_WEIGHTED_PRESSURE_PLATE);
                for (int[] p : IE_PLATES) n += set(w, p[0], 64, p[1] + dz, Material.LIGHT_WEIGHTED_PRESSURE_PLATE);
                for (int[] p : E_PLATES) n += set(w, p[0], 64, p[1] + dz, Material.LIGHT_WEIGHTED_PRESSURE_PLATE);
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
                for (int x = 2260; x <= 2286; x++)
                    for (int y = 64; y <= 79; y++) n += set(w, x, y, CODE_WALL_Z + dz, Material.QUARTZ_BLOCK);
                for (int j = 0; j < 4; j++) {
                    int bx = CODE_BUTTON_X[j];
                    for (int x = bx - 1; x <= bx + 1; x++)
                        for (int y = 64; y <= 66; y++) n += set(w, x, y, Mcc15Course.ANNEX_Z1 + dz, CODE_COLOURS[j]);
                    w.getBlockAt(bx, 65, Mcc15Course.ANNEX_Z1 - 1 + dz).setBlockData(button(BlockFace.NORTH), false);
                    n++;
                }
                for (int i = 0; i < 5; i++)
                    for (int x = 0; x < 2; x++)
                        for (int y = 0; y < 2; y++) {
                            n += set(w, CODE_DISPLAY_X0 + i * CODE_DISPLAY_STEP + x, CODE_DISPLAY_Y + y, Mcc15Course.ANNEX_Z0 + dz, Material.BLACK_CONCRETE);
                            n += set(w, CODE_DISPLAY_X0 + i * CODE_DISPLAY_STEP + x, CODE_DISPLAY_Y + y, Mcc15Course.ANNEX_Z1 + dz, Material.BLACK_CONCRETE);
                        }
            }
            case Mcc15Course.ROOM_DIGITS -> {
                for (int r = 0; r < 3; r++)
                    for (int c = 0; c < 3; c++) {
                        n += set(w, 2319, KEY_Y[r], KEY_Z[c] + dz, Material.GRAY_CONCRETE);
                        w.getBlockAt(2318, KEY_Y[r], KEY_Z[c] + dz).setBlockData(button(BlockFace.WEST), false);
                        n++;
                    }
            }
            default -> { }
        }
        return n;
    }
}
