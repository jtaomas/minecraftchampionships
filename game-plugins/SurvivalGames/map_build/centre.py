"""Pads, rock/cover decoration, crate sites and map.yml writing."""
import math
import random

import numpy as np

from mcaworld import base


def ring_pads(cx, cz, r, n=10, start_deg=0.0):
    out = []
    for k in range(n):
        a = math.radians(start_deg + 360.0 * k / n)
        px = int(round(cx + r * math.cos(a)))
        pz = int(round(cz + r * math.sin(a)))
        yaw = math.degrees(math.atan2(-(cx - px), cz - pz))
        out.append((px, pz, round(yaw, 1)))
    return out


def build_pad(w, px, y, pz, block="minecraft:light_gray_concrete", half=2, clear=5, support="minecraft:stone_bricks"):
    """Pad surface block at y (5x5). Clears y+1..y+clear and supports the underside."""
    bid = w.pal[block]
    air = w.pal["minecraft:air"]
    sup = w.pal[support]
    for dx in range(-half - 1, half + 2):
        for dz in range(-half - 1, half + 2):
            x, z = px + dx, pz + dz
            edge = abs(dx) > half or abs(dz) > half
            if edge:
                # apron: only clear obstructions, no concrete
                for yy in range(y + 1, y + clear + 1):
                    if w.get(x, yy, z) != 0:
                        w.set(x, yy, z, air)
                continue
            w.set(x, y, z, bid)
            for yy in range(y + 1, y + clear + 1):
                if w.get(x, yy, z) != 0:
                    w.set(x, yy, z, air)
            for yy in range(y - 1, y - 14, -1):
                nm = w.name(x, yy, z)
                b = base(nm)
                if b in ("air", "cave_air", "lava", "water") or "slab" in b or "carpet" in b:
                    w.set(x, yy, z, sup)
                else:
                    break


def rock_clusters(w, cx, cz, ground_fn, r_in, r_out, pads, blocks, n, seed, avoid=lambda x, z: False, height=(1, 3)):
    """Scatter small rock heaps (2-4 blocks) between pads. ground_fn(x,z) -> y of the surface block (stand on y+1)."""
    rnd = random.Random(seed)
    placed = []
    tries = 0
    air = w.pal["minecraft:air"]
    while len(placed) < n and tries < n * 80:
        tries += 1
        a = rnd.random() * 2 * math.pi
        r = rnd.uniform(r_in, r_out)
        x = int(round(cx + r * math.cos(a)))
        z = int(round(cz + r * math.sin(a)))
        if any(abs(x - px) <= 4 and abs(z - pz) <= 4 for px, pz in pads):
            continue
        if any(math.hypot(x - qx, z - qz) < 6 for qx, qz in placed):
            continue
        if avoid(x, z):
            continue
        placed.append((x, z))
        gy = ground_fn(x, z)
        if gy is None:
            continue
        h0 = rnd.randint(*height)
        for dx in range(-1, 2):
            for dz in range(-1, 2):
                if abs(dx) + abs(dz) == 2 and rnd.random() < 0.6:
                    continue
                g = ground_fn(x + dx, z + dz)
                if g is None:
                    continue
                hh = max(1, h0 - (abs(dx) + abs(dz)) + rnd.randint(0, 1))
                for k in range(1, hh + 1):
                    if w.get(x + dx, g + k, z + dz) in (0,) or base(w.name(x + dx, g + k, z + dz)) in ("air", "short_grass", "snow", "tall_grass"):
                        w.set(x + dx, g + k, z + dz, w.pal[rnd.choice(blocks)])
    return placed


