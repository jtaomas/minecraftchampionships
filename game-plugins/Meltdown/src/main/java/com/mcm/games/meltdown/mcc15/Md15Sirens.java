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
        /** owner 2026-12-18: a lit copy with a red glow outline, shown only to players inside this siren's room (outlines render through walls). */
        ItemDisplay glow;
        int spin;
        boolean lit;
        final List<Siren> partners = new ArrayList<>();   // the sirens on the other side of the same doorway
        Siren(String zone, Location at, float yaw) { this.zone = zone; this.at = at; this.yaw = yaw; }
    }

    private final Md15Game g;
    private final List<Siren> sirens = new ArrayList<>();
    private final Set<String> active = new HashSet<>(), clanked = new HashSet<>();
    private final Map<String, Location> roomCentre = new HashMap<>();
    /** Players who currently see a siren's glowing copy (instead of its plain lens). */
    private final Map<java.util.UUID, Set<Siren>> glowSeen = new HashMap<>();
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
                // owner 2026-12-15: the siren goes on the door frame's top corner, facing into the room (MCC:
                // meltdown_refs/minimap_melting_door_siren), not on the lamp above it. The room face is the one whose
                // opposite side is the wall; the frame block is 2 under the lamp (the lintel band, DOOR_TOP + 1).
                Block frame = lamp.getRelative(BlockFace.DOWN, 2);
                // owner 2026-12-18: only real door lamps (DOOR_TOP + 3 over the orange lintel); decor lamps in room
                // templates and the central core's tiers put sirens floating in rooms and sunk into floors
                if (lamp.getY() != Md15LabGen.DOOR_TOP + 3 || frame.getType() != Material.ORANGE_CONCRETE) continue;
                BlockFace face = null;
                for (BlockFace f : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
                    Block n = frame.getRelative(f);
                    if (n.getType().isAir() && !frame.getRelative(f.getOppositeFace()).getType().isAir()) { face = f; break; }
                }
                if (face == null) continue;
                // model lens points along +Z after the item display's own half turn; turn it to the free face
                float yaw = (float) Math.atan2(face.getModX(), face.getModZ());
                Location at = frame.getLocation().add(0.5 + face.getModX() * 0.5, 0.5, 0.5 + face.getModZ() * 0.5);
                Siren s = new Siren(z.id, at, yaw);
                Display.Brightness dim = new Display.Brightness(7, 0);
                s.bracket = Md15Displays.spawn(g.world, at, Md15Displays.item(Material.RED_STAINED_GLASS, Md15Displays.SIREN_BRACKET),
                        Md15Displays.tf(0, 0, 0, new Quaternionf().rotationY(yaw), 1f, 1f, 1f), dim);
                s.lens = Md15Displays.spawn(g.world, at, Md15Displays.item(Material.RED_STAINED_GLASS, Md15Displays.SIREN_OFF),
                        lensTf(yaw, 0), dim);
                s.glow = Md15Displays.spawn(g.world, at, Md15Displays.item(Material.RED_STAINED_GLASS, Md15Displays.SIREN_ON),
                        lensTf(yaw, 0), new Display.Brightness(15, 15));
                s.glow.setVisibleByDefault(false);   // shown per player by updateGlow (new joins and spectators never see it)
                s.glow.setGlowing(true);
                s.glow.setGlowColorOverride(org.bukkit.Color.RED);
                sirens.add(s);
            }
        }
        pairAcrossDoors();
        hidePackless();
    }

    /** Sirens facing each other through one doorway (opposite faces, same column, at most 10 blocks apart) are partners. */
    private void pairAcrossDoors() {
        for (Siren a : sirens)
            for (Siren b : sirens) {
                if (a == b || a.zone.equals(b.zone) || Math.abs(Math.abs(a.yaw - b.yaw) - Math.PI) > 0.01) continue;
                double dx = Math.abs(a.at.getX() - b.at.getX()), dz = Math.abs(a.at.getZ() - b.at.getZ());
                boolean alongX = Math.abs(Math.sin(a.yaw)) > 0.5;   // facing east/west: the doorway runs along x
                double lateral = alongX ? dz : dx, normal = alongX ? dx : dz;
                if (lateral < 0.1 && normal <= 10 && Math.abs(a.at.getY() - b.at.getY()) < 0.1) a.partners.add(b);
            }
    }

    private void setLit(Siren s, boolean on) {
        if (s.lit == on || s.lens == null) return;
        s.lit = on;
        s.lens.setItemStack(Md15Displays.item(Material.RED_STAINED_GLASS, on ? Md15Displays.SIREN_ON : Md15Displays.SIREN_OFF));
        s.lens.setBrightness(on ? new Display.Brightness(15, 15) : new Display.Brightness(7, 0));
        // owner 2026-12-18: no glow outline (it rendered through walls as red dots across the map); full brightness only
        s.lens.setGlowing(false);
        updateGlow();
    }

    /**
     * owner 2026-12-18 ("just make it glow if ur in the specific room"): a player standing in a siren's room (alive, with the
     * pack) sees its glowing copy while it is lit and not the plain lens; everyone else sees the plain lens only, so no
     * outline shows through walls from other rooms.
     */
    private void updateGlow() {
        if (g.world == null) return;
        Set<java.util.UUID> here = new HashSet<>();
        for (org.bukkit.entity.Player p : g.world.getPlayers()) {
            here.add(p.getUniqueId());
            boolean pack = com.mcm.api.McmFx.hasPack(p);
            Md15Zone z = pack && p.getGameMode() != org.bukkit.GameMode.SPECTATOR && g.meltdown != null ? g.meltdown.zoneOf(p) : null;
            Set<Siren> seen = glowSeen.computeIfAbsent(p.getUniqueId(), k -> new HashSet<>());
            for (Siren s : sirens) {
                if (s.glow == null || s.lens == null) continue;
                boolean want = s.lit && z != null && z.id.equals(s.zone);
                if (want == seen.contains(s)) continue;
                if (want) {
                    p.showEntity(g.plugin(), s.glow);
                    p.hideEntity(g.plugin(), s.lens);
                    seen.add(s);
                } else {
                    p.hideEntity(g.plugin(), s.glow);
                    if (pack) p.showEntity(g.plugin(), s.lens);
                    seen.remove(s);
                }
            }
            seen.retainAll(sirens);
        }
        glowSeen.keySet().retainAll(here);
    }

    /** Players without the pack would see a grey block and a red glass cube stuck to the lamp: the sirens are hidden from them. */
    private void hidePackless() {
        for (org.bukkit.entity.Player p : g.world.getPlayers()) {
            if (com.mcm.api.McmFx.hasPack(p)) continue;
            for (Siren s : sirens) {
                if (s.bracket != null) p.hideEntity(g.plugin(), s.bracket);
                if (s.lens != null) p.hideEntity(g.plugin(), s.lens);
                if (s.glow != null) p.hideEntity(g.plugin(), s.glow);
            }
        }
    }

    private static Transformation lensTf(float yaw, int spin) {
        // spin about the lens axis (the facing direction): local Z after the yaw turn
        Quaternionf q = new Quaternionf().rotationY(yaw).rotateZ((float) (spin * Math.PI / 2));
        return Md15Displays.tf(0, 0, 0, q, 1f, 1f, 1f);
    }

    void resetRound() {
        for (Siren s : sirens) { if (s.bracket != null) s.bracket.remove(); if (s.lens != null) s.lens.remove(); if (s.glow != null) s.glow.remove(); }
        sirens.clear();
        glowSeen.clear();
        active.clear();
        clanked.clear();
        roomCentre.clear();
        ticks = 0;
    }

    /** The room starts to melt down: its sirens light up and spin. */
    void activate(Md15Zone z) {
        if (!active.add(z.id)) return;
        // its own sirens and, owner 2026-12-15, the ones on the far side of its doors (seen from the rooms next door)
        for (Siren s : sirens) {
            if (!s.zone.equals(z.id)) continue;
            setLit(s, true);
            for (Siren p : s.partners) setLit(p, true);
        }
        alarm(z.id);
    }

    /** The room is gone: its sirens go with it. */
    void remove(Md15Zone z) {
        active.remove(z.id);
        for (Siren s : sirens)
            if (s.zone.equals(z.id)) for (Siren p : s.partners) if (!active.contains(p.zone)) setLit(p, false);
        sirens.removeIf(s -> {
            if (!s.zone.equals(z.id)) return false;
            if (s.bracket != null) s.bracket.remove();
            if (s.lens != null) s.lens.remove();
            if (s.glow != null) s.glow.remove();
            return true;
        });
    }

    /** Every 2 ticks: quarter turns every 10 ticks (interpolated), the alarm every 30 ticks. */
    void fastTick() {
        ticks += 2;
        if (ticks % 40 == 0 && !sirens.isEmpty()) hidePackless();
        if (ticks % 6 == 0 && !sirens.isEmpty()) updateGlow();   // players moving between rooms
        if (active.isEmpty()) return;
        if (ticks % 10 == 0) {
            for (Siren s : sirens) {
                if (!s.lit || s.lens == null || !s.lens.isValid()) continue;
                s.spin++;
                s.lens.setInterpolationDelay(0);
                s.lens.setInterpolationDuration(10);
                s.lens.setTransformation(lensTf(s.yaw, s.spin));
                if (s.glow != null && s.glow.isValid()) {
                    s.glow.setInterpolationDelay(0);
                    s.glow.setInterpolationDuration(10);
                    s.glow.setTransformation(lensTf(s.yaw, s.spin));
                }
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
