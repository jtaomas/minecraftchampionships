package com.mcm.games.acerace.world;

import com.mcm.api.McmApi;
import com.mcm.api.McmFx;
import com.mcm.api.McmGame;
import com.mcm.api.McmGameContext;
import com.mcm.api.McmSpectator;
import com.mcm.api.Waits;
import com.mcm.games.acerace.RaceHud;
import com.mcm.games.acerace.RaceScoring;
import com.mcm.games.acerace.world.WorldMap.Action;
import com.mcm.games.acerace.world.WorldMap.Box;
import com.mcm.games.acerace.world.WorldMap.Rule;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.ChunkSnapshot;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Ace Race on imported course worlds. The course blocks stay exactly as downloaded. The map's own command blocks are
 * silenced while a race runs and their pad language (jump pads, speed strips, elytra grants and clears, water boots,
 * checkpoints, kill blocks) is applied here per player instead of to everyone at once, and this class adds what the
 * downloads never had: a start grid, ordered waypoints, finish detection, places and scoring.
 */
public final class WorldRace implements McmGame {
    private enum State { IDLE, PRE, RACING, ENDING }

    private final JavaPlugin plugin;
    private final Map<String, WorldMap> maps = new LinkedHashMap<>();
    private final RaceScoring scoring = new RaceScoring();
    private final RaceHud hud = new RaceHud();
    private final Map<UUID, Racer> racers = new LinkedHashMap<>();
    private final Map<Block, BlockData> saved = new LinkedHashMap<>();
    /** Arrow pads swapped in for this race (restored on stop), and the pads found per map (scanned once). */
    private final Map<Block, BlockData> swapped = new LinkedHashMap<>();
    private final Map<String, List<int[]>> arrowCache = new HashMap<>();
    private final List<TextDisplay> labels = new ArrayList<>();

    private McmGameContext ctx;
    private WorldMap map;
    private World world;
    private State state = State.IDLE;
    private int tick, timeLeft, finishCount;
    private long startMillis;
    private BukkitTask tickTask, countdownTask, endTask;
    private boolean finishCalled;
    private String forced, last;
    /** owner 2026-12-07 (config hud.*): place + split gap to the leader on the action bar, refreshed every hudRefresh ticks. */
    private boolean hudPosition = true;
    private int hudRefresh = 5;
    private List<Racer> standCache;
    private int standTick = -1;

    public WorldRace(JavaPlugin plugin) { this.plugin = plugin; }

    public void register(WorldMap m) { maps.put(m.id, m); }

    /** owner 2026-12-04: maps the race rotates through when none is forced (config "rotation"); empty = every map. */
    private final List<String> rotation = new ArrayList<>();
    public void setRotation(List<String> ids) {
        rotation.clear();
        for (String id : ids) rotation.add(id.toLowerCase(Locale.ROOT));
    }

    /** owner 2026-12-04: true for the world of any registered Ace Race map (its command blocks never run). */
    public boolean isMapWorld(World w) {
        if (w == null) return false;
        for (WorldMap m : maps.values()) if (m.worldName.equals(w.getName())) return true;
        return false;
    }

    public int mapCount() { return maps.size(); }

    @Override public String id() { return "acerace"; }
    @Override public String displayName() { return "Ace Race"; }
    @Override public Material icon() { return Material.FEATHER; }
    @Override public String description() { return "A lap race over pads, water and elytra flights."; }
    @Override public boolean useCoreScoreboard() { return true; }
    @Override public List<String> maps() { return new ArrayList<>(maps.keySet()); }
    @Override public String currentMap() { return map == null ? null : map.id; }

    @Override
    public boolean forceNextMap(String id) {
        if (id == null || !maps.containsKey(id.toLowerCase(Locale.ROOT))) return false;
        forced = id.toLowerCase(Locale.ROOT);
        return true;
    }

    public boolean isRunning() { return state != State.IDLE; }
    public boolean isPre() { return state == State.PRE; }
    public boolean isRaceWorld(World w) { return state != State.IDLE && world != null && world.equals(w); }
    public boolean isRacer(Player p) { return p != null && racers.containsKey(p.getUniqueId()); }

    @Override
    public void start(McmGameContext context) {
        stop();
        ctx = context;
        context.setSidebarFooter(this::footer);   // owner 2026-12-04: MCC 17 standings under the coin row
        scoring.load(plugin.getConfig());
        hudPosition = plugin.getConfig().getBoolean("hud.position", true);   // owner 2026-12-07: place + gap on the action bar
        hudRefresh = Math.max(2, Math.min(20, plugin.getConfig().getInt("hud.refresh-ticks", 5)));
        standCache = null; standTick = -1;
        if (maps.isEmpty()) { context.finish("No Ace Race maps installed"); return; }
        // owner 2026-12-04: every yml in worlds/ is registered (so /mcm can force mcc15 etc.), but only the
        // configured rotation is picked on its own; before, Clouds 2 was followed by mcc15, Space Race and Yeti.
        List<String> ids = new ArrayList<>();
        for (String id : rotation) if (maps.containsKey(id)) ids.add(id);
        if (ids.isEmpty()) ids.addAll(maps.keySet());
        String chosen = forced != null ? forced : ids.get((ids.indexOf(last) + 1) % ids.size());
        forced = null;
        map = maps.get(chosen);
        world = Bukkit.getWorld(map.worldName);
        if (world == null) {
            String missing = map.worldName;
            map = null;
            context.finish("Ace Race world " + missing + " is not loaded");
            return;
        }
        last = chosen;
        stripCommandBlocks(map);
        state = State.PRE;
        finishCalled = false;
        finishCount = 0;
        tick = 0;
        timeLeft = map.timeLimit;

        saved.clear();
        List<Box> boxes = new ArrayList<>(map.open);
        boxes.add(map.gate);
        for (Box b : boxes) for (Block bl : blocks(b)) saved.putIfAbsent(bl, bl.getBlockData());
        for (Block bl : blocks(map.gate)) if (bl.isPassable()) bl.setType(Material.BARRIER, false);
        swapArrows();
        spawnLabels();

        List<Location> grid = grid();
        int i = 0;
        for (Player p : new ArrayList<>(ctx.participants())) {
            Location at = grid.get(i++ % grid.size());
            Racer r = new Racer(p.getUniqueId());
            r.checkpoint = at.clone();
            r.cpTrident = map.trident;   // owner 2026-12-04: the start loadout
            racers.put(p.getUniqueId(), r);
            p.teleport(at);
            prepare(p);
        }
        if (racers.isEmpty()) { context.finish("No Ace Race participants"); return; }
        scoring.setField(racers.size());   // owner 2026-12-15: MCC's 40-racer tables stretched over this field
        board();
        List<Player> online = online();
        countdownTask = McmFx.countdown(plugin, online, McmApi.isFastTest() ? 1 : map.countdown,
                ChatColor.GRAY + map.name, this::go);
    }

