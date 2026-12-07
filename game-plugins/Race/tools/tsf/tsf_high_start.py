"""TSF tunnels 2 / 3: raise the start floor as high as the start cave allows (owner 2026-12-07: "make him start as high as humanly
possible, so it's more fun that way").

Tunnels 2 and 3 have no hatch: racers stand on a temporary smooth-stone floor (map.yml start.drop-floor) in the cave in front of the
start pod; it slides open along z at GO. This script lifts that whole grid:
  - the cave air round the start is flood-filled from the current strip (cells with no block at all), so the floor stays inside the
    original cave and walls;
  - only cells in front of the pod's hanging frame (local z >= ZMIN) are used;
  - for every floor height F (top down) it looks for the largest rectangle whose floor cell F and the HEAD air cells above it
    (F+1 .. F+HEAD) are all empty cave air; the first F with a rectangle of >= MIN_CELLS cells (spawn-step 1.0) wins;
  - glass barrier ring round it at F+1 .. F+3 (cells already holding a block are left out: GO clears every barrier cell);
  - map.yml (imported/ and _staged/): start.strip, barrier, drop-floor, drop-floor-open (from = the floor's back row), overview.
Then run tsf_leak_check.py N --plug --json ... and tsf_rebuild_full.py N --yml <json> for play-bounds / void-y / _staged blocks.

  python -E tsf_high_start.py <N> [--write]
Map by Noxcrew (Terra Swoop Force 1.1.5); see the licence note in map.yml.
"""
import sys, os, re, json
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
sys.path.insert(0, os.path.join(ROOT, "_candidates", "tools"))
import numpy as np, mca2tg

N = int(sys.argv[1]); WRITE = "--write" in sys.argv
COPIES = [os.path.join(ROOT, "plugins", "McmRace", d, "tsf_tunnel%d" % N) for d in ("imported", "_staged")]
HEAD = 3          # empty cells above the floor (owner: about 3 blocks of headroom for a standing player with elytra)
MIN_CELLS = 24    # a full lobby at spawn-step 1.0
ZMIN = 8          # in front of the start pod's hanging frame (local z 0..7)
BOX = (-10, 60, 195, 240, -10, 45)   # local search box round the start cave (x0, x1, y0, y1, z0, z1)
ORIGINAL = {2: dict(strip=[15, 213, 10, 35, 214, 17], floor_y=212), 3: dict(strip=[18, 212, 10, 38, 213, 17], floor_y=211)}


def yget(Y, key):
    l = [l for l in Y if l.strip().startswith(key + ":")]
    return json.loads(l[0].split(":", 1)[1].split("#")[0]) if l else None


