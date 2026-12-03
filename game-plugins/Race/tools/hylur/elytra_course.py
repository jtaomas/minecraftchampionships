"""Hylur elytra LOOP course (TSF / Clouds 2 style boost rings): ring list, kinds, glide check. Data only.

The loop (world coordinates, original ring numbers = line index in _candidates/survey/hylur_rings_sl.txt):
  finish ring F (start/finish, on the return leg) -> 35 36 37 38 39 41 43 (the far-west start of the original course, the part the
  first build had to drop for the slot width) -> 50 58 [54 moved onto the dive line] 48 52 53 51 47 46 (North Arc) -> 57 59 64 72
  (bridge) -> 75 78 77 79 81 80 76 74 73 70 66 67 63 56 (Ribcage) -> 45 42 -> new rings north along the west side (return leg,
  planned through the canopy gaps by plan_return.py) -> F.

Ring kinds (frame colour / effect, engine E1 AIR_BOOST zones):
  boost  cyan    speed 2.0 b/t (Clouds 2 feel), look weight 0.5
  surge  orange  speed 2.6 b/t on long descending legs
  lift   lime    speed 2.0 + an upward kick (0.3..1.3 b/t) before a climb; lift is tuned with the glide simulator
  finish chequered, boost 2.0

python -E -P elytra_course.py [occ2.npz]   -> out/hylur_elytra_course.json + a printed glide check
"""
import sys, os, json, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from hylur_common import *
from glide_sim import sim

RF = load_rings()
MAIN = [35, 36, 37, 38, 39, 41, 43, 50, 58, 54, 48, 52, 53, 51, 47, 46, 57, 59, 64, 72, 75, 78, 77, 79, 81, 80, 76, 74, 73, 70, 66,
        67, 63, 56, 45, 42]
# original rings that are moved / rebuilt (original blocks stripped, a new ring in the same style built at the new spot):
#   54 (route ring 10 of the old build = "ring 41" of the first course doc): its plane was ~55 deg to the flight line and it sat
#   off the 58 -> 48 dive; it is rebuilt ON the dive line, 45 % of the way, facing along it.
MOVE = {54: ("lerp", 58, 48, 0.45)}
RET_SPACING = 64.0
# return-leg ring moves (world x, z of the planned ring -> shift): the leg 56 -> 57 of the return clipped the NW corner of the
# blue-terracotta / obsidian crystal tower at world x 1160..1207 z 1078..1125 (top y ~171); ring moved 30 west, clear of it
NUDGE = {(1179.0, 1143.0): (-30.0, 0.0)}
TARGET_RINGS = 100                                         # total rings incl. the finish ring (was 70)
MAX_LEG = 86.0                                             # longest non-dive leg before an extra ring is added
WEAVE_U = (0.46, 0.93)                                     # part of the return leg (fraction of its length) that weaves
WEAVE_SIDE = 22.0                                          # slalom offset either side of the planned line
WEAVE_UP = 12.0                                            # height of the rolling dips / climbs
LIFT_PUSH = 2.6                                            # owner 2026-12-04: rings before a climb boost harder (was 2.0, like every ring)
LOOK = 0.8                                                 # boost look weight (Clouds 2 = 1.0: you go where you look; E1 default 0.5)


