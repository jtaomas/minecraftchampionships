package com.mcm.games.gridrunners;

import com.mcm.api.McmFx;

import java.util.ArrayList;
import java.util.List;

/**
 * Grid Runners sidebar, shared by {@code gridrunners15} and the replica. Built for the core's per-player sidebar footer
 * ({@code ctx.setSidebarFooter}, drawn under the Game Coins block, up to 9 lines there). Layout, close to MCC's
 * (refs/hud_scoreboard_mcc29_crop.jpg, hud_panel_mcc32_720.jpg) but in sentence case:
 * <pre>
 * Room 3/8: Bake some Cakes
 * Room Time: 00:41
 *
 * Rooms Completed:
 * 1. Red Rabbits ........ 5/8
 * 2. Blue Bats .......... 4/8
 * 3. Lime Llamas ......... ✔
 * </pre>
 * Colours: aqua labels, white values, yellow heading, team names in their own colour, grey dot leaders, green tick for a
 * finished team, red DNF. Rows are padded with dots to one width ({@link McmFx#hudWidth}: the HUD font now draws the
 * vanilla font, so vanilla advances apply to every player) so the counts line up on the right.
 */
public final class GrHud {
    private GrHud() {}

    /** One team row of the "Rooms Completed" list. */
    public record Row(String label, int cleared, int total, boolean finished, int place, boolean dnf, boolean own) {}

    public static String mmss(int ticks) {
        int s = Math.max(0, ticks) / 20;
        return String.format("%02d:%02d", s / 60, s % 60);
    }

    /** "Room 3/8: Bake some Cakes" (aqua label, white name). */
    public static String roomLine(int number, int total, String name) {
        return "§bRoom " + number + "/" + total + ": §f" + name;
    }

    /** "Room Time: 00:41" or "--:--" when nobody of the team has entered yet. */
    public static String timeLine(String label, int ticksOrMinus) {
        return "§b" + label + ": §f" + (ticksOrMinus < 0 ? "--:--" : mmss(ticksOrMinus));
    }

    /**
     * The "Rooms Completed:" heading plus up to {@code maxRows} ranked rows (rows must already be sorted, best first). If
     * the viewer's team is not among the first rows, the last shown row is replaced by it (with its real rank).
     */
    public static List<String> teamList(List<Row> sorted, int maxRows) {
        List<String> out = new ArrayList<>();
        out.add("§eRooms Completed:");
        if (sorted.isEmpty()) return out;
        List<Integer> show = new ArrayList<>();
        for (int i = 0; i < Math.min(maxRows, sorted.size()); i++) show.add(i);
        int own = -1;
        for (int i = 0; i < sorted.size(); i++) if (sorted.get(i).own()) own = i;
        if (own >= maxRows && maxRows > 0) show.set(show.size() - 1, own);
        // left part "1. Name" and right part "5/8"; pad with dots so every right part ends at the same x
        List<String> left = new ArrayList<>(), right = new ArrayList<>();
        int widest = 0;
        for (int i : show) {
            Row r = sorted.get(i);
            String name = r.label();
            String l = (r.own() ? "§f§l" : "§f") + (i + 1) + ". §r" + name;
            String rt = r.finished() ? "§a✔ " + Msg.ordinal(r.place()) : r.dnf() ? "§cDNF" : "§f" + r.cleared() + "§7/" + r.total();
            left.add(l);
            right.add(rt);
            widest = Math.max(widest, width(l) + width(rt));
        }
        int target = Math.max(widest + 12, 110);
        for (int i = 0; i < left.size(); i++) {
            int dots = Math.max(2, (target - width(left.get(i)) - width(right.get(i)) - 4) / 2);
            out.add(left.get(i) + " §8" + ".".repeat(dots) + " " + right.get(i));
        }
        return out;
    }

    /** Pixel width of a legacy-coloured string (bold adds 1 px per character). */
    static int width(String legacy) {
        StringBuilder sb = new StringBuilder();
        int bold = 0;
        boolean isBold = false;
        for (int i = 0; i < legacy.length(); i++) {
            char c = legacy.charAt(i);
            if (c == '§' && i + 1 < legacy.length()) {
                char k = Character.toLowerCase(legacy.charAt(++i));
                if (k == 'l') isBold = true;
                else if (k == 'r' || (k >= '0' && k <= '9') || (k >= 'a' && k <= 'f')) isBold = false;
                continue;
            }
            sb.append(c);
            if (isBold) bold++;
        }
        return McmFx.hudWidth(sb.toString()) + bold;
    }
}
