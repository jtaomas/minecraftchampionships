"""owner 2026-12-16 ("make this thing come up every time coin multi changes"): MCC's COIN MULTIPLIER splash, recreated in
our own pixel art from the owner's MCC screenshot (huge cyan COIN / MULTIPLIER, a big orange "x2.5" under it, gold coins
bursting out around the text). Nothing here is copied from MCC: every glyph and the coin are drawn by this script.

    python resourcepack/src/coinmult_splash.py --out DIR       write the zip entries into DIR (dry run)
    python resourcepack/src/coinmult_splash.py --write         patch plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip
    python resourcepack/src/coinmult_splash.py --preview [PNG] frame sheet (default resourcepack/src/coinmult_preview.png)

Idempotent (rerunning replaces the same entries, every other pack entry is kept). Adds font mcc:coinmult, shown by
com.mcm.api.CoinMultiplierSplash as a title only (no core shader, so 1.21.1 .. 26.3 render it the same):

  E000 / E001 / E002  "COIN"        normal / small / overshoot (same texture, provider height 64 / 40 / 76)
  E003 / E004 / E005  "MULTIPLIER"  normal / small / overshoot
  E100 + 0x10*s + i   number chars "x0123456789." (i), s = 0 normal / 1 small / 2 overshoot (height 16 / 10 / 20)
  E200 + 0x80*f + (top + 40)        coin, spin frame f (0 face, 1 turning, 2 edge), top edge at `top` title units
                                    (-35 .. 40); one provider per top because the ascent is per glyph
  F000+k / F010+k     spaces +2^k / -2^k (k = 0..8)

Font limits (checked below, read from the 26.3 client: BitmapProvider$Definition.validate / FontTexture):
  * ascent <= height for every bitmap provider, so the glyphs high above the title line sit at the top of a tall,
    mostly transparent canvas (words 128 px, coin 64 px) whose height covers the ascent;
  * every glyph image fits one 256 x 256 font atlas page;
  * advance = (int)(0.5 + actualWidth * height / imageHeight) + 1; actualWidth is the last column with alpha != 0, so
    each image carries a 1/255-alpha pixel in its last column (full, predictable advance). The Java class repeats the
    widths below (CoinMultiplierSplash.*_W); this script fails if they differ.
Title geometry (vanilla, every version in range): scale 4, line drawn at y = -10, glyph top = y + 7 - ascent.
1 title unit = 4 GUI px; at normal size 1 texture px = 0.5 unit, so the pixels are whole screen pixels at every GUI scale.
"""
import io
import json
import math
import os
import re
import sys
import zipfile

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
LIVE = os.path.join(REPO, 'plugins', 'MinecraftMondayCore', 'pack', 'BlockShowdown_Pack.zip')
PREVIEW = os.path.join(HERE, 'coinmult_preview.png')
JAVA = os.path.join(REPO, 'plugin-src', 'com', 'mcm', 'api', 'CoinMultiplierSplash.java')
NS, FONT = 'mcc', 'coinmult'

# ---- sizes (title units are what the Java layout works in) -----------------------------------------------------------
WORD_CELL, NUM_CELL, OUTLINE = 3, 4, 2
WORD_CANVAS_H, NUM_CANVAS_H, COIN_CANVAS_H = 128, 32, 64
WORD_HEIGHTS = (64, 40, 76)          # normal, small, overshoot (provider height, units)
NUM_HEIGHTS = (16, 10, 20)
COIN_HEIGHT = 32
COIN_TOPS = range(-35, 41)          # ascent = -3 - top <= COIN_HEIGHT
NUM_CHARS = 'x0123456789.'

