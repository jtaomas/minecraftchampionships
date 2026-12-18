"""Bakes the 16x16 icons of the offhand card map (CardMap.java) from the local vanilla client jar.

Reads every Material name used in BingoItem.java, resolves its item model in the 1.21.1 client jar
(%APPDATA%/.minecraft/versions/1.21.1/1.21.1.jar, never downloaded) and draws it the way the inventory does:
full blocks as a small isometric cube (top, left and right face, shaded), everything else as its flat item sprite.
Output: src/main/resources/card_icons.png (16 px tiles, 16 per row) and card_icons.txt (MATERIAL index per line).

Run:  python tools/make_card_icons.py   (from game-plugins/Bingo)
"""
import io
import json
import math
import os
import re
import sys
import zipfile

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
JAR = os.path.join(os.environ.get("APPDATA", ""), ".minecraft", "versions", "1.21.1", "1.21.1.jar")
SOURCES = [os.path.join(ROOT, "src", "main", "java", "com", "mcm", "games", "bingo", f) for f in ("BingoItem.java",)]
OUT_PNG = os.path.join(ROOT, "src", "main", "resources", "card_icons.png")
OUT_TXT = os.path.join(ROOT, "src", "main", "resources", "card_icons.txt")

GRASS = (124, 189, 107)
FOLIAGE = (72, 181, 24)
TINTS = {
    "birch_leaves": (128, 167, 85), "spruce_leaves": (97, 153, 97), "lily_pad": (32, 128, 48),
    "potion_overlay": (56, 93, 198), "leather": (160, 101, 64),
}
UNTINTED_LEAVES = {"cherry_leaves", "azalea_leaves", "flowering_azalea_leaves"}

z = zipfile.ZipFile(JAR)
names = set(z.namelist())


def model(ref):
    ref = ref.replace("minecraft:", "")
    p = "assets/minecraft/models/" + ref + ".json"
    return json.loads(z.read(p)) if p in names else None


def chain(ref):
    """Merged textures and the list of parents of a model."""
    tex, parents = {}, []
    while ref:
        m = model(ref)
        if m is None:
            parents.append(ref.replace("minecraft:", ""))
            break
        parents.append(ref.replace("minecraft:", ""))
        for k, v in m.get("textures", {}).items():
            tex.setdefault(k, v)
        ref = m.get("parent")
    for _ in range(4):   # resolve #references
        for k, v in list(tex.items()):
            if isinstance(v, str) and v.startswith("#"):
                tex[k] = tex.get(v[1:], v)
    return tex, parents


def texture(ref):
    ref = ref.replace("minecraft:", "")
    p = "assets/minecraft/textures/" + ref + ".png"
    if p not in names:
        return None
    im = Image.open(io.BytesIO(z.read(p))).convert("RGBA")
    w = im.width
    return im.crop((0, 0, w, w)).resize((16, 16), Image.NEAREST) if im.height != w or w != 16 else im


