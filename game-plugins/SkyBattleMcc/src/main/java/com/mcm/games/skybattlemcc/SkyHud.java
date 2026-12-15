package com.mcm.games.skybattlemcc;

import com.mcm.api.McmFx;
import com.mcm.api.McmGameContext;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Duration;

/**
 * owner 2026-12-15: MCC Sky Battle's HUD pieces (refs skybattle_refs/01, 02, 09): the gold / diamond counters right of
 * the team logo (core {@code McmGameContext.setHotbarStatus}) and the "[+50 gold]" / "[-2 diamond]" popups in the centre
 * of the screen (title channel: the subtitle, so the core's boss bars and the game's action bar stay untouched).
 * Glyphs: pack font {@code mcmsky:sky} (resourcepack/src/skybattle_hud.py; codepoints must match it).
 */
final class SkyHud {
    static final Key FONT = Key.key("mcmsky", "sky");
    private static final char GOLD_BG = '', DIA_BG = '', DIGIT0 = '',
            ICON_GOLD = '', ICON_DIA = '', SKYMART_BG = '', POS0 = '', NEG0 = '';
    /** Counter glyphs are 40 px wide (+1 advance pin); digits 5 px (+1). */
    private static final int ELEM_ADV = 41, DIGIT_W = 5, DIGIT_ADV = 6;

    static final TextColor GAIN_GOLD = TextColor.color(0xFFB21A), GAIN_DIA = TextColor.color(0x6CF0E8),
            SPEND = TextColor.color(0xFF8C8C);

    private SkyHud() {}

    /** Exact horizontal shift from the mcmsky:sky space glyphs (+/- 2^k). */
    static String space(int px) {
        StringBuilder sb = new StringBuilder();
        char base = px < 0 ? NEG0 : POS0;
        int n = Math.abs(px);
        while (n >= 512) { sb.append((char) (base + 8)).append((char) (base + 8)); n -= 512; }
        for (int k = 8; k >= 0; k--) if ((n & (1 << k)) != 0) sb.append((char) (base + k));
        return sb.toString();
    }

    /** Glyphs at absolute x (from the status origin, screen centre + 10), pen returned to the end. */
    private static final class Pen {
        final StringBuilder sb = new StringBuilder();
        int x;
        void move(int to) { if (to != x) sb.append(space(to - x)); x = to; }
        void glyph(char c, int at, int adv) { move(at); sb.append(c); x = at + adv; }
    }

    /**
     * The status line of ref 01: gold ingot + "100" on a dark plate, diamond + "0" on a second plate. Gold element at
     * screen centre +8..+48, diamond +51..+91 (the right edge of the hunger bar). Numbers right-aligned, capped at 9999.
     */
    static Component status(int gold, int diamonds) {
        Pen pen = new Pen();
        counter(pen, GOLD_BG, -2, gold);
        counter(pen, DIA_BG, 41, diamonds);
        pen.move(82);
        return Component.text(pen.sb.toString()).font(FONT);
    }

    private static void counter(Pen pen, char bg, int at, int value) {
        pen.glyph(bg, at, ELEM_ADV);
        String s = String.valueOf(Math.max(0, Math.min(9999, value)));
        int n = s.length();
        for (int i = 0; i < n; i++) pen.glyph((char) (DIGIT0 + (s.charAt(i) - '0')), at + 39 - DIGIT_W * (n - i), DIGIT_ADV);
    }

    /** Pushes the counters to the core (no-op on a core without setHotbarStatus). */
    static void pushStatus(McmGameContext ctx, Player p, int gold, int diamonds) {
        if (ctx == null || p == null) return;
        Component full = status(gold, diamonds);
        // owner 2026-12-15 ("every version 1.21.1+"): plain line for clients without the HUD shader (the core shows it
        // in the top boss bar, right of the timer): gold icon + count, diamond icon + count
        Component plain = Component.empty().append(goldIcon(p)).append(plain(" " + Math.max(0, gold) + "  ", NamedTextColor.GOLD))
                .append(diamondIcon(p)).append(plain(" " + Math.max(0, diamonds), NamedTextColor.AQUA));
        try { ctx.setHotbarStatus(p, full, plain); }
        catch (NoSuchMethodError | AbstractMethodError old) {
            try { ctx.setHotbarStatus(p, full); } catch (NoSuchMethodError | AbstractMethodError ignored) { }
        }
    }

