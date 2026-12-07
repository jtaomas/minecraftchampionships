package com.mcm.lobby;

import com.mcm.api.McmBuild;
import com.mcm.api.McmFx;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Lobby builds (owner 2026-12-07: "make the lobby bigger and more fun to fly around - import a bunch of existing
 * builds that look really good"). A generic paster for imported third-party builds around the MCC hub, driven by the
 * list {@code lobby.builds.list} in {@code lobby.yml}. Every entry names an MCMI file in
 * {@code plugins/MinecraftMondayCore/lobby-builds/} (baked offline from the downloaded world: command blocks, redstone
 * logic, spawners, barriers and pressure plates already stripped, blocks unknown to 1.21.1 mapped or left out), the
 * origin to paste it at, its author/URL/licence (shown on a credit hologram at the build, as the authors' terms ask),
 * <p>
 * <b>Ocean extension</b> (owner 2026-12-07, cohesion pass: "extend the ocean naturally ... no visible cut or step"):
 * {@code lobby.builds.ocean.area} [x1, z1, x2, z2] grows the hub's sea (the square [-330, 330), void outside it in this
 * world) to cover the sea islands placed past it. It is pasted before the builds: the same sea bed as the hub (sand
 * with gravel/clay patches, sandstone below, floor y 50-52 by gentle noise), water up to the hub's sea level and the
 * hub's edge treatment (a barrier rim from the floor to sea level) moved to the new outer edge; the hub's own barrier
 * rim where the two seas meet becomes water, so there is no seam. It only fills air (and that rim), so it never
 * overwrites a build. The islands themselves are baked with their own shoreline: a sand/gravel slope from the beach
 * down to this sea bed, no square plates.
 * <p>
 * <b>Nothing pastes until the owner approves:</b> {@code lobby.builds.enabled} is false and every entry is disabled by
 * default. With both on, a build is pasted once the hub is ready, whenever its file or origin changed
 * ({@code lobby-builds/pasted.yml}, stamp {@code hash@x,y,z}); builds paste one after another. The file is untrusted
 * data: size/count/range limits, strict block-state syntax, banned blocks become "keep what is there".
 */
final class LobbyBuilds {
    private static final String TAG = "mcm_lobby_builds";
    private static final Pattern STATE = Pattern.compile(
            "minecraft:[a-z0-9_]{1,64}(\\[[a-z0-9_]{1,32}=[a-z0-9_]{1,32}(,[a-z0-9_]{1,32}=[a-z0-9_]{1,32}){0,15}])?");
    private static final Set<String> BANNED = Set.of(
            "minecraft:nether_portal", "minecraft:end_portal", "minecraft:end_portal_frame", "minecraft:end_gateway",
            "minecraft:command_block", "minecraft:chain_command_block", "minecraft:repeating_command_block",
            "minecraft:structure_block", "minecraft:structure_void", "minecraft:jigsaw", "minecraft:spawner",
            "minecraft:trial_spawner", "minecraft:vault", "minecraft:tnt", "minecraft:respawn_anchor", "minecraft:barrier",
            "minecraft:redstone_wire", "minecraft:repeater", "minecraft:comparator", "minecraft:observer", "minecraft:piston",
            "minecraft:sticky_piston", "minecraft:piston_head", "minecraft:moving_piston", "minecraft:dispenser",
            "minecraft:dropper", "minecraft:hopper", "minecraft:redstone_torch", "minecraft:redstone_wall_torch",
            "minecraft:sculk_sensor", "minecraft:calibrated_sculk_sensor", "minecraft:sculk_shrieker", "minecraft:crafter");
    private static final int MAX_BLOCKS = 4_000_000, MAX_PALETTE = 4096, MAX_HALF = 400;
    private static final long MAX_FILE = 128L << 20, MAX_GRID = 40_000_000L;
    private static final int SEA = HubLayout.SEA, OCEAN = HubGenerator.OCEAN;

    private final LobbyExtras x;
    private final List<Entry> entries = new ArrayList<>();
    private final List<BukkitTask> tasks = new ArrayList<>();
    private final List<Entity> displays = new ArrayList<>();
    private final Deque<Entry> pending = new ArrayDeque<>();
    private McmBuild.BuildQueue queue;
    private boolean enabled;
    private int blocksPerTick;

    LobbyBuilds(LobbyExtras x) { this.x = x; }

    private static final class Entry {
        String id, name, author, url, license, file;
        int ox, oy, oz;
        boolean enabled;
        double[] creditAt;    // relative to origin
    }

    /** Parsed build: dense grid over its bounding box (0 = leave the world block). */
    static final class Grid {
        String hash;
        String[] palette;
        int minX, minY, minZ, sx, sy, sz;
        short[] cells;
        int at(int lx, int ly, int lz) {
            int ix = lx - minX, iy = ly - minY, iz = lz - minZ;
            if (ix < 0 || iy < 0 || iz < 0 || ix >= sx || iy >= sy || iz >= sz) return 0;
            return cells[(iy * sz + iz) * sx + ix];
        }
    }

    // ============================================================================================ lifecycle

    /**
     * A yes/no switch read robustly: YAML true/false, or the strings "true"/"yes"/"on" (a quoted "true" is a String,
     * and Bukkit's getBoolean silently returns the default for it - owner 2026-12-07: the master switch read false).
     */
    static boolean flag(Object v) {
        if (v instanceof Boolean b) return b;
        if (v instanceof String s) {
            String t = s.trim().replace("\"", "").replace("'", "").toLowerCase(java.util.Locale.ROOT);
            return t.equals("true") || t.equals("yes") || t.equals("on");
        }
        return false;
    }

    void enable() {
        var c = x.cfg;
        Object raw = c.get("lobby.builds.enabled");
        enabled = flag(raw);
        blocksPerTick = Math.max(1000, Math.min(60_000, c.getInt("lobby.builds.blocks-per-tick", 20_000)));
        for (Map<?, ?> m : c.getMapList("lobby.builds.list")) {
            try { entries.add(parse(m)); }
            catch (RuntimeException ex) { x.plugin.getLogger().warning("[lobby] builds: bad entry " + m.get("id") + ": " + ex.getMessage()); }
        }
        long on = entries.stream().filter(e -> e.enabled).count();
        boolean ocean = flag(c.get("lobby.builds.ocean.enabled"));
        x.plugin.getLogger().info("[lobby] builds: " + entries.size() + " listed, " + on + " enabled, ocean extension "
                + (ocean ? "on" : "off") + ", pasting "
                + (enabled ? "on" : "OFF (lobby.builds.enabled read as " + (raw == null ? "missing" : "'" + raw + "' ("
                + raw.getClass().getSimpleName() + ")") + " from " + x.file.getName() + ")"));
        if (!enabled || (on == 0 && !ocean)) return;
        tasks.add(new BukkitRunnable() {
            int tries = 0;
            @Override public void run() {
                HubManager hub = x.hubOrNull();
                if (hub == null || ++tries > 60 * 30) { cancel(); return; }
                if (!hub.isReady() || hub.isBuilding()) return;
                cancel();
                for (Entry e : entries) if (e.enabled) pending.add(e);
                if (ocean) ocean(hub.world(), () -> next(hub.world()));
                else next(hub.world());
            }
        }.runTaskTimer(x.plugin, 60L, 40L));
    }

    void disable() {
        for (BukkitTask t : tasks) t.cancel();
        tasks.clear();
        pending.clear();
        if (queue != null) queue.cancel();
        for (Entity e : displays) if (e != null && e.isValid()) e.remove();
        displays.clear();
    }

    @SuppressWarnings("unchecked")
    private static Entry parse(Map<?, ?> m) {
        Entry e = new Entry();
        e.id = String.valueOf(m.get("id"));
        if (!e.id.matches("[a-z0-9_]{1,40}")) throw new IllegalArgumentException("id must be [a-z0-9_]");
        e.name = str(m, "name", e.id);
        e.author = str(m, "author", "?");
        e.url = str(m, "url", "");
        e.license = str(m, "license", "");
        e.file = str(m, "file", "lobby-builds/" + e.id + ".mcmi.gz");
        if (e.file.contains("..")) throw new IllegalArgumentException("bad file");
        List<Number> o = (List<Number>) m.get("origin");
        if (o == null || o.size() < 3) throw new IllegalArgumentException("origin [x, y, z] missing");
        e.ox = o.get(0).intValue(); e.oy = o.get(1).intValue(); e.oz = o.get(2).intValue();
        if (Math.abs(e.ox) > 990 || Math.abs(e.oz) > 990 || e.oy < -60 || e.oy > 300) throw new IllegalArgumentException("origin out of range");
        e.enabled = flag(m.get("enabled"));
        // sea-apron / sea-floor-y (square sea plates with a barrier rim) were dropped in the cohesion pass: ignored
        List<Number> ca = (List<Number>) m.get("credit-at");
        e.creditAt = ca != null && ca.size() >= 3 ? new double[]{ca.get(0).doubleValue(), ca.get(1).doubleValue(), ca.get(2).doubleValue()} : null;
        return e;
    }

    private static String str(Map<?, ?> m, String k, String def) {
        Object v = m.get(k);
        return v == null ? def : String.valueOf(v);
    }

    // ============================================================================================ paste

    private File stateFile() { return new File(new File(x.plugin.getDataFolder(), "lobby-builds"), "pasted.yml"); }

    private void next(World w) {
        Entry e = pending.poll();
        if (e == null) return;
        File f = new File(x.plugin.getDataFolder(), e.file);
        if (!f.isFile()) {
            x.plugin.getLogger().warning("[lobby] builds: " + e.id + ": file missing " + f.getPath());
            next(w);
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(x.plugin, () -> {
            Grid g = null;
            try { g = read(f); }
            catch (Throwable t) { x.plugin.getLogger().log(Level.WARNING, "[lobby] builds: " + e.id + ": could not read " + f.getName(), t); }
            final Grid fg = g;
            Bukkit.getScheduler().runTask(x.plugin, () -> {
                if (fg == null) { next(w); return; }
                String stamp = fg.hash + "@" + e.ox + "," + e.oy + "," + e.oz;
                YamlConfiguration st = YamlConfiguration.loadConfiguration(stateFile());
                if (stamp.equals(st.getString("pasted." + e.id))) {
                    credit(w, e, fg);
                    next(w);
                    return;
                }
                paste(w, e, fg, stamp);
            });
        });
    }

    private void paste(World w, Entry e, Grid g, String stamp) {
        final BlockData[] data = new BlockData[g.palette.length + 1];
        for (int i = 0; i < g.palette.length; i++) {
            if (g.palette[i] == null) continue;
            try { data[i + 1] = Bukkit.createBlockData(g.palette[i]); }
            catch (Throwable t) { x.plugin.getLogger().warning("[lobby] builds: " + e.id + ": unknown block state " + g.palette[i] + " (left out)"); }
        }
        queue = new McmBuild.BuildQueue(x.plugin, blocksPerTick);
        int chunks = 0;
        // the build itself, chunk by chunk
        final int ox = e.ox, oy = e.oy, oz = e.oz;
        McmBuild.BlockSource src = (wx, wy, wz) -> {
            int id = g.at(wx - ox, wy - oy, wz - oz);
            return id > 0 ? data[id] : null;
        };
        int bx1 = ox + g.minX, bx2 = ox + g.minX + g.sx - 1, bz1 = oz + g.minZ, bz2 = oz + g.minZ + g.sz - 1;
        int y1 = Math.max(w.getMinHeight(), oy + g.minY), y2 = Math.min(w.getMaxHeight() - 1, oy + g.minY + g.sy - 1);
        for (int cx = Math.floorDiv(bx1, 16); cx <= Math.floorDiv(bx2, 16); cx++)
            for (int cz = Math.floorDiv(bz1, 16); cz <= Math.floorDiv(bz2, 16); cz++) {
                queue.region(w, Math.max(bx1, cx * 16), y1, Math.max(bz1, cz * 16), Math.min(bx2, cx * 16 + 15), y2, Math.min(bz2, cz * 16 + 15), src, false);
                chunks++;
            }
        x.plugin.getLogger().info("[lobby] builds: pasting '" + e.name + "' by " + e.author + " at " + ox + "," + oy + "," + oz
                + " (" + chunks + " chunk columns)...");
        final long t0 = System.currentTimeMillis();
        queue.then(() -> {
            YamlConfiguration st = YamlConfiguration.loadConfiguration(stateFile());
            st.set("pasted." + e.id, stamp);
            try { stateFile().getParentFile().mkdirs(); st.save(stateFile()); }
            catch (IOException ex) { x.plugin.getLogger().warning("[lobby] builds: could not write pasted.yml: " + ex); }
            x.plugin.getLogger().info("[lobby] builds: '" + e.name + "' pasted (" + queue.placed() + " blocks changed, "
                    + (System.currentTimeMillis() - t0) / 1000 + " s).");
            credit(w, e, g);
            next(w);
        });
        queue.start();
    }

    /**
     * The ocean extension (see the class comment). Stamped in pasted.yml as {@code ocean: v1@x1,z1,x2,z2,floor}; runs
     * {@code done} afterwards (or at once when already pasted).
     */
    private void ocean(World w, Runnable done) {
        var c = x.cfg;
        List<?> ar = c.getList("lobby.builds.ocean.area");
        int[] a;
        try {
            a = new int[]{((Number) ar.get(0)).intValue(), ((Number) ar.get(1)).intValue(), ((Number) ar.get(2)).intValue(), ((Number) ar.get(3)).intValue()};
        } catch (RuntimeException ex) {
            x.plugin.getLogger().warning("[lobby] builds: lobby.builds.ocean.area must be [x1, z1, x2, z2] - ocean extension skipped");
            done.run();
            return;
        }
        if (a[0] > a[2] || a[1] > a[3] || Math.abs(a[0]) > 990 || Math.abs(a[1]) > 990 || Math.abs(a[2]) > 990 || Math.abs(a[3]) > 990) {
            x.plugin.getLogger().warning("[lobby] builds: lobby.builds.ocean.area out of range - ocean extension skipped");
            done.run();
            return;
        }
        final int floorY = Math.max(40, Math.min(SEA - 4, c.getInt("lobby.builds.ocean.floor-y", 51)));
        final String stamp = "v1@" + a[0] + "," + a[1] + "," + a[2] + "," + a[3] + "," + floorY;
        YamlConfiguration st0 = YamlConfiguration.loadConfiguration(stateFile());
        if (stamp.equals(st0.getString("ocean"))) { done.run(); return; }
        final McmBuild.Noise n1 = new McmBuild.Noise(0x0CEA_17L), n2 = new McmBuild.Noise(0x5EAB_EDL);
        final BlockData water = Material.WATER.createBlockData(), barrier = Material.BARRIER.createBlockData();
        final BlockData sand = Material.SAND.createBlockData(), gravel = Material.GRAVEL.createBlockData();
        final BlockData clay = Material.CLAY.createBlockData(), sandstone = Material.SANDSTONE.createBlockData();
        final Map<Long, Integer> hubFloor = new java.util.HashMap<>();
        McmBuild.BlockSource src = (wx, wy, wz) -> {
            boolean hub = inHub(wx, wz);
            if (hub) {
                // the hub's own edge rim: becomes water where the sea now carries on past it
                if (!hubEdge(wx, wz) || wy > SEA || !open(a, wx, wz, 2)) return null;
                return w.getType(wx, wy, wz) == Material.BARRIER ? water : null;
            }
            if (!inArea(a, wx, wz)) return null;
            int f = floorY + (int) Math.round(1.2 * n1.noise2(wx * 0.021, wz * 0.021));
            // within 12 blocks of the hub, ease into the hub's own sea bed at its edge: no step at the seam
            int d = Math.max(Math.max(-OCEAN - wx, wx - (OCEAN - 1)), Math.max(-OCEAN - wz, wz - (OCEAN - 1)));
            if (d < 12) {
                int hf = hubFloor.computeIfAbsent(((long) wx << 32) ^ (wz & 0xffffffffL), k -> hubFloorAt(w,
                        Math.max(-OCEAN, Math.min(OCEAN - 1, wx)), Math.max(-OCEAN, Math.min(OCEAN - 1, wz)), floorY));
                double t = d / 12.0;
                f = (int) Math.round(hf * (1 - t) + f * t);
            }
            if (wy < f - 1 || wy > SEA) return null;
            if (!w.getType(wx, wy, wz).isAir()) return null;   // never overwrite a build
            if (wy == f - 1) return sandstone;
            if (wy == f) {
                double t = n2.noise2(wx * 0.045, wz * 0.045);
                return t > 0.45 ? gravel : t < -0.55 ? clay : sand;
            }
            return open(a, wx, wz, 1) ? water : barrier;      // the outer rim, like the hub's edge
        };
        queue = new McmBuild.BuildQueue(x.plugin, blocksPerTick);
        int chunks = 0;
        int y1 = Math.max(w.getMinHeight(), floorY - 3);
        int bx1 = Math.min(a[0], -OCEAN), bx2 = Math.max(a[2], OCEAN - 1), bz1 = Math.min(a[1], -OCEAN), bz2 = Math.max(a[3], OCEAN - 1);
        for (int cx = Math.floorDiv(bx1, 16); cx <= Math.floorDiv(bx2, 16); cx++)
            for (int cz = Math.floorDiv(bz1, 16); cz <= Math.floorDiv(bz2, 16); cz++) {
                int x1 = Math.max(bx1, cx * 16), x2 = Math.min(bx2, cx * 16 + 15);
                int z1 = Math.max(bz1, cz * 16), z2 = Math.min(bz2, cz * 16 + 15);
                // chunks well inside the hub, or outside both seas, have nothing to do
                if (x1 >= -OCEAN + 3 && x2 <= OCEAN - 4 && z1 >= -OCEAN + 3 && z2 <= OCEAN - 4) continue;
                if (x2 < a[0] - 2 && x2 < -OCEAN || x1 > a[2] + 2 && x1 >= OCEAN || z2 < a[1] - 2 && z2 < -OCEAN || z1 > a[3] + 2 && z1 >= OCEAN) continue;
                queue.region(w, x1, y1, z1, x2, SEA, z2, src, false);
                chunks++;
            }
        x.plugin.getLogger().info("[lobby] builds: extending the hub ocean to x " + a[0] + ".." + a[2] + ", z " + a[1] + ".." + a[3]
                + " (" + chunks + " chunk columns)...");
        final long t0 = System.currentTimeMillis();
        queue.then(() -> {
            YamlConfiguration st = YamlConfiguration.loadConfiguration(stateFile());
            st.set("ocean", stamp);
            try { stateFile().getParentFile().mkdirs(); st.save(stateFile()); }
            catch (IOException ex) { x.plugin.getLogger().warning("[lobby] builds: could not write pasted.yml: " + ex); }
            x.plugin.getLogger().info("[lobby] builds: ocean extended (" + queue.placed() + " blocks changed, "
                    + (System.currentTimeMillis() - t0) / 1000 + " s).");
            done.run();
        });
        queue.start();
    }

    /** Top of the hub's sea bed in a column (first solid block below sea level that is not the barrier rim). */
    private static int hubFloorAt(World w, int wx, int wz, int def) {
        for (int y = SEA; y >= Math.max(w.getMinHeight(), 35); y--) {
            Material m = w.getType(wx, y, wz);
            if (m != Material.BARRIER && m.isSolid()) return Math.max(def - 3, Math.min(def + 3, y));
        }
        return def;
    }

    private static boolean inHub(int wx, int wz) { return wx >= -OCEAN && wx < OCEAN && wz >= -OCEAN && wz < OCEAN; }

    /** The hub generator's barrier rim columns (HubGenerator: |x|,|z| >= OCEAN - 1, or x/z == -OCEAN). */
    private static boolean hubEdge(int wx, int wz) {
        return Math.abs(wx) >= OCEAN - 1 || Math.abs(wz) >= OCEAN - 1 || wx == -OCEAN || wz == -OCEAN;
    }

    private static boolean inArea(int[] a, int wx, int wz) { return wx >= a[0] && wx <= a[2] && wz >= a[1] && wz <= a[3]; }

    /** True when every column within r (square) is sea, hub or extension: not at the edge of the combined sea. */
    private static boolean open(int[] a, int wx, int wz, int r) {
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++)
            if (!inHub(wx + dx, wz + dz) && !inArea(a, wx + dx, wz + dz)) return false;
        return true;
    }

    /** The credit hologram the authors' terms ask for: name, author, link (and licence note) at the build. */
    private void credit(World w, Entry e, Grid g) {
        double[] c = e.creditAt != null ? e.creditAt : new double[]{0.5, g.minY + g.sy + 2.0, 0.5};
        Location l = new Location(w, e.ox + c[0], e.oy + c[1], e.oz + c[2]);
        w.addPluginChunkTicket(l.getBlockX() >> 4, l.getBlockZ() >> 4, x.plugin);
        for (Entity old : w.getNearbyEntities(l, 2, 2, 2)) if (old.getScoreboardTags().contains(TAG)) old.remove();
        String text = "§e§l" + e.name + "\n§fby §b" + e.author + (e.url.isEmpty() ? "" : "\n§7" + e.url);
        TextDisplay td = w.spawn(l, TextDisplay.class, d -> {
            d.setPersistent(false);
            d.addScoreboardTag(TAG);
            d.setBillboard(Display.Billboard.VERTICAL);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(150, 10, 14, 34));
            d.setViewRange(4.0f);
            d.setLineWidth(360);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(1.6f, 1.6f, 1.6f), new AxisAngle4f()));
            d.text(McmFx.text(text));
        });
        displays.add(td);
    }

    // ============================================================================================ file

    /** Parse an MCMI file (untrusted third-party data: limits, strict block-state syntax, banned blocks left out). */
    static Grid read(File f) throws IOException {
        if (f.length() > MAX_FILE) throw new IOException("file too large");
        byte[] raw = Files.readAllBytes(f.toPath());
        String hash;
        try { hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw)).substring(0, 16); }
        catch (Exception ex) { hash = Long.toHexString(raw.length); }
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
                String base = s.contains("[") ? s.substring(0, s.indexOf('[')) : s;
                pal[i] = STATE.matcher(s).matches() && !BANNED.contains(base) ? s : null;
            }
            int n = in.readInt();
            if (n < 1 || n > MAX_BLOCKS) throw new IOException("bad block count " + n);
            short[] xs = new short[n], ys = new short[n], zs = new short[n];
            short[] ps = new short[n];
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (int i = 0; i < n; i++) {
                xs[i] = in.readShort(); ys[i] = in.readShort(); zs[i] = in.readShort();
                int p = in.readInt();
                if (Math.abs(xs[i]) > MAX_HALF || Math.abs(zs[i]) > MAX_HALF || Math.abs(ys[i]) > 400) throw new IOException("block out of range");
                if (p < 0 || p >= np) throw new IOException("bad palette index");
                ps[i] = (short) p;
                minX = Math.min(minX, xs[i]); maxX = Math.max(maxX, xs[i]);
                minY = Math.min(minY, ys[i]); maxY = Math.max(maxY, ys[i]);
                minZ = Math.min(minZ, zs[i]); maxZ = Math.max(maxZ, zs[i]);
            }
            Grid g = new Grid();
            g.hash = hash;
            g.palette = pal;
            g.minX = minX; g.minY = minY; g.minZ = minZ;
            g.sx = maxX - minX + 1; g.sy = maxY - minY + 1; g.sz = maxZ - minZ + 1;
            if ((long) g.sx * g.sy * g.sz > MAX_GRID) throw new IOException("bounding box too large");
            g.cells = new short[g.sx * g.sy * g.sz];
            for (int i = 0; i < n; i++) {
                if (pal[ps[i]] == null) continue;
                g.cells[((ys[i] - minY) * g.sz + (zs[i] - minZ)) * g.sx + (xs[i] - minX)] = (short) (ps[i] + 1);
            }
            return g;
        }
    }
}
