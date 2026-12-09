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
        double groundY = Double.NaN;
        // airborne displacement samples (including ticks with no move packet, so a 0 tick and a 2-packet tick average out)
        final double[] axs = new double[3], ays = new double[3], azs = new double[3];
        int an, aidx;
        int sincePush = Integer.MAX_VALUE / 2;
    }

    /**
     * owner 2026-12-07 (/pfb #94 on Hylur Descent): "you still don't gain momentum as you go down blocks". Going down now adds
     * speed: every block fallen since the boat left the ice adds this much horizontal speed (blocks/tick) on top of its grounded
     * speed, capped at {@link #MAX_SPEED}. On landing the ice friction bleeds the extra off again over a second or two.
     */
    static volatile double GAIN_PER_BLOCK = 0.10;
    /**
     * owner 2026-12-07 ("you accelerate really weirdly ... you kind of teleport downwards"): tunables, set from config
     * boat-glide.* at every game start. maxStep = most horizontal speed added per tick (0 = jump straight to the target, the old
     * behaviour); smoothFall = send the boat's own measured fall plus one tick of gravity instead of the ping-compensated guess,
     * which overshot downwards by several ticks of gravity on higher ping.
     */
    static volatile double MAX_STEP = 0.06;
    static volatile boolean SMOOTH_FALL = true;
    /**
     * owner 2026-12-09 (rubber banding on drops): every push replaces the client's whole boat motion with server-side (stale) state,
     * so push at most every this many ticks while airborne (1 = every tick, the old behaviour).
     */
    static volatile int PUSH_EVERY = 2;
    /**
     * owner 2026-12-09: the measured fall speed is about half a round trip old when the server sees it and another half when the push
     * arrives, while the client keeps adding 0.04/tick. The pushed fall speed leads the measured one by (1 + rtt * this) ticks of
     * gravity (0 = only one tick: the boat hangs; 1 = full round trip: the old "teleports downwards").
     */
    static volatile double FALL_LEAD = 0.5;

    static void configure(org.bukkit.configuration.ConfigurationSection c) {
        if (c == null) return;
        GAIN_PER_BLOCK = Math.max(0, Math.min(0.5, c.getDouble("boat-glide.gain-per-block", 0.06)));
        MAX_STEP = Math.max(0, Math.min(2.0, c.getDouble("boat-glide.max-step-per-tick", 0.06)));
        SMOOTH_FALL = c.getBoolean("boat-glide.smooth-fall", true);
        PUSH_EVERY = Math.max(1, Math.min(5, c.getInt("boat-glide.push-every-ticks", 2)));
        FALL_LEAD = Math.max(0, Math.min(1.5, c.getDouble("boat-glide.fall-lead", 0.5)));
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
            s.an = 0; s.aidx = 0;
            s.sincePush = Integer.MAX_VALUE / 2;
            s.groundY = boat.getLocation().getY();
            if (hs <= MAX_SPEED * 1.5) {                       // a teleport / respawn jump is not a speed
                s.sx[s.idx] = vx; s.sz[s.idx] = vz;
                s.idx = (s.idx + 1) % 3;
                if (s.n < 3) s.n++;
            }
            return false;
        }
        if (gap <= AIR_GAP) return false;
        s.airN++;
        s.sincePush++;
        // owner 2026-12-09 (rubber banding): one tick of server-side displacement is not the client's speed. Move packets arrive
        // 0 or 2 per tick with jitter; a 0 tick used to read as "stopped" and the push below then set the boat to 0.06 b/tick in
        // mid-air. Average the airborne samples (zeros included, so 0 + 2 packets evens out) and never push on a tick with no packet.
        s.axs[s.aidx] = vx; s.ays[s.aidx] = vel.getY(); s.azs[s.aidx] = vz;
        s.aidx = (s.aidx + 1) % 3;
        if (s.an < 3) s.an++;
        boolean fresh = vel.lengthSquared() > 1e-8;
        if (!mayPush || s.n == 0 || !fresh) return false;
        double mx = 0, my = 0, mz = 0;
        for (int i = 0; i < s.an; i++) { mx += s.axs[i]; my += s.ays[i]; mz += s.azs[i]; }
        mx /= s.an; my /= s.an; mz /= s.an;
        double ms = Math.sqrt(mx * mx + mz * mz);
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
        double fallen = Double.isNaN(s.groundY) ? 0 : Math.max(0, s.groundY - boat.getLocation().getY());
        double target = Math.min(MAX_SPEED, gs + GAIN_PER_BLOCK * Math.min(fallen, 20));
        if (ms >= target * 0.97) return false;                 // already at (or above) the speed it should have
        if (my > 0.02) return false;                           // going up: leave a launch alone
        if (s.sincePush < PUSH_EVERY) return false;            // fewer overrides of the client's own motion
        double dx, dz;
        if (ms > 0.1) { dx = mx / ms; dz = mz / ms; }
        else { dx = ax / am; dz = az / am; }                   // am >= gs >= 0.3 here
        // the client is about (1 + rtt * FALL_LEAD) ticks of gravity further into its fall than the averaged measurement
        double vy = SMOOTH_FALL ? my - 0.04 * (1 + rttTicks * FALL_LEAD)
                : Math.min(-0.04 * (s.airN + rttTicks), my - 0.04 * rttTicks);
        vy = Math.max(-3.0, Math.min(0.0, vy));
        // ease up to the target from what the boat really has: never below ~one tick of in-air drag off its grounded speed, so a
        // push can only add speed, never brake
        double base = Math.max(ms, gs * 0.9);
        double sp = MAX_STEP > 0 ? Math.min(target, base + MAX_STEP) : target;
        if (sp <= ms) return false;
        Vector out = new Vector(dx * sp, vy, dz * sp);
        if (!sendToRider(boat, out)) boat.setVelocity(out);
        s.sincePush = 0;
        return true;
    }

    // ---- owner 2026-12-07 (/pfb #95/#96 "my boat randomly stops"): never touch the server-side motion of a ridden boat.
    // Boat#tick zeroes a ridden boat's server motion every tick; after a setVelocity the entity tracker's last-sent motion is
    // our push, so on its next motion update (boats: every 10 ticks) it sends ZERO to the client and the boat stops dead.
    // The push is sent straight to the rider as a ClientboundSetEntityMotionPacket instead; the tracker never sees it.
    private static boolean motionReady, motionTried;
    private static java.lang.reflect.Constructor<?> motionCtor;
    private static java.lang.reflect.Constructor<?> vec3Ctor;
    private static java.lang.reflect.Method getHandle, sendMethod;
    private static java.lang.reflect.Field connectionField;

    private static void initMotion() {
        motionTried = true;
        try {
            Class<?> vec3 = Class.forName("net.minecraft.world.phys.Vec3");
            vec3Ctor = vec3.getConstructor(double.class, double.class, double.class);
            Class<?> pkt = Class.forName("net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket");
            motionCtor = pkt.getConstructor(int.class, vec3);
            Class<?> craftPlayer = Class.forName("org.bukkit.craftbukkit.entity.CraftPlayer");
            getHandle = craftPlayer.getMethod("getHandle");
            Class<?> serverPlayer = Class.forName("net.minecraft.server.level.ServerPlayer");
            connectionField = serverPlayer.getField("connection");
            sendMethod = connectionField.getType().getMethod("send", Class.forName("net.minecraft.network.protocol.Packet"));
            motionReady = true;
        } catch (Throwable t) {
            motionReady = false;
        }
    }

    /** Sends {@code v} as the boat's motion to its riders only. False if that is not possible (caller falls back). */
    static boolean sendToRider(Boat boat, Vector v) {
        if (!motionTried) initMotion();
        if (!motionReady) return false;
        try {
            Object vec = vec3Ctor.newInstance(v.getX(), v.getY(), v.getZ());
            Object packet = motionCtor.newInstance(boat.getEntityId(), vec);
            boolean any = false;
            for (org.bukkit.entity.Entity e : boat.getPassengers()) {
                if (!(e instanceof org.bukkit.entity.Player pl) || !pl.isOnline()) continue;
                sendMethod.invoke(connectionField.get(getHandle.invoke(pl)), packet);
                any = true;
            }
            return any;
        } catch (Throwable t) {
            motionReady = false;
            return false;
        }
    }
}
