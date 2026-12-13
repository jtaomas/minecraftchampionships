# sg4_revamped survey (read-only, sgview_sg4_revamped)

Made by `map_build/survey.py`. Coordinates are view-world coordinates. Files: chests.csv (plan), chests.json (all numbers),
existing_chests_dropped.csv, topdown_plain.png, topdown_chests.png.
Render key: red square = proposed start border, yellow square = Last Stand box (scaled), blue squares = pads,
gold = centre chests, purple = good, white = kept normal, green = added normal, red dots = dropped existing chests,
teal = ender chests.

## Size
- World: x -288..287, z -304..303 (576 x 608); spawn (25, 36, 33).
- Walkable from the centre: 145,836 columns. Extent x -205..205 (411), z -208..202 (411) (1 % trimmed).
- Proposed border: **432 x 432** centred (2, -4) -> x -214..217, z -220..211; holds 99 % of the walkable columns.
- Walkable share of the square 78 %, water surface 3 %.

## Centre and pads
- Centre (2, 37, -4): given.
- Pad ring: radius 34, rotation 6 deg; worst bump inside a pad 8, height spread between pads 1.

## Chests
- Existing: 40 chests, 0 ender chests.
- Plan: **188** = 0 centre + 17 good + 171 normal (5 kept, 183 added).
- Dropped existing: {'unreachable': 28, 'clumped': 7}.
- Loot gap (walkable ground to nearest chest): max 40.0, p95 20.6, mean 12.2.
- Quadrants (non-centre): {'NW': 53, 'SW': 41, 'NE': 47, 'SE': 47}.

## To strip (MAP_SPEC 9.2)
- redstone_wire: 385
- rail: 170
- repeater: 126
- redstone_torch: 60
- anvil: 56
- dispenser: 33
- furnace: 28
- piston_head: 19
- piston: 18
- sticky_piston: 17
- daylight_detector: 13
- beacon: 8
- hopper: 4
- activator_rail: 4
- dropper: 2
- enchanting_table: 2
- detector_rail: 2
- comparator: 2
- powered_rail: 1

## Run log
```
chunks 1368 bounds (-288, -304, 287, 303) spawn (25, 36, 33)
chests 40 ender chests 0
to strip {'redstone_wire': 385, 'rail': 170, 'repeater': 126, 'redstone_torch': 60, 'anvil': 56, 'dispenser': 33, 'furnace': 28, 'piston_head': 19, 'piston': 18, 'sticky_piston': 17, 'daylight_detector': 13, 'beacon': 8, 'hopper': 4, 'activator_rail': 4, 'dropper': 2, 'enchanting_table': 2, 'detector_rail': 2, 'comparator': 2, 'powered_rail': 1}
y range for walking 25 106
centre (2, -4) given
reachable columns 145836
walkable extent (trim 0%): x -220..219 (440)  z -222..216 (439)
walkable extent (trim 1%): x -205..205 (411)  z -208..202 (411)
walkable extent (trim 2%): x -197..197 (395)  z -198..193 (392)
border half 216 (432 across), holds 99.5% of walkable columns
walkable share of the square 78%, water surface 3%
pad ring radius 34 rot 6: worst pad bump 8, height spread 1
coverage top-up: +183 chests (radius 26.0)
chest plan 188: {'normal': 171, 'good': 17}; kept 5, added 183, dropped 35
loot gap: max 40.0, p95 20.6, mean 12.2; quadrants {'NW': 53, 'SW': 41, 'NE': 47, 'SE': 47}
```
