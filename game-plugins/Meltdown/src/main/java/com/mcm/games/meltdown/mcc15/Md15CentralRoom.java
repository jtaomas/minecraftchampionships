package com.mcm.games.meltdown.mcc15;

/**
 * owner 2026-12-15: the Central Core interior, rebuilt after the owner's MCC Laboratory reference shots
 * (central_room_from_above, central_room_from_tunnel, central_room_side_crates). Pure Java like {@link Md15LabRooms};
 * called from {@link Md15LabGen} for the CORE room only. The room's shell (walls, door openings, orange door girders,
 * roof lamps), its footprint, doors, zone box and the core stack position (centre, y WALK+1) are the generator's and
 * are not touched. Everything scales with the room width {@code t.n} (35 since the short tunnels, 45 before).
 * <ul>
 * <li>a raised dark platform in the middle: grey/silver checker deck one block up, a white quartz rim, a white quartz
 *     step then two dark blackstone steps down to the lava, cut (octagon) corners; the coin crate stack (placed by the
 *     game) stands on blue-ice tiles in its centre (from_above, side_crates);</li>
 * <li>a lava pit round it (cut-corner square like the deck), its edge two navy terraces down (from_above: the
 *     dark-blue stepped rim);</li>
 * <li>four wings (ramps) from the doors to the platform: flush with the floor over the terraces, then quartz stairs
 *     up to deck level over the lava; white quartz frames with a white window-panel parapet (quartz posts, white glass
 *     panes) along both sides, blue-ice tiles, rows of window panels (iron grates over black) and orange heater vents
 *     (grates over shroomlight) on top (from_above, side_crates);</li>
 * <li>the floor round the pit: light stone-brick tiles, a quartz kerb, packed/blue ice patches in the corners
 *     (side_crates, from_tunnel);</li>
 * <li>two white quartz pillars flanking every wing at the pit edge, lava to ceiling (side_crates);</li>
 * <li>the upper balcony ring at WALK+7: round white railing (quartz posts, white glass panes, quartz cap) on a navy
 *     fascia, light floor with ice patches, reached by the two wall stairs (from_above, side_crates);</li>
 * <li>navy pillars on the lower walls, white pillars on the white balcony storey, and a stepped dark-blue ceiling
 *     with lamps in every tier (from_tunnel, from_above).</li>
 * </ul>
 * Gameplay: every door lands on the floor and runs straight onto its wing and up the stairs to the deck; the deck
 * centre (stack and its glass shell) stays clear; lava is only in the pit, as before. No walkable floor-level cell
 * borders a straight drop into the lava (wing parapets, deck steps, pit terraces): tools/central_room_previews.py
 * audits that plus the walk from every door to the stack and the balcony.
 */
final class Md15CentralRoom {
    private Md15CentralRoom() {}

    private static final int F = Md15LabGen.FLOOR, W = Md15LabGen.WALK, LAVA = Md15LabGen.LAVA_LO;

    private static final int DECK = 1, STEP1 = 2, STEP2 = 3, STEP3 = 4, PIT = 5, TERR2 = 6, TERR1 = 7, FLOOR = 8, WING = 9;

    /** Shell blocks the interior never overwrites (door girders, lintels, alarm lamps, hazard thresholds). */
    private static boolean shellKeep(String s) {
        return s.equals("minecraft:orange_concrete") || s.equals("minecraft:redstone_lamp")
                || s.equals("minecraft:yellow_concrete") || s.equals("minecraft:black_concrete");
    }

    static void build(Md15LabGen g, Md15LabGen.T t) {
        new Md15CentralRoom.Job(g, t).run();
    }

    private static final class Job {
        final Md15LabGen g;
        final Md15LabGen.T t;
        final int n, c, last, top, half, h, pit, gy;
        /** Wing half-width (the wing is 2 * ww + 1 wide). */
        final int ww = 3;
        final double rb;
        final int[][] kind;
        /** Wing cells: side (0..3), u (out from the centre), v (across, signed), the kind the cell had under the wing. */
        final int[][] wSide, wU, wV, wBase;

