"""owner 2026-12-15: preview sheet for overlay_hud.py - each MCC ref crop beside our render at the same scale.

Called by `python resourcepack/src/overlay_hud.py --preview OUT.png`. Our render copies the layout code of
com.mcm.McmTopHud / McmHud.tab and the vanilla GUI positions (hotbar, hearts, hunger, offhand) at a 488 x 272 GUI
(the refs: 1490 px wide game at GUI scale ~3.05) and is drawn at 3x.
"""
import io
import os
import zipfile

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
LIVE = os.path.join(REPO, 'plugins', 'MinecraftMondayCore', 'pack', 'BlockShowdown_Pack.zip')
REFS = os.environ.get('MCC_REFS', os.path.join(os.environ.get('TEMP', ''), 'meltdown_refs'))
TEAMS = ['red', 'orange', 'yellow', 'lime', 'green', 'cyan', 'aqua', 'blue', 'purple', 'pink']
TEAM_NAMES = ['Red Rabbits', 'Orange Ocelots', 'Yellow Yaks', 'Lime Llamas', 'Green Geckos', 'Cyan Coyotes',
              'Aqua Axolotls', 'Blue Bats', 'Purple Pandas', 'Pink Parrots']
TEAM_RGB = [(255, 85, 85), (255, 170, 0), (255, 255, 85), (85, 255, 85), (0, 170, 0), (0, 170, 170),
            (85, 255, 255), (85, 85, 255), (170, 0, 170), (255, 85, 255)]
GW, GH, S = 488, 272, 3


