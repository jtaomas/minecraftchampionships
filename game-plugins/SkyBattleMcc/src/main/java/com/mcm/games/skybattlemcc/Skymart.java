package com.mcm.games.skybattlemcc;

import com.mcm.api.McmFx;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Skymart (spec sections 3 and 4): gold and diamonds from mined nodes (+1 diamond per kill), a team-wide upgrade shop
 * (sword, chestplate, leggings, boots, pickaxe), bow / crossbow / fishing rod, and one hat per player and round.
 * Gold is one pool per team, diamonds are per player; upgrades apply to the whole team and persist for the round (also for dead teammates, who can shop).
 */
final class Skymart {
    static final int SWORD = 0, CHEST = 1, LEGS = 2, BOOTS = 3, PICK = 4;
    private static final String[] SLOT_NAME = {"Sword", "Chestplate", "Leggings", "Boots", "Pickaxe"};
    private static final int[][] PRICE = {
            {40, 80, 160, 300},       // golden, stone, iron, diamond sword
            {30, 60, 120, 240},       // leather, chainmail, iron, diamond chestplate
            {60, 120, 240},           // chainmail, iron, diamond leggings
            {30, 60, 120},            // chainmail FF I, iron FF II, diamond FF III
            {50, 100}};               // diamond Eff III, golden Eff X
    private static final String[][] TIER_NAME = {
            {"Wooden Sword", "Golden Sword", "Stone Sword", "Iron Sword", "Diamond Sword"},
            {"No Chestplate", "Leather Chestplate", "Chainmail Chestplate", "Iron Chestplate", "Diamond Chestplate"},
            {"Leather Leggings", "Chainmail Leggings", "Iron Leggings", "Diamond Leggings"},
            {"Leather Boots", "Chainmail Boots (Feather Falling I)", "Iron Boots (Feather Falling II)", "Diamond Boots (Feather Falling III)"},
            {"Iron Pickaxe (Efficiency III)", "Diamond Pickaxe (Efficiency III)", "Golden Pickaxe (Efficiency X)"}};
    private static final String[] HATS = {"Archer's Hood", "Foam Helmet", "Sharp Helmet"};
    private static final String[] HAT_DESC = {"+1 arrow every 6 s (max 5)", "+2 hearts while worn", "Sharpness I on your sword"};

    private final MccSkyBattleGame game;
    private final NamespacedKey toolKey, hatKey;
    private final Map<String, int[]> tiers = new HashMap<>();
    // owner 2026-12-09 (MCC accuracy): gold is one pool per team (two teammates mining 30 each = 60 team gold, spendable by
    // anyone on the team); diamonds stay per player (hats are personal).
    private final Map<String, int[]> teamGold = new HashMap<>(); // side -> {gold}
    private final Map<UUID, int[]> diamonds = new HashMap<>();   // player -> {diamonds}
    private final Map<UUID, Integer> hat = new HashMap<>();    // 0..2 once bought this round
    private final Map<UUID, Integer> arrowClock = new HashMap<>();
    private int tickCount;

    Skymart(MccSkyBattleGame game) {
        this.game = game;
        this.toolKey = new NamespacedKey(game.plugin, "skymart_item");
        this.hatKey = new NamespacedKey(game.plugin, "skymart_hat");
    }

    void resetRound() { tiers.clear(); hat.clear(); arrowClock.clear(); teamGold.clear(); diamonds.clear(); }
    void resetAll() { resetRound(); }

    private static String sideKey(MccSkyBattleGame g, UUID u) {
        String side = g.sideOf.get(u);
        return side == null ? "SOLO:" + u : side;
    }

    private int[] tiersOf(UUID u) {
        String side = game.sideOf.get(u);
        return tiers.computeIfAbsent(side == null ? "?" : side, k -> new int[5]);
    }

    private int[] goldOf(UUID u) { return teamGold.computeIfAbsent(sideKey(game, u), k -> new int[1]); }
    private int[] diamondsOf(UUID u) { return diamonds.computeIfAbsent(u, k -> new int[1]); }

    /** {team gold, own diamonds} - a read-only snapshot. */
    int[] walletOf(UUID u) { return new int[]{goldOf(u)[0], diamondsOf(u)[0]}; }

