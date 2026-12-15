package com.mcm.games.wizardbattle;

import com.mcm.api.McmFx;
import com.mcm.api.McmGameContext;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Collection;

/**
 * owner 2026-12-15 / 2026-12-16: MCC's "BORDER SHRINKING!" / "BORDER LOWERING!" banner with the border sound. Since
 * 2026-12-16 the banner itself is the core's shared MCC event banner ({@link McmGameContext#banner}, refs images/88, 89:
 * dark-red icon box + red two-line text, on every client 1.21.1 .. 26.3 with the pack, a red subtitle without it); this
 * class only picks the icon / text and plays the sound. (Was a per-player boss bar with pre-drawn mcmsky:sky glyphs per
 * boss-bar row.) The same file is in SkyBattleMcc, SkyBlockle, SurvivalGames and WizardBattle: keep them in step.
 */
public final class BorderBanner {
    public enum Kind { SHRINKING, LOWERING }

    private final java.util.function.Supplier<McmGameContext> ctx;

    /** @param ctx the running game's context (read when a banner is shown) */
    public BorderBanner(Plugin plugin, java.util.function.Supplier<McmGameContext> ctx) {
        this.ctx = ctx;
    }

    /** Nothing to prepare any more (kept for the callers). */
    public void prepare(Collection<? extends Player> players) { }

    /** The banner for ~3 s plus the border sound. */
    public void show(Collection<? extends Player> players, Kind kind) {
        McmGameContext c = ctx.get();
        if (c != null) c.banner(players, kind == Kind.SHRINKING ? McmGameContext.BANNER_SHRINK : McmGameContext.BANNER_LOWER,
                kind == Kind.SHRINKING ? "BORDER\nSHRINKING!" : "BORDER\nLOWERING!");
        for (Player p : McmFx.packSound(players, "mcc.survival_games.border_shrink", 1f, kind == Kind.SHRINKING ? 1f : 0.85f))
            McmFx.sound(p, Sound.BLOCK_BEACON_DEACTIVATE, 0.8f, 0.7f);
    }

    /** Nothing to clear any more (the core ends banners itself). */
    public void clear() { }
}
