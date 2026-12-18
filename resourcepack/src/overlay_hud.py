"""owner 2026-12-15: MCC top HUD + hotbar look, recreated from the owner's MCC footage (scratchpad meltdown_refs/).

    python resourcepack/src/overlay_hud.py --out DIR        write the entries into DIR (dry run, nothing else touched)
    python resourcepack/src/overlay_hud.py --write          patch plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip
    python resourcepack/src/overlay_hud.py --preview PNG    render the HUD preview sheet (MCC crops beside our render)

Idempotent (rerunning replaces the same entries). Every pixel here is drawn by this script except the team icons,
which are the pack's own mcc:_fonts/team/*.png (read from the live zip, drawn at MCC's sizes).

Adds:
  * font mcc:pos           screen-anchored HUD glyphs for com.mcm.McmTopHud (codepoints must match it):
                           E000+i team icon (8 px), E010+i eliminated team (grey + big red cross), E020+i team logo
                           (16 px, above the hotbar), E030 sword, E031 skull, E040..E049 digits (baked shadow),
                           E050+k plate piece 2^k px, F000+k / F010+k spaces +2^k / -2^k
  * font mcc:tabname       vanilla ASCII raised 1 px (members line of the MCC tab list, McmHud.TAB_NAME)
  * overlay mcm_hud_1211   core shader rendertype_text.vsh (1.21 / 1.21.1 only, pack.mcmeta "overlays" entry):
                           text coloured with the marker colours #FE0164 / #FE0170 / #FE017C is moved to the top-left
                           corner / top-right corner / above the hotbar and drawn in its own colours; its shadow is hidden.
                           The same overlay scales the TAB list to the screen (HUD layer z 2800, see TAB_GLSL) in
                           rendertype_text, rendertype_gui (its background), position_tex / position_tex_color (heads,
                           ping icons); their .json are vanilla 1.21.1 plus the ScreenSize uniform. Also the 1.21.1
                           empty armour / shield slot item textures (copies of skybattle_hud.py's container/slot sprites)
  * overlay mcm_hud_12111  1.21.11 (format 75): rendertype_text.vsh with the same HUD anchoring (VSH_1_21_11, no TAB scaling)
  * overlay mcm_hud_263    26.3 (format 97.x): core/text.vsh, HUD anchoring on GUI text only (VSH_26_3, no TAB scaling)
                           Every shader set is compiled against its client jar by resourcepack/src/hud_versions_check.py;
                           the version x feature table is game-plugins/research/HUD_VERSIONS.md
  * gui sprites            hud/heart/* (every state), hud/food_*, hud/hotbar, hud/hotbar_selection,
                           hud/hotbar_offhand_left/right in MCC's style (refs minimap_starting, freeze_banner_frozen,
                           frozen_teammates)
"""
import io
import json
import os
import sys
import zipfile

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
LIVE = os.path.join(REPO, 'plugins', 'MinecraftMondayCore', 'pack', 'BlockShowdown_Pack.zip')
JAR = os.path.join(os.path.expanduser('~'), 'AppData', 'Roaming', '.minecraft', 'versions', '1.21.1', '1.21.1.jar')
TEAMS = ['red', 'orange', 'yellow', 'lime', 'green', 'cyan', 'aqua', 'blue', 'purple', 'pink']
OVERLAY_DIR = 'mcm_hud_1211'
# owner 2026-12-15 ("make sure every single hud change is compatible with every version 1.21.1+"): one shader set per
# client version whose shaders were read from its jar and compiled here (resourcepack/src/hud_versions_check.py). An
# overlay only applies to its own pack format; clients outside these get com.mcm.McmTopHud's plain boss-bar fallback.
# (directory, pack format, shader files). 1.21.2-1.21.10 and 26.1 / 26.2 / 26.4 are not covered: their shader programs
# differ and no jar was at hand (game-plugins/research/HUD_VERSIONS.md).
OVERLAYS = [
    (OVERLAY_DIR, 34, None),                     # 1.21 / 1.21.1: TAB_SHADERS (+ .json programs), written below
    ('mcm_hud_12111', 75, {'rendertype_text': 'VSH_1_21_11'}),    # 1.21.11
    ('mcm_hud_263', 97, {'text': 'VSH_26_3'}),                      # 26.3 (format 97.x)
]


def hexc(h, a=255):
    h = h.lstrip('#')
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def png(img):
    b = io.BytesIO()
    img.save(b, 'PNG', optimize=True)
    return b.getvalue()


def jd(o):
    return (json.dumps(o, indent=1, ensure_ascii=True) + '\n').encode()


def mask(rows, pal):
    """ASCII pixel mask -> RGBA image ('.' = transparent)."""
    h, w = len(rows), max(len(r) for r in rows)
    im = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    px = im.load()
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            if c != '.':
                px[x, y] = pal[c]
    return im


def advance_pin(im):
    """A 1/255-alpha pixel in the top-right corner: the client measures the glyph's full width (exact advance), the
    shader-side fragment test (alpha < 0.1) never draws it."""
    im = im.copy()
    if im.getpixel((im.width - 1, 0))[3] == 0:
        im.putpixel((im.width - 1, 0), (0, 0, 0, 1))
    return im


