"""Coral previews: compile CoralMap offline, dump it, render the reference camera angles with a daytime copy of the
render_persp.py ray-caster (plus top-down / iso with tools/render_preview.py) and write side-by-side comparisons.

Coral is an official MCC Sky Battle map by Noxcrew / Minecraft Championship; Noxcrew publicly allowed recreations
(see CORAL_BUILD.md). Reference images stay third-party material.

Usage (from game-plugins/SkyBattle):  python tools/coral_previews.py [view ...]
Needs javac on PATH (any JDK 17+), numpy and Pillow.
"""
import importlib.util
import os
import re
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
OUT = os.path.join(HERE, "out", "coral")
CLS = os.path.join(OUT, "cls")
DUMP = os.path.join(OUT, "coral.mcmdump.gz")
PREV = os.path.join(ROOT, "previews")
ARCH = os.path.join(ROOT, "..", "research", "mcc_archive")
RP = os.path.join(ROOT, "..", "..", "tools", "render_preview.py")
SRC = os.path.join(ROOT, "src", "main", "java", "com", "mcm", "games", "skybattle")

_spec = importlib.util.spec_from_file_location("render_persp", os.path.join(HERE, "render_persp.py"))
rpp = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(rpp)
rp = rpp.rp

# colours the shared table lacks (coral plants fall back to one pink there)
EXTRA = {
    "tube_coral": (49, 87, 207), "tube_coral_fan": (49, 87, 207), "tube_coral_block": (49, 87, 207),
    "brain_coral": (207, 91, 159), "brain_coral_fan": (207, 91, 159), "brain_coral_block": (207, 91, 159),
    "bubble_coral": (165, 26, 162), "bubble_coral_fan": (165, 26, 162), "bubble_coral_block": (165, 26, 162),
    "fire_coral": (163, 35, 46), "fire_coral_fan": (163, 35, 46), "fire_coral_block": (163, 35, 46),
    "horn_coral": (216, 199, 66), "horn_coral_fan": (216, 199, 66), "horn_coral_block": (216, 199, 66),
    "sea_pickle": (90, 100, 40), "bamboo": (93, 144, 19), "bee_nest": (196, 150, 77), "hay_block": (166, 136, 38),
    "slime_block": (111, 192, 91), "campfire": (90, 60, 30), "lantern": (180, 140, 80), "dirt_path": (148, 122, 65),
    "blast_furnace": (100, 100, 100), "barrel": (134, 100, 58), "kelp_plant": (60, 120, 40),
}
PLANTS = ("coral", "seagrass", "short_grass", "fern", "dandelion", "tulip", "poppy", "sea_pickle", "campfire",
          "lantern", "fence", "chain", "iron_bars")


def resolve(nm):
    name = nm.split("[", 1)[0].split(":")[-1]
    base = name.replace("wall_fan", "fan")
    if base in EXTRA:
        c = EXTRA[base]
        a = 0.75 if any(p in base for p in PLANTS) and not base.endswith("_block") else 1.0
        return (c, c, a, 0.0, a >= 1.0, None)
    s = rp.resolve_block(nm)
    if s is not None and any(p in name for p in ("fence", "chain", "iron_bars", "short_grass", "tall_grass")):
        t, sd, a, e, so, st = s
        return (t, sd, min(a, 0.6), e, False, st)
    return s


def luts(names):
    n = len(names)
    top = np.zeros((n, 3), np.float32)
    side = np.zeros((n, 3), np.float32)
    alpha = np.zeros(n, np.float32)
    emit = np.zeros(n, np.float32)
    for i, nm in enumerate(names):
        if nm is None:
            continue
        s = resolve(nm)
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
    # sky: daytime pale blue gradient (Coral is a day map)
    vv = (1 - (ys + 0.5) / H).reshape(-1)
    sky = np.stack([0.78 - 0.30 * vv, 0.86 - 0.20 * vv, 0.98 - 0.04 * vv], 1).astype(np.float32)
    fog = np.clip((tdist - 30) / 110.0, 0, 0.75)[:, None]   # MC-like haze
    out = col + trans[:, None] * sky
    out = out * (1 - fog) + sky * fog
    img = np.clip(out.reshape(H, W, 3) * 255, 0, 255).astype(np.uint8)
    return Image.fromarray(img)



