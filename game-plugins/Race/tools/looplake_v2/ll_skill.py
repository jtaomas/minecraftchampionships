"""Loop Lake rev 5 (owner 2026-12-07): the HARD cuts are mechanically difficult, not random.

Before rev 5 every hard cut was a row of moving traps (shutters, rolling logs, crushers, falling timbers, paddle wheel, boom). In a boat you have
almost no fine control, so dodging a trap that happens to be closing as you arrive is luck, not skill. Rev 5 removes every moving trap and builds
static, learnable driving challenges in the same footprint (all reproducible, no randomness, nothing moves):

  pits       a gap in the ice (3 deep, blackstone floor) beside / around a RIBBON of ice the boat has to stay on. A boat that slides off the ribbon
             drops in and is sent back to its last checkpoint at once (invisible kill box BELOW the ice surface only: a boat that is still on the
             ice, or on the kerb, is never touched; one that sinks 0.2 into the gap is). Pits are at least 2 x 2 (a boat 1.4 wide straddles a
             1-wide gap without falling, so 1-wide slivers are turned into kerb).
  kerb       a 1-block red / white concrete band between the ribbon and the pit: the readable edge (Clouds 2 standard: coloured edges) and a
             forgiving one (concrete is slow, not deadly; the lane guard allows 1.5 s off the ice).
  blue ice   speed strips down the middle of the lane into a technical part: faster when driven well, harder to place the boat.

A section is a list of control points (hard index, lo, hi): the ribbon spans lateral offsets lo..hi (right of travel is +) and is interpolated
linearly between points. |lo| or |hi| >= 9 means "open to the bank" (no pit on that side). The lane is widened to `zone` (clamped so that it never
comes within 3 blocks of an easy lane or another part of the hard line).
"""
import math
import numpy as np
from ll_build_util import C, right

OPEN = 9.0
PIT_DEPTH = 3
EASY_HW = 9.5

