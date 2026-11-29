"""Loop Lake: void / cave patrol. Along the whole course (every lane centre line, widened by the lane radius + MARGIN) the ground must be
solid from the floor row (y -8) up to the lane surface (y 0): no hollow under the ice / water / banks, no open pit with the bottom of the
world in view, no cave mouth next to open sky or water. A boat or player that sinks / is shoved / leaves the lane then lands on something
instead of falling into the void (void-y -11) and the stone floor row is never visible.

  analyse(g, lanes)  -> counts (what is wrong now)
  fix(g, lanes)      -> counts of what was filled (g is modified), then analyse() must report 0 everywhere

lanes: build_report["lanes"] ({name: {"pts": [[x, z], ...], "rad": [...]}}). Used by ll_run.py (fix before writing) and ll_validate.py (analyse).
"""
import numpy as np

MARGIN = 6            # zone = lane radius + this (pits)
HOLLOW_MARGIN = 2     # hollow under the lane surface: lane radius + this
FLOOR = -8            # the stone floor row of the imported map
LOW = -7              # lowest cell that gets filled
SURF = 0              # lane surface layer (ice) and bank top layer for pits


def _zone(g, lanes, extra=0):
    W, H = g.sz[0], g.sz[2]
    z = np.zeros((W, H), bool)
    for l in lanes.values():
        P = np.asarray(l["pts"], float); R = np.asarray(l["rad"], float)
        if len(R) != len(P): R = np.interp(np.linspace(0, 1, len(P)), np.linspace(0, 1, len(R)), R)
        for (x, zz), r in zip(P[::2], R[::2]):
            rr = int(r + MARGIN + extra + 2)
            cx, cz = int(round(x)) - g.mn[0], int(round(zz)) - g.mn[2]
            xs = np.arange(max(0, cx - rr), min(W, cx + rr + 1)); zs = np.arange(max(0, cz - rr), min(H, cz + rr + 1))
            if len(xs) == 0 or len(zs) == 0: continue
            d2 = (xs[:, None] - cx) ** 2 + (zs[None, :] - cz) ** 2
            z[np.ix_(xs, zs)] |= d2 <= (r + MARGIN + extra) ** 2
    return z


def _masks(g):
    leaf = np.array(["leaves" in n for n in g.names] + [False])
    wat = np.array([(n.startswith("minecraft:water")) or "waterlogged=true" in n for n in g.names] + [False])
    a = g.a
    idx = np.maximum(a, 0)
    present = a >= 0
    water = present & wat[idx]
    solid = present & ~leaf[idx] & ~wat[idx]
    return solid, water


def _surface(g, solid, water, ylim):
    """per column: y index of the highest solid-or-water cell at y <= ylim (or -1), and whether that cell is water."""
    yi = ylim - g.mn[1]
    occ = (solid | water)[:, :yi + 1, :]
    has = occ.any(1)
    top = occ.shape[1] - 1 - np.argmax(occ[:, ::-1, :], axis=1)
    top = np.where(has, top, -1)
    wtop = np.take_along_axis(water, np.maximum(top, 0)[:, None, :], 1)[:, 0, :] & has
    return top, wtop


def _find(g, lanes):
    solid, water = _masks(g)
    zone = _zone(g, lanes)
    top, wtop = _surface(g, solid, water, SURF)
    yy = (np.arange(g.sz[1]) + g.mn[1])[None, :, None]
    air = ~(solid | water)
    # (1) hollow: air at LOW..surface-1 under the column's surface block
    hz = _zone(g, lanes, HOLLOW_MARGIN - MARGIN)          # hollows only matter under / right beside the lanes
    hollow = air & (yy >= LOW) & (yy < (top + g.mn[1])[:, None, :]) & (top >= 0)[:, None, :] & hz[:, None, :]
    # (2) pit: no ground and no water up to the bank layer: the top block is deeper than SURF-2 and is not water
    ytop = top + g.mn[1]
    pit_col = zone & ~wtop & ((top < 0) | (ytop <= SURF - 2))
    pit = air & (yy >= LOW) & (yy <= SURF - 1) & (yy > np.where(top < 0, FLOOR, ytop)[:, None, :]) & pit_col[:, None, :]
    # (3) cave mouths: hollow cells just outside the fill zone, touching open (sky) air or water at y < 0 (checked in zone + 6)
    zone2 = _zone(g, lanes, 6)
    top2, wtop2 = _surface(g, solid, water, SURF)
    roof = np.flip(np.cumsum(np.flip(solid, 1), 1), 1) - solid > 0
    below = (yy < SURF)
    sky = air & ~roof & below
    exposed = sky | (water & below)
    nb = np.zeros_like(air)
    for ax in (0, 2):
        for k in (1, -1): nb |= np.roll(exposed, k, ax)
    cav = air & roof & below & (yy >= LOW)
    mouth = cav & nb & zone2[:, None, :]
    return dict(solid=solid, water=water, zone=zone, hollow=hollow, pit=pit, mouth=mouth, top=top, ytop=ytop, wtop=wtop)


def _counts(f):
    return {"hollow_cols": int(f["hollow"].any(1).sum()), "hollow_cells": int(f["hollow"].sum()),
            "pit_cols": int(f["pit"].any(1).sum()), "pit_cells": int(f["pit"].sum()),
            "mouth_cells": int(f["mouth"].sum())}


def analyse(g, lanes):
    return _counts(_find(g, lanes))


def fix(g, lanes):
    """Fill hollows (stone under water, dirt elsewhere), pits (dirt, grass_block on the top layer) and plug cave mouths (radius 3). Returns
    {"before": counts, "filled": {...}, "after": counts}."""
    f = _find(g, lanes); before = _counts(f)
    stone, dirt, grass = g.pid("minecraft:stone"), g.pid("minecraft:dirt"), g.pid("minecraft:grass_block[snowy=false]")
    yy = (np.arange(g.sz[1]) + g.mn[1])[None, :, None]
    # a plug is a hollow cell within 3 (chebyshev) of a mouth cell: dilate the mouth set
    m = f["mouth"].copy(); plug = m.copy()
    for ax in (0, 1, 2):
        for k in (1, 2, 3): plug |= np.roll(m, k, ax) | np.roll(m, -k, ax)
    solid, water = f["solid"], f["water"]
    air = ~(solid | water)
    roof = np.flip(np.cumsum(np.flip(solid, 1), 1), 1) - solid > 0
    plug &= air & roof & (yy < SURF) & (yy >= LOW)
    under_water = f["wtop"][:, None, :] & np.ones_like(f["hollow"])
    fill_h = f["hollow"] | plug
    g.a[fill_h & under_water] = stone
    g.a[fill_h & ~under_water] = dirt
    pit = f["pit"]
    g.a[pit] = dirt
    topl = pit & (yy == SURF - 1)
    g.a[topl] = grass
    filled = {"hollow_cells": int(f["hollow"].sum()), "plug_cells": int((plug & ~f["hollow"]).sum()), "pit_cells": int(pit.sum())}
    after = analyse(g, lanes)
    return {"before": before, "filled": filled, "after": after}
