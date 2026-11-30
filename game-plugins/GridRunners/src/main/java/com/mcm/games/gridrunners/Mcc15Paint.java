package com.mcm.games.gridrunners;

import org.bukkit.Material;

/** The eight paint colours of "Copy the Painting" (the map's blue is light blue concrete, its green is lime). */
enum Mcc15Paint {
    BLACK("Black", "§8", Material.BLACK_CONCRETE, Material.BLACK_DYE),
    BLUE("Blue", "§b", Material.LIGHT_BLUE_CONCRETE, Material.LIGHT_BLUE_DYE),
    BROWN("Brown", "§6", Material.BROWN_CONCRETE, Material.BROWN_DYE),
    GREEN("Green", "§a", Material.LIME_CONCRETE, Material.LIME_DYE),
    PURPLE("Purple", "§5", Material.PURPLE_CONCRETE, Material.PURPLE_DYE),
    RED("Red", "§c", Material.RED_CONCRETE, Material.RED_DYE),
    WHITE("White", "§f", Material.WHITE_CONCRETE, Material.WHITE_DYE),
    YELLOW("Yellow", "§e", Material.YELLOW_CONCRETE, Material.YELLOW_DYE);

    final String nice, code;
    final Material concrete, dye;

    Mcc15Paint(String nice, String code, Material concrete, Material dye) {
        this.nice = nice;
        this.code = code;
        this.concrete = concrete;
        this.dye = dye;
    }

    static Mcc15Paint ofConcrete(Material m) {
        for (Mcc15Paint c : values()) if (c.concrete == m) return c;
        return null;
    }
}
