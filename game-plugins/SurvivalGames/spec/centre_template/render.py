#!/usr/bin/env python3
"""Renders template.json: top-down, isometric views, palette sheet and MCC side-by-sides. Needs pillow.
   python -I render.py"""
import json, math, os, colorsys
from PIL import Image, ImageDraw, ImageFont

D = os.path.dirname(os.path.abspath(__file__))
T = json.load(open(os.path.join(D, "template.json")))
L = json.load(open(os.path.join(D, "layout.json")))
PALS = json.load(open(os.path.join(D, "palettes.json")))
FR = os.path.normpath(os.path.join(D, "..", "..", "..", "research", "mcc_archive", "survival_games", "sg-2", "frames"))

COL = {  # block id -> rgb
 "coarse_dirt": (121, 85, 58), "dirt": (134, 96, 67), "grass_block": (92, 150, 58), "diorite": (196, 196, 198),
 "andesite": (136, 137, 136), "dark_oak_log": (62, 46, 26), "oak_leaves": (52, 120, 36), "smooth_stone": (158, 158, 158),
 "water": (52, 98, 210), "polished_andesite": (140, 144, 142), "stone_bricks": (122, 122, 122), "stone_brick_stairs": (122, 122, 122),
 "sea_lantern": (200, 230, 220), "lightning_rod": (186, 110, 76), "light_gray_concrete": (160, 160, 150), "white_concrete": (236, 238, 240),
 "chest": (150, 96, 30), "blackstone": (42, 36, 44), "basalt": (72, 72, 78), "gravel": (130, 124, 122), "tuff": (108, 109, 102),
 "smooth_basalt": (56, 56, 60), "azalea_leaves": (84, 110, 44), "deepslate_tiles": (54, 54, 58), "polished_blackstone_bricks": (48, 42, 52),
 "deepslate_bricks": (70, 70, 72), "polished_deepslate": (72, 72, 74), "deepslate_brick_stairs": (70, 70, 72),
 "chiseled_polished_blackstone": (52, 46, 58), "shroomlight": (240, 150, 60), "moss_block": (88, 110, 40), "calcite": (222, 224, 220),
 "smooth_quartz": (236, 230, 224), "birch_log": (216, 215, 210), "flowering_azalea_leaves": (110, 140, 60), "quartz_bricks": (234, 229, 221),
 "quartz_stairs": (236, 230, 224), "quartz_pillar": (236, 232, 226), "blue_terracotta": (74, 59, 91), "snow_block": (244, 250, 250),
 "podzol": (92, 64, 26), "stone": (125, 125, 125), "spruce_log": (58, 37, 16), "spruce_leaves": (46, 80, 52), "spruce_planks": (114, 84, 48),
 "stripped_spruce_log": (115, 89, 52), "spruce_stairs": (114, 84, 48),
}
TEAM = [(214, 40, 40), (240, 130, 30), (240, 215, 40), (110, 220, 40), (30, 140, 40), (30, 170, 170), (80, 190, 240), (40, 60, 220), (140, 50, 190), (240, 90, 190)]

def resolve(entry, tokens):
    if entry.startswith("$"):
        name = entry[1:]; extra = ""
        if "[" in name: name, extra = name.split("[", 1)
        return tokens[name]
    if entry.startswith("#CHEST"): return "minecraft:chest"
    return T["fixed"][entry[1:]]
def bid(state): return state.split("[")[0].split(":")[1]
def hexish(s):
    h = abs(hash(s)) % 360
    r, g, b = colorsys.hsv_to_rgb(h / 360, .3, .7); return (int(r * 255), int(g * 255), int(b * 255))

def voxels(pal, team_pads=True):
    tokens = dict(T["tokens"]); tokens.update(PALS[pal]); tokens = {**T["tokens"], **PALS[pal]}
    pad_idx = {}
    for p in L["pads"]:
        for dx in range(-2, 3):
            for dz in range(-2, 3): pad_idx[(p["cx"] + dx, p["cz"] + dz)] = p["index"]
    vox = {}
    for x, y, z, i in T["blocks"]:
        e = T["palette"][i]; b = bid(resolve(e, tokens))
        c = COL.get(b) or hexish(b)
        if e == "#PAD_BASE" and team_pads: c = TEAM[pad_idx[(x, z)]]
        vox[(x, y, z)] = (c, b)
    return vox

def shade(c, f, j=0):
    return tuple(max(0, min(255, int(v * f * (1 + j)))) for v in c)

def jit(x, y, z): return (((x * 73856093) ^ (y * 19349663) ^ (z * 83492791)) % 11 - 5) / 130.0

def rot(x, z, k):
    for _ in range(k % 4): x, z = -z - 1, x
    return x, z

