"""Loop Lake v2 tooling: dense block grid over the imported map + MCMI io + top-down renderer. Data only."""
import gzip, struct, math
import sys, os
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np

class Grid:
    def __init__(self, pts, names, pad=0):
        mn = pts[:, :3].min(0) - pad; mx = pts[:, :3].max(0) + pad
        self.mn = mn; self.sz = mx - mn + 1
        self.names = list(names)
        self.idx = {n: i for i, n in enumerate(self.names)}
        self.a = np.full(tuple(self.sz), -1, np.int32)      # -1 = air
        self.a[pts[:, 0] - mn[0], pts[:, 1] - mn[1], pts[:, 2] - mn[2]] = pts[:, 3]
    def pid(self, name):
        if name not in self.idx:
            self.idx[name] = len(self.names); self.names.append(name)
        return self.idx[name]
    def inb(self, x, y, z):
        return 0 <= x - self.mn[0] < self.sz[0] and 0 <= y - self.mn[1] < self.sz[1] and 0 <= z - self.mn[2] < self.sz[2]
    def get(self, x, y, z):
        if not self.inb(x, y, z): return None
        v = self.a[x - self.mn[0], y - self.mn[1], z - self.mn[2]]
        return None if v < 0 else self.names[v]
    def set(self, x, y, z, b):
        if not self.inb(x, y, z): return
        self.a[x - self.mn[0], y - self.mn[1], z - self.mn[2]] = -1 if b is None else self.pid(b)
    def to_pts(self):
        xs, ys, zs = np.nonzero(self.a >= 0)
        return np.stack([xs + self.mn[0], ys + self.mn[1], zs + self.mn[2], self.a[xs, ys, zs]], 1).astype(np.int32)

def read_mcmi(path):
    with gzip.open(path, "rb") as f:
        assert f.read(4) == b"MCMI"; ver, n = struct.unpack(">ii", f.read(8))
        names = []
        for _ in range(n):
            ln = struct.unpack(">H", f.read(2))[0]; names.append(f.read(ln).decode("utf-8"))
        m = struct.unpack(">i", f.read(4))[0]
        arr = np.frombuffer(f.read(m * 10), dtype=[("x", ">i2"), ("y", ">i2"), ("z", ">i2"), ("p", ">i4")])
        pts = np.stack([arr["x"].astype(np.int32), arr["y"].astype(np.int32), arr["z"].astype(np.int32), arr["p"].astype(np.int32)], 1)
    return pts, names

def write_mcmi(path, pts, names):
    with gzip.open(path, "wb", compresslevel=6) as f:
        f.write(b"MCMI"); f.write(struct.pack(">i", 1)); f.write(struct.pack(">i", len(names)))
        for n in names:
            b = n.encode("utf-8"); f.write(struct.pack(">H", len(b))); f.write(b)
        f.write(struct.pack(">i", len(pts)))
        arr = np.zeros(len(pts), dtype=[("x", ">i2"), ("y", ">i2"), ("z", ">i2"), ("p", ">i4")])
        arr["x"], arr["y"], arr["z"], arr["p"] = pts[:, 0], pts[:, 1], pts[:, 2], pts[:, 3]
        f.write(arr.tobytes())

COLORS = [  # substring -> rgb (first match wins)
    ("blue_ice", (110, 170, 255)), ("packed_ice", (150, 190, 255)), ("ice", (160, 200, 250)), ("snow", (240, 245, 250)),
    ("water", (40, 80, 190)), ("red_wool", (200, 40, 40)), ("white_wool", (235, 235, 235)), ("yellow", (240, 200, 40)),
    ("orange", (230, 130, 30)), ("gold", (240, 200, 40)), ("black", (30, 30, 35)), ("lime", (110, 210, 40)),
    ("leaves", (30, 90, 25)), ("log", (90, 65, 35)), ("wood", (90, 65, 35)), ("planks", (150, 110, 60)), ("spruce", (70, 50, 30)),
    ("oak", (150, 110, 60)), ("stone_brick", (120, 120, 120)), ("stone", (125, 125, 125)), ("cobble", (110, 110, 110)),
    ("deepslate", (70, 70, 75)), ("grass_block", (95, 150, 50)), ("moss", (85, 130, 45)), ("dirt", (110, 80, 50)),
    ("podzol", (90, 65, 35)), ("gravel", (130, 125, 120)), ("sand", (215, 205, 150)), ("glass", (200, 230, 255)),
    ("hay", (200, 170, 30)), ("lantern", (250, 200, 90)), ("glowstone", (250, 200, 90)), ("lamp", (250, 200, 90)),
    ("barrier", (255, 0, 255)), ("fern", (60, 130, 50)), ("grass", (80, 140, 50)), ("flower", (230, 80, 120)),
    ("poppy", (220, 40, 40)), ("white", (235, 235, 235)), ("red", (200, 40, 40)), ("blue", (40, 60, 200)),
]
def color_of(name):
    for k, c in COLORS:
        if k in name: return c
    return (140, 140, 140)

def top_view(g, x1, z1, x2, z2, scale=3, ymin=-5, ymax=45, extra=None):
    """Top-down image: highest non-air block per column, shaded by height. extra: callable(draw,sx,sz) to annotate."""
    from PIL import Image, ImageDraw
    pal_rgb = np.array([color_of(n.split('[')[0]) for n in g.names] + [(0, 0, 0)], np.uint8)
    W, H = x2 - x1 + 1, z2 - z1 + 1
    img = np.zeros((H, W, 3), np.uint8)
    for z in range(z1, z2 + 1):
        for x in range(x1, x2 + 1):
            if not g.inb(x, 0, z): continue
            col = g.a[x - g.mn[0], :, z - g.mn[2]]
            ys = np.nonzero(col >= 0)[0]
            ys = ys[(ys + g.mn[1] >= ymin) & (ys + g.mn[1] <= ymax)]
            if len(ys) == 0: img[z - z1, x - x1] = (20, 40, 100); continue
            y = ys[-1]; c = pal_rgb[col[y]].astype(float)
            c *= 0.75 + 0.25 * min(1, max(0, (y + g.mn[1] + 2) / 12))
            img[z - z1, x - x1] = np.clip(c, 0, 255)
    im = Image.fromarray(img).resize((W * scale, H * scale), Image.NEAREST)
    return im
