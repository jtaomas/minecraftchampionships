package com.mcm.games.bingo;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.*;
import java.util.zip.ZipFile;

/**
 * owner 2026-12-18 ("make it permanently in the bottom right"): the whole Bingo card in the bottom-right corner of every
 * player's screen for the whole game, whatever they hold (the offhand map stays as well). The same squares as the map
 * ({@link CardMap.Square}, from {@code BingoGame.cardSnapshot}): grey item squares, lavender challenge squares (the
 * challenge's icon item, no text), the yellow coin bar along the top that shrinks as the value drops, the quantity in
 * the bottom-right corner, green with a check once the viewer's team has it, Lockout: the claiming team's colour with a
 * cross.
 *
 * <p>How it is drawn: the name of an extra boss bar per player (the pack hides the bar sprites, progress 0), in the
 * pack font {@code mcmbingo:card} (resourcepack/src/bingo_hud.py: 14x14 cell glyphs, the 78x78 panel, digits, the
 * baked card icons at U+E100 + their card_icons.txt index). Every glyph is coloured R 252, G = its top inside the card,
 * B 200 (a 14 px cell glyph) or 201 (the 78 px panel); the pack's HUD text shader (resourcepack/src/overlay_hud.py
 * HUD_GLSL) moves those glyphs to the bottom-right corner (4 px margin; above the hotbar on screens narrower than
 * ~408 GUI px) and draws them in their own colours, their drop shadow hidden. x comes from the pen: the line's net
 * advance is 0, so the client starts it at the screen centre. One text node per card row (all glyphs of a row share
 * their colour), negative / positive pack spaces in between.
 *
 * <p>Only for pack players on a client with the HUD shader overlay (1.21.1, 1.21.11, 26.3; like Md15Minimap) and only
 * when the served pack has this font with the same icon index as this jar: anyone else gets nothing (never raw glyphs).
 */
final class CardHud {
    static final Key FONT = Key.key("mcmbingo", "card");
    /** Layout in GUI px (keep in step with resourcepack/src/bingo_hud.py and the HUD shader). */
    static final int CELL = 14, GAP = 1, PAD = 2, STEP = CELL + GAP, CARD = 2 * PAD + 5 * CELL + 4 * GAP;   // 78
    static final int BAR_W = 12, DIGIT_W = 4;
    /** Advances: image width + 1 (every glyph has its top-right pixel pinned, so the client measures the full width). */
    static final int ADV_CELL = CELL + 1, ADV_PANEL = CARD + 1, ADV_DIGIT = DIGIT_W + 1;
    /** Marker colour: R 252, B 200 = 14 px glyph, B 201 = the panel; G = top inside the card. */
    static final int MARK_R = 252, B_CELL = 200, B_PANEL = 201;
    static final char PANEL = '\uE000', SLOT = '\uE001', SLOT_CH = '\uE002', SLOT_DONE = '\uE003', UNKNOWN = '\uE004',
            CLAIM0 = '\uE010', CHECK = '\uE020', CROSS = '\uE021', BAR0 = '\uE030', DIGIT0 = '\uE040', ICON0 = '\uE100',
            SPACE_POS0 = '\uF000', SPACE_NEG0 = '\uF010';
    /** Lockout claim fills, in the pack's order (BingoGame.sideRgb: red .. pink, then grey for anything else). */
    static final int[] CLAIM_RGB = {0xC83232, 0xE07B1A, 0xD8C21E, 0x6CC22E, 0x2E7D2E, 0x1F9C9C, 0x4FB3E6, 0x2F4FC8, 0x8A3FC0,
            0xE07AB0, 0x9A9A9A};

    // ------------------------------------------------------------------ layout (pure; tests and the pack preview use it)

    /** One text node: marker colour (R 252, g, b) and its characters (glyphs and spaces of mcmbingo:card). */
    record Line(int g, int b, String text) { }

    private static Map<Material, Integer> index;

