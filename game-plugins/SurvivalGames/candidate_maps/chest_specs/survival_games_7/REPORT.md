# survival_games_7 survey (read-only, sgview_survival_games_7)

Made by `map_build/survey.py`. Coordinates are view-world coordinates. Files: chests.csv (plan), chests.json (all numbers),
existing_chests_dropped.csv, topdown_plain.png, topdown_chests.png.
Render key: red square = proposed start border, yellow square = Last Stand box (scaled), blue squares = pads,
gold = centre chests, purple = good, white = kept normal, green = added normal, red dots = dropped existing chests,
teal = ender chests.

## Size
- World: x -352..335, z -304..207 (688 x 512); spawn (14, 159, -60).
- Walkable from the centre: 90,363 columns. Extent x -295..171 (467), z -259..183 (443) (1 % trimmed).
- Proposed border: **496 x 496** centred (-52, -72) -> x -300..195, z -320..175; holds 97 % of the walkable columns.
- Walkable share of the square 36 %, water surface 1 %.

## Centre and pads
- Centre (-52, 67, -72): given.
- Pad ring: radius 22, rotation 0 deg; worst bump inside a pad 1, height spread between pads 0.

## Chests
- Existing: 224 chests, 0 ender chests.
- Plan: **199** = 0 centre + 18 good + 181 normal (57 kept, 142 added).
- Dropped existing: {'unreachable': 90, 'clumped': 77}.
- Loot gap (walkable ground to nearest chest): max 35.4, p95 20.1, mean 11.8.
- Quadrants (non-centre): {'NE': 72, 'NW': 34, 'SW': 27, 'SE': 66}.

## To strip (MAP_SPEC 9.2)
- anvil: 3262
- furnace: 1215
- daylight_detector: 887
- beacon: 742
- redstone_torch: 600
- rail: 195
- redstone_wire: 184
- piston: 173
- piston_head: 132
- hopper: 90
- dispenser: 47
- dropper: 45
- brewing_stand: 38
- trapped_chest: 38
- repeater: 25
- comparator: 21
- sticky_piston: 18
- end_portal_frame: 9
- chipped_anvil: 7
- damaged_anvil: 4
- activator_rail: 2
- enchanting_table: 1

## Run log
```
chunks 1371 bounds (-352, -304, 335, 207) spawn (14, 159, -60)
chests 224 ender chests 0
to strip {'anvil': 3262, 'furnace': 1215, 'daylight_detector': 887, 'beacon': 742, 'redstone_torch': 600, 'rail': 195, 'redstone_wire': 184, 'piston': 173, 'piston_head': 132, 'hopper': 90, 'dispenser': 47, 'dropper': 45, 'brewing_stand': 38, 'trapped_chest': 38, 'repeater': 25, 'comparator': 21, 'sticky_piston': 18, 'end_portal_frame': 9, 'chipped_anvil': 7, 'damaged_anvil': 4, 'activator_rail': 2, 'enchanting_table': 1}
y range for walking 19 164
centre (-52, -72) given
reachable columns 90363
walkable extent (trim 0%): x -330..188 (519)  z -281..194 (476)
walkable extent (trim 1%): x -295..171 (467)  z -259..183 (443)
walkable extent (trim 2%): x -276..165 (442)  z -248..176 (425)
border half 248 (496 across), holds 97.2% of walkable columns
walkable share of the square 36%, water surface 1%
pad ring radius 22 rot 0: worst pad bump 1, height spread 0
coverage top-up: +142 chests (radius 26.0)
chest plan 199: {'normal': 181, 'good': 18}; kept 57, added 142, dropped 167
loot gap: max 35.4, p95 20.1, mean 11.8; quadrants {'NE': 72, 'NW': 34, 'SW': 27, 'SE': 66}
```
