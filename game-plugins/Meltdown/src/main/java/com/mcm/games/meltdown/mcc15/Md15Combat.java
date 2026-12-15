package com.mcm.games.meltdown.mcc15;

import com.mcm.api.McmCoins;
import com.mcm.api.McmFx;
import com.mcm.api.McmGameContext;
import com.mcm.api.McmSpectator;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Campfire;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.UUID;

/** Freezing, heaters, thawing, eliminations and team wipes (PLAN 6.4 - 6.6). */
final class Md15Combat {
    static final String FX_TAG = "md15_fx";

    static final class Frozen {
        final UUID shooter;
        final ItemStack[] saved;
        Display ice;
        double heat;
        boolean heating;
        /** Coins the shooter was paid for this freeze before the core's ELO-cap cut (base x team boost), taken back exactly on thaw. */
        double paid;
        Frozen(UUID shooter, ItemStack[] saved) { this.shooter = shooter; this.saved = saved; }
    }

    static final class Heater {
        final Block block;
        final String side;
        final UUID owner;
        final int expiresAt;
        TextDisplay label;
        org.bukkit.entity.ItemDisplay model;
        Heater(Block block, String side, UUID owner, int expiresAt) { this.block = block; this.side = side; this.owner = owner; this.expiresAt = expiresAt; }
    }

    /** Hitbox block under the heater model. */
    static final Material HEATER_BLOCK = Material.BARRIER;

    enum Why { LAVA, QUIT, SHATTER, GONE, DOOR, MOVED }   // owner 2026-12-15: MOVED = an admin moved him to a team not in this round

    private final Md15Game g;
    final Map<UUID, Frozen> frozen = new HashMap<>();
    final Map<Long, Heater> heaters = new LinkedHashMap<>();
    final Map<UUID, Heater> heaterOf = new HashMap<>();
    /** Player -> round clock when the heater item comes back. */
    final Map<UUID, Integer> heaterReturnAt = new HashMap<>();
    final Map<UUID, Integer> freezes = new HashMap<>();
    // results-page stats (cumulative over the game; Md15Game snapshots them per round)
    final Map<UUID, Integer> frozenCount = new HashMap<>();
    final Map<UUID, Integer> thawsDone = new HashMap<>();
    final Map<UUID, Integer> heatersPlaced = new HashMap<>();
    /** Round clock at which a player went out this round (absent = still alive). */
    final Map<UUID, Integer> diedAt = new HashMap<>();
    /** owner 2026-12-15: players this player froze who were then eliminated this round (round chat summary "Eliminated N"). */
    final Map<UUID, Integer> roundElims = new HashMap<>();

    /** Side wipes collected during a batch so sides wiped in the same tick tie. */
    private final List<Md15Teams.Side> pendingWipes = new ArrayList<>();
    private int batchDepth;

    Md15Combat(Md15Game g) { this.g = g; }

    void resetRound() {
        for (UUID id : new ArrayList<>(frozen.keySet())) clearFrozenVisual(id);
        frozen.clear();
        for (Heater h : new ArrayList<>(heaters.values())) { if (h.label != null) h.label.remove(); if (h.model != null) h.model.remove(); }
        heaters.clear();
        heaterOf.clear();
        heaterReturnAt.clear();
        diedAt.clear();
        roundElims.clear();
        pendingWipes.clear();
        batchDepth = 0;
    }

    void resetGame() {
        resetRound();
        freezes.clear();
        frozenCount.clear();
        thawsDone.clear();
        heatersPlaced.clear();
    }

    boolean isFrozen(UUID id) { return frozen.containsKey(id); }

    // ================================================================== freeze

