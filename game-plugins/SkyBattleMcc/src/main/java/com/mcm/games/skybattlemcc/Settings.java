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
    double ceilingEndAbove, floorEndBelow, midMargin;
    int finalEnd;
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
        // owner 2026-12-01: no round time limit. The walls close onto the mid island first (5:00 after GO); only THEN
        // does the ceiling lower (down to just above the mid island's highest block, no further). The walls hold on the
        // mid island for mid-hold-seconds, then keep closing down to a single block.
        s.wallStart = c.getInt("border.walls-start", 0);
        s.wallMid = Math.max(s.wallStart + 10, c.getInt("border.walls-at-mid", 300));
        s.midMargin = c.getDouble("border.mid-margin", 6);
        s.verticalStart = s.wallMid;
        s.verticalEnd = s.verticalStart + Math.max(5, c.getInt("border.vertical-seconds", 30));
        s.wallFinalStart = s.wallMid + Math.max(0, c.getInt("border.mid-hold-seconds", 30));
        s.finalEnd = s.wallFinalStart + Math.max(10, c.getInt("border.final-seconds", 120));
        s.wallFraction1 = 0; s.wallFraction2 = 0;
        s.ceilingEndAbove = c.getDouble("border.ceiling-above-island-top", 2);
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

    /** Wall radius schedule: hold, close to the mid island (+ margin), hold while the ceiling/floor move, close to nothing. */
    BorderSchedule border(double mapRadius, double midRadius) {
        double r0 = mapRadius + borderStartMargin;
        double rMid = Math.min(r0, midRadius + midMargin);
        List<double[]> pts = new ArrayList<>();
        pts.add(new double[]{0, r0});
        pts.add(new double[]{wallStart, r0});
        pts.add(new double[]{wallMid, rMid});
        pts.add(new double[]{wallFinalStart, rMid});
        pts.add(new double[]{finalEnd, 0.5});   // 1 block wide
        return new BorderSchedule(pts, List.of(new double[]{0, 1}));
    }
}
