"""Hall of Fame scene definitions (voxel + data). Frame: u = depth into the building (0 = front wall, 17 = back wall),
v = lateral (v>0 = LEFT when entering = individuals wing, v<0 = RIGHT = teams wing), h = height (0 = floor block).
World mapping: x = -20 - u, z = 80 + v, y = 70 + h."""
import math
from engine import *

U_BACK = 17
VW = 18            # outer half width (v -18..18 -> 37 blocks, world z 62..98)
CEIL = 13
ROOF = 14

# ------------------------------------------------------------------ data
PLAYERS = [  # rank, name, coins, team dye
    (1, "KelpKnight", 5215, "light_blue"), (2, "Pixelbard", 4883, "orange"), (3, "Mossy_Moe", 4405, "green"),
    (4, "Quartz_Q", 4012, "cyan"), (5, "Noodle99", 3975, "blue"), (6, "Ferrite", 3943, "red"),
    (7, "Zinnia", 3667, "yellow"), (8, "BoxJelly", 3567, "lime"), (9, "Tarn", 3557, "orange"), (10, "Hexa_Hen", 3410, "light_blue")]
TEAMS10 = [("light_blue", "Aqua", 11880), ("orange", "Orange", 9930), ("green", "Green", 8260), ("cyan", "Cyan", 7410),
           ("blue", "Blue", 6636), ("red", "Red", 5848), ("purple", "Purple", 5629), ("yellow", "Yellow", 4210),
           ("pink", "Pink", 3105), ("lime", "Lime", 1870)]
TEAMS8 = [t for t in TEAMS10 if t[0] not in ("purple", "pink")]
SKINS = [(236, 190, 150), (190, 135, 100), (120, 80, 60), (245, 205, 170), (210, 160, 120)]
HAIRS = [(60, 40, 30), (20, 20, 20), (200, 160, 60), (110, 60, 30), (150, 40, 30)]

# --- individuals layout: (rank, centre v, centre u, top surface h)
def ind_slots(mirror=False):
    out = []
    for rank, vc, top in ((1, 6, 6), (2, 10, 5), (3, 14, 4)):
        out.append((rank, vc, 14.5, top))
    for i, rank in enumerate((4, 5, 6, 7)):
        out.append((rank, 6 + 2 * i, 11.5, 3))
    for i, rank in enumerate((8, 9, 10)):
        out.append((rank, 5 + 2 * i, 8.5, 2))
    if mirror:
        out = [(r, 1 - v, u, t) for r, v, u, t in out]
    return out


def dye_rgb(d):
    return DYE_RGB[d]


# ------------------------------------------------------------------ shell
def new_grid():
    return Grid(-16, 22, -24, 24, 0, 44)


def ground(g):
    for u in range(-16, 0):
        for v in range(-24, 25):
            r = (u * 31 + v * 17) & 7
            m = "bricks" if r < 3 else "terra" if r < 5 else "granite"
            if u <= -6:
                m = "blue_c" if (u + v) % 2 == 0 else "blue_t"
            if u == -5:
                m = "gold"
            if u == -4:
                m = "ochre" if v % 2 == 0 else "blackstone"
            g.set(u, v, 0, m)
    for u in range(-3, 0):  # red carpet forecourt (Champs style)
        for v in range(-2, 3):
            g.set(u, v, 0, "red_wool")
        g.set(u, -3, 0, "gold")
        g.set(u, 3, 0, "gold")
    for u in range(-16, 0):  # flush guide runner (existing) in the middle
        pass
    for v in range(-24, 25):
        for u in range(18, 23):
            g.set(u, v, 0, "grass")


