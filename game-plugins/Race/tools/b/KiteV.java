import com.mcm.games.race.maps.b.KiteCourse;
import com.mcm.games.race.maps.b.KiteCourse.Hole;
import com.mcm.games.race.maps.b.KiteCourse.K;
import com.mcm.games.race.maps.b.KiteCourse.Piece;
import com.mcm.games.race.maps.b.KiteCourse.Screen;
import com.mcm.games.race.maps.b.KiteCourse.Tube;
import com.mcm.games.race.maps.b.KiteFestival;
import com.mcm.games.race.maps.b.util.Bs;
import com.mcm.games.race.maps.b.util.Check;
import com.mcm.games.race.maps.b.util.G;
import com.mcm.games.race.model.TgMapData;
import com.mcm.games.race.model.TgMapData.Region;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;

/** Kite Festival v3: course sealing, gates, tunnels, hazard lid, boosts, checkpoints, finish arch, SAFE / FAST glide lines (vanilla elytra model). */
final class KiteV {
    private KiteV() {}

    /** Expert habit: fire a rocket whenever the glide drops under this many blocks/tick (1.15 = 23 b/s; v2 used 1.4, which needs 8 rockets with the higher orange line). */
    static final double EXPERT = KiteGlide.env("KITE_EAGER", 1.15);
    static KiteGlide.Flight lastSafe, lastFast, lastHard;
    /** Seconds before the first glide step: 0.4 s free fall off the gantry (the floor drops at GO, audit N2) + 0.5 s reaction. */
    static final double START_S = 0.5;

    static void run(G g, Check.Report r) {
        TgMapData d = g.d;
        TgMapData.Blocks go = Check.afterGo(d, d.blocks);
        lastBlocks = go;
        r.line(String.format("  course: centre line %.0f blocks (4 legs, 3 hairpin chambers r 55 / half width 26), %d gates + 2 tubes, gantry floor y %d -> landing meadow y %d, %d hazard boxes outside the canyon",
                KiteCourse.LEN, KiteCourse.SCREENS.size(), KiteCourse.GANTRY_Y, KiteCourse.FIELD_Y, d.hazardRegions.size()));
        gantry(d, go, r);
        screens(d, go, r);
        tubes(go, r);
        seal(d, go, r);
        r.line(KiteGlide.table());

        int rk = 2 + KiteFestival.EXTRA_ROCKETS;
        List<KiteGlide.Wp> safe = line(0, false, false), safeR = line(0, true, true), fast = line(1, true, true), fast0 = line(1, false, false);
        r.line("  lines (start: the floor drops at GO, 0.4 s free fall + 0.5 s reaction; end: the finish arch plane, z " + KiteCourse.FINISH_Z + "):");
        double ts = fly(r, "SAFE  lime openings, outside of the hairpins, 15x15 tube, rings are passed without boost; NO rockets", go, d, safe, 0, false);
        double tsr = fly(r, "SAFE' same line with the 10 boost rings + rescue rockets when slow and low (" + rk + " available)", go, d, safeR, rk, true);
        lastSafe = flown;
        KiteGlide.EAGER = EXPERT;   // expert: a rocket whenever the glide drops under 28 b/s with the nose level or down
        double tf = fly(r, "FAST  MEDIUM line: orange openings above the lime, insides of the hairpins, 7x7 tube, boost rings where it passes them; a rocket whenever slower than 28 b/s", go, d, fast, rk, false);
        KiteGlide.EAGER = 0;
        lastFast = flown;
        double tf0 = fly(r, "FAST' same openings without rockets or boosts", go, d, fast0, 0, false);
        KiteGlide.EAGER = EXPERT;
        double th = fly(r, "HARD  HARD line: red 3x3 rings beside the lime (fire from the ring stack on), 1-wide mast slits; same rocket habit as FAST", go, d, line(2, true, true), rk, false);
        KiteGlide.EAGER = 0;
        lastHard = flown;
        r.line(String.format("        HARD line tightest clearance against the 0.6 gliding box: %.2f flown (3x3: 1.2 per side; the 1-wide slits 0.20 sideways)%s",
                lastHard.minClear, th > 0 ? String.format(", %.0f s", th) : " (informational, see above)"));
        // crash rule (feedback 3): a flown line that touches a block would be a crash
        r.check(lastSafe != null && lastSafe.minClear > 0 && lastFast != null && lastFast.minClear > 0,
                String.format("crash kills: the easy (SAFE') and medium (FAST) lines never touch a block (closest %.2f / %.2f); the hard line %.2f%s",
                        lastSafe == null ? -1 : lastSafe.minClear, lastFast == null ? -1 : lastFast.minClear, lastHard.minClear, lastHard.minClear > 0 ? "" : " (would crash - informational)"));
        {
            KiteGlide.Flight n0 = flownNoBoost;
            r.check(n0 != null && n0.ok && n0.minClear >= 2.0, String.format("SAFE no-rocket line (N3): closest clearance %.2f >= 2.0 (was 0.15) at %s", n0 == null ? -1 : n0.minClear, n0 == null ? "" : n0.minClearAt));
            r.check(lastFast.rockets <= 6, String.format("FAST line needs %d rockets with boosts (<= 6; was 8 without); %d boosts taken (SAFE' %d)", lastFast.rockets, lastFast.boosts, lastSafe.boosts));
            r.check(lastSafe.minFloorMargin >= 5, String.format("SAFE' lowest point %.1f above the floor (>= 5, the floor is a crash now)", lastSafe.minFloorMargin));
            boostSafety(r, lastSafe, "SAFE'");
            boostSafety(r, lastFast, "FAST");
        }
        sightlines(d, go, r);
        lid(d, go, r);
        arches(go, r);
        finish(d, go, r);
        checkpoints(d, go, r);
        movers(r);
        features(d, r);
        if ((ts > 0 || tsr > 0) && tf > 0) {
            double base = tsr > 0 ? tsr : ts;
            r.line(String.format("        the boost rings sit on the lime openings, so the safe line gains a lot too: SAFE' with boosts %.0f s, FAST %.0f s (%.0f%% faster); SAFE without boosts or rockets %.0f s", base, tf, 100 * (1 - tf / base), ts));
            r.check(ts <= 0 || tf <= ts * 0.8, String.format("fast line saves %.0f%% vs the plain safe line without boosts (>= 20%%)", ts <= 0 ? 0 : 100 * (1 - tf / ts)));
            double med = base * 1.2 + 1.5 * 8, weak = base * 1.35 + 4 * 8;
            r.line(String.format("  time profile: expert FAST %.0f s (%s without rockets); safe line flown perfectly: %s without rockets, %.0f s with boosts;"
                    + " median (safe line, 20%% slower flying than the model pilot, 1-2 landings at ~8 s) ~%.0f s; weak (35%% slower, 3-5 landings) ~%.0f s -> cut off by the time skip (half finished -> 20 s left; round 300 s). Targets: expert 35-42, median 70-85.",
                    tf, tf0 > 0 ? String.format("%.0f s", tf0) : "not flyable", ts > 0 ? String.format("%.0f s", ts) : "short of height at the S-canyon", base, med, weak));
            r.check(tf >= 33 && tf <= 45, String.format("expert time %.0f s within 33-45 s", tf));
        }
        hazards(d, r);
        // gate spacing along the course
        List<Double> ss = new ArrayList<>();
        for (Screen sc : KiteCourse.SCREENS) ss.add(sc.s());
        ss.sort(Double::compare);
        double gap = 0, at = 0;
        for (int i = 1; i < ss.size(); i++) if (ss.get(i) - ss.get(i - 1) > gap) { gap = ss.get(i) - ss.get(i - 1); at = ss.get(i - 1); }
        r.line(String.format("        largest gap between gates: %.0f blocks after s %.0f (%s; hairpins have no gates, the turn itself is the obstacle)", gap, at, KiteCourse.segment(at + 1)));
    }

