"""v2: standings built INTO the plaza. Voxel scene of the whole plaza (+ approach, rainbow road).
Grid axes: (x east, N = -z north, h = y - 70). Plaza centre world (0.5, 80.5); floor block y=70 (h=0)."""
import sys, os, math
sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "tools")))
import numpy as np
import engine
from engine import *

for name, rgbv, kw in (("sandstone", (222, 205, 160), {}), ("smooth_stone", (165, 165, 165), {}), ("orange_t", (160, 82, 40), {}),
                       ("azalea", (95, 135, 55), {}), ("hedge2", (45, 95, 35), {}), ("moss", (90, 110, 40), {}),
                       ("sand", (235, 220, 160), {}), ("water", (60, 120, 200), {"alpha": 0.6})):
    engine.mat(name, rgbv, **kw)
engine.PAL_RGB_NP = np.array(engine.PAL_RGB, dtype=np.float32)
engine.PAL_A_NP = np.array(engine.PAL_A, dtype=np.float32)
engine.PAL_E_NP = np.array(engine.PAL_E, dtype=np.float32)

CX, CZ = 0.5, 80.5
OPEN = ((270, 34), (90, 7), (0, 6), (180, 6), (45, 5), (135, 5))


def opening(a):
    return any(abs(((a - c) % 360 + 540) % 360 - 180) < w for c, w in OPEN)


def ang(x, z):
    a = math.degrees(math.atan2(z + 0.5 - CZ, x + 0.5 - CX))
    return a + 360 if a < 0 else a


# ------------------------------------------------------------------ data
PLAYERS = [(1, "KelpKnight", 5215, "light_blue"), (2, "Pixelbard", 4883, "orange"), (3, "Mossy_Moe", 4405, "green"),
           (4, "Quartz_Q", 4012, "cyan"), (5, "Noodle99", 3975, "blue"), (6, "Ferrite", 3943, "red"),
           (7, "Zinnia", 3667, "yellow"), (8, "BoxJelly", 3567, "lime"), (9, "Tarn", 3557, "orange"), (10, "Hexa_Hen", 3410, "light_blue")]
TEAMS10 = [("light_blue", "Aqua", 11880), ("orange", "Orange", 9930), ("green", "Green", 8260), ("cyan", "Cyan", 7410),
           ("blue", "Blue", 6636), ("red", "Red", 5848), ("purple", "Purple", 5629), ("yellow", "Yellow", 4210),
           ("pink", "Pink", 3105), ("lime", "Lime", 1870)]
TEAMS8 = [t for t in TEAMS10 if t[0] not in ("purple", "pink")]
TEAM_ORDER = ["red", "orange", "yellow", "lime", "green", "cyan", "light_blue", "blue", "purple", "pink"]  # pad index = team index
NAMES = {"red": "Red", "orange": "Orange", "yellow": "Yellow", "lime": "Lime", "green": "Green", "cyan": "Cyan", "light_blue": "Aqua",
         "blue": "Blue", "purple": "Purple", "pink": "Pink"}
SKINS = [(236, 190, 150), (190, 135, 100), (120, 80, 60), (245, 205, 170), (210, 160, 120)]
HAIRS = [(60, 40, 30), (20, 20, 20), (200, 160, 60), (110, 60, 30), (150, 40, 30)]

# ------------------------------------------------------------------ geometry helpers
def new_grid():
    return Grid(-46, 46, -152, -24, -5, 48)


class W:
    """world-coordinate wrapper: set(x, y, z) with y as world y; accepts block indices."""
    def __init__(self, g):
        self.g = g

    def set(self, x, y, z, m):
        self.g.set(int(x), -int(z) - 1, int(y) - 70, m)

    def get(self, x, y, z):
        return self.g.get(int(x), -int(z) - 1, int(y) - 70)


def gp(x, y, z):
    """world continuous -> grid continuous"""
    return (x, -z, y - 70)


