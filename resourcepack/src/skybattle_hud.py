"""owner 2026-12-15: MCC Sky Battle HUD, Skymart, restyled player inventory and border banners.

Recreated from the owner's MCC Sky Battle screenshots (scratchpad skybattle_refs/01..10). Panels, glyphs and the cart are
drawn by this script; owner 2026-12-15: the gold and diamond icons are MCC's plain vanilla textures, copied from the
1.21.1 client jar (item/gold_ingot.png, item/diamond.png) into the counters and the text-size icons.

    python resourcepack/src/skybattle_hud.py            build + validate against a temp copy of the live zip, preview
    python resourcepack/src/skybattle_hud.py --write    also patch plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip

Idempotent: every earlier file of ours (assets/mcmsky/..., the vanilla paths listed below) and every paper override in
16400-16409 is dropped first, then rewritten. PackServer re-hashes the zip on startup.

Adds:
  * font mcmsky:sky (com.mcm.games.skybattlemcc.SkyHud, codepoints must match it):
      E000 gold counter (vanilla ingot + plate), E001 diamond counter (vanilla gem + plate), E010..E019 status digits
      (baked shadow); these sit on McmGameContext.setHotbarStatus's row (16 px canvas, ascent 16: top at gui height - 57,
      plate and digits 2 rows down, so they sit where the 14 px canvas had them)
      E020 gold ingot, E021 diamond (vanilla 16x16 textures at text size, height 8: popups, tooltips, chat)
      E030 Skymart menu background (chest title glyph, 176 x 204, generic 9x5 + player inventory)
      E040 / E041 BORDER SHRINKING! / BORDER LOWERING! banner, E042 / E043 the same one boss-bar row lower,
      E044 / E045 two rows lower (com.mcm.games.skybattlemcc.BorderBanner picks the row)
      F000+k / F010+k spaces +2^k / -2^k
  * assets/minecraft/textures/gui/container/inventory.png   player inventory in MCC's style, EVERY game: orange armour
      panel, red crafting panel (normal 2x2 grid), blue storage rows, red hotbar strip. Vanilla 176x166 slot layout.
  * gui sprites container/slot/{helmet,chestplate,leggings,boots,shield} (outlined empty-slot icons),
      recipe_book/button(_highlighted) (navy book button)
  * paper custom_model_data 16400 = Sky Battle "Item Shop" cart button (2.5x model drawn from crafting slot 1 over the
      whole 2x2 grid), 16401 = invisible filler for crafting slots 2-4. items/paper.json gets "oversized_in_gui": true:
      1.21.6+ clients (ViaVersion) clip GUI item models to their 16x16 slot without it, which cut the button down.
"""
import io
import json
import os
import shutil
import sys
import tempfile
import zipfile

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, '..', '..'))
ZIP = os.path.join(ROOT, 'plugins', 'MinecraftMondayCore', 'pack', 'BlockShowdown_Pack.zip')
JAR = os.path.join(os.path.expanduser('~'), 'AppData', 'Roaming', '.minecraft', 'versions', '1.21.1', '1.21.1.jar')
PREVIEW = os.path.join(ROOT, 'game-plugins', 'SkyBattleMcc', 'previews', 'skybattle_hud_2026-12-15.png')
REFS = os.environ.get('SKYBATTLE_REFS', '')   # optional: folder with the owner's reference images (preview only)

NS = 'mcmsky'
FONT_PATH = f'assets/{NS}/font/sky.json'
TEXF = f'assets/{NS}/textures/font/'
TEXI = f'assets/{NS}/textures/item/'
MODI = f'assets/{NS}/models/item/'
GUI = 'assets/minecraft/textures/gui/'
VANILLA_FILES = [GUI + 'container/inventory.png'] + [GUI + f'sprites/container/slot/{n}.png' for n in
                                                     ('helmet', 'chestplate', 'leggings', 'boots', 'shield')] + \
                [GUI + 'sprites/recipe_book/button.png', GUI + 'sprites/recipe_book/button_highlighted.png']
CMD_LO, CMD_HI = 16400, 16410
BUTTON_CMD, BLANK_CMD = 16400, 16401


# ====================================================================== helpers
def rgba(c, a=255):
    return (c[0], c[1], c[2], a if len(c) == 3 else c[3])


def mask_img(rows, pal):
    """ASCII rows -> RGBA ('.' transparent, other chars looked up in pal)."""
    h, w = len(rows), max(len(r) for r in rows)
    im = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    px = im.load()
    for y, r in enumerate(rows):
        for x, ch in enumerate(r):
            if ch != '.':
                px[x, y] = rgba(pal[ch])
    return im


def bool_mask(rows):
    return np.array([[ch != '.' for ch in r.ljust(max(len(q) for q in rows), '.')] for r in rows], bool)


def erode(m):
    e = m.copy()
    e[1:, :] &= m[:-1, :]
    e[:-1, :] &= m[1:, :]
    e[:, 1:] &= m[:, :-1]
    e[:, :-1] &= m[:, 1:]
    e[0, :] = e[-1, :] = False
    e[:, 0] = e[:, -1] = False
    return e


def _erode_open(m):
    """Erosion that treats the canvas edge as outside."""
    p = np.pad(m, 1)
    return erode(p)[1:-1, 1:-1]


def put(arr, m, col):
    arr[m] = rgba(col)


def rect_mask(shape, x0, y0, x1, y1, round_=0):
    """Inclusive rectangle mask on a canvas of shape (h, w); round_ px removed at each corner (staircase)."""
    m = np.zeros(shape, bool)
    m[y0:y1 + 1, x0:x1 + 1] = True
    for k in range(round_):
        for (cx, cy, dx, dy) in ((x0, y0, 1, 1), (x1, y0, -1, 1), (x0, y1, 1, -1), (x1, y1, -1, -1)):
            for i in range(round_ - k):
                m[cy + dy * k, cx + dx * i] = False
    return m


def panel(arr, m, fill, light, dark, out, corner=None):
    """MCC panel: 1 px outline, 1 px bevel rim (light top/left, dark bottom/right), flat fill. corner: white pixel."""
    e1 = _erode_open(m)
    e2 = _erode_open(e1)
    arr[m & ~e1] = rgba(out)
    ring = e1 & ~e2
    up = np.zeros_like(m)
    up[1:, :] = ~e1[:-1, :]
    left = np.zeros_like(m)
    left[:, 1:] = ~e1[:, :-1]
    arr[ring & (up | left)] = rgba(light)
    arr[ring & ~(up | left)] = rgba(dark)
    if callable(fill):
        ys, xs = np.nonzero(e2)
        for y, x in zip(ys, xs):
            arr[y, x] = rgba(fill(x, y))
    else:
        arr[e2] = rgba(fill)
    if corner is not None:
        ys, xs = np.nonzero(e1)
        if len(ys):
            top = ys.min()
            x = xs[ys == top].min()
            arr[top, x] = rgba(corner)


def to_img(arr):
    return Image.fromarray(arr, 'RGBA')


def new_arr(w, h):
    return np.zeros((h, w, 4), np.uint8)


def advance_pin(im):
    """A 1/255-alpha pixel in the top-right corner: the client measures the full width (exact advance)."""
    im = im.copy()
    if im.getpixel((im.width - 1, 0))[3] == 0:
        im.putpixel((im.width - 1, 0), (0, 0, 0, 1))
    return im


