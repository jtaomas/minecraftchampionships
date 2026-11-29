import sys, time, re
from rc import Rcon
r = Rcon(); d = "minecraft:mcc_hg_imaginaerum"
pass
time.sleep(3)
x, y, z = (947, 9, 455) if sys.argv[1] == "outer" else (949, 9, 455)
print(r.cmd(f"tp B02 {x}.5 {y+1} {z}.5"))
time.sleep(1)
print(r.cmd("execute as B02 at @s run ride @s mount @e[type=minecraft:minecart,limit=1,sort=nearest]"))
t0 = time.time(); trace = []
dur = float(sys.argv[2])
while time.time() - t0 < dur:
    o = r.cmd("data get entity B02 Pos")
    m = re.findall(r"(-?\d+\.\d+)d", o)
    if len(m) == 3:
        p = tuple(float(v) for v in m); trace.append((round(time.time() - t0, 1), p))
        if len(trace) % 8 == 0: print(f"{trace[-1][0]:6.1f}s {p[0]:8.1f} {p[1]:6.1f} {p[2]:8.1f}", flush=True)
    time.sleep(1.0)
