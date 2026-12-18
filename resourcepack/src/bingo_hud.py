"""owner 2026-12-18 ("Have a look at the mcc bingo card and try to copy it ... Like this but in the bottom right"): MCC's
Bingo card as a permanent HUD element in the bottom-right corner (game-plugins/Bingo CardHud.java draws it as the name of
an invisible per-player boss bar; the HUD text shader moves it, overlay_hud.py HUD_GLSL).

    python resourcepack/src/bingo_hud.py                 build + checks (nothing written)
    python resourcepack/src/bingo_hud.py --out DIR       write the entries into DIR (dry run)
    python resourcepack/src/bingo_hud.py --write         patch plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip
    python resourcepack/src/bingo_hud.py --preview DIR [--ref PNG]
                                                         mock screenshots from the Bingo test's sample card
                                                         (game-plugins/Bingo/target/card_hud_sample.txt, written by
                                                         CardHudTest during `mvn package`): hud2_preview_s2.png /
                                                         hud2_preview_s3.png (1920x1080, GUI scale 2 / 3),
                                                         hud2_closeup.png (4x) and, with --ref, hud2_compare.png

MCC's card (owner's refs): the vanilla map background as a parchment frame, a 5 x 5 grid of slate cells on a navy
backing, per item square the real item texture (16 px at 2x) with its name in small white text under it, per challenge
square the challenge as centred text over a faint icon, a yellow bar along the top of every square for the coins still
on it, and a dark square with a big green check once your team has it. Header: the player's face in a ring of the team
colour and the name on a dark label.

Units: one card unit = one screen px at 1920 px wide (any GUI scale). The frame is 441 x 441 units (23 % of a 1080p
screen, MCC's card in the owner's 1080p footage). Pixels come from vanilla 1.21.1 textures (local client jar:
map_background.png, font/ascii.png, item / block textures via game-plugins/Bingo/tools/make_card_icons.py) or are drawn
here (cells, bar, check, ring, label).

Font mcmbingo:card. Every card glyph has ascent 7 (its top on the boss bar text line); the shader tells a glyph's top
vertices from its bottom ones by the row (y = 3 + 19 k) and gets the height from the bottom vertex's offset mod 19
(HEIGHTS: each height has its own residue). Colour R 252, G = y & 255, B = 200 + (y >> 8): y = the glyph's top inside
the card; x comes from the pen (CardHud: the line's net advance is 0, so the pen starts at the screen centre = card x
HALF).
  E000+i   frame tiles 147 x 147 (3 x 3)            E010 cell, E011 done cell, E012+t Lockout claim (team t, 11)
  E020/21  check / cross 33 x 28                    E030+t ring 40 x 40 (team t; 10 = no team)
  E040/41  label caps 3 x 16, E048+k label 2^k x 16 E0F0+r face row r (3 x 7: a 3 x 3 pixel), see FACE_LIFT
  E100+n   coin bar, n of 67 px yellow (67 x 7)     E200+c / E280+c text / its shadow (ascii.png chars 32..127)
  E300+c / E380+c  bold text / its shadow           E800+i / EC00+i item icon i of card_icons.txt 32 x 32 / faint
  F000+k / F010+k  spaces +2^k / -2^k (k 0..9)
(text codepoint = base + char - 32.) Face pixels keep their own colour (the player's skin, from McmFx.head): they are
told apart by position instead, row r FACE_LIFT + 256 r px below the boss bar row (their shadow, 1 px lower, is hidden).
Also assets/mcmbingo/card_icons.txt: the icon index the glyphs were made from (CardHud turns the card off when the
plugin's index differs, so a stale pack never shows wrong icons).
"""
import io
import json
import math
import os
import re
import sys
import zipfile

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, HERE)
LIVE = os.path.join(REPO, 'plugins', 'MinecraftMondayCore', 'pack', 'BlockShowdown_Pack.zip')
JAR = os.path.join(os.path.expanduser('~'), 'AppData', 'Roaming', '.minecraft', 'versions', '1.21.1', '1.21.1.jar')
BINGO = os.path.join(REPO, 'game-plugins', 'Bingo')
ICONS_TXT = os.path.join(BINGO, 'src', 'main', 'resources', 'card_icons.txt')
SAMPLE = os.path.join(BINGO, 'target', 'card_hud_sample.txt')
CARD_HUD_JAVA = os.path.join(BINGO, 'src', 'main', 'java', 'com', 'mcm', 'games', 'bingo', 'CardHud.java')
NS = 'mcmbingo'

