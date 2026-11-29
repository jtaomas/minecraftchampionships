"""05_paddle_wheel_gate.png: how the paddle wheel gate works (top view, side view, timing strip, numbers).
Timing numbers come from ll_wheelsim.py (a boat as a disc, straight line past the rotor, every entry phase tried)."""
import sys, os, math, json
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
from PIL import Image, ImageDraw
from ll_plan import font, OUT
import ll_wheelsim as W

# ---- the design -----------------------------------------------------------------------------------------------------------
N_BLADES = 2; R = 5.2; PERIOD_S = 8.0; LANE = 12.0; V_CRUISE = 28.0; V_SLOW = 20.0; D_AIM = 4.8
BG = (20, 24, 36); PANEL = (30, 36, 52); WHITE = (240, 240, 245); RED = (225, 55, 55); GREEN = (80, 215, 110); AMBER = (255, 190, 40)
ICE = (150, 195, 245); WOOD = (170, 120, 70); GREY = (120, 126, 140); SOFT = (190, 200, 220)


def numbers():
    out = {}
    for v in (V_SLOW, V_CRUISE):
        for d in (3.8, 4.4, 4.8, 5.0):
            out[(v, d)] = W.window(N_BLADES, R, PERIOD_S, v, d, nphase=160)
    out["rev1_four_blades"] = W.window(4, 5.0, 5.0, V_CRUISE, 4.0, nphase=120)[0]
    hit, ph = W.hit_matrix(N_BLADES, R, PERIOD_S, V_CRUISE, D_AIM, nphase=400)
    iv = []; st = None
    for i, h in enumerate(~hit):
        if h and st is None: st = i
        if (not h) and st is not None: iv.append((float(ph[st]), float(ph[i - 1]))); st = None
    if st is not None: iv.append((float(ph[st]), float(ph[-1])))
    out["safe_iv"] = iv
    return out


def wrap(d, x, y, text, f, fill, width, gap=21):
    line = ""
    for wd in text.split():
        if len(line) + len(wd) > width: d.text((x, y), line, font=f, fill=fill); y += gap; line = wd
        else: line = (line + " " + wd).strip()
    d.text((x, y), line, font=f, fill=fill)
    return y + gap


