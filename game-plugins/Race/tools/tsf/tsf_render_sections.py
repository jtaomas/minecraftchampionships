"""Preview of the TSF respawn sections (tsf_sections.py, owner 2026-12-07): for each tunnel a top-down (x across) and a side view
(y up) of the whole cave, the sections tinted, every fine gate a thin grey line, the section gates thick and named, the section
respawn points as red dots with their facing.
  python -E tsf_render_sections.py <out.png>
"""
import sys, os, json, math
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
sys.path.insert(0, os.path.join(ROOT, "_candidates", "tools"))
import numpy as np, mca2tg
from PIL import Image, ImageDraw

OUTP = sys.argv[1]
TINT = [(255, 236, 200), (210, 240, 210), (210, 225, 250), (245, 215, 240), (250, 250, 200)]
S = 0.8                      # px per block
panels = []
for N in (1, 2, 3, 4):
    D = os.path.join(ROOT, "plugins", "McmRace", "imported", "tsf_tunnel%d" % N)
    pts, names = mca2tg.read_mcmi(os.path.join(D, "blocks.mcmi.gz"))
    air = np.array([n.split("[")[0].split(":")[-1] in ("air", "cave_air", "void_air") for n in names]); pts = pts[~air[pts[:, 3]]]
    Y = open(os.path.join(D, "map.yml"), encoding="utf-8").read().splitlines()
    cps = [json.loads(l.strip()[2:]) for l in Y if l.strip().startswith("- {\"order\"")]
    secs = [json.loads(l.strip()[2:]) for l in Y if l.strip().startswith("- {\"name\"")]
    st = [l for l in Y if l.startswith("  strip:")][0]; strip = json.loads(st.split(":", 1)[1].split("#")[0])
    gz = {c["order"]: c["gates"][0]["gate"]["at"][1] for c in cps}
    z0, z1 = -5, int(pts[:, 2].max()) + 2; x0, x1 = int(pts[:, 0].min()), int(pts[:, 0].max()); y0, y1 = int(pts[:, 1].min()), int(pts[:, 1].max())
    W = int((z1 - z0) * S) + 120; Ht = int((x1 - x0) * S); Hs = int((y1 - y0) * S)
    im = Image.new("RGB", (W, Ht + Hs + 80), (255, 255, 255)); dr = ImageDraw.Draw(im)
    bounds = [s["from"] for s in secs]
    def secz(i): return (gz[bounds[i]] if bounds[i] else z0), (gz[bounds[i + 1]] if i + 1 < len(bounds) else z1)
    for i in range(len(secs)):
        a, b = secz(i)
        for oy, h in ((20, Ht), (40 + Ht, Hs)): dr.rectangle([100 + (a - z0) * S, oy, 100 + (b - z0) * S, oy + h], fill=TINT[i % len(TINT)])
    # blocks: top-down = solid columns, side = solid cells (x projected)
    top = np.zeros((x1 - x0 + 1, z1 - z0 + 1), bool); side = np.zeros((y1 - y0 + 1, z1 - z0 + 1), bool)
    k = (pts[:, 2] >= z0) & (pts[:, 2] <= z1)
    top[pts[k, 0] - x0, pts[k, 2] - z0] = True; side[pts[k, 1] - y0, pts[k, 2] - z0] = True
    for A, oy, lo, hi in ((top, 20, x0, x1), (side, 40 + Ht, y0, y1)):
        ys, zs = np.nonzero(A)
        for a_, z_ in zip(ys[::3].tolist(), zs[::3].tolist()):
            px = 100 + z_ * S; py = oy + (hi - lo - a_) * S
            dr.point((px, py), fill=(150, 150, 150))
    for c in cps:
        z = c["gates"][0]["gate"]["at"][1]; big = c["order"] in bounds
        for oy, h in ((20, Ht), (40 + Ht, Hs)):
            dr.line([100 + (z - z0) * S, oy, 100 + (z - z0) * S, oy + h], fill=(0, 120, 0) if big else (190, 190, 190), width=3 if big else 1)
    for i, s in enumerate(secs):
        a, _ = secz(i)
        dr.text((104 + (a - z0) * S, 22 + (i % 2) * 12), "%d %s" % (i + 1, s["name"]), fill=(0, 0, 0))
        sp = s.get("spawn") or [(strip[0] + strip[3] + 1) / 2, strip[1], (strip[2] + strip[5] + 1) / 2, 0]
        for oy, hi, lo, v in ((20, x1, x0, sp[0]), (40 + Ht, y1, y0, sp[1])):
            px = 100 + (sp[2] - z0) * S; py = oy + (hi - v) * S
            dr.ellipse([px - 4, py - 4, px + 4, py + 4], fill=(220, 0, 0))
            if oy == 20:
                ry = math.radians(sp[3]); dx, dz = -math.sin(ry), math.cos(ry)
                dr.line([px, py, px + dz * 14, py - dx * 14], fill=(220, 0, 0), width=2)
    dr.text((4, 4), "Tunnel %d - %d sections (top-down: x up; side: y up; flight left to right)" % (N, len(secs)), fill=(0, 0, 0))
    dr.text((4, 20 + Ht // 2), "top", fill=(0, 0, 0)); dr.text((4, 40 + Ht + Hs // 2), "side", fill=(0, 0, 0))
    for z in range(0, z1, 100): dr.text((100 + (z - z0) * S, Ht + Hs + 50), "z%d" % z, fill=(0, 0, 0))
    panels.append(im)
Wt = max(p.width for p in panels); img = Image.new("RGB", (Wt, sum(p.height for p in panels) + 40 + 10 * len(panels)), (255, 255, 255))
dr = ImageDraw.Draw(img)
dr.text((6, 6), "Terra Swoop Force respawn sections (owner 2026-12-07): dying = back to the red dot of your section (section 1 = the start hatch). "
        "Thick green = section gate, thin grey = fine gate (place / gap HUD only). Map by Noxcrew.", fill=(0, 0, 0))
y = 30
for p in panels: img.paste(p, (0, y)); y += p.height + 10
img.save(OUTP); print("wrote", OUTP, img.size)
