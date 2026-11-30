"""Hylur elytra race, LOOP version (map id hylur_elytra, "Hylur"): one ~4.4 km loop over the whole east half of the Hylur world,
flown like Terra Swoop Force / Ace Race Clouds 2: no rockets, every ring boosts (engine E1 AIR_BOOST zones), ordered ring
checkpoints with mid-air respawns facing the next ring (E2), a next-ring particle highlight instead of the old marker beam,
wrong-way timer, crash rule with the ring frames exempt, ground = crash (TSF: touching the ground in a tunnel = death).

Course: elytra_course.py (ring list, kinds, lift tuned with the glide simulator). This script cuts the world corridor, strips
every original ring that is not used, rebuilds moved / re-oriented / new rings in the builder's style (a sea-lantern ring),
frames every ring in its kind's colour, builds the big chequered start/finish ring F and the start gantry, and writes map.yml.

Needs a 3-slot-wide Race slot (map.yml slot-span: 3; local x up to +-890): the loop spans world x 970..1864.

python -E -P build_elytra.py <region_dir> <out_dir>
"""
import sys, os, math, json, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))   # python -P drops the script folder
from hylur_common import *
import elytra_course as EC

RD, OUT = sys.argv[1], sys.argv[2]
T0 = time.time()
def log(*a): print("[%5.1fs]" % (time.time() - T0), *a, flush=True)

SPAN = 3
XLIM = 290 + 600 * (SPAN - 1) // 2 - 5            # local x limit of a 3-slot map (ImportedMaps.maxAbsX(3) = 890), 5 blocks spare
RF = load_rings()
course = EC.build_course(json.load(open(os.path.join(HERE, "out", "return_leg.json"))))
EC.kinds(course)
res = EC.tune(course, log=log)
log("course: %d rings, glide sim ok=%s, %.1f s" % (len(course), res["ok"], res["time_s"]))
N = len(course)
xs_w = [rg["c"][0] for rg in course]
O = (int(round((min(xs_w) + max(xs_w)) / 2)), 64, 110)        # local y = world y - 64
for rg in course: rg["l"] = rg["c"] - np.array(O)            # local centre (block-centre coordinates already include +0.5)

# ---------------------------------------------------------------- start gantry: ~34 blocks behind F, 12 above its centre
F = course[0]; FR = F["r"]
fh = F["n"].copy(); fh[1] = 0; fh /= np.linalg.norm(fh)
gc = F["l"] - fh * 34 + np.array([0, 12, 0]); gx, gy, gz = (int(round(v)) for v in gc)
yaw0 = math.degrees(math.atan2(-(F["l"][0] - gx), F["l"][2] - gz))

# ---------------------------------------------------------------- route line (closed, local) for the corridor, guard and checks
ctrl = [rg["l"] for rg in course] + [course[0]["l"], course[1]["l"], course[2]["l"]]
samp, sidx = spline(ctrl, 2.0)
loop_line = samp[sidx[0]:sidx[N] + 1]
log("route line %.0f blocks" % np.linalg.norm(np.diff(loop_line, axis=0), axis=1).sum())
cut_pts = [(p[0] + O[0], p[2] + O[2]) for p in loop_line] + [(gx + O[0], gz + O[2])]
pts, names, info = cut_corridor(RD, cut_pts, 105, O, log=log)
log("cut: %d blocks (hollowed %d), world box %s" % (len(pts), info["hollowed"], info["world_box"]))
pts = pts[np.abs(pts[:, 0]) <= XLIM]
B = Blocks(pts, names); del pts

# ---------------------------------------------------------------- strip every original ring not kept as built
kept = {rg["orig"] for rg in course if rg["orig"] is not None and not rg["new"]}
RINGISH = ("sea_lantern", "glass")
stripped = 0
for k, row in enumerate(RF):
    if k in kept: continue
    c = row[:3] - np.array(O) + 0.5; n = row[3:6]; r = row[6]
    nb = n / np.linalg.norm(n); R0 = int(math.ceil(r + 3))
    for x in range(int(c[0]) - R0, int(c[0]) + R0 + 1):          # every cell of the ring's box: within 1.8 of the plane, radius r +- 2.2
        for y in range(int(c[1]) - R0, int(c[1]) + R0 + 1):
            for z in range(int(c[2]) - R0, int(c[2]) + R0 + 1):
                nm = B.get(x, y, z)
                if not nm or not any(t in nm for t in RINGISH): continue
                d = np.array([x + 0.5, y + 0.5, z + 0.5]) - c; s = float(np.dot(d, nb))
                if abs(s) > 1.8 or abs(np.linalg.norm(d - s * nb) - r) > 2.2: continue
                B.put(x, y, z, None); stripped += 1
