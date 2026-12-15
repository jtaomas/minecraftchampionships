package com.mcm.games.skybattlemcc;

import com.mcm.games.skybattle.SkyModel;
import com.mcm.games.skybattle.map.BlizzardMap;
import com.mcm.games.skybattle.map.CoralMap;
import com.mcm.games.skybattle.map.MetroMap;
import com.mcm.games.skybattle.map.SkyBattleMap;

/**
 * Bridge to the Sky Battle generator (McmSkyBattle plugin, pure Java): generates a {@link SkyModel} and wraps it in the
 * {@link MapModel} contract the game engine uses. Team i of the Sky Battle map is wedge i.
 *
 * <p>Layouts ({@code map.layout} in config.yml): {@code islands} = the procedural island generator (default),
 * {@code blizzard} = recreation of the MCC Sky Battle map Blizzard ({@link BlizzardMap}; map by Noxcrew / Minecraft
 * Championship, recreated with Noxcrew's public permission, see game-plugins/SkyBattle/BLIZZARD_BUILD.md),
 * {@code coral} = MCC Coral ({@link CoralMap}, CORAL_BUILD.md), {@code metro} = MCC Metro, revised
 * ({@link MetroMap}, METRO_BUILD.md). All recreated maps: credit Noxcrew / Minecraft Championship.
 */
final class SbMap {
    private SbMap() {}

    static MapModel generate(int teams, long seed) { return generate(teams, seed, "islands"); }

    static MapModel generate(int teams, long seed, String layout) {
        long t0 = System.nanoTime();
        int nt = Math.max(2, teams);
        SkyModel sm = switch (layout == null ? "islands" : layout.toLowerCase(java.util.Locale.ROOT)) {
            case "blizzard" -> BlizzardMap.generate(nt, seed);
            case "coral" -> CoralMap.generate(nt, seed);
            case "metro" -> MetroMap.generate(nt, seed);
            default -> SkyBattleMap.generate(nt, seed);
        };
        long genMs = (System.nanoTime() - t0) / 1_000_000L;
        MapModel m = new MapModel(sm.teams, seed);
        m.sky = sm;
        sm.blocks.forEach(m.blocks::set);
        for (SkyModel.Spawn s : sm.spawns) m.spawns.add(new MapModel.Spawn(s.team(), s.x(), s.y(), s.z(), s.yaw()));
        for (SkyModel.TeamMarker t : sm.teamMarkers) m.teamMarkers.add(new MapModel.TeamMarker(t.x(), t.y(), t.z(), t.team(), t.suffix()));
        String lay = layout == null ? "" : layout.toLowerCase(java.util.Locale.ROOT);
        // owner 2026-12-11 ("lack of gold and barrels" on Coral / Metro): 4 per team + 5 -> 6 per team + 14 (8 teams: 37 -> 62,
        // Blizzard has 43). Every extra outer barrel also brings a gold block (25 gold).
        if (lay.equals("coral") || lay.equals("metro")) extraBarrels(sm, 6 * nt + 14, seed);
        for (SkyModel.Chest c : sm.chests) {
            MapModel.IslandType type = c.table().equals("mid") ? MapModel.IslandType.MID
                    : c.table().equals("spawn") ? MapModel.IslandType.SPAWN
                    : c.table().startsWith("cave") ? MapModel.IslandType.CAVE
                    : c.table().startsWith("dungeon") ? MapModel.IslandType.DUNGEON
                    : c.table().startsWith("treasure") ? MapModel.IslandType.TREASURE
                    : c.table().startsWith("enchanting") ? MapModel.IslandType.ENCHANTING
                    : c.table().startsWith("magic") ? MapModel.IslandType.MAGIC : MapModel.IslandType.OTHER;
            int wedge = c.area().startsWith("spawn:") ? Integer.parseInt(c.area().substring(6)) : -1;
            m.chests.add(new MapModel.ChestSpot(c.x(), c.y(), c.z(), type, wedge, c.table()));
        }
        // centre = top of the mid island column (spectator overview, end-of-game teleport)
        int top = 0;
        for (int y = sm.maxY; y >= sm.minY; y--) if (sm.blocks.get(0, y, 0) != null) { top = y; break; }
        if (sm.notes.containsKey("centre.y")) top = Integer.parseInt(sm.notes.get("centre.y"));   // Blizzard: open courtyard
        m.castleX = 0;
        m.castleZ = 0;
        m.castleY = top;
        m.castleRadius = sm.midRadius;
        m.arenaRadius = sm.midRadius;
        m.mapRadius = sm.mapRadius;
        m.minY = sm.minY;
        m.maxY = sm.maxY;
        m.rings = new MapModel.Rings(sm.midRadius, sm.spawnRadius, sm.mapRadius);
        m.notes.putAll(sm.notes);
        m.notes.put("layout", layout == null ? "islands" : layout.toLowerCase(java.util.Locale.ROOT));
        m.notes.put("gen.ms", String.valueOf(genMs));
        return m;
    }