# ====================================================================== hearts (ref minimap_starting, frozen_teammates)
HEART = [
    '.KKK.KKK.',
    'KWRRKRRDK',
    'KRLRRRRDK',
    'KRRRRRRDK',
    'KRRRRRRDK',
    '.KRRRRDK.',
    '..KRRDK..',
    '...KDK...',
    '....K....',
]
# MCC heart colours sampled from the ref: fill #e03a38, shade #b0262a, dark outline, white glint top-left
HEART_PAL = {
    'normal': dict(K=hexc('#6a1620'), R=hexc('#e03a38'), D=hexc('#a8232a'), W=hexc('#ffd8d8'), L=hexc('#ff6c64')),
    'poisoned': dict(K=hexc('#1c3010'), R=hexc('#7cb43a'), D=hexc('#4f7a22'), W=hexc('#e6ffc8'), L=hexc('#a8dc64')),
    'withered': dict(K=hexc('#0c0c0e'), R=hexc('#3a3a40'), D=hexc('#26262a'), W=hexc('#9a9aa0'), L=hexc('#56565e')),
    'absorbing': dict(K=hexc('#4a3200'), R=hexc('#f4c030'), D=hexc('#c88a10'), W=hexc('#fff6c8'), L=hexc('#ffe070')),
    # frozen_teammates: light cyan fill #a2f4ff / #90e5f1, shade #56c3c5, outline #103a41
    'frozen': dict(K=hexc('#103a41'), R=hexc('#9cf0fc'), D=hexc('#56c3c5'), W=hexc('#eaffff'), L=hexc('#c8fbff')),
}


def heart(kind, half=False, blink=False):
    pal = dict(HEART_PAL[kind])
    if blink:   # damage flash: light outline, like vanilla's blinking hearts
        pal['K'] = hexc('#f4e8e8')
    im = mask(HEART, pal)
    if half:
        px = im.load()
        for y in range(im.height):
            for x in range(5, im.width):
                px[x, y] = (0, 0, 0, 0)
    return im


def heart_container(blink=False):
    rows = [r.replace('W', 'E').replace('R', 'E').replace('D', 'E').replace('L', 'E') for r in HEART]
    return mask(rows, dict(K=hexc('#f4e8e8') if blink else hexc('#2a0c10', 230), E=hexc('#2a1216', 150)))


# ====================================================================== food (ref minimap_starting: drumsticks)
FOOD = [   # ref: a diagonal drumstick - meat top-left (dark red rim, pink glint, yellow/orange middle), bone to bottom-right
    '..KKK....',
    '.KMMMK...',
    'KMHMYYK..',
    'KMMYYOK..',
    '.KYOOOK..',
    '..KOOKBK.',
    '...KK.KBK',
    '......KWK',
    '.......K.',
]
FOOD_PAL = dict(K=hexc('#2a1010'), M=hexc('#7a2b28'), H=hexc('#f0b0b0'), O=hexc('#e2803a'), Y=hexc('#ffac42'),
                B=hexc('#cfc49a'), W=hexc('#ffffff'))
HUNGER_PAL = dict(K=hexc('#14200c'), M=hexc('#4a6a2a'), H=hexc('#c8e0a0'), O=hexc('#8aa040'), Y=hexc('#b8c860'),
                  B=hexc('#c0c49a'), W=hexc('#f4f8e8'))


def food(state, hunger=False):
    pal = HUNGER_PAL if hunger else FOOD_PAL
    if state == 'empty':
        rows = [''.join('E' if c in 'MHOYBW' else c for c in r) for r in FOOD]
        return mask(rows, dict(K=pal['K'] if not hunger else hexc('#14200c'), E=hexc('#2a1216', 140)))
    im = mask(FOOD, pal)
    if state == 'half':   # the meat's right half eaten: keep the left 5 columns, the rest as the empty outline
        empty = food('empty', hunger)
        px, ep = im.load(), empty.load()
        for y in range(im.height):
            for x in range(5, im.width):
                px[x, y] = ep[x, y]
    return im


# ====================================================================== hotbar (ref minimap_starting, sampled)
SLOT = dict(border=hexc('#57000b'), rim=hexc('#f07272'), fill=hexc('#cb3b3c'), rimb=hexc('#d66260'),
            low1=hexc('#a0464c'), low2=hexc('#722534'), corner=hexc('#fff4f4'))
SEL = dict(border=hexc('#3f2100'), rim=hexc('#fbec6b'), rim2=hexc('#ffd034'), fill=hexc('#fe9905'), rimb=hexc('#ffb939'),
           low1=hexc('#e77c28'), low2=hexc('#cb5112'), corner=hexc('#ffffff'))


def draw_slot(px, x0, y0, c, sel=False):
    """One 21x22 MCC slot with its outer border at x0 / x0+20 and y0 / y0+21 (the hotbar shares borders)."""
    for y in range(22):
        for x in range(21):
            X, Y = x0 + x, y0 + y
            if x in (0, 20) or y == 0:
                col = c['border']
            elif y == 21:
                col = c['border']
            elif y in (19, 20):
                col = c['low1'] if y == 19 else c['low2']
            elif x in (1, 19) or y == 1:
                col = c['rim']
            elif sel and y == 2:
                col = c['rim2']
            elif y == 18:
                col = c['rimb']
            else:
                col = c['fill']
            px[X, Y] = col
    px[x0 + 1, y0 + 1] = c['corner']


