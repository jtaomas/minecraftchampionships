"""Revision 2 close-ups of the four forks: smooth easy arcs, trapped hard cut, medium where there is one, big H / M / E letters on the gantries,
easy bay in the centre of the first split, checkpoints."""
import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
from PIL import Image, ImageDraw
import llgrid, ll_forks as F
from ll_plan import HARD, MED, EASY, SHARED, font, OUT, water_mask
from ll_balance import TRAP

TRAP_COL = {"S": (230, 60, 60), "L": (150, 100, 56), "T": (60, 40, 30), "C": (250, 190, 30), "B": (255, 255, 255), "P": (200, 130, 60), "G": (120, 90, 60)}


def tangent(L, i):
    a = L[max(0, i - 3)]; b = L[min(len(L) - 1, i + 3)]; t = b - a; return t / max(1e-9, np.hypot(*t))


class Ctx:
    def __init__(self, x1, z1, sc): self.x1, self.z1, self.sc = x1, z1, sc
    def __call__(self, p): return ((p[0] - self.x1) * self.sc, (p[1] - self.z1) * self.sc)


def thick(d, L, col, w, ctx): d.line([ctx(p) for p in L], fill=col, width=max(2, int(w * ctx.sc)), joint="curve")


def trap_sym(d, ctx, pos, ch, f):
    x, y = ctx(pos); r = 13
    d.rounded_rectangle([x - r, y - r, x + r, y + r], radius=4, fill=TRAP_COL[ch] + (255,), outline=(15, 15, 20), width=2)
    d.text((x - 6, y - 10), ch, font=f, fill=(15, 15, 20) if ch in ("B", "C") else (255, 255, 255))


def banner(d, ctx, pos, ch, col, size, f_big):
    x, y = ctx(pos)
    d.rounded_rectangle([x - size, y - size, x + size, y + size], radius=7, fill=col + (255,), outline=(255, 255, 255), width=3)
    d.text((x - size * 0.45, y - size * 0.8), ch, font=f_big, fill=(255, 255, 255) if ch != "M" else (20, 20, 20))


def gantry(d, ctx, pos, tan, items, f_big):
    """items: list of (lateral offset in blocks (+ = right of travel), letter, colour, size). Bar across the lane plus one banner per bay."""
    x, y = ctx(pos); nx, ny = -tan[1], tan[0]
    offs = [o for o, *_ in items]; lo, hi = min(offs) - 12, max(offs) + 12
    d.line([(x + nx * lo * ctx.sc, y + ny * lo * ctx.sc), (x + nx * hi * ctx.sc, y + ny * hi * ctx.sc)], fill=(255, 255, 255), width=3)
    for off, ch, col, size in items:
        banner(d, ctx, pos + np.array([-tan[1], tan[0]]) * off, ch, col, size, f_big)


def cp(d, ctx, pos, num, f, branch_col=None):
    x, y = ctx(pos)
    if branch_col is None: d.rectangle([x - 12, y - 12, x + 12, y + 12], fill=(255, 214, 40), outline=(20, 20, 20), width=2)
    else:
        d.polygon([(x, y - 14), (x + 14, y), (x, y + 14), (x - 14, y)], fill=(255, 214, 40)); d.polygon([(x, y - 14), (x + 14, y), (x, y + 14), (x - 14, y)], outline=branch_col, width=3)
    d.text((x - 5 * len(str(num)), y - 9), str(num), font=f, fill=(20, 20, 20))


def side_of(HL, i0, Le):
    """+1 if the hard line leaves to the right of the easy line (looking along travel) a little after the split, else -1."""
    h = HL[i0 + 40]; e = Le[min(len(Le) - 1, 40)]; t = tangent(HL, i0 + 6); n = np.array([-t[1], t[0]])
    return 1 if (h - e) @ n > 0 else -1


