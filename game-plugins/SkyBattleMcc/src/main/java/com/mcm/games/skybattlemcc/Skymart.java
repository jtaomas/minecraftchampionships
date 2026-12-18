package com.mcm.games.skybattlemcc;

import com.mcm.api.McmFx;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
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
import org.bukkit.inventory.ItemFlag;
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
 * Gold and diamonds are one pool per team (hats stay personal); upgrades apply to the whole team and persist for the round
 * (also for dead teammates, who can shop). Prices and ore values: game-plugins/SkyBattleMcc/SKYMART_PRICES.md.
 */
final class Skymart {
    static final int SWORD = 0, CHEST = 1, LEGS = 2, BOOTS = 3, PICK = 4;
    private static final String[] SLOT_NAME = {"Sword", "Chestplate", "Leggings", "Boots", "Pickaxe"};
    private static final int[][] PRICE = {
            {40, 80, 160, 300},       // golden, stone, iron, diamond sword
            {30, 60, 120, 240},       // leather, chainmail, iron, diamond chestplate
            {30, 60, 120, 240},       // leather, chainmail, iron, diamond leggings (owner 2026-12-15: wiki + ref 06, no starter pants)
            {30, 60, 120},            // chainmail FF I, iron FF II, diamond FF III
            {50, 100}};               // diamond Eff III, golden Eff X
    // owner 2026-12-15: MCC's item names (refs 06/07, chat "purchased Leather Tunic for 30 Gold!"); enchantments show on the item
    private static final String[][] TIER_NAME = {
            {"Wooden Sword", "Golden Sword", "Stone Sword", "Iron Sword", "Diamond Sword"},
            {"No Chestplate", "Leather Tunic", "Chainmail Chestplate", "Iron Chestplate", "Diamond Chestplate"},
            {"No Leggings", "Leather Pants", "Chainmail Leggings", "Iron Leggings", "Diamond Leggings"},
            {"Leather Boots", "Chainmail Boots", "Iron Boots", "Diamond Boots"},
            {"Iron Pickaxe", "Diamond Pickaxe", "Golden Pickaxe"}};
    private static final String[] HATS = {"Archer's Hood", "Foam Helmet", "Sharp Helmet"};
    private static final String[] HAT_DESC = {"+1 arrow every 6 s (max 5)", "+2 hearts while worn", "Sharpness I on your sword"};

    private final MccSkyBattleGame game;
    private final NamespacedKey toolKey, hatKey;
    private final Map<String, int[]> tiers = new HashMap<>();
    // owner 2026-12-09 (MCC accuracy): gold is one pool per team (two teammates mining 30 each = 60 team gold, spendable by
    // anyone on the team). owner 2026-12-18: diamonds are personal (see below).
    private final Map<String, int[]> teamGold = new HashMap<>();     // side -> {gold}
    // owner 2026-12-18: diamonds are personal again (gold stays a team pool)
    private final Map<UUID, int[]> diamonds = new HashMap<>();       // player -> {diamonds}
    private final Map<UUID, Integer> hat = new HashMap<>();    // 0..2 once bought this round
    private final Map<UUID, Integer> arrowClock = new HashMap<>();
    private int tickCount;

    /** owner 2026-12-15: the Item Shop button in the inventory's crafting area. */
    final ShopButton button;

    Skymart(MccSkyBattleGame game) {
        this.game = game;
        this.toolKey = new NamespacedKey(game.plugin, "skymart_item");
        this.hatKey = new NamespacedKey(game.plugin, "skymart_hat");
        this.button = new ShopButton(game.plugin);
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

    /** Adds to the player's team gold and diamond pools (admin /sbm give, nodes, kills). */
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
        if (t == 0) return null;   // owner 2026-12-15: MCC starts without leggings (Leather Pants cost 30, wiki + ref 06)
        return armour(new Material[]{null, Material.LEATHER_LEGGINGS, Material.CHAINMAIL_LEGGINGS, Material.IRON_LEGGINGS, Material.DIAMOND_LEGGINGS}[t], p, null, 0);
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
        // owner 2026-12-15: no shop item in the hotbar any more: the Item Shop button sits in the inventory's crafting area
        if (game.settings.skymart) button.place(p);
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
        // owner 2026-12-15: MCC's "[+25 gold]" popup in the centre (ref 02) instead of the action bar; counters update
        SkyHud.popup(p, gold > 0 ? gold : dia, gold <= 0);
        pushHud(p.getUniqueId());
        return true;
    }

