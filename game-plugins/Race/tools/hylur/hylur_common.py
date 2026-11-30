"""Shared helpers for the combined Hylur imports (elytra + boat). Data only: reads the extracted Tarmac region files,
writes MCMI block files. Run with python -E from this folder (never from inside the extraction dir).

World facts (Hylur the fantasy forest, Tarmac.zip, by QuanticsBuild, private use only): world x 0..2191, z -128..2063,
ground ~y54, roof layers y>=238 (removed, as in the earlier imports)."""
import sys, os, re, math, json
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
HERE = os.path.dirname(os.path.abspath(__file__))
MCC = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
sys.path.insert(0, os.path.join(MCC, "_candidates", "tools"))
import numpy as np
import mca2tg

RING_FILE = os.path.join(MCC, "_candidates", "survey", "hylur_rings_sl.txt")
NONSOLID = re.compile(r"air$|light$|short_grass|^grass$|fern|flower|allium|orchid|bluet|tulip|daisy|poppy|dandelion|"
                      r"cornflower|rose|vine|torch|carpet|lily|sapling|bush|button|sign|banner|rail|snow\[|kelp|seagrass|"
                      r"cobweb|tripwire|string|lichen|roots|sprouts|petals|water|lava|bubble|structure_void|barrier")


def load_rings():
    R = []
    for l in open(RING_FILE):
        m = re.match(r"([\d.\-]+) ([\d.\-]+) ([\d.\-]+) .*\(([\d.\-]+),([\d.\-]+),([\d.\-]+)\) r=([\d.]+)", l)
        if m: R.append([float(v) for v in m.groups()])
    return np.array(R)


def corridor_mask(samples_xz, R, x0, z0, W, D):
    m = np.zeros((W, D), bool)
    yy, xx = np.mgrid[-R:R + 1, -R:R + 1]; disk = (xx * xx + yy * yy) <= R * R
    last = None
    for x, z in samples_xz:
        x, z = int(round(x)) - x0, int(round(z)) - z0
        if last is not None and abs(x - last[0]) + abs(z - last[1]) < 4: continue
        last = (x, z)
        a0, a1, b0, b1 = x - R, x + R + 1, z - R, z + R + 1
        ca0, cb0 = max(0, a0), max(0, b0); ca1, cb1 = min(W, a1), min(D, b1)
        if ca0 >= ca1 or cb0 >= cb1: continue
        m[ca0:ca1, cb0:cb1] |= disk[ca0 - a0:ca1 - a0, cb0 - b0:cb1 - b0]
    return m


def cut_corridor(region_dir, samples_xz, R, origin, y1=30, y2=237, tile=176, log=print):
    """Blocks of the world within R (horizontal) of the route samples, hollowed, as local pts + palette."""
    S = np.array(samples_xz, float)
    x0 = int(max(0, S[:, 0].min() - R)); x1 = int(min(2191, S[:, 0].max() + R))
    z0 = int(max(-128, S[:, 1].min() - R)); z1 = int(min(2063, S[:, 1].max() + R))
    W, D = x1 - x0 + 1, z1 - z0 + 1
    mask = corridor_mask(samples_xz, R, x0, z0, W, D)
    names = ["minecraft:air"]; gid = {"minecraft:air": 0}
    out = []; hollowed = 0
    for tx in range(x0, x1 + 1, tile):
        for tz in range(z0, z1 + 1, tile):
            ex, ez = min(x1, tx + tile - 1), min(z1, tz + tile - 1)
            sub = mask[tx - x0:ex - x0 + 1, tz - z0:ez - z0 + 1]
            if not sub.any(): continue
            g, pal, _ = mca2tg.read_box(region_dir, tx - 1, y1, tz - 1, ex + 1, y2, ez + 1)
            hollowed += mca2tg.hollow(g, pal)
            g = g[1:-1, :, 1:-1]
            g[~np.repeat(sub[:, None, :], g.shape[1], 1)] = 0
            lut = np.zeros(len(pal), np.int32)
            for i, p in enumerate(pal):
                if p not in gid: gid[p] = len(names); names.append(p)
                lut[i] = gid[p]
            xs, ys, zs = np.nonzero(g)
            out.append(np.stack([xs + tx - origin[0], ys + y1 - origin[1], zs + tz - origin[2], lut[g[xs, ys, zs]]], 1).astype(np.int32))
        log("  cut x %d..%d" % (tx, min(x1, tx + tile - 1)))
    pts = np.concatenate(out)
    return pts, names, dict(world_box=[x0, y1, z0, x1, y2, z1], hollowed=hollowed, mask=mask, mask_origin=(x0, z0))


