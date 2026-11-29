"""Rider's-eye mockups of the fork entrances (flat-shaded perspective, boat eye height 1.7 blocks). Not renders of the real map.
Revision 2: the EASY bay is the wide, straight-on bay in the CENTRE of the split, big letters H / M / E on every banner."""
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
        self.items.append((zc + 0.01, [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)], s))
        self.items.append((zc - 0.02, [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)], c))
        if x0 > 0: self.items.append((zc, [(x0, y0, z0), (x0, y0, z1), (x0, y1, z1), (x0, y1, z0)], s))
        if x1 < 0: self.items.append((zc, [(x1, y0, z0), (x1, y0, z1), (x1, y1, z1), (x1, y1, z0)], s))
        if y1 < EYE: self.items.append((zc, [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)], t))
        else: self.items.append((zc, [(x0, y0, z0), (x1, y0, z0), (x1, y0, z1), (x0, y0, z1)], t))
    def stripe_board(self, x0, x1, y0, y1, z, c1, c2, n=6, diag=1.5):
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


def lane(cam, xc, w, z0, z1, col, steps=24):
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


def letter_board(cam, texts, x0, x1, y0, y1, z, ch, col, fg=(255, 255, 255)):
    """Flat banner facing the rider; the big letter is drawn after the 3D pass (texts collects what to draw)."""
    cam.quad([(x0 - .25, y0 - .25, z + .02), (x1 + .25, y0 - .25, z + .02), (x1 + .25, y1 + .25, z + .02), (x0 - .25, y1 + .25, z + .02)], (245, 245, 245), z + .02)
    cam.quad([(x0, y0, z), (x1, y0, z), (x1, y1, z), (x0, y1, z)], col, z)
    texts.append(((x0 + x1) / 2, (y0 + y1) / 2, z, (x1 - x0), (y1 - y0), ch, fg))


def stripes_board(cam, texts, x0, x1, y0, y1, z, c1, c2, ch, fg=(255, 255, 255), n=6):
    cam.stripe_board(x0, x1, y0, y1, z, c1, c2, n=n)
    texts.append(((x0 + x1) / 2, (y0 + y1) / 2, z, (x1 - x0), (y1 - y0), ch, fg))