    static KiteGlide.Flight flown;

    static KiteGlide.Flight flownNoBoost;

    static double fly(Check.Report r, String name, TgMapData.Blocks go, TgMapData d, List<KiteGlide.Wp> wps, int rockets, boolean rescue) {
        if (System.getenv("KITE_TRACE") != null && name.startsWith(System.getenv("KITE_TRACE"))) KiteGlide.TRACE = new StringBuilder();
        KiteGlide.Flight f = KiteGlide.fly(go, d.voidY, wps, 0.25, 8, rockets, rescue, 6);
        if (KiteGlide.TRACE != null) {
            try { java.nio.file.Files.writeString(java.nio.file.Path.of("tools/b/out/kite_trace.txt"), KiteGlide.TRACE); } catch (java.io.IOException ignored) { }
            KiteGlide.TRACE = null;
        }
        flown = f;
        if (name.startsWith("SAFE  ")) flownNoBoost = f;
        double t = START_S + f.time;
        boolean hz = false;
        for (double[] p : f.pts) { for (Region h : d.hazardRegions) if (h.contains(p[0], p[1], p[2])) { hz = true; break; } if (hz) break; }
        if (hz) { f.ok = false; f.notes.add("flies into a hazard box"); }
        String msg = String.format("%s: %.0f blocks flown, total %.1f s (flight %.1f s, avg %.0f b/s), speed %.0f..%.0f b/s, %d rockets, gates %d/%d, %d boosts, closest clearance %.2f, lowest %.1f above the floor%s",
                name, f.length, t, f.time, f.length / Math.max(0.1, f.time), f.minSpeed, f.maxSpeed, f.rockets, f.gatesOk, f.gates, f.boosts, f.minClear, f.minFloorMargin,
                f.notes.isEmpty() ? "" : "; " + String.join("; ", f.notes));
        if (rockets == 0 || name.startsWith("HARD")) r.line("  info  " + msg + (f.ok ? "" : "  (informational: the course is built to be flown with rockets)"));
        else r.check(f.ok, msg);
        if (System.getenv("KITE_SPLITS") != null) r.line("        splits: " + String.join(", ", f.splits));
        return f.ok ? t : -1;
    }

    // ------------------------------------------------------------------ lines

    static Hole pick(Screen sc, int mode) {
        if (mode == 2) for (K k : new K[]{K.NEEDLE, K.BRUTAL, K.FAST, K.SAFE, K.FINISH}) { Hole h = sc.get(k); if (h != null) return h; }
        if (mode == 1) for (K k : new K[]{K.FAST, K.SAFE, K.FINISH}) { Hole h = sc.get(k); if (h != null) return h; }
        for (K k : new K[]{K.SAFE, K.FINISH}) { Hole h = sc.get(k); if (h != null) return h; }
        return sc.holes().get(0);
    }

    static final List<String> ROCKET_GATES = System.getenv("KITE_RG") != null ? List.of(System.getenv("KITE_RG").split(",")) : List.of("low arch");   // measured: the expert needs no other mark (6 rockets in all, see the report)

