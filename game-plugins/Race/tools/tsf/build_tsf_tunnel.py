"""Terra Swoop Force, Tunnel N (2, 3 or 4) as a Race elytra course (map id tsf_tunnelN). Generalised from build_tsf_t1.py.
Reads the UPGRADED + command-block-free world copy (repo root tsf_view/region), writes map.yml + blocks.mcmi.gz. DATA ONLY.
Tunnel 2 flows toward -z in the source world: it is rotated 180 degrees about y on read (block states rotated too) so that every
course runs +z like tunnel 1. The ridge path is computed here (route.py logic) instead of by a separate script.
Map by Noxcrew (Terra Swoop Force 1.1.5), see the licence note in the generated map.yml.

python -E -P build_tsf_tunnel.py <N> <tsf_view/region> <out_dir> [--no-write]
"""
# owner 2026-12-06 (TSF flown like MCC): no rings, no barrier pads under checkpoint spawns, no glass start floor, no rockets / refills.
# Our own blocks are only made with MAKE_RINGS = True. After building, run tsf_mcc.py (original start + hatch, tunnel 2/3 start pod
# import, tunnel 3 finish) - it rewrites map.yml start: and the start area of blocks.mcmi.gz.
MAKE_RINGS = False

import sys, os, re, math, json, time, collections
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
MYDIR = os.path.dirname(os.path.abspath(__file__)); HERE = MYDIR
sys.path.insert(0, os.path.join(MYDIR, "..", "hylur"))
from hylur_common import *   # Blocks, ring_cells, ring_cells_ang, disc_cells, box_of, seg_dist, yl, mca2tg, np, NONSOLID
N = int(sys.argv[1]); RD, OUT = sys.argv[2], sys.argv[3]
# zone = tunnelN.json box, S/E = death-zone start / finish side (source-world z), hint = start spawn (x, y) near the tunnel mouth
TUN = {
    2: dict(zone=(246, 396, 3114, 4624), flow=-1, S=4559, E=3189, hint=(335, 233)),
    3: dict(zone=(231, 396, 5625, 7138), flow=1, S=5697, E=7077, hint=(283, 217)),
    4: dict(zone=(246, 411, 9816, 11259), flow=1, S=9816, E=11174, hint=(321, 199)),
}[N]
# rider's-eye sample points (source-world x y z) taken along the real flight line; they only steer the ridge path away from side branches
GUIDE = {2: [(337, 219, 4540), (332, 174, 4300), (341, 118, 4100), (330, 127, 3900), (338, 73, 3600), (340, 34, 3300)],
         3: [(283, 217, 5720), (290, 184, 5900), (287, 121, 6150), (284, 117, 6400), (284, 91, 6650), (289, 35, 6950)],
         4: []}[N]
# owner 2026-12-06 (feedback #59-#64): plugs for openings into the void / off the one route, LOCAL coords; map.yml "seal:" fills only
# the empty cells of each box with stone. Found with a flood fill from the race line. NOTE: the live map.yml files were since edited by
# hand (course.mandatory: false, crash-kills, seal comments) - re-running this builder overwrites them.
SEALS = {3: [[9, 172, 88, 11, 197, 120], [14, 181, 132, 16, 185, 134], [0, 120, 256, 48, 185, 260], [4, 120, 256, 6, 185, 292], [22, 193, 309, 32, 195, 321]],
         4: [[-7, 74, 665, 12, 83, 667], [-11, 72, 670, -9, 81, 681], [11, 70, 711, 12, 87, 735], [59, 69, 590, 60, 101, 624]]}
zx0, zx1, zz0, zz1 = TUN["zone"]; FLOW = TUN["flow"]
X0, X1, Y0, Y1, Z0, Z1 = zx0 - 25, zx1 + 25, 0, 255, zz0 - 8, zz1 + 5
XS, ZS = X0 + X1, Z0 + Z1                    # flip sums (rotation 180: x' = XS - x, z' = ZS - z)
def vx(x): return XS - x if FLOW < 0 else x
def vz(z): return ZS - z if FLOW < 0 else z
S_V, E_V = vz(TUN["S"]), vz(TUN["E"])        # death zone start / finish side in "virtual" (+z) coordinates
Z_START, Z_END = S_V + 32, E_V - 12
HINT = (vx(TUN["hint"][0]), TUN["hint"][1])
GV = sorted((vz(g[2]), vx(g[0]), g[1]) for g in GUIDE)
def guide_at(z):
    if not GV: return None
    zs = [g[0] for g in GV]
    return (float(np.interp(z, zs, [g[1] for g in GV])), float(np.interp(z, zs, [g[2] for g in GV])))
