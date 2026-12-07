"""Before / after previews of the TSF seals (tsf_seal.py, owner 2026-12-07 "plug the holes").
  python -E tsf_render_seal.py <N>        -> game-plugins/Race/previews/tsf_t<N>_sealed_<k>.png, one per seal
"Before" = the current blocks with tsf_t<N>_seal_undo.json put back; "after" = the current blocks (run after tsf_seal.py --write).
Per seal: left = before, right = after; top row = side slice along the opening through its middle (the cave the racers fly in is
pale blue when reachable from the start, white = closed / dead space), bottom row = the mouth plane face-on.
Magenta outline = sealed cells. Real block colours (rough).
"""
import sys, os, re, json, hashlib
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
sys.path.insert(0, os.path.join(ROOT, "_candidates", "tools"))
import numpy as np, mca2tg
from PIL import Image, ImageDraw

N = int(sys.argv[1])
D = os.path.join(ROOT, "plugins", "McmRace", "imported", "tsf_tunnel%d" % N)
OUTD = os.path.join(HERE, "..", "..", "previews")
SJ = json.load(open(os.path.join(HERE, "tsf_t%d_seal.json" % N)))
UNDO = json.load(open(os.path.join(HERE, "tsf_t%d_seal_undo.json" % N)))["cells"]
SEALED = {tuple(c[:3]) for c in UNDO}
K = {"stone": (125, 125, 125), "cyan_terracotta": (76, 83, 83), "quartz": (235, 229, 222), "iron_block": (215, 215, 215),
     "red_terracotta": (143, 61, 46), "polished_andesite": (140, 142, 141), "smooth_stone": (165, 165, 165), "sea_lantern": (170, 235, 225),
     "coal_block": (20, 20, 20), "yellow_terracotta": (186, 133, 35), "andesite": (136, 136, 137), "black_terracotta": (37, 22, 16),
     "gold_block": (240, 200, 50), "iron_bars": (180, 180, 200), "black_concrete": (8, 10, 15), "dirt": (134, 96, 67), "granite": (149, 103, 85),
     "diorite": (195, 195, 195), "clay": (160, 166, 179), "water": (40, 80, 230), "lava": (250, 100, 0), "terracotta": (152, 94, 67)}
