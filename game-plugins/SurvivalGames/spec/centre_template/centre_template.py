#!/usr/bin/env python3
"""
SG centre template generator (design only; nothing here touches a world).

Coordinates: x east, z south, y up. (0,0,0) = the surface block of the mound rim / ring base level.
"y = 0" is the TOP SOLID BLOCK of the base level; things stand on y = 1.
Run:  python -I centre_template.py   -> template.json, layout.json, palettes.json, metrics.json, mcmi/*.mcmi.gz
"""
import json, math, random, gzip, struct, os

OUT = os.path.dirname(os.path.abspath(__file__))
R_FOOT = 30          # template footprint radius (cells with centre distance <= 30)
PAD_R = 20           # ring radius (pad centre)
N_PADS = 10
SEED = 1707

# ---------------------------------------------------------------- palette
TOKENS_DEFAULT = {
    "GROUND_TOP": "minecraft:coarse_dirt",
    "GROUND_ALT": "minecraft:dirt",
    "GROUND_ACCENT": "minecraft:grass_block[snowy=false]",
    "GROUND_SUB": "minecraft:dirt",
    "ROCK_A": "minecraft:diorite",
    "ROCK_B": "minecraft:andesite",
    "STUMP": "minecraft:dark_oak_log[axis=y]",
    "BUSH": "minecraft:oak_leaves[persistent=true,distance=1]",
    "POOL_FLOOR": "minecraft:smooth_stone",
    "POOL_LIQ": "minecraft:water[level=0]",
    "RIM": "minecraft:polished_andesite",
    "MOUND_1": "minecraft:stone_bricks",
    "MOUND_2": "minecraft:smooth_stone",
    "STAIR": "minecraft:stone_brick_stairs",
    "SHAFT": "minecraft:stone_bricks",
    "TRIM": "minecraft:polished_andesite",
    "CROWN": "minecraft:sea_lantern",
    "CROWN_TOP": "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]",
}
FIXED = {   # not swappable
    "PAD_BASE": "minecraft:light_gray_concrete",   # game recolours to the team concrete at start
    "CHEST_BASE": "minecraft:white_concrete",      # contrasting base under every centre chest (MAP_SPEC 3.3)
}
LOD = "minecraft:lightning_rod[facing=up,powered=false,waterlogged=false]"
PALETTES = {
    "default": {},
    # NOTE: colours are proposals chosen without seeing each map's ground at the final centre; owner/builder to confirm.
    "balrog": {   # dark fantasy: blackstone / deepslate / basalt, ember crown
        "GROUND_TOP": "minecraft:blackstone", "GROUND_ALT": "minecraft:basalt[axis=y]",
        "GROUND_ACCENT": "minecraft:gravel", "GROUND_SUB": "minecraft:blackstone",
        "ROCK_A": "minecraft:tuff", "ROCK_B": "minecraft:smooth_basalt",
        "STUMP": "minecraft:dark_oak_log[axis=y]", "BUSH": "minecraft:azalea_leaves[persistent=true,distance=1]",
        "POOL_FLOOR": "minecraft:deepslate_tiles", "POOL_LIQ": "minecraft:water[level=0]",
        "RIM": "minecraft:polished_blackstone_bricks", "MOUND_1": "minecraft:deepslate_bricks",
        "MOUND_2": "minecraft:polished_deepslate", "STAIR": "minecraft:deepslate_brick_stairs",
        "SHAFT": "minecraft:deepslate_tiles", "TRIM": "minecraft:chiseled_polished_blackstone",
        "CROWN": "minecraft:shroomlight", "CROWN_TOP": LOD,
    },
    "imaginaerum": {   # whimsical theme park: grass + white/blue candy stone (no pad-colour concrete)
        "GROUND_TOP": "minecraft:grass_block[snowy=false]", "GROUND_ALT": "minecraft:coarse_dirt",
        "GROUND_ACCENT": "minecraft:moss_block", "GROUND_SUB": "minecraft:dirt",
        "ROCK_A": "minecraft:calcite", "ROCK_B": "minecraft:smooth_quartz",
        "STUMP": "minecraft:birch_log[axis=y]", "BUSH": "minecraft:flowering_azalea_leaves[persistent=true,distance=1]",
        "POOL_FLOOR": "minecraft:smooth_quartz", "POOL_LIQ": "minecraft:water[level=0]",
        "RIM": "minecraft:quartz_bricks", "MOUND_1": "minecraft:smooth_quartz",
        "MOUND_2": "minecraft:quartz_bricks", "STAIR": "minecraft:quartz_stairs",
        "SHAFT": "minecraft:quartz_pillar[axis=y]", "TRIM": "minecraft:blue_terracotta",
        "CROWN": "minecraft:sea_lantern", "CROWN_TOP": LOD,
    },
    "winter": {   # Hive Winter Wonderland: snow, spruce, stone-brick village well
        "GROUND_TOP": "minecraft:snow_block", "GROUND_ALT": "minecraft:podzol[snowy=false]",
        "GROUND_ACCENT": "minecraft:gravel", "GROUND_SUB": "minecraft:dirt",
        "ROCK_A": "minecraft:stone", "ROCK_B": "minecraft:andesite",
        "STUMP": "minecraft:spruce_log[axis=y]", "BUSH": "minecraft:spruce_leaves[persistent=true,distance=1]",
        "POOL_FLOOR": "minecraft:stone_bricks", "POOL_LIQ": "minecraft:water[level=0]",
        "RIM": "minecraft:stone_bricks", "MOUND_1": "minecraft:spruce_planks",
        "MOUND_2": "minecraft:stripped_spruce_log[axis=y]", "STAIR": "minecraft:spruce_stairs",
        "SHAFT": "minecraft:stripped_spruce_log[axis=y]", "TRIM": "minecraft:stone_bricks",
        "CROWN": "minecraft:sea_lantern", "CROWN_TOP": LOD,
    },
}