def iso(vox, k, a, b, v, name, extra_bg=(24, 26, 32), minsz=None, crop_top=0):
    pts = []
    rv = {}
    for (x, y, z), val in vox.items():
        rx, rz = rot(x, z, k); rv[(rx, y, rz)] = val
    def sx(x, z): return (x - z) * a
    def sy(x, y, z): return (x + z) * b - y * v
    xs = [sx(x, z) for (x, y, z) in rv]; ys = [sy(x, y + 1, z) for (x, y, z) in rv] + [sy(x, y, z) for (x, y, z) in rv]
    pad = 20
    W = int(max(xs) - min(xs)) + 2 * a + 2 * pad
    Hh = int(max(ys) - min(ys)) + 2 * b + 2 * pad
    ox, oy = pad - min(xs) + a, pad - min(ys)
    img = Image.new("RGB", (W, Hh), extra_bg); dr = ImageDraw.Draw(img)
    # background floor glow
    order = sorted(rv.keys(), key=lambda p: (p[0] + p[2], p[1], p[0]))
    for (x, y, z) in order:
        c, bn = rv[(x, y, z)]
        j = jit(x, y, z)
        # tops
        if (x, y + 1, z) not in rv or bn in ("water",) and False:
            p0 = (ox + sx(x, z), oy + sy(x, y + 1, z)); p1 = (ox + sx(x + 1, z), oy + sy(x + 1, y + 1, z))
            p2 = (ox + sx(x + 1, z + 1), oy + sy(x + 1, y + 1, z + 1)); p3 = (ox + sx(x, z + 1), oy + sy(x, y + 1, z + 1))
            dr.polygon([p0, p1, p2, p3], fill=shade(c, 1.0, j), outline=shade(c, .86))
        if (x, y, z + 1) not in rv:     # face toward +z' (left-front)
            p0 = (ox + sx(x, z + 1), oy + sy(x, y + 1, z + 1)); p1 = (ox + sx(x + 1, z + 1), oy + sy(x + 1, y + 1, z + 1))
            p2 = (ox + sx(x + 1, z + 1), oy + sy(x + 1, y, z + 1)); p3 = (ox + sx(x, z + 1), oy + sy(x, y, z + 1))
            dr.polygon([p0, p1, p2, p3], fill=shade(c, .72, j), outline=shade(c, .6))
        if (x + 1, y, z) not in rv:     # face toward +x' (right-front)
            p0 = (ox + sx(x + 1, z), oy + sy(x + 1, y + 1, z)); p1 = (ox + sx(x + 1, z + 1), oy + sy(x + 1, y + 1, z + 1))
            p2 = (ox + sx(x + 1, z + 1), oy + sy(x + 1, y, z + 1)); p3 = (ox + sx(x + 1, z), oy + sy(x + 1, y, z))
            dr.polygon([p0, p1, p2, p3], fill=shade(c, .52, j), outline=shade(c, .42))
    return img

def font(sz):
    for f in ("arial.ttf", "DejaVuSans.ttf", "segoeui.ttf"):
        try: return ImageFont.truetype(f, sz)
        except Exception: pass
    return ImageFont.load_default()

