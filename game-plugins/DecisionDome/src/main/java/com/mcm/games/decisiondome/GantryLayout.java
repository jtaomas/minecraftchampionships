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
    /**
     * owner 2026-12-15 (2nd pass): non-null when the cubes take the place of the dome's own hanging ceiling boxes
     * ({@link CeilingFixtures}): per slot the dial-local {x, z} of the box centre. No gantry is built then.
     */
    final double[][] spots;
    /**
     * owner 2026-12-18 ("the cube on the very right behind Race, you can't see it"): the cubes hang on an even ring
     * over the wedge bisectors, out near the pods, instead of in the ceiling boxes' tight pairs; one Coin Modifier
     * board then floats over the centre and turns to face every viewer. See {@link #pickRing}.
     */
    final boolean ring;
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
        this.spots = null;
        this.ring = false;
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

    /** Hanging mode: cube i sits at spots[i] (dial-local x, z), edge {@code scale}, lid top {@code lidTop} above the floor. */
    private GantryLayout(int n, double base, double[][] spots, double scale, double lidTop, boolean ring) {
        this.n = Math.max(1, n);
        this.base = base;
        this.step = Math.PI * 2.0 / this.n;
        this.spots = spots;
        this.ring = ring;
        double r = 0;
        for (double[] p : spots) r += Math.hypot(p[0], p[1]);
        this.cubeRadius = r / Math.max(1, spots.length);
        this.cubeScale = scale;
        this.cubeTop = lidTop;
        this.cubeY = lidTop - scale * (8.5 / 16.0);
        this.armY = lidTop;
        this.armLength = cubeRadius + scale * 0.55;
        this.beam = clamp(scale * 0.25, 0.45, 0.8);
        this.boardScale = ring ? 3.0 : clamp(scale * 0.8, 1.6, 2.6);
    }

    static GantryLayout hanging(int n, double base, double[][] spots, double scale, double lidTop) {
        return new GantryLayout(n, base, spots, scale, lidTop, false);
    }

    /** owner 2026-12-18: cube i at spots[i] on the even ring from {@link #pickRing}; one billboard board at the centre. */
    static GantryLayout ringed(int n, double base, double[][] spots, double scale, double lidTop) {
        return new GantryLayout(n, base, spots, scale, lidTop, true);
    }

    // ------------------------------------------------------------------------------------------------- ring

    /** Is this world block free for a cube (air, or a ceiling box that is cleared while the cubes are up)? */
    interface CellTest { boolean free(int x, int y, int z); }

    /**
     * The chosen ring: {@code radius} (dial-local), the cube volume raised {@code lift} blocks above the ceiling boxes'
     * top courses, and per slot the world block of the cube's minimum corner {x, y, z} (cube is width^3 blocks).
     */
    record Ring(double radius, int lift, int[][] corners) { }

    /** Widest first: the farther out the ring, the less the cubes cover each other from the pods (DomeVisualsTest). */
    static final double RING_MAX = 11.0, RING_MIN = 6.0;

    /**
     * owner 2026-12-18: an even ring of {@code n} cubes over the wedge bisectors (base + k * 360/n), as wide as the room
     * allows: radius from {@link #RING_MAX} down to {@link #RING_MIN} in half blocks, raised up to two blocks above the
     * boxes as far as that fits (the higher, the steeper the pods look up, the less the cubes cover each other). Each
     * cube is snapped to the block grid (so its barrier collision matches it) and every one of its blocks must pass {@code test}. World coordinates: {@code cx, cz} the dial centre,
     * {@code boxTop} the y of the top face of the ceiling boxes. Null when nothing fits.
     */
    static Ring pickRing(int n, double base, double cx, double cz, int width, int boxTop, CellTest test) {
        if (n < 1 || width < 1 || test == null) return null;
        double step = Math.PI * 2.0 / n;
        for (double r = RING_MAX; r >= RING_MIN - 1e-9; r -= 0.5) {
            for (int lift : new int[]{2, 1, 0}) {
                int[][] corners = new int[n][];
                boolean ok = true;
                for (int s = 0; s < n && ok; s++) {
                    double a = base + s * step;
                    int x0 = (int) Math.round(cx + Math.cos(a) * r - width / 2.0);
                    int z0 = (int) Math.round(cz + Math.sin(a) * r - width / 2.0);
                    int y0 = boxTop + lift - width;
                    corners[s] = new int[]{x0, y0, z0};
                    for (int x = x0; x < x0 + width && ok; x++)
                        for (int y = y0; y < y0 + width && ok; y++)
                            for (int z = z0; z < z0 + width && ok; z++) ok = test.free(x, y, z);
                    // never two cubes in each other (small rings)
                    for (int t = 0; t < s && ok; t++) {
                        ok = Math.max(Math.abs(corners[t][0] - x0), Math.abs(corners[t][2] - z0)) >= width + 1;
                    }
                }
                if (ok) return new Ring(r, lift, corners);
            }
        }
        return null;
    }

    /** Dial-local {x, z} of the cube centres of a ring (dial centre at world {@code cx, cz}). */
    static double[][] ringSpots(Ring ring, double cx, double cz, int width) {
        double[][] out = new double[ring.corners().length][];
        for (int s = 0; s < out.length; s++) {
            int[] c = ring.corners()[s];
            out[s] = new double[]{c[0] + width / 2.0 - cx, c[2] + width / 2.0 - cz};
        }
        return out;
    }

    boolean hanging() { return spots != null; }

    /**
     * Which fixture each wedge gets: the free fixture nearest (by angle) to the wedge bisector, best matches first.
     * Returns null when there are fewer fixtures than wedges. Extra fixtures stay unused (left as they are built).
     */
    static int[] assign(double[] fixtureAngles, int n, double base) {
        if (fixtureAngles == null || fixtureAngles.length < n || n < 1) return null;
        double step = Math.PI * 2.0 / n;
        int[] slotOf = new int[n];
        java.util.Arrays.fill(slotOf, -1);
        boolean[] used = new boolean[fixtureAngles.length];
        for (int round = 0; round < n; round++) {
            int bs = -1, bf = -1;
            double best = Double.MAX_VALUE;
            for (int s = 0; s < n; s++) {
                if (slotOf[s] >= 0) continue;
                for (int f = 0; f < fixtureAngles.length; f++) {
                    if (used[f]) continue;
                    double d = angDist(fixtureAngles[f], base + s * step);
                    if (d < best - 1e-9) { best = d; bs = s; bf = f; }
                }
            }
            slotOf[bs] = bf;
            used[bf] = true;
        }
        return slotOf;
    }

    static double angDist(double a, double b) {
        return Math.abs(DialGeometry.normalise(a - b + Math.PI) - Math.PI);
    }

    /** Yaw the cube's face is turned to: the wedge bisector, or in hanging mode the nearest axis (box stays block-aligned). */
    double faceAngle(int slot) {
        if (spots == null) return wedgeAngle(slot);
        double[] p = cube(slot);
        double a = Math.atan2(p[1], p[0]);
        return Math.round(a / (Math.PI / 2.0)) * (Math.PI / 2.0);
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
        if (spots != null) {
            double[] p = spots[Math.floorMod(slot, spots.length)];
            return new double[]{p[0], p[1]};
        }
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

    /** Angles of the two Coin Modifier boards (radians, dial-local). Ring mode: one board, see {@link #boardPoint}. */
    double[] boardAngles() {
        if (ring) return new double[]{base};
        if (spots == null) {
            int[] arms = boardArms();
            double[] out = new double[arms.length];
            for (int j = 0; j < arms.length; j++) out[j] = armAngle(arms[j]);
            return out;
        }
        // hanging mode: over the gap of a tight pair of boxes (the dome's boxes hang in pairs either side of its
        // cross arms), on two opposite sides; any gap will do if there are no pairs
        int m = spots.length;
        double[] ang = new double[m];
        for (int i = 0; i < m; i++) ang[i] = Math.atan2(spots[i][1], spots[i][0]);
        java.util.Arrays.sort(ang);
        java.util.List<Double> tight = new java.util.ArrayList<>();
        java.util.List<Double> all = new java.util.ArrayList<>();
        for (int i = 0; i < m; i++) {
            double a = ang[i], b = i + 1 < m ? ang[i + 1] : ang[0] + Math.PI * 2.0;
            double mid = (a + b) / 2.0;
            all.add(mid);
            if (b - a < step * 0.9) tight.add(mid);
        }
        java.util.List<Double> mids = tight.isEmpty() ? all : tight;
        if (m == 1) return new double[]{ang[0] + Math.PI};
        double first = mids.get(0), second = first;
        double far = -1;
        for (double c : mids) {
            double d = angDist(c, first);
            if (d > far) { far = d; second = c; }
        }
        return new double[]{first, second};
    }

    /** Board centre {x, y above the floor, z} for board j of {@link #boardAngles()}. */
    double[] boardPoint(int j) {
        // owner 2026-12-18: ring mode - one board over the middle of the dome, above the cross, among the cubes' height
        if (ring) return new double[]{0.0, cubeTop + 2.5, 0.0};
        double[] angles = boardAngles();
        if (spots == null) return boardCentre(boardArms()[j]);
        double a = angles[j];
        double ux = Math.cos(a), uz = Math.sin(a);
        // stands on the outer edge of the boxes either side of it, just above their lids
        double reach = 0;
        for (int i = 0; i < spots.length; i++) {
            double[] p = spots[i];
            if (angDist(Math.atan2(p[1], p[0]), a) > step) continue;
            reach = Math.max(reach, p[0] * ux + p[1] * uz);
        }
        if (reach <= 0) reach = cubeRadius;
        double r = reach + cubeScale / 2.0 + 0.25;
        return new double[]{ux * r, cubeTop + boardScale * 0.5 + 0.15, uz * r};
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