# ---------------------------------------------------------------- helpers
rng = random.Random(SEED)

def dist(x, z): return math.hypot(x, z)

def vnoise(seed, scale):
    r = random.Random(seed)
    lat = {}
    def g(i, j):
        if (i, j) not in lat: lat[(i, j)] = r.uniform(-1, 1)
        return lat[(i, j)]
    def f(x, z):
        fx, fz = x / scale, z / scale
        i, j = math.floor(fx), math.floor(fz)
        tx, tz = fx - i, fz - j
        tx = tx * tx * (3 - 2 * tx); tz = tz * tz * (3 - 2 * tz)
        a = g(i, j) * (1 - tx) + g(i + 1, j) * tx
        b = g(i, j + 1) * (1 - tx) + g(i + 1, j + 1) * tx
        return a * (1 - tz) + b * tz
    return f

# ---------------------------------------------------------------- layout: pads
PAD_ANGLES = [36 * i for i in range(N_PADS)]                  # degrees, 0 = +x (east), toward +z (south)
RING_Y = 3                                                    # pad ring terrace is 3 above the mound rim (bowl)
PAD_DY = [0, 1, -1, 0, 1, 0, -1, 1, 0, -1]                    # pad surface height vs. ring terrace (gentle, fair)
pads = []
for i, a in enumerate(PAD_ANGLES):
    px = round(PAD_R * math.cos(math.radians(a))); pz = round(PAD_R * math.sin(math.radians(a)))
    yaw = math.degrees(math.atan2(-(0 - px), 0 - pz))         # same formula as TeamPads.construct
    yaw = ((yaw + 180) % 360) - 180
    pads.append(dict(index=i, angle_deg=a, cx=px, cz=pz, y=RING_Y + PAD_DY[i], half=2, yaw=round(yaw, 1),
                     dist=round(dist(px, pz), 2)))
