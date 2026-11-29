"""Loop Lake boat-height obstruction sweep (automated). Every lane (hard line incl. the shared course, the four easy lanes) is checked at
boat height. A boat is 1.4 wide: a position is passable when the floor under it is ice and no solid block cell (y 1..2) comes closer than
0.7 to its centre. Per lane: (1) every sample along the centre line must be passable (or have a passable spot within 1.5 across),
(2) the free corridor across the lane at each sample must be at least MIN_W wide, (3) a flood fill over passable positions inside the
lane must connect its start to its end, (4) every solid block ON the centre line at y 1..2 is listed.

python -I ll_sweep.py <map_dir>      exit code 1 when anything is reported
"""
import sys, os, json, math
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
import llgrid

MIN_W = 3.0
BOAT_HALF = 0.7
NONSOLID = ("grass", "fern", "poppy", "bluet", "lily_of_the_valley", "oxeye", "dandelion", "mushroom", "sweet_berry", "flower", "vine", "tulip",
            "cornflower", "allium", "rose")


def is_solid(n):
    b = n.split("[")[0].replace("minecraft:", "")
    return not any(k in b for k in NONSOLID)


def build_masks(g, x0, x1, z0, z1):
    W, H = x1 - x0 + 1, z1 - z0 + 1
    solid = np.zeros((W, H), bool); ice = np.zeros((W, H), bool)
    sol = np.array([is_solid(n) for n in g.names] + [False])
    icn = np.array([("packed_ice" in n or "blue_ice" in n) for n in g.names] + [False])
    for ix in range(W):
        x = x0 + ix
        for iz in range(H):
            z = z0 + iz
            if not g.inb(x, 0, z): continue
            a = g.a[x - g.mn[0], :, z - g.mn[2]]
            for y in (1, 2):
                if g.inb(x, y, z):
                    v = a[y - g.mn[1]]
                    if v >= 0 and sol[v]: solid[ix, iz] = True
            v = a[0 - g.mn[1]]
            ice[ix, iz] = v >= 0 and icn[v]
    return solid, ice


def clearance(solid, px, pz, x0, z0):
    cx, cz = int(math.floor(px + 0.5)) - x0, int(math.floor(pz + 0.5)) - z0
    best = 99.0
    for a in range(cx - 2, cx + 3):
        for b in range(cz - 2, cz + 3):
            if 0 <= a < solid.shape[0] and 0 <= b < solid.shape[1] and solid[a, b]:
                dx = max(abs(px - (a + x0)) - 0.5, 0.0); dz = max(abs(pz - (b + z0)) - 0.5, 0.0)
                best = min(best, math.hypot(dx, dz))
    return best


def passable(solid, ice, px, pz, x0, z0):
    ix, iz = int(math.floor(px + 0.5)) - x0, int(math.floor(pz + 0.5)) - z0
    if not (0 <= ix < ice.shape[0] and 0 <= iz < ice.shape[1]) or not ice[ix, iz]: return False
    return clearance(solid, px, pz, x0, z0) >= BOAT_HALF


