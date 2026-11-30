#!/usr/bin/env python3
"""render_persp.py - perspective (pinhole camera) voxel ray-caster for MCMDUMP files, so a map can be compared
with in-game screenshots from the same viewpoint. Block colours come from the shared tools/render_preview.py.

Usage:
  python render_persp.py dump.mcmdump.gz out.png --origin OX OY OZ --eye X Y Z --look X Y Z
                         [--fov 70] [--size 1280x720] [--clip "x0 x1 y0 y1 z0 z1"]
--origin is the local coordinate of dump cell (0,0,0) (printed by BlizzardPreview); --eye/--look are local coords.
Blocks are drawn as full cubes (stairs/slabs/panes too); translucent blocks (ice, glass, panes) are blended.
"""
import argparse
import gzip
import importlib.util
import os
import sys

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
RP = os.path.join(HERE, "..", "..", "..", "tools", "render_preview.py")
spec = importlib.util.spec_from_file_location("render_preview", RP)
rp = importlib.util.module_from_spec(spec)
spec.loader.exec_module(rp)


def load(path):
    op = gzip.open if path.endswith(".gz") else open
    names, idx = [None], {}
    with op(path, "rt", encoding="utf-8") as f:
        hdr = f.readline().split()
        sx, sy, sz = int(hdr[2]), int(hdr[3]), int(hdr[4])
        g = np.zeros((sx, sy, sz), np.uint16)
        for line in f:
            p = line.split(" ", 3)
            if len(p) < 4:
                continue
            n = p[3].strip()
            i = idx.get(n)
            if i is None:
                i = idx[n] = len(names)
                names.append(n)
            g[int(p[0]), int(p[1]), int(p[2])] = i
    return g, names


def luts(names):
    n = len(names)
    top = np.zeros((n, 3), np.float32)
    side = np.zeros((n, 3), np.float32)
    alpha = np.zeros(n, np.float32)
    emit = np.zeros(n, np.float32)
    for i, nm in enumerate(names):
        if nm is None:
            continue
        s = rp.resolve_block(nm)
        if s is None:
            continue
        t, sd, a, e, _solid, _strip = s
        top[i], side[i], alpha[i], emit[i] = t, sd, a, e
        if "pane" in nm or "chain" in nm or "iron_bars" in nm:
            alpha[i] = max(alpha[i], 0.7)
    return top / 255.0, side / 255.0, alpha, emit


