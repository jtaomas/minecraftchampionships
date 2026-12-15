package com.mcm.games.meltdown.mcc15;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * owner 2026-12-15: brittle ice patches (MCC "Absolute Zero" update, Nov 2026: "the floors are starting to form patches of
 * brittle ice"; MCC wiki: "brittle ice patches, which could catch players off guard, falling into the lava").
 * <p>The block is vanilla Brittle Ice (Minecraft "Fourth Drop" 2026, minecraft.wiki/w/Brittle_Ice), which 1.21.1 does not
 * have, so it is simulated on plain ice with its wiki rules: an entity standing on it cracks it to the first stage at once,
 * then one stage more every 24 ticks; four stages (0..3) and the next one breaks it (about 3.6 s of standing). Stepping off
 * keeps the stage and stops the cracking; a block already at the last stage breaks as soon as someone steps on it again.
 * A breaking block cracks its brittle-ice neighbours one stage (chains through cracked patches). It drops nothing and
 * leaves no water: the hole goes straight down to the lava sea under the room floor.
 * <p>Laboratory only (its floors are one block over the lava); patches are placed through the journal for each round, so
 * the round restore puts the floor back. Config: mcc15.brittle-ice.{enabled, patches, crack-ticks}.
 */
final class Md15BrittleIce {
    private final Md15Game g;
    /** Block key -> crack stage (-1 = intact). */
    private final Map<Long, Integer> stage = new HashMap<>();
    /** Block key -> game tick of the next crack while occupied. */
    private final Map<Long, Long> nextAt = new HashMap<>();
    /** Blocks that had someone on them last tick (a fresh step on a last-stage block breaks it). */
    private Set<Long> occupied = new HashSet<>();
    private long tick;

    boolean enabled = true;
    int patches = 14;
    int crackTicks = 24;

    Md15BrittleIce(Md15Game g) { this.g = g; }

    void resetRound() {
        for (long k : stage.keySet()) sendDamage(k, 0f);
        stage.clear();
        nextAt.clear();
        occupied = new HashSet<>();
    }

    /** Lays the round's patches (call after the journal restore, before players are placed). */
    void setupRound() {
        resetRound();
        if (!enabled || patches <= 0 || g.world == null || !g.layout.gridMap) return;
        Random r = g.rng();
        List<Md15Map.ZoneDef> rooms = new ArrayList<>();
        for (Md15Map.ZoneDef z : g.layout.zones) {
            String t = g.layout.zoneType.getOrDefault(z.id(), "");
            if (t.equals("OUTER") || t.equals("INNER") || t.equals("ARM")) rooms.add(z);   // not spawns, capture labs or the core
        }
        if (rooms.isEmpty()) return;
        int placed = 0, tries = 0;
        while (placed < patches && tries++ < patches * 40) {
            Md15Map.ZoneDef z = rooms.get(r.nextInt(rooms.size()));
            Md15Map.Box b = z.box();
            int w = 2 + r.nextInt(2), d = 2 + r.nextInt(2);
            int x0 = b.x1() + 3 + r.nextInt(Math.max(1, b.x2() - b.x1() - 6 - w));
            int z0 = b.z1() + 3 + r.nextInt(Math.max(1, b.z2() - b.z1() - 6 - d));
            if (!fits(z.id(), x0, z0, w, d)) continue;
            for (int x = x0; x < x0 + w; x++)
                for (int zz = z0; zz < z0 + d; zz++) {
                    g.journal.set(g.world.getBlockAt(x, Md15LabGen.FLOOR, zz), Material.ICE);
                    stage.put(Md15Journal.key(x, Md15LabGen.FLOOR, zz), -1);
                }
            placed++;
        }
        g.plugin().getLogger().info("Meltdown 15: " + placed + " brittle ice patches");
    }

    /** Plain floor tiles with headroom, clear of door lanes, crate spots, capture stacks and other patches. */
    private boolean fits(String zone, int x0, int z0, int w, int d) {
        for (Md15Map.DoorDef dd : g.layout.doors) {
            Md15Map.Box b = dd.box();
            if (x0 + w - 1 >= b.x1() - 4 && x0 <= b.x2() + 4 && z0 + d - 1 >= b.z1() - 4 && z0 <= b.z2() + 4) return false;
        }
        for (int[] c : g.layout.crateSpots.getOrDefault(zone, List.of()))
            if (c.length >= 3 && c[0] >= x0 - 2 && c[0] <= x0 + w + 1 && c[2] >= z0 - 2 && c[2] <= z0 + d + 1) return false;
        for (Md15Map.CapturePoint cp : g.layout.capturePoints)
            if (Math.abs(cp.x() - x0) < 6 && Math.abs(cp.z() - z0) < 6) return false;
        for (int x = x0 - 1; x <= x0 + w; x++)
            for (int z = z0 - 1; z <= z0 + d; z++) {
                if (stage.containsKey(Md15Journal.key(x, Md15LabGen.FLOOR, z))) return false;
                Material f = g.world.getBlockAt(x, Md15LabGen.FLOOR, z).getType();
                if (f != Material.SMOOTH_STONE && f != Material.LIGHT_GRAY_CONCRETE) return false;
                for (int y = Md15LabGen.WALK; y <= Md15LabGen.WALK + 2; y++)
                    if (!g.world.getBlockAt(x, y, z).getType().isAir()) return false;
                if (g.journal.changed(x, Md15LabGen.FLOOR, z)) return false;
            }
        return true;
    }

    /** Every 2 ticks while the round runs. */
    void fastTick() {
        tick += 2;
        if (stage.isEmpty()) return;
        Set<Long> now = new HashSet<>();
        for (UUID id : g.teams.alive) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || p.getWorld() != g.world || p.getGameMode() == GameMode.SPECTATOR) continue;
            Location l = p.getLocation();
            if (l.getY() < Md15LabGen.WALK - 0.01 || l.getY() > Md15LabGen.WALK + 0.2) continue;   // only standing on the floor
            for (double dx : new double[]{-0.3, 0.3})
                for (double dz : new double[]{-0.3, 0.3}) {
                    long k = Md15Journal.key((int) Math.floor(l.getX() + dx), Md15LabGen.FLOOR, (int) Math.floor(l.getZ() + dz));
                    if (stage.containsKey(k)) now.add(k);
                }
        }
        List<Long> breaks = new ArrayList<>();
        for (long k : now) {
            int s = stage.get(k);
            if (s < 0) { crack(k, 0); nextAt.put(k, tick + crackTicks); continue; }
            if (s >= 3 && !occupied.contains(k)) { breaks.add(k); continue; }       // stepped onto a last-stage block
            if (tick >= nextAt.getOrDefault(k, tick)) {
                if (s >= 3) breaks.add(k);
                else { crack(k, s + 1); nextAt.put(k, tick + crackTicks); }
            }
        }
        occupied = now;
        if (!breaks.isEmpty()) shatter(breaks);
        if (tick % 100 == 0) for (Map.Entry<Long, Integer> e : stage.entrySet()) if (e.getValue() >= 0) sendDamage(e.getKey(), progress(e.getValue()));
    }

    private void crack(long k, int s) {
        stage.put(k, s);
        sendDamage(k, progress(s));
        Location at = loc(k);
        g.world.playSound(at, Sound.BLOCK_GLASS_HIT, 0.9f, 1.4f + 0.15f * s);
    }

    private void shatter(List<Long> start) {
        ArrayDeque<Long> q = new ArrayDeque<>(start);
        while (!q.isEmpty()) {
            long k = q.poll();
            if (!stage.containsKey(k)) continue;
            stage.remove(k);
            nextAt.remove(k);
            sendDamage(k, 0f);
            Location at = loc(k);
            Block b = at.getBlock();
            if (b.getType() == Material.ICE) {
                g.journal.set(b, Material.AIR);
                g.world.spawnParticle(Particle.BLOCK, at.clone().add(0.5, 0.6, 0.5), 25, 0.3, 0.2, 0.3, Material.ICE.createBlockData());
                g.world.playSound(at, Sound.BLOCK_GLASS_BREAK, 1f, 0.8f);
            }
            int x = (int) (k >> 38), z = (int) ((k >> 12) & 0x3FFFFFF);
            x = x << 6 >> 6; z = z << 6 >> 6;                                       // sign-extend the 26-bit fields
            for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                long nk = Md15Journal.key(x + n[0], Md15LabGen.FLOOR, z + n[1]);
                Integer ns = stage.get(nk);
                if (ns == null) continue;
                if (ns >= 3) q.add(nk);
                else crack(nk, ns + 1);
            }
        }
    }

    private static float progress(int s) { return s < 0 ? 0f : Math.min(0.95f, (s + 1) * 0.24f); }

    private Location loc(long k) {
        int x = (int) (k >> 38), z = (int) ((k >> 12) & 0x3FFFFFF), y = (int) (k & 0xFFF);
        return new Location(g.world, x << 6 >> 6, y, z << 6 >> 6);
    }

    private void sendDamage(long k, float progress) {
        if (g.world == null) return;
        Location at = loc(k);
        int src = (int) (k ^ (k >>> 32)) | 0x40000000;                              // one fake breaker id per block
        for (Player p : g.world.getPlayers()) p.sendBlockDamage(at, progress, src);
    }
}
