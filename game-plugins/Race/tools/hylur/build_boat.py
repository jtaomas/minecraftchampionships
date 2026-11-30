"""Hylur boat race, LOOP version (map id hylur_boat, "Hylur Ice Run"): the south loop of the long packed-ice ribbon B of the
Hylur world, closed with a new ~330-block ice link built in the builder's own track style, raced as 2 laps.

Why the south loop (see HYLUR_REDESIGN.md, section 7): ribbon B steps DOWN from y65 (start of the north arc) to y62 and boats
cannot climb a block, so a closed loop has to stay on one level. The y62 part of B is s 1334..3040; its far end (s 3040) is
~290 blocks from the point where B runs west at s 2250, the shortest join on that level. The link leaves B at s 3010 (heading
north-east), swings north around the giant tree at (1520, 1645) and merges into B at s 2250 heading west. The rest of the
ribbon (north arc, east side, ribcage) is not raced: a hedge closes the old track behind the merge.

Track style copied from B: packed ice (y62) on sea lantern (y61) on grey glazed terracotta (y60), 14 wide, a smooth-stone kerb
with a grey concrete cap and two invisible barrier blocks on top at both edges, dirt / grass banks.

Race: start grid on the straight after the merge (heading west), lap line + chequered arch just ahead of the grid, ordered
checkpoints every ~110 blocks with boat respawns on the centre line, chevron arrows every ~40 blocks at ice height (TURN arrows
before bends), lane guard, routes (respawns face along the track). laps: 2.

python -E -P build_boat.py <region_dir> <ice_npz> <centre_npz> <out_dir>
  ice_npz:    world_ice.npz (ytop = highest packed ice per column, world y 36..84; x1, z1)
  centre_npz: trackB_centre.npz (C = centreline samples every 2 blocks in world x,z, W = width)
"""
import sys, os, math, json, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))   # python -P drops the script folder
from hylur_common import *

RD, ICE, CEN, OUT = sys.argv[1:5]
T0 = time.time()
def log(*a): print("[%5.1fs]" % (time.time() - T0), *a, flush=True)

f = np.load(ICE); YT = f["ytop"].astype(np.int32); X1, Z1 = int(f["x1"]), int(f["z1"])
TRK = (YT >= 61) & (YT <= 66)
c = np.load(CEN); CB = c["C"]; WB = c["W"]
STEP = 2.0
ICE_Y = 62                                   # every cell of the loop is on the y62 level
K_A, K_B = 2250 // 2, 3010 // 2              # merge into B (s 2250, heading west) / leave B (s 3010, heading north-east)

def tanB(k):
    a = CB[max(0, k - 3)]; b = CB[min(len(CB) - 1, k + 3)]; t = b - a; return t / np.linalg.norm(t)

# ---------------------------------------------------------------- the link (new track), world x / z control points
LINK_CTRL = [CB[K_B - 6], CB[K_B], (1545, 1800), (1562, 1762), (1569, 1716), (1572, 1670), (1569, 1624), (1556, 1590),
             (1532, 1563), CB[K_A], CB[K_A + 6]]
sp, idx = spline([np.array(p, float) for p in LINK_CTRL], 1.0)
link = sp[idx[1]:idx[-2] + 1]                # from CB[K_B] to CB[K_A]
# resample every STEP blocks
d = np.r_[0, np.cumsum(np.linalg.norm(np.diff(link, axis=0), axis=1))]
LINK = np.array([np.interp(np.arange(0, d[-1], STEP), d, link[:, i]) for i in (0, 1)]).T
LOOP = np.concatenate([CB[K_A:K_B], LINK])  # B part (s 2250 .. 3008) then the link back to s 2250: closed
NL = len(LOOP)
S = np.arange(NL) * STEP
WID = np.r_[WB[K_A:K_B], np.full(len(LINK), 14.0)]
log("loop: B %.0f + link %.0f = %.0f blocks (%d samples)" % ((K_B - K_A) * STEP, len(LINK) * STEP, NL * STEP, NL))

def tan(k):
    a = LOOP[(k - 3) % NL]; b = LOOP[(k + 3) % NL]; t = b - a; return t / np.linalg.norm(t)