    private void go() {
        if (ctx == null || state != State.PRE) return;
        state = State.RACING;
        tick = 0;
        startMillis = System.currentTimeMillis();
        for (Block b : saved.keySet()) b.setType(Material.AIR, false);
        tickTask = new BukkitRunnable() {
            @Override public void run() { tick(); }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void tick() {
        if (ctx == null || state != State.RACING) return;
        tick++;
        if (tick % 20 == 0) {
            if (--timeLeft <= 0) { end("Time"); return; }
            board();
        }
        for (Racer r : new ArrayList<>(racers.values())) {
            if (r.finished || r.dnf) continue;
            Player p = Bukkit.getPlayer(r.id);
            if (p == null || !p.isOnline() || p.getGameMode() == GameMode.SPECTATOR) { r.dnf = true; continue; }
            if (!world.equals(p.getWorld())) continue;
            Location loc = p.getLocation();
            if (loc.getY() < map.voidY) { respawn(p, r); continue; }
            // owner 2026-12-15: falling off the course took ~4 s to reach void-y. Back to the checkpoint as soon as the
            // racer is falling with nothing solid (or water) under him all the way down - not while gliding or riptiding
            Vector motion = r.lastPos == null ? null : loc.toVector().subtract(r.lastPos);
            r.lastPos = loc.toVector();
            if (((org.bukkit.entity.Entity) p).isOnGround() || loc.getBlock().isLiquid()) r.groundY = loc.getY();
            else if (offCourse(p, r, loc, motion)) { respawn(p, r); continue; }
            r.banks = banksNear(loc);   // every tick: a stale bank after a fast move could fire the wrong pad cluster's rule
            if (tick % 10 == 1) for (Action a : map.always) run(p, r, a);
            if (tick % 20 == 3) giveTrident(p);   // owner 2026-12-15: exactly one trident at all times (a lost or duplicated one is fixed here)

            boolean killed = false;
            for (int ri = 0; ri < map.rules.size(); ri++) {
                Rule rule = map.rules.get(ri);
                if (rule.banks() != null && !intersects(rule.banks(), r.banks)) continue;
                Block b = world.getBlockAt((int) Math.floor(loc.getX() + rule.dx()),
                        (int) Math.floor(loc.getY() + rule.dy()), (int) Math.floor(loc.getZ() + rule.dz()));
                Material type = b.getType();
                if (map.arrowTo != null && type == map.arrowTo) type = map.arrowFrom;
                if (type != rule.block()) continue;
                Integer lastHit = r.ruleHits.put(ri, tick);
                boolean entered = lastHit == null || lastHit < tick - 1;
                for (Action a : rule.actions()) {
                    if (a.kind().equals("kill")) { killed = true; break; }
                    if (a.kind().equals("cue")) { if (entered) cueNow(p, a.arg()); continue; }
                    run(p, r, a);
                }
                if (killed) break;
            }
            if (killed) { respawn(p, r); continue; }
            for (Box z : map.elytraZones) {
                if (z.contains(loc.getX(), loc.getY(), loc.getZ())) {
                    if (setSlot(p, EquipmentSlot.CHEST, "elytra")) cue(p, r, "mcc.ar.elytra_zone");
                    break;
                }
            }
            for (int zi = 0; zi < map.checkpointZones.size(); zi++) {
                WorldMap.CheckpointZone cz = map.checkpointZones.get(zi);
                if (!cz.box().contains(loc.getX(), loc.getY(), loc.getZ())) continue;
                Integer lastIn = r.zoneHits.put(zi, tick);
                if (lastIn != null && lastIn >= tick - 1) continue;   // only on entering the zone
                Location to = new Location(world, cz.x(), cz.y(), cz.z(), cz.yaw(), 0f);
                if (!acceptCheckpoint(r, to.getX(), to.getZ())) continue;   // owner 2026-12-15: never back before the highest checkpoint
                if (r.checkpoint == null || !r.checkpoint.getWorld().equals(world) || r.checkpoint.distanceSquared(to) > 4) {
                    cue(p, r, "mcc.ar.checkpoint_pass");
                }
                r.checkpoint = to;
                r.cpElytra = false;
                r.cpTrident = hasTrident(p);   // owner 2026-12-04: respawn here with the items held now
            }
            if (map.hoop != null && r.prev != null && throughHoop(r.prev, loc)) setSlot(p, EquipmentSlot.CHEST, "elytra");
            // owner 2026-12-04: elytra cut line (Clouds 2: z > 72, the end of the blue-ring flight). Checked every
            // tick against the previous tick's Z, so no flight speed can carry a racer past it with the elytra.
            if (map.elytraCutZ != null) {
                double z = loc.getZ(), line = map.elytraCutZ;
                boolean past = z > line && (map.elytraCutAlways || (!Double.isNaN(r.lastZ) && r.lastZ <= line));
                if (past && hasElytra(p)) {
                    boolean wasGliding = p.isGliding();
                    removeElytra(p);
                    if (wasGliding) {   // drop where the line is instead of coasting on past it
                        Vector v = p.getVelocity();
                        p.setVelocity(new Vector(0, Math.min(0, v.getY()), 0));
                    }
                    r.glided = false;
                    cue(p, r, "mcc.ar.elytra_remove");
                    notice(p, r, ChatColor.RED + "Elytra off - land and follow the course");
                }
                r.lastZ = z;
            }
            if (p.isGliding()) {
                for (Box z : map.elytraNoFly) {
                    if (z.contains(loc.getX(), loc.getY(), loc.getZ())) {
                        removeElytra(p);   // owner 2026-12-04: every elytra, not only the chest slot
                        r.glided = false;
                        cue(p, r, "mcc.ar.elytra_remove");
                        notice(p, r, ChatColor.RED + "Too high! Fly through the rings.");
                        break;
                    }
                }
            }
            if (map.elytraLandRemove) {
                ItemStack chest = p.getInventory().getChestplate();
                if (chest == null || chest.getType() != Material.ELYTRA) r.glided = false;
                else if (p.isGliding()) r.glided = true;
                else if (r.glided && ((org.bukkit.entity.Entity) p).isOnGround()) {
                    r.glided = false;
                    removeElytra(p);
                    cue(p, r, "mcc.ar.elytra_remove");
                }
            }
            if (p.isGliding()) {
                for (int i = 0; i < map.boostRings.size(); i++) {
                    double[] ring = map.boostRings.get(i);
                    double dx = loc.getX() - ring[0], dy = loc.getY() + 0.9 - ring[1], dz = loc.getZ() - ring[2];
                    if (dx * dx + dy * dy + dz * dz > ring[3] * ring[3]) continue;
                    Integer ready = r.rings.get(i);
                    if (ready != null && ready > tick) continue;
                    r.rings.put(i, tick + 40);
                    p.setVelocity(loc.getDirection().multiply(map.boostStrength));
                    if (!McmFx.packSound(p, "mcc.ar.launch1", 1f, 1f)) p.playSound(loc, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1f, 1.2f);
                    world.spawnParticle(org.bukkit.Particle.FIREWORK, loc, 20, 0.6, 0.6, 0.6, 0.05);
                }
            }

            if (r.nextWp < map.waypoints.size()) {
                // owner 2026-12-04: boxes are tested along the whole move since the last tick (r.prev -> loc), so a
                // fast glide or speed pad cannot jump over a thin checkpoint box between two ticks.
                boolean inNext = passes(map.waypoints.get(r.nextWp), r.prev, loc);
                int skipped = -1;
                for (int j = r.nextWp + 1; j < map.waypoints.size() && !inNext; j++) {
                    if (passes(map.waypoints.get(j), r.prev, loc)) { skipped = j; break; }
                }
                if (skipped >= 0) {
                    respawn(p, r);
                    McmFx.title(p, ChatColor.RED + "" + ChatColor.BOLD + "MISSED CHECKPOINT " + (r.nextWp + 1),
                            ChatColor.GRAY + "Follow the course - no shortcuts", 2, 40, 8);
                    continue;
                }
                if (inNext) {
                    // owner 2026-12-15: what the section that ends at this checkpoint gave is taken away (or handed out) here, before the
                    // respawn is recorded, so the respawn kit is the new section's
                    if (r.nextWp < map.waypointKits.size()) for (Action ka : map.waypointKits.get(r.nextWp)) run(p, r, ka);
                    if (!map.respawns.isEmpty()) {
                        double[] sp = map.respawns.get(r.nextWp);
                        r.checkpoint = new Location(world, sp[0], sp[1], sp[2], (float) sp[3], 0f);
                        r.cpElytra = false;
                        r.cpTrident = hasTrident(p);
                    } else if (((org.bukkit.entity.Entity) p).isOnGround() && acceptCheckpoint(r, loc.getX(), loc.getZ())) setCheckpoint(p, r);
                    else acceptCheckpoint(r, loc.getX(), loc.getZ());   // owner 2026-12-15: in the air still raises the progress floor
                    r.nextWp++;
                    r.stageTicks.add(tick);   // owner 2026-12-04 (MCC standings): when this checkpoint was reached
                    // owner 2026-12-04: checkpoint coins every lap (coins.checkpoint), shown in chat by the core and
                    // flashed on the action bar here
                    int paid = scoring.checkpoint(ctx, r.id, r.lap, map.laps, r.nextWp, map.waypoints.size());
                    hud.checkpoint(p, r.nextWp, map.waypoints.size(), (tick - r.splitTick) / 20.0, true);
                    flash(p, r, paid, "Checkpoint " + r.nextWp + "/" + map.waypoints.size());
                    McmFx.packSound(p, "mcc.ui.score", 1f, 1f);
                    r.splitTick = tick;
                }
            } else if (passes(map.finish, r.prev, loc)) {
                // owner 2026-12-04: MCC lap line, lap time and best lap (MCC 17 Ace Race chat)
                r.stageTicks.add(tick);
                int lapTicks = tick - r.lapStartTick;
                final int prevBest = r.bestLapTicks;   // owner 2026-12-15: the reference for the MCC lap delta
                if (r.bestLapTicks < 0 || lapTicks < r.bestLapTicks) r.bestLapTicks = lapTicks;
                r.lapStartTick = tick;
                r.lapTimes.add(lapTicks);
                announceLap(p, r, r.lap, lapTicks);
                if (r.lap < map.laps) {
                    int paid = scoring.lap(ctx, r.id, r.lap, map.laps);
                    r.lap++;
                    r.nextWp = 0;
                    // owner 2026-12-15: every lap restarts the respawn at the start line (before: the last pad of the finish corridor,
                    // behind the line, and with progress from the previous lap)
                    r.checkpoint = startLoc(); r.cpElytra = false; r.cpTrident = map.trident; r.cpS = 0;
                    // owner 2026-12-04: a new lap starts with the start loadout (no elytra carried over the line;
                    // trident only where the map hands it out at the start)
                    applyLoadout(p, false, map.trident);
                    clearPadEffects(p);
                    flash(p, r, paid, "Lap " + (r.lap - 1) + "/" + map.laps + " completed");
                    r.splitTick = tick;
                    // owner 2026-12-15 (MCC): green "Lap n/N" with the time delta under it (green up-arrow = ahead of your best lap)
                    McmFx.title(p, ChatColor.GREEN + "Lap " + (r.lap - 1) + "/" + map.laps, lapDelta(lapTicks, prevBest), 3, 30, 8);
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1.2f);
                } else {
                    finish(p, r);
                    continue;
                }
            }
            r.prev = loc;
            if (tick % hudRefresh == 0) {
                // owner 2026-12-04 coin flash; 2026-12-07: also respawn / elytra notices, then the position HUD
                if (r.flashUntil > tick && r.flashText != null) McmFx.actionBar(p, r.flashText);
                else hud.action(p, r.lap, map.laps, r.nextWp, map.waypoints.size(), place(r), hudPosition ? positionText(r) : null);
            }
        }
        if (allDone()) end("All finished");
    }

    private void finish(Player p, Racer r) {
        r.finished = true;
        r.place = ++finishCount;
        r.finishTick = tick;
        scoring.finish(ctx, r.id);
        // owner 2026-12-04: MCC finish line, paid and printed by the core's coin line in one go:
        // "[+1750 coin] [>] You finished the race in 04:33.00 and made 1st place! You earned 300 extra coins as a bonus!"
        int bonus = scoring.placementCoins(r.place);
        long shownBonus = ctx == null ? bonus : Math.round(bonus * ctx.coinMultiplier() * ctx.teamCoinFactor(r.id));
        String line = "[▶] You finished the race in " + RaceTimes.clock(raceMillis(r)) + " and made " + RaceTimes.ordinal(r.place) + " place!"
                + (bonus > 0 ? " You earned " + shownBonus + " extra coins as a bonus!" : "");
        if (scoring.placePoints(r.place) > 0) scoring.place(ctx, r.id, r.place, line);
        else p.sendMessage(Component.text(line, NamedTextColor.GREEN));
        // owner 2026-12-15 (MCC): the green "Lap n/N" title with the delta, then "You finished in 1st place" on the action bar
        McmFx.title(p, ChatColor.GREEN + "Lap " + map.laps + "/" + map.laps, lapDelta(r.lapTimes.isEmpty() ? 0 : r.lapTimes.get(r.lapTimes.size() - 1), prevBestBeforeFinish(r)), 5, 40, 10);
        McmFx.actionBar(p, ChatColor.WHITE + "You finished in " + RaceTimes.ordinal(r.place) + " place");
        // owner 2026-12-12 (MCC 8 footage): "Your lap times:" with each lap under it, the best one in gold
        if (!r.lapTimes.isEmpty()) {
            p.sendMessage(Component.text("Your lap times:", NamedTextColor.AQUA));
            for (int i = 0; i < r.lapTimes.size(); i++) {
                int t = r.lapTimes.get(i);
                boolean best = t == r.bestLapTicks;
                p.sendMessage(Component.text(" Lap " + (i + 1) + ": ", NamedTextColor.GREEN)
                        .append(Component.text(RaceTimes.clock(t * 50L) + (best ? " (best)" : ""), best ? NamedTextColor.GOLD : NamedTextColor.WHITE)));
            }
        }
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        strip(p);
        McmSpectator.makeSpectator(p, startLoc());
    }

    /** MCC lap delta under the lap title: "▲-00:00.05" (green, faster than the best earlier lap) / "▼+00:00.38" (red); blank on the first lap. */
    private static String lapDelta(int lapTicks, int refTicks) {
        if (refTicks < 0) return "";
        long d = (lapTicks - refTicks) * 50L;
        String t = RaceTimes.clock(Math.abs(d));
        return d <= 0 ? ChatColor.GREEN + "\u25B2-" + t : ChatColor.RED + "\u25BC+" + t;
    }

    /** Best lap among the laps before the last one (the finish lap's reference), -1 when there is none. */
    private static int prevBestBeforeFinish(Racer r) {
        int best = -1;
        for (int i = 0; i < r.lapTimes.size() - 1; i++) if (best < 0 || r.lapTimes.get(i) < best) best = r.lapTimes.get(i);
        return best;
    }

    /**
     * owner 2026-12-15: a racer who dropped off the course: falling, at least 3 blocks under the last ground he stood on
     * (12 with an elytra on, so there is time to open it over a gap), not gliding or riptiding, and his flight path
     * (this tick's motion, carried on with gravity and air drag) meets no solid or liquid block before void-y.
     */
    private boolean offCourse(Player p, Racer r, Location loc, Vector motion) {
        if (motion == null || p.isGliding() || p.isRiptiding() || Double.isNaN(r.groundY) || motion.getY() > -0.2) return false;
        org.bukkit.inventory.ItemStack chest = p.getInventory().getChestplate();
        double drop = chest != null && chest.getType() == Material.ELYTRA ? 12 : 3;
        if (loc.getY() > r.groundY - drop) return false;
        int bottom = Math.max(map.voidY, world.getMinHeight());
        double x = loc.getX(), y = loc.getY(), z = loc.getZ();
        double vx = motion.getX(), vy = motion.getY(), vz = motion.getZ();
        for (int t = 0; t < 400 && y > bottom; t++) {
            for (double dx : new double[]{-0.3, 0.3}) for (double dz : new double[]{-0.3, 0.3}) {
                Block b = world.getBlockAt((int) Math.floor(x + dx), (int) Math.floor(y - 0.05), (int) Math.floor(z + dz));
                if (!b.isPassable() || b.isLiquid()) return false;
            }
            x += vx; y += vy; z += vz;
            vx *= 0.91; vz *= 0.91; vy = (vy - 0.08) * 0.98;
        }
        return true;
    }

    private void respawn(Player p, Racer r) {
        Location to = r.checkpoint == null ? startLoc() : r.checkpoint;
        r.groundY = to.getY();
        r.lastPos = null;
        p.setGliding(false);
        p.teleport(to);
        p.setVelocity(new Vector());
        p.setFallDistance(0f);
        p.setFireTicks(0);
        r.prev = null;
        r.lastZ = to.getZ();
        // owner 2026-12-04: exactly the items the racer held at that checkpoint (elytra only if it was on, trident only
        // if it was held), instead of "add an elytra if the checkpoint had one" which left a stray elytra or trident on
        applyLoadout(p, r.cpElytra, r.cpTrident);
        clearPadEffects(p);
        notice(p, r, ChatColor.RED + "Back to your last checkpoint");
        if (!McmFx.packSound(p, "mcc.death", 1f, 1f)) p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.7f);
    }