    /** mode 0 = EASY (lime), 1 = MEDIUM (orange), 2 = HARD (red 3x3 rings and 1-wide slits; orange where a gate has no red). */
    static List<KiteGlide.Wp> line(int mode, boolean rockets, boolean boosts) {
        boolean fast = mode >= 1;
        List<Object[]> e = new ArrayList<>();
        e.add(new Object[]{14.5, KiteGlide.Wp.at(KiteCourse.LA, 7.5, KiteCourse.GANTRY_Y + 1)});
        for (Screen sc : KiteCourse.SCREENS) {
            Hole h = pick(sc, mode);
            double s = sc.s();
            KiteGlide.Wp w;
            if (h.slot()) {
                double y = fast ? KiteCourse.fastY(s) : KiteCourse.safeY(s);
                w = KiteGlide.Wp.gate(h.cx(), sc.z() + 0.5, y, KiteCourse.floorY(s) + 1.05, KiteCourse.crestY(s) - 0.65, sc.name());
            } else w = KiteGlide.Wp.gate(h.cx(), sc.z() + 0.5, h.feetMid(), h.feetMin(), h.feetMax(), sc.name());
            if (rockets && fast && ROCKET_GATES.contains(sc.name())) w = w.withRocket();
            if (KiteFestival.refillHole(sc, h)) w = w.withRefill(KiteFestival.REFILL);
            if (boosts) for (KiteCourse.Ring ring : KiteCourse.RINGS) if (!ring.freestanding() && ring.name().equals(sc.name())) w = w.withBoost(ring.cy());
            e.add(new Object[]{s, w});
        }
        for (KiteCourse.Ring ring : KiteCourse.RINGS) {
            if (!ring.freestanding()) continue;
            double s = KiteCourse.sOn(ring.leg(), ring.cz() - 0.5);
            if (fast && KiteCourse.fastY(s) - KiteCourse.safeY(s) > 11) { e.add(new Object[]{s, KiteGlide.Wp.at(ring.cx() + 13, ring.cz(), KiteCourse.fastY(s))}); continue; }   // too far above the safe line for the ring: flies round the frame
            double py = Math.max(ring.cy() - 5.0, Math.min(ring.cy() + 4.0, fast ? KiteCourse.fastY(s) : KiteCourse.safeY(s)));
            KiteGlide.Wp w = KiteGlide.Wp.gate(ring.cx(), ring.cz(), py, ring.cy() - 7.5 + 0.05, ring.cy() + 7.5 - 0.65, ring.name());
            if (boosts) w = w.withBoost(ring.cy());
            e.add(new Object[]{s, w});
        }
        for (Tube t : KiteCourse.TUBES) {
            if ((t.k() == K.FAST) != fast) continue;
            for (int i = 1; i < t.path().length - 1; i++) {
                double z = t.path()[i][0];
                double x = t.x0(z) + t.inner() / 2.0, b = t.y0(z);
                e.add(new Object[]{KiteCourse.sOn(1, z), KiteGlide.Wp.gate(x, z + 0.5, b + (t.inner() - 0.6) / 2, b + 0.05, b + t.inner() - 0.65, t.name() + " bend " + i)});
            }
        }
        for (int i = 1; i < KiteCourse.PIECES.size(); i += 2) {
            Piece p = KiteCourse.PIECES.get(i);
            int steps = 12;
            for (int k = 0; k <= steps; k++) {
                double t = p.len() * k / steps;
                double[] xz = KiteCourse.atRadius(p, t, fast ? KiteCourse.R_FAST : KiteCourse.R_SAFE);
                double s = p.s0() + t;
                KiteGlide.Wp w = KiteGlide.Wp.at(xz[0], xz[1], fast ? KiteCourse.fastY(s) : KiteCourse.safeY(s));
                if (false && rockets && (k == 1 || k == 4 || k == 7 || k == 10)) w = w.withRocket();   // boosts through each hairpin (fired only when slow)
                e.add(new Object[]{s, w});
            }
        }
        if (rockets && fast) e.add(new Object[]{30.0, KiteGlide.Wp.at(KiteCourse.LA, KiteCourse.Z_START + 30, KiteCourse.fastY(30)).withRocket()});   // the orange line holds height: a rocket right after the drop
        // the finish arch: through the whole cross-section plane, under the chequered band
        double sf = KiteCourse.sOn(3, KiteCourse.FINISH_Z);
        double bandBottom = Math.ceil(Math.max(KiteCourse.safeY(sf), KiteCourse.fastY(sf)) + 10);
        double fy = fast ? KiteCourse.fastY(sf) : KiteCourse.safeY(sf);
        e.add(new Object[]{sf, KiteGlide.Wp.gate(KiteCourse.LD, KiteCourse.FINISH_Z + 0.5, fy, KiteCourse.FIELD_Y + 1.05, bandBottom - 0.65, "finish arch")});
        e.sort(Comparator.comparingDouble(o -> (Double) o[0]));
        List<KiteGlide.Wp> out = new ArrayList<>();
        for (Object[] o : e) out.add((KiteGlide.Wp) o[1]);
        return out;
    }

    /** A boost must not drive the line into a wall: every flown point within 40 path blocks after a boost keeps clearance. */
    static void boostSafety(Check.Report r, KiteGlide.Flight f, String name) {
        double worst = 99;
        for (int bi : f.boostIdx) {
            double s0 = f.pts.get(Math.min(bi, f.pts.size() - 1))[4];
            for (int i = bi; i < f.pts.size() && f.pts.get(i)[4] <= s0 + 40; i++) {
                double[] p = f.pts.get(i);
                worst = Math.min(worst, KiteGlide.clearance(lastBlocks, p[0], p[1], p[2]));
            }
        }
        r.check(worst > 0.5, String.format("%s: no wall contact within 40 blocks after any of its %d boosts (closest %.2f)", name, f.boostIdx.size(), f.boostIdx.isEmpty() ? 99.0 : worst));
    }

    static TgMapData.Blocks lastBlocks;

    // ------------------------------------------------------------------ checks

    static void gantry(TgMapData d, TgMapData.Blocks go, Check.Report r) {
        int removed = 0;
        for (TgMapData.Pos p : d.dropFloor) if (go.get(p.x(), p.y(), p.z()) == null) removed++;
        int f = KiteCourse.floorY(10), under = 0;
        for (TgMapData.Pos p : d.dropFloor) for (int y = f + 2; y < p.y(); y++) if (d.blocks.get(p.x(), y, p.z()) != null) under++;
        r.check(removed == d.dropFloor.size() && under == 0, String.format("gantry floor (%d blocks) drops at GO (config elytra.floor-drop-delay-seconds 0) into the canyon: %d removed, %d blocks between it and the meadow %d below",
                d.dropFloor.size(), removed, under, KiteCourse.GANTRY_Y - f));
    }

