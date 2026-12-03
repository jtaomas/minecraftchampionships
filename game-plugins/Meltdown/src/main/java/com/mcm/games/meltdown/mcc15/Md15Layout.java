package com.mcm.games.meltdown.mcc15;

import com.mcm.games.meltdown.mcc15.Md15Map.Box;
import com.mcm.games.meltdown.mcc15.Md15Map.CapturePoint;
import com.mcm.games.meltdown.mcc15.Md15Map.DoorDef;
import com.mcm.games.meltdown.mcc15.Md15Map.DoorKind;
import com.mcm.games.meltdown.mcc15.Md15Map.Spawn;
import com.mcm.games.meltdown.mcc15.Md15Map.Spawner;
import com.mcm.games.meltdown.mcc15.Md15Map.ZoneDef;
import org.bukkit.entity.EntityType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One playable Meltdown map: zones, doors, entrances, capture points, the core, the melt schedule defaults, the
 * Facility Map geometry. Two layouts exist: the converted 15th-anniversary {@link #facility()} (8 rooms round an
 * atrium, template world copied per game) and the code-built MCC {@link #laboratory} (31 rooms, world
 * {@code mcc_meltdown_lab}, built by {@link Md15LabBuild}).
 */
final class Md15Layout {
    String id, title, mapKey;
    /** True: the game plays in a persistent built world restored by the journal; false: template copied to a run world. */
    boolean persistent;
    List<ZoneDef> zones = new ArrayList<>();
    List<String> drawOrder = new ArrayList<>();
    List<DoorDef> doors = new ArrayList<>();
    List<Spawn> spawns = new ArrayList<>();
    List<String> spawnOrder = new ArrayList<>();
    List<CapturePoint> capturePoints = new ArrayList<>();
    CapturePoint coreStack;
    /** Light-blue inner shell around the core stack (perimeter + roof at y2). */
    Box coreShell;
    /** Facility only: the purple display case (removed at the core-doors event) and its inside (cleared at setup). */
    Box coreCase, coreInterior;
    /** Zones locked until the inner-ring event (the CORE zone is locked until the core-doors event). */
    Set<String> innerZones = new LinkedHashSet<>();
    double ovX, ovY, ovZ;
    float ovYaw, ovPitch;
    Box arena;
    /** Facility Map: canvas pixel (0,0) = world (mapOriginX, mapOriginZ); mapScale blocks per pixel. */
    int mapOriginX, mapOriginZ, mapScale = 1;
    /** Feet below this y = fell into the lava. */
    int deathY = 58;
    /** Facility: glass cages round the spawns; laboratory: the entrance doors hold the teams. */
    boolean cages = true;
    /** Grid look on the Facility Map (laboratory): blue capture rooms, door connectors, entrance stubs. */
    boolean gridMap;
    List<Md15Meltdown.Wave> defaultWaves = new ArrayList<>();
    Map<String, Integer> defaultCrates = new LinkedHashMap<>();
    /** Designed crate spots per zone (absolute x, y, z); empty = scan the floors. */
    Map<String, List<int[]>> crateSpots = new HashMap<>();
    /** Known warning-lamp positions per zone; null = scan the zone boxes. */
    Map<String, List<int[]>> lamps;
    Map<String, Box> drawBoxes = new HashMap<>();
    List<Box> stubs = new ArrayList<>();
    Set<String> captureZones = new LinkedHashSet<>();
    /** Zone type per id for the laboratory (SPAWN, OUTER, INNER, CAPTURE, ARM, CORE). */
    Map<String, String> zoneType = new HashMap<>();
    List<List<Spawner>> spawners = List.of();
    List<List<EntityType>> mobs = List.of();

    ZoneDef zoneDef(String id) {
        for (ZoneDef z : zones) if (z.id().equals(id)) return z;
        return null;
    }

    Spawn spawn(String id) {
        for (Spawn s : spawns) if (s.id().equals(id)) return s;
        return null;
    }

    Box drawBox(String zone) {
        Box b = drawBoxes.get(zone);
        if (b != null) return b;
        ZoneDef z = zoneDef(zone);
        return z == null ? null : z.box();
    }

    /** Index of the zone owning a block (first box that contains it), or -1. */
    int ownerIndex(int x, int y, int z) {
        for (int i = 0; i < zones.size(); i++) if (zones.get(i).box().contains(x, y, z)) return i;
        return -1;
    }

