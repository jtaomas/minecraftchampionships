package com.mcm.games.gridrunners;

import com.mcm.api.McmCoins;
import com.mcm.api.McmGameContext;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.Locale;

/**
 * Grid Runners team-pool coins, shared by {@code gridrunners15} and the replica. All values are MCC base coins; the core
 * applies the event multiplier and the short-team bonus (never multiply here). A pool is split with
 * {@link McmGameContext#teamShare} (MCC: pool / 4 per member) and paid per online member through
 * {@link McmGameContext#addObjectiveCoins}, so the core prints the usual "+44 coins (reason)" chat line, plays the coin
 * ding and shows the objective banner, the same way as every other game.
 */
public final class GrCoins {
    private GrCoins() {}

    /** MCC room placement pool: {@code first - step * (place - 1)}, never below {@code min} (175, 158, 141 ...). */
    public static double roomPool(double first, double step, int place, double min) {
        return McmCoins.linear(first, step, place, min);
    }

    /** MCC course placement pool (500, 400, 320 ...); places past the table get the last value. */
    public static double coursePool(int[] table, int place) {
        return McmCoins.placementOrLast(table, place);
    }

    /**
     * Pays a team pool to every member in {@code members} (each gets {@code ctx.teamShare(pool, members.size())}).
     * {@code banner} = MCC centre graphic ("ROOM COMPLETED!") or null for a chat line only.
     * @return the per-member share paid (0 if nothing was paid)
     */
    public static double payPool(McmGameContext ctx, Collection<? extends Player> members, double pool, String banner, String reason) {
        if (ctx == null || members == null || members.isEmpty() || pool <= 0) return 0;
        double each = ctx.teamShare(pool, members.size());
        if (each <= 0) return 0;
        for (Player p : members) {
            if (banner != null) ctx.addObjectiveCoins(p.getUniqueId(), each, banner, reason);
            else ctx.addCoins(p.getUniqueId(), each, reason);
        }
        return each;
    }

    /** Reason text for a room clear: "Room 3 cleared, 2nd". */
    public static String roomReason(int roomNumber, int place) {
        return "Room " + roomNumber + " cleared, " + Msg.ordinal(place);
    }

    /** Reason text for the course: "Course completed, 1st". */
    public static String courseReason(int place) {
        return "Course completed, " + Msg.ordinal(place);
    }

    static String fmt(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v); }
}
