"""Import "Parkour Warrior 28" (Lighted Technology, datapack PKW1.0_CORE by La Feverenn; github.com/LightedTechnology/
Parkour-Warrior-28) 1:1 as the Parkour Warrior map `mcc28_full` (map format `hub`, see map/HubCourse.java).

DATA ONLY. The download is untrusted: the world is parsed, the datapack's .mcfunction files are read as TEXT (regexes),
nothing is executed. Run with `python -I` (stdlib only):

    python -I tools/pw28_import.py <upgraded region dir> <original world dir> <out dir>

<upgraded region dir>  the map's region folder after one load on Paper 1.21.1 (block states already 1.21.1)
<original world dir>   the extracted download ("Parkour Warrior 28 [v2.0.0]": datapacks/Core + generated/.../structures)
writes <out>/mcc28_full.mcmi.gz (MCMI v1, world coordinates) and <out>/course.txt (+ <out>/import_report.json)

What the importer does
  * blocks: every block of the world, as it is (lobby, five zones, fork, three endings). Nothing is converted or removed,
    except the cells the datapack animates (they become `cycle` lines) and the bridge rows of M5-1 (restored to the
    full bridge; the save caught two holes of the moving wave). Entities are not imported (invisible item frames holding
    resource-pack paper props, 16 pigs, the datapack's markers/armor stands).
  * checkpoints: the datapack's `checkpoint` markers (load.mcfunction) become the course graph: hub = c0/c20/../c80,
    main M<s>-<i> starts at c<20(s-1)+10+i>, bonus B<s>-<i> at c<20(s-1)+i>, the fork at c100/c101, endings at ce1e |
    ce1m ce2m ce3m | ce1h ce2h ce3h. A checkpoint is taken within 6 blocks of its marker (datapack: distance=..6) -> pad
    box around the marker. The 3rd bonus challenge and every ending end in the map's nether portal (datapack:
    `if block ~ ~ ~ nether_portal`) -> pad / finish box = that portal. Fall: feet more than 16 below the last
    checkpoint's marker (datapack: belowtrigger 16) -> kill Y = entry marker Y - 16.
  * names / zones: langpack.mcfunction (t<k> = challenge starting at checkpoint k, te1e.. endings, chat_zone_<n>).
  * animated sections (backend/anim/*.mcfunction) -> `cycle` lines: block frames the plugin plays on the game clock.
    Interval = mean of the datapack's Binomial(100, p) roll + 1 tick (b1-2 41, m3-2 34, b3-1 21, b4-2 34, b5-1 21,
    m5-1 51, hb6-2 21). b1-2 / b3-1 / m3-2 / b5-1 swap the structure templates; b4-2 turnstiles (one gap turning round
    the post); hb6-2 walls (panes + barrier on both sides, on/off); m5-1 the moving wave of the Waving Bridge,
    simulated tick by tick exactly as the datapack does it (summon every 51 ticks, step 1 block per 3 ticks, carve 5 rows
    within 39 blocks, refill behind by cloning, die beyond 44).
"""
import gzip, json, os, re, struct, sys, collections

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from mc6world import chunks_of_region, nbt, prop_name, unpack_modern  # noqa: E402

AIRS = {"minecraft:air", "minecraft:cave_air", "minecraft:void_air"}
AIR = "minecraft:air"
MAP_ID = "mcc28_full"


# ------------------------------------------------------------------------------------------------ world

def read_world(region_dir):
    blocks, tiles = {}, []
    for f in sorted(os.listdir(region_dir)):
        if not (f.startswith("r.") and f.endswith(".mca")):
            continue
        for ch in chunks_of_region(os.path.join(region_dir, f)):
            cx, cz = ch["xPos"], ch["zPos"]
            for s in ch.get("sections", []):
                bs = s.get("block_states")
                if not bs:
                    continue
                pal = [prop_name(p) for p in bs["palette"]]
                if len(pal) == 1:
                    if pal[0] in AIRS:
                        continue
                    idx = [0] * 4096
                else:
                    idx = unpack_modern(bs["data"], len(pal))
                x0, y0, z0 = cx * 16, s["Y"] * 16, cz * 16
                for i, p in enumerate(idx):
                    st = pal[p]
                    if st in AIRS:
                        continue
                    blocks[(x0 + (i & 15), y0 + (i >> 8), z0 + ((i >> 4) & 15))] = st
            tiles.extend(ch.get("block_entities", []) or [])
    return blocks, tiles


