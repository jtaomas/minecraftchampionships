"""Terra Swoop Force: rebuild tsf_tunnelN/blocks.mcmi.gz from the source world WITHOUT the old +-48 route clip (owner 2026-12-06).

The first builders (build_tsf_t1.py / build_tsf_tunnel.py) kept only a box of 48 blocks around every route cell, which cut holes in
the wide caves; map.yml "seal:" boxes were stone patches over those holes. This script copies the WHOLE tunnel box (every block of
the original shell, all heights), hollows solid interiors, and puts the original start back:
  tunnel 1: the map's own hatch (closed in the saved world, local y 207);
  tunnel 4: the twin hatch was saved half open - its cells are filled with tunnel 1's hatch pattern (same design);
  tunnels 2 / 3: the start pod at the datapack spawn is in the box; racers stand on a temporary floor at pod-roof height in front of it
                 (map.yml start.drop-floor, smooth stone, added by the plugin - unchanged from tsf_mcc.py).
Then it rewrites map.yml (both copies): no seal:, tight play-bounds (from tsf_leak_check.py), start.drop-floor = the hatch opening,
start.drop-floor-open = the sliding order (rows open one by one from the seam / pod edge, step-ticks apart).
Same origin and same 180-degree turn of tunnel 2 as before, so gates / lap lines / spawns in map.yml keep their coordinates.

  python -E tsf_rebuild_full.py <N> [--write]
Map by Noxcrew (Terra Swoop Force 1.1.5); see the licence note in map.yml.
"""
import sys, os, re, json, time
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
sys.path.insert(0, os.path.join(ROOT, "_candidates", "tools"))
import numpy as np, mca2tg

RD = os.path.join(ROOT, "tsf_view", "region")
COPIES = [os.path.join(ROOT, "plugins", "McmRace", d) for d in ("imported", "_staged")]
N = int(sys.argv[1]); WRITE = "--write" in sys.argv
ORIG = {1: (300, 20, 660), 2: (282, 20, 3168), 3: (258, 20, 5689), 4: (296, 20, 9808)}   # local = (virtual) world - origin
# source boxes (source world x0, x1, z0, z1): the old builders' z range (tunnel start room .. end room), x widened to the whole shell
BOX = {1: (190, 470, 660, 2100), 2: (180, 462, 3106, 4629), 3: (170, 470, 5617, 7143), 4: (180, 480, 9808, 11264)}
FLIP = {2: (642, 7735)}            # tunnel 2 runs -z: virtual x = 642 - x, z = 7735 - z, block states turned 180 degrees
T1_HATCH = dict(y=207, x0=7, x1=26, z0=12, z1=27)      # tunnel 1 hatch opening after the datapack's 10 "clone ... move" steps (local)
HATCH_D4 = (8, -35, -1)                                 # tunnel 4's twin hatch = tunnel 1's + this (local)
T0 = time.time()
def log(*a): print("[%5.1fs]" % (time.time() - T0), *a, flush=True)


def read(n):
    x0, x1, z0, z1 = BOX[n]; O = ORIG[n]; fl = FLIP.get(n)
    GP = ["minecraft:air"]; GI = {GP[0]: 0}
    G = np.zeros((x1 - x0 + 1, 256, z1 - z0 + 1), np.int16)
    for tz in range(z0, z1 + 1, 256):
        ez = min(z1, tz + 255)
        g, pal, _ = mca2tg.read_box(RD, x0, 0, tz, x1, 255, ez)
        lut = np.zeros(len(pal), np.int16)
        for i, p in enumerate(pal):
            if i == 0: continue
            if fl: p = mca2tg.rot_state(p, 180)
            if p not in GI: GI[p] = len(GP); GP.append(p)
            lut[i] = GI[p]
        G[:, :, tz - z0:ez - z0 + 1] = lut[g]
    if fl:   # index i -> virtual x = fl[0] - (x0 + i): reverse so index 0 is the lowest virtual x
        G = np.ascontiguousarray(G[::-1, :, ::-1]); vx0 = fl[0] - x1; vz0 = fl[1] - z1
    else: vx0, vz0 = x0, z0
    return G, GP, (vx0 - O[0], 0 - O[1], vz0 - O[2])      # grid, palette, local coords of grid index (0, 0, 0)


