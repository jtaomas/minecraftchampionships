package com.mcm.games.hitw;

import java.util.*;

/**
 * One moving wall. It slides along X (axisX) or Z, one cell per step, covering lanes 0..LANES-1 (lateral
 * -LANE_OFF..LANES-LANE_OFF-1) and rows WALL_Y..WALL_Y+WALL_H-1. Its cell along the axis is derived from dir and
 * progress, mirrored so both directions are symmetric around the platform centre (block corner 0,0):
 * dir +1: pos = progress - START, dir -1: pos = START - 1 - progress. Progress 0 is the far start, TOTAL the far end;
 * progress ENTRY is the first platform cell, EXIT the first cell past the platform. Flipping dir at the same progress
 * mirrors the wall to the other side of the platform (Ender).
 *
 * Its holes come from the MCC wall set ({@link WallPatterns}), laid 1:1 (14 lanes = 14 diagram columns), randomly
 * mirrored, and re-rolled until at least one lane over the current platform can be passed standing or with a jump.
 */
final class Wall {
    static final int LANES = Arena.LANES;
    static final int TOTAL = Arena.START * 2;
    /** Progress at which the wall occupies the first platform cell. */
    static final int ENTRY = Arena.START - Arena.PLAT / 2;
    /** Progress at which the wall has just left the platform. */
    static final int EXIT = Arena.START + Arena.PLAT / 2;

    static final byte AIR = 0, SOLID = 1, CAP = 2, LADDER_L = 3, LADDER_R = 4;
    /** Vengeful walls (MCC Island) keep only this many pattern columns. */
    private static final int VENGEFUL_WIDTH = 8;

    /** A wave of walls launched together. */
    static final class Wave {
        int remaining;
        boolean crossed;
    }

    boolean axisX;
    int dir;
    int progress;
    /** [lane][row], row 0 = floor level. */
    final byte[][] cells = new byte[LANES][Arena.WALL_H];
    final EnumSet<WallType> types;
    final int baseInterval;
    /** The pack's wall-pass whoosh has been played for this wall (once, when it first reaches the platform). */
    boolean whooshed;
    final boolean waltz;
    final Wave wave;
    /** owner 2026-12-15: the game's one WallPicker (was a per-tier shuffle bag). */
    final WallPatterns.Source pool;
    String patternName = "?";
    double cooldown;
    int pause;
    boolean removed;
    /** The wall reached the platform (counts as a wall dodged by everyone still standing when it is gone). */
    boolean reached;
    /** Dodge already credited. */
    boolean counted;
    private boolean returned, morphed, warped, endered, tricked, swiped;
    /** Sike: 0 moving, 1 stopped at the edge (deciding / waiting), 2 moving on after the platform cleared. */
    private int sikeState;
    private boolean sikeContinues;
    private int danceBacks, danceForward;
    private final int danceMax;
    private final int warpAt;
    private final Set<Integer> freezeAt = new HashSet<>();
    private final Random rnd;
    /** Vengeful: the narrow pattern and its current lateral shift. */
    private byte[][] narrow;
    private int shift;

    Wall(boolean axisX, int dir, EnumSet<WallType> types, int baseInterval, WallPatterns.Source pool,
         boolean[] floorLanes, int startDelay, Wave wave, Random rnd) {
        this.axisX = axisX;
        this.dir = dir;
        this.types = types;
        this.baseInterval = Math.max(1, baseInterval);
        this.waltz = types.contains(WallType.WALTZ);
        this.pool = pool;
        this.wave = wave;
        this.rnd = rnd;
        this.cooldown = this.baseInterval;
        this.pause = startDelay;
        this.danceMax = 2 + rnd.nextInt(2);
        this.warpAt = 1 + rnd.nextInt(Math.max(1, ENTRY - 4));
        if (types.contains(WallType.FROZEN)) {
            int n = 1 + rnd.nextInt(3);
            for (int i = 0; i < n; i++) freezeAt.add(2 + rnd.nextInt(EXIT - 2));
        }
        carve(floorLanes, null);
    }

    int pos() { return dir > 0 ? progress - Arena.START : Arena.START - 1 - progress; }

    /** The wall's cells overlap the platform's rows/columns (or the cell just outside). */
    boolean nearPlatform() { return progress >= ENTRY - 1 && progress <= EXIT; }

    boolean onPlatform() { return progress >= ENTRY && progress < EXIT; }

    boolean solid(int lane, int row) {
        byte c = cells[lane][row];
        return c == SOLID || c == CAP;
    }

    /** The special type that colours the caps (visuals.type-caps), or null for Standard / Sike. */
    WallType capType() {
        for (WallType t : types) if (t.capMaterial != null) return t;
        return null;
    }

