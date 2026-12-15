package com.mcm.api;

import org.bukkit.plugin.Plugin;

import java.util.*;

/** Static entry point. Depend on MinecraftMondayCore in your plugin.yml and call these from onEnable. */
public final class McmApi {
    private static final Map<String, McmGame> GAMES = new LinkedHashMap<>();
    private static final Map<String, Plugin> OWNERS = new HashMap<>();
    private static final Map<String, McmMapEditable> EDITABLES = new LinkedHashMap<>();
    private static final Map<String, Plugin> EDITABLE_OWNERS = new HashMap<>();
    private static McmVoteProvider voteProvider;
    private static Bridge bridge;
    private static volatile boolean fastTest;

    private McmApi() {}

    /** Implemented by the core. */
    public interface Bridge {
        String displayNameOf(String gameId);
        List<String> builtInGameIds();
        boolean isChampionshipRunning();
        String currentGameId();
    }

    public static void registerGame(Plugin owner, McmGame game) {
        String id = game.id().toLowerCase(Locale.ROOT);
        GAMES.put(id, game);
        OWNERS.put(id, owner);
        if (game instanceof McmMapEditable me) registerMapEditable(owner, id, me);
        owner.getLogger().info("Registered MCM game '" + id + "' (" + game.displayName() + ")");
    }

    public static void unregisterGame(String id) {
        GAMES.remove(id.toLowerCase(Locale.ROOT));
        OWNERS.remove(id.toLowerCase(Locale.ROOT));
        EDITABLES.remove(id.toLowerCase(Locale.ROOT));
        EDITABLE_OWNERS.remove(id.toLowerCase(Locale.ROOT));
    }

    /** Remove every game registered by a plugin (called automatically when it disables). */
    public static void unregisterAll(Plugin owner) {
        OWNERS.entrySet().removeIf(e -> {
            if (e.getValue().equals(owner)) { GAMES.remove(e.getKey()); return true; }
            return false;
        });
        EDITABLE_OWNERS.entrySet().removeIf(e -> {
            if (e.getValue().equals(owner)) { EDITABLES.remove(e.getKey()); return true; }
            return false;
        });
    }

    /**
     * Make the maps of a game editable with {@code /mcm mapedit} (Map Edit core), see {@link McmMapEditable}. Also done
     * automatically when the registered {@link McmGame} itself implements the interface. Removed with the game.
     */
    public static void registerMapEditable(Plugin owner, String gameId, McmMapEditable editable) {
        String id = gameId.toLowerCase(Locale.ROOT);
        EDITABLES.put(id, editable);
        EDITABLE_OWNERS.put(id, owner);
    }

    /** The map-edit hook of a game, or null. @since the Map Edit core update */
    public static McmMapEditable mapEditable(String gameId) { return gameId == null ? null : EDITABLES.get(gameId.toLowerCase(Locale.ROOT)); }

    /** Plugin that registered the map-edit hook of a game (its data folder holds the overlays), or null. @since the Map Edit core update */
    public static Plugin mapEditableOwner(String gameId) { return gameId == null ? null : EDITABLE_OWNERS.get(gameId.toLowerCase(Locale.ROOT)); }

    /** Ids of every game with editable maps, in registration order. @since the Map Edit core update */
    public static List<String> mapEditableGames() { return new ArrayList<>(EDITABLES.keySet()); }

    public static McmGame game(String id) { return id == null ? null : GAMES.get(id.toLowerCase(Locale.ROOT)); }

    public static Collection<McmGame> games() { return Collections.unmodifiableCollection(GAMES.values()); }

    public static void setVoteProvider(McmVoteProvider provider) { voteProvider = provider; }

    public static McmVoteProvider voteProvider() { return voteProvider; }

    /** Display name for any game id, built-in or registered. */
    public static String displayName(String id) { return bridge == null ? id : bridge.displayNameOf(id); }

    public static List<String> builtInGameIds() { return bridge == null ? List.of() : bridge.builtInGameIds(); }

    public static boolean isChampionshipRunning() { return bridge != null && bridge.isChampionshipRunning(); }

    /** Id of the game running now, or "lobby". */
    public static String currentGameId() { return bridge == null ? "lobby" : bridge.currentGameId(); }

    /** Internal: set by MinecraftMondayCore. */
    public static void setBridge(Bridge b) { bridge = b; }

    /**
     * True while the admin's fast-test mode is on ({@code /mcm fast on|off}). While true every wait a game
     * controls (pre-game/pre-round countdowns, kit selection, intermissions, results, celebrations, title
     * cards) should be cut to at most 1 second. Gameplay timers (round length) are not shortened.
     * See also {@link Waits}.
     * @since 3.2.0
     */
    public static boolean isFastTest() { return fastTest; }

    /** Internal: set by MinecraftMondayCore ({@code /mcm fast}). */
    public static void setFastTest(boolean on) { fastTest = on; }

    private static volatile double previousCoinMultiplier = 1.0;

    /**
     * Event coin multiplier of the last coin game played in this championship (x1.0 before the first one). A vote
     * provider compares the next slot's multiplier with it and plays {@link CoinMultiplierSplash} only when it changes.
     * @since 2026-12-16
     */
    public static double previousCoinMultiplier() { return previousCoinMultiplier; }

    /** Internal: set by MinecraftMondayCore at championship start and when a coin game starts. */
    public static void setPreviousCoinMultiplier(double m) { previousCoinMultiplier = m; }

    /** True when {@code next} differs from {@link #previousCoinMultiplier()} (to 0.001). @since 2026-12-16 */
    public static boolean coinMultiplierChanges(double next) { return Math.abs(next - previousCoinMultiplier) > 1e-3; }

    private static final Map<String, Object> RESULT_DETAIL = new HashMap<>();

    /**
     * Extra per-game data for the championship results page (results/mcc&lt;N&gt;.json, games[i].detail). A game
     * may call this any number of times while it runs (the latest value wins); the core takes it when the game
     * ends. Values: String, Number, Boolean, List and Map (String keys) only.
     * @since 3.2.1
     */
    public static synchronized void putResultDetail(String gameId, Map<String, Object> detail) {
        if (gameId == null) return;
        if (detail == null) RESULT_DETAIL.remove(gameId.toLowerCase(Locale.ROOT));
        else RESULT_DETAIL.put(gameId.toLowerCase(Locale.ROOT), detail);
    }

    /** Internal: the core takes (and clears) a game's result detail when it ends. */
    public static synchronized Object takeResultDetail(String gameId) {
        return gameId == null ? null : RESULT_DETAIL.remove(gameId.toLowerCase(Locale.ROOT));
    }
}