# name: (reference image, eye, look, fov)   -- local map coordinates (spawn 0 is at +Z). fov is VERTICAL (MC 70).
VIEWS = {
    "render":      ("source_hunt/src-4/images/wiki/sky_battle/SBA-Coral.png", (16, 15, 88), (-5, 10, 0), 85),
    "spawn_ship":  ("sky_battle/map_refs/coral/000310_coral_spawn_towers_ship_between.jpg", (-62, 4, 70), (0, 7, 0), 70),
    "spawn_vista": ("sky_battle/sb-1/frames/000010_coral_spawn_vista.jpg", (2, 4.6, 100), (-30, 6, 56), 70),
    "mid_bowl":    ("sky_battle/map_refs/coral/000928_coral_mid_bowl_game_over.jpg", (13, 30, -21), (-6, 0, 8), 70),
    "tower_path":  ("sky_battle/map_refs/coral/000322_coral_tower_island_path.jpg", (1, 5.6, 42), (0, 11, 63), 70),
    "pool":        ("sky_battle/map_refs/coral/000219_coral_spawn_pool_stone.jpg", (2, 6.5, 109), (-3, -1, 91), 70),
}


def sh(cmd):
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0:
        raise SystemExit(" ".join(cmd) + "\n" + r.stdout + r.stderr)
    return r.stdout


def build():
    os.makedirs(CLS, exist_ok=True)
    sh(["javac", "-d", CLS, os.path.join(SRC, "SkyModel.java"), os.path.join(SRC, "map", "Noise.java"),
        os.path.join(SRC, "map", "CoralMap.java"), os.path.join(HERE, "CoralPreview.java")])
    out = sh(["java", "-cp", CLS, "CoralPreview", DUMP, "10"])
    first = out.splitlines()[0]
    print(first[:400])
    m = re.search(r"origin (-?\d+) (-?\d+) (-?\d+)", first)
    return [float(m.group(1)), float(m.group(2)), float(m.group(3))]


_G = {}


def persp(name, origin):
    _ref, eye, look, fov = VIEWS[name]
    if "g" not in _G:
        _G["g"] = rpp.load(DUMP)
    g, names = _G["g"]
    img = render(g, names, origin, eye, look, fov, 1280, 720)
    img.save(os.path.join(PREV, "coral_" + name + ".png"))
    return name


def compare(name):
    ref = Image.open(os.path.join(ARCH, VIEWS[name][0])).convert("RGB")
    ours = Image.open(os.path.join(PREV, "coral_" + name + ".png")).convert("RGB")
    h = 540
    ref = ref.resize((round(ref.width * h / ref.height), h), Image.LANCZOS)
    ours = ours.resize((round(ours.width * h / ours.height), h), Image.LANCZOS)
    im = Image.new("RGB", (ref.width + ours.width + 8, h + 28), (16, 18, 30))
    im.paste(ref, (0, 28))
    im.paste(ours, (ref.width + 8, 28))
    d = ImageDraw.Draw(im)
    d.text((6, 7), "REFERENCE " + os.path.basename(VIEWS[name][0]) + " (MCC, Noxcrew)", fill=(230, 230, 230))
    d.text((ref.width + 14, 7), "OURS coral_" + name + ".png (CoralMap)", fill=(230, 230, 230))
    im.save(os.path.join(PREV, "coral_cmp_" + name + ".jpg"), quality=88)


def main():
    views = sys.argv[1:] or list(VIEWS) + ["top", "iso"]
    os.makedirs(PREV, exist_ok=True)
    origin = build()
    _G["g"] = rpp.load(DUMP)
    for v in [v for v in views if v in VIEWS]:
        persp(v, origin)
        compare(v)
        print("rendered", v)
    if "top" in views:
        sh([sys.executable, RP, DUMP, os.path.join(PREV, "coral_top.png"), "--top"])
        print("rendered top")
    if "iso" in views:
        sh([sys.executable, RP, DUMP, os.path.join(PREV, "coral_iso.png"), "--angle", "0"])
        print("rendered iso")


if __name__ == "__main__":
    main()