    // ------------------------------------------------------------------ the map's pad language, per player

    private void run(Player p, Racer r, Action a) {
        switch (a.kind()) {
            case "effect" -> {
                PotionEffectType t = Registry.EFFECT.get(NamespacedKey.minecraft(a.arg()));
                if (t != null) p.addPotionEffect(new PotionEffect(t, a.n1() < 0 ? PotionEffect.INFINITE_DURATION : a.n1(),
                        a.n2(), false, false, true));
                if (a.arg().equals("jump_boost") && a.n2() >= 5) cue(p, r, a.n2() >= 10 ? "mcc.ar.launch1" : "mcc.ar.jump1");
                else if (a.arg().equals("speed") && a.n2() >= 8) cue(p, r, "mcc.ar.speed1");
            }
            case "uneffect" -> {
                if (a.arg().equals("*")) {
                    for (PotionEffect e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());
                } else {
                    PotionEffectType t = Registry.EFFECT.get(NamespacedKey.minecraft(a.arg()));
                    if (t != null) p.removePotionEffect(t);
                }
            }
            case "item" -> {
                String[] s = a.arg().split(" ");
                switch (s[0]) {
                    case "armor.chest" -> {
                        if (setSlot(p, EquipmentSlot.CHEST, s[1])) cue(p, r, s[1].equals("elytra") ? "mcc.ar.elytra_zone" : "mcc.ar.elytra_remove");
                    }
                    case "armor.feet" -> setSlot(p, EquipmentSlot.FEET, s[1]);
                    default -> giveTrident(p);
                }
            }
            case "strip" -> {   // owner 2026-12-15: strip elytra | trident (every copy, any slot) - section kits
                if (a.arg().equals("elytra")) { if (removeElytra(p)) { r.glided = false; cue(p, r, "mcc.ar.elytra_remove"); } }
                // owner 2026-12-15: the trident is never taken away by any section rule
            }
            case "clear" -> {
                if (a.arg().equals("*")) {
                    if (!p.getInventory().isEmpty()) p.getInventory().clear();
                } else {
                    Material m = Material.matchMaterial(a.arg());
                    if (m == Material.TRIDENT) return;   // owner 2026-12-15: one Riptide trident for the whole race, never cleared
                    if (m != null && p.getInventory().contains(m)) p.getInventory().remove(m);
                }
            }
            case "sound" -> {
                Integer lastPlayed = r.sounds.get(a.arg());
                if (lastPlayed == null || tick - lastPlayed >= 4) {
                    r.sounds.put(a.arg(), tick);
                    p.playSound(p.getLocation(), a.arg(), SoundCategory.BLOCKS, 1f, 1f);
                }
            }
            case "checkpoint" -> {
                // owner 2026-12-15: a yellow pad behind the highest checkpoint already reached (an earlier section of the course
                // seen from the wrong side, a chevron on a return leg) must not pull the respawn backwards
                if (!acceptCheckpoint(r, p.getLocation().getX(), p.getLocation().getZ())) return;
                if (r.checkpoint == null || !r.checkpoint.getWorld().equals(p.getWorld()) || r.checkpoint.distanceSquared(p.getLocation()) > 64) {
                    cue(p, r, "mcc.ar.checkpoint_pass");
                }
                setCheckpoint(p, r);
            }
            case "launch" -> {
                if (r.launchReady > tick) return;
                r.launchReady = tick + 12;
                String[] v = a.arg().split(" ");
                double up = Double.parseDouble(v[0]), fwd = Double.parseDouble(v[1]);
                Vector dir = p.getLocation().getDirection().setY(0);
                if (dir.lengthSquared() < 1e-4) dir = new Vector(0, 0, 0); else dir.normalize();
                Vector cur = p.getVelocity();
                p.setVelocity(new Vector(cur.getX() + dir.getX() * fwd, up, cur.getZ() + dir.getZ() * fwd));
                p.setFallDistance(0f);
                cue(p, r, up >= 1.4 ? "mcc.ar.launch1" : "mcc.ar.jump1");
                p.getWorld().spawnParticle(org.bukkit.Particle.HAPPY_VILLAGER, p.getLocation(), 12, 0.4, 0.1, 0.4, 0);
            }
            default -> { }
        }
    }

