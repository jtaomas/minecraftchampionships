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
 * owner 2026-12-18 ("Have a look at the mcc bingo card and try to copy it ... Like this but in the bottom right"): MCC's
 * Bingo card, permanently in the bottom-right corner of every Bingo player's screen (the offhand map stays as well).
 * As MCC's card: the map-parchment frame, the player's face in a team-coloured ring and their name on a dark label,
 * 5 x 5 slate squares; item squares show the real item texture (16 px at 2x, blocks as the inventory cube) with the
 * name in small white text under it ("28x Bone Block"), challenge squares the challenge as centred text over a faint
 * icon ({@link #LABEL}); the yellow bar along the top shows the coins still on the square; a square your team has turns
 * dark with a big green check. Lockout: a square another side claimed takes that side's colour with a cross.
 *
 * <p>How it is drawn: the name of an extra boss bar per player (the pack hides the bar sprites, progress 0), in the
 * pack font {@code mcmbingo:card} (resourcepack/src/bingo_hud.py, every number here is checked there). Card units: one
 * unit = one screen px on a 1920 px wide screen; the frame is {@link #FRAME} units. Every card glyph is coloured
 * R 252, G = its top y & 255, B = 200 + (y >> 8); x comes from the pen (the line's net advance is 0, so the client starts
 * it at the screen centre = card x {@link #HALF}). The pack's HUD text shader (resourcepack/src/overlay_hud.py HUD_GLSL)
 * moves those glyphs into the bottom-right corner, scales them to the screen and draws them in their own colours, their
 * drop shadow hidden. The header face is 64 glyphs in the skin's colours, found by the shader by their position.
 * Glyphs are drawn in the order they are sent (frame, squares, bars, icons, text, marks, header), so later ones cover
 * earlier ones.
 *
 * <p>Only for pack players on a client with the HUD shader overlay (1.21.1, 1.21.11, 26.3; like Md15Minimap) and only
 * when the served pack has this font with the same icon index as this jar: anyone else gets nothing (never raw glyphs).
 */
final class CardHud {
    static final Key FONT = Key.key("mcmbingo", "card");

    // ------------------------------------------------------------------ layout, card units (bingo_hud.py checks these)
    static final int FRAME = 441, TILE = 147, HALF = 221;
    static final int CELL0 = 27, CELL = 75, PITCH = 78;
    static final int BAR_X = 4, BAR_Y = 3, BAR_W = 67, ICON = 32;
    static final int FACE_X = 10, FACE_Y = 10, FACE_PX = 3;
    static final int RING_X = 2, RING_Y = 2;
    static final int LABEL_X = 36, LABEL_Y = 5;
    static final int MARK_W = 33, MARK_H = 28;
    /** Text: vanilla ascii at one unit per font pixel; lines 10 apart (MCC), at most this wide inside a 75 square. */
    static final int LINE_H = 10, TEXT_MAX = 69, ITEM_LINES = 3, CHALLENGE_LINES = 4;
    /** Pixel widths of ascii.png chars 32..127 (advance = width + 1; bold + 1 more). */
    static final String TEXT_W = "013555513335151555555555551145456555555553555555555555555553535525555545515425555555355555531360";

    static final int MARK_R = 252, B0 = 200;
    static final char FRAME0 = '\uE000', CELL_BG = '\uE010', CELL_DONE = '\uE011', CLAIM0 = '\uE012', CHECK = '\uE020',
            CROSS = '\uE021', RING0 = '\uE030', LABEL_L = '\uE040', LABEL_R = '\uE041', LABEL0 = '\uE048', FACE0 = '\uE0F0',
            BAR0 = '\uE100', TEXT0 = '\uE200', SHADOW0 = '\uE280', BOLD0 = '\uE300', BOLD_SHADOW0 = '\uE380',
            ICON0 = '\uE800', FAINT0 = '\uEC00', SPACE_POS0 = '\uF000', SPACE_NEG0 = '\uF010';
    /** Team colours in the pack's order (BingoGame.sideRgb: red .. pink, then grey for anything else). */
    static final int[] TEAM_RGB = {0xC83232, 0xE07B1A, 0xD8C21E, 0x6CC22E, 0x2E7D2E, 0x1F9C9C, 0x4FB3E6, 0x2F4FC8, 0x8A3FC0,
            0xE07AB0, 0x9A9A9A};

    /** MCC's short challenge texts (the card square; /bingo and the map keep the long names). */
    static final Map<String, String> LABEL = new HashMap<>();

    static {
        String[][] t = {
                {"place_high", "Place a block at Y " + BingoItem.PLACE_HIGH_Y + "+"}, {"place_low", "Place a block below Y " + BingoItem.PLACE_LOW_Y},
                {"fill_composter", "Fill a Composter"}, {"slay_hostiles", "Slay " + BingoItem.HOSTILES + " hostile mobs"},
                {"boat_with_mate", "Sit in a boat with a teammate"}, {"travel_boat", "Travel " + BingoItem.BOAT_BLOCKS + " blocks by boat"},
                {"share_flower", "Share a flower"}, {"strip_logs", "Strip " + BingoItem.STRIP_LOGS + " logs"},
                {"hoe_blocks", "Hoe " + BingoItem.HOE_BLOCKS + " blocks"}, {"breed_animals", "Breed two animals"},
                {"kill_chickens", "Defeat " + BingoItem.CHICKENS + " chickens"}, {"visit_biomes", "Visit " + BingoItem.BIOMES + " biomes"},
                {"drink_water", "Stay hydrated"}, {"touch_bedrock", "Touch bedrock"}, {"tune_note_block", "Tune a Note Block"},
                {"drink_milk", "Drink Milk"}, {"get_poisoned", "Get poisoned"}, {"status_effect", "Get a status effect"},
                {"freeze", "Freeze in Powder Snow"}, {"tame_horse", "Tame a Horse"}, {"tame_wolf", "Tame a Wolf"},
                {"kill_iron_golem", "Kill an Iron Golem"}, {"hook_player", "Hook a player with a rod"},
                {"fish_chicken", "Fish a Chicken with a rod"}, {"catch_fish", "Catch a fish"},
                {"travel_minecart", "Ride " + BingoItem.MINECART_BLOCKS + " blocks in a Minecart"},
                {"six_flowers", BingoItem.FLOWERS + " flowers in your hotbar"}, {"break_panes", "Smash " + BingoItem.GLASS_PANES + " Glass Panes"},
                {"break_ice", "Break " + BingoItem.ICE_BLOCKS + " Ice blocks"}, {"trade_villager", "Trade with a Villager"},
                {"fill_cauldron", "Fill a Cauldron"}, {"ignite_creeper", "Ignite a Creeper"}, {"shear_sheep", "Shear a Sheep"},
                {"bow_kill", "Kill a mob with an arrow"}, {"punch_bat", "Punch a Bat"}, {"ring_bell", "Ring a Bell"},
                {"kill_pillager", "Kill a Pillager"}, {"shoot_target", "Shoot a Target block"}, {"kill_snow_golem", "Kill a Snow Golem"},
                {"armor_stand_full", "Fill an Armor Stand"}, {"wear_armor", "Wear full armor"}, {"dolphins_grace", "Get Dolphin's Grace"},
                {"mining_fatigue", "Get Mining Fatigue"}, {"darkness", "Receive Darkness"}, {"catch_axolotl", "Catch an Axolotl"},
                {"write_book", "Write in a Book"}, {"light_portal", "Light a Nether Portal"}, {"enchant_item", "Enchant an item"},
        };
        for (String[] e : t) LABEL.put(e[0], e[1]);
    }

    // ------------------------------------------------------------------ text metrics

    static int charW(char c) { return c >= 32 && c < 128 ? TEXT_W.charAt(c - 32) - '0' : TEXT_W.charAt('?' - 32) - '0'; }

    static char safe(char c) { return c >= 33 && c < 127 ? c : c == ' ' ? ' ' : '?'; }

    /** Visible width of a line (spaces 4, glyphs width + 1 apart; bold + 1 per glyph). */
    static int width(String s, boolean bold) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = safe(s.charAt(i));
            w += c == ' ' ? 4 : charW(c) + 1 + (bold ? 1 : 0);
        }
        return Math.max(0, w - 1);
    }

    /** Greedy word wrap to {@link #TEXT_MAX}; over-long words are broken; at most {@code max} lines (the rest cut). */
    static List<String> wrap(String text, int max) {
        List<String> out = new ArrayList<>();
        String cur = "";
        for (String word : text.trim().split("\\s+")) {
            while (width(word, false) > TEXT_MAX) {          // break a word that never fits
                int n = word.length() - 1;
                while (n > 1 && width(word.substring(0, n), false) > TEXT_MAX) n--;
                if (!cur.isEmpty()) { out.add(cur); cur = ""; }
                out.add(word.substring(0, n));
                word = word.substring(n);
            }
            String next = cur.isEmpty() ? word : cur + " " + word;
            if (width(next, false) <= TEXT_MAX) cur = next;
            else { out.add(cur); cur = word; }
        }
        if (!cur.isEmpty()) out.add(cur);
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    // ------------------------------------------------------------------ layout (pure; tests and the pack preview use it)

    /** One text node: its colour (card glyphs: R 252 + their y; face pixels: the skin colour) and its characters. */
    record Line(int rgb, String text) { }

    /** The card's header: whose card it is (name, team colour; face: 64 RGB values row by row, or null). */
    record Header(String name, int teamRgb, int[] face) {
        String key() { return name + "|" + teamRgb + "|" + (face == null ? "-" : Arrays.hashCode(face)); }
    }

    private record Glyph(int layer, int x, int y, char ch, int adv, int rgb) { }

    private static Map<Material, Integer> index;

    /** Material -> its tile in card_icons.png (the pack's glyphs are ICON0 / FAINT0 + that index). */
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

    static int cellX(int cell) { return CELL0 + (cell % 5) * PITCH; }
    static int cellY(int cell) { return CELL0 + (cell / 5) * PITCH; }

    static int teamIndex(int rgb) {
        for (int i = 0; i < TEAM_RGB.length; i++) if (TEAM_RGB[i] == (rgb & 0xFFFFFF)) return i;
        return TEAM_RGB.length - 1;
    }

    /** Coin bar length (0..BAR_W) for a value 0..1; any value above 0 shows at least 1 unit. */
    static int barLength(double bar) {
        int n = (int) Math.round(BAR_W * Math.max(0, Math.min(1, bar)));
        return bar > 0 && n == 0 ? 1 : n;
    }

    /** The text a square shows: challenges their short label, items their name ("28x Bone Block"). */
    static String squareText(CardMap.Square sq) {
        if (sq.challenge() != null) return LABEL.getOrDefault(sq.challenge(), sq.name() == null ? sq.challenge() : sq.name());
        return sq.name() == null ? (sq.icon() == null ? "?" : sq.icon().name()) : sq.name();
    }

    private static void text(List<Glyph> g, int layerShadow, int x, int y, String s, boolean bold) {
        int pen = x;
        for (int i = 0; i < s.length(); i++) {
            char c = safe(s.charAt(i));
            if (c == ' ') { pen += 4; continue; }
            int adv = charW(c) + 1 + (bold ? 1 : 0);
            g.add(new Glyph(layerShadow, pen + 1, y + 1, (char) ((bold ? BOLD_SHADOW0 : SHADOW0) + c - 32), adv, 0));
            g.add(new Glyph(layerShadow + 1, pen, y, (char) ((bold ? BOLD0 : TEXT0) + c - 32), adv, 0));
            pen += adv;
        }
    }

    private static void centred(List<Glyph> g, int x0, int top, List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            String s = lines.get(i);
            text(g, 4, x0 + (CELL - width(s, false)) / 2, top + i * LINE_H, s, false);
        }
    }

    /** The card's text nodes, in drawing order. */
    static List<Line> lines(List<CardMap.Square> squares, Header header) {
        Map<Material, Integer> idx = iconIndex();
        List<Glyph> g = new ArrayList<>();
        for (int i = 0; i < 9; i++) g.add(new Glyph(0, (i % 3) * TILE, (i / 3) * TILE, (char) (FRAME0 + i), TILE + 1, 0));
        for (int cell = 0; cell < 25; cell++) {
            CardMap.Square sq = squares != null && cell < squares.size() ? squares.get(cell) : null;
            int x = cellX(cell), y = cellY(cell);
            if (sq == null) { g.add(new Glyph(1, x, y, CELL_BG, CELL + 1, 0)); continue; }
            if (sq.mark() == CardMap.Mark.MINE) {          // MCC: dark square, big green check, nothing else
                g.add(new Glyph(1, x, y, CELL_DONE, CELL + 1, 0));
                g.add(new Glyph(6, x + (CELL - MARK_W) / 2, y + (CELL - MARK_H) / 2 + 1, CHECK, MARK_W + 1, 0));
                continue;
            }
            if (sq.mark() == CardMap.Mark.OTHER) {         // Lockout: claimed by another side
                g.add(new Glyph(1, x, y, (char) (CLAIM0 + teamIndex(sq.claimRgb())), CELL + 1, 0));
                g.add(new Glyph(6, x + (CELL - MARK_W) / 2, y + (CELL - MARK_H) / 2 + 1, CROSS, MARK_W + 1, 0));
                continue;
            }
            g.add(new Glyph(1, x, y, CELL_BG, CELL + 1, 0));
            g.add(new Glyph(2, x + BAR_X, y + BAR_Y, (char) (BAR0 + barLength(sq.bar())), BAR_W + 1, 0));
            Integer ic = sq.icon() == null ? null : idx.get(sq.icon());
            String label = squareText(sq);
            if (sq.challenge() != null) {
                List<String> ls = wrap(label, CHALLENGE_LINES);
                if (ic != null) g.add(new Glyph(3, x + (CELL - ICON) / 2, y + 24, (char) (FAINT0 + ic), ICON + 1, 0));
                int h = ls.size() * LINE_H - 2;
                centred(g, x, y + 8 + (CELL - 8 - h) / 2, ls);
            } else {
                List<String> ls = wrap(label, ITEM_LINES);
                int first = y + 62 - LINE_H * (ls.size() - 1);
                int iy = Math.min(y + 14, first - 2 - ICON);
                if (ic != null) g.add(new Glyph(3, x + (CELL - ICON) / 2, iy, (char) (ICON0 + ic), ICON + 1, 0));
                centred(g, x, first, ls);
            }
        }
        if (header != null) {
            String name = header.name() == null ? "" : header.name();
            int wb = width(name, true);
            int inner = wb + 9;                                  // 4 before the text, 5 after (bold shadow)
            g.add(new Glyph(7, LABEL_X, LABEL_Y, LABEL_L, 4, 0));
            int x = LABEL_X + 3;
            for (int k = 7; k >= 0; k--) {
                while (inner - (x - LABEL_X - 3) >= (1 << k)) { g.add(new Glyph(7, x, LABEL_Y, (char) (LABEL0 + k), (1 << k) + 1, 0)); x += 1 << k; }
            }
            g.add(new Glyph(7, x, LABEL_Y, LABEL_R, 4, 0));
            List<Glyph> t = new ArrayList<>();
            text(t, 8, LABEL_X + 7, LABEL_Y + 4, name, true);
            g.addAll(t);
            g.add(new Glyph(10, RING_X, RING_Y, (char) (RING0 + teamIndex(header.teamRgb())), 41, 0));
            int[] f = header.face();
            if (f != null && f.length == 64) {
                for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++)
                    g.add(new Glyph(11, FACE_X + c * FACE_PX, r, (char) (FACE0 + r), FACE_PX + 1, f[r * 8 + c] & 0xFFFFFF));
            }
        }
        return emit(g);
    }

    /** Layer by layer; inside a layer one text node per y (card glyphs) or per colour (face pixels). */
    private static List<Line> emit(List<Glyph> glyphs) {
        List<Glyph> sorted = new ArrayList<>(glyphs);
        sorted.sort(Comparator.comparingInt(Glyph::layer));     // stable: keeps the order inside a layer
        LinkedHashMap<String, List<Glyph>> groups = new LinkedHashMap<>();
        for (Glyph gl : sorted) {
            String k = gl.layer() + ":" + (gl.layer() == 11 ? "c" + gl.rgb() : "y" + gl.y());
            groups.computeIfAbsent(k, q -> new ArrayList<>()).add(gl);
        }
        List<Line> out = new ArrayList<>();
        int pen = 0;                                             // pen - HALF, card units
        for (List<Glyph> grp : groups.values()) {
            Glyph first = grp.get(0);
            int rgb = first.layer() == 11 ? first.rgb() : (MARK_R << 16) | ((first.y() & 255) << 8) | (B0 + (first.y() >> 8));
            StringBuilder sb = new StringBuilder();
            for (Glyph gl : grp) {
                pen = move(sb, pen, gl.x() - HALF);
                sb.append(gl.ch());
                pen += gl.adv();
            }
            out.add(new Line(rgb, sb.toString()));
        }
        if (pen != 0 && !out.isEmpty()) {
            Line last = out.get(out.size() - 1);
            StringBuilder sb = new StringBuilder(last.text());
            move(sb, pen, 0);
            out.set(out.size() - 1, new Line(last.rgb(), sb.toString()));
        }
        return out;
    }

    private static int move(StringBuilder sb, int from, int to) {
        int d = to - from;
        for (int k = 9; k >= 0; k--) {
            int v = 1 << k;
            while (d >= v) { sb.append((char) (SPACE_POS0 + k)); d -= v; }
            while (-d >= v) { sb.append((char) (SPACE_NEG0 + k)); d += v; }
        }
        return to;
    }

    static Component component(List<Line> lines) {
        TextComponent.Builder b = Component.text();
        for (Line l : lines) {
            if (l.text().isEmpty()) continue;
            b.append(Component.text(l.text()).font(FONT).color(TextColor.color(l.rgb())));
        }
        return b.build();
    }

    // ------------------------------------------------------------------ the header face (from the core's McmFx.head)

    /**
     * The 8 x 8 skin face the core draws for {@code p} (McmFx.head: 1 px glyphs of mcc:pos, U+E078 + row, one run per
     * colour, spaces U+F000 / F010 + k), read back into 64 RGB values; null while unknown (skull / person / no core).
     */
    static int[] face(Player p) {
        try { return parseFace(com.mcm.api.McmFx.head(p, false)); } catch (Throwable t) { return null; }
    }

    static int[] parseFace(Component head) {
        if (head == null) return null;
        int[] f = new int[64];
        boolean[] seen = new boolean[64];
        int[] pen = {0};
        int[] n = {0};
        walk(head, null, f, seen, pen, n);
        return n[0] == 64 ? f : null;
    }

    private static void walk(Component c, TextColor inherited, int[] f, boolean[] seen, int[] pen, int[] n) {
        TextColor col = c.color() != null ? c.color() : inherited;
        if (c instanceof TextComponent t) {
            String s = t.content();
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch >= '\uF000' && ch <= '\uF008') pen[0] += 1 << (ch - '\uF000');
                else if (ch >= '\uF010' && ch <= '\uF018') pen[0] -= 1 << (ch - '\uF010');
                else if (ch >= '\uE078' && ch <= '\uE07F') {
                    int r = ch - '\uE078', x = pen[0];
                    if (x >= 0 && x < 8 && col != null && !seen[r * 8 + x]) { seen[r * 8 + x] = true; f[r * 8 + x] = col.value(); n[0]++; }
                    pen[0] += 2;
                } else pen[0] += 9;          // any other glyph (skull, person): not a face
            }
        }
        for (Component ch : c.children()) walk(ch, col, f, seen, pen, n);
    }

    // ------------------------------------------------------------------ per-player boss bars

    /** What one viewer sees: whose card, and its squares. */
    record View(CardMap.Snapshot snapshot, Header header) { }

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
     * Cheap when nothing changed: the name is rebuilt only when the snapshot or header key does.
     */
    void update(Map<Player, View> view) {
        Set<UUID> keep = new HashSet<>();
        for (Map.Entry<Player, View> e : view.entrySet()) {
            Player p = e.getKey();
            View v = e.getValue();
            if (v == null || v.snapshot() == null || !p.isOnline() || !com.mcm.api.McmFx.hasPack(p) || !supported(p) || !packOk()) continue;
            UUID id = p.getUniqueId();
            keep.add(id);
            BossBar bar = bars.get(id);
            if (bar == null) {
                bar = BossBar.bossBar(Component.empty(), 0f, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
                bars.put(id, bar);
            }
            String key = v.snapshot().key() + "#" + (v.header() == null ? "" : v.header().key());
            if (!key.equals(shown.get(id))) {
                bar.name(component(lines(v.snapshot().squares().get(), v.header())));
                shown.put(id, key);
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
                boolean font = z.getEntry("assets/mcmbingo/font/card.json") != null
                        && z.getEntry("assets/mcmbingo/textures/font/card/icons_faint.png") != null;
                java.util.zip.ZipEntry e = z.getEntry("assets/mcmbingo/card_icons.txt");
                byte[] theirs = e == null ? null : z.getInputStream(e).readAllBytes();
                boolean same = mine != null && theirs != null && normal(mine).equals(normal(theirs));
                if (!font || !same) plugin.getLogger().info("Bingo HUD card off: the pack " + (font ? "has an older icon index" : "has no (current) mcmbingo:card font")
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
