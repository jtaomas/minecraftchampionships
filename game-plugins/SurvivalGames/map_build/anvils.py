"""Anvil + enchanting-table placement for the imported Survival Games maps (owner 2026-12-07).

Reproducible: reads each map's world + map.yml, picks ~20 anvils and ~5 enchanting tables on reachable, solid floor,
spread over the playable area (k-means over the reachable floor, one pick per cluster, indoor/outdoor mixed), writes
them back into map.yml (`anvils:` / `enchanting_tables:`) and renders previews/anvils_<map>.png.
The plugin places the blocks into the per-round world copy at round start (the template world is never changed).

Rules: reachable on foot from the spawn pads (nav.Nav BFS), solid full floor block, not water / ladder / rail, the
block and the one above free, not on or next to a spawn pad, not within 3 of a chest / crate landing site / cart,
does not split a walkway (the walkable cells around it stay one connected arc, at least 5 of the 8 walkable),
inside the border minus a margin, outside the spawn ring / cornucopia (pad ring + 4). Enchanting tables also: no bookshelf in the 7x7, y-1..y+2 box around it (vanilla
only counts the ring at distance 2, y 0..1), so they only offer the low (1-8) enchant levels.

Run from this folder:  python -P -E anvils.py <worlds dir> <previews dir> [map ids...]
"""
import math
import os
import re
import sys

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mcaworld import World, base  # noqa: E402
from nav import Nav
import render

N_ANVILS = 20
N_TABLES = 5
N_CRAFT = round(N_ANVILS * 1.5)   # owner 2026-12-15: crafting tables on the map, 1.5x as common as anvils
MARGIN = 10          # blocks inside the starting border
Y0, Y1 = -8, 160
PASSABLE_CELL = {"air", "cave_air", "short_grass", "grass", "snow", "fern", "dead_bush", "light"}
BAD_FLOOR_PARTS = ("stairs", "slab", "fence", "wall", "pane", "bars", "door", "trapdoor", "carpet", "sign", "bed",
                   "leaves", "chest", "rail", "lantern", "torch", "button", "ladder", "water", "lava", "air", "glass",
                   "ice", "snow", "scaffolding", "vine", "banner", "head", "skull", "candle", "pot", "cake", "lever",
                   "plate", "barrier", "anvil", "enchanting", "magma", "cactus", "campfire", "hopper", "cauldron",
                   "path", "farmland", "soul_sand", "honey", "slime", "chain", "grindstone", "lectern", "bell",
                   "dripleaf", "azalea", "moss_carpet", "brewing", "end_rod", "lightning", "sculk_sensor", "shrieker")
FLOOR_OK_EXACT = {"snow_block", "packed_ice", "blue_ice", "glass", "dirt_path", "grass_block"}


def floor_ok(name):
    b = base(name)
    if b in FLOOR_OK_EXACT:
        return True
    if b.endswith("_glass"):
        return True
    return not any(p in b for p in BAD_FLOOR_PARTS)


def parse_map_yml(path):
    txt = open(path, encoding="utf-8").read()
    m = re.search(r"^center:\s*\[(-?\d+),\s*(-?\d+),\s*(-?\d+)\]", txt, re.M)
    center = tuple(int(v) for v in m.groups())
    radius = int(re.search(r"^radius:\s*(\d+)", txt, re.M)[1])
    pads = [(int(a), int(b), int(c), int(h)) for a, b, c, h in
            re.findall(r"center: \[(-?\d+), (-?\d+), (-?\d+)\], half: (\d+)", txt)]
    chests = [(int(a), int(b), int(c)) for a, b, c in re.findall(r"- \{ pos: \[(-?\d+), (-?\d+), (-?\d+)\], tier:", txt)]
    sites = []
    sec = re.search(r"^crate_sites:\n((?:\s+- \[.*\]\n)+)", txt, re.M)
    if sec:
        sites = [(int(a), int(b), int(c)) for a, b, c in re.findall(r"\[(-?\d+), (-?\d+), (-?\d+)\]", sec[1])]
    carts = [(int(a), int(b), int(c)) for a, b, c in re.findall(r"- \{ pos: \[(-?\d+), (-?\d+), (-?\d+)\], push:", txt)]
    return txt, center, radius, pads, chests, sites, carts


