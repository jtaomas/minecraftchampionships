package com.mcm.games.wizardbattle;

import com.mcm.games.skybattle.SkyModel;
import com.mcm.games.skybattle.loot.Loot;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/** Fills the Sky Battle map's chests from the Sky Battle loot tables (McmSkyBattle's pure-Java {@link Loot}). */
final class SbLoot {
    private final JavaPlugin plugin;
    final NamespacedKey spellKey;
    private final Map<String, Integer> counts = new TreeMap<>();

    SbLoot(JavaPlugin plugin) {
        this.plugin = plugin;
        this.spellKey = new NamespacedKey(plugin, "spell");
    }

    Map<String, Integer> counts() { return counts; }

    /** Roll every chest of the model (mid dealt across its chests, spawn chests identical) and the dungeon reward chests. */
    void fill(World w, int baseY, MapModel m, Random rnd, boolean randomSlots) {
        counts.clear();
        SkyModel sm = m.sky;
        List<Integer> mid = new ArrayList<>();
        for (int i = 0; i < m.chests.size(); i++) if ("mid".equals(m.chests.get(i).variant())) mid.add(i);
        List<List<Loot.Stack>> midDeal = mid.isEmpty() ? List.of() : Loot.dealMid(mid.size(), sm.teams, rnd);
        List<Loot.Stack> spawnRoll = null;
        int missing = 0;
        for (int i = 0; i < m.chests.size(); i++) {
            MapModel.ChestSpot c = m.chests.get(i);
            String table = c.variant();
            List<Loot.Stack> rolled;
            if ("mid".equals(table)) rolled = midDeal.get(mid.indexOf(i));
            else if ("spawn".equals(table)) {
                if (spawnRoll == null) spawnRoll = Loot.roll(Loot.TABLES.get("spawn"), rnd);
                rolled = spawnRoll;
            } else {
                Loot.Table t = Loot.TABLES.get(table);
                if (t == null) { plugin.getLogger().warning("Wizard Battle: no loot table '" + table + "'"); continue; }
                rolled = Loot.roll(t, rnd);
            }
            if (!put(w, c.x(), baseY + c.y(), c.z(), rolled, rnd, randomSlots)) missing++;
            else counts.merge(table, 1, Integer::sum);
        }
        for (SkyModel.Dungeon d : sm.dungeons) {
            Loot.Table t = Loot.TABLES.get(d.rewardTable());
            if (t == null) { plugin.getLogger().warning("Wizard Battle: no loot table '" + d.rewardTable() + "'"); continue; }
            if (!put(w, d.chestX(), baseY + d.chestY(), d.chestZ(), Loot.roll(t, rnd), rnd, randomSlots)) missing++;
            else counts.merge(d.rewardTable(), 1, Integer::sum);
        }
        if (missing > 0) plugin.getLogger().warning("Wizard Battle: " + missing + " registered chest(s) had no chest block");
    }

    private boolean put(World w, int x, int y, int z, List<Loot.Stack> stacks, Random rnd, boolean randomSlots) {
        Block b = w.getBlockAt(x, y, z);
        if (!(b.getState() instanceof Chest ch)) return false;
        Inventory inv = ch.getBlockInventory();
        inv.clear();
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < inv.getSize(); i++) slots.add(i);
        if (randomSlots) Collections.shuffle(slots, rnd);
        int next = 0;
        for (Loot.Stack st : stacks) {
            int left = st.amount();
            ItemStack proto = item(st);
            int max = Math.max(1, proto.getMaxStackSize());
            while (left > 0) {
                ItemStack it = proto.clone();
                it.setAmount(Math.min(max, left));
                left -= it.getAmount();
                if (next < slots.size()) inv.setItem(slots.get(next++), it);
                else inv.addItem(it);
            }
        }
        return true;
    }

    /** One loot stack as an item (amount = the stack's full amount, may exceed the max stack size). */
    ItemStack item(Loot.Stack st) {
        String[] spell = Loot.SPELLS.get(st.id());
        Material mat = Material.matchMaterial(spell != null ? spell[0] : st.id());
        if (mat == null) {
            plugin.getLogger().warning("Wizard Battle: unknown loot item '" + st.id() + "'");
            mat = Material.PAPER;
        }
        ItemStack it = new ItemStack(mat, Math.max(1, st.amount()));
        ItemMeta m = it.getItemMeta();
        if (m == null) return it;
        if (spell != null) {
            int c = spell[1].indexOf(':');
            String name = c > 0 ? spell[1].substring(0, c) : st.id();
            m.displayName(Component.text(name, NamedTextColor.LIGHT_PURPLE).decoration(TextDecoration.ITALIC, false));
            m.lore(List.of(Component.text(c > 0 ? spell[1].substring(c + 1).trim() : spell[1], NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
            m.getPersistentDataContainer().set(spellKey, PersistentDataType.STRING, st.id());
        }
        for (Map.Entry<String, Integer> e : st.enchants().entrySet()) {
            Enchantment en = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(e.getKey()));
            if (en == null) continue;
            if (m instanceof EnchantmentStorageMeta sm) sm.addStoredEnchant(en, e.getValue(), true);
            else m.addEnchant(en, e.getValue(), true);
        }
        if (st.potion() != null && m instanceof PotionMeta pm) {
            try { pm.setBasePotionType(PotionType.valueOf(st.potion().toUpperCase(java.util.Locale.ROOT))); } catch (IllegalArgumentException ignored) { }
        }
        if (st.wear() > 0 && m instanceof Damageable d) {
            int max = mat.getMaxDurability();
            if (max > 0) d.setDamage((int) Math.round(max * st.wear()));
        }
        it.setItemMeta(m);
        return it;
    }
}
