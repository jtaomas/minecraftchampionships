"""Top-down previews of a map with its blue-ice arrows (add_blue_arrows.py).  python -E -P render_arrows.py <map_dir> <out_prefix> [scale] [zoom x,z,half,scale ...]
Draws every ice column (packed = light, ice = lighter, blue = dark blue, ground = grey; stacked tracks: highest ice wins), then an orange tick
from each logged arrow's centre along its direction. <out_prefix>_top.png = whole course; one <out_prefix>_zoomN.png per zoom window
(local x,z centre, half size, pixels per block), drawn without ticks so the block pattern itself can be read."""
import sys, os, json
import numpy as np
from PIL import Image, ImageDraw
HERE = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, os.path.join(HERE, "..", "tsf"))
from mcmi_edit import Mcmi
D, OUT = sys.argv[1], sys.argv[2]; SC = float(sys.argv[3]) if len(sys.argv) > 3 else 1.0; ZOOMS = [list(map(float, z.split(","))) for z in sys.argv[4:]]
M = Mcmi(os.path.join(D, "blocks.mcmi.gz"))
mid = None
for f in os.listdir(os.path.join(HERE, "out")):
    pass
cols = {}; ground = {}
for (x, y, z), v in M.cells.items():
    n = v.split("[")[0]
    if n in ("minecraft:blue_ice", "minecraft:packed_ice", "minecraft:ice"):
        if (x, z) not in cols or y > cols[(x, z)][0]: cols[(x, z)] = (y, n)
    elif n != "minecraft:air" and n not in ("minecraft:cave_air",):
        if "leaves" not in n and "vine" not in n and (x, z) not in ground: ground[(x, z)] = 1
COL = {"minecraft:blue_ice": (25, 55, 215), "minecraft:packed_ice": (175, 215, 250), "minecraft:ice": (205, 235, 255)}
xs = [k[0] for k in cols]; zs = [k[1] for k in cols]; x0, x1, z0, z1 = min(xs) - 10, max(xs) + 10, min(zs) - 10, max(zs) + 10
base = np.zeros((z1 - z0 + 1, x1 - x0 + 1, 3), np.uint8); base[:] = (28, 34, 30)
for (x, z) in ground:
    if x0 <= x <= x1 and z0 <= z <= z1: base[z - z0, x - x0] = (70, 80, 70)
for (x, z), (y, n) in cols.items(): base[z - z0, x - x0] = COL[n]
arrows = []
for f in os.listdir(os.path.join(HERE, "out")):
    if f.endswith("_arrows.json"):
        j = json.load(open(os.path.join(HERE, "out", f)))
        if os.path.basename(os.path.normpath(D)) in (j["id"],) or j["id"] in os.path.basename(os.path.normpath(D)): arrows = j["arrows"]
im = Image.fromarray(base).resize((int(base.shape[1] * SC), int(base.shape[0] * SC)), Image.NEAREST); dr = ImageDraw.Draw(im)
T = lambda x, z: ((x - x0) * SC, (z - z0) * SC)
for a in arrows:
    (x, z), (dx, dz) = a["at"], a["dir"]
    dr.line([T(x, z), T(x + dx * 7, z + dz * 7)], fill=(255, 140, 0), width=max(1, int(SC)))
    dr.ellipse([T(x + dx * 7, z + dz * 7)[0] - 2, T(x + dx * 7, z + dz * 7)[1] - 2, T(x + dx * 7, z + dz * 7)[0] + 2, T(x + dx * 7, z + dz * 7)[1] + 2], fill=(255, 60, 0))
im.save(OUT + "_top.png"); print("wrote", OUT + "_top.png", im.size, "%d arrows" % len(arrows))
for i, (cx, cz, hf, zs_) in enumerate(ZOOMS):
    ax0, ax1, az0, az1 = int(cx - hf - x0), int(cx + hf - x0), int(cz - hf - z0), int(cz + hf - z0)
    crop = Image.fromarray(base[max(0, az0):az1, max(0, ax0):ax1]); crop = crop.resize((int(crop.width * zs_), int(crop.height * zs_)), Image.NEAREST)
    crop.save("%s_zoom%d.png" % (OUT, i + 1)); print("wrote %s_zoom%d.png" % (OUT, i + 1), crop.size)
