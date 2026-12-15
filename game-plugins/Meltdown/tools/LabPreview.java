import com.mcm.games.meltdown.mcc15.Md15LabGen;

import java.io.BufferedWriter;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPOutputStream;

/**
 * Offline dump + audit of the Meltdown Laboratory (Md15LabGen) for tools/lab_previews.py and tools/render_preview.py.
 *
 * <pre>
 * java LabPreview &lt;outDir&gt;            dumps lab_all.mcmdump.gz (roofs cut away) and one dump per room, prints the audit
 * </pre>
 * Room dumps: the room's zone box plus a 4-block margin, roof removed (so the top-down shows the interior), the
 * capture/core crate stacks drawn as raw gold so the previews show where the game puts them.
 */
public final class LabPreview {
    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : ".";
        long t0 = System.currentTimeMillis();
        Md15LabGen g = Md15LabGen.generate();
        System.out.println("generated " + g.count() + " blocks, palette " + g.palette().size() + ", rooms " + g.rooms.size()
                + ", doors " + g.doors.size() + ", spawns " + g.spawns.size() + " in " + (System.currentTimeMillis() - t0) + " ms");
        // show the stacks in previews
        List<int[]> stacks = new ArrayList<>();
        for (Md15LabGen.Cp c : g.capturePoints) stacks.add(new int[]{c.x(), c.y(), c.z()});
        stacks.add(new int[]{g.core.x(), g.core.y(), g.core.z()});
        // capture rooms have a low ceiling at WALK+8: cut them below it so the previews show the floor
        for (Md15LabGen.Room rm : g.rooms.values())
            if (rm.type == Md15LabGen.Type.CAPTURE && !Md15LabGen.greenhouse(rm)) LOW.add(new int[]{rm.x0, rm.z0, rm.x0 + rm.sizeX - 1, rm.z0 + rm.sizeZ - 1});
        dump(g, dir + "/lab_all.mcmdump.gz", Md15LabGen.MIN_X, Md15LabGen.MIN_Z, Md15LabGen.MAX_X, Md15LabGen.MAX_Z, stacks, true, Md15LabGen.ROOF - 1);
        for (Md15LabGen.Room rm : g.rooms.values()) {
            int[] b = rm.box;
            dump(g, dir + "/room_" + rm.id + ".mcmdump.gz", b[0] - 4, b[2] - 4, b[3] + 4, b[5] + 4, stacks, true, Md15LabGen.WALK + 9);
        }
        audit(g);
    }

    static final List<int[]> LOW = new ArrayList<>();

    static boolean low(int x, int z) {
        for (int[] b : LOW) if (x >= b[0] && x <= b[2] && z >= b[1] && z <= b[3]) return true;
        return false;
    }

    static boolean inStack(List<int[]> stacks, int x, int y, int z) {
        for (int[] s : stacks) if (Math.abs(x - s[0]) <= 1 && Math.abs(z - s[2]) <= 1 && (y == s[1] || y == s[1] + 1)) return true;
        return false;
    }

    static void dump(Md15LabGen g, String file, int x1, int z1, int x2, int z2, List<int[]> stacks, boolean cutRoof, int cutY) throws Exception {
        int y1 = Md15LabGen.MIN_Y, y2 = Md15LabGen.MAX_Y;
        try (BufferedWriter w = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(new FileOutputStream(file)), StandardCharsets.UTF_8))) {
            w.write("MCMDUMP 1 " + (x2 - x1 + 1) + " " + (y2 - y1 + 1) + " " + (z2 - z1 + 1) + "\n");
            for (int x = x1; x <= x2; x++)
                for (int z = z1; z <= z2; z++)
                    for (int y = y1; y <= y2; y++) {
                        String s = g.get(x, y, z);
                        if (inStack(stacks, x, y, z)) s = "minecraft:raw_gold_block";
                        if (s.equals("minecraft:air") || s.startsWith("minecraft:light[")) continue;
                        if (cutRoof && y > cutY) continue;
                        if (cutRoof && y > Md15LabGen.WALK + 7 && low(x, z)) continue;
                        w.write((x - x1) + " " + (y - y1) + " " + (z - z1) + " " + s + "\n");
                    }
        }
    }

    static boolean solid(String s) {
        String n = s.replace("minecraft:", "");
        if (n.equals("air") || n.startsWith("light[") || n.equals("lava") || n.contains("slab[type=bottom") || n.contains("stairs")
                || n.contains("glass_pane") || n.contains("iron_bars") || n.equals("fern") || n.contains("daylight") || n.contains("brewing")
                || n.contains("lightning_rod") || n.contains("cauldron")) return false;
        return true;
    }

    static boolean replaceable(String s) {
        String n = s.replace("minecraft:", "");
        return n.equals("air") || n.contains("slab") || n.equals("fern");
    }

    /** World block at a room wall side: along the wall, depth into the room (same maths as Md15LabGen.setLocal). */
    static String local(Md15LabGen g, Md15LabGen.Room rm, int side, int along, int depth, int y) {
        int a = rm.x0, b = rm.z0;
        return switch (side) {
            case Md15LabGen.N -> g.get(a + along, y, b + depth);
            case Md15LabGen.SO -> g.get(a + along, y, b + rm.sizeZ - 1 - depth);
            case Md15LabGen.W -> g.get(a + depth, y, b + along);
            default -> g.get(a + rm.sizeX - 1 - depth, y, b + along);
        };
    }

    /**
     * Shell rules from the rebuild boards (previews/rebuild_refs/door, walls_ceiling; owner 2026-12-15): no ice anywhere;
     * every door is 3x3 in a 2-block orange portal that stops 2 above the opening, an alarm lamp just above each top
     * corner, no hazard stripes on the sill; rooms are 18 clear.
     */
    static int shellAudit(Md15LabGen g) {
        int problems = 0;
        int ice = 0;
        for (String st : g.palette()) if (st.endsWith("_ice") || st.equals("minecraft:ice")) ice++;
        if (ice > 0) { System.out.println("AUDIT shell: ice in the palette"); problems++; }
        if (Md15LabGen.DW != 3 || Md15LabGen.DOOR_TOP - Md15LabGen.WALK + 1 != 3) { System.out.println("AUDIT shell: doors not 3x3"); problems++; }
        if (Md15LabGen.ROOF - Md15LabGen.WALK != 18) { System.out.println("AUDIT shell: rooms not 18 clear"); problems++; }
        int top = Md15LabGen.DOOR_TOP, w = Md15LabGen.WALK, dw = Md15LabGen.DW;
        for (Md15LabGen.Room rm : g.rooms.values()) {
            int bad = 0;
            for (int side = 0; side < 4; side++)
                for (int s : rm.doors[side]) {
                    for (int y = w; y <= top + 2; y++)
                        for (int k : new int[]{-2, -1, dw, dw + 1}) if (!local(g, rm, side, s + k, 1, y).endsWith("orange_concrete")) bad++;
                    for (int k = -2; k <= dw + 1; k++)
                        for (int y = top + 1; y <= top + 2; y++) if (!local(g, rm, side, s + k, 1, y).endsWith("orange_concrete")) bad++;
                    for (int k = 0; k < dw; k++) if (local(g, rm, side, s + k, 1, top + 4).endsWith("orange_concrete")) bad++;
                    for (int k : new int[]{-2, dw + 1}) if (!local(g, rm, side, s + k, 1, top + 3).endsWith("redstone_lamp")) bad++;
                    for (int k = 0; k < dw; k++) {
                        String sill = local(g, rm, side, s + k, 1, Md15LabGen.FLOOR);
                        if (sill.endsWith("yellow_concrete") || sill.endsWith("black_concrete")) bad++;
                    }
                }
            if (bad > 0) { System.out.println("AUDIT shell " + rm.id + ": " + bad + " door portal cells wrong"); problems++; }
        }
        return problems;
    }

    /**
     * Rebuild phase 2 (owner 2026-12-15, map ~15% bigger): rooms 33 outside (31 inside) on a 36 grid, tunnels still 3 + the
     * 2 walls, capture stacks and spawn stubs centred on their room, every template still centred in its room.
     */
    static int sizeAudit(Md15LabGen g) {
        int problems = 0;
        if (Md15LabGen.S != 33 || Md15LabGen.P != 36 || Md15LabGen.IN != 31) { System.out.println("AUDIT size: S/P/IN not 33/36/31"); problems++; }
        if (g.rooms.size() != 31 || g.spawns.size() != 10) { System.out.println("AUDIT size: room/spawn count changed"); problems++; }
        for (Md15LabGen.Cp c : g.capturePoints) {
            Md15LabGen.Room rm = g.rooms.get(c.zone());
            int mid = rm.sizeX / 2;
            if (c.x() != rm.x0 + mid || c.z() != rm.z0 + rm.sizeZ / 2) { System.out.println("AUDIT size: capture " + c.id() + " not centred"); problems++; }
            // the pad's centre tile under the stack is the template's (14,14): it must land on the room centre
            if (g.air(rm.x0 + mid, Md15LabGen.FLOOR, rm.z0 + rm.sizeZ / 2)) { System.out.println("AUDIT size: capture pad of " + rm.id + " missing at centre"); problems++; }
        }
        for (Md15LabGen.Spawn sp : g.spawns) {
            Md15LabGen.Room rm = g.rooms.get(sp.zone());
            int mid = rm.len(rm.entranceSide) / 2;
            boolean ns = rm.entranceSide == Md15LabGen.N || rm.entranceSide == Md15LabGen.SO;
            if ((ns ? sp.x() - rm.x0 : sp.z() - rm.z0) != mid) { System.out.println("AUDIT size: spawn " + sp.id() + " not centred on its entrance"); problems++; }
        }
        return problems;
    }

    /**
     * Rebuild T2.2 (owner 2026-12-15): the centre row and column are 45 wide (MCC's core is 43-45), so the core is 45 x 45,
     * every column-3 room is 45 in x, every row-3 room 45 in z, all others 33; every gap between neighbours stays 3.
     */
    static int bandAudit(Md15LabGen g) {
        int problems = 0;
        for (Md15LabGen.Room rm : g.rooms.values()) {
            int w = rm.draw[3] - rm.draw[0] + 1, d = rm.draw[5] - rm.draw[2] + 1;
            int ew = rm.c == 3 ? 45 : 33, ed = rm.r == 3 ? 45 : 33;
            if (w != ew || d != ed) { System.out.println("AUDIT band " + rm.id + " is " + w + "x" + d + ", want " + ew + "x" + ed); problems++; }
            Md15LabGen.Room e = g.rooms.get(Md15LabGen.id(rm.r, rm.c + 1)), s = g.rooms.get(Md15LabGen.id(rm.r + 1, rm.c));
            if (rm.c < 6 && e != null && e.draw[0] - rm.draw[3] - 1 != 3) { System.out.println("AUDIT band gap " + rm.id + "-" + e.id + " is " + (e.draw[0] - rm.draw[3] - 1)); problems++; }
            if (rm.r < 6 && s != null && s.draw[2] - rm.draw[5] - 1 != 3) { System.out.println("AUDIT band gap " + rm.id + "-" + s.id + " is " + (s.draw[2] - rm.draw[5] - 1)); problems++; }
        }
        return problems;
    }

    /** Room templates already rebuilt to the phase 3 targets (REBUILD_PLAN.md); each new one is added here. */
    static final java.util.Set<Md15LabGen.Tpl> REBUILT = java.util.EnumSet.of(Md15LabGen.Tpl.CHEM, Md15LabGen.Tpl.SERVER, Md15LabGen.Tpl.TANK, Md15LabGen.Tpl.STORE, Md15LabGen.Tpl.GEN, Md15LabGen.Tpl.BIO, Md15LabGen.Tpl.ARM, Md15LabGen.Tpl.SPAWN, Md15LabGen.Tpl.CAPTURE);

    /**
     * Phase 3 targets per rebuilt room: at least half the floor used (a block somewhere in y WALK..WALK+5), a walkway at +5
     * (a deck at WALK+4 with 2 clear above, 40+ cells) reached by 8+ stair blocks, a piece 6+ high off the walls, and coin
     * crate spots on the floor and on the walkway.
     */
    static int fillAudit(Md15LabGen g) {
        int problems = 0;
        int w = Md15LabGen.WALK;
        for (Md15LabGen.Room rm : g.rooms.values()) {
            if (!REBUILT.contains(rm.tpl)) continue;
            int cells = 0, used = 0, deck = 0, stairs = 0, tall = 0;
            for (int x = rm.x0 + 1; x < rm.x0 + rm.sizeX - 1; x++)
                for (int z = rm.z0 + 1; z < rm.z0 + rm.sizeZ - 1; z++) {
                    cells++;
                    boolean any = false;
                    for (int y = w; y <= w + 5; y++) {
                        String st = g.get(x, y, z);
                        if (!g.air(x, y, z) && !st.startsWith("minecraft:light[")) any = true;
                        if (st.contains("_stairs")) stairs++;
                    }
                    if (any) used++;
                    if (!g.air(x, w + 4, z) && g.air(x, w + 5, z) && g.air(x, w + 6, z)) deck++;
                    boolean inner = x > rm.x0 + 3 && x < rm.x0 + rm.sizeX - 4 && z > rm.z0 + 3 && z < rm.z0 + rm.sizeZ - 4;
                    if (inner && !g.air(x, w + 6, z) && !g.get(x, w + 6, z).startsWith("minecraft:light[")) tall++;
                }
            int floorCrates = 0, deckCrates = 0;
            for (int[] c : rm.crates) { if (c[1] == w) floorCrates++; else if (c[1] >= w + 5) deckCrates++; }
            double cover = used / (double) cells;
            String why = "";
            if (cover < 0.5) why += " cover " + Math.round(cover * 100) + "%";
            if (deck < 40) why += " deck " + deck;
            if (stairs < 8) why += " stairs " + stairs;
            if (tall == 0) why += " no tall piece";
            if (floorCrates == 0 || deckCrates == 0) why += " crates floor " + floorCrates + " deck " + deckCrates;
            System.out.println("fill " + rm.id + " " + rm.tpl + " " + rm.sizeX + "x" + rm.sizeZ + " rot " + rm.rot + " doors N" + rm.doors[Md15LabGen.N] + " E" + rm.doors[Md15LabGen.E] + " S" + rm.doors[Md15LabGen.SO] + " W" + rm.doors[Md15LabGen.W] + ": cover " + Math.round(cover * 100) + "%, deck " + deck + ", stairs " + stairs + ", crates " + floorCrates + "+" + deckCrates);
            if (!why.isEmpty()) { System.out.println("AUDIT fill " + rm.id + ":" + why); problems++; }
        }
        return problems;
    }

    /** Checks the things the per-room audit needs: doors line up and are clear, floors walkable, crates placeable, spawns, stacks, floaters. */
    static void audit(Md15LabGen g) {
        int problems = 0;
        // doors
        for (Md15LabGen.Door d : g.doors) {
            int[] b = d.box;
            int blocked = 0, noFloor = 0;
            for (int x = b[0]; x <= b[3]; x++)
                for (int z = b[2]; z <= b[5]; z++) {
                    for (int y = b[1]; y <= b[4]; y++) if (!g.air(x, y, z)) blocked++;
                    if (!solid(g.get(x, b[1] - 1, z))) noFloor++;
                }
            boolean shouldBeClear = d.kind.equals("RING") && !d.id.startsWith("E_");
            if ((shouldBeClear && blocked > 0) || noFloor > 0) {
                System.out.println("AUDIT door " + d.id + " " + d.kind + " blocked=" + blocked + " noFloor=" + noFloor);
                problems++;
            }
            if (!shouldBeClear && blocked == 0) { System.out.println("AUDIT door " + d.id + " should be closed but is open"); problems++; }
            // the approach on both sides: 3 blocks into each room must be walkable (air at y64..65, solid floor)
            boolean alongX = d.ns;
            for (int side = 0; side < 2; side++) {
                int clearBad = 0;
                for (int k = 1; k <= 3; k++)
                    for (int a = (alongX ? b[0] : b[2]); a <= (alongX ? b[3] : b[5]); a++) {
                        int x = alongX ? a : (side == 0 ? b[0] - k : b[3] + k);
                        int z = alongX ? (side == 0 ? b[2] - k : b[5] + k) : a;
                        if (d.id.startsWith("E_")) {
                            // entrance: one side is the stub
                        }
                        if (!g.air(x, 64, z) || !g.air(x, 65, z) || !solid(g.get(x, 63, z))) clearBad++;
                    }
                if (clearBad > 0) { System.out.println("AUDIT door " + d.id + " approach side " + side + " has " + clearBad + " blocked/holed cells"); problems++; }
            }
        }
        problems += shellAudit(g);
        problems += sizeAudit(g);
        problems += bandAudit(g);
        problems += fillAudit(g);
        // spawns
        for (Md15LabGen.Spawn s : g.spawns) {
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    int x = s.x() + dx, z = s.z() + dz;
                    if (!g.air(x, s.y(), z) || !g.air(x, s.y() + 1, z) || !solid(g.get(x, s.y() - 1, z))) {
                        System.out.println("AUDIT spawn " + s.id() + " cell " + x + "," + z + " not standable");
                        problems++;
                    }
                }
        }
        // crate spots
        int spots = 0;
        for (Md15LabGen.Room rm : g.rooms.values()) {
            int ok = 0;
            for (int[] c : rm.crates) {
                String at = g.get(c[0], c[1], c[2]), below = g.get(c[0], c[1] - 1, c[2]);
                boolean good = replaceable(at) && (solid(below) || at.contains("slab"));
                if (!good) { System.out.println("AUDIT crate " + rm.id + " " + c[0] + "," + c[1] + "," + c[2] + " at=" + at + " below=" + below); problems++; }
                else ok++;
            }
            spots += ok;
            System.out.println("room " + rm.id + " " + rm.type + "/" + rm.tpl + " rot" + rm.rot + " '" + rm.name + "' crate spots " + ok + "/" + rm.crates.size() + (rm.droppedCrates.isEmpty() ? "" : " dropped(in door lanes) " + rm.droppedCrates.stream().map(a -> a[0] + "," + a[1]).toList()));
        }
        // capture stacks: 3x3x2 + 1 above clear, floor solid
        List<Md15LabGen.Cp> all = new ArrayList<>(g.capturePoints);
        all.add(g.core);
        for (Md15LabGen.Cp c : all) {
            int bad = 0;
            for (int dx = -2; dx <= 2; dx++)
                for (int dz = -2; dz <= 2; dz++) {
                    for (int y = c.y(); y <= c.y() + 2; y++) if (!g.air(c.x() + dx, y, c.z() + dz)) bad++;
                    if (!solid(g.get(c.x() + dx, c.y() - 1, c.z() + dz))) bad++;
                }
            if (bad > 0) { System.out.println("AUDIT stack " + c.id() + " area not clear/flat: " + bad); problems++; }
        }
        // floating blocks: non-air with no non-air neighbour at all
        int floaters = 0;
        for (int x = Md15LabGen.MIN_X + 1; x < Md15LabGen.MAX_X; x++)
            for (int z = Md15LabGen.MIN_Z + 1; z < Md15LabGen.MAX_Z; z++)
                for (int y = Md15LabGen.MIN_Y + 1; y < Md15LabGen.MAX_Y; y++) {
                    if (g.air(x, y, z)) continue;
                    String s = g.get(x, y, z);
                    if (s.startsWith("minecraft:light[")) continue;
                    if (g.air(x + 1, y, z) && g.air(x - 1, y, z) && g.air(x, y + 1, z) && g.air(x, y - 1, z) && g.air(x, y, z + 1) && g.air(x, y, z - 1)) {
                        if (floaters < 20) System.out.println("AUDIT floating " + s + " at " + x + "," + y + "," + z);
                        floaters++;
                    }
                }
        if (floaters > 0) problems++;
        System.out.println("crate spots total " + spots + ", floaters " + floaters + ", problems " + problems);
    }
}
