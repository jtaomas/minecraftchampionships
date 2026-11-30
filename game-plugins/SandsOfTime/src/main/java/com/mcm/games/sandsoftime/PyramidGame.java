package com.mcm.games.sandsoftime;

import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Chest;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Sands of Time on the converted MCC x Minecraft 15th Anniversary map (game id {@code sandsoftime15}).
 *
 * Everyone runs the same pyramid at once, but every collectible is per player (as on the original server, where each
 * player saw their own copy): coin stacks, Sand of Time (+10 s), keys, key-locked treasure chests and armour podiums.
 * Your own hourglass starts at 2:00. Walk back out of the portal behind the start to keep all your coins; if you die
 * or your hourglass runs dry you keep only 75%. Mobs (the original's zombies, skeletons, spiders, husks, pillagers
 * and evokers) keep spawning around the players; each kill is +3 coins.
 *
 * Gameplay values follow the MCC x Minecraft Reborn reconstruction (GPL-3.0, Howie114514/MCCxMinecraftReborn; logic
 * studied, no code copied) and the map's own entity properties. Everything tunable is in config.yml {@code pyramid.*}.
 */
final class PyramidGame implements McmGame, Listener {
    // ---- fixed map points (block coordinates from the map; see README "Sands of Time: Pyramid")
    private static final double START_X = 2160.25, START_Y = 51.0, START_Z = 79.17;   // entrance hall, facing north
    private static final double LOBBY_X = 2160.0, LOBBY_Y = 61.0, LOBBY_Z = 100.0;     // waiting room above the hall
    /** The purple exit portal behind the start (x 2155..2164, y 51..55, z 86) plus the light-block gap behind it. */
    private static final BoundingBox EXIT = new BoundingBox(2155, 51, 86, 2165, 56, 88);
    /** Everything a spectator may see; anything below MIN_Y is the void. */
    private static final BoundingBox ARENA = new BoundingBox(2088, 18, -18, 2232, 100, 136);
    private static final double MIN_Y = 20;
    private static final int CX0 = 130, CX1 = 139, CZ0 = -2, CZ1 = 8;   // chunks the map covers

    static final String[] KEY_NAMES = {"§fIron Key", "§6Gold Key", "§bDiamond Key", "§5Netherite Key"};
    private static final Color[] KEY_GLOW = {Color.fromRGB(0xE0E0E0), Color.fromRGB(0xFFC832), Color.fromRGB(0x4EE6E6), Color.fromRGB(0x8A4FD0)};

    // ---- config (defaults = the reconstruction's values; README lists which are researched)
    int startSeconds = 120, sandSeconds = 10, hardCap = 600, countdown = 10, exitGrace = 3;
    int killCoins = 3, waveSeconds = 10, mobLifeSeconds = 45, maxMobs = 48;
    int[] coinValues = {30, 5, 20, 30};             // by coin_stack variant 0..3 (reference: 1 -> 5, 2 -> 20, else 30)
    int[] chestValues = {50, 100, 200, 400};        // iron, gold, diamond, netherite chest
    double penalty = 0.25, perCoin = 1.0;

    enum Phase { COUNTDOWN, PLAYING, ENDING }

    static final class Run {
        final UUID id; final String name; final String side;
        boolean active = true, escaped;
        int ticksLeft, coins, finalCoins, kills, sands, stacks, chests, aliveTicks;
        String outcome = "";
        final Set<Integer> got = new HashSet<>();
        long lastHint;
        Run(UUID id, String name, String side) { this.id = id; this.name = name; this.side = side; }
    }

    /** One placed collectible: its map spot and the display entities that a player stops seeing once collected. */
    static final class Pickup {
        final int idx; final PyramidMap.Spot spot; final Location at;
        final List<Entity> shown = new ArrayList<>();
        final List<Display> spin = new ArrayList<>();
        Pickup(int idx, PyramidMap.Spot spot, Location at) { this.idx = idx; this.spot = spot; this.at = at; }
    }

    private final SandsOfTimePlugin plugin;
    private final PyramidMap map;
    private final NamespacedKey keyTag;
    private final Random rnd = new Random();
    private McmGameContext ctx;
    private World world;
    private boolean running;
    private int gen;
    private Phase phase;
    private int count, playSec;
    private SpectatorGuard guard;
    private final List<BukkitTask> tasks = new ArrayList<>();
    private final Map<UUID, Run> runs = new LinkedHashMap<>();
    private final List<Pickup> pickups = new ArrayList<>();
    private final List<Entity> decor = new ArrayList<>();
    private final Map<UUID, Integer> mobs = new LinkedHashMap<>();   // mob -> playSec it was spawned
    private float spinAngle;
    private String endReason = "Sands of Time over";

    PyramidGame(SandsOfTimePlugin plugin) {
        this.plugin = plugin;
        this.map = new PyramidMap(plugin);
        this.keyTag = new NamespacedKey(plugin, "pyramid_key");
    }

    void loadWorld() { world = PyramidMap.load(plugin); }

