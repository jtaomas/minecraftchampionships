"""Rider's-eye mockups of two fork entrances (flat-shaded perspective, boat eye height 1.7 blocks). Not renders of the real map."""
import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
from PIL import Image, ImageDraw, ImageFont
from ll_plan import font, OUT

W, H = 1280, 720
FOC = 760.0; EYE = 1.7
RED = (205, 45, 48); WHITE = (244, 244, 240); DARK = (38, 40, 48); YEL = (252, 196, 28); ORG = (244, 122, 24); LIME = (90, 205, 70)
ICE = (172, 212, 250); GRASS = (84, 140, 62); DIRT = (112, 84, 54); LEAF = (38, 96, 40)

class Cam:
    def __init__(self, d): self.d = d; self.items = []
    def p(self, x, y, z):
        z = max(0.4, z + 26.0); return (W / 2 + FOC * x / z, H * 0.46 - FOC * (y - EYE) / z)
    def quad(self, pts, col, z=None): self.items.append((z if z is not None else sum(q[2] for q in pts) / len(pts), pts, col))
    def box(self, x0, x1, y0, y1, z0, z1, col, top=None, side=None):
        c = col; t = top or tuple(min(255, int(v * 1.15)) for v in col); s = side or tuple(int(v * .78) for v in col)
        zc = (z0 + z1) / 2
        self.items.append((zc + 0.01, [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)], s))           # far face (rarely seen)
        self.items.append((zc - 0.02, [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)], c))
        if x0 > 0: self.items.append((zc, [(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)], s))
        if x1 < 0: self.items.append((zc, [(x1, y0, z0), (x1, y0, z1), (x1, y1, z1), (x1, y1, z0)], s))
        if y1 < EYE: self.items.append((zc, [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)], t))
        else: self.items.append((zc, [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)], t))
    def stripe_board(self, x0, x1, y0, y1, z, c1, c2, n=6, diag=1.5):
        """Board facing the rider with diagonal stripes (chevron-like)."""
        self.quad([(x0, y0, z), (x1, y0, z), (x1, y1, z), (x0, y1, z)], c1, z)
        w = (x1 - x0) / n
        for k in range(-1, n):
            xa = x0 + k * w + w * .25; xb = xa + w * .5
            pts = [(xa, y0, z - .01), (xb, y0, z - .01), (xb + diag * w * .5, y1, z - .01), (xa + diag * w * .5, y1, z - .01)]
            pts = [(min(max(a, x0), x1), b, c) for a, b, c in pts]
            self.quad(pts, c2, z - .01)
    def render(self):
        d = self.d
        for z, pts, col in sorted(self.items, key=lambda t: -t[0]):
            d.polygon([self.p(*q) for q in pts], fill=col)

def sky(d):
    for y in range(H):
        t = y / (H * 0.46); c = (int(120 + 90 * min(1, t)), int(170 + 60 * min(1, t)), int(235 - 10 * min(1, t)))
        d.line([(0, y), (W, y)], fill=c)

def lane(cam, xc, w, z0, z1, col, curve=0.0, steps=24):
    for k in range(steps):
        a = z0 + (z1 - z0) * k / steps; b = z0 + (z1 - z0) * (k + 1) / steps
        xa = xc(a); xb = xc(b)
        cam.quad([(xa - w(a) / 2, 0, a), (xa + w(a) / 2, 0, a), (xb + w(b) / 2, 0, b), (xb - w(b) / 2, 0, b)], col, (a + b) / 2 + 100)

def pole(cam, x, z, c1, c2, h=4.5):
    n = 6
    for k in range(n):
        cam.box(x - .3, x + .3, h * k / n, h * (k + 1) / n, z - .3, z + .3, c1 if k % 2 == 0 else c2)

def hazard_panel(cam, x0, x1, z, h=2.0):
    cam.stripe_board(x0, x1, 0, h, z, RED, WHITE, n=5)
    cam.box(x0, x1, h, h + .25, z - .5, z + .5, DARK)

