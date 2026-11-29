"""Renders of the BUILT plaza standings: real blocks read from the staging world's region files + the real display/armour-stand
entities recorded by a mineflayer bot (positions, scales, translations, block states, text, head profile, shirt colour).
Display boxes are voxelised (a cell is filled when the box covers at least 45 % of it on every axis), so a half-block cap shows as a
full block: the image is schematic, the numbers in the dump are exact.

    python render_built.py <region folder> <dump.json> <out prefix> [views...]
views: top, spawn_left, spawn_right, spawn_both, riser, teams, signs
"""
import sys, os, json, math, zlib
import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.abspath(os.path.join(HERE, "..", "..", "..", "tools")))
import engine
from engine import Grid, Cam, render, text_label, statue, font
import mca

DYE = dict(engine.DYE_RGB)
DYE.update({"white": (236, 238, 238), "gray": (62, 68, 71), "light_gray": (142, 142, 135), "black": (20, 21, 25), "brown": (114, 71, 40),
            "magenta": (190, 70, 180)})
NAMED = {
    "gold_block": (246, 208, 61), "iron_block": (205, 208, 212), "copper_block": (192, 107, 79), "smooth_quartz": (236, 230, 222),
    "quartz_block": (236, 230, 222), "quartz_pillar": (232, 226, 218), "chiseled_quartz_block": (231, 226, 217),
    "cut_sandstone": (222, 205, 160), "smooth_sandstone": (222, 205, 160), "sandstone": (222, 205, 160), "chiseled_sandstone": (216, 200, 156),
    "polished_blackstone": (52, 48, 56), "polished_blackstone_bricks": (46, 42, 50), "stone_bricks": (125, 124, 126), "stone": (125, 125, 125),
    "andesite": (135, 138, 137), "polished_andesite": (140, 142, 141), "bricks": (150, 96, 82), "granite": (150, 104, 86),
    "terracotta": (152, 94, 67), "smooth_stone": (165, 165, 165), "polished_granite": (160, 110, 92), "mossy_stone_bricks": (112, 126, 100),
    "cracked_stone_bricks": (118, 118, 120), "chiseled_stone_bricks": (120, 120, 122), "grass_block": (96, 150, 60), "dirt": (134, 96, 67),
    "moss_block": (89, 109, 40), "rooted_dirt": (130, 95, 70), "sand": (235, 220, 160), "gravel": (130, 125, 120),
    "deepslate_tiles": (60, 60, 64), "calcite": (225, 226, 220), "oak_log": (110, 85, 50), "oak_planks": (162, 130, 78),
    "red_nether_bricks": (110, 30, 32), "red_nether_brick_stairs": (110, 30, 32), "quartz_stairs": (236, 230, 222),
    "stone_brick_wall": (125, 124, 126), "polished_blackstone_wall": (52, 48, 56), "stone_brick_slab": (125, 124, 126),
    "end_rod": (240, 240, 235), "lantern": (250, 220, 130), "water": (60, 120, 200), "bedrock": (60, 60, 60), "netherrack": (110, 50, 50),
}
EMIT = {"sea_lantern": (176, 206, 196), "ochre_froglight": (240, 190, 80), "lantern": (250, 220, 130), "glowstone": (240, 200, 120), "end_rod": (240, 240, 235)}
SKIP = {"barrier", "light", "air", "cave_air", "void_air", "short_grass", "tall_grass", "fern", "poppy", "dandelion", "cornflower", "allium", "red_tulip",
        "orange_tulip", "oxeye_daisy", "azure_bluet", "pink_tulip", "lily_of_the_valley", "dead_bush", "moss_carpet"}


def hashcol(n):
    h = zlib.crc32(n.encode())
    return (90 + h % 100, 90 + (h >> 8) % 100, 90 + (h >> 16) % 100)


def rgb_for(name):
    if name in NAMED:
        return NAMED[name], 1.0, 0.0
    if name in EMIT:
        return EMIT[name], 1.0, 1.0
    if name.endswith("_leaves"):
        return (60, 110, 40), 1.0, 0.0
    for suf in ("_stained_glass_pane", "_stained_glass"):
        if name.endswith(suf):
            return DYE.get(name[:-len(suf)], (200, 220, 230)), 0.35, 0.0
    if name.endswith("glass") or name.endswith("glass_pane"):
        return (210, 232, 240), 0.28, 0.0
    for suf, k in (("_concrete_powder", 0.95), ("_concrete", 0.93), ("_wool", 1.0), ("_terracotta", 0.62), ("_carpet", 1.0)):
        if name.endswith(suf):
            c = DYE.get(name[:-len(suf)])
            if c:
                return tuple(int(v * k) for v in c), 1.0, 0.0
    if name.endswith("_stairs") or name.endswith("_slab") or name.endswith("_wall"):
        return rgb_for(name.rsplit("_", 1)[0] + "s") if False else (hashcol(name), 1.0, 0.0)
    return hashcol(name), 1.0, 0.0