    String label() {
        StringBuilder sb = new StringBuilder();
        for (WallType t : types) {
            if (t == WallType.STANDARD && types.size() > 1) continue;
            if (sb.length() > 0) sb.append("§7+");
            sb.append(t.color).append(t.label);
        }
        if (sb.length() == 0) sb.append(WallType.STANDARD.color).append(WallType.STANDARD.label);
        return sb.toString();
    }

    String fromName() {
        if (axisX) return dir > 0 ? "West" : "East";
        return dir > 0 ? "North" : "South";
    }

    // ------------------------------------------------------------------ holes

    /** Lay a pattern from the picker on the lanes; re-roll until it can be passed on the platform. */
    void carve(boolean[] floorLanes, String avoid) {
        for (int attempt = 0; attempt < 16; attempt++) {
            WallPatterns.Pattern p = pool.next();   // owner 2026-12-15: weighted by rating around the round's target
            if (p.name().equals(avoid) && pool.size() > 1) continue;
            lay(p, rnd.nextBoolean());
            if (types.contains(WallType.VENGEFUL)) makeNarrow();
            last = p;
            if (passableLanes(floorLanes) > 0) { patternName = p.name(); pool.accept(p); return; }
        }
        if (last != null) { patternName = last.name(); pool.accept(last); }
        // nothing fitted the shrunken platform: keep the last pattern and cut one doorway over the floor
        patternName = patternName + "+door";
        List<Integer> lanes = new ArrayList<>();
        for (int li = 0; li < LANES; li++) if (floorLanes[li]) lanes.add(li);
        int li = lanes.isEmpty() ? LANES / 2 : lanes.get(rnd.nextInt(lanes.size()));
        cells[li][0] = AIR;
        cells[li][1] = AIR;
    }

    /** The last pattern carve() laid (kept for the doorway fallback). */
    private WallPatterns.Pattern last;

    private void lay(WallPatterns.Pattern p, boolean mirror) {
        int cols = WallPatterns.COLS;
        for (int li = 0; li < LANES; li++) {
            int c = Math.max(0, Math.min(cols - 1, li));
            int src = mirror ? cols - 1 - c : c;
            for (int row = 0; row < Arena.WALL_H; row++) {
                char ch = p.rows()[Arena.WALL_H - 1 - row].charAt(src);
                byte b = switch (ch) {
                    case '#' -> SOLID;
                    case 'P' -> CAP;
                    case '<' -> mirror ? LADDER_R : LADDER_L;
                    case '>' -> mirror ? LADDER_L : LADDER_R;
                    default -> AIR;
                };
                cells[li][row] = b;
            }
        }
    }

    /** Lanes over the platform a player can get through: two open cells from the floor, or a raised slot to jump into. */
    int passableLanes(boolean[] floorLanes) {
        int n = 0;
        for (int li = 0; li < LANES; li++) {
            if (floorLanes != null && !floorLanes[li]) continue;
            boolean stand = !solid(li, 0) && !solid(li, 1);
            boolean jump = solid(li, 0) && !solid(li, 1) && !solid(li, 2);
            if (stand || jump) n++;
        }
        return n;
    }

    /** Vengeful: keep a narrow piece of the pattern (open everywhere else); it is moved sideways later. */
    private void makeNarrow() {
        int start = (LANES - VENGEFUL_WIDTH) / 2;
        narrow = new byte[VENGEFUL_WIDTH][];
        for (int i = 0; i < VENGEFUL_WIDTH; i++) narrow[i] = cells[start + i].clone();
        shift = 0;
        placeNarrow();
    }

    private void placeNarrow() {
        for (byte[] col : cells) Arrays.fill(col, AIR);
        int start = (LANES - VENGEFUL_WIDTH) / 2 + shift;
        for (int i = 0; i < VENGEFUL_WIDTH; i++) {
            int li = start + i;
            if (li >= 0 && li < LANES) System.arraycopy(narrow[i], 0, cells[li], 0, Arena.WALL_H);
        }
    }

    // ------------------------------------------------------------------ movement

    /** Advance one tick. Calls back into the game after each single-cell step. */
    void tick(HoleInTheWallGame game) {
        if (removed) return;
        if (pause > 0) { pause--; return; }
        if (sikeState == 1) {
            // MCC Sike: stopped short of the platform; it either vanishes or waits for the platform to clear, then goes on
            if (!sikeContinues) {
                removed = true;
                game.wallEvent(this, "sike");
                return;
            }
            if (game.otherWallOnPlatform(this)) return;
            sikeState = 2;
            cooldown = baseInterval;
            game.wallEvent(this, "sike-go");
            return;
        }
        cooldown -= 1;
        // owner 2026-12-07: with the speed ramp a wall can move more than one block per tick (fractional intervals)
        for (int guard = 0; cooldown <= 0 && guard < 6 && !removed && pause == 0 && sikeState != 1; guard++) {
            int n = waltz ? 2 : 1;
            for (int i = 0; i < n && !removed && pause == 0 && sikeState != 1; i++) {
                if (danceBackDue()) { stepBack(game); break; }
                stepOnce(game);
            }
            cooldown += nextInterval(game);
        }
        if (cooldown <= 0) cooldown = nextInterval(game);
    }

