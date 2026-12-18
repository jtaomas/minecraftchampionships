package com.mcm.games.bingo;

import junit.framework.TestCase;
import org.bukkit.Material;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * The bottom-right HUD card (CardHud): simulates the client's pen over the mcmbingo:card text the same way the font
 * does (advances: image width + 1, pack spaces +-2^k) and checks every glyph lands on its square, every row returns to
 * x = 0 at the end (net advance 0: the client starts the line at the screen centre) and every icon has a glyph. Writes
 * target/card_hud_sample.txt, which resourcepack/src/bingo_hud.py --preview renders with the pack's own glyphs.
 */
public class CardHudTest extends TestCase {

    static int advance(char ch) {
        if (ch >= CardHud.SPACE_POS0 && ch < CardHud.SPACE_POS0 + 8) return 1 << (ch - CardHud.SPACE_POS0);
        if (ch >= CardHud.SPACE_NEG0 && ch < CardHud.SPACE_NEG0 + 8) return -(1 << (ch - CardHud.SPACE_NEG0));
        if (ch == CardHud.PANEL) return CardHud.ADV_PANEL;
        if (ch >= CardHud.DIGIT0 && ch < CardHud.DIGIT0 + 10) return CardHud.ADV_DIGIT;
        return CardHud.ADV_CELL;
    }

    static boolean space(char ch) { return ch >= CardHud.SPACE_POS0 && ch < CardHud.SPACE_NEG0 + 8; }

    /** A Bingo-but-Fast card: four ticks, a quantity square, challenges (icon only), bars of every length. */
    static List<CardMap.Square> sample() {
        List<BingoItem> items = new ArrayList<>();
        for (BingoItem it : BingoItem.POOL) if (it.amount == 1) items.add(it);
        BingoItem qty = null;
        for (BingoItem it : BingoItem.POOL) if (it.amount > 1) { qty = it; break; }
        String[] chs = {"place_high", "kill_pillager", "six_flowers", "light_portal", "ring_bell", "tame_wolf", "write_book"};
        List<CardMap.Square> sq = new ArrayList<>();
        int ci = 0, ii = 0;
        for (int i = 0; i < 25; i++) {
            boolean challenge = i % 4 == 1 && ci < chs.length;
            BingoItem b = challenge ? BingoItem.challenge(chs[ci++]) : i == 12 && qty != null ? qty : items.get((ii++ * 7) % items.size());
            CardMap.Mark mark = (i == 0 || i == 6 || i == 9 || i == 18) ? CardMap.Mark.MINE : CardMap.Mark.NONE;
            double bar = new double[]{1, 0.8, 0.55, 0.35, 0.15}[(i * 3) % 5];
            sq.add(new CardMap.Square(b.icon, b.amount, b.challenge, b.name, bar, mark, 0));
        }
        return sq;
    }

    public void testGlyphsLandOnTheirSquares() throws Exception {
        List<CardMap.Square> sq = sample();
        List<CardHud.Line> lines = CardHud.lines(sq);
        assertEquals("panel + 5 rows", 6, lines.size());
        assertEquals(0, lines.get(0).g());
        assertEquals(CardHud.B_PANEL, lines.get(0).b());
        int x = 0;
        int[] bgSeen = new int[25];
        for (int li = 0; li < lines.size(); li++) {
            CardHud.Line l = lines.get(li);
            if (li > 0) {
                assertEquals("row " + (li - 1) + " top", CardHud.cellY((li - 1) * 5), l.g());
                assertEquals(CardHud.B_CELL, l.b());
                assertTrue("G stays small (the shader hides shadows with G/4 <= 20)", l.g() <= 80);
            }
            int col = 0;
            for (char ch : l.text().toCharArray()) {
                if (space(ch)) { x += advance(ch); continue; }
                if (ch == CardHud.PANEL) assertEquals(0, x);
                else if (ch >= CardHud.DIGIT0 && ch < CardHud.DIGIT0 + 10) {
                    int cell = (li - 1) * 5 + col - 1;
                    assertTrue("digit inside its square", x >= CardHud.cellX(cell) && x + CardHud.DIGIT_W <= CardHud.cellX(cell) + CardHud.CELL);
                } else if (ch == CardHud.SLOT || ch == CardHud.SLOT_CH || ch == CardHud.SLOT_DONE || (ch >= CardHud.CLAIM0 && ch < CardHud.CLAIM0 + 11)) {
                    int cell = (li - 1) * 5 + col;
                    assertEquals("background of square " + cell, CardHud.cellX(cell), x);
                    bgSeen[cell]++;
                    col++;
                } else {
                    int cell = (li - 1) * 5 + col - 1;
                    assertEquals("overlay of square " + cell, CardHud.cellX(cell), x);
                }
                x += advance(ch);
            }
        }
        assertEquals("net advance 0", 0, x);
        for (int i = 0; i < 25; i++) assertEquals("one background for square " + i, 1, bgSeen[i]);
        assertEquals(78, CardHud.CARD);
        assertEquals(CardHud.CARD - CardHud.PAD - CardHud.CELL, CardHud.cellX(24));

        // the sample for the pack preview (resourcepack/src/bingo_hud.py --preview): "G B codepoint..." per text node
        StringBuilder out = new StringBuilder();
        for (CardHud.Line l : lines) {
            out.append(l.g()).append(' ').append(l.b());
            for (char ch : l.text().toCharArray()) out.append(' ').append(Integer.toHexString(ch));
            out.append('\n');
        }
        File f = new File("target/card_hud_sample.txt");
        f.getParentFile().mkdirs();
        Files.writeString(f.toPath(), out.toString(), StandardCharsets.UTF_8);
    }