def top_view(im, box):
    d = ImageDraw.Draw(im); x0, y0, x1, y1 = box
    sc = 28.0
    cx = x0 + (x1 - x0) * 0.62; cy = (y0 + y1) / 2 + 30
    P = lambda bx, bz: (cx + bx * sc, cy + bz * sc)
    d.text((x0 + 14, y0 + 8), "TOP VIEW  (lane 12 wide, boats travel left to right)", font=font(22, True), fill=WHITE)
    top = cy - LANE / 2 * sc; bot = cy + LANE / 2 * sc
    d.rectangle([x0 + 6, top, x1 - 6, bot], fill=(70, 100, 150))
    for k in range(-8, 8):
        xx = P(k * 6, 0)[0]
        if x0 < xx < x1: d.line([(xx, top), (xx, bot)], fill=(85, 115, 165), width=1)
    d.rectangle([x0 + 6, top - 24, x1 - 6, top], fill=(60, 110, 60)); d.rectangle([x0 + 6, bot, x1 - 6, bot + 24], fill=(60, 110, 60))
    d.text((x0 + 14, top - 22), "bank (wall)", font=font(14, True), fill=WHITE); d.text((x0 + 14, bot + 3), "bank (wall)", font=font(14, True), fill=WHITE)
    # danger disc
    d.ellipse([cx - R * sc, cy - R * sc, cx + R * sc, cy + R * sc], fill=(150, 55, 55), outline=RED, width=3)
    # aim lines
    for sgn in (-1, 1):
        zz = sgn * D_AIM
        for k in range(-10, 12):
            xa = cx + k * 2.6 * sc
            if x0 + 10 < xa < x1 - 40: d.line([(xa, cy + zz * sc), (xa + 1.3 * sc, cy + zz * sc)], fill=GREEN, width=4)
    # ghost bar: lined up with the lane = the safe moment
    d.line([P(-R, 0), P(R, 0)], fill=(255, 255, 255), width=2)
    d.text((P(R + 0.3, 0)[0] + 4, P(R + 0.3, 0)[1] - 11), "bar lined up = OPEN", font=font(14, True), fill=WHITE)
    # the two paddles at 30 degrees as an example of CLOSING
    for ang in (35, 215):
        a = math.radians(ang); tip = P(R * math.cos(a), R * math.sin(a)); base = P(0.8 * math.cos(a), 0.8 * math.sin(a))
        nx, nz = -math.sin(a), math.cos(a); hw = 0.5 * sc
        d.polygon([(base[0] + nx * hw, base[1] + nz * hw), (tip[0] + nx * hw, tip[1] + nz * hw), (tip[0] - nx * hw, tip[1] - nz * hw), (base[0] - nx * hw, base[1] - nz * hw)], fill=WOOD, outline=(30, 20, 10))
        t2 = P(0.76 * R * math.cos(a), 0.76 * R * math.sin(a))
        d.polygon([(t2[0] + nx * hw, t2[1] + nz * hw), (tip[0] + nx * hw, tip[1] + nz * hw), (tip[0] - nx * hw, tip[1] - nz * hw), (t2[0] - nx * hw, t2[1] - nz * hw)], fill=RED)
    d.ellipse([cx - 0.8 * sc, cy - 0.8 * sc, cx + 0.8 * sc, cy + 0.8 * sc], fill=GREY, outline=(20, 20, 20), width=2)
    # rotation arrow
    d.arc([cx - 3.0 * sc, cy - 3.0 * sc, cx + 3.0 * sc, cy + 3.0 * sc], 40, 100, fill=AMBER, width=4)
    ax, ay = P(3.0 * math.cos(math.radians(100)), 3.0 * math.sin(math.radians(100)))
    d.polygon([(ax - 13, ay - 3), (ax + 3, ay - 12), (ax + 5, ay + 8)], fill=AMBER)
    d.text((cx - 2.6 * sc, cy + 3.2 * sc), "1 turn per %d s" % PERIOD_S, font=font(15, True), fill=AMBER)
    # boats on both aim lines
    def boat(bx, bz):
        x, y = P(bx, bz)
        d.polygon([(x - 0.8 * sc, y - 0.55 * sc), (x + 0.5 * sc, y - 0.55 * sc), (x + 0.95 * sc, y), (x + 0.5 * sc, y + 0.55 * sc), (x - 0.8 * sc, y + 0.55 * sc)], fill=(255, 235, 120), outline=(15, 15, 15))
    boat(-11.5, -D_AIM); boat(-7.5, D_AIM)
    d.line([P(-17.5, 0), P(-13, 0)], fill=WHITE, width=5); d.polygon([P(-13, -0.45), P(-13, 0.45), P(-11.8, 0)], fill=WHITE)
    d.text((P(-18.2, 0)[0], P(-18.2, 0)[1] - 30), "travel", font=font(15, True), fill=WHITE)
    d.text((cx - 4.2 * sc, top - 26 - 24), "", font=font(12), fill=WHITE)
    # labels
    d.text((P(-4.8, -R - 0.9)[0] - 20, P(-4.8, -R - 0.9)[1] - 44), "", font=font(12), fill=WHITE)
    d.text((P(-9.5, -D_AIM)[0] - 20, P(-9.5, -D_AIM)[1] + 14), "AIM LINE (green): boat centre %.1f from the hub, about 1 block off the wall" % D_AIM, font=font(15, True), fill=GREEN)
    d.text((P(-16.5, D_AIM)[0], P(-16.5, D_AIM)[1] - 28), "mirror aim line on the other bank", font=font(14, True), fill=GREEN)
    d.text((P(-2.2, 0)[0], P(-2.2, 0)[1] + 24), "hub", font=font(14, True), fill=WHITE)
    d.text((cx - 2.2 * sc, top - 1 * sc - 60 + 28 * 0), "", font=font(12), fill=WHITE)
    d.text((P(-R, -R * 0.55)[0] - 150, P(-R, -R * 0.55)[1] - 10), "DANGER DISC, r = %.1f" % R, font=font(16, True), fill=(255, 120, 120))
    d.text((P(1.0, -3.4)[0], P(1.0, -3.4)[1]), "paddles across the lane = CLOSED", font=font(14, True), fill=WHITE)
    for sgn in (-1, 1):
        lx, ly = P(-15.0, sgn * (LANE / 2 - 0.1)); d.ellipse([lx - 12, ly - 12, lx + 12, ly + 12], fill=GREEN, outline=WHITE, width=3)
    d.text((P(-15.0, -LANE / 2)[0] + 18, P(-15.0, -LANE / 2)[1] - 6), "signal lamps 30 blocks before the hub", font=font(14, True), fill=GREEN)
    ch = math.sqrt(R * R - D_AIM ** 2)
    d.line([P(-ch, D_AIM + 0.9), P(ch, D_AIM + 0.9)], fill=AMBER, width=5)
    d.text((P(ch, D_AIM + 1.1)[0] + 12, P(ch, D_AIM + 1.1)[1] - 10), "only %.1f blocks of the aim line are inside the disc" % (2 * ch), font=font(14, True), fill=AMBER)