MATS = {}


def mid(name):
    if name not in MATS:
        c, a, e = rgb_for(name)
        engine.mat("b_" + name, c, alpha=a, emit=e)
        MATS[name] = engine.IDX["b_" + name]
    return MATS[name]


def refresh_palette():
    engine.PAL_RGB_NP = np.array(engine.PAL_RGB, dtype=np.float32)
    engine.PAL_A_NP = np.array(engine.PAL_A, dtype=np.float32)
    engine.PAL_E_NP = np.array(engine.PAL_E, dtype=np.float32)


U0, U1, Z0, Z1, Y0, Y1 = -56, 56, 28, 135, 60, 125


def make_grid(blocks):
    g = Grid(U0, U1, -Z1 - 1, -Z0 - 1, Y0 - 70, Y1 - 70)
    for (x, y, z), (name, props) in blocks.items():
        if name in SKIP or not (U0 <= x <= U1 and Z0 <= z <= Z1 and Y0 <= y <= Y1):
            continue
        g.set(x, -z - 1, y - 70, mid(name))
    return g


def vox_box(g, x0, y0, z0, x1, y1, z1, name):
    m = mid(name)
    for x in range(math.floor(x0), math.ceil(x1)):
        ox = min(x1, x + 1) - max(x0, x)
        if ox < 0.45:
            continue
        for y in range(math.floor(y0), math.ceil(y1)):
            oy = min(y1, y + 1) - max(y0, y)
            if oy < 0.45:
                continue
            for z in range(math.floor(z0), math.ceil(z1)):
                oz = min(z1, z + 1) - max(z0, z)
                if oz < 0.45:
                    continue
                g.set(x, -z - 1, y - 70, m)


def add_displays(g, ents):
    for e in ents:
        if e["name"] != "block_display" or not e.get("block") or not e.get("scale"):
            continue
        s = e["scale"]
        if min(s) <= 0.001:
            continue
        t = e.get("trans") or [0, 0, 0]
        x0, y0, z0 = e["x"] + t[0], e["y"] + t[1], e["z"] + t[2]
        vox_box(g, x0, y0, z0, x0 + s[0], y0 + s[1], z0 + s[2], e["block"])


def gp(x, y, z):
    return (x, -z, y - 70)


def parse_lines(text):
    return [t for t in text.split("\n")]


def overlays(img, dep, cam, ents, labels=True, statue_scale=1.6, maxd=130):
    pos = cam.pos
    stands = [e for e in ents if e["name"] == "armor_stand"]
    stands.sort(key=lambda e: -np.linalg.norm(np.array(gp(e["x"], e["y"], e["z"])) - pos))
    for e in stands:
        p = np.array(gp(e["x"], e["y"], e["z"]))
        if np.linalg.norm(p - pos) > maxd:
            continue
        sh = e.get("shirt")
        shirt = (sh >> 16 & 255, sh >> 8 & 255, sh & 255) if sh is not None else (200, 200, 200)
        img = statue(img, dep, cam, tuple(p), (236, 190, 150), shirt, hair=(60, 40, 30), h_blocks=1.975 * statue_scale)
    if labels:
        texts = [e for e in ents if e["name"] == "text_display" and e.get("text") and not e["text"].strip() == ""]
        texts.sort(key=lambda e: -np.linalg.norm(np.array(gp(e["x"], e["y"], e["z"])) - pos))
        for e in texts:
            p = np.array(gp(e["x"], e["y"], e["z"]))
            if np.linalg.norm(p - pos) > maxd:
                continue
            ls = parse_lines(e["text"])
            sc = (e.get("scale") or [1, 1, 1])[0]
            lines = []
            for i, t in enumerate(ls):
                col = (255, 215, 80) if i == 0 else (255, 240, 120) if ("⛃" in t) else (255, 255, 255)
                lines.append((t, col))
            img = text_label(img, dep, cam, tuple(p), lines, scale=sc)
    return img


def title(img, t, sub=None, h=56):
    W_, H_ = img.size
    out = Image.new("RGB", (W_, H_ + h), (22, 26, 38))
    out.paste(img, (0, h))
    d = ImageDraw.Draw(out)
    d.text((14, h * 0.36), t, font=font(22), fill=(255, 215, 80), anchor="lm")
    if sub:
        d.text((14, h * 0.8), sub, font=font(13, False), fill=(190, 200, 220), anchor="lm")
    return out


def eye(g, ents, pos, look, size=(1100, 620), vfov=70, maxd=300, labels=True):
    cam = Cam(gp(*pos), gp(*look), vfov=vfov, size=size)
    img, dep = render(g, cam, maxd=maxd)
    return overlays(img, dep, cam, ents, labels=labels), cam


