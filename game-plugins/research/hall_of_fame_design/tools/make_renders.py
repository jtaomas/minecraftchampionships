"""Renders every voxel-based image. Run: python -I make_renders.py   (from this folder; writes to ..)"""
import os, sys, math
import numpy as np
from PIL import Image, ImageDraw
from scenes import *

OUT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
TXT = {"red": (255, 95, 95), "orange": (255, 170, 20), "yellow": (255, 240, 90), "lime": (110, 255, 110), "green": (70, 205, 70),
       "cyan": (50, 210, 210), "light_blue": (120, 240, 255), "blue": (130, 150, 255), "purple": (215, 120, 255), "pink": (255, 130, 230)}
GOLD = (255, 215, 60)
WHITE = (255, 255, 255)
ORD = {1: "1st", 2: "2nd", 3: "3rd"}
FRONTS = {"A": front_A, "B": front_B, "C": front_C}


def ordn(r):
    return ORD.get(r, f"{r}th")


def build(front="A", team="T1", n=8, cut=False):
    g = new_grid()
    ground(g)
    shell(g, "solid" if False else "glass")
    FRONTS[front](g)
    individuals(g)
    your_placement(g)
    teams = TEAMS8 if n == 8 else TEAMS10[:n]
    if team == "T1":
        team_podium(g, teams)
    elif team == "T2":
        team_board(g, teams)
    elif team == "T3":
        team_pillars(g, teams)
    if cut:
        g.box(-4, 17, -18, 18, 13, 14, 0)
        g.box(-6, 0, -18, 18, 1, 40, 0)
    return g, teams


# ------------------------------------------------------------------ overlays
def plane_composite(img, depth, cam, layer, plane_u, bias=0.25):
    """Composite an RGBA layer lying on the plane u=plane_u, per-pixel depth tested."""
    W, H = cam.size
    ys, xs = np.mgrid[0:H, 0:W]
    nx = ((xs + 0.5) / W * 2 - 1)
    ny = (1 - (ys + 0.5) / H * 2)
    d = cam.f[None, None] + (nx * cam.tx)[..., None] * cam.r[None, None] + (ny * cam.ty)[..., None] * cam.u[None, None]
    d = d / np.linalg.norm(d, axis=2, keepdims=True)
    with np.errstate(divide="ignore", invalid="ignore"):
        t = (plane_u - cam.pos[0]) / d[..., 0]
    la = np.array(layer)
    vis = (la[..., 3] > 0) & (t > 0) & (t - bias < depth)
    base = np.array(img.convert("RGB")).astype(float)
    al = la[..., 3:4] / 255.0
    out = np.where(vis[..., None], base * (1 - al) + la[..., :3] * al, base)
    return Image.fromarray(out.astype(np.uint8))


def persp_coeffs(src, dst):
    A = []
    B = []
    for (x, y), (X, Y) in zip(src, dst):
        A.append([X, Y, 1, 0, 0, 0, -x * X, -x * Y]); B.append(x)
        A.append([0, 0, 0, X, Y, 1, -y * X, -y * Y]); B.append(y)
    return np.linalg.solve(np.array(A, float), np.array(B, float))