    void onKill(UUID killer) {
        if (game.settings.diamondPerKill <= 0) return;
        add(killer, 0, game.settings.diamondPerKill);
        Player p = Bukkit.getPlayer(killer);
        if (p != null) SkyHud.popup(p, game.settings.diamondPerKill, true);
        pushHud(killer);
    }

    // ------------------------------------------------------------------ HUD counters (ref 01)

    /** Gold is per team: refresh the counters of everyone on this player's side. */
    void pushHud(UUID u) {
        String side = game.sideOf.get(u);
        List<UUID> members = side == null ? List.of(u) : game.sideMembers.getOrDefault(side, List.of(u));
        for (UUID m : members) {
            Player mp = Bukkit.getPlayer(m);
            if (mp == null) continue;
            int[] w = walletOf(m);
            SkyHud.pushStatus(game.ctx, mp, w[0], w[1]);
        }
    }

    /** Every participant's counters (round start and once a second; the core only resends a changed bar). */
    void pushHudAll() {
        if (game.ctx == null) return;
        for (Player p : game.ctx.participants()) {
            if (game.sideOf.get(p.getUniqueId()) == null) continue;
            int[] w = walletOf(p.getUniqueId());
            SkyHud.pushStatus(game.ctx, p, w[0], w[1]);
        }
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
        pushHudAll();
        for (UUID u : new ArrayList<>(game.alive)) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            // owner 2026-12-15: keep the Item Shop button in the grid; strip any copy that escaped it
            if (game.settings.skymart) { button.sweep(p); button.place(p); }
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
    // owner 2026-12-15: MCC's SKYMART menu (refs 05-07): a 9x5 menu whose background is one pack glyph (the title,
    // resourcepack/src/skybattle_hud.py): red upgrade column (the next tier of each item), HATS box, ITEMS box. Slots
    // must match the generator (SK_UPGRADES / SK_HATS / SK_ITEMS). Tooltips: name, "Cost: have/price <icon>" and
    // "Left-Click to Buy"; hats keep a short description. owner 2026-12-15: upgrades also say what they do, in MCC's
    // words (refs 06/07): "Upgrades your Golden Sword into a Stone Sword." / "Buy a Leather Pants for your whole team."

    private static final int[] UPGRADE_SLOTS = {2, 11, 20, 29, 38};   // sword, chestplate, leggings, boots, pickaxe
    private static final int[] HAT_SLOTS = {14, 15, 16};
    private static final int BOW_SLOT = 31, ROD_SLOT = 32, CROSSBOW_SLOT = 33, ARROW_SLOT = 34;
    private static final int BOW_PRICE = 30, ROD_PRICE = 40, CROSSBOW_PRICE = 60, HAT_PRICE = 2;
    private static final int ARROW_BUNDLE = 8, ARROW_PRICE = 15;

    private static final class Holder implements InventoryHolder {
        @Override public Inventory getInventory() { return null; }
    }

    boolean isShop(Inventory inv) { return inv != null && inv.getHolder() instanceof Holder; }

    void open(Player p) {
        if (!game.settings.skymart || !game.active()) return;
        Inventory inv = Bukkit.createInventory(new Holder(), 45, SkyHud.skymartTitle(p));
        render(p, inv);
        p.openInventory(inv);
        McmFx.sound(p, Sound.UI_BUTTON_CLICK, 0.6f, 1.4f);
    }

    private static final TextColor YELLOW = TextColor.color(0xFFE24A), COST_GREY = TextColor.color(0xAAAAAA);

    /** "Cost: 240/60 <gold>" (have in green when enough, red when not; ref 06/07). */
    private static Component costLine(Player p, int have, int price, boolean diamonds) {
        return SkyHud.plain("Cost: ", COST_GREY)
                .append(Component.text(String.valueOf(have), have >= price ? NamedTextColor.GREEN : NamedTextColor.RED))
                .append(Component.text("/" + price + " ", NamedTextColor.WHITE))
                .append(diamonds ? SkyHud.diamondIcon(p) : SkyHud.goldIcon(p));
    }

    /** True for a tier that is "no item" (the starter chestplate / leggings slot is empty). */
    private static boolean none(int s, int tier) { return tier == 0 && (s == CHEST || s == LEGS); }

    /**
     * MCC's upgrade sentence (refs 06/07) on one line: yellow text, item names in white. "Upgraded" / "Bought" for the
     * purchase feedback in chat (the tooltip uses {@link #upgradeTooltip}).
     */
    private static Component upgradeLine(int s, int cur, boolean done) {
        Component next = Component.text(TIER_NAME[s][cur + 1], NamedTextColor.WHITE);
        if (none(s, cur)) {
            return SkyHud.plain(done ? "Bought a " : "Buy a ", YELLOW).append(next)
                    .append(Component.text(" for your whole team.", YELLOW));
        }
        return SkyHud.plain(done ? "Upgraded your " : "Upgrades your ", YELLOW)
                .append(Component.text(TIER_NAME[s][cur], NamedTextColor.WHITE))
                .append(Component.text(" into a ", YELLOW)).append(next).append(Component.text(".", YELLOW));
    }

    /** The tooltip version, wrapped where MCC wraps it (refs 06/07): "...into a" / "Stone Sword.", "...whole" / "team.". */
    private static List<Component> upgradeTooltip(int s, int cur) {
        Component next = SkyHud.plain(TIER_NAME[s][cur + 1], NamedTextColor.WHITE);
        if (none(s, cur)) {
            return List.of(SkyHud.plain("Buy a ", YELLOW).append(next.color(NamedTextColor.WHITE))
                            .append(Component.text(" for your whole", YELLOW)),
                    SkyHud.plain("team.", YELLOW));
        }
        return List.of(SkyHud.plain("Upgrades your ", YELLOW)
                        .append(Component.text(TIER_NAME[s][cur], NamedTextColor.WHITE)).append(Component.text(" into a", YELLOW)),
                next.append(Component.text(".", YELLOW)));
    }

    private static Component buyLine() {
        return SkyHud.plain("> ", NamedTextColor.GRAY).append(Component.text("Left-Click to Buy", YELLOW));
    }

    /** A shop entry: the real item look, our name, no attribute lines. */
    private ItemStack entry(ItemStack base, String name, List<Component> lore) {
        ItemMeta im = base.getItemMeta();
        im.displayName(SkyHud.plain(name, NamedTextColor.WHITE));
        im.lore(lore);
        im.setAttributeModifiers(com.google.common.collect.ArrayListMultimap.create());
        im.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_DYE);
        base.setItemMeta(im);
        return base;
    }