# ---------------------------------------------------------------- layout, card units (CardHud.java has the same numbers)
FRAME = 441                      # the parchment frame (63 map-background texels x 7)
BACK0, BACK = 23, 395            # navy backing of the grid
CELL0, CELL, PITCH = 27, 75, 78  # first square, square size, square + gap
BAR_X, BAR_Y, BAR_W, BAR_H = 4, 3, 67, 3
ICON = 32
TILE = 147                       # frame tiles (glyphs are at most 256 px: the font atlas page size)
HALF = 221                       # card x of the pen at the line start (screen centre)
MARGIN = 4                       # from the right and bottom screen edges
REF_W = 1920.0                   # one card unit = one screen px at this screen width
SIDEBAR_BOTTOM = 46              # the card stays below gui height / 2 + 46: a 15-row vanilla sidebar ends at + 45
HOTBAR_CLEAR = 122               # ... and right of centre + 122 (hotbar, right-hand offhand slot)
FACE_X, FACE_Y, FACE_PX = 10, 10, 3
RING_X, RING_Y, RING = 2, 2, 40
LABEL_X, LABEL_Y, LABEL_H = 36, 5, 16
MARK_R, B0 = 252, 200
FACE_LIFT = 16384
FACE_GLYPH_H = 7
# glyph heights; each has its own residue mod 19 (the shader's height lookup, overlay_hud.py HUD_GLSL)
HEIGHTS = {'text': 8, 'bar': 7, 'icon': 32, 'cell': 75, 'frame': TILE, 'mark': 28, 'ring': RING, 'label': LABEL_H}

TEAM_RGB = [0xC83232, 0xE07B1A, 0xD8C21E, 0x6CC22E, 0x2E7D2E, 0x1F9C9C, 0x4FB3E6, 0x2F4FC8, 0x8A3FC0, 0xE07AB0, 0x9A9A9A]

# colours sampled from the owner's MCC close-up (107.png)
CELL_RGB = (40, 66, 81)
DONE_RGB = (39, 32, 48)
NAVY = (24, 31, 50)
OUTLINE = (74, 107, 151)
BAR_RGB = (238, 236, 108)
TRACK_RGB = (30, 36, 50)
TEXT_SHADOW = (63, 63, 63)
LABEL_RGB = (44, 45, 52)
FAINT = 0.22                     # challenge icons: this much of the icon over the cell colour

CHECK = [   # 11 x 9 pixels at 3 units (MCC: a pixel-art check, bright green, darker underside, dark outline)
    '........KKK',
    '.......KGGK',
    '......KGGDK',
    'KKK..KGGDK.',
    'KGGKKGGDK..',
    'KDGGGGDK...',
    '.KDGGDK....',
    '..KDDK.....',
    '...KK......',
]
CHECK_PAL = {'K': (14, 46, 14, 255), 'G': (72, 214, 64, 255), 'D': (40, 150, 40, 255)}
CROSS = [
    'KKK.....KKK',
    'KWWK...KWWK',
    '.KWWK.KWWK.',
    '..KWWKWWK..',
    '...KWWWK...',
    '..KWWKWWK..',
    '.KWWK.KWWK.',
    'KWWK...KWWK',
    'KKK.....KKK',
]
CROSS_PAL = {'K': (40, 8, 8, 255), 'W': (235, 235, 235, 255)}


def png(img):
    b = io.BytesIO()
    img.save(b, 'PNG', optimize=True)
    return b.getvalue()


def jd(o):
    return (json.dumps(o, indent=1, ensure_ascii=True) + '\n').encode()


def rgb(h, a=255):
    return ((h >> 16) & 255, (h >> 8) & 255, h & 255, a)


def pin(im):
    """1/255 alpha in the top-right pixel when it is empty: the client measures the full width (advance = width + 1);
    the text fragment shader drops it (alpha < 0.1)."""
    im = im.copy()
    if im.getpixel((im.width - 1, 0))[3] == 0:
        im.putpixel((im.width - 1, 0), (0, 0, 0, 1))
    return im


def mask(rows, pal, scale=1):
    h, w = len(rows), max(len(r) for r in rows)
    im = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            if c != '.':
                im.putpixel((x, y), pal[c])
    return im.resize((w * scale, h * scale), Image.NEAREST)


_JAR = None


def jar():
    global _JAR
    if _JAR is None:
        _JAR = zipfile.ZipFile(JAR)
    return _JAR


# ====================================================================== glyph art
def frame_image(vj):
    """The vanilla map background (64 x 64; its middle row and column dropped: 63 texels) at 7 units per texel, with the
    grid's navy backing and MCC's light blue outline."""
    mb = np.array(Image.open(io.BytesIO(vj.read('assets/minecraft/textures/map/map_background.png'))).convert('RGBA'))
    mb = np.delete(np.delete(mb, 32, axis=0), 32, axis=1)
    im = Image.fromarray(mb, 'RGBA').resize((FRAME, FRAME), Image.NEAREST)
    d = ImageDraw.Draw(im)
    d.rectangle((BACK0, BACK0, BACK0 + BACK - 1, BACK0 + BACK - 1), fill=OUTLINE + (255,))
    d.rectangle((BACK0 + 2, BACK0 + 2, BACK0 + BACK - 3, BACK0 + BACK - 3), fill=NAVY + (255,))
    return im


