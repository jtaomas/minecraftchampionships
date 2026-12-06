"""Hylur ONE-WAY ice-boat races, copied block for block from the two original downhill courses of the Hylur world (Tarmac.zip):

  hylur_descent    course A: from the y160 village plaza along the spur into the funnel rim, down the slide (y160 -> 137), the long
                   y137..111 run, the steep part (y99 -> 78) and the flat y64 finish run to the dead end. ~3.6 km. (The y160 deck
                   from the building is walled off from the funnel by the builder's own barrier columns, so it cannot be raced.)
  hylur_grandloop  course B: from the y123 ramp start, round the ramp loop on its terracotta pillars, down the 19-block drop
                   between barriers onto the y65 track, the north arc, the east side and the south loop to the dead end. ~3.45 km.

Nothing of the track is invented: the corridor (R blocks either side of the centre line) is cut from the world as it is, barrier
walls included. Our additions only: the glass start barrier (removed at GO, engine), a chequered finish arch across the dead end,
the hedge across course A's village plaza behind the start grid, invisible hazard boxes (leave the track = back to your checkpoint).

Race rules (owner 2026-12-06): 1 lap; hitting a wall never kills (crash-kills: false, boat maps take no damage at all); the course
is not mandatory (gates only save the respawn, so nobody is ever sent back for 'missing' one); checkpoints about every 250 blocks
plus one just after every big drop; a racer is only sent back when they leave the track (below void-y / outside play-bounds /
inside a hazard box = off the course or on the ground under it) or are out of their boat for 2 s (lane-guard with seconds: 0 =
off-lane check off, boatless check on).

python -E -P build_boat_oneway.py <A|B> <region_dir> <out_dir>
  inputs in out/: hylur_courses.json (centre lines, from the research pack), hylur_track_tl.npz (TL[z+512, x] = y of the
  ice-over-sea-lantern track surface per column, -999 = none)
"""
import sys, os, math, json, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))   # python -P drops the script folder
from hylur_common import *

WHICH, RD, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
T0 = time.time()
def log(*a): print("[%5.1fs]" % (time.time() - T0), *a, flush=True)

CFG = {
    "A": dict(id="hylur_descent", name="Hylur Descent", R=40,
              what="original ice-boat course A: from the y160 village plaza along the spur into the funnel, down the slide and the long descent to the dead end at y64"),
    "B": dict(id="hylur_grandloop", name="Hylur Grand Loop", R=40,
              what="original ice-boat course B: from the y123 ramp start round the ramp loop, down the 19-block drop, the north arc, east side and south loop to the dead end"),
}[WHICH]
SPAN = 3
XLIM = 290 + 600 * (SPAN - 1) // 2 - 5               # ImportedMaps.maxAbsX(3) = 890, 5 spare
CP_EVERY = 250.0

courses = json.load(open(os.path.join(HERE, "out", "hylur_courses.json")))
TL = np.load(os.path.join(HERE, "out", "hylur_track_tl.npz"))["TL"]
def tl(x, z):
    x, z = int(math.floor(x)), int(math.floor(z))
    if not (0 <= x < TL.shape[1] and 0 <= z + 512 < TL.shape[0]): return -999
    return int(TL[z + 512, x])

C = np.array(courses[WHICH]["C"], float); YC = np.array(courses[WHICH]["y"], float); S = np.array(courses[WHICH]["s"], float)
if WHICH == "A":
    # The y160 deck from the building does NOT reach the slide: the builder walled its end off with barrier columns (y148-163,
    # world x 593..606 z 1864..1867) above a 10-block drop, so no boat can get from it into the funnel. The real way in is the
    # y160 village plaza and the "spur" from it, which runs straight into the funnel rim. Course A is therefore raced from the
    # east end of the plaza: spur samples 12.. (x >= 379) then course A from the funnel (sample 41, x 599.5 z 1847) to the end.
    SPC = np.array(courses["Aspur"]["C"], float)[12:]; SPY = np.array(courses["Aspur"]["y"], float)[12:]
    C = np.vstack([SPC, C[41:]]); YC = np.r_[SPY, YC[41:]]
    S = np.r_[0, np.cumsum(np.linalg.norm(np.diff(C, axis=0), axis=1))]
