"""Loop Lake rev 2: lane dividers. After the split the easy and the hard lane are separated by a continuous 3-high wall until the rejoin, so a
boat cannot cross over: (A) a wall along the hard lane's edge that faces the easy lane (red / white hazard stripes, black cap), (B) a wall
along the easy lane's edge that faces the hard lane (lime, white cap), (C) where the two lane masks overlap (the pointed nose behind the
split) one wall on the seam between them (hazard stripes, lime cap). Walls stand outside both lane widths except on that seam; they leave gaps
where a hard-lane mover rests on the bank, and never go inside any other lane of the course.
"""
import math
import numpy as np
from ll_build_util import C

GAP_NEAR = 70.0            # a lane edge gets a wall where the other lane's edge is closer than this
RING = 1.5                 # wall thickness outside the lane edge
NOSE_FROM = 4              # seam walls start this many hard indices after the split index e0
HARD_START = 12            # ring walls on the hard lane start here (after the split plaza)
HARD_END = 10              # and end this many indices before the rejoin e1
EASY_ENDS = 10             # easy ring walls: not in the first / last blocks of the easy line (merge into the plazas)
H = 3


def densify(P, step=1.0):
    P = np.asarray(P, float); out = [P[0]]
    for a, b in zip(P[:-1], P[1:]):
        n = max(1, int(math.ceil(math.hypot(*(b - a)) / step)))
        for k in range(1, n + 1): out.append(a + (b - a) * k / n)
    return np.array(out)


def field(points, rad, xs, zs):
    """(min of dist - rad, index of the argmin) of the grid cells (xs[:,None], zs[None,:]) to the polyline points."""
    best = np.full((len(xs), len(zs)), 1e9); arg = np.zeros((len(xs), len(zs)), np.int32)
    for k, ((px, pz), r) in enumerate(zip(points, rad)):
        d = np.hypot(xs[:, None] - px, zs[None, :] - pz) - r
        m = d < best
        best = np.where(m, d, best); arg = np.where(m, k, arg)
    return best, arg


