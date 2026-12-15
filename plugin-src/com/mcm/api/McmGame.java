package com.mcm.api;

import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * A minigame that the MinecraftMondayCore tournament can run as one event in its rotation.
 *
 * Register it from your plugin's onEnable with {@link McmApi#registerGame}. The core calls
 * {@link #start} on the main thread with every online player as a participant; the game must
 * call {@link McmGameContext#finish} exactly once when it is over. If an admin skips or stops
 * the event, the core calls {@link #stop} instead, and the game must clean up without calling finish.
 */
public interface McmGame {
    /** Short lowercase id used in /mcm play &lt;id&gt; and config playlists, e.g. "buildmart". */
    String id();

    /** Name shown in titles, the boss bar and the sidebar, e.g. "Build Mart". */
    String displayName();

    /** Icon for the admin GUI. */
    default Material icon() { return Material.COMMAND_BLOCK; }

    /** One-line description for the admin GUI. */
    default String description() { return ""; }

    /** Start the game. Teleport players into your arena and run it. */
    void start(McmGameContext ctx);

    /** Force-stop: cancel tasks, restore the arena. Do NOT call ctx.finish(). The core returns players to the lobby. */
    void stop();

    /**
     * Return true if the core should keep drawing its sidebar and boss bar during this game
     * (fill them via ctx.setSidebarLines / ctx.setTimer). Return false if your game sets its own scoreboard.
     */
    default boolean useCoreScoreboard() { return true; }

    /** A player joined the server mid-game. Default: the core puts them in spectator mode. Return true if you handled it. */
    default boolean onLateJoin(Player player, McmGameContext ctx) { return false; }

    /**
     * An admin moves a participant to another team while this game runs. Called before the core changes the team.
     * Return true if the game moved the player itself (its side lists, scoreboard teams, kit colours). The core always
     * applies the move right after this call (owner 2026-12-15: moves are instant). Default false: the game keeps
     * treating him as his old team until it ends (his name tag and new coins still follow the new team).
     * @param oldSideKey "TEAM:Red" / "SOLO:uuid"   @param newSideKey the same form ("SOLO:uuid" = no team)
     */
    default boolean onTeamChange(Player player, String oldSideKey, String newSideKey, McmGameContext ctx) { return false; }

    // ---------------------------------------------------------------------------------------------
    // Admin testing hooks (core 3.2.0+). All optional; the defaults mean "not supported".
    // ---------------------------------------------------------------------------------------------

    /**
     * Admin ran {@code /mcm skipwait}: end whatever waiting phase is running right now (countdown, kit select,
     * intermission, results) and go straight to the next phase. Return true if something was skipped.
     */
    default boolean skipWait() { return false; }

    /**
     * Admin ran {@code /mcm skip}: end the current round/map immediately with no points for it and move to the
     * next one (if it was the last one, end the game normally via finish). Return true if handled; games with a
     * single round return false.
     */
    default boolean skipRound() { return false; }

    /** Map/arena ids this game can play, for {@code /mcm map}. Empty = no selectable maps. */
    default java.util.List<String> maps() { return java.util.List.of(); }

    /** Admin ran {@code /mcm map <id>}: the next round uses that map. Return false if unknown/unsupported. */
    default boolean forceNextMap(String id) { return false; }

    /** Id or name of the map/arena/course being played right now, for the chat feedback log; null if the game has only one. */
    default String currentMap() { return null; }

    /**
     * Display title of the current map for the sidebar's map line ("MCC 6 Replica (full)" instead of the id
     * "mcc6_full"); default = {@link #currentMap()}. The feedback log keeps using the id. @since 3.7.0
     */
    default String currentMapTitle() { return currentMap(); }
}
