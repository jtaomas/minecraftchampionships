package com.mcm.games.meltdown.mcc15;

import org.bukkit.block.Block;

import java.util.ArrayList;
import java.util.List;

/** Runtime state of one facility room. */
final class Md15Room {
    enum State { IDLE, ACTIVE, MELTING, DONE }

    final int index;
    final Md15Map.Box box;
    State state = State.IDLE;
    /** Seconds until the room is gone (counts down once the room is set up). */
    int restSeconds;
    int totalSeconds;
    /** Lamps (redstone lamps standing in for the rotating warning lights) inside the room. */
    final List<Block> lamps = new ArrayList<>();

    Md15Room(int index) {
        this.index = index;
        this.box = Md15Map.ROOMS.get(index);
    }

    boolean live() { return state == State.ACTIVE || state == State.MELTING; }
}