    static void clearStatus(McmGameContext ctx, Player p) {
        if (ctx == null || p == null) return;
        try { ctx.setHotbarStatus(p, null); } catch (NoSuchMethodError | AbstractMethodError ignored) { }
    }

    // ------------------------------------------------------------------ icons (text size)

    static Component goldIcon(Player p) {
        return McmFx.hasPack(p) ? Component.text(String.valueOf(ICON_GOLD), NamedTextColor.WHITE).font(FONT)
                : Component.text("⛁", NamedTextColor.GOLD);
    }

    static Component diamondIcon(Player p) {
        return McmFx.hasPack(p) ? Component.text(String.valueOf(ICON_DIA), NamedTextColor.WHITE).font(FONT)
                : Component.text("◆", NamedTextColor.AQUA);
    }

    static Component plain(String s, TextColor c) {
        return Component.text(s, c).decoration(TextDecoration.ITALIC, false);
    }

    // ------------------------------------------------------------------ popups (refs 02, 09)

    private static final Title.Times POPUP = Title.Times.times(Duration.ZERO, Duration.ofMillis(800), Duration.ofMillis(250));

    /** "[+50 gold]" (gain, gold) / "[-60 gold]" (spend, light red) / "[+1 diamond]" / "[-2 diamond]" in the screen centre. */
    static void popup(Player p, int amount, boolean diamond) {
        if (p == null || amount == 0) return;
        TextColor col = amount < 0 ? SPEND : diamond ? GAIN_DIA : GAIN_GOLD;
        Component sub = Component.text("[" + (amount > 0 ? "+" : "-") + Math.abs(amount) + " ", col)
                .append(diamond ? diamondIcon(p) : goldIcon(p)).append(Component.text("]", col));
        p.showTitle(Title.title(Component.empty(), sub, POPUP));
    }

    // ------------------------------------------------------------------ Skymart title

    /** Menu title: the whole Skymart background as one glyph (pack), or plain text. */
    static Component skymartTitle(Player p) {
        if (!McmFx.hasPack(p)) return Component.text("Skymart");
        return Component.text(space(-8) + SKYMART_BG, NamedTextColor.WHITE).font(FONT);
    }

    // ------------------------------------------------------------------ is the core's status bar on this client?

    private static Field packReady;
    private static Method shaderClient;
    /** 0 = not looked yet, 1 = core with the status bar (fields above), 2 = core without it, 3 = unknown (assume yes). */
    private static int coreState;

    /**
     * True when the core shows this player its hotbar-status boss bar (a second bar under the timer): pack + a core
     * with the status API whose served pack has the HUD fonts + a 1.21/1.21.1 client. Read by reflection (package-private
     * core class); if that fails in an unexpected way, assume yes.
     */
    static boolean statusBarShown(McmGameContext ctx, Player p) {
        if (!McmFx.hasPack(p)) return false;
        if (coreState == 0) {
            try {
                ClassLoader cl = ctx != null ? ctx.getClass().getClassLoader() : SkyHud.class.getClassLoader();
                McmGameContext.class.getMethod("setHotbarStatus", Player.class, Component.class);
                Class<?> top = Class.forName("com.mcm.McmTopHud", false, cl);
                top.getDeclaredField("STATUS");   // the status marker exists only in a core with the status bar
                packReady = top.getDeclaredField("packReady");
                packReady.setAccessible(true);
                try {
                    shaderClient = top.getDeclaredMethod("shaderClient", Player.class);
                    shaderClient.setAccessible(true);
                } catch (NoSuchMethodException ignored) { }
                coreState = 1;
            } catch (NoSuchMethodException | NoSuchFieldException | ClassNotFoundException e) {
                coreState = 2;
            } catch (Throwable t) {
                coreState = 3;
            }
        }
        if (coreState == 2) return false;
        if (coreState == 3) return true;
        try {
            if (!packReady.getBoolean(null)) return false;
            return shaderClient == null || Boolean.TRUE.equals(shaderClient.invoke(null, p));
        } catch (Throwable t) {
            return true;
        }
    }
}
