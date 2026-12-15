package com.mcm.games.hitw;

/**
 * owner 2026-12-15: one difficulty curve for the whole round, shared by the wall difficulty and the wall speed (replaces
 * the Easy / Medium / Difficult / Extreme tier schedule). Pure maths, no Bukkit, so the unit test can run it.
 *
 * <p>Progress {@code p} goes from 0 at GO to 1 at {@code rampSeconds} ({@code p = (t / ramp) ^ power}, then stays 1).
 * The target rating goes from {@code startRating} to {@code endRating} with {@code p}; the speed goes from
 * {@code speedStart} to {@code speedEnd} with the same {@code p}, then keeps creeping up by {@code afterRampPerSecond}
 * (up to {@code speedMax}) so a round with no time limit still ends. A hard wall at high speed is harder than its
 * rating says, so the target is lowered by up to {@code speedRelief} rating points as the speed rises
 * (the full relief at {@code speedEnd}, up to twice that past it).
 */
final class WallCurve {
    /** Sidebar / debug names, spread evenly over the ramp; the last one once the ramp is over. */
    static final String[] NAMES = {"Easy", "Normal", "Moderate", "Challenging", "Difficult", "Very Difficult", "Extreme",
            "Crazy Extreme"};

    final double rampSeconds;
    final double power;
    final double startRating, endRating;
    /** Width (standard deviation, in rating points) of the bell around the target. */
    final double spread;
    /** Weight every wall keeps however far it is from the target (the "long shot": rare but always possible). */
    final double longShot;
    /** Rating points taken off the target at full speed (speedEnd). */
    final double speedRelief;
    /** Weight cut for a wall seen 1 wall ago (0..1); it fades out linearly over {@code repeatMemory} walls. */
    final double repeatPenalty;
    final int repeatMemory;
    final boolean speedRamp;
    final double speedStart, speedEnd, afterRampPerSecond, speedMax;

    WallCurve(double rampSeconds, double power, double startRating, double endRating, double spread, double longShot,
              double speedRelief, double repeatPenalty, int repeatMemory,
              boolean speedRamp, double speedStart, double speedEnd, double afterRampPerSecond, double speedMax) {
        this.rampSeconds = Math.max(1, rampSeconds);
        this.power = Math.max(0.1, power);
        this.startRating = startRating;
        this.endRating = endRating;
        this.spread = Math.max(0.1, spread);
        this.longShot = Math.max(0, longShot);
        this.speedRelief = Math.max(0, speedRelief);
        this.repeatPenalty = Math.max(0, Math.min(1, repeatPenalty));
        this.repeatMemory = Math.max(1, repeatMemory);
        this.speedRamp = speedRamp;
        this.speedStart = Math.max(0.5, speedStart);
        this.speedEnd = Math.max(this.speedStart, speedEnd);
        this.afterRampPerSecond = Math.max(0, afterRampPerSecond);
        this.speedMax = Math.max(this.speedEnd, speedMax);
    }

    /** The defaults (same numbers as config.yml). */
    static WallCurve defaults() {
        return new WallCurve(180, 1.0, 3.0, 8.0, 1.3, 0.05, 0.5, 0.9, 80,
                true, 3.3, 8.0, 0.025, 40);
    }

    /** 0 at GO .. 1 at the end of the ramp (and after it). */
    double progress(double sec) {
        double x = Math.max(0, Math.min(1, sec / rampSeconds));
        return Math.pow(x, power);
    }

    /** Target rating before the speed relief. */
    double rawTarget(double sec) {
        return startRating + (endRating - startRating) * progress(sec);
    }

    /** Wall speed in blocks per second {@code sec} seconds into the round. */
    double speed(double sec) {
        if (!speedRamp) return speedStart;
        if (sec <= rampSeconds) return speedStart + (speedEnd - speedStart) * progress(sec);
        return Math.min(speedMax, speedEnd + afterRampPerSecond * (sec - rampSeconds));
    }

    /** Rating points taken off the target because the walls are fast. */
    double relief(double sec) {
        if (speedEnd <= speedStart) return 0;
        double f = (speed(sec) - speedStart) / (speedEnd - speedStart);
        return speedRelief * Math.max(0, Math.min(2, f));
    }

    /** The rating the picker aims at. */
    double target(double sec) {
        return rawTarget(sec) - relief(sec);
    }

    /** MCC-style difficulty name for the sidebar. */
    String name(double sec) {
        if (sec >= rampSeconds) return NAMES[NAMES.length - 1];
        int i = (int) Math.floor(Math.max(0, sec) / rampSeconds * (NAMES.length - 1));
        return NAMES[Math.max(0, Math.min(NAMES.length - 2, i))];
    }
}
