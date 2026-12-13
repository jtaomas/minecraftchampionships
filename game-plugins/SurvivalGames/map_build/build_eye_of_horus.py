"""Build The Eye of Horus Survival Games map (batch 2, owner 2026-12-13).

Run from this folder:  python -E build_eye_of_horus.py <view world> <out folder> <chest_specs> <img dir>
The view world (sgview_eye_of_horus) is only read; the built map is saved to <out folder>.

Layout: a desert city under a glass dome. Over the centre floats an upside-down pyramid island with a garden on top
(y ~100-178); it cannot be reached on foot and stays as the landmark (the beacon on the ground shines up through it).
The cornucopia is on the ground at the beacon plaza: its 8 chests plus 4 new ones = 12 centre chests; the 4 chests on
the floating island are removed. Pads on the plaza ring (r 16). Owner: ender chests become good-tier chests (only the
ones players can reach; those inside the floating island are dropped). Border 416 across (whole dome).
"""
import collections
import json
import math
import os
import sys

import centre
import chests
import clean
import mcaworld
import nav
import render
from mcaworld import base

SRC, OUT, SURVEY, IMG = sys.argv[1:5]
os.makedirs(OUT, exist_ok=True)
os.makedirs(IMG, exist_ok=True)
spec = json.load(open(f"{SURVEY}/eye_of_horus/chests.json"))
CX, CY, CZ = spec["centre"]          # (-37, 62, 220): stand height on the plaza
HALF = 208
B = (CX - HALF, CZ - HALF, CX + HALF - 1, CZ + HALF - 1)
SURF = CY - 1
ENDERS = [tuple(p) for p in spec["ender_chests"]]

w = mcaworld.World(SRC)
print("loaded", len(w.chunks))
print("clean:", dict(clean.clean_world(w)))

PADS = []
for (px, py, pz) in spec["pads"]:
    yaw = round(math.degrees(math.atan2(-(CX - px), CZ - pz)), 1)
    PADS.append((px, pz, yaw))
    centre.build_pad(w, px, SURF, pz, support="minecraft:sandstone")

N = nav.Nav(w, B[0] - 4, B[1] - 4, B[2] + 4, B[3] + 4, 30, 200)
vis = N.reach([(px, SURF + 1, pz) for px, pz, _ in PADS])
print("reachable", int(vis.sum()))


def rch(x, y, z):
    for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
        for dy in (-1, 0, 1):
            t = (y + dy - N.y0, z + dz - N.z0, x + dx - N.x0)
            if 0 <= t[0] < N.NY and 0 <= t[1] < N.NZ and 0 <= t[2] < N.NX and vis[t]:
                return True
    return False


def near_rch(x, y, z, r=3, up=4):
    """A walkable cell within r blocks and up to `up` below/above: a jump or a short parkour gets you there."""
    for dx in range(-r, r + 1):
        for dz in range(-r, r + 1):
            for dy in range(-up, up + 1):
                t = (y + dy - N.y0, z + dz - N.z0, x + dx - N.x0)
                if 0 <= t[0] < N.NY and 0 <= t[1] < N.NZ and 0 <= t[2] < N.NX and vis[t]:
                    return True
    return False


ISLAND = lambda x, y, z: y > 98 and abs(x - CX) <= 40 and abs(z - CZ) <= 40   # floating pyramid over the centre


def inb(x, z):
    return B[0] + 3 <= x <= B[2] - 3 and B[1] + 3 <= z <= B[3] - 3


# ---- centre: the plaza's own chests round the beacon, topped up to 12 on the ground ---------------------------------
src = chests.load_csv(f"{SURVEY}/eye_of_horus/chests.csv")
centre_chests = [(x, y, z) for (x, y, z, t) in src if t == "centre" and y <= CY + 6 and rch(x, y, z)]
print("plaza centre chests kept", len(centre_chests))
cands = []
for dx in range(-9, 10):
    for dz in range(-9, 10):
        r = math.hypot(dx, dz)
        if 3.5 <= r <= 8.5:
            x, z = CX + dx, CZ + dz
            for y in range(CY - 1, CY + 3):
                if chests.chest_cell_ok(w, x, y, z) and rch(x, y, z) and base(w.name(x, y, z)) != "chest":
                    cands.append((x, y, z))
                    break
while len(centre_chests) < 12 and cands:
    best = max(cands, key=lambda c: min(math.hypot(c[0] - q[0], c[2] - q[2]) for q in centre_chests) if centre_chests else 0)
    cands.remove(best)
    if all(math.hypot(best[0] - q[0], best[2] - q[2]) >= 2.5 for q in centre_chests):
        w.add_chest(*best, chests.pick_facing(w, *best))
        centre_chests.append(best)
print("centre chests", len(centre_chests))

