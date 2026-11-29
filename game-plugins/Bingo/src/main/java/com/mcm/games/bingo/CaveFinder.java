package com.mcm.games.bingo;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.function.BiConsumer;

/**
 * Finds the nearest <em>big</em> cave around a player without lagging the server: chunk snapshots of the loaded chunks
 * around the player are taken a few per tick on the main thread, the scan runs on an async thread, and the result is
 * delivered back on the main thread.
 *
 * <p>Scan: the volume is split into 4x4x4 cells. A cell is "cave" when at least 36 of its 64 blocks are air and its top
 * lies below the ground of its column, "open" when it is air-dense and at or just above the ground. Connected cave cells
 * (6-neighbourhood) form a cave; a cave is big when it holds at least {@link #BIG_AIR} air blocks (about a 20x20x15 cavern or
 * 200 blocks of a 5x5 tunnel). An <em>entrance</em> is a cave cell that touches an open cell: a ramp, a sinkhole or a cliff mouth.
 * The result is the nearest entrance of any big cave, or the nearest cell of the nearest big cave if none has an entrance in
 * range; standing inside a big cave it is that cave's nearest way out.
 */
final class CaveFinder {
    /** Air blocks a connected cave needs to count as big. */
    static final int BIG_AIR = 6000;
    private static final int SNAPSHOTS_PER_TICK = 6;

    /** Where to point: x/y/z of the cell centre, whether it is an entrance, whether the player is inside this cave, the cave's air blocks, and how deep its body lies below the surface there. */
    record Result(double x, double y, double z, boolean entrance, boolean inside, int volume, int depth) {}

    private final Plugin plugin;

    CaveFinder(Plugin plugin) { this.plugin = plugin; }