# ---------------------------------------------------------------------------------------------------------------------------------------------
# The challenges, per fork, in driving order. kind: "pits" (ribbon + pits) or "blue" (speed strip). Indices are hard-line indices (about 1 block each).
# Curvature notes: + = right-hand turn. Lateral +v = right of travel.
SECTIONS = {
    "F1": [   # Pine loop (hard 130..370): left hairpin, a long right-hand U, a straight back to the rejoin
        # sharp left (-8 deg / block). The original corner is a wide fan (ice out to 11 blocks right of the line) that the hard line cuts across the
        # inner bank: the lane is carved round the line (a real hairpin, the inner bank corner is cut away) and everything outside the 6-wide
        # hairpin lane, out to the old outer bank, becomes pit: run wide and you drop.
        dict(kind="pits", name="F1 hairpin", label="HAIRPIN", zone=4.4, symmetric=True, extra=9.0, label_at=157,
             ctrl=[(158, -OPEN, OPEN), (161, -OPEN, 2.0), (180, -OPEN, 2.0), (184, -OPEN, OPEN)]),
        # owner 2026-12-07 review: "works, a bit more distance between the big slalom pits": pits 6 long (were 7), 12 blocks apart (were 8);
        # the blue run-in out of the hairpin is gone (it fed straight into the first pit at the new spacing)
        dict(kind="pits", name="F1 pit slalom", label="SLALOM", zone=6.0,          # three one-sided pits, alternating sides, 4-wide corridor
             ctrl=[(189, -OPEN, OPEN), (191, -OPEN, -2.0), (197, -OPEN, -2.0), (199, -OPEN, OPEN),
                   (207, -OPEN, OPEN), (209, 2.0, OPEN), (215, 2.0, OPEN), (217, -OPEN, OPEN),
                   (225, -OPEN, OPEN), (227, -OPEN, -2.0), (233, -OPEN, -2.0), (235, -OPEN, OPEN)]),
        dict(kind="pits", name="F1 ledge", label="NARROW", zone=6.0, blue=(250, 262),  # 4-wide ledge round the top of the U, pits both sides; blue on the straight part
             ctrl=[(240, -OPEN, OPEN), (243, -2.0, 2.0), (262, -2.0, 2.0), (265, -OPEN, OPEN)]),
        dict(kind="pits", name="F1 apex pit", label="NO CUT", zone=6.0,            # right-hand turn (+3 / block): pit on the INSIDE, cutting the apex drops you
             ctrl=[(270, -OPEN, OPEN), (273, -OPEN, 0.0), (290, -OPEN, 0.0), (293, -OPEN, OPEN)]),
        dict(kind="pits", name="F1 needle", label="NEEDLE", zone=5.5, blue=(300, 316),  # 3.5-wide blue-ice bridge over the pits on the straight
             ctrl=[(298, -OPEN, OPEN), (300, -1.75, 1.75), (316, -1.75, 1.75), (318, -OPEN, OPEN)]),
    ],
    "F2": [   # Bay corner (hard 525..690): long straight east, then a left bend
        # owner 2026-12-07 review: the four 3.5-wide flick gates were undrivable at speed (swing round and back, all momentum gone). Now two long
        # pits, one each side, 22 blocks apart, each leaving a 6-wide corridor. Pits come right up to the centre line (kerb 0..1), so the clean
        # line only moves 1.4 blocks across (hull just off the kerb on each side): a full-speed line exists, a sloppy one rubs the kerb (slow)
        # or drops. No blue run-in (simpler).
        dict(kind="pits", name="F2 offset gates", label="GATES", zone=6.0,
             ctrl=[(564, -OPEN, OPEN), (566, -OPEN, 0.0), (572, -OPEN, 0.0), (574, -OPEN, OPEN),
                   (592, -OPEN, OPEN), (594, 0.0, OPEN), (600, 0.0, OPEN), (602, -OPEN, OPEN)]),
        dict(kind="pits", name="F2 ledge", label="NARROW", zone=5.5,              # 3.5-wide ledge through the left bend, pits both sides
             ctrl=[(619, -OPEN, OPEN), (622, -1.75, 1.75), (641, -1.75, 1.75), (644, -OPEN, OPEN)]),
    ],
    "F3": [   # West leg (hard 740..830): one straight north
        dict(kind="blue", name="F3 run-in", i0=762, i1=774, half=1.5),
        dict(kind="pits", name="F3 weave", label="S-BEND", zone=6.0, label_at=772,  # 4-wide ribbon weaving left-right over the pits (an S on a straight);
             ctrl=[(776, -OPEN, OPEN), (778, -1.5, 2.5), (784, -4.5, -0.5), (792, 2.5, 6.5), (797, -1.5, 2.5), (800, -OPEN, OPEN)]),   # zone pushed east, away from the easy lane
    ],
    "F4": [   # Top arc (hard 860..1000): straight east
        dict(kind="blue", name="F4 run-in", i0=884, i1=899, half=1.5),
        dict(kind="pits", name="F4 needle", label="NEEDLE", zone=5.5, blue=(904, 919),
             ctrl=[(902, -OPEN, OPEN), (904, -1.75, 1.75), (919, -1.75, 1.75), (921, -OPEN, OPEN)]),
        dict(kind="pits", name="F4 pit slalom", label="SLALOM", zone=0.0,         # two one-sided pits in the plain lane, alternating
             ctrl=[(924, -OPEN, OPEN), (925, -OPEN, -1.0), (931, -OPEN, -1.0), (932, -OPEN, OPEN),
                   (935, -OPEN, OPEN), (936, 1.0, OPEN), (942, 1.0, OPEN), (943, -OPEN, OPEN)]),
    ],
}

# Hard-branch checkpoints (hard indices, on plain lane just before a challenge; a pit sends you back to the last one you passed).
HARD_CPS = {"F1": [186, 237, 268, 295], "F2": [557, 616], "F3": [774], "F4": [897, 922]}


def span(sec):
    if sec["kind"] == "blue": return sec["i0"], sec["i1"]
    return sec["ctrl"][0][0], sec["ctrl"][-1][0]


def interp(ctrl, i):
    """(lo, hi) of the ribbon at hard index i (linear between control points)."""
    for (a, lo0, hi0), (b, lo1, hi1) in zip(ctrl[:-1], ctrl[1:]):
        if a <= i <= b:
            t = (i - a) / max(1e-9, b - a)
            return lo0 + (lo1 - lo0) * t, hi0 + (hi1 - hi0) * t
    return -OPEN, OPEN


