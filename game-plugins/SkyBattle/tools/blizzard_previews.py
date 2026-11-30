"""Blizzard previews: compile BlizzardMap offline, dump it, render the reference camera angles with render_persp.py
(plus top-down / iso with tools/render_preview.py) and write side-by-side comparisons with the reference images.

Blizzard is an official MCC Sky Battle map by Noxcrew / Minecraft Championship; Noxcrew publicly allowed
recreations (see BLIZZARD_BUILD.md). Reference images stay third-party material.

Usage (from game-plugins/SkyBattle):  python tools/blizzard_previews.py [view ...]
Needs javac on PATH (any JDK 17+), numpy and Pillow.
"""
import os
import re
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
OUT = os.path.join(HERE, "out", "blizzard")
CLS = os.path.join(OUT, "cls")
DUMP = os.path.join(OUT, "blizzard.mcmdump.gz")
PREV = os.path.join(ROOT, "previews")
REFS = os.path.join(ROOT, "..", "research", "mcc_archive", "sky_battle", "map_refs", "blizzard")
RP = os.path.join(ROOT, "..", "..", "tools", "render_preview.py")
PERSP = os.path.join(HERE, "render_persp.py")
SRC = os.path.join(ROOT, "src", "main", "java", "com", "mcm", "games", "skybattle")

# name: (reference image, eye, look, fov)   -- local map coordinates (pod 0 is at +Z)
VIEWS = {
    "aerial":    ("wiki_SB-Blizzard_render.png", (-18, 46, 57), (2, 6, -8), 68),
    "pod_above": ("purpled_VS5q4L_t0047s.jpg", (-1, 11, 77), (0.5, -2, 64), 80),
    "pod_eye":   ("purpled_VS5q4L_t0057s.jpg", (1.5, 2.6, 67), (3, 6, 34), 75),
    "courtyard": ("purpled_VS5q4L_t0210s.jpg", (3, 19, 25.5), (-3, 9, -20), 75),
    "pod_under": ("purpled_VS5q4L_t0076s.jpg", (-4, -1, 63), (0.5, -3, 70), 75),
    "station":   ("purpled_VS5q4L_t0090s.jpg", (-10, 2.6, 41), (-17, 4, 53), 75),
    "castle_out": ("001010_blizzard_starting_in.jpg", (40, 2.6, 53), (13, 10, 27), 75),
}


def sh(cmd):
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0:
        raise SystemExit(" ".join(cmd) + "\n" + r.stdout + r.stderr)
    return r.stdout


def build():
    os.makedirs(CLS, exist_ok=True)
    sh(["javac", "-d", CLS, os.path.join(SRC, "SkyModel.java"), os.path.join(SRC, "map", "Noise.java"),
        os.path.join(SRC, "map", "BlizzardMap.java"), os.path.join(HERE, "BlizzardPreview.java")])
    out = sh(["java", "-cp", CLS, "BlizzardPreview", DUMP, "10"])
    first = out.splitlines()[0]
    print(first[:220])
    m = re.search(r"origin (-?\d+) (-?\d+) (-?\d+)", first)
    return [m.group(1), m.group(2), m.group(3)]


def persp(name, origin):
    _ref, eye, look, fov = VIEWS[name]
    png = os.path.join(PREV, "blizzard_" + name + ".png")
    sh([sys.executable, PERSP, DUMP, png, "--origin", *origin, "--eye", *map(str, eye), "--look", *map(str, look),
        "--fov", str(fov), "--size", "1280x720"])
    return name


def compare(name):
    ref = Image.open(os.path.join(REFS, VIEWS[name][0])).convert("RGB")
    ours = Image.open(os.path.join(PREV, "blizzard_" + name + ".png")).convert("RGB")
    h = 540
    ref = ref.resize((round(ref.width * h / ref.height), h), Image.LANCZOS)
    ours = ours.resize((round(ours.width * h / ours.height), h), Image.LANCZOS)
    im = Image.new("RGB", (ref.width + ours.width + 8, h + 28), (16, 18, 30))
    im.paste(ref, (0, 28))
    im.paste(ours, (ref.width + 8, 28))
    d = ImageDraw.Draw(im)
    d.text((6, 7), "REFERENCE " + VIEWS[name][0] + " (MCC, Noxcrew)", fill=(230, 230, 230))
    d.text((ref.width + 14, 7), "OURS blizzard_" + name + ".png (BlizzardMap)", fill=(230, 230, 230))
    im.save(os.path.join(PREV, "blizzard_cmp_" + name + ".jpg"), quality=88)


def main():
    views = sys.argv[1:] or list(VIEWS) + ["top", "iso"]
    os.makedirs(PREV, exist_ok=True)
    origin = build()
    jobs = [v for v in views if v in VIEWS]
    with ThreadPoolExecutor(4) as ex:
        for n in ex.map(lambda v: persp(v, origin), jobs):
            compare(n)
            print("rendered", n)
    if "top" in views:
        sh([sys.executable, RP, DUMP, os.path.join(PREV, "blizzard_top.png"), "--top"])
        print("rendered top")
    if "iso" in views:
        sh([sys.executable, RP, DUMP, os.path.join(PREV, "blizzard_iso.png"), "--angle", "0"])
        print("rendered iso")


if __name__ == "__main__":
    main()
