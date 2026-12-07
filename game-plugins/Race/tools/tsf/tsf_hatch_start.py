"""TSF tunnels 2 / 3: the start becomes a copy of tunnel 1's original sliding hatch (owner 2026-12-07: "for the 2 TSF maps that don't
have the hole / really cool opening animation, get rid of that and copy over the opening from maps 1 and 4 ... large enough that 40
players can stand on it ... build something there that actually works").

What it builds (local map coordinates, re-runnable):
  - H = tunnel 1's hatch pit (the oval inside the cyan terracotta ring at local y 208 of tunnel 1, 26 x 16 cells), R = H plus a ring
    one cell wide all round (8-neighbour, so the ring is closed for players and for tsf_leak_check.py);
  - placement: the highest layer B of the start cave where the cells under the whole oval (layer B - 1) are open cave air reachable
    from the route (and the 8 layers below are >= 93 % open), so the racers drop straight into the cave; F (hatch floor) = max(B + 6,
    the old raised start floor), so the drop is at least as high as before;
  - a closed oval silo: tunnel 1's hatch floor (iron / red terracotta / pistons / coal + yellow checker seam) at F, tunnel 1's own pit
    and tube rings copied 1:1 for F-2 .. F+3 (cyan terracotta, quartz band, polished andesite, buttons), the ring continued down to B
    (a tube through the old cave top: everything inside the oval from B to the ceiling is cleared, the old start pods inside it too)
    and up to F+7 (quartz band at F+4, sea lanterns at F+6), a smooth stone ceiling with sea lanterns at F+8. No barrier blocks.
  - map.yml (imported + _staged): start.strip = tunnel 1's standing grid (13 x 10 = 130 spots, 40 racers), glass ring round it (gone
    at GO), drop-floor = tunnel 1's hatch opening (the oval minus its 3-row rims), sliding open along x from the seam like tunnel 1,
    overview, play-bounds top raised over the silo.
Every changed cell's previous block is kept in tsf_t<N>_hatch_undo.json; a re-run puts those back first, so the script can be run
again after a change. After tsf_rebuild_full.py (fresh blocks) delete the undo file first.
Check afterwards: tsf_leak_check.py N (no leaks) and tsf_render_hatch_start.py N (side / top views).

  python -E tsf_hatch_start.py <N> [--write]
Map by Noxcrew (Terra Swoop Force 1.1.5); see the licence note in map.yml.
"""
import sys, os, re, json
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
sys.path.insert(0, os.path.join(ROOT, "_candidates", "tools"))
import numpy as np, mca2tg

N = int(sys.argv[1]); WRITE = "--write" in sys.argv
assert N in (2, 3), "tunnels 2 and 3 only (1 and 4 have the original hatch)"
COPIES = [os.path.join(ROOT, "plugins", "McmRace", d, "tsf_tunnel%d" % N) for d in ("imported", "_staged")]
T1 = os.path.join(ROOT, "plugins", "McmRace", "imported", "tsf_tunnel1", "blocks.mcmi.gz")
UNDO = os.path.join(HERE, "tsf_t%d_hatch_undo.json" % N)
OLD_F = {2: 228, 3: 229}            # the raised start floor of tsf_high_start.py (2026-12-07): the new hatch is not lower
T1_F = 207                           # tunnel 1 hatch floor (local y)
T1_OPEN_X = (7, 26)                  # tunnel 1 opening rows (map.yml drop-floor); the 3 rows at each end of the oval stay as rims
T1_STRIP = (10, 22, 16, 25)          # tunnel 1 standing grid x0, x1, z0, z1
T1_SEAM_X = 17.0                     # tunnel 1 drop-floor-open from
STRUCT = re.compile(r"cyan_terracotta|quartz|polished_andesite|smooth_stone|sea_lantern|stained_glass|button|iron_block|red_terracotta|"
                    r"^piston|coal_block|yellow_terracotta|pink_wool")
