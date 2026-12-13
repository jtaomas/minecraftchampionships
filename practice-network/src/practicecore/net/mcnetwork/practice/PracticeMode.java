package net.mcnetwork.practice;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** One practice activity (ice boats, parkour, duels, ...). Register with {@link PracticeCore#register}. */
public interface PracticeMode {
    /** Short id, e.g. "boat". */
    String id();
    /** Shown in the practice menu, e.g. "Ice Boat Racing". */
    String displayName();
    /** Menu icon (name/lore are set by the core from displayName/description). */
    ItemStack icon();
    /** Lore lines for the menu icon. */
    java.util.List<String> description();
    /** Menu slot in the 27-slot practice menu (10..16 look best). */
    int menuSlot();
    /** The player clicked this mode in the practice menu: open its own menu or start it. */
    void open(Player p);
    /** The player is leaving this mode (back to lobby, quit, or switching mode). Clean up (boats, arenas, worlds...). */
    void onLeave(Player p);
}
