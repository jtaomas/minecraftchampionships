package com.mcm.games.meltdown.mcc15;

import com.mcm.api.McmFx;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Coin crates, capture points, the core stack and the telepickaxe (PLAN 3.4, 3.5, 6.7, 6.8). */
final class Md15Crates {
    /** owner 2026-12-15: a real block the pack retextures as the MCC coin crate (blockstate raw_copper_block, resourcepack/src/
     *  meltdown_hud.py), so mining shows the normal crack stages; raw copper has raw gold's hardness 5. */
    static final Material CRATE = Material.RAW_COPPER_BLOCK;

    record Crate(int x, int y, int z, String group, String zone) {}

    private final Md15Game g;
    /** Per zone: walkable cells a crate may go on, computed once per game. */
    private final Map<String, List<int[]>> candidates = new HashMap<>();
    final Map<Long, Crate> crates = new LinkedHashMap<>();
    /** owner 2026-12-15: the coin-crate model over each crate block (pack players; pack-less see the raw gold block). */
    private final Map<Long, org.bukkit.entity.ItemDisplay> skins = new HashMap<>();
    /** Capture groups still behind their barrier ("CP_N".., "CORE"). */
    final Set<String> locked = new HashSet<>();
    private final Map<String, List<Block>> shells = new HashMap<>();
    final Map<UUID, Integer> mined = new HashMap<>();

    Md15Crates(Md15Game g) { this.g = g; }

    void resetGame() {
        candidates.clear();
        mined.clear();
        resetRound();
    }

    void resetRound() {
        for (org.bukkit.entity.ItemDisplay d : skins.values()) d.remove();
        skins.clear();
        crates.clear();
        locked.clear();
        shells.clear();
    }

    // ================================================================== setup

    /** Once per game, after the run world is ready (it is identical every round thanks to the journal). */
    void computeCandidates() {
        candidates.clear();
        World w = g.world;
        if (!g.layout.crateSpots.isEmpty()) {
            // designed spots (laboratory): keep those that are free in the built world
            for (Map.Entry<String, List<int[]>> e : g.layout.crateSpots.entrySet()) {
                List<int[]> list = new ArrayList<>();
                for (int[] c : e.getValue()) {
                    Block b = w.getBlockAt(c[0], c[1], c[2]);
                    Material m = b.getType();
                    if (m.isAir() || m.name().endsWith("_SLAB") || m == Material.FERN) list.add(c);
                }
                candidates.put(e.getKey(), list);
            }
            return;
        }
        for (Md15Map.ZoneDef zd : g.layout.zones) {
            int zi = g.layout.zones.indexOf(zd);
            Md15Map.Box b = zd.box();
            List<int[]> list = new ArrayList<>();
            for (int x = b.x1(); x <= b.x2(); x++)
                for (int z = b.z1(); z <= b.z2(); z++) {
                    if (excluded(x, z)) continue;
                    Material below = w.getBlockAt(x, b.y1() - 1, z).getType();
                    Material at = w.getBlockAt(x, b.y1(), z).getType();
                    for (int y = b.y1(); y < b.y2(); y++) {
                        Material above = w.getBlockAt(x, y + 1, z).getType();
                        if (at.isAir() && above.isAir() && below.isSolid() && below.isOccluding() && below != CRATE
                                && g.layout.ownerIndex(x, y, z) == zi) list.add(new int[]{x, y, z});
                        below = at;
                        at = above;
                    }
                }
            candidates.put(zd.id(), list);
        }
    }

    /** Not within 3 blocks of a door box, an entrance 5x5, a capture stack or the core case. */
    private boolean excluded(int x, int z) {
        Md15Layout l = g.layout;
        for (Md15Map.DoorDef d : l.doors) if (d.box().distXZ(x, z) <= 3) return true;
        for (Md15Map.Spawn s : l.spawns) if (Math.abs(x - s.x()) <= 5 && Math.abs(z - s.z()) <= 5) return true;
        for (Md15Map.CapturePoint c : l.capturePoints) if (Math.abs(x - c.x()) <= 5 && Math.abs(z - c.z()) <= 5) return true;
        return l.coreCase != null && l.coreCase.distXZ(x, z) <= 3;
    }

