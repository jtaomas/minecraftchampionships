package com.mcm.games.skybattlemcc;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;

/**
 * owner 2026-12-15: MCC's "Item Shop" button in the crafting area of the player's own inventory (refs skybattle_refs/03,
 * 04). Crafting slot 1 holds a paper with custom_model_data {@value #BUTTON_CMD}: a 2.5x model drawn over the whole 2x2
 * grid (resourcepack/src/skybattle_hud.py); slots 2-4 hold invisible fillers ({@value #FILLER_CMD}) with the same tooltip,
 * so the whole button shows "Item Shop" and every click on the grid opens the Skymart. The items are marked (PDC) and
 * never leave the grid: clicks / drags / drops on the grid are cancelled (GameListener), the grid is emptied before
 * the server would hand its contents back on closing the inventory, and {@link #sweep} removes any copy that still
 * turns up in the inventory or on the cursor.
 */
final class ShopButton {
    static final int BUTTON_CMD = 16400, FILLER_CMD = 16401;

    private final NamespacedKey key;

    ShopButton(Plugin plugin) { this.key = new NamespacedKey(plugin, "skymart_button"); }

    private ItemStack make(int cmd) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta im = it.getItemMeta();
        im.setCustomModelData(cmd);
        im.displayName(Component.text("Item Shop", NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false));
        TextColor yellow = TextColor.color(0xFFE24A);
        im.lore(List.of(
                Component.text("Upgrade your team's armor, weapons", yellow).decoration(TextDecoration.ITALIC, false),
                Component.text("and gear using your resources.", yellow).decoration(TextDecoration.ITALIC, false),
                Component.empty(),
                Component.text("> ", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)
                        .append(Component.text("Left-Click to Open", yellow))));
        im.addItemFlags(ItemFlag.values());
        im.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(im);
        return it;
    }

    boolean is(ItemStack it) {
        return it != null && it.getType() == Material.PAPER && it.hasItemMeta()
                && it.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    /** The player's own 2x2 crafting grid, or null while another container is open. */
    private static Inventory grid(Player p) {
        InventoryView v = p.getOpenInventory();
        return v.getType() == InventoryType.CRAFTING ? v.getTopInventory() : null;
    }

    /** Puts the button in the grid (no-op if it is already there or another container is open). */
    void place(Player p) {
        Inventory g = grid(p);
        if (g == null || g.getSize() < 5) return;
        for (int i = 1; i <= 4; i++) {
            ItemStack cur = g.getItem(i);
            boolean want = is(cur) && cur.getItemMeta().getCustomModelData() == (i == 1 ? BUTTON_CMD : FILLER_CMD);
            if (!want) {
                if (cur != null && !cur.getType().isAir() && !is(cur)) {
                    for (ItemStack rest : p.getInventory().addItem(cur).values()) p.getWorld().dropItemNaturally(p.getLocation(), rest);
                }
                g.setItem(i, make(i == 1 ? BUTTON_CMD : FILLER_CMD));
            }
        }
    }

    /** Empties the grid of our items (before the server returns the grid to the inventory, and at the end). */
    void clear(Player p) {
        Inventory g = grid(p);
        if (g == null) return;
        for (int i = 0; i < g.getSize(); i++) if (is(g.getItem(i))) g.setItem(i, null);
    }

    /** Removes any copy of the button that got into the inventory, armour, offhand or onto the cursor. */
    void sweep(Player p) {
        PlayerInventory inv = p.getInventory();
        ItemStack[] all = inv.getContents();
        for (int i = 0; i < all.length; i++) if (is(all[i])) inv.setItem(i, null);
        if (is(p.getItemOnCursor())) p.setItemOnCursor(null);
    }
}
