"""Build the batch-2 Survival Games maps that need no special handling: Section Six, Destiny's Shiv, Survival Games 7.

Run from this folder:  python -E build_batch2.py <map_id> <view world> <out folder> <chest_specs> <img dir>
The view world is only read; the built map is saved to <out folder>. Inputs: the survey in
candidate_maps/chest_specs/<map_id>/ (centre, pads, chest plan) and the owner's decisions (2026-12-13) in MAPS below.

Steps: clean (MAP_SPEC 9.2), fill missing chunks, pads from the survey ring, centre chests (the map's own cornucopia
chests, topped up to 12 on the cornucopia), the survey chest plan re-checked against the cleaned world, loot-gap top-up,
crate sites, map.yml, renders. Anvils and enchanting tables are added afterwards by anvils.py.
"""
import collections
import copy
import json
import math
import os
import sys

from nbtlib import Int, List, Compound

import centre
import chests
import clean
import mcaworld
import nav
import render
from mcaworld import base

MAPS = {
    "section_six": dict(name="Section Six", credit="Section Six (2015, mc-sg-archives) (adapted)", half=208, pad_support="minecraft:stone_bricks",
                        notes="Section Six (2015). Adapted by map_build/build_batch2.py (owner 2026-12-13): border cut to 416 (was the whole\n"
                              "~560 island; the line crosses only the east railway); the map's round cornucopia, 8 chests topped up to 12."),
    "destinys_shiv": dict(name="Destiny's Shiv", credit="Destiny's Shiv (mc-sg-archives) (adapted)", half=208, pad_support="minecraft:stone_bricks",
                          fill_missing=True,
                          notes="Destiny's Shiv. Adapted by map_build/build_batch2.py (owner 2026-12-13): border cut to 416 (was the whole\n"
                                "~560 round map; no build is cut); the cornucopia island's 12 chests; 7 missing chunks filled from neighbours."),
    "survival_games_7": dict(name="Survival Games 7", credit="Survival Games 7 (mc-sg-archives) (adapted)", half=248, pad_support="minecraft:stone_bricks",
                             notes="Survival Games 7, a sky city. Adapted by map_build/build_batch2.py (owner 2026-12-13): whole map (496 across,\n"
                                   "mostly void outside the city); the round plaza is the cornucopia (12 new chests)."),
}

MID, SRC, OUT, SURVEY, IMG = sys.argv[1:6]
cfg = MAPS[MID]
os.makedirs(OUT, exist_ok=True)
os.makedirs(IMG, exist_ok=True)
spec = json.load(open(f"{SURVEY}/{MID}/chests.json"))
CX, _, CZ = spec["centre"]
HALF = cfg["half"]
B = (CX - HALF, CZ - HALF, CX + HALF - 1, CZ + HALF - 1)

w = mcaworld.World(SRC)
print("loaded", len(w.chunks))
print("clean:", dict(clean.clean_world(w)))

# ---- missing chunks inside the border + skirt: copy the nearest existing chunk (terrain only) --------------------------
if cfg.get("fill_missing"):
    filled = []
    for cx in range((B[0] - 24) >> 4, ((B[2] + 24) >> 4) + 1):
        for cz in range((B[1] - 24) >> 4, ((B[3] + 24) >> 4) + 1):
            if (cx, cz) in w.chunks:
                continue
            # only holes surrounded by map (not the void outside a round map)
            nbrs = [(cx + dx, cz + dz) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1), (2, 0), (-2, 0), (0, 2), (0, -2))]
            have = [n for n in nbrs if n in w.chunks]
            if len(have) < 3:
                continue
            srcc = w.chunks[have[0]]
            nbt = copy.deepcopy(srcc.to_nbt())
            nbt["xPos"], nbt["zPos"] = Int(cx), Int(cz)
            nbt["block_entities"] = List[Compound]([])
            ch = mcaworld.Chunk(nbt, w.pal)
            ch.dirty = True
            w.chunks[(cx, cz)] = ch
            filled.append((cx * 16, cz * 16, "from", have[0][0] * 16, have[0][1] * 16))
    print("filled chunks", filled)

# ---- pads ------------------------------------------------------------------------------------------------------------
PADS = []
for (px, py, pz) in spec["pads"]:
    yaw = round(math.degrees(math.atan2(-(CX - px), CZ - pz)), 1)
    PADS.append((px, py - 1, pz, yaw))
    centre.build_pad(w, px, py - 1, pz, support=cfg["pad_support"])
