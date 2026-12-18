package com.mcm.games.bingo;

import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

/** Values from plugins/McmBingo/config.yml (all "defaults, not researched" unless the README says otherwise). */
final class Settings {
    int[] bingoMix = {0, 12, 7, 4, 2};   // 2026-12-18: MCC's measured spread 12.3/6.6/3.9/2.1 (MCC_COMPARE_2026-12-16.md)
    int[] lockoutMix = {0, 6, 10, 6, 3};
    int woodCap = 2;
    // 2026-12-18 (MCC 34+ cards, MCC_COMPARE_2026-12-16.md): challenge squares per card and per-card caps on item kinds
    int challenges = 10;
    int rawCap = 3;          // raw gathered blocks/plants/mob drops (MCC ~12 % of item squares)
    int structureCap = 1;    // items that need a structure (MCC has none)
    int quantityCap = 2;     // "3x Glass Bottle" squares (MCC ~1.8 per card)
    // MCC coins (base x1.0, team pools shared amongst the team). See game-plugins/COINS.md.
    int[] bingoTierPoints = {0, 40, 55, 70, 85};          // OURS (owner): harder squares pay more; MCC pays 50 for any square
    double[] placementPercent = {100, 87.5, 75, 62.5, 50};   // owner 2026-12-15: -12.5% per earlier claim, never below 50% (MCC goes down to 10%)
    int[] lockoutTierPoints = {0, 100, 100, 100, 100};    // OURS (lockout is not in current MCC)
    int bingoLineFirst4 = 120, bingoLineLater = 50, bingoLineMaxPaid = 6, bingoFullCard = 0;   // MCC lines; full card is ours (0 = off)
    int lockoutLine = 200;                                 // OURS
    int[] lockoutPlacement = {0, 0, 0};                    // OURS (0 = off)
    int killPoints = 0;

    int topCooldown = 30;
    boolean topBlockedInCombat = true;
    int combatSeconds = 8;
    int finderCooldown = 20;
    int finderRadiusChunks = 6;
    int teleportCooldown = 45;
    int beef = 0;              // 2026-12-18: MCC gives Saturation instead of food
    boolean saturation = true;
    int toolEfficiency = 3;    // enchanted netherite tools (MCC does not state the enchantments)

    boolean mobSpawning = true;
    int monsterCap = 140, animalCap = 40, animalSpawnTicks = 40;   // vanilla 70 / 10 / 400
    boolean topUp = true;
    int topUpSeconds = 5, animalsNearPlayer = 12, hostilesNearPlayer = 8;
    boolean daylightCycle = true;
    long startTime = 0;

    boolean placeStructures = true;
    double caveSystems = 0;       // owner: vanilla caves (the extra-cave populator left floating ores)
    double caveEntrances = 1.4;
    double caveOre = 1.0;
    boolean cavePack = true;       // install the bingo_caves datapack (bigger vanilla caves) into world/datapacks
    boolean cleanFloaters = true;  // delete isolated stray blocks/ores with air on all sides
    boolean warmNextArea = true;
    double maxOceanPercent = 10;   // owner 2026-12-04: at most this % of the play area may be ocean (100 = no limit)   // generate the next area's structure/start chunks in the background

    boolean debugTiming = false;

    /**
     * One-shot test card (owner 2026-12-18): the next game whose id is not in used-test-cards.txt gets a card of up to
     * {@link #testCardSize} challenge squares (every one achievable in that area). Empty id = off.
     */
    String testCardId = "";
    int testCardSize = 25;