    public void testSampleShowsEveryPiece() {
        String all = String.join("", CardHud.lines(sample()).stream().map(CardHud.Line::text).toList());
        assertTrue("checks", all.indexOf(CardHud.CHECK) >= 0);
        assertTrue("challenge squares", all.indexOf(CardHud.SLOT_CH) >= 0);
        boolean digit = false;
        for (char c : all.toCharArray()) if (c >= CardHud.DIGIT0 && c < CardHud.DIGIT0 + 10) digit = true;
        assertTrue("a quantity", digit);
        assertTrue("no unknown icons in the sample", all.indexOf(CardHud.UNKNOWN) < 0);
    }

    public void testEverySquareIconHasAGlyph() {
        Map<Material, Integer> idx = CardHud.iconIndex();
        List<String> missing = new ArrayList<>();
        for (BingoItem it : BingoItem.POOL) if (!idx.containsKey(it.icon)) missing.add(it.icon.name());
        for (BingoItem it : BingoItem.CHALLENGES) if (!idx.containsKey(it.icon)) missing.add("challenge " + it.icon.name());
        assertTrue("no baked icon (run tools/make_card_icons.py, then resourcepack/src/bingo_hud.py --write): " + missing, missing.isEmpty());
        for (int i : idx.values()) assertTrue("icon glyphs stay below the spaces", CardHud.ICON0 + i < CardHud.SPACE_POS0);
    }

    public void testLockoutAndBars() {
        assertEquals(CardHud.CLAIM0, CardHud.claimGlyph(0xC83232));
        assertEquals((char) (CardHud.CLAIM0 + 9), CardHud.claimGlyph(0xE07AB0));
        assertEquals((char) (CardHud.CLAIM0 + 10), CardHud.claimGlyph(0x123456));
        String[] teams = {"red", "orange", "yellow", "lime", "green", "cyan", "aqua", "blue", "purple", "pink"};
        for (int i = 0; i < teams.length; i++) assertEquals("claim colour of " + teams[i], BingoGame.sideRgb("TEAM:" + teams[i]), CardHud.CLAIM_RGB[i]);
        assertEquals(BingoGame.sideRgb("SOLO:x"), CardHud.CLAIM_RGB[10]);
        assertEquals(0, CardHud.barLength(0));
        assertEquals(1, CardHud.barLength(0.01));
        assertEquals(CardHud.BAR_W, CardHud.barLength(1));
        List<CardMap.Square> sq = new ArrayList<>(sample());
        CardMap.Square s = sq.get(3);
        sq.set(3, new CardMap.Square(s.icon(), s.amount(), s.challenge(), s.name(), 0, CardMap.Mark.OTHER, 0x2F4FC8));
        String all = String.join("", CardHud.lines(sq).stream().map(CardHud.Line::text).toList());
        assertTrue(all.indexOf(CardHud.CLAIM0 + 7) >= 0);
        assertTrue(all.indexOf(CardHud.CROSS) >= 0);
        assertEquals("empty card: panel + 25 plain slots", 25, String.join("", CardHud.lines(null).stream().map(CardHud.Line::text).toList()).chars().filter(c -> c == CardHud.SLOT).count());
    }
}