def crate_sites(N, vis, bounds, centre, n_per_quad=4, rmin=26, margin=14, seed=7, spacing=28):
    """Reachable flat 3x3 sites with 4 clear blocks above, spread over the four quadrants."""
    x0, z0, x1, z1 = bounds
    cx, cz = centre
    S = N.S
    ys, zs, xs = np.nonzero(vis)
    cand = []
    P, F = N.P, N.F
    for y, z, x in zip(ys, zs, xs):
        X, Z, Y = int(x) + N.x0, int(z) + N.z0, int(y) + N.y0
        if not (x0 + margin <= X <= x1 - margin and z0 + margin <= Z <= z1 - margin):
            continue
        if math.hypot(X - cx, Z - cz) < rmin:
            continue
        if y < 2 or y + 5 >= N.NY or x < 2 or z < 2 or x + 2 >= N.NX or z + 2 >= N.NZ:
            continue
        sl = (slice(y, y + 5), slice(z - 1, z + 2), slice(x - 1, x + 2))
        if not P[sl].all():
            continue
        fl = F[y - 1, z - 1:z + 2, x - 1:x + 2]
        if not fl.all():
            continue
        cand.append((X, Y, Z))
    rnd = random.Random(seed)
    rnd.shuffle(cand)
    chosen = []
    quad = {0: [], 1: [], 2: [], 3: []}
    for (X, Y, Z) in cand:
        q = (1 if X >= cx else 0) + (2 if Z >= cz else 0)
        if len(quad[q]) >= n_per_quad:
            continue
        if any(math.hypot(X - a, Z - c) < spacing for a, b, c in chosen):
            continue
        chosen.append((X, Y, Z))
        quad[q].append((X, Y, Z))
    return chosen


def write_map_yml(path, mid, name, credit, centre, radius, boat, min_y, max_y, pads, chests, sites, notes=""):
    """pads: list of (px,y,pz,yaw); chests: list of (x,y,z,tier)."""
    L = []
    L.append("schema: 2")
    L.append(f"id: {mid}")
    L.append(f'name: "{name}"')
    L.append(f'credit: "{credit}"')
    L.append(f"center: [{centre[0]}, {centre[1]}, {centre[2]}]")
    L.append(f"radius: {radius}")
    L.append(f"boat: {'true' if boat else 'false'}")
    L.append(f"min_y: {min_y}")
    L.append(f"max_y: {max_y}")
    L.append("build_pads: false")
    if notes:
        for ln in notes.strip().splitlines():
            L.append("# " + ln)
    L.append("pads:")
    for i, (px, y, pz, yaw) in enumerate(pads):
        L.append(f"  - {{ slot: {i}, center: [{px}, {y}, {pz}], half: 2, y: {y}, yaw: {yaw} }}")
    L.append("chests:")
    for (x, y, z, t) in chests:
        L.append(f"  - {{ pos: [{x}, {y}, {z}], tier: {t} }}")
    L.append("crate_sites:")
    for (x, y, z) in sites:
        L.append(f"  - [{x}, {y}, {z}]")
    open(path, "w", newline="\n").write("\n".join(L) + "\n")


def paste_mound(w, tpl, pal_tokens, cx, cz, y0, rmax=8.4, skip=None, keep_logs_r=2):
    """Paste the template's mound (pool, rim, two terraces, stairs, 12 centre chests) without the obelisk.
    tpl: template.json dict; pal_tokens: palettes.json[map]. Origin (0,0,0)=top surface block of the rim -> world (cx, y0, cz).
    Returns list of chest (x,y,z) with tier centre."""
    pal = tpl["palette"]
    out_chests = []
    for (tx, ty, tz, pi) in tpl["blocks"]:
        if math.hypot(tx, tz) > rmax or ty > 5 or ty < -3:
            continue
        if abs(tx) <= 1 and abs(tz) <= 1 and ty >= 5:
            continue
        name = pal[pi]
        if name.startswith("#"):
            if name.startswith("#CHEST_BASE"):
                name = "minecraft:white_concrete"
            elif name.startswith("#PAD_BASE"):
                continue
            else:
                props = name[len("#CHEST"):]
                x, y, z = cx + tx, y0 + ty, cz + tz
                w.add_chest(x, y, z, props.split("facing=")[1].split(",")[0])
                out_chests.append((x, y, z))
                continue
        elif name.startswith("$"):
            tok = name[1:].split("[")[0]
            if tok in ("GROUND_TOP", "GROUND_ALT", "GROUND_ACCENT", "GROUND_SUB", "BUSH", "STUMP", "ROCK_A", "ROCK_B", "CROWN", "CROWN_TOP", "SHAFT"):
                continue
            suffix = name[1 + len(tok):]
            blk = pal_tokens[tok]
            if suffix:
                blk = blk.split("[")[0] + suffix
            name = blk
        x, y, z = cx + tx, y0 + ty, cz + tz
        if abs(tx) <= keep_logs_r and abs(tz) <= keep_logs_r and "log" in base(w.name(x, y, z)):
            continue
        if skip and skip(x, y, z):
            continue
        w.set(x, y, z, name)
    return out_chests
