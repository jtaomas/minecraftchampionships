package com.mcm.games.meltdown.mcc15;

import com.mcm.api.McmBuild;
import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import com.mcm.api.McmSpectator;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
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
import org.bukkit.block.data.Lightable;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Blaze;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Meltdown as played in the MCC x Minecraft 15th Anniversary Party (Bedrock, 2024), on the converted facility map.
 *
 * <p>Everyone starts in the small start room. Each room has a timer; when it gets low the room's exit door opens,
 * warning lights come on and the room melts away section by section (blocks turn to magma, then vanish into the lava
 * below). Get through the open door into the next room before your room is gone. Monsters pour out of the spawners
 * while a room is still sealed: shoot them with the bow to freeze them, then punch them to shatter them for coins.
 * Escape all 7 meltdowns and walk out of the facility exit to finish.
 */
public final class Md15Game implements McmGame {
    public enum Phase { IDLE, LOADING, COUNTDOWN, RUNNING, ENDING }

    static final String RUN_WORLD = "mcc15_meltdown_run";
    static final String MOB_TAG = "md15_mob";

    private final JavaPlugin plugin;
    final NamespacedKey roomKey;
    final NamespacedKey itemKey;

    // ---- config
    private String templateName = "mcc15_meltdown";
    private int countdownSeconds = 10;
    private int firstRoomSeconds = 30;
    private int roomSeconds = 105;
    private int meltLead = 31;
    private int warnAt = 30;
    private int dangerAt = 15;
    private int spawnInterval = 10;
    private int maxMobsPerRoom = 40;
    private int freezeSeconds = 10;
    private double mobDamage = 3.0;
    private int hardCapSeconds = 1500;
    private boolean packSounds = false;
    private boolean debug = false;
    double coinsRoom = 10, coinsEscape = 30, coinsShatter = 3;

    // ---- state
    McmGameContext ctx;
    Phase phase = Phase.IDLE;
    World world;
    private final Random rng = new Random();
    private BukkitTask secondTask, fastTask, endTask;
    private boolean finished = true;
    private int countdown;
    private int elapsed;
    final Md15Room[] rooms = new Md15Room[Md15Map.ROOM_COUNT];
    private final List<BukkitTask> meltTasks = new ArrayList<>();

    final Map<UUID, String> sideOf = new HashMap<>();
    final Map<String, List<UUID>> sideMembers = new LinkedHashMap<>();
    final Map<UUID, String> names = new HashMap<>();
    /** Still inside the facility. */
    final Set<UUID> alive = new LinkedHashSet<>();
    final Set<UUID> escaped = new LinkedHashSet<>();
    /** Room each player is in (0..7), by the doors they walked through. */
    final Map<UUID, Integer> roomOf = new HashMap<>();
    final Map<UUID, Integer> shattered = new HashMap<>();
    final Map<UUID, Double> coinsEarned = new HashMap<>();
    private final Map<String, Color> sideColor = new HashMap<>();
    private int initialPlayers;

    /** Frozen mob -> ice display + thaw time (elapsed tick count, in seconds). */
    static final class Frozen {
        final BlockDisplay ice;
        int thawAt;
        Frozen(BlockDisplay ice, int thawAt) { this.ice = ice; this.thawAt = thawAt; }
    }
    final Map<UUID, Frozen> frozen = new HashMap<>();

    public Md15Game(JavaPlugin plugin) {
        this.plugin = plugin;
        this.roomKey = new NamespacedKey(plugin, "md15_room");
        this.itemKey = new NamespacedKey(plugin, "md15_item");
    }

    @Override public String id() { return "meltdown15"; }
    @Override public String displayName() { return "Meltdown (15th Anniversary)"; }
    @Override public Material icon() { return Material.MAGMA_BLOCK; }
    @Override public String description() { return "Escape 7 melting rooms. Freeze monsters with your bow, then punch them!"; }
    @Override public boolean useCoreScoreboard() { return true; }
    @Override public String currentMap() { return phase == Phase.IDLE ? null : "mcc15_facility"; }
    @Override public String currentMapTitle() { return phase == Phase.IDLE ? null : "MCC x Minecraft Facility"; }

    // ================================================================== lifecycle

    @Override
    public void start(McmGameContext ctx) {
        if (phase != Phase.IDLE) stop();
        this.ctx = ctx;
        this.finished = false;
        loadConfig();
        resetState();

        Map<String, List<Player>> sides = ctx.sides();
        for (Map.Entry<String, List<Player>> e : sides.entrySet()) {
            List<UUID> ids = new ArrayList<>();
            for (Player p : e.getValue()) {
                if (p == null || !p.isOnline()) continue;
                ids.add(p.getUniqueId());
                sideOf.put(p.getUniqueId(), e.getKey());
            }
            if (!ids.isEmpty()) sideMembers.put(e.getKey(), ids);
        }
        for (Player p : new ArrayList<>(ctx.participants())) {
            if (sideOf.containsKey(p.getUniqueId())) continue;
            String key = "SOLO:" + p.getUniqueId();
            sideMembers.put(key, new ArrayList<>(List.of(p.getUniqueId())));
            sideOf.put(p.getUniqueId(), key);
        }
        for (UUID id : sideOf.keySet()) {
            Player p = Bukkit.getPlayer(id);
            names.put(id, p == null ? "?" : p.getName());
            alive.add(id);
            roomOf.put(id, 0);
        }
        initialPlayers = alive.size();
        for (String side : sideMembers.keySet()) {
            ChatColor cc = side.startsWith("TEAM:") ? ctx.teamColor(side.substring(5)) : null;
            sideColor.put(side, cc == null ? Color.WHITE : McmFx.colorOf(cc));
        }
        if (initialPlayers == 0) {
            phase = Phase.ENDING;
            Bukkit.getScheduler().runTask(plugin, () -> finishOnce("No players"));
            return;
        }

        phase = Phase.LOADING;
        world = prepareWorld();
        if (world == null) {
            phase = Phase.ENDING;
            ctx.broadcast("§cMeltdown: the facility map (" + templateName + ") is missing on this server.");
            Bukkit.getScheduler().runTask(plugin, () -> finishOnce("Meltdown map missing"));
            return;
        }
        for (int i = 0; i < rooms.length; i++) rooms[i] = new Md15Room(i);
        scanLamps();
        beginCountdown();
    }

