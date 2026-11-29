"""Loop Lake revision 2: BUILD the map (blocks + map.yml) from the imported original and rev2_forks.json.

python -I ll_build.py [out_dir]       default out_dir = game-plugins/Race/maps/looplake_v2

Reads (read only): plugins/McmRace/imported/looplake_inner/blocks.mcmi.gz  (via ll_forks.BLOCKS), rev2_forks.json (easy lines + trap lists).
Writes: <out>/blocks.mcmi.gz, <out>/map.yml, <out>/build_report.json.
Coordinates: the path tools use the "cell index" convention (block cell k has its centre at coordinate k); every world / map.yml
coordinate is therefore coordinate + 0.5.
"""
import sys, os, math, json, random, copy
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
import llgrid, ll_forks as F

HERE = os.path.dirname(os.path.abspath(__file__))
OUT_DEFAULT = os.path.normpath(os.path.join(HERE, "..", "..", "maps", "looplake_v2"))
ICE = "minecraft:packed_ice"
ICEB = "minecraft:blue_ice"
W_ID = None


from ll_build_util import C, right, tang, yaw_of
from ll_parts import Parts


class B:
    """The map under construction: dense grid + bookkeeping."""
    def __init__(self):
        self.g = F.load()
        self.name_ice = [i for i, n in enumerate(self.g.names) if "ice" in n]
        self.water = [i for i, n in enumerate(self.g.names) if n.startswith("minecraft:water")]
        self.protected = None
        self.report = {}

    # ---- access
    def get(self, x, y, z): return self.g.get(x, y, z)
    def set(self, x, y, z, b): self.g.set(int(x), int(y), int(z), b)
    def fill(self, x1, y1, z1, x2, y2, z2, b):
        for x in range(min(x1, x2), max(x1, x2) + 1):
            for y in range(min(y1, y2), max(y1, y2) + 1):
                for z in range(min(z1, z2), max(z1, z2) + 1): self.set(x, y, z, b)

    def is_ice(self, x, z):
        if not self.g.inb(x, 0, z): return False
        return self.g.a[x - self.g.mn[0], 0 - self.g.mn[1], z - self.g.mn[2]] in self.name_ice

    def over_water(self, x, z):
        """True where the column holds water at the lake surface level (y -2) and nothing solid above it."""
        if not self.g.inb(x, -2, z): return False
        v = self.g.a[x - self.g.mn[0], -2 - self.g.mn[1], z - self.g.mn[2]]
        if v not in self.water: return False
        for y in (-1, 0):
            if self.g.get(x, y, z) is not None and "water" not in self.g.get(x, y, z): return False
        return True


# ------------------------------------------------------------------------------------------------ raster helpers
def dist_field(pts, rad, pad=2):
    """Cells (cell-index convention) within `rad` (scalar or per point) of the dense polyline `pts` -> (x0, z0, bool mask)."""
    pts = np.asarray(pts, float)
    rad = np.broadcast_to(np.asarray(rad, float), (len(pts),))
    rmax = float(rad.max()) + pad
    x0 = int(math.floor(pts[:, 0].min() - rmax)); x1 = int(math.ceil(pts[:, 0].max() + rmax))
    z0 = int(math.floor(pts[:, 1].min() - rmax)); z1 = int(math.ceil(pts[:, 1].max() + rmax))
    xs = np.arange(x0, x1 + 1)[:, None]; zs = np.arange(z0, z1 + 1)[None, :]
    best = np.full((len(xs), len(zs[0])), 1e9)
    for (px, pz), r in zip(pts, rad):
        d = np.hypot(xs - px, zs - pz) - r
        np.minimum(best, d, out=best)
    return x0, z0, best <= 0.0, best


def dense(L, step=0.5):
    L = np.asarray(L, float)
    out = [L[0]]
    for a, b in zip(L[:-1], L[1:]):
        n = max(1, int(math.ceil(np.hypot(*(b - a)) / step)))
        for k in range(1, n + 1): out.append(a + (b - a) * k / n)
    return np.array(out)


