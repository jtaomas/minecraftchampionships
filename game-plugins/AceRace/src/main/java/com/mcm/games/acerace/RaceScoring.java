package com.mcm.games.acerace;

import com.mcm.api.McmGameContext;
import org.bukkit.configuration.ConfigurationSection;

import java.util.List;
import java.util.UUID;

/**
 * Ace Race coins (rebalanced after MCC 1; MCC itself pays 400/700 and no checkpoints) (base x1.0; the core applies the event multiplier). See game-plugins/COINS.md.
 * Finishing pays {@code finish-first} to the 1st finisher and {@code finish-step} less to each later finisher;
 * on top, the final placement pays the {@code placement} bonus. Checkpoints and laps pay too; not finishing pays no finish/placement coins.
 */
public final class RaceScoring {
    int finishFirst = 150;
    int finishStep = 4;
    int checkpointCoins = 20;
    int lapCoins = 40;
    /** 1st 100, 2nd 80, 3rd 60, 4th-9th 40, 10th-14th 20, 15th-19th 10, then nothing. */
    int[] placement = {100, 80, 60, 40, 40, 40, 40, 40, 40, 20, 20, 20, 20, 20, 10, 10, 10, 10, 10};

    /** Reads the {@code coins:} section of config.yml (missing keys keep the MCC defaults). */
    public void load(ConfigurationSection c) {
        if (c == null) return;
        finishFirst = c.getInt("coins.finish-first", finishFirst);
        finishStep = c.getInt("coins.finish-step", finishStep);
        checkpointCoins = c.getInt("coins.checkpoint", checkpointCoins);
        lapCoins = c.getInt("coins.lap", lapCoins);
        List<Integer> l = c.getIntegerList("coins.placement");
        if (!l.isEmpty()) placement = l.stream().mapToInt(Integer::intValue).toArray();
    }

    public void checkpoint(McmGameContext ctx, UUID player, int cp, int total) {
        if (ctx != null && checkpointCoins > 0) ctx.addObjectiveCoins(player, checkpointCoins, null, "Checkpoint " + cp + "/" + total + " completed");
    }

    public void lap(McmGameContext ctx, UUID player, int lap, int laps) {
        if (ctx != null && lap < laps && lapCoins > 0) ctx.addObjectiveCoins(player, lapCoins, "LAP COMPLETED!", "Lap " + lap + "/" + laps + " completed");
    }

    /** Kept for callers; the finish coins depend on the place and are paid by {@link #place}. */
    public void finish(McmGameContext ctx, UUID player) { }

    /** Finish coins for the {@code place}-th finisher (1-based): 150, 146, 142, ... never below 0. */
    public int finishCoins(int place) {
        return place < 1 ? 0 : Math.max(0, finishFirst - finishStep * (place - 1));
    }

    /** Placement bonus for {@code place} (1-based), 0 past the table. */
    public int placementCoins(int place) {
        return (place >= 1 && place <= placement.length) ? placement[place - 1] : 0;
    }

    public void place(McmGameContext ctx, UUID player, int place) {
        if (ctx == null || place < 1) return;
        int total = finishCoins(place) + placementCoins(place);
        ctx.addObjectiveCoins(player, total, "LAP COMPLETED!", "Finished in " + ordinal(place) + " place");
    }

    private static String ordinal(int n) {
        int m = n % 100;
        if (m >= 11 && m <= 13) return n + "th";
        return n + switch (n % 10) { case 1 -> "st"; case 2 -> "nd"; case 3 -> "rd"; default -> "th"; };
    }

    /** Total coins for a place (finish + placement bonus), for HUD/result text. */
    public int placePoints(int place) {
        return finishCoins(place) + placementCoins(place);
    }
}
