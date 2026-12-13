"""Pick a border half-width that cuts the fewest builds. Read only.

Usage: python -E edgecut.py <view_world> CX CZ HMIN HMAX
For every half-width h in HMIN..HMAX (step 4), counts the man-made blocks (not terrain, trees or plants) in the columns
on the border line, and lists the largest builds the line would cut through.
"""
import sys

import numpy as np

import mcaworld
from mcaworld import base

world, CX, CZ, HMIN, HMAX = sys.argv[1], *map(int, sys.argv[2:6])
w = mcaworld.World(world)
X0, Z0, X1, Z1 = w.bounds()
NATURE = ("stone", "dirt", "grass", "sand", "gravel", "water", "bedrock", "andesite", "diorite", "granite", "deepslate",
          "tuff", "clay", "_ore", "lava", "snow", "ice", "podzol", "mycelium", "terracotta", "dirt_path", "farmland",
          "leaves", "log", "wood", "fern", "flower", "tulip", "poppy", "dandelion", "orchid", "allium", "bluet", "daisy",
          "cornflower", "lily", "vine", "bush", "kelp", "seagrass", "sugar_cane", "mushroom", "petals", "moss", "rose",
          "lilac", "peony", "sunflower", "bamboo", "cactus", "pumpkin", "melon", "coarse", "rooted", "mud", "calcite",
          "dripstone", "obsidian", "sapling", "azalea", "roots", "hay", "barrier")
DOME = {"glass"}  # the plain-glass dome over some maps is not a build
names = w.pal.names
art = np.array([i != 0 and base(n) not in DOME and not any(k in base(n) for k in NATURE) for i, n in enumerate(names)])
NX, NZ = X1 - X0 + 1, Z1 - Z0 + 1
cnt = np.zeros((NZ, NX), np.int32)
for (cx, cz), ch in w.chunks.items():
    for sy, a in ch.secs.items():
        if a is None:
            continue
        v = art[a.reshape(16, 16, 16)].sum(0)
        cnt[cz * 16 - Z0:cz * 16 - Z0 + 16, cx * 16 - X0:cx * 16 - X0 + 16] += v


def edge(h):
    tot, hits = 0, []
    xa, xb, za, zb = CX - h, CX + h - 1, CZ - h, CZ + h - 1
    pts = [(x, za) for x in range(xa, xb + 1)] + [(x, zb) for x in range(xa, xb + 1)] + \
          [(xa, z) for z in range(za, zb + 1)] + [(xb, z) for z in range(za, zb + 1)]
    run, start = 0, None
    for i, (x, z) in enumerate(pts):
        c = int(cnt[z - Z0, x - X0]) if X0 <= x <= X1 and Z0 <= z <= Z1 else 0
        tot += c
        if c >= 3:
            run += c
            start = start or (x, z)
        elif run:
            hits.append((run, start)); run, start = 0, None
    hits.sort(reverse=True)
    return tot, hits[:4]


for h in range(HMIN, HMAX + 1, 4):
    t, hits = edge(h)
    print(f"half {h} ({2 * h} across): {t} man-made blocks on the line; biggest cuts " +
          ", ".join(f"{n}@{p}" for n, p in hits))
