#!/usr/bin/env python3
"""Regenerates the bingo_caves datapack from the VANILLA 1.21.1 worldgen JSON.

Why a script: in 1.21.1 the overworld cave density functions are not in the server jar as JSON; they come from the
vanilla data generator. Get them with (Java 21):
    java -DbundlerMainClass=net.minecraft.data.Main -jar cache/mojang_1.21.1.jar --server --output <GEN>
and extract data/minecraft/worldgen/noise_settings/overworld.json from the inner META-INF/versions/1.21.1/server-1.21.1.jar
(the generator also writes noise_settings, so <GEN> alone is enough).

    python build_pack.py <GEN>/data/minecraft/worldgen  [out dir, default ./bingo_caves]

BINGO-WORLD ONLY. Nothing in the minecraft: namespace that other worlds use is overridden. The pack adds
  * bingo:caves                      a copy of the vanilla overworld noise settings with bigger caves
  * bingo:caves/*                    the four cave density functions it changes (entrances/spaghetti 3D, spaghetti 2D, modulator, noodle)
  * minecraft:large_biomes           the world PRESET of the vanilla "large biomes" world type, now pointing at bingo:caves
The Bingo plugin creates its world with WorldType.LARGE_BIOMES (when this pack is active); no other world uses that
preset, so survival_world, the lobby and every minigame world keep the vanilla generator. Biomes come from the plugin's own
BiomeProvider, so "large biomes" never changes biome sizes; the terrain shape is the normal overworld one (bingo:caves is a copy of
minecraft:overworld, not of minecraft:large_biomes). No ore feature, no structure set and no carver (carvers are global) is touched.
Tuning knobs are in P below; every one is "vanilla value -> ours".
"""
import json, os, sys, copy

P = dict(
    # cheese caves (the big caverns): vanilla cave_cheese offset 0.27. Lower = bigger, more frequent caverns.
    cheese_offset=0.27, cheese_offset_new=0.05,
    # spaghetti 3D tunnels (inside overworld/caves/entrances): thickness constant and noise weight
    sp3d_thick=-0.0765, sp3d_thick_new=-0.10,
    sp3d_noise=-0.0115, sp3d_noise_new=-0.017,
    # spaghetti 2D (flat winding tunnels): thickness modulator constant and the horizontal width factor
    sp2d_mod=-0.95, sp2d_mod_new=-1.10,
    sp2d_width=0.083, sp2d_width_new=0.11,
    # noodle tunnels: thickness constant, and the "noodle allowed here" noise cutoff (vanilla 0.0)
    noodle_thick=-0.07500000000000001, noodle_thick_new=-0.10,
    noodle_cut=0.0, noodle_cut_new=-0.20,
)
if os.environ.get("PACK_PARAMS"):
    P.update(json.loads(os.environ["PACK_PARAMS"]))


def load(p):
    with open(p, encoding="utf-8") as f:
        return json.load(f)


def save(p, d):
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w", encoding="utf-8", newline="\n") as f:
        json.dump(d, f, indent=2)
        f.write("\n")


def walk(o, fn):
    if isinstance(o, dict):
        fn(o)
        for v in o.values():
            walk(v, fn)
    elif isinstance(o, list):
        for v in o:
            walk(v, fn)


def close(a, b):
    return isinstance(a, (int, float)) and abs(a - b) < 1e-9


REN = {  # vanilla density function -> ours (only the four that are changed)
    "minecraft:overworld/caves/entrances": "bingo:caves/entrances",
    "minecraft:overworld/caves/noodle": "bingo:caves/noodle",
    "minecraft:overworld/caves/spaghetti_2d": "bingo:caves/spaghetti_2d",
    "minecraft:overworld/caves/spaghetti_2d_thickness_modulator": "bingo:caves/spaghetti_2d_thickness_modulator",
}


def rename_refs(o):
    """Point every reference to a changed function at our copy (strings in the density function trees)."""
    if isinstance(o, dict):
        return {k: rename_refs(v) for k, v in o.items()}
    if isinstance(o, list):
        return [rename_refs(v) for v in o]
    if isinstance(o, str):
        return REN.get(o, o)
    return o