def build_course(return_leg):
    rings = []
    for k in MAIN:
        c = RF[k, :3].astype(float) + 0.5
        rings.append({"orig": k, "c": c, "n0": RF[k, 3:6].copy(), "r": float(RF[k, 6]), "new": False})
    for rg in rings:
        if rg["orig"] in MOVE:
            _, a, b, u = MOVE[rg["orig"]]
            rg["c"] = (RF[a, :3] + (RF[b, :3] - RF[a, :3]) * u) + 0.5; rg["new"] = True
    # return leg: from 42 north to F, rings every ~64 blocks along the planned canopy path, with a designed height profile
    P = np.array([[p[0], p[1], p[2]] for p in return_leg], float)
    L = np.r_[0, np.cumsum(np.linalg.norm(np.diff(P[:, [0, 2]], axis=0), axis=1))]
    total = L[-1]
    # profile: 42 is y131; climb to ~166 by 40 %, hold, then descend so F sits at ~150 and 35 (y131) is a dive after it
    def prof(u):
        if u < 0.42: return 131 + (166 - 131) * (0.5 - 0.5 * math.cos(math.pi * u / 0.42))
        if u < 0.70: return 166
        return 166 - (166 - 150) * (u - 0.70) / 0.30
    end = total - 4                                        # F = the end of the planned leg, on ring 35's axis ~80 before it
    n = int(round((end - 40) / RET_SPACING))
    news = []
    for i in range(1, n + 1):
        s = 40 + (end - 40) * i / n
        x = np.interp(s, L, P[:, 0]); z = np.interp(s, L, P[:, 2])
        c = np.array([x, prof(s / total), z])
        u = s / total
        if WEAVE_U[0] < u < WEAVE_U[1]:
            # owner 2026-12-04: the long straight north stretch of the return leg (15 rings in a line) is now a slalom with
            # rolling dips and climbs: alternate sides of the planned line, height wave over 4 rings, faded in and out
            j = sum(1 for q in news if q.get("weave"))
            fade = min(1.0, (u - WEAVE_U[0]) / 0.06, (WEAVE_U[1] - u) / 0.06)
            a = np.interp(s, L, P[:, 0]) - np.interp(s - 6, L, P[:, 0]); b = np.interp(s, L, P[:, 2]) - np.interp(s - 6, L, P[:, 2])
            h = math.hypot(a, b) or 1.0
            side = 1 if j % 2 == 0 else -1
            c = c + np.array([-b / h, 0, a / h]) * WEAVE_SIDE * side * fade + np.array([0, WEAVE_UP * math.sin(j * math.pi / 2) * fade, 0])
            news.append({"orig": None, "c": c + 0.5, "n0": None, "r": 6.2, "new": True, "weave": True})
            continue
        news.append({"orig": None, "c": c + 0.5, "n0": None, "r": 6.2, "new": True})
    for rg in news:                                        # hand fixes from the swept-path clearance check (build_elytra)
        for (wx, wz), (dx, dz) in NUDGE.items():
            if math.hypot(rg["c"][0] - wx, rg["c"][2] - wz) < 8: rg["c"] = rg["c"] + np.array([dx, 0.0, dz])
    finish = news.pop()                                    # the last one is the big finish ring F
    finish["finish"] = True; finish["r"] = 11.5
    course = [finish] + rings + news
    # long legs that are not dives get extra rings on the Catmull-Rom curve through the ring centres (Clouds 2 spacing: a boost
    # every 55-75 blocks keeps a glider at speed on level and climbing legs; 90+ blocks of level flight bleeds 2.0 -> 0.85 b/t)
    out = []; N0 = len(course)
    for i in range(N0):
        out.append(course[i])
        p0, p1, p2, p3 = (course[(i + k) % N0]["c"] for k in (-1, 0, 1, 2))
        hd = float(np.hypot(*(p2 - p1)[[0, 2]])); dy = p2[1] - p1[1]
        if i == 0 or hd <= MAX_LEG or dy < -0.3 * hd: continue
        m = int(math.ceil(hd / MAX_LEG))
        for j in range(1, m):
            t = j / m
            q = 0.5 * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t ** 3)
            out.append({"orig": None, "c": q, "n0": None, "r": 6.2, "new": True, "inserted": True})
    course = out
    # owner playtest 2026-11-30: slow / boring on climbs -> ~100 rings, the extra ones on climbing and long legs (a ring every
    # ~45 blocks on a climb keeps the glider at 2.0 b/t instead of bleeding speed). Midpoint on the Catmull-Rom curve.
    N0 = len(course)
    def leg(i):
        a, b = course[i]["c"], course[(i + 1) % N0]["c"]
        return float(np.hypot(*(b - a)[[0, 2]])), float(b[1] - a[1])
    cand = []
    for i in range(1, N0):
        hd, dy = leg(i)
        if hd < 58 or dy < -0.3 * hd or dy < -14: continue
        cand.append((0 if dy >= 4 else 1, -hd, i))       # climbs first, then the longest legs
    cand.sort()
    pick = {i for _, _, i in cand[:max(0, TARGET_RINGS - N0)]}
    out = []
    for i in range(N0):
        out.append(course[i])
        if i in pick:
            p0, p1, p2, p3 = (course[(i + k) % N0]["c"] for k in (-1, 0, 1, 2)); t = 0.5
            q = 0.5 * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t ** 3)
            out.append({"orig": None, "c": q, "n0": None, "r": 6.2, "new": True, "inserted": True, "dense": True})
    course = out
    N = len(course)
    for i, rg in enumerate(course):                        # travel direction at each ring = central difference of the line
        d = course[(i + 1) % N]["c"] - course[(i - 1) % N]["c"]; d /= np.linalg.norm(d)
        rg["n"] = d
        if rg["n0"] is not None:
            n0 = rg["n0"] / np.linalg.norm(rg["n0"])
            ang = math.degrees(math.acos(min(1, abs(float(np.dot(n0, d))))))
            rg["angle0"] = ang
            if ang > 25: rg["new"] = True                  # rebuilt facing the flight line (original stripped)
            else: rg["n"] = n0 if np.dot(n0, d) > 0 else -n0      # original ring kept as built: its own plane
    return course


