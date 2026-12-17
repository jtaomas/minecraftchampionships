package com.mcm.api;

import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Everything a game needs from the tournament while it runs. All methods must be called on the main thread. */
public interface McmGameContext {
    /**
     * Players taking part: everyone online when the game started minus anyone who has since quit (a player who rejoins
     * and is handed back through {@link McmGame#onLateJoin} is a participant again). Staff / spectators
     * ({@code /mcm spectate}, config {@code staff}, permission {@code mcm.staff}) and, during a championship, players
     * without a team are never participants: they spectate.
     */
    Collection<Player> participants();

    /** Tournament team name ("Red", "Blue", ...) or null if the player is playing solo. */
    String teamOf(UUID player);

    /** Chat colour for a team name (white for null). */
    ChatColor teamColor(String team);

    /**
     * Participants grouped into sides. Key is "TEAM:&lt;name&gt;" (e.g. "TEAM:Red") or "SOLO:&lt;uuid&gt;" for a solo player.
     * Use this to split players into arenas/teams.
     */
    Map<String, List<Player>> sides();

    /** Human-readable side label with colour, e.g. "§cRed Team" or a solo player's name. */
    String sideLabel(String sideKey);

    /**
     * Side keys (same format as {@link #sides()}) of participating sides, ordered by total tournament
     * points, highest first. Only sides with at least one online participant are included. Limited to n (n &lt;= 0 = all).
     */
    List<String> topSides(int n);

    /** Total tournament points of a side so far (sum of its members' points). */
    int sidePoints(String sideKey);

    /** Award points to one player (rolls into their team total). */
    void addPoints(UUID player, int points, String reason);

    /** Award points to a whole side, split evenly across its online members. */
    void addSidePoints(String sideKey, int points, String reason);

    // ---------------------------------------------------------------------------------------------
    // MCC coins (core 3.3.0+). Games pass BASE coins (the x1.0 wiki values, see game-plugins/COINS.md);
    // the core applies the event multiplier of the current game slot and keeps fractions exact.
    // addPoints/addSidePoints are multiplied the same way.
    // ---------------------------------------------------------------------------------------------

    /**
     * Award base MCC coins to one player (may be fractional, e.g. 12.5; negative takes coins away, as in Meltdown).
     * The core multiplies by {@link #coinMultiplier()} and prints "+N coins (reason)".
     * @since 3.3.0
     */
    default void addCoins(UUID player, double coins, String reason) {
        addPoints(player, (int) Math.round(coins), reason);
    }

    /**
     * Team-only coins: paid like {@link #addCoins} (multiplier, team boost, ELO nerf) and counted in the team total, but not
     * in the player's individual coin count (e.g. Battle Box bench share). Older cores: same as addCoins. @since 3.9.0
     */
    default void addTeamOnlyCoins(UUID player, double coins, String reason) {
        addCoins(player, coins, reason);
    }

    /**
     * MCC "shared amongst the team": a team pool of base coins (e.g. Battle Box round win = 160). Each online
     * member of the side receives {@code pool / 4} (MCC's team size, config {@code coins.mcc-team-size}), so a
     * player earns exactly the MCC per-member share whatever our team size is. Config
     * {@code coins.team-pool-split: team} splits the pool across the side's online members instead.
     * @since 3.3.0
     */
    default void addTeamCoins(String sideKey, double pool, String reason) {
        addSidePoints(sideKey, (int) Math.round(pool), reason);
    }

    /**
     * Per-member share of a team pool for a group of {@code members} online players, for games whose groups are
     * not tournament sides (squads of solos, split teams): {@code pool / 4} by default (MCC per-member share), or
     * {@code pool / members} with {@code coins.team-pool-split: team}. Pay it with {@link #addCoins}. @since 3.3.0
     */
    default double teamShare(double pool, int members) { return members <= 0 ? 0 : pool / members; }

    /**
     * Kill coins (MCC "ELIMINATION!" banner: crossed swords + the victim's name, double/triple tiers, ~4 s). The core
     * pays like {@link #addCoins}, prints the MCC chat line and shows the banner to the killer. A core without the
     * feature just pays and prints. {@code victim} may be null when the victim is not a player.
     * @since 3.4.0
     */
    default void addKillCoins(UUID killer, double coins, UUID victim, String victimName, String reason) {
        addCoins(killer, coins, reason);
    }