    static void screens(TgMapData d, TgMapData.Blocks go, Check.Report r) {
        int bad = 0;
        StringBuilder sb = new StringBuilder();
        String seg = "";
        for (Screen sc : KiteCourse.SCREENS) {
            double s = sc.s();
            int f = KiteCourse.floorY(s), c = KiteCourse.crestY(s);
            double lx = KiteCourse.legX(sc.leg());
            int holeCells = 0, leak = 0, expect = 0;
            for (Hole h : sc.holes()) expect += h.slot() ? h.w() * (c - 1 - f) : h.w() * h.h();
            double hh = KiteCourse.hw(s) + 1;
            for (int x = (int) Math.floor(lx - hh); x <= (int) Math.floor(lx + hh); x++)
                for (int y = f + 1; y <= c; y++) {
                    if (!Bs.passable(go.get(x, y, sc.z()))) continue;
                    boolean inHole = false;
                    for (Hole h : sc.holes()) {
                        int y0 = h.slot() ? f + 1 : h.y0(), y1 = h.slot() ? c - 1 : h.y0() + h.h() - 1;
                        if (x >= h.x0() && x < h.x0() + h.w() && y >= y0 && y <= y1) inHole = true;
                    }
                    if (inHole) holeCells++;
                    else leak++;
                }
            boolean ok = leak == 0 && holeCells == expect;
            for (Hole h : sc.holes()) if (!h.slot() && (h.y0() < f + 4 || h.y0() + h.h() > c - 2)) { ok = false; sb.append(" [").append(sc.name()).append(" hole outside floor+4..crest-2]"); }
            if (!ok) bad++;
            if (!sc.seg().equals(seg)) { sb.append("\n        ").append(sc.seg()).append(":"); seg = sc.seg(); }
            sb.append(" ").append(sc.name()).append(String.format(" (s %.0f, floor %d crest %d: ", s, f, c));
            List<String> hs = new ArrayList<>();
            for (Hole h : sc.holes())
                hs.add(h.k().name().toLowerCase() + " " + (h.slot() ? h.w() + "-wide slot" : h.w() + "x" + h.h() + " y" + h.y0()) + String.format(" dx%+.0f", h.cx() - lx));
            sb.append(String.join(", ", hs)).append(leak > 0 ? "; LEAK " + leak : "").append(holeCells != expect ? "; hole cells " + holeCells + "/" + expect : "").append(")");
        }
        r.check(bad == 0, KiteCourse.SCREENS.size() + " gates seal the canyon wall to wall, floor to crest, except their openings (no floor door any more):" + sb);
        int three = 0, sepBad = 0, rows = 0, stacks = 0;
        double minSep = 99;
        StringBuilder lb = new StringBuilder();
        for (Screen sc : KiteCourse.SCREENS) {
            if (sc.style() == 2 || sc.holes().size() < 2) continue;
            java.util.Set<Integer> tiers = new java.util.HashSet<>();
            for (Hole h : sc.holes()) tiers.add(h.k().tier);
            if (tiers.size() == 3) three++;
            int f = KiteCourse.floorY(sc.s()), c = KiteCourse.crestY(sc.s());
            boolean side = true;
            for (int a = 0; a < sc.holes().size(); a++)
                for (int b = a + 1; b < sc.holes().size(); b++) {
                    Hole p = sc.holes().get(a), q = sc.holes().get(b);
                    int py0 = p.slot() ? f + 1 : p.y0(), py1 = p.slot() ? c - 1 : p.y0() + p.h() - 1, qy0 = q.slot() ? f + 1 : q.y0(), qy1 = q.slot() ? c - 1 : q.y0() + q.h() - 1;
                    int gx = Math.max(q.x0() - (p.x0() + p.w()), p.x0() - (q.x0() + q.w()));
                    int gy = Math.max(qy0 - (py1 + 1), py0 - (qy1 + 1));
                    int gap = Math.max(gx, gy);
                    if (gx < 0) side = false;
                    minSep = Math.min(minSep, gap);
                    if (gap < KiteCourse.GAP) { sepBad++; lb.append(" ").append(sc.name()).append(" ").append(p.k()).append("/").append(q.k()).append(" gap ").append(gap).append(";"); }
                }
            if (side) rows++; else stacks++;
        }
        r.check(sepBad == 0 && three >= 18, String.format("three lines (easy lime / medium orange / hard red) on %d gates: %d side by side, %d stacked; openings of a gate at least %d apart (closest %.0f); lime %dx%d, orange %dx%d, red %dx%d%s",
                three, rows, stacks, KiteCourse.GAP, minSep, KiteCourse.WE, KiteCourse.WE, KiteCourse.WM, KiteCourse.WM, KiteCourse.WH, KiteCourse.WH, lb));
        r.check(KiteCourse.SCREENS.stream().noneMatch(sc -> sc.name().equals("drop 1") || sc.name().equals("drop 2") || sc.name().equals("last wall")),
                "no start letterboxes (drop 1 / drop 2) and no last wall: the first gate is " + KiteCourse.SCREENS.get(0).name() + " at s " + String.format("%.0f", KiteCourse.SCREENS.get(0).s()));
    }

    static void tubes(TgMapData.Blocks go, Check.Report r) {
        for (Tube t : KiteCourse.TUBES) {
            int blocked = 0, open = 0, len = 0;
            for (int z = 63; z <= 131; z++) {
                int x0 = t.x0(z), y0 = t.y0(z), w = t.inner();
                len++;
                for (int x = x0; x < x0 + w; x++) for (int y = y0; y < y0 + w; y++) if (!Bs.passable(go.get(x, y, z))) blocked++;
                for (int x = x0 - 1; x <= x0 + w; x++) for (int y = y0 - 1; y <= y0 + w; y++) {
                    boolean ring = x == x0 - 1 || x == x0 + w || y == y0 - 1 || y == y0 + w;
                    if (ring && Bs.passable(go.get(x, y, z))) open++;
                }
            }
            r.check(blocked == 0 && open == 0, String.format("%s: %dx%d, %d long, interior clear (%d blocked), shell closed (%d gaps), drops %d over its length",
                    t.name(), t.inner(), t.inner(), len, blocked, open, t.y0(131) - t.y0(63)));
        }
    }

