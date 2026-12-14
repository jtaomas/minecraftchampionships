package com.mcm.games.race;

import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.List;

/** Snapshot of config.yml (re-read at every game start). */
final class Settings {
    int rounds, roundSeconds, preRoundSeconds, intermissionSeconds;
    boolean timeSkip; double timeSkipFraction; int timeSkipSeconds;
    double timeSkipFraction2; int timeSkipSeconds2; int afterFirstSeconds, maxRoundSeconds;
    java.util.Map<String, Integer> roundSecondsByMap = new java.util.HashMap<>();
    int baseY, spacing;
    int concrete, snowballs, fireworks; Material pickaxe;
    /** Race rules (defaults, not researched): finish on a line / gate volume, no snowballs, no punching. */
    boolean finishLine, raceSnowballs, punching, hideRacers;
    double kbPunchH, kbPunchV, kbSprint, kbSnowH, kbSnowV; int hitCooldownTicks;
    double kPerPunch, kSameBonus, kDecay, kMoreFrom, kPerKarma, kMaxMult, kGlowFrom, kLockFrom;
    int kSameSeconds, kLockSeconds; boolean kSlowness, kEnabled;
    double protPerHit, protMax, protDecay;
    boolean ptsField; int ptsFirst, ptsMin; double ptsStepEvery;
    /** owner 2026-12-15 coin scaling: MCC's field (40 racers), MCC's team count (10) and MCC's round count (6); 0 = off. */
    int fieldRef, teamsRef, roundsRef; List<Integer> top10 = new ArrayList<>(), teamBonus = new ArrayList<>();
    int chickenCount; boolean chickenWander;
    String chickenName; double decoyPenaltySeconds; boolean logPunches;
    boolean infiniteBlocks; int refillDelayTicks;
    double glideKbMult; int elytraFloorDelaySeconds;
    boolean crashKills, floorKills; double crashMinSpeed, crashKeep, hardLandingSpeed; float hardFallBlocks;
    boolean snowKarma, logSnowballs;
    boolean randomSeeds;
    boolean bonusEnabled; List<Integer> bonusTier = new ArrayList<>(); int bonusCap;
    /** owner 2026-12-07: place + gap-to-leader on the action bar (hud.position), refreshed every hud.refresh-ticks. */
    boolean hudPosition; int hudRefreshTicks;
    String decoyMessage; int decoyRadius; boolean decoysEnabled;
    List<String> punsVoid = new ArrayList<>(), punsHazard = new ArrayList<>();

