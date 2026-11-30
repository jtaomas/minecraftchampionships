"""Overlay build: LIVE zip + Dodgebolt look + kill sound  ->  resourcepack/dist/BlockShowdownPack_pvp.zip

    python src/overlay_pvp.py [path/to/live.zip]

The live server zip (plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip) holds far more than the
generator in build.py (mcc fonts/sounds/textures, callouts, hud.ttf ...), so this script never rebuilds from
pack/. It copies every entry of the live zip byte-for-byte and then adds / replaces only the entries below.
Everything drawn or synthesised here is original (own pixels, own samples).

Adds:
  * mcc:item/dodgebolt/*   bow (4 states, MCC event-bow palette), bolt (violet), arrow-holder badge
  * minecraft:entity/projectiles/spectral_arrow.png   violet bolt in flight (Dodgebolt is the only user)
  * minecraft:items/bow.json (CMD 7301 -> mcc dodgebolt bow incl. pulling, else vanilla) and items/spectral_arrow.json
    (CMD 7302/7303) for 1.21.4+ clients; models/item overrides serve <=1.21.3. Vanilla bow/arrow textures are NOT replaced.
  * font glyphs in minecraft:default  U+E0A0.. (round pips, crown medallion, bolt badge, player pip)
  * sounds  mcc.kill (killer), mcc.teammate_down (teammates)  ->  assets/mcmshow/sounds/kill*.ogg
  * font mcc:bar  top-timer plate + fill line pieces and spaces (McmHud.plated, HUD audit 2026-11-29)
"""
import hashlib
import io
import json
import os
import sys
import zipfile

import numpy as np
import soundfile as sf
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
REPO = os.path.dirname(ROOT)
sys.path.insert(0, HERE)
import sounds as S  # noqa: E402

LIVE = sys.argv[1] if len(sys.argv) > 1 else os.path.join(REPO, 'plugins', 'MinecraftMondayCore', 'pack', 'BlockShowdown_Pack.zip')
OUT = os.path.join(ROOT, 'dist', 'BlockShowdownPack_pvp.zip')
STAMP = (2026, 11, 29, 0, 0, 0)

# entries of an earlier build (global Dodgebolt look on every bow/arrow) that must NOT be in the output: vanilla art returns
DROP = {f'assets/minecraft/textures/item/{n}.png' for n in ('bow', 'bow_pulling_0', 'bow_pulling_1', 'bow_pulling_2', 'arrow')} | {
    'assets/minecraft/textures/entity/projectiles/arrow.png'}

# CustomModelData values (must match DodgeboltGame)
CMD_BOW, CMD_BOLT, CMD_HOLDER = 7301, 7302, 7303


# ------------------------------------------------------------------ sprites
def png(img):
    b = io.BytesIO()
    img.save(b, 'PNG', optimize=True)
    return b.getvalue()


def hexc(h, a=255):
    h = h.lstrip('#')
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def paint(size, layers, outline=None):
    """layers: list of (colour, [(x,y)...]) painted in order; optional 8-neighbour outline colour."""
    im = Image.new('RGBA', size, (0, 0, 0, 0))
    px = im.load()
    for col, pts in layers:
        for x, y in pts:
            if 0 <= x < size[0] and 0 <= y < size[1]:
                px[x, y] = col
    if outline:
        filled = {(x, y) for y in range(size[1]) for x in range(size[0]) if px[x, y][3]}
        for x, y in filled:
            for dx in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < size[0] and 0 <= ny < size[1] and (nx, ny) not in filled:
                        px[nx, ny] = outline
    return im


# violet bolt palette
V_OUT = hexc('#1c0d36')
V_DARK = hexc('#4b2290')
V_MID = hexc('#7d3fd6')
V_LIGHT = hexc('#b58af2')
V_WHITE = hexc('#f6f0ff')
V_FEATHER = hexc('#d9c8f7')
H_HEAD = hexc('#eceaf4')
H_HEAD_D = hexc('#8f8aa6')


