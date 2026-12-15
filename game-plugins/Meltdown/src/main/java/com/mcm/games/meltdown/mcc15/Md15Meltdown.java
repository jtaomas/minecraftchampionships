package com.mcm.games.meltdown.mcc15;

import com.mcm.api.McmFx;
import com.mcm.api.McmGameContext;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Lightable;
import org.bukkit.entity.Player;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Outside-in meltdown schedule, melting columns, doors and the timed facility events (PLAN section 4, 3.2, 6.3).
 * All times are round-clock seconds after release; every block edit goes through the journal.
 */
final class Md15Meltdown {
    static final Material SHUTTER = Material.POLISHED_BLACKSTONE_BRICKS;

    record Wave(int warn, List<String> zones, int holdMeltUntil) {}

    enum DoorState { CLOSED, OPEN, LOWERING, SHUT }

    static final class Door {
        final Md15Map.DoorDef def;
        DoorState state = DoorState.CLOSED;
        int lowerStart;
        int rows;
        Door(Md15Map.DoorDef def) { this.def = def; }
    }

    /** Clears what is left of a gone zone, a slice per fast tick. */
    private static final class Sweep {
        final Md15Zone zone;
        int x, z;
        Sweep(Md15Zone zone) { this.zone = zone; this.x = zone.box.x1(); this.z = zone.box.z1(); }
    }

    private final Md15Game g;
    final List<Md15Zone> zones = new ArrayList<>();
    final Map<String, Md15Zone> byId = new HashMap<>();
    final List<Door> doors = new ArrayList<>();
    private final ArrayDeque<Sweep> sweeps = new ArrayDeque<>();

    boolean innerRingOpen, captureOpen, coreDoorsOpen, coreCratesOpen, fullMeltdown;

    Md15Meltdown(Md15Game g) { this.g = g; }

    /** New game: zones and doors of the chosen layout. */
    void init(Md15Layout l) {
        zones.clear();
        byId.clear();
        doors.clear();
        sweeps.clear();
        for (int i = 0; i < l.zones.size(); i++) {
            Md15Zone z = new Md15Zone(i, l.zones.get(i));
            zones.add(z);
            byId.put(z.id, z);
        }
        for (Md15Map.DoorDef d : l.doors) doors.add(new Door(d));
    }

    /** Once per game: remember the warning lamps (redstone lamps) each zone owns. */
    void scanLamps() {
        for (Md15Zone z : zones) {
            z.lamps.clear();
            if (g.layout.lamps != null) {
                for (int[] p : g.layout.lamps.getOrDefault(z.id, List.of())) {
                    Block bl = g.world.getBlockAt(p[0], p[1], p[2]);
                    if (bl.getType() == Material.REDSTONE_LAMP) z.lamps.add(bl);
                }
                continue;
            }
            Md15Map.Box b = z.box;
            for (int x = b.x1(); x <= b.x2(); x++)
                for (int y = b.y1(); y <= b.y2(); y++)
                    for (int zz = b.z1(); zz <= b.z2(); zz++) {
                        if (g.layout.ownerIndex(x, y, zz) != z.index) continue;
                        Block bl = g.world.getBlockAt(x, y, zz);
                        if (bl.getType() == Material.REDSTONE_LAMP) z.lamps.add(bl);
                    }
        }
    }

    /** Fresh schedule for a new round. */
    void resetRound() {
        sweeps.clear();
        innerRingOpen = captureOpen = coreDoorsOpen = coreCratesOpen = fullMeltdown = false;
        for (Md15Zone z : zones) {
            z.reset();
            z.warnAt = z.orangeAt = z.meltAt = z.goneAt = Integer.MAX_VALUE;
            z.holdMeltUntil = 0;
        }
        for (Wave w : g.waves) {
            for (String id : w.zones()) {
                Md15Zone z = byId.get(id);
                if (z == null) continue;
                z.warnAt = w.warn();
                z.orangeAt = w.warn() + g.warnSeconds;
                z.holdMeltUntil = w.holdMeltUntil();
                z.meltAt = Math.max(z.orangeAt + g.orangeSeconds, w.holdMeltUntil());
                z.goneAt = z.meltAt + g.meltSeconds;
            }
        }
        for (String id : g.layout.innerZones) { Md15Zone z = byId.get(id); if (z != null) z.locked = true; }
        byId.get("CORE").locked = true;
        for (Door d : doors) { d.state = DoorState.CLOSED; d.rows = 0; }
    }