    /**
     * Objective coins. {@code banner} is the MCC centre graphic for this objective ("LAP COMPLETED!",
     * "ROOM COMPLETED!") or null where MCC shows none (TGTTOS finish, Hole in the Wall, checkpoints): chat line and
     * sound only.
     * @since 3.4.0
     */
    default void addObjectiveCoins(UUID player, double coins, String banner, String reason) {
        addCoins(player, coins, reason);
    }

    /**
     * Only the MCC objective graphic (dark box, green {@code banner} over {@code line2}, e.g. "BUILD COMPLETED!" over the
     * build name, "COURSE COMPLETED!" over the ending) without paying anything, for games that pay their coins with
     * another call. Older cores: no-op. @since 3.7.0
     */
    default void showObjectiveBanner(UUID player, String banner, String line2) { }

    /** The event coin multiplier of the game running now (x1.0 outside a championship). @since 3.3.0 */
    default double coinMultiplier() { return 1.0; }

    /**
     * Short-team bonus of a player: {@code fullTeamSize() / registeredTeamSize(own side)} (a team of 3 on a full size of 4 =
     * 1.333, a duo 2.0), 1.0 for a full team, a team above the full size (owner 2026-12-17: never below 1.0, no deduction), a solo player or with config {@code coins.short-team-bonus: false}. The core
     * already applies it to {@link #addCoins}, {@link #addKillCoins}, {@link #addObjectiveCoins}, {@link #addPoints} and
     * {@link #addTeamCoins} (pools stay equal to a full team's), so games must NOT multiply by it again; it is exposed for
     * displays and for games that decide things by it. Snapshotted when the game starts. @since 3.5.0
     */
    default double teamCoinFactor(UUID player) { return 1.0; }

    /**
     * Head-to-head games where two teams face each other (a match, a hunter-vs-runner pairing). owner 2026-12-15: while any
     * pairing is active, no team gets the automatic short-team factor (the game benches the bigger side and pays per player);
     * a manual /mcm boost still applies. (Before 2026-12-15 both teams used the LARGER of their two factors.) Keys are side keys ("TEAM:Red"); solo/squad keys and a team paired with
     * itself are ignored. Call again for each new pairing and {@link #clearOpponents(String, String)} (or
     * {@link #clearOpponents()}) when the match ends; the core also clears everything when the game ends.
     * Older cores lack this method: call it inside try/catch for NoSuchMethodError/AbstractMethodError. @since 3.8.0
     */
    default void setOpponents(String sideA, String sideB) { }

    /** Ends the pairing made by {@link #setOpponents} for these two sides. @since 3.8.0 */
    default void clearOpponents(String sideA, String sideB) { }

    /** Ends every head-to-head pairing of this game. @since 3.8.0 */
    default void clearOpponents() { }

    /**
     * Players registered on a side for this event, online or not (snapshot at game start): the team's registered size for
     * a "TEAM:x" key, 1 for "SOLO:x". Default (older cores): the side's online participants. @since 3.5.0
     */
    default int registeredTeamSize(String sideKey) {
        if (sideKey == null) return 0;
        if (sideKey.startsWith("SOLO:")) return 1;
        List<Player> online = sides().get(sideKey);
        return online == null ? 0 : online.size();
    }

    /** Size of a full team ({@code teams.size} in the core config, 4 for the 8-team event). @since 3.5.0 */
    default int fullTeamSize() { return 4; }

    /**
     * Declare the side that won the whole event (Dodgebolt: "this one's for the win"). The core's championship
     * result then names this side as champion instead of the side with the most coins. @since 3.3.0
     */
    default void setEventWinner(String sideKey) { }

    /** Broadcast a chat message to everyone. */
    void broadcast(String message);

    /** Lobby spawn. */
    Location lobby();

    /** Drive the boss bar timer. */
    void setTimer(int secondsLeft, int totalSeconds);

    /**
     * Label of the boss bar timer instead of the default "TIME LEFT" (e.g. "GRACE PERIOD", "NEXT SHRINK", "LAST STAND").
     * {@code showTime = false} shows only the label (e.g. "OVERTIME!"); an empty label with {@code showTime = false}
     * hides the top bar (core 3.7.0+). A game keeps it until it sets another one; the
     * core resets it to "TIME LEFT" when the next game starts. Older cores lack this method: call it reflectively.
     * @since 3.6.0
     */
    default void setTimerLabel(String label, boolean showTime) { }