PAD_CELLS = {}
for p in pads:
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            PAD_CELLS[(p["cx"] + dx, p["cz"] + dz)] = p
def pad_cheb(x, z):
    """Chebyshev distance from (x,z) to the nearest pad square (0 inside)"""
    return min(max(abs(x - p["cx"]) - 2, abs(z - p["cz"]) - 2, 0) for p in pads)
def nearest_pad(x, z):
    return min(pads, key=lambda p: max(abs(x - p["cx"]), abs(z - p["cz"])))

# ---------------------------------------------------------------- mound definition (radial profile)
RIM_OUT, RIM_IN, POOL_IN = 7.2, 6.2, 4.5          # rim 6.2..7.2, pool 4.5..6.2
T1_R, T2_R = 4.5, 3.0
def mound_kind(x, z):
    r = dist(x, z)
    if r > RIM_OUT: return None
    ax, az = abs(x), abs(z)
    cardinal = (az <= 1 and ax > 1) or (ax <= 1 and az > 1)     # 3-wide stair/bridge strips on the 4 axes
    if r > RIM_IN: return "rim"
    if r > POOL_IN: return "bridge" if cardinal else "pool"
    if r > T2_R: return "t1"
    return "t2"

# ---------------------------------------------------------------- heightfield
CELLS = [(x, z) for x in range(-R_FOOT - 2, R_FOOT + 3) for z in range(-R_FOOT - 2, R_FOOT + 3)
         if dist(x, z) <= R_FOOT]
n1, n2 = vnoise(11, 7.0), vnoise(23, 3.5)
def gap_angle(k): return 18 + 36 * k
RAVINES = [2, 5, 8]          # V-ravines in these gaps (between pads)
MESAS = [1, 4, 6, 9]         # stepped mesas
BIG_ROCKS = [0, 3, 7]        # big rock heaps
def ravine_depth(x, z):
    r = dist(x, z)
    if r < 12.5: return 0
    best = 0
    for k in RAVINES:
        t = math.radians(gap_angle(k))
        d = abs(-math.sin(t) * x + math.cos(t) * z)
        along = math.cos(t) * x + math.sin(t) * z
        if along < 13: continue
        depth = max(0.0, 3.5 - d)
        if along < 17: depth *= (along - 13) / 4.0
        best = max(best, depth)
    return best
def mesa_height(x, z):
    best = 0
    for k in MESAS:
        t = math.radians(gap_angle(k))
        mx, mz = 24 * math.cos(t), 24 * math.sin(t)
        d = dist(x - mx, z - mz)
        if d <= 1.6: best = max(best, 3)
        elif d <= 2.6: best = max(best, 2)
        elif d <= 3.6: best = max(best, 1)
    return best