class Skill:
    def __init__(self, b, HL, T, hw, rad, forks):
        self.b = b; self.g = b.g; self.HL = HL; self.T = T; self.hw = hw; self.rad = rad
        self.forks = forks
        self.R = np.array([right(t) for t in T])
        self.easy = np.concatenate([np.array(f["easy"], float) for f in forks])
        self.pits = set(); self.kerbs = set(); self.blues = set()
        self.movers = []; self.arrows = []
        self.report = {}

    # ---- room ------------------------------------------------------------------------------------------------------------------------------
    def r_max(self, i):
        """Largest lane radius at hard index i that stays 3 blocks clear of every easy lane edge and every other part of the hard line."""
        P = self.HL[i]
        de = float(np.hypot(*(self.easy - P).T).min()) - EASY_HW - 3.0
        n = len(self.HL); idx = np.arange(n); far = np.abs(idx - i) > 40
        dh = float((np.hypot(*(self.HL[far] - P).T) - self.hw[far]).min()) - 3.0
        return min(de, dh)

    def widen_all(self, widen):
        """Carve the widened zones (call before anything is placed). widen(i0, i1, r0, r1, name) is ll_run's widen (symmetric).
        Where the easy lane is too close for a symmetric zone, the zone is pushed AWAY from it: its centre moves `shift` blocks to the far side
        (asymmetric widening), so the near edge stays where the room allows and the far edge goes out by the rest."""
        for fid, secs in SECTIONS.items():
            for s in secs:
                if s["kind"] != "pits" or s["zone"] <= 0: continue
                i0, i1 = span(s)
                z = s["zone"]
                rng = range(i0 - 1, i1 + 2)       # the end ramps (6 blocks) may be tighter: protected() keeps pits off the easy lanes
                rmin = min(max(float(self.hw[i]), self.r_max(i)) for i in rng)
                if rmin >= z - 0.01 or s.get("symmetric"):
                    z = min(z, rmin)
                    s["_zone"] = z; s["_shift"] = 0.0
                    widen(i0 - 6, i0 - 1, float(self.hw[i0 - 6]), z, s["name"])
                    widen(i0 - 1, i1 + 1, z, z, s["name"])
                    widen(i1 + 1, i1 + 6, z, float(self.hw[i1 + 6]), s["name"])
                    continue
                im = (i0 + i1) // 2
                e = self.easy[np.hypot(*(self.easy - self.HL[im]).T).argmin()]
                side = 1.0 if float((e - self.HL[im]) @ self.R[im]) > 0 else -1.0
                shift = -side * (z - rmin)
                s["_zone"] = z; s["_shift"] = shift
                self.offset_plaza(i0 - 6, i1 + 6, z, shift, s["name"])
                self.b.log.append("%s: zone %.1f pushed %.1f to the %s (easy lane on the other side, room %.1f)" % (s["name"], z, abs(shift), "right" if shift > 0 else "left", rmin))

    def offset_plaza(self, i0, i1, z, shift, name):
        """Carve a lane of radius z around the hard line moved `shift` to the right (cosine ramps over 6 indices at both ends, from the plain lane)."""
        from ll_build import dist_field
        idx = np.arange(i0, i1 + 1)
        ramp = np.clip(np.minimum(idx - i0, i1 - idx) / 6.0, 0, 1); k = 0.5 - 0.5 * np.cos(np.pi * ramp)
        P = self.HL[idx] + self.R[idx] * (shift * k)[:, None]
        rad = self.hw[idx] + (z - self.hw[idx]) * k
        x0, z0, mask, _ = dist_field(P, rad)
        mx0, mz0, big, _ = dist_field(P, rad + 2.0)
        self.b.clear_above(mx0, mz0, big, mask, x0, z0)
        wc, nw, n = self.b.carve(x0, z0, mask)
        self.b.bridge_rails(wc, mask, x0, z0, None)
        self.b.log.append("offset plaza %s %d..%d r %.1f shift %+.1f cells %d (water %d)" % (name, i0, i1, z, shift, n, nw))

    # ---- cells of a section ----------------------------------------------------------------------------------------------------------------
    def cells(self, i0, i1, extra=0.0):
        """Lane cells whose nearest hard-line point has index in [i0, i1]: yields (x, z, i, v) with v = signed lateral offset (right +)."""
        HL = self.HL; lo, hi = max(0, i0 - 14), min(len(HL) - 1, i1 + 14)
        seg = HL[lo:hi + 1]; rr = self.rad[lo:hi + 1]
        x0 = int(math.floor(seg[:, 0].min() - rr.max() - 2)); x1 = int(math.ceil(seg[:, 0].max() + rr.max() + 2))
        z0 = int(math.floor(seg[:, 1].min() - rr.max() - 2)); z1 = int(math.ceil(seg[:, 1].max() + rr.max() + 2))
        xs = np.arange(x0, x1 + 1)[:, None].astype(float); zs = np.arange(z0, z1 + 1)[None, :].astype(float)
        best = np.full((len(xs), zs.shape[1]), 1e9); arg = np.zeros(best.shape, np.int32)
        for k, P in enumerate(seg):
            d = np.hypot(xs - P[0], zs - P[1]); m = d < best
            best = np.where(m, d, best); arg = np.where(m, k, arg)
        out = []
        for ix in range(len(xs)):
            for iz in range(zs.shape[1]):
                i = lo + int(arg[ix, iz])
                if not (i0 <= i <= i1): continue
                if best[ix, iz] > float(self.rad[i]) + 0.35 + extra: continue
                x, z = int(xs[ix, 0]), int(zs[0, iz])
                v = float((np.array([x, z], float) - HL[i]) @ self.R[i])
                out.append((x, z, i, v))
        return out

    def protected(self, x, z, i):
        """Never touch a cell that belongs to an easy lane (or comes within 1.5 of one) or to another part of the hard line."""
        if float(np.hypot(*(self.easy - (x, z)).T).min()) <= EASY_HW + 1.5: return True
        n = len(self.HL); idx = np.arange(n); far = np.abs(idx - i) > 40
        return bool(np.any(np.hypot(*(self.HL[far] - (x, z)).T) <= self.rad[far] + 1.5))

    def ice(self, x, z):
        return "ice" in (self.g.get(x, 0, z) or "")

    # ---- build -----------------------------------------------------------------------------------------------------------------------------
    def build(self):
        g = self.g
        for fid, secs in SECTIONS.items():
            for s in secs:
                i0, i1 = span(s)
                if s["kind"] == "blue":
                    n = 0
                    for (x, z, i, v) in self.cells(i0, i1):
                        if abs(v) <= s["half"] + 0.25 and g.get(x, 0, z) == "minecraft:packed_ice" and not self.protected(x, z, i):
                            g.set(x, 0, z, "minecraft:blue_ice"); self.blues.add((x, z)); n += 1
                    self.report[s["name"]] = {"kind": "blue", "range": [i0, i1], "cells": n}
                    continue
                pit, kerb, rib = {}, {}, []
                water = 0
                for (x, z, i, v) in self.cells(i0, i1, extra=max(s.get("extra", 0.0), 2.0 * abs(s.get("_shift", 0.0)))):
                    if not self.ice(x, z) or self.protected(x, z, i): continue
                    lo, hi = interp(s["ctrl"], i)
                    if v < lo - 1.0 or v > hi + 1.0:
                        if "water" in (g.get(x, -2, z) or "") or "water" in (g.get(x, -3, z) or ""):
                            water += 1; kerb[(x, z)] = i; continue          # never open a pit into the lake (it would flood): kerb instead
                        pit[(x, z)] = i
                    elif v < lo or v > hi: kerb[(x, z)] = i
                    else: rib.append((x, z, i))
                # a boat (1.4 wide) rides over a 1-wide gap: keep only pit cells that belong to a full 2 x 2 pit block, the rest become kerb
                keep = set()
                for (x, z) in pit:
                    for dx in (0, -1):
                        for dz in (0, -1):
                            blk = [(x + dx + a, z + dz + c) for a in (0, 1) for c in (0, 1)]
                            if all(q in pit for q in blk): keep.update(blk)
                for c_, i in list(pit.items()):
                    if c_ not in keep: kerb[c_] = i; del pit[c_]
                for (x, z), i in kerb.items():
                    g.set(x, 0, z, C("red") if (i // 2) % 2 == 0 else C("white"))
                for (x, z), i in pit.items():
                    for y in range(0, -PIT_DEPTH, -1): g.set(x, y, z, None)
                    g.set(x, -PIT_DEPTH, z, "minecraft:blackstone")
                nb = 0
                if s.get("blue"):
                    a, bb = s["blue"]
                    for (x, z, i) in rib:
                        if a <= i <= bb and g.get(x, 0, z) == "minecraft:packed_ice":
                            g.set(x, 0, z, "minecraft:blue_ice"); self.blues.add((x, z)); nb += 1
                self.pits.update(pit.keys()); self.kerbs.update(kerb.keys())
                if pit: self.kill_mover(s["name"], pit.keys())
                widths = []
                for i in range(i0, i1 + 1):
                    lo, hi = interp(s["ctrl"], i)
                    sh = float(s.get("_shift", 0.0)); r_ = float(self.rad[i])
                    left = -r_ if sh >= 0 else -(s["_zone"] - sh); right_ = r_ if sh <= 0 else s["_zone"] + sh
                    widths.append(min(hi, right_) - max(lo, left))
                self.report[s["name"]] = {"kind": "pits", "range": [i0, i1], "zone": round(float(s.get("_zone", self.hw[i0])), 2), "pit_cells": len(pit),
                                          "kerb_cells": len(kerb), "ribbon_cells": len(rib), "blue_cells": nb, "water_cells_kerbed": water,
                                          "narrowest_ribbon": round(min(widths), 2)}
                self.b.log.append("%s: %d pit, %d kerb, %d ribbon, %d blue cells (narrowest ribbon %.1f)" % (s["name"], len(pit), len(kerb), len(rib), nb, min(widths)))
        return self

    def racing_line(self):
        """The hard line a boat actually drives: the centre of the free ribbon inside every pit section (lightly smoothed), with the ribbon's
        half width as the lane radius there; elsewhere the hard centre line and its lane radius. Used for checks, routes and the reports."""
        HL = self.HL; n = len(HL)
        off = np.zeros(n); half = np.array(self.rad, float).copy(); touched = np.zeros(n, bool)
        for secs in SECTIONS.values():
            for s in secs:
                if s["kind"] != "pits": continue
                i0, i1 = span(s); sh = float(s.get("_shift", 0.0))
                for i in range(i0, i1 + 1):
                    lo, hi = interp(s["ctrl"], i); r_ = float(self.rad[i])
                    left = -r_ if sh >= 0 else -(s["_zone"] - sh); right_ = r_ if sh <= 0 else s["_zone"] + sh
                    a, b = max(lo, left), min(hi, right_)
                    off[i] = (a + b) / 2.0; half[i] = max(1.0, (b - a) / 2.0); touched[i] = True
        k = 3
        offs = off.copy(); halfs = half.copy()
        for i in np.nonzero(touched)[0]:
            w = slice(max(0, i - k), min(n, i + k + 1))
            offs[i] = off[w].mean(); halfs[i] = half[w].min() + 1.0
        return HL + self.R * offs[:, None], halfs

    def kill_mover(self, name, cells):
        """Static kill zone BELOW the ice surface over the pit cells (axis-aligned rectangles, frame yaw 0 = map axes)."""
        cells = set(cells)
        px = min(x for x, z in cells); pz = min(z for x, z in cells)
        # greedy rectangles: grow along x, then along z while the whole x-run is free pit
        free = set(cells); rects = []
        for (x, z) in sorted(cells, key=lambda c: (c[1], c[0])):
            if (x, z) not in free: continue
            xb = x
            while (xb + 1, z) in free: xb += 1
            zb = z
            while all((xx, zb + 1) in free for xx in range(x, xb + 1)): zb += 1
            for xx in range(x, xb + 1):
                for zz in range(z, zb + 1): free.discard((xx, zz))
            rects.append(((x, xb), (z, zb)))
        boxes = []
        # local y (pivot y = 1.0 = the ice top): the box spans the pit from its floor (-3) up to 0.25 BELOW the ice top. A racer's position in a
        # boat on the ice is about 0.55 (the hull test sphere, radius 0.6, reaches down to -0.05), so a boat on the ice or the kerb never touches
        # it; one that has sunk 0.2 into the gap does (and keeps falling: gravity is switched on as soon as the floor under it drops away).
        for (xa, xb), (za, zb) in rects:
            boxes.append([round(xa - px, 3), -4.0, round(za - pz, 3), round(xb + 1 - px, 3), -1.25, round(zb + 1 - pz, 3), "air", True])
        d = {"name": "%s pits" % name, "pivot": [float(px), 1.0, float(pz)], "yaw": 0.0, "motion": "slider", "slide": [0, 0, 0],
             "open": 1000000, "move": 1, "closed": 1, "phase": 0, "boxes": boxes, "parts": [], "ignore-immunity": True,
             "hit": "kill", "shove": 0.7, "slow-factor": 0.9, "slow-ticks": 50, "warn": 0}
        self.movers.append(d)
        self.b.log.append("%s: kill zone %d boxes over %d pit cells" % (name, len(boxes), len(cells)))
