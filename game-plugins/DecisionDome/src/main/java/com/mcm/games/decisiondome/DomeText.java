package com.mcm.games.decisiondome;

import com.mcm.api.McmFx;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.function.Function;

/**
 * owner 2026-12-16: MCC-style team names for the dome's big moments ("Aqua Axolotls dunked Orange Ocelots",
 * "Purple Pandas used Ultra Adhesive"). Same icons and names as the core's HUD: the pack glyph from font
 * {@code mcc:icon} (U+E010 + team index) for players with the server pack, a square in the team colour without it,
 * and "Team Animal" names (McmHud.teamDisplay).
 */
final class DomeText {
    static final String[] TEAMS = {"Red", "Orange", "Yellow", "Lime", "Green", "Cyan", "Aqua", "Blue", "Purple", "Pink"};
    static final String[] ANIMALS = {"Rabbits", "Ocelots", "Yaks", "Llamas", "Geckos", "Coyotes", "Axolotls", "Bats", "Pandas", "Parrots"};
    private static final Key ICON_FONT = Key.key("mcc", "icon");
    private static final char TEAM_BASE = '';
    private static final char PLAYER = '';

    private DomeText() {}

    static int teamIndex(String key) {
        if (key == null) return -1;
        String k = key.trim();
        if (k.startsWith("TEAM:")) k = k.substring(5);
        if (k.equalsIgnoreCase("light_blue") || k.equalsIgnoreCase("light blue")) k = "Aqua";
        for (int i = 0; i < TEAMS.length; i++) if (TEAMS[i].equalsIgnoreCase(k)) return i;
        return -1;
    }

    /** "Aqua Axolotls"; any other group keeps its key ("Solos", "Mixed"). */
    static String teamDisplay(String key) {
        int i = teamIndex(key);
        if (i < 0) return key == null || key.isBlank() ? "Solos" : key;
        return TEAMS[i] + " " + ANIMALS[i];
    }

    static TextColor teamColor(String key) {
        NamedTextColor c = ChickenService.teamGlowColor(key);
        return c == null ? NamedTextColor.WHITE : c;
    }

    static Component icon(Player viewer, String key) {
        int i = teamIndex(key);
        if (viewer != null && McmFx.hasPack(viewer)) {
            char glyph = i < 0 ? PLAYER : (char) (TEAM_BASE + i);
            return Component.text(String.valueOf(glyph), NamedTextColor.WHITE).font(ICON_FONT);
        }
        return Component.text("■", teamColor(key));
    }

    /** Icon, space, coloured team name. */
    static Component team(Player viewer, String key) {
        return Component.empty().append(icon(viewer, key)).append(Component.space())
                .append(Component.text(teamDisplay(key), teamColor(key)));
    }

    /** Icon, space, player name in his team's colour. */
    static Component player(Player viewer, String key, String name) {
        return Component.empty().append(icon(viewer, key)).append(Component.space())
                .append(Component.text(name == null ? "?" : name, teamColor(key)));
    }

    /** "[▶] Decision Dome: " in front of a dome event line. */
    static Component prefix() {
        return Component.text("[▶] ", NamedTextColor.YELLOW).append(Component.text("Decision Dome: ", NamedTextColor.GOLD));
    }

    /** Send a per-viewer line (icons depend on the viewer's pack) to every player and the console. */
    static void broadcast(Function<Player, Component> line) {
        for (Player p : Bukkit.getOnlinePlayers()) p.sendMessage(prefix().append(line.apply(p)));
        Bukkit.getConsoleSender().sendMessage(prefix().append(line.apply(null)));
    }

    /** Big centre title for every player (HUD font for pack players; the icons keep their own font). */
    static void title(Function<Player, Component> line, int stayTicks) {
        Title.Times times = Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(stayTicks * 50L), Duration.ofMillis(400));
        for (Player p : Bukkit.getOnlinePlayers()) McmFx.title(p, Title.title(line.apply(p), Component.empty(), times));
    }
}
