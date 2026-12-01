package com.mcm.games.gridrunners;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** One team's copy of the replica course and its live state (stage 0 = start, 1..N = the active rooms, N+1 = sprint). */
final class MrLane {
    final int index;
    final String label;
    final List<String> sideKeys = new ArrayList<>();
    final List<UUID> members = new ArrayList<>();

    int stage;
    int enterTick = -1;
    final int[] roomTicks = new int[12], clearTick = new int[12];
    final boolean[] cleared = new boolean[12], paid = new boolean[12];
    boolean stageClearing, finished, dnf, finishPaid, spawned;
    int finishTick, place;

    /** All entities of the lane's current room (mobs, displays), removed on clear. */
    final Set<UUID> entities = new HashSet<>();
    final Set<UUID> mobs = new HashSet<>();
    int mobTotal, wave;
    /** Active players when the current room was entered (room scaling). */
    int roomN = 1;
    // Ravager's Temple: mobs of the wave still to spawn (alive cap), wave start, glow done, spawn point cursor
    final List<org.bukkit.entity.EntityType> waveQueue = new ArrayList<>();
    int waveStartTick, spawnCursor;
    boolean waveGlow;
    // targets (Wild West 16 / Townhouse 12)
    final boolean[] targetLit = new boolean[MrCourse.WEST_TARGETS];
    // sewer: stepping stones {x, z} (lane-local, absolute x)
    final List<int[]> stones = new ArrayList<>();
    UUID sewerPadText;
    // saw mill
    int sawStep, sawNext;
    UUID gold, sawMarker;
    // pyramid
    boolean keyTaken;
    final boolean[] platesOn = new boolean[MrCourse.PYR_PLATES.length], platesLatched = new boolean[MrCourse.PYR_PLATES.length];
    /** Someone stands on the plate now; it counts as pressed until plateUntil; platePress = tick of the last step onto it. */
    final boolean[] plateStand = new boolean[MrCourse.PYR_PLATES.length];
    final int[] plateUntil = new int[MrCourse.PYR_PLATES.length], platePress = new int[MrCourse.PYR_PLATES.length];
    /** Piston extended; last tick a player stood on its head (a head does not retract under a climber). */
    final boolean[] pistonOut = new boolean[MrCourse.PYR_PISTONS];
    final int[] pistonStood = new int[MrCourse.PYR_PISTONS];
    // house: carried = picked up, deposited = in its hopper
    final boolean[] reqTaken = new boolean[5], reqDeposited = new boolean[5];
    final UUID[] slotDisplay = new UUID[5];

    MrLane(int index, String label) {
        this.index = index;
        this.label = label;
    }

    int dz() { return index * MrCourse.PITCH; }
}
