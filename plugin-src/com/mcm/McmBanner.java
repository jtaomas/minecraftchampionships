package com.mcm;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * owner 2026-12-16 ("every single time wall speed increase or wall difficulty increases, make the notifications look like
 * that"): MCC's event banner (refs images/88 "WALL SPEED INCREASED!", images/89 "PLATFORM SHRINKING!"): a dark-red rounded
 * icon box with a pixel icon and, beside it, a dark translucent panel with red pixel text on one or two lines, at the top
 * centre under the timer for about 3 seconds. Shown through {@code McmGameContext.banner}.
 *
 * <p>Drawn with the pack font {@code mcm:banner} (resourcepack/src/event_banner.py) inside the core's per-player top boss
 * bar (row 0), with a net advance of 0 so the timer stays where it is ({@link McmHud#bossBar}). Plain bitmap glyphs with
 * negative ascents, no core shader: every client 1.21.1 .. 26.3 with the pack draws it the same. Players without the pack
 * (or with an older pack, {@link #packReady} false) get a red bold subtitle instead.
 */
final class McmBanner {
    static final Key FONT = Key.key("mcm", "banner");
    /** Icon order of the pack (event_banner.py ICONS, glyph E000 + index). The script checks this list. */
    static final String[] ICONS = {"speed", "difficulty", "shrink", "lower", "warning", "swords", "fire", "snow", "door", "clock", "chest", "star", "skull", "bolt", "wall", "tnt", "flag", "heart", "eye"};
    /** Advance in GUI px of ASCII 32..95 in the banner letters (event_banner.py widths(); the script checks it). */
    static final String WIDTHS = "3246555233542425545555555525555555555555545556555555656666555555";
    private static final int BOX = 32, PANEL_X = 34, PAD = 5, WORD_SPACE = 3;
    static final long SHOW_MS = 3000;

    /** owner 2026-12-16: set by PackServer: the served pack has the mcm:banner font. */
    static volatile boolean packReady = false;

    /** A banner ready to draw: the glyph run (starts and ends at pen 0) and its width. */
    record Built(String run, int width) { }

    private final Map<UUID, Built> active = new HashMap<>();
    private final Map<UUID, Long> until = new HashMap<>();

    /** Shows the banner to this player for {@code ms} (replacing any banner still on screen). */
    void show(Player p, String icon, String text, long ms) {
        active.put(p.getUniqueId(), build(icon, text));
        until.put(p.getUniqueId(), System.currentTimeMillis() + Math.max(500, ms));
    }

    /** The player's banner while it is on screen, else null. */
    Built current(Player p) {
        Long u = until.get(p.getUniqueId());
        if (u == null) return null;
        if (System.currentTimeMillis() > u) { until.remove(p.getUniqueId()); active.remove(p.getUniqueId()); return null; }
        return active.get(p.getUniqueId());
    }

    /** True while a banner was shown and has just run out (the bar must be redrawn without it). */
    boolean expired(Player p) {
        Long u = until.get(p.getUniqueId());
        return u != null && System.currentTimeMillis() > u;
    }

    void clear() { active.clear(); until.clear(); }

    void forget(Player p) { active.remove(p.getUniqueId()); until.remove(p.getUniqueId()); }

    static int iconIndex(String icon) {
        if (icon != null) for (int i = 0; i < ICONS.length; i++) if (ICONS[i].equalsIgnoreCase(icon)) return i;
        return 4;   // warning
    }

    static int advance(char c) {
        if (c >= 'a' && c <= 'z') c = Character.toUpperCase(c);
        if (c == ' ') return WORD_SPACE;
        if (c < 32 || c > 95) c = '?';
        return WIDTHS.charAt(c - 32) - '0';
    }

    static int width(String line) {
        int w = 0;
        for (int i = 0; i < line.length(); i++) w += advance(line.charAt(i));
        return Math.max(0, w - 1);
    }

    /**
     * The text on one or two lines: an explicit "\n" splits it; otherwise a text of two words or more is split at the
     * space that makes the longer line shortest (MCC: "WALL SPEED / INCREASED!"), one word stays on one line.
     */
    static List<String> lines(String text) {
        String t = text == null ? "" : text.toUpperCase(Locale.ROOT).trim();
        List<String> out = new ArrayList<>();
        int nl = t.indexOf('\n');
        if (nl >= 0) { out.add(t.substring(0, nl).trim()); out.add(t.substring(nl + 1).replace('\n', ' ').trim()); return out; }
        int best = -1, bestW = Integer.MAX_VALUE;
        for (int i = 0; i < t.length(); i++) {
            if (t.charAt(i) != ' ') continue;
            int w = Math.max(width(t.substring(0, i)), width(t.substring(i + 1)));
            if (w < bestW) { bestW = w; best = i; }
        }
        if (best < 0) { out.add(t); return out; }
        out.add(t.substring(0, best));
        out.add(t.substring(best + 1));
        return out;
    }

    static Built build(String icon, String text) {
        List<String> ls = lines(text);
        int textW = 0;
        for (String l : ls) textW = Math.max(textW, width(l));
        int panelW = Math.min(511, textW + 2 * PAD);
        Pen pen = new Pen();
        // panel first (behind), then the text, then the icon box
        pen.move(PANEL_X);
        for (int k = 8; k >= 0; k--) {
            if ((panelW & (1 << k)) == 0) continue;
            pen.glyph((char) (0xE040 + k), (1 << k) + 1);
            pen.move(pen.x - 1);
        }
        int[] bases = ls.size() == 1 ? new int[]{0xE300} : new int[]{0xE100, 0xE200};
        for (int i = 0; i < ls.size() && i < 2; i++) {
            String l = ls.get(i);
            pen.move(PANEL_X + PAD);
            for (int j = 0; j < l.length(); j++) {
                char c = l.charAt(j);
                if (c >= 'a' && c <= 'z') c = Character.toUpperCase(c);
                if (c == ' ') { pen.move(pen.x + WORD_SPACE); continue; }
                if (c < 32 || c > 95) c = '?';
                pen.glyph((char) (bases[i] + c - 32), advance(c));
            }
        }
        pen.move(0);
        pen.glyph((char) (0xE000 + iconIndex(icon)), BOX + 1);
        pen.move(0);
        return new Built(pen.sb.toString(), PANEL_X + panelW);
    }

    /**
     * The banner centred on the screen inside a boss bar name of {@code nameWidth} GUI px (the client starts the name at
     * guiWidth / 2 - nameWidth / 2), with a net advance of 0: put it first in the name.
     */
    static Component inName(Built b, int nameWidth) {
        int a = nameWidth / 2 - b.width() / 2;
        return Component.text(McmTopHud.space(a) + b.run() + McmTopHud.space(-a), NamedTextColor.WHITE).font(FONT);
    }

    /** Fallback for a player without the banner font: the text as a red bold subtitle. */
    static net.kyori.adventure.title.Title fallback(String text) {
        String t = text == null ? "" : text.replace('\n', ' ').toUpperCase(Locale.ROOT);
        return net.kyori.adventure.title.Title.title(Component.empty(),
                Component.text(t, NamedTextColor.RED).decorate(net.kyori.adventure.text.format.TextDecoration.BOLD),
                net.kyori.adventure.title.Title.Times.times(java.time.Duration.ofMillis(250), java.time.Duration.ofMillis(2500), java.time.Duration.ofMillis(500)));
    }

    /** mcm:banner glyphs at absolute x (the font has the same +-2^k space glyphs as mcc:pos). */
    private static final class Pen {
        final StringBuilder sb = new StringBuilder();
        int x = 0;

        void move(int to) { sb.append(McmTopHud.space(to - x)); x = to; }

        void glyph(char c, int adv) { sb.append(c); x += adv; }
    }
}
