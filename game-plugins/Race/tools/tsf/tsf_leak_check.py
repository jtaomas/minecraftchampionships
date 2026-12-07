"""TSF leak check (owner 2026-12-06: "if you leave the map you can just fly to the finish line").

Works on the generated map (plugins/McmRace/.../tsf_tunnelN: blocks.mcmi.gz + map.yml), local coordinates, GO state (start barrier
and drop floor open). Cells are 1x1x1; a cell is open if it holds nothing a player collides with (air, plants, torches, carpet ...).
  outside = open cells connected to the frame round the map's bounding box (the void round the shell), not higher than the start. The frame below local z = 0
            (where the tunnel box starts, behind the start room) is out of bounds, not void, so it is not a seed.
  inside  = open cells reachable from the start strip without going higher than the start (strip top + CAP_UP): no rockets, so a
            glider can never climb above where it started.
  leak    = an inside cell next to an outside cell (a way out of the shell). Water / lava count as walls for flying (touching water
            after gliding is a LANDED respawn); a second pass lists the extra leaks that exist only through water.
Prints the leaks (clustered), the inside bounding box (-> play-bounds, + MARGIN), whether every gate spawn and the lap line are inside.

  python -E tsf_leak_check.py <N> [map_dir] [--json out.json] [--plug] [--cap-up K]
"""
import sys, os, re, json, time
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
sys.path.insert(0, os.path.join(ROOT, "_candidates", "tools"))
import numpy as np, mca2tg

N = int(sys.argv[1])
D = sys.argv[2] if len(sys.argv) > 2 and not sys.argv[2].startswith("--") else os.path.join(ROOT, "plugins", "McmRace", "imported", "tsf_tunnel%d" % N)
JOUT = sys.argv[sys.argv.index("--json") + 1] if "--json" in sys.argv else None
CAP_UP = 2; MARGIN = 3
# --cap-up K: let the flood climb K blocks above the strip top (default 2: no rockets, a glider never climbs above where it
# started). A large K (e.g. 60) floods the start cave up to its ceiling: proves the cave is closed above the start too.
if "--cap-up" in sys.argv: CAP_UP = int(sys.argv[sys.argv.index("--cap-up") + 1])
OPEN_RE = re.compile(r"air$|^light$|short_grass|^grass$|tall_grass|fern|flower|allium|orchid|bluet|tulip|daisy|poppy|dandelion|"
                     r"cornflower|rose|peony|lilac|vine|torch|carpet|lily_pad|sapling|bush|button|sign|banner|rail|kelp|seagrass|"
                     r"cobweb|tripwire|string|lichen|roots|sprouts|petals|bubble|structure_void|redstone_wire|lever|pressure_plate|"
                     r"^snow$|moss_carpet|glow_lichen|hanging_roots|spore|dead_bush|nether_portal")
WET_RE = re.compile(r"^water$|^lava$")
T0 = time.time()
def log(*a): print("[%5.1fs]" % (time.time() - T0), *a, flush=True)

pts, names = mca2tg.read_mcmi(os.path.join(D, "blocks.mcmi.gz"))
short = [n.split("[")[0].split(":")[-1] for n in names]
openl = np.array([bool(OPEN_RE.search(s)) for s in short]); wetl = np.array([bool(WET_RE.search(s)) for s in short])
Y = open(os.path.join(D, "map.yml"), encoding="utf-8").read().splitlines()
def yget(key):
    l = [l for l in Y if l.strip().startswith(key + ":")]
    return json.loads(l[0].split(":", 1)[1].split("#")[0]) if l else None
