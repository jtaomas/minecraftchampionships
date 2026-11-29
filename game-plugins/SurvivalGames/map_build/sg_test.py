import sys, time, re, os
from rc import Rcon
S = "C:/Users/LeonS/AppData/Local/Temp/claude/3ce71e194a20101d/adb21d58-93cf-493d-abe5-7c5a160bc899/scratchpad"
mid = sys.argv[1]
r = Rcon()
log = lambda: open(f"{S}/ts2/server.log", errors="replace").read()
start = len(log())
for c in ("mcm teamsize 4", "mcm team count 10", "mcm team balance", f"mcm map hungergames {mid}", "mcm play hungergames"):
    print(c, "->", r.cmd(c)[:100])
t0 = time.time()
while time.time() - t0 < 120:
    new = log()[start:]
    if "Prepared imported SG map" in new and "Team pads on" in new:
        break
    time.sleep(2)
new = log()[start:]
for ln in new.splitlines():
    if any(k in ln for k in ("Prepared imported", "Team pads", "ERROR", "Exception", "WARN]", "Failed")):
        print(ln[:600])
time.sleep(4)
dim = f"minecraft:mcc_hg_{mid}"
print(r.cmd(f"execute in {dim} run worldborder get"))
print(r.cmd(f"execute in {dim} run worldborder center") if False else "")
pos = {}
for i in range(1, 41):
    n = f"B{i:02d}"
    o = r.cmd(f"data get entity {n} Pos")
    d = r.cmd(f"data get entity {n} Dimension")
    m = re.findall(r"(-?\d+\.\d+)d", o)
    pos[n] = (tuple(float(v) for v in m), d.split('"')[1] if '"' in d else d)
import collections
print(collections.Counter(v[1] for v in pos.values()))
for n, (p, d) in list(pos.items())[:6]: print(n, p, d)
open(f"{S}/pos_{mid}.txt", "w").write(repr(pos))

# ---- verification: pads, teams, chest loot ----
import re as _re, yaml_lite
G = "C:/Users/LeonS/Desktop/Mcc/game-plugins/SurvivalGames/built_maps"
pads, chestl = yaml_lite.load(f"{G}/{mid}/map.yml")
byp = collections.defaultdict(list)
ok = 0
for n, (p, d) in pos.items():
    if not p: continue
    best = min(pads, key=lambda q: (q[0] + .5 - p[0]) ** 2 + (q[2] + .5 - p[2]) ** 2)
    dd = ((best[0] + .5 - p[0]) ** 2 + (best[2] + .5 - p[2]) ** 2) ** .5
    if dd <= 1.6 and abs(p[1] - (best[1] + 1)) < 0.2: ok += 1
    byp[(best[0], best[2])].append(n)
print("bots standing on a pad slot:", ok, "/", sum(1 for v in pos.values() if v[0]), " pads used:", len(byp), " per pad:", sorted(len(v) for v in byp.values()))
import random
random.seed(1)
for tier in ("centre", "good", "normal"):
    sample = random.sample([c for c in chestl if c[3] == tier], 5)
    counts = []
    for (x, y, z, t) in sample:
        k = 0
        while k < 12 and "passed" in r.cmd(f"execute in {dim} if data block {x} {y} {z} Items[{k}]"):
            k += 1
        counts.append(k)
    print("loot item counts", tier, counts)
