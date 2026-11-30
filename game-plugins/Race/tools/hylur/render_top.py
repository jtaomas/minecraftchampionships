"""Top-down preview of a staged Hylur map with its route drawn on.  python -E render_top.py <staged_dir> <out_png> [scale]
Reads blocks.mcmi.gz + map.yml (checkpoint gates, spawns, arrows, lap line, start strip) and, if present, the build json
in tools/hylur/out (route line)."""
import sys, os, json, re, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))   # python -P drops the script folder
from hylur_common import *
from PIL import Image, ImageDraw, ImageFont

D, PNG = sys.argv[1], sys.argv[2]; SC = float(sys.argv[3]) if len(sys.argv) > 3 else 1.0
pts, names = mca2tg.read_mcmi(os.path.join(D, "blocks.mcmi.gz"))
Y = {}
for l in open(os.path.join(D, "map.yml"), encoding="utf-8"):
    m = re.match(r"^(\w[\w-]*): (.*)$", l)
    if m:
        try: Y[m.group(1)] = json.loads(m.group(2))
        except Exception: Y[m.group(1)] = m.group(2)
mid = Y.get("id", "?").strip('"')
txt = open(os.path.join(D, "map.yml"), encoding="utf-8").read()
def section(name):
    m = re.search(r"^%s:\n((?:  .*\n)+)" % name, txt, re.M)
    return [json.loads(l[4:]) for l in m.group(1).splitlines() if l.startswith("  - ")] if m else []
cps = section("checkpoints"); arrows = section("arrows")
lap = json.loads(re.search(r"lap-line: (.*)", txt).group(1))
strip = json.loads(re.search(r"strip: (.*)", txt).group(1))
if len(strip) == 3: strip = strip + strip

def colour(n):
    b = n.split("[")[0].split(":")[-1]
    for k, c in (("packed_ice", (150, 190, 245)), ("blue_ice", (120, 170, 240)), ("ice", (170, 205, 250)), ("water", (50, 90, 200)),
                 ("froglight", (240, 200, 90)), ("spruce_leaves", (200, 40, 40)), ("leaves", (40, 110, 45)), ("grass_block", (85, 140, 60)),
                 ("moss", (80, 130, 55)), ("log", (100, 75, 45)), ("wood", (100, 75, 45)), ("concrete", (230, 230, 230)),
                 ("barrier", (255, 0, 255)), ("glass", (200, 230, 255)), ("stone", (120, 120, 120)), ("dirt", (110, 85, 60)),
                 ("sand", (220, 205, 150)), ("mushroom", (190, 160, 120)), ("purple", (130, 70, 160)), ("planks", (160, 120, 80))):
        if k in b: return c
    return (110, 120, 100)

