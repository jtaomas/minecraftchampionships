"""Renders for v2. Run: python v2_render.py [eyes|top|close|hub|free|switch]"""
import sys, os, math
from v2_scenes import *
from PIL import Image, ImageDraw

OUT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
BGC = (22, 26, 38)
GOLD = (255, 215, 60)
WHITE = (255, 255, 255)
TXT = {"red": (255, 95, 95), "orange": (255, 170, 20), "yellow": (255, 240, 90), "lime": (110, 255, 110), "green": (70, 205, 70),
       "cyan": (50, 210, 210), "light_blue": (120, 240, 255), "blue": (130, 150, 255), "purple": (215, 120, 255), "pink": (255, 130, 230)}
ORD = {1: "1st", 2: "2nd", 3: "3rd"}


def ordn(r):
    return ORD.get(r, f"{r}th")


def title(img, t, sub=None, h=58):
    W_, H_ = img.size
    out = Image.new("RGB", (W_, H_ + h), BGC)
    out.paste(img, (0, h))
    d = ImageDraw.Draw(out)
    d.text((14, h * 0.36 if sub else h / 2), t, font=font(22), fill=(255, 215, 80), anchor="lm")
    if sub:
        d.text((14, h * 0.8), sub, font=font(14, False), fill=(190, 200, 220), anchor="lm")
    return out


def eye_cam(pos, look, size=(1100, 620), vfov=70):
    return Cam(gp(*pos), gp(*look), vfov=vfov, size=size)


# ------------------------------------------------------------------ overlays
def over_players(img, dep, cam, sc=1.0):
    sl = riser_slots()
    cpos = cam.pos
    def foot(s):
        x, z = polar(s["r"], s["a"])
        return (x, 70 + s["top"] + 1, z)
    order = sorted(sl, key=lambda s: -np.linalg.norm(np.array(gp(*foot(s))) - cpos))
    for s in order:
        _, name, coins, dye = PLAYERS[s["rank"] - 1]
        img = statue(img, dep, cam, gp(*foot(s)), SKINS[s["rank"] % 5], DYE_RGB[dye], hair=HAIRS[(s["rank"] * 3) % 5], crown=s["rank"] <= 3)
    for s in order:
        _, name, coins, dye = PLAYERS[s["rank"] - 1]
        f = foot(s)
        k = (3.0 if s["rank"] == 1 else 2.5 if s["rank"] <= 3 else 2.0) * sc
        img = text_label(img, dep, cam, gp(f[0], f[1] + 1.95, f[2]), [(ordn(s["rank"]), GOLD), [(f"{coins} ", WHITE), ("●", GOLD)], (name, TXT[dye])], scale=k)
    yx, yy, yz = your_pos()
    img = statue(img, dep, cam, gp(yx, yy, yz), SKINS[0], DYE_RGB["lime"], hair=HAIRS[2])
    img = text_label(img, dep, cam, gp(yx, yy + 1.95, yz), [("YOUR PLACEMENT", (255, 230, 120)), [("14.  1406 ", WHITE), ("●", GOLD)], ("You", TXT["lime"])], scale=2.2 * sc)
    return img


def over_teams_board(img, dep, cam, teams, sc=1.0):
    n = len(teams)
    cmax = max(t[2] for t in teams)
    for rank, (dye, name, coins) in enumerate(teams, 1):
        a = slot_angle(rank, n)
        x, z = polar(32.8, a)
        h = pillar_h(coins, cmax)
        img = text_label(img, dep, cam, gp(x, 71 + h + (3.0 if rank == 1 else 1.4), z),
                         [(ordn(rank), GOLD), [(f"{coins} ", WHITE), ("●", GOLD)], (name, TXT[dye])], scale=(3.2 if rank == 1 else 2.6) * sc)
    return img


def over_teams_select(img, dep, cam, n=8, sc=1.0):
    for i in range(n):
        a = -49.5 + i * 11
        x, z = polar(29.5, a)
        dye = DYES[i]
        img = text_label(img, dep, cam, gp(x, 77.6, z), [(NAMES[dye], TXT[dye]), ("STEP TO JOIN", (255, 240, 120)), ("0 / 4 players", (190, 190, 190))], scale=2.4 * sc)
    return img


def eye(state, pos, look, n=8, left=True, size=(1100, 620), sc=1.45, vfov=70):
    g = plaza_scene(state, n, left)
    cam = eye_cam(pos, look, size, vfov)
    img, dep = render(g, cam, maxd=300)
    if left:
        img = over_players(img, dep, cam, sc)
    if state == "select":
        img = over_teams_select(img, dep, cam, n, sc)
    else:
        img = over_teams_board(img, dep, cam, TEAMS8 if n == 8 else TEAMS10[:n], sc)
    return img


def run_eyes():
    spawn = (0.5, 72.62, 108.5)
    a = eye("select", spawn, (-30, 76, 80.5))
    title(a, "LEFT WING from the spawn: Player Rankings riser (replaces the old wall)", "eye level at the spawn (0, 71, 108) looking west-north-west; riser sits on the brick field inside the hedge ring, sign on the hedge line").save(os.path.join(OUT, "04_eye_spawn_left_players.png"))
    b = eye("select", spawn, (30, 78, 82))
    title(b, "RIGHT WING, state 1 - before the tournament: team selection (as today)", "same eye position, looking east-north-east; pads + booths unchanged, new TEAMS sign above").save(os.path.join(OUT, "05_eye_spawn_right_select.png"))
    c = eye("board", spawn, (30, 78, 82))
    title(c, "RIGHT WING, state 2 - tournament running: team leaderboard (8 teams)", "tallest = leading team on the left (north), shortest on the right (south); label = rank, coins, team").save(os.path.join(OUT, "06_eye_spawn_right_leaderboard.png"))
    d = eye("board", (0.5, 72.62, 124.5), (0, 82, 60), size=(1280, 620))
    title(d, "BOTH WINGS from the rainbow road (leaderboard state)", "rainbow road at z=124 looking north to the Decision Dome; players riser on the left, team columns on the right").save(os.path.join(OUT, "03_eye_rainbow_road_both.png"))