    /** "cue <pack key> [vanilla fallback key]": a pad's sound, once when the racer steps onto it. */
    private void cueNow(Player p, String arg) {
        String[] k = arg.trim().split("\s+");
        if (!McmFx.packSound(p, k[0], 1f, 1f) && k.length > 1) p.playSound(p.getLocation(), k[1], SoundCategory.PLAYERS, 0.8f, 1f);
    }

    /** MCC Ace Race sound from the server pack, at most once a second per cue. */
    private void cue(Player p, Racer r, String key) {
        Integer last = r.sounds.get(key);
        if (last != null && tick - last < 20) return;
        r.sounds.put(key, tick);
        McmFx.packSound(p, key, 1f, 1f);
    }

    /** True if the slot changed. */
    private boolean setSlot(Player p, EquipmentSlot slot, String what) {
        ItemStack cur = p.getInventory().getItem(slot);
        Material have = cur == null ? Material.AIR : cur.getType();
        if (what.equals("air")) {
            // owner 2026-12-04: clearing the chest clears every elytra the racer carries, not only the worn one
            if (slot == EquipmentSlot.CHEST) {
                if (have == Material.ELYTRA || hasElytra(p)) return removeElytra(p);
                if (have == Material.AIR) return false;
                p.getInventory().setItem(slot, null);
                return true;
            }
            if (have == Material.AIR) return false;
            p.getInventory().setItem(slot, null);
            return true;
        } else if (what.equals("elytra")) {
            if (have == Material.ELYTRA) return false;
            ItemStack e = new ItemStack(Material.ELYTRA);
            ItemMeta m = e.getItemMeta();
            m.setUnbreakable(true);
            e.setItemMeta(m);
            p.getInventory().setItem(slot, e);
            return true;
        } else if (what.equals("depth_boots")) {
            if (have != Material.LEATHER_BOOTS) {
                ItemStack b = new ItemStack(Material.LEATHER_BOOTS);
                LeatherArmorMeta m = (LeatherArmorMeta) b.getItemMeta();
                m.setColor(Color.WHITE);
                m.addEnchant(Enchantment.DEPTH_STRIDER, 255, true);
                m.addItemFlags(ItemFlag.HIDE_ENCHANTS);
                m.setUnbreakable(true);
                b.setItemMeta(m);
                p.getInventory().setItem(slot, b);
                return true;
            }
        }
        return false;
    }

    private ItemStack trident() {
        ItemStack t = new ItemStack(Material.TRIDENT);
        ItemMeta m = t.getItemMeta();
        if (map.riptide > 0) m.addEnchant(Enchantment.RIPTIDE, map.riptide, true);
        if (map.unbreaking > 0) m.addEnchant(Enchantment.UNBREAKING, map.unbreaking, true);
        m.setUnbreakable(true);
        t.setItemMeta(m);
        return t;
    }

    // ------------------------------------------------------------------ owner 2026-12-04: deterministic race items

    private static boolean isType(ItemStack s, Material m) { return s != null && s.getType() == m; }

    private static boolean hasElytra(Player p) {
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        if (isType(inv.getChestplate(), Material.ELYTRA) || isType(inv.getItemInOffHand(), Material.ELYTRA)
                || isType(p.getItemOnCursor(), Material.ELYTRA)) return true;
        for (ItemStack s : inv.getStorageContents()) if (isType(s, Material.ELYTRA)) return true;
        return false;
    }

    /** Takes every elytra off the racer (chest, hotbar/inventory, off hand, cursor) and ends the glide. True if any. */
    private static boolean removeElytra(Player p) {
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        boolean any = false;
        if (isType(inv.getChestplate(), Material.ELYTRA)) { inv.setChestplate(null); any = true; }
        if (isType(inv.getItemInOffHand(), Material.ELYTRA)) { inv.setItemInOffHand(null); any = true; }
        if (isType(p.getItemOnCursor(), Material.ELYTRA)) { p.setItemOnCursor(null); any = true; }
        ItemStack[] st = inv.getStorageContents();
        for (int i = 0; i < st.length; i++) if (isType(st[i], Material.ELYTRA)) { inv.setItem(i, null); any = true; }
        if (p.isGliding()) p.setGliding(false);
        return any;
    }

    private static boolean hasTrident(Player p) {
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        if (isType(inv.getItemInOffHand(), Material.TRIDENT)) return true;
        for (ItemStack s : inv.getStorageContents()) if (isType(s, Material.TRIDENT)) return true;
        return false;
    }

    private static void removeTrident(Player p) {
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        if (isType(inv.getItemInOffHand(), Material.TRIDENT)) inv.setItemInOffHand(null);
        if (isType(p.getItemOnCursor(), Material.TRIDENT)) p.setItemOnCursor(null);
        ItemStack[] st = inv.getStorageContents();
        for (int i = 0; i < st.length; i++) if (isType(st[i], Material.TRIDENT)) inv.setItem(i, null);
    }

    /** Exactly one trident, in hotbar slot 0. */
    private void giveTrident(Player p) {
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        int n = 0;
        for (ItemStack st : inv.getStorageContents()) if (isType(st, Material.TRIDENT)) n++;
        if (isType(inv.getItemInOffHand(), Material.TRIDENT) || isType(p.getItemOnCursor(), Material.TRIDENT)) n++;
        if (n == 1 && isType(inv.getItem(0), Material.TRIDENT)) return;   // owner 2026-12-15: exactly one, in slot 0
        removeTrident(p);
        inv.setItem(0, trident());
    }

    /** Sets the racer's course items to exactly this: elytra in the chest or none anywhere, a trident in slot 0 or none. */
    private void applyLoadout(Player p, boolean elytra, boolean trident) {
        if (elytra) setSlot(p, EquipmentSlot.CHEST, "elytra");
        else removeElytra(p);
        giveTrident(p);   // owner 2026-12-15: every racer always has exactly one Riptide trident (the flag is ignored)
    }

