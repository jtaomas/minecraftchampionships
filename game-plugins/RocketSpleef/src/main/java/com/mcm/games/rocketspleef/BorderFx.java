package com.mcm.games.rocketspleef;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Makes the edge of Rocket Spleef readable. The game has no real border: the arena is a floating map in a void world and a
 * player is eliminated by falling {@code elimination-depth} blocks below the lowest map block. This draws that boundary:
 * a per-player vanilla world border (solid wall plus red screen tint when close) around the map square, a red particle
 * curtain on that wall, a red/orange particle "kill floor" at the elimination depth, and an action-bar warning when a
 * player is below the map or at the wall. Particles go only to nearby players in the arena world, every few ticks, capped.
 */
final class BorderFx {
    private final Set<UUID> bordered = new HashSet<>();
    private WorldBorder border;
    private int borderSize = -1;

    void tick(World world, PastedMap map, RocketConfig c, int tickCounter) {
        if (world == null || map == null || !c.borderEnabled) { clear(); return; }
        int half = map.radius + c.borderMargin;
        if (border == null || borderSize != half) {
            border = Bukkit.createWorldBorder();
            border.setCenter(0.0, 0.0);
            border.setSize(half * 2.0);
            border.setWarningDistance(c.borderWarningDistance);
            border.setWarningTime(0);
            border.setDamageAmount(0.0);
            border.setDamageBuffer(1.0e6);
            borderSize = half;
            bordered.clear();
        }
        Set<UUID> now = new HashSet<>();
        for (Player p : world.getPlayers()) {
            now.add(p.getUniqueId());
            if (!bordered.contains(p.getUniqueId())) p.setWorldBorder(border);
        }
        for (UUID id : bordered) {
            if (now.contains(id)) continue;
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.setWorldBorder(null);
        }
        bordered.clear();
        bordered.addAll(now);

        if (tickCounter % Math.max(1, c.borderParticleInterval) != 0) return;
        double killY = map.minWorldY - c.elimDepth;
        double top = killY + c.borderCurtainHeight;
        Particle.DustOptions wall = new Particle.DustOptions(Color.fromRGB(255, 40, 30), 2.2f);
        Particle.DustOptions floor = new Particle.DustOptions(Color.fromRGB(255, 120, 0), 2.0f);
        double sp = Math.max(1.0, c.borderParticleSpacing);
        double view = c.borderViewDistance, view2 = view * view;
        for (Player p : world.getPlayers()) {
            Location l = p.getLocation();
            double px = l.getX(), py = l.getY(), pz = l.getZ();
            int budget = c.borderMaxParticles;
            // curtain: four walls of the border square, only the part within view distance of the player
            for (int side = 0; side < 4 && budget > 0; side++) {
                boolean xFixed = side < 2;
                double fixed = (side % 2 == 0 ? -half : half);
                double along = xFixed ? pz : px, near = xFixed ? px : pz;
                if (Math.abs(near - fixed) > view) continue;
                double a0 = Math.max(-half, Math.floor((along - view) / sp) * sp);
                double a1 = Math.min(half, along + view);
                double y0 = Math.max(killY, Math.floor((py - view) / 3.0) * 3.0);
                double y1 = Math.min(top, py + view);
                for (double a = a0; a <= a1 && budget > 0; a += sp) {
                    for (double y = y0; y <= y1 && budget > 0; y += 3.0) {
                        double x = xFixed ? fixed : a, z = xFixed ? a : fixed;
                        p.spawnParticle(Particle.DUST, x, y, z, 1, 0, 0, 0, 0, wall, true);
                        budget--;
                    }
                }
            }
            // kill floor: a coarse red/orange grid at the elimination depth, near the player only
            if (py - killY < view) {
                double fs = sp * 2.5;
                double x0 = Math.max(-half, Math.floor((px - view) / fs) * fs), x1 = Math.min(half, px + view);
                double z0 = Math.max(-half, Math.floor((pz - view) / fs) * fs), z1 = Math.min(half, pz + view);
                for (double x = x0; x <= x1 && budget > 0; x += fs)
                    for (double z = z0; z <= z1 && budget > 0; z += fs) {
                        double dx = x - px, dz = z - pz, dy = killY - py;
                        if (dx * dx + dz * dz + dy * dy > view2) continue;
                        p.spawnParticle(Particle.DUST, x, killY, z, 1, 0, 0, 0, 0, floor, true);
                        budget--;
                    }
            }
            if (c.borderActionBar) {
                boolean below = py < map.minWorldY - 3;
                boolean atEdge = Math.abs(px) > half - 3 || Math.abs(pz) > half - 3;
                if (below || atEdge) {
                    p.sendActionBar(Component.text(below ? "DANGER - BELOW THE MAP, YOU ARE OUT!" : "DANGER - MAP EDGE, STAY INSIDE!",
                            NamedTextColor.RED, TextDecoration.BOLD));
                }
            }
        }
    }

    void clear() {
        for (UUID id : bordered) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.setWorldBorder(null);
        }
        bordered.clear();
        border = null;
        borderSize = -1;
    }
}