    @Override
    public void stop() {
        cancelTasks();
        if (phase != Phase.IDLE) cleanupPlayers();
        phase = Phase.IDLE;
        finished = true;
        scheduleWorldUnload();
    }

    @Override
    public boolean skipWait() {
        if (phase == Phase.COUNTDOWN && countdown > 1) { countdown = 1; return true; }
        // skip the sealed part of the front room: open its door now
        if (phase == Phase.RUNNING) {
            Md15Room r = frontRoom();
            if (r != null && r.state == Md15Room.State.ACTIVE && r.restSeconds > meltLead) { r.restSeconds = meltLead + 1; return true; }
        }
        return false;
    }

    private void loadConfig() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        ConfigurationSection c = plugin.getConfig().getConfigurationSection("mcc15");
        if (c == null) return;
        templateName = c.getString("template-world", templateName);
        countdownSeconds = Math.max(1, c.getInt("countdown-seconds", countdownSeconds));
        firstRoomSeconds = Math.max(5, c.getInt("first-room-seconds", firstRoomSeconds));
        roomSeconds = Math.max(35, c.getInt("room-seconds", roomSeconds));
        meltLead = Math.max(20, c.getInt("melt-lead-seconds", meltLead));
        warnAt = Math.min(meltLead, c.getInt("warning-at-seconds", warnAt));
        dangerAt = Math.max(0, c.getInt("danger-at-seconds", dangerAt));
        spawnInterval = Math.max(2, c.getInt("spawn-interval-seconds", spawnInterval));
        maxMobsPerRoom = Math.max(0, c.getInt("max-mobs-per-room", maxMobsPerRoom));
        freezeSeconds = Math.max(1, c.getInt("freeze-seconds", freezeSeconds));
        mobDamage = Math.max(0, c.getDouble("mob-damage", mobDamage));
        hardCapSeconds = Math.max(120, c.getInt("hard-cap-seconds", hardCapSeconds));
        packSounds = c.getBoolean("pack-sounds", packSounds);
        debug = c.getBoolean("debug", false);
        coinsRoom = Math.max(0, c.getDouble("coins.room", coinsRoom));
        coinsEscape = Math.max(0, c.getDouble("coins.escape", coinsEscape));
        coinsShatter = Math.max(0, c.getDouble("coins.shatter", coinsShatter));
    }

    private void resetState() {
        sideOf.clear(); sideMembers.clear(); names.clear(); alive.clear(); escaped.clear(); roomOf.clear();
        shattered.clear(); coinsEarned.clear(); sideColor.clear(); frozen.clear();
        elapsed = 0; countdown = countdownSeconds;
        for (int i = 0; i < rooms.length; i++) rooms[i] = null;
    }

    private void cancelTasks() {
        if (secondTask != null) { secondTask.cancel(); secondTask = null; }
        if (fastTask != null) { fastTask.cancel(); fastTask = null; }
        if (endTask != null) { endTask.cancel(); endTask = null; }
        for (BukkitTask t : meltTasks) t.cancel();
        meltTasks.clear();
    }

    private void finishOnce(String reason) {
        if (finished) return;
        finished = true;
        cancelTasks();
        cleanupPlayers();
        phase = Phase.IDLE;
        McmGameContext c = ctx;
        if (c != null) c.finish(reason);
        scheduleWorldUnload();
    }

    // ================================================================== world

    /** Copies the converted template world to a fresh run world and loads it (void generator around it). */
    private World prepareWorld() {
        File container = Bukkit.getWorldContainer();
        Path template = new File(container, templateName).toPath();
        if (!Files.isRegularFile(template.resolve("level.dat")) || !Files.isDirectory(template.resolve("region"))) {
            plugin.getLogger().severe("Meltdown 15: template world missing at " + template.toAbsolutePath());
            return null;
        }
        World old = Bukkit.getWorld(RUN_WORLD);
        if (old != null) {
            Location out = lobbyOrSpawn();
            for (Player p : old.getPlayers()) if (out != null) p.teleport(out);
            if (!Bukkit.unloadWorld(old, false)) {
                plugin.getLogger().severe("Meltdown 15: could not unload the previous run world");
                return null;
            }
        }
        Path run = new File(container, RUN_WORLD).toPath();
        try {
            deleteTree(run);
            copyTree(template, run);
        } catch (IOException e) {
            plugin.getLogger().severe("Meltdown 15: could not copy the template world: " + e);
            return null;
        }
        World w = McmBuild.voidWorld(RUN_WORLD);
        if (w == null) return null;
        w.setAutoSave(false);
        w.setGameRule(GameRule.KEEP_INVENTORY, true);
        w.setGameRule(GameRule.DO_TILE_DROPS, false);
        w.setGameRule(GameRule.DO_ENTITY_DROPS, false);
        w.setGameRule(GameRule.DO_MOB_LOOT, false);
        w.setGameRule(GameRule.NATURAL_REGENERATION, true);
        w.setGameRule(GameRule.FALL_DAMAGE, true);
        w.setGameRule(GameRule.SHOW_DEATH_MESSAGES, false);
        w.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
        w.setGameRule(GameRule.SPECTATORS_GENERATE_CHUNKS, false);
        w.setDifficulty(Difficulty.NORMAL);
        w.setPVP(false);
        w.setSpawnLocation((int) Md15Map.START_X, (int) Md15Map.START_Y, (int) Md15Map.START_Z);
        Md15Map.Box a = Md15Map.ARENA;
        for (int cx = a.x1() >> 4; cx <= a.x2() >> 4; cx++)
            for (int cz = a.z1() >> 4; cz <= a.z2() >> 4; cz++) w.addPluginChunkTicket(cx, cz, plugin);
        for (Entity e : w.getEntities()) if (!(e instanceof Player)) e.remove();
        return w;
    }

    private void scheduleWorldUnload() {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (phase != Phase.IDLE) return;  // a new game started in the meantime
            World w = Bukkit.getWorld(RUN_WORLD);
            if (w == null) return;
            Location out = lobbyOrSpawn();
            for (Player p : w.getPlayers()) if (out != null) p.teleport(out);
            w.removePluginChunkTickets(plugin);
            Bukkit.unloadWorld(w, false);
            world = null;
        }, 100L);
    }

    private static void copyTree(Path from, Path to) throws IOException {
        try (Stream<Path> s = Files.walk(from)) {
            for (Path src : (Iterable<Path>) s::iterator) {
                Path rel = from.relativize(src);
                String n = rel.getFileName() == null ? "" : rel.getFileName().toString();
                if (n.equals("uid.dat") || n.equals("session.lock")) continue;
                Path dst = to.resolve(rel.toString());
                if (Files.isDirectory(src)) Files.createDirectories(dst);
                else Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (Stream<Path> s = Files.walk(root)) {
            for (Path p : (Iterable<Path>) s.sorted(Comparator.reverseOrder())::iterator) Files.deleteIfExists(p);
        }
    }

    /** Remembers the warning lamps of each room so they can be switched on when it melts. */
    private void scanLamps() {
        for (Md15Room r : rooms) {
            Md15Map.Box b = r.box;
            for (int x = b.x1(); x <= b.x2(); x++)
                for (int y = b.y1(); y <= b.y2(); y++)
                    for (int z = b.z1(); z <= b.z2(); z++) {
                        Block bl = world.getBlockAt(x, y, z);
                        if (bl.getType() == Material.REDSTONE_LAMP) r.lamps.add(bl);
                    }
        }
    }

    Location lobbyOrSpawn() {
        try {
            if (ctx != null && ctx.lobby() != null) return ctx.lobby();
        } catch (Throwable ignored) {
            // stale context
        }
        for (World w : Bukkit.getWorlds()) if (!w.getName().equals(RUN_WORLD)) return w.getSpawnLocation();
        return null;
    }

    // ================================================================== countdown & kit

    private void beginCountdown() {
        phase = Phase.COUNTDOWN;
        countdown = countdownSeconds;
        Location start = new Location(world, Md15Map.START_X, Md15Map.START_Y, Md15Map.START_Z, Md15Map.START_YAW, 0f);
        for (UUID id : alive) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            p.teleport(start.clone().add(rng.nextDouble() * 4 - 2, 0, rng.nextDouble() * 3 - 2));
            cleanupPlayer(p);
            p.setGameMode(GameMode.ADVENTURE);
            giveKit(p);
            p.sendMessage("§6§l[!]§r Survive in each room before it melts down! Freeze enemies with your §bbow§f, then §epunch§f them!");
        }
        ctx.broadcast("§6§lMeltdown §7» §fWhen a room's §cwarning lights§f come on its exit door opens. "
                + "Get through before the floor melts into the lava!");
        ctx.setTimer(countdown, countdownSeconds, McmGameContext.GAME_STARTING_IN);
        updateSidebar();
        secondTask = Bukkit.getScheduler().runTaskTimer(plugin, this::second, 20L, 20L);
        fastTask = Bukkit.getScheduler().runTaskTimer(plugin, this::fastTick, 2L, 2L);
    }

    private ItemStack tagged(Material m, String id, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(McmFx.text(name).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(McmFx.text(s).decoration(TextDecoration.ITALIC, false));
        meta.lore(l);
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, id);
        it.setItemMeta(meta);
        return it;
    }

    private void giveKit(Player p) {
        PlayerInventory inv = p.getInventory();
        inv.clear();
        ItemStack bow = tagged(Material.BOW, "bow", "§bFreezing Bow", "§7Shoot a monster to freeze it,", "§7then punch it to shatter it.");
        ItemMeta bm = bow.getItemMeta();
        bm.addEnchant(Enchantment.INFINITY, 1, true);
        bm.addEnchant(Enchantment.UNBREAKING, 3, true);
        bow.setItemMeta(bm);
        inv.setItem(0, bow);
        inv.setItem(9, new ItemStack(Material.ARROW));
        Color color = sideColor.getOrDefault(sideOf.get(p.getUniqueId()), Color.WHITE);
        inv.setChestplate(leather(Material.LEATHER_CHESTPLATE, color));
        inv.setLeggings(leather(Material.LEATHER_LEGGINGS, color));
        inv.setBoots(leather(Material.LEATHER_BOOTS, color));
        inv.setHeldItemSlot(0);
    }

    private ItemStack leather(Material m, Color c) {
        ItemStack it = new ItemStack(m);
        LeatherArmorMeta meta = (LeatherArmorMeta) it.getItemMeta();
        meta.setColor(c);
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_DYE);
        it.setItemMeta(meta);
        return it;
    }

    void cleanupPlayer(Player p) {
        p.getInventory().clear();
        for (PotionEffect e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());
        p.setFireTicks(0);
        p.setFreezeTicks(0);
        p.setFallDistance(0f);
        resetHealth(p);
        p.setFoodLevel(20);
        p.setSaturation(5f);
    }

    private void cleanupPlayers() {
        for (UUID id : new ArrayList<>(sideOf.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                cleanupPlayer(p);
                if (p.getGameMode() != GameMode.SURVIVAL) p.setGameMode(GameMode.SURVIVAL);
            }
        }
    }

    static void resetHealth(Player p) {
        AttributeInstance a = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        p.setHealth(Math.max(1.0, a == null ? 20.0 : a.getValue()));
    }

    // ================================================================== ticking

    private void second() {
        if (phase == Phase.COUNTDOWN) {
            countdown--;
            ctx.setTimer(Math.max(0, countdown), countdownSeconds, McmGameContext.GAME_STARTING_IN);
            List<Player> ps = onlineAlive();
            if (countdown > 0) {
                if (countdown <= 5) {
                    McmFx.countdownTitle(ps, "Starting in", countdown);
                    for (Player p : ps) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.2f);
                }
                return;
            }
            for (Player p : ps) {
                p.clearTitle();
                p.playSound(p.getLocation(), Sound.BLOCK_IRON_DOOR_OPEN, 1f, 0.6f);
            }
            phase = Phase.RUNNING;
            setupRoom(0);
            updateSidebar();
            return;
        }
        if (phase != Phase.RUNNING) return;
        elapsed++;

        // disconnected / wandered off
        for (UUID id : new ArrayList<>(alive)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline() || p.getWorld() != world) eliminate(id, "left the facility", true);
        }

        for (Md15Room r : rooms) if (r.live()) tickRoom(r);
        tickMobs();
        for (UUID id : new ArrayList<>(alive)) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) tickPlayer(p);
        }
        Md15Room front = frontRoom();
        if (front != null && front.live()) {
            String label = front.state == Md15Room.State.MELTING ? "ROOM " + (front.index + 1) + " MELTS IN" : "DOOR OPENS IN";
            int left = front.state == Md15Room.State.MELTING ? front.restSeconds : front.restSeconds - meltLead;
            int total = front.state == Md15Room.State.MELTING ? Math.min(meltLead, front.totalSeconds) : Math.max(1, front.totalSeconds - meltLead);
            ctx.setTimer(Math.max(0, left), total, label);
        }
        updateSidebar();
        if (alive.isEmpty()) endGame(escaped.isEmpty() ? "Nobody escaped the facility" : "The facility has melted down");
        else if (elapsed >= hardCapSeconds) endGame("Time up");
    }

    /** Gates: walking through an open door moves you into the next room (or out of the facility). */
    private void fastTick() {
        if (phase != Phase.RUNNING) return;
        for (UUID id : new ArrayList<>(alive)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || p.getWorld() != world) continue;
            Location l = p.getLocation();
            int bx = l.getBlockX(), by = l.getBlockY(), bz = l.getBlockZ();
            int cur = roomOf.getOrDefault(id, 0);
            // falling into the lava sea (or out of the map)
            Material at = l.getBlock().getType();
            if (at == Material.LAVA || l.getY() < 58) { eliminate(id, "melted in the lava", false); continue; }
            if (debug) plugin.getLogger().info("[md15 dbg] " + p.getName() + " at " + bx + "," + by + "," + bz + " room " + cur + " state " + rooms[Math.min(cur, rooms.length - 1)].state);
            for (int d = cur; d < Md15Map.DOORS.size() && d <= cur; d++) {
                Md15Room r = rooms[d];
                if (r.state != Md15Room.State.MELTING) continue;
                Md15Map.Box door = Md15Map.DOORS.get(d);
                boolean through = door.contains(bx, by, bz) || door.contains(bx, by + 1, bz);
                // fallback for lag spikes: already standing inside the next room while this door is open
                if (!through && d + 1 < Md15Map.ROOM_COUNT && Md15Map.ROOMS.get(d + 1).contains(bx, by, bz)) through = true;
                // ... or already just outside the facility exit (it opens to the south, +z)
                if (!through && d == Md15Map.DOORS.size() - 1 && bx >= door.x1() - 1 && bx <= door.x2() + 1
                        && by >= door.y1() - 1 && by <= door.y2() + 1 && bz > door.z2() && bz <= door.z2() + 4) through = true;
                if (!through) continue;
                if (d == Md15Map.DOORS.size() - 1) escape(p);
                else enterRoom(p, d + 1);
            }
        }
    }

    private void tickRoom(Md15Room r) {
        r.restSeconds--;
        if (r.state == Md15Room.State.ACTIVE) {
            if (r.restSeconds <= meltLead) startMelt(r);
            else if ((r.totalSeconds - r.restSeconds) % spawnInterval == 0) spawnWave(r);
        }
        List<Player> inside = playersIn(r.index);
        if (r.restSeconds == warnAt) {
            for (Player p : inside) {
                McmFx.actionBar(p, "§c§l⚠ WARNING: MELTDOWN ⚠");
                McmFx.title(p, "", "§6§l!§r Get to the next room!", 5, 50, 10);
                alarm(p, true);
            }
        }
        if (r.state == Md15Room.State.MELTING) {
            int since = Math.min(meltLead, r.totalSeconds) - r.restSeconds;
            if (since % 7 == 0) for (Player p : inside) alarm(p, false);
            for (Block lamp : r.lamps) {
                if ((elapsed & 1) == 0) world.spawnParticle(Particle.DUST, lamp.getLocation().add(0.5, 0.5, 0.5), 4, 0.4, 0.4, 0.4,
                        new Particle.DustOptions(Color.RED, 1.4f));
            }
        }
        if (r.restSeconds <= dangerAt && r.restSeconds > 0) {
            for (Player p : inside) {
                McmFx.actionBar(p, "§4§l⚠ DANGER: CRITICAL MELTDOWN ⚠");
                if (!hurt(p, 1.0, "was caught in the meltdown")) continue;
                p.setFireTicks(Math.max(p.getFireTicks(), 20));
            }
        }
        if (r.restSeconds <= 0) expireRoom(r);
    }

    private void tickPlayer(Player p) {
        UUID id = p.getUniqueId();
        p.setFoodLevel(20);
        p.setSaturation(0f);
        int ri = roomOf.getOrDefault(id, 0);
        Md15Room r = rooms[ri];
        if (r == null || !r.live()) return;
        if (r.restSeconds <= dangerAt) return; // the danger line owns the action bar
        if (r.restSeconds <= warnAt && r.restSeconds > warnAt - 3) return;
        String state = r.state == Md15Room.State.MELTING
                ? "§c⚠ Melting §f" + r.restSeconds + "s §8| §aDoor open!"
                : "§7Door opens in §f" + Math.max(0, r.restSeconds - meltLead) + "s";
        McmFx.actionBar(p, "§6Room " + (ri + 1) + "/" + Md15Map.ROOM_COUNT + " §8| " + state
                + " §8| §b❄ " + shattered.getOrDefault(id, 0) + " shattered");
    }

    // ================================================================== rooms

    private void setupRoom(int i) {
        Md15Room r = rooms[i];
        if (r.state != Md15Room.State.IDLE) return;
        r.state = Md15Room.State.ACTIVE;
        r.totalSeconds = i == 0 ? firstRoomSeconds : roomSeconds;
        r.restSeconds = r.totalSeconds;
        setDoor(i, false);
        if (r.restSeconds <= meltLead) startMelt(r);
    }

    private void startMelt(Md15Room r) {
        if (r.state != Md15Room.State.ACTIVE) return;
        r.state = Md15Room.State.MELTING;
        setDoor(r.index, true);
        for (Block lamp : r.lamps) {
            BlockData d = lamp.getBlockData();
            if (d instanceof Lightable lt) { lt.setLit(true); lamp.setBlockData(lt, false); }
        }
        Md15Map.Box door = Md15Map.DOORS.get(r.index);
        world.playSound(new Location(world, door.cx(), door.y1() + 2, door.cz()), Sound.BLOCK_IRON_DOOR_OPEN, 2f, 0.6f);
        for (Player p : playersIn(r.index)) {
            McmFx.title(p, "§c§lMELTDOWN", "§fThe exit is open - get out!", 5, 40, 10);
            alarm(p, true);
        }
        scheduleMelt(r);
    }

    /**
     * The room's volume is cut into a 5x5 grid of columns. Each column turns to magma 5 or 10 s after the meltdown
     * starts (the columns in front of the exit door last, at 20 s) and is gone 10 s after that.
     */
    private void scheduleMelt(Md15Room r) {
        Md15Map.Box b = r.box;
        Md15Map.Box exit = Md15Map.DOORS.get(r.index);
        int spanX = b.x2() - b.x1() + 1, spanZ = b.z2() - b.z1() + 1;
        for (int ix = 0; ix < 5; ix++) {
            int x1 = b.x1() + ix * spanX / 5, x2 = b.x1() + (ix + 1) * spanX / 5 - 1;
            for (int iz = 0; iz < 5; iz++) {
                int z1 = b.z1() + iz * spanZ / 5, z2 = b.z1() + (iz + 1) * spanZ / 5 - 1;
                boolean nearExit = exit.x2() >= x1 - 3 && exit.x1() <= x2 + 3 && exit.z2() >= z1 - 3 && exit.z1() <= z2 + 3;
                int delay = nearExit ? 20 : (rng.nextBoolean() ? 5 : 10);
                final int fx1 = x1, fx2 = x2, fz1 = z1, fz2 = z2;
                meltTasks.add(Bukkit.getScheduler().runTaskLater(plugin, () -> meltSection(r, fx1, fx2, fz1, fz2), delay * 20L));
            }
        }
    }

    private void meltSection(Md15Room r, int x1, int x2, int z1, int z2) {
        if (phase != Phase.RUNNING || r.state != Md15Room.State.MELTING) return;
        Md15Map.Box b = r.box;
        List<Block> melted = new ArrayList<>();
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++)
                for (int y = b.y1(); y <= b.y2(); y++) {
                    Block bl = world.getBlockAt(x, y, z);
                    Material m = bl.getType();
                    if (m.isAir() || m == Material.LIGHT || inAnyDoor(x, y, z)) continue;
                    bl.setType(Material.MAGMA_BLOCK, false);
                    melted.add(bl);
                }
        if (melted.isEmpty()) return;
        Location c = new Location(world, (x1 + x2 + 1) / 2.0, b.y1() + 2, (z1 + z2 + 1) / 2.0);
        world.playSound(c, Sound.BLOCK_LAVA_EXTINGUISH, 1.2f, 0.7f);
        world.spawnParticle(Particle.LAVA, c, 10, (x2 - x1) / 2.0, 1, (z2 - z1) / 2.0);
        meltTasks.add(Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (phase != Phase.RUNNING) return;
            for (Block bl : melted) if (bl.getType() == Material.MAGMA_BLOCK) bl.setType(Material.AIR, false);
            world.playSound(c, Sound.BLOCK_FIRE_EXTINGUISH, 1.2f, 0.5f);
            world.spawnParticle(Particle.LARGE_SMOKE, c, 20, (x2 - x1) / 2.0, 2, (z2 - z1) / 2.0, 0.01);
        }, 200L));
    }

    private static boolean inAnyDoor(int x, int y, int z) {
        for (Md15Map.Box d : Md15Map.DOORS) if (d.contains(x, y, z)) return true;
        return false;
    }

    private void expireRoom(Md15Room r) {
        r.state = Md15Room.State.DONE;
        setDoor(r.index, false);
        removeMobs(r.index);
        for (UUID id : new ArrayList<>(alive)) {
            if (roomOf.getOrDefault(id, 0) == r.index) eliminate(id, "was caught in the meltdown of room " + (r.index + 1), false);
        }
    }

    private void setDoor(int i, boolean open) {
        Md15Map.Box d = Md15Map.DOORS.get(i);
        for (int x = d.x1(); x <= d.x2(); x++)
            for (int y = d.y1(); y <= d.y2(); y++)
                for (int z = d.z1(); z <= d.z2(); z++) {
                    Block b = world.getBlockAt(x, y, z);
                    if (open) { if (b.getType() == Material.IRON_BLOCK) b.setType(Material.AIR, false); }
                    else if (b.getType().isAir()) {
                        // never shut a door on top of a player: push them through to the side they were heading
                        b.setType(Material.IRON_BLOCK, false);
                    }
                }
        if (!open) {
            for (Player p : world.getPlayers()) {
                Location l = p.getLocation();
                if (p.getGameMode() == GameMode.SPECTATOR) continue;
                if (d.contains(l.getBlockX(), l.getBlockY(), l.getBlockZ()) || d.contains(l.getBlockX(), l.getBlockY() + 1, l.getBlockZ())) {
                    int ri = roomOf.getOrDefault(p.getUniqueId(), 0);
                    p.teleport(safeSpotIn(ri, l));
                }
            }
        }
    }

    /** A spot just inside room {@code ri} next to its entrance door (or the start for room 0). */
    private Location safeSpotIn(int ri, Location look) {
        if (ri <= 0) return new Location(world, Md15Map.START_X, Md15Map.START_Y, Md15Map.START_Z, look.getYaw(), look.getPitch());
        Md15Map.Box d = Md15Map.DOORS.get(ri - 1);
        Md15Map.Box room = Md15Map.ROOMS.get(ri);
        double x = d.cx(), z = d.cz();
        if (d.x2() - d.x1() <= 1) x = room.cx() > d.cx() ? d.x2() + 1.5 : d.x1() - 0.5;
        else z = room.cz() > d.cz() ? d.z2() + 1.5 : d.z1() - 0.5;
        return new Location(world, x, d.y1(), z, look.getYaw(), look.getPitch());
    }

    Md15Room frontRoom() {
        Md15Room best = null;
        for (Md15Room r : rooms) if (r != null && r.live()) best = r;
        return best;
    }

    private List<Player> playersIn(int room) {
        List<Player> out = new ArrayList<>();
        for (UUID id : alive) {
            if (roomOf.getOrDefault(id, 0) != room) continue;
            Player p = Bukkit.getPlayer(id);
            if (p != null) out.add(p);
        }
        return out;
    }

    void enterRoom(Player p, int room) {
        UUID id = p.getUniqueId();
        int cur = roomOf.getOrDefault(id, 0);
        if (room <= cur) return;
        roomOf.put(id, room);
        if (rooms[room].state == Md15Room.State.IDLE) setupRoom(room);
        resetHealth(p);
        p.setFireTicks(0);
        McmFx.title(p, "", "§6§l" + room + "/" + Md15Map.ESCAPABLE + " Meltdowns Escaped", 5, 40, 10);
        if (!packSound(p, "md.room_clear")) p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
        award(id, coinsRoom, "Escaped meltdown " + room + "/" + Md15Map.ESCAPABLE, "MELTDOWN ESCAPED");
    }

    private void escape(Player p) {
        UUID id = p.getUniqueId();
        if (!alive.remove(id)) return;
        escaped.add(id);
        roomOf.put(id, Md15Map.ROOM_COUNT);
        award(id, coinsEscape, "Escaped the facility", "FACILITY ESCAPED");
        ctx.broadcast("§a✔ " + coloredName(id) + " §7escaped the facility! §8(" + shattered.getOrDefault(id, 0) + " shattered)");
        McmFx.title(p, "§a§lESCAPED!", "§fAll " + Md15Map.ESCAPABLE + " meltdowns survived", 5, 60, 15);
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        summary(p);
        McmSpectator.makeSpectator(p, null);
    }

    void eliminate(UUID id, String why, boolean quit) {
        if (!alive.remove(id)) return;
        Player p = Bukkit.getPlayer(id);
        int room = roomOf.getOrDefault(id, 0);
        ctx.broadcast("§c☠ " + coloredName(id) + " §7" + why + ". §8(" + room + "/" + Md15Map.ESCAPABLE + " escaped)");
        if (p != null && p.isOnline()) {
            if (quit) {
                cleanupPlayer(p);
            } else {
                Location view = p.getLocation().clone();
                if (view.getY() < 66) view.setY(80);
                McmSpectator.makeSpectator(p, view);
                McmFx.title(p, "§c§lMELTED!", "§7" + Math.min(room, Md15Map.ESCAPABLE) + "/" + Md15Map.ESCAPABLE + " Meltdowns Escaped", 5, 50, 15);
                p.sendMessage("§c☠ §7You " + why.replaceFirst("^was ", "were ") + ".");
                p.playSound(p.getLocation(), Sound.ENTITY_GENERIC_BURN, 1f, 0.6f);
                summary(p);
            }
        }
    }

    private void summary(Player p) {
        UUID id = p.getUniqueId();
        int rooms = Math.min(Md15Map.ESCAPABLE, roomOf.getOrDefault(id, 0));
        String trophy = rooms <= 1 ? "§6Copper" : rooms <= 3 ? "§fIron" : rooms <= 5 ? "§eGold" : rooms == 6 ? "§bDiamond" : "§8Netherite";
        p.sendMessage("§6§lMeltdown §7» §fRooms survived: §e" + rooms + "/" + Md15Map.ESCAPABLE + " §8| §fMobs shattered: §b"
                + shattered.getOrDefault(id, 0) + " §8| §fTrophy: " + trophy + " §8| §fCoins: §6" + Math.round(coinsEarned.getOrDefault(id, 0.0)));
    }

    private void award(UUID id, double coins, String reason, String banner) {
        if (coins <= 0 || ctx == null) return;
        coinsEarned.merge(id, coins, Double::sum);
        ctx.addObjectiveCoins(id, coins, banner, reason);
    }

    /** Applies cold/heat damage by hand; returns false (and eliminates) if it would kill. */
    boolean hurt(Player p, double dmg, String why) {
        double hp = p.getHealth() - dmg;
        if (hp <= 0.0) { eliminate(p.getUniqueId(), why, false); return false; }
        p.setHealth(hp);
        p.playHurtAnimation(0f);
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_HURT_ON_FIRE, 0.8f, 1f);
        return true;
    }

    private void alarm(Player p, boolean start) {
        if (packSound(p, start ? "md.meltdown_alarm_start" : "md.meltdown_alarm_loop")) return;
        if (start) p.playSound(p.getLocation(), Sound.BLOCK_BELL_USE, 1f, 0.5f);
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO, 1f, start ? 0.5f : 0.7f);
    }

    /** Plays mcc15:&lt;key&gt; from the converted pack (resourcepack/staged/mcc15_meltdown) when pack-sounds is on. */
    private boolean packSound(Player p, String key) {
        return packSounds && p != null && McmFx.packSound(p, "mcc15:" + key, 1f, 1f);
    }

    // ================================================================== mobs

    private void spawnWave(Md15Room r) {
        List<EntityType> types = Md15Map.MOBS.get(r.index);
        if (types.isEmpty()) return;
        int have = 0;
        for (Entity e : world.getEntities()) if (roomOfMob(e) == r.index) have++;
        for (Md15Map.Spawner s : Md15Map.SPAWNERS.get(r.index)) {
            if (have >= maxMobsPerRoom) break;
            Location at = spawnSpot(s);
            if (at == null) continue;
            world.spawnParticle(Particle.FLAME, at.clone().add(0, 0.6, 0), 20, 0.3, 0.5, 0.3, 0.02);
            EntityType t = types.get(rng.nextInt(types.size()));
            Entity e = world.spawnEntity(at, t, org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.CUSTOM, en -> prepareMob(en, r.index));
            if (e != null) have++;
        }
    }

    private void prepareMob(Entity en, int room) {
        en.addScoreboardTag(MOB_TAG);
        en.getPersistentDataContainer().set(roomKey, PersistentDataType.INTEGER, room);
        if (en instanceof Mob m) {
            m.setRemoveWhenFarAway(false);
            m.setCanPickupItems(false);
            m.setPersistent(true);
            AttributeInstance dmg = m.getAttribute(Attribute.GENERIC_ATTACK_DAMAGE);
            if (dmg != null) dmg.setBaseValue(mobDamage);
            AttributeInstance follow = m.getAttribute(Attribute.GENERIC_FOLLOW_RANGE);
            if (follow != null) follow.setBaseValue(25);
            if (m.getEquipment() != null) {
                for (EquipmentSlot sl : EquipmentSlot.values()) m.getEquipment().setDropChance(sl, 0f);
            }
        }
        if (en instanceof Zombie z) z.setAdult();
    }

    /** An air spot (2 high, standing on something) next to the spawner block, or on top of it. */
    private Location spawnSpot(Md15Map.Spawner s) {
        int[][] off = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};
        for (int[] o : off) {
            int x = s.x() + o[0], z = s.z() + o[1];
            for (int dy = 0; dy >= -1; dy--) {
                int y = s.y() + dy;
                if (passable(x, y, z) && passable(x, y + 1, z) && world.getBlockAt(x, y - 1, z).getType().isSolid())
                    return new Location(world, x + 0.5, y, z + 0.5, rng.nextFloat() * 360f, 0f);
            }
        }
        if (passable(s.x(), s.y() + 1, s.z()) && passable(s.x(), s.y() + 2, s.z()))
            return new Location(world, s.x() + 0.5, s.y() + 1, s.z() + 0.5);
        return null;
    }

    private boolean passable(int x, int y, int z) {
        Block b = world.getBlockAt(x, y, z);
        return b.isPassable() && b.getType() != Material.LAVA;
    }

    static boolean isOurMob(Entity e) { return e != null && e.getScoreboardTags().contains(MOB_TAG); }

    int roomOfMob(Entity e) {
        if (!isOurMob(e)) return -1;
        Integer r = e.getPersistentDataContainer().get(roomKey, PersistentDataType.INTEGER);
        return r == null ? -1 : r;
    }

    private void removeMobs(int room) {
        for (Entity e : new ArrayList<>(world.getEntities())) {
            if (roomOfMob(e) != room) continue;
            unfreezeVisual(e);
            e.remove();
        }
    }

    private void tickMobs() {
        List<Blaze> blazes = new ArrayList<>();
        for (Entity e : new ArrayList<>(world.getEntities())) {
            if (!isOurMob(e)) continue;
            if (e.getLocation().getY() < 60 || e.getLocation().getBlock().getType() == Material.LAVA) {
                unfreezeVisual(e);
                e.remove();
                continue;
            }
            if (e instanceof Blaze bz && !frozen.containsKey(e.getUniqueId())) blazes.add(bz);
            Frozen f = frozen.get(e.getUniqueId());
            if (f != null) {
                if (elapsed >= f.thawAt) thaw(e);
                else {
                    e.setFreezeTicks(Math.max(e.getFreezeTicks(), 140));
                    world.spawnParticle(Particle.SNOWFLAKE, e.getLocation().add(0, e.getHeight() / 2, 0), 3, 0.3, 0.4, 0.3, 0);
                }
            }
        }
        // a blaze that is not frozen melts frozen monsters right next to it
        for (Blaze bz : blazes) {
            for (Entity n : bz.getNearbyEntities(1.5, 1.5, 1.5)) {
                if (isOurMob(n) && frozen.containsKey(n.getUniqueId())) thaw(n);
            }
        }
    }

    boolean isFrozenMob(Entity e) { return e != null && frozen.containsKey(e.getUniqueId()); }

    void freeze(Entity e, Player by) {
        if (!(e instanceof LivingEntity le) || frozen.containsKey(e.getUniqueId())) {
            Frozen f = frozen.get(e.getUniqueId());
            if (f != null) f.thawAt = elapsed + freezeSeconds;
            return;
        }
        if (le instanceof Mob m) { m.setTarget(null); m.setAI(false); }
        le.setFreezeTicks(140);
        le.setVelocity(new org.bukkit.util.Vector());
        float w = (float) Math.max(0.7, e.getWidth() + 0.2), h = (float) (e.getHeight() + 0.1);
        BlockDisplay ice = world.spawn(e.getLocation().clone().add(-w / 2, 0, -w / 2).setDirection(new org.bukkit.util.Vector(0, 0, 1)), BlockDisplay.class, d -> {
            d.setBlock(Material.ICE.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(0, 0, 0), new AxisAngle4f(), new Vector3f(w, h, w), new AxisAngle4f()));
            d.setPersistent(false);
            d.addScoreboardTag(MOB_TAG + "_fx");
        });
        ice.setRotation(0f, 0f);
        frozen.put(e.getUniqueId(), new Frozen(ice, elapsed + freezeSeconds));
        world.playSound(e.getLocation(), Sound.BLOCK_GLASS_PLACE, 1f, 1.4f);
        world.spawnParticle(Particle.SNOWFLAKE, e.getLocation().add(0, h / 2, 0), 25, 0.3, 0.5, 0.3, 0.05);
        if (by != null && !packSound(by, "md.freeze_bow_hit")) by.playSound(by.getLocation(), Sound.ENTITY_ARROW_HIT_PLAYER, 0.6f, 1.6f);
    }

    private void thaw(Entity e) {
        unfreezeVisual(e);
        if (e instanceof Mob m) m.setAI(true);
        if (e instanceof LivingEntity le) le.setFreezeTicks(0);
        world.playSound(e.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, 0.6f, 1.4f);
    }

    private void unfreezeVisual(Entity e) {
        Frozen f = frozen.remove(e.getUniqueId());
        if (f != null && f.ice != null) f.ice.remove();
    }

    void shatter(Player p, Entity e) {
        UUID id = p.getUniqueId();
        Location l = e.getLocation().add(0, e.getHeight() / 2, 0);
        unfreezeVisual(e);
        e.remove();
        world.spawnParticle(Particle.BLOCK, l, 40, 0.3, 0.5, 0.3, Material.ICE.createBlockData());
        world.spawnParticle(Particle.WAX_OFF, l, 12, 0.3, 0.4, 0.3, 0.2);
        if (!packSound(p, "md.enemy_shatter")) world.playSound(l, Sound.BLOCK_GLASS_BREAK, 1f, 1.2f);
        shattered.merge(id, 1, Integer::sum);
        if (coinsShatter > 0 && ctx != null) {
            coinsEarned.merge(id, coinsShatter, Double::sum);
            ctx.addCoins(id, coinsShatter, "Shattered a frozen " + e.getType().name().toLowerCase().replace('_', ' '));
        }
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
    }

    // ================================================================== end

    private void endGame(String reason) {
        if (phase != Phase.RUNNING) return;
        phase = Phase.ENDING;
        for (BukkitTask t : meltTasks) t.cancel();
        meltTasks.clear();
        for (UUID id : new ArrayList<>(alive)) eliminate(id, "was still inside", false);
        // best side: most escaped, then most rooms survived in total
        String best = null; long bestScore = -1;
        for (Map.Entry<String, List<UUID>> e : sideMembers.entrySet()) {
            long score = 0;
            for (UUID m : e.getValue()) score += (escaped.contains(m) ? 1000L : 0L) + roomOf.getOrDefault(m, 0) * 10L + shattered.getOrDefault(m, 0);
            if (score > bestScore) { bestScore = score; best = e.getKey(); }
        }
        ctx.broadcast("§6§lMeltdown §7» §f" + reason + ". §a" + escaped.size() + "§7/" + initialPlayers + " escaped.");
        List<Map.Entry<UUID, Integer>> top = new ArrayList<>(shattered.entrySet());
        top.sort((a, b) -> b.getValue() - a.getValue());
        for (int i = 0; i < Math.min(3, top.size()); i++) {
            ctx.broadcast("§7 #" + (i + 1) + " " + coloredName(top.get(i).getKey()) + " §7- §b" + top.get(i).getValue() + " shattered");
        }
        for (UUID id : sideOf.keySet()) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            McmFx.title(p, "§6§lMELTDOWN OVER", "§f" + escaped.size() + " escaped", 5, 60, 15);
        }
        ctx.setTimer(0, 1);
        updateSidebar();
        if (fastTask != null) { fastTask.cancel(); fastTask = null; }
        if (secondTask != null) { secondTask.cancel(); secondTask = null; }
        final String r = reason;
        endTask = Bukkit.getScheduler().runTaskLater(plugin, () -> { endTask = null; finishOnce(r); }, 120L);
    }

    // ================================================================== HUD

    private void updateSidebar() {
        if (ctx == null) return;
        List<String> lines = new ArrayList<>();
        lines.add("§fIn the facility: §b" + alive.size() + "§7/" + initialPlayers);
        lines.add("§fEscaped: §a" + escaped.size());
        Md15Room front = frontRoom();
        if (front != null) {
            lines.add("§fFront room: §6" + (front.index + 1) + "§7/" + Md15Map.ROOM_COUNT);
            lines.add(front.state == Md15Room.State.MELTING ? "§c⚠ Melting: §f" + front.restSeconds + "s" : "§fDoor opens: §e" + Math.max(0, front.restSeconds - meltLead) + "s");
        }
        int total = 0;
        for (int v : shattered.values()) total += v;
        lines.add("§fMobs shattered: §b" + total);
        ctx.setSidebarLines(lines);
    }

    String coloredName(UUID id) {
        String side = sideOf.get(id);
        String name = names.getOrDefault(id, "?");
        if (side != null && side.startsWith("TEAM:")) return ctx.teamColor(side.substring(5)) + name;
        return "§f" + name;
    }

    private List<Player> onlineAlive() {
        List<Player> list = new ArrayList<>();
        for (UUID id : alive) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) list.add(p);
        }
        return list;
    }

    // ================================================================== queries for the listener

    boolean active() { return phase != Phase.IDLE && world != null; }
    boolean running() { return phase == Phase.RUNNING; }
    boolean inWorld(Entity e) { return world != null && e.getWorld() == world; }
    boolean isAlive(UUID id) { return alive.contains(id); }
    boolean isParticipant(UUID id) { return sideOf.containsKey(id); }
    double mobDamage() { return mobDamage; }
    JavaPlugin plugin() { return plugin; }
}
