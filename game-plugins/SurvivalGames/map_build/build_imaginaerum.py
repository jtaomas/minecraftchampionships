import sys, os, collections, math, json
import numpy as np
import mcaworld, clean, nav, chests, centre, render, rails, imag_rails
from mcaworld import base

SCR, OUT, SURVEY, SPEC = sys.argv[1:5]
os.makedirs(OUT, exist_ok=True)
CX, CZ, FLOOR_Y = 1076, 515, 7
HALF = 156
B = (CX - HALF, CZ - HALF, CX + HALF - 1, CZ + HALF - 1)
w = mcaworld.World(f"{SCR}/src/imaginaerum")
print("clean:", dict(clean.clean_world(w, keep_rails=True)))
imag_rails.fix_track(w)
imag_rails.power_up(w)
carts = imag_rails.build_stations(w)

# ---- centre: MCC-style mound (pool, two terraces, 12 chests) around the circus pole, then the pad ring ----
tpl = json.load(open(f"{SPEC}/template.json"))
tpal = json.load(open(f"{SPEC}/palettes.json"))["imaginaerum"]
air = w.pal["minecraft:air"]
for dx in range(-9, 10):
    for dz in range(-9, 10):
        if math.hypot(dx, dz) > 8.6 or (dx == 0 and dz == 0): continue
        for y in range(FLOOR_Y + 1, FLOOR_Y + 8):
            if w.get(CX + dx, y, CZ + dz) != 0: w.set(CX + dx, y, CZ + dz, air)
centre_chests = centre.paste_mound(w, tpl, tpal, CX, CZ, FLOOR_Y, rmax=8.4)
print("mound chests", len(centre_chests))
R = 17
pads = centre.ring_pads(CX, CZ, R, 10, 0)
for (px, pz, yaw) in pads:
    centre.build_pad(w, px, FLOOR_Y, pz, support="minecraft:dirt")
cover = ["minecraft:hay_block", "minecraft:red_terracotta", "minecraft:white_terracotta", "minecraft:spruce_planks", "minecraft:red_wool"]
rocks = centre.rock_clusters(w, CX, CZ, lambda x, z: FLOOR_Y, 9.5, 20, [(p[0], p[1]) for p in pads], cover, 9, seed=5,
                             height=(1, 2))
print("cover clusters", len(rocks))
# existing high chests (pillar/tent) are not in the plan -> removed below

NX0, NZ0, NX1, NZ1 = 920, 360, 1239, 679
N = nav.Nav(w, NX0, NZ0, NX1, NZ1, 0, 75)
ys = N.stand_y(CX + 10, CZ)
print("seed stand y", ys)
vis = N.reach([(CX + 10, [y for y in ys if y < 12][0], CZ)])
print("reachable", vis.sum())
plan_src = chests.load_csv(f"{SURVEY}/imaginaerum/chests.csv")
def inb(x, z): return B[0] + 3 <= x <= B[2] - 3 and B[1] + 3 <= z <= B[3] - 3
def rch(x, y, z):
    for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
        for dy in (-1, 0, 1):
            t = (y + dy - N.y0, z + dz - N.z0, x + dx - N.x0)
            if 0 <= t[0] < N.NY and 0 <= t[1] < N.NZ and 0 <= t[2] < N.NX and vis[t]:
                return True
    return False
dropped = collections.Counter()
plan = [(x, y, z, "centre") for (x, y, z) in centre_chests]
for (x, y, z, tier) in plan_src:
    if tier == "centre":
        continue
    if not inb(x, z): dropped["outside"] += 1; continue
    if math.hypot(x - CX, z - CZ) < 24: dropped["circus"] += 1; continue
    if not chests.chest_cell_ok(w, x, y, z): dropped["cell"] += 1; continue
    if not rch(x, y, z): dropped["unreachable"] += 1; continue
    plan.append((x, y, z, tier))
print("plan kept", len(plan), dict(dropped))
chests.coverage_topup(w, N, vis, plan, (B[0] + 3, B[1] + 3, B[2] - 3, B[3] - 3), 22, min_gap=10, max_add=200)
removed = chests.remove_other_chests(w, {(x, y, z) for x, y, z, t in plan})
print("other chests removed", removed)
for (x, y, z, t) in plan:
    chests.place_chest(w, x, y, z)
print("chests", len(plan), dict(collections.Counter(t for *_, t in plan)))
sites = centre.crate_sites(N, vis, B, (CX, CZ), n_per_quad=4, rmin=30)
print("crate sites", len(sites))
w.spawn = (CX, FLOOR_Y + 1, CZ)
w.save(OUT, f"{SCR}/src/imaginaerum/level.dat")
yml = f"{OUT}/map.yml"
centre.write_map_yml(yml, "imaginaerum", "Imaginaerum", "Imaginaerum by WHEREDRAG0NRULES (adapted)", (CX, FLOOR_Y, CZ), HALF, False, 1, 255,
                     [(px, FLOOR_Y, pz, yaw) for px, pz, yaw in pads], plan, sites)
with open(yml, "a", newline="\n") as f:
    f.write("carts:\n")
    for (x, y, z, push) in carts:
        f.write(f"  - {{ pos: [{x}, {y}, {z}], push: [{push[0]}, {push[1]}] }}\n")
im = render.topdown(w, B[0] - 6, B[1] - 6, B[2] + 6, B[3] + 6, ymin=0, ymax=45, scale=3)
ov = render.Overlay(im, B[0] - 6, B[1] - 6, 3)
for (x, y, z, t) in plan:
    ov.dot(x, z, {"centre": (255, 215, 0), "good": (200, 60, 255), "normal": (255, 255, 255)}[t], r=3)
for (px, pz, yaw) in pads: ov.rect(px - 2, pz - 2, px + 2, pz + 2, (0, 255, 255), 2)
for (x, y, z) in sites: ov.dot(x, z, (0, 255, 0), r=4)
for (x, y, z, p) in carts: ov.dot(x, z, (255, 0, 0), r=3)
ov.rect(B[0], B[1], B[2], B[3], (255, 0, 0), 3)
im.save(f"{SCR}/img/imag_final.png")
print("done")
