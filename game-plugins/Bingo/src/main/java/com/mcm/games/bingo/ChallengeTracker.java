package com.mcm.games.bingo;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.*;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BellRingEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.CauldronLevelChangeEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.event.world.PortalCreateEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

import java.util.*;

/**
 * Detects the challenge squares of {@link BingoItem#CHALLENGES} (MCC 34+ "challenges"). Event-driven: the moment a player
 * does the thing, {@link BingoGame#challengeDone} records it for their side (no inventory scan, so it can't be lost by
 * dropping something). A few are checked in the game's half-second poll instead ({@link #poll}). Counters ("strip 20
 * logs") are per player and reset each game. Every handler first asks the game whether that challenge is on the card and
 * the player is playing, so nothing is counted outside a game.
 */
final class ChallengeTracker implements Listener {

    /** Every challenge id this tracker can complete (a test checks the pool against it). */
    static final Set<String> HANDLED = Set.of(
            "place_high", "place_low", "fill_composter", "slay_hostiles", "boat_with_mate", "travel_boat", "share_flower", "strip_logs",
            "hoe_blocks", "breed_animals", "kill_chickens", "visit_biomes", "drink_water",
            "touch_bedrock", "tune_note_block", "drink_milk", "get_poisoned", "status_effect", "freeze", "tame_horse", "tame_wolf",
            "kill_iron_golem", "hook_player", "fish_chicken", "catch_fish", "travel_minecart", "six_flowers", "break_panes", "break_ice",
            "trade_villager", "fill_cauldron", "ignite_creeper", "shear_sheep", "bow_kill", "punch_bat", "ring_bell", "kill_pillager",
            "shoot_target", "kill_snow_golem", "armor_stand_full", "wear_armor", "dolphins_grace", "mining_fatigue", "darkness",
            "catch_axolotl", "write_book", "light_portal", "enchant_item");

    /** Flowers for "share a flower" and "N different flowers in your hotbar" (no Tag: tests run without a server). */
    static final Set<Material> FLOWERS = EnumSet.of(Material.DANDELION, Material.POPPY, Material.BLUE_ORCHID, Material.ALLIUM,
            Material.AZURE_BLUET, Material.RED_TULIP, Material.ORANGE_TULIP, Material.WHITE_TULIP, Material.PINK_TULIP,
            Material.OXEYE_DAISY, Material.CORNFLOWER, Material.LILY_OF_THE_VALLEY, Material.WITHER_ROSE, Material.TORCHFLOWER,
            Material.SUNFLOWER, Material.LILAC, Material.ROSE_BUSH, Material.PEONY, Material.PITCHER_PLANT);

    private static final Set<Material> HOEABLE = EnumSet.of(Material.GRASS_BLOCK, Material.DIRT, Material.DIRT_PATH,
            Material.COARSE_DIRT, Material.ROOTED_DIRT);

    private final BingoGame game;
    private final Map<UUID, Map<String, Double>> counters = new HashMap<>();
    private final Map<UUID, Set<Biome>> biomes = new HashMap<>();

    ChallengeTracker(BingoGame game) { this.game = game; }

    /** Clears every per-player counter (each game start and end). */
    void reset() {
        counters.clear();
        biomes.clear();
    }

    /** Distinct flower types among {@code items} (null entries ignored). */
    static int distinctFlowers(Material... items) {
        Set<Material> s = EnumSet.noneOf(Material.class);
        for (Material m : items) if (m != null && FLOWERS.contains(m)) s.add(m);
        return s.size();
    }

