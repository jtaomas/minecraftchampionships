package com.mcm.games.hungergames;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.mcm.api.McmCoins;
import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import com.mcm.api.Waits;
import com.mcm.games.hungergames.map.SgCanvas;
import com.mcm.games.hungergames.map.SgMap;
import com.mcm.games.hungergames.map.SgMapRegistry;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Firework;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.EnchantingInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

/**
 * Modern 1.21.1 MCC-faithful Survival Games / Hunger Games (id: hungergames).
 */
public final class SurvivalGamesGame implements McmGame, Listener {
    private enum Phase { IDLE, BUILDING, COUNTDOWN, GRACE, ACTIVE, LAST_STAND, BETWEEN_ROUNDS }

    private enum CrateState { INCOMING, LANDED, BREAKING }

    private record ImportedChest(int x, int y, int z, LootTable.Tier tier) {}

    private static long chestKey(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    private record AttackRecord(UUID attackerId, long timestampMs) {}
    /** owner 2026-12-17: one landed PvP hit, for the MCC death recap (last 30 seconds). */
    private record Hit(UUID attacker, UUID victim, double damage, long at) {}
    private static final long RECAP_WINDOW_MS = 30_000L;
    private final java.util.ArrayDeque<Hit> recentHits = new java.util.ArrayDeque<>();

    /** One border step: wait {@code wait}s ("NEXT SHRINK"), then shrink over {@code shrink}s to {@code radius}. */
    private record BorderStage(int waitSeconds, int shrinkSeconds, double radius) {}

    private static final class CoinCrate {
        final Location loc;
        CrateState state;
        int dropSecondsLeft;
        UUID breakerId;
        int breakTicksDone;
        final int breakTicksTotal;
        /** Original block under the crate if the game had to place a base there (restored on break / cleanup). */
        Location baseLoc;
        BlockData baseOriginal;
        /** Every block the big 3x3 crate replaced, with what was there before (restored when it is broken). */
        final Map<Location, BlockData> parts = new HashMap<>();

        CoinCrate(Location loc, int dropSecondsLeft, int breakTicksTotal) {
            this.loc = loc;
            this.state = CrateState.INCOMING;
            this.dropSecondsLeft = dropSecondsLeft;
            this.breakTicksTotal = breakTicksTotal;
        }

        Location center() {
            return loc.clone().add(0.5, 0.5, 0.5);
        }
    }

    /** MCC shows level 99 (infinite XP). Reset to this after every enchant / anvil use. */
    private static final int INFINITE_XP_LEVEL = 99;
    private static final int MAX_CHUNKS_SCANNED_PER_TICK = 8;
    private static final long CHUNK_SCAN_BUDGET_NANOS = 12_000_000L;
    private static final double DEFAULT_MAX_HEALTH = 20.0;
    private static final double LAST_STAND_MIN_HEALTH = 2.0;
    private static final double CRATE_BREAK_RANGE_SQ = 4.5 * 4.5;

    private static final Set<String> SKIPPED_WORLD_ENTRIES = Set.of(
            "uid.dat", "session.lock", "map.yml", "level.dat_old", "playerdata", "stats", "entities"
    );
    /** Owner 2026-12-01: no building in any Hunger Games map. Planks/cobblestone are crafting materials only; the
     *  crafting table is the one block that can be placed (tactical TNT is handled separately: it ignites at once). */
    private static final Set<Material> PLACEABLE_BLOCKS = Set.of(Material.CRAFTING_TABLE, Material.CAKE);   // owner 2026-12-01: cakes too
    private static final Set<PotionEffectType> HARMFUL_POTION_EFFECTS = Set.of(
            PotionEffectType.INSTANT_DAMAGE,
            PotionEffectType.POISON,
            PotionEffectType.SLOWNESS,
            PotionEffectType.WEAKNESS
    );

    private final SurvivalGamesPlugin plugin;
    /** owner 2026-12-15: MCC border banner (BORDER SHRINKING! / BORDER LOWERING!). */
    private BorderBanner borderBanner;
    private final ArenaBuilder arenaBuilder = new ArenaBuilder();
    /** The square wall (owner 2026-12-09: particles, not a vanilla world border). */
    private final SoftBorder border = new SoftBorder();
    private final Object importedIoLock = new Object();
    private final Map<String, Integer> runtimeWorldGen = new HashMap<>();

    private volatile boolean running;
    private volatile Phase phase = Phase.IDLE;
    private final AtomicBoolean finished = new AtomicBoolean(false);
    private int buildGeneration;

    private McmGameContext ctx;
    private World world;
    private World importedRuntimeWorld;
    private int importedRuntimeGen;
    private World previousRuntimeToUnload;
    private int previousRuntimeGen;
    private SgMap activeMap;
    private ImportedSgWorld activeImported;
    private String forcedMap;
    private final List<String> roundMaps = new ArrayList<>();
    private int roundIndex;
    private BukkitTask mainTask;
    private BukkitTask importedScanTask;
    private BukkitTask crateVisualTask;

    private final TeamPads teamPads = new TeamPads();
    private final List<ImportedChest> importedChests = new ArrayList<>();
    private final Set<UUID> alive = new LinkedHashSet<>();
    private final Map<UUID, String> sideOfPlayer = new HashMap<>();
    private final List<String> eliminationOrder = new ArrayList<>();
    // owner 2026-12-12 (results site Rounds view): who went out in what order and who killed whom, for the round-end
    // top 5 and the end-of-game top killers
    private final List<UUID> playersOut = new ArrayList<>();
    private final Map<UUID, Integer> roundKills = new HashMap<>();
    private final Map<UUID, Integer> gameKills = new HashMap<>();
    private final Map<UUID, String> playerNames = new HashMap<>();
    private final Map<UUID, String> playerSides = new HashMap<>();
    private final Map<UUID, AttackRecord> lastAttacker = new HashMap<>();
    private final Set<Location> playerPlacedBlocks = new HashSet<>();
    private final Set<UUID> playerPlacedBoats = new HashSet<>();
    /** Death graves (MCC SG: a player's items go into a chest-grave at the death spot instead of lying on the ground). */
    private final List<Grave> graves = new ArrayList<>();
    private final Map<UUID, Location> lastSafeSpot = new HashMap<>();

    private final List<CoinCrate> activeCrates = new ArrayList<>();
    private final List<Integer> scheduledCrateElapsed = new ArrayList<>();
    private int nextCrateScheduleIdx;

    private int phaseSecondsLeft;
    private int phaseTotalSeconds;
    private int gameSecondsLeft;
    private int gameTotalSeconds;
    /** Seconds since PvP started (keeps counting in overtime, unlike gameSecondsLeft). */
    private int activeElapsed;
    private boolean overtime;
    private boolean chestsRefilled;
    private boolean lastStandStarted;
    private int lastStandDecayTick;
    private double borderStartRadius;
    private double borderLastStandRadius;
    private final List<BorderStage> stages = new ArrayList<>();
    private int stageIdx;
    private boolean stageShrinking;
    private int stageSecondsLeft;
    private int stageTotalSeconds;
    private boolean stageWarned;
    /** Radius the border is heading to (or sitting at) right now. */
    private double borderTargetRadius;
    /** Elapsed second at which the final shrink ends and Last Stand starts (for crate scheduling). */
    private int lastStandStartElapsed;
    /** More than one side took part, so the game ends when one side is left (overtime) rather than on a timer. */
    private boolean multiSide;
    private int startPlayers;

    public SurvivalGamesGame(SurvivalGamesPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String id() {
        return "hungergames";
    }

    @Override
    public String displayName() {
        return "Hunger Games (SG)";
    }

    @Override
    public Material icon() {
        return Material.IRON_SWORD;
    }

    @Override
    public String description() {
        return "MCC Survival Games: team spawn pads, staged border, coin crates, Last Stand and overtime.";
    }

    @Override
    public List<String> maps() {
        List<String> all = new ArrayList<>(plugin.getImportedWorlds().keySet());
        all.addAll(SgMapRegistry.ids());
        return all;
    }

    @Override
    public boolean forceNextMap(String id) {
        if (id == null) return false;
        String lower = id.toLowerCase(Locale.ROOT);
        if (!maps().contains(lower)) return false;
        forcedMap = lower;
        return true;
    }

    @Override
    public String currentMap() {
        return running ? activeMapId() : null;
    }

    private String activeMapId() {
        if (activeImported != null) return activeImported.id();
        return activeMap != null ? activeMap.id() : null;
    }

    private String activeMapDisplayName() {
        if (activeImported != null) return activeImported.displayName();
        return activeMap != null ? activeMap.displayName() : "-";
    }

    private int activeMapRadius() {
        if (activeImported != null) return activeImported.radius();
        return activeMap != null ? activeMap.radius() : ArenaBuilder.DEFAULT_RADIUS;
    }

    private boolean activeBoatRecommended() {
        if (activeImported != null) return activeImported.boatRecommended();
        return activeMap != null && activeMap.boatRecommended();
    }

    private int activeCenterX() {
        return activeImported != null ? activeImported.centerX() : 0;
    }

    private int activeCenterY() {
        return activeImported != null ? activeImported.centerY() : ArenaBuilder.BASE_Y;
    }

    private int activeCenterZ() {
        return activeImported != null ? activeImported.centerZ() : 0;
    }

    @Override
    public boolean skipWait() {
        if (!running) return false;
        if (phase == Phase.BETWEEN_ROUNDS) {
            phaseSecondsLeft = 0;
            advanceToNextRound();
            return true;
        }
        if (phase == Phase.COUNTDOWN) {
            phaseSecondsLeft = 0;
            startGraceOrActive();
            return true;
        }
        if (phase == Phase.GRACE) {
            phaseSecondsLeft = 0;
            startActivePhase();
            return true;
        }
        return false;
    }

    @Override
    public boolean skipRound() {
        if (!running || finished.get()) return false;
        if (roundIndex + 1 >= roundMaps.size()) return false;
        endRound("Round " + (roundIndex + 1) + " skipped!", false, true);
        return true;
    }

    @Override
    public void start(McmGameContext ctx) {
        stop();
        final int gen = ++buildGeneration;
        this.ctx = ctx;
        this.running = true;
        this.finished.set(false);
        this.roundMaps.clear();
        this.roundMaps.addAll(selectRoundMaps());
        this.roundIndex = 0;
        this.resultRounds.clear();
        if (roundMaps.isEmpty()) {
            plugin.getLogger().severe("No Survival Games map is installed (plugins/McmSurvivalGames/worlds/<id>/map.yml).");
            endGame("No Survival Games map is installed.");
            return;
        }
        if (roundMaps.size() > 1) {
            ctx.broadcast(ChatColor.GOLD + "Survival Games will play " + ChatColor.YELLOW + roundMaps.size()
                    + " rounds: " + ChatColor.WHITE + String.join(ChatColor.GRAY + " -> " + ChatColor.WHITE,
                    roundMaps.stream().map(this::displayNameForId).toList()));
        }
        startRound(gen);
    }

    private List<String> selectRoundMaps() {
        int rounds = Math.max(1, plugin.getConfig().getInt("rounds", 3));
        Map<String, ImportedSgWorld> imported = plugin.getImportedWorlds();
        List<String> available = maps();
        List<String> chosen = new ArrayList<>();

        if (forcedMap != null) {
            if (available.contains(forcedMap)) chosen.add(forcedMap);
            this.forcedMap = null;
        } else {
            String configuredDefault = plugin.getConfig().getString("default-map", "").trim().toLowerCase(Locale.ROOT);
            if (!configuredDefault.isEmpty()) {
                if (available.contains(configuredDefault)) chosen.add(configuredDefault);
                else {
                    plugin.getLogger().warning("config default-map '" + configuredDefault + "' is not a known map (available: "
                            + String.join(", ", available) + "); ignoring default-map.");
                }
            }
        }

        for (String s : plugin.getConfig().getStringList("round-maps")) {
            if (chosen.size() >= rounds) break;
            if (s == null) continue;
            String id = s.trim().toLowerCase(Locale.ROOT);
            if (!id.isEmpty() && available.contains(id) && !chosen.contains(id)) {
                chosen.add(id);
            } else if (!id.isEmpty() && !available.contains(id)) {
                plugin.getLogger().warning("config round-maps entry '" + id + "' is not installed; skipping.");
            }
        }

        if (chosen.size() < rounds) {
            // Fewer usable round-maps than rounds: fill with other maps, imported (real) maps first when
            // prefer-imported-maps is on (each group shuffled on its own), then the generated arenas.
            List<String> pool = new ArrayList<>();
            if (plugin.getConfig().getBoolean("prefer-imported-maps", true) && !imported.isEmpty()) {
                List<String> imp = new ArrayList<>(imported.keySet());
                java.util.Collections.shuffle(imp, ThreadLocalRandom.current());
                pool.addAll(imp);
            }
            List<String> rest = new ArrayList<>();
            for (String id : SgMapRegistry.ids()) if (!pool.contains(id) && !rest.contains(id)) rest.add(id);
            for (String id : available) if (!pool.contains(id) && !rest.contains(id)) rest.add(id);
            java.util.Collections.shuffle(rest, ThreadLocalRandom.current());
            pool.addAll(rest);
            for (String id : pool) {
                if (chosen.size() >= rounds) break;
                if (!chosen.contains(id)) chosen.add(id);
            }
            // Still short (fewer maps installed than rounds): cycle through the chosen maps again in order (A B A ...),
            // so the same map never plays twice in a row when there is more than one.
            List<String> base = new ArrayList<>(chosen);
            for (int k = 0; chosen.size() < rounds && !base.isEmpty(); k++) {
                chosen.add(base.get(k % base.size()));
            }
        }
        return chosen;
    }

    private String displayNameForId(String id) {
        ImportedSgWorld imp = plugin.getImportedWorlds().get(id);
        if (imp != null) return imp.displayName();
        SgMap m = SgMapRegistry.byId(id);
        return m != null ? m.displayName() : id;
    }

    private void startRound(int gen) {
        if (!running || finished.get() || roundIndex >= roundMaps.size()) return;
        this.phase = Phase.BUILDING;
        this.alive.clear();
        this.sideOfPlayer.clear();
        this.eliminationOrder.clear();
        this.playersOut.clear();
        this.roundKills.clear();
        if (roundIndex == 0) gameKills.clear();
        this.lastAttacker.clear();
        this.recentHits.clear();
        this.activeCrates.clear();
        this.scheduledCrateElapsed.clear();
        this.nextCrateScheduleIdx = 0;
        this.playerPlacedBlocks.clear();
        this.playerPlacedBoats.clear();
        this.graves.clear();
        this.lastSafeSpot.clear();
        this.importedChests.clear();
        this.chestsRefilled = false;
        this.lastStandStarted = false;
        this.lastStandDecayTick = 0;
        resetHeightLimit();
        this.activeElapsed = 0;
        this.overtime = false;
        this.stages.clear();
        this.stageIdx = 0;
        this.stageShrinking = false;
        this.multiSide = false;
        this.startPlayers = 0;
        this.activeImported = null;
        this.activeMap = null;

        if (importedRuntimeWorld != null) {
            previousRuntimeToUnload = importedRuntimeWorld;
            previousRuntimeGen = importedRuntimeGen;
            importedRuntimeWorld = null;
        }

        // loot.* (raw resources, diamond / trident / multishot chances) can be tuned in config.yml without a rebuild
        LootTable.configure(plugin.getConfig().getConfigurationSection("loot"));

        String mapId = roundMaps.get(roundIndex);
        Map<String, ImportedSgWorld> imported = plugin.getImportedWorlds();
        if (imported.containsKey(mapId)) {
            this.activeImported = imported.get(mapId);
        } else {
            this.activeMap = SgMapRegistry.byId(mapId);
        }

        // alive / sideOfPlayer are snapshotted in onArenaBuilt, at the moment players are teleported, so nobody who
        // joins while the arena builds is left outside the game state.
        String roundTag = roundMaps.size() > 1 ? "Round " + (roundIndex + 1) + "/" + roundMaps.size() + " — " : "";

        if (activeImported != null) {
            ctx.broadcast(ChatColor.GOLD + roundTag + "Loading " + ChatColor.YELLOW + activeImported.displayName()
                    + ChatColor.GOLD + " (" + activeImported.id() + ")...");
            prepareAndLoadImportedWorld(activeImported, gen);
            return;
        }

        if (activeMap == null) {
            plugin.getLogger().severe("No Survival Games map found for '" + mapId + "'.");
            endGame("No Survival Games map is installed.");
            return;
        }
        this.world = plugin.getGameWorld();
        int repaired = TeamPads.restoreFromJournal(world, padJournalFile());
        if (repaired > 0) plugin.getLogger().warning("Restored " + repaired + " block(s) from a crashed game's team-pad journal.");
        world.getWorldBorder().reset();   // owner 2026-12-09: particle wall (SoftBorder), no vanilla border
        int initialRadius = plugin.getConfig().getInt("border.initial-radius", activeMap.radius());
        this.borderStartRadius = initialRadius;
        border.setCenter(0.5, 0.5);
        border.setSize(initialRadius * 2.0);
        border.setDamageBuffer(1.0);
        border.setDamageAmount(1.5);
        border.setWarningDistance(8);
        border.setWarningTime(5);

        ctx.broadcast(ChatColor.GOLD + roundTag + "Generating " + ChatColor.YELLOW + activeMap.displayName()
                + ChatColor.GOLD + " (" + activeMap.id() + ")...");
        arenaBuilder.buildAsync(plugin, world, activeMap.id(), this::onArenaBuilt);
    }

    private void prepareAndLoadImportedWorld(ImportedSgWorld imp, int gen) {
        String runtimeName = "mcc_hg_" + imp.id();
        World existing = Bukkit.getWorld(runtimeName);
        if (existing != null && existing == previousRuntimeToUnload) {
            // same map as the previous round: it is unloaded right here, so it must not be unloaded again later
            // (by name that would hit the fresh copy loaded below)
            previousRuntimeToUnload = null;
        }
        if (existing != null) {
            Location fallback = Bukkit.getWorlds().get(0).getSpawnLocation();
            for (Player p : new ArrayList<>(existing.getPlayers())) {
                p.leaveVehicle();
                p.teleport(fallback);
            }
            if (!Bukkit.unloadWorld(existing, false)) {
                plugin.getLogger().warning("Could not unload existing runtime world '" + runtimeName + "'; aborting load.");
                endGame("Failed to unload previous instance of '" + imp.id() + "'.");
                return;
            }
        }

        synchronized (importedIoLock) {
            runtimeWorldGen.put(runtimeName, gen);
        }

        Path targetDir = plugin.getServer().getWorldContainer().toPath().resolve(runtimeName);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            if (!running || buildGeneration != gen) return;
            try {
                synchronized (importedIoLock) {
                    if (!running || buildGeneration != gen) return;
                    runtimeWorldGen.put(runtimeName, gen);
                    deleteRecursivelyWithRetry(targetDir);
                    copyWorldTemplate(imp.templateDir(), targetDir);
                }
            } catch (IOException ex) {
                plugin.getLogger().severe("Failed to copy imported SG world '" + imp.id() + "': " + ex.getMessage());
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (running && buildGeneration == gen) {
                        endGame("Failed to load imported map '" + imp.id() + "'.");
                    }
                });
                return;
            }

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!running || buildGeneration != gen) return;
                if (Bukkit.getWorld(runtimeName) != null) {
                    plugin.getLogger().warning("Runtime world '" + runtimeName + "' already loaded before createWorld().");
                    endGame("Runtime world conflict for '" + imp.id() + "'.");
                    return;
                }
                World loaded = new WorldCreator(runtimeName).createWorld();
                if (loaded == null) {
                    endGame("WorldCreator failed for '" + imp.id() + "'.");
                    return;
                }
                this.world = loaded;
                this.importedRuntimeWorld = loaded;
                this.importedRuntimeGen = gen;
                plugin.configureWorld(loaded);
                loaded.setAutoSave(false);