    /** 3D flood fill of the air inside the canyon below the crest: must never reach outside columns or the space under the floor. */
    static void seal(TgMapData d, TgMapData.Blocks go, Check.Report r) {
        int X0 = -250, Y0 = -64, Y1 = 200, NX = 501, NY = Y1 - Y0 + 1, NZ = 501;
        short[][] lim = new short[NX][NZ];
        byte[][] kind = new byte[NX][NZ];   // 0 outside, 1 canyon/band
        short[][] flo = new short[NX][NZ];
        for (int x = 0; x < NX; x++)
            for (int z = 0; z < NZ; z++) {
                double[] n = KiteCourse.nearest(x + X0 + 0.5, z + X0 + 0.5);
                double hws = KiteCourse.hw(n[0]);
                boolean near = n[3] == 0 ? n[1] <= hws + 2.5 : n[3] <= 4 && n[1] <= hws + 2.5;
                kind[x][z] = (byte) (near ? 1 : 0);
                lim[x][z] = (short) KiteCourse.crestY(n[0]);
                flo[x][z] = (short) (n[3] == 0 && n[1] <= hws ? KiteCourse.floorY(n[0]) : -999);
            }
        BitSet seen = new BitSet(NX * NY * NZ);
        int[] q = new int[8_000_000];
        int[] par = System.getenv("KITE_SEALDBG") != null ? new int[8_000_000] : null;
        int qh = 0, qt = 0, outside = 0, under = 0, cells = 0;
        int sx = (int) Math.floor(KiteCourse.LA) - X0, sy = 160 - Y0, sz = 20 - X0;
        seen.set((sx * NZ + sz) * NY + sy);
        q[qt++] = (sx * NZ + sz) * NY + sy;
        int[][] dd = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        String firstLeak = "";
        while (qh < qt) {
            int id = q[qh++];
            int y = id % NY, xz = id / NY, z = xz % NZ, x = xz / NZ;
            cells++;
            for (int[] dv : dd) {
                int nx = x + dv[0], ny = y + dv[1], nz = z + dv[2];
                if (nx < 0 || nz < 0 || ny < 0 || nx >= NX || nz >= NZ || ny >= NY) continue;
                int wy = ny + Y0;
                if (wy > lim[nx][nz]) continue;
                int nid = (nx * NZ + nz) * NY + ny;
                if (seen.get(nid)) continue;
                if (!Bs.passable(go.get(nx + X0, wy, nz + X0))) continue;
                seen.set(nid);
                if (kind[nx][nz] == 0) {
                    if (outside++ == 0) {
                        firstLeak = " first at " + (nx + X0) + "," + wy + "," + (nz + X0);
                        if (par != null) {
                            StringBuilder tr = new StringBuilder();
                            int k = qh - 1;
                            for (int st = 0; st < 400 && k > 0; st++, k = par[k]) {
                                int qid = q[k], yy = qid % NY, xxz = qid / NY;
                                if (st % 8 == 0) tr.append(" <- ").append(xxz / NZ + X0).append(',').append(yy + Y0).append(',').append(xxz % NZ + X0);
                            }
                            firstLeak += " path:" + tr;
                        }
                    }
                    continue;
                }
                if (flo[nx][nz] != -999 && wy < flo[nx][nz]) { if (under++ == 0 && firstLeak.isEmpty()) firstLeak = " first under the floor at " + (nx + X0) + "," + wy + "," + (nz + X0); continue; }
                if (qt >= q.length) { r.err("seal flood fill overflow"); return; }
                if (par != null) par[qt] = qh - 1;
                q[qt++] = nid;
            }
        }
        r.check(outside == 0 && under == 0, String.format("canyon sealed below the crest: flood fill of %d air cells from the gantry reaches %d outside cells and %d cells under the floor%s",
                cells, outside, under, firstLeak));
        int pen = 0;
        Region p = d.pen;
        int ci = (int) Math.floor(p.centerX()) - X0, ck = (int) Math.floor(p.centerZ()) - X0;
        if (seen.get((ci * NZ + ck) * NY + (p.minY() - Y0))) pen = 1;
        r.check(pen == 1, "the pen is connected to the gantry through the canyon air (flood fill)");
    }

    // ------------------------------------------------------------------ v3 checks (audit N4 / N5 / N7 / N8 / N10)

    /** From each lime opening centre the straight segment to the next lime opening on the same leg keeps >= 1.0 clearance (>= 80% of the pairs). */
    static void sightlines(TgMapData d, TgMapData.Blocks go, Check.Report r) {
        int pairs = 0, good = 0;
        StringBuilder bad = new StringBuilder();
        for (int leg = 0; leg < 4; leg++) {
            List<double[]> pts = new ArrayList<>();   // {x, y, z, s}
            List<String> names = new ArrayList<>();
            for (Screen sc : KiteCourse.SCREENS) {
                if (sc.leg() != leg) continue;
                Hole h = sc.get(K.SAFE);
                if (h == null) continue;
                pts.add(new double[]{h.cx(), h.slot() ? KiteCourse.safeY(sc.s()) + 0.3 : h.feetMid() + 0.3, sc.z() + 0.5, sc.s()});
                names.add(sc.name());
            }
            pts.sort(Comparator.comparingDouble(p -> p[3]));
            for (int i = 0; i + 1 < pts.size(); i++) {
                double[] a = pts.get(i), b = pts.get(i + 1);
                double len = Math.sqrt(Math.pow(b[0] - a[0], 2) + Math.pow(b[1] - a[1], 2) + Math.pow(b[2] - a[2], 2));
                double worst = 99;
                for (double u = 1.5 / len; u < 1 - 1.5 / len; u += 1.0 / len)
                    worst = Math.min(worst, KiteGlide.clearance(go, a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u - 0.3, a[2] + (b[2] - a[2]) * u));
                pairs++;
                if (worst >= 1.0) good++; else bad.append(String.format(" %s->%s %.2f;", names.get(i), names.get(i + 1), worst));
            }
        }
        r.check(good >= 0.8 * pairs, String.format("sightlines: the next lime opening can be seen from the previous one (>= 1.0 clearance along the whole segment) for %d of %d pairs (>= 80%%)%s", good, pairs, bad.length() > 0 ? "; blocked:" + bad : ""));
    }

    /** Every air cell above crest + 3 over the canyon interior is inside a hazard region (the lid), except over the start gantry (s < 90). */
    static void lid(TgMapData d, TgMapData.Blocks go, Check.Report r) {
        int cells = 0, miss = 0;
        String first = "";
        for (int x = -250; x <= 250; x += 2)
            for (int z = -250; z <= 250; z += 2) {
                double[] n = KiteCourse.nearest(x + 0.5, z + 0.5);
                if (n[3] != 0 || n[1] > KiteCourse.hw(n[0]) || n[0] < 90) continue;
                int c = KiteCourse.crestY(n[0]);
                for (int y : new int[]{c + 4, c + 5, c + 8, c + 20, 250, 319}) {
                    if (!Bs.passable(go.get(x, y, z))) continue;
                    cells++;
                    boolean in = false;
                    for (Region h : d.hazardRegions) if (h.contains(x + 0.5, y, z + 0.5)) { in = true; break; }
                    if (!in) { if (miss++ == 0) { first = " first at " + x + "," + y + "," + z + " crest " + c; for (Region h : d.hazardRegions) if (h.contains(x + 0.5, 100, z + 0.5) || h.contains(x + 0.5, 300, z + 0.5)) first += " box " + h; } }
                }
            }
        // and the cell just under the lid is NOT a hazard (the lid starts at crest + 4, the line zone below stays free)
        int under = 0;
        String firstU = "";
        for (int x = -250; x <= 250; x += 5)
            for (int z = -250; z <= 250; z += 5) {
                double[] n = KiteCourse.nearest(x + 0.5, z + 0.5);
                if (n[3] != 0 || n[1] > KiteCourse.hw(n[0]) - 1 || n[0] < 90) continue;
                int c = KiteCourse.crestY(n[0]);
                for (Region h : d.hazardRegions) if (h.contains(x + 0.5, c - 6, z + 0.5)) { if (under++ == 0) firstU = " first at " + x + "," + (c - 6) + "," + z; break; }
            }
        r.check(miss == 0 && under == 0, String.format("hazard lid: %d sampled air cells above crest + 3 over the canyon are all inside a hazard region (%d missed%s); %d interior cells 6 below the crest wrongly covered%s; %d hazard boxes in total",
                cells, miss, first, under, firstU, d.hazardRegions.size()));
    }