# ---- letters (cells; '#' = body) --------------------------------------------------------------------------------------
L = {
    'C': [".####", "##...", "##...", "##...", "##...", "##...", ".####"],
    'O': [".###.", "##.##", "##.##", "##.##", "##.##", "##.##", ".###."],
    'I': ["##"] * 7,
    'N': ["##..##", "###.##", "######", "##.###", "##..##", "##..##", "##..##"],
    'M': ["##...##", "###.###", "#######", "##.#.##", "##...##", "##...##", "##...##"],
    'U': ["##.##"] * 6 + [".###."],
    'L': ["##..."] * 6 + ["#####"],
    'T': ["######"] + ["..##.."] * 6,
    'P': ["####.", "##.##", "##.##", "####.", "##...", "##...", "##..."],
    'E': ["#####", "##...", "##...", "####.", "##...", "##...", "#####"],
    'R': ["####.", "##.##", "##.##", "####.", "##.##", "##.##", "##.##"],
    '0': [".###.", "##.##", "##.##", "##.##", "##.##", "##.##", ".###."],
    '1': [".##.", "###.", ".##.", ".##.", ".##.", ".##.", "####"],
    '2': [".###.", "##.##", "...##", "..##.", ".##..", "##...", "#####"],
    '3': ["####.", "...##", "...##", ".###.", "...##", "...##", "####."],
    '4': ["##.##", "##.##", "##.##", "#####", "...##", "...##", "...##"],
    '5': ["#####", "##...", "####.", "...##", "...##", "##.##", ".###."],
    '6': [".###.", "##...", "##...", "####.", "##.##", "##.##", ".###."],
    '7': ["#####", "...##", "...##", "..##.", ".##..", ".##..", ".##.."],
    '8': [".###.", "##.##", "##.##", ".###.", "##.##", "##.##", ".###."],
    '9': [".###.", "##.##", "##.##", ".####", "...##", "...##", ".###."],
    '.': ["..", "..", "..", "..", "..", "##", "##"],
    'x': [".....", ".....", "##.##", ".###.", "..#..", ".###.", "##.##"],
}

CYAN = dict(top=(150, 250, 255), mid=(40, 214, 240), bot=(8, 158, 204), hi=(226, 255, 255), lo=(4, 116, 162),
            out=(9, 40, 62), out2=(14, 66, 92))
ORANGE = dict(top=(255, 242, 112), mid=(255, 190, 36), bot=(255, 118, 0), hi=(255, 252, 204), lo=(196, 74, 0),
              out=(66, 24, 0), out2=(110, 44, 0))


def rnd(v):
    """Java Math.round (half up), so the preview places glyphs exactly like CoinMultiplierSplash."""
    return int(math.floor(v + 0.5))


def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def text_mask(text, cell):
    """Body mask of a word (letters 1 cell apart), as a set of (x, y) px, and its size."""
    cols, x = [], 0
    for ch in text:
        g = L[ch]
        for r, row in enumerate(g):
            for c, v in enumerate(row):
                if v == '#':
                    cols.append((x + c, r))
        x += len(g[0]) + 1
    w_cells = x - 1
    px = set()
    for cx, cy in cols:
        for dy in range(cell):
            for dx in range(cell):
                px.add((cx * cell + dx, cy * cell + dy))
    return px, w_cells * cell, 7 * cell


def render(text, cell, pal):
    """Pixel-art word: vertical gradient body, light top edge, dark bottom edge, 2 px two-tone outline."""
    body, bw, bh = text_mask(text, cell)
    w, h = bw + 2 * OUTLINE, bh + 2 * OUTLINE
    im = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    pxs = im.load()
    b = {(x + OUTLINE, y + OUTLINE) for x, y in body}
    for y in range(h):
        for x in range(w):
            if (x, y) in b:
                continue
            d = min((max(abs(x - bx), abs(y - by)) for bx, by in b if abs(x - bx) <= 2 and abs(y - by) <= 2), default=9)
            if d <= OUTLINE:
                pxs[x, y] = (pal['out2'] if d == 1 else pal['out']) + (255,)
    for (x, y) in b:
        t = (y - OUTLINE) / max(1, bh - 1)
        c = lerp(pal['top'], pal['mid'], t / 0.5) if t < 0.5 else lerp(pal['mid'], pal['bot'], (t - 0.5) / 0.5)
        if (x, y - 1) not in b:
            c = pal['hi']
        elif (x, y + 1) not in b:
            c = pal['lo']
        elif (x - 1, y) not in b:
            c = lerp(c, pal['hi'], 0.45)
        pxs[x, y] = c + (255,)
    return im