H = {}
fixed = set()
for (x, z) in CELLS:
    mk = mound_kind(x, z)
    if mk is not None:
        fixed.add((x, z)); H[(x, z)] = {"rim": 0, "bridge": 0, "pool": -1, "t1": 2, "t2": 4}[mk]; continue
    if (x, z) in PAD_CELLS:
        fixed.add((x, z)); H[(x, z)] = PAD_CELLS[(x, z)]["y"]; continue
    r = dist(x, z)
    if pad_cheb(x, z) == 1:                      # 1-cell apron around every pad, flat at pad height
        fixed.add((x, z)); H[(x, z)] = nearest_pad(x, z)["y"]; continue
    nv = 1.5 * n1(x, z)
    bowl = 0 if r <= 9 else min(RING_Y, (int(r) - 8 + 1) // 2)
    w = min(1.0, max(0.0, (r - 12.0) / 4.0))
    H[(x, z)] = bowl + round(nv * w) + (mesa_height(x, z) if r > 12 else 0) - round(ravine_depth(x, z))
for _ in range(2):                                # mode filter: remove single-cell speckle
    new_h = {}
    for (x, z) in CELLS:
        if (x, z) in fixed: continue
        vals = [H[(x + dx, z + dz)] for dx in (-1, 0, 1) for dz in (-1, 0, 1) if (x + dx, z + dz) in H]
        new_h[(x, z)] = max(set(vals), key=lambda v: (vals.count(v), v == H[(x, z)]))
    H.update(new_h)
for it in range(200):                             # slope limit: neighbouring cells differ by <= 1
    changed = False
    for (x, z) in CELLS:
        if (x, z) in fixed: continue
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            n = (x + dx, z + dz)
            if n not in H: continue
            v = H[(x, z)]
            if v > H[n] + 1: H[(x, z)] = H[n] + 1; changed = True
            elif v < H[n] - 1: H[(x, z)] = H[n] - 1; changed = True
    if not changed: break

# ---------------------------------------------------------------- blocks
blocks = {}
def put(x, y, z, entry): blocks[(x, y, z)] = entry
cover_cells = {}

sub_n = vnoise(77, 4.0); acc_n = vnoise(91, 2.5)
for (x, z) in CELLS:
    h = H[(x, z)]
    mk = mound_kind(x, z)
    if mk in ("rim", "bridge"):
        put(x, h, z, "$RIM"); put(x, h - 1, z, "$RIM"); put(x, h - 2, z, "$RIM")
    elif mk == "pool":
        put(x, h, z, "$POOL_FLOOR"); put(x, h - 1, z, "$RIM"); put(x, h - 2, z, "$RIM"); put(x, 0, z, "$POOL_LIQ")
    elif mk == "t1":
        for yy in (h, h - 1, h - 2): put(x, yy, z, "$MOUND_1")
    elif mk == "t2":
        for yy in (h, h - 1, h - 2, h - 3): put(x, yy, z, "$MOUND_2")
    elif (x, z) in PAD_CELLS:
        put(x, h, z, "#PAD_BASE"); put(x, h - 1, z, "$GROUND_SUB"); put(x, h - 2, z, "$GROUND_SUB")
    else:
        v = sub_n(x, z); a = acc_n(x, z)
        top = "$GROUND_TOP"
        if a > 0.62: top = "$GROUND_ACCENT"
        elif v > 0.25: top = "$GROUND_ALT"
        if pad_cheb(x, z) == 1: top = "$GROUND_TOP"
        put(x, h, z, top); put(x, h - 1, z, "$GROUND_SUB"); put(x, h - 2, z, "$GROUND_SUB")

def facing_towards_centre(x, z):
    if abs(x) >= abs(z): return "west" if x > 0 else "east"
    return "north" if z > 0 else "south"
def place_stairs(axis_dist, y):
    for s in (1, -1):
        for lat in (-1, 0, 1):
            for (x, z) in ((s * axis_dist, lat), (lat, s * axis_dist)):
                put(x, y, z, "$STAIR[facing=%s,half=bottom,shape=straight]" % facing_towards_centre(x, z))
place_stairs(5, 1)   # ground/bridge (y0) -> stair y1 -> T1 edge at axis distance 4 (y2)
place_stairs(3, 3)   # T1 (y2) -> stair y3 -> T2 (y4)

# chests (12): 4 on the rim (ground), 4 on T1 (mid, +2), 4 on T2 (top, +4); all on the diagonals
chests = []
def add_chest(x, z, level, facing):
    y = H[(x, z)] + 1
    put(x, y - 1, z, "#CHEST_BASE")
    put(x, y, z, "#CHEST[facing=%s,type=single,waterlogged=false]" % facing)
    chests.append(dict(x=x, y=y, z=z, level=level, facing=facing, tier="centre"))
for sx in (1, -1):
    for sz in (1, -1):
        add_chest(5 * sx, 5 * sz, "ground", "east" if sx > 0 else "west")
        add_chest(3 * sx, 3 * sz, "mid", "south" if sz > 0 else "north")
        add_chest(2 * sx, 2 * sz, "top", "east" if sx > 0 else "west")

# landmark ("fountain obelisk") rises from the T2 top (y4). Top block y = 33.
def landmark():
    for y in range(5, 21):                       # y5..20: 3x3 shaft, trim bands at 5/12/20, trim corners low
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                ent = "$SHAFT"
                if y in (5, 12, 20): ent = "$TRIM"
                if y < 10 and abs(dx) == 1 and abs(dz) == 1: ent = "$TRIM"
                put(dx, y, dz, ent)
    for y in range(21, 27):                      # y21..26: plus-shaped section
        for (dx, dz) in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
            put(dx, y, dz, "$TRIM" if y in (21, 26) else "$SHAFT")
    for y in range(27, 32):                      # y27..31: 1x1 mast, collar at 29
        put(0, y, 0, "$TRIM" if y == 29 else "$SHAFT")
        if y == 29:
            for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1)): put(dx, y, dz, "$TRIM")
    for (dx, dz) in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)): put(dx, 32, dz, "$CROWN")
    put(0, 33, 0, "$CROWN_TOP")
