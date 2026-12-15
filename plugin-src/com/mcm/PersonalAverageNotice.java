package com.mcm;

import com.google.gson.Gson;
import com.mcm.api.McmFx;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * owner 2026-12-15: MCC's end-of-game "Moving Up!" chat message (reference: MCC footage, Railroad Rush):
 * <pre>
 * [game tile] Moving Up!                                                  (green)
 *             You scored 373⛃ in this game of Railroad Rush,              (grey)
 *             that's more than your average! (354⛃)
 * </pre>
 * and a gold "Personal Best!" variant ("that's your best ever! (previous best N⛃)"). Only the positive message, as
 * MCC. History = every results/mcc&lt;N&gt;.json (and mm&lt;N&gt;.json), in memory, loaded off the main thread on enable and
 * again after a championship's results file is written. Logic and the "base coins" definition: {@link PersonalAverage}.
 *
 * <p>Config (defaults in code): {@code recap.personal-average.enabled} (true), {@code recap.personal-average.min-history}
 * (1 previous score of that game).
 */
final class PersonalAverageNotice {
    /** Game tiles of the server pack (minecraft:default, 16x16, ascent 12), see resourcepack/McmGlyphs.java. */
    private static final Map<String, Character> TILES = Map.ofEntries(
            Map.entry("mccskybattle", ''), Map.entry("battlebox", ''), Map.entry("dodgebolt", ''),
            Map.entry("parkourwarrior", ''), Map.entry("rocketspleef", ''), Map.entry("hitw", ''),
            Map.entry("bingo", ''), Map.entry("lockout", ''), Map.entry("gridrunners", ''),
            Map.entry("railroadrush", ''), Map.entry("sandsoftime", ''), Map.entry("acerace", ''),
            Map.entry("tgttos", ''), Map.entry("buildmart", ''), Map.entry("meltdown", ''),
            Map.entry("parkourtag", ''), Map.entry("footrace", ''));
    /** Games without a tile of their own (Race, Hunger Games, Sky Blockle) get the generic event tile. */
    private static final char TILE_GENERIC = '';
    /** Tile advance (16 px + 1) plus one space (4 px): where the text starts on the first line. */
    private static final int INDENT = 21;
    /** Default-font space glyphs of the pack: +1, +4, +16 px. */
    private static final String INDENT_SPACES = "";
    private static final int CHAT_WIDTH = 320, COIN_W = 9;
    private static final TextColor GREEN = NamedTextColor.GREEN, GOLD = NamedTextColor.GOLD, GREY = NamedTextColor.GRAY;

    private final MinecraftMondayPlugin plugin;
    private final TeamScoring scoring;
    private final File dir;
    private volatile PersonalAverage.History history = new PersonalAverage.History();
    private final Object loadLock = new Object();

    PersonalAverageNotice(MinecraftMondayPlugin plugin, TeamScoring scoring) {
        this.plugin = plugin;
        this.scoring = scoring;
        this.dir = new File(plugin.getDataFolder(), "results");
    }

    boolean enabled() { return plugin.getConfig().getBoolean("recap.personal-average.enabled", true); }

    private int minHistory() { return Math.max(1, plugin.getConfig().getInt("recap.personal-average.min-history", 1)); }

    // ------------------------------------------------------------------ history

    /** finale-game as last read on the main thread (the reload after a championship runs on the results I/O thread). */
    private volatile String finale = "dodgebolt";