def hollow(G, GP):
    opq = np.array([False] + [not re.search(mca2tg.NOT_OPAQUE.pattern, n.split("[")[0].split(":")[-1]) for n in GP[1:]])
    op = opq[G]; inner = op.copy()
    inner[0] = inner[-1] = False; inner[:, 0] = inner[:, -1] = False; inner[:, :, 0] = inner[:, :, -1] = False
    for ax in range(3):
        for s in (1, -1): inner &= np.roll(op, s, axis=ax)
    G[inner] = 0
    return int(inner.sum())


def main():
    G, GP, L0 = read(N)
    log("tunnel", N, "grid", G.shape, "palette", len(GP), "local min", L0)
    GI = {n: i for i, n in enumerate(GP)}
    def gi(n):
        if n not in GI: GI[n] = len(GP); GP.append(n)
        return GI[n]
    def at(x, y, z): return G[x - L0[0], y - L0[1], z - L0[2]]
    def put(x, y, z, n): G[x - L0[0], y - L0[1], z - L0[2]] = gi(n) if n else 0
    hatch = None
    if N in (1, 4):
        h = T1_HATCH; d = HATCH_D4 if N == 4 else (0, 0, 0)
        cells = [(x + d[0], h["y"] + d[1], z + d[2]) for x in range(h["x0"], h["x1"] + 1) for z in range(h["z0"], h["z1"] + 1)]
        if N == 4:      # fill the half-open twin hatch with tunnel 1's (closed) hatch pattern
            T1, P1, L1 = read(1)
            filled = 0
            for (x, y, z) in cells:
                b = P1[T1[x - d[0] - L1[0], y - d[1] - L1[1], z - d[2] - L1[2]]]
                if at(x, y, z) == 0: filled += 1
                put(x, y, z, b)
            log("tunnel 4 hatch closed with tunnel 1's pattern:", filled, "empty cells filled of", len(cells))
            del T1
        miss = sum(1 for c in cells if at(*c) == 0)
        cells = [c for c in cells if at(*c) != 0]       # the original hatch has a few holes (corners): they stay open, not drop-floor
        hatch = dict(cells=cells, y=h["y"] + d[1], seam=17.0 + d[0], miss=miss)
        log("hatch y", hatch["y"], "cells", len(cells), "empty", miss, "seam x", hatch["seam"])
    n_h = hollow(G, GP)
    xs, ys, zs = np.nonzero(G)
    pts = np.stack([xs + L0[0], ys + L0[1], zs + L0[2], G[xs, ys, zs]], 1).astype(np.int32)
    log("blocks", len(pts), "hollowed", n_h, "local bbox", pts[:, :3].min(0).tolist(), pts[:, :3].max(0).tolist())
    # palette compaction (unused entries out)
    used = np.unique(pts[:, 3]); remap = np.zeros(len(GP), np.int32); remap[used] = np.arange(len(used))
    names = [GP[i] for i in used]; pts[:, 3] = remap[pts[:, 3]]
    info = dict(blocks=int(len(pts)), local_min=pts[:, :3].min(0).tolist(), local_max=pts[:, :3].max(0).tolist(), box=BOX[N], hatch=hatch and
                dict(y=hatch["y"], seam=hatch["seam"], rows=rows(hatch["cells"], hatch["y"])))
    json.dump(info, open(os.path.join(HERE, "tsf_t%d_full.json" % N), "w"), indent=1)
    if "--out" in sys.argv:          # trial build: blocks + a copy of the live map.yml into another folder
        od = sys.argv[sys.argv.index("--out") + 1]; os.makedirs(od, exist_ok=True)
        mca2tg.write_mcmi(os.path.join(od, "blocks.mcmi.gz"), pts, names)
        import shutil; shutil.copy(os.path.join(COPIES[0], "tsf_tunnel%d" % N, "map.yml"), os.path.join(od, "map.yml"))
    if WRITE:
        for base in COPIES:
            mca2tg.write_mcmi(os.path.join(base, "tsf_tunnel%d" % N, "blocks.mcmi.gz"), pts, names)
        log("wrote blocks.mcmi.gz (imported + _staged)")