    /** Material -> its tile in card_icons.png (the pack's glyph is ICON0 + that index). Empty without the resource. */
    static synchronized Map<Material, Integer> iconIndex() {
        if (index != null) return index;
        Map<Material, Integer> m = new EnumMap<>(Material.class);
        try (InputStream txt = CardHud.class.getResourceAsStream("/card_icons.txt")) {
            if (txt != null) {
                for (String line : new String(txt.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
                    String[] p = line.trim().split(" ");
                    if (p.length != 2) continue;
                    Material mat = Material.matchMaterial(p[0]);
                    if (mat != null) m.put(mat, Integer.parseInt(p[1]));
                }
            }
        } catch (Exception ignored) { }
        index = m;
        return m;
    }

    private static final class Pen {
        final List<Line> lines = new ArrayList<>();
        StringBuilder cur;
        int x, g, b;

        /** Starts the next text node (marker G / B); the pen keeps its x. */
        void line(int g, int b) { flush(); this.g = g; this.b = b; cur = new StringBuilder(); }

        void glyph(int at, char ch, int advance) { move(at); cur.append(ch); x += advance; }

        void move(int to) {
            int d = to - x;
            for (int k = 7; k >= 0; k--) {
                int v = 1 << k;
                while (d >= v) { cur.append((char) (SPACE_POS0 + k)); d -= v; }
                while (-d >= v) { cur.append((char) (SPACE_NEG0 + k)); d += v; }
            }
            x = to;
        }

        List<Line> done() {
            move(0);
            flush();
            return lines;
        }

        void flush() { if (cur != null) lines.add(new Line(g, b, cur.toString())); cur = null; }
    }

    static int cellX(int cell) { return PAD + (cell % 5) * STEP; }
    static int cellY(int cell) { return PAD + (cell / 5) * STEP; }

    /** The glyph for a claim colour (grey if it is not a team colour). */
    static char claimGlyph(int rgb) {
        for (int i = 0; i < CLAIM_RGB.length; i++) if (CLAIM_RGB[i] == (rgb & 0xFFFFFF)) return (char) (CLAIM0 + i);
        return (char) (CLAIM0 + CLAIM_RGB.length - 1);
    }

    /** Coin bar length in px (0..BAR_W) for a value 0..1; any value above 0 shows at least 1 px (as on the map). */
    static int barLength(double bar) {
        int n = (int) Math.round(BAR_W * Math.max(0, Math.min(1, bar)));
        return bar > 0 && n == 0 ? 1 : n;
    }

    /** The card's text nodes, in drawing order: the panel, then one node per row (backgrounds, icons, bars, digits, marks). */
    static List<Line> lines(List<CardMap.Square> squares) {
        Map<Material, Integer> idx = iconIndex();
        Pen pen = new Pen();
        pen.line(0, B_PANEL);
        pen.glyph(0, PANEL, ADV_PANEL);
        for (int row = 0; row < 5; row++) {
            pen.line(cellY(row * 5), B_CELL);
            for (int col = 0; col < 5; col++) {
                int cell = row * 5 + col;
                CardMap.Square sq = squares != null && cell < squares.size() ? squares.get(cell) : null;
                int x = cellX(cell);
                if (sq == null) { pen.glyph(x, SLOT, ADV_CELL); continue; }
                char bg = sq.mark() == CardMap.Mark.MINE ? SLOT_DONE : sq.mark() == CardMap.Mark.OTHER ? claimGlyph(sq.claimRgb())
                        : sq.challenge() != null ? SLOT_CH : SLOT;
                pen.glyph(x, bg, ADV_CELL);
                Integer ic = sq.icon() == null ? null : idx.get(sq.icon());
                pen.glyph(x, ic != null ? (char) (ICON0 + ic) : UNKNOWN, ADV_CELL);
                pen.glyph(x, (char) (BAR0 + barLength(sq.bar())), ADV_CELL);
                if (sq.mark() == CardMap.Mark.NONE && sq.amount() > 1) {   // right-aligned, like an inventory stack count
                    String n = String.valueOf(Math.min(999, sq.amount()));
                    int dx = x + CELL - n.length() * DIGIT_W;
                    for (int i = 0; i < n.length(); i++) pen.glyph(dx + i * DIGIT_W, (char) (DIGIT0 + (n.charAt(i) - '0')), ADV_DIGIT);
                }
                if (sq.mark() == CardMap.Mark.MINE) pen.glyph(x, CHECK, ADV_CELL);
                else if (sq.mark() == CardMap.Mark.OTHER) pen.glyph(x, CROSS, ADV_CELL);
            }
        }
        return pen.done();
    }

    static Component component(List<Line> lines) {
        TextComponent.Builder b = Component.text();
        for (Line l : lines) {
            if (l.text().isEmpty()) continue;
            b.append(Component.text(l.text()).font(FONT).color(TextColor.color(MARK_R, l.g(), l.b())));
        }
        return b.build();
    }

    // ------------------------------------------------------------------ per-player boss bars

    private final Plugin plugin;
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final Map<UUID, String> shown = new HashMap<>();
    private final Map<UUID, Integer> proto = new HashMap<>();
    /** The served pack has mcmbingo:card with this jar's icon index (checked once per game). */
    private Boolean packOk;

    CardHud(Plugin plugin) { this.plugin = plugin; }

    /** A new game: check the served pack again (it may have been rebuilt), forget client versions. */
    void reset() { hideAll(); packOk = null; proto.clear(); }

    /**
     * Shows each viewer the card in {@code view} (null value: nothing) and hides it from everyone else who had it.
     * Cheap when nothing changed: the name is rebuilt only when the snapshot key does.
     */
    void update(Map<Player, CardMap.Snapshot> view) {
        Set<UUID> keep = new HashSet<>();
        for (Map.Entry<Player, CardMap.Snapshot> e : view.entrySet()) {
            Player p = e.getKey();
            CardMap.Snapshot s = e.getValue();
            if (s == null || !p.isOnline() || !com.mcm.api.McmFx.hasPack(p) || !supported(p) || !packOk()) continue;
            UUID id = p.getUniqueId();
            keep.add(id);
            BossBar bar = bars.get(id);
            if (bar == null) {
                bar = BossBar.bossBar(Component.empty(), 0f, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
                bars.put(id, bar);
            }
            if (!s.key().equals(shown.get(id))) {
                bar.name(component(lines(s.squares().get())));
                shown.put(id, s.key());
            }
            p.showBossBar(bar);   // idempotent; brings it back after a rejoin
        }
        for (Iterator<Map.Entry<UUID, BossBar>> it = bars.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, BossBar> e = it.next();
            if (keep.contains(e.getKey())) continue;
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null) p.hideBossBar(e.getValue());
            shown.remove(e.getKey());
            it.remove();
        }
    }

    void hideAll() {
        for (Map.Entry<UUID, BossBar> e : bars.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null) p.hideBossBar(e.getValue());
        }
        bars.clear();
        shown.clear();
    }