O = (HINT[0] - 25, 20, S_V - 8)              # local = virtual world - O
T0 = time.time()
def log(*a): print("[%5.1fs]" % (time.time() - T0), *a, flush=True)
log("tunnel", N, "flow", FLOW, "virtual start/end", S_V, E_V, "Z_START/END", Z_START, Z_END, "origin", O)

GP = ["minecraft:air"]; GI = {"minecraft:air": 0}
G = np.zeros((X1 - X0 + 1, Y1 - Y0 + 1, Z1 - Z0 + 1), np.int16)
for tz in range(Z0, Z1 + 1, 240):
    ez = min(Z1, tz + 239)
    g, pal, st = mca2tg.read_box(RD, X0, Y0, tz, X1, Y1, ez)
    lut = np.zeros(len(pal), np.int16)
    for i, p in enumerate(pal):
        if i == 0: continue
        if FLOW < 0: p = mca2tg.rot_state(p, 180)
        if p not in GI: GI[p] = len(GP); GP.append(p)
        lut[i] = GI[p]
    G[:, :, tz - Z0:ez - Z0 + 1] = lut[g]
    log("read z", tz, ez)
if FLOW < 0: G = np.ascontiguousarray(G[::-1, :, ::-1])      # virtual coords: index i -> virtual x = X0 + i
log("grid", G.shape, "palette", len(GP))
NS = np.array([False] + [bool(re.search(NONSOLID.pattern, n.split("[")[0].split(":")[-1])) for n in GP[1:]])
SOL = (G != 0) & ~NS[G]              # solid for collision / pad checks
AIR = (G == 0)
def interior():
    s = ~AIR
    l = np.maximum.accumulate(s, axis=0); r = np.maximum.accumulate(s[::-1], axis=0)[::-1]
    d = np.maximum.accumulate(s, axis=1); u = np.maximum.accumulate(s[:, ::-1], axis=1)[:, ::-1]
    return AIR & l & r & d & u
INT = interior()
log("interior cells", int(INT.sum()))

def clearance_map(M, cap=24):
    C = np.zeros(M.shape, np.int16); cur = M.copy()
    for k in range(1, cap):
        C[cur] = k; p = np.pad(cur, 1)
        cur = cur & p[:-2, 1:-1] & p[2:, 1:-1] & p[1:-1, :-2] & p[1:-1, 2:] & p[:-2, :-2] & p[2:, 2:] & p[:-2, 2:] & p[2:, :-2]
        if not cur.any(): break
    return C
# ---- ridge path (route.py): per z slice, follow the best-clearance cell near the previous one
path = []; prev = None
for z in range(S_V + 2, min(Z1 - 2, Z_END + 60)):
    C = clearance_map(INT[:, :, z - Z0])
    if prev is None:
        xs, ys = np.nonzero(C >= 1)
        if len(xs) == 0: continue
        sc = C[xs, ys] * 1.0 - np.hypot(xs + X0 - HINT[0], ys - HINT[1]) * 0.4
        k = int(np.argmax(sc)); prev = (int(xs[k]) + X0, int(ys[k]) + Y0)
        log("route seed", prev, "at z", z, "clearance", int(C[xs[k], ys[k]]))
    px, py = prev[0] - X0, prev[1] - Y0
    xs, ys = np.nonzero(C >= 1)
    if len(xs) == 0: log("route empty at z", z); break
    d = np.hypot(xs - px, ys - py); near = d <= 9
    if not near.any(): log("route lost at z", z, prev); break
    cx, cy = xs[near], ys[near]; cc = C[cx, cy]
    sc = cc * 3 - np.hypot(cx - px, cy - py) * 0.5
    ga = guide_at(z)
    if ga: sc = sc - np.hypot(cx + X0 - ga[0], cy + Y0 - ga[1]) * 0.12
    k = int(np.argmax(sc)); prev = (int(cx[k]) + X0, int(cy[k]) + Y0)
    path.append((prev[0], prev[1], z, int(cc[k])))