        Job(Md15LabGen g, Md15LabGen.T t) {
            this.g = g;
            this.t = t;
            n = t.n;
            c = n / 2;
            last = n - 2;
            top = t.rm.roof;
            half = c;                                   // centre to wall
            h = Math.max(4, (int) Math.round(half * 0.3));   // deck half-size: 5 at 35 wide (11x11), 7 at 45
            pit = half - 2;                            // floor from this octagon distance out: 15 at 35, 20 at 45
            // round balcony railing radius. Owner 2026-12-15: at half - 2.5 the walkway was 1-2 blocks wide in the middle of
            // each wall (x136 y72 z109) and the wall stairs cut it; MCC's gallery (rebuild_refs/core 1-3, mcc31_000048) is a
            // wide ring: half - 5.5 leaves 4 walkable at mid-wall (3 past a wall pillar or a stairwell)
            rb = half - 5.5;
            gy = W + 7;
            kind = new int[n][n];
            wSide = new int[n][n];
            wU = new int[n][n];
            wV = new int[n][n];
            wBase = new int[n][n];
        }

        // ---------------------------------------------------------------- writers

        /** Interior write that keeps the shell's door details. */
        void put(int x, int y, int z, String st) {
            if (x < 1 || x > last || z < 1 || z > last) return;
            if (shellKeep(g.get(t.wx(x, z), y, t.wz(x, z)))) return;
            t.sf(x, y, z, st);
        }

        /** Like put() but leaves door lanes free at walking height (props, pillars). */
        void prop(int x, int y, int z, String st) {
            if (y >= W && !t.free(x, z)) return;
            put(x, y, z, st);
        }

        static int oct(int ax, int az) {
            return Math.max(Math.max(ax, az), (int) Math.ceil((ax + az) * 2.0 / 3.0));
        }

        double r(int x, int z) { return Math.hypot(x - c, z - c); }

        /** Horizontal facing towards the room centre (stairs that ascend inward). */
        String inward(int x, int z) {
            int dx = c - x, dz = c - z;
            if (Math.abs(dx) >= Math.abs(dz)) return dx > 0 ? "east" : "west";
            return dz > 0 ? "south" : "north";
        }

        // ---------------------------------------------------------------- plan

        void run() {
            classify();
            wings();
            for (int x = 1; x <= last; x++)
                for (int z = 1; z <= last; z++) column(x, z);
            pillars();
            balcony();
            wallStairs();
            wallPillars();
            ceiling();
        }

        void classify() {
            for (int x = 1; x <= last; x++)
                for (int z = 1; z <= last; z++) {
                    int o = oct(Math.abs(x - c), Math.abs(z - c));
                    if (o <= h) kind[x][z] = DECK;
                    else if (o == h + 1) kind[x][z] = STEP1;
                    else if (o == h + 2) kind[x][z] = STEP2;
                    else if (o == h + 3) kind[x][z] = STEP3;
                    else if (o >= pit) kind[x][z] = FLOOR;
                    else if (o == pit - 1) kind[x][z] = TERR1;
                    else if (o == pit - 2) kind[x][z] = TERR2;
                    else kind[x][z] = PIT;
                }
        }

        /** A 7-wide wing from every door straight in to the deck, over steps, lava and terrace (the floor stays floor). */
        void wings() {
            for (int side = 0; side < 4; side++)
                for (int s : t.rm.doors[side]) {
                    int a = s + Md15LabGen.DW / 2;      // door centre along the wall
                    for (int u = 1; u <= half; u++)
                        for (int v = -ww; v <= ww; v++) {
                            int x, z;
                            switch (side) {
                                case Md15LabGen.N -> { x = a + v; z = c - u; }
                                case Md15LabGen.E -> { x = c + u; z = a + v; }
                                case Md15LabGen.SO -> { x = a - v; z = c + u; }
                                default -> { x = c - u; z = a - v; }
                            }
                            if (x < 1 || x > last || z < 1 || z > last) continue;
                            int k = kind[x][z];
                            if (k == DECK || k == FLOOR || k == WING) continue;
                            wBase[x][z] = k;
                            kind[x][z] = WING;
                            wSide[x][z] = side;
                            wU[x][z] = u;
                            wV[x][z] = v;
                        }
                }
        }

