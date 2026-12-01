package com.mcm.games.sandsoftime;

import org.bukkit.ChatColor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * One side in Sands of Time: its sand timer (MCC: one physical timer per team), the banked team pool and the
 * pickups it has taken in its pyramid copy. Ported from the classic game's per-side Dungeon state.
 */
final class PyramidTeam {
    enum State { INSIDE, DONE, LOCKED }

    final String sideKey;
    final String label;
    final ChatColor color;
    /** The run copy this team plays in (set when the worlds are loaded). */
    PyramidInstance inst;
    /** Snapshot at start: the side's online participants. */
    final List<UUID> members = new ArrayList<>();
    /** Registered size 1 (a solo tester): the only case that auto-revives (OURS, not MCC). */
    boolean solo;
    /** Team sand timer in ticks. */
    int ticksLeft;
    /** False during the hold and the 30 s grace. */
    boolean draining;
    State state = State.INSIDE;
    /** Banked team pool in base coins (Sphinx 80 % + exit 100 %). */
    double banked;
    /** Pickups (by Pickup.idx) this team has taken. */
    final Set<Integer> got = new HashSet<>();
    /** Sand-sacrifice altars this team has used. */
    final Set<Integer> sacrificed = new HashSet<>();

    PyramidTeam(String sideKey, String label, ChatColor color) {
        this.sideKey = sideKey;
        this.label = label;
        this.color = color == null ? ChatColor.WHITE : color;
    }

    boolean isSoloSide() { return sideKey.startsWith("SOLO:"); }

    /** "[Red Team]" in the team colour (MCC chat form). */
    String bracket() { return color + "[" + ChatColor.stripColor(label) + "]"; }

    int seconds() { return Math.max(0, (ticksLeft + 19) / 20); }
}
