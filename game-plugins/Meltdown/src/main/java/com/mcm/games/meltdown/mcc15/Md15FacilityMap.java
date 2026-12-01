package com.mcm.games.meltdown.mcc15;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapCursor;
import org.bukkit.map.MapCursorCollection;
import org.bukkit.map.MapPalette;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;

import java.awt.Color;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Facility Map item (PLAN 6.9; reference frames rules_000113 / 000322 / 000325, mcc26_015455): every zone drawn
 * in its meltdown colour (grey safe, yellow, orange, red, black gone), locked zones hatched, capture stacks with
 * crates left as blue squares with a gold centre, this round's entrance stubs, a blue frame, your own cursor and
 * your teammates as blue markers. Facility: 1 px = 1 block, world x -32..95 / z 2080..2207. Laboratory: 1 px = 2 blocks,
 * the 31-room grid in the MCC look (wiki_MD-Layout.png, rules_000113): grey stubs = the 10 team entrances, light
 * connectors = open doorways (dark = locked, black = shut), blue = capture rooms and core while safe, hatched = locked.
 */
@SuppressWarnings("deprecation")
final class Md15FacilityMap extends MapRenderer {
    private static final Color BG = new Color(0x10, 0x10, 0x14), OUTLINE = new Color(0xE0, 0xE0, 0xE0),
            SAFE = new Color(0xA9, 0xAA, 0xB6), WARN = new Color(0xE6, 0xD2, 0x1E), ORANGE = new Color(0xE0, 0x7A, 0x1E),
            MELT = new Color(0xB8, 0x14, 0x14), GONE = new Color(0, 0, 0), HATCH_A = new Color(0x3A, 0x3A, 0x44),
            HATCH_B = new Color(0x24, 0x24, 0x2C), CP = new Color(0x3A, 0x7B, 0xA8), CP_GOLD = new Color(0xF2, 0xC3, 0x18),
            STUB = new Color(0x7A, 0x7A, 0x82), FRAME = new Color(0x1E, 0x8C, 0xE6), CP_ORANGE = new Color(0xD8, 0x6C, 0x10),
            CONNECT = new Color(0xC8, 0xC8, 0xD0), LOCKED_DOOR = new Color(0x50, 0x50, 0x5A);

    private final Md15Game g;
    private final byte[] image = new byte[128 * 128];
    private long version;
    private long builtAtTick = -100;
    private final Map<UUID, Long> drawn = new HashMap<>();
    private final Map<Color, Byte> palette = new HashMap<>();

    Md15FacilityMap(Md15Game g) {
        super(true);
        this.g = g;
    }

    private byte c(Color col) { return palette.computeIfAbsent(col, MapPalette::matchColor); }

    private int px(int x) { return Math.floorDiv(x - g.layout.mapOriginX, g.layout.mapScale); }

    private int pz(int z) { return Math.floorDiv(z - g.layout.mapOriginZ, g.layout.mapScale); }

    private Color stageColor(Md15Zone z) {
        return switch (z.stage) {
            case SAFE -> SAFE;
            case WARN -> WARN;
            case ORANGE -> ORANGE;
            case MELTING -> MELT;
            case GONE -> GONE;
        };
    }

