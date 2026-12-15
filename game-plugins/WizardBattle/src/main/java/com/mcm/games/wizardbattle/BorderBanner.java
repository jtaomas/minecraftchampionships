package com.mcm.games.wizardbattle;

import com.mcm.api.McmFx;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * owner 2026-12-15 (copied from SkyBattleMcc/BorderBanner.java; keep in step): MCC's "BORDER SHRINKING!" / "BORDER LOWERING!" banner (refs skybattle_refs/08, 10): a red icon and
 * a dark text box at the top centre, under the timer, for about 3 seconds, with the border sound.
 *
 * <p>Self-contained so any game with a border can copy it (only McmFx and the pack font are needed): the art is pack font
 * {@code mcmsky:sky} (resourcepack/src/skybattle_hud.py), E040/E041 shrinking/lowering for a boss bar in row 1, E042/E043
 * row 2, E044/E045 row 3. The banner is the name of a per-player boss bar (the pack hides the bar sprites, so an empty
 * bar is invisible). A boss bar's row is fixed by the order bars were shown, so call {@link #prepare} once when the
 * round goes live (after the core's bars exist) and keep the bar for the whole game; {@link #clear} at the end.
 *
 * <p>{@code rowsAbove}: how many boss bars the client shows above ours. The core shows its timer bar (1) and, while a
 * game uses McmGameContext.setHotbarStatus, the status bar (2). Rows 1..3 get the banner; anything else, and players
 * without the pack, get a plain red subtitle instead.
 */
public final class BorderBanner {
    public enum Kind { SHRINKING, LOWERING }

    private static final Key FONT = Key.key("mcmsky", "sky");
    private static final long SHOW_TICKS = 60L;

    private final Plugin plugin;
    private final ToIntFunction<Player> rowsAbove;
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final Map<UUID, Integer> rows = new HashMap<>();
    private final Map<UUID, BukkitTask> hide = new HashMap<>();

    /** @param rowsAbove boss bars above ours for this player (see class doc); read when the bar is first shown */
    public BorderBanner(Plugin plugin, ToIntFunction<Player> rowsAbove) {
        this.plugin = plugin;
        this.rowsAbove = rowsAbove;
    }

    /** Shows the (empty, invisible) banner bar to these players now, so it gets a stable row under the core's bars. */
    public void prepare(Collection<? extends Player> players) {
        for (Player p : players) bar(p);
    }

    private BossBar bar(Player p) {
        BossBar b = bars.get(p.getUniqueId());
        if (b == null) {
            b = BossBar.bossBar(Component.empty(), 0f, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
            bars.put(p.getUniqueId(), b);
            int r;
            try { r = rowsAbove.applyAsInt(p); } catch (RuntimeException e) { r = 1; }
            rows.put(p.getUniqueId(), r);
            p.showBossBar(b);
        }
        return b;
    }

    /** The banner for ~3 s plus the border sound. */
    public void show(Collection<? extends Player> players, Kind kind) {
        List<Player> noPack = new ArrayList<>();
        for (Player p : players) {
            if (p == null || !p.isOnline()) continue;
            int row = McmFx.hasPack(p) ? rows.getOrDefault(p.getUniqueId(), -1) : -1;
            if (McmFx.hasPack(p) && row < 0) { bar(p); row = rows.get(p.getUniqueId()); }
            if (row < 1 || row > 3) { noPack.add(p); continue; }
            char c = (char) (0xE040 + 2 * (row - 1) + (kind == Kind.SHRINKING ? 0 : 1));
            BossBar b = bars.get(p.getUniqueId());
            b.name(Component.text(String.valueOf(c), NamedTextColor.WHITE).font(FONT));
            BukkitTask old = hide.remove(p.getUniqueId());
            if (old != null) old.cancel();
            final BossBar fb = b;
            hide.put(p.getUniqueId(), Bukkit.getScheduler().runTaskLater(plugin, () -> {
                hide.remove(p.getUniqueId());
                fb.name(Component.empty());
            }, SHOW_TICKS));
        }
        Component sub = Component.text(kind == Kind.SHRINKING ? "BORDER SHRINKING!" : "BORDER LOWERING!", NamedTextColor.RED)
                .decorate(TextDecoration.BOLD);
        Title t = Title.title(Component.empty(), sub, Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(2250), Duration.ofMillis(500)));
        for (Player p : noPack) p.showTitle(t);
        for (Player p : McmFx.packSound(players, "mcc.survival_games.border_shrink", 1f, kind == Kind.SHRINKING ? 1f : 0.85f))
            McmFx.sound(p, Sound.BLOCK_BEACON_DEACTIVATE, 0.8f, 0.7f);
    }

    /** Hides every banner bar (game end). */
    public void clear() {
        for (BukkitTask t : hide.values()) t.cancel();
        hide.clear();
        for (Map.Entry<UUID, BossBar> e : bars.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null) p.hideBossBar(e.getValue());
        }
        bars.clear();
        rows.clear();
    }
}
