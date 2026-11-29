"""Route search, version 3: a route is built from straights and circular arcs of ONE radius R (so every bend is the same wide, constant radius).
Segments: s0, arc t1, s1, arc t2, ..., arc tk, sk. Entry point/heading and rejoin point/heading are fixed; the arc angles are random, two
straights are solved from the end-point equation. Filters: length ratio, bounds, land share, clearance, self approach."""
import sys, os, json, math, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
import ll_forks as F
o = F.build(); HL = o['hard']; land = o['land']; org = o['org']
XMIN, XMAX, ZMIN, ZMAX = -262, 165, 108, 508

def arc_pts(p, th, R, dth, n=None):
    """arc of radius R turning dth radians (left positive in map coords x right, z down: use sign convention of angle math.atan2(z,x))."""
    sgn = 1 if dth > 0 else -1
    cen = p + R * sgn * np.array([-math.sin(th), math.cos(th)])
    a0 = math.atan2(p[1] - cen[1], p[0] - cen[0])
    n = max(4, int(abs(dth) * R / 1.0)); ts = np.linspace(0, dth, n + 1)
    pts = cen + R * np.stack([np.cos(a0 + ts), np.sin(a0 + ts)], 1)
    return pts, th + dth

def build(E, thE, R, thetas, ss):
    pts = [E[None]]; p = E.copy(); th = thE
    for i, s in enumerate(ss):
        if s > 0:
            q = p + s * np.array([math.cos(th), math.sin(th)]); pts.append(np.stack([p, q])[1:]); p = q
        if i < len(thetas):
            a, th = arc_pts(p, th, R, thetas[i]); pts.append(a[1:]); p = a[-1]
    return np.vstack(pts), p, th

def endpoint(E, thE, R, thetas):
    """end position and unit tangents after each arc with zero straights (for the linear solve)."""
    p = E.copy(); th = thE; heads = [th]; offs = []
    for t in thetas:
        a, th2 = arc_pts(p, th, R, t); p = a[-1]; th = th2; heads.append(th)
    return p, heads

def land_frac(P):
    ix = np.clip(np.round(P[:, 0]).astype(int) - org[0], 0, land.shape[0] - 1); iz = np.clip(np.round(P[:, 1]).astype(int) - org[1], 0, land.shape[1] - 1); return float(land[ix, iz].mean())

def cross_free(P, H, skip=10):
    """True when polyline P (minus its first/last `skip` blocks) never crosses polyline H."""
    A = P[skip:-skip]
    a0 = A[:-1][:, None, :]; a1 = A[1:][:, None, :]; b0 = H[:-1][None]; b1 = H[1:][None]
    def ccw(p, q, r): return (r[..., 1] - p[..., 1]) * (q[..., 0] - p[..., 0]) - (q[..., 1] - p[..., 1]) * (r[..., 0] - p[..., 0])
    d1 = ccw(a0, a1, b0); d2 = ccw(a0, a1, b1); d3 = ccw(b0, b1, a0); d4 = ccw(b0, b1, a1)
    return not (((d1 * d2) < 0) & ((d3 * d4) < 0)).any()

