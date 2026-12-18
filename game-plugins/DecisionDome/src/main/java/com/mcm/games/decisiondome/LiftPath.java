package com.mcm.games.decisiondome;

/**
 * owner 2026-12-18: the path of {@link DomeLift}, pure maths in dial-local coordinates (x, height above the dial floor,
 * z) so it is tested without a server: first in over the dial just above pod height (well under the cube ring), then
 * straight up between the cross arms into the top of the dome.
 */
final class LiftPath {
    private LiftPath() {}

    /** Feet height of the hover, above the dial floor (the dome's centre is open up there, above the cross). */
    static final double TOP = 22.0;
    /** Share of the flight spent moving in over the dial before rising. */
    static final double IN_SHARE = 0.4;
    /** Height gained while moving in. */
    static final double IN_RISE = 1.0;


    /**
     * Hover spot of the k-th rider (dial-local x, height, z): between the cross arms (diagonals), on the side the rider
     * comes from, spread a little so a team does not end up in one block.
     */
    static double[] target(int k, double fromX, double fromZ) {
        double bearing = Math.atan2(fromZ, fromX);
        double diag = Math.PI / 4.0 + Math.round((bearing - Math.PI / 4.0) / (Math.PI / 2.0)) * (Math.PI / 2.0);
        double a = diag + Math.toRadians((Math.floorMod(k, 5) - 2) * 7.0);
        double r = 2.4 + 0.7 * Math.floorMod(k, 3);
        return new double[]{Math.cos(a) * r, TOP + 0.4 * Math.floorMod(k, 4), Math.sin(a) * r};
    }

    /** Position at {@code t} in [0, 1]: in over the dial at pod height (eased), then up (eased). */
    static double[] path(double[] from, double[] to, double t) {
        t = Math.max(0.0, Math.min(1.0, t));
        if (t <= IN_SHARE) {
            double u = smooth(t / IN_SHARE);
            return new double[]{from[0] + (to[0] - from[0]) * u, from[1] + IN_RISE * u, from[2] + (to[2] - from[2]) * u};
        }
        double u = smooth((t - IN_SHARE) / (1.0 - IN_SHARE));
        double y0 = from[1] + IN_RISE;
        return new double[]{to[0], y0 + (to[1] - y0) * u, to[2]};
    }

    private static double smooth(double u) { return u * u * (3.0 - 2.0 * u); }
}
