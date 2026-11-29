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
    x1, z1, x2, z2 = -272, 100, 175, 520; sc = 2
    im = llgrid.top_view(g, x1, z1, x2, z2, scale=sc).convert("RGBA")
    dim = Image.new("RGBA", im.size, (20, 26, 40, 110)); im.alpha_composite(dim)
    ov = Image.new("RGBA", im.size, (0, 0, 0, 0)); d = ImageDraw.Draw(ov)
    HL = o["hard"]; clo = F.closure()
    line(d, clo, SHARED, 5, x1, z1, sc, dash=10)
    line(d, HL, HARD, 7, x1, z1, sc)
    for f in o["forks"]:
        if f["easy_line"] is not None: line(d, f["easy_line"], EASY, 6, x1, z1, sc)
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
        for key, col, nm in (("easy_line", EASY, "EASY"), ("med_line", MED, "MEDIUM")):
            L = f.get(key)
            if L is None: continue
            m = L[len(L) // 2]; px, py = to_px(m, x1, z1, sc); py -= 22
            txt = "%s %d" % (nm, round(F.length(L)))
            d.rounded_rectangle([px - 36, py - 10, px + 36, py + 10], radius=5, fill=(15, 15, 20, 220), outline=col)
            d.text((px - 32, py - 8), txt, font=f_s, fill=col)
        mid = HL[(f["i0"] + f["i1"]) // 2]; px, py = to_px(mid, x1, z1, sc)
        py += 22; d.rounded_rectangle([px - 30, py - 10, px + 30, py + 10], radius=5, fill=(15, 15, 20, 220), outline=HARD)
        d.text((px - 26, py - 8), "HARD %d" % round(f["Lh"]), font=f_s, fill=HARD)
        # fork number at the entry, rejoin at the exit
        for idx, lab in ((f["i0"], f["id"]), (f["i1"], "rejoin")):
            px, py = to_px(HL[idx], x1, z1, sc)
            if lab == "rejoin":
                d.ellipse([px - 6, py - 6, px + 6, py + 6], outline=(255, 255, 255), width=2)
            else:
                d.rounded_rectangle([px - 17, py - 31, px + 17, py - 9], radius=6, fill=(255, 255, 255, 255)); d.text((px - 12, py - 29), lab, font=f_b, fill=(20, 20, 30))
                d.polygon([(px - 6, py - 9), (px + 6, py - 9), (px, py - 2)], fill=(255, 255, 255))
    # start / lap line
    sp = to_px((104, 399), x1, z1, sc)
    d.rectangle([sp[0] - 4, sp[1] - 24, sp[0] + 4, sp[1] + 24], fill=(255, 255, 255)); d.text((sp[0] - 60, sp[1] + 26), "LAP LINE / START", font=f_b, fill=(255, 255, 255))
    d.text((sp[0] - 90, sp[1] - 54), "loop back (shared)", font=f_s, fill=SHARED)
    # title + legend
    d.rectangle([0, 0, im.size[0], 66], fill=(14, 18, 28, 255))
    d.text((14, 8), "LOOP LAKE - one lap, five shortcut forks (schematic, nothing built)", font=f_t, fill=(255, 255, 255))
    d.text((14, 42), "Lengths are centre-line blocks of the section between the fork and its rejoin. Existing track = HARD (shortest). 2 laps, the forks repeat.", font=f_s, fill=(200, 210, 230))
    lx, ly = 12, 82
    d.rounded_rectangle([lx - 6, ly - 6, lx + 262, ly + 150], radius=8, fill=(14, 18, 28, 230))
    for i, (col, tx) in enumerate(((HARD, "HARD: shortest, trap cut"), (MED, "MEDIUM: ~1.5x, a few traps"), (EASY, "EASY: ~2x, (almost) no traps"), (SHARED, "shared main course"))):
        d.line([(lx, ly + 12 + i * 22), (lx + 40, ly + 12 + i * 22)], fill=col, width=8); d.text((lx + 50, ly + 4 + i * 22), tx, font=f_s, fill=(235, 235, 240))
    d.rectangle([lx, ly + 94, lx + 16, ly + 110], fill=(255, 214, 40), outline=(20, 20, 20)); d.text((lx + 26, ly + 94), "shared checkpoint", font=f_s, fill=(235, 235, 240))
    d.polygon([(lx + 8, ly + 118), (lx + 16, ly + 126), (lx + 8, ly + 134), (lx, ly + 126)], fill=(255, 214, 40), outline=HARD); d.text((lx + 26, ly + 118), "branch checkpoint (same no. on every branch)", font=f_s, fill=(235, 235, 240))
    os.makedirs(OUT, exist_ok=True)
    im.convert("RGB").save(os.path.join(OUT, "01_lap_plan.png"))
    return o

if __name__ == "__main__":
    main(); print("ok")