def search(fid, e0s, e1s, ratio, Rrange, n, seed, wmin, clear_min, extra=None, tol=0.06, top=10, kind='easy', ks=(2, 3, 4, 5), minstraight=0.0, templates=None, jitter=25):
    f = [x for x in o['forks'] if x['id'] == fid][0]; rng = np.random.default_rng(seed)
    allo = HL[::2] if not extra else np.vstack([HL[::2]] + extra)
    res = []; C = {}
    def b(k): C[k] = C.get(k, 0) + 1
    for it in range(n):
        e0 = int(rng.choice(e0s)); e1 = int(rng.choice(e1s))
        E, X = HL[e0], HL[e1]
        tE = HL[e0 + 8] - HL[e0]; thE = math.atan2(tE[1], tE[0]); tX = HL[e1] - HL[e1 - 8]; thX = math.atan2(tX[1], tX[0])
        Lh = F.length(HL[e0:e1 + 1]); target = ratio * Lh
        R = float(rng.uniform(*Rrange)); k = int(rng.choice(ks))
        if templates:
            tp = templates[int(rng.integers(len(templates)))]; k = len(tp)
            th = np.radians(np.array(tp, float) + rng.uniform(-jitter, jitter, k))
        else:
            th = rng.uniform(math.radians(25), math.radians(165), k) * rng.choice([-1, 1], k)
        dth = (thX - thE + math.pi) % (2 * math.pi) - math.pi
        m = int(rng.choice([-1, 0, 1]))
        th[-1] = dth + 2 * math.pi * m - th[:-1].sum()
        if abs(th[-1]) > math.radians(200) or abs(th[-1]) < math.radians(8): continue
        b('try')
        # solve two straights (indices ia, ib) so that the end point equals X
        base, heads = endpoint(E, thE, R, th)
        # straight j (0..k) is travelled with heading heads[j]
        ia, ib, ic = (int(x) for x in rng.choice(np.arange(k + 1), 3, replace=False))
        s = rng.uniform(0, target * 0.25, k + 1) * (rng.random(k + 1) < 0.6)
        s[[ia, ib, ic]] = 0
        disp = sum(s[j] * np.array([math.cos(heads[j]), math.sin(heads[j])]) for j in range(k + 1))
        need = X - base - disp
        Ssum = target - R * np.abs(th).sum() - s.sum()
        A = np.array([[math.cos(heads[ia]), math.cos(heads[ib]), math.cos(heads[ic])], [math.sin(heads[ia]), math.sin(heads[ib]), math.sin(heads[ic])], [1.0, 1.0, 1.0]])
        if abs(np.linalg.det(A)) < 0.08: continue
        sol = np.linalg.solve(A, np.array([need[0], need[1], Ssum]))
        if (sol < minstraight).any(): continue
        s[ia], s[ib], s[ic] = sol
        b('solve')
        L = s.sum() + R * np.abs(th).sum()
        if abs(L - target) / target > tol: continue
        b('len')
        P, pend, thend = build(E, thE, R, th, s)
        if np.hypot(*(pend - X)) > 1.0: continue
        if (P[:, 0] < XMIN).any() or (P[:, 0] > XMAX).any() or (P[:, 1] < ZMIN).any() or (P[:, 1] > ZMAX).any(): continue
        b('bounds')
        lf = land_frac(P)
        if lf < wmin: continue
        b('land')
        if not cross_free(P, HL[::2]) or any(not cross_free(P, e) for e in (extra or [])): continue
        b('cross')
        n_ = len(P); Q = P[int(n_ * 0.30):int(n_ * 0.70):3]
        cl = float(np.sqrt(((Q[:, None] - allo[None]) ** 2).sum(-1)).min())
        if cl < clear_min: continue
        b('clear')
        S = P[::5]; dd = np.sqrt(((S[:, None] - S[None]) ** 2).sum(-1)); idx = np.abs(np.arange(len(S))[:, None] - np.arange(len(S))[None, :])
        if (dd[idx > 8] < 26).any(): continue
        b('self')
        longest = s.max()
        score = 0.6 * min(R, 70) + 90 * lf + 0.4 * min(cl, 40) - 40 * abs(L / Lh - ratio)
        res.append((score, dict(fork=fid, kind=kind, e0=e0, e1=e1, Lh=Lh, L=float(L), ratio=float(L / Lh), R=R, thetas_deg=[float(math.degrees(t)) for t in th], straights=[float(x) for x in s], land=lf, clear=cl, line=F.resample(P, 1.0).tolist())))
    res.sort(key=lambda r: -r[0])
    return res, C

TEMPLATES = {
    'bump': [[90, -90, -90, 90], [-90, 90, 90, -90], [90, -90, -90, 90, 0], [-90, 90, 90, -90, 0]],     # S-shift out, S-shift back (one smooth lobe)
    'nloop': [[90, -180, 90], [-90, 180, -90], [90, -150, 90], [-90, 150, -90]],                       # out, wide U-turn, back
    'free': None,
}
if __name__ == '__main__':
    fid = sys.argv[1]; ratio = float(sys.argv[2]); Rlo, Rhi = float(sys.argv[3]), float(sys.argv[4]); n = int(sys.argv[5]); wmin = float(sys.argv[6]); clear_min = float(sys.argv[7])
    a = list(map(int, sys.argv[8].split(','))); b = list(map(int, sys.argv[9].split(','))); kind = sys.argv[10]; tpl = sys.argv[11]; tag = sys.argv[12]
    f = [x for x in o['forks'] if x['id'] == fid][0]
    extra = []
    for fn in sys.argv[13:]:
        d = json.load(open(fn)); extra.append(np.array(d[0]['line'] if isinstance(d, list) else d['line'])[::3])
    res, C = search(fid, [f['i0'] + x for x in a], [f['i1'] + x for x in b], ratio, (Rlo, Rhi), n, 5, wmin, clear_min, extra, kind=kind, templates=TEMPLATES[tpl], tol=float(os.environ.get('TOL', '0.06')), jitter=float(os.environ.get('JIT', '25')))
    print(fid, kind, C, len(res))
    json.dump([r[1] for r in res[:12]], open('arcs_%s_%s_%s.json' % (fid, kind, tag), 'w'))
    for r in res[:4]: print(round(r[0]), {k: (round(v, 2) if isinstance(v, float) else v) for k, v in r[1].items() if k not in ('line', 'straights', 'thetas_deg')}, [round(t) for t in r[1]['thetas_deg']], [round(x) for x in r[1]['straights']])