x0, z0 = pts[:, 0].min(), pts[:, 2].min(); W = pts[:, 0].max() - x0 + 1; H = pts[:, 2].max() - z0 + 1
order = np.lexsort((pts[:, 1],)); P = pts[order]
top = np.full((W, H), -1, np.int64); ty = np.full((W, H), -999)
top[P[:, 0] - x0, P[:, 2] - z0] = P[:, 3]; ty[P[:, 0] - x0, P[:, 2] - z0] = P[:, 1]
lut = np.array([colour(n) for n in names], np.float32)
img = np.zeros((H, W, 3), np.float32) + 25
m = top >= 0
c = lut[top[m]]; shade = np.clip(0.55 + (ty[m] + 40) / 260.0, 0.45, 1.15)[:, None]
img[np.nonzero(m)[1], np.nonzero(m)[0]] = c * shade
im = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8)).convert("RGB")
if SC != 1: im = im.resize((int(W * SC), int(H * SC)), Image.LANCZOS)
dr = ImageDraw.Draw(im)
try: F = ImageFont.truetype("arial.ttf", max(12, int(16 * SC * 1.6))); FS = ImageFont.truetype("arial.ttf", max(10, int(12 * SC * 1.6)))
except Exception: F = FS = ImageFont.load_default()
T = lambda x, z: ((x - x0) * SC, (z - z0) * SC)
bj = os.path.join(HERE, "out", mid + "_build.json")
if os.path.exists(bj):
    b = json.load(open(bj)); O = b["origin"]
    line = b.get("centre_world") or b.get("route_world")
    if b.get("rings_local"):
        R = b["rings_local"]; line = [b["gantry_local"]] + R + [b["finish_local"]]
        dr.line([T(p[0], p[2]) for p in line], fill=(255, 255, 255), width=max(2, int(3 * SC * 1.5)))
        for i, (p, r) in enumerate(zip(R, b["radius"])):
            q = T(p[0], p[2]); rr = r * SC + 2
            dr.ellipse([q[0] - rr, q[1] - rr, q[0] + rr, q[1] + rr], outline=(255, 200, 0), width=3)
            dr.text((q[0] + rr + 2, q[1] - 8), "%d (y%d)" % (i + 1, p[1] + O[1]), fill=(255, 220, 80), font=FS, stroke_width=2, stroke_fill=(0, 0, 0))
        line = None
    if line:
        line = [T(p[0] - O[0], p[-1] - O[2]) for p in line]
        dr.line(line, fill=(255, 255, 255), width=max(2, int(3 * SC * 1.5)))
for a in arrows:
    x, z = a["at"]; dx, dz = a["dir"]; s = a.get("size", 5) * 1.2
    col = (255, 150, 0) if a.get("style") == "turn" else (255, 255, 0)
    tip = T(x + dx * s, z + dz * s); l = T(x - dx * s * .6 - dz * s * .7, z - dz * s * .6 + dx * s * .7); r = T(x - dx * s * .6 + dz * s * .7, z - dz * s * .6 - dx * s * .7)
    dr.polygon([tip, l, T(x, z), r], fill=col, outline=(0, 0, 0))
for cp in cps:
    for g in cp["gates"]:
        x, z = g["gate"]["at"]; dx, dz = g["gate"]["dir"]; w = g["gate"].get("width", 17) / 2
        dr.line([T(x - dz * w, z + dx * w), T(x + dz * w, z - dx * w)], fill=(0, 255, 120), width=max(2, int(3 * SC * 1.5)))
        sx, sz = g["spawn"][0], g["spawn"][2]
        dr.text(T(x + dz * w + 3, z - dx * w), str(cp["order"]), fill=(0, 255, 120), font=FS, stroke_width=2, stroke_fill=(0, 0, 0))
        yaw = math.radians(g["spawn"][3]); fx, fz = -math.sin(yaw), math.cos(yaw)
        dr.line([T(sx, sz), T(sx + fx * 9, sz + fz * 9)], fill=(255, 0, 255), width=2)
x, z = lap["at"]; dx, dz = lap["dir"]; w = lap.get("width", 17) / 2
dr.line([T(x - dz * w, z + dx * w), T(x + dz * w, z - dx * w)], fill=(255, 40, 40), width=max(3, int(5 * SC * 1.5)))
dr.text(T(x + 12, z), "FINISH", fill=(255, 60, 60), font=F, stroke_width=2, stroke_fill=(0, 0, 0))
dr.rectangle([T(strip[0], strip[2]), T(strip[3] + 1, strip[5] + 1)], outline=(0, 255, 255), width=3)
dr.text(T(strip[3] + 6, strip[2]), "START", fill=(0, 255, 255), font=F, stroke_width=2, stroke_fill=(0, 0, 0))
dr.text((10, 10), "%s - %s  (%d checkpoints, %d arrows)" % (mid, Y.get("name", ""), len(cps), len(arrows)), fill=(255, 255, 255), font=F, stroke_width=2, stroke_fill=(0, 0, 0))
im.save(PNG); print("wrote", PNG, im.size)
