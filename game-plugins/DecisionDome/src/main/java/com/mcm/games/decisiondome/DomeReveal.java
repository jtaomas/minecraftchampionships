package com.mcm.games.decisiondome;

import com.mcm.api.McmApi;
import com.mcm.api.McmFx;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static com.mcm.games.decisiondome.DomeArena.c;

/**
 * owner 2026-12-18 ("instead of just the words, add a cool thing with a logo for each game"): the chosen game's reveal
 * title. Pack players see the game's logo card (its cube face between gold lids, font {@code mcmshow:dome_reveal},
 * resourcepack/src/dome_reveal.py) pop in small, big, then settle, with the game's name in white under it and
 * "Teleporting soon..." on the action bar. Players without the pack, or a game without a card, get the plain MCC title
 * (white name, yellow "Teleporting soon..."). Main thread only.
 */
final class DomeReveal {
    private DomeReveal() {}

    private static final Key FONT = Key.key("mcmshow", "dome_reveal");
    /** Frame ticks of the pop: small, big (overshoot), normal (held). */
    private static final int[] AT = {0, 2, 4};
    private static final int HOLD_TICKS = 70, FADE_OUT_TICKS = 10;

    static void play(Plugin plugin, Collection<? extends Player> viewers, String gameId) {
        if (viewers == null || viewers.isEmpty() || gameId == null) return;
        String name = McmApi.displayName(gameId);
        Title plain = Title.title(c("§f§l" + name), c("§eTeleporting soon..."),
                Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(3), Duration.ofMillis(500)));
        boolean card = DomeRevealGlyphs.glyph(gameId, 0) != 0;
        List<Player> pack = new ArrayList<>();
        for (Player p : viewers) {
            if (card && McmFx.hasPack(p)) pack.add(p);
            else McmFx.title(p, plain);
        }
        if (pack.isEmpty()) return;
        // the title carries its own font, so it goes straight to showTitle (McmFx.title would put it in mcc:hud)
        Component subtitle = Component.text(name, NamedTextColor.WHITE).decorate(TextDecoration.BOLD).font(McmFx.HUD_FONT);
        McmFx.sound(pack, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.7f, 1.2f);
        new BukkitRunnable() {
            int tick = 0, frame = 0;
            @Override public void run() {
                while (frame < AT.length && AT[frame] == tick) {
                    boolean last = frame == AT.length - 1;
                    Title t = Title.title(
                            Component.text(String.valueOf(DomeRevealGlyphs.glyph(gameId, frame)), NamedTextColor.WHITE).font(FONT),
                            subtitle,
                            Title.Times.times(Duration.ofMillis(frame == 0 ? 50 : 0),
                                    Duration.ofMillis((last ? HOLD_TICKS : 10) * 50L),
                                    Duration.ofMillis((last ? FADE_OUT_TICKS : 0) * 50L)));
                    for (Player p : pack) if (p.isOnline()) p.showTitle(t);
                    if (frame == 1) McmFx.sound(pack, Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.5f);
                    if (last) for (Player p : pack) if (p.isOnline()) McmFx.actionBar(p, "§eTeleporting soon...");
                    frame++;
                }
                if (frame >= AT.length) { cancel(); return; }
                tick++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }
}