    // ------------------------------------------------------------------ served pack check

    private boolean packOk() {
        if (packOk == null) packOk = checkPack();
        return packOk;
    }

    /** The core's pack zip has assets/mcmbingo/font/card.json and the same card_icons.txt as this jar. */
    private boolean checkPack() {
        try {
            Plugin core = Bukkit.getPluginManager().getPlugin("MinecraftMondayCore");
            if (core == null) return false;
            File f = new File(core.getDataFolder(), core.getConfig().getString("resource-pack.file", "pack/BlockShowdown_Pack.zip"));
            byte[] mine;
            try (InputStream in = CardHud.class.getResourceAsStream("/card_icons.txt")) { mine = in == null ? null : in.readAllBytes(); }
            try (ZipFile z = new ZipFile(f)) {
                boolean font = z.getEntry("assets/mcmbingo/font/card.json") != null;
                java.util.zip.ZipEntry e = z.getEntry("assets/mcmbingo/card_icons.txt");
                byte[] theirs = e == null ? null : z.getInputStream(e).readAllBytes();
                boolean same = mine != null && theirs != null && normal(mine).equals(normal(theirs));
                if (!font || !same) plugin.getLogger().info("Bingo HUD card off: the pack " + (font ? "has an older icon index" : "has no mcmbingo:card font")
                        + " (run resourcepack/src/bingo_hud.py --write and restart)");
                return font && same;
            }
        } catch (Exception ex) {
            plugin.getLogger().info("Bingo HUD card off: could not read the pack (" + ex.getMessage() + ")");
            return false;
        }
    }

    private static String normal(byte[] b) { return new String(b, java.nio.charset.StandardCharsets.UTF_8).replace("\r", "").trim(); }

    // ------------------------------------------------------------------ client version (ViaVersion), as Md15Minimap

    /** 1.21.1, 1.21.11 and 26.3 load the pack's HUD shader overlay; without ViaVersion the client is native 1.21.1. */
    private boolean supported(Player p) {
        int v = proto.computeIfAbsent(p.getUniqueId(), k -> protocolOf(p));
        return v < 0 || v == 767 || v == 774 || v == 777;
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
}
