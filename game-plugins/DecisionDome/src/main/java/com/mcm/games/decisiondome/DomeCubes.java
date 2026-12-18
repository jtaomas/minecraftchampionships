package com.mcm.games.decisiondome;

import com.mcm.api.McmApi;
import com.mcm.api.McmFx;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static com.mcm.games.decisiondome.DomeArena.c;

/**
 * owner 2026-12-15: the game cubes, the white cross gantry and the two Coin Modifier boards over the dial
 * (REPORT 7.2/7.3 step 2; frames 02, 03, 23-25, 29b-29e). Everything is a non-persistent display entity. Shared by
 * {@link HubDialView} and {@link FallbackDialView}. In the hub the cubes take the place of the dome's own hanging
 * ceiling boxes ({@link GantryLayout#hanging}); {@link CeilingFixtures} swaps those boxes for barrier blocks while the
 * cubes are up, so the cubes are solid, and puts them back afterwards.
 *
 * <p>Pack players see the textured cube / board models (paper + custom_model_data, {@link DomeCubeModels}).
 * Players without the pack see what the dome showed before: the game's vanilla icon item, its name on a text
 * label, a gold "?" for a hidden game and a text Coin Modifier board. That split is done per player with
 * {@code showEntity / hideEntity}, re-checked twice a second (the pack can finish loading mid-vote).</p>
 */
final class DomeCubes {
    private enum Vis { ALL, PACK, NO_PACK, LABEL }

    private static final int FLIP_TICKS = 5;

    private final Plugin plugin;
    private final String tag;
    private final World world;
    private final double cx;
    private final double cz;
    private final double floorY;
    private final GantryLayout g;

    private ItemDisplay[] cubes = new ItemDisplay[0];
    private ItemDisplay[] plain = new ItemDisplay[0];
    private TextDisplay[] labels = new TextDisplay[0];
    private String[] ids = new String[0];
    private boolean[] revealed = new boolean[0];
    private float[] spin = new float[0];
    private int[] flipAt = new int[0];
    private final ItemDisplay[] boards = new ItemDisplay[2];
    private final TextDisplay[] boardText = new TextDisplay[2];
    private final TextDisplay[] boardValue = new TextDisplay[2];
    private final List<Entity> owned = new ArrayList<>();
    private final Map<Entity, Vis> vis = new LinkedHashMap<>();
    private final Map<UUID, Long> seen = new HashMap<>();
    private boolean labelsPublic;
    private int generation;
    private int now;

    DomeCubes(Plugin plugin, String tag, World world, double cx, double cz, double floorY, GantryLayout layout) {
        this.plugin = plugin;
        this.tag = tag;
        this.world = world;
        this.cx = cx;
        this.cz = cz;
        this.floorY = floorY;
        this.g = layout;
    }

    // ------------------------------------------------------------------------------------------------- build