def polar(r, a_deg):
    a = math.radians(a_deg)
    return CX + r * math.cos(a), CZ + r * math.sin(a)


def tile_cells(r, a_deg, w, d):
    """cells of a w (tangential) x d (radial) tile centred at polar (r, a)."""
    cx, cz = polar(r, a_deg)
    a = math.radians(a_deg)
    er = (math.cos(a), math.sin(a))
    et = (-math.sin(a), math.cos(a))
    out = []
    rng = int(max(w, d)) + 2
    for x in range(int(cx) - rng, int(cx) + rng + 1):
        for z in range(int(cz) - rng, int(cz) + rng + 1):
            dx, dz = x + 0.5 - cx, z + 0.5 - cz
            if abs(dx * er[0] + dz * er[1]) <= d / 2 + 1e-6 and abs(dx * et[0] + dz * et[1]) <= w / 2 + 1e-6:
                out.append((x, z))
    return out


# ------------------------------------------------------------------ plaza base
def plaza_floor(w, x, z):
    rr = math.hypot(x + 0.5 - CX, z + 0.5 - CZ)
    a = ang(x, z)
    if rr > 40.5:
        return None
    if rr <= 15.0:
        return "gold" if rr > 14.0 else ("blue_t" if (x + z) % 2 == 0 else "blue_c")
    if rr <= 16.5:
        return "blackstone" if round(a / 7.5) % 2 == 0 else "ochre"
    if rr <= 33.5:
        if x == 0 and z >= 95 and z <= 107:
            return "ochre" if z % 4 == 0 else "gold"
        if z == 80 and ((-29 <= x <= -17) or (17 <= x <= 26)):
            return "sea" if x % 4 == 0 else "gold"
        sp = abs(((a % 30) + 30) % 30 - 15)
        if sp > 15 - 18.0 / max(rr, 1):
            return "smooth_stone"
        if 24.5 < rr < 25.5:
            return "granite"
        hb = ((x + 2 * z) // 2 + (0 if z % 2 == 0 else 1)) % 4
        return ("bricks", "terra", "granite", "orange_t")[hb]
    if rr <= 34.5:
        return "gold"
    return "sandstone" if (x + z) % 2 else "stone_bricks"


def base_plaza(g, with_planters=True):
    w = W(g)
    for x in range(-46, 47):
        for z in range(26, 153):
            w.set(x, 69, z, "grass")
    # approach platform north + steps
    for x in range(-31, 32):
        for z in range(28, 38):
            for y in range(70, 73):
                w.set(x, y, z, "stone_bricks")
            w.set(x, 73, z, "red_wool" if abs(x) <= 2 else "gold" if abs(x) == 3 else "andesite")
    for i, z in enumerate((40, 39, 38)):
        for x in range(-22, 23):
            for y in range(70, 71 + i + 1):
                w.set(x, y, z, "quartz")
    for x in range(-22, 23):
        for z in range(38, 41):
            pass
    # plaza floor, hedge ring
    for x in range(-42, 43):
        for z in range(40, 122):
            m = plaza_floor(w, x, z)
            if not m:
                continue
            rr = math.hypot(x + 0.5 - CX, z + 0.5 - CZ)
            for y in range(66, 70):
                w.set(x, y, z, "stone_bricks")
            w.set(x, 70, z, m)
            a = ang(x, z)
            if rr > 37.4 and not opening(a):
                w.set(x, 70, z, "stone_bricks")
                if rr > 38.1:
                    w.set(x, 71, z, "hedge2")
                    w.set(x, 72, z, "azalea" if (x * 7 + z * 3) % 5 == 0 else "leaf")
                else:
                    w.set(x, 71, z, "stone_bricks")
    # lamp posts
    for k in range(24):
        a = k * 15 + 7.5
        if opening(a) or opening(a + 4) or opening(a - 4):
            continue
        x, z = polar(36.0, a)
        x, z = int(math.floor(x)), int(math.floor(z))
        w.set(x, 70, z, "andesite")
        for y in (71, 72, 73):
            w.set(x, y, z, "blackstone")
        w.set(x, 74, z, "gold")
        w.set(x, 75, z, "lantern")
    # planters
    if with_planters:
        for k in range(8):
            if k in (5, 6):
                continue
            a = k * 45 + 22.5
            cx, cz = polar(25.5, a)
            cx, cz = int(math.floor(cx)), int(math.floor(cz))
            for x in range(cx - 1, cx + 2):
                for z in range(cz - 1, cz + 2):
                    rim = x != cx or z != cz
                    w.set(x, 71, z, "stone_bricks" if rim else "moss")
                    if not rim:
                        w.set(x, 72, z, "leaf")
    # gate towers + banners (north, context)
    for s in (-1, 1):
        for x in range(s * 25 - 2, s * 25 + 3):
            for z in range(31, 36):
                for y in range(73, 106):
                    w.set(x, y, z, "quartz" if (x + z) % 5 else "blackstone")
    for x in range(-23, 24):
        for z in range(32, 35):
            for y in (101, 102, 103):
                w.set(x, y, z, "blackstone")
    for i in range(10):
        x0 = -19 + i * 4
        for c in range(3):
            for y in range(86 + (0 if c == 1 else 1), 101):
                w.set(x0 + c, y, 33, "w_" + DYES[i])
    # rainbow road (sand strip) + arch
    for x in range(-2, 3):
        for z in range(121, 153):
            w.set(x, 69, z, "sand")
    for x in range(-24, 25):
        for y in range(63, 92):
            rr = math.hypot(x + 0.5, y - 66)
            if 13.5 <= rr <= 23.5 and y >= 64:
                bi = max(0, min(9, int(23.5 - rr)))
                for z in (139, 140, 141):
                    w.set(x, y, z, "c_" + DYES[bi])


# ------------------------------------------------------------------ pre-tournament team select (existing code)
def team_select(g, n=8):
    w = W(g)
    for i in range(10):
        a = -49.5 + i * 11.0
        cx, cz = polar(29.5, a)
        bx, bz = int(math.floor(cx)), int(math.floor(cz))
        dye = DYES[i]
        act = i < n
        for x in range(bx - 1, bx + 2):
            for z in range(bz - 1, bz + 2):
                center = x == bx and z == bz
                edge = x == bx or z == bz
                w.set(x, 70, z, ("sea" if center else ("c_" + dye) if edge else "gold") if act else "dark_grey")
        ox, oz = polar(32.8, a)
        ox, oz = int(math.floor(ox)), int(math.floor(oz))
        tx = 0 if abs(math.cos(math.radians(a))) >= abs(math.sin(math.radians(a))) else 1
        tz = 1 - tx
        for s in (-1, 0, 1):
            px, pz = ox + s * tx, oz + s * tz
            if s == 0:
                seq = [("w_" + dye), "glass", "glass", ("w_" + dye), "gold", "lantern"]
            else:
                seq = ["c_" + dye] * 4 + ["gold", "lantern"]
            if not act:
                seq = ["dark_grey"] * 4 + ["gold", "lantern"]
            for j, m in enumerate(seq):
                w.set(px, 71 + j, pz, m)


# ------------------------------------------------------------------ right wing: live team leaderboard
def slot_angle(rank, n):
    start = (10 - n) // 2
    return -49.5 + (start + rank - 1) * 11.0


def pillar_h(coins, cmax, hmin=3, hmax=15):
    return hmin + round((hmax - hmin) * coins / cmax)


def team_board(g, teams):
    w = W(g)
    n = len(teams)
    cmax = max(t[2] for t in teams)
    for i in range(10):  # pads stay as plates; inactive ones dark
        a = -49.5 + i * 11.0
        cx, cz = polar(29.5, a)
        bx, bz = int(math.floor(cx)), int(math.floor(cz))
        for x in range(bx - 1, bx + 2):
            for z in range(bz - 1, bz + 2):
                w.set(x, 70, z, "gold" if (x + z) % 2 else "dark_grey")
    for rank, (dye, name, coins) in enumerate(teams, 1):
        a = slot_angle(rank, n)
        h = pillar_h(coins, cmax)
        for (x, z) in tile_cells(32.8, a, 3, 3):
            for y in range(71, 71 + h - 1):
                w.set(x, y, z, "c_" + dye)
            w.set(x, 71 + h - 1, z, "gold")
        for (x, z) in tile_cells(32.8, a, 1, 1):
            w.set(x, 71 + h, z, "sea")
        if rank == 1:  # crown on the leader
            cx, cz = polar(32.8, a)
            for (x, z) in tile_cells(32.8, a, 3, 1):
                w.set(x, 71 + h, z, "gold")
            for (x, z) in tile_cells(32.8, a, 1, 1):
                w.set(x, 71 + h + 1, z, "gold")


# ------------------------------------------------------------------ left wing: player riser + your placement
RISER = []  # (rank, r, angle, top_above, kind)


def riser_slots():
    out = []
    for rank, t, top in ((2, -4.0, 5 - 1), (1, 0.0, 5), (3, 4.0, 3 + 0)):
        pass
    # back plinths: rank 2 left (south), 1 centre, 3 right (north); tops +4/+5/+3
    for rank, t, top in ((2, -5.5, 4), (1, 0.0, 5), (3, 5.5, 3)):
        r = 31.5
        out.append(dict(rank=rank, r=r, a=180 + math.degrees(t / r), w=5, d=4, top=top))
    for i, rank in enumerate((4, 5, 6, 7)):
        t = (i - 1.5) * 4.2
        r = 26.5
        out.append(dict(rank=rank, r=r, a=180 + math.degrees(t / r), w=4.2, d=3, top=2))
    for i, rank in enumerate((8, 9, 10)):
        t = (i - 1) * 5.0
        r = 22.5
        out.append(dict(rank=rank, r=r, a=180 + math.degrees(t / r), w=5.0, d=3, top=1))
    return out


def player_riser(g):
    w = W(g)
    for s in riser_slots():
        top = s["top"]
        for (x, z) in tile_cells(s["r"], s["a"], s["w"], s["d"]):
            for y in range(71, 71 + top - 1):
                w.set(x, y, z, "cream" if s["rank"] > 3 or y < 70 + top - 1 else "cream")
            w.set(x, 70 + top, z, "quartz")
        # gold front edge
        for (x, z) in tile_cells(s["r"] - s["d"] / 2 + 0.5, s["a"], s["w"], 1):
            w.set(x, 70 + top, z, "gold")
        if s["rank"] <= 3:
            medal = ("gold", "silver", "bronze")[s["rank"] - 1]
            mx, mz = polar(s["r"] - s["d"] / 2 - 0.3, s["a"])
            for (x, z) in tile_cells(s["r"] - s["d"] / 2 - 0.6, s["a"], 2, 1):
                for y in (71 + top - 3, 71 + top - 2):
                    if y >= 71:
                        w.set(x, y, z, medal)
    # your placement pedestal (south end, nearest the spawn)
    for (x, z) in tile_cells(27.5, 146, 3, 3):
        w.set(x, 70, z, "gold")
    for (x, z) in tile_cells(27.5, 146, 1, 1):
        for y in (71, 72):
            w.set(x, y, z, "quartz")
        w.set(x, 73, z, "yellow_c")


def your_pos():
    x, z = polar(27.5, 146)
    return (x, 74.0, z)


# ------------------------------------------------------------------ signs (block lettering)
G5x = {"T": ["XXXXX", "..X..", "..X..", "..X..", "..X.."], "S": [".XXXX", "X....", ".XXX.", "....X", "XXXX."],
       "E": G5["E"], "A": G5["A"], "M": G5["M"]}
G3x = dict(G3)
G3x.update({"P": ["XXX", "X.X", "XXX", "X..", "X.."], "Y": ["X.X", "X.X", ".X.", ".X.", ".X."], "R": ["XX.", "X.X", "XX.", "X.X", "X.X"],
            "N": ["XX.", "X.X", "X.X", "X.X", "X.X"], "K": ["X.X", "X.X", "XX.", "X.X", "X.X"], "I": ["XXX", ".X.", ".X.", ".X.", "XXX"],
            "G": ["XXX", "X..", "X.X", "X.X", "XXX"], "S": ["XXX", "X..", "XXX", "..X", "XXX"]})


def text_w(word, f):
    gw = len(next(iter(f.values()))[0])
    return len(word) * gw + len(word) - 1


def put_text(w, word, f, x, z_start, dz, y_top, m):
    """letters on the plane x=const; first column at z_start, columns advance by dz (+1 south / -1 north)."""
    gw = len(next(iter(f.values()))[0])
    c0 = 0
    for ch in word:
        for r, row in enumerate(f[ch]):
            for c, bit in enumerate(row):
                if bit == "X":
                    w.set(x, y_top - r, z_start + dz * (c0 + c), m)
        c0 += gw + 1


def sign_players(g):
    """West gantry at x=-37 facing east. Viewer faces west: reading direction = north = decreasing z."""
    w = W(g)
    x = -38
    for z in range(62, 100):
        for y in range(86, 100):
            edge = z in (62, 99) or y in (86, 99)
            w.set(x, y, z, "gold" if edge else "red")
    for zz in (63, 98):
        for y in range(70, 86):
            for xx in (-38, -37):
                w.set(xx, y, zz, "quartz" if y % 4 else "gold")
    put_text(w, "PLAYER", G3x, x + 1, 80 + text_w("PLAYER", G3x) // 2, -1, 97, "white")
    put_text(w, "RANKINGS", G3x, x + 1, 80 + text_w("RANKINGS", G3x) // 2, -1, 91, "white")
    for z in range(66, 96):
        w.set(x + 1, 87, z, "gold") if False else None
    # crown emblem on top
    for c, row in enumerate(("X..X..X", "XX.X.XX", "XXXXXXX", "XXXXXXX")):
        for k, bit in enumerate(row):
            if bit == "X":
                w.set(x, 103 - c, 83 - k + 0, "gold")
    for z in range(62, 100):
        w.set(x, 100, z, "white")


def sign_teams(g):
    """East gantry at x=+38 facing west (viewer faces east: reading direction = south = increasing z)."""
    w = W(g)
    x = 38
    for z in range(63, 98):
        for y in range(92, 106):
            edge = z in (63, 97) or y in (92, 105)
            w.set(x, y, z, "gold" if edge else "cyan_c")
    for zz in (64, 96):
        for y in range(70, 92):
            for xx in (37, 38):
                w.set(xx, y, zz, "quartz" if y % 4 else "gold")
    put_text(w, "TEAMS", G5x, x - 1, 80 - text_w("TEAMS", G5x) // 2, 1, 102, "white")
    for c, row in enumerate(("X..X..X", "XX.X.XX", "XXXXXXX", "XXXXXXX")):
        for k, bit in enumerate(row):
            if bit == "X":
                w.set(x, 109 - c, 77 + k, "gold")


def plaza_scene(state="select", n=8, left=True, old_wall=False):
    g = new_grid()
    base_plaza(g)
    if left:
        player_riser(g)
        sign_players(g)
    sign_teams(g)
    if state == "select":
        team_select(g, n)
    else:
        team_board(g, TEAMS8 if n == 8 else TEAMS10[:n])
    return g
