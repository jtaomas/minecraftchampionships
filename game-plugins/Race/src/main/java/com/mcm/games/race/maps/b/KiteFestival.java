package com.mcm.games.race.maps.b;

import com.mcm.games.race.maps.b.KiteCourse.Hole;
import com.mcm.games.race.maps.b.KiteCourse.K;
import com.mcm.games.race.maps.b.KiteCourse.Piece;
import com.mcm.games.race.maps.b.KiteCourse.Screen;
import com.mcm.games.race.maps.b.KiteCourse.Tube;
import com.mcm.games.race.maps.b.util.G;
import com.mcm.games.race.maps.b.util.Noise;
import com.mcm.games.race.maps.b.util.Noise.Pal;
import com.mcm.games.race.model.Kit;
import com.mcm.games.race.model.MapFeatures;
import com.mcm.games.race.model.MapType;
import com.mcm.games.race.model.TgMap;
import com.mcm.games.race.model.TgMapData;
import com.mcm.games.race.model.TgMapData.Pos;
import com.mcm.games.race.model.TgMapData.Region;
import com.mcm.games.race.model.TgMapData.Spawn;

import java.util.ArrayList;
import java.util.List;

import static com.mcm.games.race.maps.b.KiteCourse.FIELD_Y;
import static com.mcm.games.race.maps.b.KiteCourse.FINISH_Z;
import static com.mcm.games.race.maps.b.KiteCourse.GANTRY_Y;
import static com.mcm.games.race.maps.b.KiteCourse.HW;
import static com.mcm.games.race.maps.b.KiteCourse.LA;
import static com.mcm.games.race.maps.b.KiteCourse.LD;
import static com.mcm.games.race.maps.b.KiteCourse.crestY;
import static com.mcm.games.race.maps.b.KiteCourse.floorY;
import static com.mcm.games.race.maps.b.KiteCourse.hw;

/**
 * Kite Festival (elytra), v3 (KITE_VS_TSF_AUDIT.md). A ~1,400-block elytra course folded into the slot as a quiet rock
 * canyon: four legs and three wide hairpin chambers (a split pillar and two rock arches each), descending from a launch
 * gantry at local y 173 to a landing meadow at y -45. Every gate is a rock wall with a big coloured cave mouth (lime = safe
 * 15x15, orange = fast 9x9 above it, red = hard 3x3 beside it); ten boost rings, eleven air checkpoints, a tunnel split, a ring
 * stack, a mast forest and a finish arch across the whole canyon. The canyon has an invisible hazard lid at crest + 4 and
 * the floor is a crash (per-map floor kills). Leaving the canyon = back to the last checkpoint.
 *
 * <p>Plan data (centre line, widths, altitude profiles, screens, tubes, rings, checkpoints) lives in {@link KiteCourse}.
 */
public final class KiteFestival implements TgMap {

    @Override public String id() { return "kite_festival"; }
    @Override public String displayName() { return "Kite Festival"; }
    @Override public MapType type() { return MapType.ELYTRA; }
    @Override public Kit kit() { return Kit.ELYTRA_FIREWORKS; }

    @Override
    public TgMapData build(long seed) { return generate(seed).d; }

    /** Extra rockets on top of the kit's {@code kit.fireworks} (2): 6 up front; gold refill rings add 2 each (playtest 2). */
    public static final int EXTRA_ROCKETS = 4;

    /** Owner (playtest 2): decoys wander the later part of the map (runtime scatter); off by default (feedback 3). */
    @Override public List<int[]> decoyChickens() { return List.of(); }

    static final Pal GRASS = new Pal("grass_block", 10, "moss_block", 1);
    static final Pal ROCK = new Pal("stone", 5, "andesite", 3, "tuff", 2, "cobblestone", 1);
    /** Strata palettes per course section (audit N4): legs A + turn 1, B + turn 2, C + turn 3, D. No lime / orange / red hues. */
    static final String[][] STRATA = {
            {"smooth_sandstone", "sandstone", "cut_sandstone", "white_terracotta", "light_gray_terracotta"},
            {"stone", "andesite", "tuff", "calcite", "polished_andesite"},
            {"brown_terracotta", "terracotta", "yellow_terracotta", "mud_bricks", "packed_mud"},
            {"deepslate", "tuff", "cobbled_deepslate", "polished_blackstone"}};
    static final String[] BUNTING = {"red_carpet", "yellow_carpet", "light_blue_carpet", "lime_carpet", "magenta_carpet", "orange_carpet"};

    /** Horizontal rock strata: a band every 4 blocks of height (wavy), block per band picked by hash (palette of the section). */
    static String strata(int piece, double s, int y, long seed) {
        int sec = Math.min(3, piece / 2);
        int band = Math.floorDiv(y + (int) Math.round(Noise.fbm2(s * 0.05, y * 0.1, seed + 41) * 3), 4);
        String[] p = STRATA[sec];
        return p[(int) (Noise.hash01(band, sec, 7, seed) * p.length) % p.length];
    }

    public G generate(long seed) {
        TgMapData d = new TgMapData(id(), seed);
        G g = new G(d);
        boolean[][] outside = new boolean[501][501];
        int[][] lid = new int[501][501];   // crest of every canyon / wall column (Integer.MIN_VALUE = outside), for the hazard lid
        canyon(g, outside, lid);
        for (int i = 0; i < KiteCourse.SCREENS.size(); i++) screen(g, KiteCourse.SCREENS.get(i), i);
        for (Tube t : KiteCourse.TUBES) tube(g, t);
        for (KiteCourse.Ring r : KiteCourse.RINGS) if (r.freestanding()) ringFrame(g, r);
        gantry(g);
        field(g);
        g.scenery = true;
        floorProps(g);
        skyKites(g);
        for (int i = 0; i < KiteCourse.SCREENS.size(); i++) gateDeco(g, KiteCourse.SCREENS.get(i), i);
        crestStrings(g);
        skyDecor(g);
        signboard(g);
        g.scenery = false;
        hazards(d, outside, lid);

        d.voidY = FIELD_Y - 20;
        d.playBounds = Region.of(-250, -60, -250, 250, 200, 250);
        d.extraItems.add("minecraft:firework_rocket:" + EXTRA_ROCKETS);
        d.overviewPoints.add(new Spawn(LA, GANTRY_Y + 6, -6.5, 0f, 18f));
        d.overviewPoints.add(new Spawn(0.5, 195, -40.5, 0f, 55f));
        d.notes.put("course", String.format("~%.0f blocks of centre line, gantry y %d -> meadow y %d, 4 legs + 3 wide hairpin chambers, %d gates",
                KiteCourse.LEN, GANTRY_Y, FIELD_Y, KiteCourse.SCREENS.size()));
        d.notes.put("safeLine", "EASY: lime 15x15 openings (13-wide mast slots), outside of the hairpins, 15x15 tunnel");
        d.notes.put("fastLine", "MEDIUM: orange 9x9 openings directly above the lime, inside of the hairpins, 7x7 tunnel; HARD: red 3x3 rings beside the lime (fire from the ring stack on) and 1-wide mast slits");
        d.notes.put("finish", "a full-canyon arch at leg D z " + FINISH_Z + ": the finish volume is the whole cross-section (5 deep), the floor sends you back before it");
        d.notes.put("crash", "crash kills (owner, feedback 3): a wall slam, a nose dive or a big fall = back to the last checkpoint (config elytra.*)");
        d.notes.put("rockets", "kit " + 2 + " + " + EXTRA_ROCKETS + " extra (TgMapData.extraItems); +" + REFILL + " per gold refill ring (" + String.join(", ", REFILL_SCREENS) + "); topped up to " + KiteCourse.MIN_ROCKETS + " at every checkpoint");
        d.notes.put("features", feats().movers.size() + " movers (portcullises, gate pendulums, hairpin pendulums, windmill), " + "no line-bonus points (hard openings give +" + REFILL + " rockets), "
                + KiteCourse.CPS.size() + " air checkpoints, " + KiteCourse.RINGS.size() + " boost rings, " + feats().refills.size() + " refill openings");
        d.hazardBlocks.add("minecraft:fire");
        d.notes.put("failure", "touching the canyon floor = back to the last checkpoint (in the air); leaving the canyon or climbing above the lid = back to the last checkpoint");
        g.finish();
        return g;
    }

