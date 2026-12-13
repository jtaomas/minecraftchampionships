"""Survey of a Survival Games view world (read only): size, walkable area, centre, border window, pad ring, chest plan.

Usage (from this folder):  python -E survey.py <view_world_folder> <out_dir> <map_id> [--centre X,Z] [--half H]
Writes <out_dir>/REPORT.md, chests.csv, chests.json, topdown_plain.png, topdown_chests.png (same layout as the batch-1
chest_specs). The view world is never written to.
"""
import argparse
import collections
import csv
import json
import math
import os

import nbtlib
import numpy as np

import mcaworld
import nav
import render
from chests import chest_cell_ok, coverage_topup
from mcaworld import base

ap = argparse.ArgumentParser()
ap.add_argument("world")
ap.add_argument("out")
ap.add_argument("map_id")
ap.add_argument("--centre", default=None, help="X,Z of the cornucopia if the auto pick is wrong")
ap.add_argument("--half", type=int, default=None, help="border half-width if the auto pick is wrong")
ap.add_argument("--seed-y", type=int, default=None, help="start the walk from the standing cells nearest this y (ground level)")
ap.add_argument("--radius", type=float, default=26.0, help="max distance from walkable ground to a chest")
args = ap.parse_args()
os.makedirs(args.out, exist_ok=True)
log_lines = []


def log(*a):
    s = " ".join(str(x) for x in a)
    print(s, flush=True)
    log_lines.append(s)


w = mcaworld.World(args.world)
X0, Z0, X1, Z1 = w.bounds()
lvl = nbtlib.load(os.path.join(args.world, "level.dat"))
d = lvl["Data"] if "Data" in lvl else lvl[""]["Data"]
spawn = (int(d.get("SpawnX", 0)), int(d.get("SpawnY", 64)), int(d.get("SpawnZ", 0)))
log("chunks", len(w.chunks), "bounds", (X0, Z0, X1, Z1), "spawn", spawn)

# ---- census: containers and blocks to strip -------------------------------------------------------------------------
STRIP = ("command_block", "spawner", "hopper", "dispenser", "dropper", "redstone_wire", "repeater", "comparator",
         "observer", "piston", "end_portal", "end_gateway", "nether_portal", "ender_chest", "trapped_chest", "barrel",
         "tnt", "structure_block", "shulker_box", "redstone_torch", "daylight_detector", "rail", "furnace", "beacon",
         "enchanting_table", "anvil", "brewing_stand")
names = w.pal.names
strip_ids = {i: base(n) for i, n in enumerate(names) if any(s in base(n) for s in STRIP)}
chest_id = {i for i, n in enumerate(names) if base(n) == "chest"}
census = collections.Counter()
chests_all, enders = [], []
for (cx, cz), ch in w.chunks.items():
    for sy, a in ch.secs.items():
        if a is None:
            continue
        u, c = np.unique(a, return_counts=True)
        for i, k in zip(u, c):
            i = int(i)
            if i in strip_ids:
                census[strip_ids[i]] += int(k)
            if i in chest_id or strip_ids.get(i) == "ender_chest":
                for j in np.nonzero(a == i)[0]:
                    j = int(j)
                    p = (cx * 16 + (j & 15), sy * 16 + (j >> 8), cz * 16 + ((j >> 4) & 15))
                    (chests_all if i in chest_id else enders).append(p)
log("chests", len(chests_all), "ender chests", len(enders))
log("to strip", dict(census.most_common(25)))

# ---- surface: top block per column ---------------------------------------------------------------------------------
NX, NZ = X1 - X0 + 1, Z1 - Z0 + 1
top = np.full((NZ, NX), -999, np.int32)
for (cx, cz), ch in w.chunks.items():
    for sy, a in ch.secs.items():
        if a is None:
            continue
        v = a.reshape(16, 16, 16)
        ys = np.arange(16)[:, None, None] + sy * 16
        h = np.where(v != 0, ys, -999).max(0)
        sl = (slice(cz * 16 - Z0, cz * 16 - Z0 + 16), slice(cx * 16 - X0, cx * 16 - X0 + 16))
        top[sl] = np.maximum(top[sl], h)
landy = top[top > -999]
YLO = int(max(-64, np.percentile(landy, 1) - 4))
YHI = int(min(318, np.percentile(landy, 99.7) + 6))
log("y range for walking", YLO, YHI)

