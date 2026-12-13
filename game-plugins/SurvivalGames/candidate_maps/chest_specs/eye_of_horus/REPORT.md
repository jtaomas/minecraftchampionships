# eye_of_horus survey (read-only, sgview_eye_of_horus)

Made by `map_build/survey.py`. Coordinates are view-world coordinates. Files: chests.csv (plan), chests.json (all numbers),
existing_chests_dropped.csv, topdown_plain.png, topdown_chests.png.
Render key: red square = proposed start border, yellow square = Last Stand box (scaled), blue squares = pads,
gold = centre chests, purple = good, white = kept normal, green = added normal, red dots = dropped existing chests,
teal = ender chests.

## Size
- World: x -288..207, z -48..479 (496 x 528); spawn (-15, 64, 208).
- Walkable from the centre: 143,413 columns. Extent x -240..166 (407), z 18..424 (407) (1 % trimmed).
- Proposed border: **416 x 416** centred (-37, 220) -> x -245..170, z 12..427; holds 98 % of the walkable columns.
- Walkable share of the square 81 %, water surface 2 %.

## Centre and pads
- Centre (-37, 62, 220): densest chest cluster (8 chests within 8).
- Pad ring: radius 16, rotation 6 deg; worst bump inside a pad 1, height spread between pads 0.

## Chests
- Existing: 368 chests, 39 ender chests.
- Plan: **310** = 12 centre + 28 good + 270 normal (232 kept, 78 added).
- Dropped existing: {'clumped': 13, 'unreachable': 100, 'within 10 of a pad': 5, 'outside border': 9, 'extra cornucopia chest': 9}.
- Loot gap (walkable ground to nearest chest): max 26.0, p95 19.4, mean 10.9.
- Quadrants (non-centre): {'NW': 82, 'NE': 79, 'SW': 59, 'SE': 78}.

## To strip (MAP_SPEC 9.2)
- redstone_wire: 1220
- redstone_torch: 251
- piston_head: 181
- repeater: 169
- piston: 169
- furnace: 166
- rail: 163
- sticky_piston: 147
- moving_piston: 88
- ender_chest: 39
- trapped_chest: 32
- brewing_stand: 23
- anvil: 14
- spawner: 12
- hopper: 12
- enchanting_table: 6
- beacon: 6
- dispenser: 5
- dropper: 3
- comparator: 2
- chipped_anvil: 1

## Run log
```
chunks 913 bounds (-288, -48, 207, 479) spawn (-15, 64, 208)
chests 368 ender chests 39
to strip {'redstone_wire': 1220, 'redstone_torch': 251, 'piston_head': 181, 'repeater': 169, 'piston': 169, 'furnace': 166, 'rail': 163, 'sticky_piston': 147, 'moving_piston': 88, 'ender_chest': 39, 'trapped_chest': 32, 'brewing_stand': 23, 'anvil': 14, 'spawner': 12, 'hopper': 12, 'enchanting_table': 6, 'beacon': 6, 'dispenser': 5, 'dropper': 3, 'comparator': 2, 'chipped_anvil': 1}
y range for walking -1 261
centre (-37, 220) densest chest cluster (8 chests within 8)
reachable columns 143413
walkable extent (trim 0%): x -254..179 (434)  z 4..439 (436)
walkable extent (trim 1%): x -240..166 (407)  z 18..424 (407)
walkable extent (trim 2%): x -231..157 (389)  z 26..416 (391)
border half 208 (416 across), holds 97.9% of walkable columns
walkable share of the square 81%, water surface 2%
pad ring radius 16 rot 6: worst pad bump 1, height spread 0
coverage top-up: +78 chests (radius 26.0)
chest plan 310: {'centre': 12, 'normal': 270, 'good': 28}; kept 232, added 78, dropped 136
loot gap: max 26.0, p95 19.4, mean 10.9; quadrants {'NW': 82, 'NE': 79, 'SW': 59, 'SE': 78}
```
