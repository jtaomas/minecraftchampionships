package com.mcm.games.hitw;

import org.bukkit.Material;

/**
 * Wall behaviours: the 11 MCC event wall types (MCC wiki, Hole in the Wall "Wall Types") plus four MCC Island types.
 * Every type can be switched off in config ({@code wall-types.<key>}). {@code event} = part of MCC event HITW (on by
 * default except Waltz and Sike, which the owner turned off); the Island types are off by default.
 * In MCC every wall looks the same; {@code capMaterial} is only used with config {@code visuals.type-caps: true}.
 */
enum WallType {
    // MCC event types (description = the MCC wiki / in-game chat line)
    STANDARD("standard", "Standard", "§a", null, true, "Regular wall."),
    SIKE("sike", "Sike", "§a", null, true, "Fake wall that tries to confuse you."),
    ENDER("ender", "Ender", "§5", Material.PURPLE_CONCRETE, true, "The wall can teleport to the other side of the platform."),
    FROZEN("frozen", "Frozen", "§b", Material.LIGHT_BLUE_CONCRETE, true, "The wall occasionally freezes up instead of moving."),
    MORPH("morph", "Morph", "§d", Material.PINK_CONCRETE, true, "The wall changes shapes before reaching the platform."),
    RETURNING("returning", "Returning", "§e", Material.YELLOW_CONCRETE, true, "Turns around instead of disappearing."),
    SPRINT("sprint", "Sprint", "§6", Material.ORANGE_CONCRETE, true, "The wall alternates between strolling and sprinting."),
    SIDESWIPE("sideswipe", "Sideswipe", "§9", Material.BLUE_CONCRETE, true, "The wall rotates around to catch players off guard."),
    TRICK("trick", "Trick", "§c", Material.RED_CONCRETE, true, "The wall suddenly rushes the platform before breaking."),
    WALTZ("waltz", "Waltz", "§d", Material.MAGENTA_CONCRETE, true, "Moves by two blocks at a time."),
    WARP("warp", "Warp", "§3", Material.CYAN_CONCRETE, true, "The wall warps forward to get to the platform faster."),
    // MCC Island types (not in the event)
    RUSH("rush", "Rush", "§c", Material.RED_TERRACOTTA, false, "Rushes in, then slows down over the platform."),
    SANDWICH("sandwich", "Sandwich", "§2", Material.GREEN_CONCRETE, false, "Two walls from opposite sides meet in the middle."),
    DANCE("dance", "Dance", "§d", Material.PURPLE_TERRACOTTA, false, "Steps forward, then back over the platform."),
    VENGEFUL("vengeful", "Vengeful", "§4", Material.BLACK_CONCRETE, false, "A narrow wall that follows a player.");

    final String key;
    final String label;
    final String color;
    /** Piston-cap colour with visuals.type-caps on; null = real pistons. */
    final Material capMaterial;
    final boolean event;
    final String description;

    WallType(String key, String label, String color, Material capMaterial, boolean event, String description) {
        this.key = key;
        this.label = label;
        this.color = color;
        this.capMaterial = capMaterial;
        this.event = event;
        this.description = description;
    }

    /** Default of {@code wall-types.<key>}: all off (owner 2026-12-04, Standard walls only). */
    boolean defaultOn() {
        return false;   // owner 2026-12-04: every wall is a Standard wall unless a type is switched on in config
    }

    /** Types that join during a round ("New Wall Type appearing"); Standard and Sike are there from the start. */
    boolean unlockable() {
        return this != STANDARD && this != SIKE;
    }

    /** Movement modifiers that can ride on another type (MCC wiki: "a wall can be both Frozen and Waltz"). */
    boolean stackable() {
        return this == FROZEN || this == SPRINT || this == WALTZ || this == MORPH;
    }
}
