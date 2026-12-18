"""owner 2026-12-15: Meltdown pack assets (minimap, coin crate, door sirens, frozen-player ice, freeze callout icons,
round-summary chat icons, alarm + room-shut sounds). Every pixel and every sample here is drawn / synthesised by this
script; the owner's MCC screenshots (scratchpad meltdown_refs/, never in the repo) were only looked at.

    python resourcepack/src/meltdown_hud.py --out DIR       write the zip entries into DIR (dry run, nothing else touched)
    python resourcepack/src/meltdown_hud.py --write         patch plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip
    python resourcepack/src/meltdown_hud.py --preview PNG   preview sheet (default game-plugins/Meltdown/previews/meltdown_hud_preview.png)
    python resourcepack/src/meltdown_hud.py --sounds        (re)synthesise resourcepack/sounds_game/meltdown/{alarm,room_shut}.ogg
                                                            (add_game_sounds.py puts them in the pack as mcc.meltdown.alarm / .room_shut)

Idempotent (rerunning replaces the same entries). Writes, matched against the owner's images:
  * mcmmd:item/coin_crate          custom_model_data 15601 on raw_gold_block   (coin_crate_1.png, coin_crate_2.png)
  * mcmmd:item/siren_bracket|_off|_on  15610 / 15611 / 15612 on red_stained_glass  (minimap_melting_door_siren.webp)
  * mcmmd:item/frozen_ice          15620 on ice                                (frozen_player_ice_block.png)
    -> assets/minecraft/models/item/<base>.json overrides (1.21.1) + assets/minecraft/items/<base>.json (1.21.4+)
  * font mcmmd:chat                E000 game icon, E001 red sword, E002 ice cube (round_summary_chat.png; Md15Chat)
  * font mcmmd:minimap             room minimap glyphs (Md15Minimap; minimap_starting / _melting_door_siren / tab_menu /
                                   triple_freeze_teamrow_kills): E000 panel, E010.. cells, E020+d arrows, F001+k / F011+k spaces
  * mcc:callout/icon_freeze.png + sil_freeze.png (E003/E023) redrawn as pixel-art icy crossed swords with a diamond, and
    new icon_freeze2/3 + sil (E007/E008, E027/E028) with icy shard wings for DOUBLE / TRIPLE FREEZE (freeze_banner_frozen,
    triple_freeze_teamrow_kills). The core (CoinFeedback) still uses E003 for every tier: see MINIMAP / core notes below.

The minimap needs one block in the HUD overlay's text shader (resourcepack/src/overlay_hud.py VSH, the HUD agent's file;
not written here): MINIMAP_GLSL below. Until it is merged, mcc15.minimap.enabled stays false in Meltdown's config.
"""
import io
import json
import math
import os
import random
import sys
import zipfile

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
sys.path.insert(0, HERE)
LIVE = os.path.join(REPO, 'plugins', 'MinecraftMondayCore', 'pack', 'BlockShowdown_Pack.zip')
PREVIEW = os.path.join(REPO, 'game-plugins', 'Meltdown', 'previews', 'meltdown_hud_preview.png')
SOUNDS = os.path.join(REPO, 'resourcepack', 'sounds_game', 'meltdown')
NS = 'mcmmd'

# Insert into overlay_hud.py's VSH inside `if (ProjMat[2][3] == 0.0) { ... }`, before `if (mode >= 0)` (Md15Minimap):
MINIMAP_GLSL = """
        // Meltdown minimap (Md15Minimap): R=253, G = glyph top (GUI px), B = glyph height; laid out from the screen
        // centre with a total advance of 0, pinned 4 px from the left edge. Its shadow (R 63, B = height/4) is hidden.
        if (c.r == 253 && c.b > 0) {
            float mmCx = floor(ceil(2.0 / ProjMat[0][0] - 0.01) / 2.0);
            int corner = gl_VertexID % 4;
            pos.x = pos.x - mmCx + 4.0;
            pos.y = float(c.g) + ((corner == 0 || corner == 3) ? 0.0 : float(c.b));
            vertexColor = vec4(1.0, 1.0, 1.0, Color.a) * texelFetch(Sampler2, UV2 / 16, 0);
        } else if (c.r == 63 && c.g >= 6 && (c.b == 22 || c.b == 2 || c.b == 1)) {
            pos.y = -300.0;
        }
"""


def png(img):
    b = io.BytesIO()
    img.save(b, 'PNG', optimize=True)
    return b.getvalue()


def jd(o):
    return (json.dumps(o, indent=1, ensure_ascii=True) + '\n').encode()