    /** Adds to the player's team gold pool and own diamonds (admin /sbm give, nodes, kills). */
    void add(UUID u, int gold, int dia) {
        int[] g = goldOf(u);
        g[0] = Math.max(0, g[0] + gold);
        int[] d = diamondsOf(u);
        d[0] = Math.max(0, d[0] + dia);
    }

    // ------------------------------------------------------------------ kit

    private ItemStack named(Material m, String name) {
        ItemStack it = new ItemStack(m);
        ItemMeta im = it.getItemMeta();
        im.displayName(Component.text(name, NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false));
        it.setItemMeta(im);
        return it;
    }

    private ItemStack tool(Material m, Player p, Enchantment en, int lvl) {
        ItemStack it = new ItemStack(m);
        ItemMeta im = it.getItemMeta();
        im.setUnbreakable(true);
        if (en != null) im.addEnchant(en, lvl, true);
        it.setItemMeta(im);
        return it;
    }

    private ItemStack armour(Material m, Player p, Enchantment en, int lvl) {
        ItemStack it = new ItemStack(m);
        ItemMeta im = it.getItemMeta();
        im.setUnbreakable(true);
        if (en != null) im.addEnchant(en, lvl, true);
        if (im instanceof LeatherArmorMeta lm) lm.setColor(McmFx.colorOf(game.colourOfPlayer(p.getUniqueId())));
        it.setItemMeta(im);
        return it;
    }

    ItemStack swordItem(Player p) {
        int t = tiersOf(p.getUniqueId())[SWORD];
        Material m = new Material[]{Material.WOODEN_SWORD, Material.GOLDEN_SWORD, Material.STONE_SWORD, Material.IRON_SWORD, Material.DIAMOND_SWORD}[t];
        boolean sharp = hat.getOrDefault(p.getUniqueId(), -1) == 2;
        return tool(m, p, sharp ? Enchantment.SHARPNESS : null, 1);
    }

    ItemStack pickItem(Player p) {
        int t = tiersOf(p.getUniqueId())[PICK];
        return switch (t) {
            case 0 -> tool(Material.IRON_PICKAXE, p, Enchantment.EFFICIENCY, 3);
            case 1 -> tool(Material.DIAMOND_PICKAXE, p, Enchantment.EFFICIENCY, 3);
            default -> tool(Material.GOLDEN_PICKAXE, p, Enchantment.EFFICIENCY, 10);
        };
    }

    private ItemStack chestItem(Player p) {
        int t = tiersOf(p.getUniqueId())[CHEST];
        if (t == 0) return null;
        return armour(new Material[]{null, Material.LEATHER_CHESTPLATE, Material.CHAINMAIL_CHESTPLATE, Material.IRON_CHESTPLATE, Material.DIAMOND_CHESTPLATE}[t], p, null, 0);
    }

    private ItemStack legsItem(Player p) {
        int t = tiersOf(p.getUniqueId())[LEGS];
        return armour(new Material[]{Material.LEATHER_LEGGINGS, Material.CHAINMAIL_LEGGINGS, Material.IRON_LEGGINGS, Material.DIAMOND_LEGGINGS}[t], p, null, 0);
    }

    private ItemStack bootsItem(Player p) {
        int t = tiersOf(p.getUniqueId())[BOOTS];
        return armour(new Material[]{Material.LEATHER_BOOTS, Material.CHAINMAIL_BOOTS, Material.IRON_BOOTS, Material.DIAMOND_BOOTS}[t], p,
                t == 0 ? null : Enchantment.FEATHER_FALLING, t);
    }