strip = yget("strip"); dfl = yget("drop-floor") or []; bar = yget("barrier") or []; lap = yget("lap-line")
cps = [json.loads(l.strip()[2:]) for l in Y if l.strip().startswith("- {\"order\"")]
mn = pts[:, :3].min(0) - 2; mx = pts[:, :3].max(0) + 2
SH = tuple((mx - mn + 1).tolist())
SOL = np.zeros(SH, bool); WET = np.zeros(SH, bool)
q = pts[:, :3] - mn
k = ~openl[pts[:, 3]]; SOL[q[k, 0], q[k, 1], q[k, 2]] = True
w = wetl[pts[:, 3]]; WET[q[w, 0], q[w, 1], q[w, 2]] = True
for b in dfl + bar:
    SOL[b[0] - mn[0]:b[3] - mn[0] + 1, b[1] - mn[1]:b[4] - mn[1] + 1, b[2] - mn[2]:b[5] - mn[2] + 1] = False
ZB = -1 - mn[2]                 # grid z index of local z = -1: the out-of-bounds layer behind the tunnel box
log("map", D, "blocks", len(pts), "grid", SH, "local min", mn.tolist())


def flood(passable, seeds, cap_y=None):
    """BFS through passable cells (6-neighbour); cells above grid y index cap_y are walls. O(n) dedupe per wave (no sort)."""
    sh = passable.shape; V = np.zeros(sh, bool); pf = passable.ravel(); vf = V.ravel()
    if cap_y is not None: pf = pf.copy(); pf.reshape(sh)[:, cap_y + 1:, :] = False
    fr = seeds[pf[seeds]]; vf[fr] = True; st = (sh[1] * sh[2], sh[2], 1)
    stamp = np.zeros(pf.size, np.int32)
    while len(fr):
        cs = np.unravel_index(fr, sh); nb = []
        for ax in range(3):
            c = cs[ax]
            for d in (1, -1):
                nb.append(fr[(c + d >= 0) & (c + d < sh[ax])] + d * st[ax])
        nb = np.concatenate(nb); nb = nb[pf[nb] & ~vf[nb]]
        if not len(nb): break
        ar = np.arange(1, len(nb) + 1, dtype=np.int32); stamp[nb] = ar; nb = nb[stamp[nb] == ar]
        vf[nb] = True; fr = nb
    return V


def escape_path(P, OUT, seed, cap_y):
    """shortest open path from the start to the outside (capped): where the shell leaks"""
    sh = P.shape; Dd = np.full(sh, -1, np.int32); df = Dd.ravel(); pf = P.ravel().copy(); pf.reshape(sh)[:, cap_y + 1:, :] = False
    of = OUT.ravel(); st = (sh[1] * sh[2], sh[2], 1); fr = np.array([seed]); df[seed] = 0; n = 0; hit = None
    stamp = np.zeros(pf.size, np.int32)
    while len(fr):
        if of[fr].any(): hit = fr[np.argmax(of[fr])]; break
        n += 1; cs = np.unravel_index(fr, sh); nb = []
        for ax in range(3):
            c = cs[ax]
            for d in (1, -1): nb.append(fr[(c + d >= 0) & (c + d < sh[ax])] + d * st[ax])
        nb = np.concatenate(nb); nb = nb[pf[nb] & (df[nb] < 0)]
        if not len(nb): break
        ar = np.arange(1, len(nb) + 1, dtype=np.int32); stamp[nb] = ar; nb = nb[stamp[nb] == ar]; df[nb] = n; fr = nb
    if hit is None: return []
    c = np.array(np.unravel_index(hit, sh)); path = [c.copy()]
    while Dd[tuple(c)] > 0:
        for d in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
            q = c + d
            if (q >= 0).all() and (q < sh).all() and Dd[tuple(q)] == Dd[tuple(c)] - 1: c = q; break
        path.append(c.copy())
    return [(p + mn).tolist() for p in path[::-1]]


def frame_mask():
    m = np.zeros(SH, bool)
    m[0] = m[-1] = True; m[:, 0] = m[:, -1] = True; m[:, :, -1] = True
    if ZB >= 0: m[:, :, :ZB + 1] = False
    else: m[:, :, 0] = True
    return m


