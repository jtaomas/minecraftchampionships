package com.mcm.games.skybattle.map;

import com.mcm.games.skybattle.SkyModel;
import com.mcm.games.skybattle.SkyModel.Theme;

/**
 * MCC Sky Battle map <b>Metro</b>, the <b>Revised</b> layout (MCC 4KO), a deterministic recreation from the reference
 * images in {@code game-plugins/research/mcc_archive/sky_battle/sb-2/frames/*metro*},
 * {@code research/mcc_archive/source_hunt/src-4/images/wiki/sky_battle/SBA-Metro-Revised.png} and
 * {@code research/mcc_archive/sky_battle/map_refs/metro/}. Layout plan, sources and guesses:
 * {@code game-plugins/SkyBattle/METRO_BUILD.md}.
 *
 * <p><b>Permission and credit:</b> Metro is an official MCC Sky Battle map built by <b>Noxcrew</b> for the
 * <b>Minecraft Championship</b>. Noxcrew publicly allows recreations of every Sky Battle map they built; this class is
 * such a recreation. Credit the map to Noxcrew / Minecraft Championship wherever it is shown, named or shipped.
 *
 * <p>Pure Java, same {@link SkyModel} contract as {@link BlizzardMap}: centre (0,0) is the middle of the amphitheatre,
 * y = 0 is the floor block of the spawn islands' lower deck (players stand at y = 1). Ten spawn "drums" at angles
 * {@code k * 36} degrees (from +Z towards -X), each just outside the ring next to a blue cage tower. Fewer teams get
 * evenly spread drums, more than 10 share drums.
 */
public final class MetroMap {

    public static final int DRUMS = 10;

    // ---- layout (blocks; see METRO_BUILD.md for which image each number comes from)
    static final double RING_IN = 54.5;     // inner face of the ring trough's inner kerb
    static final double RING_OUT = 66.0;    // outer face of the ring's outer wall
    static final int CAGE_R = 60;           // cage towers (blue pillars) on the ring centre line
    static final int DRUM_R = 73;           // spawn drums, radially outside each cage tower
    static final double DRUM_RAD = 8.6;     // drum disc radius
    static final int Y_RING_FLOOR = -5;     // trough floor (dirt) top
    static final int Y_RING_WALL = -2;      // outer wall top (3 above the floor)
    static final int Y_KERB = -4;           // inner kerb top (1 above the floor)
    static final int Y_WHITE = 0;           // white platform top over the trough
    static final int Y_CAGE_DECK = 9;       // stone-brick deck on top of the blue pillar
    static final int Y_DRUM_TOP = 7;        // drum roof underside (posts y 1..6)
    static final int Y_PLAZA = 22;          // amphitheatre rim / colonnade roof top (render: ~7 above the cage tops; config end-y 26 = 22 + 4)
    static final int Y_COLON = 17;          // colonnade floor under the rim (sb-2 000113 / 000119: yellow pillars, stone ceiling)
    static final int Y_CONC = 18;           // concourse deck round the amphitheatre, under the towers
    static final double PLAZA_R = 14.5;     // amphitheatre outer foot
    static final double CONC_R = 25.0;      // concourse deck radius
    static final int TOWER_R = 26;          // unused: towers now stand on two rings (r 21 / 31), see tower()
    static final int TOWERS = 18;           // 12 on two rings + 6 hugging the bowl (MASTER: dense cluster round the amphitheatre)
    static final int BALLOON_R = 37;

    // ---- palette
    static final String WALL = "smooth_stone", PLAZA = "andesite", PLAZA2 = "stone", BRICK = "stone_bricks",
            WHITE = "polished_diorite", BLUE = "blue_concrete", BARS = "iron_bars", CAP = "smooth_quartz",
            DIRT = "dirt", DIRT_DARK = "coarse_dirt", DIRT_LIGHT = "terracotta", MOSSY = "mossy_stone_bricks",
            MOSS = "moss_block", CRATE = "mud_bricks", POST = "stripped_spruce_log[axis=y]", PLANK = "spruce_planks",
            DECK = "andesite", DECK_DARK = "tuff", GLASS = "white_stained_glass", RED = "red_concrete",
            HIGHLIGHT = "white_concrete", STRING = "spruce_fence", GOLD = "gold_block", YELLOW = "yellow_wool",
            CHEST = "chest", LADDER = "ladder";

    private static final long SEED = 0x3E7_20_4BL;   // fixed: the map is the same every game

    private final SkyModel m;

    private MetroMap(SkyModel m) { this.m = m; }

    /** Build Metro (Revised) for {@code teams} teams (seed is ignored: the map is fixed). */
    public static SkyModel generate(int teams, long seed) {
        SkyModel m = new SkyModel(Math.max(1, teams), seed);
        new MetroMap(m).build(Math.max(1, teams));
        Settle.apply(m);   // panes / bars / fences connect, bubble-column elevators (blocks are placed without updates)
        return m;
    }

    // ------------------------------------------------------------------ helpers

    static int px(double angDeg, double r) { return (int) Math.round(-Math.sin(Math.toRadians(angDeg)) * r); }
    static int pz(double angDeg, double r) { return (int) Math.round(Math.cos(Math.toRadians(angDeg)) * r); }

    static double angleOf(double x, double z) {
        double a = Math.toDegrees(Math.atan2(-x, z));
        return a < 0 ? a + 360 : a;
    }

    /** Smallest absolute difference between two angles in degrees. */
    static double angDiff(double a, double b) {
        double d = Math.abs(((a - b) % 360 + 360) % 360);
        return Math.min(d, 360 - d);
    }

    void set(int x, int y, int z, String b) { m.blocks.set(x, y, z, b); }
    boolean air(int x, int y, int z) { return m.blocks.get(x, y, z) == null; }
    void setIfAir(int x, int y, int z, String b) { if (air(x, y, z)) set(x, y, z, b); }
    double h(int x, int y, int z, long salt) { return Noise.hash01(x, y, z, SEED + salt); }

    static int drumOf(int wedge, int wedges) {
        if (wedges >= DRUMS) return wedge % DRUMS;
        return (int) Math.round(wedge * (double) DRUMS / wedges) % DRUMS;
    }