    @Override public String id() { return "sandsoftime15"; }
    @Override public String displayName() { return "Sands of Time: Pyramid"; }
    @Override public Material icon() { return Material.CHISELED_RED_SANDSTONE; }
    @Override public String description() { return "MCC x Minecraft pyramid: grab coins and sand, then escape before your hourglass runs out."; }
    @Override public boolean useCoreScoreboard() { return true; }
    @Override public String currentMap() { return running ? "mcc15_pyramid" : null; }
    @Override public String currentMapTitle() { return running ? "MCC x Minecraft Pyramid" : null; }

    // ================================================================== lifecycle

    private void readConfig() {
        var c = plugin.getConfig();
        startSeconds = Math.max(5, c.getInt("pyramid.start-seconds", 120));
        sandSeconds = Math.max(0, c.getInt("pyramid.sand-seconds", 10));
        hardCap = Math.max(30, c.getInt("pyramid.hard-cap-seconds", 600));
        countdown = Math.max(1, c.getInt("pyramid.countdown-seconds", 10));
        exitGrace = Math.max(0, c.getInt("pyramid.exit-grace-seconds", 3));
        killCoins = Math.max(0, c.getInt("pyramid.kill-coins", 3));
        waveSeconds = Math.max(2, c.getInt("pyramid.mob-wave-seconds", 10));
        mobLifeSeconds = Math.max(5, c.getInt("pyramid.mob-life-seconds", 45));
        maxMobs = Math.max(0, c.getInt("pyramid.max-mobs", 48));
        penalty = Math.min(1, Math.max(0, c.getDouble("pyramid.death-penalty", 0.25)));
        perCoin = Math.max(0, c.getDouble("pyramid.points-per-coin", 1.0));
        List<Integer> cv = c.getIntegerList("pyramid.coin-stack-values");
        if (cv.size() == 4) for (int i = 0; i < 4; i++) coinValues[i] = cv.get(i);
        List<Integer> ch = c.getIntegerList("pyramid.chest-values");
        if (ch.size() == 4) for (int i = 0; i < 4; i++) chestValues[i] = ch.get(i);
    }

