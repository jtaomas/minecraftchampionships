"""Disney Pixar Hunger Games -> imported Survival Games map `pixar`, faithful to the original (owner 2026-12-07).

Input: <SCR>/src/pixar = the legacy (1.8, numeric ids) world after
  1. legacy_prep.py on a copy (all entities dropped, command blocks / spawners / TNT / portals removed, stray chunk copies
     put back in their own region slots - 545 slots held copies of other chunks) and
  2. Paper 1.21.1 --forceUpgrade --eraseCache on that copy (vanilla data fixers: numeric ids -> block states, signs, ...).
Nothing from the archive is executed. Run from this folder:
  python -P -E build_pixar.py <SCR> <out world dir> <previews dir>

The map is kept as built: four 100x100 themed rooms (NW Finding Nemo, NE Toy Story, SW Monsters Inc, SE A Bug's Life)
inside 115-tall wool "sky" walls, joined only by the original walled hub (pool at 66, 60) and the original doors and
tunnels. No walls are opened. The original start is kept too: the round sky platform at y 166-193 above the hub with its
7x7 drop hole straight over the 3-deep pool. map.yml `spawn_mode: drop` puts the teams on spawn spots on that platform
(no team concrete); at GO they jump down the hole into the water (water cancels fall damage) and run out of the hub.
Removed: the credits / rules / fan-feedback signs on the platform (credit is kept in map.yml), mobs, item frames,
redstone, ender chests, the map's own enchanting tables, the sealed lava light on the platform; an invisible barrier rail
(y 171-176) runs round the platform rim so nobody walks off the edge instead of using the hole.
Our additions: chests (re-planned from the reachable floor), anvils + enchanting tables (anvils.py), border.
"""
import sys, os, io, collections, math, json
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
import nbtlib
import mcaworld, clean, nav, chests, centre, render
from mcaworld import base, Chunk

SCR, OUT, PREV = sys.argv[1:4]
os.makedirs(OUT, exist_ok=True)
CX, CZ, CY = 66, 60, 4          # middle of the divider cross / hub; hub floor surface (carpet) y 4
HALF = 104                      # outer walls at x -33 / 165, z -40 / 158 -> border just outside them
B = (CX - HALF, CZ - HALF, CX + HALF - 1, CZ + HALF - 1)
NAV_TOP = 130                   # walls end at 115; the platform (166+) is outside the walking nav
PLAT_Y = 170                    # top floor of the sky platform (players stand at 171)
HOLE = (66, 59)                 # centre of the 7x7 drop hole (x 63..69, z 56..62), straight above the pool
img = os.path.join(SCR, "img")
os.makedirs(img, exist_ok=True)

w = mcaworld.World(f"{SCR}/src/pixar")
print("loaded", len(w.chunks))

# ---- chunk window: border + 2 chunks; missing chunks inside it get a copy of a plain flat-grass chunk -------
cx0, cz0, cx1, cz1 = (B[0] >> 4) - 2, (B[1] >> 4) - 2, (B[2] >> 4) + 2, (B[3] >> 4) + 2
tpl = w.chunks.get((-15, -15))
assert tpl is not None
bio = io.BytesIO(); nbtlib.File(tpl.to_nbt()).write(bio); tpl_bytes = bio.getvalue()
for k in [k for k in w.chunks if not (cx0 <= k[0] <= cx1 and cz0 <= k[1] <= cz1)]:
    del w.chunks[k]
filled = []
for x in range(cx0, cx1 + 1):
    for z in range(cz0, cz1 + 1):
        if (x, z) in w.chunks:
            continue
        nb = nbtlib.File.parse(io.BytesIO(tpl_bytes))
        nb["xPos"], nb["zPos"] = nbtlib.Int(x), nbtlib.Int(z)
        nb["block_entities"] = nbtlib.List[nbtlib.Compound]([])
        ch = Chunk(nb, w.pal); ch.dirty = True
        w.chunks[(x, z)] = ch
        filled.append((x, z))
print("chunk window", (cx0, cz0, cx1, cz1), "chunks", len(w.chunks), "flat-filled", len(filled))

air = w.pal["minecraft:air"]
# ---- strip: platform signs (credits / rules / fan feedback), machinery, the map's own enchanting tables ---------
signs = 0
for k, be in list(w.block_entities()):
    if "sign" in str(be["id"]) and k[1] >= 160:
        w.set(*k, air); signs += 1
