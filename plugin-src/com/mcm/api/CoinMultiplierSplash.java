package com.mcm.api;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * owner 2026-12-16 ("make this thing come up every time coin multi changes"): MCC's full-screen COIN MULTIPLIER splash
 * (huge cyan COIN / MULTIPLIER, a big orange "x2.5" under it, gold coins bursting out and spinning around the text),
 * about 3 s. Drawn with the pack font {@code mcc:coinmult} (resourcepack/src/coinmult_splash.py) as a title only: no
 * shader, so every client 1.21.1 .. 26.3 renders it the same. Players without the pack get a plain big
 * "COIN MULTIPLIER" / "x2.5" title. Preview: resourcepack/src/coinmult_preview.png.
 *
 * <p>The layout mirrors coinmult_splash.py ({@code layout()} / {@code frames()}); the width tables below must equal the
 * pack's (the script checks them). Title units: the title is drawn at scale 4, so 1 unit = 4 GUI px. The vertical
 * place of every glyph is its ascent in the font; here only the horizontal place is set, with the font's space glyphs.
 * Main thread only. @since 2026-12-16
 */
public final class CoinMultiplierSplash {
    private CoinMultiplierSplash() {}

    public static final Key FONT = Key.key("mcc", "coinmult");

    // ---- must match resourcepack/src/coinmult_splash.py (java_arrays / WORD_HEIGHTS / NUM_HEIGHTS) ----
    static final int[] WORD_W = {68, 172};
    static final int[] NUM_W = {24, 24, 20, 24, 24, 24, 24, 24, 24, 24, 24, 12};
    static final int[] COIN_W = {12, 8, 4};
    static final int[] WORD_HEIGHTS = {64, 40, 76};
    static final int[] NUM_HEIGHTS = {16, 10, 20};
    private static final int WORD_CANVAS_H = 128, NUM_CANVAS_H = 32, COIN_CANVAS_H = 64, COIN_HEIGHT = 32;
    private static final String NUM_CHARS = "x0123456789.";
    private static final int COIN_TOP_MIN = -35, COIN_TOP_MAX = 40;

    /** Final coin centres (units from the screen centre); they burst out of the text block centre. */
    private static final int[][] COINS = {{-26, -27}, {-36, -21}, {27, -28}, {37, -22}, {-50, -9}, {50, -6}, {-30, 4},
            {-40, 13}, {30, 5}, {41, 14}, {-26, 21}, {25, 22}, {-6, 26}, {6, 27}};
    private static final int BURST_X = 0, BURST_Y = -5;
    private static final int[] SPIN = {0, 1, 2, 1};

    /** One title update: tick, word scale / number scale (0 normal, 1 small, 2 overshoot, -1 hidden), coin burst (-1 none), hold step. */
    private record Frame(int tick, int words, int number, double coins, int step) {}

    private static List<Frame> frames() {
        List<Frame> f = new ArrayList<>(List.of(new Frame(0, 1, -1, -1, 0), new Frame(2, 2, -1, -1, 0),
                new Frame(4, 0, 1, 0.35, 0), new Frame(6, 0, 2, 0.7, 1), new Frame(8, 0, 0, 1.08, 2), new Frame(10, 0, 0, 1.0, 3)));
        int step = 4;
        for (int t = 13; t < 47; t += 3) f.add(new Frame(t, 0, 0, 1.0, step++));
        return f;
    }

    private static final int FADE_OUT = 12, LAST_STAY = 6;

    /**
     * Plays the splash to {@code players} for {@code multiplier} (e.g. 2.5 shows "x2.5"), with a coin sting. Returns the
     * animation task (null when there is nobody to show it to).
     */
    public static BukkitTask play(Plugin plugin, Collection<? extends Player> players, double multiplier) {
        if (players == null || players.isEmpty()) return null;
        List<Player> viewers = new ArrayList<>(players);
        String value = label(multiplier);
        List<Player> plain = new ArrayList<>();
        for (Player p : viewers) if (!McmFx.hasPack(p)) plain.add(p);
        // without the pack: one plain big title in vanilla colours
        Title fallback = Title.title(
                Component.text("COIN MULTIPLIER", NamedTextColor.AQUA).decorate(TextDecoration.BOLD),
                Component.text(value, NamedTextColor.GOLD).decorate(TextDecoration.BOLD),
                Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(2300), Duration.ofMillis(600)));
        for (Player p : plain) if (p.isOnline()) p.showTitle(fallback);
        List<Player> without = McmFx.packSound(viewers, "mcc.ui.coins_big", 1f, 1f);
        McmFx.sound(without, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.6f);
        McmFx.sound(without, Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1.2f);

