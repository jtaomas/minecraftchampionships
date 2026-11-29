"""Top-down renders of a World (colours from tools/render_preview.py)."""
import os
import sys

import numpy as np
from PIL import Image, ImageDraw

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "..", "tools"))
import render_preview as rp  # noqa: E402

_lut_cache = {}


def lut_for(pal):
    n = len(pal.names)
    c = _lut_cache.get("n")
    if c is None or c[0] < n:
        top = np.zeros((n, 3), np.float32)
        alpha = np.zeros(n, np.float32)
        emit = np.zeros(n, np.float32)
        for i, nm in enumerate(pal.names):
            if i == 0:
                continue
            r = rp.resolve_block(nm)
            if r is None:
                continue
            top[i], alpha[i], emit[i] = r[0], r[2], r[3]
        _lut_cache["n"] = (n, dict(top=top / 255.0, alpha=alpha, emit=emit))
    return _lut_cache["n"][1]


def topdown(world, x0, z0, x1, z1, ymin=-64, ymax=319, scale=3, ycap=None):
    """Returns PIL image of the surface seen from above between ymin..ymax (inclusive)."""
    box = world.get_box(x0, ymin, z0, x1, ymax, z1)  # [y,z,x]
    lut = lut_for(world.pal)
    top = lut["top"]
    alpha = lut["alpha"]
    emit = lut["emit"]
    NY, NZ, NX = box.shape
    C = np.zeros((NZ, NX, 3), np.float32)
    H = np.full((NZ, NX), -1, np.int32)
    A = np.zeros((NZ, NX), np.float32)
    for y in range(NY):
        ids = box[y]
        a = alpha[ids]
        pres = a > 0
        if not pres.any():
            continue
        em = emit[ids]
        f = (0.66 + 0.40 * y / max(NY - 1, 1)) * (1 - em) + 1.1 * em
        col = top[ids] * f[..., None]
        op = pres & (a >= 0.99)
        tr = pres & ~op
        C[op] = col[op]
        A[op] = 1
        if tr.any():
            at = a[tr][:, None]
            C[tr] = col[tr] * at + C[tr] * (1 - at)
        H[pres & (a >= 0.5)] = y
    nw = np.full_like(H, -1)
    nw[1:, 1:] = H[:-1, :-1]
    dh = np.where((H >= 0) & (nw >= 0), H - nw, 0)
    C *= (1 + 0.06 * np.clip(dh, -4, 4)).astype(np.float32)[..., None]
    img = np.clip(C * 255, 0, 255).astype(np.uint8)
    if scale > 1:
        img = np.repeat(np.repeat(img, scale, 0), scale, 1)
    im = Image.fromarray(img, "RGB")
    return im


class Overlay:
    def __init__(self, im, x0, z0, scale):
        self.im, self.x0, self.z0, self.s = im, x0, z0, scale
        self.d = ImageDraw.Draw(im)

    def px(self, x, z):
        return (x - self.x0 + 0.5) * self.s, (z - self.z0 + 0.5) * self.s

    def dot(self, x, z, col, r=None):
        r = r or max(2, self.s * 0.9)
        cx, cy = self.px(x, z)
        self.d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=col, outline=(0, 0, 0))

    def rect(self, x0, z0, x1, z1, col, w=2):
        a = self.px(x0 - 0.5, z0 - 0.5)
        b = self.px(x1 + 0.5, z1 + 0.5)
        self.d.rectangle([a[0], a[1], b[0], b[1]], outline=col, width=w)

    def text(self, x, z, t, col=(255, 255, 255)):
        cx, cy = self.px(x, z)
        self.d.text((cx, cy), t, fill=col)


def side(world, axis, fixed, a0, a1, y0, y1, scale=8):
    """Side view along axis ('x': fixed z, a=x; 'z': fixed x, a=z)."""
    if axis == "x":
        box = world.get_box(a0, y0, fixed, a1, y1, fixed)[:, 0, :]   # [y, a]
    else:
        box = world.get_box(fixed, y0, a0, fixed, y1, a1)[:, :, 0]
    lut = lut_for(world.pal)
    top, alpha = lut["top"], lut["alpha"]
    img = np.zeros(box.shape + (3,), np.float32)
    img[:] = (0.55, 0.75, 0.95)
    a = alpha[box]
    for_c = top[box]
    m = a > 0
    img[m] = for_c[m] * a[m][:, None] + img[m] * (1 - a[m][:, None])
    img = np.clip(img[::-1] * 255, 0, 255).astype(np.uint8)
    img = np.repeat(np.repeat(img, scale, 0), scale, 1)
    return Image.fromarray(img, "RGB")
