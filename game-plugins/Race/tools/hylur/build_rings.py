"""Hylur ORIGINAL elytra ring course (map id hylur_rings, "Hylur Rings"): the builder's own 72-ring main route, in order, one way,
from the high south-east cluster (ring 68, world 1605 200 1858) to the last main ring (8). Original rings are kept exactly as built
(their own position, size and plane); the 10 side rings stay as scenery. Flown like hylur_elytra: no rockets, every main ring is an
engine AIR_BOOST zone (boost / surge / lift by the leg after it, lift tuned with the glide simulator), each main ring is an ordered
checkpoint with a mid-air respawn, the last ring is the finish line. Elytra rules are the engine's (1 heart, real collisions only).

Ring numbers = line index in _candidates/survey/hylur_rings_sl.txt (= the numbering on research/hylur_audit/elytra_original.png).

Ours: the kind-coloured frame around each main ring (as on hylur_elytra), a chequered frame on the finish ring, the start gantry
(glass floor + walls, engine), invisible hazard boxes (far off the line / far below it).

python -E -P build_rings.py <region_dir> <out_dir>
"""
import sys, os, math, json, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))   # python -P drops the script folder
from hylur_common import *
from glide_sim import sim
import elytra_course as EC

RD, OUT = sys.argv[1], sys.argv[2]
T0 = time.time()
def log(*a): print("[%5.1fs]" % (time.time() - T0), *a, flush=True)

SPAN = 3
XLIM = 290 + 600 * (SPAN - 1) // 2 - 5
MAIN = [68, 61, 60, 65, 62, 55, 49, 44, 40, 42, 45, 56, 63, 67, 66, 70, 73, 74, 76, 80, 81, 79, 77, 78, 75, 72, 64, 51, 53, 52, 58, 50, 43,
        41, 39, 38, 37, 36, 35, 32, 30, 34, 31, 23, 15, 13, 20, 25, 24, 18, 12, 9, 0, 1, 2, 6, 5, 3, 4, 7, 10, 16, 21, 27, 28, 26, 22,
        19, 17, 14, 11, 8]
SIDE = [69, 71, 48, 29, 33, 47, 46, 59, 57, 54]
MAX_LIFT = 2.6                                       # lift ring kick cap (hylur_elytra 1.4): the original route has climbs of +50..+87 blocks
R_CUT = 72                                           # corridor half width (blocks) cut from the world around the ring line
GUARD = 62                                           # further than this from the line = hazard (back to the last ring)
RF = load_rings()
assert len(MAIN) == 72 and len(set(MAIN)) == 72 and not set(MAIN) & set(SIDE)

course = []
for k in MAIN:
    course.append({"orig": k, "c": RF[k, :3].astype(float) + 0.5, "n0": RF[k, 3:6] / np.linalg.norm(RF[k, 3:6]), "r": float(RF[k, 6]), "new": False})
N = len(course)
for i, rg in enumerate(course):                      # travel direction: central difference (one way: forward / backward at the ends)
    a = course[max(0, i - 1)]["c"]; b = course[min(N - 1, i + 1)]["c"]
    d = b - a; d /= np.linalg.norm(d)
    rg["travel"] = d
    rg["angle0"] = math.degrees(math.acos(min(1, abs(float(np.dot(rg["n0"], d))))))
    rg["n"] = rg["n0"] if np.dot(rg["n0"], d) > 0 else -rg["n0"]       # the ring's own plane, facing the way you fly
