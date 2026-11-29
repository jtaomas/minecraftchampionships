"""Tiny voxel raycaster + overlay helpers for the Hall of Fame design renders. Pure numpy/PIL."""
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFont

# ---------------------------------------------------------------- palette
PAL_RGB = [(0, 0, 0)]
PAL_A = [0.0]
PAL_E = [0.0]
IDX = {}


def mat(name, rgb, alpha=1.0, emit=0.0):
    IDX[name] = len(PAL_RGB)
    PAL_RGB.append(rgb)
    PAL_A.append(alpha)
    PAL_E.append(emit)


DYES = ["red", "orange", "yellow", "lime", "green", "cyan", "light_blue", "blue", "purple", "pink"]
DYE_RGB = {"red": (170, 44, 40), "orange": (240, 118, 19), "yellow": (250, 200, 40), "lime": (112, 190, 28),
           "green": (84, 120, 30), "cyan": (21, 150, 160), "light_blue": (58, 175, 225), "blue": (53, 70, 175),
           "purple": (128, 50, 180), "pink": (240, 140, 175)}
TEAM_NAMES = ["Red", "Orange", "Yellow", "Lime", "Green", "Cyan", "Aqua", "Blue", "Purple", "Pink"]

mat("white", (236, 238, 238))
mat("red", (150, 30, 30))
mat("cyan_c", (20, 128, 140))
mat("orange_c", (232, 100, 0))
mat("yellow_c", (245, 180, 20))
mat("gold", (246, 208, 61))
mat("quartz", (236, 230, 222))
mat("black", (12, 14, 20))
mat("blackstone", (52, 48, 56))
mat("stone_bricks", (125, 124, 126))
mat("andesite", (135, 138, 137))
mat("cream", (226, 214, 172))
mat("silver", (200, 204, 210))
mat("bronze", (176, 104, 56))
mat("sea", (176, 206, 196), emit=1)
mat("glass", (210, 232, 240), alpha=0.28)
mat("cyan_glass", (60, 200, 210), alpha=0.35)
mat("red_wool", (160, 38, 34))
mat("bricks", (150, 96, 82))
mat("terra", (152, 94, 67))
mat("granite", (150, 104, 86))
mat("blue_t", (76, 83, 115))
mat("blue_c", (44, 46, 143))
mat("ochre", (240, 190, 80), emit=1)
mat("grass", (96, 150, 60))
mat("leaf", (60, 110, 40))
mat("dark_grey", (60, 62, 68))
mat("lantern", (250, 220, 130), emit=1)
for dd in DYES:
    mat("w_" + dd, DYE_RGB[dd])
    mat("c_" + dd, tuple(int(c * 0.93) for c in DYE_RGB[dd]))
PAL_RGB_NP = np.array(PAL_RGB, dtype=np.float32)
PAL_A_NP = np.array(PAL_A, dtype=np.float32)
PAL_E_NP = np.array(PAL_E, dtype=np.float32)
M = IDX


# ---------------------------------------------------------------- grid
class Grid:
    def __init__(self, u0, u1, v0, v1, h0, h1):
        self.o = (u0, v0, h0)
        self.a = np.zeros((u1 - u0 + 1, v1 - v0 + 1, h1 - h0 + 1), np.int16)

    def ok(self, u, v, h):
        s = self.a.shape
        return 0 <= u - self.o[0] < s[0] and 0 <= v - self.o[1] < s[1] and 0 <= h - self.o[2] < s[2]

    def set(self, u, v, h, m):
        if self.ok(u, v, h):
            self.a[u - self.o[0], v - self.o[1], h - self.o[2]] = M[m] if isinstance(m, str) else m

    def get(self, u, v, h):
        return int(self.a[u - self.o[0], v - self.o[1], h - self.o[2]]) if self.ok(u, v, h) else 0

    def box(self, u0, u1, v0, v1, h0, h1, m):
        mm = M[m] if isinstance(m, str) else m
        for u in range(min(u0, u1), max(u0, u1) + 1):
            for v in range(min(v0, v1), max(v0, v1) + 1):
                for h in range(min(h0, h1), max(h0, h1) + 1):
                    if self.ok(u, v, h):
                        self.a[u - self.o[0], v - self.o[1], h - self.o[2]] = mm