    // ------------------------------------------------------------------ canyon: floor + rock walls

    private void canyon(G g, boolean[][] outside, int[][] lid) {
        for (int x = -250; x <= 250; x++)
            for (int z = -250; z <= 250; z++) {
                double[] n = KiteCourse.nearest(x + 0.5, z + 0.5);
                double s = n[0], dist = n[1], cap = n[3];
                Piece p = KiteCourse.PIECES.get((int) n[2]);
                double bw = p.arc() ? 1.6 : 1.0, h = hw(s);
                boolean in = cap == 0 && dist <= h;
                boolean wall = !in && (cap == 0 ? dist <= h + bw : cap <= 3 && dist <= h + bw);
                lid[x + 250][z + 250] = Integer.MIN_VALUE;
                if (in) { floorCol(g, x, z, s, (int) n[2]); lid[x + 250][z + 250] = crestY(s); }
                else if (wall) { wallCol(g, x, z, s, (int) n[2]); lid[x + 250][z + 250] = crestY(s); }
                else outside[x + 250][z + 250] = cap > 0 ? cap > 4 || dist > h + 2.5 : dist > h + 2.5;
            }
    }

    private static boolean interior(int x, int z) {
        double[] n = KiteCourse.nearest(x + 0.5, z + 0.5);
        return n[3] == 0 && n[1] <= hw(n[0]);
    }

    private void floorCol(G g, int x, int z, double s, int piece) {
        int f = floorY(s), c = crestY(s);
        g.set(x, f, z, GRASS.at(x, f, z, g.seed));
        double r = g.rnd(x, f, z, 3);
        if (r < 0.06) g.set(x, f + 1, z, r < 0.025 ? "short_grass" : r < 0.035 ? "poppy" : r < 0.045 ? "dandelion" : r < 0.053 ? "cornflower" : "oxeye_daisy");
        // the floor steps down along the course: fill the riser so the meadow never shows a crack
        int fn = floorY(s + 1.5);
        if (fn < f) g.set(x, f - 1, z, "dirt");
        // split pillar: a rock column from the floor to the crest on the centre line of a hairpin (audit N5)
        for (double[] pl : KiteCourse.pillars()) {
            double dd = Math.hypot(x + 0.5 - pl[0], z + 0.5 - pl[1]);
            if (dd > KiteCourse.PILLAR_R) continue;
            Piece tp = KiteCourse.PIECES.get(piece);
            double rad = Math.hypot(x + 0.5 - tp.cx(), z + 0.5 - tp.cz());
            // outer face (away from the turn centre = the safe line side) glows lime, inner face (fast line side) glows orange
            double a = Math.atan2(z + 0.5 - pl[1], x + 0.5 - pl[0]), b = Math.atan2(pl[1] - tp.cz(), pl[0] - tp.cx());
            boolean aligned = Math.abs(Math.atan2(Math.sin(a - b), Math.cos(a - b))) < 0.45 && dd > KiteCourse.PILLAR_R - 1.3;
            boolean antiAligned = Math.abs(Math.atan2(Math.sin(a - b - Math.PI), Math.cos(a - b - Math.PI))) < 0.45 && dd > KiteCourse.PILLAR_R - 1.3;
            String face = aligned ? "verdant_froglight" : antiAligned ? "ochre_froglight" : null;
            for (int y = f + 1; y <= c; y++) g.set(x, y, z, face != null && Math.floorMod(y, 3) != 0 ? face : strata(piece, s, y, g.seed));
            if (dd > KiteCourse.PILLAR_R - 1.5 && g.rnd(x, 0, z, 11) < 0.5)
                for (int y = c - 1, k = 0; k < 4 + (int) (g.rnd(x, 1, z, 12) * 6); y--, k++) vineAround(g, x, y, z, pl);
        }
        // rock arch (a roof moment): solid from archBottom to the crest, wall to wall, 6 deep along s
        if (KiteCourse.inArch(s)) {
            int y0 = (int) Math.ceil(KiteCourse.archBottom(s));
            for (int y = y0; y <= c; y++) g.set(x, y, z, strata(piece, s, y, g.seed));
            double q = g.rnd(x, 0, z, 13);
            if (q < 0.18) for (int k = 1, len = 2 + (int) (g.rnd(x, 1, z, 14) * 4); k <= len; k++) g.set(x, y0 - k, z, "vine[up=true]");
            else if (q < 0.215) { g.set(x, y0 - 1, z, "pointed_dripstone[thickness=frustum,vertical_direction=down]"); g.set(x, y0 - 2, z, "pointed_dripstone[thickness=tip,vertical_direction=down]"); }
        }
    }

    /** A vine on a pillar face: placed in the free cell next to the pillar column, facing it. */
    private void vineAround(G g, int x, int y, int z, double[] pl) {
        int[][] nb = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
        String[] face = {"west", "east", "north", "south"};   // the vine's face towards the pillar block
        for (int i = 0; i < 4; i++) {
            int nx = x + nb[i][0], nz = z + nb[i][2];
            if (Math.hypot(nx + 0.5 - pl[0], nz + 0.5 - pl[1]) <= KiteCourse.PILLAR_R) continue;
            if (g.get(nx, y, nz) == null) { g.set(nx, y, nz, "vine[" + face[i] + "=true]"); return; }
        }
    }

    private void wallCol(G g, int x, int z, double s, int piece) {
        int f = floorY(s), c = crestY(s), fb = floorY(s + 4) - 2;
        double nz = Noise.fbm2(s * 0.08, piece * 7.0, g.seed + 41);
        int mossTop = f + 5 + (int) Math.round(nz * 2);
        for (int y = fb; y <= c; y++) g.set(x, y, z, y == mossTop ? "moss_block" : strata(piece, s, y, g.seed));
        // the only decoration, like TSF's vine curtains: a vine on the canyon face every ~12 columns, 3-8 down from the crest
        if (g.rnd(x, 0, z, 21) < 1 / 12.0) {
            int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            String[] face = {"west", "east", "north", "south"};   // face of a vine in the neighbour cell that touches this wall block
            int len = 3 + (int) (g.rnd(x, 1, z, 22) * 6);
            for (int i = 0; i < 4; i++) {
                if (!interior(x + nb[i][0], z + nb[i][1])) continue;
                for (int k = 1; k <= len; k++) g.set(x + nb[i][0], c - k, z + nb[i][1], "vine[" + face[i] + "=true]");
                break;
            }
        }
    }

    // ------------------------------------------------------------------ rock screens with coloured cave mouths