    /** The item of one upgrade slot at one tier (as the team would get it). */
    private ItemStack tierItem(Player p, int s, int tier) {
        Material m = switch (s) {
            case SWORD -> new Material[]{Material.WOODEN_SWORD, Material.GOLDEN_SWORD, Material.STONE_SWORD, Material.IRON_SWORD, Material.DIAMOND_SWORD}[tier];
            case CHEST -> new Material[]{Material.LEATHER_CHESTPLATE, Material.LEATHER_CHESTPLATE, Material.CHAINMAIL_CHESTPLATE, Material.IRON_CHESTPLATE, Material.DIAMOND_CHESTPLATE}[tier];
            case LEGS -> new Material[]{Material.LEATHER_LEGGINGS, Material.LEATHER_LEGGINGS, Material.CHAINMAIL_LEGGINGS, Material.IRON_LEGGINGS, Material.DIAMOND_LEGGINGS}[tier];
            case BOOTS -> new Material[]{Material.LEATHER_BOOTS, Material.CHAINMAIL_BOOTS, Material.IRON_BOOTS, Material.DIAMOND_BOOTS}[tier];
            default -> new Material[]{Material.IRON_PICKAXE, Material.DIAMOND_PICKAXE, Material.GOLDEN_PICKAXE}[tier];
        };
        Enchantment en = null;
        int lvl = 0;
        if (s == BOOTS && tier > 0) { en = Enchantment.FEATHER_FALLING; lvl = tier; }
        if (s == PICK) { en = Enchantment.EFFICIENCY; lvl = tier == 2 ? 10 : 3; }
        return s == SWORD || s == PICK ? tool(m, p, en, lvl) : armour(m, p, en, lvl);
    }