def main():
    pts, names = mca2tg.read_mcmi(os.path.join(COPIES[0], "blocks.mcmi.gz"))
    x0, x1, y0, y1, z0, z1 = BOX
    B = np.zeros((x1 - x0 + 1, y1 - y0 + 1, z1 - z0 + 1), bool)      # any block at all
    s = pts[(pts[:, 0] >= x0) & (pts[:, 0] <= x1) & (pts[:, 1] >= y0) & (pts[:, 1] <= y1) & (pts[:, 2] >= z0) & (pts[:, 2] <= z1)]
    B[s[:, 0] - x0, s[:, 1] - y0, s[:, 2] - z0] = True
    o = ORIGINAL[N]; st = o["strip"]
    seed = ((st[0] + st[3]) // 2 - x0, st[1] - y0, (st[2] + st[5]) // 2 - z0)
    I = np.zeros_like(B); I[seed] = True; P = ~B                       # start cave air (6-neighbour flood inside the box)
    while True:
        J = I.copy()
        for ax in range(3):
            a = [slice(None)] * 3; b = [slice(None)] * 3; a[ax] = slice(1, None); b[ax] = slice(0, -1)
            J[tuple(a)] |= I[tuple(b)]; J[tuple(b)] |= I[tuple(a)]
        J &= P
        if (J == I).all(): break
        I = J
    for F in range(y1 - HEAD, o["floor_y"], -1):
        ok = np.ones((B.shape[0], B.shape[2]), bool)
        for y in range(F, F + HEAD + 1): ok &= I[:, y - y0, :]
        ok[:, :ZMIN - z0] = False
        best = None
        for a in range(ok.shape[0]):
            for b in range(a, ok.shape[0]):
                col = ok[a:b + 1].all(0); run = 0
                for z in range(ok.shape[1]):
                    run = run + 1 if col[z] else 0
                    if run:
                        area = (b - a + 1) * run
                        if best is None or area > best[0]: best = (area, a + x0, b + x0, z - run + 1 + z0, z + z0)
        if best and best[0] >= MIN_CELLS: break
    area, ax0, ax1, az0, az1 = best
    # real headroom: lowest block above the floor over the strip
    ceil = min(F + 1 + int(np.argmax(B[x - x0, F + 1 - y0:, z - z0])) for x in range(ax0, ax1 + 1) for z in range(az0, az1 + 1))
    print("tunnel %d: floor y %d -> %d (+%d), strip x %d..%d z %d..%d = %d cells; lowest ceiling block y %d = %d empty cells above the floor"
          % (N, o["floor_y"], F, F - o["floor_y"], ax0, ax1, az0, az1, area, ceil, ceil - F - 1))
    bar = []
    for x in range(ax0 - 1, ax1 + 2):
        for z in range(az0 - 1, az1 + 2):
            if ax0 <= x <= ax1 and az0 <= z <= az1: continue
            ys = [y for y in range(F + 1, F + 4) if not B[x - x0, y - y0, z - z0]]
            for y in ys: bar.append([x, y, z, x, y, z])
    # merge vertical runs per column
    cols = {}
    for b in bar: cols.setdefault((b[0], b[2]), []).append(b[1])
    barrier = []
    for (x, z), ys in sorted(cols.items()):
        ys.sort(); a = p = ys[0]
        for y in ys[1:] + [None]:
            if y is not None and y == p + 1: p = y; continue
            barrier.append([x, a, z, x, p, z])
            if y is not None: a = p = y
    nbar = sum(b[4] - b[1] + 1 for b in barrier); full = (2 * (ax1 - ax0 + 3) + 2 * (az1 - az0 + 1)) * 3
    print("barrier ring: %d glass cells (%d of the ring already rock)" % (nbar, full - nbar))
    strip = [ax0, F + 1, az0, ax1, F + 2, az1]
    res = dict(floor_y=F, old_floor_y=o["floor_y"], strip=strip, cells=area, ceiling_y=ceil, headroom=ceil - F - 1, barrier=barrier)
    json.dump(res, open(os.path.join(HERE, "tsf_t%d_high_start.json" % N), "w"), indent=1)
    if not WRITE: return
    for d in COPIES:
        fn = os.path.join(d, "map.yml"); t = open(fn, "rb").read().decode("utf-8"); nl = "\r\n" if "\r\n" in t else "\n"
        L = t.replace("\r\n", "\n").split("\n"); out = []
        for l in L:
            if l.startswith("start:"):
                l = "start:     # owner 2026-12-07: start as high as the start cave allows (tsf_high_start.py: floor y %d, was %d; %d empty cells above it); the floor slides open at GO" % (F, o["floor_y"], ceil - F - 1)
            elif l.startswith("  strip:"): l = "  strip: %s" % json.dumps(strip)
            elif l.startswith("  barrier:"): l = "  barrier: %s" % json.dumps(barrier)
            elif l.startswith("  drop-floor:"): l = "  drop-floor: %s" % json.dumps([[ax0, F, az0, ax1, F, az1]])
            elif l.startswith("  drop-floor-open:"):
                l = '  drop-floor-open: {"axis": "z", "from": %.1f, "step-ticks": 2}   # owner 2026-12-06: the floor slides away from its back row (pod side), one row per 2 ticks' % az0
            elif l.startswith("overview:"): l = "overview: [%.1f, %d, %.1f, 0, 25]" % ((ax0 + ax1 + 1) / 2, F + 1, az0 + 0.5)
            out.append(l)
        open(fn, "wb").write(nl.join(out).encode("utf-8"))
    print("map.yml updated (imported + _staged)")


if __name__ == "__main__":
    main()