def tint(im, rgb):
    out = im.copy()
    px = out.load()
    for y in range(out.height):
        for x in range(out.width):
            r, g, b, a = px[x, y]
            px[x, y] = (r * rgb[0] // 255, g * rgb[1] // 255, b * rgb[2] // 255, a)
    return out


def tint_for(tex_ref, item):
    base = tex_ref.split("/")[-1]
    if base in TINTS:
        return TINTS[base]
    if base.endswith("_leaves") and base not in UNTINTED_LEAVES:
        return FOLIAGE
    if base in ("grass_block_top", "short_grass", "grass", "fern", "tall_grass_top", "vine", "large_fern_top"):
        return GRASS
    if item.startswith("leather_") and base.startswith("leather_") and "overlay" not in base:
        return TINTS["leather"]
    return None


def tex_tinted(ref, item):
    im = texture(ref)
    if im is None:
        return None
    t = tint_for(ref, item)
    return tint(im, t) if t else im


def iso(top, left, right):
    """A 16x16 inventory-style cube: top face lit, left face 80 %, right face 60 % (supersampled forward mapping)."""
    out = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    acc = {}
    s, c, sn = 8.0, math.cos(math.radians(30)), 0.5
    cx = 8.0

    def put(x, y, z_, col, shade):
        X = cx + (x - z_) * s * c
        Y = s + (x + z_) * s * sn - y * s
        px, py = int(X), int(Y)
        if 0 <= px < 16 and 0 <= py < 16 and col[3] > 0:
            acc.setdefault((px, py), []).append(tuple(int(ch * shade) for ch in col[:3]))

    n = 64
    lp, rp, tp = left.load(), right.load(), top.load()
    for i in range(n):
        for j in range(n):
            u, v = (i + 0.5) / n, (j + 0.5) / n
            tu, tv = min(15, int(u * 16)), min(15, int(v * 16))
            put(u, 1 - v, 1.0, lp[tu, tv], 0.8)            # left face z = 1, u along x
            put(1.0, 1 - v, 1 - u, rp[tu, tv], 0.6)        # right face x = 1, u along -z
    side = dict(acc)
    acc.clear()
    for i in range(n):
        for j in range(n):
            u, v = (i + 0.5) / n, (j + 0.5) / n
            put(u, 1.0, v, tp[min(15, int(u * 16)), min(15, int(v * 16))], 1.0)
    side.update(acc)   # the top covers the sides along the seam
    px = out.load()
    for (x, y), cols in side.items():
        k = len(cols)
        px[x, y] = (sum(c[0] for c in cols) // k, sum(c[1] for c in cols) // k, sum(c[2] for c in cols) // k, 255)
    return out


CUBE_PARENTS = ("block/cube", "block/cube_all", "block/cube_column", "block/cube_bottom_top", "block/orientable",
                "block/cube_column_horizontal", "block/leaves", "block/cube_top", "block/orientable_with_bottom")


def icon(item):
    m = model("item/" + item)
    if m is None:
        return None
    tex, parents = chain("item/" + item)
    if "layer0" in tex:   # a flat item sprite (layers stacked)
        out = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
        for k in ("layer0", "layer1", "layer2"):
            if k in tex:
                im = tex_tinted(tex[k], item)
                if im is not None:
                    out.alpha_composite(im)
        return out
    if item == "grass_block":
        top = tex_tinted("block/grass_block_top", item)
        side = texture("block/grass_block_side").copy()
        side.alpha_composite(tint(texture("block/grass_block_side_overlay"), GRASS))
        return iso(top, side, side)
    is_cube = any(p in CUBE_PARENTS for p in parents)
    if is_cube:
        top = tex.get("top") or tex.get("end") or tex.get("all") or tex.get("up") or tex.get("particle")
        side = tex.get("side") or tex.get("all") or tex.get("north") or tex.get("particle")
        front = tex.get("front") or side
        t, l, r = tex_tinted(top, item), tex_tinted(front, item), tex_tinted(side, item)
        if t and l and r:
            return iso(t, l, r)
    for k in ("all", "side", "texture", "front", "cross", "plant", "particle"):   # anything else: one flat face
        if k in tex:
            im = tex_tinted(tex[k], item)
            if im is not None:
                return im
    return None


def main():
    wanted = set()
    for src in SOURCES:
        for tok in re.findall(r"\b[A-Z][A-Z0-9_]{2,}\b", open(src, encoding="utf-8").read()):
            if model("item/" + tok.lower()) is not None:
                wanted.add(tok)
    wanted.update({"BARRIER", "BOOK"})
    done, missing = [], []
    for name in sorted(wanted):
        im = icon(name.lower())
        (done if im is not None else missing).append((name, im))
    cols = 16
    rows = (len(done) + cols - 1) // cols
    atlas = Image.new("RGBA", (cols * 16, rows * 16), (0, 0, 0, 0))
    with open(OUT_TXT, "w", newline="\n") as f:
        for i, (name, im) in enumerate(done):
            atlas.paste(im, ((i % cols) * 16, (i // cols) * 16))
            f.write(f"{name} {i}\n")
    atlas.save(OUT_PNG)
    print(f"{len(done)} icons -> {OUT_PNG}")
    if missing:
        print("no icon:", ", ".join(n for n, _ in missing))


if __name__ == "__main__":
    sys.exit(main())
