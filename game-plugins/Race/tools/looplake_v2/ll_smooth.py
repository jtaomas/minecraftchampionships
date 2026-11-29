"""Loop Lake v2 revision 2: SMOOTH easy / medium detours. A detour is a path whose CURVATURE is a gentle piecewise-linear function of
distance (so it is made of wide, near constant-radius arcs, never hairpins). Levenberg-Marquardt finds the curvature knots that bring the path
from the fork entry (with the entry heading) to the rejoin point (with the rejoin heading) at the target length; many random starts, then
the best one that stays on land and keeps clear of the other lines is kept. Everything fixed-seed."""
import sys, os, json, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
import ll_forks as F

CACHE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "smooth_lines.json")
EASY_RATIO = 1.75
MED_RATIO = 1.40
NK = 9

def integrate(E, th0, kn, L):
    """kn: (NK,) curvature knots (1/blocks), path of length L from E with heading th0, 1-block steps. Returns (n,2) points, end heading."""
    n = int(round(L)); s = np.linspace(0, L, n + 1)
    kap = np.interp(s, np.linspace(0, L, len(kn)), kn)
    th = th0 + np.concatenate([[0], np.cumsum(0.5 * (kap[1:] + kap[:-1]) * np.diff(s))])
    dx = np.cos(th[:-1] + 0.5 * np.diff(th)) * np.diff(s); dy = np.sin(th[:-1] + 0.5 * np.diff(th)) * np.diff(s)
    P = np.stack([E[0] + np.concatenate([[0], np.cumsum(dx)]), E[1] + np.concatenate([[0], np.cumsum(dy)])], 1)
    return P, th[-1]

KCAP = [1 / 40.0]
VIA = [None]    # list of (fraction, (x,y))
def residual(kn, E, th0, X, thX, L, lam):
    P, thE = integrate(E, th0, kn, L)
    dth = (thE - thX + math.pi) % (2 * math.pi) - math.pi
    hinge = np.maximum(np.abs(kn) - KCAP[0], 0) * 3000
    via = []
    if VIA[0]:
        for fr, q in VIA[0]: via.append((P[min(len(P) - 1, int(fr * (len(P) - 1)))] - np.asarray(q)) * 0.6)
    return np.concatenate([P[-1] - X, [dth * 12.0], lam * np.diff(kn) * 400, lam * 0.3 * kn * 400, hinge] + [np.ravel(v) for v in via]) , P

def lm(kn, E, th0, X, thX, L, lam=0.08, it=50):
    mu = 1e-2
    r, _ = residual(kn, E, th0, X, thX, L, lam); c = r @ r
    for _ in range(it):
        J = np.zeros((len(r), len(kn)))
        for j in range(len(kn)):
            d = np.zeros(len(kn)); d[j] = 1e-5
            J[:, j] = (residual(kn + d, E, th0, X, thX, L, lam)[0] - r) / 1e-5
        for _ in range(8):
            step = np.linalg.solve(J.T @ J + mu * np.eye(len(kn)), -J.T @ r)
            r2, _ = residual(kn + step, E, th0, X, thX, L, lam); c2 = r2 @ r2
            if c2 < c: kn = kn + step; r = r2; c = c2; mu = max(mu * 0.4, 1e-9); break
            mu *= 4
        else: break
    return kn, r

def land_frac(P, land, org):
    ix = np.clip(np.round(P[:, 0]).astype(int) - org[0], 0, land.shape[0] - 1); iz = np.clip(np.round(P[:, 1]).astype(int) - org[1], 0, land.shape[1] - 1)
    return float(land[ix, iz].mean())

def clearance(P, others, lo=0.20, hi=0.80):
    n = len(P); Q = P[int(n * lo):int(n * hi):3]
    if not len(others): return 1e9
    return float(np.sqrt(((Q[:, None, :] - others[None, :, :]) ** 2).sum(-1)).min())

def self_clear(P):
    Q = P[::4]; d = np.sqrt(((Q[:, None, :] - Q[None, :, :]) ** 2).sum(-1)); idx = np.abs(np.arange(len(Q))[:, None] - np.arange(len(Q))[None, :])
    return float(d[idx > 14].min()) if (idx > 14).any() else 1e9

