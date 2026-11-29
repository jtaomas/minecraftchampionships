import sys, time, re
from rc import Rcon
r = Rcon(); d = "minecraft:mcc_hg_imaginaerum"
who, x, y, z = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4])
r.cmd(f"execute in {d} run tp {who} {x}.5 {y+1} {z}.5")
print(r.cmd(f"execute as {who} at @s run ride @s mount @e[type=minecraft:minecart,limit=1,sort=nearest]"))
t0 = time.time(); wp = {"top": False, "east": False, "south": False, "west": False}; lap = None
while time.time() - t0 < 200:
    m = re.findall(r"(-?\d+\.\d+)d", r.cmd(f"data get entity {who} Pos"))
    if len(m) == 3:
        px, py, pz = (float(v) for v in m)
        if pz < 385 and 1000 < px < 1190: wp["top"] = True
        if px > 1195 and 450 < pz < 600: wp["east"] = True
        if pz > 650 and 1000 < px < 1190: wp["south"] = True
        if px < 955 and 540 < pz < 620: wp["west"] = True
        if all(wp.values()) and px < 955 and 440 < pz < 470 and lap is None:
            lap = time.time() - t0; print(f"LAP COMPLETE in {lap:.0f}s at {px:.0f},{py:.0f},{pz:.0f}", flush=True); break
    else:
        print("lost", flush=True); break
    time.sleep(1)
print(wp, "health", r.cmd(f"data get entity {who} Health")[-8:])
