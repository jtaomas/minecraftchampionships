package com.mcm.games.bingo;

import junit.framework.TestCase;
import org.bukkit.Material;

import javax.imageio.ImageIO;
import java.io.File;
import java.util.*;

/** Card menu columns (menu | gap | card | gap | structures), the title tints, and the offhand card map. No server. */
public class CardLayoutTest extends TestCase {

    static int col(int slot) { return slot % 9; }

    public void testCardColumnsAndGaps() {
        Set<Integer> cells = new HashSet<>();
        for (int i = 0; i < 25; i++) {
            int s = BingoGame.cellSlot(i);
            assertTrue("cell " + i + " in rows 0-4", s < 45);
            assertEquals("cell " + i + " column", 2 + i % 5, col(s));
            assertEquals("cell " + i + " row", i / 5, s / 9);
            assertTrue(cells.add(s));
        }
        // columns 1 and 7 (the gaps) hold nothing in rows 0-4; column 0 is the menu, column 8 the structures
        for (int row = 0; row < 5; row++) {
            assertFalse(cells.contains(row * 9 + 1));
            assertFalse(cells.contains(row * 9 + 7));
        }
        for (int s : BingoGame.STRUCT_SLOTS) { assertEquals(8, col(s)); assertTrue(s < 45); }
        assertEquals("5 structures per page", 5, BingoGame.STRUCT_SLOTS.length);
        assertEquals(0, col(BingoGame.STRUCT_PAGE_SLOT));
    }

    public void testBottomRow() {
        Set<Integer> used = new HashSet<>();
        assertTrue(used.add(BingoGame.START_SLOT));
        for (int li = 5; li < 10; li++) {   // column markers sit under their card column
            int s = 45 + BingoGame.CARD_COL0 + (li - 5);
            assertEquals(BingoGame.cellSlot(li - 5) % 9, col(s));
            assertTrue(used.add(s));
        }
        for (int s : BingoGame.MATE_SLOTS) { assertTrue("mate slot " + s + " in the bottom row", s >= 45 && s < 54); assertTrue(used.add(s)); }
    }

    /** Simulates the mcc:card font: a tint glyph advances 17 px, U+E1F1 +1, U+E1F2 -126; every tint lands on its cell. */
    public void testTitleTintsLandOnCells() {
        int[] tiers = new int[25];
        for (int i = 0; i < 25; i++) tiers[i] = 1 + i % 4;
        String s = BingoGame.tintString(tiers);
        int x = 0, cell = 0;
        for (char ch : s.toCharArray()) {
            if (ch == '') x += 1;
            else if (ch == '') x -= 126;
            else {
                int idx = ch - 0xE100;
                int tier = idx / 5 + 1, row = idx % 5;
                assertEquals("tint row", cell / 5, row);
                assertEquals("tint tier", tiers[cell], tier);
                assertEquals("tint x of cell " + cell, 18 * (BingoGame.cellSlot(cell) % 9), x);
                x += 17;
                cell++;
            }
        }
        assertEquals(25, cell);
        assertEquals("each row returns to x = 0", 0, x);
    }

    public void testChallengeTextsFit() {
        for (BingoItem c : BingoItem.CHALLENGES) {
            assertTrue("curated map text for " + c.challenge, CardMap.SHORT.containsKey(c.challenge));
            List<String> lines = CardMap.challengeLines(c.challenge, c.name);
            assertTrue(c.challenge + " lines", lines.size() >= 1 && lines.size() <= 3);
            for (String l : lines) assertTrue(c.challenge + ": '" + l + "' is " + CardMap.textWidth(l) + " px", CardMap.textWidth(l) <= CardMap.TEXT_W);
        }
        for (String l : CardMap.challengeLines("unknown", "Do something rather unusual today")) assertTrue(CardMap.textWidth(l) <= CardMap.TEXT_W);
    }

    public void testEveryItemHasAnIcon() {
        Map<Material, int[]> icons = CardMap.icons();
        List<String> missing = new ArrayList<>();
        for (BingoItem it : BingoItem.POOL) if (!icons.containsKey(it.icon)) missing.add(it.icon.name());
        assertTrue("no baked icon (run tools/make_card_icons.py): " + missing, missing.isEmpty());
    }

    public void testCellsDoNotOverlap() {
        for (int i = 0; i < 25; i++) {
            assertTrue(CardMap.cellX(i) >= 0 && CardMap.cellX(i) + CardMap.CELL <= CardMap.SIZE);
            assertTrue(CardMap.cellY(i) >= 0 && CardMap.cellY(i) + CardMap.CELL <= CardMap.SIZE);
        }
        assertTrue(CardMap.STEP > CardMap.CELL);
    }

    /** A sample card drawn exactly as the server does; also written to target/card_map_preview.png (x4) for the owner. */
    public void testDrawSampleCard() throws Exception {
        List<CardMap.Square> sq = new ArrayList<>();
        List<BingoItem> items = new ArrayList<>();
        for (BingoItem it : BingoItem.POOL) if (it.amount == 1) items.add(it);
        BingoItem qty = null;
        for (BingoItem it : BingoItem.POOL) if (it.amount > 1) { qty = it; break; }
        String[] chs = {"place_high", "kill_pillager", "six_flowers", "light_portal", "ring_bell", "tame_wolf", "write_book"};
        int ci = 0, ii = 0;
        for (int i = 0; i < 25; i++) {
            boolean challenge = i % 4 == 1 && ci < chs.length;
            BingoItem b = challenge ? BingoItem.challenge(chs[ci++]) : i == 12 && qty != null ? qty : items.get((ii++ * 7) % items.size());
            CardMap.Mark mark = (i == 0 || i == 6 || i == 9 || i == 18) ? CardMap.Mark.MINE : CardMap.Mark.NONE;
            double bar = new double[]{1, 0.8, 0.55, 0.35, 0.15}[i % 5];
            sq.add(new CardMap.Square(b.icon, b.amount, b.challenge, b.name, bar, mark, 0));
        }
        int[] rgb = CardMap.draw(sq);
        assertEquals(CardMap.SIZE * CardMap.SIZE, rgb.length);
        byte[] px = CardMap.toPalette(rgb);
        // the gaps between squares stay background; a done square shows the check colour
        assertEquals(CardMap.BG, rgb[CardMap.cellY(0) * CardMap.SIZE + CardMap.cellX(0) + CardMap.CELL]);
        boolean check = false;
        for (int y = 0; y < CardMap.CELL; y++) for (int x = 0; x < CardMap.CELL; x++)
            if (rgb[(CardMap.cellY(0) + y) * CardMap.SIZE + CardMap.cellX(0) + x] == CardMap.CHECK) check = true;
        assertTrue(check);
        File out = new File("target/card_map_preview.png");
        out.getParentFile().mkdirs();
        ImageIO.write(CardMap.toImage(px, 4), "png", out);
        assertTrue(out.length() > 0);
    }
}
