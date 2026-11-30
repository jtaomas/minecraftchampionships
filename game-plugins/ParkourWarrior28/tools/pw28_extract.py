"""Parkour Warrior 28 course extractor. DATA ONLY: the datapack's .mcfunction files are parsed as text, nothing is executed.
Run with  python -I pw28_extract.py <extracted world folder "Parkour Warrior 28 [v2.0.0]"> <out folder, e.g. mcc_pw28/pw28>

Writes <out>/course.yml (checkpoints, names, zones, animated sections) and copies the 13 structure templates the
datapack swaps (generated/minecraft/structures/*.nbt) to <out>/structures/. The Java game (McmParkourWarrior28) reads
both from the world folder. Map: "Parkour Warrior 28" by Lighted Technology (datapack "PKW1.0_CORE by La Feverenn");
no licence file in the GitHub repo, so the data stays with the (private, non-git) world folder.
"""
import os
import re
import shutil
import sys

SRC, OUT = sys.argv[1], sys.argv[2]
FN = os.path.join(SRC, "datapacks", "Core", "data", "m", "functions")


def read(rel):
    with open(os.path.join(FN, rel), encoding="utf-8") as f:
        return f.read()


def legacy(s):
    """Strip the JSON quoting of a CustomName:'"..."' value; keep the section-sign colours."""
    s = s.strip()
    if s.startswith('"') and s.endswith('"'):
        s = s[1:-1]
    return s.replace("\\'", "'").replace('\\"', '"')


# ---- checkpoints (load.mcfunction) ----------------------------------------------------------------------------
load = read("load.mcfunction")
markers = {}
order = []
for m in re.finditer(r"summon marker (-?\d+) (-?\d+) (-?\d+) \{(.*)\}", load):
    x, y, z, body = int(m.group(1)), int(m.group(2)), int(m.group(3)), m.group(4)
    tags = re.search(r'Tags:\[([^\]]*)\]', body).group(1)
    tags = [t.strip().strip('"') for t in tags.split(",")]
    tag = [t for t in tags if t not in ("reload", "checkpoint", "phantom")][0]
    name = re.search(r"CustomName:'(.*?)'", body)
    rot = re.search(r"Rotation:\[(-?[\d.]+)f\]", body)
    markers[tag] = dict(tag=tag, x=x, y=y, z=z, label=legacy(name.group(1)).strip() if name else "",
                        yaw=float(rot.group(1)) if rot else 0.0, phantom="phantom" in tags)
    order.append(tag)
ids = {}
for m in re.finditer(r"scoreboard players set @e\[tag=(\w+)\] checkpoint (-?\d+)", load):
    ids[m.group(1)] = int(m.group(2))

# ---- texts (langpack.mcfunction) ------------------------------------------------------------------------------
lang = {}
for m in re.finditer(r"summon marker ~ ~ ~ \{CustomName:'(.*?)',Tags:\[([^\]]*)\]", read("backend/langpack.mcfunction")):
    tags = [t.strip().strip('"') for t in m.group(2).split(",")]
    for t in tags:
        if t not in ("reload", "ico", "txt") and not t.startswith("txt"):
            lang[t] = legacy(m.group(1))

# challenge name of the challenge that STARTS at checkpoint k: tag t<k> (main/bonus), te<n><e|m|h> (endings)
def challenge_tag(tag):
    if tag.startswith("ce") and len(tag) == 4:            # ce1e ce1m ce2m ce3m ce1h ...
        return "te" + tag[2:]
    if re.fullmatch(r"c\d+", tag):
        return "t" + tag[1:]
    return None


# ---- animated sections (backend/anim/generate.mcfunction + per-anim functions) -------------------------------
gen = read("backend/anim/generate.mcfunction")
stands = []
for m in re.finditer(r"summon armor_stand (-?\d+) (-?\d+) (-?\d+) \{Tags:\[\"anim\",\"([\w-]+)\"\]", gen):
    stands.append((m.group(4), int(m.group(1)), int(m.group(2)), int(m.group(3))))
rand = {m.group(1): int(m.group(2)) for m in re.finditer(r"execute as @e\[tag=([\w-]+)\] run function m:utils/random(\d+)", gen)}
P = {1: 0.01, 20: 0.2, 33: 0.33, 40: 0.4, 50: 0.5}       # predicates: random_chance per roll, 100 rolls each
# player-checkpoint gates from tick.mcfunction ("if entity @a[scores={checkpoint=a..b}] as @e[tag=X]")
tick = read("tick.mcfunction")
gate = {m.group(3): (int(m.group(1)), int(m.group(2)))
        for m in re.finditer(r"scores=\{checkpoint=(\d+)\.\.(\d+)\}\] as @e\[tag=([\w-]+)\] run function m:backend/anim", tick)}

