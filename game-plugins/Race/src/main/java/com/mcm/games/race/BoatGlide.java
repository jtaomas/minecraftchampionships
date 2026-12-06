package com.mcm.games.race;

import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Boat;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Keeps a race boat's speed through drops (owner 2026-12-06: "every time a boat goes down a block it loses its momentum").
 *
 * <p>Vanilla 1.21.1 {@code Boat#floatBoat}: a boat whose bounding box is not within 0.001 of a floor is status IN_AIR and its
 * horizontal motion is multiplied by 0.9 every tick (on ice it is 0.98, blue ice 0.989); vertical motion only gets gravity (-0.04
 * per tick, 0 with NoGravity) and no drag. A 1-block drop takes about 7 ticks, so even a vanilla boat keeps only 0.9^7 = 48% of
 * its speed. Race boats are client-driven (the server never simulates a ridden boat: {@code isControlledByLocalInstance} is false
 * on the server and {@code Boat#tick} zeroes its motion), so the only lever is a motion packet: {@code setVelocity} from a
 * scheduler task is sent by the entity tracker in the same tick (before the boat's own tick clears it) and the client sets the
 * boat's motion to it ({@code lerpMotion}), the same path the boost pads use.
 *
 * <p>While the server sees the boat in the air, it is given back its last grounded horizontal speed (never more), along the way
 * it is going, with a downward speed at least what the client's own fall has reached by now (falling a little faster is
 * harmless: the floor stops it). The client then still applies one 0.9 step per tick, so a boat moves about 92% of its grounded
 * speed while airborne instead of decaying geometrically, and lands no faster than it left.
 */
final class BoatGlide {

    /** Floor scan result for a column that hits water / lava first. */
    static final double LIQUID = Double.NEGATIVE_INFINITY;
    /** Vanilla blue-ice terminal speed is about 3.64 blocks/tick; nothing a boat had on the ground is restored above this. */
    static final double MAX_SPEED = 4.0;
    /** Gap above the floor at which the boat counts as grounded / airborne. */
    static final double GROUND_GAP = 0.03, AIR_GAP = 0.05;

    private static final class St {
        final double[] sx = new double[3], sz = new double[3];
        int n, idx;
        int airN;
    }

    private final Map<UUID, St> st = new HashMap<>();

    void reset(UUID id) { st.remove(id); }

    void clear() { st.clear(); }

    /**
     * Top of the first solid block at or below {@code y + 0.5} in the column of (x, z), scanning 12 blocks down. NaN when there is
     * none (void / a deep drop), {@link #LIQUID} when water or lava comes first.
     */
    static double floorTop(World w, double x, double y, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        for (int by = (int) Math.floor(y + 0.5); by >= (int) Math.floor(y) - 12; by--) {
            Block b = w.getBlockAt(bx, by, bz);
            if (b.isLiquid()) return LIQUID;
            if (b.isPassable()) continue;
            double top = b.getBoundingBox().getMaxY();
            if (top <= 0) continue;
            return top;
        }
        return Double.NaN;
    }

    /**
     * True when the floor somewhere on the boat's path over the next {@code lookTicks} ticks (current horizontal velocity, sampled
     * every 0.75 blocks, at most 12 blocks out) is clearly lower than the boat (a step, a ledge, a gap), so gravity can be switched
     * on before the client's boat leaves the edge.
     */
    static boolean dropAhead(World w, double x, double y, double z, double vx, double vz, int lookTicks) {
        double h = Math.sqrt(vx * vx + vz * vz);
        if (h < 0.05) return false;
        double dist = Math.min(12.0, h * lookTicks + 0.75);
        double ux = vx / h, uz = vz / h;
        int lastBx = Integer.MIN_VALUE, lastBz = Integer.MIN_VALUE;
        for (double d = 0.75; d <= dist; d += 0.75) {
            double px = x + ux * d, pz = z + uz * d;
            int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
            if (bx == lastBx && bz == lastBz) continue;
            lastBx = bx; lastBz = bz;
            double top = floorTop(w, px, y, pz);
            if (top == LIQUID) return false;
            if (Double.isNaN(top) || y - top > 0.12) return true;
        }
        return false;
    }

    /**
     * One tick for a racer in a race boat. {@code vel} is the measured displacement of the rider this tick, {@code gap} the boat's
     * height above the floor under its centre, {@code rttTicks} the rider's ping in ticks. Records the grounded speed, and while the
     * boat is airborne gives it back (only when it has dropped below that, and only if {@code mayPush}). Returns true when a
     * velocity was set.
     */
    boolean step(Boat boat, UUID id, Vector vel, double gap, int rttTicks, boolean mayPush) {
        St s = st.computeIfAbsent(id, k -> new St());
        double vx = vel.getX(), vz = vel.getZ();
        double hs = Math.sqrt(vx * vx + vz * vz);
        if (gap <= GROUND_GAP) {
            s.airN = 0;
            if (hs <= MAX_SPEED * 1.5) {                       // a teleport / respawn jump is not a speed
                s.sx[s.idx] = vx; s.sz[s.idx] = vz;
                s.idx = (s.idx + 1) % 3;
                if (s.n < 3) s.n++;
            }
            return false;
        }
        if (gap <= AIR_GAP) return false;
        s.airN++;
        if (!mayPush || s.n == 0) return false;
        // grounded speed: the mean displacement of the last (up to) 3 grounded ticks (two move packets in one tick and none in the
        // next cancel out), capped by the larger of the last two samples (a wall hit just before the edge is not undone)
        double ax = 0, az = 0;
        for (int i = 0; i < s.n; i++) { ax += s.sx[i]; az += s.sz[i]; }
        ax /= s.n; az /= s.n;
        double am = Math.sqrt(ax * ax + az * az);
        double gs = am;
        int i1 = (s.idx + 2) % 3, i2 = (s.idx + 1) % 3;
        double l1 = Math.hypot(s.sx[i1], s.sz[i1]), l2 = s.n >= 2 ? Math.hypot(s.sx[i2], s.sz[i2]) : 0;
        gs = Math.min(Math.min(gs, Math.max(l1, l2)), MAX_SPEED);
        if (gs < 0.3) return false;                            // slow boats do not need it
        if (hs >= gs * 0.97) return false;                     // still as fast as on the ground (box still on the ledge)
        if (vel.getY() > 0.02) return false;                   // going up: leave a launch alone
        double dx, dz;
        if (hs > 0.1) { dx = vx / hs; dz = vz / hs; }
        else { dx = ax / am; dz = az / am; }                   // am >= gs >= 0.3 here
        // the client has been falling for about airN + rtt ticks by the time this arrives; never slow its fall down
        double vy = Math.min(-0.04 * (s.airN + rttTicks), vel.getY() - 0.04 * rttTicks);
        vy = Math.max(-3.0, Math.min(0.0, vy));
        boat.setVelocity(new Vector(dx * gs, vy, dz * gs));
        return true;
    }
}
