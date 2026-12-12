package com.mcm.lobby;

import com.mcm.api.McmBuild;
import com.mcm.api.McmFx;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Lobby parkour (owner 2026-12-07): the imported "Christmas Parkour" tower (TryzzMC, CurseForge project 1400602,
 * credit shown on the start hologram as its terms of use require) stands in the shallow sea off the south beach of the
 * MCC hub, on the plaza's main axis. Source: curseforge.com/minecraft/worlds/christmas-parkour (author's terms: free for
 * non-commercial use with credit, "small servers up to 20 players"; larger use to be agreed with the author).
 * <p>
 * <b>Blocks.</b> {@code plugins/MinecraftMondayCore/lobby-parkour/christmas_parkour.mcmi.gz} (MCMI, the importers' format:
 * gzip, "MCMI", int version, palette of block-state strings, (short x, short y, short z, int palette) records), already
 * rotated 90 degrees by the offline baker so the start faces the beach; coordinates are relative to {@code origin}
 * (local 0,0,0 = the spiral axis at the start plate's level). The source map's command blocks and redstone are not in
 * the file; this class implements its start plate / checkpoint / finish logic instead. Pasted once the hub is ready,
 * whenever the start plate is missing or the file/origin changed ({@code pasted.yml}); {@code /lobby parkour paste}
 * (op) forces it. The paste only writes inside the tower's own columns (its blocks, and air above each column's lowest
 * tower block from {@code clear-from-y} up) plus a {@code clear-margin} ring where non-terrain blocks (beach umbrellas,
 * trees) are cleared so nothing is left cut in half.
 * <p>
 * <b>Course.</b> The 16 light weighted pressure plates in the file: the lowest is the start, the two highest the finish,
 * the 13 in between are checkpoints (in height order). Times are kept in {@code lobby-parkour/times.yml} (best per
 * player); the top N show on a TextDisplay beside the start. Falling (more than {@code fall-margin} below the lowest
 * point the current segment's route legitimately reaches, see {@link #segmentFloors}, or onto the beach/sea outside
 * the tower) puts the player back on the last checkpoint. Gliding or flying players are left alone
 * (owner: "if they cheat the parkour, that's on them").
 */
final class LobbyParkour implements Listener {
    private static final String TAG = "mcm_lobby_parkour";
    private static final Pattern STATE = Pattern.compile(
            "minecraft:[a-z0-9_]{1,64}(\\[[a-z0-9_]{1,32}=[a-z0-9_]{1,32}(,[a-z0-9_]{1,32}=[a-z0-9_]{1,32}){0,15}])?");
    private static final Set<String> BANNED = Set.of(
            "minecraft:nether_portal", "minecraft:end_portal", "minecraft:end_gateway", "minecraft:command_block",
            "minecraft:chain_command_block", "minecraft:repeating_command_block", "minecraft:structure_block",
            "minecraft:jigsaw", "minecraft:spawner", "minecraft:trial_spawner", "minecraft:tnt", "minecraft:redstone_wire");
    /** Blocks that count as ground in the clear-margin ring (kept); everything else there is cleared. */
    private static final Pattern TERRAIN = Pattern.compile(
            "WATER|SAND|SANDSTONE|GRASS_BLOCK|DIRT|COARSE_DIRT|ROOTED_DIRT|STONE|GRAVEL|CLAY|SEAGRASS|TALL_SEAGRASS|KELP|KELP_PLANT|PODZOL|MUD|DIRT_PATH");
    private static final int MAX_BLOCKS = 2_000_000, MAX_PALETTE = 4096, MAX_HALF = 200;
    private static final long MAX_FILE = 64L << 20;

    private final LobbyExtras x;
    private final NamespacedKey itemKey;
    private final Map<UUID, Run> runs = new HashMap<>();
    private final List<Entity> displays = new ArrayList<>();
    private final List<BukkitTask> tasks = new ArrayList<>();
    private McmBuild.BuildQueue queue;
    private TextDisplay board;

    // config
    private boolean enabled;
    private File dataFile;
    private int ox, oy, oz;
    private int clearFromY, clearMargin;
    private double radius, fallMargin, leaveDistance;
    private boolean tpAfterFinish;
    private int boardSize;
    private String name, credit;
    private double[] titleOff, boardOff, spawnOff;
    private float spawnYaw;

    // course (from the file)
    private Course course;
    private volatile boolean loading;
    private boolean pasting;

    // times
    private final File timesFile;
    private final Map<UUID, long[]> best = new HashMap<>();     // uuid -> {ms}
    private final Map<UUID, String> names = new HashMap<>();

    LobbyParkour(LobbyExtras x) {
        this.x = x;
        this.itemKey = new NamespacedKey(x.plugin, "lobby_parkour_item");
        this.timesFile = new File(new File(x.plugin.getDataFolder(), "lobby-parkour"), "times.yml");
    }

    private static final class Run {
        long startMs;
        int cp = -1;                 // index of the last checkpoint reached, -1 = only started
        boolean practice;            // started on a checkpoint plate (no start plate): untimed, not on the board
        float cpYaw;
        long finishedAt;
    }

    /** Parsed course: dense local block grid + plate positions (local coords). */
    private static final class Course {
        String[] palette;
        int minX, minY, minZ, sx, sy, sz;
        short[] grid;                // [((y - minY) * sz + (z - minZ)) * sx + (x - minX)], 0 = air, else palette index + 1
        int[] colMin;                // lowest tower y per column (Integer.MAX_VALUE = no tower block), [(z - minZ) * sx + (x - minX)]
        int[] start;                 // local x, y, z
        List<int[]> checkpoints = new ArrayList<>();
        List<int[]> finish = new ArrayList<>();
        String hash;
        int maxY;
        /** Per route segment (0 = start to checkpoint 1, k = checkpoint k to k+1, last = to the finish): the lowest
         *  feet y (local) a player needs on that segment, from the route analysis in {@link #segmentFloors}. */
        int[] segFloor = new int[0];

        int id(int lx, int ly, int lz) {
            int ix = lx - minX, iy = ly - minY, iz = lz - minZ;
            if (ix < 0 || iy < 0 || iz < 0 || ix >= sx || iy >= sy || iz >= sz) return 0;
            return grid[(iy * sz + iz) * sx + ix];
        }

        int colMin(int lx, int lz) {
            int ix = lx - minX, iz = lz - minZ;
            if (ix < 0 || iz < 0 || ix >= sx || iz >= sz) return Integer.MAX_VALUE;
            return colMin[iz * sx + ix];
        }
    }

