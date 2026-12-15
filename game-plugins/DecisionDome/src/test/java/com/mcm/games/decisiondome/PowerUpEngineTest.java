package com.mcm.games.decisiondome;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * owner 2026-12-16 (power-up audit 2): engine-side checks of the effects that changed. Run with:
 *   java -cp target/classes;target/test-classes com.mcm.games.decisiondome.PowerUpEngineTest
 */
public final class PowerUpEngineTest {
    private static int passed;
    private static int failed;
    private static final UUID OWNER = new UUID(1, 2);

    public static void main(String[] args) {
        stickingHoldsTheSegment();
        stickingEnds();
        levitasStopsWalking();
        transmuteFlipsKind();
        coinOfFateCharges();
        System.out.println("PowerUpEngineTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static VoteEngine engine(long seed) {
        List<String> games = new ArrayList<>();
        for (int i = 0; i < 8; i++) games.add("game" + i);
        return new VoteEngine(games, Map.of(), 8, seed, true, false, 3, true, DialGeometry.orrery());
    }

    private static List<Chicken> drop(VoteEngine e, int wedge, int count) {
        DialGeometry g = e.dial().geometry();
        List<Chicken> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            // spread across the wedge, some right next to its boundaries
            double a = g.boundaryAngle(wedge, 8) + g.step(8) * (0.06 + 0.88 * i / Math.max(1, count - 1));
            double r = g.innerRadius() + 0.5 + (g.outerRadius() - g.innerRadius() - 1.0) * ((i * 7) % 10) / 10.0;
            out.add(e.dropChicken(OWNER, "Red", Egg.Kind.CHICKEN, Math.cos(a) * r, Math.sin(a) * r));
        }
        return out;
    }

    private static void stickingHoldsTheSegment() {
        VoteEngine e = engine(11L);
        e.forcePhase(Phase.VOTING);
        List<Chicken> cs = drop(e, 3, 12);
        e.stickyWedge(3, 100_000);
        for (int t = 0; t < 600; t++) e.tick();   // 30 s of wandering
        boolean stayed = true;
        for (Chicken c : cs) stayed &= e.dial().wedgeAt(c.x(), c.z()) == 3;
        check("sticky segment: no chicken leaves it in 30 s", stayed, "");
        check("sticky segment reported", e.sticky(3) && !e.sticky(2), "");
    }

    private static void stickingEnds() {
        VoteEngine e = engine(12L);
        e.forcePhase(Phase.VOTING);
        List<Chicken> cs = drop(e, 3, 12);
        e.stickyWedge(3, 20);
        for (int t = 0; t < 20 * 60; t++) { if (e.phase() != Phase.VOTING) e.forcePhase(Phase.VOTING); e.tick(); }
        boolean anyLeft = false;
        for (Chicken c : cs) anyLeft |= e.dial().wedgeAt(c.x(), c.z()) != 3;
        check("sticky ends: chickens wander again after it", !e.sticky(3) && anyLeft, "");
    }

    private static void levitasStopsWalking() {
        VoteEngine e = engine(13L);
        e.forcePhase(Phase.VOTING);
        List<Chicken> cs = drop(e, 5, 6);
        double[][] before = new double[cs.size()][];
        for (int i = 0; i < cs.size(); i++) before[i] = new double[]{cs.get(i).x(), cs.get(i).z()};
        e.levitateWedge(5, 160);
        for (int t = 0; t < 150; t++) e.tick();
        boolean still = true;
        for (int i = 0; i < cs.size(); i++) still &= cs.get(i).x() == before[i][0] && cs.get(i).z() == before[i][1];
        check("levitas: floating chickens don't walk", still, "");
    }

    private static void transmuteFlipsKind() {
        VoteEngine e = engine(14L);
        e.forcePhase(Phase.VOTING);
        Chicken c = drop(e, 1, 1).get(0);
        e.transmute(c.id());
        check("transmutation: chicken -> frog (-1)", c.frog() && c.value() == -1, c.kind().name());
        e.transmute(c.id());
        check("transmutation: frog -> chicken (+1)", !c.frog() && c.value() == 1, c.kind().name());
    }

    private static void coinOfFateCharges() {
        check("coin of fate: three flips", PowerUp.chargesFor("coin_of_fate") == 3, "");
        check("other power-ups: one use", PowerUp.chargesFor("glacia") == 1, "");
        PowerUp p = new PowerUp("coin_of_fate", "Coin of Fate", PowerUp.Category.RELIC, "Red", null, 3);
        p.spend(); p.spend();
        boolean stillThere = p.available();
        p.spend();
        check("coin of fate: usable until the third flip", stillThere && !p.available(), "");
    }

    private static void check(String name, boolean ok, String detail) {
        if (ok) { passed++; System.out.println("PASS  " + name); }
        else { failed++; System.out.println("FAIL  " + name + (detail.isEmpty() ? "" : "  (" + detail + ")")); }
    }
}
