"""Side + front view of the raised start of TSF tunnel 2 / 3 (owner 2026-12-07, tsf_high_start.py), for the owner.
  python -E tsf_render_start_side.py <N> <out.png>
Left: slice along the flight (z) through the middle of the start grid; right: slice across (x) through its middle row.
Grey = original rock / blocks, light = empty cave, orange = the sliding start floor, cyan = glass barrier (gone at GO),
blue = racer standing space (start strip), dashed red = where the floor was before (pod-roof height).
"""
import sys, os, json
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
sys.path.insert(0, os.path.join(ROOT, "_candidates", "tools"))
import numpy as np, mca2tg
from PIL import Image, ImageDraw

N = int(sys.argv[1]); OUTP = sys.argv[2]
D = os.path.join(ROOT, "plugins", "McmRace", "imported", "tsf_tunnel%d" % N)
pts, names = mca2tg.read_mcmi(os.path.join(D, "blocks.mcmi.gz"))
Y = open(os.path.join(D, "map.yml"), encoding="utf-8").read().splitlines()
def yget(key):
    l = [l for l in Y if l.strip().startswith(key + ":")]
    return json.loads(l[0].split(":", 1)[1].split("#")[0]) if l else None
strip = yget("strip"); dfl = yget("drop-floor"); bar = yget("barrier") or []
hs = json.load(open(os.path.join(HERE, "tsf_t%d_high_start.json" % N)))
F = hs["floor_y"]; F0 = hs["old_floor_y"]
cx = (strip[0] + strip[3]) // 2; cz = (strip[2] + strip[5]) // 2
YL, YH = 196, 237; ZL, ZH = -12, 48; XL, XH = -8, 60
S = 10
solid = set(map(tuple, pts[(pts[:, 1] >= YL) & (pts[:, 1] <= YH)][:, :3].tolist()))
barset = {(x, y, z) for b in bar for x in range(b[0], b[3] + 1) for y in range(b[1], b[4] + 1) for z in range(b[2], b[5] + 1)}
floorset = {(x, y, z) for b in dfl for x in range(b[0], b[3] + 1) for y in range(b[1], b[4] + 1) for z in range(b[2], b[5] + 1)}

def panel(horiz, fixed, lo, hi, label):
    W = (hi - lo + 1) * S; H = (YH - YL + 1) * S
    im = Image.new("RGB", (W + 60, H + 60), (255, 255, 255)); dr = ImageDraw.Draw(im)
    dr.text((50, 4), label, fill=(0, 0, 0))
    for h in range(lo, hi + 1):
        for y in range(YL, YH + 1):
            p = (h, y, fixed) if horiz == "x" else (fixed, y, h)
            c = (120, 120, 120) if p in solid else (236, 230, 214)
            if p in floorset: c = (255, 150, 0)
            if p in barset: c = (60, 200, 230)
            if strip[1] <= y <= strip[4] and (strip[0] <= p[0] <= strip[3]) and (strip[2] <= p[2] <= strip[5]): c = (90, 110, 240)
            px = 50 + (h - lo) * S; py = 20 + (YH - y) * S
            dr.rectangle([px, py, px + S - 1, py + S - 1], fill=c)
    yy = 20 + (YH - F0) * S
    for xx in range(50, 50 + W, 12): dr.line([xx, yy, xx + 6, yy], fill=(220, 0, 0), width=2)
    dr.text((52, yy + 2), "old floor y %d" % F0, fill=(200, 0, 0))
    for y in range(YL, YH + 1, 5): dr.text((8, 20 + (YH - y) * S), "y%d" % y, fill=(0, 0, 0))
    for h in range((lo // 10 + 1) * 10, hi + 1, 10): dr.text((50 + (h - lo) * S, H + 24), "%s%d" % (horiz, h), fill=(0, 0, 0))
    return im

a = panel("z", cx, ZL, ZH, "SIDE (flight runs left to right, +z), slice x = %d" % cx)
b = panel("x", cz, XL, XH, "FRONT (looking along +z), slice z = %d" % cz)
img = Image.new("RGB", (a.width + b.width + 20, max(a.height, b.height) + 90), (255, 255, 255))
img.paste(a, (0, 70)); img.paste(b, (a.width + 20, 70)); dr = ImageDraw.Draw(img)
dr.text((10, 6), "Terra Swoop Force tunnel %d - raised start (owner 2026-12-07: as high as the start cave allows). Map by Noxcrew." % N, fill=(0, 0, 0))
dr.text((10, 22), "floor y %d (was %d, +%d); grid %d x %d = %d racers at spawn-step 1.0 (strip x %d..%d z %d..%d); %d empty blocks above the floor (lowest ceiling block y %d)"
        % (F, F0, F - F0, strip[3] - strip[0] + 1, strip[5] - strip[2] + 1, hs["cells"], strip[0], strip[3], strip[2], strip[5], hs["headroom"], hs["ceiling_y"]), fill=(0, 0, 0))
dr.text((10, 38), "orange = sliding start floor (opens along z from z %d at GO)   blue = racer standing space   cyan = glass barrier (removed at GO)   grey = original blocks   dashed red = old floor height"
        % strip[2], fill=(0, 0, 0))
img.save(OUTP)
print("wrote", OUTP, img.size)
