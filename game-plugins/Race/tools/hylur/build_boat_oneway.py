"""Hylur ONE-WAY ice-boat races, copied block for block from the two original downhill courses of the Hylur world (Tarmac.zip):

  hylur_descent    course A as the builder raced it: from the y160 start deck at the building, down the deck, over the lip into the
                   funnel, down the slide (y160 -> 137), the long y137..111 run, the steep part (y99 -> 78) and the flat y64 finish run
                   to the dead end. The deck's end is closed in the world by the builder's barrier start gate (181 barrier blocks in
                   13 columns, world x 603..613 z 1862..1864 y 145..163); we delete that gate (the race's own glass barrier replaces it).
  hylur_grandloop  course B: from the y123 ramp start, round the ramp loop on its terracotta pillars, down the 19-block drop
                   onto the y65 track, the north arc, the east side and the south loop to the dead end. ~3.45 km.

Nothing of the track is invented: the corridor (R blocks either side of the centre line) is cut from the world as it is. Our changes
(owner 2026-12-06): no invisible barrier is left: course A's start gate and the barriers round the deck's lip are deleted, rails
standing on a kerb are deleted, and every rail that keeps boats on the track after a drop becomes visible light-grey glass; the glass start barrier (removed at GO, engine); a chequered finish arch across
the dead end; invisible hazard boxes (leave the track = back to your checkpoint); direction cues: blue-ice chevrons inlaid in the
ice, orange posts with sea lanterns (course A: either side of the deck's lip, orange glass markers on the deck's kerbs; course B:
across the dead-end stub past the 19-block drop); course A also: the plaza's y160 ice road that lies straight ahead of the lip,
across the funnel (a "fake path forward"), has its track layers removed inside the cut.

Race rules (owner 2026-12-06): 1 lap; hitting a wall never kills (crash-kills: false, boat maps take no damage at all); the course
is not mandatory (gates only save the respawn, so nobody is ever sent back for 'missing' one); checkpoints about every 250 blocks
plus one just after every big drop; a racer is only sent back when they leave the track (below void-y / outside play-bounds /
inside a hazard box = off the course or on the ground under it) or are out of their boat for 2 s (lane-guard with seconds: 0 =
off-lane check off, boatless check on).

python -E -P build_boat_oneway.py <A|B> <region_dir> <out_dir>
  (its last step runs add_blue_arrows.py: blue-ice chevrons along the WHOLE course, owner 2026-12-07; render_arrows.py draws the previews)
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
              what="original ice-boat course A: from the y160 start deck at the building over the lip into the funnel, down the slide and the long descent to the dead end at y64"),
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
# Course A (owner 2026-12-06): raced from the original start deck at the building (sample 0, world x 659.7 z 1926.7, y160), not from
# the village plaza. The deck's end was closed by the builder's barrier start gate; it is deleted below, after the cut.
S = np.r_[0, np.cumsum(np.linalg.norm(np.diff(C, axis=0), axis=1))]
N = len(C)
bad_y = YC < -900                                          # course samples with no y (course A: in the air over the deck's lip)
if bad_y.any(): YC = YC.copy(); YC[bad_y] = np.interp(S[bad_y], S[~bad_y], YC[~bad_y])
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

added = {"arch": 0, "chevron": 0, "wall_marks": 0, "posts": 0}
# ---------------------------------------------------------------- direction cues (owner 2026-12-06: make it obvious where to go DOWN)
CHEV = "minecraft:blue_ice"           # darker blue than the packed ice, still ice (boats keep their speed)
MARK = "minecraft:orange_stained_glass"
POST = "minecraft:orange_concrete"
def ice_top(x, z, near_y, span=3):
    for y in range(near_y + span, near_y - span - 1, -1):
        nm = (B.get(x, y, z) or "").split("[")[0]
        if nm in ("minecraft:packed_ice", "minecraft:ice") and not B.solid(x, y + 1, z) and not B.solid(x, y + 2, z): return y
        if B.solid(x, y, z): return None
    return None
def chevron(k, half=3.0, t=None):
    t = tan(k) if t is None else t; n = nrm(t); ny = int(YV[k] if YV[k] > 0 else YC[k]) - O[1]; cnt = 0
    def lane(o):
        q = C[k] + n * o; x, _, z = L(q[0], 0, q[1])
        return ice_top(x, z, ny) == ny
    lo = 0.0
    while lo > -14 and lane(lo - 0.5): lo -= 0.5
    hi = 0.0
    while hi < 14 and lane(hi + 0.5): hi += 0.5
    c0 = C[k] + n * ((lo + hi) / 2)                      # centred on the ice lane, not on the (off-centre) course line
    for o in np.arange(-half, half + 0.01, 0.5):
        for w in (0.0, 0.5, 1.0):
            p = c0 + n * o - t * (abs(o) * 0.9 + w)
            x, _, z = L(p[0], 0, p[1])
            y = ice_top(x, z, ny)
            if y is not None: B.put(x, y, z, CHEV); cnt += 1
    added["chevron"] += cnt; return cnt
BSTEP = 2.5                                                # boats.step (the engine's grid: min + 0.5 + k * step on x and z)

if WHICH == "A":
    # ------------------------------------------------------------ the builder's start gate at the end of the deck: deleted
    # (a diagonal barrier wall across the deck's lip, standing on the funnel ice: world x 603..613, z 1862..1864, y 145..163)
    gate = [k for k, v in B.d.items() if v and B.names[v] == "minecraft:barrier"
            and 603 <= k[0] + O[0] <= 613 and 1862 <= k[2] + O[2] <= 1864 and 145 <= k[1] + O[1] <= 163]
    for k in gate: B.put(*k, None)
    added["gate_removed"] = len(gate); added["gate_columns"] = len({(k[0], k[2]) for k in gate})
    assert len(gate) > 150, "start gate not found: %d" % len(gate)
    log("builder's start gate removed: %d barrier blocks in %d columns" % (len(gate), added["gate_columns"]))

    # ------------------------------------------------------------ start grid on the deck, at its top end by the building
    # The deck runs diagonally (south-west), ~17 wide between its barrier side walls, so an axis-aligned box of 2.5-step spawns
    # holds at most 20 boats there; with step 2.0 a 5 x 5 grid (25 boats) fits with 0.9 clearance round every boat (boats are
    # 1.375 wide; boat-collision is off anyway).
    BSTEP = 2.0
    IY0 = 160 - O[1]
    def clear_ice(x, z):
        return (B.get(x, IY0, z) or "").split("[")[0] in ("minecraft:packed_ice", "minecraft:ice", "minecraft:blue_ice") \
            and not B.solid(x, IY0 + 1, z) and not B.solid(x, IY0 + 2, z) and B.get(x, IY0 + 1, z) != "minecraft:barrier" \
            and B.get(x, IY0 + 2, z) != "minecraft:barrier"
    def spot_ok(px, pz, r=0.9):
        for x in range(int(math.floor(px - r)), int(math.floor(px + r)) + 1):
            for z in range(int(math.floor(pz - r)), int(math.floor(pz + r)) + 1):
                cx = min(max(px, x), x + 1); cz = min(max(pz, z), z + 1)
                if (cx - px) ** 2 + (cz - pz) ** 2 < r * r and not clear_ice(x, z): return False
        return True
    best = None
    for kc in range(0, N):
        if S[kc] > 40: break
        cx, cz = L(C[kc][0], 0, C[kc][1])[0::2]
        for x0 in range(cx - 14, cx + 1):
            for z0 in range(cz - 14, cz + 1):
                for nx, nz in ((5, 5), (6, 4), (4, 6), (5, 6), (6, 5)):
                    if best is not None and nx * nz <= best[0]: continue
                    if all(spot_ok(x0 + 0.5 + i * BSTEP, z0 + 0.5 + j * BSTEP) for i in range(nx) for j in range(nz)):
                        best = (nx * nz, x0, z0, nx, nz)
        if best is not None and best[0] >= 24: break
    assert best and best[0] >= 24, "no 24-boat start grid on the deck: %s" % (best,)
    NB, bx0, bz0, NX, NZ = best
    box = [bx0, IY0 + 1, bz0, bx0 + int(math.ceil((NX - 1) * BSTEP)), IY0 + 1, bz0 + int(math.ceil((NZ - 1) * BSTEP))]
    mid_w = np.array([(box[0] + box[3]) / 2 + 0.5 + O[0], (box[2] + box[5]) / 2 + 0.5 + O[2]])
    KS = int(np.argmin(np.linalg.norm(C - mid_w, axis=1)))
    # the lip: the last sample on the y160 deck before the drop into the funnel
    KLIP = KS
    while KLIP + 1 < N and YV[KLIP + 1] == 160: KLIP += 1
    # face the drop: from the grid centre straight at the lip (the deck is straight)
    t0 = (C[KLIP] - mid_w) / np.linalg.norm(C[KLIP] - mid_w); n0 = nrm(t0)
    yaw_start = math.degrees(math.atan2(-t0[0], t0[1]))
    # the glass start barrier: across the deck, 2 deep, 1.5 ahead of the box's front-most corner
    corners = [np.array([x + O[0] + 0.5, z + O[2] + 0.5]) for x in (box[0], box[3]) for z in (box[2], box[5])]
    front = max(float(np.dot(c - mid_w, t0)) for c in corners) + 1.5
    barrier = set()
    for o in np.arange(-14, 14.01, 0.5):
        for w in (0.0, 0.7, 1.4):
            p = mid_w + t0 * (front + w) + n0 * o
            x, _, z = L(p[0], 0, p[1])
            if not clear_ice(x, z): continue
            barrier.add((x, z))
    barrier = [[x, IY0 + 1, z, x, IY0 + 3, z] for (x, z) in sorted(barrier)]
    kb = int(np.argmin(np.linalg.norm(C - (mid_w + t0 * front), axis=1)))
    # nothing open behind the grid: the deck's top end is closed by the building (walls / 1-block kerb, boats cannot climb)
    back = []
    for o in np.arange(-12, 12.01, 1.0):
        for w in np.arange(1, 25, 1.0):
            p = mid_w - t0 * w + n0 * o
            x, _, z = L(p[0], 0, p[1])
            if not clear_ice(x, z): break
            back.append(w)
    log("behind the grid: open deck reaches at most %.0f blocks back (closed by the building)" % max(back or [0]))
    HX, HZ = (box[3] - box[0]) // 2, (box[5] - box[2]) // 2
    log("start grid %d boats (%d x %d at step %.1f), box %s, s %.0f, lip at s %.0f; yaw %.0f; glass barrier %d columns"
        % (NB, NX, NZ, BSTEP, box, S[KS], S[KLIP], yaw_start, len(barrier)))

    # ------------------------------------------------------------ direction cues (owner: make it obvious you go DOWN)
    def wall_cell(k, sg, t):
        """First side-wall column left (sg 1) / right (-1) of sample k on the deck: (x, z, [barrier ys])."""
        n = nrm(t)
        for o in np.arange(1, 16, 0.5):
            p = C[k] + n * o * sg
            x, _, z = L(p[0], 0, p[1])
            ys = [y for y in range(IY0 + 1, IY0 + 4) if B.get(x, y, z) == "minecraft:barrier"]
            if ys: return x, z, ys
            if B.solid(x, IY0 + 2, z): return None                # a real wall (not the 1-block kerb under the barriers)
        return None
    # chevrons on the deck: every ~16 blocks from the barrier to the lip, the last one right at the lip
    marks = []
    s = S[kb] + 8
    while s < S[KLIP] - 6:
        marks.append(int(np.argmin(np.abs(S - s)))); s += 16
    marks.append(max(KS, KLIP - 1))
    for k in marks: chevron(k)
    # chevrons on the slide after the funnel (the turn left, downhill): the first measured y137 samples, then every 15 blocks
    k137 = [k for k in range(KLIP + 1, N) if YV[k] == 137]
    s = S[k137[0]] + 2
    for _ in range(4):
        k = int(np.argmin(np.abs(S - s)))
        if YV[k] == 137: chevron(k, 4.0)
        s += 15
    # orange posts with a sea lantern on top: the front-most side-wall column (barriers over the deck's kerb) either side of the lip
    lip = C[KLIP]; cols = {}
    for dx in range(-14, 15):
        for dz in range(-14, 15):
            x, _, z = L(lip[0] + dx, 0, lip[1] + dz)
            ys = [y for y in range(IY0 + 1, IY0 + 4) if B.get(x, y, z) == "minecraft:barrier"]
            if not ys or not B.solid(x, IY0, z) and not B.solid(x, IY0 - 1, z): continue
            if not any(clear_ice(x + a, z + b) for a in (-1, 0, 1) for b in (-1, 0, 1)): continue   # must border the deck ice
            v = np.array([x + O[0] + 0.5, z + O[2] + 0.5]) - lip
            if np.hypot(*v) > 12: continue
            sd = 1 if np.dot(v, n0) > 0 else -1
            f = float(np.dot(v, t0))
            if sd not in cols or f > cols[sd][0]: cols[sd] = (f, x, z, ys)
    for sd, (f, x, z, ys) in sorted(cols.items()):
        for y in ys: B.put(x, y, z, POST); added["posts"] += 1
        if not B.solid(x, max(ys) + 1, z): B.put(x, max(ys) + 1, z, "minecraft:sea_lantern"); added["posts"] += 1
    assert len(cols) == 2, "lip posts: %s" % cols
    # orange glass in the deck's side walls (both sides), every ~5 blocks from the grid to the lip
    s = S[KS]
    while s <= S[KLIP] + 0.1:
        k = int(np.argmin(np.abs(S - s)))
        for sg in (1, -1):
            wc = wall_cell(k, sg, t0)
            if wc:                                               # the barrier cells over the kerb become orange glass
                for y in wc[2]: B.put(wc[0], y, wc[1], MARK); added["wall_marks"] += 1
        s += 5
    log("direction cues: %d chevron blocks, %d wall markers, %d post blocks" % (added["chevron"], added["wall_marks"], added["posts"]))
else:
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

# ---------------------------------------------------------------- course B: direction cues at the 19-block drop
if WHICH == "B":
    da, db, _, _ = drops[0]
    for ds in (-36, -22, -8):                               # on the upper track, pointing into the drop
        k = int(np.argmin(np.abs(S - (S[da] + ds))))
        if YV[k] >= 0: chevron(k, 3.0)
    for ds in (5, 20):                                     # on the y65 track after it
        k = int(np.argmin(np.abs(S - (S[db] + ds))))
        if YV[k] >= 0: chevron(k, 3.0)
    # the upper track runs on a few blocks past the drop to a dead end (the builder closed it with barriers, world x 1009..1012
    # z 382..383 y 85..87): those cells become orange posts with sea lanterns, so the stub reads as "not this way"
    for x in range(1009 - O[0], 1013 - O[0]):
        for z in range(382 - O[2], 384 - O[2]):
            ys = [y for y in range(84 - O[1], 89 - O[1]) if B.get(x, y, z) == "minecraft:barrier"]
            for y in ys: B.put(x, y, z, POST); added["posts"] += 1
            if ys and not B.solid(x, max(ys) + 1, z): B.put(x, max(ys) + 1, z, "minecraft:sea_lantern"); added["posts"] += 1
    assert added["posts"] > 0, "course B: no end-stop barriers found at the drop"
    log("course B drop cues: %d chevron blocks, %d post blocks" % (added["chevron"], added["posts"]))

# ---------------------------------------------------------------- course A: the "fake path forward" from the lip is taken away
# Straight ahead of the deck's lip, across the funnel, the wide y160 ice road from the village plaza (the old spur start) comes in
# at the same height as the deck: from the start it looks like the way on, but it is a dead end for the race (owner 2026-12-06).
# Its track layers (ice, sea lanterns, terracotta, kerbs; world y >= 155) are removed inside the cut, leaving the bare clay/stone
# mountain top below them, and hazard boxes over that ledge send a boat that lands there back to its checkpoint.
extra_hz = []
if WHICH == "A":
    # re-read that corner of the world unhollowed, take the road's layers off, hollow again and swap it into the cut (so the mountain
    # under the road shows as solid ground, not as the hollow shell the cut leaves inside)
    WX0, WX1, WZ0, WZ1, WY0, WY1 = 480, 604, 1780, 1862, 30, 237
    g, pal, _ = mca2tg.read_box(RD, WX0 - 1, WY0, WZ0 - 1, WX1 + 1, WY1, WZ1 + 1)
    nm_ = [p_.split("[")[0] for p_ in pal]
    ICE = {"minecraft:packed_ice", "minecraft:ice", "minecraft:blue_ice"}
    cols = {(wx, wz) for wx in range(WX0, 603) for wz in range(WZ0, 1861)            # y160 road ice (the deck is z >= 1863)
            if nm_[g[wx - WX0 + 1, 160 - WY0, wz - WZ0 + 1]] in ICE}
    KERB = {"minecraft:gray_concrete", "minecraft:smooth_stone_slab", "minecraft:barrier"}
    kerb = set()
    for (wx, wz) in cols:
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                c = (wx + dx, wz + dz)
                if c in cols or not (WX0 <= c[0] <= 602 and WZ0 <= c[1] <= 1860): continue
                if any(nm_[g[c[0] - WX0 + 1, y - WY0, c[1] - WZ0 + 1]] in KERB for y in range(160, 164)): kerb.add(c)
    strip = cols | kerb
    for (wx, wz) in strip: g[wx - WX0 + 1, 155 - WY0:, wz - WZ0 + 1] = 0
    mca2tg.hollow(g, pal); g = g[1:-1, :, 1:-1]
    msk, (mx0, mz0) = info["mask"], info["mask_origin"]
    inside = np.zeros(g.shape[0::2], bool)
    for a_ in range(g.shape[0]):
        for c_ in range(g.shape[2]):
            mi, mj = WX0 + a_ - mx0, WZ0 + c_ - mz0
            inside[a_, c_] = 0 <= mi < msk.shape[0] and 0 <= mj < msk.shape[1] and msk[mi, mj]
    lx_lo, lx_hi, lz_lo, lz_hi = WX0 - O[0], WX1 - O[0], WZ0 - O[2], WZ1 - O[2]
    before = 0
    for k_ in [k_ for k_ in B.d if lx_lo <= k_[0] <= lx_hi and lz_lo <= k_[2] <= lz_hi]:
        if inside[k_[0] - lx_lo, k_[2] - lz_lo]: del B.d[k_]; before += 1
    xs_, ys_, zs_ = np.nonzero(g)
    keep = inside[xs_, zs_]
    after = 0
    for a_, b2, c_ in zip(xs_[keep].tolist(), ys_[keep].tolist(), zs_[keep].tolist()):
        B.put(a_ + lx_lo, b2 + WY0 - O[1], c_ + lz_lo, pal[g[a_, b2, c_]]); after += 1
    added["spur_columns"] = len(strip); added["spur_removed"] = len(strip)
    rows = {}
    for (wx, wz) in strip:
        if inside[wx - WX0, wz - WZ0]: rows.setdefault(wz - O[2], []).append(wx - O[0])
    for z, xs in sorted(rows.items()):
        xs.sort(); a0 = prev = xs[0]
        for x in xs[1:] + [None]:
            if x is not None and x == prev + 1: prev = x; continue
            extra_hz.append([a0, 150 - O[1], z, prev, 166 - O[1], z])
            if x is not None: a0 = prev = x
    log("plaza road in front of the lip taken out: %d columns (%d in the cut; blocks %d -> %d there), %d hazard strips over the ledge"
        % (len(strip), sum(len(v) for v in rows.values()), before, after, len(extra_hz)))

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
hz += extra_hz
# never over the start box or a checkpoint spawn
def inbox(b_, x, y, z): return b_[0] <= x <= b_[3] and b_[1] <= y <= b_[4] and b_[2] <= z <= b_[5]
bad = [c["name"] for c in cps for b_ in hz if inbox(b_, *c["gates"][0]["spawn"][:3])]
bad += ["start" for b_ in hz if inbox(b_, (box[0] + box[3]) // 2, box[1], (box[2] + box[5]) // 2)]
assert not bad, "hazard over a spawn: %s" % bad
log("hazard boxes: %d" % len(hz))

# ---------------------------------------------------------------- no invisible barriers anywhere (owner 2026-12-06: a seamless way down)
# Every barrier block goes. Per column (a vertical run of barriers):
#   - in the drop's "gate" zone (course A: round the deck's lip, where the builder's start gate and the V-wall stood) -> deleted;
#   - a short rail (<= 3 high) standing on a solid non-ice block = a rail over a kerb: boats cannot climb the kerb anyway -> deleted;
#   - anything else (a tall wall round a drop, or a rail standing on the ice or hanging over the void) keeps boats on the track
#     after a drop -> swapped for VISIBLE glass, cell for cell.
RAIL = "minecraft:light_gray_stained_glass"
ICE_ = ("minecraft:packed_ice", "minecraft:ice", "minecraft:blue_ice")
bcols = {}
for k_, v_ in B.d.items():
    if v_ and B.names[v_] == "minecraft:barrier": bcols.setdefault((k_[0], k_[2]), []).append(k_[1])
def in_gate_zone(x, z):
    wx, wz = x + O[0], z + O[2]
    return WHICH == "A" and 584 <= wx <= 613 and 1856 <= wz <= 1870
deleted = swapped = 0
for (x, z), ys in bcols.items():
    ys.sort()
    runs = []; r0 = ys[0]; pv = ys[0]
    for y in ys[1:] + [None]:
        if y is not None and y == pv + 1: pv = y; continue
        runs.append((r0, pv))
        if y is not None: r0 = pv = y
    for (y0, y1) in runs:
        under = (B.get(x, y0 - 1, z) or "").split("[")[0]
        kerb_rail = y1 - y0 + 1 <= 3 and B.solid(x, y0 - 1, z) and under not in ICE_
        if in_gate_zone(x, z) or kerb_rail:
            for y in range(y0, y1 + 1): B.put(x, y, z, None); deleted += 1
        else:
            for y in range(y0, y1 + 1): B.put(x, y, z, RAIL); swapped += 1
added["barriers_deleted"] = deleted + added.get("gate_removed", 0); added["barriers_to_glass"] = swapped
added["barriers_removed"] = deleted + swapped + added.get("gate_removed", 0)
assert not any(v_ and B.names[v_] == "minecraft:barrier" for v_ in B.d.values())
log("barriers: %d deleted (+%d of the start gate), %d swapped for visible %s; none left" % (deleted, added.get("gate_removed", 0), swapped, RAIL))

# ---------------------------------------------------------------- write
NBX = int((box[3] - box[0]) / BSTEP) + 1; NBZ = int((box[5] - box[2]) / BSTEP) + 1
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
     "# Map data is the builder's work (QuanticsBuild): private use only. Changes: no barrier blocks left (%d: kerb rails and the drop's gate deleted, rails that keep boats on after a drop now visible light-grey glass), glass start barrier, chequered finish arch, hazard boxes, direction cues (blue-ice chevrons in the ice, orange posts with sea lanterns%s)%s." % (added["barriers_removed"], ", orange glass markers on the deck's kerbs" if WHICH == "A" else " closing the stub past the drop", ", the plaza ice road straight ahead of the lip taken out (%d columns)" % added["spur_removed"] if WHICH == "A" else ""),
     "id: %s" % CFG["id"], 'name: "%s"' % CFG["name"], "type: boat", 'credit: "QuanticsBuild"',
     'source: %s' % yl("Hylur the fantasy forest (Tarmac.zip): %s; world x %d..%d z %d..%d, origin %s" % (CFG["what"], info["world_box"][0], info["world_box"][3], info["world_box"][2], info["world_box"][5], list(O))),
     'licence: "private use only (author: \'we allow people to use it in private, not in public\')"',
     "blocks: blocks.mcmi.gz", "rotation: true", "laps: 1", "boat-collision: false", "round-seconds: %d" % RS, "slot-span: %d" % SPAN,
     "crash-kills: false      # owner 2026-12-06: hitting a wall in a boat never sends you back (boat maps take no damage at all)",
     "void-y: %d" % vy, "play-bounds: %s" % yl(pb),
     "overview: %s" % yl([round(mid[0], 1), IY0 + 18, round(mid[1], 1), round(yaw_start), 35]),
     "start:", "  strip: %s" % yl([box[0], box[1], box[2], box[3], box[1] + 1, box[5]]), "  yaw: %d" % round(yaw_start),
     "  spawn-step: 1.5", "  barrier-block: minecraft:glass", "  barrier: %s" % yl(barrier),
     "boats:", "  box: %s" % yl(box), "  step: %s" % BSTEP, "  yaw: %d" % round(yaw_start),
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

# ---------------------------------------------------------------- blue-ice direction arrows along the whole course (owner 2026-12-07)
# a fresh build has no arrows yet: --fresh ignores the previous run's undo log (out/<id>_arrows.json)
import subprocess
subprocess.run([sys.executable, "-E", "-P", os.path.join(HERE, "add_blue_arrows.py"), OUT, "hylur",
                os.path.join(HERE, "out", "%s_build.json" % CFG["id"]), "--fresh"], check=True)