    // =========================================================================================== lifecycle

    void enable() {
        var c = x.cfg;
        enabled = c.getBoolean("lobby.parkour.enabled", true);
        dataFile = new File(x.plugin.getDataFolder(), c.getString("lobby.parkour.file", "lobby-parkour/christmas_parkour.mcmi.gz"));
        ox = c.getInt("lobby.parkour.origin.x", -10);
        oy = c.getInt("lobby.parkour.origin.y", 73);
        oz = c.getInt("lobby.parkour.origin.z", 178);
        clearFromY = c.getInt("lobby.parkour.clear-from-y", 63);
        clearMargin = Math.max(0, Math.min(8, c.getInt("lobby.parkour.clear-margin", 4)));
        radius = c.getDouble("lobby.parkour.radius", 35);
        fallMargin = Math.max(1, c.getDouble("lobby.parkour.fall-margin", 7));
        leaveDistance = c.getDouble("lobby.parkour.leave-distance", 20);
        tpAfterFinish = c.getBoolean("lobby.parkour.teleport-to-start-after-finish", true);
        boardSize = Math.max(3, Math.min(20, c.getInt("lobby.parkour.leaderboard-size", 10)));
        name = c.getString("lobby.parkour.name", "Christmas Parkour");
        credit = c.getString("lobby.parkour.credit", "Map: Christmas Parkour by TryzzMC");
        titleOff = vec(c.getDoubleList("lobby.parkour.title-offset"), 0.5, 2.7, 0.5);
        spawnOff = vec(c.getDoubleList("lobby.parkour.start-spawn-offset"), -2, 0, 0);
        spawnYaw = (float) c.getDouble("lobby.parkour.start-spawn-yaw", -90);
        boardOff = vec(c.getDoubleList("lobby.parkour.leaderboard-offset"), 6.5, 3.2, -3.5);
        Bukkit.getPluginManager().registerEvents(this, x.plugin);
        loadTimes();
        if (!enabled) { x.plugin.getLogger().info("[lobby] parkour off (lobby.yml lobby.parkour.enabled)"); return; }
        if (!dataFile.isFile()) {
            x.plugin.getLogger().warning("[lobby] parkour: block file missing: " + dataFile.getPath() + " (the parkour stays off)");
            return;
        }
        loadCourseAsync(() -> waitForHub(x.cfg.getBoolean("lobby.parkour.paste-on-startup", true), false));
        tasks.add(Bukkit.getScheduler().runTaskTimer(x.plugin, this::tick, 40L, 2L));
    }

    void disable() {
        HandlerList.unregisterAll(this);
        for (BukkitTask t : tasks) t.cancel();
        tasks.clear();
        if (queue != null) queue.cancel();
        for (UUID id : new ArrayList<>(runs.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) stripItem(p);
        }
        runs.clear();
        removeDisplays();
        saveTimes();
    }

    private static double[] vec(List<Double> l, double a, double b, double c) {
        if (l == null || l.size() < 3) return new double[]{a, b, c};
        return new double[]{l.get(0), l.get(1), l.get(2)};
    }

    private World world() {
        HubManager hub = x.hubOrNull();
        return hub == null ? null : hub.world();
    }

    private boolean ready() { return course != null && world() != null && !pasting; }

    // =========================================================================================== loading

    private void loadCourseAsync(Runnable then) {
        if (loading) return;
        loading = true;
        final File f = dataFile;
        Bukkit.getScheduler().runTaskAsynchronously(x.plugin, () -> {
            Course c = null;
            try { c = read(f); }
            catch (Throwable t) { x.plugin.getLogger().log(Level.WARNING, "[lobby] parkour: could not read " + f.getName(), t); }
            final Course fc = c;
            Bukkit.getScheduler().runTask(x.plugin, () -> {
                loading = false;
                if (fc == null) return;
                course = fc;
                x.plugin.getLogger().info("[lobby] parkour '" + name + "' loaded: " + fc.checkpoints.size() + " checkpoints, "
                        + fc.finish.size() + " finish plates, origin " + ox + "," + oy + "," + oz + ", route floors " + java.util.Arrays.toString(fc.segFloor));
                if (then != null) then.run();
            });
        });
    }