def side_view(im, box):
    d = ImageDraw.Draw(im); x0, y0, x1, y1 = box; sc = 32.0
    gy = y1 - 64; cx = x0 + (x1 - x0) * 0.58
    d.text((x0 + 14, y0 + 8), "SIDE VIEW  (looking across the lane, the boat is on an aim line)", font=font(22, True), fill=WHITE)
    d.rectangle([x0 + 6, gy, x1 - 6, gy + 36], fill=ICE); d.text((x0 + 14, gy + 8), "packed ice surface", font=font(14, True), fill=(20, 30, 60))
    d.rectangle([cx - 0.5 * sc, gy - 3.2 * sc, cx + 0.5 * sc, gy], fill=GREY, outline=(20, 20, 20)); d.text((cx - 25, gy + 40), "hub post", font=font(14, True), fill=WHITE)
    for sgn in (-1, 1):
        xa = cx + sgn * 0.6 * sc; xb = cx + sgn * R * sc
        d.rectangle([min(xa, xb), gy - 2.6 * sc, max(xa, xb), gy - 0.3 * sc], fill=WOOD, outline=(30, 20, 10), width=2)
        xr = cx + sgn * (R - 1.4) * sc
        d.rectangle([min(xr, xb), gy - 2.6 * sc, max(xr, xb), gy - 0.3 * sc], fill=RED)
    d.text((cx + 1.0 * sc, gy - 3.7 * sc), "paddle: foot 0.3 above the ice, top 2.6", font=font(14, True), fill=WHITE)
    d.line([(cx + R * sc + 14, gy - 2.6 * sc), (cx + R * sc + 14, gy - 0.3 * sc)], fill=WHITE, width=2)
    bx = cx - 8.0 * sc
    d.polygon([(bx - 1.3 * sc, gy - 0.6 * sc), (bx + 1.3 * sc, gy - 0.6 * sc), (bx + 1.0 * sc, gy), (bx - 1.0 * sc, gy)], fill=(255, 235, 120), outline=(20, 20, 20))
    d.text((bx - 50, gy - 1.5 * sc - 12), "boat, 0.6 high", font=font(14, True), fill=(255, 235, 120))
    d.line([(bx + 1.5 * sc, gy - 0.3 * sc), (bx + 4.2 * sc, gy - 0.3 * sc)], fill=WHITE, width=3); d.polygon([(bx + 4.2 * sc, gy - 0.55 * sc), (bx + 4.2 * sc, gy - 0.05 * sc), (bx + 4.9 * sc, gy - 0.3 * sc)], fill=WHITE)
    d.text((cx + 1.0 * sc, gy - 4.4 * sc), "a boat cannot slide underneath", font=font(13), fill=SOFT)
    gx = cx - 17.0 * sc
    for xx in (gx - 0.4 * sc, gx + 6.4 * sc): d.rectangle([xx, gy - 6.2 * sc, xx + 0.8 * sc, gy], fill=(55, 60, 74))
    d.rectangle([gx - 0.4 * sc, gy - 6.2 * sc, gx + 7.2 * sc, gy - 5.2 * sc], fill=(55, 60, 74))
    for k, c in enumerate((GREEN, AMBER, RED)):
        d.ellipse([gx + (1.0 + 2.0 * k) * sc, gy - 6.1 * sc, gx + (2.2 + 2.0 * k) * sc, gy - 5.3 * sc], fill=c, outline=WHITE)
    d.text((gx - 10, gy - 7.2 * sc), "signal gantry on the banks: green open / amber closing / red closed", font=font(14, True), fill=WHITE)