    Md15Zone zoneAt(int x, int y, int z) {
        int i = g.layout.ownerIndex(x, y, z);
        return i < 0 ? null : zones.get(i);
    }

    /** The zone a player stands in (feet block, else the block under them). */
    Md15Zone zoneOf(Player p) {
        Location l = p.getLocation();
        Md15Zone z = zoneAt(l.getBlockX(), l.getBlockY(), l.getBlockZ());
        return z != null ? z : zoneAt(l.getBlockX(), l.getBlockY() - 1, l.getBlockZ());
    }

    // ================================================================== release & events

    void release() {
        for (Door d : doors) if (d.def.kind() == Md15Map.DoorKind.RING) open(d);
    }

    private void open(Door d) {
        Md15Map.Box b = d.def.box();
        int changed = 0;
        for (int x = b.x1(); x <= b.x2(); x++)
            for (int y = b.y1(); y <= b.y2(); y++)
                for (int z = b.z1(); z <= b.z2(); z++) {
                    Block bl = g.world.getBlockAt(x, y, z);
                    if (!bl.getType().isAir()) { g.journal.set(bl, Material.AIR); changed++; }
                }
        d.state = DoorState.OPEN;
        d.rows = 0;
        if (changed == 0) return;           // laboratory doorways are open from the start: no sound
        Location c = new Location(g.world, b.cx(), b.y1() + 1, b.cz());
        g.world.playSound(c, Sound.BLOCK_IRON_DOOR_OPEN, 1.5f, 0.6f);
        g.world.spawnParticle(Particle.CLOUD, c, 15, (b.x2() - b.x1()) / 2.0, 1, (b.z2() - b.z1()) / 2.0, 0.02);
    }

    /** Each second while the round runs. */
    void second(int clock) {
        if (!innerRingOpen && clock >= g.innerRingAt) {
            innerRingOpen = true;
            for (Door d : doors)
                if ((d.def.kind() == Md15Map.DoorKind.LOCKED || d.def.kind() == Md15Map.DoorKind.CUT) && d.state == DoorState.CLOSED) open(d);
            for (String id : g.layout.innerZones) { Md15Zone z = byId.get(id); if (z != null) z.locked = false; }
            g.announce("§b§lDoors to the inner ring are now open!", Sound.BLOCK_PISTON_CONTRACT, McmGameContext.BANNER_DOOR, "INNER RING\nDOORS OPEN!");
        }
        if (!captureOpen && clock >= g.captureAt) {
            captureOpen = true;
            g.crates.unlockCapturePoints();
            g.announce("§b§lCapture crates are now accessible!", Sound.BLOCK_NOTE_BLOCK_PLING, McmGameContext.BANNER_CHEST, "CAPTURE CRATES\nUNLOCKED!");   // MCC: aqua bold (frame 015605)
        }
        if (!coreDoorsOpen && clock >= g.coreDoorsAt) {
            coreDoorsOpen = true;
            openCoreCase();
            for (Door d : doors) if (d.def.kind() == Md15Map.DoorKind.CORE && d.state == DoorState.CLOSED) open(d);
            byId.get("CORE").locked = false;
            g.announce("§b§lDoors to the central core are now open!", Sound.BLOCK_PISTON_CONTRACT, McmGameContext.BANNER_DOOR, "CORE DOORS\nOPEN!");
        }
        if (!coreCratesOpen && clock >= g.coreCratesAt) {
            coreCratesOpen = true;
            g.crates.unlockCore();
            g.announce("§b§lCapture crates are now accessible!", Sound.BLOCK_NOTE_BLOCK_PLING, McmGameContext.BANNER_CHEST, "CAPTURE CRATES\nUNLOCKED!");
        }
        if (!fullMeltdown && clock >= g.fullMeltdownAt) {
            fullMeltdown = true;
            g.announce("§c§lFULL MELTDOWN IMMINENT! §fProtective doors are lowering.", Sound.ENTITY_WITHER_SPAWN, McmGameContext.BANNER_FIRE, "FULL MELTDOWN\nIMMINENT!");
            for (Door d : doors) if (d.state == DoorState.OPEN) startLowering(d, clock);
        }
        tickZones(clock);
        tickDoors(clock);
    }

