package com.mcm.games.race;

import com.mcm.games.race.model.MapFeatures;
import com.mcm.games.race.model.MapFeatures.Box;
import com.mcm.games.race.model.MapFeatures.Gate;
import com.mcm.games.race.model.MapFeatures.Mover;
import com.mcm.games.race.model.MapFeatures.Part;
import com.mcm.games.race.model.MapFeatures.Toggle;
import com.mcm.games.race.model.MapFeatures.Zone;
import com.mcm.games.race.model.TgMapData;
import com.mcm.games.race.model.TgMapData.Placement;
import com.mcm.games.race.model.TgMapData.Pos;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Live side of {@link MapFeatures} for one round: movers (block displays for plain boxes, item displays with the pack's
 * custom models for {@link Part}s; animated from GO, frozen at their rest pose before, hit-tested by the game every tick),
 * timed block toggles, boost / slow zone visuals, and the per-player glowing "next checkpoint" markers of a mandatory course.
 * {@link #stop} removes every display and restores every toggled / barrier cell to the generator's frame-0 state.
 * Main thread only. Cost: one transformation update per display every {@link #EVERY} ticks, a distance pre-check per mover
 * and racer, block writes only on frame changes.
 *
 * <p>Smoothness: every display uses interpolation over {@link #EVERY} ticks and is sent the pose {@code EVERY} ticks ahead,
 * so the client moves it continuously (no per-tick teleports, no snapping at the ends of a slider: its easing is smoothstep).
 * The hit test samples the same analytic pose ({@link Mover#hits}), so collision follows the visual exactly; only the optional
 * solid barrier blocks are quantised to cells.
 */
final class FeatureRuntime {
    static final int EVERY = 2;                 // display update interval (ticks); interpolation over the same time
    private static final float GLOW_RANGE = 3f; // view range multiplier (x 64 blocks)

    /** One display of a mover: a plain box (block display) or a custom-model part (item display). */
    private static final class Vis {
        final Display d; final Box box; final Part part;
        Transformation sent;                    // last pose sent: a stationary object gets NO update (no interpolation restart)
        Vis(Display d, Box box, Part part) { this.d = d; this.box = box; this.part = part; }
    }

    /**
     * Poses equal to within float noise (a held object must NOT be re-sent: Paper forces the interpolation-delay data item
     * dirty on every setInterpolationDelay, and a delay-only packet makes the client restart its LAST interpolation, i.e.
     * the display snaps back to the previous pose and slides in again every update). Compared component-wise: the old
     * quaternion test {@code |dot| > 1f - 1e-9f} was always {@code > 1.0f} in float arithmetic (1f - 1e-9f == 1f), so it was
     * false for every identical pair (identity: dot == 1.0) and nothing was ever treated as held.
     */
    private static boolean sameXf(Transformation a, Transformation b) {
        return a.getTranslation().equals(b.getTranslation(), 1e-4f) && a.getScale().equals(b.getScale(), 1e-4f)
                && sameRot(a.getLeftRotation(), b.getLeftRotation()) && sameRot(a.getRightRotation(), b.getRightRotation());
    }

    /** q and -q are the same rotation. */
    private static boolean sameRot(Quaternionf a, Quaternionf b) {
        return a.equals(b, 1e-5f) || a.equals(new Quaternionf(-b.x, -b.y, -b.z, -b.w), 1e-5f);
    }

    /** Result of a mover hit test: the mover and the nearest hazard point (map-local), if known. */
    record HitResult(Mover mover, double[] point) {}

    private final World w;
    private final MapFeatures f;
    private final MapPlacer placer;
    private final Plugin plugin;
    private final int ox, oy, oz;
    private final TgMapData data;
    private final List<List<Vis>> displays = new ArrayList<>();
    private final List<List<Display>> zoneDisplays = new ArrayList<>();
    private final boolean[] zoneOn;                 // zone visuals as last sent (they spawn at full size = on)
    private final List<Set<Long>> barrier = new ArrayList<>();
    private final int[] frame;
    private final boolean[] warned;
    private final List<List<Placement>> pending = new ArrayList<>();
    private final double[] lastAngle;
    private final boolean[] lastClosedWarn;
    private final List<Entity> entities;
    private long t;
    /** Direction arrows: [chevron][arm] block displays plus the optional label. */
    private final List<ArrowVis> arrowVis = new ArrayList<>();
    private static final int CHEV = 3;
    private static final int ARROW_PERIOD = 48;
    private static final class ArrowVis {
        final MapFeatures.Arrow a; final BlockDisplay[][] arms = new BlockDisplay[CHEV][2]; TextDisplay label;
        ArrowVis(MapFeatures.Arrow a) { this.a = a; }
    }
    /** Traps: tick the trap was set off (-1 idle), tick it dropped (-1 standing). */
    private final long[] trapArmed, trapDropped;
    private final List<FallingBlock> falling = new ArrayList<>();
    private final List<Long> fallingAt = new ArrayList<>();
    /** Course markers: [0..N-1] = checkpoints by index in the sorted list, [N] = the lap line. */
    private final List<List<Display>> markers = new ArrayList<>();
    private final Map<UUID, Set<Integer>> markerShown = new HashMap<>();
    private final List<MapFeatures.Checkpoint> sortedCp = new ArrayList<>();
    /** Signal lamps: last shown state (0 red, 1 amber, 2 green; -1 = nothing set yet). */
    private final int[] lampShown;

    FeatureRuntime(World w, int slot, MapFeatures f, MapPlacer placer, TgMapData data, List<Entity> entities, Plugin plugin) {
        this.w = w; this.f = f; this.placer = placer; this.data = data; this.entities = entities; this.plugin = plugin;
        ox = placer.ox(slot); oy = placer.oy(); oz = placer.oz(slot);
        frame = new int[f.toggles.size()];
        warned = new boolean[f.toggles.size()];
        lastAngle = new double[f.movers.size()];
        lastClosedWarn = new boolean[f.movers.size()];
        for (int i = 0; i < f.toggles.size(); i++) pending.add(new ArrayList<>());
        trapArmed = new long[f.traps.size()];
        trapDropped = new long[f.traps.size()];
        java.util.Arrays.fill(trapArmed, -1);
        java.util.Arrays.fill(trapDropped, -1);
        zoneOn = new boolean[f.zones.size()];
        java.util.Arrays.fill(zoneOn, true);
        lampShown = new int[f.lamps.size()];
        java.util.Arrays.fill(lampShown, -1);
        sortedCp.addAll(f.checkpoints);
        sortedCp.sort((a, b) -> Integer.compare(a.order(), b.order()));
    }

    MapFeatures features() { return f; }

    // ------------------------------------------------------------------ setup

    /** Pre-round: displays at their rest pose (t = 0), toggles at frame 0, indicators off. */
    void begin() {
        for (int i = 0; i < f.movers.size(); i++) {
            Mover m = f.movers.get(i);
            List<Vis> l = new ArrayList<>();
            Location at = new Location(w, ox + m.px(), oy + m.py(), oz + m.pz(), 0f, 0f);
            for (Box b : m.boxes()) {
                if (b.block() == null) continue;                       // hazard-only box: invisible
                BlockData bd = placer.data(b.block());
                BlockDisplay d = w.spawn(at, BlockDisplay.class, e -> {
                    e.addScoreboardTag(RaceGame.ENT_TAG);
                    e.setPersistent(false);
                    e.setBlock(bd);
                    e.setViewRange(GLOW_RANGE);
                    e.setInterpolationDelay(0);
                    e.setInterpolationDuration(EVERY);
                    e.setGlowColorOverride(Color.RED);
                });
                Vis v = new Vis(d, b, null);
                d.setTransformation(transform(m, v, 0, false, 1.0));
                l.add(v);
                entities.add(d);
            }
            for (Part p : m.fx().parts()) {
                ItemDisplay d = spawnPart(at, p);
                Vis v = new Vis(d, null, p);
                d.setTransformation(transform(m, v, 0, false, p.warnOnly() ? 0.0 : 1.0));
                l.add(v);
                entities.add(d);
            }
            displays.add(l);
            barrier.add(new HashSet<>());
            lastAngle[i] = m.angle(0);
            if (m.solid()) placeBarrier(i, 0);
        }
        buildArrows();
        for (Zone z : f.zones) {
            List<Display> l = new ArrayList<>();
            for (Part p : z.parts()) {
                ItemDisplay d = spawnPart(new Location(w, ox + p.x(), oy + p.y(), oz + p.z()), p);
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf().rotateY((float) Math.toRadians(p.yaw())),
                        new Vector3f((float) p.sx(), (float) p.sy(), (float) p.sz()), new Quaternionf()));
                l.add(d);
                entities.add(d);
            }
            zoneDisplays.add(l);
        }
        for (int i = 0; i < f.toggles.size(); i++) { frame[i] = 0; setIndicators(f.toggles.get(i), false); }
        lamps(0);
        buildMarkers();
    }

    private ItemDisplay spawnPart(Location at, Part p) {
        Material mat = Material.matchMaterial(p.base());
        if (mat == null || !mat.isItem()) mat = Material.STICK;
        ItemStack it = new ItemStack(mat);
        if (p.model() > 0) {
            ItemMeta meta = it.getItemMeta();
            meta.setCustomModelData(p.model());
            it.setItemMeta(meta);
        }
        return w.spawn(at, ItemDisplay.class, e -> {
            e.addScoreboardTag(RaceGame.ENT_TAG);
            e.setPersistent(false);
            e.setItemStack(it);
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            e.setViewRange(GLOW_RANGE);
            e.setBrightness(new Display.Brightness(15, 15));       // always lit: readable under trees and at dusk
            e.setInterpolationDelay(0);
            e.setInterpolationDuration(EVERY);
            e.setGlowColorOverride(Color.fromRGB(255, 70, 40));
        });
    }

    // ------------------------------------------------------------------ tick

    /** One tick of the running phase; {@code ticks} = ticks since GO; {@code near} = racer locations (sounds). */
    void tick(long ticks, List<Location> near, java.util.function.Predicate<BoundingBox> occupied) {
        t = ticks;
        if (t % EVERY == 0) {
            for (int i = 0; i < f.movers.size(); i++) {
                Mover m = f.movers.get(i);
                List<Vis> l = displays.get(i);
                double tt = t + EVERY;                      // the client interpolates towards the pose EVERY ticks ahead
                boolean fxOn = m.fx() != MapFeatures.Fx.NONE;
                double toBite = fxOn ? m.ticksToBite(tt) : 1e9;
                double warnTicks = m.fx().warnTicks();
                boolean warn = fxOn && m.ticksToBite(t) <= warnTicks;
                boolean extended = m.motion() == MapFeatures.Motion.SLIDER && m.extension(tt) > 0.02;
                double grow = Math.max(warn ? 1.0 - Math.max(0, Math.min(1, m.ticksToBite(tt) / warnTicks)) : 0.0, m.extension(tt));   // continuous: no snap at the ends of the travel
                for (Vis v : l) {
                    if (!v.d.isValid()) continue;
                    Transformation nt = transform(m, v, tt, true, v.part != null && v.part.warnOnly() ? grow : 1.0);
                    if (v.sent != null && sameXf(v.sent, nt)) continue;        // held pose: send nothing
                    v.sent = nt;
                    v.d.setInterpolationDelay(0);
                    v.d.setTransformation(nt);
                }
                if (fxOn) telegraphFx(i, m, near, l, warn, extended);
                else telegraph(i, m, near, l);
                if (m.solid()) placeBarrier(i, t);
            }
            for (int i = 0; i < f.zones.size(); i++) {
                Zone z = f.zones.get(i);
                boolean on = z.on(t + EVERY);
                boolean was = zoneOn[i];
                zoneOn[i] = on;
                for (int k = 0; k < z.parts().size() && on != was; k++) {      // only on a change: a delay-only packet replays the last step
                    Display d = zoneDisplays.get(i).get(k);
                    if (!d.isValid()) continue;
                    Part p = z.parts().get(k);
                    double sc = on ? 1.0 : 0.0;
                    d.setInterpolationDelay(0);
                    d.setTransformation(new Transformation(new Vector3f(), new Quaternionf().rotateY((float) Math.toRadians(p.yaw())),
                            new Vector3f((float) (p.sx() * sc), (float) (p.sy() * sc), (float) (p.sz() * sc)), new Quaternionf()));
                }
                if (z.kind() == MapFeatures.ZoneKind.BOOST && t % 10 == 0) boostParticles(z, near);
            }
        }
        if (t % EVERY == 0) animateArrows(near);
        for (int i = 0; i < f.toggles.size(); i++) {
            Toggle g = f.toggles.get(i);
            int fr = g.frameAt(t);
            if (fr != frame[i]) {
                frame[i] = fr;
                pending.get(i).clear();
                pending.get(i).addAll(g.frames().get(fr).blocks());
                Pos c = g.indicators().isEmpty() ? (g.frames().get(fr).blocks().isEmpty() ? null : toPos(g.frames().get(fr).blocks().get(0))) : g.indicators().get(0);
                if (c != null && g.sound() != null) sound(c.x() + 0.5, c.y() + 0.5, c.z() + 0.5, g.sound(), near, 1.0f);
            }
            if (!pending.get(i).isEmpty()) apply(pending.get(i), occupied);
            boolean warn = g.warning(t);
            if (warn != warned[i]) { warned[i] = warn; setIndicators(g, warn); }
        }
        lamps(t);
        traps(near, occupied);
    }

    // ------------------------------------------------------------------ direction arrows

    private static String arrowBlock(String style) {
        return switch (style) { case "easy" -> "minecraft:lime_concrete"; case "hard" -> "minecraft:red_concrete"; case "merge" -> "minecraft:cyan_concrete";
            case "turn" -> "minecraft:orange_concrete"; default -> "minecraft:white_concrete"; };
    }

    private static Color arrowGlow(String style) {
        return switch (style) { case "easy" -> Color.fromRGB(80, 255, 80); case "hard" -> Color.fromRGB(255, 60, 60); case "merge" -> Color.fromRGB(60, 240, 255);
            case "turn" -> Color.fromRGB(255, 170, 0); default -> Color.WHITE; };
    }

    private static String arrowText(String style) {
        return switch (style) { case "easy" -> "§a§l"; case "hard" -> "§c§l"; case "merge" -> "§b§l"; case "turn" -> "§6§l"; default -> "§f§l"; };
    }

    private void buildArrows() {
        for (MapFeatures.Arrow a : f.arrows) {
            ArrowVis av = new ArrowVis(a);
            BlockData bd = placer.data(arrowBlock(a.style()));
            Location at = new Location(w, ox + a.x(), oy + a.baseY(), oz + a.z(), 0f, 0f);      // per-arrow height (lanes on several levels)
            for (int k = 0; k < CHEV; k++)
                for (int arm = 0; arm < 2; arm++) {
                    BlockDisplay d = w.spawn(at, BlockDisplay.class, e -> {
                        e.addScoreboardTag(RaceGame.ENT_TAG);
                        e.setPersistent(false);
                        e.setBlock(bd);
                        e.setViewRange(GLOW_RANGE);
                        e.setBrightness(new Display.Brightness(15, 15));
                        e.setGlowing(true);
                        e.setGlowColorOverride(arrowGlow(a.style()));
                        e.setInterpolationDelay(0);
                        e.setInterpolationDuration(EVERY);
                    });
                    d.setTransformation(arrowArm(a, 0, 0.0, arm == 0 ? 1 : -1));
                    av.arms[k][arm] = d;
                    entities.add(d);
                }
            if (a.label() != null && !a.label().isEmpty()) {
                av.label = w.spawn(new Location(w, ox + a.x(), oy + a.baseY() + 2.37, oz + a.z()), TextDisplay.class, e -> {
                    e.addScoreboardTag(RaceGame.ENT_TAG);
                    e.setPersistent(false);
                    e.setText(arrowText(a.style()) + a.label());
                    e.setBillboard(Display.Billboard.CENTER);
                    e.setViewRange(GLOW_RANGE);
                    e.setBrightness(new Display.Brightness(15, 15));
                    e.setBackgroundColor(Color.fromARGB(150, 0, 0, 0));
                    e.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(3f, 3f, 3f), new Quaternionf()));
                });
                entities.add(av.label);
            }
            arrowVis.add(av);
        }
    }

    /** One arm of a chevron: tip at {@code offset} along the arrow direction, scale 0..1 (0 = invisible), sgn = left / right arm. */
    private static Transformation arrowArm(MapFeatures.Arrow a, double offset, double scale, int sgn) {
        double L = Math.max(0.01, a.size() * 0.8 * scale), th = Math.max(0.01, 0.7 * scale), hgt = 0.09;
        double ang = Math.toRadians(38);
        double dx = a.dx(), dz = a.dz(), px = -dz, pz = dx;
        double ux = -Math.cos(ang) * dx + sgn * Math.sin(ang) * px, uz = -Math.cos(ang) * dz + sgn * Math.sin(ang) * pz;
        double cx = dx * offset + ux * L / 2, cz = dz * offset + uz * L / 2;
        Quaternionf q = new Quaternionf().rotateY((float) Math.atan2(-uz, ux));
        Vector3f sc = new Vector3f((float) L, (float) hgt, (float) th);
        Vector3f half = new Vector3f(sc).mul(0.5f);
        q.transform(half);
        return new Transformation(new Vector3f((float) cx - half.x, -half.y, (float) cz - half.z), q, sc, new Quaternionf());
    }

    /** Per racer: which arrows they have already driven past (hidden for them only). */
    private final Map<UUID, boolean[]> arrowHidden = new HashMap<>();

    private void arrowShow(Player p, ArrowVis av, boolean show) {
        for (BlockDisplay[] c : av.arms) for (BlockDisplay d : c) if (d != null && d.isValid()) { if (show) p.showEntity(plugin, d); else p.hideEntity(plugin, d); }
        if (av.label != null && av.label.isValid()) { if (show) p.showEntity(plugin, av.label); else p.hideEntity(plugin, av.label); }
    }

    /** Hide every arrow this racer has driven past (map-local position lx, lz): along the arrow beyond 1.5 blocks, within 16 sideways, 22 blocks. */
    void arrowsStep(Player p, double lx, double lz) {
        if (arrowVis.isEmpty()) return;
        boolean[] h = arrowHidden.computeIfAbsent(p.getUniqueId(), k -> new boolean[arrowVis.size()]);
        for (int i = 0; i < arrowVis.size(); i++) {
            if (h[i]) continue;
            MapFeatures.Arrow a = arrowVis.get(i).a;
            double dx = lx - a.x(), dz = lz - a.z();
            if (dx * dx + dz * dz > 22 * 22) continue;
            double along = dx * a.dx() + dz * a.dz(), lat = Math.abs(-dx * a.dz() + dz * a.dx());
            if (along > 1.5 && lat < 16) { h[i] = true; arrowShow(p, arrowVis.get(i), false); }
        }
    }

    /** Show every arrow again (new lap / respawn: the ones already behind the racer are hidden again on the next step). */
    void arrowsReset(Player p) {
        boolean[] h = arrowHidden.get(p.getUniqueId());
        if (h == null) return;
        for (int i = 0; i < h.length && i < arrowVis.size(); i++) if (h[i]) { h[i] = false; arrowShow(p, arrowVis.get(i), true); }
    }

    /** Marching chevrons: each chevron travels along the arrow direction and fades in / out (scale) so the wrap is invisible. */
    private void animateArrows(List<Location> near) {
        if (arrowVis.isEmpty()) return;
        for (ArrowVis av : arrowVis) {
            MapFeatures.Arrow a = av.a;
            Location c = new Location(w, ox + a.x(), oy + a.baseY(), oz + a.z());
            boolean any = false;
            for (Location p : near) if (p.getWorld() == w && p.distanceSquared(c) < 120 * 120) { any = true; break; }
            if (!any) continue;
            double spacing = a.size() * 1.15, span = spacing * CHEV;
            for (int k = 0; k < CHEV; k++) {
                double frac = (((t + EVERY) / (double) ARROW_PERIOD) + k / (double) CHEV) % 1.0;
                double scale = Math.min(1.0, Math.sin(Math.PI * frac) * 1.6);
                double tip = -span / 2.0 + frac * span;
                for (int arm = 0; arm < 2; arm++) {
                    BlockDisplay d = av.arms[k][arm];
                    if (d == null || !d.isValid()) continue;
                    d.setInterpolationDelay(0);
                    d.setTransformation(arrowArm(a, tip, scale, arm == 0 ? 1 : -1));
                }
            }
        }
    }

    // ------------------------------------------------------------------ signal lamps

    /** Is the rotor's bar lined up with the lane direction (within the window) at tick t? */
    static boolean barOpen(Mover m, MapFeatures.Lamp l, double t) {
        double[] a = m.toMap(t, 0, 0, 0), b = m.toMap(t, 1, 0, 0);
        double bx = b[0] - a[0], bz = b[2] - a[2], bl = Math.sqrt(bx * bx + bz * bz);
        if (bl < 1e-9) return true;
        double cos = Math.abs(bx * l.dirX() + bz * l.dirZ()) / bl;
        return cos >= Math.cos(Math.toRadians(l.window()));
    }

    /** 0 red, 1 amber, 2 green: what the gate will look like when a boat that sees the lamp now arrives (lead ticks later). */
    static int lampState(Mover m, MapFeatures.Lamp l, double t) {
        boolean o1 = barOpen(m, l, t + l.lead()), o2 = barOpen(m, l, t + l.lead() + l.amber());
        return o1 ? (o2 ? 2 : 1) : 0;
    }

    private void lamps(long tick) {
        for (int i = 0; i < f.lamps.size(); i++) {
            MapFeatures.Lamp l = f.lamps.get(i);
            Mover m = null;
            for (Mover mv : f.movers) if (mv.name().equals(l.mover())) { m = mv; break; }
            if (m == null) continue;
            int st = lampState(m, l, tick);
            if (st == lampShown[i]) continue;
            lampShown[i] = st;
            paintLamp(l, st);
            if (plugin.getConfig().getBoolean("debug-hits", false)) plugin.getLogger().info("Race lamp: " + l.name() + " " + new String[]{"red", "amber", "green"}[st] + " tick " + tick);
        }
    }

    private void paintLamp(MapFeatures.Lamp l, int st) {
        for (int k = 0; k < 3; k++) {
            TgMapData.Region r = l.cells().get(k);
            for (int x = r.minX(); x <= r.maxX(); x++) for (int y = r.minY(); y <= r.maxY(); y++) for (int z = r.minZ(); z <= r.maxZ(); z++) {
                String b = k == st ? l.lit().get(k) : data.blocks.get(x, y, z);
                w.getBlockAt(ox + x, oy + y, oz + z).setBlockData(placer.data(b == null ? "air" : b), false);
            }
        }
    }

    /** Chevron particles drifting along a boost gate's direction so the pad reads from afar (only when a racer is near). */
    private void boostParticles(Zone z, List<Location> near) {
        Gate g = z.gate();
        Location c = new Location(w, ox + g.cx(), oy + 1.3, oz + g.cz());
        boolean any = false;
        for (Location p : near) if (p.getWorld() == w && p.distanceSquared(c) < 60 * 60) { any = true; break; }
        if (!any) return;
        for (int k = -2; k <= 2; k++) {
            double lat = k * g.halfW() * 0.4;
            double px = g.cx() - g.dirZ() * lat, pz = g.cz() + g.dirX() * lat;
            w.spawnParticle(Particle.END_ROD, ox + px, oy + 1.4, oz + pz, 0, g.dirX() * 0.6, 0.0, g.dirZ() * 0.6, 1.0);
        }
    }

    // ------------------------------------------------------------------ course markers (per-player glow)

    /** Build the glowing arch of every checkpoint and the lap line; all hidden by default (shown per player). */
    private void buildMarkers() {
        if (f.course == null || !f.course.mandatory()) return;
        // ring markers (MapFeatures.markerRings): no displays, the rim is drawn with per-player particles (markerParticles)
        for (MapFeatures.Checkpoint c : sortedCp) markers.add(c.gate() == null || f.markerRings.containsKey(c.order()) ? List.of()
                : markerFor(c.gate(), Color.fromRGB(255, 200, 0), "minecraft:glowstone", "minecraft:yellow_stained_glass"));
        if (f.course.lapLine() != null) markers.add(f.markerRings.containsKey(0) ? List.of()
                : markerFor(f.course.lapLine(), Color.fromRGB(80, 255, 120), "minecraft:sea_lantern", "minecraft:lime_stained_glass"));
    }

    private List<Display> markerFor(Gate g, Color glow, String post, String beam) {
        List<Display> out = new ArrayList<>();
        double lx = -g.dirZ(), lz = g.dirX();                               // lateral unit vector
        float phi = (float) Math.atan2(-g.dirX(), -g.dirZ());
        double hw = g.halfW();
        double height = 8;
        for (int s = -1; s <= 1; s += 2) {
            double cx = g.cx() + lx * (hw - 0.5) * s, cz = g.cz() + lz * (hw - 0.5) * s;
            out.add(markerBlock(cx, g.y0(), cz, 1.0, height, 1.0, phi, post, glow, false));
        }
        out.add(markerBlock(g.cx(), g.y0() + height - 0.6, g.cz(), 2 * hw, 0.6, 0.6, phi, beam, glow, true));
        return out;
    }

    /** One glowing block display centred horizontally at (cx, y0 .. y0+sy, cz) in map-local coordinates. */
    private BlockDisplay markerBlock(double cx, double y0, double cz, double sx, double sy, double sz, float phi, String block, Color glow, boolean beam) {
        Quaternionf rot = new Quaternionf().rotateY(phi);
        Vector3f half = new Vector3f((float) sx / 2f, 0f, (float) sz / 2f);
        rot.transform(half);
        Location at = new Location(w, ox + cx, oy + y0, oz + cz);
        BlockData bd = placer.data(block);
        BlockDisplay d = w.spawn(at, BlockDisplay.class, e -> {
            e.addScoreboardTag(RaceGame.ENT_TAG);
            e.setPersistent(false);
            e.setBlock(bd);
            e.setVisibleByDefault(false);
            e.setViewRange(6f);                                    // owner: no glow outline on checkpoint markers
            e.setBrightness(new Display.Brightness(15, 15));
            e.setTransformation(new Transformation(new Vector3f(-half.x, 0f, -half.z), rot, new Vector3f((float) sx, (float) sy, (float) sz), new Quaternionf()));
        });
        entities.add(d);
        return d;
    }

    /** Number of marker slots (checkpoint gates + lap line). */
    int markerCount() { return markers.size(); }

    /** Marker slots (indices) of every gate of checkpoint order {@code order} (alternates), or the lap line when order is past the last one. */
    java.util.Set<Integer> markersFor(int order) {
        java.util.Set<Integer> out = new java.util.LinkedHashSet<>();
        for (int i = 0; i < sortedCp.size(); i++) if (sortedCp.get(i).order() == order) out.add(i);
        if (out.isEmpty() && order > 0 && f.course != null && f.course.lapLine() != null) out.add(sortedCp.size());
        return out;
    }

    /** Show exactly these marker slots to this player (empty = none). */
    void showMarkers(Player p, java.util.Set<Integer> want) {
        if (markers.isEmpty()) return;
        java.util.Set<Integer> cur = markerShown.getOrDefault(p.getUniqueId(), java.util.Set.of());
        if (cur.equals(want)) return;
        for (int i : cur) if (!want.contains(i) && i >= 0 && i < markers.size()) for (Display d : markers.get(i)) if (d.isValid()) p.hideEntity(plugin, d);
        for (int i : want) if (!cur.contains(i) && i >= 0 && i < markers.size()) for (Display d : markers.get(i)) if (d.isValid()) p.showEntity(plugin, d);
        markerShown.put(p.getUniqueId(), new java.util.HashSet<>(want));
    }

    void showMarker(Player p, int idx) { showMarkers(p, idx < 0 ? java.util.Set.of() : java.util.Set.of(idx)); }

    /** Particles on the top beam of the shown gates, for this player only. */
    void markerParticles(Player p) {
        for (int idx : markerShown.getOrDefault(p.getUniqueId(), java.util.Set.of())) {
            double[] ring = f.markerRings.get(idx < sortedCp.size() ? sortedCp.get(idx).order() : 0);
            if (ring != null) { ringParticles(p, ring, idx >= sortedCp.size()); continue; }
            Gate g = idx < sortedCp.size() ? sortedCp.get(idx).gate() : (f.course == null ? null : f.course.lapLine());
            if (g == null) continue;
            double lx = -g.dirZ(), lz = g.dirX();
            boolean last = idx >= sortedCp.size();
            Particle.DustOptions dust = new Particle.DustOptions(last ? Color.fromRGB(80, 255, 120) : Color.fromRGB(255, 200, 0), 1.6f);
            int n = Math.max(3, (int) (g.halfW() * 2 / 2.2));
            for (int k = 0; k <= n; k++) {
                double off = (k / (double) n * 2 - 1) * (g.halfW() - 0.4);
                p.spawnParticle(Particle.DUST, ox + g.cx() + lx * off, oy + g.y0() + 7.7, oz + g.cz() + lz * off, 1, 0, 0, 0, 0, dust);
            }
        }
    }

    /**
     * Next-ring highlight for one player: end-rod sparks around the rim of the ring {cx, cy, cz, nx, ny, nz, r} (map-local) and a faint
     * guide line of dust every 6 blocks from 8 to 40 blocks ahead of the player towards the ring centre.
     */
    private void ringParticles(Player p, double[] ring, boolean lap) {
        double cx = ring[0], cy = ring[1], cz = ring[2], r = ring[6] + 0.7;
        double nx = ring[3], ny = ring[4], nz = ring[5], nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nl < 1e-6) { nx = 0; ny = 0; nz = 1; nl = 1; }
        nx /= nl; ny /= nl; nz /= nl;
        double ax = Math.abs(ny) < 0.9 ? 0 : 1, ay = Math.abs(ny) < 0.9 ? 1 : 0;          // u = n x a, v = n x u
        double ux = ny * 0 - nz * ay, uy = nz * ax - nx * 0, uz = nx * ay - ny * ax, ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux /= ul; uy /= ul; uz /= ul;
        double vx = ny * uz - nz * uy, vy = nz * ux - nx * uz, vz = nx * uy - ny * ux;
        int n = Math.max(24, (int) (r * 3));
        double phase = (t % 40) / 40.0 * 2 * Math.PI / n;
        for (int k = 0; k < n; k++) {
            double a = phase + k * 2 * Math.PI / n, c = Math.cos(a) * r, sn = Math.sin(a) * r;
            p.spawnParticle(lap ? Particle.HAPPY_VILLAGER : Particle.END_ROD, ox + cx + c * ux + sn * vx, oy + cy + c * uy + sn * vy, oz + cz + c * uz + sn * vz, 1, 0, 0, 0, 0);
        }
        Location e = p.getEyeLocation();
        double dx = ox + cx - e.getX(), dy = oy + cy - e.getY(), dz = oz + cz - e.getZ(), d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d < 14) return;
        Particle.DustOptions dust = new Particle.DustOptions(lap ? Color.fromRGB(80, 255, 120) : Color.fromRGB(120, 230, 255), 1.3f);
        for (double s = 8; s <= Math.min(40, d - 4); s += 6)
            p.spawnParticle(Particle.DUST, e.getX() + dx / d * s, e.getY() + dy / d * s, e.getZ() + dz / d * s, 1, 0, 0, 0, 0, dust);
    }

    void clearMarkerViewer(UUID id) { markerShown.remove(id); }

    // ------------------------------------------------------------------ traps

    /**
     * Traps (Ticket Gates couplings): a racer's feet in the trigger sets it off - a creak (anvil land sound, low pitch)
     * and a few dust particles; delayTicks later the cells turn to air and the block falls (visual only, removed before
     * it lands); restoreTicks after that the generator blocks come back once nobody stands in them.
     */
    private void traps(List<Location> near, java.util.function.Predicate<BoundingBox> occupied) {
        for (int i = 0; i < f.traps.size(); i++) {
            MapFeatures.Trap tr = f.traps.get(i);
            Pos c = tr.gone().get(0);
            if (trapArmed[i] < 0 && trapDropped[i] < 0) {
                for (Location p : near) {
                    if (p.getWorld() != w) continue;
                    if (tr.trigger().contains(p.getX() - ox, p.getY() - oy, p.getZ() - oz)) {
                        trapArmed[i] = t;
                        sound(c.x() + 0.5, c.y() + 0.5, c.z() + 0.5, tr.warnSound(), near, 0.6f);
                        w.spawnParticle(org.bukkit.Particle.BLOCK, ox + c.x() + 0.5, oy + c.y() + 1.0, oz + c.z() + 0.5, 12, 0.3, 0.05, 0.3,
                                placer.data(data.blocks.get(c.x(), c.y(), c.z()) == null ? "anvil" : data.blocks.get(c.x(), c.y(), c.z())));
                        break;
                    }
                }
            } else if (trapArmed[i] >= 0 && t - trapArmed[i] >= tr.delayTicks()) {
                trapArmed[i] = -1;
                trapDropped[i] = t;
                for (Pos p : tr.gone()) w.getBlockAt(ox + p.x(), oy + p.y(), oz + p.z()).setType(Material.AIR, false);
                if (tr.falling() != null) {
                    @SuppressWarnings("deprecation")
                    FallingBlock fb = w.spawnFallingBlock(new Location(w, ox + c.x() + 0.5, oy + c.y(), oz + c.z() + 0.5), placer.data(tr.falling()));
                    fb.addScoreboardTag(RaceGame.ENT_TAG);
                    fb.setPersistent(false);
                    fb.setDropItem(false);
                    fb.setCancelDrop(true);
                    fb.setHurtEntities(false);
                    falling.add(fb);
                    fallingAt.add(t);
                    entities.add(fb);
                }
                sound(c.x() + 0.5, c.y() + 0.5, c.z() + 0.5, tr.dropSound(), near, 1.0f);
            } else if (trapDropped[i] >= 0 && t - trapDropped[i] >= tr.restoreTicks()) {
                boolean busy = false;
                for (Pos p : tr.gone()) {
                    int wx = ox + p.x(), wy = oy + p.y(), wz = oz + p.z();
                    if (occupied.test(new BoundingBox(wx, wy, wz, wx + 1, wy + 2, wz + 1))) { busy = true; break; }
                }
                if (!busy) { restoreTrap(tr); trapDropped[i] = -1; }
            }
        }
        for (int k = falling.size() - 1; k >= 0; k--)
            if (t - fallingAt.get(k) >= 8 || !falling.get(k).isValid()) {
                if (falling.get(k).isValid()) falling.get(k).remove();
                falling.remove(k); fallingAt.remove(k);
            }
    }

    private void restoreTrap(MapFeatures.Trap tr) {
        for (Pos p : tr.gone()) {
            String b = data.blocks.get(p.x(), p.y(), p.z());
            w.getBlockAt(ox + p.x(), oy + p.y(), oz + p.z()).setBlockData(placer.data(b == null ? "air" : b), false);
        }
    }

    // ------------------------------------------------------------------ hit test

    /** Is a mover hit by a sphere moving from (x0,y0,z0) to (x1,y1,z1) (local coordinates) this tick? Returns it or null. */
    HitResult hit(double x0, double y0, double z0, double x1, double y1, double z1, double r) { return hit(x0, y0, z0, x1, y1, z1, r, false); }

    /** As above; {@code immuneOnly}: the racer is in the respawn grace period, only movers with {@code ignore-immunity} (pits) count. */
    HitResult hit(double x0, double y0, double z0, double x1, double y1, double z1, double r, boolean immuneOnly) {
        double len = Math.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0) + (z1 - z0) * (z1 - z0));
        int n = Math.max(1, (int) Math.ceil(len / 0.4));
        for (Mover m : f.movers) {
            if (immuneOnly && !m.fx().ignoreImmunity()) continue;
            double reach = m.reach() + r + len + 1;
            double dx = x1 - m.px(), dy = y1 - m.py(), dz = z1 - m.pz();
            if (dx * dx + dy * dy + dz * dz > reach * reach) continue;
            for (int k = 0; k <= n; k++) {
                double u = k / (double) n;
                double sx = x0 + (x1 - x0) * u, sy = y0 + (y1 - y0) * u, sz = z0 + (z1 - z0) * u;
                // the pose the players saw: the display trails the model by up to one update
                if (m.hits(t - 1 + u, sx, sy, sz, r)) return new HitResult(m, m.nearest(t - 1 + u, sx, sy, sz, r));
            }
        }
        return null;
    }

    long ticks() { return t; }

    /** Remove displays, restore toggled and barrier cells to the generator's blocks. */
    void stop() {
        for (List<Vis> l : displays) for (Vis v : l) if (v.d.isValid()) v.d.remove();
        displays.clear();
        for (List<Display> l : zoneDisplays) for (Display d : l) if (d.isValid()) d.remove();
        zoneDisplays.clear();
        for (List<Display> l : markers) for (Display d : l) if (d.isValid()) d.remove();
        markers.clear();
        markerShown.clear();
        arrowHidden.clear();
        for (ArrowVis av : arrowVis) {
            for (BlockDisplay[] c : av.arms) for (BlockDisplay d : c) if (d != null && d.isValid()) d.remove();
            if (av.label != null && av.label.isValid()) av.label.remove();
        }
        arrowVis.clear();
        for (Set<Long> s : barrier)
            for (long k : s) {
                Block b = w.getBlockAt(TgMapData.SparseBlocks.kx(k), TgMapData.SparseBlocks.ky(k), TgMapData.SparseBlocks.kz(k));
                if (b.getType() == Material.BARRIER) b.setType(Material.AIR, false);
            }
        barrier.clear();
        for (int i = 0; i < f.toggles.size(); i++) {
            Toggle g = f.toggles.get(i);
            for (Placement p : g.frames().get(0).blocks()) set(p);
            setIndicators(g, false);
        }
        for (int i = 0; i < f.lamps.size(); i++)
            for (TgMapData.Region r : f.lamps.get(i).cells())
                for (int x = r.minX(); x <= r.maxX(); x++) for (int y = r.minY(); y <= r.maxY(); y++) for (int z = r.minZ(); z <= r.maxZ(); z++) {
                    String b = data.blocks.get(x, y, z);
                    w.getBlockAt(ox + x, oy + y, oz + z).setBlockData(placer.data(b == null ? "air" : b), false);
                }
        java.util.Arrays.fill(lampShown, -1);
        for (FallingBlock fb : falling) if (fb.isValid()) fb.remove();
        falling.clear(); fallingAt.clear();
        for (int i = 0; i < f.traps.size(); i++) { restoreTrap(f.traps.get(i)); trapArmed[i] = -1; trapDropped[i] = -1; }
    }

    // ------------------------------------------------------------------ internals

    private static Pos toPos(Placement p) { return new Pos(p.x(), p.y(), p.z()); }

    /**
     * Display transformation of one visual at tick t. A box keeps the pivot-relative box corner; a part is centred at its
     * offset (rotated with the mover unless fixed) and scaled by its size (times {@code grow} for warn-only parts). The
     * entity sits at the pivot, so only the offset from the pivot is encoded here.
     */
    private static Transformation transform(Mover m, Vis v, double t, boolean running, double grow) {
        float[] q = m.quaternion(t);
        Quaternionf rot = new Quaternionf(q[0], q[1], q[2], q[3]);
        Quaternionf fy = new Quaternionf().rotateY((float) Math.toRadians(m.frameYaw()));
        double e = m.extension(t);
        if (v.box != null) {
            Box b = v.box;
            Vector3f b0 = new Vector3f((float) b.x0(), (float) b.y0(), (float) b.z0());
            rot.transform(b0);
            Vector3f tr = new Vector3f((float) (m.dx() * e) + b0.x, (float) (m.dy() * e) + b0.y, (float) (m.dz() * e) + b0.z);
            fy.transform(tr);
            Vector3f sc = new Vector3f((float) (b.x1() - b.x0()), (float) (b.y1() - b.y0()), (float) (b.z1() - b.z0()));
            return new Transformation(tr, new Quaternionf(fy).mul(rot), sc, new Quaternionf());
        }
        Part p = v.part;
        Quaternionf yaw = new Quaternionf().rotateY((float) Math.toRadians(p.yaw()));
        Vector3f c = new Vector3f((float) p.x(), (float) p.y(), (float) p.z());
        Quaternionf left;
        Vector3f tr;
        if (p.fixed()) {
            left = new Quaternionf(fy).mul(yaw);
            tr = fy.transform(c);
        } else {
            rot.transform(c);
            tr = new Vector3f((float) (m.dx() * e) + c.x, (float) (m.dy() * e) + c.y, (float) (m.dz() * e) + c.z);
            fy.transform(tr);
            left = new Quaternionf(fy).mul(rot).mul(yaw);
        }
        float g = (float) Math.max(0.0, grow);
        Vector3f sc = new Vector3f((float) p.sx() * (p.warnOnly() ? Math.max(0.001f, g) : 1f), (float) p.sy() * (p.warnOnly() ? Math.max(0.001f, g) : 1f), (float) p.sz() * (p.warnOnly() ? Math.max(0.001f, g) : 1f));
        if (p.warnOnly() && g <= 0f) sc.set(0f, 0f, 0f);
        return new Transformation(tr, left, sc, new Quaternionf());
    }

    /**
     * Legacy telegraphs (maps without mover fx): pendulum - a whoosh as it passes the bottom; rotor - a grind every quarter
     * turn; slider - its parts glow red for the last second before it extends, a piston sound as it moves.
     */
    private void telegraph(int i, Mover m, List<Location> near, List<Vis> l) {
        double a = m.angle(t);
        switch (m.motion()) {
            case PENDULUM -> {
                if (Math.signum(a) != Math.signum(lastAngle[i]) && lastAngle[i] != 0) sound(m.px(), m.py(), m.pz(), m.sound(), near, 1.2f);
            }
            case ROTOR -> {
                if (Math.floor(a / 90) != Math.floor(lastAngle[i] / 90)) sound(m.px(), m.py(), m.pz(), m.sound(), near, 0.8f);
            }
            case SLIDER -> {
                double toClose = m.ticksToClose(t);
                boolean warn = toClose > 0 && toClose <= 20;
                if (warn != lastClosedWarn[i]) {
                    lastClosedWarn[i] = warn;
                    if (!warn) sound(m.px(), m.py(), m.pz(), m.sound(), near, 1.0f);
                }
            }
        }
        lastAngle[i] = a;
    }

    /**
     * Telegraph for movers with fx (owner: every obstacle gives a sound plus a glow or particles about 1 s before it bites).
     * The warning window is the last {@code warnTicks} before each bite ({@link Mover#bites}): at its start a warn sound plays,
     * sliders glow, red dust marks the danger area, and warn-only decals (shadows) grow; at the bite the mover's own sound plays.
     */
    private void telegraphFx(int i, Mover m, List<Location> near, List<Vis> l, boolean warn, boolean extended) {
        MapFeatures.Fx fx = m.fx();
        boolean was = lastClosedWarn[i];
        lastClosedWarn[i] = warn;
        double cx = m.px(), cy = m.py(), cz = m.pz();
        double[] c = m.toMap(t + EVERY, 0, 0, 0);
        if (m.motion() == MapFeatures.Motion.SLIDER && !m.boxes().isEmpty()) {
            Box b = m.boxes().get(0);
            double[] mid = m.toMap(t + EVERY, (b.x0() + b.x1()) / 2, (b.y0() + b.y1()) / 2, (b.z0() + b.z1()) / 2);
            cx = mid[0]; cy = mid[1]; cz = mid[2];
        } else { cx = c[0]; cy = c[1]; cz = c[2]; }
        if (warn && !was) {
            sound(cx, cy, cz, fx.warnSound() != null ? fx.warnSound() : "block.note_block.bell", near, 1.4f);
            if (fx.sound2() != null) sound(cx, cy, cz, fx.sound2(), near, 1.0f);
        }
        if (!warn && was) sound(cx, cy, cz, m.sound(), near, m.motion() == MapFeatures.Motion.ROTOR ? 0.8f : 1.0f);
        // owner: no glowing outline on obstacles (the warn sound, the decal and the dust still telegraph a bite)
        if (warn && t % 4 == 0) {
            boolean any = false;
            Location at = new Location(w, ox + cx, oy + cy + 1.0, oz + cz);
            for (Location p : near) if (p.getWorld() == w && p.distanceSquared(at) < 70 * 70) { any = true; break; }
            if (any) {
                Particle.DustOptions red = new Particle.DustOptions(Color.fromRGB(255, 60, 30), 1.8f);
                for (Box b : m.boxes()) {
                    if (!b.hazard()) continue;
                    double[] a = m.toMap(t + EVERY, (b.x0() + b.x1()) / 2, (b.y0() + b.y1()) / 2, (b.z0() + b.z1()) / 2);
                    double ex = Math.min(2.5, (b.x1() - b.x0()) / 2), ez = Math.min(2.5, (b.z1() - b.z0()) / 2);
                    w.spawnParticle(Particle.DUST, ox + a[0], oy + a[1], oz + a[2], 5, ex, 0.4, ez, 0, red);
                    w.spawnParticle(Particle.CRIT, ox + a[0], oy + a[1], oz + a[2], 3, ex, 0.4, ez, 0.05);
                }
            }
        }
        lastAngle[i] = m.angle(t);
    }

    private void sound(double lx, double ly, double lz, String key, List<Location> near, float pitch) {
        if (key == null) return;
        Location at = new Location(w, ox + lx, oy + ly, oz + lz);
        for (Location p : near) if (p.getWorld() == w && p.distanceSquared(at) < 28 * 28) { w.playSound(at, key, SoundCategory.BLOCKS, 1.2f, pitch); return; }
    }

    private void apply(List<Placement> list, java.util.function.Predicate<BoundingBox> occupied) {
        for (var it = list.iterator(); it.hasNext(); ) {
            Placement p = it.next();
            BlockData bd = placer.data(p.block());
            boolean solid = bd.getMaterial().isSolid();
            int wx = ox + p.x(), wy = oy + p.y(), wz = oz + p.z();
            if (solid && occupied.test(new BoundingBox(wx, wy, wz, wx + 1, wy + 1, wz + 1))) continue;   // retry next tick
            w.getBlockAt(wx, wy, wz).setBlockData(bd, false);
            it.remove();
        }
    }

    private void set(Placement p) {
        w.getBlockAt(ox + p.x(), oy + p.y(), oz + p.z()).setBlockData(placer.data(p.block()), false);
    }

    private void setIndicators(Toggle g, boolean warn) {
        for (Pos p : g.indicators()) {
            String b = warn ? g.warnBlock() : data.blocks.get(p.x(), p.y(), p.z());
            w.getBlockAt(ox + p.x(), oy + p.y(), oz + p.z()).setBlockData(placer.data(b), false);
        }
    }

    /** Solid movers: invisible barrier blocks in the cells their hazard boxes cover now (air cells only). */
    private void placeBarrier(int i, double t) {
        Mover m = f.movers.get(i);
        Set<Long> now = new HashSet<>();
        for (Pos p : m.cells(t)) now.add(TgMapData.SparseBlocks.key(ox + p.x(), oy + p.y(), oz + p.z()));
        Set<Long> old = barrier.get(i);
        for (long k : old)
            if (!now.contains(k)) {
                Block b = w.getBlockAt(TgMapData.SparseBlocks.kx(k), TgMapData.SparseBlocks.ky(k), TgMapData.SparseBlocks.kz(k));
                if (b.getType() == Material.BARRIER) b.setType(Material.AIR, false);
            }
        Set<Long> kept = new HashSet<>();
        for (long k : now) {
            Block b = w.getBlockAt(TgMapData.SparseBlocks.kx(k), TgMapData.SparseBlocks.ky(k), TgMapData.SparseBlocks.kz(k));
            if (b.getType().isAir()) b.setType(Material.BARRIER, false);
            if (b.getType() == Material.BARRIER) kept.add(k);
        }
        barrier.set(i, kept);
    }

    /** For /race info. */
    List<String> status() {
        List<String> out = new ArrayList<>();
        Map<String, Integer> n = new HashMap<>();
        for (List<Vis> l : displays) for (Vis v : l) n.merge(v.d.isValid() ? "valid" : "gone", 1, Integer::sum);
        out.add("§7Features: §f" + f.movers.size() + " movers §8(" + n + " displays)§7, " + f.toggles.size() + " toggles, "
                + f.gates.size() + " bonus gates, " + f.checkpoints.size() + " checkpoints, " + f.refills.size() + " refills, " + f.depots.size() + " depots, " + f.traps.size() + " traps, "
                + f.zones.size() + " zones, " + f.forks.size() + " forks, " + f.lamps.size() + " lamps, " + f.noReverse.size() + " no-reverse gates, boat collision " + (f.boatCollision ? "on" : "off") + ", laps " + f.laps + (f.course != null ? ", mandatory course" : "") + (f.laneGuard != null ? ", lane guard" : "") + "; t=" + t);
        for (int i = 0; i < f.traps.size(); i++)
            out.add("§7  trap " + f.traps.get(i).name() + ": " + (trapArmed[i] >= 0 ? "§ecreaking" : trapDropped[i] >= 0 ? "§cdropped" : "§astanding"));
        return out;
    }
}
