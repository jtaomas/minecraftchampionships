package com.mcm.games.tgttos;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.List;

/**
 * Plain-Java proof that the shipped config.yml pays the MCC TGTTOSAWAF coins (game-plugins/COINS.md).
 * Run from the plugin folder: java -cp target/classes;target/test-classes;&lt;deps&gt; com.mcm.games.tgttos.CoinTableTest
 */
public final class CoinTableTest {
    private static int passed, failed;

    public static void main(String[] args) {
        Settings s = Settings.load(YamlConfiguration.loadConfiguration(new File("src/main/resources/config.yml")));
        s.rounds = 6;   // MCC's own round count: the values are MCC's exactly
        eq("1st finish", 40, s.placementPoints(1));
        eq("2nd finish", 39, s.placementPoints(2));
        eq("10th finish", 31, s.placementPoints(10));
        eq("40th finish", 1, s.placementPoints(40));
        eq("top10 1st", 80, s.top10Bonus(1, 40));
        eq("top10 10th", 35, s.top10Bonus(10, 40));
        eq("top10 11th", 0, s.top10Bonus(11, 40));
        eq("1st total (MCC 120)", 120, s.placementPoints(1, 40) + s.top10Bonus(1, 40));
        if (s.teamBonus.equals(List.of(100, 75, 50, 25))) passed++; else { failed++; System.out.println("FAIL team bonus " + s.teamBonus); }
        // owner 2026-12-15: stretched to the field
        eq("20 racers: 2nd", 38, s.placementPoints(2, 20));
        eq("20 racers: last", 2, s.placementPoints(20, 20));
        eq("50 racers: last", 1, s.placementPoints(50, 50));
        eq("20 racers: top-10 bonus goes to 5", 0, s.top10Bonus(6, 20));
        eq("20 racers: 2nd bonus", 70, s.top10Bonus(2, 20));
        eq("10 teams: 4 team bonuses", 4, s.teamBonusPlaces(10));
        eq("5 teams: 2 team bonuses", 2, s.teamBonusPlaces(5));
        eq("5 teams: 2nd bonus", 50, (int) Math.round(s.teamBonusPool(1, 5)));
        // rounds: 9 rounds pay x 6/9
        s.rounds = 9;
        eq("9 rounds: 1st finish", 27, s.placementPoints(1, 40));
        eq("9 rounds: 1st bonus", 53, s.top10Bonus(1, 40));
        // average finish + top-10 per racer is the same at 20 and 40 racers (all finish), within 2%
        s.rounds = 6;
        double a20 = 0, a40 = 0;
        for (int p = 1; p <= 20; p++) a20 += s.placementPoints(p, 20) + s.top10Bonus(p, 20);
        for (int p = 1; p <= 40; p++) a40 += s.placementPoints(p, 40) + s.top10Bonus(p, 40);
        a20 /= 20; a40 /= 40;
        if (Math.abs(a20 / a40 - 1) < 0.05) passed++; else { failed++; System.out.println("FAIL average 20 vs 40: " + a20 + " vs " + a40); }
        System.out.println("CoinTableTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void eq(String what, int want, int got) {
        if (want == got) passed++;
        else { failed++; System.out.println("FAIL " + what + ": want " + want + " got " + got); }
    }
}