def coin_face():
    """12 x 13 gold coin (our own: rounded body, bright rim, recessed face with a raised diamond, top-left shine)."""
    rows = [
        "...oooooo...",
        ".oorrrrrroo.",
        ".orggggggdo.",
        "orgssssssgdo",
        "orgsffkffgdo",
        "orgsfkkkfgdo",
        "orgskkhkkgdo",
        "orgsfkkkfgdo",
        "orgsffkffgdo",
        "orgsddddddo.",
        ".ogggggggdo.",
        ".ooddddddoo.",
        "...oooooo...",
    ]
    rows[9] = "orgsddddsgdo"
    col = {'o': (92, 48, 0), 'r': (255, 232, 110), 'g': (255, 196, 28), 'd': (214, 132, 8), 's': (200, 120, 6),
           'f': (240, 168, 14), 'k': (255, 222, 84), 'h': (255, 252, 214)}
    im = Image.new('RGBA', (12, 13), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, v in enumerate(row):
            if v in col:
                im.putpixel((x, y), col[v] + (255,))
    im.putpixel((2, 2), (255, 252, 214, 255))
    im.putpixel((3, 2), (255, 244, 170, 255))
    im.putpixel((2, 3), (255, 244, 170, 255))
    return im


def coin_frames():
    face = coin_face()
    turn = face.resize((8, 13), Image.NEAREST)
    edge = Image.new('RGBA', (4, 13), (0, 0, 0, 0))
    d = ImageDraw.Draw(edge)
    d.rectangle((0, 1, 3, 11), fill=(92, 48, 0, 255))
    d.rectangle((1, 1, 2, 11), fill=(240, 168, 14, 255))
    d.line((1, 2, 1, 10), fill=(255, 232, 110, 255))
    edge.putpixel((1, 0), (92, 48, 0, 255))
    edge.putpixel((2, 0), (92, 48, 0, 255))
    edge.putpixel((1, 12), (92, 48, 0, 255))
    edge.putpixel((2, 12), (92, 48, 0, 255))
    return [face, turn, edge]


def canvas(im, h, even=True):
    """im at the top-left of a transparent canvas `h` tall, width made even, alpha-1 pin in the last column."""
    w = im.width + (im.width % 2 if even else 0)
    out = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    out.paste(im, (0, 0))
    if out.getpixel((w - 1, 0))[3] == 0:
        out.putpixel((w - 1, 0), (0, 0, 0, 1))
    return out


def build_glyphs():
    words = {'COIN': canvas(render('COIN', WORD_CELL, CYAN), WORD_CANVAS_H),
             'MULTIPLIER': canvas(render('MULTIPLIER', WORD_CELL, CYAN), WORD_CANVAS_H)}
    nums = {ch: canvas(render(ch, NUM_CELL, ORANGE), NUM_CANVAS_H) for ch in NUM_CHARS}
    coins = [canvas(c, COIN_CANVAS_H) for c in coin_frames()]
    return words, nums, coins


def png(img):
    b = io.BytesIO()
    img.save(b, 'PNG', optimize=True)
    return b.getvalue()


def jd(o):
    return (json.dumps(o, indent=1, ensure_ascii=True) + '\n').encode()


def advance(w, h_units, canvas_h):
    return int(0.5 + w * (h_units / canvas_h)) + 1


def build():
    words, nums, coins = build_glyphs()
    out, prov = {}, []
    sp = {}
    for k in range(9):
        sp[chr(0xF000 + k)] = 1 << k
        sp[chr(0xF010 + k)] = -(1 << k)
    prov.append({'type': 'space', 'advances': sp})

    def tex(name, im):
        assert im.width <= 256 and im.height <= 256, (name, im.size)
        out[f'assets/{NS}/textures/font/{FONT}/{name}.png'] = png(im)
        return f'{NS}:font/{FONT}/{name}.png'

    def add(file, ch, ascent, height):
        assert ascent <= height, ('ascent > height', file, ascent, height)
        prov.append({'type': 'bitmap', 'file': file, 'ascent': ascent, 'height': height, 'chars': [ch]})

    # words / numbers: the ascent depends on the row and the scale (one provider per scale, same texture)
    for wi, name in enumerate(('COIN', 'MULTIPLIER')):
        f = tex(f'word_{name.lower()}', words[name])
        for s, h in enumerate(WORD_HEIGHTS):
            add(f, chr(0xE000 + 3 * wi + s), -3 - word_top(wi, s), h)
    for i, ch in enumerate(NUM_CHARS):
        f = tex(f'num_{"dot" if ch == "." else ch}', nums[ch])
        for s, h in enumerate(NUM_HEIGHTS):
            add(f, chr(0xE100 + 0x10 * s + i), -3 - num_top(s), h)
    for fi, im in enumerate(coins):
        f = tex(f'coin_{fi}', im)
        for top in COIN_TOPS:
            add(f, chr(0xE200 + 0x80 * fi + top + 40), -3 - top, COIN_HEIGHT)
    out[f'assets/{NS}/font/{FONT}.json'] = jd({'providers': prov})
    return out, (words, nums, coins)


# ---- layout (mirrors com.mcm.api.CoinMultiplierSplash; units relative to the screen centre) ---------------------------
WORD_CONTENT = 7 * WORD_CELL + 2 * OUTLINE      # 25 px
NUM_CONTENT = 7 * NUM_CELL + 2 * OUTLINE        # 32 px
ROW_CENTRE2 = (-20.75 * 2, -7.75 * 2, 9 * 2)    # COIN, MULTIPLIER, number row centres in half units (scale 1 tops -27/-14/+1)


def word_top(row, s):
    h = WORD_HEIGHTS[s]
    content = WORD_CONTENT * h / WORD_CANVAS_H
    return rnd(ROW_CENTRE2[row] / 2 - content / 2)


def num_top(s):
    h = NUM_HEIGHTS[s]
    content = NUM_CONTENT * h / NUM_CANVAS_H
    return rnd(ROW_CENTRE2[2] / 2 - content / 2)


def java_arrays():
    """The width tables the Java class must carry."""
    words, nums, coins = build_glyphs()
    return {'WORD_W': [words['COIN'].width, words['MULTIPLIER'].width],
            'NUM_W': [nums[c].width for c in NUM_CHARS],
            'COIN_W': [c.width for c in coins]}


def check_java():
    want = java_arrays()
    if not os.path.exists(JAVA):
        print('WARN: no', JAVA)
        return True
    src = open(JAVA, encoding='utf-8').read()
    ok = True
    for k, v in want.items():
        m = re.search(r'\b' + k + r'\s*=\s*\{([^}]*)\}', src)
        got = [int(x) for x in m.group(1).split(',')] if m else None
        if got != v:
            print('MISMATCH', k, 'java', got, 'pack', v)
            ok = False
    for k, v in (('WORD_HEIGHTS', list(WORD_HEIGHTS)), ('NUM_HEIGHTS', list(NUM_HEIGHTS))):
        m = re.search(r'\b' + k + r'\s*=\s*\{([^}]*)\}', src)
        got = [int(x) for x in m.group(1).split(',')] if m else None
        if got != v:
            print('MISMATCH', k, 'java', got, 'pack', v)
            ok = False
    print('java tables', 'match' if ok else 'DIFFER', want)
    return ok


# The animation, as the Java class plays it (ticks). Coins: final centres (units), burst from the text block centre.
COINS = [(-26, -27), (-36, -21), (27, -28), (37, -22), (-50, -9), (50, -6), (-30, 4), (-40, 13), (30, 5), (41, 14),
         (-26, 21), (25, 22), (-6, 26), (6, 27)]
BURST_FROM = (0, -5)


def frames():
    """[(tick, word_scale|None, num_scale|None, coin_p|None, hold_step|None)]; scale index 0 normal 1 small 2 over."""
    f = [(0, 1, None, None, None), (2, 2, None, None, None), (4, 0, 1, 0.35, 0), (6, 0, 2, 0.7, 1),
         (8, 0, 0, 1.08, 2), (10, 0, 0, 1.0, 3)]
    step = 4
    for t in range(13, 47, 3):
        f.append((t, 0, 0, 1.0, step))
        step += 1
    return f


SPIN = (0, 1, 2, 1)


def coin_state(i, p, step):
    cx, cy = COINS[i]
    x = BURST_FROM[0] + (cx - BURST_FROM[0]) * p
    y = BURST_FROM[1] + (cy - BURST_FROM[1]) * p
    if step >= 4 and (step + i) % 2 == 1:
        y -= 1
    return rnd(x), rnd(y), SPIN[(step + i) % 4]


def layout(fr, mult='x2.5'):
    """Glyph placements of one frame: [(left_units, top_units, image, render_scale)] in draw order."""
    words, nums, coins = build_glyphs()
    _, ws, ns, p, step = fr
    items = []
    if p is not None:
        for i in range(len(COINS)):
            x, y, sf = coin_state(i, p, step)
            im = coins[sf]
            items.append((rnd(x - im.width * 0.25), rnd(y - 13 * 0.25), im, COIN_HEIGHT / COIN_CANVAS_H))
    if ws is not None:
        for row, name in enumerate(('COIN', 'MULTIPLIER')):
            im = words[name]
            sc = WORD_HEIGHTS[ws] / WORD_CANVAS_H
            items.append((rnd(-im.width * sc / 2), word_top(row, ws), im, sc))
    if ns is not None:
        sc = NUM_HEIGHTS[ns] / NUM_CANVAS_H
        ims = [nums[c] for c in mult if c in nums]
        widths = [rnd(im.width * sc) for im in ims]
        total = sum(widths)
        x = -total // 2 if total % 2 == 0 else -(total + 1) // 2
        for im, w in zip(ims, widths):
            items.append((x, num_top(ns), im, sc))
            x += w
    return items


def draw_frame(fr, gui=4, w=1920, h=1080, bg=None, mult='x2.5', alpha=1.0):
    unit = 4 * gui                       # screen px per title unit
    img = bg.copy() if bg is not None else Image.new('RGBA', (w, h), (30, 34, 48, 255))
    cx, cy = w // 2, h // 2
    for shadow in (True, False):
        for left, top, im, sc in layout(fr, mult):
            sw, sh = max(1, int(round(im.width * sc * unit))), max(1, int(round(im.height * sc * unit)))
            g = im.resize((sw, sh), Image.NEAREST)
            if shadow:
                r, gg, b, a = g.split()
                g = Image.merge('RGBA', (r.point(lambda v: v // 4), gg.point(lambda v: v // 4), b.point(lambda v: v // 4), a))
            if alpha < 1:
                g.putalpha(g.split()[3].point(lambda v: int(v * alpha)))
            off = unit if shadow else 0
            img.alpha_composite(g, (cx + left * unit + off, cy + top * unit + off))
    return img


def background(w=1920, h=1080):
    """Stand-in for the dome: dark warm gradient with blurred blocks (no MCC footage in the sheet's frames)."""
    im = Image.new('RGBA', (w, h))
    d = ImageDraw.Draw(im)
    for y in range(h):
        t = y / h
        d.line((0, y, w, y), fill=lerp((70, 40, 60), (40, 30, 34), t) + (255,))
    import random
    rnd = random.Random(7)
    for _ in range(60):
        x, y = rnd.randrange(w), rnd.randrange(h)
        s = rnd.randrange(60, 220)
        c = rnd.choice([(150, 40, 40), (200, 160, 40), (60, 70, 140), (90, 140, 60), (120, 120, 120)])
        d.rectangle((x, y, x + s, y + s // 2), fill=c + (255,))
    from PIL import ImageFilter
    return im.filter(ImageFilter.GaussianBlur(10)).point(lambda v: int(v * 0.75))


def preview(path):
    bg = background()
    fr = frames()
    try:
        font = ImageFont.truetype('arial.ttf', 26)
        small = ImageFont.truetype('arial.ttf', 20)
    except OSError:
        font = small = ImageFont.load_default()
    pick = [(0, 'tick 0: words pop in small'), (1, 'tick 2: overshoot'), (2, 'tick 4: coins burst, number small'),
            (3, 'tick 6: number overshoot'), (4, 'tick 8: coins fly past'), (8, 'tick 22: hold, coins spin and bob')]
    tw, th = 640, 360
    big = draw_frame(fr[6], bg=bg)
    sheet = Image.new('RGBA', (1920 + 40, 1080 + 3 * (th + 50) + 140), (18, 18, 24, 255))
    d = ImageDraw.Draw(sheet)
    d.text((20, 12), 'COIN MULTIPLIER splash (font mcc:coinmult, title only, no shader) - 1920x1080 at GUI scale 4 (auto)',
           fill=(255, 255, 255), font=font)
    sheet.alpha_composite(big, (20, 50))
    y0 = 1080 + 70
    for k, (i, label) in enumerate(pick):
        im = draw_frame(fr[i], bg=bg).resize((tw, th), Image.LANCZOS)
        x = 20 + (k % 3) * (tw + 0)
        y = y0 + (k // 3) * (th + 50)
        d.text((x + 6, y), label, fill=(220, 220, 220), font=small)
        sheet.alpha_composite(im, (x, y + 26))
    y = y0 + 2 * (th + 50)
    fade = draw_frame(fr[-1], bg=bg, alpha=0.4).resize((tw, th), Image.LANCZOS)
    d.text((26, y), 'tick 46-64: fade out', fill=(220, 220, 220), font=small)
    sheet.alpha_composite(fade, (20, y + 26))
    g2 = draw_frame(fr[8], gui=2, bg=bg).resize((tw, th), Image.LANCZOS)
    d.text((26 + tw, y), 'same frame at GUI scale 2 (1080p)', fill=(220, 220, 220), font=small)
    sheet.alpha_composite(g2, (20 + tw, y + 26))
    g3 = draw_frame(fr[8], gui=3, bg=bg, mult='x3.0').resize((tw, th), Image.LANCZOS)
    d.text((26 + 2 * tw, y), 'GUI scale 3, x3.0', fill=(220, 220, 220), font=small)
    sheet.alpha_composite(g3, (20 + 2 * tw, y + 26))
    sheet.convert('RGB').save(path)
    print('preview', path)


def check_layout():
    """Every glyph the layout uses exists: coin tops in range, ascent <= height (asserted in build), fits the screen."""
    ok = True
    for fr in frames():
        for left, top, im, sc in layout(fr, 'x2.5') + layout(fr, 'x10.0'):
            pass
        if fr[3] is not None:
            for i in range(len(COINS)):
                x, y, sf = coin_state(i, fr[3], fr[4])
                t = rnd(y - 13 * 0.25)
                if t not in COIN_TOPS:
                    print('coin top out of range', fr, i, t)
                    ok = False
    # fits a 1920x1080 screen at GUI 4 (480 x 270 GUI px = +-60 x +-33.75 units), normal frame
    for left, top, im, sc in layout(frames()[6]):
        cw = 13 if im.height == COIN_CANVAS_H else (WORD_CONTENT if im.height == WORD_CANVAS_H else NUM_CONTENT)
        if left < -60 or left + im.width * sc > 60 or top < -33.75 or top + cw * sc > 33.75:
            print('off screen at GUI 4 1080p:', left, top, im.size, sc)
            ok = False
    print('layout', 'ok' if ok else 'PROBLEMS')
    return ok


def write_live(entries):
    tmp = LIVE + '.tmp'
    with zipfile.ZipFile(LIVE) as zin, zipfile.ZipFile(tmp, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as zout:
        for item in zin.infolist():
            if item.filename in entries:
                continue
            zout.writestr(item, zin.read(item.filename))
        for n, b in sorted(entries.items()):
            zout.writestr(n, b)
    os.replace(tmp, LIVE)
    print('patched', LIVE, len(entries), 'entries')


def main(argv):
    entries, _ = build()
    ok = check_layout() & check_java()
    if '--out' in argv:
        d = argv[argv.index('--out') + 1]
        for n, b in entries.items():
            p = os.path.join(d, n)
            os.makedirs(os.path.dirname(p), exist_ok=True)
            with open(p, 'wb') as f:
                f.write(b)
        print('wrote', len(entries), 'entries to', d)
    if '--write' in argv:
        if not ok:
            sys.exit('not writing: checks failed')
        write_live(entries)
    if '--preview' in argv or not ({'--out', '--write'} & set(argv)):
        i = argv.index('--preview') + 1 if '--preview' in argv else -1
        preview(argv[i] if 0 < i < len(argv) and not argv[i].startswith('--') else PREVIEW)


if __name__ == '__main__':
    main(sys.argv[1:])
