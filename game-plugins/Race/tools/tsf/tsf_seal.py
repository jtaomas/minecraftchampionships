"""TSF tunnels 1-4: plug the openings that lead the wrong way / into dead space (owner 2026-12-07: "On all the TSF maps, can we close
up the direction that you're not supposed to go in. When you start, it's kind of confusing where you're supposed to go, because the
side you're not supposed to go is also open as well. Plug that up, plug the holes in all the maps.").

Found with a start -> finish distance map over the reachable cave (cells whose detour start->cell->finish is far longer than the
route, grouped; see the report): the wrong-way openings are
  tunnels 2 / 3: the original launch tube behind the start (local z 3..5, a round quartz / iron / terracotta tube ~17 x 22) that
                 leads back from the start cave into the old lobby rooms (z -50..2) - straight behind the racers after the hatch;
  tunnels 1 / 4: the start cave is closed behind the hatch already; the holes are two 9 x 9 connector shafts of the original world:
                 one going up from the cave ceiling (~85 blocks, open to the sky at the top) and one pit going down from the
                 floor (~90 blocks to a dead end);
  tunnel 2:      a 10 x 14 connector shaft going up ~160 blocks from the earth caves near the finish (z 1307..1320).
Alternative routes (the TSF caves split and join again), big caverns and small alcoves are left alone.

Each seal is found from a seed cell deep in the opening: the 2D open area round the seed is followed plane by plane towards the cave
(axis / dir) until it widens into the cave; the last plane before that is the mouth. The mouth plane and the one behind it are
filled (2 layers, flush with the cave wall). Blocks: each cell copies the nearest full, opaque wall block of the ring round the hole
in its own plane ("voronoi": a natural rock mix for the shafts) or the ring's commonest block ("majority": a clean disc for the
round tube). No barrier blocks.

Every changed cell's previous block is kept in tsf_t<N>_seal_undo.json; a re-run puts those back first. After tsf_rebuild_full.py
(fresh blocks) delete the undo file first.
Check afterwards: tsf_leak_check.py N, tsf_check_spawns.py, tsf_seal.py N --check (route still open start -> finish, nothing
reachable behind a seal), tsf_render_seal.py N.

  python -E tsf_seal.py <N> [--write] [--check]
Map by Noxcrew (Terra Swoop Force 1.1.5); see the licence note in map.yml.
"""
import sys, os, re, json
from collections import Counter, deque
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
sys.path.insert(0, os.path.join(ROOT, "_candidates", "tools"))
import numpy as np, mca2tg

N = int(sys.argv[1]); WRITE = "--write" in sys.argv; CHECK = "--check" in sys.argv
COPIES = [os.path.join(ROOT, "plugins", "McmRace", d, "tsf_tunnel%d" % N) for d in ("imported", "_staged")]
UNDO = os.path.join(HERE, "tsf_t%d_seal_undo.json" % N)
# seed = an open cell deep inside the opening, axis 0/1/2 = x/y/z, dir = the way to the cave (+1 / -1); mouth = last plane to fill
# (tunnels 2 / 3: z 5, the end of the narrow tube - z 6 / 7 are the tube's last ring, next to the hatch silo, left as they are)
SEALS = {
    1: [dict(name="up-shaft (cave ceiling, z 557..565)", seed=(34, 180, 561), axis=1, dir=-1, mode="voronoi"),
        dict(name="pit (cave floor, z 716..724)", seed=(32, 20, 720), axis=1, dir=1, mode="voronoi")],
    2: [dict(name="launch tube behind the start (z 3..5)", seed=(28, 217, 4), axis=2, dir=1, mode="majority", mouth=5),
        dict(name="up-shaft (earth caves, z 1307..1320)", seed=(37, 150, 1313), axis=1, dir=-1, mode="voronoi")],
    3: [dict(name="launch tube behind the start (z 3..5)", seed=(30, 215, 4), axis=2, dir=1, mode="majority", mouth=5)],
    4: [dict(name="up-shaft (cave ceiling, z 556..564)", seed=(42, 150, 560), axis=1, dir=-1, mode="voronoi"),
        dict(name="pit (cave floor, z 715..723)", seed=(40, 10, 719), axis=1, dir=1, mode="voronoi")],
}
R = 30                                       # in-plane search radius round the seed
OPEN_RE = re.compile(r"air$|^light$|short_grass|^grass$|tall_grass|fern|flower|allium|orchid|bluet|tulip|daisy|poppy|dandelion|"
                     r"cornflower|rose|peony|lilac|vine|torch|carpet|lily_pad|sapling|bush|button|sign|banner|rail|kelp|seagrass|"
                     r"cobweb|tripwire|string|lichen|roots|sprouts|petals|bubble|structure_void|redstone_wire|lever|pressure_plate|"
                     r"^snow$|moss_carpet|glow_lichen|hanging_roots|spore|dead_bush|nether_portal|^water$|^lava$")
