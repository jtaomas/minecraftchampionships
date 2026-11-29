import sys, os, collections, math, json
import numpy as np
import mcaworld, clean, nav, chests, centre, render
from mcaworld import base

SCR, OUT, SURVEY, SPEC = sys.argv[1:5]
os.makedirs(OUT, exist_ok=True)
CX, CZ, Y0 = -9, -3, 19
HALF = 192
B = (CX - HALF, CZ - HALF, CX + HALF - 1, CZ + HALF - 1)
w = mcaworld.World(f"{SCR}/src/winter_wonderland")
print("clean:", dict(clean.clean_world(w, keep_rails=True)))
tpl = json.load(open(f"{SPEC}/template.json"))
pal = json.load(open(f"{SPEC}/palettes.json"))["winter"]

# ---- centre: open the tree base, paste the mound (pool + 2 terraces + 12 chests), keep the tree as the landmark ----
air = w.pal["minecraft:air"]
cleared = 0
for dx in range(-9, 10):
    for dz in range(-9, 10):
        if math.hypot(dx, dz) > 8.6: continue
        for y in range(Y0 + 1, Y0 + 9):
            nm = base(w.name(CX + dx, y, CZ + dz))
            if nm == "air": continue
            if abs(dx) <= 3 and abs(dz) <= 3 and ("log" in nm or "wood" in nm): continue
            w.set(CX + dx, y, CZ + dz, air); cleared += 1
print("cleared", cleared)
centre_chests = centre.paste_mound(w, tpl, pal, CX, CZ, Y0, rmax=8.4)
print("centre chests", len(centre_chests))

R = 20
pads = centre.ring_pads(CX, CZ, R, 10, 0)
for (px, pz, yaw) in pads:
    centre.build_pad(w, px, Y0, pz, support="minecraft:quartz_block")
rocks = centre.rock_clusters(w, CX, CZ, lambda x, z: Y0, 11, 14.5, [(p[0], p[1]) for p in pads],
                             ["minecraft:stone", "minecraft:andesite", "minecraft:spruce_log[axis=y]", "minecraft:snow_block", "minecraft:cobblestone"],
                             5, seed=3, height=(1, 3))
rocks2 = centre.rock_clusters(w, CX, CZ, lambda x, z: Y0, 22, 23.5, [(p[0], p[1]) for p in pads],
                              ["minecraft:stone", "minecraft:andesite", "minecraft:snow_block"], 4, seed=9, height=(1, 2))
print("cover clusters", len(rocks) + len(rocks2))

NX0, NZ0, NX1, NZ1 = -250, -250, 250, 250
N = nav.Nav(w, NX0, NZ0, NX1, NZ1, 0, 90)
ys = [y for y in N.stand_y(CX + 12, CZ + 5) if y < 25]
print("seed", ys)
vis = N.reach([(CX + 12, ys[0], CZ + 5)])
print("reachable", vis.sum())
def inb(x, z): return B[0] + 3 <= x <= B[2] - 3 and B[1] + 3 <= z <= B[3] - 3
def rch(x, y, z):
    for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
        for dy in (-1, 0, 1):
            t = (y + dy - N.y0, z + dz - N.z0, x + dx - N.x0)
            if 0 <= t[0] < N.NY and 0 <= t[1] < N.NZ and 0 <= t[2] < N.NX and vis[t]:
                return True
    return False
plan = [(x, y, z, "centre") for (x, y, z) in centre_chests]
src = chests.load_csv(f"{SURVEY}/winter_wonderland/chests.csv")
dropped = collections.Counter()
for (x, y, z, tier) in src:
    if tier == "centre": continue
    if not inb(x, z): dropped["outside"] += 1; continue
    if math.hypot(x - CX, z - CZ) < 24: dropped["plaza"] += 1; continue
    if not chests.chest_cell_ok(w, x, y, z): dropped["cell"] += 1; continue
    if not rch(x, y, z): dropped["unreachable"] += 1; continue
    plan.append((x, y, z, tier))
print("plan kept", len(plan), dict(dropped))
BCX, BCZ = -9, -5
def basin(X, Y, Z):
    return (np.hypot(X - BCX, Z - BCZ) <= 178) & (Y <= 60)
chests.coverage_topup(w, N, vis, plan, (B[0] + 3, B[1] + 3, B[2] - 3, B[3] - 3), 21, min_gap=11, max_add=300, mask_fn=basin)
removed = chests.remove_other_chests(w, {(x, y, z) for x, y, z, t in plan})
for (x, y, z, t) in plan:
    if t == "centre": continue
    chests.place_chest(w, x, y, z)
print("chests", len(plan), dict(collections.Counter(t for *_, t in plan)))
sites = centre.crate_sites(N, vis, B, (CX, CZ), n_per_quad=4, rmin=30)
print("crate sites", len(sites))
w.spawn = (CX, Y0 + 1, CZ)
w.save(OUT, f"{SCR}/src/winter_wonderland/level.dat")
centre.write_map_yml(f"{OUT}/map.yml", "winter_wonderland", "Winter Wonderland", "Hive Winter Wonderland (adapted)", (CX, Y0, CZ), HALF, False, 1, 255,
                     [(px, Y0, pz, yaw) for px, pz, yaw in pads], plan, sites)
im = render.topdown(w, B[0] - 4, B[1] - 4, B[2] + 4, B[3] + 4, ymin=0, ymax=70, scale=3)
ov = render.Overlay(im, B[0] - 4, B[1] - 4, 3)
for (x, y, z, t) in plan:
    ov.dot(x, z, {"centre": (255, 215, 0), "good": (200, 60, 255), "normal": (255, 80, 80)}[t], r=3)
for (px, pz, yaw) in pads: ov.rect(px - 2, pz - 2, px + 2, pz + 2, (0, 255, 255), 2)
for (x, y, z) in sites: ov.dot(x, z, (0, 255, 0), r=4)
ov.rect(B[0], B[1], B[2], B[3], (255, 0, 0), 3)
im.save(f"{SCR}/img/ww_final.png")
print("done")