def xp_background():
    """ref minimap_starting: MCC's xp bar is a plain dark red line under the hearts (no segments)."""
    im = Image.new('RGBA', (182, 5), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rectangle([0, 2, 181, 3], fill=hexc('#5c0c18'))
    d.line([(0, 4), (181, 4)], fill=hexc('#2c0408'))
    return im


def hotbar():
    im = Image.new('RGBA', (182, 22), (0, 0, 0, 0))
    px = im.load()
    for i in range(9):
        draw_slot(px, 20 * i, 0, SLOT)
    return im


def hotbar_selection():
    # drawn at slot x - 1, y - 1, 24 x 23: the slot box sits at x 1..21, y 1..22 (same footprint as the slot)
    im = Image.new('RGBA', (24, 23), (0, 0, 0, 0))
    draw_slot(im.load(), 1, 1, SEL, sel=True)
    return im


def offhand(left=True):
    # vanilla: left sprite at centre-91-29, right at centre+91, top at height-23; the item at (3,4) / (10,4)
    im = Image.new('RGBA', (29, 24), (0, 0, 0, 0))
    draw_slot(im.load(), 0 if left else 8, 1, SLOT)
    return im


# ====================================================================== top HUD glyphs (refs triple_freeze_teamrow_kills, minimap_starting)
SWORD = [   # ref: pink-red blade pointing up-right, dark hilt bottom-left
    '......KKK',
    '.....KLRK',
    '....KLRDK',
    '.K.KLRDK.',
    '.KKLRDK..',
    '..KGDK...',
    '.KHKGK...',
    'KHK.KK...',
    'KK.......',
]
SWORD_PAL = dict(K=hexc('#2a0a12'), L=hexc('#ff8aa4'), R=hexc('#e0405e'), D=hexc('#a82442'), G=hexc('#6a1428'),
                 H=hexc('#8a2a3c'))
SKULL = [   # ref: white skull, black eye holes
    '.KKKKKKK.',
    'KWWWWWWWK',
    'KWWWWWWWK',
    'KWEEWEEWK',
    'KWEEWEEWK',
    'KWWWEWWWK',
    '.KWWWWWK.',
    '..KWKWK..',
    '...KKK...',
]
SKULL_PAL = dict(K=hexc('#1a1a20'), W=hexc('#f4f4f4'), E=hexc('#101014'))

# owner 2026-12-16 (ref images/87: MCC's top-left row "own team | teammates | VS | other teams"): our own pixel art for
# the teammate slots. A dead / knocked-out teammate is a dull olive skull (MCC shows it dim, not white), a teammate whose
# skin face is not known yet is a little person in the team colour; "VS" is dim grey-green between the two groups.
MATE_SKULL = [
    '.KKKKKK.',
    'KSSSSSSK',
    'KSHSSSSK',
    'KSEESEEK',
    'KSEESEEK',
    'KSSSESSK',
    '.KSSSSK.',
    '..KSKSK.',
]
MATE_SKULL_PAL = dict(K=hexc('#141408'), S=hexc('#5c5c34'), H=hexc('#7a7a48'), E=hexc('#1c1c0c'))
PERSON = [
    '..KKKK..',
    '.KLCCCK.',
    '.KCCCDK.',
    '..KDDK..',
    '.KKCCKK.',
    'KLCCCCDK',
    'KCCCCCDK',
    'KKKKKKKK',
]
# team colours of the person glyph (TEAMS order), light / mid / dark sampled from the pack's team icons
TEAM_RGB = {'red': '#e8413c', 'orange': '#f08a2a', 'yellow': '#f2d23a', 'lime': '#7ed23a', 'green': '#2f9e3a',
            'cyan': '#2fb4b0', 'aqua': '#5ac8f0', 'blue': '#3a5ae0', 'purple': '#9a46d8', 'pink': '#f07ab4'}


def shade(h, k):
    r, g, b, _ = hexc(h)
    return (min(255, int(r * k)), min(255, int(g * k)), min(255, int(b * k)), 255)


def person(team):
    c = TEAM_RGB[team]
    return mask(PERSON, dict(K=hexc('#160c10'), C=shade(c, 1.0), L=shade(c, 1.3), D=shade(c, 0.7)))


VS = [   # 10 x 7, two letters with 1 px stems
    '#...#.###.',
    '#...#.#...',
    '#...#.#...',
    '.#.#..###.',
    '.#.#....#.',
    '..#.....#.',
    '..#...###.',
]
VS_COL = hexc('#7c8a74', 200)


def face_pixel(row):
    """owner 2026-12-16: one pixel of a teammate's skin face (com.mcm.McmTopHud heads): 1 x 9, the pixel on `row`."""
    im = Image.new('RGBA', (1, 9), (0, 0, 0, 0))
    im.putpixel((0, row), (255, 255, 255, 255))
    return im


def eliminated(icon):
    """owner: an eliminated team = the icon fully grey with a BIG RED CROSS over it (not MCC's skull)."""
    g = icon.convert('LA').convert('RGBA')
    px = g.load()
    for y in range(g.height):
        for x in range(g.width):
            r, gg, b, a = px[x, y]
            v = int(r * 0.75)
            px[x, y] = (v, v, v, a)
    n = g.width
    edge, red = hexc('#5a0000'), hexc('#ff2a2a')
    for t in range(n):   # two diagonals, 3 px thick with a dark edge (16 px art = 2 px of the 8 px icon)
        for (x, y) in ((t, t), (n - 1 - t, t)):
            for dx in (-2, -1, 0, 1, 2):
                X = x + dx
                if 0 <= X < n:
                    px[X, y] = edge if abs(dx) == 2 else red
    return g


def digits_from_ascii(ascii_png):
    """Vanilla digits (5x7) with the vanilla text shadow (#3f3f3f, +1,+1) baked in: 6x8 each."""
    out = []
    for d in range(10):
        cell = ascii_png.crop(((d % 16) * 8, 3 * 8, (d % 16) * 8 + 8, 3 * 8 + 8))
        im = Image.new('RGBA', (6, 8), (0, 0, 0, 0))
        for y in range(8):
            for x in range(5):
                if cell.getpixel((x, y))[3] > 0:
                    if x + 1 < 6 and y + 1 < 8:
                        im.putpixel((x + 1, y + 1), (63, 63, 63, 255))
        for y in range(8):
            for x in range(5):
                if cell.getpixel((x, y))[3] > 0:
                    im.putpixel((x, y), (255, 255, 255, 255))
        out.append(im)
    return out


# ====================================================================== shader
# owner 2026-12-15 ("can you make it so its the same for all gui scales", game-plugins/research/TABLIST_AUDIT.md):
# the TAB list is resized on the client so it covers the same part of the screen at every GUI scale.
# Marker: the z of the vertex. Vanilla 1.21.1 Gui draws its HUD as LayeredDraw layers, each one 200 z above the last
# (LayeredDraw.Z_SEPARATION). The tab list (Gui.renderTabList) is the 7th layer of the second group, after the 6 layers
# of the first group, their group step and the sleep overlay: z = 200 * (6 + 1 + 1 + 6) = 2800. Nothing else in the HUD
# or in a screen is drawn there (chat 2600..2700, subtitles 3000, screens/tooltips/toasts <= 800). Text (its shadow at
# +0, glyphs at +0.03, strikethrough rules at +0.01), the black background fills (rendertype_gui) and any player
# heads / ping icons (position_tex, position_tex_color) of the tab list all share it, so they are scaled together.
# Transform: about the list's anchor (x = guiWidth / 2, the column every line is centred on; y = 0, the list starts
# 10 GUI px down) by k, so one tab-list GUI px is TAB_PX screen px = min(screen h / TAB_REF_H, screen w / TAB_REF_W),
# rounded to a whole number when it is within TAB_SNAP of one (1080p: exactly 3 = GUI scale 3, the owner's layout, at
# every GUI scale; 720p: 2; 1440p: 4). Does not depend on the GUI scale, so the list looks the same at scales 1-4.
TAB_Z = 2800.0
# owner 2026-12-16: skin-face pixel glyphs for the HUD shader sit this far below their boss-bar row (HUD_GLSL)
FACE_LIFT = 8192
TAB_REF_H = 360.0   # the tab list is laid out for a 360 GUI px tall screen (1080p at GUI scale 3)
TAB_REF_W = 400.0   # narrow windows: the ~300 px wide list stays inside the width
TAB_SNAP = 0.2

TAB_GLSL = f"""
uniform vec2 ScreenSize;

// owner 2026-12-15 (resourcepack/src/overlay_hud.py TAB_GLSL): the TAB list (HUD layer z = {TAB_Z:.0f}) is scaled about its
// top centre so it fills the same part of the screen at every GUI scale. Everything else is unchanged.
bool mcm_is_tab(vec3 p) {{
    return ProjMat[2][3] == 0.0 && abs(p.z - {TAB_Z}) < 1.0 && ScreenSize.y >= 1.0;
}}

vec3 mcm_tab(vec3 p) {{
    float gw = 2.0 / ProjMat[0][0];
    float gh = -2.0 / ProjMat[1][1];
    float s = ScreenSize.y / gh;                                         // GUI scale
    float t = min(ScreenSize.y / {TAB_REF_H}, ScreenSize.x / {TAB_REF_W});   // screen px per tab-list px
    float r = floor(t + 0.5);
    if (r >= 1.0 && abs(t - r) <= {TAB_SNAP}) t = r;                         // whole screen px: crisp text
    float k = t / s;
    float cx = floor(ceil(gw - 0.01) / 2.0);                             // vanilla: guiWidth / 2
    return vec3(cx + (p.x - cx) * k, p.y * k, p.z);
}}
"""

# owner 2026-12-15 ("make sure every single hud change is compatible with every version 1.21.1+"): the screen anchoring
# of the HUD boss bar text, shared by every client version's text shader. Marker colours (com.mcm.McmTopHud):
# #FE0164 / #FE0170 / #FE017C = top-left corner / top-right corner / above the hotbar (team row, kill counter, team logo),
# #FE0188 = a game's hotbar status (centre + 10 px, logo row), #FE0194 = its invisible centring copy; their drop shadows
# (colour x 0.25: #3F0019 / 1C / 1F / 22 / 25, +-1) are hidden. Meltdown minimap (Md15Minimap): R 253, G = glyph top in
# GUI px, B = glyph height, pinned 4 px from the left edge; its shadow (R 63, G = top / 4, B = height / 4) is hidden.
# owner 2026-12-18: Bingo card (CardHud, resourcepack/src/bingo_hud.py): R 252, G / B = the glyph's top inside the card
# (y & 255, 200 + (y >> 8)), bottom-right corner, scaled to the screen; its shadow (R 63, B 50) is hidden. Its header face
# pixels keep their colour and are found by position (16384 + 256 r px below their row).
# Measured on the 1.21.1, 1.21.11 and 26.3 client jars (resourcepack/src/hud_versions_check.py): boss bar names are drawn
# at y = 3 + 19 * row from x = guiWidth / 2 - width / 2 with a 1 px shadow in colour x 0.25; a bitmap glyph's quad spans
# y + 7 - ascent .. + height; the GUI projection is ortho(0, w / scale, h / scale, 0) in all three.
HUD_GLSL = """
// owner 2026-12-18: Bingo card height lookup (bingo_hud.py HEIGHTS: each glyph height has its own residue mod 19)
float mcm_card_h(int k) {
    if (k == 8) return 8.0;
    if (k == 7) return 7.0;
    if (k == 13) return 32.0;
    if (k == 18) return 75.0;
    if (k == 14) return 147.0;
    if (k == 9) return 28.0;
    if (k == 2) return 40.0;
    if (k == 16) return 16.0;
    return 0.0;
}

// The card (441 card px, 4 margin) in the bottom-right corner: one card px = one screen px at 1920.0 px wide, smaller only
// to stay below a 15-row sidebar (it ends at gui height / 2 + 45) and right of the hotbar / right-hand offhand slot.
void mcm_card(inout vec3 pos, float gw, float gh, float cx, float X, float Y) {
    float f = min(gw / 1920.0, min((gh * 0.5 - 46.0) / 445.0, (gw - cx - 122.0) / 445.0));
    pos.x = gw - 445.0 * f + f * X;
    pos.y = gh - 445.0 * f + f * Y;
}

vec4 mcm_hud(inout vec3 pos, vec4 color) {
    if (ProjMat[2][3] != 0.0) return color;                       // GUI (orthographic) only
    ivec3 c = ivec3(round(color.rgb * 255.0));
    float gw = 2.0 / abs(ProjMat[0][0]);
    float gh = 2.0 / abs(ProjMat[1][1]);
    float giw = ceil(gw - 0.01);
    float gih = ceil(gh - 0.01);
    float cx = floor(giw / 2.0);
    // owner 2026-12-18: top-left pieces sit 40 px further right so client mods' top-left overlays (coordinates, FPS) don't cover them
    float tlx = 40.0;
    if (pos.y > 12000.0) {
        // owner 2026-12-18: Bingo card header face (CardHud): 3 px squares, face row r placed 16384 + 256 r px below its boss
        // bar row; own colour (skin). Offset in the row: 0 top, 7 bottom; 1 / 8 = the drop shadow (hidden).
        float v = pos.y - 16384.0;
        float r = floor(v / 256.0);
        float m = mod(v - 256.0 * r - 3.0 + 0.5, 19.0) - 0.5;
        if (abs(m - 1.0) < 0.25 || abs(m - 8.0) < 0.25) { pos.y = -300.0; return color; }
        mcm_card(pos, gw, gh, cx, pos.x - cx + 221.0, 10.0 + 3.0 * r + (abs(m) < 0.25 ? 0.0 : 7.0));
        return color;
    }
    if (pos.y > 6000.0) {
        // owner 2026-12-16: a teammate's skin face in the team row (McmTopHud heads, glyphs E070+r): 1 px glyphs placed
        // FACE_LIFT = 8192 px below their boss bar row, so they are told apart by position and keep their own colour
        // (shadow included: it stays a 1 px drop shadow). Anchored at the top-left corner like the team icons (mode 0).
        pos.y -= 8192.0;
        float frow = floor((pos.y - 3.0 + 6.0) / 19.0);
        pos.x = pos.x - cx + tlx;
        pos.y = pos.y - 3.0 - 19.0 * frow + 7.0;
        return color;
    }
    if (c.r == 253 && c.b > 0) {
        // Meltdown minimap. A glyph's top vertices sit on its boss bar row's text line (y = 3 + 19 k: ascent 7), its
        // bottom ones B px lower (B is never a multiple of 19); no vertex index is needed (26.x draws with a base vertex).
        bool top = abs(mod(pos.y - 3.0 + 0.5, 19.0) - 0.5) < 0.25;
        pos.x = pos.x - cx + 4.0 + tlx;
        pos.y = float(c.g) + (top ? 0.0 : float(c.b));
        return vec4(1.0, 1.0, 1.0, color.a);
    }
    if (c.r == 63 && c.g >= 6 && (c.b == 22 || c.b == 2 || c.b == 1)) {   // the minimap's shadow
        pos.y = -300.0;
        return color;
    }
    if (c.r == 252 && (c.b == 200 || c.b == 201)) {
        // owner 2026-12-18: the Bingo card (game-plugins/Bingo CardHud, font mcmbingo:card from bingo_hud.py). Top vertices
        // sit on the boss bar text line (ascent 7); a bottom vertex's offset from it mod 19 names the glyph height.
        float m = mod(pos.y - 3.0 + 0.5, 19.0) - 0.5;
        float h = abs(m) < 0.25 ? 0.0 : mcm_card_h(int(floor(m + 0.5)));
        mcm_card(pos, gw, gh, cx, pos.x - cx + 221.0, float(c.g) + 256.0 * float(c.b - 200) + h);
        return vec4(1.0, 1.0, 1.0, color.a);
    }
    if (c.r == 63 && c.b == 50) {   // the Bingo card's shadow (252, G, 200 / 201 x 0.25)
        pos.y = -300.0;
        return color;
    }
    int mode = -1;
    bool shadow = false;
    if (c.r == 254 && c.g == 1) {
        if (c.b == 100) mode = 0; else if (c.b == 112) mode = 1; else if (c.b == 124) mode = 2;
        else if (c.b == 136) mode = 3; else if (c.b == 148) mode = 4;
    } else if (c.r >= 62 && c.r <= 64 && c.g == 0 && c.b >= 24 && c.b <= 38) {
        mode = (c.b - 24) / 3;                                    // shadows 25 / 28 / 31 / 34 / 37, +-1
        shadow = true;
    }
    if (mode < 0) return color;
    // boss bar names are drawn at y = 3 + 19 * row; keep only the offset inside the row. Glyph tops / bottoms (shadow
    // included) lie 3 above .. 12 below the text line for modes 0-2 and 9 above .. 8 below for the 16 px status glyphs
    // (ascent 16, resourcepack/src/skybattle_hud.py), so the row is found from 6 resp. 10 px above the line (the HEAD
    // shader used 6 for both and folded the status glyphs' top edge into the row above).
    float row = floor((pos.y - 3.0 + (mode >= 3 ? 10.0 : 6.0)) / 19.0);
    float yr = pos.y - 3.0 - 19.0 * row;
    if (mode == 0) { pos.x = pos.x - cx + tlx; pos.y = yr + 7.0; }                  // top-left corner
    else if (mode == 1) { pos.x = pos.x - cx + gw; pos.y = yr + 7.0; }              // top-right corner
    else if (mode == 2) { pos.y = yr + gih - 48.0; }                                 // above the hotbar
    else if (mode == 3) { pos.x = pos.x + 10.0; pos.y = yr + gih - 48.0; }           // game status right of the logo
    else { pos.y = -100.0; shadow = true; }                                          // hidden centring copy
    return vec4(1.0, 1.0, 1.0, shadow ? 0.0 : color.a);
}
"""

# 1.21 / 1.21.1 (pack format 34): vanilla rendertype_text (GLSL 150, loose uniforms, .json program) + HUD + TAB list
VSH = """#version 150

#moj_import <fog.glsl>

// owner 2026-12-15 (resourcepack/src/overlay_hud.py): vanilla 1.21.1 rendertype_text plus screen anchoring for the MCC
// HUD (com.mcm.McmTopHud, mcm_hud below) and the TAB list scaled to the screen (mcm_tab). Everything else is vanilla.

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;

uniform sampler2D Sampler2;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

out float vertexDistance;
out vec4 vertexColor;
out vec2 texCoord0;
""" + TAB_GLSL + HUD_GLSL + """
void main() {
    vec3 pos = Position;
    vec4 col = Color;
    if (mcm_is_tab(pos)) pos = mcm_tab(pos);
    else col = mcm_hud(pos, Color);
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);

    vertexDistance = fog_distance(pos, FogShape);
    vertexColor = col * texelFetch(Sampler2, UV2 / 16, 0);
    texCoord0 = UV0;
}
"""

# 1.21.11 (pack format 75): vanilla rendertype_text (GLSL 330, uniform blocks from the client's own includes, no .json;
# the GUI's text pipeline gui_text uses this program too) + HUD. No TAB scaling: since 1.21.6 the GUI is drawn without
# z (GuiRenderer), so the tab list has no marker left (see game-plugins/research/HUD_VERSIONS.md).
VSH_1_21_11 = """#version 330

#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

// owner 2026-12-15 (resourcepack/src/overlay_hud.py VSH_1_21_11): vanilla 1.21.11 rendertype_text plus the screen
// anchoring of the MCC HUD (com.mcm.McmTopHud, mcm_hud below). Everything else is vanilla.

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;

uniform sampler2D Sampler2;

out float sphericalVertexDistance;
out float cylindricalVertexDistance;
out vec4 vertexColor;
out vec2 texCoord0;
""" + HUD_GLSL + """
void main() {
    vec3 pos = Position;
    vec4 col = mcm_hud(pos, Color);
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);

    sphericalVertexDistance = fog_spherical_distance(pos);
    cylindricalVertexDistance = fog_cylindrical_distance(pos);
    vertexColor = col * texelFetch(Sampler2, UV2 / 16, 0);
    texCoord0 = UV0;
}
"""

# 26.3 (pack format 97): vanilla core/text (compiled by the client with shaderc for Vulkan 1.2 semantics: #include,
# explicit locations, no loose uniforms) + HUD on the GUI variant only (pipelines gui_text / gui_text_grayscale define
# IS_GUI; world, see-through, grayscale and OIT text keep the vanilla code path).
VSH_26_3 = """#version 330
#extension GL_ARB_separate_shader_objects : require

// owner 2026-12-15 (resourcepack/src/overlay_hud.py VSH_26_3): vanilla 26.3 core/text plus the screen anchoring of the
// MCC HUD (com.mcm.McmTopHud, mcm_hud below) for GUI text (IS_GUI). Everything else is vanilla.

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
#include <minecraft:fog.glsl>
#include <minecraft:sample_lightmap.glsl>
#endif

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
layout(location = 3) in ivec2 UV2;
#endif

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
uniform sampler2D Sampler2;
layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
#endif

layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec2 texCoord0;
#ifdef IS_GUI
""" + HUD_GLSL + """#endif

void main() {
#ifdef IS_GUI
    vec3 pos = Position;
    vec4 col = mcm_hud(pos, Color);
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);
#else
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
#endif

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    vertexColor = Color * sample_lightmap(Sampler2, UV2);
#elif defined(IS_GUI)
    vertexColor = col;
#else
    vertexColor = Color;
#endif
    texCoord0 = UV0;
}
"""

# the tab list's background fills (GuiGraphics.fill -> RenderType.gui -> rendertype_gui)
GUI_VSH = """#version 150

// owner 2026-12-15 (resourcepack/src/overlay_hud.py): vanilla rendertype_gui; the TAB list's background is scaled with
// its text (mcm_tab).

in vec3 Position;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec4 vertexColor;
""" + TAB_GLSL + """
void main() {
    vec3 pos = Position;
    if (mcm_is_tab(pos)) pos = mcm_tab(pos);
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);

    vertexColor = Color;
}
"""

# player heads and ping icons of listed players (GuiGraphics.blit / blitSprite -> position_tex / position_tex_color)
POS_TEX_VSH = """#version 150

// owner 2026-12-15 (resourcepack/src/overlay_hud.py): vanilla position_tex; TAB list icons are scaled with it (mcm_tab).

in vec3 Position;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 texCoord0;
""" + TAB_GLSL + """
void main() {
    vec3 pos = Position;
    if (mcm_is_tab(pos)) pos = mcm_tab(pos);
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);

    texCoord0 = UV0;
}
"""

POS_TEX_COLOR_VSH = """#version 150

// owner 2026-12-15 (resourcepack/src/overlay_hud.py): vanilla position_tex_color; TAB list icons are scaled with it
// (mcm_tab).

in vec3 Position;
in vec2 UV0;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 texCoord0;
out vec4 vertexColor;
""" + TAB_GLSL + """
void main() {
    vec3 pos = Position;
    if (mcm_is_tab(pos)) pos = mcm_tab(pos);
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);

    texCoord0 = UV0;
    vertexColor = Color;
}
"""

TAB_SHADERS = {'rendertype_text': VSH, 'rendertype_gui': GUI_VSH, 'position_tex': POS_TEX_VSH,
               'position_tex_color': POS_TEX_COLOR_VSH}


def shader_json(vj, name):
    """The vanilla 1.21.1 program JSON with the ScreenSize uniform added (the client sets it on every program that
    declares it: ShaderInstance.setDefaultUniforms). Default 0 = not set: mcm_is_tab() is then false (vanilla)."""
    j = json.loads(vj.read(f'assets/minecraft/shaders/core/{name}.json'))
    j['uniforms'] = [u for u in j['uniforms'] if u['name'] != 'ScreenSize'] + \
        [{'name': 'ScreenSize', 'type': 'float', 'count': 2, 'values': [0.0, 0.0]}]
    return jd(j)


# ====================================================================== build
def build(live_zip, jar):
    z = zipfile.ZipFile(live_zip)
    team = [Image.open(io.BytesIO(z.read(f'assets/mcc/textures/_fonts/team/{n}.png'))).convert('RGBA') for n in TEAMS]
    vj = zipfile.ZipFile(jar)
    ascii_png = Image.open(io.BytesIO(vj.read('assets/minecraft/textures/font/ascii.png'))).convert('RGBA')
    ascii_chars = next(p for p in json.loads(vj.read('assets/minecraft/font/include/default.json'))['providers']
                       if p.get('file') == 'minecraft:font/ascii.png')['chars']
    out, imgs = {}, {}

    def tex(path, im):
        out[f'assets/mcc/textures/font/pos/{path}.png'] = png(im)
        imgs[path] = im
        return f'mcc:font/pos/{path}.png'

    prov = [{'type': 'space', 'advances': {**{chr(0xF000 + k): 1 << k for k in range(9)},
                                           **{chr(0xF010 + k): -(1 << k) for k in range(9)}}}]
    for i, n in enumerate(TEAMS):
        f = tex(f'team_{n}', advance_pin(team[i]))
        prov.append({'type': 'bitmap', 'file': f, 'ascent': 8, 'height': 8, 'chars': [chr(0xE000 + i)]})
        fo = tex(f'team_{n}_out', advance_pin(eliminated(team[i])))
        prov.append({'type': 'bitmap', 'file': fo, 'ascent': 8, 'height': 8, 'chars': [chr(0xE010 + i)]})
        prov.append({'type': 'bitmap', 'file': f, 'ascent': 12, 'height': 16, 'chars': [chr(0xE020 + i)]})
    prov.append({'type': 'bitmap', 'file': tex('sword', advance_pin(mask(SWORD, SWORD_PAL))), 'ascent': 8, 'height': 9, 'chars': ['']})
    prov.append({'type': 'bitmap', 'file': tex('skull', advance_pin(mask(SKULL, SKULL_PAL))), 'ascent': 8, 'height': 9, 'chars': ['']})
    for d, im in enumerate(digits_from_ascii(ascii_png)):
        prov.append({'type': 'bitmap', 'file': tex(f'digit_{d}', advance_pin(im)), 'ascent': 7, 'height': 8, 'chars': [chr(0xE040 + d)]})
    # owner 2026-12-16: MCC's full team row (own team, teammates, VS, other teams)
    prov.append({'type': 'bitmap', 'file': tex('mate_skull', advance_pin(mask(MATE_SKULL, MATE_SKULL_PAL))), 'ascent': 8, 'height': 8, 'chars': [chr(0xE032)]})
    prov.append({'type': 'bitmap', 'file': tex('vs', advance_pin(mask(VS, dict(zip('#', [VS_COL]))))), 'ascent': 7, 'height': 7, 'chars': [chr(0xE033)]})
    for i, n in enumerate(TEAMS):
        prov.append({'type': 'bitmap', 'file': tex(f'person_{n}', advance_pin(person(n))), 'ascent': 8, 'height': 8, 'chars': [chr(0xE060 + i)]})
    # skin faces, one 1 px glyph per face row (McmTopHud.FACE0 / FACE_INLINE0). E070+r: for the HUD shader, lifted
    # FACE_LIFT px down (the shader tells them apart by that and keeps their colour, HUD_GLSL); E078+r: plain, on the
    # row's text line (boss-bar fallback). Pixel r sits 1 px above the line + r, like the 8 px team icons (ascent 8).
    for r in range(8):
        f = tex(f'face_{r}', face_pixel(r))
        prov.append({'type': 'bitmap', 'file': f, 'ascent': 8 - FACE_LIFT, 'height': 9, 'chars': [chr(0xE070 + r)]})
        prov.append({'type': 'bitmap', 'file': f, 'ascent': 8, 'height': 9, 'chars': [chr(0xE078 + r)]})
    for k in range(9):   # MCC's dark translucent plate behind the row / counters (same tone as the timer plate)
        prov.append({'type': 'bitmap', 'file': tex(f'plate_{1 << k}', Image.new('RGBA', (1 << k, 13), (0, 0, 0, 110))),
                     'ascent': 10, 'height': 13, 'chars': [chr(0xE050 + k)]})
    out['assets/mcc/font/pos.json'] = jd({'providers': prov})
    out['assets/mcc/font/tabname.json'] = jd({'providers': [
        {'type': 'space', 'advances': {' ': 4}},
        {'type': 'bitmap', 'file': 'minecraft:font/ascii.png', 'ascent': 8, 'height': 8, 'chars': ascii_chars}]})

    for name, src in TAB_SHADERS.items():
        out[f'{OVERLAY_DIR}/assets/minecraft/shaders/core/{name}.vsh'] = src.encode()
        out[f'{OVERLAY_DIR}/assets/minecraft/shaders/core/{name}.json'] = shader_json(vj, name)
    for d, fmt, shaders in OVERLAYS:
        for name, var in (shaders or {}).items():
            out[f'{d}/assets/minecraft/shaders/core/{name}.vsh'] = globals()[var].encode()
    # owner 2026-12-15: 1.21.1 draws the empty armour / shield slot icons from item textures (1.21.2+ from the gui
    # sprites container/slot/*, which resourcepack/src/skybattle_hud.py restyles): the same icons for 1.21.1
    for n in ('helmet', 'chestplate', 'leggings', 'boots', 'shield'):
        sp = f'assets/minecraft/textures/gui/sprites/container/slot/{n}.png'
        if sp in z.namelist():
            out[f'{OVERLAY_DIR}/assets/minecraft/textures/item/empty_armor_slot_{n}.png'] = z.read(sp)

    gui = 'assets/minecraft/textures/gui/sprites/hud/'

    def sprite(name, im):
        out[gui + name + '.png'] = png(im)
        imgs['gui/' + name] = im

    for hc in ('', 'hardcore_'):
        for blink in (False, True):
            b = '_blinking' if blink else ''
            sprite(f'heart/container{"_hardcore" if hc else ""}{b}', heart_container(blink))
            sprite(f'heart/{hc}full{b}', heart('normal', False, blink))
            sprite(f'heart/{hc}half{b}', heart('normal', True, blink))
            for kind in ('poisoned', 'withered', 'absorbing', 'frozen'):
                sprite(f'heart/{kind}_{hc}full{b}', heart(kind, False, blink))
                sprite(f'heart/{kind}_{hc}half{b}', heart(kind, True, blink))
    sprite('heart/vehicle_container', heart_container())
    sprite('heart/vehicle_full', heart('normal'))
    sprite('heart/vehicle_half', heart('normal', True))
    for st in ('full', 'half', 'empty'):
        sprite(f'food_{st}', food(st))
        sprite(f'food_{st}_hunger', food(st, True))
    sprite('hotbar', hotbar())
    sprite('experience_bar_background', xp_background())
    sprite('hotbar_selection', hotbar_selection())
    sprite('hotbar_offhand_left', offhand(True))
    sprite('hotbar_offhand_right', offhand(False))

    meta = json.loads(z.read('pack.mcmeta'))
    ov = meta.setdefault('overlays', {}).setdefault('entries', [])
    # 1.21.9+ (format 65+) read min_format / max_format; once any entry reaches a pre-65 format every entry also needs
    # "formats" with the same bounds (checked against 26.3's PackFormat$IntermediaryFormat). Older clients read "formats".
    dirs = {d for d, _, _ in OVERLAYS}
    ov[:] = [e for e in ov if e.get('directory') not in dirs] + [
        {'formats': [f, f], 'directory': d} if f <= 64 else {'formats': [f, f], 'min_format': f, 'max_format': f, 'directory': d}
        for d, f, _ in OVERLAYS]
    out['pack.mcmeta'] = jd(meta)
    return out, imgs, ascii_png


def write_zip(live_zip, new):
    tmp = live_zip + '.tmp'
    with zipfile.ZipFile(live_zip) as zin, zipfile.ZipFile(tmp, 'w', zipfile.ZIP_DEFLATED) as zo:
        for info in zin.infolist():
            if info.filename in new:
                continue
            zo.writestr(info, zin.read(info.filename))
        for name in sorted(new):
            zi = zipfile.ZipInfo(name, (2026, 12, 15, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            zo.writestr(zi, new[name])
    os.replace(tmp, live_zip)


if __name__ == '__main__':
    args = sys.argv[1:]
    files, images, ascii_img = build(LIVE, JAR)
    if '--out' in args:
        d = args[args.index('--out') + 1]
        for name, data in files.items():
            p = os.path.join(d, name)
            os.makedirs(os.path.dirname(p), exist_ok=True)
            with open(p, 'wb') as f:
                f.write(data)
        print(f'{len(files)} entries written to {d}')
    if '--preview' in args:
        import hud_preview
        hud_preview.render(args[args.index('--preview') + 1], images, ascii_img)
    if '--write' in args:
        write_zip(LIVE, files)
        print(f'{len(files)} entries patched into {LIVE}')