NOT_WALL = re.compile(mca2tg.NOT_OPAQUE.pattern + r"|sea_lantern|glowstone|shroomlight|lamp|piston|command|structure|jigsaw|"
                      r"spawner|observer|dispenser|dropper|note_block|tnt|slime|honey|magma|target|daylight|furnace|crafting")
def short(n): return n.split("[")[0].split(":")[-1]


def apply(pts, names, mods):
    """mods: {(x, y, z): block name or None (air)} -> new pts / names (same as tsf_hatch_start.py)"""
    if not mods: return pts, names
    key = lambda a: (a[:, 0].astype(np.int64) + 4096) * 2 ** 26 + (a[:, 1].astype(np.int64) + 512) * 2 ** 13 + (a[:, 2].astype(np.int64) + 4096)
    mk = key(np.array([list(p) for p in mods], np.int64))
    keep = ~np.isin(key(pts), mk)
    names = list(names); idx = {n: i for i, n in enumerate(names)}
    add = []
    for (x, y, z), n in mods.items():
        if n is None: continue
        if n not in idx: idx[n] = len(names); names.append(n)
        add.append((x, y, z, idx[n]))
    out = np.concatenate([pts[keep], np.array(add, np.int32).reshape(-1, 4)]) if add else pts[keep]
    return out.astype(np.int32), names


def load():
    pts, names = mca2tg.read_mcmi(os.path.join(COPIES[0], "blocks.mcmi.gz"))
    if os.path.exists(UNDO):
        u = json.load(open(UNDO)); pts, names = apply(pts, names, {tuple(c[:3]): c[3] for c in u["cells"]})
        print("undo: %d cells of the last run put back" % len(u["cells"]))
    return pts, names


def block_map(pts, names, lo, hi):
    k = np.all((pts[:, :3] >= lo) & (pts[:, :3] <= hi), axis=1)
    return {(x, y, z): names[p] for x, y, z, p in pts[k].tolist()}


def is_open(B, c):
    n = B.get(c); return n is None or bool(OPEN_RE.search(short(n)))


def plane_comp(B, axis, a, seeds, centre):
    """open cells of plane axis=a connected (4-neighbour, in plane) to seeds, within R of centre; returns (cells, touched_edge)"""
    u, v = [i for i in range(3) if i != axis]
    def cell(pu, pv):
        c = [0, 0, 0]; c[axis] = a; c[u] = pu; c[v] = pv; return tuple(c)
    st = deque((s[u], s[v]) for s in seeds if is_open(B, cell(s[u], s[v])))
    seen = set(st); edge = False
    while st:
        pu, pv = st.popleft()
        for du, dv in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            q = (pu + du, pv + dv)
            if q in seen: continue
            if abs(q[0] - centre[u]) > R or abs(q[1] - centre[v]) > R: edge = True; continue
            if not is_open(B, cell(*q)): continue
            seen.add(q); st.append(q)
    return [cell(*q) for q in seen], edge


def find_mouth(B, s):
    ax, d, seed = s["axis"], s["dir"], s["seed"]
    comp, edge = plane_comp(B, ax, seed[ax], [seed], seed)
    assert comp and not edge, "%s: seed %s not in a closed opening" % (s["name"], seed)
    area0 = len(comp); planes = [(seed[ax], comp)]; a = seed[ax]
    while True:
        a += d
        nxt, edge = plane_comp(B, ax, a, [tuple(a if i == ax else c[i] for i in range(3)) for c in planes[-1][1]], seed)
        if edge or len(nxt) > 1.5 * area0 + 10 or not nxt or ("mouth" in s and (a - s["mouth"]) * d > 0): break
        planes.append((a, nxt))
        assert abs(a - seed[ax]) < 300
    print("  %s: opening %d cells at %s=%d, mouth at %s=%d (%d cells), cave side %s=%d has %s cells"
          % (s["name"], area0, "xyz"[ax], seed[ax], "xyz"[ax], planes[-1][0], len(planes[-1][1]), "xyz"[ax], a,
             "%d+" % len(nxt) if edge else len(nxt)))
    return planes[-2:]                                   # the mouth plane and the one behind it


