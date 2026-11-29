"""Renders the three diagrams used by MAP_SPEC.md. Original drawings (no MCC images are used or copied).

Run:  python make_diagrams.py        (needs Pillow only)
Output: spec_template_topdown.png, spec_pad_layout.png, spec_border_timeline.png (next to this script)

All numbers are the spec's nominal values; the chest scatter in the template is illustrative, not real data.
"""
import math
import os
import random

from PIL import Image, ImageDraw, ImageFont

OUT = os.path.dirname(os.path.abspath(__file__))

# ---- spec constants (keep in sync with MAP_SPEC.md) -------------------------------------------------------------
R0, R1, R2, R3 = 128, 84, 52, 26       # square half-widths: start, stage 1, stage 2, Last Stand
PAD_R, PAD_HALF = 40, 2                # pad ring radius, pad half size (5x5)
MOUND_R = 7
NO_CHEST_PAD = 10
N_TEAMS = 10
COLOURS = [(220, 40, 40), (240, 130, 30), (240, 210, 40), (130, 220, 50), (30, 150, 60),
           (30, 190, 190), (90, 170, 255), (50, 70, 220), (150, 70, 200), (240, 100, 190)]

BG = (18, 20, 26)
FG = (225, 228, 235)
DIM = (120, 126, 140)


def font(size, bold=False):
    for name in ("arialbd.ttf" if bold else "arial.ttf", "segoeuib.ttf" if bold else "segoeui.ttf", "DejaVuSans.ttf"):
        try:
            return ImageFont.truetype(name, size)
        except OSError:
            continue
    return ImageFont.load_default()