# ---------------------------------------------------------------- camera / raycast
class Cam:
    def __init__(self, pos, look, vfov=70.0, size=(1024, 576), ortho=None, up=None):
        self.pos = np.array(pos, float)
        self.size = size
        self.vfov = vfov
        self.ortho = ortho
        f = np.array(look, float) - self.pos
        self.f = f / np.linalg.norm(f)
        up = np.array([0, 0, 1.0]) if up is None else np.array(up, float)
        if up is None or (abs(self.f[2]) > 0.999 and up[2] == 1.0):
            up = np.array([1.0, 0, 0])
        r = np.cross(self.f, up)
        self.r = r / np.linalg.norm(r)
        self.u = np.cross(self.r, self.f)
        self.ty = math.tan(math.radians(vfov) / 2)
        self.tx = self.ty * size[0] / size[1]

    def project(self, P):
        rel = np.array(P, float) - self.pos
        if self.ortho:
            sx = rel @ self.r / (self.ortho * 0.5 * self.size[0] / self.size[1])
            sy = rel @ self.u / (self.ortho * 0.5)
            fw = float(rel @ self.f)
            return ((sx * 0.5 + 0.5) * self.size[0], (0.5 - sy * 0.5) * self.size[1], fw), fw
        fw = rel @ self.f
        if fw < 0.2:
            return None, fw
        sx = (rel @ self.r) / fw / self.tx
        sy = (rel @ self.u) / fw / self.ty
        dist = float(np.linalg.norm(rel))
        return ((sx * 0.5 + 0.5) * self.size[0], (0.5 - sy * 0.5) * self.size[1], dist), dist

    def pxpb(self, dist):
        if self.ortho:
            return self.size[1] / self.ortho
        return self.size[1] / (2 * max(dist, 0.3) * self.ty)


SKY_TOP = np.array([120, 175, 235], np.float32)
SKY_BOT = np.array([205, 228, 245], np.float32)


def render(G, cam, maxd=400.0, sky=True):
    W, H = cam.size
    ys, xs = np.mgrid[0:H, 0:W]
    nx = ((xs + 0.5) / W * 2 - 1).ravel()
    ny = (1 - (ys + 0.5) / H * 2).ravel()
    if cam.ortho:
        half = cam.ortho * 0.5
        org = cam.pos[None] + (nx * half * W / H)[:, None] * cam.r[None] + (ny * half)[:, None] * cam.u[None]
        d = np.repeat(cam.f[None], W * H, axis=0)
    else:
        org = np.repeat(cam.pos[None], W * H, axis=0)
        d = cam.f[None] + (nx * cam.tx)[:, None] * cam.r[None] + (ny * cam.ty)[:, None] * cam.u[None]
        d /= np.linalg.norm(d, axis=1, keepdims=True)
    n = W * H
    o = org - np.array(G.o, float)[None]
    dims = np.array(G.a.shape, float)
    dd = np.where(np.abs(d) < 1e-9, 1e-9, d)
    inv = 1.0 / dd
    t1 = (0 - o) * inv
    t2 = (dims[None] - o) * inv
    tmin = np.minimum(t1, t2)
    tmax_b = np.maximum(t1, t2)
    tn = tmin.max(1)
    tf = tmax_b.min(1)
    ent_ax = tmin.argmax(1)
    tn0 = np.maximum(tn, 0)
    valid = tf > tn0
    acc = np.zeros((n, 3), np.float32)
    trans = np.ones(n, np.float32)
    depth = np.full(n, 1e9, np.float32)
    surf = np.zeros((n, 3), np.float32)
    hit = np.zeros(n, bool)
    ids = np.nonzero(valid)[0]
    p = o[ids] + (tn0[ids] + 1e-4)[:, None] * d[ids]
    cell = np.clip(np.floor(p).astype(np.int32), 0, dims.astype(np.int32) - 1)
    di = dd[ids]
    invi = inv[ids]
    s = np.where(di > 0, 1, -1).astype(np.int32)
    tdelta = np.abs(invi)
    tmx = ((cell + (s > 0)) - p) * invi + (tn0[ids] + 1e-4)[:, None]
    axis = np.where(tn[ids] > 0, ent_ax[ids], 0)
    tcur = tn0[ids].copy()
    oi = o[ids]
    di_n = d[ids]
    A = G.a
    for step in range(1200):
        if ids.size == 0:
            break
        m = A[cell[:, 0], cell[:, 1], cell[:, 2]]
        solid = m > 0
        done = np.zeros(ids.size, bool)
        if solid.any():
            sel = np.nonzero(solid)[0]
            mm = m[sel]
            al = PAL_A_NP[mm]
            ax2 = axis[sel]
            sg = s[sel, ax2]
            sh = np.where(ax2 == 0, np.where(sg > 0, 0.80, 0.70), np.where(ax2 == 1, np.where(sg > 0, 0.64, 0.58), 1.0))
            sh = np.where((ax2 == 2) & (sg > 0), 0.5, sh).astype(np.float32)
            pt = oi[sel] + tcur[sel, None] * di_n[sel]
            fr = pt - np.floor(pt - 1e-4 * s[sel])
            edge = np.zeros(sel.size, bool)
            for k in range(3):
                e = np.minimum(fr[:, k], 1 - fr[:, k]) < 0.035
                edge |= (e & (ax2 != k))
            c = cell[sel]
            hsh = ((c[:, 0] * 73856093) ^ (c[:, 1] * 19349663) ^ (c[:, 2] * 83492791)) & 255
            nz = 0.97 + 0.06 * (hsh / 255.0)
            rgb = PAL_RGB_NP[mm]
            em = PAL_E_NP[mm]
            shade = np.where(em > 0, 1.08, sh * nz * np.where(edge, 0.90, 1.0)).astype(np.float32)
            col = np.clip(rgb * shade[:, None], 0, 255)
            gid = ids[sel]
            opq = al >= 0.999
            tr = ~opq
            if tr.any():
                g2 = gid[tr]
                a2 = al[tr]
                acc[g2] += (trans[g2] * a2)[:, None] * col[tr]
                trans[g2] *= (1 - a2)
            if opq.any():
                g3 = gid[opq]
                surf[g3] = col[opq]
                hit[g3] = True
                depth[g3] = tcur[sel][opq]
                done[sel[opq]] = True
        axn = np.argmin(tmx, axis=1)
        r = np.arange(ids.size)
        tcur = tmx[r, axn].copy()
        cell[r, axn] += s[r, axn]
        tmx[r, axn] += tdelta[r, axn]
        axis = axn
        out = ((cell[:, 0] < 0) | (cell[:, 1] < 0) | (cell[:, 2] < 0) | (cell[:, 0] >= dims[0]) | (cell[:, 1] >= dims[1])
               | (cell[:, 2] >= dims[2]) | (tcur > maxd))
        keep = ~(done | out)
        if not keep.all():
            ids = ids[keep]
            cell = cell[keep]
            tmx = tmx[keep]
            tdelta = tdelta[keep]
            s = s[keep]
            axis = axis[keep]
            tcur = tcur[keep]
            oi = oi[keep]
            di_n = di_n[keep]
    yy = (1 - (np.arange(H) + 0.5) / H)
    bg = (SKY_BOT[None] * (1 - yy[:, None] ** 0.8) + SKY_TOP[None] * (yy[:, None] ** 0.8)).astype(np.float32)
    bgim = np.repeat(bg[:, None, :], W, axis=1).reshape(n, 3)
    final = acc + trans[:, None] * np.where(hit[:, None], surf, bgim if sky else np.zeros((n, 3), np.float32))
    img = np.clip(final, 0, 255).astype(np.uint8).reshape(H, W, 3)
    return Image.fromarray(img), depth.reshape(H, W)


