package com.mcm.games.decisiondome;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * owner 2026-12-15: the roll call during OPENING (REPORT 2 step 2, frames 23-25): one hidden cube at a time flips
 * from "?" to its game, its wedge turns from red to white. Pure timing, unit-tested without a server.
 *
 * <p>Only games the players have not seen yet are called (all of them on the first vote, the topped-up game on later
 * votes, like MCC's "New Game Added!"), so later domes stay as short as before. The per-game interval is 2.5 s but
 * shrinks so a full 8-game roll call fits in {@code maxTicks}; OPENING is stretched only as far as the roll call and
 * the coin multiplier title need.</p>
 */
final class RollCall {
    private final List<Integer> slots;
    private final int lead;
    private final int interval;
    private int next;

    RollCall(List<Integer> slots, int leadTicks, int intervalTicks) {
        this.slots = new ArrayList<>(slots == null ? List.of() : slots);
        this.lead = Math.max(0, leadTicks);
        this.interval = Math.max(1, intervalTicks);
    }

    /** Ticks between two flips: {@code perGame}, shortened so {@code count} flips fit in {@code max}, never below {@code min}. */
    static int interval(int count, int perGame, int max, int min) {
        if (count <= 0) return perGame;
        return Math.max(min, Math.min(perGame, max / count));
    }

    /** OPENING length that fits lead-in + roll call + multiplier title; never shorter than configured. */
    static int openingTicks(int configured, int count, int interval, int lead, int title) {
        return Math.max(configured, lead + Math.max(0, count) * interval + title);
    }

    /** Slots whose flip is due at this OPENING tick (each slot is returned once). */
    List<Integer> due(int phaseTick) {
        List<Integer> out = new ArrayList<>();
        while (next < slots.size() && phaseTick >= lead + next * interval) out.add(slots.get(next++));
        return out;
    }

    /** Everything not flipped yet (OPENING ended early, e.g. fast-test): flip it all now. */
    List<Integer> rest() {
        List<Integer> out = new ArrayList<>(slots.subList(next, slots.size()));
        next = slots.size();
        return out;
    }

    boolean done() { return next >= slots.size(); }

    int count() { return slots.size(); }

    /** OPENING tick at which the coin multiplier title shows (right after the last flip). */
    int titleTick() { return lead + Math.max(0, slots.size() - 1) * interval + Math.min(interval, 30); }

    /** "×2.5" (one decimal, like the MCC board). */
    static String multiplier(double m) {
        boolean tenths = Math.abs(m * 10 - Math.round(m * 10)) < 1e-6;
        return "×" + String.format(Locale.ROOT, tenths ? "%.1f" : "%.2f", m);
    }
}