def board_overlay(img, depth, cam, teams, v_left, v_right, h_top, h_bot, plane_u=15.95):
    """Flat sidebar-style board texture warped onto the wall plane."""
    PX = 64
    wb = abs(v_left - v_right)
    hb = h_top - h_bot
    tw, th = int(wb * PX), int(hb * PX)
    tex = Image.new("RGBA", (tw, th), (0, 0, 0, 0))
    d = ImageDraw.Draw(tex)
    rowh = 0.75 * PX
    d.text((tw / 2, 0.55 * PX), "TEAM STANDINGS", font=font(0.9 * PX), fill=GOLD + (255,), anchor="mm")
    d.line([(0.4 * PX, 1.05 * PX), (tw - 0.4 * PX, 1.05 * PX)], fill=(255, 255, 255, 120), width=3)
    y = 1.35 * PX
    for i, (dye, name, coins) in enumerate(teams):
        rc = GOLD if i == 0 else (235, 235, 235) if i == 1 else (255, 190, 90) if i == 2 else (170, 170, 170)
        d.text((0.45 * PX, y), f"{i + 1}.", font=font(0.6 * PX), fill=rc + (255,), anchor="lm")
        d.rounded_rectangle([1.25 * PX, y - 0.22 * PX, 1.67 * PX, y + 0.22 * PX], radius=6, fill=DYE_RGB[dye] + (255,), outline=(255, 255, 255, 200))
        d.text((1.9 * PX, y), name, font=font(0.6 * PX), fill=TXT[dye] + (255,), anchor="lm")
        d.text((tw - 1.05 * PX, y), f"{coins}", font=font(0.6 * PX), fill=WHITE + (255,), anchor="rm")
        d.ellipse([tw - 0.9 * PX, y - 0.17 * PX, tw - 0.58 * PX, y + 0.17 * PX], fill=GOLD + (255,), outline=(180, 130, 0, 255))
        y += rowh
    # warp onto the projected quad
    pts = [(plane_u, v_left, h_top), (plane_u, v_right, h_top), (plane_u, v_right, h_bot), (plane_u, v_left, h_bot)]
    dst = []
    for p in pts:
        P, _ = cam.project(p)
        if P is None:
            return img
        dst.append((P[0], P[1]))
    src = [(0, 0), (tw, 0), (tw, th), (0, th)]
    co = persp_coeffs(src, dst)  # maps output (X,Y) -> source (x,y)
    layer = tex.transform(img.size, Image.PERSPECTIVE, tuple(co), Image.BICUBIC)
    return plane_composite(img, depth, cam, layer, plane_u)


def over_individuals(img, depth, cam):
    for rank, vc, uc, top in sorted(ind_slots(), key=lambda s: -np.hypot(s[2] - cam.pos[0], s[1] - cam.pos[1])):
        _, name, coins, dye = PLAYERS[rank - 1]
        img = statue(img, depth, cam, (uc, vc, top), SKINS[rank % 5], DYE_RGB[dye], hair=HAIRS[(rank * 3) % 5], crown=rank <= 3)
    for rank, vc, uc, top in ind_slots():
        _, name, coins, dye = PLAYERS[rank - 1]
        sc = 1.7 if rank == 1 else 1.4 if rank <= 3 else 1.1
        lines = [(ordn(rank), GOLD), [(f"{coins} ", WHITE), ("●", GOLD)], (name, TXT[dye])]
        img = text_label(img, depth, cam, (uc, vc, top + 1.95 + (0.0 if rank <= 3 else 0.0)), lines, scale=sc)
    return img


def over_placement(img, depth, cam):
    img = statue(img, depth, cam, (15.5, 0.5, 4.0), SKINS[0], DYE_RGB["lime"], hair=HAIRS[2])
    img = text_label(img, depth, cam, (15.5, 0.5, 6.05), [("YOUR PLACEMENT", (255, 230, 120)), [("14.  ", WHITE), ("1406 ", WHITE), ("●", GOLD)], ("You", TXT["lime"])], scale=1.3)
    return img


def over_T1(img, depth, cam, teams):
    n = len(teams)
    tops = {1: (6, 6), 2: (5, 10), 3: (4, 14)}
    for rank in range(1, min(3, n) + 1):
        top, vc = tops[rank]
        vcm = 1 - vc
        dye, name, coins = teams[rank - 1]
        img = text_label(img, depth, cam, (14.5, vcm, top + 3.3), [(ordn(rank), GOLD), [(f"{coins} ", WHITE), ("●", GOLD)], (name, TXT[dye])], scale=1.7 if rank == 1 else 1.4)
    for rank, vc in ((4, 6), (5, 8), (6, 10), (7, 12)):
        if rank > n:
            continue
        dye, name, coins = teams[rank - 1]
        img = text_label(img, depth, cam, (11.5, 1 - vc, 6.3), [(ordn(rank), GOLD), [(f"{coins} ", WHITE), ("●", GOLD)], (name, TXT[dye])], scale=1.1)
    for rank, vc in ((8, 5), (9, 7), (10, 9)):
        if rank > n:
            continue
        dye, name, coins = teams[rank - 1]
        img = text_label(img, depth, cam, (8.5, 1 - vc, 5.3), [(ordn(rank), GOLD), [(f"{coins} ", WHITE), ("●", GOLD)], (name, TXT[dye])], scale=1.1)
    return img