    private double nextInterval(HoleInTheWallGame game) {
        double live = game == null ? -1 : game.liveInterval();
        double iv = live > 0 ? live : baseInterval;
        if (types.contains(WallType.TRICK)) iv = progress < ENTRY - 6 ? iv : Math.min(iv, 1);
        if (types.contains(WallType.RUSH)) iv = progress < ENTRY - 1 ? iv / 3 : iv * 1.5 + 1;
        if (types.contains(WallType.SPRINT)) iv = ((progress / 3) % 2 == 0) ? iv * 2 : iv / 2;
        if (types.contains(WallType.DANCE) && danceBacks < danceMax && progress >= ENTRY - 1) iv = iv + 2;
        if (waltz) iv = iv * 2;   // MCC: "moves by two blocks at a time" (same average speed)
        return Math.max(live > 0 ? 0.2 : 1, iv);
    }

    private boolean danceBackDue() {
        return types.contains(WallType.DANCE) && danceBacks < danceMax && progress > ENTRY && danceForward >= 2;
    }

    /** Dance (MCC Island): one step back towards where it came from (it pushes whoever slipped through early). */
    private void stepBack(HoleInTheWallGame game) {
        progress--;
        danceBacks++;
        danceForward = 0;
        game.onWallStep(this, -dir);
        if (danceBacks == 1) game.wallEvent(this, "dance");
    }

    private void stepOnce(HoleInTheWallGame game) {
        progress++;
        if (progress > ENTRY) reached = true;
        if (types.contains(WallType.DANCE) && progress > ENTRY) danceForward++;
        if (narrow != null && progress < ENTRY - 1) trackTarget(game);
        game.onWallStep(this, dir);
        if (types.contains(WallType.SANDWICH) && progress >= Arena.START) {
            wave.crossed = true;
            removed = true;
            game.wallEvent(this, "sandwich");
            return;
        }
        if (progress >= TOTAL) {
            if (types.contains(WallType.RETURNING) && !returned) {
                returned = true;
                dir = -dir;
                progress = 0;
                game.wallEvent(this, "returning");
            } else {
                removed = true;
            }
            return;
        }
        if (types.contains(WallType.SIKE) && sikeState == 0 && progress == ENTRY - 1) {
            sikeState = 1;
            sikeContinues = rnd.nextBoolean();
            pause = 8 + rnd.nextInt(16);
            game.wallEvent(this, "sike-stop");
            return;
        }
        if (types.contains(WallType.TRICK) && !tricked && progress == ENTRY + 1) {
            tricked = true;
            removed = true;
            game.wallEvent(this, "trick");
            return;
        }
        if (types.contains(WallType.ENDER) && !endered && progress == ENTRY - 1) {
            endered = true;
            dir = -dir; // mirrors the position to the other side of the platform
            game.wallEvent(this, "ender");
            return;
        }
        if (types.contains(WallType.SIDESWIPE) && !swiped && progress == ENTRY - 2) {
            swiped = true;
            game.wallEvent(this, "sideswipe-from");
            axisX = !axisX;            // a quarter turn: same distance out, from a neighbouring side
            dir = rnd.nextBoolean() ? 1 : -1;
            game.wallEvent(this, "sideswipe");
            return;
        }
        if (types.contains(WallType.WARP) && !warped && progress == warpAt) {
            warped = true;
            progress = ENTRY - 1;
            game.wallEvent(this, "warp");
            return;
        }
        if (types.contains(WallType.MORPH) && !morphed && progress == ENTRY - 2) {
            morphed = true;
            carve(game.floorLanes(axisX), patternName);
            game.wallEvent(this, "morph");
        }
        if (freezeAt.remove(progress)) {
            pause = 15 + rnd.nextInt(20);
            game.wallEvent(this, "frozen");
        }
    }

    /** Vengeful: slide one lane towards the chosen player's lateral position. */
    private void trackTarget(HoleInTheWallGame game) {
        double lat = game.vengefulTarget(this);
        if (Double.isNaN(lat)) return;
        int start = (LANES - VENGEFUL_WIDTH) / 2;
        int want = (int) Math.floor(lat) + Arena.LANE_OFF - start - VENGEFUL_WIDTH / 2;
        want = Math.max(-start, Math.min(LANES - VENGEFUL_WIDTH - start, want));
        if (want > shift) shift++;
        else if (want < shift) shift--;
        else return;
        placeNarrow();
    }
}
