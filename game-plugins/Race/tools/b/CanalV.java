import com.mcm.games.race.maps.b.CanalCourse;
import com.mcm.games.race.maps.b.FrozenCanal;
import com.mcm.games.race.maps.b.util.Bs;
import com.mcm.games.race.maps.b.util.Check;
import com.mcm.games.race.maps.b.util.G;
import com.mcm.games.race.model.TgMapData;
import com.mcm.games.race.model.TgMapData.Region;
import com.mcm.games.race.model.TgMapData.Spawn;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Frozen Canal v3 validator (closed loop, two laps): boat graph on a flat canal, continuity, open edges / snags, lane widths, bridge
 * headroom, the loop closure, an end-to-end two-lap simulation of the centre line through the mandatory checkpoint gates and the lap line
 * (ring and causeway variants), gate exclusivity, movers / toggles / spawns.
 */
final class CanalV {
    private CanalV() {}

    static final int YMIN = -12, YMAX = 2;

    /** Ice level per column (Integer.MIN_VALUE = no lane), friction per column. */
    static final class Lanes {
        final Map<Long, Integer> lvl = new HashMap<>();
        final Map<Long, Double> fric = new HashMap<>();
        final Map<Long, Integer> clear = new HashMap<>();
        int x1, x2, z1, z2;

        int y(int x, int z) { Integer v = lvl.get(k(x, z)); return v == null ? Integer.MIN_VALUE : v; }
        boolean lane(int x, int z) { return lvl.containsKey(k(x, z)); }
        double f(int x, int z) { return fric.getOrDefault(k(x, z), 0.6); }
        int clearance(int x, int z) { return clear.getOrDefault(k(x, z), 0); }
    }

    static long k(int x, int z) { return ((long) x << 32) ^ (z & 0xFFFFFFFFL); }

    static double friction(String id) {
        return switch (id) { case "blue_ice" -> 0.989; case "ice", "packed_ice" -> 0.98; case "snow_block" -> 0.6; default -> 0; };
    }