    /** MCC top-bar phase labels (HUD audit 2026-11-29; frames BB21519, SoTbar, DBtop, HoFdd). */
    String GAME_STARTING_IN = "GAME STARTING IN", NEXT_ROUND_IN = "NEXT ROUND IN", TIME_LEFT = "TIME LEFT",
            ROUND_STARTS_IN = "ROUND STARTS IN", BACK_TO_HUB_IN = "BACK TO HUB IN";

    /**
     * {@link #setTimer(int, int)} plus the top-bar label for this phase, e.g. {@code setTimer(20, 20, GAME_STARTING_IN)}
     * draws MCC's {@code GAME STARTING IN: 00:20}. @since 3.7.0
     */
    default void setTimer(int secondsLeft, int totalSeconds, String label) {
        setTimer(secondsLeft, totalSeconds);
        setTimerLabel(label, true);
    }

    /** Extra sidebar lines under the game name (max ~6 are shown). */
    void setSidebarLines(List<String> lines);

    /**
     * Per-player lines drawn UNDER the Game Coins block (MCC Build Mart's {@code BUILD SLOTS:} with the team's three
     * plots). While set, the coin block shows only the player's own team and "Your Coins" is dropped so the sidebar
     * stays within 15 lines. Lines keep the game's own colours. Pass null to clear. @since 3.8.0
     */
    default void setSidebarFooter(java.util.function.Function<java.util.UUID, List<String>> perPlayer) { }

    // ---------------------------------------------------------------------------------------------
    // owner 2026-12-04: MCC-style sidebar rows (core 3.10.0+). All default to no-ops, so older games keep compiling and
    // looking the same; a game opts in. Rows are legacy-coloured strings (§ codes) with tokens:
    //   {teamicon:Red}  the team's icon (pack glyph, a coloured square without the pack)
    //   {icon:<uuid>}   the icon of that player's team (the player glyph when solo)
    //   	              value column: everything after it is right-aligned (like the coin rows' numbers)
    //                 the same, with dot leaders in the row's last colour (like the coin rows)
    // Use the helpers below to build them. The sidebar never exceeds 15 lines; the title is
    // "MCC: XX [n/8]: GAME", the timer is the top bar.
    // ---------------------------------------------------------------------------------------------

    /** Sidebar token for a team's icon. @since 3.10.0 */
    static String teamIconToken(String team) { return "{teamicon:" + (team == null ? "" : team) + "}"; }

    /** Sidebar token for the icon of a player's team. @since 3.10.0 */
    static String iconToken(UUID player) { return "{icon:" + player + "}"; }

    /** {@code left} then {@code value} right-aligned in the value column. @since 3.10.0 */
    static String rightAligned(String left, String value) { return left + "	" + value; }

    /** {@code left} then {@code value} right-aligned with dot leaders. @since 3.10.0 */
    static String dotted(String left, String value) { return left + "" + value; }

    /**
     * Per-viewer rows between the game lines and the coin block (or in place of it, see {@link #setSidebarCoinBlock}).
     * The function is called for every viewer on every HUD tick, so a game can put the viewer's own row on top (MCC
     * Ace Race: own row, blank, top 3). Not capped at the usual 3-4 game lines; the whole sidebar stays within 15.
     * Null clears. @since 3.10.0
     */
    default void setSidebarRows(java.util.function.Function<java.util.UUID, List<String>> perViewer) { }

    /** What the sidebar shows for coins. @since 3.10.0 */
    enum CoinBlock {
        /** "Game Coins: (xN)" with the top rows and "Your Coins" (default). */
        GAME_COINS,
        /** Nothing: the game shows its own standings (rows / footer). The 15-line budget is all the game's. */
        HIDDEN,
        /** Event totals of {@link #setSidebarCoinSides} only, no header, no "Your Coins" (MCC Dodgebolt finalists). */
        EVENT_TOTALS
    }

    /** Chooses the coin block of this game's sidebar (see {@link CoinBlock}). Reset to GAME_COINS for each game. @since 3.10.0 */
    default void setSidebarCoinBlock(CoinBlock mode) { }

    /** Side keys ("TEAM:Red") listed in {@link CoinBlock#EVENT_TOTALS}; null = every side. @since 3.10.0 */
    default void setSidebarCoinSides(List<String> sideKeys) { }