    /** Rebuilds the shared image at most once a second; bumps the version only when something changed. */
    private void rebuild() {
        long now = org.bukkit.Bukkit.getCurrentTick();
        if (now - builtAtTick < 20 && builtAtTick >= 0) return;
        builtAtTick = now;
        byte[] img = new byte[128 * 128];
        java.util.Arrays.fill(img, c(BG));
        Md15Layout lay = g.layout;
        if (lay.gridMap) {
            // MCC look (frame rules_000113): entrance stubs, door connectors, rooms with a white outline
            for (Md15Map.Box st : lay.stubs) rect(img, px(st.x1()), pz(st.z1()), px(st.x2()), pz(st.z2()), c(STUB), null);
            for (Md15Meltdown.Door d : g.meltdown.doors) {
                if (d.def.zoneA().equals(d.def.zoneB())) continue;          // entrance doors are part of the stubs
                Md15Map.Box b = d.def.box();
                Color col = switch (d.state) {
                    case OPEN -> CONNECT;
                    case CLOSED -> LOCKED_DOOR;
                    case LOWERING, SHUT -> GONE;
                };
                rect(img, px(b.x1()), pz(b.z1()), px(b.x2()), pz(b.z2()), c(col), null);
            }
        }
        for (String id : lay.drawOrder) {
            Md15Zone z = g.meltdown.byId.get(id);
            if (z == null) continue;
            Md15Map.Box b = lay.drawBox(id);
            Color fill = stageColor(z);
            if (lay.gridMap && z.stage == Md15Zone.Stage.SAFE && lay.captureZones.contains(id)) fill = CP;
            int x1 = px(b.x1()), x2 = px(b.x2()), y1 = pz(b.z1()), y2 = pz(b.z2());
            for (int x = x1; x <= x2; x++)
                for (int y = y1; y <= y2; y++) {
                    byte p;
                    if (x == x1 || x == x2 || y == y1 || y == y2) p = c(OUTLINE);
                    else if (z.locked && z.stage != Md15Zone.Stage.GONE) p = (((x + y) / 2) & 1) == 0 ? c(HATCH_A) : c(HATCH_B);
                    else p = c(fill);
                    set(img, x, y, p);
                }
        }
        for (Md15Map.CapturePoint cp : lay.capturePoints) icon(img, cp);
        icon(img, lay.coreStack);
        if (!lay.gridMap) {
            for (Md15Teams.Side s : g.teams.sides.values()) {
                if (!s.playing || s.spawnId == null) continue;
                int cx = px(s.sx), cy = pz(s.sz);
                for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) set(img, cx + dx, cy + dy, c(STUB));
            }
        }
        for (int i = 0; i < 128; i++)
            for (int k = 0; k < 2; k++) {
                set(img, i, k, c(FRAME)); set(img, i, 127 - k, c(FRAME));
                set(img, k, i, c(FRAME)); set(img, 127 - k, i, c(FRAME));
            }
        if (!java.util.Arrays.equals(img, image)) {
            System.arraycopy(img, 0, image, 0, img.length);
            version++;
        }
    }

    private static void rect(byte[] img, int x1, int y1, int x2, int y2, byte v, Object unused) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) set(img, x, y, v);
    }

    private void icon(byte[] img, Md15Map.CapturePoint cp) {
        if (g.crates.remaining(cp.id()) <= 0) return;
        int cx = px(cp.x()), cy = pz(cp.z());
        // MCC: orange square with a yellow centre (wiki MD-Layout); the facility keeps its blue frame
        Color ring = g.layout.gridMap ? CP_ORANGE : CP;
        for (int dx = -2; dx <= 2; dx++)
            for (int dy = -2; dy <= 2; dy++)
                set(img, cx + dx, cy + dy, Math.abs(dx) <= 1 && Math.abs(dy) <= 1 ? c(CP_GOLD) : c(ring));
    }

    private static void set(byte[] img, int x, int y, byte v) {
        if (x < 0 || y < 0 || x > 127 || y > 127) return;
        img[y * 128 + x] = v;
    }

    @Override
    public void render(MapView view, MapCanvas canvas, Player player) {
        if (g.world == null || !g.active()) return;
        rebuild();
        UUID id = player.getUniqueId();
        Long had = drawn.get(id);
        if (had == null || had != version) {
            for (int y = 0; y < 128; y++)
                for (int x = 0; x < 128; x++) canvas.setPixel(x, y, image[y * 128 + x]);
            drawn.put(id, version);
        }
        MapCursorCollection cursors = new MapCursorCollection();
        Md15Teams.Side side = g.teams.side(id);
        if (side != null) {
            for (UUID m : side.members) {
                if (m.equals(id) || !g.teams.alive.contains(m)) continue;
                Player mp = org.bukkit.Bukkit.getPlayer(m);
                if (mp != null && mp.getWorld() == g.world) cursors.addCursor(cursor(mp.getLocation(), MapCursor.Type.BLUE_MARKER, g.layout));
            }
        }
        if (player.getWorld() == g.world) cursors.addCursor(cursor(player.getLocation(), MapCursor.Type.PLAYER, g.layout));
        canvas.setCursors(cursors);
    }

    private static MapCursor cursor(Location l, MapCursor.Type type, Md15Layout lay) {
        double px = (l.getX() - lay.mapOriginX) / lay.mapScale, py = (l.getZ() - lay.mapOriginZ) / lay.mapScale;
        int cx = (int) Math.max(-128, Math.min(127, Math.floor(px * 2) - 128)), cy = (int) Math.max(-128, Math.min(127, Math.floor(py * 2) - 128));
        int dir = (int) (((l.getYaw() % 360 + 360) % 360) / 22.5) & 15;
        return new MapCursor((byte) cx, (byte) cy, (byte) dir, type, true);
    }

    /** New game: every viewer gets a full redraw. */
    void reset() {
        drawn.clear();
        builtAtTick = -100;
        version++;
    }
}
