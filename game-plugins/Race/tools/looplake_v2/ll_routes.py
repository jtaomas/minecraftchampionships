"""Revision 2 easy / medium routes: hand-placed corner points joined by straight segments and constant-radius arcs (fillets), so
every detour is built of big circular bends and straights. route(points, radius) -> 1-block polyline."""
import sys, os, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
import ll_forks as F

def fillet(P, R, n=24):
    """P: list of points (first and last are the ends, interior ones are corners). R: radius (float or list per corner)."""
    P = [np.asarray(p, float) for p in P]
    if not isinstance(R, (list, tuple)): R = [R] * (len(P) - 2)
    out = [P[0]]
    for i in range(1, len(P) - 1):
        a, b, c = P[i - 1], P[i], P[i + 1]
        u = (a - b); lu = np.hypot(*u); u /= lu; v = (c - b); lv = np.hypot(*v); v /= lv
        ang = math.acos(max(-1, min(1, u @ v)))          # interior angle between the two legs
        if ang > math.pi - 1e-3: out.append(b); continue
        r = R[i - 1]; d = r / math.tan(ang / 2)
        d = min(d, 0.5 * lu, 0.5 * lv); r = d * math.tan(ang / 2)
        t1 = b + u * d; t2 = b + v * d
        bis = (u + v); bis /= np.hypot(*bis); cen = b + bis * (r / math.sin(ang / 2))
        a1 = math.atan2(*(t1 - cen)[::-1]); a2 = math.atan2(*(t2 - cen)[::-1])
        da = (a2 - a1 + math.pi) % (2 * math.pi) - math.pi
        for t in np.linspace(0, 1, n):
            ar = a1 + da * t; out.append(cen + r * np.array([math.cos(ar), math.sin(ar)]))
    out.append(P[-1])
    return F.resample(np.array(out), 1.0)

def tangent_at(L, i, k=6):
    t = L[min(len(L) - 1, i + k)] - L[max(0, i - k)]; return t / np.hypot(*t)
