"""2D diagrams: site plan, floor plan with sightlines, top-down team option plans."""
import os, math
import numpy as np
from PIL import Image, ImageDraw
from scenes import *
from make_renders import build, OUT, TXT, caption, banner
from engine import font

BG = (22, 26, 38)
FOVH = 2 * math.degrees(math.atan(math.tan(math.radians(35)) * 16 / 9))   # horizontal FOV of MC FOV 70 at 16:9
HALF = FOVH / 2


def rgb(d):
    return DYE_RGB[d]


# =============================================================== SITE PLAN
PX, PZ, PR = 0, 80, 40


def polar_gap(a):
    for c, w in ((270, 34), (90, 7), (0, 6), (180, 6), (45, 5), (135, 5)):
        if abs(((a - c) % 360 + 540) % 360 - 180) < w:
            return True
    return False


def site_plan():
    S = 8.0
    x0, x1, z0, z1 = -64, 64, 26, 152
    W, H = int((x1 - x0) * S), int((z1 - z0) * S)
    img = Image.new("RGB", (W, H), (150, 190, 120))
    d = ImageDraw.Draw(img, "RGBA")

    def X(x): return (x - x0) * S
    def Z(z): return (z - z0) * S
    def rect(xa, za, xb, zb, fill, outline=None, w=1): d.rectangle([X(xa), Z(za), X(xb), Z(zb)], fill=fill, outline=outline, width=w)
    def circ(cx, cz, r, fill, outline=None, w=1): d.ellipse([X(cx - r), Z(cz - r), X(cx + r), Z(cz + r)], fill=fill, outline=outline, width=w)

    # approach + gate
    rect(-31, 26, 31, 41, (196, 192, 184))
    rect(-2.5, 26, 2.5, 45, (170, 50, 45))
    for s in (-1, 1):
        rect(s * 25 - 2.5, 30.5, s * 25 + 2.5, 35.5, (90, 90, 100), (40, 40, 50))
    rect(-22, 33, 22, 38, (225, 222, 214), (120, 120, 120))
    # plaza
    circ(PX, PZ, 40.5, (214, 190, 160))
    circ(PX, PZ, 34.5, (240, 200, 70)); circ(PX, PZ, 33.5, (192, 120, 90))
    circ(PX, PZ, 16.5, (40, 40, 48)); circ(PX, PZ, 15, (240, 200, 70)); circ(PX, PZ, 14, (60, 70, 160))
    d.rectangle([X(-13.5), Z(PZ - 13.5), X(13.5), Z(PZ + 13.5)], outline=(240, 200, 70), width=2)
    # hedge ring with openings
    for a in range(0, 360):
        if polar_gap(a):
            continue
        a0, a1 = math.radians(a), math.radians(a + 1.2)
        pts = [(PX + math.cos(a0) * 37.4, PZ + math.sin(a0) * 37.4), (PX + math.cos(a0) * 40, PZ + math.sin(a0) * 40),
               (PX + math.cos(a1) * 40, PZ + math.sin(a1) * 40), (PX + math.cos(a1) * 37.4, PZ + math.sin(a1) * 37.4)]
        d.polygon([(X(p[0]), Z(p[1])) for p in pts], fill=(60, 120, 50))
    # paths out of the plaza
    for pts in (((-40, 80), (-58, 74), (-70, 60)), ((40, 80), (56, 76), (70, 62)), ((-28, 109), (-44, 118), (-58, 112)),
                ((28, 109), (44, 122), (66, 128)), ((0, 121), (0, 132), (2, 148))):
        d.line([(X(p[0]), Z(p[1])) for p in pts], fill=(190, 170, 130), width=int(3 * S))
    # rainbow road + arch marker
    for i, dye in enumerate(DYES):
        d.line([(X(-5 + i * 1.0), Z(121)), (X(-5 + i * 1.0 + 0.0), Z(147))], fill=rgb(dye), width=int(1 * S))
    d.rectangle([X(-24), Z(139), X(24), Z(141.5)], fill=(255, 255, 255, 140))
    d.text((X(0), Z(143.5)), "RAINBOW ARCH (0,140)", font=font(13), fill=(255, 255, 255), anchor="mm")
    # mascot
    rect(-55, 95, -45, 105, (180, 180, 190), (80, 80, 90))
    d.text((X(-50), Z(100)), "mascot", font=font(11), fill=(40, 40, 50), anchor="mm")
    # guide runners
    rect(-0.5, 95, 0.5, 107, (240, 200, 70))
    rect(-29, 79.5, -17, 80.5, (240, 200, 70))
    rect(17, 79.5, 26, 80.5, (240, 200, 70))
    # planters
    for k in range(8):
        if k in (5, 6):
            continue
        a = math.radians(k * 45 + 22.5)
        cx, cz = PX + 0.5 + math.cos(a) * 25.5, PZ + 0.5 + math.sin(a) * 25.5
        rect(cx - 1.5, cz - 1.5, cx + 1.5, cz + 1.5, (110, 150, 80), (60, 90, 40))
    # lamps
    for k in range(24):
        a = k * 15 + 7.5
        if polar_gap(a) or polar_gap(a + 4) or polar_gap(a - 4):
            continue
        cx, cz = PX + 0.5 + math.cos(math.radians(a)) * 36, PZ + 0.5 + math.sin(math.radians(a)) * 36
        circ(cx, cz, 0.7, (255, 235, 150), (120, 100, 30))
    # team pads + booths
    for i in range(10):
        a = math.radians(-49.5 + i * 11.0)
        cx, cz = PX + 0.5 + math.cos(a) * 29.5, PZ + 0.5 + math.sin(a) * 29.5
        rect(cx - 1.5, cz - 1.5, cx + 1.5, cz + 1.5, rgb(DYES[i]), (30, 30, 30))
        bx, bz = PX + 0.5 + math.cos(a) * 32.8, PZ + 0.5 + math.sin(a) * 32.8
        rect(bx - 1.5, bz - 1.5, bx + 1.5, bz + 1.5, tuple(int(c * 0.7) for c in rgb(DYES[i])))
    # existing leaderboard wall (REMOVED)
    rect(-34, 69, -31, 91, (200, 60, 60, 190), (140, 20, 20), 2)
    for k in range(-34, -30):
        d.line([(X(k), Z(69)), (X(k + 3), Z(91))], fill=(255, 255, 255, 120), width=1)
    # NEW footprint x -37..-20 (blocks) => continuous x -37..-19, z 62..99
    rect(-37, 62, -19, 99, (30, 160, 170, 215), (255, 215, 80), 3)
    rect(-19, 78, -17, 83, (170, 50, 45, 230), (255, 215, 80), 2)      # forecourt carpet
    d.text((X(-28), Z(80.5)), "HALL OF FAME", font=font(19), fill=(255, 255, 255), anchor="mm")
    d.text((X(-28), Z(84)), "37 x 18", font=font(15), fill=(255, 255, 255), anchor="mm")
    # spawn
    circ(0, 108, 1.2, (255, 255, 255), (0, 0, 0), 2)
    d.line([(X(0), Z(108)), (X(0), Z(97))], fill=(255, 255, 255), width=4)
    d.polygon([(X(-1.6), Z(98.6)), (X(1.6), Z(98.6)), (X(0), Z(95.5))], fill=(255, 255, 255))
    d.text((X(1.8), Z(109.5)), "SPAWN (0,108) facing north", font=font(13), fill=(0, 0, 0))
    # sight line spawn -> hall door
    d.line([(X(0), Z(108)), (X(-18), Z(80.5))], fill=(255, 255, 255, 200), width=2)
    # labels
    d.text((X(0), Z(PZ)), "PLAZA\nr = 40", font=font(18), fill=(255, 255, 255), anchor="mm")
    d.text((X(0), Z(30)), "to Decision Dome (0,-62)  ^  north", font=font(14), fill=(40, 40, 40), anchor="mm")
    d.text((X(35), Z(PZ - 36)), "team booths (east)", font=font(13), fill=(40, 40, 40), anchor="mm")
    d.text((X(-60), Z(60)), "west path to aquarium\n(blocked by the hall: re-route)", font=font(12), fill=(40, 40, 40))
    # scale bar
    d.rectangle([X(40), Z(146), X(60), Z(147)], fill=(0, 0, 0))
    d.text((X(50), Z(144.5)), "20 blocks", font=font(12), fill=(0, 0, 0), anchor="mm")
    # compass
    d.text((X(-62), Z(29)), "N ^", font=font(18), fill=(0, 0, 0))

    # ---------------- zoom panel
    S2 = 17.0
    a0, a1, b0, b1 = -48, -8, 54, 108
    W2, H2 = int((a1 - a0) * S2), int((b1 - b0) * S2)
    z_img = Image.new("RGB", (W2, H2), (150, 190, 120))
    e = ImageDraw.Draw(z_img, "RGBA")

    def X2(x): return (x - a0) * S2
    def Z2(z): return (z - b0) * S2
    # plaza floor inside r 40.5
    for gx in range(a0, a1):
        for gz in range(b0, b1):
            r = math.hypot(gx + 0.5 - 0.5, gz + 0.5 - 80.5)
            if r <= 40.5:
                col = (214, 190, 160)
                if r > 37.4 and not polar_gap(math.degrees(math.atan2(gz - 80, gx)) % 360):
                    col = (60, 120, 50)
                elif 33.5 < r <= 34.5:
                    col = (240, 200, 70)
                elif r <= 16.5:
                    col = (40, 40, 48) if r > 15 else (60, 70, 160)
                else:
                    col = [(192, 120, 90), (205, 150, 110), (180, 110, 90)][(gx * 3 + gz * 5) % 3]
                e.rectangle([X2(gx), Z2(gz), X2(gx + 1), Z2(gz + 1)], fill=col)
    for gx in range(a0, a1 + 1):
        e.line([(X2(gx), 0), (X2(gx), H2)], fill=(0, 0, 0, 28))
    for gz in range(b0, b1 + 1):
        e.line([(0, Z2(gz)), (W2, Z2(gz))], fill=(0, 0, 0, 28))
    # existing (removed)
    e.rectangle([X2(-34), Z2(69), X2(-31), Z2(92)], fill=(210, 60, 60, 120), outline=(140, 20, 20), width=2)
    e.text((X2(-47.5), Z2(60.5)), "old leaderboard wall\nx -34..-31, z 69..91\n(REMOVED)", font=font(12), fill=(140, 20, 20))
    e.line([(X2(-43.5), Z2(63)), (X2(-33), Z2(72))], fill=(140, 20, 20), width=2)
    for k in (3, 4):
        a = math.radians(k * 45 + 22.5)
        cx, cz = 0.5 + math.cos(a) * 25.5, 80.5 + math.sin(a) * 25.5
        e.rectangle([X2(cx - 1.5), Z2(cz - 1.5), X2(cx + 1.5), Z2(cz + 1.5)], fill=(210, 60, 60, 150), outline=(140, 20, 20), width=2)
    e.text((X2(-24), Z2(66.5)), "planter (removed)", font=font(11), fill=(140, 20, 20), anchor="mm")
    e.text((X2(-24), Z2(94.3)), "planter (removed)", font=font(11), fill=(140, 20, 20), anchor="mm")
    # footprint
    e.rectangle([X2(-37), Z2(62), X2(-19), Z2(99)], fill=(30, 160, 170, 140), outline=(255, 215, 80), width=4)
    # wings
    e.rectangle([X2(-37), Z2(84.5), X2(-20), Z2(98)], outline=(255, 255, 255, 200), width=2)
    e.rectangle([X2(-37), Z2(63), X2(-20), Z2(76.5)], outline=(255, 255, 255, 200), width=2)
    e.text((X2(-28.5), Z2(91)), "LEFT WING\nPLAYERS (10)", font=font(14), fill=(255, 255, 255), anchor="mm")
    e.text((X2(-28.5), Z2(70)), "RIGHT WING\nTEAMS (1-10)", font=font(14), fill=(255, 255, 255), anchor="mm")
    e.text((X2(-28.5), Z2(80.5)), "AISLE + rainbow strip", font=font(12), fill=(255, 255, 255), anchor="mm")
    # door + forecourt
    e.rectangle([X2(-19.4), Z2(78), X2(-17), Z2(83)], fill=(170, 50, 45, 235), outline=(255, 215, 80), width=2)
    e.text((X2(-17.4), Z2(75.4)), "door 5 wide, z 78..82\nforecourt carpet", font=font(11), fill=(255, 255, 255), anchor="rm")
    e.rectangle([X2(-19), Z2(79.5), X2(-17), Z2(80.5)], fill=(240, 200, 70))
    # bypass openings
    for zc, txt in ((57.5, "NEW hedge opening at 214 deg (z~58)\nwest path re-rooted here"), (103.5, "existing SW opening (135 deg)\n= bypass to the west")):
        xo = -37 if zc < 80 else -31
        e.rectangle([X2(xo), Z2(zc - 2), X2(xo + 7), Z2(zc + 2)], outline=(255, 255, 255, 220), width=2)
        e.text((X2(xo + 8), Z2(zc)), txt, font=font(11), fill=(255, 255, 255), anchor="lm")
    # dimension lines
    def dl(p0, p1, t, off=(0, 0)):
        e.line([p0, p1], fill=(255, 255, 255), width=2)
        e.text(((p0[0] + p1[0]) / 2 + off[0], (p0[1] + p1[1]) / 2 + off[1]), t, font=font(13), fill=(255, 255, 255), anchor="mm")
    dl((X2(-38.4), Z2(62)), (X2(-38.4), Z2(99)), "37 (z 62..98)", (-0, 0))
    dl((X2(-37), Z2(101.4)), (X2(-19), Z2(101.4)), "18 deep (x -37..-20)", (0, 12))
    e.text((X2(-42.5), Z2(80.5)), "WEST\nhedge", font=font(11), fill=(255, 255, 255), anchor="mm")
    e.text((X2(-14.5), Z2(80.5)), "ring r16.5\nemblem", font=font(11), fill=(255, 255, 255), anchor="mm")
    e.text((X2(-10), Z2(56)), "x = -10", font=font(11), fill=(0, 0, 0))

    # ---------------- assemble
    total_w = W + W2 + 30
    sheet = Image.new("RGB", (total_w, H + 150), BG)
    sheet.paste(img, (0, 90))
    sheet.paste(z_img, (W + 30, 90))
    sd = ImageDraw.Draw(sheet)
    sd.text((14, 24), "SITE PLAN - Hall of Fame replaces the west leaderboard wall (top-down, north up)", font=font(24), fill=(255, 215, 80), anchor="lm")
    sd.text((14, 60), "Left: whole plaza (8 px = 1 block). Right: zoom on the hall footprint (17 px = 1 block). Coordinates are world x/z; floor level y=70.", font=font(15, False), fill=(190, 200, 220), anchor="lm")
    ly = H + 100
    items = [((30, 160, 170), "NEW Hall of Fame footprint x -37..-20, z 62..98 (37 x 18)"), ((210, 60, 60), "REMOVED: leaderboard wall, crest, light bar, 2 planters, 4 lamp posts, 1 hedge arc"),
             ((170, 50, 45), "forecourt carpet + door, axis z=80 = existing gold runner"), ((255, 255, 255), "white line: sight line spawn -> door")]
    lx = 14
    for c, t in items:
        sd.rectangle([lx, ly, lx + 22, ly + 16], fill=c)
        sd.text((lx + 30, ly + 8), t, font=font(14, False), fill=(235, 238, 245), anchor="lm")
        lx += 30 + sd.textlength(t, font=font(14, False)) + 34
        if lx > total_w - 500:
            lx = 14
            ly += 26
    sheet.save(os.path.join(OUT, "01_site_plan.png"))