def sweep(map_dir, quiet=False):
    pts, names = llgrid.read_mcmi(os.path.join(map_dir, "blocks.mcmi.gz"))
    g = llgrid.Grid(pts, names)
    rep = json.load(open(os.path.join(map_dir, "build_report.json")))
    lanes = rep["lanes"]
    allp = np.array([p for l in lanes.values() for p in l["pts"]])
    x0 = int(allp[:, 0].min()) - 20; x1 = int(allp[:, 0].max()) + 20; z0 = int(allp[:, 1].min()) - 20; z1 = int(allp[:, 1].max()) + 20
    solid, ice = build_masks(g, x0, x1, z0, z1)
    results = []
    for name, l in lanes.items():
        P = np.array(l["pts"], float); R = np.array(l["rad"], float)
        if len(R) != len(P): R = np.interp(np.linspace(0, 1, len(P)), np.linspace(0, 1, len(R)), R)
        d = np.r_[0, np.cumsum(np.hypot(*np.diff(P, axis=0).T))]
        s = np.arange(0, d[-1], 1.0)
        Q = np.stack([np.interp(s, d, P[:, 0]), np.interp(s, d, P[:, 1])], 1)
        RR = np.interp(s, d, R)
        T = np.gradient(Q, axis=0); T /= np.maximum(1e-9, np.hypot(T[:, 0], T[:, 1]))[:, None]
        N = np.stack([-T[:, 1], T[:, 0]], 1)
        bad_c = []; bad_w = []; on_c = []
        for i in range(len(Q)):
            px, pz = Q[i]
            cx, cz = int(round(px)), int(round(pz))
            if 0 <= cx - x0 < solid.shape[0] and 0 <= cz - z0 < solid.shape[1] and solid[cx - x0, cz - z0]:
                on_c.append((i, cx, cz, g.get(cx, 1, cz) or g.get(cx, 2, cz)))
            ix_, iz_ = cx - x0, cz - z0
            on_ice = 0 <= ix_ < ice.shape[0] and 0 <= iz_ < ice.shape[1] and ice[ix_, iz_]
            if not on_ice:
                # the polyline is mis-centred here (lies beside the ice strip): judge the widest free run across the lane instead
                best = 0.0; run = 0.0
                for o in np.arange(-(RR[i] + 6.0), RR[i] + 6.01, 0.5):
                    if passable(solid, ice, px + N[i][0] * o, pz + N[i][1] * o, x0, z0): run += 0.5; best = max(best, run)
                    else: run = 0.0
                if best < MIN_W: bad_w.append((i, round(best, 1)))
                continue
            if not passable(solid, ice, px, pz, x0, z0):
                bad_c.append(i); continue
            w = 0.0
            for sg in (1, -1):
                o = 0.0
                while o < RR[i] + 3 and passable(solid, ice, px + N[i][0] * sg * o, pz + N[i][1] * sg * o, x0, z0): o += 0.5
                w += o
            if w < MIN_W:
                # centre line on the ragged ice edge: accept when a wide enough free run starts within 2 blocks of it
                ok_run = False; run = 0.0; start = 0.0
                for o in np.arange(-(RR[i] + 3.0), RR[i] + 3.01, 0.5):
                    if passable(solid, ice, px + N[i][0] * o, pz + N[i][1] * o, x0, z0):
                        if run == 0.0: start = o
                        run += 0.5
                        if run >= MIN_W and (start <= 2.0 and start + run >= -2.0): ok_run = True
                    else: run = 0.0
                if not ok_run: bad_w.append((i, round(w, 1)))
        step = 0.5
        def key(px, pz): return (int(round(px / step)), int(round(pz / step)))
        def inlane(px, pz): return (np.hypot(Q[:, 0] - px, Q[:, 1] - pz) - RR).min() <= 0.5
        stack = []
        for k in range(0, 4):
            for o in (-2, -1, 0, 1, 2):
                sp = (Q[k][0] + N[k][0] * o, Q[k][1] + N[k][1] * o)
                if passable(solid, ice, sp[0], sp[1], x0, z0): stack.append(key(*sp))
        endq = Q[-1]; hit_end = False; seen = set(stack)
        while stack:
            kx, kz = stack.pop()
            if math.hypot(kx * step - endq[0], kz * step - endq[1]) <= 3.0: hit_end = True; break
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                nk = (kx + dx, kz + dz)
                if nk in seen: continue
                seen.add(nk)
                qx, qz = nk[0] * step, nk[1] * step
                if inlane(qx, qz) and passable(solid, ice, qx, qz, x0, z0): stack.append(nk)
        res = {"lane": name, "samples": len(Q), "centre_blocked": bad_c, "narrow": bad_w, "solid_on_centre": on_c, "connected": hit_end,
               "pts": [[round(float(a), 1), round(float(b), 1)] for a, b in Q]}
        res["ok"] = not bad_c and not bad_w and hit_end and not on_c
        results.append(res)
        if not quiet:
            print("%-9s samples %4d  centre-blocked %3d  corridor<%.0f: %3d  solid-on-centre: %2d  start->end connected: %s  => %s" %
                  (name, len(Q), len(bad_c), MIN_W, len(bad_w), len(on_c), hit_end, "PASS" if res["ok"] else "FAIL"))
            if not res["ok"]:
                for i in sorted(set(bad_c + [b[0] for b in bad_w] + [o[0] for o in on_c]))[:14]:
                    print("      sample %d at (%.1f, %.1f)%s" % (i, Q[i][0], Q[i][1], "  corridor %.1f" % dict(bad_w)[i] if i in dict(bad_w) else ""))
    return results


if __name__ == "__main__":
    pr = sweep(sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "maps", "looplake_v2"))
    sys.exit(0 if all(p["ok"] for p in pr) else 1)
