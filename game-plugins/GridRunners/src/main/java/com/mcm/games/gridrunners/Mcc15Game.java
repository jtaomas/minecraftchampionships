package com.mcm.games.gridrunners;

import com.mcm.api.McmBuild;
import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import org.bukkit.Bukkit;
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
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.MagmaCube;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Snowball;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Grid Runners as played at the MCC x Minecraft 15th Anniversary Party, on the converted Noxcrew map
 * ({@code mcc15_gridrunners}). Every team gets its own copy (lane) of the course; all lanes run on one clock:
 * 4 rooms of 60 s (Defeat the Beasts, Copy the Painting, Bake some Cakes) then a sprint to the finish. Players earn
 * personal coins for kills, painted blocks, ingredients and completed waves / paintings / cakes, paid at the end.
 *
 * <p>The original game logic ran on Noxcrew's server and is not in the download (the behaviour pack has only block,
 * item and entity definitions, no functions, scripts or command blocks). The rules below follow the pack's own texts
 * (en_US.lang: room titles, "You have 1 minute in each room") and the MCCxMinecraftReborn reconstruction
 * (github.com/Howie114514/MCCxMinecraftReborn, GPL-3.0, studied for behaviour only; no code copied).
 */
public final class Mcc15Game implements McmGame {
    public static final String ID = "gridrunners15";

    private enum Phase { IDLE, LOADING, COUNTDOWN, RUNNING, ENDING }

    /** Wave types: {first mob, the other four} (Reborn's list). */
    private static final EntityType[][] WAVES = {
            {EntityType.HUSK, EntityType.ZOMBIE}, {EntityType.SLIME, EntityType.SLIME},
            {EntityType.STRAY, EntityType.SKELETON}, {EntityType.STRAY, EntityType.BOGGED},
            {EntityType.BLAZE, EntityType.MAGMA_CUBE}, {EntityType.WITCH, EntityType.PILLAGER},
            {EntityType.BREEZE, EntityType.BOGGED}};

    final GridRunnersPlugin plugin;
    final NamespacedKey laneKey, paintKey, itemKey;
    private final Random rnd = new Random();

    McmGameContext ctx;
    World world;
    private Phase phase = Phase.IDLE;
    final List<Mcc15Lane> lanes = new ArrayList<>();
    final Map<UUID, Mcc15Lane> laneOf = new HashMap<>();
    final Map<UUID, PData> data = new HashMap<>();
    private BukkitTask task, endTask, loadTimeout;
    private SpectatorGuard guard;
    private int room, roomTick, countdown, finishedCount, gen;
    private Mcc15Paint[][][] library;   // [painting][row from bottom][col]

    // config
    private int roomSeconds = 60, sprintSeconds = 60, stragglerSeconds = 15, introSeconds = 10;
    private double cKill = 3, cWave = 10, cPaintBlock = 3, cPainting = 10, cIngredient = 5, cCake = 10, scale = 1.0;
    private List<Integer> finishBonus = List.of();

    static final class PData {
        double coins;
        int kills, paintedBlocks, ingredients, cakes, waves, paintings, area, place;
        boolean finished;
    }

    public Mcc15Game(GridRunnersPlugin plugin) {
        this.plugin = plugin;
        laneKey = new NamespacedKey(plugin, "gr15_lane");
        paintKey = new NamespacedKey(plugin, "gr15_paint");
        itemKey = new NamespacedKey(plugin, "gr15_item");
    }

    @Override public String id() { return ID; }
    @Override public String displayName() { return "Grid Runners (MCC x MC 15)"; }
    @Override public Material icon() { return Material.CAKE; }
    @Override public String description() { return "MCC x Minecraft 15th party course: beasts, painting, cakes, sprint."; }
    @Override public boolean useCoreScoreboard() { return true; }
    @Override public String currentMap() { return phase == Phase.IDLE ? null : "mcc15_gridrunners"; }
    @Override public String currentMapTitle() { return phase == Phase.IDLE ? null : "MCC x Minecraft 15th Party"; }

    // ------------------------------------------------------------------ world

    static boolean installed() {
        return new File(Bukkit.getWorldContainer(), Mcc15Course.WORLD + "/region/r.4.8.mca").isFile();
    }

    World ensureWorld() {
        if (!installed()) return null;
        World w = McmBuild.voidWorld(Mcc15Course.WORLD);
        if (w == null) return null;
        w.setGameRule(GameRule.DO_MOB_LOOT, false);
        w.setGameRule(GameRule.DO_TILE_DROPS, false);
        w.setGameRule(GameRule.DO_ENTITY_DROPS, false);
        w.setGameRule(GameRule.FALL_DAMAGE, false);
        w.setGameRule(GameRule.RANDOM_TICK_SPEED, 0);
        w.setGameRule(GameRule.KEEP_INVENTORY, true);
        w.setGameRule(GameRule.SHOW_DEATH_MESSAGES, false);
        w.setGameRule(GameRule.SPECTATORS_GENERATE_CHUNKS, false);
        w.setDifficulty(Difficulty.NORMAL);
        w.setPVP(false);
        w.setSpawnLocation(2104, 74, 4256);
        return w;
    }

