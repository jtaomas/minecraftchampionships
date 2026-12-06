"""Terra Swoop Force -> MCC-style post-process (owner 2026-12-06). Run AFTER build_tsf_t1.py / build_tsf_tunnel.py.

  python -E tsf_mcc.py <added.json> [--write]        (without --write: checks only)

What it does to plugins/McmRace/{imported,_staged}/tsf_tunnelN (both copies):
 1. removes every block our builders added (gate rings, finish ring, the 3x3 barrier pads under checkpoint
    respawns, the old glass start floor): <added.json> lists them; it is made by diffing blocks.mcmi.gz against
    the source world (tsf_view) - a cell that is air in the source world but a block in our map was added by us;
 2. tunnels 2 and 3: imports the original start area (the pod at the datapack spawnpoint, the lamp rig above it,
    the start of the drop) from the source world - the builders cropped everything before the path start;
 3. start like the original map: racers stand on a solid floor at the original spawn and it opens at GO
    (map.yml start.drop-floor - set to air at GO). Tunnels 1 and 4: the map's own sliding hatch (datapack
    event: clone ... 227 672 ... move, ten one-block steps; tunnel 4's hatch was saved open, so its hole is
    refilled for the start). Tunnels 2 and 3: the floor in front of the pod roof at roof height, over the open drop;
 4. map.yml: no rockets (rockets: 0, no extra-items, no refills), respawn-at-start: true (dying sends you back to
    the start, not to a checkpoint), crash-kills: false, tunnel 3's lap line on the original tunnel3_end zone.
"""
import sys, os, re, json
from collections import deque
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
sys.path.insert(0, os.path.join(HERE, "..", "..", "..", "..", "_candidates", "tools"))
import mca2tg
from mcmi_edit import Mcmi, AIR

ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
RD = os.path.join(ROOT, "tsf_view", "region")
COPIES = [os.path.join(ROOT, "plugins", "McmRace", d) for d in ("imported", "_staged")]
ORIG = {1: (300, 20, 660), 2: (282, 20, 3168), 3: (258, 20, 5689), 4: (296, 20, 9808)}    # local = (virtual) world - origin
SKIP = ("minecraft:air", "minecraft:cave_air", "minecraft:void_air", "minecraft:barrier", "minecraft:structure_void", "minecraft:light")
# tunnel 1 hatch layer (datapack: clone 305 227 672 316 227 687 ... move) = local y 207; tunnel 4's twin hatch is local (+8, -35, -1)
T1_HATCH_Y = 207
# the hatch opening (cells that are open once the hatch has slid apart), from tunnel 4's saved-open hatch, tunnel-1 coords
HATCH_D4 = (8, -35, -1)
# tunnels 2 / 3: source boxes holding the start pod + lamp rig; drop floor in front of the pod roof (local), roof y
POD = {2: dict(box=(310, 195, 4540, 360, 250, 4600), strip=(15, 35, 10, 17), roof=212),
       3: dict(box=(261, 195, 5665, 311, 250, 5725), strip=(18, 38, 10, 17), roof=211)}
WRITE = "--write" in sys.argv


def import_box(m, t, box):
    x0, y0, z0, x1, y1, z1 = box
    g, pal, _ = mca2tg.read_box(RD, x0, y0, z0, x1, y1, z1)
    O = ORIG[t]; flip = t == 2; n = 0
    for i in range(g.shape[0]):
        for j in range(g.shape[1]):
            for k in range(g.shape[2]):
                b = pal[g[i, j, k]]
                if b.split("[")[0] in SKIP: continue
                sx, sy, sz = x0 + i, y0 + j, z0 + k
                if flip: vx, vz = 642 - sx, 7735 - sz; b = mca2tg.rot_state(b, 180)
                else: vx, vz = sx, sz
                L = (vx - O[0], sy - O[1], vz - O[2])
                if m.get(*L) is None: m.set(*L, b); n += 1
    return n


def hatch_hole(m1, m4):
    """tunnel-1 hatch cells that are open in tunnel 4's (saved open) hatch"""
    hole = []
    for x in range(4, 31):
        for z in range(12, 28):
            q = (x + HATCH_D4[0], T1_HATCH_Y + HATCH_D4[1], z + HATCH_D4[2])
            if m1.get(x, T1_HATCH_Y, z) and m4.get(*q) is None and 13 <= q[0] <= 35 and 10 <= q[2] <= 27: hole.append((x, z))
    return hole


def best_rect(cells):
    """largest axis-aligned rectangle (x0, x1, z0, z1) fully inside the cell set"""
    s = set(cells); xs = sorted({c[0] for c in s}); zs = sorted({c[1] for c in s}); best = None
    for a in xs:
        for b in xs:
            if b < a: continue
            for c in zs:
                for d in zs:
                    if d < c: continue
                    area = (b - a + 1) * (d - c + 1)
                    if best and area <= best[0]: continue
                    if all((x, z) in s for x in range(a, b + 1) for z in range(c, d + 1)): best = (area, a, b, c, d)
    return best[1:]