def kmeans(pts, k, seed=7, iters=40):
    rng = np.random.default_rng(seed)
    cent = pts[rng.choice(len(pts), k, replace=False)].astype(float)
    for _ in range(iters):
        d = ((pts[:, None, :] - cent[None, :, :]) ** 2).sum(-1)
        lab = d.argmin(1)
        for j in range(k):
            sel = pts[lab == j]
            if len(sel):
                cent[j] = sel.mean(0)
    return cent


def existing(txt, key):
    m = re.search(r"^" + key + r":\n((?:\s+- \{.*\}\n?)+)", txt, re.M)
    if not m:
        return []
    out = []
    for line in m.group(1).splitlines():
        v = re.search(r"pos: \[(-?\d+), (-?\d+), (-?\d+)\]", line)
        f = re.search(r"facing: (\w+)", line)
        out.append(dict(x=int(v[1]), y=int(v[2]), z=int(v[3]), facing=f[1] if f else "north", roof=False, shelf=False))
    return out


def run(worlds_dir, previews_dir, mid, extra_seeds=None, keep_existing=False):
    """extra_seeds: walkable (x, y, z) cells to start the reach from as well (pixar: its spawn spots are on the dropper
    platform above the nav box, players land in the centre pool)."""
    folder = os.path.join(worlds_dir, mid)
    yml_path = os.path.join(folder, "map.yml")
    txt, (cx, cy, cz), radius, pads, chests, sites, carts = parse_map_yml(yml_path)
    w = World(folder)
    R = radius - MARGIN
    x0, z0, x1, z1 = cx - R, cz - R, cx + R, cz + R
    nav = Nav(w, x0, z0, x1, z1, Y0, Y1)
    seeds = []
    for (px, py, pz, h) in pads:
        for dx in range(-h, h + 1):
            for dz in range(-h, h + 1):
                seeds.append((px + dx, py + 1, pz + dz))
    seeds += list(extra_seeds or [])
    old_anvils, old_tables = existing(txt, "anvils"), existing(txt, "enchanting_tables")
    if keep_existing:   # the placed anvils/tables are reachable by definition: also seed the reach from them (pixar drop spawn)
        seeds += [(c["x"], c["y"], c["z"]) for c in old_anvils + old_tables]
    seeds = [s for s in seeds if Y0 <= s[1] <= Y1 and x0 <= s[0] <= x1 and z0 <= s[2] <= z1 and nav.S[nav.idx(*s)]]
    reach = nav.reach(seeds)
    names = w.pal.names
    box = nav.box
    NY, NZ, NX = box.shape

    # per palette id lookups
    cell_ok = np.array([base(n) in PASSABLE_CELL for n in names], bool)
    floor_good = np.array([floor_ok(n) for n in names], bool)
    is_shelf = np.array([base(n) == "bookshelf" for n in names], bool)
    is_rail = np.array(["rail" in base(n) for n in names], bool)
    is_door = np.array([base(n).endswith("_door") or base(n).endswith("_gate") for n in names], bool)

    cand = reach.copy()
    cand[0] = False
    cand &= cell_ok[box]
    below = np.zeros_like(cand)
    below[1:] = floor_good[box[:-1]]
    cand &= below
    cand &= ~nav.W
    # walkable (feet) at y, y+1 or y-1: used for the "does not split a path" ring test
    walk = reach.copy()
    walk3 = walk.copy()
    walk3[1:] |= walk[:-1]
    walk3[:-1] |= walk[1:]

    ys, zs, xs = np.nonzero(cand)
    ring = [(-1, -1), (0, -1), (1, -1), (1, 0), (1, 1), (0, 1), (-1, 1), (-1, 0)]
    pad_rects = [(px - h - 2, pz - h - 2, px + h + 2, pz + h + 2) for (px, py, pz, h) in pads]
    # the spawn ring + cornucopia rush area stays clear (pads and the run into the middle)
    keep_out_r = max(math.hypot(px - cx, pz - cz) + h for (px, py, pz, h) in pads) + 4 if pads else 0
    avoid = [(x, y, z, 3) for (x, y, z) in chests] + [(x, y, z, 4) for (x, y, z) in sites] + [(x, y, z, 3) for (x, y, z) in carts]
    avoid_arr = np.array([(a[0], a[1], a[2], a[3]) for a in avoid]) if avoid else np.zeros((0, 4))

    out = []
    for i in range(len(ys)):
        y, z, x = int(ys[i]), int(zs[i]), int(xs[i])
        if x < 2 or z < 2 or x >= NX - 2 or z >= NZ - 2 or y < 2 or y >= NY - 10:
            continue
        wx, wy, wz = x + x0, y + Y0, z + z0
        if math.hypot(wx - cx, wz - cz) <= keep_out_r:
            continue
        if any(a <= wx <= c and b <= wz <= d for (a, b, c, d) in pad_rects):
            continue
        if len(avoid_arr):
            dd = np.maximum(np.abs(avoid_arr[:, 0] - wx), np.abs(avoid_arr[:, 2] - wz))
            if ((dd <= avoid_arr[:, 3]) & (np.abs(avoid_arr[:, 1] - wy) <= 4)).any():
                continue
        flags = [bool(walk3[y, z + dz, x + dx]) for dx, dz in ring]
        n = sum(flags)
        if n < 5:
            continue
        trans = sum(1 for k in range(8) if flags[k] != flags[(k + 1) % 8])
        if trans > 2:
            continue
        # nothing in the 3x3 at feet level that is a door / gate / rail (entrances stay clear)
        nb = box[y, z - 1:z + 2, x - 1:x + 2]
        if is_door[nb].any() or is_rail[nb].any() or is_rail[box[y - 1, z - 1:z + 2, x - 1:x + 2]].any():
            continue
        wall = sum(1 for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1))
                   if not nav.P[y, z + dz, x + dx] and not walk3[y, z + dz, x + dx])
        roof = bool((~nav.P[y + 2:y + 10, z, x]).any())
        col = np.nonzero(reach[:, z, x])[0]
        ground = int(col.min()) if len(col) else y
        shelf = bool(is_shelf[box[max(0, y - 1):y + 3, z - 3:z + 4, x - 3:x + 4]].any())
        # facing: the anvil's long side along the wall, open side towards the walkable cells
        open_dirs = [(name, dx, dz) for name, dx, dz in (("north", 0, -1), ("south", 0, 1), ("west", -1, 0), ("east", 1, 0))
                     if walk3[y, z + dz, x + dx]]
        facing = "north"
        if open_dirs:
            # anvil[facing=north] has its long axis east-west; face along the free axis
            fx = sum(1 for o in open_dirs if o[1] != 0)
            fz = sum(1 for o in open_dirs if o[2] != 0)
            facing = "north" if fz >= fx else "east"
        out.append(dict(x=wx, y=wy, z=wz, wall=wall, roof=roof, above_ground=y - ground, shelf=shelf, facing=facing))
    print(mid, "candidates", len(out))
    pts = np.array([(c["x"], c["z"]) for c in out], float)

    def pick(k, pool_mask, avoid_pts, min_sep, seed, prefer_roof_alt=True):
        idx = np.nonzero(pool_mask)[0]
        P = pts[idx]
        cent = kmeans(P, k, seed=seed)
        # visit clusters in angle order around the centre so indoor/outdoor alternate around the map
        order = np.argsort(np.arctan2(cent[:, 1] - cz, cent[:, 0] - cx))
        chosen = []
        for n_i, j in enumerate(order):
            want_roof = (n_i % 2 == 0) if prefer_roof_alt else None
            d = np.hypot(P[:, 0] - cent[j, 0], P[:, 1] - cent[j, 1])
            best, bs = None, -1e9
            for t in np.argsort(d)[:600]:
                c = out[idx[t]]
                taken = chosen + avoid_pts
                if taken and min(math.hypot(c["x"] - o["x"], c["z"] - o["z"]) for o in taken) < min_sep:
                    continue
                s = -0.25 * d[t] + 1.5 * min(c["wall"], 2) - 0.35 * c["above_ground"]
                if want_roof is not None and c["roof"] == want_roof:
                    s += 3
                if s > bs:
                    best, bs = c, s
            if best is not None:
                chosen.append(best)
        return chosen

    all_mask = np.ones(len(out), bool)
    if keep_existing and old_anvils:
        anvils, tables = old_anvils, old_tables
    else:
        anvils = pick(N_ANVILS, all_mask, [], 16, seed=11)
        no_shelf = np.array([not c["shelf"] for c in out], bool)
        tables = pick(N_TABLES, no_shelf, anvils, 10, seed=23)
    crafting = pick(N_CRAFT, all_mask, anvils + tables, 10, seed=37)
    for c in tables:
        assert not c["shelf"]
    # recheck the vanilla bookshelf ring for every table straight from the world
    for c in tables:
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                for dy in range(-1, 3):
                    assert base(w.name(c["x"] + dx, c["y"] + dy, c["z"] + dz)) != "bookshelf", c
    print(mid, "crafting tables", len(crafting))
    print(mid, "anvils", len(anvils), "indoor", sum(c["roof"] for c in anvils),
          "| tables", len(tables), "indoor", sum(c["roof"] for c in tables))

    # ---- write map.yml (replace earlier sections) ----
    txt2 = re.sub(r"\n# anvils \+ enchanting tables.*\Z", "\n", txt, flags=re.S).rstrip("\n") + "\n"
    lines = ["# anvils + enchanting tables (owner 2026-12-07), generated by map_build/anvils.py; placed by the plugin at round start",
             "anvils:"]
    for c in anvils:
        lines.append(f"  - {{ pos: [{c['x']}, {c['y']}, {c['z']}], facing: {c['facing']} }}")
    lines.append("enchanting_tables:")
    for c in tables:
        lines.append(f"  - {{ pos: [{c['x']}, {c['y']}, {c['z']}] }}")
    lines.append("crafting_tables:   # owner 2026-12-15: found on the map instead of handed out")
    for c in crafting:
        lines.append(f"  - {{ pos: [{c['x']}, {c['y']}, {c['z']}] }}")
    open(yml_path, "w", encoding="utf-8", newline="\n").write(txt2 + "\n".join(lines) + "\n")

    # ---- preview ----
    S = 3
    Rb = radius
    bx0, bz0, bx1, bz1 = cx - Rb, cz - Rb, cx + Rb, cz + Rb
    im = render.topdown(w, bx0, bz0, bx1, bz1, ymin=Y0, ymax=Y1, scale=S)
    ov = render.Overlay(im, bx0, bz0, S)
    ov.rect(bx0, bz0, bx1, bz1, (255, 60, 60), 3)
    ov.rect(cx - 20, cz - 20, cx + 20, cz + 20, (255, 160, 0), 2)
    for (px, py, pz, h) in pads:
        ov.rect(px - h, pz - h, px + h, pz + h, (255, 255, 255), 1)
    for c in anvils:
        ov.dot(c["x"], c["z"], (40, 40, 40), r=7)
        ov.dot(c["x"], c["z"], (230, 230, 230) if c["roof"] else (150, 150, 150), r=4)
        ov.text(c["x"] + 3, c["z"] - 4, f"A{c['y']}", (255, 255, 255))
    for c in crafting:
        ov.dot(c["x"], c["z"], (40, 20, 0), r=7)
        ov.dot(c["x"], c["z"], (230, 150, 60), r=4)
    for c in tables:
        ov.dot(c["x"], c["z"], (20, 0, 40), r=8)
        ov.dot(c["x"], c["z"], (200, 60, 255), r=5)
        ov.text(c["x"] + 3, c["z"] - 4, f"E{c['y']}", (230, 170, 255))
    d = ov.d
    d.rectangle([4, 4, 380, 92], fill=(0, 0, 0))
    d.text((10, 8), f"{mid}: {len(anvils)} anvils, {len(tables)} ench. tables, {len(crafting)} crafting tables", fill=(255, 255, 255))
    d.text((10, 24), "grey dot = anvil (light = indoors), label A<y>", fill=(220, 220, 220))
    d.text((10, 38), "purple dot = enchanting table, label E<y>", fill=(230, 170, 255))
    d.text((10, 66), "orange dot = crafting table", fill=(230, 150, 60))
    d.text((10, 52), "red = start border, orange = Last Stand area, white = pads", fill=(255, 200, 120))
    os.makedirs(previews_dir, exist_ok=True)
    im.save(os.path.join(previews_dir, f"anvils_{mid}.png"))
    return anvils, tables


if __name__ == "__main__":
    wd, pd = sys.argv[1], sys.argv[2]
    ids = sys.argv[3:] or ["balrog", "imaginaerum", "winter_wonderland"]
    for mid in ids:
        a, t = run(wd, pd, mid, keep_existing=True)
        for c in a:
            print("  A", c)
        for c in t:
            print("  E", c)