    /** Removes the glass walls of the purple display case (its perimeter). */
    private void openCoreCase() {
        Md15Map.Box b = g.layout.coreCase;
        if (b == null) return;
        for (int x = b.x1(); x <= b.x2(); x++)
            for (int y = b.y1(); y <= b.y2(); y++)
                for (int z = b.z1(); z <= b.z2(); z++) {
                    boolean edge = x == b.x1() || x == b.x2() || z == b.z1() || z == b.z2();
                    if (!edge) continue;
                    Block bl = g.world.getBlockAt(x, y, z);
                    if (bl.getType().name().contains("GLASS")) g.journal.set(bl, Material.AIR);
                }
        g.world.playSound(new Location(g.world, b.cx(), b.y1() + 2, b.cz()), Sound.BLOCK_GLASS_BREAK, 2f, 0.7f);
    }

    // ================================================================== zones

    private void tickZones(int clock) {
        for (Md15Zone z : zones) {
            if (z.stage == Md15Zone.Stage.SAFE && clock >= z.warnAt) enterWarn(z);
            if (z.stage == Md15Zone.Stage.WARN && clock >= z.orangeAt) z.stage = Md15Zone.Stage.ORANGE;
            if (z.stage == Md15Zone.Stage.ORANGE && clock >= z.meltAt) enterMelting(z, clock);
            if (z.stage == Md15Zone.Stage.MELTING) {
                int since = clock - z.meltStartedClock;
                for (Md15Zone.Column c : z.columns) {
                    if (c.state == 0 && since >= c.start) blacken(z, c);
                    if (c.state == 1 && since >= c.start + 6) vanish(z, c);
                }
                if (since > 0 && since % 7 == 0) for (Player p : playersIn(z)) g.alarm(p, false);
                if ((clock & 1) == 0) {
                    Particle.DustOptions red = new Particle.DustOptions(Color.RED, 1.4f);
                    for (Block lamp : z.lamps) g.world.spawnParticle(Particle.DUST, lamp.getLocation().add(0.5, 0.5, 0.5), 3, 0.4, 0.4, 0.4, red);
                }
                if (since >= g.meltSeconds) enterGone(z);
            }
        }
    }

    private void enterWarn(Md15Zone z) {
        z.stage = Md15Zone.Stage.WARN;
        g.sirens.activate(z);                                  // owner 2026-12-15: door sirens light up, spin and wail
        g.ctx.banner(playersIn(z), McmGameContext.BANNER_FIRE, "MELTDOWN\nWARNING!");   // owner 2026-12-16: MCC event banner (was a subtitle)
        for (Player p : playersIn(z)) g.alarm(p, true);
    }

    private void enterMelting(Md15Zone z, int clock) {
        z.stage = Md15Zone.Stage.MELTING;
        z.meltStartedClock = clock;
        for (Block lamp : z.lamps) {
            BlockData d = lamp.getBlockData();
            if (d instanceof Lightable lt && !lt.isLit()) { lt.setLit(true); g.journal.set(lamp, lt); }
        }
        g.ctx.banner(playersIn(z), McmGameContext.BANNER_FIRE, "ROOM\nMELTING!");   // owner 2026-12-16: MCC event banner
        for (Player p : playersIn(z)) {
            p.sendMessage("§e[▶] §c§lROOM MELTDOWN ALERT! §6Melting has begun.");
            g.alarm(p, true);
        }
        buildColumns(z);
    }

