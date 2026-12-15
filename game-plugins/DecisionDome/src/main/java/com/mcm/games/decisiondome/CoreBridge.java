package com.mcm.games.decisiondome;

import com.mcm.api.McmCoins;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.UUID;

/**
 * owner 2026-12-15: two things the vote request does not carry, read from the core without changing it.
 * The dome is a vote provider, not an McmGame, so the core never calls onLateJoin / onTeamChange during a vote
 * (it is in the LOBBY state then); the dome follows team changes itself and needs the live team of a player.
 * The coin multiplier of the next slot is computed by the core (playlist slot, no-coin games, config tables).
 *
 * <p>Both go through reflection on MinecraftMondayCore (private field {@code scoring}, package method
 * {@code computeCoinMultiplier}). If the core changes, they fail soft: no team sync, multiplier from the MCC table.
 * The clean fix is a core API (McmApi.teamOf / McmVoteRequest.coinMultiplier).</p>
 */
final class CoreBridge {
    private static Object scoring;
    private static Method getTeam;
    private static boolean teamFailed;

    private CoreBridge() {}

    private static Plugin core() { return Bukkit.getPluginManager().getPlugin("MinecraftMondayCore"); }

    /** The player's tournament team right now; null = no team. Throws IllegalStateException when unreadable. */
    static String teamOf(UUID id) {
        if (teamFailed) throw new IllegalStateException("team lookup unavailable");
        try {
            if (getTeam == null) {
                Plugin core = core();
                if (core == null) throw new IllegalStateException("no core");
                Field f = core.getClass().getDeclaredField("scoring");
                f.setAccessible(true);
                scoring = f.get(core);
                getTeam = scoring.getClass().getMethod("getTeam", UUID.class);
            }
            Object t = getTeam.invoke(scoring, id);
            return t == null ? null : t.toString();
        } catch (Throwable t) {
            teamFailed = true;
            throw new IllegalStateException("team lookup unavailable: " + t, t);
        }
    }

    /**
     * Coin multiplier of the slot the vote fills, as the core will apply it. {@code eventIndex} is the 1-based
     * playlist slot from the request (fallback: MCC 8-game table).
     */
    static double nextCoinMultiplier(Collection<String> candidateIds, int eventIndex) {
        try {
            Plugin core = core();
            if (core != null) {
                Method m = core.getClass().getDeclaredMethod("computeCoinMultiplier", String.class);
                m.setAccessible(true);
                double best = 0;
                for (String id : candidateIds) {
                    if (id == null) continue;
                    Object v = m.invoke(core, id);
                    if (v instanceof Number num) best = Math.max(best, num.doubleValue());
                }
                if (best > 0) return best;
            }
        } catch (Throwable ignored) { }
        return McmCoins.multiplier(Math.max(0, eventIndex - 1), McmCoins.MCC_EIGHT.length,
                McmCoins.MCC_EIGHT, McmCoins.MCC_SIX);
    }
}
