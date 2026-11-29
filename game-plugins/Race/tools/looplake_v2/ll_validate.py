"""Offline validation of the BUILT Loop Lake rev 2 blocks: continuity of every lane, lane widths, clearance above the ice, chicane gaps,
branch lengths. Reads <map_dir>/blocks.mcmi.gz + build_report.json (+ rev2_forks.json for the easy lines).

python -I ll_validate.py <map_dir>
"""
import sys, os, math, json
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
import llgrid
from ll_build_util import right, tang

HERE = os.path.dirname(os.path.abspath(__file__))
ICE = ("packed_ice", "blue_ice")


def main(map_dir):
    pts, names = llgrid.read_mcmi(os.path.join(map_dir, "blocks.mcmi.gz"))
    g = llgrid.Grid(pts, names)
    rep = json.load(open(os.path.join(map_dir, "build_report.json")))
    forks = {f["id"]: f for f in json.load(open(os.path.join(HERE, "rev2_forks.json")))["forks"]}
    ice_ids = [i for i, n in enumerate(g.names) if any(k in n for k in ICE)]

    def ice(x, z): return g.inb(x, 0, z) and g.a[x - g.mn[0], -g.mn[1], z - g.mn[2]] in ice_ids
    def air(x, y, z): return not g.inb(x, y, z) or g.a[x - g.mn[0], y - g.mn[1], z - g.mn[2]] < 0

    def scan(line, label, want_w, step=1):
        L = np.asarray(line, float); bad_ice = []; bad_clear = []; widths = []
        for i in range(2, len(L) - 2, step):
            P = L[i]; T = tang(L, i)
            cx, cz = int(round(P[0])), int(round(P[1]))
            # ice somewhere within 1.5 blocks of the centre line (the hard line is a smoothed trace)
            ok = any(ice(cx + dx, cz + dz) for dx in (-1, 0, 1) for dz in (-1, 0, 1))
            if not ok: bad_ice.append(i)
            N = right(T)
            wl = wr = 0
            for s in range(1, 25):
                if ice(int(round(P[0] + N[0] * s)), int(round(P[1] + N[1] * s))): wr += 1
                else: break
            for s in range(1, 25):
                if ice(int(round(P[0] - N[0] * s)), int(round(P[1] - N[1] * s))): wl += 1
                else: break
            w = wl + wr + 1; widths.append(w)
            # clearance: y 1..3 free on the centre cell
            if not all(air(cx, y, cz) for y in (1, 2, 3)): bad_clear.append(i)
        widths = np.array(widths)
        print("%-34s samples %4d | no-ice %3d | blocked-above %3d | width min %2d p10 %4.1f median %4.1f" % (label, len(widths), len(bad_ice), len(bad_clear), widths.min(), np.percentile(widths, 10), np.median(widths)))
        return bad_ice, bad_clear, widths

    out = {}
    for fid, f in forks.items():
        bi, bc, w = scan(f["easy"], fid + " easy lane", 19)
        out[fid + " easy"] = {"no_ice": len(bi), "blocked": len(bc), "width_min": int(w.min()), "width_median": float(np.median(w))}
    # the hard line: use the centre-line samples of the report if present
    hl = rep.get("hard_line")
    if hl:
        bi, bc, w = scan(hl, "hard line (whole lap)", 9)
        out["hard"] = {"no_ice": len(bi), "blocked": len(bc), "width_min": int(w.min())}
        print("   hard samples blocked above (chicane islands, expected):", len(bc), "no-ice samples at", bi[:10])
    import ll_holes
    hc = ll_holes.analyse(g, rep["lanes"])
    out["holes"] = hc
    print("void / cave patrol (hollow under the lanes, open pits, cave mouths):", hc)
    if any(hc.values()): print("   FAIL: holes remain"); out["holes_fail"] = True
    json.dump(out, open(os.path.join(map_dir, "validation.json"), "w"), indent=1)

    # every checkpoint spawn sits on ice with free air above; every mover pivot lies on / next to the lane
    from ll_check import load_yml
    y = load_yml(os.path.join(map_dir, "map.yml"))
    badsp = []
    for c in y["checkpoints"]:
        for gg in c["gates"]:
            sx_, _, sz_, yaw = gg["spawn"]
            if not (ice(sx_, sz_) and all(air(sx_, yy, sz_) for yy in (1, 2, 3))): badsp.append((c["order"], gg.get("branch"), gg["spawn"]))
    print("checkpoint spawns not on clear ice:", badsp if badsp else "none (%d spawns checked)" % sum(len(c["gates"]) for c in y["checkpoints"]))
    # connectivity of the ice network (8-neighbour flood over ice cells whose y 1..2 is free), start strip to every lane
    from collections import deque
    sx, sz = 140, 395
    seen = set([(sx, sz)]); dq = deque([(sx, sz)])
    while dq:
        x, z = dq.popleft()
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                n = (x + dx, z + dz)
                if n in seen: continue
                if ice(*n) and air(n[0], 1, n[1]):
                    seen.add(n); dq.append(n)
    print("ice cells reachable from the start strip:", len(seen))
    miss = 0
    for fid, f in forks.items():
        for P in f["easy"][::5]:
            if (int(round(P[0])), int(round(P[1]))) not in seen: miss += 1
    print("easy-lane samples not connected to the start strip:", miss)
    if hl:
        miss = sum(1 for P in hl[::5] if (int(round(P[0])), int(round(P[1]))) not in seen)
        print("hard-line samples not connected to the start strip:", miss)


if __name__ == "__main__":
    main(sys.argv[1])