# ====================================================================== pixel fonts (ours)
# 4x5 caps (1 px stems) for labels and banners
SMALL = {
    'A': ['.##.', '#..#', '####', '#..#', '#..#'], 'B': ['###.', '#..#', '###.', '#..#', '###.'],
    'D': ['###.', '#..#', '#..#', '#..#', '###.'], 'E': ['####', '#...', '###.', '#...', '####'],
    'G': ['.###', '#...', '#.##', '#..#', '.###'], 'H': ['#..#', '#..#', '####', '#..#', '#..#'],
    'I': ['###', '.#.', '.#.', '.#.', '###'], 'K': ['#..#', '#.#.', '##..', '#.#.', '#..#'],
    'L': ['#...', '#...', '#...', '#...', '####'], 'M': ['#...#', '##.##', '#.#.#', '#...#', '#...#'],
    'N': ['#..#', '##.#', '#.##', '#..#', '#..#'], 'O': ['.##.', '#..#', '#..#', '#..#', '.##.'],
    'R': ['###.', '#..#', '###.', '#.#.', '#..#'], 'S': ['.###', '#...', '.##.', '...#', '###.'],
    'T': ['#####', '..#..', '..#..', '..#..', '..#..'], 'W': ['#...#', '#...#', '#.#.#', '##.##', '#...#'],
    '!': ['#', '#', '#', '.', '#'], ' ': ['..', '..', '..', '..', '..'],
}
# 4x5 digits for the gold / diamond counters (MCC's small HUD numbers)
DIGITS = {
    '0': ['.##.', '#..#', '#..#', '#..#', '.##.'], '1': ['.#..', '##..', '.#..', '.#..', '###.'],
    '2': ['###.', '...#', '.##.', '#...', '####'], '3': ['###.', '...#', '.##.', '...#', '###.'],
    '4': ['#..#', '#..#', '####', '...#', '...#'], '5': ['####', '#...', '###.', '...#', '###.'],
    '6': ['.##.', '#...', '###.', '#..#', '.##.'], '7': ['####', '...#', '..#.', '.#..', '.#..'],
    '8': ['.##.', '#..#', '.##.', '#..#', '.##.'], '9': ['.##.', '#..#', '.###', '...#', '.##.'],
}
# 8x7 bold caps (2 px stems) for the SKYMART header
BIG = {
    'S': ['.#######', '##......', '##......', '.######.', '......##', '......##', '#######.'],
    'K': ['##....##', '##...##.', '##..##..', '#####...', '##..##..', '##...##.', '##....##'],
    'Y': ['##....##', '##....##', '.##..##.', '..####..', '...##...', '...##...', '...##...'],
    'M': ['##....##', '###..###', '########', '##.##.##', '##....##', '##....##', '##....##'],
    'A': ['.######.', '##....##', '##....##', '########', '##....##', '##....##', '##....##'],
    'R': ['#######.', '##....##', '##....##', '#######.', '##..##..', '##...##.', '##....##'],
    'T': ['########', '...##...', '...##...', '...##...', '...##...', '...##...', '...##...'],
}


def draw_text(arr, x, y, text, font, col, gap=1, shadow=None):
    """Draws text into arr at (x, y); returns the end x."""
    for ch in text:
        g = font[ch]
        if shadow is not None:
            for j, row in enumerate(g):
                for i, c in enumerate(row):
                    if c == '#':
                        arr[y + j + 1, x + i + 1] = rgba(shadow)
        for j, row in enumerate(g):
            for i, c in enumerate(row):
                if c == '#':
                    arr[y + j, x + i] = rgba(col)
        x += len(g[0]) + gap
    return x - gap


def text_width(text, font, gap=1):
    return sum(len(font[c][0]) for c in text) + gap * (len(text) - 1)


# ====================================================================== icons

def vanilla_icon(name):
    """owner 2026-12-15: MCC shows the plain Minecraft textures; the 16x16 item texture from the 1.21.1 client jar."""
    return Image.open(io.BytesIO(zipfile.ZipFile(JAR).read(f'assets/minecraft/textures/item/{name}.png'))).convert('RGBA')


# status canvas: 16 px tall (room for the 16 px vanilla icons), top at gui height - 57 (setHotbarStatus: default text
# top at -48, ascent 7); everything else sits SDY rows down, i.e. where the old 14 px canvas (top -55) had it
STATUS_H, STATUS_ASCENT = 16, 16
SDY = 2
PLATE = (0, 0, 0, 112)
ELEM_W = 40


def counter_bg(icon, plate_from):
    """One 40 px counter: dark translucent plate (rows 2..10 of the old canvas) with the vanilla icon (1:1, its
    transparent side columns trimmed) over its left end, centred on the plate like ref 01."""
    arr = new_arr(ELEM_W, STATUS_H)
    arr[2 + SDY:11 + SDY, plate_from:ELEM_W] = PLATE
    x0, _, x1, _ = icon.getbbox()
    ico = np.array(icon.crop((x0, 0, x1, 16)))
    h, w = ico.shape[:2]
    sub = arr[0:h, 0:w]
    a = ico[..., 3:4] > 0
    sub[:] = np.where(a, ico, sub)
    return advance_pin(to_img(arr))


def status_digit(d):
    arr = new_arr(5, STATUS_H)
    g = DIGITS[d]
    for j, row in enumerate(g):
        for i, c in enumerate(row):
            if c == '#':
                arr[4 + SDY + j + 1, i + 1] = (30, 30, 36, 255)
    for j, row in enumerate(g):
        for i, c in enumerate(row):
            if c == '#':
                arr[4 + SDY + j, i] = (255, 255, 255, 255)
    return advance_pin(to_img(arr))


# ---------------------------------------------------------------------- border banners (refs 08, 10)
B_OUT = (58, 6, 12)
B_RIM = (255, 150, 150)
B_TOP = (238, 50, 60)
B_BOT = (214, 30, 44)
B_LOW = (168, 18, 32)
WHITE = (255, 255, 255)
B_TEXT = (240, 82, 82)
B_BOX = (20, 20, 24, 150)


def banner_icon(kind):
    arr = new_arr(32, 32)
    m = rect_mask((32, 32), 0, 0, 31, 31, round_=3)
    e1 = _erode_open(m)
    e2 = _erode_open(e1)
    arr[m & ~e1] = rgba(B_OUT)
    ys, xs = np.nonzero(e1)
    for y, x in zip(ys, xs):
        arr[y, x] = rgba(B_TOP if y < 16 else B_BOT)
    arr[(e1 & ~e2) & (np.arange(32)[:, None] < 16)] = rgba(B_RIM)
    arr[29:31, :][e2[29:31, :]] = rgba(B_LOW)
    if kind == 'shrink':
        # two dashed white lines in the middle, an arrow from each side pointing in (ref 08)
        for y in range(5, 27):
            if (y - 5) % 5 < 3:
                arr[y, 14] = rgba(WHITE)
                arr[y, 17] = rgba(WHITE)
        for x0, dirn in ((4, 1), (27, -1)):
            for i in range(6):                     # shaft
                x = x0 + dirn * i
                arr[14:18, x] = rgba(WHITE)
            tip = x0 + dirn * 9                    # head: triangle pointing at the lines
            for k in range(5):
                x = tip - dirn * k
                arr[16 - 1 - k:16 + 1 + k, x] = rgba(WHITE)
    else:
        # dashed line near the top, a down arrow under it (ref 10)
        for x in range(4, 28):
            if (x - 4) % 4 < 3:
                arr[8:10, x] = rgba(WHITE)
        arr[13:20, 14:18] = rgba(WHITE)
        for k in range(6):
            arr[20 + k, 16 - 6 + k:16 + 6 - k] = rgba(WHITE)
    return arr


