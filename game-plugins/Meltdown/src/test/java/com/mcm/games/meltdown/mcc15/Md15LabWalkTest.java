package com.mcm.games.meltdown.mcc15;

import junit.framework.TestCase;

import java.util.List;

/**
 * Owner 2026-12-18, tournament test of the Laboratory: rooms you could not leave, unconnected fences, a floating brewing
 * stand, crates stamped over a capture lab's stairs. Generates the whole map offline (no server) and checks it.
 */
public class Md15LabWalkTest extends TestCase {
    private static Md15LabGen lab;

    private static Md15LabGen lab() {
        if (lab == null) lab = Md15LabGen.generate();
        return lab;
    }

    /** Every spot a player can reach from a door or spawn can get back to one (walk, step, jump 1.25, drop). */
    public void testNoTrapPockets() {
        List<Md15LabWalk.Trap> traps = Md15LabWalk.traps(lab());
        assertTrue(traps.size() + " trapped spots, first: " + traps.subList(0, Math.min(10, traps.size())), traps.isEmpty());
    }

    /** The owner's spots: Storage Bay L53 (deck gap at 140,193 and the room under the deck) and the Generator Room slot at 223,146. */
    public void testReportedSpotsReachTheDoors() {
        Md15LabGen g = lab();
        assertFalse("store deck reaches the wall", g.air(140, Md15LabGen.WALK + 4, 193));
        List<Md15LabWalk.Trap> traps = Md15LabWalk.traps(g);
        for (int[] p : new int[][]{{138, 197}, {133, 199}, {223, 146}, {223, 140}})
            for (Md15LabWalk.Trap t : traps) assertFalse("trapped at " + p[0] + "," + p[1], t.x() == p[0] && t.z() == p[1]);
        // the way out from under the deck: past the last post, beside the barrel shelves
        assertFalse("under-deck exit found", Md15LabWalk.pathTo(g, 140, Md15LabGen.WALK, 197).isEmpty());
    }

    public void testFencesAndPanesConnected() {
        int[] n = new int[2];
        StringBuilder bad = new StringBuilder();
        lab().forEach((x, y, z, st) -> {
            if (!Md15LabGen.isFence(st)) return;
            n[0]++;
            if (!(st.contains("north=") && st.contains("east=") && st.contains("south=") && st.contains("west="))) bad.append(st).append(" at ").append(x).append(',').append(y).append(',').append(z).append("; ");
            if (st.contains("=true")) n[1]++;
        });
        assertEquals("fences without connection states", "", bad.toString());
        assertTrue("fences in the map", n[0] > 0);
        assertTrue("fences join their neighbours", n[1] == n[0]);
    }

    /** Brewing stands, pots and other small props stand on a full block top. */
    public void testPropsSupported() {
        Md15LabGen g = lab();
        StringBuilder bad = new StringBuilder();
        g.forEach((x, y, z, st) -> {
            if (!Md15LabGen.needsSupport(st)) return;
            double[] below = Md15LabWalk.shapeOf(g.get(x, y - 1, z));
            if (below == null || below[1] < 1 || below[0] > 0) bad.append(st).append(" at ").append(x).append(',').append(y).append(',').append(z).append("; ");
        });
        assertEquals("", bad.toString());
    }

    /** Capture lab L24: the SE raised corner's stair foot is whole (a crate used to stand in it). */
    public void testCaptureStairsWhole() {
        Md15LabGen g = lab();
        for (int x = 178; x <= 180; x++) assertTrue(g.get(x, Md15LabGen.WALK, 88).contains("stone_brick_stairs"));
        for (int x = 165; x <= 167; x++) assertTrue(g.get(x, Md15LabGen.WALK, 89).contains("stone_brick_stairs"));
    }
}