        void column(int x, int z) {
            switch (kind[x][z]) {
                case DECK -> deck(x, z);
                case STEP1 -> {
                    put(x, F, z, "smooth_quartz_stairs[facing=" + inward(x, z) + ",half=bottom,shape=straight]");
                    for (int y = LAVA; y < F; y++) put(x, y, z, "polished_deepslate");
                }
                case STEP2, STEP3 -> {
                    int sy = kind[x][z] == STEP2 ? F - 1 : F - 2;
                    for (int y = sy + 1; y <= F; y++) put(x, y, z, "air");
                    put(x, sy, z, "polished_blackstone_stairs[facing=" + inward(x, z) + ",half=bottom,shape=straight]");
                    for (int y = LAVA; y < sy; y++) put(x, y, z, "polished_deepslate");
                }
                case PIT -> {
                    for (int y = F - 2; y <= F; y++) put(x, y, z, "air");
                }
                case TERR1, TERR2 -> {
                    int ty = kind[x][z] == TERR1 ? F - 1 : F - 2;
                    for (int y = ty + 1; y <= F; y++) put(x, y, z, "air");
                    for (int y = F - 2; y <= ty; y++) put(x, y, z, "blue_concrete");
                }
                case FLOOR -> put(x, F, z, floorTile(x, z));
                case WING -> wing(x, z);
                default -> { }
            }
        }

        /** The dark deck: white quartz rim, dark-grey/silver checker, dark deck under the crate stack. */
        void deck(int x, int z) {
            int ax = Math.abs(x - c), az = Math.abs(z - c), o = oct(ax, az), m = Math.max(ax, az);
            String st;
            if (o == h) st = "smooth_quartz";
            else if (m <= 2) st = "polished_deepslate";   // owner 2026-12-15: no ice (that was the Absolute Zero event)
            else st = ((x + z) & 1) == 0 ? "light_gray_concrete" : "gray_concrete";
            put(x, W, z, st);
            put(x, F, z, "gray_concrete");
            for (int y = LAVA; y < F; y++) put(x, y, z, "polished_deepslate");
        }

        /** Floor round the pit: stone-brick tiles, a quartz kerb at the pit edge. */
        String floorTile(int x, int z) {
            int o = oct(Math.abs(x - c), Math.abs(z - c));
            if (o == pit) return "smooth_quartz";
            // owner 2026-12-15: no ice patches (ice only appeared in the Absolute Zero event)
            return Md15LabGen.hash(x, 7, z) % 100 < 7 ? "cracked_stone_bricks" : "stone_bricks";
        }

        /** > 0 inside one of {@code count} irregular ice patches on a circle of radius {@code ring} (larger = nearer the middle). */
        double icePatch(int x, int z, double ring, int count, double startDeg) {
            double best = -1;
            for (int k = 0; k < count; k++) {
                double ang = Math.toRadians(startDeg + 360.0 * k / count + (Md15LabGen.hash(k, 7, count) % 13 - 6));
                double rr = ring + (k % 2) * 2.0;
                double px = c + rr * Math.cos(ang), pz = c + rr * Math.sin(ang);
                double rad = 1.8 + (Md15LabGen.hash(k, 3, 11) % 3) * 0.5;
                double d = Math.hypot(x - px, z - pz) + (Md15LabGen.hash(x, 91, z) % 100) / 100.0 * 0.9;
                best = Math.max(best, rad - d);
            }
            return best;
        }

