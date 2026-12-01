package com.mcm.games.gridrunners;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Piston;
import org.bukkit.block.data.type.PistonHead;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.attribute.Attribute;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Per-room logic of the MCC Grid Runners replica: Ravager's Temple, Wild West, Sewer, Saw Mill, Stone Pyramid, Search the
 * House, Temple of BOOM! and Townhouse Slide. Geometry is {@link MrBuild}; every dynamic block and entity is (re)created here.
 * Lifecycle per lane: {@link #restoreAll} when the game starts, {@link #prepare} when the room becomes the lane's stage,
 * {@link #enter} when the first teammate walks in, {@link #cleanup} when it is cleared.
 */
final class MrRooms {
    /** Ravager's Temple waves (MCC 32 POV: skeletons, zombie villagers, vindicators, pillagers, the ravager last). */
    private static final EntityType[][] WAVES = {
            {EntityType.SKELETON, EntityType.SKELETON, EntityType.ZOMBIE_VILLAGER, EntityType.ZOMBIE_VILLAGER, EntityType.VINDICATOR,
                    EntityType.SKELETON},
            {EntityType.VINDICATOR, EntityType.VINDICATOR, EntityType.PILLAGER, EntityType.PILLAGER, EntityType.SKELETON,
                    EntityType.ZOMBIE_VILLAGER, EntityType.VINDICATOR, EntityType.PILLAGER},
            {EntityType.RAVAGER, EntityType.VINDICATOR, EntityType.VINDICATOR, EntityType.PILLAGER, EntityType.PILLAGER,
                    EntityType.SKELETON, EntityType.ZOMBIE_VILLAGER}};
    /** Wave spawn points {x offset, y, z}: the far half of the hall and both balconies. */
    private static final int[][] RAVAGER_SPAWN = {{22, 64, 15}, {20, 64, 9}, {20, 64, 22}, {26, 64, 11}, {26, 64, 20}, {24, 64, 15},
            {12, 68, 3}, {16, 68, 28}, {18, 64, 13}, {28, 64, 15}};
    private static final BlockFace[] PISTON_FACE = {BlockFace.WEST, BlockFace.SOUTH, BlockFace.EAST, BlockFace.NORTH};

    private final MrGame g;
    private final Random rnd = new Random();

    MrRooms(MrGame g) { this.g = g; }

    private World w() { return g.world; }

    private Block b(MrLane l, int x, int y, int z) { return g.world.getBlockAt(x, y, z + l.dz()); }

    private void fill(MrLane l, int x1, int y1, int z1, int x2, int y2, int z2, Material m) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) b(l, x, y, z).setType(m, false);
    }

    private static int count(boolean[] a) { int n = 0; for (boolean x : a) if (x) n++; return n; }

    private static int count(boolean[] a, int upTo) { int n = 0; for (int i = 0; i < upTo; i++) if (a[i]) n++; return n; }

    // ------------------------------------------------------------------ lifecycle

    /** Dynamic blocks of every room, back to the start-of-game state (called for each lane while the countdown runs). */
    void restoreAll(MrLane l) {
        // Wild West: booth rails, saloon door, targets
        int xw = MrCourse.x0(MrCourse.R_WEST);
        westRails(l, true);
        fill(l, xw + MrCourse.WEST_FACADE_X, 64, MrCourse.DOOR_Z0, xw + MrCourse.WEST_FACADE_X, 67, MrCourse.DOOR_Z1, Material.SPRUCE_PLANKS);
        for (int[] t : MrCourse.westTargets()) b(l, t[0], t[1], t[2]).setType(Material.TARGET, false);
        // Townhouse: targets on chains
        for (int[] t : MrCourse.townTargets()) {
            b(l, t[0], t[1], t[2]).setType(Material.TARGET, false);
            for (int y = t[1] + 1; y <= Math.min(t[1] + 2, 86); y++) b(l, t[0], y, t[2]).setType(Material.CHAIN, false);
        }
        // Sewer: no stones, plain deck, plain edges
        restoreSewer(l, MrCourse.x0(MrCourse.R_SEWER));
        // Saw Mill: rails over the whole track, gold at the start
        sawTrack(l, -1);
        // Stone Pyramid: pistons retracted, chest
        int xp = MrCourse.x0(MrCourse.R_PYRAMID);
        for (int i = 0; i < MrCourse.PYR_PISTONS; i++) { setPiston(l, i, false); l.pistonOut[i] = false; }
        b(l, xp + MrCourse.PYR_CHEST_X, MrCourse.PYR_CHEST_Y, MrCourse.PYR_CHEST_Z).setType(Material.CHEST, false);
        // Search the House: props, slot borders
        houseProps(l);
    }

    void prepare(MrLane l, int k) {
        l.spawned = false;
        l.mobs.clear();
        l.waveQueue.clear();
        l.mobTotal = 0;
        l.wave = 0;
        switch (k) {
            case MrCourse.R_WEST -> {
                Arrays.fill(l.targetLit, false);
                westRails(l, g.activePlayers(l).size() >= g.assistBelow);
            }
            case MrCourse.R_TOWN -> Arrays.fill(l.targetLit, false);
            case MrCourse.R_SEWER -> sewerPath(l);
            case MrCourse.R_SAW -> { l.sawStep = 0; l.sawNext = 0; sawTrack(l, 0); }
            case MrCourse.R_PYRAMID -> {
                l.keyTaken = false;
                Arrays.fill(l.platesOn, false);
                Arrays.fill(l.platesLatched, false);
                Arrays.fill(l.plateStand, false);
                Arrays.fill(l.plateUntil, -1);
                Arrays.fill(l.platePress, 0);
                Arrays.fill(l.pistonStood, -1000);
                for (int i = 0; i < MrCourse.PYR_PISTONS; i++) { setPiston(l, i, false); l.pistonOut[i] = false; }
                int dx = MrCourse.door(MrCourse.R_PYRAMID);
                fill(l, dx, 64, MrCourse.DOOR_Z0, dx, 64 + MrCourse.DOOR_H - 1, MrCourse.DOOR_Z1, Material.IRON_BLOCK);
            }
            case MrCourse.R_HOUSE -> {
                Arrays.fill(l.reqTaken, false);
                Arrays.fill(l.reqDeposited, false);
                houseProps(l);
                spawnHouseFrames(l);
            }
            default -> { }
        }
    }

    /** First teammate is in the room: spawn what lives in it. */
    void enter(MrLane l, int k) {
        if (l.spawned) return;
        l.spawned = true;
        l.roomN = Math.max(1, g.activePlayers(l).size());
        int x0 = MrCourse.x0(k);
        switch (k) {
            case MrCourse.R_RAVAGER -> nextWave(l);
            case MrCourse.R_BOOM -> {   // creepers-base + creepers-per-player x N (4 players: 12)
                int n = g.boomBase + g.boomPer * l.roomN;
                List<int[]> spots = new java.util.ArrayList<>(Arrays.asList(MrCourse.BOOM_SPAWN));
                java.util.Collections.shuffle(spots, rnd);
                for (int i = 0; i < n; i++) {
                    int[] s = spots.get(i % spots.size());
                    double jx = i >= spots.size() ? rnd.nextDouble() - 0.5 : 0, jz = i >= spots.size() ? rnd.nextDouble() - 0.5 : 0;
                    Entity e = w().spawnEntity(new Location(w(), x0 + s[0] + 0.5 + jx, 64.1, s[1] + 0.5 + jz + l.dz()), EntityType.CREEPER);
                    g.setupMob(e, l);
                }
                l.mobTotal = n;
                g.log("lane " + l.index + " Temple of BOOM: " + n + " creepers (N=" + l.roomN + ")");
            }
            case MrCourse.R_WEST -> {
                List<Player> ps = g.activePlayers(l);
                if (ps.size() >= g.assistBelow) {
                    int n = 0;
                    for (Player p : ps) {
                        Location at = MrCourse.loc(w(), x0 + 1.5, 64.1, MrCourse.WEST_BAND_C[n++ % 4] + 0.5, l.index);
                        p.teleport(at);
                    }
                }
            }
            case MrCourse.R_SEWER -> {
                l.sewerPadText = text(l, x0 + (MrCourse.SEWER_PAD_X0 + MrCourse.SEWER_PAD_X1) / 2.0 + 0.5, 66.2,
                        (MrCourse.SEWER_PAD_Z0 + MrCourse.SEWER_PAD_Z1) / 2.0 + 0.5, "", 1.2f).getUniqueId();
                sewerPadText(l, 0);
            }
            case MrCourse.R_SAW -> {
                l.sawMarker = text(l, x0 + MrCourse.SAW_START + 0.5, 67.6, 16.0, "", 1.4f).getUniqueId();
                sawMarker(l);
            }
            default -> { }
        }
    }

    void cleanup(MrLane l, int k) {
        for (UUID u : l.entities) { Entity e = Bukkit.getEntity(u); if (e != null) e.remove(); }
        l.entities.clear();
        l.mobs.clear();
        l.waveQueue.clear();
        if (k == MrCourse.R_WEST) {
            westRails(l, false);
            int xw = MrCourse.x0(k);
            fill(l, xw + MrCourse.WEST_FACADE_X, 64, MrCourse.DOOR_Z0, xw + MrCourse.WEST_FACADE_X, 67, MrCourse.DOOR_Z1, Material.AIR);
        }
    }

    String progress(MrLane l, int k) {
        return switch (k) {
            case MrCourse.R_RAVAGER -> "Wave " + Math.max(1, l.wave) + "/" + MrCourse.RAVAGER_WAVES + ", "
                    + Math.max(0, l.mobTotal - l.mobs.size() - l.waveQueue.size()) + "/" + l.mobTotal;
            case MrCourse.R_BOOM -> Math.max(0, l.mobTotal - l.mobs.size()) + "/" + l.mobTotal;
            case MrCourse.R_WEST -> count(l.targetLit, MrCourse.WEST_TARGETS) + "/" + MrCourse.WEST_TARGETS;
            case MrCourse.R_TOWN -> count(l.targetLit, MrCourse.townTargets().length) + "/" + MrCourse.townTargets().length;
            case MrCourse.R_SEWER -> sewerOnPad(l) + "/" + g.activePlayers(l).size();
            case MrCourse.R_SAW -> l.sawStep + "/" + g.sawSteps;
            case MrCourse.R_HOUSE -> count(l.reqDeposited) + "/5";
            default -> "";
        };
    }

    // ------------------------------------------------------------------ helpers

    private <T extends Entity> T tag(T e, MrLane l) { return g.tag(e, l); }

    private TextDisplay text(MrLane l, double x, double y, double z, String s, float scale) {
        Location at = new Location(w(), x, y, z + l.dz());
        return w().spawn(at, TextDisplay.class, t -> {
            tag(t, l);
            t.text(Msg.c(s));
            t.setBillboard(Display.Billboard.CENTER);
            t.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale, scale, scale), new AxisAngle4f()));
        });
    }

    private void hitFx(Location at) {
        w().spawnParticle(Particle.HAPPY_VILLAGER, at, 10, 0.4, 0.4, 0.4);
    }

    // ------------------------------------------------------------------ tick

    void tick(MrLane l, int k) {
        int t = g.gameTick;
        switch (k) {
            case MrCourse.R_RAVAGER, MrCourse.R_BOOM -> { if (t % 5 == 0 && l.spawned) mobTick(l, k); }
            case MrCourse.R_SEWER -> { if (t % 5 == 0) { sewerExit(l); sewerHint(l); } }
            case MrCourse.R_PYRAMID -> { if (t % 2 == 0) plates(l); }
            default -> { }
        }
    }

    /** pfb #71: a creeper that blows itself up was not killed by the team; another one takes its place in the room. */
    private final java.util.Map<MrLane, Integer> pendingCreepers = new java.util.IdentityHashMap<>();

    void creeperExploded(MrLane l, Location at) {
        if (l == null || l.finished || g.kindOfLane(l) != MrCourse.R_BOOM) return;
        int[] s = MrCourse.BOOM_SPAWN[rnd.nextInt(MrCourse.BOOM_SPAWN.length)];
        int x0 = MrCourse.x0(MrCourse.R_BOOM);
        Location to = new Location(w(), x0 + s[0] + 0.5, 64.1, s[1] + 0.5 + l.dz());
        int st = l.stage;
        pendingCreepers.merge(l, 1, Integer::sum);   // the room must not clear before the new creeper spawns
        Bukkit.getScheduler().runTaskLater(g.plugin, () -> {
            pendingCreepers.merge(l, -1, Integer::sum);
            if (l.stage != st || l.finished) return;
            Entity e = w().spawnEntity(to, EntityType.CREEPER);
            g.setupMob(e, l);
            w().spawnParticle(Particle.POOF, to.clone().add(0, 1, 0), 8, 0.3, 0.5, 0.3, 0.02);
        }, 40L);
    }

    private void mobTick(MrLane l, int k) {
        int x0 = MrCourse.x0(k);
        l.mobs.removeIf(u -> !(Bukkit.getEntity(u) instanceof LivingEntity e) || e.isDead() || !e.isValid());
        for (UUID u : l.mobs) {
            Entity e = Bukkit.getEntity(u);
            if (e == null) continue;
            Location p = e.getLocation();
            double lz = p.getZ() - l.dz();
            if (p.getX() < x0 || p.getX() > x0 + 31 || lz < 1 || lz > 30 || p.getY() < 60)
                e.teleport(new Location(w(), x0 + 20.5, 64.1, 15.5 + l.dz()));
        }
        if (k == MrCourse.R_RAVAGER) {
            if (!l.waveQueue.isEmpty()) spawnFromQueue(l, 4);   // reinforcements as mobs die (alive cap mcc.rooms.ravager.max-alive)
            // the stragglers of a wave glow after a while so nobody searches the balconies forever
            if (!l.waveGlow && l.waveQueue.isEmpty() && g.ravGlowTicks > 0 && g.gameTick - l.waveStartTick >= g.ravGlowTicks && !l.mobs.isEmpty()) {
                l.waveGlow = true;
                for (UUID u : l.mobs) if (Bukkit.getEntity(u) instanceof LivingEntity e) e.setGlowing(true);
                for (Player p : g.online(l)) Msg.bar(p, "§eThe last " + l.mobs.size() + " monsters are glowing now - find them!");
            }
        }
        if (!l.mobs.isEmpty() || !l.waveQueue.isEmpty() || pendingCreepers.getOrDefault(l, 0) > 0) return;
        if (k == MrCourse.R_RAVAGER && l.wave < MrCourse.RAVAGER_WAVES) {
            GrSounds.STEP_DONE.play(g.online(l));
            for (Player p : g.online(l)) Msg.bar(p, "§aWave " + l.wave + " defeated! §7Here comes the next one...");
            nextWave(l);
            return;
        }
        g.clearStage(l);
    }

    /**
     * Ravager's Temple: starts the next of the three waves (MCC: big waves, the ravager in the last one). Wave size
     * {@code mobs-base + mobs-per-player x N} (capped by mobs-max; 4 players: 16), at most max-alive at once, the rest spawn
     * as mobs die. The ravager has {@code ravager-hp-base + ravager-hp-per-player x N} HP.
     */
    private void nextWave(MrLane l) {
        EntityType[] pool = WAVES[Math.min(l.wave, WAVES.length - 1)];
        l.wave++;
        int size = Math.max(1, Math.min(g.ravMax, g.ravBase + g.ravPer * Math.max(1, l.roomN)));
        l.waveQueue.clear();
        boolean last = l.wave >= MrCourse.RAVAGER_WAVES;
        for (int i = 0; l.waveQueue.size() < size - (last ? 1 : 0); i++) {
            EntityType t = pool[i % pool.length];
            if (t != EntityType.RAVAGER) l.waveQueue.add(t);
        }
        java.util.Collections.shuffle(l.waveQueue, rnd);
        if (last) l.waveQueue.add(0, EntityType.RAVAGER);   // the boss comes first
        l.mobTotal = l.waveQueue.size();
        l.waveStartTick = g.gameTick;
        l.waveGlow = false;
        l.spawnCursor = rnd.nextInt(RAVAGER_SPAWN.length);
        spawnFromQueue(l, g.ravAlive);
        g.log("lane " + l.index + " Ravager's Temple wave " + l.wave + ": " + l.mobTotal + " mobs (N=" + l.roomN + ")");
        for (Player p : g.online(l)) Msg.title(p, "", "§cWave " + l.wave + "/" + MrCourse.RAVAGER_WAVES + " §7(" + l.mobTotal + ")", 0, 30, 10);
    }

    private void spawnFromQueue(MrLane l, int max) {
        int x0 = MrCourse.x0(MrCourse.R_RAVAGER);
        int room = Math.min(max, g.ravAlive - l.mobs.size());
        for (int i = 0; i < room && !l.waveQueue.isEmpty(); i++) {
            EntityType type = l.waveQueue.remove(0);
            int[] s = RAVAGER_SPAWN[l.spawnCursor++ % RAVAGER_SPAWN.length];
            if (type == EntityType.RAVAGER) s = new int[]{24, 64, 15};
            Location at = new Location(w(), x0 + s[0] + 0.5, s[1] + 0.1, s[2] + 0.5 + l.dz());
            Entity e = w().spawnEntity(at, type);
            g.setupMob(e, l);
            if (e instanceof LivingEntity le && type == EntityType.RAVAGER) {
                var hp = le.getAttribute(Attribute.GENERIC_MAX_HEALTH);
                double v = g.ravHpBase + (double) g.ravHpPer * Math.max(1, l.roomN);
                if (hp != null) { hp.setBaseValue(v); le.setHealth(v); }
            }
            if (l.waveGlow && e instanceof LivingEntity le) le.setGlowing(true);
            w().spawnParticle(Particle.POOF, at.clone().add(0, 1, 0), 8, 0.3, 0.5, 0.3, 0.02);
        }
    }

    /** Per-player hooks (lava, lifts). */
    void playerTick(Player p, MrLane l, int k) {
        Location loc = p.getLocation();
        double lz = loc.getZ() - l.dz();
        int x0 = MrCourse.x0(k);
        switch (k) {
            case MrCourse.R_BOOM -> {
                Material m = loc.getBlock().getType();
                if (m == Material.LAVA || (loc.getY() < 63.4 && loc.clone().subtract(0, 0.5, 0).getBlock().getType() == Material.LAVA)) g.died(p, l);
            }
            case MrCourse.R_TOWN -> {
                for (int[] lf : MrCourse.TOWN_LIFTS) {
                    double lx = loc.getX() - (x0 + lf[0]);
                    if (lx < 0 || lx >= 2 || lz < lf[1] || lz >= lf[1] + 2 || loc.getY() < 63.5) continue;
                    Vector v = p.getVelocity();
                    if (loc.getY() < MrCourse.TOWN_DECK_Y + 1.2) {
                        v.setY(0.6);
                        if (g.gameTick % 4 == 0) w().spawnParticle(Particle.BUBBLE_COLUMN_UP, loc, 4, 0.3, 0.2, 0.3, 0.05);
                    } else {
                        v.setY(0.25);
                        v.setZ(-0.35);   // out of the tube onto the deck
                    }
                    p.setVelocity(v);
                    p.setFallDistance(0);
                }
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ targets (Wild West, Townhouse Slide)

    void arrowHit(MrLane l, int k, Block hit) {
        int[][] ts = k == MrCourse.R_WEST ? MrCourse.westTargets() : MrCourse.townTargets();
        int lx = hit.getX(), ly = hit.getY(), lz = hit.getZ() - l.dz();
        for (int i = 0; i < ts.length; i++) {
            if (ts[i][0] != lx || ts[i][1] != ly || ts[i][2] != lz) continue;
            if (l.targetLit[i]) return;
            l.targetLit[i] = true;
            hit.setType(Material.LIME_CONCRETE, false);   // MCC: the ring turns green
            hitFx(hit.getLocation().add(0.5, 0.5, 0.5));
            int n = count(l.targetLit, ts.length);
            GrSounds.ACTION.play(g.online(l), 1f, 0.8f + 0.6f * n / ts.length);
            if (n >= ts.length) g.clearStage(l);
            return;
        }
    }

    /** Wild West booth railing (spruce fence along x0 + 4; open at the booth walls). */
    private void westRails(MrLane l, boolean on) {
        int x = MrCourse.x0(MrCourse.R_WEST) + MrCourse.WEST_RAIL_X;
        for (int z = 1; z <= 30; z++) {
            boolean wall = false;
            for (int wz : MrCourse.WEST_BOOTH_WALL_Z) if (wz == z) wall = true;
            if (!wall) b(l, x, 64, z).setType(on ? Material.SPRUCE_FENCE : Material.AIR, true);
        }
    }

    // ------------------------------------------------------------------ sewer

    /** A random hidden path of single stepping stones (barriers) across the channel; the deck above marks it in red. */
    private void sewerPath(MrLane l) {
        int xs = MrCourse.x0(MrCourse.R_SEWER);
        restoreSewer(l, xs);
        l.stones.clear();
        int z = MrCourse.SEWER_Z_MIN + rnd.nextInt(MrCourse.SEWER_Z_MAX - MrCourse.SEWER_Z_MIN + 1);
        for (int c = 0; c < MrCourse.SEWER_COLS; c++) {
            if (c > 0) {
                int d = rnd.nextInt(10) < 8 ? rnd.nextInt(3) - 1 : (rnd.nextBoolean() ? 2 : -2);
                z = Math.max(MrCourse.SEWER_Z_MIN, Math.min(MrCourse.SEWER_Z_MAX, z + d));
            }
            int x = xs + MrCourse.SEWER_CH_X0 + 1 + 2 * c;
            l.stones.add(new int[]{x, z});
            b(l, x, MrCourse.SEWER_STONE_Y, z).setType(Material.BARRIER, false);
            b(l, x, MrCourse.SEWER_DECK_Y, z).setType(Material.RED_STAINED_GLASS, false);
        }
        int[] first = l.stones.get(0), last = l.stones.get(l.stones.size() - 1);
        b(l, xs + MrCourse.SEWER_CH_X0 - 1, 63, first[1]).setType(Material.CYAN_CONCRETE, false);
        b(l, xs + MrCourse.SEWER_CH_X1 + 1, 63, last[1]).setType(Material.YELLOW_CONCRETE, false);
    }

    private void restoreSewer(MrLane l, int xs) {
        fill(l, xs + MrCourse.SEWER_CH_X0 + 1, MrCourse.SEWER_STONE_Y, MrCourse.SEWER_CH_Z0, xs + MrCourse.SEWER_CH_X1, MrCourse.SEWER_STONE_Y,
                MrCourse.SEWER_CH_Z1, Material.AIR);
        fill(l, xs + MrCourse.SEWER_CH_X0 + 1, MrCourse.SEWER_DECK_Y, MrCourse.SEWER_CH_Z0, xs + MrCourse.SEWER_CH_X1, MrCourse.SEWER_DECK_Y,
                MrCourse.SEWER_CH_Z1, Material.BLUE_STAINED_GLASS);
        fill(l, xs + MrCourse.SEWER_CH_X0 - 1, 63, MrCourse.SEWER_CH_Z0, xs + MrCourse.SEWER_CH_X0 - 1, 63, MrCourse.SEWER_CH_Z1, Material.SMOOTH_QUARTZ);
        fill(l, xs + MrCourse.SEWER_CH_X1 + 1, 63, MrCourse.SEWER_CH_Z0, xs + MrCourse.SEWER_CH_X1 + 1, 63, MrCourse.SEWER_CH_Z1, Material.SMOOTH_QUARTZ);
    }

    private boolean onSewerPad(Player p, MrLane l) {
        int x0 = MrCourse.x0(MrCourse.R_SEWER);
        Location pl = p.getLocation();
        double lz = pl.getZ() - l.dz();
        return pl.getX() >= x0 + MrCourse.SEWER_PAD_X0 && pl.getX() < x0 + MrCourse.SEWER_PAD_X1 + 1 && lz >= MrCourse.SEWER_PAD_Z0
                && lz < MrCourse.SEWER_PAD_Z1 + 1 && pl.getY() > 63.5 && pl.getY() < 66;
    }

    private int sewerOnPad(MrLane l) {
        int n = 0;
        for (Player p : g.activePlayers(l)) if (onSewerPad(p, l)) n++;
        return n;
    }

    private void sewerPadText(MrLane l, int on) {
        if (l.sewerPadText != null && Bukkit.getEntity(l.sewerPadText) instanceof TextDisplay t)
            t.text(Msg.c("§fPlayers Required: §e" + Math.max(0, g.activePlayers(l).size() - on)));
    }

    /** On the hint deck (above the opaque ceiling, where the red marks can be read). */
    private boolean onSewerDeck(Player p, MrLane l) {
        int x0 = MrCourse.x0(MrCourse.R_SEWER);
        Location pl = p.getLocation();
        double lz = pl.getZ() - l.dz();
        return pl.getY() >= MrCourse.SEWER_DECK_Y + 0.9 && pl.getX() >= x0 + MrCourse.SEWER_CH_X0 - 1 && pl.getX() < x0 + MrCourse.SEWER_CH_X1 + 2
                && lz >= MrCourse.SEWER_CH_Z0 - 1 && lz < MrCourse.SEWER_CH_Z1 + 2;
    }

    /**
     * Small-team fallback: the path is only readable from the deck, so a team below mcc.assist-below-players whose walker has
     * nobody up there to call it (solo, or the reader crossing last) sees a red dust mark over the next stone ahead, only
     * for that player. Full teams get nothing (MCC: the last one crosses from memory).
     */
    private void sewerHint(MrLane l) {
        if (!g.sewerHint || l.stones.isEmpty()) return;
        List<Player> ps = g.activePlayers(l);
        if (ps.isEmpty() || ps.size() >= g.assistBelow) return;
        for (Player p : ps) if (onSewerDeck(p, l)) return;   // a reader is up there: they call the path
        int xs = MrCourse.x0(MrCourse.R_SEWER);
        Particle.DustOptions red = new Particle.DustOptions(org.bukkit.Color.RED, 1.3f);
        for (Player p : ps) {
            Location pl = p.getLocation();
            double lz = pl.getZ() - l.dz();
            if (pl.getY() > MrCourse.SEWER_CEIL_Y || pl.getX() < xs + MrCourse.SEWER_CH_X0 - 1.5 || pl.getX() > xs + MrCourse.SEWER_CH_X1 + 0.5
                    || lz < MrCourse.SEWER_CH_Z0 || lz > MrCourse.SEWER_CH_Z1 + 1) continue;
            for (int[] st : l.stones) {
                if (st[0] + 0.5 <= pl.getX() + 0.6) continue;   // the first stone ahead of the player
                p.spawnParticle(Particle.DUST, st[0] + 0.5, MrCourse.SEWER_STONE_Y + 1.15, st[1] + 0.5 + l.dz(), 6, 0.2, 0.05, 0.2, 0, red);
                break;
            }
        }
    }

    private void sewerExit(MrLane l) {
        List<Player> ps = g.activePlayers(l);
        if (ps.isEmpty()) return;
        int on = sewerOnPad(l);
        sewerPadText(l, on);
        if (on >= ps.size()) g.clearStage(l);
    }

    // ------------------------------------------------------------------ saw mill

    /** Gold x after {@code step} presses: mcc.rooms.sawmill.steps presses cover the track (12: 2 blocks each). */
    private int goldX(int step) {
        return MrCourse.x0(MrCourse.R_SAW) + MrCourse.SAW_START + Math.round((float) step * MrCourse.SAW_TRACK_LEN / g.sawSteps);
    }

    /** Rails over the log pile; the gold block (2 wide) at {@code step} (-1 = none). */
    private void sawTrack(MrLane l, int step) {
        int x0 = MrCourse.x0(MrCourse.R_SAW);
        BlockData rail = Material.RAIL.createBlockData();
        ((org.bukkit.block.data.Rail) rail).setShape(org.bukkit.block.data.Rail.Shape.EAST_WEST);
        for (int x = x0 + 1; x <= x0 + 26; x++)
            for (int z = MrCourse.SAW_TRACK_Z0; z <= MrCourse.SAW_TRACK_Z1; z++) b(l, x, 65, z).setBlockData(rail, false);
        fill(l, x0 + 27, 65, MrCourse.SAW_TRACK_Z0, x0 + 29, 66, MrCourse.SAW_TRACK_Z1, Material.AIR);
        if (step < 0) return;
        int gx = Math.min(goldX(step), x0 + 29);
        fill(l, gx, 65, MrCourse.SAW_TRACK_Z0, gx, 65, MrCourse.SAW_TRACK_Z1, Material.GOLD_BLOCK);
    }

    private void sawMarker(MrLane l) {
        if (l.sawMarker == null || !(Bukkit.getEntity(l.sawMarker) instanceof TextDisplay t)) return;
        t.text(Msg.c("§fNext: §l" + MrCourse.SAW_COL_NAME[l.sawNext]));
        Location to = t.getLocation();
        to.setX(Math.min(goldX(l.sawStep), MrCourse.x0(MrCourse.R_SAW) + 26) + 0.5);
        t.teleport(to);
    }

    /** pfb #70: a wrong guess locks that player out for a moment, so clicking everything is not faster than looking. */
    private static final int WRONG_LOCK_TICKS = 50;
    private final java.util.Map<java.util.UUID, Integer> lockedUntil = new java.util.HashMap<>();

    private boolean locked(Player p) {
        Integer until = lockedUntil.get(p.getUniqueId());
        if (until == null || g.gameTick >= until) return false;
        Msg.bar(p, "§cWrong guess! §7Wait §f" + (int) Math.ceil((until - g.gameTick) / 20.0) + "s");
        return true;
    }

    private void lockOut(Player p) { lockedUntil.put(p.getUniqueId(), g.gameTick + WRONG_LOCK_TICKS); }

    private void pressSaw(Player p, MrLane l, int idx) {
        if (l.sawStep >= g.sawSteps) return;
        if (locked(p)) return;
        if (idx != l.sawNext) {
            GrSounds.WRONG.play(p);
            lockOut(p);
            // a wrong button costs progress: the gold slides back (never below the start); the colour order stays
            int back = Math.min(g.sawPushback, l.sawStep);
            if (back > 0) {
                l.sawStep -= back;
                sawTrack(l, l.sawStep);
                sawMarker(l);
                w().playSound(new Location(w(), goldX(l.sawStep) + 0.5, 65.5, MrCourse.SAW_TRACK_Z1 + l.dz()), org.bukkit.Sound.BLOCK_PISTON_CONTRACT, 1f, 0.8f);
                for (Player o : g.online(l)) if (o != p) Msg.bar(o, "§c" + p.getName() + " pressed the wrong colour - the gold slid back!");
            }
            Msg.bar(p, "§cWrong colour! Press " + MrCourse.SAW_COL_NAME[l.sawNext] + " §cnext §7(" + (back > 0 ? "gold pushed back, " : "") + "2.5s penalty)");
            return;
        }
        l.sawStep++;
        l.sawNext = (l.sawNext + 1) % 4;
        sawTrack(l, l.sawStep);
        Location gl = new Location(w(), goldX(l.sawStep) + 0.5, 65.5, MrCourse.SAW_TRACK_Z1 + l.dz());
        w().playSound(gl, org.bukkit.Sound.BLOCK_PISTON_EXTEND, 1f, 1f);
        GrSounds.ACTION.play(g.online(l), 1f, 0.8f + 0.64f * l.sawStep / g.sawSteps);
        sawMarker(l);
        if (l.sawStep >= g.sawSteps) {
            int st = l.stage;
            Bukkit.getScheduler().runTaskLater(g.plugin, () -> {
                if (l.stage != st) return;
                sawTrack(l, -1);
                int x0 = MrCourse.x0(MrCourse.R_SAW);
                // pfb #69: the old gold block here plugged the only way out (the 2-high track tunnel through the saw block);
                // open a 4-wide, 3-high exit in front of the door instead
                fill(l, x0 + 27, 65, MrCourse.DOOR_Z0, x0 + 30, 67, MrCourse.DOOR_Z1, Material.AIR);
                g.clearStage(l);
            }, 10L);
        }
    }

    /** A right-click on a button of the lane. */
    void press(Player p, MrLane l, int k, Block bl) {
        if (k != MrCourse.R_SAW) return;
        int x0 = MrCourse.x0(k);
        int lx = bl.getX() - x0, ly = bl.getY(), lz = bl.getZ() - l.dz();
        for (int i = 0; i < 4; i++) {
            int[] s = MrCourse.SAW_BUTTONS[i];
            if (s[0] == lx && s[1] - 1 == lz && s[2] + 1 == ly) pressSaw(p, l, i);
        }
    }

    // ------------------------------------------------------------------ pyramid: plates, pistons, chest and lock

    private void setPiston(MrLane l, int i, boolean out) {
        int x = MrCourse.x0(MrCourse.R_PYRAMID) + MrCourse.PYR_CX, y = MrCourse.PYR_PISTON_Y0 + i, z = MrCourse.PYR_CZ;
        BlockFace f = PISTON_FACE[i % 4];
        Piston pd = (Piston) Material.PISTON.createBlockData();
        pd.setFacing(f);
        pd.setExtended(out);
        b(l, x, y, z).setBlockData(pd, false);
        Block head = b(l, x + f.getModX(), y, z + f.getModZ());
        if (out) {
            PistonHead hd = (PistonHead) Material.PISTON_HEAD.createBlockData();
            hd.setFacing(f);
            hd.setShort(false);
            head.setBlockData(hd, false);
        } else head.setType(Material.AIR, false);
    }

    /** Grace (ticks) a piston head stays out after its climber left it: time to finish the jump to the next one. */
    private static final int HEAD_GRACE = 10;

    /**
     * Stone Pyramid plates (every 2 ticks). A plate counts while someone stands on it (teams below
     * mcc.assist-below-players: until mcc.rooms.pyramid.hold-seconds after stepping off). Only the group of the plate that
     * was stepped on LAST among the pressed ones is out, the other groups retract, so the climber has to call the next
     * plate and the holders step on in turn. A head never retracts under a player standing on it (plus a short grace), so
     * the spiral stays climbable. Solo (mcc.rooms.pyramid.solo-latch): one player cannot hold and climb, so the plates latch
     * and all groups stay out (the old behaviour).
     */
    private void plates(MrLane l) {
        int x0 = MrCourse.x0(MrCourse.R_PYRAMID), now = g.gameTick;
        List<Player> ps = g.activePlayers(l);
        int n = ps.size(), np = MrCourse.PYR_PLATES.length;
        boolean solo = n <= 1 && g.pyrSoloLatch;
        int hold = n < g.assistBelow ? g.pyrHoldTicks : 0;
        boolean[] on = new boolean[np];
        for (Player p : ps) {
            Location pl = p.getLocation();
            for (int i = 0; i < np; i++) {
                int[] pp = MrCourse.PYR_PLATES[i];
                if (pl.getBlockX() == x0 + pp[0] && pl.getBlockZ() - l.dz() == pp[1] && pl.getY() >= 63.9 && pl.getY() < 64.6) on[i] = true;
            }
            // who stands on which extended head
            for (int j = 0; j < MrCourse.PYR_PISTONS; j++) {
                if (!l.pistonOut[j]) continue;
                BlockFace f = PISTON_FACE[j % 4];
                double hx = x0 + MrCourse.PYR_CX + f.getModX() + 0.5, hz = MrCourse.PYR_CZ + f.getModZ() + 0.5 + l.dz();
                double top = MrCourse.PYR_PISTON_Y0 + j + 1;
                if (Math.abs(pl.getX() - hx) < 0.8 && Math.abs(pl.getZ() - hz) < 0.8 && pl.getY() >= top - 0.05 && pl.getY() < top + 0.75)
                    l.pistonStood[j] = now;
            }
        }
        boolean[] pressed = new boolean[np];
        for (int i = 0; i < np; i++) {
            if (on[i] && !l.plateStand[i]) {   // stepped on: this plate's group takes over
                l.platePress[i] = now;
                GrSounds.CLICK.play(g.online(l));
                if (!solo) for (Player o : g.online(l)) Msg.bar(o, "§e" + MrCourse.PYR_PLATE_NAME[i] + " plate §7pressed");
            }
            l.plateStand[i] = on[i];
            if (on[i]) { l.plateUntil[i] = now + hold; if (solo) l.platesLatched[i] = true; }
            pressed[i] = solo ? l.platesLatched[i] || on[i] : l.plateUntil[i] >= now;
        }
        int active = -1;
        if (!solo) for (int i = 0; i < np; i++) if (pressed[i] && (active < 0 || l.platePress[i] > l.platePress[active])) active = i;
        // plate visuals
        for (int i = 0; i < np; i++) {
            if (pressed[i] == l.platesOn[i]) continue;
            l.platesOn[i] = pressed[i];
            int[] pp = MrCourse.PYR_PLATES[i];
            Block plate = b(l, x0 + pp[0], 64, pp[1]);
            if (plate.getBlockData() instanceof org.bukkit.block.data.AnaloguePowerable ap) {
                ap.setPower(pressed[i] ? 1 : 0);
                plate.setBlockData(ap, false);
            } else if (plate.getBlockData() instanceof org.bukkit.block.data.Powerable pw) {
                pw.setPowered(pressed[i]);
                plate.setBlockData(pw, false);
            }
        }
        // pistons
        for (int j = 0; j < MrCourse.PYR_PISTONS; j++) {
            int grp = j % np;
            boolean want = solo ? pressed[grp] : grp == active;
            if (!want && l.pistonOut[j] && now - l.pistonStood[j] <= HEAD_GRACE) want = true;   // never under a climber
            if (want == l.pistonOut[j]) continue;
            l.pistonOut[j] = want;
            setPiston(l, j, want);
            Location at = b(l, x0 + MrCourse.PYR_CX, MrCourse.PYR_PISTON_Y0 + j, MrCourse.PYR_CZ).getLocation().add(0.5, 0.5, 0.5);
            w().playSound(at, want ? org.bukkit.Sound.BLOCK_PISTON_EXTEND : org.bukkit.Sound.BLOCK_PISTON_CONTRACT, 0.8f, 1f);
        }
    }

    private ItemStack named(Material m, String name) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        if (meta != null) {
            meta.displayName(Msg.c(name).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            it.setItemMeta(meta);
        }
        return it;
    }

    private ItemStack key() { return named(Material.TRIPWIRE_HOOK, "§6Key"); }

    /** Right-click (or, in the house, left-click) on a block of the lane: chest, lock, house props and hoppers. */
    void click(Player p, MrLane l, int k, Block bl) {
        int x0 = MrCourse.x0(k);
        int lx = bl.getX() - x0, ly = bl.getY(), lz = bl.getZ() - l.dz();
        if (k == MrCourse.R_HOUSE) { houseClick(p, l, lx, ly, lz); return; }
        if (k != MrCourse.R_PYRAMID) return;
        if (bl.getType() == Material.CHEST && lx == MrCourse.PYR_CHEST_X && ly == MrCourse.PYR_CHEST_Y && lz == MrCourse.PYR_CHEST_Z) {
            if (!p.getInventory().containsAtLeast(key(), 1)) p.getInventory().addItem(key());
            if (!l.keyTaken) {
                l.keyTaken = true;
                GrSounds.STEP_DONE.play(g.online(l));
                for (Player o : g.online(l)) Msg.bar(o, "§6" + p.getName() + " got the key! §7Take it to the exit.");
            }
            return;
        }
        if (bl.getX() == MrCourse.door(k) && lz >= MrCourse.DOOR_Z0 && lz <= MrCourse.DOOR_Z1) {
            if (p.getInventory().getItemInMainHand().getType() == Material.TRIPWIRE_HOOK) {
                p.getInventory().remove(Material.TRIPWIRE_HOOK);
                GrSounds.KEY_USED.play(g.online(l));
                g.clearStage(l);
            } else {
                GrSounds.WRONG.play(p);
                Msg.bar(p, "§cThe exit is locked. Get the key from the top of the pyramid!");
            }
        }
    }

    // ------------------------------------------------------------------ house

    private void placeProp(MrLane l, int x, int y, int z, Material m) {
        for (int sy = 64; sy < y; sy++) if (b(l, x, sy, z).getType().isAir()) b(l, x, sy, z).setType(Material.SPRUCE_PLANKS, false);
        if (Tagged.door(m)) {
            Door lo = (Door) m.createBlockData();
            lo.setHalf(Bisected.Half.BOTTOM);
            lo.setFacing(BlockFace.SOUTH);
            Door hi = (Door) m.createBlockData();
            hi.setHalf(Bisected.Half.TOP);
            hi.setFacing(BlockFace.SOUTH);
            b(l, x, y, z).setBlockData(lo, false);
            b(l, x, y + 1, z).setBlockData(hi, false);
            return;
        }
        BlockData bd = m.createBlockData();
        if (bd instanceof Directional d && d.getFaces().contains(BlockFace.SOUTH)) d.setFacing(BlockFace.SOUTH);
        b(l, x, y, z).setBlockData(bd, false);
    }

    private static final class Tagged {
        static boolean door(Material m) { return org.bukkit.Tag.DOORS.isTagged(m); }
    }

    // ---- this game's house layout (picked once per game in newGame, the same for every lane)
    /** Pool index of the 5 required items. */
    private final int[] reqPool = new int[5];
    /** Every prop of the house: block and spot {x offset, y, z}; the 5 required ones first (prop i = required item i). */
    private final List<Material> propMat = new java.util.ArrayList<>();
    private final List<int[]> propPos = new java.util.ArrayList<>();

    Material houseReq(int i) { return MrCourse.HOUSE_POOL[reqPool[i]]; }

    String houseReqName(int i) { return MrCourse.HOUSE_POOL_NAME[reqPool[i]]; }

    /**
     * New game: Search the House picks 5 of the {@link MrCourse#HOUSE_POOL} items and spreads them with decoys (lookalikes of
     * the picked items first, then the 5 unpicked pool items, then other lookalikes) over all {@link MrCourse#HOUSE_SPOTS}
     * in a random order. mcc.rooms.house.shuffle false = the fixed MCC 34 layout (its 5 items and spots, extra spots get
     * lookalikes).
     */
    void newGame() {
        int np = MrCourse.HOUSE_POOL.length, ns = MrCourse.HOUSE_SPOTS.length;
        List<Integer> pool = new java.util.ArrayList<>();
        for (int i = 0; i < np; i++) pool.add(i);
        if (g.houseShuffle) java.util.Collections.shuffle(pool, rnd);
        for (int i = 0; i < 5; i++) reqPool[i] = pool.get(i);
        List<Material> decoys = new java.util.ArrayList<>();
        if (!g.houseShuffle) decoys.addAll(Arrays.asList(MrCourse.HOUSE_DECOY));
        for (int i = 0; i < 5; i++) decoys.addAll(Arrays.asList(MrCourse.HOUSE_LOOK[reqPool[i]]));
        for (int i = 5; i < np; i++) decoys.add(MrCourse.HOUSE_POOL[pool.get(i)]);
        for (int i = 5; i < np; i++) decoys.addAll(Arrays.asList(MrCourse.HOUSE_LOOK[pool.get(i)]));
        List<Material> items = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) items.add(houseReq(i));
        for (int i = 0; items.size() < ns && i < decoys.size(); i++) items.add(decoys.get(i));
        List<int[]> spots = new java.util.ArrayList<>(Arrays.asList(MrCourse.HOUSE_SPOTS));
        if (g.houseShuffle) java.util.Collections.shuffle(spots, rnd);
        // doors need a floor spot: place them first, then everything else in order
        int[][] at = new int[items.size()][];
        boolean[] used = new boolean[spots.size()];
        for (int pass = 0; pass < 2; pass++)
            for (int i = 0; i < items.size(); i++) {
                boolean door = Tagged.door(items.get(i));
                if ((pass == 0) != door) continue;
                for (int j = 0; j < spots.size(); j++) {
                    if (used[j] || (door && spots.get(j)[1] != 64)) continue;
                    used[j] = true;
                    at[i] = spots.get(j);
                    break;
                }
            }
        propMat.clear();
        propPos.clear();
        for (int i = 0; i < items.size(); i++) {
            if (at[i] == null) { if (i < 5) g.log("house: no spot for required item " + items.get(i)); continue; }
            propMat.add(items.get(i));
            propPos.add(at[i]);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) sb.append(i == 0 ? "" : ", ").append(houseReqName(i));
        g.log("Search the House: " + sb + " (" + propMat.size() + " props)");
    }

    /** All props back, slot borders red. */
    private void houseProps(MrLane l) {
        int x0 = MrCourse.x0(MrCourse.R_HOUSE);
        for (int i = 0; i < propMat.size(); i++) {
            int[] ps = propPos.get(i);
            placeProp(l, x0 + ps[0], ps[1], ps[2], propMat.get(i));
        }
        for (int i = 0; i < 5; i++) slotBorder(l, i, false);
    }

    private void slotBorder(MrLane l, int i, boolean done) {
        int x = MrCourse.x0(MrCourse.R_HOUSE) + MrCourse.houseSlotX(i);
        Material m = done ? Material.LIME_CONCRETE : Material.RED_TERRACOTTA;
        b(l, x, 66, 1).setType(m, false);
        b(l, x, 68, 1).setType(m, false);
    }

    /** The five framed pictures over the hoppers (item displays on the red wall) show this game's required items. */
    private void spawnHouseFrames(MrLane l) {
        int x0 = MrCourse.x0(MrCourse.R_HOUSE);
        for (int i = 0; i < 5; i++) {
            final Material m = houseReq(i);
            Location at = new Location(w(), x0 + MrCourse.houseSlotX(i) + 0.5, 67.5, 2.05 + l.dz());
            l.slotDisplay[i] = w().spawn(at, ItemDisplay.class, d -> {
                tag(d, l);
                d.setItemStack(new ItemStack(m));
                d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.8f, 0.8f, 0.8f), new AxisAngle4f()));
            }).getUniqueId();
        }
    }

    /** Index of the prop at this lane-local block (either half of a door), or -1. */
    private int propAt(int lx, int ly, int lz) {
        for (int i = 0; i < propPos.size(); i++) {
            int[] ps = propPos.get(i);
            if (ps[0] == lx && ps[2] == lz && (ly == ps[1] || (Tagged.door(propMat.get(i)) && ly == ps[1] + 1))) return i;
        }
        return -1;
    }

    /** Right-click in the house: the hoppers under the frames take the items; props must be broken (houseDig). */
    private void houseClick(Player p, MrLane l, int lx, int ly, int lz) {
        if (ly == 65 && lz == 2) {
            for (int i = 0; i < 5; i++) {
                if (MrCourse.houseSlotX(i) != lx) continue;
                if (l.reqDeposited[i]) { Msg.bar(p, "§7The " + houseReqName(i) + " is already in."); return; }
                PlayerInventory inv = p.getInventory();
                if (!inv.contains(houseReq(i))) {
                    GrSounds.WRONG.play(p);
                    Msg.bar(p, "§cThis hopper needs the §f" + houseReqName(i));
                    return;
                }
                inv.remove(houseReq(i));
                l.reqDeposited[i] = true;
                slotBorder(l, i, true);
                GrSounds.INGREDIENT.play(g.online(l));
                int n = count(l.reqDeposited);
                for (Player o : g.online(l)) Msg.bar(o, "§a" + houseReqName(i) + " handed in! §7(" + n + "/5)");
                if (n >= 5) g.clearStage(l);
                return;
            }
            return;
        }
        int i = propAt(lx, ly, lz);
        if (i >= 0 && !(i < 5 && l.reqTaken[i]))
            Msg.bar(p, "§7Break it with the right tool: §fpickaxe §7for stone and metal, §faxe §7for wood and plants");
    }

    /**
     * Mining a house prop. {@code broken} false = the player just started digging (left click): the wrong tool costs the
     * 2.5 s penalty at once. {@code broken} true = the block broke (BlockBreakEvent): a required item with the right tool is
     * taken, a decoy costs the penalty.
     */
    void houseDig(Player p, MrLane l, Block bl, boolean broken) {
        int x0 = MrCourse.x0(MrCourse.R_HOUSE);
        int i = propAt(bl.getX() - x0, bl.getY(), bl.getZ() - l.dz());
        if (i < 0 || (i < 5 && l.reqTaken[i])) return;
        if (locked(p)) return;
        Material m = propMat.get(i);
        boolean axe = MrCourse.houseAxe(m);
        Material held = p.getInventory().getItemInMainHand().getType();
        boolean right = axe ? org.bukkit.Tag.ITEMS_AXES.isTagged(held) : org.bukkit.Tag.ITEMS_PICKAXES.isTagged(held);
        if (!right) {
            GrSounds.WRONG.play(p);
            Msg.bar(p, "§cWrong tool! §7That needs the §f" + (axe ? "axe" : "pickaxe") + " §7(2.5s penalty)");
            lockOut(p);
            return;
        }
        if (!broken) return;
        if (i >= 5) {
            GrSounds.WRONG.play(p);
            Msg.bar(p, "§cThat's not one of the required items §7(2.5s penalty)");
            lockOut(p);
            return;
        }
        l.reqTaken[i] = true;
        int[] ps = propPos.get(i);
        b(l, x0 + ps[0], ps[1], ps[2]).setType(Material.AIR, false);
        if (Tagged.door(m)) b(l, x0 + ps[0], ps[1] + 1, ps[2]).setType(Material.AIR, false);
        w().spawnParticle(Particle.BLOCK, b(l, x0 + ps[0], ps[1], ps[2]).getLocation().add(0.5, 0.5, 0.5), 20, 0.3, 0.3, 0.3, m.createBlockData());
        p.getInventory().addItem(named(m, "§f" + houseReqName(i)));
        GrSounds.ACTION.play(g.online(l));
        for (Player o : g.online(l)) Msg.bar(o, "§a" + p.getName() + " found the " + houseReqName(i) + "! §7Put it in its hopper.");
    }

    // ------------------------------------------------------------------ townhouse

    /** Inside one of the honey shafts, off the ground (sliding), below the deck. */
    boolean inTownShaft(Player p, MrLane l) {
        int x0 = MrCourse.x0(MrCourse.R_TOWN);
        Location pl = p.getLocation();
        double lz = pl.getZ() - l.dz();
        if (lz < MrCourse.TOWN_SHAFT_Z0 || lz >= MrCourse.TOWN_SHAFT_Z1 || pl.getY() < MrCourse.TOWN_SHAFT_MIN_Y || pl.getY() >= MrCourse.TOWN_DECK_Y)
            return false;
        for (int s : MrCourse.TOWN_SHAFTS) if (pl.getX() >= x0 + s && pl.getX() < x0 + s + 2) return true;
        return false;
    }

    /** A target of this room that is not lit yet. */
    boolean isUnlitTarget(MrLane l, int k, Block hit) {
        int[][] ts = k == MrCourse.R_WEST ? MrCourse.westTargets() : MrCourse.townTargets();
        int lz = hit.getZ() - l.dz();
        for (int i = 0; i < ts.length; i++) if (ts[i][0] == hit.getX() && ts[i][1] == hit.getY() && ts[i][2] == lz) return !l.targetLit[i];
        return false;
    }
}