def rows(cells, y):
    """cells (x, z) -> list of [x0, y, z, x1, y, z] row boxes"""
    out = []
    for z in sorted({c[1] for c in cells}):
        xs = sorted(c[0] for c in cells if c[1] == z); a = p = xs[0]
        for x in xs[1:] + [None]:
            if x is not None and x == p + 1: p = x; continue
            out.append([a, y, z, p, y, z])
            if x is not None: a = p = x
    return out


def solid_fn(m):
    return lambda x, y, z: m.get(x, y, z) is not None


def reach(m, start, zgoal, floor_cells, lim=(-80, 140, -40, 240, -30, None)):
    lim = (lim[0], lim[1], lim[2], start[1] + 8, lim[4], lim[5])     # never over the top of the shell
    """BFS through non-solid cells (floor cells treated as open) from start until z >= zgoal"""
    fc = set(floor_cells); seen = {start}; dq = deque([start]); x0, x1, y0, y1, z0, _ = lim
    while dq:
        p = dq.popleft()
        if p[2] >= zgoal: return True
        for d in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
            q = (p[0] + d[0], p[1] + d[1], p[2] + d[2])
            if q in seen or not (x0 <= q[0] <= x1 and y0 <= q[1] <= y1 and q[2] >= z0): continue
            if m.get(*q) is not None and q not in fc: continue
            seen.add(q); dq.append(q)
            if len(seen) > 3_000_000: return False
    return False


def lap_opening(m, z, cx, cy, box):
    xa, xb, ya, yb = box; seen = {(cx, cy)}; st = [(cx, cy)]
    assert m.get(cx, cy, z) is None
    while st:
        x, y = st.pop()
        for q in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
            if q in seen or not (xa <= q[0] <= xb and ya <= q[1] <= yb) or m.get(q[0], q[1], z) is not None: continue
            seen.add(q); st.append(q)
    xs = [c[0] for c in seen]; ys = [c[1] for c in seen]
    return min(xs), max(xs), min(ys), max(ys), len(seen)


