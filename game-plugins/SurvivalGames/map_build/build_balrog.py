import sys, os, shutil, collections, math
import numpy as np
import mcaworld, clean, nav, chests, centre, render
from mcaworld import base

SCR = sys.argv[1]          # scratch dir containing src/<map>
OUT = sys.argv[2]          # output folder for the map
SURVEY = sys.argv[3]       # candidate_maps/chest_specs
os.makedirs(OUT, exist_ok=True)
CX, CZ, DISC_Y = -66, -623, 8
HALF = 204
B = (CX - HALF, CZ - HALF, CX + HALF - 1, CZ + HALF - 1)   # x0,z0,x1,z1 of the border square
w = mcaworld.World(f"{SCR}/src/balrog")
print("loaded", len(w.chunks))
print("clean:", dict(clean.clean_world(w)))
Y1 = 120
def mknav():
    return nav.Nav(w, -208, -864, 111, -433, 0, Y1)
N = mknav()
ys = [y for y in N.stand_y(CX + 14, CZ) if y < 14]
vis = N.reach([(CX + 14, ys[0], CZ)])
print("reachable", vis.sum())

# ---- flood the low natural ground (hide-outs at the bottom of the ravines) --------------------------------
LVL = 8
natural = {"netherrack", "soul_sand", "soul_soil", "bedrock", "basalt", "smooth_basalt", "blackstone", "gravel",
           "nether_gold_ore", "nether_quartz_ore", "crimson_nylium", "warped_nylium", "magma_block", "glowstone",
           "nether_wart_block", "warped_wart_block", "shroomlight"}
box = N.box
yy, zz, xx = np.nonzero(vis)
lava = w.pal["minecraft:lava[level=0]"]
flooded = 0
cols = set()
for y, z, x in zip(yy, zz, xx):
    X, Z, Y = int(x) - 208, int(z) - 864, int(y)
    if Y > 7 or not (B[0] - 4 <= X <= B[2] + 4 and B[1] - 4 <= Z <= B[3] + 4):
        continue
    if math.hypot(X - CX, Z - CZ) < 27:
        continue
    if base(w.pal.names[box[y - 1, z, x]]) not in natural:
        continue
    cols.add((X, Z))
# grow by 1 so single-cell spurs next to flooded cells go too
grow = set(cols)
for (X, Z) in cols:
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            X2, Z2 = X + dx, Z + dz
            if math.hypot(X2 - CX, Z2 - CZ) < 27:
                continue
            # only if the column's top solid is natural and low
            for Y in range(2, 8):
                if w.get(X2, Y, Z2) != 0 and base(w.name(X2, Y, Z2)) in natural and w.get(X2, Y + 1, Z2) == 0:
                    grow.add((X2, Z2))
for (X, Z) in grow:
    top = None
    for Y in range(7, 0, -1):
        b = base(w.name(X, Y, Z))
        if b in ("air", "cave_air"):
            continue
        top = Y
        break
    if top is None:
        continue
    for Y in range(top + 1, LVL + 1):
        if w.get(X, Y, Z) == 0:
            w.set(X, Y, Z, lava)
            flooded += 1
print("flooded cells", flooded, "columns", len(grow))

# ---- centre: 10 pads on the disc, rocks -------------------------------------------------------------------
R = 17
pads = centre.ring_pads(CX, CZ, R, 10, 0)
for (px, pz, yaw) in pads:
    centre.build_pad(w, px, DISC_Y, pz, support="minecraft:stone_bricks")
rocks = centre.rock_clusters(w, CX, CZ, lambda x, z: DISC_Y, 10, 19.5, [(p[0], p[1]) for p in pads],
                             ["minecraft:blackstone", "minecraft:polished_blackstone", "minecraft:basalt", "minecraft:tuff", "minecraft:deepslate"],
                             9, seed=11, avoid=lambda x, z: math.hypot(x - CX, z - CZ) > 20)
print("rocks", len(rocks))

# ---- chest plan ------------------------------------------------------------------------------------------
N = mknav()
ys = [y for y in N.stand_y(CX + 14, CZ) if y < 14]
vis = N.reach([(CX + 14, ys[0], CZ)])
plan_src = chests.load_csv(f"{SURVEY}/balrog/chests.csv")
plan = []
dropped = collections.Counter()
def inb(x, z): return B[0] + 3 <= x <= B[2] - 3 and B[1] + 3 <= z <= B[3] - 3
def rch(x, y, z):
    for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
        for dy in (-1, 0, 1):
            t = (y + dy - N.y0, z + dz - N.z0, x + dx - N.x0)
            if 0 <= t[0] < N.NY and vis[t]:
                return True
    return False
import csv as _csv
for r_ in _csv.DictReader(open(f"{SURVEY}/balrog/existing_chests_dropped.csv")):
    if r_["reason"].startswith("outside"):
        plan_src.append((int(r_["x"]), int(r_["y"]), int(r_["z"]), "normal"))
for (x, y, z, tier) in plan_src:
    if not inb(x, z):
        dropped["outside"] += 1; continue
    if tier == "centre":
        plan.append((x, y, z, tier)); continue
    if math.hypot(x - CX, z - CZ) < 24:
        dropped["on disc"] += 1; continue
    if not chests.chest_cell_ok(w, x, y, z):
        dropped["cell"] += 1; continue
    if not rch(x, y, z):
        dropped["unreachable"] += 1; continue
    plan.append((x, y, z, tier))
print("plan kept", len(plan), dict(dropped))
added = chests.coverage_topup(w, N, vis, plan, (B[0] + 3, B[1] + 3, B[2] - 3, B[3] - 3), 18, min_gap=9)
removed = chests.remove_other_chests(w, {(x, y, z) for x, y, z, t in plan})
print("other chests removed", removed)
for (x, y, z, t) in plan:
    chests.place_chest(w, x, y, z)
cnt = collections.Counter(t for *_, t in plan)
print("chests", len(plan), dict(cnt))

sites = centre.crate_sites(N, vis, B, (CX, CZ), n_per_quad=4, rmin=30)
print("crate sites", len(sites))
w.spawn = (CX, DISC_Y + 1, CZ)
w.save(OUT, f"{SCR}/src/balrog/level.dat")
centre.write_map_yml(f"{OUT}/map.yml", "balrog", "Balrog", "Balrog by maxmar628 (adapted)", (CX, DISC_Y, CZ), HALF, False, 1, 255,
                     [(px, DISC_Y, pz, yaw) for px, pz, yaw in pads], plan, sites)
# render
im = render.topdown(w, B[0] - 8, B[1] - 8, B[2] + 8, B[3] + 8, ymin=0, ymax=60, scale=4)
ov = render.Overlay(im, B[0] - 8, B[1] - 8, 4)
for (x, y, z, t) in plan:
    ov.dot(x, z, {"centre": (255, 215, 0), "good": (200, 60, 255), "normal": (255, 255, 255)}[t], r=3)
for (px, pz, yaw) in pads:
    ov.rect(px - 2, pz - 2, px + 2, pz + 2, (0, 255, 255), 2)
for (x, y, z) in sites:
    ov.dot(x, z, (0, 255, 0), r=4)
ov.rect(B[0], B[1], B[2], B[3], (255, 0, 0), 3)
im.save(f"{SCR}/img/balrog_final.png")
print("done")

with open(f"{OUT}/map.yml", "a", newline="\n") as f:
    f.write("# start border 408 across; 2:00 wait, 5:00 shrink to 256 across (done at 7:00), then the global schedule\n")
    f.write("border_schedule:\n  - [120, 300, 256]\n")