def frame_seeds(P):
    m = np.zeros(SH, bool)
    m[0] = m[-1] = True; m[:, 0] = m[:, -1] = True; m[:, :, -1] = True
    if ZB >= 0: m[:, :, :ZB + 1] = False; P[:, :, :ZB + 1] = False     # behind the box: out of bounds, not void
    else: m[:, :, 0] = True
    return np.flatnonzero(m & P)


def cube(A, grow):
    """3x3x3 erosion (grow=False) or dilation (grow=True), separable"""
    B = A.copy()
    for ax in range(3):
        sl = [slice(None)] * 3
        lo_ = list(sl); hi_ = list(sl); lo_[ax] = slice(0, -1); hi_[ax] = slice(1, None)
        C = B.copy()
        if grow: C[tuple(lo_)] |= B[tuple(hi_)]; C[tuple(hi_)] |= B[tuple(lo_)]
        else:
            C[tuple(lo_)] &= B[tuple(hi_)]; C[tuple(hi_)] &= B[tuple(lo_)]
        B = C
    return B


def run(wet_is_wall, strict=False):
    """strict: outside = every open cell joined to the frame (1-cell holes count). Else the outside is the void at least one cell
    away from walls (3x3x3-eroded flood, grown back by one): a hole then shows up as a small cluster of leak cells at its mouth."""
    P = ~SOL & (~WET if wet_is_wall else True)
    if ZB >= 0: P[:, :, :ZB + 1] = False          # behind the box: out of bounds, not void
    cy = strip[4] + CAP_UP - mn[1]
    seed = np.ravel_multi_index(((strip[0] + strip[3]) // 2 - mn[0], strip[1] - mn[1], (strip[2] + strip[5]) // 2 - mn[2]), SH)
    fm = frame_mask()
    if strict: OUT = flood(P, np.flatnonzero(fm & P), cap_y=cy)
    else:
        E = cube(P, False)
        OUT = cube(flood(E, np.flatnonzero(fm & E), cap_y=cy), True) & P
    if OUT.ravel()[seed]:
        log("START IS OUTSIDE - shortest way out (local x y z):")
        path = escape_path(P, fm, seed, cy)
        keep = [p for i, p in enumerate(path) if i % 10 == 0 or i > len(path) - 120 and i % 2 == 0]
        for p in keep: print("   ", p)
        return None, OUT, None
    INS = flood(P & ~OUT, np.array([seed]), cap_y=cy)
    L = np.zeros(SH, bool)
    for ax in range(3):
        for d in (1, -1):
            L |= INS & np.roll(OUT, d, axis=ax)
    return INS, OUT, L


def clusters(L):
    idx = np.argwhere(L); out = []
    if not len(idx): return out
    seen = set(); S = {tuple(p) for p in idx.tolist()}
    for p in map(tuple, idx.tolist()):
        if p in seen: continue
        st = [p]; seen.add(p); c = []
        while st:
            a = st.pop(); c.append(a)
            for dx in (-2, -1, 0, 1, 2):
                for dy in (-2, -1, 0, 1, 2):
                    for dz in (-2, -1, 0, 1, 2):
                        b = (a[0] + dx, a[1] + dy, a[2] + dz)
                        if b in S and b not in seen: seen.add(b); st.append(b)
        c = np.array(c) + mn; out.append((len(c), c.min(0).tolist(), c.max(0).tolist(), c.tolist()))
    return sorted(out, key=lambda t: t[1][2])


def plug(L_clusters_cells):
    """fill leak cells with the commonest solid block around them (closes a pin hole from outside)"""
    global pts
    have = {tuple(p[:3]): p[3] for p in pts.tolist()}; add = []
    for c in L_clusters_cells:
        for cell in c:
            x, y, z = cell
            cnt = {}
            for dx in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    for dz in (-1, 0, 1):
                        b = have.get((x + dx, y + dy, z + dz))
                        if b is not None and not openl[b] and not wetl[b]: cnt[b] = cnt.get(b, 0) + 1
            b = max(cnt, key=cnt.get) if cnt else names.index("minecraft:stone") if "minecraft:stone" in names else 0
            add.append([x, y, z, b]); SOL[x - mn[0], y - mn[1], z - mn[2]] = True
    pts = np.concatenate([pts, np.array(add, np.int32)]) if add else pts
    return add


PLUG = "--plug" in sys.argv; PLUG_MAX = 400; plugs = []
for it in range(12):
    INS, OUT, L = run(True)
    if INS is None: break
    cl = clusters(L)
    print("FLIGHT LEAKS (inside next to outside, water = wall):", len(cl))
    for c in cl: print("  %4d cells  local %s .. %s" % c[:3])
    small = [c for c in cl if c[0] <= PLUG_MAX]
    if not PLUG or not small: break
    add = plug([c[3] for c in small]); plugs += add
    log("plugged", len(add), "cells:", [a[:3] for a in add])
if PLUG and plugs:
    mca2tg.write_mcmi(os.path.join(D, "blocks.mcmi.gz"), pts, names)
    log("wrote", os.path.join(D, "blocks.mcmi.gz"), "with", len(plugs), "plug blocks")
INSs, OUTs, Ls = run(True, strict=True)
print("STRICT (1-cell holes count) result:", "start is OUTSIDE" if INSs is None else "%d leak clusters" % len(clusters(Ls)))
if INSs is not None:
    for c in clusters(Ls): print("  strict %4d cells  local %s .. %s" % c[:3])

if INSs is not None: INS = INSs          # bounds from the strict inside when the shell is tight
if INS is None: print("FAIL: the start is joined to the outside"); sys.exit(2)
ii = np.argwhere(INS) + mn
lo = ii.min(0); hi = ii.max(0)
log("inside cells", len(ii), "bbox", lo.tolist(), hi.tolist())
INSw, OUTw, Lw = run(False)
clw = clusters(Lw & ~L) if INSw is not None else [("start outside through water",)]
print("extra leaks only through water/lava:", len(clw))
for c in clw: print("  %4d cells  local %s .. %s" % c[:3] if len(c) > 1 else c)
pb = [int(lo[0]) - MARGIN, int(lo[1]) - MARGIN, int(max(lo[2], 0)), int(hi[0]) + MARGIN, int(hi[1]) + MARGIN, int(hi[2]) + MARGIN]
print("suggested play-bounds:", pb, " void-y:", int(lo[1]) - 2)
def ins(x, y, z):
    i = np.array([x, y, z]) - mn
    return bool((i >= 0).all() and (i < SH).all() and INS[tuple(i)])
bad = [c["name"] for c in cps if not ins(c["gates"][0]["spawn"][0], c["gates"][0]["spawn"][1] + 1, c["gates"][0]["spawn"][2])]
print("gate spawns not in the reachable cave:", bad or "none")
if lap:
    lx0 = int(lap["at"][0] - lap["width"] / 2); lx1 = int(lap["at"][0] + lap["width"] / 2); lz = int(lap["at"][1])
    hit = sum(1 for x in range(lx0, lx1 + 1) for y in range(int(lap["y"][0]), int(lap["y"][1]) + 1) if ins(x, y, lz))
    print("lap line z %d: %d reachable cells in its window" % (lz, hit))
    beyond = ii[ii[:, 2] > lz + 2]
    print("reachable cells beyond the lap line:", len(beyond), (beyond.min(0).tolist(), beyond.max(0).tolist()) if len(beyond) else "")
if JOUT:
    np.savez_compressed(os.path.splitext(JOUT)[0] + "_inside.npz", top=INS.any(axis=1), mn=mn)   # x-z map of the reachable cave
    json.dump(dict(leaks=[c[:3] for c in cl], water_leaks=[c[:3] for c in clw], plugs=plugs, inside_bbox=[lo.tolist(), hi.tolist()], play_bounds=pb, void_y=int(lo[1]) - 2,
                   spawns_outside=bad), open(JOUT, "w"), indent=1)
