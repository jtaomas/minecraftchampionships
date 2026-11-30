package com.mcm.games.buildmart;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;

/**
 * The Block Finder (owner's idea, not real MCC): a Compass in hotbar slot 6. Right-click opens a menu with every block
 * your team's three plots still need, each tagged with its department. Click one and, for you only, the nearest shelf
 * block of it glows through the walls, a coloured beam marks its rack, and the action bar gives an arrow, the distance,
 * the department and the shelf level. The compass needle points the same way. It lasts {@link #SECONDS} seconds.
 *
 * Fair by construction: every participant gets the identical item, the target is the shelf block nearest to the player
 * (no team gets a special or closer source), nothing is handed over and nothing can be taken remotely - you still have to
 * walk there and mine it yourself.
 */
final class Locator implements Listener {
    static final int SLOT = 5;                  // hotbar slot 6 (0-3 tools, 4 Shopping Cart, 8 Shopping List)
    static final int SECONDS = 15;
    private static final Color HILITE = Color.fromRGB(255, 235, 0);
    private static final String[] ARROWS = {"⬆", "⬈", "➡", "⬊", "⬇", "⬋", "⬅", "⬉"};

    private final JavaPlugin plugin;
    private final BuildMartGame game;
    final NamespacedKey itemKey;
    private final Map<UUID, Active> active = new HashMap<>();
    private Map<Material, List<Long>> index;          // item -> stock keys, built lazily per mall
    private MallMap indexedFor;

    private static final class Active {
        Material item;
        String name;
        MallMap.Dept dept;                            // null for a service counter outside every hall
        MallMap.Counter counter;                      // set when the item comes from a service counter
        long key = Long.MIN_VALUE;                    // current stock block
        Location target;                              // block centre (or counter)
        Location door;                                // department doorway
        BlockDisplay glow;
        Color colour;
        long until;
    }

    /** Menu holder: slot -> item. */
    private static final class Menu implements InventoryHolder {
        final Map<Integer, Material> slots = new HashMap<>();
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    Locator(JavaPlugin plugin, BuildMartGame game) {
        this.plugin = plugin;
        this.game = game;
        itemKey = new NamespacedKey(plugin, "finder");
    }

    // ------------------------------------------------------------------ item