def over_T2(img, depth, cam, teams):
    n = len(teams)
    hb = math.ceil(n * 0.75 + 3.2)
    h0, h1 = 2, 2 + hb - 1
    img = board_overlay(img, depth, cam, teams, -5.0, -16.0, h1 + 1 - 0.8, h0 + 0.8)
    return img


def over_T3(img, depth, cam, teams):
    for p in sorted(pillar_geom(teams), key=lambda p: -np.hypot(p["uc"] - cam.pos[0], p["vc"] - cam.pos[1])):
        img = text_label(img, depth, cam, (p["uc"], p["vc"], p["top"] + 0.3),
                         [(ordn(p["rank"]), GOLD), [(f"{p['coins']} ", WHITE), ("●", GOLD)], (p["name"], TXT[p["dye"]])], scale=1.0 if p["rank"] > 3 else 1.3)
    return img


def interior_render(front, team, n, look, size=(1024, 576), pos=(0.5, 0.5, 2.62), placement=True, indiv=True, vfov=70, cut=False):
    g, teams = build(front, team, n, cut)
    cam = Cam(pos, look, vfov=vfov, size=size)
    img, dep = render(g, cam)
    if indiv:
        img = over_individuals(img, dep, cam)
    if placement:
        img = over_placement(img, dep, cam)
    img = {"T1": over_T1, "T2": over_T2, "T3": over_T3}[team](img, dep, cam, teams)
    return img


def banner(img, title, sub=None, h=52):
    W, H = img.size
    out = Image.new("RGB", (W, H + h), (22, 26, 38))
    out.paste(img, (0, h))
    d = ImageDraw.Draw(out)
    d.text((14, h * 0.36 if sub else h / 2), title, font=font(21), fill=(255, 215, 80), anchor="lm")
    if sub:
        d.text((14, h * 0.78), sub, font=font(14, False), fill=(190, 200, 220), anchor="lm")
    return out


def caption(img, lines, h=None, color=(235, 238, 245)):
    W, H = img.size
    lh = 22
    h = h or (len(lines) * lh + 14)
    out = Image.new("RGB", (W, H + h), (22, 26, 38))
    out.paste(img, (0, 0))
    d = ImageDraw.Draw(out)
    for i, ln in enumerate(lines):
        d.text((14, H + 8 + i * lh), ln, font=font(15, False), fill=color)
    return out


# ------------------------------------------------------------------ exterior sheets
def dim_arrow(d, p0, p1, label, col=(255, 255, 255), off=(0, 0), sz=15):
    d.line([p0, p1], fill=col, width=2)
    for a, b in ((p0, p1), (p1, p0)):
        ang = math.atan2(b[1] - a[1], b[0] - a[0])
        for s in (-0.45, 0.45):
            d.line([a, (a[0] + 10 * math.cos(ang + s), a[1] + 10 * math.sin(ang + s))], fill=col, width=2)
    mx, my = (p0[0] + p1[0]) / 2 + off[0], (p0[1] + p1[1]) / 2 + off[1]
    tw = d.textlength(label, font=font(sz))
    d.rectangle([mx - tw / 2 - 4, my - sz * 0.7, mx + tw / 2 + 4, my + sz * 0.7], fill=(20, 24, 36))
    d.text((mx, my), label, font=font(sz), fill=col, anchor="mm")


