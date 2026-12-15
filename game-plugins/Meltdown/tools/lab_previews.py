"""Meltdown Laboratory previews: compile Md15LabGen offline (tools/LabPreview.java), dump the whole lab and every room,
render top-down + isometric images with tools/render_preview.py and write one audit sheet per room
(reference frames left, our top-down and iso right, the LabPreview audit lines underneath).

Usage (from game-plugins/Meltdown):  python tools/lab_previews.py [room ids ...|all|map]
  no args / "all": every room + the full map;  "map": only the full map;  e.g. "CORE L23" for single rooms.
Output: game-plugins/Meltdown/previews/lab/ (sheet_<room>.png, lab_top.png, lab_iso.png); work files in tools/out/.
Needs a JDK (javac/java on PATH or JAVA_HOME), numpy and Pillow.
"""
import os
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
OUT = os.path.join(HERE, "out")
CLS = os.path.join(OUT, "cls")
PREV = os.path.join(ROOT, "previews", "lab")
RP = os.path.join(ROOT, "..", "..", "tools", "render_preview.py")
SRC = os.path.join(ROOT, "src", "main", "java", "com", "mcm", "games", "meltdown", "mcc15")
REF = os.path.join(ROOT, "..", "research", "mcc_archive", "meltdown")
JAVA_HOME = os.environ.get("JAVA_HOME", r"C:\Users\LeonS\Desktop\java")

REFS = {
    "SPAWN": ["frames/rules_000337_meltdown_spawn_room_windows.jpg", "frames/lab_vod/015505_mcc26_lab_spawn_room_stairs.jpg",
              "frames/rules_000019_meltdown_spawn_door_orange_frame.jpg"],
    "CAPTURE": ["frames/lab_vod/015653_mcc26_lab_capture_room_stack_checker_2.jpg", "frames/lab_yt/mcctcc_000012_capture_room_stack_checker_wood.jpg",
                "frames/lab_vod/015732_mcc26_lab_capture_room_red_orange_wall_pattern.jpg"],
    "CORE": ["frames/lab_yt/mcc31_000048_fan_core_round_rim_overview.jpg", "frames/lab_yt/mcc31_000024_fan_core_blade_grates_lava_hub.jpg",
             "frames/lab_vod/015844_mcc26_lab_core_platform_bridges_2.jpg"],
    "ARM": ["frames/rules_000025_meltdown_room_topdown_layout.jpg", "frames/lab_vod/015459_mcc26_lab_ring_room_orange_pipes.jpg",
            "frames/rules_000116_meltdown_door_orange_beams.jpg"],
    "RING": ["frames/lab_vod/015526_mcc26_lab_ring_room_lime_tanks_machines.jpg", "frames/rules_000025_meltdown_room_topdown_layout.jpg",
             "frames/lab_vod/015547_mcc26_lab_ring_room_wood_crate_cover.jpg"],
}


def java(name):
    p = os.path.join(JAVA_HOME, "bin", name + ".exe")
    return p if os.path.exists(p) else name


def sh(cmd):
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0:
        raise SystemExit(" ".join(cmd) + "\n" + r.stdout + r.stderr)
    return r.stdout


def build():
    os.makedirs(CLS, exist_ok=True)
    sh([java("javac"), "-d", CLS, os.path.join(SRC, "Md15LabGen.java"), os.path.join(SRC, "Md15LabRooms.java"),
        os.path.join(SRC, "Md15CentralRoom.java"), os.path.join(HERE, "LabPreview.java")])
    return sh([java("java"), "-cp", CLS, "LabPreview", OUT])


def render(dump, png, *extra):
    sh([sys.executable, RP, dump, png, *extra])


def fit(im, h):
    return im.resize((max(1, int(im.width * h / im.height)), h), Image.LANCZOS)


def sheet(room, kind, audit_lines):
    top = Image.open(os.path.join(OUT, f"room_{room}_top.png")).convert("RGB")
    iso = Image.open(os.path.join(OUT, f"room_{room}_iso.png")).convert("RGB")
    refs = [Image.open(os.path.join(REF, r)).convert("RGB") for r in REFS[kind] if os.path.exists(os.path.join(REF, r))]
    H = 560
    tiles = [fit(r, H // 2) for r in refs[:2]]
    left_w = max([t.width for t in tiles] + [10])
    right = [fit(top, H), fit(iso, H)]
    W = left_w + sum(i.width for i in right) + 20
    text_h = 18 * (len(audit_lines) + 1) + 10
    img = Image.new("RGB", (W, H + text_h), (24, 24, 30))
    y = 0
    for t in tiles:
        img.paste(t, (0, y)); y += t.height
    x = left_w + 10
    for i in right:
        img.paste(i, (x, 0)); x += i.width + 5
    d = ImageDraw.Draw(img)
    d.text((5, H + 4), f"{room} ({kind}) - refs left, ours: top-down (roof cut) + iso", fill=(255, 220, 80))
    for k, line in enumerate(audit_lines):
        d.text((5, H + 22 + 18 * k), line[:220], fill=(220, 220, 220))
    os.makedirs(PREV, exist_ok=True)
    img.save(os.path.join(PREV, f"sheet_{room}.png"))


def main(args):
    out = build()
    print("\n".join(l for l in out.splitlines() if l.startswith("generated") or l.startswith("fill ") or "total" in l or "AUDIT" in l))
    rooms = {}
    for line in out.splitlines():
        if line.startswith("room "):
            p = line.split()
            rooms[p[1]] = (p[2].split("/")[0], line)
    want = list(rooms) if not args or args == ["all"] else [a for a in args if a in rooms]
    do_map = not args or "all" in args or "map" in args
    jobs = []
    with ThreadPoolExecutor(max_workers=4) as ex:
        if do_map:
            jobs.append(ex.submit(render, os.path.join(OUT, "lab_all.mcmdump.gz"), os.path.join(PREV, "lab_top.png"), "--top"))
            jobs.append(ex.submit(render, os.path.join(OUT, "lab_all.mcmdump.gz"), os.path.join(PREV, "lab_iso.png"), "--angle", "0", "--scale", "2"))
        for r in want:
            d = os.path.join(OUT, f"room_{r}.mcmdump.gz")
            jobs.append(ex.submit(render, d, os.path.join(OUT, f"room_{r}_top.png"), "--top", "--scale", "8"))
            jobs.append(ex.submit(render, d, os.path.join(OUT, f"room_{r}_iso.png"), "--angle", "0"))
        for j in jobs:
            j.result()
    for r in want:
        t, line = rooms[r]
        kind = t if t in REFS else "RING"
        audit = [line] + [l for l in out.splitlines() if l.startswith("AUDIT") and r in l]
        sheet(r, kind, audit)
        print("sheet", r)


if __name__ == "__main__":
    os.makedirs(PREV, exist_ok=True)
    main(sys.argv[1:])
