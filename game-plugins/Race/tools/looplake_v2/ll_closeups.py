"""Close-up schematics of fork sections (trap layout on the cut, detour shape, rejoin, signage, checkpoints)."""
import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
from PIL import Image, ImageDraw, ImageFont
import llgrid, ll_forks as F
from ll_plan import HARD, MED, EASY, SHARED, font, OUT

TRAP_COL = {"shutter": (230, 60, 60), "log": (150, 100, 56), "timber": (60, 40, 30), "crusher": (250, 190, 30), "boom": (255, 255, 255), "paddle": (200, 130, 60), "barge": (120, 90, 60)}
TRAP_SYM = {"shutter": "S", "log": "L", "timber": "T", "crusher": "C", "boom": "B", "paddle": "P", "barge": "G"}

def tangent(L, i):
    a = L[max(0, i - 3)]; b = L[min(len(L) - 1, i + 3)]; t = b - a; return t / max(1e-9, np.hypot(*t))

def thick(d, L, col, width_blocks, ctx, alpha=None):
    pts = [ctx(p) for p in L]; d.line(pts, fill=col, width=max(2, int(width_blocks * ctx.sc)), joint="curve")

class Ctx:
    def __init__(self, x1, z1, sc): self.x1, self.z1, self.sc = x1, z1, sc
    def __call__(self, p): return ((p[0] - self.x1) * self.sc, (p[1] - self.z1) * self.sc)

def trap_list(kind_seq, L, lo, hi, n):
    """n traps spaced evenly along L between arc positions lo..hi (blocks)."""
    out = []
    for k in range(n):
        s = lo + (hi - lo) * (k + 0.5) / n
        i = int(min(len(L) - 1, max(0, s)))
        out.append((kind_seq[k % len(kind_seq)], L[i], tangent(L, i)))
    return out

def sym(d, ctx, pos, kind, f):
    x, y = ctx(pos); r = 12
    col = TRAP_COL[kind]
    d.rounded_rectangle([x - r, y - r, x + r, y + r], radius=4, fill=col + (255,), outline=(15, 15, 20), width=2)
    d.text((x - 5, y - 9), TRAP_SYM[kind], font=f, fill=(15, 15, 20) if kind in ("boom", "crusher") else (255, 255, 255))

def gantry(d, ctx, pos, tan, cols, f, label=None):
    """Fork signage: a gantry bar across the lane with one coloured banner per branch, drawn perpendicular to the travel direction."""
    x, y = ctx(pos); nx, ny = -tan[1], tan[0]
    for k, c in enumerate(cols):
        off = (k - (len(cols) - 1) / 2) * 26
        cx, cy = x + nx * off, y + ny * off
        d.rectangle([cx - 11, cy - 11, cx + 11, cy + 11], fill=c + (255,), outline=(255, 255, 255), width=2)
    d.line([(x - nx * 40, y - ny * 40), (x + nx * 40, y + ny * 40)], fill=(255, 255, 255), width=2)

def chevrons(d, ctx, L, col, n, start=8, step=7):
    for k in range(n):
        i = start + k * step
        if i >= len(L): break
        x, y = ctx(L[i]); t = tangent(L, i); nx, ny = -t[1], t[0]
        d.polygon([(x + t[0] * 7, y + t[1] * 7), (x - t[0] * 5 + nx * 7, y - t[1] * 5 + ny * 7), (x - t[0] * 5 - nx * 7, y - t[1] * 5 - ny * 7)], fill=col + (255,))

def cp(d, ctx, pos, num, f, branch_col=None):
    x, y = ctx(pos)
    if branch_col is None: d.rectangle([x - 11, y - 11, x + 11, y + 11], fill=(255, 214, 40), outline=(20, 20, 20), width=2)
    else:
        d.polygon([(x, y - 13), (x + 13, y), (x, y + 13), (x - 13, y)], fill=(255, 214, 40)); d.polygon([(x, y - 13), (x + 13, y), (x, y + 13), (x - 13, y)], outline=branch_col, width=3)
    d.text((x - 5 * len(str(num)), y - 9), str(num), font=f, fill=(20, 20, 20))