    /**
     * {@link #addObjectiveCoins(UUID, double, String, String)} with the colour of the reason in the coin chat line
     * ({@code [+400 coins] Finished in 1st place}); the default reason colour is grey. @since 3.10.0
     */
    default void addObjectiveCoins(UUID player, double coins, String banner, String reason, ChatColor reasonColor) {
        addObjectiveCoins(player, coins, banner, reason);
    }

    // ---------------------------------------------------------------------------------------------
    // owner 2026-12-04: MCC end-of-game chat recap (core 3.9.0+). The core prints MCC's block itself at the end of
    // every game ("Each team scored this game:", "Best players in your team:", "Top 5 players this game:", the
    // current event standings). These hooks let a game add its own blocks (finish times, records). All default to
    // no-ops, so game plugins keep compiling and running against older cores (call them in try/catch for
    // NoSuchMethodError/AbstractMethodError if the plugin must also load on a core older than 3.9.0).
    // ---------------------------------------------------------------------------------------------

    /**
     * A titled block of chat lines (legacy colour codes). {@code now = true} prints it immediately (e.g. at the end of
     * a race round); {@code false} queues it for the end-of-game recap, printed after "Top players". Ignored once the
     * game is finished.
     * @since 3.9.0
     */
    default void recapBlock(String header, List<String> lines, boolean now) { }

    /**
     * MCC-style finish-time list: the core renders {@code 1. [team icon] Name   1:23.456} for the first
     * {@code recap.times-shown} (default 10) entries. {@code fastestFirstMillis} must be ordered fastest first (use a
     * LinkedHashMap). {@code now}: see {@link #recapBlock}. Races call it with {@code true} at the end of every round.
     * @since 3.9.0
     */
    default void recapTimes(String header, Map<UUID, Long> fastestFirstMillis, boolean now) { }

    /**
     * An MCC "New Record!" achievement line in the end-of-game recap, e.g. {@code recapRecord("Purpled killed 10 players!", "was 9")}.
     * @since 3.9.0
     */
    default void recapRecord(String line, String previous) { }

    // ---------------------------------------------------------------------------------------------
    // owner 2026-12-15: MCC top HUD (core 3.11.0+). In PvP games (config hud.pvp-games) the core draws, for players with
    // the pack, the row of all teams' icons at the top left (an eliminated team = grey icon with a red cross), the
    // sword + kill counter at the top right (kills come from addKillCoins), the skull + death counter (config
    // hud.death-games, Meltdown: a death = being frozen) and the player's team logo between hearts and hunger (every
    // game). A team is also crossed out automatically while every one of its participants is dead / a spectator.
    // All default to no-ops; call them inside try/catch for NoSuchMethodError/AbstractMethodError.
    // ---------------------------------------------------------------------------------------------

    /** A new round starts: kills, deaths and crossed-out teams of the top HUD reset. Call it when the round starts. @since 3.11.0 */
    default void hudRoundStart() { }

    /**
     * Crosses out a side ("TEAM:Red") in the top-left team row until the next {@link #hudRoundStart()} (McmFx.teamEliminated
     * already calls this). For games whose knocked-out players are not spectators (Meltdown: frozen in ice). @since 3.11.0
     */
    default void hudTeamEliminated(String sideKey) { }

    /** Undoes {@link #hudTeamEliminated} for one side (a team revived mid-round). @since 3.11.0 */
    default void hudTeamRevived(String sideKey) { }

    /** One more death for this player in the top-right skull counter (only drawn in hud.death-games, e.g. Meltdown: frozen). @since 3.11.0 */
    default void hudDeath(java.util.UUID player) { }

    /**
     * owner 2026-12-16: a player is out without being a spectator (Meltdown: frozen; Parkour Tag: tagged) or back in. The
     * top-left team row shows their skin face as a skull until {@code out = false} or the next {@link #hudRoundStart()}.
     * (Dead players and spectators are skulls by themselves in elimination games.) @since 3.12.0
     */
    default void hudPlayerOut(java.util.UUID player, boolean out) { }