# ---- centre: densest chest cluster (the cornucopia), else spawn ----------------------------------------------------
if args.centre:
    CX, CZ = (int(v) for v in args.centre.split(","))
    centre_how = "given"
else:
    P = np.array(chests_all) if chests_all else np.zeros((0, 3))
    best, bc = None, 0
    for p in P:
        n = int(((np.abs(P[:, 0] - p[0]) <= 8) & (np.abs(P[:, 2] - p[2]) <= 8) & (np.abs(P[:, 1] - p[1]) <= 6)).sum())
        if n > bc:
            best, bc = p, n
    if best is not None and bc >= 6:
        cl = P[(np.abs(P[:, 0] - best[0]) <= 8) & (np.abs(P[:, 2] - best[2]) <= 8)]
        CX, CZ = int(round(cl[:, 0].mean())), int(round(cl[:, 2].mean()))
        centre_how = f"densest chest cluster ({bc} chests within 8)"
    else:
        CX, CZ = spawn[0], spawn[2]
        centre_how = "world spawn (no chest cluster found)"
log("centre", (CX, CZ), centre_how)

# ---- walkable area reachable from the centre -----------------------------------------------------------------------
N = nav.Nav(w, X0, Z0, X1, Z1, YLO, YHI)
seeds = []
for r in range(0, 30):
    for dx in range(-r, r + 1):
        for dz in (-r, r):
            for xx, zz in ((CX + dx, CZ + dz), (CX + dz, CZ + dx)):
                if X0 <= xx <= X1 and Z0 <= zz <= Z1:
                    ys_ = N.stand_y(xx, zz)
                    if ys_ and args.seed_y is not None:  # only the standing cell nearest seed-y (not floating islands overhead)
                        seeds.append((xx, min(ys_, key=lambda v: abs(v - args.seed_y)), zz))
                    else:
                        seeds += [(xx, y, zz) for y in ys_]
    if len(seeds) > 40:
        break
vis = N.reach(seeds[:400])
col = vis.any(0)  # [z,x] reachable columns
walk_y = np.where(vis.any(0), np.argmax(vis[::-1], axis=0), 0)
walk_y = (N.NY - 1 - walk_y) + YLO  # highest reachable standing y per column
zz, xx = np.nonzero(col)
WX, WZ = xx + X0, zz + Z0
area = int(col.sum())
log("reachable columns", area)
ext = {}
for p in (0, 1, 2):
    a, b = np.percentile(WX, [p, 100 - p]); c, e = np.percentile(WZ, [p, 100 - p])
    ext[p] = (int(a), int(b), int(c), int(e))
    log(f"walkable extent (trim {p}%): x {int(a)}..{int(b)} ({int(b - a) + 1})  z {int(c)}..{int(e)} ({int(e - c) + 1})")

# ---- border window: smallest square round the centre holding 97 % of the walkable columns, 16-block steps -----------
cheb = np.maximum(np.abs(WX - CX), np.abs(WZ - CZ))
need = float(np.percentile(cheb, 97))
HALF = args.half or int(max(112, math.ceil((need + 1) / 8.0) * 8))
B = (CX - HALF, CZ - HALF, CX + HALF - 1, CZ + HALF - 1)
inside = (WX >= B[0]) & (WX <= B[2]) & (WZ >= B[1]) & (WZ <= B[3])
log(f"border half {HALF} ({2 * HALF} across), holds {inside.mean() * 100:.1f}% of walkable columns")
# walkable share of the square, water share
sq = np.zeros_like(col)
sq[max(0, B[1] - Z0):B[3] - Z0 + 1, max(0, B[0] - X0):B[2] - X0 + 1] = True
walk_share = float((col & sq).sum()) / float((2 * HALF) ** 2)
water_cols = 0
wid = {i for i, n in enumerate(names) if base(n) == "water"}
for z in range(max(B[1], Z0), min(B[3], Z1) + 1, 2):
    for x in range(max(B[0], X0), min(B[2], X1) + 1, 2):
        t = top[z - Z0, x - X0]
        if t > -999 and w.get(x, int(t), z) in wid:
            water_cols += 4
water_share = water_cols / float((2 * HALF) ** 2)
log(f"walkable share of the square {walk_share * 100:.0f}%, water surface {water_share * 100:.0f}%")