def timing_strip(im, box, N):
    d = ImageDraw.Draw(im); x0, y0, x1, y1 = box
    d.text((x0 + 14, y0 + 8), "TIMING  (one 8 s turn; boat on the aim line at %d blocks/s)" % V_CRUISE, font=font(22, True), fill=WHITE)
    tx0 = x0 + 190; tx1 = x1 - 30; ty = y0 + 56
    per = PERIOD_S / N_BLADES
    X = lambda t: tx0 + (tx1 - tx0) * t / PERIOD_S
    for i, r in enumerate(("paddle bar angle", "SAFE to arrive", "lamp colour")):
        d.text((x0 + 14, ty + i * 58 + 14), r, font=font(16, True), fill=WHITE)
    # bar angle sawtooth (0 = lined up with the lane, 180 = same again)
    d.rectangle([tx0, ty, tx1, ty + 50], fill=(40, 46, 62))
    prev = None
    for t in np.linspace(0, PERIOD_S, 600):
        ang = (360 * t / PERIOD_S) % 180; p = (X(t), ty + 48 - 46 * ang / 180.0)
        if prev is not None and p[1] < prev[1] - 20: prev = None
        if prev is not None: d.line([prev, p], fill=AMBER, width=3)
        prev = p
    d.text((tx0 - 58, ty - 2), "180 deg", font=font(12), fill=SOFT); d.text((tx0 - 40, ty + 36), "0 deg", font=font(12), fill=SOFT)
    shift = (R + 1.5 - 2) / V_CRUISE
    wins = []
    for k in range(N_BLADES):
        for a, b in N["safe_iv"]:
            ta = (k * per + a + shift); tb = ta + (b - a)
            for off in (-PERIOD_S, 0, PERIOD_S):
                u, v = ta + off, tb + off
                if v > 0 and u < PERIOD_S: wins.append((max(u, 0), min(v, PERIOD_S)))
    wins.sort()
    # merge touching windows
    merged = []
    for u, v in wins:
        if merged and u <= merged[-1][1] + 0.05: merged[-1] = (merged[-1][0], max(merged[-1][1], v))
        else: merged.append((u, v))
    d.rectangle([tx0, ty + 58, tx1, ty + 108], fill=(120, 45, 45))
    for u, v in merged: d.rectangle([X(u), ty + 58, X(v), ty + 108], fill=(60, 170, 90))
    d.rectangle([tx0, ty + 116, tx1, ty + 166], fill=RED)
    for u, v in merged:
        d.rectangle([X(u), ty + 116, X(v), ty + 166], fill=GREEN)
        d.rectangle([X(max(u, v - 0.5)), ty + 116, X(v), ty + 166], fill=AMBER)
    for t in range(0, int(PERIOD_S) + 1):
        d.line([(X(t), ty + 172), (X(t), ty + 180)], fill=WHITE, width=2); d.text((X(t) - 8, ty + 182), "%d s" % t, font=font(13), fill=WHITE)
    tot = sum(v - u for u, v in merged)
    d.text((tx0, ty + 206), "green = the aim line is clear (amber = last 0.5 s). Open about %.1f s out of every %.0f s (%d %% of the time)." % (N["w"], per, round(100 * N["w"] / per)), font=font(16, True), fill=GREEN)
    d.text((tx0, ty + 230), "The window is open while the bar is within about 40 degrees of the lane direction, and it comes round twice per turn.", font=font(15), fill=(235, 235, 240))


