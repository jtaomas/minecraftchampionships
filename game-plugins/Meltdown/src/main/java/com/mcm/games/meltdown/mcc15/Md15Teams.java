package com.mcm.games.meltdown.mcc15;

import com.mcm.api.McmFx;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.logging.Logger;

/** Sides (teams or solo players), their entrances, entrance cages, telepickaxe state and the team dots (PLAN 3.3, 6.12). */
final class Md15Teams {
    static final class Side {
        final String key;
        final ChatColor chat;
        final Color color;
        final List<UUID> members = new ArrayList<>();
        /** Block position of this round's entrance and the direction the team faces. */
        int sx, sy, sz;
        float yaw;
        String spawnId;
        String spawnZone;
        UUID pickHolder;
        long pickCooldownUntil;
        boolean eliminated;
        /** Played this round (had at least one player at release). */
        boolean playing;
        int place;
        final List<Block> cage = new ArrayList<>();

        Side(String key, ChatColor chat) {
            this.key = key;
            this.chat = chat;
            this.color = McmFx.colorOf(chat);
        }

        boolean solo() { return !key.startsWith("TEAM:"); }
    }

    final LinkedHashMap<String, Side> sides = new LinkedHashMap<>();
    final Map<UUID, String> sideOf = new HashMap<>();
    final Map<UUID, String> names = new HashMap<>();
    /** Alive this round (not eliminated; may be frozen). */
    final Set<UUID> alive = new LinkedHashSet<>();
    /** Side order for spawn rotation, shuffled once per game. */
    final List<String> order = new ArrayList<>();

    void clear() {
        sides.clear(); sideOf.clear(); names.clear(); alive.clear(); order.clear();
    }

    Side side(UUID id) {
        String k = sideOf.get(id);
        return k == null ? null : sides.get(k);
    }

    boolean sameSide(UUID a, UUID b) {
        String sa = sideOf.get(a);
        return sa != null && sa.equals(sideOf.get(b));
    }

    void shuffle(Random rng) {
        order.clear();
        order.addAll(sides.keySet());
        Collections.shuffle(order, rng);
    }

    /**
     * Round r (1-based): side i (in the shuffled order, only sides playing this round) uses spawn
     * {@code used[(i + r - 1) % used.size()]}. More than 10 sides (solo testers): the 11th+ reuse spawns with a
     * (+3, 0, +3) offset per lap.
     */
    void assignSpawns(int round, List<Side> playing, Logger log) {
        int n = playing.size();
        if (n == 0) return;
        if (n > Md15Map.SPAWN_ORDER.size()) log.warning("Meltdown 15: " + n + " sides but only 10 entrances; doubling up");
        for (int i = 0; i < n; i++) {
            int k = (i + round - 1) % n;
            int lap = k / Md15Map.SPAWN_ORDER.size();
            Md15Map.Spawn s = Md15Map.spawn(Md15Map.SPAWN_ORDER.get(k % Md15Map.SPAWN_ORDER.size()));
            Side side = playing.get(i);
            side.spawnId = s.id();
            side.spawnZone = s.zone();
            side.sx = s.x() + 3 * lap;
            side.sy = s.y();
            side.sz = s.z() + 3 * lap;
            Md15Map.Box zb = Md15Map.zoneDef(s.zone()).box();
            double x = side.sx + 0.5, z = side.sz + 0.5;
            side.yaw = (float) Math.toDegrees(Math.atan2(-(zb.cx() - x), zb.cz() - z));
        }
    }

    /** Feet location of the cage slot {@code slot} (0..8 = the 3x3 inside the cage, then the centre again). */
    Location cageSpot(World w, Side s, int slot) {
        int dx = slot < 9 ? (slot % 3) - 1 : 0, dz = slot < 9 ? (slot / 3) - 1 : 0;
        return new Location(w, s.sx + dx + 0.5, s.sy, s.sz + dz + 0.5, s.yaw, 0f);
    }

    /** Team-coloured stained-glass cage on the 5x5 around the entrance: walls y..y+2, roof at y+3 (air/light only). */
    void buildCage(World w, Md15Journal journal, Side s) {
        s.cage.clear();
        Material glass = s.solo() ? Material.WHITE_STAINED_GLASS : McmFx.glassOf(s.chat);
        if (glass == null) glass = Material.WHITE_STAINED_GLASS;
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) {
                boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                for (int dy = 0; dy <= 3; dy++) {
                    if (dy < 3 && !edge) continue;
                    Block b = w.getBlockAt(s.sx + dx, s.sy + dy, s.sz + dz);
                    Material m = b.getType();
                    if (!m.isAir() && m != Material.LIGHT) continue;
                    journal.set(b, glass);
                    s.cage.add(b);
                }
            }
    }

    void removeCage(World w, Md15Journal journal, Side s) {
        for (Block b : s.cage) journal.restore(w, b.getX(), b.getY(), b.getZ());
        s.cage.clear();
    }

    boolean inCage(int x, int y, int z) {
        for (Side s : sides.values()) {
            if (s.cage.isEmpty()) continue;
            if (Math.abs(x - s.sx) <= 2 && Math.abs(z - s.sz) <= 2 && y >= s.sy && y <= s.sy + 3) return true;
        }
        return false;
    }

    List<Side> aliveSides() {
        List<Side> out = new ArrayList<>();
        for (Side s : sides.values()) if (s.playing && !s.eliminated && hasAlive(s)) out.add(s);
        return out;
    }

    boolean hasAlive(Side s) {
        for (UUID m : s.members) if (alive.contains(m)) return true;
        return false;
    }

    /** MCC footer {@code Team: ●●●●}: alive unfrozen white, frozen aqua, out hollow grey. */
    String dots(UUID viewer, Predicate<UUID> frozen) {
        Side s = side(viewer);
        if (s == null) return "";
        StringBuilder sb = new StringBuilder("§aTeam: ");
        for (UUID m : s.members) {
            if (!alive.contains(m)) sb.append("§7○");
            else if (frozen.test(m)) sb.append("§b●");
            else sb.append("§f●");
        }
        return sb.toString();
    }

    String coloredName(UUID id) {
        Side s = side(id);
        String name = names.getOrDefault(id, "?");
        return (s == null || s.solo() ? "§f" : s.chat.toString()) + name;
    }
}
