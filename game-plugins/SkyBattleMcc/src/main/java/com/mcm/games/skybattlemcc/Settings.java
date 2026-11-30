package com.mcm.games.skybattlemcc;

import org.bukkit.Difficulty;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

/** Snapshot of config.yml taken when a game starts (MCC Sky Battle, spec game-plugins/SkyBattle/SPEC_1to1.md). */
final class Settings {
    int rounds, roundSeconds, countdownSeconds, roundEndSeconds, endDelaySeconds, overtimeCapSeconds;
    double killCoins, surviveDeathCoins, aliveAtEndCoins;
    List<Double> teamBonus = new ArrayList<>();
    int killCreditSeconds, voidDepth;
    boolean borderEnabled;
    double borderStartMargin, wallFraction1, wallFraction2;
    int wallStart, wallMid, verticalStart, verticalEnd, wallFinalStart;
    double ceilingEndAbove, floorEndBelow;
    double borderDamageHp;
    int borderDamageTicks;
    double warnDistance;
    int particlesDistance;
    List<Integer> announceRemaining = new ArrayList<>();
    long seed;
    int baseY, minWedges, maxWedges, buildAbove, spectatorMargin, clearMsPerTick, blocksPerTick;
    boolean fluidPhysics;
    Difficulty difficulty;
    boolean naturalRegen, fallDamage, blockPortals, blockEnderChests;
    int diamondPerKill;
    boolean skymart;

    static Settings load(FileConfiguration c, Logger log) {
        Settings s = new Settings();
        s.rounds = Math.max(1, c.getInt("rounds", 3));
        s.roundSeconds = Math.max(20, c.getInt("round-seconds", 240));
        s.countdownSeconds = Math.max(0, c.getInt("countdown-seconds", 10));
        s.roundEndSeconds = Math.max(2, c.getInt("round-end-seconds", 7));
        s.endDelaySeconds = Math.max(1, c.getInt("end-delay-seconds", 8));
        s.overtimeCapSeconds = Math.max(30, c.getInt("overtime-cap-seconds", 180));
        s.killCoins = c.getDouble("coins.kill", 40);
        s.surviveDeathCoins = c.getDouble("coins.survive-death", 2);
        s.aliveAtEndCoins = c.getDouble("coins.alive-at-end", 50);
        List<?> tb = c.getList("coins.team-bonus", List.of(65, 55, 46, 37, 29, 22, 16, 12, 8, 5));
        if (tb != null) for (Object o : tb) {
            try { s.teamBonus.add(Double.parseDouble(String.valueOf(o))); } catch (NumberFormatException e) { log.warning("Sky Battle: bad team-bonus " + o); }
        }
        s.killCreditSeconds = Math.max(0, c.getInt("kill-credit-seconds", 10));
        s.voidDepth = Math.max(2, c.getInt("death.void-depth", 12));
        s.announceRemaining = c.getIntegerList("announce-remaining");

        s.borderEnabled = c.getBoolean("border.enabled", true);
        s.borderStartMargin = c.getDouble("border.start-margin", 8);
        s.wallStart = c.getInt("border.walls-start", 30);
        s.wallMid = c.getInt("border.walls-hold-from", 150);
        s.wallFraction1 = c.getDouble("border.walls-fraction-1", 0.45);
        s.verticalStart = c.getInt("border.vertical-start", 150);
        s.verticalEnd = c.getInt("border.vertical-end", 210);
        s.wallFinalStart = c.getInt("border.walls-final-start", 210);
        s.wallFraction2 = c.getDouble("border.walls-fraction-2", 0.15);
        s.ceilingEndAbove = c.getDouble("border.ceiling-end-above-centre", 22);
        s.floorEndBelow = c.getDouble("border.floor-end-below-centre", 14);
        s.borderDamageHp = c.getDouble("border.damage-hp", 2.0);
        s.borderDamageTicks = Math.max(2, c.getInt("border.damage-interval-ticks", 10));
        s.warnDistance = c.getDouble("border.warn-distance", 10);
        s.particlesDistance = Math.max(0, c.getInt("border.particles-distance", 24));

        s.seed = c.getLong("map.seed", 0);
        s.baseY = c.getInt("map.base-y", 100);
        s.minWedges = Math.max(1, Math.min(12, c.getInt("map.min-wedges", 2)));
        s.maxWedges = Math.max(s.minWedges, Math.min(12, c.getInt("map.max-wedges", 12)));
        s.buildAbove = Math.max(0, c.getInt("map.build-height-above-map", 24));
        s.spectatorMargin = Math.max(4, c.getInt("map.spectator-margin", 24));
        s.fluidPhysics = c.getBoolean("map.fluid-physics", true);
        s.clearMsPerTick = Math.max(2, Math.min(40, c.getInt("map.clear-ms-per-tick", 20)));
        s.blocksPerTick = Math.max(1000, c.getInt("map.blocks-per-tick", 40000));

        Difficulty d;
        try { d = Difficulty.valueOf(c.getString("world.difficulty", "normal").toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { d = Difficulty.NORMAL; }
        s.difficulty = d;
        s.naturalRegen = c.getBoolean("world.natural-regeneration", true);
        s.fallDamage = c.getBoolean("world.fall-damage", true);
        s.blockPortals = c.getBoolean("world.block-portals", true);
        s.blockEnderChests = c.getBoolean("world.block-ender-chests", true);
        s.diamondPerKill = c.getInt("skymart.diamonds-per-kill", 1);
        s.skymart = c.getBoolean("skymart.enabled", true);
        return s;
    }

    /** Wall radius schedule for a map of radius {@code mapRadius}. */
    BorderSchedule border(double mapRadius) {
        double r0 = mapRadius + borderStartMargin;
        List<double[]> pts = new ArrayList<>();
        pts.add(new double[]{0, r0});
        pts.add(new double[]{wallStart, r0});
        pts.add(new double[]{wallMid, r0 * wallFraction1});
        pts.add(new double[]{wallFinalStart, r0 * wallFraction1});
        pts.add(new double[]{roundSeconds, r0 * wallFraction2});
        return new BorderSchedule(pts, List.of(new double[]{0, 1}));
    }
}