def top(g, ents, size=(1000, 1000), span=110, cx=0.5, cz=80.5, labels=True):
    cam = Cam((cx, -cz, 200), (cx, -cz, 0), vfov=40, size=size, ortho=span, up=(0, 1, 0))
    img, dep = render(g, cam, maxd=400)
    d = ImageDraw.Draw(img)
    # rank / coins annotations at the label positions (plaza labels only)
    for e in ents:
        if e["name"] != "text_display" or not e.get("text"):
            continue
        lines = e["text"].split(chr(10))
        if not (len(lines) >= 3 and lines[0][:1].isdigit() and "⛃" in lines[1]) and not lines[0].startswith("YOUR"):
            continue
        P, _ = cam.project(gp(e["x"], 70, e["z"]))
        if P is None or not (0 <= P[0] < size[0] and 0 <= P[1] < size[1]):
            continue
        t = lines[0] if lines[0][:1].isdigit() else "you"
        d.text((P[0], P[1]), t, font=font(span < 70 and 16 or 12), fill=(255, 255, 255), anchor="mm", stroke_width=2, stroke_fill=(0, 0, 0))
        if span < 70 and len(lines) > 2:
            d.text((P[0], P[1] + 18), lines[2], font=font(12, False), fill=(255, 235, 150), anchor="mm", stroke_width=2, stroke_fill=(0, 0, 0))
    return img, cam


def main():
    region, dump, outp = sys.argv[1], sys.argv[2], sys.argv[3]
    views = sys.argv[4:] or ["top", "spawn_left", "spawn_right"]
    cache = os.path.join(os.path.dirname(dump), "blocks.pkl")
    import pickle
    if os.path.exists(cache) and os.path.getmtime(cache) > os.path.getmtime(os.path.join(region, "r.0.0.mca")):
        blocks = pickle.load(open(cache, "rb"))
    else:
        w = mca.World(region)
        blocks = w.box(U0, U1, Y0, Y1, Z0, Z1)
        pickle.dump(blocks, open(cache, "wb"))
    ents = json.load(open(dump, encoding="utf-8"))
    g = make_grid(blocks)
    add_displays(g, ents)
    refresh_palette()
    tag = os.path.basename(dump).replace(".json", "")
    for v in views:
        if v == "top":
            img, cam = top(g, ents)
            img = overlays(img, np.full((img.size[1], img.size[0]), 1e9, np.float32), cam, [e for e in ents if e["name"] == "armor_stand"], labels=False)
            title(img, f"Plaza top-down: {tag}", "north up; displays voxelised").save(f"{outp}_top.png")
        elif v == "top_west":
            img, cam = top(g, ents, size=(900, 900), span=46, cx=-26, cz=80.5)
            img = overlays(img, np.full((img.size[1], img.size[0]), 1e9, np.float32), cam, [e for e in ents if e["name"] == "armor_stand"], labels=False, statue_scale=1.6)
            title(img, f"West wing top-down (riser r 21-33.5): {tag}", "north up").save(f"{outp}_top_west.png")
        elif v == "top_east":
            img, cam = top(g, ents, size=(900, 900), span=46, cx=29, cz=80.5)
            title(img, f"East wing top-down (team slots at r 32.8): {tag}", "north up; displays voxelised").save(f"{outp}_top_east.png")
        elif v == "spawn_left":
            img, _ = eye(g, ents, (0.5, 72.6, 100.5), (-26, 75, 82), size=(1200, 640))
            title(img, f"Eye level from the spawn, west wing (Player Rankings): {tag}").save(f"{outp}_spawn_left.png")
        elif v == "spawn_right":
            img, _ = eye(g, ents, (0.5, 72.6, 100.5), (30, 76, 80), size=(1200, 640))
            title(img, f"Eye level from the spawn, east wing (Teams): {tag}").save(f"{outp}_spawn_right.png")
        elif v == "spawn_both":
            img, _ = eye(g, ents, (0.5, 72.6, 112), (0.5, 80, 70), size=(1400, 600), vfov=100)
            title(img, f"Looking over the plaza from the south edge: {tag}").save(f"{outp}_both.png")
        elif v == "riser":
            img, _ = eye(g, ents, (-6, 74, 82), (-30, 74, 80), size=(1200, 640), vfov=75)
            title(img, f"Riser close-up from inside the ring: {tag}").save(f"{outp}_riser.png")
        elif v == "teams":
            img, _ = eye(g, ents, (6, 76, 80), (32, 78, 80), size=(1200, 640), vfov=80)
            title(img, f"Team wing from inside the ring: {tag}").save(f"{outp}_teams.png")
        elif v == "signs":
            img, _ = eye(g, ents, (0.5, 80, 80.5), (-39, 92, 80.5), size=(1100, 600), vfov=80)
            title(img, f"West gantry from the plaza centre: {tag}").save(f"{outp}_sign_west.png")
            img, _ = eye(g, ents, (0.5, 80, 80.5), (39, 96, 80.5), size=(1100, 600), vfov=80)
            title(img, f"East gantry from the plaza centre: {tag}").save(f"{outp}_sign_east.png")
        print("done", v, flush=True)


if __name__ == "__main__":
    main()