def fill(B, ax, cells, mode):
    """block for every cell: nearest full opaque wall block of the in-plane ring round the hole (voronoi) or its commonest (majority)"""
    u, v = [i for i in range(3) if i != ax]
    hole = set(cells); ring = {}
    for c in cells:
        for du in (-2, -1, 0, 1, 2):
            for dv in (-2, -1, 0, 1, 2):
                q = list(c); q[u] += du; q[v] += dv; q = tuple(q)
                if q in hole: continue
                n = B.get(q)
                if n and not is_open(B, q) and not NOT_WALL.search(short(n)): ring[q] = n
    if not ring:                                         # fall back: the full blocks of the planes either side
        for c in cells:
            for dd in (-1, 1):
                q = list(c); q[ax] += dd; n = B.get(tuple(q))
                if n and not NOT_WALL.search(short(n)) and not is_open(B, tuple(q)): ring[tuple(q)] = n
    assert ring, "no wall blocks round the hole"
    if mode == "majority":
        top = Counter(ring.values()).most_common(1)[0][0]
        return {c: top for c in cells}, Counter(ring.values())
    # multi-source BFS in plane from the ring cells into the hole
    out = {}; st = deque()
    for q, n in sorted(ring.items()):
        st.append((q, n))
    seen = set(ring)
    while st:
        q, n = st.popleft()
        for du, dv in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            r = list(q); r[u] += du; r[v] += dv; r = tuple(r)
            if r in hole and r not in seen: seen.add(r); out[r] = n; st.append((r, n))
    for c in cells:
        if c not in out: out[c] = Counter(ring.values()).most_common(1)[0][0]
    return out, Counter(ring.values())