def banner(kind, row):
    """Icon 32x32 + dark text box (x 32..111, y 6..25); padded at the bottom for the boss-bar row's ascent."""
    ascent = 19 * row - 10            # top of the banner at gui y 20 for a boss bar in row `row` (name at 3 + 19 row)
    h = max(32, ascent)
    arr = new_arr(112, h)
    arr[6:26, 32:112] = B_BOX
    arr[0:32, 0:32] = np.where(banner_icon(kind)[..., 3:4] > 0, banner_icon(kind), arr[0:32, 0:32])
    draw_text(arr, 36, 11, 'BORDER', SMALL, B_TEXT)
    draw_text(arr, 36, 18, 'SHRINKING!' if kind == 'shrink' else 'LOWERING!', SMALL, B_TEXT)
    return advance_pin(to_img(arr)), ascent


# ====================================================================== player inventory (refs 03, 04)
OR_FILL, OR_LT, OR_DK, OR_OUT = (253, 193, 68), (255, 236, 132), (238, 150, 46), (120, 52, 10)
ARM_FILL, ARM_LINE = (245, 119, 41), (134, 70, 12)
RED_FILL, RED_LT, RED_DK, RED_OUT = (215, 69, 71), (238, 118, 112), (176, 44, 54), (78, 14, 24)
SLOT_FILL, SLOT_DK, SLOT_LT = (157, 39, 49), (112, 22, 34), (226, 98, 98)
BLUE_FILL, BLUE_DK, BLUE_LT, BLUE_OUT, BLUE_PAD = (40, 61, 100), (24, 37, 66), (58, 82, 126), (12, 18, 36), (30, 46, 80)
HOT_PANEL, HOT_LT, HOT_DK, HOT_OUT = (205, 62, 60), (240, 120, 120), (160, 40, 48), (78, 14, 24)
HOT_CELL, HOT_SEP = (159, 38, 51), (234, 115, 121)
MODEL_RIM, MODEL_IN = (190, 71, 47), (24, 26, 40)
CORNER = (255, 255, 255)


def inner_cell(arr, x, y, fill, dk, lt):
    """18x18 recessed slot frame at (x, y): item area x+1..x+16."""
    arr[y, x:x + 18] = rgba(dk)
    arr[y:y + 18, x] = rgba(dk)
    arr[y + 17, x:x + 18] = rgba(lt)
    arr[y:y + 18, x + 17] = rgba(lt)
    arr[y + 1:y + 17, x + 1:x + 17] = rgba(fill)


def blue_rows(arr, y_top, y0):
    """Blue storage panel (x 4..171, from y_top) with the 3x9 grid whose first slot item is at (8, y0)."""
    h = arr.shape[0]
    m = rect_mask((h, arr.shape[1]), 4, y_top, 171, y0 + 54, round_=1)
    panel(arr, m, BLUE_PAD, BLUE_LT, BLUE_OUT, BLUE_OUT)
    # grid: cells 16x16, 2 px gaps (dark line + light line), MCC's thin bevelled grid
    arr[y0 - 2:y0 + 52, 6:170] = rgba(BLUE_DK)
    for r in range(3):
        for c in range(9):
            x, y = 8 + 18 * c, y0 + 18 * r
            arr[y - 1, x - 1:x + 17] = rgba(BLUE_LT)
            arr[y - 1:y + 17, x - 1] = rgba(BLUE_LT)
            arr[y:y + 16, x:x + 16] = rgba(BLUE_FILL)


def hotbar_strip(arr, y_top, y0):
    """Red hotbar panel (x 0..175, from y_top to y0 + 23) with 9 cells whose items are at (8 + 18c, y0)."""
    h = arr.shape[0]
    m = rect_mask((h, arr.shape[1]), 0, y_top, 175, y0 + 23, round_=1)
    panel(arr, m, HOT_PANEL, HOT_LT, HOT_DK, HOT_OUT, corner=CORNER)
    arr[y0 - 2:y0 + 18, 6:170] = rgba(HOT_OUT)
    for c in range(9):
        x = 8 + 18 * c
        arr[y0 - 1:y0 + 17, x - 1:x + 17] = rgba(HOT_SEP)
        arr[y0:y0 + 16, x:x + 16] = rgba(HOT_CELL)
        arr[y0 + 14:y0 + 16, x:x + 16] = rgba((140, 30, 44))


def orange_mask(shape):
    """MCC's armour panel: x 0..82 at the top, a 45 degree cut out to x 99 for the offhand slot (ref 03)."""
    m = np.zeros(shape, bool)
    for y in range(0, 84):
        if y <= 45:
            r = 82
        elif y <= 62:
            r = 82 + (y - 45)
        else:
            r = 99
        m[y, 0:r + 1] = True
    m[0, 0] = m[0, 1] = m[1, 0] = False
    m[83, 0] = m[83, 1] = m[82, 0] = False
    return m


def outline_icon(rows, col):
    """Outlined empty-slot icon (16x16): the outline of a filled mask in one colour."""
    m = bool_mask(rows)
    o = m & ~_erode_open(m)
    arr = new_arr(16, 16)
    hh, ww = o.shape
    arr[:hh, :ww][o] = rgba(col)
    return arr


HEAD = ['................', '.....######.....', '....#......#....', '...#........#...', '..#..........#..',
        '..#..##..##..#..', '..#..........#..', '..#..........#..', '..#...####...#..', '...#........#...',
        '....#......#....', '.....######.....', '................']
HEAD_FILL = ['................', '.....######.....', '....########....', '...##########...', '..############..',
             '..############..', '..############..', '..############..', '..############..', '...##########...',
             '....########....', '.....######.....']
CHEST_FILL = ['................', '..####....####..', '.######..######.', '################', '################',
              '.##############.', '..############..', '...##########...', '...##########...', '...##########...',
              '...##########...', '...##########...', '...##########...', '...##########...']
LEGS_FILL = ['................', '..############..', '..############..', '..############..', '..#####..#####..',
             '..####....####..', '..####....####..', '..####....####..', '..####....####..', '..####....####..',
             '..####....####..', '..####....####..', '..####....####..']
BOOTS_FILL = ['................', '................', '...###....###...', '...###....###...', '...###....###...',
              '...###....###...', '...###....###...', '...####...####..', '..#####..#####..', '..######.######.',
              '..######.######.']
SHIELD_FILL = ['................', '..############..', '..############..', '..############..', '..############..',
               '..############..', '..############..', '...##########...', '...##########...', '....########....',
               '.....######.....', '......####......']
SWORD_FILL = ['.............###', '............####', '...........####.', '..........####..', '.........####...',
              '........####....', '..##...####.....', '..###.####......', '...######.......', '....####........',
              '...######.......', '..###..###......', '.###....##......', '###.............', '##..............']
PICK_FILL = ['................', '....#######.....', '..###########...', '.####.....####..', '.##......##.##..',
             '.#......##...##.', '.......##.....#.', '......##........', '.....##.........', '....##..........',
             '...##...........', '..##............', '.##.............']


