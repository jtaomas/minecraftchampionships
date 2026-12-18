package com.mcm.games.bingo;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapPalette;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.*;
import java.util.function.Function;

/**
 * The offhand card map (owner 2026-12-18, MCC "Bingo Card" since MCC 34): the whole 5x5 card on one 128x128 map, so it
 * can be read at all times from the off hand or the hotbar. Per square, as on MCC's card (mcchampionship.wiki.gg
 * "Bingo Card" / "Bingo but Fast"): a yellow bar along the top that shortens as the square's coin value drops, the item's
 * texture (items) or the task as text (challenges), the quantity in the bottom-right corner, and a green check mark once
 * the viewer's team has it. Lockout only: a square another side claimed turns that side's colour with a cross.
 *
 * <p>Icons are baked from the vanilla 1.21.1 client textures by tools/make_card_icons.py into card_icons.png (+ .txt
 * index). Drawing is pure (RGB in, RGB out) so tests and the preview use the same code as the server; {@link #toPalette}
 * turns it into map colours (cached per colour).
 */
final class CardMap {
    static final int SIZE = 128, CELL = 24, STEP = 25, ORIGIN = 1, TEXT_W = 24;

    static final int BG = 0x2B2B2B, SLOT = 0xC6C6C6, SLOT_CH = 0xD9C9E8, TEXT_CH = 0x3A1F52, BAR_TRACK = 0x5E5E5E, BAR = 0xFFD52E,
            DONE_BG = 0xB9E6A8, CHECK = 0x2F8F1F, SHADOW = 0x3F3F3F, WHITE = 0xFFFFFF;

    /** What one square shows: an item icon or a challenge text, its quantity, the bar (0..1) and the viewer's mark. */
    record Square(Material icon, int amount, String challenge, String name, double bar, Mark mark, int claimRgb) { }

    enum Mark { NONE, MINE, OTHER }

    /** Everything a viewer's map depends on: {@code key} changes whenever the picture would; squares are built only then. */
    record Snapshot(String key, java.util.function.Supplier<List<Square>> squares) { }

    // ------------------------------------------------------------------ 3x5 pixel font (uppercase, digits, a few signs)

    private static final Map<Character, String[]> FONT = new HashMap<>();

    private static void g(char c, String... rows) { FONT.put(c, rows); }

    static {
        g('A', ".#.", "#.#", "###", "#.#", "#.#"); g('B', "##.", "#.#", "##.", "#.#", "##."); g('C', ".##", "#..", "#..", "#..", ".##");
        g('D', "##.", "#.#", "#.#", "#.#", "##."); g('E', "###", "#..", "##.", "#..", "###"); g('F', "###", "#..", "##.", "#..", "#..");
        g('G', ".##", "#..", "#.#", "#.#", ".##"); g('H', "#.#", "#.#", "###", "#.#", "#.#"); g('I', "#", "#", "#", "#", "#");
        g('J', "..#", "..#", "..#", "#.#", ".#."); g('K', "#.#", "#.#", "##.", "#.#", "#.#"); g('L', "#..", "#..", "#..", "#..", "###");
        g('M', "#.#", "###", "#.#", "#.#", "#.#"); g('N', "##.", "#.#", "#.#", "#.#", "#.#"); g('O', ".#.", "#.#", "#.#", "#.#", ".#.");
        g('P', "##.", "#.#", "##.", "#..", "#.."); g('Q', ".#.", "#.#", "#.#", "##.", ".##"); g('R', "##.", "#.#", "##.", "#.#", "#.#");
        g('S', ".##", "#..", ".#.", "..#", "##."); g('T', "###", ".#.", ".#.", ".#.", ".#."); g('U', "#.#", "#.#", "#.#", "#.#", "###");
        g('V', "#.#", "#.#", "#.#", "#.#", ".#."); g('W', "#.#", "#.#", "#.#", "###", "#.#"); g('X', "#.#", "#.#", ".#.", "#.#", "#.#");
        g('Y', "#.#", "#.#", ".#.", ".#.", ".#."); g('Z', "###", "..#", ".#.", "#..", "###");
        g('0', "###", "#.#", "#.#", "#.#", "###"); g('1', ".#", "##", ".#", ".#", ".#"); g('2', "##.", "..#", ".#.", "#..", "###");
        g('3', "##.", "..#", ".#.", "..#", "##."); g('4', "#.#", "#.#", "###", "..#", "..#"); g('5', "###", "#..", "##.", "..#", "##.");
        g('6', ".##", "#..", "###", "#.#", "###"); g('7', "###", "..#", ".#.", ".#.", ".#."); g('8', "###", "#.#", "###", "#.#", "###");
        g('9', "###", "#.#", "###", "..#", "##.");
        g(' ', "", "", "", "", ""); g('.', ".", ".", ".", ".", "#"); g('!', "#", "#", "#", ".", "#"); g(':', ".", "#", ".", "#", ".");
        g('-', "..", "..", "##", "..", ".."); g('+', "...", ".#.", "###", ".#.", "..."); g('/', "..#", "..#", ".#.", "#..", "#..");
        g('\'', "#", "#", ".", ".", ".");
    }