# =============================================================== FLOOR PLAN
def floor_plan():
    S = 30.0
    Wb, Hb = 37 * S, 18 * S
    mx, top = 90, 150
    W = int(Wb + 2 * mx)
    H = int(Hb + top + 330)
    img = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(img, "RGBA")
    cx = W / 2
    y0 = top + Hb

    def sx(v): return cx - (v - 0.5) * S
    def sy(u): return y0 - u * S
    def box(u0, u1, v0, v1, fill, outline=None, w=1):
        d.rectangle([sx(v1 + 1), sy(u1 + 1), sx(v0), sy(u0)], fill=fill, outline=outline, width=w)

    # floor
    box(0, 17, -18, 18, (60, 64, 76))
    for u in range(0, 18):
        for v in range(-18, 19):
            if (u + v) % 2 == 0:
                box(u, u, v, v, (66, 70, 82))
    for u in range(1, 14):
        for v in (-1, 0, 1):
            box(u, u, v, v, rgb(DYES[(u - 1) * 10 // 13]))
    # sightline cone (visible region), drawn before furniture so it tints the floor
    door = (0.5, 0.5)
    cone = Image.new("RGBA", img.size, (0, 0, 0, 0))
    cd = ImageDraw.Draw(cone)
    L = 60
    pts = [(sx(door[1]), sy(door[0]))]
    for ang in np.linspace(-HALF, HALF, 40):
        a = math.radians(ang)
        du, dv = math.cos(a), -math.sin(a)  # +ang -> screen right = -v
        pts.append((sx(door[1] + dv * L), sy(door[0] + du * L)))
    cd.polygon(pts, fill=(255, 235, 120, 55))
    clip = Image.new("L", img.size, 0)
    ImageDraw.Draw(clip).rectangle([sx(19), sy(18), sx(-18), sy(0)], fill=255)
    cone.putalpha(Image.fromarray(np.minimum(np.array(cone.split()[3]), np.array(clip))))
    img.paste(cone, (0, 0), cone)
    d = ImageDraw.Draw(img, "RGBA")
    # walls
    d.rectangle([sx(19), sy(18), sx(-18), sy(0)], outline=(240, 240, 240), width=6)
    # door gap
    d.rectangle([sx(3), sy(0) - 5, sx(-2), sy(0) + 5], fill=(232, 100, 0))
    d.text((cx, sy(0) + 22), "DOOR 5 wide (world z 78..82), faces EAST toward the plaza", font=font(15), fill=(255, 190, 80), anchor="mm")
    # left wing: players
    for (rank, vc, uc, top_h), (u0, u1, v0, v1) in zip(
            [s for s in ind_slots() if s[0] <= 3], [(13, 16, 4, 7), (13, 16, 8, 11), (13, 16, 12, 15)]):
        box(u0, u1, v0, v1, (226, 214, 172), (240, 200, 70), 2)
        d.text((sx((v0 + v1 + 1) / 2 + 0.0 + 0.0 - 0.0) , sy(u1 + 1) + 14), f"+{top_h - 1}", font=font(13), fill=(90, 60, 10), anchor="mm")
    box(10, 12, 5, 12, (236, 230, 222), (240, 200, 70), 2)
    d.text((sx(14.6), sy(11)), "+2 tier", font=font(12), fill=(90, 60, 10), anchor="mm")
    box(7, 9, 4, 9, (236, 230, 222), (200, 200, 200), 2)
    d.text((sx(11.8), sy(8.5)), "+1 tier", font=font(12), fill=(220, 220, 230), anchor="mm")
    # right wing: teams (T1 geometry, hollow)
    for (rank, vc, uc, top_h), (u0, u1, v0, v1) in zip(
            [s for s in ind_slots(True) if s[0] <= 3], [(13, 16, -7, -4), (13, 16, -11, -8), (13, 16, -15, -12)]):
        box(u0, u1, v0, v1, (226, 214, 172, 120), (240, 200, 70), 2)
    box(10, 12, -12, -5, (236, 230, 222, 110), (240, 200, 70), 2)
    box(7, 9, -9, -4, (236, 230, 222, 110), (200, 200, 200), 2)
    # statues / slots with angle colouring
    def ang(u, v): return abs(math.degrees(math.atan2(v - 0.5, u - 0.5)))
    def col(a): return (90, 220, 110) if a <= 46 else (255, 190, 60) if a <= HALF else (255, 90, 90)
    for rank, vc, uc, top_h in ind_slots():
        a = ang(uc, vc)
        x, y = sx(vc), sy(uc)
        d.ellipse([x - 13, y - 13, x + 13, y + 13], fill=(30, 30, 40), outline=col(a), width=4)
        d.text((x, y), str(rank), font=font(15), fill=(255, 255, 255), anchor="mm")
    for rank, vc, uc, top_h in ind_slots(True):
        a = ang(uc, vc)
        x, y = sx(vc), sy(uc)
        d.ellipse([x - 13, y - 13, x + 13, y + 13], fill=(30, 30, 40), outline=col(a), width=4)
        d.text((x, y), str(rank), font=font(15), fill=(255, 255, 255), anchor="mm")
    # your placement
    x, y = sx(0.5), sy(15.5)
    d.rectangle([x - 15, y - 15, x + 15, y + 15], fill=(245, 180, 20), outline=(255, 255, 255), width=2)
    d.text((x, y), "YOU", font=font(12), fill=(40, 30, 0), anchor="mm")
    d.text((x + 95, y), "Your Placement pillar (u 15, z 80)", font=font(12), fill=(255, 230, 120), anchor="mm")
    # sightline edges + axis
    for sgn in (-1, 1):
        a = math.radians(sgn * HALF)
        d.line([(sx(0.5), sy(0.5)), (sx(0.5 - math.sin(a) * 30), sy(0.5 + math.cos(a) * 30))], fill=(255, 235, 120, 230), width=2)
    d.line([(sx(0.5), sy(0.5)), (sx(0.5), sy(17))], fill=(255, 255, 255, 120), width=1)
    d.ellipse([sx(0.5) - 6, sy(0.5) - 6, sx(0.5) + 6, sy(0.5) + 6], fill=(255, 255, 255))
    d.text((sx(0.5) + 14, sy(0.5) - 2), "eye at the doorway", font=font(12), fill=(255, 255, 255), anchor="lm")
    # wing labels
    d.text((sx(11), sy(1.7)), "LEFT WING - INDIVIDUAL TOP 10", font=font(17), fill=(255, 215, 80), anchor="mm")
    d.text((sx(-10), sy(1.7)), "RIGHT WING - TEAM STANDINGS (1..10)", font=font(17), fill=(255, 215, 80), anchor="mm")
    d.text((sx(0.5), sy(16.8)), "AISLE", font=font(13), fill=(220, 220, 230), anchor="mm")
    # dimension lines
    def dl(p0, p1, t, off=(0, 0), sz=14):
        d.line([p0, p1], fill=(255, 255, 255), width=2)
        for q in (p0, p1):
            d.line([(q[0] - (4 if p0[1] == p1[1] else 0), q[1] - (4 if p0[0] == p1[0] else 0)), (q[0] + (4 if p0[1] == p1[1] else 0), q[1] + (4 if p0[0] == p1[0] else 0))], fill=(255, 255, 255), width=2)
        mxp, myp = (p0[0] + p1[0]) / 2 + off[0], (p0[1] + p1[1]) / 2 + off[1]
        tw = d.textlength(t, font=font(sz))
        d.rectangle([mxp - tw / 2 - 4, myp - 10, mxp + tw / 2 + 4, myp + 10], fill=BG)
        d.text((mxp, myp), t, font=font(sz), fill=(255, 255, 255), anchor="mm")
    dl((sx(18), top - 26), (sx(-17), top - 26), "37 blocks outer / 35 inner   (world z 62..98)")
    dl((sx(18), top - 6), (sx(4), top - 6), "left wing 14", (0, 0), 13)
    dl((sx(3), top - 6), (sx(-3), top - 6), "aisle 7", (0, 0), 13)
    dl((sx(-4), top - 6), (sx(-17), top - 6), "right wing 14", (0, 0), 13)
    dl((sx(19.2), sy(0)), (sx(19.2), sy(18)), "18 deep", (28, 0))
    # tick labels for world z / x
    for v in (-18, -10, 0, 10, 18):
        d.text((sx(v + 0.5), y0 + 46), f"z={80 + v}", font=font(12, False), fill=(170, 180, 200), anchor="mm")
    # legend + sightline table
    ty = y0 + 74
    d.text((24, ty), "SIGHTLINES FROM THE DOORWAY (Minecraft FOV 70 = %.0f deg horizontal at 16:9, so +/-%.0f deg around the door axis)" % (FOVH, HALF), font=font(16), fill=(255, 215, 80))
    ly = ty + 30
    for c, t in (((90, 220, 110), "within 46 deg: readable the moment you step in"), ((255, 190, 60), "46-51 deg: at the edge of the screen"), ((255, 90, 90), "beyond 51 deg: needs a head turn")):
        d.ellipse([24, ly, 40, ly + 16], outline=c, width=4)
        d.text((48, ly + 8), t, font=font(14, False), fill=(235, 238, 245), anchor="lm")
        ly += 24
    ind_ang = [(r, ang(uc, vc)) for r, vc, uc, t in ind_slots()]
    worst = max(a for r, a in ind_ang)
    lines = [
        "Players wing: all 10 statues sit inside the cone (worst: rank %d at %.0f deg). Staggered tiers (back +5/+4/+3, middle +2, front +1) mean nobody hides anyone." % (max(ind_ang, key=lambda t: t[1])[0], worst),
        "Team wing, option 1 (mirror): same slots, same angles - all readable.    Option 2 (board on the back wall, u=16): board spans 20-41 deg - readable, ~16% foreshortened.",
        "Option 3 (pillars, two staggered rows): ranks 8/9/10 at 58/53/63 deg and rank 6 at 51 deg - need a head turn.   Wing floor is flush with the aisle (no steps from the door).",
        "Rules of thumb used: spacing 2 blocks between statue centres; 2-block-wide tiles; label scale 1.1 (ranks 4-10), 1.4 (2nd-3rd), 1.7 (1st); statue eye distance 8-15 blocks.",
    ]
    ly += 6
    for t in lines:
        d.text((24, ly), t, font=font(14, False), fill=(235, 238, 245))
        ly += 24
    d.text((24, 24), "INTERIOR FLOOR PLAN - door in the middle, players left, teams right (you enter from the bottom)", font=font(23), fill=(255, 215, 80))
    d.text((24, 60), "Grid: 1 block = 30 px.  u = depth from the front wall (world x = -20 - u), v = sideways (world z = 80 + v; +v is LEFT when you enter = south).", font=font(14, False), fill=(190, 200, 220))
    d.text((24, 82), "Circles = statue / banner slots by rank, ring colour = angle off the door axis. Heights above floor: +5/+4/+3 back, +2 middle, +1 front. Tint = default FOV.", font=font(14, False), fill=(190, 200, 220))
    img.save(os.path.join(OUT, "03_interior_floor_plan.png"))


# =============================================================== TEAM TOP-DOWN PLANS
def teams_topdown():
    panels = []
    for opt in ("T1", "T2", "T3"):
        for n in (8, 10):
            g, teams = build("A", opt, n, cut=True)
            cam = Cam((9.0, -9.5, 80), (9.0, -9.5, 0), size=(520, 520), ortho=24)
            im, dep = render(g, cam)
            dr = ImageDraw.Draw(im, "RGBA")
            def P(u, v): return cam.project((u, v, 1))[0][:2]
            if opt == "T1":
                spots = [(1, 14.5, -6), (2, 14.5, -10), (3, 14.5, -14)] + [(r, 11.5, 1 - vc) for r, vc in ((4, 6), (5, 8), (6, 10), (7, 12))] + [(r, 8.5, 1 - vc) for r, vc in ((8, 5), (9, 7), (10, 9))]
                for r, u, v in spots:
                    if r <= n:
                        x, y = P(u, v)
                        dr.ellipse([x - 12, y - 12, x + 12, y + 12], fill=(20, 20, 30, 200), outline=(255, 255, 255), width=2)
                        dr.text((x, y), str(r), font=font(14), fill=(255, 255, 255), anchor="mm")
            elif opt == "T2":
                x, y = P(16.5, -10.5)
                dr.text((x, y + 20), "BOARD on back wall", font=font(15), fill=(255, 215, 80), anchor="mm")
                x, y = P(9, -11)
                dr.text((x, y), "leader-colour\nfloor emblem", font=font(12), fill=(255, 255, 255), anchor="mm")
            else:
                for p in pillar_geom(teams):
                    x, y = P(p["uc"], p["vc"])
                    dr.ellipse([x - 12, y - 12, x + 12, y + 12], fill=(20, 20, 30, 200), outline=(255, 255, 255), width=2)
                    dr.text((x, y), str(p["rank"]), font=font(14), fill=(255, 255, 255), anchor="mm")
            dr.text((8, 8), f"{opt} - {n} teams", font=font(17), fill=(255, 215, 80))
            x, y = P(0.2, 0)
            dr.text((260, 505), "door side (bottom)   |   aisle at left edge", font=font(11), fill=(255, 255, 255), anchor="mm")
            panels.append(im)
    W = 520 * 2
    H = 520 * 3
    sheet = Image.new("RGB", (W + 20, H + 110), BG)
    for i, im in enumerate(panels):
        r, c = i // 2, i % 2
        sheet.paste(im, (10 + c * 520, 90 + r * 520))
    d = ImageDraw.Draw(sheet)
    d.text((14, 26), "TEAM WING - TOP-DOWN PLANS, all three options at 8 and 10 teams", font=font(23), fill=(255, 215, 80), anchor="lm")
    d.text((14, 62), "Roof removed. Screen up = deeper into the hall, screen left = the aisle (toward the players wing). 24 blocks tall view. Numbers = rank slots.", font=font(14, False), fill=(190, 200, 220), anchor="lm")
    sheet.save(os.path.join(OUT, "04b_teams_topdown_plans.png"))


if __name__ == "__main__":
    import sys
    which = sys.argv[1:] or ["site", "floor", "top"]
    if "site" in which: site_plan()
    if "floor" in which: floor_plan()
    if "top" in which: teams_topdown()