OPEN_RE = re.compile(r"air$|^light$|short_grass|^grass$|tall_grass|fern|flower|allium|orchid|bluet|tulip|daisy|poppy|dandelion|"
                     r"cornflower|rose|peony|lilac|vine|torch|carpet|lily_pad|sapling|bush|button|sign|banner|rail|kelp|seagrass|"
                     r"cobweb|tripwire|string|lichen|roots|sprouts|petals|bubble|structure_void|redstone_wire|lever|pressure_plate|"
                     r"^snow$|moss_carpet|glow_lichen|hanging_roots|spore|dead_bush|nether_portal")
def short(n): return n.split("[")[0].split(":")[-1]


def apply(pts, names, mods):
    """mods: {(x, y, z): block name or None (air)} -> new pts / names"""
    if not mods: return pts, names
    key = lambda a: (a[:, 0].astype(np.int64) + 4096) * 2 ** 26 + (a[:, 1].astype(np.int64) + 512) * 2 ** 13 + (a[:, 2].astype(np.int64) + 4096)
    mk = key(np.array([list(p) for p in mods], np.int64))
    keep = ~np.isin(key(pts), mk)
    names = list(names); idx = {n: i for i, n in enumerate(names)}
    add = []
    for (x, y, z), n in mods.items():
        if n is None: continue
        if n not in idx: idx[n] = len(names); names.append(n)
        add.append((x, y, z, idx[n]))
    out = np.concatenate([pts[keep], np.array(add, np.int32).reshape(-1, 4)]) if add else pts[keep]
    return out.astype(np.int32), names


def lookup(pts, names, cells):
    want = {tuple(c) for c in cells}; res = {c: None for c in want}
    xs = {c[0] for c in want}; k = np.isin(pts[:, 0], list(xs))
    for x, y, z, p in pts[k].tolist():
        if (x, y, z) in want: res[(x, y, z)] = names[p]
    return res


def t1_module():
    """tunnel 1's hatch: H (pit oval, rel to its min x / z), R (H + 1-cell ring) and its blocks at y 205 .. 210 inside R"""
    pts, names = mca2tg.read_mcmi(T1)
    air = np.array([short(n) in ("air", "cave_air", "void_air") for n in names])
    s = pts[(pts[:, 1] == T1_F + 1) & ~air[pts[:, 3]]]; S = {(x, z) for x, _, z, _ in s.tolist()}
    seen = {(17, 20)}; st = [(17, 20)]
    while st:
        x, z = st.pop()
        for d in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            q = (x + d[0], z + d[1])
            if q in seen or q in S: continue
            assert -5 <= q[0] <= 40 and 0 <= q[1] <= 40, "tunnel 1 pit is not closed"
            seen.add(q); st.append(q)
    hx0 = min(a for a, b in seen); hz0 = min(b for a, b in seen)
    w = max(a for a, b in seen) - hx0 + 1; l = max(b for a, b in seen) - hz0 + 1
    H = np.zeros((w + 2, l + 2), bool)                     # padded by 1: index (i, j) = rel (i - 1, j - 1)
    for a, b in seen: H[a - hx0 + 1, b - hz0 + 1] = True
    R = H.copy()
    for da in (-1, 0, 1):
        for db in (-1, 0, 1): R[1 + da:w + 1 + da, 1 + db:l + 1 + db] |= H[1:w + 1, 1:l + 1]
    blocks = {}
    k = (pts[:, 1] >= T1_F - 2) & (pts[:, 1] <= T1_F + 3) & (pts[:, 0] >= hx0 - 1) & (pts[:, 0] <= hx0 + w) & (pts[:, 2] >= hz0 - 1) & (pts[:, 2] <= hz0 + l)
    for x, y, z, p in pts[k].tolist():
        i, j = x - hx0 + 1, z - hz0 + 1
        if not R[i, j] or not STRUCT.search(short(names[p])): continue
        if y != T1_F and H[i, j] and not re.search("button", names[p]): continue      # inside the pit only the floor and the buttons
        blocks[(i - 1, y - T1_F, j - 1)] = names[p]
    return hx0, hz0, H, R, blocks