# ---------------------------------------------------------------- fonts
def font(sz, bold=True):
    for f in (["segoeuib.ttf", "arialbd.ttf"] if bold else ["segoeui.ttf", "arial.ttf"]):
        try:
            return ImageFont.truetype("C:/Windows/Fonts/" + f, max(6, int(sz)))
        except Exception:
            pass
    return ImageFont.load_default()


# ---------------------------------------------------------------- overlays (depth-tested)
def composite(img, depth, layer, dist, bias=0.0):
    la = np.array(layer)
    a = la[..., 3] > 0
    vis = a & (dist - bias < depth)
    base = np.array(img.convert("RGB"))
    al = (la[..., 3:4] / 255.0)
    out = np.where(vis[..., None], base * (1 - al) + la[..., :3] * al, base)
    return Image.fromarray(out.astype(np.uint8))


def text_label(img, depth, cam, pos, lines, scale=1.5, bg=(0, 0, 0, 110)):
    """lines: list of lines; a line is (text, rgb) or a list of such segments. One line is 0.25*scale blocks tall."""
    P, dist = cam.project(pos)
    if P is None:
        return img
    px = cam.pxpb(dist) * 0.25 * scale
    if px < 5:
        return img
    ft = font(px * 0.95)
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    dr = ImageDraw.Draw(layer)
    lines = [[ln] if isinstance(ln, tuple) else ln for ln in lines]
    ws = [sum(dr.textlength(t, font=ft) for t, _ in ln) for ln in lines]
    w = max(ws) + px * 0.5
    hgt = px * len(lines) * 1.05 + px * 0.2
    x0 = P[0] - w / 2
    y1 = P[1]
    y0 = y1 - hgt
    dr.rectangle([x0, y0, x0 + w, y1], fill=bg)
    for i, ln in enumerate(lines):
        tx = P[0] - ws[i] / 2
        ty = y0 + px * 0.1 + i * px * 1.05
        for t, c in ln:
            dr.text((tx + px * 0.06, ty + px * 0.06), t, font=ft, fill=(40, 40, 40, 255))
            dr.text((tx, ty), t, font=ft, fill=tuple(c) + (255,))
            tx += dr.textlength(t, font=ft)
    return composite(img, depth, layer, dist, bias=0.8)


