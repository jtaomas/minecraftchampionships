"""owner 2026-12-16 ("every single time wall speed increase or wall difficulty increases, make the notifications look like
that ... audit every single game"): MCC's event banner (refs images/88 "WALL SPEED INCREASED!", images/89 "PLATFORM
SHRINKING!"): a dark-red rounded icon box with a pixel icon, next to it a dark translucent panel with red pixel text on
one or two lines, at the top centre under the timer. Every pixel here is drawn by this script (our own icons and letters,
nothing copied from MCC).

    python resourcepack/src/event_banner.py --out DIR        write the zip entries into DIR (dry run)
    python resourcepack/src/event_banner.py --write          patch plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip
    python resourcepack/src/event_banner.py --preview        banner + team row preview sheets (game-plugins/research/)

Idempotent (rerunning replaces the same entries, every other pack entry is kept). Adds font mcm:banner, drawn by
com.mcm.McmBanner inside the core's per-player top boss bar (row 0, name line at gui y 3): no core shader, so every
client 1.21.1 .. 26.3 with the pack draws it the same (glyph top = line y + 7 - ascent, ascent <= height everywhere):

  E000 + i            icon box 32 x 32, top at gui y 20 (ICONS order, McmBanner.ICONS repeats it)
  E040 + k            panel piece 2^k px wide, 20 tall, top at gui y 26 (k = 0..8)
  E100 + (c - 32)     letters of the upper line (top gui y 31), ASCII 32..95
  E200 + (c - 32)     letters of the lower line (top gui y 38)
  E300 + (c - 32)     letters of a single line, centred in the panel (top gui y 34)
  F000+k / F010+k     spaces +2^k / -2^k

The letter advances are repeated in McmBanner.WIDTHS; this script fails if they differ.
"""
import io
import json
import os
import re
import sys
import zipfile

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
LIVE = os.path.join(REPO, 'plugins', 'MinecraftMondayCore', 'pack', 'BlockShowdown_Pack.zip')
JAR = os.path.join(os.path.expanduser('~'), 'AppData', 'Roaming', '.minecraft', 'versions', '1.21.1', '1.21.1.jar')
JAVA = os.path.join(REPO, 'plugin-src', 'com', 'mcm', 'McmBanner.java')
PREVIEW = os.path.join(REPO, 'game-plugins', 'research', 'banner_preview_2026-12-16.png')
ROW_PREVIEW = os.path.join(REPO, 'game-plugins', 'research', 'teamrow_preview_2026-12-16.png')
DB_PREVIEW = os.path.join(REPO, 'game-plugins', 'research', 'dodgebolt_strip_preview_2026-12-16.png')
NS = 'mcm'
FONT_PATH = f'assets/{NS}/font/banner.json'
TEX = f'assets/{NS}/textures/font/banner/'

LINE_Y = 3                       # boss bar row 0: name line at gui y 3
TOP = 20                         # banner top (gui y), under the timer plate
BOX = 32                         # icon box
PANEL_TOP, PANEL_H = TOP + 6, 20
LINE1, LINE2, LINE_MID = TOP + 11, TOP + 18, TOP + 14


def asc(top):
    """ascent that puts a glyph's top at gui y `top` on the row-0 boss bar line"""
    return LINE_Y + 7 - top


def rgba(h, a=255):
    h = h.lstrip('#')
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def png(im):
    b = io.BytesIO()
    im.save(b, 'PNG', optimize=True)
    return b.getvalue()


def jd(o):
    return (json.dumps(o, indent=1, ensure_ascii=True) + '\n').encode()


def pin(im):
    """1/255 alpha in the top-right corner: the client measures the full width (exact advance)."""
    im = im.copy()
    if im.getpixel((im.width - 1, 0))[3] == 0:
        im.putpixel((im.width - 1, 0), (0, 0, 0, 1))
    return im


