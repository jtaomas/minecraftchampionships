package com.mcm.games.hungergames;

import org.bukkit.Location;

/**
 * owner 2026-12-09: MCC's border is a particle wall, not a vanilla world border (which stops building outside it and is
 * buggy one block from the edge). This holds the square wall the game used to keep in the vanilla border: centre, size
 * and a timed shrink, with the same method names so the game logic reads the same. The game draws it and deals the
 * damage itself ({@link SurvivalGamesGame}); the vanilla border stays off.
 */
final class SoftBorder {
    private static final double NONE = 59_999_968;

    private double cx, cz;
    private double fromSize = NONE, toSize = NONE;
    private long fromMs, toMs;
    private double damageBuffer = 0, damageAmount = 1.5;

    void setCenter(double x, double z) { cx = x; cz = z; }

    /** Centre as a location (world-less: only X and Z are meant to be read). */
    Location getCenter() { return new Location(null, cx, 0, cz); }

    double centerX() { return cx; }
    double centerZ() { return cz; }

    /** Side length right now (moves linearly during a timed shrink). */
    double getSize() {
        long now = System.currentTimeMillis();
        if (now >= toMs || toMs <= fromMs) return toSize;
        double t = (now - fromMs) / (double) (toMs - fromMs);
        return fromSize + (toSize - fromSize) * t;
    }

    void setSize(double size) { fromSize = toSize = size; fromMs = toMs = System.currentTimeMillis(); }

    void setSize(double size, long seconds) {
        double cur = getSize();
        fromSize = cur;
        toSize = size;
        fromMs = System.currentTimeMillis();
        toMs = fromMs + Math.max(0, seconds) * 1000L;
    }

    void setDamageBuffer(double b) { damageBuffer = Math.max(0, b); }
    void setDamageAmount(double a) { damageAmount = Math.max(0, a); }
    double damageBuffer() { return damageBuffer; }
    double damageAmount() { return damageAmount; }
    void setWarningDistance(int d) { }
    void setWarningTime(int t) { }

    /** No wall (between games). */
    void reset() { cx = cz = 0; setSize(NONE); }

    boolean active() { return getSize() < NONE / 2; }

    /** Blocks outside the wall (> 0 = outside), Chebyshev distance: the wall is a square. */
    double outsideBy(Location l) {
        return Math.max(Math.abs(l.getX() - cx), Math.abs(l.getZ() - cz)) - getSize() / 2.0;
    }
}
