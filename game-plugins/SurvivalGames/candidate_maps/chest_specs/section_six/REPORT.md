# section_six survey (read-only, sgview_section_six)

Made by `map_build/survey.py`. Coordinates are view-world coordinates. Files: chests.csv (plan), chests.json (all numbers),
existing_chests_dropped.csv, topdown_plain.png, topdown_chests.png.
Render key: red square = proposed start border, yellow square = Last Stand box (scaled), blue squares = pads,
gold = centre chests, purple = good, white = kept normal, green = added normal, red dots = dropped existing chests,
teal = ender chests.

## Size
- World: x -432..479, z -464..463 (912 x 928); spawn (8, 66, 8).
- Walkable from the centre: 276,214 columns. Extent x -280..280 (561), z -280..280 (561) (1 % trimmed).
- Proposed border: **416 x 416** centred (0, 0) -> x -208..207, z -208..207; holds 61 % of the walkable columns.
- Walkable share of the square 97 %, water surface 8 %.

## Centre and pads
- Centre (0, 74, 0): densest chest cluster (8 chests within 8).
- Pad ring: radius 20, rotation 0 deg; worst bump inside a pad 0, height spread between pads 0.

## Chests
- Existing: 226 chests, 0 ender chests.
- Plan: **226** = 8 centre + 20 good + 198 normal (128 kept, 98 added).
- Dropped existing: {'outside border': 68, 'unreachable': 23, 'clumped': 7}.
- Loot gap (walkable ground to nearest chest): max 44.9, p95 20.2, mean 12.1.
- Quadrants (non-centre): {'NW': 51, 'SW': 54, 'NE': 52, 'SE': 61}.

## To strip (MAP_SPEC 9.2)
- dropper: 254
- redstone_wire: 218
- anvil: 166
- beacon: 136
- daylight_detector: 89
- piston_head: 67
- rail: 62
- piston: 60
- hopper: 59
- repeater: 56
- comparator: 56
- redstone_torch: 55
- tnt: 36
- furnace: 35
- dispenser: 33
- sticky_piston: 26
- powered_rail: 14
- trapped_chest: 9
- brewing_stand: 2
- chipped_anvil: 2
- detector_rail: 2
- enchanting_table: 1

## Run log
```
chunks 3306 bounds (-432, -464, 479, 463) spawn (8, 66, 8)
chests 226 ender chests 0
to strip {'dropper': 254, 'redstone_wire': 218, 'anvil': 166, 'beacon': 136, 'daylight_detector': 89, 'piston_head': 67, 'rail': 62, 'piston': 60, 'hopper': 59, 'repeater': 56, 'comparator': 56, 'redstone_torch': 55, 'tnt': 36, 'furnace': 35, 'dispenser': 33, 'sticky_piston': 26, 'powered_rail': 14, 'trapped_chest': 9, 'brewing_stand': 2, 'chipped_anvil': 2, 'detector_rail': 2, 'enchanting_table': 1}
y range for walking -1 160
centre (0, 0) densest chest cluster (8 chests within 8)
reachable columns 276214
walkable extent (trim 0%): x -299..299 (599)  z -299..299 (599)
walkable extent (trim 1%): x -280..280 (561)  z -280..280 (561)
walkable extent (trim 2%): x -269..268 (538)  z -268..268 (537)
border half 208 (416 across), holds 61.0% of walkable columns
walkable share of the square 97%, water surface 8%
pad ring radius 20 rot 0: worst pad bump 0, height spread 0
coverage top-up: +98 chests (radius 26.0)
chest plan 226: {'centre': 8, 'good': 20, 'normal': 198}; kept 128, added 98, dropped 98
loot gap: max 44.9, p95 20.2, mean 12.1; quadrants {'NW': 51, 'SW': 54, 'NE': 52, 'SE': 61}
```