# ====================================================================== letters (ours, 5 rows, 1 px stems)
FONT = {
    ' ': ['..', '..', '..', '..', '..'],
    '!': ['#', '#', '#', '.', '#'], '"': ['#.#', '#.#', '...', '...', '...'], "'": ['#', '#', '.', '.', '.'],
    '#': ['.#.#.', '#####', '.#.#.', '#####', '.#.#.'], '%': ['#..#', '..#.', '.#..', '#...', '#..#'],
    '(': ['.#', '#.', '#.', '#.', '.#'], ')': ['#.', '.#', '.#', '.#', '#.'], '+': ['...', '.#.', '###', '.#.', '...'],
    ',': ['.', '.', '.', '#', '#'], '-': ['...', '...', '###', '...', '...'], '.': ['.', '.', '.', '.', '#'],
    '/': ['...#', '..#.', '.#..', '#...', '#...'], ':': ['.', '#', '.', '#', '.'], '?': ['###.', '...#', '.##.', '....', '.#..'],
    '0': ['.##.', '#..#', '#..#', '#..#', '.##.'], '1': ['.#.', '##.', '.#.', '.#.', '###'],
    '2': ['###.', '...#', '.##.', '#...', '####'], '3': ['###.', '...#', '.##.', '...#', '###.'],
    '4': ['#..#', '#..#', '####', '...#', '...#'], '5': ['####', '#...', '###.', '...#', '###.'],
    '6': ['.##.', '#...', '###.', '#..#', '.##.'], '7': ['####', '...#', '..#.', '.#..', '.#..'],
    '8': ['.##.', '#..#', '.##.', '#..#', '.##.'], '9': ['.##.', '#..#', '.###', '...#', '.##.'],
    'A': ['.##.', '#..#', '####', '#..#', '#..#'], 'B': ['###.', '#..#', '###.', '#..#', '###.'],
    'C': ['.###', '#...', '#...', '#...', '.###'], 'D': ['###.', '#..#', '#..#', '#..#', '###.'],
    'E': ['####', '#...', '###.', '#...', '####'], 'F': ['####', '#...', '###.', '#...', '#...'],
    'G': ['.###', '#...', '#.##', '#..#', '.###'], 'H': ['#..#', '#..#', '####', '#..#', '#..#'],
    'I': ['###', '.#.', '.#.', '.#.', '###'], 'J': ['..##', '...#', '...#', '#..#', '.##.'],
    'K': ['#..#', '#.#.', '##..', '#.#.', '#..#'], 'L': ['#...', '#...', '#...', '#...', '####'],
    'M': ['#...#', '##.##', '#.#.#', '#...#', '#...#'], 'N': ['#..#', '##.#', '#.##', '#..#', '#..#'],
    'O': ['.##.', '#..#', '#..#', '#..#', '.##.'], 'P': ['###.', '#..#', '###.', '#...', '#...'],
    'Q': ['.##.', '#..#', '#..#', '#.#.', '.#.#'], 'R': ['###.', '#..#', '###.', '#.#.', '#..#'],
    'S': ['.###', '#...', '.##.', '...#', '###.'], 'T': ['#####', '..#..', '..#..', '..#..', '..#..'],
    'U': ['#..#', '#..#', '#..#', '#..#', '.##.'], 'V': ['#...#', '#...#', '.#.#.', '.#.#.', '..#..'],
    'W': ['#...#', '#...#', '#.#.#', '##.##', '#...#'], 'X': ['#...#', '.#.#.', '..#..', '.#.#.', '#...#'],
    'Y': ['#...#', '.#.#.', '..#..', '..#..', '..#..'], 'Z': ['####', '...#', '.##.', '#...', '####'],
}
TEXT = rgba('#f2505c')            # ref: pinkish red
TEXT_SHADE = rgba('#b02a3a')      # bottom row of each letter a shade darker (MCC's letters are lit from the top)


def letter(ch):
    rows = FONT.get(ch, FONT['?'])
    w = len(rows[0])
    im = Image.new('RGBA', (w, 5), (0, 0, 0, 0))
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            if c == '#':
                im.putpixel((x, y), TEXT_SHADE if y == 4 else TEXT)
    return pin(im) if ch != ' ' else Image.new('RGBA', (w, 5), (0, 0, 0, 1))


def widths():
    """advance of ASCII 32..95 in GUI px (glyph width + 1), the string McmBanner.WIDTHS holds"""
    return ''.join(str(len(FONT.get(chr(c), FONT['?'])[0]) + 1) for c in range(32, 96))


# ====================================================================== icon box (refs 88 / 89: dark red, rounded)
BOX_OUT = rgba('#1a0406')
BOX_RIM = rgba('#9a1c22')
BOX_FILL = rgba('#6c0e14')
BOX_LOW = rgba('#4e080e')
ART = rgba('#9a9a46')            # olive icon art
ART_DK = rgba('#62622a')
ART_LT = rgba('#c4c470')


