"""Random search for smooth easy / medium routes: lead along the entry heading, 1-3 free corners, tail along the rejoin heading, every corner
a constant-radius arc (fillet). Filters: length ratio, minimum radius, map bounds, land share, clearance from the hard line (and from other
chosen lines), no self approach. Writes search_<fork>_<kind>.json with the best candidates."""
import sys, os, json, math, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
import ll_forks as F, ll_routes as RT
o = F.build(); HL = o['hard']; land = o['land']; org = o['org']
XMIN, XMAX, ZMIN, ZMAX = -262, 165, 108, 508

def minr(P, k=8):
    r = 1e9
    for i in range(k, len(P) - k):
        a, b, c = P[i - k], P[i], P[i + k]
        ab, bc, ca = np.hypot(*(a - b)), np.hypot(*(b - c)), np.hypot(*(c - a))
        area = abs((b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])) / 2
        if area > 1e-6: r = min(r, ab * bc * ca / (4 * area))
    return r

def land_frac(P):
    ix = np.clip(np.round(P[:, 0]).astype(int) - org[0], 0, land.shape[0] - 1); iz = np.clip(np.round(P[:, 1]).astype(int) - org[1], 0, land.shape[1] - 1); return float(land[ix, iz].mean())

def run(fid, e0s, e1s, ratio, rmin, n, seed, others_extra, wmin, clear_min, ncorner=(1, 2, 3), box=None, top=8, tol=0.05, kind='easy'):
    f = [x for x in o['forks'] if x['id'] == fid][0]; rng = np.random.default_rng(seed)
    H = HL[::2]; extra = np.vstack(others_extra) if others_extra else np.zeros((0, 2)); allo = np.vstack([H, extra]) if len(extra) else H
    res = []; t = time.time(); C = {}
    def b(k): C[k] = C.get(k, 0) + 1
    for it in range(n):
        e0 = int(rng.choice(e0s)); e1 = int(rng.choice(e1s))
        E, X = HL[e0], HL[e1]
        tE = HL[e0 + 8] - HL[e0]; tE /= np.hypot(*tE); tX = HL[e1] - HL[e1 - 8]; tX /= np.hypot(*tX)
        Lh = F.length(HL[e0:e1 + 1]); target = ratio * Lh
        k = int(rng.choice(ncorner))
        mid = (E + X) / 2; span = target * 0.5
        cs = []
        for _ in range(k):
            cs.append(mid + rng.uniform(-span, span, 2) * np.array([1, 1]))
        u = rng.uniform(12, 0.5 * target); v = rng.uniform(12, 0.5 * target)
        pts = [E, E + tE * u] + cs + [X - tX * v, X]
        # quick polyline length gate
        pl = sum(np.hypot(*(np.asarray(pts[i + 1]) - np.asarray(pts[i]))) for i in range(len(pts) - 1))
        b('try')
        if not (target * 0.95 < pl < target * 1.30): continue
        b('pl')
        Rs = [float(rng.uniform(rmin, rmin + 30)) for _ in range(len(pts) - 2)]
        P = RT.fillet(pts, Rs)
        L = F.length(P)
        if abs(L - target) / target > tol: continue
        b('len')
        if (P[:, 0] < XMIN).any() or (P[:, 0] > XMAX).any() or (P[:, 1] < ZMIN).any() or (P[:, 1] > ZMAX).any(): continue
        mr = minr(P)
        b('bounds')
        if mr < rmin * 0.96: continue
        b('R')
        lf = land_frac(P)
        if lf < wmin: continue
        b('land')
        n_ = len(P); Q = P[int(n_ * 0.18):int(n_ * 0.82):3]
        cl = float(np.sqrt(((Q[:, None] - allo[None]) ** 2).sum(-1)).min())
        if cl < clear_min: continue
        b('clear')
        S = P[::5]; dd = np.sqrt(((S[:, None] - S[None]) ** 2).sum(-1)); idx = np.abs(np.arange(len(S))[:, None] - np.arange(len(S))[None, :])
        if (dd[idx > 8] < 26).any(): continue
        score = min(mr, 60) + 90 * lf + 0.4 * min(cl, 40) - 0.15 * abs(L / Lh - ratio) * 100
        res.append((score, dict(fork=fid, kind=kind, e0=e0, e1=e1, Lh=Lh, L=L, ratio=L / Lh, rmin=mr, land=lf, clear=cl, pts=[list(map(float, p)) for p in pts], R=Rs, line=P.tolist())))
    print(fid, C)
    res.sort(key=lambda r: -r[0])
    json.dump([r[1] for r in res[:top]], open('search_%s_%s.json' % (fid, kind), 'w'))
    return res, time.time() - t

if __name__ == '__main__':
    fid = sys.argv[1]; ratio = float(sys.argv[2]); rmin = float(sys.argv[3]); n = int(sys.argv[4]); wmin = float(sys.argv[5]); clear_min = float(sys.argv[6])
    a = list(map(int, sys.argv[7].split(','))); b = list(map(int, sys.argv[8].split(','))); kind = sys.argv[9] if len(sys.argv) > 9 else 'easy'
    f = [x for x in o['forks'] if x['id'] == fid][0]
    extra = []
    for fn in sys.argv[10:]:
        for c in json.load(open(fn))[:1]: extra.append(np.array(c['line'])[::3])
    res, dt = run(fid, [f['i0'] + x for x in a], [f['i1'] + x for x in b], ratio, rmin, n, 3, extra, wmin, clear_min, kind=kind)
    print(fid, kind, 'found', len(res), round(dt), [(round(r[1]['L']), round(r[1]['ratio'], 2), round(r[1]['rmin']), round(r[1]['land'], 2), round(r[1]['clear']), r[1]['e0'], r[1]['e1']) for r in res[:4]])