print("platform signs removed", signs)
print("clean:", dict(clean.clean_world(w)))
lava = 0
for ch in w.chunks.values():
    for sy, a in ch.secs.items():
        ids = [i for i, n in enumerate(w.pal.names) if base(n) == "lava"]
        m = np.isin(a, ids)
        if m.any():
            lava += int(m.sum()); a[m] = w.pal["minecraft:glowstone"]; ch.dirty = True
print("lava -> glowstone", lava)
ench = 0
for (cx_, cz_), ch in w.chunks.items():
    for sy, a in ch.secs.items():
        ids = [i for i, n in enumerate(w.pal.names) if base(n) == "enchanting_table"]
        m = np.isin(a, ids)
        if m.any():
            ench += int(m.sum()); a[m] = air; ch.dirty = True
    for k in [k for k, b in ch.be.items() if "enchanting" in str(b["id"])]:
        del ch.be[k]
print("map enchanting tables removed", ench)


def solid(x, y, z):
    b = base(w.name(x, y, z))
    return b not in ("air", "cave_air", "water", "light", "barrier") and not b.endswith("carpet")


def top_y(x, z, ymax=NAV_TOP):
    for y in range(ymax, -1, -1):
        if w.get(x, y, z) != 0:
            return y
    return -1


# ---- the drop: every hole column must fall clear into 3-deep water ---------------------------------------------
hole = [(x, z) for x in range(HOLE[0] - 4, HOLE[0] + 5) for z in range(HOLE[1] - 4, HOLE[1] + 5)
        if math.hypot(x - HOLE[0], z - HOLE[1]) < 4.5 and w.get(x, PLAT_Y, z) == 0 and w.get(x, 166, z) == 0]
for (x, z) in hole:
    assert all(w.get(x, y, z) == 0 for y in range(4, PLAT_Y + 4)), ("hole blocked", x, z)
    assert all(base(w.name(x, y, z)) == "water" for y in (1, 2, 3)), ("no 3-deep water under", x, z)
print("drop hole", len(hole), "columns, all fall clear from y", PLAT_Y + 1, "into 3-deep water (y 1-3)")

# ---- invisible rail round the platform rim ---------------------------------------------------------------------
PR = 34
plat = np.zeros((2 * PR + 1, 2 * PR + 1), bool)
for dx in range(-PR, PR + 1):
    for dz in range(-PR, PR + 1):
        plat[dz + PR, dx + PR] = w.get(HOLE[0] + dx, PLAT_Y, HOLE[1] + dz) != 0
rail = 0
barrier = w.pal["minecraft:barrier"]
for dx in range(-PR, PR + 1):
    for dz in range(-PR, PR + 1):
        if not plat[dz + PR, dx + PR] or math.hypot(dx, dz) < 8:
            continue
        edge = any(not (0 <= dz + PR + b_ <= 2 * PR and 0 <= dx + PR + a_ <= 2 * PR) or not plat[dz + PR + b_, dx + PR + a_]
                   for a_, b_ in ((1, 0), (-1, 0), (0, 1), (0, -1)))
        if not edge:
            continue
        for y in range(PLAT_Y + 1, PLAT_Y + 7):
            if w.get(HOLE[0] + dx, y, HOLE[1] + dz) == 0:
                w.set(HOLE[0] + dx, y, HOLE[1] + dz, barrier); rail += 1
print("platform rim barrier blocks", rail)

# ---- spawn spots on the platform: 10 spots on a ring of 9 around the hole, nothing in the way ---------------------
R = 9
def spot_ok(px, pz):
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            if not solid(px + dx, PLAT_Y, pz + dz):
                return False
            if any(w.get(px + dx, y, pz + dz) != 0 for y in (PLAT_Y + 1, PLAT_Y + 2)):
                return False
    return True
best = None
for a0 in range(0, 36):
    pads = centre.ring_pads(HOLE[0], HOLE[1], R, 10, a0)
    ok = sum(spot_ok(px, pz) for px, pz, _ in pads)
    if best is None or ok > best[0]:
        best = (ok, a0, pads)
print("spawn ring start angle", best[1], "spots clear", best[0], "/ 10")
assert best[0] == 10
pads = best[2]

# ---- reachability on foot from the pool (where everybody lands) -------------------------------------------------
NX0, NZ0, NX1, NZ1 = B[0] - 2, B[1] - 2, B[2] + 2, B[3] + 2
N = nav.Nav(w, NX0, NZ0, NX1, NZ1, 0, NAV_TOP)
land = [(x, 3, z) for (x, z) in hole]
vis = N.reach([s for s in land if N.S[N.idx(*s)]])
print("reachable cells", int(vis.sum()))
quad_seed = {"NW": (15, 10), "NE": (115, 10), "SW": (15, 110), "SE": (115, 110)}
for q, (x, z) in quad_seed.items():
    col = vis[:, z - N.z0, x - N.x0]
    print("  room", q, "floor at", (x, z), "reachable on foot from the pool:", bool(col[1:12].any()))
    assert col[1:12].any(), q