    // ---------------------------------------------------------------------------------------------
    // owner 2026-12-16 ("every single time wall speed increase or wall difficulty increases, make the notifications look
    // like that ... audit every single game"): MCC's event banner (refs images/88, 89): a dark-red rounded icon box with a
    // pixel icon and a dark panel with red pixel text on one or two lines, at the top centre under the timer, ~3 s. Pack
    // players on every version 1.21.1 .. 26.3 get the banner (font mcm:banner, resourcepack/src/event_banner.py);
    // others a red bold subtitle. The text is upper-cased and split onto two lines at the best space ("\n" forces the
    // split). Sounds and chat lines stay the game's own. The full list per game: game-plugins/research/BANNER_AUDIT.md.
    // ---------------------------------------------------------------------------------------------

    /** Banner icons (pack glyphs; an unknown name draws the warning icon). @since 3.12.0 */
    String BANNER_SPEED = "speed", BANNER_DIFFICULTY = "difficulty", BANNER_SHRINK = "shrink", BANNER_LOWER = "lower",
            BANNER_WARNING = "warning", BANNER_SWORDS = "swords", BANNER_FIRE = "fire", BANNER_SNOW = "snow",
            BANNER_DOOR = "door", BANNER_CLOCK = "clock", BANNER_CHEST = "chest", BANNER_STAR = "star",
            BANNER_SKULL = "skull", BANNER_BOLT = "bolt", BANNER_WALL = "wall", BANNER_TNT = "tnt", BANNER_FLAG = "flag",
            BANNER_HEART = "heart", BANNER_EYE = "eye";

    /** Shows the MCC event banner to these players for {@code ticks} (default 60). @since 3.12.0 */
    default void banner(Collection<? extends Player> players, String icon, String text, int ticks) {
        if (players == null || text == null) return;
        net.kyori.adventure.title.Title t = net.kyori.adventure.title.Title.title(net.kyori.adventure.text.Component.empty(),
                net.kyori.adventure.text.Component.text(text.replace('\n', ' ').toUpperCase(java.util.Locale.ROOT),
                        net.kyori.adventure.text.format.NamedTextColor.RED, net.kyori.adventure.text.format.TextDecoration.BOLD));
        for (Player p : players) if (p != null) p.showTitle(t);
    }

    /** {@link #banner(Collection, String, String, int)} for 3 seconds. @since 3.12.0 */
    default void banner(Collection<? extends Player> players, String icon, String text) { banner(players, icon, text, 60); }

    /** {@link #banner(Collection, String, String, int)} to everyone taking part, for 3 seconds. @since 3.12.0 */
    default void banner(String icon, String text) { banner(participants(), icon, text, 60); }

    /** {@link #banner(Collection, String, String, int)} to one player, for 3 seconds. @since 3.12.0 */
    default void banner(Player p, String icon, String text) { if (p != null) banner(List.of(p), icon, text, 60); }

    /**
     * owner 2026-12-15: a per-player status line on the hearts / armour row, starting right of the team logo and running
     * over the hunger bar (MCC Sky Battle's gold and diamond counters; ref skybattle_refs/01_hotbar_gold_diamond_hud).
     * Pack players on 1.21/1.21.1 only. Laid out as one line of text from the screen centre + 10 px: default-font text
     * sits on the row gui height - 48 .. - 41 (glyphs of your own fonts: place them with their ascent as on a text line).
     * The shader draws text white (colours are dropped; icons keep their texture colours) and without a shadow; draw any
     * plate behind it yourself (a glyph). Null clears; the core clears it when the game ends. @since 3.11.0
     */
    default void setHotbarStatus(org.bukkit.entity.Player p, net.kyori.adventure.text.Component c) { }

    /**
     * owner 2026-12-15: as {@link #setHotbarStatus(org.bukkit.entity.Player, net.kyori.adventure.text.Component)}, plus a
     * plain one-line version (default-size text and icons, ordinary colours) for clients the HUD shader does not support
     * (every version but 1.21/1.21.1, 1.21.11 and 26.3): the core shows it right of the timer in the top boss bar.
     * A null plain falls back to the shader version there. @since 3.11.0
     */
    default void setHotbarStatus(org.bukkit.entity.Player p, net.kyori.adventure.text.Component c, net.kyori.adventure.text.Component plain) {
        setHotbarStatus(p, c);
    }

    /**
     * End the game: the core prints standings, returns everyone to the lobby and moves to the next event.
     * Runs synchronously: when it returns, players are already in the lobby, so it is safe to clear the arena
     * right after. The core does NOT call {@link McmGame#stop()} after finish. Calls after the first are ignored.
     */
    void finish(String reason);
}