# kinds: by the leg after the ring (elytra_course rules); the last ring is the finish (no boost needed)
for i, rg in enumerate(course):
    if i == N - 1: rg.update(kind="finish", push=2.0, lift=0.0, look=EC.LOOK, leg=0, dy=0); continue
    nx = course[i + 1]["c"]; c = rg["c"]; dy = nx[1] - c[1]; hd = float(np.hypot(*(nx - c)[[0, 2]]))
    rg["leg"] = hd; rg["dy"] = dy
    if dy > 2.5: rg["kind"] = "lift"; rg["push"] = EC.LIFT_PUSH; rg["lift"] = round(max(0.2, min(1.4, dy / max(20.0, hd) * 2.0)), 2)
    elif dy < -10 and hd > 70: rg["kind"] = "surge"; rg["push"] = 2.6; rg["lift"] = 0.0
    else: rg["kind"] = "boost"; rg["push"] = 2.0; rg["lift"] = 0.0
    rg["look"] = 1.0 if dy < -0.3 * hd else EC.LOOK

# ---------------------------------------------------------------- start gantry: 34 blocks behind ring 68 on its axis, 12 above its centre
F0 = course[0]
fh = F0["n"].copy(); fh[1] = 0; fh /= np.linalg.norm(fh)
G_W = F0["c"] - fh * 34 + np.array([0, 12, 0])

APPROACH = 16.0                                      # sim only: an invisible approach point on each ring's axis (lines the simple pilot up
def sim_rings():                                     # with rings set at an angle to the straight line; a human does this by eye)
    out = []
    for i, rg in enumerate(course):
        if i > 0:
            out.append(dict(c=rg["c"] - rg["n"] * APPROACH, n=rg["n"], r=max(12.0, rg["r"] * 2.2), push=0, look=0, lift=0, wp=True))
        out.append(dict(c=rg["c"], n=rg["n"], r=rg["r"] - 0.3, push=rg["push"], cap=rg["push"] + 0.2, look=rg["look"], lift=rg["lift"]))
    return out

def run_from(k0, pos, vel):
    """Fly course rings k0.. from pos / vel. Returns the sim result with missed_at as a course index."""
    R = sim_rings()
    j0 = 0 if k0 == 0 else 2 * k0 - 1                     # sim list: ring 0, then (approach, ring) pairs
    r = sim(R[j0:], pos, vel, laps=1, lap_rings=R[j0:])
    if not r["ok"]: r["missed_at"] = (j0 + r["missed_at"] + 1) // 2
    return r

def air_spawn(k):
    """Where a racer respawns after ring k (6 past it on its axis), heading for ring k+1 at the ring's push speed."""
    rg = course[k]; p = rg["c"] + rg["n"] * 6; d = course[k + 1]["c"] - p; d /= np.linalg.norm(d)
    return p, d * rg["push"]

# The simple pilot flies ring to ring; where it misses a ring it cannot reach even with more lift (a tight turn into a ring set
# at an angle), it is restarted from the previous ring's respawn (what a racer gets after MISSED RING) and the miss is listed.
sim_miss = []; seg_time = 0.0; k0 = 0; pos, vel = G_W + np.array([0, -4.0, 0]), fh * 1.0; path = []; res = None
for it in range(400):
    res = run_from(k0, pos, vel)
    if res["ok"]:
        seg_time += res["time_s"]; path += list(res["path"]); break
    i = res["missed_at"]; prev = course[max(0, i - 1)]; p = res["path"][-1]; ry = course[i]["c"][1]
    if p[1] < ry - 2 and prev["lift"] < MAX_LIFT:             # below the ring: more lift on the ring before it, fly the segment again
        prev["lift"] = round(prev["lift"] + 0.1, 2)
        if prev["kind"] in ("boost", "surge"): prev["kind"] = "lift"; prev["push"] = EC.LIFT_PUSH
        continue
    log("  sim: ring #%d (orig %d) missed by the simple pilot (%s, pilot y %.0f vs ring y %.0f); restarted from ring #%d" % (i + 1, course[i]["orig"], res["why"], p[1], ry, i))
    seg_time += res["time_s"] + 1.0; path += list(res["path"])
    if sim_miss and sim_miss[-1] == course[i]["orig"]:     # missed again from the respawn: count the ring as flown (a human turns
        if i == N - 1: break                               # tighter than the pilot) - restart past it, time for its leg at 1.6 b/t
        seg_time += float(np.linalg.norm(course[i]["c"] - course[i - 1]["c"])) / 32.0
        k0 = i + 1; pos, vel = air_spawn(i)
    else:
        k0 = i; pos, vel = air_spawn(i - 1)
    sim_miss.append(course[i]["orig"])