def exterior_sheet(front, title, blurb, elev_h, elev_c, tq_pos, tq_look, tq_fov, notes):
    g, teams = build(front, "T1", 8)
    # front elevation (orthographic, looking in +u)
    cam1 = Cam((-60, 0.5, elev_c), (0, 0.5, elev_c), size=(860, 620), ortho=elev_h)
    i1, d1 = render(g, cam1)
    dr = ImageDraw.Draw(i1)
    # width / height dims
    def P(v, h):
        return cam1.project((-1, v, h))[0][:2]
    dim_arrow(dr, P(18.5, -1.5), P(-18.5, -1.5), "37 blocks (world z 62..98)", off=(0, 0))
    hmax = {"A": 22, "B": 41, "C": 27}[front]
    if front == "B": pass
    dim_arrow(dr, P(-21.0, 0), P(-21.0, hmax), f"{hmax} high", off=(0, 0))
    if front != "C":
        dim_arrow(dr, P(-2, 0), P(-2, 6), "door 5x6", col=(255, 190, 60), off=(-4, 0), sz=13)
    # human scale: 1.8 block figure next to the door
    i1 = statue(i1, d1, cam1, (-2.5, 6.0, 1.0), SKINS[0], DYE_RGB["blue"], h_blocks=1.8)
    # 3/4 view from the spawn side
    cam2 = Cam(tq_pos, tq_look, vfov=tq_fov, size=(860, 620))
    i2, d2 = render(g, cam2)
    i2 = statue(i2, d2, cam2, (-2.5, 5.5, 1.0), SKINS[0], DYE_RGB["blue"], h_blocks=1.8)
    W = i1.size[0] + i2.size[0]
    sheet = Image.new("RGB", (W, 620 + 44 + 28), (22, 26, 38))
    sheet.paste(i1, (0, 44 + 28)); sheet.paste(i2, (i1.size[0], 44 + 28))
    d = ImageDraw.Draw(sheet)
    d.text((14, 22), title, font=font(24), fill=(255, 215, 80), anchor="lm")
    d.text((W - 14, 22), blurb, font=font(15, False), fill=(190, 200, 220), anchor="rm")
    d.text((14, 44 + 14), "FRONT ELEVATION (orthographic, looking west from the plaza)", font=font(14), fill=(160, 220, 255), anchor="lm")
    d.text((i1.size[0] + 14, 44 + 14), "3/4 VIEW FROM THE SPAWN SIDE (south-east of the hall)", font=font(14), fill=(160, 220, 255), anchor="lm")
    sheet = caption(sheet, notes)
    sheet.save(os.path.join(OUT, f"02_exterior_{front}.png"))