def hexc(h, a=255):
    h = h.lstrip('#')
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def pin(im):
    """1/255-alpha pixel top-right: the client measures the full width (exact advance); never drawn (alpha < 0.1)."""
    out = Image.new('RGBA', (im.width + 1, im.height), (0, 0, 0, 0))
    out.paste(im, (0, 0))
    out.putpixel((im.width, 0), (0, 0, 0, 1))
    return out


# ====================================================================== coin crate (coin_crate_1/2.png)
GOLD = dict(frame=hexc('#7f5210'), dark=hexc('#a8701a'), mid=hexc('#e2a92f'), lite=hexc('#f6cd57'),
            hi=hexc('#fff0a6'), stud=hexc('#33240f'), stud_hi=hexc('#5e4420'), ring=hexc('#b27718'), coin=hexc('#f3c844'))


def crate_face(coin=True):
    im = Image.new('RGBA', (16, 16), GOLD['mid'])
    px = im.load()
    for i in range(16):
        for j in range(16):
            if i in (0, 15) or j in (0, 15):
                px[i, j] = GOLD['frame']
            elif i == 1 or j == 1:
                px[i, j] = GOLD['lite']
            elif i == 14 or j == 14:
                px[i, j] = GOLD['dark']
    for cx, cy in ((1, 1), (12, 1), (1, 12), (12, 12)):          # dark square corner studs
        for i in range(3):
            for j in range(3):
                px[cx + i, cy + j] = GOLD['stud']
        px[cx, cy] = GOLD['stud_hi']
    if coin:                                                      # embossed round coin, darker ring
        for i in range(16):
            for j in range(16):
                d = math.hypot(i - 7.5, j - 7.5)
                if d <= 4.6:
                    px[i, j] = GOLD['ring'] if d > 3.5 else GOLD['coin']
                    if 2.4 < d <= 3.5 and (i + j) < 14:
                        px[i, j] = GOLD['hi']
        for j in range(6, 10):                                    # embossed mark in the middle
            px[7, j] = GOLD['ring']
            px[8, j] = GOLD['dark']
    else:
        for i in range(4, 12):                                    # top: two darker boards between the studs
            px[i, 7] = GOLD['dark']
            px[7, i] = GOLD['dark']
    return im


# ====================================================================== siren (minimap_melting_door_siren.webp)
def siren_bracket():
    im = Image.new('RGBA', (16, 16), hexc('#8d939b'))
    px = im.load()
    for i in range(16):
        for j in range(16):
            if i in (0, 15) or j in (0, 15):
                px[i, j] = hexc('#4d535b')
            elif i == 1 or j == 1:
                px[i, j] = hexc('#b3b9c1')
    for b in ((3, 3), (12, 3), (3, 12), (12, 12)):
        px[b] = hexc('#3c4148')
    return im


def siren_lens(lit):
    base, edge, core = (hexc('#d8261c', 235), hexc('#7a0d08', 245), hexc('#ff8a5c', 240)) if lit else \
        (hexc('#6e1410', 225), hexc('#3d0806', 240), hexc('#8a1d17', 225))
    im = Image.new('RGBA', (16, 16), base)
    px = im.load()
    for i in range(16):
        for j in range(16):
            if i in (0, 15) or j in (0, 15):
                px[i, j] = edge
            elif 5 <= i <= 10 and 5 <= j <= 10:
                px[i, j] = core
    for i in range(2, 14):                                        # a bright stripe so the spin reads
        px[i, 3] = hexc('#ffe0d0', 250) if lit else hexc('#a8423a', 230)
    return im