    /** The six rock arches: solid from archBottom to the crest, and the SAFE / FAST lines clear them by >= 3; hairpin speeds. */
    static void arches(TgMapData.Blocks go, Check.Report r) {
        StringBuilder sb = new StringBuilder();
        boolean ok = true;
        for (double a : KiteCourse.ARCH_S) {
            double[] c = KiteCourse.at(a);
            int y0 = (int) Math.ceil(KiteCourse.archBottom(a)) + 1, cr = KiteCourse.crestY(a);
            boolean solid = !Bs.passable(go.get((int) Math.floor(c[0]), y0, (int) Math.floor(c[1]))) && !Bs.passable(go.get((int) Math.floor(c[0]), cr, (int) Math.floor(c[1])));
            double worst = 99;
            for (KiteGlide.Flight f : new KiteGlide.Flight[]{lastSafe, lastFast})
                for (double[] p : f.pts) {
                    double s = KiteCourse.nearest(p[0], p[2])[0];
                    if (Math.abs(s - a) <= 8) worst = Math.min(worst, y0 - (p[1] + 0.6));
                }
            if (!solid || worst < 3) ok = false;
            sb.append(String.format("%n        arch s %.0f: underside y %d, crest %d, %s, lines clear it by %.1f", a, y0, cr, solid ? "solid" : "NOT SOLID", worst));
        }
        for (int i = 1; i < KiteCourse.PIECES.size(); i += 2) {
            KiteCourse.Piece p = KiteCourse.PIECES.get(i);
            double mnS = 99, mnF = 99;
            for (double[] q : lastSafe.pts) if (q[4] >= p.s0() && q[4] <= p.s1()) mnS = Math.min(mnS, q[3]);
            for (double[] q : lastFast.pts) if (q[4] >= p.s0() && q[4] <= p.s1()) mnF = Math.min(mnF, q[3]);
            sb.append(String.format("%n        %s: speed min SAFE' %.0f b/s, FAST %.0f b/s (record; before the chambers: see the v2 report in git)", p.name(), mnS, mnF));
        }
        r.check(ok, "6 rock arches (two per hairpin, 6 deep, underside = higher line + 9): solid, SAFE' / FAST clear them by >= 3:" + sb);
    }

    /** The finish arch: the pen is the whole canyon cross-section, 5 deep; every flown line crosses it. */
    static void finish(TgMapData d, TgMapData.Blocks go, Check.Report r) {
        Region p = d.pen;
        double sf = KiteCourse.sOn(3, KiteCourse.FINISH_Z);
        int xa = (int) Math.floor(KiteCourse.LD - KiteCourse.HW), xb = (int) Math.floor(KiteCourse.LD + KiteCourse.HW);
        boolean shape = p.minX() <= xa && p.maxX() >= xb && p.minY() == KiteCourse.FIELD_Y + 1 && p.maxY() == KiteCourse.crestY(sf) - 1 && p.minZ() == KiteCourse.FINISH_Z - 2 && p.maxZ() == KiteCourse.FINISH_Z + 2;
        boolean[] cross = new boolean[3];
        KiteGlide.Flight[] fs = {lastSafe, lastFast, lastHard};
        for (int k = 0; k < 3; k++)
            for (int i = 1; i < fs[k].pts.size(); i++) {
                double[] a = fs[k].pts.get(i - 1), b = fs[k].pts.get(i);
                if (Math.min(a[2], b[2]) <= p.maxZ() + 1 && Math.max(a[2], b[2]) >= p.minZ() && b[0] >= p.minX() && b[0] <= p.maxX() + 1 && b[1] >= p.minY() && b[1] <= p.maxY() + 1) { cross[k] = true; break; }
            }
        int open = 0;
        for (int x = xa; x <= xb; x++) for (int y = p.minY(); y <= p.maxY(); y++) if (Bs.passable(go.get(x, y, KiteCourse.FINISH_Z))) open++;
        r.check(shape && cross[0] && cross[1] && d.chickenSpawns.size() >= 8,
                String.format("finish arch (leg D z %d): the finish volume spans the whole canyon (x %d..%d, y %d..%d, z %d..%d, %d cells open in its middle plane); the SAFE' / FAST / HARD paths cross it: %s / %s / %s; %d goal spawns inside",
                        KiteCourse.FINISH_Z, p.minX(), p.maxX(), p.minY(), p.maxY(), p.minZ(), p.maxZ(), open, cross[0], cross[1], cross[2], d.chickenSpawns.size()));
    }