landmark()
LANDMARK_TOP_Y = 33

# cover: rocks / stumps / bushes ---------------------------------------------------------------------
def in_lane(x, z):
    for p in pads:
        L = math.hypot(p["cx"], p["cz"]); ux, uz = p["cx"] / L, p["cz"] / L
        along = x * ux + z * uz; perp = abs(-x * uz + z * ux)
        if 8 <= along <= L and perp <= 2.0: return True
    return False
def free_for_cover(x, z):
    if (x, z) not in H or (x, z) in fixed: return False
    if dist(x, z) < 10.5 or dist(x, z) > R_FOOT - 0.5: return False
    if pad_cheb(x, z) <= 2: return False
    if in_lane(x, z): return False
    if ravine_depth(x, z) >= 1.5: return False
    if (x, z) in cover_cells: return False
    return True
def cluster(cx, cz, kind, size, maxh):
    cells = [(cx, cz)]; seen = {(cx, cz)}; tries = 0
    while len(cells) < size and tries < 200:
        tries += 1
        bx, bz = rng.choice(cells)
        dx, dz = rng.choice(((1, 0), (-1, 0), (0, 1), (0, -1)))
        c = (bx + dx, bz + dz)
        if c in seen: continue
        seen.add(c); cells.append(c)
    cells = [c for c in cells if free_for_cover(*c)]
    for (x, z) in cells:
        d = dist(x - cx, z - cz)
        hgt = max(1, min(maxh, int(round(maxh - d * 0.9 + rng.uniform(-0.8, 0.8)))))
        if kind == "rock":
            for k in range(1, hgt + 1): put(x, H[(x, z)] + k, z, "$ROCK_A" if rng.random() < 0.55 else "$ROCK_B")
        elif kind == "stump":
            for k in range(1, hgt + 1): put(x, H[(x, z)] + k, z, "$STUMP")
        elif kind == "bush":
            hgt = min(hgt, 2)
            for k in range(1, hgt + 1): put(x, H[(x, z)] + k, z, "$BUSH")
        cover_cells[(x, z)] = H[(x, z)] + hgt
def polar(r, a): return round(r * math.cos(math.radians(a))), round(r * math.sin(math.radians(a)))
for k in BIG_ROCKS:
    cluster(*polar(19.5, gap_angle(k)), "rock", 9, 5)
for k in MESAS:
    cluster(*polar(24, gap_angle(k)), "bush", 3, 2)
    cluster(*polar(21.5, gap_angle(k)), "rock", 4, 3)
for k in RAVINES:
    cluster(*polar(27, gap_angle(k) + 9), "rock", 5, 3)
    cluster(*polar(14, gap_angle(k) - 10), "stump", 3, 3)
for i, p in enumerate(pads):                      # one cover cluster behind every pad
    a = p["angle_deg"] + (9 if i % 2 == 0 else -9)
    cluster(*polar(27.5, a), "rock" if i % 2 == 0 else "stump", 6 if i % 2 == 0 else 4, 4 if i % 2 == 0 else 3)
