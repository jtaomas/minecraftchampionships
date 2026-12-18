package com.mcm.games.decisiondome;

import io.papermc.paper.entity.TeleportFlag;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * owner 2026-12-18 ("have a look at how MCC does it, where you levitate upwards into the top of the dome when a game is
 * selected"): during TELEPORT every voter floats out of their pod over the dial and up into the top of the dome, then
 * the core takes them to the game as before.
 *
 * <p>Each player rides an invisible, non-persistent item display that is moved every two ticks with teleport
 * interpolation, so the flight is smooth on every client and goes through the pod glass and the cross without
 * collision: nobody can get stuck in a block. Leaving the seat (sneak) is cancelled while the lift runs; damage in the
 * dome is already cancelled, and on release the riders get a fall distance of 0 and a few seconds of slow falling in
 * case the game's teleport comes a moment later. If a seat cannot be mounted, that player gets Levitation instead.</p>
 *
 * <p>The path ({@link LiftPath}) is pure maths in dial-local coordinates (x, height above the dial floor, z), tested in
 * DomeVisualsTest: first in over the dial just above pod height (well under the cube ring), then straight up.</p>
 */
final class DomeLift {
    private static final int STEP = 2;

    private record Rider(UUID id, ItemDisplay seat, double[] from, double[] to) { }

    private final String tag;
    private final World world;
    private final double cx, cz, floorY;
    private final Map<UUID, Rider> riders = new LinkedHashMap<>();
    private final List<UUID> levitated = new ArrayList<>();
    private int tick;
    private int duration = 1;
    private boolean releasing;

    DomeLift(String tag, World world, double cx, double cz, double floorY) {
        this.tag = tag;
        this.world = world;
        this.cx = cx;
        this.cz = cz;
        this.floorY = floorY;
    }

    /** Lift these players over {@code durationTicks}; they then hover until {@link #stop}. */
    void start(List<Player> players, int durationTicks) {
        duration = Math.max(STEP * 2, durationTicks);
        tick = 0;
        int k = 0;
        for (Player p : players) {
            if (p == null || !p.isOnline() || !world.equals(p.getWorld()) || riders.containsKey(p.getUniqueId())) continue;
            if (p.isInsideVehicle()) p.leaveVehicle();
            Location at = p.getLocation();
            double[] from = {at.getX() - cx, at.getY() - floorY, at.getZ() - cz};
            double[] to = LiftPath.target(k++, from[0], from[2]);
            ItemDisplay seat = world.spawn(at, ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.addScoreboardTag(DomeArena.TAG);
                d.addScoreboardTag(tag);
                d.setTeleportDuration(STEP);
                d.setBillboard(Display.Billboard.FIXED);
            });
            if (seat.addPassenger(p)) {
                riders.put(p.getUniqueId(), new Rider(p.getUniqueId(), seat, from, to));
            } else {
                seat.remove();
                p.setFallDistance(0f);
                p.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, duration + 40, 1, false, false, false));
                levitated.add(p.getUniqueId());
            }
        }
    }

    void tick() {
        if (releasing || riders.isEmpty()) return;
        tick++;
        if (tick % STEP != 0 || tick > duration + STEP) return;
        double t = Math.min(1.0, tick / (double) duration);
        for (Rider r : riders.values()) {
            if (r.seat() == null || !r.seat().isValid()) continue;
            double[] p = LiftPath.path(r.from(), r.to(), t);
            Location l = r.seat().getLocation();
            l.set(cx + p[0], floorY + p[1], cz + p[2]);
            r.seat().teleport(l, TeleportFlag.EntityState.RETAIN_PASSENGERS);
        }
    }

    /** Is this entity a rider whose seat must not be left yet? */
    boolean holds(Entity passenger) {
        return !releasing && passenger != null && riders.containsKey(passenger.getUniqueId());
    }

    boolean active() { return !riders.isEmpty() || !levitated.isEmpty(); }

    /** Everyone off; seats removed. Call before the players' state is restored. */
    void stop() {
        releasing = true;
        for (Rider r : riders.values()) {
            Player p = org.bukkit.Bukkit.getPlayer(r.id());
            if (p != null && p.isOnline()) {
                if (p.getVehicle() != null) p.leaveVehicle();
                p.setFallDistance(0f);
            }
            if (r.seat() != null && r.seat().isValid()) r.seat().remove();
        }
        for (UUID id : levitated) {
            Player p = org.bukkit.Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                p.removePotionEffect(PotionEffectType.LEVITATION);
                p.setFallDistance(0f);
            }
        }
    }

    /** Ids of everyone who was lifted (for the slow falling after the state restore). */
    List<UUID> lifted() {
        List<UUID> out = new ArrayList<>(riders.keySet());
        out.addAll(levitated);
        return out;
    }

    /** After {@link PlayerStateService#restoreAll}: no fall from the hover if the game's teleport is a moment late. */
    static void cushion(Player p) {
        if (p == null || !p.isOnline()) return;
        p.setFallDistance(0f);
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 100, 0, false, false, false));
    }
}
