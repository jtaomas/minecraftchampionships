"""Build the SG4 Revamped Survival Games map (batch 2, owner 2026-12-13).

Run from this folder:  python -E build_sg4_revamped.py <view world> <out folder> <chest_specs> <img dir>
The view world (sgview_sg4_revamped) is only read; the built map is saved to <out folder>.

Owner decisions: whole map (no crop, border 432 across); the fenced construction site in the middle (sunken basement
with the crane base) is the cornucopia: 12 centre chests on the basement floor round the crane base, the 10 pads on the
surface round the pit. The map shipped almost no chests (the original server spawned them by plugin), so the chest plan
from the survey (candidate_maps/chest_specs/sg4_revamped) is mostly new chests.
"""
import collections
import math
import os
import sys

import numpy as np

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
CX, CZ = 0, -4            # crane base in the basement of the construction site
SURF = 35                 # top block of the town ground (players stand at y 36)
PIT = 29                  # top block of the basement floor (stand at y 30)
HALF = 216
B = (CX - HALF, CZ - HALF, CX + HALF - 1, CZ + HALF - 1)
PAD_R = 31

w = mcaworld.World(SRC)
print("loaded", len(w.chunks))
print("clean:", dict(clean.clean_world(w)))

# ---- pads: ring on the surface round the pit; pick the rotation with the least ground to change ----------------------
def ground_y(x, z):
    for y in range(60, 20, -1):
        nm = base(w.name(x, y, z))
        if nm not in ("air", "cave_air", "short_grass", "tall_grass", "fern") and "flower" not in nm and "leaves" not in nm:
            return y
    return None


best = None
for rot in range(0, 36, 3):
    pads = centre.ring_pads(CX, CZ, PAD_R, 10, rot)
    cost = 0
    for px, pz, _ in pads:
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                g = ground_y(px + dx, pz + dz)
                cost += 50 if g is None else abs(g - SURF)
    if best is None or cost < best[0]:
        best = (cost, rot, pads)
cost, ROT, PADS = best
print("pad ring r", PAD_R, "rot", ROT, "ground change", cost)
for (px, pz, yaw) in PADS:
    centre.build_pad(w, px, SURF, pz, support="minecraft:stone_bricks")
    # a 7x7 apron of the town's ground so no pad edge drops into a hole
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            if max(abs(dx), abs(dz)) == 3 and base(w.name(px + dx, SURF, pz + dz)) in ("air", "cave_air", "water"):
                w.set(px + dx, SURF, pz + dz, "minecraft:grass_block[snowy=false]")

# ---- walkability ----------------------------------------------------------------------------------------------------
N = nav.Nav(w, B[0] - 4, B[1] - 4, B[2] + 4, B[3] + 4, 20, 110)
seeds = [(px, SURF + 1, pz) for px, pz, _ in PADS]
vis = N.reach(seeds)
print("reachable", int(vis.sum()))


def rch(x, y, z):
    for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
        for dy in (-1, 0, 1):
            t = (y + dy - N.y0, z + dz - N.z0, x + dx - N.x0)
            if 0 <= t[0] < N.NY and 0 <= t[1] < N.NZ and 0 <= t[2] < N.NX and vis[t]:
                return True
    return False


# ---- centre: 12 chests on the basement floor in a ring round the crane base ----------------------------------------
cands = []
for dx in range(-14, 15):
    for dz in range(-14, 15):
        x, z = CX + dx, CZ + dz
        r = math.hypot(dx, dz)
        if not (5.5 <= r <= 12.5):
            continue
        y = PIT + 1
        if chests.chest_cell_ok(w, x, y, z) and rch(x, y, z):
            cands.append((math.atan2(dz, dx), r, x, y, z))
print("centre candidates", len(cands))
centre_chests = []
for k in range(12):
    want = -math.pi + (k + 0.5) * 2 * math.pi / 12
    pick = None
    for a, r, x, y, z in sorted(cands, key=lambda c: (abs((c[0] - want + math.pi) % (2 * math.pi) - math.pi), abs(c[1] - 8.5))):
        if all(math.hypot(x - q[0], z - q[2]) >= 3 for q in centre_chests):
            pick = (x, y, z)
            break
    if pick:
        centre_chests.append(pick)
if not centre_chests and cands:
    raise SystemExit("no centre chest placed")
print("centre chests", len(centre_chests))
for (x, y, z) in centre_chests:
    w.add_chest(x, y, z, chests.pick_facing(w, x, y, z))

# ---- other chests: survey plan, then top up the loot gaps -------------------------------------------------------------
def inb(x, z):
    return B[0] + 3 <= x <= B[2] - 3 and B[1] + 3 <= z <= B[3] - 3