    boolean inAnyDoor(int x, int y, int z) {
        for (DoorDef d : doors) if (d.box().contains(x, y, z)) return true;
        return false;
    }

    boolean inCoreCase(int x, int y, int z) { return coreCase != null && coreCase.contains(x, y, z); }

    // ================================================================== the facility

    static Md15Layout facility() {
        Md15Layout l = new Md15Layout();
        l.id = "facility";
        l.title = "MCC x Minecraft Facility";
        l.mapKey = "mcc15_facility";
        l.persistent = false;
        l.zones = Md15Map.ZONES;
        l.drawOrder = Md15Map.DRAW_ORDER;
        l.doors = Md15Map.DOORS;
        l.spawns = Md15Map.SPAWNS;
        l.spawnOrder = Md15Map.SPAWN_ORDER;
        l.capturePoints = Md15Map.CAPTURE_POINTS;
        l.coreStack = Md15Map.CORE_STACK;
        l.coreShell = Md15Map.CORE_SHELL;
        l.coreCase = Md15Map.CORE_CASE;
        l.coreInterior = Md15Map.CORE_INTERIOR;
        l.innerZones.add("A_E");
        l.innerZones.add("A_W");
        l.ovX = Md15Map.OVERVIEW_X; l.ovY = Md15Map.OVERVIEW_Y; l.ovZ = Md15Map.OVERVIEW_Z;
        l.ovYaw = Md15Map.OVERVIEW_YAW; l.ovPitch = Md15Map.OVERVIEW_PITCH;
        l.arena = Md15Map.ARENA;
        l.mapOriginX = Md15Map.MAP_ORIGIN_X;
        l.mapOriginZ = Md15Map.MAP_ORIGIN_Z;
        l.mapScale = 1;
        l.deathY = 58;
        l.cages = true;
        l.gridMap = false;
        l.defaultWaves.add(new Md15Meltdown.Wave(30, List.of("R1", "R5", "R7", "R0"), 0));
        l.defaultWaves.add(new Md15Meltdown.Wave(80, List.of("R2", "R3", "R4", "R6"), 0));
        l.defaultWaves.add(new Md15Meltdown.Wave(165, List.of("A_E"), 0));
        l.defaultWaves.add(new Md15Meltdown.Wave(205, List.of("A_W"), 0));
        l.defaultWaves.add(new Md15Meltdown.Wave(250, List.of("CORE"), 300));
        for (String z : List.of("R1", "R2", "R3", "R4", "R5", "R6", "R7", "A_E", "A_W")) l.defaultCrates.put(z, 6);
        l.defaultCrates.put("R0", 3);
        l.captureZones.add("A_E");
        l.captureZones.add("A_W");
        l.spawners = Md15Map.SPAWNERS;
        l.mobs = Md15Map.MOBS;
        return l;
    }

    // ================================================================== the laboratory

    /** Default scattered coin crates per laboratory room type (MCC: a few per room; the stacks come on top). */
    static final Map<String, Integer> LAB_CRATES = Map.of("SPAWN", 3, "OUTER", 4, "INNER", 5, "CAPTURE", 4, "ARM", 5, "CORE", 0);

