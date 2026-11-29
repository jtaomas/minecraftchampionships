package com.mcm.games.skybattle.view;

import com.mcm.games.skybattle.loot.Loot;
import com.mcm.games.skybattle.loot.LootOdds;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "Loot catalogue" chests for the Sky Battle view maps: a chest holds one stack of every item its loot table can give,
 * the tooltip says the chance, the amount and the rule behind it. Tables with more items than one chest holds get
 * page arrows (the arrows open read-only pages). Nothing here is game logic.
 */
final class LootChests implements Listener {
    private static final int SLOTS = 27;

    private final Plugin plugin;
    private final NamespacedKey navKey;
    /** table|teams|midChests -> sections (pure Java, computed off the main thread). */
    private final Map<String, List<LootOdds.Section>> odds = new ConcurrentHashMap<>();

    LootChests(Plugin plugin) {
        this.plugin = plugin;
        this.navKey = new NamespacedKey(plugin, "loot_nav");
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    /** Page holder: read-only inventories of this plugin. */
    private static final class PageHolder implements InventoryHolder {
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    private record Page(int section, int number, int count, List<LootOdds.Line> lines) {}

    // ------------------------------------------------------------------ odds (pure, any thread)

    List<LootOdds.Section> sections(String table, int midChests, int teams) {
        String k = table + "|" + (table.equals("mid") ? teams + "|" + midChests : "");
        return odds.computeIfAbsent(k, x -> LootOdds.forChest(table, midChests, teams));
    }

    private List<Page> pages(List<LootOdds.Section> secs) {
        for (int cap : new int[]{SLOTS - 1, SLOTS - 3}) {
            List<Page> out = new ArrayList<>();
            for (int s = 0; s < secs.size(); s++) {
                List<LootOdds.Line> ls = secs.get(s).lines();
                int n = Math.max(1, (ls.size() + cap - 1) / cap);
                for (int p = 0; p < n; p++) out.add(new Page(s, p, n, ls.subList(p * cap, Math.min(ls.size(), (p + 1) * cap))));
            }
            if (cap == SLOTS - 3 || out.size() == 1) return out;
        }
        return List.of();
    }

    /** The table id (or "mid") a short label for floating text. */
    static String chestLabel(List<String> tables) {
        List<String> d = new ArrayList<>();
        for (String t : tables) if (!d.contains(t)) d.add(t);
        if (d.isEmpty()) return null;
        String s = d.size() <= 2 ? String.join(", ", d) : d.get(0) + ", " + d.get(1) + " +" + (d.size() - 2);
        return "Chest: " + s + " — open for odds";
    }

    // ------------------------------------------------------------------ filling (main thread)

    /** Fill the chest block at (x, y, z) with the catalogue of {@code table}. False if there is no chest there. */
    boolean fill(World w, int x, int y, int z, String table, int midChests, int teams) {
        Block b = w.getBlockAt(x, y, z);
        if (!(b.getState() instanceof Chest ch)) return false;
        List<LootOdds.Section> secs = sections(table, midChests, teams);
        if (secs.isEmpty()) return false;
        Inventory inv = ch.getBlockInventory();
        inv.clear();
        inv.setContents(pageContents(table, midChests, teams, 0, x, y, z));
        return true;
    }

    private ItemStack[] pageContents(String table, int midChests, int teams, int pageNo, int x, int y, int z) {
        List<LootOdds.Section> secs = sections(table, midChests, teams);
        List<Page> pages = pages(secs);
        if (pageNo < 0 || pageNo >= pages.size()) pageNo = 0;
        Page pg = pages.get(pageNo);
        LootOdds.Section sec = secs.get(pg.section());
        ItemStack[] out = new ItemStack[SLOTS];
        out[0] = intro(sec, pg.number(), pg.count(), pageNo + 1, pages.size());
        int slot = 1;
        for (LootOdds.Line l : pg.lines()) out[slot++] = item(l);
        if (pages.size() > 1) {
            String base = table + "|" + midChests + "|" + teams + "|" + x + "|" + y + "|" + z + "|";
            int prev = (pageNo + pages.size() - 1) % pages.size(), next = (pageNo + 1) % pages.size();
            out[SLOTS - 2] = nav("Previous page", pages, prev, secs, base + prev);
            out[SLOTS - 1] = nav("Next page", pages, next, secs, base + next);
        }
        return out;
    }

    private ItemStack nav(String name, List<Page> pages, int to, List<LootOdds.Section> secs, String data) {
        ItemStack it = new ItemStack(Material.ARROW);
        ItemMeta m = it.getItemMeta();
        Page p = pages.get(to);
        m.displayName(plain(name + " (" + (to + 1) + "/" + pages.size() + ")", NamedTextColor.AQUA, true));
        m.lore(List.of(plain(secs.get(p.section()).table() + " loot table", NamedTextColor.GRAY, false),
                plain("Click to turn the page", NamedTextColor.DARK_GRAY, false)));
        m.getPersistentDataContainer().set(navKey, PersistentDataType.STRING, data);
        it.setItemMeta(m);
        return it;
    }

    private ItemStack intro(LootOdds.Section sec, int number, int count, int pageNo, int pageTotal) {
        ItemStack it = new ItemStack(Material.BOOK);
        ItemMeta m = it.getItemMeta();
        m.displayName(plain(sec.table() + " loot table" + (pageTotal > 1 ? " (page " + pageNo + "/" + pageTotal + ")" : ""), NamedTextColor.GOLD, true));
        List<Component> lore = new ArrayList<>();
        boolean first = true;
        for (String s : sec.summary()) {
            for (String w : wrap(s, 46)) lore.add(plain(first ? w : w, first ? NamedTextColor.WHITE : NamedTextColor.GRAY, false));
            first = false;
        }
        lore.add(Component.empty());
        lore.add(plain("Every stack in this chest is one possible item.", NamedTextColor.DARK_GRAY, false));
        lore.add(plain("Hover an item for its chance and amount.", NamedTextColor.DARK_GRAY, false));
        lore.add(plain("Chances are per chest (view only, nothing is kept).", NamedTextColor.DARK_GRAY, false));
        m.lore(lore);
        it.setItemMeta(m);
        return it;
    }

    // ------------------------------------------------------------------ one item

    private ItemStack item(LootOdds.Line l) {
        String[] spell = Loot.SPELLS.get(l.id());
        Material mat = spell != null ? Material.matchMaterial(spell[0]) : Material.matchMaterial(l.id());
        if (mat == null) mat = Material.PAPER;
        int amount = (int) Math.max(l.min(), Math.min(l.max(), Math.round(l.avg())));
        ItemStack it = new ItemStack(mat, Math.max(1, Math.min(amount, mat.getMaxStackSize())));
        ItemMeta m = it.getItemMeta();
        if (m == null) return it;
        List<Component> lore = new ArrayList<>();
        if (spell != null) {
            int c = spell[1].indexOf(':');
            m.displayName(plain(c > 0 ? spell[1].substring(0, c) : l.id(), NamedTextColor.LIGHT_PURPLE, true));
            for (String w : wrap(c > 0 ? spell[1].substring(c + 1).trim() : spell[1], 44)) lore.add(plain(w, NamedTextColor.GRAY, false));
        }
        for (Map.Entry<String, Integer> e : l.enchants().entrySet()) {
            Enchantment en = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(e.getKey()));
            if (en == null) continue;
            if (m instanceof EnchantmentStorageMeta sm) sm.addStoredEnchant(en, e.getValue(), true);
            else m.addEnchant(en, e.getValue(), true);
        }
        if (l.potion() != null && m instanceof PotionMeta pm) {
            try { pm.setBasePotionType(PotionType.valueOf(l.potion().toUpperCase())); } catch (Throwable ignored) { }
        }
        if (l.wear() > 0 && m instanceof Damageable d) {
            int max = mat.getMaxDurability();
            if (max > 0) d.setDamage((int) Math.round(max * l.wear()));
        }
        m.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        if (!lore.isEmpty()) lore.add(Component.empty());
        String p = LootOdds.pct(l.chance());
        TextColor col = l.chance() >= 0.75 ? NamedTextColor.GREEN : l.chance() >= 0.25 ? NamedTextColor.YELLOW
                : l.chance() >= 0.10 ? NamedTextColor.GOLD : NamedTextColor.RED;
        lore.add(Component.text("Chance: ", NamedTextColor.GRAY).append(Component.text(p + "%", col, TextDecoration.BOLD))
                .append(Component.text(l.guaranteed() ? " (guaranteed)" : "", NamedTextColor.GREEN)).decoration(TextDecoration.ITALIC, false));
        String amt = l.min() == l.max() ? String.valueOf(l.min()) : l.min() + "-" + l.max() + " (avg " + avg(l.avg()) + ")";
        if (mat.getMaxStackSize() == 1 && l.max() > 1) amt += " separate items";
        lore.add(Component.text("Amount: ", NamedTextColor.GRAY).append(Component.text(amt, NamedTextColor.WHITE)).decoration(TextDecoration.ITALIC, false));
        if (l.wear() > 0) lore.add(plain("Worn: " + Math.round((1 - l.wear()) * 100) + "% durability left", NamedTextColor.GRAY, false));
        lore.add(Component.empty());
        for (String n : l.notes()) for (String w : wrap(n, 46)) lore.add(plain(w, NamedTextColor.DARK_GRAY, false));
        m.lore(lore);
        it.setItemMeta(m);
        return it;
    }

    private static String avg(double v) {
        return Math.abs(v - Math.round(v)) < 0.05 ? String.valueOf(Math.round(v)) : String.format(java.util.Locale.ROOT, "%.1f", v);
    }

    private static Component plain(String s, TextColor c, boolean bold) {
        Component t = Component.text(s, c).decoration(TextDecoration.ITALIC, false);
        return bold ? t.decoration(TextDecoration.BOLD, true) : t;
    }

    static List<String> wrap(String s, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : s.split(" ")) {
            if (cur.length() > 0 && cur.length() + 1 + w.length() > width) { out.add(cur.toString()); cur.setLength(0); }
            if (cur.length() > 0) cur.append(' ');
            cur.append(w);
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    // ------------------------------------------------------------------ paging

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        boolean ro = e.getView().getTopInventory().getHolder() instanceof PageHolder;
        String nav = navData(e.getCurrentItem());
        if (nav == null && e.getCursor() != null) nav = navData(e.getCursor());
        if (ro || nav != null) e.setCancelled(true);
        if (nav == null || !(e.getWhoClicked() instanceof Player p)) return;
        final String data = nav;
        Bukkit.getScheduler().runTask(plugin, () -> openPage(p, data));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof PageHolder) e.setCancelled(true);
    }

    private String navData(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(navKey, PersistentDataType.STRING);
    }

    /** data = table|midChests|teams|x|y|z|page */
    private void openPage(Player p, String data) {
        try {
            String[] a = data.split("\\|");
            String table = a[0];
            int midChests = Integer.parseInt(a[1]), teams = Integer.parseInt(a[2]);
            int x = Integer.parseInt(a[3]), y = Integer.parseInt(a[4]), z = Integer.parseInt(a[5]), page = Integer.parseInt(a[6]);
            if (page == 0) {
                Block b = p.getWorld().getBlockAt(x, y, z);
                if (b.getState() instanceof Chest ch) p.openInventory(ch.getBlockInventory());
                return;
            }
            PageHolder h = new PageHolder();
            List<LootOdds.Section> secs = sections(table, midChests, teams);
            Page pg = pages(secs).get(page);
            h.inv = Bukkit.createInventory(h, SLOTS, Component.text(secs.get(pg.section()).table() + " loot table"));
            h.inv.setContents(pageContents(table, midChests, teams, page, x, y, z));
            p.openInventory(h.inv);
        } catch (Throwable t) {
            plugin.getLogger().warning("Sky Battle loot page failed: " + t);
        }
    }
}
