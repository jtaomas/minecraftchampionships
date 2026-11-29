"""Loop Lake v2 SCHEMATIC geometry (no map is built): the existing track = HARD line, five shortcut forks with medium / easy
detours found on the island's free land, lengths, speed model. Data only (reads our own blocks.mcmi.gz and path json)."""
import sys, os, json, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
import llgrid

BLOCKS = next((p for p in (r"C:\Users\LeonS\Desktop\Mcc\_candidates\imports\looplake_inner\blocks.mcmi.gz",
                           r"C:\Users\LeonS\Desktop\Mcc\plugins\McmRace\_retired\looplake_inner\blocks.mcmi.gz",
                           r"C:\Users\LeonS\Desktop\Mcc\plugins\McmRace\imported\looplake_inner\blocks.mcmi.gz") if os.path.exists(p)), None)
OLD = r"C:\Users\LeonS\Desktop\Mcc\_candidates\imports\work\ll_path.png.path.json"

def load():
    pts, names = llgrid.read_mcmi(BLOCKS)
    return llgrid.Grid(pts, names)

def resample(P, step=1.0):
    P = np.asarray(P, float)
    d = np.r_[0, np.cumsum(np.hypot(*np.diff(P, axis=0).T))]
    s = np.arange(0, d[-1], step)
    return np.stack([np.interp(s, d, P[:, 0]), np.interp(s, d, P[:, 1])], 1)

def smooth(P, w, passes=2):
    P = np.asarray(P, float)
    for _ in range(passes):
        Q = P.copy()
        for i in range(len(P)):
            lo, hi = max(0, i - w), min(len(P) - 1, i + w)
            Q[i] = P[lo:hi + 1].mean(0)
        Q[0], Q[-1] = P[0], P[-1]
        P = Q
    return P

def length(P): return float(np.hypot(*np.diff(np.asarray(P), axis=0).T).sum())

def land_mask(g):
    """True where there is ground (grass / dirt / stone / moss ...), not water, in map coordinates."""
    x0, y0, z0 = g.mn; W, H, D = g.sz
    water = [i for i, n in enumerate(g.names) if "water" in n]
    ground = [i for i, n in enumerate(g.names) if any(k in n for k in ("grass_block", "dirt", "podzol", "moss_block", "stone", "sand", "gravel", "ice", "coarse", "andesite", "granite", "diorite"))]
    G = np.isin(g.a, ground)[:, 8:20, :].any(1)       # ground between y 0 and 11 (above the stone floor at -8)
    return G, (x0, z0)

def hard_line():
    old = json.load(open(OLD))
    P = np.array([(p["x"], p["z"]) for p in old], float)
    P = smooth(P, 3, 2)
    return resample(P, 1.0), np.array([p["half"] for p in old])

# ---- lap structure ---------------------------------------------------------------------------------------------------
LAP_X = 104.0
FORKS = [   # id, hard section (index on the smoothed hard line = arc length), kind, hand-placed waypoints of the detours
    dict(id="F1", s0=170, s1=350, kind="two-way", easy=[(-32,384),(-12,360),(-44,346),(-20,326),(-58,316),(-82,334),(-82,364),(-96,396)], med=None),
    dict(id="F2", s0=555, s1=690, kind="three-way",
         easy=[(-198,350),(-214,320),(-202,290),(-168,276),(-136,286),(-122,316)],
         med=[(-180,338),(-160,318),(-140,324)]),
    dict(id="F3", s0=720, s1=830, kind="medium rejoins half",
         easy=[(-62,262),(-40,284),(-12,276),(-6,248),(-30,228),(-62,210)],
         med=[(-62,205),(-40,212),(-30,190)], med_from="half"),
    dict(id="F4", s0=950, s1=1070, kind="two-way", easy=[(0,170),(20,196),(42,200),(56,178),(72,172)], med=None),
    dict(id="F5", s0=1110, s1=1270, kind="three-way",
         easy=[(112,176),(142,196),(158,232),(160,272),(150,308),(130,324)],
         med=[(112,222),(124,250),(120,285)]),
]

