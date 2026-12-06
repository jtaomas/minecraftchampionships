"""Top-down picture of hylur_descent's building start (build_boat_oneway.py A output): the start deck, the start grid, the glass
start barrier, the direction cues and where the builder's start gate stood, next to the whole course (check_oneway.py PNG).

python -E -P render_descent_start.py <map_dir> <check_png> <out_png>
"""
import sys, os, math, json
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from hylur_common import *
import yaml
from PIL import Image, ImageDraw

MD, CHECK, OUTP = sys.argv[1:4]
y = yaml.safe_load(open(os.path.join(MD, "map.yml"), encoding="utf-8"))
pts, names = mca2tg.read_mcmi(os.path.join(MD, "blocks.mcmi.gz"))
bj = json.load(open(os.path.join(HERE, "out", "%s_build.json" % y["id"])))
O = bj["origin"]
box = y["boats"]["box"]
cx, cz = (box[0] + box[3]) // 2, (box[2] + box[5]) // 2
X0, X1, Z0, Z1 = cx - 75, cx + 15, cz - 150, cz + 22            # deck, lip, funnel and the top of the slide
YMAX = box[1] + 4
m = (pts[:, 0] >= X0) & (pts[:, 0] <= X1) & (pts[:, 2] >= Z0) & (pts[:, 2] <= Z1) & (pts[:, 1] <= YMAX)
P = pts[m]; P = P[np.argsort(P[:, 1])]
W, H = X1 - X0 + 1, Z1 - Z0 + 1
top = np.full((W, H), -999, np.int32); idx = np.zeros((W, H), np.int32)
top[P[:, 0] - X0, P[:, 2] - Z0] = P[:, 1]; idx[P[:, 0] - X0, P[:, 2] - Z0] = P[:, 3]
nm = [n.split(":")[1].split("[")[0] for n in names]
SC = 6
img = Image.new("RGB", (W * SC, H * SC + 60), (250, 250, 250)); d = ImageDraw.Draw(img)
ylo, yhi = 137 - O[1], 160 - O[1]
for i in range(W):
    for j in range(H):
        if top[i, j] == -999: continue
        n = nm[idx[i, j]]; t = top[i, j]
        if n == "blue_ice": c = (20, 40, 160)
        elif "ice" in n:
            f = min(1, max(0, (t - ylo) / (yhi - ylo))); c = (int(120 + 110 * f), int(190 - 40 * f), int(240 - 120 * f))
        elif n == "barrier": c = (255, 0, 255)                       # must not occur any more
        elif n == "light_gray_stained_glass": c = (90, 90, 90)
        elif n == "orange_stained_glass": c = (255, 150, 30)
        elif n in ("orange_concrete", "sea_lantern"): c = (230, 60, 20)
        else: c = (205, 200, 190)
        d.rectangle([i * SC, j * SC, i * SC + SC - 1, j * SC + SC - 1], fill=c)
for b in y["start"]["barrier"]:
    d.rectangle([(b[0] - X0) * SC, (b[2] - Z0) * SC, (b[0] - X0) * SC + SC - 1, (b[2] - Z0) * SC + SC - 1], fill=(120, 230, 230))
d.rectangle([(box[0] - X0) * SC, (box[2] - Z0) * SC, (box[3] - X0 + 1) * SC, (box[5] - Z0 + 1) * SC], outline=(0, 150, 0), width=3)
st = y["boats"]["step"]
x = box[0] + 0.5
while x <= box[3] + 0.5:
    z = box[2] + 0.5
    while z <= box[5] + 0.5:
        px, pz = (x - X0) * SC, (z - Z0) * SC
        d.ellipse([px - 4, pz - 4, px + 4, pz + 4], fill=(0, 150, 0)); z += st
    x += st
# the builder's start gate (deleted): world x 603..613 z 1862..1864
gx0, gz0, gx1, gz1 = 603 - O[0], 1862 - O[2], 613 - O[0], 1864 - O[2]
d.rectangle([(gx0 - X0) * SC, (gz0 - Z0) * SC, (gx1 - X0 + 1) * SC, (gz1 - Z0 + 1) * SC], outline=(220, 0, 0), width=2)
d.text(((gx1 - X0 + 2) * SC, (gz0 - Z0) * SC), "builder's barrier gate (removed)", fill=(200, 0, 0))
yaw = math.radians(y["start"]["yaw"]); fx, fz = -math.sin(yaw), math.cos(yaw)
sx, sz = (cx + 0.5 - X0) * SC, (cz + 0.5 - Z0) * SC
d.line([sx, sz, sx + fx * 160, sz + fz * 160], fill=(0, 110, 0), width=3)
for cp in y["checkpoints"][:1]:
    sp = cp["gates"][0]["spawn"]
    if X0 <= sp[0] <= X1 and Z0 <= sp[2] <= Z1:
        d.ellipse([(sp[0] - X0) * SC - 8, (sp[2] - Z0) * SC - 8, (sp[0] - X0) * SC + 8, (sp[2] - Z0) * SC + 8], outline=(0, 0, 0), width=3)
nb = (int((box[3] - box[0]) / st) + 1) * (int((box[5] - box[2]) / st) + 1)
d.text((6, H * SC + 6), "%s building start: green = start grid (%d boats, step %s) and start yaw, cyan = glass start barrier (opens at GO)," % (y["id"], nb, st), fill=(0, 0, 0))
d.text((6, H * SC + 22), "dark blue = blue-ice chevrons, orange = glass kerb markers, red = lip posts, dark grey = visible glass rails (were barriers), red box = removed gate; ice light (y137)..warm (y160)", fill=(0, 0, 0))
d.text((6, H * SC + 38), "route %s" % y["notes"]["route"], fill=(0, 0, 0))
full = Image.open(CHECK).convert("RGB")
k = img.height / full.height; full = full.resize((max(1, int(full.width * k)), img.height))
out = Image.new("RGB", (img.width + full.width + 10, img.height), (255, 255, 255))
out.paste(img, (0, 0)); out.paste(full, (img.width + 10, 0))
os.makedirs(os.path.dirname(os.path.abspath(OUTP)), exist_ok=True)
out.save(OUTP)
print("wrote", OUTP, out.size)