    @Override
    public void start(McmGameContext ctx) {
        if (running) stop();
        if (world == null || Bukkit.getWorld(PyramidMap.WORLD) == null) loadWorld();
        if (world == null) {
            ctx.broadcast("§cSands of Time: Pyramid — the map world '" + PyramidMap.WORLD + "' is not installed.");
            ctx.finish("Map world missing");
            return;
        }
        if (map.spots.isEmpty()) {
            ctx.finish("Map data missing");
            return;
        }
        this.ctx = ctx;
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        readConfig();
        if (guard == null) guard = new SpectatorGuard(plugin, this::spectatorZone);
        running = true;
        gen++;
        runs.clear();
        for (Map.Entry<String, List<Player>> e : ctx.sides().entrySet()) {
            for (Player p : e.getValue()) {
                if (p == null || !p.isOnline()) continue;
                runs.put(p.getUniqueId(), new Run(p.getUniqueId(), p.getName(), e.getKey()));
            }
        }
        if (runs.isEmpty()) {
            running = false;
            ctx.finish("No players");
            return;
        }
        for (int cx = CX0; cx <= CX1; cx++)
            for (int cz = CZ0; cz <= CZ1; cz++) world.addPluginChunkTicket(cx, cz, plugin);
        clearStrayEntities();
        spawnPickups();

        Location lobby = new Location(world, LOBBY_X, LOBBY_Y, LOBBY_Z, 0f, 0f);
        for (Player p : new ArrayList<>(ctx.participants())) {
            reset(p, GameMode.ADVENTURE);
            p.teleport(lobby.clone().add(rnd.nextDouble() * 4 - 2, 0, rnd.nextDouble() * 4 - 2));
            if (!runs.containsKey(p.getUniqueId())) SpectatorGuard.makeSpectator(p, home());
        }
        phase = Phase.COUNTDOWN;
        count = FastTest.secs(countdown);
        playSec = 0;
        ctx.setTimer(count, count, McmGameContext.GAME_STARTING_IN);
        ctx.broadcast("§6§lSands of Time: Pyramid §7(MCC x Minecraft map)");
        ctx.broadcast("§7Collect §6coins§7 and §eSand of Time §7(+" + sandSeconds + "s each) inside the pyramid. Keys open matching treasure chests.");
        ctx.broadcast("§7Walk back out through the §5portal§7 behind the start to keep §aall§7 your coins. Die or run out of time and you keep §c"
                + Math.round((1 - penalty) * 100) + "%§7.");
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::slowTick, 20L, 20L));
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::fastTick, 2L, 2L));
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::spin, 5L, 20L));
        hud();
    }

    @Override
    public void stop() {
        if (!running) return;
        cleanup();
    }

    private void cleanup() {
        running = false;
        gen++;
        phase = null;
        for (BukkitTask t : tasks) t.cancel();
        tasks.clear();
        for (Pickup pk : pickups) for (Entity e : pk.shown) if (e.isValid()) e.remove();
        pickups.clear();
        for (Entity e : decor) if (e.isValid()) e.remove();
        decor.clear();
        removeMobs();
        if (world != null) {
            for (Player p : new ArrayList<>(world.getPlayers())) reset(p, GameMode.SURVIVAL);
            clearStrayEntities();
            world.removePluginChunkTickets(plugin);
        }
        runs.clear();
    }

    /** Removes leftover non-player entities (a crashed previous game, items, arrows). */
    private void clearStrayEntities() {
        if (world == null) return;
        for (Entity e : world.getEntities()) if (!(e instanceof Player)) e.remove();
    }

    private void endGame(String reason) {
        if (phase == Phase.ENDING || !running) return;
        phase = Phase.ENDING;
        for (Run r : runs.values()) if (r.active) finishRun(r, false, "The pyramid sealed shut");
        removeMobs();
        List<Run> order = new ArrayList<>(runs.values());
        order.sort(Comparator.comparingInt((Run r) -> -r.finalCoins));
        ctx.broadcast("§6§lSands of Time: Pyramid §7— " + reason);
        for (int n = 0; n < Math.min(5, order.size()); n++) {
            Run r = order.get(n);
            ctx.broadcast("§e#" + (n + 1) + " §f" + r.name + " §7— §6" + r.finalCoins + " coins §8(" + r.outcome + ")");
        }
        endReason = reason;
        ctx.setTimer(0, 1);
        hud();
        final int g = gen;
        tasks.add(Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (g != gen || !running) return;
            cleanup();
            ctx.finish(endReason);
        }, FastTest.ticks(100L)));
    }

    @Override
    public boolean skipWait() {
        if (!running || ctx == null) return false;
        if (phase == Phase.COUNTDOWN) { count = 0; slowTick(); return true; }
        if (phase == Phase.ENDING) { cleanup(); ctx.finish(endReason); return true; }
        return false;
    }

    @Override public boolean skipRound() { return false; }

    @Override
    public boolean onLateJoin(Player player, McmGameContext context) {
        if (!running || world == null) return false;
        SpectatorGuard.makeSpectator(player, home());
        player.sendMessage("§6Sands of Time: Pyramid §7is in progress — you are spectating.");
        return true;
    }

    // ================================================================== map entities

    private Location home() { return new Location(world, START_X, START_Y + 2, START_Z - 2, 180f, 10f); }

    private SpectatorGuard.Zone spectatorZone(Player p) {
        if (!running || world == null || !p.getWorld().equals(world)) return null;
        return new SpectatorGuard.Zone(world, ARENA, home());
    }

    private void spawnPickups() {
        pickups.clear();
        int i = 0;
        for (PyramidMap.Spot s : map.spots) {
            Location at = new Location(world, s.x(), s.y(), s.z());
            if (s.type().equals("hourglass")) {
                TextDisplay t = world.spawn(at.clone().add(0, 2.6, 0), TextDisplay.class, d -> {
                    d.text(Items.legacy("§6§l⌛ Sands of Time\n§7Grab §eSand §7for §e+" + sandSeconds + "s§7 on your own hourglass\n§7Exit: the §5portal§7 behind the start"));
                    d.setBillboard(Display.Billboard.CENTER);
                    d.setPersistent(false);
                });
                decor.add(t);
                continue;
            }
            Pickup pk = new Pickup(i++, s, at);
            switch (s.type()) {
                case "coin" -> {
                    int v = Math.max(0, Math.min(3, s.variant()));
                    Material m = v == 1 ? Material.GOLD_NUGGET : v == 2 ? Material.GOLD_INGOT : Material.GOLD_BLOCK;
                    float sc = v == 1 ? 0.7f : v == 2 ? 0.8f : 0.45f;
                    pk.spin.add(item(at.clone().add(0, 0.45, 0), new ItemStack(m), sc, null));
                }
                case "sand" -> pk.spin.add(item(at.clone().add(0, 0.45, 0), new ItemStack(Material.SAND), 0.45f, null));
                case "armor" -> {
                    int v = Math.max(0, Math.min(2, s.variant()));
                    Material m = v == 0 ? Material.IRON_CHESTPLATE : v == 1 ? Material.IRON_LEGGINGS : Material.IRON_BOOTS;
                    pk.spin.add(item(at.clone().add(0, 0.9, 0), new ItemStack(m), 0.8f, Color.fromRGB(0xD8D8D8)));
                    decor.add(pedestal(at));
                }
                case "key" -> {
                    int v = Math.max(0, Math.min(3, s.variant()));
                    pk.spin.add(item(at.clone().add(0, 1.0, 0), keyItem(v), 0.75f, KEY_GLOW[v]));
                    decor.add(pedestal(at));
                }
                case "chest" -> {
                    int v = Math.max(0, Math.min(3, s.variant()));
                    Chest cd = (Chest) Material.CHEST.createBlockData();
                    cd.setFacing(org.bukkit.block.BlockFace.SOUTH);
                    BlockDisplay bd = world.spawn(at.clone(), BlockDisplay.class, d -> {
                        d.setBlock(cd);
                        d.setRotation(s.yaw(), 0f);
                        d.setTransformation(new Transformation(new Vector3f(-0.45f, 0f, -0.45f), new AxisAngle4f(),
                                new Vector3f(0.9f, 0.9f, 0.9f), new AxisAngle4f()));
                        d.setGlowing(true);
                        d.setGlowColorOverride(KEY_GLOW[v]);
                        d.setPersistent(false);
                    });
                    pk.shown.add(bd);
                    TextDisplay label = world.spawn(at.clone().add(0, 1.35, 0), TextDisplay.class, d -> {
                        d.text(Items.legacy("§7Treasure §8— needs " + KEY_NAMES[v] + "\n§6+" + chestValues[v] + " coins"));
                        d.setBillboard(Display.Billboard.CENTER);
                        d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.6f, 0.6f, 0.6f), new AxisAngle4f()));
                        d.setPersistent(false);
                    });
                    pk.shown.add(label);
                }
                default -> { continue; }
            }
            pk.shown.addAll(pk.spin);
            pickups.add(pk);
        }
    }

    private ItemDisplay item(Location at, ItemStack st, float scale, Color glow) {
        return world.spawn(at, ItemDisplay.class, d -> {
            d.setItemStack(st);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale, scale, scale), new AxisAngle4f()));
            d.setBillboard(Display.Billboard.FIXED);
            if (glow != null) { d.setGlowing(true); d.setGlowColorOverride(glow); }
            d.setPersistent(false);
        });
    }

    private BlockDisplay pedestal(Location at) {
        return world.spawn(at.clone(), BlockDisplay.class, d -> {
            d.setBlock(Material.CHISELED_SANDSTONE.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(-0.25f, 0f, -0.25f), new AxisAngle4f(),
                    new Vector3f(0.5f, 0.55f, 0.5f), new AxisAngle4f()));
            d.setPersistent(false);
        });
    }

    /** Collectibles turn a quarter turn per second (interpolated client-side). */
    private void spin() {
        if (!running) return;
        spinAngle += (float) (Math.PI / 2);
        for (Pickup pk : pickups) {
            for (Display d : pk.spin) {
                if (!d.isValid()) continue;
                Transformation t = d.getTransformation();
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(20);
                d.setTransformation(new Transformation(t.getTranslation(), new org.joml.Quaternionf(new AxisAngle4f(spinAngle, 0, 1, 0)), t.getScale(), t.getRightRotation()));
            }
        }
    }

    ItemStack keyItem(int tier) {
        ItemStack st = new ItemStack(Material.TRIAL_KEY);
        ItemMeta m = st.getItemMeta();
        m.displayName(Items.legacy(KEY_NAMES[tier]));
        m.lore(List.of(Items.legacy("§7Opens a treasure chest that needs a " + KEY_NAMES[tier])));
        m.setCustomModelData(15001 + tier);   // optional resource-pack model (key_iron/gold/diamond/netherite)
        m.getPersistentDataContainer().set(keyTag, PersistentDataType.INTEGER, tier);
        m.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        st.setItemMeta(m);
        return st;
    }

    private boolean takeKey(Player p, int tier) {
        PlayerInventory inv = p.getInventory();
        for (int s = 0; s < inv.getSize(); s++) {
            ItemStack it = inv.getItem(s);
            if (it == null || !it.hasItemMeta()) continue;
            Integer t = it.getItemMeta().getPersistentDataContainer().get(keyTag, PersistentDataType.INTEGER);
            if (t != null && t == tier) {
                it.setAmount(it.getAmount() - 1);
                inv.setItem(s, it.getAmount() <= 0 ? null : it);
                return true;
            }
        }
        return false;
    }

    private boolean hasKey(Player p, int tier) {
        for (ItemStack it : p.getInventory().getContents()) {
            if (it == null || !it.hasItemMeta()) continue;
            Integer t = it.getItemMeta().getPersistentDataContainer().get(keyTag, PersistentDataType.INTEGER);
            if (t != null && t == tier) return true;
        }
        return false;
    }

    // ================================================================== ticking

    private void slowTick() {
        if (!running) return;
        if (phase == Phase.COUNTDOWN) {
            if (count > 0) {
                McmFx.countdownTitle(online(), "Starting in", count);
                for (Player p : online()) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f);
                ctx.setTimer(count, FastTest.secs(countdown), McmGameContext.GAME_STARTING_IN);
                count--;
                return;
            }
            go();
            return;
        }
        if (phase != Phase.PLAYING) return;
        playSec++;
        int left = hardCap - playSec;
        ctx.setTimer(Math.max(0, left), hardCap, "PYRAMID SEALS IN");
        if (playSec % waveSeconds == 0) mobWave();
        ageMobs();
        hud();
        if (left == 60 || left == 30) ctx.broadcast("§6Sands of Time: Pyramid §7— the pyramid seals in §c" + left + "s§7!");
        if (left <= 0) { endGame("The pyramid has sealed shut!"); return; }
        boolean anyActive = false;
        for (Run r : runs.values()) if (r.active) { anyActive = true; break; }
        if (!anyActive) endGame("Everyone is out of the pyramid.");
    }

    private void go() {
        phase = Phase.PLAYING;
        playSec = 0;
        Location start = new Location(world, START_X, START_Y, START_Z, 180f, 0f);
        for (Run r : runs.values()) {
            Player p = Bukkit.getPlayer(r.id);
            if (p == null || !p.isOnline()) { r.active = false; r.outcome = "left"; continue; }
            r.ticksLeft = startSeconds * 20;
            reset(p, GameMode.ADVENTURE);
            giveKit(p);
            p.teleport(start.clone().add(rnd.nextDouble() * 6 - 3, 0, rnd.nextDouble() * 2 - 1));
            p.clearTitle();
            McmFx.title(p, Title.title(Items.legacy("§6§lGO!"), Items.legacy("§7Your hourglass: §e" + fmt(startSeconds)),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(1200), Duration.ofMillis(400))));
            p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.5f, 1.6f);
        }
        ctx.setTimer(hardCap, hardCap, "PYRAMID SEALS IN");
        hud();
    }

    private void giveKit(Player p) {
        PlayerInventory inv = p.getInventory();
        ItemStack sword = new ItemStack(Material.STONE_SWORD);
        ItemMeta m = sword.getItemMeta();
        m.setUnbreakable(true);
        sword.setItemMeta(m);
        inv.setItem(0, sword);
        inv.setChestplate(unbreakable(Material.LEATHER_CHESTPLATE));
        inv.setLeggings(unbreakable(Material.LEATHER_LEGGINGS));
        inv.setBoots(unbreakable(Material.LEATHER_BOOTS));
    }

    private static ItemStack unbreakable(Material m) {
        ItemStack st = new ItemStack(m);
        ItemMeta meta = st.getItemMeta();
        meta.setUnbreakable(true);
        st.setItemMeta(meta);
        return st;
    }

    private void fastTick() {
        if (!running || phase != Phase.PLAYING) return;
        for (Run r : runs.values()) {
            if (!r.active) continue;
            Player p = Bukkit.getPlayer(r.id);
            if (p == null || !p.isOnline()) continue;
            if (!p.getWorld().equals(world)) { finishRun(r, false, "Left the pyramid"); continue; }
            r.ticksLeft -= 2;
            r.aliveTicks += 2;
            int sec = (r.ticksLeft + 19) / 20;
            if (r.ticksLeft % 20 == 0 || r.ticksLeft % 20 == 1) {
                if (sec == 30 || sec == 20 || sec == 10) {
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, sec == 10 ? 1.4f : 0.9f);
                    McmFx.title(p, Title.title(Items.legacy(""), Items.legacy("§e⌛ " + sec + "s §7left — get to the exit portal!"),
                            Title.Times.times(Duration.ZERO, Duration.ofMillis(1200), Duration.ofMillis(300))));
                } else if (sec < 10 && sec > 0) {
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 0.8f);
                }
            }
            if (r.ticksLeft <= 0) { finishRun(r, false, "Hourglass ran dry"); continue; }
            Location l = p.getLocation();
            if (l.getY() < MIN_Y) { finishRun(r, false, "Fell into the void"); continue; }
            if (EXIT.contains(l.getX(), l.getY(), l.getZ())) {
                if (r.aliveTicks >= exitGrace * 20) { finishRun(r, true, "Escaped"); continue; }
                p.setVelocity(new Vector(0, 0.1, -0.6));
            }
            for (Pickup pk : pickups) {
                if (r.got.contains(pk.idx)) continue;
                double dx = l.getX() - pk.at.getX(), dz = l.getZ() - pk.at.getZ(), dy = l.getY() - pk.at.getY();
                double reach = pk.spot.type().equals("chest") ? 1.6 : 1.1;
                if (dx * dx + dz * dz > reach * reach || dy < -1.4 || dy > 1.3) continue;
                collect(p, r, pk);
            }
            if (r.ticksLeft % 10 < 2) actionBar(p, r);
        }
    }

    private void collect(Player p, Run r, Pickup pk) {
        PyramidMap.Spot s = pk.spot;
        switch (s.type()) {
            case "coin" -> {
                int v = coinValues[Math.max(0, Math.min(3, s.variant()))];
                r.coins += v; r.stacks++;
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, v >= 20 ? 1.0f : 1.4f);
                McmFx.actionBar(p, Items.legacy("§6+" + v + " coins"));
            }
            case "sand" -> {
                r.ticksLeft += sandSeconds * 20; r.sands++;
                p.playSound(p.getLocation(), Sound.BLOCK_SAND_PLACE, 1f, 1.2f);
                p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.4f);
                p.spawnParticle(Particle.FALLING_DUST, pk.at.clone().add(0, 0.6, 0), 12, 0.25, 0.25, 0.25, Material.SAND.createBlockData());
                McmFx.actionBar(p, Items.legacy("§e+" + sandSeconds + "s §7on your hourglass §8(§e" + fmt((r.ticksLeft + 19) / 20) + "§8)"));
            }
            case "key" -> {
                int v = Math.max(0, Math.min(3, s.variant()));
                p.getInventory().addItem(keyItem(v));
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, v == 3 ? 0.8f : 1.5f);
                McmFx.title(p, Title.title(Items.legacy(""), Items.legacy("§7You found a " + KEY_NAMES[v]),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(1200), Duration.ofMillis(300))));
            }
            case "armor" -> {
                int v = Math.max(0, Math.min(2, s.variant()));
                PlayerInventory inv = p.getInventory();
                if (v == 0) inv.setChestplate(unbreakable(Material.IRON_CHESTPLATE));
                else if (v == 1) inv.setLeggings(unbreakable(Material.IRON_LEGGINGS));
                else inv.setBoots(unbreakable(Material.IRON_BOOTS));
                p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_IRON, 1f, 1f);
                McmFx.title(p, Title.title(Items.legacy(""), Items.legacy("§7Armour upgraded!"),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(1000), Duration.ofMillis(300))));
            }
            case "chest" -> {
                int v = Math.max(0, Math.min(3, s.variant()));
                if (!hasKey(p, v)) {
                    long now = System.currentTimeMillis();
                    if (now - r.lastHint > 2500) {
                        r.lastHint = now;
                        McmFx.actionBar(p, Items.legacy("§cLocked §7— this chest needs a " + KEY_NAMES[v]));
                        p.playSound(p.getLocation(), Sound.BLOCK_CHEST_LOCKED, 1f, 1f);
                    }
                    return;
                }
                takeKey(p, v);
                int c = chestValues[v];
                r.coins += c; r.chests++;
                p.playSound(p.getLocation(), Sound.BLOCK_CHEST_OPEN, 1f, 1f);
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
                p.spawnParticle(Particle.WAX_OFF, pk.at.clone().add(0, 0.8, 0), 20, 0.4, 0.3, 0.4, 0.5);
                McmFx.title(p, Title.title(Items.legacy(""), Items.legacy("§6Treasure! §e+" + c + " coins"),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(1200), Duration.ofMillis(300))));
            }
            default -> { return; }
        }
        r.got.add(pk.idx);
        for (Entity e : pk.shown) if (e.isValid()) p.hideEntity(plugin, e);
    }

    private void finishRun(Run r, boolean escaped, String why) {
        if (!r.active) return;
        r.active = false;
        r.escaped = escaped;
        int lost = escaped ? 0 : (int) Math.ceil(r.coins * penalty);
        r.finalCoins = Math.max(0, r.coins - lost);
        r.outcome = escaped ? "escaped" : why.toLowerCase();
        if (ctx != null && r.finalCoins > 0 && perCoin > 0) {
            ctx.addCoins(r.id, r.finalCoins * perCoin, escaped ? "Escaped the pyramid with " + r.finalCoins + " coins"
                    : "Pyramid: kept " + r.finalCoins + " of " + r.coins + " coins (" + why + ")");
        }
        Player p = Bukkit.getPlayer(r.id);
        if (p != null && p.isOnline()) {
            String sub = escaped ? "§aYou escaped with §6" + r.finalCoins + " coins"
                    : "§c" + why + " §7— you keep §6" + r.finalCoins + "§7 of §6" + r.coins;
            McmFx.title(p, Title.title(Items.legacy(escaped ? "§a§lESCAPED!" : "§c§lRUN OVER"), Items.legacy(sub),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(2500), Duration.ofMillis(500))));
            p.sendMessage("§6Sands of Time: Pyramid §7— " + (escaped ? "§aescaped" : "§c" + why.toLowerCase())
                    + "§7. Coins §6" + r.coins + (lost > 0 ? " §7(-" + lost + ")" : "") + " §7→ §6" + r.finalCoins
                    + "§7. Sand " + r.sands + ", stacks " + r.stacks + ", chests " + r.chests + ", kills " + r.kills + ".");
            p.playSound(p.getLocation(), escaped ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_WITHER_HURT, 0.8f, 1f);
            final UUID id = r.id;
            Bukkit.getScheduler().runTask(plugin, () -> {
                Player q = Bukkit.getPlayer(id);
                if (q != null && running) SpectatorGuard.makeSpectator(q, home());
            });
        }
        if (ctx != null) ctx.broadcast("§f" + r.name + " §7" + (escaped ? "§aescaped§7" : why.toLowerCase()) + " — §6" + r.finalCoins + " coins");
    }

    private void actionBar(Player p, Run r) {
        int sec = Math.max(0, (r.ticksLeft + 19) / 20);
        McmFx.actionBar(p, Items.legacy("§6⛃ " + r.coins + "    " + (sec <= 30 ? "§c" : "§e") + "⌛ " + fmt(sec)));
    }

    private void hud() {
        if (ctx == null) return;
        int in = 0, out = 0;
        for (Run r : runs.values()) if (r.active) in++; else out++;
        List<Run> order = new ArrayList<>(runs.values());
        order.sort(Comparator.comparingInt((Run r) -> -(r.active ? r.coins : r.finalCoins)));
        List<String> lines = new ArrayList<>();
        lines.add("§eInside: §f" + in + "  §aOut: §f" + out);
        for (int n = 0; n < Math.min(5, order.size()); n++) {
            Run r = order.get(n);
            String st = r.active ? "§e" + fmt(Math.max(0, r.ticksLeft / 20)) : r.escaped ? "§a✔" : "§c✖";
            lines.add("§f" + (n + 1) + ". " + r.name + " §6" + (r.active ? r.coins : r.finalCoins) + " " + st);
        }
        ctx.setSidebarLines(lines);
    }

    // ================================================================== mobs

    private static final EntityType[] ANY = {EntityType.ZOMBIE, EntityType.SKELETON, EntityType.SPIDER};

    private void mobWave() {
        if (maxMobs <= 0 || map.anchors.isEmpty()) return;
        List<Player> inside = new ArrayList<>();
        for (Run r : runs.values()) {
            Player p = r.active ? Bukkit.getPlayer(r.id) : null;
            if (p != null && p.getWorld().equals(world)) inside.add(p);
        }
        if (inside.isEmpty()) return;
        mobs.keySet().removeIf(id -> { Entity e = Bukkit.getEntity(id); return e == null || !e.isValid(); });
        int cap = Math.min(maxMobs, 6 + 2 * inside.size());
        int want = Math.min(cap - mobs.size(), Math.min(6, 2 + inside.size() / 3));
        for (int n = 0; n < want; n++) {
            PyramidMap.Anchor a = pickAnchor(inside);
            if (a == null) break;
            EntityType t = a.type().equals("ANY") ? ANY[rnd.nextInt(ANY.length)] : EntityType.valueOf(a.type());
            Location loc = new Location(world, a.x() + 0.5, a.y(), a.z() + 0.5, rnd.nextFloat() * 360f, 0f);
            Entity e = world.spawnEntity(loc, t, CreatureSpawnEvent.SpawnReason.CUSTOM, en -> {
                en.setPersistent(false);
                if (en instanceof LivingEntity le) { le.setRemoveWhenFarAway(false); le.setCanPickupItems(false); }
                if (en instanceof Zombie z) { z.setAdult(); z.setShouldBurnInDay(false); }
                if (en instanceof AbstractSkeleton sk) sk.setShouldBurnInDay(false);
                if (en instanceof Mob m && m.getEquipment() != null) {
                    for (EquipmentSlot sl : EquipmentSlot.values()) {
                        try { m.getEquipment().setDropChance(sl, 0f); } catch (IllegalArgumentException ignored) { }
                    }
                }
            });
            mobs.put(e.getUniqueId(), playSec);
            if (plugin.getConfig().getBoolean("pyramid.debug", false))
                plugin.getLogger().info("Pyramid: spawned " + t + " at " + a.x() + " " + a.y() + " " + a.z());
            world.spawnParticle(Particle.CLOUD, loc.clone().add(0, 1, 0), 8, 0.3, 0.5, 0.3, 0.02);
        }
    }

    /** A random anchor 10-36 blocks from some player inside, and never within 8 blocks of the start/exit. */
    private PyramidMap.Anchor pickAnchor(List<Player> inside) {
        for (int tries = 0; tries < 30; tries++) {
            PyramidMap.Anchor a = map.anchors.get(rnd.nextInt(map.anchors.size()));
            double sx = a.x() - START_X, sz = a.z() - START_Z;
            if (sx * sx + sz * sz < 64 && Math.abs(a.y() - START_Y) < 4) continue;
            double best = Double.MAX_VALUE;
            for (Player p : inside) {
                Location l = p.getLocation();
                double dx = l.getX() - a.x(), dy = l.getY() - a.y(), dz = l.getZ() - a.z();
                best = Math.min(best, dx * dx + dy * dy * 4 + dz * dz);
            }
            if (best >= 100 && best <= 36 * 36) return a;
        }
        return null;
    }

    /** Mobs live mobLifeSeconds, longer while a player is close (they are mid-fight). */
    private void ageMobs() {
        mobs.entrySet().removeIf(en -> {
            Entity e = Bukkit.getEntity(en.getKey());
            if (e == null || !e.isValid()) return true;
            if (playSec - en.getValue() < mobLifeSeconds) return false;
            for (Player p : e.getWorld().getPlayers()) {
                Run r = runs.get(p.getUniqueId());
                if (r != null && r.active && p.getLocation().distanceSquared(e.getLocation()) < 144) return false;
            }
            e.getWorld().spawnParticle(Particle.CLOUD, e.getLocation().add(0, 1, 0), 6, 0.3, 0.5, 0.3, 0.02);
            e.remove();
            return true;
        });
    }

    private void removeMobs() {
        for (UUID id : mobs.keySet()) { Entity e = Bukkit.getEntity(id); if (e != null) e.remove(); }
        mobs.clear();
    }

    // ================================================================== helpers

    private Run activeRun(Player p) {
        Run r = runs.get(p.getUniqueId());
        return r != null && r.active ? r : null;
    }

    private boolean inWorld(World w) { return running && world != null && world.equals(w); }

    private List<Player> online() {
        List<Player> out = new ArrayList<>();
        for (Run r : runs.values()) { Player p = Bukkit.getPlayer(r.id); if (p != null && p.isOnline()) out.add(p); }
        return out;
    }

    static String fmt(int s) { return (s / 60) + ":" + String.format("%02d", s % 60); }

    private static void reset(Player p, GameMode mode) {
        p.getInventory().clear();
        p.setItemOnCursor(null);
        AttributeInstance a = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        p.setHealth(Math.max(1.0, a == null ? 20.0 : a.getValue()));
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setFoodLevel(20);
        p.setSaturation(5f);
        for (PotionEffect pe : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(pe.getType());
        p.setGameMode(mode);
    }

    // ================================================================== listeners

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!inWorld(e.getEntity().getWorld()) || !(e.getEntity() instanceof Player p)) return;
        Run r = activeRun(p);
        if (r == null || phase != Phase.PLAYING) { e.setCancelled(true); return; }
        if (e instanceof EntityDamageByEntityEvent ed) {
            Entity d = ed.getDamager();
            if (d instanceof Projectile pr && pr.getShooter() instanceof Entity sh) d = sh;
            if (d instanceof Player) { e.setCancelled(true); return; }   // no PvP
        }
        if (p.getHealth() - e.getFinalDamage() <= 0) {
            e.setCancelled(true);
            String why = switch (e.getCause()) {
                case LAVA, FIRE, FIRE_TICK, HOT_FLOOR -> "Burned";
                case FALL -> "Fell";
                case VOID -> "Fell into the void";
                default -> "Died";
            };
            String by = e instanceof EntityDamageByEntityEvent ed2 ? " by " + ed2.getDamager().getType() : "";
            plugin.getLogger().info("Pyramid: " + p.getName() + " run over (" + e.getCause() + by + ") with " + r.coins + " coins");
            p.getWorld().spawnParticle(Particle.POOF, p.getLocation().add(0, 1, 0), 20, 0.3, 0.6, 0.3, 0.02);
            finishRun(r, false, why);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        if (!inWorld(p.getWorld())) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        e.setKeepInventory(true);
        Run r = activeRun(p);
        if (r != null) finishRun(r, false, "Died");
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent e) {
        if (!running || world == null || !runs.containsKey(e.getPlayer().getUniqueId())) return;
        e.setRespawnLocation(home());
        Bukkit.getScheduler().runTask(plugin, () -> { if (running) SpectatorGuard.makeSpectator(e.getPlayer(), home()); });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onMobDeath(EntityDeathEvent e) {
        if (e instanceof PlayerDeathEvent || !inWorld(e.getEntity().getWorld())) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        mobs.remove(e.getEntity().getUniqueId());
        Player k = e.getEntity().getKiller();
        Run r = k == null ? null : activeRun(k);
        if (r != null && killCoins > 0) {
            r.coins += killCoins; r.kills++;
            McmFx.actionBar(k, Items.legacy("§6+" + killCoins + " coins §7(kill)"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTarget(EntityTargetEvent e) {
        if (!inWorld(e.getEntity().getWorld())) return;
        if (e.getTarget() instanceof Player p && activeRun(p) == null) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!inWorld(e.getLocation().getWorld())) return;
        // evokers' vexes fly through the pyramid walls; the original showed fangs only
        if (e.getEntityType() == EntityType.VEX) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onFood(FoodLevelChangeEvent e) {
        if (inWorld(e.getEntity().getWorld())) { e.setCancelled(true); e.getEntity().setFoodLevel(20); }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(BlockPlaceEvent e) { if (inWorld(e.getBlock().getWorld())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent e) { if (inWorld(e.getBlock().getWorld())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (!inWorld(e.getPlayer().getWorld()) || e.getClickedBlock() == null) return;
        if (e.getAction() == Action.PHYSICAL) {
            Material m = e.getClickedBlock().getType();
            if (m == Material.FARMLAND || m == Material.TURTLE_EGG) e.setCancelled(true);
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block b = e.getClickedBlock();
        Material m = b.getType();
        // map props stay as they are: containers, books, cake, pots, flower pots
        if (b.getState() instanceof org.bukkit.inventory.InventoryHolder || m == Material.CHISELED_BOOKSHELF || m == Material.CAKE
                || m == Material.DECORATED_POT || m.name().startsWith("POTTED_") || m == Material.FLOWER_POT
                || m.name().endsWith("CANDLE") || m == Material.LECTERN) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPortal(PlayerPortalEvent e) { if (inWorld(e.getFrom().getWorld())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityPortal(EntityPortalEvent e) { if (inWorld(e.getFrom().getWorld())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPickup(EntityPickupItemEvent e) { if (inWorld(e.getEntity().getWorld())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent e) { if (inWorld(e.getPlayer().getWorld())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onChangeBlock(EntityChangeBlockEvent e) { if (inWorld(e.getBlock().getWorld())) e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGH)
    public void onExplode(EntityExplodeEvent e) { if (inWorld(e.getLocation().getWorld())) e.blockList().clear(); }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (!running) return;
        Run r = activeRun(e.getPlayer());
        if (r != null && phase == Phase.PLAYING) finishRun(r, false, "Left the game");
        else if (r != null) { r.active = false; r.outcome = "left"; }
    }
}
