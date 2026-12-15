package com.mcm.games.decisiondome;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.EnumMap;
import java.util.Map;

/** Loaded dome configuration. All durations are seconds in config and ticks to the engine. */
public final class DomeSettings {
    public int dialCapacity = 8;
    public int maxGames = 15;
    public int podCount = 10;
    public int refillVote = 6;

    public double openingSeconds = 5.0;
    public double votingSeconds = 30.0;
    public double settleSeconds = 13.0;
    public double dividersSeconds = 1.5;
    public double tallySeconds = 1.0;
    public double revealSeconds = 5.0;
    public double removeSeconds = 2.0;
    public double refillSeconds = 2.0;
    public double teleportSeconds = 8.0;
    /** owner 2026-12-15: roll call (one "?" cube flips to its game at a time) and the coin multiplier title in OPENING. */
    public double rollcallSecondsPerGame = 2.5;
    public double rollcallMaxSeconds = 9.0;
    public double rollcallLeadSeconds = 1.0;
    public double multiplierTitleSeconds = 2.0;

    public boolean powerUps = true;
    public boolean excludeFirstVote = true;
    public boolean excludeAudience = true;
    public boolean phaseTwoPowerUps = false;
    public int maxPowerUpsPerTeam = 1; // owner 2026-12-04: 1 per team per vote (was 2 from vote 4)
    /** owner 2026-12-04: drop weights per power-up id (MCC rarity: common 3, uncommon 2, rare 1, epic 0.5). */
    public final java.util.Map<String, Double> weights = new java.util.HashMap<>(java.util.Map.ofEntries(
            java.util.Map.entry("glacia", 3.0), java.util.Map.entry("waxing", 3.0), java.util.Map.entry("waning", 3.0),
            java.util.Map.entry("mega_chicken_egg", 3.0), java.util.Map.entry("mitosis", 2.0), java.util.Map.entry("sticking", 2.0),
            java.util.Map.entry("frog_egg", 2.0), java.util.Map.entry("swapping", 1.0), java.util.Map.entry("mega_frog_egg", 1.0),
            java.util.Map.entry("coin_of_fate", 1.0), java.util.Map.entry("spellcheck", 0.5), java.util.Map.entry("swinging_watch", 0.5),
            java.util.Map.entry("levitas", 3.0), java.util.Map.entry("petrify", 2.0), java.util.Map.entry("transmutation", 2.0),
            java.util.Map.entry("dunking", 2.0), java.util.Map.entry("infernus", 1.0), java.util.Map.entry("freezing", 1.0),
            java.util.Map.entry("cage", 3.0)));
    public double weight(String id) { return weights.getOrDefault(id, 1.0); }
    public boolean debug = false;
    public boolean allowCrossWedge = true;
    public int maxChickens = 200;

    public static DomeSettings load(JavaPlugin plugin) {
        DomeSettings s = new DomeSettings();
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration c = plugin.getConfig();
        s.dialCapacity = clamp(c.getInt("dial.capacity", 8), 6, 8);
        s.maxGames = clamp(c.getInt("dial.max-games", 15), 1, Dial.GAME_CEILING);
        s.podCount = clamp(c.getInt("dial.pods", 10), 1, 10);
        s.refillVote = clamp(c.getInt("dial.refill-vote", 6), 2, 15);

        s.openingSeconds = seconds(c, "phases.opening-seconds", 5.0);
        s.votingSeconds = seconds(c, "phases.voting-seconds", 30.0);
        s.settleSeconds = seconds(c, "phases.settle-seconds", 13.0);
        s.dividersSeconds = seconds(c, "phases.dividers-seconds", 1.5);
        s.tallySeconds = seconds(c, "phases.tally-seconds", 1.0);
        s.revealSeconds = seconds(c, "phases.reveal-seconds", 5.0);
        s.removeSeconds = seconds(c, "phases.remove-seconds", 2.0);
        s.refillSeconds = seconds(c, "phases.refill-seconds", 2.0);
        s.teleportSeconds = seconds(c, "phases.teleport-seconds", 8.0);
        s.rollcallSecondsPerGame = seconds(c, "rollcall.seconds-per-game", 2.5);
        s.rollcallMaxSeconds = seconds(c, "rollcall.max-seconds", 9.0);
        s.rollcallLeadSeconds = seconds(c, "rollcall.lead-seconds", 1.0);
        s.multiplierTitleSeconds = seconds(c, "rollcall.multiplier-title-seconds", 2.0);

        s.powerUps = c.getBoolean("powerups.enabled", true);
        s.excludeFirstVote = c.getBoolean("powerups.exclude-first-vote", true);
        s.excludeAudience = c.getBoolean("powerups.exclude-audience", true);
        s.phaseTwoPowerUps = c.getBoolean("powerups.phase-2", false);
        s.maxPowerUpsPerTeam = clamp(c.getInt("powerups.max-per-team", 1), 0, 4);
        org.bukkit.configuration.ConfigurationSection ws = c.getConfigurationSection("powerups.weights");
        if (ws != null) for (String k : ws.getKeys(false)) s.weights.put(k, Math.max(0.0, ws.getDouble(k, 1.0)));
        s.debug = c.getBoolean("debug", false);
        s.allowCrossWedge = c.getBoolean("chickens.allow-cross-wedge", true);
        s.maxChickens = clamp(c.getInt("chickens.max", 200), 20, 400);
        return s;
    }

    private static double seconds(FileConfiguration c, String key, double def) {
        double v = c.getDouble(key, def);
        if (Double.isNaN(v) || v <= 0) v = def;
        return Math.min(120.0, v);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Engine tick durations; fast-test clamping is applied by the engine itself. */
    public Map<Phase, Integer> phaseTicks() {
        Map<Phase, Integer> map = new EnumMap<>(Phase.class);
        map.put(Phase.OPENING, ticks(openingSeconds));
        map.put(Phase.VOTING, ticks(votingSeconds));
        map.put(Phase.SETTLE, ticks(settleSeconds));
        map.put(Phase.DIVIDERS, ticks(dividersSeconds));
        map.put(Phase.TALLY, ticks(tallySeconds));
        map.put(Phase.REVEAL, ticks(revealSeconds));
        map.put(Phase.REMOVE, ticks(removeSeconds));
        map.put(Phase.REFILL, ticks(refillSeconds));
        map.put(Phase.TELEPORT, ticks(teleportSeconds));
        return map;
    }

    public static int ticks(double seconds) {
        return Math.max(1, (int) Math.round(seconds * 20.0));
    }

    public boolean powerUpsFor(int eventIndex, boolean audienceVote) {
        if (!powerUps) return false;
        if (excludeFirstVote && eventIndex <= 1) return false;
        if (excludeAudience && audienceVote) return false;
        return true;
    }
}