def main():
    added = json.load(open(sys.argv[1]))
    M = {t: Mcmi(os.path.join(COPIES[0], "tsf_tunnel%d" % t, "blocks.mcmi.gz")) for t in (1, 2, 3, 4)}
    plan = {}
    for t in (1, 2, 3, 4):
        m = M[t]; cells = added[str(t)]["cells"]
        for c in cells: m.set(*c, AIR)
        print("t%d: removed %d builder-added blocks" % (t, len(cells)))
    hole1 = hatch_hole(M[1], M[4])
    hole1 = [c for c in hole1 if c[1] <= 27 and c != (5, 28)]
    for t in (1, 4):
        m = M[t]
        if t == 1: hole, hy = hole1, T1_HATCH_Y
        else: hole, hy = [(x + HATCH_D4[0], z + HATCH_D4[2]) for x, z in hole1], T1_HATCH_Y + HATCH_D4[1]
        filled = sum(1 for x, z in hole if m.get(x, hy, z))
        sy = hy + 1
        # strip: over the hole, clear of the room's front wall and of anything standing on the hatch (tunnel 4's slid hatch parts)
        x0, x1, z0, z1 = best_rect([c for c in hole if c[1] <= (25 if t == 1 else 25 + HATCH_D4[2])
                                    and all(m.get(c[0] + dx, y, c[1]) is None for dx in (-1, 0, 1) for y in range(sy, sy + 4))])
        busy = [(x, y, z) for x in range(x0, x1 + 1) for y in range(sy, sy + 4) for z in range(z0, z1 + 1) if m.get(x, y, z)]
        ring = [[x, sy, z, x, sy + 2, z] for x in range(x0 - 1, x1 + 2) for z in range(z0 - 1, z1 + 2)
                if (x in (x0 - 1, x1 + 1) or z in (z0 - 1, z1 + 1)) and all(m.get(x, y, z) is None for y in range(sy, sy + 3))]
        ok = reach(m, ((x0 + x1) // 2, sy, (z0 + z1) // 2), 101, [(x, hy, z) for x, z in hole])
        print("t%d: hatch y %d, hole %d cells (%d closed now), strip x%d..%d z%d..%d y%d, blocks in strip space %d, ring %d, reaches gate 1: %s"
              % (t, hy, len(hole), filled, x0, x1, z0, z1, sy, len(busy), len(ring), ok))
        assert not busy and ok
        plan[t] = dict(strip=[x0, sy, z0, x1, sy + 1, z1], drop=rows(hole, hy), ring=ring,
                       block="minecraft:iron_block", over=[(x0 + x1 + 1) / 2, sy + 6, (z0 + z1 + 1) / 2])
    for t in (2, 3):
        m = M[t]; P = POD[t]
        n = import_box(m, t, P["box"])
        x0, x1, z0, z1 = P["strip"]; fy = P["roof"]; sy = fy + 1
        floor = [(x, z) for x in range(x0, x1 + 1) for z in range(z0, z1 + 1)]
        busy = [(x, y, z) for x in range(x0, x1 + 1) for y in range(fy, sy + 3) for z in range(z0, z1 + 1) if m.get(x, y, z)]
        ring = [[x, sy, z, x, sy + 2, z] for x in range(x0 - 1, x1 + 2) for z in range(z0 - 1, z1 + 2)
                if (x in (x0 - 1, x1 + 1) or z in (z0 - 1, z1 + 1)) and all(m.get(x, y, z) is None for y in range(sy, sy + 3))]
        ok = reach(m, ((x0 + x1) // 2, sy, (z0 + z1) // 2), 101, [(x, fy, z) for x, z in floor])
        print("t%d: imported %d source blocks (start pod), drop floor x%d..%d z%d..%d y%d, blocks in its space %d, ring %d, reaches gate 1: %s"
              % (t, n, x0, x1, z0, z1, fy, len(busy), len(ring), ok))
        assert not busy and ok
        plan[t] = dict(strip=[x0, sy, z0, x1, sy + 1, z1], drop=[[x0, fy, z0, x1, fy, z1]], ring=ring,
                       block="minecraft:smooth_stone", over=[(x0 + x1 + 1) / 2, sy + 6, (z0 + z1 + 1) / 2])
    # tunnel 3 finish: the datapack's tunnel3_end zone is source z 7077..7102 (local 1388..1413); tunnels 1, 2 and 4 finish
    # at the far edge of their end zone (the checkered arch), so tunnel 3's lap line goes on that far edge too.
    ox0, ox1, oy0, oy1, n = lap_opening(M[3], 1412, 32, 0, (-30, 90, -30, 40))
    lap3 = {"at": [round((ox0 + ox1 + 1) / 2, 2), 1412.5], "dir": [0.0, 1.0], "width": float(ox1 - ox0 + 3), "depth": 3.0,
            "y": [float(oy0 - 1), float(oy1 + 2)]}
    print("t3: lap line on the original end zone, opening x%d..%d y%d..%d (%d cells): %s" % (ox0, ox1, oy0, oy1, n, lap3))
    if not WRITE: return
    for t in (1, 2, 3, 4):
        p = plan[t]
        for base in COPIES:
            d = os.path.join(base, "tsf_tunnel%d" % t)
            M[t].save(os.path.join(d, "blocks.mcmi.gz"))
            fn = os.path.join(d, "map.yml")
            s = open(fn, "rb").read().decode("utf-8"); nl = "\r\n" if "\r\n" in s else "\n"; L = s.replace("\r\n", "\n").split("\n")
            out = []; i = 0
            while i < len(L):
                l = L[i]
                if l.startswith("extra-items:") or l.startswith("refills:"): i += 1; continue
                if l.startswith("crash-kills:"):
                    out += ["crash-kills: false     # owner 2026-12-06: elytra maps die from real collisions only (1 heart, vanilla kinetic / fall damage)",
                            "respawn-at-start: true # owner 2026-12-06: dying sends you back to the start of the map, not to a checkpoint",
                            "rockets: 0             # owner 2026-12-06: TSF is flown with no fireworks, like MCC"]
                    i += 1; continue
                if l.startswith("respawn-at-start:") or l.startswith("rockets:"): i += 1; continue
                if l.startswith("overview:"):
                    out.append("overview: %s" % json.dumps([p["over"][0], p["over"][1], p["over"][2], 0, 25]))
                    i += 1; continue
                if l.startswith("start:"):
                    out += ["start:     # owner 2026-12-06: the original start - stand on a solid floor at the map's own spawn, it opens at GO",
                            "  strip: %s" % json.dumps(p["strip"]), "  yaw: 0", "  spawn-step: 1.0", "  barrier-block: minecraft:glass",
                            "  barrier: %s" % json.dumps(p["ring"]), "  drop-floor-block: %s" % p["block"], "  drop-floor: %s" % json.dumps(p["drop"])]
                    i += 1
                    while i < len(L) and L[i].startswith("  "): i += 1
                    continue
                if t == 3 and l.startswith("  lap-line:"):
                    out.append("  lap-line: %s   # owner 2026-12-06: far edge of the original tunnel3_end zone (no arch in this tunnel; owner to confirm)" % json.dumps(lap3))
                    i += 1; continue
                out.append(l); i += 1
            open(fn, "wb").write(nl.join(out).encode("utf-8"))
        print("t%d written" % t)


if __name__ == "__main__":
    main()