def main(which=None):
    which = which or sys.argv[1:] or ["ext", "door", "teams", "wing"]
    if "ext" in which:
        exterior_sheet("A", "OPTION A - Compact hall: low wings, lettering runs HALL | OF | FAME along the frontage",
                       "cheapest; entrance 2 blocks off the plaza ring",
                       36, 11, (-34, 34, 15), (0, -2, 10), 50,
                       ["Footprint 37 x 18 (world x -37..-20, z 62..98) + canopy porch 4 deep. Parapet 16, crown pylon 22.   Palette: cyan_concrete base, cyan glass, quartz pillars, red_concrete fascia,",
                        "white_concrete letters (3x5), gold_block trim, orange_concrete door frame, red carpet forecourt.   Reference: wiki__HallOfFame.png (red/white/teal, crown, orange door) in a low-rise form."])
        exterior_sheet("B", "OPTION B - Wide hall: full-height glass storey + tall red panel, stacked block letters HALL / OF / FAME + crown",
                       "most recognisable; follows the MCC building",
                       48, 19, (-48, 40, 22), (0, -2, 18), 52,
                       ["Footprint 37 x 18 + panel relief 3 (world x -37..-17, z 62..98). Glass storey 12, red panel to 34, crown to 41. Letters 5x5 blocks, 23 wide; OF in yellow.",
                        "Palette: white_concrete frame + letters, red_concrete panel, cyan_concrete wing tops, glass storey, gold_block trim/crown, orange_concrete door.   Reference: wiki__HallOfFame.png (stacked letters on a red panel, crown on top)."])
        exterior_sheet("C", "OPTION C - Open pavilion: colonnade + lettered fascia; both podiums readable from the plaza",
                       "fewest steps to see the standings",
                       38, 13, (-34, 34, 14), (0, -2, 10), 50,
                       ["Footprint 37 x 18 (same shell), front has 6 quartz columns + 9-wide central opening; fascia band h15-20 with the A-style lettering, crown above (27). No door, no glass.",
                        "Palette: quartz columns, white beam, gold_block trim, red_concrete band, white letters, yellow OF.   Reference: The Champs / Walk of Fame colonnade look (wiki__TheChamps.png: gold, red, crown)."])
    if "door" in which:
        a = interior_render("A", "T1", 8, (17, 0.5, 4.0))
        a = banner(a, "Eye level from the doorway - both wings (8 teams, team option 1: banner podium)", "left wing = players, right wing = teams, floor strip = rainbow")
        a.save(os.path.join(OUT, "05_interior_doorway_T1_8teams.png"))
        b = interior_render("A", "T2", 10, (17, 0.5, 4.0))
        b = banner(b, "Eye level from the doorway - both wings (10 teams, team option 2: wall board)", "board rows scale with the team count")
        b.save(os.path.join(OUT, "05_interior_doorway_T2_10teams.png"))
    if "wing" in which:
        w = interior_render("A", "T1", 8, (11, 10.0, 4.0), pos=(-7, 10.0, 15.0), placement=False, vfov=52, cut=True, size=(1000, 600))
        w = banner(w, "Players wing, cutaway (roof + front wall removed): 3-tier riser, ranks 1-10", "rank 1 = highest, back, nearest the aisle; ranks descend outward and forward")
        w.save(os.path.join(OUT, "05b_interior_players_wing.png"))
    if "teams" in which:
        for opt, ttl, note in (("T1", "TEAM OPTION 1 - Banner podium (top 3 raised, banner + icon + coins per rank, flags for 4..N)",
                                ["Footprint 14 x 16 (v -4..-17, u 1..16); plinths 4x4 at +5/+4/+3 above the floor, banners 4x6 hung on the back wall, 2x3 flags on 1-block platforms.",
                                 "Palette: cream (smooth_sandstone) plinths, quartz tops, gold trim, team-colour wool banners/concrete totems, gold/silver/bronze medals.   Reference: dd_0156 podium + medals; mcc11_0124 plinths."]),
                               ("T2", "TEAM OPTION 2 - Wall board (text displays, sidebar style: rank, icon, name, coins)",
                                ["Footprint 12 wide board on the back wall (u=16), frame gold + polished_blackstone + black_concrete; height = ceil(0.75*N + 3.2) blocks (10 for 8 teams, 11 for 10). Floor emblem takes the leader's colour.",
                                 "Palette: black_concrete board, gold_block frame, white/cyan wall, leader-colour floor emblem.   Reference: dd_0138 sidebar (rank, team icon, name ...... coins)."]),
                               ("T3", "TEAM OPTION 3 - Pillars whose height scales with coins (two staggered rows)",
                                ["Footprint 14 x 8 (v -4..-17, u 7..14); pillars 2x2, height 1 + round(8*coins/max) above a 1-block plinth (max 9); back row = odd ranks, front row = even ranks.",
                                 "Palette: team-colour concrete, gold caps, cream/quartz plinth.   No direct MCC reference (our own); echoes the Champs gold pedestals. Ranks 6, 8, 9, 10 sit at 51-63 deg off the door axis."])):
            imgs = []
            for n in (8, 10):
                im = interior_render("A", opt, n, (11, -10.0, 5.5), pos=(-9, -10.0, 17.0), placement=False, indiv=False, size=(900, 560), vfov=58, cut=True)
                imgs.append(banner(im, f"{n} teams   (cutaway: roof + front wall removed, camera 9 blocks outside the door, 17 up)", None, h=34))
            W = imgs[0].size[0] * 2
            sheet = Image.new("RGB", (W, imgs[0].size[1] + 40), (22, 26, 38))
            sheet.paste(imgs[0], (0, 40)); sheet.paste(imgs[1], (imgs[0].size[0], 40))
            ImageDraw.Draw(sheet).text((14, 20), ttl, font=font(21), fill=(255, 215, 80), anchor="lm")
            sheet = caption(sheet, note)
            sheet.save(os.path.join(OUT, f"04_teams_{opt}.png"))


if __name__ == "__main__":
    main()