def inb(x, z): return B[0] + 3 <= x <= B[2] - 3 and B[1] + 3 <= z <= B[3] - 3


def rch(x, y, z):
    for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
        for dy in (-1, 0, 1):
            t = (y + dy - N.y0, z + dz - N.z0, x + dx - N.x0)
            if 0 <= t[0] < N.NY and 0 <= t[1] < N.NZ and 0 <= t[2] < N.NX and vis[t]:
                return True
    return False


def quad(x, z): return ("N" if z < CZ else "S") + ("W" if x < CX else "E")


def in_divider(x, z): return 65 <= x <= 67 or 58 <= z <= 60   # the 1-wide gaps inside the double walls


# ---- chests: keep the map's reachable chests, drop the rest, top up ------------------------------------------
chest_ids = {i for i, n in enumerate(w.pal.names) if base(n) == "chest"}
orig = []
for (cx_, cz_), ch in w.chunks.items():
    for sy, a in ch.secs.items():
        m = np.isin(a, list(chest_ids))
        for i in np.nonzero(m)[0]:
            orig.append((cx_ * 16 + (int(i) & 15), sy * 16 + (int(i) >> 8), cz_ * 16 + ((int(i) >> 4) & 15)))
print("map chests", len(orig))
HIDDEN = [(-11, 54, 140), (30, 103, 5), (123, 68, 58), (123, 93, 122)]   # the map's "hidden chest 1-4" prizes
plan = []
dropped = collections.Counter()
dropped_list = []
for (x, y, z) in sorted(orig):
    why = None
    if not inb(x, z): why = "outside"
    elif not chests.chest_cell_ok(w, x, y, z): why = "cell"
    elif not rch(x, y, z): why = "unreachable"
    if why:
        dropped[why] += 1; dropped_list.append((x, y, z, why)); continue
    plan.append((x, y, z, "normal"))
print("map chests kept", len(plan), "dropped", dict(dropped))
for d in dropped_list:
    print("   dropped", d)
kept_orig = len(plan)

# good tier: the hidden prize chests that are reachable + the highest / furthest chests, 5 per room
def gscore(c):
    x, y, z, t = c
    return (y - 4) * 1.5 + 0.25 * math.hypot(x - CX, z - CZ)
good = set()
for h in HIDDEN:
    for i, c in enumerate(plan):
        if c[:3] == h:
            good.add(i)
per_q = collections.Counter(quad(plan[i][0], plan[i][2]) for i in good)
for i in sorted(range(len(plan)), key=lambda i: -gscore(plan[i])):
    q = quad(plan[i][0], plan[i][2])
    if i in good or per_q[q] >= 5 or math.hypot(plan[i][0] - CX, plan[i][2] - CZ) < 40:
        continue
    if any(math.hypot(plan[i][0] - plan[j][0], plan[i][2] - plan[j][2]) < 14 for j in good):
        continue
    good.add(i); per_q[q] += 1
plan = [(x, y, z, "good" if i in good else t) for i, (x, y, z, t) in enumerate(plan)]
print("good tier", len(good), dict(per_q))

TOPUP_R = float(os.environ.get("PIXAR_TOPUP_R", "13"))
def cell_ok_new(x, y, z):   # no new chests in the landing hub or inside the wall gaps
    return math.hypot(x - CX, z - CZ) >= 13 and not in_divider(x, z)
chests.coverage_topup(w, N, vis, plan, (B[0] + 3, B[1] + 3, B[2] - 3, B[3] - 3), TOPUP_R, min_gap=8, max_add=200,
                      cell_filter=cell_ok_new, mask_fn=lambda X, Y, Z: Y <= 40)
removed = chests.remove_other_chests(w, {(x, y, z) for x, y, z, t in plan})
for (x, y, z, t) in plan:
    chests.place_chest(w, x, y, z)
    if (x, y, z) not in w.chunks[(x >> 4, z >> 4)].be:          # a few of the map's chests had no tile entity
        st_ = w.name(x, y, z)
        w.add_chest(x, y, z, st_.split("facing=")[1].split(",")[0].rstrip("]") if "facing=" in st_ else "north")