    private ItemStack menuItem() {
        ItemStack it = new ItemStack(Material.EMERALD);
        ItemMeta im = it.getItemMeta();
        im.displayName(Component.text("Skymart", NamedTextColor.GREEN, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
        im.lore(List.of(Component.text("Right-click: team upgrade shop", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
        im.getPersistentDataContainer().set(toolKey, PersistentDataType.STRING, "menu");
        it.setItemMeta(im);
        return it;
    }

    boolean isMenuItem(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return false;
        return "menu".equals(it.getItemMeta().getPersistentDataContainer().get(toolKey, PersistentDataType.STRING));
    }

    /** Full kit at the start of a round (hotbar: sword, pickaxe, team blocks, ..., Skymart). */
    void applyKit(Player p) {
        var inv = p.getInventory();
        inv.clear();
        inv.setItem(0, swordItem(p));
        inv.setItem(1, pickItem(p));
        inv.setItem(2, new ItemStack(game.blockMaterial(p.getUniqueId()), 64));
        inv.setItem(3, new ItemStack(Material.COOKED_BEEF, 16));   // MCC start kit: 16 steak
        if (game.settings.skymart) inv.setItem(8, menuItem());
        inv.setChestplate(chestItem(p));
        inv.setLeggings(legsItem(p));
        inv.setBoots(bootsItem(p));
    }

    /** Re-apply an upgraded slot to a living player. */
    private void refresh(Player p, int slot) {
        var inv = p.getInventory();
        switch (slot) {
            case SWORD -> replaceTool(p, true, swordItem(p));
            case PICK -> replaceTool(p, false, pickItem(p));
            case CHEST -> inv.setChestplate(chestItem(p));
            case LEGS -> inv.setLeggings(legsItem(p));
            case BOOTS -> inv.setBoots(bootsItem(p));
            default -> { }
        }
    }

    private void replaceTool(Player p, boolean sword, ItemStack neu) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it == null) continue;
            String n = it.getType().name();
            if (sword ? n.endsWith("_SWORD") : n.endsWith("_PICKAXE")) { inv.setItem(i, neu); return; }
        }
        inv.addItem(neu);
    }

    // ------------------------------------------------------------------ nodes, kills, death, tick

    /** Gold/diamond nodes give currency instead of an item. Returns true if the break was handled. */
    boolean onBreak(BlockBreakEvent e) {
        int gold = 0, dia = 0;
        switch (e.getBlock().getType()) {
            case GOLD_ORE, DEEPSLATE_GOLD_ORE, NETHER_GOLD_ORE -> gold = 5;
            case RAW_GOLD_BLOCK -> gold = 10;
            case GOLD_BLOCK -> gold = 25;
            case DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE -> dia = 1;
            case DIAMOND_BLOCK -> dia = 9;
            default -> { return false; }
        }
        Player p = e.getPlayer();
        e.setDropItems(false);
        e.setExpToDrop(0);
        add(p.getUniqueId(), gold, dia);
        McmFx.sound(p, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, gold > 0 ? 1.4f : 1.8f);
        McmFx.actionBar(p, ChatColor.GOLD + (gold > 0 ? "+" + gold + " Team Gold" : ChatColor.AQUA + "+" + dia + " Diamond" + (dia == 1 ? "" : "s")) + wallet(p));
        return true;
    }

    void onKill(UUID killer) {
        if (game.settings.diamondPerKill <= 0) return;
        add(killer, 0, game.settings.diamondPerKill);
        Player p = Bukkit.getPlayer(killer);
        if (p != null) McmFx.actionBar(p, ChatColor.AQUA + "+" + game.settings.diamondPerKill + " Diamond" + wallet(p));
    }

    void onDeath(Player p) {
        var attr = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        if (attr != null) for (AttributeModifier m : new ArrayList<>(attr.getModifiers())) if (m.getKey().equals(hatKey)) attr.removeModifier(m);
    }

    private String wallet(Player p) {
        int[] w = walletOf(p.getUniqueId());
        return ChatColor.GRAY + "   " + ChatColor.GOLD + w[0] + " Team Gold " + ChatColor.AQUA + w[1] + " Diamonds";
    }

    /** Once a second: Archer's Hood arrows and the wallet read-out above the hotbar. */
    void tick() {
        tickCount++;
        for (UUID u : new ArrayList<>(game.alive)) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            if (hat.getOrDefault(u, -1) == 0) {
                int c = arrowClock.merge(u, 1, Integer::sum);
                if (c >= 6) {
                    arrowClock.put(u, 0);
                    int have = 0;
                    for (ItemStack it : p.getInventory().getContents()) if (it != null && it.getType() == Material.ARROW) have += it.getAmount();
                    if (have < 5) p.getInventory().addItem(new ItemStack(Material.ARROW));
                }
            }
        }
    }

    // ------------------------------------------------------------------ shop GUI

    private static final class Holder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    boolean isShop(Inventory inv) { return inv != null && inv.getHolder() instanceof Holder; }

    void open(Player p) {
        if (!game.settings.skymart || !game.active()) return;
        Inventory inv = Bukkit.createInventory(new Holder(), 27, Component.text("Skymart - team upgrades"));
        render(p, inv);
        p.openInventory(inv);
    }

    private ItemStack icon(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta im = it.getItemMeta();
        im.displayName(Component.text(name, NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(Component.text(ChatColor.stripColor(s), s.contains(ChatColor.GREEN.toString()) ? NamedTextColor.GREEN : s.contains(ChatColor.RED.toString()) ? NamedTextColor.RED : NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        im.lore(l);
        it.setItemMeta(im);
        return it;
    }

    private static final int ARROW_BUNDLE = 8, ARROW_PRICE = 15;

    private void render(Player p, Inventory inv) {
        inv.clear();
        int[] t = tiersOf(p.getUniqueId());
        int[] w = walletOf(p.getUniqueId());
        Material[] shown = {Material.IRON_SWORD, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS, Material.IRON_PICKAXE};
        for (int s = 0; s < 5; s++) {
            int cur = t[s];
            boolean max = cur >= PRICE[s].length;
            if (max) inv.setItem(s * 2, icon(shown[s], SLOT_NAME[s] + ": MAX", ChatColor.GREEN + "Your team has the best " + SLOT_NAME[s].toLowerCase()));
            else inv.setItem(s * 2, icon(shown[s], SLOT_NAME[s] + " -> " + TIER_NAME[s][cur + 1], ChatColor.GRAY + "Now: " + TIER_NAME[s][cur],
                    (w[0] >= PRICE[s][cur] ? ChatColor.GREEN : ChatColor.RED) + "Price: " + PRICE[s][cur] + " Gold", ChatColor.GRAY + "Applies to the whole team"));
        }
        inv.setItem(18, icon(Material.FISHING_ROD, "Fishing Rod", (w[0] >= 40 ? ChatColor.GREEN : ChatColor.RED) + "Price: 40 Gold"));
        inv.setItem(19, icon(Material.BOW, "Bow", (w[0] >= 30 ? ChatColor.GREEN : ChatColor.RED) + "Price: 30 Gold"));
        inv.setItem(20, icon(Material.CROSSBOW, "Crossbow (Quick Charge I)", (w[0] >= 60 ? ChatColor.GREEN : ChatColor.RED) + "Price: 60 Gold"));
        // owner 2026-12-11: arrows were only obtainable from the Archer's Hood - now a bundle in the shop (half a bow)
        inv.setItem(21, icon(Material.ARROW, ARROW_BUNDLE + " Arrows", (w[0] >= ARROW_PRICE ? ChatColor.GREEN : ChatColor.RED) + "Price: " + ARROW_PRICE + " Gold", ChatColor.GRAY + "Just for you, not the team"));
        Material[] hm = {Material.LEATHER_HELMET, Material.GOLDEN_HELMET, Material.IRON_HELMET};
        int bought = hat.getOrDefault(p.getUniqueId(), -1);
        for (int h = 0; h < 3; h++) {
            inv.setItem(22 + h, icon(hm[h], HATS[h], ChatColor.GRAY + HAT_DESC[h],
                    bought >= 0 ? ChatColor.RED + "One hat per round" : (w[1] >= 2 ? ChatColor.GREEN : ChatColor.RED) + "Price: 2 Diamonds"));
        }
        inv.setItem(26, icon(Material.EMERALD, "Wallet", ChatColor.GOLD + "Team Gold: " + w[0] + " (shared)", ChatColor.AQUA + "Your Diamonds: " + w[1]));
    }

    void click(Player p, int slot, Inventory inv) {
        if (!game.active()) return;
        UUID u = p.getUniqueId();
        int[] g = goldOf(u), d = diamondsOf(u);
        int[] w = {g[0], d[0]};
        if (slot >= 0 && slot <= 8 && slot % 2 == 0 && slot / 2 < 5) {
            int s = slot / 2;
            int[] t = tiersOf(u);
            int cur = t[s];
            if (cur >= PRICE[s].length) { deny(p, "Already maxed."); return; }
            int price = PRICE[s][cur];
            if (w[0] < price) { deny(p, "Not enough team gold (" + price + " needed)."); return; }
            g[0] -= price;
            t[s] = cur + 1;
            String side = game.sideOf.get(u);
            for (UUID m : game.sideMembers.getOrDefault(side, List.of())) {
                Player mp = Bukkit.getPlayer(m);
                if (mp != null && game.alive.contains(m)) refresh(mp, s);
                if (mp != null) mp.sendMessage("§e[▶] " + ChatColor.GREEN + (m.equals(u) ? "You" : p.getName()) + (m.equals(u) ? " purchased " : " purchased for the team: ")
                        + TIER_NAME[s][cur + 1] + " for " + price + " Gold!");
            }
            McmFx.sound(p, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
        } else if (slot == 21) {
            if (w[0] < ARROW_PRICE) { deny(p, "Not enough team gold (" + ARROW_PRICE + " needed)."); return; }
            g[0] -= ARROW_PRICE;
            giveOrDrop(p, new ItemStack(Material.ARROW, ARROW_BUNDLE));
            p.sendMessage("§e[▶] " + ChatColor.GREEN + "You purchased " + ARROW_BUNDLE + " Arrows for " + ARROW_PRICE + " Gold!");
            McmFx.sound(p, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
        } else if (slot >= 18 && slot <= 20) {
            int price = slot == 18 ? 40 : slot == 19 ? 30 : 60;
            if (w[0] < price) { deny(p, "Not enough team gold (" + price + " needed)."); return; }
            g[0] -= price;
            ItemStack it = slot == 18 ? new ItemStack(Material.FISHING_ROD) : slot == 19 ? new ItemStack(Material.BOW) : new ItemStack(Material.CROSSBOW);
            if (slot == 20) { ItemMeta im = it.getItemMeta(); im.addEnchant(Enchantment.QUICK_CHARGE, 1, true); it.setItemMeta(im); }
            giveOrDrop(p, it);
            p.sendMessage("§e[▶] " + ChatColor.GREEN + "You purchased " + (slot == 18 ? "Fishing Rod" : slot == 19 ? "Bow" : "Crossbow") + " for " + price + " Gold!");
            McmFx.sound(p, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
        } else if (slot >= 22 && slot <= 24) {
            int h = slot - 22;
            if (hat.containsKey(u)) { deny(p, "One hat per round."); return; }
            if (w[1] < 2) { deny(p, "Not enough diamonds (2 needed)."); return; }
            if (!game.alive.contains(u)) { deny(p, "Hats are for living players."); return; }
            d[0] -= 2;
            hat.put(u, h);
            wearHat(p, h);
            p.sendMessage("§e[▶] " + ChatColor.GREEN + "You purchased " + HATS[h] + " for 2 Diamonds!");
            McmFx.sound(p, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
        } else return;
        render(p, inv);
    }

    private void wearHat(Player p, int h) {
        Material m = new Material[]{Material.LEATHER_HELMET, Material.GOLDEN_HELMET, Material.IRON_HELMET}[h];
        ItemStack it = new ItemStack(m);
        ItemMeta im = it.getItemMeta();
        im.setUnbreakable(true);
        im.displayName(Component.text(HATS[h], NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        if (im instanceof LeatherArmorMeta lm) lm.setColor(McmFx.colorOf(game.colourOfPlayer(p.getUniqueId())));
        it.setItemMeta(im);
        p.getInventory().setHelmet(it);
        if (h == 1) {
            var attr = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
            if (attr != null) {
                attr.addModifier(new AttributeModifier(hatKey, 4.0, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY));
                p.setHealth(Math.min(attr.getValue(), p.getHealth() + 4));
            }
        } else if (h == 2) {
            refresh(p, SWORD);
        }
    }

    private void giveOrDrop(Player p, ItemStack it) {
        if (!game.alive.contains(p.getUniqueId())) { p.sendMessage("§e[▶] " + ChatColor.GRAY + "(You are spectating: the item is lost.)"); return; }
        for (ItemStack rest : p.getInventory().addItem(it).values()) p.getWorld().dropItemNaturally(p.getLocation(), rest);
    }

    private void deny(Player p, String msg) {
        p.sendMessage("§e[▶] " + ChatColor.RED + msg);
        McmFx.sound(p, Sound.ENTITY_VILLAGER_NO, 1f, 1f);
    }

    /** Spawn-side gold nodes (spec: gold-block stops beside barrels) - added by the runtime, the map has almost no gold. */
    static Set<Material> nodeMaterials() { return new HashSet<>(List.of(Material.GOLD_BLOCK, Material.GOLD_ORE, Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE)); }
}
