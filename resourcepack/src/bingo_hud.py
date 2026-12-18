"""owner 2026-12-18 ("make it permanently in the bottom right and show me an example of what it would look like"): the
Bingo card as part of the HUD, bottom-right corner, for the whole game (game-plugins/Bingo CardHud.java).

    python resourcepack/src/bingo_hud.py                 build + checks (nothing written)
    python resourcepack/src/bingo_hud.py --out DIR       write the entries into DIR (dry run)
    python resourcepack/src/bingo_hud.py --write         patch plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip
    python resourcepack/src/bingo_hud.py --preview DIR   mock screenshots hud_card_preview.png (1920x1080, GUI scale 2)
                                                         and hud_card_closeup.png (4x) from the Bingo test's sample card
                                                         (game-plugins/Bingo/target/card_hud_sample.txt, written by
                                                         CardHudTest during `mvn package`)

Idempotent: every earlier assets/mcmbingo/ entry is replaced. Every pixel is drawn here, except the item icons, which are
the Bingo plugin's own baked vanilla icons (game-plugins/Bingo/src/main/resources/card_icons.png, 16 px, made by
game-plugins/Bingo/tools/make_card_icons.py from the local 1.21.1 client jar), shrunk to 12 px here.

Font mcmbingo:card (every glyph has ascent 7 and its top-right pixel pinned, so its advance is its width + 1):
  E000          the panel, 78 x 78 (dark, translucent)
  E001 / E002 / E003   square backgrounds 14 x 14: item (grey), challenge (lavender), done by the viewer's team (green)
  E004          unknown icon (?)
  E010 + t      Lockout: square claimed by team t (red .. pink, then grey: CardHud.CLAIM_RGB)
  E020 / E021   check (own team has it) / cross (claimed by another team), bottom-right of the square
  E030 + n      coin bar, n = 0..12 px of yellow on the dark track along the square's top
  E040 + d      quantity digits, 4 x 14 (digit at the bottom, baked shadow)
  E100 + i      card icon i of card_icons.txt (12 px, in a 14 x 14 cell at x 1, y 2)
  F000 + k / F010 + k  spaces +2^k / -2^k (k 0..7)
Also assets/mcmbingo/card_icons.txt: a copy of the index the glyphs were made from (CardHud turns the card off when the
plugin's index differs, so a stale pack never shows wrong icons).

Placement: the HUD text shader (overlay_hud.py HUD_GLSL, every client version overlay) moves glyphs coloured R 252,
B 200 / 201 to the bottom-right corner (CARD_MARGIN px from the right and bottom edges; on screens narrower than
NARROW GUI px from the centre, above the hotbar instead) at y = G inside the card, and hides their shadows.
"""
import io
import json
import os
import sys
import zipfile

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, HERE)
LIVE = os.path.join(REPO, 'plugins', 'MinecraftMondayCore', 'pack', 'BlockShowdown_Pack.zip')
BINGO = os.path.join(REPO, 'game-plugins', 'Bingo')
ICONS_PNG = os.path.join(BINGO, 'src', 'main', 'resources', 'card_icons.png')
ICONS_TXT = os.path.join(BINGO, 'src', 'main', 'resources', 'card_icons.txt')
SAMPLE = os.path.join(BINGO, 'target', 'card_hud_sample.txt')
NS = 'mcmbingo'

# layout, GUI px (CardHud.java; the shader constants in overlay_hud.py HUD_GLSL are checked against these below)
CELL, GAP, PAD = 14, 1, 2
STEP = CELL + GAP
CARD = 2 * PAD + 5 * CELL + 4 * GAP          # 78
ICON, ICON_X, ICON_Y = 12, 1, 2
BAR_X, BAR_W, BAR_H = 1, 12, 2
DIGIT_W = 4
MARK_R, B_CELL, B_PANEL = 252, 200, 201
CARD_MARGIN = 4                              # from the right and bottom screen edges
NARROW = 122                                 # card left edge closer than this to the centre: lift it above the hotbar
LIFT_BOTTOM = 62                             # ... with its bottom this far above the screen bottom
CLAIM_RGB = [0xC83232, 0xE07B1A, 0xD8C21E, 0x6CC22E, 0x2E7D2E, 0x1F9C9C, 0x4FB3E6, 0x2F4FC8, 0x8A3FC0, 0xE07AB0, 0x9A9A9A]

