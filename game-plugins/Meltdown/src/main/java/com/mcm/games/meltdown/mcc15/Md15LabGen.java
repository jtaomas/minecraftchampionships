package com.mcm.games.meltdown.mcc15;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java generator of the MCC Meltdown "Laboratory" map (no Bukkit imports): 31 rooms in a 7x7 diamond (rows of
 * 1,5,7,5,7,5,1), 10 spawn rooms with team entrances, 4 capture rooms on the inner corners, the locked plus (4 arms and
 * the core) and doorways between grid neighbours framed by orange beams, everything over a lava sea.
 * Used by the plugin ({@link Md15LabBuild} pastes it into the void world {@code mcc_meltdown_lab}) and by the offline
 * preview tool {@code game-plugins/Meltdown/tools/LabPreview.java}. Layout notes: research/mcc_archive/meltdown/notes.md
 * section 3, images/wiki_MD-Layout.png, frames rules_000113 (map), rules_000116 (door beams), rules_000122 (core),
 * rules_000125 (capture room), rules_000337 / mcc26_015505 (spawn rooms). Build log: game-plugins/Meltdown/LAB_BUILD.md.
 *
 * <p>Grid cell (r, c): row r = z (0 north), column c = x. A room's outer box is {@link #S} square (walls on the edge) at
 * {@link #originX}/{@link #originZ}; rooms are 3 blocks apart and joined by 3x3 doorways through the gap. The centre column
 * and row are {@link #B} = 45 wide, so the Central Core is a 45x45 hall, 30 blocks tall (MCC's core is a big multi-storey
 * atrium: frames 015838 / 015840 / 015844, wiki Meltdown-Website.png, rules_000331), and the other rooms of that column/row
 * are 45 x 33 halls (rebuild T2.2, owner 2026-12-15).
 */
public final class Md15LabGen {
    /** Bump after any geometry change: the plugin then deletes and rebuilds the lab world. */
    public static final int VERSION = 8;   // owner 2026-12-18: 8 = no trap pockets (store decks to the wall, walk check + plugs), connected fences, props on full tops, crates never over stairs; owner 2026-12-15: 7 = room audit 2 (wider core balcony, MCC props per ROOM_AUDIT_2.md); 6 = rebuilt rooms with connected panes and bars; 4 = short (~5-block) tunnels; 5 = MCC shell (two-storey walls, 3x3 doors, brick floor)

    public static final int P = 36, S = 33, IN = 31;   // owner 2026-12-15: map ~15% bigger (was 32/29/27); templates drawn on 29 are centred (T.o)
    public static final int BASIN = 58, LAVA_LO = 59, LAVA_HI = 60, ZONE_Y1 = 61, FLOOR = 63, WALK = 64, DOOR_TOP = 66, ROOF = 82;   // owner 2026-12-15: rooms 18 clear (MCC 16-20), doors 3 high
    /**
     * Width of the centre row and column (owner 2026-12-15, rebuild T2.2): every column-3 room is {@code B} wide in x, every
     * row-3 room {@code B} deep in z, so the core is a {@code CS} = 45 square ({@code CORE_ROOF} high) like MCC's 43-45 and its
     * four wings are 45 x 33 halls; the outer rows/columns move out so every gap stays 3 (5-block tunnels).
     */
    public static final int B = 45, CS = B, CORE_ROOF = 93;
    public static final int MIN_X = -16, MAX_X = 6 * P + (B - S) + S - 1 + 20, MIN_Y = 58, MAX_Y = CORE_ROOF + 2, MIN_Z = -16, MAX_Z = MAX_X;
    private static final int SX = MAX_X - MIN_X + 1, SY = MAX_Y - MIN_Y + 1, SZ = MAX_Z - MIN_Z + 1;
    /** Door width/height and the start offset of a centred door along a wall. */
    public static final int DW = 3, DH = 3;   // owner 2026-12-15: MCC doors are 3x3 (rebuild_refs/door)

    public enum Type { SPAWN, CAPTURE, CORE, ARM, INNER, OUTER }

    public enum Tpl { SPAWN, CAPTURE, CORE, ARM, CHEM, SERVER, TANK, STORE, GEN, BIO }

    /** Sides: 0 north (-z), 1 east (+x), 2 south (+z), 3 west (-x). */
    public static final int N = 0, E = 1, SO = 2, W = 3;

    public static final class Room {
        public final String id;
        public String name;
        public final int r, c, x0, z0;
        /** Outer width in x and depth in z (S, or B in the centre column/row) and roof height. */
        public final int sizeX, sizeZ, roof;
        public final Type type;
        public Tpl tpl;
        public int rot;
        /** Zone box (ownership/melting): x1 y1 z1 x2 y2 z2, includes the entrance stub of a spawn room. */
        public int[] box;
        /** The room itself (for the Facility Map). */
        public int[] draw;
        /** Door start offsets per side (world-local, 0..28 along the wall). */
        @SuppressWarnings("unchecked")
        public final List<Integer>[] doors = new List[]{new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>()};
        public int entranceSide = -1;
        /** Designed coin crate spots (absolute x, y, z of the crate block). */
        public final List<int[]> crates = new ArrayList<>();
        /** Template crate spots dropped because they fell into a door lane (template-space x, z). */
        public final List<int[]> droppedCrates = new ArrayList<>();
        /** Length of the wall on a side (x for N/S walls, z for W/E walls). */
        public int len(int side) { return side == N || side == SO ? sizeX : sizeZ; }
        /** Start offset of a door centred on a side's wall (the team entrance). */
        public int centreDoor(int side) { return (len(side) - DW) / 2; }
        Room(String id, int r, int c, Type type) {
            this.id = id; this.r = r; this.c = c; this.type = type;
            this.x0 = originX(r, c); this.z0 = originZ(r, c);
            this.sizeX = span(c);
            this.sizeZ = span(r);
            this.roof = type == Type.CORE ? CORE_ROOF : ROOF;
        }
    }

    public static final class Door {
        public final String id, a, b, kind;     // kind: RING (open at release), LOCKED (inner ring), CORE (core doors)
        public final int[] box;
        /** True when the passage runs along z (the rooms are north/south of each other). */
        public final boolean ns;
        Door(String id, int[] box, String a, String b, String kind, boolean ns) { this.id = id; this.box = box; this.a = a; this.b = b; this.kind = kind; this.ns = ns; }
    }

    public record Spawn(String id, String zone, int x, int y, int z) {}

    public record Cp(String id, int x, int y, int z, String zone) {}

    // ------------------------------------------------------------------ output

    private final short[] data = new short[SX * SY * SZ];
    private final List<String> palette = new ArrayList<>();
    private final Map<String, Short> index = new HashMap<>();
    public final Map<String, Room> rooms = new LinkedHashMap<>();
    public final List<Door> doors = new ArrayList<>();
    public final List<Spawn> spawns = new ArrayList<>();
    public final List<String> spawnOrder = new ArrayList<>();
    public final List<Cp> capturePoints = new ArrayList<>();
    public Cp core;
    /** Light-blue glass shell around the core stack (x1 y1 z1 x2 y2 z2). */
    public int[] coreShell;
    /** Team entrance stubs (x1 z1 x2 z2) for the Facility Map. */
    public final List<int[]> stubs = new ArrayList<>();
    /** Cells {@link #plugTraps} filled (x, y, z), for the audit. */
    public final List<int[]> plugged = new ArrayList<>();

    private Md15LabGen() {
        palette.add("minecraft:air");
        index.put("minecraft:air", (short) 0);
    }

    public static boolean exists(int r, int c) {
        if (r < 0 || r > 6 || c < 0 || c > 6) return false;
        return switch (r) {
            case 0, 6 -> c == 3;
            case 2, 4 -> true;
            default -> c >= 1 && c <= 5;
        };
    }

    /**
     * West wall x of room (r, c). owner 2026-12-15: every connector tunnel is MCC's ~5 blocks (wall, 3-block gap, wall; image
     * meltdown_refs/minimap_melting_door_siren). The whole centre column/row is 45 wide and the outer ones move out, so every
     * gap is 3 and neighbours line up; doorways are centred on the shared wall span (see {@link #plan}).
     */
    public static int originX(int r, int c) { return start(c); }

    public static int originZ(int r, int c) { return start(r); }

    /** Start of grid line i (a column in x or a row in z): S-wide lines 3 apart, line 3 is B wide (rebuild T2.2). */
    public static int start(int i) { return i * P + (i > 3 ? B - S : 0); }

    /** Width of grid line i. */
    public static int span(int i) { return i == 3 ? B : S; }

    public static String id(int r, int c) { return r == 3 && c == 3 ? "CORE" : "L" + r + c; }

    static Type typeOf(int r, int c) {
        if (r == 3 && c == 3) return Type.CORE;
        int d = Math.abs(r - 3) + Math.abs(c - 3);
        if (d == 1) return Type.ARM;
        if (Math.abs(r - 3) == 1 && Math.abs(c - 3) == 1) return Type.CAPTURE;
        if (SPAWN_SIDE.containsKey(r * 10 + c)) return Type.SPAWN;
        return d == 2 ? Type.INNER : Type.OUTER;
    }

    /** Spawn cells and the side of their team entrance (as drawn on the MCC Facility Map, frame rules_000113). */
    static final Map<Integer, Integer> SPAWN_SIDE = Map.of(3, N, 63, SO, 20, W, 40, W, 26, E, 46, E, 11, W, 15, E, 51, W, 55, SO);

    /** Outer and inner ring rooms: template + rotation (two of each, turned so neighbours look different). */
    private static final Map<Integer, Object[]> RING = Map.ofEntries(
            Map.entry(12, new Object[]{Tpl.CHEM, 0}), Map.entry(14, new Object[]{Tpl.SERVER, 0}),
            Map.entry(21, new Object[]{Tpl.TANK, 0}), Map.entry(25, new Object[]{Tpl.STORE, 0}),
            Map.entry(41, new Object[]{Tpl.GEN, 0}), Map.entry(45, new Object[]{Tpl.BIO, 0}),
            Map.entry(52, new Object[]{Tpl.SERVER, 2}), Map.entry(54, new Object[]{Tpl.CHEM, 2}),   // chem and server: template north = the doorless outer wall
            Map.entry(13, new Object[]{Tpl.TANK, 0}), Map.entry(31, new Object[]{Tpl.BIO, 0}),
            Map.entry(35, new Object[]{Tpl.GEN, 0}), Map.entry(53, new Object[]{Tpl.STORE, 0}));

    // ================================================================== generation

    public static Md15LabGen generate() {
        Md15LabGen g = new Md15LabGen();
        g.plan();
        g.lavaSea();
        for (Room rm : g.rooms.values()) g.shell(rm);
        for (Room rm : g.rooms.values()) g.interior(rm);
        for (Door d : g.doors) g.doorway(d);
        g.markers();
        g.supportDecor();
        g.plugTraps();
        g.connectPanes();
        return g;
    }

    /**
     * Owner 2026-12-18 ("brewing stand floating"): small props (brewing stands, pots, candles, carpets, lanterns...) need a
     * full top under them. A bottom slab under one becomes a double slab of the same stone; nothing under one removes it.
     */
    void supportDecor() {
        for (int x = MIN_X; x <= MAX_X; x++)
            for (int z = MIN_Z; z <= MAX_Z; z++)
                for (int y = MIN_Y + 1; y <= MAX_Y; y++) {
                    if (air(x, y, z) || !needsSupport(get(x, y, z))) continue;
                    String below = get(x, y - 1, z);
                    if (below.contains("_slab[") && below.contains("type=bottom")) set(x, y - 1, z, below.replace("type=bottom", "type=double"));
                    else if (Md15LabWalk.shapeOf(below) == null) set(x, y, z, "air");
                }
    }

    static boolean needsSupport(String st) {
        String b = st.contains("[") ? st.substring(0, st.indexOf('[')) : st;
        b = b.startsWith("minecraft:") ? b.substring(10) : b;
        if (b.equals("lantern") || b.equals("soul_lantern")) return !st.contains("hanging=true");
        return b.equals("brewing_stand") || b.equals("flower_pot") || b.startsWith("potted_") || b.endsWith("candle")
                || b.endsWith("carpet") || b.endsWith("pressure_plate") || b.equals("torch") || b.equals("soul_torch")
                || b.endsWith("rail") || b.equals("azalea") || b.equals("flowering_azalea") || b.endsWith("_sapling")
                || b.equals("cactus") || b.equals("lightning_rod") || b.equals("end_rod") || b.endsWith("_skull") || b.endsWith("_head");
    }

    /**
     * Owner 2026-12-18 ("u can't leave" x3): small pockets a player can fall or walk into but not get out of (1-wide slots
     * between props, girders and walls) are filled up to a height from which the next ledge can be jumped to, with the
     * neighbouring wall's block. Big traps are design errors and are left for {@code Md15LabWalkTest} to report.
     */
    void plugTraps() {
        for (int round = 0; round < 8; round++) if (Md15LabWalk.plug(this, 40) == 0) return;
    }

    /**
     * Owner 2026-12-15: glass panes and iron bars were written without connection properties, so every one stood alone as
     * a post. Last pass: each pane / bars gets north/east/south/west set like the game would (towards other panes, bars,
     * walls and full blocks).
     */
    void connectPanes() {
        boolean[] pane = new boolean[palette.size()];
        for (int i = 0; i < palette.size(); i++) pane[i] = isPane(palette.get(i)) || isFence(palette.get(i)) || isWall(palette.get(i));
        int[][] dir = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};   // north, east, south, west
        String[] name = {"north", "east", "south", "west"};
        for (int x = MIN_X; x <= MAX_X; x++)
            for (int z = MIN_Z; z <= MAX_Z; z++)
                for (int y = MIN_Y; y <= MAX_Y; y++) {
                    int i = data[idx(x, y, z)];
                    if (i == 0 || i >= pane.length || !pane[i]) continue;
                    String st = palette.get(i);
                    int b = st.indexOf('[');
                    String base = b < 0 ? st : st.substring(0, b);
                    StringBuilder sb = new StringBuilder(base).append('[');
                    if (isFence(st)) {
                        // owner 2026-12-18 ("fences still are not connected"): fences join fences of their kind and full blocks
                        for (int k = 0; k < 4; k++)
                            sb.append(name[k]).append('=').append(fenceConnects(base, get(x + dir[k][0], y, z + dir[k][1]))).append(',');
                    } else if (isWall(st)) {
                        for (int k = 0; k < 4; k++)
                            sb.append(name[k]).append('=').append(connects(get(x + dir[k][0], y, z + dir[k][1])) ? "low" : "none").append(',');
                        sb.append("up=true,");
                    } else
                        for (int k = 0; k < 4; k++)
                            sb.append(name[k]).append('=').append(connects(get(x + dir[k][0], y, z + dir[k][1]))).append(',');
                    set(x, y, z, sb.append("waterlogged=false]").toString());
                }
    }

    static boolean isFence(String st) {
        String b = st.contains("[") ? st.substring(0, st.indexOf('[')) : st;
        return b.endsWith("_fence");
    }

    static boolean isWall(String st) {
        String b = st.contains("[") ? st.substring(0, st.indexOf('[')) : st;
        return b.endsWith("_wall") && !b.endsWith("_wall_sign") && !b.endsWith("_wall_banner") && !b.endsWith("_wall_torch")
                && !b.endsWith("_wall_head") && !b.endsWith("_wall_skull") && !b.endsWith("_wall_fan");
    }

    /** Would a fence of {@code base} connect to this neighbour: wooden fences join each other, nether brick only its own; full blocks; gates. */
    static boolean fenceConnects(String base, String st) {
        String b = st.contains("[") ? st.substring(0, st.indexOf('[')) : st;
        if (isFence(b)) return b.equals("minecraft:nether_brick_fence") == base.equals("minecraft:nether_brick_fence");
        if (b.endsWith("_fence_gate")) return true;
        if (isPane(b) || isWall(b) || b.endsWith("_leaves")) return false;
        return connects(st);
    }

    private static boolean isPane(String st) {
        String b = st.contains("[") ? st.substring(0, st.indexOf('[')) : st;
        return b.endsWith("_pane") || b.endsWith("glass_pane") || b.equals("minecraft:iron_bars");
    }

    /** Would a pane connect to this neighbour: panes, bars, walls and full solid blocks. */
    static boolean connects(String st) {
        String b = st.contains("[") ? st.substring(0, st.indexOf('[')) : st;
        if (b.equals("minecraft:air") || b.equals("minecraft:light") || b.equals("minecraft:lava") || b.equals("minecraft:water")) return false;
        if (isPane(b) || b.endsWith("_wall")) return true;
        for (String part : new String[]{"stairs", "_slab", "carpet", "_door", "trapdoor", "button", "torch", "lantern", "chain",
                "sapling", "rail", "sign", "banner", "fence", "pressure_plate", "lever", "daylight_detector", "_bed", "flower_pot",
                "potted_", "candle", "_head", "skull", "snow", "rod", "ladder", "scaffolding", "hopper", "cauldron", "anvil",
                "grindstone", "chest", "lectern", "campfire", "bell", "dripleaf", "fern", "vine", "coral"})
            if (b.contains(part)) return false;
        if (b.equals("minecraft:azalea") || b.equals("minecraft:flowering_azalea") || b.equals("minecraft:short_grass")
                || b.equals("minecraft:tall_grass") || b.endsWith("_flower") || b.endsWith("tulip") || b.equals("minecraft:poppy")
                || b.equals("minecraft:dandelion")) return false;
        return true;
    }

    /** Rooms, door spans, doors, spawns, capture points. */
    private void plan() {
        for (int r = 0; r < 7; r++)
            for (int c = 0; c < 7; c++) {
                if (!exists(r, c)) continue;
                Room rm = new Room(id(r, c), r, c, typeOf(r, c));
                rm.draw = new int[]{rm.x0, ZONE_Y1, rm.z0, rm.x0 + rm.sizeX - 1, rm.roof, rm.z0 + rm.sizeZ - 1};
                rm.box = rm.draw.clone();
                rooms.put(rm.id, rm);
            }
        for (Room rm : rooms.values()) {
            switch (rm.type) {
                case CORE -> { rm.tpl = Tpl.CORE; rm.name = "Central Core"; }
                case ARM -> {
                    rm.tpl = Tpl.ARM;
                    rm.rot = 0;   // drawn on the whole hall, unrotated (Md15LabRooms.arm works in hall coordinates)
                    rm.name = compass(rm.r, rm.c) + " Reactor Wing";
                }
                case CAPTURE -> { rm.tpl = Tpl.CAPTURE; rm.name = compass(rm.r, rm.c) + " Capture Lab"; }
                case SPAWN -> {
                    rm.tpl = Tpl.SPAWN;
                    rm.entranceSide = SPAWN_SIDE.get(rm.r * 10 + rm.c);
                    rm.rot = 0;   // drawn on the whole room in entrance coordinates (Md15LabRooms.Frame)
                    rm.name = compass(rm.r, rm.c) + " Entrance Lab";
                }
                default -> {
                    Object[] t = RING.get(rm.r * 10 + rm.c);
                    rm.tpl = (Tpl) t[0];
                    rm.rot = (Integer) t[1];
                    rm.name = tplName(rm.tpl) + " " + compass(rm.r, rm.c);
                }
            }
        }
        // doors between grid neighbours (east and south of each room)
        for (Room a : rooms.values()) {
            for (int side : new int[]{E, SO}) {
                int br = a.r + (side == SO ? 1 : 0), bc = a.c + (side == E ? 1 : 0);
                if (!exists(br, bc)) continue;
                Room b = rooms.get(id(br, bc));
                // owner 2026-12-15: doorways sit in the middle of the wall span both rooms share (rooms of different rows can
                // be offset sideways since the tunnels were shortened); doors sit in the middle of the shared span
                int lo = side == E ? Math.max(a.z0, b.z0) : Math.max(a.x0, b.x0);
                int hi = side == E ? Math.min(a.z0 + a.sizeZ, b.z0 + b.sizeZ) - 1 : Math.min(a.x0 + a.sizeX, b.x0 + b.sizeX) - 1;
                List<Integer> spans = new ArrayList<>();
                // tip spawn rooms have one neighbour: two doorways into it (MCC 26: spawn rooms have 2 doors)
                if (tipSpawn(a) || tipSpawn(b)) { int mid = (hi - lo) / 2; spans.add(mid - 8); spans.add(mid + 4); } else spans.add((hi - lo) / 2 - DW / 2);
                String kind = "RING";
                boolean armA = a.type == Type.ARM, armB = b.type == Type.ARM;
                if ((a.type == Type.CORE && armB) || (b.type == Type.CORE && armA)) kind = "CORE";
                else if (armA || armB) kind = "LOCKED";
                for (int s : spans) {
                    int w0 = lo + s;
                    a.doors[side].add(w0 - (side == E ? a.z0 : a.x0));
                    b.doors[(side + 2) % 4].add(w0 - (side == E ? b.z0 : b.x0));
                    int[] box;
                    if (side == E) box = new int[]{a.x0 + a.sizeX - 1, WALK, w0, b.x0, DOOR_TOP, w0 + DW - 1};
                    else box = new int[]{w0, WALK, a.z0 + a.sizeZ - 1, w0 + DW - 1, DOOR_TOP, b.z0};
                    doors.add(new Door("D_" + a.id + "_" + b.id + (spans.size() > 1 ? (s < (hi - lo) / 2 ? "a" : "b") : ""), box, a.id, b.id, kind, side == SO));
                    // a long doorway (next to the wide centre column/row) belongs to the centre-line room's zone
                    int gap = side == E ? b.x0 - (a.x0 + a.sizeX) : b.z0 - (a.z0 + a.sizeZ);
                    if (gap > P - S) {
                        Room own = side == E ? (b.c == 3 ? b : a) : (b.r == 3 ? b : a);
                        if (side == E) { own.box[0] = Math.min(own.box[0], a.x0 + a.sizeX); own.box[3] = Math.max(own.box[3], b.x0 - 1); }
                        else { own.box[2] = Math.min(own.box[2], a.z0 + a.sizeZ); own.box[5] = Math.max(own.box[5], b.z0 - 1); }
                    }
                }
            }
        }
        // spawn entrances: a 9x7 stub outside the outer wall, door through the room wall
        for (Room rm : rooms.values()) {
            if (rm.type != Type.SPAWN) continue;
            int side = rm.entranceSide;
            rm.doors[side].add(rm.centreDoor(side));
            int[] st = stubBox(rm);
            stubs.add(new int[]{st[0], st[2], st[3], st[5]});
            rm.box = new int[]{Math.min(rm.box[0], st[0]), ZONE_Y1, Math.min(rm.box[2], st[2]), Math.max(rm.box[3], st[3]), ROOF, Math.max(rm.box[5], st[5])};
            int[] wall = wallPlane(rm, side, rm.centreDoor(side));
            doors.add(new Door("E_" + rm.id, wall, rm.id, rm.id, "RING", side == N || side == SO));
            int[] feet = stubCentre(rm);
            spawns.add(new Spawn("S" + rm.r + rm.c, rm.id, feet[0], WALK, feet[1]));
        }
        for (int[] rc : new int[][]{{0, 3}, {6, 3}, {2, 6}, {4, 0}, {2, 0}, {4, 6}, {1, 1}, {5, 5}, {1, 5}, {5, 1}})
            spawnOrder.add("S" + rc[0] + rc[1]);
        String[] cpIds = {"CP_NW", "CP_NE", "CP_SW", "CP_SE"};
        int[][] cpCells = {{2, 2}, {2, 4}, {4, 2}, {4, 4}};
        for (int i = 0; i < 4; i++) {
            Room rm = rooms.get(id(cpCells[i][0], cpCells[i][1]));
            capturePoints.add(new Cp(cpIds[i], rm.x0 + rm.sizeX / 2, WALK, rm.z0 + rm.sizeZ / 2, rm.id));
        }
        Room cr = rooms.get("CORE");
        core = new Cp("CORE", cr.x0 + CS / 2, WALK + 1, cr.z0 + CS / 2, "CORE");
        coreShell = new int[]{core.x() - 2, core.y(), core.z() - 2, core.x() + 2, core.y() + 2, core.z() + 2};
    }

    private static boolean tipSpawn(Room rm) {
        return rm.type == Type.SPAWN && (rm.c == 3 || rm.c == 0 || rm.c == 6);
    }

    /** Rotation that turns template north (the entrance) to the given world side. */
    private static int rotFor(int side) {
        return switch (side) { case N -> 0; case E -> 1; case SO -> 2; default -> 3; };
    }

    private static String compass(int r, int c) {
        String ns = r < 3 ? "North" : r > 3 ? "South" : "";
        String ew = c < 3 ? "West" : c > 3 ? "East" : "";
        if (ns.isEmpty()) return ew;
        if (ew.isEmpty()) return ns;
        return ns + "-" + ew;
    }

    private static String tplName(Tpl t) {
        return switch (t) {
            case CHEM -> "Chemistry Lab"; case SERVER -> "Server Room"; case TANK -> "Tank Hall"; case STORE -> "Storage Bay";
            case GEN -> "Generator Room"; case BIO -> "Bio Lab"; default -> t.name();
        };
    }

    /** Stub box (x1 y1 z1 x2 y2 z2) outside the entrance wall: 9 wide, 7 deep, floor..roof y63..69. */
    private static int[] stubBox(Room rm) {
        int a = rm.x0, b = rm.z0, m = rm.len(rm.entranceSide) / 2;
        return switch (rm.entranceSide) {
            case N -> new int[]{a + m - 4, FLOOR, b - 7, a + m + 4, FLOOR + 6, b - 1};
            case SO -> new int[]{a + m - 4, FLOOR, b + rm.sizeZ, a + m + 4, FLOOR + 6, b + rm.sizeZ + 6};
            case W -> new int[]{a - 7, FLOOR, b + m - 4, a - 1, FLOOR + 6, b + m + 4};
            default -> new int[]{a + rm.sizeX, FLOOR, b + m - 4, a + rm.sizeX + 6, FLOOR + 6, b + m + 4};
        };
    }

    /** Feet x/z in the middle of the stub, 1 block from its back wall side. */
    private static int[] stubCentre(Room rm) {
        int a = rm.x0, b = rm.z0, m = rm.len(rm.entranceSide) / 2;
        return switch (rm.entranceSide) {
            case N -> new int[]{a + m, b - 3};
            case SO -> new int[]{a + m, b + rm.sizeZ + 2};
            case W -> new int[]{a - 3, b + m};
            default -> new int[]{a + rm.sizeX + 2, b + m};
        };
    }

    /** The 5x4 opening in a room wall (1 thick) at the given side and start offset. */
    private static int[] wallPlane(Room rm, int side, int s) {
        int a = rm.x0, b = rm.z0, nx = rm.sizeX, nz = rm.sizeZ;
        return switch (side) {
            case N -> new int[]{a + s, WALK, b, a + s + DW - 1, DOOR_TOP, b};
            case SO -> new int[]{a + s, WALK, b + nz - 1, a + s + DW - 1, DOOR_TOP, b + nz - 1};
            case W -> new int[]{a, WALK, b + s, a, DOOR_TOP, b + s + DW - 1};
            default -> new int[]{a + nx - 1, WALK, b + s, a + nx - 1, DOOR_TOP, b + s + DW - 1};
        };
    }

    // ================================================================== block store

    public void set(int x, int y, int z, String state) {
        if (x < MIN_X || x > MAX_X || y < MIN_Y || y > MAX_Y || z < MIN_Z || z > MAX_Z) return;
        String s = state.startsWith("minecraft:") ? state : "minecraft:" + state;
        Short i = index.get(s);
        if (i == null) {
            i = (short) palette.size();
            palette.add(s);
            index.put(s, i);
        }
        data[idx(x, y, z)] = i;
    }

    public String get(int x, int y, int z) {
        if (x < MIN_X || x > MAX_X || y < MIN_Y || y > MAX_Y || z < MIN_Z || z > MAX_Z) return "minecraft:air";
        return palette.get(data[idx(x, y, z)]);
    }

    public boolean air(int x, int y, int z) {
        if (x < MIN_X || x > MAX_X || y < MIN_Y || y > MAX_Y || z < MIN_Z || z > MAX_Z) return true;
        return data[idx(x, y, z)] == 0;
    }

    private static int idx(int x, int y, int z) { return ((x - MIN_X) * SZ + (z - MIN_Z)) * SY + (y - MIN_Y); }

    public List<String> palette() { return palette; }

    /** Palette index at (x, y, z) (0 = air). */
    public int raw(int x, int y, int z) { return data[idx(x, y, z)]; }

    public interface BlockVisitor { void accept(int x, int y, int z, String state); }

    /** Visits every non-air block, column by column (x, then z, then y). */
    public void forEach(BlockVisitor v) {
        for (int x = MIN_X; x <= MAX_X; x++)
            for (int z = MIN_Z; z <= MAX_Z; z++)
                for (int y = MIN_Y; y <= MAX_Y; y++) {
                    short i = data[idx(x, y, z)];
                    if (i != 0) v.accept(x, y, z, palette.get(i));
                }
    }

    public int count() {
        int n = 0;
        for (short s : data) if (s != 0) n++;
        return n;
    }

    private void fill(int x1, int y1, int z1, int x2, int y2, int z2, String s) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) set(x, y, z, s);
    }

    static int hash(int x, int y, int z) {
        int h = x * 73856093 ^ y * 19349663 ^ z * 83492791;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        return (h ^ h >>> 15) & 0x7fffffff;
    }

    // ================================================================== lava sea

    private void lavaSea() {
        Set<Long> cols = new HashSet<>();
        for (Room rm : rooms.values()) {
            for (int x = rm.x0 - 2; x <= rm.x0 + rm.sizeX + 1; x++)
                for (int z = rm.z0 - 2; z <= rm.z0 + rm.sizeZ + 1; z++) cols.add(col(x, z));
            if (rm.type == Type.SPAWN) {
                int[] st = stubBox(rm);
                for (int x = st[0] - 1; x <= st[3] + 1; x++)
                    for (int z = st[2] - 1; z <= st[5] + 1; z++) cols.add(col(x, z));
            }
        }
        // under the (long) doorways too
        for (Door d : doors)
            for (int x = d.box[0] - 3; x <= d.box[3] + 3; x++)
                for (int z = d.box[2] - 3; z <= d.box[5] + 3; z++) cols.add(col(x, z));
        for (long k : cols) {
            int x = (int) (k >> 32), z = (int) k;
            set(x, BASIN, z, "blackstone");
            set(x, LAVA_LO, z, "lava");
            set(x, LAVA_HI, z, "lava");
        }
        // retaining rim around the sea so the lava never has an open side
        for (long k : cols) {
            int x = (int) (k >> 32), z = (int) k;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                long n = col(x + d[0], z + d[1]);
                if (cols.contains(n)) continue;
                set(x + d[0], BASIN, z + d[1], "blackstone");
                set(x + d[0], LAVA_LO, z + d[1], "polished_blackstone");
                set(x + d[0], LAVA_HI, z + d[1], "polished_blackstone");
            }
        }
    }

    private static long col(int x, int z) { return ((long) x << 32) | (z & 0xffffffffL); }

    // ================================================================== room shell

    /** Floor, walls with door openings, roof with lights, door girders and alarm lamps, light blocks. */
    private void shell(Room rm) {
        int a = rm.x0, b = rm.z0, nx = rm.sizeX, nz = rm.sizeZ, roof = rm.roof;
        // floor: stone-brick tiles with the odd cracked brick, no seam grid (owner 2026-12-15, rebuild_refs/ring_store, arm)
        for (int x = 1; x < nx - 1; x++)
            for (int z = 1; z < nz - 1; z++) {
                int h = hash(a + x, FLOOR, b + z) % 100;
                set(a + x, FLOOR, b + z, h < 7 ? "cracked_stone_bricks" : h < 10 ? "polished_andesite" : "stone_bricks");
            }
        // walls: x/z = 0 or n-1, from the lava up to the roof
        for (int y = LAVA_LO; y < roof; y++) {
            for (int i = 0; i < nx; i++) {
                set(a + i, y, b, wall(rm, i, y, N));
                set(a + i, y, b + nz - 1, wall(rm, i, y, SO));
            }
            for (int i = 0; i < nz; i++) {
                set(a, y, b + i, wall(rm, i, y, W));
                set(a + nx - 1, y, b + i, wall(rm, i, y, E));
            }
        }
        // roof: a dark coffered ceiling, light-grey beams every 4 with lamps where they cross (rebuild_refs/walls_ceiling);
        // the core keeps its own light ceiling
        boolean dark = rm.type != Type.CORE;
        for (int x = 0; x < nx; x++)
            for (int z = 0; z < nz; z++) {
                boolean rim = x == 0 || z == 0 || x == nx - 1 || z == nz - 1;
                String st;
                if (!dark) st = rim ? "gray_concrete" : x % 6 == 2 && z % 6 == 2 ? "sea_lantern" : "light_gray_concrete";
                else {
                    boolean bx = x % 4 == 2, bz = z % 4 == 2;
                    st = rim ? "gray_concrete" : bx && bz && x % 8 == 6 && z % 8 == 6 ? "sea_lantern" : bx || bz ? "light_gray_concrete" : "gray_concrete";
                }
                set(a + x, roof, b + z, st);
                if (rim) set(a + x, roof + 1, b + z, "blue_concrete");
            }
        // invisible light grid (every 8 blocks of height: rooms are 15 tall, the core 30)
        for (int ly = WALK + 6; ly < roof - 2; ly += 8)
            for (int x = 3; x < nx - 1; x += 6)
                for (int z = 3; z < nz - 1; z += 6) set(a + x, ly, b + z, "light[level=15]");
        // door openings, orange girders and lamps
        for (int side = 0; side < 4; side++)
            for (int s : rm.doors[side]) {
                for (int k = 0; k < DW; k++)
                    for (int y = WALK; y <= DOOR_TOP; y++) setLocal(rm, side, s + k, 0, y, "air");
                boolean entrance = side == rm.entranceSide && s == rm.centreDoor(side);
                // MCC door portal (rebuild_refs/door 6-9): 2-block orange sides and a 2-block lintel that stop 2 above the
                // opening, an alarm lamp on the wall just above each top corner, a plain light sill (no hazard stripes)
                for (int y = WALK; y <= DOOR_TOP + 2; y++)
                    for (int k : new int[]{-2, -1, DW, DW + 1}) setLocal(rm, side, s + k, 1, y, "orange_concrete");
                for (int k = -2; k <= DW + 1; k++)
                    for (int y = DOOR_TOP + 1; y <= DOOR_TOP + 2; y++) setLocal(rm, side, s + k, 1, y, "orange_concrete");
                setLocal(rm, side, s - 2, 1, DOOR_TOP + 3, "redstone_lamp");
                setLocal(rm, side, s + DW + 1, 1, DOOR_TOP + 3, "redstone_lamp");
                for (int k = 0; k < DW; k++) setLocal(rm, side, s + k, 1, FLOOR, "smooth_stone");
                if (entrance) stub(rm);
            }
        // free-standing orange girders against the walls every 8 blocks, floor to roof (rebuild_refs/ring_server 2-4,
        // ring_tank 2-3); not in the core or the low-ceilinged capture rooms, never within 3 blocks of a door
        if (rm.type != Type.CORE && rm.type != Type.CAPTURE)
            for (int side = 0; side < 4; side++)
                for (int i = 4; i < rm.len(side) - 3; i += 8) {
                    boolean near = false;
                    for (int s : rm.doors[side]) if (i >= s - 3 && i <= s + DW + 2) near = true;
                    if (near) continue;
                    for (int y = WALK; y < roof; y++) setLocal(rm, side, i, 1, y, "orange_concrete");
                }
    }

    /** Wall block at position i along the wall, height y. Bands: grey base, light-grey panels, blue stripe, white, light-blue stripe. */
    /** Owner 2026-12-15: two of the four capture labs (the NW and SE ones, L22 and L44) are MCC 27 greenhouses. */
    public static boolean greenhouse(Room rm) { return rm.type == Type.CAPTURE && rm.r == rm.c; }

    private String wall(Room rm, int i, int y, int side) {
        boolean corner = i == 0 || i == rm.len(side) - 1;
        if (rm.type == Type.CORE) return coreWall(rm, i, y, side, corner);
        if (y <= FLOOR) return "gray_concrete";
        if (corner) return y >= ROOF - 1 ? "gray_concrete" : "light_gray_concrete";
        if (greenhouse(rm)) {
            // greenhouse capture lab (rebuild_refs/capture_greenhouse): blue lower storey with light-blue pilasters, a white
            // band, then big light-blue windows in white frames up to the glass roof
            if (y == WALK) return "gray_concrete";
            if (y <= WALK + 5) return i % 6 == 3 ? "light_blue_concrete" : "blue_concrete";
            if (y == WALK + 6 || y >= ROOF - 1) return "white_concrete";
            return i % 4 == 0 || y == WALK + 11 ? "white_concrete" : "light_blue_stained_glass";
        }
        if (rm.type == Type.CAPTURE) {
            // capture rooms: white walls painted with broad diagonal stripes under a low ceiling at WALK+8 - red/orange
            // on the north and south walls, blue on the east and west walls (frames lab_vod/015732, 015705, 015653)
            if (y >= WALK + 1 && y <= WALK + 6) {
                int k = Math.floorMod(i + y * (side == N || side == E ? 1 : -1), 10);
                if (side == N || side == SO) return k < 2 ? "red_concrete" : k < 4 ? "orange_concrete" : "white_concrete";
                return k < 3 ? "blue_concrete" : k == 3 ? "light_blue_concrete" : "white_concrete";
            }
            if (y == WALK + 7) return "gray_concrete";
        }
        // owner 2026-12-15, MCC two-storey wall (rebuild_refs/walls_ceiling, spawn 10/12, ring_server 1-4): grey skirting,
        // white panels, a dark band, a navy storey with white-framed niches every 5, a light trim, dark up to the roof
        if (y == WALK) return "gray_concrete";
        if (y <= WALK + 4) return i % 4 == 2 ? "light_gray_concrete" : "white_concrete";
        if (y == WALK + 5) return "gray_concrete";
        if (y <= WALK + 12) {
            int m = i % 5;
            boolean in = (m == 2 || m == 3) && y >= WALK + 7 && y <= WALK + 10;
            boolean frame = (m >= 1 && m <= 4) && y >= WALK + 6 && y <= WALK + 11;
            if (in) return rm.type == Type.SPAWN && side == rm.entranceSide ? "light_blue_stained_glass" : "light_gray_concrete";
            if (frame) return "smooth_quartz";
            return "blue_concrete";
        }
        if (y == WALK + 13) return "light_gray_concrete";
        return "gray_concrete";
    }

    /**
     * Core hall wall (45 wide, 30 tall), MCC 26+ fan room (frames lab_yt/mcc31_000036, mcc31_000042, mccbc_000150,
     * mcctcc_000140): navy lower storey with white-framed grey niches, a white band under the gallery, the gallery
     * storey white with grey niches, a grey band, then a navy top storey with white-framed niches. Niches every 8 blocks
     * (2 wide, 3 tall), between them the orange girders that {@link Md15LabRooms#core} stands in front of the wall.
     */
    private String coreWall(Room rm, int i, int y, int side, boolean corner) {
        if (y <= FLOOR) return "gray_concrete";
        if (corner) return y >= CORE_ROOF - 1 ? "gray_concrete" : "light_gray_concrete";
        if (y == WALK) return "gray_concrete";
        int m = i % 8;
        boolean in = m == 2 || m == 3, frame = m == 1 || m == 4;
        if (y <= WALK + 5) {                                     // lower storey, navy
            if (in && y >= WALK + 2 && y <= WALK + 4) return "light_gray_concrete";
            if ((in || frame) && y >= WALK + 1) return "white_concrete";
            return "blue_concrete";
        }
        if (y == WALK + 6) return "white_concrete";
        if (y == WALK + 7) return "gray_concrete";
        if (y <= WALK + 13) {                                    // gallery storey, white
            if (in && y >= WALK + 9 && y <= WALK + 11) return "light_gray_concrete";
            return "white_concrete";
        }
        if (y == WALK + 14) return "gray_concrete";
        if (y >= CORE_ROOF - 1) return "gray_concrete";
        if (in && y >= WALK + 17 && y <= WALK + 19) return "light_gray_concrete";   // top storey, navy
        if ((in || frame) && y >= WALK + 16 && y <= WALK + 20) return "white_concrete";
        return "blue_concrete";
    }

    /**
     * World-local block on a wall side: along = position along the wall (0..28), depth = blocks into the room from
     * the wall (0 = the wall itself, negative = outside).
     */
    private void setLocal(Room rm, int side, int along, int depth, int y, String st) {
        int a = rm.x0, b = rm.z0;
        switch (side) {
            case N -> set(a + along, y, b + depth, st);
            case SO -> set(a + along, y, b + rm.sizeZ - 1 - depth, st);
            case W -> set(a + depth, y, b + along, st);
            default -> set(a + rm.sizeX - 1 - depth, y, b + along, st);
        }
    }

    /** Team entrance outside the outer wall: floor, walls, roof, a glass door (opened at release). */
    private void stub(Room rm) {
        int side = rm.entranceSide, m = rm.len(side) / 2;
        for (int along = m - 4; along <= m + 4; along++)
            for (int depth = -7; depth <= -1; depth++) {
                boolean edge = along == m - 4 || along == m + 4 || depth == -7;
                setLocal(rm, side, along, depth, FLOOR, edge ? "gray_concrete" : ((along + depth) & 1) == 0 ? "smooth_stone" : "light_gray_concrete");
                for (int y = LAVA_LO; y < FLOOR; y++) if (edge) setLocal(rm, side, along, depth, y, "gray_concrete");
                for (int y = WALK; y <= FLOOR + 5; y++) {
                    if (!edge) continue;
                    String st = y == WALK ? "gray_concrete" : y == WALK + 4 ? "blue_concrete" : (along == m && depth == -7 && y == WALK + 2) ? "sea_lantern" : "white_concrete";
                    if ((along == m - 4 || along == m + 4) && depth == -1) st = "orange_concrete";
                    setLocal(rm, side, along, depth, y, st);
                }
                setLocal(rm, side, along, depth, FLOOR + 6, edge ? "gray_concrete" : "light_gray_concrete");
            }
        for (int along = m - 3; along <= m + 3; along++) setLocal(rm, side, along, -4, FLOOR + 6, "sea_lantern");
        // closed entrance door: light glass in the wall opening
        for (int k = 0; k < DW; k++)
            for (int y = WALK; y <= DOOR_TOP; y++) setLocal(rm, side, rm.centreDoor(side) + k, 0, y, "white_stained_glass");
    }

    // ================================================================== doorways between rooms

    /** The passage through the 3-block gap between two rooms: floor, orange beam frame, ceiling; locked doors get a shutter plane. */
    private void doorway(Door d) {
        if (d.id.startsWith("E_")) return;
        int[] bx = d.box;
        boolean alongX = d.ns;   // the door is wide in x: rooms are north/south of each other
        if (alongX) {
            for (int z = bx[2] + 1; z < bx[5]; z++) {
                // long doorways (next to the wide centre column/row): orange beams at both ends, a white corridor between
                boolean end = z <= bx[2] + 2 || z >= bx[5] - 2;
                String side = end ? "orange_concrete" : "white_concrete", top = end ? "orange_concrete" : (z - bx[2]) % 4 == 0 ? "sea_lantern" : "light_gray_concrete";
                for (int x = bx[0] - 1; x <= bx[3] + 1; x++) set(x, FLOOR, z, x < bx[0] || x > bx[3] ? "gray_concrete" : "polished_andesite");
                for (int y = WALK; y <= DOOR_TOP + 1; y++) {
                    String st = !end && y == WALK ? "gray_concrete" : !end && y == WALK + 2 ? "blue_concrete" : side;
                    set(bx[0] - 1, y, z, st); set(bx[3] + 1, y, z, st);
                }
                for (int x = bx[0] - 1; x <= bx[3] + 1; x++) set(x, DOOR_TOP + 1, z, x < bx[0] || x > bx[3] ? side : top);
                for (int y = LAVA_LO; y < FLOOR; y++) { set(bx[0] - 1, y, z, "gray_concrete"); set(bx[3] + 1, y, z, "gray_concrete"); }
            }
            if (!d.kind.equals("RING")) {
                int z = (bx[2] + bx[5]) / 2;
                for (int x = bx[0]; x <= bx[3]; x++)
                    for (int y = WALK; y <= DOOR_TOP; y++) set(x, y, z, y == WALK + 2 ? "black_stained_glass" : "polished_blackstone_bricks");
            }
        } else {
            for (int x = bx[0] + 1; x < bx[3]; x++) {
                boolean end = x <= bx[0] + 2 || x >= bx[3] - 2;
                String side = end ? "orange_concrete" : "white_concrete", top = end ? "orange_concrete" : (x - bx[0]) % 4 == 0 ? "sea_lantern" : "light_gray_concrete";
                for (int z = bx[2] - 1; z <= bx[5] + 1; z++) set(x, FLOOR, z, z < bx[2] || z > bx[5] ? "gray_concrete" : "polished_andesite");
                for (int y = WALK; y <= DOOR_TOP + 1; y++) {
                    String st = !end && y == WALK ? "gray_concrete" : !end && y == WALK + 2 ? "blue_concrete" : side;
                    set(x, y, bx[2] - 1, st); set(x, y, bx[5] + 1, st);
                }
                for (int z = bx[2] - 1; z <= bx[5] + 1; z++) set(x, DOOR_TOP + 1, z, z < bx[2] || z > bx[5] ? side : top);
                for (int y = LAVA_LO; y < FLOOR; y++) { set(x, y, bx[2] - 1, "gray_concrete"); set(x, y, bx[5] + 1, "gray_concrete"); }
            }
            if (!d.kind.equals("RING")) {
                int x = (bx[0] + bx[3]) / 2;
                for (int z = bx[2]; z <= bx[5]; z++)
                    for (int y = WALK; y <= DOOR_TOP; y++) set(x, y, z, y == WALK + 2 ? "black_stained_glass" : "polished_blackstone_bricks");
            }
        }
    }

    private void markers() {
        // nothing: the build sentinel is written by Md15LabBuild
    }

    // ================================================================== interiors (template space with rotation)

    /**
     * Template-space writer for one room: (tx, tz) rotated by rm.rot about the centre; skips reserved door lanes. Ordinary
     * room templates are drawn on the original 29 grid (0..28) and centred in a bigger room by {@link #o}; the core
     * template draws against {@link #n} itself.
     */
    final class T {
        final Room rm;
        /** Room width in x (the core, a square, draws against it). */
        final int n;
        /** Room width and depth. */
        final int nx, nz;
        /** Template square (29, the core n) and its offsets that centre it in the room per axis. */
        final int m, ox, oz;
        final boolean[][] reserved;
        T(Room rm) { this(rm, rm.type == Type.CORE ? rm.sizeX : 29); }
        /**
         * Writer for a template drawn on an {@code m} square: 29 for the old templates (centred), the room's own short side
         * for the rebuilt phase 3 templates (owner 2026-12-15), which then fill the room.
         */
        T(Room rm, int m) { this(rm, m, (rm.sizeX - m) / 2, (rm.sizeZ - m) / 2); }
        /**
         * Writer ({@code whole}) for a template drawn on the whole room, unrotated: template x/z = room-local x/z, size {@link #nx} x
         * {@link #nz}. For rooms whose template reads the room size itself (Tank Hall); the room's rot must be 0.
         */
        T(Room rm, boolean whole) { this(rm, Math.max(rm.sizeX, rm.sizeZ), 0, 0); }
        private T(Room rm, int m, int ox, int oz) {
            this.rm = rm;
            this.n = rm.sizeX;
            this.nx = rm.sizeX;
            this.nz = rm.sizeZ;
            this.m = m;
            this.ox = ox;
            this.oz = oz;
            this.reserved = new boolean[nx][nz];
            for (int side = 0; side < 4; side++)
                for (int s : rm.doors[side])
                    for (int along = s - 2; along <= s + DW + 1; along++)
                        for (int depth = 1; depth <= 6; depth++) {
                            int[] wl = wlOf(side, along, depth);
                            if (wl[0] >= 0 && wl[0] < nx && wl[1] >= 0 && wl[1] < nz) reserved[wl[0]][wl[1]] = true;
                        }
        }
        int[] wlOf(int side, int along, int depth) {
            return switch (side) {
                case N -> new int[]{along, depth};
                case SO -> new int[]{along, nz - 1 - depth};
                case W -> new int[]{depth, along};
                default -> new int[]{nx - 1 - depth, along};
            };
        }
        /** Template -> world-local. */
        int[] wl(int tx, int tz) {
            int[] q = switch (rm.rot & 3) {
                case 0 -> new int[]{tx, tz};
                case 1 -> new int[]{m - 1 - tz, tx};
                case 2 -> new int[]{m - 1 - tx, m - 1 - tz};
                default -> new int[]{tz, m - 1 - tx};
            };
            q[0] += ox; q[1] += oz;
            return q;
        }
        /** True when no column of the template rectangle lies in a door lane (props are built whole or not at all). */
        boolean area(int x1, int z1, int x2, int z2) {
            for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) if (!free(x, z)) return false;
            return true;
        }
        /** True when nothing stands at (tx, y, tz) yet. */
        boolean empty(int tx, int y, int tz) { int[] w = wl(tx, tz); return air(rm.x0 + w[0], y, rm.z0 + w[1]); }
        boolean free(int tx, int tz) {
            int[] w = wl(tx, tz);
            return w[0] > 0 && w[0] < nx - 1 && w[1] > 0 && w[1] < nz - 1 && !reserved[w[0]][w[1]];
        }
        void s(int tx, int y, int tz, String st) {
            if (y >= WALK && !free(tx, tz)) return;
            int[] w = wl(tx, tz);
            if (w[0] <= 0 || w[0] >= nx - 1 || w[1] <= 0 || w[1] >= nz - 1) return;
            set(rm.x0 + w[0], y, rm.z0 + w[1], rotState(st, rm.rot));
        }
        /** Like s() but also inside door lanes. */
        void sf(int tx, int y, int tz, String st) {
            int[] w = wl(tx, tz);
            if (w[0] <= 0 || w[0] >= nx - 1 || w[1] <= 0 || w[1] >= nz - 1) return;
            set(rm.x0 + w[0], y, rm.z0 + w[1], rotState(st, rm.rot));
        }
        void f(int x1, int y1, int z1, int x2, int y2, int z2, String st) {
            for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
                for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                    for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) s(x, y, z, st);
        }
        /** Designed coin crate spot (crate block at y); skipped inside door lanes. */
        void crate(int tx, int y, int tz) {
            if (!free(tx, tz)) { rm.droppedCrates.add(new int[]{tx, tz}); return; }
            int[] w = wl(tx, tz);
            if (air(rm.x0 + w[0], y - 1, rm.z0 + w[1])) { rm.droppedCrates.add(new int[]{tx, tz}); return; }   // its prop was skipped
            rm.crates.add(new int[]{rm.x0 + w[0], y, rm.z0 + w[1]});
        }
        /** Tops the room up to {@code want} crate spots from {@code spots} (floor level, free, not in a prop). */
        void crateFill(int want, int[][] spots) {
            for (int[] p : spots) {
                if (rm.crates.size() >= want) return;
                if (!free(p[0], p[1])) continue;
                int[] w = wl(p[0], p[1]);
                int x = rm.x0 + w[0], z = rm.z0 + w[1];
                if (!air(x, WALK, z) || !air(x, WALK + 1, z) || air(x, WALK - 1, z)) continue;
                boolean dup = false;
                for (int[] c : rm.crates) if (c[0] == x && c[2] == z) dup = true;
                if (!dup) rm.crates.add(new int[]{x, WALK, z});
            }
        }
        int wx(int tx, int tz) { return rm.x0 + wl(tx, tz)[0]; }
        int wz(int tx, int tz) { return rm.z0 + wl(tx, tz)[1]; }
        /** Template-space side of a world side. */
        int tside(int worldSide) { return (worldSide - rm.rot + 4) & 3; }
    }

    private static final String[] FACE = {"north", "east", "south", "west"};

    /** Rotates facing=/axis= in a block state clockwise by rot quarter turns. */
    static String rotState(String st, int rot) {
        if (rot == 0) return st;
        int i = st.indexOf("facing=");
        if (i >= 0) {
            int j = i + 7, k = j;
            while (k < st.length() && Character.isLetter(st.charAt(k))) k++;
            String f = st.substring(j, k);
            for (int n = 0; n < 4; n++)
                if (FACE[n].equals(f)) { st = st.substring(0, j) + FACE[(n + rot) & 3] + st.substring(k); break; }
        }
        if ((rot & 1) == 1) {
            if (st.contains("axis=x")) st = st.replace("axis=x", "axis=z");
            else if (st.contains("axis=z")) st = st.replace("axis=z", "axis=x");
        }
        return st;
    }

    private void interior(Room rm) {
        T t = new T(rm);
        switch (rm.tpl) {
            case CORE -> Md15CentralRoom.build(this, t);   // owner 2026-12-15: central room rebuilt after the MCC reference shots (was Md15LabRooms.core)
            case CAPTURE -> { if (greenhouse(rm)) Md15LabRooms.captureGreenhouse(this, new T(rm, true)); else Md15LabRooms.capture(this, new T(rm, true)); }
            case ARM -> Md15LabRooms.arm(this, new T(rm, true));
            case SPAWN -> Md15LabRooms.spawn(this, new T(rm, true));
            case CHEM -> Md15LabRooms.chem(this, new T(rm, Math.min(rm.sizeX, rm.sizeZ)));
            case SERVER -> Md15LabRooms.server(this, new T(rm, Math.min(rm.sizeX, rm.sizeZ)));
            case TANK -> Md15LabRooms.tank(this, new T(rm, true));   // drawn on the whole room (45 x 33 in the centre column)
            case STORE -> Md15LabRooms.store(this, new T(rm, true));
            case GEN -> Md15LabRooms.gen(this, new T(rm, true));
            case BIO -> Md15LabRooms.bio(this, new T(rm, true));
        }
    }
}