    /** Facing name of the horizontal direction that points from the column towards the map centre. */
    static String inwardFacing(int x, int z) {
        if (Math.abs(x) > Math.abs(z)) return x > 0 ? "west" : "east";
        return z > 0 ? "north" : "south";
    }

    // ------------------------------------------------------------------ build

    private void build(int teams) {
        plaza();
        for (int i = 0; i < TOWERS; i++) tower(i);
        dirtLumps();
        for (int i = 0; i < 10; i++) ribbedArc(18 + 36.0 * i, i % 2 == 0);
        for (int i = 0; i < DRUMS; i++) balloon(i);
        ring();
        int[] owner = new int[DRUMS];
        java.util.Arrays.fill(owner, -1);
        for (int w = 0; w < teams; w++) if (owner[drumOf(w, teams)] < 0) owner[drumOf(w, teams)] = w;
        for (int k = 0; k < DRUMS; k++) {
            cageTower(k);
            drum(k, owner[k]);
        }
        for (int w = 0; w < teams; w++) spawnsOnDrum(w, drumOf(w, teams));
        for (Tower t : towers) elevator(t);
        finish();
    }

    // ------------------------------------------------------------------ centre: amphitheatre plaza

    private void plaza() {
        int R = (int) Math.ceil(CONC_R) + 1;
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            double r = Math.sqrt(x * x + z * z);
            if (r > CONC_R) continue;
            double a = angleOf(x, z);
            // underside: stone body tapering down, dirt at the very bottom (render: brown under the centre)
            int bottom = Y_CONC - 3 - (int) Math.round(9 * Math.sqrt(Math.max(0, 1 - r / CONC_R)))
                    - (int) Math.round(Noise.value2(x * 0.35, z * 0.35, SEED + 3) * 2);
            int top = plazaTop(r, a);
            for (int y = bottom; y <= top; y++) {
                if (colonnade(r, y)) continue;
                String b;
                if (y <= bottom + 1) b = h(x, y, z, 5) < 0.6 ? DIRT : DIRT_DARK;
                else if (y == top) b = plazaSurface(x, z, r, a, top);
                else if (y == Y_COLON && r >= 5.5 && r < 11.5) b = h(x, y, z, 6) < 0.45 ? PLAZA2 : PLAZA;   // colonnade floor
                else if (y == Y_PLAZA - 1 && r >= 5.5 && r < 11.5) b = BRICK;                              // colonnade ceiling
                else b = PLAZA2;
                set(x, y, z, b);
            }
        }
        // colonnade: 12 yellow pillars under the rim (sb-2 000113 / 000119); six carry a gold block that pokes up
        // through the inner lip of the roof (MASTER: yellow blocks in a ring just inside the rim)
        for (int i = 0; i < 12; i++) {
            double a = 30 * i;
            int x = px(a, 6), z = pz(a, 6);
            for (int y = Y_COLON + 1; y <= Y_PLAZA - 2; y++) set(x, y, z, "yellow_concrete");
            if (i % 2 == 1) set(x, Y_PLAZA, z, GOLD);
        }
        // gold: four in the pit on white bases (frame 000119: yellow posts with white feet); six more on the roof lip above
        for (int i = 0; i < 4; i++) {
            double a = 45 + 90 * i;
            int x = px(a, 3), z = pz(a, 3), y = plazaTop(3, a);
            set(x, y + 1, z, "calcite");
            set(x, y + 2, z, GOLD);
        }
        // dark-grey 2x2x2 cubes on the concourse round the bowl rim (MASTER)
        for (int j = 0; j < 5; j++) {
            double a = 40 + 72.0 * j;
            int x0 = px(a, 16.5), z0 = pz(a, 16.5);
            for (int u = 0; u <= 1; u++) for (int v = 0; v <= 1; v++) for (int y = Y_CONC + 1; y <= Y_CONC + 2; y++)
                set(x0 + u, y, z0 + v, (u + v + y) % 3 == 0 ? "gray_concrete" : "polished_deepslate");
        }
        // best loot in the pit
        int py = Y_CONC - 3 + 1;
        set(2, py, 0, CHEST + "[facing=west]");
        m.chests.add(new SkyModel.Chest(2, py, 0, "mid", "mid"));
        set(-2, py, 0, CHEST + "[facing=east]");
        m.chests.add(new SkyModel.Chest(-2, py, 0, "mid", "mid"));
    }

    /**
     * Plaza surface height: flat concourse, outer steps up to the rim, the rim roof over a pillared colonnade, a one-step
     * inner lip, then the open pit (render centre crop; sb-2 000113 / 000119 show the colonnade under the rim).
     */
    int plazaTop(double r, double a) {
        // a 3-wide notch towards +Z (render: gap in the front of the ring) = a walk-in entrance to the colonnade
        // audit 2: two more walk-ins at 120 / 240 degrees, so the colonnade reads open like sb-2 000119 (sky past the pillars)
        double ac = Math.min(angDiff(a, 0), Math.min(angDiff(a, 120), angDiff(a, 240)));
        boolean cut = ac * Math.PI / 180 * Math.max(r, 1) <= 1.6;
        if (r >= PLAZA_R) return Y_CONC;                      // concourse
        if (cut && r >= 11.5) return Y_COLON;                 // entrance trench, level with the colonnade floor
        if (r >= 11.5) return Y_CONC + (int) Math.floor(PLAZA_R - r) + 1;   // outer steps up (19, 20, 21)
        if (r >= 6.5) return Y_PLAZA;                         // rim / colonnade roof
        if (r >= 5.5) return Y_PLAZA - 1;                     // inner lip
        return Y_CONC - 3;                                     // pit floor
    }

    /** Open space of the colonnade under the rim roof (floor {@link #Y_COLON}, ceiling {@code Y_PLAZA - 1}). */
    static boolean colonnade(double r, int y) {
        return r >= 5.5 && r < 11.5 && y > Y_COLON && y < Y_PLAZA - 1;
    }

    String plazaSurface(int x, int z, double r, double a, int top) {
        if (r < 5.5 && top == Y_CONC - 3) return PLANK;       // pit floor (render: brown; frame 000119: spruce)
        if (top == Y_COLON) return h(x, top, z, 6) < 0.45 ? PLAZA2 : PLAZA;   // entrance trench floor
        if (r >= 5.5 && r < PLAZA_R) return BRICK;            // the steps, the rim and the lip
        double q = h(x, top, z, 7);
        if (r >= PLAZA_R && Noise.value2(x * 0.25, z * 0.25, SEED + 9) > 0.78) return "polished_deepslate";  // MASTER: dark grey blocks on the deck
        return q < 0.35 ? PLAZA2 : q < 0.55 ? WALL : PLAZA;
    }

    /** Brown dirt masses at the tower feet and between towers, poking above the concourse and hanging below it
     *  (MASTER centre crop: brown cubes next to every tower base). */
    private void dirtLumps() {
        for (int i = 0; i < 16; i++) {
            double a = 7 + 22.5 * i + h(i, 0, 0, 81) * 8;
            double r = 18 + h(i, 1, 0, 81) * 16;                 // r 18..34 (min raised to keep clear of the bowl)
            int cx = px(a, r), cz = pz(a, r);
            int cy = Y_CONC - 1 + (int) Math.round(h(i, 2, 0, 81) * 4);   // centre y 17..21
            double rad = 2.3 + h(i, 3, 0, 81) * 1.7;              // 2.3..4.0
            int R = (int) Math.ceil(rad) + 1;
            for (int u = -R; u <= R; u++) for (int v = -R; v <= R; v++) for (int w = -R - 3; w <= R; w++) {
                // squashed on top, stretched downwards (hanging lump); value noise for a ragged surface
                double dy = w > 0 ? w / 0.8 : w / 1.6;
                double d = Math.sqrt(u * u + v * v + dy * dy) / rad + (Noise.value2((cx + u) * 0.5, (cz + v + w) * 0.5, SEED + 83) - 0.5) * 0.35;
                if (d > 1) continue;
                int x = cx + u, y = cy + w, z = cz + v;
                String cur = m.blocks.get(x, y, z);
                if (cur != null && !cur.equals("minecraft:" + PLAZA) && !cur.equals("minecraft:" + PLAZA2)
                        && !cur.equals("minecraft:polished_deepslate")) continue;   // never eat towers (smooth stone)
                if (cur != null && Math.hypot(x, z) < PLAZA_R + 1) continue;     // keep the amphitheatre intact
                double t = h(x, y, z, 85);
                set(x, y, z, t < 0.55 ? DIRT : t < 0.85 ? DIRT_DARK : "rooted_dirt");
            }
            // grass skin on the top of the lump
            for (int u = -R; u <= R; u++) for (int v = -R; v <= R; v++) {
                int x = cx + u, z = cz + v;
                for (int y = cy + R; y >= cy; y--) {
                    String b = m.blocks.get(x, y, z);
                    if (b == null) continue;
                    if (b.equals("minecraft:" + DIRT) || b.equals("minecraft:" + DIRT_DARK) || b.equals("minecraft:rooted_dirt")) {
                        if (h(x, y, z, 87) < 0.45) set(x, y, z, "grass_block");
                        if (h(x, y, z, 89) < 0.30 && air(x, y + 1, z)) set(x, y + 1, z, "short_grass");
                    }
                    break;
                }
            }
        }
    }

    // ------------------------------------------------------------------ graffiti towers

    /** One graffiti tower, kept for the elevator pass. */
    record Tower(int i, int cx, int cz, int hw, int top, int bottom) {}

    final java.util.List<Tower> towers = new java.util.ArrayList<>();

    private void tower(int i) {
        double a;
        int rr, top, bottom, hw;
        if (i < 12) {
            a = 15 + 30.0 * i;
            boolean inner = (i % 2 == 0);
            rr = inner ? 21 : 31;                                   // two rings (MASTER: towers hug the bowl + stand further out)
            top = (inner ? 31 : 28) + (int) Math.floor(h(i, 1, 0, 11) * 4) * 3;   // 28..40
            bottom = 4 - (int) Math.floor(h(i, 2, 0, 11) * 6);
            hw = (i % 3 == 1) ? 2 : 3;                              // a few 5x5 towers among the 7x7 ones
        } else {
            // audit 2 (MASTER centre crop): the towers stand almost wall to wall round the bowl; six more fill the
            // gaps of the inner ring, a little lower than their neighbours
            a = 45 + 60.0 * (i - 12);
            rr = 20;
            top = 27 + (int) Math.floor(h(i, 1, 0, 11) * 4) * 2;   // 27..33
            bottom = 6 - (int) Math.floor(h(i, 2, 0, 11) * 5);
            hw = (i % 2 == 0) ? 3 : 2;
        }
        int cx = px(a, rr), cz = pz(a, rr);
        // never cut a balloon or its string: a tower under a balloon stops 3 below it, one on its string is dropped
        for (int[] bl : BALLOONS) {
            int bx = px(bl[0], bl[1]), bz = pz(bl[0], bl[1]);
            if (Math.abs(bx - cx) <= hw + 1 && Math.abs(bz - cz) <= hw + 1) return;
            if (Math.abs(bx - cx) <= hw + 5 && Math.abs(bz - cz) <= hw + 5) top = Math.min(top, bl[2] - 3);
        }
        towers.add(new Tower(i, cx, cz, hw, top, bottom));
        for (int y = bottom; y <= top; y++) for (int u = -hw; u <= hw; u++) for (int v = -hw; v <= hw; v++) {
            int x = cx + u, z = cz + v;
            boolean shell = Math.abs(u) == hw || Math.abs(v) == hw;
            if (y >= top - 1 && !shell) continue;                           // planter well
            String b;
            if (y <= bottom + 1) b = h(x, y, z, 13) < 0.5 ? DIRT : DIRT_DARK;
            else if (y >= top - 1) b = BRICK;                               // lighter rim course
            else b = WALL;
            set(x, y, z, b);
        }
        // planter: dirt with grass and ferns (render: brown wells with green tufts on every tower top)
        for (int u = -hw + 1; u <= hw - 1; u++) for (int v = -hw + 1; v <= hw - 1; v++) {
            int x = cx + u, z = cz + v;
            set(x, top - 1, z, h(x, 1, z, 17) < 0.3 ? DIRT_DARK : DIRT);
            double g = h(x, 2, z, 17);
            if (g < 0.35) set(x, top, z, "short_grass");
            else if (g < 0.55) set(x, top, z, "fern");
            else if (g < 0.62) { set(x, top, z, "tall_grass[half=lower]"); set(x, top + 1, z, "tall_grass[half=upper]"); }
        }
        graffiti(i, cx, cz, hw, bottom + 2, top - 2);
        // dirt lump under the tower (render: brown masses hanging under the towers)
        for (int u = -4; u <= 4; u++) for (int v = -4; v <= 4; v++) {
            double d = Math.sqrt(u * u + v * v) / 4.6;
            if (d > 1) continue;
            int dep = 1 + (int) Math.round(4 * Math.sqrt(1 - d) * (0.6 + 0.6 * h(cx + u, 3, cz + v, 15)));
            for (int y = bottom + 1 - dep; y <= bottom + 1; y++) setIfAir(cx + u, y, cz + v, h(cx + u, y, cz + v, 13) < 0.6 ? DIRT : DIRT_DARK);
        }
    }

    // ------------------------------------------------------------------ tower elevators

    static boolean softCell(String b) {
        if (b == null) return true;
        String id = Bs.id(b);
        return id.contains("dirt") || id.equals("grass_block") || id.equals("short_grass") || id.equals("fern")
                || id.equals("tall_grass") || id.equals("polished_deepslate") || id.equals("gray_concrete");
    }

    /**
     * Soul-sand bubble-column elevator inside a graffiti tower (owner 2026-12-16: every building round the centre has
     * one in MCC; frame map_refs/metro/000068 shows the bubbling pool at the top). A 2x1 shaft runs just behind the
     * tower face that looks at the centre, from soul sand near the foot up to the planter level; the top water cell is
     * open, so a rider pops out into the planter well on the roof. Two walk-in doors (open spruce doors hold the water
     * back): one at concourse level (y 19) with a stone-brick bridge to the concourse when the tower stands off it,
     * one at the foot facing outwards with a small landing for players coming up from the ring. The water is written
     * as plain water here; {@link Settle} turns every cell above the soul sand into {@code bubble_column[drag=false]}.
     */
    private void elevator(Tower t) {
        String face = inwardFacing(t.cx(), t.cz());
        int nx = face.equals("east") ? 1 : face.equals("west") ? -1 : 0;
        int nz = face.equals("south") ? 1 : face.equals("north") ? -1 : 0;
        int tx = nz != 0 ? 1 : 0, tz = nx != 0 ? 1 : 0;        // along the face
        int hw = t.hw();
        int lowY = t.bottom() + 3, topY = t.top() - 1;          // ride from lowY to the planter level
        if (topY < Y_CONC + 6) return;                          // too short to need one
        for (int s = 0; s <= 1; s++) {
            int x = t.cx() + nx * (hw - 1) + tx * s, z = t.cz() + nz * (hw - 1) + tz * s;
            set(x, lowY - 1, z, "soul_sand");
            for (int y = lowY; y <= topY; y++) set(x, y, z, "water");
            for (int y = topY + 1; y <= topY + 3; y++) if (softCell(m.blocks.get(x, y, z)) || Bs.passable(m.blocks.get(x, y, z))) set(x, y, z, null);
        }
        // upper door (concourse level), facing the centre
        int dx = t.cx() + nx * hw, dz = t.cz() + nz * hw;
        door(dx, Y_CONC + 1, dz, face);
        // landing / bridge from the door towards the centre until it meets the concourse
        for (int k = 1; k <= 14; k++) {
            boolean done = true;
            for (int w = -1; w <= 1; w++) {
                int x = dx + nx * k + tx * w, z = dz + nz * k + tz * w;
                if (m.blocks.get(x, Y_CONC, z) == null) {
                    done = false;
                    set(x, Y_CONC, z, BRICK);
                    set(x, Y_CONC - 1, z, WALL);
                }
                for (int y = Y_CONC + 1; y <= Y_CONC + 2; y++) if (softCell(m.blocks.get(x, y, z))) set(x, y, z, null);
            }
            if (done && k >= 2) break;
        }
        // lower door at the foot, facing outwards, with a 3x2 landing
        if (lowY + 1 < Y_CONC) {
            String out = face.equals("east") ? "west" : face.equals("west") ? "east" : face.equals("south") ? "north" : "south";
            int ldx = t.cx() - nx * hw, ldz = t.cz() - nz * hw;
            // the lower door opens onto the shaft from the back: carve a 1-wide passage through the tower core
            for (int k = -hw + 1; k <= hw - 2; k++) for (int y = lowY; y <= lowY + 1; y++)
                set(t.cx() + nx * k, y, t.cz() + nz * k, "water");
            door(ldx, lowY, ldz, out);
            for (int k = 1; k <= 2; k++) for (int w = -1; w <= 1; w++) {
                int x = ldx - nx * k + tx * w, z = ldz - nz * k + tz * w;
                set(x, lowY - 1, z, BRICK);
                for (int y = lowY; y <= lowY + 1; y++) if (softCell(m.blocks.get(x, y, z))) set(x, y, z, null);
            }
        }
    }

    /** Open spruce door, two halves; {@code facing} = the way a player walks out of it. */
    private void door(int x, int y, int z, String facing) {
        set(x, y, z, "spruce_door[facing=" + facing + ",half=lower,hinge=left,open=true,powered=false]");
        set(x, y + 1, z, "spruce_door[facing=" + facing + ",half=upper,hinge=left,open=true,powered=false]");
    }

    // 7 wide, top row first. '.' = leave the wall. Pictures approximate the reference towers (see METRO_FIXLIST.md item 3).
    static final String[][] STENCILS = {
        {"KKKKKKK","KLLLLLK","KWWLWWK","KWKLWKK","KLLLLLK","KLKKKLK","KLLLLLK","KKKKKKK"},          // green face (000042)
        {"KKKKKKK","KWWWWWK","KBKWKBK","KWWWWWK","KKWWWKK","bWKKKWb","bbWWWbb","bbbbbbb"},          // robot face (MASTER)
        {"YYKKRRK","YYYKRRK","KYYKKRR","KKKKKKK","RRKKYYK","KRRKYYY","KKRRKYY","KKKKKKK"},          // pinwheel (000016)
        {"KKKKKKK","KPPPPPK","KPKKKPK","KPKPPPK","KPKPKKK","KPKPPPK","KPKKKPK","KPPPPPK","KKKKKKK"},// purple spiral
        {"KKK....","KLK....","KLK....","KLKKKKK","KLLLLLK","KGGGGLK","KKKKKKK"},                    // L arrow (MASTER front)
        {"KKKKKKK","KBBKBBK","KBKKBKK","KBBKBBK","KBKKBKK","KBKKBBK","KKKKKKK"},                    // blue letters
        {"KOOKOOK","OOYYYOO","OKYKYKO","OYYYYYO","KOYKYOK","KOOOOOK","KKOOOKK"},                    // orange tiger
    };
    static String stencilBlock(char c) {
        switch (c) {
            case 'K': return "black_concrete";  case 'W': return "white_concrete"; case 'R': return "red_concrete";
            case 'Y': return "yellow_concrete"; case 'O': return "orange_concrete"; case 'L': return "lime_concrete";
            case 'G': return "green_concrete";  case 'B': return "blue_concrete";  case 'b': return "light_blue_concrete";
            case 'P': return "purple_concrete"; case 'M': return "magenta_concrete"; default: return null;
        }
    }

    private void graffiti(int i, int cx, int cz, int hw, int y0, int y1) {
        for (int f = 0; f < 4; f++) {
            int fx = f == 0 ? 1 : f == 1 ? -1 : 0, fz = f == 2 ? 1 : f == 3 ? -1 : 0;
            String[] up = STENCILS[(i * 3 + f) % STENCILS.length];
            String[] lo = STENCILS[(i * 5 + f + 3) % STENCILS.length];
            int upTop = y1 - 1;                                   // upper picture starts 1 below the brick course
            int loTop = y0 + (y1 - y0) / 2;                       // lower picture at about mid height
            paint(up, upTop, cx, cz, fx, fz, hw);
            if (loTop - lo.length > y0 + 1) paint(lo, loTop, cx, cz, fx, fz, hw);
            // tall light-blue window slits between the pictures (000016): 1 wide x 3 high at u = -2, 0, 2
            int wy = upTop - up.length - 4;
            if (wy - 2 > loTop) for (int u = -2; u <= 2; u += 2) for (int y = wy - 2; y <= wy; y++) {
                if (Math.abs(u) > hw - 1) continue;
                int x = fx != 0 ? cx + fx * hw : cx + u, z = fz != 0 ? cz + fz * hw : cz + u;
                set(x, y, z, "light_blue_stained_glass");
            }
        }
    }

    private void paint(String[] st, int yTop, int cx, int cz, int fx, int fz, int hw) {
        int w = 2 * hw + 1, off = (7 - w) / 2;                    // 5-wide faces use stencil columns 1..5
        for (int row = 0; row < st.length; row++) for (int col = 0; col < w; col++) {
            String b = stencilBlock(st[row].charAt(col + off));
            if (b == null) continue;
            int u = col - hw;
            int x = fx != 0 ? cx + fx * hw : cx + u, z = fz != 0 ? cz + fz * hw : cz + u;
            set(x, yTop - row, z, b);
        }
    }

    // ------------------------------------------------------------------ ribbed curtain walls under the centre

    /** Ragged brown dirt blob (only fills empty cells); used under ribbed fences, balloon pads and the ring. */
    private void dirtBlob(int cx, int cy, int cz, double rad) {
        int R = (int) Math.ceil(rad) + 1;
        for (int u = -R; u <= R; u++) for (int v = -R; v <= R; v++) for (int w = -R - 2; w <= R; w++) {
            double dy = w > 0 ? w / 0.8 : w / 1.4;
            double d = Math.sqrt(u * u + v * v + dy * dy) / rad + (Noise.value2((cx + u) * 0.5, (cz + v + w) * 0.5, SEED + 83) - 0.5) * 0.35;
            if (d > 1) continue;
            int x = cx + u, y = cy + w, z = cz + v;
            double t = h(x, y, z, 85);
            setIfAir(x, y, z, t < 0.55 ? DIRT : t < 0.85 ? DIRT_DARK : "rooted_dirt");
        }
    }

    /**
     * Short ribbed fence (blue posts alternating with white slats and a moss band) with a stone-brick walkway on top:
     * one per ring segment at r 45, standing on a dirt lump (MASTER front crop, sb-2 frame 000016).
     */
    private void ribbedArc(double a0, boolean chest) {
        double R = 45;
        int top = 6 + (int) (h((int) a0, 9, 0, 37) * 4);
        for (double a = a0 - 6; a <= a0 + 6; a += 0.4) {
            for (double r = R - 1; r <= R + 2.0; r += 0.5) {
                int x = px(a, r), z = pz(a, r);
                if (r <= R + 0.5) {
                    int col = (int) Math.floor(a * Math.PI / 180 * R);
                    boolean proud = (col & 1) == 0;
                    int bottom = top - 9 - (int) Math.round(h(col, 0, (int) a0, 37) * 5) - (proud ? 1 : 0);
                    if (r < R - 0.5 && !proud) continue;
                    for (int y = bottom; y <= top; y++) {
                        String b;
                        if (Math.floorMod(col, 3) == 0) b = BLUE;                                           // full-height blue rib
                        else if (y == top - 6 || (y == top - 5 && h(col, 2, (int) a0, 41) < 0.5)) b = MOSS;  // moss band
                        else b = "smooth_quartz";
                        set(x, y, z, b);
                    }
                } else {
                    set(x, top, z, BRICK);
                    set(x, top - 1, z, WALL);
                }
            }
        }
        dirtBlob(px(a0, R), top - 12, pz(a0, R), 3);
        if (!chest) return;
        int cx = px(a0, R + 1), cz = pz(a0, R + 1);
        set(cx, top + 1, cz, CHEST + "[facing=" + inwardFacing(cx, cz) + "]");
        m.chests.add(new SkyModel.Chest(cx, top + 1, cz, "mid", "mid"));
    }

    // ------------------------------------------------------------------ balloons

    // {angle, radius, underside y}: irregular like MASTER (angles stay >= 10 degrees from every tower at 15 + 30i)
    static final int[][] BALLOONS = {
        {0, 36, 33}, {33, 29, 38}, {62, 40, 31}, {92, 33, 36}, {152, 38, 34},
        {178, 30, 39}, {212, 41, 32}, {240, 34, 37}, {270, 39, 30}, {330, 31, 35}};

    private void balloon(int k) {
        double a = BALLOONS[k][0];
        int ax = px(a, BALLOONS[k][1]), az = pz(a, BALLOONS[k][1]);
        int bottom = BALLOONS[k][2];
        int padY = 3 - (k % 3);
        // anchor pad: 3x3 smooth stone with a stone centre and a dirt underside (render: small square pads)
        for (int u = -1; u <= 1; u++) for (int v = -1; v <= 1; v++) {
            set(ax + u, padY, az + v, u == 0 && v == 0 ? PLAZA2 : WALL);
            set(ax + u, padY - 1, az + v, DIRT);
        }
        dirtBlob(ax, padY - 3, az, 2);                         // MASTER: every pad has a brown lump beneath
        for (int y = padY + 1; y < bottom - 1; y++) setIfAir(ax, y, az, STRING);
        // knot: 3x3 then the 9x9x9 cube (never overwrites a tower)
        for (int u = -1; u <= 1; u++) for (int v = -1; v <= 1; v++) setIfAir(ax + u, bottom - 1, az + v, RED);
        int s = 4;
        for (int y = bottom; y <= bottom + 2 * s; y++) for (int u = -s; u <= s; u++) for (int v = -s; v <= s; v++) {
            setIfAir(ax + u, y, az + v, RED);
        }
        // white "Y" set flush into the +Z face (a proud Y read as antlers from below): junction a little left of and
        // above the face centre, one arm to the upper-left corner, one to the right edge, one down (MASTER, zoomed)
        int fz = az + s;
        int jx = ax - 1, jy = bottom + s + 1;
        set(jx, jy, fz, HIGHLIGHT);
        for (int i = 1; i <= 3; i++) {
            set(jx - i, jy + i, fz, HIGHLIGHT);
            set(jx + i, jy, fz, HIGHLIGHT);
            set(jx + i + 1, jy, fz, HIGHLIGHT);
            set(jx, jy - i, fz, HIGHLIGHT);
        }
    }

    // ------------------------------------------------------------------ the ring trough

    /** How far the ring floor sags below {@link #Y_RING_FLOOR} at angle {@code a}: 0 at the white platforms, 4 mid-segment. */
    static int sagAt(double a) {
        double t = Math.max(0, angDiff(a, Math.round(a / 36.0) * 36.0) * Math.PI / 180 * CAGE_R - 9) / (18 * Math.PI / 180 * CAGE_R - 9);
        return (int) Math.round(4 * Math.sin(Math.min(1, t) * Math.PI / 2));
    }

    private void ring() {
        int R = (int) Math.ceil(RING_OUT) + 1;
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            double r = Math.sqrt(x * x + z * z);
            if (r < RING_IN || r > RING_OUT) continue;
            double a = angleOf(x, z);
            int sag = sagAt(a);
            int fl = Y_RING_FLOOR - sag;
            double rag = Noise.value2(a * 0.5, r * 0.4, SEED + 51);
            if (r > RING_OUT - 1.0) {                                           // outer wall, 1 thick
                int bottom = fl - 6 - (int) Math.round(rag * 4);
                // grey parapet fl..fl+3, brown dirt face below it (MASTER: brown outer face under the wall)
                for (int y = bottom; y <= fl + 3; y++) set(x, y, z, y >= fl ? WALL : DIRT);
            } else if (r < RING_IN + 1.0) {                                     // inner kerb
                int bottom = fl - 6 - (int) Math.round(rag * 4);
                int topY = fl + 1;
                for (int y = bottom; y < topY; y++) set(x, y, z, DIRT);
                if (h(x, 0, z, 91) < 0.4) {                                     // green kerb top in places
                    set(x, topY, z, MOSS);
                    set(x, topY + 1, z, "short_grass");
                } else set(x, topY, z, WALL);
            } else {                                                            // dirt bed
                int bottom = fl - 5 - (int) Math.round(rag * 6);
                for (int y = bottom; y <= fl; y++) {
                    String b = DIRT;
                    if (y == fl) {
                        double p = Noise.value2(x * 0.3, z * 0.3, SEED + 53);
                        if (p > 0.74) b = DIRT_LIGHT; else if (p < 0.38) b = DIRT_DARK;
                        double g = Noise.value2(x * 0.45, z * 0.45, SEED + 57);
                        if (g > 0.72) {
                            b = "grass_block";
                            double q = h(x, 0, z, 59);
                            if (q < 0.6) set(x, fl + 1, z, "short_grass"); else if (q < 0.8) set(x, fl + 1, z, "fern");
                        }
                    }
                    set(x, y, z, b);
                }
            }
        }
        // hanging dirt lumps under every segment (MASTER: thick ragged dirt mass under the ring)
        for (int k = 0; k < DRUMS; k++) for (int j = 0; j < 2; j++) {
            double a = 36 * k + 12 + 12 * j;
            dirtBlob(px(a, 60), Y_RING_FLOOR - sagAt(a) - 7, pz(a, 60), 3 + j);
        }
        ringProps();
    }

    /** Mossy stone stubs, mud-brick crates, moss patches and lamp posts in the trough (render + frame 000034). */
    private void ringProps() {
        for (int k = 0; k < DRUMS; k++) {
            for (int j = 0; j < 4; j++) {
                double a = 36 * k + 8 + j * 5.5 + h(k, j, 0, 61) * 2.5;
                double r = 57.5 + h(k, j, 1, 61) * 5;
                int x = px(a, r), z = pz(a, r);
                int kind = (k + j) % 4;
                int fl = Y_RING_FLOOR - sagAt(a);
                int y = fl + 1;
                if (kind == 0) {                       // mossy stone stub 2x2, 2-3 high, moss on top, fern above
                    int hh = 2 + (int) (h(k, j, 2, 61) * 2);
                    for (int u = 0; u <= 1; u++) for (int v = 0; v <= 1; v++) {
                        for (int yy = y; yy < y + hh; yy++)
                            set(x + u, yy, z + v, h(x + u, yy, z + v, 63) < 0.5 ? "mossy_cobblestone" : "mossy_stone_bricks");
                        set(x + u, y + hh, z + v, MOSS);
                    }
                    set(x, y + hh + 1, z, "fern");
                } else if (kind == 1) {                // crates
                    set(x, y, z, CRATE);
                    set(x + 1, y, z, "packed_mud");
                    if (h(k, j, 3, 61) < 0.5) set(x, y + 1, z, CRATE);
                } else if (kind == 2) {                // lamp post
                    for (int yy = y; yy < y + 4; yy++) set(x, yy, z, STRING);
                    set(x, y + 4, z, "lantern");
                } else {                               // moss patch
                    for (int u = -1; u <= 1; u++) for (int v = -1; v <= 1; v++)
                        if (h(x + u, 0, z + v, 65) < 0.6) set(x + u, fl, z + v, MOSS);
                    set(x, y, z, "fern");
                }
            }
        }
    }

    // ------------------------------------------------------------------ cage towers + white platforms

    private void cageTower(int k) {
        double a = 36.0 * k;
        int cx = px(a, CAGE_R), cz = pz(a, CAGE_R);
        // white platform over the trough: bright white octagon that follows the ring (MASTER front crop, frame 000512)
        for (int u = -12; u <= 12; u++) for (int v = -12; v <= 12; v++) {
            int x = cx + u, z = cz + v;
            double r = Math.sqrt(x * x + z * z);
            double across = r - CAGE_R;                                        // radial offset
            double along = Math.toRadians(angDiff(angleOf(x, z), a)) * CAGE_R; // distance along the ring
            if (r < RING_IN - 0.5 || r > RING_OUT + 0.5) continue;
            double o = Math.abs(along) + Math.abs(across) * 0.8;               // octagon metric
            if (along > 9.5 || o > 12) continue;
            boolean edge = along > 8.5 || o > 11 || r < RING_IN + 0.5 || r > RING_OUT - 0.5;
            if (edge) { set(x, Y_WHITE - 1, z, BRICK); set(x, Y_WHITE - 2, z, BRICK); }
            else {
                set(x, Y_WHITE, z, h(x, 0, z, 93) < 0.8 ? "white_concrete" : "calcite");   // MASTER: near-white top
                set(x, Y_WHITE - 1, z, BRICK); set(x, Y_WHITE - 2, z, "stone");
            }
        }
        // the trough under the platform stays open: clear the space between floor and platform
        // blue pillar 3x3 from the trough floor up through the platform to the deck
        for (int y = Y_RING_FLOOR + 1; y <= Y_CAGE_DECK + 1; y++)
            for (int u = -1; u <= 1; u++) for (int v = -1; v <= 1; v++)
                set(cx + u, y, cz + v, ((y & 1) == 0 && (u == 0 || v == 0)) ? "light_blue_concrete" : BLUE);
        // ladder on the outward face, through a hole in the platform (renders: yellow ladder up the pillar)
        int ox = px(a, CAGE_R + 2) - cx, oz = pz(a, CAGE_R + 2) - cz;
        int lx, lz;
        String facing;
        if (Math.abs(ox) >= Math.abs(oz)) { lx = cx + (ox > 0 ? 2 : -2); lz = cz; facing = ox > 0 ? "east" : "west"; }
        else { lx = cx; lz = cz + (oz > 0 ? 2 : -2); facing = oz > 0 ? "south" : "north"; }
        for (int y = Y_RING_FLOOR + 1; y < Y_CAGE_DECK; y++) set(lx, y, lz, LADDER + "[facing=" + facing + "]");
        // deck: 9x9, stone-brick frame, polished diorite inside (frames 000034, 000038)
        for (int u = -4; u <= 4; u++) for (int v = -4; v <= 4; v++) {
            if (Math.abs(u) <= 1 && Math.abs(v) <= 1) continue;
            int x = cx + u, z = cz + v;
            if (x == lx && z == lz) continue;              // ladder hole
            boolean rim = Math.abs(u) == 4 || Math.abs(v) == 4;
            set(x, Y_CAGE_DECK, z, rim ? BRICK : "white_concrete");
            set(x, Y_CAGE_DECK - 1, z, BRICK);
        }
        // small dark-grey plinth round the pillar above the deck, under the bars (sb-2 000016)
        for (int u = -1; u <= 1; u++) for (int v = -1; v <= 1; v++)
            if (u != 0 || v != 0) set(cx + u, Y_CAGE_DECK + 1, cz + v, "polished_andesite");
        // iron-bar cage on the pillar top with a white cap
        for (int y = Y_CAGE_DECK + 2; y <= Y_CAGE_DECK + 4; y++)
            for (int u = -1; u <= 1; u++) for (int v = -1; v <= 1; v++)
                if (u != 0 || v != 0) set(cx + u, y, cz + v, BARS);
        for (int u = -1; u <= 1; u++) for (int v = -1; v <= 1; v++) set(cx + u, Y_CAGE_DECK + 5, cz + v, CAP);
        // chest at the pillar foot in the trough (frame 000032)
        int bx = px(a, CAGE_R - 2) , bz = pz(a, CAGE_R - 2);
        if (Math.abs(bx - cx) <= 1 && Math.abs(bz - cz) <= 1) { bx = px(a, CAGE_R - 3); bz = pz(a, CAGE_R - 3); }
        set(bx, Y_RING_FLOOR + 1, bz, CHEST + "[facing=" + inwardFacing(bx, bz) + "]");
        m.chests.add(new SkyModel.Chest(bx, Y_RING_FLOOR + 1, bz, "outer", "outer"));
        m.islands.add(new SkyModel.Island("cage" + k, Theme.RUBBLE, "metro_cage", cx, Y_WHITE, cz, 8));
    }

    // ------------------------------------------------------------------ spawn drums

    private void drum(int k, int wedge) {
        double a = 36.0 * k;
        int cx = px(a, DRUM_R), cz = pz(a, DRUM_R);
        int R = (int) Math.ceil(DRUM_RAD) + 1;
        for (int u = -R; u <= R; u++) for (int v = -R; v <= R; v++) {
            double d = Math.sqrt(u * u + v * v);
            if (d > DRUM_RAD) continue;
            int x = cx + u, z = cz + v;
            // ---- lower deck (spawn floor y = 0)
            // white grid over glass round the tube (000024: white lines, the brown underside showing through the cells)
            String floor = d < 0.5 ? "soul_sand" : d < 3.6 ? ((Math.floorMod(u, 2) == 0 || Math.floorMod(v, 2) == 0) ? "white_concrete" : "glass")
                    : (h(x, 0, z, 71) < 0.3 ? "stone" : DECK);
            set(x, 0, z, floor);
            boolean rim = d > DRUM_RAD - 1.2;
            set(x, -1, z, rim ? (((int) Math.floor(angleOf(u, v) / 12)) % 3 == 0 ? GLASS : PLANK) : PLANK);
            if (rim) set(x, -2, z, PLANK);                                  // rim 2 deep (MASTER: thick brown band)
            else if (d < DRUM_RAD - 2) set(x, -2, z, "dark_oak_planks");
            if (d < DRUM_RAD - 4.5) set(x, -3, z, DIRT);
            // ---- roof (y 7..8): spruce rim below, stone bands on top (render drum tops)
            set(x, Y_DRUM_TOP, z, d < 0.5 ? "water" : d < 3.4 ? "glass" : PLANK);
            String roof;
            if (d < 0.5) roof = "glass";
            else if (d < 1.5) roof = "glass";
            else if (d < 3.4) roof = (Math.floorMod(u, 2) == 0 || Math.floorMod(v, 2) == 0) ? "white_concrete" : "gray_stained_glass";
            else if (d < 5.0) roof = WALL;
            else if (d < 7.2) roof = DECK_DARK;
            else roof = WALL;
            set(x, Y_DRUM_TOP + 1, z, roof);
        }
        // posts: eight 1x1 stripped spruce posts round the water column (frames 000020, 000030: about as wide as
        // the water column; the render reads thicker, see METRO_BUILD.md)
        for (int p = 0; p < 8; p++) {
            double pa = a + 22.5 + 45 * p;
            int x0 = cx + px(pa, 5.5), z0 = cz + pz(pa, 5.5);
            for (int y = 1; y < Y_DRUM_TOP; y++) set(x0, y, z0, POST);
        }
        // iron-bar rail round the deck edge, open on the ring side so players drop into the trough (000030, 000855)
        int lx = Integer.MIN_VALUE, lz = 0;
        for (double t = 0; t < 360; t += 2) {
            // direction from the drum towards the map centre is angle a + 180
            if (angDiff(t, a + 180) < 40) { lx = Integer.MIN_VALUE; continue; }
            int x = cx + (int) Math.round(-Math.sin(Math.toRadians(t)) * (DRUM_RAD - 0.6));
            int z = cz + (int) Math.round(Math.cos(Math.toRadians(t)) * (DRUM_RAD - 0.6));
            // no diagonal-only steps: iron bars only join edge to edge, so fill the corner (audit 2)
            if (lx != Integer.MIN_VALUE && x != lx && z != lz) setIfAir(x, 1, lz, BARS);
            setIfAir(x, 1, z, BARS);
            lx = x;
            lz = z;
        }
        // water column in a glass tube from the deck to the roof (000020, 000024), bubbles from the soul sand: the water
        // (y 1..7) is turned into bubble_column[drag=false] by Settle, as a block update would
        for (int y = 1; y < Y_DRUM_TOP; y++) for (int u = -1; u <= 1; u++) for (int v = -1; v <= 1; v++) {
            int d = Math.abs(u) + Math.abs(v);
            if (d == 0) set(cx + u, y, cz + v, "water");
            else if (d == 1) set(cx + u, y, cz + v, "glass");
        }
        // TNT against two posts (000024) and the team chest (000853)
        set(cx + px(a + 90, 5.5), 1, cz + pz(a + 90, 5.5), "tnt");
        set(cx + px(a - 90, 5.5), 1, cz + pz(a - 90, 5.5), "tnt");
        int bx = cx + px(a + 135, 6.5), bz = cz + pz(a + 135, 6.5);
        set(bx, 1, bz, CHEST + "[facing=" + inwardFacing(-px(a + 135, 6.5), -pz(a + 135, 6.5)) + "]");
        m.chests.add(new SkyModel.Chest(bx, 1, bz, "spawn", wedge >= 0 ? "spawn:" + wedge : "outer"));
        m.islands.add(new SkyModel.Island("drum" + k, Theme.SPAWN, "metro_drum", cx, 0, cz, (int) DRUM_RAD));
    }

    private void spawnsOnDrum(int wedge, int drum) {
        double a = drum * 36.0;
        int cx = px(a, DRUM_R), cz = pz(a, DRUM_R);
        float yaw = (float) ((a + 180) % 360);
        if (yaw > 180) yaw -= 360;
        // four spots in the gaps between the posts (posts stand at a+22.5+45k), two on the ring side
        double[][] spots = {{180, 3.6}, {180, 6.8}, {135, 4.0}, {225, 4.0}};
        for (double[] sp : spots) {
            double t = a + sp[0];
            m.spawns.add(new SkyModel.Spawn(wedge, cx + px(t, sp[1]) + 0.5, 1, cz + pz(t, sp[1]) + 0.5, yaw));
        }
    }

    // ------------------------------------------------------------------ bounds + notes

    private void finish() {
        int[] b = {Integer.MAX_VALUE, Integer.MIN_VALUE};
        double[] r = {0};
        m.blocks.forEach((x, y, z, s) -> {
            b[0] = Math.min(b[0], y);
            b[1] = Math.max(b[1], y);
            r[0] = Math.max(r[0], x * x + z * z);
        });
        m.minY = b[0];
        m.maxY = b[1];
        m.mapRadius = (int) Math.ceil(Math.sqrt(r[0]));
        m.spawnRadius = DRUM_R;
        m.midRadius = (int) Math.round(CONC_R);
        m.islands.add(new SkyModel.Island("plaza", Theme.MID, "metro_plaza", 0, Y_PLAZA, 0, (int) PLAZA_R));
        m.notes.put("map", "Metro (MCC Sky Battle, Revised) - recreation; map by Noxcrew / Minecraft Championship");
        m.notes.put("centre.y", String.valueOf(Y_CONC));    // concourse top (spectator / border centre)
        m.notes.put("map.name", "Metro");
        m.notes.put("metro.drums", String.valueOf(DRUMS));
        m.notes.put("metro.chests", String.valueOf(m.chests.size()));
    }
}