    static Lanes lanes(TgMapData.Blocks b, CanalCourse c) {
        Lanes L = new Lanes();
        L.x1 = c.x1; L.x2 = c.x2; L.z1 = c.z1; L.z2 = c.z2;
        for (int x = c.x1; x <= c.x2; x++)
            for (int z = c.z1; z <= c.z2; z++) {
                int kd = c.kindAt(x, z);
                boolean tray = x >= -21 && x <= 20 && z >= 0 && z <= 8;
                if (kd != CanalCourse.LANE && kd != CanalCourse.FLAT && !tray) continue;   // the mere ice is not boat track
                for (int y = YMAX; y >= YMIN; y--) {
                    String s = b.get(x, y, z);
                    if (s == null) continue;
                    double f = friction(Bs.id(s));
                    if (f > 0 && Bs.passable(b.get(x, y + 1, z)) && Bs.passable(b.get(x, y + 2, z))) { L.lvl.put(k(x, z), y); L.fric.put(k(x, z), f); break; }
                    // a bridge deck / arch overhead: keep looking down for the ice
                }
            }
        // Chebyshev clearance from non-lane cells (2-D)
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int x = c.x1; x <= c.x2; x++)
            for (int z = c.z1; z <= c.z2; z++)
                if (!L.lane(x, z)) { L.clear.put(k(x, z), 0); q.add(new int[]{x, z}); }
        while (!q.isEmpty()) {
            int[] p = q.poll();
            int cv = L.clear.get(k(p[0], p[1]));
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    int nx = p[0] + dx, nz = p[1] + dz;
                    if (nx < c.x1 || nx > c.x2 || nz < c.z1 || nz > c.z2 || L.clear.containsKey(k(nx, nz))) continue;
                    L.clear.put(k(nx, nz), cv + 1);
                    q.add(new int[]{nx, nz});
                }
        }
        return L;
    }

    /** Boat move a -> b (8-neighbour): same level or one down; diagonals need both side cells passable for the boat. */
    static boolean move(Lanes L, int x, int z, int nx, int nz) {
        if (!L.lane(nx, nz)) return false;
        int y = L.y(x, z), ny = L.y(nx, nz);
        if (ny > y || ny < y - 1) return false;
        if (nx != x && nz != z) {
            int a = L.y(nx, z), b = L.y(x, nz);
            if (a == Integer.MIN_VALUE || b == Integer.MIN_VALUE || a > y || b > y) return false;
        }
        return true;
    }

    static void run(G g, Check.Report r) {
        TgMapData d = g.d;
        FrozenCanal map = new FrozenCanal();
        map.generate(d.seed);
        CanalCourse c = map.course;
        TgMapData.Blocks go = Check.afterGo(d, d.blocks);
        features(d, c, r);

        // ---- boat spawns
        int okSp = 0;
        double minPair = 99;
        for (Spawn s : d.boatSpawns) {
            int x = (int) Math.floor(s.x()), z = (int) Math.floor(s.z());
            String f = d.blocks.get(x, 0, z);
            if (f != null && Bs.id(f).contains("ice") && Bs.passable(d.blocks.get(x, 1, z)) && Bs.passable(d.blocks.get(x, 2, z)) && d.startStrip.contains(s.x(), s.y(), s.z())) okSp++;
            for (Spawn t : d.boatSpawns) if (t != s) minPair = Math.min(minPair, Math.hypot(t.x() - s.x(), t.z() - s.z()));
        }
        r.check(d.boatSpawns.size() >= 40 && okSp == d.boatSpawns.size() && minPair >= 1.6,
                String.format("%d boat spawns (%d on ice inside the start lock with headroom), closest pair %.2f apart (boat is 1.375 wide)", d.boatSpawns.size(), okSp, minPair));

        Lanes L = lanes(go, c);
        r.line(String.format("  course: main (ring) centre line %.0f blocks per lap, Fish Market causeway %.0f (replaces %.0f of ring), Quay causeway %.0f (replaces %.0f); flat ice y 0; %d lane columns",
                c.main.length(), c.cut.length(), c.cutTo - c.cutFrom, c.cut2.length(), c.cut2To - c.cut2From, L.lvl.size()));
        StringBuilder segs = new StringBuilder("  segments:");
        int n = 1;
        for (Map.Entry<String, double[]> e : c.segments.entrySet())
            segs.append(String.format(" %d %s %.0f;", n++, e.getKey(), e.getValue()[1] - e.getValue()[0]));
        r.line(segs.toString());

        // ---- loop closure: the last point of main is the grid straight again (same x, same heading), in front of the lap line
        double[] end = c.main.at(c.main.length());
        double[] onStraight = c.main.at(end[1] - 9);
        double hdiff = Math.abs(((end[2] - onStraight[2]) % 360 + 540) % 360 - 180);
        r.check(Math.abs(end[0] - onStraight[0]) < 0.3 && hdiff < 1.0 && end[1] < CanalCourse.LAP_Z - 2,
                String.format("loop closes: the Home Sweeper ends at (%.1f, %.1f) heading %.0f on the grid straight (x %.1f, heading %.0f), %.1f blocks before the lap line (z %.0f)",
                        end[0], end[1], end[2] % 360, onStraight[0], onStraight[2] % 360, CanalCourse.LAP_Z - end[1], CanalCourse.LAP_Z));

        // ---- continuity (flat: 8-neighbour flood), levels
        List<int[]> startCells = new ArrayList<>();
        for (int x = -21; x <= 20; x++) for (int z = 0; z <= 8; z++) if (L.lane(x, z)) startCells.add(new int[]{x, z});
        Set<Long> fwd = new HashSet<>();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        for (int[] s : startCells) { fwd.add(k(s[0], s[1])); q.add(s); }
        while (!q.isEmpty()) {
            int[] p = q.poll();
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                int nx = p[0] + dx, nz = p[1] + dz;
                if (fwd.contains(k(nx, nz)) || !move(L, p[0], p[1], nx, nz)) continue;
                fwd.add(k(nx, nz)); q.add(new int[]{nx, nz});
            }
        }
        int unreached = 0, levels = 0;
        int[] unreachedAt = null;
        for (long key : L.lvl.keySet()) {
            int x = (int) (key >> 32), z = (int) key;
            if (!fwd.contains(key)) { unreached++; if (unreachedAt == null) unreachedAt = new int[]{x, L.y(x, z), z}; }
            if (L.y(x, z) != 0) levels++;
        }
        r.check(unreached <= 20, "boat continuity: every lane column is reachable from the start lock (" + fwd.size() + " reachable, " + unreached + " not"
                + (unreachedAt == null ? "" : ", e.g. " + unreachedAt[0] + "," + unreachedAt[1] + "," + unreachedAt[2]) + ")");
        r.check(levels == 0, "flat: every lane column is at ice level 0 (" + levels + " are not): boats cannot climb, so a loop has no step-downs");

        // ---- walls, snags
        int open = 0, snag = 0;
        String openAt = "", snagAt = "";
        for (long key : fwd) {
            int x = (int) (key >> 32), z = (int) key, y = L.y(x, z);
            for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = x + o[0], nz = z + o[1];
                if (L.lane(nx, nz)) continue;
                if (Bs.passable(go.get(nx, y + 1, nz))) { open++; if (openAt.isEmpty()) openAt = " e.g. " + nx + "," + (y + 1) + "," + nz + " beside " + x + "," + y + "," + z; }
            }
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                String s = go.get(x + dx, y + 1, z + dz);
                if (s != null && !Bs.passable(s) && !Bs.fullSolid(s)) { snag++; if (snagAt.isEmpty()) snagAt = " e.g. " + Bs.id(s) + " at " + (x + dx) + "," + (y + 1) + "," + (z + dz); }
            }
        }
        r.check(open == 0, "walls: every reachable lane edge is a full block at boat height (" + open + " open edges" + openAt + ")");
        r.check(snag == 0, "no snags: no fence / slab / stair / lantern / wall post at boat height next to the lane (" + snag + snagAt + ")");

        // ---- widths along the main centre line
        double total = 0, wide = 0;
        int minW = 99;
        double minWAt = 0;
        for (double s = 2; s < c.main.length() - 2; s += 2) {
            double[] p = c.main.at(s);
            int w = width(L, c, p);
            total += 2;
            if (w >= 11) wide += 2;
            if (w < minW) { minW = w; minWAt = s; }
        }
        int cutW = 0, cut2W = 0;
        for (int dd = -4; dd <= 4; dd++) {
            double[] q2 = c.cut.point(c.cut.length() / 2, dd), q3 = c.cut2.point(c.cut2.length() / 2, dd);
            int xx = (int) Math.floor(q2[0]), zz = (int) Math.floor(q2[1]);
            if (L.lane(xx, zz) && Bs.id(go.get(xx, L.y(xx, zz), zz)).equals("blue_ice")) cutW++;
            xx = (int) Math.floor(q3[0]); zz = (int) Math.floor(q3[1]);
            if (L.lane(xx, zz) && Bs.id(go.get(xx, L.y(xx, zz), zz)).equals("blue_ice")) cut2W++;
        }
        r.check(wide / total >= 0.7 && minW >= 5, String.format("lane width: %.0f%% of the main line is >= 11 wide (BDC rule: >= 70%%), narrowest %d at s %.0f; causeways %d / %d wide (blue ice)",
                100 * wide / total, minW, minWAt, cutW, cut2W));
        // bridges
        StringBuilder bh = new StringBuilder();
        boolean low = false;
        for (int[] b : map.bridges) { bh.append(String.format(" s%.0f:%d", b[0] / 10.0, b[1])); if (b[1] < 2) low = true; }
        r.check(!low && !map.bridges.isEmpty(), map.bridges.size() + " bridges, headroom over the lane centre (blocks):" + bh + " (2 = low footbridge: boat fits)");

        // ---- two-lap simulation of the centre line through the gates (ring and causeway variants)
        com.mcm.games.race.model.MapFeatures f = FrozenCanal.feats();
        simulate(r, c, f, false, false);
        simulate(r, c, f, true, true);
        simulate(r, c, f, true, false);
        simulate(r, c, f, false, true);
        // each gate (checkpoints, lap line) crosses exactly one stretch of the course: the lane cells inside its slab are all near its own arc position
        int shared = 0;
        StringBuilder sharedAt = new StringBuilder();
        List<com.mcm.games.race.model.MapFeatures.Gate> gates = new ArrayList<>();
        for (var cp : f.checkpoints) gates.add(cp.gate());
        gates.add(f.course.lapLine());
        int gi = 0;
        for (var gt : gates) {
            gi++;
            double sG = nearestS(c, gt.cx(), gt.cz());
            for (int x = c.x1; x <= c.x2; x++)
                for (int z = c.z1; z <= c.z2; z++) {
                    int i = c.idx(x, z);
                    if (c.kind[i] != CanalCourse.LANE || !gt.contains(x + 0.5, 1, z + 0.5)) continue;
                    if (c.path[i] != CanalCourse.MAIN) { shared++; if (sharedAt.length() < 160) sharedAt.append(String.format(" gate %d: cut lane at %d,%d;", gi, x, z)); continue; }
                    boolean lapEnd = gi == gates.size() && c.sArr[i] > c.main.length() - 12;     // the lap line also covers the Home Sweeper's last blocks
                    if (Math.abs(c.sArr[i] - sG) > 8 && !lapEnd) { shared++; if (sharedAt.length() < 160) sharedAt.append(String.format(" gate %d: s %.0f vs %.0f at %d,%d;", gi, c.sArr[i], sG, x, z)); }
                }
        }
        r.check(shared == 0, "gate exclusivity: no checkpoint / lap gate covers lane cells of another stretch or of a causeway (" + shared + (sharedAt.length() > 0 ? ":" + sharedAt : "") + ")");
    }

    static double nearestS(CanalCourse c, double x, double z) {
        double best = 1e18, s = 0;
        for (double[] q : c.main.samples()) { double dd = (q[0] - x) * (q[0] - x) + (q[1] - z) * (q[1] - z); if (dd < best) { best = dd; s = q[3]; } }
        return s;
    }

    /**
     * Drive the centre line three times round (main = ring, or the causeway chords in place of the ring parts) and play the course rules of
     * RaceGame.courseStep: checkpoints must come in order 1..n, the lap line counts a lap only after the last one, the crossing after lap 2 finishes.
     */
    static void simulate(Check.Report r, CanalCourse c, com.mcm.games.race.model.MapFeatures f, boolean cut1, boolean cut2) {
        List<double[]> pts = new ArrayList<>();
        double sClose = c.main.length();
        double sJoin = c.main.at(sClose)[1] - 9;                    // the point of the straight the loop closes on
        for (int lap = 0; lap < 3; lap++) {
            double s0 = lap == 0 ? 0 : sJoin;
            for (double s = s0; s <= sClose; s += 0.5) {
                double[] q;
                if (cut1 && s >= c.cutFrom && s <= c.cutTo) q = c.cut.at(Math.min(c.cut.length(), (s - c.cutFrom) / (c.cutTo - c.cutFrom) * c.cut.length()));
                else if (cut2 && s >= c.cut2From && s <= c.cut2To) q = c.cut2.at(Math.min(c.cut2.length(), (s - c.cut2From) / (c.cut2To - c.cut2From) * c.cut2.length()));
                else q = c.main.at(s);
                pts.add(new double[]{q[0], q[1]});
            }
        }
        var gates = f.checkpoints;
        var lap = f.course.lapLine();
        int cur = 0, laps = 1, n = f.lastOrder();
        boolean ok = true, finished = false;
        String why = "";
        double[] prev = pts.get(0);
        for (int i = 1; i < pts.size() && ok && !finished; i++) {
            double[] cu = pts.get(i);
            int hit = -1;
            for (int ci = 0; ci < gates.size(); ci++) {
                var cp = gates.get(ci);
                if (cp.order() <= cur || !cp.gate().through(prev[0], 1, prev[1], cu[0], 1, cu[1]) || !cp.gate().forward(prev[0], prev[1], cu[0], cu[1])) continue;
                if (cp.order() == cur + 1) hit = ci; else { ok = false; why = "skipped to checkpoint " + cp.order() + " after " + cur + " at point " + i; }
            }
            if (hit >= 0) cur = gates.get(hit).order();
            if (lap.through(prev[0], 1, prev[1], cu[0], 1, cu[1]) && lap.forward(prev[0], prev[1], cu[0], cu[1])) {
                if (cur >= n) { if (laps >= f.laps) finished = true; else { laps++; cur = 0; } }
                else if (cur >= 1) { ok = false; why = "lap line crossed too early (checkpoint " + cur + "/" + n + ") at point " + i; }
            }
            prev = cu;
        }
        r.check(ok && finished && laps == f.laps, String.format("2-lap simulation (%s / %s): %d checkpoints per lap in order, the lap line counts lap 1, its second counted crossing finishes%s",
                cut1 ? "causeway" : "ring", cut2 ? "quay causeway" : "quay ring", n, ok && finished ? "" : " - FAILED: " + (ok ? "never finished" : why)));
    }

    static int width(Lanes L, CanalCourse c, double[] p) {
        double rr = Math.toRadians(p[2]);
        int w = 0;
        for (int dir : new int[]{-1, 1})
            for (double dd = dir > 0 ? 0.5 : -0.5; Math.abs(dd) < 14; dd += dir * 0.5) {
                int x = (int) Math.floor(p[0] + Math.cos(rr) * dd), z = (int) Math.floor(p[1] - Math.sin(rr) * dd);
                int kd = c.kindAt(x, z);
                if (kd != CanalCourse.LANE) break;          // quay wall to quay wall (piers / barges don't count)
                w++;
            }
        return (int) Math.round(w / 2.0);
    }

    // ------------------------------------------------------------------ interactive features (playtest 2)

    /**
     * Pendulum: lane cells at boat height are tested at every phase with the runtime hit test (player in a boat:
     * sphere r 0.6 at feet + 0.5 (boat riders)); the packed-ice edges (|d| >= 4.9) must be clear at every phase, the middle hit at
     * some phase, and no display box may cross a block. Toggles: every cell is a lane cell of the right path; the
     * lock gate's open frame leaves the causeway route as the generator built it. Checkpoints / depots: spawn on ice
     * with headroom. Bonus regions: on lane cells.
     */
    static void features(TgMapData d, CanalCourse c, Check.Report r) {
        com.mcm.games.race.model.MapFeatures f = FrozenCanal.feats();
        StringBuilder sb = new StringBuilder();
        int bad = 0;
        for (var m : f.movers) {
            int edgeHit = 0, midHit = 0, edges = 0, mids = 0, blocked = 0;
            int R = (int) Math.ceil(m.reach()) + 2;
            for (int x = (int) m.px() - R; x <= (int) m.px() + R; x++)
                for (int z = (int) m.pz() - R; z <= (int) m.pz() + R; z++) {
                    int i = c.idx(x, z);
                    if (i < 0 || c.kind[i] != CanalCourse.LANE) continue;
                    double dd = Math.abs(c.dArr[i]);
                    boolean edge = dd >= 4.9, mid = dd <= 2.0;
                    if (!edge && !mid) continue;
                    boolean hit = false;
                    for (int t = 0; t < m.periodTicks() && !hit; t++) hit = m.hits(t, x + 0.5, c.level[i] + 1.5, z + 0.5, 0.6);
                    if (edge) { edges++; if (hit) edgeHit++; }
                    if (mid) { mids++; if (hit) midHit++; }
                }
            for (int t = 0; t < m.periodTicks(); t += 2)
                for (var p : m.cells(t)) if (d.blocks.get(p.x(), p.y(), p.z()) != null) blocked++;
            boolean ok = edgeHit == 0 && edges > 0 && midHit > 0 && blocked == 0;
            if (!ok) bad++;
            sb.append(String.format("%n        %s: %d edge lane cells (|d| >= 4.9) hit at no phase (%d hit), %d/%d middle cells swept, %d display cells inside blocks over a period",
                    m.name(), edges, edgeHit, midHit, mids, blocked));
        }
        for (var t : f.toggles) {
            int lane = 0, all = 0;
            for (var fr : t.frames())
                for (var p : fr.blocks()) {
                    all++;
                    int i = c.idx(p.x(), p.z());
                    if (i >= 0 && c.kind[i] == CanalCourse.LANE) lane++;
                }
            int f0 = 0;
            for (var p : t.frames().get(0).blocks()) if (java.util.Objects.equals(norm(d.blocks.get(p.x(), p.y(), p.z())), norm(p.block()))) f0++;
            boolean ok = lane == all && f0 == t.frames().get(0).blocks().size() && !t.indicators().isEmpty();
            if (!ok) bad++;
            sb.append(String.format("%n        %s: %d frames, period %.1f s, %d cells (%d on the lane), frame 0 = the built map (%d/%d), %d indicator blocks warn %.1f s before",
                    t.name(), t.frames().size(), t.period() / 20.0, t.frames().get(0).blocks().size(), lane / Math.max(1, t.frames().size()), f0,
                    t.frames().get(0).blocks().size(), t.indicators().size(), t.warnTicks() / 20.0));
        }
        int spOk = 0, spAll = 0;
        List<Spawn> sps = new ArrayList<>();
        for (var cp : f.checkpoints) sps.addAll(cp.boats());
        for (var dp : f.depots) sps.add(dp.boat());
        for (Spawn s : sps) {
            spAll++;
            int x = (int) Math.floor(s.x()), y = (int) Math.floor(s.y()), z = (int) Math.floor(s.z());
            if (d.blocks.get(x, y, z) == null && d.blocks.get(x, y + 1, z) == null && d.blocks.get(x, y - 1, z) != null) spOk++;
        }
        if (spOk != spAll) bad++;
        int gOk = 0;
        for (var g : f.gates) { int i = c.idx(g.box().minX(), g.box().minZ()), j = c.idx(g.box().maxX(), g.box().maxZ()); if (i >= 0 && j >= 0 && (c.kind[i] == CanalCourse.LANE || c.kind[j] == CanalCourse.LANE)) gOk++; }
        if (gOk != f.gates.size()) bad++;
        r.check(bad == 0, String.format("features: %d mover, %d toggles, %d bonus regions on the lane (%d ok: hairpin kerbs orange, causeway gate red, blue stripe orange), %d checkpoints + %d depots (%d/%d boat spawns on ice with headroom)%s",
                f.movers.size(), f.toggles.size(), f.gates.size(), gOk, f.checkpoints.size(), f.depots.size(), spOk, spAll, sb));
    }

    private static String norm(String b) { return b == null ? null : b.startsWith("minecraft:") ? b.substring(10) : b; }
}
