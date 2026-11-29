"""MAP_SPEC 9.2 cleanup: strip machinery, portals, spawners, containers other than chests, fire, infested blocks."""
import collections

import numpy as np
from nbtlib import Compound, List

from mcaworld import base

TO_AIR = {
    "redstone_wire", "repeater", "comparator", "observer", "piston", "sticky_piston", "piston_head", "moving_piston",
    "dispenser", "dropper", "hopper", "daylight_detector", "target", "note_block", "tnt", "command_block",
    "chain_command_block", "repeating_command_block", "structure_block", "jigsaw", "structure_void", "spawner",
    "trial_spawner", "vault", "fire", "soul_fire", "end_portal", "end_gateway", "nether_portal", "ender_chest",
    "trapped_chest", "redstone_torch", "redstone_wall_torch", "tripwire", "tripwire_hook", "brewing_stand", "lectern",
    "jukebox", "crafter", "light", "bell_unused",
}
RAILS = {"rail", "powered_rail", "detector_rail", "activator_rail"}
# containers with an inventory that are replaced by a plain look-alike block
REPLACE = {
    "barrel": "minecraft:stripped_spruce_log", "furnace": "minecraft:cobblestone", "blast_furnace": "minecraft:polished_andesite",
    "smoker": "minecraft:cobblestone", "chiseled_bookshelf": "minecraft:bookshelf", "decorated_pot": "minecraft:terracotta",
    "end_portal_frame": "minecraft:end_stone_bricks", "reinforced_deepslate": "minecraft:deepslate", "barrier": "minecraft:air",
}
# BE id -> substrings one of which must be in the block name for the BE to stay
BE_KEEP = {"sign": ("sign",), "hanging_sign": ("sign",), "skull": ("head", "skull"), "banner": ("banner",),
           "bed": ("bed",), "chest": ("chest",), "beacon": ("beacon",), "enchanting_table": ("enchanting",),
           "conduit": ("conduit",), "campfire": ("campfire",), "bell": ("bell",), "comparator": ("zzz",),
           "shulker_box": ("zzz",), "barrel": ("zzz",), "furnace": ("zzz",)}


def clean_world(w, keep_rails=False, keep_chests=True):
    pal = w.pal
    n = len(pal.names)
    mp = np.arange(n, dtype=np.uint16)
    removed = collections.Counter()
    air = pal["minecraft:air"]
    kinds = {}
    for i, nm in enumerate(pal.names):
        b = base(nm)
        if b in TO_AIR or (not keep_rails and b in RAILS) or "command_block" in b or "shulker_box" in b:
            mp[i] = air
            kinds[i] = b
        elif b in REPLACE:
            mp[i] = pal[REPLACE[b]]
            kinds[i] = b
        elif b.startswith("infested_"):
            tgt = "minecraft:" + b[len("infested_"):]
            mp[i] = pal[tgt]
            kinds[i] = "infested"
        elif b in ("chest",) and not keep_chests:
            mp[i] = air
            kinds[i] = b
    # palette may have grown while adding replacements
    mp = np.concatenate([mp, np.arange(len(mp), len(pal.names), dtype=np.uint16)])
    for ch in w.chunks.values():
        for sy, arr in ch.secs.items():
            tgt = mp[arr]
            diff = tgt != arr
            if diff.any():
                for i, c in zip(*np.unique(arr[diff], return_counts=True)):
                    removed[kinds[int(i)]] += int(c)
                ch.secs[sy] = tgt
                ch.dirty = True
        # block entities that no longer match their block; sign click events
        for k in list(ch.be):
            be = ch.be[k]
            bid = str(be["id"]).replace("minecraft:", "")
            blk = base(pal.names[w.get(*k)])
            keys = BE_KEEP.get(bid)
            if keys is None:
                if bid in ("sign",):
                    keys = ("sign",)
                else:
                    keys = (bid,)
            if not any(t in blk for t in keys):
                del ch.be[k]
                removed["be:" + bid] += 1
                continue
            if "sign" in bid:
                for side in ("front_text", "back_text"):
                    t = be.get(side)
                    if t is None:
                        continue
                    msgs = t.get("messages")
                    if msgs is None:
                        continue
                    for j in range(len(msgs)):
                        if "clickEvent" in str(msgs[j]) or "run_command" in str(msgs[j]):
                            msgs[j] = type(msgs[j])('""')
                            removed["sign click"] += 1
            if bid == "chest":
                be["Items"] = List[Compound]([])
                for bad in ("LootTable", "LootTableSeed", "CustomName", "Lock"):
                    if bad in be:
                        del be[bad]
    return removed