    /** Each round: scatter crates, build the capture stacks with their glass barriers and set up the core. */
    void setupRound() {
        resetRound();
        World w = g.world;
        for (Map.Entry<String, Integer> e : g.cratesPerZone.entrySet()) {
            List<int[]> cand = new ArrayList<>(candidates.getOrDefault(e.getKey(), List.of()));
            if (cand.isEmpty()) continue;
            Collections.shuffle(cand, g.rng());
            List<int[]> picked = new ArrayList<>();
            int fails = 0;
            for (int[] c : cand) {
                if (picked.size() >= e.getValue() || fails >= 50) break;
                boolean ok = true;
                for (int[] p : picked) {
                    if (Math.max(Math.abs(p[0] - c[0]), Math.max(Math.abs(p[1] - c[1]), Math.abs(p[2] - c[2]))) < 4) { ok = false; break; }
                }
                if (!ok) { fails++; continue; }
                picked.add(c);
            }
            for (int[] c : picked) place(w, c[0], c[1], c[2], "Z:" + e.getKey(), e.getKey());
        }
        for (Md15Map.CapturePoint cp : g.layout.capturePoints) {
            stack(w, cp);
            List<Block> shell = new ArrayList<>();
            for (int dx = -2; dx <= 2; dx++)
                for (int dz = -2; dz <= 2; dz++)
                    for (int dy = 0; dy <= 2; dy++) {
                        boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                        if (!edge && dy < 2) continue;
                        glass(w, cp.x() + dx, cp.y() + dy, cp.z() + dz, Material.LIME_STAINED_GLASS, shell);
                    }
            shells.put(cp.id(), shell);
            locked.add(cp.id());
        }
        // the core: clear the display case (removes the sculpture), crate stack, light-blue inner shell
        Md15Map.Box in = g.layout.coreInterior;
        if (in != null)
            for (int x = in.x1(); x <= in.x2(); x++)
                for (int y = in.y1(); y <= in.y2(); y++)
                    for (int z = in.z1(); z <= in.z2(); z++) {
                        Block b = w.getBlockAt(x, y, z);
                        if (!b.getType().isAir()) g.journal.set(b, Material.AIR);
                    }
        stack(w, g.layout.coreStack);
        List<Block> shell = new ArrayList<>();
        Md15Map.Box s = g.layout.coreShell;
        for (int x = s.x1(); x <= s.x2(); x++)
            for (int z = s.z1(); z <= s.z2(); z++)
                for (int y = s.y1(); y <= s.y2(); y++) {
                    boolean edge = x == s.x1() || x == s.x2() || z == s.z1() || z == s.z2();
                    if (!edge && y < s.y2()) continue;
                    glass(w, x, y, z, Material.LIGHT_BLUE_STAINED_GLASS, shell);
                }
        shells.put("CORE", shell);
        locked.add("CORE");
    }

    private void stack(World w, Md15Map.CapturePoint cp) {
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                for (int dy = 0; dy <= 1; dy++) place(w, cp.x() + dx, cp.y() + dy, cp.z() + dz, cp.id(), cp.zone());
    }

    private void glass(World w, int x, int y, int z, Material m, List<Block> into) {
        Block b = w.getBlockAt(x, y, z);
        if (!b.getType().isAir()) return;
        g.journal.set(b, m);
        into.add(b);
    }

    private void place(World w, int x, int y, int z, String group, String zone) {
        g.journal.set(w.getBlockAt(x, y, z), CRATE);
        long k = Md15Journal.key(x, y, z);
        crates.put(k, new Crate(x, y, z, group, zone));
        // owner 2026-12-15: gold coin crate (meltdown_refs/coin_crate_1.png, coin_crate_2.png), a hair bigger than the block
        // owner 2026-12-15: no display skin any more (it hid the crack stages); the pack draws the block itself
        org.bukkit.entity.ItemDisplay old = skins.remove(k);
        if (old != null) old.remove();
    }

    private void dropSkin(long k) {
        org.bukkit.entity.ItemDisplay d = skins.remove(k);
        if (d != null) d.remove();
    }

    /** owner 2026-12-15: every second: no crate model may outlive its crate (melts, zone removal, anything missed). */
    void sweepSkins() {
        skins.entrySet().removeIf(e -> {
            Crate c = crates.get(e.getKey());
            boolean keep = c != null && e.getValue().isValid() && g.world != null && g.world.getBlockAt(c.x(), c.y(), c.z()).getType() == CRATE;
            if (!keep) e.getValue().remove();
            return !keep;
        });
    }