def plain(v):
    """JSON text component -> plain text."""
    try:
        j = json.loads(v)
    except Exception:
        return v
    def walk(o):
        if isinstance(o, str):
            return o
        if isinstance(o, list):
            return "".join(walk(x) for x in o)
        if isinstance(o, dict):
            return walk(o.get("text", "")) + "".join(walk(x) for x in o.get("extra", []))
        return ""
    return walk(j)


def signs(tiles, blocks):
    out = []
    for t in tiles:
        if not str(t.get("id", "")).endswith("sign"):
            continue
        ft = t.get("front_text") or {}
        lines = [plain(m) for m in ft.get("messages", [])][:4]
        while len(lines) < 4:
            lines.append("")
        p = (t["x"], t["y"], t["z"])
        if p in blocks and any(l.strip() for l in lines):
            out.append((p, [l.replace("|", "/") for l in lines]))
    return sorted(out)


# ------------------------------------------------------------------------------------------------ datapack (text only)

def legacy(s):
    s = s.strip()
    if s.startswith('"') and s.endswith('"'):
        s = s[1:-1]
    return s.replace("\\'", "'").replace('\\"', '"')


def strip_codes(s):
    return re.sub("§.", "", s).strip()


def read_datapack(world_dir):
    fn = os.path.join(world_dir, "datapacks", "Core", "data", "m", "functions")
    rd = lambda rel: open(os.path.join(fn, rel), encoding="utf-8").read()
    load = rd("load.mcfunction")
    markers = {}
    for m in re.finditer(r"summon marker (-?\d+) (-?\d+) (-?\d+) \{(.*)\}", load):
        x, y, z, body = int(m.group(1)), int(m.group(2)), int(m.group(3)), m.group(4)
        tags = [t.strip().strip('"') for t in re.search(r"Tags:\[([^\]]*)\]", body).group(1).split(",")]
        tag = [t for t in tags if t not in ("reload", "checkpoint", "phantom")][0]
        rot = re.search(r"Rotation:\[(-?[\d.]+)f\]", body)
        # summon with integer x/z: the entity stands on the block centre
        markers[tag] = dict(x=x + 0.5, y=float(y), z=z + 0.5, bx=x, by=y, bz=z, yaw=float(rot.group(1)) if rot else 0.0)
    lang = {}
    for m in re.finditer(r"summon marker ~ ~ ~ \{CustomName:'(.*?)',Tags:\[([^\]]*)\]", rd("backend/langpack.mcfunction")):
        for t in [t.strip().strip('"') for t in m.group(2).split(",")]:
            if t not in ("reload", "ico", "txt"):
                lang[t] = legacy(m.group(1))
    gen = rd("backend/anim/generate.mcfunction")
    stands = [(m.group(4), int(m.group(1)), int(m.group(2)), int(m.group(3)))
              for m in re.finditer(r'summon armor_stand (-?\d+) (-?\d+) (-?\d+) \{Tags:\["anim","([\w-]+)"\]', gen)]
    rolls = {m.group(1): int(m.group(2)) for m in re.finditer(r"execute as @e\[tag=([\w-]+)\] run function m:utils/random(\d+)", gen)}
    return markers, lang, stands, rolls


def read_structure(world_dir, name):
    raw = gzip.decompress(open(os.path.join(world_dir, "generated", "minecraft", "structures", name + ".nbt"), "rb").read())
    t = nbt(raw)
    pal = [prop_name(p) for p in t["palette"]]
    out = {}
    for b in t["blocks"]:
        x, y, z = b["pos"]
        out[(x, y, z)] = pal[b["state"]]
    return out, t["size"]


# ------------------------------------------------------------------------------------------------ animations -> cycles

# Binomial(100, p) mean of utils/random<NN> (predicates fifth / third / ... = random_chance p); the state changes when the
# counter passes the roll, i.e. every roll + 1 ticks.
P = {1: 0.01, 20: 0.20, 33: 0.33, 40: 0.40, 50: 0.50}


