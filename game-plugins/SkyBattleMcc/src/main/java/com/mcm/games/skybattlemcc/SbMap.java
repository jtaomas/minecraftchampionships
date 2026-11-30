package com.mcm.games.skybattlemcc;

import com.mcm.games.skybattle.SkyModel;
import com.mcm.games.skybattle.map.BlizzardMap;
import com.mcm.games.skybattle.map.SkyBattleMap;

/**
 * Bridge to the Sky Battle generator (McmSkyBattle plugin, pure Java): generates a {@link SkyModel} and wraps it in the
 * {@link MapModel} contract the game engine uses. Team i of the Sky Battle map is wedge i.
 *
 * <p>Layouts ({@code map.layout} in config.yml): {@code islands} = the procedural island generator (default),
 * {@code blizzard} = recreation of the MCC Sky Battle map Blizzard ({@link BlizzardMap}; map by Noxcrew / Minecraft
 * Championship, recreated with Noxcrew's public permission, see game-plugins/SkyBattle/BLIZZARD_BUILD.md).
 */
final class SbMap {
    private SbMap() {}

    static MapModel generate(int teams, long seed) { return generate(teams, seed, "islands"); }

    static MapModel generate(int teams, long seed, String layout) {
        long t0 = System.nanoTime();
        boolean blizzard = "blizzard".equalsIgnoreCase(layout);
        SkyModel sm = blizzard ? BlizzardMap.generate(Math.max(2, teams), seed) : SkyBattleMap.generate(Math.max(2, teams), seed);
        long genMs = (System.nanoTime() - t0) / 1_000_000L;
        MapModel m = new MapModel(sm.teams, seed);
        m.sky = sm;
        sm.blocks.forEach(m.blocks::set);
        for (SkyModel.Spawn s : sm.spawns) m.spawns.add(new MapModel.Spawn(s.team(), s.x(), s.y(), s.z(), s.yaw()));
        for (SkyModel.TeamMarker t : sm.teamMarkers) m.teamMarkers.add(new MapModel.TeamMarker(t.x(), t.y(), t.z(), t.team(), t.suffix()));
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
        m.notes.put("gen.ms", String.valueOf(genMs));
        return m;
    }
}