    void unlockCapturePoints() {
        for (Md15Map.CapturePoint cp : g.layout.capturePoints) unlock(cp.id());
    }

    void unlockCore() { unlock("CORE"); }

    private void unlock(String group) {
        locked.remove(group);
        List<Block> shell = shells.remove(group);
        if (shell == null) return;
        for (Block b : shell) {
            if (b.getType().name().endsWith("STAINED_GLASS")) g.journal.restore(g.world, b.getX(), b.getY(), b.getZ());
        }
        if (!shell.isEmpty()) g.world.playSound(shell.get(0).getLocation(), Sound.BLOCK_GLASS_BREAK, 1.5f, 1.0f);
    }

    // ================================================================== queries

    Crate crateAt(Block b) {
        if (b.getWorld() != g.world) return null;
        return crates.get(Md15Journal.key(b.getX(), b.getY(), b.getZ()));
    }

    int remaining(String group) {
        int n = 0;
        for (Crate c : crates.values()) if (c.group().equals(group)) n++;
        return n;
    }

    int total() { return crates.size(); }

    void onMelted(int x, int y, int z) { long k = Md15Journal.key(x, y, z); crates.remove(k); dropSkin(k); }

    void removeZone(String zoneId) {
        crates.values().removeIf(c -> c.zone().equals(zoneId));
        sweepSkins();
    }

    // ================================================================== telepickaxe

    ItemStack pickItem() {
        // owner 2026-12-15: Efficiency II (diamond 8 -> 13 mining speed), so a crate takes ~0.9 s instead of 1.5 s
        org.bukkit.inventory.ItemStack it = g.tagged(Material.DIAMOND_PICKAXE, "pick", "§6Telepickaxe", "§7Mine coin crates for your team.");
        it.addUnsafeEnchantment(org.bukkit.enchantments.Enchantment.EFFICIENCY, 2);
        return it;
    }

    ItemStack callItem() {
        return g.tagged(Material.STONE_PICKAXE, "pick_call", "§7Telepickaxe §8(right-click to call)",
                "§7One per team. Right-click to call it to you.");
    }

    /** Hotbar slot 2 for a player: the real pickaxe for the holder, the call item for everyone else. */
    ItemStack slotItem(UUID id) {
        Md15Teams.Side s = g.teams.side(id);
        return s != null && id.equals(s.pickHolder) ? pickItem() : callItem();
    }

    void fixPickSlot(Player p) {
        stripPicks(p, false);
        p.getInventory().setItem(2, slotItem(p.getUniqueId()));
    }

    /** Removes every real telepickaxe from a player (inventory, offhand, armor, cursor). With keepOne the first one stays. */
    int stripPicks(Player p, boolean keepOne) {
        int removed = 0;
        boolean kept = !keepOne;
        PlayerInventory inv = p.getInventory();
        ItemStack[] all = inv.getContents();
        for (int i = 0; i < all.length; i++) {
            if (!"pick".equals(g.itemId(all[i]))) continue;
            if (!kept) { kept = true; continue; }
            inv.setItem(i, null);
            removed++;
        }
        if ("pick".equals(g.itemId(p.getItemOnCursor()))) { p.setItemOnCursor(null); removed++; }
        return removed;
    }

    /** Removes telepickaxes from a frozen player's saved inventory. */
    private void stripPicks(ItemStack[] saved) {
        for (int i = 0; i < saved.length; i++) if ("pick".equals(g.itemId(saved[i]))) saved[i] = null;
    }