    static Md15Layout laboratory(Md15LabGen g, String world) {
        Md15Layout l = new Md15Layout();
        l.id = "laboratory";
        l.title = "MCC Laboratory";
        l.mapKey = "mcc_laboratory";
        l.persistent = true;
        l.lamps = new HashMap<>();
        for (Md15LabGen.Room rm : g.rooms.values()) {
            int[] b = rm.box, d = rm.draw;
            l.zones.add(new ZoneDef(rm.id, rm.name, Box.of(b[0], b[1], b[2], b[3], b[4], b[5]), false));
            l.drawBoxes.put(rm.id, Box.of(d[0], d[1], d[2], d[3], d[4], d[5]));
            l.drawOrder.add(rm.id);
            l.zoneType.put(rm.id, rm.type.name());
            l.crateSpots.put(rm.id, new ArrayList<>(rm.crates));
            l.defaultCrates.put(rm.id, LAB_CRATES.getOrDefault(rm.type.name(), 4));
            if (rm.type == Md15LabGen.Type.ARM) l.innerZones.add(rm.id);
            if (rm.type == Md15LabGen.Type.CAPTURE || rm.type == Md15LabGen.Type.CORE) l.captureZones.add(rm.id);
            List<int[]> lamps = new ArrayList<>();
            for (int x = b[0]; x <= b[3]; x++)
                for (int z = b[2]; z <= b[5]; z++)
                    for (int y = b[1]; y <= b[4]; y++)
                        if (g.get(x, y, z).equals("minecraft:redstone_lamp")) lamps.add(new int[]{x, y, z});
            l.lamps.put(rm.id, lamps);
        }
        for (Md15LabGen.Door d : g.doors) {
            int[] b = d.box;
            DoorKind k = switch (d.kind) { case "LOCKED" -> DoorKind.LOCKED; case "CORE" -> DoorKind.CORE; default -> DoorKind.RING; };
            l.doors.add(new DoorDef(d.id, Box.of(b[0], b[1], b[2], b[3], b[4], b[5]), d.a, d.b, k));
        }
        for (Md15LabGen.Spawn s : g.spawns) l.spawns.add(new Spawn(s.id(), s.zone(), s.x(), s.y(), s.z()));
        l.spawnOrder.addAll(g.spawnOrder);
        for (Md15LabGen.Cp c : g.capturePoints) l.capturePoints.add(new CapturePoint(c.id(), c.x(), c.y(), c.z(), c.zone()));
        l.coreStack = new CapturePoint("CORE", g.core.x(), g.core.y(), g.core.z(), "CORE");
        int[] cs = g.coreShell;
        l.coreShell = Box.of(cs[0], cs[1], cs[2], cs[3], cs[4], cs[5]);
        for (int[] s : g.stubs) l.stubs.add(Box.of(s[0], Md15LabGen.FLOOR, s[1], s[2], Md15LabGen.FLOOR, s[3]));
        double c = g.core.x() + 0.5;        // the middle of the (wide) core = the middle of the lab
        l.ovX = c; l.ovY = 125; l.ovZ = g.core.z() + 0.5; l.ovYaw = 0f; l.ovPitch = 90f;
        l.arena = Box.of(Md15LabGen.MIN_X - 10, 40, Md15LabGen.MIN_Z - 10, Md15LabGen.MAX_X + 10, 150, Md15LabGen.MAX_Z + 10);
        l.mapScale = 2;
        l.mapOriginX = (int) Math.round(c) - 128;
        l.mapOriginZ = (int) Math.round(l.ovZ) - 128;
        l.deathY = Md15LabGen.LAVA_LO - 1;
        l.cages = false;
        l.gridMap = true;
        l.defaultWaves.addAll(labWaves(g));
        return l;
    }

    /**
     * Laboratory melt waves (outside in, notes.md section 3 / frames rules_000113, 000322, 000325): the 6 tip spawn
     * rooms, the 4 corner spawn rooms, the outer ring, the inner ring, the capture rooms, the plus arms, the core.
     */
    static List<Md15Meltdown.Wave> labWaves(Md15LabGen g) {
        List<String> tips = new ArrayList<>(), corners = new ArrayList<>(), outer = new ArrayList<>(), inner = new ArrayList<>(),
                capture = new ArrayList<>(), arms = new ArrayList<>();
        for (Md15LabGen.Room rm : g.rooms.values()) {
            switch (rm.type) {
                case SPAWN -> (rm.c == 0 || rm.c == 3 || rm.c == 6 ? tips : corners).add(rm.id);
                case OUTER -> outer.add(rm.id);
                case INNER -> inner.add(rm.id);
                case CAPTURE -> capture.add(rm.id);
                case ARM -> arms.add(rm.id);
                default -> { }
            }
        }
        List<Md15Meltdown.Wave> w = new ArrayList<>();
        w.add(new Md15Meltdown.Wave(30, tips, 0));
        w.add(new Md15Meltdown.Wave(60, corners, 0));
        w.add(new Md15Meltdown.Wave(95, outer, 0));
        w.add(new Md15Meltdown.Wave(130, inner, 0));
        w.add(new Md15Meltdown.Wave(165, capture, 0));
        w.add(new Md15Meltdown.Wave(205, arms, 0));
        w.add(new Md15Meltdown.Wave(250, List.of("CORE"), 300));
        return w;
    }
}
