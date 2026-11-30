"""Plan the new west return leg of the Hylur elytra loop (from original ring 42 back north to the approach of ring 36) through
the forest canopy: a clearance field over a 2-block occupancy grid of the world (occ2.npz, made from the region files), then a
2D Dijkstra over (x, z) where each column flies at its best-clearance height inside a band. Writes out/return_leg.json
(world x, y, z every ~4 blocks) and a preview PNG. Data only.

python -E -P plan_return.py <occ2.npz> <out_png>
"""
import sys, os, json, math, heapq
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from hylur_common import *
from PIL import Image, ImageDraw

OCC, PNG = sys.argv[1], sys.argv[2]
f = np.load(OCC); occ = f["occ"]; X0, Y0, Z0 = (int(v) for v in f["org"])
# west part only (the return leg runs west of the North Arc)
XA, XB = 900, 1460
ia, ib = (XA - X0) // 2, (XB - X0) // 2
o = occ[ia:ib]
print("grid", o.shape)
# clearance (cells, 2 blocks each): iterative 6-neighbour dilation, capped
K = 10
clr = np.full(o.shape, K, np.int8)
cur = o.copy(); clr[cur] = 0
for k in range(1, K):
    nxt = cur.copy()
    nxt[1:] |= cur[:-1]; nxt[:-1] |= cur[1:]
    nxt[:, 1:] |= cur[:, :-1]; nxt[:, :-1] |= cur[:, 1:]
    nxt[:, :, 1:] |= cur[:, :, :-1]; nxt[:, :, :-1] |= cur[:, :, 1:]
    clr[nxt & ~cur] = k
    cur = nxt
YLO, YHI = 112, 176                                   # flight band (world y)
ja, jb = (YLO - Y0) // 2, (YHI - Y0) // 2
band = clr[:, ja:jb, :]
best = band.max(1)                                    # best clearance per column
besty = (band.argmax(1) + ja) * 2 + Y0 + 1            # its height (lowest such)
# prefer the middle of a free stretch: height = mean of cells reaching (best) clearance
W, D = best.shape
def node(x, z): return (x - XA) // 2, (z - Z0) // 2
START = (1349, 131, 1521)                             # ring 42 (exit heading west)
GOAL = (962, 140, 326)                                # on ring 35's axis, ~80 blocks before it (F sits here: F -> 35 is straight)
s0 = node(START[0] - 30, START[2]); g0 = node(*GOAL[::2])
MINC = 5
cost = np.where(best >= MINC, 1.0 + 40.0 / (best.astype(float) ** 2), np.inf)
dist = np.full((W, D), np.inf); prev = -np.ones((W, D, 2), np.int32)
dist[s0] = 0; pq = [(0.0, s0)]
nb = [(1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (1, -1), (-1, 1), (-1, -1)]
while pq:
    dd, (x, z) = heapq.heappop(pq)
    if dd > dist[x, z]: continue
    if (x, z) == g0: break
    for a, b in nb:
        u, v = x + a, z + b
        if not (0 <= u < W and 0 <= v < D): continue
        c = cost[u, v]
        if not np.isfinite(c): continue
        nd = dd + c * math.hypot(a, b)
        if nd < dist[u, v]:
            dist[u, v] = nd; prev[u, v] = (x, z); heapq.heappush(pq, (nd, (u, v)))
path = []; n = g0
while n[0] >= 0 and tuple(n) != tuple(s0):
    path.append(n); n = tuple(prev[n])
path.append(s0); path = path[::-1]
pw = np.array([[XA + p[0] * 2 + 1, Z0 + p[1] * 2 + 1] for p in path], float)
# smooth x/z (moving average), heights: best-clearance height per column, smoothed, clamped to a gentle slope
def smooth(a, k):
    pad = np.pad(a, (k // 2, k // 2), mode="edge"); return np.convolve(pad, np.ones(k) / k, mode="valid")
pw[:, 0] = smooth(pw[:, 0], 15); pw[:, 1] = smooth(pw[:, 1], 15)
hy = np.array([besty[min(W - 1, max(0, int((p[0] - XA) // 2))), min(D - 1, max(0, int((p[1] - Z0) // 2)))] for p in pw], float)
hy = smooth(hy, 31)
L = np.r_[0, np.cumsum(np.linalg.norm(np.diff(pw, axis=0), axis=1))]
print("path %d nodes, %.0f blocks, y %d..%d" % (len(pw), L[-1], hy.min(), hy.max()))
out = [[round(p[0], 1), round(h, 1), round(p[1], 1), int(best[min(W - 1, int((p[0] - XA) // 2)), min(D - 1, int((p[1] - Z0) // 2))])] for p, h in zip(pw, hy)]
json.dump(out, open(os.path.join(HERE, "out", "return_leg.json"), "w"))
# preview: best clearance per column (bright = open), path in red
img = (np.clip(best.T.astype(float) / K, 0, 1) * 220).astype(np.uint8)
im = Image.fromarray(img).convert("RGB")
dr = ImageDraw.Draw(im)
dr.line([((p[0] - XA) / 2, (p[1] - Z0) / 2) for p in pw], fill=(255, 0, 0), width=2)
R = load_rings()
for i, r in enumerate(R):
    if XA <= r[0] < XB: dr.text(((r[0] - XA) / 2, (r[2] - Z0) / 2), str(i), fill=(255, 255, 0))
im = im.resize((im.size[0] * 2, im.size[1] * 2)); im.save(PNG); print("wrote", PNG)