def kinds(course):
    N = len(course)
    for i, rg in enumerate(course):
        nx = course[(i + 1) % N]["c"]; c = rg["c"]
        dy = nx[1] - c[1]; hd = float(np.hypot(*(nx - c)[[0, 2]]))
        rg["leg"] = hd; rg["dy"] = dy
        if rg.get("finish"): rg["kind"] = "finish"; rg["push"] = 2.0; rg["lift"] = 0.0
        elif dy > 2.5: rg["kind"] = "lift"; rg["push"] = LIFT_PUSH; rg["lift"] = round(max(0.2, min(1.4, dy / max(20.0, hd) * 2.0)), 2)
        elif dy < -10 and hd > 70: rg["kind"] = "surge"; rg["push"] = 2.6; rg["lift"] = 0.0
        else: rg["kind"] = "boost"; rg["push"] = 2.0; rg["lift"] = 0.0
        rg["look"] = 1.0 if dy < -0.3 * hd else LOOK         # into a steep dive: pure look direction (Clouds 2), the pilot points down the line


def sim_rings(course):
    return [dict(c=rg["c"], n=rg["n"], r=rg["r"] - 0.3, push=rg["push"], cap=rg["push"] + 0.2, look=rg.get("look", LOOK), lift=rg["lift"]) for rg in course]


def tune(course, log=print):
    """Raise the lift of the ring before any ring the simulated pilot cannot reach (path below it), up to 1.4."""
    for it in range(80):
        R = sim_rings(course)
        f = course[0]
        # the start: dropped from the gantry ~30 blocks behind F, gliding at 1.0 b/t; F boosts, then the whole lap back through F
        res = sim(R, f["c"] - f["n"] * 30 + np.array([0, 8.0, 0]), f["n"] * 1.0, laps=1, start_index=0, lap_rings=R + [R[0]])
        if res["ok"]: return res
        i = res["missed_at"] % len(course)             # index in course (the lap list has F appended)
        prev = course[(i - 1) % len(course)]
        p = res["path"][-1]
        log("  tune %d: missed ring %d (%s), pilot at y %.0f vs ring y %.0f" % (it, i, res["why"], p[1], course[i % len(course)]["c"][1]))
        ry = course[i % len(course)]["c"][1]
        if p[1] < ry and prev["lift"] < 1.4:
            prev["lift"] = round(prev["lift"] + 0.1, 2)
            if prev["kind"] == "boost": prev["kind"] = "lift"
        elif p[1] > ry and prev["lift"] > 0:
            prev["lift"] = round(max(0.0, prev["lift"] - 0.1), 2)
            if prev["lift"] == 0 and prev["kind"] == "lift": prev["kind"] = "boost"
        else:
            return res
    return res


if __name__ == "__main__":
    ret = json.load(open(os.path.join(HERE, "out", "return_leg.json")))
    course = build_course(ret); kinds(course)
    res = tune(course)
    N = len(course)
    total = sum(float(np.linalg.norm(course[(i + 1) % N]["c"] - course[i]["c"])) for i in range(N))
    print("rings %d (finish + %d), loop %.0f blocks, sim ok %s time %.1f s, boosts %s" % (N, N - 1, total, res["ok"], res["time_s"], res.get("boosts")))
    for i, rg in enumerate(course):
        pp = [q for q in res["passed"] if q[0] == (i - 1) % N] if i else []
        print("%2d %-6s orig %-4s c %s r %.1f leg %4.0f dy %+4.0f lift %.2f %s %s" % (i, rg["kind"], rg["orig"], rg["c"].round().astype(int), rg["r"], rg["leg"], rg["dy"],
              rg["lift"], ("angle0 %.0f" % rg["angle0"]) if "angle0" in rg else "", "NEW" if rg["new"] else ""))
    out = [{"orig": rg["orig"], "c": rg["c"].round(2).tolist(), "n": rg["n"].round(4).tolist(), "r": rg["r"], "kind": rg["kind"], "push": rg["push"],
            "lift": rg["lift"], "look": rg["look"], "new": rg["new"], "finish": bool(rg.get("finish"))} for rg in course]
    sp = [float(v) for v in res["speeds"]]
    json.dump({"rings": out, "loop_blocks": total, "sim_time_s": res["time_s"], "sim_ok": res["ok"], "sim_avg_speed": float(np.mean(sp)) if sp else 0,
               "sim_passed": [list(map(float, p)) for p in res["passed"]], "sim_path": res["path"][::5].round(1).tolist()},
              open(os.path.join(HERE, "out", "hylur_elytra_course.json"), "w"))