kept_pos = {(x, y, z) for x, y, z, t in plan}
for k, be in list(w.block_entities()):
    if "sign" in str(be["id"]) and "CONGRATULATIONS" in str(be.get("front_text", "")):
        if not any(abs(k[0] - p[0]) <= 3 and abs(k[1] - p[1]) <= 3 and abs(k[2] - p[2]) <= 3 for p in kept_pos):
            w.set(*k, air)
            print("hidden-chest sign removed (its chest is unreachable)", k)
qc = collections.Counter(quad(x, z) for x, y, z, t in plan)
print("chests", len(plan), dict(collections.Counter(t for *_, t in plan)), "by room", dict(qc), "other removed", removed)

sites = centre.crate_sites(N, vis, B, (CX, CZ), n_per_quad=4, rmin=30)
print("crate sites", len(sites))

# ---- Last Stand check: radius 20 around the centre -------------------------------------------------------------
ls_cols = ls_open = 0
for x in range(CX - 20, CX + 21):
    for z in range(CZ - 20, CZ + 21):
        ls_cols += 1
        if vis[:, z - N.z0, x - N.x0][1:10].any():
            ls_open += 1
print(f"last stand 41x41: {ls_open}/{ls_cols} columns walkable at ground level (walls of the hub and rooms stay)")

# ---- save ------------------------------------------------------------------------------------------------------
w.spawn = (pads[0][0], PLAT_Y + 1, pads[0][1])
w.save(OUT, f"{SCR}/src/pixar/level.dat")
f = nbtlib.load(os.path.join(OUT, "level.dat"))
gr = f["Data"]["GameRules"]
for k, v in {"mobGriefing": "false", "doMobSpawning": "false", "doFireTick": "false", "randomTickSpeed": "0",
             "spawnChunkRadius": "0", "doDaylightCycle": "false", "doWeatherCycle": "false"}.items():
    gr[k] = nbtlib.String(v)
f.save()
credit = ("Disney Pixar Hunger Games by CarvedPlum, Minigod951, Emzy255, AlwaysMeGaming5, Melmo Luvs You and iTzCraft (adapted)")
notes = ("Disney Pixar Hunger Games (2014-15). Helpers: antkiller2000, KJKi3ran, v Intence, SuperSteve5407, WashieCrafting,\n"
         "II R3L0ADZz II, lordfclouds, XxSPENCE SAFCxX. Built for the 'plastic' texture pack (not shipped; default textures).\n"
         "Adapted by map_build/build_pixar.py: legacy 1.8 world upgraded by Paper --forceUpgrade; layout as built (walls,\n"
         "hub, doors, tunnels unchanged); no cornucopia (owner). spawn_mode: drop = the pads are spawn spots on the original\n"
         f"sky platform (floor y {PLAT_Y}); at GO everyone jumps down the 7x7 hole (x 63..69, z 56..62) into the 3-deep pool.\n"
         "Platform credits / rules / feedback signs, mobs, item frames, redstone, ender chests, the map's own enchanting\n"
         f"tables removed; invisible barrier rail on the platform rim; {sum(1 for d in dropped_list if d[3] == 'unreachable')} "
         f"unreachable chests dropped (incl. {sum(1 for d in dropped_list if d[:3] in HIDDEN)} of the 4 parkour 'hidden chests'),\n"
         f"{kept_orig} of the map's chests kept, rest added. max_y 130 keeps coin-crate fallbacks off the sky platform.")
centre.write_map_yml(f"{OUT}/map.yml", "pixar", "Disney Pixar", credit, (CX, CY, CZ), HALF, False, 1, 130,
                     [(px, PLAT_Y, pz, yaw) for px, pz, yaw in pads], plan, sites, notes=notes)
txt = open(f"{OUT}/map.yml", encoding="utf-8").read()
txt = txt.replace("build_pads: false\n", "build_pads: false\nspawn_mode: drop\n", 1)
open(f"{OUT}/map.yml", "w", encoding="utf-8", newline="\n").write(
    txt + "# border: uses the global continuous schedule (start 208 across = just outside the outer walls)\n")
json.dump({"pads": pads, "kept_orig": kept_orig, "dropped": dropped_list, "hole": hole},
          open(os.path.join(img, "pixar_build.json"), "w"))
print("saved", OUT)