    /** 6x6 columns, each starting at a random second; columns near a doorway go last so the exits stay longest. */
    private void buildColumns(Md15Zone z) {
        z.columns.clear();
        Md15Map.Box b = z.box;
        int latest = Math.max(1, g.meltSeconds - 12);
        for (int x1 = b.x1(); x1 <= b.x2(); x1 += 6)
            for (int z1 = b.z1(); z1 <= b.z2(); z1 += 6) {
                int x2 = Math.min(b.x2(), x1 + 5), z2 = Math.min(b.z2(), z1 + 5);
                boolean nearDoor = false;
                for (Md15Map.DoorDef d : g.layout.doors) {
                    Md15Map.Box db = d.box();
                    if (db.x2() >= x1 - 4 && db.x1() <= x2 + 4 && db.z2() >= z1 - 4 && db.z1() <= z2 + 4) { nearDoor = true; break; }
                }
                int start = nearDoor ? latest : g.rng().nextInt(latest);
                z.columns.add(new Md15Zone.Column(x1, x2, z1, z2, start));
            }
    }

    /** True for blocks of zone z the melt may change. */
    private boolean meltable(Md15Zone z, int x, int y, int zz, Material m) {
        if (m.isAir() || m == Material.LIGHT || m == Material.LAVA) return false;
        if (g.layout.ownerIndex(x, y, zz) != z.index || g.layout.inAnyDoor(x, y, zz)) return false;
        return coreDoorsOpen || !g.layout.inCoreCase(x, y, zz);
    }

    private void blacken(Md15Zone z, Md15Zone.Column c) {
        c.state = 1;
        Md15Map.Box b = z.box;
        for (int x = c.x1; x <= c.x2; x++)
            for (int zz = c.z1; zz <= c.z2; zz++)
                for (int y = b.y1(); y <= b.y2(); y++) {
                    Block bl = g.world.getBlockAt(x, y, zz);
                    Material m = bl.getType();
                    if (!meltable(z, x, y, zz, m)) continue;
                    g.crates.onMelted(x, y, zz);
                    if (m.isOccluding()) {
                        g.journal.set(bl, Material.BLACK_CONCRETE);
                        c.black.add(bl);
                    } else {
                        g.journal.set(bl, Material.AIR);
                    }
                }
        Location at = new Location(g.world, (c.x1 + c.x2 + 1) / 2.0, b.y1() + 3, (c.z1 + c.z2 + 1) / 2.0);
        g.world.playSound(at, Sound.BLOCK_LAVA_EXTINGUISH, 1.2f, 0.7f);
        g.world.spawnParticle(Particle.LARGE_SMOKE, at, 12, (c.x2 - c.x1) / 2.0, 1.5, (c.z2 - c.z1) / 2.0, 0.01);
    }

    private void vanish(Md15Zone z, Md15Zone.Column c) {
        c.state = 2;
        for (Block bl : c.black) if (bl.getType() == Material.BLACK_CONCRETE) g.journal.set(bl, Material.AIR);
        c.black.clear();
        if (z.lavaFill) {
            for (int x = c.x1; x <= c.x2; x++)
                for (int zz = c.z1; zz <= c.z2; zz++) lavaColumn(z, x, zz);
        }
        Location at = new Location(g.world, (c.x1 + c.x2 + 1) / 2.0, z.box.y1() + 1, (c.z1 + c.z2 + 1) / 2.0);
        g.world.playSound(at, Sound.BLOCK_FIRE_EXTINGUISH, 1.0f, 0.5f);
        g.world.spawnParticle(Particle.LAVA, at, 6, (c.x2 - c.x1) / 2.0, 0.5, (c.z2 - c.z1) / 2.0);
    }

    /** Atrium/core: the melted column becomes a lava pool at y60..62 (there is no lava sea under it). */
    private void lavaColumn(Md15Zone z, int x, int zz) {
        if (g.layout.ownerIndex(x, z.box.y1(), zz) != z.index) return;
        for (int y = 60; y <= 62; y++) {
            Block bl = g.world.getBlockAt(x, y, zz);
            if (bl.getType() != Material.LAVA) g.journal.set(bl, Material.LAVA);
        }
    }