def offset_curve(H, A, R, k, side, ramp=0.5):
    """Detour from H(0) to H(1): H plus a lateral lobe A*sin(pi t)^ramp plus ripples R*sin(2 pi k t)*sin(pi t)."""
    t = np.linspace(0, 1, len(H))
    T = np.gradient(H, axis=0); T /= np.maximum(1e-9, np.hypot(*T.T))[:, None]
    N = np.stack([T[:, 1], -T[:, 0]], 1) * side
    f = A * np.sin(np.pi * t) ** ramp + R * np.sin(2 * np.pi * k * t) * np.sin(np.pi * t)
    return H + N * f[:, None]

def solve_detour(Hs, target, land, org, others, side_pref=(1, -1), extra_ok=None, tol=0.07, seed=0):
    """Find (A, R, k, side) so the detour from the section start to its end has the target length, lies on land and keeps
    clear of `others` (list of point arrays) except near its ends. Returns the polyline or None."""
    x0, z0 = org
    best = None
    allo = np.vstack(others) if others else np.zeros((0, 2))
    for side in side_pref:
        for k in (2, 3, 4):
            for R in (0, 6, 10, 14, 18):
                for A in range(24, 110, 4):
                    C = offset_curve(Hs, A, R, k, side)
                    L = length(C)
                    if abs(L - target) / target > tol: continue
                    ix = np.round(C[:, 0]).astype(int) - x0; iz = np.round(C[:, 1]).astype(int) - z0
                    if (ix < 3).any() or (iz < 3).any() or (ix >= land.shape[0] - 3).any() or (iz >= land.shape[1] - 3).any(): continue
                    if land[ix, iz].mean() < 0.93: continue
                    # clearance from other lines (except within 40 blocks of both ends)
                    mid = C[40:-40]
                    if len(allo) and len(mid):
                        d = np.sqrt(((mid[::3, None, :] - allo[None, ::3, :]) ** 2).sum(-1)).min()
                        if d < 20: continue
                    # self clearance between far-apart parts (tight ripples)
                    sub = C[::4]
                    dd = np.sqrt(((sub[:, None, :] - sub[None, :, :]) ** 2).sum(-1))
                    idx = np.abs(np.arange(len(sub))[:, None] - np.arange(len(sub))[None, :])
                    if (dd[idx > 12] < 10).any(): continue
                    score = A + R * 0.5
                    if best is None or score < best[0]: best = (score, C, (A, R, k, side))
        if best: break
    return best

def catmull(P, n=14):
    P = [np.array(p, float) for p in P]
    P = [P[0] * 2 - P[1]] + P + [P[-1] * 2 - P[-2]]
    out = []
    for i in range(1, len(P) - 2):
        p0, p1, p2, p3 = P[i - 1], P[i], P[i + 1], P[i + 2]
        for t in np.linspace(0, 1, n, endpoint=False):
            out.append(0.5 * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t ** 3))
    out.append(P[-2])
    return resample(np.array(out), 1.0)

def build_rev1():
    g = load()
    land, org = land_mask(g)
    HL, half = hard_line()
    out = dict(g=g, hard=HL, forks=[], land=land, org=org)
    for f in FORKS:
        i0, i1 = f["s0"], min(len(HL) - 1, f["s1"])
        E, X = HL[i0], HL[i1]
        ff = dict(f); ff["i0"], ff["i1"], ff["Lh"] = i0, i1, length(HL[i0:i1 + 1])
        # tangent-aligned ends: add a point 12 blocks along the hard line so the branch leaves in the same direction
        ff["easy_line"] = catmull([E, HL[i0 + 12]] + f["easy"] + [HL[i1 - 12], X])
        ff["med_line"] = None
        if f.get("med"):
            if f.get("med_from") == "half":
                mid = (i0 + i1) // 2
                ff["med_line"] = np.vstack([HL[i0:mid], catmull([HL[mid], HL[mid + 8]] + f["med"] + [HL[i1 - 12], X])])
            else:
                ff["med_line"] = catmull([E, HL[i0 + 12]] + f["med"] + [HL[i1 - 12], X])
        for key in ("easy_line", "med_line"):
            L = ff[key]
            if L is None: continue
            ix = np.clip(np.round(L[:, 0]).astype(int) - org[0], 0, land.shape[0] - 1); iz = np.clip(np.round(L[:, 1]).astype(int) - org[1], 0, land.shape[1] - 1)
            ff[key + "_land"] = float(land[ix, iz].mean())
        out["forks"].append(ff)
    return out