    ItemStack item() {
        ItemStack it = game.kit(Material.COMPASS, "Block Finder");
        ItemMeta m = it.getItemMeta();
        m.displayName(Component.text("Block Finder", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
        m.lore(List.of(
                line("Right-click: pick a block your team still needs."),
                line("It glows on its shelf for you only (" + SECONDS + " s),"),
                line("and the action bar shows the way.")));
        m.getPersistentDataContainer().set(itemKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    private static Component line(String s) { return Component.text(s, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false); }

    boolean isFinder(ItemStack it) {
        return it != null && it.getType() == Material.COMPASS && it.hasItemMeta()
                && it.getItemMeta().getPersistentDataContainer().has(itemKey, PersistentDataType.BYTE);
    }

    boolean has(Player p) { return active.containsKey(p.getUniqueId()); }

    // ------------------------------------------------------------------ menu

    void openMenu(Player p) {
        BuildMartGame.Team t = game.teamOf(p);
        if (t == null || !game.playing()) { game.actionBar(p, "§cThe Block Finder works once the game has started."); return; }
        Map<Material, Integer> need = game.remaining(t);
        MallMap map = game.map();
        List<Material> list = new ArrayList<>(need.keySet());
        Map<Material, Integer> order = new HashMap<>();
        for (Material m : list) {
            String d = deptName(m);
            int di = 0;
            for (MallMap.Dept dd : map.depts) { if (dd.name().equals(d)) break; di++; }
            order.put(m, di * 1000 + m.ordinal() % 1000);
        }
        list.sort(Comparator.comparingInt(order::get));
        Menu menu = new Menu();
        int rows = Math.max(1, Math.min(6, (Math.min(list.size(), 54) + 8) / 9));
        menu.inv = Bukkit.createInventory(menu, rows * 9, Component.text("Block Finder: click a block", NamedTextColor.DARK_AQUA));
        int slot = 0;
        for (Material m : list) {
            if (slot >= rows * 9) break;
            int left = need.get(m);
            int carry = count(p, m);
            ItemStack it = new ItemStack(m == Material.BARRIER ? Material.STRUCTURE_VOID : m);
            ItemMeta meta = it.getItemMeta();
            meta.displayName(Component.text(Canonical.nice(m), NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    line("§7Department: §6" + deptName(m)),
                    line("§7Your plots still need: §f" + left),
                    line("§7You carry: " + (carry >= left ? "§a" : "§f") + carry),
                    line("§eClick to light it up")));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            it.setItemMeta(meta);
            menu.inv.setItem(slot, it);
            menu.slots.put(slot, m);
            slot++;
        }
        if (list.isEmpty()) {
            ItemStack b = new ItemStack(Material.LIME_STAINED_GLASS_PANE);
            ItemMeta meta = b.getItemMeta();
            meta.displayName(Component.text("Nothing to find: pick a blueprint first", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));
            b.setItemMeta(meta);
            menu.inv.setItem(4, b);
        }
        p.openInventory(menu.inv);
        p.playSound(p.getLocation(), Sound.BLOCK_BARREL_OPEN, 0.5f, 1.4f);
    }

    private static int count(Player p, Material m) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && it.getType() == m) n += it.getAmount();
        return n;
    }

    // ------------------------------------------------------------------ sources

    private void buildIndex() {
        MallMap map = game.map();
        if (index != null && indexedFor == map) return;
        index = new HashMap<>();
        for (var e : map.stock.entrySet())
            index.computeIfAbsent(BuildDef.itemOf(e.getValue()), k -> new ArrayList<>()).add(e.getKey());
        indexedFor = map;
    }

    private MallMap.Counter counterFor(Material m) {
        for (MallMap.Counter c : game.map().counters) if (c.item() == m) return c;
        return null;
    }

    private MallMap.Dept deptAt(double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        for (MallMap.Dept d : game.map().depts) if (d.box().in(bx, bz)) return d;
        return null;
    }

    /** Department that sells this item (for the menu): the hall of its nearest-to-origin stock, or the counter's hall. */
    String deptName(Material m) {
        MallMap.Counter c = counterFor(m);
        if (c != null) {
            MallMap.Dept d = deptAt(c.x() + 0.5, c.z() + 0.5);
            return d == null ? "SERVICE COUNTER" : d.name() + " counter";
        }
        buildIndex();
        List<Long> keys = index.get(m);
        if (keys == null || keys.isEmpty()) return "?";
        long k = keys.get(0);
        MallMap.Dept d = deptAt(kx(k) + 0.5, kz(k) + 0.5);
        return d == null ? "?" : d.name();
    }

    private MallMap.Dept deptOf(Material m) {
        MallMap.Counter c = counterFor(m);
        if (c != null) return deptAt(c.x() + 0.5, c.z() + 0.5);
        buildIndex();
        List<Long> keys = index.get(m);
        if (keys == null || keys.isEmpty()) return null;
        long k = keys.get(0);
        return deptAt(kx(k) + 0.5, kz(k) + 0.5);
    }

    private static int kx(long k) { return (int) (k >> 38); }
    private static int kz(long k) { return (int) ((k << 26) >> 38); }
    private static int ky(long k) { int y = (int) (k & 0xFFF); return y >= 2048 ? y - 4096 : y; }

    /** The present stock block of {@code item} nearest to the player (same rule for everybody). */
    private long nearestStock(Player p, Material item) {
        buildIndex();
        List<Long> keys = index.get(item);
        if (keys == null) return Long.MIN_VALUE;
        Location l = p.getLocation();
        long best = Long.MIN_VALUE;
        double bd = Double.MAX_VALUE;
        World w = game.world();
        for (long k : keys) {
            double dx = kx(k) + 0.5 - l.getX(), dz = kz(k) + 0.5 - l.getZ(), dy = (ky(k) - l.getY()) * 0.5;
            double d = dx * dx + dz * dz + dy * dy;
            if (d >= bd) continue;
            if (w.getBlockAt(kx(k), ky(k), kz(k)).getType().isAir()) continue;     // being regrown right now
            bd = d;
            best = k;
        }
        return best;
    }

    // ------------------------------------------------------------------ select

    void select(Player p, Material item) {
        clear(p);
        if (!game.playing() || game.teamOf(p) == null) return;
        Active a = new Active();
        a.item = item;
        a.name = Canonical.nice(item);
        MallMap.Counter c = counterFor(item);
        if (c != null) {
            a.counter = c;
            a.dept = deptAt(c.x() + 0.5, c.z() + 0.5);
            a.target = new Location(game.world(), c.x() + 0.5, c.y() + 0.5, c.z() + 0.5);
        } else {
            long k = nearestStock(p, item);
            if (k == Long.MIN_VALUE) { game.actionBar(p, "§cNo " + a.name + " on the shelves right now."); return; }
            a.key = k;
            a.target = new Location(game.world(), kx(k) + 0.5, ky(k) + 0.5, kz(k) + 0.5);
            a.dept = deptAt(a.target.getX(), a.target.getZ());
        }
        a.colour = a.dept == null ? Color.WHITE : colourOf(a.dept);
        a.door = a.dept == null ? null : door(a.dept);
        a.until = game.tickNow() + SECONDS * 20L;
        if (c == null) a.glow = spawnGlow(p, a);
        active.put(p.getUniqueId(), a);
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, 1.6f);
        update(p, a);
    }

    private BlockDisplay spawnGlow(Player p, Active a) {
        BlockData bd = game.map().stock.get(a.key);
        if (bd == null) return null;
        Location at = new Location(game.world(), kx(a.key), ky(a.key), kz(a.key));
        BlockDisplay d = game.world().spawn(at, BlockDisplay.class, e -> {
            e.setVisibleByDefault(false);                         // nobody sees it until we show it to this player
            e.setPersistent(false);
            e.addScoreboardTag(BuildMartGame.ENT_TAG);
            e.setBlock(bd);
            e.setGlowing(true);
            e.setGlowColorOverride(HILITE);
            e.setBrightness(new Display.Brightness(15, 15));
            e.setViewRange(2.5f);
            e.setTransformation(new Transformation(new Vector3f(-0.07f, -0.07f, -0.07f), new Quaternionf(),
                    new Vector3f(1.14f, 1.14f, 1.14f), new Quaternionf()));
        });
        p.showEntity(plugin, d);
        return d;
    }

    private Color colourOf(MallMap.Dept d) {
        String n = d.colour().name();
        try {
            DyeColor dc = DyeColor.valueOf(n.substring(0, n.length() - "_CONCRETE".length()));
            Color c = dc.getColor();
            return Color.fromRGB(Math.min(255, c.getRed() + 60), Math.min(255, c.getGreen() + 60), Math.min(255, c.getBlue() + 60));
        } catch (RuntimeException e) { return Color.AQUA; }
    }

    /** Centre of the department doorway, on the floor. */
    private Location door(MallMap.Dept d) {
        MallMap.Box b = d.box();
        World w = game.world();
        return switch (d.entrance()) {
            case 'E' -> new Location(w, b.x2() + 0.5, MallMap.FY + 1, d.doorC() + 0.5);
            case 'W' -> new Location(w, b.x1() + 0.5, MallMap.FY + 1, d.doorC() + 0.5);
            case 'N' -> new Location(w, d.doorC() + 0.5, MallMap.FY + 1, b.z1() + 0.5);
            default -> new Location(w, d.doorC() + 0.5, MallMap.FY + 1, b.z2() + 0.5);
        };
    }

    void clear(Player p) {
        Active a = active.remove(p.getUniqueId());
        if (a != null && a.glow != null && a.glow.isValid()) a.glow.remove();
        if (a != null && p.isOnline()) p.setCompassTarget(p.getWorld().getSpawnLocation());
    }

    void clearAll() {
        for (Active a : active.values()) if (a.glow != null && a.glow.isValid()) a.glow.remove();
        active.clear();
    }

    // ------------------------------------------------------------------ per tick

    void tick(long tick) {
        if (active.isEmpty() || tick % 5 != 0) return;
        for (UUID id : new ArrayList<>(active.keySet())) {
            Player p = Bukkit.getPlayer(id);
            Active a = active.get(id);
            if (p == null || !p.isOnline() || !game.playing() || p.getWorld() != game.world() || a.until <= tick) {
                if (p != null && p.isOnline()) { clear(p); if (game.playing()) game.actionBar(p, "§7Block Finder: done. Right-click the compass for another."); }
                else active.remove(id);
                continue;
            }
            update(p, a);
        }
    }

    private void update(Player p, Active a) {
        World w = game.world();
        // the targeted shelf block was just mined (by anybody): jump to the nearest one that is still there
        if (a.counter == null && w.getBlockAt(kx(a.key), ky(a.key), kz(a.key)).getType().isAir()) {
            long k = nearestStock(p, a.item);
            if (k != Long.MIN_VALUE && k != a.key) {
                a.key = k;
                a.target = new Location(w, kx(k) + 0.5, ky(k) + 0.5, kz(k) + 0.5);
                if (a.glow != null && a.glow.isValid()) a.glow.remove();
                a.glow = spawnGlow(p, a);
            }
        }
        Location pl = p.getLocation();
        boolean inMall = MallMap.inMall(pl.getX(), pl.getZ());
        if (!inMall) {
            game.actionBar(p, "§b⌖ " + a.name + " §7· §6" + (a.dept == null ? "mall" : a.dept.name()) + " §7· §eTake the portal to the mall first");
            return;
        }
        boolean inside = a.dept != null && a.dept.box().in(pl.getBlockX(), pl.getBlockZ());
        Location aim = (!inside && a.door != null) ? a.door : a.target;
        p.setCompassTarget(aim);
        double dx = aim.getX() - pl.getX(), dz = aim.getZ() - pl.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);
        double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
        double rel = targetYaw - pl.getYaw();
        int idx = (int) Math.floorMod(Math.round(-rel / 45.0), 8L);
        String where;
        if (a.counter != null) where = "§7counter";
        else {
            int tier = Math.max(1, Math.min(MallMap.TIERS, (a.target.getBlockY() - (MallMap.FY + 1)) / 3 + 1));
            where = "§7shelf " + tier + "/" + MallMap.TIERS;
        }
        String head = inside || a.door == null ? "" : "§7door ";
        String msg;
        if (inside && dist < 3.5) msg = "§a✔ Right here! §f" + a.name + " §7· " + where;
        else msg = "§b" + ARROWS[idx] + " §f" + a.name + " §7· §6" + (a.dept == null ? "SERVICE" : a.dept.name()) + " §7· " + head
                + "§f" + Math.round(dist) + " m" + (inside ? " §7· " + where : "");
        game.actionBar(p, msg);
        // beam on the rack (and on the doorway while you are outside) - drawn for this player only
        Particle.DustOptions dust = new Particle.DustOptions(a.colour, 1.6f);
        if (inside || a.door == null) beam(p, a.target, dust);
        else beam(p, a.door, dust);
        // bright pulsing outline around the exact block + a dotted trail from you to it
        boolean pulse = (game.tickNow() / 5) % 2 == 0;
        if (a.glow != null && a.glow.isValid()) a.glow.setGlowColorOverride(pulse ? HILITE : Color.WHITE);
        if (a.counter == null && inside) outline(p, a.target, pulse ? HILITE : Color.WHITE);
        trail(p, aim);
        if (a.glow != null && !a.glow.isValid()) a.glow = spawnGlow(p, a);
        if (inside && a.counter == null && dist < 12) {
            p.sendTitle("", "§e▼ §f§l" + a.name + " §e▼", 0, 8, 4);          // refreshed while close, so it is unmistakable
        }
    }