sim_miss = sorted(set(sim_miss), key=sim_miss.index)
res = dict(res, ok=res["ok"], time_s=seg_time, path=np.array(path), misses=sim_miss)
total = float(sum(np.linalg.norm(course[i + 1]["c"] - course[i]["c"]) for i in range(N - 1)))
log("course: %d main rings, %.0f blocks ring to ring; glide sim finished=%s, %.1f s, rings the simple pilot missed (restarted): %s" % (N, total, res["ok"], res["time_s"], sim_miss))

xs_w = [rg["c"][0] for rg in course]
O = (int(round((min(xs_w) + max(xs_w)) / 2)), 64, int(round(min(rg["c"][2] for rg in course))) - 120)
for rg in course: rg["l"] = rg["c"] - np.array(O)
gc = G_W - np.array(O); gx, gy, gz = (int(round(v)) for v in gc)
yaw0 = math.degrees(math.atan2(-(F0["l"][0] - gx), F0["l"][2] - gz))

# ---------------------------------------------------------------- the line (local), corridor
ctrl = [np.array([gx, gy, gz], float)] + [rg["l"] for rg in course]
samp, sidx = spline(ctrl, 2.0)
line = samp
cut_pts = [(p[0] + O[0], p[2] + O[2]) for p in line]
for k in SIDE: cut_pts.append((RF[k, 0], RF[k, 2]))            # side rings stay (scenery) even when a little off the corridor
pts, names, info = cut_corridor(RD, cut_pts, R_CUT, O, log=log)
log("cut: %d blocks (hollowed %d), world box %s" % (len(pts), info["hollowed"], info["world_box"]))
pts = pts[np.abs(pts[:, 0]) <= XLIM]
B = Blocks(pts, names); del pts
def clear(x, y, z): return not B.solid(x, y, z)

# ---------------------------------------------------------------- ring holes: original ring blocks stay; anything else in the hole is reported (not removed)
RINGISH = ("sea_lantern", "glass")
blocked = []
for i, rg in enumerate(course):
    bad = [q for q in disc_cells(rg["l"], rg["n"], rg["r"] - 0.8) if B.solid(*q) and not any(t in (B.get(*q) or "") for t in RINGISH)]
    if bad:
        blocked.append((rg["orig"], len(bad)))
        for q in bad: B.put(*q, None)                    # a few leaves / a branch tip grown into the hole: cleared (logged)
log("ring holes that needed clearing (orig ring, blocks): %s" % blocked)

# ---------------------------------------------------------------- frames: kind colour (hylur_elytra style), chequered finish
FRAME = {"boost": "minecraft:light_blue_glazed_terracotta", "surge": "minecraft:ochre_froglight", "lift": "minecraft:verdant_froglight"}
CRASH_IGNORE = ["sea_lantern", "glass", "light_blue_glazed_terracotta", "ochre_froglight", "verdant_froglight", "white_concrete", "black_concrete"]
framed = 0
for i, rg in enumerate(course):
    c, n, r = rg["l"], rg["n"], rg["r"]
    if rg["kind"] == "finish":
        for rad in (r + 1.0, r + 1.9):
            for q, t in ring_cells_ang(c, n, rad).items():
                if clear(*q): B.put(*q, "minecraft:white_concrete" if int(t / (2 * math.pi) * 16) % 2 == 0 else "minecraft:black_concrete"); framed += 1
        continue
    for rad in (r + 1.0, r + 1.9):
        for q in ring_cells(c, n, rad):
            if clear(*q): B.put(*q, FRAME[rg["kind"]]); framed += 1
