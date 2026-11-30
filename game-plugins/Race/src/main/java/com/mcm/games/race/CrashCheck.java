package com.mcm.games.race;

import com.mcm.games.race.model.MapFeatures;
import com.mcm.games.race.model.TgMapData;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Crash rule for elytra maps (owner, feedback 3: "they need to go through the holes, otherwise they die"). No real
 * damage is dealt: a crash sends the racer back to the last checkpoint like a hazard. Checked every tick from the
 * measured movement (position deltas), so it does not depend on vanilla's fly-into-wall speed threshold:
 * <ul>
 *   <li><b>contact</b> (the main rule, any speed): a gliding racer's real hitbox, grown by 0.06, touches the collision shape of ANY
 *       solid block - walls, ceilings, ring frames and their inner edges (no block is exempt). Tested on every move packet (PlayerMoveEvent,
 *       walked like vanilla's collision: y, then the faster horizontal axis, then the other) and again at the end of every tick; the
 *       crash is acted on by the next tick. Blocks only under the feet are the floor and count when descending faster than 0.3 b/t
 *       outside the floor-safe regions;</li>
 *   <li><b>wall slam</b> (old speed-loss rule, kept as a backstop): gliding last tick at >= {@code elytra.crash-min-speed} blocks/tick horizontally, this tick
 *       less than {@code elytra.crash-keep} of that speed is left, and a solid block is right in front of the racer
 *       in the old flight direction (a slow face-plant into a screen counts: 0.25 b/t = 5 b/s);</li>
 *   <li><b>hard landing</b>: gliding and falling faster than {@code elytra.hard-landing-speed} b/t last tick, on the
 *       ground now (a nose dive into the meadow or a ledge);</li>
 *   <li><b>hard fall</b>: on the ground after a fall of {@code elytra.hard-fall-blocks} or more (vanilla fall
 *       distance, not in water);</li>
 *   <li><b>floor</b> (only with {@code elytra.floor-kills: true}, default off): standing on a course floor block
 *       outside the map's safe regions.</li>
 * </ul>
 */
final class CrashCheck {
    private static final class State { double vx, vy, vz; boolean gliding, valid; float fall; }

    private final Map<UUID, State> st = new HashMap<>();

    /** Touches seen on move packets (PlayerMoveEvent) that the next tick() turns into a crash: every client position counts, not only the one sampled each tick. */
    private final Map<UUID, String> pending = new HashMap<>();
    private final Map<UUID, String> pendingHit = new HashMap<>();

    void forget(UUID id) { st.remove(id); pending.remove(id); pendingHit.remove(id); lastMove.remove(id); }

    void clear() { st.clear(); pending.clear(); pendingHit.clear(); lastMove.clear(); }

    /** Horizontal movement of each racer's previous move packet (decides which axis vanilla resolves first, see {@link #moveContact}). */
    private final Map<UUID, double[]> lastMove = new HashMap<>();

    /**
     * One client position packet, {@code from} -> {@code to}. A gliding racer whose hitbox touches a solid block (grown by {@link #EPS})
     * on the way is a crash; it is recorded and acted on by the next {@link #step}. Vanilla leaves a flyer flush against what it hits for
     * only a tick or two while it slides on, so the once-per-tick sample alone misses grazes of ring frames and corners (owner:
     * "sometimes you don't die"). Like vanilla's collision resolution the move is walked as an L: first y, then the horizontal axis the
     * racer was moving faster along (previous packet), then the other. The end point and the two corners are tested.
     */
    void moveContact(Player p, Location from, Location to, MapFeatures mf, double[] local) {
        UUID id = p.getUniqueId();
        State a = st.get(id);
        double dx = to.getX() - from.getX(), dy = to.getY() - from.getY(), dz = to.getZ() - from.getZ();
        double[] prev = lastMove.get(id);
        lastMove.put(id, new double[]{dx, dz});
        if (a == null || !a.valid || pending.containsKey(id) || dx * dx + dy * dy + dz * dz > 64) return;
        double ux = prev != null && Math.abs(prev[0]) + Math.abs(prev[1]) > 0.02 ? prev[0] : dx, uz = prev != null && Math.abs(prev[0]) + Math.abs(prev[1]) > 0.02 ? prev[1] : dz;
        boolean xFirst = Math.abs(ux) >= Math.abs(uz);
        BoundingBox base = p.getBoundingBox().shift(from.getX() - p.getLocation().getX(), from.getY() - p.getLocation().getY(), from.getZ() - p.getLocation().getZ());
        double[][] pts = {{dx, dy, dz}, {xFirst ? dx : 0, dy, xFirst ? 0 : dz}, {0, dy, 0}};   // end, corner after the first horizontal axis, corner after y
        for (double[] o : pts) {
            boolean tch = touchesSolid(p, a, local, mf, base.clone().shift(o[0], o[1], o[2]));
            if (tch) { pending.put(id, "slammed into a wall"); pendingHit.put(id, lastHit + " (move packet)"); return; }
        }
    }

    /**
     * @param vel   measured movement this tick (world blocks/tick)
     * @param fresh the racer was placed / respawned in the last few ticks (state is reset)
     * @param local local map coordinates of the feet (for the floor rule's safe regions)
     * @return the crash description for chat ("slammed into ..."), or null
     */
    String step(Player p, Vector vel, boolean fresh, Settings s, MapFeatures mf, double[] local) {
        lastHit = "";
        State a = st.computeIfAbsent(p.getUniqueId(), k -> new State());
        boolean gl = p.isGliding();
        @SuppressWarnings("deprecation") boolean ground = p.isOnGround();
        float fd = p.getFallDistance();
        String why = null;
        String pend = pending.remove(p.getUniqueId());               // a touch seen on a move packet since the last tick
        String pendDetail = pendingHit.remove(p.getUniqueId());
        if (fresh) {
            p.setFallDistance(0f);
            a.valid = false;
        } else if (a.valid) {
            double hPrev = Math.hypot(a.vx, a.vz), hNow = Math.hypot(vel.getX(), vel.getZ());
            boolean water = p.isInWater() || p.getLocation().getBlock().getType() == Material.WATER;
            boolean fk = mf.floorKills != null ? mf.floorKills : s.floorKills;          // E4: per-map floor rule
            if (pend != null) {
                why = pend; lastHit = pendDetail;
            } else if ((a.gliding || gl) && touchesSolid(p, a, local, mf, p.getBoundingBox())) {
                why = "slammed into a wall";
            } else if (a.gliding && hPrev >= s.crashMinSpeed && hNow < hPrev * s.crashKeep && wallAhead(p.getLocation(), a.vx, a.vz)) {
                why = "slammed into a wall";
            } else if (ground && !water && a.gliding && a.vy <= -s.hardLandingSpeed) {
                why = "nose-dived into the ground";
            } else if (ground && !water && !gl && a.fall >= s.hardFallBlocks) {
                why = "fell " + Math.round(a.fall) + " blocks";
            } else if (fk && ground && !water && onFloor(p, mf, local)) {
                why = mf.floorBlocks.isEmpty() ? "touched the ground" : "touched the canyon floor";
            }
        }
        a.vx = vel.getX(); a.vy = vel.getY(); a.vz = vel.getZ();
        a.gliding = gl;
        a.fall = fd;
        a.valid = why == null;
        return why;
    }

    /** Solid (non-passable) block within 1 block ahead of the racer in direction (vx, vz), at body height. */
    private static boolean wallAhead(Location l, double vx, double vz) {
        double h = Math.hypot(vx, vz);
        if (h < 1e-6) return false;
        double ux = vx / h, uz = vz / h;
        World w = l.getWorld();
        for (double k : new double[]{0.35, 0.7, 1.05})
            for (double dy : new double[]{0.1, 0.5, 0.9}) {
                Block b = w.getBlockAt((int) Math.floor(l.getX() + ux * k), (int) Math.floor(l.getY() + dy), (int) Math.floor(l.getZ() + uz * k));
                if (!b.isPassable()) return true;
            }
        return false;
    }

    /** Contact slack: a hitbox this close to a solid block counts as touching it (vanilla stops a flyer flush against the face). */
    private static final double EPS = 0.06;
    /** Descent speed (b/t) above which touching the top of a block (floor, ring frame bottom) is a crash too. */
    private static final double FLOOR_CRASH_VY = 0.3;

    /**
     * Contact rule: while gliding (this tick or last), the racer's real hitbox, grown by {@link #EPS}, overlaps the collision
     * shape of ANY solid block (walls, ceilings, ring frames and their inner edges) at any speed. Checked at the end position of the tick:
     * vanilla stops a flyer flush against what it hits and keeps it there while it pushes on (a swept diagonal path would false-hit
     * corners the client moved around). Blocks that only lie under the feet are the floor: they count when the racer was
     * descending faster than {@link #FLOOR_CRASH_VY} outside the floor-safe regions (hard landings stay as before).
     */
    private boolean touchesSolid(Player p, State a, double[] local, MapFeatures mf, BoundingBox now) {
        World w = p.getWorld();
        boolean floorCounts = a.vy <= -FLOOR_CRASH_VY;
        if (floorCounts) for (TgMapData.Region r : mf.floorSafe) if (r.contains(local[0], local[1], local[2])) { floorCounts = false; break; }
        return solidIn(w, now.clone().expand(EPS), now, floorCounts);
    }

    /** Last contact (for the debug-hits log): block, position and whether it was the floor rule. */
    String lastHit = "";

    private boolean solidIn(World w, BoundingBox grown, BoundingBox body, boolean floorCounts) {
        for (int x = (int) Math.floor(grown.getMinX()); x <= (int) Math.floor(grown.getMaxX()); x++)
            for (int y = (int) Math.floor(grown.getMinY()); y <= (int) Math.floor(grown.getMaxY()); y++)
                for (int z = (int) Math.floor(grown.getMinZ()); z <= (int) Math.floor(grown.getMaxZ()); z++) {
                    if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
                    Block b = w.getBlockAt(x, y, z);
                    if (b.isEmpty() || b.isLiquid()) continue;
                    for (BoundingBox sb : b.getCollisionShape().getBoundingBoxes()) {
                        BoundingBox wb = sb.clone().shift(x, y, z);
                        if (!wb.overlaps(grown)) continue;
                        boolean floor = wb.getMaxY() <= body.getMinY() + EPS + 1e-4;
                        if (!floor || floorCounts) { lastHit = b.getType().getKey().getKey() + " @" + x + "," + y + "," + z + (floor ? " (floor, descending)" : ""); return true; }
                    }
                }
        return false;
    }

    private static boolean onFloor(Player p, MapFeatures mf, double[] local) {
        Block under = p.getLocation().clone().add(0, -0.2, 0).getBlock();
        // an empty block list = any ground (only reachable with a per-map floorKills: true; the config rule keeps needing a list)
        if (!mf.floorBlocks.isEmpty() && !mf.floorBlocks.contains(under.getType().getKey().getKey())) return false;
        if (mf.floorBlocks.isEmpty() && mf.floorKills == null) return false;
        for (TgMapData.Region r : mf.floorSafe) if (r.contains(local[0], local[1], local[2])) return false;
        return true;
    }
}