def main():
    src = sys.argv[1]
    out = sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "bingo_caves")
    if os.path.isdir(out):
        import shutil
        shutil.rmtree(out)
    bw = os.path.join(out, "data", "bingo", "worldgen")
    n = {"cheese": 0, "sp3d": 0, "sp2d": 0, "noodle": 0, "refs": 0}

    # 1. noise settings: a COPY of the overworld settings as bingo:caves; cheese cave offset (0.27 added to the cave_cheese noise)
    ns = load(os.path.join(src, "noise_settings", "overworld.json"))

    def cheese(o):
        if o.get("type") == "minecraft:add" and close(o.get("argument1"), P["cheese_offset"]):
            a2 = o.get("argument2")
            if isinstance(a2, dict) and a2.get("noise") == "minecraft:cave_cheese":
                o["argument1"] = P["cheese_offset_new"]
                n["cheese"] += 1
    walk(ns["noise_router"]["final_density"], cheese)
    assert n["cheese"] == 1, n
    before = json.dumps(ns)
    ns = rename_refs(ns)
    n["refs"] = sum(before.count('"%s"' % k) for k in REN)
    assert n["refs"] >= 3, n
    save(os.path.join(bw, "noise_settings", "caves.json"), ns)

    # 2. spaghetti 3D (+ cave entrances) live in caves/entrances
    ent = load(os.path.join(src, "density_function", "overworld", "caves", "entrances.json"))

    def sp3d(o):
        if o.get("type") == "minecraft:add" and close(o.get("argument1"), P["sp3d_thick"]):
            m = o.get("argument2")
            if isinstance(m, dict) and m.get("type") == "minecraft:mul" and close(m.get("argument1"), P["sp3d_noise"]):
                o["argument1"] = P["sp3d_thick_new"]
                m["argument1"] = P["sp3d_noise_new"]
                n["sp3d"] += 1
    walk(ent, sp3d)
    assert n["sp3d"] == 1, n
    save(os.path.join(bw, "density_function", "caves", "entrances.json"), rename_refs(ent))

    # 3. spaghetti 2D: width factor + thickness modulator
    sp2 = load(os.path.join(src, "density_function", "overworld", "caves", "spaghetti_2d.json"))

    def w2(o):
        if o.get("type") == "minecraft:mul" and close(o.get("argument1"), P["sp2d_width"]):
            o["argument1"] = P["sp2d_width_new"]
            n["sp2d"] += 1
    walk(sp2, w2)
    assert n["sp2d"] == 1, n
    save(os.path.join(bw, "density_function", "caves", "spaghetti_2d.json"), rename_refs(sp2))
    mod = load(os.path.join(src, "density_function", "overworld", "caves", "spaghetti_2d_thickness_modulator.json"))
    assert close(mod["argument"]["argument1"], P["sp2d_mod"]), mod
    mod["argument"]["argument1"] = P["sp2d_mod_new"]
    save(os.path.join(bw, "density_function", "caves", "spaghetti_2d_thickness_modulator.json"), rename_refs(mod))

    # 4. noodle tunnels
    nd = load(os.path.join(src, "density_function", "overworld", "caves", "noodle.json"))
    assert close(nd["max_exclusive"], P["noodle_cut"]), nd
    nd["max_exclusive"] = P["noodle_cut_new"]

    def nth(o):
        if o.get("type") == "minecraft:add" and close(o.get("argument1"), P["noodle_thick"]):
            o["argument1"] = P["noodle_thick_new"]
            n["noodle"] += 1
    walk(nd, nth)
    assert n["noodle"] == 1, n
    save(os.path.join(bw, "density_function", "caves", "noodle.json"), rename_refs(nd))

    # 5. the world preset the Bingo world is created with (WorldType.LARGE_BIOMES): overworld -> bingo:caves
    wp = load(os.path.join(src, "world_preset", "large_biomes.json"))
    assert wp["dimensions"]["minecraft:overworld"]["generator"]["settings"] == "minecraft:large_biomes", wp
    wp["dimensions"]["minecraft:overworld"]["generator"]["settings"] = "bingo:caves"
    save(os.path.join(out, "data", "minecraft", "worldgen", "world_preset", "large_biomes.json"), wp)

    save(os.path.join(out, "pack.mcmeta"), {
        "pack": {"pack_format": 48,
                 "description": "Bingo caves: bigger cheese/spaghetti/noodle caves for the Bingo world only. No ore, structure or other-world changes."}})
    # zip copy (deterministic) that the plugin ships as a resource and installs into <main world>/datapacks/
    import zipfile
    zp = out.rstrip("/\\") + ".zip"
    with zipfile.ZipFile(zp, "w", zipfile.ZIP_DEFLATED) as z:
        for root, _, files in os.walk(out):
            for fn in sorted(files):
                full = os.path.join(root, fn)
                zi = zipfile.ZipInfo(os.path.relpath(full, out).replace(os.sep, "/"), (2024, 1, 1, 0, 0, 0))
                zi.compress_type = zipfile.ZIP_DEFLATED
                z.writestr(zi, open(full, "rb").read())
    print("wrote", out, zp, n)


if __name__ == "__main__":
    main()