# origin: x centred on the loop (Race slot: local x -290..290), y = the ice (local y 0 = ice top block, arrows at local y 1.03)
O = (int(round((LOOP[:, 0].min() + LOOP[:, 0].max()) / 2)), ICE_Y, int(round(LOOP[:, 1].min())) - 80)
L = lambda wx, wy, wz: (int(wx) - O[0], int(wy) - O[1], int(wz) - O[2])

pts, names, info = cut_corridor(RD, [tuple(p) for p in LOOP], 48, O, log=log)
log("cut: %d blocks, world box %s" % (len(pts), info["world_box"]))
pts = pts[np.abs(pts[:, 0]) <= 288]
B = Blocks(pts, names); del pts

# ---------------------------------------------------------------- strip the floating elytra rings in the corridor
RF = load_rings(); stripped = 0
for row in RF:
    cc = row[:3] - np.array(O) + 0.5; n = row[3:6]; r = row[6]
    if min(np.hypot(LOOP[:, 0] - row[0], LOOP[:, 1] - row[2])) > 60: continue
    nb, u, v = basis(n)
    for a in np.arange(-r - 1.6, r + 1.61, 0.5):
        for b in np.arange(-r - 1.6, r + 1.61, 0.5):
            rr = math.hypot(a, b)
            if rr < r - 1.6 or rr > r + 1.6: continue
            for s_ in (-1.0, -0.5, 0, 0.5, 1.0):
                q = np.floor(cc + a * u + b * v + s_ * nb).astype(int); nm = B.get(*q)
                if nm and ("sea_lantern" in nm or "glass" in nm): B.put(*q, None); stripped += 1
log("stripped %d ring blocks" % stripped)

# ---------------------------------------------------------------- build the link in the builder's track style
def wcell(p): return int(math.floor(p[0])), int(math.floor(p[1]))
k0 = K_A + 40
GLAZED = B.get(*L(int(CB[k0][0]), 60, int(CB[k0][1]))) or "minecraft:gray_glazed_terracotta"
if "glazed" not in GLAZED: GLAZED = "minecraft:gray_glazed_terracotta"
log("track base block copied from B: %s" % GLAZED)
link_ice = set(); kerb = set(); bank = set()
for k in range(len(LINK)):
    p = LINK[k]; t = tan(K_B - K_A + k); nrm = np.array([-t[1], t[0]])
    for f_ in (0, 0.5):
        q0 = p + t * f_ * STEP
        for o in np.arange(-12, 12.01, 0.5):
            cell = wcell(q0 + nrm * o)
            if abs(o) <= 7.0: link_ice.add(cell)
            elif abs(o) <= 8.0: kerb.add(cell)
            else: bank.add(cell)
on_B = set()
for k in range(len(CB)):                                   # every cell of the existing ribbon B (any level) near the loop
    if np.min(np.hypot(LOOP[:, 0] - CB[k][0], LOOP[:, 1] - CB[k][1])) > 30: continue
    i0, j0 = int(CB[k][0]) - X1, int(CB[k][1]) - Z1
    for i in range(i0 - 9, i0 + 10):
        for j in range(j0 - 9, j0 + 10):
            if TRK[i, j] and YT[i, j] == ICE_Y: on_B.add((i + X1, j + Z1))
kerb -= link_ice; kerb -= on_B; bank -= link_ice; bank -= kerb; bank -= on_B
filled = cleared = 0
for (wx, wz) in link_ice:
    x, _, z = L(wx, 0, wz)
    for y in range(-3, -14, -1):                           # embankment: dirt under the bed down to the first solid block (max y49)
        if B.solid(x, y, z): break
        B.put(x, y, z, "minecraft:dirt"); filled += 1
    B.put(x, -2, z, GLAZED); B.put(x, -1, z, "minecraft:sea_lantern"); B.put(x, 0, z, "minecraft:packed_ice")
    for y in range(1, 12):                                 # head room (tree parts, B's old kerb / barriers where the ribbons merge)
        if B.get(x, y, z) is not None: B.put(x, y, z, None); cleared += 1
for (wx, wz) in kerb:
    x, _, z = L(wx, 0, wz)
    for y in range(-6, 0):
        if not B.solid(x, y, z): B.put(x, y, z, "minecraft:dirt")
    B.put(x, 0, z, "minecraft:smooth_stone"); B.put(x, 1, z, "minecraft:gray_concrete")
    B.put(x, 2, z, "minecraft:barrier"); B.put(x, 3, z, "minecraft:barrier")
    for y in range(4, 10):
        if B.get(x, y, z) is not None: B.put(x, y, z, None)
