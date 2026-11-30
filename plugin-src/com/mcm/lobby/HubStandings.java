package com.mcm.lobby;

import com.mcm.api.McmFx;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.EulerAngle;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.logging.Level;

/**
 * Live standings in the hub plaza (design: game-plugins/research/hall_of_fame_design/v2_plaza).
 *
 * <p><b>West wing, Player Rankings:</b> the top ten players of this event (coins, ties broken by name) as full-body player-skin
 * statues ({@link HubStatues}: packet-only fake players wearing the player's real skin, facing the plaza) on the riser
 * {@link HubPlaza#playerRiser}, with a three-line label each and crowns on the top three. "Your Placement" is a statue per viewer
 * that only its owner is sent. If the packet statues cannot be built (server internals changed) it falls back to the old
 * armour stands with head and team-colour leather armour.
 *
 * <p><b>East wing, Teams, two states:</b> state 1 shows the team booths (a {@link BlockDisplay} per team on the neutral frame
 * the generator builds); state 2, while a championship runs and after it ends until the next start or an admin score reset,
 * turns the same displays into columns ranked by coins (leader at the north end), 3 + round(12 x coins / leader) blocks high.
 * Every team owns one set of displays (shaft, cap, core, label) that glides to its rank's slot and tweens its height.
 *
 * <p>Refresh comes from {@link HubManager#refreshDisplays()} (every 40 ticks and on events); a hash of the standings keeps it
 * from touching any entity when nothing changed. Main thread only.
 */
public final class HubStandings implements Listener {
    /** One player of the standings. {@code team} is the pad index (TeamScoring order) or -1. */
    public record Row(UUID id, String name, int coins, int team, boolean online) {}

    /** What the plugin tells the hub about the event. */
    public interface Source {
        /** A championship is running (the existing lobby/championship state flag). */
        boolean championshipRunning();
        /** How many teams are in use (the first N of the ten). */
        int activeTeams();
        /** Coins of team {@code idx} (0..9), as in the team standings. */
        int teamCoins(int idx);
        /** Registered members of team {@code idx}. */
        int teamMembers(int idx);
        /** Every player who has a score or is online and counts as a competitor (staff excluded); unsorted. */
        List<Row> players();
    }

    private static final String HELD_FILE = "mcm_hub_standings.txt";
    private static final int TWEEN = 60, GLIDE = 55;
    /** Statues are scaled up so they read from the middle of the plaza. */
    private static final double STATUE_SCALE = 1.6;

    private final JavaPlugin plugin;
    private final String tag;
    private World world;
    private HubLayout L;
    private Source src;
    private boolean built;
    private boolean held, prevRunning, state2;
    private String lastHash = "";
    private boolean statueScaled;
    /** Packet statues (full-body skins); false = armour-stand fallback. */
    private boolean useNpc;
    private HubStatues statues;

    private final List<Entity> all = new ArrayList<>();
    private final TeamSet[] teams = new TeamSet[10];
    private final Crown teamCrown;
    private final PlayerSlot[] slots = new PlayerSlot[10];
    private final Map<UUID, Viewer> viewers = new HashMap<>();
    private TextDisplay signSub, joinHint;

    public HubStandings(JavaPlugin plugin, String tag) {
        this.plugin = plugin;
        this.tag = tag;
        this.teamCrown = new Crown();
    }

    public void setSource(Source s) { this.src = s; }

    /** True while the right wing shows columns (championship running, or the final standings are held). */
    public boolean standingsActive() { return built && state2; }

    /** True after a championship ended and its final standings are still on show. */
    public boolean heldOnly() { return built && held && !prevRunning; }

    // =====================================================================================================
    // entities
    // =====================================================================================================

    private static final class TeamSet {
        BlockDisplay shaft, cap, core;
        TextDisplay label;
        int slot;
    }

    private static final class PlayerSlot {
        ArmorStand stand;
        TextDisplay label;
        Crown crown;
        UUID who;
        int team = -2;
    }

