package com.mcm.games.acerace;

import com.mcm.api.McmGameContext;
import org.bukkit.configuration.ConfigurationSection;

import java.util.List;
import java.util.UUID;

/**
 * Ace Race coins ([MCC] official values: 400 - 10 per place, placement 300/240/180..., stretched over the field; OURS small checkpoint/lap pay) (base x1.0; the core applies the event multiplier). See game-plugins/COINS.md.
 * Finishing pays {@code finish-first} to the 1st finisher and {@code finish-step} less to each later finisher;
 * on top, the final placement pays the {@code placement} bonus. Checkpoint/lap coins are OURS: 0 when the config has no value,
 * switched on in config.yml by the owner (2026-12-04: coins for every checkpoint reached, every lap). Not finishing pays no finish coins.
 */
public final class RaceScoring {
    int finishFirst = 400;   // [MCC]
    int finishStep = 10;     // [MCC]
    int checkpointCoins = 0;  // [MCC] none (was OURS 20)
    int lapCoins = 0;         // [MCC] none (was OURS 40)
    /** [MCC] 1st 300, 2nd 240, 3rd 180, 4th-9th 120, 10th-14th 60, 15th-19th 15, then nothing. */
    int[] placement = {300, 240, 180, 120, 120, 120, 120, 120, 120, 60, 60, 60, 60, 60, 15, 15, 15, 15, 15};
    /**
     * owner 2026-12-15 (one coin system at every player count, game-plugins/COINS.md "Scaling"): MCC's ladder (400 - 10 per
     * place) and placement table (top 19) are made for 40 racers. With {@code field-reference: 40} they are stretched over the
     * real field: place p of N reads MCC place 1 + floor((p - 1) x 40 / N), and the placement table pays the same share of the
     * field (19 of 40). 0 = off (fixed MCC values).
     */
    int fieldRef = 0;
    /** Racers in this race (set at the start); the field the tables are stretched over. */
    int field = 0;

    /** Reads the {@code coins:} section of config.yml (missing keys keep the MCC defaults). */
    public void load(ConfigurationSection c) {
        if (c == null) return;
        finishFirst = c.getInt("coins.finish-first", finishFirst);
        finishStep = c.getInt("coins.finish-step", finishStep);
        checkpointCoins = c.getInt("coins.checkpoint", checkpointCoins);
        lapCoins = c.getInt("coins.lap", lapCoins);
        fieldRef = Math.max(0, c.getInt("coins.field-reference", fieldRef));
        List<Integer> l = c.getIntegerList("coins.placement");
        if (!l.isEmpty()) placement = l.stream().mapToInt(Integer::intValue).toArray();
    }

    public void checkpoint(McmGameContext ctx, UUID player, int cp, int total) {
        if (ctx != null && checkpointCoins > 0) ctx.addObjectiveCoins(player, checkpointCoins, null, "Checkpoint " + cp + "/" + total + " completed");
    }

    /** owner 2026-12-04: checkpoint coins on every lap; returns the base coins paid (0 when off). */
    public int checkpoint(McmGameContext ctx, UUID player, int lap, int laps, int cp, int total) {
        if (ctx == null || checkpointCoins <= 0) return 0;
        String where = laps > 1 ? "Lap " + lap + "/" + laps + " - checkpoint " : "Checkpoint ";
        ctx.addObjectiveCoins(player, checkpointCoins, null, where + cp + "/" + total + " reached");
        return checkpointCoins;
    }

    /** Lap coins for a lap that is not the last (the last one pays the finish); returns the base coins paid. */
    public int lap(McmGameContext ctx, UUID player, int lap, int laps) {
        if (ctx == null || lap >= laps || lapCoins <= 0) return 0;
        ctx.addObjectiveCoins(player, lapCoins, "LAP COMPLETED!", "Lap " + lap + "/" + laps + " completed");
        return lapCoins;
    }

    /** owner 2026-12-15: the number of racers at the start of the race (the field the MCC tables are stretched over). */
    public void setField(int racers) { field = Math.max(0, racers); }

    /** MCC place (1-based) that place {@code place} of this field reads from the 40-racer tables. */
    int mccPlace(int place) {
        if (fieldRef <= 0 || field <= 0) return place;
        return 1 + (int) Math.floor((place - 1) * (double) fieldRef / field);
    }

    /** Kept for callers; the finish coins depend on the place and are paid by {@link #place}. */
    public void finish(McmGameContext ctx, UUID player) { }

    /** Finish coins for the {@code place}-th finisher (1-based): 400, 390, 380, ... never below 0. */
    public int finishCoins(int place) {
        return place < 1 ? 0 : Math.max(0, finishFirst - finishStep * (mccPlace(place) - 1));
    }

    /** Placement bonus for {@code place} (1-based), 0 past the table. */
    public int placementCoins(int place) {
        if (place < 1) return 0;
        if (fieldRef > 0 && field > 0) {
            // the top 19 of 40 = the same share of this field, reading the table evenly
            int paid = Math.max(1, (int) Math.round(placement.length * (double) field / fieldRef));
            if (paid >= field && placement.length >= fieldRef) paid = field;
            if (place > paid) return 0;
            return placement[Math.min(placement.length - 1, (int) Math.floor((place - 1) * (double) placement.length / paid))];
        }
        return place <= placement.length ? placement[place - 1] : 0;
    }

    public void place(McmGameContext ctx, UUID player, int place) {
        if (ctx == null || place < 1) return;
        int total = finishCoins(place) + placementCoins(place);
        ctx.addObjectiveCoins(player, total, "LAP COMPLETED!", "Finished in " + ordinal(place) + " place");
    }

    /** owner 2026-12-04: same coins, with the game's own MCC finish sentence as the coin line (no centre banner). */
    public void place(McmGameContext ctx, UUID player, int place, String line) {
        if (ctx == null || place < 1) return;
        int total = finishCoins(place) + placementCoins(place);
        if (total <= 0) return;
        // owner 2026-12-04: the MCC finish line ("You finished the race ...") is green in the coin chat line
        try { ctx.addObjectiveCoins(player, total, null, line, org.bukkit.ChatColor.GREEN); }
        catch (Throwable older) { ctx.addObjectiveCoins(player, total, null, line); }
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