    /** {@code done} gets (result or null, scan ms) on the main thread. */
    void find(Player p, int radiusChunks, BiConsumer<Result, Double> done) {
        World w = p.getWorld();
        Location eye = p.getLocation();
        int pcx = eye.getBlockX() >> 4, pcz = eye.getBlockZ() >> 4;
        List<int[]> todo = new ArrayList<>();
        for (int dx = -radiusChunks; dx <= radiusChunks; dx++)
            for (int dz = -radiusChunks; dz <= radiusChunks; dz++) todo.add(new int[]{pcx + dx, pcz + dz});
        todo.sort(Comparator.comparingInt(c -> Math.abs(c[0] - pcx) + Math.abs(c[1] - pcz)));   // nearest chunks first
        List<ChunkSnapshot> snaps = new ArrayList<>();
        new BukkitRunnable() {
            int i = 0;
            @Override public void run() {
                if (!p.isOnline() || !p.getWorld().equals(w)) { cancel(); return; }
                for (int k = 0; k < SNAPSHOTS_PER_TICK && i < todo.size(); k++, i++) {
                    int[] c = todo.get(i);
                    if (w.isChunkLoaded(c[0], c[1])) snaps.add(w.getChunkAt(c[0], c[1]).getChunkSnapshot(true, false, false));
                }
                if (i < todo.size()) return;
                cancel();
                final int minY = w.getMinHeight(), maxY = w.getMaxHeight();
                final double px = eye.getX(), py = eye.getY(), pz = eye.getZ();
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    long t0 = System.nanoTime();
                    Result res = null;
                    try { res = scan(snaps, minY, maxY, px, py, pz); }
                    catch (Throwable t) { plugin.getLogger().warning("Cave finder scan failed: " + t); }
                    double ms = (System.nanoTime() - t0) / 1e6;
                    final Result r = res;
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!p.isOnline()) return;
                        done.accept(r, ms);
                    });
                });
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** The terrain height of a column: the highest block that is not a leaf, log, plant, snow layer, water or air (tree canopies are not ground). */
    private static int ground(ChunkSnapshot s, int x, int z, int minY) {
        int y = s.getHighestBlockYAt(x, z);
        while (y > minY) {
            Material m = s.getBlockType(x, y, z);
            if (m.isAir() || !m.isSolid() || m == Material.SNOW || Tag.LEAVES.isTagged(m) || Tag.LOGS.isTagged(m)) y--;
            else break;
        }
        return y;
    }

    private static final int[][] NB = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /** The nearest big cave entrance (or cave); pure, safe off the main thread. Null when no big cave is in the snapshots. */
    static Result scan(List<ChunkSnapshot> snaps, int worldMinY, int worldMaxY, double px, double py, double pz) {
        if (snaps.isEmpty()) return null;
        int cx0 = Integer.MAX_VALUE, cx1 = Integer.MIN_VALUE, cz0 = Integer.MAX_VALUE, cz1 = Integer.MIN_VALUE;
        for (ChunkSnapshot s : snaps) {
            cx0 = Math.min(cx0, s.getX()); cx1 = Math.max(cx1, s.getX());
            cz0 = Math.min(cz0, s.getZ()); cz1 = Math.max(cz1, s.getZ());
        }
        final int yBase = Math.floorDiv(worldMinY + 4, 4) * 4;
        final int nx = (cx1 - cx0 + 1) * 4, nz = (cz1 - cz0 + 1) * 4, ny = Math.max(1, (worldMaxY - yBase) / 4);
        final byte[] state = new byte[nx * nz * ny];       // 0 nothing, 1 cave cell, 2 open cell
        final byte[] air = new byte[nx * nz * ny];
        final short[] ground = new short[nx * nz];
        for (ChunkSnapshot s : snaps) {
            int bx = (s.getX() - cx0) * 4, bz = (s.getZ() - cz0) * 4;
            for (int gx = 0; gx < 16; gx += 4)
                for (int gz = 0; gz < 16; gz += 4) {
                    int g = Math.max(Math.max(ground(s, gx, gz, worldMinY), ground(s, gx + 3, gz, worldMinY)),
                            Math.max(Math.max(ground(s, gx, gz + 3, worldMinY), ground(s, gx + 3, gz + 3, worldMinY)), ground(s, gx + 2, gz + 2, worldMinY)));
                    int ix = bx + gx / 4, iz = bz + gz / 4;
                    ground[ix * nz + iz] = (short) g;
                    int topCell = Math.min(ny - 1, (g + 4 - yBase) / 4);
                    for (int iy = 0; iy <= topCell; iy++) {
                        int gy = yBase + iy * 4;
                        int n = 0;
                        for (int dx = 0; dx < 4; dx++)
                            for (int dz = 0; dz < 4; dz++)
                                for (int dy = 0; dy < 4; dy++)
                                    if (s.getBlockType(gx + dx, gy + dy, gz + dz).isAir()) n++;
                        if (n < 36) continue;
                        int idx = (ix * nz + iz) * ny + iy;
                        air[idx] = (byte) n;
                        state[idx] = (byte) (gy + 3 <= g - 1 ? 1 : 2);
                    }
                }
        }
        final int ox = cx0 * 16, oz = cz0 * 16;
        // Connected components of cave cells.
        int[] comp = new int[state.length];
        List<int[]> comps = new ArrayList<>();            // per component: {air blocks, cells, sumY (cell y), entrance cell count}
        int[] queue = new int[state.length];
        for (int start = 0; start < state.length; start++) {
            if (state[start] != 1 || comp[start] != 0) continue;
            int id = comps.size() + 1;
            int head = 0, tail = 0;
            queue[tail++] = start;
            comp[start] = id;
            long airSum = 0, ySum = 0;
            int cells = 0;
            while (head < tail) {
                int cur = queue[head++];
                int iy = cur % ny, iz = (cur / ny) % nz, ix = cur / (ny * nz);
                airSum += air[cur]; ySum += yBase + iy * 4; cells++;
                for (int[] d : NB) {
                    int x = ix + d[0], y = iy + d[1], z = iz + d[2];
                    if (x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz) continue;
                    int n = (x * nz + z) * ny + y;
                    if (state[n] == 1 && comp[n] == 0) { comp[n] = id; queue[tail++] = n; }
                }
            }
            comps.add(new int[]{(int) Math.min(Integer.MAX_VALUE, airSum), cells, (int) (cells == 0 ? 0 : ySum / cells)});
        }
        // The cave the player is in (any cave cell within one cell of the player), if it is big.
        int pix = (int) Math.floor((px - ox) / 4), piz = (int) Math.floor((pz - oz) / 4), piy = (int) Math.floor((py - yBase) / 4);
        int inside = 0;
        for (int dx = -1; dx <= 1 && inside == 0; dx++)
            for (int dz = -1; dz <= 1 && inside == 0; dz++)
                for (int dy = -1; dy <= 1; dy++) {
                    int x = pix + dx, y = piy + dy, z = piz + dz;
                    if (x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz) continue;
                    int c = comp[(x * nz + z) * ny + y];
                    if (c != 0 && comps.get(c - 1)[0] >= BIG_AIR) { inside = c; break; }
                }
        // Nearest entrance (a cave cell touching an open cell) of a big cave (the one we are in, if inside one), else the nearest cell.
        double bestE = Double.MAX_VALUE, bestC = Double.MAX_VALUE;
        int eIdx = -1, cIdx = -1;
        for (int idx = 0; idx < state.length; idx++) {
            int c = comp[idx];
            if (c == 0 || state[idx] != 1) continue;
            if (comps.get(c - 1)[0] < BIG_AIR) continue;
            if (inside != 0 && c != inside) continue;
            int iy = idx % ny, iz = (idx / ny) % nz, ix = idx / (ny * nz);
            double cx = ox + ix * 4 + 2, cy = yBase + iy * 4 + 2, cz = oz + iz * 4 + 2;
            double d = (cx - px) * (cx - px) + (cy - py) * (cy - py) * 0.5 + (cz - pz) * (cz - pz);
            if (d < bestC) { bestC = d; cIdx = idx; }
            if (d >= bestE) continue;
            for (int[] nb : NB) {
                int x = ix + nb[0], y = iy + nb[1], z = iz + nb[2];
                if (x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz) continue;
                if (state[(x * nz + z) * ny + y] == 2) { bestE = d; eIdx = idx; break; }
            }
        }
        int pick = eIdx >= 0 ? eIdx : cIdx;
        if (pick < 0) return null;
        int c = comp[pick];
        int iy = pick % ny, iz = (pick / ny) % nz, ix = pick / (ny * nz);
        double tx = ox + ix * 4 + 2, ty = yBase + iy * 4 + 1, tz = oz + iz * 4 + 2;
        int[] info = comps.get(c - 1);
        int surf = ground[ix * nz + iz];
        int depth = Math.max(0, surf - info[2]);
        return new Result(tx, ty, tz, eIdx >= 0, inside != 0, info[0], depth);
    }

    /** "NE", "S", ... for a horizontal direction. */
    static String compass(Vector d) {
        double ang = Math.toDegrees(Math.atan2(d.getX(), -d.getZ())); // 0 = north (-Z), 90 = east (+X)
        if (ang < 0) ang += 360;
        String[] n = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return n[(int) Math.round(ang / 45) % 8];
    }
}