log("frames: %d blocks" % framed)

# ---------------------------------------------------------------- swept check: solid scenery within 1.2 of the simulated pilot's path
grazes = []
SP = np.array(res["path"]) - np.array(O)
for a_, b_ in zip(SP[:-1], SP[1:]):
    for t_ in np.linspace(0, 1, max(1, int(np.linalg.norm(b_ - a_) / 0.5)), endpoint=False):
        p_ = a_ + (b_ - a_) * t_; x_, y_, z_ = np.floor(p_).astype(int)
        for q in ((x_ + i, y_ + j, z_ + k) for i in (-1, 0, 1) for j in (-1, 0, 1) for k in (-1, 0, 1)):
            nm = B.get(*q)
            if nm and B.solid(*q) and np.linalg.norm(np.array(q) + 0.5 - p_) < 1.2:
                grazes.append(list(map(int, q)))
gr_rings = sorted({course[int(np.argmin([np.linalg.norm(np.array(g) - rg["l"]) for rg in course]))]["orig"] for g in grazes})
log("swept path: %d scenery blocks within 1.2 of the simulated line (nearest rings %s)" % (len(grazes), gr_rings[:20]))

# ---------------------------------------------------------------- checkpoints (every main ring but the last), zones, air respawns
def spawn_clear(p):
    x, y, z = np.floor(p).astype(int)
    return all(clear(a, b, cc) for a in range(x - 1, x + 2) for b in range(y - 1, y + 3) for cc in range(z - 1, z + 2))

cps = []; zones = []; air_fallback = []
for i, rg in enumerate(course):
    c, n, r = rg["l"], rg["n"], rg["r"]
    h = n.copy(); h[1] = 0
    if np.linalg.norm(h) < 1e-6: h = rg["travel"].copy(); h[1] = 0
    h /= np.linalg.norm(h)
    if rg["kind"] == "finish": continue
    zones.append({"name": "ring %d" % rg["orig"], "kind": "air_boost", "ring": [round(v, 2) for v in c], "dir": [round(h[0], 4), round(h[2], 4)],
                  "radius": round(r + 1.0, 1), "speed": rg["push"], "cap": round(rg["push"] + 0.2, 2), "look": rg["look"],
                  **({"lift": rg["lift"]} if rg["lift"] else {})})
    nxt = course[i + 1]["l"]
    sp = None
    for d in (6, 8, 10, 4, 12):
        p = c + n * d
        if spawn_clear(p): sp = p; break
    if sp is None: sp = c + n * 6; air_fallback.append(rg["orig"])
    yaw = math.degrees(math.atan2(-(nxt[0] - sp[0]), nxt[2] - sp[2]))
    pitch = -math.degrees(math.atan2(nxt[1] - sp[1], math.hypot(nxt[0] - sp[0], nxt[2] - sp[2])))
    pitch = max(-25.0, min(35.0, pitch))
    gate = {"at": [round(c[0], 2), round(c[2], 2)], "dir": [round(h[0], 4), round(h[2], 4)], "width": round(2 * r + 5, 1),
            "depth": 3.0, "y": [round(c[1] - r - 1.8, 1), round(c[1] + r + 1.0, 1)]}
    cps.append({"order": i + 1, "name": "ring %d" % (i + 1), "air-speed": rg["push"],
                "gates": [{"gate": gate, "spawn": [round(sp[0], 2), round(sp[1] - 0.9, 2), round(sp[2], 2), round(yaw, 1), round(pitch, 1)],
                           "ring": [round(c[0], 2), round(c[1], 2), round(c[2], 2), round(n[0], 4), round(n[1], 4), round(n[2], 4), round(r + 1.0, 1)],
                           "name": "ring %d (original %d)" % (i + 1, rg["orig"])}]})