    /** Edges of a cube around the target block (particles, this player only). */
    private void outline(Player p, Location c, Color col) {
        Particle.DustOptions d = new Particle.DustOptions(col, 1.1f);
        double x0 = c.getX() - 0.56, y0 = c.getY() - 0.56, z0 = c.getZ() - 0.56, e = 1.12;
        int n = 5;
        for (int i = 0; i <= n; i++) {
            double t = e * i / n;
            for (int a = 0; a < 2; a++) for (int b = 0; b < 2; b++) {
                double u = a * e, v = b * e;
                p.spawnParticle(Particle.DUST, x0 + t, y0 + u, z0 + v, 1, 0, 0, 0, 0, d);
                p.spawnParticle(Particle.DUST, x0 + u, y0 + t, z0 + v, 1, 0, 0, 0, 0, d);
                p.spawnParticle(Particle.DUST, x0 + u, y0 + v, z0 + t, 1, 0, 0, 0, 0, d);
            }
        }
    }

    /** Dotted line of sparks from just ahead of the player towards the target (up to 16 blocks). */
    private void trail(Player p, Location to) {
        Location eye = p.getLocation().add(0, 0.9, 0);
        double dx = to.getX() - eye.getX(), dy = to.getY() - eye.getY(), dz = to.getZ() - eye.getZ();
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 3) return;
        double ux = dx / len, uy = dy / len, uz = dz / len;
        Particle.DustOptions d = new Particle.DustOptions(HILITE, 1.3f);
        double max = Math.min(len - 0.5, 16);
        for (double t = 2; t < max; t += 1.0)
            p.spawnParticle(Particle.DUST, eye.getX() + ux * t, eye.getY() + uy * t, eye.getZ() + uz * t, 1, 0.02, 0.02, 0.02, 0, d);
    }

    private void beam(Player p, Location at, Particle.DustOptions dust) {
        double base = MallMap.FY + 1.2;
        for (int i = 0; i < 24; i++)
            p.spawnParticle(Particle.DUST, at.getX(), base + i * 0.9, at.getZ(), 1, 0.12, 0.05, 0.12, 0, dust);
        p.spawnParticle(Particle.END_ROD, at.getX(), at.getY() + 0.6, at.getZ(), 3, 0.35, 0.3, 0.35, 0.01);
    }

    // ------------------------------------------------------------------ events

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND || !isFinder(e.getItem())) return;
        Block b = e.getClickedBlock();
        if (b != null && b.getType().isInteractable()) return;                  // gallery buttons, counters, tables keep working
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!game.isParticipant(p)) return;
        openMenu(p);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        Material m = menu.slots.get(e.getRawSlot());
        if (m == null) return;
        p.closeInventory();
        select(p, m);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { clear(e.getPlayer()); }
}
