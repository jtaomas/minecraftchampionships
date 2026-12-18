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
    /** owner 2026-12-15 coin scaling (game-plugins/COINS.md "Scaling"): MCC's field (40 players) and team count (10); 0 = off. */
    int fieldRef, teamsRef;
    List<Double> teamBonus = new ArrayList<>();
    int killCreditSeconds, voidDepth;
    boolean borderEnabled;
    double borderStartMargin, wallFraction1, wallFraction2;
    int wallStart, wallMid, wallFinalStart;
    double floorEndBelow, midMargin;
    // height limit (MCC): starts lowering when the walls reach the mid island (wallMid)
    boolean heightEnabled;
    double heightStartAboveMapTop, heightEndAboveFloor, heightBlocksPerSecond, heightDamageHp, heightWarnDistance;
    /** owner 2026-12-09: per-map lowest height-limit Y (map coordinates, above map.base-y): 4 above the centre ring. */
    final java.util.Map<String, Double> heightEndY = new java.util.HashMap<>();
    /** owner 2026-12-11: maps whose height limit comes down from GO and reaches end-y exactly when the walls reach the middle. */
    final java.util.Set<String> heightSync = new java.util.HashSet<>();
    /** owner 2026-12-18: synced maps hold the height limit this long after the walls start, then lower it faster to arrive with the walls. */
    int heightSyncDelay = 90;
    int heightMaxSeconds, heightDamageTicks;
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
        s.fieldRef = Math.max(0, c.getInt("coins.field-reference", 0));
        s.teamsRef = Math.max(0, c.getInt("coins.teams-reference", 0));
        List<?> tb = c.getList("coins.team-bonus", List.of(65, 55, 46, 37, 29, 22, 16, 12, 8, 5));
        if (tb != null) for (Object o : tb) {
            try { s.teamBonus.add(Double.parseDouble(String.valueOf(o))); } catch (NumberFormatException e) { log.warning("Sky Battle: bad team-bonus " + o); }
        }
        s.killCreditSeconds = Math.max(0, c.getInt("kill-credit-seconds", 10));
        s.voidDepth = Math.max(2, c.getInt("death.void-depth", 12));
        s.announceRemaining = c.getIntegerList("announce-remaining");

        s.borderEnabled = c.getBoolean("border.enabled", true);
        s.borderStartMargin = c.getDouble("border.start-margin", 8);
        // owner 2026-12-01: no round time limit; the round ends when one team is left. The walls close onto the mid island
        // first; only THEN does the height limit come down (owner 2026-12-06: MCC height limit, round over in ~5:00).
        // The walls hold on the mid island for mid-hold-seconds, then keep closing down to a single block.
        s.wallStart = c.getInt("border.walls-start", 0);
        s.wallMid = Math.max(s.wallStart + 10, c.getInt("border.walls-at-mid", 180));
        s.midMargin = c.getDouble("border.mid-margin", 6);
        s.wallFinalStart = s.wallMid + Math.max(0, c.getInt("border.mid-hold-seconds", 60));
        s.finalEnd = s.wallFinalStart + Math.max(10, c.getInt("border.final-seconds", 60));
        s.wallFraction1 = 0; s.wallFraction2 = 0;
        s.floorEndBelow = c.getDouble("border.floor-end-below-centre", 14);

        s.heightEnabled = c.getBoolean("height-limit.enabled", true);
        s.heightStartAboveMapTop = c.getDouble("height-limit.start-above-map-top", 26);
        s.heightEndAboveFloor = Math.max(2, c.getDouble("height-limit.end-above-centre-floor", 5));
        // owner 2026-12-09: the height limit stops 4 blocks above each map's raised centre ring, so it never pushes players
        // into the inner valley / courtyard before the walls do. Measured from the generated maps (solid ground tops).
        s.heightEndY.put("blizzard", 22.0);   // castle walkway ring y 18 (+4); courtyard 14, battlements above stay off-limits
        s.heightEndY.put("coral", 15.0);      // raised ring around the valley tops out at y 11 (+4); valley floor -2..1
        s.heightEndY.put("metro", 26.0);      // raised ring around the sunken plaza y 21-22 (+4); plaza 15
        org.bukkit.configuration.ConfigurationSection ey = c.getConfigurationSection("height-limit.end-y");
        if (ey != null) for (String k : ey.getKeys(false))
            s.heightEndY.put(k.toLowerCase(Locale.ROOT), ey.getDouble(k));
        s.heightEndY.put("blizzard", 23.0);   // owner 2026-12-11: Blizzard caps at world Y 123 (base-y 100 + 23), anti-skybase only
        if (ey != null) for (String k : ey.getKeys(false))
            s.heightEndY.put(k.toLowerCase(Locale.ROOT), ey.getDouble(k));
        java.util.List<String> sync = c.isList("height-limit.sync-with-walls") ? c.getStringList("height-limit.sync-with-walls") : java.util.List.of("blizzard");
        for (String k : sync) s.heightSync.add(k.toLowerCase(Locale.ROOT));
        s.heightSyncDelay = Math.max(0, c.getInt("height-limit.sync-delay-seconds", 90));
        s.heightBlocksPerSecond = Math.max(0.05, c.getDouble("height-limit.blocks-per-second", 0.75));
        s.heightMaxSeconds = Math.max(5, c.getInt("height-limit.max-seconds", 90));
        s.heightDamageHp = Math.max(0, c.getDouble("height-limit.damage-hp", 1.0));
        s.heightDamageTicks = Math.max(2, c.getInt("height-limit.damage-interval-ticks", 10));
        s.heightWarnDistance = Math.max(0, c.getDouble("height-limit.warn-distance", 4));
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

    /**
     * owner 2026-12-15: MCC's outlive coin (2 per death you outlive) is made for 40 players; each player sees N - 1 deaths, so
     * at N players it pays (N - 1) / 39 of MCC. Scaled back: survive-death x (field-reference - 1) / (players at round start - 1).
     */
    double surviveDeath(int roundPlayers) {
        if (fieldRef <= 1 || roundPlayers <= 1) return surviveDeathCoins;
        return surviveDeathCoins * (fieldRef - 1) / (double) (roundPlayers - 1);
    }

    /**
     * owner 2026-12-15: MCC's team placement (10 places for 10 teams) stretched over the real team count: place p of T teams
     * reads entry floor((p - 1) x 10 / T). Without teams-reference the table as written (later places get the last value).
     */
    double teamBonusFor(int place, int teams) {
        if (teamBonus.isEmpty() || place < 1) return 0;
        int n = teamBonus.size();
        if (teamsRef <= 0 || teams <= 0) return teamBonus.get(Math.min(place, n) - 1);
        int idx = (int) Math.floor((place - 1) * (double) n / teams);
        return teamBonus.get(Math.max(0, Math.min(n - 1, idx)));
    }
}