def bolt_item():
    shaft = [(5, 10), (6, 9), (7, 8), (8, 7), (9, 6), (10, 5)]
    shaft_hi = [(6, 9), (8, 7)]
    head = [(14, 1), (13, 2), (12, 2), (13, 3), (12, 3), (11, 4), (12, 4), (11, 5)]
    head_d = [(11, 4), (12, 4), (11, 5)]
    barbs = [(11, 2), (13, 4)]
    fletch = [(4, 11), (3, 12), (2, 13), (3, 10), (5, 12), (4, 9), (6, 11), (2, 11), (4, 13), (1, 12), (3, 14)]
    layers = [
        (V_FEATHER, fletch),
        (V_WHITE, [(3, 10), (4, 9), (5, 12), (6, 11), (2, 11), (4, 13), (1, 12)]),
        (V_DARK, [(4, 11), (3, 12), (2, 13)]),
        (V_MID, shaft),
        (V_LIGHT, shaft_hi),
        (V_DARK, [(10, 5)]),
        (H_HEAD, head),
        (H_HEAD_D, head_d + barbs),
        (V_WHITE, [(14, 1), (13, 2)]),
    ]
    return paint((16, 16), layers, V_OUT)


def holder_badge():
    """Speech-pin badge: violet rounded square, white rim, point at the bottom, white arrow inside."""
    W = H = 16
    rim, fill, fill2 = hexc('#f2ecff'), hexc('#5a26a6'), hexc('#5a26a6')
    im = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    px = im.load()
    body = set()
    for y in range(1, 12):
        for x in range(2, 14):
            if (x in (2, 13)) and (y in (1, 11)):
                continue
            body.add((x, y))
    for i, y in enumerate((12, 13, 14)):  # the pin point
        for x in range(6 + i, 10 - i):
            body.add((x, y))
    for (x, y) in body:
        edge = any((x + dx, y + dy) not in body for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
        px[x, y] = rim if edge else (fill2 if y < 6 else fill)
    arrow = [(5, 9), (6, 8), (7, 7), (8, 6), (9, 5), (10, 4)]
    for x, y in arrow:
        px[x, y] = hexc('#ffffff')
    for x, y in [(9, 4), (11, 4), (10, 5), (10, 3), (11, 3), (11, 5)]:
        px[x, y] = hexc('#ffffff')
    for x, y in [(4, 8), (6, 10), (4, 9), (5, 10)]:
        px[x, y] = hexc('#cdbbf0')
    filled = {(x, y) for y in range(H) for x in range(W) if px[x, y][3]}
    for x, y in filled:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, ny = x + dx, y + dy
            if 0 <= nx < W and 0 <= ny < H and (nx, ny) not in filled:
                px[nx, ny] = (24, 10, 48, 255)
    return im


def recolor_bow(src):
    """Dark placeholder bows -> MCC event-bow palette: dark wood outline, brown limb, gold highlight, grey string."""
    m = {
        (26, 24, 30): hexc('#3a2410'),
        (40, 37, 46): hexc('#7a4f1c'),
        (56, 52, 63): hexc('#c08a2e'),
        (68, 68, 68): hexc('#5a5a5e'),
        (107, 107, 107): hexc('#8e8e94'),
        (150, 150, 150): hexc('#e9c46a'),
    }
    im = src.convert('RGBA')
    px = im.load()
    for y in range(im.height):
        for x in range(im.width):
            p = px[x, y]
            if p[3] and p[:3] in m:
                px[x, y] = m[p[:3]]
    return im


def spectral_entity(src):
    """Arrow entity sheet recoloured to the violet bolt (keeps the vanilla UV layout)."""
    m = {(38, 38, 46): V_DARK, (246, 246, 248): V_LIGHT, (206, 206, 214): V_FEATHER, (150, 150, 160): H_HEAD_D}
    im = src.convert('RGBA')
    px = im.load()
    for y in range(im.height):
        for x in range(im.width):
            p = px[x, y]
            if p[3] and p[:3] in m:
                px[x, y] = m[p[:3]]
    return im


# ------------------------------------------------------------------ HUD glyphs
def pip(won):
    im = Image.new('RGBA', (9, 9), (0, 0, 0, 0))
    px = im.load()
    ring = hexc('#ffffff') if not won else hexc('#7a4a00')
    inner = hexc('#2a2630') if not won else hexc('#f2b632')
    inner2 = hexc('#3a3542') if not won else hexc('#ffd868')
    for y in range(9):
        for x in range(9):
            d = ((x - 4) ** 2 + (y - 4) ** 2) ** 0.5
            if 3.1 < d <= 4.2:
                px[x, y] = ring
            elif d <= 3.1:
                px[x, y] = inner2 if (won and (x + y) % 2 == 0) else inner
    if won:
        px[3, 3] = hexc('#fff3b0')
        px[4, 3] = hexc('#fff3b0')
    return im


def crown_medal():
    rows = [
        '.G.GGG.G.',
        '.GGGGGGG.',
        '.GgGGGgG.',
        '.GGGGGGG.',
        '..DDDDD..',
    ]
    im = Image.new('RGBA', (9, len(rows)), (0, 0, 0, 0))
    px = im.load()
    pal = {'G': hexc('#f2b632'), 'g': hexc('#fff0a0'), 'D': hexc('#a8660c')}
    for y, r in enumerate(rows):
        for x, ch in enumerate(r[:9]):
            if ch in pal:
                px[x, y] = pal[ch]
    return im


def badge_glyph():
    return holder_badge().crop((1, 0, 15, 16))


def player_pip():
    rows = [
        '..XXX..',
        '.XXXXX.',
        '.XXXXX.',
        '..XXX..',
        '.XXXXX.',
        'XXXXXXX',
        'XXXXXXX',
    ]
    im = Image.new('RGBA', (7, 7), (0, 0, 0, 0))
    px = im.load()
    for y, r in enumerate(rows):
        for x, ch in enumerate(r):
            if ch == 'X':
                px[x, y] = (255, 255, 255, 255)
    return im


GLYPHS = [  # (name, codepoint, image, ascent)
    ('db_pip_empty', 0xE0A0, pip(False), 8),
    ('db_pip_won', 0xE0A1, pip(True), 8),
    ('db_crown', 0xE0A2, crown_medal(), 5),
    ('db_badge', 0xE0A3, badge_glyph(), 12),
    ('db_player', 0xE0A4, player_pip(), 7),
]


# ------------------------------------------------------------------ kill sound
def kill_sound():
    """Killer's confirm: tight impact + bright two-note bell 'ting-TING' + sparkle run + short room tail."""
    n = S.SR
    t = S.t_axis(0.2)
    thump = np.sin(2 * np.pi * np.cumsum(70 + 170 * np.exp(-t / 0.035)) / n) * S.env(len(t), 0.001, 0.07, 0, 0.03)
    click = S.highpass_fast(S.noise(0.04, 11), 3500) * S.env(int(0.04 * n), 0.0005, 0.008, 0, 0.01)
    crack = S.lowpass_fast(S.highpass_fast(S.noise(0.12, 5), 600), 5500) * S.env(int(0.12 * n), 0.0005, 0.03, 0, 0.02)
    b1 = S.bell(S.note_hz('E6'), 0.9, decay=0.28, bright=0.8)
    b2 = S.bell(S.note_hz('B6'), 1.0, decay=0.42, bright=0.9)
    b3 = S.bell(S.note_hz('E7'), 1.0, decay=0.5, bright=0.5)
    gl = [S.bell(S.note_hz(k), 0.45, decay=0.14, bright=0.4) for k in ('G#7', 'B7', 'E8')]
    dry = S.mix(1.3,
                (0.0, thump, 0.95), (0.0, click, 0.9), (0.0, crack, 0.55),
                (0.015, b1, 0.5), (0.085, b2, 0.62), (0.085, b3, 0.2),
                (0.17, gl[0], 0.17), (0.215, gl[1], 0.15), (0.26, gl[2], 0.13))
    ir_t = S.t_axis(0.45)
    ir = S.noise(0.45, 21) * np.exp(-ir_t / 0.11)
    ir[0] = 1.0
    ir = ir / np.sqrt(np.sum(ir ** 2))
    wet = np.convolve(dry, ir)[:len(dry)]
    out = dry * 0.82 + wet * 0.28
    return S.finish(out, 0.06)


def teammate_down():
    """Softer, lower cue for the killer's teammates: dry thud + one bell."""
    t = S.t_axis(0.18)
    thump = np.sin(2 * np.pi * np.cumsum(60 + 110 * np.exp(-t / 0.03)) / S.SR) * S.env(len(t), 0.001, 0.06, 0, 0.03)
    b = S.bell(S.note_hz('B5'), 0.6, decay=0.22, bright=0.6)
    out = S.mix(0.7, (0.0, thump, 0.8), (0.02, b, 0.5))
    return S.finish(out, 0.05)


def ogg(x):
    b = io.BytesIO()
    sf.write(b, x, S.SR, format='OGG', subtype='VORBIS')
    return b.getvalue()


# ------------------------------------------------------------------ top timer plate (HUD audit #5)
# MCC's top timer [BB21519, BB22106, SoTbar] is a dark translucent plate behind "LABEL: 00:20" with a thin coloured
# fill line along its bottom edge. McmHud.plated() builds it from these mcc:bar glyphs inside the boss bar name:
# plate pieces U+E100+k and line pieces U+E110+k are 2^k px wide (k = 0..8), U+E120+k / U+E130+k are -2^k / +2^k
# px spaces; U+E140+k are near-opaque strip pieces. Plate/strip: 14 px tall, ascent 10 (3 px above the cap line to 4 px under the baseline). Line: 1 px, white
# (tinted by the text colour), ascent -3 = the row just above the plate's bottom edge.
PLATE_RGBA = (255, 255, 255, 110)   # white: McmFx tints it (black for the timer)
STRIP_RGBA = (255, 255, 255, 235)   # near-opaque strip pieces U+E140+k (Dodgebolt's red FINAL DUEL banner)


def bar_font():
    files, provs = {}, []
    adv = {}
    for k in range(9):
        adv[chr(0xE120 + k)] = -(1 << k)
        adv[chr(0xE130 + k)] = 1 << k
    provs.append({'type': 'space', 'advances': adv})
    for k in range(9):
        w = 1 << k
        files[f'assets/mcc/textures/font/bar/plate_{w}.png'] = png(Image.new('RGBA', (w, 14), PLATE_RGBA))
        provs.append({'type': 'bitmap', 'file': f'mcc:font/bar/plate_{w}.png', 'ascent': 10, 'height': 14,
                      'chars': [chr(0xE100 + k)]})
        files[f'assets/mcc/textures/font/bar/strip_{w}.png'] = png(Image.new('RGBA', (w, 14), STRIP_RGBA))
        provs.append({'type': 'bitmap', 'file': f'mcc:font/bar/strip_{w}.png', 'ascent': 10, 'height': 14,
                      'chars': [chr(0xE140 + k)]})
        files[f'assets/mcc/textures/font/bar/line_{w}.png'] = png(Image.new('RGBA', (w, 1), (255, 255, 255, 255)))
        provs.append({'type': 'bitmap', 'file': f'mcc:font/bar/line_{w}.png', 'ascent': -3, 'height': 1,
                      'chars': [chr(0xE110 + k)]})
    files['assets/mcc/font/bar.json'] = jdump({'providers': provs})
    return files


# ------------------------------------------------------------------ assemble
def jdump(o):
    return (json.dumps(o, indent=1, ensure_ascii=True) + '\n').encode()


def build_additions(data):
    new = {}
    base = 'assets/mcc/textures/item/dodgebolt/'
    for n in ('bow', 'bow_pulling_0', 'bow_pulling_1', 'bow_pulling_2'):
        new[base + n + '.png'] = png(recolor_bow(Image.open(io.BytesIO(data[base + n + '.png']))))
    new[base + 'bolt.png'] = png(bolt_item())
    new[base + 'holder.png'] = png(holder_badge())
    new['assets/mcc/models/item/dodgebolt/holder.json'] = jdump({
        'parent': 'minecraft:item/generated', 'textures': {'layer0': 'mcc:item/dodgebolt/holder'}})
    sp = json.loads(data['assets/minecraft/models/item/spectral_arrow.json'])
    have = {o['predicate']['custom_model_data'] for o in sp['overrides']}
    assert CMD_BOLT in have
    if CMD_HOLDER not in have:
        sp['overrides'].append({'predicate': {'custom_model_data': CMD_HOLDER}, 'model': 'mcc:item/dodgebolt/holder'})
    new['assets/minecraft/models/item/spectral_arrow.json'] = jdump(sp)
    ent = 'assets/minecraft/textures/entity/projectiles/spectral_arrow.png'
    new[ent] = png(spectral_entity(Image.open(io.BytesIO(data[ent]))))

    # Owner 2026-11-30 (revised): the Dodgebolt bow/bolt art is ONLY for the CMD items (other games keep the vanilla
    # bow/arrow). Vanilla bow/bow_pulling_*/arrow item textures and the arrow entity are restored (DROP below).
    #  - <=1.21.3 clients: models/item/bow.json overrides on custom_model_data (already in the live zip).
    #  - 1.21.4+ clients (ViaVersion): they read assets/minecraft/items/<item>.json and ignore those overrides, so
    #    items/bow.json dispatches on custom_model_data (ViaVersion maps the legacy int to floats[0]). 1.21.1 ignores items/.
    def bow_defs(prefix):
        def m(n):
            return {'type': 'minecraft:model', 'model': prefix + n}
        return {'type': 'minecraft:condition', 'property': 'minecraft:using_item',
                'on_false': m('bow'),
                'on_true': {'type': 'minecraft:range_dispatch', 'property': 'minecraft:use_duration', 'scale': 0.05,
                            'entries': [{'threshold': 0.65, 'model': m('bow_pulling_1')},
                                        {'threshold': 0.9, 'model': m('bow_pulling_2')}],
                            'fallback': m('bow_pulling_0')}}
    new['assets/minecraft/items/bow.json'] = jdump({'model': {
        'type': 'minecraft:range_dispatch', 'property': 'minecraft:custom_model_data',
        'fallback': bow_defs('minecraft:item/'),
        'entries': [
            {'threshold': float(CMD_BOW), 'model': bow_defs('mcc:item/dodgebolt/')},
            {'threshold': float(CMD_BOW + 1), 'model': bow_defs('minecraft:item/')},
        ]}})
    new['assets/minecraft/items/spectral_arrow.json'] = jdump({'model': {
        'type': 'minecraft:range_dispatch', 'property': 'minecraft:custom_model_data',
        'fallback': {'type': 'minecraft:model', 'model': 'minecraft:item/spectral_arrow'},
        'entries': [
            {'threshold': float(CMD_BOLT), 'model': {'type': 'minecraft:model', 'model': 'mcc:item/dodgebolt/bolt'}},
            {'threshold': float(CMD_HOLDER), 'model': {'type': 'minecraft:model', 'model': 'mcc:item/dodgebolt/holder'}},
        ]}})

    fnt = json.loads(data['assets/minecraft/font/default.json'])
    # idempotent: the live zip may already be an earlier build of this overlay (deployed 2026-11-30) -> drop our glyphs
    fnt['providers'] = [p for p in fnt['providers'] if not str(p.get('file', '')).startswith('mcmshow:font/dodgebolt/')]
    used = set()
    for p in fnt['providers']:
        for row in p.get('chars', []):
            used.update(row)
        for ch in p.get('advances', {}):
            used.add(ch)
    provs = fnt['providers']
    for name, cp, img, asc in GLYPHS:
        assert chr(cp) not in used, hex(cp)
        assert asc <= img.height, name
        new[f'assets/mcmshow/textures/font/dodgebolt/{name}.png'] = png(img)
        pos = len(provs) - 1 if provs[-1]['type'] == 'space' else len(provs)
        provs.insert(pos, {'type': 'bitmap', 'file': f'mcmshow:font/dodgebolt/{name}.png', 'ascent': asc,
                           'height': img.height, 'chars': [chr(cp)]})
    new['assets/minecraft/font/default.json'] = jdump(fnt)

    new.update(bar_font())

    new['assets/mcmshow/sounds/kill.ogg'] = ogg(kill_sound())
    new['assets/mcmshow/sounds/kill_team.ogg'] = ogg(teammate_down())
    ms = json.loads(data['assets/minecraft/sounds.json'])
    ms['mcc.kill'] = {'sounds': [{'name': 'mcmshow:kill', 'volume': 1.0, 'pitch': 1.0, 'stream': False}]}
    ms['mcc.teammate_down'] = {'sounds': [{'name': 'mcmshow:kill_team', 'volume': 1.0, 'pitch': 1.0, 'stream': False}]}
    new['assets/minecraft/sounds.json'] = jdump(ms)
    mm = json.loads(data['assets/mcmshow/sounds.json'])
    mm['kill'] = {'sounds': [{'name': 'mcmshow:kill'}]}
    mm['kill_team'] = {'sounds': [{'name': 'mcmshow:kill_team'}]}
    new['assets/mcmshow/sounds.json'] = jdump(mm)
    return new


def main():
    zin = zipfile.ZipFile(LIVE)
    names = zin.namelist()
    data = {n: zin.read(n) for n in names}
    infos = {i.filename: i for i in zin.infolist()}
    new = build_additions(data)
    assert not any('pointed_dripstone' in n for n in list(data) + list(new)), 'pointed_dripstone present'

    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with zipfile.ZipFile(OUT, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as zo:
        for n in names:  # original order, original bytes unless replaced
            if n in DROP:
                continue
            zi = zipfile.ZipInfo(n, infos[n].date_time)
            zi.compress_type = zipfile.ZIP_DEFLATED
            zi.external_attr = infos[n].external_attr
            zo.writestr(zi, new.pop(n) if n in new else data[n])
        for n in sorted(new):
            zi = zipfile.ZipInfo(n, STAMP)
            zi.compress_type = zipfile.ZIP_DEFLATED
            zo.writestr(zi, new[n])
    sha = hashlib.sha1(open(OUT, 'rb').read()).hexdigest()
    with open(os.path.join(ROOT, 'dist', 'sha1_pvp.txt'), 'w') as f:
        f.write(sha + '\n')
    print(OUT, os.path.getsize(OUT), sha)


if __name__ == '__main__':
    main()
