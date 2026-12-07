package com.mcm.games.race.model;

import com.mcm.games.race.model.TgMapData.Placement;
import com.mcm.games.race.model.TgMapData.Pos;
import com.mcm.games.race.model.TgMapData.Region;
import com.mcm.games.race.model.TgMapData.Spawn;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Interactive parts of a map (pure Java, local coordinates like {@link TgMapData}), returned by
 * {@link TgMap#features()}. Everything is optional; {@link #NONE} is the default for maps without features.
 * The pose / cell maths live here so the runtime and the offline validators use exactly the same model.
 *
 * <ul>
 *   <li>{@link Mover}: a moving hazard shown with block display entities (pendulum, rotor, slider). The runtime
 *       animates it from GO (frozen at its rest pose before), tests every racer against its hazard boxes each tick
 *       (a hit = the same as touching a hazard block: back to the last checkpoint), and optionally ({@link Mover#solid})
 *       keeps invisible barrier blocks under its current cells so boats collide with it for real.</li>
 *   <li>{@link Toggle}: timed real-block changes (gates, sweeping arms, sliding barges, ice turning to slush). Frame 0
 *       is the state the generator placed in {@link TgMapData#blocks}. Placed without physics; a solid block is never
 *       set into a cell a boat or player occupies (it waits until the cell is free). Indicator blocks switch to
 *       {@link Toggle#warnBlock} during the last {@link Toggle#warnTicks} before every frame marked {@code warn}.</li>
 *   <li>{@link BonusGate}: line bonus. Passing through the box pays the gate's tier once per racer per
 *       {@link BonusGate#group} (the best tier flown in that group counts), paid only on finishing, capped per round.</li>
 *   <li>{@link Checkpoint}: crossing the trigger box raises the racer's checkpoint (highest {@code order} counts).
 *       Void / hazard / mover / lethal-fall respawns go to a spawn of the highest checkpoint with a fresh kit.</li>
 *   <li>{@link Refill}: elytra rocket refill: passing through the box gives {@code rockets} fireworks once per attempt
 *       (an attempt ends at every respawn).</li>
 *   <li>{@link Depot}: boat depot: a racer on foot (not in a vehicle) inside the area gets a fresh boat at
 *       {@code boat} and is seated in it; their old boat is removed.</li>
 * </ul>
 */
public final class MapFeatures {
    public static final MapFeatures NONE = new MapFeatures();

    public final List<Mover> movers = new ArrayList<>();
    public final List<Toggle> toggles = new ArrayList<>();
    public final List<BonusGate> gates = new ArrayList<>();
    public final List<Checkpoint> checkpoints = new ArrayList<>();
    public final List<Refill> refills = new ArrayList<>();
    public final List<Depot> depots = new ArrayList<>();
    public final List<Trap> traps = new ArrayList<>();
    /** Boost / slow zones (boat maps: a push along the lane when you pass through, with a cooldown). */
    public final List<Zone> zones = new ArrayList<>();
    /** Fork metadata (HUD / stats only). */
    public final List<Fork> forks = new ArrayList<>();
    /** Signal lamps driven by rotor movers. */
    public final List<Lamp> lamps = new ArrayList<>();
    /** Gates that send a racer back when crossed against their direction (rejoin rings: no re-entering a branch). */
    public final List<Gate> noReverse = new ArrayList<>();
    /** Animated direction arrows on the lane surface (generic map.yml feature {@code arrows}); see {@link Arrow}. */
    public final List<Arrow> arrows = new ArrayList<>();
    /** Course centre lines in driving direction (map.yml {@code routes}): respawns face along the nearest one. */
    public final List<Route> routes = new ArrayList<>();
    /** Boat-boat collision (boat maps): default false = boats pass through each other (scoreboard team, collision rule never). */
    public boolean boatCollision = false;
    /** Number of laps (1 = point-to-point, the default). With 2+ the lap line must be crossed after the last checkpoint. */
    public int laps = 1;
    /** Mandatory ordered course (checkpoints + lap line); null = old optional checkpoints. */
    public Course course;
    /** Off-lane guard (boats that leave the lane surface for too long are put back); null = none. */
    public LaneGuard laneGuard;

    /**
     * Elytra maps (owner, feedback 3): a crash - slamming into a wall or screen, a hard landing or a long fall - sends
     * the racer back to the last checkpoint ("they need to go through the holes, otherwise they die"). Detected by the
     * game every tick (CrashCheck), config {@code elytra.crash-kills}.
     */
    public boolean crashKills;
    /** map.yml respawn-at-start (owner 2026-12-06, TSF): dying sends the racer back to the start of the map, never to a checkpoint. */
    public boolean respawnAtStart;
    /** Optional floor rule (config {@code elytra.floor-kills}, default off): standing on one of these blocks = a crash. */
    public final java.util.Set<String> floorBlocks = new java.util.HashSet<>();
    /** ... except inside these regions (landing field, ledges). */
    public final List<Region> floorSafe = new ArrayList<>();
    /**
     * E4: per-map floor rule. null = config {@code elytra.floor-kills}; true / false overrides it for this map. With true and an
     * empty {@link #floorBlocks}, ANY ground outside {@link #floorSafe} counts (TSF: touching the ground inside a tunnel = death).
     */
    public Boolean floorKills = null;
    /**
     * map.yml respawn-sections (owner 2026-12-07, TSF: "every map is split into like 4 distinct areas - a nether area, a slime area ...
     * put a checkpoint between every area ... you get set back to the start of your current section"). In order; section k starts once
     * the racer has passed checkpoint {@link Section#fromCheckpoint()} (0 = the start). A death / crash / landing puts the racer at the
     * start of the section they are in (spawn null = the map start); the fine checkpoints only feed the place / gap HUD.
     */
    public final List<Section> sections = new ArrayList<>();
    /** Owner 2026-12-07 (TSF): firework rockets given on every respawn after GO, never more than this many in the inventory (0 = off). */
    public int respawnRockets = 0;
    /** ... and how long (ticks) their elytra boost lasts (0 = vanilla; a flight-1 rocket boosts about 20 to 31 ticks). */
    public int respawnRocketBoostTicks = 0;
    /** E3: rocket floor. A racer holding fewer firework rockets than this after a checkpoint or a respawn is topped up (0 = off). */
    public int minRockets = 0;
    /** Firework rockets in the elytra kit for this map (null = config {@code kit.fireworks}; 0 = a pure glide map, no rockets). */
    public Integer kitRockets = null;
    /**
     * Deprecated, no longer read: the crash rule used to skip these blocks (ring frames: "clipping a frame is not a crash"). Owner,
     * 2026-11-30: ring frames and their inner edges must crash like any solid block, so every solid block counts. The key in map.yml
     * ({@code crash-ignore}) is still parsed so old files load.
     */
    public final java.util.Set<String> crashIgnore = new java.util.HashSet<>();
    /**
     * Wrong-way timer (elytra courses, 0 = off): a racer whose velocity points more than 120 degrees away from their next checkpoint
     * for {@code wrongWayTicks / 2} gets a WRONG WAY title; after {@code wrongWayTicks} they are sent back to their last checkpoint.
     */
    public int wrongWayTicks = 0;
    /**
     * Ring-shaped course markers (elytra): checkpoint order -> {cx, cy, cz, nx, ny, nz, r} in map-local coordinates (order 0 = the lap
     * line). When a checkpoint has one, its next-gate marker is a per-player particle rim around the ring (plus faint guide particles
     * towards it) instead of the posts-and-beam arch.
     */
    public final Map<Integer, double[]> markerRings = new java.util.HashMap<>();

    /** Highest checkpoint order (the number of mandatory checkpoints per lap; alternates share an order). */
    public int lastOrder() { int m = 0; for (Checkpoint c : checkpoints) m = Math.max(m, c.order()); return m; }

    public boolean isEmpty() {
        return movers.isEmpty() && toggles.isEmpty() && gates.isEmpty() && checkpoints.isEmpty() && refills.isEmpty() && depots.isEmpty() && traps.isEmpty() && zones.isEmpty() && lamps.isEmpty() && noReverse.isEmpty() && arrows.isEmpty() && routes.isEmpty() && course == null && laneGuard == null && !crashKills && sections.isEmpty();
    }

    // ================================================================== bonus, checkpoints, refills, depots

    /** Tier: 1 = orange (medium), 2 = red (hard); 3 = brutal (unused since feedback 3, paid like the last tier in bonus.tier-points). */
    public record BonusGate(String group, String name, int tier, Region box) {}

    /**
     * One checkpoint gate. Several records may share one {@code order} (alternates: one per branch of a fork): passing any of them
     * satisfies that order, and the racer respawns at the spawn of the gate they actually passed. {@code branch} names the line
     * ("F2 hard", "F2 easy"; null = shared course).
     */
    /** A respawn section: name, checkpoint order that opens it (0 = start) and where a racer in it respawns (null = the map start). */
    public record Section(String name, int fromCheckpoint, Spawn spawn) {}

    public record Checkpoint(int order, String name, Region trigger, List<Spawn> spawns, List<Spawn> boats, Gate gate, String branch, double airSpeed) {
        public Checkpoint(int order, String name, Region trigger, List<Spawn> spawns, List<Spawn> boats, Gate gate, String branch) { this(order, name, trigger, spawns, boats, gate, branch, 0); }
        public Checkpoint(int order, String name, Region trigger, List<Spawn> spawns, List<Spawn> boats, Gate gate) { this(order, name, trigger, spawns, boats, gate, null, 0); }
        public Checkpoint(int order, String name, Region trigger, List<Spawn> spawns, List<Spawn> boats) { this(order, name, trigger, spawns, boats, null, null, 0); }
        /**
         * E2 air checkpoint: one spawn, no boats, no gate, no branch. {@code airSpeed > 0} = the respawn is mid-air: the racer is launched
         * along the spawn's yaw / pitch at this speed (blocks/tick) and starts gliding one tick later.
         */
        public Checkpoint(int order, String name, Region trigger, Spawn spawn, double airSpeed) { this(order, name, trigger, List.of(spawn), List.of(), null, null, airSpeed); }
    }

    /** Fork metadata for the HUD and stats: shared gate orders around the fork and the names of its lines. */
    public record Fork(String id, String name, int entryOrder, int rejoinOrder, List<String> lines) {}

    /**
     * Signal lamp for a rotor mover (paddle wheel gate). It shows what the gate will look like {@code lead} ticks from now:
     * green = the bar is lined up with the lane (within {@code window} degrees either side) and stays so for more than
     * {@code amber} ticks after arrival, amber = open on arrival but closing within {@code amber} ticks, red = closed.
     * {@code cells} = the red / amber / green lamp regions; the lit one gets {@code lit[i]}, the others the generator's (dark) blocks.
     */
    /**
     * Direction arrow: a marching group of chevrons on the lane surface at (x, z) pointing along (dx, dz), {@code size} blocks wide,
     * optionally with a floating label. Styles pick the colour: easy (green), hard (red), merge (cyan), turn (amber), other (white).
     */
    public record Arrow(double x, double z, double dx, double dz, double size, String style, String label, double y) {
        /** Old form: the arrow lies at the default height (local y 1.03, just above a y 0 lane). */
        public Arrow(double x, double z, double dx, double dz, double size, String style, String label) { this(x, z, dx, dz, size, style, label, Double.NaN); }
        /** Local y of the arrow's underside: {@code y} when set (per-arrow height, lanes at several levels), else 1.03. */
        public double baseY() { return Double.isNaN(y) ? 1.03 : y; }
    }

    /** A course centre line (map-local x, z) in driving direction. */
    public record Route(String name, double[][] pts) {
        /** Nearest point's heading as {yawDegrees, distance} (Minecraft yaw), or null when none is within {@code maxDist}. */
        public double[] heading(double x, double z, double maxDist) {
            int best = -1; double bd = maxDist * maxDist;
            for (int i = 0; i < pts.length; i++) {
                double d = (pts[i][0] - x) * (pts[i][0] - x) + (pts[i][1] - z) * (pts[i][1] - z);
                if (d < bd) { bd = d; best = i; }
            }
            if (best < 0) return null;
            int a = Math.max(0, best - 2), b = Math.min(pts.length - 1, best + 2);
            double dx = pts[b][0] - pts[a][0], dz = pts[b][1] - pts[a][1];
            if (dx * dx + dz * dz < 1e-9) return null;
            return new double[]{-Math.toDegrees(Math.atan2(dx, dz)), Math.sqrt(bd)};
        }
    }

    public record Lamp(String name, String mover, double dirX, double dirZ, double window, int lead, int amber, List<Region> cells, List<String> lit) {}

    /**
     * Oriented gate: a slab across the lane. Centre (cx, cz), unit direction of travel (dirX, dirZ), half width across the
     * lane, half depth along it, y range. {@link #through} also catches a fast boat that jumps over the slab in one tick
     * (the sampled segment is tested against the slab every half block).
     */
    public record Gate(double cx, double cz, double dirX, double dirZ, double halfW, double halfD, double y0, double y1) {
        public double along(double x, double z) { return (x - cx) * dirX + (z - cz) * dirZ; }
        public double across(double x, double z) { return -(x - cx) * dirZ + (z - cz) * dirX; }
        public boolean contains(double x, double y, double z) {
            return y >= y0 && y <= y1 && Math.abs(along(x, z)) <= halfD && Math.abs(across(x, z)) <= halfW;
        }
        public boolean through(double x0, double yy0, double z0, double x1, double yy1, double z1) {
            double a0 = along(x0, z0), a1 = along(x1, z1);
            if (Math.min(a0, a1) > halfD || Math.max(a0, a1) < -halfD) return false;
            double len = Math.sqrt((x1 - x0) * (x1 - x0) + (z1 - z0) * (z1 - z0));
            int n = Math.max(1, Math.min(60, (int) Math.ceil(len / 0.5)));
            for (int k = 0; k <= n; k++) {
                double u = k / (double) n;
                if (contains(x0 + (x1 - x0) * u, yy0 + (yy1 - yy0) * u, z0 + (z1 - z0) * u)) return true;
            }
            return false;
        }
        /** Is the sampled position moving in the gate's direction (dot of the step with the direction >= 0)? */
        public boolean forward(double x0, double z0, double x1, double z1) { return (x1 - x0) * dirX + (z1 - z0) * dirZ >= -0.001; }
        public Region bounds() {
            double ex = Math.abs(dirX) * halfD + Math.abs(dirZ) * halfW, ez = Math.abs(dirZ) * halfD + Math.abs(dirX) * halfW;
            return Region.of((int) Math.floor(cx - ex), (int) Math.floor(y0), (int) Math.floor(cz - ez), (int) Math.floor(cx + ex), (int) Math.floor(y1), (int) Math.floor(cz + ez));
        }
    }

    /**
     * Ordered mandatory checkpoints + the lap line (counts a lap after the last checkpoint) and the lap-start spawn.
     * {@code strict} (map.yml {@code course.strict-gates}): flying forward through the PLANE of the next gate outside its opening is a
     * miss at once (the ring does not count, back to the last checkpoint) instead of only when a later gate is crossed.
     */
    public record Course(boolean mandatory, Gate lapLine, Spawn lapSpawn, String missedTitle, boolean strict) {
        public Course(boolean mandatory, Gate lapLine, Spawn lapSpawn, String missedTitle) { this(mandatory, lapLine, lapSpawn, missedTitle, false); }
    }

    /** Off-lane guard: boats not over one of {@code blocks} (block ids) for {@code ticks} are put back at the last good position. */
    public record LaneGuard(java.util.Set<String> blocks, int ticks, int boatlessTicks) {}

    public enum ZoneKind { BOOST, SLOW, AIR_BOOST }

    /**
     * Boost / slow zone. BOOST: when a racer passes through the gate (once per {@code cooldownTicks}) their velocity along the
     * gate direction becomes min(cap, max(current, 0.6) + push) blocks per tick, the sideways part is damped; SLOW: while
     * inside, horizontal velocity is multiplied by {@code factor} each tick (only while the zone is "on": {@code onTicks} of
     * every onTicks + offTicks, from GO, shifted by phase; offTicks 0 = always).
     */
    public record Zone(String name, ZoneKind kind, Gate gate, double push, double cap, double factor, int cooldownTicks,
                       int onTicks, int offTicks, int phaseTicks, List<Part> parts, String sound, double lift) {
        public Zone(String name, ZoneKind kind, Gate gate, double push, double cap, double factor, int cooldownTicks,
                    int onTicks, int offTicks, int phaseTicks, List<Part> parts, String sound) {
            this(name, kind, gate, push, cap, factor, cooldownTicks, onTicks, offTicks, phaseTicks, parts, sound, 0);
        }

        /**
         * E1 elytra boost ring (Clouds 2 feel). The ring is the gate slab: centre (cx, cz), travel direction (dirX, dirZ), halfW = radius,
         * halfD = 1.5, y0 / y1 = cy -+ radius; the runtime treats it as a disc (crossing point within radius of (cx, cy, cz)).
         * push = target speed (b/t), cap = max speed after the boost, factor = look weight (0 = ring axis only, 1 = pure look
         * direction), cooldown 40 ticks per racer, glide required.
         */
        public static Zone airRing(String name, double cx, double cy, double cz, double dirX, double dirZ, double radius, double speed) {
            return airRing(name, cx, cy, cz, dirX, dirZ, radius, speed, 0);
        }

        /** {@link #airRing} plus an upward kick: {@code lift} b/t is added to the vertical velocity after the boost (lift rings for climbs). */
        public static Zone airRing(String name, double cx, double cy, double cz, double dirX, double dirZ, double radius, double speed, double lift) {
            double l = Math.sqrt(dirX * dirX + dirZ * dirZ);
            return new Zone(name, ZoneKind.AIR_BOOST, new Gate(cx, cz, dirX / l, dirZ / l, radius, 1.5, cy - radius, cy + radius), speed, speed + 0.2, 0.5, 40,
                    0, 0, 0, List.of(), null, lift);
        }

        /** Ring centre y of an AIR_BOOST zone. */
        public double cy() { return (gate.y0() + gate.y1()) / 2; }

        public boolean on(long t) {
            if (offTicks <= 0) return true;
            long p = onTicks + offTicks;
            return Math.floorMod(t + phaseTicks, p) < onTicks;
        }
    }

    /** What a mover does to a racer it hits. */
    public enum HitMode { KILL, SHOVE, SLOW }

    /**
     * Custom-model visual of a mover or zone: an item display (base item {@code base}, resource pack custom_model_data
     * {@code model}) of real size (sx, sy, sz) blocks centred at (x, y, z) in the mover frame (map coordinates for a zone),
     * turned {@code yaw} degrees about y inside that frame. {@code fixed}: stays at its place instead of following the
     * mover (decals such as the falling-timber shadow); {@code warnOnly}: only shown while the mover is warning / biting.
     * Without the pack the base item (a plain block) shows as a coloured box of the same size.
     */
    public record Part(String base, int model, double x, double y, double z, double sx, double sy, double sz, double yaw,
                       boolean fixed, boolean warnOnly, boolean glow) {}

    /** Extra mover behaviour; {@link #NONE} = the original (kill on hit, no extra telegraph). */
    public record Fx(HitMode hit, double shove, double slowFactor, int slowTicks, int warnTicks, int blades, double biteAngle,
                     List<Part> parts, String warnSound, String sound2, boolean ignoreImmunity) {
        /** {@code ignoreImmunity}: the mover also kills a racer in the respawn grace period (Loop Lake pits: the checkpoint spawn is a few blocks before them). */
        public Fx(HitMode hit, double shove, double slowFactor, int slowTicks, int warnTicks, int blades, double biteAngle,
                  List<Part> parts, String warnSound, String sound2) {
            this(hit, shove, slowFactor, slowTicks, warnTicks, blades, biteAngle, parts, warnSound, sound2, false);
        }
        public static final Fx NONE = new Fx(HitMode.KILL, 0.7, 0.93, 25, 20, 1, 0, List.of(), null, null);
    }


    public record Refill(String name, Region box, int rockets) {}

    public record Depot(String name, Region area, Spawn boat) {}

    /**
     * A block that gives way under a racer: when a racer's feet enter {@code trigger}, it creaks (telegraph sound),
     * {@code delayTicks} later the {@code gone} cells turn to air and {@code falling} drops as a falling block (no
     * damage, never lands); {@code restoreTicks} after that the cells get their generator blocks back (only once
     * nobody stands in them).
     */
    public record Trap(String name, Region trigger, List<Pos> gone, String falling, int delayTicks, int restoreTicks, String warnSound, String dropSound) {}

    // ================================================================== movers

    public enum Motion { PENDULUM, ROTOR, SLIDER }

    /** Axis-aligned box of a mover in its own frame (pivot = origin); {@code hazard} = part of the hit test. */
    public record Box(double x0, double y0, double z0, double x1, double y1, double z1, String block, boolean hazard) {}

    /**
     * One moving hazard. Pivot (px, py, pz) in local map coordinates. PENDULUM: swings {@code amplitude} degrees either
     * side about {@code axis} ('x' or 'z'), angle = amplitude * sin(2 pi u). ROTOR: turns 360 degrees per period about
     * {@code axis}, starting at {@code amplitude} degrees. SLIDER: moves by (dx, dy, dz) and back: rest (open)
     * {@code openTicks}, move {@code moveTicks}, extended (closed) {@code closedTicks}, move back {@code moveTicks}.
     * u = ((t + phaseTicks) mod period) / period, t = ticks since GO.
     */
    public record Mover(String name, double px, double py, double pz, Motion motion, char axis, double amplitude,
                        double dx, double dy, double dz, int periodTicks, int openTicks, int moveTicks, int closedTicks,
                        int phaseTicks, List<Box> boxes, boolean solid, String sound, int tier, Fx fx, double frameYaw) {

        public static Mover pendulum(String name, double px, double py, double pz, char axis, double ampDeg, int period, int phase, List<Box> boxes) {
            return new Mover(name, px, py, pz, Motion.PENDULUM, axis, ampDeg, 0, 0, 0, period, 0, 0, 0, phase, boxes, false, "entity.player.attack.sweep", 0, Fx.NONE, 0);
        }

        public static Mover rotor(String name, double px, double py, double pz, char axis, double startDeg, int period, int phase, List<Box> boxes) {
            return new Mover(name, px, py, pz, Motion.ROTOR, axis, startDeg, 0, 0, 0, period, 0, 0, 0, phase, boxes, false, "block.grindstone.use", 0, Fx.NONE, 0);
        }

        public static Mover slider(String name, double px, double py, double pz, double dx, double dy, double dz,
                                   int open, int move, int closed, int phase, List<Box> boxes) {
            return new Mover(name, px, py, pz, Motion.SLIDER, 'y', 0, dx, dy, dz, open + 2 * move + closed, open, move, closed, phase, boxes, false, "block.piston.extend", 0, Fx.NONE, 0);
        }

        public Mover withSolid() {
            return new Mover(name, px, py, pz, motion, axis, amplitude, dx, dy, dz, periodTicks, openTicks, moveTicks, closedTicks, phaseTicks, boxes, true, sound, tier, fx, frameYaw);
        }

        /** Line this mover is aimed at (validators): 0 easy, 1 medium, 2 hard, -1 all lines. */
        public Mover withTier(int t) {
            return new Mover(name, px, py, pz, motion, axis, amplitude, dx, dy, dz, periodTicks, openTicks, moveTicks, closedTicks, phaseTicks, boxes, solid, sound, t, fx, frameYaw);
        }

        /** The whole mover frame (pivot, boxes, motion axis, slide) turned {@code yawDeg} about y: lane-aligned traps on diagonal lanes. */
        public Mover withYaw(double yawDeg) {
            return new Mover(name, px, py, pz, motion, axis, amplitude, dx, dy, dz, periodTicks, openTicks, moveTicks, closedTicks, phaseTicks, boxes, solid, sound, tier, fx, yawDeg);
        }

        public Mover withFx(Fx f) {
            return new Mover(name, px, py, pz, motion, axis, amplitude, dx, dy, dz, periodTicks, openTicks, moveTicks, closedTicks, phaseTicks, boxes, solid, sound, tier, f, frameYaw);
        }

        /**
         * Ticks (in the shifted period time) at which this mover "bites": a slider starts to close, a rotor blade crosses its
         * bite angle, a pendulum passes the bottom. The telegraph (sound + glow + particles) starts {@code fx.warnTicks} before each.
         */
        public double[] bites() {
            double p = Math.max(1, periodTicks);
            return switch (motion) {
                case SLIDER -> new double[]{openTicks};
                case PENDULUM -> new double[]{0, p / 2};
                case ROTOR -> {
                    int n = Math.max(1, fx.blades());
                    double[] b = new double[n];
                    for (int k = 0; k < n; k++) b[k] = ((((fx.biteAngle() - amplitude) / 360.0 + k / (double) n) % 1.0) + 1.0) % 1.0 * p;
                    yield b;
                }
            };
        }

        /** Ticks from t to the next bite, in (0, period]. */
        public double ticksToBite(double t) {
            double p = Math.max(1, periodTicks);
            double k = ((t + phaseTicks) % p + p) % p;
            double best = Double.MAX_VALUE;
            for (double b : bites()) { double d = ((b - k) % p + p) % p; if (d == 0) d = p; best = Math.min(best, d); }
            return best;
        }

        /** Nearest point (map coordinates) of a hazard box to the sphere centre at tick t, or null if none within r. */
        public double[] nearest(double t, double x, double y, double z, double r) {
            double[] l = toLocal(t, x, y, z);
            double bestD = Double.MAX_VALUE; double[] best = null;
            for (Box b : boxes) {
                if (!b.hazard()) continue;
                double cx = Math.max(b.x0(), Math.min(b.x1(), l[0])), cy = Math.max(b.y0(), Math.min(b.y1(), l[1])), cz = Math.max(b.z0(), Math.min(b.z1(), l[2]));
                double d = (l[0] - cx) * (l[0] - cx) + (l[1] - cy) * (l[1] - cy) + (l[2] - cz) * (l[2] - cz);
                if (d < bestD && d <= r * r) { bestD = d; best = toMap(t, cx, cy, cz); }
            }
            return best;
        }

        public Mover withSound(String s) {
            return new Mover(name, px, py, pz, motion, axis, amplitude, dx, dy, dz, periodTicks, openTicks, moveTicks, closedTicks, phaseTicks, boxes, solid, s, tier, fx, frameYaw);
        }

        /** Rotation angle (degrees) at tick t. */
        public double angle(double t) {
            double u = frac(t);
            return switch (motion) {
                case PENDULUM -> amplitude * Math.sin(2 * Math.PI * u);
                case ROTOR -> amplitude + 360 * u;
                case SLIDER -> 0;
            };
        }

        /** Slider extension 0 (rest) .. 1 (extended) at tick t. */
        public double extension(double t) {
            if (motion != Motion.SLIDER) return 0;
            double k = frac(t) * periodTicks;
            if (k < openTicks) return 0;
            k -= openTicks;
            if (k < moveTicks) return smooth(k / moveTicks);
            k -= moveTicks;
            if (k < closedTicks) return 1;
            k -= closedTicks;
            return 1 - smooth(Math.min(1, k / moveTicks));
        }

        /** Ticks until the slider next starts to extend (0 while moving / extended). */
        public double ticksToClose(double t) {
            double k = frac(t) * periodTicks;
            return k < openTicks ? openTicks - k : 0;
        }

        private double frac(double t) {
            double p = Math.max(1, periodTicks);
            double u = ((t + phaseTicks) % p + p) % p;
            return u / p;
        }

        /** Sine ease: zero speed AND zero acceleration at both ends (smoothstep jerks at the turnaround). */
        private static double smooth(double x) { return 0.5 - 0.5 * Math.cos(Math.PI * Math.max(0, Math.min(1, x))); }

        /** Local (mover frame) -> map: rotation (about axis) then slide. Returns {x, y, z}. */
        public double[] toMap(double t, double lx, double ly, double lz) {
            double[] r = rot(angle(t), lx, ly, lz, false);
            double e = extension(t);
            double[] q = yaw(frameYaw, r[0] + dx * e, r[1] + dy * e, r[2] + dz * e, false);
            return new double[]{px + q[0], py + q[1], pz + q[2]};
        }

        /** Map -> local (mover frame). */
        public double[] toLocal(double t, double x, double y, double z) {
            double e = extension(t);
            double[] q = yaw(frameYaw, x - px, y - py, z - pz, true);
            return rot(angle(t), q[0] - dx * e, q[1] - dy * e, q[2] - dz * e, true);
        }

        /** Frame yaw about y (same convention as {@link #rot} for axis 'y' and JOML rotateY). */
        private static double[] yaw(double deg, double x, double y, double z, boolean inverse) {
            if (deg == 0) return new double[]{x, y, z};
            double a = Math.toRadians(inverse ? -deg : deg), c = Math.cos(a), s = Math.sin(a);
            return new double[]{x * c + z * s, y, -x * s + z * c};
        }

        private double[] rot(double deg, double x, double y, double z, boolean inverse) {
            if (deg == 0) return new double[]{x, y, z};
            double a = Math.toRadians(inverse ? -deg : deg), c = Math.cos(a), s = Math.sin(a);
            return switch (axis) {
                case 'x' -> new double[]{x, y * c - z * s, y * s + z * c};
                case 'y' -> new double[]{x * c + z * s, y, -x * s + z * c};
                default -> new double[]{x * c - y * s, x * s + y * c, z};
            };
        }

        /** Unit quaternion {x, y, z, w} of the rotation at tick t (for display transformations). */
        public float[] quaternion(double t) {
            double a = Math.toRadians(angle(t)) / 2, s = Math.sin(a);
            return switch (axis) {
                case 'x' -> new float[]{(float) s, 0, 0, (float) Math.cos(a)};
                case 'y' -> new float[]{0, (float) s, 0, (float) Math.cos(a)};
                default -> new float[]{0, 0, (float) s, (float) Math.cos(a)};
            };
        }

        /** Largest distance from the pivot any box corner reaches (plus the slide), for a cheap distance pre-check. */
        public double reach() {
            double m = 0;
            for (Box b : boxes)
                for (double x : new double[]{b.x0(), b.x1()}) for (double y : new double[]{b.y0(), b.y1()}) for (double z : new double[]{b.z0(), b.z1()})
                    m = Math.max(m, Math.sqrt(x * x + y * y + z * z));
            return m + Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        /** Does a sphere (centre x,y,z in map coordinates, radius r) touch a hazard box at tick t? */
        public boolean hits(double t, double x, double y, double z, double r) {
            double[] l = toLocal(t, x, y, z);
            for (Box b : boxes) {
                if (!b.hazard()) continue;
                double cx = Math.max(b.x0(), Math.min(b.x1(), l[0])), cy = Math.max(b.y0(), Math.min(b.y1(), l[1])), cz = Math.max(b.z0(), Math.min(b.z1(), l[2]));
                double ddx = l[0] - cx, ddy = l[1] - cy, ddz = l[2] - cz;
                if (ddx * ddx + ddy * ddy + ddz * ddz <= r * r) return true;
            }
            return false;
        }

        /** Map block cells whose centre lies inside a hazard box at tick t (solid barrier cells, previews). */
        public List<Pos> cells(double t) {
            List<Pos> out = new ArrayList<>();
            double rr = reach() + 1;
            java.util.Set<Long> seen = new java.util.HashSet<>();
            double[] c = toMap(t, 0, 0, 0);
            for (Box b : boxes) {
                if (!b.hazard()) continue;
                // sample the box in its own frame at 0.5 steps and collect the cells (robust under rotation)
                for (double x = b.x0() + 0.25; x < b.x1(); x += 0.5)
                    for (double y = b.y0() + 0.25; y < b.y1(); y += 0.5)
                        for (double z = b.z0() + 0.25; z < b.z1(); z += 0.5) {
                            double[] m = toMap(t, x, y, z);
                            int bx = (int) Math.floor(m[0]), by = (int) Math.floor(m[1]), bz = (int) Math.floor(m[2]);
                            if (Math.abs(bx - c[0]) > rr + 2) continue;
                            if (seen.add(TgMapData.SparseBlocks.key(bx, by, bz))) out.add(new Pos(bx, by, bz));
                        }
            }
            return out;
        }

        /** Every box drawn as blocks at tick t (preview only; rotated boxes are approximated by their sampled cells). */
        public Map<Pos, String> render(double t) {
            Map<Pos, String> out = new LinkedHashMap<>();
            for (Box b : boxes)
                for (double x = b.x0() + 0.25; x < b.x1(); x += 0.5)
                    for (double y = b.y0() + 0.25; y < b.y1(); y += 0.5)
                        for (double z = b.z0() + 0.25; z < b.z1(); z += 0.5) {
                            double[] m = toMap(t, x, y, z);
                            out.put(new Pos((int) Math.floor(m[0]), (int) Math.floor(m[1]), (int) Math.floor(m[2])), b.block());
                        }
            return out;
        }
    }

    // ================================================================== toggles

    /** One state of a toggle: lasts {@code ticks}; {@code warn} = its start is announced by the indicators. */
    public record Frame(int ticks, List<Placement> blocks, boolean warn) {}

    public record Toggle(String name, int phaseTicks, List<Frame> frames, List<Pos> indicators, String warnBlock, int warnTicks,
                         String sound, int tier) {
        public int period() { int p = 0; for (Frame f : frames) p += f.ticks(); return Math.max(1, p); }

        /** Frame index at tick t (t = ticks since GO). */
        public int frameAt(long t) {
            long k = Math.floorMod(t + phaseTicks, (long) period());
            for (int i = 0; i < frames.size(); i++) { if (k < frames.get(i).ticks()) return i; k -= frames.get(i).ticks(); }
            return frames.size() - 1;
        }

        /** True while the indicators should show the warning (the last warnTicks before a frame with warn). */
        public boolean warning(long t) {
            int i = frameAt(t);
            int next = (i + 1) % frames.size();
            if (!frames.get(next).warn()) return false;
            long k = Math.floorMod(t + phaseTicks, (long) period());
            long end = 0;
            for (int j = 0; j <= i; j++) end += frames.get(j).ticks();
            return end - k <= warnTicks;
        }

        /**
         * Build a toggle from complete states: each state maps cells to blocks (null = air); cells missing from a state
         * get {@code base} (what the map has there in frame 0 / the generator's block, or air). Every frame then sets
         * the whole union, so applying any frame alone gives a consistent picture.
         */
        public static Toggle ofStates(String name, int phase, List<Map<Pos, String>> states, int[] ticks, boolean[] warn,
                                      Map<Pos, String> base, List<Pos> indicators, String warnBlock, int warnTicks, String sound, int tier) {
            java.util.LinkedHashSet<Pos> union = new java.util.LinkedHashSet<>();
            for (Map<Pos, String> s : states) union.addAll(s.keySet());
            List<Frame> frames = new ArrayList<>();
            for (int i = 0; i < states.size(); i++) {
                List<Placement> pl = new ArrayList<>();
                for (Pos p : union) {
                    String b = states.get(i).containsKey(p) ? states.get(i).get(p) : base.get(p);
                    pl.add(new Placement(p.x(), p.y(), p.z(), b));
                }
                frames.add(new Frame(ticks[i], pl, warn[i]));
            }
            return new Toggle(name, phase, frames, indicators, warnBlock, warnTicks, sound, tier);
        }
    }
}
