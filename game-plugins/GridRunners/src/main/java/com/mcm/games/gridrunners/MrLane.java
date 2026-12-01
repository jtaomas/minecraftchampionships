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
    // house: carried = picked up, deposited = in its hopper
    final boolean[] reqTaken = new boolean[5], reqDeposited = new boolean[5];
    final UUID[] slotDisplay = new UUID[5];

    MrLane(int index, String label) {
        this.index = index;
        this.label = label;
    }

    int dz() { return index * MrCourse.PITCH; }
}