def cell(fill):
    return Image.new('RGBA', (CELL, CELL), tuple(fill) + (255,))


def claim_cell(team_rgb):
    t = rgb(team_rgb)
    return cell(tuple(int(DONE_RGB[i] * 0.45 + t[i] * 0.55) for i in range(3)))


def bar(n):
    im = Image.new('RGBA', (BAR_W, HEIGHTS['bar']), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rectangle((0, 0, BAR_W - 1, BAR_H - 1), fill=TRACK_RGB + (255,))
    if n > 0:
        d.rectangle((0, 0, n - 1, BAR_H - 1), fill=BAR_RGB + (255,))
    return im


def mark(rows, pal):
    m = mask(rows, pal, 3)                       # 33 x 27
    im = Image.new('RGBA', (33, HEIGHTS['mark']), (0, 0, 0, 0))
    im.alpha_composite(m, (0, 0))
    return im


def ring(team_rgb):
    """MCC's round badge: a ring in the team colour (light inner edge) around a dark disc; the face goes inside."""
    S = 8
    big = Image.new('RGBA', (RING * S, RING * S), (0, 0, 0, 0))
    d = ImageDraw.Draw(big)
    t = rgb(team_rgb)
    lite = tuple(min(255, int(t[i] * 0.45 + 255 * 0.55)) for i in range(3)) + (255,)
    d.ellipse((0, 0, RING * S - 1, RING * S - 1), fill=t)
    d.ellipse((3 * S, 3 * S, (RING - 3) * S - 1, (RING - 3) * S - 1), fill=lite)
    d.ellipse((4 * S, 4 * S, (RING - 4) * S - 1, (RING - 4) * S - 1), fill=(22, 24, 30, 255))
    small = big.resize((RING, RING), Image.BOX)
    a = np.array(small)
    a[:, :, 3] = np.where(a[:, :, 3] >= 128, 255, 0)     # hard edge (the text shader has no soft alpha edge)
    return Image.fromarray(a, 'RGBA')


def label_piece(kind, w=0):
    """The name label: dark, 1 px rounded corners. kind 'l' / 'r' = 3 px caps, 'm' = a w px middle piece."""
    if kind == 'm':
        return Image.new('RGBA', (w, LABEL_H), LABEL_RGB + (255,))
    im = Image.new('RGBA', (3, LABEL_H), LABEL_RGB + (255,))
    for p in ([(0, 0), (0, LABEL_H - 1)] if kind == 'l' else [(2, 0), (2, LABEL_H - 1)]):
        im.putpixel(p, (0, 0, 0, 0))
    return im


def face_glyph():
    im = Image.new('RGBA', (FACE_PX, FACE_GLYPH_H), (0, 0, 0, 0))
    ImageDraw.Draw(im).rectangle((0, 0, FACE_PX - 1, FACE_PX - 1), fill=(255, 255, 255, 255))
    return im


def ascii_sheets(vj):
    """Rows 2..7 (chars 32..127) of vanilla ascii.png: plain, shadow (25 % grey), bold (+1 px, like vanilla bold)."""
    a = Image.open(io.BytesIO(vj.read('assets/minecraft/textures/font/ascii.png'))).convert('RGBA').crop((0, 16, 128, 64))
    arr = np.array(a)
    white = arr.copy()
    white[:, :, :3] = 255
    shadow = arr.copy()
    shadow[:, :, :3] = TEXT_SHADOW
    bold = white.copy()
    for c in range(16):
        cellv = white[:, c * 8:(c + 1) * 8]
        b = cellv.copy()
        b[:, 1:] = np.maximum(b[:, 1:], cellv[:, :-1])
        bold[:, c * 8:(c + 1) * 8] = b
    bold_shadow = bold.copy()
    bold_shadow[:, :, :3] = TEXT_SHADOW
    return [Image.fromarray(x, 'RGBA') for x in (white, shadow, bold, bold_shadow)]


def widths(sheet):
    """Pixel width of each char 32..127 (rightmost column with alpha), as the client measures bitmap glyphs."""
    a = np.array(sheet)[:, :, 3]
    out = []
    for c in range(32, 128):
        r, col = (c - 32) // 16, c % 16
        cellv = a[r * 8:(r + 1) * 8, col * 8:(col + 1) * 8]
        cols = np.nonzero(cellv.max(axis=0))[0]
        out.append(int(cols.max()) + 1 if len(cols) else 0)
    return out


# ---------------------------------------------------------------- item icons, 32 px (the inventory look)
def icon_entries():
    entries = []
    for line in open(ICONS_TXT, encoding='utf-8').read().split('\n'):
        p = line.strip().split(' ')
        if len(p) == 2:
            entries.append((p[0], int(p[1])))
    return entries


def iso32(top, left, right, size=ICON):
    """The inventory cube at `size` px, sampled per pixel centre from the 16 px face textures (nearest, like the game):
    top face lit, left 80 %, right 60 % (make_card_icons.iso, inverse mapped so it stays crisp)."""
    out = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    px = out.load()
    s = size / 2.0
    c = math.cos(math.radians(30))
    cx = size / 2.0
    tp, lp, rp = top.load(), left.load(), right.load()

    def tex(p, u, v, shade):
        col = p[min(15, max(0, int(u * 16))), min(15, max(0, int(v * 16)))]
        return None if col[3] == 0 else (int(col[0] * shade), int(col[1] * shade), int(col[2] * shade), 255)

    for Y in range(size):
        for X in range(size):
            x_, y_ = X + 0.5, Y + 0.5
            d = (x_ - cx) / (s * c)
            col = None
            sm = y_ / (0.5 * s)              # top face (y = 1): x - z = d, x + z = sm
            xt, zt = (sm + d) / 2, (sm - d) / 2
            if 0 <= xt <= 1 and 0 <= zt <= 1:
                col = tex(tp, xt, zt, 1.0)
            if col is None:
                xl = d + 1                   # left face (z = 1)
                yl = (s + (xl + 1) * s / 2 - y_) / s
                if 0 <= xl <= 1 and 0 <= yl <= 1:
                    col = tex(lp, xl, 1 - yl, 0.8)
            if col is None:
                zr = 1 - d                   # right face (x = 1)
                yr = (s + (1 + zr) * s / 2 - y_) / s
                if 0 <= zr <= 1 and 0 <= yr <= 1:
                    col = tex(rp, 1 - zr, 1 - yr, 0.6)
            if col is not None:
                px[X, Y] = col
    return out


def icon32(mci, item):
    """32 px card icon: flat item sprites at exactly 2x (every texel 2 x 2), full blocks as the inventory cube."""
    m = mci.model('item/' + item)
    if m is None:
        return None
    tex, parents = mci.chain('item/' + item)
    if 'layer0' not in tex:
        if item == 'grass_block':
            top = mci.tex_tinted('block/grass_block_top', item)
            side = mci.texture('block/grass_block_side').copy()
            side.alpha_composite(mci.tint(mci.texture('block/grass_block_side_overlay'), mci.GRASS))
            return iso32(top, side, side)
        if any(p in mci.CUBE_PARENTS for p in parents):
            top = tex.get('top') or tex.get('end') or tex.get('all') or tex.get('up') or tex.get('particle')
            side = tex.get('side') or tex.get('all') or tex.get('north') or tex.get('particle')
            front = tex.get('front') or side
            t, l, r = mci.tex_tinted(top, item), mci.tex_tinted(front, item), mci.tex_tinted(side, item)
            if t and l and r:
                return iso32(t, l, r)
    im = mci.icon(item)
    return None if im is None else im.resize((ICON, ICON), Image.NEAREST)


_ICONS = None


def icons(entries):
    global _ICONS
    if _ICONS is not None:
        return _ICONS
    import importlib
    sys.path.insert(0, os.path.join(BINGO, 'tools'))
    mci = importlib.import_module('make_card_icons')
    out = {}
    for name, i in entries:
        im = icon32(mci, name.lower())
        out[i] = im if im is not None else Image.new('RGBA', (ICON, ICON), (0, 0, 0, 0))
    _ICONS = out
    return out


def faint(im):
    a = np.array(im).astype(float)
    out = np.zeros_like(a)
    on = a[:, :, 3] > 0
    for k in range(3):
        out[:, :, k] = np.where(on, CELL_RGB[k] * (1 - FAINT) + a[:, :, k] * FAINT, 0)
    out[:, :, 3] = np.where(on, 255, 0)
    return Image.fromarray(out.astype(np.uint8), 'RGBA')


def sheet(cells, size, first, per_row=16):
    """Font sheet of size x size cells, codepoints first + index (blank where there is no cell)."""
    count = max(cells) + 1
    rows = (count + per_row - 1) // per_row
    im = Image.new('RGBA', (per_row * size, rows * size), (0, 0, 0, 0))
    for i, c in cells.items():
        im.paste(pin(c), ((i % per_row) * size, (i // per_row) * size))
    chars = [''.join(chr(first + r * per_row + k) if r * per_row + k in cells else '\u0000' for k in range(per_row)) for r in range(rows)]
    return im, chars


# ====================================================================== build
def build():
    vj = jar()
    out, glyphs = {}, {}     # glyphs: codepoint -> (image, height, ascent)

    def tex(name, im):
        out[f'assets/{NS}/textures/font/card/{name}.png'] = png(im)
        return f'{NS}:font/card/{name}.png'

    prov = [{'type': 'space', 'advances': {**{chr(0xF000 + k): 1 << k for k in range(10)},
                                           **{chr(0xF010 + k): -(1 << k) for k in range(10)}}}]

    def add(cp, name, im, ascent=7):
        im = pin(im)
        glyphs[cp] = (im, im.height, ascent)
        prov.append({'type': 'bitmap', 'file': tex(name, im), 'ascent': ascent, 'height': im.height, 'chars': [chr(cp)]})

    fr = frame_image(vj)
    for i in range(9):
        add(0xE000 + i, f'frame_{i}', fr.crop(((i % 3) * TILE, (i // 3) * TILE, (i % 3 + 1) * TILE, (i // 3 + 1) * TILE)))
    add(0xE010, 'cell', cell(CELL_RGB))
    add(0xE011, 'cell_done', cell(DONE_RGB))
    for t, h in enumerate(TEAM_RGB):
        add(0xE012 + t, f'cell_claim_{t}', claim_cell(h))
    add(0xE020, 'check', mark(CHECK, CHECK_PAL))
    add(0xE021, 'cross', mark(CROSS, CROSS_PAL))
    for t, h in enumerate(TEAM_RGB):
        add(0xE030 + t, f'ring_{t}', ring(h))
    add(0xE040, 'label_l', label_piece('l'))
    add(0xE041, 'label_r', label_piece('r'))
    for k in range(8):
        add(0xE048 + k, f'label_{1 << k}', label_piece('m', 1 << k))
    for r in range(8):
        add(0xE0F0 + r, 'face', face_glyph(), ascent=7 - FACE_LIFT - 256 * r)
    for n in range(BAR_W + 1):
        add(0xE100 + n, f'bar_{n}', bar(n))
    # text: vanilla ascii, 8 px rows -> 8 units (one font pixel = one unit = one screen px at 1080p)
    sheets = ascii_sheets(vj)
    for base, name, sh in ((0xE200, 'text', sheets[0]), (0xE280, 'text_shadow', sheets[1]),
                           (0xE300, 'bold', sheets[2]), (0xE380, 'bold_shadow', sheets[3])):
        chars = [''.join(chr(base + r * 16 + k) for k in range(16)) for r in range(6)]
        prov.append({'type': 'bitmap', 'file': tex(name, sh), 'ascent': 7, 'height': 8, 'chars': chars})
        for r in range(6):
            for k in range(16):
                glyphs[base + r * 16 + k] = (sh.crop((k * 8, r * 8, k * 8 + 8, r * 8 + 8)), 8, 7)
    entries = icon_entries()
    ic = icons(entries)
    for base, name, cells in ((0xE800, 'icons', ic), (0xEC00, 'icons_faint', {i: faint(im) for i, im in ic.items()})):
        sh, chars = sheet(cells, ICON, base)
        prov.append({'type': 'bitmap', 'file': tex(name, sh), 'ascent': 7, 'height': ICON, 'chars': chars})
        for i, c in cells.items():
            glyphs[base + i] = (pin(c), ICON, 7)
    out[f'assets/{NS}/font/card.json'] = jd({'providers': prov})
    with open(ICONS_TXT, 'rb') as f:
        out[f'assets/{NS}/card_icons.txt'] = f.read()
    return out, glyphs, prov, sheets


def checks(glyphs, prov, sheets):
    import overlay_hud as oh
    ok = True

    def check_(cond, what):
        nonlocal ok
        print(('  ok   ' if cond else '  FAIL ') + what)
        ok &= bool(cond)

    res = {h % 19 for h in HEIGHTS.values()}
    check_(len(res) == len(HEIGHTS) and 0 not in res, f'glyph heights have distinct non-zero residues mod 19: {sorted(HEIGHTS.values())}')
    card = [g for g in glyphs.values() if g[2] == 7]
    check_(all(g[1] in HEIGHTS.values() for g in card), "every card glyph has one of the shader's heights")
    check_(all(g[0].width <= 256 and g[0].height <= 256 for g in glyphs.values()), 'every glyph fits a 256 px font atlas page')
    check_(all(e['ascent'] <= e['height'] for e in prov if e['type'] == 'bitmap'), 'ascent <= height everywhere (the client rejects more)')
    check_(glyphs[0xE010][0].size == (CELL, CELL) and glyphs[0xE100][0].size == (BAR_W, 7), 'cell 75 x 75, bar 67 x 7')
    check_(CELL0 + 4 * PITCH + CELL + 4 == BACK0 + BACK and BACK0 + BACK + BACK0 == FRAME, 'grid: 4 px navy edge, 3 px gaps, centred in the frame')
    check_(all(glyphs[0xE800 + i][0].size == (ICON, ICON) for _, i in icon_entries()), f'{len(icon_entries())} icons at 32 px')
    src = open(CARD_HUD_JAVA, encoding='utf-8').read()
    for name, val in (('FRAME', FRAME), ('CELL0', CELL0), ('CELL', CELL), ('PITCH', PITCH), ('BAR_X', BAR_X), ('BAR_Y', BAR_Y),
                      ('BAR_W', BAR_W), ('ICON', ICON), ('HALF', HALF), ('FACE_X', FACE_X), ('FACE_Y', FACE_Y), ('FACE_PX', FACE_PX),
                      ('RING_X', RING_X), ('RING_Y', RING_Y), ('LABEL_X', LABEL_X), ('LABEL_Y', LABEL_Y), ('TILE', TILE)):
        check_(re.search(rf'\b{name} = {val}\b', src) is not None, f'CardHud.{name} = {val}')
    w = widths(sheets[0])
    m = re.search(r'TEXT_W = "([0-9]+)"', src)
    check_(m is not None and [int(ch) for ch in m.group(1)] == w, 'CardHud.TEXT_W = the ascii.png glyph widths (chars 32..127)')
    g = oh.HUD_GLSL
    for want in (f'c.r == {MARK_R}', f'c.b - {B0}', f'{FACE_LIFT}.0', f'{REF_W:.1f}', f'{FRAME + MARGIN}.0', f'{HALF}.0',
                 f'gh * 0.5 - {SIDEBAR_BOTTOM}.0', f'cx - {HOTBAR_CLEAR}.0', f'{FACE_Y}.0 + {FACE_PX}.0 * r'):
        check_(want in g, f'overlay_hud.py HUD_GLSL has the card: {want!r}')
    for name, h in HEIGHTS.items():
        check_(f'k == {h % 19}) return {h}.0' in g, f'HUD_GLSL height lookup: residue {h % 19} -> {h} ({name})')
    return ok


# ====================================================================== layout maths (mirror of HUD_GLSL, for previews / checks)
def card_place(gw, gh):
    """GUI px: (card left, card top, GUI px per card unit), as the shader computes them."""
    giw = math.ceil(gw - 0.01)
    cx = giw // 2
    f = min(gw / REF_W, (gh * 0.5 - SIDEBAR_BOTTOM) / (FRAME + MARGIN), (gw - cx - HOTBAR_CLEAR) / (FRAME + MARGIN))
    return gw - (FRAME + MARGIN) * f, gh - (FRAME + MARGIN) * f, f


def advance(cp, glyphs, prov):
    for e in prov:
        if e['type'] == 'space' and chr(cp) in e['advances']:
            return e['advances'][chr(cp)], None
    im, h, asc = glyphs[cp]
    a = np.array(im)[:, :, 3]
    cols = np.nonzero(a.max(axis=0))[0]
    return (int(cols.max()) + 1 if len(cols) else 0) + 1, (im, h, asc)


def card_quads(sample, glyphs, prov, gw, gh, row=1):
    """The client and the shader step by step: the boss bar line (row `row`, net advance 0: starts at the centre), each
    glyph's quad, then HUD_GLSL's move. Returns [(image, x, y, w, h, tint)] in GUI px."""
    giw = math.ceil(gw - 0.01)
    cx = giw // 2
    line_y = 3 + 19 * row
    bx, by, f = card_place(gw, gh)
    quads = []
    pen = cx
    for line in open(sample, encoding='utf-8').read().split('\n'):
        p = line.split()
        if not p:
            continue
        col = int(p[0], 16)
        r, g, b = (col >> 16) & 255, (col >> 8) & 255, col & 255
        for hx in p[1:]:
            cp = int(hx, 16)
            adv, gl = advance(cp, glyphs, prov)
            if gl is not None:
                im, h, asc = gl
                top = line_y + 7 - asc
                X = pen - cx + HALF
                if top > 12000:                                  # face pixel: own colour, row from the lift
                    v = top - FACE_LIFT
                    rr = v // 256
                    assert v - 256 * rr == line_y
                    Y = FACE_Y + FACE_PX * rr
                    tint = (r, g, b)
                else:
                    assert r == MARK_R and B0 <= b <= B0 + 1 and top == line_y and h in HEIGHTS.values(), (hex(cp), r, g, b)
                    Y = g + 256 * (b - B0)
                    tint = None
                quads.append((im, bx + f * X, by + f * Y, f * im.width, f * h, tint))
            pen += adv
    assert pen == cx, f'net advance {pen - cx}, must be 0'
    return quads, (bx, by, f)


def paint(canvas, quads, S):
    """Draws the quads onto a screen-px canvas at GUI scale S, nearest sampling at pixel centres like the GPU."""
    W, H = canvas.size
    for im, x, y, w, h, tint in quads:
        src = np.array(im).copy()
        if tint is not None:
            for k in range(3):
                src[:, :, k] = (src[:, :, k].astype(int) * tint[k] // 255).astype(np.uint8)
        x0, y0, x1, y1 = x * S, y * S, (x + w) * S, (y + h) * S
        X0, Y0 = max(0, int(math.ceil(x0 - 0.5))), max(0, int(math.ceil(y0 - 0.5)))
        X1, Y1 = min(W, int(math.ceil(x1 - 0.5))), min(H, int(math.ceil(y1 - 0.5)))
        if X1 <= X0 or Y1 <= Y0:
            continue
        xs = ((np.arange(X0, X1) + 0.5 - x0) / (x1 - x0) * src.shape[1]).astype(int).clip(0, src.shape[1] - 1)
        ys = ((np.arange(Y0, Y1) + 0.5 - y0) / (y1 - y0) * src.shape[0]).astype(int).clip(0, src.shape[0] - 1)
        patch = src[ys][:, xs].copy()
        patch[patch[:, :, 3] < 26] = 0                           # the text fragment shader's alpha < 0.1 discard
        canvas.alpha_composite(Image.fromarray(patch, 'RGBA'), (X0, Y0))


# ====================================================================== preview
def scene(W, H):
    """A plain Minecraft-ish backdrop (sky, hills, grass) so the card is seen over the world."""
    a = np.zeros((H, W, 4), np.uint8)
    a[:, :, 3] = 255
    yy = np.arange(H)[:, None] / H + np.zeros((1, W))
    xx = np.arange(W)[None, :] / W + np.zeros((H, 1))
    hill = 0.55 + 0.06 * np.sin(xx * 9) + 0.03 * np.sin(xx * 23 + 1)
    sky = yy < hill
    rng = np.random.default_rng(3)
    blk = (rng.random(((H + 31) // 32, (W + 31) // 32)) * 18).astype(np.int16)
    noise = np.kron(blk, np.ones((32, 32), np.int16))[:H, :W]
    a[:, :, 0] = np.clip(np.where(sky, 120 + 50 * yy, 86 + noise - 9), 0, 255)
    a[:, :, 1] = np.clip(np.where(sky, 165 + 40 * yy, 132 + noise - 9), 0, 255)
    a[:, :, 2] = np.clip(np.where(sky, 236 - 20 * yy, 56 + (noise - 9) // 2), 0, 255)
    return Image.fromarray(a, 'RGBA')


def vanilla_hud(gui, gw, gh, item_icons):
    """Hotbar, offhand map, hearts, hunger and XP bar at their vanilla 1.21.1 positions (overlay_hud.py's sprites)."""
    import overlay_hud as oh
    cx = int(gw) // 2
    H = int(gh)
    gui.alpha_composite(oh.hotbar(), (cx - 91, H - 22))
    gui.alpha_composite(oh.hotbar_selection(), (cx - 91 - 1, H - 22 - 1))
    gui.alpha_composite(oh.offhand(True), (cx - 91 - 29, H - 23))
    gui.alpha_composite(oh.xp_background(), (cx - 91, H - 29))
    for i in range(10):
        gui.alpha_composite(oh.heart('normal'), (cx - 91 + i * 8, H - 39))
        gui.alpha_composite(oh.food('full'), (cx + 91 - 9 - i * 8, H - 39))
    for slot, im in enumerate(item_icons[:6]):
        gui.alpha_composite(im.resize((16, 16), Image.NEAREST), (cx - 90 + slot * 20 + 2, H - 19))
    mp = jar().read('assets/minecraft/textures/item/filled_map.png')
    gui.alpha_composite(Image.open(io.BytesIO(mp)).convert('RGBA'), (cx - 91 - 29 + 3, H - 23 + 4))


def sidebar(gui, gw, gh, ascii_white, lines=15):
    """A vanilla sidebar with `lines` rows (15 = the most), at its vanilla place: right edge, bottom at gh / 2 + lines * 3."""
    H = int(gh)
    bottom = H // 2 + lines * 9 // 3
    width = 120
    x0 = int(gw) - width - 3
    d = ImageDraw.Draw(gui)
    d.rectangle((x0 - 2, bottom - lines * 9 - 10, int(gw) - 1, bottom - lines * 9 - 1), fill=(0, 0, 0, 102))
    d.rectangle((x0 - 2, bottom - lines * 9, int(gw) - 1, bottom - 1), fill=(0, 0, 0, 76))
    txt = ['MCC: BINGO', 'Map: Bingo', 'Items | Lines', 'Red Rabbits 9 | 1', 'Lime Llamas 7 | 0', '',
           'Game Coins: (x1.5)', '1. Red Rabbits ...... 120', '2. Lime Llamas ...... 95', '3. Blue Bats ....... 60',
           '4. Pink Parrots ..... 40', '5. Aqua Axolotls .... 30', '6. Cyan Coyotes ..... 10', '', 'Your Coins: 42']
    w = widths(ascii_white)
    for i, s in enumerate(txt[:lines]):
        x = x0
        y = bottom - lines * 9 + i * 9
        for ch in s:
            c = ord(ch)
            if c == 32 or not 32 <= c < 128:
                x += 4
                continue
            r, k = (c - 32) // 16, c % 16
            gui.alpha_composite(ascii_white.crop((k * 8, r * 8, k * 8 + 8, r * 8 + 8)), (x, y + 1))
            x += w[c - 32] + 1


def frame_at(glyphs, prov, sheets, S, W=1920, H=1080):
    gw, gh = W / S, H / S
    entries = icon_entries()
    ic = icons(entries)
    idx = dict(entries)
    gui = Image.new('RGBA', (int(gw), int(gh)), (0, 0, 0, 0))
    vanilla_hud(gui, gw, gh, [ic[idx[n]] for n in ('IRON_PICKAXE', 'STONE_AXE', 'BREAD', 'COMPASS', 'TORCH', 'COBBLESTONE') if n in idx])
    sidebar(gui, gw, gh, sheets[0])
    big = scene(W, H)
    big.alpha_composite(gui.resize((W, H), Image.NEAREST))
    quads, place = card_quads(SAMPLE, glyphs, prov, gw, gh)
    paint(big, quads, S)
    return big, place


def caption(img, lines):
    from PIL import ImageFont
    try:
        font = ImageFont.truetype('arial.ttf', 18)
    except OSError:
        font = ImageFont.load_default()
    d = ImageDraw.Draw(img)
    for i, s in enumerate(lines):
        d.text((16, 12 + 24 * i), s, fill=(255, 255, 255), font=font, stroke_width=2, stroke_fill=(0, 0, 0))


def preview(outdir, glyphs, prov, sheets, ref=None):
    os.makedirs(outdir, exist_ok=True)
    paths = []
    for S in (2, 3):
        img, (bx, by, f) = frame_at(glyphs, prov, sheets, S)
        img = img.convert('RGB')
        k = f * S
        if S == 2:
            ours = img.crop((round(bx * S), round(by * S), round(bx * S + FRAME * k), round(by * S + FRAME * k)))
            x0, y0 = round(bx * S) - 12, round(by * S) - 12
            crop = img.crop((x0, y0, 1920, 1080))
            close = crop.resize((crop.width * 4, crop.height * 4), Image.NEAREST)
            p = os.path.join(outdir, 'hud2_closeup.png')
            close.save(p)
            paths.append(p)
            if ref:
                r = Image.open(ref).convert('RGB')
                kk = r.height / ours.height
                o2 = ours.resize((round(ours.width * kk), r.height), Image.NEAREST)
                cmp_ = Image.new('RGB', (r.width + o2.width + 30, r.height + 40), (30, 30, 34))
                cmp_.paste(r, (0, 40))
                cmp_.paste(o2, (r.width + 30, 40))
                caption(cmp_, [])
                d = ImageDraw.Draw(cmp_)
                d.text((8, 12), 'MCC (owner ref 107.png)', fill=(255, 255, 255))
                d.text((r.width + 38, 12), f'ours (1080p GUI scale 2, shown x{kk:.2f})', fill=(255, 255, 255))
                p = os.path.join(outdir, 'hud2_compare.png')
                cmp_.save(p)
                paths.append(p)
        caption(img, [f'Mock: 1920x1080, GUI scale {S}. Card {FRAME * k:.0f} x {FRAME * k:.0f} screen px at '
                      f'({bx * S:.0f}, {by * S:.0f}), {k:.3f} screen px per card px.',
                      'Glyphs = the pack font mcmbingo:card, laid out by CardHud (test sample), moved as HUD_GLSL does. '
                      'Sidebar: 15 rows (the most).'])
        p = os.path.join(outdir, f'hud2_preview_s{S}.png')
        img.save(p)
        paths.append(p)
    for p in paths:
        print('preview', p)


def write_zip(live_zip, new):
    tmp = live_zip + '.tmp'
    with zipfile.ZipFile(live_zip) as zin, zipfile.ZipFile(tmp, 'w', zipfile.ZIP_DEFLATED) as zo:
        for info in zin.infolist():
            if info.filename in new or info.filename.startswith(f'assets/{NS}/'):
                continue
            zo.writestr(info, zin.read(info.filename))
        for name in sorted(new):
            zi = zipfile.ZipInfo(name, (2026, 12, 18, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            zo.writestr(zi, new[name])
    os.replace(tmp, live_zip)


def main(argv):
    files, glyphs, prov, sheets = build()
    print(f'mcmbingo:card: {len(glyphs)} glyphs, {len(files)} entries')
    if not checks(glyphs, prov, sheets):
        print('CHECKS FAILED')
        return 1
    if '--out' in argv:
        d = argv[argv.index('--out') + 1]
        for name, data in files.items():
            p = os.path.join(d, name)
            os.makedirs(os.path.dirname(p), exist_ok=True)
            with open(p, 'wb') as f:
                f.write(data)
        print(f'{len(files)} entries written to {d}')
    if '--preview' in argv:
        if not os.path.exists(SAMPLE):
            print('no', SAMPLE, '- build the Bingo plugin first (mvn package runs CardHudTest)')
            return 1
        ref = argv[argv.index('--ref') + 1] if '--ref' in argv else None
        preview(argv[argv.index('--preview') + 1], glyphs, prov, sheets, ref)
    if '--write' in argv:
        write_zip(LIVE, files)
        print(f'{len(files)} entries patched into {LIVE}')
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
