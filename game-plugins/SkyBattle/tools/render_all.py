"""Render every Sky Battle review dump (tools/out/dumps) with the shared renderer, then write small JPEG copies
for the review page into previews/.  Usage: python tools/render_all.py"""
import os
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
RENDER = os.path.join(ROOT, "..", "..", "tools", "render_preview.py")
DUMPS = os.path.join(HERE, "out", "dumps")
PNG = os.path.join(HERE, "out", "png")
JPG = os.path.join(ROOT, "previews")
os.makedirs(PNG, exist_ok=True)
os.makedirs(JPG, exist_ok=True)

jobs = []
for f in sorted(os.listdir(DUMPS)):
    name = f.replace(".mcmdump.gz", "")
    src = os.path.join(DUMPS, f)
    if name.startswith("map"):
        jobs.append((src, name + "_top", ["--top"]))
        jobs.append((src, name + "_iso", ["--angle", "0"]))
    elif name.endswith("_a"):
        base = name[:-2]
        # angle 2 looks at the template's front (-z, the side that faces mid)
        jobs.append((src, base + "_front", ["--angle", "2"]))
        jobs.append((src, base + "_back", ["--angle", "0"]))
    elif name == "mid_vault":
        jobs.append((src, name, ["--angle", "2"]))
        jobs.append((src, "mid_vault_top", ["--top"]))
    else:
        jobs.append((src, name, ["--angle", "2"]))


def run(job):
    src, out, extra = job
    png = os.path.join(PNG, out + ".png")
    r = subprocess.run([sys.executable, RENDER, src, png] + extra, capture_output=True, text=True)
    if r.returncode != 0:
        return out + " FAILED: " + r.stderr[-400:]
    im = Image.open(png).convert("RGB")
    w = 1400 if out.startswith("map") else 900
    if im.width > w:
        im = im.resize((w, round(im.height * w / im.width)), Image.LANCZOS)
    im.save(os.path.join(JPG, out + ".jpg"), quality=86, optimize=True)
    return out


with ThreadPoolExecutor(max_workers=6) as ex:
    for res in ex.map(run, jobs):
        print(res, flush=True)