    /** Loads the history on a Bukkit async thread. Main thread. */
    void loadAsync() {
        finale = plugin.getConfig().getString("finale-game", "dodgebolt");
        final String f = finale;
        try { Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> load(f)); }
        catch (Throwable t) { load(f); }
    }

    /** Reloads on the calling thread (ChampionshipResults' I/O thread, after mcc&lt;N&gt;.json was written). */
    void reload() { load(finale); }

    /** Reads every results file and swaps the history in. Any thread; never throws. */
    void load(String finaleId) {
        synchronized (loadLock) {
            try {
                PersonalAverage.History h = new PersonalAverage.History();
                File[] fs = dir.listFiles((d, n) -> n.matches("(mcc|mm)\\d+\\.json"));   // not *_incomplete / in_progress
                if (fs == null) fs = new File[0];
                Arrays.sort(fs, Comparator.comparing((File f) -> f.getName().replaceAll("\\d", ""))
                        .thenComparingInt(f -> Integer.parseInt(f.getName().replaceAll("\\D", ""))));
                Gson gson = new Gson();
                int skipped = 0;
                for (File f : fs) {
                    try (Reader r = Files.newBufferedReader(f.toPath(), StandardCharsets.UTF_8)) {
                        Object root = gson.fromJson(r, Object.class);
                        if (!(root instanceof Map<?, ?> m) || Boolean.TRUE.equals(m.get("placeholder")) || Boolean.TRUE.equals(m.get("demo"))
                                || !h.addEvent(m, finaleId)) skipped++;
                    } catch (Throwable t) {
                        skipped++;
                        plugin.getLogger().warning("Personal averages: skipped " + f.getName() + " (" + t.getClass().getSimpleName() + ": " + t.getMessage() + ")");
                    }
                }
                history = h;
                plugin.getLogger().info("Personal averages: " + h.events() + " events, " + h.games() + " games, " + h.players()
                        + " players loaded" + (skipped > 0 ? " (" + skipped + " file(s) skipped)" : "") + ".");
            } catch (Throwable t) {
                plugin.getLogger().warning("Personal averages: load failed: " + t);
            }
        }
    }

    // ------------------------------------------------------------------ end of a game

    /**
     * Sends each participant their message, if any. Call right after the end-of-game recap, on the main thread.
     * @param rawAtStart raw coins at the start of the game (the recap's snapshot)
     */
    void send(String gameId, String gameName, double multiplier, Map<UUID, Integer> rawAtStart, Predicate<Player> participant) {
        finale = plugin.getConfig().getString("finale-game", "dodgebolt");
        if (!enabled() || !PersonalAverage.scorable(gameId, finale)) return;
        PersonalAverage.History h = history;
        int min = minHistory();
        String name = gameName == null || gameName.isBlank() ? gameId : gameName;
        for (Player p : Bukkit.getOnlinePlayers()) {
            try {
                if (!participant.test(p)) continue;
                UUID u = p.getUniqueId();
                int raw = scoring.getRawPoints(u) - rawAtStart.getOrDefault(u, 0);
                PersonalAverage.Verdict v = PersonalAverage.judge(h.of(u, gameId), raw, multiplier, min);
                if (v.kind() == PersonalAverage.Kind.NONE) continue;
                boolean pack = McmFx.hasPack(p);
                for (Component c : render(v, gameId, name, pack)) p.sendMessage(c);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("Personal averages: message for " + p.getName() + " failed: " + ex);
            }
        }
    }

    /** The message lines (an empty spacer line first: the 16 px tile reaches 4 px above its line). */
    static List<Component> render(PersonalAverage.Verdict v, String gameId, String gameName, boolean pack) {
        int maxPx = CHAT_WIDTH - (pack ? INDENT : 0) - 2;
        List<String> body = PersonalAverage.bodyLines(v, gameName, maxPx, PersonalAverageNotice::width);
        TextColor titleColor = v.kind() == PersonalAverage.Kind.PERSONAL_BEST ? GOLD : GREEN;
        java.util.ArrayList<Component> out = new java.util.ArrayList<>();
        out.add(Component.empty());
        Component title = Component.text(PersonalAverage.title(v.kind()), titleColor);
        if (pack) {
            char tile = TILES.getOrDefault(PersonalAverage.canonical(gameId), TILE_GENERIC);
            title = Component.empty().append(Component.text(String.valueOf(tile), NamedTextColor.WHITE)).append(Component.text(" ")).append(title);
        }
        out.add(title);
        for (String l : body) {
            Component line = Component.empty();
            if (pack) line = line.append(Component.text(INDENT_SPACES));
            out.add(line.append(withCoins(l, pack)));
        }
        return out;
    }

    /** Grey text with every {@link PersonalAverage#COIN} marker replaced by the coin glyph (pack) or a gold ⛃. */
    private static Component withCoins(String text, boolean pack) {
        Component c = Component.empty();
        String[] parts = text.split(String.valueOf(PersonalAverage.COIN), -1);
        for (int i = 0; i < parts.length; i++) {
            if (!parts[i].isEmpty()) c = c.append(Component.text(parts[i], GREY));
            if (i < parts.length - 1) c = c.append(McmHud.icon(McmHud.COIN, pack, "⛃", GOLD));
        }
        return c;
    }

    private static int width(String s) {
        int coins = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == PersonalAverage.COIN) coins++;
        return McmHud.width(s.replace(String.valueOf(PersonalAverage.COIN), "")) + coins * COIN_W;
    }
}
