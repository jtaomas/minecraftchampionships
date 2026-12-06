"""Top-down picture of a rebuilt TSF tunnel (local map coords, flight left to right = +z), for the owner.
  python -E tsf_render_topdown.py <N> <final_check.json> <out.png>
<final_check.json> is tsf_leak_check.py --json output (its *_inside.npz holds the reachable cave, its "plugs" the added blocks are
taken from the --plug run json given as 4th arg if any).
"""
import sys, os, json
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
sys.path.insert(0, os.path.join(ROOT, "_candidates", "tools"))
import numpy as np, mca2tg
from PIL import Image, ImageDraw

N = int(sys.argv[1]); FJ = sys.argv[2]; OUTP = sys.argv[3]; PJ = sys.argv[4] if len(sys.argv) > 4 else None
D = os.path.join(ROOT, "plugins", "McmRace", "imported", "tsf_tunnel%d" % N)
pts, names = mca2tg.read_mcmi(os.path.join(D, "blocks.mcmi.gz"))
fj = json.load(open(FJ)); z = np.load(os.path.splitext(FJ)[0] + "_inside.npz"); top = z["top"]; mn = z["mn"]
plugs = json.load(open(PJ)).get("plugs", []) if PJ else []
Y = open(os.path.join(D, "map.yml"), encoding="utf-8").read().splitlines()
def yget(key):
    l = [l for l in Y if l.strip().startswith(key + ":")]
    return json.loads(l[0].split(":", 1)[1].split("#")[0]) if l else None
strip = yget("strip"); lap = yget("lap-line"); pb = yget("play-bounds"); dfl = yget("drop-floor") or []
cps = [json.loads(l.strip()[2:]) for l in Y if l.strip().startswith("- {\"order\"")]

X0, X1 = pb[0] - 4, pb[3] + 4; Z0, Z1 = min(pb[2], 0) - 4, pb[5] + 4
S = 2; SEG = 500                                   # px per block, z blocks per strip
segs = list(range(Z0, Z1 + 1, SEG)); H = (X1 - X0 + 1) * S; W = SEG * S
img = Image.new("RGB", (W + 70, 120 + len(segs) * (H + 40)), (255, 255, 255)); dr = ImageDraw.Draw(img)
dr.text((10, 8), "Terra Swoop Force tunnel %d, REBUILT whole from the original world (top-down, local map coords; flight runs left to right, +z)" % N, fill=(0, 0, 0))
dr.text((10, 24), "x drawn increasing upward (facing +z, -x is the racer's RIGHT = down). %d blocks. play-bounds %s" % (len(pts), pb), fill=(0, 0, 0))
leg = [((26, 26, 30), "void (no block)"), ((120, 120, 120), "original shell / rock"), ((236, 222, 178), "reachable cave air (tsf_leak_check)"),
       ((220, 30, 30), "plug block added over a pin hole in the original shell"), ((40, 40, 230), "start (racers on the hatch / floor)"),
       ((255, 150, 0), "sliding drop floor"), ((0, 160, 0), "checkpoint gate"), ((0, 0, 0), "finish (lap line)"), ((200, 0, 200), "play-bounds")]
for i, (c, t) in enumerate(leg):
    x = 10 + (i % 3) * 330; y = 44 + (i // 3) * 16
    dr.rectangle([x, y, x + 10, y + 10], fill=c); dr.text((x + 16, y), t, fill=(0, 0, 0))
col = np.zeros((X1 - X0 + 1, Z1 - Z0 + 1), np.uint8)       # 0 void, 1 block, 2 cave, 3 plug
q = pts[(pts[:, 0] >= X0) & (pts[:, 0] <= X1) & (pts[:, 2] >= Z0) & (pts[:, 2] <= Z1)]
col[q[:, 0] - X0, q[:, 2] - Z0] = 1
tx, tz = np.nonzero(top); tx = tx + mn[0]; tz = tz + mn[2]; k = (tx >= X0) & (tx <= X1) & (tz >= Z0) & (tz <= Z1)
col[tx[k] - X0, tz[k] - Z0] = 2
for p in plugs:
    if X0 <= p[0] <= X1 and Z0 <= p[2] <= Z1: col[p[0] - X0, p[2] - Z0] = 3
pal = np.array([(26, 26, 30), (120, 120, 120), (236, 222, 178), (220, 30, 30)], np.uint8)
def px(x, z, si): return (z - segs[si]) * S + 50, 100 + si * (H + 40) + (X1 - x) * S
for si, s0 in enumerate(segs):
    s1 = min(Z1, s0 + SEG - 1); a = pal[col[:, s0 - Z0:s1 - Z0 + 1]]            # [x, z, 3]
    a = np.repeat(np.repeat(a[::-1], S, 0), S, 1)
    oy = 100 + si * (H + 40); img.paste(Image.fromarray(a, "RGB"), (50, oy))
    dr.text((50, oy - 14), "local z %d .. %d" % (s0, s1), fill=(0, 0, 0))
    for xv in range((X0 // 20 + 1) * 20, X1 + 1, 20): dr.text((8, px(xv, s0, si)[1] - 6), "x%d" % xv, fill=(0, 0, 0))
    for zv in range((s0 // 50 + 1) * 50, s1 + 1, 50): dr.text((px(0, zv, si)[0] - 8, oy + H + 4), str(zv), fill=(0, 0, 0))
    def inseg(zv): return s0 <= zv <= s1
    def box(x0, z0, x1, z1, c, w=1, fill=None):
        if z1 < s0 or z0 > s1: return
        z0 = max(z0, s0); z1 = min(z1, s1)
        a_ = px(x1, z0, si); b_ = px(x0, z1, si); dr.rectangle([a_[0], a_[1], b_[0] + S, b_[1] + S], outline=c, width=w, fill=fill)
    for b in dfl: box(b[0], b[2], b[3], b[5], (255, 150, 0), 1, (255, 150, 0))
    box(strip[0], strip[2], strip[3], strip[5], (40, 40, 230), 2)
    box(pb[0], pb[2], pb[3], pb[5], (200, 0, 200), 1)
    for c in cps:
        g = c["gates"][0]["gate"]; zz = int(g["at"][1])
        if inseg(zz):
            x0 = int(g["at"][0] - g["width"] / 2); x1 = int(g["at"][0] + g["width"] / 2)
            a_ = px(x1, zz, si); b_ = px(x0, zz, si); dr.line([a_, b_], fill=(0, 160, 0), width=2)
    if lap and inseg(int(lap["at"][1])):
        zz = int(lap["at"][1]); x0 = int(lap["at"][0] - lap["width"] / 2); x1 = int(lap["at"][0] + lap["width"] / 2)
        a_ = px(x1, zz, si); b_ = px(x0, zz, si); dr.line([a_, b_], fill=(0, 0, 0), width=4); dr.text((a_[0] + 4, a_[1] - 12), "finish", fill=(0, 0, 0))
img.save(OUTP)
print("wrote", OUTP, img.size)