def draw_letters(cam, d, texts):
    for (x, y, z, w, h, ch, fg) in texts:
        px, py = cam.p(x, y, z); zz = max(0.4, z + 26.0)
        sz = int(min(w * 0.7 if len(ch) == 1 else w * 0.42, h * 1.05) * FOC / zz)
        if sz < 10: continue
        f = font(sz, True); box = d.textbbox((0, 0), ch, font=f)
        d.text((px - (box[0] + box[2]) / 2, py - (box[1] + box[3]) / 2), ch, font=f, fill=(15, 15, 20), stroke_width=max(3, sz // 12), stroke_fill=fg)


def banks_and_trees(cam, xl, xr, n):
    for k in range(n):
        z = 12 + k * 14
        cam.box(xl, xl + 3, 0, 2, z, z + 6, DIRT); cam.box(xl - 4, xl + 1, 0, 11 + (k % 3), z, z + 5, LEAF)
        cam.box(xr, xr + 3, 0, 2, z, z + 6, DIRT); cam.box(xr + 2, xr + 7, 0, 10 + (k % 4), z + 2, z + 7, LEAF)


def island(cam, x0, x1, z0, z1, trees):
    cam.box(x0, x1, 0, 1.0, z0, z1, GRASS, top=(100, 160, 74), side=DIRT)
    for (x, z, h) in trees:
        cam.box(x - .4, x + .4, 0, h, z, z + .8, (88, 62, 36)); cam.box(x - 2, x + 2, h - 1.5, h + 2, z - 1.2, z + 2, LEAF)


def scene_two_way():
    """Easy = the wide lane straight on in the centre bay (big E); hard = the narrow side bay on the right (big H)."""
    im = Image.new("RGB", (W, H)); d = ImageDraw.Draw(im); sky(d)
    d.rectangle([0, int(H * 0.46), W, H], fill=GRASS)
    cam = Cam(d); texts = []
    lane(cam, lambda z: 0, lambda z: 38, -22, 30, ICE)
    lane(cam, lambda z: -0.12 * max(0, z - 30), lambda z: 19, 30, 150, ICE)
    lane(cam, lambda z: 16.5 + 0.34 * max(0, z - 30), lambda z: 11, 30, 150, ICE)
    for k in range(0, 18):
        z = 32 + k * 6
        cam.box(-9.8 - 0.12 * (z - 30) - 1, -9.8 - 0.12 * (z - 30), 0, .5, z, z + 3, LIME if k % 2 == 0 else WHITE)
        cam.box(9.4 - 0.12 * (z - 30), 10.4 - 0.12 * (z - 30), 0, .5, z, z + 3, LIME if k % 2 == 0 else WHITE)
        cam.box(10.2 + 0.34 * (z - 30), 11.2 + 0.34 * (z - 30), 0, .5, z, z + 3, RED if k % 2 == 0 else WHITE)
    island(cam, 10.2, 12.2, 30, 70, ((11, 44, 5), (11.3, 58, 6)))
    banks_and_trees(cam, -30, 34, 10)
    for x in (-19.5, 11.2, 25): cam.box(x - .6, x + .6, 0, 8.4, 18, 19.2, DARK)
    cam.box(-20, 25.6, 7.4, 8.4, 18, 19.2, DARK)
    letter_board(cam, texts, -9.0, 9.0, 3.0, 7.2, 17.6, "E", (40, 150, 70), (170, 255, 120))
    stripes_board(cam, texts, 12.2, 24.0, 3.0, 7.2, 17.6, RED, WHITE, "H", (190, 30, 30))
    pole(cam, -9, 24, LIME, WHITE); pole(cam, 8.5, 24, LIME, WHITE); pole(cam, 13, 24, RED, WHITE); pole(cam, 23, 24, RED, WHITE)
    hazard_panel(cam, 18, 25, 62); pole(cam, 27, 88, RED, WHITE, 3.5); cam.box(21, 30, 2.9, 3.2, 88, 89, RED)
    hazard_panel(cam, 28, 35, 112)
    for z in (62, 80, 98): cam.box(20, 26, 0.02, 0.06, z, z + 6, YEL)
    cam.render(); draw_letters(cam, d, texts)
    return im


def scene_three_way():
    """Gantry 1: E in the centre bay (big) and one bay on the right marked H M (the shortcuts). Gantry 2, further on in the shortcut: H | M."""
    im = Image.new("RGB", (W, H)); d = ImageDraw.Draw(im); sky(d)
    d.rectangle([0, int(H * 0.46), W, H], fill=GRASS)
    cam = Cam(d); texts = []
    lane(cam, lambda z: 0, lambda z: 40, -22, 28, ICE)
    lane(cam, lambda z: -0.14 * max(0, z - 28), lambda z: 19, 28, 150, ICE)
    ZS = 46
    lane(cam, lambda z: 17 + 0.12 * max(0, z - 28), lambda z: 14, 28, ZS, ICE)
    xs = 17 + 0.12 * (ZS - 28)
    lane(cam, lambda z: xs - 6.5 - 0.10 * max(0, z - ZS), lambda z: 9, ZS, 150, ICE)
    lane(cam, lambda z: xs + 6.5 + 0.22 * max(0, z - ZS), lambda z: 11, ZS, 150, ICE)
    for k in range(0, 18):
        z = 30 + k * 6
        cam.box(-9.8 - 0.14 * (z - 28) - 1, -9.8 - 0.14 * (z - 28), 0, .5, z, z + 3, LIME if k % 2 == 0 else WHITE)
        cam.box(9.4 - 0.14 * (z - 28), 10.4 - 0.14 * (z - 28), 0, .5, z, z + 3, LIME if k % 2 == 0 else WHITE)
    island(cam, 10.0, 12.2, 28, 72, ((11, 40, 5), (11.2, 55, 6)))
    banks_and_trees(cam, -32, 40, 10)
    for x in (-19.5, 11.2, 30): cam.box(x - .6, x + .6, 0, 8.4, 16, 17.2, DARK)
    cam.box(-20, 30.6, 7.4, 8.4, 16, 17.2, DARK)
    letter_board(cam, texts, -9.0, 9.0, 3.0, 7.2, 15.6, "E", (40, 150, 70), (170, 255, 120))
    letter_board(cam, texts, 13.0, 29.0, 3.4, 6.8, 15.6, "H  M", (60, 60, 70), (255, 255, 255))
    for x, c in ((-9, LIME), (8.5, LIME), (13, RED), (29, ORG)): pole(cam, x, 22, c, WHITE)
    for x in (10.2, 25.8): cam.box(x - .4, x + .4, 0, 5.8, ZS, ZS + .8, DARK)
    cam.box(9.9, 26.1, 5.0, 5.8, ZS, ZS + .8, DARK)
    stripes_board(cam, texts, 10.8, 17.6, 2.2, 4.9, ZS - .4, RED, WHITE, "H", (190, 30, 30), n=4)
    stripes_board(cam, texts, 18.4, 25.2, 2.2, 4.9, ZS - .4, ORG, DARK, "M", (255, 160, 20), n=4)
    hazard_panel(cam, 8.5, 14, 100); cam.stripe_board(24, 28, 0, 2.0, 96, ORG, DARK, n=3)
    cam.render(); draw_letters(cam, d, texts)
    return im


def label(im, title, notes):
    d = ImageDraw.Draw(im); d.rectangle([0, 0, W, 64], fill=(14, 18, 28)); d.text((14, 8), title, font=font(26, True), fill=(255, 255, 255))
    d.text((14, 40), "Mockup (flat-shaded, not a render of the map): what a rider sees about 20 blocks before the split.", font=font(13), fill=(190, 200, 220))
    y = H - 24 * len(notes) - 14
    d.rectangle([0, y - 8, W, H], fill=(14, 18, 28))
    for i, (col, tx) in enumerate(notes): d.text((14, y + i * 24), tx, font=font(17, True), fill=col)
    return im


def main():
    a = label(scene_two_way(), "FORK ENTRANCE, TWO LANES (F1, F4): EASY IN THE MIDDLE", [
        ((130, 235, 120), "CENTRE: big green E over the widest bay, straight on, no props. It reads as 'the road' and sweeps away in a gentle arc."),
        ((240, 100, 100), "RIGHT: red/white H over a narrow side bay with hazard panels in view. All the tight turns and every trap are down there.")])
    b = label(scene_three_way(), "FORK ENTRANCE, THREE LANES (F3): EASY IN THE MIDDLE, THEN H | M", [
        ((130, 235, 120), "Gantry 1: green E over the centre bay (widest, straight on). The right bay is marked H M = shortcuts."),
        ((255, 190, 90), "Gantry 2, a little further on inside the shortcut: H (red/white, left) and M (orange/black, right). One letter per lane at every split.")])
    os.makedirs(OUT, exist_ok=True)
    a.save(os.path.join(OUT, "04_rider_fork_two_way.png")); b.save(os.path.join(OUT, "04_rider_fork_three_way.png"))


if __name__ == "__main__":
    main(); print("ok")
