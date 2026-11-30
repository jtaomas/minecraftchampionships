"""Loop Lake: void / cave patrol (rev 3). Nowhere on or near the course may a boat or a player on foot see or fall into the void or a cave.

Why rev 2 still showed caves in game: it only looked at a corridor of (lane radius + 2) for hollows and (lane radius + 6) for pits. The original
island is a thin shell: most of the ground beside the lanes is hollow (grass on top, air below) and ringed by open void with the stone floor row
visible, so a few blocks off the ice (a shoved boat, a racer on foot) the player stood on a roof over a cave or at the edge of the void.
The validator measured the same narrow corridor, so it reported 0.

Rev 3 works on two radii around EVERY lane centre line (hard line, the four easy lanes):

  NARROW = lane radius + 2     everything hollow under the surface is filled, sealed or not
  WIDE   = lane radius + 60    (a) void / pit columns (no ground above y -2, not water) are filled up to a grass top at y -1
                               (b) every hollow that is open to the outside (a neighbouring open-air cell, water, the map edge or a hole in
                                   the floor row), plus everything connected to it, is filled solid

After the fill, inside WIDE there is no void column, no open hollow, and inside NARROW no hollow at all. Sealed pockets beyond NARROW that
no one can reach or see are left alone (they would only add blocks). Designed pits (ll_run "V" items, kill zones with a solid floor 3 deep)
are passed in `keep` ((x, z) columns) and are exempt.

  analyse(g, lanes, keep) -> counts (what is still wrong; all must be 0)
  fix(g, lanes, keep)     -> {"before": counts, "filled": {...}, "after": counts}
lanes: build_report["lanes"] ({name: {"pts": [[x, z], ...], "rad": [...]}}).
"""
import numpy as np

NARROW = 2            # hollow (sealed or not) is filled within lane radius + this
WIDE = 60             # open hollows and void columns are filled within lane radius + this
FLOOR = -8            # the stone floor row of the imported map
LOW = -7              # lowest hollow cell that is filled
SURF = 0              # lane surface layer (ice)
BANK = -1             # grass top of filled void columns


def _zone(g, lanes, radius_extra):
    W, H = g.sz[0], g.sz[2]
    z = np.zeros((W, H), bool)
    for l in lanes.values():
        P = np.asarray(l["pts"], float); R = np.asarray(l["rad"], float)
        if len(R) != len(P): R = np.interp(np.linspace(0, 1, len(P)), np.linspace(0, 1, len(R)), R)
        for (x, zz), r in zip(P[::2], R[::2]):
            rr_ = r + radius_extra
            rr = int(rr_ + 2)
            cx, cz = int(round(x)) - g.mn[0], int(round(zz)) - g.mn[2]
            xs = np.arange(max(0, cx - rr), min(W, cx + rr + 1)); zs = np.arange(max(0, cz - rr), min(H, cz + rr + 1))
            if len(xs) == 0 or len(zs) == 0: continue
            d2 = (xs[:, None] - cx) ** 2 + (zs[None, :] - cz) ** 2
            z[np.ix_(xs, zs)] |= d2 <= rr_ ** 2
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


def _dil6(a):
    r = a.copy()
    r[1:] |= a[:-1]; r[:-1] |= a[1:]
    r[:, 1:] |= a[:, :-1]; r[:, :-1] |= a[:, 1:]
    r[:, :, 1:] |= a[:, :, :-1]; r[:, :, :-1] |= a[:, :, 1:]
    return r


def _keep_mask(g, keep):
    k = np.zeros((g.sz[0], g.sz[2]), bool)
    for (x, z) in (keep or ()):
        ix, iz = x - g.mn[0], z - g.mn[2]
        if 0 <= ix < k.shape[0] and 0 <= iz < k.shape[1]: k[ix, iz] = True
    return k


def _find(g, lanes, keep=None):
    solid, water = _masks(g)
    top, wtop = _surface(g, solid, water, SURF)
    y0 = -g.mn[1]
    ytop = top + g.mn[1]
    zn = _zone(g, lanes, NARROW)
    zw = _zone(g, lanes, WIDE)
    km = _keep_mask(g, keep)
    # (1) void / pit columns inside WIDE: nothing but the floor (or a deep dip) under the surface level, and no water
    void = zw & ~km & ~wtop & ((top < 0) | (ytop <= BANK - 1))
    # (2) hollow cells: air at LOW .. top-1 under the column's surface block
    air = ~(solid | water)
    yy = (np.arange(g.sz[1]) + g.mn[1])[None, :, None]
    hollow = air & (yy >= LOW) & (yy < ytop[:, None, :]) & (top >= 0)[:, None, :] & ~km[:, None, :]
    # exposure: a hollow cell touching open air (air that is not hollow), water, the map edge, or a hole in the floor row; then everything connected
    lo, hi = FLOOR - g.mn[1], SURF - g.mn[1] + 1
    hs = hollow[:, lo:hi, :]
    opn = np.pad((air[:, lo:hi, :] & ~hs) | water[:, lo:hi, :], 1, constant_values=True)
    seed = hs & _dil6(opn)[1:-1, 1:-1, 1:-1]
    exp = seed.copy()
    while True:
        n = (_dil6(exp) & hs) | exp
        if n.sum() == exp.sum(): break
        exp = n
    exposed = np.zeros_like(hollow); exposed[:, lo:hi, :] = exp
    return dict(solid=solid, water=water, zn=zn, zw=zw, void=void, hollow=hollow, exposed=exposed, top=top, ytop=ytop, wtop=wtop, y0=y0)


def _counts(f):
    ex_w = f["exposed"] & f["zw"][:, None, :]
    hol_n = f["hollow"] & f["zn"][:, None, :]
    return {"void_cols": int(f["void"].sum()),
            "exposed_hollow_cells": int(ex_w.sum()), "exposed_hollow_cols": int(ex_w.any(1).sum()),
            "hollow_cells_narrow": int(hol_n.sum()), "hollow_cols_narrow": int(hol_n.any(1).sum())}


def analyse(g, lanes, keep=None):
    return _counts(_find(g, lanes, keep))


def fix(g, lanes, keep=None):
    """Fill void columns (dirt, grass top), then every open hollow inside WIDE and every hollow inside NARROW. g is modified."""
    f0 = _find(g, lanes, keep); before = _counts(f0)
    dirt, grass, stone = g.pid("minecraft:dirt"), g.pid("minecraft:grass_block[snowy=false]"), g.pid("minecraft:stone")
    yy = (np.arange(g.sz[1]) + g.mn[1])[None, :, None]
    # (a) void columns: every empty cell from the floor row up to y -1 becomes dirt, the top layer grass
    v = f0["void"][:, None, :] & (yy >= FLOOR) & (yy <= BANK) & ~(f0["solid"] | f0["water"])
    g.a[v] = dirt
    g.a[v & (yy == BANK)] = grass
    n_void = int(v.sum())
    # (b) hollows (recomputed on the filled grid: filling the void changes what is open)
    f1 = _find(g, lanes, keep)
    fill = (f1["exposed"] & f1["zw"][:, None, :]) | (f1["hollow"] & f1["zn"][:, None, :])
    under_water = f1["wtop"][:, None, :] & np.ones_like(fill)
    g.a[fill & under_water] = stone
    g.a[fill & ~under_water] = dirt
    filled = {"void_cells": n_void, "hollow_cells": int(fill.sum())}
    after = analyse(g, lanes, keep)
    return {"before": before, "filled": filled, "after": after}
