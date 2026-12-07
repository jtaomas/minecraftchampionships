"""Preview of the hatch start of TSF tunnel 2 / 3 (tsf_hatch_start.py, owner 2026-12-07), for the owner.
  python -E tsf_render_hatch_start.py <N> <out.png>
Top row: top-down of the hatch floor layer (y F) and of the standing layer (y F + 1); bottom row: side slice along the flight (+z) through
the seam, and a front slice across (x) through the middle of the standing grid. Real block colours (rough), plus:
blue outline = racer standing grid (start strip), orange outline = hatch cells that slide open at GO, cyan = glass ring (gone at GO),
pale blue = empty cave / air.
"""
import sys, os, json, hashlib
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
sys.path.insert(0, os.path.join(ROOT, "_candidates", "tools"))
import numpy as np, mca2tg
from PIL import Image, ImageDraw

N = int(sys.argv[1]); OUTP = sys.argv[2]
D = os.path.join(ROOT, "plugins", "McmRace", "imported", "tsf_tunnel%d" % N)
hs = json.load(open(os.path.join(HERE, "tsf_t%d_hatch_start.json" % N)))
F = hs["floor_y"]; B = hs["tube_bottom"]; strip = hs["strip"]; pit = hs["pit"]; dfl = hs["drop_floor"]
pts, names = mca2tg.read_mcmi(os.path.join(D, "blocks.mcmi.gz"))
K = {"stone": (125, 125, 125), "cyan_terracotta": (76, 83, 83), "quartz_block": (235, 229, 222), "iron_block": (215, 215, 215),
     "red_terracotta": (143, 61, 46), "polished_andesite": (140, 142, 141), "smooth_stone": (165, 165, 165), "sea_lantern": (170, 235, 225),
     "piston": (150, 125, 85), "coal_block": (20, 20, 20), "yellow_terracotta": (186, 133, 35), "andesite": (136, 136, 137),
     "diorite": (195, 195, 195), "clay": (160, 166, 179), "black_terracotta": (37, 22, 16), "granite": (149, 103, 85)}