class Blocks:
    """Sparse editable block set in local coordinates."""
    def __init__(self, pts, names):
        self.names = list(names); self.pid = {n: i for i, n in enumerate(self.names)}
        self.d = dict(zip(map(tuple, pts[:, :3].tolist()), pts[:, 3].tolist()))
        self._solid = {}

    def get(self, x, y, z):
        p = self.d.get((int(x), int(y), int(z))); return None if not p else self.names[p]

    def solid(self, x, y, z):
        p = self.d.get((int(x), int(y), int(z)))
        if not p: return False
        s = self._solid.get(p)
        if s is None:
            n = self.names[p]; s = not NONSOLID.search(n.split("[")[0].split(":")[-1]); self._solid[p] = s
        return s

    def put(self, x, y, z, name):
        k = (int(x), int(y), int(z))
        if name is None: self.d.pop(k, None); return
        if name not in self.pid: self.pid[name] = len(self.names); self.names.append(name)
        self.d[k] = self.pid[name]

    def pts(self):
        return np.array([(k[0], k[1], k[2], v) for k, v in self.d.items() if v], np.int32)


def basis(n):
    n = np.array(n, float); n /= np.linalg.norm(n)
    a = np.array([0, 1, 0.]) if abs(n[1]) < 0.9 else np.array([1, 0, 0.])
    u = np.cross(n, a); u /= np.linalg.norm(u); v = np.cross(n, u)
    return n, u, v


def ring_cells(c, n, r, step=0.02):
    n, u, v = basis(n); out = set()
    for t in np.arange(0, 2 * math.pi, step):
        p = c + r * (math.cos(t) * u + math.sin(t) * v); out.add(tuple(np.floor(p).astype(int)))
    return out


def ring_cells_ang(c, n, r, step=0.02):
    n, u, v = basis(n); out = {}
    for t in np.arange(0, 2 * math.pi, step):
        p = c + r * (math.cos(t) * u + math.sin(t) * v); out.setdefault(tuple(np.floor(p).astype(int)), t)
    return out


def disc_cells(c, n, r):
    n, u, v = basis(n); out = set()
    for a in np.arange(-r, r + 0.01, 0.5):
        for b in np.arange(-r, r + 0.01, 0.5):
            if a * a + b * b <= r * r:
                out.add(tuple(np.floor(c + a * u + b * v).astype(int)))
    return out


def box_of(cells):
    a = np.array(list(cells)); lo = a.min(0); hi = a.max(0)
    return [int(lo[0]), int(lo[1]), int(lo[2]), int(hi[0]), int(hi[1]), int(hi[2])]


def seg_dist(p, a, b):
    d = b - a; t = np.clip(np.dot(p - a, d) / max(1e-9, np.dot(d, d)), 0, 1); return float(np.linalg.norm(p - (a + t * d)))


def spline(P, step=1.0):
    P = [np.array(p, float) for p in P]; ext = [P[0] * 2 - P[1]] + P + [P[-1] * 2 - P[-2]]
    out = []; idx = []
    for i in range(1, len(ext) - 2):
        p0, p1, p2, p3 = ext[i - 1], ext[i], ext[i + 1], ext[i + 2]
        n = max(2, int(np.linalg.norm(p2 - p1) / step)); idx.append(len(out))
        for t in np.linspace(0, 1, n, endpoint=False):
            out.append(0.5 * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t ** 3))
    idx.append(len(out)); out.append(P[-1])
    return np.array(out), idx


def yl(v):
    def _np(o):
        if isinstance(o, np.integer): return int(o)
        if isinstance(o, np.floating): return round(float(o), 2)
        if isinstance(o, np.ndarray): return o.tolist()
        raise TypeError(type(o))
    return json.dumps(v, default=_np)


def hazard_boxes(top, cell, x0, z0, ylo, yfull):
    """top: 2D object array, per cell the hazard top y (int), 'F' = full height, None = no hazard. Merges x-runs."""
    out = []; W, D = top.shape
    for j in range(D):
        i = 0
        while i < W:
            v = top[i, j]
            if v is None: i += 1; continue
            k = i
            while k + 1 < W and top[k + 1, j] == v: k += 1
            t = yfull if v == "F" else int(v)
            if t > ylo: out.append([x0 + i * cell, ylo, z0 + j * cell, x0 + (k + 1) * cell - 1, t, z0 + (j + 1) * cell - 1])
            i = k + 1
    return out