for k in range(10):                                # tall blockers at r=11.8 in every gap: they cut the +-3 chords across the bowl
    cluster(*polar(11.8, gap_angle(k)), "rock" if k % 2 == 0 else "stump", 4, 5 if k % 2 == 0 else 4)
for _ in range(60):                                # scattered low bushes
    cx, cz = polar(rng.uniform(10, 29), rng.uniform(0, 360))
    if free_for_cover(cx, cz) and free_for_cover(cx + 1, cz): cluster(cx, cz, "bush", 2, 1)

# ---------------------------------------------------------------- palette index + output
entries = sorted(set(blocks.values()))
idx = {e: i for i, e in enumerate(entries)}
blist = [[x, y, z, idx[e]] for (x, y, z), e in sorted(blocks.items(), key=lambda kv: (kv[0][1], kv[0][0], kv[0][2]))]

slots = []
for p in pads:
    for (ox, oz) in ((-1, -1), (1, -1), (-1, 1), (1, 1)):
        slots.append(dict(pad=p["index"], x=p["cx"] + ox + 0.5, y=p["y"] + 1.0, z=p["cz"] + oz + 0.5, yaw=p["yaw"]))

def resolve(entry, tokens):
    if entry.startswith("$"):
        name = entry[1:]; extra = ""
        if "[" in name: name, extra = name.split("[", 1); extra = extra.rstrip("]")
        base = tokens[name]
        if extra:
            if "[" in base:
                b, props = base.split("[", 1)
                merged = dict(kv.split("=") for kv in props.rstrip("]").split(","))
                merged.update(dict(kv.split("=") for kv in extra.split(",")))
                return b + "[" + ",".join("%s=%s" % kv for kv in merged.items()) + "]"
            return base + "[" + extra + "]"
        return base
    if entry.startswith("#CHEST"): return "minecraft:chest" + entry[len("#CHEST"):]
    return FIXED[entry[1:]]

tmpl = dict(
    format="mcc-sg-centre-template", version=1,
    origin="(0,0,0) = top surface block of the mound rim / ring base level; y=0 blocks are the walking surface",
    axes="x east, z south, y up; angle 0 = +x, increasing toward +z",
    footprint=dict(shape="circle", radius=R_FOOT, y_min=-3, y_max=LANDMARK_TOP_Y,
                   note="blocks only exist inside the radius; anything beyond is the host map"),
    paste_rules=dict(
        clear=dict(radius=R_FOOT + 4, y_min=-3, y_max=LANDMARK_TOP_Y + 8, to="air",
                   note="remove every natural/map block (trees, builds, water) in this cylinder first"),
        fill_below=dict(token="GROUND_SUB", from_y=-3, down_to="first natural solid, max 12 deep"),
        blend=dict(from_radius=R_FOOT, to_radius=R_FOOT + 12,
                   note="re-grade host terrain so neighbouring columns differ by <= 1 block"),
    ),
    tokens=TOKENS_DEFAULT, fixed=FIXED, palette=entries, blocks=blist,
)
layout = dict(
    origin=tmpl["origin"], ring_radius=PAD_R, pads=pads, slots=slots, chests=chests,
    mound=dict(radius=7, rim_outer_r=RIM_OUT, pool_r=[POOL_IN, RIM_IN], t1_r=T1_R, t2_r=T2_R,
               heights=dict(rim=0, t1=2, t2=4), landmark_top_y=LANDMARK_TOP_Y),
    last_stand_box_half=26,
)
json.dump(tmpl, open(os.path.join(OUT, "template.json"), "w"), separators=(",", ":"))
json.dump(layout, open(os.path.join(OUT, "layout.json"), "w"), indent=1)
pal_out = {}
for name, over in PALETTES.items():
    t = dict(TOKENS_DEFAULT); t.update(over); pal_out[name] = t
json.dump(pal_out, open(os.path.join(OUT, "palettes.json"), "w"), indent=1)