def col(n):
    b = n.split("[")[0].split(":")[-1]
    if b in ("air", "cave_air", "void_air"): return None
    for k in sorted(K, key=len, reverse=True):
        if b.startswith(k): return K[k]
    h = hashlib.md5(b.encode()).digest(); return (h[0] // 2 + 60, h[1] // 2 + 60, h[2] // 2 + 60)
lut = [col(n) for n in names]
X0, X1 = pit[0] - 14, pit[2] + 14; Z0, Z1 = pit[1] - 12, pit[3] + 30; YL, YH = B - 30, F + 10
k = (pts[:, 0] >= X0) & (pts[:, 0] <= X1) & (pts[:, 2] >= Z0) & (pts[:, 2] <= Z1) & (pts[:, 1] >= YL) & (pts[:, 1] <= YH)
C = {(x, y, z): lut[p] for x, y, z, p in pts[k].tolist() if lut[p] is not None}
openc = {(x, z) for r in dfl for x in range(r[0], r[3] + 1) for z in range(r[2], r[5] + 1)}
S = 9; AIR = (214, 236, 250)

def topdown(y, label):
    W = (Z1 - Z0 + 1) * S; H = (X1 - X0 + 1) * S
    im = Image.new("RGB", (W + 60, H + 50), (255, 255, 255)); dr = ImageDraw.Draw(im); dr.text((50, 4), label, fill=(0, 0, 0))
    for x in range(X0, X1 + 1):
        for z in range(Z0, Z1 + 1):
            c = C.get((x, y, z), AIR); px = 50 + (z - Z0) * S; py = 20 + (X1 - x) * S
            if y == F + 1 and strip[0] - 1 <= x <= strip[3] + 1 and strip[2] - 1 <= z <= strip[5] + 1 and not (strip[0] <= x <= strip[3] and strip[2] <= z <= strip[5]) and c == AIR:
                c = (60, 200, 230)
            dr.rectangle([px, py, px + S - 1, py + S - 1], fill=c)
            if y == F and (x, z) in openc: dr.rectangle([px, py, px + S - 1, py + S - 1], outline=(255, 140, 0))
    a = (50 + (strip[2] - Z0) * S, 20 + (X1 - strip[3]) * S); b = (50 + (strip[5] - Z0 + 1) * S, 20 + (X1 - strip[0] + 1) * S)
    dr.rectangle([a, b], outline=(40, 40, 230), width=2)
    for z in range((Z0 // 10 + 1) * 10, Z1 + 1, 10): dr.text((50 + (z - Z0) * S, H + 24), "z%d" % z, fill=(0, 0, 0))
    for x in range((X0 // 10 + 1) * 10, X1 + 1, 10): dr.text((4, 20 + (X1 - x) * S), "x%d" % x, fill=(0, 0, 0))
    dr.text((50, H + 36), "flight runs left to right (+z); x drawn increasing upward", fill=(0, 0, 0))
    return im

def slice_(axis, fixed, label):
    lo, hi = (Z0, Z1) if axis == "z" else (X0, X1)
    W = (hi - lo + 1) * S; H = (YH - YL + 1) * S
    im = Image.new("RGB", (W + 60, H + 40), (255, 255, 255)); dr = ImageDraw.Draw(im); dr.text((50, 4), label, fill=(0, 0, 0))
    for h in range(lo, hi + 1):
        for y in range(YL, YH + 1):
            p = (fixed, y, h) if axis == "z" else (h, y, fixed)
            c = C.get(p, AIR); px = 50 + (h - lo) * S; py = 20 + (YH - y) * S
            dr.rectangle([px, py, px + S - 1, py + S - 1], fill=c)
            if y == F and (p[0], p[2]) in openc: dr.rectangle([px, py, px + S - 1, py + S - 1], outline=(255, 140, 0), width=2)
            if strip[1] <= y <= strip[4] and strip[0] <= p[0] <= strip[3] and strip[2] <= p[2] <= strip[5]:
                dr.rectangle([px + 2, py + 2, px + S - 3, py + S - 3], fill=(60, 80, 240))
    for y in range((YL // 5 + 1) * 5, YH + 1, 5): dr.text((6, 20 + (YH - y) * S), "y%d" % y, fill=(0, 0, 0))
    for h in range((lo // 10 + 1) * 10, hi + 1, 10): dr.text((50 + (h - lo) * S, H + 24), "%s%d" % (axis, h), fill=(0, 0, 0))
    return im

cx = int(hs["seam"]); cz = (strip[2] + strip[5]) // 2
a = topdown(F, "TOP-DOWN hatch floor y %d (orange outline = slides open at GO, from the seam x %.0f outward)" % (F, hs["seam"]))
b = topdown(F + 1, "TOP-DOWN standing layer y %d (blue box = 130 standing spots, cyan = glass ring removed at GO)" % (F + 1))
c = slice_("z", cx, "SIDE slice x = %d (flight left to right): silo, hatch y %d, tube down to y %d, start cave below" % (cx, F, B))
d = slice_("x", cz, "FRONT slice z = %d (looking along +z)" % cz)
Wt = max(a.width + b.width, c.width + d.width) + 30
img = Image.new("RGB", (Wt, 60 + max(a.height, b.height) + max(c.height, d.height) + 20), (255, 255, 255)); dr = ImageDraw.Draw(img)
dr.text((10, 8), "Terra Swoop Force tunnel %d - new start: tunnel 1's sliding hatch copied in (owner 2026-12-07). Map by Noxcrew." % N, fill=(0, 0, 0))
dr.text((10, 24), "hatch floor y %d, tube y %d..%d, standing grid %d x %d = %d spots (spawn-step 1.0, 40 racers), ceiling y %d"
        % (F, B, F - 1, strip[3] - strip[0] + 1, strip[5] - strip[2] + 1, (strip[3] - strip[0] + 1) * (strip[5] - strip[2] + 1), F + 8), fill=(0, 0, 0))
img.paste(a, (0, 50)); img.paste(b, (a.width + 20, 50))
y2 = 50 + max(a.height, b.height) + 10; img.paste(c, (0, y2)); img.paste(d, (c.width + 20, y2))
img.save(OUTP); print("wrote", OUTP, img.size)