def interval(rolls, tag):
    return int(round(100 * P[rolls[tag]])) + 1


def swap_cycle(world_dir, at, states, clear=None):
    """Frames = the templates placed in order (structure air included), on top of a cleared box (b5-1)."""
    tmpl = [read_structure(world_dir, s)[0] for s in states]
    cells = set()
    for t in tmpl:
        cells |= set(t)
    if clear:
        for dx in range(clear[0] + 1):
            for dy in range(clear[1] + 1):
                for dz in range(clear[2] + 1):
                    cells.add((dx, dy, dz))
    cells = sorted(cells)
    frames = []
    prev = None
    for t in tmpl:
        fr = {}
        for c in cells:
            if c in t:
                fr[c] = t[c]
            elif clear:
                fr[c] = AIR
            else:
                fr[c] = prev[c] if prev else None
        frames.append(fr)
        prev = fr
    # cells a template never sets keep the world block: resolved by the caller (None)
    return [(at[0] + c[0], at[1] + c[1], at[2] + c[2]) for c in cells], [[fr[c] for c in cells] for fr in frames]


def turnstile_cycle(at):
    """b4-2: setblock pane at the post's front, turn 90, front = air. Steady state: one gap going round W, N, E, S."""
    x, y, z = at
    sides = [("S", (x, y, z + 1), "minecraft:red_stained_glass_pane"), ("W", (x - 1, y, z), "minecraft:black_stained_glass_pane"),
             ("N", (x, y, z - 1), "minecraft:red_stained_glass_pane"), ("E", (x + 1, y, z), "minecraft:black_stained_glass_pane")]
    gaps = ["W", "N", "E", "S"]
    cells = [s[1] for s in sides]
    frames = [[AIR if s[0] == g else s[2] for s in sides] for g in gaps]
    return cells, frames


def walls_cycle(at):
    """hb6-2: animstate 1 = panes (2 high) + barrier on top at ^2 and ^-2; animstate 2 = air. Facing south: ^2 = x + 2."""
    x, y, z = at
    cells, on = [], []
    for dx in (-2, 2):
        cells += [(x + dx, y, z), (x + dx, y + 1, z), (x + dx, y + 2, z)]
        on += ["minecraft:red_stained_glass_pane", "minecraft:red_stained_glass_pane", "minecraft:barrier"]
    return cells, [[AIR] * len(cells), on]


def runner_cycle(blocks, at, period):
    """m5-1, simulated like the datapack (tick.mcfunction runs backend/anim/m5-1 every tick):
         anim += 1; anim > roll -> summon runner at the stand; every runner: animstate 1,2,3,1..; on 2: dist > 44 -> kill,
         dist <= 39 -> fill ~-1 ~ ~ ~1 ~ ~5 air destroy; clone row ~6 to ~5; tp ~ ~ ~-1; then anim = 0 if it passed.
       Returns the cells and one frame per tick of the steady-state period."""
    sx, sy, sz = at
    xs = (sx - 1, sx, sx + 1)
    zmin, zmax = sz - 50, sz + 12
    grid = {(x, z): blocks.get((x, sy, z), AIR) for x in xs for z in range(zmin, zmax + 1)}
    anim, runners, hist = 0, [], []
    roll = period - 1
    for t in range(period * 12):
        anim += 1
        if anim > roll:
            runners.append([sz, 0])
        alive = []
        for r in runners:
            r[1] = r[1] + 1
            if r[1] >= 4:
                r[1] = 1
            if r[1] == 2:
                z = r[0]
                d = abs(sz - z)
                if d > 44:
                    continue
                if d <= 39:
                    for x in xs:
                        for zz in range(z, z + 6):
                            grid[(x, zz)] = AIR
                for x in xs:
                    grid[(x, z + 5)] = grid[(x, z + 6)]
                r[0] = z - 1
            alive.append(r)
        runners = alive
        if anim > roll:
            anim = 0
        hist.append(dict(grid))
    last = hist[-period:]
    assert all(hist[-period - 1 - k] == hist[-1 - k] for k in range(period)), "runner simulation is not periodic"
    changing = sorted(c for c in grid if len({h[c] for h in last}) > 1)
    cells = [(x, sy, z) for x, z in changing]
    frames = [[h[c] for c in changing] for h in last]
    return cells, frames


