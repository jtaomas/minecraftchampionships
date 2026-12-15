package com.mcm.games.meltdown.mcc15;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * owner 2026-12-15: door sirens, matched against meltdown_refs/minimap_melting_door_siren.webp: every doorway has two,
 * top-left and top-right (a red light on a grey bracket). They sit on the room-side face of the doorway's alarm lamps
 * (the redstone lamps the generator puts on the orange girder each side of every door, DOOR_TOP + 2). When the room starts
 * to melt down (WARN) they light up, spin and play the pack alarm "mcc.meltdown.alarm" (our own "woo-wee", synthesised by
 * resourcepack/src/meltdown_hud.py); when the room's last door has shut, a heavy clank "mcc.meltdown.room_shut" plays.
 * Without the pack the displays are plain red glass cubes and the vanilla alarm of Md15Game.alarm stays.
 */
final class Md15Sirens {
    private static final class Siren {
        final String zone;
        final Location at;
        final float yaw;          // radians, model -Z (lens) turned to face the room
        ItemDisplay bracket, lens;
        int spin;
        Siren(String zone, Location at, float yaw) { this.zone = zone; this.at = at; this.yaw = yaw; }
    }

    private final Md15Game g;
    private final List<Siren> sirens = new ArrayList<>();
    private final Set<String> active = new HashSet<>(), clanked = new HashSet<>();
    private final Map<String, Location> roomCentre = new HashMap<>();
    private int ticks;

    Md15Sirens(Md15Game g) { this.g = g; }

    /** Each round, after the entity sweep: one siren per alarm lamp of every room. */
    void setupRound() {
        resetRound();
        if (g.world == null || !g.layout.gridMap) return;
        for (Md15Zone z : g.meltdown.zones) {
            Md15Map.Box b = z.box;
            roomCentre.put(z.id, new Location(g.world, (b.x1() + b.x2()) / 2.0 + 0.5, Md15LabGen.WALK + 3, (b.z1() + b.z2()) / 2.0 + 0.5));
            for (Block lamp : z.lamps) {
                BlockFace face = null;
                for (BlockFace f : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
                    Block n = lamp.getRelative(f);
                    if (n.getType().isAir() && n.getRelative(BlockFace.DOWN).getType().isAir()) { face = f; break; }
                }
                if (face == null) continue;
                // model lens points along +Z after the item display's own half turn; turn it to the free face
                float yaw = (float) Math.atan2(face.getModX(), face.getModZ());
                Location at = lamp.getLocation().add(0.5 + face.getModX() * 0.5, 0.5, 0.5 + face.getModZ() * 0.5);
                Siren s = new Siren(z.id, at, yaw);
                Display.Brightness dim = new Display.Brightness(7, 0);
                s.bracket = Md15Displays.spawn(g.world, at, Md15Displays.item(Material.RED_STAINED_GLASS, Md15Displays.SIREN_BRACKET),
                        Md15Displays.tf(0, 0, 0, new Quaternionf().rotationY(yaw), 1f, 1f, 1f), dim);
                s.lens = Md15Displays.spawn(g.world, at, Md15Displays.item(Material.RED_STAINED_GLASS, Md15Displays.SIREN_OFF),
                        lensTf(yaw, 0), dim);
                sirens.add(s);
            }
        }
        hidePackless();
    }

    /** Players without the pack would see a grey block and a red glass cube stuck to the lamp: the sirens are hidden from them. */
    private void hidePackless() {
        for (org.bukkit.entity.Player p : g.world.getPlayers()) {
            if (com.mcm.api.McmFx.hasPack(p)) continue;
            for (Siren s : sirens) {
                if (s.bracket != null) p.hideEntity(g.plugin(), s.bracket);
                if (s.lens != null) p.hideEntity(g.plugin(), s.lens);
            }
        }
    }

    private static Transformation lensTf(float yaw, int spin) {
        // spin about the lens axis (the facing direction): local Z after the yaw turn
        Quaternionf q = new Quaternionf().rotationY(yaw).rotateZ((float) (spin * Math.PI / 2));
        return Md15Displays.tf(0, 0, 0, q, 1f, 1f, 1f);
    }

    void resetRound() {
        for (Siren s : sirens) { if (s.bracket != null) s.bracket.remove(); if (s.lens != null) s.lens.remove(); }
        sirens.clear();
        active.clear();
        clanked.clear();
        roomCentre.clear();
        ticks = 0;
    }

    /** The room starts to melt down: its sirens light up and spin. */
    void activate(Md15Zone z) {
        if (!active.add(z.id)) return;
        for (Siren s : sirens) {
            if (!s.zone.equals(z.id) || s.lens == null) continue;
            s.lens.setItemStack(Md15Displays.item(Material.RED_STAINED_GLASS, Md15Displays.SIREN_ON));
            s.lens.setBrightness(new Display.Brightness(15, 15));
            s.lens.setGlowing(true);
            s.lens.setGlowColorOverride(org.bukkit.Color.RED);
        }
        alarm(z.id);
    }

    /** The room is gone: its sirens go with it. */
    void remove(Md15Zone z) {
        active.remove(z.id);
        sirens.removeIf(s -> {
            if (!s.zone.equals(z.id)) return false;
            if (s.bracket != null) s.bracket.remove();
            if (s.lens != null) s.lens.remove();
            return true;
        });
    }

    /** Every 2 ticks: quarter turns every 10 ticks (interpolated), the alarm every 30 ticks. */
    void fastTick() {
        ticks += 2;
        if (ticks % 40 == 0 && !sirens.isEmpty()) hidePackless();
        if (active.isEmpty()) return;
        if (ticks % 10 == 0) {
            for (Siren s : sirens) {
                if (!active.contains(s.zone) || s.lens == null || !s.lens.isValid()) continue;
                s.spin++;
                s.lens.setInterpolationDelay(0);
                s.lens.setInterpolationDuration(10);
                s.lens.setTransformation(lensTf(s.yaw, s.spin));
            }
        }
        if (ticks % 30 == 0) for (String id : active) alarm(id);
    }

    private void alarm(String zoneId) {
        Location c = roomCentre.get(zoneId);
        if (c != null) g.gameSoundAt(c, "alarm", 1.0f, 40);
    }

    /** A door has shut: once all doors of a melting room are shut, the big clank. */
    void onDoorShut(Md15Meltdown.Door d) {
        for (String id : new String[]{d.def.zoneA(), d.def.zoneB()}) {
            Md15Zone z = g.meltdown.byId.get(id);
            if (z == null || !(z.melting() || z.gone()) || clanked.contains(id)) continue;
            boolean all = true;
            for (Md15Meltdown.Door o : g.meltdown.doors)
                if ((id.equals(o.def.zoneA()) || id.equals(o.def.zoneB())) && o.state != Md15Meltdown.DoorState.SHUT) { all = false; break; }
            if (!all) continue;
            clanked.add(id);
            Location c = roomCentre.get(id);
            if (c == null) continue;
            g.gameSoundAt(c, "room_shut", 1.6f, 96);
            // pack-less players: a deep anvil thud
            for (org.bukkit.entity.Player p : g.world.getPlayers())
                if (!com.mcm.api.McmFx.hasPack(p) && p.getLocation().distanceSquared(c) < 64 * 64)
                    p.playSound(c, Sound.BLOCK_ANVIL_LAND, 0.9f, 0.5f);
        }
    }
}
