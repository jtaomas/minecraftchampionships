"""Chest plan application and coverage top-up."""
import csv
import math

import numpy as np

from mcaworld import base

DIRS = {"north": (0, -1), "south": (0, 1), "west": (-1, 0), "east": (1, 0)}
BAD_FLOOR = ("stairs", "slab", "fence", "wall", "pane", "bars", "door", "trapdoor", "carpet", "sign", "bed", "leaves",
             "chest", "rail", "lantern", "torch", "button", "ladder", "water", "lava", "air", "glass", "ice", "snow",
             "layer", "scaffolding", "vine", "banner", "head", "skull", "candle", "pot", "cake", "lever", "plate")


def load_csv(path):
    out = []
    with open(path, newline="") as f:
        for r in csv.DictReader(f):
            out.append((int(r["x"]), int(r["y"]), int(r["z"]), r["tier"]))
    return out


def floor_ok(name):
    b = base(name)
    if b == "snow_block" or b == "packed_ice" or b == "blue_ice" or b == "ice":
        return b != "ice"
    return not any(w in b for w in BAD_FLOOR) or b.endswith("_block") or "planks" in b


def chest_cell_ok(w, x, y, z):
    """Chest block position (x,y,z): solid full block below, air-like at the cell and above."""
    if base(w.name(x, y, z)) == "chest":
        return True
    below = w.name(x, y - 1, z)
    if not floor_ok(below) and "slab" not in below:
        return False
    here = base(w.name(x, y, z))
    up = base(w.name(x, y + 1, z))
    pas = ("air", "cave_air", "void_air", "short_grass", "grass", "tall_grass", "fern", "snow", "dead_bush")
    if here not in pas and "flower" not in here and not here.endswith("_carpet") and here != "chest":
        return False
    if up not in pas and "flower" not in up and not up.endswith("carpet") and "sign" not in up and "torch" not in up:
        return False
    return True


def pick_facing(w, x, y, z):
    best, bs = "south", -1
    for f, (dx, dz) in DIRS.items():
        nm = base(w.name(x + dx, y, z + dz))
        sc = 0
        if nm in ("air", "cave_air", "short_grass", "snow", "grass", "tall_grass"):
            sc += 2
            if base(w.name(x + dx, y + 1, z + dz)) in ("air", "cave_air"):
                sc += 1
            if floor_ok(w.name(x + dx, y - 1, z + dz)):
                sc += 1
        if sc > bs:
            best, bs = f, sc
    return best


def place_chest(w, x, y, z, keep_state=True):
    cur = w.name(x, y, z)
    if base(cur) == "chest" and "type=single" in cur and keep_state:
        return True
    w.add_chest(x, y, z, pick_facing(w, x, y, z))
    return True


def remove_other_chests(w, plan_pos):
    """Delete every chest block that is not in the plan (replaced by air). Returns the number removed."""
    pal = w.pal
    ids = {i for i, n in enumerate(pal.names) if base(n) in ("chest", "trapped_chest")}
    air = pal["minecraft:air"]
    n = 0
    for (cx, cz), ch in w.chunks.items():
        for sy, arr in ch.secs.items():
            m = np.isin(arr, list(ids))
            if not m.any():
                continue
            for i in np.nonzero(m)[0]:
                lx, lz, ly = int(i) & 15, (int(i) >> 4) & 15, int(i) >> 8
                x, y, z = cx * 16 + lx, sy * 16 + ly, cz * 16 + lz
                if (x, y, z) in plan_pos:
                    continue
                arr[i] = air
                ch.be.pop((x, y, z), None)
                ch.dirty = True
                n += 1
    return n


def coverage_topup(w, N, vis, plan, bounds, radius, min_gap=10, max_add=200, cell_filter=None, log=print, mask_fn=None):
    """Add normal chests until every reachable standable column in bounds is within `radius` of a chest.
    vis: reachable standable cells (N.S shape). plan: list of (x,y,z,tier) - extended in place."""
    x0, z0, x1, z1 = bounds
    ys, zs, xs = np.nonzero(vis)
    X = xs + N.x0
    Z = zs + N.z0
    Y = ys + N.y0
    inb = (X >= x0) & (X <= x1) & (Z >= z0) & (Z <= z1)
    X, Y, Z = X[inb], Y[inb], Z[inb]
    if mask_fn is not None:
        keep = mask_fn(X, Y, Z)
        X, Y, Z = X[keep], Y[keep], Z[keep]
    # columns: keep the highest... use all levels but unique per (x,z,y//6) to limit size
    key = X.astype(np.int64) * 100000 + Z * 10 + (Y // 6)
    _, ui = np.unique(key, return_index=True)
    X, Y, Z = X[ui], Y[ui], Z[ui]
    cx = np.array([c[0] for c in plan], float)
    cy = np.array([c[1] for c in plan], float)
    cz = np.array([c[2] for c in plan], float)
    # distance to nearest chest (horizontal, only chests within 14 vertical)
    def dist_to_chests(px, py, pz):
        best = np.full(len(px), 1e9)
        for a, b, c in zip(cx, cy, cz):
            d = np.hypot(px - a, pz - c)
            d = np.where(np.abs(py - b) <= 14, d, d + 25)
            best = np.minimum(best, d)
        return best
    d = dist_to_chests(X, Y, Z)
    added = []
    while len(added) < max_add:
        far = int(np.argmax(d))
        if d[far] <= radius:
            break
        fx, fy, fz = int(X[far]), int(Y[far]), int(Z[far])
        # candidate chest cells near the far point: standable cell within 5 with ok floor, prefer next to a wall
        best, bs = None, -1e9
        for dx in range(-6, 7):
            for dz in range(-6, 7):
                x, z = fx + dx, fz + dz
                if not (x0 + 2 <= x <= x1 - 2 and z0 + 2 <= z <= z1 - 2):
                    continue
                for y in range(fy - 2, fy + 3):
                    t = (y - N.y0, z - N.z0, x - N.x0)
                    if not (0 <= t[0] < N.NY and 0 <= t[1] < N.NZ and 0 <= t[2] < N.NX) or not vis[t]:
                        continue
                    if cell_filter and not cell_filter(x, y, z):
                        continue
                    if not chest_cell_ok(w, x, y, z):
                        continue
                    near = min([math.hypot(x - a, z - c) for a, b, c in zip(cx, cy, cz) if abs(b - y) < 5] + [99])
                    if near < min_gap:
                        continue
                    wall = sum(1 for ddx, ddz in DIRS.values()
                               if base(w.name(x + ddx, y, z + ddz)) not in ("air", "cave_air") and "grass" not in base(w.name(x + ddx, y, z + ddz)))
                    sc = -math.hypot(dx, dz) + 1.2 * wall + 0.05 * min(near, 30)
                    if sc > bs:
                        best, bs = (x, y, z), sc
        if best is None:
            d[np.hypot(X - fx, Z - fz) < 6] = 0  # give up on this spot
            continue
        added.append(best)
        plan.append((best[0], best[1], best[2], "normal"))
        cx = np.append(cx, best[0]); cy = np.append(cy, best[1]); cz = np.append(cz, best[2])
        dd = np.hypot(X - best[0], Z - best[2])
        dd = np.where(np.abs(Y - best[1]) <= 14, dd, dd + 25)
        d = np.minimum(d, dd)
    log(f"coverage top-up: +{len(added)} chests (radius {radius})")
    return added