def slot_icon(name):
    rows = {'helmet': HEAD_FILL, 'chestplate': CHEST_FILL, 'leggings': LEGS_FILL, 'boots': BOOTS_FILL,
            'shield': SHIELD_FILL}[name]
    arr = outline_icon(rows, ARM_LINE)
    if name == 'helmet':   # a face, like MCC's head slot
        for (x, y) in ((6, 5), (9, 5), (6, 8), (7, 8), (8, 8), (9, 8)):
            arr[y, x] = rgba(ARM_LINE)
    if name == 'boots':    # the split between the boots
        pass
    return to_img(arr)


def recipe_button(hi):
    arr = new_arr(20, 18)
    m = rect_mask((18, 20), 0, 0, 19, 17)
    fill = (78, 86, 136) if hi else (58, 64, 101)
    panel(arr, m, fill, (120, 128, 182) if hi else (92, 100, 150), (34, 38, 66), (14, 16, 30), corner=CORNER)
    book = ['..KKKKKKKKK.', '.KBBBBBBBPK.', 'KBBBBBBBBPK.', 'KBBBBBBBBPK.', 'KBBBBBBBBPK.', 'KBBBBBBBBPK.',
            'KBBBBBBBBPK.', 'KBBBBBBBBPK.', 'KBBBBBBBBPK.', 'KBBRRBBBBPK.', 'KKKRRKKKKK..', '...R........']
    ico = np.array(mask_img(book, {'K': (60, 28, 14), 'B': (160, 84, 48), 'P': (248, 214, 120), 'R': (210, 40, 50)}))
    sub = arr[3:15, 4:16]
    sub[:] = np.where(ico[..., 3:4] > 0, ico, sub)
    return to_img(arr)


def inventory_texture():
    """256x256 inventory.png: vanilla 176x166 layout (slot items at the vanilla positions, see SLOTS_INVENTORY)."""
    arr = new_arr(256, 256)
    shape = (256, 256)
    # top section: red crafting panel across, the orange armour panel over its left part
    panel(arr, rect_mask(shape, 0, 0, 175, 83, round_=1), RED_FILL, RED_LT, RED_DK, RED_OUT)
    panel(arr, orange_mask(shape), OR_FILL, OR_LT, OR_DK, OR_OUT, corner=CORNER)
    # armour column: four orange cells with thin yellow seams (items at x 8, y 8 + 18i)
    for i in range(4):
        y = 7 + 18 * i
        arr[y:y + 17, 7:25] = rgba(ARM_FILL)
        arr[y + 16, 7:25] = rgba((226, 98, 30))
    # player model box (vanilla scissor x 26..75, y 8..78)
    arr[7:80, 25:77] = rgba(MODEL_RIM)
    arr[8:79, 26:76] = rgba((150, 52, 34))
    arr[9:78, 27:75] = rgba(MODEL_IN)
    # offhand slot (item at 77, 62)
    arr[61:78, 76:94] = rgba(ARM_FILL)
    arr[77, 76:94] = rgba((226, 98, 30))
    # crafting 2x2 (items at 98/116, 18/36) and the result slot (154, 28)
    for (x, y) in ((98, 18), (116, 18), (98, 36), (116, 36), (154, 28)):
        inner_cell(arr, x - 1, y - 1, SLOT_FILL, SLOT_DK, SLOT_LT)
    # chunky arrow (vanilla: x 135..150, y 29..41)
    arr[33:38, 135:145] = rgba((150, 41, 52))
    for k in range(7):
        arr[29 + k:42 - k, 145 + k] = rgba((150, 41, 52))
    # storage + hotbar
    blue_rows(arr, 82, 84)
    hotbar_strip(arr, 138, 142)
    return to_img(arr)