    private static final class Viewer {
        ArmorStand stand;
        TextDisplay label;
        int team = -2;
        UUID head;
        String key;
    }

    /** A small crown (band, four corner prongs, four half-height side prongs) of block displays; {@code place} scales
     *  and moves it as a unit. Gold by default; the player podium uses gold / silver (iron) / bronze (copper) by place. */
    private final class Crown {
        private final Material mat;
        Crown() { this(Material.GOLD_BLOCK); }
        Crown(Material mat) { this.mat = mat; }
        // x, y, z, sx, sy, sz of the parts in crown units (0.9 wide)
        private final float[][] part = {
                {-0.45f, 0f, -0.45f, 0.9f, 0.2f, 0.9f},
                {-0.45f, 0.2f, -0.45f, 0.2f, 0.4f, 0.2f}, {0.25f, 0.2f, -0.45f, 0.2f, 0.4f, 0.2f},
                {-0.45f, 0.2f, 0.25f, 0.2f, 0.4f, 0.2f}, {0.25f, 0.2f, 0.25f, 0.2f, 0.4f, 0.2f},
                {-0.1f, 0.2f, -0.45f, 0.2f, 0.2f, 0.2f}, {-0.1f, 0.2f, 0.25f, 0.2f, 0.2f, 0.2f},
                {-0.45f, 0.2f, -0.1f, 0.2f, 0.2f, 0.2f}, {0.25f, 0.2f, -0.1f, 0.2f, 0.2f, 0.2f}};
        BlockDisplay[] parts;
        boolean visible;

        void spawn(Location at) {
            parts = new BlockDisplay[part.length];
            for (int i = 0; i < part.length; i++) {
                parts[i] = block(at, mat);
                setTf(parts[i], 0, 0, 0, 0, 0, 0, 0);
            }
        }

        void place(Location at, float scale, int tween) {
            if (parts == null) return;
            boolean was = visible;
            visible = scale > 0;
            for (int i = 0; i < parts.length; i++) {
                BlockDisplay b = parts[i];
                if (!b.isValid()) continue;
                float[] p = part[i];
                setTf(b, tween, p[0] * scale, p[1] * scale, p[2] * scale, p[3] * scale, p[4] * scale, p[5] * scale);
                if (scale > 0) { b.setTeleportDuration(was ? GLIDE : 0); b.teleport(at); }
            }
        }
    }

    private <T extends Display> T track(T e) { all.add(e); return e; }

    private BlockDisplay block(Location at, Material m) {
        BlockDisplay d = world.spawn(at, BlockDisplay.class, e -> {
            e.setPersistent(false);
            e.addScoreboardTag(tag);
            e.setBlock(m.createBlockData());
            e.setViewRange(2.0f);
            e.setBrightness(new Display.Brightness(15, 15));
            e.setTeleportDuration(GLIDE);
            e.setInterpolationDuration(TWEEN);
            e.setInterpolationDelay(0);
        });
        all.add(d);
        return d;
    }

