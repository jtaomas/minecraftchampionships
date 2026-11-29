"""Rider's-eye renders of the BUILT blocks (voxel ray marcher): what a boat driver sees at a gantry, a lamp post, a rejoin ring.

python -I ll_view.py <map_dir> <out_dir>
"""
import sys, os, math, json
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
from PIL import Image, ImageDraw, ImageFont
import llgrid
from ll_check import load_yml, font


def render(g, cam, yaw_deg, pitch_deg=-3.0, W=960, H=540, fov=84.0, maxd=90.0, step=0.2):
    pal = np.array([llgrid.color_of(n.split("[")[0]) for n in g.names] + [(0, 0, 0)], np.float32)
    # colour tweaks so the concrete signage reads
    for i, n0 in enumerate(g.names):
        n = n0.split('[')[0]
        for key, c in (("black_concrete", (22, 22, 26)), ("lime_concrete", (95, 200, 35)), ("red_concrete", (200, 35, 35)), ("white_concrete", (235, 235, 235)),
                       ("yellow_concrete", (250, 200, 20)), ("gray_concrete", (80, 84, 92)), ("stone_bricks", (130, 130, 130)), ("spruce_planks", (110, 78, 44)),
                       ("packed_ice", (160, 200, 250)), ("blue_ice", (100, 160, 255)), ("water", (40, 70, 170)), ("grass_block", (92, 150, 52)), ("dirt", (110, 80, 50)),
                       ("moss_block", (80, 130, 45)), ("leaves", (36, 96, 30)), ("spruce_log", (84, 60, 34)), ("spruce_fence", (110, 78, 44)), ("snow_block", (245, 248, 250))):
            if key in n: pal[i] = c; break
    yaw = math.radians(yaw_deg); pit = math.radians(pitch_deg)
    fwd = np.array([math.sin(yaw) * math.cos(pit), math.sin(pit), math.cos(yaw) * math.cos(pit)])   # yaw 0 = +z, +90 = -x? (we pass map-space yaw: atan2(dx, dz))
    up0 = np.array([0, 1, 0.0]); rgt = np.cross(up0, fwd); rgt /= np.linalg.norm(rgt); upv = np.cross(fwd, rgt)
    ys, xs = np.mgrid[0:H, 0:W]
    u = (xs - W / 2.0) / (W / 2.0) * math.tan(math.radians(fov / 2)); v = -(ys - H / 2.0) / (W / 2.0) * math.tan(math.radians(fov / 2))
    dirs = fwd[None, None, :] + u[..., None] * rgt[None, None, :] * -1 + v[..., None] * upv[None, None, :]
    dirs /= np.linalg.norm(dirs, axis=2, keepdims=True)
    D = dirs.reshape(-1, 3); n = len(D)
    img = np.zeros((n, 3), np.float32)
    sky_t = np.clip(0.5 + 0.5 * D[:, 1] * 2.2, 0, 1)[:, None]
    img[:] = (np.array([200, 225, 250]) * (1 - sky_t) + np.array([110, 165, 235]) * sky_t)
    hit = np.zeros(n, bool); mn = g.mn; sz = g.sz
    for k in range(1, int(maxd / step)):
        t = k * step
        p = cam[None, :] + D * t
        ix = np.floor(p[:, 0]).astype(int) - mn[0]; iy = np.floor(p[:, 1]).astype(int) - mn[1]; iz = np.floor(p[:, 2]).astype(int) - mn[2]
        ok = (ix >= 0) & (ix < sz[0]) & (iy >= 0) & (iy < sz[1]) & (iz >= 0) & (iz < sz[2]) & ~hit
        idx = np.where(ok)[0]
        if len(idx) == 0: continue
        val = g.a[ix[idx], iy[idx], iz[idx]]
        sel = idx[val >= 0]
        if len(sel):
            c = pal[g.a[ix[sel], iy[sel], iz[sel]]]
            shade = 1.0 - 0.45 * (t / maxd)
            img[sel] = c * (0.78 + 0.22 * (np.abs(D[sel, 1]) < 0.7))[:, None] * shade + np.array([200, 225, 250]) * (1 - shade) * 0.4
            hit[sel] = True
    return Image.fromarray(np.clip(img.reshape(H, W, 3), 0, 255).astype(np.uint8))


def yaw_of_dir(dx, dz): return math.degrees(math.atan2(dx, dz))


def main(map_dir, out_dir):
    pts, names = llgrid.read_mcmi(os.path.join(map_dir, "blocks.mcmi.gz"))
    g = llgrid.Grid(pts, names)
    rep = json.load(open(os.path.join(map_dir, "build_report.json")))
    os.makedirs(out_dir, exist_ok=True)
    f = font(20, True)
    for i, v in enumerate(rep["views"]):
        cam = np.array([v["cam"][0], v["cam"][1], v["cam"][2]])
        im = render(g, cam, yaw_of_dir(v["dir"][0], v["dir"][1]), pitch_deg=v.get("pitch", 1.0), W=800, H=450)
        d = ImageDraw.Draw(im); d.text((10, 8), v["name"], font=f, fill=(255, 255, 255), stroke_width=2, stroke_fill=(0, 0, 0))
        im.save(os.path.join(out_dir, "view_%02d_%s.png" % (i, "".join(ch if ch.isalnum() else "_" for ch in v["name"]).lower())))
        print(v["name"])


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