# vanilla InventoryMenu slot item positions (x, y): result, 2x2, armour, storage, hotbar, offhand
SLOTS_INVENTORY = [(154, 28)] + [(98 + 18 * (i % 2), 18 + 18 * (i // 2)) for i in range(4)] + \
                  [(8, 8 + 18 * i) for i in range(4)] + \
                  [(8 + 18 * c, 84 + 18 * r) for r in range(3) for c in range(9)] + \
                  [(8 + 18 * c, 142) for c in range(9)] + [(77, 62)]


# ====================================================================== Skymart menu (refs 05, 06, 07)
SK_H = 114 + 18 * 5
HDR, HDR_DK, HDR_OUT = (233, 105, 27), (196, 78, 18), (88, 32, 6)
CREAM, CREAM_LT = (226, 217, 214), (240, 234, 232)
COL_FILL, COL_SIL, COL_CELL, COL_SEP = (210, 69, 69), (178, 46, 56), (157, 40, 48), (226, 104, 104)
HATS_BORDER, HATS_CELL, HATS_SEP, HATS_OUT = (0, 151, 231), (17, 94, 131), (20, 128, 193), (8, 50, 84)
LABEL = (14, 6, 2)
SHADOW = (190, 178, 176)

# chest slots of the layout (row * 9 + col); Skymart.java must match
SK_UPGRADES = [2, 11, 20, 29, 38]          # sword, chestplate, leggings, boots, pickaxe
SK_HATS = [14, 15, 16]
SK_ITEMS = [31, 32, 33, 34]                 # bow, fishing rod, crossbow, arrows


def skymart_texture():
    w, h = 176, SK_H
    arr = new_arr(w, h)
    shape = (h, w)
    inv_y = 18 * 5 + 31                     # 121: first storage row (ChestMenu: 103 + (rows - 4) * 18)
    blue_rows(arr, 106, inv_y)
    hotbar_strip(arr, 175, inv_y + 58)
    # orange frame + header (y 0..110), cream panel inside (x 5..170, y 18..106)
    panel(arr, rect_mask(shape, 0, 0, 175, 110, round_=1), HDR, (250, 150, 80), HDR_DK, HDR_OUT, corner=CORNER)
    arr[14:18, 2:174] = rgba(HDR_DK)
    arr[18:107, 5:171] = rgba(CREAM)
    arr[18:107, 5:12] = rgba(CREAM_LT)
    arr[18, 5:171] = rgba((176, 80, 30))
    # header title: =SKYMART= right-aligned, white with a dark shadow
    tw = text_width('SKYMART', BIG, 2)
    x1 = 168
    mark = 9
    x0 = x1 - mark - 2 - tw
    draw_text(arr, x0, 4, 'SKYMART', BIG, (255, 250, 240), gap=2, shadow=(120, 40, 6))
    for (yy, ln) in ((5, 7), (7, 9), (9, 7)):
        arr[yy, x0 - 3 - ln:x0 - 3] = rgba((255, 236, 214))
        arr[yy, x0 + tw + 3:x0 + tw + 3 + ln] = rgba((255, 236, 214))
    # HATS: label, blue box with 3 cells (items at row 1, cols 5..7), grey shadow lines
    draw_text(arr, 93, 23, 'HATS', SMALL, LABEL)
    panel(arr, rect_mask(shape, 92, 29, 155, 57), HATS_BORDER, (90, 200, 255), HATS_BORDER, HATS_OUT)
    arr[33:54, 95:153] = rgba(HATS_OUT)
    for s in SK_HATS:
        x, y = 8 + 18 * (s % 9), 18 + 18 * (s // 9)
        arr[y - 1:y + 17, x - 1:x + 17] = rgba(HATS_SEP)
        arr[y:y + 16, x:x + 16] = rgba(HATS_CELL)
    arr[59, 88:162] = rgba(SHADOW)
    arr[61, 92:158] = rgba(SHADOW)
    # ITEMS: label, dashed orange box (items at row 3, cols 4..7), soft shadows under the items
    draw_text(arr, 75, 63, 'ITEMS', SMALL, LABEL)
    bx0, by0, bx1, by1 = 74, 69, 155, 94
    for x in range(bx0, bx1 + 1):
        if (x - bx0) % 6 < 4 or x in (bx0, bx1):
            arr[by0, x] = arr[by1, x] = rgba(HDR)
    for y in range(by0, by1 + 1):
        if (y - by0) % 6 < 4 or y in (by0, by1):
            arr[y, bx0] = arr[y, bx1] = rgba(HDR)
    for s in SK_ITEMS:
        x, y = 8 + 18 * (s % 9), 18 + 18 * (s // 9)
        arr[y + 14:y + 17, x + 1:x + 15] = rgba(SHADOW)
        arr[y + 15, x:x + 16] = rgba(SHADOW)
    arr[96, 70:160] = rgba(SHADOW)
    arr[98, 74:156] = rgba(SHADOW)
    # red upgrade column (x 18..66, y 10..113): silhouettes left, dark cells right (items at col 2)
    panel(arr, rect_mask(shape, 18, 10, 66, 113, round_=1), COL_FILL, (240, 120, 116), (176, 46, 54), RED_OUT,
          corner=CORNER)
    sils = [SWORD_FILL, CHEST_FILL, LEGS_FILL, BOOTS_FILL, PICK_FILL]
    for i, s in enumerate(SK_UPGRADES):
        x, y = 8 + 18 * (s % 9), 18 + 18 * (s // 9)
        arr[y - 1:y + 17, x - 1:x + 17] = rgba(COL_SEP)
        arr[y:y + 16, x:x + 16] = rgba(COL_CELL)
        m = bool_mask(sils[i])
        sx, sy = 24, y + (16 - m.shape[0]) // 2
        sub = arr[sy:sy + m.shape[0], sx:sx + m.shape[1]]
        sub[m] = rgba(COL_SIL)
    return to_img(arr)


# ====================================================================== the cart button (refs 03, 04)
def cart_button():
    """40x40: MCC's orange Item Shop button over the whole 2x2 crafting area (gui px 96..135, 15..54), redrawn
    2026-12-15 from refs 03/04 (measured at ~4.5 ref px per gui px): rounded orange tile, lighter upper half, darker
    lower half and bottom lip; a white shopping cart: handle dots top-left, top rail running into the right side,
    four basket bars, a bottom rail turned up at the front, two square wheels."""
    arr = new_arr(40, 40)
    m = rect_mask((40, 40), 0, 0, 39, 39, round_=3)
    e1 = _erode_open(m)
    e2 = _erode_open(e1)
    split = 19                                          # ref 03: the light upper half ends about half way down
    arr[m & ~e1] = rgba((104, 38, 10))
    ys, xs = np.nonzero(e1)
    for y, x in zip(ys, xs):
        arr[y, x] = rgba((238, 112, 34) if y < split else (214, 94, 18))
    ring = e1 & ~e2
    rows = np.arange(40)[:, None]
    arr[ring & (rows < split)] = rgba((252, 148, 72))
    arr[ring & (rows >= split)] = rgba((188, 76, 12))
    arr[35:38, :][e2[35:38, :]] = rgba((176, 68, 10))   # bottom lip
    # cart: '#' = white, '+' = the shaded lower half of the basket bars (refs: bars lighter at the top)
    cart = ['#.....................',     # y 10: handle
            '.#....................',
            '...##################.',     # y 12: top rail
            '...................##.',
            '...................##.',
            '...##..##..##..##..##.',     # y 15..20: four bars + right side
            '...##..##..##..##..##.',
            '...##..##..##..##..##.',
            '...++..++..++..++..##.',
            '...++..++..++..++..##.',
            '#..++..++..++..++..##.',     # y 20: front of the bottom rail turns up
            '#####################.',     # y 21..22: bottom rail
            '.####################.',
            '......................',
            '...##..........##.....',     # y 24..25: wheels
            '...##..........##.....']
    ox, oy = 9, 10
    cells = [(ox + i, oy + j, ch) for j, row in enumerate(cart) for i, ch in enumerate(row) if ch != '.']
    for x, y, _ in cells:                               # 1 px drop shadow first...
        arr[y + 1, x + 1] = rgba((150, 56, 8))
    for x, y, ch in cells:                              # ...then the cart over it
        arr[y, x] = rgba((255, 240, 228) if ch == '#' else (232, 214, 206))
    return to_img(arr)


def button_model():
    return {
        'textures': {'btn': f'{NS}:item/skymart_button', 'particle': f'{NS}:item/skymart_button'},
        'gui_light': 'front',
        'elements': [{'from': [0, 0, 8], 'to': [16, 16, 8], 'shade': False,
                      'faces': {'south': {'uv': [0, 0, 16, 16], 'texture': '#btn'},
                                'north': {'uv': [16, 0, 0, 16], 'texture': '#btn'}}}],
        # slot 1 item centre is gui (106, 26); the button's centre (116, 35): +10 right, 9 down; 16 * 2.5 = 40 px
        'display': {'gui': {'rotation': [0, 0, 0], 'translation': [10, -9, 0], 'scale': [2.5, 2.5, 1]},
                    'ground': {'scale': [0.25, 0.25, 0.25]}, 'fixed': {'scale': [0.5, 0.5, 0.5]},
                    'thirdperson_righthand': {'scale': [0.3, 0.3, 0.3]}, 'firstperson_righthand': {'scale': [0.3, 0.3, 0.3]}},
    }


def blank_model():
    return {'textures': {'particle': f'{NS}:item/blank'}, 'elements': []}


# ====================================================================== build
def png_bytes(img):
    b = io.BytesIO()
    img.save(b, 'PNG', optimize=True)
    return b.getvalue()


def jbytes(obj):
    return (json.dumps(obj, indent=1, ensure_ascii=True) + '\n').encode('utf-8')


def build():
    out, images = {}, {}

    def tex(name, im):
        out[TEXF + name + '.png'] = png_bytes(im)
        images[name] = im
        return f'{NS}:font/{name}.png'

    prov = [{'type': 'space', 'advances': {**{chr(0xF000 + k): 1 << k for k in range(9)},
                                           **{chr(0xF010 + k): -(1 << k) for k in range(9)}}}]
    gold = counter_bg(vanilla_icon('gold_ingot'), 6)
    dia = counter_bg(vanilla_icon('diamond'), 4)
    prov.append({'type': 'bitmap', 'file': tex('status_gold', gold), 'ascent': STATUS_ASCENT, 'height': STATUS_H, 'chars': ['']})
    prov.append({'type': 'bitmap', 'file': tex('status_diamond', dia), 'ascent': STATUS_ASCENT, 'height': STATUS_H, 'chars': ['']})
    for d in range(10):
        prov.append({'type': 'bitmap', 'file': tex(f'status_digit_{d}', status_digit(str(d))), 'ascent': STATUS_ASCENT,
                     'height': STATUS_H, 'chars': [chr(0xE010 + d)]})
    si = vanilla_icon('gold_ingot')   # 16x16 shown at text height 8 (like an item in chat)
    sd = vanilla_icon('diamond')
    prov.append({'type': 'bitmap', 'file': tex('icon_gold', si), 'ascent': 7, 'height': 8, 'chars': ['']})
    prov.append({'type': 'bitmap', 'file': tex('icon_diamond', sd), 'ascent': 7, 'height': 8, 'chars': ['']})
    sk = advance_pin(skymart_texture())
    prov.append({'type': 'bitmap', 'file': tex('skymart', sk), 'ascent': 13, 'height': sk.height, 'chars': ['']})
    for r, base in ((1, 0xE040), (2, 0xE042), (3, 0xE044)):
        for k, kind in enumerate(('shrink', 'lower')):
            im, asc = banner(kind, r)
            prov.append({'type': 'bitmap', 'file': tex(f'banner_{kind}_r{r}', im), 'ascent': asc, 'height': im.height,
                         'chars': [chr(base + k)]})
    out[FONT_PATH] = jbytes({'providers': prov})

    inv = inventory_texture()
    images['inventory'] = inv
    out[GUI + 'container/inventory.png'] = png_bytes(inv)
    for n in ('helmet', 'chestplate', 'leggings', 'boots', 'shield'):
        im = slot_icon(n)
        images['slot_' + n] = im
        out[GUI + f'sprites/container/slot/{n}.png'] = png_bytes(im)
    for hi in (False, True):
        im = recipe_button(hi)
        images['recipe_' + str(hi)] = im
        out[GUI + f'sprites/recipe_book/button{"_highlighted" if hi else ""}.png'] = png_bytes(im)

    btn = cart_button()
    images['cart'] = btn
    out[TEXI + 'skymart_button.png'] = png_bytes(btn)
    out[TEXI + 'blank.png'] = png_bytes(Image.new('RGBA', (16, 16), (0, 0, 0, 0)))
    out[MODI + 'skymart_button.json'] = jbytes(button_model())
    out[MODI + 'blank.json'] = jbytes(blank_model())
    entries = [(BUTTON_CMD, 'skymart_button'), (BLANK_CMD, 'blank')]
    return out, images, entries


def patch_paper(models_json, items_json, entries):
    m = json.loads(models_json)
    m['overrides'] = [o for o in m.get('overrides', [])
                      if not CMD_LO <= o['predicate'].get('custom_model_data', -1) < CMD_HI]
    m['overrides'] += [{'predicate': {'custom_model_data': c}, 'model': f'{NS}:item/{p}'} for c, p in entries]
    m['overrides'].sort(key=lambda o: o['predicate'].get('custom_model_data', 0))
    it = json.loads(items_json)
    ents = [e for e in it['model']['entries'] if not CMD_LO <= e['threshold'] < CMD_HI]
    ents += [{'threshold': float(c), 'model': {'type': 'minecraft:model', 'model': f'{NS}:item/{p}'}} for c, p in entries]
    ents.sort(key=lambda e: e['threshold'])
    it['model']['entries'] = ents
    it['oversized_in_gui'] = True   # 1.21.6+: do not clip the 40x40 Item Shop button to its slot
    return jbytes(m), jbytes(it)


def patch_zip(path, out, entries):
    tmp = path + '.tmp'
    ours = set(VANILLA_FILES)
    with zipfile.ZipFile(path) as zin:
        models, items = patch_paper(zin.read('assets/minecraft/models/item/paper.json'),
                                    zin.read('assets/minecraft/items/paper.json'), entries)
        skip = {'assets/minecraft/models/item/paper.json', 'assets/minecraft/items/paper.json'}
        with zipfile.ZipFile(tmp, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as zout:
            for item in zin.infolist():
                n = item.filename
                if n in skip or n in ours or n.startswith(f'assets/{NS}/'):
                    continue
                zout.writestr(item, zin.read(n))
            zout.writestr('assets/minecraft/models/item/paper.json', models)
            zout.writestr('assets/minecraft/items/paper.json', items)
            for name, data in sorted(out.items()):
                zi = zipfile.ZipInfo(name, (2026, 12, 15, 0, 0, 0))
                zi.compress_type = zipfile.ZIP_DEFLATED
                zout.writestr(zi, data)
    shutil.move(tmp, path)


def verify(path):
    """Font files exist, ascent <= height, glyph sizes as declared; paper entries resolve; vanilla layout lines up."""
    bad = []
    with zipfile.ZipFile(path) as z:
        names = set(z.namelist())
        font = json.loads(z.read(FONT_PATH))
        seen = set()
        for p in font['providers']:
            if p['type'] != 'bitmap':
                continue
            f = p['file']
            ns, rel = f.split(':', 1)
            tp = f'assets/{ns}/textures/{rel}'
            if tp not in names:
                bad.append('missing font texture ' + tp)
                continue
            im = Image.open(io.BytesIO(z.read(tp)))
            if p['ascent'] > p['height']:
                bad.append(f'ascent > height in {f}')
            if im.height != p['height'] and not (rel.startswith('font/icon_') and im.height == 2 * p['height']):
                bad.append(f'height {p["height"]} != image {im.height} in {f}')
            for c in p['chars']:
                if c in seen:
                    bad.append(f'duplicate char {ord(c):X}')
                seen.add(c)
        m = json.loads(z.read('assets/minecraft/models/item/paper.json'))
        it = json.loads(z.read('assets/minecraft/items/paper.json'))
        vals = [o['predicate']['custom_model_data'] for o in m['overrides']]
        if vals != sorted(vals) or len(vals) != len(set(vals)):
            bad.append('paper overrides unsorted/duplicated')
        th = [e['threshold'] for e in it['model']['entries']]
        if th != sorted(th) or len(th) != len(set(th)):
            bad.append('items/paper.json unsorted/duplicated')
        models = [o['model'] for o in m['overrides'] if CMD_LO <= o['predicate']['custom_model_data'] < CMD_HI]
        models += [e['model']['model'] for e in it['model']['entries'] if CMD_LO <= e['threshold'] < CMD_HI]
        for mid in models:
            ns, p = mid.split(':', 1)
            mp = f'assets/{ns}/models/{p}.json'
            if mp not in names:
                bad.append('missing model ' + mp)
                continue
            for t in json.loads(z.read(mp)).get('textures', {}).values():
                tns, tpp = t.split(':', 1)
                if f'assets/{tns}/textures/{tpp}.png' not in names:
                    bad.append('missing texture ' + t)
        for f in VANILLA_FILES:
            if f not in names:
                bad.append('missing ' + f)
        if not it.get('oversized_in_gui'):
            bad.append('items/paper.json: oversized_in_gui missing (1.21.6+ clients clip the Item Shop button)')
        if os.path.exists(JAR):
            for ours_name, van in (('icon_gold', 'gold_ingot'), ('icon_diamond', 'diamond')):
                if z.read(TEXF + ours_name + '.png') != png_bytes(vanilla_icon(van)):
                    bad.append(f'{ours_name} is not the vanilla {van} texture')
        inv = Image.open(io.BytesIO(z.read(GUI + 'container/inventory.png'))).convert('RGBA')
        bad += check_layout(inv)
    return bad


def check_layout(inv):
    """Every vanilla slot's 16x16 item area is an opaque, flat cell of ours (no panel edge or seam runs through it)."""
    bad = []
    if inv.size != (256, 256):
        bad.append(f'inventory.png is {inv.size}, not 256x256')
    a = np.array(inv)
    for (x, y) in SLOTS_INVENTORY:
        cell = a[y:y + 16, x:x + 16]
        if (cell[..., 3] < 255).any():
            bad.append(f'slot ({x},{y}) not opaque')
        # outline colours must not run through an item area
        for col in (OR_OUT, RED_OUT, BLUE_OUT, HOT_OUT):
            if (np.all(cell[..., :3] == col, axis=-1)).any():
                bad.append(f'panel outline inside slot ({x},{y})')
    # the vanilla texture must agree with the slot list (its slot frames sit at x-1, y-1)
    if os.path.exists(JAR):
        van = np.array(Image.open(io.BytesIO(zipfile.ZipFile(JAR).read(
            'assets/minecraft/textures/gui/container/inventory.png'))).convert('RGBA'))
        for (x, y) in SLOTS_INVENTORY:
            if (x, y) == (154, 28):
                continue   # vanilla draws the result slot bigger (26x26 frame)
            if tuple(van[y, x, :3]) != (139, 139, 139):
                bad.append(f'vanilla has no slot at ({x},{y})')
    return bad


# ====================================================================== preview
def jar_img(path):
    return Image.open(io.BytesIO(zipfile.ZipFile(JAR).read(path))).convert('RGBA')


class Ascii:
    """The vanilla ASCII font from the client jar, for the preview only."""
    def __init__(self):
        self.img = jar_img('assets/minecraft/textures/font/ascii.png')
        self.w = {}
        for c in range(256):
            cx, cy = (c % 16) * 8, (c // 16) * 8
            wd = 0
            for x in range(8):
                if any(self.img.getpixel((cx + x, cy + y))[3] for y in range(8)):
                    wd = x + 1
            self.w[c] = 4 if c == 32 else wd + 1

    def draw(self, im, x, y, s, col, shadow=True):
        for pas in ((1, (col[0] // 4, col[1] // 4, col[2] // 4)), (0, col)) if shadow else ((0, col),):
            off, c = pas
            xx = x
            for ch in s:
                o = ord(ch)
                g = self.img.crop(((o % 16) * 8, (o // 16) * 8, (o % 16) * 8 + 8, (o // 16) * 8 + 8))
                tint = Image.new('RGBA', g.size, rgba(c))
                tint.putalpha(g.getchannel('A'))
                im.alpha_composite(tint, (xx + off, y + off))
                xx += self.w[o]
        return x + sum(self.w[ord(ch)] for ch in s)


def paste_glyph(im, g, x, y, shadow=False):
    if shadow:
        sh = Image.new('RGBA', g.size, (0, 0, 0, 0))
        a = np.array(g)
        s = a.copy()
        s[..., :3] = s[..., :3] // 4
        im.alpha_composite(Image.fromarray(s, 'RGBA'), (x + 1, y + 1))
    im.alpha_composite(g, (x, y))


def scaled(im, k):
    return im.resize((im.width * k, im.height * k), Image.NEAREST)


def ref(name, box=None):
    if not REFS:
        return None
    p = os.path.join(REFS, name)
    if not os.path.exists(p):
        return None
    im = Image.open(p).convert('RGBA')
    return im.crop(box) if box else im


def fit(im, h):
    return im.resize((max(1, round(im.width * h / im.height)), h), Image.LANCZOS)


def item_tex(name):
    try:
        return jar_img(f'assets/minecraft/textures/item/{name}.png')
    except KeyError:
        return Image.new('RGBA', (16, 16), (255, 0, 255, 255))


def preview(images):
    if not os.path.exists(JAR):
        print('preview skipped: no client jar at', JAR)
        return
    font = Ascii()
    K = 4
    rows = []

    # ---- 1. hotbar status (ref 01): hearts row right of the logo, gui width 200 around the centre
    gw, gh = 200, 60
    sc = Image.new('RGBA', (gw, gh), (52, 74, 140, 255))
    cx = gw // 2
    base = gh                                       # gui height
    try:
        z = zipfile.ZipFile(ZIP)
        hb = Image.open(io.BytesIO(z.read('assets/minecraft/textures/gui/sprites/hud/hotbar.png'))).convert('RGBA')
        sc.alpha_composite(hb, (cx - 91, base - 22))
        food = Image.open(io.BytesIO(z.read('assets/minecraft/textures/gui/sprites/hud/food_full.png'))).convert('RGBA')
        heart = Image.open(io.BytesIO(z.read('assets/minecraft/textures/gui/sprites/hud/heart/full.png'))).convert('RGBA')
        for i in range(10):
            sc.alpha_composite(food, (cx + 91 - 9 - 8 * i, base - 39))
            sc.alpha_composite(heart, (cx - 91 + 8 * i, base - 39))
        logo = Image.open(io.BytesIO(z.read('assets/mcc/textures/_fonts/team/aqua.png'))).convert('RGBA')
        sc.alpha_composite(logo.resize((16, 16), Image.NEAREST), (cx - 8, base - 53))
    except KeyError:
        pass
    # status line at centre + 10, glyph tops at gui height - 48 + 7 - ascent
    top = base - 48 + 7 - STATUS_ASCENT
    x = cx + 10 - 2
    sc.alpha_composite(images['status_gold'], (x, top))
    for i, d in enumerate('100'):
        sc.alpha_composite(images[f'status_digit_{d}'], (x + 38 - 5 * (3 - i) + 1, top))
    x = cx + 10 - 2 + 43
    sc.alpha_composite(images['status_diamond'], (x, top))
    sc.alpha_composite(images['status_digit_0'], (x + 38 - 5 + 1, top))
    ours = scaled(sc.crop((cx - 20, base - 60, cx + 100, base - 20)), K)
    rows.append(('Hotbar gold / diamond counters', ours, ref('01_hotbar_gold_diamond_hud.png', (420, 160, 890, 310))))

    # ---- 2. popups (refs 02, 09): subtitle scale 2
    # text at subtitle size 1, then x2 (the subtitle scale): the 16 px vanilla icons (font height 8) land 1:1
    pop = Image.new('RGBA', (90, 22), (60, 80, 120, 255))
    xg = font.draw(pop, 2, 2, '[+50 ', (255, 178, 26))
    font.draw(pop, xg + 9, 2, ']', (255, 178, 26))
    xd = font.draw(pop, 2, 12, '[-2 ', (255, 140, 140))
    font.draw(pop, xd + 9, 12, ']', (255, 140, 140))
    pop = scaled(pop, 2)
    paste_glyph(pop, images['icon_gold'], 2 * xg, 2 * (2 + 7 - 7), shadow=True)
    paste_glyph(pop, images['icon_diamond'], 2 * xd, 2 * (12 + 7 - 7), shadow=True)
    ours = scaled(pop, K)
    r2 = ref('02_gold_pickup_popup_plus50.webp', (820, 570, 1180, 670))
    r9 = ref('09_diamond_spent_popup_minus2.png', (200, 200, 520, 290))
    if r2 is not None and r9 is not None:
        both = Image.new('RGBA', (max(r2.width, r9.width), r2.height + r9.height + 6), (0, 0, 0, 0))
        both.alpha_composite(r2, (0, 0))
        both.alpha_composite(r9, (0, r2.height + 6))
        r2 = both
    rows.append(('Popups [+50 gold] / [-2 diamond] (title channel, subtitle)', ours, r2))

    # ---- 3. inventory, normal game and Sky Battle
    inv = images['inventory'].crop((0, 0, 176, 166))
    normal = inv.copy()
    font.draw(normal, 97, 8, 'Crafting', (64, 64, 64), shadow=False)
    normal.alpha_composite(images['recipe_False'], (104, 61))
    for n, (x, y) in zip(('helmet', 'chestplate', 'leggings', 'boots'), [(8, 8 + 18 * i) for i in range(4)]):
        normal.alpha_composite(images['slot_' + n], (x, y))
    normal.alpha_composite(images['slot_shield'], (77, 62))
    for (x, y), it in zip([(8 + 18 * c, 142) for c in range(9)],
                          ['wooden_sword', 'snowball', None, 'golden_apple', None, None, None, 'cooked_beef', 'iron_pickaxe']):
        if it:
            normal.alpha_composite(item_tex(it), (x, y))
    sky = normal.copy()
    btn = images['cart']
    sky.alpha_composite(btn, (96, 15))
    rows.append(('Player inventory, every game (2x2 grid) | Sky Battle (Item Shop button)',
                 scaled(_side(normal, sky), K), ref('03_inventory_crafting_area_shop_button.webp', (60, 105, 860, 860))))

    # ---- 4. Skymart
    skm = images['skymart'].copy()
    font.draw(skm, 8, SK_H - 94, 'Inventory', (64, 64, 64), shadow=False)
    items = ['golden_sword', 'chainmail_chestplate', 'chainmail_leggings', 'chainmail_boots', 'diamond_pickaxe']
    for s, it in zip(SK_UPGRADES, items):
        skm.alpha_composite(item_tex(it), (8 + 18 * (s % 9), 18 + 18 * (s // 9)))
    for s, it in zip(SK_HATS, ['leather_helmet', 'golden_helmet', 'iron_helmet']):
        skm.alpha_composite(item_tex(it), (8 + 18 * (s % 9), 18 + 18 * (s // 9)))
    for s, it in zip(SK_ITEMS, ['bow', 'fishing_rod', 'crossbow_standby', 'arrow']):
        skm.alpha_composite(item_tex(it), (8 + 18 * (s % 9), 18 + 18 * (s // 9)))
    for c, it in enumerate(['wooden_sword', 'snowball', None, 'golden_apple', None, None, None, 'cooked_beef', 'iron_pickaxe']):
        if it:
            skm.alpha_composite(item_tex(it), (8 + 18 * c, 18 * 5 + 31 + 58))
    # tooltip like refs 06/07: name, MCC's upgrade sentence (owner 2026-12-15), cost, the buy line
    yel, wht = (255, 226, 74), (255, 255, 255)
    tip = Image.new('RGBA', (190, 80), (16, 0, 16, 240))
    font.draw(tip, 4, 4, 'Stone Sword', wht)
    xx = font.draw(tip, 4, 18, 'Upgrades your ', yel)
    xx = font.draw(tip, xx, 18, 'Golden Sword', wht)
    font.draw(tip, xx, 18, ' into a', yel)
    xx = font.draw(tip, 4, 28, 'Stone Sword', wht)
    font.draw(tip, xx, 28, '.', yel)
    xx = font.draw(tip, 4, 48, 'Cost: ', (170, 170, 170))
    xx = font.draw(tip, xx, 48, '240', (85, 255, 85))
    xi = font.draw(tip, xx, 48, '/80 ', wht)
    font.draw(tip, 4, 66, '> Left-Click to Buy', yel)
    sk_with_tip = Image.new('RGBA', (120 + 190, SK_H), (0, 0, 0, 0))
    sk_with_tip.alpha_composite(skm, (0, 0))
    sk_with_tip.alpha_composite(tip, (120, 40))
    sk_with_tip = scaled(sk_with_tip, 2)              # gui x2: the vanilla icon (font height 8) lands 1:1
    paste_glyph(sk_with_tip, images['icon_gold'], 2 * (120 + xi), 2 * (40 + 48 - 0), shadow=True)
    rows.append(('Skymart (9x5 menu, title glyph) + upgrade tooltip', scaled(sk_with_tip, K // 2),
                 ref('07_skymart_sword_tooltip.webp', (170, 120, 1380, 1040))))

    # ---- 5. banners
    bs = Image.new('RGBA', (240, 40), (70, 90, 140, 255))
    s_im = images['banner_shrink_r1'].crop((0, 0, 112, 32))
    l_im = images['banner_lower_r1'].crop((0, 0, 112, 32))
    paste_glyph(bs, s_im, 4, 4, shadow=True)
    paste_glyph(bs, l_im, 124, 4, shadow=True)
    r8 = ref('08_border_shrinking_banner_and_hud.webp', (725, 85, 1275, 255))
    r10 = ref('10_border_lowering_banner.png', (30, 30, 620, 200))
    if r8 is not None and r10 is not None:
        both = Image.new('RGBA', (r8.width + r10.width + 10, max(r8.height, r10.height)), (0, 0, 0, 0))
        both.alpha_composite(r8, (0, 0))
        both.alpha_composite(r10, (r8.width + 10, 0))
        r8 = both
    rows.append(('Border banners (boss-bar row glyphs, top centre)', scaled(bs, K), r8))

    # ---- sheet
    pad = 16
    width = max(o.width + (fit(r, o.height).width if r is not None else 0) + 3 * pad for _, o, r in rows)
    height = sum(o.height + 2 * pad + 14 for _, o, _ in rows)
    sheet = Image.new('RGBA', (width, height), (24, 24, 30, 255))
    y = 0
    for title, o, r in rows:
        font_title = Image.new('RGBA', (len(title) * 6 + 8, 10), (0, 0, 0, 0))
        font.draw(font_title, 0, 0, title, (255, 255, 255))
        sheet.alpha_composite(scaled(font_title, 2), (pad, y + 4))
        y += 24
        sheet.alpha_composite(o, (pad, y + pad // 2))
        if r is not None:
            sheet.alpha_composite(fit(r, o.height), (o.width + 2 * pad, y + pad // 2))
        y += o.height + pad + 4
    os.makedirs(os.path.dirname(PREVIEW), exist_ok=True)
    sheet.convert('RGB').save(PREVIEW, optimize=True)


def _side(a, b):
    im = Image.new('RGBA', (a.width + b.width + 8, max(a.height, b.height)), (0, 0, 0, 0))
    im.alpha_composite(a, (0, 0))
    im.alpha_composite(b, (a.width + 8, 0))
    return im


def main():
    out, images, entries = build()
    preview(images)
    if '--write' in sys.argv:
        patch_zip(ZIP, out, entries)
        bad = verify(ZIP)
        target = ZIP
    else:
        tmpdir = tempfile.mkdtemp()
        target = os.path.join(tmpdir, 'check.zip')
        shutil.copyfile(ZIP, target)
        patch_zip(target, out, entries)
        bad = verify(target)
        shutil.rmtree(tmpdir, ignore_errors=True)
    print(f'skybattle hud: {len(out)} files, paper CMD {CMD_LO}-{CMD_HI - 1} ({len(entries)} used), font {NS}:sky')
    print('preview:', PREVIEW)
    print('zip:', target if '--write' in sys.argv else 'checked on a temp copy (run with --write to patch the live zip)')
    print('validation:', 'OK' if not bad else bad)
    return 1 if bad else 0


if __name__ == '__main__':
    sys.exit(main())