                loaded.getWorldBorder().reset();   // owner 2026-12-09: particle wall (SoftBorder), no vanilla border
                this.borderStartRadius = imp.radius();
                border.setCenter(imp.centerX() + 0.5, imp.centerZ() + 0.5);
                border.setSize(imp.radius() * 2.0);
                border.setDamageBuffer(1.0);
                border.setDamageAmount(1.5);
                border.setWarningDistance(8);
                border.setWarningTime(5);

                placeMapExtras(imp, loaded);
                scanImportedChestsAndPedestals(imp, loaded, gen);
            });
        });
    }

    /**
     * Owner 2026-12-07: anvils (for the chest books) and a few enchanting tables (no bookshelves near them, so only the
     * low 1-8 enchants) from map.yml {@code anvils:} / {@code enchanting_tables:} (generated by map_build/anvils.py).
     * They go into this round's world copy only; the template world is never changed.
     */
    private void placeMapExtras(ImportedSgWorld imp, World w) {
        int a = placeMapBlocks(w, imp.anvils(), Material.ANVIL);
        int t = placeMapBlocks(w, imp.enchantingTables(), Material.ENCHANTING_TABLE);
        int c = placeMapBlocks(w, imp.craftingTables(), Material.CRAFTING_TABLE);   // owner 2026-12-15: found, not handed out
        if (!imp.anvils().isEmpty() || !imp.enchantingTables().isEmpty() || !imp.craftingTables().isEmpty()) {
            plugin.getLogger().info("Map extras on '" + imp.id() + "': " + a + "/" + imp.anvils().size() + " anvils, "
                    + t + "/" + imp.enchantingTables().size() + " enchanting tables, " + c + "/" + imp.craftingTables().size() + " crafting tables placed.");
        }
    }

    private int placeMapBlocks(World w, List<ImportedSgWorld.BlockSpec> specs, Material m) {
        int placed = 0;
        for (ImportedSgWorld.BlockSpec s : specs) {
            Block b = w.getBlockAt(s.x(), s.y(), s.z());
            if (b.getType() != m && !replaceable(b)) {
                plugin.getLogger().warning("Map extra " + m + " at " + s.x() + "," + s.y() + "," + s.z() + " skipped: "
                        + b.getType() + " is in the way.");
                continue;
            }
            BlockData bd = m.createBlockData();
            if (bd instanceof org.bukkit.block.data.Directional d) {
                try {
                    d.setFacing(org.bukkit.block.BlockFace.valueOf(s.facing().toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException ignored) { /* keep the default facing */ }
            }
            b.setBlockData(bd, false);
            placed++;
        }
        return placed;
    }

    private void scanImportedChestsAndPedestals(ImportedSgWorld imp, World loaded, int gen) {
        int scanR = imp.radius();   // whole map radius: outer chests are filled too
        int minCx = (imp.centerX() - scanR) >> 4;
        int maxCx = (imp.centerX() + scanR) >> 4;
        int minCz = (imp.centerZ() - scanR) >> 4;
        int maxCz = (imp.centerZ() + scanR) >> 4;

        List<int[]> chunks = new ArrayList<>();
        // the border is a square: scan the whole square, not a circle
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                chunks.add(new int[]{cx, cz});
            }
        }
        final Map<Long, LootTable.Tier> planTier = new HashMap<>();
        for (ImportedSgWorld.ChestSpec cs : imp.chests()) {
            planTier.put(chestKey(cs.x(), cs.y(), cs.z()), cs.tier());
        }
        final boolean hasPlan = !planTier.isEmpty();
        final int[] unplanned = {0};
        // Scan Cornucopia (center) chunks first so central chests are guaranteed to be discovered & filled first.
        chunks.sort(Comparator.comparingDouble(c -> {
            double dx = ((c[0] << 4) + 8.0) - imp.centerX();
            double dz = ((c[1] << 4) + 8.0) - imp.centerZ();
            return dx * dx + dz * dz;
        }));

        final int[] idx = {0};
        if (importedScanTask != null) importedScanTask.cancel();
        importedScanTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!running || buildGeneration != gen) {
                if (importedScanTask != null) {
                    importedScanTask.cancel();
                    importedScanTask = null;
                }
                return;
            }
            long tickStart = System.nanoTime();
            int scannedThisTick = 0;
            while (idx[0] < chunks.size() && scannedThisTick < MAX_CHUNKS_SCANNED_PER_TICK) {
                if (scannedThisTick > 0 && (System.nanoTime() - tickStart) >= CHUNK_SCAN_BUDGET_NANOS) {
                    break;
                }
                int[] coord = chunks.get(idx[0]++);
                scannedThisTick++;
                Chunk chunk = loaded.getChunkAt(coord[0], coord[1]);
                for (Entity ent : chunk.getEntities()) {
                    purgeUnsafeLegacyEntity(ent);
                }
                for (BlockState state : chunk.getTileEntities()) {
                    if (state instanceof Chest chest) {
                        LootTable.Tier tier;
                        if (hasPlan) {
                            tier = planTier.get(chestKey(chest.getX(), chest.getY(), chest.getZ()));
                            if (tier == null) {
                                tier = LootTable.Tier.OUTER;
                                unplanned[0]++;
                            }
                        } else {
                            double dist = Math.hypot(chest.getX() - imp.centerX(), chest.getZ() - imp.centerZ());
                            tier = dist <= 20.0 ? LootTable.Tier.CORNUCOPIA : LootTable.Tier.OUTER;
                        }
                        importedChests.add(new ImportedChest(chest.getX(), chest.getY(), chest.getZ(), tier));
                        LootTable.fill(chest.getBlockInventory(), tier);
                    }
                }
            }
            if (idx[0] >= chunks.size()) {
                importedScanTask.cancel();
                importedScanTask = null;
                int nc = 0, ng = 0, nn = 0;
                for (ImportedChest ic : importedChests) {
                    if (ic.tier() == LootTable.Tier.CORNUCOPIA) nc++; else if (ic.tier() == LootTable.Tier.GOOD) ng++; else nn++;
                }
                plugin.getLogger().info("Prepared imported SG map '" + imp.id() + "': " + importedChests.size() + " chests (centre "
                        + nc + ", good " + ng + ", normal " + nn + (hasPlan ? ", " + unplanned[0] + " not in the plan" : ", no plan: radius rule") + ").");
                // owner 2026-12-01: glowing teammates must be visible across the map, not just within the server's
                // default 8-chunk view distance. Players are only drawn in loaded chunks, so widen this world's view.
                try {
                    int vd = plugin.getConfig().getInt("teammate-view-distance", 16);
                    if (vd > 0) { world.setViewDistance(vd); world.setSendViewDistance(vd); }
                } catch (Throwable t) { plugin.getLogger().warning("Could not widen the view distance: " + t); }
                onArenaBuilt();
            }
        }, 1L, 1L);
    }

    private static void deleteRecursivelyWithRetry(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        IOException last = null;
        for (int attempt = 0; attempt < 5; attempt++) {
            try {
                deleteRecursively(dir);
                return;
            } catch (IOException ex) {
                last = ex;
                try {
                    Thread.sleep(80L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw ex;
                }
            }
        }
        if (last != null) throw last;
    }

    private static void deleteRecursively(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }

    private static void copyWorldTemplate(Path source, Path target) throws IOException {
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Path rel = source.relativize(dir);
                if (!rel.toString().isEmpty() && SKIPPED_WORLD_ENTRIES.contains(rel.getName(0).toString())) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                Files.createDirectories(target.resolve(rel));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Path rel = source.relativize(file);
                if (SKIPPED_WORLD_ENTRIES.contains(rel.getFileName().toString())) {
                    return FileVisitResult.CONTINUE;
                }
                Files.copy(file, target.resolve(rel), StandardCopyOption.REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private Path padJournalFile() {
        return plugin.getDataFolder().toPath().resolve("team-pads.journal");
    }

    private void onArenaBuilt() {
        if (!running || ctx == null) return;

        // Snapshot of who plays, taken at the moment players are teleported (closes the "ghost player" window of
        // anyone joining while the arena builds).
        alive.clear();
        sideOfPlayer.clear();
        eliminationOrder.clear();
        List<String> groupKeys = new ArrayList<>();
        List<List<Player>> groups = new ArrayList<>();
        Set<UUID> added = new HashSet<>();
        for (Map.Entry<String, List<Player>> entry : ctx.sides().entrySet()) {
            List<Player> grp = new ArrayList<>();
            for (Player p : entry.getValue()) {
                if (p != null && p.isOnline() && added.add(p.getUniqueId())) {
                    grp.add(p);
                    alive.add(p.getUniqueId());
                    sideOfPlayer.put(p.getUniqueId(), entry.getKey());
                }
            }
            if (!grp.isEmpty()) {
                groupKeys.add(entry.getKey());
                groups.add(grp);
            }
        }
        for (Player p : ctx.participants()) {
            if (p != null && p.isOnline() && added.add(p.getUniqueId())) {
                String key = "SOLO:" + p.getUniqueId();
                alive.add(p.getUniqueId());
                sideOfPlayer.put(p.getUniqueId(), key);
                groupKeys.add(key);
                groups.add(new ArrayList<>(List.of(p)));
            }
        }
        startPlayers = alive.size();
        multiSide = groups.size() > 1;

        // One coloured spawn pad per team, built around the map centre (any map).
        teamPads.restore(world);
        List<Material> concretes = new ArrayList<>();
        List<Integer> sizes = new ArrayList<>();
        for (int g = 0; g < groups.size(); g++) {
            String key = groupKeys.get(g);
            concretes.add(TeamPads.concreteFor(key.startsWith("TEAM:") ? key.substring(5) : null));
            sizes.add(groups.get(g).size());
        }
        if (activeImported != null && activeImported.pads().size() >= groups.size()) {
            teamPads.useFixed(world, activeImported.pads(), concretes, sizes);
        } else {
            int padMin = 24;
            int padMax = Math.max(padMin, Math.min(48, activeMapRadius() - 12));
            teamPads.build(world, activeCenterX(), activeCenterZ(), concretes, sizes, this::findSafeTopY, padMin, padMax);
        }
        if (activeImported == null) teamPads.saveJournal(padJournalFile());
        StringBuilder padLog = new StringBuilder();
        int slotCount = 0;
        for (TeamPads.Pad pad : teamPads.pads()) {
            slotCount += pad.slots().size();
            padLog.append(" [").append(pad.concrete().name().replace("_CONCRETE", "")).append(' ')
                    .append(pad.cx()).append(',').append(pad.y()).append(',').append(pad.cz()).append(']');
        }
        plugin.getLogger().info("Team pads on " + activeMapId() + ": " + teamPads.pads().size() + " pads, " + slotCount
                + " slots for " + startPlayers + " players:" + padLog);

        for (int g = 0; g < groups.size(); g++) {
            TeamPads.Pad pad = teamPads.pads().get(g);
            List<Player> grp = groups.get(g);
            for (int j = 0; j < grp.size(); j++) {
                Player p = grp.get(j);
                readyPlayer(p, pad.slots().get(j % pad.slots().size()).clone());
            }
        }
        unloadPreviousRuntimeWorld();

        gameTotalSeconds = Math.max(30, plugin.getConfig().getInt("timings.game-seconds", 448)
                + (activeImported != null ? activeImported.extraSeconds() : 0));   // owner 2026-12-14: map.yml extra_seconds
        gameSecondsLeft = gameTotalSeconds;
        activeElapsed = 0;
        overtime = false;
        borderLastStandRadius = plugin.getConfig().getDouble("border.last-stand-radius", 20.0);
        buildBorderStages();
        scheduleCoinCrates(lastStandStartElapsed);

        int countdown = Waits.seconds(plugin.getConfig().getInt("timings.countdown-seconds", 15));
        if (countdown <= 0) {
            startGraceOrActive();
            return;
        }

        phase = Phase.COUNTDOWN;
        phaseSecondsLeft = countdown;
        phaseTotalSeconds = countdown;
        startTickLoop();
        updateHudTimer();
        updateSidebar();
    }

    /**
     * Staged border (MCC: NEXT SHRINK -> SHRINKING -> ... -> FINAL SHRINK -> LAST STAND). MCC does not publish its
     * schedule (research: "phases are on the order of 20-60 seconds ... first shrink ~5 min in"), so the defaults are
     * ours, inside those observations. Each stage: wait N s, then shrink over M s to P % of the starting radius; the
     * last stage always shrinks to border.last-stand-radius.
     */
    private void buildBorderStages() {
        stages.clear();
        double start = Math.max(borderLastStandRadius + 4.0, borderStartRadius);
        List<Map<?, ?>> raw = plugin.getConfig().getMapList("border.stages");
        List<int[]> parsed = new ArrayList<>();
        for (Map<?, ?> m : raw) {
            int wait = toInt(m.get("wait"), 60);
            int shrink = toInt(m.get("shrink"), 30);
            int pct = toInt(m.get("radius-percent"), 50);
            int fixedR = m.containsKey("size") ? Math.max(4, toInt(m.get("size"), 0) / 2)
                    : (m.containsKey("radius") ? Math.max(2, toInt(m.get("radius"), 0)) : -1);
            parsed.add(new int[]{Math.max(1, wait), Math.max(1, shrink), pct, fixedR});
        }
        if (parsed.isEmpty()) {
            parsed.add(new int[]{180, 120, 62, 128});
            parsed.add(new int[]{35, 40, 30, 60});
            parsed.add(new int[]{20, 35, 0, -1});
        }
        // owner 2026-12-14: map.yml extra_seconds lengthens the first wait (the round timer grows by the same amount)
        int extraWait = activeImported != null ? activeImported.extraSeconds() : 0;
        if (extraWait > 0) {
            if (activeImported.borderSchedule().isEmpty()) parsed.get(0)[0] += extraWait;
        }
        double prev = start;
        int elapsed = 0;
        if (activeImported != null) {
            // per-map schedule first (if configured in map.yml)
            for (int[] sc : activeImported.borderSchedule()) {
                double r = Math.max(borderLastStandRadius + 4.0, Math.min(prev - 1.0, sc[2] / 2.0));
                stages.add(new BorderStage(sc[0], sc[1], r));
                prev = r;
                start = r;
                elapsed += sc[0] + sc[1];
            }
        }
        for (int i = 0; i < parsed.size(); i++) {
            int[] st = parsed.get(i);
            boolean last = i == parsed.size() - 1;
            double desired = st[3] > 0 ? st[3] : (start * st[2] / 100.0);
            double radius = last ? Math.min(prev, borderLastStandRadius)
                    : Math.max(borderLastStandRadius + 2.0, Math.min(prev - 1.0, desired));
            stages.add(new BorderStage(st[0], st[1], radius));
            prev = radius;
            elapsed += st[0] + st[1];
        }
        lastStandStartElapsed = elapsed;
    }

    private static int toInt(Object o, int def) {
        return o instanceof Number n ? n.intValue() : def;
    }

    private void scheduleCoinCrates(int activeSpanSeconds) {
        scheduledCrateElapsed.clear();
        nextCrateScheduleIdx = 0;
        int crateCount = Math.max(0, plugin.getConfig().getInt("timings.crate-count", 4));
        if (crateCount == 0) return;

        int dropSeconds = Math.max(3, plugin.getConfig().getInt("timings.crate-drop-seconds", 20));
        int activeSpan = Math.max(10, activeSpanSeconds);
        int earliest = Math.min(35, Math.max(6, activeSpan / 5));
        int latest = Math.max(earliest, activeSpan - dropSeconds - 4);

        if (crateCount == 1 || latest <= earliest) {
            scheduledCrateElapsed.add((earliest + latest) / 2);
            return;
        }
        double step = (double) (latest - earliest) / (crateCount - 1);
        for (int i = 0; i < crateCount; i++) {
            int t = (int) Math.round(earliest + step * i);
            if (scheduledCrateElapsed.isEmpty() || t > scheduledCrateElapsed.get(scheduledCrateElapsed.size() - 1)) {
                scheduledCrateElapsed.add(t);
            } else {
                scheduledCrateElapsed.add(scheduledCrateElapsed.get(scheduledCrateElapsed.size() - 1) + 2);
            }
        }
    }

    /** Teleport a player to his start spot with full health and the starter kit (round start and late joiners). */
    private void readyPlayer(Player p, Location spawn) {
        if (p.isDead()) p.spigot().respawn();
        p.leaveVehicle();
        p.teleport(spawn);
        p.setGameMode(GameMode.ADVENTURE);   // owner 2026-12-15: nobody places or breaks blocks; crafting tables are found on the map
        resetMaxHealth(p);
        p.setHealth(DEFAULT_MAX_HEALTH);
        p.setAbsorptionAmount(0.0);
        p.setFireTicks(0);
        p.setFallDistance(0f);
        for (PotionEffect eff : p.getActivePotionEffects()) p.removePotionEffect(eff.getType());
        p.setFoodLevel(20);
        p.setSaturation(20.0f); // MCC 8+: full saturation at start
        p.setLevel(INFINITE_XP_LEVEL);
        p.setExp(0f);
        p.getInventory().clear();
        giveStarterKit(p);
    }

    private void giveStarterKit(Player p) {
        ItemStack compass = new ItemStack(Material.COMPASS, 1);
        ItemMeta meta = compass.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.AQUA + "Crate Tracker");
            meta.setLore(List.of(ChatColor.GRAY + "Points to active Coin Crates"));
            compass.setItemMeta(meta);
        }
        p.getInventory().addItem(compass);
        // owner 2026-12-15: no starting crafting tables any more; 30 per map are placed by map.yml crafting_tables
        if (activeBoatRecommended()) {
            p.getInventory().addItem(new ItemStack(Material.OAK_BOAT, 1));
        }

        ItemStack boots = new ItemStack(Material.LEATHER_BOOTS);
        if (boots.getItemMeta() instanceof LeatherArmorMeta lMeta) {
            lMeta.setColor(teamColorToBukkit(ctx.teamColor(ctx.teamOf(p.getUniqueId()))));
            boots.setItemMeta(lMeta);
        }
        p.getInventory().setBoots(boots);
    }

    private static void resetMaxHealth(Player p) {
        AttributeInstance attr = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
        if (attr != null && attr.getBaseValue() != DEFAULT_MAX_HEALTH) {
            attr.setBaseValue(DEFAULT_MAX_HEALTH);
        }
    }

    private Color teamColorToBukkit(ChatColor cc) {
        if (cc == null) return Color.WHITE;
        return switch (cc) {
            case RED, DARK_RED -> Color.RED;
            case GOLD -> Color.ORANGE;
            case YELLOW -> Color.YELLOW;
            case GREEN -> Color.LIME;
            case DARK_GREEN -> Color.GREEN;
            case DARK_AQUA -> Color.TEAL;
            case AQUA -> Color.AQUA;
            case BLUE, DARK_BLUE -> Color.BLUE;
            case DARK_PURPLE -> Color.PURPLE;
            case LIGHT_PURPLE -> Color.FUCHSIA;
            default -> Color.WHITE;
        };
    }

    private void startGraceOrActive() {
        recordRound(activeMapDisplayName());
        // owner 2026-12-11 (Pixar: 7 players missed the pool on the drop): no fall damage for the opening drop on these maps
        String mid = activeMapId();
        noFallUntil = mid != null && plugin.getConfig().getStringList("no-fall-damage-at-start").contains(mid)
                ? System.currentTimeMillis() + 1000L * plugin.getConfig().getInt("no-fall-damage-seconds", 30) : 0L;
        int grace = Waits.seconds(plugin.getConfig().getInt("timings.grace-seconds", 25));
        if (grace <= 0) {
            startActivePhase();
            return;
        }
        phase = Phase.GRACE;
        // owner 2026-12-15: border banner bar, shown now so it sits right under the core's timer bar
        if (borderBanner != null) borderBanner.clear();
        borderBanner = new BorderBanner(plugin, () -> ctx);
        borderBanner.prepare(ctx.participants());
        phaseSecondsLeft = grace;
        phaseTotalSeconds = grace;
        ctx.broadcast(ChatColor.GREEN + "GO! " + ChatColor.YELLOW + "Grace period active for " + grace + "s! Enchanting & anvils have infinite levels!");
        for (Player p : ctx.participants()) {
            if (!McmFx.packSound(p, "mcc.go", 0.8f, 1f)) p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1.2f);
        }
        if (mainTask == null) {
            startTickLoop();
        }
        updateHudTimer();
    }

    private void startActivePhase() {
        phase = Phase.ACTIVE;
        ctx.broadcast(ChatColor.RED + "[⚠] The grace period has ended. PvP enabled!");   // MCC FS frame 024355
        ctx.banner(ctx.participants(), McmGameContext.BANNER_SWORDS, "GRACE PERIOD\nOVER!");   // owner 2026-12-16: MCC event banner
        for (Player p : ctx.participants()) {
            p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.5f, 1.0f);
        }
        activeElapsed = 0;
        borderTargetRadius = border.getSize() / 2.0;
        if (stages.isEmpty()) {
            startLastStand();
        } else {
            beginStage(0);
        }

        startCrateVisualTask();
        if (mainTask == null) {
            startTickLoop();
        }
        updateHudTimer();
    }

    private void beginStage(int idx) {
        stageIdx = idx;
        stageShrinking = false;
        stageWarned = false;
        stageTotalSeconds = stages.get(idx).waitSeconds();
        stageSecondsLeft = stageTotalSeconds;
    }

    private boolean isFinalStage() {
        return stageIdx >= stages.size() - 1;
    }

    // owner 2026-12-15: MCC-style game sounds from the pack (mcc.survival_games.*, see resourcepack/src/add_game_sounds.py)
    private static final String GS = "mcc.survival_games.";

    /** Pack game sound for one player (own position); players without the pack hear the vanilla fallback (may be null). */
    private void gameSound(Player p, String moment, float vol, Sound fallback, float fvol, float fpitch) {
        if (McmFx.packSound(p, GS + moment, vol, 1f)) return;
        if (fallback != null) p.playSound(p.getLocation(), fallback, fvol, fpitch);
    }

    /** Pack game sound at a spot for everyone in the arena world (positional); players without the pack hear the fallback (may be null). */
    private void gameSoundAt(Location at, String moment, float vol, Sound fallback, float fvol, float fpitch) {
        if (world == null || at == null) return;
        for (Player p : world.getPlayers()) {
            if (McmFx.hasPack(p)) p.playSound(at, "minecraft:" + GS + moment, org.bukkit.SoundCategory.MASTER, vol, 1f);
            else if (fallback != null) p.playSound(at, fallback, fvol, fpitch);
        }
    }

    private void tickBorderStages() {
        if (stageIdx >= stages.size()) return;
        BorderStage st = stages.get(stageIdx);
        stageSecondsLeft--;
        if (!stageShrinking) {
            if (!stageWarned && stageSecondsLeft <= 30 && stageSecondsLeft > 0) {
                stageWarned = true;
                int secs = stageSecondsLeft;
                ctx.broadcast(ChatColor.RED + "[⚠] The border will start shrinking in " + secs + " seconds.");   // MCC: whole line red, [⚠] prefix
                // owner 2026-12-16: MCC event banner (was a gold subtitle)
                ctx.banner(ctx.participants(), McmGameContext.BANNER_WARNING, (isFinalStage() ? "FINAL SHRINK" : "BORDER SHRINKS") + "\nIN " + secs + "S");
                for (Player p : ctx.participants()) gameSound(p, "border_siren", 0.8f, Sound.BLOCK_BELL_USE, 0.8f, 1.0f);
            }
            if (stageSecondsLeft <= 0) {
                stageShrinking = true;
                stageTotalSeconds = st.shrinkSeconds();
                stageSecondsLeft = st.shrinkSeconds();
                borderTargetRadius = st.radius();
                border.setSize(st.radius() * 2.0, Math.max(1, st.shrinkSeconds()));
                boolean fin = isFinalStage();
                // owner 2026-12-09: the height limit comes down WITH the final shrink (it used to wait for Last Stand and
                // barely moved before the round ended), so it is on the ground when Last Stand starts.
                if (fin && plugin.getConfig().getBoolean("border.height-limit.with-final-shrink", true))
                    startHeightLimit(Math.max(5, st.shrinkSeconds()));
                ctx.broadcast(ChatColor.RED + "[⚠] " + (fin ? "The border is making its final shrink!" : "The border is shrinking!"));   // MCC FS frame 024855
                // owner 2026-12-15: MCC's BORDER SHRINKING! banner (it plays the border_shrink sound); the final shrink
                // keeps its FINAL SHRINK! title and also shows BORDER LOWERING! when the height limit comes down with it
                if (borderBanner != null) {
                    borderBanner.show(ctx.participants(), BorderBanner.Kind.SHRINKING);
                    if (fin) {
                        ctx.banner(ctx.participants(), McmGameContext.BANNER_SHRINK, "FINAL\nSHRINK!");   // owner 2026-12-16 (was a title)
                        if (plugin.getConfig().getBoolean("border.height-limit.with-final-shrink", true)) {
                            BorderBanner bb = borderBanner;
                            Bukkit.getScheduler().runTaskLater(plugin, () -> { if (borderBanner == bb) bb.show(ctx.participants(), BorderBanner.Kind.LOWERING); }, 70L);
                        }
                    }
                } else {
                    ctx.banner(ctx.participants(), McmGameContext.BANNER_SHRINK, fin ? "FINAL\nSHRINK!" : "BORDER\nSHRINKING!");
                    for (Player p : ctx.participants()) gameSound(p, "border_shrink", 0.9f, Sound.EVENT_RAID_HORN, 0.8f, 1.0f);
                }
            }
        } else if (stageSecondsLeft <= 0) {
            if (isFinalStage()) {
                stageIdx = stages.size();
                startLastStand();
            } else {
                beginStage(stageIdx + 1);
            }
        }
    }

    // ---- Team glow: teammates see each other glowing (per-viewer packets; enemies never see it) ----
    private BukkitTask teamGlowTask;
    private final Set<UUID> teamGlowSent = new HashSet<>();

    private void startTeamGlowTask() {
        if (teamGlowTask != null) return;
        teamGlowTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickTeamGlow, 10L, 10L);
    }

    private void tickTeamGlow() {
        if (mainTask == null || ctx == null || !running) {
            clearTeamGlowAll();
            if (teamGlowTask != null) { teamGlowTask.cancel(); teamGlowTask = null; }
            return;
        }
        if (!TeamGlowPackets.available()) return;
        if (phase != Phase.GRACE && phase != Phase.ACTIVE && phase != Phase.LAST_STAND && phase != Phase.COUNTDOWN) {
            clearTeamGlowAll();
            return;
        }
        Set<UUID> now = new HashSet<>();
        for (UUID tid : alive) {
            Player t = Bukkit.getPlayer(tid);
            if (t == null || !t.isOnline() || t.getGameMode() == GameMode.SPECTATOR) continue;
            String side = sideOfPlayer.get(tid);
            if (side == null || side.startsWith("SOLO:")) continue;
            boolean any = false;
            for (Player v : ctx.participants()) {
                if (v == null || !v.isOnline() || v.getUniqueId().equals(tid)) continue;
                if (!side.equals(sideOfPlayer.get(v.getUniqueId()))) continue;
                TeamGlowPackets.send(v, t, true);
                any = true;
            }
            if (any) now.add(tid);
        }
        for (UUID old : new ArrayList<>(teamGlowSent)) {
            if (!now.contains(old)) clearTeamGlow(old);
        }
        teamGlowSent.clear();
        teamGlowSent.addAll(now);
    }

    /** Sends the real (non-fake) flags of {@code targetId} to the viewers who were shown it glowing. */
    private void clearTeamGlow(UUID targetId) {
        teamGlowSent.remove(targetId);
        if (ctx == null || targetId == null) return;
        Player t = Bukkit.getPlayer(targetId);
        String side = sideOfPlayer.get(targetId);
        if (t == null || !t.isOnline() || side == null) return;
        for (Player v : ctx.participants()) {
            if (v == null || !v.isOnline() || v.getUniqueId().equals(targetId)) continue;
            if (side.equals(sideOfPlayer.get(v.getUniqueId()))) TeamGlowPackets.send(v, t, false);
        }
    }

    private void clearTeamGlowAll() {
        for (UUID id : new ArrayList<>(teamGlowSent)) clearTeamGlow(id);
        teamGlowSent.clear();
    }

    private void clearGlowing(Player p) {
        if (p != null) clearTeamGlow(p.getUniqueId());
    }

    private void clearGlowingAll() {
        clearTeamGlowAll();
        if (teamGlowTask != null) { teamGlowTask.cancel(); teamGlowTask = null; }
    }

    private void startOvertime() {
        overtime = true;
        ctx.broadcast(ChatColor.DARK_RED + "" + ChatColor.BOLD + "OVERTIME! " + ChatColor.RED + "The game goes on until one team is left!");
        ctx.banner(ctx.participants(), McmGameContext.BANNER_CLOCK, "OVERTIME!");   // owner 2026-12-16: MCC event banner (was a title)
        for (Player p : ctx.participants()) {
            p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.6f, 0.8f);
        }
    }

    private void startTickLoop() {
        if (mainTask != null) mainTask.cancel();
        mainTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSecond, 20L, 20L);
        startTeamGlowTask();
    }

    private void startCrateVisualTask() {
        if (crateVisualTask != null) crateVisualTask.cancel();
        crateVisualTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickCrates5Ticks, 5L, 5L);
    }

    /** Boss bar label + time for the current phase (MCC: GAME STARTING IN / GRACE PERIOD / NEXT SHRINK / SHRINKING / FINAL SHRINK / LAST STAND / OVERTIME!). */
    private void updateHudTimer() {
        if (ctx == null) return;
        String label;
        int secs, total;
        boolean showTime = true;
        switch (phase) {
            case COUNTDOWN -> { label = McmGameContext.GAME_STARTING_IN; secs = phaseSecondsLeft; total = Math.max(1, phaseTotalSeconds); }
            case GRACE -> { label = "GRACE PERIOD"; secs = phaseSecondsLeft; total = Math.max(1, phaseTotalSeconds); }
            case BETWEEN_ROUNDS -> { label = "NEXT ROUND"; secs = phaseSecondsLeft; total = Math.max(1, phaseTotalSeconds); }
            case ACTIVE, LAST_STAND -> {
                if (overtime) {
                    label = "OVERTIME!"; secs = 1; total = 1; showTime = false;
                } else if (phase == Phase.LAST_STAND) {
                    label = "LAST STAND"; secs = gameSecondsLeft; total = gameTotalSeconds;
                } else if (stageShrinking) {
                    label = isFinalStage() ? "FINAL SHRINK" : "SHRINKING"; secs = stageSecondsLeft; total = Math.max(1, stageTotalSeconds);
                } else {
                    label = "NEXT SHRINK"; secs = stageSecondsLeft; total = Math.max(1, stageTotalSeconds);
                }
            }
            default -> { return; }
        }
        if (showTime) {
            ctx.setTimer(Math.max(0, secs), Math.max(1, total), label);
        } else {
            ctx.setTimer(Math.max(0, secs), Math.max(1, total));
            ctx.setTimerLabel(label, false);
        }
    }

    private void tickSecond() {
        if (!running || ctx == null) return;
        if (activeImported != null && !activeImported.carts().isEmpty() && phase != Phase.BUILDING) {
            ensureMapCarts();
        }

        if (phase == Phase.BETWEEN_ROUNDS) {
            if (--phaseSecondsLeft <= 0) {
                advanceToNextRound();
            } else {
                updateHudTimer();
                updateSidebar();
            }
            return;
        }

        if (phase == Phase.COUNTDOWN) {
            updateHudTimer();
            McmFx.countdownTitle(ctx.participants(), "Starting in", phaseSecondsLeft);
            for (Player p : ctx.participants()) {
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.8f, 1.0f);
            }
            if (--phaseSecondsLeft <= 0) {
                startGraceOrActive();
            }
            updateSidebar();
            return;
        }

        if (phase == Phase.GRACE) {
            if (--phaseSecondsLeft <= 0) {
                startActivePhase();
            }
            updateHudTimer();
            updateCompassAndActionBar();
            updateSidebar();
            return;
        }

        // ACTIVE or LAST_STAND (and overtime)
        activeElapsed++;
        if (gameSecondsLeft > 0) gameSecondsLeft--;
        if (!overtime && gameSecondsLeft <= 0) {
            if (multiSide) {
                startOvertime();
            } else {
                endRound("Time's up!", true, false);
                return;
            }
        }

        int elapsed = activeElapsed;
        // Owner 2026-12-07: the middle-chest refill is off (too strong); timings.refill-middle: true brings it back,
        // announcements included. Off = no refill and no chat / title.
        int refillAt = plugin.getConfig().getInt("timings.refill-at-elapsed-seconds", 0);
        if (plugin.getConfig().getBoolean("timings.refill-middle", false)
                && refillAt > 0 && !chestsRefilled && elapsed >= refillAt) {
            chestsRefilled = true;
            refillActiveChests();
            ctx.broadcast(ChatColor.RED + "[⚠] The middle chests have been restocked!");
            ctx.banner(ctx.participants(), McmGameContext.BANNER_CHEST, "MIDDLE CHESTS\nREFILLED!");   // owner 2026-12-16 (was a title)
            for (Player p : ctx.participants()) {
                p.playSound(p.getLocation(), Sound.BLOCK_CHEST_OPEN, 1.0f, 1.0f);
            }
        }

        if (phase == Phase.ACTIVE
                && nextCrateScheduleIdx < scheduledCrateElapsed.size()
                && elapsed >= scheduledCrateElapsed.get(nextCrateScheduleIdx)) {
            nextCrateScheduleIdx++;
            announceCoinCrate();
        }

        tickIncomingCrates();
        tickBorderStages();
        if (phase == Phase.LAST_STAND) {
            tickLastStandDecay();
        }

        checkWinCondition();
        if (!running) return;

        updateHudTimer();
        updateCompassAndActionBar();
        updateSidebar();
    }

    /** Owner 2026-12-01: only the middle (cornucopia) chests are refilled; every other chest keeps what is left. */
    private void refillActiveChests() {
        if (activeImported == null) {
            arenaBuilder.restockChests(world);
            return;
        }
        for (ImportedChest entry : importedChests) {
            if (entry.tier() != LootTable.Tier.CORNUCOPIA) continue;
            Block b = world.getBlockAt(entry.x(), entry.y(), entry.z());
            if (b.getState() instanceof Chest chest) {
                LootTable.refill(chest.getBlockInventory(), entry.tier());
            }
        }
    }

    private int findSafeTopY(int x, int z) {
        if (activeImported == null) {
            return arenaBuilder.findSafeTopY(world, x, z);
        }
        int minY = Math.max(world.getMinHeight() + 1, activeImported.minY());
        int maxY = Math.min(world.getMaxHeight() - 2, activeImported.maxY());
        for (int y = maxY; y >= minY; y--) {
            Material m = world.getBlockAt(x, y, z).getType();
            if (!m.isAir() && m != Material.WATER && m != Material.LAVA && !m.name().endsWith("_LEAVES")) {
                return y;
            }
        }
        return activeImported.centerY();
    }

    private void announceCoinCrate() {
        int dropSeconds = Math.max(3, plugin.getConfig().getInt("timings.crate-drop-seconds", 20));
        int breakSeconds = Math.max(1, plugin.getConfig().getInt("timings.crate-break-seconds", 6));

        // The crate must still be inside the border when it lands and is broken: use the radius the border is
        // heading to (or the next stage's radius if a shrink starts before the crate lands).
        double projectedRadius = Math.min(border.getSize() / 2.0, borderTargetRadius);
        int horizon = dropSeconds + breakSeconds + 4;
        if (!stageShrinking && stageIdx < stages.size() && stageSecondsLeft <= horizon) {
            projectedRadius = Math.min(projectedRadius, stages.get(stageIdx).radius());
        }
        projectedRadius = Math.max(borderLastStandRadius, projectedRadius);
        double maxR = Math.max(4.0, projectedRadius - 6.0);
        double minR = Math.min(6.0, maxR * 0.4);

        int cx = activeCenterX();
        int cz = activeCenterZ();
        Location chosen = null;

        if (activeImported != null && !activeImported.crateSites().isEmpty()) {
            // map-defined sites (flat, open, reachable): random site inside the radius the border is heading to
            List<int[]> ok = new ArrayList<>();
            for (int[] site : activeImported.crateSites()) {
                double d = Math.max(Math.abs(site[0] - cx), Math.abs(site[2] - cz));
                if (d > projectedRadius - 6.0) continue;
                Location l = new Location(world, site[0], site[1], site[2]);
                if (findCrateAt(l) != null) continue;
                ok.add(site);
            }
            if (!ok.isEmpty()) {
                int[] site = ok.get(ThreadLocalRandom.current().nextInt(ok.size()));
                chosen = new Location(world, site[0], site[1], site[2]);
            }
        }

        for (int attempt = 0; chosen == null && attempt < 28; attempt++) {
            double angle = ThreadLocalRandom.current().nextDouble() * Math.PI * 2.0;
            double dist = minR + ThreadLocalRandom.current().nextDouble() * Math.max(1.0, maxR - minR);
            int x = cx + (int) Math.round(Math.cos(angle) * dist);
            int z = cz + (int) Math.round(Math.sin(angle) * dist);
            int topY = findSafeTopY(x, z);
            Block ground = world.getBlockAt(x, topY, z);
            Block cratePos = world.getBlockAt(x, topY + 1, z);
            Block headPos = world.getBlockAt(x, topY + 2, z);
            if (ground.getType().isSolid()
                    && !ground.isLiquid()
                    && cratePos.isPassable() && !cratePos.isLiquid()
                    && headPos.isPassable() && !headPos.isLiquid()
                    && findCrateAt(cratePos.getLocation()) == null) {
                chosen = cratePos.getLocation();
                break;
            }
        }
        if (chosen == null) {
            int topY = findSafeTopY(cx, cz);
            chosen = new Location(world, cx, topY + 1, cz);
        }

        CoinCrate crate = new CoinCrate(chosen, dropSeconds, breakSeconds * 20);
        activeCrates.add(crate);

        airdropChat("incoming", chosen, null);
        ctx.banner(ctx.participants(), McmGameContext.BANNER_STAR, "COIN CRATE\nINCOMING!");   // owner 2026-12-16 (was a title)
        for (Player p : ctx.participants()) {
            gameSound(p, "airdrop_incoming", 0.8f, Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 0.8f);
        }
    }

    private void tickIncomingCrates() {
        for (CoinCrate crate : activeCrates) {
            if (crate.state != CrateState.INCOMING) continue;
            crate.dropSecondsLeft--;
            if (crate.dropSecondsLeft <= 0) {
                landCoinCrate(crate);
            }
        }
    }

    private void landCoinCrate(CoinCrate crate) {
        crate.state = CrateState.LANDED;
        Block base = world.getBlockAt(crate.loc.getBlockX(), crate.loc.getBlockY() - 1, crate.loc.getBlockZ());
        if (!base.getType().isSolid() || base.isLiquid()) {
            crate.baseLoc = base.getLocation();
            crate.baseOriginal = base.getBlockData();
            base.setType(Material.GOLD_BLOCK, false);
        }
        buildBigCrate(crate);

        Firework fw = (Firework) world.spawnEntity(crate.center().add(0.0, 1.0, 0.0), EntityType.FIREWORK_ROCKET);
        FireworkMeta meta = fw.getFireworkMeta();
        meta.addEffect(FireworkEffect.builder().withColor(Color.LIME, Color.YELLOW).with(FireworkEffect.Type.BALL_LARGE).build());
        meta.setPower(1);
        fw.setFireworkMeta(meta);

        airdropChat("landed", crate.loc, null);
        gameSoundAt(crate.center(), "airdrop_land", 1.2f, null, 0f, 1f);   // heavy thud everyone near the drop hears
        ctx.banner(ctx.participants(), McmGameContext.BANNER_STAR, "COIN CRATE\nLANDED!");   // owner 2026-12-16 (was a title)
    }

    /** [MCC] Coins in one crate: 180 team pool, split across rounds like every other SG award (a whole game = MCC's one game). */
    private double crateCoins() {
        return scaleCoins(Math.max(0, plugin.getConfig().getInt("coins.airdrop", 180))) * teamScale();
    }

    /** Coin amount for chat: whole numbers without ".0", halves as "32.5". */
    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(Math.round(v * 10) / 10.0);
    }

    /**
     * The crate is a 3x3, 2-high block of barrels with gold corners so it is easy to spot (owner 2026-12-01).
     * Only air / passable spots are used around the centre, so the map's own blocks are never overwritten, and every
     * replaced block is remembered and put back when the crate is broken.
     */
    private void buildBigCrate(CoinCrate crate) {
        int x = crate.loc.getBlockX(), y = crate.loc.getBlockY(), z = crate.loc.getBlockZ();
        for (int dy = 0; dy <= 1; dy++)
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++) {
                    Block b = world.getBlockAt(x + dx, y + dy, z + dz);
                    boolean core = dx == 0 && dz == 0 && dy == 0;
                    if (!core && (!b.isPassable() || b.isLiquid())) continue;
                    if (!core && activeCrates.stream().anyMatch(o -> o != crate && o.parts.containsKey(b.getLocation()))) continue;
                    boolean corner = dx != 0 && dz != 0;
                    Material m = dy == 0 ? (corner ? Material.GOLD_BLOCK : Material.BARREL)
                            : (dx == 0 && dz == 0 ? Material.GOLD_BLOCK : corner ? Material.AIR : Material.BARREL);
                    if (m == Material.AIR) continue;
                    crate.parts.put(b.getLocation(), b.getBlockData());
                    playerPlacedBlocks.remove(b.getLocation());
                    b.setType(m, false);
                }
    }

    private void removeBigCrate(CoinCrate crate) {
        for (Map.Entry<Location, BlockData> e : crate.parts.entrySet()) {
            world.getBlockAt(e.getKey()).setBlockData(e.getValue(), false);
        }
        crate.parts.clear();
    }

    private void tickCrates5Ticks() {
        if (!running || world == null) return;
        heightLimitTick();
        borderTick();
        Iterator<CoinCrate> it = activeCrates.iterator();
        while (it.hasNext()) {
            CoinCrate crate = it.next();
            Color beamColor = switch (crate.state) {
                case INCOMING -> Color.WHITE;
                case LANDED -> Color.LIME;
                case BREAKING -> Color.RED;
            };
            spawnBeaconBeam(crate.center(), beamColor);

            if (crate.state != CrateState.BREAKING) continue;

            Player breaker = crate.breakerId != null ? Bukkit.getPlayer(crate.breakerId) : null;
            if (breaker == null
                    || !breaker.isOnline()
                    || !alive.contains(breaker.getUniqueId())
                    || breaker.getGameMode() == GameMode.SPECTATOR
                    || !breaker.getWorld().equals(world)
                    || breaker.getLocation().distanceSquared(crate.center()) > CRATE_BREAK_RANGE_SQ) {
                crate.state = CrateState.LANDED;
                crate.breakerId = null;
                crate.breakTicksDone = 0;
                continue;
            }

            crate.breakTicksDone += 5;
            if (crate.breakTicksDone % 10 == 0) {
                world.playSound(crate.center(), Sound.BLOCK_WOOD_HIT, 0.9f, 1.1f);
                world.spawnParticle(Particle.CRIT, crate.center().add(0.0, 0.4, 0.0), 8, 0.25, 0.25, 0.25, 0.05);
            }
            int pct = Math.min(100, (crate.breakTicksDone * 100) / Math.max(1, crate.breakTicksTotal));
            sendBreakProgressBar(breaker, pct);

            if (crate.breakTicksDone >= crate.breakTicksTotal) {
                completeCoinCrateBreak(crate, breaker);
                it.remove();
            }
        }
    }

    private void spawnBeaconBeam(Location center, Color color) {
        // force=true: sent to every player within 512 blocks instead of only the ~32 blocks of a normal spawnParticle,
        // so the beam is visible across the whole map.
        Particle.DustOptions dust = new Particle.DustOptions(color, 2.6f);
        for (double dy = 0.8; dy <= 90.0; dy += 1.8) {
            world.spawnParticle(Particle.DUST, center.getX(), center.getY() + dy, center.getZ(), 1, 0.08, 0.1, 0.08, 0.0, dust, true);
        }
    }

    private static void sendBreakProgressBar(Player breaker, int pct) {
        int filled = Math.max(0, Math.min(10, pct / 10));
        StringBuilder bar = new StringBuilder();
        bar.append(ChatColor.RED).append("Breaking Coin Crate ").append(ChatColor.DARK_GRAY).append("[");
        bar.append(ChatColor.GREEN);
        for (int i = 0; i < filled; i++) bar.append('█');
        bar.append(ChatColor.GRAY);
        for (int i = filled; i < 10; i++) bar.append('░');
        bar.append(ChatColor.DARK_GRAY).append("] ").append(ChatColor.YELLOW).append(pct).append("%");
        breaker.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(bar.toString()));
    }

    private void completeCoinCrateBreak(CoinCrate crate, Player breaker) {
        removeBigCrate(crate);
        restoreCrateBase(crate);
        gameSoundAt(crate.center(), "crate_open", 1.0f, Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
        world.spawnParticle(Particle.TOTEM_OF_UNDYING, crate.center(), 24, 0.4, 0.5, 0.4, 0.1);

        String side = sideOfPlayer.get(breaker.getUniqueId());
        double pts = crateCoins();
        if (side != null) {
            if (pts > 0) ctx.addTeamCoins(side, pts, "Coin Crate");
            airdropChat("looted by " + McmFx.sideColor(ctx, side) + breaker.getName() + ChatColor.AQUA, crate.loc, breaker);
        }
        // MCC since MCC 18: coin crates hold coins only. No gear drops.
    }

    private void restoreCrateBase(CoinCrate crate) {
        if (crate.baseLoc != null && crate.baseOriginal != null && world != null) {
            world.getBlockAt(crate.baseLoc).setBlockData(crate.baseOriginal, false);
        }
        crate.baseLoc = null;
        crate.baseOriginal = null;
    }

    private CoinCrate findCrateAt(Location blockLoc) {
        for (CoinCrate c : activeCrates) {
            for (Location l : c.parts.keySet()) {
                if (l.getBlockX() == blockLoc.getBlockX() && l.getBlockY() == blockLoc.getBlockY() && l.getBlockZ() == blockLoc.getBlockZ()) return c;
            }
            if (c.loc.getBlockX() == blockLoc.getBlockX()
                    && c.loc.getBlockY() == blockLoc.getBlockY()
                    && c.loc.getBlockZ() == blockLoc.getBlockZ()) {
                return c;
            }
        }
        return null;
    }

    private boolean isNearAnyCrate(Location blockLoc) {
        for (CoinCrate c : activeCrates) {
            if (Math.abs(c.loc.getBlockX() - blockLoc.getBlockX()) <= 2
                    && Math.abs(c.loc.getBlockZ() - blockLoc.getBlockZ()) <= 2
                    && blockLoc.getBlockY() >= c.loc.getBlockY()
                    && blockLoc.getBlockY() <= c.loc.getBlockY() + 2) {
                return true;
            }
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Particle wall (owner 2026-12-09): the border is no longer a vanilla world border (which blocks building outside
    // it). Every 5 ticks: damage living players outside the wall (every 10 ticks) and draw the wall near everyone.
    // -------------------------------------------------------------------------

    private static final Particle.DustOptions WALL_DUST = new Particle.DustOptions(Color.fromRGB(0x40E0E8), 2.0f);
    private int borderTickCount;

    private void borderTick() {
        if (!border.active() || (phase != Phase.GRACE && phase != Phase.ACTIVE && phase != Phase.LAST_STAND)) return;
        boolean slow = ++borderTickCount % 2 == 0;   // every 10 ticks
        if (!slow) return;
        for (UUID u : new ArrayList<>(alive)) {
            Player p = Bukkit.getPlayer(u);
            if (p == null || !p.isOnline() || !p.getWorld().equals(world) || p.isDead()) continue;
            GameMode gm = p.getGameMode();
            if (gm != GameMode.SURVIVAL && gm != GameMode.ADVENTURE) continue;
            double out = border.outsideBy(p.getLocation());
            if (out <= 0) continue;
            double dmg = Math.max(1.0, out * border.damageAmount() / 2.0);   // damage-amount is per block per second
            try {
                p.damage(dmg, org.bukkit.damage.DamageSource.builder(org.bukkit.damage.DamageType.OUTSIDE_BORDER).build());
            } catch (Throwable t) {
                p.damage(dmg);
            }
        }
        double cx = border.centerX(), cz = border.centerZ(), r = border.getSize() / 2.0;
        int near = 24;
        for (Player p : world.getPlayers()) {
            Location l = p.getLocation();
            double px = l.getX(), py = l.getY(), pz = l.getZ();
            double[][] edges = {{cx + r, 0}, {cx - r, 0}, {cz + r, 1}, {cz - r, 1}};
            for (double[] e : edges) {
                boolean alongZ = e[1] == 0;
                if (Math.abs((alongZ ? px : pz) - e[0]) > near) continue;
                double centre = alongZ ? pz : px;
                for (int t = -14; t <= 14; t += 2) {
                    double a = Math.floor(centre) + t;
                    if (Math.abs(a - (alongZ ? cz : cx)) > r) continue;
                    for (int dy = -5; dy <= 7; dy += 2) {
                        double x = alongZ ? e[0] : a, z = alongZ ? a : e[0];
                        p.spawnParticle(Particle.DUST, x, py + dy, z, 1, 0.3, 0.3, 0.3, 0, WALL_DUST);
                    }
                }
            }
        }
    }

    private void startLastStand() {
        if (lastStandStarted) return;
        lastStandStarted = true;
        lastStandDecayTick = 0;
        phase = Phase.LAST_STAND;
        int interval = Math.max(1, plugin.getConfig().getInt("timings.last-stand-decay-interval-seconds", 3));
        ctx.broadcast(ChatColor.DARK_RED + "⚔ LAST STAND! " + ChatColor.RED
                + "Max health now decays by 0.5❤ every " + interval + "s down to 1❤!");
        ctx.banner(ctx.participants(), McmGameContext.BANNER_HEART, "LAST STAND!\nHEALTH DRAINING");   // owner 2026-12-16 (was a title)
        for (Player p : ctx.participants()) {
            p.playSound(p.getLocation(), Sound.ENTITY_WITHER_AMBIENT, 0.7f, 1.0f);
        }
        startHeightLimit();
    }

    // -------------------------------------------------------------------------
    // Height limit after the final shrink (owner 2026-12-07, modelled on Sky Battle's lowering height limit):
    // from Last Stand on, a ceiling comes down from just above the highest block of the Last Stand area to a few
    // blocks above its ground, so nobody can sit out the end on a roof. Living players above it take damage (like
    // outside the border); blocks cannot be placed above it. Keeps going in overtime.
    // -------------------------------------------------------------------------

    private boolean heightLimitActive;
    private double heightStartY;
    private double heightEndY;
    private int heightTotalTicks;
    private int heightTicks;
    private int heightTickCount;
    private boolean heightDoneAnnounced;
    private final Map<UUID, Long> heightTitleAt = new HashMap<>();
    private final Set<UUID> heightBarViewers = new HashSet<>();
    private final net.kyori.adventure.bossbar.BossBar heightBar = net.kyori.adventure.bossbar.BossBar.bossBar(
            net.kyori.adventure.text.Component.empty(), 1f,
            net.kyori.adventure.bossbar.BossBar.Color.RED, net.kyori.adventure.bossbar.BossBar.Overlay.NOTCHED_10);
    private static final int HEIGHT_TICK = 5;   // runs on the 5-tick crate task
    private static final Particle.DustOptions LIMIT_DUST = new Particle.DustOptions(Color.fromRGB(0xFF2020), 1.6f);

    private void resetHeightLimit() {
        hideHeightBar();
        heightLimitActive = false;
        heightTicks = 0;
        heightTickCount = 0;
        heightDoneAnnounced = false;
        heightTitleAt.clear();
    }

    private void startHeightLimit() {
        startHeightLimit(Math.max(5, plugin.getConfig().getInt("border.height-limit.seconds", 75)));
    }

    private void startHeightLimit(int seconds) {
        if (heightLimitActive || world == null || ctx == null) return;
        if (!plugin.getConfig().getBoolean("border.height-limit.enabled", true)) return;
        SoftBorder wb = border;
        int bcx = (int) Math.floor(wb.getCenter().getX()), bcz = (int) Math.floor(wb.getCenter().getZ());
        // start above the highest block anywhere inside the border right now (tall trees, circus tents...), so nobody is
        // above it at the start, and it comes down over all of them
        int r = (int) Math.ceil(wb.getSize() / 2.0);
        int minY = world.getMinHeight();
        int top = minY;
        for (int x = bcx - r; x <= bcx + r; x++) {
            for (int z = bcz - r; z <= bcz + r; z++) {
                int y = world.getHighestBlockYAt(x, z, org.bukkit.HeightMap.WORLD_SURFACE);
                // ignore invisible / non-standable tops (barriers, light, flowers, torches...)
                while (y > minY) {
                    Material m = world.getBlockAt(x, y, z).getType();
                    if (m.isSolid() && m != Material.BARRIER) break;
                    y--;
                }
                top = Math.max(top, y);
            }
        }
        double startAbove = plugin.getConfig().getDouble("border.height-limit.start-above-top", 2.0);
        double endAbove = plugin.getConfig().getDouble("border.height-limit.end-above-ground", 3.0);
        // ground = the standing level of the map centre (the spawn pads / cornucopia floor)
        double groundFeet = activeCenterY() + 1.0;
        heightStartY = top + 1.0 + Math.max(0.0, startAbove);
        heightEndY = Math.min(heightStartY, groundFeet + Math.max(2.0, endAbove));
        heightTotalTicks = seconds * 20;
        heightTicks = 0;
        heightLimitActive = true;
        plugin.getLogger().info("[SG] height limit on " + activeMapId() + ": y " + Math.round(heightStartY) + " -> "
                + Math.round(heightEndY) + " over " + seconds + "s (Last Stand top block y " + top + ")");
        ctx.broadcast(ChatColor.RED + "" + ChatColor.BOLD + "⚠ HEIGHT LIMIT! " + ChatColor.RED
                + "A ceiling is coming down to the ground at the centre: from Y " + (int) Math.floor(heightStartY) + " to Y "
                + (int) Math.floor(heightEndY) + " in " + seconds + "s. Get off the roofs and fight!");
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!heightLimitOn() || ctx == null) return;
            ctx.banner(ctx.participants(), McmGameContext.BANNER_LOWER, "HEIGHT LIMIT\nCOMING DOWN!");   // owner 2026-12-16 (was a title)
            for (Player p : ctx.participants()) {
                p.playSound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.8f, 0.7f);
            }
        }, 60L);
    }

    /** True while the lowering height limit is in play (Last Stand, overtime included). */
    private boolean heightLimitOn() {
        return running && heightLimitActive && world != null && (phase == Phase.ACTIVE || phase == Phase.LAST_STAND);
    }

    private double heightFrac() {
        return heightTotalTicks <= 0 ? 1.0 : Math.max(0.0, Math.min(1.0, heightTicks / (double) heightTotalTicks));
    }

    /**
     * Ceiling y (feet) right now; a living player whose feet are above it is hurt. Never below a coin crate that is
     * still in play inside the border (so it can always be reached and broken). Infinite when the limit is off.
     */
    private double ceilingY() {
        if (!heightLimitOn()) return Double.MAX_VALUE;
        double y = heightStartY + (heightEndY - heightStartY) * heightFrac();
        if (!activeCrates.isEmpty()) {
            SoftBorder wb = border;
            double half = wb.getSize() / 2.0;
            for (CoinCrate c : activeCrates) {
                if (Math.abs(c.loc.getX() + 0.5 - wb.getCenter().getX()) > half
                        || Math.abs(c.loc.getZ() + 0.5 - wb.getCenter().getZ()) > half) continue;
                y = Math.max(y, c.loc.getBlockY() + 2.0);
            }
        }
        return y;
    }

    /** Highest y a block may be placed at: standing on it must not put you above the ceiling. */
    private int buildCapY() {
        double c = ceilingY();
        return c >= Double.MAX_VALUE / 2 ? Integer.MAX_VALUE : (int) Math.floor(c) - 1;
    }

    /** Every 5 ticks: lower the limit, boss bar, red particle layer, warnings and damage above it. */
    private void heightLimitTick() {
        if (!heightLimitOn() || ctx == null) { hideHeightBar(); return; }
        heightTicks = Math.min(heightTotalTicks, heightTicks + HEIGHT_TICK);
        double frac = heightFrac();
        double cap = ceilingY();
        int shown = (int) Math.floor(cap);
        heightBar.name(net.kyori.adventure.text.Component.text(
                "⚠ HEIGHT LIMIT: Y " + shown + (frac >= 1 ? "  - FIGHT ON THE GROUND" : "  ▼"),
                net.kyori.adventure.text.format.NamedTextColor.RED, net.kyori.adventure.text.format.TextDecoration.BOLD));
        heightBar.progress((float) Math.max(0, Math.min(1, 1 - frac)));
        for (Player p : ctx.participants()) {
            if (p == null || !p.isOnline() || !p.getWorld().equals(world)) continue;
            if (heightBarViewers.add(p.getUniqueId())) p.showBossBar(heightBar);
        }
        if (frac >= 1 && !heightDoneAnnounced) {
            heightDoneAnnounced = true;
            ctx.broadcast(ChatColor.RED + "" + ChatColor.BOLD + "⚠ The height limit is down to Y " + shown + "! " + ChatColor.RED + "Fight on the ground!");
        }

        // red particle layer at the limit around everyone near it (spectators see it too)
        for (Player p : world.getPlayers()) {
            Location l = p.getLocation();
            if (Math.abs(cap - l.getY()) > 14) continue;
            double bx = Math.floor(l.getX()), bz = Math.floor(l.getZ());
            int reach = 12;
            for (int dx = -reach; dx <= reach; dx += 2) for (int dz = -reach; dz <= reach; dz += 2) {
                if (dx * dx + dz * dz > reach * reach) continue;
                p.spawnParticle(Particle.DUST, bx + dx + 0.5, cap, bz + dz + 0.5, 1, 0.4, 0, 0.4, 0, LIMIT_DUST);
            }
        }

        double dmg = Math.max(0.0, plugin.getConfig().getDouble("border.height-limit.damage-hp", 1.0));
        int every = Math.max(1, plugin.getConfig().getInt("border.height-limit.damage-interval-ticks", 10) / HEIGHT_TICK);
        boolean damageNow = ++heightTickCount % every == 0;
        SoftBorder wb = border;
        double half = wb.getSize() / 2.0;
        long now = System.currentTimeMillis();
        for (UUID u : new ArrayList<>(alive)) {
            Player p = Bukkit.getPlayer(u);
            if (p == null || !p.isOnline() || !p.getWorld().equals(world) || p.isDead()) continue;
            GameMode gm = p.getGameMode();
            if (gm != GameMode.SURVIVAL && gm != GameMode.ADVENTURE) continue;
            Location l = p.getLocation();
            if (l.getY() <= cap) continue;
            boolean outside = Math.max(Math.abs(l.getX() - wb.getCenter().getX()), Math.abs(l.getZ() - wb.getCenter().getZ())) > half;
            if (outside) continue;   // the world border already hurts them
            if (!isBreakingAnyCrate(u)) {
                p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(heightWarning(cap)));
            }
            Long last = heightTitleAt.get(u);
            if (last == null || now - last > 4000L) {
                heightTitleAt.put(u, now);
                McmFx.title(p, ChatColor.RED + "" + ChatColor.BOLD + "⚠ TOO HIGH!", ChatColor.GOLD + "Get below Y " + shown, 0, 30, 10);
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.9f, 0.6f);
            }
            if (damageNow && dmg > 0) {
                try {
                    p.damage(dmg, org.bukkit.damage.DamageSource.builder(org.bukkit.damage.DamageType.OUTSIDE_BORDER).build());
                } catch (Throwable t) {
                    p.damage(dmg);
                }
            }
        }
    }

    private static String heightWarning(double cap) {
        return ChatColor.RED + "" + ChatColor.BOLD + "⚠ ABOVE THE HEIGHT LIMIT" + ChatColor.RESET + ChatColor.RED
                + " - get below Y " + (int) Math.floor(cap) + "!";
    }

    /** Remove the height-limit boss bar from everyone who was shown it (round end, stop). */
    private void hideHeightBar() {
        if (heightBarViewers.isEmpty()) return;
        for (UUID u : heightBarViewers) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.hideBossBar(heightBar);
        }
        heightBarViewers.clear();
    }

    private void tickLastStandDecay() {
        int interval = Math.max(1, plugin.getConfig().getInt("timings.last-stand-decay-interval-seconds", 3));
        lastStandDecayTick++;
        if (lastStandDecayTick % interval != 0) return;

        for (UUID uuid : alive) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline() || !p.getWorld().equals(world)) continue;
            AttributeInstance attr = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
            if (attr == null) continue;
            double curMax = attr.getBaseValue();
            if (curMax > LAST_STAND_MIN_HEALTH) {
                double nextMax = Math.max(LAST_STAND_MIN_HEALTH, curMax - 1.0);
                attr.setBaseValue(nextMax);
                if (p.getHealth() > nextMax) {
                    p.setHealth(nextMax);
                }
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.45f, 0.75f);
            }
        }
    }

    private void updateCompassAndActionBar() {
        Location centerLoc = new Location(world, activeCenterX() + 0.5, activeCenterY(), activeCenterZ() + 0.5);
        SoftBorder wb = border;
        double bcx = wb.getCenter().getX(), bcz = wb.getCenter().getZ();
        double half = wb.getSize() / 2.0;

        for (UUID uuid : alive) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline() || !p.getWorld().equals(world)) continue;

            // Compass: the nearest crate to THIS player (incoming crates too, as in MCC), else the map centre.
            CoinCrate focusCrate = nearestCrate(p);
            p.setCompassTarget(focusCrate != null ? focusCrate.loc : centerLoc);

            if (isBreakingAnyCrate(uuid)) {
                continue;
            }

            Location pl = p.getLocation();
            double edge = half - Math.max(Math.abs(pl.getX() - bcx), Math.abs(pl.getZ() - bcz));
            double targetEdge = borderTargetRadius - Math.max(Math.abs(pl.getX() - bcx), Math.abs(pl.getZ() - bcz));

            String barText;
            double cap = ceilingY();
            if (edge < 0) {
                barText = ChatColor.RED + "" + ChatColor.BOLD + "⚠ OUTSIDE THE BORDER!" + ChatColor.RED + " Move inside now ("
                        + (int) Math.ceil(-edge) + "m)";
            } else if (pl.getY() > cap) {
                barText = heightWarning(cap);
            } else if (stageShrinking && targetEdge < 0) {
                barText = ChatColor.RED + "" + ChatColor.BOLD + "BORDER SHRINKING!" + ChatColor.YELLOW + " Move "
                        + (int) Math.ceil(-targetEdge) + "m inward";
            } else if (focusCrate != null) {
                int dist = (int) Math.round(pl.distance(focusCrate.center()));
                if (focusCrate.state == CrateState.INCOMING) {
                    barText = ChatColor.GOLD + "Coin Crate incoming in " + focusCrate.dropSecondsLeft + "s"
                            + ChatColor.GRAY + " (" + dist + "m)";
                } else if (focusCrate.state == CrateState.BREAKING) {
                    barText = ChatColor.RED + "Coin Crate CONTESTED at "
                            + focusCrate.loc.getBlockX() + ", " + focusCrate.loc.getBlockZ()
                            + ChatColor.GRAY + " (" + dist + "m)";
                } else {
                    barText = ChatColor.GREEN + "Coin Crate LANDED at "
                            + focusCrate.loc.getBlockX() + ", " + focusCrate.loc.getBlockZ()
                            + ChatColor.GRAY + " (" + dist + "m)";
                }
            } else if (phase == Phase.LAST_STAND) {
                AttributeInstance attr = p.getAttribute(Attribute.GENERIC_MAX_HEALTH);
                double hearts = attr != null ? attr.getBaseValue() / 2.0 : 10.0;
                int borderR = (int) (half);
                barText = ChatColor.RED + String.format(Locale.ROOT, "Max %.1f❤", hearts)
                        + ChatColor.GRAY + " • Border " + ChatColor.AQUA + borderR + "m";
                if (heightLimitOn()) {
                    int above = (int) Math.floor(cap - pl.getY());
                    barText += ChatColor.GRAY + " • " + (above <= 3 ? ChatColor.GOLD : ChatColor.RED) + "Height limit Y " + (int) Math.floor(cap)
                            + (above <= 3 ? " (" + Math.max(0, above) + " above you)" : "");
                }
            } else {
                int borderR = (int) half;
                int elapsed = activeElapsed;
                String nextStr = nextCrateScheduleIdx < scheduledCrateElapsed.size()
                        ? " • Next Crate in " + Math.max(0, scheduledCrateElapsed.get(nextCrateScheduleIdx) - elapsed) + "s"
                        : "";
                barText = ChatColor.AQUA + "Border: " + borderR + "m" + ChatColor.GRAY + nextStr;
            }
            p.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(barText));
        }
    }

    private CoinCrate nearestCrate(Player p) {
        CoinCrate best = null;
        double bestSq = Double.MAX_VALUE;
        for (CoinCrate c : activeCrates) {
            double d = p.getLocation().distanceSquared(c.center());
            if (d < bestSq) {
                bestSq = d;
                best = c;
            }
        }
        return best;
    }

    private boolean isBreakingAnyCrate(UUID playerId) {
        for (CoinCrate c : activeCrates) {
            if (c.state == CrateState.BREAKING && playerId.equals(c.breakerId)) return true;
        }
        return false;
    }

    /** Player-facing phase name (MCC HUD wording), never the raw enum. */
    private String phaseLabel() {
        return switch (phase) {
            case IDLE, BUILDING -> "Loading";
            case BETWEEN_ROUNDS -> "Next Round";
            case COUNTDOWN -> "Starting";
            case GRACE -> "Grace Period";
            case ACTIVE, LAST_STAND -> {
                if (overtime) yield "Overtime!";
                if (phase == Phase.LAST_STAND) yield "Last Stand";
                if (stageShrinking) yield isFinalStage() ? "Final Shrink" : "Shrinking";
                yield "Next Shrink";
            }
        };
    }

    private void updateSidebar() {
        if (ctx == null) return;
        List<String> lines = new ArrayList<>();
        if (roundMaps.size() > 1) {
            lines.add(ChatColor.YELLOW + "Round: " + ChatColor.WHITE + Math.min(roundIndex + 1, roundMaps.size()) + "/" + roundMaps.size());
        }
        lines.add(ChatColor.YELLOW + "Map: " + ChatColor.WHITE + activeMapDisplayName());
        lines.add(ChatColor.YELLOW + "Players Remaining: " + ChatColor.GREEN + alive.size() + ChatColor.GRAY + "/" + startPlayers);
        ctx.setSidebarLines(lines);
    }

    /** [MCC] Per-round share of an MCC one-game value: raw / rounds, kept exact (the core keeps fractions), so a whole game totals MCC's. */
    private double scaleCoins(int raw) {
        if (raw <= 0) return 0;
        if (roundMaps.size() <= 1 || !plugin.getConfig().getBoolean("coins.scale-for-multi-round", true)) {
            return raw;
        }
        return (double) raw / roundMaps.size();
    }

    /**
     * owner 2026-12-15 (one coin system at every player count, game-plugins/COINS.md "Scaling"): MCC's outlive coins are made
     * for 40 players. Each player sees N - 1 eliminations, so at N players outlive pays x (N - 1) / 39 of MCC; this puts it back:
     * outlive x (field-reference - 1) / (players at the round start - 1). 1 without coins.field-reference.
     */
    private double outliveScale() {
        int ref = plugin.getConfig().getInt("coins.field-reference", 0);
        if (ref <= 1 || startPlayers <= 1) return 1.0;
        return (ref - 1) / (double) (startPlayers - 1);
    }

    /** owner 2026-12-15: team pools that are not split by place (coin crates) x teams / teams-reference (MCC 10). */
    private double teamScale() {
        int ref = plugin.getConfig().getInt("coins.teams-reference", 0);
        int teams = countStartSides();
        if (ref <= 0 || teams <= 0) return 1.0;
        return teams / (double) ref;
    }

    /**
     * owner 2026-12-15: MCC's placement table (10 places for 10 teams) stretched over the real team count: place p of T teams
     * reads entry floor((p - 1) x 10 / T), so 8 teams pay 650, 600, 560, 520, 450, 420, 390, 360 (the same average as MCC's 10).
     * Without coins.teams-reference the table is used as written (teams past its end get the last value).
     */
    private int placementFor(int[] table, int rank) {
        int ref = plugin.getConfig().getInt("coins.teams-reference", 0);
        int teams = countStartSides();
        if (ref <= 0 || teams <= 0 || table.length == 0) return McmCoins.placementOrLast(table, rank);
        int idx = (int) Math.floor((rank - 1) * (double) table.length / Math.max(teams, 1));
        return table[Math.max(0, Math.min(table.length - 1, idx))];
    }

    private int countStartSides() {
        return new HashSet<>(sideOfPlayer.values()).size();
    }

    private void handleElimination(UUID victimId, Player killer) {
        if (!alive.remove(victimId)) return;
        clearGlowing(Bukkit.getPlayer(victimId));

        Player resolvedKiller = killer;
        if (resolvedKiller == null || resolvedKiller.getUniqueId().equals(victimId)) {
            resolvedKiller = resolveRecentAttacker(victimId);
        }

        double killPts = scaleCoins(plugin.getConfig().getInt("coins.kill", 65));
        double survPts = scaleCoins(plugin.getConfig().getInt("coins.outlive", 3)) * outliveScale();   // owner 2026-12-15: x 39 / (players - 1)

        Player victimPlayer = Bukkit.getPlayer(victimId);
        String victimName = victimPlayer != null ? victimPlayer.getName() : "a player";
        playersOut.add(victimId);
        remember(victimId, victimPlayer);
        if (resolvedKiller != null && !resolvedKiller.getUniqueId().equals(victimId)) {
            remember(resolvedKiller.getUniqueId(), resolvedKiller);
            roundKills.merge(resolvedKiller.getUniqueId(), 1, Integer::sum);
            gameKills.merge(resolvedKiller.getUniqueId(), 1, Integer::sum);
        }
        if (resolvedKiller != null && !resolvedKiller.getUniqueId().equals(victimId) && killPts > 0) {
            ctx.addKillCoins(resolvedKiller.getUniqueId(), killPts, victimId, victimName, "You eliminated " + victimName);
        }
        // kill sound: the core builds it (award ding + orb) inside ctx.addKillCoins; nothing extra here
        if (survPts > 0) {
            for (UUID survivor : alive) {
                ctx.addCoins(survivor, survPts, victimName + " was eliminated");
            }
        }

        checkSideOut(sideOfPlayer.get(victimId));

        // MCC milestone line: "Only 5 players remain!" (5 down to 2)
        if (alive.size() >= 2 && alive.size() <= 5 && startPlayers > 5) ctx.broadcast(ChatColor.AQUA + "[⚠] Only " + alive.size() + " players remain!");
        checkWinCondition();
    }

    /** The side has nobody left alive: it is out (elimination order + "team eliminated" chat). */
    private void checkSideOut(String victimSide) {
        if (victimSide != null && !isSideAlive(victimSide) && !eliminationOrder.contains(victimSide)) {
            eliminationOrder.add(victimSide);
            int remainingSides = countLivingSides();
            ctx.broadcast(ChatColor.RED + "☠ " + ctx.sideLabel(victimSide) + ChatColor.RED + " was eliminated!");
            // MCC: every member of the team is told their place (frame RSR/TCC: "Your team was eliminated, you achieved 3rd Place!")
            String placeMsg = ChatColor.AQUA + "[⚠] Your team was eliminated, you achieved " + ordinal(remainingSides + 1) + " Place!";
            for (Map.Entry<UUID, String> e : sideOfPlayer.entrySet()) {
                Player tp = victimSide.equals(e.getValue()) ? Bukkit.getPlayer(e.getKey()) : null;
                if (tp != null) tp.sendMessage(placeMsg);
            }
        }
    }

    /** MCC airdrop chat, per player with their own distance: "Airdrop incoming/landed N blocks from you!", "Airdrop looted by Team Name N blocks from you!". */
    private void airdropChat(String what, Location at, Player excl) {
        for (Player p : ctx.participants()) {
            if (p.getWorld() != at.getWorld()) continue;
            long d = Math.round(Math.hypot(p.getLocation().getX() - at.getX(), p.getLocation().getZ() - at.getZ()));
            p.sendMessage(ChatColor.AQUA + "[✉] Airdrop " + what + " " + d + " blocks from you!");
        }
    }

    private Player resolveRecentAttacker(UUID victimId) {
        AttackRecord rec = lastAttacker.remove(victimId);
        if (rec == null) return null;
        long windowMs = Math.max(1L, plugin.getConfig().getLong("combat.kill-assist-window-seconds", 10L)) * 1000L;
        if (System.currentTimeMillis() - rec.timestampMs() > windowMs) return null;
        Player p = Bukkit.getPlayer(rec.attackerId());
        return (p != null && p.isOnline()) ? p : null;
    }

    private boolean isSideAlive(String side) {
        for (UUID uuid : alive) {
            if (side.equals(sideOfPlayer.get(uuid))) return true;
        }
        return false;
    }

    private int countLivingSides() {
        Set<String> livingSides = new LinkedHashSet<>();
        for (UUID uuid : alive) {
            String side = sideOfPlayer.get(uuid);
            if (side != null) livingSides.add(side);
        }
        return livingSides.size();
    }

    private void checkWinCondition() {
        if (!running || finished.get()) return;
        if (!multiSide) return; // Solo or single-team admin testing: only the timer ends it
        if (phase != Phase.ACTIVE && phase != Phase.LAST_STAND) return;

        Set<String> livingSides = new LinkedHashSet<>();
        for (UUID uuid : alive) {
            String side = sideOfPlayer.get(uuid);
            if (side != null) livingSides.add(side);
        }
        if (livingSides.size() <= 1) {
            String winnerSide = livingSides.isEmpty() ? null : livingSides.iterator().next();
            String msg = winnerSide != null ? ctx.sideLabel(winnerSide) + ChatColor.GOLD + " wins Survival Games!" : "All players eliminated!";
            endRound(msg, true, false);
        }
    }

    private void awardTeamPlacements() {
        if (!multiSide || phase == Phase.BUILDING || phase == Phase.COUNTDOWN || phase == Phase.GRACE || phase == Phase.BETWEEN_ROUNDS) return;

        List<String> living = new ArrayList<>();
        Set<String> livingSet = new LinkedHashSet<>();
        for (UUID uuid : alive) {
            String side = sideOfPlayer.get(uuid);
            if (side != null && livingSet.add(side)) living.add(side);
        }

        List<String> eliminatedRanked = new ArrayList<>();
        for (int i = eliminationOrder.size() - 1; i >= 0; i--) {
            String s = eliminationOrder.get(i);
            if (!livingSet.contains(s) && !eliminatedRanked.contains(s)) {
                eliminatedRanked.add(s);
            }
        }

        int[] bonuses = McmCoins.toIntArray(plugin.getConfig().getList("coins.placement"),
                new int[]{650, 600, 560, 520, 480, 450, 420, 390, 360, 330});

        // Overtime plays on until one team is left, so normally exactly one team is living here (placement 1).
        // If an admin stops the game with several teams alive they are all ranked equal by elimination order: the
        // survivors take the top places in the order of their side key. No averaging.
        for (int i = 0; i < living.size(); i++) {
            double pool = scaleCoins(placementFor(bonuses, i + 1));
            if (pool > 0) {
                ctx.addTeamCoins(living.get(i), pool, "Team Placement #" + (i + 1));
            }
        }

        int rankOffset = living.size();
        for (int i = 0; i < eliminatedRanked.size(); i++) {
            int rank = rankOffset + i + 1;
            double pool = scaleCoins(placementFor(bonuses, rank));
            if (pool > 0) {
                ctx.addTeamCoins(eliminatedRanked.get(i), pool, "Team Placement #" + rank);
            }
        }
        // owner 2026-12-12 (MCC): who won the round in chat, and every player is told where their team placed
        List<String> order = new ArrayList<>(living);
        order.addAll(eliminatedRanked);
        roundRecap(order);
        if (!order.isEmpty()) {
            String head = roundMaps.size() > 1 ? "The winner of round " + (roundIndex + 1) + " is " : "The winner of this round is ";
            ctx.broadcast("§b[▣] " + head + ctx.sideLabel(order.get(0)) + "§b!");
            // owner 2026-12-18: quick centre-screen "<team> won the round!" for everyone in the game
            String won = ctx.sideLabel(order.get(0));
            for (Player p : ctx.participants()) p.sendTitle(won, "§fwon the round!", 4, 30, 8);
        }
        for (Map.Entry<UUID, String> e : sideOfPlayer.entrySet()) {
            int place = order.indexOf(e.getValue());
            Player p = Bukkit.getPlayer(e.getKey());
            if (place < 0 || p == null) continue;
            p.sendMessage("§e[▶] §fYour team placed §e" + ordinal(place + 1) + "§f of " + order.size() + " this round.");
        }
    }

    private void remember(UUID id, Player p) {
        if (p != null) playerNames.put(id, p.getName());
        String side = sideOfPlayer.get(id);
        if (side != null) playerSides.put(id, side);
    }

    private String coloured(UUID id) {
        return McmFx.sideColor(ctx, playerSides.get(id)) + playerNames.getOrDefault(id, "?");
    }

    private static String killsText(int k) { return k + (k == 1 ? " kill" : " kills"); }

    /** owner 2026-12-12: round-end chat, the top 5 players (survivors first, then last out) with their kills, and every team's place. */
    private void roundRecap(List<String> teamOrder) {
        List<UUID> order = new ArrayList<>();
        for (UUID id : alive) { remember(id, Bukkit.getPlayer(id)); order.add(id); }
        for (int i = playersOut.size() - 1; i >= 0; i--) if (!order.contains(playersOut.get(i))) order.add(playersOut.get(i));
        String r = roundMaps.size() > 1 ? "Round " + (roundIndex + 1) + " " : "";
        List<String> top = new ArrayList<>();
        for (int i = 0; i < Math.min(5, order.size()); i++) {
            UUID id = order.get(i);
            top.add("§f" + (i + 1) + ". " + coloured(id) + " §7- §f" + killsText(roundKills.getOrDefault(id, 0)));
        }
        try {
            if (!top.isEmpty()) ctx.recapBlock(r + "top 5 players:", top, true);
            List<String> teams = new ArrayList<>();
            for (int i = 0; i < teamOrder.size(); i++) teams.add("§f" + ordinal(i + 1) + " " + ctx.sideLabel(teamOrder.get(i)));
            if (!teams.isEmpty()) ctx.recapBlock(r + "team placements:", teams, true);
        } catch (Throwable ignored) { }
    }

    private static String ordinal(int n) {
        int m = n % 100;
        String suf = (m >= 11 && m <= 13) ? "th" : switch (n % 10) { case 1 -> "st"; case 2 -> "nd"; case 3 -> "rd"; default -> "th"; };
        return n + suf;
    }

    private void endRound(String reason, boolean awardPlacement, boolean immediate) {
        if (!running || finished.get()) return;
        if (awardPlacement) {
            awardTeamPlacements();
        }
        cleanupWorldState();
        if (importedScanTask != null) {
            importedScanTask.cancel();
            importedScanTask = null;
        }
        if (crateVisualTask != null) {
            crateVisualTask.cancel();
            crateVisualTask = null;
        }
        arenaBuilder.cancel();

        if (roundIndex + 1 < roundMaps.size()) {
            ctx.broadcast(ChatColor.GOLD + "Round " + (roundIndex + 1) + "/" + roundMaps.size() + " ended: " + reason);
            if (immediate) {
                advanceToNextRound();
                return;
            }
            int inter = Waits.seconds(plugin.getConfig().getInt("timings.round-intermission-seconds", 8));
            if (inter <= 0) {
                advanceToNextRound();
                return;
            }
            phase = Phase.BETWEEN_ROUNDS;
            phaseSecondsLeft = inter;
            phaseTotalSeconds = inter;
            String nextName = displayNameForId(roundMaps.get(roundIndex + 1));
            ctx.broadcast(ChatColor.AQUA + "Next round (" + ChatColor.WHITE + nextName + ChatColor.AQUA
                    + ") starting in " + inter + "s!");
            if (mainTask == null) startTickLoop();
            updateHudTimer();
            updateSidebar();
            return;
        }

        endGame(reason);
    }

    private void advanceToNextRound() {
        if (!running || finished.get()) return;
        if (roundIndex + 1 >= roundMaps.size()) {
            endGame("All rounds complete!");
            return;
        }
        if (mainTask != null) {
            mainTask.cancel();
            mainTask = null;
        }
        roundIndex++;
        int gen = ++buildGeneration;
        startRound(gen);
    }

    private void endGame(String reason) {
        if (!finished.compareAndSet(false, true)) return;
        // owner 2026-12-12: the game's top 5 killers go into the core's end-of-game recap
        if (!gameKills.isEmpty() && ctx != null) {
            List<String> tk = new ArrayList<>();
            gameKills.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(5)
                    .forEach(e -> tk.add("§f" + (tk.size() + 1) + ". " + coloured(e.getKey()) + " §7- §f" + killsText(e.getValue())));
            try { ctx.recapBlock("Top killers this game:", tk, false); } catch (Throwable ignored) { }
        }
        cleanupWorldState();
        running = false;
        phase = Phase.IDLE;
        if (mainTask != null) {
            mainTask.cancel();
            mainTask = null;
        }
        if (importedScanTask != null) {
            importedScanTask.cancel();
            importedScanTask = null;
        }
        if (crateVisualTask != null) {
            crateVisualTask.cancel();
            crateVisualTask = null;
        }
        arenaBuilder.cancel();
        ctx.finish(reason);
        unloadImportedRuntimeWorld();
        unloadPreviousRuntimeWorld();
    }

    private void cleanupWorldState() {
        clearGlowingAll();
        if (borderBanner != null) { borderBanner.clear(); borderBanner = null; }   // owner 2026-12-15
        resetHeightLimit();
        if (ctx != null) {
            for (Player p : ctx.participants()) {
                p.leaveVehicle();
                resetMaxHealth(p);
                p.setLevel(0);
                p.setExp(0f);
            }
        }
        removeAllGraves();
        if (world != null) {
            for (CoinCrate c : activeCrates) {
                if (c.state != CrateState.INCOMING) {
                    world.getBlockAt(c.loc).setType(Material.AIR, false);
                }
                restoreCrateBase(c);
            }
            for (Location loc : playerPlacedBlocks) {
                world.getBlockAt(loc).setType(Material.AIR, false);
            }
            for (Entity e : world.getEntities()) {
                if (!(e instanceof Player)) {
                    e.remove();
                }
            }
            border.reset();
            world.getWorldBorder().reset();
            restorePads();
        }
        activeCrates.clear();
        playerPlacedBlocks.clear();
        playerPlacedBoats.clear();
        lastAttacker.clear();
        recentHits.clear();
        lastSafeSpot.clear();
    }

    private void restorePads() {
        teamPads.restore(world);
        if (activeImported == null) TeamPads.deleteJournal(padJournalFile());
    }

    private void unloadPreviousRuntimeWorld() {
        if (previousRuntimeToUnload == null) return;
        World toUnload = previousRuntimeToUnload;
        int myGen = previousRuntimeGen;
        previousRuntimeToUnload = null;
        unloadRuntimeWorld(toUnload, myGen);
    }

    private void unloadImportedRuntimeWorld() {
        if (importedRuntimeWorld == null) return;
        World toUnload = importedRuntimeWorld;
        int myGen = importedRuntimeGen;
        importedRuntimeWorld = null;
        unloadRuntimeWorld(toUnload, myGen);
    }

    private void unloadRuntimeWorld(World toUnload, int myGen) {
        if (toUnload == null) return;
        String runtimeName = toUnload.getName();
        if (world == toUnload) {
            world = null;
        }
        Location fallback = Bukkit.getWorlds().get(0).getSpawnLocation();
        for (Player p : new ArrayList<>(toUnload.getPlayers())) {
            p.leaveVehicle();
            p.teleport(fallback);
        }
        boolean unloaded = Bukkit.unloadWorld(toUnload, false);
        if (!unloaded) {
            plugin.getLogger().warning("Failed to unload runtime world '" + runtimeName + "'.");
            return;
        }
        Path runtimeDir = plugin.getServer().getWorldContainer().toPath().resolve(runtimeName);
        if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                synchronized (importedIoLock) {
                    if (!Objects.equals(runtimeWorldGen.get(runtimeName), myGen)) {
                        return;
                    }
                    try {
                        deleteRecursivelyWithRetry(runtimeDir);
                    } catch (IOException ex) {
                        plugin.getLogger().warning("Could not delete runtime world folder '" + runtimeName + "': " + ex.getMessage());
                    }
                }
            });
        }
    }

    @Override
    public void stop() {
        clearGlowingAll();
        resetHeightLimit();
        buildGeneration++;
        running = false;
        phase = Phase.IDLE;
        if (mainTask != null) {
            mainTask.cancel();
            mainTask = null;
        }
        if (importedScanTask != null) {
            importedScanTask.cancel();
            importedScanTask = null;
        }
        if (crateVisualTask != null) {
            crateVisualTask.cancel();
            crateVisualTask = null;
        }
        arenaBuilder.cancel();
        if (ctx != null) {
            for (Player p : ctx.participants()) {
                p.leaveVehicle();
                resetMaxHealth(p);
                p.setLevel(0);
                p.setExp(0f);
            }
        }
        alive.clear();
        sideOfPlayer.clear();
        eliminationOrder.clear();
        lastAttacker.clear();
        recentHits.clear();
        scheduledCrateElapsed.clear();
        importedChests.clear();
        if (world != null) {
            for (CoinCrate c : activeCrates) {
                if (c.state != CrateState.INCOMING) world.getBlockAt(c.loc).setType(Material.AIR, false);
                restoreCrateBase(c);
            }
            for (Location loc : playerPlacedBlocks) {
                world.getBlockAt(loc).setType(Material.AIR, false);
            }
            playerPlacedBlocks.clear();
            playerPlacedBoats.clear();
            for (Entity e : world.getEntities()) {
                if (!(e instanceof Player)) {
                    e.remove();
                }
            }
            border.reset();
            world.getWorldBorder().reset();
            restorePads();
        }
        activeCrates.clear();
        unloadImportedRuntimeWorld();
        unloadPreviousRuntimeWorld();
        world = null;
        activeImported = null;
        activeMap = null;
        roundMaps.clear();
        roundIndex = 0;
    }


    // -------------------------------------------------------------------------
    // Death graves
    // -------------------------------------------------------------------------

    private static final class Grave {
        final UUID owner;
        final String ownerName;
        final Block chest;
        final BlockData chestOld;
        final Block head;       // player head on top, null if it did not fit
        final BlockData headOld;
        final Inventory inv;
        org.bukkit.entity.TextDisplay label;
        boolean removed;

        Grave(UUID owner, String ownerName, Block chest, BlockData chestOld, Block head, BlockData headOld, Inventory inv) {
            this.owner = owner; this.ownerName = ownerName; this.chest = chest; this.chestOld = chestOld;
            this.head = head; this.headOld = headOld; this.inv = inv;
        }
    }

    private static final class GraveHolder implements org.bukkit.inventory.InventoryHolder {
        Grave grave;
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    private Grave findGraveAt(Block b) {
        if (graves.isEmpty() || b == null) return null;
        for (Grave g : graves) {
            if (g.removed) continue;
            if (g.chest.equals(b) || (g.head != null && g.head.equals(b))) return g;
        }
        return null;
    }

    private static boolean replaceable(Block b) {
        Material m = b.getType();
        return m.isAir() || m == Material.SHORT_GRASS || m == Material.TALL_GRASS || m == Material.FERN || m == Material.LARGE_FERN
                || m == Material.SNOW || m == Material.DEAD_BUSH || m == Material.VINE || m == Material.LIGHT;
    }

    private boolean isFreeSpot(Block b) {
        if (!replaceable(b) || findGraveAt(b) != null || findCrateAt(b.getLocation()) != null || isNearAnyCrate(b.getLocation())) return false;
        Block below = b.getRelative(0, -1, 0);
        Material bm = below.getType();
        if (bm.isAir() || below.isLiquid() || !bm.isSolid()) return false;
        return !b.isLiquid();
    }

    private void trackSafeSpot(Player p, Location to) {
        if (to == null || p.getGameMode() == GameMode.SPECTATOR || !p.isOnGround() || !alive.contains(p.getUniqueId())) return;
        Block feet = to.getBlock();
        Block below = feet.getRelative(0, -1, 0);
        if (below.getType().isSolid() && !below.isLiquid() && !feet.isLiquid() && !below.getType().name().contains("MAGMA")
                && feet.getType() != Material.FIRE && feet.getType() != Material.LAVA) {
            lastSafeSpot.put(p.getUniqueId(), to.clone());
        }
    }

    /** Finds a block to put the grave on: near the death point, otherwise near the last safe ground spot. */
    private Block findGraveSpot(UUID owner, Location death) {
        Block spot = findGraveSpotAnywhere(owner, death);
        if (heightLimitOn() && (spot == null || spot.getY() > buildCapY())) {
            // the grave would sit above the height limit (death on a roof): put it below the ceiling if possible
            Block low = findGraveSpotBelow(owner, death, buildCapY());
            if (low != null) return low;
        }
        return spot;
    }

    /** Grave spot whose chest and head are below {@code capY} (prefers spots open to the sky up to the cap). */
    private Block findGraveSpotBelow(UUID owner, Location death, int capY) {
        Location[] tries = { death, lastSafeSpot.get(owner) };
        int minY = world.getMinHeight() + 1;
        for (boolean needOpen : new boolean[]{true, false}) {
            for (Location base : tries) {
                if (base == null || base.getWorld() == null || !base.getWorld().equals(world)) continue;
                int bx = base.getBlockX(), bz = base.getBlockZ();
                int startY = Math.min(capY - 1, base.getBlockY() + 1);
                for (int r = 0; r <= 6; r++) {
                    for (int dx = -r; dx <= r; dx++) {
                        for (int dz = -r; dz <= r; dz++) {
                            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                            boolean open = true;
                            for (int y = capY; y > startY; y--) {
                                Material m = world.getBlockAt(bx + dx, y, bz + dz).getType();
                                if (m.isSolid()) { open = false; break; }
                            }
                            for (int y = startY; y >= Math.max(minY, startY - 80); y--) {
                                Block b = world.getBlockAt(bx + dx, y, bz + dz);
                                if (isFreeSpot(b) && (!needOpen || open)) return b;
                                if (b.getType().isSolid()) open = false;
                                if (needOpen && !open) break;
                            }
                        }
                    }
                }
            }
        }
        return null;
    }

    private Block findGraveSpotAnywhere(UUID owner, Location death) {
        Location[] tries = { death, lastSafeSpot.get(owner) };
        for (Location base : tries) {
            if (base == null || base.getWorld() == null || !base.getWorld().equals(world)) continue;
            int minY = world.getMinHeight() + 1, maxY = world.getMaxHeight() - 2;
            int bx = base.getBlockX(), bz = base.getBlockZ();
            int startY = Math.max(minY, Math.min(maxY, base.getBlockY() + 1));
            // not inside the void / far under the map: such a death uses the next candidate
            if (base.getY() < minY + 1) continue;
            for (int r = 0; r <= 3; r++) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        // scan down up to 24 blocks (mid-air deaths), then a couple up (death inside a block / on a slab)
                        for (int dy = 0; dy <= 24; dy++) {
                            Block b = world.getBlockAt(bx + dx, startY - dy, bz + dz);
                            if (b.getY() < minY) break;
                            if (isFreeSpot(b)) return b;
                            if (!b.getType().isAir() && !replaceable(b) && b.getType().isSolid()) break;   // hit ground that is not usable
                        }
                    }
                }
            }
        }
        return null;
    }

    /** Puts the items into a grave chest. Returns false if no spot or no items, so the caller can fall back. */
    private boolean createGrave(Player owner, Location death, List<ItemStack> items) {
        if (world == null || items.isEmpty()) return false;
        Block spot = findGraveSpot(owner.getUniqueId(), death);
        if (spot == null) return false;

        // one inventory (max 6 rows) shared by everyone: the items live only here, so nothing can be taken twice
        int size = Math.min(54, Math.max(27, ((items.size() + 8) / 9) * 9));
        GraveHolder holder = new GraveHolder();
        Inventory inv = Bukkit.createInventory(holder, size, ChatColor.DARK_GRAY + "☠ " + owner.getName() + "'s Grave");
        holder.inv = inv;
        List<ItemStack> overflow = new ArrayList<>();
        for (ItemStack it : items) {
            Map<Integer, ItemStack> left = inv.addItem(it);
            overflow.addAll(left.values());
        }
        for (ItemStack it : overflow) world.dropItemNaturally(spot.getLocation().add(0.5, 0.5, 0.5), it);

        BlockData chestOld = spot.getBlockData();
        spot.setType(Material.CHEST, false);
        if (spot.getBlockData() instanceof org.bukkit.block.data.type.Chest cd) {
            cd.setFacing(yawToFace(owner.getLocation().getYaw()));
            spot.setBlockData(cd, false);
        }
        Block top = spot.getRelative(0, 1, 0);
        Block head = null;
        BlockData headOld = null;
        if (replaceable(top) && findGraveAt(top) == null) {
            headOld = top.getBlockData();
            top.setType(Material.PLAYER_HEAD, false);
            if (top.getState() instanceof org.bukkit.block.Skull skull) {
                skull.setOwningPlayer(owner);
                skull.update(true, false);
            }
            head = top;
        }
        Grave g = new Grave(owner.getUniqueId(), owner.getName(), spot, chestOld, head, headOld, inv);
        holder.grave = g;
        Location lab = spot.getLocation().add(0.5, head != null ? 1.75 : 1.3, 0.5);
        try {
            g.label = world.spawn(lab, org.bukkit.entity.TextDisplay.class, td -> {
                td.setText(ChatColor.GRAY + "☠ " + ChatColor.WHITE + owner.getName() + ChatColor.GRAY + "'s grave");
                td.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
                td.setSeeThrough(false);
                td.setPersistent(false);
            });
        } catch (Exception ignored) { /* label is cosmetic */ }
        graves.add(g);

        Location fx = spot.getLocation().add(0.5, 0.8, 0.5);
        world.spawnParticle(Particle.SOUL, fx, 14, 0.3, 0.4, 0.3, 0.02);
        world.playSound(fx, Sound.BLOCK_CHEST_CLOSE, 0.8f, 0.7f);
        return true;
    }

    private static org.bukkit.block.BlockFace yawToFace(float yaw) {
        float y = ((yaw % 360f) + 360f) % 360f;
        if (y >= 315f || y < 45f) return org.bukkit.block.BlockFace.NORTH;   // looking south -> chest faces the player
        if (y < 135f) return org.bukkit.block.BlockFace.EAST;
        if (y < 225f) return org.bukkit.block.BlockFace.SOUTH;
        return org.bukkit.block.BlockFace.WEST;
    }

    private void openGrave(Grave g, Player p) {
        if (g.removed || (phase != Phase.ACTIVE && phase != Phase.LAST_STAND && phase != Phase.GRACE)) return;
        if (!alive.contains(p.getUniqueId()) || p.getGameMode() == GameMode.SPECTATOR) return;
        p.openInventory(g.inv);
        p.playSound(p.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.8f, 1.0f);
    }

    private void removeGraveIfEmpty(Grave g) {
        if (g == null || g.removed) return;
        for (ItemStack it : g.inv.getContents()) {
            if (it != null && !it.getType().isAir()) return;
        }
        removeGrave(g, true);
    }

    private void removeGrave(Grave g, boolean fx) {
        if (g.removed) return;
        g.removed = true;
        graves.remove(g);
        for (org.bukkit.entity.HumanEntity v : new ArrayList<>(g.inv.getViewers())) v.closeInventory();
        g.inv.clear();
        if (g.label != null && g.label.isValid()) g.label.remove();
        if (world != null) {
            if (g.head != null) g.head.setBlockData(g.headOld, false);
            g.chest.setBlockData(g.chestOld, false);
            if (fx) {
                Location at = g.chest.getLocation().add(0.5, 0.6, 0.5);
                world.spawnParticle(Particle.CLOUD, at, 10, 0.25, 0.3, 0.25, 0.02);
                world.playSound(at, Sound.BLOCK_CHEST_CLOSE, 0.6f, 1.3f);
            }
        }
    }

    private void removeAllGraves() {
        for (Grave g : new ArrayList<>(graves)) removeGrave(g, false);
        graves.clear();
    }

    // -------------------------------------------------------------------------
    // World-scoped Listeners
    // -------------------------------------------------------------------------

    private boolean isInGameWorld(Entity e) {
        return running && world != null && e != null && e.getWorld().equals(world);
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (!isInGameWorld(e.getPlayer())) return;
        trackSafeSpot(e.getPlayer(), e.getTo());
        if ((phase == Phase.BUILDING || phase == Phase.COUNTDOWN)
                && e.getPlayer().getGameMode() != GameMode.SPECTATOR
                && e.getTo() != null) {
            if (e.getFrom().getX() != e.getTo().getX() || e.getFrom().getZ() != e.getTo().getZ()) {
                Location back = e.getFrom().clone();
                back.setYaw(e.getTo().getYaw());
                back.setPitch(e.getTo().getPitch());
                e.setTo(back);
            }
        } else if (e.getPlayer().getGameMode() == GameMode.SPECTATOR && e.getTo() != null) {
            int maxR = activeMapRadius() + 12;
            int cx = activeCenterX();
            int cz = activeCenterZ();
            if (Math.hypot(e.getTo().getX() - cx, e.getTo().getZ() - cz) > maxR) {
                Location clamped = new Location(world, cx + 0.5, activeCenterY() + 14.0, cz + 0.5,
                        e.getTo().getYaw(), e.getTo().getPitch());
                e.setTo(clamped);
            }
        }
    }

    /** Until this time (ms) fall damage is off: the opening drop on maps in no-fall-damage-at-start. */
    private volatile long noFallUntil;

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (!isInGameWorld(e.getEntity())) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && System.currentTimeMillis() < noFallUntil) { e.setCancelled(true); return; }
        if (phase == Phase.BUILDING || phase == Phase.COUNTDOWN || phase == Phase.BETWEEN_ROUNDS) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onPvP(EntityDamageByEntityEvent e) {
        if (!isInGameWorld(e.getEntity())) return;
        if (!(e.getEntity() instanceof Player victim)) return;

        Player attacker = resolveAttacker(e.getDamager());
        if (attacker == null) return;

        // Allow self-inflicted damage (e.g., Ender Pearls, Wind Charge self-plays) during active play.
        if (attacker.getUniqueId().equals(victim.getUniqueId())) {
            if (phase != Phase.ACTIVE && phase != Phase.LAST_STAND) {
                e.setCancelled(true);
            }
            return;
        }

        if (phase != Phase.ACTIVE && phase != Phase.LAST_STAND) {
            e.setCancelled(true);
            return;
        }
        String s1 = sideOfPlayer.get(attacker.getUniqueId());
        String s2 = sideOfPlayer.get(victim.getUniqueId());
        if (s1 != null && s1.equals(s2)) {
            e.setCancelled(true);
            return;
        }

        // owner 2026-12-18: no mace damage cap any more (was combat.mace-max-damage)

    }

    /**
     * Kill-credit record and crate interruption, only for hits that really landed (another plugin cancelling the
     * damage, or friendly fire, must not count).
     */
    @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public void onPvPLanded(EntityDamageByEntityEvent e) {
        if (!isInGameWorld(e.getEntity())) return;
        if (!(e.getEntity() instanceof Player victim)) return;
        Player attacker = resolveAttacker(e.getDamager());
        if (attacker == null || attacker.getUniqueId().equals(victim.getUniqueId())) return;
        if (phase != Phase.ACTIVE && phase != Phase.LAST_STAND) return;

        lastAttacker.put(victim.getUniqueId(), new AttackRecord(attacker.getUniqueId(), System.currentTimeMillis()));
        recordHit(attacker, victim, e.getFinalDamage());

        // Interrupt Coin Crate breaking when taking enemy PvP damage.
        for (CoinCrate c : activeCrates) {
            if (c.state == CrateState.BREAKING && victim.getUniqueId().equals(c.breakerId)) {
                c.state = CrateState.LANDED;
                c.breakerId = null;
                c.breakTicksDone = 0;
                victim.spigot().sendMessage(ChatMessageType.ACTION_BAR,
                        new TextComponent(ChatColor.RED + "Coin Crate break interrupted!"));
            }
        }
    }

    @EventHandler
    public void onPotionSplash(PotionSplashEvent e) {
        if (!isInGameWorld(e.getPotion())) return;
        if (!(e.getPotion().getShooter() instanceof Player thrower)) return;

        boolean harmful = false;
        for (PotionEffect eff : e.getPotion().getEffects()) {
            if (HARMFUL_POTION_EFFECTS.contains(eff.getType())) {
                harmful = true;
                break;
            }
        }
        if (!harmful) return;

        if (phase != Phase.ACTIVE && phase != Phase.LAST_STAND) {
            e.setCancelled(true);
            return;
        }

        String throwerSide = sideOfPlayer.get(thrower.getUniqueId());
        for (LivingEntity target : e.getAffectedEntities()) {
            if (!(target instanceof Player victim)) continue;
            if (victim.getUniqueId().equals(thrower.getUniqueId())) continue;
            String victimSide = sideOfPlayer.get(victim.getUniqueId());
            if (throwerSide != null && throwerSide.equals(victimSide)) {
                e.setIntensity(target, 0.0);
            } else {
                lastAttacker.put(victim.getUniqueId(), new AttackRecord(thrower.getUniqueId(), System.currentTimeMillis()));
            }
        }
    }

    private static Player resolveAttacker(Entity damager) {
        if (damager instanceof Player p) {
            return p;
        }
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            return p;
        }
        if (damager instanceof TNTPrimed tnt && tnt.getSource() instanceof Player p) {
            return p;
        }
        return null;
    }

    /**
     * Owner 2026-12-07: lapis is a rare chest drop, so enchanting tables no longer get 64 free lapis. Set
     * enchanting.free-lapis: true to bring the old behaviour (free, locked lapis slot) back.
     */
    private boolean freeLapis() {
        return plugin.getConfig().getBoolean("enchanting.free-lapis", false);
    }

    /** Owner 2026-12-07: the map anvils never chip or break, so they work for the whole round. */
    @EventHandler(ignoreCancelled = true)
    public void onAnvilDamaged(com.destroystokyo.paper.event.block.AnvilDamagedEvent e) {
        if (!isInGameWorld(e.getView().getPlayer())) return;
        if (plugin.getConfig().getBoolean("anvils.unbreakable", true)) e.setCancelled(true);
    }

    @EventHandler
    public void onInventoryOpen(InventoryOpenEvent e) {
        if (!isInGameWorld(e.getPlayer())) return;
        if (freeLapis() && e.getInventory() instanceof EnchantingInventory ei) {
            ei.setSecondary(new ItemStack(Material.LAPIS_LAZULI, 64));
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof GraveHolder gh) {
            Bukkit.getScheduler().runTask(plugin, () -> removeGraveIfEmpty(gh.grave));
            return;
        }
        if (!isInGameWorld(e.getPlayer())) return;
        if (freeLapis() && e.getInventory() instanceof EnchantingInventory ei) {
            ei.setSecondary(null);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof GraveHolder gh) {
            Bukkit.getScheduler().runTask(plugin, () -> removeGraveIfEmpty(gh.grave));
            return;
        }
        if (!(e.getWhoClicked() instanceof Player p) || !isInGameWorld(p)) return;
        if (freeLapis() && e.getClickedInventory() instanceof EnchantingInventory && e.getSlot() == 1) {
            e.setCancelled(true);
            return;
        }
        if (e.getInventory() instanceof AnvilInventory && e.getSlotType() == InventoryType.SlotType.RESULT) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (running && p.isOnline() && isInGameWorld(p)) {
                    p.setLevel(INFINITE_XP_LEVEL);
                    p.setExp(0f);
                }
            });
        }
    }

    /**
     * owner 2026-12-18: anvils combine like vanilla, guaranteed: two equal levels go up one (Power I + Power I book =
     * Power II, never past the enchantment's max), a higher level carries over, conflicting enchantments are skipped.
     */
    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST)
    public void onPrepareAnvil(org.bukkit.event.inventory.PrepareAnvilEvent e) {
        if (!running || !(e.getView().getPlayer() instanceof Player p) || !isInGameWorld(p)) return;
        ItemStack left = e.getInventory().getItem(0), right = e.getInventory().getItem(1);
        if (left == null || right == null || left.getType().isAir() || right.getType().isAir()) return;
        Map<org.bukkit.enchantments.Enchantment, Integer> add = right.getItemMeta() instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta sm
                ? sm.getStoredEnchants() : (right.getType() == left.getType() ? right.getEnchantments() : Map.of());
        if (add.isEmpty()) return;
        boolean leftBook = left.getType() == Material.ENCHANTED_BOOK;
        ItemStack res = e.getResult() != null && !e.getResult().getType().isAir() ? e.getResult().clone() : left.clone();
        org.bukkit.inventory.meta.ItemMeta meta = res.getItemMeta();
        if (meta == null) return;
        Map<org.bukkit.enchantments.Enchantment, Integer> have = new HashMap<>(left.getItemMeta() instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta lm
                ? lm.getStoredEnchants() : left.getEnchantments());
        boolean changed = false;
        for (Map.Entry<org.bukkit.enchantments.Enchantment, Integer> en : add.entrySet()) {
            org.bukkit.enchantments.Enchantment ench = en.getKey();
            if (!leftBook && !ench.canEnchantItem(left)) continue;
            boolean conflict = false;
            for (org.bukkit.enchantments.Enchantment h : have.keySet()) if (!h.equals(ench) && h.conflictsWith(ench)) conflict = true;
            if (conflict) continue;
            int cur = have.getOrDefault(ench, 0), in = en.getValue();
            int lvl = cur == in ? Math.min(in + 1, ench.getMaxLevel()) : Math.max(cur, in);
            if (lvl <= cur) continue;
            have.put(ench, lvl);
            if (meta instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta rm) rm.addStoredEnchant(ench, lvl, true);
            else meta.addEnchant(ench, lvl, true);
            changed = true;
        }
        if (!changed && (e.getResult() == null || e.getResult().getType().isAir())) return;
        res.setItemMeta(meta);
        e.setResult(res);
        e.getView().setRepairCost(Math.max(1, Math.min(e.getView().getRepairCost(), 30)));
    }

    @EventHandler
    public void onEnchant(EnchantItemEvent e) {
        if (!isInGameWorld(e.getEnchanter())) return;
        Player p = e.getEnchanter();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (running && p.isOnline()) {
                p.setLevel(INFINITE_XP_LEVEL);
                p.setExp(0f);
                if (freeLapis() && e.getInventory() instanceof EnchantingInventory ei) {
                    ei.setSecondary(new ItemStack(Material.LAPIS_LAZULI, 64));
                }
            }
        });
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        if (!isInGameWorld(e.getEntity())) return;
        Player victim = e.getEntity();
        resetMaxHealth(victim);
        if (plugin.getConfig().getBoolean("graves.enabled", true) && alive.contains(victim.getUniqueId())) {
            // MCC: no item pile on the ground. Everything goes into a grave chest; no XP orbs either.
            List<ItemStack> loot = new ArrayList<>();
            for (ItemStack it : e.getDrops()) {
                if (it != null && !it.getType().isAir() && !isCrateTracker(it)) loot.add(it.clone());
            }
            e.getDrops().clear();
            e.setDroppedExp(0);
            e.setKeepInventory(false);
            e.setKeepLevel(false);
            createGrave(victim, victim.getLocation(), loot);
        }
        if (alive.contains(victim.getUniqueId())) {
            try { sendDeathRecap(victim); } catch (RuntimeException ex) { plugin.getLogger().warning("SG death recap: " + ex); }
        }
        handleElimination(victim.getUniqueId(), victim.getKiller());
    }

    // ------------------------------------------------------------------ death recap (owner 2026-12-17, MCC)

    private void recordHit(Player attacker, Player victim, double damage) {
        if (damage <= 0) return;
        // Overkill does not count: a hit can never take more than the victim had left.
        double cap = victim.getHealth() + victim.getAbsorptionAmount();
        long now = System.currentTimeMillis();
        remember(attacker.getUniqueId(), attacker);
        remember(victim.getUniqueId(), victim);
        recentHits.addLast(new Hit(attacker.getUniqueId(), victim.getUniqueId(), Math.min(damage, Math.max(0, cap)), now));
        while (!recentHits.isEmpty() && now - recentHits.peekFirst().at() > RECAP_WINDOW_MS) recentHits.pollFirst();
    }

    /**
     * MCC death recap, sent only to the player who died: "DEATH RECAP (last 30 seconds)", the players he damaged most
     * and the players who damaged him most (top 3 each, in hearts), each name with its team icon and colour.
     */
    private void sendDeathRecap(Player victim) {
        UUID me = victim.getUniqueId();
        long now = System.currentTimeMillis();
        Map<UUID, Double> dealt = new java.util.LinkedHashMap<>(), taken = new java.util.LinkedHashMap<>();
        for (Hit h : recentHits) {
            if (now - h.at() > RECAP_WINDOW_MS) continue;
            if (h.attacker().equals(me)) dealt.merge(h.victim(), h.damage(), Double::sum);
            if (h.victim().equals(me)) taken.merge(h.attacker(), h.damage(), Double::sum);
        }
        boolean pack = McmFx.hasPack(victim);
        net.kyori.adventure.text.format.TextColor red = net.kyori.adventure.text.format.NamedTextColor.RED;
        victim.sendMessage(net.kyori.adventure.text.Component.empty());
        victim.sendMessage(net.kyori.adventure.text.Component.text("DEATH RECAP (last 30 seconds)", red,
                net.kyori.adventure.text.format.TextDecoration.BOLD));
        recapSection(victim, "Damage dealt to other players:", dealt, pack);
        recapSection(victim, "Players that dealt the most damage to you:", taken, pack);
    }

    private void recapSection(Player to, String header, Map<UUID, Double> totals, boolean pack) {
        net.kyori.adventure.text.format.TextColor red = net.kyori.adventure.text.format.NamedTextColor.RED;
        to.sendMessage(net.kyori.adventure.text.Component.text(header, red));
        List<Map.Entry<UUID, Double>> rows = new ArrayList<>(totals.entrySet());
        rows.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        if (rows.isEmpty()) {
            to.sendMessage(net.kyori.adventure.text.Component.text("None", net.kyori.adventure.text.format.NamedTextColor.GRAY));
            return;
        }
        for (int i = 0; i < Math.min(3, rows.size()); i++) {
            UUID id = rows.get(i).getKey();
            String side = playerSides.get(id);
            net.kyori.adventure.text.format.TextColor col = net.kyori.adventure.text.format.TextColor.color(
                    McmFx.colorOf(McmFx.sideColor(ctx, side)).asRGB());
            String hearts = String.format(java.util.Locale.ROOT, "%.2f", rows.get(i).getValue() / 2.0);
            to.sendMessage(net.kyori.adventure.text.Component.text((i + 1) + ". ", net.kyori.adventure.text.format.NamedTextColor.WHITE)
                    .append(teamIcon(side, pack, col))
                    .append(net.kyori.adventure.text.Component.text(" " + playerNames.getOrDefault(id, "?"), col))
                    .append(net.kyori.adventure.text.Component.text("  " + hearts, net.kyori.adventure.text.format.NamedTextColor.WHITE))
                    .append(net.kyori.adventure.text.Component.text("\u2764", red)));
        }
    }

    /** The team's MCC icon (pack font mcc:icon, same glyphs as the core HUD) or a coloured square without the pack. */
    private static net.kyori.adventure.text.Component teamIcon(String side, boolean pack,
                                                               net.kyori.adventure.text.format.TextColor col) {
        final String[] teams = {"Red", "Orange", "Yellow", "Lime", "Green", "Cyan", "Aqua", "Blue", "Purple", "Pink"};
        char glyph = '\uE00B';   // player icon (solo)
        if (side != null && side.startsWith("TEAM:")) {
            String t = side.substring(5);
            for (int i = 0; i < teams.length; i++) if (teams[i].equals(t)) glyph = (char) (0xE010 + i);
        }
        if (!pack) return net.kyori.adventure.text.Component.empty().append(net.kyori.adventure.text.Component.text("\u25A0", col));
        return net.kyori.adventure.text.Component.empty().append(net.kyori.adventure.text.Component.text(String.valueOf(glyph),
                net.kyori.adventure.text.format.NamedTextColor.WHITE).font(net.kyori.adventure.key.Key.key("mcc", "icon")));
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        if (!isInGameWorld(e.getPlayer())) return;
        World gameWorld = world;
        e.setRespawnLocation(new Location(gameWorld, activeCenterX() + 0.5, activeCenterY() + 14.0, activeCenterZ() + 0.5));
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (running && world != null && world.equals(gameWorld) && e.getPlayer().isOnline() && e.getPlayer().getWorld().equals(gameWorld)) {
                resetMaxHealth(e.getPlayer());
                e.getPlayer().setGameMode(GameMode.SPECTATOR);
            }
        });
    }

    private boolean nextRoundExists() { return roundIndex + 1 < roundMaps.size(); }

    private void spectateArena(Player p) {
        p.getInventory().clear();
        p.setGameMode(GameMode.SPECTATOR);
        if (world != null) p.teleport(new Location(world, activeCenterX() + 0.5, activeCenterY() + 14.0, activeCenterZ() + 0.5));
    }

    /** A living teammate on the given side (not the player himself), or null. */
    private Player livingMate(String side, UUID self) {
        if (side == null) return null;
        for (UUID u : alive) {
            if (u.equals(self) || !side.equals(sideOfPlayer.get(u))) continue;
            Player m = Bukkit.getPlayer(u);
            if (m != null && m.isOnline() && m.getGameMode() != GameMode.SPECTATOR && world != null && m.getWorld().equals(world)) return m;
        }
        return null;
    }

    /**
     * owner 2026-12-15: a team member who joins (or is put on a team) while Survival Games runs gets to PLAY. Before
     * PvP (countdown / grace) he spawns next to a living teammate with the starter kit. While a map is being built or
     * between rounds he plays from the next round (onArenaBuilt reads ctx.sides()). Once PvP is on, or when his whole
     * team is dead, he plays from the next round if there is one; in the last round he sits out (return false: the
     * core makes him a non-participant spectator and his team keeps its short-team boost).
     */
    @Override
    public boolean onLateJoin(Player p, McmGameContext c) {
        if (!running || ctx == null || finished.get()) return false;
        UUID id = p.getUniqueId();
        if (alive.contains(id)) return true;   // already playing
        String side = null;
        try { side = McmFx.sideKeyOf(c, p); } catch (RuntimeException ignored) { }
        if (side == null || !c.participants().contains(p)) return false;
        try {
            if (phase == Phase.BUILDING || phase == Phase.BETWEEN_ROUNDS) {
                if (world != null) spectateArena(p);
                p.sendMessage(ChatColor.GREEN + "You're in! " + ChatColor.GRAY + "You play from the next round.");
                plugin.getLogger().info("SG late join: " + p.getName() + " queued for the next round (" + side + ")");
                return true;
            }
            if (phase == Phase.COUNTDOWN || phase == Phase.GRACE) {
                Player mate = livingMate(side, id);
                if (mate != null) {
                    sideOfPlayer.put(id, side);
                    remember(id, p);
                    alive.add(id);
                    startPlayers++;
                    readyPlayer(p, mate.getLocation().clone());
                    p.sendMessage(ChatColor.GREEN + "You're in! " + ChatColor.GRAY + "You spawned next to " + mate.getName() + ".");
                    plugin.getLogger().info("SG late join: " + p.getName() + " joins round " + (roundIndex + 1) + " next to " + mate.getName());
                    updateSidebar();
                    return true;
                }
            }
            if (nextRoundExists()) {
                if (world != null) spectateArena(p);
                p.sendMessage(ChatColor.GREEN + "You're in! " + ChatColor.GRAY + "You play from round " + (roundIndex + 2) + " - spectating until then.");
                plugin.getLogger().info("SG late join: " + p.getName() + " queued for round " + (roundIndex + 2));
                return true;
            }
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("SG late join of " + p.getName() + " failed: " + ex);
        }
        plugin.getLogger().info("SG late join: " + p.getName() + " sits out (last round, PvP on or no living teammate)");
        return false;
    }

    /**
     * owner 2026-12-15: an admin moved a player to another team mid-game: he plays for the new team at once (team
     * glow, friendly fire, placements and the boots colour follow sideOfPlayer). Before PvP he is put next to a living
     * new teammate. Once PvP is on he keeps fighting where he stands if the new team is still alive; if it is already
     * out he drops his items and spectates (from the next round he plays for it). If he was the last one alive on his
     * old team, that team is out like on a death.
     */
    @Override
    public boolean onTeamChange(Player p, String oldSideKey, String newSideKey, McmGameContext c) {
        if (!running || ctx == null || newSideKey == null) return false;
        UUID id = p.getUniqueId();
        String old = sideOfPlayer.get(id);
        if (old == null || old.equals(newSideKey)) return true;   // not in this round: the next round reads ctx.sides()
        boolean pvpOn = phase == Phase.ACTIVE || phase == Phase.LAST_STAND;
        boolean newSideAlive = isSideAlive(newSideKey);
        Player mate = livingMate(newSideKey, id);
        sideOfPlayer.put(id, newSideKey);
        playerSides.put(id, newSideKey);
        plugin.getLogger().info("SG team change: " + p.getName() + " " + old + " -> " + newSideKey + " (" + phase + ")");
        if (!alive.contains(id)) return true;
        try {
            ItemStack boots = p.getInventory().getBoots();
            if (boots != null && boots.getItemMeta() instanceof LeatherArmorMeta lm) {
                ChatColor cc = newSideKey.startsWith("TEAM:") ? ctx.teamColor(newSideKey.substring(5)) : null;
                lm.setColor(teamColorToBukkit(cc));
                boots.setItemMeta(lm);
                p.getInventory().setBoots(boots);
            }
            if (pvpOn && !newSideAlive) {
                alive.remove(id);
                lastAttacker.remove(id);
                clearGlowing(p);
                dropInventoryOnQuit(p);
                spectateArena(p);
                p.sendMessage(ChatColor.AQUA + "You were moved to " + ctx.sideLabel(newSideKey) + ChatColor.AQUA + " - they are out of this round"
                        + (nextRoundExists() ? "; you play with them from the next round." : "."));
            } else {
                if (!pvpOn && mate != null) p.teleport(mate.getLocation());
                p.sendMessage(ChatColor.AQUA + "You were moved to " + ctx.sideLabel(newSideKey) + ChatColor.AQUA + " - you now play for them.");
            }
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("SG team change of " + p.getName() + " failed: " + ex);
        }
        if (pvpOn) {
            checkSideOut(old);
            checkWinCondition();
        }
        updateSidebar();
        return true;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player quitter = e.getPlayer();
        resetMaxHealth(quitter);
        clearGlowing(quitter);
        if (!running || ctx == null) return;
        UUID id = quitter.getUniqueId();
        if (!alive.contains(id)) return;

        boolean pvpOn = phase == Phase.ACTIVE || phase == Phase.LAST_STAND;
        // A player who quits drops what they carry (once they have anything worth dropping: grace and later).
        if (pvpOn || phase == Phase.GRACE) {
            dropInventoryOnQuit(quitter);
        }
        if (pvpOn) {
            handleElimination(id, null);
        } else {
            // Before PvP starts (build / countdown / grace) a quit is not an elimination: no outlive coins for the
            // others, no place in the elimination order, no win-check.
            alive.remove(id);
            lastAttacker.remove(id);
            updateSidebar();
        }
    }

    private void dropInventoryOnQuit(Player p) {
        World w = p.getWorld();
        Location at = p.getLocation();
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        List<ItemStack> drops = new ArrayList<>();
        for (ItemStack it : inv.getContents()) {
            if (it != null && !it.getType().isAir() && !isCrateTracker(it)) drops.add(it);
        }
        inv.clear();
        if (plugin.getConfig().getBoolean("graves.enabled", true) && !drops.isEmpty() && createGrave(p, at, drops)) return;
        for (ItemStack it : drops) {
            w.dropItemNaturally(at, it);
        }
    }

    private static boolean isCrateTracker(ItemStack it) {
        if (it.getType() != Material.COMPASS) return false;
        ItemMeta meta = it.getItemMeta();
        return meta != null && meta.hasDisplayName() && meta.getDisplayName().contains("Crate Tracker");
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (!isInGameWorld(e.getPlayer()) || ctx == null) return;
        Player p = e.getPlayer();

        // Prevent boat placement during BUILDING / COUNTDOWN
        if ((phase == Phase.BUILDING || phase == Phase.COUNTDOWN || phase == Phase.BETWEEN_ROUNDS)
                && (e.getAction() == Action.RIGHT_CLICK_BLOCK || e.getAction() == Action.RIGHT_CLICK_AIR)
                && e.getItem() != null
                && e.getItem().getType().name().endsWith("_BOAT")) {
            e.setCancelled(true);
            return;
        }

        if (e.getClickedBlock() == null) return;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK && e.getAction() != Action.LEFT_CLICK_BLOCK) return;

        Grave grave = findGraveAt(e.getClickedBlock());
        if (grave != null) {
            e.setCancelled(true);
            if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getHand() == org.bukkit.inventory.EquipmentSlot.HAND) openGrave(grave, p);
            return;
        }

        CoinCrate crate = findCrateAt(e.getClickedBlock().getLocation());
        if (crate == null && e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getItem() != null && e.getItem().getType() == Material.TNT) {
            // adventure mode cannot place blocks: right-click a block with tactical TNT to drop it, already lit, on that face
            e.setCancelled(true);
            if (phase == Phase.ACTIVE || phase == Phase.LAST_STAND) {
                Location at = e.getClickedBlock().getRelative(e.getBlockFace()).getLocation();
                if (heightLimitOn() && at.getBlockY() > buildCapY()) return;
                e.getItem().setAmount(e.getItem().getAmount() - 1);
                lightTnt(at, p);
            }
            return;
        }
        if (crate == null || crate.state == CrateState.INCOMING) return;

        e.setCancelled(true); // Never open barrel/chest GUI; tools do not speed up breaking
        tryStartCrateBreak(crate, p);
    }

    private void tryStartCrateBreak(CoinCrate crate, Player p) {
        if (phase != Phase.ACTIVE && phase != Phase.LAST_STAND) return;
        if (!alive.contains(p.getUniqueId()) || p.getGameMode() == GameMode.SPECTATOR) return;

        if (crate.state == CrateState.LANDED) {
            crate.state = CrateState.BREAKING;
            crate.breakerId = p.getUniqueId();
            crate.breakTicksDone = 0;
            world.playSound(crate.center(), Sound.BLOCK_CHEST_OPEN, 0.8f, 0.9f);
            sendBreakProgressBar(p, 0);
        }
    }

    @EventHandler
    public void onEntityPlace(EntityPlaceEvent e) {
        if (!running || world == null || !e.getEntity().getWorld().equals(world)) return;
        if (e.getEntity() instanceof Boat boat) {
            if (phase == Phase.BUILDING || phase == Phase.COUNTDOWN) {
                e.setCancelled(true);
                return;
            }
            playerPlacedBoats.add(boat.getUniqueId());
        }
    }

    @EventHandler
    public void onVehicleEnter(VehicleEnterEvent e) {
        if (!isInGameWorld(e.getEntered())) return;
        if (phase == Phase.BUILDING || phase == Phase.COUNTDOWN) {
            e.setCancelled(true);
            return;
        }
        // station minecart (Imaginaerum): a push gets the cart rolling onto the powered rail
        if (e.getVehicle() instanceof org.bukkit.entity.Minecart cart && cart.getScoreboardTags().contains(MAP_CART_TAG)
                && e.getEntered() instanceof Player) {
            double[] push = mapCartPush.get(cart.getUniqueId());
            if (push == null) return;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (cart.isValid() && !cart.getPassengers().isEmpty()) {
                    cart.setVelocity(new Vector(push[0] * 0.25, 0.0, push[1] * 0.25));
                }
            }, 8L);
        }
    }

    private static final String MAP_CART_TAG = "sg_map_cart";
    private final Map<UUID, double[]> mapCartPush = new HashMap<>();
    

    /**
     * Station minecarts (Imaginaerum). A cart appears on a station rail when a player stands next to it and is removed again
     * once it is empty with nobody near, so parked or abandoned carts never block the powered track.
     */
    private void ensureMapCarts() {
        if (activeImported == null || world == null || activeImported.carts().isEmpty()) return;
        for (org.bukkit.entity.Minecart cart : world.getEntitiesByClass(org.bukkit.entity.Minecart.class)) {
            if (!cart.getScoreboardTags().contains(MAP_CART_TAG) || !cart.getPassengers().isEmpty()) continue;
            boolean near = false;
            for (Player p : world.getPlayers()) {
                if (p.getLocation().distanceSquared(cart.getLocation()) <= 100.0) { near = true; break; }
            }
            if (!near) {
                mapCartPush.remove(cart.getUniqueId());
                cart.remove();
            }
        }
        for (ImportedSgWorld.CartSpec cs : activeImported.carts()) {
            Location at = new Location(world, cs.x() + 0.5, cs.y() + 0.0625, cs.z() + 0.5);
            boolean playerNear = false;
            for (Player p : world.getPlayers()) {
                if (p.getGameMode() == GameMode.SPECTATOR) continue;
                Location pl = p.getLocation();
                if (Math.abs(pl.getX() - at.getX()) <= 5 && Math.abs(pl.getZ() - at.getZ()) <= 5 && Math.abs(pl.getY() - at.getY()) <= 4) { playerNear = true; break; }
            }
            if (!playerNear) continue;
            boolean present = false;
            for (Entity ent : world.getNearbyEntities(at, 1.5, 2.5, 1.5)) {
                if (ent instanceof org.bukkit.entity.Minecart && ent.getScoreboardTags().contains(MAP_CART_TAG)) { present = true; break; }
            }
            if (present) continue;
            org.bukkit.entity.Minecart cart = world.spawn(at, org.bukkit.entity.Minecart.class, c -> {
                c.addScoreboardTag(MAP_CART_TAG);
                c.setPersistent(false);
            });
            mapCartPush.put(cart.getUniqueId(), new double[]{cs.pushX(), cs.pushZ()});
        }
    }

    @EventHandler
    public void onVehicleDestroy(VehicleDestroyEvent e) {
        if (!isInGameWorld(e.getVehicle())) return;
        if (e.getVehicle() instanceof Boat boat) {
            playerPlacedBoats.remove(boat.getUniqueId());
        }
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        if (!isInGameWorld(e.getPlayer())) return;
        Block block = e.getBlock();
        Location loc = block.getLocation();

        if (findGraveAt(block) != null) {
            e.setCancelled(true);   // a grave is emptied through its inventory, never broken (no second set of drops)
            return;
        }
        CoinCrate crate = findCrateAt(loc);
        if (crate != null) {
            e.setCancelled(true);
            tryStartCrateBreak(crate, e.getPlayer());
            return;
        }

        if (playerPlacedBlocks.remove(loc)) {
            return;
        }
        // MCC P21: leaves are breakable (without dropping saplings/sticks)
        if (block.getType().name().endsWith("_LEAVES")) {
            e.setDropItems(false);
            return;
        }
        e.setCancelled(true);
    }

    private void lightTnt(Location loc, Player source) {
        int fuse = Math.max(10, plugin.getConfig().getInt("combat.tnt-fuse-ticks", 45));
        TNTPrimed primed = (TNTPrimed) world.spawnEntity(loc.clone().add(0.5, 0.0, 0.5), EntityType.TNT);
        primed.setFuseTicks(fuse);
        primed.setSource(source);
        world.playSound(loc, Sound.ENTITY_TNT_PRIMED, 1.0f, 1.0f);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (!isInGameWorld(e.getPlayer())) return;
        // GRACE (first 25 s after GO) used to cancel every placement silently, so tables handed out at the start could
        // not be placed right away (owner report, Winter Wonderland tournament). Crafting tables/cakes are fine in GRACE.
        boolean live = phase == Phase.ACTIVE || phase == Phase.LAST_STAND;
        if (!live && !(phase == Phase.GRACE && PLACEABLE_BLOCKS.contains(e.getBlock().getType()))) {
            e.setCancelled(true);
            return;
        }
        Location loc = e.getBlock().getLocation();
        if (isNearAnyCrate(loc)) {
            e.setCancelled(true);
            return;
        }
        if (heightLimitOn() && loc.getBlockY() > buildCapY()) {
            e.setCancelled(true);
            e.getPlayer().spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(ChatColor.RED
                    + "You can't place blocks above the height limit (Y " + (int) Math.floor(ceilingY()) + ")"));
            return;
        }
        Material mat = e.getBlock().getType();
        if (mat == Material.TNT) {
            // Auto-igniting tactical TNT: explodes for player damage/knockback only, zero terrain grief
            e.getBlock().setType(Material.AIR, false);
            lightTnt(loc, e.getPlayer());
            return;
        }
        if (PLACEABLE_BLOCKS.contains(mat)) {
            playerPlacedBlocks.add(loc);
        } else {
            e.setCancelled(true);
        }
    }

    /** The 2x2 inventory grid makes nothing (adventure mode: a crafted table could not be placed); use the map's crafting tables. */
    @EventHandler
    public void onPrepareCraft(org.bukkit.event.inventory.PrepareItemCraftEvent e) {
        if (e.getInventory().getType() != InventoryType.CRAFTING) return;
        if (!(e.getView().getPlayer() instanceof Player p) || !isInGameWorld(p)) return;
        ItemStack r = e.getInventory().getResult();
        if (r != null) e.getInventory().setResult(null);
    }

    @EventHandler
    public void onExplode(EntityExplodeEvent e) {
        if (!isInGameWorld(e.getEntity())) return;
        // Preserve map geometry completely; only allow destroying player-placed tactical blocks.
        Iterator<Block> it = e.blockList().iterator();
        while (it.hasNext()) {
            Block b = it.next();
            Location loc = b.getLocation();
            if (findGraveAt(b) != null || !playerPlacedBlocks.remove(loc)) {
                it.remove();
            }
        }
    }

    @EventHandler
    public void onEntityAddToWorld(EntityAddToWorldEvent e) {
        if (!e.getWorld().getName().startsWith("mcc_hg_")) return;
        Entity entity = e.getEntity();
        if (isUnsafeLegacyEntity(entity)) {
            // Defer by 1 tick so Moonrise is never mid-section-status-update during remove().
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (entity.isValid()) {
                    purgeUnsafeLegacyEntity(entity);
                }
            });
        }
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        if (!e.getWorld().getName().startsWith("mcc_hg_")) return;
        for (Entity entity : e.getEntities()) {
            purgeUnsafeLegacyEntity(entity);
        }
    }

    private static boolean isUnsafeLegacyEntity(Entity entity) {
        if (entity == null || entity instanceof Player) return false;
        // owner 2026-12-01: wind charges are Fireballs in the Bukkit API; they must never be purged (they did nothing)
        if (entity instanceof org.bukkit.entity.AbstractWindCharge) return false;
        if (entity instanceof Fireball || entity instanceof Mob || entity instanceof ArmorStand) {
            return true;
        }
        Vector v = entity.getVelocity();
        return !Double.isFinite(v.getX()) || !Double.isFinite(v.getY()) || !Double.isFinite(v.getZ());
    }

    private static void purgeUnsafeLegacyEntity(Entity entity) {
        if (isUnsafeLegacyEntity(entity)) {
            entity.remove();
        }
    }

    // ---- championship results: exact per-round record (McmApi.putResultDetail, results page)
    private final java.util.List<java.util.Map<String, Object>> resultRounds = new java.util.ArrayList<>();
    private java.util.Map<String, Object> resultBadge;

    /** Records a round that just started (players released); returns its map so callers can add fields. */
    private java.util.Map<String, Object> recordRound(String map) {
        java.util.Map<String, Object> r = new java.util.LinkedHashMap<>();
        r.put("start", System.currentTimeMillis());
        if (map != null && !map.isEmpty()) r.put("map", map);
        resultRounds.add(r);
        publishResultDetail();
        return r;
    }

    private void publishResultDetail() {
        try {
            java.util.Map<String, Object> d = new java.util.LinkedHashMap<>();
            d.put("rounds", new java.util.ArrayList<>(resultRounds));
            if (resultBadge != null) d.put("badge", resultBadge);
            com.mcm.api.McmApi.putResultDetail("hungergames", d);
        } catch (NoSuchMethodError | NoClassDefFoundError | RuntimeException ignored) { }
    }
}