    private void render(Player p, Inventory inv) {
        inv.clear();
        int[] t = tiersOf(p.getUniqueId());
        int[] w = walletOf(p.getUniqueId());
        for (int s = 0; s < 5; s++) {
            int cur = t[s];
            boolean max = cur >= PRICE[s].length;
            if (max) {
                inv.setItem(UPGRADE_SLOTS[s], entry(tierItem(p, s, cur), TIER_NAME[s][cur],
                        List.of(SkyHud.plain("Fully upgraded!", NamedTextColor.GREEN))));
            } else {
                inv.setItem(UPGRADE_SLOTS[s], entry(tierItem(p, s, cur + 1), TIER_NAME[s][cur + 1],
                        List.of(upgradeTooltip(s, cur).get(0), upgradeTooltip(s, cur).get(1), Component.empty(),
                                costLine(p, w[0], PRICE[s][cur], false), Component.empty(), buyLine())));
            }
        }
        inv.setItem(ROD_SLOT, entry(new ItemStack(Material.FISHING_ROD), "Fishing Rod",
                List.of(costLine(p, w[0], ROD_PRICE, false), Component.empty(), buyLine())));
        inv.setItem(BOW_SLOT, entry(new ItemStack(Material.BOW), "Bow",
                List.of(costLine(p, w[0], BOW_PRICE, false), Component.empty(), buyLine())));
        ItemStack xb = new ItemStack(Material.CROSSBOW);
        { ItemMeta im = xb.getItemMeta(); im.addEnchant(Enchantment.QUICK_CHARGE, 1, true); xb.setItemMeta(im); }
        inv.setItem(CROSSBOW_SLOT, entry(xb, "Crossbow",
                List.of(costLine(p, w[0], CROSSBOW_PRICE, false), Component.empty(), buyLine())));
        // owner 2026-12-11: arrows were only obtainable from the Archer's Hood - now a bundle in the shop (half a bow)
        inv.setItem(ARROW_SLOT, entry(new ItemStack(Material.ARROW, ARROW_BUNDLE), ARROW_BUNDLE + " Arrows",
                List.of(costLine(p, w[0], ARROW_PRICE, false), Component.empty(), buyLine())));
        Material[] hm = {Material.LEATHER_HELMET, Material.GOLDEN_HELMET, Material.IRON_HELMET};
        int bought = hat.getOrDefault(p.getUniqueId(), -1);
        for (int h = 0; h < 3; h++) {
            ItemStack it = new ItemStack(hm[h]);
            if (it.getItemMeta() instanceof LeatherArmorMeta lm) { lm.setColor(McmFx.colorOf(game.colourOfPlayer(p.getUniqueId()))); it.setItemMeta(lm); }
            List<Component> lore = new ArrayList<>();
            lore.add(SkyHud.plain(HAT_DESC[h], NamedTextColor.GRAY));
            lore.add(Component.empty());
            if (bought >= 0) lore.add(SkyHud.plain(bought == h ? "You are wearing this hat." : "One hat per round.", bought == h ? NamedTextColor.GREEN : NamedTextColor.RED));
            else { lore.add(costLine(p, w[1], HAT_PRICE, true)); lore.add(Component.empty()); lore.add(buyLine()); }
            inv.setItem(HAT_SLOTS[h], entry(it, HATS[h], lore));
        }
    }