def statue(img, depth, cam, foot, skin, shirt, pants=(40, 44, 70), hair=(60, 40, 30), crown=False, h_blocks=1.8):
    P, dist = cam.project(foot)
    Pt, _ = cam.project((foot[0], foot[1], foot[2] + h_blocks))
    if P is None or Pt is None:
        return img
    hp = P[1] - Pt[1]
    if hp < 8:
        return img
    k = hp / 32.0
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    dr = ImageDraw.Draw(layer)
    cx, by = P[0], P[1]

    def R(x0, y0, x1, y1, c):
        dr.rectangle([cx + x0 * k, by - (32 - y0) * k, cx + x1 * k, by - (32 - y1) * k], fill=tuple(c) + (255,))

    shade = tuple(int(c * 0.8) for c in shirt)
    R(-4, 20, 0, 32, pants)
    R(0, 20, 4, 32, tuple(int(c * 0.85) for c in pants))
    R(-4, 29, 0, 32, (30, 30, 34))
    R(0, 29, 4, 32, (30, 30, 34))
    R(-4, 8, 4, 20, shirt)
    R(-8, 8, -4, 20, shade)
    R(4, 8, 8, 20, shade)
    R(-8, 17, -4, 20, skin)
    R(4, 17, 8, 20, skin)
    R(-4, 0, 4, 8, skin)
    R(-4, 0, 4, 2, hair)
    R(-4, 0, -3, 4, hair)
    R(3, 0, 4, 4, hair)
    R(-3, 4, -1, 5, (40, 40, 60))
    R(1, 4, 3, 5, (40, 40, 60))
    R(-1, 6, 1, 7, (170, 100, 90))
    if crown:
        gold = (250, 200, 30)
        R(-4, -3, 4, 0, gold)
        R(-4, -5, -2, -3, gold)
        R(-1, -5, 1, -3, gold)
        R(2, -5, 4, -3, gold)
    return composite(img, depth, layer, dist, bias=1.3)


# ---------------------------------------------------------------- block fonts
G5 = {
    "H": ["X...X", "X...X", "XXXXX", "X...X", "X...X"], "A": [".XXX.", "X...X", "XXXXX", "X...X", "X...X"],
    "L": ["X....", "X....", "X....", "X....", "XXXXX"], "O": [".XXX.", "X...X", "X...X", "X...X", ".XXX."],
    "F": ["XXXXX", "X....", "XXXX.", "X....", "X...."], "M": ["X...X", "XX.XX", "X.X.X", "X...X", "X...X"],
    "E": ["XXXXX", "X....", "XXXX.", "X....", "XXXXX"]}
G3 = {
    "H": ["X.X", "X.X", "XXX", "X.X", "X.X"], "A": [".X.", "X.X", "XXX", "X.X", "X.X"], "L": ["X..", "X..", "X..", "X..", "XXX"],
    "O": ["XXX", "X.X", "X.X", "X.X", "XXX"], "F": ["XXX", "X..", "XX.", "X..", "X.."], "M": ["X.X", "XXX", "XXX", "X.X", "X.X"],
    "E": ["XXX", "X..", "XX.", "X..", "XXX"]}


def word_w(word, f):
    gw = len(next(iter(f.values()))[0])
    return len(word) * gw + (len(word) - 1)


def put_word(g, word, f, u, v_left, h_top, m):
    """Draw on the plane u=const; v_left is the viewer's LEFT edge (largest v); letters run towards decreasing v."""
    gw = len(next(iter(f.values()))[0])
    x = 0
    for ch in word:
        for r, row in enumerate(f[ch]):
            for c, bit in enumerate(row):
                if bit == "X":
                    g.set(u, v_left - (x + c), h_top - r, m)
        x += gw + 1


CROWN = ["X..X..X", "XX.X.XX", "XXXXXXX", "XXXXXXX"]


def put_pat(g, pat, u, v_left, h_top, m):
    for r, row in enumerate(pat):
        for c, bit in enumerate(row):
            if bit == "X":
                g.set(u, v_left - c, h_top - r, m)
