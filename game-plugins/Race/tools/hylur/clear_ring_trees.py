"""Hylur elytra (hylur_elytra): clear the trees that fill ring 96 (and ring 78) (owner 2026-12-06: "ring 95 or 96 is inside a tree, nobody could finish").

Ring 96 (local centre -296.6 94.4 343.3, opening radius 7.2) sits inside a big custom tree (dark oak wood, gray terracotta,
brown glass panes). The course is mandatory, so a racer who cannot fly through ring 96 gets MISSED RING at ring 97 and never
reaches the finish. This removes every block of that tree (anything that is not a ring frame block) inside:
  - the ring 96 opening (radius 7.2, 6 blocks either side of the ring plane), and
  - a 4.5-block tube along the straight lines ring 95 -> ring 96 -> ring 97.
The same is done for ring 78 (a dark oak branch through its opening, found by a scan of all 99 rings).
Idempotent; edits blocks.mcmi.gz in place. Run for both copies:
  python -E clear_ring_trees.py plugins/McmRace/imported/hylur_elytra plugins/McmRace/_staged/hylur_elytra
"""
import sys, os, re, gzip, struct, json
import numpy as np

RINGS = (78, 96)
KEEP = ("froglight", "sea_lantern", "concrete", "glazed_terracotta")     # ring frames, finish ring


def ring(yml, k):
    m = re.search(r'"order": %d, "name": "ring %d".*?"ring": \[([^\]]*)\]' % (k, k), yml)
    v = list(map(float, m.group(1).split(",")))
    return np.array(v[:3]), np.array(v[3:6]) / np.linalg.norm(v[3:6]), v[6]


def seg(P, a, b):
    ab = b - a
    t = np.clip(((P - a) @ ab) / (ab @ ab), 0, 1)
    return np.linalg.norm(P - (a + t[:, None] * ab), axis=1)


def run(folder):
    f = os.path.join(folder, "blocks.mcmi.gz")
    data = gzip.open(f, "rb").read()
    assert data[:4] == b"MCMI"
    o = 8
    n, = struct.unpack(">i", data[o:o + 4]); o += 4
    names = []
    for _ in range(n):
        l, = struct.unpack(">H", data[o:o + 2]); o += 2
        names.append(data[o:o + l].decode("utf-8")); o += l
    cnt, = struct.unpack(">i", data[o:o + 4]); o += 4
    dt = np.dtype([("x", ">i2"), ("y", ">i2"), ("z", ">i2"), ("p", ">i4")])
    arr = np.frombuffer(data[o:o + cnt * 10], dtype=dt)
    yml = open(os.path.join(folder, "map.yml"), encoding="utf-8").read()
    P = np.stack([arr["x"], arr["y"], arr["z"]], 1).astype(float) + 0.5
    keepname = np.array([any(s in nm for s in KEEP) for nm in names])
    rm = []
    for k in RINGS:
        cp, _, _ = ring(yml, k - 1); c, nv, r = ring(yml, k); cn, _, _ = ring(yml, k + 1)
        idx = np.nonzero(np.linalg.norm(P - c, axis=1) <= 40)[0]; Q = P[idx]
        q = Q - c; ax = q @ nv; rad = np.linalg.norm(q - ax[:, None] * nv, axis=1)
        inside = ((np.abs(ax) <= 6) & (rad <= r)) | (seg(Q, cp, c) <= 4.5) | (seg(Q, c, cn) <= 4.5)
        hit = idx[inside & ~keepname[arr["p"][idx]]]
        print(folder, "ring", k, "removing", len(hit), "tree blocks")
        rm.extend(hit.tolist())
    rm = np.unique(np.array(rm, int))
    if not len(rm): return
    mask = np.ones(cnt, bool); mask[rm] = False
    out = arr[mask]
    with gzip.open(f, "wb", compresslevel=6) as g:
        g.write(data[:o - 4]); g.write(struct.pack(">i", len(out))); g.write(out.tobytes())


if __name__ == "__main__":
    for d in sys.argv[1:]: run(d)