# ------------------------------------------------------------------------------------------------ course graph

def pad_box(mk, r=4, down=2, up=3):
    """Datapack: a checkpoint is taken within 6 blocks of its marker. Box of feet blocks well inside that sphere."""
    return (mk["bx"] - r, mk["by"] - down, mk["bz"] - r, mk["bx"] + r, mk["by"] + up, mk["bz"] + r)


def portals(blocks):
    pts = sorted(p for p, s in blocks.items() if s.startswith("minecraft:nether_portal"))
    groups = []
    for p in pts:
        for g in groups:
            if any(abs(p[0] - q[0]) <= 1 and abs(p[1] - q[1]) <= 1 and abs(p[2] - q[2]) <= 1 for q in g):
                g.append(p)
                break
        else:
            groups.append([p])
    return [(min(q[0] for q in g), min(q[1] for q in g), min(q[2] for q in g), max(q[0] for q in g), max(q[1] for q in g), max(q[2] for q in g)) for g in groups]


def nearest_portal(boxes, mk):
    return min(boxes, key=lambda b: ((b[0] + b[3]) / 2 - mk["x"]) ** 2 + ((b[2] + b[5]) / 2 - mk["z"]) ** 2)


def write_mcmi(path, blocks):
    names, idx, rows = [], {}, []
    for (x, y, z), s in sorted(blocks.items()):
        if s not in idx:
            idx[s] = len(names)
            names.append(s)
        rows.append((x, y, z, idx[s]))
    with gzip.open(path, "wb", compresslevel=9) as f:
        f.write(b"MCMI")
        f.write(struct.pack(">i", 1))
        f.write(struct.pack(">i", len(names)))
        for n in names:
            b = n.encode("utf-8")
            f.write(struct.pack(">H", len(b)))
            f.write(b)
        f.write(struct.pack(">i", len(rows)))
        buf = bytearray()
        for r in rows:
            buf += struct.pack(">hhhi", *r)
        f.write(bytes(buf))
    return len(names), len(rows)