for (wx, wz) in bank:                                       # banks: grass up to ice level where the ground is lower, plants cleared
    x, _, z = L(wx, 0, wz)
    top = max([y for y in range(-14, 1) if B.solid(x, y, z)] or [-15])
    if top < 0:
        for y in range(max(-14, top + 1), 0): B.put(x, y, z, "minecraft:dirt")
        B.put(x, 0, z, "minecraft:grass_block")
    for y in range(1, 4):
        if B.get(x, y, z) is not None and not B.solid(x, y, z): B.put(x, y, z, None)
log("link: %d ice cells, %d kerb cells, %d bank cells (embankment %d, cleared %d)" % (len(link_ice), len(kerb), len(bank), filled, cleared))

# track mask (world cells) of the whole loop at ice level: B cells + link
TRK2 = TRK.copy(); YT2 = YT.copy()
for (wx, wz) in link_ice: TRK2[wx - X1, wz - Z1] = True; YT2[wx - X1, wz - Z1] = ICE_Y
for (wx, wz) in kerb: TRK2[wx - X1, wz - Z1] = False; YT2[wx - X1, wz - Z1] = -1

HEDGE = "minecraft:spruce_leaves[distance=7,persistent=true,waterlogged=false]"
def wall(wx, wz, wy_ice, h=3, mat=HEDGE, force=False):
    for y in range(wy_ice + 1, wy_ice + 1 + h):
        x, yy, z = L(wx, y, wz)
        if force or not B.solid(x, yy, z): B.put(x, yy, z, mat)

# ---------------------------------------------------------------- hedges on side branches of the B part (ice next to the track, not on it)
on = np.zeros_like(TRK2)
for k in range(NL):
    t = tan(k); nrm = np.array([-t[1], t[0]])
    for f_ in (0, 0.25, 0.5, 0.75):
        q = LOOP[k] * (1 - f_) + LOOP[(k + 1) % NL] * f_
        for o in np.arange(-10, 10.01, 0.5):
            p = q + nrm * o; i, j = int(math.floor(p[0])) - X1, int(math.floor(p[1])) - Z1
            for a, b in ((i, j), (i + 1, j), (i, j + 1), (i + 1, j + 1)):
                if TRK2[a, b] and YT2[a, b] == ICE_Y: on[a, b] = True
hedged = kerbed = 0
ii, jj = np.nonzero(on)
for i, j in zip(ii, jj):
    for di, dj in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        a, b = i + di, j + dj
        if on[a, b] or YT2[a, b] < 0: continue
        if ICE_Y - 1 <= YT2[a, b] <= ICE_Y + 1:                          # a side branch at track level: 3-high hedge
            wall(a + X1, b + Z1, ICE_Y, 3); hedged += 1
        elif ICE_Y - 8 <= YT2[a, b] < ICE_Y - 1:                        # lower ice beside the track: 1-high kerb
            wall(a + X1, b + Z1, ICE_Y, 1); kerbed += 1
log("hedged %d branch cells, kerbed %d edge cells" % (hedged, kerbed))

def close_B(k, depth=2, h=3):
    """Hedge across ribbon B at sample k (old track that is not raced any more), never on the loop's own ice."""
    t = tanB(k); nrm = np.array([-t[1], t[0]]); n = 0
    for o in np.arange(-10, 10.01, 0.5):
        for w in range(depth):
            q = CB[k] + nrm * o + t * w
            cell = wcell(q); i, j = cell[0] - X1, cell[1] - Z1
            if not (TRK[i, j] and YT[i, j] == ICE_Y) or on[i, j]: continue
            wall(cell[0], cell[1], ICE_Y, h, force=True); n += 1
    return n
# the old track east of the merge and B's last 30 blocks past the link's departure
nh = 0
for k in (K_A - 12, K_A - 13): nh += close_B(k)
for k in (K_B + 10, K_B + 11, len(CB) - 2): nh += close_B(k)
log("closed the old track at both ends of the loop: %d hedge cells" % nh)