    private void enterGone(Md15Zone z) {
        z.stage = Md15Zone.Stage.GONE;
        g.sirens.remove(z);
        sweeps.add(new Sweep(z));
        g.crates.removeZone(z.id);
        g.combat.beginBatch();
        try {
            for (Player p : playersIn(z)) g.combat.eliminate(p.getUniqueId(), Md15Combat.Why.GONE);
        } finally {
            g.combat.endBatch();
        }
        g.onZoneGone(z);
    }

    /** Fast tick: clear what is left of gone zones (about 40k blocks per call). */
    void fastTick() {
        int budget = 40_000;
        while (budget > 0 && !sweeps.isEmpty()) {
            Sweep s = sweeps.peek();
            Md15Map.Box b = s.zone.box;
            int h = b.height();
            while (budget > 0 && s.x <= b.x2()) {
                for (int y = b.y1(); y <= b.y2(); y++) {
                    Block bl = g.world.getBlockAt(s.x, y, s.z);
                    Material m = bl.getType();
                    if (!meltable(s.zone, s.x, y, s.z, m)) continue;
                    g.crates.onMelted(s.x, y, s.z);
                    g.journal.set(bl, Material.AIR);
                }
                if (s.zone.lavaFill) lavaColumn(s.zone, s.x, s.z);
                budget -= h;
                if (++s.z > b.z2()) { s.z = b.z1(); s.x++; }
            }
            if (s.x > b.x2()) sweeps.poll();
        }
    }

