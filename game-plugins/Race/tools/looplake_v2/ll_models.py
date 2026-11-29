"""Shared table of the Loop Lake v2 obstacle models: used by the pack builder (textures + model json) and the map builder
(map.yml parts). size = real size in blocks (the item display scales the unit-cube model to it); base = the vanilla block
item the display uses (so a player without the pack sees a plain coloured block of the same size); cmd = custom_model_data."""

MODELS = {
    # name:           cmd,  size (x, y, z),        base item (fallback look)
    "panel_red":    (7401, (3.0, 2.0, 1.0),     "minecraft:red_terracotta"),
    "panel_hazard": (7402, (3.0, 2.0, 1.0),     "minecraft:yellow_terracotta"),
    "log":          (7403, (3.0, 1.5, 1.5),     "minecraft:spruce_log"),
    "blade":        (7404, (0.5, 3.0, 1.25),    "minecraft:oak_planks"),
    "hub":          (7405, (1.25, 1.25, 1.75),  "minecraft:gray_terracotta"),
    "boom":         (7406, (4.0, 0.5, 0.5),     "minecraft:white_terracotta"),
    "post":         (7407, (1.5, 2.25, 1.5),    "minecraft:red_terracotta"),
    "barge":        (7408, (6.0, 1.5, 3.0),     "minecraft:spruce_planks"),
    "pad":          (7409, (5.0, 0.1, 5.0),     "minecraft:light_blue_stained_glass"),
    "shadow":       (7410, (3.5, 0.1, 3.5),     "minecraft:black_stained_glass"),
    "slush":        (7411, (5.0, 0.1, 5.0),     "minecraft:snow_block"),
}

def cmd(name): return MODELS[name][0]
def size(name): return MODELS[name][1]
def base(name): return MODELS[name][2]