# mcmi export: same container as the BattleBox imported-arena loader (MCMI, int version 1, int palette size,
# UTF block states, int block count, then short x,y,z + int palette index). |x|,|z| <= 32 < 48.
os.makedirs(os.path.join(OUT, "mcmi"), exist_ok=True)
def write_mcmi(name, tokens):
    states = sorted({resolve(e, tokens) for e in entries})
    sidx = {s: i for i, s in enumerate(states)}
    out = bytearray(b"MCMI") + struct.pack(">ii", 1, len(states))
    for s in states:
        b = s.encode(); out += struct.pack(">H", len(b)) + b
    out += struct.pack(">i", len(blist))
    for x, y, z, i in blist:
        out += struct.pack(">hhhi", x, y, z, sidx[resolve(entries[i], tokens)])
    with gzip.open(os.path.join(OUT, "mcmi", "centre_%s.mcmi.gz" % name), "wb") as f: f.write(bytes(out))
for name, t in pal_out.items(): write_mcmi(name, t)

# ---------------------------------------------------------------- metrics (for the README)
TOP = {}
for (x, y, z), e in blocks.items():
    if e.startswith("$POOL_LIQ"): continue
    if (x, z) not in TOP or y > TOP[(x, z)]: TOP[(x, z)] = y
def los(p, q):
    ax, ay, az = p["cx"] + .5, p["y"] + 2.6, p["cz"] + .5
    bx, by, bz = q["cx"] + .5, q["y"] + 2.6, q["cz"] + .5
    L = math.hypot(bx - ax, bz - az); n = int(L / 0.25)
    for s in range(1, n):
        t = s / n; x = ax + (bx - ax) * t; z = az + (bz - az) * t; y = ay + (by - ay) * t
        c = (math.floor(x), math.floor(z))
        if c in PAD_CELLS: continue
        if TOP.get(c, -9) + 1 > y: return False
    return True
vis = [[q["index"] for q in pads if q is not p and los(p, q)] for p in pads]
def stand(c): return TOP.get(c, -9) + 1
def walk_nbrs(c):
    x, z = c
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        n = (x + dx, z + dz)
        if n not in TOP: continue
        up = stand(n) - stand(c)
        if up <= 1 and up >= -3: yield n
def reach(start):
    seen = {start}; q = [start]
    while q:
        c = q.pop()
        for n in walk_nbrs(c):
            if n not in seen: seen.add(n); q.append(n)
    return seen
bad = []
for p in pads:
    seen = reach((p["cx"], p["cz"]))
    for ch in chests:
        near = [(ch["x"] + dx, ch["z"] + dz) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))]
        if not any(c in seen and abs(stand(c) - ch["y"]) <= 1 for c in near): bad.append((p["index"], ch["x"], ch["z"]))
box = [c for c in CELLS if abs(c[0]) <= 26 and abs(c[1]) <= 26]
walk = [c for c in box if c not in cover_cells]
off3 = [c for c in walk if abs(H[c] - RING_Y) >= 3]
off2 = [c for c in walk if abs(H[c] - RING_Y) >= 2]
metrics = dict(
    cells=len(CELLS), blocks=len(blist), palette_entries=len(entries),
    ring_y=RING_Y, pad_dist=[p["dist"] for p in pads], pad_y=[p["y"] for p in pads],
    pad_los_visible_count=[len(v) for v in vis], pad_los=vis,
    unreachable_pad_chest_pairs=bad,
    box_walkable=len(walk), box_off3_pct=round(100 * len(off3) / len(walk), 1),
    box_off2_pct=round(100 * len(off2) / len(walk), 1),
    cover_cells_in_box=sum(1 for c in box if c in cover_cells), height_min=min(H.values()), height_max=max(H.values()),
    max_step=max(abs(H[c] - H[n]) for c in CELLS for n in ((c[0] + 1, c[1]), (c[0], c[1] + 1)) if n in H),
    chests=len(chests), landmark_top_y=LANDMARK_TOP_Y,
)
json.dump(metrics, open(os.path.join(OUT, "metrics.json"), "w"), indent=1)
print(json.dumps(metrics))