# ---- closure: finish end -> east -> U-turn -> start lane ---------------------------------------------------------------
def closure():
    pts = [(70, 385.0)] + [(x, 385.0) for x in range(80, 150, 10)]
    cx, cz, r = 150.0, 390.0, 5.0 + 0.0
    for a in range(-90, 91, 10):
        pts.append((cx + 10 * math.cos(math.radians(a)), 389.0 + 10 * math.sin(math.radians(a))))
    pts += [(x, 399.0) for x in range(140, 100, -10)]
    return np.array(pts, float)

# ---- speed model (vanilla boat constants: accel 0.04 b/tick^2, ice friction 0.98 -> 1.96 b/tick = 39 b/s terminal) -----
def speed_profile(P, width, a_c=0.04, vtop=1.96):
    """Per-point speed in b/tick on the polyline P: curvature cap sqrt(a_c * R_eff) smoothed by inertia (slow to speed up,
    slower to brake: low-pass over ~25 blocks), R_eff = radius of the centre line + width/6 (cutting the corner inside the lane)."""
    P = np.asarray(P); n = len(P)
    v = np.full(n, vtop)
    k = 8
    for i in range(k, n - k):
        a, b, c = P[i - k], P[i], P[i + k]
        ab, bc, ca = np.hypot(*(a - b)), np.hypot(*(b - c)), np.hypot(*(c - a))
        area = abs((b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])) / 2
        R = 1e9 if area < 1e-6 else ab * bc * ca / (4 * area)
        v[i] = min(vtop, math.sqrt(a_c * (R + width / 6.0)))
    # inertia: forward pass limited acceleration, backward pass limited deceleration (drag only: slow)
    for i in range(1, n): v[i] = min(v[i], v[i - 1] + 0.0006)
    for i in range(n - 2, -1, -1): v[i] = min(v[i], v[i + 1] + 0.0010)
    return v

def line_time(P, width):
    """Clean-run time in seconds along polyline P (1-block samples)."""
    P = resample(smooth(P, 10, 2), 1.0)        # the racing line cuts the corners: smooth every line the same way
    v = speed_profile(P, width)
    return float(np.sum(1.0 / np.maximum(v, 0.2)) / 20.0), float(len(P) / (np.sum(1.0 / np.maximum(v, 0.2)) / 20.0))

if __name__ == "__main__":
    o = build()
    print("hard line length", length(o["hard"]))
    for f in o["forks"]:
        print(f["id"], f["kind"], "hard", round(f["Lh"]), "easy", round(length(f["easy_line"])), round(f["easy_line_land"], 2),
              "med", None if f["med_line"] is None else (round(length(f["med_line"])), round(f["med_line_land"], 2)))


# ---- revision 2: the fork set comes from rev2_forks.json (ll_select.py) ------------------------------------------------------
R2 = os.path.join(os.path.dirname(os.path.abspath(__file__)), "rev2_forks.json")

def build():
    if not os.path.exists(R2): return build_rev1()
    o = build_rev1(); HL = o["hard"]; o["forks"] = []
    d = json.load(open(R2))
    for r in d["forks"]:
        ff = dict(id=r["id"], name=r["name"], where=r["where"], i0=r["e0"], i1=r["e1"], Lh=length(HL[r["e0"]:r["e1"] + 1]), kind="three-way" if r["med"] else "two-way")
        ff["easy_line"] = np.array(r["easy"]); ff["med_line"] = np.array(r["med"]) if r["med"] else None; ff["med_peel"] = r.get("med_peel")
        ff["traps_hard"] = r["traps_hard"]; ff["traps_med"] = r.get("traps_med") or []; ff["chicanes"] = r.get("chicanes", 0)
        ff["easy_R"] = r["easy_R"]; ff["easy_land"] = r["easy_land"]; ff["med_R"] = r.get("med_R")
        o["forks"].append(ff)
    return o
