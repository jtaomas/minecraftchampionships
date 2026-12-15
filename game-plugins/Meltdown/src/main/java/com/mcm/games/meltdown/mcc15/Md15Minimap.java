package com.mcm.games.meltdown.mcc15;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * owner 2026-12-15: the MCC Meltdown minimap, top-left under the core's team row. Matched against meltdown_refs/
 * minimap_starting.webp, minimap_melting_door_siren.webp, triple_freeze_teamrow_kills.webp and tab_menu.webp: the 7x7
 * diamond of equal squares on a dark panel; normal rooms lavender-grey with a white edge, the capture labs (and the core
 * once its crates open) blue with a gold dot, the locked reactor wings and core dark and hatched, warning/melting rooms red
 * (melting ones pulse), melted rooms dark with a faint outline; the player is a small white arrow. Hidden while frozen
 * (freeze_banner_frozen.webp shows no map).
 * <p>Drawn as the name of an extra boss bar per player, in the font {@code mcmmd:minimap} (resourcepack/src/meltdown_hud.py).
 * Every glyph is coloured R=253, G=its top y in GUI px, B=its height; a core text shader line (see meltdown_hud.py
 * MINIMAP_GLSL, to be merged into the HUD overlay's rendertype_text.vsh) pins those glyphs to the left edge at that y and
 * draws them in their own colours. Only for pack players on 1.21/1.21.1 clients (the overlay's pack format) and only while
 * {@code mcc15.minimap.enabled} is true: without the shader line the glyphs would sit at the top centre.
 */
final class Md15Minimap {
    static final Key FONT = Key.key("mcmmd", "minimap");
    static final char PANEL = '\uE000', GREY = '\uE010', CAPTURE = '\uE011', LOCKED = '\uE012', RED = '\uE013', GONE = '\uE014',
            RED_HI = '\uE015', ARROW0 = '\uE020';
    /** Image widths + 1 (the advance pin pixel) + 1 = the client's advance. */
    static final int PANEL_W = 89, CELL = 9, PITCH = 11, ORIGIN = 7, ARROW = 7;

    private final Md15Game g;
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final Map<UUID, Integer> proto = new HashMap<>();
    boolean enabled;
    int top = 24;
    private int ticks;

    Md15Minimap(Md15Game g) { this.g = g; }

    void hideAll() {
        for (Map.Entry<UUID, BossBar> e : bars.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null) p.hideBossBar(e.getValue());
        }
        bars.clear();
    }

    /** Every 2 ticks while the round runs; redraws every 4 ticks. */
    void fastTick() {
        if (!enabled || !g.layout.gridMap) return;
        if ((ticks += 2) % 4 != 0) return;
        for (UUID id : g.teams.sideOf.keySet()) {
            Player p = Bukkit.getPlayer(id);
            boolean show = p != null && p.getWorld() == g.world && g.teams.alive.contains(id) && !g.combat.isFrozen(id)
                    && com.mcm.api.McmFx.hasPack(p) && supported(p);
            BossBar bar = bars.get(id);
            if (!show) {
                if (bar != null && p != null) p.hideBossBar(bar);
                if (bar != null) bars.remove(id);
                continue;
            }
            Component name = render(p);
            if (bar == null) {
                bar = BossBar.bossBar(name, 0f, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
                bars.put(id, bar);
                p.showBossBar(bar);
            } else bar.name(name);
        }
    }

    // ------------------------------------------------------------------ drawing

    private final class Pen {
        final TextComponent.Builder b = Component.text();
        int x;
        void glyph(int at, int y, char ch, int h, int advance) {
            move(at);
            b.append(Component.text(String.valueOf(ch)).font(FONT).color(TextColor.color(253, Math.max(0, Math.min(255, y)), h)));
            x += advance;
        }
        void move(int to) {
            int d = to - x;
            StringBuilder s = new StringBuilder();
            for (int k = 7; k >= 0; k--) {
                int v = 1 << k;
                while (d >= v) { s.append((char) (0xF001 + k)); d -= v; }
                while (-d >= v) { s.append((char) (0xF011 + k)); d += v; }
            }
            if (!s.isEmpty()) b.append(Component.text(s.toString()).font(FONT));
            x = to;
        }
    }

    Component render(Player p) {
        Pen pen = new Pen();
        pen.glyph(0, top, PANEL, PANEL_W, PANEL_W + 2);
        boolean pulse = (ticks / 10) % 2 == 0;
        Md15Zone near = null;
        double best = Double.MAX_VALUE;
        Location l = p.getLocation();
        for (Md15Zone z : g.meltdown.zones) {
            int[] rc = grid(z.id);
            if (rc == null) continue;
            pen.glyph(ORIGIN + rc[1] * PITCH, top + ORIGIN + rc[0] * PITCH, cell(z, pulse), CELL, CELL + 2);
            Md15Map.Box b = z.box;
            double dx = Math.max(0, Math.max(b.x1() - l.getX(), l.getX() - b.x2() - 1));
            double dz = Math.max(0, Math.max(b.z1() - l.getZ(), l.getZ() - b.z2() - 1));
            double d = dx * dx + dz * dz;
            if (d < best) { best = d; near = z; }
        }
        if (near != null) {
            int[] rc = grid(near.id);
            Md15Map.Box b = near.box;
            double fx = clamp((l.getX() - b.x1()) / (b.x2() - b.x1() + 1.0)), fz = clamp((l.getZ() - b.z1()) / (b.z2() - b.z1() + 1.0));
            int ax = ORIGIN + rc[1] * PITCH + (int) Math.round(fx * CELL) - ARROW / 2;
            int ay = top + ORIGIN + rc[0] * PITCH + (int) Math.round(fz * CELL) - ARROW / 2;
            int dir = Math.floorMod(Math.round(((l.getYaw() + 180f) % 360f + 360f) % 360f / 45f), 8);
            pen.glyph(ax, ay, (char) (ARROW0 + dir), ARROW, ARROW + 2);
        }
        pen.move(0);                    // total advance 0: the boss bar centres an empty line, the shader takes x from there
        return pen.b.build();
    }

    private static double clamp(double v) { return Math.max(-0.25, Math.min(1.25, v)); }

    private char cell(Md15Zone z, boolean pulse) {
        return switch (z.stage) {
            case GONE -> GONE;
            case MELTING -> pulse ? RED_HI : RED;
            case WARN, ORANGE -> RED;
            case SAFE -> {
                if (z.locked) yield LOCKED;
                String t = g.layout.zoneType.getOrDefault(z.id, "");
                if (t.equals("CAPTURE")) yield CAPTURE;
                if (t.equals("CORE")) yield g.meltdown.coreCratesOpen ? CAPTURE : LOCKED;
                yield GREY;
            }
        };
    }

    /** Laboratory room ids are "L" + row + column; the core is the middle. */
    static int[] grid(String id) {
        if ("CORE".equals(id)) return new int[]{3, 3};
        if (id.length() == 3 && id.charAt(0) == 'L' && Character.isDigit(id.charAt(1)) && Character.isDigit(id.charAt(2)))
            return new int[]{id.charAt(1) - '0', id.charAt(2) - '0'};
        return null;
    }

    // ------------------------------------------------------------------ client version (ViaVersion)

    /** 1.21 / 1.21.1 (protocol 767): the only clients that load the format-34 shader overlay. Without ViaVersion: native. */
    private boolean supported(Player p) {
        int v = proto.computeIfAbsent(p.getUniqueId(), k -> protocolOf(p));
        return v < 0 || v == 767 || v == 774 || v == 777;   // owner 2026-12-15: 1.21.1, 1.21.11 and 26.3 have the shader overlay
    }

    private static Method viaVersion;
    private static Object viaApi;
    private static boolean viaTried;

    private static int protocolOf(Player p) {
        try {
            if (!viaTried) {
                viaTried = true;
                Plugin via = Bukkit.getPluginManager().getPlugin("ViaVersion");
                if (via != null) {
                    Class<?> c = Class.forName("com.viaversion.viaversion.api.Via", true, via.getClass().getClassLoader());
                    viaApi = c.getMethod("getAPI").invoke(null);
                    viaVersion = viaApi.getClass().getMethod("getPlayerVersion", UUID.class);
                }
            }
            if (viaVersion == null) return -1;
            return (int) viaVersion.invoke(viaApi, p.getUniqueId());
        } catch (Throwable t) {
            return -1;
        }
    }

    void forget(UUID id) { proto.remove(id); bars.remove(id); }
}
