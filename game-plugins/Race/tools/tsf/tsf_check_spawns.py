"""TSF tunnels 1-4: every start spot and every respawn-sections point is clear of blocks (owner 2026-12-07 sections / hatch starts).
  - start strip: feet and head cells empty (or passable), the cell under the feet is the hatch / drop floor, inside play-bounds;
  - section spawns: the 3 x 4 x 3 box round the racer (x +-1, feet-1 .. feet+2, z +-1) empty, inside play-bounds, above void-y.
  python -E tsf_check_spawns.py          (exit 1 on any failure)
"""
import sys, os, re, json
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
sys.path.insert(0, os.path.join(ROOT, "_candidates", "tools"))
import numpy as np, mca2tg
OPEN_RE = re.compile(r"air$|^light$|short_grass|^grass$|tall_grass|fern|flower|torch|carpet|button|sign|banner|vine|lichen")
bad = 0
for N in (1, 2, 3, 4):
    D = os.path.join(ROOT, "plugins", "McmRace", "imported", "tsf_tunnel%d" % N)
    pts, names = mca2tg.read_mcmi(os.path.join(D, "blocks.mcmi.gz"))
    solid = np.array([not OPEN_RE.search(n.split("[")[0].split(":")[-1]) for n in names])
    Y = open(os.path.join(D, "map.yml"), encoding="utf-8").read().splitlines()
    def yget(key):
        l = [l for l in Y if l.strip().startswith(key + ":")]
        return json.loads(l[0].split(":", 1)[1].split("#")[0]) if l else None
    strip = yget("strip"); pb = yget("play-bounds"); vy = yget("void-y"); dfl = yget("drop-floor") or []
    secs = [json.loads(l.strip()[2:]) for l in Y if l.strip().startswith("- {\"name\"")]
    k = solid[pts[:, 3]]; P = pts[k]
    S = set(map(tuple, P[:, :3].tolist()))
    floor = {(x, y, z) for b in dfl for x in range(b[0], b[3] + 1) for y in range(b[1], b[4] + 1) for z in range(b[2], b[5] + 1)}
    def inpb(x, y, z): return pb[0] <= x <= pb[3] and pb[1] <= y <= pb[4] and pb[2] <= z <= pb[5]
    n_ok = 0; fails = []
    for x in range(strip[0], strip[3] + 1):
        for z in range(strip[2], strip[5] + 1):
            y = strip[1]
            if (x, y, z) in S or (x, y + 1, z) in S: fails.append("strip %s blocked" % ((x, y, z),))
            elif (x, y - 1, z) not in S and (x, y - 1, z) not in floor: fails.append("strip %s no floor" % ((x, y, z),))
            elif not inpb(x, y, z): fails.append("strip %s outside play-bounds" % ((x, y, z),))
            else: n_ok += 1
    print("tunnel %d: start strip %d spots clear (%d needed)" % (N, n_ok, 40))
    if n_ok < 40: fails.append("fewer than 40 start spots")
    if not secs: fails.append("no respawn-sections")
    for s in secs:
        sp = s.get("spawn")
        if not sp: print("  %-18s from %2d: the start" % (s["name"], s["from"])); continue
        bx, by, bz = int(sp[0] // 1), int(sp[1] // 1), int(sp[2] // 1)
        hit = [(x, y, z) for x in range(bx - 1, bx + 2) for y in range(by - 1, by + 3) for z in range(bz - 1, bz + 2) if (x, y, z) in S]
        ok = not hit and inpb(bx, by, bz) and by > vy
        print("  %-18s from %2d: spawn %s %s" % (s["name"], s["from"], sp, "clear" if ok else "BLOCKED %s" % hit[:4]))
        if not ok: fails.append("section %s" % s["name"])
    for f in fails[:10]: print("  FAIL", f)
    bad += len(fails)
print("all clear" if not bad else "%d failures" % bad)
sys.exit(1 if bad else 0)