plan = [(x, y, z, "centre") for (x, y, z) in centre_chests]
taken = {(x, y, z) for x, y, z in centre_chests}
dropped = collections.Counter()
# ender chests -> good chests (owner), where players can reach them
for (x, y, z) in ENDERS:
    if not inb(x, z):
        dropped["ender outside"] += 1; continue
    if ISLAND(x, y, z):
        dropped["ender on the floating island"] += 1; continue
    up = base(w.name(x, y + 1, z))
    open_ok = chests.chest_cell_ok(w, x, y, z) or (
        chests.floor_ok(w.name(x, y - 1, z)) and base(w.name(x, y, z)) in ("air", "cave_air")
        and ("slab" in up or "stairs" in up))   # a chest opens under a slab or stairs (not redstone conductors)
    if not open_ok:
        dropped["ender spot blocked"] += 1; continue
    if not near_rch(x, y, z):
        dropped["ender unreachable"] += 1; continue
    if any(math.hypot(x - q[0], z - q[2]) < 3 and abs(y - q[1]) < 3 for q in plan):
        dropped["ender double"] += 1; continue
    w.add_chest(x, y, z, chests.pick_facing(w, x, y, z))
    plan.append((x, y, z, "good"))
    taken.add((x, y, z))
print("ender chests -> good", sum(1 for p in plan if p[3] == "good"))
for (x, y, z, tier) in src:
    if tier == "centre" or (x, y, z) in taken:
        continue
    if not inb(x, z):
        dropped["outside"] += 1; continue
    if math.hypot(x - CX, z - CZ) < 24 or any(math.hypot(x - px, z - pz) < 10 for px, pz, _ in PADS):
        dropped["spawn ring"] += 1; continue
    if not chests.chest_cell_ok(w, x, y, z) or not rch(x, y, z):
        dropped["unreachable"] += 1; continue
    if any(math.hypot(x - q[0], z - q[2]) < 6 and abs(y - q[1]) < 4 for q in plan):
        dropped["clumped"] += 1; continue
    plan.append((x, y, z, tier))
print("plan", len(plan), dict(dropped))
chests.coverage_topup(w, N, vis, plan, (B[0] + 3, B[1] + 3, B[2] - 3, B[3] - 3), 26, min_gap=10, max_add=150,
                      cell_filter=lambda x, y, z: math.hypot(x - CX, z - CZ) >= 24)
removed = chests.remove_other_chests(w, {(x, y, z) for x, y, z, t in plan})
for (x, y, z, t) in plan:
    chests.place_chest(w, x, y, z)
tiers = collections.Counter(t for *_, t in plan)
print("chests", len(plan), dict(tiers), "other chests removed", removed)

sites = centre.crate_sites(N, vis, B, (CX, CZ), n_per_quad=4, rmin=34)
print("crate sites", len(sites))

w.spawn = (CX, CY, CZ)
w.save(OUT, os.path.join(SRC, "level.dat"))
notes = """The Eye of Horus (2014). Adapted by map_build/build_eye_of_horus.py (owner 2026-12-13): whole dome (416 across);
cornucopia on the ground at the beacon plaza (12 chests), the floating pyramid island overhead is unreachable scenery;
ender chests (hidden spots, a jump or short climb away) became good chests; redstone, spawners and the rest stripped."""
centre.write_map_yml(f"{OUT}/map.yml", "eye_of_horus", "The Eye of Horus", "The Eye of Horus (2014, mc-sg-archives) (adapted)",
                     (CX, SURF, CZ), HALF, False, 1, 255, [(px, SURF, pz, yaw) for px, pz, yaw in PADS], plan, sites, notes)

im = render.topdown(w, B[0] - 4, B[1] - 4, B[2] + 4, B[3] + 4, ymin=30, ymax=100, scale=2)
ov = render.Overlay(im, B[0] - 4, B[1] - 4, 2)
for (x, y, z, t) in plan:
    ov.dot(x, z, {"centre": (255, 215, 0), "good": (200, 60, 255), "normal": (255, 80, 80)}[t], r=3)
for (px, pz, yaw) in PADS:
    ov.rect(px - 2, pz - 2, px + 2, pz + 2, (0, 255, 255), 2)
for (x, y, z) in sites:
    ov.dot(x, z, (0, 255, 0), r=4)
ov.rect(B[0], B[1], B[2], B[3], (255, 0, 0), 3)
im.save(f"{IMG}/eye_of_horus_final.png")
cim = render.topdown(w, CX - 30, CZ - 30, CX + 30, CZ + 30, ymin=30, ymax=100, scale=8)
cov = render.Overlay(cim, CX - 30, CZ - 30, 8)
for (x, y, z, t) in plan:
    if abs(x - CX) <= 30 and abs(z - CZ) <= 30:
        cov.dot(x, z, (255, 215, 0) if t == "centre" else (255, 80, 80), r=6)
for (px, pz, yaw) in PADS:
    cov.rect(px - 2, pz - 2, px + 2, pz + 2, (0, 255, 255), 3)
cim.save(f"{IMG}/centre_eye_of_horus.png")
print("done")
