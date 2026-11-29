"""Check images of the BUILT map (reads <map_dir>/blocks.mcmi.gz + map.yml written by ll_run.py): one top view per fork with the
checkpoint gates, mover footprints (rest pose = dashed, extended = solid), lamps, gantries and the lap line drawn on the real blocks.

python -I ll_check.py <map_dir> <out_dir>
"""
import sys, os, math, json
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.path.append(os.path.expanduser("~") + "/AppData/Roaming/Python/Python313/site-packages")
import numpy as np
from PIL import Image, ImageDraw, ImageFont
import llgrid

KIND_COL = {"slow": (230, 60, 60), "shove": (250, 160, 30), "kill": (255, 255, 255)}


def font(sz, bold=False):
    try: return ImageFont.truetype("C:/Windows/Fonts/%s.ttf" % ("arialbd" if bold else "arial"), sz)
    except Exception: return ImageFont.load_default()


def load_yml(path):
    """The map.yml written by ll_run is top-level keys + JSON flow lists: parse just what we need."""
    out = {}; key = None
    for line in open(path, encoding="utf-8"):
        line = line.rstrip("\n")
        if line.startswith("#") or not line.strip(): continue
        if not line.startswith(" ") and line.endswith(":") : key = line[:-1]; out[key] = []; continue
        if line.startswith("  - ") and key: out[key].append(json.loads(line[4:])); continue
        if ": " in line and not line.startswith(" "):
            k, v = line.split(": ", 1); out[k] = v
    return out


def rot(v, yawdeg):
    a = math.radians(yawdeg); c, s = math.cos(a), math.sin(a)
    return (v[0] * c + v[2] * s, v[1], -v[0] * s + v[2] * c)


def mover_boxes(m, ext):
    """Hazard boxes (map-local corners polygon in x,z) of the mover at rest (ext=0) or extended (ext=1; sliders only)."""
    px, py, pz = m["pivot"]; yaw = m.get("yaw", 0); sl = m.get("slide", [0, 0, 0])
    polys = []
    for b in m["boxes"]:
        x0, y0, z0, x1, y1, z1 = b[:6]
        pts = []
        for (x, z) in ((x0, z0), (x1, z0), (x1, z1), (x0, z1)):
            v = rot((x + sl[0] * ext, 0, z + sl[2] * ext), yaw)
            pts.append((px + v[0], pz + v[2]))
        polys.append(pts)
    return polys


def render(map_dir, out_dir):
    pts, names = llgrid.read_mcmi(os.path.join(map_dir, "blocks.mcmi.gz"))
    g = llgrid.Grid(pts, names)
    y = load_yml(os.path.join(map_dir, "map.yml"))
    os.makedirs(out_dir, exist_ok=True)
    fm = font(13); fb = font(15, True)

    def ctx_for(x1, z1, sc): return lambda p: ((p[0] - x1) * sc, (p[1] - z1) * sc)

    def draw_overlay(im, x1, z1, sc, cps=True):
        d = ImageDraw.Draw(im, "RGBA"); c = ctx_for(x1, z1, sc)
        for m in y.get("movers", []):
            col = KIND_COL.get(m["hit"], (255, 0, 255))
            for poly in mover_boxes(m, 0): d.polygon([c(p) for p in poly], outline=col + (255,), fill=col + (50,))
            if m["motion"] == "slider":
                for poly in mover_boxes(m, 1): d.polygon([c(p) for p in poly], outline=col + (255,), fill=col + (120,))
            else:
                px, pz = m["pivot"][0], m["pivot"][2]; r = max(abs(bb[3]) for bb in m["boxes"])
                cx, cz = c((px, pz)); d.ellipse([cx - r * sc, cz - r * sc, cx + r * sc, cz + r * sc], outline=col + (255,), width=1)
            if m["motion"] == "slider" and m["hit"] == "kill":
                pass
        for l in y.get("lamps", []):
            r = l["red"]; d.rectangle([c((r[0], r[2]))[0] - 3, c((r[0], r[2]))[1] - 3, c((r[0], r[2]))[0] + 5, c((r[0], r[2]))[1] + 5], fill=(255, 40, 40, 255), outline=(255, 255, 255, 255))
        for cp in y.get("checkpoints", []):
            for gg in cp["gates"]:
                G = gg["gate"]; at = G["at"]; dx, dz = G["dir"]; hw = G["width"] / 2.0
                lx, lz = -dz, dx
                a = c((at[0] - lx * hw, at[1] - lz * hw)); b2 = c((at[0] + lx * hw, at[1] + lz * hw))
                col = (255, 214, 40, 255) if "branch" not in gg else ((255, 90, 90, 255) if gg["branch"].endswith("hard") else (110, 255, 140, 255))
                d.line([a, b2], fill=col, width=2)
                d.text(c(at), str(cp["order"]), font=fb, fill=(255, 255, 255, 255), stroke_width=2, stroke_fill=(0, 0, 0, 255))
        ll = y["course"]; 
        return d

    # full map
    sc = 2
    im = llgrid.top_view(g, -272, 100, 175, 520, scale=sc).convert("RGB")
    draw_overlay(im, -272, 100, sc)
    im.save(os.path.join(out_dir, "built_full.png"))
    # per fork
    rep = json.load(open(os.path.join(map_dir, "build_report.json")))
    here = os.path.dirname(os.path.abspath(__file__))
    rf = {f["id"]: f for f in json.load(open(os.path.join(here, "rev2_forks.json")))["forks"]}
    HL = np.array(rep["hard_line"])
    for fid, f in rf.items():
        pts_ = np.vstack([HL[f["e0"] - 30:f["e1"] + 30], np.array(f["easy"])])
        x1, z1 = (pts_.min(0) - 20).astype(int); x2, z2 = (pts_.max(0) + 20).astype(int)
        sc = max(2, min(8, int(min(1700 / (x2 - x1), 1150 / (z2 - z1)))))
        im = llgrid.top_view(g, int(x1), int(z1), int(x2), int(z2), scale=sc).convert("RGB")
        draw_overlay(im, int(x1), int(z1), sc)
        d = ImageDraw.Draw(im)
        c = ctx_for(int(x1), int(z1), sc)
        d.line([c(p) for p in HL[f["e0"]:f["e1"] + 1]], fill=(255, 80, 80), width=1)
        d.line([c(p) for p in f["easy"]], fill=(80, 255, 120), width=1)
        rf_ = rep["forks"][fid]
        d.rectangle([0, 0, im.size[0], 52], fill=(14, 18, 28))
        d.text((8, 4), "%s %s - BUILT blocks, top view.  hard cut %d blocks (design line %d)  |  easy %d blocks (%.2fx design hard), R %d, %d %% over water" % (fid, f["name"], round(rf_["hard_blocks_centre_line"]), round(rf_["hard_blocks_design_line"]), round(rf_["easy_blocks"]), rf_["ratio_vs_design_hard"], round(rf_["easy_R"]), round(100 * rf_["easy_over_water"])), font=fb, fill=(255, 205, 60))
        d.text((8, 28), "red line = hard centre line, green = easy centre line; mover footprints: red slow / orange shove / white kill (dashed = rest, filled = extended); gates: yellow shared, number = order; lamp = red square", font=fm, fill=(200, 210, 230))
        im.save(os.path.join(out_dir, "built_%s.png" % fid))


if __name__ == "__main__":
    render(sys.argv[1], sys.argv[2])