def main(argv):
    region, world_dir, out = argv[1], argv[2], argv[3]
    os.makedirs(out, exist_ok=True)
    blocks, tiles = read_world(region)
    markers, lang, stands, rolls = read_datapack(world_dir)
    report = {"blocks_read": len(blocks)}

    # ---- animations
    cycles = []
    for tag, x, y, z in stands:
        at = (x, y, z)
        if tag == "b1-2":
            cells, frames = swap_cycle(world_dir, at, ["b1-2-1", "b1-2-2"])
            snd = [(int(a), int(b), int(c)) for a, b, c in re.findall(r"playsound block.stone.break block @s (-?\d+) (-?\d+) (-?\d+)",
                                                                       open(os.path.join(world_dir, "datapacks", "Core", "data", "m", "functions", "backend", "anim", "b1-2.mcfunction"), encoding="utf-8").read())]
            cycles.append(dict(ob="B1-2", tag=tag, step=interval(rolls, tag), cells=cells, frames=frames, sounds=snd, sound="block.stone.break", destroy=False))
        elif tag.startswith("m3-2-"):
            cells, frames = swap_cycle(world_dir, at, ["m3-2-1", "m3-2-2", "m3-2-3", "m3-2-2"])
            cycles.append(dict(ob="M3-2", tag=tag, step=interval(rolls, tag), cells=cells, frames=frames, sounds=[(x + 5, y, z + 1)], sound="block.stone.break", destroy=False))
        elif tag.startswith("b3-1-"):
            cells, frames = swap_cycle(world_dir, at, [tag + "-1", tag + "-2"])
            cycles.append(dict(ob="B3-1", tag=tag, step=interval(rolls, tag), cells=cells, frames=frames, sounds=[(x + 5, y, z + 3)], sound="block.stone.break", destroy=False))
        elif tag == "b5-1":
            cells, frames = swap_cycle(world_dir, at, ["b5-1-1", "b5-1-2"], clear=(18, 0, 6))
            cycles.append(dict(ob="B5-1", tag=tag, step=interval(rolls, tag), cells=cells, frames=frames, sounds=[], sound="", destroy=True))
        elif tag == "b4-2":
            cells, frames = turnstile_cycle(at)
            cycles.append(dict(ob="B4-2", tag=tag, step=interval(rolls, tag), cells=cells, frames=frames, sounds=[], sound="", destroy=False))
        elif tag == "hb6-2":
            cells, frames = walls_cycle(at)
            cycles.append(dict(ob="E-HARD-2", tag=tag, step=interval(rolls, tag), cells=cells, frames=frames, sounds=[], sound="", destroy=True))
        elif tag == "m5-1":
            # the save caught the wave mid-run: restore the bridge rows (the pattern of the intact row next to the stand)
            sx, sy, sz = at
            row = [blocks.get((sx + dx, sy, sz), AIR) for dx in (-1, 0, 1)]
            fixed = 0
            for zz in range(sz - 39, sz + 6):
                for k, dx in enumerate((-1, 0, 1)):
                    if blocks.get((sx + dx, sy, zz)) != row[k]:
                        blocks[(sx + dx, sy, zz)] = row[k]
                        fixed += 1
            report["m5-1 bridge cells restored"] = fixed
            per = interval(rolls, tag)
            cells, frames = runner_cycle(blocks, at, per)
            cycles.append(dict(ob="M5-1", tag=tag, step=1, cells=cells, frames=frames, sounds=[], sound="", destroy=True))
        else:
            raise SystemExit("unknown anim " + tag)
    # cells a swap template leaves unset keep the world block; animated cells leave the static store
    for c in cycles:
        for i, p in enumerate(c["cells"]):
            for fr in c["frames"]:
                if fr[i] is None:
                    fr[i] = blocks.get(p, AIR)
        # a cell that is the same in every frame is static (the first change would set it anyway)
        keep = [i for i in range(len(c["cells"])) if len({fr[i] for fr in c["frames"]}) > 1]
        for i, p in enumerate(c["cells"]):
            if i not in keep:
                st = c["frames"][0][i]
                if st == AIR:
                    blocks.pop(p, None)
                else:
                    blocks[p] = st
            else:
                blocks.pop(p, None)
        c["cells"] = [c["cells"][i] for i in keep]
        c["frames"] = [[fr[i] for i in keep] for fr in c["frames"]]
    report["cycles"] = {c["tag"] + "@" + ",".join(map(str, c["cells"][0])): {"frames": len(c["frames"]), "step": c["step"], "cells": len(c["cells"])} for c in cycles}

    # ---- course graph
    M = markers
    pbox = portals(blocks)
    report["portals"] = pbox
    title = lambda k: strip_codes(lang.get(k, ""))
    L = []
    L.append("# Parkour Warrior map '%s': Parkour Warrior 28 (MCC 28) imported 1:1. Generated by tools/pw28_import.py from the" % MAP_ID)
    L.append("# downloaded world (blocks) and its datapack (checkpoint markers, texts, animations; read as text, never run).")
    L.append("# The datapack's command logic is replaced by the plugin: hubs / pads / kill heights below, animations as cycles.")
    L.append("format hub")
    L.append("map " + MAP_ID)
    L.append("title MCC 28 Parkour Warrior")
    L.append("blocks %s.mcmi.gz" % MAP_ID)
    L.append("credit Parkour Warrior 28 by Lighted Technology (datapack PKW1.0_CORE by La Feverenn)")
    st = M["cnull"]
    L.append("start %.1f %.1f %.1f %.1f" % (st["x"], st["y"], st["z"], 0.0))

    def pos(mk):
        return "%.1f %.1f %.1f %.1f" % (mk["x"], mk["y"], mk["z"], mk["yaw"])

    def area(a, b, pad=5):
        return "%d %d %d %d" % (min(a["bx"], b[0]) - pad, min(a["bz"], b[1]) - pad, max(a["bx"], b[0]) + pad, max(a["bz"], b[1]) + pad)

    def ob(oid, entry, padbox, name):
        cx, cz = (padbox[0] + padbox[3]) // 2, (padbox[2] + padbox[5]) // 2
        L.append("ob %s entry %s pad %d %d %d %d %d %d kill %d area %s name %s" % (
            oid, pos(entry), *padbox, entry["by"] - 16, area(entry, (cx, cz)), name))

    for s in range(1, 6):
        L.append("zone %d %s" % (s, strip_codes(lang.get("chat_zone_%d" % s, "Zone %d" % s))))
    for s in range(1, 6):
        b = 20 * (s - 1)
        hub, bonus = M["c%d" % b], M["c%d" % (b + 1)]
        L.append("hub %d %s bonus %s" % (s, pos(hub), pos(bonus)))
        nxt_hub = M["c%d" % (b + 20)]
        for i in (1, 2, 3):
            e = M["c%d" % (b + 10 + i)]
            pmk = M["c%d" % (b + 11 + i)] if i < 3 else nxt_hub
            ob("M%d-%d" % (s, i), e, pad_box(pmk), title("t%d" % (b + 10 + i)))
        for i in (1, 2, 3):
            e = M["c%d" % (b + i)]
            pb = pad_box(M["c%d" % (b + i + 1)]) if i < 3 else nearest_portal(pbox, e)
            ob("B%d-%d" % (s, i), e, pb, title("t%d" % (b + i)))
    L.append("fork %s" % pos(M["c101"]))
    ends = {"EASY": ["ce1e"], "MEDIUM": ["ce1m", "ce2m", "ce3m"], "HARD": ["ce1h", "ce2h", "ce3h"]}
    for d, tags in ends.items():
        fin = nearest_portal(pbox, M[tags[-1]])
        for i, tg in enumerate(tags):
            pb = pad_box(M[tags[i + 1]]) if i + 1 < len(tags) else fin
            ob("E-%s-%d" % (d, i + 1), M[tg], pb, title("te" + tg[2:]))
        L.append("finish %s %d %d %d %d %d %d" % (d, *fin))
    # spectator views (pitch 90 = straight down)
    L.append("overview Start 0.5 30 20 35")
    for s in range(1, 6):
        h = M["c%d" % (20 * (s - 1))]
        L.append("overview %s %.1f %.1f %.1f 60" % (strip_codes(lang.get("chat_zone_%d" % s, "Zone %d" % s)), h["x"] - 30, h["y"] + 35, h["z"] + 40))
    f = M["c101"]
    L.append("overview Endings %.1f %.1f %.1f 50" % (f["x"], f["y"] + 40, f["z"] + 30))
    for p, lines in signs(tiles, blocks):
        L.append("sign %d %d %d %s" % (p[0], p[1], p[2], "|".join(lines)))
    for c in cycles:
        pal = []
        for fr in c["frames"]:
            for s in fr:
                if s not in pal:
                    pal.append(s)
        assert len(pal) <= 36
        L.append("cycle %s %s step %d phase 0 destroy %s" % (c["ob"], c["tag"], c["step"], "true" if c["destroy"] else "false"))
        L.append("  palette " + " ".join(pal))
        for i, p in enumerate(c["cells"]):
            L.append("  cell %d %d %d %s" % (p[0], p[1], p[2], "".join("0123456789abcdefghijklmnopqrstuvwxyz"[pal.index(fr[i])] for fr in c["frames"])))
        for sp in c["sounds"]:
            L.append("  sound %d %d %d %s" % (sp[0], sp[1], sp[2], c["sound"]))
        L.append("end")
    with open(os.path.join(out, "course.txt"), "w", encoding="utf-8", newline="\n") as fh:
        fh.write("\n".join(L) + "\n")
    np_, nb = write_mcmi(os.path.join(out, MAP_ID + ".mcmi.gz"), blocks)
    report["palette"], report["blocks_written"] = np_, nb
    report["signs"] = len(signs(tiles, blocks))
    with open(os.path.join(out, "import_report.json"), "w", encoding="utf-8") as fh:
        json.dump(report, fh, indent=1)
    print(json.dumps({k: v for k, v in report.items() if k != "cycles"}), len(cycles), "cycles")


if __name__ == "__main__":
    main(sys.argv)