        /**
         * One wing cell: over the terraces flush with the floor (top at FLOOR), over the steps and the lava raised to
         * deck level (top at WALK) with quartz stairs where it rises. A quartz frame with a window-panel parapet on the
         * raised part (white glass panes only: no post tops to stand on over the lava), window-panel rows, blue-ice tiles and heater vents between quartz seams; solid down into the lava.
         */
        void wing(int x, int z) {
            int u = wU[x][z], v = wV[x][z], av = Math.abs(v), side = wSide[x][z];
            boolean low = wBase[x][z] == TERR1 || wBase[x][z] == TERR2;
            int ty = low ? F : W;                       // the wing's top block
            for (int y = LAVA; y < ty - 1; y++) put(x, y, z, av == ww ? "white_concrete" : "light_gray_concrete");
            String top, under = av == ww ? "smooth_quartz" : "light_gray_concrete";
            boolean seamU = Math.floorMod(u, 3) == 0;
            int[] out = towardCentre(x, z, side, -1);
            boolean outLow = out[0] < 1 || out[0] > last || out[1] < 1 || out[1] > last || kind[out[0]][out[1]] == FLOOR
                    || (kind[out[0]][out[1]] == WING && (wBase[out[0]][out[1]] == TERR1 || wBase[out[0]][out[1]] == TERR2));
            if (!low && outLow && av < ww) {
                // where the wing rises: quartz stairs up to deck level
                put(x, F, z, "smooth_quartz");
                put(x, W, z, "smooth_quartz_stairs[facing=" + new String[]{"south", "west", "north", "east"}[side] + ",half=bottom,shape=straight]");
                return;
            }
            if (av == ww) {
                top = "smooth_quartz";
                // the parapet along the raised part: white window panels between quartz posts
                if (!low) put(x, W + 1, z, "white_stained_glass_pane");
            } else if (av == ww - 1) {
                if (seamU) top = "smooth_quartz";
                else { top = "iron_trapdoor[facing=north,half=top,open=false]"; under = "black_concrete"; }
            } else if (seamU) top = "smooth_quartz";
            else {
                // a tile between seams: blue ice, packed ice or a heater vent (grate over glowing orange)
                int tile = Math.floorDiv(u, 3);
                int pick = Md15LabGen.hash(tile, side, 5) % 3;
                if (pick == 0) { top = "iron_trapdoor[facing=north,half=top,open=false]"; under = "shroomlight"; }
                else top = pick == 1 ? "polished_andesite" : "light_gray_concrete";   // owner 2026-12-15: no ice
            }
            put(x, ty - 1, z, under);
            put(x, ty, z, top);
        }

        /** The neighbour {@code k} cells towards the centre along a wing (negative = outward). */
        int[] towardCentre(int x, int z, int side, int k) {
            return switch (side) {
                case Md15LabGen.N -> new int[]{x, z + k};
                case Md15LabGen.E -> new int[]{x - k, z};
                case Md15LabGen.SO -> new int[]{x, z - k};
                default -> new int[]{x + k, z};
            };
        }

        /** Two white pillars flanking every wing at the pit edge (on the terraces), lava to ceiling. */
        void pillars() {
            int u0 = pit - 2;                          // on the two terraces, beside the wing
            for (int side = 0; side < 4; side++)
                for (int s : t.rm.doors[side]) {
                    int a = s + Md15LabGen.DW / 2;
                    for (int v0 : new int[]{ww + 2, -ww - 3})    // one terrace block off the wing: clear of the door lanes
                        for (int du = 0; du < 2; du++)
                            for (int dv = 0; dv < 2; dv++) {
                                int u = u0 + du, v = v0 + dv, x, z;
                                switch (side) {
                                    case Md15LabGen.N -> { x = a + v; z = c - u; }
                                    case Md15LabGen.E -> { x = c + u; z = a + v; }
                                    case Md15LabGen.SO -> { x = a - v; z = c + u; }
                                    default -> { x = c - u; z = a - v; }
                                }
                                if (x < 1 || x > last || z < 1 || z > last || (kind[x][z] != TERR1 && kind[x][z] != TERR2)) continue;
                                int ceil = ceilingY(x, z);
                                for (int y = LAVA; y < ceil; y++)
                                    prop(x, y, z, y == gy || y == gy + 1 ? "smooth_quartz" : "quartz_pillar[axis=y]");
                            }
                }
        }

        /** Round balcony at gy: light floor with ice patches, navy fascia under its edge, white railing with a quartz cap. */
        void balcony() {
            for (int x = 1; x <= last; x++)
                for (int z = 1; z <= last; z++) {
                    double r = r(x, z);
                    if (r < rb) continue;
                    boolean edge = false;
                    for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (r(x + d[0], z + d[1]) < rb) edge = true;
                    if (!g.air(t.wx(x, z), gy + 1, t.wz(x, z)) && !g.get(t.wx(x, z), gy + 1, t.wz(x, z)).startsWith("minecraft:light")) {
                        put(x, gy, z, "smooth_quartz");      // a pillar passes through
                        continue;
                    }
                    if (edge) {
                        put(x, gy - 2, z, "blue_concrete");
                        put(x, gy - 1, z, "blue_concrete");
                        put(x, gy, z, "smooth_quartz");
                        boolean post = Math.floorMod((int) Math.floor(Math.atan2(z - c, x - c) * rb), 4) == 0;
                        put(x, gy + 1, z, post ? "smooth_quartz" : "white_stained_glass_pane");
                        put(x, gy + 2, z, "smooth_quartz_slab[type=bottom]");
                    } else {
                        if (r < rb + 1.5) put(x, gy - 1, z, "blue_concrete");
                        put(x, gy, z, ((x + z) & 3) == 0 ? "light_gray_concrete" : "smooth_stone");   // owner 2026-12-15: no ice
                    }
                }
        }