    List<Player> playersIn(Md15Zone z) {
        List<Player> out = new ArrayList<>();
        for (UUID id : g.teams.alive) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || p.getWorld() != g.world || p.getGameMode() == GameMode.SPECTATOR) continue;
            if (zoneOf(p) == z) out.add(p);
        }
        return out;
    }

    // ================================================================== doors

    private void startLowering(Door d, int clock) {
        d.state = DoorState.LOWERING;
        d.lowerStart = clock;
        d.rows = 0;
        Md15Map.Box b = d.def.box();
        g.world.playSound(new Location(g.world, b.cx(), b.y2(), b.cz()), Sound.BLOCK_PISTON_EXTEND, 1.5f, 0.5f);
    }

    private void tickDoors(int clock) {
        for (Door d : doors) {
            if (d.state == DoorState.OPEN) {
                Md15Zone a = byId.get(d.def.zoneA()), b = byId.get(d.def.zoneB());
                if (closing(a, clock) || closing(b, clock)) startLowering(d, clock);
            }
            if (d.state != DoorState.LOWERING) continue;
            Md15Map.Box box = d.def.box();
            int h = box.height();
            int want = Math.min(h, (int) Math.ceil((clock - d.lowerStart + 1) * h / (double) Math.max(1, g.doorCloseSeconds)));
            while (d.rows < want) {
                int y = box.y2() - d.rows;
                pushOut(d, y);
                for (int x = box.x1(); x <= box.x2(); x++)
                    for (int z = box.z1(); z <= box.z2(); z++) {
                        Block bl = g.world.getBlockAt(x, y, z);
                        if (bl.getType() != SHUTTER) g.journal.set(bl, SHUTTER);
                    }
                d.rows++;
                g.world.playSound(new Location(g.world, box.cx(), y, box.cz()), Sound.BLOCK_IRON_TRAPDOOR_CLOSE, 1.2f, 0.6f);
            }
            if (d.rows >= h) {
                d.state = DoorState.SHUT;
                g.gameSoundAt(new Location(g.world, box.cx(), box.y1() + 1, box.cz()), "door_close", 1.2f, 64);   // pack: the shutter slams home
                g.sirens.onDoorShut(d);                                // owner 2026-12-15: the room's last door: heavy clank
            }
        }
    }

    private boolean closing(Md15Zone z, int clock) {
        return z != null && (z.gone() || z.melting() && clock - z.meltStartedClock >= g.meltSeconds - g.doorCloseSeconds);
    }

    /** real MCC: anyone (frozen or not) still in a doorway when its shutter reaches them is crushed (owner 2026-12-15). */
    private void pushOut(Door d, int row) {
        Md15Map.Box box = d.def.box();
        for (Player p : g.world.getPlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            Location l = p.getLocation();
            int fx = l.getBlockX(), fy = l.getBlockY(), fz = l.getBlockZ();
            if (!box.containsXZ(fx, fz) || row < fy || row > fy + 1) continue;
            if (fy + 1 < box.y1() || fy > box.y2()) continue;
            g.combat.beginBatch();
            try { g.combat.eliminate(p.getUniqueId(), Md15Combat.Why.DOOR); } finally { g.combat.endBatch(); }
        }
    }

    private static Md15Zone nearer(Location l, Md15Zone a, Md15Zone b) {
        double da = Math.pow(a.box.cx() - l.getX(), 2) + Math.pow(a.box.cz() - l.getZ(), 2);
        double db = Math.pow(b.box.cx() - l.getX(), 2) + Math.pow(b.box.cz() - l.getZ(), 2);
        return da <= db ? a : b;
    }

    /** A spot 1.5 blocks past the door box on the target zone's side. */
    private Location sideOf(Md15Map.DoorDef def, Md15Zone target, Location look) {
        Md15Map.Box door = def.box();
        Md15Zone other = byId.get(def.zoneA().equals(target.id) ? def.zoneB() : def.zoneA());
        double ax = Math.abs(target.box.cx() - other.box.cx()), az = Math.abs(target.box.cz() - other.box.cz());
        double x = Math.max(door.x1() + 0.5, Math.min(door.x2() + 0.5, look.getX()));
        double z = Math.max(door.z1() + 0.5, Math.min(door.z2() + 0.5, look.getZ()));
        if (ax >= az) x = target.box.cx() > door.cx() ? door.x2() + 1.5 : door.x1() - 0.5;
        else z = target.box.cz() > door.cz() ? door.z2() + 1.5 : door.z1() - 0.5;
        return new Location(g.world, x, door.y1(), z, look.getYaw(), look.getPitch());
    }

    // ================================================================== schedule queries

    /** Earliest schedule time strictly after {@code clock}, or -1. */
    int nextEventAfter(int clock) {
        int best = Integer.MAX_VALUE;
        for (Md15Zone z : zones) {
            for (int t : new int[]{z.warnAt, z.orangeAt, z.meltAt, z.meltStartedClock >= 0 ? z.meltStartedClock + g.meltSeconds : z.goneAt}) {
                if (t > clock && t < best) best = t;
            }
        }
        for (int t : new int[]{g.innerRingAt, g.captureAt, g.coreDoorsAt, g.coreCratesAt, g.fullMeltdownAt, g.roundSeconds}) {
            if (t > clock && t < best) best = t;
        }
        return best == Integer.MAX_VALUE ? -1 : best;
    }

    /** Sidebar "Next:" entry: {name, time} of the next headline event, or null. */
    Object[] nextHeadline(int clock) {
        String name = null;
        int best = Integer.MAX_VALUE;
        for (Md15Zone z : zones) {
            if (z.stage.ordinal() < Md15Zone.Stage.MELTING.ordinal() && z.meltAt > clock && z.meltAt < best) { best = z.meltAt; name = "Meltdown"; }
        }
        Object[][] ev = {{g.innerRingAt, "Inner ring"}, {g.captureAt, "Capture crates"}, {g.coreDoorsAt, "Central core"},
                {g.coreCratesAt, "Capture crates"}, {g.fullMeltdownAt, "Full meltdown"}};
        for (Object[] e : ev) {
            int t = (Integer) e[0];
            if (t > clock && t < best) { best = t; name = (String) e[1]; }
        }
        return name == null ? null : new Object[]{name, best};
    }
}