    private void screen(G g, Screen sc, int idx) {
        double s = sc.s();
        int f = floorY(s), c = crestY(s), z = sc.z(), piece = sc.leg() * 2;
        double lx = KiteCourse.legX(sc.leg());
        double hws = hw(s);
        int xa = (int) Math.floor(lx - hws - 1), xb = (int) Math.floor(lx + hws + 1);
        for (int x = xa; x <= xb; x++)
            for (int y = f + 1; y <= c; y++) {
                String b;
                Hole in = null;
                int frame = 0;   // distance (Chebyshev) outside the nearest opening: 1 glow ring, 2 colour ring, 3 outline
                for (Hole h : sc.holes()) {
                    int m = dist(h, x, y, f, c);
                    if (m == 0) { in = h; frame = 0; break; }
                    if (m <= 3 && (in == null || m < frame)) { frame = m; in = h; }
                }
                if (in != null && frame == 0) { g.set(x, y, z, null); continue; }
                boolean slotTop = in != null && in.slot() && y == c;
                if (in != null && !slotTop) {
                    b = frameBlock(sc, in, frame, x, y, s, piece, g.seed);
                } else if (sc.style() == 1) {
                    int m3 = Math.floorMod(x, 3);
                    b = y == c ? "stripped_spruce_log[axis=x]"
                            : m3 == 0 ? (Math.floorMod(y, 7) == 0 ? "shroomlight" : "stripped_spruce_log") : strata(piece, s, y, g.seed);
                } else b = strata(piece, s, y, g.seed);   // a rock wall with a cave mouth
                g.set(x, y, z, b);
            }
    }

    /** Chebyshev distance of cell (x, y) outside opening h (0 = inside). */
    static int dist(Hole h, int x, int y, int f, int c) {
        int y0 = h.slot() ? f + 1 : h.y0(), y1 = h.slot() ? c - 1 : h.y0() + h.h() - 1;
        int dx = x < h.x0() ? h.x0() - x : x > h.x0() + h.w() - 1 ? x - (h.x0() + h.w() - 1) : 0;
        int dy = y < y0 ? y0 - y : y > y1 ? y - y1 : 0;
        return Math.max(dx, dy);
    }

    /** Line colours (feedback 3, one colour language everywhere): {wool, glow block, flag / glass}. */
    public static String[] tierCol(K k) {
        return switch (k) {
            case SAFE -> new String[]{"lime_wool", "verdant_froglight", "lime_terracotta"};
            case FAST -> new String[]{"orange_wool", "ochre_froglight", "orange_terracotta"};
            case NEEDLE, BRUTAL -> new String[]{"red_wool", "pearlescent_froglight", "red_terracotta"};
            case FINISH -> new String[]{"white_wool", "sea_lantern", "white_terracotta"};
        };
    }

    /**
     * Fire framing (owner, feedback 3: "start off with little amounts of fire"): none in the first half, the hard
     * rings from the ring stack on, and the medium rings too from swing 3 on.
     */
    public static boolean fireHole(Screen sc, Hole h) {
        if (h.slot() || h.k() == K.FINISH || h.k() == K.SAFE) return false;
        double s = sc.s();
        return (h.k().tier == 2 && s >= screen("ring stack").s()) || (h.k().tier == 1 && s >= screen("swing 3").s());
    }

    /** Lime frame (audit N3): solid froglight, lime terracotta, then the wall's own rock (a lit cave mouth); orange / red keep the black outline. */
    private String frameBlock(Screen sc, Hole h, int m, int x, int y, double s, int piece, long seed) {
        String[] col = tierCol(h.k());
        boolean lime = h.k() == K.SAFE;
        if (m == 1) {
            if (fireHole(sc, h)) return "fire";
            if (lime) return "verdant_froglight";
            boolean glow = h.k() == K.FINISH || h.w() <= 3 || ((x + y) & 1) == 0;
            return glow ? col[1] : col[0];
        }
        if (m == 2) return goldFrame(sc, h) ? (((x + y) & 1) == 0 ? "gold_block" : "glowstone") : lime ? "lime_terracotta" : col[0];
        return lime ? strata(piece, s, y, seed) : h.k() == K.FINISH ? col[1] : "black_wool";
    }

    /**
     * Gate framing (scenery): a crossbeam over the canyon 8 blocks before every gate and lantern poles on the wall tops
     * at the gate itself (crest + 1 .. + 3: nothing decorative sits inside the hazard lid).
     */
    private void gateDeco(G g, Screen sc, int idx) {
        int dir = sc.leg() == 0 || sc.leg() == 2 ? -1 : 1;   // approach side of the plane
        int zb = sc.z() + dir * 8;
        double sb = KiteCourse.sOn(sc.leg(), zb);
        int cb = crestY(sb);
        double lx = KiteCourse.legX(sc.leg());
        double line = Math.max(KiteCourse.safeY(sb), KiteCourse.fastY(sb));
        for (Hole h : sc.holes()) if (!h.slot()) line = Math.max(line, h.y0() + h.h());
        double hwB = hw(sb);
        int xa = (int) Math.floor(lx - hwB - 1), xb = (int) Math.floor(lx + hwB + 1);
        if (cb - line >= 10)
            for (int x = xa; x <= xb; x++) {
                g.set(x, cb, zb, "stripped_dark_oak_log[axis=x]");
                if ((x & 1) == 0) g.set(x, cb + 1, zb, BUNTING[Math.floorMod(x / 2 + idx, BUNTING.length)]);
            }
        int c = crestY(sc.s());
        double hws = hw(sc.s());
        if (c + 3 <= 180) for (int sd : new int[]{-1, 1}) {
            int px = (int) Math.floor(lx + sd * (hws + 0.6));
            for (int y = c + 1; y <= c + 2; y++) g.set(px, y, sc.z(), "spruce_fence");
            g.set(px, c + 3, sc.z(), "sea_lantern");
        }
    }

    /** Lantern strings across the canyon above the crest between the gates (scenery, never below the crest). */
    private void crestStrings(G g) {
        for (double s = 70; s < KiteCourse.sOn(3, 124) - 10; s += 22) {
            boolean near = false;
            for (Screen sc : KiteCourse.SCREENS) if (Math.abs(sc.s() - s) < 12) near = true;
            if (near) continue;
            double[] c0 = KiteCourse.at(s), c1 = KiteCourse.at(s + 1);
            double hx = c1[0] - c0[0], hz = c1[1] - c0[1], hl = Math.hypot(hx, hz);
            double nx = hz / hl, nz = -hx / hl;
            int cr = crestY(s);
            double hwS = hw(s);
            int n = 24;
            for (int k = 0; k <= n; k++) {
                double t = k / (double) n, off = (t - 0.5) * 2 * (hwS + 0.8);
                double sag = 2.2 * (1 - Math.pow(2 * t - 1, 2));
                int x = (int) Math.floor(c0[0] + nx * off), z = (int) Math.floor(c0[1] + nz * off);
                int y = Math.min(180, (int) Math.round(cr + 3 - sag));
                g.set(x, y, z, "chain");
                if (k % 4 == 2) g.set(x, y - 1, z, k % 8 == 2 ? "lantern[hanging=true]" : BUNTING[Math.floorMod(k / 4 + (int) s, BUNTING.length)].replace("_carpet", "_wool"));
            }
        }
    }