    /** 11 air checkpoints: increasing s, max gap <= 170, spawns in free air (>= 4 blocks every way), SAFE glide from each reaches the next gate. */
    static void checkpoints(TgMapData d, TgMapData.Blocks go, Check.Report r) {
        com.mcm.games.race.model.MapFeatures f = KiteFestival.feats();
        java.util.Set<Integer> orders = new java.util.TreeSet<>();
        for (var c : f.checkpoints) orders.add(c.order());
        List<KiteCourse.Cp> cps = KiteCourse.CPS;
        boolean inc = true;
        double maxGap = 0, prev = 0;
        for (KiteCourse.Cp c : cps) { if (c.s() <= prev && prev > 0) inc = false; maxGap = Math.max(maxGap, c.s() - prev); prev = c.s(); }
        maxGap = Math.max(maxGap, KiteCourse.sOn(3, KiteCourse.FINISH_Z) - prev);
        List<KiteGlide.Wp> safe = line(0, false, false);
        StringBuilder sb = new StringBuilder();
        int bad = 0;
        for (KiteCourse.Cp c : cps) {
            double[] sp = KiteCourse.cpSpawn(c);
            int x = (int) Math.floor(sp[0]), y = (int) Math.floor(sp[1]), z = (int) Math.floor(sp[2]);
            int blocked = 0;
            for (int dx = -3; dx <= 3; dx++) for (int dy = -3; dy <= 3; dy++) for (int dz = -3; dz <= 3; dz++) if (!Bs.passable(go.get(x + dx, y + dy, z + dz))) blocked++;
            List<KiteGlide.Wp> w = new ArrayList<>();
            w.add(KiteGlide.Wp.at(sp[0], sp[2], sp[1]));
            int gates = 0;
            boolean past = false;
            double spS = c.kind() == 0 ? c.s() + 6 : c.s() + 6;
            for (KiteGlide.Wp q : safe) {
                double qs = KiteCourse.nearest(q.x(), q.z())[0];
                if (qs <= spS + 1) continue;
                if (gates >= 1) { w.add(q); past = true; break; }   // one more point past the gate so the flight evaluates the gate window
                w.add(q);
                if (q.gate() != null && !q.gate().contains("bend")) gates++;
            }
            if (!past) w.add(KiteGlide.Wp.at(KiteCourse.LD, KiteCourse.FINISH_Z - 8.0, KiteCourse.FIELD_Y + 1.2));
            KiteGlide.Flight fl = KiteGlide.fly(go, d.voidY, w, KiteCourse.CP_AIR_SPEED, 0, 0, false, 6);
            boolean ok = blocked == 0 && fl.ok && fl.gatesOk >= 1;
            if (!ok) bad++;
            sb.append(String.format("%n        %s (s %.0f): spawn (%.1f, %.1f, %.1f) yaw %.0f, %d solid blocks within 3, glide v0 %.1f pitch 10 to the next gate %s (%d/%d gates in window, clearance %.2f)%s",
                    c.name(), c.s(), sp[0], sp[1], sp[2], sp[3], blocked, KiteCourse.CP_AIR_SPEED, fl.ok ? "OK" : "FAILS", fl.gatesOk, fl.gates, fl.minClear, fl.ok ? "" : " [" + String.join("; ", fl.notes) + "]"));
        }
        int alt = f.checkpoints.size();
        r.check(cps.size() == 11 && orders.size() == 11 && inc && maxGap <= 170 && bad == 0,
                String.format("%d air checkpoints (%d trigger boxes, turn cuts are alternates of one order), strictly increasing s, largest gap %.0f blocks (<= 170), respawn in free air with the safe glide reaching the next gate (airSpeed %.1f, minRockets %d: engine pieces E2/E3):%s",
                        cps.size(), alt, maxGap, KiteCourse.CP_AIR_SPEED, KiteCourse.MIN_ROCKETS, sb));
    }

    static void hazards(TgMapData d, Check.Report r) {
        int bad = 0;
        for (TgMapData.Spawn s : d.startSpawns) for (Region h : d.hazardRegions) if (h.contains(s.x(), s.y(), s.z())) bad++;
        for (Region h : d.hazardRegions) {
            if (h.contains(d.pen.centerX(), d.pen.minY(), d.pen.centerZ())) bad++;
            for (KiteCourse.Cp c : KiteCourse.CPS) { double[] sp = KiteCourse.cpSpawn(c); if (h.contains(sp[0], sp[1], sp[2])) bad++; }
        }
        // the start gantry itself (players stand 3 high above it): nothing within the glass box may be a hazard
        for (int y = KiteCourse.GANTRY_Y + 1; y <= KiteCourse.GANTRY_Y + 5; y++)
            for (Region h : d.hazardRegions) if (h.contains(KiteCourse.LA, y, 3.5)) bad++;
        r.check(bad == 0, String.format("%d hazard boxes (outside the canyon walls + the lid at crest + 4) hazard-free at every start spawn, the gantry, the finish pen and all %d checkpoint spawns (leaving the canyon = back to checkpoint)",
                d.hazardRegions.size(), KiteCourse.CPS.size()));
    }

    // ------------------------------------------------------------------ moving hazards (playtest 2)

    /**
     * Every mover against every flown line, at every phase: the flight is shifted by 0..period-1 ticks against the
     * mover clock and tested tick by tick with the runtime's own hit test (sphere r 0.35 at the gliding box centre).
     * Feedback 3: each mover must matter - it closes its own line (tier; -1 = any line) for >= 20% of the phases -
     * and must leave that line open for >= 35% (easy line: 50%); any other line it meets is open >= 35%.
     */
    static void movers(Check.Report r) {
        List<com.mcm.games.race.model.MapFeatures.Mover> ms = KiteFestival.movers();
        StringBuilder sb = new StringBuilder();
        int bad = 0;
        String[] names = {"easy", "medium", "hard"};
        KiteGlide.Flight[] fs = {lastSafe, lastFast, lastHard};
        for (com.mcm.games.race.model.MapFeatures.Mover m : ms) {
            sb.append(String.format("%n        %s (%s, period %.1f s, reach %.1f, aimed at the %s line):", m.name(), m.motion().name().toLowerCase(), m.periodTicks() / 20.0, m.reach(),
                    m.tier() < 0 ? "every" : names[m.tier()]));
            double bestBlock = 0;
            boolean mbad = false;
            for (int k = 0; k < 3; k++) {
                KiteGlide.Flight f = fs[k];
                if (f == null) continue;
                List<Integer> near = new ArrayList<>();
                double rr = m.reach() + 1.5;
                for (int i = 0; i < f.pts.size(); i++) {
                    double[] p = f.pts.get(i);
                    double dx = p[0] - m.px(), dy = p[1] + 0.3 - m.py(), dz = p[2] - m.pz();
                    if (dx * dx + dy * dy + dz * dz <= rr * rr) near.add(i);
                }
                if (near.isEmpty()) { sb.append(" ").append(names[k]).append(" never near;"); continue; }
                int open = 0, period = Math.max(1, m.periodTicks());
                for (int off = 0; off < period; off++) {
                    boolean hit = false;
                    for (int i : near) {
                        double[] p = f.pts.get(i);
                        for (int sub = 0; sub < 4 && !hit; sub++) if (m.hits(i + off + sub / 4.0, p[0], p[1] + 0.3, p[2], 0.35)) hit = true;
                        if (hit) break;
                    }
                    if (!hit) open++;
                }
                double frac = open / (double) period;
                boolean target = m.tier() < 0 || m.tier() == k;
                if (target) bestBlock = Math.max(bestBlock, 1 - frac);
                double need = (k == 0) ? 0.5 : 0.35;
                boolean ok = frac >= need;
                if (!ok) mbad = true;
                sb.append(String.format(" %s open %.0f%%%s;", names[k], frac * 100, ok ? "" : " FAIL"));
            }
            if (m.tier() >= 0) {   // a straight probe through the centre of the opening it guards, at 30 b/s, at every phase
                Hole th = target(m);
                if (th != null) {
                    Screen sc = screenOf(th);
                    int dir = sc.leg() == 0 || sc.leg() == 2 ? 1 : -1;
                    double fy = th.slot() ? (th.k().tier == 0 ? KiteCourse.safeY(sc.s()) : KiteCourse.fastY(sc.s())) : th.feetMid();
                    int period = Math.max(1, m.periodTicks()), open = 0;
                    for (int off = 0; off < period; off++) {
                        boolean hit = false;
                        for (int i = 0; i <= 12 && !hit; i++) {
                            double zz = sc.z() + 0.5 - dir * (14 - i * 1.5);
                            for (int sub = 0; sub < 4 && !hit; sub++) if (m.hits(off + i + sub / 4.0, th.cx(), fy + 0.3, zz - dir * sub * 0.375, 0.35)) hit = true;
                        }
                        if (!hit) open++;
                    }
                    double frac = open / (double) period;
                    bestBlock = Math.max(bestBlock, 1 - frac);
                    boolean ok = frac >= (m.tier() == 0 ? 0.5 : 0.35);
                    if (!ok) mbad = true;
                    sb.append(String.format(" probe through its %s opening: open %.0f%%%s;", th.k().label().toLowerCase(), frac * 100, ok ? "" : " FAIL"));
                }
            }
            if (bestBlock < 0.2) { mbad = true; sb.append(String.format(" closes its line only %.0f%% of the time FAIL;", bestBlock * 100)); }
            else sb.append(String.format(" closes its line %.0f%%", bestBlock * 100));
            if (mbad) bad++;
        }
        r.check(bad == 0 && ms.size() >= 15, ms.size() + " moving obstacles (block displays, hit = back to the last checkpoint), each closing its line for >= 20% of the time and leaving it open >= 35% (easy 50%); no faster than the playtest-2 movers" + sb);
    }

