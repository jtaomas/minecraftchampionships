# destinys_shiv survey (read-only, sgview_destinys_shiv)

Made by `map_build/survey.py`. Coordinates are view-world coordinates. Files: chests.csv (plan), chests.json (all numbers),
existing_chests_dropped.csv, topdown_plain.png, topdown_chests.png.
Render key: red square = proposed start border, yellow square = Last Stand box (scaled), blue squares = pads,
gold = centre chests, purple = good, white = kept normal, green = added normal, red dots = dropped existing chests,
teal = ender chests.

## Size
- World: x -4960..-4305, z 272..911 (656 x 640); spawn (-4544, 63, 579).
- Walkable from the centre: 254,875 columns. Extent x -4906..-4347 (560), z 339..881 (543) (1 % trimmed).
- Proposed border: **416 x 416** centred (-4565, 588) -> x -4773..-4358, z 380..795; holds 64 % of the walkable columns.
- Walkable share of the square 94 %, water surface 9 %.

## Centre and pads
- Centre (-4565, 60, 588): densest chest cluster (10 chests within 8).
- Pad ring: radius 16, rotation 18 deg; worst bump inside a pad 3, height spread between pads 3.

## Chests
- Existing: 320 chests, 0 ender chests.
- Plan: **333** = 12 centre + 30 good + 291 normal (123 kept, 210 added).
- Dropped existing: {'outside border': 117, 'unreachable': 67, 'clumped': 7, 'within 10 of a pad': 6}.
- Loot gap (walkable ground to nearest chest): max 35.8, p95 19.4, mean 11.1.
- Quadrants (non-centre): {'NW': 74, 'SW': 77, 'NE': 93, 'SE': 77}.

## To strip (MAP_SPEC 9.2)
- rail: 546
- redstone_wire: 322
- repeater: 94
- piston_head: 93
- sticky_piston: 73
- redstone_torch: 59
- furnace: 43
- beacon: 30
- trapped_chest: 24
- dispenser: 24
- piston: 23
- spawner: 12
- moving_piston: 9
- enchanting_table: 3
- powered_rail: 3
- detector_rail: 1
- end_portal_frame: 1

## Run log
```
chunks 1408 bounds (-4960, 272, -4305, 911) spawn (-4544, 63, 579)
chests 320 ender chests 0
to strip {'rail': 546, 'redstone_wire': 322, 'repeater': 94, 'piston_head': 93, 'sticky_piston': 73, 'redstone_torch': 59, 'furnace': 43, 'beacon': 30, 'trapped_chest': 24, 'dispenser': 24, 'piston': 23, 'spawner': 12, 'moving_piston': 9, 'enchanting_table': 3, 'powered_rail': 3, 'detector_rail': 1, 'end_portal_frame': 1}
y range for walking -1 254
centre (-4565, 588) densest chest cluster (10 chests within 8)
reachable columns 254875
walkable extent (trim 0%): x -4926..-4329 (598)  z 311..899 (589)
walkable extent (trim 1%): x -4906..-4347 (560)  z 339..881 (543)
walkable extent (trim 2%): x -4894..-4358 (537)  z 351..870 (520)
border half 208 (416 across), holds 63.6% of walkable columns
walkable share of the square 94%, water surface 9%
pad ring radius 16 rot 18: worst pad bump 3, height spread 3
coverage top-up: +210 chests (radius 26.0)
chest plan 333: {'centre': 12, 'normal': 291, 'good': 30}; kept 123, added 210, dropped 197
loot gap: max 35.8, p95 19.4, mean 11.1; quadrants {'NW': 74, 'SW': 77, 'NE': 93, 'SE': 77}
```