def rows(cells, y):
    out = []
    for z in sorted({c[2] for c in cells}):
        xs = sorted(c[0] for c in cells if c[2] == z); a = p = xs[0]
        for x in xs[1:] + [None]:
            if x is not None and x == p + 1: p = x; continue
            out.append([a, y, z, p, y, z])
            if x is not None: a = p = x
    return out


def update_yml(leak_json):
    """map.yml in both copies: seal: removed, tight play-bounds / void-y from tsf_leak_check.py --json, sliding drop floor;
    blocks.mcmi.gz of imported/ (plugged by tsf_leak_check.py --plug) copied to _staged/."""
    import shutil
    lk = json.load(open(leak_json)); info = json.load(open(os.path.join(HERE, "tsf_t%d_full.json" % N)))
    for base in COPIES:
        d = os.path.join(base, "tsf_tunnel%d" % N); fn = os.path.join(d, "map.yml")
        s = open(fn, "rb").read().decode("utf-8"); nl = "\r\n" if "\r\n" in s else "\n"; L = s.replace("\r\n", "\n").split("\n")
        out = []; i = 0; has_open = any(l.startswith("  drop-floor-open:") for l in L)
        while i < len(L):
            l = L[i]
            if l.startswith("seal:"):
                i += 1
                while i < len(L) and L[i].startswith("  - ["): i += 1
                continue
            if l.startswith("play-bounds:"):
                out.append("play-bounds: %s   # owner 2026-12-06: tight round the real cave (tsf_leak_check.py); outside = back to the start" % json.dumps(lk["play_bounds"]))
            elif l.startswith("void-y:"):
                out.append("void-y: %d" % lk["void_y"])
            elif l.startswith("source:"):
                out.append(re.sub(r'"$', '; rebuilt whole by tsf_rebuild_full.py (no route clip, original walls complete)"', l) if "rebuilt whole" not in l else l)
            elif l.startswith("  drop-floor:") and info.get("hatch"):
                out.append("  drop-floor: %s" % json.dumps(info["hatch"]["rows"]))
            elif l.startswith("  drop-floor-open:") and (info.get("hatch") or has_open):
                if not info.get("hatch"): out.append(l)          # tunnels 2 / 3: keep the slide set by tsf_high_start.py
            elif l.startswith("  drop-floor-block:"):
                out.append(l)
                h = info.get("hatch")
                if h: out.append('  drop-floor-open: {"axis": "x", "from": %.1f, "step-ticks": 2}   # owner 2026-12-06: the hatch slides open from its seam, one row per 2 ticks' % h["seam"])
                elif not has_open: out.append('  drop-floor-open: {"axis": "z", "from": 10.0, "step-ticks": 2}   # owner 2026-12-06: the floor slides away from the pod edge, one row per 2 ticks')
            elif l.startswith("  guard:"):
                out.append('  guard: "the original cave shell is complete (no route clip); tsf_leak_check.py finds no way out of the start cave or below the start height; leaving play-bounds or dropping below void-y sends you back"')
            else: out.append(l)
            i += 1
        open(fn, "wb").write(nl.join(out).encode("utf-8"))
    shutil.copy(os.path.join(COPIES[0], "tsf_tunnel%d" % N, "blocks.mcmi.gz"), os.path.join(COPIES[1], "tsf_tunnel%d" % N, "blocks.mcmi.gz"))
    print("map.yml updated (imported + _staged), blocks copied to _staged")


if __name__ == "__main__":
    if "--yml" in sys.argv: update_yml(sys.argv[sys.argv.index("--yml") + 1])
    else: main()
