"""Metro previews: compile MetroMap offline, dump it, render the reference camera angles with render_persp.py's
ray-caster (daylight sky instead of its night sky) plus top-down / iso with tools/render_preview.py, and write
side-by-side comparisons with the reference images (reference left, ours right).

Metro is an official MCC Sky Battle map by Noxcrew / Minecraft Championship; Noxcrew publicly allows recreations of
every Sky Battle map (see METRO_BUILD.md). Reference images stay third-party material.

Usage (from game-plugins/SkyBattle):  python tools/metro_previews.py [view ...]
Needs javac on PATH (any JDK 17+), numpy and Pillow.
"""
import os
import re
import subprocess
import sys
import types
from concurrent.futures import ThreadPoolExecutor

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
OUT = os.path.join(HERE, "out", "metro")
CLS = os.path.join(OUT, "cls")
DUMP = os.path.join(OUT, "metro.mcmdump.gz")
PREV = os.path.join(ROOT, "previews")
CMP = os.path.join(OUT, "cmp")
RES = os.path.join(ROOT, "..", "research", "mcc_archive")
SB2 = os.path.join(RES, "sky_battle", "sb-2", "frames")
MREF = os.path.join(RES, "sky_battle", "map_refs", "metro")
RP = os.path.join(ROOT, "..", "..", "tools", "render_preview.py")
SRC = os.path.join(ROOT, "src", "main", "java", "com", "mcm", "games", "skybattle")

# render_persp with a pale daylight sky (Metro is played in daylight); the shared file itself is not modified
_src = open(os.path.join(HERE, "render_persp.py"), encoding="utf-8").read()
_src = _src.replace("sky = np.stack([0.05 + 0.04 * vv, 0.09 + 0.06 * vv, 0.30 + 0.10 * vv], 1)",
                    "sky = np.stack([0.80 + 0.06 * vv, 0.80 + 0.07 * vv, 0.84 + 0.08 * vv], 1)")
_fog_old = "np.clip((tdist - 40) / 260.0, 0, 0.45)"
assert _fog_old in _src, "render_persp fog line changed"
_src = _src.replace(_fog_old, "np.clip((tdist - 40) / 900.0, 0, 0.10)")
_src = _src.replace("__file__", repr(os.path.join(HERE, "render_persp.py")))
persp_mod = types.ModuleType("render_persp_day")
exec(compile(_src.replace('if __name__ == "__main__":', "if False:"), "render_persp_day", "exec"), persp_mod.__dict__)

# name: (reference image, eye, look, fov) -- local map coordinates (drum 0 / cage 0 at +Z)
VIEWS = {
    # wiki render, camera fitted to the 7 visible cage towers (fit residual ~9 px)
    "aerial":      (os.path.join(SB2, "render_metro_revised_1920x1080.png"), (9.0, 91.9, 95.4), (3.5, -11.3, -3.2), 60),
    "drum_inside": (os.path.join(MREF, "000020_metro_spawn-drum-inside.jpg"), (1.5, 2.6, 81.2), (0, 4.5, 62), 70),
    "cage_ring":   (os.path.join(MREF, "000034_metro_cage-tower-from-ring.jpg"), (-22, -2.4, 56), (-3, 9, 61), 75),
    "white_plat":  (os.path.join(MREF, "000512_metro_white-platform.jpg"), (-15.8, -0.4, 63.6), (0, 1, 60), 75),
    "towers_ring": (os.path.join(MREF, "000042_metro_tower-balloons.jpg"), (-12, -2.4, 56), (-6, 22, 22), 75),
    "skyline":     (os.path.join(MREF, "000915_metro_skyline-from-walkway.jpg"), (-13.7, 10.6, 37.6), (-35, 4, 50), 75),
    # audit 2: the colonnade under the rim (yellow pillars, pit beyond) and a tower elevator pool from above
    "colonnade":   (os.path.join(SB2, "000119_metro_rail-bridge.jpg"), (-9.5, 18.6, 3.0), (2, 16.5, -1), 75),
    "elevator":    (os.path.join(MREF, "000068_metro_drum-water-column.jpg"), (-1.0, 44.0, 13.0), (-4.5, 39, 18), 75),
}


def sh(cmd):
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0:
        raise SystemExit(" ".join(cmd) + "\n" + r.stdout + r.stderr)
    return r.stdout


def build():
    os.makedirs(CLS, exist_ok=True)
    sh(["javac", "-d", CLS, os.path.join(SRC, "SkyModel.java"), os.path.join(SRC, "map", "Noise.java"),
        os.path.join(SRC, "map", "Bs.java"), os.path.join(SRC, "map", "Settle.java"),
        os.path.join(SRC, "map", "MetroMap.java"), os.path.join(HERE, "MetroPreview.java")])
    out = sh(["java", "-cp", CLS, "MetroPreview", DUMP, "10"])
    first = out.splitlines()[0]
    print(first[:260])
    m = re.search(r"origin (-?\d+) (-?\d+) (-?\d+)", first)
    return [float(m.group(1)), float(m.group(2)), float(m.group(3))]


_grid = {}


def persp(name, origin):
    _ref, eye, look, fov = VIEWS[name]
    if "g" not in _grid:
        _grid["g"] = persp_mod.load(DUMP)
    g, names = _grid["g"]
    img = persp_mod.render(g, names, origin, eye, look, fov, 1280, 720)
    img.save(os.path.join(PREV, "metro_" + name + ".png"))
    return name


def compare(name):
    ref = Image.open(VIEWS[name][0]).convert("RGB")
    ours = Image.open(os.path.join(PREV, "metro_" + name + ".png")).convert("RGB")
    h = 540
    ref = ref.resize((round(ref.width * h / ref.height), h), Image.LANCZOS)
    ours = ours.resize((round(ours.width * h / ours.height), h), Image.LANCZOS)
    im = Image.new("RGB", (ref.width + ours.width + 8, h + 28), (16, 18, 30))
    im.paste(ref, (0, 28))
    im.paste(ours, (ref.width + 8, 28))
    d = ImageDraw.Draw(im)
    d.text((6, 7), "REFERENCE " + os.path.basename(VIEWS[name][0]) + " (MCC, Noxcrew)", fill=(230, 230, 230))
    d.text((ref.width + 14, 7), "OURS metro_" + name + ".png (MetroMap)", fill=(230, 230, 230))
    # side-by-sides contain MCC frames: they stay local (tools/out is git-ignored), never in previews/
    os.makedirs(CMP, exist_ok=True)
    im.save(os.path.join(CMP, "metro_cmp_" + name + ".jpg"), quality=88)


def main():
    views = sys.argv[1:] or list(VIEWS) + ["top", "iso"]
    os.makedirs(PREV, exist_ok=True)
    origin = build()
    jobs = [v for v in views if v in VIEWS]
    _grid["g"] = persp_mod.load(DUMP)
    with ThreadPoolExecutor(3) as ex:
        for n in ex.map(lambda v: persp(v, origin), jobs):
            if VIEWS[n][0]:
                compare(n)
            print("rendered", n)
    if "top" in views:
        sh([sys.executable, RP, DUMP, os.path.join(PREV, "metro_top.png"), "--top"])
        print("rendered top")
    if "iso" in views:
        sh([sys.executable, RP, DUMP, os.path.join(PREV, "metro_iso.png"), "--angle", "0"])
        print("rendered iso")


if __name__ == "__main__":
    main()