    /**
     * Dead air between the legs (feedback 3; the floating islands and light strings of Hylur, the balloons of a
     * festival): hot-air balloons and floating meadow islands with a tree, outside the canyon (scenery only).
     */
    private void skyDecor(G g) {
        int[][] balloons = {{-112, -170, 150}, {-118, -25, 138}, {-102, 95, 168}, {-6, -150, 95}, {8, 15, 75}, {-4, 150, 105},
                {110, -150, 40}, {104, 40, 25}, {116, 175, 55}, {-225, -120, 172}, {-228, 150, 150}, {228, -140, 30}, {226, 40, 10},
                {-110, 175, 128}, {0, -165, 66}, {110, 140, 12}};
        String[][] env = {{"red_wool", "yellow_wool"}, {"blue_wool", "white_wool"}, {"purple_wool", "yellow_wool"}, {"cyan_wool", "white_wool"},
                {"magenta_wool", "light_blue_wool"}, {"orange_wool", "white_wool"}};
        int i = 0;
        for (int[] b : balloons) {
            if (!clearOfCanyon(b[0], b[1], 9)) continue;
            String[] e = env[i++ % env.length];
            int cx = b[0], cz = b[1], cy = b[2];
            for (int dx = -6; dx <= 6; dx++)
                for (int dz = -6; dz <= 6; dz++)
                    for (int dy = -8; dy <= 7; dy++) {
                        double r = dy >= 0 ? 6 : 6 * Math.sqrt(Math.max(0, 1 - Math.pow(dy / 9.0, 2)));
                        double q = Math.hypot(dx, dz);
                        if (q > r + 0.01 || (dy >= 0 && dx * dx + dz * dz + dy * dy * 0.8 > 37)) continue;
                        if (q < r - 1.3 && dy > -7 && dy < 6) continue;   // hollow shell
                        double ang = Math.atan2(dz, dx);
                        g.set(cx + dx, cy + dy, cz + dz, Math.floorMod((int) Math.floor(ang / (Math.PI / 6)), 2) == 0 ? e[0] : e[1]);
                    }
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) { g.set(cx + dx, cy - 14, cz + dz, "spruce_planks"); if (dx != 0 || dz != 0) g.set(cx + dx, cy - 13, cz + dz, "spruce_slab[type=bottom]"); }
            for (int[] k : new int[][]{{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) g.tether(cx + k[0] + 0.5, cy - 13 + 0.5, cz + k[1] + 0.5, cx + k[0] * 2 + 0.5, cy - 8 + 0.5, cz + k[1] * 2 + 0.5, "chain");
            g.set(cx, cy - 12, cz, "campfire[lit=true]");
        }
        int[][] islands = {{-108, -120, 128}, {-110, 55, 156}, {2, -100, 60}, {-2, 95, 88}, {112, -70, 15}, {108, 105, 45}, {-226, 10, 142},
                {226, 150, -5}, {226, -60, 20}, {-2, -40, 100}};
        int k = 0;
        for (int[] is : islands) {
            if (!clearOfCanyon(is[0], is[1], 10)) continue;
            int cx = is[0], cz = is[1], top = is[2];
            double rad = 6 + (k++ % 3);
            for (int dx = -9; dx <= 9; dx++)
                for (int dz = -9; dz <= 9; dz++) {
                    double q = Math.hypot(dx, dz) + Noise.hash01(cx + dx, 0, cz + dz, g.seed) * 1.2;
                    if (q > rad) continue;
                    int depth = (int) Math.round((rad - q) * 1.3) + 1;
                    for (int y = top - depth; y <= top; y++) g.set(cx + dx, y, cz + dz, y == top ? "grass_block" : y >= top - 2 ? "dirt" : ROCK.at(cx + dx, y, cz + dz, g.seed));
                    double r = g.rnd(cx + dx, top, cz + dz, 9);
                    if (q < rad - 1 && r < 0.25) g.set(cx + dx, top + 1, cz + dz, r < 0.1 ? "short_grass" : r < 0.15 ? "poppy" : r < 0.2 ? "dandelion" : "cornflower");
                }
            // a small blossom tree and a lantern post
            for (int y = top + 1; y <= top + 5; y++) g.set(cx, y, cz, "cherry_log");
            g.ellipsoid(cx + 0.5, top + 7.5, cz + 0.5, 3.2, 2.4, 3.2, new Pal("cherry_leaves[persistent=true,distance=7]", 1));
            g.set(cx + 3, top + 1, cz + 2, "spruce_fence");
            g.set(cx + 3, top + 2, cz + 2, "lantern[hanging=false]");
        }
    }

    /** True if a column disc of radius r round (x, z) stays outside the canyon walls (+2). */
    private static boolean clearOfCanyon(int x, int z, int r) {
        for (int a = 0; a < 16; a++) {
            double t = a * Math.PI / 8;
            double[] n = KiteCourse.nearest(x + Math.cos(t) * r + 0.5, z + Math.sin(t) * r + 0.5);
            if (n[3] == 0 && n[1] <= hw(n[0]) + 4) return false;
            if (n[3] > 0 && n[3] <= 6 && n[1] <= hw(n[0]) + 4) return false;
        }
        double[] n = KiteCourse.nearest(x + 0.5, z + 0.5);
        return !(n[3] == 0 && n[1] <= hw(n[0]) + 4);
    }

    /**
     * Start signage (feedback 3): a board over the canyon ahead of the gantry (above the crest, behind drop 1) with
     * the colour language: EASY in lime, MEDIUM in orange, HARD in red (hard openings give extra rockets, no points).
     */
    private void signboard(G g) {
        int z = 26;
        String[] t = {"EASY", "MEDIUM", "HARD"};
        String[] col = {"lime_wool", "orange_wool", "red_wool"};
        // one board each side of the canyon, outside the walls, facing the gantry (contract box: y <= 180)
        for (int x2 : new int[]{(int) Math.floor(LA - HW - 3), (int) Math.floor(LA + HW + 42)}) {
            int x1 = x2 - 39, top = 179, bot = 160;
            for (int x = x1; x <= x2; x++) for (int y = bot; y <= top; y++) g.set(x, y, z, (x == x1 || x == x2 || y == bot || y == top) ? "dark_oak_planks" : "black_wool");
            for (int x : new int[]{x1 + 2, x2 - 2}) for (int y = bot - 12; y < bot; y++) g.set(x, y, z, "chain[axis=y]");
            int mid = (x1 + x2) / 2;
            for (int i = 0; i < 3; i++) {
                int w = G.textWidth(t[i]);
                g.text(t[i], mid + w / 2, top - 2 - i * 6, z, -1, 0, 1, col[i]);   // a racer looks +Z: text runs towards -X
            }
        }
    }

    // ------------------------------------------------------------------ tunnel tubes

    private void tube(G g, Tube t) {
        boolean safe = t.k() == K.SAFE;
        int th = safe ? 1 : 2;
        for (int z = 63; z <= 131; z++) {
            int x0 = t.x0(z), y0 = t.y0(z), w = t.inner();
            for (int x = x0 - th; x < x0 + w + th; x++)
                for (int y = y0 - th; y < y0 + w + th; y++) {
                    boolean inside = x >= x0 && x < x0 + w && y >= y0 && y < y0 + w;
                    if (inside) { g.set(x, y, z, null); continue; }
                    boolean ringIn = x >= x0 - 1 && x <= x0 + w && y >= y0 - 1 && y <= y0 + w;
                    String b;
                    if (safe) b = Math.floorMod(z, 6) == 0 ? "verdant_froglight" : (y == y0 - 1 ? "moss_block" : "lime_wool");
                    else b = ringIn ? (Math.floorMod(z, 4) == 0 ? "ochre_froglight" : "orange_wool") : "spruce_planks";
                    g.set(x, y, z, b);
                }
        }
    }

    // ------------------------------------------------------------------ launch gantry

    private void gantry(G g) {
        TgMapData d = g.d;
        int y = GANTRY_Y;
        int x1 = (int) Math.floor(LA - HW + 0.5), x2 = (int) Math.floor(LA + HW - 0.5);   // -183 .. -147
        for (int x = x1; x <= x2; x++)
            for (int z = 0; z <= 6; z++) {
                g.set(x, y, z, ((x + z) & 1) == 0 ? "spruce_planks" : "birch_planks");
                d.dropFloor.add(new Pos(x, y, z));
            }
        for (int yy = y + 1; yy <= y + 3; yy++)
            for (int x = x1; x <= x2; x++) { g.set(x, yy, 7, "glass"); d.startBarrier.add(new Pos(x, yy, 7)); }
        g.scenery = true;
        for (int yy = y + 1; yy <= y + 4; yy++) {
            for (int z = -1; z <= 7; z++) { g.set(x1 - 1, yy, z, "glass"); g.set(x2 + 1, yy, z, "glass"); }
            for (int x = x1 - 1; x <= x2 + 1; x++) g.set(x, yy, -1, yy == y + 4 ? "spruce_slab[type=bottom]" : "glass");
        }
        for (int x = x1 - 1; x <= x2 + 1; x++) g.set(x, y, -1, "dark_oak_planks");
        for (int z = -1; z <= 7; z++) { g.set(x1 - 1, y, z, "dark_oak_planks"); g.set(x2 + 1, y, z, "dark_oak_planks"); }
        int fl = floorY(0);
        // back legs are logs; the front legs are fences so the view down the course (and to the goal kite) stays open
        for (int[] l : new int[][]{{x1 - 2, -2}, {x2 + 2, -2}})
            for (int yy = fl - 2; yy <= y + 5; yy++) g.set(l[0], yy, l[1], Math.floorMod(yy, 6) == 0 ? "stripped_dark_oak_log" : "dark_oak_log");
        for (int[] l : new int[][]{{x1 - 2, 8}, {x2 + 2, 8}})
            for (int yy = fl - 2; yy <= y + 5; yy++) g.set(l[0], yy, l[1], "dark_oak_fence");
        for (int x = x1 - 3; x <= x2 + 3; x++)
            for (int z = -3; z <= 9; z++) g.set(x, y + 6, z, Math.floorMod(x / 3, 2) == 0 ? "red_wool" : "white_wool");
        for (int x = x1 - 3; x <= x2 + 3; x += 2) g.set(x, y + 7, 9, BUNTING[Math.floorMod(x / 2, BUNTING.length)]);
        for (int x = x1 + 1; x <= x2; x += 6) g.set(x, y + 5, 8, "lantern[hanging=true]");
        // sign behind the back rail
        g.text("KITE FEST", (int) Math.floor(LA) - 16, y + 5, -2, 1, 0, 1, "yellow_wool");
        g.scenery = false;
        g.startSpawns(x1, x2, 0, 6, y + 1, 15, 3);
        d.startStrip = Region.of(x1, y + 1, 0, x2, y + 4, 6);
    }

    // ------------------------------------------------------------------ boost ring frames (freestanding, hairpin exits)

    /**
     * Freestanding lime boost ring (audit N6): a 15 x 15 opening in a 2-thick froglight + lime terracotta frame on two rock
     * legs to the floor. The frame is solid; the safe line flies through the opening (the boost zone is an engine zone, not blocks).
     */
    private void ringFrame(G g, KiteCourse.Ring r) {
        int w = KiteCourse.WE;
        int x0 = (int) Math.round(r.cx() - w / 2.0), y0 = (int) Math.round(r.cy() - w / 2.0);
        int z = (int) Math.floor(r.cz());
        double s = KiteCourse.sOn(r.leg(), z);
        int f = floorY(s), piece = r.leg() * 2;
        int tr = KiteCourse.travel(r.leg());
        for (int zz = z; zz != z - 2 * tr; zz -= tr)
            for (int x = x0 - 2; x <= x0 + w + 1; x++)
                for (int y = f + 1; y <= y0 + w + 1; y++) {
                    int m = Math.max(x < x0 ? x0 - x : x > x0 + w - 1 ? x - (x0 + w - 1) : 0, y < y0 ? y0 - y : y > y0 + w - 1 ? y - (y0 + w - 1) : 0);
                    boolean leg = (x < x0 || x >= x0 + w) && y < y0 - 2;
                    if (m == 0) g.set(x, y, zz, null);
                    else if (m == 1 && y >= y0 - 1) g.set(x, y, zz, "verdant_froglight");
                    else if (m == 2 && y >= y0 - 2) g.set(x, y, zz, "lime_terracotta");
                    else if (leg) g.set(x, y, zz, strata(piece, s, y, g.seed));
                }
    }

    // ------------------------------------------------------------------ landing field, finish arch, landmark

    private void field(G g) {
        TgMapData d = g.d;
        int y = FIELD_Y;
        finishArch(g);
        g.scenery = true;
        // picnic blankets
        int[][] pic = {{153, 108, 0}, {175, 102, 1}, {150, 74, 2}};
        String[] cp = {"red_carpet", "white_carpet", "yellow_carpet", "white_carpet"};
        for (int[] p : pic) for (int dx = 0; dx < 3; dx++) for (int dz = 0; dz < 3; dz++) g.set(p[0] + dx, y + 1, p[1] + dz, cp[(dx + dz + p[2]) & 3]);
        // landmark: a giant kite on a mast behind the pen (visible from the gantry over the low end of the course)
        int mx = 165, mz = 58;
        for (int yy = y + 1; yy <= 150; yy++) { g.set(mx, yy, mz, "stripped_spruce_log"); g.set(mx + 1, yy, mz, "stripped_spruce_log"); }
        int ky = 160, hw = 9, hh = 13;
        for (int dx = -hw; dx <= hw + 1; dx++)
            for (int dy = -hh; dy <= hh; dy++) {
                double e = Math.abs(dx - 0.5) / (hw + 0.5) + Math.abs(dy) / (double) hh;
                if (e > 1.0001) continue;
                String b = e > 0.88 ? "yellow_wool" : (dx > 0) == (dy >= 0) ? "red_wool" : "white_wool";
                g.set(mx + dx, ky + dy, mz + 1, b);
            }
        for (int dy = -hh; dy <= hh; dy++) g.set(mx, ky + dy, mz + 2, "spruce_fence");
        for (int i = 0; i < 14; i++) g.set(mx + (int) Math.round(Math.sin(i * 0.7) * 2), ky - hh - 1 - i, mz + 1, i % 3 == 2 ? "yellow_wool" : "red_wool");
        g.text("GOAL", mx - 6, ky + 3, mz + 3, 1, 0, 1, "black_wool");
        for (int dz = -hw; dz <= hw; dz++)
            for (int dy = -hh; dy <= hh; dy++) {
                double e = Math.abs(dz) / (hw + 0.5) + Math.abs(dy) / (double) hh;
                if (e > 1.0001 || dz == 1 || dz == 2) continue;
                String b = e > 0.88 ? "yellow_wool" : (dz > 0) == (dy >= 0) ? "white_wool" : "red_wool";
                g.set(mx - 1, ky + dy, mz + 1 + dz, b);
            }
        g.landmark.add(new double[]{mx - 1.4, ky + 0.5, mz + 1.5 - 5});
        g.landmark.add(new double[]{mx - 1.4, ky - 6.5, mz + 1.5 - 4});
        g.scenery = false;
    }

    /**
     * Finish (audit N8): the whole canyon cross-section at leg D z 122..126 under a big arch: quartz pillars against both
     * walls, a lintel with FINISH, a chequered wool band hanging from it and sea lanterns along its underside. The finish
     * volume (pen) is the full width, floor + 1 .. crest - 1, five deep; the 8 goal-chicken spawns the contract wants sit inside it.
     */
    private void finishArch(G g) {
        TgMapData d = g.d;
        int z0 = FINISH_Z - 2, z1 = FINISH_Z + 2;
        double s = KiteCourse.sOn(3, FINISH_Z);
        int f = floorY(s), c = crestY(s);
        int xa = (int) Math.floor(LD - HW), xb = (int) Math.floor(LD + HW);
        d.pen = Region.of(xa, FIELD_Y + 1, z0, xb, c - 1, z1);
        for (int z = z0; z <= z1; z++) {
            for (int y = f + 1; y <= c + 6; y++)
                for (int k = 0; k < 5; k++) {
                    String b = Math.floorMod(y, 4) < 2 ? "quartz_block" : "white_wool";
                    g.set(xa + k, y, z, b);
                    g.set(xb - k, y, z, b);
                }
            if (z < z0 + 1) continue;
            for (int x = xa + 5; x <= xb - 5; x++)
                for (int y = c + 2; y <= c + 6; y++) g.set(x, y, z, (y == c + 2 && Math.floorMod(x, 3) == 0) ? "sea_lantern" : "quartz_block");
        }
        int bandBottom = (int) Math.ceil(Math.max(KiteCourse.safeY(s), KiteCourse.fastY(s)) + 10);
        for (int x = xa + 5; x <= xb - 5; x++)
            for (int y = bandBottom; y <= c + 1; y++)
                for (int z = FINISH_Z; z <= FINISH_Z + 1; z++) g.set(x, y, z, ((x + y) & 1) == 0 ? "black_wool" : "white_wool");
        int tw = G.textWidth("FINISH");
        g.text("FINISH", (int) Math.floor(LD) - tw / 2, c + 6, z1, 1, 0, 1, "black_wool");
        g.chickens(d.pen, 8);
    }

    private boolean nearGate(double s, double r) {
        for (Screen sc : KiteCourse.SCREENS) if (Math.abs(sc.s() - s) < r) return true;
        double t0 = KiteCourse.sOn(1, 132), t1 = KiteCourse.sOn(1, 62);
        return s > t0 - 3 && s < t1 + 3;
    }

    /** Lantern posts on the canyon floor, near the walls, far below the flight lines (the striped stalls are gone, audit N4). */
    private void floorProps(G g) {
        int k = 0;
        for (double s = 24; s < KiteCourse.sOn(3, 110); s += 9) {
            double[] c = KiteCourse.at(s), c2 = KiteCourse.at(s + 1);
            double hx = c2[0] - c[0], hz = c2[1] - c[1], hl = Math.hypot(hx, hz);
            hx /= hl; hz /= hl;
            double nx = hz, nz = -hx;
            int side = (k & 1) == 0 ? 1 : -1;
            k++;
            int f = floorY(s);
            if (floorY(s - 4) != f || floorY(s + 4) != f) continue;
            if (nearGate(s, 3) || KiteCourse.inArch(s)) continue;
            double off = hw(s) - 1.5;
            int px = (int) Math.floor(c[0] + side * off * nx), pz = (int) Math.floor(c[1] + side * off * nz);
            if (g.get(px, f + 1, pz) != null) continue;
            g.set(px, f + 1, pz, "spruce_fence");
            g.set(px, f + 2, pz, "spruce_fence");
            g.set(px, f + 3, pz, "lantern[hanging=false]");
        }
    }

    /** Big decorative kites flying over the gaps between the legs, tethered to the windbreak crests (scenery). */
    private void skyKites(G g) {
        final String[][] KITE = {{"white_wool", "purple_wool"}, {"white_wool", "cyan_wool"}, {"white_wool", "magenta_wool"},
                {"light_blue_wool", "purple_wool"}, {"yellow_wool", "cyan_wool"}};
        int[][] ks = {{-110, 40, 150}, {-110, -90, 118}, {0, 60, 110}, {0, -60, 96}, {110, -20, 74}, {110, 100, 60},
                {-215, 80, 160}, {-215, -60, 140}, {218, 120, 70}, {218, -40, 66}, {-60, 215, 140}, {60, -215, 100}};
        int i = 0;
        for (int[] k : ks) {
            int x0 = k[0], z0 = k[1], y0 = Math.min(168, k[2]);
            String a = KITE[i % KITE.length][0], b = i % 2 == 0 ? "red_wool" : "orange_wool";
            i++;
            for (int dx = -4; dx <= 4; dx++)
                for (int dy = -6; dy <= 6; dy++) {
                    double e = Math.abs(dx) / 4.0 + Math.abs(dy) / 6.0;
                    if (e > 1.0001) continue;
                    g.set(x0 + dx, y0 + dy, z0, e > 0.8 ? "dark_oak_planks" : (dx >= 0) == (dy >= 0) ? a : b);
                }
            for (int t = 1; t <= 8; t++) g.set(x0 + ((t & 1) == 0 ? 0 : 1), y0 - 6 - t, z0, t % 2 == 0 ? "white_wool" : b);
            // tether to the nearest windbreak crest
            double best = 1e9; int tx = x0, tz = z0;
            for (int dx = -40; dx <= 40; dx += 2)
                for (int dz = -30; dz <= 30; dz += 2) {
                    double[] n = KiteCourse.nearest(x0 + dx + 0.5, z0 + dz + 0.5);
                    if (n[3] != 0 || n[1] <= hw(n[0]) || n[1] > hw(n[0]) + 1) continue;
                    double dd = dx * dx + dz * dz;
                    if (dd < best) { best = dd; tx = x0 + dx; tz = z0 + dz; }
                }
            if (best < 1e9) {
                int cy = crestY(KiteCourse.nearest(tx + 0.5, tz + 0.5)[0]);
                if (cy + 1 < y0 - 6) g.tether(x0 + 0.5, y0 - 6, z0 + 0.5, tx + 0.5, cy + 1.5, tz + 0.5, "chain");
            }
        }
    }

    // ------------------------------------------------------------------ hazard boxes outside the canyon

    private void hazards(TgMapData d, boolean[][] outside, int[][] lid) {
        int cs = 5, n = 500 / cs;
        boolean[][] cell = new boolean[n][n];
        int[][] lidY = new int[n][n];
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                boolean all = true;
                int mn = Integer.MAX_VALUE;
                for (int a = 0; a < cs; a++) for (int b = 0; b < cs; b++) {
                    all &= outside[i * cs + a][j * cs + b];
                    int cr = lid[i * cs + a][j * cs + b];
                    if (cr != Integer.MIN_VALUE) mn = Math.min(mn, cr);
                }
                cell[i][j] = all;
                // the lid (audit N4): every cell that is not all outside gets a hazard from (lowest crest in it) + 4 up; over the start gantry it starts above its roof
                boolean start = j * cs - 250 <= 95 && i * cs - 250 >= -195 && i * cs - 250 <= -135;
                lidY[i][j] = all || mn == Integer.MAX_VALUE ? Integer.MIN_VALUE : Math.max(mn + 4, start ? GANTRY_Y + 9 : -1000);
            }
        greedy(d, cell, n, cs, null);
        boolean[][] lc = new boolean[n][n];
        java.util.Set<Integer> ys = new java.util.TreeSet<>();
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) if (lidY[i][j] != Integer.MIN_VALUE) ys.add(lidY[i][j]);
        for (int y : ys) {
            for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) lc[i][j] = lidY[i][j] == y;
            greedy(d, lc, n, cs, y);
        }
    }

    /** Greedy rectangles over 5 x 5 cells: runs along x per row, extended along z while identical (y0 null = the full-height outside box). */
    private static void greedy(TgMapData d, boolean[][] cell, int n, int cs, Integer y0) {
        boolean[][] used = new boolean[n][n];
        for (int j = 0; j < n; j++)
            for (int i = 0; i < n; i++) {
                if (!cell[i][j] || used[i][j]) continue;
                int i2 = i;
                while (i2 + 1 < n && cell[i2 + 1][j] && !used[i2 + 1][j]) i2++;
                int j2 = j;
                outer:
                while (j2 + 1 < n) {
                    for (int a = i; a <= i2; a++) if (!cell[a][j2 + 1] || used[a][j2 + 1]) break outer;
                    j2++;
                }
                for (int a = i; a <= i2; a++) for (int b = j; b <= j2; b++) used[a][b] = true;
                d.hazardRegions.add(Region.of(i * cs - 250, y0 == null ? -64 : y0, j * cs - 250, (i2 + 1) * cs - 251, 320, (j2 + 1) * cs - 251));
            }
    }

    // ------------------------------------------------------------------ interactive features

    private static MapFeatures FEATURES;

    @Override public MapFeatures features() { return feats(); }

    /** Trigger boxes of a checkpoint (alternates share the order): a plane across the canyon, or a radial cut through a hairpin as boxes. */
    public static List<Region> cpTriggers(KiteCourse.Cp c) {
        List<Region> out = new ArrayList<>();
        double s = c.s();
        if (c.kind() == 0) {
            double lx = KiteCourse.legX(c.leg()), h = hw(s);
            out.add(Region.of((int) Math.floor(lx - h), floorY(s), c.z() - 1, (int) Math.floor(lx + h), crestY(s), c.z() + 1));
            return out;
        }
        Piece p = null;
        for (Piece q : KiteCourse.PIECES) if (q.arc() && s >= q.s0() && s <= q.s1()) p = q;
        double a = p.a0() + Math.signum(p.a1() - p.a0()) * (s - p.s0()) / KiteCourse.R;
        double ca = Math.cos(a), sa = Math.sin(a), h = hw(s);
        int fl = floorY(s), cr = crestY(s);
        for (double r = KiteCourse.R - h - 1; r < KiteCourse.R + h + 1; r += 4) {
            double mx = p.cx() + (r + 2) * ca, mz = p.cz() + (r + 2) * sa;
            double ex = 2 * Math.abs(ca) + 1.5 * Math.abs(sa) + 0.5, ez = 2 * Math.abs(sa) + 1.5 * Math.abs(ca) + 0.5;
            out.add(Region.of((int) Math.floor(mx - ex), fl, (int) Math.floor(mz - ez), (int) Math.floor(mx + ex), cr, (int) Math.floor(mz + ez)));
        }
        return out;
    }

    public static synchronized MapFeatures feats() {
        if (FEATURES != null) return FEATURES;
        MapFeatures f = new MapFeatures();
        for (Screen sc : KiteCourse.SCREENS)
            for (Hole h : sc.holes()) {
                // owner 2026-11-30: no line-bonus points on Kite; hard (red) openings only pay rockets (refillHole), finishing / placement score as usual
                if (refillHole(sc, h)) f.refills.add(new MapFeatures.Refill(sc.name() + (h.k().tier >= 2 ? " hard ring" : " ring"), holeBox(sc, h), REFILL));
            }
        // 11 air checkpoints (audit N7): a plane across the canyon at each, the respawn is 6 blocks past it on the safe line, in the air
        int order = 0;
        for (KiteCourse.Cp c : KiteCourse.CPS) {
            double[] sp = KiteCourse.cpSpawn(c);
            Spawn spawn = new Spawn(sp[0], sp[1], sp[2], (float) sp[3], (float) sp[4]);
            for (Region trig : cpTriggers(c))
                f.checkpoints.add(new MapFeatures.Checkpoint(order, c.name(), trig, spawn, KiteCourse.CP_AIR_SPEED));   // E2: mid-air respawn, gliding at 1.2 b/t
            order++;
        }
        f.minRockets = KiteCourse.MIN_ROCKETS;   // E3
        for (KiteCourse.Ring r : KiteCourse.RINGS)   // E1: Clouds 2 style boost, speed 2.0 b/t, look weight 0.5, cap 2.2, cooldown 40 ticks
            f.zones.add(MapFeatures.Zone.airRing(r.name() + (r.freestanding() ? "" : " boost"), r.cx(), r.cy(), r.cz(), r.dirX(), r.dirZ(), KiteCourse.RING_R, KiteCourse.RING_SPEED));
        f.movers.addAll(movers());
        f.crashKills = true;
        f.floorKills = true;   // E4: the canyon floor is a crash (the meadow after the finish line is floorSafe)
        f.floorBlocks.addAll(List.of("grass_block", "moss_block", "dirt", "short_grass", "poppy", "dandelion", "cornflower", "oxeye_daisy"));
        for (String[] pal : STRATA) f.floorBlocks.addAll(List.of(pal));
        // the meadow after the finish line is always fine (z <= 127)
        f.floorSafe.add(Region.of((int) Math.floor(LD - HW - 2), FIELD_Y - 3, -250, (int) Math.floor(LD + HW + 2), FIELD_Y + 4, FINISH_Z + 3));
        FEATURES = f;
        return f;
    }

    /** Screens whose openings refill rockets (gold frames): +REFILL each, once per opening per attempt. */
    public static final List<String> REFILL_SCREENS = List.of("tunnel exit", "ring stack", "low arch", "swing 2");
    public static final int REFILL = 2;

    /** Bonus group of a segment (about five per map, so the orange line earns ~5 and the red / brutal line hits the cap). */
    public static String group(String seg) {
        return switch (seg) {
            case "Drop Gate Run", "Canyon Slalom" -> "opening";
            case "Tunnel Split", "Lift Hill" -> "tunnel & lift";
            case "Ring Stack", "Tether Forest" -> "stack & masts";
            case "Dive & Pull-up", "Needle" -> "dive & needle";
            default -> "S-canyon";
        };
    }

    public static boolean refillHole(Screen sc, Hole h) {
        if (h.k() == K.FINISH) return false;
        if (h.k().tier >= 2) return true;   // owner playtest 2026-11-30: every HARD (red 3x3 / slit) opening on the map gives +REFILL rockets
        return REFILL_SCREENS.contains(sc.name());   // easy / medium lines of the gold screens refill too
    }

    /** Gold frame only for the non-hard refill openings: red stays red everywhere (colour language), its reward is in the HUD line. */
    public static boolean goldFrame(Screen sc, Hole h) {
        return refillHole(sc, h) && h.k().tier < 2;
    }

    /** Opening cells as a region at the screen plane (slots: floor + 1 .. crest - 1). */
    public static Region holeBox(Screen sc, Hole h) {
        int f = floorY(sc.s()), c = crestY(sc.s());
        int y0 = h.slot() ? f + 1 : h.y0(), y1 = h.slot() ? c - 1 : h.y0() + h.h() - 1;
        return Region.of(h.x0(), y0, sc.z(), h.x0() + h.w() - 1, y1, sc.z());
    }

    /**
     * Moving obstacles (owner, feedback 3: bigger, more, in the centre of the flight path, NOT faster): every gate after
     * the drop run has one, aimed at one line's opening and big enough to close it completely - a portcullis panel
     * (opening + 1 all round) that drops over a side-by-side opening, a pendulum whose ball covers a stacked opening
     * as it swings across it, or a windmill sweeping a whole stack - plus a big pendulum at every hairpin apex
     * swinging across both racing lines. Speeds are capped at the playtest-2 values: portcullis 0.8 blocks/tick,
     * pendulum tip at most L * amplitude / period = 12 * 50 / 90 (same as the old turn pendulums), windmill tips
     * 0.37 blocks/tick. KiteV checks that each one closes its line for >= 20% of the time (no decorative movers)
     * and leaves it open for >= 35% (easy line: >= 50%).
     */
    public static List<MapFeatures.Mover> movers() {
        List<MapFeatures.Mover> m = new ArrayList<>();
        String[][] plan = {
                {"lift 1", "P", "1"}, {"lift 2", "P", "2"}, {"lift 3", "P", "0"},
                {"ring stack", "P", "1"}, {"masts 2", "B", "1"},
                {"low arch", "P", "0"}, {"pull-up 1", "P", "1"}, {"pull-up 2", "P", "2"},
                {"needle 1", "B", "top"}, {"needle 2", "P", "1"}, {"needle 3", "B", "top"},
                {"swing 1", "P", "2"}, {"swing 2", "W", "-1"}, {"swing 3", "P", "0"}, {"swing 4", "B", "top"}};
        int n = 0;
        for (String[] pl : plan) {
            Screen sc = screen(pl[0]);
            int phase = (n++ * 23) % 100;
            if (pl[1].equals("W")) { m.add(windmill(sc, phase)); continue; }
            Hole h = null;
            if (pl[2].equals("top")) { for (Hole o : sc.holes()) if (h == null || o.y0() > h.y0()) h = o; }
            else for (Hole o : sc.holes()) if (o.k().tier == Integer.parseInt(pl[2])) h = o;
            if (h == null) throw new IllegalStateException(pl[0]);
            m.add(pl[1].equals("P") ? portcullis(sc, h, phase) : gatePendulum(sc, h, phase));
        }
        // hairpin apex pendulums: across both lines (inside r 44 / outside r 65), centre r 54.5
        double[][] apex = {{-109.5, 160 + 54.5, 168 + Math.PI * KiteCourse.R / 2}, {0.5, -160 - 54.5, 660.8 + Math.PI * KiteCourse.R / 2},
                {110.5, 160 + 54.5, 1154 + Math.PI * KiteCourse.R / 2}};
        String[] an = {"turn 1 wrecking ball", "turn 2 wrecking ball", "turn 3 wrecking ball"};
        for (int i = 0; i < 3; i++) {
            double s = apex[i][2], y = (KiteCourse.safeY(s) + KiteCourse.fastY(s)) / 2;
            m.add(MapFeatures.Mover.pendulum(an[i], apex[i][0], y + 0.3 + 14, apex[i][1], 'x', 60, 130, 31 * i, ball(14, 3.5)).withTier(-1));
        }
        return m;
    }

    /** Approach direction of a leg's racers along z: +1 for legs flown towards +Z (A, C). */
    static int travel(Screen sc) { return sc.leg() == 0 || sc.leg() == 2 ? 1 : -1; }

    /** A solid portcullis (opening + 1 all round) resting just above a side-by-side opening, 3 blocks in front of the screen; drops at 0.8 b/t. */
    static MapFeatures.Mover portcullis(Screen sc, Hole h, int phase) {
        int w = h.w() + 2, hh = h.h() + 2;
        double pz = sc.z() - travel(sc) * 3.0 + (travel(sc) > 0 ? 0 : 0.5);
        int move = (int) Math.ceil(hh / 0.8);
        boolean easy = h.k().tier == 0;
        int open = easy ? 60 : 45, closed = easy ? 20 : 25;
        String bars = "iron_bars";
        if (h.k().tier == 0)   // lime: the orange opening sits right above it, so the panel rises out of the floor instead of dropping from above
            return MapFeatures.Mover.slider(h.k().label().toLowerCase() + " portcullis (" + sc.name() + ")", h.x0() - 1, h.y0() - 1 - hh, pz, 0, hh, 0,
                            open, move, closed, phase, List.of(new MapFeatures.Box(0, 0, 0, w, hh, 0.5, bars, true),
                                    new MapFeatures.Box(0, hh - 1, -0.1, w, hh, 0.6, tierCol(h.k())[0], true)))
                    .withSolid().withSound("block.iron_door.close").withTier(h.k().tier);
        return MapFeatures.Mover.slider(h.k().label().toLowerCase() + " portcullis (" + sc.name() + ")", h.x0() - 1, h.y0() + h.h() + 1, pz, 0, -hh, 0,
                        open, move, closed, phase, List.of(new MapFeatures.Box(0, 0, 0, w, hh, 0.5, bars, true),
                                new MapFeatures.Box(0, hh - 1, -0.1, w, hh, 0.6, tierCol(h.k())[0], true)))
                .withSolid().withSound("block.iron_door.close").withTier(h.k().tier);
    }

    /** A pendulum in front of a stacked opening: the ball (opening + 1) hangs 12 below the pivot, swings sideways across it. */
    static MapFeatures.Mover gatePendulum(Screen sc, Hole h, int phase) {
        double len = 12, half = Math.min(h.w(), 9) / 2.0 + 0.5;
        double cy = h.slot() ? (h.k().tier == 0 ? KiteCourse.safeY(sc.s()) : KiteCourse.fastY(sc.s())) + 0.3 : h.y0() + h.h() / 2.0;
        double pz = sc.z() + 0.5 - travel(sc) * (half + 2);
        double need = h.w() / 2.0 + half + 1.2;
        double amp = Math.max(50, Math.toDegrees(Math.asin(Math.min(0.95, need / len))));
        int period = (int) Math.ceil(Math.max(90, len * amp / (12 * 50 / 90.0)));
        return MapFeatures.Mover.pendulum(h.k().label().toLowerCase() + " pendulum (" + sc.name() + ")", h.cx(), cy + len, pz, 'z', amp, period, phase, ball(len, half - 0.5))
                .withTier(h.k().tier);
    }

    /** A windmill beside a stack: hub 13 to the side level with the hard opening, four 4-wide sails 15 long sweep it; 12.5 s a turn. */
    static MapFeatures.Mover windmill(Screen sc, int phase) {
        Hole h = null;
        for (Hole o : sc.holes()) if (o.k().tier == 2) h = o;
        // hub 13 above the red opening: the sails sweep it now and then and stay clear of the lime line (distance > reach)
        return MapFeatures.Mover.rotor("hard windmill (" + sc.name() + ")", h.cx(), h.y0() + h.h() / 2.0 + 13, sc.z() + 0.5 - travel(sc) * 3.5, 'z', 20, 250, phase, blades(15, 2))
                .withSound("block.wood.break").withTier(2);
    }

    static Screen screen(String name) {
        for (Screen sc : KiteCourse.SCREENS) if (sc.name().equals(name)) return sc;
        throw new IllegalStateException(name);
    }

    /** Pendulum: chain from the pivot down to a (2r+1)-cube ball centred `len` below the pivot. */
    private static List<MapFeatures.Box> ball(double len, double r) {
        return List.of(new MapFeatures.Box(-0.15, -(len - r), -0.15, 0.15, 0, 0.15, "chain", false),
                new MapFeatures.Box(-r - 0.5, -len - r - 0.5, -r - 0.5, r + 0.5, -len + r + 0.5, r + 0.5, "polished_blackstone", true),
                new MapFeatures.Box(-r, -len - r - 0.7, -r, r, -len - r - 0.5, r, "red_wool", true));
    }

    /** Rotor: hub + four blades `len` long, 2*hw wide (in the rotor plane), 1 thick. */
    private static List<MapFeatures.Box> blades(double len, double hw) {
        return List.of(new MapFeatures.Box(-1.5, -1.5, -0.6, 1.5, 1.5, 0.6, "yellow_concrete", true),
                new MapFeatures.Box(-hw, 1.5, -0.5, hw, len, 0.5, "white_concrete", true),
                new MapFeatures.Box(-hw, -len, -0.5, hw, -1.5, 0.5, "orange_concrete", true),
                new MapFeatures.Box(1.5, -hw, -0.5, len, hw, 0.5, "white_concrete", true),
                new MapFeatures.Box(-len, -hw, -0.5, -1.5, hw, 0.5, "orange_concrete", true));
    }
}
