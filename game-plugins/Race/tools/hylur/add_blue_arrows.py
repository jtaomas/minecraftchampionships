"""Blue-ice direction arrows along the WHOLE course of an ice-boat race map (owner 2026-12-07).

Chevrons (">" pointing along the travel direction) are inlaid INTO the lane's ice surface: only the top ice block of a column is swapped
(ice / packed_ice -> blue_ice), same level, so no bumps; air, drops, water, decoration, glass and anything with a block over it are never
touched. Blue ice is also faster than packed ice (slipperiness 0.989 vs 0.98), so the owner gets the speed too.
 - spacing: every STEP_STRAIGHT blocks on straights, every STEP_CORNER blocks from ~30 blocks before a bend through it (into-the-turn cue)
 - size: follows the measured width of the ice lane at each arrow (half-width = lane/2 - 1.2, 2..6), centred on the lane (not on the route line)
 - on stretches that are already blue ice (Rainforest Run is ~2/3 blue) a blue arrow would be invisible, so there the arrow is packed ice
   (the contrast colour; decided per arrow from the lane under it)
 - clear zones: the start grid (+barrier) and the last FINISH_CLEAR blocks before the finish line get none
 - re-runnable: every swapped cell is logged with its original block in out/<id>_arrows.json; a run first restores the cells of the previous
   run, then places the arrows again (use --fresh right after the map was regenerated from scratch, so a stale log is ignored)

python -E -P add_blue_arrows.py <map_dir> hylur <build.json> [--also <dir> ...] [--fresh]
python -E -P add_blue_arrows.py <map_dir> path <path.json> --y 0 --start-s 34 --end-s 1458 --exclude x1,z1,x2,z2 [--also <dir>] [--fresh]
  hylur: route = centre_world/y_course/y_measured of out/<id>_build.json (world coords, origin in the json)
  path:  route = icepath.py waypoints (x, z, y, s) already in the map's local coordinates
"""
import sys, os, re, json, math, gzip
import numpy as np
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "tsf"))
from mcmi_edit import Mcmi

BLUE, PACKED = "minecraft:blue_ice", "minecraft:packed_ice"
ICE = {"minecraft:ice", PACKED, BLUE}
NONSOLID = re.compile(r"air$|light$|short_grass|^grass$|fern|flower|allium|orchid|bluet|tulip|daisy|poppy|dandelion|"
                      r"cornflower|rose|vine|torch|carpet|lily|sapling|bush|button|sign|banner|rail|snow\[|kelp|seagrass|"
                      r"cobweb|tripwire|string|lichen|roots|sprouts|petals|water|lava|bubble|structure_void|barrier")
STEP_STRAIGHT, STEP_CORNER, FINISH_CLEAR = 16.0, 11.0, 14.0
CORNER_RAD, LOOKAHEAD = 0.30, 24
NOTE = "# owner 2026-12-07: blue-ice arrows along the whole course (every %d blocks, every %d through and before bends), pointing the way (blue ice is faster than packed ice; on stretches that are already blue ice the arrow is packed ice for contrast). Script: game-plugins/Race/tools/hylur/add_blue_arrows.py"

a = sys.argv[1:]
def flag(n):
    if n in a: a.remove(n); return True
    return False
def opt(n, d=None, multi=False):
    out = []
    while n in a:
        i = a.index(n); out.append(a[i + 1]); del a[i:i + 2]
    return (out if multi else (out[-1] if out else d))
FRESH = flag("--fresh"); ALSO = opt("--also", multi=True)
Y0 = opt("--y"); S_START = opt("--start-s"); S_END = opt("--end-s"); EXCL = [list(map(float, e.split(","))) for e in opt("--exclude", multi=True)]
MAPDIR, MODE, SRC = a[0], a[1], a[2]
M = Mcmi(os.path.join(MAPDIR, "blocks.mcmi.gz"))

# ------------------------------------------------------------------ route (local x, z), y hint, s
if MODE == "hylur":
    J = json.load(open(SRC)); O = J["origin"]; MID = J["id"]
    C = np.array(J["centre_world"], float) - np.array([O[0], O[2]])
    YH = np.array([ym if ym > 0 else yc for ym, yc in zip(J["y_measured"], J["y_course"])], float) - O[1]
    s_start = J["start_s"] + 22; s_end = J["finish_s"] - FINISH_CLEAR
    excl = [[J["start_box"][0] - 4, J["start_box"][2] - 4, J["start_box"][3] + 4, J["start_box"][5] + 4]]
else:
    P = json.load(open(SRC)); MID = re.sub(r"\W+", "_", os.path.basename(os.path.normpath(MAPDIR)))
    C = np.array([[p["x"], p["z"]] for p in P], float); YH = np.full(len(P), float(Y0 or 0))
    s_start = float(S_START or 0); s_end = float(S_END or P[-1]["s"]); excl = []
excl += EXCL
S = np.r_[0, np.cumsum(np.linalg.norm(np.diff(C, axis=0), axis=1))]
if MODE == "hylur": S0 = np.array(J["s"], float)             # json s = arclength of the same samples
else: S0 = S
si = np.arange(0, S[-1], 1.0)
R = np.c_[np.interp(si, S, C[:, 0]), np.interp(si, S, C[:, 1])]; RY = np.interp(si, S, YH)
if MODE == "hylur":                                           # the json's s is the course's own arclength (start_s/finish_s are in it)
    si_s = np.interp(si, S, S0)
else: si_s = si
NR = len(R)
def tang(i, k=4):
    d = R[min(NR - 1, i + k)] - R[max(0, i - k)]; return d / (np.linalg.norm(d) or 1)
