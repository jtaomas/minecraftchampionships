package com.mcm.games.bingo;

import junit.framework.TestCase;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * The bottom-right HUD card (CardHud): simulates the client's pen over the mcmbingo:card text the way the font does
 * (bitmap advance = width + 1, pack spaces +-2^k) and checks the net advance is 0 (the client starts the line at the
 * screen centre), every glyph lands inside the card, squares land on the grid, every challenge has a short label that
 * fits its square, and the face is read back from the core's head component. Writes target/card_hud_sample.txt, which
 * resourcepack/src/bingo_hud.py --preview renders with the pack's own glyphs.
 */
public class CardHudTest extends TestCase {

    static int advance(char ch) {
        if (ch >= CardHud.SPACE_POS0 && ch < CardHud.SPACE_POS0 + 10) return 1 << (ch - CardHud.SPACE_POS0);
        if (ch >= CardHud.SPACE_NEG0 && ch < CardHud.SPACE_NEG0 + 10) return -(1 << (ch - CardHud.SPACE_NEG0));
        if (ch >= CardHud.FRAME0 && ch < CardHud.FRAME0 + 9) return CardHud.TILE + 1;
        if (ch >= CardHud.CELL_BG && ch < CardHud.CLAIM0 + 11) return CardHud.CELL + 1;
        if (ch == CardHud.CHECK || ch == CardHud.CROSS) return CardHud.MARK_W + 1;
        if (ch >= CardHud.RING0 && ch < CardHud.RING0 + 11) return 41;
        if (ch == CardHud.LABEL_L || ch == CardHud.LABEL_R) return 4;
        if (ch >= CardHud.LABEL0 && ch < CardHud.LABEL0 + 8) return (1 << (ch - CardHud.LABEL0)) + 1;
        if (ch >= CardHud.FACE0 && ch < CardHud.FACE0 + 8) return CardHud.FACE_PX + 1;
        if (ch >= CardHud.BAR0 && ch <= CardHud.BAR0 + CardHud.BAR_W) return CardHud.BAR_W + 1;
        if (ch >= CardHud.TEXT0 && ch < CardHud.BOLD0) return CardHud.charW((char) (32 + (ch - CardHud.TEXT0) % 128)) + 1;
        if (ch >= CardHud.BOLD0 && ch < CardHud.BOLD0 + 256) return CardHud.charW((char) (32 + (ch - CardHud.BOLD0) % 128)) + 2;
        if (ch >= CardHud.ICON0 && ch < CardHud.SPACE_POS0) return CardHud.ICON + 1;
        throw new AssertionError("unknown glyph " + Integer.toHexString(ch));
    }

    static boolean space(char ch) { return ch >= CardHud.SPACE_POS0 && ch < CardHud.SPACE_NEG0 + 10; }

    /** A Bingo-but-Fast card like the owner's ref: ticks, a quantity square, challenges, bars of every length. */
    static List<CardMap.Square> sample() {
        List<BingoItem> items = new ArrayList<>();
        for (BingoItem it : BingoItem.POOL) if (it.amount == 1) items.add(it);
        BingoItem qty = null;
        for (BingoItem it : BingoItem.POOL) if (it.amount > 1) { qty = it; break; }
        String[] chs = {"fish_chicken", "light_portal", "touch_bedrock", "visit_biomes", "tame_wolf", "six_flowers", "write_book"};
        List<CardMap.Square> sq = new ArrayList<>();
        int ci = 0, ii = 0;
        for (int i = 0; i < 25; i++) {
            boolean challenge = (i == 0 || i == 3 || i == 6 || i == 9 || i == 16 || i == 18) && ci < chs.length;
            BingoItem b = challenge ? BingoItem.challenge(chs[ci++]) : i == 20 && qty != null ? qty : items.get((ii++ * 11 + 5) % items.size());
            CardMap.Mark mark = (i == 17 || i == 23) ? CardMap.Mark.MINE : CardMap.Mark.NONE;
            double bar = new double[]{1, 1, 0.85, 1, 0.6}[(i * 3) % 5];
            sq.add(new CardMap.Square(b.icon, b.amount, b.challenge, b.name, bar, mark, 0));
        }
        return sq;
    }