    private static final String[] NOT_FLOOR = {"water", "bubble_column", "soul_sand", "lava", "leaves", "glass", "pane", "fence", "_wall", "slab", "stairs",
            "carpet", "door", "button", "pressure_plate", "torch", "lantern", "seagrass", "coral", "kelp", "flower", "bush",
            "rail", "ladder", "vine", "chain", "iron_bars", "sign", "barrel", "chest", "campfire", "sapling", "short_grass",
            "tall_grass", "fern", "snow[", "head", "skull", "pot", "candle", "banner", "scaffolding", "cobweb", "bars", "rod"};

    /**
     * owner 2026-12-01: barrels vanish once looted, so Coral and Metro (27 barrels for 10 teams) get extra "outer" barrels
     * up to {@code target}: on open floor with 2 free blocks above, at least 9 blocks from any other barrel and 12 from
     * a team spawn, picked with the map seed.
     */
    static void extraBarrels(SkyModel sm, int target, long seed) {
        int need = target - sm.chests.size();
        if (need <= 0) return;
        java.util.List<int[]> cand = new java.util.ArrayList<>();
        sm.blocks.forEach((x, y, z, b) -> {
            for (String n : NOT_FLOOR) if (b.contains(n)) return;
            if (sm.blocks.get(x, y + 1, z) != null || sm.blocks.get(x, y + 2, z) != null) return;
            // a little floor around it (not a 1-block pillar top)
            int around = 0;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (sm.blocks.get(x + dx, y, z + dz) != null) around++;
            if (around < 7) return;
            // owner 2026-12-11: mid already has plenty - extras go out on the map, not in the centre
            if ((double) x * x + (double) z * z < (double) sm.midRadius * sm.midRadius) return;
            cand.add(new int[]{x, y + 1, z});
        });
        java.util.Collections.shuffle(cand, new java.util.Random(seed ^ 0x5B4A11L));
        // owner 2026-12-11 ("niche locations ... the top of certain places, small islands"): the highest quarter of the
        // candidate spots (rooftops, tower tops, raised islands) is tried first for about a third of the extras
        if (!cand.isEmpty()) {
            int[] ys = cand.stream().mapToInt(c -> c[1]).sorted().toArray();
            int hiY = ys[(int) (ys.length * 0.75)];
            int hiWant = need / 3;
            java.util.List<int[]> hi = new java.util.ArrayList<>(), rest = new java.util.ArrayList<>();
            for (int[] c : cand) (c[1] >= hiY && hi.size() < hiWant * 4 ? hi : rest).add(c);
            cand.clear();
            cand.addAll(hi);
            cand.addAll(rest);
        }
        java.util.List<int[]> taken = new java.util.ArrayList<>();
        for (SkyModel.Chest c : sm.chests) taken.add(new int[]{c.x(), c.y(), c.z()});
        for (int[] c : cand) {
            if (need <= 0) break;
            boolean ok = true;
            for (SkyModel.Spawn sp : sm.spawns) {
                double dx = sp.x() - c[0], dz = sp.z() - c[2];
                if (dx * dx + dz * dz < 144) { ok = false; break; }
            }
            if (!ok) continue;
            for (int[] t : taken) {
                int dx = t[0] - c[0], dy = t[1] - c[1], dz = t[2] - c[2];
                if (dx * dx + dy * dy + dz * dz < 81) { ok = false; break; }
            }
            if (!ok) continue;
            taken.add(c);
            sm.chests.add(new SkyModel.Chest(c[0], c[1], c[2], "outer", "outer"));
            need--;
        }
    }
}
