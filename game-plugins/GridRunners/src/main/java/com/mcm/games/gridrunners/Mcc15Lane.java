package com.mcm.games.gridrunners;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** One team's copy of the course and its live state (progress is per lane: stage 0 = start, 1..N = rooms, N+1 = sprint). */
final class Mcc15Lane {
    final int index;
    final String label;
    final List<String> sideKeys = new ArrayList<>();
    final List<UUID> members = new ArrayList<>();

    // ---- progress (task 1/4/5)
    int stage;
    /** Game tick the first teammate entered the current stage's room; -1 = nobody yet. */
    int enterTick = -1;
    /** Per stage: duration in ticks, tick of the clear, and whether it was cleared / paid. Index = stage (1..N). */
    final int[] roomTicks = new int[12], clearTick = new int[12];
    final boolean[] cleared = new boolean[12], paid = new boolean[12];
    boolean stageClearing, finished, dnf, finishPaid;
    int finishTick, place;
    /** Game tick at which the team is teleported to the next room (-1 = none). */
    int transitAt = -1;

    // ---- room 1
    final Set<UUID> mobs = new HashSet<>();
    int waves, wavesDone;
    /** Mobs of the current wave still to spawn (spawned as others die, so at most beasts.max-alive are alive per lane). */
    int waveQueue, waveStartTick;
    java.util.List<org.bukkit.entity.EntityType> waveTypes = new java.util.ArrayList<>();
    // ---- room 2
    final int[] painting = {-1, -1};
    final int[] paintedCount = new int[2];
    final boolean[] wallDone = new boolean[2];
    int paintingsDone;
    final boolean[][][] painted = new boolean[2][Mcc15Course.PAINT_H][Mcc15Course.PAINT_W];
    final Map<UUID, Mcc15Paint> pots = new HashMap<>();   // interaction entity -> colour
    // ---- room 3
    int eggs, milk, sugar, wheat, cakesBaked;
    boolean cooking;
    UUID cakeHit, cakeText;
    final Set<UUID> animals = new HashSet<>();
    // ---- annex rooms (see Mcc15Rooms)
    final Set<UUID> roomEntities = new HashSet<>();
    /** Named room labels (TextDisplay ids) that are updated while the room runs. */
    final Map<String, UUID> labels = new HashMap<>();
    /** Target Booths: lit targets, booths in use, booth of each player. */
    final boolean[] targetLit = new boolean[Mcc15Annex.TARGETS.length];
    int boothsActive = 4;
    final Map<UUID, Integer> booth = new HashMap<>();
    /** Hold the Bridge. */
    int bridge1Until = -1, bridge2Until = -1, held1 = -1, held2 = -1;
    boolean bridge1, bridge2;
    /** Beacon Climb: lamp lit until this tick (-1 = dark); lamps in use. */
    final boolean[] lampLit = new boolean[Mcc15Annex.CLIMB.length];
    final int[] lampUntil = new int[Mcc15Annex.CLIMB.length];
    int lampsActive = 6;
    /** Code Wall: round, progress, sequence, who presses (the rest read), code shown on the pressers' side too. */
    int codeRound, codeProgress;
    int[] codeSeq = new int[0];
    final Set<UUID> pressers = new HashSet<>(), readers = new HashSet<>();
    boolean codeBoth;
    /** Secret Digits. */
    final int[] digits = new int[4];
    final UUID[] digitOwner = new UUID[4];
    int digitProgress, digitCount = 4;

    Mcc15Lane(int index, String label) {
        this.index = index;
        this.label = label;
    }

    int dz() { return index * Mcc15Course.LANE_DZ; }
}
