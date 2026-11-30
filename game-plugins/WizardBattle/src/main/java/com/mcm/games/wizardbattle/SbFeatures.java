package com.mcm.games.wizardbattle;

import com.mcm.games.skybattle.SkyModel;
import com.mcm.games.skybattle.loot.Loot;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Lightable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Snowball;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Wizard Battle island extras at runtime: log traders on the spawn islands, mooshrooms on Mycel Knoll, dungeon guardians
 * (spawn when a player comes close, reward chest locked until they are dead), the Soul Altar sacrifice and the spell
 * items (charges and bursts). Everything is driven by what the generator marks in {@link SkyModel}.
 */
final class SbFeatures implements Listener {
    private static final class DState {
        final SkyModel.Dungeon d;
        boolean triggered;
        final Set<UUID> mobs = new HashSet<>();
        DState(SkyModel.Dungeon d) { this.d = d; }
    }

    private final WizardBattleGame game;
    private final SbLoot loot;
    private final List<DState> dungeons = new ArrayList<>();
    private final Map<Long, DState> chestLock = new HashMap<>();
    private final Map<Long, int[]> shrines = new HashMap<>();   // packed block -> {x, y, z, used}
    private int villagers, mooshrooms;

    SbFeatures(WizardBattleGame game, SbLoot loot) {
        this.game = game;
        this.loot = loot;
    }

    String summary() {
        return "villagers " + villagers + ", mooshrooms " + mooshrooms + ", dungeons " + dungeons.size() + ", altars " + shrines.size();
    }

    void reset() {
        dungeons.clear();
        chestLock.clear();
        shrines.clear();
        villagers = 0;
        mooshrooms = 0;
    }