    static Settings load(FileConfiguration c) {
        Settings s = new Settings();
        s.rounds = Math.max(1, c.getInt("rounds", 6));
        s.roundSeconds = Math.max(10, c.getInt("round-seconds", 300));
        s.preRoundSeconds = Math.max(4, c.getInt("pre-round-seconds", 15));
        s.intermissionSeconds = Math.max(2, c.getInt("intermission-seconds", 6));
        s.timeSkip = c.getBoolean("time-skip.enabled", true);
        s.timeSkipFraction = c.getDouble("time-skip.finished-fraction", 0.5);
        s.timeSkipSeconds = c.getInt("time-skip.seconds-left", 20);
        s.timeSkipFraction2 = c.getDouble("time-skip.finished-fraction-2", 0.8);
        s.timeSkipSeconds2 = c.getInt("time-skip.seconds-left-2", 0);       // 0 = off
        s.afterFirstSeconds = c.getInt("time-skip.after-first-finish-seconds", 0);   // 0 = off
        s.maxRoundSeconds = c.getInt("max-round-seconds", 0);                // 0 = off; caps every map's own limit
        org.bukkit.configuration.ConfigurationSection bm = c.getConfigurationSection("round-seconds-by-map");
        if (bm != null) for (String k : bm.getKeys(false)) s.roundSecondsByMap.put(k, bm.getInt(k));
        s.baseY = c.getInt("world.base-y", 64);
        s.spacing = Math.max(520, c.getInt("world.map-spacing", 600));
        s.concrete = c.getInt("kit.concrete", 64);
        s.snowballs = c.getInt("kit.snowballs", 25);
        s.finishLine = !"chickens".equalsIgnoreCase(c.getString("race.finish", "line"));
        s.raceSnowballs = c.getBoolean("race.snowballs", false);
        s.punching = c.getBoolean("race.punching", false);
        s.hideRacers = c.getBoolean("race.hide-racers", true);
        s.fireworks = c.getInt("kit.fireworks", 2);
        Material pk = Material.matchMaterial(c.getString("kit.pickaxe", "IRON_PICKAXE"));
        s.pickaxe = pk == null ? Material.IRON_PICKAXE : pk;
        s.kbPunchH = c.getDouble("knockback.punch-horizontal", 0.42);
        s.kbPunchV = c.getDouble("knockback.punch-vertical", 0.36);
        s.kbSprint = c.getDouble("knockback.sprint-bonus", 0.35);
        s.kbSnowH = c.getDouble("knockback.snowball", c.getDouble("knockback.snowball-horizontal", 1.375));
        s.kbSnowV = c.getDouble("knockback.snowball-vertical", 0.45);
        s.snowKarma = c.getBoolean("karma.snowball-hits-count", false);
        s.logSnowballs = c.getBoolean("knockback.log-snowball-hits", true);
        s.hitCooldownTicks = c.getInt("knockback.hit-cooldown-ticks", 10);
        s.kEnabled = c.getBoolean("karma.enabled", false);
        s.kPerPunch = c.getDouble("karma.per-punch", 1.0);
        s.kSameBonus = c.getDouble("karma.same-victim-bonus", 0.5);
        s.kSameSeconds = c.getInt("karma.same-victim-seconds", 5);
        s.kDecay = c.getDouble("karma.decay-per-second", 0.35);
        s.kMoreFrom = c.getDouble("karma.more-knockback-from", 3.0);
        s.kPerKarma = c.getDouble("karma.knockback-per-karma", 0.08);
        s.kMaxMult = c.getDouble("karma.max-knockback-mult", 1.8);
        s.kGlowFrom = c.getDouble("karma.glow-from", 6.0);
        s.kSlowness = c.getBoolean("karma.slowness", true);
        s.kLockFrom = c.getDouble("karma.lock-from", 9.0);
        s.kLockSeconds = c.getInt("karma.lock-seconds", 4);
        s.protPerHit = c.getDouble("karma.hit-protection-per-hit", 0.07);
        s.protMax = c.getDouble("karma.hit-protection-max", 0.45);
        s.protDecay = c.getDouble("karma.hit-protection-decay", 0.5);
        // MCC coins (TGTTOSAWAF; base x1.0, the core applies the event multiplier). See game-plugins/COINS.md.
        // owner 2026-12-15: "finish-first: field" = 1st gets as many coins as there are racers (MCC: 40 players -> 40), 1 less
        // per place, so the last finisher always gets 1 whatever the player count. A number keeps a fixed ladder.
        s.ptsField = "field".equalsIgnoreCase(String.valueOf(c.get("coins.finish-first", 40)).trim());
        s.ptsFirst = s.ptsField ? 40 : c.getInt("coins.finish-first", 40);       // MCC: the 1st finisher
        s.ptsStepEvery = Math.max(0, c.getDouble("coins.finish-step", 1));     // MCC: 1 less per lower placement
        s.ptsMin = Math.max(0, c.getInt("coins.finish-minimum", 0));
        // owner 2026-12-15 (one coin system at every player count, game-plugins/COINS.md "Scaling"): MCC's tables are written for
        // 40 racers in 10 teams over 6 rounds. field-reference / teams-reference stretch them over the real field, rounds-reference
        // scales every per-round value by MCC rounds / rounds played (9 rounds -> x0.667). 0 = off (fixed MCC tables).
        s.fieldRef = Math.max(0, c.getInt("coins.field-reference", 0));
        s.teamsRef = Math.max(0, c.getInt("coins.teams-reference", 0));
        s.roundsRef = Math.max(0, c.getInt("coins.rounds-reference", 0));
        s.top10 = c.getIntegerList("coins.top10-bonus");
        if (s.top10.isEmpty()) s.top10 = List.of(80, 75, 70, 65, 60, 55, 50, 45, 40, 35);   // MCC: first ten finishers
        s.teamBonus = c.getIntegerList("coins.team-bonus");
        if (s.teamBonus.isEmpty()) s.teamBonus = List.of(100, 75, 50, 25);    // MCC: first four whole teams (shared)
        s.chickenCount = Math.max(1, c.getInt("chickens.count", 10));
        s.chickenWander = c.getBoolean("chickens.wander", false);
        s.chickenName = org.bukkit.ChatColor.translateAlternateColorCodes('&', c.getString("goal.chicken-name", "&e&lPunch me!"));
        s.decoyPenaltySeconds = c.getDouble("goal.decoy-penalty-seconds", 0);
        s.logPunches = c.getBoolean("goal.log-punches", true);
        s.infiniteBlocks = c.getBoolean("bridging.infinite-blocks", true);
        s.refillDelayTicks = Math.max(1, c.getInt("bridging.refill-delay-ticks", 1));
        s.glideKbMult = c.getDouble("knockback.glide-multiplier", 1.6);
        s.elytraFloorDelaySeconds = Math.max(0, c.getInt("elytra.floor-drop-delay-seconds", 3));
        s.crashKills = c.getBoolean("elytra.crash-kills", true);
        s.floorKills = c.getBoolean("elytra.floor-kills", false);
        s.crashMinSpeed = Math.max(0.05, c.getDouble("elytra.crash-min-speed", 0.25));
        s.crashKeep = Math.max(0.05, Math.min(0.95, c.getDouble("elytra.crash-keep", 0.4)));
        s.hardLandingSpeed = Math.max(0.2, c.getDouble("elytra.hard-landing-speed", 0.75));
        s.hardFallBlocks = (float) Math.max(3, c.getDouble("elytra.hard-fall-blocks", 8));
        s.randomSeeds = c.getBoolean("random-seeds", false);
        s.bonusEnabled = c.getBoolean("bonus.enabled", true);
        s.bonusTier = c.getIntegerList("coins.line-bonus-tier");                // OURS (MCC has no line bonus)
        if (s.bonusTier.isEmpty()) s.bonusTier = List.of(5, 15);
        s.bonusCap = Math.max(0, c.getInt("coins.line-bonus-cap", 75));
        s.hudPosition = c.getBoolean("hud.position", true);
        s.hudRefreshTicks = Math.max(2, Math.min(20, c.getInt("hud.refresh-ticks", 5)));
        s.decoyMessage = org.bukkit.ChatColor.translateAlternateColorCodes('&', c.getString("goal.decoy-message", "haha lol"));
        s.decoyRadius = Math.max(1, c.getInt("goal.decoy-leash-radius", 4));
        s.decoysEnabled = c.getBoolean("goal.decoys", false);
        s.punsVoid = c.getStringList("puns-void");
        s.punsHazard = c.getStringList("puns-hazard");
        if (s.punsVoid.isEmpty()) s.punsVoid = Puns.VOID;
        if (s.punsHazard.isEmpty()) s.punsHazard = Puns.HAZARD;
        return s;
    }