    /** Spawn gantry, cubes, labels and boards. Slots in {@code shown} start revealed, the rest start as "?". */
    void build(Dial dial, Set<Integer> shown) {
        clear();
        int n = g.n;
        cubes = new ItemDisplay[n];
        plain = new ItemDisplay[n];
        labels = new TextDisplay[n];
        ids = new String[n];
        revealed = new boolean[n];
        spin = new float[n];
        flipAt = new int[n];
        java.util.Arrays.fill(flipAt, -1);
        buildGantry();
        for (int i = 0; i < n; i++) {
            Wedge w = dial == null ? null : dial.wedge(i);
            ids[i] = w == null || !w.live() ? null : w.gameId();
            revealed[i] = ids[i] != null && shown != null && shown.contains(i);
            double[] p = g.cube(i);
            Location at = loc(p[0], g.cubeY, p[1]);
            spin[i] = 0f;
            final int slot = i;
            cubes[i] = track(world.spawn(at, ItemDisplay.class, d -> {
                hidden(d);
                d.setItemStack(cubeItem(slot));
                d.setTransformation(cubeTransform(slot, 0f, 1f));
            }), Vis.PACK);
            plain[i] = track(world.spawn(at, ItemDisplay.class, d -> {
                hidden(d);
                d.setItemStack(plainItem(slot));
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                        new Vector3f(1.6f, 1.6f, 1.6f), new Quaternionf()));
            }), Vis.NO_PACK);
            labels[i] = track(world.spawn(loc(p[0], Math.max(1.6, g.cubeY - g.cubeScale / 2.0 - 1.2), p[1]),
                    TextDisplay.class, d -> {
                        hidden(d);
                        d.setBillboard(Display.Billboard.CENTER);
                        d.setAlignment(TextDisplay.TextAlignment.CENTER);
                        d.setShadowed(true);
                        d.setBackgroundColor(Color.fromARGB(110, 0, 0, 0));
                        d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                                new Vector3f(1.4f, 1.4f, 1.4f), new Quaternionf()));
                        d.text(c(nameText(slot)));
                    }), Vis.LABEL);
            if (revealed[i] && DomeCubeModels.cube(ids[i]) < 0) {
                // a game without a cube model: everyone sees the vanilla icon and the name
                setVis(plain[i], Vis.ALL);
                setVis(labels[i], Vis.ALL);
            }
        }
        buildBoards();
        generation++;
    }

    private void buildGantry() {
        // owner 2026-12-15 (2nd pass): in the hub the cubes ARE the dome's hanging ceiling boxes, which already hang
        // from the dome's own cross and chains, so no separate low frame, chains or lanterns are built
        if (g.hanging()) return;
        double y = g.armY;
        float t = (float) g.beam;
        for (int k = 0; k < g.arms(); k++) {
            double[] end = g.armEnd(k);
            beam(0, y, 0, end[0], end[1], t, Material.WHITE_CONCRETE);
            // lantern end: a pearlescent cap and a hanging lantern under it
            block(end[0], y, end[1], 0.0, t * 1.25f, Material.PEARLESCENT_FROGLIGHT.createBlockData(), true);
            block(end[0], y - t * 0.6 - 0.9, end[1], 0.0, 1.1f,
                    Bukkit.createBlockData("minecraft:lantern[hanging=true]"), true);
        }
        // gold hub where the arms cross (our crown gold rather than MCC's copper)
        block(0, y, 0, 0.0, t * 1.6f, Material.GOLD_BLOCK.createBlockData(), true);
        float b = (float) Math.max(0.3, g.beam * 0.7);
        for (int i = 0; i < g.n; i++) {
            double[] foot = g.bracketFoot(i);
            double[] cube = g.cube(i);
            beam(foot[0], y, foot[1], cube[0], cube[1], b, Material.WHITE_CONCRETE);
            double drop = y - g.cubeTop;
            if (drop > 0.05) post(cube[0], g.cubeTop, cube[1], drop + b / 2.0, b, g.wedgeAngle(i));
        }
    }

    private void buildBoards() {
        double[] angles = g.boardAngles();
        for (int j = 0; j < Math.min(2, angles.length); j++) {
            double a = angles[j];
            double[] p = g.boardPoint(j);
            Location at = loc(p[0], p[1], p[2]);
            // model face normal is +Z: turn it to point out along the arm, then tip it ~12 degrees down at the pods
            // owner 2026-12-18: ring mode - one board over the centre that turns to face every viewer (billboard), so
            // every pod reads it; before, the two boards sat in the cross-arm ends facing two ways only
            Quaternionf q = g.ring ? new Quaternionf()
                    : new Quaternionf().rotateY((float) Math.atan2(Math.cos(a), Math.sin(a))).rotateX((float) Math.toRadians(12));
            float s = (float) g.boardScale;
            final int idx = j;
            boards[j] = track(world.spawn(at, ItemDisplay.class, d -> {
                hidden(d);
                if (g.ring) d.setBillboard(Display.Billboard.VERTICAL);
                d.setItemStack(model(DomeCubeModels.BOARD_BLANK));
                d.setTransformation(new Transformation(new Vector3f(), q, new Vector3f(s, s, s), new Quaternionf()));
            }), Vis.PACK);
            boardText[j] = track(world.spawn(at, TextDisplay.class, d -> {
                hidden(d);
                d.setBillboard(Display.Billboard.VERTICAL);
                d.setAlignment(TextDisplay.TextAlignment.CENTER);
                d.setShadowed(true);
                d.setBackgroundColor(Color.fromARGB(220, 176, 34, 46));
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                        new Vector3f(s * 0.9f, s * 0.9f, s * 0.9f), new Quaternionf()));
                d.text(c("§6§lCOIN MODIFIER\n§e§l▸ ×1.0 ◂"));
            }), Vis.NO_PACK);
            boardValue[idx] = track(world.spawn(at.clone().add(0, -s * 0.12, 0), TextDisplay.class, d -> {
                hidden(d);
                d.setBillboard(Display.Billboard.VERTICAL);
                d.setAlignment(TextDisplay.TextAlignment.CENTER);
                d.setShadowed(true);
                d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                        new Vector3f(s * 1.3f, s * 1.3f, s * 1.3f), new Quaternionf()));
                d.text(c(""));
            }), Vis.PACK);
        }
    }

    // ------------------------------------------------------------------------------------------------- state

    boolean revealed(int slot) { return slot >= 0 && slot < revealed.length && revealed[slot]; }

    /** Flip a cube to its game ({@code reveal}) or back to "?". Animated: a half turn with the face swap midway. */
    void flip(int slot, String gameId, boolean reveal, boolean animate) {
        if (slot < 0 || slot >= cubes.length) return;
        ids[slot] = gameId;
        revealed[slot] = reveal && gameId != null;
        ItemDisplay cube = cubes[slot];
        if (animate && cube != null && cube.isValid()) {
            spin[slot] += 90f;
            cube.setInterpolationDelay(0);
            cube.setInterpolationDuration(FLIP_TICKS);
            cube.setTransformation(cubeTransform(slot, spin[slot], 1.15f));
            flipAt[slot] = now + FLIP_TICKS;          // the face swaps when the cube is edge-on, see tick()
        } else {
            if (cube != null && cube.isValid()) cube.setItemStack(cubeItem(slot));
        }
        if (plain[slot] != null && plain[slot].isValid()) plain[slot].setItemStack(plainItem(slot));
        if (!labelsPublic) label(slot, nameText(slot));
        boolean generic = revealed[slot] && DomeCubeModels.cube(gameId) < 0;
        setVis(plain[slot], generic ? Vis.ALL : Vis.NO_PACK);
        setVis(labels[slot], generic ? Vis.ALL : Vis.LABEL);
    }

    void label(int slot, String legacyText) {
        if (slot < 0 || slot >= labels.length) return;
        TextDisplay td = labels[slot];
        if (td == null || !td.isValid()) return;
        boolean empty = legacyText == null || legacyText.isEmpty();
        td.text(c(empty ? "" : legacyText));
        td.setBackgroundColor(empty ? Color.fromARGB(0, 0, 0, 0) : Color.fromARGB(110, 0, 0, 0));
    }

    /** Reveal: the per-sector "Game / N votes" labels become visible to everyone. */
    void labelsPublic(boolean on) {
        if (labelsPublic == on) return;
        labelsPublic = on;
        generation++;
    }

    void setMultiplier(double m) {
        String value = RollCall.multiplier(m);
        int cmd = DomeCubeModels.board(m);
        for (int j = 0; j < 2; j++) {
            if (boards[j] != null && boards[j].isValid()) boards[j].setItemStack(model(cmd > 0 ? cmd : DomeCubeModels.BOARD_BLANK));
            if (boardText[j] != null && boardText[j].isValid()) boardText[j].text(c("§6§lCOIN MODIFIER\n§e§l▸ " + value + " ◂"));
            if (boardValue[j] != null && boardValue[j].isValid()) boardValue[j].text(c(cmd > 0 ? "" : "§e§l▸ " + value + " ◂"));
        }
    }

    String nameText(int slot) {
        String id = slot >= 0 && slot < ids.length ? ids[slot] : null;
        if (id == null) return "§8—";
        if (!revealed[slot]) return "§6§l?";
        return "§f§l" + McmApi.displayName(id);
    }

    // ------------------------------------------------------------------------------------------------- tick

    void tick(int totalTick) {
        now = totalTick;
        for (int i = 0; i < flipAt.length; i++) {
            if (flipAt[i] < 0 || now < flipAt[i]) continue;
            ItemDisplay cube = cubes[i];
            if (cube == null || !cube.isValid()) { flipAt[i] = -1; continue; }
            if (spin[i] % 180f != 0f) {
                // edge-on (all four sides look alike): swap the face and finish the half turn
                cube.setItemStack(cubeItem(i));
                spin[i] += 90f;
                cube.setInterpolationDelay(0);
                cube.setInterpolationDuration(FLIP_TICKS);
                cube.setTransformation(cubeTransform(i, spin[i], 1f));
                flipAt[i] = now + FLIP_TICKS;
            } else {
                flipAt[i] = -1;
            }
        }
        // the no-pack icons turn slowly, as the old wedge icons did
        if (totalTick % 3 == 0) {
            float yaw = (totalTick * 3f) % 360f;
            for (ItemDisplay d : plain) if (d != null && d.isValid()) d.setRotation(yaw, 0f);
        }
        if (totalTick % 10 == 0) syncVisibility();
    }

    /** Show / hide pack-only and no-pack-only entities per player. Cheap: only acts when something changed. */
    void syncVisibility() {
        if (world == null) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!world.equals(p.getWorld())) { seen.remove(p.getUniqueId()); continue; }
            boolean pack = McmFx.hasPack(p);
            // the entity id changes on rejoin, when the client forgot every show/hide
            long key = ((long) p.getEntityId() << 32) | ((long) generation << 2) | (pack ? 1 : 0) | (labelsPublic ? 2 : 0);
            Long old = seen.get(p.getUniqueId());
            if (old != null && old == key) continue;
            seen.put(p.getUniqueId(), key);
            for (Map.Entry<Entity, Vis> e : vis.entrySet()) {
                Entity en = e.getKey();
                if (en == null || !en.isValid()) continue;
                boolean show = switch (e.getValue()) {
                    case ALL -> true;
                    case PACK -> pack;
                    case NO_PACK -> !pack;
                    case LABEL -> labelsPublic || !pack;
                };
                if (show) p.showEntity(plugin, en); else p.hideEntity(plugin, en);
            }
        }
    }

    void clear() {
        for (Entity e : owned) if (e != null && e.isValid()) e.remove();
        owned.clear();
        vis.clear();
        seen.clear();
        labelsPublic = false;
        for (int j = 0; j < 2; j++) { boards[j] = null; boardText[j] = null; boardValue[j] = null; }
    }

    // ------------------------------------------------------------------------------------------------- helpers

    private Location loc(double x, double dy, double z) { return new Location(world, cx + x, floorY + dy, cz + z); }

    private void prepare(Display d) {
        d.setPersistent(false);
        d.addScoreboardTag(DomeArena.TAG);
        d.addScoreboardTag(tag);
        d.setBrightness(new Display.Brightness(15, 15));
        d.setViewRange(2.0f);
    }

    /** Spawned hidden; {@link #syncVisibility} shows it to the right players. */
    private void hidden(Display d) {
        prepare(d);
        d.setVisibleByDefault(false);
    }

    private <T extends Entity> T track(T e, Vis v) {
        owned.add(e);
        if (v != null) {
            e.setVisibleByDefault(false);
            vis.put(e, v);
        }
        return e;
    }

    private void setVis(Entity e, Vis v) {
        if (e == null || vis.get(e) == v) return;
        vis.put(e, v);
        generation++;
    }

    private Transformation cubeTransform(int slot, float extraDeg, float pop) {
        // face normal +X turned onto the wedge bisector, so a face looks straight out at the pods
        float yaw = (float) -g.faceAngle(slot) + (float) Math.toRadians(extraDeg);
        float s = (float) g.cubeScale * pop;
        return new Transformation(new Vector3f(), new Quaternionf().rotateY(yaw), new Vector3f(s, s, s), new Quaternionf());
    }

    private ItemStack cubeItem(int slot) {
        String id = ids[slot];
        if (id == null || !revealed[slot]) return model(DomeCubeModels.HIDDEN);
        int cmd = DomeCubeModels.cube(id);
        return cmd < 0 ? new ItemStack(Material.AIR) : model(cmd);
    }

    private ItemStack plainItem(int slot) {
        String id = ids[slot];
        if (id == null || !revealed[slot]) return new ItemStack(Material.AIR);
        return new ItemStack(DomeArena.iconFor(id));
    }

    private static ItemStack model(int cmd) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.setCustomModelData(cmd);
            it.setItemMeta(meta);
        }
        return it;
    }

    /** Horizontal beam of square section from (x0,z0) to (x1,z1) at height y. */
    private void beam(double x0, double y, double z0, double x1, double z1, float t, Material m) {
        double dx = x1 - x0, dz = z1 - z0;
        float len = (float) Math.hypot(dx, dz);
        if (len < 0.05f) return;
        Quaternionf q = new Quaternionf().rotateY((float) -Math.atan2(dz, dx));
        Vector3f tr = new Vector3f(0, -t / 2f, -t / 2f).rotate(q);
        BlockData data = m.createBlockData();
        owned.add(world.spawn(loc(x0, y, z0), BlockDisplay.class, d -> {
            prepare(d);
            d.setBlock(data);
            d.setTransformation(new Transformation(tr, q, new Vector3f(len, t, t), new Quaternionf()));
        }));
    }

    /** Vertical post of height h standing on (x, y, z). */
    private void post(double x, double y, double z, double h, float t, double angle) {
        Quaternionf q = new Quaternionf().rotateY((float) -angle);
        Vector3f tr = new Vector3f(-t / 2f, 0, -t / 2f).rotate(q);
        BlockData data = Material.WHITE_CONCRETE.createBlockData();
        owned.add(world.spawn(loc(x, y, z), BlockDisplay.class, d -> {
            prepare(d);
            d.setBlock(data);
            d.setTransformation(new Transformation(tr, q, new Vector3f(t, (float) h, t), new Quaternionf()));
        }));
    }

    /** A block of size s centred on (x, y, z). */
    private void block(double x, double y, double z, double angle, float s, BlockData data, boolean centred) {
        Quaternionf q = new Quaternionf().rotateY((float) -angle);
        Vector3f tr = centred ? new Vector3f(-s / 2f, -s / 2f, -s / 2f).rotate(q) : new Vector3f();
        owned.add(world.spawn(loc(x, y, z), BlockDisplay.class, d -> {
            prepare(d);
            d.setBlock(data);
            d.setTransformation(new Transformation(tr, q, new Vector3f(s, s, s), new Quaternionf()));
        }));
    }
}
