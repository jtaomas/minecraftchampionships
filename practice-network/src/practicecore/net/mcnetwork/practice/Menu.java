package net.mcnetwork.practice;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;
import java.util.function.Consumer;

/** Tiny chest-menu helper: new Menu("Title", 3).button(slot, item, click -> ...).open(player). */
public final class Menu implements InventoryHolder {
    private final Inventory inv;
    private final Map<Integer, Consumer<InventoryClickEvent>> actions = new HashMap<>();

    public Menu(String title, int rows) {
        inv = Bukkit.createInventory(this, Math.max(1, Math.min(6, rows)) * 9, title);
    }

    @Override public Inventory getInventory() { return inv; }

    public Menu fill(Material m) {
        ItemStack pane = item(m, " ");
        for (int i = 0; i < inv.getSize(); i++) if (inv.getItem(i) == null) inv.setItem(i, pane);
        return this;
    }

    public Menu button(int slot, ItemStack it, Consumer<InventoryClickEvent> click) {
        inv.setItem(slot, it);
        if (click != null) actions.put(slot, click); else actions.remove(slot);
        return this;
    }

    public Menu open(Player p) { p.openInventory(inv); return this; }

    /** Item with a coloured name ('&' codes) and lore. */
    public static ItemStack item(Material m, String name, String... lore) {
        return item(new ItemStack(m), name, Arrays.asList(lore));
    }

    public static ItemStack item(ItemStack base, String name, List<String> lore) {
        ItemStack it = base.clone();
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(name));
            List<String> l = new ArrayList<>();
            for (String s : lore) l.add(color(s));
            meta.setLore(l);
            meta.addItemFlags(ItemFlag.values());
            it.setItemMeta(meta);
        }
        return it;
    }

    public static String color(String s) { return ChatColor.translateAlternateColorCodes('&', s); }

    /** Registered once by the core. */
    public static final class Clicks implements Listener {
        @EventHandler
        public void onClick(InventoryClickEvent e) {
            if (!(e.getView().getTopInventory().getHolder() instanceof Menu m)) return;
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            Consumer<InventoryClickEvent> a = m.actions.get(e.getSlot());
            if (a != null) a.accept(e);
        }
        @EventHandler
        public void onDrag(InventoryDragEvent e) {
            if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
        }
    }
}