STAT = {}
def bump(k): STAT[k] = STAT.get(k, 0) + 1

def solve(HL, land, org, e0s, e1s, ratio, rmin, others, seed, nstart=60, wmax=0.3, clear_min=22, selfmin=26, extra_len=0.0, i0=None, i1=None, ext_pen=0.35, e0fixed_tan=None):
    rng = np.random.default_rng(seed); best = None; KCAP[0] = 1.0 / rmin
    for e0 in e0s:
        for e1 in e1s:
            Lh = F.length(HL[e0:e1 + 1]); L = ratio * Lh + extra_len
            E, X = HL[e0], HL[e1]
            tE = HL[e0 + 8] - HL[e0]; thE = math.atan2(tE[1], tE[0]); tX = HL[e1] - HL[e1 - 8]; thX = math.atan2(tX[1], tX[0])
            dth = (thX - thE + math.pi) % (2 * math.pi) - math.pi
            for m in (-1, 0, 1):
                kbar = (dth + 2 * math.pi * m) / L
                for rep in range(nstart // 3):
                    ph = rng.uniform(0, 2 * math.pi); am = rng.uniform(0, 1.0 / rmin) * rng.integers(0, 2); fq = rng.uniform(0.5, 2.0)
                    kn0 = kbar + am * np.sin(np.linspace(0, 2 * math.pi * fq, NK) + ph) + rng.normal(0, 0.003, NK)
                    kn, r = lm(kn0, E, thE, X, thX, L)
                    P, thend = integrate(E, thE, kn, L)
                    perr = np.hypot(*(P[-1] - X))
                    bump('try')
                    if perr > 1.5: continue
                    bump('conv')
                    rad = 1.0 / max(np.abs(kn).max(), 1e-6)
                    # true min radius on the sampled polyline
                    if rad < rmin: continue
                    bump('rad')
                    lf = land_frac(P, land, org)
                    if lf < 1 - wmax: continue
                    bump('land')
                    ca = clearance(P, others)
                    if ca < clear_min: continue
                    bump('clear')
                    if self_clear(P) < selfmin: continue
                    score = min(rad, 70) - 25 * np.std(kn) / max(np.abs(kn).mean(), 1e-6) + 160 * lf
                    if i0 is not None: score -= ext_pen * (max(0, i0 - e0) + max(0, e1 - i1))
                    if best is None or score > best[0]:
                        best = (score, dict(e0=int(e0), e1=int(e1), line=P.tolist(), rmin=float(rad), land=float(lf), L=float(L), Lh=float(Lh), clear=ca, kn=kn.tolist()))
    return best

def min_radius(P, k=6):
    P = F.resample(np.asarray(P), 1.0); r = []
    for i in range(k, len(P) - k):
        a, b, c = P[i - k], P[i], P[i + k]
        ab, bc, ca = np.hypot(*(a - b)), np.hypot(*(b - c)), np.hypot(*(c - a))
        area = abs((b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])) / 2
        r.append(1e9 if area < 1e-6 else ab * bc * ca / (4 * area))
    return float(min(r)), float(np.median(r))