log("stripped %d blocks of %d original rings (kept %d as built)" % (stripped, len(RF) - len(kept), len(kept)))

def clear(x, y, z): return not B.solid(x, y, z)

# ---------------------------------------------------------------- ring clearance: the disc (hole + frame) must be free of scenery
blocked = []
for i, rg in enumerate(course):
    if i == 0: continue
    bad = [q for q in disc_cells(rg["l"], rg["n"], rg["r"] + 2.4) if B.solid(*q) and not any(t in (B.get(*q) or "") for t in RINGISH)]
    if bad:
        blocked.append((i, len(bad)))
        for q in bad: B.put(*q, None)                        # a few leaves / a branch tip: cleared (logged)
log("ring discs that needed clearing: %s" % blocked)

# ---------------------------------------------------------------- big chequered finish ring F (also the start: the lap line)
for q in disc_cells(F["l"], F["n"], FR + 2.5):
    if B.solid(*q): B.put(*q, None)
for rad in (FR + 0.4, FR + 1.3, FR + 2.2):
    for q, t in ring_cells_ang(F["l"], F["n"], rad).items():
        B.put(*q, "minecraft:white_concrete" if int(t / (2 * math.pi) * 16) % 2 == 0 else "minecraft:black_concrete")
for q in list(ring_cells(F["l"], F["n"], FR + 3.1))[::5]:
    if clear(*q): B.put(*q, "minecraft:ochre_froglight")

# ---------------------------------------------------------------- rings: rebuilt core (builder's style) + frame in the kind's colour
FRAME = {"boost": ("minecraft:light_blue_glazed_terracotta", "minecraft:light_blue_glazed_terracotta"),
         "surge": ("minecraft:ochre_froglight", "minecraft:ochre_froglight"),
         "lift": ("minecraft:verdant_froglight", "minecraft:verdant_froglight")}
CRASH_IGNORE = ["sea_lantern", "glass", "light_blue_glazed_terracotta", "ochre_froglight", "verdant_froglight",
                "white_concrete", "black_concrete", "pearlescent_froglight"]
rebuilt = 0
for i, rg in enumerate(course):
    if i == 0: continue
    c, n, r = rg["l"], rg["n"], rg["r"]
    if rg["new"]:
        for q in ring_cells(c, n, r):
            B.put(*q, "minecraft:sea_lantern"); rebuilt += 1
    for rad, mat in zip((r + 1.0, r + 1.9), FRAME[rg["kind"]]):
        for q in ring_cells(c, n, rad):
            if clear(*q): B.put(*q, mat)
log("rings framed: %d (%d rebuilt / new ring cores, %d blocks)" % (N - 1, sum(1 for rg in course[1:] if rg["new"]), rebuilt))

# ---------------------------------------------------------------- swept check: solid scenery within 1.2 of the simulated pilot's path
grazes = []
SP = np.array(res["path"]) - np.array(O)
for a_, b_ in zip(SP[:-1], SP[1:]):
    for t_ in np.linspace(0, 1, max(1, int(np.linalg.norm(b_ - a_) / 0.5)), endpoint=False):
        p_ = a_ + (b_ - a_) * t_; x_, y_, z_ = np.floor(p_).astype(int)
        for q in ((x_ + i, y_ + j, z_ + k) for i in (-1, 0, 1) for j in (-1, 0, 1) for k in (-1, 0, 1)):
            nm = B.get(*q)
            if nm and B.solid(*q) and not any(t in nm for t in CRASH_IGNORE) and np.linalg.norm(np.array(q) + 0.5 - p_) < 1.2:
                grazes.append(list(map(int, q)))
log("swept path: %d scenery blocks within 1.2 of the simulated line %s" % (len(grazes), grazes[:6]))

# ---------------------------------------------------------------- checkpoints (every ring but F), zones (every ring), air respawns
def spawn_clear(p):
    x, y, z = np.floor(p).astype(int)
    return all(clear(a, b, cc) for a in range(x - 1, x + 2) for b in range(y - 1, y + 3) for cc in range(z - 1, z + 2))