def render(g, names, origin, eye, look, fov, W, H, max_steps=700):
    top, side, alpha, emit = luts(names)
    sx, sy, sz = g.shape
    eye = np.array(eye, np.float64) - np.array(origin, np.float64)
    look = np.array(look, np.float64) - np.array(origin, np.float64)
    fwd = look - eye
    fwd /= np.linalg.norm(fwd)
    right = np.cross(fwd, [0, 1, 0])
    right /= np.linalg.norm(right)
    up = np.cross(right, fwd)
    th = np.tan(np.radians(fov) / 2)
    ys, xs = np.mgrid[0:H, 0:W]
    u = ((xs + 0.5) / W * 2 - 1) * th * W / H
    v = (1 - (ys + 0.5) / H * 2) * th
    d = fwd[None, None, :] + u[..., None] * right[None, None, :] + v[..., None] * up[None, None, :]
    d /= np.linalg.norm(d, axis=2, keepdims=True)
    d = d.reshape(-1, 3)
    N = d.shape[0]
    # start: eye, or entry into the grid box
    inv = 1.0 / np.where(np.abs(d) < 1e-9, 1e-9, d)
    lo = (0 - eye) * inv
    hi = (np.array([sx, sy, sz]) - eye) * inv
    tmin = np.maximum(np.max(np.minimum(lo, hi), axis=1), 0)
    tmax = np.min(np.maximum(lo, hi), axis=1)
    alive = tmax > tmin
    p = eye[None, :] + d * (tmin[:, None] + 1e-4)
    cell = np.floor(p).astype(np.int64)
    step = np.sign(d).astype(np.int64)
    step[step == 0] = 1
    nxt = cell + (step > 0)
    tnext = (nxt - eye[None, :]) * inv
    tdelta = np.abs(inv)
    face = np.full(N, 1, np.int64)   # axis of the face entered (0 x, 1 y, 2 z)
    col = np.zeros((N, 3), np.float32)
    trans = np.ones(N, np.float32)
    tdist = np.zeros(N, np.float32)
    lastid = np.zeros(N, np.int64)
    act = np.nonzero(alive)[0]
    # initial face: axis of largest entry plane
    ent = np.argmax(np.minimum(lo, hi), axis=1)
    face[:] = ent
    for _ in range(max_steps):
        if act.size == 0:
            break
        c = cell[act]
        inb = (c[:, 0] >= 0) & (c[:, 0] < sx) & (c[:, 1] >= 0) & (c[:, 1] < sy) & (c[:, 2] >= 0) & (c[:, 2] < sz)
        act = act[inb]
        c = c[inb]
        if act.size == 0:
            break
        bid = g[c[:, 0], c[:, 1], c[:, 2]].astype(np.int64)
        hit = (bid > 0) & (bid != lastid[act])
        if hit.any():
            hi_ = act[hit]
            b = bid[hit]
            f = face[hi_]
            base = np.where((f == 1)[:, None], top[b], side[b])
            shade = np.where(f == 1, np.where(d[hi_, 1] < 0, 1.0, 0.45), np.where(f == 0, 0.80, 0.66)).astype(np.float32)
            # exact hit point for block-edge lines + per-block tint
            tt = np.min(np.stack([tnext[hi_, k] - tdelta[hi_, k] for k in range(3)], 1), axis=1)
            tt = np.where(f == 0, tnext[hi_, 0] - tdelta[hi_, 0], np.where(f == 1, tnext[hi_, 1] - tdelta[hi_, 1], tnext[hi_, 2] - tdelta[hi_, 2]))
            hp = eye[None, :] + d[hi_] * tt[:, None]
            fr = hp - np.floor(hp)
            a1 = np.where(f == 0, fr[:, 1], fr[:, 0])
            a2 = np.where(f == 2, fr[:, 1], fr[:, 2])
            edge = np.minimum(np.minimum(a1, 1 - a1), np.minimum(a2, 1 - a2))
            line = np.where(edge < 0.045, 0.82, 1.0).astype(np.float32)
            cc = c[hit]
            hsh = ((cc[:, 0] * 73856093) ^ (cc[:, 1] * 19349663) ^ (cc[:, 2] * 83492791)) & 1023
            tint = (0.94 + 0.12 * hsh / 1023.0).astype(np.float32)
            rgb = base * (shade * line * tint)[:, None]
            rgb = rgb + emit[b][:, None] * 0.3
            a = alpha[b]
            a = np.where(a <= 0, 0, a)
            w = trans[hi_] * a
            col[hi_] += rgb * w[:, None]
            trans[hi_] *= (1 - a)
            tdist[hi_] = np.where(tdist[hi_] == 0, tt, tdist[hi_])
            done = trans[hi_] < 0.04
            keep = np.ones(act.size, bool)
            keep[np.nonzero(hit)[0][done]] = False
        else:
            keep = np.ones(act.size, bool)
        lastid[act] = bid
        act = act[keep]
        if act.size == 0:
            break
        tn = tnext[act]
        k = np.argmin(tn, axis=1)
        r = np.arange(act.size)
        cell[act, k] += step[act, k]
        tnext[act, k] += tdelta[act, k]
        face[act] = k
    # sky: night navy gradient
    vv = (1 - (ys + 0.5) / H).reshape(-1)
    sky = np.stack([0.05 + 0.04 * vv, 0.09 + 0.06 * vv, 0.30 + 0.10 * vv], 1).astype(np.float32)
    fog = np.clip((tdist - 40) / 260.0, 0, 0.45)[:, None]
    out = col + trans[:, None] * sky
    out = out * (1 - fog) + sky * fog
    img = np.clip(out.reshape(H, W, 3) * 255, 0, 255).astype(np.uint8)
    return Image.fromarray(img)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("input")
    ap.add_argument("output")
    ap.add_argument("--origin", type=float, nargs=3, required=True)
    ap.add_argument("--eye", type=float, nargs=3, required=True)
    ap.add_argument("--look", type=float, nargs=3, required=True)
    ap.add_argument("--fov", type=float, default=70)
    ap.add_argument("--size", default="1280x720")
    a = ap.parse_args()
    W, H = (int(v) for v in a.size.split("x"))
    g, names = load(a.input)
    img = render(g, names, a.origin, a.eye, a.look, a.fov, W, H)
    img.save(a.output)
    print("wrote", a.output)


if __name__ == "__main__":
    main()
