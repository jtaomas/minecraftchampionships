package com.mcm.games.skybattlemcc;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * owner 2026-12-15 (Sky Battle only): anti-tunnelling. A living player who crouches for 10 seconds in a row glows for 30
 * seconds, visible to everyone. The outline's colour is the glowing player's scoreboard-team colour on each viewer's
 * board: the core puts every player in a coloured "mcmn_&lt;team&gt;" team on every per-player board (McmHud.nametags),
 * so every viewer sees the team colour, not white. Standing up resets the count; the player is told why he glows.
 */
final class AntiTunnel {
    static final int CROUCH_TICKS = 200, GLOW_TICKS = 600;
    private static final long PERIOD = 5L;

    private final MccSkyBattleGame game;
    private final Map<UUID, Integer> crouched = new HashMap<>();
    private BukkitTask task;

    AntiTunnel(MccSkyBattleGame game) { this.game = game; }

    void start() {
        stop();
        task = Bukkit.getScheduler().runTaskTimer(game.plugin, this::tick, PERIOD, PERIOD);
    }

    void stop() {
        if (task != null) { task.cancel(); task = null; }
        crouched.clear();
    }

    private void tick() {
        if (game.state != MccSkyBattleGame.State.LIVE) { crouched.clear(); return; }
        crouched.keySet().removeIf(u -> !game.alive.contains(u));
        for (UUID u : game.alive) {
            Player p = Bukkit.getPlayer(u);
            if (p == null || p.isDead() || p.getGameMode() == GameMode.SPECTATOR || !p.isSneaking()) {
                crouched.remove(u);
                continue;
            }
            int t = crouched.merge(u, (int) PERIOD, Integer::sum);
            if (t < CROUCH_TICKS) continue;
            crouched.put(u, 0);   // keeps crouching: glows again (refreshed) after another 10 s
            p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, GLOW_TICKS, 0, false, false, true));
            p.sendMessage("§e[▶] " + ChatColor.RED + "You crouched for 10 seconds, so you glow for 30 seconds and everyone can see you. "
                    + ChatColor.GRAY + "(No tunnelling!)");
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f);
        }
    }
}
