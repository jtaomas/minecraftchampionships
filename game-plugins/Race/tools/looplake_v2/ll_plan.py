"""Draws the Loop Lake lap plan (hard / medium / easy lines, forks, lengths, checkpoints) on the island top view."""
import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
from PIL import Image, ImageDraw, ImageFont
import llgrid, ll_forks as F

HARD = (235, 50, 50); MED = (255, 176, 20); EASY = (70, 225, 110); SHARED = (245, 245, 250)
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "previews", "looplake_v2", "schematics")
def font(sz, bold=False):
    try: return ImageFont.truetype("C:/Windows/Fonts/%s.ttf" % ("arialbd" if bold else "arial"), sz)
    except Exception: return ImageFont.load_default()

def to_px(p, x1, z1, sc): return ((p[0] - x1) * sc, (p[1] - z1) * sc)

def line(d, P, col, w, x1, z1, sc, dash=None):
    pts = [to_px(p, x1, z1, sc) for p in P]
    if dash is None: d.line(pts, fill=col, width=w, joint="curve"); return
    on = True; acc = 0
    for a, b in zip(pts[:-1], pts[1:]):
        acc += math.hypot(b[0] - a[0], b[1] - a[1])
        if int(acc / dash) % 2 == 0: d.line([a, b], fill=col, width=w)

def water_mask(o, L):
    land, org = o["land"], o["org"]
    ix = np.clip(np.round(L[:, 0]).astype(int) - org[0], 0, land.shape[0] - 1); iz = np.clip(np.round(L[:, 1]).astype(int) - org[1], 0, land.shape[1] - 1)
    return ~land[ix, iz]

def letter(d, pos, ch, col, x1, z1, sc, size=15):
    px, py = to_px(pos, x1, z1, sc); r = size + 3
    d.ellipse([px - r, py - r, px + r, py + r], fill=(255, 255, 255), outline=col, width=4)
    d.text((px - size * 0.38, py - size * 0.7), ch, font=font(int(size * 1.35), True), fill=(15, 15, 20))