    void freeze(Player v, Player s) {
        if (!g.live()) return;
        UUID vid = v.getUniqueId(), sid = s.getUniqueId();
        Md15Teams t = g.teams;
        if (vid.equals(sid) || !t.alive.contains(vid) || !t.alive.contains(sid)) return;
        if (frozen.containsKey(vid) || frozen.containsKey(sid)) return;
        if (t.sameSide(vid, sid)) return;                       // teammates: nothing (the core also blocks friendly fire)
        Md15Teams.Side side = t.side(vid);
        if (side == null) return;

        PlayerInventory inv = v.getInventory();
        ItemStack[] saved = inv.getStorageContents();
        for (int i = 0; i < saved.length; i++) if (saved[i] != null) saved[i] = saved[i].clone();
        Frozen fz = new Frozen(sid, saved);
        frozen.put(vid, fz);
        ItemStack ice = g.tagged(Material.BLUE_ICE, "frozen", "§b❄ Frozen");
        for (int i = 0; i < 9; i++) inv.setItem(i, ice.clone());
        v.setGlowing(true);
        v.setFreezeTicks(v.getMaxFreezeTicks());
        v.setVelocity(new org.bukkit.util.Vector(0, Math.min(0, v.getVelocity().getY()), 0));
        fz.ice = spawnIce(v.getLocation());
        frozenTitle(v);
        if (!g.packSound(v, "md.meltdown_frozen")) v.playSound(v.getLocation(), Sound.BLOCK_GLASS_BREAK, 1f, 1.5f);
        // FX audit 2026-12-15: everyone nearby hears the arrow freeze land (pack: positional mono hit; others: glass)
        g.worldSound(v.getLocation(), "md.freeze_hit_3d", Sound.BLOCK_GLASS_PLACE, 0.8f, 1.4f, 24);
        g.world.spawnParticle(Particle.SNOWFLAKE, v.getLocation().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.05);
        freezes.merge(sid, 1, Integer::sum);
        frozenCount.merge(vid, 1, Integer::sum);
        try { g.ctx.hudDeath(vid); } catch (NoSuchMethodError | AbstractMethodError ignored) { }   // owner 2026-12-15: core HUD deaths
        try { g.ctx.hudPlayerOut(vid, true); } catch (NoSuchMethodError | AbstractMethodError ignored) { }   // owner 2026-12-16: skull in the team row
        String vn = t.names.getOrDefault(vid, v.getName());
        if (g.freezeCoins() != 0) {
            // owner 2026-12-15: a thaw must cancel the freeze exactly. The core boosts gains by the team factor (short team /
            // admin boost) but not losses, so remember the boosted amount and take that back (the ELO cut applies to both).
            double f;
            try { f = g.ctx.teamCoinFactor(sid); } catch (NoSuchMethodError | AbstractMethodError e) { f = 1.0; }
            fz.paid = g.freezeCoins() * f;
            g.ctx.addKillCoins(sid, g.freezeCoins(), vid, vn, "You froze " + vn + "!");
        }
        else s.playSound(s.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.6f);
        g.ctx.broadcast("§e[▶] " + t.coloredName(vid) + " §fwas frozen by " + t.coloredName(sid));
        for (UUID mate : side.members) {
            if (mate.equals(vid) || !t.alive.contains(mate) || frozen.containsKey(mate)) continue;
            Player m = Bukkit.getPlayer(mate);
            if (m != null) m.sendMessage("§c" + vn + " is frozen! §fPlace your §6Heater §fnear them.");
        }
        checkSideWipe(side);
    }

    /**
     * owner 2026-12-15: the frozen player's ice block, 1:1 with meltdown_refs/frozen_player_ice_block.png: one player-sized
     * (1 x 1.875) translucent block, light-blue/white crystal with white cracks and a pink/purple tint at the bottom, lit
     * full bright so the edges glow; the player stays faintly visible inside. Pack model mcmmd:item/frozen_ice on ICE
     * (custom_model_data 15620, translucent like ice); pack-less players see a stretched vanilla ice block as before.
     */
    private Display spawnIce(Location at) {
        return Md15Displays.spawn(g.world, at.clone().add(0, 0.9375, 0), Md15Displays.item(Material.ICE, Md15Displays.FROZEN_ICE),
                Md15Displays.tf(0, 0, 0, new org.joml.Quaternionf(), 1.0f, 1.875f, 1.0f), new Display.Brightness(15, 15));
    }