cps = []; zones = []; air_fallback = []
for i, rg in enumerate(course):
    c, n, r = rg["l"], rg["n"], rg["r"]
    h = n.copy(); h[1] = 0; h /= np.linalg.norm(h)
    zones.append({"name": "ring %d" % i if i else "finish ring", "kind": "air_boost", "ring": [round(v, 2) for v in c], "dir": [round(h[0], 4), round(h[2], 4)],
                  "radius": round(r + 1.0, 1), "speed": rg["push"], "cap": round(rg["push"] + 0.2, 2), "look": rg.get("look", EC.LOOK),
                  **({"lift": rg["lift"]} if rg["lift"] else {})})
    if i == 0: continue
    nxt = course[(i + 1) % N]["l"]
    sp = None
    for d in (6, 8, 10, 4, 12):                        # 6 blocks past the ring, on its axis, gliding towards the next ring
        p = c + n * d
        if spawn_clear(p): sp = p; break
    if sp is None: sp = c + n * 6; air_fallback.append(i)
    yaw = math.degrees(math.atan2(-(nxt[0] - sp[0]), nxt[2] - sp[2]))
    pitch = -math.degrees(math.atan2(nxt[1] - sp[1], math.hypot(nxt[0] - sp[0], nxt[2] - sp[2])))
    pitch = max(-25.0, min(35.0, pitch))
    gate = {"at": [round(c[0], 2), round(c[2], 2)], "dir": [round(h[0], 4), round(h[2], 4)], "width": round(2 * r + 5, 1),
            "depth": 3.0, "y": [round(c[1] - r - 1.8, 1), round(c[1] + r + 1.0, 1)]}
    cps.append({"order": i, "name": "ring %d" % i, "air-speed": rg["push"],
                "gates": [{"gate": gate, "spawn": [round(sp[0], 2), round(sp[1] - 0.9, 2), round(sp[2], 2), round(yaw, 1), round(pitch, 1)],
                           "ring": [round(c[0], 2), round(c[1], 2), round(c[2], 2), round(n[0], 4), round(n[1], 4), round(n[2], 4), round(r + 1.0, 1)],
                           "name": "ring %d" % i}]})
log("checkpoints %d, boost zones %d (air spawns that fell back to the axis without a clear 3x4x3 box: %s)" % (len(cps), len(zones), air_fallback))

# ---------------------------------------------------------------- guard: off course (> 80 from the line) or > 26 below it
CELL = 24
xs = loop_line[:, 0]; zs = loop_line[:, 2]; ys_ = loop_line[:, 1]
lx0 = max(-XLIM, int(np.floor(xs.min() - 120))); lz0 = int(np.floor(zs.min() - 120)); lx1 = min(XLIM, int(xs.max() + 120)); lz1 = int(zs.max() + 120)
W = (lx1 - lx0) // CELL + 1; D = (lz1 - lz0) // CELL + 1
top = np.empty((W, D), object)
for i in range(W):
    for j in range(D):
        cx, cz = lx0 + i * CELL + CELL / 2, lz0 + j * CELL + CELL / 2
        if math.hypot(cx - gx, cz - gz) < 40: top[i, j] = None; continue      # the start gantry
        dd = np.hypot(xs - cx, zs - cz)
        if dd.min() > 80: top[i, j] = "F"; continue
        near = dd <= 80 + CELL
        top[i, j] = int(math.floor(ys_[near].min() - 26))
hz = hazard_boxes(top, CELL, lx0, lz0, -40, 215)
for b_ in hz: b_[3] = min(b_[3], XLIM)
log("hazard boxes: %d" % len(hz))

# ---------------------------------------------------------------- start gantry (glass floor, drops 3 s after GO; glass walls drop at GO)
for x in range(gx - 7, gx + 8):
    for z in range(gz - 6, gz + 7):
        for y in range(gy - 1, gy + 4):
            if B.get(x, y, z) is not None: B.put(x, y, z, None)

# ---------------------------------------------------------------- write
os.makedirs(OUT, exist_ok=True)
P = B.pts(); mn = P[:, :3].min(0); mx = P[:, :3].max(0)
assert np.abs(P[:, 0]).max() <= XLIM, "blocks outside the 3-slot span"
mca2tg.write_mcmi(os.path.join(OUT, "blocks.mcmi.gz"), P, B.names)
pb = [int(lx0), -40, int(lz0), int(lx1), 215, int(lz1)]
strip = [gx - 5, gy, gz - 4, gx + 5, gy + 1, gz + 4]
floor = [gx - 5, gy - 1, gz - 4, gx + 5, gy - 1, gz + 4]
barrier = [[x, gy, z, x, gy + 2, z] for x in range(gx - 6, gx + 7) for z in range(gz - 5, gz + 6)
           if not (gx - 5 <= x <= gx + 5 and gz - 4 <= z <= gz + 4)]