    /** True if the move from {@code from} to {@code to} touches the box (sampled every half block; no from = just to). */
    private static boolean passes(Box b, Location from, Location to) {
        if (b.contains(to.getX(), to.getY(), to.getZ())) return true;
        if (from == null || from.getWorld() == null || !from.getWorld().equals(to.getWorld())) return false;
        double dx = to.getX() - from.getX(), dy = to.getY() - from.getY(), dz = to.getZ() - from.getZ();
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-6 || len > 64) return false;   // standing still, or a teleport
        int steps = (int) Math.ceil(len / 0.5);
        for (int i = 1; i < steps; i++) {
            double t = i / (double) steps;
            if (b.contains(from.getX() + dx * t, from.getY() + dy * t, from.getZ() + dz * t)) return true;
        }
        return false;
    }

    /** owner 2026-12-07: an action-bar notice that the position HUD does not overwrite for ~1.5 s. */
    private void notice(Player p, Racer r, String text) {
        r.flashText = text;
        r.flashUntil = tick + 30;
        McmFx.actionBar(p, text);
    }

    /** Coin line on the action bar for ~2 s (the core prints the chat line and plays the coin sound). */
    private void flash(Player p, Racer r, int baseCoins, String what) {
        if (baseCoins <= 0 || ctx == null) return;
        long shown = Math.round(baseCoins * ctx.coinMultiplier() * ctx.teamCoinFactor(r.id));
        r.flashText = ChatColor.GOLD + "+" + shown + " coins " + ChatColor.GRAY + "(" + what + ")";
        r.flashUntil = tick + 40;
        McmFx.actionBar(p, r.flashText);
    }

    /** Command banks that would be ticking around this player in the original map (all of them if none is near). */
    private Set<String> banksNear(Location loc) {
        Set<String> out = new HashSet<>();
        String nearest = null;
        double best = Double.MAX_VALUE;
        for (Map.Entry<String, int[]> e : map.banks.entrySet()) {
            double d = Math.max(Math.abs(loc.getX() - e.getValue()[0]), Math.abs(loc.getZ() - e.getValue()[1]));
            if (d <= map.bankRange) out.add(e.getKey());
            if (d < best) { best = d; nearest = e.getKey(); }
        }
        if (out.isEmpty() && nearest != null) out.add(nearest);
        return out;
    }

    private static boolean intersects(Set<String> a, Set<String> b) {
        for (String s : a) if (b.contains(s)) return true;
        return false;
    }

    /** True if the move passed through the opening of a ring built from the hoop block. */
    private boolean throughHoop(Location from, Location to) {
        if (!from.getWorld().equals(to.getWorld())) return false;
        Vector d = to.toVector().subtract(from.toVector());
        double len = d.length();
        if (len > 12) return false;
        int steps = Math.max(1, (int) Math.ceil(len / 0.5));
        for (int i = 1; i <= steps; i++) {
            Vector v = from.toVector().add(d.clone().multiply(i / (double) steps));
            int x = v.getBlockX(), y = (int) Math.floor(v.getY() + 0.9), z = v.getBlockZ();
            if (world.getBlockAt(x, y, z).getType() == map.hoop) continue;
            boolean ud = ray(x, y, z, 0, 1, 0) && ray(x, y, z, 0, -1, 0);
            boolean ew = ray(x, y, z, 1, 0, 0) && ray(x, y, z, -1, 0, 0);
            boolean ns = ray(x, y, z, 0, 0, 1) && ray(x, y, z, 0, 0, -1);
            if ((ud && (ew || ns)) || (ew && ns)) return true;
        }
        return false;
    }

    private boolean ray(int x, int y, int z, int dx, int dy, int dz) {
        for (int i = 1; i <= 8; i++) {
            Block b = world.getBlockAt(x + dx * i, y + dy * i, z + dz * i);
            if (b.getType() == map.hoop) return true;
            if (!b.isPassable()) return false;
        }
        return false;
    }

    /** owner 2026-12-15: the timed pad effects (speed, jump boost, slowness) never survive a respawn or a new lap; the permanent ones are re-applied by "always". */
    private static void clearPadEffects(Player p) {
        p.removePotionEffect(PotionEffectType.SPEED);
        p.removePotionEffect(PotionEffectType.JUMP_BOOST);
        p.removePotionEffect(PotionEffectType.SLOWNESS);
    }

    /** Yaw (degrees) of the route direction at the point nearest to (x, z); NaN with no route. */
    private float routeYaw(double x, double z) {
        List<double[]> rt = map.route;
        if (rt.size() < 2) return Float.NaN;
        double best = Double.MAX_VALUE, yaw = Double.NaN;
        for (int i = 0; i + 1 < rt.size(); i++) {
            double[] a = rt.get(i), b = rt.get(i + 1);
            double dx = b[0] - a[0], dz = b[1] - a[1], len2 = dx * dx + dz * dz;
            if (len2 < 1e-9) continue;
            double t = Math.max(0, Math.min(1, ((x - a[0]) * dx + (z - a[1]) * dz) / len2));
            double d = Math.hypot(x - (a[0] + t * dx), z - (a[1] + t * dz));
            if (d < best) { best = d; yaw = Math.toDegrees(Math.atan2(-dx, dz)); }
        }
        return (float) yaw;
    }

    /** Arc length along map.route of the point nearest to (x, z); NaN with no route or when the point is over 60 blocks off it. */
    private double routeS(double x, double z) {
        List<double[]> rt = map.route;
        if (rt.size() < 2) return Double.NaN;
        double best = Double.MAX_VALUE, bestS = Double.NaN, acc = 0;
        for (int i = 0; i + 1 < rt.size(); i++) {
            double[] a = rt.get(i), b = rt.get(i + 1);
            double dx = b[0] - a[0], dz = b[1] - a[1], len2 = dx * dx + dz * dz, len = Math.sqrt(len2);
            double t = len2 < 1e-9 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (z - a[1]) * dz) / len2));
            double d = Math.hypot(x - (a[0] + t * dx), z - (a[1] + t * dz));
            if (d < best) { best = d; bestS = acc + t * len; }
            acc += len;
        }
        return best > 60 ? Double.NaN : bestS;
    }

    /**
     * owner 2026-12-15: respawn progress only moves forward. A pad / zone / waypoint at a point that lies more than 12 blocks
     * behind the route progress of the current respawn is refused (returns false); otherwise the progress is raised to it.
     * A point off the route (no progress known) is accepted without moving the progress.
     */
    private boolean acceptCheckpoint(Racer r, double x, double z) {
        double s = routeS(x, z);
        if (Double.isNaN(s)) return true;
        if (s + 12 < r.cpS) return false;
        r.cpS = Math.max(r.cpS, s);
        return true;
    }

    private void setCheckpoint(Player p, Racer r) {
        r.checkpoint = p.getLocation();
        // owner 2026-12-15: respawn facing along the route, not wherever the racer happened to look (kept if it is roughly along it already)
        float ry = routeYaw(r.checkpoint.getX(), r.checkpoint.getZ());
        if (!Float.isNaN(ry)) {
            float diff = Math.abs(((r.checkpoint.getYaw() - ry) % 360f + 540f) % 360f - 180f);
            if (diff > 90f) r.checkpoint.setYaw(ry);
        }
        r.checkpoint.setPitch(0f);
        ItemStack chest = p.getInventory().getChestplate();
        r.cpElytra = chest != null && chest.getType() == Material.ELYTRA;
        r.cpTrident = hasTrident(p);   // owner 2026-12-04
    }

    // ------------------------------------------------------------------ arrow pads and course labels

    /** Swaps the map's arrow pads for the arrow block, facing along the racing line (pads found by {@link #prescan}). */
    private void swapArrows() {
        if (map.arrowFrom == null || map.arrowArea == null) return;
        List<int[]> cached = arrowCache.get(map.id);
        if (cached != null) applyArrows(cached);
        else scan(map);                              // not ready yet: applied when the scan lands, if this race still runs
    }

    /** Finds every map's arrow pads in the background (chunks load async, the block scan runs off-thread). */
    public void prescan() {
        for (WorldMap m : maps.values()) {
            stripCommandBlocks(m);
            if (m.arrowFrom != null && m.arrowArea != null) scan(m);
        }
    }

    private final Set<String> stripped = new HashSet<>();

    private static boolean isCommandBlock(Material t) {
        return t == Material.COMMAND_BLOCK || t == Material.REPEATING_COMMAND_BLOCK || t == Material.CHAIN_COMMAND_BLOCK;
    }

    /**
     * owner 2026-12-15: the downloaded map's command blocks are buggy and replaced by the plugin's own pad rules, so they are
     * removed from the world (once per server run; the world saves the change). The ServerCommandEvent mute stays as a backstop.
     */
    private void stripCommandBlocks(WorldMap m) {
        World w = Bukkit.getWorld(m.worldName);
        if (w == null || m.stripChunks.isEmpty() || !stripped.add(m.worldName)) return;
        int removed = 0;
        for (int[] c : m.stripChunks) {
            for (org.bukkit.block.BlockState st : w.getChunkAt(c[0], c[1]).getTileEntities()) {
                if (!isCommandBlock(st.getType())) continue;
                st.getBlock().setType(Material.AIR, false);
                removed++;
            }
        }
        for (org.bukkit.Chunk ch : w.getLoadedChunks()) {
            for (org.bukkit.block.BlockState st : ch.getTileEntities()) {
                if (!isCommandBlock(st.getType())) continue;
                st.getBlock().setType(Material.AIR, false);
                removed++;
            }
        }
        for (org.bukkit.entity.minecart.CommandMinecart cm : w.getEntitiesByClass(org.bukkit.entity.minecart.CommandMinecart.class)) { cm.remove(); removed++; }
        plugin.getLogger().info("Ace Race: removed " + removed + " command block(s) from " + m.worldName);
    }

    private final Set<String> scanning = new HashSet<>();

    private void scan(WorldMap m) {
        World w = Bukkit.getWorld(m.worldName);
        if (w == null || arrowCache.containsKey(m.id) || !scanning.add(m.id)) return;
        int[] a = m.arrowArea;
        List<int[]> keys = new ArrayList<>();
        for (int cx = a[0] >> 4; cx <= a[3] >> 4; cx++) for (int cz = a[2] >> 4; cz <= a[5] >> 4; cz++) keys.add(new int[]{cx, cz});
        List<ChunkSnapshot> snaps = java.util.Collections.synchronizedList(new ArrayList<>());
        java.util.concurrent.atomic.AtomicInteger left = new java.util.concurrent.atomic.AtomicInteger(keys.size());
        final Material from = m.arrowFrom;
        final int minY = Math.max(a[1], w.getMinHeight()), maxY = Math.min(a[4], w.getMaxHeight() - 1);
        for (int[] k : keys) {
            w.getChunkAtAsync(k[0], k[1]).whenComplete((chunk, err) -> {
                if (chunk != null) snaps.add(chunk.getChunkSnapshot(false, false, false));
                if (left.decrementAndGet() > 0) return;
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    List<int[]> found = new ArrayList<>();
                    for (ChunkSnapshot s : new ArrayList<>(snaps)) {
                        int bx = s.getX() << 4, bz = s.getZ() << 4;
                        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                            int wx = bx + x, wz = bz + z;
                            if (wx < a[0] || wx > a[3] || wz < a[2] || wz > a[5]) continue;
                            for (int y = minY; y <= maxY; y++) if (s.getBlockType(x, y, z) == from) found.add(new int[]{wx, y, wz});
                        }
                    }
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        scanning.remove(m.id);
                        arrowCache.put(m.id, found);
                        plugin.getLogger().info("Ace Race " + m.id + ": " + found.size() + " arrow pads");
                        if (map == m && state != State.IDLE && swapped.isEmpty()) applyArrows(found);
                    });
                });
            });
        }
    }

    private void applyArrows(List<int[]> pads) {
        BlockData base = map.arrowTo.createBlockData();
        java.util.Set<Long> at = new java.util.HashSet<>();
        for (int[] q : pads) at.add(key(q[0], q[1], q[2]));
        for (int[] q : pads) {
            Block b = world.getBlockAt(q[0], q[1], q[2]);
            if (b.getType() != map.arrowFrom) continue;
            BlockData old = b.getBlockData();
            // "keep": the map makers' own facings follow the racing line (their chevron fields agree 100% locally);
            // only a lone pad with no other pad near it (a decorative one-off) is pointed along the route instead
            boolean lone = true;
            for (int dx = -4; dx <= 4 && lone; dx++) for (int dz = -4; dz <= 4 && lone; dz++) for (int dy = -2; dy <= 2 && lone; dy++)
                if ((dx | dy | dz) != 0 && at.contains(key(q[0] + dx, q[1] + dy, q[2] + dz))) lone = false;
            BlockFace face = map.arrowKeepFacing && !(lone && map.route.size() >= 2) && old instanceof Directional od ? od.getFacing() : routeFacing(q[0] + 0.5, q[2] + 0.5);
            BlockData nd = base.clone();
            if (nd instanceof Directional d) d.setFacing(face);
            swapped.put(b, old);
            b.setBlockData(nd, false);
        }
    }

    private static long key(int x, int y, int z) { return ((long) x & 0x3FFFFFF) << 38 | ((long) z & 0x3FFFFFF) << 12 | (y & 0xFFF); }

    /** Glazed terracotta draws its top texture upright when facing south, so the arrow points against the facing. */
    private BlockFace routeFacing(double x, double z) {
        double best = Double.MAX_VALUE, dx = 0, dz = 1;
        for (int i = 0; i + 1 < map.route.size(); i++) {
            double[] p1 = map.route.get(i), p2 = map.route.get(i + 1);
            double sx = p2[0] - p1[0], sz = p2[1] - p1[1], len2 = sx * sx + sz * sz;
            if (len2 < 1e-6) continue;
            double t = Math.max(0, Math.min(1, ((x - p1[0]) * sx + (z - p1[1]) * sz) / len2));
            double qx = p1[0] + t * sx - x, qz = p1[1] + t * sz - z, d2 = qx * qx + qz * qz;
            if (d2 < best) { best = d2; dx = sx; dz = sz; }
        }
        if (Math.abs(dx) > Math.abs(dz)) return dx > 0 ? BlockFace.WEST : BlockFace.EAST;
        return dz > 0 ? BlockFace.NORTH : BlockFace.SOUTH;
    }

    /** Floating "CHECKPOINT n" / "FINISH" labels so the next target is visible from a distance. */
    private void spawnLabels() {
        for (int i = 0; i < map.waypoints.size(); i++) label(map.waypoints.get(i), "CHECKPOINT " + (i + 1), NamedTextColor.YELLOW);
        label(map.finish, "FINISH", NamedTextColor.GREEN);
    }

    private void label(Box b, String text, NamedTextColor color) {
        if (b.maxY() - b.minY() > 120) return;          // whole-column boxes: no sensible place for a label
        int cx = (b.minX() + b.maxX()) / 2, cz = (b.minZ() + b.maxZ()) / 2;
        int top = Integer.MIN_VALUE;
        for (int y = b.maxY(); y >= b.minY(); y--) if (world.getBlockAt(cx, y, cz).getType().isSolid()) { top = y; break; }
        double y = top == Integer.MIN_VALUE ? (b.minY() + b.maxY()) / 2.0 : top + 4.5;
        Location at = new Location(world, cx + 0.5, y, cz + 0.5);
        labels.add(world.spawn(at, TextDisplay.class, t -> {
            t.text(Component.text(text, color).decorate(TextDecoration.BOLD));
            t.setBillboard(Display.Billboard.CENTER);
            t.setShadowed(true);
            t.setViewRange(8f);
            t.setPersistent(false);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(4f, 4f, 4f), new AxisAngle4f()));
        }));
    }

    // ------------------------------------------------------------------ start grid, state, ending

    private Location startLoc() {
        return new Location(world, map.startX, map.startY, map.startZ, map.startYaw, 0f);
    }

    private List<Location> grid() {
        List<Location> out = new ArrayList<>();
        Box b = map.pen;
        for (int x = b.minX(); x <= b.maxX(); x++) for (int z = b.minZ(); z <= b.maxZ(); z++) {
            for (int y = b.minY(); y <= b.maxY(); y++) {
                if (world.getBlockAt(x, y - 1, z).getType().isSolid() && world.getBlockAt(x, y, z).isPassable()
                        && world.getBlockAt(x, y + 1, z).isPassable()) {
                    out.add(new Location(world, x + 0.5, y, z + 0.5, map.startYaw, 0f));
                    break;
                }
            }
        }
        double gx = (map.gate.minX() + map.gate.maxX()) / 2.0 + 0.5, gz = (map.gate.minZ() + map.gate.maxZ()) / 2.0 + 0.5;
        boolean alongX = map.gate.maxX() - map.gate.minX() >= map.gate.maxZ() - map.gate.minZ();
        out.sort(Comparator.comparingDouble((Location l) -> alongX ? Math.abs(l.getZ() - gz) : Math.abs(l.getX() - gx))
                .thenComparingDouble(l -> alongX ? Math.abs(l.getX() - gx) : Math.abs(l.getZ() - gz)));
        if (out.isEmpty()) out.add(startLoc());
        return out;
    }

    private List<Block> blocks(Box b) {
        List<Block> out = new ArrayList<>();
        for (int x = b.minX(); x <= b.maxX(); x++) for (int y = b.minY(); y <= b.maxY(); y++)
            for (int z = b.minZ(); z <= b.maxZ(); z++) out.add(world.getBlockAt(x, y, z));
        return out;
    }

    private void prepare(Player p) {
        strip(p);
        p.setGameMode(GameMode.ADVENTURE);
        p.setFoodLevel(20);
        p.setHealth(Math.min(20.0, p.getMaxHealth()));
        p.setFallDistance(0f);
        p.setVelocity(new Vector());
        giveTrident(p);   // owner 2026-12-15: the one Riptide trident, for the whole race
        p.getInventory().setHeldItemSlot(0);
        final WorldMap token = map;
        // Multiverse re-applies the world's own gamemode a tick after the world change.
        for (long delay : new long[]{3L, 12L, 40L}) Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (map == token && p.isOnline() && isRacer(p) && isRaceWorld(p.getWorld())
                    && p.getGameMode() != GameMode.ADVENTURE && p.getGameMode() != GameMode.SPECTATOR) {
                p.setGameMode(GameMode.ADVENTURE);
            }
        }, delay);
    }

    private void strip(Player p) {
        p.setGliding(false);
        p.getInventory().clear();
        p.setItemOnCursor(null);
        p.setFireTicks(0);
        for (PotionEffect e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());
    }

    private List<Player> online() {
        List<Player> out = new ArrayList<>();
        for (Racer r : racers.values()) {
            Player p = Bukkit.getPlayer(r.id);
            if (p != null) out.add(p);
        }
        return out;
    }

    private void board() {
        if (ctx == null || map == null) return;
        int left = 0;
        for (Racer r : racers.values()) if (!r.finished && !r.dnf) left++;
        ctx.setTimer(Math.max(0, timeLeft), map.timeLimit);
        // owner 2026-12-04: MCC 17 sidebar. The core already shows game, map and the timer; the race's own lines
        // (Map/Laps/Finished/Racing) are gone so the standings footer fits in the 15 sidebar rows.
        ctx.setSidebarLines(List.of());
    }

    /** Position in the MCC standings (finished racers by place, then progress). */
    private int place(Racer r) {
        if (standCache == null || standTick != tick) { standCache = standings(); standTick = tick; }   // once per tick, not per racer
        int i = standCache.indexOf(r);
        return i < 0 ? racers.size() : i + 1;
    }

    /**
     * owner 2026-12-07 (hud.position): "3rd • +4.2s" - place in the standings and the split gap to the leader at the last stage
     * (checkpoint or lap line) this racer reached: his tick there minus the leader's tick there. Leader / start stretch: place only.
     */
    private String positionText(Racer r) {
        int pl = place(r);
        Racer leader = standCache == null || standCache.isEmpty() ? null : standCache.get(0);
        Long gap = null;
        if (leader != null && leader != r) {
            int s = stage(r);
            if (s > 0 && s < leader.stageTicks.size()) gap = Math.max(0L, (long) (r.stageTicks.get(s) - leader.stageTicks.get(s)) * 50L);
        }
        return RaceHud.position(pl, gap);
    }

    /** Blocks from the racer to his next waypoint box (or the finish box); MAX_VALUE when unknown. */
    private double toNext(Racer r) {
        Player p = Bukkit.getPlayer(r.id);
        if (p == null || map == null || world == null || !p.getWorld().equals(world)) return Double.MAX_VALUE;
        Box b = r.nextWp < map.waypoints.size() ? map.waypoints.get(r.nextWp) : map.finish;
        if (b == null) return Double.MAX_VALUE;
        Location l = p.getLocation();
        double cx = Math.max(b.minX(), Math.min(b.maxX() + 1, l.getX()));
        double cy = Math.max(b.minY(), Math.min(b.maxY() + 1, l.getY()));
        double cz = Math.max(b.minZ(), Math.min(b.maxZ() + 1, l.getZ()));
        return Math.sqrt((l.getX() - cx) * (l.getX() - cx) + (l.getY() - cy) * (l.getY() - cy) + (l.getZ() - cz) * (l.getZ() - cz));
    }

    // ------------------------------------------------------------------ owner 2026-12-04: MCC standings, lap and finish chat

    private int stage(Racer r) { return r.stageTicks.size() - 1; }

    /** Race time of a finished racer, from his start (the race start, or his late-join tick). */
    private static long raceMillis(Racer r) { return (long) (r.finishTick - r.stageTicks.get(0)) * 50L; }

    /**
     * Finished racers by place, then by stage reached (lap line or checkpoint), then (owner 2026-12-07, same as the Race game)
     * who is nearer his next checkpoint, then who reached the stage first. Quitters last.
     */
    private List<Racer> standings() {
        List<Racer> out = new ArrayList<>(racers.values());
        Map<Racer, Double> near = new HashMap<>();
        for (Racer r : out) if (!r.finished && !r.dnf) near.put(r, toNext(r));
        out.sort((a, b) -> {
            if (a.finished != b.finished) return a.finished ? -1 : 1;
            if (a.finished) return Integer.compare(a.place, b.place);
            if (a.dnf != b.dnf) return a.dnf ? 1 : -1;
            int sa = stage(a), sb = stage(b);
            if (sa != sb) return Integer.compare(sb, sa);
            int dc = Double.compare(near.getOrDefault(a, Double.MAX_VALUE), near.getOrDefault(b, Double.MAX_VALUE));
            if (dc != 0) return dc;
            return Integer.compare(a.stageTicks.get(sa), b.stageTicks.get(sb));
        });
        return out;
    }

    private String progress(Racer r) {
        return r.finished ? RaceTimes.clock(raceMillis(r))
                : "L" + Math.min(r.lap, map.laps) + " CP" + r.nextWp + "/" + map.waypoints.size();
    }

    /** Leader: his time (or progress while nobody has finished); others: time behind him at the last stage both reached. */
    private String gapText(Racer r, Racer leader) {
        if (r == leader) return progress(r);
        if (r.finished && leader.finished) return RaceTimes.gap((r.finishTick - leader.finishTick) * 50L);
        int s = stage(r);
        if (s <= 0 || s >= leader.stageTicks.size()) return progress(r);
        return RaceTimes.gap((long) (r.stageTicks.get(s) - leader.stageTicks.get(s)) * 50L);
    }

    private String sideKey(UUID id) {
        String team = ctx == null ? null : ctx.teamOf(id);
        return team != null ? "TEAM:" + team : "SOLO:" + id;
    }

    private ChatColor nameColor(UUID id) { return McmFx.sideColor(ctx, sideKey(id)); }

    /**
     * Sidebar row (owner 2026-12-04, core rows API): "1. [team icon] Name" with the time/gap right-aligned in the value
     * column; the icon is the core's real team icon (pack glyph, coloured square without the pack).
     */
    private String row(int pos, Racer r, Racer leader) {
        return row(pos, r, gapText(r, leader));
    }

    private String row(int pos, Racer r, String value) {
        ChatColor c = nameColor(r.id);
        String team = ctx == null ? null : ctx.teamOf(r.id);
        return McmGameContext.rightAligned(ChatColor.WHITE + "" + pos + ". " + McmGameContext.teamIconToken(team) + " " + c + r.name,
                ChatColor.WHITE + value);
    }

    /** The viewer's own race time: final once finished, running while racing. */
    private long ownMillis(Racer me) {
        return me.finished ? raceMillis(me) : state == State.RACING ? Math.max(0, (tick - me.stageTicks.get(0)) * 50L) : 0L;
    }

    /**
     * owner 2026-12-12 (MCC 8 Ace Race footage): the viewer's row shows his own time, every other row the gap to him at the
     * last stage both reached: "-41.70s" ahead of him, "+7.90s" behind.
     */
    private String gapToViewer(Racer r, Racer me) {
        if (r == me) return RaceTimes.clock(ownMillis(me));
        if (r.finished && me.finished) return RaceTimes.signedGap((long) (r.finishTick - me.finishTick) * 50L);
        int s = Math.min(stage(r), stage(me));
        if (s <= 0) return progress(r);
        return RaceTimes.signedGap((long) (r.stageTicks.get(s) - me.stageTicks.get(s)) * 50L);
    }

    /** Per-player footer under the core's coin row (MCC 17: Standings, own row, top 3, Lap, Total Time, Best Lap). */
    private List<String> footer(UUID viewer) {
        if (map == null || state == State.IDLE) return List.of();
        List<Racer> st = standings();
        if (st.isEmpty()) return List.of();
        Racer leader = st.get(0);
        List<String> out = new ArrayList<>();
        out.add(ChatColor.AQUA + "Standings:");
        Racer me = racers.get(viewer);
        if (me == null) {
            // spectators / staff: the top 4, gaps to the leader
            for (int i = 0; i < Math.min(4, st.size()); i++) {
                if (st.get(i).dnf && !st.get(i).finished) break;
                out.add(row(i + 1, st.get(i), leader));
            }
        } else {
            // owner 2026-12-12 (MCC 8 footage): 1st place, a blank row, then the racer just ahead, you, and the racer just behind
            int mine = st.indexOf(me);
            int from = Math.max(1, mine - 1), to = Math.min(st.size() - 1, mine + 1);
            if (mine <= 2) { from = 1; to = Math.min(st.size() - 1, 3); }   // near the top: just rows 1-4
            out.add(row(1, st.get(0), gapToViewer(st.get(0), me)));
            if (from > 1) out.add("");
            for (int i = from; i <= to; i++) {
                Racer r = st.get(i);
                if (r != me && r.dnf && !r.finished) continue;
                out.add(row(i + 1, r, gapToViewer(r, me)));
            }
        }
        if (me != null) {
            // owner 2026-12-04: the new header frees a row, so MCC's blank line before "Lap:" fits again
            out.add("");
            long total = ownMillis(me);
            out.add(ChatColor.GREEN + "Lap: " + ChatColor.WHITE + Math.min(me.lap, map.laps) + "/" + map.laps);
            out.add(ChatColor.GREEN + "Total Time: " + ChatColor.WHITE + RaceTimes.clock(Math.max(0, total)));
            out.add(ChatColor.GREEN + "Best Lap: " + ChatColor.WHITE + (me.bestLapTicks < 0 ? "--:--.--" : RaceTimes.clock(me.bestLapTicks * 50L)));
        }
        return out;
    }

    private static final net.kyori.adventure.key.Key ICON_FONT = net.kyori.adventure.key.Key.key("mcc", "icon");
    private static final String[] TEAMS = {"Red", "Orange", "Yellow", "Lime", "Green", "Cyan", "Aqua", "Blue", "Purple", "Pink"};

    /** The core's team icon: the pack glyph (font mcc:icon) for pack players, a square in the team colour otherwise. */
    private Component teamIcon(Player viewer, UUID racer) {
        String team = ctx == null ? null : ctx.teamOf(racer);
        int i = team == null ? -1 : java.util.Arrays.asList(TEAMS).indexOf(team);
        if (McmFx.hasPack(viewer)) {
            char glyph = i < 0 ? '\uE00B' : (char) ('\uE010' + i);
            return Component.empty().append(Component.text(String.valueOf(glyph), NamedTextColor.WHITE).font(ICON_FONT));
        }
        java.awt.Color a = nameColor(racer).asBungee().getColor();
        return Component.empty().append(Component.text("\u25A0", a == null ? NamedTextColor.WHITE
                : net.kyori.adventure.text.format.TextColor.color(a.getRGB() & 0xFFFFFF)));
    }

    /** MCC: the racer reads "You finished lap 1/2 in 02:15.05!" (yellow); everyone else "[>] icon Name has finished lap ...". */
    private void announceLap(Player racer, Racer r, int lap, int lapTicks) {
        String time = RaceTimes.clock(lapTicks * 50L);
        racer.sendMessage(Component.text("[\u25B6] You finished lap " + lap + "/" + map.laps + " in " + time + "!", NamedTextColor.YELLOW));
        java.awt.Color a = nameColor(r.id).asBungee().getColor();
        net.kyori.adventure.text.format.TextColor nc = a == null ? NamedTextColor.WHITE
                : net.kyori.adventure.text.format.TextColor.color(a.getRGB() & 0xFFFFFF);
        Set<Player> to = new java.util.LinkedHashSet<>(world.getPlayers());
        to.addAll(online());
        to.remove(racer);
        for (Player v : to) {
            v.sendMessage(Component.text("[\u25B6] ", NamedTextColor.WHITE).append(teamIcon(v, r.id)).append(Component.space())
                    .append(Component.text(r.name, nc))
                    .append(Component.text(" has finished lap " + lap + "/" + map.laps + " in " + time + "!", NamedTextColor.WHITE)));
        }
    }

    private boolean allDone() {
        for (Racer r : racers.values()) if (!r.finished && !r.dnf) return false;
        return true;
    }

    private void end(String reason) {
        if (state != State.RACING) return;
        state = State.ENDING;
        if (tickTask != null) { tickTask.cancel(); tickTask = null; }
        List<Racer> top = racers.values().stream().filter(r -> r.finished)
                .sorted(Comparator.comparingInt(r -> r.place)).limit(10).toList();
        if (ctx != null) {
            ctx.broadcast(ChatColor.GOLD + "" + ChatColor.BOLD + "ACE RACE " + ChatColor.GRAY + "- " + ("Time".equals(reason) ? "time is up!" : "All finished".equals(reason) ? "everyone has finished!" : reason));
            // owner 2026-12-04: the top-10 finish times go into the core's end-of-game recap (after "Top players")
            // instead of Ace Race's own top-5 chat list
            Map<UUID, Long> times = new LinkedHashMap<>();
            for (Racer r : top) times.put(r.id, raceMillis(r));
            if (!times.isEmpty()) {
                try { ctx.recapTimes("Fastest times:", times, false); }
                catch (Throwable t) { plugin.getLogger().warning("Ace Race: core has no recapTimes (" + t + ")"); }
            }
            // owner 2026-12-12: the game's fastest laps (each racer's best lap, top 5) after the finish times
            Map<UUID, Long> laps = new LinkedHashMap<>();
            racers.values().stream().filter(r -> r.bestLapTicks > 0)
                    .sorted(Comparator.comparingInt(r -> r.bestLapTicks)).limit(5)
                    .forEach(r -> laps.put(r.id, r.bestLapTicks * 50L));
            if (!laps.isEmpty()) {
                try { ctx.recapTimes("Fastest laps:", laps, false); } catch (Throwable ignored) { }
            }
            ctx.setTimer(0, map.timeLimit);
        }
        endTask = new BukkitRunnable() {
            @Override public void run() {
                if (finishCalled) return;
                finishCalled = true;
                McmGameContext c = ctx;
                if (c != null) c.finish("Finished");
            }
        }.runTaskLater(plugin, Waits.ticks(60L));
    }

    @Override
    public void stop() {
        if (countdownTask != null) { countdownTask.cancel(); countdownTask = null; }
        if (tickTask != null) { tickTask.cancel(); tickTask = null; }
        if (endTask != null) { endTask.cancel(); endTask = null; }
        for (Map.Entry<Block, BlockData> e : saved.entrySet()) e.getKey().setBlockData(e.getValue(), false);
        saved.clear();
        for (Map.Entry<Block, BlockData> e : swapped.entrySet()) e.getKey().setBlockData(e.getValue(), false);
        swapped.clear();
        for (TextDisplay t : labels) if (t.isValid()) t.remove();
        labels.clear();
        for (Racer r : racers.values()) {
            Player p = Bukkit.getPlayer(r.id);
            if (p == null) continue;
            strip(p);
            if (p.getGameMode() == GameMode.SPECTATOR) p.setGameMode(GameMode.ADVENTURE);
        }
        racers.clear();
        if (ctx != null) { try { ctx.setSidebarFooter(null); } catch (Throwable ignored) { } }   // owner 2026-12-04
        ctx = null;
        map = null;
        world = null;
        state = State.IDLE;
    }

    @Override
    public boolean skipWait() {
        if (state == State.PRE) {
            if (countdownTask != null) { countdownTask.cancel(); countdownTask = null; }
            go();
            return true;
        }
        if (state == State.ENDING && endTask != null) {
            endTask.cancel();
            endTask = null;
            if (!finishCalled) { finishCalled = true; if (ctx != null) ctx.finish("Finished"); }
            return true;
        }
        return false;
    }

    @Override
    public boolean onLateJoin(Player player, McmGameContext context) {
        if (world == null || map == null) return false;
        // A team member who was not online when the race started joins it now: a race is a free-for-all against the
        // clock, so he starts from the grid (behind the open gate once the race is running).
        // owner 2026-12-04: a racer who left mid-race and comes back carries on from his last checkpoint with his lap and
        // checkpoint count (before, the quit marked him out and the rejoin only made him a spectator).
        Racer back = racers.get(player.getUniqueId());
        // owner 2026-12-15: a racer handed back while not marked out (quit not seen) resumes too, instead of being
        // made a spectator (which the tick then counted as a DNF)
        if ((state == State.PRE || state == State.RACING) && back != null && !back.finished) {
            back.dnf = false;
            back.prev = null;
            back.ruleHits.clear();
            back.zoneHits.clear();
            Location at = back.checkpoint == null ? startLoc() : back.checkpoint;
            player.teleport(at);
            prepare(player);
            applyLoadout(player, back.cpElytra, back.cpTrident);
            back.lastZ = at.getZ();
            board();
            player.sendMessage(ChatColor.GREEN + "Welcome back! " + ChatColor.GRAY + "You carry on from your last checkpoint (lap "
                    + back.lap + "/" + map.laps + ", checkpoint " + back.nextWp + "/" + map.waypoints.size() + ").");
            plugin.getLogger().info("Ace Race rejoin: " + player.getName() + " resumes (" + state + ")");
            return true;
        }
        if ((state == State.PRE || state == State.RACING) && !racers.containsKey(player.getUniqueId())
                && context.participants().contains(player)) {
            List<Location> grid = grid();
            Location at = grid.get(racers.size() % grid.size());
            Racer r = new Racer(player.getUniqueId());
            r.checkpoint = at.clone();
            r.cpTrident = map.trident;
            if (state == State.RACING) { r.lapStartTick = tick; r.stageTicks.set(0, tick); }   // owner 2026-12-04
            racers.put(player.getUniqueId(), r);
            player.teleport(at);
            prepare(player);
            board();
            player.sendMessage(ChatColor.GREEN + "You're in! " + ChatColor.GRAY + "You race from the start of " + map.name + ".");
            plugin.getLogger().info("Ace Race late join: " + player.getName() + " joins the race (" + state + ")");
            return true;
        }
        // owner 2026-12-15: the race is over (results): a team member who never raced sits it out as the core's
        // spectator (false), so he does not count as a non-racing team member against his team's short-team boost
        if (back == null && context.participants().contains(player)) return false;
        McmSpectator.makeSpectator(player, startLoc());
        return true;
    }

    /**
     * owner 2026-12-15: an admin moved a player to another team mid-race. Ace Race keeps no team lists of its own
     * (names, colours and the standings read ctx.teamOf live; the kit is white for everyone), so he races on as he is
     * and the sidebar shows his new team once the core has applied the move (next tick).
     */
    @Override
    public boolean onTeamChange(Player player, String oldSideKey, String newSideKey, McmGameContext context) {
        if (ctx == null || state == State.IDLE) return false;
        Bukkit.getScheduler().runTask(plugin, () -> { try { if (ctx != null && state != State.IDLE) board(); } catch (Throwable ignored) { } });
        return true;
    }

    public void onQuit(Player p) {
        Racer r = racers.get(p.getUniqueId());
        if (r == null || r.finished) return;
        r.dnf = true;
        if (state == State.RACING && allDone()) end("All finished");
    }

    private static final class Racer {
        final UUID id;
        int lap = 1, nextWp, place, splitTick, launchReady;
        boolean finished, dnf, cpElytra, glided;
        // owner 2026-12-04: trident held at the last checkpoint, Z on the previous tick (elytra cut), coin flash
        boolean cpTrident;
        double lastZ = Double.NaN;
        int flashUntil;
        String flashText;
        Location checkpoint, prev;
        /** owner 2026-12-15: Y of the last ground (or water) the racer touched, for the fell-off-the-course check. */
        double groundY = Double.NaN;
        org.bukkit.util.Vector lastPos;
        /** owner 2026-12-15: route progress (blocks along map.route) of the respawn point; only ever moves forward within a lap. */
        double cpS;
        Set<String> banks;
        final Map<String, Integer> sounds = new HashMap<>();
        final Map<Integer, Integer> rings = new HashMap<>();
        final Map<Integer, Integer> ruleHits = new HashMap<>();
        final Map<Integer, Integer> zoneHits = new HashMap<>();

        // owner 2026-12-04: MCC standings / lap times. stageTicks.get(n) = tick the racer crossed his n-th checkpoint
        // or lap line (0 = start), so two racers compare at the last stage both reached.
        String name = "?";
        int lapStartTick, bestLapTicks = -1, finishTick;
        final List<Integer> stageTicks = new ArrayList<>(List.of(0));
        /** owner 2026-12-12: every lap's time in ticks, for the "Your lap times:" list at the finish. */
        final List<Integer> lapTimes = new ArrayList<>();

        Racer(UUID id) {
            this.id = id;
            Player p = Bukkit.getPlayer(id);
            if (p != null) name = p.getName();
        }
    }
}