    /** Fast tick: ice blocks follow their player (they still fall), vanilla powder-snow vignette stays on. */
    void fastTick() {
        for (Map.Entry<UUID, Frozen> e : frozen.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) continue;
            p.setFreezeTicks(p.getMaxFreezeTicks());
            Frozen f = e.getValue();
            if (f.ice == null || !f.ice.isValid()) f.ice = spawnIce(p.getLocation());
            else {
                Location l = p.getLocation().add(0, 0.9375, 0);   // the display's centre: the block stands on the feet
                l.setYaw(0f);
                l.setPitch(0f);
                f.ice.teleport(l);
            }
        }
    }

    private void clearFrozenVisual(UUID id) {
        Frozen f = frozen.get(id);
        if (f != null && f.ice != null) f.ice.remove();
        Player p = Bukkit.getPlayer(id);
        if (p != null) {
            p.setGlowing(false);
            p.setFreezeTicks(0);
        }
    }

    void thaw(Player p) {
        UUID id = p.getUniqueId();
        Frozen fz = frozen.get(id);
        if (fz == null) return;
        clearFrozenVisual(id);
        frozen.remove(id);
        try { g.ctx.hudPlayerOut(id, false); } catch (NoSuchMethodError | AbstractMethodError ignored) { }   // owner 2026-12-16: face again
        // credit the owners of the own-side heaters that warmed this player
        String thawSide = g.teams.sideOf.get(id);
        double r2 = g.heaterRadius * g.heaterRadius;
        Set<UUID> credited = new HashSet<>();
        for (Heater h : heaters.values()) {
            if (!h.side.equals(thawSide) || h.owner.equals(id)) continue;
            if (h.block.getLocation().add(0.5, 0.5, 0.5).distanceSquared(p.getLocation()) <= r2 && credited.add(h.owner)) thawsDone.merge(h.owner, 1, Integer::sum);
        }
        PlayerInventory inv = p.getInventory();
        inv.setStorageContents(fz.saved);
        g.crates.fixPickSlot(p);
        if (heaterOf.get(id) == null && !heaterReturnAt.containsKey(id) && !g.hasItem(p, "heater")) inv.setItem(1, g.heaterItem());
        McmFx.title(p, "§6§lTHAWED", "", 0, 30, 10);
        p.playSound(p.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, 1f, 1.2f);
        g.world.spawnParticle(Particle.CLOUD, p.getLocation().add(0, 1, 0), 20, 0.3, 0.6, 0.3, 0.02);
        if (fz.shooter != null && fz.paid != 0 && g.isParticipantNow(fz.shooter)) {
            g.ctx.addCoins(fz.shooter, -fz.paid, g.teams.names.getOrDefault(id, p.getName()) + " was unfrozen by their team");
        }
    }

    // ================================================================== heaters

    /** Called from BlockPlaceEvent (already cancelled by the listener); places the heater through the journal. */
    void onHeaterPlace(Player p, Block target, org.bukkit.inventory.EquipmentSlot hand) {
        UUID id = p.getUniqueId();
        if (!g.live() || !g.teams.alive.contains(id) || frozen.containsKey(id)) {
            McmFx.actionBar(p, "§cYou can't place a heater right now.");
            return;
        }
        if (heaterOf.containsKey(id)) { McmFx.actionBar(p, "§cYou already have a heater down."); return; }
        int x = target.getX(), y = target.getY(), z = target.getZ();
        if (!target.getType().isAir() || g.teams.inCage(x, y, z)) {
            McmFx.actionBar(p, "§cYou can't place a heater there.");
            return;
        }
        Md15Zone zone = g.meltdown.zoneAt(x, y, z);
        if (zone != null && zone.gone()) { McmFx.actionBar(p, "§cThis room has melted."); return; }
        // owner 2026-12-15: a heater goes wherever a normal block could go (walls, ledges, connectors) - no floor needed
        // owner 2026-12-04: the placed heater is the pack's 3D heater (ItemDisplay of the heater item) over an invisible
        // barrier that gives it a hitbox for punching; it used to be a vanilla campfire
        g.journal.set(target, HEATER_BLOCK);
        ItemStack inHand = hand == org.bukkit.inventory.EquipmentSlot.OFF_HAND ? p.getInventory().getItemInOffHand() : p.getInventory().getItemInMainHand();
        if (inHand != null && "heater".equals(g.itemId(inHand))) inHand.setAmount(inHand.getAmount() - 1);
        Md15Teams.Side side = g.teams.side(id);
        Heater h = new Heater(target, side.key, id, g.roundClock + g.heaterSeconds);
        String colour = side.solo() ? "§f" : side.chat.toString();
        h.label = g.world.spawn(target.getLocation().add(0.5, 1.2, 0.5), TextDisplay.class, t -> {
            t.text(McmFx.text(colour + "■ §6Heater"));
            t.setBillboard(Display.Billboard.CENTER);
            t.setPersistent(false);
            t.addScoreboardTag(FX_TAG);
        });
        h.model = g.world.spawn(target.getLocation().add(0.5, 0.5, 0.5), org.bukkit.entity.ItemDisplay.class, d -> {
            d.setItemStack(g.heaterItem());
            d.setItemDisplayTransform(org.bukkit.entity.ItemDisplay.ItemDisplayTransform.NONE);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setPersistent(false);
            d.addScoreboardTag(FX_TAG);
        });
        heaters.put(Md15Journal.key(x, y, z), h);
        heaterOf.put(id, h);
        heatersPlaced.merge(id, 1, Integer::sum);
        if (!McmFx.hasPack(p)) p.playSound(target.getLocation(), Sound.ITEM_FIRECHARGE_USE, 1f, 1f);
        g.gameSoundAt(target.getLocation(), "heater_place", 1f, 32);   // pack: heard by everyone nearby
    }

    Heater heaterAt(Block b) {
        if (b.getWorld() != g.world) return null;
        return heaters.get(Md15Journal.key(b.getX(), b.getY(), b.getZ()));
    }

    /** One punch: enemies smash it, the owner picks it up, teammates are refused. */
    void punchHeater(Player p, Heater h) {
        UUID id = p.getUniqueId();
        if (!g.live() || !g.teams.alive.contains(id) || frozen.containsKey(id)) return;
        if (h.owner.equals(id)) {
            // real MCC (wiki.gg Meltdown): you may break your own heater to move it, but any destroyed heater goes on the
            // 10 s cooldown - owner 2026-12-15 (was: straight back into the inventory)
            removeHeater(h, true);
            g.gameSoundAt(h.block.getLocation(), "heater_break", 0.8f, 32);
            p.sendMessage("§7You picked up your heater. §8(back in " + g.heaterCooldown + "s)");
            return;
        }
        if (h.side.equals(g.teams.sideOf.get(id))) { McmFx.actionBar(p, "§7That's a teammate's heater."); return; }
        removeHeater(h, true);
        g.gameSoundAt(h.block.getLocation(), "heater_break", 1f, 32);
        Player owner = Bukkit.getPlayer(h.owner);
        if (owner != null) owner.sendMessage("§cYour heater was smashed by " + p.getName() + "! §8(back in " + g.heaterCooldown + "s)");
        p.sendMessage("§aYou smashed an enemy heater!");
        if (!McmFx.hasPack(p)) p.playSound(h.block.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.6f, 1.6f);
    }

    /** Removes a heater; with {@code returnLater} the item comes back after the cooldown. */
    void removeHeater(Heater h, boolean returnLater) {
        heaters.remove(Md15Journal.key(h.block.getX(), h.block.getY(), h.block.getZ()));
        if (heaterOf.get(h.owner) == h) heaterOf.remove(h.owner);
        if (h.block.getType() == HEATER_BLOCK) g.journal.set(h.block, Material.AIR);
        if (h.label != null) h.label.remove();
        if (h.model != null) h.model.remove();
        g.world.spawnParticle(Particle.LARGE_SMOKE, h.block.getLocation().add(0.5, 0.5, 0.5), 10, 0.3, 0.3, 0.3, 0.01);
        if (returnLater && g.teams.alive.contains(h.owner)) heaterReturnAt.put(h.owner, g.roundClock + g.heaterCooldown);
    }

    /** Each second: heater particles/expiry, item returns, thawing. */
    void second() {
        for (Heater h : new ArrayList<>(heaters.values())) {
            Md15Zone z = g.meltdown.zoneAt(h.block.getX(), h.block.getY(), h.block.getZ());
            if (h.block.getType() != HEATER_BLOCK || g.roundClock >= h.expiresAt || (z != null && z.gone())) {
                Player owner = Bukkit.getPlayer(h.owner);
                if (owner != null && g.teams.alive.contains(h.owner)) owner.sendMessage("§7Your heater burned out. §8(back in " + g.heaterCooldown + "s)");
                removeHeater(h, true);
                continue;
            }
            Location c = h.block.getLocation().add(0.5, 0.3, 0.5);
            Md15Teams.Side side = g.teams.sides.get(h.side);
            Color col = side == null ? Color.ORANGE : side.color;
            Particle.DustOptions dust = new Particle.DustOptions(col, 1.2f);
            for (int i = 0; i < 24; i++) {
                double a = i * Math.PI * 2 / 24;
                g.world.spawnParticle(Particle.DUST, c.clone().add(Math.cos(a) * g.heaterRadius, 0, Math.sin(a) * g.heaterRadius), 1, 0, 0, 0, 0, dust);
            }
            g.world.spawnParticle(Particle.FLAME, c.clone().add(0, 0.5, 0), 4, 0.25, 0.3, 0.25, 0.01);
        }
        for (Map.Entry<UUID, Integer> e : new ArrayList<>(heaterReturnAt.entrySet())) {
            if (g.roundClock < e.getValue()) continue;
            UUID id = e.getKey();
            if (!g.teams.alive.contains(id)) { heaterReturnAt.remove(id); continue; }
            if (frozen.containsKey(id)) continue;                     // comes back once thawed
            heaterReturnAt.remove(id);
            Player p = Bukkit.getPlayer(id);
            if (p == null || g.hasItem(p, "heater")) continue;
            ItemStack cur = p.getInventory().getItem(1);
            if (cur == null || cur.getType().isAir()) p.getInventory().setItem(1, g.heaterItem());
            else p.getInventory().addItem(g.heaterItem());
            p.sendMessage("§6Your heater is ready again.");
            p.playSound(p.getLocation(), Sound.ITEM_FIRECHARGE_USE, 0.6f, 1.4f);
        }
        for (UUID id : new ArrayList<>(frozen.keySet())) {
            Player p = Bukkit.getPlayer(id);
            Frozen f = frozen.get(id);
            if (p == null || f == null) continue;
            String side = g.teams.sideOf.get(id);
            int n = heatersNear(p.getLocation(), side);
            f.heating = n > 0;
            if (n > 0) {
                f.heat += n / Math.max(0.1, g.thawSeconds);
                g.world.spawnParticle(Particle.FALLING_WATER, p.getLocation().add(0, 0.2, 0), 12, 0.5, 0.1, 0.5, 0);
                g.world.spawnParticle(Particle.FLAME, p.getLocation().add(0, 1, 0), 3, 0.3, 0.6, 0.3, 0.01);
            }
            if (f.heat >= 1.0) { thaw(p); continue; }
            frozenTitle(p);
            if (McmFx.hasPack(p)) McmFx.actionBar(p, packHeatBar(f.heat));
            else McmFx.actionBar(p, heatBar(f.heat));
        }
    }

    private static final Key MCC15_HUD = Key.key("mcc15", "hud");

    /** Pack players get the drawn FROZEN banner (mcc15:hud U+EA20), everyone else the plain text. */
    private static void frozenTitle(Player p) {
        if (!McmFx.hasPack(p)) { McmFx.title(p, "§b§lFROZEN", "", 0, 30, 5); return; }
        // the glyph is a child: McmFx puts the root of a title into the HUD font, which would replace mcc15:hud
        McmFx.title(p, Title.title(Component.text("").append(Component.text("", NamedTextColor.WHITE).font(MCC15_HUD)),
                Component.empty(), Title.Times.times(Duration.ZERO, Duration.ofMillis(1500), Duration.ofMillis(250))));
    }

    /** Heat bar from the pack: one pre-drawn 82x9 bar per 5 % (U+EA00..EA14, PACK_ASSETS.md). */
    static Component packHeatBar(double heat) {
        double h = Math.max(0, Math.min(1, heat));
        return Component.text("Heat: ", NamedTextColor.GOLD)
                .append(Component.text(String.valueOf((char) (0xEA00 + (int) Math.round(h * 20))), NamedTextColor.WHITE).font(MCC15_HUD))
                .append(Component.text(" (" + (int) Math.floor(h * 100) + "%)", NamedTextColor.WHITE));
    }

    static String heatBar(double heat) {
        int filled = (int) Math.floor(Math.max(0, Math.min(1, heat)) * 10 + 1e-9);
        StringBuilder sb = new StringBuilder("§eHeat: ");
        for (int i = 0; i < 10; i++) sb.append(i < filled ? "§b▮" : "§8▮");
        return sb.append(" §f(").append((int) Math.floor(heat * 100)).append("%)").toString();
    }

    private int heatersNear(Location loc, String side) {
        int n = 0;
        double r2 = g.heaterRadius * g.heaterRadius;
        for (Heater h : heaters.values()) {
            if (!h.side.equals(side)) continue;
            if (h.block.getLocation().add(0.5, 0.5, 0.5).distanceSquared(loc) <= r2) n++;
        }
        return n;
    }

    // ================================================================== elimination

    void beginBatch() { batchDepth++; }

    void endBatch() {
        if (batchDepth > 0) batchDepth--;
        if (batchDepth == 0) flushWipes();
    }

    void checkSideWipe(Md15Teams.Side side) {
        if (side == null || side.eliminated || !side.playing || !g.live()) return;
        for (UUID m : side.members) if (g.teams.alive.contains(m) && !frozen.containsKey(m)) return;
        eliminateSide(side);
    }

    /** True while wipes are being collected/paid: the round must not end in the middle of it. */
    boolean busy() { return batchDepth > 0 || !pendingWipes.isEmpty(); }

    private void eliminateSide(Md15Teams.Side side) {
        side.eliminated = true;
        // owner 2026-12-15: cross the team out in the core's top-left team row (a wiped side never comes back this round)
        try { g.ctx.hudTeamEliminated(side.key); } catch (NoSuchMethodError | AbstractMethodError ignored) { }
        beginBatch();
        try {
            pendingWipes.add(side);
            for (UUID m : new ArrayList<>(side.members)) {
                if (g.teams.alive.contains(m)) eliminate(m, Why.SHATTER);
            }
            announceWipe(side);
        } finally {
            endBatch();
        }
    }

    private void announceWipe(Md15Teams.Side side) {
        g.ctx.broadcast("§c[☠☠☠] " + g.ctx.sideLabel(side.key) + " §fhave all been eliminated!");
        for (UUID m : side.members) {
            Player p = Bukkit.getPlayer(m);
            if (p == null) continue;
            McmFx.title(p, "§b§lTEAM FROZEN", "", 5, 50, 15);
            // FX audit 2026-12-15: the team lockout sting is the pack's md.meltdown_frozen (PACK_ASSETS.md); vanilla bass otherwise
            if (g.packSound(p, "md.meltdown_frozen")) continue;
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 1.0f);
            Bukkit.getScheduler().runTaskLater(g.plugin(), () -> p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.8f), 4L);
            Bukkit.getScheduler().runTaskLater(g.plugin(), () -> p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.6f), 8L);
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (side.members.contains(p.getUniqueId())) continue;
            p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.4f, 1.2f);
        }
    }

    /** Pays the sides wiped since the last flush; sides wiped together tie. */
    private void flushWipes() {
        if (pendingWipes.isEmpty()) return;
        List<Md15Teams.Side> wiped = new ArrayList<>(pendingWipes);
        pendingWipes.clear();
        int stillAlive = g.teams.aliveSides().size();
        int place = stillAlive + 1;
        // solo testing (one side): placement is only paid for surviving (or for going down with the core)
        boolean pay = g.initialSides >= 2 || g.meltdown.byId.get("CORE").gone();
        double each = g.placementShare(place, wiped.size());
        for (Md15Teams.Side s : wiped) {
            s.place = place;
            if (pay) g.awardPlacement(s, each, place);
        }
        g.checkRoundEnd();
    }

    /** Takes a player out of this round. */
    void eliminate(UUID id, Why why) {
        Md15Teams t = g.teams;
        if (!t.alive.remove(id)) return;
        diedAt.put(id, g.roundClock);
        boolean wasFrozen = frozen.containsKey(id);
        // owner 2026-12-15: an elimination counts for whoever froze the player (round summary, image round_summary_chat)
        Frozen fzr = frozen.get(id);
        if (fzr != null && fzr.shooter != null && !fzr.shooter.equals(id)) roundElims.merge(fzr.shooter, 1, Integer::sum);
        clearFrozenVisual(id);
        frozen.remove(id);                                    // the shooter keeps the 25
        Heater h = heaterOf.get(id);
        if (h != null) removeHeater(h, false);
        heaterReturnAt.remove(id);
        g.crates.releasePick(id);
        String name = t.coloredName(id);
        String msg = switch (why) {
            case QUIT -> name + " §fleft the game";
            case MOVED -> name + " §fswitched teams";
            case SHATTER -> name + " §fshattered into a thousand pieces";
            case DOOR -> wasFrozen ? name + "§f's ice block was crushed by the closing door" : name + " §fwas crushed by the closing door";
            case LAVA, GONE -> wasFrozen ? name + "§f's ice block crushed them in a fall" : name + " §ffell into molten lava";
        };
        g.ctx.broadcast(msg);
        Player p = Bukkit.getPlayer(id);
        if (g.world != null && p != null && p.getWorld() == g.world && why == Why.SHATTER) {
            g.world.spawnParticle(Particle.BLOCK, p.getLocation().add(0, 1, 0), 40, 0.3, 0.6, 0.3, Material.ICE.createBlockData());
            g.worldSound(p.getLocation(), "md.shatter_3d", Sound.BLOCK_GLASS_BREAK, 1f, 1f, 32);   // FX audit: pack shatter, glass otherwise
        }
        if (p != null && p.isOnline()) {
            p.setFireTicks(0);
            if (why == Why.QUIT) g.cleanupPlayer(p);
            else {
                McmSpectator.makeSpectator(p, g.overview());
                if (why != Why.SHATTER && why != Why.MOVED) {
                    McmFx.title(p, "§c§lELIMINATED", "", 0, 40, 15);
                    // FX audit 2026-12-15: MCC's shared elimination sound (mcc.death); the burn sizzle stays as the fallback
                    if (!McmFx.packSound(p, "mcc.death", 1f, 1f)) p.playSound(p.getLocation(), Sound.ENTITY_GENERIC_BURN, 1f, 0.6f);
                }
            }
        }
        g.playersRemainCall();
        checkSideWipe(t.side(id));
        g.checkRoundEnd();
    }
}