    static int[] sampleFace() {
        int[] f = new int[64];
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            int skin = 0xB4845C, hair = 0x3B2210, eye = 0x2E3FA8;
            f[r * 8 + c] = r < 2 || (r == 2 && (c == 0 || c == 7)) ? hair : r == 4 && (c == 1 || c == 6) ? 0xFFFFFF
                    : r == 4 && (c == 2 || c == 5) ? eye : r == 6 && c >= 3 && c <= 4 ? 0x6A4030 : skin;
        }
        return f;
    }

    public void testPenAndPlacement() throws Exception {
        List<CardHud.Line> lines = CardHud.lines(sample(), new CardHud.Header("Cubfan135", 0x6CC22E, sampleFace()));
        int pen = 0, glyphs = 0, faces = 0;
        StringBuilder sampleOut = new StringBuilder();
        for (CardHud.Line l : lines) {
            sampleOut.append(String.format("%06X", l.rgb()));
            boolean card = (l.rgb() >> 16) == CardHud.MARK_R && (l.rgb() & 255) >= CardHud.B0 && (l.rgb() & 255) <= CardHud.B0 + 1;
            int y = ((l.rgb() >> 8) & 255) + 256 * ((l.rgb() & 255) - CardHud.B0);
            for (char ch : l.text().toCharArray()) {
                sampleOut.append(' ').append(Integer.toHexString(ch));
                if (!space(ch)) {
                    int x = pen + CardHud.HALF;
                    assertTrue("glyph x " + x, x >= 0 && x < CardHud.FRAME);
                    if (ch >= CardHud.FACE0 && ch < CardHud.FACE0 + 8) faces++;
                    else {
                        assertTrue("card colour " + Integer.toHexString(l.rgb()), card);
                        assertTrue("glyph y " + y, y >= 0 && y < CardHud.FRAME);
                        if (ch == CardHud.CELL_BG || ch == CardHud.CELL_DONE)
                            assertTrue("square on the grid", (x - CardHud.CELL0) % CardHud.PITCH == 0 && (y - CardHud.CELL0) % CardHud.PITCH == 0);
                    }
                    glyphs++;
                }
                pen += advance(ch);
            }
            sampleOut.append('\n');
        }
        assertEquals("net advance 0 (the client starts the line at the screen centre)", 0, pen);
        assertEquals("64 face pixels", 64, faces);
        assertTrue(glyphs > 300);
        File out = new File("target/card_hud_sample.txt");
        out.getParentFile().mkdirs();
        Files.writeString(out.toPath(), sampleOut.toString(), StandardCharsets.UTF_8);
    }

    public void testEveryChallengeHasAShortLabel() {
        for (BingoItem c : BingoItem.CHALLENGES) {
            String s = CardHud.LABEL.get(c.challenge);
            assertNotNull("label for " + c.challenge, s);
            List<String> w = CardHud.wrap(s, 99);
            assertTrue(c.challenge + " fits in " + CardHud.CHALLENGE_LINES + " lines: " + w, w.size() <= CardHud.CHALLENGE_LINES);
            for (String l : w) assertTrue(l, CardHud.width(l, false) <= CardHud.TEXT_MAX);
        }
    }

    public void testItemNamesWrap() {
        for (BingoItem it : BingoItem.POOL) {
            List<String> w = CardHud.wrap(it.name, 99);
            assertTrue(it.name + " -> " + w, w.size() <= CardHud.ITEM_LINES);
        }
        assertEquals(List.of("Chiseled", "Quartz Block"), CardHud.wrap("Chiseled Quartz Block", 3));
    }

    public void testFaceReadBackFromTheHeadComponent() {
        int[] f = sampleFace();
        // the core's McmTopHud.face(..., inline): one run per colour, pen from 0, glyph E078 + row, advance 2, back to 0
        Map<Integer, StringBuilder> runs = new LinkedHashMap<>();
        Map<Integer, Integer> pens = new HashMap<>();
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
            int rgb = f[y * 8 + x];
            StringBuilder sb = runs.computeIfAbsent(rgb, k -> new StringBuilder());
            sb.append(sp(x - pens.getOrDefault(rgb, 0))).append((char) ('\uE078' + y));
            pens.put(rgb, x + 2);
        }
        Component c = Component.empty();
        for (Map.Entry<Integer, StringBuilder> e : runs.entrySet())
            c = c.append(Component.text(e.getValue().append(sp(-pens.get(e.getKey()))).toString(), TextColor.color(e.getKey())));
        c = Component.empty().append(c).append(Component.text(sp(9)));
        assertTrue(Arrays.equals(f, CardHud.parseFace(c)));
        assertNull(CardHud.parseFace(Component.text("\uE032")));
    }

    private static String sp(int px) {
        StringBuilder sb = new StringBuilder();
        char base = px < 0 ? '\uF010' : '\uF000';
        int n = Math.abs(px);
        for (int k = 8; k >= 0; k--) if ((n & (1 << k)) != 0) sb.append((char) (base + k));
        return sb.toString();
    }
}