def main():
    N = numbers(); w, per = N[(V_CRUISE, D_AIM)]; N["w"] = w
    W_, H_ = 1700, 1270
    im = Image.new("RGB", (W_, H_), BG); d = ImageDraw.Draw(im)
    d.text((20, 10), "PADDLE WHEEL GATE - how to get past it", font=font(36, True), fill=WHITE)
    d.text((20, 58), "Hard-line trap, revision 2 (design only, nothing built). Two paddles turn slowly in the middle of a 12 wide lane; you slip past along a bank while they line up with the lane.", font=font(16), fill=SOFT)
    d.rounded_rectangle([14, 92, 1100, 566], radius=10, fill=PANEL); top_view(im, (14, 92, 1100, 566))
    d.rounded_rectangle([1114, 92, 1690, 566], radius=10, fill=PANEL)
    x = 1130; y = 102
    d.text((x, y), "THE NUMBERS", font=font(24, True), fill=AMBER); y += 38
    ch = 2 * math.sqrt(R * R - D_AIM ** 2) + 1.4
    rows = [("blades", "2 paddles, opposite sides of the hub"),
            ("radius", "%.1f blocks: covers the lane except %.1f at each bank" % (R, LANE / 2 - R)),
            ("rotation", "1 turn per %d s = %.1f rpm = 45 deg per s" % (PERIOD_S, 60 / PERIOD_S)),
            ("tip speed", "%.1f blocks/s (a boat does 20 to 39)" % (2 * math.pi * R / PERIOD_S)),
            ("a gap every", "%.0f s (one per half turn)" % per),
            ("gap at the rim", "%.1f blocks of free arc between the tips" % (math.pi * R - 1)),
            ("inside the disc", "%.2f s at %d b/s, %.2f s at %d b/s (aim line)" % (ch / V_CRUISE, V_CRUISE, ch / V_SLOW, V_SLOW)),
            ("(centre of lane", "would be %.2f s but the hub is there)" % ((2 * R + 1.4) / V_CRUISE)),
            ("safe window", "%.2f s of %.0f s at %d b/s = %d %%" % (w, per, V_CRUISE, round(100 * w / per))),
            ("", "%.2f s of %.0f s at %d b/s = %d %%" % (N[(V_SLOW, D_AIM)][0], per, V_SLOW, round(100 * N[(V_SLOW, D_AIM)][0] / per))),
            ("wider line", "3.8 from the hub: %d %%, mid-lane: 0 %%" % round(100 * N[(V_CRUISE, 3.8)][0] / per)),
            ("seen from", "wheel ~60 blocks (2 s), lamps 30 blocks (1 s)"),
            ("hit", "SHOVE: about 3.1 s lost (see HOW TO PASS IT)")]
    for a, b in rows:
        d.text((x, y), a, font=font(15, True), fill=(150, 170, 210)); d.text((x + 140, y), b, font=font(14), fill=WHITE); y += 32
    d.rounded_rectangle([14, 580, 1100, 940], radius=10, fill=PANEL); side_view(im, (14, 580, 1100, 940))
    d.rounded_rectangle([14, 954, 1100, 1260], radius=10, fill=PANEL); timing_strip(im, (14, 954, 1100, 1260), N)
    d.rounded_rectangle([1114, 580, 1690, 1260], radius=10, fill=PANEL)
    x = 1130; y = 590
    d.text((x, y), "HOW TO PASS IT", font=font(24, True), fill=AMBER); y += 36
    steps = [("1. Read the lamps.", "Two lamp posts 30 blocks upstream show what the gate will look like when you arrive at your speed. Green means go."),
             ("2. Take a bank line.", "Hug either bank: floor chevrons mark two green aim lines, boat centre about 1 block off the wall. The middle of the lane is never open (hub and paddle roots)."),
             ("3. Time it, do not stop.", "You cannot wait on ice, so shift your arrival by about 0.3 s over the last 30 blocks (lift off the throttle, or take a wider line first). The window is %.1f s long." % w),
             ("4. Bar lined up = open.", "When the paddle bar points along the lane both banks are open. A paddle across the lane is closed. Each tip glows and ticks 1 s before it crosses the lane axis."),
             ("5. Closed in front of you?", "Brake with S or swing wide; or take the hit, about 3 s. The easy lane costs more at every fork, so on a bad day hard is still not hopeless."),
             ("What a hit does.", "Shove only, never a kill. The bank walls are smooth (no pinning) so the shove slides you along the wall.")]
    for a, b in steps:
        d.text((x, y), a, font=font(17, True), fill=GREEN); y += 24
        y = wrap(d, x + 8, y, b, font(14), WHITE, 66, 20) + 6
    y += 2
    d.text((x, y), "WHAT CHANGED FROM REVISION 1", font=font(19, True), fill=(255, 130, 130)); y += 28
    wrap(d, x + 8, y, "Revision 1 had four blades turning every 5 s. The timing sim gives a safe window of %d %% for it at cruise speed (no gap is ever wide enough for a 1.4 wide boat through a 10 block disc). Now: 2 paddles, 8 s per turn, a bank slot and lamps. Window %d %% of the time." % (round(100 * N["rev1_four_blades"] / 1.25), round(100 * w / per)), font(14), WHITE, 66, 20)
    os.makedirs(OUT, exist_ok=True); im.save(os.path.join(OUT, "05_paddle_wheel_gate.png"))
    json.dump({"blades": N_BLADES, "radius": R, "period_s": PERIOD_S, "lane": LANE, "aim_d": D_AIM, "window_s_28": w, "gap_period_s": per,
               "window_s_20": N[(V_SLOW, D_AIM)][0], "window_by_aim_28": {str(d_): N[(V_CRUISE, d_)][0] for d_ in (3.8, 4.4, 4.8, 5.0)}}, open(os.path.join(OUT, "wheel_timing.json"), "w"), indent=1)


if __name__ == "__main__":
    main(); print("ok")