def build(b, HL, rad, hwb, forks, by, windows):
    """b: ll_build.Build; HL / rad: hard centre line and its lane radius (plazas, chicane and wheel widenings included); hwb: base hard half width.
    windows: {fid: [(i0, i1), ...]} hard index windows left open (a mover rests on the bank there)."""
    g = b.g
    HL = np.asarray(HL); allp = HL
    x0 = int(allp[:, 0].min()) - 40; x1 = int(allp[:, 0].max()) + 40; z0 = int(allp[:, 1].min()) - 40; z1 = int(allp[:, 1].max()) + 40
    xs = np.arange(x0, x1 + 1); zs = np.arange(z0, z1 + 1)
    easies = {fid: densify(by[fid]["easy"], 1.0) for fid in forks}
    cache = {}
    def easy_field(fid):
        if fid not in cache: cache[fid] = field(easies[fid], [9.5] * len(easies[fid]), xs, zs)
        return cache[fid]
    hard_base, _ = field(HL, hwb, xs, zs)
    total = 0
    for fid in forks:
        fk = by[fid]; e0, e1 = fk["e0"], fk["e1"]
        E = easies[fid]
        others = np.full(hard_base.shape, 1e9)
        for o in forks:
            if o != fid: others = np.minimum(others, easy_field(o)[0])
        anyl = np.minimum(hard_base, others)
        # per hard index: distance / side of the easy lane
        idxs = np.arange(e0 - 2, e1 + 3)
        dE = np.array([np.hypot(*(E - HL[i]).T).min() for i in idxs])
        pE = np.array([E[np.hypot(*(E - HL[i]).T).argmin()] for i in idxs])
        tang = np.gradient(HL, axis=0); tang /= np.maximum(1e-9, np.hypot(tang[:, 0], tang[:, 1]))[:, None]
        Rr = np.stack([-tang[:, 1], tang[:, 0]], 1)
        side = {int(i): (1 if float((pE[k] - HL[i]) @ Rr[i]) > 0 else -1) for k, i in enumerate(idxs)}
        good = [int(i) for k, i in enumerate(idxs) if dE[k] >= 5.0 and i >= e0 + 2]
        i_n, i_m = min(good), max(good)
        # the ring radius per hard index: the real lane radius mid-fork, the base half width in the split / rejoin plazas
        rr = np.array([float(rad[i]) if e0 + 14 <= i <= e1 - 14 else float(hwb[i]) for i in range(len(HL))])
        a_h, ih = field(HL[i_n:i_m + 1], rr[i_n:i_m + 1], xs, zs); ih = ih + i_n
        se, je = easy_field(fid)
        cells = []
        for ix in range(len(xs)):
            for iz in range(len(zs)):
                a = a_h[ix, iz]; c = se[ix, iz]
                if a > 80 and c > 80: continue
                i = int(ih[ix, iz]); j = int(je[ix, iz])
                theme = None
                if 0 < a <= RING and c > -4.5:                 # never across the easy lane's centre strip (the lanes overlap there: no wall)
                    lat = (xs[ix] - HL[i][0]) * Rr[i][0] + (zs[iz] - HL[i][1]) * Rr[i][1]
                    if np.sign(lat) == side.get(i, 0) and not any(w0 <= i <= w1 for (w0, w1) in windows.get(fid, [])): theme = "H"
                elif 0 < c <= RING and a > RING + 0.5 and EASY_ENDS <= j <= len(E) - EASY_ENDS and a < GAP_NEAR and i_n + 6 <= i <= i_m - 6:
                    theme = "E"
                if theme is None or anyl[ix, iz] <= 0.0: continue
                cells.append((int(xs[ix]), int(zs[iz]), theme, i))
        for (x, z, theme, i) in cells:
            base = g.get(x, 0, z)
            if base is None or "water" in base: g.set(x, 0, z, "minecraft:stone_bricks")
            stripe = (i // 2) % 2 == 0
            for y in range(1, H + 1):
                if theme == "H": blk = C("black") if y == H else (C("red") if stripe == (y == 1) else C("white"))
                else: blk = C("white") if y == H else C("lime")
                g.set(x, y, z, blk)
        total += len(cells)
        b.log.append("%s lane dividers: %d wall cells, nose at hard %d (d_e %.1f), end at %d" % (fid, len(cells), i_n, dE[i_n - idxs[0]], i_m))
    return total


# ---- rev 4 (owner #58): the loop's two passes are separated by a wall -------------------------------------------------------------------------
# East of the original hedge (x >= 32, z 390) the start lane (hard line, running west along z 395) and the arrival lane (hard line, running east along
# z 385 after its turn at x 19..30) are 10 apart. West of the hedge's end the arrival lane's bend runs into the F1 split plaza of the start lane (the two
# lane masks overlap in a triangle x 14..30, z 379..388), so a boat could turn from one into the other (and did: "which way is the loop?").
# The divider continues the hedge: a 1.5 wide wall (same material, theme "H", and height as the lane dividers) on the equal-depth seam of the two lane
# masks, from the hedge's end north-west to the point where the plaza's tip and the arrival lane's west edge part (x 13).
LOOP_ARRIVAL = (1300, 1410)      # hard-line indices of the arrival lane (F4 rejoin .. U-turn)
LOOP_START = (60, 200)           # hard-line indices of the start lane and the F1 split plaza
LOOP_X_MAX = 33                  # the original hedge (spruce leaves, z 390) takes over from here
LOOP_SEAM_W = 1.0                # |dist-to-edge(arrival) - dist-to-edge(start)| <= W  -> wall (about 2 thick, no diagonal-only gaps)
LOOP_NEAR = 2.5                  # only where both lanes are this close (or overlapping)


def build_loop_seam(b, HL, rad):
    g = b.g
    HL = np.asarray(HL)
    xs = np.arange(0, LOOP_X_MAX + 2); zs = np.arange(370, 395)

    def edge(idx):
        best = np.full((len(xs), len(zs)), 1e9)
        for i in range(*idx):
            best = np.minimum(best, np.hypot(xs[:, None] + 0.5 - HL[i][0], zs[None, :] + 0.5 - HL[i][1]) - float(rad[i]))
        return best
    dA = edge(LOOP_ARRIVAL); dS = edge(LOOP_START)
    n = 0
    for ix, x in enumerate(xs):
        for iz, z in enumerate(zs):
            if x > LOOP_X_MAX or not (abs(dA[ix, iz] - dS[ix, iz]) <= LOOP_SEAM_W and dA[ix, iz] <= LOOP_NEAR and dS[ix, iz] <= LOOP_NEAR): continue
            x_, z_ = int(x), int(z)
            if any(g.get(x_, y, z_) is not None for y in range(1, H + 1)): continue         # the hedge / anything already standing there stays
            base = g.get(x_, 0, z_)
            if base is None or "water" in base: g.set(x_, 0, z_, "minecraft:stone_bricks")
            stripe = ((x_ + z_) // 2) % 2 == 0
            for y in range(1, H + 1):
                g.set(x_, y, z_, C("black") if y == H else (C("red") if stripe == (y == 1) else C("white")))
            n += 1
    b.log.append("loop divider: %d wall cells (arrival lane / start plaza seam, x < %d)" % (n, LOOP_X_MAX))
    return n
