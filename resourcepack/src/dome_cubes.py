"""Decision Dome game cubes, hidden "?" cube and Coin Modifier boards (owner 2026-12-15, REPORT §7.2/§7.3 step 1).

Recreates the MCC layout (a textured cube per sector, gold lids, a Coin Modifier board) with OUR art only: our game
icons (icons.GAME_ART + the new sprites below), our chunky logo-style pixel font, our palette (pixel.RAMPS) and our
gold. No MCC texture, logo or pixel is used; the frames in game-plugins/research/decision_dome_real/frames/ were
looked at for composition only.

Output (all under the mcmshow namespace, custom_model_data on minecraft:paper, range 16000-16099):
  assets/mcmshow/textures/item/dome/cube_<id>.png       128x128 side face (game-colour checker, icon, name)
  assets/mcmshow/textures/item/dome/cube_hidden.png     dark checker with a gold "?"
  assets/mcmshow/textures/item/dome/cube_lid.png        32x32 gold lid top (orange inset rim, corner studs, notches)
  assets/mcmshow/textures/item/dome/cube_lid_side.png   32x32, rows 0-5 = lid edge strip
  assets/mcmshow/textures/item/dome/board_<v>.png       256x256, top half = 2:1 Coin Modifier board (x1.0 .. x3.0, blank)
  assets/mcmshow/models/item/dome/*.json                cube = body + two overhanging lids; board = 2x1 slab
  assets/minecraft/models/item/paper.json               overrides 16000-16099 (1.21.1 - 1.21.3)
  assets/minecraft/items/paper.json                     range_dispatch entries 16000-16099 (1.21.4+)
Also writes game-plugins/DecisionDome/src/main/java/com/mcm/games/decisiondome/DomeCubeModels.java (id -> CMD) and the
preview sheet game-plugins/research/decision_dome_real/preview_cubes.png.

Run:  python resourcepack/src/dome_cubes.py            build, preview, Java constants, check against a temp copy of the live zip
      python resourcepack/src/dome_cubes.py --write    also patch plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip
Idempotent: every earlier dome/ file and every paper override in 16000-16099 is dropped first, then rewritten.
PackServer re-hashes the zip on startup, so there is no sha1 to copy.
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
sys.path.insert(0, HERE)
from pixel import render, RAMPS, rgb, lerp, outline_alpha, drop_shadow  # noqa: E402
import icons  # noqa: E402

ROOT = os.path.abspath(os.path.join(HERE, '..', '..'))
ZIP = os.path.join(ROOT, 'plugins', 'MinecraftMondayCore', 'pack', 'BlockShowdown_Pack.zip')
JAVA = os.path.join(ROOT, 'game-plugins', 'DecisionDome', 'src', 'main', 'java', 'com', 'mcm', 'games', 'decisiondome',
                    'DomeCubeModels.java')
PREVIEW = os.path.join(ROOT, 'game-plugins', 'research', 'decision_dome_real', 'preview_cubes.png')
NS = 'mcmshow'
TEX = f'assets/{NS}/textures/item/dome/'
MOD = f'assets/{NS}/models/item/dome/'
CMD_LO, CMD_HI = 16000, 16100

# ---------------------------------------------------------------- the game table
# id -> (cmd, name lines on the cube, face colour ramp). CMDs are fixed: never renumber, only append.
GAMES = {
    'acerace':        (16001, ['ACE RACE'], 'cyan'),
    'battlebox':      (16002, ['BATTLE BOX'], 'red'),
    'bingo':          (16003, ['BINGO'], 'yellow'),
    'lockout':        (16004, ['LOCKOUT'], 'dgray'),
    'buildmart':      (16005, ['BUILD MART'], 'aqua'),
    'dodgebolt':      (16006, ['DODGEBOLT'], 'blue'),
    'hitw':           (16007, ['HOLE IN', 'THE WALL'], 'lime'),
    'meltdown':       (16008, ['MELTDOWN'], 'ice'),
    'parkourtag':     (16009, ['PARKOUR', 'TAG'], 'pink'),
    'parkourwarrior': (16010, ['PARKOUR', 'WARRIOR'], 'orange'),
    'railroadrush':   (16011, ['RAILROAD', 'RUSH'], 'green'),
    'rocketspleef':   (16012, ['ROCKET', 'SPLEEF'], 'purple'),
    'sandsoftime':    (16013, ['SANDS OF', 'TIME'], 'sand'),
    'skybattle':      (16014, ['SKY BATTLE'], 'aqua'),
    'gridrunners':    (16015, ['GRID', 'RUNNERS'], 'indigo'),
    'tgttos':         (16016, ['TGTTOS'], 'lime'),
    'race':           (16017, ['RACE'], 'blue'),
    'hungergames':    (16018, ['HUNGER', 'GAMES'], 'green'),
    'skyblockle':     (16019, ['SKY', 'BLOCKLE'], 'blue'),
    'wizardbattle':   (16020, ['WIZARD', 'BATTLE'], 'indigo'),
    'sg':             (16021, ['SURVIVAL', 'GAMES'], 'coral'),
    'parkour':        (16022, ['PARKOUR'], 'lime'),
    'dropper':        (16023, ['DROPPER'], 'cyan'),
    'tntrun':         (16024, ['TNT RUN'], 'dgray'),
    'spleef':         (16025, ['SPLEEF'], 'ice'),
    'kitpvp':         (16026, ['BATTLE', 'ARENA'], 'coral'),
    'survival':       (16027, ['SPEED', 'SURVIVAL'], 'sand'),
    'oneshot':        (16028, ['ONE SHOT'], 'bronze'),
}
# ids that share another id's cube (same game, other plugin id)
ALIASES = {'mccskybattle': 'skybattle', 'meltdown15': 'meltdown', 'sandsoftime15': 'sandsoftime',
           'gridrunners15': 'gridrunners', 'gridrunnersmcc': 'gridrunners', 'hungergames_sg': 'hungergames'}
HIDDEN_CMD = 16000
BOARD_VALUES = ['1.0', '1.5', '2.0', '2.5', '3.0']
BOARD_CMD = {'blank': 16080, '1.0': 16081, '1.5': 16082, '2.0': 16083, '2.5': 16084, '3.0': 16085}

# ---------------------------------------------------------------- new icon sprites (games icons.py has no tile for)
NEW_ART = {
    'race': (['.W..........', '..W..BBB....', '.W...BBB....', '..W..BBBB...', '.....BBBBB..', '....BBBBBBBB',
              '...BBBBBBBBB', '...WWWWWWWWW'], None),
    'hungergames': (['..........SS', '.........S+S', '........SSS.', '.......SSS..', '......SSS...', '.....SSS....',
                     '.Y..SSS.....', '..YSSS......', '...YS.......', '..TYYY......', '.TT..Y......', 'TT..........'],
                    None),
    'sg': (['..........AA', '.........A+A', '........AAA.', '.......AAA..', '......AAA...', '.....AAA....',
            '.Y..AAA.....', '..YAAA......', '...YA.......', '..TYYY......', '.TT..Y......', 'TT..........'], None),
    'skyblockle': (['LLLLLLLLLLLL', 'LLLLLLLLLLLL', 'TTTTTTTTTTTT', 'TTTTTTTTTTTT', '.TTTTTTTTTT.', '..TTTTTTTT..',
                    '...EEEEEE...', '....EEEE....', '.....EE.....'], None),
    'wizardbattle': (['.......PP...', '......PPP...', '.....PPPP...', '.....PPYP...', '....PPPPP...', '....PYPPPP..',
                      '...PPPPPPP..', '...PPPPPPPP.', '..YYYYYYYYY.', 'PPPPPPPPPPPP', '.PPPPPPPPPP.'], None),
    'parkour': (['.........WW.', '.......WWWW.', '......WWWWW.', '.....WWWWW..', '....WWWWW...', '...WWWWW....',
                 '..WWWWW.....', '..WWWW......', '.WW.........', 'W...........'], None),
    'dropper': (['....SSSS....', '....SSSS....', '....SSSS....', '.SSSSSSSSSS.', '..SSSSSSSS..', '...SSSSSS...',
                 '....SSSS....', '.....SS.....', '............', 'AAAAAAAAAAAA', 'aaaaaaaaaaaa'], None),
    'tntrun': (['....EE......', '.....E......', 'RRRRRRRRRRRR', 'RRRRRRRRRRRR', 'WWWWWWWWWWWW', 'XXXWXWWXWXXX',
                'WXWWXXWXWWXW', 'WXWWXWXXWWXW', 'WWWWWWWWWWWW', 'RRRRRRRRRRRR', 'RRRRRRRRRRRR'],
               {'W': ('bone', 'base'), 'X': ('ink', 'base')}),
    'spleef': (['.........AAA', '........AAAA', '........AAAA', '.......TAAA.', '......TT....', '.....TT.....',
                '....TT......', '...TT.......', '..TT........', '.TT.........', 'TT..........'], None),
    'kitpvp': (['.SSS....SSS.', 'SSSSS..SSSSS', 'SSSSSSSSSSSS', '.SSSSSSSSSS.', '..SSSSSSSS..', '..SSSSSSSS..',
                '..SSSSSSSS..', '..SSSSSSSS..', '...SSSSSS...'], None),
    'survival': (['......T.....', '.....TNN....', '....T.NNN...', '..RRRTRRR...', '.RRRRRRRRR..', 'RR+RRRRRRRR.',
                  'RRRRRRRRRRR.', 'RRRRRRRRRRR.', '.RRRRRRRRR..', '..RRRRRRR...', '...RR.RR....'], None),
    'oneshot': (icons.HUD['BOW'], None),
}

# ---------------------------------------------------------------- our chunky 7px display font (2px stems)
# Same face as pixel.FONT7 (the BLOCK SHOWDOWN logo), completed to A-Z, 0-9 and a few signs. Kept here, not in
# pixel.py, so the shared logo font is not touched.
F7 = {
    'A': ['.XXX.', 'XX.XX', 'XX.XX', 'XXXXX', 'XX.XX', 'XX.XX', 'XX.XX'],
    'B': ['XXXX.', 'XX.XX', 'XX.XX', 'XXXX.', 'XX.XX', 'XX.XX', 'XXXX.'],
    'C': ['.XXXX', 'XX...', 'XX...', 'XX...', 'XX...', 'XX...', '.XXXX'],
    'D': ['XXXX.', 'XX.XX', 'XX.XX', 'XX.XX', 'XX.XX', 'XX.XX', 'XXXX.'],
    'E': ['XXXXX', 'XX...', 'XX...', 'XXXX.', 'XX...', 'XX...', 'XXXXX'],
    'F': ['XXXXX', 'XX...', 'XX...', 'XXXX.', 'XX...', 'XX...', 'XX...'],
    'G': ['.XXXX', 'XX...', 'XX...', 'XX.XX', 'XX.XX', 'XX.XX', '.XXXX'],
    'H': ['XX.XX', 'XX.XX', 'XX.XX', 'XXXXX', 'XX.XX', 'XX.XX', 'XX.XX'],
    'I': ['XXXX', '.XX.', '.XX.', '.XX.', '.XX.', '.XX.', 'XXXX'],
    'J': ['...XX', '...XX', '...XX', '...XX', 'XX.XX', 'XX.XX', '.XXX.'],
    'K': ['XX.XX', 'XX.XX', 'XXXX.', 'XXX..', 'XXXX.', 'XX.XX', 'XX.XX'],
    'L': ['XX...', 'XX...', 'XX...', 'XX...', 'XX...', 'XX...', 'XXXXX'],
    'M': ['XX...XX', 'XXX.XXX', 'XXXXXXX', 'XX.X.XX', 'XX...XX', 'XX...XX', 'XX...XX'],
    'N': ['XX..XX', 'XXX.XX', 'XXXXXX', 'XX.XXX', 'XX..XX', 'XX..XX', 'XX..XX'],
    'O': ['.XXX.', 'XX.XX', 'XX.XX', 'XX.XX', 'XX.XX', 'XX.XX', '.XXX.'],
    'P': ['XXXX.', 'XX.XX', 'XX.XX', 'XXXX.', 'XX...', 'XX...', 'XX...'],
    'Q': ['.XXX.', 'XX.XX', 'XX.XX', 'XX.XX', 'XX.XX', 'XX.X.', '.XX.X'],
    'R': ['XXXX.', 'XX.XX', 'XX.XX', 'XXXX.', 'XXXX.', 'XX.XX', 'XX.XX'],
    'S': ['.XXXX', 'XX...', 'XX...', '.XXX.', '...XX', '...XX', 'XXXX.'],
    'T': ['XXXXXX', '..XX..', '..XX..', '..XX..', '..XX..', '..XX..', '..XX..'],
    'U': ['XX.XX', 'XX.XX', 'XX.XX', 'XX.XX', 'XX.XX', 'XX.XX', '.XXX.'],
    'V': ['XX.XX', 'XX.XX', 'XX.XX', 'XX.XX', 'XX.XX', '.XXX.', '..X..'],
    'W': ['XX...XX', 'XX...XX', 'XX...XX', 'XX.X.XX', 'XXXXXXX', 'XXX.XXX', 'XX...XX'],
    'X': ['XX.XX', 'XX.XX', '.XXX.', '..X..', '.XXX.', 'XX.XX', 'XX.XX'],
    'Y': ['XX..XX', 'XX..XX', '.XXXX.', '..XX..', '..XX..', '..XX..', '..XX..'],
    'Z': ['XXXXX', '...XX', '..XX.', '.XX..', 'XX...', 'XX...', 'XXXXX'],
    '0': ['.XXX.', 'XX.XX', 'XX.XX', 'XX.XX', 'XX.XX', 'XX.XX', '.XXX.'],
    '1': ['.XX', 'XXX', '.XX', '.XX', '.XX', '.XX', '.XX'],
    '2': ['XXXX.', '...XX', '...XX', '.XXX.', 'XX...', 'XX...', 'XXXXX'],
    '3': ['XXXX.', '...XX', '...XX', '.XXX.', '...XX', '...XX', 'XXXX.'],
    '4': ['XX.XX', 'XX.XX', 'XX.XX', 'XXXXX', '...XX', '...XX', '...XX'],
    '5': ['XXXXX', 'XX...', 'XX...', 'XXXX.', '...XX', '...XX', 'XXXX.'],
    '6': ['.XXX.', 'XX...', 'XX...', 'XXXX.', 'XX.XX', 'XX.XX', '.XXX.'],
    '7': ['XXXXX', '...XX', '...XX', '..XX.', '..XX.', '.XX..', '.XX..'],
    '8': ['.XXX.', 'XX.XX', 'XX.XX', '.XXX.', 'XX.XX', 'XX.XX', '.XXX.'],
    '9': ['.XXX.', 'XX.XX', 'XX.XX', '.XXXX', '...XX', '...XX', '.XXX.'],
    '.': ['..', '..', '..', '..', '..', 'XX', 'XX'],
    'x': ['.....', '.....', 'XX.XX', '.XXX.', '..X..', '.XXX.', 'XX.XX'],
    '?': ['.XXXX.', 'XX..XX', '....XX', '...XX.', '..XX..', '......', '..XX..'],
    '!': ['XX', 'XX', 'XX', 'XX', 'XX', '..', 'XX'],
    ' ': ['...', '...', '...', '...', '...', '...', '...'],
}


def text_mask(text, k=1, spacing=1):
    glyphs = [F7[c] for c in text]
    w = sum(len(g[0]) for g in glyphs) + spacing * (len(glyphs) - 1)
    m = np.zeros((7, w), bool)
    x = 0
    for g in glyphs:
        for y in range(7):
            for gx, ch in enumerate(g[y]):
                if ch == 'X':
                    m[y, x + gx] = True
        x += len(g[0]) + spacing
    if k > 1:
        m = np.kron(m, np.ones((k, k), bool))
    return m


def styled(text, k, top, bottom, outline, shadow, spacing=1, shine=None):
    """Gradient text, 1 px diagonal outline and a 1 px drop shadow (same recipe as pixel.styled_text)."""
    m = text_mask(text, k, spacing)   # spacing in font pixels (kron scales it with k)
    h, w = m.shape
    a = np.zeros((h, w, 4), np.uint8)
    for y in range(h):
        a[y][m[y]] = lerp(top, bottom, y / max(1, h - 1))
    if shine is not None:
        edge = m & ~np.roll(m, 1, 0)
        edge[0] |= m[0]
        a[edge] = shine
    img = outline_alpha(Image.fromarray(a), outline, diag=True)
    if shadow is not None:
        img = drop_shadow(img, shadow, dy=max(1, k // 2))
    return img


WHITE_TOP, WHITE_BOT = rgb('#ffffff'), rgb('#dcd8ea')
GOLD_TOP, GOLD_BOT = rgb('#fff3a8'), rgb('#f29a1f')
INK = rgb('#140f2e')
SHADOW = rgb('#0a0818', 170)


# ---------------------------------------------------------------- textures
def symbol(gid):
    if gid in NEW_ART:
        rows, legend = NEW_ART[gid]
    else:
        rows, legend, _ = icons.GAME_ART[gid]
    img = render(rows, legend)
    return img.crop(img.getbbox())


def checker(size, ramp, cells=4):
    """Game-colour checker: two close tones of the ramp, a dark 2 px frame line and a soft top light."""
    r = RAMPS[ramp]
    a, b = lerp(r[2], r[3], 0.25), lerp(r[2], r[1], 0.30)
    img = Image.new('RGBA', (size, size))
    px = img.load()
    cell = size // cells
    for y in range(size):
        for x in range(size):
            c = a if ((x // cell) + (y // cell)) % 2 == 0 else b
            c = lerp(c, r[4], max(0.0, 0.10 - y / size * 0.2))
            if x < 2 or y < 2 or x >= size - 2 or y >= size - 2:
                c = r[0]
            px[x, y] = c
    return img


def shadowed(img, alpha=90, dx=2, dy=2):
    a = np.array(img)
    s = np.zeros((a.shape[0] + dy, a.shape[1] + dx, 4), np.uint8)
    s[dy:, dx:][a[:, :, 3] > 0] = (0, 0, 0, alpha)
    out = Image.fromarray(s)
    out.alpha_composite(img, (0, 0))
    return out


# body face rows 2.5..13.5 of 16 are visible (the lids cover the rest): 20..108 of 128 px
VIS_TOP, VIS_BOT = 20, 108


def fit_text(line, ramp, maxw=122):
    for k, sp in ((2, 1), (2, 0), (1, 1)):
        t = styled(line, k, WHITE_TOP, WHITE_BOT, RAMPS[ramp][0], SHADOW, spacing=sp, shine=rgb('#ffffff'))
        if t.width <= maxw:
            return t
    return t


def cube_side(gid):
    _, lines, ramp = GAMES[gid]
    face = checker(128, ramp)
    texts = [fit_text(l, ramp) for l in lines]
    text_h = sum(t.height for t in texts) + 2 * (len(texts) - 1)
    sym = symbol(gid)
    room = (VIS_BOT - VIS_TOP) - text_h - 8
    k = max(1, min(room // sym.height, 100 // sym.width, 5))
    big = shadowed(sym.resize((sym.width * k, sym.height * k), Image.NEAREST), dx=k // 2 + 1, dy=k // 2 + 1)
    total = big.height + 4 + text_h
    y = VIS_TOP + max(2, ((VIS_BOT - VIS_TOP) - total) // 2)
    face.alpha_composite(big, ((128 - big.width) // 2 + 1, y))
    y += big.height + 4
    for t in texts:
        face.alpha_composite(t, ((128 - t.width) // 2, y))
        y += t.height + 2
    return face


def question_mark(k):
    return styled('?', k, GOLD_TOP, GOLD_BOT, INK, SHADOW, shine=rgb('#fffbe0'))


def cube_hidden():
    face = checker(128, 'ink')
    q = question_mark(9)
    face.alpha_composite(q, ((128 - q.width) // 2, VIS_TOP + ((VIS_BOT - VIS_TOP) - q.height) // 2))
    return face


def lid_top():
    g = RAMPS['gold']
    o = RAMPS['orange']
    img = Image.new('RGBA', (32, 32), g[3])
    px = img.load()
    for y in range(32):
        for x in range(32):
            c = lerp(g[3], g[2], (x + y) / 62)
            if x in (0, 31) or y in (0, 31):
                c = g[1]
            ring = (x in (4, 5, 26, 27) and 4 <= y <= 27) or (y in (4, 5, 26, 27) and 4 <= x <= 27)
            if ring:
                c = o[2] if (x in (4, 26) or y in (4, 26)) else o[1]
            px[x, y] = c
    for cx, cy in ((3, 3), (26, 3), (3, 26), (26, 26)):        # corner studs
        for dy in range(3):
            for dx in range(3):
                px[cx + dx, cy + dy] = g[4] if (dx, dy) == (0, 0) else o[1]
    for i in range(3):                                         # centre notch on every edge
        for d in range(-2 + i, 3 - i):
            px[16 + d, 1 + i] = o[1]
            px[16 + d, 30 - i] = o[1]
            px[1 + i, 16 + d] = o[1]
            px[30 - i, 16 + d] = o[1]
    return img


def lid_side():
    g = RAMPS['gold']
    o = RAMPS['orange']
    img = Image.new('RGBA', (32, 32), g[2])
    px = img.load()
    for x in range(32):
        for y in range(6):
            px[x, y] = [g[4], g[3], g[3], o[1], g[2], g[1]][y]
    for i in range(3):                                         # small centre notch, as on the lid top
        for d in range(-2 + i, 3 - i):
            px[16 + d, 1 + i] = o[2]
    return img


def board(value):
    """2:1 Coin Modifier board in the top half of a 256x256 texture: indigo frame, coral face, gold lettering."""
    W, H = 256, 128
    img = Image.new('RGBA', (256, 256), rgb('#15163a'))
    px = img.load()
    face_t, face_b = rgb('#ff6a5f'), rgb('#b0222e')
    for y in range(H):
        for x in range(W):
            if x < 8 or y < 8 or x >= W - 8 or y >= H - 8:
                c = rgb('#23255c') if (x + y) % 8 < 4 else rgb('#1b1d4a')
                if x in (0, W - 1) or y in (0, H - 1):
                    c = rgb('#0f0f2a')
            elif x < 10 or y < 10 or x >= W - 10 or y >= H - 10:
                c = RAMPS['gold'][2] if x < 10 or y < 10 else RAMPS['gold'][1]
            else:
                c = lerp(face_t, face_b, (y - 10) / (H - 20))
                if ((x // 12) + (y // 12)) % 2 == 0:
                    c = lerp(c, rgb('#ffffff'), 0.05)
            px[x, y] = c
    t = styled('COIN MODIFIER', 3, GOLD_TOP, GOLD_BOT, rgb('#3a0a10'), SHADOW, shine=rgb('#fffbe0'))
    img.alpha_composite(t, ((W - t.width) // 2, 16))
    coin = icons.hud_icons()['COIN']
    coin = coin.resize((coin.width * 3, coin.height * 3), Image.NEAREST)
    if value != 'blank':
        v = styled('x' + value, 6, GOLD_TOP, GOLD_BOT, rgb('#3a0a10'), SHADOW, shine=rgb('#fffbe0'))
        vy = 16 + t.height + 8
        img.alpha_composite(v, ((W - v.width) // 2, vy))
        arrow = render(['Y...', 'YY..', 'YYY.', 'YYYY', 'YYY.', 'YY..', 'Y...'])
        arrow = arrow.resize((arrow.width * 3, arrow.height * 3), Image.NEAREST)
        ay = vy + (v.height - arrow.height) // 2
        img.alpha_composite(arrow, ((W - v.width) // 2 - arrow.width - 8, ay))
        img.alpha_composite(arrow.transpose(Image.FLIP_LEFT_RIGHT), ((W + v.width) // 2 + 8, ay))
        img.alpha_composite(coin, (16, H - 16 - coin.height))
        img.alpha_composite(coin, (W - 16 - coin.width, H - 16 - coin.height))
    return img


# ---------------------------------------------------------------- models
def cube_model(side_tex):
    side = f'{NS}:item/dome/{side_tex}'
    body_faces = {f: {'uv': [0, 2.5, 16, 13.5], 'texture': '#side'} for f in ('north', 'east', 'south', 'west')}

    def lid(y0, y1):
        faces = {f: {'uv': [0, 0, 16, 3], 'texture': '#lidside'} for f in ('north', 'east', 'south', 'west')}
        faces['up'] = {'uv': [0, 0, 16, 16], 'texture': '#lid'}
        faces['down'] = {'uv': [0, 0, 16, 16], 'texture': '#lid'}
        return {'from': [-0.75, y0, -0.75], 'to': [16.75, y1, 16.75], 'faces': faces}

    return {
        'ambientocclusion': False,
        'textures': {'side': side, 'lid': f'{NS}:item/dome/cube_lid', 'lidside': f'{NS}:item/dome/cube_lid_side',
                     'particle': side},
        'elements': [
            {'from': [0, 2.5, 0], 'to': [16, 13.5, 16], 'shade': False, 'faces': body_faces},
            lid(-0.5, 2.5),
            lid(13.5, 16.5),
        ],
        'display': {'gui': {'rotation': [30, 225, 0], 'scale': [0.55, 0.55, 0.55]},
                    'fixed': {'scale': [0.6, 0.6, 0.6]}},
    }


def board_model(tex):
    t = f'{NS}:item/dome/{tex}'
    face = {'uv': [0, 0, 16, 8], 'texture': '#face'}
    edge = {'uv': [0, 0, 0.25, 0.25], 'texture': '#face'}
    return {
        'ambientocclusion': False,
        'textures': {'face': t, 'particle': t},
        'elements': [{'from': [-8, 4, 7.25], 'to': [24, 20, 8.75], 'shade': False,
                      'faces': {'north': face, 'south': face, 'east': edge, 'west': edge, 'up': edge, 'down': edge}}],
        'display': {'gui': {'scale': [0.4, 0.4, 0.4]}},
    }


# ---------------------------------------------------------------- build
def png_bytes(img):
    b = io.BytesIO()
    img.save(b, 'PNG', optimize=True)
    return b.getvalue()


def jbytes(obj):
    return (json.dumps(obj, indent=1) + '\n').encode('utf-8')


def build():
    out, images = {}, {}
    entries = []                                   # (cmd, model id)
    for gid, (cmd, _, _) in GAMES.items():
        img = cube_side(gid)
        images['cube_' + gid] = img
        out[TEX + f'cube_{gid}.png'] = png_bytes(img)
        out[MOD + f'cube_{gid}.json'] = jbytes(cube_model(f'cube_{gid}'))
        entries.append((cmd, f'dome/cube_{gid}'))
    hid = cube_hidden()
    images['cube_hidden'] = hid
    out[TEX + 'cube_hidden.png'] = png_bytes(hid)
    out[MOD + 'cube_hidden.json'] = jbytes(cube_model('cube_hidden'))
    entries.append((HIDDEN_CMD, 'dome/cube_hidden'))
    images['cube_lid'] = lid_top()
    images['cube_lid_side'] = lid_side()
    out[TEX + 'cube_lid.png'] = png_bytes(images['cube_lid'])
    out[TEX + 'cube_lid_side.png'] = png_bytes(images['cube_lid_side'])
    for v, cmd in BOARD_CMD.items():
        name = 'board_' + v.replace('.', '_')
        images[name] = board(v)
        out[TEX + name + '.png'] = png_bytes(images[name])
        out[MOD + name + '.json'] = jbytes(board_model(name))
        entries.append((cmd, 'dome/' + name))
    cmds = [c for c, _ in entries]
    assert len(cmds) == len(set(cmds)) and all(CMD_LO <= c < CMD_HI for c in cmds), 'CMD clash'
    return out, images, sorted(entries)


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
    return jbytes(m), jbytes(it)


def patch_zip(path, out, entries):
    tmp = path + '.tmp'
    with zipfile.ZipFile(path) as zin:
        models, items = patch_paper(zin.read('assets/minecraft/models/item/paper.json'),
                                    zin.read('assets/minecraft/items/paper.json'), entries)
        skip = {'assets/minecraft/models/item/paper.json', 'assets/minecraft/items/paper.json'}
        with zipfile.ZipFile(tmp, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as zout:
            for item in zin.infolist():
                if item.filename in skip or item.filename.startswith(TEX) or item.filename.startswith(MOD):
                    continue
                zout.writestr(item, zin.read(item.filename))
            zout.writestr('assets/minecraft/models/item/paper.json', models)
            zout.writestr('assets/minecraft/items/paper.json', items)
            for name, data in sorted(out.items()):
                zout.writestr(name, data)
    shutil.move(tmp, path)


def verify(path):
    """Every paper override / dispatch entry in our range resolves to a model, and every model texture exists."""
    bad = []
    with zipfile.ZipFile(path) as z:
        names = set(z.namelist())
        m = json.loads(z.read('assets/minecraft/models/item/paper.json'))
        it = json.loads(z.read('assets/minecraft/items/paper.json'))
        vals = [o['predicate']['custom_model_data'] for o in m['overrides']]
        if vals != sorted(vals) or len(vals) != len(set(vals)):
            bad.append('paper overrides unsorted/duplicated')
        th = [e['threshold'] for e in it['model']['entries']]
        if th != sorted(th):
            bad.append('items/paper.json unsorted')
        models = [o['model'] for o in m['overrides'] if CMD_LO <= o['predicate']['custom_model_data'] < CMD_HI]
        models += [e['model']['model'] for e in it['model']['entries'] if CMD_LO <= e['threshold'] < CMD_HI]
        for mid in models:
            ns, p = mid.split(':', 1)
            mp = f'assets/{ns}/models/{p}.json'
            if mp not in names:
                bad.append('missing model ' + mp)
                continue
            for t in json.loads(z.read(mp))['textures'].values():
                tns, tp = t.split(':', 1)
                tpath = f'assets/{tns}/textures/{tp}.png'
                if tpath not in names:
                    bad.append('missing texture ' + tpath)
                else:
                    im = Image.open(io.BytesIO(z.read(tpath)))
                    if im.width != im.height:
                        bad.append('non-square texture ' + tpath)
    return bad, len(models) // 2


# ---------------------------------------------------------------- Java constants
def write_java():
    lines = ['package com.mcm.games.decisiondome;', '', 'import java.util.Locale;', 'import java.util.Map;', '',
             '/**',
             ' * custom_model_data of the Decision Dome cube and board models on minecraft:paper (resource pack).',
             ' * GENERATED by resourcepack/src/dome_cubes.py - do not edit by hand, re-run the script.',
             ' * owner 2026-12-15: game cubes, hidden "?" cube and Coin Modifier boards (REPORT 7.2).',
             ' */',
             'final class DomeCubeModels {',
             '    private DomeCubeModels() {}', '',
             f'    /** Hidden / removed game: dark cube with a gold "?". */',
             f'    static final int HIDDEN = {HIDDEN_CMD};',
             f'    /** Coin Modifier board without a value (the value is then a TextDisplay). */',
             f'    static final int BOARD_BLANK = {BOARD_CMD["blank"]};', '',
             '    private static final Map<String, Integer> CUBES = Map.ofEntries(']
    rows = [f'            Map.entry("{g}", {c})' for g, (c, _, _) in GAMES.items()]
    rows += [f'            Map.entry("{a}", {GAMES[t][0]})' for a, t in ALIASES.items()]
    lines.append(',\n'.join(rows) + ');')
    lines += ['', '    private static final Map<String, Integer> BOARDS = Map.of(']
    lines.append(',\n'.join(f'            "{v}", {BOARD_CMD[v]}' for v in BOARD_VALUES) + ');')
    lines += ['',
              '    /** Cube model of a game id, or -1 when the pack has no cube for it (then a generic look is used). */',
              '    static int cube(String gameId) {',
              '        if (gameId == null) return -1;',
              '        return CUBES.getOrDefault(gameId.trim().toLowerCase(Locale.ROOT), -1);',
              '    }', '',
              '    /** Board model showing exactly this multiplier ("x1.0" .. "x3.0"), or -1 if no texture has it. */',
              '    static int board(double multiplier) {',
              '        String key = String.format(Locale.ROOT, "%.1f", multiplier);',
              '        if (Math.abs(Double.parseDouble(key) - multiplier) > 1e-6) return -1;',
              '        return BOARDS.getOrDefault(key, -1);',
              '    }',
              '}', '']
    with open(JAVA, 'w', encoding='utf-8', newline='\n') as f:
        f.write('\n'.join(lines))


# ---------------------------------------------------------------- preview (isometric, approximates the model)
def _affine_face(canvas, tex, p0, p1, p2, shade=1.0):
    """Paste tex so its (0,0)->p0, (w,0)->p1, (0,h)->p2 on canvas (painter's order)."""
    w, h = tex.size
    ux, uy = (p1[0] - p0[0]) / w, (p1[1] - p0[1]) / w
    vx, vy = (p2[0] - p0[0]) / h, (p2[1] - p0[1]) / h
    det = ux * vy - uy * vx
    if abs(det) < 1e-9:
        return
    ia, ib, ic, id_ = vy / det, -vx / det, -uy / det, ux / det
    coeffs = (ia, ib, -(ia * p0[0] + ib * p0[1]), ic, id_, -(ic * p0[0] + id_ * p0[1]))
    if shade != 1.0:
        a = np.array(tex).astype(float)
        a[:, :, :3] *= shade
        tex = Image.fromarray(a.clip(0, 255).astype(np.uint8))
    layer = tex.transform(canvas.size, Image.AFFINE, coeffs, resample=Image.NEAREST)
    canvas.alpha_composite(layer)


def _iso(x, y, z, s, ox, oy):
    return (ox + (x - z) * 0.866 * s, oy + (x + z) * 0.5 * s - y * s)


def draw_box(canvas, frm, to, tex, s, ox, oy, shade=True):
    """Draw the up, south (+z) and east (+x) faces of a box; tex = {'up': (img, uv), 'side': (img, uv)}."""
    (x0, y0, z0), (x1, y1, z1) = frm, to

    def crop(img, uv):
        k = img.width / 16
        return img.crop((int(uv[0] * k), int(uv[1] * k), max(int(uv[0] * k) + 1, int(uv[2] * k)),
                         max(int(uv[1] * k) + 1, int(uv[3] * k))))

    side = crop(*tex['side'])
    sup = crop(*tex['up'])
    P = lambda x, y, z: _iso(x, y, z, s, ox, oy)  # noqa: E731
    # south face: left edge at x0, top at y1
    _affine_face(canvas, side, P(x0, y1, z1), P(x1, y1, z1), P(x0, y0, z1), 0.82 if shade else 1.0)
    # east face
    _affine_face(canvas, side, P(x1, y1, z1), P(x1, y1, z0), P(x1, y0, z1), 0.66 if shade else 1.0)
    # up face
    _affine_face(canvas, sup, P(x0, y1, z0), P(x1, y1, z0), P(x0, y1, z1), 1.0)


def iso_cube(side, lid, lidside, s=6):
    canvas = Image.new('RGBA', (int(22 * 0.866 * s * 2) + 20, int(36 * s)), (0, 0, 0, 0))
    ox, oy = canvas.width / 2, 20 * s
    lidt = {'up': (lid, [0, 0, 16, 16]), 'side': (lidside, [0, 0, 16, 3])}
    draw_box(canvas, (-0.75, -0.5, -0.75), (16.75, 2.5, 16.75), lidt, s / 1.0, ox - 8 * 0 * s, oy)
    draw_box(canvas, (0, 2.5, 0), (16, 13.5, 16), {'up': (lid, [0, 0, 16, 16]), 'side': (side, [0, 2.5, 16, 13.5])},
             s, ox, oy, shade=False)
    draw_box(canvas, (-0.75, 13.5, -0.75), (16.75, 16.5, 16.75), lidt, s, ox, oy)
    return canvas.crop(canvas.getbbox())


def preview(images):
    from PIL import ImageDraw, ImageFont
    try:
        font = ImageFont.truetype('arial.ttf', 14)
        big = ImageFont.truetype('arial.ttf', 20)
    except OSError:
        font = big = ImageFont.load_default()
    ids = ['hidden'] + list(GAMES)
    cubes = [(i, iso_cube(images['cube_' + i], images['cube_lid'], images['cube_lid_side'])) for i in ids]
    cw = max(c.width for _, c in cubes) + 16
    ch = max(c.height for _, c in cubes) + 28
    cols = 8
    rows = (len(cubes) + cols - 1) // cols
    faces_h = 2 * (128 + 24)
    boards_h = 128 * 2 + 40
    W = cols * cw + 32
    H = 50 + rows * ch + 30 + faces_h + 30 + boards_h + 20
    sheet = Image.new('RGBA', (W, H), (40, 44, 58, 255))
    d = ImageDraw.Draw(sheet)
    d.text((16, 12), 'Decision Dome cubes + Coin Modifier boards (resourcepack/src/dome_cubes.py, our art only)',
           font=big, fill=(255, 216, 74, 255))
    y = 50
    for n, (gid, img) in enumerate(cubes):
        cx, cy = 16 + (n % cols) * cw, y + (n // cols) * ch
        sheet.alpha_composite(img, (cx + (cw - img.width) // 2, cy))
        label = gid if gid == 'hidden' else f'{gid} #{GAMES[gid][0]}'
        d.text((cx + 4, cy + ch - 24), label, font=font, fill=(220, 224, 240, 255))
    y += rows * ch + 10
    d.text((16, y), 'Flat side faces (128 px; the lids cover the top and bottom 20 px)', font=big,
           fill=(255, 216, 74, 255))
    y += 30
    x = 16
    for gid in ['hidden', 'battlebox', 'buildmart', 'hitw', 'parkourwarrior', 'sandsoftime', 'tgttos']:
        img = images['cube_' + gid]
        sheet.alpha_composite(img, (x, y))
        x += 128 + 12
    sheet.alpha_composite(images['cube_lid'].resize((96, 96), Image.NEAREST), (x, y))
    sheet.alpha_composite(images['cube_lid_side'].resize((96, 96), Image.NEAREST), (x + 106, y))
    x2 = 16
    for gid in ['acerace', 'skybattle', 'bingo', 'race', 'hungergames', 'wizardbattle', 'kitpvp']:
        sheet.alpha_composite(images['cube_' + gid], (x2, y + 128 + 24))
        x2 += 128 + 12
    y += faces_h + 10
    d.text((16, y), 'Coin Modifier boards (2:1, shown at 2x for x1.0 and x2.5; blank variant + TextDisplay for other values)',
           font=big, fill=(255, 216, 74, 255))
    y += 30
    x = 16
    for v in ['1_0', '2_5']:
        b = images['board_' + v].crop((0, 0, 256, 128)).resize((512, 256), Image.NEAREST)
        sheet.alpha_composite(b, (x, y))
        x += 512 + 16
    b = images['board_blank'].crop((0, 0, 256, 128))
    sheet.alpha_composite(b, (x, y))
    os.makedirs(os.path.dirname(PREVIEW), exist_ok=True)
    sheet.convert('RGB').save(PREVIEW, optimize=True)


def main():
    out, images, entries = build()
    write_java()
    preview(images)
    if '--write' in sys.argv:
        patch_zip(ZIP, out, entries)
        bad, n = verify(ZIP)
        target = ZIP
    else:
        tmpdir = tempfile.mkdtemp()
        target = os.path.join(tmpdir, 'check.zip')
        shutil.copyfile(ZIP, target)
        patch_zip(target, out, entries)
        bad, n = verify(target)
        shutil.rmtree(tmpdir, ignore_errors=True)
    print(f'dome cubes: {len(GAMES)} games + hidden + {len(BOARD_CMD)} boards, {len(out)} files, {n} paper entries')
    print('preview:', PREVIEW)
    print('java:', JAVA)
    print('zip:', target if '--write' in sys.argv else 'checked on a temp copy (run with --write to patch the live zip)')
    print('validation:', 'OK' if not bad else bad)
    return 1 if bad else 0


if __name__ == '__main__':
    sys.exit(main())
