"""Imaginaerum track repair: remove the train-car prop, re-lay every broken piece with 1:1 slopes, reroute the SE hill."""
import rails
from mcaworld import base

LANES = {"outer": dict(top_z=376, east_x=1201, bot_z=660, west_x=947),
         "inner": dict(top_z=378, east_x=1199, bot_z=658, west_x=949)}

def fix_track(w, log=print):
    air = w.pal["minecraft:air"]
    # A: train-car prop (3 x 7 x 2 between the lanes) + anything on the lanes z467-473
    n = 0
    for x in range(945, 952):
        for z in range(467, 474):
            for y in range(8, 13):
                if w.get(x, y, z) != 0:
                    w.set(x, y, z, air); n += 1
    log("train car blocks removed:", n)
    for L in LANES.values():
        wx = L["west_x"]
        hs = {z: 9 for z in range(466, 475)}
        rails.lay_axis(w, "z", wx, 467, 473, hs)
    # B: outer lane x955 at y36
    rails.lay_axis(w, "x", 376, 955, 955, {954: 36, 955: 36, 956: 36})
    for name, L in LANES.items():
        z = L["top_z"]
        # C: re-lay x967..976 as one 1:1 descent from the flat y36 run to the existing diagonal at (976,27)
        rails.remove_rails_in(w, 968, 976, z, z, 25, 37)
        rails.lay_axis(w, "x", z, 967, 976, {x: 36 - (x - 967) for x in range(966, 978)} | {966: 36, 977: 26})
        # D/E: one 1:1 descent from (1064,14) to (1073,5), existing flat y5 from 1074
        rails.remove_rails_in(w, 1065, 1073, z, z, 4, 15)
        hs = {x: 14 - (x - 1064) for x in range(1064, 1074)}; hs[1074] = 5
        rails.lay_axis(w, "x", z, 1065, 1073, hs)
        # F: one 1:1 climb from (1089,9) to (1105,25)
        rails.remove_rails_in(w, 1090, 1104, z, z, 8, 26)
        hs = {x: 9 + (x - 1089) for x in range(1089, 1106)}
        rails.lay_axis(w, "x", z, 1089, 1104, hs)
    # G: east side, SE hill removed, flat y32 to the corner then west along the bottom, 1:1 down to (1137,29)
    rails.remove_rails_in(w, 1193, 1203, 583, 663, 20, 70)       # east side climb + corner stairs (both lanes)
    rails.remove_rails_in(w, 1138, 1203, 654, 663, 20, 70)       # bottom run on the hill + steep wool ramp
    for name, L in LANES.items():
        ex, bz = L["east_x"], L["bot_z"]
        hs = {z: 32 for z in range(582, bz)}
        rails.lay_axis(w, "z", ex, 583, bz - 1, hs)
        for k in range(1, 4):
            w.set(ex, 32 + k, bz, air)
        w.set(ex, 32 - 1, bz, w.pal["minecraft:purple_wool"])
        w.set(ex, 32, bz, "minecraft:rail[shape=north_west,waterlogged=false]")
        hs = {x: 32 for x in range(1141, ex)}
        hs.update({1137: 29, 1138: 29, 1139: 30, 1140: 31, 1141: 32})
        rails.lay_axis(w, "x", bz, 1138, ex - 1, hs)

def power_up(w, log=print):
    """purple-wool-bedded rails -> powered rails on redstone blocks (curves stay normal rails)."""
    import numpy as np
    x0, z0, x1, z1 = w.bounds()
    R = rails.scan_rails(w, x0, z0, x1, z1, 0, 120)
    rb = w.pal["minecraft:redstone_block"]
    n_pow = n_curve = 0
    for (x, y, z), shape in R.items():
        under = base(w.name(x, y - 1, z))
        if under not in ("purple_wool", "redstone_block"):
            continue
        w.set(x, y - 1, z, rb)
        if shape in ("north_south", "east_west") or shape.startswith("ascending"):
            w.set(x, y, z, f"minecraft:powered_rail[powered=true,shape={shape},waterlogged=false]")
            n_pow += 1
        else:
            n_curve += 1
    log("powered rails", n_pow, "curves", n_curve)


# stations: (name, axis, outer, inner, pos, y, out_sign, push)   axis 'z' = lane runs along z at x=outer/inner
STATIONS = [
    ("S1 west", "z", 947, 949, 455, 9, -1, (0, -1)),
    ("S2 east", "z", 1201, 1199, 500, 32, +1, (0, 1)),
    ("S3 south", "x", 660, 658, 1170, 32, +1, (-1, 0)),
    ("S4 west high", "z", 948, 950, 600, 30, -1, (0, -1)),
    ("S5 north", "x", 376, 378, 1125, 25, -1, (1, 0)),
]

def build_stations(w, log=print):
    air = w.pal["minecraft:air"]
    plank = w.pal["minecraft:spruce_planks"]
    log_ = w.pal["minecraft:stripped_spruce_log"]
    carts = []
    for (name, axis, outer, inner, pos, y, out, push) in STATIONS:
        def cell(a, d):   # a: along-lane, d: across (signed distance from outer lane, outward positive)
            if axis == "z":
                return (outer + out * d, a)
            return (a, outer + out * d)
        if y > 9:
            floor_y = y - 1
            # platform: between the lanes (1 strip), then outward 1..3
            span = range(pos - 3, pos + 4)
            across = [-1] + [1, 2, 3]
            if abs(outer - inner) == 2:
                across = [-1] + [1, 2, 3]
            for a in span:
                for d in across:
                    x, z = cell(a, d)
                    for k in range(0, 4):
                        w.set(x, y + k, z, air)
                    w.set(x, floor_y, z, plank)
            # ladder shaft at d=4 with a support column at d=5
            for yy in range(8, y + 1):
                lx, lz = cell(pos, 4)
                px, pz = cell(pos, 5)
                w.set(px, yy, pz, log_)
                if axis == "z":
                    facing = "west" if out > 0 else "east"
                else:
                    facing = "north" if out > 0 else "south"
                w.set(lx, yy, lz, f"minecraft:ladder[facing={facing},waterlogged=false]")
            px, pz = cell(pos, 5)
            w.set(px, y + 1, pz, log_)
            lx, lz = cell(pos, 4)
            for k in range(1, 4):
                if w.get(lx, y + k, lz) != 0 and "ladder" not in w.name(lx, y + k, lz):
                    w.set(lx, y + k, lz, air)
        for lane in (outer, inner):
            if axis == "z":
                carts.append((lane, y, pos, push))
            else:
                carts.append((pos, y, lane, push))
        log(name, "station built")
    return carts
