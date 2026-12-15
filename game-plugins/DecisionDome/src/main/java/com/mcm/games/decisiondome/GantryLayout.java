package com.mcm.games.decisiondome;

/**
 * owner 2026-12-15: where the game cubes, the white cross gantry and the two Coin Modifier boards hang over the dial
 * (REPORT 7.1/7.2, frames 02/23/24). Pure maths in dial-local coordinates (centre 0,0; heights above the dial floor),
 * so it is unit-tested without a server.
 *
 * <p>Like the real dome, the arms run over every other divider and each arm carries the two cubes either side of it:
 * 8 wedges = 4 arms (a cross), 6 wedges = 3 arms. Each cube hangs on an L-bracket: a short stub off the arm to above
 * the cube, then a drop to its lid.</p>
 */
final class GantryLayout {
    final int n;
    final double base;
    final double step;
    final double cubeRadius;
    final double cubeScale;
    final double cubeY;
    final double cubeTop;
    final double armY;
    final double armLength;
    final double beam;
    final double boardScale;

    private GantryLayout(int n, double base, double inner, double outer) {
        this.n = Math.max(1, n);
        this.base = base;
        this.step = Math.PI * 2.0 / this.n;
        // on the wedge bisector, a bit past the middle of the wedge so the cubes clear each other on a small dial
        double r = Math.max((inner + outer) / 2.0, outer * 0.66);
        this.cubeRadius = Math.min(r, Math.max(1.0, outer - 1.0));
        double chord = this.n == 1 ? 6.0 : 2.0 * cubeRadius * Math.sin(step / 2.0);
        this.cubeScale = clamp(chord - 1.2, 1.5, 3.0);
        this.cubeY = 4.0 + cubeScale / 2.0;                  // centre ~5.5 above the floor (REPORT 7.1)
        this.cubeTop = cubeY + cubeScale * (8.5 / 16.0);     // top of the gold lid (model y 16.5)
        this.armY = cubeTop + 1.4;
        this.armLength = cubeRadius + cubeScale * 0.55 + 0.6;
        this.beam = clamp(cubeScale * 0.25, 0.45, 0.8);
        this.boardScale = clamp(cubeScale * 0.8, 1.6, 2.6);  // board model is 2x1 blocks at scale 1
    }

    static GantryLayout of(int n, double base, double inner, double outer) {
        return new GantryLayout(n, base, inner, outer);
    }

    int arms() { return (n + 1) / 2; }

    /** Bisector angle of a wedge (radians, dial-local, same convention as {@link DialGeometry}). */
    double wedgeAngle(int slot) { return base + slot * step; }

    /** Angle of arm k: the divider between wedge 2k-1 and wedge 2k. */
    double armAngle(int k) { return base - step / 2.0 + 2 * k * step; }

    /** The arm that carries a wedge's cube. */
    int armOf(int slot) {
        int s = Math.floorMod(slot, n);
        int divider = (s % 2 == 0) ? s : s + 1;
        return Math.floorMod(divider / 2, arms());
    }

    double[] cube(int slot) {
        double a = wedgeAngle(slot);
        return new double[]{Math.cos(a) * cubeRadius, Math.sin(a) * cubeRadius};
    }

    /** Where the bracket stub leaves the arm: the cube centre projected onto its arm. */
    double[] bracketFoot(int slot) {
        double a = armAngle(armOf(slot));
        double[] c = cube(slot);
        double along = c[0] * Math.cos(a) + c[1] * Math.sin(a);
        return new double[]{Math.cos(a) * along, Math.sin(a) * along};
    }

    double[] armEnd(int k) {
        double a = armAngle(k);
        return new double[]{Math.cos(a) * armLength, Math.sin(a) * armLength};
    }

    /** The two arms that carry a Coin Modifier board: two opposite ends of the cross (or as near as 3 arms allow). */
    int[] boardArms() {
        int a = arms();
        if (a <= 1) return new int[]{0};
        int b = Math.round(a / 2.0f) % a;
        return new int[]{0, b == 0 ? 1 : b};
    }

    /** Board centre: just past the arm end, standing on the arm. */
    double[] boardCentre(int k) {
        double a = armAngle(k);
        double r = armLength + 0.25;
        return new double[]{Math.cos(a) * r, armY + beam / 2.0 + boardScale * 0.5 + 0.15, Math.sin(a) * r};
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