        List<Player> pack = new ArrayList<>(viewers);
        pack.removeAll(plain);
        List<Frame> fr = frames();
        List<Component> lines = new ArrayList<>(fr.size());
        for (Frame f : fr) lines.add(line(f, value));
        return new BukkitRunnable() {
            int tick = 0, next = 0;
            @Override public void run() {
                if (tick == 4) {
                    // the burst: coins hit the screen
                    List<Player> w = McmFx.packSound(viewers, "mcc.score.big_coins", 0.9f, 1f);
                    McmFx.sound(w, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 0.9f);
                    McmFx.sound(w, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
                }
                while (next < fr.size() && fr.get(next).tick() == tick) {
                    boolean first = next == 0, last = next == fr.size() - 1;
                    int stay = last ? LAST_STAY : 10;   // the next frame always comes before this one fades
                    Title t = Title.title(lines.get(next), Component.empty(), Title.Times.times(
                            Duration.ofMillis(first ? 100 : 0), Duration.ofMillis(stay * 50L),
                            Duration.ofMillis((last ? FADE_OUT : 0) * 50L)));
                    for (Player p : pack) if (p.isOnline()) p.showTitle(t);
                    next++;
                }
                if (next >= fr.size()) { cancel(); return; }
                tick++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** "x2.5" (one decimal; two when the value needs them). */
    static String label(double m) {
        boolean tenths = Math.abs(m * 10 - Math.round(m * 10)) < 1e-6;
        return "x" + String.format(Locale.ROOT, tenths ? "%.1f" : "%.2f", m);
    }

    // ---- layout ----

    /** Glyph advance as the client computes it: (int)(0.5 + width * height / imageHeight) + 1. */
    private static int advance(int widthPx, int height, int canvasH) {
        float scale = (float) height / (float) canvasH;
        return (int) (0.5 + (double) ((float) widthPx * scale)) + 1;
    }

    private static final class Line {
        final StringBuilder sb = new StringBuilder();
        int cursor;
        /** Glyph {@code ch} with its left edge at {@code left} units from the screen centre. */
        void put(int left, char ch, int advance) {
            sb.append(space(left - cursor)).append(ch);
            cursor = left + advance;
        }
    }

    /** Spaces of the coinmult font: F000+k = +2^k, F010+k = -2^k (k 0..8). */
    private static String space(int px) {
        StringBuilder sb = new StringBuilder();
        char base = px < 0 ? '' : '';
        int n = Math.abs(px);
        while (n >= 512) { sb.append((char) (base + 8)).append((char) (base + 8)); n -= 512; }
        for (int k = 8; k >= 0; k--) if ((n & (1 << k)) != 0) sb.append((char) (base + k));
        return sb.toString();
    }

    private static int round(double v) { return (int) Math.floor(v + 0.5); }

    /** The whole frame as one title line: coins first (under the text), then COIN, MULTIPLIER and the number. */
    static Component line(Frame f, String value) {
        final int k = 200;                 // the line runs from -k to +k, so the title's own centring keeps 0 at the centre
        Line l = new Line();
        l.cursor = -k;
        if (f.coins() >= 0) {
            for (int i = 0; i < COINS.length; i++) {
                double x = BURST_X + (COINS[i][0] - BURST_X) * f.coins();
                double y = BURST_Y + (COINS[i][1] - BURST_Y) * f.coins();
                int cx = round(x), cy = round(y);
                if (f.step() >= 4 && (f.step() + i) % 2 == 1) cy -= 1;     // bob while holding
                int spin = SPIN[(f.step() + i) % 4];
                int w = COIN_W[spin];
                int top = Math.max(COIN_TOP_MIN, Math.min(COIN_TOP_MAX, round(cy - 13 * 0.25)));
                l.put(round(cx - w * 0.25), (char) (0xE200 + 0x80 * spin + top + 40), advance(w, COIN_HEIGHT, COIN_CANVAS_H));
            }
        }
        if (f.words() >= 0) {
            int h = WORD_HEIGHTS[f.words()];
            for (int row = 0; row < 2; row++) {
                int w = WORD_W[row];
                l.put(round(-w * (h / (double) WORD_CANVAS_H) / 2), (char) (0xE000 + 3 * row + f.words()), advance(w, h, WORD_CANVAS_H));
            }
        }
        if (f.number() >= 0) {
            int h = NUM_HEIGHTS[f.number()];
            double sc = h / (double) NUM_CANVAS_H;
            List<Integer> idx = new ArrayList<>();
            int total = 0;
            for (char c : value.toCharArray()) {
                int i = NUM_CHARS.indexOf(c);
                if (i < 0) continue;
                idx.add(i);
                total += round(NUM_W[i] * sc);
            }
            int x = Math.floorDiv(-total, 2);
            for (int i : idx) {
                l.put(x, (char) (0xE100 + 0x10 * f.number() + i), advance(NUM_W[i], h, NUM_CANVAS_H));
                x += round(NUM_W[i] * sc);
            }
        }
        l.sb.append(space(k - l.cursor));
        return Component.text(l.sb.toString(), NamedTextColor.WHITE).font(FONT);
    }
}