def run_close():
    imgs = []
    for n in (8, 10):
        g = plaza_scene("board", n, True)
        cam = eye_cam((-9.5, 72.62, 80.5), (30, 80, 80.5), size=(1200, 560), vfov=64)
        img, dep = render(g, cam, maxd=300)
        img = over_teams_board(img, dep, cam, TEAMS8 if n == 8 else TEAMS10[:n], 1.0)
        imgs.append(title(img, f"TEAM LEADERBOARD - {n} teams", "viewer at (-9, 71, 80) facing east; slot angles centred on the arc; column height = 3 + round(12 * coins / leader's coins)", h=54))
    sheet = Image.new("RGB", (1200, imgs[0].size[1] * 2), BGC)
    sheet.paste(imgs[0], (0, 0))
    sheet.paste(imgs[1], (0, imgs[0].size[1]))
    sheet.save(os.path.join(OUT, "07_team_leaderboard_closeup_8_and_10.png"))
    g = plaza_scene("select", 8, True)
    cam = eye_cam((-9.5, 72.62, 80.5), (-30, 77, 80.5), size=(1200, 560), vfov=64)
    img, dep = render(g, cam, maxd=300)
    img = over_players(img, dep, cam, 0.7)
    title(img, "PLAYER RANKINGS close-up", "viewer at (-9, 71, 80) facing west: 1st-3rd plinths (+5/+4/+3), 4th-7th (+2), 8th-10th (+1), Your Placement pillar at the south end", h=54).save(os.path.join(OUT, "08_player_riser_closeup.png"))


def run_top():
    panels = []
    for state in ("select", "board"):
        g = plaza_scene(state, 8, True)
        cam = Cam((0.5, -80.5, 120), (0.5, -80.5, 0), size=(960, 900), ortho=92, up=(0, 1, 0))
        img, dep = render(g, cam, maxd=400)
        d = ImageDraw.Draw(img, "RGBA")
        def P(x, z):
            return cam.project(gp(x, 70, z))[0][:2]
        d.text(P(-24, 58), "PLAYER RANKINGS", font=font(16), fill=(255, 255, 255), anchor="mm")
        d.text(P(34, 54), "TEAMS" if state == "board" else "TEAM SELECT", font=font(20), fill=(255, 255, 255), anchor="mm")
        for s in riser_slots():
            x, z = polar(s["r"], s["a"])
            p = P(x, z)
            d.ellipse([p[0] - 9, p[1] - 9, p[0] + 9, p[1] + 9], fill=(20, 20, 30, 210), outline=(255, 255, 255))
            d.text(p, str(s["rank"]), font=font(12), fill=(255, 255, 255), anchor="mm")
        x, z = your_pos()[0], your_pos()[2]
        p = P(x, z)
        d.text((p[0], p[1] + 22), "YOU", font=font(14), fill=(255, 230, 120), anchor="mm")
        if state == "board":
            for r in range(1, 9):
                x, z = polar(32.8, slot_angle(r, 8))
                p = P(x, z)
                d.ellipse([p[0] - 9, p[1] - 9, p[0] + 9, p[1] + 9], fill=(20, 20, 30, 210), outline=(255, 255, 255))
                d.text(p, str(r), font=font(12), fill=(255, 255, 255), anchor="mm")
        d.text(P(0, 80), "emblem ring\n(unchanged)", font=font(16), fill=(255, 255, 255), anchor="mm")
        d.text(P(0, 110), "spawn", font=font(14), fill=(255, 255, 255), anchor="mm")
        d.text((10, 10), "N ^", font=font(16), fill=(255, 255, 255))
        panels.append(title(img, "PLAZA TOP-DOWN - before the tournament" if state == "select" else "PLAZA TOP-DOWN - tournament running (8 teams)", None, h=40))
    sheet = Image.new("RGB", (1940, panels[0].size[1] + 70), BGC)
    sheet.paste(panels[0], (10, 70))
    sheet.paste(panels[1], (980, 70))
    d = ImageDraw.Draw(sheet)
    d.text((14, 24), "PLAZA TOP-DOWN, both wings, both states (north up, 10 px = about 1 block)", font=font(24), fill=(255, 215, 80), anchor="lm")
    d.text((14, 54), "Ring, emblem, hedge, lamps and runners unchanged. Left (west): riser on arcs r 21-33 around the west spoke. Right (east): the 10 booth slots at r 32.8 become columns.", font=font(14, False), fill=(190, 200, 220), anchor="lm")
    sheet.save(os.path.join(OUT, "02_plaza_topdown_both_wings.png"))


if __name__ == "__main__":
    w = sys.argv[1:] or ["eyes", "close", "top"]
    if "eyes" in w: run_eyes()
    if "close" in w: run_close()
    if "top" in w: run_top()