TT = np.array([tang(i) for i in range(NR)])
def turn(i):
    a_ = R[i] - R[max(0, i - 8)]; b_ = R[min(NR - 1, i + 8)] - R[i]
    if not np.linalg.norm(a_) or not np.linalg.norm(b_): return 0.0
    c = np.dot(a_, b_) / (np.linalg.norm(a_) * np.linalg.norm(b_)); return math.acos(max(-1, min(1, c)))
TURN = np.array([turn(i) for i in range(NR)])

# ------------------------------------------------------------------ undo the previous run
LOG = os.path.join(HERE, "out", "%s_arrows.json" % MID)
if os.path.exists(LOG) and not FRESH:
    old = json.load(open(LOG)); n = 0
    for x, y, z, nm in old["cells"]:
        if M.get(x, y, z) in ICE: M.set(x, y, z, nm); n += 1
    print("restored %d cells of the previous run" % n)

def clear_above(x, y, z):
    for dy in (1, 2):
        v = M.get(x, y + dy, z)
        if v is not None and not NONSOLID.search(v.split(":")[1]): return False
    return True
def ice_top(x, z, ny, span):
    for y in range(ny + span, ny - span - 1, -1):
        v = M.get(x, y, z)
        if v is not None and v.split("[")[0] in ICE: return y if clear_above(x, y, z) else None
        if v is not None and not NONSOLID.search(v.split(":")[1]): return None
    return None
def cell(p): return int(math.floor(p[0])), int(math.floor(p[1]))

def place(i):
    c = R[i]; t = TT[i]; n = np.array([-t[1], t[0]]); hint = int(round(RY[i]))
    o0 = ref = None
    for o in (0, 1, -1, 2, -2):
        x, z = cell(c + n * o); y = ice_top(x, z, hint, 3)
        if y is not None: o0, ref = o, y; break
    if ref is None: return None
    ext = []
    for sg in (1, -1):
        o, r, last = o0, ref, o0
        while abs(o - o0) < 9:
            o += 0.5 * sg; x, z = cell(c + n * o); y = ice_top(x, z, r, 1)
            if y is None: break
            r, last = y, o
        ext.append(last)
    hi, lo = ext[0], ext[1]; width = hi - lo
    if width < 4: return None
    co = max(-3.0, min(3.0, (hi + lo) / 2)); half = min(6.0, max(2.0, width / 2 - 1.2)); thick = 1.0 if width < 9 else (1.5 if width < 12 else 2.0)
    cells = {}
    for o in np.arange(-half, half + 0.01, 0.5):
        for w in np.arange(0, thick + 0.01, 0.5):
            x, z = cell(c + n * (co + o) - t * (abs(o) * 0.9 + w)); y = ice_top(x, z, ref, 2)
            if y is not None: cells[(x, y, z)] = 1
    if len(cells) < 8: return None
    for (x, y, z) in cells:
        for e in excl:
            if e[0] <= x <= e[2] and e[1] <= z <= e[3]: return None
    return list(cells), c + n * co, t, width

arrows = []; placed = {}
i = int(np.searchsorted(si_s, s_start))
while i < NR and si_s[i] <= s_end:
    r = place(i)
    if r is None: i += 3; continue
    cells, ctr, t, width = r
    nb = sum(M.get(*k) == BLUE for k in cells)
    if 6 <= nb <= 0.5 * len(cells): i += 3; continue          # one of the builder's earlier chevrons is here: no second arrow on top of it
    new = PACKED if nb > 0.5 * len(cells) else BLUE
    for k in cells:
        if k not in placed: placed[k] = M.get(*k)
        M.set(*k, new)
    arrows.append({"at": [round(float(ctr[0]), 1), round(float(ctr[1]), 1)], "dir": [round(float(t[0]), 3), round(float(t[1]), 3)],
                   "s": round(float(si_s[i])), "block": new.split(":")[1], "cells": len(cells), "lane": width})
    corner = TURN[max(0, i - 8):min(NR, i + LOOKAHEAD)].max() > CORNER_RAD
    i += int(STEP_CORNER if corner else STEP_STRAIGHT)

M.save()
json.dump({"id": MID, "cells": [[x, y, z, nm] for (x, y, z), nm in placed.items()], "arrows": arrows}, open(LOG, "w"))
nblue = sum(1 for k in placed if M.get(*k) == BLUE)
print("%s: %d arrows (%d blue, %d packed-ice contrast), %d blocks changed (%d blue_ice, %d packed), course %d blocks -> one arrow per %.1f"
      % (MID, len(arrows), sum(x["block"] == "blue_ice" for x in arrows), sum(x["block"] == "packed_ice" for x in arrows), len(placed), nblue,
         len(placed) - nblue, S[-1], (si_s[-1] - si_s[0]) / max(1, len(arrows))))

# ------------------------------------------------------------------ header note in map.yml (+ copies)
def note(path):
    b = open(path, "rb").read(); nl = b"\r\n" if b"\r\n" in b else b"\n"
    lines = [l for l in b.split(nl) if b"owner 2026-12-07: blue-ice arrows" not in l]; k = 0
    while k < len(lines) and lines[k].startswith(b"#"): k += 1
    lines.insert(k, (NOTE % (STEP_STRAIGHT, STEP_CORNER)).encode())
    open(path, "wb").write(nl.join(lines))
note(os.path.join(MAPDIR, "map.yml"))
import shutil
for d in ALSO:
    if os.path.isdir(d):
        shutil.copyfile(os.path.join(MAPDIR, "blocks.mcmi.gz"), os.path.join(d, "blocks.mcmi.gz"))
        if os.path.exists(os.path.join(d, "map.yml")): note(os.path.join(d, "map.yml"))
        print("also copied blocks to", d)
