"""TSF tunnels 1-4: respawn sections (owner 2026-12-07).

Owner: "every single map is split into like 4 distinct sections or areas - a nether area, a slime area, etc. Put a checkpoint between
every single area ... When they respawn it's at one of those section checkpoints instead of 1 of 30, so you're not rewarded for dying -
you get set back to the start of your current section." And: "if someone dies they get given a single firework, but a nerfed firework".

The areas were read off the block palette along each cave (surface blocks per 15-block z band, 2026-12-07):
  tunnel 1: spruce / clay cave -> granite + cobblestone quarry (z ~315) -> prismarine / polished andesite works (z ~525)
            -> terracotta canyon (z ~830) -> stone / andesite river caves (z ~1110)
  tunnel 2: andesite / smooth-stone mine works -> jungle (z ~265) -> diorite / clay / cyan terracotta garden grotto with leaves and
            mushrooms (z ~560) -> packed-ice cavern (z ~840) -> dirt / granite earth caves (z ~1110)
  tunnel 3: clay / diorite caves -> slime + obsidian grotto (z ~300) -> nether (netherrack, soul sand, z ~555) -> coal mine (z ~800)
            -> red terracotta + nether brick fortress (z ~1080)
  tunnel 4: packed-ice / coal hollow -> granite quarry (z ~315) -> prismarine works (z ~525) -> terracotta canyon (z ~840)
            -> magma depths (black / brown terracotta, lava, magma, z ~1100)
Every boundary is the first existing gate inside the new area (gates are every 45 blocks). Section 1 respawns at the start (the hatch);
every other section respawns at a point just past its boundary gate: the open cave cell with the most room round it (3D clearance,
26-neighbour erosion) in z gate+1 .. gate+10, reachable from that gate's old spawn, that has a clear 24-block line towards the next
gate's spawn, facing it (yaw; the plugin holds the racer 1.5 s, then launches it into a glide 12 degrees nose down).

Writes into map.yml (imported + _staged): respawn-at-start: false, respawn-sections: [...], respawn-rocket: {amount: 1, boost-ticks: 9}.
  python -E tsf_sections.py [--write]
Map by Noxcrew (Terra Swoop Force 1.1.5); see the licence note in map.yml.
"""
import sys, os, re, json, math
sys.path.append(os.path.expanduser(r"~\AppData\Roaming\Python\Python313\site-packages"))
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
sys.path.insert(0, os.path.join(ROOT, "_candidates", "tools"))
import numpy as np, mca2tg

WRITE = "--write" in sys.argv
SECTIONS = {
    1: [("Spruce Hollow", 0), ("Granite Quarry", 6), ("Prismarine Works", 11), ("Terracotta Canyon", 18), ("River Caves", 24)],
    2: [("Mine Works", 0), ("Jungle", 5), ("Garden Grotto", 13), ("Ice Cavern", 18), ("Earth Caves", 24)],
    3: [("Clay Caves", 0), ("Slime Grotto", 6), ("Nether", 12), ("Coal Mine", 17), ("Nether Fortress", 23)],
    4: [("Frozen Hollow", 0), ("Granite Quarry", 6), ("Prismarine Works", 11), ("Terracotta Canyon", 18), ("Magma Depths", 24)],
}
ROCKET = {"amount": 1, "boost-ticks": 9}
OPEN_RE = re.compile(r"air$|^light$|short_grass|^grass$|tall_grass|fern|flower|allium|orchid|bluet|tulip|daisy|poppy|dandelion|"
                     r"cornflower|rose|peony|lilac|vine|torch|carpet|lily_pad|sapling|bush|button|sign|banner|rail|kelp|seagrass|"
                     r"cobweb|tripwire|string|lichen|roots|sprouts|petals|bubble|structure_void|redstone_wire|lever|pressure_plate|"
                     r"^snow$|moss_carpet|glow_lichen|hanging_roots|spore|dead_bush|nether_portal")
WET_RE = re.compile(r"^water$|^lava$")
CLR_MIN = 3


def short(n): return n.split("[")[0].split(":")[-1]


def flood(P, seed):
    I = np.zeros_like(P); I[seed] = True
    while True:
        J = I.copy()
        for ax in range(3):
            a = [slice(None)] * 3; b = [slice(None)] * 3; a[ax] = slice(1, None); b[ax] = slice(0, -1)
            J[tuple(a)] |= I[tuple(b)]; J[tuple(b)] |= I[tuple(a)]
        J &= P
        if (J == I).all(): return I
        I = J


def clearance(P, cap=8):
    C = np.zeros(P.shape, np.int16); cur = P.copy()
    for k in range(1, cap + 1):
        C[cur] = k
        p = np.pad(cur, 1, constant_values=False); nxt = cur.copy()
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    nxt &= p[1 + dx:p.shape[0] - 1 + dx, 1 + dy:p.shape[1] - 1 + dy, 1 + dz:p.shape[2] - 1 + dz]
        cur = nxt
        if not cur.any(): break
    return C