log("checkpoints %d, boost zones %d (air spawns without a clear 3x4x3 box: %s)" % (len(cps), len(zones), air_fallback))
FL = course[-1]; fn = FL["n"].copy(); fn[1] = 0; fn /= np.linalg.norm(fn)
lap = {"at": [round(FL["l"][0], 2), round(FL["l"][2], 2)], "dir": [round(fn[0], 4), round(fn[2], 4)], "width": round(2 * FL["r"] + 3, 1), "depth": 3.0,
       "y": [round(FL["l"][1] - FL["r"] - 1.5, 1), round(FL["l"][1] + FL["r"] + 1.0, 1)]}

# ---------------------------------------------------------------- guard: off course (> GUARD from the line) or > 26 below it
CELL = 24
xs = line[:, 0]; zs = line[:, 2]; ys_ = line[:, 1]
lx0 = max(-XLIM, int(np.floor(xs.min() - 100))); lz0 = int(np.floor(zs.min() - 100)); lx1 = min(XLIM, int(xs.max() + 100)); lz1 = int(zs.max() + 100)
W = (lx1 - lx0) // CELL + 1; D = (lz1 - lz0) // CELL + 1
top = np.empty((W, D), object)
for i in range(W):
    for j in range(D):
        cx, cz = lx0 + i * CELL + CELL / 2, lz0 + j * CELL + CELL / 2
        if math.hypot(cx - gx, cz - gz) < 40: top[i, j] = None; continue
        dd = np.hypot(xs - cx, zs - cz)
        if dd.min() > GUARD: top[i, j] = "F"; continue
        near = dd <= GUARD + CELL
        top[i, j] = int(math.floor(ys_[near].min() - 26))
YTOP = int(max(ys_) + 60)
hz = hazard_boxes(top, CELL, lx0, lz0, -40, YTOP)
for b_ in hz: b_[3] = min(b_[3], XLIM)
log("hazard boxes: %d" % len(hz))

# ---------------------------------------------------------------- start gantry space (engine builds the glass floor and walls)
for x in range(gx - 7, gx + 8):
    for z in range(gz - 6, gz + 7):
        for y in range(gy - 1, gy + 4):
            if B.get(x, y, z) is not None: B.put(x, y, z, None)

# ---------------------------------------------------------------- write
os.makedirs(OUT, exist_ok=True)
P = B.pts(); mn = P[:, :3].min(0); mx = P[:, :3].max(0)
assert np.abs(P[:, 0]).max() <= XLIM, "blocks outside the 3-slot span"
assert len(P) < 6_000_000, "too many blocks (MAX_BLOCKS 6,000,000): %d" % len(P)
mca2tg.write_mcmi(os.path.join(OUT, "blocks.mcmi.gz"), P, B.names)
pb = [int(lx0), -40, int(lz0), int(lx1), YTOP, int(lz1)]
strip = [gx - 5, gy, gz - 4, gx + 5, gy + 1, gz + 4]
floor = [gx - 5, gy - 1, gz - 4, gx + 5, gy - 1, gz + 4]
barrier = [[x, gy, z, x, gy + 2, z] for x in range(gx - 6, gx + 7) for z in range(gz - 5, gz + 6)
           if not (gx - 5 <= x <= gx + 5 and gz - 4 <= z <= gz + 4)]