    /** Once a second: only the team's holder may carry a telepickaxe, and only one of them. */
    void enforceSingle() {
        for (UUID id : new ArrayList<>(g.teams.alive)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline() || g.combat.isFrozen(id)) continue;
            Md15Teams.Side s = g.teams.side(id);
            stripPicks(p, s != null && id.equals(s.pickHolder));
        }
        for (Map.Entry<UUID, Md15Combat.Frozen> e : g.combat.frozen.entrySet()) {
            Md15Teams.Side s = g.teams.side(e.getKey());
            if (s == null || !e.getKey().equals(s.pickHolder)) stripPicks(e.getValue().saved);
        }
    }

    void releasePick(UUID id) {
        Md15Teams.Side s = g.teams.side(id);
        if (s != null && id.equals(s.pickHolder)) {
            s.pickHolder = null;
            s.pickCooldownUntil = 0;
        }
    }

    /** Right-click with the call item. */
    void onCall(Player p) {
        UUID id = p.getUniqueId();
        if (!g.live() || !g.teams.alive.contains(id) || g.combat.isFrozen(id)) return;
        Md15Teams.Side s = g.teams.side(id);
        if (s == null) return;
        if (id.equals(s.pickHolder)) { p.sendMessage("§7You have your team's telepickaxe."); return; }
        UUID old = s.pickHolder;
        long now = System.currentTimeMillis();
        boolean holderActive = old != null && g.teams.alive.contains(old) && !g.combat.isFrozen(old) && Bukkit.getPlayer(old) != null;
        if (holderActive && now < s.pickCooldownUntil) {
            McmFx.actionBar(p, "§cTelepickaxe cooldown: " + (int) Math.ceil((s.pickCooldownUntil - now) / 1000.0) + "s");
            return;
        }
        if (old != null) {
            Player op = Bukkit.getPlayer(old);
            Md15Combat.Frozen fz = g.combat.frozen.get(old);
            if (fz != null) { stripPicks(fz.saved); fz.saved[2] = callItem(); }
            else if (op != null) { stripPicks(op, false); op.getInventory().setItem(2, callItem()); }
            if (op != null) op.playSound(op.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.4f);
        }
        s.pickHolder = id;
        s.pickCooldownUntil = now + g.pickCooldownSeconds * 1000L;
        stripPicks(p, false);
        p.getInventory().setItem(2, pickItem());
        p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.2f);
        String msg = old == null ? "§e[▶] " + g.teams.coloredName(id) + " §fhas claimed your team's telepickaxe."
                : "§e[▶] " + g.teams.coloredName(id) + " §ftook the telepickaxe.";
        for (UUID m : s.members) {
            Player mp = Bukkit.getPlayer(m);
            if (mp != null) mp.sendMessage(msg);
        }
    }

    /** BlockDamageEvent on a crate: the holder mines it at normal speed (telepickaxe.mine-seconds, set on the player's
     *  block-break-speed attribute in giveKit); returns false if the block is no crate. */
    boolean onDamage(BlockDamageEvent e) {
        Crate c = crateAt(e.getBlock());
        if (c == null) return false;
        Player p = e.getPlayer();
        if (!mayMine(p, c, true)) { e.setCancelled(true); return true; }
        e.setInstaBreak(false);
        return true;
    }

    private boolean mayMine(Player p, Crate c, boolean tell) {
        UUID id = p.getUniqueId();
        if (!g.live() || !g.teams.alive.contains(id) || g.combat.isFrozen(id)) return false;
        Md15Teams.Side s = g.teams.side(id);
        if (s == null || !id.equals(s.pickHolder) || !"pick".equals(g.itemId(p.getInventory().getItemInMainHand()))) {
            if (tell) McmFx.actionBar(p, "§7Only your team's §6Telepickaxe §7can mine coin crates.");
            return false;
        }
        if (locked.contains(c.group())) {
            if (tell) McmFx.actionBar(p, "§cThese capture crates are still locked.");
            return false;
        }
        return true;
    }

    /** BlockBreakEvent (always cancelled by the listener): mines the crate and pays the team pool. */
    void onBreak(BlockBreakEvent e) {
        Crate c = crateAt(e.getBlock());
        Player p = e.getPlayer();
        if (c == null || !mayMine(p, c, false)) return;
        Block b = e.getBlock();
        crates.remove(Md15Journal.key(c.x(), c.y(), c.z()));
        dropSkin(Md15Journal.key(c.x(), c.y(), c.z()));
        g.journal.set(b, Material.AIR);
        mined.merge(p.getUniqueId(), 1, Integer::sum);
        Md15Teams.Side s = g.teams.side(p.getUniqueId());
        // owner 2026-12-15: MCC pays the crate to every member of the team, not only those online
        List<UUID> online = new ArrayList<>(s.members);
        if (online.isEmpty()) online.add(p.getUniqueId());
        double each = g.ctx.teamShare(g.crateCoins(), online.size());
        if (each > 0) for (UUID m : online) g.ctx.addCoins(m, each, "Coin crate");
        if (!McmFx.packSound(p, "mcc.meltdown.coin_crate", 1f, 1f)) p.playSound(b.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
        g.world.spawnParticle(Particle.WAX_OFF, b.getLocation().add(0.5, 0.5, 0.5), 15, 0.4, 0.4, 0.4, 0.1);
        g.checkRoundEnd();
    }
}