# ---- pad ring: 10 x 5x5 pads, flattest radius / rotation ------------------------------------------------------------
cy_centre = int(np.median([walk_y[z - Z0, x - X0] for x in range(CX - 3, CX + 4) for z in range(CZ - 3, CZ + 4)
                           if col[z - Z0, x - X0]] or [spawn[1]]))


def pad_score(px, pz):
    ys = []
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            x, z = px + dx, pz + dz
            if not (X0 <= x <= X1 and Z0 <= z <= Z1) or not col[z - Z0, x - X0]:
                return None
            ys.append(int(walk_y[z - Z0, x - X0]))
    return max(ys) - min(ys), int(np.median(ys))


ring = None
for r in list(range(16, 41, 2)):
    for rot in range(0, 36, 6):
        pads, worst = [], 0
        for k in range(10):
            a = math.radians(rot + 36 * k)
            px, pz = int(round(CX + r * math.cos(a))), int(round(CZ + r * math.sin(a)))
            s = pad_score(px, pz)
            if s is None:
                worst = 99
                break
            worst = max(worst, s[0])
            pads.append((px, s[1], pz))
        if worst <= 99 and len(pads) == 10:
            spread = max(p[1] for p in pads) - min(p[1] for p in pads)
            key = (worst + spread * 0.5, abs(r - 22))
            if ring is None or key < ring[0]:
                ring = (key, r, rot, pads, worst, spread)
if ring:
    _, PR, PROT, PADS, pworst, pspread = ring
    log(f"pad ring radius {PR} rot {PROT}: worst pad bump {pworst}, height spread {pspread}")
else:
    PR, PROT, PADS, pworst, pspread = 0, 0, [], 99, 99
    log("pad ring: no radius 16-40 with 10 pads on walkable ground; needs manual pads")

# ---- chest plan ------------------------------------------------------------------------------------------------------
def reachable_near(p):
    x, y, z = p
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1), (0, 0)):
        for dy in (0, 1, -1):
            t = (y + dy - YLO, z + dz - Z0, x + dx - X0)
            if 0 <= t[0] < N.NY and 0 <= t[1] < N.NZ and 0 <= t[2] < N.NX and vis[t]:
                return True
    return False


plan, dropped = [], []
inb = lambda p, m=0: B[0] + m <= p[0] <= B[2] - m and B[1] + m <= p[2] <= B[3] - m
# centre tier: 12 chests nearest the centre within 8
near = sorted([p for p in chests_all if max(abs(p[0] - CX), abs(p[2] - CZ)) <= 8], key=lambda p: math.hypot(p[0] - CX, p[2] - CZ))
centre_set = set(near[:12])
for p in near[:12]:
    plan.append((p[0], p[1], p[2], "centre", "kept", "cornucopia"))
padxz = [(p[0], p[2]) for p in PADS]
for p in chests_all:
    if p in centre_set:
        continue
    why = None
    if not inb(p, 3):
        why = "outside border"
    elif max(abs(p[0] - CX), abs(p[2] - CZ)) <= 8:
        why = "extra cornucopia chest"
    elif any(math.hypot(p[0] - a, p[2] - b) < 10 for a, b in padxz):
        why = "within 10 of a pad"
    elif not reachable_near(p):
        why = "unreachable"
    elif any(math.hypot(p[0] - q[0], p[2] - q[2]) < 6 and abs(p[1] - q[1]) < 4 for q in plan):
        why = "clumped"
    if why:
        dropped.append((p, why))
    else:
        plan.append((p[0], p[1], p[2], "normal", "kept", ""))
kept_n = len(plan)
plan4 = [(a, b, c, t) for a, b, c, t, _, _ in plan]
before = len(plan4)
coverage_topup(w, N, vis, plan4, B, args.radius, min_gap=9, max_add=260, log=log,
               cell_filter=lambda x, y, z: all(math.hypot(x - a, z - b) >= 10 for a, b in padxz))
for p in plan4[before:]:
    plan.append((p[0], p[1], p[2], "normal", "added", "loot gap"))