lap = {"at": [round(F["l"][0], 2), round(F["l"][2], 2)], "dir": [round(fh[0], 4), round(fh[2], 4)], "width": round(2 * FR + 1, 1), "depth": 3.0,
       "y": [round(F["l"][1] - FR - 0.5, 1), round(F["l"][1] + FR - 1, 1)]}
total = float(sum(np.linalg.norm(course[(i + 1) % N]["c"] - course[i]["c"]) for i in range(N)))
kinds_n = {k: sum(1 for rg in course[1:] if rg["kind"] == k) for k in ("boost", "surge", "lift")}
Y = ["# Hylur elytra race, LOOP (generated by game-plugins/Race/tools/hylur/build_elytra.py + elytra_course.py from the Tarmac.zip world).",
     "# Map data is the builder's work (QuanticsBuild): private use only. Ring frames, rebuilt / extra rings and the finish ring are ours.",
     "id: hylur_elytra", 'name: "Hylur"', "type: elytra", 'credit: "QuanticsBuild"',
     'source: %s' % yl("Hylur the fantasy forest (Tarmac.zip): the elytra ring course (original rings 35-66 + 42/45) closed into one loop with a new west return leg; world x %d..%d z %d..%d, origin %s" % (info["world_box"][0], info["world_box"][3], info["world_box"][2], info["world_box"][5], list(O))),
     'licence: "private use only (author: \'we allow people to use it in private, not in public\')"',
     "blocks: blocks.mcmi.gz", "rotation: true", "laps: 1", "round-seconds: 270", "slot-span: %d" % SPAN,
     "void-y: -38", "play-bounds: %s" % yl(pb),
     "rockets: 0", "crash-kills: true", "floor-kills: true",
     "floor-safe: %s" % yl([[gx - 8, gy - 3, gz - 7, gx + 8, gy + 4, gz + 7]]),
     "crash-ignore: %s" % yl(CRASH_IGNORE),
     "overview: %s" % yl([gx + .5, gy + 8, gz + .5, round(yaw0), 25]),
     "start:", "  strip: %s" % yl(strip), "  yaw: %d" % round(yaw0), "  spawn-step: 1.0",
     "  barrier-block: minecraft:glass", "  barrier: %s" % yl(barrier),
     "  drop-floor-block: minecraft:glass", "  drop-floor: %s" % yl([floor]),
     "course:", "  mandatory: true", '  missed-title: "MISSED RING"', "  lap-line: %s" % yl(lap),
     "  lap-ring: %s" % yl([round(F["l"][0], 2), round(F["l"][1], 2), round(F["l"][2], 2), round(F["n"][0], 4), round(F["n"][1], 4), round(F["n"][2], 4), FR + 1.0]),
     "  wrong-way-seconds: 4",
     "zones:"] + ["  - %s" % yl(z) for z in zones] + [
     "hazard-regions: %s" % yl(hz),
     "checkpoints:"] + ["  - %s" % yl(c) for c in cps] + [
     "notes:",
     '  route: "%d rings + the finish ring, %.0f blocks per lap (ring to ring); %d boost, %d surge, %d lift"' % (N - 1, total, kinds_n["boost"], kinds_n["surge"], kinds_n["lift"]),
     '  glide-sim: "%.1f s per lap for the simulated pilot (vanilla elytra physics, no rockets)"' % res["time_s"],
     '  guard: "hazard boxes: more than 80 blocks off the line, or 26 below the lowest line point nearby = back to the last ring; touching the ground = crash"']
open(os.path.join(OUT, "map.yml"), "w", encoding="utf-8").write("\n".join(Y) + "\n")
json.dump({"rings_local": [rg["l"].round(1).tolist() for rg in course[1:]], "radius": [float(rg["r"]) for rg in course[1:]],
           "kinds": [rg["kind"] for rg in course[1:]], "finish_local": F["l"].round(1).tolist(), "gantry_local": [gx, gy, gz],
           "origin": O, "blocks": int(len(P)), "local_min": mn.tolist(), "local_max": mx.tolist(), "length": total, "loop": True,
           "sim_time_s": res["time_s"], "sim_ok": res["ok"], "sim_path_local": (np.array(res["path"][::4]) - np.array(O)).round(1).tolist(),
           "hazards": len(hz), "grazes": grazes, "stripped_ring_blocks": stripped, "blocked_discs": blocked, "air_fallback": air_fallback},
          open(os.path.join(HERE, "out", "hylur_elytra_build.json"), "w"), indent=1)
log("wrote %s: %d blocks, %d names, local %s..%s, loop %.0f blocks" % (OUT, len(P), len(B.names), mn.tolist(), mx.tolist(), total))