def scene_two_way(path):
    im = Image.new("RGB", (W, H)); d = ImageDraw.Draw(im); sky(d)
    d.rectangle([0, int(H * 0.46), W, H], fill=GRASS)
    cam = Cam(d)
    # lanes: hard (left, 12 wide, dives left), easy (right, 17 wide, sweeps right), shared lane in front
    lane(cam, lambda z: 0, lambda z: 17, -22, 34, ICE)
    lane(cam, lambda z: -9 - 0.25 * max(0, z - 34), lambda z: 12, 34, 150, ICE)
    lane(cam, lambda z: 11 + 0.55 * max(0, z - 34) ** 1.05 * 0.35, lambda z: 17, 34, 150, ICE)
    # kerbs: red/white on the hard lane, lime/white on the easy lane
    for k in range(0, 18):
        z = 36 + k * 6
        cam.box(-16 - 0.25 * (z - 34) * 0 - 3.7, -15.2, 0, .5, z, z + 3, RED if k % 2 == 0 else WHITE)
        cam.box(24 + 0.2 * (z - 34), 25 + 0.2 * (z - 34), 0, .5, z, z + 3, LIME if k % 2 == 0 else WHITE)
    # island between the lanes, with trees and a rock
    cam.box(-3.2, 3.2, 0, 1.0, 34, 70, GRASS, top=(100, 160, 74), side=DIRT)
    for (x, z, h) in ((-1.5, 44, 5), (1.8, 54, 6), (-.5, 62, 4)):
        cam.box(x - .4, x + .4, 0, h, z, z + .8, (88, 62, 36)); cam.box(x - 2, x + 2, h - 1.5, h + 2, z - 1.2, z + 2, LEAF)
    # banks and trees
    for k in range(10):
        z = 12 + k * 14; cam.box(-30, -27, 0, 2, z, z + 6, DIRT); cam.box(-34, -29, 0, 11 + (k % 3), z, z + 5, LEAF)
        cam.box(34, 37, 0, 2, z, z + 6, DIRT); cam.box(36, 41, 0, 10 + (k % 4), z + 2, z + 7, LEAF)
    # gantry over the split, banners per branch
    for x in (-15.5, 14.5): cam.box(x - .6, x + .6, 0, 8, 18, 19.2, DARK)
    cam.box(-16, 15, 7.2, 8.2, 18, 19.2, DARK)
    cam.stripe_board(-14, -2, 3.2, 7.0, 17.6, RED, WHITE, n=6)
    cam.stripe_board(2, 14, 3.2, 7.0, 17.6, (40, 150, 70), LIME, n=1, diag=0)
    # candy-cane style poles: red/white at the hard entrance, lime/white at the easy one
    pole(cam, -10, 24, RED, WHITE); pole(cam, -2.6, 24, RED, WHITE); pole(cam, 5, 24, LIME, WHITE); pole(cam, 16, 24, LIME, WHITE)
    # traps down the hard lane
    hazard_panel(cam, -18, -11, 60); pole(cam, -14, 86, RED, WHITE, 3.5); cam.box(-18, -9, 2.9, 3.2, 86, 87, RED)
    hazard_panel(cam, -14, -7, 108)
    for z in (62, 80, 98): cam.box(-12, -6, 0.02, 0.06, z, z + 6, YEL)       # floor hazard chevrons
    cam.render()
    return im