def panel(o, fid, size, base_cp):
    g = o["g"]; HL = o["hard"]
    f = [x for x in o["forks"] if x["id"] == fid][0]; i0, i1 = f["i0"], f["i1"]
    hardL = HL[i0:i1 + 1]; Le = f["easy_line"]; Lm = f["med_line"]
    pts = [HL[max(0, i0 - 40):i1 + 40], Le] + ([Lm] if Lm is not None else [])
    A = np.vstack(pts); x1, z1 = A.min(0) - 22; x2, z2 = A.max(0) + 22
    sc = min(size[0] / (x2 - x1), (size[1] - 100) / (z2 - z1)); ix = max(2, int(math.floor(sc)))
    im = llgrid.top_view(g, int(x1), int(z1), int(x2), int(z2), scale=ix).convert("RGBA")
    sc = ix; ctx = Ctx(int(x1), int(z1), sc)
    im.alpha_composite(Image.new("RGBA", im.size, (20, 26, 40, 120)))
    ov = Image.new("RGBA", im.size, (0, 0, 0, 0)); d = ImageDraw.Draw(ov)
    thick(d, Le, EASY + (150,), 19, ctx)
    if Lm is not None: thick(d, Lm, MED + (170,), 17, ctx)
    thick(d, HL[max(0, i0 - 40):i1 + 40], HARD + (190,), 12, ctx)
    thick(d, HL[max(0, i0 - 40):i0 + 1], SHARED + (120,), 17, ctx); thick(d, HL[i1:i1 + 40], SHARED + (120,), 17, ctx)
    im.alpha_composite(ov); d = ImageDraw.Draw(im)
    fs = font(15, True); fm = font(13); fbig = font(30, True); fbg2 = font(22, True)
    for L in (Le, Lm, hardL):
        if L is not None: d.line([ctx(p) for p in L], fill=(255, 255, 255), width=1)
    wm = water_mask(o, Le)
    for k in range(0, len(wm) - 8, 8):
        if wm[k:k + 8].all(): d.line([ctx(p) for p in Le[k:k + 5]], fill=(255, 255, 255), width=3)
    # traps on the hard cut (evenly spaced) and on the medium
    th = f["traps_hard"]
    for k, ch in enumerate(th):
        s = 24 + (len(hardL) - 44) * (k + 0.5) / len(th); trap_sym(d, ctx, hardL[int(s)], ch, fm)
    if Lm is not None and f["traps_med"]:
        pk = f["med_peel"] - i0; seg = Lm[pk + 20:]
        for k, ch in enumerate(f["traps_med"]):
            s = len(seg) * 0.2 + len(seg) * 0.6 * (k + 0.5) / len(f["traps_med"]); trap_sym(d, ctx, seg[int(s)], ch, fm)
    nch = f.get("chicanes", 0)
    for k in range(nch):                                                       # built chicanes: island pairs along the hard lane, between the traps
        sp = 24 + (len(hardL) - 44) * (k + 0.5) / nch + (len(hardL) - 44) / (2.0 * max(1, len(th)))
        x, y = ctx(hardL[int(min(len(hardL) - 1, sp))]); r = 11
        d.polygon([(x, y - r), (x + r, y), (x, y + r), (x - r, y)], fill=(120, 126, 140), outline=(15, 15, 20)); d.text((x - 5, y - 8), "Z", font=fm, fill=(255, 255, 255))
    # gantry 1: E in the CENTRE bay (wide), the shortcut / hard bay beside it on the side the hard line leaves to
    t0 = tangent(HL, i0 + 8); side = side_of(HL, i0, Le)
    shortcut_letter = "H" if Lm is None else "H M"
    items = [(0.0, "E", EASY, 16), (side * 19.0, "H" if Lm is None else "HM", HARD, 14)]
    gantry(d, ctx, HL[i0 - 8], t0, items, fbg2)
    if Lm is not None:
        pk = f["med_peel"]; t1 = tangent(HL, pk + 4)
        mside = 1 if (Lm[(pk - i0) + 40] - HL[pk + 40]) @ np.array([-t1[1], t1[0]]) > 0 else -1
        gantry(d, ctx, HL[pk + 6], t1, [(-mside * 8.0, "H", HARD, 14), (mside * 8.0, "M", MED, 14)], fbg2)
    xx, yy = ctx(HL[i1]); d.ellipse([xx - 10, yy - 10, xx + 10, yy + 10], outline=(255, 255, 255), width=3)
    # checkpoints
    cp(d, ctx, HL[i0 - 22], base_cp, fm)
    cp(d, ctx, HL[i0 + 30], base_cp + 1, fm, HARD)                       # alternates just inside each branch so a hit on the cut respawns on your branch
    cp(d, ctx, Le[30], base_cp + 1, fm, EASY)
    if Lm is not None: cp(d, ctx, Lm[(f["med_peel"] - i0) + 30], base_cp + 1, fm, MED)
    cp(d, ctx, HL[min(len(HL) - 1, i1 + 14)], base_cp + 2, fm)
    CW, CH = 800, 700
    out = Image.new("RGB", (CW, CH), (20, 24, 36))
    if im.size[1] > CH - 130 or im.size[0] > CW - 10:
        k = min((CW - 10) / im.size[0], (CH - 130) / im.size[1]); im = im.resize((int(im.size[0] * k), int(im.size[1] * k)), Image.NEAREST)
    out.paste(im.convert("RGB"), ((CW - im.size[0]) // 2, 122))
    d2 = ImageDraw.Draw(out)
    d2.text((10, 6), "%s - %s (%s)" % (fid, f["name"].upper(), f["where"]), font=font(23, True), fill=(255, 255, 255))
    Lh = F.length(hardL); Lee = F.length(Le)
    d2.text((10, 40), "H %d blocks | %s E %d blocks (%.2fx) | easy = circular arcs, one radius R=%d, %d %% on ice causeway" % (round(Lh), "M %d | " % round(F.length(Lm)) if Lm is not None else "", round(Lee), Lee / Lh, round(f["easy_R"]), round(100 * (1 - f["easy_land"]))), font=font(15, True), fill=(255, 205, 60))
    d2.text((10, 64), "hard cut: %d traps%s" % (len(th), (" + %d built chicanes (Z)" % nch) if nch else ""), font=font(14, True), fill=(235, 190, 190))
    d2.text((10, 84), "kill: %s | shove: %s | slow: %s" % (", ".join(sorted({TRAP[c][0] for c in th if TRAP[c][1] == "kill"})) or "-", ", ".join(sorted({TRAP[c][0] for c in th if TRAP[c][1] == "shove"})) or "-", ", ".join(sorted({TRAP[c][0] for c in th if TRAP[c][1] == "slow"})) or "-"), font=font(13), fill=(190, 200, 220))
    d2.text((10, 102), ("Gantry 1: E in the centre bay (widest, straight on), H beside it. Gantry 2 on the shortcut: H | M." if Lm is not None else "Gantry: E in the centre bay (widest, straight on), H in the side bay."), font=font(13), fill=(190, 200, 220))
    return out


def main():
    o = F.build()
    ids = [f["id"] for f in o["forks"]]
    panels = [panel(o, fid, (780, 640), 1 + 3 * k) for k, fid in enumerate(ids)]
    W = panels[0].size[0]; H = max(p.size[1] for p in panels)
    sheet = Image.new("RGB", (W * 2 + 30, H * 2 + 190), (20, 24, 36)); d = ImageDraw.Draw(sheet)
    for i, p in enumerate(panels): sheet.paste(p, (10 + (i % 2) * (W + 10), 10 + (i // 2) * (H + 10)))
    y = H * 2 + 28; x = 20; f = font(15); fb = font(17, True)
    d.text((x, y), "TRAPS on the hard cut:", font=fb, fill=(255, 255, 255)); x += 210
    for k in "SLTCBP":
        d.rounded_rectangle([x, y, x + 24, y + 24], radius=4, fill=TRAP_COL[k], outline=(10, 10, 10)); d.text((x + 6, y + 3), k, font=f, fill=(15, 15, 20) if k in "BC" else (255, 255, 255))
        d.text((x + 30, y + 3), "%s (%s)" % (TRAP[k][0], TRAP[k][1]), font=f, fill=(225, 230, 240)); x += 235
    y += 40; x = 20
    d.polygon([(x + 1180, y + 12), (x + 1192, y), (x + 1204, y + 12), (x + 1192, y + 24)], fill=(120, 126, 140), outline=(10, 10, 10)); d.text((x + 1187, y + 4), "Z", font=f, fill=(255, 255, 255)); d.text((x + 1212, y + 3), "built chicane (island pair, slalom)", font=f, fill=(225, 230, 240))
    d.rectangle([x, y, x + 22, y + 22], fill=(255, 214, 40), outline=(10, 10, 10)); d.text((x + 28, y + 2), "shared checkpoint", font=f, fill=(225, 230, 240))
    d.polygon([(x + 220, y + 11), (x + 231, y), (x + 242, y + 11), (x + 231, y + 22)], fill=(255, 214, 40), outline=(255, 255, 255)); d.text((x + 250, y + 2), "branch checkpoint (same number on every branch)", font=f, fill=(225, 230, 240))
    d.ellipse([x + 640, y, x + 662, y + 22], outline=(255, 255, 255), width=3); d.text((x + 670, y + 2), "rejoin ring", font=f, fill=(225, 230, 240))
    d.line([(x + 790, y + 11), (x + 830, y + 11)], fill=(255, 255, 255), width=3); d.text((x + 840, y + 2), "white dashes = ice causeway over water", font=f, fill=(225, 230, 240))
    y += 36
    d.text((x, y), "Signage: gantry with a banner per lane and a BIG letter on it: E = easy (green, centre bay, widest), H = hard (red/white chevrons, narrow side bay), M = medium (orange/black; no medium is drawn in rev 2). Same colours on floor chevrons and poles.", font=f, fill=(190, 200, 220))
    y += 26
    d.text((x, y), "Easy lanes are arcs of constant radius (white centre line) with a 19 wide lane and no props. All the tight turns and every trap are on H.", font=f, fill=(190, 200, 220))
    os.makedirs(OUT, exist_ok=True)
    sheet.save(os.path.join(OUT, "02_fork_closeups.png"))


if __name__ == "__main__":
    main(); print("ok")