# ---- anvils + enchanting tables (same tool as the other three maps), then the previews ---------------------------
import anvils
anv, tables = anvils.run(os.path.dirname(os.path.abspath(OUT)), PREV, os.path.basename(os.path.abspath(OUT)), extra_seeds=land)
from PIL import Image, ImageDraw
w2 = mcaworld.World(OUT)
S_ = 4
M = 6
x0, z0, x1, z1 = B[0] - M, B[1] - M, B[2] + M, B[3] + M
im = render.topdown(w2, x0, z0, x1, z1, ymin=0, ymax=NAV_TOP, scale=S_)    # the ground, without the sky platform
ov = render.Overlay(im, x0, z0, S_)
ov.rect(B[0], B[1], B[2], B[3], (255, 40, 40), 4)                                   # start border
ov.rect(CX - 20, CZ - 20, CX + 20, CZ + 20, (255, 160, 0), 3)                        # Last Stand (radius 20)
for (x, z) in hole:
    ov.rect(x, z, x, z, (0, 160, 255), 1)
for (px, pz, yaw) in pads:
    ov.rect(px - 1, pz - 1, px + 1, pz + 1, (0, 255, 255), 2)
for (x, y, z) in sites:
    ov.dot(x, z, (0, 220, 0), r=6)
for (x, y, z, t) in plan:
    ov.dot(x, z, (200, 60, 255) if t == "good" else (255, 255, 255), r=4)
for c in anv:
    ov.dot(c["x"], c["z"], (30, 30, 30), r=7); ov.dot(c["x"], c["z"], (150, 150, 150), r=4)
for c in tables:
    ov.dot(c["x"], c["z"], (20, 0, 40), r=8); ov.dot(c["x"], c["z"], (255, 60, 200), r=5)
BAND = 130
full = Image.new("RGB", (im.width, im.height + BAND), (0, 0, 0))
full.paste(im, (0, BAND))
im = full
d = ImageDraw.Draw(im)
L = [(f"pixar (Disney Pixar Hunger Games, original layout): {len(plan)} chests ({sum(t == 'good' for *_, t in plan)} good)", (255, 255, 255)),
     (f"chests by room NW {qc['NW']}  NE {qc['NE']}  SW {qc['SW']}  SE {qc['SE']}; white = chest, purple = GOOD", (255, 255, 255)),
     (f"cyan = 10 spawn spots on the sky platform (y {PLAT_Y + 1}, not drawn), blue = drop hole over the pool", (120, 230, 255)),
     (f"grey dot = anvil ({len(anv)}), pink dot = enchanting table ({len(tables)}), green = crate site", (220, 220, 220)),
     ("no wall changes: rooms joined by the original hub doors and tunnels", (255, 255, 120)),
     (f"red = start border (radius {HALF}, centre {CX},{CZ}), orange = Last Stand (radius 20)", (255, 160, 100))]
for i, (t, c) in enumerate(L):
    d.text((12, 10 + 19 * i), t, fill=c)
os.makedirs(PREV, exist_ok=True)
im.save(os.path.join(PREV, "pixar_import.png"))

# side views through the hole: x-section (z = 59) and z-section (x = 66), ground to the platform top
SS = 4
a = render.side(w2, "x", 61, HOLE[0] - 40, HOLE[0] + 40, 0, 196, SS)
b = render.side(w2, "z", 68, HOLE[1] - 40, HOLE[1] + 40, 0, 196, SS)
sv = Image.new("RGB", (a.width + b.width + 30, a.height + 60), (255, 255, 255))
sv.paste(a, (0, 60)); sv.paste(b, (a.width + 30, 60))
d = ImageDraw.Draw(sv)
d.text((8, 6), f"pixar dropper: section along x at z=61 (left) and along z at x=68 (right), both through the hole, y 0-196", fill=(0, 0, 0))
d.text((8, 22), f"spawn spots on the platform floor y {PLAT_Y} (stand {PLAT_Y + 1}); hole x 63..69 z 56..62; pool water y 1-3", fill=(0, 0, 0))
d.text((8, 38), "barrier rail on the rim is invisible (not drawn); red ticks = y 171 and y 3", fill=(160, 0, 0))
for img_, ox in ((a, 0), (b, a.width + 30)):
    for yy in (PLAT_Y + 1, 3):
        py = 60 + (196 - yy) * SS
        d.line([ox, py, ox + 12, py], fill=(255, 0, 0), width=2)
        d.line([ox + img_.width - 12, py, ox + img_.width, py], fill=(255, 0, 0), width=2)
sv.save(os.path.join(PREV, "pixar_dropper_side.png"))
print("previews", os.path.join(PREV, "pixar_import.png"), os.path.join(PREV, "pixar_dropper_side.png"))