# good tier: ~9 % of all chests, highest above the local ground and outside the Last Stand box, spread over quadrants
cands = []
for i, p in enumerate(plan):
    if p[3] != "normal" or max(abs(p[0] - CX), abs(p[2] - CZ)) <= 52 * HALF / 128.0:
        continue
    g = top[p[2] - Z0, p[0] - X0]
    lifted = p[1] - int(np.median([walk_y[z - Z0, x - X0] for x in range(p[0] - 6, p[0] + 7, 3) for z in range(p[2] - 6, p[2] + 7, 3)
                                   if X0 <= x <= X1 and Z0 <= z <= Z1 and col[z - Z0, x - X0]] or [p[1]]))
    covered = g > p[1] + 2
    q = (p[0] >= CX) * 1 + (p[2] >= CZ) * 2
    cands.append((lifted + (4 if covered else 0) + 0.02 * math.hypot(p[0] - CX, p[2] - CZ), i, q))
want = max(8, round(0.09 * len(plan)))
cands.sort(reverse=True)
perq = collections.Counter()
chosen = set()
for sc, i, q in cands:
    if len(chosen) >= want:
        break
    if perq[q] < math.ceil(want / 4.0) + 1:
        chosen.add(i); perq[q] += 1
plan = [(p[0], p[1], p[2], "good" if i in chosen else p[3], p[4], p[5]) for i, p in enumerate(plan)]