def box():
    im = Image.new('RGBA', (BOX, BOX), (0, 0, 0, 0))
    px = im.load()
    for y in range(BOX):
        for x in range(BOX):
            # rounded corners: 3 px cut
            cx = min(x, BOX - 1 - x)
            cy = min(y, BOX - 1 - y)
            if cx + cy < 3:
                continue
            edge = cx == 0 or cy == 0 or cx + cy == 3
            inner = cx == 1 or cy == 1 or cx + cy == 4
            if edge:
                px[x, y] = BOX_OUT
            elif inner:
                px[x, y] = BOX_RIM if (y < BOX // 2 or x < BOX // 2) and y < BOX - 3 else BOX_LOW
            else:
                px[x, y] = BOX_LOW if y >= BOX - 4 else BOX_FILL
    return im


def art(rows):
    """20 x 20 icon art from a mask: O olive, D dark olive, L light olive"""
    pal = {'O': ART, 'D': ART_DK, 'L': ART_LT}
    im = Image.new('RGBA', (20, 20), (0, 0, 0, 0))
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            if c in pal:
                im.putpixel((x, y), pal[c])
    return im


ICON_ART = {
    # wall speed: two chevrons rushing right with speed lines
    'speed': [
        '....................',
        '....................',
        '....................',
        '...OO.....OO........',
        '....OO.....OO.......',
        '.....OO.....OO......',
        '......OO.....OO.....',
        'DDD....OO.....OO....',
        '........OO.....OO...',
        'DDDDD....OO.....OO..',
        'DDDDD....OO.....OO..',
        '........OO.....OO...',
        'DDD....OO.....OO....',
        '......OO.....OO.....',
        '.....OO.....OO......',
        '....OO.....OO.......',
        '...OO.....OO........',
        '....................',
        '....................',
        '....................'],
    # difficulty: rising bars with an arrow up
    'difficulty': [
        '....................',
        '...............O....',
        '..............OOO...',
        '.............OOOOO..',
        '............OOOOOOO.',
        '...............O....',
        '...............O....',
        '...........LL..O....',
        '...........OO..O....',
        '...........OO..O....',
        '.......LL..OO..O....',
        '.......OO..OO..O....',
        '.......OO..OO..O....',
        '...LL..OO..OO..O....',
        '...OO..OO..OO..O....',
        '...OO..OO..OO..O....',
        '...OO..OO..OO..O....',
        '..DDDDDDDDDDDDDDDD..',
        '....................',
        '....................'],
    'shrink': None,   # drawn by shrink_art() (dashed square, two arrows pointing in at opposite corners, ref 89)
    # lower: dashed ceiling, arrow down
    'lower': [
        '....................',
        '....................',
        '.DDD.DDD.DDD.DDD.DD.',
        '.DDD.DDD.DDD.DDD.DD.',
        '....................',
        '........OOOO........',
        '........OOOO........',
        '........OOOO........',
        '........OOOO........',
        '........OOOO........',
        '........OOOO........',
        '....OOOOOOOOOOOO....',
        '.....OOOOOOOOOO.....',
        '......OOOOOOOO......',
        '.......OOOOOO.......',
        '........OOOO........',
        '.........OO.........',
        '....................',
        '..LLLLLLLLLLLLLLLL..',
        '....................'],
    # warning: triangle with "!"
    'warning': [
        '....................',
        '.........OO.........',
        '........OOOO........',
        '........OOOO........',
        '.......OOOOOO.......',
        '.......OODDOO.......',
        '......OOODDOOO......',
        '......OOODDOOO......',
        '.....OOOODDOOOO.....',
        '.....OOOODDOOOO.....',
        '....OOOOODDOOOOO....',
        '....OOOOODDOOOOO....',
        '...OOOOOOOOOOOOOO...',
        '...OOOOOODDOOOOOO...',
        '..OOOOOOODDOOOOOOO..',
        '..OOOOOOOOOOOOOOOO..',
        '.OOOOOOOOOOOOOOOOOO.',
        '.DDDDDDDDDDDDDDDDDD.',
        '....................',
        '....................'],
    # swords: crossed swords (PvP on, grace period over)
    'swords': [
        '....................',
        '.LL..............LL.',
        '.LOO............OOL.',
        '..OOO..........OOO..',
        '...OOO........OOO...',
        '....OOO......OOO....',
        '.....OOO....OOO.....',
        '......OOO..OOO......',
        '.......OOOOOO.......',
        '........OOOO........',
        '........OOOO........',
        '.......OOOOOO.......',
        '...D..OOO..OOO..D...',
        '...DDOOO....OOODD...',
        '....DDO......ODD....',
        '....DDD......DDD....',
        '...DD.DD....DD.DD...',
        '..DD...........DD...',
        '.DD.............DD..',
        '....................'],
    # fire: a flame (heat, meltdown)
    'fire': [
        '....................',
        '.........O..........',
        '.........OO.........',
        '........OOO.........',
        '........OOOO........',
        '.......OOOOO..O.....',
        '.......OOOOOO.OO....',
        '...O..OOOOOOOOOO....',
        '...OO.OOOOLOOOOOO...',
        '...OOOOOOLLOOOOOO...',
        '..OOOOOOOLLLOOOOO...',
        '..OOOOOOLLLLOOOOOO..',
        '..OOOOOLLLLLLOOOOO..',
        '..OOOOOLLDDLLLOOOO..',
        '..OOOOLLDDDDLLOOOO..',
        '...OOOLLDDDDLLOOO...',
        '...OOOOLLDDLLOOOO...',
        '....OOOOLLLLOOOO....',
        '......OOOOOOOO......',
        '....................'],
    # snow: a snowflake (freezing)
    'snow': [
        '....................',
        '.........OO.........',
        '.......O.OO.O.......',
        '........OOOO........',
        '...O.....OO.....O...',
        '..OO.....OO.....OO..',
        '...OOO...OO...OOO...',
        '.....OOO.OO.OOO.....',
        '.......OOLLOO.......',
        '.OOOOOOOLLLLOOOOOOO.',
        '.OOOOOOOLLLLOOOOOOO.',
        '.......OOLLOO.......',
        '.....OOO.OO.OOO.....',
        '...OOO...OO...OOO...',
        '..OO.....OO.....OO..',
        '...O.....OO.....O...',
        '........OOOO........',
        '.......O.OO.O.......',
        '.........OO.........',
        '....................'],
    # door: an open door
    'door': [
        '....................',
        '...DDDDDDDDDDDDD....',
        '...D...........D....',
        '...D.OOO.......D....',
        '...D.OOOO......D....',
        '...D.OOOOO.....D....',
        '...D.OOOOOO....D....',
        '...D.OOOOOO....D....',
        '...D.OOOOOO....D....',
        '...D.OOOLOO....D....',
        '...D.OOOLOO....D....',
        '...D.OOOOOO....D....',
        '...D.OOOOOO....D....',
        '...D.OOOOOO....D....',
        '...D.OOOOOO....D....',
        '...D.OOOOO.....D....',
        '...D.OOOO......D....',
        '...D.OOO.......D....',
        '..DDDDDDDDDDDDDDDD..',
        '....................'],
    # clock: an hourglass (time, overtime)
    'clock': [
        '....................',
        '...DDDDDDDDDDDDDD...',
        '....O..........O....',
        '....O.LLLLLLLL.O....',
        '....O..LLLLLL..O....',
        '.....O..LLLL..O.....',
        '......O..LL..O......',
        '.......O.LL.O.......',
        '........O..O........',
        '.........OO.........',
        '.........OO.........',
        '........O..O........',
        '.......O.LL.O.......',
        '......O...L..O......',
        '.....O...LL...O.....',
        '....O...LLLL...O....',
        '....O.LLLLLLLL.O....',
        '....O..........O....',
        '...DDDDDDDDDDDDDD...',
        '....................'],
    # chest (refill)
    'chest': [
        '....................',
        '....................',
        '....................',
        '..DDDDDDDDDDDDDDDD..',
        '..DOOOOOOOOOOOOOOD..',
        '..DOOOOOOOOOOOOOOD..',
        '..DOOOOOOOOOOOOOOD..',
        '..DDDDDDDDDDDDDDDD..',
        '..DOOOOOOLLOOOOOOD..',
        '..DOOOOOOLLOOOOOOD..',
        '..DOOOOOODDOOOOOOD..',
        '..DOOOOOOOOOOOOOOD..',
        '..DOOOOOOOOOOOOOOD..',
        '..DOOOOOOOOOOOOOOD..',
        '..DOOOOOOOOOOOOOOD..',
        '..DDDDDDDDDDDDDDDD..',
        '....................',
        '....................',
        '....................',
        '....................'],
    # star (bonus, golden)
    'star': [
        '....................',
        '.........OO.........',
        '.........OO.........',
        '........OOOO........',
        '........OOOO........',
        '.......OOLLOO.......',
        'OOOOOOOOOLLOOOOOOOOO',
        '.OOOOOOOLLLLOOOOOOO.',
        '...OOOOOLLLLOOOOO...',
        '.....OOOOLLOOOO.....',
        '......OOOOOOOO......',
        '......OOOOOOOO......',
        '.....OOOOOOOOOO.....',
        '.....OOOOOOOOOO.....',
        '....OOOOO..OOOOO....',
        '....OOOO....OOOO....',
        '...OOO........OOO...',
        '...OO..........OO...',
        '..O..............O..',
        '....................'],
    # skull (sudden death, last stand)
    'skull': [
        '....................',
        '.....OOOOOOOOOO.....',
        '....OOOOOOOOOOOO....',
        '...OOOOOOOOOOOOOO...',
        '...OOOOOOOOOOOOOO...',
        '...OODDDDOODDDDOO...',
        '...OODDDDOODDDDOO...',
        '...OODDDDOODDDDOO...',
        '...OOOOOOOOOOOOOO...',
        '...OOOOOODDOOOOOO...',
        '....OOOODDDDOOOO....',
        '.....OOOOOOOOOO.....',
        '......OO.OO.OO......',
        '......OO.OO.OO......',
        '.......OOOOOO.......',
        '....................',
        '....................',
        '....................',
        '....................',
        '....................'],
    # bolt (power-up, special event)
    'bolt': [
        '....................',
        '..........OOOOO.....',
        '.........OOOOO......',
        '........OOOOO.......',
        '.......OOOOO........',
        '......OOOOO.........',
        '.....OOOOOOOOOO.....',
        '....OOOOOOOOOO......',
        '.........OOOO.......',
        '........OOOO........',
        '.......OOOO.........',
        '......OOOOOOOOO.....',
        '.....OOOOOOOOO......',
        '..........OOO.......',
        '.........OOO........',
        '........OOO.........',
        '.......OO...........',
        '......OO............',
        '.....O..............',
        '....................'],
    # wall: a brick wall with an arrow coming at it (new wall type, double / triple walls)
    'wall': [
        '....................',
        '.........DDDDDDDDDD.',
        '.........DOOODOOOOD.',
        '.........DDDDDDDDDD.',
        '.........DOOOOODOOD.',
        '..O......DDDDDDDDDD.',
        '..OO.....DOOODOOOOD.',
        'OOOOO....DDDDDDDDDD.',
        'OOOOOO...DOOOOODOOD.',
        'OOOOO....DDDDDDDDDD.',
        '..OO.....DOOODOOOOD.',
        '..O......DDDDDDDDDD.',
        '.........DOOOOODOOD.',
        '.........DDDDDDDDDD.',
        '.........DOOODOOOOD.',
        '.........DDDDDDDDDD.',
        '.........DOOOOODOOD.',
        '.........DDDDDDDDDD.',
        '....................',
        '....................'],
    # tnt
    'tnt': [
        '....................',
        '..........L.........',
        '.........L..........',
        '.........D..........',
        '...OOOOOOOOOOOOOO...',
        '...OOOOOOOOOOOOOO...',
        '...DDDDDDDDDDDDDD...',
        '...DLLLDLLDLDLLLD...',
        '...DDLDDLDLLDDLDD...',
        '...DDLDDLDDLDDLDD...',
        '...DDDDDDDDDDDDDD...',
        '...OOOOOOOOOOOOOO...',
        '...OOOOOOOOOOOOOO...',
        '...OOOOOOOOOOOOOO...',
        '...OOOOOOOOOOOOOO...',
        '...DDDDDDDDDDDDDD...',
        '....................',
        '....................',
        '....................',
        '....................'],
    # flag (round, checkpoint, lap)
    'flag': [
        '....................',
        '...DOOOOOOO.........',
        '...DOOOOOOOOOOOOOO..',
        '...DOOOOOOOOOOOOOO..',
        '...DOOOOOOOOOOOOO...',
        '...DOOOOOOOOOOOO....',
        '...DOOOOOOOOOOOOO...',
        '...DOOOOOOOOOOOOOO..',
        '...DOOOOOOOOOOOOOO..',
        '...D......OOOOOOOO..',
        '...D................',
        '...D................',
        '...D................',
        '...D................',
        '...D................',
        '...D................',
        '...D................',
        '..DDD...............',
        '.DDDDD..............',
        '....................'],
    # heart (health / last stand draining)
    'heart': [
        '....................',
        '....................',
        '...OOOO....OOOO.....',
        '..OOOOOO..OOOOOO....',
        '.OOLLOOOOOOOOOOOO...',
        '.OLLOOOOOOOOOOOOO...',
        '.OOOOOOOOD.OOOOOO...',
        '.OOOOOOOOD..OOOOO...',
        '..OOOOOOD...OOOO....',
        '...OOOOOOD.OOOO.....',
        '....OOOOOD.OOO......',
        '.....OOOOD.OO.......',
        '......OOOD.O........',
        '.......OOD..........',
        '........OD..........',
        '....................',
        '....................',
        '....................',
        '....................',
        '....................'],
    # eye (reveal, glowing)
    'eye': [
        '....................',
        '....................',
        '....................',
        '....................',
        '.......OOOOOO.......',
        '....OOOOOOOOOOOO....',
        '..OOOO..DDDD..OOOO..',
        '.OOO...DDDDDD...OOO.',
        'OOO...DDLLDDDD...OOO',
        'OOO...DDLLDDDD...OOO',
        '.OOO...DDDDDD...OOO.',
        '..OOOO..DDDD..OOOO..',
        '....OOOOOOOOOOOO....',
        '.......OOOOOO.......',
        '....................',
        '....................',
        '....................',
        '....................',
        '....................',
        '....................'],
}
ICONS = list(ICON_ART)          # E000 + index; McmBanner.ICONS must list the same keys in the same order


def shrink_art():
    """ref 89 in our own drawing: a dashed square in the middle, a thick diagonal arrow pointing into it from the
    top-left corner and another from the bottom-right corner"""
    g = [['.'] * 20 for _ in range(20)]
    for i in range(6, 14):
        if (i - 6) % 3 != 2:
            for (x, y) in ((i, 6), (i, 13), (6, i), (13, i)):
                g[y][x] = 'D'
    for sgn, (sx, sy) in ((1, (1, 1)), (-1, (18, 18))):
        for t in range(6):                       # shaft along the diagonal, 2 px thick
            x, y = sx + sgn * t, sy + sgn * t
            g[y][x] = 'O'
            g[y][x + sgn] = 'O'
        tx, ty = sx + sgn * 7, sy + sgn * 7      # arrow head: an L of 4 px legs at the tip
        for k in range(5):
            g[ty][tx - sgn * k] = 'L' if k == 0 else 'O'
            g[ty - sgn * k][tx] = 'O'
        g[ty - sgn][tx - sgn] = 'O'
    return [''.join(r) for r in g]


def icon(name):
    im = box()
    im.alpha_composite(art(ICON_ART[name] or shrink_art()), (6, 6))
    return pin(im)


PANEL = (8, 12, 16, 150)         # dark translucent (the refs show the background through it: grey on 88, teal on 89)


def build():
    out, imgs = {}, {}

    def tex(name, im):
        out[TEX + name + '.png'] = png(im)
        imgs[name] = im
        return f'{NS}:font/banner/{name}.png'

    prov = [{'type': 'space', 'advances': {**{chr(0xF000 + k): 1 << k for k in range(9)},
                                           **{chr(0xF010 + k): -(1 << k) for k in range(9)}}}]
    for i, n in enumerate(ICONS):
        prov.append({'type': 'bitmap', 'file': tex('icon_' + n, icon(n)), 'ascent': asc(TOP), 'height': BOX, 'chars': [chr(0xE000 + i)]})
    for k in range(9):
        prov.append({'type': 'bitmap', 'file': tex(f'panel_{1 << k}', Image.new('RGBA', (1 << k, PANEL_H), PANEL)),
                     'ascent': asc(PANEL_TOP), 'height': PANEL_H, 'chars': [chr(0xE040 + k)]})
    for c in range(32, 96):
        if c == 32:
            continue   # a word space is a space glyph (McmBanner)
        f = tex(f'ch_{c}', letter(chr(c)))
        for base, top in ((0xE100, LINE1), (0xE200, LINE2), (0xE300, LINE_MID)):
            prov.append({'type': 'bitmap', 'file': f, 'ascent': asc(top), 'height': 5, 'chars': [chr(base + c - 32)]})
    for p in prov:
        if p['type'] == 'bitmap':
            assert p['ascent'] <= p['height'], p
    out[FONT_PATH] = jd({'providers': prov})
    return out, imgs


def check_java():
    """McmBanner must repeat the advances and the icon order."""
    if not os.path.exists(JAVA):
        return ['McmBanner.java missing']
    src = open(JAVA, encoding='utf-8').read()
    bad = []
    m = re.search(r'WIDTHS\s*=\s*"([0-9]+)"', src)
    if not m or m.group(1) != widths():
        bad.append(f'McmBanner.WIDTHS must be "{widths()}"')
    m = re.search(r'ICONS\s*=\s*\{([^}]*)\}', src)
    keys = re.findall(r'"([a-z_]+)"', m.group(1)) if m else []
    if keys != ICONS:
        bad.append('McmBanner.ICONS must be {' + ', '.join(f'"{k}"' for k in ICONS) + '}')
    return bad


def write_zip(live, new):
    tmp = live + '.tmp'
    with zipfile.ZipFile(live) as zin, zipfile.ZipFile(tmp, 'w', zipfile.ZIP_DEFLATED) as zo:
        for info in zin.infolist():
            if info.filename in new or info.filename.startswith(TEX):
                continue
            zo.writestr(info, zin.read(info.filename))
        for name in sorted(new):
            zi = zipfile.ZipInfo(name, (2026, 12, 16, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            zo.writestr(zi, new[name])
    os.replace(tmp, live)


# ====================================================================== previews
def render_banner(imgs, text_lines, icon_name):
    """The banner as the client draws it (1 GUI px = 1 px), from the same glyph images."""
    lw = [sum(len(FONT.get(c, FONT['?'])[0]) + 1 for c in ln) - 1 for ln in text_lines]
    pw = max(lw) + 10
    im = Image.new('RGBA', (BOX + 2 + pw, BOX), (0, 0, 0, 0))
    im.alpha_composite(Image.new('RGBA', (pw, PANEL_H), PANEL), (BOX + 2, PANEL_TOP - TOP))
    im.alpha_composite(imgs['icon_' + icon_name], (0, 0))
    tops = [LINE_MID] if len(text_lines) == 1 else [LINE1, LINE2]
    for ln, top in zip(text_lines, tops):
        x = BOX + 2 + 5
        for c in ln:
            if c != ' ':
                g = imgs[f'ch_{ord(c)}'] if f'ch_{ord(c)}' in imgs else imgs[f'ch_{ord("?")}']
                im.alpha_composite(g, (x, top - TOP))
            x += len(FONT.get(c, FONT['?'])[0]) + 1
    return im


def preview(imgs):
    samples = [('speed', ['WALL SPEED', 'INCREASED!']), ('difficulty', ['WALL DIFFICULTY', 'INCREASED!']),
               ('shrink', ['PLATFORM', 'SHRINKING!']), ('shrink', ['BORDER', 'SHRINKING!']), ('lower', ['BORDER', 'LOWERING!']),
               ('swords', ['GRACE PERIOD', 'OVER!']), ('fire', ['ROOMS', 'MELTING!']), ('door', ['DOORS', 'OPENING!']),
               ('chest', ['CHESTS', 'REFILLED!']), ('clock', ['OVERTIME!']), ('wall', ['DOUBLE', 'WALLS!']), ('skull', ['LAST', 'STAND!'])]
    bg = [(96, 150, 200), (40, 170, 190), (120, 110, 90)]
    K = 3
    tiles = []
    for i, (ic, lines) in enumerate(samples):
        b = render_banner(imgs, lines, ic)
        t = Image.new('RGBA', (b.width + 16, b.height + 16), bg[i % 3] + (255,))
        t.alpha_composite(b, (8, 8))
        tiles.append(t.resize((t.width * K, t.height * K), Image.NEAREST))
    cols = 2
    w = max(t.width for t in tiles)
    h = max(t.height for t in tiles)
    sheet = Image.new('RGBA', (cols * (w + 12) + 12, ((len(tiles) + cols - 1) // cols) * (h + 12) + 12), (24, 24, 28, 255))
    for i, t in enumerate(tiles):
        sheet.alpha_composite(t, (12 + (i % cols) * (w + 12), 12 + (i // cols) * (h + 12)))
    sheet.save(PREVIEW)
    # icon sheet
    ic = Image.new('RGBA', (len(ICONS) * 36 + 4, 36), (60, 60, 66, 255))
    for i, n in enumerate(ICONS):
        ic.alpha_composite(imgs['icon_' + n], (4 + 36 * i, 2))
    ic = ic.resize((ic.width * 3, ic.height * 3), Image.NEAREST)
    ic.save(PREVIEW.replace('.png', '_icons.png'))
    return PREVIEW


def row_preview():
    """MCC's top-left team row as McmTopHud lays it out (own team, 4 teammates incl. one skull and one not-yet-loaded
    face, VS, other teams, two of them out), drawn from overlay_hud.py's glyphs and the default skins of the jar."""
    sys.path.insert(0, HERE)
    import overlay_hud as oh
    _, im, _ = oh.build(oh.LIVE, oh.JAR)
    jar = zipfile.ZipFile(JAR)

    def face(path):
        s = Image.open(io.BytesIO(jar.read(path))).convert('RGBA')
        f = s.crop((8, 8, 16, 16))
        f.alpha_composite(s.crop((40, 8, 48, 16)))
        # McmTopHud.SkinFaces quantises to 16 levels per channel
        px = f.load()
        for y in range(8):
            for x in range(8):
                r, g, b, a = px[x, y]
                q = lambda v: min(255, round(v / 17) * 17)  # noqa: E731
                px[x, y] = (q(r), q(g), q(b), 255)
        return f

    names = [n for n in jar.namelist() if n.startswith('assets/minecraft/textures/entity/player/wide/') and n.endswith('.png')]
    faces = [face(n) for n in sorted(names)[:3]]
    W = 220
    row = Image.new('RGBA', (W, 22), (0, 0, 0, 0))
    own, others_out = 0, {3, 6}
    x = 5
    items = [('team', own)] + [('face', faces[0]), ('skull', None), ('face', faces[1]), ('person', own), ('vs', None)]
    items += [('team', t) for t in range(1, 10)]
    end = 5
    for kind, v in items:
        if kind == 'vs':
            x += 2
            end = x + 10 + 4
            x = end
            continue
        x += 10
        end = x
    plate_w = end - 1
    row.alpha_composite(Image.new('RGBA', (plate_w, 13), (0, 0, 0, 110)), (2, 4))
    x = 5
    for kind, v in items:
        if kind == 'team':
            g = im[f'team_{oh.TEAMS[v]}_out' if v in others_out else f'team_{oh.TEAMS[v]}']
            row.alpha_composite(g.resize((8, 8), Image.NEAREST), (x, 6))
            x += 10
        elif kind == 'face':
            row.alpha_composite(v, (x, 6))
            x += 10
        elif kind == 'skull':
            row.alpha_composite(im['mate_skull'], (x, 6))
            x += 10
        elif kind == 'person':
            row.alpha_composite(im[f'person_{oh.TEAMS[v]}'], (x, 6))
            x += 10
        else:
            row.alpha_composite(im['vs'], (x + 2, 7))
            x += 14
    bgc = Image.new('RGBA', (W + 20, 40), (70, 120, 160, 255))
    bgc.alpha_composite(row, (6, 6))
    bgc = bgc.resize((bgc.width * 4, bgc.height * 4), Image.NEAREST)
    bgc.save(ROW_PREVIEW)
    return ROW_PREVIEW


def dodgebolt_preview():
    """Dodgebolt's top strip (ref images/91.png) as DodgeboltGame.updateBanner lays it out since 2026-12-16: the red
    "MCC: THE FINAL DUEL" plate, then side A's players as real skin faces (skull when out) | A's round pips | crown |
    B's pips | B's faces. Faces = the jar's default skins; pips / crown = overlay_pvp.py's glyphs. Plate text is drawn
    with this script's pixel letters in yellow (the game uses the core HUD font), so only the layout is exact."""
    sys.path.insert(0, HERE)
    import overlay_hud as oh
    saved = sys.argv[:]
    sys.argv = sys.argv[:1]
    import overlay_pvp as op
    sys.argv = saved
    _, im, _ = oh.build(oh.LIVE, oh.JAR)
    jar = zipfile.ZipFile(JAR)
    names = sorted(n for n in jar.namelist() if n.startswith('assets/minecraft/textures/entity/player/wide/') and n.endswith('.png'))

    def face(path):
        sk = Image.open(io.BytesIO(jar.read(path))).convert('RGBA')
        f = sk.crop((8, 8, 16, 16))
        f.alpha_composite(sk.crop((40, 8, 48, 16)))
        return f

    faces = [face(n) for n in names[:4]]
    pip_e, pip_w, crown = op.pip(False), op.pip(True), op.crown_medal()
    # side A: 2 players, one out; side B: 2 players alive. Score 1 : 2 of 3.
    W = 150
    strip = Image.new('RGBA', (W, 34), (0, 0, 0, 0))
    title = 'MCC: THE FINAL DUEL'
    tw = sum(len(FONT.get(c, FONT['?'])[0]) + 1 for c in title) - 1
    px0 = (W - tw - 16) // 2
    strip.alpha_composite(Image.new('RGBA', (tw + 16, 11), (200, 32, 42, 255)), (px0, 1))
    strip.alpha_composite(Image.new('RGBA', (3, 11), (242, 182, 50, 255)), (px0 - 3, 1))
    strip.alpha_composite(Image.new('RGBA', (3, 11), (242, 182, 50, 255)), (px0 + tw + 16, 1))
    x = px0 + 8
    for c in title:
        rows = FONT.get(c, FONT['?'])
        for yy, r in enumerate(rows):
            for xx, ch in enumerate(r):
                if ch == '#':
                    strip.putpixel((x + xx, 4 + yy), (255, 240, 90, 255))
        x += len(rows[0]) + 1
    items = [('f', faces[0]), ('s', None), ('g', 2)] + [('p', 0)] * 3 + [('c', None)] + [('p', 1)] * 3 + [('g', 2), ('f', faces[2]), ('f', faces[3])]
    score = [1, 2]
    widths_ = {'f': 9 + 4, 's': 9 + 4, 'g': 0, 'p': 10, 'c': 9 + 8}
    total = sum(widths_[k] for k, _ in items) + 8
    x = (W - total) // 2
    side, k = 0, 0
    for kind, v in items:
        if kind == 'f':
            strip.alpha_composite(v, (x, 17)); x += 13
        elif kind == 's':
            strip.alpha_composite(im['mate_skull'], (x, 17)); x += 13
        elif kind == 'g':
            x += 4
        elif kind == 'p':
            won = k < score[0] if side == 0 else k >= 3 - score[1]
            strip.alpha_composite(pip_w if won else pip_e, (x, 16)); x += 10
            k += 1
        else:
            x += 4
            strip.alpha_composite(crown, (x, 19)); x += 13
            side, k = 1, 0
    bgc = Image.new('RGBA', (W + 12, 42), (70, 120, 160, 255))
    bgc.alpha_composite(strip, (6, 4))
    bgc = bgc.resize((bgc.width * 4, bgc.height * 4), Image.NEAREST)
    bgc.save(DB_PREVIEW)
    return DB_PREVIEW


if __name__ == '__main__':
    args = sys.argv[1:]
    files, images = build()
    bad = check_java()
    if '--out' in args:
        d = args[args.index('--out') + 1]
        for name, data in files.items():
            p = os.path.join(d, name)
            os.makedirs(os.path.dirname(p), exist_ok=True)
            with open(p, 'wb') as f:
                f.write(data)
        print(f'{len(files)} entries written to {d}')
    if '--preview' in args:
        print('preview:', preview(images))
        print('team row preview:', row_preview())
        print('dodgebolt strip preview:', dodgebolt_preview())
    print('widths (McmBanner.WIDTHS):', widths())
    print('java check:', 'OK' if not bad else bad)
    if '--write' in args:
        if bad:
            print('not written: fix McmBanner.java first')
            sys.exit(1)
        write_zip(LIVE, files)
        print(f'{len(files)} entries patched into {LIVE}')
    sys.exit(1 if bad else 0)