    /** Pixel width of {@code s} in the map font (1 px between glyphs, a space is 1 px wide). */
    static int textWidth(String s) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) {
            String[] gl = FONT.getOrDefault(s.charAt(i), FONT.get(' '));
            w +=(gl[0].isEmpty() ? 1 : gl[0].length()) + (i > 0 ? 1 : 0);
        }
        return w;
    }

    private static void text(int[] px, int x, int y, String s, int rgb) {
        for (int i = 0; i < s.length(); i++) {
            String[] gl = FONT.getOrDefault(s.charAt(i), FONT.get(' '));
            int w = gl[0].isEmpty() ? 1 : gl[0].length();
            for (int r = 0; r < 5; r++) for (int c = 0; c < gl[r].length(); c++) if (gl[r].charAt(c) == '#') set(px, x + c, y + r, rgb);
            x += w + 1;
        }
    }

    // ------------------------------------------------------------------ challenge texts (MCC shows challenges as text)

    /** Up to 3 lines of at most {@link #TEXT_W} px each; checked by BingoCardTest. */
    static final Map<String, String> SHORT = new HashMap<>();

    static {
        String[][] t = {
                {"place_high", "PLACE|AT Y|" + BingoItem.PLACE_HIGH_Y + "+"}, {"place_low", "PLACE|BELOW|Y " + BingoItem.PLACE_LOW_Y},
                {"fill_composter", "FILL|COMPO-|STER"}, {"slay_hostiles", "SLAY " + BingoItem.HOSTILES + "|HOST-|ILES"},
                {"boat_with_mate", "BOAT|WITH|MATE"}, {"travel_boat", "BOAT|" + BingoItem.BOAT_BLOCKS + "|BLOCKS"},
                {"share_flower", "SHARE|A|FLOWER"}, {"strip_logs", "STRIP|" + BingoItem.STRIP_LOGS + "|LOGS"},
                {"hoe_blocks", "HOE|" + BingoItem.HOE_BLOCKS + "|BLOCKS"}, {"breed_animals", "BREED|ANIMAL"},
                {"kill_chickens", "KILL " + BingoItem.CHICKENS + "|CHICK-|ENS"}, {"visit_biomes", "VISIT|" + BingoItem.BIOMES + "|BIOMES"},
                {"drink_water", "STAY|HYDRA-|TED"}, {"touch_bedrock", "TOUCH|BED-|ROCK"}, {"tune_note_block", "TUNE A|NOTE|BLOCK"},
                {"drink_milk", "DRINK|MILK"}, {"get_poisoned", "GET|POISON-|ED"}, {"status_effect", "GET A|STATUS|EFFECT"},
                {"freeze", "FREEZE|POWDER|SNOW"}, {"tame_horse", "TAME A|HORSE"}, {"tame_wolf", "TAME A|WOLF"},
                {"kill_iron_golem", "KILL|IRON|GOLEM"}, {"hook_player", "HOOK A|PLAYER"}, {"fish_chicken", "FISH A|CHICK-|EN"},
                {"catch_fish", "CATCH|A FISH"}, {"travel_minecart", "CART|" + BingoItem.MINECART_BLOCKS + "|BLOCKS"},
                {"six_flowers", BingoItem.FLOWERS + " FLOW-|ERS IN|HOTBAR"}, {"break_panes", "SMASH|" + BingoItem.GLASS_PANES + "|PANES"},
                {"break_ice", "BREAK|" + BingoItem.ICE_BLOCKS + "|ICE"}, {"trade_villager", "TRADE|VILL-|AGER"},
                {"fill_cauldron", "FILL|CAUL-|DRON"}, {"ignite_creeper", "LIGHT|CREEP-|ER"}, {"shear_sheep", "SHEAR|SHEEP"},
                {"bow_kill", "ARROW|KILL"}, {"punch_bat", "PUNCH|A BAT"}, {"ring_bell", "RING|A BELL"},
                {"kill_pillager", "KILL A|PILLA-|GER"}, {"shoot_target", "SHOOT|TARGET"}, {"kill_snow_golem", "KILL|SNOW|GOLEM"},
                {"armor_stand_full", "DRESS|ARMOR|STAND"}, {"wear_armor", "FULL|ARMOR"}, {"dolphins_grace", "DOLPH-|INS|GRACE"},
                {"mining_fatigue", "MINING|FATI-|GUE"}, {"darkness", "GET|DARK-|NESS"}, {"catch_axolotl", "CATCH|AXO-|LOTL"},
                {"write_book", "WRITE|A BOOK"}, {"light_portal", "LIGHT|NETHER|PORTAL"}, {"enchant_item", "ENCH-|ANT AN|ITEM"},
        };
        for (String[] e : t) SHORT.put(e[0], e[1]);
    }

    /** The lines shown for a challenge: its curated text, or its name wrapped and cut to fit. */
    static List<String> challengeLines(String id, String name) {
        String s = SHORT.get(id);
        if (s != null) return List.of(s.split("\\|"));
        List<String> lines = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : name.toUpperCase(Locale.ROOT).split("\\s+")) {
            String next = cur.isEmpty() ? w : cur + " " + w;
            if (textWidth(next) <= TEXT_W) { cur = new StringBuilder(next); continue; }
            if (!cur.isEmpty()) lines.add(cur.toString());
            cur = new StringBuilder(w);
            while (textWidth(cur.toString()) > TEXT_W) cur.setLength(cur.length() - 1);
        }
        if (!cur.isEmpty()) lines.add(cur.toString());
        return lines.size() > 3 ? lines.subList(0, 3) : lines;
    }

    // ------------------------------------------------------------------ icons (baked vanilla textures)

    private static Map<Material, int[]> icons;

    /** 16x16 ARGB icons by material, loaded once from card_icons.png/.txt (empty if the resource is missing). */
    static synchronized Map<Material, int[]> icons() {
        if (icons != null) return icons;
        Map<Material, int[]> m = new EnumMap<>(Material.class);
        try (InputStream png = CardMap.class.getResourceAsStream("/card_icons.png");
             InputStream txt = CardMap.class.getResourceAsStream("/card_icons.txt")) {
            if (png != null && txt != null) {
                BufferedImage atlas = ImageIO.read(png);
                int cols = atlas.getWidth() / 16;
                for (String line : new String(txt.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
                    String[] p = line.trim().split(" ");
                    if (p.length != 2) continue;
                    Material mat = Material.matchMaterial(p[0]);
                    if (mat == null) continue;
                    int i = Integer.parseInt(p[1]);
                    int[] a = new int[256];
                    atlas.getRGB((i % cols) * 16, (i / cols) * 16, 16, 16, a, 0, 16);
                    m.put(mat, a);
                }
            }
        } catch (Exception ignored) { }
        icons = m;
        return m;
    }

    // ------------------------------------------------------------------ drawing

    private static void set(int[] px, int x, int y, int rgb) { if (x >= 0 && y >= 0 && x < SIZE && y < SIZE) px[y * SIZE + x] = rgb; }

    private static void fill(int[] px, int x, int y, int w, int h, int rgb) {
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) set(px, x + i, y + j, rgb);
    }

    private static int blend(int under, int argb) {
        int a = argb >>> 24;
        if (a >= 250) return argb & 0xFFFFFF;
        int r = ((argb >> 16 & 255) * a + (under >> 16 & 255) * (255 - a)) / 255;
        int g = ((argb >> 8 & 255) * a + (under >> 8 & 255) * (255 - a)) / 255;
        int b = ((argb & 255) * a + (under & 255) * (255 - a)) / 255;
        return r << 16 | g << 8 | b;
    }

    /** Top-left pixel of square {@code cell} (0..24, row-major). */
    static int cellX(int cell) { return ORIGIN + (cell % 5) * STEP; }
    static int cellY(int cell) { return ORIGIN + (cell / 5) * STEP; }

    /** The 128x128 RGB picture of a card ({@code squares} null or short: the empty card). */
    static int[] draw(List<Square> squares) {
        int[] px = new int[SIZE * SIZE];
        Arrays.fill(px, BG);
        for (int cell = 0; cell < 25; cell++) {
            Square sq = squares != null && cell < squares.size() ? squares.get(cell) : null;
            drawSquare(px, cellX(cell), cellY(cell), sq);
        }
        return px;
    }

    private static void drawSquare(int[] px, int x, int y, Square sq) {
        if (sq == null) { fill(px, x, y, CELL, CELL, SLOT); return; }
        boolean ch = sq.challenge() != null;
        int bg = sq.mark() == Mark.MINE ? DONE_BG : sq.mark() == Mark.OTHER ? sq.claimRgb() : ch ? SLOT_CH : SLOT;
        fill(px, x, y, CELL, CELL, bg);
        // the coin bar (MCC: yellow, shorter as more teams complete the square)
        fill(px, x + 1, y + 1, CELL - 2, 2, BAR_TRACK);
        int bw = (int) Math.round((CELL - 2) * Math.max(0, Math.min(1, sq.bar())));
        if (sq.bar() > 0 && bw == 0) bw = 1;
        fill(px, x + 1, y + 1, bw, 2, BAR);
        if (sq.mark() == Mark.MINE) { check(px, x, y); return; }
        if (sq.mark() == Mark.OTHER) { cross(px, x, y); return; }
        if (ch) {
            List<String> lines = challengeLines(sq.challenge(), sq.name());
            int top = y + 4 + (3 - lines.size()) * 3;
            for (int i = 0; i < lines.size(); i++) {
                String l = lines.get(i);
                text(px, x + (CELL - textWidth(l) + 1) / 2, top + i * 6, l, TEXT_CH);
            }
            return;
        }
        int[] ic = icons().get(sq.icon());
        int ix = x + 4, iy = y + 5;
        if (ic != null) {
            for (int j = 0; j < 16; j++) for (int i = 0; i < 16; i++) {
                int a = ic[j * 16 + i];
                if ((a >>> 24) < 8) continue;
                int idx = (iy + j) * SIZE + ix + i;
                px[idx] = blend(px[idx], a);
            }
        } else {   // no baked texture: the name's first letters
            String n = sq.name() == null ? "?" : sq.name().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9 ]", "");
            while (textWidth(n) > TEXT_W - 2 && n.length() > 1) n = n.substring(0, n.length() - 1);
            text(px, x + (CELL - textWidth(n) + 1) / 2, y + 10, n, TEXT_CH);
        }
        if (sq.amount() > 1) {   // the count in the bottom-right corner, like an inventory stack
            String n = String.valueOf(sq.amount());
            int tx = x + CELL - 1 - textWidth(n), ty = y + CELL - 6;
            text(px, tx + 1, ty + 1, n, SHADOW);
            text(px, tx, ty, n, WHITE);
        }
    }

    /** A thick green check mark over the square (MCC: "the square turns into a green check mark"). */
    private static void check(int[] px, int x, int y) {
        int[][] pts = {{5, 13}, {6, 14}, {7, 15}, {8, 16}, {9, 17}, {10, 16}, {11, 15}, {12, 14}, {13, 13}, {14, 12}, {15, 11},
                {16, 10}, {17, 9}, {18, 8}, {19, 7}};
        for (int[] p : pts) fill(px, x + p[0] - 1, y + p[1] - 1, 3, 3, CHECK);
    }

    private static void cross(int[] px, int x, int y) {
        for (int i = 5; i <= 18; i++) {
            fill(px, x + i, y + i + 1, 2, 2, WHITE);
            fill(px, x + 23 - i - 1, y + i + 1, 2, 2, WHITE);
        }
    }

    // ------------------------------------------------------------------ map colours

    private static final Map<Integer, Byte> PALETTE = new HashMap<>();

    /** RGB pixels to map colour bytes (nearest map colour, cached). */
    @SuppressWarnings("deprecation")
    static byte[] toPalette(int[] rgb) {
        byte[] out = new byte[rgb.length];
        synchronized (PALETTE) {
            for (int i = 0; i < rgb.length; i++) {
                int c = rgb[i] & 0xFFFFFF;
                Byte b = PALETTE.get(c);
                if (b == null) { b = MapPalette.matchColor(new Color(c)); PALETTE.put(c, b); }
                out[i] = b;
            }
        }
        return out;
    }

    /** What the client shows for map colours {@code px} (preview PNGs and tests). */
    @SuppressWarnings("deprecation")
    static BufferedImage toImage(byte[] px, int scale) {
        BufferedImage im = new BufferedImage(SIZE * scale, SIZE * scale, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) {
            int c = MapPalette.getColor(px[y * SIZE + x]).getRGB();
            for (int j = 0; j < scale; j++) for (int i = 0; i < scale; i++) im.setRGB(x * scale + i, y * scale + j, c);
        }
        return im;
    }

    // ------------------------------------------------------------------ the map renderer

    /**
     * Draws the viewer's card (per player: his team's checks). Redraws only when the snapshot key changes; pictures are
     * shared between viewers with the same key (same team, same card state).
     */
    static final class Renderer extends MapRenderer {
        private final Function<Player, Snapshot> source;
        private final Map<MapCanvas, String> drawn = new WeakHashMap<>();
        private final LinkedHashMap<String, byte[]> cache = new LinkedHashMap<>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, byte[]> e) { return size() > 24; }
        };

        Renderer(Function<Player, Snapshot> source) { super(true); this.source = source; }

        @Override
        @SuppressWarnings("deprecation")
        public void render(MapView view, MapCanvas canvas, Player player) {
            Snapshot s;
            try { s = source.apply(player); } catch (RuntimeException e) { s = null; }
            String key = s == null ? "none" : s.key();
            if (key.equals(drawn.get(canvas))) return;
            byte[] px = cache.get(key);
            if (px == null) {
                px = toPalette(draw(s == null ? null : s.squares().get()));
                cache.put(key, px);
            }
            for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) canvas.setPixel(x, y, px[y * SIZE + x]);
            drawn.put(canvas, key);
        }
    }
}