def dashed_rect(d, box, colour, width=2, dash=10):
    x0, y0, x1, y1 = box
    for (a, b, c, e) in ((x0, y0, x1, y0), (x1, y0, x1, y1), (x1, y1, x0, y1), (x0, y1, x0, y0)):
        length = math.hypot(c - a, e - b)
        n = int(length // dash)
        for i in range(0, n, 2):
            t0, t1 = i / n, min(1.0, (i + 1) / n)
            d.line([(a + (c - a) * t0, b + (e - b) * t0), (a + (c - a) * t1, b + (e - b) * t1)], fill=colour, width=width)


def dashed_circle(d, cx, cy, r, colour, width=2, seg=48):
    for i in range(0, seg, 2):
        a0, a1 = 360 * i / seg, 360 * (i + 1) / seg
        d.arc([cx - r, cy - r, cx + r, cy + r], a0, a1, fill=colour, width=width)


def pad_centres(phase_deg=0.0):
    return [(PAD_R * math.cos(math.radians(phase_deg + 360 * i / N_TEAMS)),
             PAD_R * math.sin(math.radians(phase_deg + 360 * i / N_TEAMS))) for i in range(N_TEAMS)]


def scatter_chests(rng, n, half):
    """Poisson-like scatter: min spacing 6, none within 10 of a pad, none in the mound."""
    pads = pad_centres()
    pts = []
    tries = 0
    while len(pts) < n and tries < 200000:
        tries += 1
        x, z = rng.uniform(-half, half), rng.uniform(-half, half)
        if math.hypot(x, z) < MOUND_R + 4:
            continue
        if any(math.hypot(x - px, z - pz) < NO_CHEST_PAD for px, pz in pads):
            continue
        if any(math.hypot(x - a, z - b) < 6.0 for a, b in pts):
            continue
        pts.append((x, z))
    return pts


# =============================================================================================== 1. template top-down
def template():
    S = 4  # px per block
    W = 2 * R0 * S
    M = 70
    img = Image.new("RGB", (W + 2 * M + 330, W + 2 * M + 30), BG)
    d = ImageDraw.Draw(img)
    cx, cy = M + R0 * S, M + R0 * S

    def P(x, z):
        return cx + x * S, cy + z * S

    # ground tint: start box and the three nested boxes
    d.rectangle([cx - R0 * S, cy - R0 * S, cx + R0 * S, cy + R0 * S], fill=(34, 44, 38))
    d.rectangle([cx - R1 * S, cy - R1 * S, cx + R1 * S, cy + R1 * S], fill=(40, 52, 44))
    d.rectangle([cx - R2 * S, cy - R2 * S, cx + R2 * S, cy + R2 * S], fill=(48, 60, 50))
    d.rectangle([cx - R3 * S, cy - R3 * S, cx + R3 * S, cy + R3 * S], fill=(62, 52, 52))
    # quadrant axes
    for (a, b, c, e) in ((cx, cy - R0 * S, cx, cy + R0 * S), (cx - R0 * S, cy, cx + R0 * S, cy)):
        dashed_rect(d, (a, b, c, e), (70, 76, 92), 1, 8)
    # skirt (24 blocks of scenery outside the border)
    dashed_rect(d, (cx - (R0 + 24) * S, cy - (R0 + 24) * S, cx + (R0 + 24) * S, cy + (R0 + 24) * S), (70, 76, 92), 1, 6)
    # stage borders
    d.rectangle([cx - R0 * S, cy - R0 * S, cx + R0 * S, cy + R0 * S], outline=(230, 70, 70), width=4)
    d.rectangle([cx - R1 * S, cy - R1 * S, cx + R1 * S, cy + R1 * S], outline=(240, 150, 60), width=3)
    d.rectangle([cx - R2 * S, cy - R2 * S, cx + R2 * S, cy + R2 * S], outline=(240, 210, 70), width=3)
    d.rectangle([cx - R3 * S, cy - R3 * S, cx + R3 * S, cy + R3 * S], outline=(255, 90, 90), width=3)

    # chests (illustrative)
    rng = random.Random(7)
    chests = scatter_chests(rng, 300, R0 - 4)
    rng.shuffle(chests)
    n_rich = 0
    for x, z in chests:
        r = max(abs(x), abs(z))
        px, py = P(x, z)
        rich = r > 60 and n_rich < 24 and rng.random() < 0.18
        if rich:
            n_rich += 1
            d.ellipse([px - 5, py - 5, px + 5, py + 5], fill=(190, 110, 255), outline=(255, 255, 255))
        else:
            d.rectangle([px - 3, py - 3, px + 3, py + 3], fill=(235, 235, 235))
    # centre mound + 12 chests
    mx, my = P(0, 0)
    d.ellipse([mx - MOUND_R * S, my - MOUND_R * S, mx + MOUND_R * S, my + MOUND_R * S], fill=(120, 100, 40), outline=(255, 215, 80), width=2)
    for i in range(12):
        a = math.radians(30 * i + 15)
        rr = 4.2 if i % 2 else 5.8
        px, py = P(rr * math.cos(a), rr * math.sin(a))
        d.rectangle([px - 4, py - 4, px + 4, py + 4], fill=(255, 215, 80), outline=(0, 0, 0))
    # pads
    for i, (x, z) in enumerate(pad_centres()):
        px, py = P(x, z)
        dashed_circle(d, px, py, NO_CHEST_PAD * S, (90, 96, 110), 1)
        h = (PAD_HALF + 0.5) * S
        d.rectangle([px - h, py - h, px + h, py + h], fill=COLOURS[i], outline=(255, 255, 255))
    # crate sites: 3 per quadrant, annulus 22..R1-8 / outer
    crate_sites = [(60, -40), (95, -100), (30, -75), (-45, -62), (-100, -90), (-80, -25),
                   (-62, 50), (-30, 90), (-105, 70), (55, 48), (100, 55), (35, 100)]
    for x, z in crate_sites:
        px, py = P(x, z)
        d.polygon([(px, py - 8), (px + 8, py), (px, py + 8), (px - 8, py)], fill=(255, 235, 60), outline=(0, 0, 0))
    # landmarks (2 per quadrant + centre)
    lm = [(100, -30), (70, -105), (-95, -50), (-40, -110), (-110, 35), (-60, 100), (80, 90), (30, 60)]
    for x, z in lm:
        px, py = P(x, z)
        d.polygon([(px, py - 10), (px + 9, py + 7), (px - 9, py + 7)], fill=(80, 200, 255), outline=(0, 0, 0))
    d.polygon([(mx, my - 17), (mx + 9, my - 3), (mx - 9, my - 3)], fill=(80, 200, 255), outline=(0, 0, 0))

    f, fb, fs = font(15), font(20, True), font(13)
    d.text((M, 14), "Survival Games map template (top-down, 40 players = 10 teams x 4) - nominal 256 x 256", fill=FG, font=fb)
    d.text((M, 40), "1 block = 4 px. Chest scatter and landmark positions are illustrative. North (-z) is up.", fill=DIM, font=fs)
    # labels on stage boxes
    d.text((cx + R0 * S - 190, cy - R0 * S + 6), "START  half-width 128", fill=(255, 130, 130), font=f)
    d.text((cx + R1 * S - 185, cy - R1 * S + 6), "STAGE 1  half-width 84", fill=(255, 190, 110), font=f)
    d.text((cx + R2 * S - 175, cy - R2 * S + 6), "STAGE 2  half-width 52", fill=(255, 230, 120), font=f)
    d.text((cx - 50, cy + R3 * S + 4), "LAST STAND 52x52", fill=(255, 120, 120), font=f)
    d.text((cx - 30, cy - R3 * S - 20), "(half-width 26)", fill=(255, 120, 120), font=fs)
    # legend
    lx = M + W + 28
    ly = M
    d.text((lx, ly), "Legend", fill=FG, font=fb)
    items = [
        ("sq-red", "Start border (square), 256 across"),
        ("sq-orange", "Stage 1 border, 168 across"),
        ("sq-yellow", "Stage 2 border, 104 across"),
        ("sq-pink", "Last Stand border, 52 across"),
        ("pad", "Team pad 5x5 (10, ring r=40)"),
        ("ring", "No-chest radius 10 around each pad"),
        ("mound", "Centre mound r=7, 12 centre chests"),
        ("chest", "Normal chest (~88 % of all)"),
        ("rich", "Rich chest (~8 %, mostly r>60)"),
        ("crate", "Coin-crate site (12, 3 per quadrant)"),
        ("lm", "Landmark (2 per quadrant + centre)"),
        ("dash", "Quadrant axes / 24-block scenery skirt"),
    ]
    ly += 36
    for kind, text in items:
        x, y = lx, ly
        if kind.startswith("sq-"):
            col = {"sq-red": (230, 70, 70), "sq-orange": (240, 150, 60), "sq-yellow": (240, 210, 70), "sq-pink": (255, 90, 90)}[kind]
            d.rectangle([x, y + 2, x + 20, y + 18], outline=col, width=3)
        elif kind == "pad":
            d.rectangle([x + 2, y + 2, x + 18, y + 18], fill=COLOURS[6], outline=(255, 255, 255))
        elif kind == "ring":
            dashed_circle(d, x + 10, y + 10, 9, (150, 156, 170), 1)
        elif kind == "mound":
            d.ellipse([x + 1, y + 1, x + 19, y + 19], fill=(120, 100, 40), outline=(255, 215, 80), width=2)
        elif kind == "chest":
            d.rectangle([x + 6, y + 6, x + 14, y + 14], fill=(235, 235, 235))
        elif kind == "rich":
            d.ellipse([x + 4, y + 4, x + 16, y + 16], fill=(190, 110, 255), outline=(255, 255, 255))
        elif kind == "crate":
            d.polygon([(x + 10, y), (x + 20, y + 10), (x + 10, y + 20), (x, y + 10)], fill=(255, 235, 60), outline=(0, 0, 0))
        elif kind == "lm":
            d.polygon([(x + 10, y), (x + 20, y + 18), (x, y + 18)], fill=(80, 200, 255), outline=(0, 0, 0))
        else:
            dashed_rect(d, (x, y + 4, x + 20, y + 16), (140, 146, 160), 1, 5)
        d.text((x + 30, y + 1), text, fill=FG, font=fs)
        ly += 30
    ly += 8
    for line in ("Rules shown:", "- Pads: equal angle 36 deg, same distance",
                 "  to centre, outside the Last Stand box", "- Crates: <= 1 per quadrant per game",
                 "- Every point <= 30 blocks from a chest", "- Quadrants hold 25 % +/- 4 % of chests"):
        d.text((lx, ly), line, fill=DIM if line != "Rules shown:" else FG, font=fs)
        ly += 20
    img.save(os.path.join(OUT, "spec_template_topdown.png"))


# =============================================================================================== 2. pad close-up
def padlayout():
    S = 11
    half = 64
    W = 2 * half * S
    img = Image.new("RGB", (W + 40, W + 150), BG)
    d = ImageDraw.Draw(img)
    ox, oy = 20, 100
    cx, cy = ox + half * S, oy + half * S

    def P(x, z):
        return cx + x * S, cy + z * S

    d.rectangle([ox, oy, ox + W, oy + W], fill=(36, 46, 40))
    # grid every 8 blocks
    for g in range(-half, half + 1, 8):
        col = (46, 58, 50) if g else (70, 80, 90)
        d.line([P(g, -half), P(g, half)], fill=col, width=1)
        d.line([P(-half, g), P(half, g)], fill=col, width=1)
    # border boxes
    for r, col, w in ((R2, (240, 210, 70), 3), (R3, (255, 90, 90), 3)):
        d.rectangle([cx - r * S, cy - r * S, cx + r * S, cy + r * S], outline=col, width=w)
    d.text((cx + R2 * S - 215, cy - R2 * S + 5), "stage 2 box (half-width 52)", fill=(255, 230, 120), font=font(15))
    d.text((cx + R3 * S - 200, cy - R3 * S + 5), "Last Stand box (half 26)", fill=(255, 130, 130), font=font(15))
    # MCC-estimated ring (dashed), r ~ 18
    dashed_circle(d, cx, cy, 18 * S, (130, 140, 160), 2, 72)
    d.text((cx - 36 * 0 + 6, cy + 18 * S - 22), "MCC ring est. r~18", fill=(150, 160, 180), font=font(13))
    # our ring
    d.ellipse([cx - PAD_R * S, cy - PAD_R * S, cx + PAD_R * S, cy + PAD_R * S], outline=(200, 205, 220), width=1)
    pads = pad_centres()
    for i, (x, z) in enumerate(pads):
        px, py = P(x, z)
        dashed_circle(d, px, py, NO_CHEST_PAD * S, (90, 100, 115), 1, 60)
        h = (PAD_HALF + 0.5) * S
        d.rectangle([px - h, py - h, px + h, py + h], fill=COLOURS[i], outline=(255, 255, 255), width=2)
        for sx in (-1, 1):
            for sz in (-1, 1):
                qx, qy = px + sx * S, py + sz * S
                d.ellipse([qx - 4, qy - 4, qx + 4, qy + 4], fill=(15, 15, 15))
        lx_, ly_ = P(x * (PAD_R + 5.5) / PAD_R, z * (PAD_R + 5.5) / PAD_R)
        d.text((lx_ - 9, ly_ - 9), f"P{i}", fill=FG, font=font(15, True))
        # facing arrow to centre
        ax, ay = P(x * 0.86, z * 0.86)
        d.line([(px, py), (ax, ay)], fill=(255, 255, 255), width=1)
    # chord + gap annotation between pad 0 and 1
    (x0, z0), (x1, z1) = pads[0], pads[1]
    a, b = P(x0, z0), P(x1, z1)
    d.line([a, b], fill=(255, 220, 120), width=2)
    chord = math.hypot(x1 - x0, z1 - z0)
    mx, my = (a[0] + b[0]) / 2 + 48, (a[1] + b[1]) / 2 - 6
    d.text((mx, my), f"{chord:.1f} between pad centres\n({chord - 5:.1f} between pad edges)", fill=(255, 220, 120), font=font(15))
    # mound + chests
    mx_, my_ = P(0, 0)
    d.ellipse([mx_ - MOUND_R * S, my_ - MOUND_R * S, mx_ + MOUND_R * S, my_ + MOUND_R * S], fill=(120, 100, 40), outline=(255, 215, 80), width=2)
    for i in range(12):
        ang = math.radians(30 * i + 15)
        rr = 4.2 if i % 2 else 5.8
        px, py = P(rr * math.cos(ang), rr * math.sin(ang))
        d.rectangle([px - 5, py - 5, px + 5, py + 5], fill=(255, 215, 80), outline=(0, 0, 0))
    d.text((mx_ - 38, my_ - 8), "MOUND", fill=(30, 20, 0), font=font(13, True))
    # radius dimension line: centre -> pad 5 (180 degrees, -x)
    px, py = P(-PAD_R, 0)
    d.line([(cx - MOUND_R * S, cy + 40), (px + 3 * S, cy + 40)], fill=(255, 220, 120), width=2)
    d.text((cx - 28 * S, cy + 44), "40 to pad centre (7.1 s sprint)", fill=(255, 220, 120), font=font(15))
    # clearance marker: nearest pad corner to the Last Stand box (pad 1 at 36 deg)
    x1c, z1c = pads[1]
    cxn, czn = x1c - PAD_HALF - 0.5, z1c - PAD_HALF - 0.5
    d.text((20, oy + W + 8), "Clearance: every pad edge >= 2 blocks outside the Last Stand box (here 29.9 vs 26 -> 3.9). No normal chest inside the dashed 10-block circles.", fill=DIM, font=font(14))
    d.text((20, oy + W + 30), "Slots: 2x2 grid, 2 blocks apart, facing the centre. Pad colour = team colour, assigned at game start; map ships neutral pads.", fill=DIM, font=font(14))
    d.text((20, oy + W + 52), "Pad angle step 36 deg, equal radius; pad 0 on the +x axis (map may rotate the whole ring up to 18 deg to fit terrain).", fill=DIM, font=font(14))
    d.text((20, 14), "Pad layout close-up (centre +/- 64 blocks, 1 block = 11 px)", fill=FG, font=font(22, True))
    d.text((20, 48), "10 pads x 4 slots = 40 spawn blocks. Solid ring r=40 (ours); dashed grey ring r~18 = MCC estimate from the Copper Forest overhead.", fill=DIM, font=font(14))
    d.text((20, 70), "Yellow / red squares = stage-2 / Last Stand borders. Black dots = player slots.", fill=DIM, font=font(14))
    img.save(os.path.join(OUT, "spec_pad_layout.png"))


# =============================================================================================== 3. timeline
def timeline():
    W, H = 1500, 760
    img = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(img)
    L, R, T, B = 110, W - 50, 165, 560
    tmax = 11 * 60 + 90  # show to 12:30
    def X(t): return L + (R - L) * t / tmax
    def Y(h): return B - (B - T) * h / 140.0
    # phases: wait/shrink segments
    stages = [(300, 45, R1), (90, 40, R2), (60, 30, R3)]
    pts = [(0, R0)]
    t = 0
    cur = R0
    bands = []
    for wait, shrink, tgt in stages:
        bands.append(("hold", t, t + wait, cur))
        t += wait
        pts.append((t, cur))
        bands.append(("shrink", t, t + shrink, tgt))
        t += shrink
        cur = tgt
        pts.append((t, cur))
    ls_start = t
    pts.append((tmax, cur))
    # axes
    for h in range(0, 141, 20):
        d.line([(L, Y(h)), (R, Y(h))], fill=(40, 44, 54), width=1)
        d.text((L - 44, Y(h) - 8), f"{h}", fill=DIM, font=font(14))
    for m in range(0, 13):
        x = X(m * 60)
        d.line([(x, T), (x, B)], fill=(40, 44, 54), width=1)
        d.text((x - 12, B + 6), f"{m}:00", fill=DIM, font=font(14))
    d.text((12, T - 22), "border half-width (blocks)", fill=DIM, font=font(14))
    d.text((R - 330, B + 30), "time after grace ends (the 11:00 game clock)", fill=DIM, font=font(14))
    # shaded bands
    for kind, a, b, _ in bands:
        if kind == "shrink":
            d.rectangle([X(a), T, X(b), B], fill=(70, 30, 34))
    d.rectangle([X(ls_start), T, X(660), B], fill=(60, 36, 20))
    d.rectangle([X(660), T, X(tmax), B], fill=(54, 20, 20))
    d.line([(X(660), T), (X(660), B)], fill=(255, 90, 90), width=3)
    d.line([(X(ls_start), T), (X(ls_start), B)], fill=(255, 160, 80), width=2)
    # curve
    d.line([(X(a), Y(h)) for a, h in pts], fill=(255, 215, 90), width=4)
    for a, h in pts[1:-1]:
        d.ellipse([X(a) - 5, Y(h) - 5, X(a) + 5, Y(h) + 5], fill=(255, 215, 90))
    # labels
    d.text((X(10), Y(R0) - 26), "NEXT SHRINK: 5:00 at 128 (30 s warning at 4:30)", fill=(255, 235, 140), font=font(15))
    d.text((X(350), Y(R1) - 26), "hold 84 (90 s)", fill=(255, 235, 140), font=font(15))
    d.text((X(490), Y(R2) - 26), "hold 52 (60 s)", fill=(255, 235, 140), font=font(15))
    d.text((X(ls_start) + 6, Y(R3) - 56), f"LAST STAND {ls_start // 60}:{ls_start % 60:02d}\nhalf-width 26", fill=(255, 190, 120), font=font(15))
    d.text((X(660) + 8, T + 8), "0:00 on the clock\nOVERTIME! (until 1 team left)", fill=(255, 130, 130), font=font(15))
    for a, h, txt in ((300, R0, "5:00 shrink 1\n45 s -> 84"), (435, R1, "7:15 shrink 2\n40 s -> 52"), (535, R2, "8:55 final shrink\n30 s -> 26")):
        d.text((X(a) + 10, B - 60), txt, fill=(255, 150, 150), font=font(13))
    # crates
    crate_t = [(40, "C1 +0:40"), (150, "C2 +2:30"), (360, "C3 +6:00"), (450, "C4 +7:30")]
    for ct, label in crate_t:
        x = X(ct)
        d.polygon([(x, B + 70), (x + 8, B + 80), (x, B + 90), (x - 8, B + 80)], fill=(255, 235, 60), outline=(0, 0, 0))
        d.line([(x, B + 90), (x, B + 96)], fill=(255, 235, 60))
        d.text((x - 32, B + 98), label, fill=(255, 235, 120), font=font(14))
        # landing marker (+20 s drop)
        d.line([(X(ct + 20), B + 80), (X(ct + 20), B + 90)], fill=(160, 255, 160), width=2)
    d.text((L, B + 52), "Coin crates: announce time (yellow), landing after the 20 s drop (green tick), break by ~+30 s", fill=DIM, font=font(14))
    # header + phase pill row
    d.text((20, 14), "Border and phase timeline (matches the 11:00 game + overtime; stage radii are this spec; timings match the working-tree config)", fill=FG, font=font(22, True))
    d.text((20, 48), "Pre-game: countdown 15 s, then grace 25 s (PvP off). The clock below starts when grace ends. Square border, half-width in blocks.", fill=DIM, font=font(14))
    pills = [("GRACE (25 s, before t=0)", 0, (60, 100, 70)), ("NEXT SHRINK", X(0), (70, 70, 90)), ("SHRINKING", X(300), (130, 50, 50)),
             ("NEXT SHRINK", X(345), (70, 70, 90)), ("SHRINKING", X(435), (130, 50, 50)), ("NEXT", X(475), (70, 70, 90)),
             ("FIN", X(535), (150, 40, 40)), ("LAST STAND", X(565), (160, 90, 30)), ("OVERTIME!", X(660), (170, 30, 30))]
    d.text((12, 96), "HUD pill:", fill=DIM, font=font(14))
    for i, (txt, x, col) in enumerate(pills[1:]):
        nxt = pills[i + 2][1] if i + 2 < len(pills) else R
        d.rectangle([x, 104, max(x + 4, nxt - 2), 130], fill=col)
        if nxt - x > 58:
            d.text((x + 4, 110), txt, fill=FG, font=font(11))
    img.save(os.path.join(OUT, "spec_border_timeline.png"))


if __name__ == "__main__":
    template()
    padlayout()
    timeline()
    print("done")