# loot gap after the plan
cx_ = np.array([p[0] for p in plan], float); cz_ = np.array([p[2] for p in plan], float); cy_ = np.array([p[1] for p in plan], float)
mx, mz = WX[inside], WZ[inside]
my = walk_y[mz - Z0, mx - X0]
sel = np.arange(len(mx))[:: max(1, len(mx) // 40000)]
dd = np.full(len(sel), 1e9)
for a, b, c in zip(cx_, cy_, cz_):
    dist = np.hypot(mx[sel] - a, mz[sel] - c)
    dist = np.where(np.abs(my[sel] - b) <= 14, dist, dist + 25)
    dd = np.minimum(dd, dist)
tiers = collections.Counter(p[3] for p in plan)
quad = collections.Counter(("N" if p[2] < CZ else "S") + ("W" if p[0] < CX else "E") for p in plan if p[3] != "centre")
log(f"chest plan {len(plan)}: {dict(tiers)}; kept {kept_n}, added {len(plan) - kept_n}, dropped {len(dropped)}")
log(f"loot gap: max {dd.max():.1f}, p95 {np.percentile(dd, 95):.1f}, mean {dd.mean():.1f}; quadrants {dict(quad)}")

# ---- outputs ---------------------------------------------------------------------------------------------------------
with open(os.path.join(args.out, "chests.csv"), "w", newline="") as f:
    wr = csv.writer(f)
    wr.writerow(["id", "x", "y", "z", "rel_x", "rel_z", "tier", "status", "note"])
    for i, p in enumerate(plan, 1):
        wr.writerow([i, p[0], p[1], p[2], p[0] - CX, p[2] - CZ, p[3], p[4], p[5]])
with open(os.path.join(args.out, "existing_chests_dropped.csv"), "w", newline="") as f:
    wr = csv.writer(f)
    wr.writerow(["x", "y", "z", "reason"])
    for p, why in dropped:
        wr.writerow([p[0], p[1], p[2], why])
meta = dict(map_id=args.map_id, world=os.path.basename(os.path.normpath(args.world)), bounds=[X0, Z0, X1, Z1],
            spawn=list(spawn), centre=[CX, cy_centre, CZ], centre_how=centre_how, half=HALF, border=list(B),
            walkable_columns=area, walkable_share=round(walk_share, 3), water_share=round(water_share, 3),
            pad_radius=PR, pad_rotation=PROT, pads=[list(p) for p in PADS], pad_worst_bump=pworst, pad_height_spread=pspread,
            chests=[dict(x=p[0], y=p[1], z=p[2], tier=p[3], status=p[4]) for p in plan], tiers=dict(tiers),
            loot_gap=dict(max=round(float(dd.max()), 1), p95=round(float(np.percentile(dd, 95)), 1), mean=round(float(dd.mean()), 1)),
            ender_chests=[list(p) for p in enders], strip=dict(census))
json.dump(meta, open(os.path.join(args.out, "chests.json"), "w"), indent=1)

# renders: border + 24 skirt, clipped to the world
SK = 24
rx0, rz0, rx1, rz1 = max(X0, B[0] - SK), max(Z0, B[1] - SK), min(X1, B[2] + SK), min(Z1, B[3] + SK)
scale = 2 if (rx1 - rx0) < 520 else 1
im = render.topdown(w, rx0, rz0, rx1, rz1, ymin=YLO, ymax=min(319, YHI + 60), scale=scale)
im.save(os.path.join(args.out, "topdown_plain.png"))
ov = render.Overlay(im, rx0, rz0, scale)
ov.rect(*B, (255, 60, 60), 3)
ls = int(round(26 * HALF / 128.0))
ov.rect(CX - ls, CZ - ls, CX + ls - 1, CZ + ls - 1, (255, 200, 0), 2)
for (px, py, pz) in PADS:
    ov.rect(px - 2, pz - 2, px + 2, pz + 2, (80, 200, 255), 2)
for p in plan:
    colr = {"centre": (255, 215, 0), "good": (180, 80, 255), "normal": (255, 255, 255)}[p[3]]
    if p[4] == "added":
        colr = (90, 255, 90) if p[3] == "normal" else colr
    ov.dot(p[0], p[2], colr, r=max(2, scale * 1.5))
for p, why in dropped:
    if why != "outside border":
        ov.dot(p[0], p[2], (255, 40, 40), r=max(1.5, scale))
for p in enders:
    ov.dot(p[0], p[2], (0, 120, 110), r=max(2, scale * 1.5))
ov.text(B[0] + 3, B[1] + 3, f"{args.map_id}  border {2 * HALF}  chests {len(plan)}")
im.save(os.path.join(args.out, "topdown_chests.png"))

rep = f"""# {args.map_id} survey (read-only, {os.path.basename(os.path.normpath(args.world))})

Made by `map_build/survey.py`. Coordinates are view-world coordinates. Files: chests.csv (plan), chests.json (all numbers),
existing_chests_dropped.csv, topdown_plain.png, topdown_chests.png.
Render key: red square = proposed start border, yellow square = Last Stand box (scaled), blue squares = pads,
gold = centre chests, purple = good, white = kept normal, green = added normal, red dots = dropped existing chests,
teal = ender chests.

## Size
- World: x {X0}..{X1}, z {Z0}..{Z1} ({X1 - X0 + 1} x {Z1 - Z0 + 1}); spawn {spawn}.
- Walkable from the centre: {area:,} columns. Extent x {ext[1][0]}..{ext[1][1]} ({ext[1][1] - ext[1][0] + 1}), z {ext[1][2]}..{ext[1][3]} ({ext[1][3] - ext[1][2] + 1}) (1 % trimmed).
- Proposed border: **{2 * HALF} x {2 * HALF}** centred ({CX}, {CZ}) -> x {B[0]}..{B[2]}, z {B[1]}..{B[3]}; holds {inside.mean() * 100:.0f} % of the walkable columns.
- Walkable share of the square {walk_share * 100:.0f} %, water surface {water_share * 100:.0f} %.

## Centre and pads
- Centre ({CX}, {cy_centre}, {CZ}): {centre_how}.
- Pad ring: {"radius %d, rotation %d deg; worst bump inside a pad %d, height spread between pads %d" % (PR, PROT, pworst, pspread) if PADS else "no ring fits on walkable ground; pads need a manual layout"}.

## Chests
- Existing: {len(chests_all)} chests, {len(enders)} ender chests.
- Plan: **{len(plan)}** = {tiers.get('centre', 0)} centre + {tiers.get('good', 0)} good + {tiers.get('normal', 0)} normal ({kept_n} kept, {len(plan) - kept_n} added).
- Dropped existing: {dict(collections.Counter(w_ for _, w_ in dropped))}.
- Loot gap (walkable ground to nearest chest): max {dd.max():.1f}, p95 {np.percentile(dd, 95):.1f}, mean {dd.mean():.1f}.
- Quadrants (non-centre): {dict(quad)}.

## To strip (MAP_SPEC 9.2)
{chr(10).join(f"- {k}: {v}" for k, v in census.most_common()) or "- nothing"}

## Run log
```
{chr(10).join(log_lines)}
```
"""
open(os.path.join(args.out, "REPORT.md"), "w", encoding="utf-8").write(rep)
print("done", args.out)