N = len(C)
def tan(k):
    a = C[max(0, k - 3)]; b = C[min(N - 1, k + 3)]; t = b - a; return t / np.linalg.norm(t)
def nrm(t): return np.array([-t[1], t[0]])

# measured track surface y per sample (the TL value nearest the course y in a 5x5 window; -1 = no ice-over-lantern here: slide, tunnel)
YV = np.full(N, -1)
for k in range(N):
    x, z = C[k]; best = None
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            v = tl(x + dx, z + dz)
            if v > -900 and (best is None or abs(v - YC[k]) < abs(best - YC[k])): best = v
    if best is not None and abs(best - YC[k]) <= 4: YV[k] = best

O = (int(round((C[:, 0].min() + C[:, 0].max()) / 2)), 64, int(round(C[:, 1].min())) - 60)     # local y = world y - 64 (as hylur_elytra)
def L(wx, wy, wz): return (int(math.floor(wx)) - O[0], int(wy) - O[1], int(math.floor(wz)) - O[2])
log("%s: %d samples, %.0f blocks, origin %s, local x %.0f..%.0f" % (CFG["id"], N, S[-1], list(O), C[:, 0].min() - O[0], C[:, 0].max() - O[0]))

pts, names, info = cut_corridor(RD, [tuple(p) for p in C], CFG["R"], O, log=log)
log("cut: %d blocks (hollowed %d), world box %s" % (len(pts), info["hollowed"], info["world_box"]))
pts = pts[np.abs(pts[:, 0]) <= XLIM]
B = Blocks(pts, names); del pts

def floor_y(wx, wz, near_world_y, span=4):
    """Local y of the top solid block of this column within +-span of near_world_y (None if none)."""
    x, _, z = L(wx, 0, wz); c = int(near_world_y) - O[1]
    for y in range(c + span, c - span - 1, -1):
        if B.solid(x, y, z): return y
    return None

# ---------------------------------------------------------------- the track surface blocks (for the lane guard's last-good-spot)
surf = {}
for k in range(0, N, 3):
    for o in range(-4, 5):
        p = C[k] + nrm(tan(k)) * o
        fy = floor_y(p[0], p[1], YV[k] if YV[k] > 0 else YC[k])
        if fy is None: continue
        nm = B.get(*L(p[0], fy + O[1], p[1])).split("[")[0]
        surf[nm] = surf.get(nm, 0) + 1
tot = sum(surf.values())
LANE = sorted({n for n, c in surf.items() if c >= 0.05 * tot} | {"minecraft:packed_ice", "minecraft:ice", "minecraft:blue_ice"})
log("track surface blocks: %s -> lane blocks %s" % (sorted(surf.items(), key=lambda kv: -kv[1])[:8], LANE))

HEDGE = "minecraft:spruce_leaves[distance=7,persistent=true,waterlogged=false]"
added = {"hedge": 0, "arch": 0}

# ---------------------------------------------------------------- course A: hedge across the village plaza behind the start
# (the plaza's west end has other ways down: a barrier-lined chute and the drops on its north side; behind the hedge = not raced)
if WHICH == "A":
    t = tan(1); nn = nrm(t); hedge_cells = set()
    for sg in (1, -1):
        for o in np.arange(0, 45, 0.5):
            for w in (-3.0, -2.3):                         # 2 deep, 2.3..3 blocks behind the course start
                p = C[0] + nn * o * sg + t * w
                x, _, z = L(p[0], 0, p[1])
                if B.get(x, 160 - O[1] + 1, z) == "minecraft:barrier": break
                if tl(p[0], p[1]) != 160 and not B.solid(x, 160 - O[1], z): break
                hedge_cells.add((x, z))
            else: continue
            break
    for (x, z) in hedge_cells:
        for y in range(161, 164):
            if not B.solid(x, y - O[1], z): B.put(x, y - O[1], z, HEDGE); added["hedge"] += 1
    log("plaza closed behind the start: %d hedge blocks (%d columns)" % (added["hedge"], len(hedge_cells)))

