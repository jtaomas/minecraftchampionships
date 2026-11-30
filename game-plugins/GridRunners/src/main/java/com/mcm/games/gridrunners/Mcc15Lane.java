package com.mcm.games.gridrunners;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** One team's copy of the course and its live room state. */
final class Mcc15Lane {
    final int index;
    final String label;
    final List<String> sideKeys = new ArrayList<>();
    final List<UUID> members = new ArrayList<>();

    // room 1
    final Set<UUID> mobs = new HashSet<>();
    int waves;
    // room 2
    final int[] painting = {-1, -1};
    final int[] paintedCount = new int[2];
    final boolean[][][] painted = new boolean[2][Mcc15Course.PAINT_H][Mcc15Course.PAINT_W];
    final Map<UUID, Mcc15Paint> pots = new HashMap<>();   // interaction entity -> colour
    // room 3
    int eggs, milk, sugar, wheat;
    boolean cooking;
    UUID cakeHit, cakeText;
    final Set<UUID> animals = new HashSet<>();

    Mcc15Lane(int index, String label) {
        this.index = index;
        this.label = label;
    }

    int dz() { return index * Mcc15Course.LANE_DZ; }
}