# ---------------------------------------------------------------- start grid on the straight after the merge (heading west) + lap line
G0, G1 = 12, 26                                    # loop samples 12..26 (24..52 blocks past the merge)
gx = [LOOP[k][0] for k in range(G0, G1)]; gz = [LOOP[k][1] for k in range(G0, G1)]
zc = float(np.mean(gz)); x_a, x_b = int(math.floor(min(gx))), int(math.floor(max(gx)))
box = [x_a - O[0], 1, int(zc - 5) - O[2], x_b - O[0], 1, int(zc + 4) - O[2]]
paved = 0
for wx in range(x_a - 1, x_b + 2):
    for wz in range(int(zc - 6), int(zc + 6)):
        x, y, z = L(wx, ICE_Y, wz)
        nm = B.get(x, y, z)
        if nm is None or "packed_ice" not in nm: B.put(x, y, z, "minecraft:packed_ice"); paved += 1
        for yy in range(y + 1, y + 4): B.put(x, yy, z, None)
yaw_start = math.degrees(math.atan2(-tan((G0 + G1) // 2)[0], tan((G0 + G1) // 2)[1]))
barrier_x = x_a - 3                                 # travel is -x: the glass line in front of the grid
barrier = [[barrier_x - O[0], 1, wz - O[2], barrier_x - O[0], 3, wz - O[2]] for wz in range(int(zc - 9), int(zc + 9))]
# lap line: ~6 blocks past the glass line in front of the grid, on the loop
kl = min(range(G1, G1 + 30), key=lambda k: abs(LOOP[k][0] - (barrier_x - 6)))
tf = tan(kl); nf = np.array([-tf[1], tf[0]]); half = WID[kl] / 2 + 1.5
for sgn in (1, -1):                                 # chequered arch
    p = LOOP[kl] + nf * half * sgn
    for y in range(ICE_Y + 1, ICE_Y + 10):
        x, yy, z = L(int(round(p[0])), y, int(round(p[1])))
        B.put(x, yy, z, "minecraft:black_concrete" if (y // 2) % 2 else "minecraft:white_concrete")
for o in np.arange(-half, half + 0.01, 0.5):
    p = LOOP[kl] + nf * o
    for y in (ICE_Y + 8, ICE_Y + 9):
        x, yy, z = L(int(round(p[0])), y, int(round(p[1])))
        B.put(x, yy, z, "minecraft:black_concrete" if (int(o + 50) + y) % 2 else "minecraft:white_concrete")
lap = {"at": [round(LOOP[kl][0] - O[0], 2), round(LOOP[kl][1] - O[2], 2)], "dir": [round(tf[0], 4), round(tf[1], 4)],
       "width": round(WID[kl] + 4, 1), "depth": 2.0, "y": [0, 6]}
log("start grid world x %d..%d z %.1f (paved %d), yaw %.0f, lap line at loop sample %d (s %.0f)" % (x_a, x_b, zc, paved, yaw_start, kl, kl * STEP))

# ---------------------------------------------------------------- checkpoints every ~110 blocks (from the lap line round the loop)
def lk(i): return (kl + i) % NL
cps = []; order = 0
CP_EVERY = int(110 / STEP)
for i in range(CP_EVERY, NL - int(40 / STEP), CP_EVERY):
    k = lk(i); t = tan(k); order += 1
    spn = LOOP[(k + 2) % NL]
    cps.append({"order": order, "name": "checkpoint %d" % order, "gates": [{
        "gate": {"at": [round(LOOP[k][0] - O[0], 2), round(LOOP[k][1] - O[2], 2)], "dir": [round(t[0], 4), round(t[1], 4)],
                 "width": round(WID[k] + 6, 1), "depth": 2.0, "y": [0, 6]},
        "spawn": [int(math.floor(spn[0])) - O[0], 1, int(math.floor(spn[1])) - O[2], round(math.degrees(math.atan2(-t[0], t[1])))],
        "name": "checkpoint %d" % order}]})
log("checkpoints %d per lap" % len(cps))

# ---------------------------------------------------------------- chevrons every ~40 blocks at ice height, TURN before bends
WITH_ARROWS = False                                        # owner playtest: the loop is obvious, no direction arrows
arrows = []
for i in ([] if not WITH_ARROWS else range(int(14 / STEP), NL - 4, int(40 / STEP))):
    k = lk(i); t = tan(k); ahead = tan((k + int(36 / STEP)) % NL)
    turn = math.degrees(math.acos(max(-1, min(1, float(np.dot(t, ahead))))))
    st = "turn" if turn > 35 else "plain"
    arrows.append({"at": [round(LOOP[k][0] - O[0], 2), round(LOOP[k][1] - O[2], 2)], "dir": [round(t[0], 4), round(t[1], 4)],
                   "y": 1.03, "size": 5.5 if st == "turn" else 5.0, "style": st, **({"label": "TURN"} if st == "turn" else {})})
log("arrows %d (%d turn)" % (len(arrows), sum(a["style"] == "turn" for a in arrows)))

# ---------------------------------------------------------------- write
os.makedirs(OUT, exist_ok=True)
P = B.pts(); mn = P[:, :3].min(0); mx = P[:, :3].max(0)
assert np.abs(P[:, 0]).max() <= 290, "blocks outside the slot"
mca2tg.write_mcmi(os.path.join(OUT, "blocks.mcmi.gz"), P, B.names)
xs = LOOP[:, 0] - O[0]; zs = LOOP[:, 1] - O[2]
pb = [max(-288, int(xs.min() - 60)), -30, int(zs.min() - 60), min(288, int(xs.max() + 60)), 120, int(zs.max() + 60)]
route = [[round(LOOP[k][0] - O[0], 1), round(LOOP[k][1] - O[2], 1)] for k in range(0, NL, 2)]
length = NL * STEP
Y = ["# Hylur boat race, LOOP (generated by game-plugins/Race/tools/hylur/build_boat.py from the Tarmac.zip world).",
     "# Map data is the builder's work (QuanticsBuild): private use only. The ~330-block ice link is our own addition in the builder's style.",
     "id: hylur_boat", 'name: "Hylur Ice Run"', "type: boat", 'credit: "QuanticsBuild"',
     'source: %s' % yl("Hylur the fantasy forest (Tarmac.zip): the south loop of the long packed-ice ribbon (y62 level) closed with a new ice link, 2 laps; world x %d..%d z %d..%d, origin %s" % (info["world_box"][0], info["world_box"][3], info["world_box"][2], info["world_box"][5], list(O))),
     'licence: "private use only (author: \'we allow people to use it in private, not in public\')"',
     "blocks: blocks.mcmi.gz", "rotation: true", "laps: 2", "boat-collision: false", "round-seconds: 240",
     "void-y: -30", "play-bounds: %s" % yl(pb),
     "overview: %s" % yl([round(LOOP[G0][0] - O[0], 1), 16, round(zc - O[2], 1), round(yaw_start), 35]),
     "start:", "  strip: %s" % yl([box[0], box[1], box[2], box[3], box[1] + 1, box[5]]), "  yaw: %d" % round(yaw_start),
     "  spawn-step: 1.5", "  barrier-block: minecraft:glass", "  barrier: %s" % yl(barrier),
     "boats:", "  box: %s" % yl(box), "  step: 2.5", "  yaw: %d" % round(yaw_start),
     "course:", "  mandatory: true", '  missed-title: "MISSED CHECKPOINT"', "  lap-line: %s" % yl(lap),
     "lane-guard:", "  blocks: [packed_ice, ice]", "  seconds: 1.5", "  boatless-seconds: 2.0",
     "checkpoints:"] + ["  - %s" % yl(cp) for cp in cps] + (["arrows:"] + ["  - %s" % yl(a) for a in arrows] if arrows else []) + [
     "routes:", "  - %s" % yl({"name": "loop", "pts": route}),
     "notes:", '  route: "%.0f blocks per lap (B %.0f + new link %.0f), 2 laps, %d checkpoints per lap, no arrows"' % (length, (K_B - K_A) * STEP, len(LINK) * STEP, len(cps))]
open(os.path.join(OUT, "map.yml"), "w", encoding="utf-8").write("\n".join(Y) + "\n")
os.makedirs(os.path.join(HERE, "out"), exist_ok=True)
json.dump({"origin": O, "loop": True, "length": length, "centre_world": np.vstack([LOOP, LOOP[:1]]).round(1).tolist(),
           "link_world": LINK.round(1).tolist(), "blocks": int(len(P)), "local_min": mn.tolist(), "local_max": mx.tolist(),
           "hedged": hedged, "kerbed": kerbed, "paved": paved, "checkpoints": len(cps), "arrows": len(arrows), "lap_k": kl},
          open(os.path.join(HERE, "out", "hylur_boat_build.json"), "w"))
log("wrote %s: %d blocks, local %s..%s, lap %.0f blocks" % (OUT, len(P), mn.tolist(), mx.tolist(), length))