def main():
    pts, names = mca2tg.read_mcmi(os.path.join(COPIES[0], "blocks.mcmi.gz"))
    if os.path.exists(UNDO):
        u = json.load(open(UNDO)); pts, names = apply(pts, names, {tuple(c[:3]): c[3] for c in u["cells"]})
        print("undo: %d cells of the last run put back" % len(u["cells"]))
    t1x, t1z, H, R, mod = t1_module()
    W, L = H.shape
    print("tunnel 1 hatch: pit %d cells, ring+pit %d cells, %d copied blocks" % (H.sum(), R.sum(), len(mod)))
    Y = open(os.path.join(COPIES[0], "map.yml"), encoding="utf-8").read().splitlines()
    cp1 = [json.loads(l.strip()[2:]) for l in Y if l.strip().startswith("- {\"order\": 1,")][0]["gates"][0]["spawn"]
    # cave air reachable from gate 1 (local box round the start cave)
    op = np.array([bool(OPEN_RE.search(short(n))) for n in names])
    X0, X1, Y0, Y1, Z0, Z1 = -40, 100, 150, 245, -10, 140
    k = (pts[:, 0] >= X0) & (pts[:, 0] <= X1) & (pts[:, 1] >= Y0) & (pts[:, 1] <= Y1) & (pts[:, 2] >= Z0) & (pts[:, 2] <= Z1) & ~op[pts[:, 3]]
    SOL = np.zeros((X1 - X0 + 1, Y1 - Y0 + 1, Z1 - Z0 + 1), bool); s = pts[k]; SOL[s[:, 0] - X0, s[:, 1] - Y0, s[:, 2] - Z0] = True
    I = np.zeros_like(SOL); I[cp1[0] - X0, cp1[1] - Y0, cp1[2] - Z0] = True; P = ~SOL
    while True:
        J = I.copy()
        for ax in range(3):
            a = [slice(None)] * 3; b = [slice(None)] * 3; a[ax] = slice(1, None); b[ax] = slice(0, -1)
            J[tuple(a)] |= I[tuple(b)]; J[tuple(b)] |= I[tuple(a)]
        J &= P
        if (J == I).all(): break
        I = J
    Hi = H[1:-1, 1:-1]; best = None
    for B in range(Y1 - 1, Y0 + 12, -1):
        for x in range(X0, X1 - W):
            for z in range(0, Z1 - L):
                sub = I[x - X0 + 1:x - X0 + W - 1, B - 1 - Y0, z - Z0 + 1:z - Z0 + L - 1][Hi]
                sol = SOL[x - X0 + 1:x - X0 + W - 1, B - 1 - Y0, z - Z0 + 1:z - Z0 + L - 1][Hi]
                if not (sub | sol).all() or sub.mean() < 0.97: continue
                below = np.mean([I[x - X0 + 1:x - X0 + W - 1, yy - Y0, z - Z0 + 1:z - Z0 + L - 1][Hi].mean() for yy in range(B - 9, B - 1)])
                if below < 0.93: continue
                if best is None or below > best[3]: best = (B, x + 1, z + 1, below)       # (B, pit min x, pit min z)
        if best: break
    B, hx, hz, below = best
    F = max(B + 6, OLD_F[N])
    print("tunnel %d: tube bottom y %d (cave under the whole oval, %.0f %% open for 8 layers below), hatch floor y %d, pit x %d..%d z %d..%d"
          % (N, B, below * 100, F, hx, hx + W - 3, hz, hz + L - 3))
    mods = {}
    ring = R & ~H
    for i in range(W):
        for j in range(L):
            if not R[i, j]: continue
            x, z = hx + i - 1, hz + j - 1
            for y in range(B, F + 9):
                if H[i, j]:
                    n = None
                    if y == F + 8: n = "minecraft:sea_lantern" if (i % 4 == 1 and j % 4 == 1) else "minecraft:smooth_stone"
                else:
                    n = "minecraft:cyan_terracotta"
                    if y == F + 4: n = "minecraft:quartz_block"
                    elif y == F + 6 and (i + j) % 6 == 0: n = "minecraft:sea_lantern"
                    elif y == F + 8: n = "minecraft:smooth_stone"
                mods[(x, y, z)] = n
            if H[i, j]: mods[(x, F, z)] = "minecraft:iron_block"
    for (ri, ry, rj), n in mod.items(): mods[(hx + ri, F + ry, hz + rj)] = n
    prev = lookup(pts, names, mods.keys())
    pts2, names2 = apply(pts, names, mods)
    # map.yml numbers, all from tunnel 1 shifted by (dx, F - 207, dz)
    dx, dz = hx - t1x, hz - t1z
    sx0, sx1, sz0, sz1 = T1_STRIP[0] + dx, T1_STRIP[1] + dx, T1_STRIP[2] + dz, T1_STRIP[3] + dz
    strip = [sx0, F + 1, sz0, sx1, F + 2, sz1]
    barrier = []
    for x in range(sx0 - 1, sx1 + 2):
        for z in range(sz0 - 1, sz1 + 2):
            if sx0 <= x <= sx1 and sz0 <= z <= sz1: continue
            barrier.append([x, F + 1, z, x, F + 3, z])
    rows = []
    for j in range(1, L - 1):
        xs = [hx + i - 1 for i in range(1, W - 1) if H[i, j] and T1_OPEN_X[0] <= t1x + i - 1 <= T1_OPEN_X[1]]
        if xs: rows.append([min(xs), F, hz + j - 1, max(xs), F, hz + j - 1])
    seam = T1_SEAM_X + dx
    res = dict(tube_bottom=B, floor_y=F, pit=[hx, hz, hx + W - 3, hz + L - 3], shift=[dx, F - T1_F, dz], strip=strip, drop_floor=rows,
               seam=seam, changed=len(mods))
    json.dump(res, open(os.path.join(HERE, "tsf_t%d_hatch_start.json" % N), "w"), indent=1)
    print(json.dumps({k: v for k, v in res.items() if k != "drop_floor"}))
    if not WRITE: return
    json.dump(dict(note="previous block of every cell tsf_hatch_start.py changed (null = air)",
                   cells=[[x, y, z, n] for (x, y, z), n in sorted(prev.items())]), open(UNDO, "w"))
    for d in COPIES: mca2tg.write_mcmi(os.path.join(d, "blocks.mcmi.gz"), pts2, names2)
    for d in COPIES:
        fn = os.path.join(d, "map.yml"); t = open(fn, "rb").read().decode("utf-8"); nl = "\r\n" if "\r\n" in t else "\n"
        out = []
        for l in t.replace("\r\n", "\n").split("\n"):
            if l.startswith("start:"):
                l = ("start:     # owner 2026-12-07: tunnel 1's original sliding hatch copied in (tsf_hatch_start.py): a closed oval silo on top of the "
                     "start cave, hatch floor y %d, 130 standing spots (40 racers); the hatch slides open from its seam at GO" % F)
            elif l.startswith("  strip:"): l = "  strip: %s" % json.dumps(strip)
            elif l.startswith("  barrier:"): l = "  barrier: %s" % json.dumps(barrier)
            elif l.startswith("  drop-floor-block:"): l = "  drop-floor-block: minecraft:iron_block"
            elif l.startswith("  drop-floor:"): l = "  drop-floor: %s" % json.dumps(rows)
            elif l.startswith("  drop-floor-open:"):
                l = '  drop-floor-open: {"axis": "x", "from": %.1f, "step-ticks": 2}   # owner 2026-12-07: like tunnel 1 - the hatch slides open from its seam, one row per 2 ticks' % seam
            elif l.startswith("overview:"): l = "overview: [%.1f, %d, %.1f, 0, 40]" % (seam, F + 6, hz + 1.5)
            elif l.startswith("play-bounds:"):
                pb = json.loads(l.split(":", 1)[1].split("#")[0]); pb[4] = max(pb[4], F + 9)
                pb[0] = min(pb[0], hx - 2); pb[3] = max(pb[3], hx + W); pb[2] = min(pb[2], max(0, hz - 2))
                l = "play-bounds: %s   # owner 2026-12-06: tight round the real cave (tsf_leak_check.py); 2026-12-07 raised over the hatch silo; outside = back to the start" % json.dumps(pb)
            out.append(l)
        open(fn, "wb").write(nl.join(out).encode("utf-8"))
    print("wrote blocks.mcmi.gz + map.yml (imported + _staged), undo:", UNDO)


if __name__ == "__main__":
    main()