def check(pts, names, seals_done):
    """route still open: flood from the start strip (GO state) reaches the lap line; nothing reachable on the far side of a seal"""
    Y = open(os.path.join(COPIES[0], "map.yml"), encoding="utf-8").read().splitlines()
    def yget(key):
        l = [l for l in Y if l.strip().startswith(key + ":")]
        return json.loads(l[0].split(":", 1)[1].split("#")[0]) if l else None
    strip = yget("strip"); dfl = yget("drop-floor") or []; bar = yget("barrier") or []; lap = yget("lap-line"); pb = yget("play-bounds")
    cps = [json.loads(l.strip()[2:]) for l in Y if l.strip().startswith("- {\"order\"")]
    secs = [json.loads(l.strip()[2:]) for l in Y if l.strip().startswith("- {\"name\"")]
    op = np.array([bool(OPEN_RE.search(short(n))) and short(n) not in ("water", "lava") for n in names])
    mn = pts[:, :3].min(0) - 2; mx = pts[:, :3].max(0) + 2; SH = tuple((mx - mn + 1).tolist())
    P = np.ones(SH, bool); q = pts[:, :3] - mn; k = ~op[pts[:, 3]]; P[q[k, 0], q[k, 1], q[k, 2]] = False
    for b in dfl + bar: P[b[0] - mn[0]:b[3] - mn[0] + 1, b[1] - mn[1]:b[4] - mn[1] + 1, b[2] - mn[2]:b[5] - mn[2] + 1] = True
    P[:, pb[4] + 1 - mn[1]:, :] = False                 # flood the whole cave up to the play-bounds top (more than any glider climbs)
    sh = SH; st = (sh[1] * sh[2], sh[2], 1); pf = P.ravel()
    D = np.full(pf.size, -1, np.int32)
    s0 = np.ravel_multi_index(((strip[0] + strip[3]) // 2 - mn[0], strip[1] - mn[1], (strip[2] + strip[5]) // 2 - mn[2]), sh)
    fr = np.array([s0]); D[s0] = 0; n = 0
    while len(fr):
        n += 1; cs = np.unravel_index(fr, sh); nb = []
        for ax in range(3):
            c = cs[ax]
            for d in (1, -1): nb.append(fr[(c + d >= 0) & (c + d < sh[ax])] + d * st[ax])
        nb = np.unique(np.concatenate(nb)); nb = nb[pf[nb] & (D[nb] < 0)]; D[nb] = n; fr = nb
    D = D.reshape(sh)
    def dist(x, y, z):
        i = np.array([x, y, z]) - mn
        return int(D[tuple(i)]) if (i >= 0).all() and (i < sh).all() else -1
    lz = int(lap["at"][1]); lx0 = int(lap["at"][0] - lap["width"] / 2); lx1 = int(lap["at"][0] + lap["width"] / 2)
    lapd = [dist(x, y, lz) for x in range(lx0, lx1 + 1) for y in range(int(lap["y"][0]), int(lap["y"][1]) + 1)]
    lapd = [d for d in lapd if d >= 0]
    ok = bool(lapd)
    print("ROUTE: start -> finish line %s (shortest %s cells through open cave, %d finish-window cells reachable)"
          % ("OPEN" if ok else "BLOCKED", min(lapd) if lapd else "-", len(lapd)))
    bad = []
    for c in cps:
        g = c["gates"][0]; gz = int(g["gate"]["at"][1]); gx = g["gate"]["at"][0]; w = g["gate"]["width"]
        hit = [dist(x, y, gz) for x in range(int(gx - w / 2), int(gx + w / 2) + 1) for y in range(int(g["gate"]["y"][0]), int(g["gate"]["y"][1]) + 1)]
        if not any(h >= 0 for h in hit): bad.append(c["name"])
    print("gates with no reachable cell in their window:", bad or "none")
    for s in secs:
        if "spawn" in s:
            sp = s["spawn"]; d = dist(int(sp[0] // 1), int(sp[1] // 1), int(sp[2] // 1))
            print("  section %-18s spawn %s reachable from the start: %s" % (s["name"], sp[:3], "yes" if d >= 0 else "NO")); ok &= d >= 0
    for name, ax, d, far in seals_done:          # far = a cell on the dead side of the seal
        r = dist(*far)
        print("  behind seal %-40s %s %s" % (name, far, "still reachable (%d)" % r if r >= 0 else "not reachable - sealed"))
        ok &= r < 0
    ok &= not bad
    return ok


def main():
    pts, names = load()
    seals = SEALS[N]
    mods = {}; report = []; done = []; prev = {}
    for s in seals:
        ext = np.array([R + 3] * 3); ext[s["axis"]] = 300
        B = block_map(pts, names, np.array(s["seed"]) - ext, np.array(s["seed"]) + ext)
        planes = find_mouth(B, s)
        ax = s["axis"]
        for a, cells in planes:
            f, ringc = fill(B, ax, cells, s["mode"])
            mods.update(f); prev.update({c: B.get(c) for c in f})
            mats = Counter(f.values())
            print("    %s=%d: %d cells <- %s   (ring: %s)" % ("xyz"[ax], a, len(cells), ", ".join("%s %d" % (short(k), v) for k, v in mats.most_common()),
                                                         ", ".join("%s %d" % (short(k), v) for k, v in ringc.most_common(4))))
        allc = [c for _, cl in planes for c in cl]; lo_ = np.min(allc, 0).tolist(); hi_ = np.max(allc, 0).tolist()
        report.append(dict(name=s["name"], axis="xyz"[ax], planes=[p[0] for p in planes], cells=len(allc), box=[lo_, hi_],
                           blocks=dict(Counter(short(mods[c]) for c in allc).most_common())))
        far = list(s["seed"]); done.append((s["name"], ax, s["dir"], tuple(far)))
    replaced = Counter(short(v) for v in prev.values() if v is not None)
    print("tunnel %d: %d cells sealed (replaced non-air: %s)" % (N, len(mods), dict(replaced) or "none"))
    pts2, names2 = apply(pts, names, mods)
    json.dump(dict(seals=report), open(os.path.join(HERE, "tsf_t%d_seal.json" % N), "w"), indent=1)
    if CHECK or WRITE:
        ok = check(pts2, names2, [(n, a, d, f) for n, a, d, f in done])
        print("CHECK", "PASS" if ok else "FAIL")
        if not ok and WRITE: print("not written"); sys.exit(2)
    if not WRITE: return
    json.dump(dict(note="previous block of every cell tsf_seal.py changed (null = air)",
                   cells=[[x, y, z, n] for (x, y, z), n in sorted(prev.items())]), open(UNDO, "w"))
    for d in COPIES: mca2tg.write_mcmi(os.path.join(d, "blocks.mcmi.gz"), pts2, names2)
    print("wrote blocks.mcmi.gz (imported + _staged), undo:", UNDO)


if __name__ == "__main__":
    main()