RS = int(math.ceil((res["time_s"] * 1.4 + 30) / 10.0) * 10)
kinds_n = {k: sum(1 for rg in course if rg["kind"] == k) for k in ("boost", "surge", "lift")}
Y = ["# Hylur ORIGINAL elytra ring course (generated by game-plugins/Race/tools/hylur/build_rings.py from the Tarmac.zip world).",
     "# Map data is the builder's work (QuanticsBuild): private use only. Ours: ring frames (kind colours), the chequered finish frame, start gantry, hazard boxes.",
     "id: hylur_rings", 'name: "Hylur Rings"', "type: elytra", 'credit: "QuanticsBuild"',
     'source: %s' % yl("Hylur the fantasy forest (Tarmac.zip): the builder's 72-ring main elytra route in order (ring 68 -> 8), side rings as scenery; world x %d..%d z %d..%d, origin %s" % (info["world_box"][0], info["world_box"][3], info["world_box"][2], info["world_box"][5], list(O))),
     'licence: "private use only (author: \'we allow people to use it in private, not in public\')"',
     "blocks: blocks.mcmi.gz", "rotation: true", "laps: 1", "round-seconds: %d" % RS, "slot-span: %d" % SPAN,
     "void-y: -38", "play-bounds: %s" % yl(pb),
     "rockets: 0              # as hylur_elytra: no fireworks, every ring boosts",
     "crash-kills: false      # owner 2026-12-06: elytra maps die from real collisions only (1 heart, vanilla kinetic / fall damage)",
     "floor-kills: true",
     "floor-safe: %s" % yl([[gx - 8, gy - 3, gz - 7, gx + 8, gy + 4, gz + 7]]),
     "crash-ignore: %s" % yl(CRASH_IGNORE),
     "overview: %s" % yl([gx + .5, gy + 8, gz + .5, round(yaw0), 25]),
     "start:", "  strip: %s" % yl(strip), "  yaw: %d" % round(yaw0), "  spawn-step: 1.0",
     "  barrier-block: minecraft:glass", "  barrier: %s" % yl(barrier),
     "  drop-floor-block: minecraft:glass", "  drop-floor: %s" % yl([floor]),
     "course:", "  mandatory: true", '  missed-title: "MISSED RING"', "  lap-line: %s" % yl(lap),
     "  lap-ring: %s" % yl([round(FL["l"][0], 2), round(FL["l"][1], 2), round(FL["l"][2], 2), round(FL["n"][0], 4), round(FL["n"][1], 4), round(FL["n"][2], 4), FL["r"] + 1.0]),
     "  wrong-way-seconds: 4",
     "zones:"] + ["  - %s" % yl(z) for z in zones] + [
     "hazard-regions: %s" % yl(hz),
     "checkpoints:"] + ["  - %s" % yl(c) for c in cps] + [
     "notes:",
     '  route: "72 original main rings in order (68 -> 8, the last one is the finish), %.0f blocks ring to ring; %d boost, %d surge, %d lift; side rings %s kept as scenery"' % (total, kinds_n["boost"], kinds_n["surge"], kinds_n["lift"], SIDE),
     '  glide-sim: "%.1f s for the simulated pilot (vanilla elytra physics, no rockets); rings it could not line up for and was restarted after: %s"' % (res["time_s"], res["misses"]),
     '  guard: "hazard boxes: more than %d blocks off the line, or 26 below the lowest line point nearby = back to the last ring"' % GUARD]
open(os.path.join(OUT, "map.yml"), "w", encoding="utf-8").write("\n".join(Y) + "\n")
json.dump({"origin": O, "blocks": int(len(P)), "local_min": mn.tolist(), "local_max": mx.tolist(), "length": total, "sim_ok": res["ok"],
           "sim_time_s": res["time_s"], "sim_misses": res["misses"], "round_seconds": RS,
           "rings": [{"orig": rg["orig"], "kind": rg["kind"], "lift": rg["lift"], "push": rg["push"], "r": rg["r"], "angle0": round(rg["angle0"], 1),
                      "c": rg["c"].round(1).tolist()} for rg in course],
           "grazes": len(grazes), "graze_rings": gr_rings, "blocked_holes": blocked, "air_fallback": air_fallback, "hazards": len(hz),
           "sim_path_world": np.array(res["path"][::4]).round(1).tolist()},
          open(os.path.join(HERE, "out", "hylur_rings_build.json"), "w"), indent=1)
log("wrote %s: %d blocks, %d names, local %s..%s, round-seconds %d" % (OUT, len(P), len(B.names), mn.tolist(), mx.tolist(), RS))
