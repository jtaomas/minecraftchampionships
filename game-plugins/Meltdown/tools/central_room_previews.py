"""owner 2026-12-15: Central Core (Md15CentralRoom) previews and path audit.

Compiles Md15LabGen + Md15LabRooms + Md15CentralRoom + tools/CentralRoomPreview.java offline, dumps the core room and
renders: central_room_iso.png and central_room_top.png (tools/render_preview.py, cut above the balcony railing),
central_room_iso_floor.png (cut at door height, turned 90 degrees, shows the ground floor under the balcony), and
perspective views with game-plugins/SkyBattle/tools/render_persp.py: central_room_door.png (from the north door),
central_room_above.png (high over the balcony, like the owner's "from above" shot), central_room_side.png (beside a
wing pillar, like the "side crates" shot), central_room_tunnel.png (from the west doorway, like the "from tunnel" shot).

Usage (from game-plugins/Meltdown):  python tools/central_room_previews.py
Output: game-plugins/Meltdown/previews/central_room_*.png; work files in tools/out/. Needs a JDK, numpy, Pillow.
"""
import os
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
OUT = os.path.join(HERE, "out")
CLS = os.path.join(OUT, "cls_core")
PREV = os.path.join(ROOT, "previews")
RP = os.path.join(ROOT, "..", "..", "tools", "render_preview.py")
PERSP = os.path.join(ROOT, "..", "SkyBattle", "tools", "render_persp.py")
SRC = os.path.join(ROOT, "src", "main", "java", "com", "mcm", "games", "meltdown", "mcc15")
JAVA_HOME = os.environ.get("JAVA_HOME", r"C:\Users\LeonS\Desktop\java")


def java(name):
    p = os.path.join(JAVA_HOME, "bin", name + ".exe")
    return p if os.path.exists(p) else name


def sh(cmd):
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0:
        raise SystemExit(" ".join(cmd) + "\n" + r.stdout + r.stderr)
    return r.stdout


def main():
    os.makedirs(CLS, exist_ok=True)
    os.makedirs(PREV, exist_ok=True)
    sh([java("javac"), "-d", CLS] + [os.path.join(SRC, f) for f in ("Md15LabGen.java", "Md15LabRooms.java", "Md15CentralRoom.java")]
       + [os.path.join(HERE, "CentralRoomPreview.java")])
    out = sh([java("java"), "-cp", CLS, "com.mcm.games.meltdown.mcc15.CentralRoomPreview", OUT])
    print(out)
    info = {}
    for line in out.splitlines():
        p = line.split()
        if p and p[0] == "origin":
            info["origin"] = [float(v) for v in p[1:4]]
        if p and p[0] == "core":
            info["size"], info["x0"], info["z0"], info["roof"] = int(p[2]), int(p[4]), int(p[6]), int(p[8])
    ox, oy, oz = info["origin"]
    n, x0, z0 = info["size"], info["x0"], info["z0"]
    c = n // 2
    cx, cz = x0 + c + 0.5, z0 + c + 0.5
    full = os.path.join(OUT, "core_full.mcmdump.gz")
    cut = os.path.join(OUT, "core_cut.mcmdump.gz")
    cut_low = os.path.join(OUT, "core_cut_low.mcmdump.gz")
    o = [str(v) for v in (ox, oy, oz)]

    def persp(name, eye, look, fov=75):
        sh([sys.executable, PERSP, full, os.path.join(PREV, name), "--origin", *o,
            "--eye", *[str(v) for v in eye], "--look", *[str(v) for v in look], "--fov", str(fov), "--size", "1280x720"])

    jobs = []
    with ThreadPoolExecutor(max_workers=4) as ex:
        jobs.append(ex.submit(sh, [sys.executable, RP, cut, os.path.join(PREV, "central_room_iso.png"), "--angle", "0"]))
        jobs.append(ex.submit(sh, [sys.executable, RP, cut_low, os.path.join(PREV, "central_room_iso_floor.png"), "--angle", "1"]))
        jobs.append(ex.submit(sh, [sys.executable, RP, cut, os.path.join(PREV, "central_room_top.png"), "--top", "--scale", "10"]))
        # from the north door, eye height, looking at the crate stack
        jobs.append(ex.submit(persp, "central_room_door.png", (cx, 65.6, z0 + 0.5), (cx, 65.0, cz)))
        # from the west doorway further back (the tunnel shot)
        # (the generated core doors are shut: the eye stands between the shutter and the core wall)
        jobs.append(ex.submit(persp, "central_room_tunnel.png", (x0 - 0.6, 65.6, cz + 0.4), (cx, 64.5, cz), 80))
        # high over the south-east balcony looking down at the platform (the "from above" shot)
        jobs.append(ex.submit(persp, "central_room_above.png", (cx + 2, 84.0, cz + c - 3), (cx, 64.0, cz - 1), 80))
        # on the floor in the south-east corner between two wing pillars, looking at the platform edge (the "side crates" shot)
        jobs.append(ex.submit(persp, "central_room_side.png", (cx + c - 6, 66.6, cz + c - 5), (cx + 2, 64.5, cz + 2), 80))
        for j in jobs:
            j.result()
    print("previews in", PREV)


if __name__ == "__main__":
    main()