    /** Adds {@code by} to the player's counter for {@code id}; true once it reaches {@code goal}. */
    private boolean count(Player p, String id, double by, double goal) {
        Map<String, Double> m = counters.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>());
        double v = m.merge(id, by, Double::sum);
        return v >= goal;
    }

    private boolean wants(Player p, String id) { return p != null && game.challengeWanted(p, id); }

    private void done(Player p, String id) { if (wants(p, id)) game.challengeDone(p, id); }

    private void later(Runnable r) { Bukkit.getScheduler().runTask(game.plugin(), r); }

    // ================================================================ polled (game's half-second loop)

    /** Challenges that are a state, not an event: checked for {@code p} every half second while playing. */
    void poll(Player p) {
        if (wants(p, "touch_bedrock")) {
            Location l = p.getLocation();
            if (l.clone().subtract(0, 0.2, 0).getBlock().getType() == Material.BEDROCK) game.challengeDone(p, "touch_bedrock");
        }
        if (wants(p, "boat_with_mate") && p.getVehicle() instanceof Boat b) {
            String side = game.sideKey(p);
            for (Entity o : b.getPassengers()) {
                if (o instanceof Player q && !q.equals(p) && side != null && side.equals(game.sideKey(q))) { game.challengeDone(p, "boat_with_mate"); break; }
            }
        }
        if (wants(p, "six_flowers")) {
            Material[] hot = new Material[9];
            for (int i = 0; i < 9; i++) { ItemStack it = p.getInventory().getItem(i); hot[i] = it == null ? null : it.getType(); }
            if (distinctFlowers(hot) >= BingoItem.FLOWERS) game.challengeDone(p, "six_flowers");
        }
        if (wants(p, "wear_armor")) {
            boolean all = true;
            for (ItemStack it : p.getInventory().getArmorContents()) if (it == null || it.getType().isAir()) { all = false; break; }
            if (all) game.challengeDone(p, "wear_armor");
        }
        if (wants(p, "visit_biomes")) {
            Set<Biome> seen = biomes.computeIfAbsent(p.getUniqueId(), k -> new HashSet<>());
            seen.add(p.getLocation().getBlock().getBiome());
            if (seen.size() >= BingoItem.BIOMES) game.challengeDone(p, "visit_biomes");
        }
        if (wants(p, "freeze") && p.getFreezeTicks() >= p.getMaxFreezeTicks()) game.challengeDone(p, "freeze");
    }

    // ================================================================ blocks

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer();
        int y = e.getBlockPlaced().getY();
        if (y >= BingoItem.PLACE_HIGH_Y) done(p, "place_high");
        if (y < BingoItem.PLACE_LOW_Y) done(p, "place_low");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        Material t = e.getBlock().getType();
        if (t.name().endsWith("GLASS_PANE") && wants(p, "break_panes") && count(p, "break_panes", 1, BingoItem.GLASS_PANES)) done(p, "break_panes");
        if ((t == Material.ICE || t == Material.PACKED_ICE || t == Material.BLUE_ICE) && wants(p, "break_ice")
                && count(p, "break_ice", 1, BingoItem.ICE_BLOCKS)) done(p, "break_ice");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        Block b = e.getClickedBlock();
        if (b == null || e.useInteractedBlock() == Event.Result.DENY) return;
        Material t = b.getType();
        if (t == Material.BEDROCK && (e.getAction() == Action.LEFT_CLICK_BLOCK || e.getAction() == Action.RIGHT_CLICK_BLOCK)) done(p, "touch_bedrock");
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND) return;
        boolean emptyHands = isEmpty(p.getInventory().getItemInMainHand()) && isEmpty(p.getInventory().getItemInOffHand());
        boolean usesBlock = !p.isSneaking() || emptyHands;
        if (t == Material.NOTE_BLOCK && usesBlock) done(p, "tune_note_block");
        if (t == Material.COMPOSTER && usesBlock && wants(p, "fill_composter")) {
            later(() -> {
                if (b.getType() == Material.COMPOSTER && b.getBlockData() instanceof Levelled lv && lv.getLevel() >= 7) done(p, "fill_composter");
            });
        }
        ItemStack hand = e.getItem();
        if (hand == null) return;
        String h = hand.getType().name();
        String tn = t.name();
        if (h.endsWith("_AXE") && !tn.startsWith("STRIPPED_") && (tn.endsWith("_LOG") || tn.endsWith("_WOOD") || t == Material.BAMBOO_BLOCK)
                && wants(p, "strip_logs")) {
            later(() -> {
                if (b.getType().name().startsWith("STRIPPED_") && count(p, "strip_logs", 1, BingoItem.STRIP_LOGS)) done(p, "strip_logs");
            });
        }
        if (h.endsWith("_HOE") && HOEABLE.contains(t) && wants(p, "hoe_blocks")) {
            later(() -> {
                if (b.getType() != t && count(p, "hoe_blocks", 1, BingoItem.HOE_BLOCKS)) done(p, "hoe_blocks");
            });
        }
    }

    private static boolean isEmpty(ItemStack it) { return it == null || it.getType().isAir(); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCauldron(CauldronLevelChangeEvent e) {
        if (e.getReason() != CauldronLevelChangeEvent.ChangeReason.BUCKET_EMPTY || !(e.getEntity() instanceof Player p)) return;
        if (e.getNewState().getType() == Material.WATER_CAULDRON) done(p, "fill_cauldron");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBell(BellRingEvent e) {
        if (e.getEntity() instanceof Player p) done(p, "ring_bell");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent e) {
        Block b = e.getHitBlock();
        if (b == null || b.getType() != Material.TARGET) return;
        if (e.getEntity() instanceof AbstractArrow a && a.getShooter() instanceof Player p) done(p, "shoot_target");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPortal(PortalCreateEvent e) {
        if (e.getReason() != PortalCreateEvent.CreateReason.FIRE || e.getBlocks().isEmpty()) return;
        Player p = e.getEntity() instanceof Player q ? q : null;
        if (p == null) {   // lit without a known entity: the nearest player within 8 blocks
            Location at = e.getBlocks().get(0).getLocation();
            double best = 64;
            for (Player q : e.getWorld().getPlayers()) {
                double d = q.getLocation().distanceSquared(at);
                if (d < best) { best = d; p = q; }
            }
        }
        done(p, "light_portal");
    }

    // ================================================================ mobs

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (e.getEntity() instanceof Bat && e.getDamager() instanceof Player p) done(p, "punch_bat");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        if (dead instanceof Player) return;
        Player k = dead.getKiller();
        if (k != null) {
            if (dead instanceof Enemy && wants(k, "slay_hostiles") && count(k, "slay_hostiles", 1, BingoItem.HOSTILES)) done(k, "slay_hostiles");
            if (dead instanceof Chicken && wants(k, "kill_chickens") && count(k, "kill_chickens", 1, BingoItem.CHICKENS)) done(k, "kill_chickens");
            if (dead instanceof IronGolem) done(k, "kill_iron_golem");
            if (dead instanceof Snowman) done(k, "kill_snow_golem");
            if (dead instanceof Pillager) done(k, "kill_pillager");
        }
        if (!(dead instanceof ArmorStand) && dead.getLastDamageCause() instanceof EntityDamageByEntityEvent ed
                && ed.getDamager() instanceof AbstractArrow a && a.getShooter() instanceof Player shooter) done(shooter, "bow_kill");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTame(EntityTameEvent e) {
        if (!(e.getOwner() instanceof Player p)) return;
        if (e.getEntity() instanceof Horse || e.getEntity() instanceof Donkey || e.getEntity() instanceof Mule) done(p, "tame_horse");
        if (e.getEntity() instanceof Wolf) done(p, "tame_wolf");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreed(EntityBreedEvent e) {
        if (e.getBreeder() instanceof Player p) done(p, "breed_animals");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShear(PlayerShearEntityEvent e) {
        if (e.getEntity() instanceof Sheep) done(e.getPlayer(), "shear_sheep");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof Creeper)) return;
        ItemStack it = e.getPlayer().getInventory().getItem(e.getHand());
        if (it != null && it.getType() == Material.FLINT_AND_STEEL) done(e.getPlayer(), "ignite_creeper");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        Player p = e.getPlayer();
        ArmorStand stand = e.getRightClicked();
        if (!wants(p, "armor_stand_full")) return;
        later(() -> {
            EntityEquipment eq = stand.getEquipment();
            if (eq == null || !stand.isValid()) return;
            if (!isEmpty(eq.getHelmet()) && !isEmpty(eq.getChestplate()) && !isEmpty(eq.getLeggings()) && !isEmpty(eq.getBoots())) done(p, "armor_stand_full");
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        Player p = e.getPlayer();
        if (e.getState() == PlayerFishEvent.State.CAUGHT_FISH) done(p, "catch_fish");
        if (e.getState() == PlayerFishEvent.State.CAUGHT_ENTITY) {
            Entity c = e.getCaught();
            if (c instanceof Player q && !q.equals(p)) done(p, "hook_player");
            if (c instanceof Chicken) done(p, "fish_chicken");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTrade(io.papermc.paper.event.player.PlayerTradeEvent e) {
        if (e.getVillager() instanceof Villager) done(e.getPlayer(), "trade_villager");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketEntity(PlayerBucketEntityEvent e) {
        if (e.getEntity() instanceof Axolotl) done(e.getPlayer(), "catch_axolotl");
    }

    // ================================================================ players

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEffect(EntityPotionEffectEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getNewEffect() == null) return;
        if (e.getAction() != EntityPotionEffectEvent.Action.ADDED && e.getAction() != EntityPotionEffectEvent.Action.CHANGED) return;
        if (e.getCause() == EntityPotionEffectEvent.Cause.PLUGIN) return;   // the kit's Speed / Saturation
        PotionEffectType t = e.getNewEffect().getType();
        if (t.equals(PotionEffectType.POISON)) done(p, "get_poisoned");
        if (t.equals(PotionEffectType.DOLPHINS_GRACE)) done(p, "dolphins_grace");
        if (t.equals(PotionEffectType.MINING_FATIGUE)) done(p, "mining_fatigue");
        if (t.equals(PotionEffectType.DARKNESS)) done(p, "darkness");
        if (!t.equals(PotionEffectType.SPEED) && !t.equals(PotionEffectType.SATURATION)) done(p, "status_effect");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (e.getCause() == EntityDamageEvent.DamageCause.FREEZE && e.getEntity() instanceof Player p) done(p, "freeze");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) {
        Player p = e.getPlayer();
        ItemStack it = e.getItem();
        if (it.getType() == Material.MILK_BUCKET) done(p, "drink_milk");
        if (it.getType() == Material.POTION && it.getItemMeta() instanceof PotionMeta pm && pm.getBasePotionType() == PotionType.WATER) done(p, "drink_water");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent e) { done(e.getEnchanter(), "enchant_item"); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEditBook(PlayerEditBookEvent e) {
        for (Component page : e.getNewBookMeta().pages()) {
            if (!PlainTextComponentSerializer.plainText().serialize(page).isBlank()) { done(e.getPlayer(), "write_book"); return; }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player picker) || !FLOWERS.contains(e.getItem().getItemStack().getType())) return;
        UUID from = e.getItem().getThrower();
        if (from == null || from.equals(picker.getUniqueId())) return;
        Player giver = Bukkit.getPlayer(from);
        if (giver != null) done(giver, "share_flower");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVehicleMove(VehicleMoveEvent e) {
        Vehicle v = e.getVehicle();
        String id = v instanceof Boat ? "travel_boat" : v instanceof Minecart ? "travel_minecart" : null;
        if (id == null || e.getFrom().getWorld() != e.getTo().getWorld()) return;
        double goal = id.equals("travel_boat") ? BingoItem.BOAT_BLOCKS : BingoItem.MINECART_BLOCKS;
        double d = e.getFrom().distance(e.getTo());
        if (d <= 0 || d > 10) return;   // a teleport, not travel
        for (Entity passenger : v.getPassengers()) {
            if (passenger instanceof Player p && wants(p, id) && count(p, id, d, goal)) done(p, id);
        }
    }
}
