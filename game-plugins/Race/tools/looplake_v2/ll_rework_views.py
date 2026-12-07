"""Rev 5 before / after top views of every reworked hard cut (one image per skill section, plus one overview per fork).

python -I ll_rework_views.py <before_map_dir> <after_map_dir> <out_dir>

Both map dirs hold blocks.mcmi.gz + map.yml + build_report.json written by ll_run.py. Left = before (moving traps: footprints at rest dashed-free
outline, extended filled), right = after (pits = dark, kerbs = red / white, blue ice; kill zones outlined white). Hard checkpoint gates in red,
shared gates yellow, the arrows the engine draws as small labelled triangles.
"""
import sys, os, math, json
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
from PIL import Image, ImageDraw
import llgrid, ll_skill
from ll_check import load_yml, font, mover_boxes

KIND_COL = {"slow": (230, 60, 60), "shove": (250, 160, 30), "kill": (255, 255, 255)}


def load(map_dir):
    pts, names = llgrid.read_mcmi(os.path.join(map_dir, "blocks.mcmi.gz"))
    g = llgrid.Grid(pts, names)
    # pits read dark in the top view: render the open pit floor (blackstone 3 down) darker than the colour table does
    return g, load_yml(os.path.join(map_dir, "map.yml")), json.load(open(os.path.join(map_dir, "build_report.json")))


def panel(g, y, x1, z1, x2, z2, sc, title):
    im = llgrid.top_view(g, x1, z1, x2, z2, scale=sc).convert("RGB")
    # darken columns whose top block is below the ice (pits)
    px = im.load()
    for z in range(z1, z2 + 1):
        for x in range(x1, x2 + 1):
            if not g.inb(x, 0, z): continue
            if g.get(x, 0, z) is None and g.get(x, -1, z) is None and g.get(x, -3, z):
                for a in range(sc):
                    for b in range(sc): px[(x - x1) * sc + a, (z - z1) * sc + b] = (28, 24, 30)
    d = ImageDraw.Draw(im, "RGBA")
    c = lambda p: ((p[0] - x1) * sc, (p[1] - z1) * sc)
    for m in y.get("movers", []):
        col = KIND_COL.get(m["hit"], (255, 0, 255))
        for poly in mover_boxes(m, 0): d.polygon([c(p) for p in poly], outline=col + (255,), fill=col + (40,) if m["hit"] != "kill" else None)
        if m["motion"] == "slider" and m.get("slide") != [0, 0, 0]:
            for poly in mover_boxes(m, 1): d.polygon([c(p) for p in poly], outline=col + (255,), fill=col + (110,))
        elif m["motion"] == "rotor":
            pxv, pz = m["pivot"][0], m["pivot"][2]; r = max(abs(bb[3]) for bb in m["boxes"])
            cx, cz = c((pxv, pz)); d.ellipse([cx - r * sc, cz - r * sc, cx + r * sc, cz + r * sc], outline=col + (255,), width=2)
    for cp in y.get("checkpoints", []):
        for gg in cp["gates"]:
            G = gg["gate"]; at = G["at"]; dx, dz = G["dir"]; hw = G["width"] / 2.0
            lx, lz = -dz, dx
            a = c((at[0] - lx * hw, at[1] - lz * hw)); b2 = c((at[0] + lx * hw, at[1] + lz * hw))
            col = (255, 214, 40, 255) if "branch" not in gg else ((255, 70, 70, 255) if gg["branch"].endswith("hard") else (110, 255, 140, 255))
            d.line([a, b2], fill=col, width=3)
            d.text(c(at), str(cp["order"]), font=font(15, True), fill=(255, 255, 255, 255), stroke_width=2, stroke_fill=(0, 0, 0, 255))
    for ar in y.get("arrows", []):
        at = ar["at"]; dx, dz = ar["dir"]; s = 2.5
        tip = c((at[0] + dx * s, at[1] + dz * s)); l = c((at[0] - dx * s - dz * s * 0.7, at[1] - dz * s + dx * s * 0.7)); r = c((at[0] - dx * s + dz * s * 0.7, at[1] - dz * s - dx * s * 0.7))
        col = {"hard": (255, 60, 60), "easy": (80, 255, 80), "merge": (60, 240, 255), "turn": (255, 170, 0)}.get(ar["style"], (255, 255, 255))
        d.polygon([tip, l, r], fill=col + (230,), outline=(0, 0, 0, 255))
        if ar.get("label"): d.text((tip[0] + 4, tip[1] - 8), ar["label"], font=font(13, True), fill=col + (255,), stroke_width=2, stroke_fill=(0, 0, 0, 255))
    hdr = Image.new("RGB", (im.size[0], 30), (14, 18, 28))
    ImageDraw.Draw(hdr).text((8, 6), title, font=font(16, True), fill=(255, 205, 60))
    out = Image.new("RGB", (im.size[0], im.size[1] + 30)); out.paste(hdr, (0, 0)); out.paste(im, (0, 30))
    return out


def main(before, after, out_dir):
    os.makedirs(out_dir, exist_ok=True)
    gb, yb, rb = load(before); ga, ya, ra = load(after)
    HL = np.array(ra["hard_line"])
    forks = {f["id"]: f for f in json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "rev2_forks.json")))["forks"]}
    written = []

    def pair(i0, i1, name, sub, margin=10, maxpx=900):
        P = HL[max(0, i0):i1 + 1]
        x1, z1 = (P.min(0) - margin).astype(int); x2, z2 = (P.max(0) + margin).astype(int)
        sc = max(2, min(9, int(maxpx / max(x2 - x1, z2 - z1))))
        A = panel(gb, yb, int(x1), int(z1), int(x2), int(z2), sc, "BEFORE  " + sub)
        B = panel(ga, ya, int(x1), int(z1), int(x2), int(z2), sc, "AFTER  " + sub)
        im = Image.new("RGB", (A.size[0] + B.size[0] + 12, max(A.size[1], B.size[1])), (255, 255, 255))
        im.paste(A, (0, 0)); im.paste(B, (A.size[0] + 12, 0))
        fn = os.path.join(out_dir, name + ".png"); im.save(fn); written.append(fn)

    for fid, secs in ll_skill.SECTIONS.items():
        f = forks[fid]
        pair(f["e0"] - 6, f["e1"] + 6, "%s_overview" % fid, "%s %s hard cut (hard %d..%d)" % (fid, f["name"], f["e0"], f["e1"]), margin=14, maxpx=1100)
        for s in secs:
            if s["kind"] != "pits": continue
            i0, i1 = ll_skill.span(s)
            pair(i0 - 12, i1 + 8, s["name"].replace(" ", "_"), "%s (%s, hard %d..%d)" % (s["name"], s["label"], i0, i1), margin=16)
    print("\n".join(written))


if __name__ == "__main__":
    main(*sys.argv[1:4])