def panel(o, fid, size, title, sub, trap_seq, ntraps, base_cp):
    g = o["g"]; HL = o["hard"]
    f = [x for x in o["forks"] if x["id"] == fid][0]
    pts = [HL[f["i0"] - 40:f["i1"] + 40], f["easy_line"]] + ([f["med_line"]] if f["med_line"] is not None else [])
    A = np.vstack(pts); x1, z1 = A.min(0) - 22; x2, z2 = A.max(0) + 22
    sc = min(size[0] / (x2 - x1), (size[1] - 100) / (z2 - z1))
    ix = max(2, int(math.floor(sc)))                       # integer scale for the terrain render
    im = llgrid.top_view(g, int(x1), int(z1), int(x2), int(z2), scale=ix).convert("RGBA")
    sc = ix; ctx = Ctx(int(x1), int(z1), sc)
    im.alpha_composite(Image.new("RGBA", im.size, (20, 26, 40, 120)))
    ov = Image.new("RGBA", im.size, (0, 0, 0, 0)); d = ImageDraw.Draw(ov)
    thick(d, f["easy_line"], EASY + (150,), 19, ctx)
    if f["med_line"] is not None: thick(d, f["med_line"], MED + (170,), 17, ctx)
    thick(d, HL[f["i0"] - 40:f["i1"] + 40], HARD + (190,), 12, ctx)
    thick(d, HL[f["i0"] - 40:f["i0"] + 1], SHARED + (120,), 17, ctx); thick(d, HL[f["i1"]:f["i1"] + 40], SHARED + (120,), 17, ctx)
    im.alpha_composite(ov); d = ImageDraw.Draw(im)
    fs = font(15, True); fm = font(13)
    # centre lines
    for L, c in ((f["easy_line"], EASY), (f["med_line"], MED), (HL[f["i0"]:f["i1"] + 1], HARD)):
        if L is None: continue
        d.line([ctx(p) for p in L], fill=(255, 255, 255), width=1)
    hardL = HL[f["i0"]:f["i1"] + 1]
    # chevrons: red on the hard cut, orange / green on the others (signage at the entrances)
    chevrons(d, ctx, hardL, HARD, 5); chevrons(d, ctx, f["easy_line"], EASY, 6)
    if f["med_line"] is not None: chevrons(d, ctx, f["med_line"], MED, 6)
    # traps on the hard cut, lighter ones on medium
    for kind, p, t in trap_list(trap_seq, hardL, 22, len(hardL) - 18, ntraps[0]): sym(d, ctx, p, kind, fm)
    if f["med_line"] is not None:
        ml = f["med_line"]
        for kind, p, t in trap_list(("log", "shutter"), ml, len(ml) * 0.3, len(ml) * 0.75, ntraps[1]): sym(d, ctx, p, kind, fm)
    # gantry at the entry, rejoin sign
    cols = [HARD] + ([MED] if f["med_line"] is not None else []) + [EASY]
    gantry(d, ctx, HL[f["i0"] + 6], tangent(HL, f["i0"] + 6), cols, fm)
    xx, yy = ctx(HL[f["i1"]]); d.ellipse([xx - 9, yy - 9, xx + 9, yy + 9], outline=(255, 255, 255), width=3)
    # checkpoints: shared before the fork and after the rejoin, branch checkpoints (same number) mid-branch
    cp(d, ctx, HL[f["i0"] - 22], base_cp, fm)
    cp(d, ctx, hardL[len(hardL) // 2], base_cp + 1, fm, HARD); cp(d, ctx, f["easy_line"][len(f["easy_line"]) // 2], base_cp + 1, fm, EASY)
    if f["med_line"] is not None: cp(d, ctx, f["med_line"][len(f["med_line"]) // 2], base_cp + 1, fm, MED)
    cp(d, ctx, HL[min(len(HL) - 1, f["i1"] + 16)], base_cp + 2, fm)
    # header on a fixed-size canvas
    CW, CH = 760, 690
    out = Image.new("RGB", (CW, CH), (20, 24, 36))
    if im.size[1] > CH - 96 or im.size[0] > CW - 10:
        k = min((CW - 10) / im.size[0], (CH - 96) / im.size[1]); im = im.resize((int(im.size[0] * k), int(im.size[1] * k)), Image.NEAREST)
    out.paste(im.convert("RGB"), ((CW - im.size[0]) // 2, 90))
    d2 = ImageDraw.Draw(out)
    d2.text((10, 6), title, font=font(21, True), fill=(255, 255, 255)); d2.text((10, 36), sub, font=font(12), fill=(190, 200, 220))
    d2.text((10, 62), "HARD %d | MEDIUM %s | EASY %d blocks" % (round(f["Lh"]), "-" if f["med_line"] is None else round(F.length(f["med_line"])), round(F.length(f["easy_line"]))), font=font(14, True), fill=(255, 205, 60))
    return out

def main():
    o = F.build()
    P1 = panel(o, "F1", (740, 600), "F1 - TWO-WAY FORK (easy / hard only)", "Bottom S-bend. Hard = the original bend with 5 traps; easy = a long meander through the pine block. Island + gantry at the split.", ("shutter", "log", "crusher", "boom", "shutter"), (5, 0), 1)
    P2 = panel(o, "F2", (740, 600), "F2 - THREE-WAY FORK (easy / medium / hard)", "West arm. Three lanes leave the same gantry; lines never cross, all rejoin at one point.", ("paddle", "log", "crusher", "timber"), (4, 2), 3)
    P3 = panel(o, "F3", (740, 600), "F3 - MEDIUM REJOINS HALFWAY", "North leg. Medium shares the first half of the hard cut, peels off at its midpoint and rejoins with easy.", ("boom", "shutter", "timber", "crusher"), (4, 2), 5)
    P4 = panel(o, "F5", (740, 600), "F5 - THREE-WAY WITH AN ICE CAUSEWAY EASY LINE", "East hairpin. Easy runs outside over the bay on a new causeway (original bridge style); medium is an inner loop.", ("crusher", "paddle", "log", "shutter", "boom"), (5, 2), 7)
    W = P1.size[0]; H = max(p.size[1] for p in (P1, P2, P3, P4))
    sheet = Image.new("RGB", (W * 2 + 30, H * 2 + 150), (20, 24, 36)); d = ImageDraw.Draw(sheet)
    for i, p in enumerate((P1, P2, P3, P4)): sheet.paste(p, (10 + (i % 2) * (W + 10), 10 + (i // 2) * (H + 10)))
    # legend
    y = H * 2 + 28; x = 20; f = font(14); fb = font(15, True)
    d.text((x, y), "TRAPS on the cut:", font=fb, fill=(255, 255, 255)); x += 150
    for k, nm in (("shutter", "shutter chicane"), ("log", "rolling log"), ("timber", "falling timber"), ("crusher", "crusher pair"), ("boom", "sweeping boom"), ("paddle", "paddle wheel")):
        d.rounded_rectangle([x, y, x + 22, y + 22], radius=4, fill=TRAP_COL[k], outline=(10, 10, 10)); d.text((x + 6, y + 3), TRAP_SYM[k], font=f, fill=(15, 15, 20) if k in ("boom", "crusher") else (255, 255, 255))
        d.text((x + 28, y + 3), nm, font=f, fill=(225, 230, 240)); x += 170
    y += 38; x = 20
    d.rectangle([x, y, x + 20, y + 20], fill=(255, 214, 40), outline=(10, 10, 10)); d.text((x + 26, y + 2), "shared checkpoint (before the fork, after the rejoin)", font=f, fill=(225, 230, 240))
    d.polygon([(x + 500, y + 10), (x + 510, y), (x + 520, y + 10), (x + 510, y + 20)], fill=(255, 214, 40), outline=(255, 255, 255)); d.text((x + 528, y + 2), "branch checkpoint - SAME number on every branch, respawn stays on your branch", font=f, fill=(225, 230, 240))
    y += 34
    d.text((x, y), "Signage: one gantry per fork with a banner per branch (red = hard, orange = medium, green = easy), chevrons on the floor in the branch colour, island at the split, white ring = rejoin.", font=f, fill=(190, 200, 220))
    os.makedirs(OUT, exist_ok=True)
    sheet.save(os.path.join(OUT, "02_fork_closeups.png"))

if __name__ == "__main__":
    main(); print("ok")