    static Settings load(FileConfiguration c) {
        Settings s = new Settings();
        s.bingoMix = mix(c.getIntegerList("card.bingo-mix"), s.bingoMix);
        s.lockoutMix = mix(c.getIntegerList("card.lockout-mix"), s.lockoutMix);
        s.woodCap = c.getInt("card.max-wood-only-items", s.woodCap);
        s.challenges = Math.max(0, Math.min(25, c.getInt("card.challenges", s.challenges)));
        s.rawCap = Math.max(0, c.getInt("card.max-raw-items", s.rawCap));
        s.structureCap = Math.max(0, c.getInt("card.max-structure-items", s.structureCap));
        s.quantityCap = Math.max(0, c.getInt("card.max-quantity-squares", s.quantityCap));
        s.bingoTierPoints = mix(c.getIntegerList("coins.bingo-tier"), s.bingoTierPoints);
        s.placementPercent = darr(c.getDoubleList("coins.bingo-placement-percent"), s.placementPercent);
        s.lockoutTierPoints = mix(c.getIntegerList("coins.lockout-tier"), s.lockoutTierPoints);
        s.bingoLineFirst4 = c.getInt("coins.bingo-line-first-4", s.bingoLineFirst4);
        s.bingoLineLater = c.getInt("coins.bingo-line-later", s.bingoLineLater);
        s.bingoLineMaxPaid = Math.max(0, c.getInt("coins.bingo-line-max-paid", s.bingoLineMaxPaid));
        s.bingoFullCard = c.getInt("coins.bingo-full-card", s.bingoFullCard);
        s.lockoutLine = c.getInt("coins.lockout-line", s.lockoutLine);
        s.lockoutPlacement = arr(c.getIntegerList("coins.lockout-placement"), s.lockoutPlacement);
        s.killPoints = Math.max(0, c.getInt("coins.pvp-kill", s.killPoints));
        s.topCooldown = Math.max(0, c.getInt("top.cooldown-seconds", s.topCooldown));
        s.topBlockedInCombat = c.getBoolean("top.blocked-in-combat", s.topBlockedInCombat);
        s.combatSeconds = Math.max(0, c.getInt("top.combat-seconds", s.combatSeconds));
        s.finderCooldown = Math.max(1, c.getInt("cave-finder.cooldown-seconds", s.finderCooldown));
        s.finderRadiusChunks = Math.max(2, Math.min(8, c.getInt("cave-finder.scan-radius-chunks", s.finderRadiusChunks)));
        s.teleportCooldown = Math.max(0, c.getInt("card.teleport-cooldown-seconds", s.teleportCooldown));
        s.beef = Math.max(0, Math.min(64, c.getInt("kit.cooked-beef", s.beef)));
        s.saturation = c.getBoolean("kit.saturation", s.saturation);
        s.toolEfficiency = Math.max(0, Math.min(10, c.getInt("kit.tool-efficiency", s.toolEfficiency)));
        s.mobSpawning = c.getBoolean("world.mob-spawning", s.mobSpawning);
        s.monsterCap = Math.max(0, c.getInt("world.mobs.monster-cap", s.monsterCap));
        s.animalCap = Math.max(0, c.getInt("world.mobs.animal-cap", s.animalCap));
        s.animalSpawnTicks = Math.max(1, c.getInt("world.mobs.animal-spawn-ticks", s.animalSpawnTicks));
        s.topUp = c.getBoolean("world.mobs.top-up", s.topUp);
        s.topUpSeconds = Math.max(1, c.getInt("world.mobs.top-up-seconds", s.topUpSeconds));
        s.animalsNearPlayer = Math.max(0, c.getInt("world.mobs.animals-near-player", s.animalsNearPlayer));
        s.hostilesNearPlayer = Math.max(0, c.getInt("world.mobs.hostiles-near-player", s.hostilesNearPlayer));
        s.daylightCycle = c.getBoolean("world.daylight-cycle", s.daylightCycle);
        s.startTime = Math.floorMod(c.getLong("world.start-time", s.startTime), 24000L);
        s.placeStructures = c.getBoolean("world.place-structures", s.placeStructures);
        s.caveSystems = c.getDouble("world.cave-systems-per-chunk", s.caveSystems);
        s.caveEntrances = c.getDouble("world.cave-entrances-per-system", s.caveEntrances);
        s.caveOre = c.getDouble("world.cave-ore-scale", s.caveOre);
        s.cavePack = c.getBoolean("world.cave-datapack", s.cavePack);
        s.warmNextArea = c.getBoolean("world.warm-next-area", s.warmNextArea);
        s.maxOceanPercent = c.getDouble("world.max-ocean-percent", s.maxOceanPercent);
        s.cleanFloaters = c.getBoolean("world.clean-floating-blocks", s.cleanFloaters);
        s.debugTiming = c.getBoolean("debug-timing", false);
        String tid = c.getString("test-card-next-game.id", "");
        s.testCardId = tid == null ? "" : tid.trim();
        s.testCardSize = Math.max(1, Math.min(25, c.getInt("test-card-next-game.size", s.testCardSize)));
        return s;
    }

    /** A per-tier list of 4 values becomes an array indexed 1..4. */
    private static int[] mix(List<Integer> l, int[] def) {
        if (l == null || l.size() != 4) return def;
        return new int[]{0, l.get(0), l.get(1), l.get(2), l.get(3)};
    }

    private static double[] darr(List<Double> l, double[] def) {
        if (l == null || l.isEmpty()) return def;
        double[] a = new double[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }

    private static int[] arr(List<Integer> l, int[] def) {
        if (l == null || l.isEmpty()) return def;
        int[] a = new int[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }
}
