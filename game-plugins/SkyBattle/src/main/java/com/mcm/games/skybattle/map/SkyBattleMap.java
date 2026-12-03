package com.mcm.games.skybattle.map;

import com.mcm.games.skybattle.SkyModel;
import com.mcm.games.skybattle.SkyModel.Theme;
import com.mcm.games.skybattle.loot.Loot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Sky Battle map layout.
 * <ul>
 *   <li>Mid island at (0, 0, 0): the point the border closes on.</li>
 *   <li>Spawn islands on a fixed ring ({@link Settings#spawnRadius}), evenly spaced, same spots every game.</li>
 *   <li>Pity islands: around every spawn island, at least {@code pityTreasure} treasure, {@code pitySacrifice}
 *       sacrifice and {@code pityResource} cave islands, closer to that spawn than to any other spawn.</li>
 *   <li>Fill: fully random positions and heights across the disk until the density target is met.</li>
 *   <li>Every island keeps at least {@link Settings#minGap} blocks of open air (horizontal, edge to edge) to every other.</li>
 * </ul>
 */
public final class SkyBattleMap {

    /** Layout settings (config keys under map.layout; DEFAULTS, NOT RESEARCHED: tune after playtests). */
    public static final class Settings {
        public int spawnRadius = 220;      // doubled (owner, 2026-11-29)
        /** Dungeons guaranteed on every map: max(dungeonMin, teams / 2). */
        public int dungeonMin = 2;
        /** Filler islands added after the random fill. */
        public int extraRubble = 40;
        /** Wizard towers guaranteed on every map: max(magicMin, teams / 4 + 1). */
        public int magicMin = 2;
        public int outerMargin = 52;          // fill area reaches spawnRadius + this
        public int minGap = 10;               // blocks of air between islands (owner rule)
        public double islandsPer1000 = 0.75;  // fill density: islands per 1000 square blocks of map area
        public int pityTreasure = 2, pitySacrifice = 1, pityResource = 1;
        public int pityMin = 16, pityMax = 46; // pity islands: centre distance from the spawn island centre
        public int heightRange = 10;          // random islands sit at y -range .. +range
        public double enchantingChance = 0.6; // chance the single rare enchanting grove appears
        public Map<String, Integer> fillWeights = new LinkedHashMap<>();
        {
            // sacrifice islands come only from the pity rule: exactly one per team (owner feedback 1)
            fillWeights.put("rubble", 10);   // fewer fillers (owner, 2026-11-29); gaps may exceed 10-12
            fillWeights.put("dungeon", 12);
            fillWeights.put("treasure", 14);
            fillWeights.put("magic", 8);
        }
    }

    static final String[] RUBBLE = {"rubble_gravel", "rubble_sand", "rubble_dirt", "rubble_snow", "rubble_ice",
            "rubble_prismarine", "rubble_oasis"};

    private record Placed(String id, Theme theme, String tpl, int x, int y, int z, int r, int q, int owner) {}

    private final Settings set;
    private final int teams;
    private final long seed;
    private final Random rnd;
    private final List<Placed> placed = new ArrayList<>();
    private final Map<String, Integer> radii = new HashMap<>();
    private final List<String> treasureBag = new ArrayList<>();
    private int treasureNext = 0;

    private SkyBattleMap(int teams, long seed, Settings set) {
        this.teams = Math.max(2, teams);
        this.seed = seed;
        this.set = set;
        this.rnd = new Random(seed);
    }

    public static SkyModel generate(int teams, long seed) { return generate(teams, seed, new Settings()); }

    public static SkyModel generate(int teams, long seed, Settings set) {
        return new SkyBattleMap(teams, seed, set).build();
    }

    /** Footprint radius of a template: furthest block from its centre, horizontally. */
    int radius(String tpl) {
        return radii.computeIfAbsent(tpl, k -> {
            Tpl t = Islands.byId(k, 1);
            double m = 0;
            for (long key : t.blocks.keySet()) m = Math.max(m, Math.hypot(Tpl.kx(key), Tpl.kz(key)));
            return (int) Math.ceil(m + 0.5);
        });
    }

    boolean fits(int x, int z, int r) {
        for (Placed p : placed) if (Math.hypot(p.x - x, p.z - z) - p.r - r < set.minGap) return false;
        return Math.hypot(x, z) + r <= set.spawnRadius + set.outerMargin;
    }

    int nearestSpawn(int x, int z) {
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (Placed p : placed) if (p.theme == Theme.SPAWN) {
            double d = Math.hypot(p.x - x, p.z - z);
            if (d < bd) { bd = d; best = p.owner; }
        }
        return best;
    }

    /** Place {@code count} islands of a family at random spots anywhere on the map. */
    void placeAnywhere(String family, int count) {
        double outer = set.spawnRadius + set.outerMargin;
        for (int d = 0, tries = 0; d < count && tries < 4000; tries++) {
            String tpl = templateFor(family);
            int r = radius(tpl);
            double ang = rnd.nextDouble() * Math.PI * 2, dist = Math.sqrt(rnd.nextDouble()) * outer;
            int x = (int) Math.round(Math.cos(ang) * dist), z = (int) Math.round(Math.sin(ang) * dist);
            if (!fits(x, z, r)) continue;
            placed.add(new Placed(tpl + "@" + placed.size(), themeOf(family), tpl, x, randomY(), z, r, rnd.nextInt(4), -1));
            d++;
        }
    }

    /** The spot is no more than {@code slack} blocks further from spawn {@code team} than from the nearest spawn. */
    boolean nearOwn(int x, int z, int team, int slack) {
        double own = 0, best = Double.MAX_VALUE;
        for (Placed p : placed) if (p.theme == Theme.SPAWN) {
            double d = Math.hypot(p.x - x, p.z - z);
            best = Math.min(best, d);
            if (p.owner == team) own = d;
        }
        return own - best <= slack;
    }

    String nextTreasure() {
        if (treasureNext >= treasureBag.size()) {
            treasureBag.clear();
            Collections.addAll(treasureBag, Islands.TREASURES);
            Collections.shuffle(treasureBag, rnd);
            treasureNext = 0;
        }
        return treasureBag.get(treasureNext++);
    }

    String templateFor(String family) {
        return switch (family) {
            case "treasure" -> nextTreasure();
            case "cave" -> rnd.nextBoolean() ? "cave_crag" + (1 + rnd.nextInt(3)) : "cave_dripstone";
            case "dungeon" -> new String[]{"dungeon_pit", "dungeon_crypt", "dungeon_ice"}[rnd.nextInt(3)];
            case "sacrifice" -> "sacrifice";
            case "enchanting" -> "enchanting";
            case "magic" -> "wizard_tower";
            default -> RUBBLE[rnd.nextInt(RUBBLE.length)];
        };
    }

    static Theme themeOf(String family) {
        return switch (family) {
            case "treasure" -> Theme.TREASURE;
            case "cave" -> Theme.CAVE;
            case "dungeon" -> Theme.DUNGEON;
            case "sacrifice" -> Theme.SACRIFICE;
            case "enchanting" -> Theme.ENCHANTING;
            case "magic" -> Theme.MAGIC;
            default -> Theme.RUBBLE;
        };
    }

    int randomY() { return rnd.nextInt(2 * set.heightRange + 1) - set.heightRange; }

    private SkyModel build() {
        SkyModel m = new SkyModel(teams, seed);
        m.spawnRadius = set.spawnRadius;
        // mid
        placed.add(new Placed("mid", Theme.MID, "mid", 0, 0, 0, radius("mid"), 0, -1));
        // spawn ring: team i at angle i*360/teams from +Z towards -X; front faces the centre
        for (int i = 0; i < teams; i++) {
            double a = Math.toRadians(i * 360.0 / teams);
            int x = (int) Math.round(-Math.sin(a) * set.spawnRadius), z = (int) Math.round(Math.cos(a) * set.spawnRadius);
            placed.add(new Placed("spawn" + i, Theme.SPAWN, "spawn", x, 0, z, radius("spawn"), facingQuarter(-x, -z), i));
        }
        // pity islands, round-robin over teams so no team gets the best spots first
        List<String> pity = new ArrayList<>();
        // biggest first, so the small treasure islands fill the remaining gaps
        for (int k = 0; k < set.pityResource; k++) pity.add("cave");
        for (int k = 0; k < set.pitySacrifice; k++) pity.add("sacrifice");
        for (int k = 0; k < set.pityTreasure; k++) pity.add("treasure");
        int pityFailed = 0;
        for (String fam : pity)
            for (int i = 0; i < teams; i++) {
                Placed sp = placed.get(1 + i);
                String tpl = templateFor(fam);
                int r = radius(tpl);
                boolean ok = false;
                for (int attempt = 0; attempt < 1500 && !ok; attempt++) {
                    // widen the search in stages; the last stage also allows spots on the boundary with a neighbour
                    int max = attempt < 500 ? set.pityMax : attempt < 1000 ? set.pityMax + 14 : set.pityMax + 24;
                    double ang = rnd.nextDouble() * Math.PI * 2;
                    double dist = set.pityMin + rnd.nextDouble() * (max - set.pityMin);
                    int x = (int) Math.round(sp.x + Math.cos(ang) * dist), z = (int) Math.round(sp.z + Math.sin(ang) * dist);
                    if (!fits(x, z, r)) continue;
                    if (nearestSpawn(x, z) != i && (attempt < 1000 || !nearOwn(x, z, i, 8))) continue;
                    placed.add(new Placed(tpl + "@" + placed.size(), themeOf(fam), tpl, x, randomY(), z, r, rnd.nextInt(4), i));
                    ok = true;
                }
                if (!ok) pityFailed++;
            }
        // the rare enchanting grove (at most one), towards the inner half
        if (rnd.nextDouble() < set.enchantingChance) {
            int r = radius("enchanting");
            for (int attempt = 0; attempt < 400; attempt++) {
                double ang = rnd.nextDouble() * Math.PI * 2, dist = 30 + rnd.nextDouble() * (set.spawnRadius * 0.55);
                int x = (int) Math.round(Math.cos(ang) * dist), z = (int) Math.round(Math.sin(ang) * dist);
                if (!fits(x, z, r)) continue;
                placed.add(new Placed("enchanting@" + placed.size(), Theme.ENCHANTING, "enchanting", x, randomY(), z, r, rnd.nextInt(4), -1));
                break;
            }
        }
        // guaranteed dungeons, anywhere
        // caves: the pity rule gave one per team; add 0..teams more so the map has teams..2x teams (owner rule)
        placeAnywhere("cave", rnd.nextInt(teams + 1));
        placeAnywhere("dungeon", Math.max(set.dungeonMin, teams / 2));
        placeAnywhere("magic", Math.max(set.magicMin, teams / 4 + 1));
        // random fill up to the density target
        double outer = set.spawnRadius + set.outerMargin;
        int target = (int) Math.round(Math.PI * outer * outer / 1000.0 * set.islandsPer1000);
        int totalW = 0;
        for (int w : set.fillWeights.values()) totalW += w;
        int tries = 0;
        while (placed.size() < target && tries++ < 20000) {
            int pick = rnd.nextInt(totalW);
            String fam = "rubble";
            for (Map.Entry<String, Integer> e : set.fillWeights.entrySet()) { pick -= e.getValue(); if (pick < 0) { fam = e.getKey(); break; } }
            double ang = rnd.nextDouble() * Math.PI * 2, dist = Math.sqrt(rnd.nextDouble()) * outer;
            int x = (int) Math.round(Math.cos(ang) * dist), z = (int) Math.round(Math.sin(ang) * dist);
            String tpl = templateFor(fam);
            int r = radius(tpl);
            if (!fits(x, z, r)) { if ("treasure".equals(fam)) treasureNext--; continue; }
            placed.add(new Placed(tpl + "@" + placed.size(), themeOf(fam), tpl, x, randomY(), z, r, rnd.nextInt(4), -1));
        }
        // extra fillers on top of the fill (owner: ~40 was too few, add about 40)
        placeAnywhere("rubble", set.extraRubble);
        // place blocks + features
        for (Placed p : placed) place(m, p);
        finish(m, target, pityFailed);
        return m;
    }

    /** Quarter turn whose front (-z rotated) points closest to (dx, dz). */
    static int facingQuarter(double dx, double dz) {
        // q=0 front -z, q=1 +x, q=2 +z, q=3 -x
        if (Math.abs(dx) > Math.abs(dz)) return dx > 0 ? 1 : 3;
        return dz > 0 ? 2 : 0;
    }

    static float yawOf(double dx, double dz) { return (float) Math.toDegrees(Math.atan2(-dx, dz)); }

    private void place(SkyModel m, Placed p) {
        long tplSeed = seed * 31 + p.id.hashCode();
        Tpl t = Islands.byId(p.tpl, p.theme == Theme.SPAWN || p.theme == Theme.MID ? seed : tplSeed);
        int q = p.q;
        for (Map.Entry<Long, String> e : t.blocks.entrySet()) {
            long k = e.getKey();
            int lx = Tpl.kx(k), ly = Tpl.ky(k), lz = Tpl.kz(k);
            m.blocks.set(p.x + Bs.rx(lx, lz, q), p.y + ly, p.z + Bs.rz(lx, lz, q), Bs.rot(e.getValue(), q));
        }
        int fx = Bs.rx(0, -1, q), fz = Bs.rz(0, -1, q);
        float frontYaw = yawOf(fx, fz);
        String area = p.theme == Theme.SPAWN ? "spawn:" + p.owner : p.theme == Theme.MID ? "mid" : "island:" + p.id;
        for (int c = 0; c < t.chests.size(); c++) {
            Object[] ch = t.chests.get(c);
            int lx = (int) ch[0], ly = (int) ch[1], lz = (int) ch[2];
            if (c == t.rewardChest) continue;
            m.chests.add(new SkyModel.Chest(p.x + Bs.rx(lx, lz, q), p.y + ly, p.z + Bs.rz(lx, lz, q), (String) ch[3], area));
        }
        for (int[] s : t.spawns)
            m.spawns.add(new SkyModel.Spawn(p.owner, p.x + Bs.rx(s[0], s[2], q) + 0.5, p.y + s[1], p.z + Bs.rz(s[0], s[2], q) + 0.5, frontYaw));
        for (int[] v : t.villagers)
            m.villagers.add(new SkyModel.Villager(p.owner, p.x + Bs.rx(v[0], v[2], q) + 0.5, p.y + v[1], p.z + Bs.rz(v[0], v[2], q) + 0.5, frontYaw));
        for (int[] s : t.shrines)
            m.shrines.add(new SkyModel.Shrine(p.x + Bs.rx(s[0], s[2], q), p.y + s[1], p.z + Bs.rz(s[0], s[2], q), p.id));
        for (Object[] mk : t.markers) {
            int lx = (int) mk[0], ly = (int) mk[1], lz = (int) mk[2];
            m.teamMarkers.add(new SkyModel.TeamMarker(p.x + Bs.rx(lx, lz, q), p.y + ly, p.z + Bs.rz(lx, lz, q), p.owner, (String) mk[3]));
        }
        if (t.rewardChest >= 0) {
            Object[] ch = t.chests.get(t.rewardChest);
            int lx = (int) ch[0], ly = (int) ch[1], lz = (int) ch[2];
            List<int[]> mobs = new ArrayList<>();
            for (int[] s : t.mobSpots) mobs.add(new int[]{p.x + Bs.rx(s[0], s[2], q), p.y + s[1], p.z + Bs.rz(s[0], s[2], q)});
            String roster = t.roster;
            if (roster == null || roster.equals("random")) {
                List<String> rosters = new ArrayList<>(Loot.ROSTERS.keySet());
                rosters.remove("bonepit");
                roster = rosters.get(new Random(seed ^ p.id.hashCode()).nextInt(rosters.size()));
            }
            String table = "dungeon_random".equals(ch[3]) ? "dungeon_" + roster : (String) ch[3];
            m.dungeons.add(new SkyModel.Dungeon(p.id, p.x, p.y, p.z, p.r + 2, mobs, roster,
                    p.x + Bs.rx(lx, lz, q), p.y + ly, p.z + Bs.rz(lx, lz, q), table));
        }
        String variant = p.tpl.contains("_") ? p.tpl.substring(p.tpl.indexOf('_') + 1) : null;
        m.islands.add(new SkyModel.Island(p.id, p.theme, variant, p.x, p.y, p.z, p.r));
    }

    private void finish(SkyModel m, int target, int pityFailed) {
        int[] mn = {Integer.MAX_VALUE}, mx = {Integer.MIN_VALUE};
        double[] rad = {0};
        m.blocks.forEach((x, y, z, s) -> {
            mn[0] = Math.min(mn[0], y);
            mx[0] = Math.max(mx[0], y);
            rad[0] = Math.max(rad[0], Math.hypot(x, z));
        });
        m.minY = mn[0];
        m.maxY = mx[0];
        m.mapRadius = (int) Math.ceil(rad[0]);
        m.midRadius = radius("mid");
        Map<Theme, Integer> count = new LinkedHashMap<>();
        for (Placed p : placed) count.merge(p.theme, 1, Integer::sum);
        m.notes.put("islands", String.valueOf(placed.size()));
        m.notes.put("density.target", String.valueOf(target));
        m.notes.put("by-theme", count.toString());
        m.notes.put("pity.failed", String.valueOf(pityFailed));
        // smallest and largest air gap to the nearest neighbour
        double minGap = Double.MAX_VALUE, maxNearest = 0, sum = 0;
        for (Placed a : placed) {
            double near = Double.MAX_VALUE;
            for (Placed b : placed) if (a != b) near = Math.min(near, Math.hypot(a.x - b.x, a.z - b.z) - a.r - b.r);
            minGap = Math.min(minGap, near);
            maxNearest = Math.max(maxNearest, near);
            sum += near;
        }
        m.notes.put("gap.min", String.format("%.1f", minGap));
        m.notes.put("gap.nearest.avg", String.format("%.1f", sum / placed.size()));
        m.notes.put("gap.nearest.max", String.format("%.1f", maxNearest));
        // pity check per team
        StringBuilder pity = new StringBuilder();
        for (int i = 0; i < teams; i++) {
            int tr = 0, sa = 0, ca = 0;
            for (Placed p : placed) if (p.owner == i) {
                if (p.theme == Theme.TREASURE) tr++;
                if (p.theme == Theme.SACRIFICE) sa++;
                if (p.theme == Theme.CAVE) ca++;
            }
            pity.append("team").append(i).append(": treasure ").append(tr).append(", sacrifice ").append(sa).append(", cave ").append(ca).append("; ");
        }
        m.notes.put("pity", pity.toString());
    }
}