anims = []
for tag, x, y, z in stands:
    group = tag if tag in rand else None
    p = P[rand.get(tag, 20)]
    g = gate.get(tag)
    if tag == "b1-2":
        snd = [(int(a), int(b), int(c)) for a, b, c in re.findall(r"playsound block.stone.break block @s (-?\d+) (-?\d+) (-?\d+)", read("backend/anim/b1-2.mcfunction"))]
        anims.append(dict(type="swap", tag=tag, at=(x, y, z), p=p, gate=g, states=["b1-2-1", "b1-2-2"], sounds=snd))
    elif tag.startswith("m3-2-"):
        st = tag  # m3-2-1 .. 3 all cycle 1,2,3,2 of the m3-2 templates
        anims.append(dict(type="swap", tag=tag, at=(x, y, z), p=p, gate=g, states=["m3-2-1", "m3-2-2", "m3-2-3", "m3-2-2"], sounds=[(x + 5, y, z + 1)]))
    elif tag.startswith("b3-1-"):
        anims.append(dict(type="swap", tag=tag, at=(x, y, z), p=p, gate=g, states=[tag + "-1", tag + "-2"], sounds=[(x + 5, y, z + 3)]))
    elif tag == "b5-1":
        anims.append(dict(type="swap", tag=tag, at=(x, y, z), p=p, gate=g, states=["b5-1-1", "b5-1-2"], clear=(18, 0, 6), sounds=[]))
    elif tag == "b4-2":
        anims.append(dict(type="turnstile", tag=tag, at=(x, y, z), p=p, gate=g))
    elif tag == "hb6-2":
        anims.append(dict(type="walls", tag=tag, at=(x, y, z), p=p, gate=g))
    elif tag == "m5-1":
        anims.append(dict(type="runner", tag=tag, at=(x, y, z), p=p, gate=g, clear_within=39, kill_beyond=44, step_ticks=3))
    else:
        print("unknown anim", tag)

# ---- write ------------------------------------------------------------------------------------------------------
os.makedirs(os.path.join(OUT, "structures"), exist_ok=True)
sdir = os.path.join(SRC, "generated", "minecraft", "structures")
for f in sorted(os.listdir(sdir)):
    if f.endswith(".nbt"):
        shutil.copyfile(os.path.join(sdir, f), os.path.join(OUT, "structures", f))


def q(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"') + '"'


L = []
L.append("# Parkour Warrior 28 course data, generated by game-plugins/ParkourWarrior28/tools/pw28_extract.py from the map's")
L.append("# datapack (load.mcfunction checkpoint markers, langpack.mcfunction texts, backend/anim/*). Third-party map data:")
L.append("# keep it with the world folder, never in git or the plugin jar.")
L.append("credit: " + q("Parkour Warrior 28 by Lighted Technology (datapack PKW1.0_CORE by La Feverenn)"))
L.append("title: " + q("MCC28: Parkour Warrior"))
L.append("# A player within 'radius' blocks of a checkpoint marker takes that checkpoint (nearest wins), like the datapack's")
L.append("# 'if entity @e[tag=checkpoint,distance=..6]'. Falling more than fall-below blocks under the checkpoint's y sends")
L.append("# the player back to it (datapack var belowtrigger = 16).")
L.append("radius: 6")
L.append("fall-below: 16")
L.append("# barrier wall the datapack fills at z=34 until the run starts (fill 8 6 34 -8 10 34 barrier)")
L.append("gate: [-8, 6, 34, 8, 10, 34]")
L.append("checkpoints:")
for tag in order:
    mk = markers[tag]
    cid = ids.get(tag)
    ct = challenge_tag(tag)
    name = lang.get(ct, "") if ct else ""
    # summon with integer x/z centres the entity on the block (+0.5), y is kept
    L.append("  - {id: %d, tag: %s, x: %.1f, y: %d, z: %.1f, yaw: %.1f, phantom: %s, label: %s, name: %s}" % (
        cid, tag, mk["x"] + 0.5, mk["y"], mk["z"] + 0.5, mk["yaw"], "true" if mk["phantom"] else "false", q(mk["label"]), q(name)))
L.append("zones:")
for i in range(1, 6):
    L.append("  %d: %s" % (i, q(lang.get("chat_zone_%d" % i, "Zone %d" % i))))
L.append("texts:")
for k in sorted(lang):
    if k.startswith(("chat_", "title_", "subtitle_", "actionbar_", "award_")):
        L.append("  %s: %s" % (k, q(lang[k])))
L.append("# Animated sections (datapack backend/anim). Each runs a state change every N+1 ticks, N ~ Binomial(100, p) rolled at")
L.append("# game start (utils/randomXX + predicates). gate = the checkpoint range that has to be occupied for it to run.")
L.append("anims:")
for a in anims:
    parts = ["type: %s" % a["type"], "tag: %s" % a["tag"], "at: [%d, %d, %d]" % a["at"], "p: %.2f" % a["p"]]
    if a.get("gate"): parts.append("gate: [%d, %d]" % a["gate"])
    if a.get("states"): parts.append("states: [%s]" % ", ".join(a["states"]))
    if a.get("clear"): parts.append("clear: [%d, %d, %d]" % a["clear"])
    if a.get("sounds"): parts.append("sounds: [%s]" % ", ".join("[%d, %d, %d]" % s for s in a["sounds"]))
    if a["type"] == "runner": parts.append("clear-within: %d, kill-beyond: %d, step-ticks: %d" % (a["clear_within"], a["kill_beyond"], a["step_ticks"]))
    L.append("  - {" + ", ".join(parts) + "}")
with open(os.path.join(OUT, "course.yml"), "w", encoding="utf-8", newline="\n") as f:
    f.write("\n".join(L) + "\n")
print("checkpoints", len(order), "anims", len(anims), "texts", len(lang), "->", os.path.join(OUT, "course.yml"))