    /** Line-bonus points for a gate tier (1 = orange / medium, 2 = red / hard; higher tiers pay the last entry). */
    int tierPoints(int tier) {
        if (!bonusEnabled || tier < 1) return 0;
        return bonusTier.get(Math.min(tier, bonusTier.size()) - 1);
    }

    /** Every per-round value x (MCC rounds / rounds played); 1 without coins.rounds-reference. */
    double roundScale() { return roundsRef > 0 ? roundsRef / (double) rounds : 1.0; }

    /** Finish coins at MCC's reference field (the unscaled MCC ladder, for tests). */
    int placementPoints(int place) { return placementPoints(place, fieldRef > 0 ? fieldRef : 40); }

    /**
     * Finish coins for a 1-based place in a field of {@code field} racers, already x {@link #roundScale()}.
     * owner 2026-12-15: MCC's ladder (1st 40, 1 less per place, made for 40 racers) is stretched over the field: place p of N
     * gets the coins of MCC place 1 + floor((p - 1) x 40 / N), so 20 racers pay 40, 38, 36 ... 2 and 50 racers 40, 39, 39 ... 1.
     * The average finisher earns the same at every player count. "finish-first: field" (1st = number of racers) still works.
     */
    int placementPoints(int place, int field) {
        double first = ptsField ? Math.max(1, field) : ptsFirst;
        double idx = (!ptsField && fieldRef > 0 && field > 0) ? Math.floor((place - 1) * (double) fieldRef / field) : place - 1;
        return (int) Math.round(Math.max(ptsMin, first - idx * ptsStepEvery) * roundScale());
    }

    /** Top-10 bonus at MCC's reference field (unscaled table entry, for tests). */
    int top10Bonus(int place) { return place >= 1 && place <= top10.size() ? top10.get(place - 1) : 0; }

    /** Top-10 bonus in a field of {@code field} racers: MCC's top 10 of 40 = the top quarter of the field; x roundScale. */
    int top10Bonus(int place, int field) {
        return (int) Math.round(stretched(top10, fieldRef, field, place) * roundScale());
    }

    /** How many whole teams get a team bonus with {@code teams} teams (MCC: the first 4 of 10). */
    int teamBonusPlaces(int teams) { return stretchedPlaces(teamBonus.size(), teamsRef, teams); }

    /** Team-bonus pool of the {@code index}-th (0-based) whole team with {@code teams} teams; x roundScale. */
    double teamBonusPool(int index, int teams) {
        return stretched(teamBonus, teamsRef, teams, index + 1) * roundScale();
    }

    /**
     * owner 2026-12-15: an MCC table written for {@code ref} places (players or teams), used in a field of {@code actual}.
     * A top-K table (fewer entries than ref, e.g. the top 10 of 40) pays the same share of the field (K x actual / ref places);
     * a full table (one entry per place) pays every place. Place p reads entry floor((p - 1) x entries / paid places).
     * ref 0 = off: the table as written.
     */
    static double stretched(List<Integer> table, int ref, int actual, int place) {
        if (table.isEmpty() || place < 1) return 0;
        int n = table.size();
        int paid = stretchedPlaces(n, ref, actual);
        if (place > paid) return ref > 0 && n >= ref ? table.get(n - 1) : 0;
        int idx = ref > 0 && actual > 0 ? (int) Math.floor((place - 1) * (double) n / paid) : place - 1;
        return table.get(Math.min(n - 1, idx));
    }

    static int stretchedPlaces(int entries, int ref, int actual) {
        if (ref <= 0 || actual <= 0) return entries;
        if (entries >= ref) return actual;
        return Math.max(1, (int) Math.round(entries * (double) actual / ref));
    }
}
