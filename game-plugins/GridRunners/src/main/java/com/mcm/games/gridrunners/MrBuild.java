package com.mcm.games.gridrunners;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.block.data.type.Switch;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Builds the static geometry of the MCC Grid Runners replica for every lane, by code, into the void world
 * {@link MrCourse#WORLD}. Run in the background through a {@link TickBuilder}; a lane counts as built when its sentinel block
 * (obsidian at x -2, y 63, z 15) exists and {@code replica.version} in the plugin folder is {@link #VERSION}. If the marker is
 * older, the lane's footprint is cleared first and rebuilt (bump VERSION after changing any geometry). Dynamic blocks
 * (doors, targets, booth rails, sewer stones and hint deck, pyramid pistons, house props) are not built here:
 * {@link MrRooms#restoreAll} places them for every game.
 */
final class MrBuild {
    static final int VERSION = 3;   // 3: Wild West blind spots (ridges, saloon porch walls), Sewer ceiling under the hint deck
    private static final int X_MIN = -4, X_MAX = 350;

    private final Plugin plugin;
    private TickBuilder builder;
    private boolean running;
    private final List<Runnable> waiting = new ArrayList<>();

    MrBuild(Plugin plugin) { this.plugin = plugin; }

    boolean busy() { return running; }

    private File marker() { return new File(plugin.getDataFolder(), "replica.version"); }

    private int markerVersion() {
        try { return Integer.parseInt(Files.readString(marker().toPath()).trim()); } catch (Exception e) { return 0; }
    }

    boolean built(World w, int lane) {
        return w.getBlockAt(-2, 63, 15 + lane * MrCourse.PITCH).getType() == Material.OBSIDIAN && markerVersion() == VERSION;
    }

    void cancel() {
        if (builder != null) builder.cancel();
        running = false;
        waiting.clear();
    }

    void ensure(World w, int lanes, Consumer<Boolean> done) {
        if (running) { waiting.add(() -> ensure(w, lanes, done)); return; }
        List<Integer> need = new ArrayList<>();
        for (int l = 0; l < lanes; l++) if (!built(w, l)) need.add(l);
        if (need.isEmpty()) { done.accept(true); return; }
        boolean clear = markerVersion() != VERSION && markerVersion() > 0;
        running = true;
        long t0 = System.currentTimeMillis();
        int[] blocks = {0};
        builder = new TickBuilder(plugin, "grmcc-build", 20);
        for (int lane : need) addLane(w, lane, clear, blocks);
        builder.start(() -> {
            running = false;
            try { plugin.getDataFolder().mkdirs(); Files.writeString(marker().toPath(), Integer.toString(VERSION)); }
            catch (Exception e) { plugin.getLogger().warning("[GRMCC] could not write replica.version: " + e); }
            boolean ok = true;
            for (int l : need) if (!built(w, l)) ok = false;
            plugin.getLogger().info("[GRMCC] course built (" + need.size() + " lanes, " + blocks[0] + " blocks, "
                    + (System.currentTimeMillis() - t0) / 1000 + " s)");
            done.accept(ok);
            List<Runnable> w2 = new ArrayList<>(waiting);
            waiting.clear();
            for (Runnable r : w2) r.run();
        }, false);
    }

    private void addLane(World w, int lane, boolean clear, int[] blocks) {
        int dz = lane * MrCourse.PITCH;
        List<CompletableFuture<?>> loads = new ArrayList<>();
        int cx0 = X_MIN >> 4, cx1 = X_MAX >> 4, cz0 = (dz - 1) >> 4, cz1 = (dz + 33) >> 4;
        builder.addStep(deadline -> {
            if (loads.isEmpty())
                for (int cx = cx0; cx <= cx1; cx++)
                    for (int cz = cz0; cz <= cz1; cz++) {
                        w.addPluginChunkTicket(cx, cz, plugin);
                        loads.add(w.getChunkAtAsync(cx, cz, true));
                    }
            for (CompletableFuture<?> f : loads) if (!f.isDone()) return false;
            return true;
        });
        if (clear) {
            for (int x = X_MIN; x <= X_MAX; x += 6) {
                final int xa = x;
                builder.add(() -> { C c = new C(w, dz); c.f(xa, 55, -1, Math.min(xa + 5, X_MAX), 95, 32, Material.AIR); blocks[0] += c.n; });
            }
        }
        builder.add(() -> blocks[0] += shell(new C(w, dz)));
        builder.add(() -> blocks[0] += start(new C(w, dz)));
        for (int k = 1; k <= 9; k++) {
            final int kk = k;
            builder.add(() -> blocks[0] += room(new C(w, dz), kk));
        }
        builder.add(() -> {
            new C(w, dz).s(-2, 63, 15, Material.OBSIDIAN);   // sentinel, last
            for (int cx = cx0; cx <= cx1; cx++) for (int cz = cz0; cz <= cz1; cz++) w.removePluginChunkTicket(cx, cz, plugin);
            plugin.getLogger().info("[GRMCC] build lane " + (lane + 1) + " done");
        });
    }

    // ------------------------------------------------------------------ helpers

    static final class C {
        final World w;
        final int dz;
        int n;
        C(World w, int dz) { this.w = w; this.dz = dz; }
        void f(int x1, int y1, int z1, int x2, int y2, int z2, Material m) {
            for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
                for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                    for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) { w.getBlockAt(x, y, z + dz).setType(m, false); n++; }
        }
        void s(int x, int y, int z, Material m) { w.getBlockAt(x, y, z + dz).setType(m, false); n++; }
        void d(int x, int y, int z, BlockData bd) { w.getBlockAt(x, y, z + dz).setBlockData(bd, false); n++; }
        Material at(int x, int y, int z) { return w.getBlockAt(x, y, z + dz).getType(); }
    }

    static int h(int x, int z) { return Math.abs(((x * 73856093) ^ (z * 19349663)) >> 3) & 0xff; }

    static Switch button(BlockFace facing) {
        Switch s = (Switch) Material.STONE_BUTTON.createBlockData();
        s.setFace(Switch.Face.WALL);
        s.setFacing(facing);
        return s;
    }

    static BlockData ladder(BlockFace facing, boolean wet) {
        Directional d = (Directional) Material.LADDER.createBlockData();
        d.setFacing(facing);
        if (d instanceof Waterlogged wl) wl.setWaterlogged(wet);
        return d;
    }

    private static BlockData leaves(Material m) {
        Leaves l = (Leaves) m.createBlockData();
        l.setPersistent(true);
        return l;
    }

    private static Material mossyBricks(int v) {
        return v % 7 == 0 ? Material.CRACKED_STONE_BRICKS : v % 4 == 0 ? Material.MOSSY_STONE_BRICKS : Material.STONE_BRICKS;
    }

    // ------------------------------------------------------------------ shell and start hall

    private static int shell(C c) {
        for (int z : new int[]{0, 31}) {
            c.f(0, 64, z, 346, 79, z, Material.STONE_BRICKS);
            c.f(0, 80, z, 346, 80, z, Material.WHITE_CONCRETE);
            c.f(0, 70, z, 346, 70, z, Material.RED_CONCRETE);
        }
        c.f(0, 64, 0, 0, 80, 31, Material.QUARTZ_BLOCK);          // west end
        c.f(346, 64, 0, 346, 80, 31, Material.QUARTZ_BLOCK);      // east end behind the finish
        for (int i = 0; i <= 8; i++) {
            int x = MrCourse.door(i);
            c.f(x, 64, 0, x, 79, 31, Material.QUARTZ_BLOCK);
            c.f(x, 80, 0, x, 80, 31, Material.WHITE_CONCRETE);
            c.f(x, 70, 1, x, 70, 30, Material.RED_CONCRETE);
            c.f(x, 64, MrCourse.DOOR_Z0, x, 64 + MrCourse.DOOR_H - 1, MrCourse.DOOR_Z1, Material.AIR);
            c.f(x, 68, MrCourse.DOOR_Z0 - 1, x, 68, MrCourse.DOOR_Z1 + 1, Material.RED_CONCRETE);          // MCC: red frame, white wall
            c.f(x, 64, MrCourse.DOOR_Z0 - 1, x, 67, MrCourse.DOOR_Z0 - 1, Material.RED_CONCRETE);
            c.f(x, 64, MrCourse.DOOR_Z1 + 1, x, 67, MrCourse.DOOR_Z1 + 1, Material.RED_CONCRETE);
        }
        return c.n;
    }

    private static int start(C c) {
        c.f(0, 63, 0, 24, 63, 31, Material.WHITE_CONCRETE);
        c.f(9, 63, 3, 23, 63, 28, Material.LIGHT_BLUE_CONCRETE);
        for (int x = 11; x <= 21; x += 4) c.f(x, 63, 14, x + 1, 63, 17, Material.WHITE_CONCRETE);   // arrow dashes
        for (int x = 9; x <= 23; x++) {                                                             // red/white lane lines
            c.s(x, 63, 2, x % 2 == 0 ? Material.RED_CONCRETE : Material.WHITE_CONCRETE);
            c.s(x, 63, 29, x % 2 == 0 ? Material.RED_CONCRETE : Material.WHITE_CONCRETE);
        }
        c.f(1, 63, 3, 7, 63, 25, Material.RED_CONCRETE);
        c.f(1, 63, 2, 8, 66, 2, Material.QUARTZ_BLOCK);
        c.f(1, 63, 26, 8, 66, 26, Material.QUARTZ_BLOCK);
        for (int z : new int[]{8, 14, 20}) c.f(1, 64, z, 8, 66, z, Material.QUARTZ_BLOCK);
        c.f(1, 67, 2, 8, 67, 26, Material.GOLD_BLOCK);   // pen roof beams (open grid look)
        c.f(2, 67, 3, 7, 67, 25, Material.AIR);
        return c.n;
    }

    // ------------------------------------------------------------------ rooms

    private static int room(C c, int k) {
        int x0 = MrCourse.x0(k), x1 = MrCourse.x1(k);
        if (k != MrCourse.R_SPRINT) c.f(x0, 64, 1, x1, 90, 30, Material.AIR);
        switch (k) {
            case MrCourse.R_RAVAGER -> ravager(c, x0, x1);
            case MrCourse.R_WEST -> west(c, x0, x1);
            case MrCourse.R_SEWER -> sewer(c, x0, x1);
            case MrCourse.R_SAW -> saw(c, x0, x1);
            case MrCourse.R_PYRAMID -> pyramid(c, x0, x1);
            case MrCourse.R_HOUSE -> house(c, x0, x1);
            case MrCourse.R_BOOM -> boom(c, x0, x1);
            case MrCourse.R_TOWN -> town(c, x0, x1);
            default -> sprint(c);
        }
        return c.n;
    }

    /** Ravager's Temple (MCC 32 POV): light stone-brick hall, smooth-stone / diorite floor, stone-brick pillars, side
     *  balconies with iron-bar rails reached by steps, light-blue glass windows, red carpet to the exit. */
    private static void ravager(C c, int x0, int x1) {
        for (int x = x0 - 1; x <= x1; x++)
            for (int z = 0; z <= 31; z++) {
                int v = h(x, z);
                c.s(x, 63, z, v % 5 == 0 ? Material.POLISHED_DIORITE : v % 11 == 0 ? Material.DIORITE : Material.SMOOTH_STONE);
            }
        c.f(x0 + 24, 64, 14, x1, 64, 17, Material.RED_CARPET);
        for (int[] side : new int[][]{{1, 4, 5}, {27, 30, 26}}) {           // balcony z range + rail z
            c.f(x0 + 3, 67, side[0], x0 + 21, 67, side[1], Material.STONE_BRICKS);
            c.f(x0 + 3, 68, side[2], x0 + 21, 68, side[2], Material.IRON_BARS);
            for (int i = 0; i < 4; i++) c.f(x0 + 22 + i, 64, side[0], x0 + 22 + i, 66 - i, side[1], Material.STONE_BRICKS);   // steps
        }
        for (int dx : new int[]{4, 10, 16, 22, 28})
            for (int z : new int[]{6, 25}) {
                c.f(x0 + dx, 64, z, x0 + dx, 73, z, Material.STONE_BRICKS);
                c.s(x0 + dx, 64, z, Material.CHISELED_STONE_BRICKS);
                c.s(x0 + dx, 74, z, Material.CHISELED_STONE_BRICKS);
            }
        for (int dx = 5; dx <= 26; dx += 6)
            for (int z : new int[]{0, 31}) c.f(x0 + dx, 71, z, x0 + dx + 1, 73, z, Material.LIGHT_BLUE_STAINED_GLASS);
        for (int dx = 2; dx <= 28; dx += 6)
            for (int z : new int[]{1, 30}) c.f(x0 + dx, 65, z, x0 + dx + 1, 66, z, Material.IRON_BARS);
        c.f(x0 + 13, 64, 12, x0 + 17, 64, 19, Material.STONE_BRICK_SLAB);
        c.f(x0 + 14, 65, 14, x0 + 16, 65, 17, Material.CHISELED_STONE_BRICKS);
    }

    /** Wild West (1-1-1-1, MCC 34 POV): four spruce booths with a fence railing facing a mesa street (terracotta hills, cacti,
     *  dead bushes, barrels) and a sandstone saloon front with a spruce balcony and the MCC sign. Targets/rails: restore. */
    private static void west(C c, int x0, int x1) {
        for (int x = x0 - 1; x <= x1; x++)
            for (int z = 0; z <= 31; z++) {
                int v = h(x, z);
                c.s(x, 63, z, v % 6 == 0 ? Material.RED_SAND : v % 3 == 0 ? Material.ORANGE_TERRACOTTA : Material.TERRACOTTA);
            }
        for (int[] hl : MrCourse.WEST_HILLS)
            c.f(x0 + hl[0], 64, hl[1], x0 + hl[0] + 1, 63 + hl[2], hl[1] + 1, Material.TERRACOTTA);
        // booths
        c.f(x0, 63, 1, x0 + 3, 63, 30, Material.SPRUCE_PLANKS);
        for (int z : MrCourse.WEST_BOOTH_WALL_Z) c.f(x0, 64, z, x0 + MrCourse.WEST_RAIL_X, 67, z, Material.SPRUCE_PLANKS);
        c.f(x0, 68, 1, x0 + 5, 68, 30, Material.SPRUCE_SLAB);
        c.f(x0, 67, 1, x0, 67, 30, Material.STRIPPED_SPRUCE_LOG);
        // saloon front
        int f = x0 + MrCourse.WEST_FACADE_X;
        c.f(f, 64, 1, f, 75, 30, Material.CUT_SANDSTONE);
        for (int x = f; x <= x1; x++) c.f(x, 76, 1, x, 76, 30, Material.SPRUCE_SLAB);
        c.f(f, 74, 1, f, 75, 30, Material.SPRUCE_PLANKS);
        c.f(f - 1, 68, 2, f - 1, 68, 29, Material.SPRUCE_SLAB);                 // balcony
        for (int z = 2; z <= 29; z += 3) if (z < 13 || z > 18) c.f(f - 1, 64, z, f - 1, 67, z, Material.SPRUCE_FENCE);
        for (int z = 3; z <= 28; z += 5) {
            c.f(f, 65, z, f, 66, z, Material.DARK_OAK_PLANKS);
            c.f(f, 70, z + 1, f, 71, z + 1, Material.DARK_OAK_PLANKS);
        }
        for (int x = f + 1; x <= x1; x++) c.f(x, 63, 1, x, 63, 30, Material.SPRUCE_PLANKS);
        // street dressing
        for (int[] cs : new int[][]{{8, 2}, {14, 9}, {11, 27}, {18, 21}, {22, 12}, {6, 18}}) {
            c.s(x0 + cs[0], 63, cs[1], Material.SAND);
            c.f(x0 + cs[0], 64, cs[1], x0 + cs[0], 65 + (cs[0] % 2), cs[1], Material.CACTUS);
        }
        for (int[] db : new int[][]{{7, 10}, {11, 6}, {13, 25}, {18, 4}, {20, 14}, {9, 19}, {22, 27}, {15, 16}}) c.s(x0 + db[0], 64, db[1], Material.DEAD_BUSH);
        for (int[] br : new int[][]{{22, 6}, {22, 22}, {23, 9}, {23, 24}, {6, 28}}) c.s(x0 + br[0], 64, br[1], Material.BARREL);
        // blind spots (MCC wiki: some targets are only visible from some booths): mesa ridges continue the booth walls into
        // the street, stepped down like the terracotta hills ...
        for (int z : MrCourse.WEST_BOOTH_WALL_Z)
            for (int x = MrCourse.WEST_RIDGE_X0; x <= MrCourse.WEST_RIDGE_X1; x++) {
                int top = x <= MrCourse.WEST_RIDGE_X0 + 3 ? 67 : 66;
                for (int y = 64; y <= top; y++) c.s(x0 + x, y, z, h(x, y + z) % 3 == 0 ? Material.ORANGE_TERRACOTTA : Material.TERRACOTTA);
            }
        // ... and the saloon front is cut into bays by porch side walls (spruce, a stripped-log post at the street end, slab cap)
        for (int z : MrCourse.WEST_PORCH_Z) {
            c.f(x0 + MrCourse.WEST_PORCH_X0 + 1, 64, z, f - 1, MrCourse.WEST_PORCH_TOP, z, Material.SPRUCE_PLANKS);
            c.f(x0 + MrCourse.WEST_PORCH_X0, 64, z, x0 + MrCourse.WEST_PORCH_X0, MrCourse.WEST_PORCH_TOP, z, Material.STRIPPED_SPRUCE_LOG);
            c.f(x0 + MrCourse.WEST_PORCH_X0, MrCourse.WEST_PORCH_TOP + 1, z, f - 1, MrCourse.WEST_PORCH_TOP + 1, z, Material.SPRUCE_SLAB);
        }
    }

    /** Sewer (MCC 32 / 23 POV): narrow water channel between mossy stone-brick walls, orange/lime/blue pipes coming down the
     *  walls and out over the water, white edges with a cyan (start) and yellow (end) block, ladders out of the water at the
     *  entrance, stairs up to the glass hint deck. Stones, deck colours and the exit pad: restore / prepare. */
    private static void sewer(C c, int x0, int x1) {
        int cx0 = x0 + MrCourse.SEWER_CH_X0, cx1 = x0 + MrCourse.SEWER_CH_X1, z0 = MrCourse.SEWER_CH_Z0, z1 = MrCourse.SEWER_CH_Z1;
        for (int x = x0 - 1; x <= x1; x++)
            for (int z = 0; z <= 31; z++) {
                boolean ch = x >= cx0 && x <= cx1 && z >= z0 && z <= z1;
                int v = h(x, z);
                if (ch) {
                    c.s(x, 58, z, Material.STONE_BRICKS);
                    c.f(x, 59, z, x, 61, z, Material.WATER);
                    c.f(x, 62, z, x, 63, z, Material.AIR);
                } else {
                    c.f(x, 59, z, x, 62, z, Material.STONE_BRICKS);
                    c.s(x, 63, z, v % 3 == 0 ? Material.MOSSY_COBBLESTONE : v % 3 == 1 ? Material.COBBLESTONE : Material.STONE_BRICKS);
                }
            }
        for (int z : new int[]{z0 - 1, z1 + 1}) {
            c.f(cx0, 58, z, cx1, 63, z, Material.STONE_BRICKS);
            for (int x = x0; x <= x1; x++) for (int y = 64; y <= 75; y++) c.s(x, y, z, mossyBricks(h(x, y + z)));
            c.f(x0, 76, z, x1, 76, z, Material.STONE_BRICK_SLAB);
        }
        for (int z = z0; z <= z1; z++) {                                     // white edges
            c.s(cx0 - 1, 63, z, Material.SMOOTH_QUARTZ);
            c.s(cx1 + 1, 63, z, Material.SMOOTH_QUARTZ);
        }
        for (int[] p : MrCourse.SEWER_PIPES) {                               // pipes
            int x = x0 + p[0];
            int wz = p[1] == 0 ? z0 - 1 : z1 + 1, dir = p[1] == 0 ? 1 : -1;
            Material m = MrCourse.SEWER_PIPE_COL[p[2]];
            c.f(x, 64, wz, x, 75, wz, m);
            for (int i = 1; i <= 3; i++) c.s(x, 63, wz + dir * i, i == 3 ? Material.WHITE_STAINED_GLASS : m);
        }
        for (int z : new int[]{10, 11, 20, 21})                              // ladders out of the water at the entrance
            for (int y = 59; y <= 63; y++) c.d(cx0, y, z, ladder(BlockFace.EAST, y <= 61));
        for (int z = z0; z <= z0 + 1; z++)                                   // stairs up to the hint deck
            for (int i = 0; i <= 4; i++) c.f(x0 + i, 64, z, x0 + i, 64 + i, z, Material.STONE_BRICKS);
        // opaque ceiling between the channel and the hint deck: the red marks can only be read from the deck (MCC: one player
        // reads the path upstairs and calls it); hidden light blocks keep the tunnel lit
        for (int x = cx0 - 1; x <= cx1 + 1; x++)
            for (int z = z0; z <= z1; z++) c.s(x, MrCourse.SEWER_CEIL_Y, z, mossyBricks(h(x, z + 7)));
        for (int z = z0; z <= z1; z++) {
            c.s(cx0, MrCourse.SEWER_DECK_Y, z, Material.STONE_BRICKS);       // deck edges: no side view of the marks
            c.s(cx1 + 1, MrCourse.SEWER_DECK_Y, z, Material.STONE_BRICKS);
        }
        for (int x = cx0 + 1; x <= cx1; x += 4)
            for (int z : new int[]{z0, z1}) {
                org.bukkit.block.data.Levelled light = (org.bukkit.block.data.Levelled) Material.LIGHT.createBlockData();
                light.setLevel(13);
                c.d(x, MrCourse.SEWER_CEIL_Y - 1, z, light);
            }
        c.f(cx0 + 1, MrCourse.SEWER_DECK_Y, z0, cx1, MrCourse.SEWER_DECK_Y, z1, Material.BLUE_STAINED_GLASS);
        c.f(cx1 + 1, MrCourse.SEWER_DECK_Y + 1, z0, cx1 + 1, MrCourse.SEWER_DECK_Y + 3, z1, Material.BLUE_STAINED_GLASS);
        c.f(cx0, MrCourse.SEWER_DECK_Y + 1, z0 + 2, cx0, MrCourse.SEWER_DECK_Y + 1, z1, Material.IRON_BARS);
        // exit pad and the arch over the exit door
        c.f(x0 + MrCourse.SEWER_PAD_X0, 63, MrCourse.SEWER_PAD_Z0, x0 + MrCourse.SEWER_PAD_X1, 63, MrCourse.SEWER_PAD_Z1, Material.LIME_CONCRETE);
        c.f(x1 - 1, 68, 12, x1, 70, 19, Material.STONE_BRICKS);
        c.f(x1 - 1, 71, 13, x1, 71, 18, Material.STONE_BRICK_STAIRS);
    }

    /** Saw Mill (MCC 32 POVs): city street of stone bricks and grass, red-brick buildings with a cyan band and windows, the
     *  log-pile ramp with rails that carries the gold, the black tube, a dark machine platform with the lime button. */
    private static void saw(C c, int x0, int x1) {
        for (int x = x0 - 1; x <= x1; x++)
            for (int z = 0; z <= 31; z++) {
                int v = h(x, z);
                c.s(x, 63, z, v % 9 == 0 ? Material.GRASS_BLOCK : v % 4 == 0 ? Material.ANDESITE : v % 5 == 0 ? Material.CRACKED_STONE_BRICKS : Material.STONE_BRICKS);
            }
        for (int b = 0; b < 4; b++) {
            int bx = x0 + 1 + b * 8, bx1 = Math.min(bx + 6, x1);
            for (int[] zr : new int[][]{{1, 5, 5}, {26, 30, 26}}) {
                c.f(bx, 64, zr[0], bx1, 72 + (b % 2) * 2, zr[1], Material.BRICKS);
                c.f(bx, 66, zr[2], bx1, 68, zr[2], Material.CYAN_CONCRETE);
                for (int x = bx + 1; x <= bx1 - 1; x += 2) c.f(x, 67, zr[2], x, 67, zr[2], Material.GLASS);
                c.f(bx, 73 + (b % 2) * 2, zr[0], bx1, 73 + (b % 2) * 2, zr[1], Material.SMOOTH_STONE_SLAB);
            }
        }
        // log pile ramp with two rails, gold track z 15..16
        c.f(x0 + 1, 64, MrCourse.SAW_TRACK_Z0 - 1, x0 + 26, 64, MrCourse.SAW_TRACK_Z1 + 1, Material.DARK_OAK_LOG);
        for (int x = x0 + 1; x <= x0 + 26; x++)
            for (int z = MrCourse.SAW_TRACK_Z0; z <= MrCourse.SAW_TRACK_Z1; z++) {
                BlockData r = Material.RAIL.createBlockData();
                ((org.bukkit.block.data.Rail) r).setShape(org.bukkit.block.data.Rail.Shape.EAST_WEST);
                c.d(x, 65, z, r);
            }
        // the tube
        c.f(x0 + 27, 64, 12, x0 + 30, 70, 19, Material.BLACK_CONCRETE);
        c.f(x0 + 27, 65, MrCourse.SAW_TRACK_Z0, x0 + 29, 66, MrCourse.SAW_TRACK_Z1, Material.AIR);
        c.f(x0 + 27, 71, 12, x0 + 30, 71, 19, Material.GRAY_CONCRETE);
        // dark machine platform for the lime button
        c.f(x0 + 4, 64, 19, x0 + 8, 66, 23, Material.GRAY_CONCRETE);
        c.f(x0 + 4, 66, 19, x0 + 8, 66, 23, Material.BLACK_CONCRETE);
        for (int y = 64; y <= 66; y++) c.d(x0 + 6, y, 18, ladder(BlockFace.NORTH, false));
        for (int i = 0; i < 4; i++) {
            int[] b = MrCourse.SAW_BUTTONS[i];
            int bx = x0 + b[0], bz = b[1], by = b[2];
            c.f(bx, by, bz, bx, by + 2, bz, MrCourse.SAW_COL[i]);
            c.d(bx, by + 1, bz - 1, button(BlockFace.NORTH));
        }
        c.f(x0 + 13, 63, 22, x0 + 15, 63, 24, Material.GRASS_BLOCK);
        c.s(x0 + 14, 64, 23, Material.OAK_SAPLING);
    }

    /** Stone Pyramid (MCC 18/23/34 POVs): brown dirt floor with grass edges, barrels beside oak pressure plates, a stepped
     *  stone-brick pyramid with leaves, a pillar on top whose pistons (restore) form a spiral when the plates are held. */
    private static void pyramid(C c, int x0, int x1) {
        for (int x = x0 - 1; x <= x1; x++)
            for (int z = 0; z <= 31; z++) {
                int v = h(x, z);
                boolean edge = x < x0 + 3 || x > x1 - 2 || z < 3 || z > 28;
                c.s(x, 63, z, edge && v % 2 == 0 ? Material.GRASS_BLOCK : v % 5 == 0 ? Material.ROOTED_DIRT : v % 3 == 0 ? Material.PACKED_MUD : Material.COARSE_DIRT);
                if (edge && v % 7 == 0) c.s(x, 64, z, Material.SHORT_GRASS);
            }
        for (int j = 0; j <= 5; j++)
            for (int x = x0 + 7 + j; x <= x0 + 23 - j; x++)
                for (int z = 7 + j; z <= 23 - j; z++) {
                    int v = h(x, z + j);
                    c.s(x, 64 + j, z, v % 6 == 0 ? Material.CRACKED_STONE_BRICKS : v % 5 == 0 ? Material.MOSSY_STONE_BRICKS
                            : v % 9 == 0 ? Material.COBBLESTONE : Material.STONE_BRICKS);
                }
        for (int[] lv : new int[][]{{7, 7}, {8, 7}, {7, 8}, {23, 23}, {22, 23}, {23, 22}, {7, 23}, {23, 7}, {9, 9}, {21, 21}})
            c.d(x0 + lv[0], 65 + (lv[0] == 9 || lv[0] == 21 ? 2 : 0), lv[1], leaves(Material.JUNGLE_LEAVES));
        c.f(x0 + 7, 64, 14, x0 + 7, 65, 16, Material.SPRUCE_PLANKS);          // the (sealed) spruce door in the front face
        for (int[] p : MrCourse.PYR_PLATES) {
            c.s(x0 + p[0], 64, p[1], Material.OAK_PRESSURE_PLATE);
            c.s(x0 + p[0] + 1, 64, p[1], Material.BARREL);
            c.s(x0 + p[0], 64, p[1] + (p[1] < 15 ? -1 : 1), Material.BARREL);
        }
        c.f(x0 + MrCourse.PYR_CX, 70, MrCourse.PYR_CZ, x0 + MrCourse.PYR_CX, 79, MrCourse.PYR_CZ, Material.STONE_BRICKS);
        c.s(x0 + MrCourse.PYR_CHEST_X, MrCourse.PYR_CHEST_Y, MrCourse.PYR_CHEST_Z, Material.CHEST);
        c.s(x0 + MrCourse.PYR_CHEST_X, MrCourse.PYR_CHEST_Y + 1, MrCourse.PYR_CHEST_Z, Material.LIGHTNING_ROD);
        for (int dz : new int[]{3, 28}) for (int dx = 8; dx <= 22; dx += 7) c.f(x0 + dx, 64, dz, x0 + dx, 66, dz, Material.STONE_BRICK_WALL);
    }

    /** Search the House (MCC 34 POVs): oak floors, light-grey walls, red wall with five framed slots and hoppers over a lime
     *  carpet, living room with a yellow sofa, kitchen with white counters and a cake, bedroom, stone garage. Props: restore. */
    private static void house(C c, int x0, int x1) {
        c.f(x0 - 1, 63, 0, x1, 63, 31, Material.OAK_PLANKS);
        c.f(x0 + 21, 63, 13, x1, 63, 30, Material.SMOOTH_STONE);              // garage floor
        for (int dx : new int[]{10, 20}) {
            c.f(x0 + dx, 64, 1, x0 + dx, 70, 30, Material.SMOOTH_STONE);
            c.f(x0 + dx, 64, 14, x0 + dx, 66, 17, Material.AIR);
            c.f(x0 + dx, 64, dx == 10 ? 5 : 24, x0 + dx, 66, dx == 10 ? 6 : 25, Material.AIR);
        }
        c.f(x0 + 21, 64, 12, x1, 70, 12, Material.SMOOTH_STONE);
        c.f(x0 + 24, 64, 12, x0 + 25, 66, 12, Material.AIR);
        c.f(x0 + 1, 71, 1, x1, 71, 30, Material.SPRUCE_SLAB);                 // ceiling
        // red wall, framed slots, hoppers, lime carpet
        c.f(x0, 64, 1, x0 + 9, 70, 1, Material.RED_CONCRETE);
        for (int i = 0; i < 5; i++) {
            int sx = x0 + MrCourse.houseSlotX(i);
            c.s(sx, 64, 2, Material.SMOOTH_STONE);
            Directional hp = (Directional) Material.HOPPER.createBlockData();
            hp.setFacing(BlockFace.DOWN);
            c.d(sx, 65, 2, hp);
        }
        c.f(x0, 64, 3, x0 + 9, 64, 6, Material.LIME_CARPET);
        // living room
        c.f(x0 + 2, 64, 19, x0 + 5, 64, 20, Material.YELLOW_CONCRETE);
        c.f(x0 + 2, 65, 19, x0 + 5, 65, 19, Material.YELLOW_CONCRETE);
        c.f(x0 + 2, 64, 23, x0 + 5, 64, 25, Material.GRAY_CARPET);
        c.f(x0 + 1, 64, 28, x0 + 9, 65, 28, Material.SPRUCE_PLANKS);
        c.f(x0 + 1, 64, 29, x0 + 9, 66, 30, Material.BOOKSHELF);
        // kitchen
        c.f(x0 + 11, 64, 27, x0 + 19, 65, 29, Material.QUARTZ_BLOCK);
        c.f(x0 + 11, 64, 26, x0 + 19, 65, 26, Material.AIR);
        c.s(x0 + 12, 66, 28, Material.CAKE);
        c.s(x0 + 18, 64, 27, Material.SMOKER);
        c.f(x0 + 13, 64, 20, x0 + 16, 64, 22, Material.SPRUCE_PLANKS);
        c.f(x0 + 11, 64, 1, x0 + 19, 65, 2, Material.SPRUCE_PLANKS);
        // bedroom
        c.f(x0 + 26, 64, 2, x0 + 28, 64, 5, Material.PINK_WOOL);
        c.f(x0 + 22, 64, 1, x0 + 25, 65, 2, Material.SPRUCE_PLANKS);
        c.f(x0 + 29, 64, 7, x0 + 30, 66, 10, Material.BOOKSHELF);
        // garage
        c.f(x0 + 22, 64, 29, x0 + 30, 64, 30, Material.GRAY_CONCRETE);
        c.f(x0 + 29, 64, 14, x0 + 30, 64, 20, Material.SPRUCE_PLANKS);
        for (int z = 3; z <= 29; z += 6) c.s(x0 + 9, 64, z, Material.POTTED_FERN);
    }

    /** Temple of BOOM! (MCC 34 POV): coarse / rooted dirt with grass tufts, mossy-cobble ruin walls with leaf caps, iron
     *  bars, teal copper accents, lava pools. */
    private static void boom(C c, int x0, int x1) {
        for (int x = x0 - 1; x <= x1; x++)
            for (int z = 0; z <= 31; z++) {
                int v = h(x, z);
                c.s(x, 63, z, v % 4 == 0 ? Material.ROOTED_DIRT : v % 5 == 0 ? Material.MOSS_BLOCK : Material.COARSE_DIRT);
                if (v % 9 == 0 && z > 0 && z < 31) c.s(x, 64, z, v % 2 == 0 ? Material.SHORT_GRASS : Material.TALL_GRASS);
            }
        int[][] walls = {{3, 6, 11, 6, 4}, {14, 12, 24, 12, 5}, {4, 18, 10, 18, 3}, {16, 18, 22, 18, 6}, {10, 26, 20, 26, 4},
                {14, 18, 14, 24, 5}, {26, 3, 26, 9, 4}, {6, 19, 6, 24, 3}, {27, 16, 27, 24, 5}, {20, 2, 20, 6, 4}};
        for (int[] w : walls) {
            for (int x = w[0]; x <= w[2]; x++)
                for (int z = w[1]; z <= w[3]; z++)
                    for (int y = 64; y < 64 + w[4]; y++) {
                        int v = h(x, z + y);
                        c.s(x0 + x, y, z, v % 3 == 0 ? Material.MOSSY_COBBLESTONE : v % 3 == 1 ? Material.COBBLESTONE : Material.MOSSY_STONE_BRICKS);
                    }
            for (int x = w[0]; x <= w[2]; x++) for (int z = w[1]; z <= w[3]; z++)
                if (h(x, z) % 2 == 0) c.d(x0 + x, 64 + w[4], z, leaves(Material.OAK_LEAVES));
        }
        c.f(x0 + 18, 65, 12, x0 + 20, 66, 12, Material.IRON_BARS);
        c.f(x0 + 18, 65, 18, x0 + 19, 66, 18, Material.IRON_BARS);
        c.f(x0 + 22, 64, 6, x0 + 23, 67, 7, Material.OXIDIZED_CUT_COPPER);
        c.f(x0 + 8, 64, 12, x0 + 8, 67, 13, Material.OXIDIZED_CUT_COPPER);
        for (int[] l : MrCourse.LAVA) {
            c.f(x0 + l[0], 62, l[1], x0 + l[0] + 2, 62, l[1] + 2, Material.STONE);
            c.f(x0 + l[0], 63, l[1], x0 + l[0] + 2, 63, l[1] + 2, Material.LAVA);
        }
        c.f(x0 + 28, 64, 28, x0 + 30, 66, 30, Material.MOSSY_STONE_BRICKS);
    }

    /** Townhouse Slide (MCC 32 POV): a sandstone townhouse front (teal bands, windows, vines) with hanging targets faces a
     *  purple building whose 2 x 2 shafts have a honey back wall to slide down; a stone deck on top; glass lifts. */
    private static void town(C c, int x0, int x1) {
        c.f(x0 - 1, 63, 0, x1, 63, 31, Material.SMOOTH_SANDSTONE);
        int fz = MrCourse.TOWN_FACADE_Z;
        // townhouse front
        c.f(x0, 64, fz, x1, 86, 30, Material.SANDSTONE);
        c.f(x0, 64, fz, x1, 86, fz, Material.CUT_SANDSTONE);
        for (int y = 68; y <= 83; y += 5) c.f(x0, y, fz, x1, y, fz, Material.CYAN_TERRACOTTA);
        for (int x = x0 + 2; x <= x1 - 2; x += 5)
            for (int y = 65; y <= 82; y += 5) {
                c.f(x, y, fz, x + 1, y + 2, fz, Material.DARK_OAK_PLANKS);
                c.f(x, y + 2, fz, x + 1, y + 2, fz, Material.SPRUCE_PLANKS);
                if (h(x, y) % 3 == 0) c.f(x - 1, y, fz - 1, x - 1, y + 2, fz - 1, Material.VINE);
            }
        c.f(x0, 87, fz, x1, 87, fz, Material.SANDSTONE_SLAB);
        // purple building with honey shafts
        c.f(x0, 64, 10, x1, 80, 10, Material.PURPLE_CONCRETE);
        for (int s : MrCourse.TOWN_SHAFTS) {
            int sx = x0 + s;
            c.f(sx - 1, 64, 7, sx - 1, 80, 9, Material.PURPLE_CONCRETE);
            c.f(sx + 2, 64, 7, sx + 2, 80, 9, Material.PURPLE_CONCRETE);
            c.f(sx, 64, 7, sx + 1, 80, 7, Material.HONEY_BLOCK);
            c.f(sx, 64, 8, sx + 1, 80, 10, Material.AIR);
            c.f(sx, 79, 10, sx + 1, 80, 10, Material.GLASS);
        }
        // deck
        int dy = MrCourse.TOWN_DECK_Y;
        c.f(x0, dy, 1, x1, dy, 10, Material.SMOOTH_STONE);
        for (int s : MrCourse.TOWN_SHAFTS) c.f(x0 + s, dy, 8, x0 + s + 1, dy, 9, Material.AIR);
        c.f(x0, dy + 1, 1, x1, dy + 1, 1, Material.STONE_BRICK_WALL);
        // lifts (glass tubes in front of the purple building, open at the bottom towards the courtyard)
        for (int[] lf : MrCourse.TOWN_LIFTS) {
            int lx = x0 + lf[0];
            c.f(lx - 1, 64, 11, lx + 2, dy + 2, 13, Material.LIGHT_BLUE_STAINED_GLASS);
            c.f(lx, 64, 11, lx + 1, dy + 3, 12, Material.AIR);
            c.f(lx, 64, 13, lx + 1, 65, 13, Material.AIR);
            c.f(lx, 63, 11, lx + 1, 63, 12, Material.SOUL_SAND);
        }
        c.f(x0 + 6, 64, 18, x0 + 8, 64, 20, Material.SPRUCE_PLANKS);
        c.f(x0 + 22, 64, 18, x0 + 23, 65, 19, Material.FLOWERING_AZALEA_LEAVES);
    }

    /** Weave (sprint, MCC 32 POV): six coloured wool chevrons over water, alternately low and high, ladders on the faces
     *  (climb up / out of the water), red-white posts, then the red carpet with yellow edges to the FINISH arch. */
    private static void sprint(C c) {
        int p0 = MrCourse.WEAVE_POOL_X0, p1 = MrCourse.WEAVE_POOL_X1;
        c.f(281, 64, 1, 345, 90, 30, Material.AIR);
        for (int x = 280; x <= 346; x++)
            for (int z = 0; z <= 31; z++) {
                boolean pool = x >= p0 && x <= p1 && z >= 1 && z <= 30;
                if (pool) { c.s(x, 58, z, Material.LIGHT_BLUE_CONCRETE); c.f(x, 59, z, x, 61, z, Material.WATER); c.f(x, 62, z, x, 63, z, Material.AIR); }
                else { c.f(x, 58, z, x, 62, z, Material.STONE_BRICKS); c.s(x, 63, z, x > p1 ? Material.WHITE_CONCRETE : Material.LIGHT_GRAY_CONCRETE); }
            }
        for (int z : new int[]{0, 31}) c.f(p0, 58, z, p1, 63, z, Material.STONE_BRICKS);
        for (int k = 0; k < MrCourse.WEAVE.length; k++) {
            int px = MrCourse.WEAVE[k][0], top = MrCourse.WEAVE[k][1];
            Material m = MrCourse.WEAVE_COL[k];
            for (int z = 3; z <= 28; z++) {
                int sx = px + MrCourse.weaveShift(z);
                c.f(sx, 58, z, sx + MrCourse.WEAVE_DEPTH - 1, top, z, m);
                for (int y = 59; y <= top; y++) c.d(sx - 1, y, z, ladder(BlockFace.WEST, y <= 61));
            }
            for (int z : new int[]{3, 28}) {                                    // red-white posts at the wing tips
                int sx = px + MrCourse.weaveShift(z) + 1;
                c.s(sx, top + 1, z, Material.RED_CONCRETE);
                c.s(sx, top + 2, z, Material.WHITE_CONCRETE);
            }
        }
        for (int z = 1; z <= 30; z++)                                          // ladders out of the pool at the far edge
            for (int y = 59; y <= 63; y++) c.d(p1, y, z, ladder(BlockFace.WEST, y <= 61));
        // finish run
        c.f(p1 + 1, 64, 12, 346, 64, 19, Material.RED_CARPET);
        c.f(p1 + 1, 64, 11, 346, 64, 11, Material.YELLOW_CARPET);
        c.f(p1 + 1, 64, 20, 346, 64, 20, Material.YELLOW_CARPET);
        for (int x = p1 + 1; x <= 345; x++)
            for (int z : new int[]{9, 22}) c.s(x, 64, z, x % 2 == 0 ? Material.RED_CONCRETE : Material.WHITE_CONCRETE);
        for (int x = p1 + 1; x <= 345; x += 2) { c.s(x, 63, 10, Material.BLACK_CONCRETE); c.s(x, 63, 21, Material.BLACK_CONCRETE); }
        int fx = MrCourse.FINISH_X;
        for (int z : new int[]{9, 22}) c.f(fx, 64, z, fx, 76, z, Material.QUARTZ_PILLAR);
        for (int z = 9; z <= 22; z++) {
            c.s(fx, 74, z, z % 2 == 0 ? Material.BLACK_CONCRETE : Material.WHITE_CONCRETE);
            c.s(fx, 75, z, z % 2 == 0 ? Material.WHITE_CONCRETE : Material.BLACK_CONCRETE);
            c.f(fx, 76, z, fx, 77, z, Material.RED_CONCRETE);
        }
        c.f(341, 64, 1, 345, 70, 1, Material.RED_WOOL);
        c.f(341, 64, 30, 345, 70, 30, Material.RED_WOOL);
    }
}