class Font:
    """Vanilla ASCII (ascii.png) text with the vanilla drop shadow."""
    def __init__(self, ascii_png):
        self.png = ascii_png

    def cell(self, ch):
        c = ord(ch)
        return self.png.crop(((c % 16) * 8, (c // 16) * 8, (c % 16) * 8 + 8, (c // 16) * 8 + 8))

    def adv(self, ch):
        if ch == ' ':
            return 4
        cell = self.cell(ch)
        w = 0
        for x in range(8):
            if any(cell.getpixel((x, y))[3] for y in range(8)):
                w = x + 1
        return w + 1

    def width(self, s):
        return sum(self.adv(c) for c in s)

    def draw(self, im, s, x, y, rgb, shadow=True):
        for pass_ in ((1, 0.25), (0, 1.0)) if shadow else ((0, 1.0),):
            off, k = pass_
            cx = x
            col = tuple(int(v * k) for v in rgb) + (255,)
            for ch in s:
                if ch != ' ':
                    cell = self.cell(ch)
                    for yy in range(8):
                        for xx in range(8):
                            if cell.getpixel((xx, yy))[3]:
                                px, py = cx + xx + off, y + yy + off
                                if 0 <= px < im.width and 0 <= py < im.height:
                                    im.putpixel((px, py), col)
                cx += self.adv(ch)
        return x + self.width(s)


def paste(dst, src, x, y, h=None):
    if h is not None and h != src.height:
        src = src.resize((round(src.width * h / src.height), h), Image.NEAREST)
    dst.alpha_composite(src, (x, y))


def screen_bg():
    im = Image.new('RGBA', (GW, GH))
    d = ImageDraw.Draw(im)
    for y in range(GH):   # a dim interior like the Meltdown lab
        v = 70 + int(30 * y / GH)
        d.line([(0, y), (GW, y)], fill=(v - 20, v - 8, v + 10, 255))
    return im


def draw_hud(im, imgs, z, font, kills=3, deaths=0, out_team=4, row=10, frozen=False, own=6, sel=0):
    """Our full HUD on a 488 x 272 GUI (positions = McmTopHud + the shader + vanilla Gui)."""
    cx = GW // 2
    # top-left team row (McmTopHud.overlay): plate x 2, w 10n+4, y 4..17; icons x 5+10i, y 6
    paste(im, Image.new('RGBA', (10 * row + 4, 13), (0, 0, 0, 110)), 2, 4)
    for i in range(row):
        key = f'team_{TEAMS[i]}_out' if i == out_team else f'team_{TEAMS[i]}'
        paste(im, imgs[key], 5 + 10 * i, 6, h=8)
    # top-right: number right-aligned to -95, sword -89, deaths to -67, skull -61; plate y 4..17
    k = str(kills)
    ks = -95 - (6 * len(k) - 1)
    end = -50 if deaths is not None else -76
    paste(im, Image.new('RGBA', (end - (ks - 5), 13), (0, 0, 0, 110)), GW + ks - 5, 4)
    for i, ch in enumerate(k):
        paste(im, imgs[f'digit_{ch}'], GW + ks + 6 * i, 7)
    paste(im, imgs['sword'], GW - 89, 6)
    if deaths is not None:
        d = str(deaths)
        ds = -67 - (6 * len(d) - 1)
        for i, ch in enumerate(d):
            paste(im, imgs[f'digit_{ch}'], GW + ds + 6 * i, 7)
        paste(im, imgs['skull'], GW - 61, 6)
    # vanilla Gui: hotbar, selection, offhand, xp bar, hearts, food
    x0 = cx - 91
    paste(im, imgs['gui/hotbar'], x0, GH - 22)
    paste(im, imgs['gui/hotbar_selection'], x0 - 1 + 20 * sel, GH - 23)
    paste(im, imgs['gui/hotbar_offhand_left'], x0 - 29, GH - 23)
    paste(im, imgs['gui/experience_bar_background'], x0, GH - 29)
    for i in range(10):
        hx = x0 + i * 8
        paste(im, imgs['gui/heart/container'], hx, GH - 39)
        paste(im, imgs['gui/heart/frozen_full' if frozen else 'gui/heart/full'], hx, GH - 39)
        fx = cx + 91 - i * 8 - 9
        paste(im, imgs['gui/food_full'], fx, GH - 39)
    # team logo: 16 px, x centre - 8, top at gui height - 53 (shader: row offset - 5 + height - 48)
    paste(im, imgs[f'team_{TEAMS[own]}'], cx - 8, GH - 53, h=16)


def draw_tab(font, z, imgs, game='Meltdown'):
    """McmHud.tab: title, red rule, 'Game - GAME COINS:', blank, team rows + member rows, red rule."""
    icon = lambda n: Image.open(io.BytesIO(z.read(f'assets/mcc/textures/_fonts/team/{n}.png'))).convert('RGBA')
    coin = Image.open(io.BytesIO(z.read('assets/mcc/textures/_fonts/coin.png'))).convert('RGBA')
    teams = [(9, 305, ['aimsey', 'Eskay22', 'ShubbleYT', 'fWhip'], False),
             (1, 275, ['hannahxxrose', 'ish13c', 'MinuteTech', 'TeanaKitten'], False),
             (8, 275, ['GeminiTay', 'Grian', 'impulseSV', 'Purpled'], True),
             (4, 190, ['jojosolos', 'Ph1LzA', 'Pyroscythe', 'Fit'], False),
             (6, 120, ['Feinberg', 'infinitedrift', 'Legundo', 'ZombieCleo'], False),
             (3, 95, ['4CVIT', 'DarkEyebrows', 'Nominalgravy', 'Roscumber'], False),
             (7, 85, ['Cambam919', 'heyGraecie', 'milkberry', 'fruitberries'], False),
             (2, 70, ['Shadoune666', 'CrystalMolly', 'iChurro', 'aldo_geo'], True)]
    w = 250
    for idx, c, ms, out in teams:
        w = max(w, font.width('1. ') + 9 + font.width(' ' + TEAM_NAMES[idx]) + 12 + font.width(f'{c:,}') + 9)
        w = max(w, sum(font.width(m) for m in ms) + 8 * 3 + 16)
    lines = 3 + 1 + 3 * len(teams) - 1   # McmHud.tab, hud.tab-block-lines 3: team, members, blank
    hgt = lines * 9 + 9 + 15   # + the empty entry row before the footer rule
    im = Image.new('RGBA', (w + 24, hgt + 12), (60, 70, 90, 255))
    d = ImageDraw.Draw(im)
    d.rectangle([12 - 1, 4 - 1, 12 + w, 4 + hgt], fill=(30, 35, 45, 255))   # vanilla tab plate: black 50 %
    X, y = 12, 4
    title = 'MCC: AZ'
    font.draw(im, title, X + (w - font.width(title)) // 2, y, (255, 255, 85)); y += 9
    d.line([(X, y + 4), (X + w - 1, y + 4)], fill=(200, 32, 44, 255)); y += 9
    t = f'{game} - GAME COINS:' if game else 'TOTAL COINS:'
    font.draw(im, t, X + (w - font.width(t)) // 2, y, (255, 255, 255)); y += 9
    y += 9
    for i, (idx, c, ms, out) in enumerate(teams):
        rank = i + 1   # MCC ranks by position, ties too
        if i > 0:
            y += 9     # blank line between team blocks
        col = TEAM_RGB[idx]
        dim = tuple(int(v * 0.5) for v in col)
        x = font.draw(im, f'{rank}. ', X, y, (170, 170, 170) if out else (255, 255, 255))
        paste(im, icon(TEAMS[idx]), x, y, h=8); x += 9
        font.draw(im, ' ' + TEAM_NAMES[idx], x, y, dim if out else col)
        cs = f'{c:,}'
        cx = X + w - 9 - font.width(cs)
        font.draw(im, cs, cx, y, (170, 170, 170) if out else (255, 255, 255))
        paste(im, coin, X + w - 9, y, h=8)
        y += 9
        names = sum(font.width(m) for m in ms)
        gap = max(8, (w - 16 - names) // 3)
        x = X
        for j, m in enumerate(ms):
            dimm = out or (j == 3 and i == 1)   # an offline member
            font.draw(im, m, x, y, dim if dimm else col)   # vanilla font, a full line under the team
            x += font.width(m) + gap
        y += 9
    d.line([(X, y + 4 + 10), (X + w - 1, y + 4 + 10)], fill=(200, 32, 44, 255))   # footer rule after the empty entry row
    return im


def label(im, text, font, x, y):
    font.draw(im, text, x, y, (255, 255, 255))


def render(out_path, imgs, ascii_png):
    z = zipfile.ZipFile(LIVE)
    font = Font(ascii_png)
    ref = lambda n: Image.open(os.path.join(REFS, n)).convert('RGBA')
    tf, mm, fz, tab = ref('triple_freeze_teamrow_kills.webp'), ref('minimap_starting.webp'), ref('frozen_teammates.webp'), ref('tab_menu.webp')
    # the refs: game area x 256..1746 (1490 px), GUI scale 3.05
    RX0, RS = 256, 1490 / GW

    def ours(**kw):
        g = screen_bg()
        draw_hud(g, imgs, z, font, **kw)
        return g.resize((GW * S, GH * S), Image.NEAREST)

    def refcrop(img, gx0, gy0, gx1, gy1):
        c = img.crop((round(RX0 + gx0 * RS), round(gy0 * RS), round(RX0 + gx1 * RS), round(gy1 * RS)))
        return c.resize((round((gx1 - gx0) * S), round((gy1 - gy0) * S)), Image.LANCZOS)

    def ourcrop(img, gx0, gy0, gx1, gy1):
        return img.crop((gx0 * S, gy0 * S, gx1 * S, gy1 * S))

    full = ours(kills=3, deaths=0, out_team=4, row=10)
    frozen = ours(kills=0, deaths=0, out_team=-1, row=10, frozen=True)
    kills_only = ours(kills=12, deaths=None, out_team=2, row=8)
    pairs = [
        ('Top-left team row (MCC: triple_freeze; ours: Green crossed out, no VS strip)', refcrop(tf, 60, 0, 170, 20), ourcrop(full, 0, 0, 110, 20)),
        ('Top-right sword/kills + skull/deaths (MCC: triple_freeze; ours: Meltdown)', refcrop(tf, 380, 0, 445, 20), ourcrop(full, 380, 0, 445, 20)),
        ('Kill counter in other PvP games (ours: no deaths, 12 kills)', ourcrop(kills_only, 380, 0, 445, 20), None),
        ('Hearts, team logo, hunger, offhand, hotbar (MCC: minimap_starting)', refcrop(mm, 120, GH - 60, 370, GH), ourcrop(full, 120, GH - 60, 370, GH)),
        ('Frozen hearts (MCC: frozen_teammates)', refcrop(fz, 150, GH - 45, 250, GH - 28), ourcrop(frozen, 150, GH - 45, 250, GH - 28)),
    ]
    tab_ours = draw_tab(font, z, imgs).resize(None or (0, 0)) if False else draw_tab(font, z, imgs)
    tab_ours = tab_ours.resize((tab_ours.width * S, tab_ours.height * S), Image.NEAREST)
    tab_ref = refcrop(tab, 135, 10, 360, 250)
    whole_ref = tf.crop((RX0, 0, RX0 + 1490, 836)).resize((GW * S, GH * S), Image.LANCZOS)

    pad = 16
    rows_h = sum(max(a.height, b.height if b else 0) + 40 for _, a, b in pairs)
    W = max(GW * S * 2 + pad * 3, tab_ref.width + tab_ours.width + pad * 3)
    H = 40 + GH * S + 40 + rows_h + 40 + max(tab_ref.height, tab_ours.height) + pad * 2
    sheet = Image.new('RGBA', (W, H), (24, 24, 30, 255))
    big = Font(ascii_png)

    def caption(text, x, y):
        tmp = Image.new('RGBA', (big.width(text) + 2, 10), (0, 0, 0, 0))
        big.draw(tmp, text, 0, 0, (255, 255, 160))
        sheet.alpha_composite(tmp.resize((tmp.width * 2, tmp.height * 2), Image.NEAREST), (x, y))

    y = pad
    caption('Whole screen: MCC (triple_freeze_teamrow_kills) | ours (488x272 GUI, x3)', pad, y); y += 26
    sheet.alpha_composite(whole_ref, (pad, y))
    sheet.alpha_composite(full, (pad * 2 + GW * S, y))
    y += GH * S + 14
    for text, a, b in pairs:
        caption(text + ('  -  left MCC | right ours' if b else ''), pad, y); y += 26
        sheet.alpha_composite(a, (pad, y))
        if b:
            sheet.alpha_composite(b, (pad * 2 + a.width, y))
        y += max(a.height, b.height if b else 0) + 14
    caption('TAB list (MCC: tab_menu) | ours: no "Presented by", GAME COINS in a game (TOTAL in the lobby), Purple + Yellow knocked out (dim)', pad, y); y += 26
    sheet.alpha_composite(tab_ref, (pad, y))
    sheet.alpha_composite(tab_ours, (pad * 2 + tab_ref.width, y))
    sheet.convert('RGB').save(out_path, optimize=True)
    print('preview', out_path, sheet.size)
