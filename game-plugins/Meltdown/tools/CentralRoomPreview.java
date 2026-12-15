package com.mcm.games.meltdown.mcc15;

import java.io.BufferedWriter;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.GZIPOutputStream;

/**
 * owner 2026-12-15: offline dumps + path audit of the Central Core ({@link Md15CentralRoom}) for
 * tools/central_room_previews.py. Writes core_full.mcmdump.gz (room + 3-block margin, roof on, for the perspective
 * views) and core_cut.mcmdump.gz (cut above the balcony railing, for the iso/top views), core_cut_low.mcmdump.gz (cut at door height); the crate stack is drawn as raw
 * gold. Prints "origin x y z", the door eye points and a walk audit: from every core door, can a player reach the deck
 * round the crate stack and the balcony, with and without jumping (stairs only), and how many walkable cells border an
 * open drop into the lava.
 */
public final class CentralRoomPreview {
    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        Md15LabGen g = Md15LabGen.generate();
        Md15LabGen.Room rm = g.rooms.get("CORE");
        int x1 = rm.x0 - 3, z1 = rm.z0 - 3, x2 = rm.x0 + rm.sizeX + 2, z2 = rm.z0 + rm.sizeZ + 2;
        System.out.println("core size " + rm.sizeX + " x0 " + rm.x0 + " z0 " + rm.z0 + " roof " + rm.roof + " stack " + g.core.x() + "," + g.core.y() + "," + g.core.z());
        System.out.println("origin " + x1 + " " + Md15LabGen.MIN_Y + " " + z1);
        dump(g, dir + "/core_full.mcmdump.gz", x1, z1, x2, z2, Md15LabGen.MAX_Y);
        dump(g, dir + "/core_cut.mcmdump.gz", x1, z1, x2, z2, Md15LabGen.WALK + 9);
        dump(g, dir + "/core_cut_low.mcmdump.gz", x1, z1, x2, z2, Md15LabGen.WALK + 4);
        audit(g, rm);
    }

    static boolean stack(Md15LabGen g, int x, int y, int z) {
        return Math.abs(x - g.core.x()) <= 1 && Math.abs(z - g.core.z()) <= 1 && (y == g.core.y() || y == g.core.y() + 1);
    }

    static void dump(Md15LabGen g, String file, int x1, int z1, int x2, int z2, int cutY) throws Exception {
        int y1 = Md15LabGen.MIN_Y, y2 = Md15LabGen.MAX_Y;
        try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(new FileOutputStream(file)), StandardCharsets.UTF_8))) {
            w.write("MCMDUMP 1 " + (x2 - x1 + 1) + " " + (y2 - y1 + 1) + " " + (z2 - z1 + 1) + "\n");
            for (int x = x1; x <= x2; x++)
                for (int z = z1; z <= z2; z++)
                    for (int y = y1; y <= Math.min(y2, cutY); y++) {
                        String s = stack(g, x, y, z) ? "minecraft:raw_gold_block" : g.get(x, y, z);
                        if (s.equals("minecraft:air") || s.startsWith("minecraft:light[")) continue;
                        w.write((x - x1) + " " + (y - y1) + " " + (z - z1) + " " + s + "\n");
                    }
        }
    }

    /** Blocks the feet/head can be in. */
    static boolean open(String s) {
        return s.equals("minecraft:air") || s.startsWith("minecraft:light[") || s.contains("open=true");
    }

    /** Blocks a player can stand on. */
    static boolean support(String s) {
        return !open(s) && !s.equals("minecraft:lava") && !s.contains("_pane");
    }

    static boolean half(String s) { return s.contains("_stairs") || s.contains("slab[type=bottom"); }

    static long key(int x, int y, int z) { return ((long) x << 40) | ((long) (y & 0xff) << 32) | (z & 0xffffffffL); }

    static void audit(Md15LabGen g, Md15LabGen.Room rm) {
        int ax = rm.x0, az = rm.z0, bx = rm.x0 + rm.sizeX - 1, bz = rm.z0 + rm.sizeZ - 1;
        Set<Long> stackRing = new HashSet<>();
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++)
                if (Math.max(Math.abs(dx), Math.abs(dz)) == 3) stackRing.add(key(g.core.x() + dx, g.core.y(), g.core.z() + dz));
        int problems = 0;
        for (Md15LabGen.Door d : g.doors) {
            if (!d.a.equals("CORE") && !d.b.equals("CORE")) continue;
            // start on the room-side wall cell of the doorway, middle of its width
            int sx = (d.box[0] + d.box[3]) / 2, sz = (d.box[2] + d.box[5]) / 2;
            if (d.ns) sz = d.box[2] <= az ? az : bz; else sx = d.box[0] <= ax ? ax : bx;
            for (boolean jump : new boolean[]{false, true}) {
                Set<Long> seen = bfs(g, sx, Md15LabGen.WALK, sz, ax, az, bx, bz, jump);
                boolean deck = false, balcony = false;
                for (long k : stackRing) if (seen.contains(k)) deck = true;
                for (long k : seen) if ((int) ((k >> 32) & 0xff) == Md15LabGen.WALK + 8) balcony = true;
                System.out.println("walk " + d.id + (jump ? " (jumps)" : " (no jumps)") + ": cells " + seen.size() + ", deck by the stack " + deck + ", balcony " + balcony);
                if (!deck || !balcony) problems++;
            }
        }
        // walkable cells (floor level and up) beside an open drop into the lava
        int edge = 0;
        for (int x = ax + 1; x < bx; x++)
            for (int z = az + 1; z < bz; z++)
                for (int y = Md15LabGen.FLOOR; y <= Md15LabGen.WALK + 9; y++) {
                    if (!stand(g, x, y, z)) continue;
                    for (int[] dd : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        int nx = x + dd[0], nz = z + dd[1], yy = y;
                        while (yy > Md15LabGen.LAVA_HI && open(g.get(nx, yy, nz)) && open(g.get(nx, yy + 1, nz)) && open(g.get(nx, yy - 1, nz))) yy--;
                        if (yy <= Md15LabGen.LAVA_HI + 1 && g.get(nx, Md15LabGen.LAVA_HI, nz).equals("minecraft:lava") && open(g.get(nx, y, nz))) {
                            if (edge < 40) System.out.println("lava-edge cell " + (x - ax) + "," + y + "," + (z - az) + " (room-local) standing on " + g.get(x, y - 1, z));
                            edge++;
                            break;
                        }
                    }
                }
        // the stack and its glass shell must be clear and on a solid deck
        int bad = 0;
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) {
                for (int y = g.core.y(); y <= g.core.y() + 2; y++) if (!g.air(g.core.x() + dx, y, g.core.z() + dz)) bad++;
                if (!support(g.get(g.core.x() + dx, g.core.y() - 1, g.core.z() + dz))) bad++;
            }
        if (bad > 0) problems++;
        System.out.println("stack area blocked/unsupported cells " + bad + ", walkable cells at a lava drop " + edge + ", problems " + problems);
    }

    static boolean stand(Md15LabGen g, int x, int y, int z) {
        return open(g.get(x, y, z)) && open(g.get(x, y + 1, z)) && support(g.get(x, y - 1, z));
    }

    static Set<Long> bfs(Md15LabGen g, int sx, int sy, int sz, int ax, int az, int bx, int bz, boolean jump) {
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        if (!stand(g, sx, sy, sz)) { System.out.println("walk start not standable " + sx + "," + sy + "," + sz); return seen; }
        q.add(new int[]{sx, sy, sz});
        seen.add(key(sx, sy, sz));
        while (!q.isEmpty()) {
            int[] p = q.poll();
            for (int[] dd : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = p[0] + dd[0], nz = p[2] + dd[1];
                if (nx < ax || nx > bx || nz < az || nz > bz) continue;
                for (int dy = 1; dy >= -3; dy--) {
                    int ny = p[1] + dy;
                    if (!stand(g, nx, ny, nz)) continue;
                    if (dy == 1) {
                        boolean step = half(g.get(nx, ny - 1, nz)) || half(g.get(p[0], p[1] - 1, p[2]));
                        if (!jump && !step) continue;
                        if (!open(g.get(p[0], p[1] + 2, p[2]))) continue;   // head room for the step/jump
                    }
                    if (dy < 0) {
                        boolean clear = true;
                        for (int y = ny + 2; y <= p[1] + 1; y++) if (!open(g.get(nx, y, nz))) clear = false;
                        if (!clear) continue;
                    }
                    long k = key(nx, ny, nz);
                    if (seen.add(k)) q.add(new int[]{nx, ny, nz});
                    break;
                }
            }
        }
        return seen;
    }
}