# ---------------------------------------------------------------- start grid: the largest axis-aligned box of level track near the top end
def level_box(kc, iy, hx, hz):
    cx, cz = C[kc]; cells = []
    for wx in range(int(math.floor(cx - hx)), int(math.floor(cx + hx)) + 1):
        for wz in range(int(math.floor(cz - hz)), int(math.floor(cz + hz)) + 1):
            if tl(wx, wz) != iy: return None
            x, y, z = L(wx, iy, wz)
            if any(B.solid(x, yy, z) for yy in (y + 1, y + 2)): return None
            # 2 clear of a barrier wall
            for dx in (-2, -1, 0, 1, 2):
                for dz in (-2, -1, 0, 1, 2):
                    if B.get(x + dx, y + 1, z + dz) == "minecraft:barrier": return None
            cells.append((wx, wz))
    return cells

best = None
for kc in range(4, N // 8):
    if S[kc] > 120: break
    if YV[kc] < 0 or YV[kc] != YV[0]: continue
    for hx in (8, 7, 6, 5, 4, 3):
        for hz in (8, 7, 6, 5, 4, 3):
            if best is not None and (2 * hx + 1) * (2 * hz + 1) <= best[0]: continue
            cells = level_box(kc, int(YV[kc]), hx, hz)
            if cells: best = ((2 * hx + 1) * (2 * hz + 1), kc, hx, hz, cells)
    if best is not None and best[0] >= 63: break          # the first spot (nearest the dead end) with room for a 7x9 grid
assert best, "no level start box found"
_, KS, HX, HZ, cells = best
IY0 = int(YV[KS]) - O[1]                                   # local ice y at the start
xs_ = [c[0] for c in cells]; zs_ = [c[1] for c in cells]
box = [min(xs_) - O[0], IY0 + 1, min(zs_) - O[2], max(xs_) - O[0], IY0 + 1, max(zs_) - O[2]]
t0 = tan(KS); yaw_start = math.degrees(math.atan2(-t0[0], t0[1]))
# the glass start barrier: across the track, 2 deep, just ahead of the box (where the centre line leaves it + 2)
kb = KS
while kb < N - 1 and box[0] - 1 <= C[kb][0] - O[0] <= box[3] + 1 and box[2] - 1 <= C[kb][1] - O[2] <= box[5] + 1: kb += 1
kb = min(N - 1, kb + 1)
tb = tan(kb); barrier = set()
for o in np.arange(-11, 11.01, 0.5):
    for w in (0.0, 0.7, 1.4):
        p = C[kb] + nrm(tb) * o + tb * w
        x, _, z = L(p[0], 0, p[1])
        if B.solid(x, IY0 + 1, z) and B.get(x, IY0 + 1, z) != "minecraft:barrier": continue
        if not any(B.solid(x, yy, z) for yy in range(IY0 - 2, IY0 + 1)): continue      # only over the track / kerb
        barrier.add((x, z))
barrier = [[x, IY0 + 1, z, x, IY0 + 3, z] for (x, z) in sorted(barrier)]
log("start box %dx%d at s %.0f (world y %d), yaw %.0f; glass barrier %d columns at s %.0f" % (2 * HX + 1, 2 * HZ + 1, S[KS], YV[KS], yaw_start, len(barrier), S[kb]))

# ---------------------------------------------------------------- finish: lap line + chequered arch across the dead end, ~12 blocks before it
kf = int(np.argmin(np.abs(S - (S[-1] - 12))))
while YV[kf] < 0 and kf > 0: kf -= 1
IYF = int(YV[kf]) - O[1]; tf = tan(kf); nf = nrm(tf)
def half_width(k, iy_world):
    w = [0, 0]
    for si, sg in enumerate((1, -1)):
        for o in range(1, 20):
            p = C[k] + nrm(tan(k)) * o * sg
            if tl(p[0], p[1]) == iy_world: w[si] = o
            else: break
    return w
hw = half_width(kf, IYF + O[1]); half = max(hw) + 2.0
for sgn in (1, -1):
    p = C[kf] + nf * (half if sgn > 0 else -half)
    x, _, z = L(p[0], 0, p[1])
    for y in range(IYF + 1, IYF + 10):
        if not B.solid(x, y, z) or B.get(x, y, z) == "minecraft:barrier":
            B.put(x, y, z, "minecraft:black_concrete" if (y // 2) % 2 else "minecraft:white_concrete"); added["arch"] += 1
for o in np.arange(-half, half + 0.01, 0.5):
    p = C[kf] + nf * o
    x, _, z = L(p[0], 0, p[1])
    for y in (IYF + 8, IYF + 9):
        B.put(x, y, z, "minecraft:black_concrete" if (int(o + 50) + y) % 2 else "minecraft:white_concrete"); added["arch"] += 1
lap = {"at": [round(C[kf][0] - O[0], 2), round(C[kf][1] - O[2], 2)], "dir": [round(tf[0], 4), round(tf[1], 4)],
       "width": round(2 * half + 2, 1), "depth": 3.0, "y": [IYF - 2, IYF + 7]}
log("finish line at s %.0f of %.0f (world y %d), width %.0f" % (S[kf], S[-1], IYF + O[1], 2 * half + 2))

# ---------------------------------------------------------------- big drops (>= 6 blocks down within 14 blocks of track)
drops = []
k = 0
while k < N - 1:
    nxt = [m for m in range(k + 1, N) if S[m] - S[k] <= 14 and YV[m] >= 0]
    if YV[k] >= 0 and k + 1 < N and YV[k + 1] < 0:          # a gap in the measured surface (slide / chute): the first sample after it
        g = k + 1
        while g < N and YV[g] < 0: g += 1
        if g < N: nxt.append(g)
    if YV[k] < 0 or not nxt or YV[k] - min(YV[m] for m in nxt) < 6: k += 1; continue
    m = k + 1                                              # end: the first measured sample after which y stays level for 10 blocks
    while m < N - 1:
        if YV[m] >= 0 and YV[m] < YV[k] - 5:
            lvl = [q for q in range(m, N) if S[q] - S[m] <= 10 and YV[q] >= 0]
            if all(YV[q] == YV[m] for q in lvl): break
        m += 1
    drops.append((k, m, int(YV[k]), int(YV[m])))
    k = m + 1
log("big drops: %s" % ["s %.0f..%.0f y%d->y%d" % (S[a], S[b], ya, yb) for a, b, ya, yb in drops])

# ---------------------------------------------------------------- checkpoints: every ~250 blocks + just after every big drop
def good_cp(k):
    """A checkpoint sample: measured level track here and 4 samples on, not on a slope."""
    return all(0 <= q < N and YV[q] >= 0 and YV[q] == YV[k] for q in range(k - 1, k + 4))
def near_good(k, lo, hi):
    for d in range(0, 40):
        for q in (k + d, k - d):
            if lo <= q <= hi and good_cp(q): return q
    return None
cand = []
for a, b, ya, yb in drops:
    q = near_good(min(N - 1, b + 6), b + 2, min(N - 10, b + 40))
    if q is not None: cand.append(("drop", q))
s_target = CP_EVERY
while s_target < S[kf] - 120:
    k = int(np.argmin(np.abs(S - s_target)))
    q = near_good(k, KS + 10, kf - 20)
    if q is not None and all(abs(S[q] - S[c]) > 90 for _, c in cand if _ == "drop"): cand.append(("every", q))
    s_target += CP_EVERY
cand = sorted({q: why for why, q in cand}.items())
cps = []
for order, (k, why) in enumerate(cand, 1):
    t = tan(k); iy = int(YV[k]) - O[1]
    ks = min(N - 1, k + 2)
    sx, _, sz = L(C[ks][0], 0, C[ks][1])
    if not (B.solid(sx, iy, sz) and not B.solid(sx, iy + 1, sz) and not B.solid(sx, iy + 2, sz)):
        log("  warn: checkpoint %d spawn cell (%d,%d,%d) not clear ice" % (order, sx, iy + 1, sz))
    w = sum(half_width(k, iy + O[1])) + 1
    cps.append({"order": order, "name": "checkpoint %d" % order, "gates": [{
        "gate": {"at": [round(C[k][0] - O[0], 2), round(C[k][1] - O[2], 2)], "dir": [round(t[0], 4), round(t[1], 4)],
                 "width": round(max(16, w + 6), 1), "depth": 3.0, "y": [iy - 2, iy + 7]},
        "spawn": [sx, iy + 1, sz, round(math.degrees(math.atan2(-t[0], t[1])))],
        "name": "checkpoint %d" % order}], "_s": round(float(S[k])), "_why": why})
log("checkpoints: %s" % ["%d@s%d(%s)" % (c["order"], c["_s"], c["_why"]) for c in cps])

# ---------------------------------------------------------------- hazard boxes: off the course, or on the ground under it
CELL = 16
lx0 = max(-XLIM, int(math.floor(C[:, 0].min() - O[0] - 64))); lx1 = min(XLIM, int(C[:, 0].max() - O[0] + 64))
lz0 = int(math.floor(C[:, 1].min() - O[2] - 64)); lz1 = int(C[:, 1].max() - O[2] + 64)
W_ = (lx1 - lx0) // CELL + 1; D_ = (lz1 - lz0) // CELL + 1
YL = np.where(YV >= 0, YV, YC) - O[1]
top = np.empty((W_, D_), object)
cxs = C[:, 0] - O[0]; czs = C[:, 1] - O[2]
for i in range(W_):
    for j in range(D_):
        cx, cz = lx0 + i * CELL + CELL / 2, lz0 + j * CELL + CELL / 2
        dd = np.hypot(cxs - cx, czs - cz)
        if dd.min() > 24 + CELL: top[i, j] = "F"; continue                 # nowhere near the track: the whole column
        near = dd <= 20 + CELL
        top[i, j] = int(math.floor(YL[near].min() - 5)) if near.any() else "F"   # below the lowest track nearby
pb_y1 = int(YL.max() + 40)
hz = hazard_boxes(top, CELL, lx0, lz0, -40, pb_y1)
for b_ in hz: b_[3] = min(b_[3], XLIM)
# never over the start box or a checkpoint spawn
def inbox(b_, x, y, z): return b_[0] <= x <= b_[3] and b_[1] <= y <= b_[4] and b_[2] <= z <= b_[5]
bad = [c["name"] for c in cps for b_ in hz if inbox(b_, *c["gates"][0]["spawn"][:3])]
bad += ["start" for b_ in hz if inbox(b_, (box[0] + box[3]) // 2, box[1], (box[2] + box[5]) // 2)]
assert not bad, "hazard over a spawn: %s" % bad
log("hazard boxes: %d" % len(hz))

# ---------------------------------------------------------------- write
os.makedirs(OUT, exist_ok=True)
P = B.pts(); mn = P[:, :3].min(0); mx = P[:, :3].max(0)
assert np.abs(P[:, 0]).max() <= XLIM, "blocks outside the 3-slot span"
assert len(P) < 6_000_000, "too many blocks (MAX_BLOCKS)"
mca2tg.write_mcmi(os.path.join(OUT, "blocks.mcmi.gz"), P, B.names)
pb = [lx0, -40, lz0, lx1, pb_y1, lz1]
route = [[round(C[k][0] - O[0], 1), round(C[k][1] - O[2], 1)] for k in range(0, N, 2)]
vy = int(math.floor(YL.min() - 30))
length = float(S[kf] - S[KS])
RS = int(math.ceil((length / 26.0 + 30) / 10.0) * 10)      # ~26 blocks/s average (packed ice ~40 top, walls, bends, drops) + 30 s
mid = (box[0] + box[3]) / 2, (box[2] + box[5]) / 2
cps_out = [{k: v for k, v in c.items() if not k.startswith("_")} for c in cps]
Y = ["# Hylur one-way ice-boat race (generated by game-plugins/Race/tools/hylur/build_boat_oneway.py %s from the Tarmac.zip world)." % WHICH,
     "# Map data is the builder's work (QuanticsBuild): private use only. Our additions: glass start barrier, chequered finish arch%s, hazard boxes." % (", hedge across the village plaza behind the start" if WHICH == "A" else ""),
     "id: %s" % CFG["id"], 'name: "%s"' % CFG["name"], "type: boat", 'credit: "QuanticsBuild"',
     'source: %s' % yl("Hylur the fantasy forest (Tarmac.zip): %s; world x %d..%d z %d..%d, origin %s" % (CFG["what"], info["world_box"][0], info["world_box"][3], info["world_box"][2], info["world_box"][5], list(O))),
     'licence: "private use only (author: \'we allow people to use it in private, not in public\')"',
     "blocks: blocks.mcmi.gz", "rotation: true", "laps: 1", "boat-collision: false", "round-seconds: %d" % RS, "slot-span: %d" % SPAN,
     "crash-kills: false      # owner 2026-12-06: hitting a wall in a boat never sends you back (boat maps take no damage at all)",
     "void-y: %d" % vy, "play-bounds: %s" % yl(pb),
     "overview: %s" % yl([round(mid[0], 1), IY0 + 18, round(mid[1], 1), round(yaw_start), 35]),
     "start:", "  strip: %s" % yl([box[0], box[1], box[2], box[3], box[1] + 1, box[5]]), "  yaw: %d" % round(yaw_start),
     "  spawn-step: 1.5", "  barrier-block: minecraft:glass", "  barrier: %s" % yl(barrier),
     "boats:", "  box: %s" % yl(box), "  step: 2.5", "  yaw: %d" % round(yaw_start),
     "course:", "  mandatory: false      # gates only save the respawn: nobody is ever sent back for missing one", "  lap-line: %s" % yl(lap),
     "lane-guard:              # seconds: 0 = no off-the-ice check (owner: only leaving the track counts); out of the boat 2 s = put back in one",
     "  blocks: %s" % yl([n.split(":")[1] for n in LANE]), "  seconds: 0", "  boatless-seconds: 2.0",
     "hazard-regions: %s" % yl(hz),
     "checkpoints:"] + ["  - %s" % yl(cp) for cp in cps_out] + [
     "routes:", "  - %s" % yl({"name": "course", "pts": route}),
     "notes:", '  route: "%.0f blocks start box to finish line, one way, %d checkpoints (%d after big drops)"' % (length, len(cps), sum(c["_why"] == "drop" for c in cps)),
     '  drops: "%s"' % "; ".join("s %.0f y%d->y%d" % (S[a], ya, yb) for a, b, ya, yb in drops)]
TXT = "\n".join(Y) + "\n"
json.dump({"id": CFG["id"], "origin": O, "length": length, "blocks": int(len(P)), "local_min": mn.tolist(), "local_max": mx.tolist(),
           "start_s": float(S[KS]), "finish_s": float(S[kf]), "drops": [[float(S[a]), float(S[b]), ya, yb] for a, b, ya, yb in drops],
           "checkpoints": [[c["order"], c["_s"], c["_why"]] for c in cps], "hazards": len(hz), "added": added, "lane": LANE,
           "round_seconds": RS, "start_box": box, "barrier_cols": len(barrier),
           "centre_world": C.round(2).tolist(), "y_course": YC.tolist(), "y_measured": YV.tolist(), "s": S.round(2).tolist()},
          open(os.path.join(HERE, "out", "%s_build.json" % CFG["id"]), "w"), indent=1)
open(os.path.join(OUT, "map.yml"), "w", encoding="utf-8").write(TXT)
log("wrote %s: %d blocks, %d names, local %s..%s, %.0f blocks of track" % (OUT, len(P), len(B.names), mn.tolist(), mx.tolist(), length))