plan = [(x, y, z, "centre") for (x, y, z) in centre_chests]
dropped = collections.Counter()
for (x, y, z, tier) in chests.load_csv(f"{SURVEY}/sg4_revamped/chests.csv"):
    if tier == "centre":
        continue
    if not inb(x, z):
        dropped["outside"] += 1; continue
    if math.hypot(x - CX, z - CZ) < PAD_R + 7:
        dropped["spawn ring"] += 1; continue
    if any(math.hypot(x - px, z - pz) < 10 for px, pz, _ in PADS):
        dropped["pad"] += 1; continue
    if not chests.chest_cell_ok(w, x, y, z):
        dropped["cell"] += 1; continue
    if not rch(x, y, z):
        dropped["unreachable"] += 1; continue
    plan.append((x, y, z, tier))
print("survey chests kept", len(plan) - len(centre_chests), dict(dropped))
padxz = [(px, pz) for px, pz, _ in PADS]
chests.coverage_topup(w, N, vis, plan, (B[0] + 3, B[1] + 3, B[2] - 3, B[3] - 3), 20, min_gap=9, max_add=300,  # owner: SG4 had too few chests (196) vs the others
                      cell_filter=lambda x, y, z: math.hypot(x - CX, z - CZ) >= PAD_R + 7 or abs(y - (PIT + 1)) <= 1)
# good tier ~8 %: promote normal chests far from the centre, spread out (the survey's good picks are kept)
want_good = round(0.08 * len(plan)) - sum(1 for p in plan if p[3] == "good")
far_normals = sorted([i for i, p in enumerate(plan) if p[3] == "normal" and math.hypot(p[0] - CX, p[2] - CZ) > 70],
                     key=lambda i: -math.hypot(plan[i][0] - CX, plan[i][2] - CZ))
goods = [p for p in plan if p[3] == "good"]
for i in far_normals:
    if want_good <= 0:
        break
    x, y, z, t = plan[i]
    if all(math.hypot(x - g[0], z - g[2]) >= 40 for g in goods):
        plan[i] = (x, y, z, "good"); goods.append(plan[i]); want_good -= 1
removed = chests.remove_other_chests(w, {(x, y, z) for x, y, z, t in plan})
for (x, y, z, t) in plan:
    if t != "centre":
        chests.place_chest(w, x, y, z)
tiers = collections.Counter(t for *_, t in plan)
print("chests", len(plan), dict(tiers), "old chests removed", removed)

sites = centre.crate_sites(N, vis, B, (CX, CZ), n_per_quad=4, rmin=PAD_R + 12)
print("crate sites", len(sites))

w.spawn = (CX, SURF + 1, CZ)
w.save(OUT, os.path.join(SRC, "level.dat"))
notes = """SG4 Revamped (MCSG Survival Games 4, revamped). Adapted by map_build/build_sg4_revamped.py (owner 2026-12-13):
whole map, the construction site in the middle is the cornucopia (12 chests on the basement floor round the crane base),
pads on the surface round the pit; chests are new (the original server spawned them by plugin)."""
centre.write_map_yml(f"{OUT}/map.yml", "sg4_revamped", "SG4 Revamped", "Survival Games 4 (MCSG), revamped version (adapted)",
                     (CX, SURF, CZ), HALF, False, 1, 160, [(px, SURF, pz, yaw) for px, pz, yaw in PADS], plan, sites, notes)

im = render.topdown(w, B[0] - 4, B[1] - 4, B[2] + 4, B[3] + 4, ymin=20, ymax=140, scale=2)
ov = render.Overlay(im, B[0] - 4, B[1] - 4, 2)
for (x, y, z, t) in plan:
    ov.dot(x, z, {"centre": (255, 215, 0), "good": (200, 60, 255), "normal": (255, 80, 80)}[t], r=3)
for (px, pz, yaw) in PADS:
    ov.rect(px - 2, pz - 2, px + 2, pz + 2, (0, 255, 255), 2)
for (x, y, z) in sites:
    ov.dot(x, z, (0, 255, 0), r=4)
ov.rect(B[0], B[1], B[2], B[3], (255, 0, 0), 3)
im.save(f"{IMG}/sg4_revamped_final.png")
cim = render.topdown(w, CX - 45, CZ - 45, CX + 45, CZ + 45, ymin=20, ymax=90, scale=6)
cov = render.Overlay(cim, CX - 45, CZ - 45, 6)
for (x, y, z, t) in plan:
    if abs(x - CX) <= 45 and abs(z - CZ) <= 45:
        cov.dot(x, z, (255, 215, 0) if t == "centre" else (255, 80, 80), r=5)
for (px, pz, yaw) in PADS:
    cov.rect(px - 2, pz - 2, px + 2, pz + 2, (0, 255, 255), 3)
cim.save(f"{IMG}/centre_sg4_revamped.png")
print("done")
