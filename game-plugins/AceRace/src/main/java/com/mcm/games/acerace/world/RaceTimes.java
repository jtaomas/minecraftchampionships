package com.mcm.games.acerace.world;

import java.util.Locale;

/** owner 2026-12-04: MCC Ace Race time strings ("04:33.00", "+4.25s") and places ("1st"). */
final class RaceTimes {
    private RaceTimes() { }

    /** mm:ss.cc, e.g. 04:33.00 (MCC chat and sidebar). */
    static String clock(long millis) {
        long t = Math.max(0, millis);
        return String.format(Locale.ROOT, "%02d:%02d.%02d", t / 60_000L, (t / 1000L) % 60L, (t / 10L) % 100L);
    }

    /** Gap behind the leader: "+4.25s" under a minute, "+1:04.25" above. */
    static String gap(long millis) {
        long t = Math.max(0, millis);
        if (t < 60_000L) return String.format(Locale.ROOT, "+%d.%02ds", t / 1000L, (t / 10L) % 100L);
        return String.format(Locale.ROOT, "+%d:%02d.%02d", t / 60_000L, (t / 1000L) % 60L, (t / 10L) % 100L);
    }

    /** Signed gap, MCC sidebar style: "-41.70s" (ahead of the viewer) / "+7.90s" (behind). */
    static String signedGap(long millis) {
        String g = gap(Math.abs(millis));
        return millis < 0 ? "-" + g.substring(1) : g;
    }

    static String ordinal(int n) {
        int m = n % 100;
        if (m >= 11 && m <= 13) return n + "th";
        return n + switch (n % 10) { case 1 -> "st"; case 2 -> "nd"; case 3 -> "rd"; default -> "th"; };
    }
}