def checkpoints(o):
    """Shared checkpoints every ~140 blocks on the shared course, branch checkpoints (same number) in the middle of each line of a
    fork, a shared checkpoint 14 blocks after every rejoin. Returns list of dict(n, kind, pos, lines)."""
    HL = o["hard"]; cps = []; forks = o["forks"]
    segs = []   # (start index, end index, fork or None)
    pos = 0
    for f in forks:
        segs.append((pos, f["i0"], None)); segs.append((f["i0"], f["i1"], f)); pos = f["i1"]
    segs.append((pos, len(HL) - 1, None))
    n = 0
    for a, b, f in segs:
        if f is None:
            a2 = a + (14 if a > 0 else 40)
            L = b - a2
            k = max(1, int(round(L / 140.0))) if L > 90 else (1 if L > 40 else 0)
            for j in range(k):
                i = int(a2 + L * (j + 0.5) / k) if k > 1 or L > 90 else int(a2)
                n += 1; cps.append(dict(n=n, kind="shared", pos=HL[min(i, len(HL) - 1)]))
        else:
            n += 1
            cps.append(dict(n=n, kind="branch", pos=HL[(f["i0"] + f["i1"]) // 2], line="hard", fork=f["id"]))
            for key, nm in (("med_line", "medium"), ("easy_line", "easy")):
                L = f.get(key)
                if L is not None: cps.append(dict(n=n, kind="branch", pos=L[len(L) // 2], line=nm, fork=f["id"]))
            if False: pass
    return cps

def main():
    o = F.build(); g = o["g"]
    x1, z1, x2, z2 = -272, 100, 175, 560; sc = 2
    im = llgrid.top_view(g, x1, z1, x2, z2, scale=sc).convert("RGBA")
    dim = Image.new("RGBA", im.size, (20, 26, 40, 110)); im.alpha_composite(dim)
    ov = Image.new("RGBA", im.size, (0, 0, 0, 0)); d = ImageDraw.Draw(ov)
    HL = o["hard"]; clo = F.closure()
    line(d, clo, SHARED, 5, x1, z1, sc, dash=10)
    line(d, HL, HARD, 7, x1, z1, sc)
    for f in o["forks"]:
        if f["easy_line"] is not None:
            line(d, f["easy_line"], EASY, 8, x1, z1, sc)
            wm = water_mask(o, f["easy_line"])                       # ice causeway: white dashes on top
            for i in range(0, len(wm) - 6, 6):
                if wm[i:i + 6].all(): line(d, f["easy_line"][i:i + 4], (255, 255, 255), 2, x1, z1, sc)
        if f["med_line"] is not None: line(d, f["med_line"], MED, 6, x1, z1, sc)
        line(d, HL[f["i0"]:f["i1"] + 1], HARD, 9, x1, z1, sc)
    # shared parts drawn over in white edge to show they are the main course
    shared = []
    prev = 0
    for f in o["forks"]:
        shared.append(HL[prev:f["i0"] + 1]); prev = f["i1"]
    shared.append(HL[prev:])
    for S in shared: line(d, S, SHARED, 3, x1, z1, sc)
    im.alpha_composite(ov); d = ImageDraw.Draw(im)
    f_b = font(15, True); f_s = font(13); f_t = font(26, True)
    for c in checkpoints(o):
        px, py = to_px(c["pos"], x1, z1, sc)
        if c["kind"] == "shared":
            d.rectangle([px - 9, py - 9, px + 9, py + 9], fill=(255, 214, 40), outline=(20, 20, 20), width=2)
        else:
            col = {"hard": HARD, "medium": MED, "easy": EASY}[c["line"]]
            d.polygon([(px, py - 11), (px + 11, py), (px, py + 11), (px - 11, py)], fill=(255, 214, 40), outline=col)
            d.polygon([(px, py - 11), (px + 11, py), (px, py + 11), (px - 11, py)], outline=col, width=3)
        d.text((px - 5 * len(str(c["n"])), py - 8), str(c["n"]), font=f_s, fill=(20, 20, 20))
    for f in o["forks"]:
        for key, col, nm in (("easy_line", EASY, "E"), ("med_line", MED, "M")):
            L = f.get(key)
            if L is None: continue
            m = L[len(L) // 2]; px, py = to_px(m, x1, z1, sc); py += 30
            txt = "%s %d" % (nm, round(F.length(L)))
            d.rounded_rectangle([px - 34, py - 12, px + 34, py + 12], radius=5, fill=(15, 15, 20, 235), outline=col, width=2)
            d.text((px - 29, py - 10), txt, font=font(16, True), fill=col)
        mid = HL[(f["i0"] + f["i1"]) // 2]; px, py = to_px(mid, x1, z1, sc); py += 30
        d.rounded_rectangle([px - 34, py - 12, px + 34, py + 12], radius=5, fill=(15, 15, 20, 235), outline=HARD, width=2)
        d.text((px - 29, py - 10), "H %d" % round(f["Lh"]), font=font(16, True), fill=HARD)
        # signs: big letters over every lane right after the split (H / E at the first gantry, H / M at the second one)
        i0 = f["i0"]; Le = f["easy_line"]
        letter(d, HL[i0 + 34], "H", HARD, x1, z1, sc); letter(d, Le[min(len(Le) - 1, 40)], "E", EASY, x1, z1, sc)
        if f["med_line"] is not None:
            pk = f["med_peel"]; Lm = f["med_line"]
            letter(d, HL[pk + 26], "H", HARD, x1, z1, sc, 12); letter(d, Lm[min(len(Lm) - 1, (pk - i0) + 30)], "M", MED, x1, z1, sc, 12)
        # fork number at the entry, rejoin at the exit
        for idx, lab in ((f["i0"], f["id"]), (f["i1"], "rejoin")):
            px, py = to_px(HL[idx], x1, z1, sc)
            if lab == "rejoin":
                d.ellipse([px - 6, py - 6, px + 6, py + 6], outline=(255, 255, 255), width=2)
            else:
                d.rounded_rectangle([px - 54, py - 12, px - 20, py + 10], radius=6, fill=(255, 255, 255, 255)); d.text((px - 49, py - 10), lab, font=f_b, fill=(20, 20, 30))
                d.polygon([(px - 20, py - 4), (px - 20, py + 4), (px - 12, py)], fill=(255, 255, 255))
    # start / lap line
    sp = to_px((104, 399), x1, z1, sc)
    d.rectangle([sp[0] - 4, sp[1] - 24, sp[0] + 4, sp[1] + 24], fill=(255, 255, 255)); d.text((sp[0] - 60, sp[1] + 26), "LAP LINE / START", font=f_b, fill=(255, 255, 255))
    d.text((sp[0] - 90, sp[1] - 54), "loop back (shared)", font=f_s, fill=SHARED)
    # title + legend
    d.rectangle([0, 0, im.size[0], 66], fill=(14, 18, 28, 255))
    d.text((14, 8), "LOOP LAKE, revision 2 - one lap, four shortcut forks (schematic)", font=f_t, fill=(255, 255, 255))
    d.text((14, 42), "Numbers = centre-line blocks, split gantry to rejoin ring. H = existing track (hard, trapped). E = easy: wide smooth arcs, 1.75x the hard cut. 2 laps.", font=f_s, fill=(200, 210, 230))
    lx, ly = 12, im.size[1] - 262
    d.rounded_rectangle([lx - 6, ly - 6, lx + 330, ly + 232], radius=8, fill=(14, 18, 28, 235))
    for i, (col, tx) in enumerate(((HARD, "H  HARD: existing track, shortest, trapped"), (MED, "M  MEDIUM: none drawn in rev 2 (see doc)"), (EASY, "E  EASY: 1.75x, smooth wide arcs, no traps"), (SHARED, "shared main course"))):
        d.line([(lx, ly + 12 + i * 24), (lx + 40, ly + 12 + i * 24)], fill=col, width=8); d.text((lx + 50, ly + 3 + i * 24), tx, font=f_s, fill=(235, 235, 240))
    d.line([(lx, ly + 108), (lx + 40, ly + 108)], fill=EASY, width=8)
    for k in range(0, 40, 8): d.line([(lx + k, ly + 108), (lx + k + 4, ly + 108)], fill=(255, 255, 255), width=2)
    d.text((lx + 50, ly + 99), "white dashes = ice causeway over water", font=f_s, fill=(235, 235, 240))
    d.rectangle([lx, ly + 126, lx + 16, ly + 142], fill=(255, 214, 40), outline=(20, 20, 20)); d.text((lx + 26, ly + 126), "shared checkpoint", font=f_s, fill=(235, 235, 240))
    d.polygon([(lx + 8, ly + 150), (lx + 16, ly + 158), (lx + 8, ly + 166), (lx, ly + 158)], fill=(255, 214, 40), outline=HARD); d.text((lx + 26, ly + 150), "branch checkpoint (same no. on every branch)", font=f_s, fill=(235, 235, 240))
    letter(d, (0, 0), "H", HARD, 0, 0, 1, 8) if False else None
    d.ellipse([lx, ly + 176, lx + 22, ly + 198], fill=(255, 255, 255), outline=HARD, width=3); d.text((lx + 5, ly + 177), "H", font=font(18, True), fill=(15, 15, 20))
    d.text((lx + 30, ly + 177), "big letter sign over every lane at every split", font=f_s, fill=(235, 235, 240))
    d.text((lx, ly + 205), "Old F5 (east hairpin) has no room for a smooth detour: no fork there.", font=f_s, fill=(255, 190, 120))
    os.makedirs(OUT, exist_ok=True)
    im.convert("RGB").save(os.path.join(OUT, "01_lap_plan.png"))
    return o

if __name__ == "__main__":
    main(); print("ok")
