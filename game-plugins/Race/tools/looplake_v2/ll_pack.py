"""Loop Lake v2 obstacle pack: draws every texture (MCC look: bold flat colours, red/white chevrons, orange/black hazard
stripes, chunky outlines, 16 px per block), writes the item models, optional synthesized sounds, builds a separate zip
(copy of the live pack + our additions; the live zip is never touched) and the concept sheet PNG.

python -I ll_pack.py <live_pack_zip> <out_zip> <concept_png> [asset_dir]
"""
import sys, os, io, json, math, zipfile, hashlib
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
from PIL import Image, ImageDraw, ImageFont
import ll_models as M

RED = (205, 45, 48); RED_D = (150, 28, 34); WHITE = (244, 244, 240); DARK = (38, 40, 48); DARK2 = (62, 65, 75)
STEEL = (112, 118, 130); STEEL_L = (150, 156, 168); YEL = (252, 196, 28); ORG = (244, 122, 24)
WOOD = (150, 100, 56); WOOD_D = (104, 68, 38); WOOD_L = (192, 142, 82); ICE = (168, 208, 250)
PPX = 16
def px(n): return max(1, int(round(n * PPX)))

# ---------------------------------------------------------------- small drawing helpers
def new(w, h, col=None):
    return Image.new("RGBA", (w, h), (0, 0, 0, 0) if col is None else col + (255,))

def frame(im, col, t=2):
    d = ImageDraw.Draw(im); w, h = im.size
    for i in range(t): d.rectangle([i, i, w - 1 - i, h - 1 - i], outline=col + (255,))