OPEN_RE = re.compile(r"air$|^light$|grass|fern|flower|torch|carpet|button|sign|banner|vine|lichen|rail|lever|plate|^snow$")
def short(n): return n.split("[")[0].split(":")[-1]
def col(n):
    b = short(n)
    if b in ("air", "cave_air", "void_air"): return None
    for k in sorted(K, key=len, reverse=True):
        if b.startswith(k): return K[k]
    h = hashlib.md5(b.encode()).digest(); return (h[0] // 2 + 60, h[1] // 2 + 60, h[2] // 2 + 60)

after = {}
pts, names = mca2tg.read_mcmi(os.path.join(D, "blocks.mcmi.gz"))
before_over = {tuple(c[:3]): c[3] for c in UNDO}
S = 7; AIR = (214, 236, 250); DEAD = (250, 250, 250)


def grid(lo, hi):
    k = np.all((pts[:, :3] >= lo) & (pts[:, :3] <= hi), axis=1)
    A = {(x, y, z): names[p] for x, y, z, p in pts[k].tolist()}
    B = dict(A)
    for c, n in before_over.items():
        if all(lo[i] <= c[i] <= hi[i] for i in range(3)):
            if n is None: B.pop(c, None)
            else: B[c] = n
    return B, A


def reach(G, lo, hi, seeds):
    """open cells reachable (6-neighbour, inside the box) from seeds - to tint the flyable cave"""
    op = lambda c: c not in G or OPEN_RE.search(short(G[c]))
    st = [s for s in seeds if op(s)]; seen = set(st)
    while st:
        c = st.pop()
        for d in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
            q = (c[0] + d[0], c[1] + d[1], c[2] + d[2])
            if q in seen or not all(lo[i] <= q[i] <= hi[i] for i in range(3)) or not op(q): continue
            seen.add(q); st.append(q)
    return seen


def panel(G, R, cells_fn, W, H, label, axes):
    im = Image.new("RGB", (W * S + 60, H * S + 40), "white"); dr = ImageDraw.Draw(im); dr.text((50, 3), label, fill=(0, 0, 0))
    for i in range(W):
        for j in range(H):
            c = cells_fn(i, j); n = G.get(c); k = col(n) if n else None
            if k is None: k = AIR if c in R else DEAD
            px = 50 + i * S; py = 18 + (H - 1 - j) * S
            dr.rectangle([px, py, px + S - 1, py + S - 1], fill=k)
            if c in SEALED and G is not None and n and c in SEALED_AFTER: dr.rectangle([px, py, px + S - 1, py + S - 1], outline=(255, 0, 255))
    (ha, h0), (va, v0) = axes
    for i in range(0, W, 10): dr.text((50 + i * S, H * S + 22), "%s%d" % (ha, h0 + i), fill=(0, 0, 0))
    for j in range(0, H, 10): dr.text((2, 18 + (H - 1 - j) * S), "%s%d" % (va, v0 + j), fill=(0, 0, 0))
    return im


SEALED_AFTER = SEALED
for si, s in enumerate(SJ["seals"]):
    ax = "xyz".index(s["axis"]); lo_, hi_ = s["box"]
    c = [(lo_[i] + hi_[i]) // 2 for i in range(3)]
    # side slice: fixed x (axis y or z) -> horizontal z, vertical y; window along the opening +-40 around the seal
    span = 45
    if ax == 1:   # shaft: x fixed, z horizontal, y vertical
        lo = np.array([c[0], c[1] - span, lo_[2] - 25]); hi = np.array([c[0], c[1] + span, hi_[2] + 25])
    else:         # tube along z: x fixed, z horizontal, y vertical
        lo = np.array([c[0], lo_[1] - 14, c[2] - span]); hi = np.array([c[0], hi_[1] + 14, c[2] + span])
    flo = lo.copy(); fhi = hi.copy()
    # face slice: the mouth plane (last plane of the seal)
    m = s["planes"][-1]
    if ax == 1: f_lo = np.array([lo_[0] - 12, m, lo_[2] - 12]); f_hi = np.array([hi_[0] + 12, m, hi_[2] + 12])
    else: f_lo = np.array([lo_[0] - 10, lo_[1] - 10, m]); f_hi = np.array([hi_[0] + 10, hi_[1] + 10, m])
    big_lo = np.minimum(flo, f_lo) - np.array([20, 20, 20]); big_hi = np.maximum(fhi, f_hi) + np.array([20, 20, 20])
    Bb, Ba = grid(big_lo, big_hi)
    # cave seed: one step past the mouth on the cave side
    d = 1 if (ax == 2 or s["planes"][-1] < s["planes"][0]) else 1
    cave = list(c); cave[ax] = s["planes"][-1] + (1 if (ax == 2) else (-1 if s["planes"][-1] < s["planes"][0] else 1))
    seeds = [tuple(cave)] + [tuple(np.array(cave) + np.array(o)) for o in ((1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1), (0, 1, 0), (0, -1, 0))]
    Rb = reach(Bb, big_lo, big_hi, seeds); Ra = reach(Ba, big_lo, big_hi, seeds)
    Wz = int(hi[2] - lo[2] + 1); Hy = int(hi[1] - lo[1] + 1)
    side = lambda i, j: (int(c[0]), int(lo[1] + j), int(lo[2] + i))
    Wf = int(f_hi[0] - f_lo[0] + 1); Hf = int((f_hi[2] - f_lo[2] + 1) if ax == 1 else (f_hi[1] - f_lo[1] + 1))
    face = (lambda i, j: (int(f_lo[0] + i), m, int(f_lo[2] + j))) if ax == 1 else (lambda i, j: (int(f_lo[0] + i), int(f_lo[1] + j), m))
    fax = (("x", int(f_lo[0])), ("z", int(f_lo[2]))) if ax == 1 else (("x", int(f_lo[0])), ("y", int(f_lo[1])))
    p1 = panel(Bb, Rb, side, Wz, Hy, "BEFORE side slice x=%d" % c[0], (("z", int(lo[2])), ("y", int(lo[1]))))
    p2 = panel(Ba, Ra, side, Wz, Hy, "AFTER side slice x=%d (magenta = sealed)" % c[0], (("z", int(lo[2])), ("y", int(lo[1]))))
    p3 = panel(Bb, Rb, face, Wf, Hf, "BEFORE mouth plane %s=%d" % (s["axis"], m), fax)
    p4 = panel(Ba, Ra, face, Wf, Hf, "AFTER mouth plane %s=%d" % (s["axis"], m), fax)
    Wt = max(p1.width + p2.width, p3.width + p4.width) + 30
    img = Image.new("RGB", (Wt, 70 + max(p1.height, p2.height) + max(p3.height, p4.height)), "white"); dr = ImageDraw.Draw(img)
    dr.text((10, 8), "Terra Swoop Force tunnel %d - seal %d: %s (tsf_seal.py, owner 2026-12-07 'plug the holes'). Map by Noxcrew." % (N, si + 1, s["name"]), fill=(0, 0, 0))
    dr.text((10, 24), "%d cells in %s planes %s: %s. Pale blue = open cave reachable from the cave side, white = closed / dead space."
            % (s["cells"], s["axis"], s["planes"], ", ".join("%s %d" % kv for kv in s["blocks"].items())), fill=(0, 0, 0))
    img.paste(p1, (0, 44)); img.paste(p2, (p1.width + 20, 44))
    y2 = 44 + max(p1.height, p2.height) + 6; img.paste(p3, (0, y2)); img.paste(p4, (p3.width + 20, y2))
    slug = "tube" if "tube" in s["name"] else ("upshaft" if "up-shaft" in s["name"] else "pit")
    out = os.path.normpath(os.path.join(OUTD, "tsf_t%d_sealed_%s.png" % (N, slug)))
    img.save(out); print("wrote", out, img.size)