# ------------------------------------------------------------------------------------------------ the map
class Build(Parts):
    def __init__(self):
        self.b = B(); self.g = self.b.g
        self.HL, self.half = F.hard_line()
        self.forks = json.load(open(os.path.join(HERE, "rev2_forks.json")))["forks"]
        self.items = []             # movers (dicts for map.yml)
        self.lamps = []
        self.cps = []               # checkpoint orders: dict(order, name, gates=[dict])
        self.forks_meta = []
        self.no_reverse = []
        self.log = []
        self.centre_hard()
        self.measure = {}

    # ---- hard line centred on the actual ice lane --------------------------------------------------------------------
    def lane_extent(self, P, N, maxd=16):
        res = []
        for sgn in (1, -1):
            d = 0.0
            while d < maxd and self.b.is_ice(int(round(P[0] + N[0] * sgn * (d + 0.5))), int(round(P[1] + N[1] * sgn * (d + 0.5)))): d += 0.5
            res.append(d)
        return res

    def centre_hard(self):
        HL = self.HL.copy()
        T = np.array([tang(HL, i, 4) for i in range(len(HL))])
        hw = np.zeros(len(HL))
        for it in range(2):
            for i in range(len(HL)):
                N = right(T[i]); a, bb = self.lane_extent(HL[i], N)
                if a + bb < 4: continue
                HL[i] = HL[i] + N * (a - bb) / 2.0
                hw[i] = (a + bb) / 2.0
            HL = F.smooth(HL, 4, 1)
            T = np.array([tang(HL, i, 4) for i in range(len(HL))])
        for i in range(len(HL)):
            N = right(T[i]); a, bb = self.lane_extent(HL[i], N); hw[i] = max(3.5, (a + bb) / 2.0)
        self.HLc = HL; self.T = T; self.hw = F.smooth(hw[:, None], 5, 2)[:, 0]
        self.RIGHT = np.array([right(t) for t in T])

    def cp_xy(self, P): return (float(P[0]) + 0.5, float(P[1]) + 0.5)

    # ---- plaza / lane carving ----------------------------------------------------------------------------------------
    def carve(self, mask_x0, mask_z0, mask, deck_rails=True, clear_h=14, margin=0):
        """Ice floor on the masked cells (land: filled up from the ground, water: a causeway deck), everything above cleared."""
        g = self.g; b = self.b
        cells = np.argwhere(mask)
        water_cells = set(); n_water = 0
        for ix, iz in cells:
            x = mask_x0 + int(ix); z = mask_z0 + int(iz)
            if not g.inb(x, 0, z): continue
            ow = b.over_water(x, z)
            for y in range(1, clear_h):
                if g.get(x, y, z) is not None: g.set(x, y, z, None)
            g.set(x, 0, z, ICE)
            if ow:
                n_water += 1; water_cells.add((x, z))
            else:
                # land: fill the column under the lane down to the ground (never into the lake bed)
                y = -1
                while y >= -2 and g.get(x, y, z) is None:
                    g.set(x, y, z, "minecraft:dirt"); y -= 1
        return water_cells, n_water, len(cells)

    def clear_above(self, mx0, mz0, big, mask, x0, z0):
        """Clear everything above the lane level in the wider cut mask; ring cells that lose their ground get a grass cap (no holes in the island shell)."""
        g = self.g; b = self.b
        for ix, iz in np.argwhere(big):
            x = mx0 + int(ix); z = mz0 + int(iz)
            if not g.inb(x, 0, z): continue
            had = False
            for y in range(1, 16):
                if g.get(x, y, z) is not None:
                    if "leaves" not in g.get(x, y, z) and "log" not in g.get(x, y, z) and "wood" not in g.get(x, y, z): had = True
                    g.set(x, y, z, None)
            inl = 0 <= x - x0 < mask.shape[0] and 0 <= z - z0 < mask.shape[1] and mask[x - x0, z - z0]
            if not inl and not b.over_water(x, z) and g.get(x, 0, z) is None:
                g.set(x, 0, z, "minecraft:grass_block[snowy=false]")
                if g.get(x, -1, z) is None: g.set(x, -1, z, "minecraft:dirt")

    # ---- lane building -----------------------------------------------------------------------------------------------
    def easy_lane(self, fk):
        g = self.g; b = self.b
        E = np.array(fk["easy"]); D = dense(E, 0.5)
        hwE = 9.5
        x0, z0, mask, dist = dist_field(D, hwE)
        # cut a bit wider above the lane (trees, overhangs)
        mx0, mz0, big, _ = dist_field(D, hwE + 2.0)
        self.clear_above(mx0, mz0, big, mask, x0, z0)
        water_cells, nw, n = self.carve(x0, z0, mask)
        # bridge rails around the water part
        rail_n = self.bridge_rails(water_cells, mask, x0, z0, dist)
        fk["_water_frac"] = nw / max(1, n)
        self.log.append("%s easy lane: %d cells, %.0f%% over water, %d rail cells" % (fk["id"], n, 100.0 * nw / max(1, n), rail_n))

    def bridge_rails(self, water_cells, mask, x0, z0, dist):
        """Over water only: planks (y 0) 1 outside the lane, then a log (y 0) with a fence post (y 1) every 3rd block."""
        g = self.g; b = self.b; n = 0
        edge = set()
        for x, z in water_cells:
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                ax, az = x + dx, z + dz
                ix, iz = ax - x0, az - z0
                if 0 <= ix < mask.shape[0] and 0 <= iz < mask.shape[1] and mask[ix, iz]: continue
                edge.add((ax, az))
        for ax, az in edge:
            if not b.over_water(ax, az): continue
            g.set(ax, 0, az, "minecraft:spruce_planks"); n += 1
        outer = set()
        for ax, az in edge:
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                bx, bz = ax + dx, az + dz
                if (bx, bz) in edge: continue
                ix, iz = bx - x0, bz - z0
                if 0 <= ix < mask.shape[0] and 0 <= iz < mask.shape[1] and mask[ix, iz]: continue
                if b.over_water(bx, bz): outer.add((bx, bz))
        for k, (bx, bz) in enumerate(sorted(outer)):
            g.set(bx, 0, bz, "minecraft:spruce_log[axis=y]"); n += 1
            if (bx + bz) % 3 == 0: g.set(bx, 1, bz, "minecraft:spruce_fence[east=false,north=false,south=false,waterlogged=false,west=false]")
        return n

    def plaza(self, i_from, i_to, r_from, r_to, name=""):
        """Widen the hard lane between hard-line indices (radius ramps with a cosine)."""
        idx = np.arange(i_from, i_to + 1)
        t = (idx - i_from) / max(1, (i_to - i_from)); k = 0.5 - 0.5 * np.cos(np.pi * t)
        rad = r_from + (r_to - r_from) * k
        P = self.HLc[idx]
        x0, z0, mask, _ = dist_field(P, rad)
        mx0, mz0, big, _ = dist_field(P, rad + 2.0)
        self.clear_above(mx0, mz0, big, mask, x0, z0)
        wc, nw, n = self.carve(x0, z0, mask)
        self.bridge_rails(wc, mask, x0, z0, None)
        self.log.append("plaza %s %d..%d r %.1f->%.1f cells %d (water %d)" % (name, i_from, i_to, r_from, r_to, n, nw))