# ====================================================================== frozen player (frozen_player_ice_block.png)
def frozen_ice():
    """32x32 sheet: side face 16x30 at (0,0), top 16x16 at (16,0)."""
    rnd = random.Random(1215)
    im = Image.new('RGBA', (32, 32), (0, 0, 0, 0))
    px = im.load()
    for y in range(30):
        for x in range(16):
            t = y / 29
            # light blue/white crystal, pink/purple near the bottom
            if t < 0.72:
                c = (196 + int(40 * (1 - t)), 232 + int(18 * (1 - t)), 252, 150)
            else:
                k = (t - 0.72) / 0.28
                c = (int(200 + 25 * k), int(220 - 70 * k), 250 - int(10 * k), 160)
            if (x + y // 2) % 7 == 0:                             # faint facet bands
                c = (min(255, c[0] + 18), min(255, c[1] + 10), 255, c[3] + 10)
            px[x, y] = c
    for x in range(16):                                           # glowing edges
        for y in (0, 29):
            px[x, y] = (246, 252, 255, 235)
    for y in range(30):
        for x in (0, 15):
            px[x, y] = (246, 252, 255, 235)
    for _ in range(5):                                            # white cracks
        x, y = rnd.randint(2, 13), rnd.randint(2, 27)
        for _ in range(rnd.randint(4, 8)):
            if 1 <= x <= 14 and 1 <= y <= 28:
                px[x, y] = (255, 255, 255, 225)
            x += rnd.choice((-1, 0, 1))
            y += rnd.choice((-1, 1, 1))
    for y in range(16):                                           # top face
        for x in range(16):
            edge = x in (0, 15) or y in (0, 15)
            px[16 + x, y] = (246, 252, 255, 235) if edge else (214, 240, 253, 160)
    for i in range(3, 13):
        px[16 + i, i] = (255, 255, 255, 220)
    return im


# ====================================================================== callout freeze icons (freeze_banner_frozen etc.)
INK, EDGE, BLADE, SHADE, GUARD, GRIP, GEM, GEMHI = (hexc('#16233a'), hexc('#f4fbff'), hexc('#9fd8f6'), hexc('#5aa3da'),
                                                    hexc('#6cc8ea'), hexc('#3a6b9c'), hexc('#3fe4ef'), hexc('#d8fdff'))


def _sword(px, mirror):
    def put(x, y, c):
        if mirror:
            x = 63 - x
        if 0 <= x < 64 and 0 <= y < 32:
            px[x, y] = c
    for t in range(20):                                           # blade: tip top, down to the guard
        x, y = 16 + t, 2 + t
        put(x, y, EDGE)
        put(x + 1, y, BLADE)
        put(x + 2, y, SHADE if t > 0 else BLADE)
    for k in range(-3, 4):                                        # crossguard
        put(37 + k, 22 - k, GUARD)
        put(38 + k, 22 - k, GUARD)
    for t in range(4):                                            # grip
        put(38 + t, 23 + t, GRIP)
        put(39 + t, 23 + t, GRIP)
    for dx, dy in ((0, -1), (-1, 0), (0, 0), (1, 0), (0, 1)):     # diamond pommel
        put(43 + dx, 27 + dy, GEM)
    put(43, 27, GEMHI)


def _outline(im):
    a = np.array(im)
    m = a[:, :, 3] > 0
    grow = m.copy()
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        grow |= np.roll(np.roll(m, dy, 0), dx, 1)
    ring = grow & ~m
    a[ring] = INK
    return Image.fromarray(a)


def _wings(px, shards, drips):
    ice, ice_dk = hexc('#dff4ff'), hexc('#8fcbef')
    for s in range(shards):                                       # icy shards fanning out from behind the cross
        y0 = 9 + s * 3
        length = 12 - s * 2
        for side in (0, 1):
            for t in range(length):
                x = 22 - t if side == 0 else 41 + t
                ys = y0 + t // 3
                for h in range(max(1, 3 - t * 3 // length)):
                    if 0 <= x < 64 and 0 <= ys + h < 32 and px[x, ys + h][3] == 0:
                        px[x, ys + h] = ice if h == 0 else ice_dk
            if drips and s % 2 == 1:
                xd = 22 - length + 2 if side == 0 else 41 + length - 2
                for side2, xx in ((0, 22 - length + 2), (1, 41 + length - 2)):
                    for d in range(3):
                        if px[xx, y0 + length // 3 + 2 + d][3] == 0:
                            px[xx, y0 + length // 3 + 2 + d] = ice_dk


def freeze_icon(tier):
    im = Image.new('RGBA', (64, 32), (0, 0, 0, 0))
    px = im.load()
    if tier >= 2:
        _wings(px, 2 if tier == 2 else 4, tier == 3)
    _sword(px, False)
    _sword(px, True)
    for dx, dy in ((0, -2), (-1, -1), (0, -1), (1, -1), (-2, 0), (-1, 0), (0, 0), (1, 0), (2, 0), (-1, 1), (0, 1), (1, 1), (0, 2)):
        px[31 + dx, 27 + dy] = GEM                                # the cyan diamond under the cross
        px[32 + dx, 27 + dy] = GEM
    px[31, 26] = GEMHI
    im = _outline(im)
    big = im.resize((256, 128), Image.NEAREST)
    sil = Image.new('RGBA', big.size, (0, 0, 0, 0))
    a = np.array(big)
    s = np.zeros_like(a)
    s[a[:, :, 3] > 0] = (255, 255, 255, 255)
    sil = Image.fromarray(s)
    return big, sil


# ====================================================================== chat icons (round_summary_chat.png)
def chat_sword():
    rows = ['......KK', '.....KWK', '....KWRK', '...KWRK.', 'K.KWRK..', 'KKRRK...', '.KGK....', 'KGKK....']
    pal = {'K': hexc('#3a0b0b'), 'W': hexc('#ffb0a8'), 'R': hexc('#e2312a'), 'G': hexc('#8c5a24')}
    return _mask(rows, pal)


def chat_ice():
    rows = ['.KKKKKK.', 'KWWWWWLK', 'KWLLLLBK', 'KWLWLLBK', 'KWLLWLBK', 'KWLLLLBK', 'KLBBBBBK', '.KKKKKK.']
    pal = {'K': hexc('#1d3f63'), 'W': hexc('#f2fbff'), 'L': hexc('#a6dcf7'), 'B': hexc('#5ea6d8')}
    return _mask(rows, pal)


def _mask(rows, pal):
    im = Image.new('RGBA', (len(rows[0]), len(rows)), (0, 0, 0, 0))
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            if c != '.':
                im.putpixel((x, y), pal[c])
    return im


def chat_game():
    import icons
    return icons.game_icon('meltdown')


# ====================================================================== minimap (Md15Minimap)
ROOMS = {(0, 3)} | {(1, c) for c in range(1, 6)} | {(2, c) for c in range(7)} | {(3, c) for c in range(1, 6)} | \
        {(4, c) for c in range(7)} | {(5, c) for c in range(1, 6)} | {(6, 3)}
# entrance stubs of the outer spawn rooms (Md15LabGen stubs, row, col, side); keep in step with the generator
STUBS = [(0, 3, 'N'), (1, 1, 'W'), (1, 5, 'E'), (2, 0, 'W'), (2, 6, 'E'), (4, 0, 'W'), (4, 6, 'E'), (5, 1, 'W'),
         (5, 5, 'S'), (6, 3, 'S')]
CELL, PITCH, ORIGIN, PANEL = 9, 11, 7, 89
WHITE, LINE = (255, 255, 255, 255), (190, 190, 205, 210)


def mm_panel():
    im = Image.new('RGBA', (PANEL, PANEL), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle((0, 0, PANEL - 1, PANEL - 1), 4, fill=(14, 14, 20, 150))
    for (r, c) in ROOMS:
        x, y = ORIGIN + c * PITCH, ORIGIN + r * PITCH
        if (r, c + 1) in ROOMS:                                   # thin double connectors across the gap
            for yy in (y + 3, y + 5):
                d.line((x + CELL, yy, x + CELL + 1, yy), fill=LINE)
        if (r + 1, c) in ROOMS:
            for xx in (x + 3, x + 5):
                d.line((xx, y + CELL, xx, y + CELL + 1), fill=LINE)
    for r, c, s in STUBS:
        x, y = ORIGIN + c * PITCH, ORIGIN + r * PITCH
        box = {'N': (x + 3, y - 4, x + 5, y - 2), 'S': (x + 3, y + CELL + 1, x + 5, y + CELL + 3),
               'W': (x - 4, y + 3, x - 2, y + 5), 'E': (x + CELL + 1, y + 3, x + CELL + 3, y + 5)}[s]
        d.rectangle(box, fill=(150, 150, 162, 230))
    return im


def mm_cell(kind):
    im = Image.new('RGBA', (CELL, CELL), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    if kind == 'locked':
        d.rectangle((0, 0, 8, 8), fill=(52, 52, 62, 235))
        for k in range(-8, 9, 3):                                 # dark hatch
            d.line((k, 8, k + 8, 0), fill=(92, 92, 106, 235))
        return im
    if kind == 'gone':
        d.rectangle((0, 0, 8, 8), fill=(26, 26, 32, 220), outline=(84, 84, 96, 220))
        return im
    fill = {'grey': (200, 194, 220, 255), 'capture': (64, 146, 204, 255), 'red': (214, 38, 38, 255),
            'red_hi': (255, 96, 80, 255)}[kind]
    d.rectangle((0, 0, 8, 8), fill=fill, outline=WHITE)
    if kind == 'capture':
        d.rectangle((3, 3, 5, 5), fill=(250, 200, 40, 255))
        d.point((4, 4), fill=(255, 238, 140, 255))
    return im


def mm_arrow(k):
    ss = 8
    im = Image.new('L', (7 * ss, 7 * ss), 0)
    pts = [(0, -3.2), (2.9, 2.8), (0, 1.3), (-2.9, 2.8)]
    a = math.radians(45 * k)
    poly = [((x * math.cos(a) - y * math.sin(a)) * ss + 3.5 * ss, (x * math.sin(a) + y * math.cos(a)) * ss + 3.5 * ss)
            for x, y in pts]
    ImageDraw.Draw(im).polygon(poly, fill=255)
    m = np.array(im.resize((7, 7), Image.BOX)) > 100
    out = np.zeros((7, 7, 4), np.uint8)
    edge = np.zeros_like(m)
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        edge |= np.roll(np.roll(m, dy, 0), dx, 1)
    out[edge & ~m] = (20, 20, 28, 220)
    out[m] = (255, 255, 255, 255)
    return Image.fromarray(out)


CELLS = {0xE010: 'grey', 0xE011: 'capture', 0xE012: 'locked', 0xE013: 'red', 0xE014: 'gone', 0xE015: 'red_hi'}


# ====================================================================== models
def cube(tex_side, tex_top, uv_side=(0, 0, 16, 16), uv_top=(0, 0, 16, 16), frm=(0, 0, 0), to=(16, 16, 16), shade=True):
    f = {d: {'texture': tex_side, 'uv': list(uv_side)} for d in ('north', 'south', 'east', 'west')}
    f.update({d: {'texture': tex_top, 'uv': list(uv_top)} for d in ('up', 'down')})
    return {'from': list(frm), 'to': list(to), 'shade': shade, 'faces': f}


def build(live):
    out, imgs = {}, {}

    def tex(path, im):
        out[f'assets/{NS}/textures/{path}.png'] = png(im)
        imgs[path] = im
        return f'{NS}:{path}'

    # --- item models
    cs, ct = tex('item/coin_crate_side', crate_face(True)), tex('item/coin_crate_top', crate_face(False))
    out[f'assets/{NS}/models/item/coin_crate.json'] = jd({'textures': {'particle': cs, 'side': cs, 'top': ct},
                                                          'elements': [cube('#side', '#top')]})
    # owner 2026-12-15: the coin crate is a real block (raw_copper_block retextured, Md15Crates.CRATE), so breaking shows
    # the normal crack stages; the item model of raw copper is untouched
    # owner 2026-12-18: block models must use block/ textures - 26.x clients keep item/ textures in a separate atlas, so the
    # placed crate rendered as missing texture (magenta/black) on 26.3
    bs, bt = tex('block/coin_crate_side', crate_face(True)), tex('block/coin_crate_top', crate_face(False))
    out[f'assets/{NS}/models/block/coin_crate.json'] = jd({'textures': {'particle': bs, 'side': bs, 'top': bt},
                                                           'elements': [cube('#side', '#top')]})
    out['assets/minecraft/blockstates/raw_copper_block.json'] = jd({'variants': {'': {'model': f'{NS}:block/coin_crate'}}})
    br = tex('item/siren_bracket', siren_bracket())
    out[f'assets/{NS}/models/item/siren_bracket.json'] = jd({'textures': {'particle': br, 'b': br}, 'elements': [
        cube('#b', '#b', frm=(3, 3, 6.5), to=(13, 13, 8)),                       # plate on the lamp face
        cube('#b', '#b', (0, 0, 4, 4), (0, 0, 4, 4), frm=(6, 12, 5), to=(10, 13, 6.5)),     # clamps round the lamp
        cube('#b', '#b', (0, 0, 4, 4), (0, 0, 4, 4), frm=(6, 3, 5), to=(10, 4, 6.5))]})
    for lit in (False, True):
        n = 'siren_on' if lit else 'siren_off'
        t = tex(f'item/{n}', siren_lens(lit))
        out[f'assets/{NS}/models/item/{n}.json'] = jd({'textures': {'particle': t, 'l': t}, 'elements': [
            cube('#l', '#l', frm=(4.5, 4.5, 1.5), to=(11.5, 11.5, 5), shade=not lit)]})
    fi = tex('item/frozen_ice', frozen_ice())
    out[f'assets/{NS}/models/item/frozen_ice.json'] = jd({'textures': {'particle': fi, 'i': fi}, 'elements': [
        cube('#i', '#i', (0, 0, 8, 15), (8, 0, 16, 8), shade=False)]})

    overrides = {'raw_gold_block': [(15601, 'coin_crate')],
                 'red_stained_glass': [(15610, 'siren_bracket'), (15611, 'siren_off'), (15612, 'siren_on')],
                 'ice': [(15620, 'frozen_ice')]}
    for base, ov in overrides.items():
        out[f'assets/minecraft/models/item/{base}.json'] = jd({'parent': f'minecraft:block/{base}', 'overrides': [
            {'predicate': {'custom_model_data': n}, 'model': f'{NS}:item/{m}'} for n, m in ov]})
        out[f'assets/minecraft/items/{base}.json'] = jd({'model': {
            'type': 'minecraft:range_dispatch', 'property': 'minecraft:custom_model_data',
            'fallback': {'type': 'minecraft:model', 'model': f'minecraft:block/{base}'},
            'entries': [{'threshold': float(n), 'model': {'type': 'minecraft:model', 'model': f'{NS}:item/{m}'}} for n, m in ov]}})

    # --- chat font
    prov = []
    for cp, (name, im) in enumerate((('game', chat_game()), ('sword', chat_sword()), ('ice', chat_ice()))):
        prov.append({'type': 'bitmap', 'file': tex(f'font/chat/{name}', im) + '.png', 'ascent': 7, 'height': 8,
                     'chars': [chr(0xE000 + cp)]})
    out[f'assets/{NS}/font/chat.json'] = jd({'providers': prov})

    # --- minimap font
    prov = [{'type': 'space', 'advances': {**{chr(0xF001 + k): 1 << k for k in range(8)},
                                           **{chr(0xF011 + k): -(1 << k) for k in range(8)}}}]
    prov.append({'type': 'bitmap', 'file': tex('font/minimap/panel', pin(mm_panel())) + '.png', 'ascent': 7,
                 'height': PANEL, 'chars': ['']})
    for cp, kind in CELLS.items():
        prov.append({'type': 'bitmap', 'file': tex(f'font/minimap/cell_{kind}', pin(mm_cell(kind))) + '.png',
                     'ascent': 7, 'height': CELL, 'chars': [chr(cp)]})
    for k in range(8):
        prov.append({'type': 'bitmap', 'file': tex(f'font/minimap/arrow_{k}', pin(mm_arrow(k))) + '.png',
                     'ascent': 7, 'height': 7, 'chars': [chr(0xE020 + k)]})
    out[f'assets/{NS}/font/minimap.json'] = jd({'providers': prov})

    # --- callout freeze icons (live font mcc:callout)
    for tier, name in ((1, 'freeze'), (2, 'freeze2'), (3, 'freeze3')):
        icon, sil = freeze_icon(tier)
        out[f'assets/mcc/textures/callout/icon_{name}.png'] = png(icon)
        out[f'assets/mcc/textures/callout/sil_{name}.png'] = png(sil)
        imgs[f'callout/icon_{name}'] = icon
    if live and os.path.exists(live):
        with zipfile.ZipFile(live) as z:
            if 'assets/mcc/font/callout.json' in z.namelist():
                cj = json.loads(z.read('assets/mcc/font/callout.json'))
                keep = [p for p in cj['providers'] if not str(p.get('file', '')).startswith(('mcc:callout/icon_freeze2',
                        'mcc:callout/icon_freeze3', 'mcc:callout/sil_freeze2', 'mcc:callout/sil_freeze3'))]
                for cp, n in ((0xE007, 'icon_freeze2'), (0xE008, 'icon_freeze3'), (0xE027, 'sil_freeze2'), (0xE028, 'sil_freeze3')):
                    keep.append({'type': 'bitmap', 'file': f'mcc:callout/{n}.png', 'chars': [chr(cp)], 'ascent': 8, 'height': 18})
                cj['providers'] = keep
                out['assets/mcc/font/callout.json'] = jd(cj)
    return out, imgs


# ====================================================================== sounds
def sounds():
    from gs_lib import (bandpass, bell, env_adsr, env_exp, finalize, glide, highpass, lowpass, mix, noise, reverb, saw,
                        sine, square, thump, write_ogg)
    os.makedirs(SOUNDS, exist_ok=True)
    # alarm: two-tone "woo-wee" facility siren, 1.5 s (played every 30 ticks): a low swell up into a high wail
    d = 0.75
    woo = glide(d, 440, 560, 0.7)
    wee = glide(d, 720, 900, 0.7)
    f = np.concatenate([woo, wee])
    vib = 1 + 0.012 * np.sin(2 * np.pi * 6.0 * np.arange(len(f)) / 44100)
    tone = 0.55 * square(f * vib, None, 0.42) + 0.45 * saw(f * vib, None)
    tone = bandpass(tone, 300, 3200, 2) * env_adsr(2 * d, 0.03, 0.1, 0.9, 0.12)
    alarm = reverb(lowpass(tone, 4000), 0.6, 0.2, 3500)
    write_ogg(os.path.join(SOUNDS, 'alarm.ogg'), finalize(alarm, -16.0))
    # room_shut: the room seals for good: a huge low slam, a heavy metal clank, a ringing tail and a sub boom
    slam = thump(90, 28, 1.2, 0.3, 0.7)
    hit = bandpass(noise(0.3, 1215), 120, 2500, 2) * env_exp(0.3, 0.0006, 0.05)
    clank = bell(95, 1.8, 0.7, ((1, 1, 1), (2.3, 0.8, 0.7), (3.7, 0.55, 0.5), (5.9, 0.35, 0.35), (8.2, 0.2, 0.2))) * 0.7
    rattle = highpass(noise(0.5, 1216), 1500, 2) * env_exp(0.5, 0.002, 0.08) * 0.3
    sub = sine(glide(1.6, 55, 34, 1), None) * env_exp(1.6, 0.01, 0.6) * 0.8
    shut = reverb(mix((slam, 0, 1.0), (hit, 0, 0.9), (clank, 0.01, 0.8), (rattle, 0.06, 0.8), (sub, 0, 0.9)), 1.6, 0.3, 2600)
    write_ogg(os.path.join(SOUNDS, 'room_shut.ogg'), finalize(shut, -14.0))
    print('wrote', SOUNDS, 'alarm.ogg room_shut.ogg')


# ====================================================================== preview
def preview(imgs, path):
    from PIL import ImageFont
    try:
        font = ImageFont.truetype('arial.ttf', 14)
        big = ImageFont.truetype('arialbd.ttf', 20)
    except OSError:
        font = big = ImageFont.load_default()
    W, H = 1500, 1080
    sheet = Image.new('RGBA', (W, H), (40, 44, 52, 255))
    d = ImageDraw.Draw(sheet)
    S = 3

    def put(im, x, y, s=S):
        sheet.alpha_composite(im.resize((im.width * s, im.height * s), Image.NEAREST), (x, y))

    def minimap(states, me):
        im = Image.new('RGBA', (PANEL, PANEL), (0, 0, 0, 0))
        im.alpha_composite(mm_panel())
        for (r, c) in ROOMS:
            im.alpha_composite(mm_cell(states.get((r, c), 'grey')), (ORIGIN + c * PITCH, ORIGIN + r * PITCH))
        if me:
            (r, c, fx, fz, k) = me
            im.alpha_composite(mm_arrow(k), (ORIGIN + c * PITCH + int(fx * 9) - 3, ORIGIN + r * PITCH + int(fz * 9) - 3))
        return im

    base = {(2, 2): 'capture', (2, 4): 'capture', (4, 2): 'capture', (4, 4): 'capture',
            (2, 3): 'locked', (3, 2): 'locked', (3, 4): 'locked', (4, 3): 'locked', (3, 3): 'locked'}
    mid = {**base, **{(0, 3): 'gone', (2, 0): 'gone', (2, 6): 'gone', (6, 3): 'red_hi', (4, 0): 'red', (1, 1): 'red',
                        (2, 3): 'grey', (3, 2): 'grey', (3, 4): 'grey', (4, 3): 'grey'}}
    late = {k: 'gone' for k in ROOMS}
    late.update({(2, 2): 'red', (2, 4): 'capture', (3, 3): 'capture', (3, 4): 'grey', (4, 4): 'red_hi', (2, 3): 'grey', (4, 3): 'gone'})
    d.text((20, 10), 'Meltdown HUD preview (owner 2026-12-15) - minimap: start / melting / late (x3)', fill='white', font=big)
    for i, (st, me) in enumerate(((base, (4, 0, 0.5, 0.5, 2)), (mid, (3, 1, 0.3, 0.6, 1)), (late, (3, 3, 0.6, 0.4, 7)))):
        put(minimap(st, me), 20 + i * 290, 45)

    y0 = 330
    d.text((20, y0), 'Coin crate: side / top / block (x8)', fill='white', font=font)
    put(imgs['item/coin_crate_side'], 20, y0 + 20, 8)
    put(imgs['item/coin_crate_top'], 160, y0 + 20, 8)
    iso = Image.new('RGBA', (34, 34), (0, 0, 0, 0))                  # quick iso of the block
    side = imgs['item/coin_crate_side']
    top = imgs['item/coin_crate_top']
    for x in range(16):
        for y in range(16):
            iso.putpixel((x, 9 + y + x // 2), side.getpixel((x, y)))
            c = side.getpixel((x, y))
            iso.putpixel((16 + x, 9 + y + (15 - x) // 2), (int(c[0] * .78), int(c[1] * .78), int(c[2] * .78), 255))
            iso.putpixel((x + y, x // 2 - y // 2 + 8) if 0 <= x // 2 - y // 2 + 8 < 34 else (0, 0), top.getpixel((x, y)))
    put(iso, 300, y0 + 20, 4)

    d.text((480, y0), 'Door siren: bracket / lens off / lens lit (x8)', fill='white', font=font)
    put(imgs['item/siren_bracket'], 480, y0 + 20, 8)
    put(imgs['item/siren_off'], 620, y0 + 20, 8)
    put(imgs['item/siren_on'], 760, y0 + 20, 8)

    d.text((940, y0), 'Frozen player ice: side 16x30 + top (x6)', fill='white', font=font)
    fi = imgs['item/frozen_ice']
    bg = Image.new('RGBA', (16 * 6, 30 * 6), (70, 120, 90, 255))     # a "player" behind it to judge the translucency
    ImageDraw.Draw(bg).rectangle((30, 20, 66, 170), fill=(60, 60, 140, 255))
    bg.alpha_composite(fi.crop((0, 0, 16, 30)).resize((96, 180), Image.NEAREST))
    sheet.alpha_composite(bg, (940, y0 + 20))
    put(fi.crop((16, 0, 32, 16)), 1060, y0 + 20, 6)

    y1 = 580
    d.text((20, y1), 'Callout banners (core layout): FREEZE! / DOUBLE FREEZE! / TRIPLE FREEZE!', fill='white', font=font)
    for i, (name, title) in enumerate((('freeze', 'FREEZE!'), ('freeze2', 'DOUBLE FREEZE!'), ('freeze3', 'TRIPLE FREEZE!'))):
        x, y = 20 + i * 490, y1 + 25
        d.rounded_rectangle((x, y + 70, x + 460, y + 170), 8, fill=(20, 20, 26, 200))
        icon = imgs[f'callout/icon_{name}'].resize((144, 72), Image.NEAREST)
        sheet.alpha_composite(icon, (x + 158, y))
        d.text((x + 230, y + 85), title, fill=(80, 230, 240), font=big, anchor='mt')
        d.rectangle((x + 140, y + 125, x + 156, y + 141), fill=(220, 50, 50))           # team icon (core)
        d.rectangle((x + 162, y + 125, x + 178, y + 141), fill=(200, 160, 120))         # head (core change)
        d.text((x + 186, y + 125), 'VictimName', fill='white', font=font)

    y2 = 820
    d.text((20, y2), 'Round summary chat (pack glyphs x3, fallback below)', fill='white', font=font)
    chat = Image.new('RGBA', (900, 130), (0, 0, 0, 120))
    sheet.alpha_composite(chat, (20, y2 + 20))
    put(chat_game().resize((8, 8), Image.NEAREST), 30, y2 + 30)
    d.text((58, y2 + 30), "] Here's how you did this round:", fill=(85, 255, 255), font=big)
    d.text((24, y2 + 30), '[', fill=(85, 255, 255), font=big)
    put(chat_sword(), 70, y2 + 65)
    d.text((40, y2 + 65), '↳', fill=(170, 170, 170), font=big)
    d.text((100, y2 + 65), 'Eliminated 6 players.', fill=(170, 170, 170), font=big)
    put(chat_ice(), 70, y2 + 100)
    d.text((40, y2 + 100), '↳', fill=(170, 170, 170), font=big)
    d.text((100, y2 + 100), 'Froze 9 players.', fill=(170, 170, 170), font=big)
    d.text((960, y2 + 30), 'Without the pack: [☢] ... / ↳ ⚔ ... / ↳ ❄ ...', fill=(200, 200, 200), font=font)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    sheet.convert('RGB').save(path)
    print('preview', path)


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
    if '--sounds' in argv:
        sounds()
    entries, imgs = build(LIVE)
    if '--out' in argv:
        d = argv[argv.index('--out') + 1]
        for n, b in entries.items():
            p = os.path.join(d, n)
            os.makedirs(os.path.dirname(p), exist_ok=True)
            with open(p, 'wb') as f:
                f.write(b)
        print('wrote', len(entries), 'entries to', d)
    if '--write' in argv:
        write_live(entries)
    if '--preview' in argv or not ({'--out', '--write', '--sounds'} & set(argv)):
        i = argv.index('--preview') + 1 if '--preview' in argv else -1
        preview(imgs, argv[i] if 0 < i < len(argv) and not argv[i].startswith('--') else PREVIEW)


if __name__ == '__main__':
    main(sys.argv[1:])
