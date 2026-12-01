package com.mcm.games.meltdown.mcc15;

import org.bukkit.block.Block;

import java.util.ArrayList;
import java.util.List;

/** Runtime state of one melt zone (PLAN 3.1 / 6.3). */
final class Md15Zone {
    enum Stage { SAFE, WARN, ORANGE, MELTING, GONE }

    /** One 6x6 melt column: turns black at {@code start} s into the melt, vanishes 6 s later. */
    static final class Column {
        final int x1, x2, z1, z2, start;
        int state;                          // 0 pending, 1 black, 2 gone
        final List<Block> black = new ArrayList<>();
        Column(int x1, int x2, int z1, int z2, int start) { this.x1 = x1; this.x2 = x2; this.z1 = z1; this.z2 = z2; this.start = start; }
    }

    final int index;
    final String id;
    final String name;
    final Md15Map.Box box;
    final boolean lavaFill;
    final List<Block> lamps = new ArrayList<>();

    Stage stage = Stage.SAFE;
    /** Seconds after release; Integer.MAX_VALUE = never this round. */
    int warnAt = Integer.MAX_VALUE, orangeAt = Integer.MAX_VALUE, meltAt = Integer.MAX_VALUE, goneAt = Integer.MAX_VALUE;
    int holdMeltUntil = 0;
    boolean locked;
    int meltStartedClock = -1;
    final List<Column> columns = new ArrayList<>();

    Md15Zone(int index, Md15Map.ZoneDef def) {
        this.index = index;
        this.id = def.id();
        this.name = def.name();
        this.box = def.box();
        this.lavaFill = def.lavaFill();
    }

    void reset() {
        stage = Stage.SAFE;
        meltStartedClock = -1;
        columns.clear();
        locked = false;
    }

    boolean melting() { return stage == Stage.MELTING; }
    boolean gone() { return stage == Stage.GONE; }
}
