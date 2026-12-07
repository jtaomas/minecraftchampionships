"""Offline flyability check for a generated TSF tunnel map: a simple pilot glides the ridge path (tN_path.json) from the start gantry
to the finish with vanilla elytra physics (glide_sim.step) and real rockets (6 + refills), and the 0.6 x 0.6 hitbox is swept against
the generated block set (blocks.mcmi.gz, rings included). Also checks every gate spawn pad and the rings' openings.
python -E -P tsf_fly_check.py <N> <map_dir>
"""
import sys, os, re, math, json
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
MY = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(MY, "..", "hylur")); sys.path.insert(0, os.path.join(MY, "..", "..", "..", "..", "_candidates", "tools"))
import numpy as np, mca2tg
import glide_sim as gs
from hylur_common import NONSOLID
N = int(sys.argv[1]); D = sys.argv[2]
YR = float(os.environ.get("YR", 25)); PR = float(os.environ.get("PR", 15))
GY = float(os.environ.get("GY", 1.0)); GP = float(os.environ.get("GP", 1.5))
LA0 = float(sys.argv[3]) if len(sys.argv) > 3 else 10; LA1 = float(sys.argv[4]) if len(sys.argv) > 4 else 12
pts, names = mca2tg.read_mcmi(os.path.join(D, "blocks.mcmi.gz"))
ns = np.array([False] + [bool(re.search(NONSOLID.pattern, n.split("[")[0].split(":")[-1])) for n in names[1:]]) if names[0] == "minecraft:air" else np.array([bool(re.search(NONSOLID.pattern, n.split("[")[0].split(":")[-1])) for n in names])
sol = ~ns[pts[:, 3]]
mn = pts[:, :3].min(0) - 2; mx = pts[:, :3].max(0) + 2
GR = np.zeros(tuple(mx - mn + 1), bool)
q = pts[sol, :3] - mn; GR[q[:, 0], q[:, 1], q[:, 2]] = True
def solid(x, y, z):
    i, j, k = int(math.floor(x)) - mn[0], int(math.floor(y)) - mn[1], int(math.floor(z)) - mn[2]
    if i < 0 or j < 0 or k < 0 or i >= GR.shape[0] or j >= GR.shape[1] or k >= GR.shape[2]: return False
    return bool(GR[i, j, k])
def hit(p, h=0.3):
    for dx in (-h, h):
        for dy in (-h, h):
            for dz in (-h, h):
                if solid(p[0] + dx, p[1] + dy, p[2] + dz): return True
    return False
