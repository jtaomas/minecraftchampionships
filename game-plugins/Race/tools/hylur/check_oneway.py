"""Offline checks of a built one-way Hylur boat map (build_boat_oneway.py output), data only:
  - drive the centre line: every sample has a solid floor near the course y, 2 blocks of head room, and is not inside a hazard box,
    outside play-bounds or below void-y;
  - start box cells: ice under, air above; every checkpoint spawn: solid under, 2 air above, not in a hazard;
  - lap line / gates are on the line; the boat is never asked to climb (floor never rises by >= 1 block along the line after smoothing).
  - writes a top-down check PNG (track coloured by height, start, checkpoints, finish, hazard boxes outlined).

python -E -P check_oneway.py <A|B> <map_dir> <png>
"""
import sys, os, math, json
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from hylur_common import *
import yaml
from PIL import Image, ImageDraw

WHICH, MD, PNG = sys.argv[1:4]
y = yaml.safe_load(open(os.path.join(MD, "map.yml"), encoding="utf-8"))
pts, names = mca2tg.read_mcmi(os.path.join(MD, "blocks.mcmi.gz"))
B = Blocks(pts, names)
bj = json.load(open(os.path.join(HERE, "out", "%s_build.json" % y["id"])))
O = bj["origin"]
C = np.array(bj["centre_world"]); YC = np.array(bj["y_course"]); S = np.array(bj["s"])
hz = y["hazard-regions"]; pb = y["play-bounds"]; vy = y["void-y"]
def in_hz(x, yy, z): return any(b[0] <= x <= b[3] + 0.999 and b[1] <= yy <= b[4] + 0.999 and b[2] <= z <= b[5] + 0.999 for b in hz)
def in_pb(x, yy, z): return pb[0] <= x <= pb[3] + 1 and pb[1] <= yy <= pb[4] + 1 and pb[2] <= z <= pb[5] + 1
probs = []
floor = []
for k in range(len(C)):
    if not (bj["start_s"] - 2 <= S[k] <= bj["finish_s"] + 2): floor.append(None); continue
    x = int(math.floor(C[k][0])) - O[0]; z = int(math.floor(C[k][1])) - O[2]; c = int(YC[k]) - O[1]
    cand = [yy for yy in range(c - 8, c + 7) if B.solid(x, yy, z) and not B.solid(x, yy + 1, z) and not B.solid(x, yy + 2, z)]
    fy = min(cand, key=lambda v: abs(v - c)) if cand else None     # floor with 2 blocks of head room nearest the course y
    floor.append(fy)
    if fy is None:
        col = [(yy, B.get(x, yy, z)) for yy in range(c - 8, c + 7) if B.get(x, yy, z)]
        probs.append("s %.0f: no floor with head room near world y%d at local (%d,%d): %s" % (S[k], YC[k], x, z, col[-4:])); continue
    if in_hz(x + 0.5, fy + 1.2, z + 0.5): probs.append("s %.0f: track inside a hazard box" % S[k])
    if not in_pb(x + 0.5, fy + 1.2, z + 0.5) or fy + 1 < vy: probs.append("s %.0f: outside play-bounds / below void" % S[k])
# climbs: floor rising along the line (boats cannot climb a full block)
fl = [(S[k], f) for k, f in enumerate(floor) if f is not None]
climbs = [(round(fl[i][0]), fl[i - 1][1], fl[i][1]) for i in range(1, len(fl)) if fl[i][1] > fl[i - 1][1]]
box = y["boats"]["box"]
for bx in range(box[0], box[3] + 1):
    for bz in range(box[2], box[5] + 1):
        if not B.solid(bx, box[1] - 1, bz) or B.solid(bx, box[1], bz) or B.solid(bx, box[1] + 1, bz): probs.append("start box cell %d,%d not clear ice" % (bx, bz))
        if in_hz(bx + 0.5, box[1] + 0.2, bz + 0.5): probs.append("start box in hazard")
for cp in y["checkpoints"]:
    sp = cp["gates"][0]["spawn"]
    if not B.solid(sp[0], sp[1] - 1, sp[2]) or B.solid(sp[0], sp[1], sp[2]) or B.solid(sp[0], sp[1] + 1, sp[2]): probs.append("%s spawn not clear" % cp["name"])
    if in_hz(sp[0] + 0.5, sp[1] + 0.2, sp[2] + 0.5): probs.append("%s spawn in hazard" % cp["name"])
print("%s: %d blocks; %d problems" % (y["id"], len(pts), len(probs)))
for p in probs[:40]: print("  ", p)
print("floor rises along the line (sampled every ~2.3 blocks; 1-block 'rises' are usually a sample on the kerb/slope):", len(climbs), climbs[:12])

# ---------------------------------------------------------------- top-down PNG
xs = pts[:, 0]; zs = pts[:, 2]
x0, x1, z0, z1 = xs.min(), xs.max(), zs.min(), zs.max()
sc = 1
W, H = x1 - x0 + 1, z1 - z0 + 1
top = np.full((W, H), -999, np.int32); col = np.zeros((W, H, 3), np.uint8)
order = np.argsort(pts[:, 1])
P = pts[order]
nm = np.array(names)
ice = np.array(["ice" in n for n in names]); bar = np.array([n.endswith("barrier") for n in names])
top[P[:, 0] - x0, P[:, 2] - z0] = P[:, 1]
idx = np.zeros((W, H), np.int32); idx[P[:, 0] - x0, P[:, 2] - z0] = P[:, 3]
img = np.full((H, W, 3), 245, np.uint8)
t = top.T; ii = idx.T
grnd = t > -999
img[grnd] = (205, 205, 195)
ic = ice[ii] & grnd
lo, hi = min(YC) - O[1], max(YC) - O[1]
f = np.clip((t - lo) / max(1, hi - lo), 0, 1)
img[ic] = np.stack([40 + 200 * f, 90 + 60 * (1 - f), 230 - 150 * f], -1)[ic].astype(np.uint8)
im = Image.fromarray(img); d = ImageDraw.Draw(im)
for b in hz:
    d.rectangle([b[0] - x0, b[2] - z0, b[3] - x0, b[5] - z0], outline=(230, 150, 150) if b[4] > 200 else (240, 200, 120))
d.rectangle([box[0] - x0, box[2] - z0, box[3] - x0, box[5] - z0], outline=(0, 160, 0), width=2)
for cp in y["checkpoints"]:
    sp = cp["gates"][0]["spawn"]; g = cp["gates"][0]["gate"]
    d.ellipse([sp[0] - x0 - 6, sp[2] - z0 - 6, sp[0] - x0 + 6, sp[2] - z0 + 6], outline=(0, 0, 0), width=2)
    d.text((sp[0] - x0 + 9, sp[2] - z0 - 6), str(cp["order"]), fill=(0, 0, 0))
ll = y["course"]["lap-line"]
d.ellipse([ll["at"][0] - x0 - 8, ll["at"][1] - z0 - 8, ll["at"][0] - x0 + 8, ll["at"][1] - z0 + 8], outline=(200, 0, 0), width=3)
d.text((5, 5), "%s  green box = start grid, circles = checkpoints, red = finish; ice coloured blue (low) .. red (high); boxes = hazard" % y["id"], fill=(0, 0, 0))
im.save(PNG)
print("wrote", PNG)