def solve_via(HL, land, org, e0, e1, ratio, rmin, others, seed, vias, rng_starts=3, wmax=0.3, clear_min=22, selfmin=26, extra_len=0.0, via_tol=7.0):
    """Try every candidate via-point set in `vias` (list of lists of (frac, (x,y)))."""
    rng = np.random.default_rng(seed); best = None; KCAP[0] = 1.0 / rmin
    Lh = F.length(HL[e0:e1 + 1]); L = ratio * Lh + extra_len
    E, X = HL[e0], HL[e1]
    tE = HL[e0 + 8] - HL[e0]; thE = math.atan2(tE[1], tE[0]); tX = HL[e1] - HL[e1 - 8]; thX = math.atan2(tX[1], tX[0])
    dth = (thX - thE + math.pi) % (2 * math.pi) - math.pi
    for vs in vias:
        VIA[0] = vs
        for rep in range(rng_starts):
            m = int(rng.integers(-1, 2)); kbar = (dth + 2 * math.pi * m) / L
            am = rng.uniform(0, 1.0 / rmin) * rng.integers(0, 2); ph = rng.uniform(0, 2 * math.pi); fq = rng.uniform(0.5, 2.0)
            kn0 = kbar + am * np.sin(np.linspace(0, 2 * math.pi * fq, NK) + ph)
            kn, r = lm(kn0, E, thE, X, thX, L)
            P, _ = integrate(E, thE, kn, L)
            bump('try')
            if np.hypot(*(P[-1] - X)) > 1.5: continue
            bump('conv')
            if any(np.hypot(*(P[min(len(P) - 1, int(fr * (len(P) - 1)))] - np.asarray(q))) > via_tol for fr, q in vs): continue
            bump('via')
            rad = 1.0 / max(np.abs(kn).max(), 1e-6)
            if rad < rmin * 0.97: continue
            bump('rad')
            lf = land_frac(P, land, org)
            if lf < 1 - wmax: continue
            bump('land')
            if clearance(P, others) < clear_min: continue
            bump('clear')
            if self_clear(P) < selfmin: continue
            score = min(rad, 70) - 25 * np.std(kn) / max(np.abs(kn).mean(), 1e-6) + 160 * lf
            if best is None or score > best[0]:
                best = (score, dict(e0=int(e0), e1=int(e1), line=P.tolist(), rmin=float(rad), land=float(lf), L=float(L), Lh=float(Lh), clear=clearance(P, others), kn=kn.tolist(), via=[[fr, list(q)] for fr, q in vs]))
    VIA[0] = None
    return best


# ---- lobe family: a heavily smoothed copy of the hard section, pushed sideways by one smooth bump ------------------------------
def base_curve(HL, e0, e1, w, passes=3, ext=70):
    lo, hi = max(0, e0 - ext), min(len(HL) - 1, e1 + ext)
    S_ = F.smooth(HL[lo:hi + 1], w, passes)
    return S_[e0 - lo:e1 - lo + 1]

def lobe(B, A, side, p, g):
    t = np.linspace(0, 1, len(B)); T = np.gradient(B, axis=0); T /= np.maximum(1e-9, np.hypot(*T.T))[:, None]
    N = np.stack([T[:, 1], -T[:, 0]], 1) * side
    tt = t ** g / (t ** g + (1 - t) ** g)                     # skew the peak position
    f = A * np.sin(np.pi * tt) ** p
    return B + N * f[:, None]

def solve_lobe(HL, land, org, e0s, e1s, ratio, rmin, others, wmax=0.3, clear_min=22, i0=None, i1=None, ext_pen=0.3, sides=(1, -1), verbose=False):
    best = None
    for e0 in e0s:
        for e1 in e1s:
            Lh = F.length(HL[e0:e1 + 1]); target = ratio * Lh
            for w in (25, 40, 60):
                B = base_curve(HL, e0, e1, w)
                B[0] = HL[e0]; B[-1] = HL[e1]
                for side in sides:
                    for p in (0.45, 0.6, 0.8, 1.0):
                        for g in (0.7, 1.0, 1.4):
                            lo_, hi_ = 5, 150
                            for A in range(10, 170, 6):
                                C = lobe(B, A, side, p, g)
                                L = F.length(C)
                                if abs(L - target) / target > 0.035: continue
                                R, Rmed = min_radius(C, 10)
                                if R < rmin: continue
                                lf = land_frac(C, land, org)
                                if lf < 1 - wmax: continue
                                if clearance(C, others, 0.18, 0.82) < clear_min: continue
                                if self_clear(C) < 24: continue
                                score = min(R, 80) + 0.25 * min(Rmed, 120) + 100 * lf - (ext_pen * (max(0, i0 - e0) + max(0, e1 - i1)) if i0 is not None else 0)
                                if best is None or score > best[0]:
                                    best = (score, dict(e0=int(e0), e1=int(e1), line=C.tolist(), rmin=R, rmed=Rmed, land=lf, L=L, Lh=Lh, clear=clearance(C, others, 0.18, 0.82), params=dict(w=w, side=side, p=p, g=g, A=A)))
    return best