    private void loadConfig() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        var c = plugin.getConfig();
        roomSeconds = Math.max(5, c.getInt("mcc15.room-seconds", 60));
        sprintSeconds = Math.max(10, c.getInt("mcc15.sprint-seconds", 60));
        stragglerSeconds = Math.max(1, c.getInt("mcc15.straggler-seconds", 15));
        introSeconds = Math.max(3, c.getInt("mcc15.intro-seconds", 10));
        cKill = c.getDouble("mcc15.coins.kill", 3);
        cWave = c.getDouble("mcc15.coins.wave", 10);
        cPaintBlock = c.getDouble("mcc15.coins.paint-block", 3);
        cPainting = c.getDouble("mcc15.coins.painting", 10);
        cIngredient = c.getDouble("mcc15.coins.ingredient", 5);
        cCake = c.getDouble("mcc15.coins.cake", 10);
        scale = c.getDouble("mcc15.coins.scale", 1.0);
        finishBonus = c.getIntegerList("mcc15.coins.finish-bonus");
    }

    // ------------------------------------------------------------------ start

    @Override
    public void start(McmGameContext context) {
        stop();
        ctx = context;
        loadConfig();
        world = ensureWorld();
        if (world == null) {
            plugin.getLogger().severe("Grid Runners (MCC15): world folder " + Mcc15Course.WORLD + " is not installed.");
            McmGameContext c = ctx;
            ctx = null;
            c.finish("Grid Runners (MCC15) world is not installed");
            return;
        }
        if (guard == null) guard = new SpectatorGuard(plugin, this::spectatorZone);
        removeEntities();
        lanes.clear();
        laneOf.clear();
        data.clear();
        room = 0;
        roomTick = 0;
        finishedCount = 0;
        buildLanes();
        for (UUID u : laneOf.keySet()) data.put(u, new PData());
        readLibrary();
        phase = Phase.LOADING;
        ctx.setSidebarLines(List.of("§7Loading the course..."));
        final int g = ++gen;
        int[] pending = {0};
        boolean[] fired = {false};
        Runnable go = () -> {
            if (fired[0] || g != gen || phase != Phase.LOADING) return;
            fired[0] = true;
            if (loadTimeout != null) { loadTimeout.cancel(); loadTimeout = null; }
            beginCountdown();
        };
        for (Mcc15Lane lane : lanes) {
            for (int cx = Mcc15Course.TICKET_CX0; cx <= Mcc15Course.TICKET_CX1; cx++)
                for (int cz = Mcc15Course.TICKET_CZ0; cz <= Mcc15Course.TICKET_CZ1; cz++) {
                    final int fx = cx, fz = cz + lane.dz() / 16;
                    pending[0]++;
                    world.getChunkAtAsync(fx, fz, false).whenComplete((ch, err) -> {
                        if (g != gen) return;
                        if (ch != null) world.addPluginChunkTicket(fx, fz, plugin);
                        if (--pending[0] <= 0) go.run();
                    });
                }
        }
        loadTimeout = Bukkit.getScheduler().runTaskLater(plugin, go, 20L * 20);
    }

    private void buildLanes() {
        Map<String, List<Player>> sides = ctx.sides();
        List<String> teams = new ArrayList<>(), solos = new ArrayList<>();
        for (var e : sides.entrySet()) {
            if (e.getValue() == null || e.getValue().isEmpty()) continue;
            (e.getKey().startsWith("TEAM:") ? teams : solos).add(e.getKey());
        }
        Collections.sort(teams);
        for (String k : teams) addSide(k, sides.get(k));
        for (String k : solos) addSide(k, sides.get(k));
        if (lanes.isEmpty()) {
            Mcc15Lane l = new Mcc15Lane(0, "§fRunners");
            lanes.add(l);
            for (Player p : ctx.participants()) { l.members.add(p.getUniqueId()); laneOf.put(p.getUniqueId(), l); }
        }
    }

    private void addSide(String key, List<Player> players) {
        Mcc15Lane lane;
        if (lanes.size() < Mcc15Course.MAX_LANES) {
            lane = new Mcc15Lane(lanes.size(), ctx.sideLabel(key));
            lanes.add(lane);
        } else {
            lane = lanes.stream().min(Comparator.comparingInt(l -> l.members.size())).orElse(lanes.get(0));
        }
        lane.sideKeys.add(key);
        for (Player p : players) {
            if (laneOf.containsKey(p.getUniqueId())) continue;
            lane.members.add(p.getUniqueId());
            laneOf.put(p.getUniqueId(), lane);
        }
    }

    /** Reads the ten reference paintings stored under the painting room of lane 0. */
    private void readLibrary() {
        library = new Mcc15Paint[Mcc15Course.PAINTINGS][Mcc15Course.PAINT_H][Mcc15Course.PAINT_W];
        for (int id = 0; id < Mcc15Course.PAINTINGS; id++)
            for (int r = 0; r < Mcc15Course.PAINT_H; r++)
                for (int c = 0; c < Mcc15Course.PAINT_W; c++) {
                    Material m = world.getBlockAt(Mcc15Course.REF_X0 + c, Mcc15Course.STORE_Y0 + r, Mcc15Course.STORE_Z0 + 2 * id).getType();
                    Mcc15Paint p = Mcc15Paint.ofConcrete(m);
                    library[id][r][c] = p == null ? Mcc15Paint.WHITE : p;
                }
    }

    private void beginCountdown() {
        if (ctx == null) return;
        for (Mcc15Lane lane : lanes) resetLane(lane);
        int i = 0;
        Map<Mcc15Lane, Integer> pen = new HashMap<>();
        for (Player p : new ArrayList<>(ctx.participants())) {
            Mcc15Lane lane = laneOf.get(p.getUniqueId());
            if (lane == null) {
                lane = lanes.get(0);
                lane.members.add(p.getUniqueId());
                laneOf.put(p.getUniqueId(), lane);
                data.put(p.getUniqueId(), new PData());
            }
            int k = pen.merge(lane, 1, Integer::sum) - 1;
            preparePlayer(p, Mcc15Course.loc(world, Mcc15Course.STARTS[k % 4], lane.index));
            Msg.send(p, "§6§lGrid Runners §7- MCC x Minecraft 15th Anniversary Party");
            Msg.send(p, "§7A challenge gauntlet with §e4 rooms§7. You have §e1 minute§7 in each room - earn as many coins as you can, then sprint to the finish!");
            i++;
        }
        phase = Phase.COUNTDOWN;
        countdown = FastTest.secs(introSeconds);
        McmFx.title(ctx.participants(), "§6§lGrid Runners", "§eDefeat, paint, bake - then sprint!", 5, 50, 10);
        updateSidebar();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    private void preparePlayer(Player p, Location at) {
        p.teleport(at);
        p.setGameMode(GameMode.SURVIVAL);
        p.setAllowFlight(false);
        p.getInventory().clear();
        for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        var max = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        p.setHealth(max == null ? 20 : max.getValue());
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFireTicks(0);
        p.setFallDistance(0);
        setAttackSpeed(p, 40.0); // 1.8-style combat: no attack cooldown (set here so it does not depend on OldCombatMechanics' per-world modeset)
        p.getInventory().setChestplate(unbreakable(Material.IRON_CHESTPLATE, null));
        p.getInventory().setLeggings(unbreakable(Material.IRON_LEGGINGS, null));
        p.getInventory().setBoots(unbreakable(Material.IRON_BOOTS, null));
    }

    private static void setAttackSpeed(Player p, double v) {
        var a = p.getAttribute(Attribute.GENERIC_ATTACK_SPEED);
        if (a != null) a.setBaseValue(v);
    }

    ItemStack unbreakable(Material m, String name) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            if (name != null) meta.displayName(Msg.c(name).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            meta.setUnbreakable(true);
            meta.getPersistentDataContainer().set(itemKey, PersistentDataType.BYTE, (byte) 1);
            it.setItemMeta(meta);
        }
        return it;
    }

    ItemStack brush(Mcc15Paint c) {
        ItemStack it = c == null ? unbreakable(Material.BRUSH, "§fPaintbrush §7(right-click a paint pot)")
                : unbreakable(c.dye, c.code + c.nice + " Paintbrush §7(right-click to paint)");
        if (c != null) {
            ItemMeta m = it.getItemMeta();
            m.getPersistentDataContainer().set(paintKey, PersistentDataType.INTEGER, c.ordinal());
            it.setItemMeta(m);
        }
        return it;
    }

    // ------------------------------------------------------------------ lane setup / blocks

    private Block b(Mcc15Lane l, int x, int y, int z) { return world.getBlockAt(x, y, z + l.dz()); }

    private void resetLane(Mcc15Lane l) {
        for (int g = 0; g < 4; g++)
            for (int z = Mcc15Course.GATE_Z[g][0]; z <= Mcc15Course.GATE_Z[g][1]; z++)
                for (int y = Mcc15Course.GATE_Y0; y <= Mcc15Course.GATE_Y1; y++) b(l, Mcc15Course.GATE_X, y, z).setType(Material.GLASS, false);
        for (int d = 0; d < 4; d++) setDoor(l, d, false);
        for (int w = 0; w < 2; w++) blankWall(l, w);
        resetFarm(l, 0);
        spawnPots(l);
        spawnCake(l);
    }

    private void setDoor(Mcc15Lane l, int d, boolean open) {
        int x = Mcc15Course.DOOR_X[d];
        for (int z = Mcc15Course.DOOR_Z0; z <= Mcc15Course.DOOR_Z1; z++)
            for (int y = 0; y < 3; y++)
                b(l, x, Mcc15Course.DOOR_Y0 + y, z).setType(open ? Material.AIR : y == 1 ? Material.IRON_BLOCK : Material.NETHERITE_BLOCK, false);
        if (open) world.playSound(new Location(world, x, Mcc15Course.DOOR_Y0 + 1, Mcc15Course.DOOR_Z0 + 1 + l.dz()), Sound.BLOCK_PISTON_CONTRACT, 1f, 1f);
    }

    private void blankWall(Mcc15Lane l, int w) {
        int z = Mcc15Course.WALL_Z[w];
        for (int r = 0; r < Mcc15Course.PAINT_H; r++)
            for (int c = 0; c < Mcc15Course.PAINT_W; c++) {
                b(l, Mcc15Course.REF_X0 + c, Mcc15Course.WALL_Y0 + r, z).setType(Mcc15Course.CANVAS, false);
                b(l, Mcc15Course.CANVAS_X0 + c, Mcc15Course.WALL_Y0 + r, z).setType(Mcc15Course.CANVAS, false);
            }
        l.painting[w] = -1;
        l.paintedCount[w] = 0;
    }

    private void placePainting(Mcc15Lane l, int w) {
        int other = l.painting[1 - w], own = l.painting[w], id;
        do id = rnd.nextInt(Mcc15Course.PAINTINGS); while (id == own || id == other);
        l.painting[w] = id;
        l.paintedCount[w] = 0;
        int z = Mcc15Course.WALL_Z[w];
        for (int r = 0; r < Mcc15Course.PAINT_H; r++)
            for (int c = 0; c < Mcc15Course.PAINT_W; c++) {
                l.painted[w][r][c] = false;
                b(l, Mcc15Course.REF_X0 + c, Mcc15Course.WALL_Y0 + r, z).setType(library[id][r][c].concrete, false);
                b(l, Mcc15Course.CANVAS_X0 + c, Mcc15Course.WALL_Y0 + r, z).setType(Mcc15Course.CANVAS, false);
            }
    }

    /** Wheat to {@code age}, sugar cane 3 tall, chest full of buckets. */
    private void resetFarm(Mcc15Lane l, int age) {
        for (int[] w : Mcc15Course.WHEAT)
            for (int x = w[0]; x <= w[3]; x++)
                for (int z = w[2]; z <= w[4]; z++) setWheat(l, x, w[1], z, age);
        for (int[] r : Mcc15Course.REEDS)
            for (int y = 0; y < 3; y++) b(l, r[0], r[1] + y, r[2]).setType(Material.SUGAR_CANE, false);
        if (b(l, Mcc15Course.CHEST[0], Mcc15Course.CHEST[1], Mcc15Course.CHEST[2]).getState() instanceof Chest ch) {
            ch.getBlockInventory().clear();
            for (int s = 0; s < ch.getBlockInventory().getSize(); s++) ch.getBlockInventory().setItem(s, new ItemStack(Material.BUCKET, 16));
        }
    }

    private void setWheat(Mcc15Lane l, int x, int y, int z, int age) {
        Block below = b(l, x, y - 1, z);
        if (below.getType() != Material.FARMLAND) below.setType(Material.FARMLAND, false);
        Block c = b(l, x, y, z);
        if (c.getType() != Material.WHEAT) c.setType(Material.WHEAT, false);
        if (c.getBlockData() instanceof Ageable a) {
            a.setAge(Math.min(age, a.getMaximumAge()));
            c.setBlockData(a, false);
        }
    }

    private <T extends Entity> T tagged(T e, Mcc15Lane l) {
        e.getPersistentDataContainer().set(laneKey, PersistentDataType.INTEGER, l.index);
        e.setPersistent(false);
        return e;
    }

    private void spawnPots(Mcc15Lane l) {
        l.pots.clear();
        for (int i = 0; i < Mcc15Course.POTS.length; i++) {
            Mcc15Paint c = Mcc15Course.POT_COLOURS[i];
            Location at = new Location(world, Mcc15Course.POTS[i][0], Mcc15Course.POT_Y, Mcc15Course.POTS[i][1] + l.dz());
            world.spawn(at, BlockDisplay.class, d -> {
                tagged(d, l);
                d.setBlock(Material.CAULDRON.createBlockData());
                d.setTransformation(new Transformation(new Vector3f(-0.4f, 0f, -0.4f), new AxisAngle4f(), new Vector3f(0.8f, 0.8f, 0.8f), new AxisAngle4f()));
            });
            world.spawn(at, BlockDisplay.class, d -> {
                tagged(d, l);
                d.setBlock(c.concrete.createBlockData());
                d.setTransformation(new Transformation(new Vector3f(-0.3f, 0.62f, -0.3f), new AxisAngle4f(), new Vector3f(0.6f, 0.08f, 0.6f), new AxisAngle4f()));
            });
            Interaction hit = world.spawn(at, Interaction.class, it -> {
                tagged(it, l);
                it.setInteractionWidth(0.9f);
                it.setInteractionHeight(0.9f);
                it.setResponsive(true);
            });
            world.spawn(at.clone().add(0, 1.1, 0), TextDisplay.class, t -> {
                tagged(t, l);
                t.text(Msg.c(c.code + "§l" + c.nice.toUpperCase(Locale.ROOT)));
                t.setBillboard(Display.Billboard.CENTER);
                t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.6f, 0.6f, 0.6f), new AxisAngle4f()));
            });
            l.pots.put(hit.getUniqueId(), c);
        }
    }

    private void spawnCake(Mcc15Lane l) {
        Location at = Mcc15Course.loc(world, Mcc15Course.CAKE, l.index);
        at.setYaw(0);
        world.spawn(at, BlockDisplay.class, d -> {
            tagged(d, l);
            d.setBlock(Material.CAKE.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(-1.25f, 0f, -1.25f), new AxisAngle4f(), new Vector3f(2.5f, 2.5f, 2.5f), new AxisAngle4f()));
        });
        l.cakeHit = world.spawn(at, Interaction.class, it -> {
            tagged(it, l);
            it.setInteractionWidth(2.6f);
            it.setInteractionHeight(1.5f);
            it.setResponsive(true);
        }).getUniqueId();
        l.cakeText = world.spawn(at.clone().add(0, 2.2, 0), TextDisplay.class, t -> {
            tagged(t, l);
            t.setBillboard(Display.Billboard.CENTER);
        }).getUniqueId();
        l.eggs = l.milk = l.sugar = l.wheat = 0;
        l.cooking = false;
        updateCakeText(l);
    }

    void updateCakeText(Mcc15Lane l) {
        if (!(Bukkit.getEntity(l.cakeText) instanceof TextDisplay t)) return;
        t.text(Msg.c("§d§lBIRTHDAY CAKE\n" + need("Eggs", l.eggs) + "  " + need("Milk", l.milk) + "\n"
                + need("Sugar", l.sugar) + "  " + need("Wheat", l.wheat)));
    }

    private static String need(String what, int n) { return (n >= 2 ? "§a" : "§f") + what + " " + Math.min(n, 2) + "/2"; }

    // ------------------------------------------------------------------ loop

    private void tick() {
        if (ctx == null) return;
        if (phase == Phase.COUNTDOWN) {
            if (++roomTick % 20 != 0) return;
            countdown--;
            ctx.setTimer(Math.max(0, countdown), FastTest.secs(introSeconds), McmGameContext.GAME_STARTING_IN);
            if (countdown > 0 && countdown <= 3) {
                McmFx.countdownTitle(ctx.participants(), "Starting in", countdown);
                McmFx.sound(ctx.participants(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f);
            }
            if (countdown <= 0) go();
            return;
        }
        if (phase != Phase.RUNNING) return;
        if (ctx.participants().isEmpty()) { endGame("Everyone left"); return; }
        roomTick++;
        roomTickTotal++;
        for (Player p : new ArrayList<>(ctx.participants())) playerTick(p);
        if (phase != Phase.RUNNING) return;
        for (Mcc15Lane l : lanes) laneTick(l);
        if (roomTick == stragglerSeconds * 20) sweepStragglers();
        int len = (room == Mcc15Course.ROOM_SPRINT ? sprintSeconds : roomSeconds) * 20;
        if (roomTick % 20 == 0) {
            ctx.setTimer(Math.max(0, (len - roomTick) / 20), len / 20, room == Mcc15Course.ROOM_SPRINT ? "SPRINT ENDS IN" : "ROOM ENDS IN");
            updateSidebar();
        }
        if (roomTick % 20 == 0) flushPaint();
        if (room == Mcc15Course.ROOM_SPRINT && allFinished()) { endGame("Every runner reached the finish"); return; }
        if (roomTick >= len) {
            if (room == Mcc15Course.ROOM_SPRINT) endGame("Time is up");
            else nextRoom();
        }
    }

    private void playerTick(Player p) {
        if (p.getWorld() != world || p.getGameMode() == GameMode.SPECTATOR) return;
        Mcc15Lane l = laneOf.get(p.getUniqueId());
        PData d = data.get(p.getUniqueId());
        if (l == null || d == null || d.finished) return;
        Location loc = p.getLocation();
        if (loc.getY() < 45 || !Mcc15Course.shift(Mcc15Course.LANE_BOX, l.index).contains(loc.toVector())) {
            p.teleport(Mcc15Course.roomSpawn(world, Math.min(d.area, room), l.index));
            p.setFallDistance(0);
            return;
        }
        speedPad(p, loc);
        int a = Math.min(Mcc15Course.areaAtX(loc.getX()), room);
        if (a > d.area) enterArea(p, d, a);
        if (room == Mcc15Course.ROOM_BEASTS) {
            p.removePotionEffect(PotionEffectType.POISON);
            p.removePotionEffect(PotionEffectType.SLOWNESS);
        }
        if (room == Mcc15Course.ROOM_SPRINT && Mcc15Course.shift(Mcc15Course.FINISH, l.index).contains(loc.toVector())) finish(p, l, d);
    }

    private final Map<UUID, Integer> padCooldown = new HashMap<>();

    /**
     * Speed pads: the Bedrock map's noxcrew.ft:speed_pad blocks arrive in the converted world as magenta glazed terracotta
     * (flanking every door at y 63, in every lane). Stepping on one launches the player along the pad's arrow; the arrow
     * points opposite to the block's "facing" (facing=west -> runs +x, towards the next room). The finish-stage pads
     * (x > 2300) are decoration and ignored.
     */
    private void speedPad(Player p, Location loc) {
        if (!p.isOnGround() || loc.getX() > 2300) return;
        Block under = world.getBlockAt(loc.getBlockX(), (int) Math.floor(loc.getY() - 0.2), loc.getBlockZ());
        if (under.getType() != Material.MAGENTA_GLAZED_TERRACOTTA || !(under.getBlockData() instanceof org.bukkit.block.data.Directional dr)) return;
        int now = roomTickTotal;
        Integer last = padCooldown.get(p.getUniqueId());
        if (last != null && now - last < 12) return;
        padCooldown.put(p.getUniqueId(), now);
        var f = dr.getFacing().getOppositeFace();
        Vector v = new Vector(f.getModX() * 1.5, 0.3, f.getModZ() * 1.5);
        p.setVelocity(v);
        p.getWorld().playSound(loc, Sound.ENTITY_BREEZE_WIND_BURST, 1f, 1.2f);
        p.getWorld().playSound(loc, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 0.6f, 1.5f);
        world.spawnParticle(Particle.CLOUD, loc.clone().add(0, 0.2, 0), 10, 0.3, 0.1, 0.3, 0.05);
    }

    /** Kit, title and sound when a player walks through a door (or is moved into the room). */
    private void enterArea(Player p, PData d, int a) {
        d.area = a;
        var inv = p.getInventory();
        inv.setItemInMainHand(null);
        for (int s = 0; s < 36; s++) inv.setItem(s, null);
        switch (a) {
            case Mcc15Course.ROOM_BEASTS -> inv.setItem(0, unbreakable(Material.IRON_SWORD, "§fSword"));
            case Mcc15Course.ROOM_PAINT -> inv.setItem(0, brush(null));
            default -> { }
        }
        inv.setHeldItemSlot(0);
        if (a >= 1) {
            Msg.title(p, "§e" + Mcc15Course.ROOM_TITLE[a], "", 5, 40, 10);
            Msg.send(p, "§6§l! §r" + Mcc15Course.ROOM_TEXT[a]);
            sound(p, new String[]{"", "room_beast", "room_copy", "room_cake", "room_complete"}[a], Sound.BLOCK_NOTE_BLOCK_PLING);
        }
    }

    private void laneTick(Mcc15Lane l) {
        if (room == Mcc15Course.ROOM_BEASTS && roomTick % 5 == 0) beastTick(l);
        if (room == Mcc15Course.ROOM_CAKE) {
            if (roomTick % 5 == 0)
                for (int[] w : Mcc15Course.WHEAT)
                    for (int x = w[0]; x <= w[3]; x++)
                        for (int z = w[2]; z <= w[4]; z++) {
                            Block c = b(l, x, w[1], z);
                            int age = c.getBlockData() instanceof Ageable ag && c.getType() == Material.WHEAT ? ag.getAge() + 1 : 0;
                            setWheat(l, x, w[1], z, age);
                        }
            if (roomTick % 10 == 0)
                for (int[] r : Mcc15Course.REEDS)
                    for (int y = 0; y < 3; y++) {
                        Block c = b(l, r[0], r[1] + y, r[2]);
                        if (c.getType() != Material.SUGAR_CANE) { c.setType(Material.SUGAR_CANE, false); break; }
                    }
            if (roomTick % 20 == 0)
                for (UUID u : new ArrayList<>(l.animals))
                    if (Bukkit.getEntity(u) instanceof Chicken ch && ch.isValid()) {
                        Item egg = tagged(world.dropItem(ch.getLocation(), new ItemStack(Material.EGG)), l);
                        egg.setVelocity(new Vector());
                        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (egg.isValid()) egg.remove(); }, 200L);
                    }
        }
    }

    private void beastTick(Mcc15Lane l) {
        var box = Mcc15Course.shift(Mcc15Course.BEAST_BOX, l.index);
        l.mobs.removeIf(u -> !(Bukkit.getEntity(u) instanceof LivingEntity e) || e.isDead() || !e.isValid());
        for (UUID u : l.mobs) {
            Entity e = Bukkit.getEntity(u);
            if (e != null && !box.contains(e.getLocation().toVector())) e.teleport(Mcc15Course.loc(world, Mcc15Course.MOB_SPAWNS[0], l.index));
        }
        if (!l.mobs.isEmpty()) return;
        if (l.waves > 0) {
            for (Player p : online(l)) {
                PData d = data.get(p.getUniqueId());
                if (d == null || d.area < Mcc15Course.ROOM_BEASTS) continue;
                d.waves++;
                d.coins += cWave * scale;
                ctx.addObjectiveCoins(p.getUniqueId(), cWave * scale, null, "Monster wave defeated");
                Msg.bar(p, "§aMonster Wave defeated!");
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
            }
        }
        l.waves++;
        EntityType[] wave = WAVES[rnd.nextInt(WAVES.length)];
        for (int i = 0; i < Mcc15Course.MOB_SPAWNS.length; i++) {
            Location at = Mcc15Course.loc(world, Mcc15Course.MOB_SPAWNS[i], l.index);
            Entity e = world.spawnEntity(at, i == 0 ? wave[0] : wave[1]);
            setupMob(e, l);
        }
    }

    void setupMob(Entity e, Mcc15Lane l) {
        tagged(e, l);
        l.mobs.add(e.getUniqueId());
        if (e instanceof MagmaCube m) m.setSize(2);
        else if (e instanceof Slime s) s.setSize(1);
        if (e instanceof LivingEntity le) {
            le.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, PotionEffect.INFINITE_DURATION, 0, false, false));
            le.setRemoveWhenFarAway(false);
            if (le.getEquipment() != null) for (EquipmentSlot s : EquipmentSlot.values()) {
                try { le.getEquipment().setDropChance(s, 0f); } catch (IllegalArgumentException ignored) { }
            }
        }
        if (e instanceof Mob m) m.setCanPickupItems(false);
    }

    private void go() {
        phase = Phase.RUNNING;
        room = Mcc15Course.ROOM_BEASTS;
        roomTick = 0;
        for (Mcc15Lane l : lanes) {
            for (int g = 0; g < 4; g++)
                for (int z = Mcc15Course.GATE_Z[g][0]; z <= Mcc15Course.GATE_Z[g][1]; z++)
                    for (int y = Mcc15Course.GATE_Y0; y <= Mcc15Course.GATE_Y1; y++) b(l, Mcc15Course.GATE_X, y, z).setType(Material.AIR, false);
            setDoor(l, 0, true);
            Location boom = new Location(world, Mcc15Course.TNT_X, 74, 4256 + l.dz());
            world.spawnParticle(Particle.EXPLOSION_EMITTER, boom, 2);
            world.playSound(boom, Sound.ENTITY_GENERIC_EXPLODE, 2f, 1f);
        }
        for (Player p : new ArrayList<>(ctx.participants())) {
            p.clearTitle();
            sound(p, "blastoff", Sound.ENTITY_FIREWORK_ROCKET_LAUNCH);
            if (p.getWorld() == world && p.getLocation().getX() < Mcc15Course.GATE_X) p.setVelocity(new Vector(1.3, 0.55, 0));
        }
        ctx.setTimer(roomSeconds, roomSeconds, "ROOM ENDS IN");
        updateSidebar();
    }

    private void nextRoom() {
        flushPaint();
        int prev = room;
        room++;
        roomTick = 0;
        for (Mcc15Lane l : lanes) {
            if (prev == Mcc15Course.ROOM_BEASTS) {
                for (UUID u : l.mobs) { Entity e = Bukkit.getEntity(u); if (e != null) e.remove(); }
                l.mobs.clear();
            }
            if (prev == Mcc15Course.ROOM_CAKE) {
                for (UUID u : l.animals) { Entity e = Bukkit.getEntity(u); if (e != null) e.remove(); }
                l.animals.clear();
                for (Item it : world.getEntitiesByClass(Item.class))
                    if (Mcc15Course.shift(Mcc15Course.CAKE_ROOM_BOX, l.index).contains(it.getLocation().toVector())) it.remove();
            }
            setDoor(l, prev, true);
            if (room == Mcc15Course.ROOM_PAINT) { placePainting(l, 0); placePainting(l, 1); }
            if (room == Mcc15Course.ROOM_CAKE) startCakeRoom(l);
        }
        for (Player p : new ArrayList<>(ctx.participants())) {
            if (p.getWorld() != world || p.getGameMode() == GameMode.SPECTATOR) continue;
            var max = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
            p.setHealth(max == null ? 20 : max.getValue());
            for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
            p.setFireTicks(0);
            var inv = p.getInventory();
            for (int s = 0; s < 36; s++) inv.setItem(s, null);
            Msg.bar(p, "§6§l! §rGet to the next room!");
            sound(p, "room_complete", Sound.UI_TOAST_CHALLENGE_COMPLETE);
        }
        ctx.setTimer(room == Mcc15Course.ROOM_SPRINT ? sprintSeconds : roomSeconds, room == Mcc15Course.ROOM_SPRINT ? sprintSeconds : roomSeconds,
                room == Mcc15Course.ROOM_SPRINT ? "SPRINT ENDS IN" : "ROOM ENDS IN");
        updateSidebar();
    }

    private void startCakeRoom(Mcc15Lane l) {
        resetFarm(l, 0);
        l.eggs = l.milk = l.sugar = l.wheat = 0;
        l.cooking = false;
        updateCakeText(l);
        for (int i = 0; i < 3; i++)
            l.animals.add(tagged(world.spawn(Mcc15Course.loc(world, Mcc15Course.CHICKEN_SPAWN, l.index), Chicken.class, c -> {
                c.setInvulnerable(true);
                c.setEggLayTime(Integer.MAX_VALUE);
            }), l).getUniqueId());
        for (int i = 0; i < 2; i++)
            l.animals.add(tagged(world.spawn(Mcc15Course.loc(world, Mcc15Course.COW_SPAWN, l.index), Cow.class, c -> c.setInvulnerable(true)), l).getUniqueId());
    }

    /** 15 s after a room opened: everyone still behind is moved in and the door behind them closes. */
    private void sweepStragglers() {
        for (Player p : new ArrayList<>(ctx.participants())) {
            PData d = data.get(p.getUniqueId());
            Mcc15Lane l = laneOf.get(p.getUniqueId());
            if (d == null || l == null || d.finished || p.getGameMode() == GameMode.SPECTATOR || p.getWorld() != world) continue;
            if (d.area < room) {
                p.teleport(Mcc15Course.roomSpawn(world, room, l.index));
                enterArea(p, d, room);
            }
        }
        for (Mcc15Lane l : lanes) setDoor(l, room - 1, false);
    }

    private void finish(Player p, Mcc15Lane l, PData d) {
        d.finished = true;
        d.place = ++finishedCount;
        sound(p, "finish", Sound.UI_TOAST_CHALLENGE_COMPLETE);
        double bonus = d.place <= finishBonus.size() ? finishBonus.get(d.place - 1) : 0;
        if (bonus > 0) { d.coins += bonus; ctx.addObjectiveCoins(p.getUniqueId(), bonus, "COURSE COMPLETED!", "Finished " + Msg.ordinal(d.place)); }
        else Msg.title(p, "§a§lCOURSE COMPLETED!", "§7" + Msg.ordinal(d.place) + " to finish", 5, 70, 15);
        McmFx.burst(p.getLocation().add(0, 1, 0), Color.ORANGE, 30);
        SpectatorGuard.makeSpectator(p, Mcc15Course.overview(world, l.index));
    }

    private boolean allFinished() {
        for (Player p : ctx.participants()) {
            PData d = data.get(p.getUniqueId());
            if (d != null && !d.finished && p.getGameMode() != GameMode.SPECTATOR) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ room actions (called by the listener)

    boolean isRunning() { return phase == Phase.RUNNING && ctx != null; }

    boolean isLive() { return phase != Phase.IDLE && ctx != null; }

    int room() { return room; }

    boolean isParticipant(Player p) { return ctx != null && laneOf.containsKey(p.getUniqueId()) && data.containsKey(p.getUniqueId()); }

    /** Pays at once through the core (MCC chat line + coin sound); the lane's side pool is not used (personal coins). */
    void award(Player p, double coins, String reason) {
        PData d = data.get(p.getUniqueId());
        if (d != null) d.coins += coins * scale;
        ctx.addCoins(p.getUniqueId(), coins * scale, reason);
    }

    private int roomTickTotal;
    private final Map<UUID, Integer> pendingPaint = new HashMap<>();

    /** Painted blocks are batched into one payment per second (one chat line per block would flood the chat). */
    private void flushPaint() {
        if (pendingPaint.isEmpty() || ctx == null) return;
        for (var e : pendingPaint.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null) award(p, cPaintBlock * e.getValue(), "Painting");
        }
        pendingPaint.clear();
    }

    void onKill(Player killer, Entity victim) {
        PData d = data.get(killer.getUniqueId());
        if (d == null) return;
        d.kills++;
        ctx.addKillCoins(killer.getUniqueId(), cKill * scale, null, victim.getName(), "Monster defeated");
        d.coins += cKill * scale;
        world.spawnParticle(Particle.HAPPY_VILLAGER, victim.getLocation().add(0, 0.6, 0), 12, 0.3, 0.3, 0.3);
        killer.playSound(killer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.3f);
    }

    void respawnInRoom(Player p) {
        Mcc15Lane l = laneOf.get(p.getUniqueId());
        PData d = data.get(p.getUniqueId());
        if (l == null || d == null) return;
        var max = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        p.setHealth(max == null ? 20 : max.getValue());
        p.setFireTicks(0);
        p.teleport(Mcc15Course.roomSpawn(world, Math.max(1, Math.min(d.area, room)), l.index));
        p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 4, false, false));
        Msg.title(p, "§cOuch!", "§7The beasts got you - back in you go", 0, 30, 10);
    }

    void pickColour(Player p, Mcc15Paint c) {
        p.getInventory().setItemInMainHand(brush(c));
        sound(p, "paintpot", Sound.ITEM_BUCKET_FILL);
        Msg.bar(p, "§7Brush colour: " + c.code + "§l" + c.nice);
    }

    void shoot(Player p, Mcc15Paint c) {
        Mcc15Lane l = laneOf.get(p.getUniqueId());
        if (l == null) return;
        Snowball s = p.launchProjectile(Snowball.class, p.getEyeLocation().getDirection().multiply(2.0));
        s.setItem(new ItemStack(c.dye));
        s.getPersistentDataContainer().set(paintKey, PersistentDataType.INTEGER, c.ordinal());
        tagged(s, l);
        sound(p, "paintbrush_fire" + (1 + rnd.nextInt(3)), Sound.ENTITY_SNOWBALL_THROW);
    }

    /** Paint hit: every unpainted block of this colour in a 4x4 square around the hit block turns into paint. */
    void paintHit(Player shooter, Mcc15Lane l, Mcc15Paint c, Block hit) {
        if (room != Mcc15Course.ROOM_PAINT) return;
        int lz = hit.getZ() - l.dz(), w = lz == Mcc15Course.WALL_Z[0] ? 0 : lz == Mcc15Course.WALL_Z[1] ? 1 : -1;
        if (w < 0 || l.painting[w] < 0) return;
        PData d = shooter == null ? null : data.get(shooter.getUniqueId());
        int got = 0;
        for (int i = -2; i < 2; i++)
            for (int j = -2; j < 2; j++) {
                int col = hit.getX() + i - Mcc15Course.CANVAS_X0, row = hit.getY() + j - Mcc15Course.WALL_Y0;
                if (col < 0 || col >= Mcc15Course.PAINT_W || row < 0 || row >= Mcc15Course.PAINT_H) continue;
                if (l.painted[w][row][col] || library[l.painting[w]][row][col] != c) continue;
                l.painted[w][row][col] = true;
                l.paintedCount[w]++;
                got++;
                world.getBlockAt(hit.getX() + i, hit.getY() + j, hit.getZ()).setType(c.concrete, false);
            }
        if (got == 0) return;
        world.spawnParticle(Particle.HAPPY_VILLAGER, hit.getLocation().add(0.5, 0.5, 0.5), 8, 0.6, 0.6, 0.3);
        if (d != null) {
            d.paintedBlocks += got;
            pendingPaint.merge(shooter.getUniqueId(), got, Integer::sum);
        }
        if (l.paintedCount[w] >= Mcc15Course.PAINT_W * Mcc15Course.PAINT_H) {
            for (Player p : online(l)) {
                PData pd = data.get(p.getUniqueId());
                if (pd == null || pd.finished) continue;
                pd.paintings++;
                pd.coins += cPainting * scale;
                ctx.addObjectiveCoins(p.getUniqueId(), cPainting * scale, null, "Painting completed");
                Msg.bar(p, "§aPainting completed!");
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
            }
            placePainting(l, w);
        }
    }

    /** Right-click on the giant cake with an ingredient: the whole stack goes in (max 48 of each). */
    void deposit(Player p, Mcc15Lane l) {
        if (room != Mcc15Course.ROOM_CAKE) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        Material m = hand.getType();
        int amt = hand.getAmount();
        int before;
        switch (m) {
            case EGG -> { before = l.eggs; l.eggs = Math.min(48, l.eggs + amt); }
            case MILK_BUCKET -> { before = l.milk; l.milk = Math.min(48, l.milk + amt); }
            case SUGAR -> { before = l.sugar; l.sugar = Math.min(48, l.sugar + amt); }
            case WHEAT -> { before = l.wheat; l.wheat = Math.min(48, l.wheat + amt); }
            default -> { Msg.bar(p, "§7Bring §feggs, milk, sugar §7and §fwheat §7to the cake!"); return; }
        }
        if (before >= 48) { Msg.bar(p, "§cThe cake has enough of that already!"); return; }
        PData d = data.get(p.getUniqueId());
        if (d != null) d.ingredients++;
        award(p, cIngredient, "Ingredient added");
        p.getInventory().setItemInMainHand(null);
        sound(p, "food_correct", Sound.ENTITY_ITEM_PICKUP);
        bake(l);
    }

    private void bake(Mcc15Lane l) {
        updateCakeText(l);
        if (l.cooking || l.eggs < 2 || l.milk < 2 || l.sugar < 2 || l.wheat < 2) return;
        l.eggs -= 2; l.milk -= 2; l.sugar -= 2; l.wheat -= 2;
        l.cooking = true;
        Location at = Mcc15Course.loc(world, Mcc15Course.CAKE, l.index).add(0, 1.5, 0);
        world.spawnParticle(Particle.TOTEM_OF_UNDYING, at, 40, 1, 0.8, 1, 0.3);
        for (Player p : online(l)) {
            PData d = data.get(p.getUniqueId());
            if (d == null || d.finished) continue;
            d.cakes++;
            d.coins += cCake * scale;
            ctx.addObjectiveCoins(p.getUniqueId(), cCake * scale, null, "Cake baked");
            Msg.bar(p, "§aCake baked!");
            sound(p, "cake_complete", Sound.ENTITY_PLAYER_LEVELUP);
        }
        updateCakeText(l);
        Bukkit.getScheduler().runTaskLater(plugin, () -> { l.cooking = false; if (isRunning()) bake(l); }, 60L);
    }

    /** Sugar cane broken: the cane from there up disappears and drops that much sugar (regrows 1 block / 0.5 s). */
    boolean breakCane(Mcc15Lane l, Block bl) {
        if (room != Mcc15Course.ROOM_CAKE) return false;
        int n = 0;
        for (Block c = bl; c.getType() == Material.SUGAR_CANE; c = c.getRelative(0, 1, 0)) { c.setType(Material.AIR, false); n++; }
        if (n > 0) tagged(world.dropItemNaturally(bl.getLocation().add(0.5, 0.5, 0.5), new ItemStack(Material.SUGAR, n)), l);
        return true;
    }

    boolean breakWheat(Mcc15Lane l, Block bl) {
        if (room != Mcc15Course.ROOM_CAKE || !(bl.getBlockData() instanceof Ageable a) || a.getAge() < a.getMaximumAge()) return false;
        bl.setType(Material.AIR, false);
        tagged(world.dropItemNaturally(bl.getLocation().add(0.5, 0.3, 0.5), new ItemStack(Material.WHEAT)), l);
        return true;
    }

    Mcc15Lane laneByIndex(Integer i) { return i == null || i < 0 || i >= lanes.size() ? null : lanes.get(i); }

    Mcc15Lane laneOf(Entity e) {
        return laneByIndex(e.getPersistentDataContainer().get(laneKey, PersistentDataType.INTEGER));
    }

    Mcc15Lane laneOfPlayer(UUID u) { return laneOf.get(u); }

    // ------------------------------------------------------------------ HUD

    private void updateSidebar() {
        if (ctx == null) return;
        String title = room <= 0 ? "Get ready" : Mcc15Course.ROOM_TITLE[room];
        ctx.setSidebarLines(List.of("§fRoom: §e" + Math.max(room, 0) + "/4 " + title));
    }

    static String fmt(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v); }

    /** Pack sound "mcc15.gr.<key>" (see the staged resource pack) for players that have it, vanilla otherwise. */
    void sound(Player p, String key, Sound fallback) {
        if (!McmFx.packSound(p, "mcc15.gr." + key, 1f, 1f)) p.playSound(p.getLocation(), fallback, 1f, 1f);
    }

    List<Player> online(Mcc15Lane l) {
        List<Player> out = new ArrayList<>();
        for (UUID u : l.members) { Player p = Bukkit.getPlayer(u); if (p != null && p.isOnline() && p.getWorld() == world) out.add(p); }
        return out;
    }

    // ------------------------------------------------------------------ end

    private void endGame(String reason) {
        if (phase == Phase.ENDING || phase == Phase.IDLE || ctx == null) return;
        phase = Phase.ENDING;
        if (task != null) { task.cancel(); task = null; }
        removeEntities();
        flushPaint();
        ctx.broadcast("§6§lGrid Runners §7- " + reason);
        McmFx.title(ctx.participants(), "§6Grid Runners over", "§7" + reason, 5, 50, 10);
        endTask = Bukkit.getScheduler().runTaskLater(plugin, () -> { endTask = null; finishNow(reason); }, FastTest.ticks(100L));
    }

    private void finishNow(String reason) {
        McmGameContext c = ctx;
        if (c == null) return;
        cleanup();
        c.finish(reason);
    }

    private void cleanup() {
        gen++;
        if (task != null) { task.cancel(); task = null; }
        if (endTask != null) { endTask.cancel(); endTask = null; }
        if (loadTimeout != null) { loadTimeout.cancel(); loadTimeout = null; }
        if (ctx != null)
            for (Player p : new ArrayList<>(ctx.participants())) {
                setAttackSpeed(p, 4.0);
                if (p.getWorld() != world) continue;
                p.getInventory().clear();
                for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
                p.setGameMode(GameMode.SURVIVAL);
            }
        removeEntities();
        if (world != null) world.removePluginChunkTickets(plugin);
        phase = Phase.IDLE;
        ctx = null;
    }

    private void removeEntities() {
        if (world == null) return;
        for (Entity e : new ArrayList<>(world.getEntities())) if (!(e instanceof Player)) e.remove();
        for (Mcc15Lane l : lanes) { l.mobs.clear(); l.animals.clear(); }
    }

    @Override
    public void stop() { cleanup(); }

    @Override
    public boolean onLateJoin(Player player, McmGameContext context) {
        if (world == null || lanes.isEmpty() || phase == Phase.IDLE) return false;
        Mcc15Lane own = laneOf.get(player.getUniqueId());
        SpectatorGuard.makeSpectator(player, Mcc15Course.overview(world, own != null ? own.index : 0));
        Msg.send(player, "§7Grid Runners is in progress - you are spectating.");
        return true;
    }

    private SpectatorGuard.Zone spectatorZone(Player p) {
        if (phase == Phase.IDLE || world == null || lanes.isEmpty() || p.getWorld() != world) return null;
        Mcc15Lane own = laneOf.get(p.getUniqueId());
        if (own != null) return new SpectatorGuard.Zone(world, Mcc15Course.shift(Mcc15Course.LANE_BOX, own.index), Mcc15Course.overview(world, own.index));
        return new SpectatorGuard.Zone(world, Mcc15Course.LANE_BOX.clone().union(Mcc15Course.shift(Mcc15Course.LANE_BOX, lanes.size() - 1)),
                Mcc15Course.overview(world, 0));
    }

    /** /mcm skipwait: countdown -> GO now; results wait -> finish now. */
    @Override
    public boolean skipWait() {
        if (ctx == null) return false;
        if (phase == Phase.COUNTDOWN) { go(); return true; }
        if (phase == Phase.ENDING && endTask != null) { endTask.cancel(); endTask = null; finishNow("Grid Runners over"); return true; }
        return false;
    }

    /** /mcm skip: end the current room now (the sprint: end the game). */
    @Override
    public boolean skipRound() {
        if (!isRunning()) return false;
        if (room == Mcc15Course.ROOM_SPRINT) endGame("An admin ended the sprint");
        else nextRoom();
        return true;
    }

    void shutdown() { cleanup(); }
}
