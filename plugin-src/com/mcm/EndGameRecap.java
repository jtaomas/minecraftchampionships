package com.mcm;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * owner 2026-12-04: MCC's end-of-game chat recap. Format read from MCC: TCC footage (game-plugins/research/mcc_archive/endgame_chat/NOTES.md):
 * <pre>
 * Each team scored this game:           (all teams, best first, team icon + name in team colour, coins + coin glyph)
 * Best players in your team:            (the viewer's own team, "total⛁ (base⛁ × multiplier)")
 * Top 5 players this game:              (same row format with each player's own team icon)
 * [game blocks: finish times, ...]      [New Record! lines]
 * The current event standings:          (championship only, top 10 teams, running totals)
 * </pre>
 * Team rows, players and standings come from the core's own coin bookkeeping; games add blocks through the
 * McmGameContext recap methods.
 */
final class EndGameRecap {
    /** A titled block of lines a game queued for the end of the game. */
    private record Block(String header, List<Component> lines) {}

    private static final int COL_TEAM = 150, COL_PLAYER = 160, COL_TIME = 170, ICON_W = 9;
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private final McmHud hud;
    private final TeamScoring scoring;
    private final List<Block> queued = new ArrayList<>();
    private final List<String[]> records = new ArrayList<>();

    private final java.util.function.Supplier<org.bukkit.configuration.file.FileConfiguration> config;

    EndGameRecap(McmHud hud, TeamScoring scoring, java.util.function.Supplier<org.bukkit.configuration.file.FileConfiguration> config) {
        this.hud = hud; this.scoring = scoring; this.config = config;
    }

    /** New game: forget everything a previous game queued. */
    void reset() { queued.clear(); records.clear(); }

    // ------------------------------------------------------------------ what games contribute

    void addBlock(String header, List<String> lines, boolean now) {
        List<Component> comps = new ArrayList<>();
        if (lines != null) for (String l : lines) comps.add(l == null ? Component.empty() : LEGACY.deserialize(l));
        deliver(new Block(header, comps), now);
    }

    void addTimes(String header, Map<UUID, Long> fastestFirst, boolean now) {
        List<Component> rows = new ArrayList<>();
        if (fastestFirst != null) {
            int shown = Math.max(1, Math.min(10, cfgInt("recap.times-shown", 10)));
            int i = 0;
            for (Map.Entry<UUID, Long> e : fastestFirst.entrySet()) {
                if (i >= shown) break;
                String team = scoring.getTeam(e.getKey());
                rows.add(row(++i, team, scoring.playerName(e.getKey()), color(team), formatTime(e.getValue()), COL_TIME, null));
            }
        }
        if (rows.isEmpty()) return;
        deliver(new Block(header, rows), now);
    }

    void addRecord(String line, String previous) {
        if (line != null && !line.isBlank()) records.add(new String[]{line, previous});
    }

    private void deliver(Block b, boolean now) {
        if (now) {
            List<Component> out = new ArrayList<>();
            out.add(Component.empty());
            out.add(header(b.header()));
            out.addAll(b.lines());
            sendAll(out);
        } else queued.add(b);
    }

    // ------------------------------------------------------------------ the recap

    /**
     * Prints the recap to everyone. Returns false (and prints nothing) when nobody earned a coin, so the caller can fall
     * back to its plain "OVER" line.
     * @param standings add "The current event standings:" (championship games)
     */
    boolean print(Map<UUID, Integer> startPoints, Map<UUID, Integer> startRaw, Map<String, Integer> sideDeltas, double multiplier,
                  boolean standings, Map<String, Integer> overallSides) {
        Map<UUID, Integer> delta = new HashMap<>();
        Map<String, Integer> teamDelta = new LinkedHashMap<>();
        boolean anyCredit = false;
        for (String t : scoring.registeredTeams().values()) if (t != null && !t.isBlank()) teamDelta.putIfAbsent(t, 0);
        // team rows: coins credited to the team this game (with boosts / nerf). owner 2026-12-15: from the team bank, so a
        // player moved mid-game leaves the coins he earned with the team that was credited them
        for (Map.Entry<String, Integer> e : sideDeltas.entrySet()) {
            if (e.getValue() > 0) anyCredit = true;
            if (e.getKey().startsWith("TEAM:")) teamDelta.merge(e.getKey().substring(5), e.getValue(), Integer::sum);
        }
        // owner 2026-12-09: player rows ("Best players in your team", "Top players this game") use RAW coins - no boost, no nerf
        for (Map.Entry<UUID, Integer> e : scoring.getRawStandings()) {
            int d = e.getValue() - startRaw.getOrDefault(e.getKey(), 0);
            if (d != 0) delta.put(e.getKey(), d);
        }
        boolean any = anyCredit;
        for (int d : delta.values()) if (d > 0) { any = true; break; }
        if (!any && queued.isEmpty() && records.isEmpty()) { reset(); return false; }
        final double mult = multiplier <= 0 ? 1.0 : multiplier;
        final String multText = String.format(Locale.ROOT, "%.1f", mult);

        List<Component> before = new ArrayList<>();
        before.add(Component.empty());
        // 1. every team, best first (MCC shows up to 10)
        if (!teamDelta.isEmpty()) {
            List<Map.Entry<String, Integer>> rows = new ArrayList<>(teamDelta.entrySet());
            rows.sort(Map.Entry.<String, Integer>comparingByValue().reversed());
            before.add(header("Each team scored this game:"));
            for (int i = 0; i < Math.min(10, rows.size()); i++) {
                String t = rows.get(i).getKey();
                before.add(row(i + 1, t, McmHud.teamDisplay(t), color(t), String.valueOf(rows.get(i).getValue()), COL_TEAM, null));
            }
            before.add(Component.empty());
        }

        // 2. per viewer: their own team ("Best players in your team:"), built lazily per team
        Map<String, List<Component>> mine = new HashMap<>();
        for (String t : teamDelta.keySet()) {
            List<UUID> members = new ArrayList<>();
            for (Map.Entry<UUID, String> r : scoring.registeredTeams().entrySet()) {
                if (t.equals(r.getValue()) && !scoring.isMarkedSpectator(r.getKey())) members.add(r.getKey());
            }
            members.sort(Comparator.comparingInt((UUID u) -> delta.getOrDefault(u, 0)).reversed());
            if (members.isEmpty()) continue;
            List<Component> lines = new ArrayList<>();
            lines.add(header("Best players in your team:"));
            int i = 0;
            for (UUID u : members) lines.add(playerRow(++i, u, delta.getOrDefault(u, 0), mult, multText));
            lines.add(Component.empty());
            mine.put(t, lines);
        }

        // 3. the game's top players (all teams)
        List<Component> after = new ArrayList<>();
        List<Map.Entry<UUID, Integer>> top = new ArrayList<>(delta.entrySet());
        top.removeIf(e -> e.getValue() <= 0);
        top.sort(Map.Entry.<UUID, Integer>comparingByValue().reversed());
        int topN = Math.max(1, Math.min(10, cfgInt("recap.top-players", 5)));
        if (!top.isEmpty()) {
            after.add(header("Top " + Math.min(topN, top.size()) + " players this game:"));
            for (int i = 0; i < Math.min(topN, top.size()); i++) after.add(playerRow(i + 1, top.get(i).getKey(), top.get(i).getValue(), mult, multText));
            after.add(Component.empty());
        }
        // 4. blocks the game added (finish times, ...) and records
        for (Block b : queued) {
            after.add(header(b.header()));
            after.addAll(b.lines());
            after.add(Component.empty());
        }
        for (String[] r : records) {
            after.add(Component.text("New Record!", NamedTextColor.AQUA));
            Component l = Component.text("  ↳ ", NamedTextColor.GRAY).append(LEGACY.deserialize(r[0]));
            if (r[1] != null && !r[1].isBlank()) l = l.append(Component.text(" (was " + r[1] + ")", NamedTextColor.GRAY));
            after.add(l);
            after.add(Component.empty());
        }
        // 5. the running event standings (a championship only)
        if (standings && overallSides != null && !overallSides.isEmpty()) {
            after.add(header("The current event standings:"));
            int i = 0;
            for (Map.Entry<String, Integer> e : overallSides.entrySet()) {
                if (++i > 10) break;
                String key = e.getKey();
                String team = key.startsWith("TEAM:") ? key.substring(5) : null;
                String name = team != null ? McmHud.teamDisplay(team) : sideName(key);
                after.add(row(i, team, name, color(team), String.valueOf(e.getValue()), COL_TEAM, null));
            }
        }
        reset();

        for (Player p : Bukkit.getOnlinePlayers()) {
            for (Component c : before) p.sendMessage(c);
            List<Component> own = mine.get(scoring.getTeam(p.getUniqueId()));
            if (own != null) for (Component c : own) p.sendMessage(c);
            for (Component c : after) p.sendMessage(c);
        }
        for (Component c : before) Bukkit.getConsoleSender().sendMessage(c);
        for (Component c : after) Bukkit.getConsoleSender().sendMessage(c);
        return true;
    }

    // ------------------------------------------------------------------ building blocks

    private void sendAll(List<Component> lines) {
        for (Player p : Bukkit.getOnlinePlayers()) for (Component c : lines) p.sendMessage(c);
        for (Component c : lines) Bukkit.getConsoleSender().sendMessage(c);
    }

    private static Component header(String text) {
        return Component.text(text, NamedTextColor.WHITE, TextDecoration.BOLD);
    }

    private String sideName(String key) {
        if (key.startsWith("SOLO:")) {
            try { return scoring.playerName(UUID.fromString(key.substring(5))); } catch (IllegalArgumentException ignored) { }
        }
        return key;
    }

    private TextColor color(String team) { return McmHud.color(scoring.teamColor(team)); }

    private Component playerRow(int rank, UUID id, int total, double mult, String multText) {
        String team = scoring.getTeam(id);
        long base = Math.round(total / mult);
        Component extra = Component.text("(" + base, NamedTextColor.WHITE).append(McmHud.icon(McmHud.COIN, true, "⛃", NamedTextColor.GOLD))
                .append(Component.text(" × " + multText + ")", NamedTextColor.WHITE));
        return row(rank, team, scoring.playerName(id), color(team), String.valueOf(total), COL_PLAYER, extra);
    }

    /** {@code N. [icon] Name<pad>value[coin]} with the value right-aligned at pixel column {@code col}; times pass a pre-formatted value. */
    private Component row(int rank, String team, String name, TextColor nameColor, String value, int col, Component extra) {
        boolean time = col == COL_TIME;
        String rk = rank + ". ";
        int leftW = McmHud.width(rk) + ICON_W + 4 + McmHud.width(name);
        int pad = Math.max(2, (col - leftW - McmHud.width(value)) / 4);
        Component c = Component.text(rk, NamedTextColor.WHITE)
                .append(hud.teamIcon(team, true)).append(Component.space())
                .append(Component.text(name, nameColor))
                .append(Component.text(" ".repeat(pad) + value, NamedTextColor.WHITE));
        if (!time) c = c.append(McmHud.icon(McmHud.COIN, true, "⛃", NamedTextColor.GOLD));
        if (extra != null) c = c.append(Component.space()).append(extra);
        return c;
    }

    /** {@code m:ss.SSS}, or {@code s.SSS} under a minute. */
    static String formatTime(long ms) {
        if (ms < 0) ms = 0;
        long m = ms / 60000, s = (ms / 1000) % 60, milli = ms % 1000;
        return m > 0 ? String.format(Locale.ROOT, "%d:%02d.%03d", m, s, milli) : String.format(Locale.ROOT, "%d.%03d", s, milli);
    }

    private int cfgInt(String path, int def) { return config.get().getInt(path, def); }
}