    private TextDisplay text(Location at, String legacy, float scale, Display.Billboard bb) {
        TextDisplay td = world.spawn(at, TextDisplay.class, d -> {
            d.setPersistent(false);
            d.addScoreboardTag(tag);
            d.setBillboard(bb);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(135, 10, 12, 40));
            d.setViewRange(4.0f);
            d.setLineWidth(380);
            d.setTeleportDuration(GLIDE);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale, scale, scale), new AxisAngle4f()));
            d.text(McmFx.text(legacy));
        });
        all.add(td);
        return td;
    }

    private static void setTf(Display d, int tween, float tx, float ty, float tz, float sx, float sy, float sz) {
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(tween);
        d.setTransformation(new Transformation(new Vector3f(tx, ty, tz), new AxisAngle4f(), new Vector3f(sx, sy, sz), new AxisAngle4f()));
    }

    private static void scaleText(TextDisplay d, float s) {
        d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(s, s, s), new AxisAngle4f()));
    }

    private void hideText(TextDisplay d) { d.text(net.kyori.adventure.text.Component.empty()); d.setViewRange(0f); }

    private void showText(TextDisplay d, String legacy) { d.text(McmFx.text(legacy)); d.setViewRange(4.0f); }

    // =====================================================================================================
    // lifecycle
    // =====================================================================================================

    /** (Re)spawn every standings entity; the old ones are removed first. Called from HubManager.spawnDisplays. */
    public void build(World w, HubLayout layout) {
        shutdown();
        world = w;
        L = layout;
        built = layout.playerSlots.size() == 10 && layout.teamSlots.size() == 10;
        if (!built) { plugin.getLogger().warning("[hub] standings: layout has no riser/team slots"); return; }
        loadHeld();
        prevRunning = false;
        lastHash = "";
        try {
            for (int i = 0; i < 10; i++) {
                int[] ts = L.teamSlots.get(i);
                Location corner = new Location(world, ts[0], HubPlaza.Y + 1, ts[1]);
                TeamSet t = new TeamSet();
                t.slot = i;
                t.shaft = block(corner, Material.valueOf(Draw.TEAM_DYES[i].toUpperCase(Locale.ROOT) + "_CONCRETE"));
                t.cap = block(corner, Material.GOLD_BLOCK);
                t.core = block(corner, Material.SEA_LANTERN);
                t.label = text(corner.clone().add(1.5, 6, 1.5), "", 2.6f, Display.Billboard.CENTER);
                hideText(t.label);
                teams[i] = t;
                setTeamBooth(t, i, true);
            }
            teamCrown.spawn(new Location(world, 0, HubPlaza.Y + 1, 0));
            for (int k = 0; k < 10; k++) {
                slots[k] = new PlayerSlot();
                if (k < 3) {
                    slots[k].crown = new Crown(k == 0 ? Material.GOLD_BLOCK : k == 1 ? Material.IRON_BLOCK : Material.COPPER_BLOCK);
                    double[] p = L.playerSlots.get(k);
                    slots[k].crown.spawn(new Location(world, p[0], p[1] + 2, p[2]));
                }
            }
            double[] sg = L.teamsSignText;
            signSub = text(new Location(world, sg[0], sg[1], sg[2], (float) sg[3], 0f), "", 3.0f, Display.Billboard.FIXED);
            signSub.setLineWidth(600);
            double[] jh = L.teamsJoinHint;
            joinHint = text(new Location(world, jh[0], jh[1], jh[2], (float) jh[3], 0f), "", 1.4f, Display.Billboard.FIXED);
            joinHint.setLineWidth(420);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "[hub] standings build failed", t);
        }
        useNpc = false;
        try {
            if (HubStatues.available()) { statues = new HubStatues(plugin, world); useNpc = true; }
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "[hub] statues init failed, using armour stands", t);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void shutdown() {
        org.bukkit.event.HandlerList.unregisterAll(this);
        if (statues != null) { statues.shutdown(); statues = null; }
        for (Entity e : all) if (e != null && e.isValid()) e.remove();
        all.clear();
        for (Viewer v : viewers.values()) removeViewer(v);
        viewers.clear();
        Arrays.fill(teams, null);
        Arrays.fill(slots, null);
        signSub = null;
        joinHint = null;
        built = false;
    }

    private void loadHeld() {
        try {
            File f = new File(world.getWorldFolder(), HELD_FILE);
            held = f.exists() && Files.readString(f.toPath(), StandardCharsets.UTF_8).trim().equals("held");
        } catch (Throwable t) { held = false; }
    }

    private void saveHeld() {
        try {
            File f = new File(world.getWorldFolder(), HELD_FILE);
            if (held) Files.writeString(f.toPath(), "held\n", StandardCharsets.UTF_8);
            else Files.deleteIfExists(f.toPath());
        } catch (Throwable ignored) {}
    }

    // =====================================================================================================
    // refresh
    // =====================================================================================================

    private static String ordinal(int n) {
        int m = n % 100;
        if (m >= 11 && m <= 13) return n + "th";
        return n + switch (n % 10) { case 1 -> "st"; case 2 -> "nd"; case 3 -> "rd"; default -> "th"; };
    }

    private static String num(int n) { return String.format(Locale.US, "%,d", n); }

    /** Players sorted by coins (descending), ties by name (a-z): the earliest-to-score order is not recorded. */
    private List<Row> ranked(boolean s2) {
        List<Row> rows = new ArrayList<>();
        for (Row r : src.players()) if (r.coins() > 0 || (s2 && r.online() && r.team() >= 0)) rows.add(r);
        rows.sort((a, b) -> {
            int c = Integer.compare(b.coins(), a.coins());
            return c != 0 ? c : a.name().compareToIgnoreCase(b.name());
        });
        return rows;
    }

    public void refresh() {
        if (!built || src == null || world == null) return;
        try {
            boolean running = src.championshipRunning();
            int total = 0;
            for (int i = 0; i < 10; i++) total += src.teamCoins(i);
            boolean h0 = held;
            if (running) held = false;
            else if (prevRunning && total > 0) held = true;
            else if (held && total == 0) held = false;       // an admin reset the scores: back to team select
            prevRunning = running;
            if (h0 != held) saveHeld();
            // Owner 2026-11-30: the team columns also show after single games (/mcm play), not only championships.
            boolean s2 = running || held || total > 0;

            int n = Math.max(1, Math.min(10, src.activeTeams()));
            int[] coins = new int[10], members = new int[10];
            for (int i = 0; i < 10; i++) { coins[i] = src.teamCoins(i); members[i] = src.teamMembers(i); }
            List<Row> rows = ranked(s2);
            StringBuilder sb = new StringBuilder();
            sb.append(s2 ? 'B' : 'A').append(n);
            for (int i = 0; i < 10; i++) sb.append('|').append(i < n ? coins[i] + "/" + members[i] : "-");
            for (Row r : rows) sb.append('|').append(r.id()).append(',').append(r.coins()).append(',').append(r.team()).append(',').append(r.name());
            String hash = sb.toString();
            boolean changed = !hash.equals(lastHash);
            lastHash = hash;
            boolean switched = s2 != state2;
            state2 = s2;
            if (changed) {
                applyTeams(s2, n, coins, members, switched);
                applyPlayers(rows);
            }
            maintainViewers(rows, changed);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "[hub] standings refresh failed", t);
        }
    }

    // ---- team wing ---------------------------------------------------------------------------------------

    private Location corner(int slot) {
        int[] ts = L.teamSlots.get(slot);
        return new Location(world, ts[0], HubPlaza.Y + 1, ts[1]);
    }

    /** State 1: the old booth (3 wide, 1 deep, 4 high, gold lintel) on the slot of its own pad. */
    private void setTeamBooth(TeamSet t, int i, boolean instant) {
        int[] ts = L.teamSlots.get(i);
        boolean alongZ = ts[2] == 0;
        float ox = alongZ ? 1f : 0f, oz = alongZ ? 0f : 1f, sx = alongZ ? 1f : 3f, sz = alongZ ? 3f : 1f;
        int tw = instant ? 0 : TWEEN;
        Location c = corner(i);
        t.slot = i;
        for (BlockDisplay b : new BlockDisplay[]{t.shaft, t.cap, t.core}) { b.setTeleportDuration(instant ? 0 : GLIDE); b.teleport(c); }
        t.label.setTeleportDuration(instant ? 0 : GLIDE);
        t.shaft.setBlock(boothBlock(i));
        setTf(t.shaft, tw, ox, 0, oz, sx, 4, sz);
        setTf(t.cap, tw, ox, 4, oz, sx, 1, sz);
        setTf(t.core, tw, 1.5f, 4, 1.5f, 0, 0, 0);
        hideText(t.label);
    }

    private org.bukkit.block.data.BlockData boothBlock(int i) {
        boolean active = i < Math.max(1, Math.min(10, src == null ? 10 : src.activeTeams()));
        return (active ? Material.valueOf(Draw.TEAM_DYES[i].toUpperCase(Locale.ROOT) + "_CONCRETE") : Material.GRAY_CONCRETE).createBlockData();
    }

    private void applyTeams(boolean s2, int n, int[] coins, int[] members, boolean switched) {
        if (!s2) {
            for (int i = 0; i < 10; i++) setTeamBooth(teams[i], i, false);
            teamCrown.place(corner(0), 0f, TWEEN);
            if (statues != null) statues.removePrefix("t");
            showText(signSub, "§f§lSTEP ONTO A PAD TO JOIN");
            showText(joinHint, "§b§l▼ JOIN A TEAM ▼\n§fStep onto any booth or type §e/team");
            return;
        }
        // rank the active teams: coins, then roster size, then pad order
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> {
            int c = Integer.compare(coins[b], coins[a]);
            if (c != 0) return c;
            c = Integer.compare(members[b], members[a]);
            return c != 0 ? c : Integer.compare(a, b);
        });
        int lead = n > 0 ? coins[order[0]] : 0;
        // team members (online or with coins), best first, for the statues on each pillar
        List<List<Row>> roster = new ArrayList<>();
        for (int i = 0; i < 10; i++) roster.add(new ArrayList<>());
        for (Row r : src.players()) if (r.team() >= 0 && r.team() < 10 && (r.online() || r.coins() > 0)) roster.get(r.team()).add(r);
        for (List<Row> l : roster) l.sort((a, b) -> b.coins() != a.coins() ? Integer.compare(b.coins(), a.coins()) : a.name().compareToIgnoreCase(b.name()));
        int start = (10 - n) / 2;
        boolean[] used = new boolean[10];
        for (int k = 0; k < n; k++) {
            int i = order[k];
            used[i] = true;
            TeamSet t = teams[i];
            int slot = start + k;
            // gentle slope (owner 2026-11-30: the leader was far too tall): a small step per rank plus up to 5 for coins
            float h = 2.5f + 0.25f * (n - 1 - k) + (lead > 0 ? Math.round(10f * coins[i] / lead) / 2f : 0);
            Location c = corner(slot);
            t.slot = slot;
            t.shaft.setBlock(Material.valueOf(Draw.TEAM_DYES[i].toUpperCase(Locale.ROOT) + "_CONCRETE").createBlockData());
            for (BlockDisplay b : new BlockDisplay[]{t.shaft, t.cap, t.core}) { b.setTeleportDuration(GLIDE); b.teleport(c); }
            setTf(t.shaft, TWEEN, 0, 0, 0, 3, h, 3);
            setTf(t.cap, TWEEN, 0, h, 0, 3, 0.5f, 3);
            setTf(t.core, TWEEN, 1f, h, 1f, 1, 0.56f, 1);
            boolean top = k == 0;
            List<Row> mem = roster.get(i);
            boolean figs = statues != null && !mem.isEmpty();
            // 1st place: the figures stand ON the crown band (scale 3: band 0.6 thick from h + 0.58), not inside it
            double feet = c.getY() + h + 0.5 + (top ? 0.7 : 0.0);
            double ly = feet + (figs ? TEAM_FIG * 1.8 + (top ? 0.6 : 0.3) : (top ? 1.5 : 0.35));
            if (statues != null) placeTeamFigures(i, mem, c.getX() + 1.5, feet, c.getZ() + 1.5);
            Location lab = new Location(world, c.getX() + 1.5, ly, c.getZ() + 1.5);
            t.label.setTeleportDuration(GLIDE);
            t.label.teleport(lab);
            scaleText(t.label, top ? 3.2f : 2.6f);
            showText(t.label, "§6§l" + ordinal(k + 1) + "\n§e§l" + num(coins[i]) + " §6⛃\n" + HubManager.TEAM_CODES[i] + "§l" + HubManager.TEAM_NAMES[i]);
            if (top) teamCrown.place(new Location(world, c.getX() + 1.5, c.getY() + h + 0.58, c.getZ() + 1.5), 3f, TWEEN);
        }
        for (int i = 0; i < 10; i++) {
            if (used[i]) continue;
            TeamSet t = teams[i];
            setTf(t.shaft, TWEEN, 1.5f, 0, 1.5f, 0, 0, 0);
            setTf(t.cap, TWEEN, 1.5f, 0, 1.5f, 0, 0, 0);
            setTf(t.core, TWEEN, 1.5f, 0, 1.5f, 0, 0, 0);
            hideText(t.label);
            if (statues != null) statues.removePrefix("t" + i + "_");
        }
        showText(signSub, "§e§lLIVE STANDINGS");
        hideText(joinHint);
    }

    /** Size of the member statues standing on top of a team pillar. */
    private static final double TEAM_FIG = 1.1;   // ~2 blocks tall (owner/anemioa 2026-11-30: 0.75 was too small)

    /** Up to five member statues side by side on the pillar top, facing the plaza centre. */
    private void placeTeamFigures(int team, List<Row> mem, double cx, double y, double cz) {
        int m = Math.min(5, mem.size());
        double fx = HubPlaza.PX + 0.5 - cx, fz = HubPlaza.PZ + 0.5 - cz, len = Math.hypot(fx, fz);
        if (len < 1e-6) { fx = 0; fz = 1; len = 1; }
        fx /= len; fz /= len;
        float yaw = (float) -Math.toDegrees(Math.atan2(fx, fz));
        double sx = -fz, sz = fx, gap = Math.min(0.75, 3.0 / Math.max(1, m));
        for (int j = 0; j < 5; j++) {
            String key = "t" + team + "_" + j;
            if (j >= m) { statues.remove(key); continue; }
            double off = (j - (m - 1) / 2.0) * gap;
            Row r = mem.get(j);
            statues.place(key, r.id(), r.name(), new Location(world, cx + sx * off, y, cz + sz * off, yaw, 0f), null, TEAM_FIG);
        }
    }

    // ---- player wing -------------------------------------------------------------------------------------

    private ItemStack head(UUID id) {
        ItemStack it = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta m = (SkullMeta) it.getItemMeta();
        Player online = Bukkit.getPlayer(id);
        m.setOwningPlayer(online != null ? online : Bukkit.getOfflinePlayer(id));
        it.setItemMeta(m);
        return it;
    }

    private ItemStack leather(Material m, Color c) {
        ItemStack it = new ItemStack(m);
        LeatherArmorMeta lm = (LeatherArmorMeta) it.getItemMeta();
        lm.setColor(c);
        it.setItemMeta(lm);
        return it;
    }

    private void dress(ArmorStand as, UUID who, int team) {
        Color c = team >= 0 && team < HubManager.PAD_COLORS.length ? HubManager.PAD_COLORS[team] : Color.fromRGB(235, 235, 235);
        as.getEquipment().setHelmet(head(who));
        as.getEquipment().setChestplate(leather(Material.LEATHER_CHESTPLATE, c));
        as.getEquipment().setLeggings(leather(Material.LEATHER_LEGGINGS, c));
        as.getEquipment().setBoots(leather(Material.LEATHER_BOOTS, c));
    }

    private ArmorStand statue(Location at, boolean hiddenByDefault) {
        ArmorStand as = world.spawn(at, ArmorStand.class, e -> {
            e.setPersistent(false);
            e.addScoreboardTag(tag);
            e.setVisibleByDefault(!hiddenByDefault);
            e.setGravity(false);
            e.setInvulnerable(true);
            e.setBasePlate(false);
            e.setArms(true);
            e.setMarker(true);
            e.setSilent(true);
            e.setCanPickupItems(false);
            e.setRightArmPose(new EulerAngle(Math.toRadians(-12), 0, Math.toRadians(14)));
            e.setLeftArmPose(new EulerAngle(Math.toRadians(-12), 0, Math.toRadians(-14)));
            try {
                AttributeInstance sc = e.getAttribute(Attribute.GENERIC_SCALE);
                if (sc != null) { sc.setBaseValue(STATUE_SCALE); statueScaled = true; }
            } catch (Throwable ignored) {}
            for (EquipmentSlot s : EquipmentSlot.values()) {
                try { e.addDisabledSlots(s); } catch (Throwable ignored) {}
            }
        });
        all.add(as);
        return as;
    }

    private double statueHeight() { return useNpc ? 1.8 * HubStatues.SCALE + 0.1 : 1.975 * (statueScaled ? STATUE_SCALE : 1.0); }

    private static String rankColour(int k) { return k == 0 ? "§6§l" : k == 1 ? "§f§l" : k == 2 ? "§c§l" : "§7§l"; }

    private String teamCode(int team) { return team >= 0 && team < 10 ? HubManager.TEAM_CODES[team] : "§f"; }

    private void applyPlayers(List<Row> rows) {
        for (int k = 0; k < 10; k++) {
            PlayerSlot ps = slots[k];
            double[] p = L.playerSlots.get(k);
            Row r = k < rows.size() ? rows.get(k) : null;
            if (r == null) {
                if (ps.stand != null) { ps.stand.remove(); ps.stand = null; }
                if (useNpc) statues.remove("p" + k);
                if (ps.label != null) { ps.label.remove(); ps.label = null; }
                ps.who = null;
                if (ps.crown != null) ps.crown.place(new Location(world, p[0], p[1], p[2]), 0f, 0);
                continue;
            }
            Location at = new Location(world, p[0], p[1], p[2], (float) p[3], 0f);
            if (useNpc) {
                statues.place("p" + k, r.id(), r.name(), at, null);
                ps.who = r.id(); ps.team = r.team();
            } else {
                if (ps.stand == null || !ps.stand.isValid()) {
                    ps.stand = statue(at, false);
                    ps.who = null;
                }
                if (!r.id().equals(ps.who) || r.team() != ps.team) { dress(ps.stand, r.id(), r.team()); ps.who = r.id(); ps.team = r.team(); }
            }
            double ly = p[1] + statueHeight() + (k < 3 ? 0.75 : 0.2);
            float scale = k == 0 ? 3.0f : k < 3 ? 2.5f : 2.0f;
            String nm = r.name().length() > (k < 3 ? 16 : 12) ? r.name().substring(0, k < 3 ? 15 : 11) + "…" : r.name();
            String txt = rankColour(k) + ordinal(k + 1) + "\n§e§l" + num(r.coins()) + " §6⛃\n" + teamCode(r.team()) + "§l" + nm;
            if (ps.label == null || !ps.label.isValid()) {
                ps.label = text(new Location(world, p[0], ly, p[2]), txt, scale, Display.Billboard.CENTER);
            } else {
                showText(ps.label, txt);
            }
            if (ps.crown != null) {
                // sit ON the head: wider than the head (0.5 * statue scale) and base slightly above the head top, so the skin never hides it
                double headScale = useNpc ? HubStatues.SCALE : (statueScaled ? STATUE_SCALE : 1.0);
                float cs = (float) (0.62 * headScale / 0.9 * (k == 0 ? 1.15 : 1.0) + 0.1);
                ps.crown.place(new Location(world, p[0], p[1] + statueHeight() + 0.08 * headScale, p[2], (float) p[3], 0f), cs, 0);
            }
        }
    }

    // ---- Your Placement ----------------------------------------------------------------------------------

    private void removeViewer(Viewer v) {
        if (v == null) return;
        if (v.stand != null && v.stand.isValid()) v.stand.remove();
        if (v.key != null && statues != null) statues.remove(v.key);
        if (v.label != null && v.label.isValid()) v.label.remove();
    }

    private void maintainViewers(List<Row> rows, boolean changed) {
        double[] ps = L.placementSlot;
        Set<UUID> seen = new HashSet<>();
        for (Player p : world.getPlayers()) {
            UUID id = p.getUniqueId();
            seen.add(id);
            Viewer v = viewers.get(id);
            boolean fresh = false;
            if (v == null || (!useNpc && (v.stand == null || !v.stand.isValid())) || v.label == null || !v.label.isValid()) {
                removeViewer(v);
                v = new Viewer();
                Location at = new Location(world, ps[0], ps[1], ps[2], (float) ps[3], 0f);
                if (useNpc) v.key = "v" + id; else v.stand = statue(at, true);
                final double ly = ps[1] + statueHeight() + 0.25;
                v.label = world.spawn(new Location(world, ps[0], ly, ps[2]), TextDisplay.class, d -> {
                    d.setPersistent(false);
                    d.addScoreboardTag(tag);
                    d.setVisibleByDefault(false);
                    d.setBillboard(Display.Billboard.CENTER);
                    d.setAlignment(TextDisplay.TextAlignment.CENTER);
                    d.setShadowed(true);
                    d.setBackgroundColor(Color.fromARGB(135, 10, 12, 40));
                    d.setViewRange(4.0f);
                    d.setLineWidth(380);
                    d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(2.0f, 2.0f, 2.0f), new AxisAngle4f()));
                });
                all.add(v.label);
                viewers.put(id, v);
                fresh = true;
            }
            if (!useNpc && !p.canSee(v.stand)) p.showEntity(plugin, v.stand);
            if (!p.canSee(v.label)) p.showEntity(plugin, v.label);
            if (fresh || changed) {
                Row me = null;
                int rank = -1;
                for (int i = 0; i < rows.size(); i++) if (rows.get(i).id().equals(id)) { me = rows.get(i); rank = i + 1; break; }
                int team = me != null ? me.team() : -1;
                if (me == null) {
                    for (Row r : src.players()) if (r.id().equals(id)) { me = r; team = r.team(); break; }
                }
                if (useNpc) {
                    Location at = new Location(world, ps[0], ps[1], ps[2], (float) ps[3], 0f);
                    statues.place(v.key, id, p.getName(), at, id);
                    v.team = team; v.head = id;
                } else if (fresh || team != v.team || !id.equals(v.head)) { dress(v.stand, id, team); v.team = team; v.head = id; }
                String txt;
                if (me != null && rank > 0) txt = "§e§lYOUR PLACEMENT\n§6§l#" + rank + " §7of " + rows.size() + "\n§e§l" + num(me.coins()) + " §6⛃";
                else txt = "§e§lYOUR PLACEMENT\n§7No coins yet";
                v.label.text(McmFx.text(txt));
            }
        }
        for (Iterator<Map.Entry<UUID, Viewer>> it = viewers.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Viewer> e = it.next();
            if (!seen.contains(e.getKey())) { removeViewer(e.getValue()); it.remove(); }
        }
    }

    // =====================================================================================================
    // events
    // =====================================================================================================

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Viewer v = viewers.remove(e.getPlayer().getUniqueId());
        removeViewer(v);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            refresh();
            if (statues != null && e.getPlayer().isOnline()) statues.resend(e.getPlayer());
        }, 20L);
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            refresh();
            if (statues != null && e.getPlayer().isOnline()) statues.resend(e.getPlayer());
        }, 10L);
    }
}