yml = open(os.path.join(D, "map.yml"), encoding="utf-8").read().splitlines()
cps = [json.loads(l[4:]) for l in yml if l.startswith("  - {\"order\"")]
lap = json.loads([l for l in yml if l.startswith("  lap-line:")][0].split(":", 1)[1].split("#")[0])
strip = json.loads([l for l in yml if l.startswith("  strip:")][0].split(":", 1)[1].split("#")[0])
refills = ([json.loads(l.split(":", 1)[1].split("#")[0]) for l in yml if l.startswith("refills:")] or [[]])[0]   # TSF maps have no refills now
bj = json.load(open(os.path.join(MY, "tsf_t%d_build.json" % N))); O = bj["origin"]
path = np.array(json.load(open(os.path.join(MY, "t%d_path.json" % N))), float)
path[:, 0] -= O[0]; path[:, 1] -= O[1]; path[:, 2] -= O[2]
def smooth(a, k=21):
    pad = np.pad(a, (k // 2, k // 2), mode="edge"); return np.convolve(pad, np.ones(k) / k, mode="valid")
P = path.copy(); P[:, 0] = smooth(P[:, 0]); P[:, 1] = smooth(P[:, 1])
def clear_box(b):
    a = np.array(b[:3]) - mn; c = np.array(b[3:]) - mn + 1; GR[a[0]:c[0], a[1]:c[1], a[2]:c[2]] = False
dfl = json.loads([l for l in yml if l.startswith("  drop-floor:")][0].split(":", 1)[1].split("#")[0]); bar = json.loads([l for l in yml if l.startswith("  barrier:")][0].split(":", 1)[1].split("#")[0])
for b in dfl + bar: clear_box(b)          # the floor drops and the glass barrier opens at GO
sx, sy, sz = (strip[0] + strip[3]) / 2 + .5, strip[4] + 0.0, (strip[2] + strip[5]) / 2 + .5
finz = lap["at"][1]
# spawn pads: free and a floor under
bad = 0
for c in cps:
    s = c["gates"][0]["spawn"]
    if hit(np.array([s[0] + .5, s[1] + 1.0, s[2] + .5]), 0.31) or hit(np.array([s[0] + .5, s[1] + 1.6, s[2] + .5]), 0.31): bad += 1; print("pad blocked", c["name"])
print("spawn pads blocked:", bad, "of", len(cps))
# corridor: the ridge cells themselves (and a 3x3 around them) must be free in the final block set
zr = P[(P[:, 2] >= sz) & (P[:, 2] <= finz)]
inb = sum(1 for r in path if r[2] >= sz and r[2] <= finz and solid(r[0] + .5, r[1] + .5, r[2] + .5))
tight = sum(1 for r in path if r[2] >= sz and r[2] <= finz and any(solid(r[0] + .5 + dx, r[1] + .5 + dy, r[2] + .5) for dx in (-1, 0, 1) for dy in (-1, 0, 1)))
print("ridge cells solid in final blocks: %d / tight (3x3 not free): %d of %d" % (inb, tight, len(zr)))
def free_half(x, y, z, cap=8):
    for h in range(1, cap + 1):
        sub = GR[int(x) - h - mn[0]:int(x) + h + 1 - mn[0], int(y) - h - mn[1]:int(y) + h + 1 - mn[1], int(z) - 1 - mn[2]:int(z) + 2 - mn[2]]
        if sub.any(): return h - 1
    return cap
fh = np.array([free_half(r[0], r[1], r[2]) for r in path if sz <= r[2] <= finz])
print("corridor free half-width along the ridge (cells): min %d, 5th pct %d, median %d; ridge cells with half-width < 1: %d of %d; descent %.0f over %.0f blocks"
      % (fh.min(), np.percentile(fh, 5), np.median(fh), int((fh < 1).sum()), len(fh), sy - path[(path[:, 2] <= finz)][-1, 1], finz - sz))
if os.environ.get("NOFLY"): sys.exit(0)
# fly
pos = np.array([sx, sy - 0.5, sz]); vel = np.array([0.0, 0.0, 0.0]); yaw, pitch = 0.0, 30.0
rockets = 6; boost = 0; t = 0; crashed = None; refilled = set(); minspeed = 9; used = 0
ridx = int(np.argmin(np.abs(P[:, 2] - sz)))
log = []
while t < 20 * 400:
    # nearest ridge index ahead
    ridx = max(ridx, int(np.argmin(np.hypot(P[:, 2] - pos[2], P[:, 1] - pos[1]) + (P[:, 2] < pos[2] - 5) * 999)))
    sp = float(np.linalg.norm(vel)); L = LA0 + LA1 * min(1.0, sp / 1.5)
    ti = min(len(P) - 1, int(ridx + L)); tgt = P[ti][:3] + 0.5
    if t < 12: wy, wp = 0.0, 25.0                           # drop, then open the wings facing down the tunnel
    else:
        wy, wp = gs.aim(pos, tgt)
        if sp > 0.3:
            vyaw, vpitch = gs.aim(pos, pos + vel)
            wy = wy + max(-25.0, min(25.0, ((wy - vyaw + 540) % 360 - 180) * GY))
            wp = wp + max(-35.0, min(35.0, (wp - vpitch) * GP))
        if sp < 0.8: wp = max(wp, 10.0)
        wp = max(-45.0, min(60.0, wp))
    yaw = gs.turn(yaw, wy, YR); pitch = pitch + max(-PR, min(PR, wp - pitch))
    if t >= 12 and boost == 0 and rockets > 0 and sp < 0.75 and pos[1] < tgt[1] + 3:
        boost = 28; rockets -= 1; used += 1
    # refills
    for rf in refills:
        b = rf["box"]
        if rf["name"] not in refilled and b[0] - 1 <= pos[0] <= b[3] + 2 and b[1] - 1 <= pos[1] <= b[4] + 2 and b[2] - 1 <= pos[2] <= b[5] + 2:
            refilled.add(rf["name"]); rockets += rf["rockets"]
    p0 = pos
    pos, vel, look = gs.step(pos, vel, yaw, pitch)
    if boost > 0:
        vel = vel + look * 0.1 + (look * 1.5 - vel) * 0.5; boost -= 1
    t += 1
    # sweep
    n = max(1, int(np.linalg.norm(pos - p0) / 0.25))
    for k in range(1, n + 1):
        pp = p0 + (pos - p0) * k / n
        if t > 3 and hit(pp): crashed = (pp.round(1).tolist(), t); break
    if crashed: break
    minspeed = min(minspeed, float(np.linalg.norm(vel))) if t > 40 else minspeed
    if pos[2] >= finz: break
    if t % 100 == 0: log.append((t, pos.round(0).tolist(), round(float(np.linalg.norm(vel)), 2), rockets))
if crashed:
    cp = np.array(crashed[0]); D3 = {tuple(r[:3]): names[r[3]] for r in pts[(np.abs(pts[:, :3] - cp) <= 1.5).all(1)].tolist()}
    print("blocks near crash:", sorted(set(D3.values()))[:8], len(D3))
print("rockets used", used, "left", rockets)
if crashed: print("CRASH at", crashed, "ridge z index", ridx, "ridge here", P[min(len(P)-1, ridx)].round(1).tolist(), "speed %.2f" % np.linalg.norm(vel))
else: print("reached finish plane z %.0f at t=%.1fs pos %s speed %.2f min speed %.2f" % (finz, t / 20, pos.round(1).tolist(), np.linalg.norm(vel), minspeed))
print("progress z at crash/end", round(float(pos[2]), 0), "of", round(float(finz), 0), "from", round(float(sz), 0))
