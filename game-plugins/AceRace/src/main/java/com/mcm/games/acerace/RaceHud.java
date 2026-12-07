package com.mcm.games.acerace;

import com.mcm.api.McmFx;
import com.mcm.api.McmGameContext;
import com.mcm.games.acerace.map.RaceMapData;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.List;

/** Sidebar, timer, action bar and checkpoint/finish feedback. */
public final class RaceHud {

    public void board(McmGameContext ctx, RaceMapData data, int lap, int laps,
                      int cp, int cps, int alive, int total, int timeLeft, int totalTime) {
        if (ctx == null) return;
        ctx.setTimer(Math.max(0, timeLeft), Math.max(1, totalTime));
        ctx.setSidebarLines(List.of(
                ChatColor.GRAY + "Map " + ChatColor.WHITE + data.mapId,
                ChatColor.GRAY + "Lap " + ChatColor.YELLOW + lap + "/" + laps,
                ChatColor.GRAY + "Checkpoint " + ChatColor.YELLOW + cp + "/" + cps,
                ChatColor.GRAY + "Players Remaining " + ChatColor.YELLOW + alive + "/" + total
        ));   // HUD audit: no "ACE RACE" (the sidebar title names the game) and no "Time" (the top bar is the timer)
    }

    /**
     * Race line on the action bar. {@code pos} is the position HUD text from {@link #position} (owner 2026-12-07, hud.position:
     * place and split gap to the leader, shown first as in the Race game); null = the plain place at the end as before.
     */
    public void action(Player p, int lap, int laps, int cp, int cps, int place, String pos) {
        if (p == null || !p.isOnline()) return;
        String line = ChatColor.YELLOW + "Lap " + lap + "/" + laps
                + ChatColor.GRAY + "  |  " + ChatColor.WHITE + "CP " + cp + "/" + cps;
        if (pos != null) { McmFx.actionBar(p, pos + ChatColor.GRAY + "  |  " + line); return; }
        McmFx.actionBar(p, line
                + ChatColor.GRAY + "  |  " + ChatColor.WHITE + place + getPlaceSuffix(place));   // was place + "th" (1th/2th/3th)
    }

    /** "3rd • +4.2s" / "1st" (gold, white, red for the podium); null gap = place only. Same text as the Race game. */
    public static String position(int place, Long gapMs) {
        String col = place == 1 ? "§6" : place == 2 ? "§f" : place == 3 ? "§c" : "§e";
        return col + "§l" + place + getPlaceSuffix(place) + (gapMs == null ? "" : " §7• §f+" + gap(gapMs));
    }

    /** 4.2s, 1:04.2 over a minute. */
    public static String gap(long ms) {
        long tenths = Math.max(0, ms) / 100;
        if (tenths < 600) return (tenths / 10) + "." + (tenths % 10) + "s";
        long sec = tenths / 10;
        return (sec / 60) + ":" + String.format(java.util.Locale.ROOT, "%02d", sec % 60) + "." + (tenths % 10);
    }

    public void checkpoint(Player p, int cp, int total, double splitSeconds, boolean show) {
        if (p == null || !p.isOnline() || !show) return;
        p.sendMessage(ChatColor.GOLD + "Checkpoint " + ChatColor.WHITE + cp + "/" + total
                + ChatColor.GRAY + "  -  " + ChatColor.YELLOW + String.format(java.util.Locale.ROOT, "%.2fs", splitSeconds));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1.4f);
    }

    public void finish(Player p, int place, long millis) {
        if (p == null || !p.isOnline()) return;
        p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "You finished "
                + ChatColor.WHITE + place + getPlaceSuffix(place) + ChatColor.GOLD + " place!"
                + ChatColor.GRAY + "  (" + formatMillis(millis) + ")");
        McmFx.title(p, ChatColor.GOLD + "" + ChatColor.BOLD + "FINISHED",
                ChatColor.YELLOW + "" + place + getPlaceSuffix(place) + " place", 5, 50, 10);
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
    }

    public static String format(int seconds) {
        int s = Math.max(0, seconds);
        return String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    public static String formatMillis(long millis) {
        long total = Math.max(0, millis);
        long minutes = total / 60_000L;
        long seconds = (total / 1000L) % 60L;
        long hundredths = (total / 10L) % 100L;
        return String.format(java.util.Locale.ROOT, "%d:%02d.%02d", minutes, seconds, hundredths);
    }

    private static String getPlaceSuffix(int place) {
        if (place % 100 >= 11 && place % 100 <= 13) return "th";
        return switch (place % 10) {
            case 1 -> "st";
            case 2 -> "nd";
            case 3 -> "rd";
            default -> "th";
        };
    }
}