        /** The two wall stairs up to the balcony: along the north wall rising east, along the south wall rising west. */
        void wallStairs() {
            for (int k = 0; k <= 7; k++)
                for (int z : new int[]{1, 2}) {
                    int x = c + 5 + k, xs = n - 1 - x, zs = n - 1 - z;
                    for (int y = W; y < W + k; y++) { prop(x, y, z, "light_gray_concrete"); prop(xs, y, zs, "light_gray_concrete"); }
                    prop(x, W + k, z, "smooth_quartz_stairs[facing=east,half=bottom,shape=straight]");
                    prop(xs, W + k, zs, "smooth_quartz_stairs[facing=west,half=bottom,shape=straight]");
                    for (int y = W + k + 1; y <= W + k + 3 && y <= gy + 2; y++) {
                        if (y == W + k + 1 || k < 7) { put(x, y, z, "air"); put(xs, y, zs, "air"); }
                    }
                }
        }

        boolean stairCell(int x, int z) {
            int a = c + 4, b = c + 13;
            return (z <= 3 && x >= a && x <= b) || (z >= n - 4 && n - 1 - x >= a && n - 1 - x <= b);
        }

        /** Navy pillars on the lower walls (under the balcony), white quartz pillars on the white balcony storey. */
        void wallPillars() {
            for (int i = 6; i + 1 <= last; i += 8)
                for (int side = 0; side < 4; side++) {
                    int[][] cells = new int[2][];
                    boolean skip = false;
                    for (int di = 0; di < 2; di++) {
                        int along = i + di;
                        cells[di] = switch (side) {
                            case Md15LabGen.N -> new int[]{along, 1};
                            case Md15LabGen.E -> new int[]{last, along};
                            case Md15LabGen.SO -> new int[]{n - 1 - along, last};
                            default -> new int[]{1, n - 1 - along};
                        };
                        if (stairCell(cells[di][0], cells[di][1]) || !t.free(cells[di][0], cells[di][1]) || Math.abs(along - c) < ww + 4) skip = true;
                    }
                    if (skip) continue;          // pairs only: no half pillars beside the wall stairs or the doors
                    for (int[] p : cells) {
                        for (int y = W; y < gy; y++) prop(p[0], y, p[1], "blue_concrete");
                        for (int y = gy + 1; y <= W + 13; y++) prop(p[0], y, p[1], "quartz_pillar[axis=y]");
                    }
                }
        }

        /** Underside height of the stepped ceiling at a column (tiers stepping up towards the middle). */
        int ceilingY(int x, int z) {
            int d = Math.min(Math.min(x, z), Math.min(n - 1 - x, n - 1 - z));
            double f = d / (double) half;
            if (f <= 0.15) return top - 4;
            if (f <= 0.32) return top - 3;
            if (f <= 0.50) return top - 2;
            if (f <= 0.68) return top - 1;
            return top;
        }

        /** Stepped dark-blue ceiling: navy tiers with light-grey edges and a sea lantern grid in every tier. */
        void ceiling() {
            for (int x = 1; x <= last; x++)
                for (int z = 1; z <= last; z++) {
                    int cy = ceilingY(x, z);
                    boolean lamp = Math.floorMod(x - c, 6) == 3 && Math.floorMod(z - c, 6) == 3;
                    boolean rise = false;
                    for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                        int nx = x + d[0], nz = z + d[1];
                        if (nx >= 1 && nx <= last && nz >= 1 && nz <= last && ceilingY(nx, nz) > cy) rise = true;
                    }
                    String under = lamp ? "sea_lantern" : rise ? "light_gray_concrete" : "blue_concrete";
                    for (int y = cy; y <= top; y++) put(x, y, z, y == cy ? under : "blue_concrete");
                }
        }
    }
}
