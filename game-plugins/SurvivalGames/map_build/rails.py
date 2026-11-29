"""Rail graph helpers."""
import re
from mcaworld import base

# shape -> ends as (dx, dz) and which end is up (for ascending)
SHAPES = {
    "north_south": [(0, -1), (0, 1)], "east_west": [(1, 0), (-1, 0)],
    "north_east": [(0, -1), (1, 0)], "north_west": [(0, -1), (-1, 0)],
    "south_east": [(0, 1), (1, 0)], "south_west": [(0, 1), (-1, 0)],
    "ascending_east": [(1, 0), (-1, 0)], "ascending_west": [(-1, 0), (1, 0)],
    "ascending_north": [(0, -1), (0, 1)], "ascending_south": [(0, 1), (0, -1)],
}
UP = {"ascending_east": (1, 0), "ascending_west": (-1, 0), "ascending_north": (0, -1), "ascending_south": (0, 1)}

def shape_of(name):
    m = re.search(r"shape=([a-z_]+)", name)
    return m.group(1) if m else None

def is_rail(name):
    return base(name) in ("rail", "powered_rail", "detector_rail", "activator_rail")

def ends(x, y, z, shape):
    """Neighbour cells this rail connects to: list of (nx, ny, nz) candidates (ny list)."""
    res = []
    for (dx, dz) in SHAPES[shape]:
        up = UP.get(shape) == (dx, dz)
        res.append((x + dx, z + dz, y + 1 if up else y, up))
    return res

def scan_rails(w, x0, z0, x1, z1, y0=0, y1=120):
    import numpy as np
    box = w.get_box(x0, y0, z0, x1, y1, z1)
    rid = [i for i, n in enumerate(w.pal.names) if is_rail(n)]
    m = np.isin(box, rid)
    out = {}
    for y, z, x in zip(*np.nonzero(m)):
        X, Y, Z = int(x) + x0, int(y) + y0, int(z) + z0
        out[(X, Y, Z)] = shape_of(w.pal.names[box[y, z, x]])
    return out

def port_dirs(shape):
    """list of ((dx,dz), is_up) for the rail's two ends."""
    up = UP.get(shape)
    return [(d, d == up) for d in SHAPES[shape]]

def connects(rails, p, q):
    """True if rail p links to rail q (Minecraft rule: same level, or the higher one is reached by an ascending end)."""
    dx, dz = q[0] - p[0], q[2] - p[2]
    if abs(dx) + abs(dz) != 1:
        return False
    dy = q[1] - p[1]
    if dy not in (-1, 0, 1):
        return False
    pa = dict(port_dirs(rails[p])).get((dx, dz))
    qa = dict(port_dirs(rails[q])).get((-dx, -dz))
    if pa is None or qa is None:
        return False
    if dy == 0:
        return not pa and not qa
    if dy == 1:
        return pa and not qa
    return qa and not pa

def neighbours(rails, p):
    x, y, z = p
    res = []
    for (dx, dz) in SHAPES[rails[p]]:
        for dy in (0, 1, -1):
            q = (x + dx, y + dy, z + dz)
            if q in rails and connects(rails, p, q):
                res.append(q)
    return res

def components(rails):
    seen = {}
    comps = []
    for p in rails:
        if p in seen:
            continue
        stack = [p]
        seen[p] = len(comps)
        cur = [p]
        while stack:
            q = stack.pop()
            for r in neighbours(rails, q):
                if r not in seen:
                    seen[r] = len(comps)
                    stack.append(r)
                    cur.append(r)
        comps.append(cur)
    return comps, seen


# ---------------------------------------------------------------- editing
def lay_axis(w, axis, fixed, a0, a1, hs, bed="minecraft:purple_wool", clear_above=3):
    """Lay a straight rail run. axis 'x': cells (a, hs[a], fixed) for a in a0..a1 (inclusive, either direction of a).
    hs: dict a->height (rail y). Shapes follow the 1:1 rule; direction-agnostic (heights define slope)."""
    lo, hi = min(a0, a1), max(a0, a1)
    air = w.pal["minecraft:air"]
    bed_id = w.pal[bed]
    for a in range(lo, hi + 1):
        y = hs[a]
        if axis == "x":
            pos = (a, y, fixed)
        else:
            pos = (fixed, y, a)
        # shape
        prev_h = hs.get(a - 1)
        next_h = hs.get(a + 1)
        if prev_h == y + 1:
            kind = "down_lo"   # high end toward lower coordinate
        elif next_h == y + 1:
            kind = "up_hi"     # high end toward higher coordinate
        else:
            kind = "flat"
        if axis == "x":
            shape = {"down_lo": "ascending_west", "up_hi": "ascending_east", "flat": "east_west"}[kind]
        else:
            shape = {"down_lo": "ascending_north", "up_hi": "ascending_south", "flat": "north_south"}[kind]
        x, y, z = pos
        for k in range(1, clear_above + 1):
            w.set(x, y + k, z, air)
        w.set(x, y - 1, z, bed_id)
        w.set(x, y, z, f"minecraft:rail[shape={shape},waterlogged=false]")

def remove_rails_in(w, x0, x1, z0, z1, y0, y1, also_wool=True):
    air = w.pal["minecraft:air"]
    n = 0
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            for y in range(y0, y1 + 1):
                b = base(w.name(x, y, z))
                if is_rail(w.name(x, y, z)) or (also_wool and b == "purple_wool"):
                    w.set(x, y, z, air)
                    n += 1
    return n