def shell(g, interior_walls="glass"):
    # floor
    for u in range(0, U_BACK + 1):
        for v in range(-VW, VW + 1):
            m = "andesite" if (u + v) % 2 == 0 else "dark_grey"
            if u in (0, U_BACK) or abs(v) == VW:
                m = "quartz"
            g.set(u, v, 0, m)
    # rainbow floor strip (aisle) from door to the Your Placement pillar
    for u in range(1, 14):
        for v in (-1, 0, 1):
            g.set(u, v, 0, "c_" + DYES[(u - 1) * 10 // 13])
    # side walls, back wall
    for h in range(1, CEIL):
        for u in range(0, U_BACK + 1):
            for v in (-VW, VW):
                g.set(u, v, h, "white" if h > 3 else "cyan_c")
        for v in range(-VW, VW + 1):
            m = "white" if h > 9 else "cyan_c" if h <= 2 else "cyan_glass" if abs(v) % 5 != 0 else "quartz"
            if interior_walls == "solid":
                m = "white" if h > 2 else "cyan_c"
            g.set(U_BACK, v, h, m)
    # ceiling (checker like the MCC 20 hall) + roof deck
    for u in range(0, U_BACK + 1):
        for v in range(-VW, VW + 1):
            m = "black" if (u + v) % 2 == 0 else "white"
            if v % 6 == 0:
                m = "gold"
            if u % 4 == 2 and v % 6 == 3:
                m = "sea"
            g.set(u, v, CEIL, m)
            g.set(u, v, ROOF, "white")


# ------------------------------------------------------------------ fronts
def door_cut(g, vv=2, hh=6, u=0):
    for v in range(-vv, vv + 1):
        for h in range(1, hh + 1):
            g.set(u, v, h, 0)


def front_A(g):
    """Compact: low wings, fascia lettering HALL | OF | FAME across the whole frontage, small crown pylon, canopy porch."""
    for v in range(-VW, VW + 1):
        for h in range(1, 17):
            if h <= 2:
                m = "cyan_c"
            elif h <= 8:
                m = "quartz" if v % 5 == 0 else "cyan_glass"
            elif h <= 15:
                m = "red"
            else:
                m = "gold"
            g.set(0, v, h, m)
    put_word(g, "HALL", G3, -1, 18, 14, "white")      # v 18..4
    put_word(g, "FAME", G3, -1, -4, 14, "white")      # v -4..-18
    # pylon v -3..3
    for u in range(-1, 4):
        for v in range(-3, 4):
            for h in range(1, 23):
                if u <= 0 or h >= 14:
                    g.set(u, v, h, "red")
            g.set(u, v, 22, "gold")
    for h in range(1, 22):
        g.set(-1, -3, h, "quartz")
        g.set(-1, 3, h, "quartz")
    put_word(g, "OF", G3, -2, 3, 16, "yellow_c")
    put_pat(g, CROWN, -2, 3, 21, "gold")
    # door opening 5 x 6 through pylon + front wall, orange lintel and jambs
    for u in range(-1, 1):
        for v in range(-2, 3):
            for h in range(1, 7):
                g.set(u, v, h, 0)
    for v in range(-3, 4):
        g.set(-1, v, 7, "orange_c")
    for h in range(1, 7):
        g.set(-1, -3, h, "orange_c")
        g.set(-1, 3, h, "orange_c")
    # canopy over the carpet
    for u in range(-5, -1):
        for v in range(-5, 6):
            g.set(u, v, 8, "white")
            g.set(u, v, 9, "gold" if u == -5 else "white")
    for v in (-5, 5):
        for h in range(1, 8):
            g.set(-5, v, h, "quartz")
    for v in (-9, 9):
        for h in range(1, 4):
            g.set(-3, v, h, "blackstone")
        g.set(-3, v, 4, "gold")
        g.set(-3, v, 5, "lantern")


def front_B(g):
    """Wide: full-height glass storey, tall red panel with stacked block letters HALL / OF / FAME, crown on top, crown banners."""
    for v in range(-VW, VW + 1):
        for h in range(1, 13):
            m = "cyan_c" if h <= 2 else ("quartz" if v % 6 == 0 else "glass")
            g.set(0, v, h, m)
        g.set(0, v, 13, "white")
        g.set(0, v, 14, "gold")
    for v in list(range(-VW, -13)) + list(range(14, VW + 1)):
        for h in range(15, 25):
            g.set(0, v, h, "cyan_c" if (v + h) % 7 else "white")
        g.set(0, v, 25, "gold")
    for v in range(-13, 14):
        for h in range(13, 35):
            for u in (-2, -1):
                g.set(u, v, h, "white" if (abs(v) == 13 or h in (13, 34)) else "red")
            g.set(0, v, h, "red")
    for v in (-13, 13):
        for h in range(13, 35):
            g.set(-3, v, h, "quartz")
    for v in range(-9, 10):
        g.set(-2, v, 35, "white")
        g.set(-1, v, 35, "white")
    for v in range(-5, 6):
        g.set(-2, v, 36, "white")
        g.set(-1, v, 36, "white")
    put_pat(g, ["X...X...X", "XX..X..XX", "XXXXXXXXX", "XXXXXXXXX", "XXXXXXXXX"], -2, 4, 41, "gold")
    put_word(g, "HALL", G5, -3, 11, 32, "white")
    put_word(g, "OF", G5, -3, 5, 26, "yellow_c")
    put_word(g, "FAME", G5, -3, 11, 20, "white")
    for v in range(-2, 3):
        for h in range(1, 7):
            for u in range(-3, 1):
                g.set(u, v, h, 0)
    for v in range(-3, 4):
        g.set(0, v, 7, "orange_c")
    for h in range(1, 7):
        g.set(0, -3, h, "orange_c")
        g.set(0, 3, h, "orange_c")
    for v in (-7, 7):
        for h in range(1, 4):
            g.set(-3, v, h, "blackstone")
        g.set(-3, v, 4, "gold")
        g.set(-3, v, 5, "lantern")
    for s in (-1, 1):  # crown banners on the end wings
        v0 = s * 16
        for h in range(16, 24):
            for dv in (-1, 0, 1):
                g.set(-1, v0 + dv, h, "red" if h > 16 else "gold")
        g.set(-1, v0, 20, "gold")
        g.set(-1, v0, 21, "gold")


def front_C(g):
    """Open-fronted pavilion: colonnade + fascia beam + lettered band; the interior and both podiums are visible from the plaza."""
    for vc in (-14, -10, -6, 5, 9, 13):
        for dv in (0, 1):
            for u in (-1, 0):
                for h in range(1, 13):
                    g.set(u, vc + dv, h, "quartz")
    for v in list(range(-VW, -14)) + list(range(15, VW + 1)):
        for h in range(1, 13):
            g.set(0, v, h, "white" if h > 2 else "cyan_c")
    for v in range(-VW, VW + 1):
        g.set(0, v, 13, "white")
        g.set(-1, v, 13, "gold")
        g.set(0, v, 14, "gold")
        for h in range(15, 21):
            g.set(0, v, h, "red")
        g.set(0, v, 21, "gold")
    put_word(g, "HALL", G3, -1, 18, 19, "white")
    put_word(g, "FAME", G3, -1, -4, 19, "white")
    put_word(g, "OF", G3, -1, 3, 19, "yellow_c")
    for v in range(-4, 5):
        for h in (22, 23):
            g.set(0, v, h, "white")
    put_pat(g, CROWN, 0, 3, 27, "gold")
    for v in range(-VW + 2, VW - 1):
        if abs(v) > 4 and v % 2 == 0:
            g.set(-2, v, 1, "gold")
    for v in (-8, 8):
        for h in range(1, 4):
            g.set(-3, v, h, "blackstone")
        g.set(-3, v, 4, "gold")
        g.set(-3, v, 5, "lantern")


# ------------------------------------------------------------------ individuals + placement
def individuals(g):
    # back tier plinths (u 13..16): rank 1/2/3 at v 4..7 / 8..11 / 12..15, tops 6/5/4
    for rank, (v0, v1), top in ((1, (4, 7), 6), (2, (8, 11), 5), (3, (12, 15), 4)):
        g.box(13, 16, v0, v1, 1, top - 2, "cream")
        g.box(13, 16, v0, v1, top - 1, top - 1, "quartz")
        for v in range(v0, v1 + 1):
            g.set(13, v, top - 1, "gold")
        medal = ("gold", "silver", "bronze")[rank - 1]
        mc = (v0 + v1) // 2
        for dv in (0, 1):
            for dh in (0, 1):
                g.set(13, mc + dv, top - 3 + dh, medal)
    # mid tier (u 10..12, top 3) v 5..12 ; front tier (u 7..9, top 2) v 4..9
    for v in range(5, 13):
        for u in range(10, 13):
            g.set(u, v, 1, "cream")
            g.set(u, v, 2, "quartz" if u > 10 else "gold")
    for v in range(4, 10):
        for u in range(7, 10):
            g.set(u, v, 1, "quartz" if u > 7 else "cream")


def your_placement(g):
    """1x1 pillar on the door axis (u 15, v 0): quartz shaft, yellow cap, top surface at 4.0."""
    g.box(15, 15, 0, 0, 1, 2, "quartz")
    g.box(15, 15, 0, 0, 3, 3, "yellow_c")
    for u in range(13, 18):
        for v in range(-2, 3):
            if u in (13, 17) or abs(v) == 2:
                g.set(u, v, 0, "gold")


# ------------------------------------------------------------------ team options (right wing, v<0)
def tiers(mirror=True):
    return ind_slots(mirror)


def team_podium(g, teams):
    """T1: banner podium. Same riser geometry as the players wing, mirrored. Rows trimmed to the team count."""
    n = len(teams)
    top3 = ((1, (-7, -4), 6), (2, (-11, -8), 5), (3, (-15, -12), 4))
    for rank, (v0, v1), top in top3:
        if rank > n:
            continue
        dye = teams[rank - 1][0]
        g.box(13, 16, v0, v1, 1, top - 2, "cream")
        g.box(13, 16, v0, v1, top - 1, top - 1, "quartz")
        for v in range(v0, v1 + 1):
            g.set(13, v, top - 1, "gold")
        mc = (v0 + v1) // 2
        medal = ("gold", "silver", "bronze")[rank - 1]
        for dv in (0, 1):
            for dh in (0, 1):
                g.set(13, mc + dv, top - 3 + dh, medal)
        # crest plinth: 2 wide x 1 deep x 2 tall in team colour, gold cap
        g.box(14, 14, mc, mc + 1, top, top + 1, "c_" + dye)
        g.box(14, 14, mc, mc + 1, top + 2, top + 2, "gold")
        # banner hanging on the back wall (u=16), 4 wide x 5 tall, pointed bottom
        bot = top + 2
        bt = 12
        for h in range(bt, bot - 1, -1):
            for v in range(v0, v1 + 1):
                if h == bot and v in (v0, v1):
                    continue
                g.set(16, v, h, "w_" + dye)
        for v in range(v0, v1 + 1):
            g.set(16, v, bt, "gold")
        # white crown icon on the banner (4 wide x 3)
        put_pat(g, ["X..X", "XXXX", "XXXX"], 16, v1, bt - 2, "white")
    # mid tier ranks 4..7 and front tier ranks 8..10 (flags), trimmed
    mids = [(4, 6), (5, 8), (6, 10), (7, 12)]
    fronts = [(8, 5), (9, 7), (10, 9)]
    for rank, vc in mids:
        if rank > n:
            continue
        vcm = 1 - vc
        for v in (vcm - 1, vcm):
            for u in range(10, 13):
                g.set(u, v, 1, "cream")
                g.set(u, v, 2, "quartz" if u > 10 else "gold")
        for h in range(3, 6):
            g.set(11, vcm, h, "w_" + teams[rank - 1][0])
        g.set(11, vcm, 6, "gold")
    for rank, vc in fronts:
        if rank > n:
            continue
        vcm = 1 - vc
        for v in (vcm - 1, vcm):
            for u in range(7, 10):
                g.set(u, v, 1, "quartz" if u > 7 else "cream")
        for h in range(2, 5):
            g.set(8, vcm, h, "w_" + teams[rank - 1][0])
        g.set(8, vcm, 5, "gold")


def team_board(g, teams):
    """T2: sidebar-style wall board on the back wall of the right wing + a crown trophy that takes the leader's colour."""
    n = len(teams)
    hb = math.ceil(n * 0.75 + 3.2)
    h0, h1 = 2, 2 + hb - 1
    for v in range(-17, -3):
        for h in range(1, 13):
            g.set(16, v, h, "white" if h > 9 else "cyan_c")
            g.set(17, v, h, "white" if h > 9 else "cyan_c")
    for v in range(-16, -4):
        for h in range(h0, h1 + 1):
            edge = v in (-16, -5) or h in (h0, h1)
            edge2 = v in (-15, -6) or h in (h0 + 1, h1 - 1)
            g.set(16, v, h, "gold" if edge else "blackstone" if edge2 else "black")
    # title bar
    for v in range(-14, -6):
        g.set(16, v, h1 - 1, "blackstone")
    # floor emblem in the leader's colour (flat, so it never blocks the board)
    lead = teams[0][0]
    for u in range(7, 12):
        for v in range(-13, -8):
            edge = u in (7, 11) or v in (-13, -9)
            g.set(u, v, 0, "gold" if edge else "c_" + lead)
    g.set(9, -11, 0, "white")


def team_pillars(g, teams):
    """T3: pillars whose height scales with coins; two staggered rows (back = odd ranks, front = even ranks)."""
    n = len(teams)
    ncols = (n + 1) // 2
    cmax = max(t[2] for t in teams)
    vmin = -5 - 3 * (ncols - 1)
    for v in range(vmin, -3):
        for u in range(7, 15):
            g.set(u, v, 1, "cream" if (u + v) % 2 else "quartz")
    for i, (dye, name, coins) in enumerate(teams):
        c = i // 2
        back = i % 2 == 0
        v0, v1 = -5 - 3 * c, -4 - 3 * c
        u0, u1 = (12, 13) if back else (8, 9)
        H = 1 + round(8 * coins / cmax)
        top = 2 + H
        g.box(u0, u1, v0, v1, 2, top - 2, "c_" + dye)
        g.box(u0, u1, v0, v1, top - 1, top - 1, "gold")
    # back wall decoration
    for v in range(-17, -3):
        for h in range(1, 13):
            g.set(16, v, h, "white" if h > 9 else "cyan_c")
            g.set(17, v, h, "white" if h > 9 else "cyan_c")
    for v in range(-17, -3):
        g.set(16, v, 7, "gold")


def pillar_geom(teams):
    out = []
    cmax = max(t[2] for t in teams)
    for i, (dye, name, coins) in enumerate(teams):
        c = i // 2
        back = i % 2 == 0
        v0, v1 = -5 - 3 * c, -4 - 3 * c
        u0, u1 = (12, 13) if back else (8, 9)
        H = 1 + round(8 * coins / cmax)
        out.append(dict(rank=i + 1, dye=dye, name=name, coins=coins, vc=(v0 + v1 + 1) / 2, uc=(u0 + u1 + 1) / 2, top=2 + H))
    return out