def chevrons(w, h, a=RED, b=WHITE, period=16, amp=5, thick=6):
    im = new(w, h, a); d = ImageDraw.Draw(im)
    for x in range(w):
        tri = abs((x % period) - period / 2) / (period / 2)       # 1 .. 0 .. 1
        for k in range(-1, h // period + 2):
            y0 = int(k * period + tri * amp * 2)
            d.line([(x, y0), (x, y0 + thick - 1)], fill=b + (255,))
    return im

def stripes(w, h, a=YEL, b=DARK, period=14):
    im = new(w, h, a); d = ImageDraw.Draw(im)
    for y in range(h):
        for x in range(w):
            if ((x + y) % period) >= period // 2: d.point((x, y), fill=b + (255,))
    return im

def planks(w, h, base=WOOD, dark=WOOD_D, light=WOOD_L, vertical=True, seed=1):
    rnd = np.random.RandomState(seed); im = new(w, h, base); d = ImageDraw.Draw(im)
    step = 8
    for i in range(0, (w if vertical else h), step):
        if vertical: d.line([(i, 0), (i, h)], fill=dark + (255,))
        else: d.line([(0, i), (w, i)], fill=dark + (255,))
    for _ in range(w * h // 40):
        x, y = rnd.randint(0, w), rnd.randint(0, h); d.point((x, y), fill=(light if rnd.rand() < .5 else dark) + (255,))
    return im

def rivets(im, col=STEEL_L, inset=4, step=None):
    d = ImageDraw.Draw(im); w, h = im.size
    for x in (inset, w - 1 - inset):
        for y in (inset, h - 1 - inset): d.rectangle([x - 1, y - 1, x, y], fill=col + (255,))

# ---------------------------------------------------------------- the faces of each model: name -> {face: image}
def cuboid_faces(name, W, H, D):
    """Return dict north/south (W x H), east/west (D x H), up/down (W x D) images, sized 16 px per block."""
    w, h, dd = px(W), px(H), px(D)
    F = {}
    if name == "panel_red":
        front = chevrons(w, h); frame(front, DARK, 3)
        d = ImageDraw.Draw(front)
        for x in (5, w - 10):
            d.rectangle([x, 5, x + 4, 9], fill=YEL + (255,), outline=DARK + (255,))        # lamps
        F["north"] = F["south"] = front
        side = new(dd, h, DARK2); frame(side, DARK, 2); F["east"] = F["west"] = side
        top = new(w, dd, DARK2); frame(top, DARK, 2); ImageDraw.Draw(top).rectangle([4, dd // 2 - 1, w - 5, dd // 2 + 1], fill=YEL + (255,))
        F["up"] = F["down"] = top
    elif name == "panel_hazard":
        front = stripes(w, h, YEL, DARK, 16); frame(front, STEEL, 4); rivets(front, STEEL_L, 6)
        F["north"] = F["south"] = front
        side = new(dd, h, STEEL); frame(side, DARK, 2); F["east"] = F["west"] = side
        top = new(w, dd, STEEL); frame(top, DARK, 2); F["up"] = F["down"] = top
    elif name == "log":
        bark = planks(w, h, (116, 78, 44), (78, 50, 28), (146, 104, 62), vertical=False, seed=3); d = ImageDraw.Draw(bark)
        for x0 in (7, w - 11):
            d.rectangle([x0, 0, x0 + 3, h], fill=RED + (255,)); d.line([(x0, 0), (x0, h)], fill=RED_D + (255,))
        frame(bark, DARK, 1); F["north"] = F["south"] = F["up"] = F["down"] = None
        F["north"] = bark; F["south"] = bark
        up = planks(w, dd, (116, 78, 44), (78, 50, 28), (146, 104, 62), vertical=False, seed=4); d = ImageDraw.Draw(up)
        for x0 in (7, w - 11): d.rectangle([x0, 0, x0 + 3, dd], fill=RED + (255,))
        F["up"] = F["down"] = up
        end = new(dd, h, (186, 140, 82)); d = ImageDraw.Draw(end)
        for i, c in enumerate([(160, 112, 62), (186, 140, 82), (150, 104, 58), (186, 140, 82)]):
            d.rectangle([2 + i * 3, 2 + i * 3, dd - 3 - i * 3, h - 3 - i * 3], outline=c + (255,))
        frame(end, DARK, 1); F["east"] = F["west"] = end
    elif name == "blade":
        face = planks(w, h, WOOD, WOOD_D, WOOD_L, vertical=True, seed=5); d = ImageDraw.Draw(face)
        for k in range(0, 14, 7): d.rectangle([0, h - 14 + k, w, h - 8 + k], fill=(RED if (k // 7) % 2 == 0 else WHITE) + (255,))
        frame(face, DARK, 1); F["north"] = F["south"] = face
        side = planks(dd, h, WOOD, WOOD_D, WOOD_L, vertical=True, seed=6); d = ImageDraw.Draw(side)
        d.rectangle([0, h - 14, dd, h], fill=RED + (255,)); frame(side, DARK, 1); F["east"] = F["west"] = side
        top = new(w, dd, RED); frame(top, DARK, 1); F["up"] = F["down"] = top
    elif name == "hub":
        f = new(w, h, STEEL); frame(f, DARK, 2); rivets(f, STEEL_L, 3); F["north"] = F["south"] = f
        s = new(dd, h, DARK2); frame(s, DARK, 2); d = ImageDraw.Draw(s)
        for y in range(3, h - 3, 6): d.line([(2, y), (dd - 3, y)], fill=STEEL + (255,))
        F["east"] = F["west"] = s; F["up"] = F["down"] = s.resize((w, dd), Image.NEAREST)
    elif name == "boom":
        st = new(w, h, WHITE); d = ImageDraw.Draw(st)
        for x in range(-h, w + h, 12):
            d.polygon([(x, h), (x + 6, h), (x + 6 + h, 0), (x + h, 0)], fill=RED + (255,))
        frame(st, DARK, 1); F["north"] = F["south"] = F["up"] = F["down"] = st
        cap = new(dd, h, DARK2); frame(cap, DARK, 1); F["east"] = F["west"] = cap
    elif name == "post":
        body = new(w, h, WHITE); d = ImageDraw.Draw(body)
        for y in range(0, h, 12): d.rectangle([0, y, w, y + 5], fill=RED + (255,))
        d.rectangle([0, h - 6, w, h], fill=DARK + (255,)); d.rectangle([0, 0, w, 3], fill=DARK + (255,)); frame(body, DARK, 1)
        F["north"] = F["south"] = F["east"] = F["west"] = body
        top = new(w, dd, YEL); frame(top, DARK, 2); ImageDraw.Draw(top).rectangle([6, 6, w - 7, dd - 7], fill=WHITE + (255,), outline=ORG + (255,))
        F["up"] = top; F["down"] = new(w, dd, DARK)
    elif name == "barge":
        side = planks(w, h, (118, 80, 46), (82, 54, 30), (150, 108, 64), vertical=False, seed=7); d = ImageDraw.Draw(side)
        d.rectangle([0, 0, w, 5], fill=DARK + (255,)); d.polygon([(0, 0), (w, 0), (w, 5), (0, 5)], fill=DARK + (255,))
        for x in range(0, w, 12): d.polygon([(x, 0), (x + 6, 0), (x + 2, 5), (x - 4, 5)], fill=YEL + (255,))
        d.rectangle([0, h - 6, w, h - 3], fill=RED + (255,)); frame(side, DARK, 1)
        F["north"] = F["south"] = side
        end = planks(dd, h, (118, 80, 46), (82, 54, 30), (150, 108, 64), vertical=False, seed=8); d = ImageDraw.Draw(end)
        d.rectangle([0, 0, dd, 5], fill=DARK + (255,)); frame(end, DARK, 1); F["east"] = F["west"] = end
        deck = planks(w, dd, (160, 116, 70), (110, 74, 40), (190, 142, 88), vertical=True, seed=9); d = ImageDraw.Draw(deck)
        for (cx, cz, c) in ((10, 8, (200, 150, 80)), (30, 28, ORG), (62, 10, (200, 150, 80)), (66, 30, RED)):
            d.rectangle([cx, cz, cx + 15, cz + 15], fill=c + (255,), outline=DARK + (255,)); d.line([(cx, cz), (cx + 15, cz + 15)], fill=DARK + (255,)); d.line([(cx + 15, cz), (cx, cz + 15)], fill=DARK + (255,))
        d.rectangle([0, 0, w - 1, dd - 1], outline=DARK + (255,), width=3)
        F["up"] = deck; F["down"] = planks(w, dd)
    return F

def pad_frames(w=80, n=4):
    """Boost pad: cyan plate with white chevrons that run forward (north = up on the texture), n animation frames."""
    out = Image.new("RGBA", (w, w * n), (0, 0, 0, 0))
    for k in range(n):
        im = new(w, w, (22, 150, 220)); d = ImageDraw.Draw(im)
        for y in range(w):
            for x in range(w):
                tri = abs(x - w / 2) / (w / 2)                 # 0 centre .. 1 edge: chevron apex pointing up (north)
                yy = (y + tri * 22 + k * (w // n)) % 26
                if yy < 9: d.point((x, y), fill=WHITE + (255,))
                elif yy < 12: d.point((x, y), fill=(120, 215, 255, 255))
        frame(im, DARK, 3); d.rectangle([3, 3, w - 4, 5], fill=YEL + (255,)); d.rectangle([3, w - 6, w - 4, w - 4], fill=YEL + (255,))
        out.paste(im, (0, k * w))
    return out

def shadow_tex(n=56):
    im = new(n, n); d = ImageDraw.Draw(im); c = (n - 1) / 2
    for y in range(n):
        for x in range(n):
            r = math.hypot(x - c, y - c) / c
            if r < .62 or (r < 1.0 and (x + y) % 2 == 0 and r < .86) or (r < .8 and (x % 2 == 0 and y % 2 == 0)): d.point((x, y), fill=(18, 18, 24, 255))
            elif r < .96 and (x + y) % 3 == 0: d.point((x, y), fill=(18, 18, 24, 255))
    return im

def slush_tex(n=80):
    rnd = np.random.RandomState(11); im = new(n, n); d = ImageDraw.Draw(im)
    cols = [(226, 238, 248), (176, 208, 232), (140, 180, 216), (250, 252, 255)]
    for y in range(n):
        for x in range(n):
            r = math.hypot(x - n / 2, y - n / 2) / (n / 2)
            if rnd.rand() > 0.55 + 0.45 * (1 - r) - 0.25 * max(0, r - .7): continue
            d.point((x, y), fill=cols[rnd.randint(0, 4)] + (255,))
    return im

# ---------------------------------------------------------------- model json + atlas
def build_model(name):
    cmd, (W, H, D), base = M.MODELS[name]
    if name in ("pad", "shadow", "slush"):
        tex = {"pad": pad_frames(), "shadow": shadow_tex(), "slush": slush_tex()}[name]
        js = {"textures": {"0": "mcc:item/race/" + name, "particle": "mcc:item/race/" + name},
              "elements": [{"from": [0, 8, 0], "to": [16, 8, 16], "faces": {"up": {"uv": [0, 0, 16, 16], "texture": "#0"}}}]}
        return tex, js
    F = cuboid_faces(name, W, H, D)
    order = ["north", "east", "south", "west", "up", "down"]
    aw = max(F[f].size[0] for f in order); ah = sum(F[f].size[1] for f in order)
    atlas = new(aw, ah); y = 0; uv = {}
    for f in order:
        im = F[f]; atlas.paste(im, (0, y)); uv[f] = [0, y / ah * 16, im.size[0] / aw * 16, (y + im.size[1]) / ah * 16]; y += im.size[1]
    faces = {f: {"uv": [round(v, 4) for v in uv[f]], "texture": "#0"} for f in order}
    js = {"textures": {"0": "mcc:item/race/" + name, "particle": "mcc:item/race/" + name},
          "elements": [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": faces}]}
    return atlas, js

# ---------------------------------------------------------------- sounds (synthesized)
def sounds():
    import soundfile as sf
    sr = 22050; out = {}
    t = np.linspace(0, 0.6, int(sr * 0.6), endpoint=False)
    noise = np.random.RandomState(3).randn(t.size)
    boost = (np.sin(2 * np.pi * (300 + 1500 * t ** 1.5) * t) * 0.5 + noise * 0.15 * np.exp(-3 * t)) * np.minimum(1, t * 30) * np.exp(-2.2 * t)
    out["boost"] = boost
    t2 = np.linspace(0, 0.5, int(sr * 0.5), endpoint=False)
    clunk = (np.sin(2 * np.pi * 70 * t2) * np.exp(-14 * t2) + np.random.RandomState(4).randn(t2.size) * 0.4 * np.exp(-40 * t2) + np.sin(2 * np.pi * 190 * t2) * 0.4 * np.exp(-22 * t2))
    out["clunk"] = clunk
    t3 = np.linspace(0, 0.32, int(sr * 0.32), endpoint=False)
    warn = np.sin(2 * np.pi * 880 * t3) * (t3 < 0.09) + np.sin(2 * np.pi * 1175 * t3) * ((t3 > 0.14) & (t3 < 0.23))
    warn = warn * 0.6 * np.minimum(1, 80 * (t3 % 0.14))
    out["warn"] = warn
    files = {}
    for k, v in out.items():
        v = np.clip(v / max(1e-6, np.abs(v).max()) * 0.8, -1, 1).astype(np.float32)
        b = io.BytesIO(); sf.write(b, v, sr, format="OGG", subtype="VORBIS"); files[k] = b.getvalue()
    return files

# ---------------------------------------------------------------- iso renderer for the concept sheet
def rot_y(a):
    c, s = math.cos(a), math.sin(a); return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])
def rot_z(a):
    c, s = math.cos(a), math.sin(a); return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])
def rot_x(a):
    c, s = math.cos(a), math.sin(a); return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])

FACES = {  # face -> (normal, corner (top-left, top-right, bottom-left) in unit cube centred at 0, as (x,y,z) signs)
    "north": ((0, 0, -1), [(.5, .5, -.5), (-.5, .5, -.5), (.5, -.5, -.5)]),
    "south": ((0, 0, 1),  [(-.5, .5, .5), (.5, .5, .5), (-.5, -.5, .5)]),
    "east":  ((1, 0, 0),  [(.5, .5, .5), (.5, .5, -.5), (.5, -.5, .5)]),
    "west":  ((-1, 0, 0), [(-.5, .5, -.5), (-.5, .5, .5), (-.5, -.5, -.5)]),
    "up":    ((0, 1, 0),  [(-.5, .5, -.5), (.5, .5, -.5), (-.5, .5, .5)]),
    "down":  ((0, -1, 0), [(-.5, -.5, .5), (.5, -.5, .5), (-.5, -.5, -.5)]),
}

class Scene:
    def __init__(self, w, h, scale, ox, oy):
        self.im = Image.new("RGBA", (w, h), (0, 0, 0, 0)); self.scale = scale; self.ox = ox; self.oy = oy; self.items = []
    def proj(self, p):
        x, y, z = p; c, s = math.cos(math.radians(30)), math.sin(math.radians(30))
        return (self.ox + (x - z) * c * self.scale, self.oy + (x + z) * s * self.scale - y * self.scale)
    def depth(self, p): return p[0] + p[2] + 0.5 * p[1]
    def add(self, name, center, size=None, rot=None):
        self.items.append((name, np.array(center, float), np.array(size if size else M.size(name), float), rot if rot is not None else np.eye(3)))
    def render(self, faces_cache):
        quads = []
        for name, c, sz, R in self.items:
            F = faces_cache[name]
            for fname, (n, corners) in FACES.items():
                nw = R @ np.array(n, float)
                if nw[0] + nw[2] * 1.0 + nw[1] * 0.9 <= 0.05 and not (nw[1] > 0.3): continue
                # visible if facing the camera (camera at +x +z +y)
                if (nw[0] + nw[2] + 1.2 * nw[1]) <= 0: continue
                if fname not in F or F[fname] is None: continue
                pts = [c + R @ (np.array(q) * sz) for q in corners]
                if name in ("pad", "shadow", "slush"):
                    if fname != "up": continue
                    pts = [c + R @ (np.array((q[0], 0, q[2])) * sz) for q in corners]
                quads.append((self.depth(c + R @ (np.array(n, float) * sz * 0.5)), name, fname, pts, F[fname]))
        quads.sort(key=lambda q: q[0])
        for _, name, fname, pts, tex in quads:
            P = [self.proj(p) for p in pts]
            w, h = tex.size
            # affine: output (X,Y) -> input (x,y). Solve M [u v] = out - P0
            a = np.array([[P[1][0] - P[0][0], P[2][0] - P[0][0]], [P[1][1] - P[0][1], P[2][1] - P[0][1]]])
            if abs(np.linalg.det(a)) < 1e-6: continue
            inv = np.linalg.inv(a)
            coeffs = (inv[0][0] * w, inv[0][1] * w, -(inv[0][0] * P[0][0] + inv[0][1] * P[0][1]) * w,
                      inv[1][0] * h, inv[1][1] * h, -(inv[1][0] * P[0][0] + inv[1][1] * P[0][1]) * h)
            layer = tex.transform(self.im.size, Image.AFFINE, coeffs, resample=Image.NEAREST)
            # mask: the parallelogram
            poly = Image.new("L", self.im.size, 0); ImageDraw.Draw(poly).polygon([P[0], P[1], (P[1][0] + P[2][0] - P[0][0], P[1][1] + P[2][1] - P[0][1]), P[2]], fill=255)
            shade = {"up": 1.0, "south": 0.82, "east": 0.68, "north": 0.8, "west": 0.7, "down": 0.5}[fname]
            arr = np.array(layer).astype(np.float32); arr[..., :3] *= shade
            L = Image.fromarray(arr.astype(np.uint8), "RGBA")
            alpha = np.minimum(np.array(L.split()[3]), np.array(poly))
            L.putalpha(Image.fromarray(alpha.astype(np.uint8)))
            self.im.alpha_composite(L)
        return self.im

def ice_tile(sc, cx, cz, n, y=0.0, col=(160, 202, 246)):
    """Ice floor drawn as a plain polygon under the scene."""
    d = ImageDraw.Draw(sc.im); pts = [sc.proj((cx - n, y, cz - n)), sc.proj((cx + n, y, cz - n)), sc.proj((cx + n, y, cz + n)), sc.proj((cx - n, y, cz + n))]
    d.polygon(pts, fill=col + (255,), outline=(120, 170, 225, 255))
    for k in range(-int(n), int(n) + 1, 2):
        d.line([sc.proj((cx + k, y, cz - n)), sc.proj((cx + k, y, cz + n))], fill=(140, 186, 238, 255))
        d.line([sc.proj((cx - n, y, cz + k)), sc.proj((cx + n, y, cz + k))], fill=(140, 186, 238, 255))

def scenes(cache):
    out = {}
    # 1 shutter chicane: two panels from opposite banks
    s = Scene(760, 600, 34, 380, 340); ice_tile(s, 0, 0, 5)
    s.add("panel_red", (-1.5, 1.0, -2.0)); s.add("panel_red", (1.5, 1.0, 2.0))
    s.add("post", (-4.0, 1.125, -2.0)); s.add("post", (4.0, 1.125, 2.0))
    out["shutter"] = s.render(cache)
    # 2 crusher pair (hazard stripes), never fully closed
    s = Scene(760, 600, 34, 380, 340); ice_tile(s, 0, 0, 5)
    s.add("panel_hazard", (-1.5, 1.0, -3.0)); s.add("panel_hazard", (1.5, 1.0, -3.0)); s.add("panel_hazard", (-1.5, 1.0, 3.0)); s.add("panel_hazard", (1.5, 1.0, 3.0))
    out["crusher"] = s.render(cache)
    # 3 rolling log
    s = Scene(760, 600, 34, 380, 340); ice_tile(s, 0, 0, 5)
    s.add("log", (-1.5, 0.95, 0)); s.add("log", (1.5, 0.95, 0)); s.add("shadow", (0, 0.05, 0), (5.2, 0.1, 2.6))
    out["log"] = s.render(cache)
    # 4 falling timber with its shadow
    s = Scene(760, 600, 34, 380, 340); ice_tile(s, 0, 0, 5)
    s.add("shadow", (0, 0.05, 0), (5.0, 0.1, 5.0)); s.add("log", (-1.5, 3.2, 0), rot=rot_y(math.radians(90))); s.add("log", (-1.5, 3.2, 3.0), rot=rot_y(math.radians(90)))
    out["timber"] = s.render(cache)
    # 5 paddle wheel (axis along z)
    s = Scene(760, 600, 30, 380, 340); ice_tile(s, 0, 0, 5)
    cy = 3.0
    for k in range(4):
        a = math.radians(25 + 90 * k)
        R = rot_z(a)
        c = R @ np.array([0, 1.9, 0]) + np.array([0, cy, 0])
        s.add("blade", tuple(c), rot=R)
    s.add("hub", (0, cy, 0)); s.add("post", (-4.2, 1.125, 0)); s.add("post", (4.2, 1.125, 0))
    out["paddle"] = s.render(cache)
    # 6 sweeping boom
    s = Scene(760, 600, 32, 380, 340); ice_tile(s, 0, 0, 5)
    s.add("post", (0, 1.125, 0)); a = math.radians(50); R = rot_y(a)
    s.add("boom", (R @ np.array([2.2, 0, 0]) + np.array([0, 2.4, 0])), rot=R); s.add("boom", (R @ np.array([-2.2, 0, 0]) + np.array([0, 2.4, 0])), rot=R)
    out["boom"] = s.render(cache)
    # 7 barge
    s = Scene(760, 600, 30, 380, 340); ice_tile(s, 0, 0, 5)
    s.add("barge", (0, 0.8, 0))
    out["barge"] = s.render(cache)
    # 8 boost pad: pad + two arch posts
    s = Scene(760, 600, 34, 380, 340); ice_tile(s, 0, 0, 5)
    s.add("pad", (0, 0.06, 0)); s.add("post", (-2.9, 1.125, 0)); s.add("post", (2.9, 1.125, 0))
    out["boost"] = s.render(cache)
    # 9 slush strip
    s = Scene(760, 600, 34, 380, 340); ice_tile(s, 0, 0, 5)
    s.add("slush", (-2.5, 0.06, 0)); s.add("slush", (2.5, 0.06, 0)); s.add("slush", (0, 0.06, 4.0), (4, 0.1, 4))
    out["slush"] = s.render(cache)
    return out

DESC = [
    ("shutter", "SHUTTER CHICANE", "Red/white chevron panels slide out from alternate banks. Lamps flash and the panels glow 1 s before they close. Shove on hit.", "panel_red"),
    ("crusher", "CRUSHER PAIR", "Orange/black hazard-stripe slabs close from both banks and always leave a 3 wide slot. Warn glow + clunk 1 s before. Shove.", "panel_hazard"),
    ("log", "ROLLING LOG", "A rope-banded spruce log rolls bank to bank; its shadow slides under it. Creak plus dust 1 s before each run. Shove.", "log"),
    ("timber", "FALLING TIMBER", "A log drops across the middle of the lane. A dark shadow grows on the ice for 1 s first. Shove.", "log + shadow"),
    ("paddle", "PADDLE-WHEEL GATE", "Four wooden blades with red/white tips turn across the fast line; boost pad just before it. Blade tick 1 s ahead. Shove.", "blade + hub"),
    ("boom", "SWEEPING BOOM", "Candy-stripe boom on a striped post sweeps the lane like a roundabout bar. Whoosh before each pass. Shove.", "boom + post"),
    ("barge", "DRIFTING BARGE", "A cargo barge (crates, hazard rail) drifts across the wide line; bell on departure. Slow on hit.", "barge"),
    ("boost", "BOOST PAD", "Animated cyan chevrons between arch posts on the narrow fast line. Push along the lane, 2 s cooldown, rocket whoosh.", "pad"),
    ("slush", "SLUSH STRIP", "Blue-white slush patches that pulse on the ice; passing boats are slowed. Pulses on/off, visible from 40 blocks.", "slush"),
]

def concept_sheet(path, scenes_img, cache):
    cw, ch = 460, 470; cols = 3; rows = 3
    sheet = Image.new("RGB", (cw * cols + 20, ch * rows + 110), (24, 28, 38))
    d = ImageDraw.Draw(sheet)
    try:
        f_title = ImageFont.truetype("C:/Windows/Fonts/arialbd.ttf", 38); f_h = ImageFont.truetype("C:/Windows/Fonts/arialbd.ttf", 22); f_b = ImageFont.truetype("C:/Windows/Fonts/arial.ttf", 15)
    except Exception:
        f_title = f_h = f_b = ImageFont.load_default()
    d.text((16, 14), "LOOP LAKE V2 - OBSTACLE MODELS (pack look, ItemDisplay in game)", font=f_title, fill=(255, 255, 255))
    d.text((16, 62), "MCC style: bold flat colours, red/white chevrons, orange/black hazard stripes, chunky 16 px/block.  Scenes are rendered from the real textures and model sizes.", font=f_b, fill=(190, 200, 220))
    for i, (key, title, desc, mods) in enumerate(DESC):
        cx = 10 + (i % cols) * cw; cy = 100 + (i // cols) * ch
        d.rounded_rectangle([cx, cy, cx + cw - 12, cy + ch - 12], radius=10, fill=(34, 40, 54), outline=(70, 80, 104))
        sc = scenes_img[key].convert("RGBA"); bb = sc.getbbox(); sc = sc.crop(bb)
        k = min(420 / sc.size[0], 300 / sc.size[1]); sc = sc.resize((int(sc.size[0] * k), int(sc.size[1] * k)), Image.NEAREST)
        bg = Image.new("RGBA", (420, 300), (92, 140, 90, 255)); bg.alpha_composite(sc, ((420 - sc.size[0]) // 2, (300 - sc.size[1]) // 2))
        sheet.paste(bg.convert("RGB"), (cx + 14, cy + 12))
        d.text((cx + 16, cy + 318), title, font=f_h, fill=(255, 205, 60))
        # wrapped description
        words = desc.split(); line = ""; yy = cy + 348
        for w_ in words:
            if d.textlength(line + w_ + " ", font=f_b) > cw - 44: d.text((cx + 16, yy), line, font=f_b, fill=(225, 230, 240)); yy += 19; line = ""
            line += w_ + " "
        d.text((cx + 16, yy), line, font=f_b, fill=(225, 230, 240))
        d.text((cx + 16, cy + ch - 40), "models: " + mods, font=f_b, fill=(130, 170, 220))
    sheet.save(path)

# ---------------------------------------------------------------- main
def main():
    live, outzip, sheet = sys.argv[1:4]
    asset_dir = sys.argv[4] if len(sys.argv) > 4 else None
    files = {}
    models = {}; cache = {}
    for name in M.MODELS:
        tex, js = build_model(name)
        b = io.BytesIO(); tex.save(b, format="PNG"); files["assets/mcc/textures/item/race/%s.png" % name] = b.getvalue()
        if name == "pad":
            files["assets/mcc/textures/item/race/pad.png.mcmeta"] = json.dumps({"animation": {"frametime": 3, "width": 80, "height": 80}}).encode()
        files["assets/mcc/models/item/race/%s.json" % name] = json.dumps(js, indent=1).encode()
        models[name] = js
        if name in ("pad", "shadow", "slush"):
            top = tex.crop((0, 0, 80, 80)) if name == "pad" else tex
            cache[name] = {"up": top}
        else:
            F = cuboid_faces(name, *M.size(name)); cache[name] = F
    # base item overrides (vanilla block item models + one override per custom model)
    by_base = {}
    for name, (cmd, size, base) in M.MODELS.items(): by_base.setdefault(base, []).append((cmd, name))
    zin = zipfile.ZipFile(live)
    for base, lst in by_base.items():
        item = base.split(":")[1]
        path = "assets/minecraft/models/item/%s.json" % item
        if path in zin.namelist(): raise SystemExit("live pack already has " + path)
        files[path] = json.dumps({"parent": "minecraft:block/" + item,
                                  "overrides": [{"predicate": {"custom_model_data": c}, "model": "mcc:item/race/" + n} for c, n in sorted(lst)]}, indent=1).encode()
    # sounds
    snd = sounds()
    sj = {}
    for k, b in snd.items():
        files["assets/mcc/sounds/race/%s.ogg" % k] = b
        sj["race." + k] = {"sounds": ["mcc:race/" + k]}
    pmeta = "assets/mcc/sounds.json"
    if pmeta in zin.namelist(): sj = {**json.loads(zin.read(pmeta)), **sj}
    files[pmeta] = json.dumps(sj, indent=1).encode()
    # zip: live entries first (unchanged), then ours (sorted), fixed timestamps
    zo = zipfile.ZipFile(outzip, "w", zipfile.ZIP_DEFLATED)
    for zi in zin.infolist():
        if zi.filename in files: continue
        z2 = zipfile.ZipInfo(zi.filename, (2026, 11, 29, 0, 0, 0)); z2.compress_type = zipfile.ZIP_DEFLATED
        zo.writestr(z2, zin.read(zi.filename))
    for fn in sorted(files):
        z2 = zipfile.ZipInfo(fn, (2026, 11, 29, 0, 0, 0)); z2.compress_type = zipfile.ZIP_DEFLATED; zo.writestr(z2, files[fn])
    zo.close()
    sha = hashlib.sha1(open(outzip, "rb").read()).hexdigest()
    open(outzip + ".sha1", "w").write(sha + "\n")
    print("zip", outzip, os.path.getsize(outzip), "bytes sha1", sha, "added", len(files), "files")
    sc = scenes(cache)
    concept_sheet(sheet, sc, cache)
    if asset_dir:
        os.makedirs(asset_dir, exist_ok=True)
        for k, im in sc.items(): im.save(os.path.join(asset_dir, "concept_%s.png" % k))
    print("sheet", sheet)

if __name__ == "__main__":
    main()
