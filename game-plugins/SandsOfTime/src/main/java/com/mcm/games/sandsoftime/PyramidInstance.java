package com.mcm.games.sandsoftime;

import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** One run copy of the pyramid (normally one team) and everything spawned into it. */
final class PyramidInstance {
    final int index;
    final World world;
    /** Normally exactly one; more only in the testing fallback (more sides than pyramid.instances.max). */
    final List<PyramidTeam> teams = new ArrayList<>();
    final List<PyramidGame.Pickup> pickups = new ArrayList<>();
    /** Mob -> playSec it was spawned. */
    final Map<UUID, Integer> mobs = new LinkedHashMap<>();
    /** Gauge, Sphinx, tomb, altars, labels: removed with the world. */
    final List<Entity> decor = new ArrayList<>();
    HourglassGauge gauge;
    /** Tomb slot labels, by slot. */
    final List<TextDisplay> tombLabels = new ArrayList<>();
    /** Floating sand above each sacrifice altar, by altar. */
    final List<ItemDisplay> altarSand = new ArrayList<>();
    /** Tomb slot -> entombed player. */
    final Map<Integer, UUID> tombs = new HashMap<>();
    /** Barrier blocks placed around occupied tomb slots, by slot. */
    final Map<Integer, List<Block>> tombBarriers = new HashMap<>();
    /** Marker carpets players placed (only these may be broken again). */
    final Set<Block> markers = new HashSet<>();
    final List<Interaction> points = new ArrayList<>();

    PyramidInstance(int index, World world) {
        this.index = index;
        this.world = world;
    }

    /** The team whose timer the physical gauge shows (the first team in a shared instance). */
    PyramidTeam owner() { return teams.isEmpty() ? null : teams.get(0); }

    boolean shared() { return teams.size() > 1; }
}