# colours (CardMap.java: BG 2B2B2B, SLOT C6C6C6, SLOT_CH D9C9E8, DONE_BG B9E6A8, BAR_TRACK 5E5E5E, BAR FFD52E, CHECK 2F8F1F)
PANEL_RGBA = (24, 24, 28, 185)
SLOT_RGBA = (198, 198, 198, 225)
SLOT_CH_RGBA = (206, 186, 226, 225)
DONE_RGBA = (150, 214, 128, 232)
TRACK = (70, 70, 70, 235)
BAR = (255, 213, 46, 255)
BAR_HI = (255, 238, 140, 255)
SHADOW = (63, 63, 63, 255)

DIGITS = {'0': ('###', '#.#', '#.#', '#.#', '###'), '1': ('.#', '##', '.#', '.#', '.#'), '2': ('##.', '..#', '.#.', '#..', '###'),
          '3': ('##.', '..#', '.#.', '..#', '##.'), '4': ('#.#', '#.#', '###', '..#', '..#'), '5': ('###', '#..', '##.', '..#', '##.'),
          '6': ('.##', '#..', '###', '#.#', '###'), '7': ('###', '..#', '.#.', '.#.', '.#.'), '8': ('###', '#.#', '###', '#.#', '###'),
          '9': ('###', '#.#', '###', '..#', '##.')}

CHECK = [   # 9 x 8, bottom-right of the square: G bright green, D dark outline
    '.......DD',
    '......DGD',
    '.DD..DGGD',
    'DGGDDGGD.',
    'DGGGGGD..',
    '.DGGGD...',
    '..DGD....',
    '...D.....',
]
CROSS = [
    'DD....DD',
    'DWD..DWD',
    '.DWDDWD.',
    '..DWWD..',
    '..DWWD..',
    '.DWDDWD.',
    'DWD..DWD',
    'DD....DD',
]
QMARK = ['.###.', '#...#', '...#.', '..#..', '.....', '..#..']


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


def mask(rows, pal, size=(CELL, CELL), at=(0, 0)):
    im = Image.new('RGBA', size, (0, 0, 0, 0))
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            if c != '.':
                im.putpixel((at[0] + x, at[1] + y), pal[c])
    return im


# ====================================================================== glyph art
def panel():
    im = Image.new('RGBA', (CARD, CARD), PANEL_RGBA)
    for x, y in ((0, 0), (CARD - 1, 0), (0, CARD - 1), (CARD - 1, CARD - 1)):   # 1 px rounded corners
        im.putpixel((x, y), (0, 0, 0, 0))
    return im


def slot(fill):
    """A flat square with a slightly lighter top-left and darker bottom-right edge (inventory-slot feel)."""
    im = Image.new('RGBA', (CELL, CELL), fill)
    r, g, b, a = fill
    lite = (min(255, r + 28), min(255, g + 28), min(255, b + 28), a)
    dark = (int(r * 0.7), int(g * 0.7), int(b * 0.7), a)
    d = ImageDraw.Draw(im)
    d.line((0, CELL - 1, CELL - 1, CELL - 1), fill=dark)
    d.line((CELL - 1, 0, CELL - 1, CELL - 1), fill=dark)
    d.line((0, 0, 0, CELL - 2), fill=lite)
    return im