PAD_Y = sorted(p[1] for p in PADS)[len(PADS) // 2]
PAD_R = spec["pad_radius"]

N = nav.Nav(w, B[0] - 4, B[1] - 4, B[2] + 4, B[3] + 4, max(-60, min(p[1] for p in PADS) - 40), min(300, PAD_Y + 160))
vis = N.reach([(px, py + 1, pz) for px, py, pz, _ in PADS])
print("reachable", int(vis.sum()))


def rch(x, y, z):
    for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
        for dy in (-1, 0, 1):
            t = (y + dy - N.y0, z + dz - N.z0, x + dx - N.x0)
            if 0 <= t[0] < N.NY and 0 <= t[1] < N.NZ and 0 <= t[2] < N.NX and vis[t]:
                return True
    return False


def inb(x, z):
    return B[0] + 3 <= x <= B[2] - 3 and B[1] + 3 <= z <= B[3] - 3


# ---- centre chests: keep the cornucopia's own, top up to 12 round the centre --------------------------------------------
src = chests.load_csv(f"{SURVEY}/{MID}/chests.csv")
centre_chests = [(x, y, z) for (x, y, z, t) in src if t == "centre" and abs(y - PAD_Y) <= 8 and rch(x, y, z)]
print("cornucopia chests kept", len(centre_chests))
cands = []
for dx in range(-11, 12):
    for dz in range(-11, 12):
        r = math.hypot(dx, dz)
        if not (3.0 <= r <= min(10.5, PAD_R - 5)):
            continue
        x, z = CX + dx, CZ + dz
        for y in range(PAD_Y - 1, PAD_Y + 6):
            if base(w.name(x, y, z)) != "chest" and chests.chest_cell_ok(w, x, y, z) and rch(x, y, z):
                cands.append((x, y, z))
                break
while len(centre_chests) < 12 and cands:
    if centre_chests:
        best = max(cands, key=lambda c: (min(math.hypot(c[0] - q[0], c[2] - q[2]) for q in centre_chests), -abs(math.hypot(c[0] - CX, c[2] - CZ) - 6)))
    else:
        best = min(cands, key=lambda c: abs(math.hypot(c[0] - CX, c[2] - CZ) - 6))
    cands.remove(best)
    w.add_chest(*best, chests.pick_facing(w, *best))
    centre_chests.append(best)
print("centre chests", len(centre_chests))
if len(centre_chests) < 12:
    print("WARNING: fewer than 12 centre chests")

plan = [(x, y, z, "centre") for (x, y, z) in centre_chests]
taken = set(centre_chests)
dropped = collections.Counter()
ring = PAD_R + 8
for (x, y, z, tier) in src:
    if tier == "centre" or (x, y, z) in taken:
        continue
    if not inb(x, z):
        dropped["outside"] += 1; continue
    if math.hypot(x - CX, z - CZ) < ring or any(math.hypot(x - px, z - pz) < 10 for px, _, pz, _ in PADS):
        dropped["spawn ring"] += 1; continue
    if not chests.chest_cell_ok(w, x, y, z) or not rch(x, y, z):
        dropped["unreachable"] += 1; continue
    if any(math.hypot(x - q[0], z - q[2]) < 6 and abs(y - q[1]) < 4 for q in plan):
        dropped["clumped"] += 1; continue
    plan.append((x, y, z, tier))
print("plan", len(plan), dict(dropped))
chests.coverage_topup(w, N, vis, plan, (B[0] + 3, B[1] + 3, B[2] - 3, B[3] - 3), 26, min_gap=10, max_add=150,
                      cell_filter=lambda x, y, z: math.hypot(x - CX, z - CZ) >= ring)
removed = chests.remove_other_chests(w, {(x, y, z) for x, y, z, t in plan})
for (x, y, z, t) in plan:
    chests.place_chest(w, x, y, z)
tiers = collections.Counter(t for *_, t in plan)
print("chests", len(plan), dict(tiers), "other chests removed", removed)

sites = centre.crate_sites(N, vis, B, (CX, CZ), n_per_quad=4, rmin=ring + 6)
print("crate sites", len(sites))

# only keep chunks within the border + 32-block scenery skirt (region size budget, MAP_SPEC 9.4)
far = [k for k in w.chunks if not ((B[0] - 32) >> 4 <= k[0] <= (B[2] + 32) >> 4 and (B[1] - 32) >> 4 <= k[1] <= (B[3] + 32) >> 4)]
for k in far:
    del w.chunks[k]
print("chunks trimmed", len(far), "kept", len(w.chunks))
w.spawn = (CX, PAD_Y + 1, CZ)
w.save(OUT, os.path.join(SRC, "level.dat"))
centre.write_map_yml(f"{OUT}/map.yml", MID, cfg["name"], cfg["credit"], (CX, PAD_Y, CZ), HALF, False, 1, 255,
                     [(px, py, pz, yaw) for px, py, pz, yaw in PADS], plan, sites, cfg["notes"])

scale = 2 if 2 * HALF + 8 < 460 else 1
im = render.topdown(w, B[0] - 4, B[1] - 4, B[2] + 4, B[3] + 4, ymin=N.y0, ymax=N.y0 + N.NY - 1, scale=scale)
ov = render.Overlay(im, B[0] - 4, B[1] - 4, scale)
for (x, y, z, t) in plan:
    ov.dot(x, z, {"centre": (255, 215, 0), "good": (200, 60, 255), "normal": (255, 80, 80)}[t], r=2 + scale)
for (px, py, pz, yaw) in PADS:
    ov.rect(px - 2, pz - 2, px + 2, pz + 2, (0, 255, 255), 2)
for (x, y, z) in sites:
    ov.dot(x, z, (0, 255, 0), r=3 + scale)
ov.rect(B[0], B[1], B[2], B[3], (255, 0, 0), 3)
im.save(f"{IMG}/{MID}_final.png")
R = PAD_R + 12
cim = render.topdown(w, CX - R, CZ - R, CX + R, CZ + R, ymin=N.y0, ymax=N.y0 + N.NY - 1, scale=8)
cov = render.Overlay(cim, CX - R, CZ - R, 8)
for (x, y, z, t) in plan:
    if abs(x - CX) <= R and abs(z - CZ) <= R:
        cov.dot(x, z, (255, 215, 0) if t == "centre" else (255, 80, 80), r=6)
for (px, py, pz, yaw) in PADS:
    cov.rect(px - 2, pz - 2, px + 2, pz + 2, (0, 255, 255), 3)
cim.save(f"{IMG}/centre_{MID}.png")
print("done")