def top(vox, name, px=14):
    top_ = {}
    for (x, y, z), val in vox.items():
        if (x, z) not in top_ or y > top_[(x, z)][0]: top_[(x, z)] = (y, val)
    R = 33
    W = (2 * R + 1) * px; img = Image.new("RGB", (W, W + 70), (24, 26, 32)); dr = ImageDraw.Draw(img)
    for (x, z), (y, (c, b)) in top_.items():
        f = 1.0 + 0.045 * max(-4, min(8, y)) if b != "water" else 1.0
        if b in ("lightning_rod",): f = 1.1
        col = shade(c, f, jit(x, y, z))
        X, Z = (x + R) * px, (z + R) * px
        dr.rectangle([X, Z + 70, X + px - 1, Z + px - 1 + 70], fill=col)
        # relief edge hint: darker line to the south / east if neighbour is lower
    # height contours
    for (x, z), (y, _) in top_.items():
        for dx, dz in ((1, 0), (0, 1)):
            n = top_.get((x + dx, z + dz))
            if n and n[0] != y and abs(n[0] - y) < 6:
                X, Z = (x + R) * px, (z + R) * px + 70
                if dx: dr.line([X + px, Z, X + px, Z + px], fill=(0, 0, 0), width=1)
                else: dr.line([X, Z + px, X + px, Z + px], fill=(0, 0, 0), width=1)
    cx = R * px + px // 2; cz = R * px + px // 2 + 70
    for r, colr in ((20, (255, 255, 255)),):
        dr.ellipse([cx - r * px, cz - r * px, cx + r * px, cz + r * px], outline=colr, width=1)
    s = 26 * px
    dr.rectangle([cx - s, cz - s, cx + s, cz + s], outline=(255, 70, 70), width=2)
    for ch in L["chests"]:
        X = (ch["x"] + R) * px; Z = (ch["z"] + R) * px + 70
        dr.rectangle([X + 2, Z + 2, X + px - 3, Z + px - 3], fill=(120, 60, 10), outline=(255, 220, 120))
    for sl in L["slots"]:
        X = (sl["x"] + R) * px; Z = (sl["z"] + R) * px + 70
        dr.ellipse([X - 3, Z - 3, X + 3, Z + 3], fill=(255, 255, 255), outline=(0, 0, 0))
    f = font(18)
    for p in L["pads"]:
        X = (p["cx"] + R + .5) * px; Z = (p["cz"] + R + .5) * px + 70
        tx = X - (p["cx"] / 20.0) * 3.2 * px; tz = Z - (p["cz"] / 20.0) * 3.2 * px   # label just outside... inward? use outward
        ox, oz = X + (p["cx"] / 20.0) * 3.6 * px, Z + (p["cz"] / 20.0) * 3.6 * px
        dr.text((ox - 6, oz - 9), str(p["index"]), fill=(255, 255, 255), font=f)
        # facing arrow
        ang = math.radians(p["yaw"]); fx, fz = -math.sin(ang), math.cos(ang)
        dr.line([X, Z, X + fx * 2.4 * px, Z + fz * 2.4 * px], fill=(0, 0, 0), width=2)
    dr.text((10, 8), "Top view, 1 cell = 1 block. White circle r=20, red square Last Stand (half 26), dots = 40 slots, brown = 12 chests", fill=(230, 230, 230), font=font(14))
    dr.text((10, 32), "Brighter = higher, black lines = height steps, black line from pad centre = facing, numbers = pad index", fill=(200, 200, 200), font=font(14))
    return img

def label(img, text):
    im = img.copy(); dr = ImageDraw.Draw(im); dr.rectangle([0, 0, im.width, 34], fill=(0, 0, 0)); dr.text((10, 8), text, fill=(255, 255, 255), font=font(18)); return im

def fit_h(img, h):
    return img.resize((int(img.width * h / img.height), h), Image.LANCZOS)

def main():
    v = voxels("default")
    top(v, "top").save(os.path.join(D, "template_top.png"))
    ia = iso(v, 0, 9, 5, 10, "a"); ia.save(os.path.join(D, "template_iso_a.png"))
    ib = iso(v, 2, 9, 5, 10, "b"); ib.save(os.path.join(D, "template_iso_b.png"))
    # oblique 'MCC overhead' (steep) and low countdown-like view
    ov = iso(v, 1, 10, 8, 7, "overhead"); ov.save(os.path.join(D, "template_mccview_overhead.png"))
    lo = iso(v, 3, 10, 4, 14, "low"); lo.save(os.path.join(D, "template_mccview_low.png"))
    # palette sheet
    sheet = []
    for pn in ("default", "balrog", "imaginaerum", "winter"):
        im = iso(voxels(pn), 0, 5, 3, 6, pn); sheet.append(label(fit_h(im, 520), pn))
    W = sum(s.width for s in sheet); H = 520
    out = Image.new("RGB", (W, H), (24, 26, 32)); x = 0
    for s in sheet: out.paste(s, (x, 0)); x += s.width
    out.save(os.path.join(D, "palettes_preview.png"))
    # side by sides
    for fr, ours, outn, cap in (("020840_copper-forest_last-stand-overhead.jpg", ov, "side_by_side_mcc.png", "MCC Copper Forest, Last Stand overhead (frame 020840)"),
                                ("015935_copper-forest_countdown.jpg", lo, "side_by_side_mcc_countdown.png", "MCC Copper Forest, countdown (frame 015935)")):
        f = Image.open(os.path.join(FR, fr)).convert("RGB").crop((220, 0, 1920, 960))
        H2 = 900; A = fit_h(f, H2); B = fit_h(ours, H2)
        o = Image.new("RGB", (A.width + B.width + 10, H2 + 34), (0, 0, 0)); o.paste(A, (0, 34)); o.paste(B, (A.width + 10, 34))
        dr = ImageDraw.Draw(o); dr.text((10, 8), cap, fill=(255, 255, 255), font=font(18)); dr.text((A.width + 20, 8), "This template (default palette, pads in team colours)", fill=(255, 255, 255), font=font(18))
        o.save(os.path.join(D, outn))
if __name__ == "__main__": main()