cl = np.array([p[3] for p in path]); log("route", len(path), path[0], path[-1], "clearance min/median", cl.min(), np.median(cl), "frac<3", float((cl < 3).mean()))
json.dump(path, open(os.path.join(MYDIR, "t%d_path.json" % N), "w"))

P = np.array(path, float)      # x y z clearance, one per z
P = P[(P[:, 2] >= Z_START - 40) & (P[:, 2] <= Z_END + 40)]
def smooth(a, k=41):
    pad = np.pad(a, (k // 2, k // 2), mode="edge"); return np.convolve(pad, np.ones(k) / k, mode="valid")
PS = P.copy(); PS[:, 0] = smooth(P[:, 0]); PS[:, 1] = smooth(P[:, 1])
def at_z(z):
    i = int(np.clip(round(z - P[0, 2]), 0, len(P) - 1)); return PS[i, :3]
def inside(x, y, z): return bool(INT[int(x) - X0, int(y) - Y0, int(z) - Z0])

def component_bbox(px, py, z):
    sl = INT[:, :, z - Z0]
    sx, sy = int(round(px)) - X0, int(round(py)) - Y0
    if not sl[sx, sy]:
        near = [(abs(i) + abs(j), sx + i, sy + j) for i in range(-6, 7) for j in range(-6, 7)
                if 0 <= sx + i < sl.shape[0] and 0 <= sy + j < sl.shape[1] and sl[sx + i, sy + j]]
        if not near: return None
        _, sx, sy = min(near)
    seen = {(sx, sy)}; q = collections.deque([(sx, sy)])
    while q:
        a, b = q.popleft()
        for da, db in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            n = (a + da, b + db)
            if n not in seen and 0 <= n[0] < sl.shape[0] and 0 <= n[1] < sl.shape[1] and sl[n]:
                seen.add(n); q.append(n)
    xs = [s[0] for s in seen]; ys = [s[1] for s in seen]
    return min(xs) + X0, max(xs) + X0, min(ys) + Y0, max(ys) + Y0

def clearance_at(px, py, z):
    sl = INT[:, :, z - Z0]; sx, sy = int(round(px)) - X0, int(round(py)) - Y0
    for r in range(1, 30):
        sub = sl[max(0, sx - r):sx + r + 1, max(0, sy - r):sy + r + 1]
        if not sub.all(): return r - 1
    return 29

def snap(c, z):
    """Move the smoothed path point to the best-clearance cell within 10 (smoothing can push it into a wall)."""
    sl = INT[:, :, z - Z0]; C = np.zeros(sl.shape, np.int16); cur = sl.copy()
    for k in range(1, 24):
        C[cur] = k; pp = np.pad(cur, 1)
        cur = cur & pp[:-2, 1:-1] & pp[2:, 1:-1] & pp[1:-1, :-2] & pp[1:-1, 2:] & pp[:-2, :-2] & pp[2:, 2:] & pp[:-2, 2:] & pp[2:, :-2]
        if not cur.any(): break
    px, py = int(round(c[0])) - X0, int(round(c[1])) - Y0
    ii, jj = np.nonzero(C[max(0, px - 10):px + 11, max(0, py - 10):py + 11] > 0)
    if len(ii) == 0: return c
    ii = ii + max(0, px - 10); jj = jj + max(0, py - 10)
    sc = C[ii, jj] * 3 - np.hypot(ii - px, jj - py) * 0.5
    k = int(np.argmax(sc)); return np.array([ii[k] + X0, jj[k] + Y0, z], float)


def widen_box(c, z, xa, xb, ya, yb, lim=80):
    """The enclosure test (INT) can split a wide, flat cave into pieces, which would make the gate narrower than the real space.
    Union the INT component box with how far open space (no solid block) reaches from the path point sideways and up/down."""
    cx, cy = int(round(c[0])), int(round(c[1])); zz = z + 1 - Z0
    def reach(line):
        n = 0
        for v in line:
            if v: break
            n += 1
        return n
    for dy in range(-6, 7, 2):
        y = cy + dy
        if not (Y0 <= y <= Y1): continue
        row = SOL[:, y - Y0, zz]
        if row[cx - X0]: continue
        xa = min(xa, cx - min(lim, reach(row[:cx - X0][::-1]))); xb = max(xb, cx + min(lim, reach(row[cx - X0 + 1:])))
    for dx in range(-6, 7, 2):
        x = cx + dx
        if not (X0 <= x <= X1): continue
        col = SOL[x - X0, :, zz]
        if col[cy - Y0]: continue
        ya = min(ya, cy - min(lim, reach(col[:cy - Y0][::-1]))); yb = max(yb, cy + min(lim, reach(col[cy - Y0 + 1:])))
    return xa, xb, ya, yb

GATE_STEP = 45
gates = []
for z in range(Z_START + 60, Z_END, GATE_STEP):
    c = snap(at_z(z), z); r = clearance_at(c[0], c[1], z)
    bb = [b for b in (component_bbox(c[0], c[1], zz) for zz in (z, z + 1, z + 2)) if b]
    xa = min(b[0] for b in bb); xb = max(b[1] for b in bb); ya = min(b[2] for b in bb); yb = max(b[3] for b in bb)
    xa, xb, ya, yb = widen_box(c, z, xa, xb, ya, yb)
    t = at_z(z + 25) - at_z(z - 25); t = t / np.linalg.norm(t)
    gates.append(dict(z=z, c=c, r=r, box=(xa, xb, ya, yb), n=t))
FIN_Z = Z_END
gates = [g for g in gates if FIN_Z - g["z"] >= 30]       # no gate right on top of the finish line
fc = snap(at_z(FIN_Z), FIN_Z); fr = clearance_at(fc[0], fc[1], FIN_Z); fb = component_bbox(fc[0], fc[1], FIN_Z)
fb = widen_box(fc, FIN_Z, *fb)
log("gates", len(gates), "radius min/median", min(g["r"] for g in gates), int(np.median([g["r"] for g in gates])), "finish r", fr, fb)

# owner 2026-12-06 (#87/#88 "can we just have the actual ending loop where the map intends it to be"): the finish is the map's OWN
# checkered arch (black concrete / yellow terracotta frame round a quartz opening, ~11 blocks past the finish side), not a ring of ours.
def finish_arch(z_from):
    """first z slice (virtual world) at or after z_from holding the arch; returns (z, x0, x1, y0, y1) of its open hole, or None"""
    ky = [i for i, n in enumerate(GP) if n.split("[")[0] in ("minecraft:black_concrete", "minecraft:yellow_terracotta")]
    qz = [i for i, n in enumerate(GP) if n.split("[")[0] == "minecraft:quartz_block"]
    for z in range(max(Z0, z_from), Z1 + 1):
        sl = G[:, :, z - Z0]
        if np.isin(sl, ky).sum() < 60 or np.isin(sl, qz).sum() < 20: continue
        w = np.argwhere(np.isin(sl, ky)); cx, cy = int(round(w[:, 0].mean())), int(round(w[:, 1].mean()))
        if SOL[cx, cy, z - Z0]: continue
        seen = {(cx, cy)}; st = [(cx, cy)]
        while st:
            x, y = st.pop()
            for q in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
                if q in seen or not (w[:, 0].min() <= q[0] <= w[:, 0].max() and w[:, 1].min() <= q[1] <= w[:, 1].max()) or SOL[q[0], q[1], z - Z0]: continue
                seen.add(q); st.append(q)
        S = np.array(list(seen))
        return z, S[:, 0].min() + X0, S[:, 0].max() + X0, S[:, 1].min() + Y0, S[:, 1].max() + Y0
    return None
ARCH_F = finish_arch(FIN_Z)
log("finish arch (map's own):", ARCH_F)

def free_box(cx, cy, cz, hx=7, hy0=2, hy1=7, hz=6):
    return not SOL[cx - hx - X0:cx + hx + 1 - X0, cy - hy0 - Y0:cy + hy1 + 1 - Y0, cz - hz - Z0:cz + hz + 1 - Z0].any()
gantry = None
for z in range(Z_START - 30, Z_START + 120, 2):
    c = at_z(z)
    for dx in (0, -3, 3, -6, 6, -9, 9):
        for dy in (-2, 0, -4, 2, -6):
            cx, cy = int(round(c[0])) + dx, int(round(c[1])) + dy
            if free_box(cx, cy, z) and inside(cx, cy + 2, z):
                gantry = (cx, cy, z); break
        if gantry: break
    if gantry: break
log("gantry (world)", gantry)
if gantry is None: raise SystemExit("no room for the start platform")
gx, gy, gz0 = gantry
gates = [g for g in gates if g["z"] > gz0 + 25]

# ---- block set (local coords): box of 48 around every path cell, hollowed
D = 48
KEEPY = np.zeros(G.shape, bool)
for row in P:
    x, y, z = int(row[0]) - X0, int(row[1]) - Y0, int(row[2]) - Z0
    KEEPY[max(0, x - D):x + D + 1, max(0, y - D):y + D + 1, z] = True
Gc = np.where(KEEPY, G, 0).astype(np.int16)
opq = np.array([False] + [not re.search(mca2tg.NOT_OPAQUE.pattern, n.split("[")[0].split(":")[-1]) for n in GP[1:]])
op = opq[Gc]; inner = op.copy()
inner[0] = inner[-1] = False; inner[:, 0] = inner[:, -1] = False; inner[:, :, 0] = inner[:, :, -1] = False
for ax in range(3):
    for s in (1, -1): inner &= np.roll(op, s, axis=ax)
Gc[inner] = 0
xs, ys, zs = np.nonzero(Gc)
pts = np.stack([xs + X0 - O[0], ys + Y0 - O[1], zs + Z0 - O[2], Gc[xs, ys, zs]], 1).astype(np.int32)
log("blocks after cut+hollow", len(pts), "(hollowed", int(inner.sum()), ")")
B = Blocks(pts, GP); del pts, Gc, op, inner

def L(p): return np.array([p[0] - O[0], p[1] - O[1], p[2] - O[2]], float)
def clear(x, y, z): return not B.solid(x, y, z)

def open_cells(c, n, r, ax=1.5):
    """cells whose centre lies inside the ring opening: in-plane distance <= r, axial offset <= ax"""
    nn = np.array(n, float); nn /= np.linalg.norm(nn); R = int(math.ceil(r + ax)) + 1; c0 = np.floor(c).astype(int); out = []
    for i in range(-R, R + 1):
        for j in range(-R, R + 1):
            for k in range(-R, R + 1):
                q = c0 + (i, j, k); d = q + 0.5 - c; a = float(d @ nn)
                if abs(a) <= ax and math.sqrt(max(0.0, float(d @ d) - a * a)) <= r: out.append(tuple(q))
    return out
def opening_blocked(c, n, r): return sum(1 for q in open_cells(c, n, r) if B.solid(*q))
RO = 0.5    # clean opening = ringr + RO; frame stroke radii are ringr + 1.5 / + 2.4 so every frame cell centre is >= ringr + 0.63 out

refills = []; REFILL_EVERY = 3; ringn = 0; ringbad = []
for i, g in enumerate(gates):
    r0 = max(0, min(g["r"] - 2, 7)); rr_ = r0
    while rr_ >= 3 and opening_blocked(L(g["c"]) + 0.5, g["n"], rr_ + RO): rr_ -= 1
    g["ringr"] = rr_ if rr_ >= 3 else 0
    if g["ringr"] >= 3:
        refill = i % REFILL_EVERY == REFILL_EVERY - 1
        mat = "minecraft:verdant_froglight" if refill else "minecraft:ochre_froglight"
        for rad in (g["ringr"] + 1.5, g["ringr"] + 2.4):
            for q in ring_cells(L(g["c"]) + 0.5, g["n"], rad):
                if MAKE_RINGS and clear(*q): B.put(*q, mat)
        ringn += 1
        bad = opening_blocked(L(g["c"]) + 0.5, g["n"], g["ringr"] + RO)
        if bad: ringbad.append((i + 1, bad))
    if i % REFILL_EVERY == REFILL_EVERY - 1:
        rr = max(2.0, min(g["ringr"] - 1, 4.5))
        refills.append({"name": "gate %d" % (i + 1), "box": box_of(disc_cells(L(g["c"]) + 0.5, g["n"], rr)), "rockets": 2})
fn = at_z(FIN_Z + 25) - at_z(FIN_Z - 25); fn /= np.linalg.norm(fn)
FR = max(3, min(fr - 2, 9))
while FR > 3 and opening_blocked(L(fc) + 0.5, fn, FR + RO): FR -= 1
if not ARCH_F:                                    # fallback only: a map without its own finish arch gets our ring
    for rad in (FR + 1.5, FR + 2.4, FR + 3.3):
        for q, t in ring_cells_ang(L(fc) + 0.5, fn, rad).items():
            if MAKE_RINGS and clear(*q): B.put(*q, "minecraft:white_concrete" if int(t / (2 * math.pi) * 16) % 2 == 0 else "minecraft:black_concrete")
fbad = opening_blocked(L(fc) + 0.5, fn, FR + RO)
if fbad: ringbad.append(("finish", fbad))
log("rings placed: %d gate rings + finish ring (radius %d); refills %d; blocked openings: %s" % (ringn, FR, len(refills), ringbad or "none"))

legpts = [np.array([gx + .5, gy + 1, gz0 + .5])] + [g["c"] + 0.5 for g in gates] + [fc + 0.5]
def far_from_legs(p, d): return all(seg_dist(p, a, b) > d for a, b in zip(legpts, legpts[1:]))

cps = []; nopad = []
for i, g in enumerate(gates):
    c = g["c"]; xa, xb, ya, yb = g["box"]
    nxt = gates[i + 1]["c"] if i + 1 < len(gates) else fc
    pad = None
    for fwd in (8, 12, 5, 16):
        for lat in (7, 10, 13, 16, 4):
            for sg in (1, -1):
                for dy in (-2, 0, 2, -5, 4):
                    px, py, pz = int(round(c[0] + sg * lat)), int(round(c[1] + dy)), int(round(c[2] + fwd))
                    try:
                        okc = all(INT[x - X0, y - Y0, z - Z0] for x in range(px - 1, px + 2) for y in range(py, py + 4) for z in range(pz - 1, pz + 2))
                    except IndexError: okc = False
                    if not okc: continue
                    if not far_from_legs(np.array([px + .5, py + 1.5, pz + .5]), 5.0): continue
                    pad = (px, py, pz); break
                if pad: break
            if pad: break
        if pad: break
    if pad is None:
        pad = (int(round(c[0])), int(round(c[1])), int(round(c[2] + 6))); nopad.append(i + 1)
    px, py, pz = pad
    for x in range(px - 1, px + 2):
        for z in range(pz - 1, pz + 2): MAKE_RINGS and B.put(x - O[0], py - 1 - O[1], z - O[2], "minecraft:barrier")
    syaw = math.degrees(math.atan2(-(nxt[0] - (px + .5)), nxt[2] - (pz + .5)))
    gate = {"at": [round((xa + xb) / 2 + 0.5 - O[0], 2), round(c[2] + 1.5 - O[2], 2)], "dir": [0.0, 1.0],
            "width": float(xb - xa + 3), "depth": 3.0, "y": [round(ya - 1.0 - O[1], 1), round(yb + 2.0 - O[1], 1)]}
    cps.append({"order": i + 1, "name": "gate %d" % (i + 1),
                "gates": [{"gate": gate, "spawn": [px - O[0], py - O[1], pz - O[2], round(syaw)], "name": "gate %d" % (i + 1)}]})
log("checkpoints", len(cps), "pads on the line (no free pocket) at", nopad)

sx0, sx1, sz0, sz1 = gx - 5 - O[0], gx + 5 - O[0], gz0 - 4 - O[2], gz0 + 4 - O[2]
ly = gy - O[1]
for x in range(sx0, sx1 + 1):
    for z in range(sz0, sz1 + 1): MAKE_RINGS and B.put(x, ly - 1, z, "minecraft:glass")
strip = [sx0, ly, sz0, sx1, ly + 1, sz1]
floor = [[sx0, ly - 1, sz0, sx1, ly - 1, sz1]]
barrier = [[x, ly, z, x, ly + 2, z] for x in range(sx0 - 1, sx1 + 2) for z in range(sz0 - 1, sz1 + 2)
           if not (sx0 <= x <= sx1 and sz0 <= z <= sz1)]

os.makedirs(OUT, exist_ok=True)
PT = B.pts(); mn = PT[:, :3].min(0); mx = PT[:, :3].max(0)
mca2tg.write_mcmi(os.path.join(OUT, "blocks.mcmi.gz"), PT, B.names)
pb = [int(mn[0]) - 40, int(mn[1]) - 20, int(mn[2]) - 40, int(mx[0]) + 40, int(mx[1]) + 40, int(mx[2]) + 40]
fl = L(fc) + 0.5
lap = {"at": [round(fl[0], 2), round(fl[2], 2)], "dir": [0.0, 1.0], "width": float((fb[1] - fb[0]) + 3), "depth": 3.0,
       "y": [round(fb[2] - 1.0 - O[1], 1), round(fb[3] + 2.0 - O[1], 1)]}
if ARCH_F:
    az, ax0, ax1, ay0, ay1 = ARCH_F
    lap = {"at": [round((ax0 + ax1 + 1) / 2 - O[0], 2), az + 0.5 - O[2]], "dir": [0.0, 1.0], "width": float(ax1 - ax0 + 3), "depth": 3.0,
           "y": [float(ay0 - 1 - O[1]), float(ay1 + 2 - O[1])]}
total = float(np.linalg.norm(np.diff(np.array(legpts), axis=0), axis=1).sum())
Y = ["# Terra Swoop Force, Tunnel %d as a Race elytra course. Generated by game-plugins/Race/tools/tsf/build_tsf_tunnel.py." % N,
     "# Map by Noxcrew (free download, Terra Swoop Force 1.1.5). Read Me: credit Noxcrew + https://noxcrew.com/tsf when streamed / recorded;",
     "# no other licence text ships with the map. Command blocks, entities and the datapack were removed.",
     "id: tsf_tunnel%d" % N, 'name: "Terra Swoop Force: Tunnel %d"' % N, "type: elytra", 'credit: "Noxcrew"',
     'source: %s' % yl("Terra Swoop Force v1.1.5 (Noxcrew), Tunnel %d; source world x %d..%d z %d..%d%s, origin %s (virtual coords)" % (N, X0, X1, Z0, Z1, " rotated 180 deg so the course runs +z" if FLOW < 0 else "", list(O))),
     'licence: "free map by Noxcrew; Read Me asks for credit (Noxcrew, https://noxcrew.com/tsf) in videos and streams; no redistribution terms stated"',
     "blocks: blocks.mcmi.gz", "rotation: true", "laps: 1", "round-seconds: 300",
     "void-y: %d" % (int(mn[1]) - 12), "play-bounds: %s" % yl(pb),
     "overview: %s" % yl([sx0 + 5.5, ly + 8, sz0 + 4.5, 0, 25]),
     "start:", "  strip: %s" % yl(strip), "  yaw: 0", "  spawn-step: 1.0",
     "  barrier-block: minecraft:glass", "  barrier: %s" % yl(barrier),
     "  drop-floor-block: minecraft:glass", "  drop-floor: %s" % yl(floor),
     "# TODO(missed-ring): missed-ring handling for TSF maps is a new map.yml key (Race engine agent is adding it); add the key here once it is reported.",
     "course:", "  mandatory: true", '  missed-title: "MISSED GATE"', "  lap-line: %s" % yl(lap),
     ] + (["seal:"] + ["  - %s" % yl(b + ["minecraft:stone"]) for b in SEALS.get(N, [])] if SEALS.get(N) else []) + [
     "checkpoints:"] + ["  - %s" % yl(c) for c in cps] + [
     "crash-kills: false", "respawn-at-start: true", "rockets: 0",
     "notes:",
     '  route: "%d gates + finish, about %.0f blocks of cave from platform to finish, descent %d blocks"' % (len(gates), total, gy - fc[1]),
     '  guard: "the cave is a sealed shell in void: leaving it or dropping below void-y sends you back to the last gate"']
open(os.path.join(OUT, "map.yml"), "w", encoding="utf-8").write("\n".join(Y) + "\n")
json.dump({"gantry_world": [gx, gy, gz0], "gates_world": [[round(float(v), 1) for v in g["c"]] for g in gates], "finish_world": fc.round(1).tolist(),
           "radius": [g["r"] for g in gates], "blocks": int(len(PT)), "local_min": mn.tolist(), "local_max": mx.tolist(), "length": total,
           "pads_on_line": nopad, "origin": O, "rings": ringn + 1, "blocked_rings": ringbad}, open(os.path.join(MYDIR, "tsf_t%d_build.json" % N), "w"), indent=1)
log("wrote", OUT, len(PT), "blocks,", len(B.names), "names, local", mn.tolist(), mx.tolist(), "route %.0f" % total)