    void click(Player p, int slot, Inventory inv) {
        if (!game.active()) return;
        UUID u = p.getUniqueId();
        int[] g = goldOf(u), d = diamondsOf(u);
        int[] w = {g[0], d[0]};
        int up = -1;
        for (int i = 0; i < UPGRADE_SLOTS.length; i++) if (UPGRADE_SLOTS[i] == slot) up = i;
        int hatIdx = -1;
        for (int i = 0; i < HAT_SLOTS.length; i++) if (HAT_SLOTS[i] == slot) hatIdx = i;
        if (up >= 0) {
            int s = up;
            int[] t = tiersOf(u);
            int cur = t[s];
            if (cur >= PRICE[s].length) { deny(p, "Already maxed."); return; }
            int price = PRICE[s][cur];
            if (w[0] < price) { deny(p, "Not enough team gold (" + price + " needed)."); return; }
            g[0] -= price;
            t[s] = cur + 1;
            String side = game.sideOf.get(u);
            for (UUID m : game.sideMembers.getOrDefault(side, List.of(u))) {
                Player mp = Bukkit.getPlayer(m);
                if (mp != null && game.alive.contains(m)) refresh(mp, s);
            }
            purchased(p, TIER_NAME[s][cur + 1], price, false);
            // owner 2026-12-15: say what the upgrade did, in MCC's words (refs 06/07), to the whole team
            Component did = Component.text("[▶] ", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
                    .append(upgradeLine(s, cur, true));
            for (UUID m : side == null ? List.of(u) : game.sideMembers.getOrDefault(side, List.of(u))) {
                Player mp = Bukkit.getPlayer(m);
                if (mp != null) mp.sendMessage(did);
            }
        } else if (slot == ARROW_SLOT) {
            if (w[0] < ARROW_PRICE) { deny(p, "Not enough team gold (" + ARROW_PRICE + " needed)."); return; }
            g[0] -= ARROW_PRICE;
            giveOrDrop(p, new ItemStack(Material.ARROW, ARROW_BUNDLE));
            purchased(p, ARROW_BUNDLE + " Arrows", ARROW_PRICE, false);
        } else if (slot == ROD_SLOT || slot == BOW_SLOT || slot == CROSSBOW_SLOT) {
            int price = slot == ROD_SLOT ? ROD_PRICE : slot == BOW_SLOT ? BOW_PRICE : CROSSBOW_PRICE;
            if (w[0] < price) { deny(p, "Not enough team gold (" + price + " needed)."); return; }
            g[0] -= price;
            ItemStack it = slot == ROD_SLOT ? new ItemStack(Material.FISHING_ROD) : slot == BOW_SLOT ? new ItemStack(Material.BOW) : new ItemStack(Material.CROSSBOW);
            if (slot == CROSSBOW_SLOT) { ItemMeta im = it.getItemMeta(); im.addEnchant(Enchantment.QUICK_CHARGE, 1, true); it.setItemMeta(im); }
            giveOrDrop(p, it);
            purchased(p, slot == ROD_SLOT ? "Fishing Rod" : slot == BOW_SLOT ? "Bow" : "Crossbow", price, false);
        } else if (hatIdx >= 0) {
            int h = hatIdx;
            if (hat.containsKey(u)) { deny(p, "One hat per round."); return; }
            if (w[1] < HAT_PRICE) { deny(p, "Not enough diamonds (" + HAT_PRICE + " needed)."); return; }
            if (!game.alive.contains(u)) { deny(p, "Hats are for living players."); return; }
            d[0] -= HAT_PRICE;
            hat.put(u, h);
            wearHat(p, h);
            purchased(p, HATS[h], HAT_PRICE, true);
        } else return;
        render(p, inv);
    }

    /**
     * owner 2026-12-15 (ref 08): "Feinberg purchased Chainmail Leggings for 60 Gold!" to the whole team, the "[-60 gold]"
     * popup for the buyer, counters refreshed for the team.
     */
    private void purchased(Player buyer, String item, int price, boolean diamonds) {
        UUID u = buyer.getUniqueId();
        String side = game.sideOf.get(u);
        String line = "§e[▶] " + game.colourOfPlayer(u) + buyer.getName() + ChatColor.AQUA + " purchased " + ChatColor.WHITE + item
                + ChatColor.AQUA + " for " + ChatColor.WHITE + price + (diamonds ? " Diamond" + (price == 1 ? "" : "s") : " Gold") + ChatColor.AQUA + "!";
        for (UUID m : side == null ? List.of(u) : game.sideMembers.getOrDefault(side, List.of(u))) {
            Player mp = Bukkit.getPlayer(m);
            if (mp != null) mp.sendMessage(line);
        }
        SkyHud.popup(buyer, -price, diamonds);
        if (!McmFx.packSound(buyer, "mcc.ui.purchase", 0.8f, 1f)) McmFx.sound(buyer, Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
        pushHud(u);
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

    /** Blocks that pay currency when mined ({@link #onBreak}; MCC wiki: gold ore 5, raw gold 10, gold block 25; diamond ore 1, block 9). */
    static Set<Material> nodeMaterials() {
        return new HashSet<>(List.of(Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE, Material.NETHER_GOLD_ORE, Material.RAW_GOLD_BLOCK,
                Material.GOLD_BLOCK, Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE, Material.DIAMOND_BLOCK));
    }
}