def run(N):
    D = os.path.join(ROOT, "plugins", "McmRace", "imported", "tsf_tunnel%d" % N)
    pts, names = mca2tg.read_mcmi(os.path.join(D, "blocks.mcmi.gz"))
    shut = np.array([not OPEN_RE.search(short(n)) or bool(WET_RE.search(short(n))) for n in names])   # water / lava = wall (landing)
    Y = open(os.path.join(D, "map.yml"), encoding="utf-8").read().splitlines()
    cps = {c["order"]: c for c in (json.loads(l.strip()[2:]) for l in Y if l.strip().startswith("- {\"order\""))}
    out = []
    for name, frm in SECTIONS[N]:
        if frm == 0:
            out.append(dict(name=name, **{"from": 0})); print("  %-18s start (the hatch)" % name); continue
        g = cps[frm]["gates"][0]; gz = int(math.floor(g["gate"]["at"][1])); old = g["spawn"]
        nxt = cps[frm + 1]["gates"][0]["spawn"] if frm + 1 in cps else None
        X0, X1, Y0, Y1, Z0, Z1 = -70, 120, min(g["gate"]["y"][0], old[1]) - 12, max(g["gate"]["y"][1], old[1]) + 12, gz - 12, gz + 36
        Y0 = int(Y0); Y1 = int(Y1)
        k = (pts[:, 0] >= X0) & (pts[:, 0] <= X1) & (pts[:, 1] >= Y0) & (pts[:, 1] <= Y1) & (pts[:, 2] >= Z0) & (pts[:, 2] <= Z1) & shut[pts[:, 3]]
        SOL = np.zeros((X1 - X0 + 1, Y1 - Y0 + 1, Z1 - Z0 + 1), bool); s = pts[k]; SOL[s[:, 0] - X0, s[:, 1] - Y0, s[:, 2] - Z0] = True
        I = flood(~SOL, (old[0] - X0, old[1] - Y0, old[2] - Z0))
        C = clearance(I)
        tgt = np.array(nxt[:3], float) if nxt else None
        best = None
        for z in range(gz + 1, gz + 11):
            xs, ys = np.nonzero(C[:, :, z - Z0] >= CLR_MIN)
            for xi, yi in zip(xs.tolist(), ys.tolist()):
                x, y = xi + X0, yi + Y0
                d = (tgt - np.array([x + 0.5, y, z + 0.5])) if tgt is not None else np.array([0.0, -0.2, 1.0])
                yaw = math.degrees(math.atan2(-d[0], d[2]))
                # clear line towards the next gate (12 degrees nose down like the launch), 0.6 wide hitbox
                ry, rp = math.radians(yaw), math.radians(12)
                v = np.array([-math.sin(ry) * math.cos(rp), -math.sin(rp), math.cos(ry) * math.cos(rp)])
                ahead = 0.0
                for t in np.arange(0.5, 24.01, 0.5):
                    q = np.array([x + 0.5, y + 0.3, z + 0.5]) + v * t; hitb = False
                    for o in ((0.35, 0, 0), (-0.35, 0, 0), (0, 0.5, 0), (0, -0.2, 0)):
                        a = np.floor(q + o).astype(int) - (X0, Y0, Z0)
                        if (a < 0).any() or (a >= SOL.shape).any() or SOL[tuple(a)]: hitb = True; break
                    if hitb: break
                    ahead = t
                c = int(C[xi, yi, z - Z0])
                score = min(c, 6) * 10 + ahead + 0.05 * (y - Y0) - 0.5 * abs(z - gz - 3)
                if best is None or score > best[0]: best = (score, x, y, z, round(yaw), c, ahead)
        sc, x, y, z, yaw, c, ahead = best
        sp = [x + 0.5, float(y), z + 0.5, yaw, 0]
        print("  %-18s from gate %2d (z %d): spawn %s, clearance %d, %.1f blocks clear towards gate %s"
              % (name, frm, gz, sp, c, ahead, frm + 1 if nxt else "finish"))
        out.append(dict(name=name, **{"from": frm}, spawn=sp))
    return out


def write(N, secs):
    for base in ("imported", "_staged"):
        fn = os.path.join(ROOT, "plugins", "McmRace", base, "tsf_tunnel%d" % N, "map.yml")
        t = open(fn, "rb").read().decode("utf-8"); nl = "\r\n" if "\r\n" in t else "\n"
        L = t.replace("\r\n", "\n").split("\n"); out = []; i = 0
        while i < len(L):
            l = L[i]
            if l.startswith("respawn-sections:") or l.startswith("respawn-rocket:") or l.startswith("# owner 2026-12-07 (sections)"):
                i += 1
                while i < len(L) and L[i].startswith("  - {\"name\""): i += 1
                continue
            if l.startswith("respawn-at-start:"):
                out.append("respawn-at-start: false # owner 2026-12-07: dying sends you to the start of your current section (respawn-sections), not to the map start")
                out.append("# owner 2026-12-07 (sections): \"put a checkpoint between every single area ... you get set back to the start of your current section\";")
                out.append("# from = the gate (checkpoint order) that opens the section, 0 = the start; spawn = [x, y, z, yaw, pitch] (tsf_sections.py)")
                out.append("respawn-sections:")
                for s in secs: out.append("  - %s" % json.dumps(s))
                out.append("respawn-rocket: %s   # owner 2026-12-07: one weak rocket after every death (never more than 1), its boost cut to ~1/3 of a normal rocket" % json.dumps(ROCKET))
            elif l.startswith("rockets:"):
                out.append("rockets: 0             # owner 2026-12-06: TSF is flown with no fireworks, like MCC (2026-12-07: only the weak respawn rocket)")
            else: out.append(l)
            i += 1
        open(fn, "wb").write(nl.join(out).encode("utf-8"))


if __name__ == "__main__":
    res = {}
    for N in (1, 2, 3, 4):
        print("tunnel %d" % N); res[N] = run(N)
        if WRITE: write(N, res[N])
    json.dump(res, open(os.path.join(HERE, "tsf_sections.json"), "w"), indent=1)
    if WRITE: print("map.yml updated (imported + _staged)")