    /** The opening a gate mover guards (from its name "<line> portcullis (<screen>)"). */
    static Hole target(com.mcm.games.race.model.MapFeatures.Mover m) {
        int a = m.name().indexOf('('), b = m.name().lastIndexOf(')');
        if (a < 0 || b < a) return null;
        String sn = m.name().substring(a + 1, b);
        for (Screen sc : KiteCourse.SCREENS)
            if (sc.name().equals(sn)) {
                Hole best = null;
                double bd = 1e9;
                for (Hole h : sc.holes()) {
                    if (h.k().tier != m.tier()) continue;
                    double d = Math.abs(h.cx() - m.px());
                    if (d < bd) { bd = d; best = h; }
                }
                return best;
            }
        return null;
    }

    static Screen screenOf(Hole h) {
        for (Screen sc : KiteCourse.SCREENS) if (sc.holes().contains(h)) return sc;
        return null;
    }

    /** Bonus openings, refills, checkpoints: every box sits on an opening the lines can fly; checkpoints on the 5 ledges. */
    static void features(TgMapData d, Check.Report r) {
        com.mcm.games.race.model.MapFeatures f = KiteFestival.feats();
        java.util.Map<String, int[]> groups = new java.util.LinkedHashMap<>();
        int open = 0;
        for (var g : f.gates) {
            groups.computeIfAbsent(g.group(), k -> new int[4])[g.tier()]++;
            boolean any = false;
            for (int x = g.box().minX(); x <= g.box().maxX() && !any; x++)
                for (int y = g.box().minY(); y <= g.box().maxY() && !any; y++) if (d.blocks.get(x, y, g.box().minZ()) == null) any = true;
            if (any) open++;
        }
        StringBuilder sb = new StringBuilder();
        for (var e : groups.entrySet()) sb.append(String.format(" %s: %d medium, %d hard;", e.getKey(), e.getValue()[1], e.getValue()[2]));
        r.check(open == f.gates.size() && groups.size() == 5, String.format("%d bonus openings in %d sections (best tier per section pays once, only on finishing; config default medium 1 / hard 3, cap 15):%s medium line earns %d, hard line %d",
                f.gates.size(), groups.size(), sb, groups.size(), 3 * groups.size()));
        r.check(f.refills.size() >= 6, f.refills.size() + " gold refill openings (+" + KiteFestival.REFILL + " rockets each, once per opening per attempt): " + KiteFestival.REFILL_SCREENS
                + "; SAFE' refilled " + (lastSafe == null ? 0 : lastSafe.refilled) + ", FAST " + (lastFast == null ? 0 : lastFast.refilled) + " on the way (6 up front)");
        int air = 0;
        for (var c : f.checkpoints) for (var sp : c.spawns()) if (d.blocks.get((int) Math.floor(sp.x()), (int) Math.floor(sp.y()), (int) Math.floor(sp.z())) == null) air++;
        java.util.Set<Integer> ord = new java.util.TreeSet<>();
        for (var c : f.checkpoints) ord.add(c.order());
        r.check(ord.size() == 11 && air == f.checkpoints.size(), ord.size() + " air checkpoints (" + f.checkpoints.size() + " trigger boxes), every respawn in an empty cell: void / hazard / mover / crash respawns go there with a fresh kit");
        r.check(KiteCourse.RINGS.size() == 10, KiteCourse.RINGS.size() + " boost rings (" + KiteCourse.BOOST_SCREENS.length + " lime openings + 3 freestanding hairpin-exit frames), zones in features: " + f.zones.size()
                + "; minRockets " + f.minRockets + ", floorKills " + f.floorKills);
        boolean zok = f.zones.size() == 10;
        for (var z : f.zones) zok &= z.kind() == com.mcm.games.race.model.MapFeatures.ZoneKind.AIR_BOOST && Math.abs(z.push() - 2.0) < 1e-9 && z.cooldownTicks() == 40;
        boolean cpok = true;
        for (var c : f.checkpoints) cpok &= c.airSpeed() == KiteCourse.CP_AIR_SPEED;
        r.check(zok && cpok && f.minRockets == 2 && Boolean.TRUE.equals(f.floorKills), "engine wiring: 10 AIR_BOOST zones (speed 2.0, cooldown 40), every checkpoint airSpeed 1.2, minRockets 2, floorKills true");
    }
}