    private static long key(int x, int y, int z) { return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF); }

    // ------------------------------------------------------------------ build-time spawns

    /** After the map is placed: villagers, mooshrooms, dungeon and altar bookkeeping. */
    void onBuilt(MapModel m, World w, int baseY, Random rnd) {
        reset();
        SkyModel sm = m.sky;
        if (sm == null) return;
        for (SkyModel.Villager v : sm.villagers) {
            Location at = new Location(w, v.x(), baseY + v.y(), v.z(), v.yaw(), 0);
            w.spawn(at, Villager.class, vl -> {
                vl.setAI(false);
                vl.setSilent(true);
                vl.setInvulnerable(true);
                vl.setPersistent(true);
                vl.setRemoveWhenFarAway(false);
                vl.setProfession(Villager.Profession.FARMER);
                vl.setVillagerLevel(5);
                vl.customName(net.kyori.adventure.text.Component.text("Log Trader", net.kyori.adventure.text.format.NamedTextColor.GOLD));
                vl.setCustomNameVisible(true);
                List<MerchantRecipe> rs = new ArrayList<>();
                for (String[] t : Loot.TRADES) {
                    MerchantRecipe r = new MerchantRecipe(new ItemStack(Material.matchMaterial(t[2]), Integer.parseInt(t[3])), 0, Integer.MAX_VALUE, false);
                    r.addIngredient(new ItemStack(Material.matchMaterial(t[0]), Integer.parseInt(t[1])));
                    rs.add(r);
                }
                vl.setRecipes(rs);
            });
            villagers++;
        }
        for (SkyModel.Island i : sm.islands) {
            if (i.theme() != SkyModel.Theme.TREASURE || !"mushroom".equals(i.variant())) continue;
            int n = 1 + rnd.nextInt(3);
            for (int k = 0; k < n; k++) {
                int[] at = surface(sm, i.x() + rnd.nextInt(5) - 2, i.y(), i.z() + rnd.nextInt(5) - 2, 6);
                if (at == null) continue;
                w.spawnEntity(new Location(w, at[0] + 0.5, baseY + at[1], at[2] + 0.5), EntityType.MOOSHROOM);
                mooshrooms++;
            }
        }
        for (SkyModel.Dungeon d : sm.dungeons) {
            DState ds = new DState(d);
            dungeons.add(ds);
            chestLock.put(key(d.chestX(), baseY + d.chestY(), d.chestZ()), ds);
        }
        for (SkyModel.Shrine s : sm.shrines) shrines.put(key(s.x(), baseY + s.y(), s.z()), new int[]{s.x(), baseY + s.y(), s.z(), 0});
    }

    /** First standable spot (air above a block, two air high) from y-2 up to y+range; {x, y(feet), z} or null. */
    private static int[] surface(SkyModel sm, int x, int y, int z, int range) {
        for (int yy = y - 2; yy <= y + range; yy++) {
            if (sm.blocks.get(x, yy, z) == null && sm.blocks.get(x, yy + 1, z) == null && sm.blocks.get(x, yy - 1, z) != null) return new int[]{x, yy, z};
        }
        return null;
    }

    // ------------------------------------------------------------------ dungeons

    /** Once a second while live: a player near an untriggered dungeon wakes its guardians. */
    void tick() {
        if (dungeons.isEmpty() || game.map.world() == null) return;
        World w = game.map.world();
        for (DState ds : dungeons) {
            if (ds.triggered) continue;
            SkyModel.Dungeon d = ds.d;
            int wy = game.map.baseY() + d.cy();
            for (UUID u : game.alive) {
                Player p = Bukkit.getPlayer(u);
                if (p == null || p.getWorld() != w) continue;
                Location l = p.getLocation();
                if (Math.abs(l.getY() - wy) > 30) continue;
                if (Math.hypot(l.getX() - d.cx(), l.getZ() - d.cz()) > d.triggerRadius()) continue;
                trigger(ds, w);
                break;
            }
        }
    }

    private void trigger(DState ds, World w) {
        ds.triggered = true;
        SkyModel.Dungeon d = ds.d;
        int baseY = game.map.baseY();
        SkyModel sky = game.map.model() == null ? null : game.map.model().sky;
        List<int[]> spots = d.mobSpots();
        List<String> kinds = roster(d.roster());
        for (int i = 0; i < kinds.size(); i++) {
            int[] s = spots.isEmpty() ? new int[]{d.cx(), d.cy() + 1, d.cz()} : spots.get(i % spots.size());
            int[] at = sky == null ? null : surface(sky, s[0], s[1], s[2], 4);
            if (at == null) at = new int[]{s[0], s[1] + 1, s[2]};
            Location loc = new Location(w, at[0] + 0.5, baseY + at[1], at[2] + 0.5);
            Entity e = spawnMob(w, loc, kinds.get(i));
            if (e != null) ds.mobs.add(e.getUniqueId());
        }
        for (UUID u : game.alive) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.getWorld() == w && Math.hypot(p.getX() - d.cx(), p.getZ() - d.cz()) < d.triggerRadius() + 10)
                p.sendMessage(ChatColor.DARK_RED + "The guardians wake! " + ChatColor.GRAY + "Defeat them to open the chest.");
        }
    }

    private static List<String> roster(String r) {
        return switch (r) {
            case "bonepit" -> List.of("skeleton", "skeleton", "skeleton", "skeleton", "skeleton");
            case "jungle" -> List.of("bogged", "bogged", "cave_spider", "cave_spider");
            case "fortress" -> List.of("wither_skeleton", "wither_skeleton", "blaze");
            case "ice" -> List.of("stray", "stray", "stray", "zombie_leather");
            case "trial" -> List.of("breeze", "zombie_iron", "zombie_iron");
            default -> List.of("skeleton", "skeleton", "zombie_iron");
        };
    }

    private Entity spawnMob(World w, Location loc, String kind) {
        EntityType type = switch (kind) {
            case "skeleton" -> EntityType.SKELETON;
            case "bogged" -> EntityType.BOGGED;
            case "cave_spider" -> EntityType.CAVE_SPIDER;
            case "wither_skeleton" -> EntityType.WITHER_SKELETON;
            case "blaze" -> EntityType.BLAZE;
            case "stray" -> EntityType.STRAY;
            case "breeze" -> EntityType.BREEZE;
            default -> EntityType.ZOMBIE;
        };
        return w.spawn(loc, type.getEntityClass(), ent -> {
            if (!(ent instanceof LivingEntity le)) return;
            if (le instanceof Mob mob) { mob.setPersistent(true); mob.setRemoveWhenFarAway(false); }
            EntityEquipment eq = le.getEquipment();
            if (eq != null) {
                switch (kind) {
                    case "skeleton" -> eq.setItemInMainHand(new ItemStack(Material.BOW));
                    case "wither_skeleton" -> eq.setItemInMainHand(new ItemStack(Material.STONE_SWORD));
                    case "zombie_leather" -> {
                        eq.setHelmet(new ItemStack(Material.LEATHER_HELMET));
                        eq.setChestplate(new ItemStack(Material.LEATHER_CHESTPLATE));
                        eq.setLeggings(new ItemStack(Material.LEATHER_LEGGINGS));
                        eq.setBoots(new ItemStack(Material.LEATHER_BOOTS));
                    }
                    case "zombie_iron" -> eq.setHelmet(new ItemStack(Material.IRON_HELMET));
                    default -> { }
                }
                eq.setHelmetDropChance(0);
                eq.setChestplateDropChance(0);
                eq.setLeggingsDropChance(0);
                eq.setBootsDropChance(0);
                eq.setItemInMainHandDropChance(0);
            }
            if (kind.equals("skeleton") || kind.equals("stray") || kind.equals("bogged") || kind.startsWith("zombie"))
                le.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, PotionEffect.INFINITE_DURATION, 0, false, false));
        });
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent e) {
        UUID id = e.getEntity().getUniqueId();
        for (DState ds : dungeons) {
            if (ds.mobs.remove(id) && ds.triggered && ds.mobs.isEmpty()) {
                Location l = e.getEntity().getLocation();
                for (Player p : l.getWorld().getPlayers())
                    if (p.getLocation().distanceSquared(l) < 40 * 40) p.sendMessage(ChatColor.GREEN + "The dungeon is cleared. " + ChatColor.GRAY + "The chest is open.");
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onChest(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null || chestLock.isEmpty()) return;
        Block b = e.getClickedBlock();
        DState ds = chestLock.get(key(b.getX(), b.getY(), b.getZ()));
        if (ds == null || !ds.triggered || ds.mobs.isEmpty()) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(ChatColor.RED + "The guardians still hold this chest (" + ds.mobs.size() + " left).");
    }

    // ------------------------------------------------------------------ Soul Altar

    @EventHandler(ignoreCancelled = true)
    public void onStep(PlayerMoveEvent e) { step(e.getPlayer(), e.getFrom(), e.getTo()); }

    @EventHandler(ignoreCancelled = true)
    public void onTeleportIn(org.bukkit.event.player.PlayerTeleportEvent e) { step(e.getPlayer(), e.getFrom(), e.getTo()); }

    private void step(Player p, Location from, Location to) {
        if (shrines.isEmpty() || to == null) return;
        if (to.getBlockX() == from.getBlockX() && to.getBlockY() == from.getBlockY() && to.getBlockZ() == from.getBlockZ()) return;
        int[] s = shrines.get(key(to.getBlockX(), to.getBlockY(), to.getBlockZ()));
        if (s == null || s[3] != 0) return;
        if (game.state != WizardBattleGame.State.LIVE || !game.isAlive(p.getUniqueId())) return;
        s[3] = 1;
        Block fire = to.getWorld().getBlockAt(s[0], s[1], s[2]);
        if (fire.getBlockData() instanceof Lightable l) { l.setLit(false); fire.setBlockData(l, false); }
        // the cost: half your current health, hunger down to 3 bars
        p.setHealth(Math.max(1.0, p.getHealth() / 2.0));
        p.setFoodLevel(Math.min(p.getFoodLevel(), 6));
        p.setSaturation(0f);
        to.getWorld().playSound(to, Sound.ENTITY_WITHER_SPAWN, 0.6f, 1.6f);
        to.getWorld().spawnParticle(Particle.SOUL, to.clone().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.02);
        String side = game.sideOf.get(p.getUniqueId());
        List<Player> dead = new ArrayList<>();
        if (side != null) {
            for (UUID u : game.sideMembers.getOrDefault(side, List.of())) {
                Player t = Bukkit.getPlayer(u);
                if (t != null && !game.alive.contains(u)) dead.add(t);
            }
        }
        if (!dead.isEmpty()) {
            Player back = dead.get(new Random().nextInt(dead.size()));
            String refused = game.respawn(back, true, ChatColor.DARK_AQUA + "[Soul Altar] " + ChatColor.RESET + game.coloured(p.getUniqueId()) + ChatColor.DARK_AQUA
                    + " sacrificed to bring back " + ChatColor.RESET + game.coloured(back.getUniqueId()) + ChatColor.DARK_AQUA + "!");
            if (refused != null) p.sendMessage(ChatColor.RED + refused);
        } else {
            List<Loot.Stack> reward = Loot.rollCategory(Loot.SACRIFICE_REWARD, new Random());
            StringBuilder sb = new StringBuilder();
            for (Loot.Stack st : reward) {
                ItemStack it = loot.item(st);
                for (ItemStack left : p.getInventory().addItem(it).values()) p.getWorld().dropItem(p.getLocation(), left);
                sb.append(sb.length() > 0 ? ", " : "").append(st.amount()).append("x ").append(st.id().replace('_', ' '));
            }
            p.sendMessage(ChatColor.DARK_AQUA + "[Soul Altar] " + ChatColor.GRAY + "Nobody on your team is dead. The altar rewards you: " + ChatColor.WHITE + sb);
        }
    }

    // ------------------------------------------------------------------ spells

    @EventHandler(priority = EventPriority.HIGH)
    public void onSpell(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack it = e.getItem();
        if (it == null || !it.hasItemMeta()) return;
        String id = it.getItemMeta().getPersistentDataContainer().get(loot.spellKey, PersistentDataType.STRING);
        if (id == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (game.state != WizardBattleGame.State.LIVE || !game.isAlive(p.getUniqueId())) return;
        boolean burst = id.equals("spell_bloom") || id.equals("spell_lift") || id.equals("spell_flare") || id.equals("spell_smoke");
        if (burst) {
            Snowball sb = p.launchProjectile(Snowball.class, p.getEyeLocation().getDirection().multiply(1.2));
            sb.setItem(new ItemStack(it.getType()));
            sb.getPersistentDataContainer().set(loot.spellKey, PersistentDataType.STRING, id);
        } else {
            switch (id) {
                case "spell_quickstep" -> p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 160, 1));
                case "spell_mending" -> p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 1));
                case "spell_vanish" -> p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 120, 0));
                case "spell_spring" -> p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 160, 2));
                case "spell_updraft" -> p.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 20, 1));
                default -> { return; }
            }
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_EVOKER_CAST_SPELL, 0.8f, 1.4f);
            p.getWorld().spawnParticle(Particle.WITCH, p.getLocation().add(0, 1, 0), 20, 0.4, 0.6, 0.4, 0.05);
        }
        it.setAmount(it.getAmount() - 1);
    }

    @EventHandler
    public void onBurst(ProjectileHitEvent e) {
        Projectile pr = e.getEntity();
        String id = pr.getPersistentDataContainer().get(loot.spellKey, PersistentDataType.STRING);
        if (id == null || !(pr.getShooter() instanceof Player shooter)) return;
        Location at = pr.getLocation();
        World w = at.getWorld();
        w.spawnParticle(Particle.WITCH, at, 40, 1.5, 1.0, 1.5, 0.05);
        w.playSound(at, Sound.ENTITY_SPLASH_POTION_BREAK, 1f, 1.2f);
        for (Player t : w.getPlayers()) {
            if (t.getLocation().distanceSquared(at) > 3.5 * 3.5 || t.getGameMode() == GameMode.SPECTATOR) continue;
            boolean friend = game.sameSide(shooter.getUniqueId(), t.getUniqueId());
            switch (id) {
                case "spell_bloom" -> { if (friend) t.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 1)); }
                case "spell_lift" -> { if (!friend) t.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 30, 1)); }
                case "spell_flare" -> { if (!friend) t.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 200, 0)); }
                case "spell_smoke" -> {
                    if (!friend) {
                        t.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 80, 0));
                        t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1));
                    }
                }
                default -> { }
            }
        }
        pr.remove();
    }
}