    /** Parse an MCMI file (untrusted third-party data: limits, strict block-state syntax, banned blocks become air). */
    private static Course read(File f) throws IOException {
        if (f.length() > MAX_FILE) throw new IOException("file too large");
        byte[] raw = Files.readAllBytes(f.toPath());
        String hash;
        try { hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw)).substring(0, 16); }
        catch (Exception e) { hash = Long.toHexString(raw.length); }
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(raw), 1 << 16))) {
            byte[] magic = new byte[4];
            in.readFully(magic);
            if (magic[0] != 'M' || magic[1] != 'C' || magic[2] != 'M' || magic[3] != 'I') throw new IOException("not MCMI");
            int ver = in.readInt();
            if (ver != 1) throw new IOException("MCMI version " + ver);
            int np = in.readInt();
            if (np < 1 || np > MAX_PALETTE) throw new IOException("bad palette size " + np);
            String[] pal = new String[np];
            for (int i = 0; i < np; i++) {
                String s = in.readUTF();
                pal[i] = STATE.matcher(s).matches() && !BANNED.contains(s.contains("[") ? s.substring(0, s.indexOf('[')) : s) ? s : null;
            }
            int n = in.readInt();
            if (n < 1 || n > MAX_BLOCKS) throw new IOException("bad block count " + n);
            short[] xs = new short[n], ys = new short[n], zs = new short[n];
            int[] ps = new int[n];
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (int i = 0; i < n; i++) {
                xs[i] = in.readShort(); ys[i] = in.readShort(); zs[i] = in.readShort(); ps[i] = in.readInt();
                if (Math.abs(xs[i]) > MAX_HALF || Math.abs(zs[i]) > MAX_HALF || Math.abs(ys[i]) > 400) throw new IOException("block out of range");
                if (ps[i] < 0 || ps[i] >= np) throw new IOException("bad palette index");
                minX = Math.min(minX, xs[i]); maxX = Math.max(maxX, xs[i]);
                minY = Math.min(minY, ys[i]); maxY = Math.max(maxY, ys[i]);
                minZ = Math.min(minZ, zs[i]); maxZ = Math.max(maxZ, zs[i]);
            }
            Course c = new Course();
            c.palette = pal;
            c.hash = hash;
            c.minX = minX; c.minY = minY; c.minZ = minZ;
            c.sx = maxX - minX + 1; c.sy = maxY - minY + 1; c.sz = maxZ - minZ + 1;
            c.maxY = maxY;
            c.grid = new short[c.sx * c.sy * c.sz];
            c.colMin = new int[c.sx * c.sz];
            java.util.Arrays.fill(c.colMin, Integer.MAX_VALUE);
            List<int[]> plates = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                if (pal[ps[i]] == null) continue;
                int ix = xs[i] - minX, iy = ys[i] - minY, iz = zs[i] - minZ;
                c.grid[(iy * c.sz + iz) * c.sx + ix] = (short) (ps[i] + 1);
                int ci = iz * c.sx + ix;
                if (ys[i] < c.colMin[ci]) c.colMin[ci] = ys[i];
                if (pal[ps[i]].startsWith("minecraft:light_weighted_pressure_plate")) plates.add(new int[]{xs[i], ys[i], zs[i]});
            }
            if (plates.size() < 2) throw new IOException("no start/finish plates");
            plates.sort(Comparator.comparingInt((int[] p) -> p[1]).thenComparingInt(p -> p[0]).thenComparingInt(p -> p[2]));
            c.start = plates.get(0);
            int top = plates.get(plates.size() - 1)[1];
            for (int i = 1; i < plates.size(); i++) {
                int[] p = plates.get(i);
                if (p[1] == top) c.finish.add(p); else c.checkpoints.add(p);
            }
            c.segFloor = segmentFloors(c);
            return c;
        }
    }

    // =========================================================================================== route analysis

    /** Blocks a player walks through (not stood on): the start/checkpoint plates, snow layers, signs, light, ladders. */
    private static final Set<String> PASSABLE = Set.of("minecraft:light", "minecraft:light_weighted_pressure_plate",
            "minecraft:snow", "minecraft:spruce_wall_sign", "minecraft:sea_pickle", "minecraft:ladder");

    /**
     * Owner 2026-12-07 ("landing on the second log says you fell"): the fall check is route-aware. For every segment
     * between two consecutive plates this finds the path from one plate to the next whose lowest point is as high as
     * possible (bottleneck search over standable positions: walk/jump up to 4 blocks across, 1 up, and drops of up to
     * 3 or 5 blocks; ladders climb) and keeps the lower of the two results: that is how far below its plate a segment
     * legitimately goes (segment 0 dips 5-6 blocks into the trough below the start). A player is only "fallen" when
     * clearly below that floor ({@code fall-margin}). Segments the search cannot finish fall back to plate y - 2.
     */
    static int[] segmentFloors(Course c) {
        List<int[]> seq = new ArrayList<>();
        seq.add(c.start);
        seq.addAll(c.checkpoints);
        if (!c.finish.isEmpty()) seq.add(c.finish.get(0));
        boolean[] pass = new boolean[c.palette.length + 1], lad = new boolean[c.palette.length + 1];
        pass[0] = true;
        for (int i = 0; i < c.palette.length; i++) {
            String s = c.palette[i];
            if (s == null) { pass[i + 1] = true; continue; }
            String n = s.contains("[") ? s.substring(0, s.indexOf('[')) : s;
            pass[i + 1] = PASSABLE.contains(n);
            lad[i + 1] = n.equals("minecraft:ladder");
        }
        int[] floors = new int[Math.max(1, seq.size() - 1)];
        int[] best = new int[c.sx * c.sy * c.sz];
        for (int s = 0; s + 1 < seq.size(); s++) {
            int f = Integer.MAX_VALUE;
            for (int d : new int[]{3, 5}) {
                Integer b = bottleneck(c, pass, lad, best, seq.get(s), seq.get(s + 1), d);
                if (b != null) f = Math.min(f, b);
            }
            floors[s] = f == Integer.MAX_VALUE ? seq.get(s)[1] - 2 : Math.min(f, seq.get(s)[1]);
        }
        if (seq.size() < 2) floors[0] = c.start[1] - 2;
        return floors;
    }

    private static Integer bottleneck(Course c, boolean[] pass, boolean[] lad, int[] best, int[] from, int[] to, int maxDrop) {
        java.util.Arrays.fill(best, Integer.MIN_VALUE);
        java.util.PriorityQueue<long[]> pq = new java.util.PriorityQueue<>((p, q) -> Long.compare(q[0], p[0]));
        int si = idx(c, from[0], from[1], from[2]);
        if (si < 0) return null;
        best[si] = from[1];
        pq.add(new long[]{from[1], from[0], from[1], from[2]});
        while (!pq.isEmpty()) {
            long[] e = pq.poll();
            int v = (int) e[0], x0 = (int) e[1], y0 = (int) e[2], z0 = (int) e[3];
            if (best[idx(c, x0, y0, z0)] > v) continue;
            if (x0 == to[0] && y0 == to[1] && z0 == to[2]) return v;
            boolean onLadder = isLadder(c, lad, x0, y0, z0);
            for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
                if (dx * dx + dz * dz > 17) continue;
                int up = (dx != 0 || dz != 0) ? 1 : (onLadder ? 1 : 0);
                for (int dy = -maxDrop; dy <= up; dy++) {
                    if (dx == 0 && dz == 0 && dy == 0) continue;
                    int x = x0 + dx, y = y0 + dy, z = z0 + dz;
                    if (!standable(c, pass, lad, x, y, z)) continue;
                    int nv = Math.min(v, y), ni = idx(c, x, y, z);
                    if (nv > best[ni]) { best[ni] = nv; pq.add(new long[]{nv, x, y, z}); }
                }
            }
        }
        return null;
    }

    private static int idx(Course c, int x, int y, int z) {
        int ix = x - c.minX, iy = y - c.minY, iz = z - c.minZ;
        if (ix < 0 || iy < 0 || iz < 0 || ix >= c.sx || iy >= c.sy || iz >= c.sz) return -1;
        return (iy * c.sz + iz) * c.sx + ix;
    }

    private static boolean solidAt(Course c, boolean[] pass, int x, int y, int z) { return !pass[c.id(x, y, z)]; }

    private static boolean isLadder(Course c, boolean[] lad, int x, int y, int z) { return lad[c.id(x, y, z)]; }

    private static boolean standable(Course c, boolean[] pass, boolean[] lad, int x, int y, int z) {
        if (idx(c, x, y, z) < 0 || idx(c, x, y + 1, z) < 0) return false;
        if (solidAt(c, pass, x, y, z) || solidAt(c, pass, x, y + 1, z)) return false;
        return solidAt(c, pass, x, y - 1, z) || isLadder(c, lad, x, y, z) || isLadder(c, lad, x, y - 1, z);
    }

    // =========================================================================================== paste

    /** Poll until the hub is built, then paste if needed (or always with {@code force}) and spawn the displays. */
    private void waitForHub(boolean pasteIfNeeded, boolean force) {
        tasks.add(new org.bukkit.scheduler.BukkitRunnable() {
            int tries = 0;
            @Override public void run() {
                HubManager hub = x.hubOrNull();
                if (hub == null) {
                    cancel();
                    x.plugin.getLogger().warning("[lobby] parkour: no MCC hub, nothing pasted, displays and hub margin restore skipped");
                    return;
                }
                if (++tries > 60 * 30) {
                    cancel();
                    x.plugin.getLogger().warning("[lobby] parkour: gave up waiting for the hub after an hour (ready " + hub.isReady()
                            + ", building " + hub.isBuilding() + "); nothing pasted, displays and hub margin restore skipped");
                    return;
                }
                if (!hub.isReady() || hub.isBuilding()) {
                    if (tries == 1) x.plugin.getLogger().info("[lobby] parkour: waiting for the hub (ready " + hub.isReady()
                            + ", building " + hub.isBuilding() + ")...");
                    return;
                }
                cancel();
                World w = hub.world();
                try {
                    if (pasteIfNeeded && (force || needsPaste(w))) paste(w);
                    else {
                        x.plugin.getLogger().info("[lobby] parkour: hub ready, " + (pasteIfNeeded ? "tower already in place" : "paste-on-startup off")
                                + ", no paste needed");
                        afterPaste(w);
                    }
                } catch (Throwable t) {
                    x.plugin.getLogger().log(Level.WARNING, "[lobby] parkour: startup paste/restore failed", t);
                }
            }
        }.runTaskTimer(x.plugin, 20L, 40L));
    }

    private File stateFile() { return new File(new File(x.plugin.getDataFolder(), "lobby-parkour"), "pasted.yml"); }

    private String stamp() { return course.hash + "@" + ox + "," + oy + "," + oz; }

    /** The origin of the previous paste of this same file (pasted.yml), if it differs from the current one. */
    private int[] previousOrigin(Course c) {
        String st = YamlConfiguration.loadConfiguration(stateFile()).getString("pasted");
        if (st == null || !st.startsWith(c.hash + "@")) return null;
        String[] p = st.substring(st.indexOf('@') + 1).split(",");
        if (p.length != 3) return null;
        try {
            int[] o = {Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim())};
            if (o[0] == ox && o[1] == oy && o[2] == oz) return null;
            if (Math.abs(o[0] - ox) > 64 || Math.abs(o[2] - oz) > 64 || Math.abs(o[1] - oy) > 64) return null;   // sanity
            return o;
        } catch (NumberFormatException e) { return null; }
    }

    private boolean needsPaste(World w) {
        YamlConfiguration st = YamlConfiguration.loadConfiguration(stateFile());
        if (!stamp().equals(st.getString("pasted"))) return true;
        int[] s = course.start;
        return w.getBlockAt(ox + s[0], oy + s[1], oz + s[2]).getType() != Material.LIGHT_WEIGHTED_PRESSURE_PLATE;
    }

    private void paste(World w) {
        if (pasting || course == null) {
            x.plugin.getLogger().info("[lobby] parkour: paste skipped (" + (pasting ? "a paste is already running" : "course not loaded") + ")");
            return;
        }
        pasting = true;
        removeDisplays();
        final Course c = course;
        final BlockData[] data = new BlockData[c.palette.length + 1];
        for (int i = 0; i < c.palette.length; i++) {
            if (c.palette[i] == null) continue;
            try { data[i + 1] = Bukkit.createBlockData(c.palette[i]); }
            catch (Throwable t) { x.plugin.getLogger().warning("[lobby] parkour: unknown block state " + c.palette[i] + " (left out)"); }
        }
        final BlockData air = Material.AIR.createBlockData();
        final int m = clearMargin;
        // columns within the margin of a tower column (outside the tower itself)
        final boolean[] margin = new boolean[(c.sx + 2 * m) * (c.sz + 2 * m)];
        final int msx = c.sx + 2 * m;
        for (int iz = 0; iz < c.sz; iz++) for (int ix = 0; ix < c.sx; ix++) {
            if (c.colMin[iz * c.sx + ix] == Integer.MAX_VALUE) continue;
            for (int dz = -m; dz <= m; dz++) for (int dx = -m; dx <= m; dx++) {
                if (dx * dx + dz * dz > m * m) continue;
                margin[(iz + m + dz) * msx + (ix + m + dx)] = true;
            }
        }
        // Owner 2026-12-07 ("level it"): when the same tower was pasted before at another origin, every block of that
        // old copy from clear-from-y up that the new copy does not overwrite is cleared too, so moving the origin
        // leaves no floating leftovers. (Old blocks below clear-from-y stay: with the same x/z they are hidden under
        // the new base and read as its foundation down to the sea bed.)
        final int[] prev = previousOrigin(c);
        int bx1 = ox + c.minX - m, bx2 = ox + c.minX + c.sx - 1 + m;
        int bz1 = oz + c.minZ - m, bz2 = oz + c.minZ + c.sz - 1 + m;
        int by1 = oy + c.minY, by2 = oy + c.maxY;
        if (prev != null) {
            bx1 = Math.min(bx1, prev[0] + c.minX); bx2 = Math.max(bx2, prev[0] + c.minX + c.sx - 1);
            bz1 = Math.min(bz1, prev[2] + c.minZ); bz2 = Math.max(bz2, prev[2] + c.minZ + c.sz - 1);
            by1 = Math.min(by1, prev[1] + c.minY); by2 = Math.max(by2, prev[1] + c.maxY);
            x.plugin.getLogger().info("[lobby] parkour: moving from " + prev[0] + "," + prev[1] + "," + prev[2] + " - the old copy is cleared");
        }
        final int x1 = bx1, x2 = bx2, z1 = bz1, z2 = bz2;
        final int y1 = Math.max(w.getMinHeight(), by1), y2 = Math.min(w.getMaxHeight() - 1, by2);
        McmBuild.BlockSource src = (wx, wy, wz) -> {
            int lx = wx - ox, ly = wy - oy, lz = wz - oz;
            int id = c.id(lx, ly, lz);
            if (id > 0) return data[id];
            if (wy < clearFromY) return null;
            if (prev != null && c.id(wx - prev[0], wy - prev[1], wz - prev[2]) > 0)
                return w.getBlockAt(wx, wy, wz).getType().isAir() ? null : air;
            int cm = c.colMin(lx, lz);
            if (cm != Integer.MAX_VALUE) return ly >= cm ? (w.getBlockAt(wx, wy, wz).getType().isAir() ? null : air) : null;
            int mi = (lz - c.minZ + m) * msx + (lx - c.minX + m);
            if (mi < 0 || mi >= margin.length || !margin[mi]) return null;
            Material cur = w.getBlockAt(wx, wy, wz).getType();
            if (cur.isAir() || TERRAIN.matcher(cur.name()).matches()) return null;
            return air;
        };
        queue = new McmBuild.BuildQueue(x.plugin, 30_000);
        // chunk by chunk so every chunk is loaded once
        int chunks = 0;
        for (int cx = Math.floorDiv(x1, 16); cx <= Math.floorDiv(x2, 16); cx++)
            for (int cz = Math.floorDiv(z1, 16); cz <= Math.floorDiv(z2, 16); cz++) {
                int a1 = Math.max(x1, cx * 16), a2 = Math.min(x2, cx * 16 + 15);
                int b1 = Math.max(z1, cz * 16), b2 = Math.min(z2, cz * 16 + 15);
                queue.region(w, a1, y1, b1, a2, y2, b2, src, false);
                chunks++;
            }
        x.plugin.getLogger().info("[lobby] parkour: pasting '" + name + "' at " + ox + "," + oy + "," + oz + " (" + chunks + " chunk columns)...");
        final long t0 = System.currentTimeMillis();
        queue.then(() -> {
            pasting = false;
            YamlConfiguration st = YamlConfiguration.loadConfiguration(stateFile());   // keeps "restored"
            st.set("pasted", stamp());
            st.set("when", new java.util.Date().toString());
            try { stateFile().getParentFile().mkdirs(); st.save(stateFile()); }
            catch (IOException e) { x.plugin.getLogger().warning("[lobby] parkour: could not write pasted.yml: " + e); }
            x.plugin.getLogger().info("[lobby] parkour pasted (" + queue.placed() + " blocks changed, "
                    + (System.currentTimeMillis() - t0) / 1000 + " s).");
            afterPaste(w);
        });
        queue.start();
    }

    /**
     * Owner 2026-12-07 cohesion pass: the first re-paste's clear-margin ring removed 184 hub blocks around the tower
     * (promenade smooth sandstone and stairs, a pier's planks, a rainbow arch's terracotta, grass and flowers, a lantern).
     * {@code lobby.parkour.restore-file} holds those blocks as they were before (absolute world coordinates, from the
     * pre-paste snapshot); each is put back once, only where the spot is still air. Stamp: {@code restored} in pasted.yml.
     */
    private void restoreMargin(World w) {
        // no explicit fallback here: getString(path, def) ignores the addDefault value, so a lobby.yml written before
        // this key existed read as "" and the restore was skipped silently (2026-12-07 15:15 start)
        String file = x.cfg.getString("lobby.parkour.restore-file");
        if (file == null || file.isBlank()) {
            x.plugin.getLogger().info("[lobby] parkour: no restore-file set (lobby.yml lobby.parkour.restore-file), hub margin restore skipped");
            return;
        }
        if (file.contains("..")) {
            x.plugin.getLogger().warning("[lobby] parkour: restore-file '" + file + "' rejected (contains '..'), hub margin restore skipped");
            return;
        }
        File f = new File(x.plugin.getDataFolder(), file);
        if (!f.isFile()) {
            x.plugin.getLogger().warning("[lobby] parkour: restore-file missing: " + f.getPath() + " (hub margin restore skipped)");
            return;
        }
        try {
            LobbyBuilds.Grid g = LobbyBuilds.read(f);
            YamlConfiguration st = YamlConfiguration.loadConfiguration(stateFile());
            if (g.hash.equals(st.getString("restored"))) {
                x.plugin.getLogger().info("[lobby] parkour: hub margin already restored from " + f.getName() + " (" + g.hash + " in pasted.yml), skipped");
                return;
            }
            int put = 0, kept = 0;
            for (int iy = 0; iy < g.sy; iy++) for (int iz = 0; iz < g.sz; iz++) for (int ix = 0; ix < g.sx; ix++) {
                int id = g.cells[(iy * g.sz + iz) * g.sx + ix];
                if (id <= 0) continue;
                int wx = g.minX + ix, wy = g.minY + iy, wz = g.minZ + iz;
                if (wy < w.getMinHeight() || wy >= w.getMaxHeight()) continue;
                org.bukkit.block.Block b = w.getBlockAt(wx, wy, wz);
                if (!b.getType().isAir()) { kept++; continue; }
                try { b.setBlockData(Bukkit.createBlockData(g.palette[id - 1]), false); put++; }
                catch (IllegalArgumentException ex) { kept++; }
            }
            st.set("restored", g.hash);
            stateFile().getParentFile().mkdirs();
            st.save(stateFile());
            x.plugin.getLogger().info("[lobby] parkour: restored " + put + " hub blocks around the tower from " + f.getName()
                    + (kept > 0 ? " (" + kept + " spots no longer empty, left as they are)" : ""));
        } catch (Throwable t) {
            x.plugin.getLogger().log(java.util.logging.Level.WARNING, "[lobby] parkour: could not apply " + f.getName(), t);
        }
    }

    private void afterPaste(World w) {
        restoreMargin(w);
        int[] s = course.start;
        w.addPluginChunkTicket(Math.floorDiv(ox + s[0], 16), Math.floorDiv(oz + s[2], 16), x.plugin);
        w.addPluginChunkTicket(Math.floorDiv((int) Math.floor(ox + s[0] + boardOff[0]), 16), Math.floorDiv((int) Math.floor(oz + s[2] + boardOff[2]), 16), x.plugin);
        spawnDisplays(w);
    }

    // =========================================================================================== displays

    private void removeDisplays() {
        for (Entity e : displays) if (e != null && e.isValid()) e.remove();
        displays.clear();
        board = null;
        World w = world();
        if (w != null) for (Entity e : w.getEntities()) if (e.getScoreboardTags().contains(TAG)) e.remove();
    }

    private TextDisplay text(World w, double wx, double wy, double wz, String legacy, float scale) {
        TextDisplay td = w.spawn(new Location(w, wx, wy, wz), TextDisplay.class, d -> {
            d.setPersistent(false);
            d.addScoreboardTag(TAG);
            d.setBillboard(Display.Billboard.VERTICAL);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(150, 10, 14, 34));
            d.setViewRange(3.0f);
            d.setLineWidth(320);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale, scale, scale), new AxisAngle4f()));
            d.text(McmFx.text(legacy));
        });
        displays.add(td);
        return td;
    }

    private void spawnDisplays(World w) {
        removeDisplays();
        if (course == null) return;
        int[] s = course.start;
        double bx = ox + s[0], by = oy + s[1], bz = oz + s[2];
        text(w, bx + titleOff[0], by + titleOff[1], bz + titleOff[2],
                "§f§l❄ " + name.toUpperCase() + " ❄\n§eStep on the plate to start!\n§7" + course.checkpoints.size()
                        + " checkpoints · §f/lobby parkour\n§8" + credit, 1.25f);
        board = text(w, bx + boardOff[0], by + boardOff[1], bz + boardOff[2], boardText(), 1.1f);
    }

    private void refreshBoard() {
        if (board != null && board.isValid()) board.text(McmFx.text(boardText()));
    }

    private String boardText() {
        List<Map.Entry<UUID, long[]>> top = topTimes();
        StringBuilder sb = new StringBuilder("§6§l★ BEST TIMES ★");
        if (top.isEmpty()) sb.append("\n§7No times yet - be the first!");
        for (int i = 0; i < top.size() && i < boardSize; i++) {
            Map.Entry<UUID, long[]> e = top.get(i);
            String col = i == 0 ? "§6" : i == 1 ? "§f" : i == 2 ? "§c" : "§7";
            sb.append("\n").append(col).append(i + 1).append(". §f").append(names.getOrDefault(e.getKey(), "?"))
                    .append(" §7- §a").append(fmt(e.getValue()[0]));
        }
        return sb.toString();
    }

    private List<Map.Entry<UUID, long[]>> topTimes() {
        List<Map.Entry<UUID, long[]>> l = new ArrayList<>(best.entrySet());
        l.sort(Comparator.comparingLong(e -> e.getValue()[0]));
        return l;
    }

    static String fmt(long ms) {
        long m = ms / 60000, s = (ms / 1000) % 60, r = ms % 1000;
        return m > 0 ? String.format("%d:%02d.%03d", m, s, r) : String.format("%d.%03d", s, r);
    }

    // =========================================================================================== times

    private void loadTimes() {
        best.clear(); names.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(timesFile);
        var sec = y.getConfigurationSection("players");
        if (sec == null) return;
        for (String k : sec.getKeys(false)) {
            try {
                UUID id = UUID.fromString(k);
                long ms = sec.getLong(k + ".ms", -1);
                if (ms > 0) { best.put(id, new long[]{ms}); names.put(id, sec.getString(k + ".name", "?")); }
            } catch (IllegalArgumentException ignored) {}
        }
    }

    private void saveTimes() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, long[]> e : best.entrySet()) {
            y.set("players." + e.getKey() + ".name", names.getOrDefault(e.getKey(), "?"));
            y.set("players." + e.getKey() + ".ms", e.getValue()[0]);
        }
        try { timesFile.getParentFile().mkdirs(); y.save(timesFile); }
        catch (IOException e) { x.plugin.getLogger().warning("[lobby] parkour: could not save times: " + e); }
    }

    // =========================================================================================== run logic

    private Location plateLoc(int[] p, float yaw) {
        return new Location(world(), ox + p[0] + 0.5, oy + p[1] + 0.05, oz + p[2] + 0.5, yaw, 0f);
    }

    /**
     * Where /lobby parkour, the finish and a fall before the first checkpoint put the player: the source map's own
     * world spawn (2 blocks behind the start plate, facing over the plate, the ladder top and the lantern of the first
     * jump), rotated with the tower: plate + (-2, 0, 0), yaw -90 (facing +x).
     */
    private Location startSpawn() {
        int[] s = course.start;
        return new Location(world(), ox + s[0] + 0.5 + spawnOff[0], oy + s[1] + spawnOff[1], oz + s[2] + 0.5 + spawnOff[2], spawnYaw, 0f);
    }

    /** True while the player is on a parkour run (LobbyFlight keeps the elytra and fireworks away meanwhile). */
    boolean inRun(Player p) { return p != null && runs.containsKey(p.getUniqueId()); }

    /** Owner 2026-12-07: no flying the parkour. Take the lobby elytra and fireworks and stop any glide. */
    private void takeFlightKit(Player p) {
        if (x.flight != null) x.flight.strip(p);
        if (p.isGliding()) p.setGliding(false);
    }

    /** The run is over: LobbyFlight hands the kit back (next tick, if the player is still eligible). */
    private void giveFlightKitBack(Player p) {
        if (x.flight == null) return;
        Bukkit.getScheduler().runTask(x.plugin, () -> { if (!inRun(p)) x.flight.check(p); });
    }

    private boolean canPlay(Player p) {
        GameMode gm = p.getGameMode();
        return (gm == GameMode.ADVENTURE || gm == GameMode.SURVIVAL) && x.inLobbyPhase();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location to = e.getTo(), from = e.getFrom();
        if (to == null || !ready()) return;
        if (to.getBlockX() == from.getBlockX() && to.getBlockY() == from.getBlockY() && to.getBlockZ() == from.getBlockZ()) return;
        World w = world();
        if (to.getWorld() != w) return;
        int lx = to.getBlockX() - ox, ly = to.getBlockY() - oy, lz = to.getBlockZ() - oz;
        Course c = course;
        if (Math.abs(lx) > c.sx + 2 || Math.abs(lz) > c.sz + 2) return;
        Player p = e.getPlayer();
        if (!canPlay(p)) return;
        if (eq(c.start, lx, ly, lz)) { startRun(p, to.getYaw()); return; }
        Run r = runs.get(p.getUniqueId());
        for (int i = 0; i < c.checkpoints.size(); i++) {
            if (!eq(c.checkpoints.get(i), lx, ly, lz)) continue;
            if (r == null) { startPractice(p, i, to.getYaw()); return; }
            if (i > r.cp) reachCheckpoint(p, r, i, to.getYaw());
            return;
        }
        if (r == null) return;
        for (int[] f : c.finish) if (eq(f, lx, ly, lz)) { finish(p, r); return; }
    }

    private static boolean eq(int[] a, int lx, int ly, int lz) { return a[0] == lx && a[1] == ly && a[2] == lz; }

    private void startRun(Player p, float yaw) {
        Run r = runs.get(p.getUniqueId());
        boolean restart = r != null;
        r = new Run();
        r.startMs = System.currentTimeMillis();
        r.cpYaw = yaw;
        runs.put(p.getUniqueId(), r);
        takeFlightKit(p);
        giveItem(p);
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.6f);
        McmFx.actionBar(p, "§a" + (restart ? "Timer restarted" : "Parkour started") + "! §7Reach the top of the tower.");
        if (!restart) p.sendMessage("§e[▶] §fGo! §7Right-click the §bHeart§7 to go back to your checkpoint, sneak + right-click to leave. §f/lobby parkour reset§7 restarts.");
    }

    /** Stepped on a checkpoint plate without a run (e.g. landed there): untimed practice run from that checkpoint. */
    private void startPractice(Player p, int i, float yaw) {
        Run r = new Run();
        r.startMs = System.currentTimeMillis();
        r.cp = i;
        r.cpYaw = yaw;
        r.practice = true;
        runs.put(p.getUniqueId(), r);
        takeFlightKit(p);
        giveItem(p);
        p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_DIAMOND, 1f, 1f);
        p.sendMessage("§e[▶] §7Practice from checkpoint " + (i + 1) + " (untimed, no flying). Sneak + right-click the §bHeart§7 or §f/lobby parkour leave§7 to stop; the start plate is at the bottom of the tower.");
    }

    private void reachCheckpoint(Player p, Run r, int i, float yaw) {
        r.cp = i;
        r.cpYaw = yaw;
        long t = System.currentTimeMillis() - r.startMs;
        p.playSound(p.getLocation(), Sound.ITEM_ARMOR_EQUIP_DIAMOND, 1f, 1f);
        McmFx.title(p, "", "§aCheckpoint " + (i + 1) + "/" + course.checkpoints.size() + (r.practice ? "" : " §7" + fmt(t)), 0, 25, 8);
    }

    private void finish(Player p, Run r) {
        long ms = System.currentTimeMillis() - r.startMs;
        runs.remove(p.getUniqueId());
        stripItem(p);
        giveFlightKitBack(p);
        UUID id = p.getUniqueId();
        if (r.practice) {
            McmFx.title(p, "§aTop reached!", "§7Practice run - step on the start plate for a timed run", 5, 50, 15);
            p.playSound(p.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1f, 1f);
            return;
        }
        long[] prev = best.get(id);
        List<Map.Entry<UUID, long[]>> before = topTimes();
        long record = before.isEmpty() ? Long.MAX_VALUE : before.get(0).getValue()[0];
        boolean pb = prev == null || ms < prev[0];
        names.put(id, p.getName());
        if (pb) { best.put(id, new long[]{ms}); saveTimes(); refreshBoard(); }
        // the source map's own finish: rainbow "Congratulations!" title and firework twinkles
        McmFx.title(p, "§5C§5o§9n§9g§3r§ba§2t§au§el§ga§6t§4i§4o§cn§cs§d!", "§f" + fmt(ms) + (pb ? " §a(personal best!)" : " §7(best " + fmt(prev[0]) + ")"), 5, 60, 15);
        for (int k = 0; k < 3; k++) {
            final int kk = k;
            Bukkit.getScheduler().runTaskLater(x.plugin, () -> p.playSound(p.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_TWINKLE, 1f, 1f + kk * 0.1f), k * 6L);
        }
        if (pb && ms < record) {
            Bukkit.broadcast(McmFx.text("§e[▶] §6§l" + p.getName() + " §eset a new " + name + " record: §a" + fmt(ms) + "§e!"));
        } else {
            p.sendMessage("§e[▶] §fFinished in §a" + fmt(ms) + (pb ? " §e(new personal best)" : "") + "§f. Rank §e#" + rankOf(id) + "§f.");
        }
        if (tpAfterFinish) {
            Bukkit.getScheduler().runTaskLater(x.plugin, () -> {
                if (!p.isOnline() || p.getWorld() != world() || p.isGliding() || runs.containsKey(id)) return;
                if (course == null || dist(p.getLocation()) > radius + 5) return;
                p.setFallDistance(0f);
                p.teleport(startSpawn());
            }, 60L);
        }
    }

    private int rankOf(UUID id) {
        List<Map.Entry<UUID, long[]>> l = topTimes();
        for (int i = 0; i < l.size(); i++) if (l.get(i).getKey().equals(id)) return i + 1;
        return l.size() + 1;
    }

    private void toCheckpoint(Player p, Run r, String why) {
        if (course == null) return;
        Location l = r.cp < 0 ? startSpawn() : plateLoc(course.checkpoints.get(r.cp), r.cpYaw);
        p.setFallDistance(0f);
        p.setVelocity(new Vector());
        p.teleport(l);
        p.playSound(l, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.2f);
        if (why != null) McmFx.actionBar(p, why);
    }

    private void leave(Player p, String msg) {
        if (runs.remove(p.getUniqueId()) != null) {
            if (msg != null) p.sendMessage(msg);
            giveFlightKitBack(p);
        }
        stripItem(p);
    }

    private double dist(Location l) {
        return Math.hypot(l.getX() - (ox + 0.5), l.getZ() - (oz + 0.5));
    }

    private void tick() {
        if (runs.isEmpty() || course == null) return;
        World w = world();
        for (UUID id : new ArrayList<>(runs.keySet())) {
            Player p = Bukkit.getPlayer(id);
            Run r = runs.get(id);
            if (p == null || r == null) { runs.remove(id); continue; }
            if (p.getWorld() != w || !canPlay(p)) { leave(p, null); continue; }
            Location l = p.getLocation();
            double d = dist(l);
            long t = System.currentTimeMillis() - r.startMs;
            McmFx.actionBar(p, "§f❄ " + fmt(t).replaceAll("\\.\\d+$", "") + " §8| §7Checkpoint §f" + (r.cp + 1) + "/" + course.checkpoints.size());
            if (d > radius + leaveDistance + (p.isGliding() || p.isFlying() ? 60 : 0)) {
                leave(p, "§e[▶] §7You left the parkour - run cancelled.");
                continue;
            }
            if (p.isGliding() || p.isFlying() || p.isInsideVehicle()) continue;
            int[] fl = course.segFloor;
            int seg = Math.max(0, Math.min(fl.length - 1, r.cp + 1));   // segment from the last plate reached to the next
            boolean below = l.getY() < oy + fl[seg] - fallMargin;
            boolean outside = d > radius && l.getY() < oy + course.start[1] + 2 && p.isOnGround();
            if (!below && !outside) continue;
            if (r.cp < 0 && outside && !below) { leave(p, null); continue; }   // walked off the start: no run
            toCheckpoint(p, r, "§cFell! §7Back to " + (r.cp < 0 ? "the start" : "checkpoint " + (r.cp + 1)) + ".");
        }
    }

    // =========================================================================================== item

    private ItemStack item() {
        ItemStack it = new ItemStack(Material.HEART_OF_THE_SEA);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName("§b§lBack to Checkpoint §7(right-click)");
        m.setLore(List.of("§7Sneak + right-click: leave the parkour", "§7/lobby parkour reset: restart"));
        m.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        m.getPersistentDataContainer().set(itemKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    /** owner 2026-12-11: a separate Leave Parkour button (slot 7, next to the Heart). */
    private ItemStack leaveItem() {
        ItemStack it = new ItemStack(Material.RED_BED);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName("§c§lLeave Parkour §7(right-click)");
        m.setLore(List.of("§7Stops your run and takes you back to spawn"));
        m.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        m.getPersistentDataContainer().set(itemKey, PersistentDataType.BYTE, (byte) 2);
        it.setItemMeta(m);
        return it;
    }

    private boolean isLeaveItem(ItemStack it) {
        if (it == null || it.getType() != Material.RED_BED || !it.hasItemMeta()) return false;
        Byte b = it.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.BYTE);
        return b != null && b == 2;
    }

    private boolean isItem(ItemStack it) {
        if (it == null || it.getType() != Material.HEART_OF_THE_SEA || !it.hasItemMeta()) return false;
        Byte b = it.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.BYTE);
        return b != null && b == 1;
    }

    private void giveItem(Player p) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) if (isItem(inv.getItem(i))) return;
        ItemStack at = inv.getItem(8);
        int slot = at == null || at.getType().isAir() ? 8 : inv.firstEmpty();
        if (slot >= 0) inv.setItem(slot, item());
        for (int i = 0; i < inv.getSize(); i++) if (isLeaveItem(inv.getItem(i))) return;
        ItemStack at7 = inv.getItem(7);
        int s7 = at7 == null || at7.getType().isAir() ? 7 : inv.firstEmpty();
        if (s7 >= 0) inv.setItem(s7, leaveItem());
    }

    private void stripItem(Player p) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) if (isItem(inv.getItem(i)) || isLeaveItem(inv.getItem(i))) inv.setItem(i, null);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        boolean lv = isLeaveItem(e.getItem());
        if (!lv && !isItem(e.getItem())) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (lv) {
            boolean was = runs.containsKey(p.getUniqueId());
            leave(p, was ? "§e[▶] §7You left the parkour." : null);
            if (was) { p.setFallDistance(0f); p.setVelocity(new Vector()); p.teleport(p.getWorld().getSpawnLocation()); }
            return;
        }
        Run r = runs.get(p.getUniqueId());
        if (r == null) { stripItem(p); return; }
        if (p.isSneaking()) leave(p, "§e[▶] §7You left the parkour.");
        else toCheckpoint(p, r, "§7Back to " + (r.cp < 0 ? "the start" : "checkpoint " + (r.cp + 1)) + ".");
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent e) {
        if (isItem(e.getItemDrop().getItemStack()) || isLeaveItem(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) { leave(e.getPlayer(), null); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) { leave(e.getPlayer(), null); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) { stripItem(e.getPlayer()); }

    // =========================================================================================== commands

    /** /lobby parkour [reset|checkpoint|leave|top|tp] (also /hub parkour, /l parkour, /spawn parkour, /parkour); ops: paste, reload. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        String[] a = e.getMessage().trim().split("\\s+");
        if (a.length == 0) return;
        String c0 = a[0].toLowerCase();
        int i;
        if (c0.equals("/parkour") || c0.equals("/minecraftmondaycore:parkour")) i = 1;
        else if ((c0.equals("/lobby") || c0.equals("/hub") || c0.equals("/l") || c0.equals("/spawn")) && a.length > 1 && a[1].equalsIgnoreCase("parkour")) i = 2;
        else return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        String sub = a.length > i ? a[i].toLowerCase() : "";
        if (sub.equals("reload") && p.isOp()) { p.sendMessage("§e[▶] §7Reloading lobby.yml..."); x.reload(); return; }
        if (!enabled || course == null) { p.sendMessage("§e[▶] §7The lobby parkour is not available right now."); return; }
        switch (sub) {
            case "paste" -> {
                if (!p.isOp()) { p.sendMessage("§cOps only."); return; }
                World w = world();
                if (w == null || pasting) { p.sendMessage("§cHub not ready or already pasting."); return; }
                p.sendMessage("§e[▶] §7Pasting the tower (see console for progress)...");
                paste(w);
            }
            case "top", "times", "leaderboard" -> {
                p.sendMessage(McmFx.text(boardText()));
                Integer rank = best.containsKey(p.getUniqueId()) ? rankOf(p.getUniqueId()) : null;
                if (rank != null) p.sendMessage("§7Your best: §a" + fmt(best.get(p.getUniqueId())[0]) + " §7(#" + rank + ")");
            }
            case "leave", "quit", "stop" -> leave(p, "§e[▶] §7You left the parkour.");
            case "checkpoint", "cp", "back" -> {
                Run r = runs.get(p.getUniqueId());
                if (r == null) p.sendMessage("§e[▶] §7You are not on a run. §f/lobby parkour§7 takes you to the start.");
                else toCheckpoint(p, r, null);
            }
            default -> {   // "", reset, restart, start, tp
                if (!canPlay(p) || p.getWorld() != world()) { p.sendMessage("§e[▶] §7Only in the lobby between games."); return; }
                leave(p, null);
                p.setFallDistance(0f);
                p.teleport(startSpawn());
                p.sendMessage("§e[▶] §fStep on the plate to start the timer.");
            }
        }
    }
}