def bar(n):
    im = Image.new('RGBA', (CELL, CELL), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rectangle((BAR_X, 0, BAR_X + BAR_W - 1, BAR_H - 1), fill=TRACK)
    if n > 0:
        d.rectangle((BAR_X, 0, BAR_X + n - 1, BAR_H - 1), fill=BAR)
        d.line((BAR_X, 0, BAR_X + n - 1, 0), fill=BAR_HI)
    return im


def digit(ch):
    im = Image.new('RGBA', (DIGIT_W, CELL), (0, 0, 0, 0))
    rows = DIGITS[ch]
    x0 = 3 - len(rows[0])   # the 2 px wide '1' sits right
    top = CELL - 6
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            if c == '#':
                im.putpixel((x0 + x + 1, top + y + 1), SHADOW)
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            if c == '#':
                im.putpixel((x0 + x, top + y), (255, 255, 255, 255))
    return im


def check():
    return mask(CHECK, {'G': (84, 222, 64, 255), 'D': (16, 60, 12, 255)}, at=(CELL - 9, CELL - 8))


def cross():
    return mask(CROSS, {'W': (255, 255, 255, 255), 'D': (40, 10, 10, 255)}, at=(CELL - 8, CELL - 8))


def unknown():
    return mask(QMARK, {'#': (60, 40, 90, 255)}, at=(4, 5))


def shrink(im16, n=ICON):
    """16 px pixel art -> n px without blur: drops the rows / columns that are most alike their neighbour (empty margins
    first), so every remaining pixel is an original one."""
    a = np.array(im16.convert('RGBA')).astype(int)
    a[a[:, :, 3] == 0] = 0

    def drop(arr, axis, k):
        for _ in range(k):
            L = arr.shape[axis]
            best = None
            for i in range(L):
                line = np.take(arr, i, axis)
                cost = min(np.abs(line - np.take(arr, j, axis)).sum() for j in (i - 1, i + 1) if 0 <= j < L)
                key = (cost, int((line[:, 3] > 0).sum()), abs(i - (L - 1) / 2) * -1)
                if best is None or key < best[0]:
                    best = (key, i)
            arr = np.delete(arr, best[1], axis)
        return arr

    a = drop(a, 1, im16.width - n)
    a = drop(a, 0, im16.height - n)
    return Image.fromarray(a.astype(np.uint8), 'RGBA')


def icon_sheet():
    """The card icons as one font sheet of 14 x 14 cells (16 per row), each 12 px icon at (1, 2); and their index."""
    atlas = Image.open(ICONS_PNG).convert('RGBA')
    entries = []
    for line in open(ICONS_TXT, encoding='utf-8').read().split('\n'):
        p = line.strip().split(' ')
        if len(p) == 2:
            entries.append((p[0], int(p[1])))
    count = max(i for _, i in entries) + 1
    cols = atlas.width // 16
    rows = (count + 15) // 16
    sheet = Image.new('RGBA', (16 * CELL, rows * CELL), (0, 0, 0, 0))
    cells = {}
    for i in range(count):
        src = atlas.crop(((i % cols) * 16, (i // cols) * 16, (i % cols) * 16 + 16, (i // cols) * 16 + 16))
        c = Image.new('RGBA', (CELL, CELL), (0, 0, 0, 0))
        c.alpha_composite(shrink(src), (ICON_X, ICON_Y))
        c = pin(c)
        cells[i] = c
        sheet.paste(c, ((i % 16) * CELL, (i // 16) * CELL))
    chars = []
    for r in range(rows):
        chars.append(''.join(chr(0xE100 + r * 16 + k) if r * 16 + k < count else '\u0000' for k in range(16)))
    return sheet, chars, cells, count


# ====================================================================== build
def build():
    out, glyphs = {}, {}

    def tex(name, im):
        out[f'assets/{NS}/textures/font/card/{name}.png'] = png(im)
        return f'{NS}:font/card/{name}.png'

    prov = [{'type': 'space', 'advances': {**{chr(0xF000 + k): 1 << k for k in range(8)},
                                           **{chr(0xF010 + k): -(1 << k) for k in range(8)}}}]

    def add(cp, name, im):
        im = pin(im)
        glyphs[cp] = im
        prov.append({'type': 'bitmap', 'file': tex(name, im), 'ascent': 7, 'height': im.height, 'chars': [chr(cp)]})

    add(0xE000, 'panel', panel())
    add(0xE001, 'slot', slot(SLOT_RGBA))
    add(0xE002, 'slot_challenge', slot(SLOT_CH_RGBA))
    add(0xE003, 'slot_done', slot(DONE_RGBA))
    add(0xE004, 'unknown', unknown())
    for t, h in enumerate(CLAIM_RGB):
        add(0xE010 + t, f'claim_{t}', slot(rgb(h, 232)))
    add(0xE020, 'check', check())
    add(0xE021, 'cross', cross())
    for n in range(BAR_W + 1):
        add(0xE030 + n, f'bar_{n}', bar(n))
    for d in range(10):
        add(0xE040 + d, f'digit_{d}', digit(str(d)))
    sheet, chars, cells, count = icon_sheet()
    prov.append({'type': 'bitmap', 'file': tex('icons', sheet), 'ascent': 7, 'height': CELL, 'chars': chars})
    for i, c in cells.items():
        glyphs[0xE100 + i] = c
    out[f'assets/{NS}/font/card.json'] = jd({'providers': prov})
    with open(ICONS_TXT, 'rb') as f:
        out[f'assets/{NS}/card_icons.txt'] = f.read()
    return out, glyphs, prov


def checks(glyphs, prov):
    import overlay_hud as oh
    ok = True

    def check_(cond, what):
        nonlocal ok
        print(('  ok   ' if cond else '  FAIL ') + what)
        ok &= bool(cond)

    check_(glyphs[0xE000].size == (CARD, CARD), f'panel {CARD} x {CARD}')
    check_(all(im.size == (CELL, CELL) for cp, im in glyphs.items() if cp != 0xE000 and not 0xE040 <= cp <= 0xE049),
           f'square glyphs {CELL} x {CELL} (advance {CELL + 1}, CardHud.ADV_CELL)')
    check_(all(glyphs[0xE040 + d].size == (DIGIT_W, CELL) for d in range(10)), f'digits {DIGIT_W} x {CELL} (advance {DIGIT_W + 1})')
    check_(all(im.height == CELL for cp, im in glyphs.items() if cp != 0xE000), 'every glyph but the panel is 14 px tall (the shader assumes it)')
    check_(CARD % 19 != 0 and CELL % 19 != 0, 'glyph heights are no multiple of 19 (the shader finds top vertices by the boss bar row)')
    check_(all(e['ascent'] == 7 for e in prov if e['type'] == 'bitmap'), 'ascent 7 everywhere: glyph tops on the boss bar text line')
    g = oh.HUD_GLSL
    for want in (f'c.r == {MARK_R}', f'c.b == {B_CELL}', f'c.b == {B_PANEL}', f'gw - {CARD + CARD_MARGIN}.0', f'gh - {CARD + CARD_MARGIN}.0',
                 f'cx + {NARROW}.0', f'gh - {CARD + LIFT_BOTTOM}.0', f'{CARD}.0 : {CELL}.0', f'c.b == {B_CELL // 4}'):
        check_(want in g, f'overlay_hud.py HUD_GLSL has the card block: {want!r}')
    return ok


# ====================================================================== preview
def advance(cp, glyphs, prov):
    for e in prov:
        if e['type'] == 'space' and chr(cp) in e['advances']:
            return e['advances'][chr(cp)], None
    im = glyphs[cp]
    a = np.array(im)[:, :, 3]
    cols = np.nonzero(a.max(axis=0))[0]
    return int(cols.max()) + 1 + 1, im      # actual width + 1 (scale 1)


def card_quads(sample, glyphs, prov, gw, gh, row=1):
    """The client and the shader, step by step: boss bar row `row`, the line centred (net width 0 -> x = gui width / 2),
    each glyph's quad, then the HUD shader's move (HUD_GLSL). Returns (image, x, y) in GUI px."""
    import math
    giw = math.ceil(gw - 0.01)
    cx = giw // 2
    line_y = 3 + 19 * row
    x0 = gw - (CARD + CARD_MARGIN)
    y0 = gh - (CARD + CARD_MARGIN)
    if x0 < cx + NARROW:
        y0 = gh - (CARD + LIFT_BOTTOM)
    quads = []
    pen = cx
    for line in open(sample, encoding='utf-8').read().split('\n'):
        p = line.split()
        if not p:
            continue
        G, B = int(p[0]), int(p[1])
        for h in p[2:]:
            cp = int(h, 16)
            adv, im = advance(cp, glyphs, prov)
            if im is not None:
                top = line_y + 7 - 7                     # ascent 7: the quad's top is the text line
                assert B == (B_PANEL if cp == 0xE000 else B_CELL) and im.height == (CARD if B == B_PANEL else CELL)
                assert abs(((top - 3 + 0.5) % 19) - 0.5) < 0.25
                quads.append((im, pen - cx + x0, y0 + G))
            pen += adv
    assert pen == cx, 'net advance 0'
    return quads, (x0, y0)


def preview(outdir, glyphs, prov):
    p1, frame, x0, y0, gw, gh = frame_at(outdir, glyphs, prov, 2, 'hud_card_preview.png')
    # close-up: 4 screen px per GUI px around the card
    box = (int(x0) - 10, int(y0) - 10, int(gw), int(gh))
    close = frame.crop(box).resize(((box[2] - box[0]) * 4, (box[3] - box[1]) * 4), Image.NEAREST)
    p2 = os.path.join(outdir, 'hud_card_closeup.png')
    close.convert('RGB').save(p2)
    p3 = frame_at(outdir, glyphs, prov, 3, 'hud_card_preview_scale3.png')[0]
    print('preview', p1)
    print('closeup', p2)
    print('scale 3', p3)


def frame_at(outdir, glyphs, prov, S, name):
    import overlay_hud as oh
    from PIL import ImageFont
    os.makedirs(outdir, exist_ok=True)
    W, H = 1920, 1080
    gw, gh = W / S, H / S
    cx = int(gw) // 2
    gui = Image.new('RGBA', (int(gw), int(gh)), (0, 0, 0, 0))
    assert gw == int(gw) and gh == int(gh)
    # plain background: sky to grass
    bg = Image.new('RGBA', (int(gw), int(gh)))
    d = ImageDraw.Draw(bg)
    for y in range(int(gh)):
        t = y / gh
        col = (int(120 + 60 * t), int(170 + 40 * t), int(235 - 20 * t), 255) if t < 0.62 else (int(88 - 20 * (t - .62)), int(140 - 30 * (t - .62)), 60, 255)
        d.line((0, y, gw, y), fill=col)
    # vanilla HUD positions (1.21.1 Gui): hotbar at centre - 91, bottom - 22; offhand (main hand right) at centre - 120
    hb = oh.hotbar()
    gui.alpha_composite(hb, (cx - 91, int(gh) - 22))
    gui.alpha_composite(oh.hotbar_selection(), (cx - 91 - 1, int(gh) - 22 - 1))
    gui.alpha_composite(oh.offhand(True), (cx - 91 - 29, int(gh) - 23))
    gui.alpha_composite(oh.xp_background(), (cx - 91, int(gh) - 29))
    for i in range(10):
        gui.alpha_composite(oh.heart('normal'), (cx - 91 + i * 8, int(gh) - 39))
        gui.alpha_composite(oh.food('full'), (cx + 91 - 9 - i * 8, int(gh) - 39))
    # a few items in the hotbar and the offhand card map slot (the card icons, 16 px)
    atlas = Image.open(ICONS_PNG).convert('RGBA')
    idx = {p.split()[0]: int(p.split()[1]) for p in open(ICONS_TXT, encoding='utf-8').read().split('\n') if len(p.split()) == 2}
    cols = atlas.width // 16

    def item(name):
        i = idx.get(name)
        return None if i is None else atlas.crop(((i % cols) * 16, (i // cols) * 16, (i % cols) * 16 + 16, (i // cols) * 16 + 16))

    for slot_i, n in enumerate([n for n in ('IRON_PICKAXE', 'STONE_AXE', 'BREAD', 'COMPASS', 'FISHING_ROD', 'TORCH', 'COBBLESTONE') if n in idx][:5]):
        im = item(n)
        if im is not None:
            gui.alpha_composite(im, (cx - 90 + slot_i * 20 + 2, int(gh) - 16 - 3))
    quads, (x0, y0) = card_quads(SAMPLE, glyphs, prov, gw, gh)
    for im, x, y in quads:
        a = np.array(im)
        a[a[:, :, 3] < 26] = 0                 # the text fragment shader's alpha < 0.1 discard (advance pins)
        gui.alpha_composite(Image.fromarray(a), (int(x), int(y)))
    frame = bg.copy()
    frame.alpha_composite(gui)
    big = frame.resize((W, H), Image.NEAREST)
    try:
        font = ImageFont.truetype('arial.ttf', 18)
    except OSError:
        font = ImageFont.load_default()
    dd = ImageDraw.Draw(big)
    dd.text((16, 12), f'Mock: 1920x1080, GUI scale {S} ({gw:g}x{gh:g} GUI px). Card 78x78 GUI px, 4 px from the right and bottom edges.',
            fill=(255, 255, 255), font=font, stroke_width=2, stroke_fill=(0, 0, 0))
    dd.text((16, 36), 'Glyphs from the pack font mcmbingo:card, laid out by CardHud (test sample), moved as HUD_GLSL does.',
            fill=(255, 255, 255), font=font, stroke_width=2, stroke_fill=(0, 0, 0))
    p1 = os.path.join(outdir, name)
    big.convert('RGB').save(p1)
    return p1, frame, x0, y0, gw, gh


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
    files, glyphs, prov = build()
    print(f'mcmbingo:card: {len(glyphs)} glyphs, {len(files)} entries')
    if not checks(glyphs, prov):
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
        preview(argv[argv.index('--preview') + 1], glyphs, prov)
    if '--write' in argv:
        write_zip(LIVE, files)
        print(f'{len(files)} entries patched into {LIVE}')
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
