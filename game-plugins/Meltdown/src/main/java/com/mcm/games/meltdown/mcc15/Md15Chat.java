package com.mcm.games.meltdown.mcc15;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;

/**
 * owner 2026-12-15: Meltdown chat lines with pack icons (font {@code mcmmd:chat}, written by
 * resourcepack/src/meltdown_hud.py). Matched against meltdown_refs/round_summary_chat.png:
 * <pre>
 * [game icon] Here's how you did this round:        (aqua)
 *    ↳ [red sword] Eliminated 6 players.            (grey)
 *    ↳ [ice block] Froze 9 players.                 (grey)
 * </pre>
 * Players without the pack get the same lines with plain-text stand-ins (no boxes).
 */
final class Md15Chat {
    static final Key FONT = Key.key("mcmmd", "chat");
    static final char GAME = '\uE000', SWORD = '\uE001', ICE = '\uE002';

    private Md15Chat() {}

    static Component icon(boolean pack, char glyph) {
        if (pack) return Component.text(String.valueOf(glyph)).font(FONT).color(NamedTextColor.WHITE);
        return switch (glyph) {
            case SWORD -> Component.text("\u2694", NamedTextColor.RED);          // ⚔
            case ICE -> Component.text("\u2744", NamedTextColor.AQUA);           // ❄
            default -> Component.text("\u2622", TextColor.color(0xFF8A00));      // ☢
        };
    }

    static Component header(boolean pack) {
        return Component.text("[", NamedTextColor.AQUA).append(icon(pack, GAME))
                .append(Component.text("] Here's how you did this round:", NamedTextColor.AQUA));
    }

    static Component line(boolean pack, char glyph, String text) {
        return Component.text("   \u21B3 ", NamedTextColor.GRAY).append(icon(pack, glyph))
                .append(Component.text(" " + text, NamedTextColor.GRAY));
    }
}