def scene_three_way(path):
    im = Image.new("RGB", (W, H)); d = ImageDraw.Draw(im); sky(d)
    d.rectangle([0, int(H * 0.46), W, H], fill=GRASS)
    cam = Cam(d)
    lane(cam, lambda z: 0, lambda z: 23, -22, 30, ICE)
    lane(cam, lambda z: -14 - 0.20 * (z - 30), lambda z: 11, 30, 150, ICE)
    lane(cam, lambda z: 0.0, lambda z: 11, 30, 150, ICE)
    lane(cam, lambda z: 15 + 0.34 * (z - 30), lambda z: 17, 30, 150, ICE)
    for i, (x0, x1) in enumerate(((-10.5, -5.5), (5.5, 9.5))):
        cam.box(x0, x1, 0, 1.0, 30, 80, GRASS, top=(100, 160, 74), side=DIRT)
        for (zz, h) in ((40, 5), (56, 6), (70, 4)): cam.box((x0 + x1) / 2 - .4, (x0 + x1) / 2 + .4, 0, h, zz, zz + .8, (88, 62, 36)); cam.box((x0 + x1) / 2 - 2, (x0 + x1) / 2 + 2, h - 1.5, h + 2, zz - 1.2, zz + 2, LEAF)
    for k in range(9):
        z = 12 + k * 14; cam.box(-36, -33, 0, 2, z, z + 6, DIRT); cam.box(-40, -35, 0, 11 + (k % 3), z, z + 5, LEAF)
        cam.box(34, 37, 0, 2, z, z + 6, DIRT); cam.box(36, 41, 0, 10 + (k % 4), z + 2, z + 7, LEAF)
    for x in (-22, 21): cam.box(x - .6, x + .6, 0, 8, 16, 17.2, DARK)
    cam.box(-22.5, 21.5, 7.2, 8.2, 16, 17.2, DARK)
    cam.stripe_board(-20, -9, 3.2, 7.0, 15.6, RED, WHITE, n=6)
    cam.stripe_board(-4.5, 4.5, 3.2, 7.0, 15.6, ORG, DARK, n=6)
    cam.stripe_board(9.5, 20, 3.2, 7.0, 15.6, (40, 150, 70), LIME, n=1, diag=0)
    for x, c in ((-16, RED), (-11.5, RED), (-3, ORG), (3, ORG), (9, LIME), (18, LIME)): pole(cam, x, 22, c, WHITE)
    hazard_panel(cam, -20, -13, 64); hazard_panel(cam, -15, -8, 100)
    cam.stripe_board(-5, -2, 0, 2.0, 70, ORG, DARK, n=3)
    cam.render()
    return im

def label(im, title, notes):
    d = ImageDraw.Draw(im); d.rectangle([0, 0, W, 64], fill=(14, 18, 28)); d.text((14, 8), title, font=font(26, True), fill=(255, 255, 255))
    d.text((14, 40), "Mockup (flat-shaded, not a render of the map): what a rider sees about 20 blocks before the split.", font=font(13), fill=(190, 200, 220))
    y = H - 22 * len(notes) - 12
    d.rectangle([0, y - 8, W, H], fill=(14, 18, 28, 255))
    for i, (col, tx) in enumerate(notes): d.text((14, y + i * 22), tx, font=font(16, True), fill=col)
    return im

def main():
    a = label(scene_two_way(None), "FORK ENTRANCE - TWO-WAY (F1)", [((235, 80, 80), "LEFT: red/white gantry banner, red candy-cane poles, hazard panels in view = short HARD cut"),
                                                              ((110, 225, 120), "RIGHT: wide lime lane, lime poles, no props, the lane curves away = long EASY way. The island is the divider.")])
    b = label(scene_three_way(None), "FORK ENTRANCE - THREE-WAY (F2)", [((235, 80, 80), "LEFT red = HARD (narrow, hazard panels)     CENTRE orange/black = MEDIUM (one prop, same length feel)"),
                                                                 ((110, 225, 120), "RIGHT lime = EASY (widest, curves off). Banner colours and pole colours repeat on every fork, so the language is learned once.")])
    os.makedirs(OUT, exist_ok=True)
    a.save(os.path.join(OUT, "04_rider_fork_two_way.png")); b.save(os.path.join(OUT, "04_rider_fork_three_way.png"))

if __name__ == "__main__":
    main(); print("ok")
