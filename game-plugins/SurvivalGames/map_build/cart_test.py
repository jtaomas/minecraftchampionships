import sys, time, re, math
from rc import Rcon
r = Rcon()
r.cmd("gamerule doMobSpawning false")
r.cmd("difficulty peaceful")
for (a,b,c,d) in [(920,360,1159,599),(920,600,1159,680),(1160,360,1239,599),(1160,600,1239,680)]:
    print(r.cmd(f"forceload add {a} {b} {c} {d}"))
time.sleep(8)
lane = sys.argv[1] if len(sys.argv) > 1 else "outer"
x = 947 if lane == "outer" else 949
r.cmd("forceload remove all")
for (a,b,c,d) in [(920,360,1159,599),(920,600,1159,680),(1160,360,1239,599),(1160,600,1239,680)]: print(r.cmd(f"forceload add {a} {b} {c} {d}"))
time.sleep(10)
r.cmd("kill @e[type=minecart]"); r.cmd("kill @e[type=villager]")
print(r.cmd(f"summon minecart {x}.5 9.2 440.5 {{Motion:[0.0,0.0,-0.3],Tags:[\"t\"],Passengers:[{{id:\"minecraft:villager\",NoAI:1b,Invulnerable:1b,Silent:1b}}]}}"))
t0 = time.time(); last = None; trace = []
laps = 0
while time.time() - t0 < float(sys.argv[2]) if len(sys.argv) > 2 else 200:
    out = r.cmd("data get entity @e[type=minecart,tag=t,limit=1] Pos")
    m = re.findall(r"(-?\d+\.\d+)d", out)
    if len(m) == 3:
        p = tuple(float(v) for v in m)
        trace.append((time.time() - t0, p))
        if len(trace) % 8 == 0:
            print(f"{time.time()-t0:6.1f}s  {p[0]:8.1f} {p[1]:6.1f} {p[2]:8.1f}", flush=True)
    else:
        print("lost cart:", out); break
    time.sleep(1.0)
