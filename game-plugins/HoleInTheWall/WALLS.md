# Hole in the Wall: the wall set

Everything here comes from the MCC reference pack in
`game-plugins/research/mcc_archive/hole_in_the_wall/` (hitw-1 and hitw-2). No hole shape is made up.

## Where the shapes come from

- **Hole patterns:** the MCC Island wiki wall diagrams for Classic, Fishbowl and Highrise (more sets: see "More sets" at the end)
  (`hitw-1/frames/<map>_wall_<E|M|D|X><n>.png`, sheets `*_wall_patterns_sheet.jpg`). Each diagram is
  1120 x 400 px = 14 x 5 blocks (80 px per slime block). They were read cell by cell into
  `src/main/java/com/mcm/games/hitw/WallPatterns.java`. MCC sorts them into four sets: **E**asy, **M**edium,
  **D**ifficult, e**X**treme; we keep MCC's own set for each wall.
- **Look:** event frames `020330_dehef_wall_closeup.jpg`, `020340_dehef_observer_walls_three_sides.jpg`,
  `011137_frozenpit_wall_slot_closeup.jpg`, `011616_frozenpit_arena_topdown_walls_round2.jpg`,
  `fs_021811_magiccouncil_wall-closeup-piston-heads.jpg`: lime **slime block** walls, 5 high, with grey
  **piston caps** on top. Ours are the same. A special wall type colours its caps (MCC uses a banner
  instead; the colour keeps the type readable here).
- **Ladders:** the dark-green ladder strips in the diagrams (Classic M1, D6, X2, X3, X4; Fishbowl M1, M2,
  M5, D1, D2, D3, X1, X3, X7; Highrise D2, X4, X6) are placed as real ladders in the hole, on the same side.
- **Wall types:** MCC wiki event list (11 types, `hitw-1/notes.md` section 3, `hitw-2/notes.md` section 2)
  and four MCC Island types (`hitw-2/notes.md`, icons `hitw-2/frames/wall_HITW-Wall_*.png`).

## How a diagram becomes our wall

- Bottom diagram row = floor level, top row = the piston-cap row (5 blocks high, as before).
- A lane can be passed **walking** (floor and the block above it open) or **jumping** (floor block solid,
  the two above open: jump into the slot as the wall arrives; ladders help you hang there).
- 9 diagrams have an empty bottom row and no lane a player could use with that reading (Classic D2, D3, D5,
  X6; Highrise M2, M5, D2, D3, X5). For those the empty bottom row is taken as below the floor (shifted one
  row down), which turns their raised holes into jump slots. Highrise X2 has no usable lane either way and is
  left out. Duplicates on the wiki (Fishbowl D5 = Classic X3, Fishbowl D6 = Classic M3) are kept once.
- **2026-12-01 (MCC pass):** the platform is MCC's 12-wide Classic deck and the walls are 14 lanes wide (the deck plus
  one lane each side, like MCC), so a diagram is laid **1:1** (mirrored half of the time = seen from the other side).
  Only the Classic set is used by default (`wall-sets`). Classic D7's only gaps are in the two edge lanes, outside the
  deck, so it is always re-rolled (never played) unless every other wall fails.
- Every wall is checked against the current (possibly shrunken) platform: if no lane on it can be passed,
  another wall of the same set is rolled (a 2-high doorway is cut only if 16 tries fail).
- Highrise's 1x1 peep holes are half-block details in the diagrams and are not reproduced (they cannot be
  passed anyway).
- Crouching does not help in MCC (full-block walls; a crouching player is 1.5 high), so there are no
  crouch-only holes: the low and raised slots are walk or jump.

Preview sheets (MCC diagram left, ours right, passable lanes marked): `previews/hitw_walls_0_easy.png`,
`previews/hitw_walls_1_medium.png`, `previews/hitw_walls_2_difficult.png`, `previews/hitw_walls_3_extreme.png`.
Known differences visible there: the Highrise diagrams use half-block steps, which are rounded to whole
blocks; 1x1 peep holes are dropped.

## Ramp over a round

MCC event ladder, one wall set at a time (config `schedule.steps`; see `PLAN_MCC_HITW.md` for which points are from
MCC footage and which are estimates):

| Round time | Difficulty | Wall set | Speed (ticks/block) | Chat |
|---|---|---|---|---|
| 0:00 | Very Easy | Easy | 6 | |
| 0:15 | Easy | Easy | 6 | |
| 0:30 | Normal | Medium | 6 | Wall difficulty increased! / Platform shrinking! / New Wall Type! |
| 0:45 | Moderate | Medium | 6 | |
| 1:00 | Challenging | Difficult | 5 | Wall difficulty increased! / Wall speed increased! / Platform shrinking! |
| 1:20 | Difficult | Difficult | 5 | |
| 1:40 | Very Difficult | Difficult | 4 | Wall speed increased! / New Wall Type! |
| 2:00 | Extreme | Extreme | 3 | Wall difficulty increased! / Wall speed increased! |
| 2:20 | | | | New Wall Type! |
| 2:30 | Crazy Extreme | Extreme | 2 | Wall speed increased! |
| 3:00 | round over | | | |

## Wall types (behaviours)

MCC event rule (wiki): Standard and Sike from the start of every round, a new type at 0:30, 1:40 and 2:20. Ours: the
same, picked at random per round from the types switched on in `wall-types` (Waltz and Sike are off by default, the
MCC Island types too). The new type's first wall comes straight after "Wall Type appearing:". Frozen, Sprint, Waltz
and Morph can ride on another type. All walls look the same (slime + pistons) unless `visuals.type-caps: true`.

| Type | Source | Behaviour | Default |
|---|---|---|---|
| Standard | MCC event | glides straight across | always |
| Sike | MCC event | stops just short of the platform, then either vanishes or waits until no other wall is on the platform and carries on across | **off** |
| Ender | MCC event | teleports to the opposite side on arrival and comes from there | on |
| Frozen | MCC event | stops 1-3 times anywhere on its way, then goes on | on |
| Morph | MCC event | swaps to a different wall of the same set just before the platform | on |
| Returning | MCC event | turns round at the far end and comes back | on |
| Sprint | MCC event | alternates strolling and sprinting | on |
| Sideswipe | MCC event | swings a quarter turn just before the platform and comes in from a neighbouring side | on |
| Trick | MCC event | rushes the platform, then breaks apart over the first rows | on |
| Waltz | MCC event | moves two blocks at a time (same average speed) | **off** |
| Warp | MCC event | warps forward to the platform edge | on |
| Rush | MCC Island | races in, then crawls over the platform | off |
| Sandwich | MCC Island | a pair from opposite sides that meet in the middle | off |
| Dance | MCC Island | over the platform: two steps forward, one step back, 2-3 times | off |
| Vengeful | MCC Island | a narrower (8-lane) wall that slides sideways to follow one player | off |

## The walls

### Easy (17 walls)

| Wall | Holes (rows top to bottom, `#` slime, `P` piston cap, `<`/`>` ladder) | Passable lanes | MCC reference frame |
|---|---|---|---|
| Classic E1 | `.P#.#P..P#.#P.` / `.##.##..##.##.` / `###.##..##.###` / `###.##..##.###` / `.##.##..##.##.` | 4 walk-through lanes | `hitw-1/frames/classic_wall_E1.png` |
| Classic E2 | `P###.P..P.###P` / `...#.##.#.#...` / `####.#..#.####` / `###..#..#..###` / `....##.###....` | 3 walk-through lanes, 3 jump-through lanes | `hitw-1/frames/classic_wall_E2.png` |
| Classic E3 | `P.......P....P` / `#.......#....#` / `###.#####...##` / `...##....####.` / `..............` | 8 walk-through lanes | `hitw-1/frames/classic_wall_E3.png` |
| Classic E4 | `P....P..P....P` / `#....####....#` / `#....#..#....#` / `######..######` / `#....#..#....#` | 2 walk-through lanes | `hitw-1/frames/classic_wall_E4.png` |
| Classic E5 | `P....P..P.###P` / `#....#..#.#...` / `####.#..#.####` / `#.#..#..#....#` / `#.#.##..##...#` | 7 walk-through lanes, 2 jump-through lanes | `hitw-1/frames/classic_wall_E5.png` |
| Fishbowl E1 | `#P##P#..#P##P#` / `#....#..#....#` / `#....####....#` / `#....####....#` / `######..######` | 8 jump-through lanes, **jump only** | `hitw-1/frames/fishbowl_wall_E1.png` |
| Fishbowl E2 | `#P#..#P#..P##P` / `#....#....#..#` / `###..###..####` / `..#..#....#..#` / `###..###..#..#` | 6 walk-through lanes | `hitw-1/frames/fishbowl_wall_E2.png` |
| Fishbowl E3 | `P..P.P..P.P..P` / `#..#.#..#.#..#` / `#..#.#..#.#..#` / `#..#.#..#.#..#` / `####.####.####` | 2 walk-through lanes, 6 jump-through lanes | `hitw-1/frames/fishbowl_wall_E3.png` |
| Fishbowl E4 | `#P#.##P#.P###P` / `#.#.#....#...#` / `###.#....#...#` / `.#..#....#...#` / `.#..####.#####` | 4 walk-through lanes, 6 jump-through lanes | `hitw-1/frames/fishbowl_wall_E4.png` |
| Fishbowl E5 | `#P#.P##P.#P#.P` / `#...#..#.#.#.#` / `#...#..#.#.#.#` / `#...#..#.#.#.#` / `###.####.#.#.#` | 4 walk-through lanes, 4 jump-through lanes | `hitw-1/frames/fishbowl_wall_E5.png` |
| Fishbowl E6 | `#P.#P.#P#.#P##` / `.#.##.#.#.#..#` / `.#.##.#.#.#..#` / `.#.##.#.#.#..#` / `.#.##.#.#.#..#` | 7 walk-through lanes | `hitw-1/frames/fishbowl_wall_E6.png` |
| Highrise E1 | `.P..P..P..P..P` / `.#..#..#..#..#` / `.#..#..#..#..#` / `.####..####..#` / `.#..####..####` | 1 walk-through lane, 4 jump-through lanes | `hitw-1/frames/highrise_wall_E1.png` |
| Highrise E2 | `.P..P.PP.P..P.` / `.####.##.####.` / `.####.##.####.` / `.####.##.####.` / `.####....####.` | 4 walk-through lanes | `hitw-1/frames/highrise_wall_E2.png` |
| Highrise E3 | `P......P.....P` / `#......#.....#` / `#......#.....#` / `####...#..####` / `.############.` | 5 jump-through lanes, **jump only** | `hitw-1/frames/highrise_wall_E3.png` |
| Highrise E4 | `....P...P...P.` / `...##..##..##.` / `..###.###.###.` / `.###.###.###..` / `.##..##..##...` | 5 walk-through lanes | `hitw-1/frames/highrise_wall_E4.png` |
| Highrise E5 | `P......P.....P` / `#......#.....#` / `###..#####..##` / `###..#####..##` / `..............` | 4 walk-through lanes | `hitw-1/frames/highrise_wall_E5.png` |
| Highrise E6 | `..............` / `#P..P###P#..P#` / `##..##..##..##` / `.####....####.` / `.####....####.` | 6 walk-through lanes | `hitw-1/frames/highrise_wall_E6.png` |

### Medium (14 walls)

| Wall | Holes (rows top to bottom, `#` slime, `P` piston cap, `<`/`>` ladder) | Passable lanes | MCC reference frame |
|---|---|---|---|
| Classic M1 | `P##..P..P..##P` / `..#..#..#..#..` / `..####..####..` / `..####..####..` / `###..#<>#..###` | 2 walk-through lanes, 4 jump-through lanes, ladders in the holes | `hitw-1/frames/classic_wall_M1.png` |
| Classic M2 | `.#P.#P.#P..P..` / `##..#..#.###.#` / `#..##.###.#..#` / `###.##.#.#####` / `.#...#.#......` | 3 walk-through lanes | `hitw-1/frames/classic_wall_M2.png` |
| Classic M3 | `P..#.P..P.P..P` / `##.#.#..#.#..#` / `.#.###..#.#.##` / `.########.##.#` / `##....##.#####` | 2 jump-through lanes, **jump only** | `hitw-1/frames/classic_wall_M3.png` = Fishbowl D6 |
| Fishbowl M1 | `#P..P..P..P.#P` / `.#..#..#..#.#.` / `.#<.#######.#.` / `.#<.#######.#.` / `.####..#..###.` | 2 walk-through lanes, 3 jump-through lanes, ladders in the holes | `hitw-1/frames/fishbowl_wall_M1.png` |
| Fishbowl M2 | `P..P..#P..P..P` / `#<.#<.##.>#.>#` / `#<.#<.##.>#.>#` / `#.....##.....#` / `##############` | 8 jump-through lanes, ladders in the holes, **jump only** | `hitw-1/frames/fishbowl_wall_M2.png` |
| Fishbowl M3 | `P##P#.P#.#P##P` / `#...#.##.#...#` / `#.#.#.##.#.#.#` / `#.#.#.####.#.#` / `#.###.##.###.#` | 3 walk-through lanes, 2 jump-through lanes | `hitw-1/frames/fishbowl_wall_M3.png` |
| Fishbowl M4 | `#P##P.P#.P##P#` / `.#..#.##.#..#.` / `.#..#.##.#..#.` / `.#..######..#.` / `####..##..####` | 6 jump-through lanes, **jump only** | `hitw-1/frames/fishbowl_wall_M4.png` |
| Fishbowl M5 | `.#P#.P##P.#P#.` / `.#...#..#.#...` / `.###.#..#.###.` / `...#.#..#...#.` / `.###.####.###<` | 4 walk-through lanes, 2 jump-through lanes, ladders in the holes | `hitw-1/frames/fishbowl_wall_M5.png` |
| Fishbowl M6 | `..P..P..P..P..` / `###.##..##.###` / `..#..####..#..` / `####.####.####` / `..#........#..` | 2 walk-through lanes | `hitw-1/frames/fishbowl_wall_M6.png` |
| Highrise M1 | `P..P......P..P` / `#..#......#..#` / `#..########..#` / `###.######.###` / `###.######.###` | 2 walk-through lanes | `hitw-1/frames/highrise_wall_M1.png` |
| Highrise M2 | `P......P.....P` / `#......#.....#` / `#......#.....#` / `###..#####..##` / `##############` | 4 jump-through lanes, **jump only** | `hitw-1/frames/highrise_wall_M2.png` (shifted: empty bottom row is below the floor) |
| Highrise M3 | `P.....P......P` / `#.....#......#` / `##############` / `...########...` / `..............` | 6 walk-through lanes | `hitw-1/frames/highrise_wall_M3.png` |
| Highrise M4 | `P.....P......P` / `#.....#......#` / `##############` / `#..########..#` / `..............` | 4 walk-through lanes | `hitw-1/frames/highrise_wall_M4.png` |
| Highrise M5 | `P....P..P....P` / `#....#..#....#` / `#....#..#....#` / `######..######` / `##############` | 2 jump-through lanes, **jump only** | `hitw-1/frames/highrise_wall_M5.png` (shifted: empty bottom row is below the floor) |

### Difficult (19 walls)

| Wall | Holes (rows top to bottom, `#` slime, `P` piston cap, `<`/`>` ladder) | Passable lanes | MCC reference frame |
|---|---|---|---|
| Classic D1 | `P###.P..P.###P` / `####.####.####` / `#....#..#....#` / `#....#..#....#` / `##############` | 10 jump-through lanes, **jump only** | `hitw-1/frames/classic_wall_D1.png` |
| Classic D2 | `..P....P#.P..P` / `..#....##.#..#` / `#.#...###.##.#` / `#.##########.#` / `##############` | 2 jump-through lanes, **jump only** | `hitw-1/frames/classic_wall_D2.png` (shifted: empty bottom row is below the floor) |
| Classic D3 | `P...#P..P#...P` / `#...##..##...#` / `###..#..#..###` / `..####..####..` / `##############` | 2 jump-through lanes, **jump only** | `hitw-1/frames/classic_wall_D3.png` (shifted: empty bottom row is below the floor) |
| Classic D4 | `P....P..P....P` / `#....#..#....#` / `####.#..#.####` / `#....#..#....#` / `##############` | 4 jump-through lanes, **jump only** | `hitw-1/frames/classic_wall_D4.png` |
| Classic D5 | `P...#P..P#...P` / `#...##..##...#` / `###..#..#..###` / `..#######..#..` / `##############` | 2 jump-through lanes, **jump only** | `hitw-1/frames/classic_wall_D5.png` (shifted: empty bottom row is below the floor) |
| Classic D6 | `P....P..P....P` / `#....#..#....#` / `#<>########<>#` / `#....#..#....#` / `##############` | 4 jump-through lanes, ladders in the holes, **jump only** | `hitw-1/frames/classic_wall_D6.png` |
| Classic D7 | `P#...P..P...#P` / `.#...#..#...#.` / `.############.` / `.#...#..#...#.` / `##############` | 2 jump-through lanes, **jump only** | `hitw-1/frames/classic_wall_D7.png` |
| Fishbowl D1 | `#P.P..#P.#P..P` / `#<>#...#..#<>#` / `#<>########<>#` / `#<>########<>#` / `#..#...#..####` | 2 walk-through lanes, 2 jump-through lanes, ladders in the holes | `hitw-1/frames/fishbowl_wall_D1.png` |
| Fishbowl D2 | `P..P...P..P##P` / `#<>#...#<>#..#` / `#<>###.#<>#..#` / `#<>#.###<>####` / `#<>#...#<>####` | 5 walk-through lanes, ladders in the holes | `hitw-1/frames/fishbowl_wall_D2.png` |
| Fishbowl D3 | `P##P..#P..P##P` / `#<>#..##..#<>#` / `#<>########<>#` / `#<>########<>#` / `####......#..#` | 2 walk-through lanes, 2 jump-through lanes, ladders in the holes | `hitw-1/frames/fishbowl_wall_D3.png` |
| Fishbowl D4 | `#P#.P..P..P..P` / `#..##..#..#..#` / `#..##..####..#` / `##..#..#..#.##` / `#####..#######` | 2 walk-through lanes, 2 jump-through lanes | `hitw-1/frames/fishbowl_wall_D4.png` |
| Fishbowl D7 | `P##.P....P.##P` / `##.###..###.##` / `##.#.####.#.##` / `##.#.####.#.##` / `###........###` | 2 walk-through lanes, 2 jump-through lanes | `hitw-1/frames/fishbowl_wall_D7.png` |
| Highrise D1 | `..P..P..P..P..` / `..#..#..#..#..` / `###..#..#..###` / `######..######` / `..#..####..#..` | 2 jump-through lanes, **jump only** | `hitw-1/frames/highrise_wall_D1.png` |
| Highrise D2 | `P..P..P...P..P` / `#..#..#...#..#` / `#<>#..#...#<>#` / `#<>########<>#` / `##############` | 4 jump-through lanes, ladders in the holes, **jump only** | `hitw-1/frames/highrise_wall_D2.png` (shifted: empty bottom row is below the floor) |
| Highrise D3 | `.P..P..P..P..P` / `.#..#..#..#..#` / `.#..#..#..#..#` / `.#..#..#..#..#` / `##############` | 9 jump-through lanes, **jump only** | `hitw-1/frames/highrise_wall_D3.png` (shifted: empty bottom row is below the floor) |
| Highrise D4 | `..............` / `P.P..P..P..P.P` / `#.##########.#` / `#.##########.#` / `#.##########.#` | 2 walk-through lanes | `hitw-1/frames/highrise_wall_D4.png` |
| Highrise D5 | `P##P##P##P##P#` / `#..#..#..#..#.` / `#.##..#..#..#.` / `#..#..#..##.#.` / `#..#..#..#..#.` | 8 walk-through lanes | `hitw-1/frames/highrise_wall_D5.png` |
| Highrise D6 | `..............` / `P.#P..P.#P#.#P` / `#.#####.###.##` / `#.#####.###.#.` / `#.##.##.###.#.` | 4 walk-through lanes | `hitw-1/frames/highrise_wall_D6.png` |
| Highrise D7 | `....P..P..P..P` / `....#..#..#..#` / `....##########` / `....##########` / `....##########` | 4 walk-through lanes | `hitw-1/frames/highrise_wall_D7.png` |

### Extreme (20 walls)

| Wall | Holes (rows top to bottom, `#` slime, `P` piston cap, `<`/`>` ladder) | Passable lanes | MCC reference frame |
|---|---|---|---|
| Classic X1 | `P....P..P....P` / `#.##########.#` / `#.#..#..#..#.#` / `#.#..#..#..#.#` / `##############` | 8 jump-through lanes, **jump only** | `hitw-1/frames/classic_wall_X1.png` |
| Classic X2 | `P##..P..P..##P` / `..#..#..#..#..` / `..##########..` / `.>#..#..#..#<.` / `.############.` | 2 walk-through lanes, 2 jump-through lanes, ladders in the holes | `hitw-1/frames/classic_wall_X2.png` |
| Classic X3 | `P<>P...P..P<>P` / `#<>#...#..#<>#` / `#<>########<>#` / `#<>########<>#` / `####......####` | 4 jump-through lanes, ladders in the holes, **jump only** | `hitw-1/frames/classic_wall_X3.png` = Fishbowl D5 |
| Classic X4 | `P....P..P....P` / `###<.####.>###` / `..#<.#..#.>#..` / `..#..#..#..#..` / `##############` | 10 jump-through lanes, ladders in the holes, **jump only** | `hitw-1/frames/classic_wall_X4.png` |
| Classic X5 | `P..P..P..P..P.` / `#..####..#..#.` / `####..########` / `####..########` / `#..####..#..#.` | 2 jump-through lanes, **jump only** | `hitw-1/frames/classic_wall_X5.png` |
| Classic X6 | `P.P#.P..P.#P.P` / `#.##.#..#.##.#` / `#.##.#..#.##.#` / `#....####....#` / `##############` | 4 jump-through lanes, **jump only** | `hitw-1/frames/classic_wall_X6.png` (shifted: empty bottom row is below the floor) |
| Classic X7 | `P..P...P..P..P` / `#..#...#..#..#` / `######.#######` / `######.#######` / `#..#......#..#` | 1 walk-through lane | `hitw-1/frames/classic_wall_X7.png` |
| Fishbowl X1 | `..P..P..P..P..` / `..##########..` / `###..#..#..###` / `###<>#<>#<>###` / `..##########..` | 6 jump-through lanes, ladders in the holes, **jump only** | `hitw-1/frames/fishbowl_wall_X1.png` |
| Fishbowl X2 | `..............` / `#P..P##P##P..P` / `##..#######..#` / `##..#######..#` / `##############` | 4 jump-through lanes, **jump only** | `hitw-1/frames/fishbowl_wall_X2.png` |
| Fishbowl X3 | `P....P..P....P` / `###<.#..#.>###` / `..#<.####.>#..` / `###..#..#..###` / `..##########..` | 4 jump-through lanes, ladders in the holes, **jump only** | `hitw-1/frames/fishbowl_wall_X3.png` |
| Fishbowl X4 | `..#P##P##P##P#` / `..############` / `..############` / `..############` / `..............` | 2 walk-through lanes | `hitw-1/frames/fishbowl_wall_X4.png` |
| Fishbowl X5 | `#P##P##P##P#..` / `############..` / `############..` / `############..` / `..............` | 2 walk-through lanes | `hitw-1/frames/fishbowl_wall_X5.png` |
| Fishbowl X6 | `..P..P..P..P..` / `..#.######.#..` / `####.#.##.####` / `..#.##..##.#..` / `##############` | 1 jump-through lane, **jump only** | `hitw-1/frames/fishbowl_wall_X6.png` |
| Fishbowl X7 | `P....P..P....P` / `#....#..#....#` / `###<>####<>###` / `#....#..#....#` / `##############` | 4 jump-through lanes, ladders in the holes, **jump only** | `hitw-1/frames/fishbowl_wall_X7.png` |
| Highrise X1 | `P..P..P...P..P` / `#..#..#...#..#` / `#.##########.#` / `#.##########.#` / `#..#..#...#..#` | 2 walk-through lanes | `hitw-1/frames/highrise_wall_X1.png` |
| Highrise X3 | `P.....P......P` / `#.....#......#` / `##############` / `..#########...` / `..............` | 5 walk-through lanes | `hitw-1/frames/highrise_wall_X3.png` |
| Highrise X4 | `..P..P..P..P..` / `.###>####<###.` / `.###>####<###.` / `.###>####<###.` / `..#..#..#..#..` | 4 walk-through lanes, ladders in the holes | `hitw-1/frames/highrise_wall_X4.png` |
| Highrise X5 | `...P..P..P..P.` / `...#..#..#..#.` / `...#..#..#..#.` / `...###########` / `##############` | 3 jump-through lanes, **jump only** | `hitw-1/frames/highrise_wall_X5.png` (shifted: empty bottom row is below the floor) |
| Highrise X6 | `P#<>P##P##P##P` / `##<>##########` / `##<>##########` / `##<>##########` / `..............` | 2 walk-through lanes, ladders in the holes | `hitw-1/frames/highrise_wall_X6.png` |
| Highrise X7 | `..P..P..P..P..` / `..#..#..#..#..` / `######..######` / `######..######` / `..#..#..#..#..` | 2 walk-through lanes | `hitw-1/frames/highrise_wall_X7.png` |

## More sets from the MCC Island wiki (added 2026-12-07)

Source: `https://mccisland.wiki/Hole_in_the_Wall` (the page lists 13 maps; Beach (Halloween), Medieval (Halloween) and
Beach (Winter) reuse the Beach / Medieval diagrams, Iced Palace reuses the Rink diagrams, so there are 9 distinct sets).
All 254 distinct diagram PNGs are saved in `research/walls/<Set>_<E|M|D|X><n>.png` (all 1120 x 400 px = 14 x 5 blocks, i.e. the
**same width and height as Classic**: lay 1:1 on our 14-lane wall, 12-wide deck plus one lane each side). The MCC Fandom wiki
(mcchampionship.fandom.com) refused every request (HTTP 402/403) and per `research/mcc_archive/hole_in_the_wall/hitw-1/notes.md`
the *event* maps (De Hef, Frozen Pit, ...) have no published wall diagrams, so MCC Island's are the only wall shapes that exist.

Counts on the wiki page (rows E / M / D / X), what we had, what is now in code:

| Set | Wiki walls (E/M/D/X) | Had before | Now in `WallPatterns` | Not added (see list below) |
|---|---|---|---|---|
| Classic | 22 (5/3/7/7) | 22 | 22 | 0 |
| Fishbowl | 22 own files (6/6/5/5); the page also borrows Classic X3, Classic M3 (already kept once) and Medieval X6/X7 (= our Fishbowl X5/X4) | 22 | 22 | 0 |
| Highrise | 25 (6/5/7/7) | 24 (X2 left out) | 25 (X2 now added, shifted) | 0 |
| Beach | 26 (6/6/7/7) | 0 | 26 | 0 |
| Medieval | 22 (5/3/7/7) | 0 | 19 (+2 duplicates of Fishbowl X5/X4 kept once) | 1 |
| Ice Palace | 22 (5/3/7/7) | 0 | 22 | 0 |
| Rink | 22 (5/3/7/7) | 0 | 20 | 2 |
| Labwallatory | 54 (16/12/14/12) | 0 | 50 (+1 duplicate of E3 kept once) | 3 |
| Dojo | 39 (11/10/9/9; community designs) | 0 | 32 | 7 |

`wall-sets` names are the set names below (case-insensitive; `Ice Palace` has a space). `setOf()` now takes everything before
the trailing wall id, so multi-word set names work.

How the new diagrams were read: a script (not by eye) samples every 80 x 80 px cell: slime pixels = solid, brown/grey-rimmed
slime = piston cap `P` (kept wherever it appears, caps are solid), dark-green rung strips on an otherwise empty cell = ladder
(`<` strip on the left half, `>` on the right half; same notation as above). The script was checked against the 70 diagrams
already in the table: it reproduces all full-block cells and all ladder sides. Conventions (same as the existing walls):
- A **half-height cell** (a slab) is rounded: top-half-only is open, bottom-half-only is solid, except on the floor row where a
  half slab is a walkable step and is open. Walls with such cells are marked "rounded n" below; they play like the diagram but
  1x1 windows and slab steps are not exact.
- A thin glass pane / bars drawn in a hole (also in Classic E4) is open; a dark overlay on a solid block is still solid.
- If no lane on the 12-wide deck can be passed as drawn, and the bottom row is empty or the row above it is a full row, the
  bottom row is taken as below the floor and the wall is shifted down one row (same convention as Classic D2/D3 above).
  Marked "shifted".
- Passable lanes below are counted on the 12 deck lanes (columns 2-13 of the 14), walking = floor cell and the one above open,
  jumping = floor solid, two above open.
- Any wall with a cell the script could not classify (an unfamiliar block texture) or that has no passable lane even shifted
  is **not** added; they are listed at the end with the source URL.
- Note: for Classic D3 / D5 and X6 the wiki images today show a non-empty bottom row (pillars) where the older reference frames
  used for the first 70 had an empty one; the existing rows were left as they are.

### Beach (new set)

| Wall | Holes (rows top to bottom) | Passable lanes | Source |
|---|---|---|---|
| Beach E1 | `P.#P.#P.#P.#P.` / `#..#..#..#..#.` / `##.##.##.##.##` / `.#..#..#..#..#` / `.##.##.##.##.#` | 4 walk-through, 4 jump-through | https://mccisland.wiki/images/d/d0/Beach_E1.png |
| Beach E2 | `.P..P..P..P..P` / `.#..#..#..#..#` / `.#..#..#..#..#` / `##..####..####` / `.####..####..#` | 4 jump-through, **jump only** | https://mccisland.wiki/images/c/c3/Beach_E2.png |
| Beach E3 | `P##.P##.P##.P#` / `#.#.#.#.#.#.#.` / `#.#.#.#.#.#.#.` / `#.#.#.#.#.#.#.` / `#.###.###.###.` | 3 walk-through, 3 jump-through | https://mccisland.wiki/images/f/fe/Beach_E3.png |
| Beach E4 | `P.......P.P...` / `##.....##.##..` / `.##...##...##.` / `..##.##.....##` / `...#.#.......#` | 7 walk-through | https://mccisland.wiki/images/2/28/Beach_E4.png |
| Beach E5 | `P##.P##.P##.P#` / `#...#...#...#.` / `#...#...#...#.` / `#...#...#...#.` / `#.###.###.###.` | 3 walk-through, 6 jump-through | https://mccisland.wiki/images/a/a5/Beach_E5.png |
| Beach E6 | `P.##P.##P.##P.` / `#.#.#.#.#.#.#.` / `#.#.#.#.#.#.#.` / `#.#.###.#.#.##` / `###.....###...` | 3 walk-through, 2 jump-through | https://mccisland.wiki/images/7/76/Beach_E6.png |
| Beach M1 | `P.P...P...P..P` / `#.##..##..##..` / `#..##..##..##.` / `##..##..##..##` / `.##..##..##..#` | 3 walk-through, 3 jump-through | https://mccisland.wiki/images/0/03/Beach_M1.png (rounded 6) |
| Beach M2 | `P.P...P...P..P` / `#.##..##..##..` / `#..##..##..##.` / `##..##..##..##` / `..............` | 6 walk-through | https://mccisland.wiki/images/c/c6/Beach_M2.png (rounded 6) |
| Beach M3 | `..P..P..P..P..` / `..#..#..#..#..` / `..####..####..` / `###..####..###` / `###..####..###` | 4 walk-through | https://mccisland.wiki/images/e/eb/Beach_M3.png (rounded 10) |
| Beach M4 | `P...P##P.....P` / `#...#..#.....#` / `##..#..#..####` / `.#..####..#..#` / `.####..####..#` | 2 walk-through, 4 jump-through | https://mccisland.wiki/images/7/7f/Beach_M4.png (rounded 6) |
| Beach M5 | `P##P...P#..P..` / `#..#...#...#..` / `####.###.####.` / `##.#.#.#.#..#.` / `...###.###..##` | 4 walk-through, 2 jump-through | https://mccisland.wiki/images/a/ab/Beach_M5.png |
| Beach M6 | `.##P...#P....P` / `...#....###.##` / `.#.###..#.#.#.` / `.###.####.####` / `..##....###...` | 1 walk-through, 1 jump-through | https://mccisland.wiki/images/1/1d/Beach_M6.png |
| Beach D1 | `###P..P.....P.` / `...#..#.....#.` / `...#..####..#.` / `...##########.` / `..............` | 2 walk-through | https://mccisland.wiki/images/9/9e/Beach_D1.png (rounded 6) |
| Beach D2 | `P.....P..P###.` / `#.....#..#....` / `#..####..#....` / `##########....` / `..............` | 3 walk-through | https://mccisland.wiki/images/6/67/Beach_D2.png (rounded 6) |
| Beach D3 | `P...P..P.....P` / `###.#..#.#####` / `....#..#......` / `############..` / `#..........#..` | 1 walk-through | https://mccisland.wiki/images/a/a1/Beach_D3.png (rounded 4) |
| Beach D4 | `#P##P..P##P..P` / `#...####..####` / `##..#..#..#..#` / `.####..####..#` / `##..####..####` | 4 jump-through, **jump only** | https://mccisland.wiki/images/a/a2/Beach_D4.png (rounded 8) |
| Beach D5 | `P...P..P.....P` / `#...#..#.....#` / `#.##########.#` / `#............#` / `##############` | 2 jump-through, **jump only** | https://mccisland.wiki/images/1/15/Beach_D5.png (shifted; rounded 4) |
| Beach D6 | `P#..P#..P#..P#` / `#..##..##..##.` / `#.##..##..##..` / `#..######..##.` / `#...##..##..##` | 3 walk-through, 1 jump-through | https://mccisland.wiki/images/2/24/Beach_D6.png (rounded 6) |
| Beach D7 | `..P##P..P##P..` / `#.#..#..#..#.#` / `#.#..#..#..#.#` / `###..####..###` / `..............` | 4 walk-through | https://mccisland.wiki/images/e/e2/Beach_D7.png (rounded 10) |
| Beach X1 | `#P..P#..#P..P#` / `.####....####.` / `##..##..##..##` / `#....#..#....#` / `##..##..##..##` | 6 walk-through | https://mccisland.wiki/images/d/da/Beach_X1.png (rounded 12) |
| Beach X2 | `#P..P#..#P..P#` / `.#..#....#..#.` / `##..##<>##..##` / `#....#<>#....#` / `##..##..##..##` | 6 walk-through, ladders in the holes | https://mccisland.wiki/images/5/5d/Beach_X2.png (rounded 8) |
| Beach X3 | `#P###P..P###P#` / `#....#..#....#` / `##..##..##.###` / `.####....#.###` / `##..######....` | 1 walk-through, 2 jump-through | https://mccisland.wiki/images/7/7d/Beach_X3.png (rounded 8) |
| Beach X4 | `..P..P..P..P..` / `#.#.######.##.` / `####.#..#.##..` / `..#..####..###` / `.#####..####.#` | 2 jump-through, **jump only** | https://mccisland.wiki/images/4/49/Beach_X4.png (rounded 2) |
| Beach X5 | `P..P...P...P..` / `#############.` / `##..##..##..##` / `.#...#...#...#` / `.##..##..##..#` | 6 walk-through, 3 jump-through | https://mccisland.wiki/images/1/1c/Beach_X5.png (rounded 13) |
| Beach X6 | `##P..P##P..P##` / `..####..####..` / `###..#..#..###` / `#....####....#` / `######..######` | 4 jump-through, **jump only** | https://mccisland.wiki/images/2/2e/Beach_X6.png (rounded 8) |
| Beach X7 | `##P..P##P..P##` / `.>#..#..#..#<.` / `.>####..####<.` / `.>#..####..#<.` / `..####..####..` | 2 walk-through, ladders in the holes | https://mccisland.wiki/images/a/af/Beach_X7.png (rounded 8) |

### Medieval (new set)

| Wall | Holes (rows top to bottom) | Passable lanes | Source |
|---|---|---|---|
| Medieval E1 | `..P...P....P..` / `..#...#....#..` / `..#...#....#..` / `.>#<.>#<..>#<.` / `.>#<.>#<..>#<.` | 9 walk-through, ladders in the holes | https://mccisland.wiki/images/3/3f/Medieval_E1.png |
| Medieval E2 | `#.P.#P#.P...P.` / `#.#.#.#.#...#.` / `###.#.#.#.#.#.` / `#.#.#.#.#.#.#.` / `#.#.###.#####.` | 3 walk-through, 3 jump-through | https://mccisland.wiki/images/e/ed/Medieval_E2.png |
| Medieval E3 | `...P##P##P##P#` / `...###########` / `...###########` / `...###########` / `####..........` | 2 jump-through, **jump only** | https://mccisland.wiki/images/4/49/Medieval_E3.png |
| Medieval E4 | `#P##P##P##P...` / `###########...` / `###########...` / `###########...` / `..........####` | 2 jump-through, **jump only** | https://mccisland.wiki/images/b/bd/Medieval_E4.png |
| Medieval E5 | `##P#.#P#.P#.P.` / `#..#.#.#.##.#.` / `#..#.#.#.##.#.` / `####.###.##.#.` / `..............` | 3 walk-through | https://mccisland.wiki/images/4/45/Medieval_E5.png |
| Medieval M1 | `#P#..P.P.P.#P.` / `.#.###.#.##.##` / `.#.#..##.#.#.#` / `.#.#.##.##.###` / `.##.##.####.#.` | 3 jump-through, **jump only** | https://mccisland.wiki/images/3/3a/Medieval_M1.png |
| Medieval M2 | `.P.P.P.P#.P#.P` / `.#.#.#.#.##.##` / `.#.##.##.#.##.` / `.##.##.#.##.##` / `..##.##.##.##.` | 1 jump-through, **jump only** | https://mccisland.wiki/images/f/fe/Medieval_M2.png |
| Medieval M3 | `P..P......P..P` / `#..#......#..#` / `#..#<>#P<>#..#` / `####<>##<>####` / `##############` | 4 jump-through, **jump only**, ladders in the holes | https://mccisland.wiki/images/2/22/Medieval_M3.png (shifted) |
| Medieval D1 | `#P##P.#P.P##P#` / `#####.##.#####` / `##..######..##` / `##..##..##..##` / `.############.` | 4 jump-through, **jump only** | https://mccisland.wiki/images/1/1e/Medieval_D1.png (shifted) |
| Medieval D2 | `P..P..P..P..P.` / `#..#..#..#..#.` / `#<##<>#<##<>#<` / `#<>#<.#<>##>#<` / `#<>#.>#<>#<>#<` | 7 walk-through, ladders in the holes | https://mccisland.wiki/images/8/89/Medieval_D2.png (rounded 5) |
| Medieval D4 | `..P..P..P..P..` / `..#..#..#..#..` / `>#####<>#####<` / `..####<>####..` / `>#####<>#####<` | 2 walk-through, ladders in the holes | https://mccisland.wiki/images/3/30/Medieval_D4.png |
| Medieval D5 | `##P#.P##P.#P##` / `..##########..` / `..##.####.##..` / `..##########..` / `..##......##..` | 2 walk-through | https://mccisland.wiki/images/7/72/Medieval_D5.png |
| Medieval D6 | `.P..P..P..P..P` / `.#..P..#..#..#` / `>#<>##>##>#<>#` / `>#<>#<>#<>#<.#` / `>#.>#<>#.>#.>#` | 8 walk-through, ladders in the holes | https://mccisland.wiki/images/4/4b/Medieval_D6.png (rounded 6) |
| Medieval D7 | `P..P..#P..P..P` / `##############` / `#..#..##..#..#` / `#..########..#` / `..............` | 4 walk-through | https://mccisland.wiki/images/d/d8/Medieval_D7.png (rounded 4) |
| Medieval X1 | `..P..P..P..P..` / `..####..####..` / `###..#########` / `###..####..###` / `..####..####..` | 2 jump-through, **jump only** | https://mccisland.wiki/images/3/38/Medieval_X1.png |
| Medieval X2 | `#P##P#.P##P##P` / `##############` / `######.#######` / `######.#######` / `.....###......` | 1 jump-through, **jump only** | https://mccisland.wiki/images/5/53/Medieval_X2.png |
| Medieval X3 | `..P..P..P..P..` / `..####..####..` / `###..####..###` / `###..####..###` / `..####..####..` | 4 jump-through, **jump only** | https://mccisland.wiki/images/5/56/Medieval_X3.png |
| Medieval X4 | `P##P##P.#P##P#` / `##############` / `#######.######` / `#######.######` / `......###.....` | 1 jump-through, **jump only** | https://mccisland.wiki/images/2/2a/Medieval_X4.png |
| Medieval X5 | `..P..P..P..P..` / `..####..####..` / `#########..###` / `###..####..###` / `..####..####..` | 2 jump-through, **jump only** | https://mccisland.wiki/images/9/92/Medieval_X5.png |

### Ice Palace (new set)

| Wall | Holes (rows top to bottom) | Passable lanes | Source |
|---|---|---|---|
| Ice Palace E1 | `P............P` / `#.....P#.....#` / `####..##..####` / `#.#..####..#.#` / `#.#..####..#.#` | 6 walk-through | https://mccisland.wiki/images/1/16/Ice_Palace_E1.png |
| Ice Palace E2 | `..P.#P#.P.P...` / `..#.#.#.#.#...` / `###.#.#.#.###.` / `..#.#.#.#.#...` / `..#.#.#.#.#...` | 7 walk-through | https://mccisland.wiki/images/6/6d/Ice_Palace_E2.png |
| Ice Palace E3 | `P.....#P.....P` / `#.....##.....#` / `#.....##.....#` / `#####.##.#####` / `.####.##.####.` | 2 walk-through | https://mccisland.wiki/images/5/5b/Ice_Palace_E3.png |
| Ice Palace E4 | `P.P.#P.#P.#P.P` / `#.#.##.##.##.#` / `#.#.##.##.##.#` / `#.#.##.##.##.#` / `#.#.##.##.##.#` | 5 walk-through | https://mccisland.wiki/images/5/52/Ice_Palace_E4.png |
| Ice Palace E5 | `..P..P...P..P.` / `..#..#...#..#.` / `..#..#...#..#.` / `###.###.###.#.` / `###.###.###.#.` | 3 walk-through | https://mccisland.wiki/images/6/60/Ice_Palace_E5.png |
| Ice Palace M1 | `.P.P.P.P..P..P` / `.#.#.#.##.##.#` / `.#.#.#.#.##.##` / `.#.##.##.#.##.` / `.##.##.#.##.##` | 1 walk-through, 1 jump-through | https://mccisland.wiki/images/a/a2/Ice_Palace_M1.png |
| Ice Palace M2 | `.P...P.P.P..P.` / `###..#.#.#.##.` / `.#.###.#.##.##` / `.#.#..##.#.#.#` / `.#.#.##.##.###` | 3 walk-through, 1 jump-through | https://mccisland.wiki/images/e/e4/Ice_Palace_M2.png |
| Ice Palace M3 | `P..P......P..P` / `#..#...P..#..#` / `#..#...#..#..#` / `####...#..####` / `##############` | 5 jump-through, **jump only** | https://mccisland.wiki/images/e/e6/Ice_Palace_M3.png |
| Ice Palace D1 | `P..P..P..P..P.` / `#..#..#..#..#.` / `#..#..#..#..#.` / `##.###########` / `##.###########` | 1 walk-through | https://mccisland.wiki/images/a/a7/Ice_Palace_D1.png |
| Ice Palace D2 | `P....P..P....P` / `#...##..##...#` / `###.######.###` / `#...######...#` / `##############` | 2 jump-through, **jump only** | https://mccisland.wiki/images/5/5d/Ice_Palace_D2.png |
| Ice Palace D3 | `.P..P..P.P..P.` / `##..#.##.#..##` / `###.######.###` / `###.##..##.###` / `.############.` | 2 jump-through, **jump only** | https://mccisland.wiki/images/7/7c/Ice_Palace_D3.png |
| Ice Palace D4 | `..P..P..P..P..` / `####.####.####` / `..##########..` / `..##.####.##..` / `..##########..` | 2 walk-through | https://mccisland.wiki/images/f/f0/Ice_Palace_D4.png |
| Ice Palace D5 | `P....P..P....P` / `#....#..#....#` / `#....#..#....#` / `#..########..#` / `#.##########.#` | 2 walk-through, 2 jump-through | https://mccisland.wiki/images/a/a6/Ice_Palace_D5.png |
| Ice Palace D6 | `..P..P..P..P..` / `..#..#..#..#..` / `..#..#..#..#..` / `######<>######` / `..####<>####..` | 2 walk-through, ladders in the holes | https://mccisland.wiki/images/c/ca/Ice_Palace_D6.png |
| Ice Palace D7 | `.P..P..P..P..P` / `.#..#..#..#..#` / `.#..#..#..#..#` / `###########.##` / `###########.##` | 1 walk-through | https://mccisland.wiki/images/d/dc/Ice_Palace_D7.png |
| Ice Palace X1 | `..P..P..P..P..` / `..####..####..` / `..#..#..#..#..` / `###..#########` / `##############` | 2 jump-through, **jump only** | https://mccisland.wiki/images/f/fa/Ice_Palace_X1.png |
| Ice Palace X2 | `.P..P..P..P..P` / `.#..#..#######` / `#########.#.##` / `#########.#.##` / `##############` | 2 jump-through, **jump only** | https://mccisland.wiki/images/c/ce/Ice_Palace_X2.png |
| Ice Palace X3 | `..P..P..P..P..` / `..####..####..` / `..#..#..#..#..` / `#########..###` / `##############` | 2 jump-through, **jump only** | https://mccisland.wiki/images/3/35/Ice_Palace_X3.png |
| Ice Palace X4 | `.P..P.....P..P` / `.#..###P######` / `#####.###.####` / `###.#.###.####` / `##############` | 2 jump-through, **jump only** | https://mccisland.wiki/images/b/bc/Ice_Palace_X4.png |
| Ice Palace X5 | `.P..P..P..P..P` / `.#..#..#..#..#` / `############.#` / `############.#` / `############.#` | 1 walk-through | https://mccisland.wiki/images/c/cc/Ice_Palace_X5.png |
| Ice Palace X6 | `P..P..P..P..P.` / `#..#..#..#..#.` / `#.############` / `#.############` / `#.############` | 1 walk-through | https://mccisland.wiki/images/7/77/Ice_Palace_X6.png |
| Ice Palace X7 | `P..P..P..P..P.` / `#######..#..#.` / `##.#.#########` / `##.#.#########` / `##############` | 2 jump-through, **jump only** | https://mccisland.wiki/images/a/a2/Ice_Palace_X7.png |

### Rink (new set)

| Wall | Holes (rows top to bottom) | Passable lanes | Source |
|---|---|---|---|
| Rink E2 | `P.P..P..P..P.P` / `#.#..#..#..#.#` / `#.##########.#` / `#.##########.#` / `#.#..#..#..#.#` | 2 walk-through | https://mccisland.wiki/images/3/37/Rink_E2.png |
| Rink E3 | `..P.P.P.P.P...` / `..#.#.#.#.#...` / `###.#.#.#.###.` / `..#.#.#.#.#...` / `..#.#.#.#.#...` | 7 walk-through | https://mccisland.wiki/images/2/2c/Rink_E3.png |
| Rink E4 | `.P....P..P..P.` / `###..#########` / `###..#########` / `###..#########` / `.#....#..#..#.` | 2 walk-through | https://mccisland.wiki/images/b/b7/Rink_E4.png |
| Rink E5 | `P.....#P.....P` / `#.....##.....#` / `#....####....#` / `#####.##.#####` / `.###..##..###.` | 2 walk-through | https://mccisland.wiki/images/1/1d/Rink_E5.png (rounded 2) |
| Rink M1 | `.P..P..P..P..P` / `.#<>#..#..#..#` / `##<>##########` / `##<>##########` / `.#..#..#..#..#` | 2 walk-through, ladders in the holes | https://mccisland.wiki/images/f/fa/Rink_M1.png |
| Rink M2 | `P..P..P..P..P.` / `#..#..#..#..#.` / `#..#<>#<>#..#.` / `####<>#<>#####` / `##############` | 4 jump-through, **jump only**, ladders in the holes | https://mccisland.wiki/images/3/38/Rink_M2.png (shifted) |
| Rink M3 | `.P..P..P..P..P` / `.#..#..#..#..#` / `.#..#..#..####` / `##..##########` / `##############` | 2 jump-through, **jump only** | https://mccisland.wiki/images/8/89/Rink_M3.png (shifted; rounded 4) |
| Rink D1 | `..P..P..P..P..` / `..#..#..#..#..` / `###..####..###` / `.##<>########.` / `.##..#..#..##.` | 2 walk-through, ladders in the holes | https://mccisland.wiki/images/f/ff/Rink_D1.png (rounded 8) |
| Rink D2 | `.P..P..P..P##P` / `.#..#..#..####` / `.##########..#` / `.#..#..#..#..#` / `##############` | 2 jump-through, **jump only** | https://mccisland.wiki/images/1/1f/Rink_D2.png (shifted; rounded 8) |
| Rink D3 | `.P..P..P..P#.P` / `.##########.##` / `.#..#..#..##.#` / `###########.##` / `##..#..#..#..#` | 1 walk-through | https://mccisland.wiki/images/b/b0/Rink_D3.png (rounded 6) |
| Rink D4 | `..P..P..P..P..` / `..#..#..#..#..` / `###..####..###` / `.#####<>#####.` / `.##..#..#..##.` | 2 walk-through, ladders in the holes | https://mccisland.wiki/images/a/a6/Rink_D4.png (rounded 8) |
| Rink D5 | `..P..P..P..P..` / `..##########..` / `..#..#<>#..#..` / `######<>######` / `..#..#..#..#..` | 2 walk-through, ladders in the holes | https://mccisland.wiki/images/7/78/Rink_D5.png |
| Rink D6 | `.P..P.P..P..P.` / `##..#.##.#..##` / `###.######.###` / `###.##..##.###` / `..#.#....#.#..` | 4 walk-through | https://mccisland.wiki/images/a/a0/Rink_D6.png |
| Rink D7 | `P....P..P....P` / `####<#..#<####` / `#....#<>#....#` / `#.##########.#` / `#....#..#....#` | 2 walk-through, ladders in the holes | https://mccisland.wiki/images/2/28/Rink_D7.png |
| Rink X1 | `.P..P..P..P..P` / `.#..#..#..#..#` / `#####.###.####` / `.#..#.###.####` / `##############` | 2 jump-through, **jump only** | https://mccisland.wiki/images/e/e6/Rink_X1.png (shifted; rounded 4) |
| Rink X2 | `P##P..P..P..P.` / `####..#..#..#.` / `##.###########` / `##.#..#..#..#.` / `##############` | 1 jump-through, **jump only** | https://mccisland.wiki/images/2/29/Rink_X2.png (shifted; rounded 3) |
| Rink X3 | `P..P..P..P..P.` / `#..#..#..#..#.` / `#..#..#..#..#.` / `#..#..#..#..##` / `##############` | 8 jump-through, **jump only** | https://mccisland.wiki/images/4/45/Rink_X3.png (shifted; rounded 10) |
| Rink X4 | `P..P..P..P..P.` / `#..#..#..#..#.` / `#..#..#..#<>#.` / `##########<>##` / `##############` | 2 jump-through, **jump only**, ladders in the holes | https://mccisland.wiki/images/b/b9/Rink_X4.png (shifted; rounded 2) |
| Rink X6 | `.P..P....P..P.` / `.#..#....#..#.` / `######<>######` / `######<>######` / `.#..#....#..#.` | 2 walk-through, ladders in the holes | https://mccisland.wiki/images/e/e8/Rink_X6.png |
| Rink X7 | `..P..P..P..P..` / `..####..#..#..` / `###..####..###` / `.#########<>#.` / `.##..#..#...#.` | 2 walk-through, ladders in the holes | https://mccisland.wiki/images/b/b7/Rink_X7.png (rounded 8) |

### Labwallatory (new set)

| Wall | Holes (rows top to bottom) | Passable lanes | Source |
|---|---|---|---|
| Labwallatory E1 | `.#P.#P..#P.P#.` / `.##.##..##.##.` / `.##.##..##.##.` / `.##.##..##.##.` / `.##.##..##.##.` | 4 walk-through | https://mccisland.wiki/images/b/bc/Labwallatory_E1.png |
| Labwallatory E2 | `...P......P...` / `...#......#...` / `...#......#...` / `..###....###..` / `.##.######.##.` | 6 jump-through, **jump only** | https://mccisland.wiki/images/a/ac/Labwallatory_E2.png |
| Labwallatory E3 | `P............P` / `#............#` / `#............#` / `#............#` / `##############` | 12 jump-through, **jump only** | https://mccisland.wiki/images/2/22/Labwallatory_E3.png |
| Labwallatory E4 | `..P..P..P..P..` / `..#..#..#..#..` / `###..#..#..###` / `#.#..#..#..#.#` / `###..####..###` | 4 walk-through, 2 jump-through | https://mccisland.wiki/images/5/51/Labwallatory_E4.png |
| Labwallatory E5 | `P............P` / `#............#` / `##############` / `..............` / `..............` | 12 walk-through | https://mccisland.wiki/images/5/52/Labwallatory_E5.png |
| Labwallatory E6 | `.....P..P.....` / `.....#..#.....` / `...P......P...` / `...#......#...` / `...########...` | 4 walk-through, 6 jump-through | https://mccisland.wiki/images/1/1c/Labwallatory_E6.png |
| Labwallatory E7 | `..............` / `.#P##P........` / `.#######P.....` / `.##########...` / `.############.` | 2 jump-through, **jump only** | https://mccisland.wiki/images/5/52/Labwallatory_E7.png |
| Labwallatory E8 | `..............` / `..............` / `.#P#.P.#P#.P..` / `..#..#..#..#..` / `..#.###.#.###.` | 4 walk-through, 4 jump-through | https://mccisland.wiki/images/d/d5/Labwallatory_E8.png |
| Labwallatory E9 | `P..P.P..P.P...` / `#..#.#..#.#...` / `#..#.#..#.#...` / `#.##.##.#.##..` / `#.##.##.#.##..` | 5 walk-through | https://mccisland.wiki/images/f/f2/Labwallatory_E9.png |
| Labwallatory E10 | `....P....P....` / `....#....#....` / `....######....` / `#####....#####` / `..............` | 4 walk-through | https://mccisland.wiki/images/5/59/Labwallatory_E10.png |
| Labwallatory E11 | `#P.#P.#P.#P.P#` / `##.##.##.##.##` / `##.##.##.##.##` / `##.##.##.##.##` / `##.##.##.##.##` | 4 walk-through | https://mccisland.wiki/images/3/37/Labwallatory_E11.png |
| Labwallatory E12 | `..............` / `.P####.P.P##.P` / `.#...#.#.#...#` / `.#.#...#.#...#` / `.#.#####.#.###` | 3 walk-through, 4 jump-through | https://mccisland.wiki/images/a/a2/Labwallatory_E12.png |
| Labwallatory E13 | `..............` / `P#..P#..P#....` / `.##..##..##...` / `..##..##..##..` / `...##..##..##.` | 3 walk-through, 3 jump-through | https://mccisland.wiki/images/0/03/Labwallatory_E13.png |
| Labwallatory E14 | `..P.....P...P#` / `..#.....#...#.` / `..###...###.#.` / `#.#.#.#.#.#.#.` / `###...###...#.` | 4 walk-through, 2 jump-through | https://mccisland.wiki/images/9/92/Labwallatory_E14.png |
| Labwallatory E16 | `..............` / `.......P.P....` / `.P.P.P.#.#.P.P` / `.#.#.#.#.#.#.#` / `.#.#.#.#.#.#.#` | 6 walk-through | https://mccisland.wiki/images/d/d3/Labwallatory_E16.png |
| Labwallatory M1 | `.........P###P` / `P##P##P###...#` / `##########...#` / `##########...#` / `##############` | 3 jump-through, **jump only** | https://mccisland.wiki/images/5/56/Labwallatory_M1.png |
| Labwallatory M2 | `P..P..P..P.P#.` / `##.##.##.##.##` / `.##.##.##.##.#` / `..##.##.##.##.` / `...#..##.##.##` | 2 walk-through | https://mccisland.wiki/images/a/a2/Labwallatory_M2.png (rounded 1) |
| Labwallatory M3 | `P..P...P.P..##` / `#.##..##.####.` / `##.###.#....#.` / `#.##.#.####.##` / `##.#..##..##..` | 1 walk-through, 2 jump-through | https://mccisland.wiki/images/e/e0/Labwallatory_M3.png |
| Labwallatory M4 | `.#P..P..P..P#.` / `.##..#..#..##.` / `.##..#..#..##.` / `.##..#..#..##.` / `.##..#..#..##.` | 6 walk-through | https://mccisland.wiki/images/a/a8/Labwallatory_M4.png (rounded 12) |
| Labwallatory M5 | `P..P..P..P..P.` / `#..#..#..#..#.` / `#..#..#..#..#.` / `#..#..#..#..#.` / `#..#..#..#..#.` | 8 walk-through | https://mccisland.wiki/images/1/13/Labwallatory_M5.png (rounded 8) |
| Labwallatory M6 | `.P#.P.P.P.P.#P` / `.#.##.#.#.##.#` / `.##.#.#.#.#.##` / `.#.##.#.#.##.#` / `.##.#.#.#.#.##` | 3 walk-through | https://mccisland.wiki/images/a/a8/Labwallatory_M6.png |
| Labwallatory M7 | `P##.P.##P##.P.` / `##..#..###..#.` / `#...#...#..##.` / `#..###..#..##.` / `#.#####.#.###.` | 3 walk-through, 3 jump-through | https://mccisland.wiki/images/6/61/Labwallatory_M7.png |
| Labwallatory M8 | `...P......P...` / `...###P####...` / `####..##..####` / `...########...` / `..............` | 4 walk-through | https://mccisland.wiki/images/0/0d/Labwallatory_M8.png (rounded 6) |
| Labwallatory M11 | `...P..#P..P...` / `..###.##.###..` / `..#.#.##.#.#..` / `..#.######.#..` / `..###....###..` | 2 walk-through, 2 jump-through | https://mccisland.wiki/images/6/60/Labwallatory_M11.png |
| Labwallatory D1 | `...P..P..P..P.` / `...#..#..#..#.` / `...###########` / `...###########` / `...###########` | 2 walk-through | https://mccisland.wiki/images/1/1d/Labwallatory_D1.png |
| Labwallatory D2 | `#P..P..P..P..P` / `##..#######..#` / `##..#..#..#..#` / `#####..#..####` / `..............` | 4 walk-through | https://mccisland.wiki/images/a/a1/Labwallatory_D2.png (rounded 16) |
| Labwallatory D3 | `.......P......` / `.......#......` / `.......#......` / `..............` / `.......P......` | 11 walk-through | https://mccisland.wiki/images/c/ce/Labwallatory_D3.png |
| Labwallatory D4 | `P.#P.#P#.P.#P#` / `##.##.#.###.##` / `#.##.##..#.##.` / `##.##.##.##.##` / `#.##.##.##.###` | 1 jump-through, **jump only** | https://mccisland.wiki/images/c/cd/Labwallatory_D4.png |
| Labwallatory D5 | `P.P.#P#.P..#P#` / `#.#.#.#.#..#..` / `###.#.#.#..##.` / `#.#.#.#.#..#..` / `#.#.###.##.###` | 4 walk-through, 2 jump-through | https://mccisland.wiki/images/9/9c/Labwallatory_D5.png |
| Labwallatory D6 | `.P...P.P.P.P.P` / `.#...#.#.#.#.#` / `.#.#.#.###.###` / `.#.#.#.#.#..#.` / `.#####.#.#..#.` | 4 walk-through, 2 jump-through | https://mccisland.wiki/images/0/06/Labwallatory_D6.png |
| Labwallatory D7 | `P.....#P.....P` / `#......#.....#` / `##############` / `...#..#...#...` / `...#..##..#...` | 8 walk-through | https://mccisland.wiki/images/9/94/Labwallatory_D7.png (rounded 8) |
| Labwallatory D8 | `....P..P..P..P` / `....#..#..#..#` / `....#..#..#..#` / `....##########` / `##############` | 3 jump-through, **jump only** | https://mccisland.wiki/images/9/9a/Labwallatory_D8.png (shifted) |
| Labwallatory D9 | `P##.#P#.#P#.P.` / `#...#.#.#.#.#.` / `#...#.#.#.#.#.` / `#...#.#.#.#.#.` / `###.###.###.##` | 3 walk-through, 4 jump-through | https://mccisland.wiki/images/7/73/Labwallatory_D9.png |
| Labwallatory D10 | `P...P....P...P` / `#...#....#...#` / `#<..#<..>#..>#` / `#...#....#...#` / `##############` | 10 jump-through, **jump only**, ladders in the holes | https://mccisland.wiki/images/a/a9/Labwallatory_D10.png (shifted) |
| Labwallatory D11 | `P####.#P#.#P#.` / `#.#.P.#...#...` / `#.#.#.#...#...` / `#...#.#...#...` / `#...#.###.###.` | 5 walk-through, 4 jump-through | https://mccisland.wiki/images/e/e0/Labwallatory_D11.png |
| Labwallatory D12 | `#P..P..P..P..P` / `#####..#..####` / `##..#..#..#..#` / `##..#######..#` / `..............` | 4 walk-through | https://mccisland.wiki/images/4/4f/Labwallatory_D12.png (rounded 16) |
| Labwallatory D13 | `P....P..P....P` / `#....#..#....#` / `#....#<>#....#` / `#..<.#..#.<..#` / `##############` | 10 jump-through, **jump only**, ladders in the holes | https://mccisland.wiki/images/0/09/Labwallatory_D13.png (shifted) |
| Labwallatory D14 | `..P..P..P..P..` / `###..#..#..###` / `..##########..` / `..##########..` / `##############` | 2 jump-through, **jump only** | https://mccisland.wiki/images/3/3a/Labwallatory_D14.png |
| Labwallatory X1 | `.P..P.P..P..P.` / `##.##.##.##.##` / `.##.#.#.##.##.` / `##.##.##.##.##` / `.#..#.#..#..#.` | 4 walk-through | https://mccisland.wiki/images/b/b9/Labwallatory_X1.png (rounded 16) |
| Labwallatory X2 | `P..P..P..P..P.` / `#..#..#..#..#.` / `#..#..#..#..#.` / `########.#####` / `##############` | 1 jump-through, **jump only** | https://mccisland.wiki/images/0/06/Labwallatory_X2.png (shifted; rounded 1) |
| Labwallatory X3 | `P.P..P..P..P..` / `#.#..#..#..#..` / `#.############` / `#.############` / `#.##########..` | 1 walk-through | https://mccisland.wiki/images/f/fb/Labwallatory_X3.png |
| Labwallatory X4 | `P..P..P..P..P.` / `#..#..#..#..#.` / `##.####.######` / `##.##.#.###.##` / `#####.#####.##` | 2 walk-through, 2 jump-through | https://mccisland.wiki/images/c/c5/Labwallatory_X4.png (rounded 5) |
| Labwallatory X5 | `..P..P..P..P..` / `.##..#..#..##.` / `..#..####..#..` / `.#####..#####.` / `.....#<>#.....` | 2 walk-through, ladders in the holes | https://mccisland.wiki/images/9/9f/Labwallatory_X5.png (rounded 8) |
| Labwallatory X6 | `.>P..P..P..P..` / `.>#..#..#..#..` / `.>############` / `.>############` / `.>#..#..#..#..` | 1 walk-through, ladders in the holes | https://mccisland.wiki/images/2/2e/Labwallatory_X6.png |
| Labwallatory X7 | `P..P...P...P..` / `#..###.#...#..` / `####..########` / `####..########` / `...###........` | 2 jump-through, **jump only** | https://mccisland.wiki/images/f/fb/Labwallatory_X7.png |
| Labwallatory X8 | `.P..P....P..P.` / `.#..#....#..#.` / `.############.` / `.#<>######<>#.` / `##<>#....#<>##` | 4 walk-through, ladders in the holes | https://mccisland.wiki/images/2/28/Labwallatory_X8.png |
| Labwallatory X9 | `P..P..P..P..P.` / `#..#..#..#..#.` / `####.######.##` / `##.#.##.###.##` / `##.####.######` | 2 walk-through, 2 jump-through | https://mccisland.wiki/images/4/4e/Labwallatory_X9.png (rounded 5) |
| Labwallatory X10 | `.P...P..P...P.` / `##...#..#...##` / `######<>######` / `######<>######` / `##...#<>#...##` | 2 walk-through, ladders in the holes | https://mccisland.wiki/images/a/ae/Labwallatory_X10.png |
| Labwallatory X11 | `.P..P....P..P.` / `.#<>######<>#.` / `.#<>######<>#.` / `.####....####.` / `..............` | 4 walk-through, ladders in the holes | https://mccisland.wiki/images/4/4b/Labwallatory_X11.png |
| Labwallatory X12 | `.P..P..P..P..P` / `.#..#..#..#..#` / `.#..#..#..#..#` / `######.#.#####` / `##############` | 2 jump-through, **jump only** | https://mccisland.wiki/images/b/b1/Labwallatory_X12.png (shifted) |

### Dojo (new set)

| Wall | Holes (rows top to bottom) | Passable lanes | Source |
|---|---|---|---|
| Dojo E1 | `..P.P.#.#P#.P#` / `#.#.#.#.###.##` / `###.###.#.#.#.` / `..............` / `P############P` | 4 jump-through, **jump only** | https://mccisland.wiki/images/8/8b/Dojo_E1.png (rounded 1) |
| Dojo E2 | `P..........P..` / `#..........#..` / `###.P#.P.#.###` / `#.#.#..#.#.#.#` / `###.#..###.#.#` | 5 walk-through, 1 jump-through | https://mccisland.wiki/images/2/2b/Dojo_E2.png |
| Dojo E3 | `P..P.#P#.P..P.` / `#..#.#.#.#..#.` / `#..#.###.#..#.` / `####.#.#.#..#.` / `#..#.#.#.##.##` | 4 walk-through, 1 jump-through | https://mccisland.wiki/images/3/37/Dojo_E3.png (rounded 4) |
| Dojo E5 | `.P#..P..P#..P.` / `..#..#...#..#.` / `.##..#..##..#.` / `..............` / `.P...P..P...P.` | 8 walk-through | https://mccisland.wiki/images/2/27/Dojo_E5.png |
| Dojo E7 | `P####..P#P##.P` / `#......#.....#` / `#......#.....#` / `#.....##....##` / `##..####..####` | 4 walk-through, 5 jump-through | https://mccisland.wiki/images/4/40/Dojo_E7.png (rounded 8) |
| Dojo E8 | `P#..#P#..P.#P#` / `#.P.#.#..#.#.#` / `#.#.#.#..#.#.#` / `#.#.#.#..#.#.#` / `##..###.##.###` | 3 walk-through, 4 jump-through | https://mccisland.wiki/images/0/00/Dojo_E8.png |
| Dojo E9 | `P.P.....P....P` / `#...>..>.>...#` / `#..P##P###P..#` / `#...#.#..#...#` / `##..#.#..#..##` | 7 walk-through, 2 jump-through, ladders in the holes | https://mccisland.wiki/images/c/c8/Dojo_E9.png (rounded 9) |
| Dojo E10 | `#P#P##P##P##P.` / `########.####.` / `#..##.#..##.#.` / `......#...#...` / `..............` | 10 walk-through | https://mccisland.wiki/images/c/c7/Dojo_E10.png (rounded 5) |
| Dojo E11 | `...#......#P#.` / `..#P###...>#<.` / `..#...#<..#.#.` / `..##.#P#..P##.` / `.############.` | 4 jump-through, **jump only**, ladders in the holes | https://mccisland.wiki/images/f/f4/Dojo_E11.png (rounded 12) |
| Dojo M1 | `P#...P##P...#P` / `.##.##..##.##.` / `..###....###..` / `.##.######.##.` / `##...####...##` | 2 walk-through | https://mccisland.wiki/images/c/c3/Dojo_M1.png (rounded 4) |
| Dojo M2 | `..#P#....#P#..` / `##...####...##` / `P#...#P##...#P` / `.#...#..#...#.` / `..P##....##P..` | 2 walk-through, 6 jump-through | https://mccisland.wiki/images/0/01/Dojo_M2.png (rounded 16) |
| Dojo M3 | `.P.P.#P.##.P.P` / `.#.#.##.##.#.#` / `.#.#..###..#.#` / `.#.##..#..##.#` / `.##.###.###.##` | 4 jump-through, **jump only** | https://mccisland.wiki/images/7/7a/Dojo_M3.png |
| Dojo M4 | `P###P##P##P##P` / `#.#.#..#.##.##` / `#...#..#.##.##` / `#.#.#..#..#..#` / `##############` | 6 jump-through, **jump only** | https://mccisland.wiki/images/f/f9/Dojo_M4.png (rounded 2) |
| Dojo M5 | `##P.####P.##P.` / `P.###...#.#.##` / `#......##....#` / `##.###.#...###` / `.###.#.#####..` | 1 walk-through, 3 jump-through | https://mccisland.wiki/images/f/f7/Dojo_M5.png |
| Dojo M6 | `.P.P##P.P#.P..` / `#.#.##.##.#.P.` / `###.##.#.###..` / `#.#.##.###.##.` / `P#.P#.P#.#P...` | 2 jump-through, **jump only** | https://mccisland.wiki/images/7/71/Dojo_M6.png |
| Dojo M7 | `....P.P#.P....` / `.P..######..P.` / `#####.<..#####` / `.#..##..##..#.` / `....######....` | 4 walk-through, 2 jump-through, ladders in the holes | https://mccisland.wiki/images/3/33/Dojo_M7.png (rounded 4) |
| Dojo M8 | `.P...P...P...P` / `.#...#####...#` / `.##..#...#..##` / `.#..##...##..#` / `.....#...#....` | 7 walk-through | https://mccisland.wiki/images/6/60/Dojo_M8.png (rounded 9) |
| Dojo M9 | `.#P##....##P#.` / `P.#..P##P..#.P` / `###..#..#..###` / `###..#..#..###` / `.####....####.` | 2 walk-through, 4 jump-through | https://mccisland.wiki/images/a/a5/Dojo_M9.png (rounded 8) |
| Dojo M10 | `..P..P#...#P..` / `.##.##..#.##..` / `.#......#.....` / `...#..###...#.` / `..#P#.#P#.##P.` | 3 walk-through, 4 jump-through | https://mccisland.wiki/images/b/bf/Dojo_M10.png |
| Dojo D1 | `..P........P..` / `..><##P###><..` / `.P.########.P.` / `.<>P.#..#.P<<.` / `..>####P###<..` | 4 walk-through, ladders in the holes | https://mccisland.wiki/images/6/60/Dojo_D1.png (rounded 4) |
| Dojo D3 | `.P###P..P###P.` / `.##..####..##.` / `.#.P.#..#.P.#.` / `.#..######..#.` / `.#####..#####.` | 2 jump-through, **jump only** | https://mccisland.wiki/images/c/c9/Dojo_D3.png |
| Dojo D4 | `.P...P..P...P.` / `.#...#..#...#.` / `##.P.#..#.P.##` / `##.###.##.####` / `##############` | 3 jump-through, **jump only** | https://mccisland.wiki/images/9/9b/Dojo_D4.png (shifted; rounded 9) |
| Dojo D5 | `.##P#P..P#P##.` / `#P.#.#..#.#.P#` / `.#.#.####.#.#.` / `.#####..#####.` / `##..........##` | 2 walk-through | https://mccisland.wiki/images/9/90/Dojo_D5.png (rounded 18) |
| Dojo D6 | `P..P#.P...P..P` / `#..#..#..##..#` / `#.##..#...#..#` / `##.#.##.#.###.` / `####..########` | 1 walk-through, 2 jump-through | https://mccisland.wiki/images/b/b5/Dojo_D6.png (rounded 8) |
| Dojo D8 | `P..P##P##P..P.` / `#..#..#..#..#.` / `#<.#.>#<.#.>#.` / `####..#..####.` / `#..#..<..#..#.` | 4 walk-through, ladders in the holes | https://mccisland.wiki/images/a/af/Dojo_D8.png (rounded 17) |
| Dojo D9 | `..P.P.P...P.P.` / `.##.#.##..#.#.` / `##.>#<.##.###.` / `#..###..#.>#<.` / `#..#.#..##.#..` | 6 walk-through, 1 jump-through, ladders in the holes | https://mccisland.wiki/images/6/64/Dojo_D9.png (rounded 7) |
| Dojo X1 | `....P.P#.P....` / `.P#..####..#P.` / `...P#.##.#P...` / `.P#..#..#..#P.` / `...P##<>##P...` | 2 walk-through, ladders in the holes | https://mccisland.wiki/images/a/a9/Dojo_X1.png (rounded 26) |
| Dojo X3 | `.#P##....##P#.` / `##....P#....##` / `.##...##...##.` / `..P########P..` / `..............` | 2 walk-through | https://mccisland.wiki/images/4/45/Dojo_X3.png (rounded 20) |
| Dojo X5 | `.#P.....#P....` / `.#####P.#####P` / `####..#####..#` / `#.###.##.###.#` / `P######P######` | 2 jump-through, **jump only** | https://mccisland.wiki/images/e/e7/Dojo_X5.png |
| Dojo X7 | `.####P##P####.` / `.P##..##..##P.` / `###........###` / `.######.#####.` / `...##P###P#...` | 1 jump-through, **jump only** | https://mccisland.wiki/images/e/ef/Dojo_X7.png (rounded 18) |
| Dojo X8 | `.#....##....#.` / `.###P####P###.` / `.#..........#.` / `.##.#.##.#.##.` / `.P##P##P#P##P.` | 4 jump-through, **jump only** | https://mccisland.wiki/images/3/3a/Dojo_X8.png (rounded 12) |
| Dojo X9 | `P.P..P##P..P.P` / `##############` / `#.#..#..#..#.#` / `#.####..####.#` / `#<#..#<>#..#<#` | 4 walk-through, ladders in the holes | https://mccisland.wiki/images/7/75/Dojo_X9.png (rounded 6) |

### Highrise (addition)

| Wall | Holes (rows top to bottom) | Passable lanes | Source |
|---|---|---|---|
| Highrise X2 | `P..P..P...P..P` / `#..#..#...#..#` / `#..#..#...#..#` / `#..########..#` / `##############` | 4 jump-through, **jump only** | https://mccisland.wiki/images/2/25/Highrise_X2.png (shifted; rounded 12) |

### Not added (unreadable or no usable lane): source URLs

| Wall | Reason | Source |
|---|---|---|
| Dojo D2 | contains a block/texture the reader could not classify (needs a human look) | https://mccisland.wiki/images/2/23/Dojo_D2.png |
| Dojo D7 | contains a block/texture the reader could not classify (needs a human look) | https://mccisland.wiki/images/2/2e/Dojo_D7.png |
| Dojo E4 | contains a block/texture the reader could not classify (needs a human look) | https://mccisland.wiki/images/6/6c/Dojo_E4.png |
| Dojo E6 | contains a block/texture the reader could not classify (needs a human look) | https://mccisland.wiki/images/4/4c/Dojo_E6.png |
| Dojo X2 | no lane can be passed even with the bottom row treated as below the floor | https://mccisland.wiki/images/9/90/Dojo_X2.png |
| Dojo X4 | contains a block/texture the reader could not classify (needs a human look) | https://mccisland.wiki/images/7/76/Dojo_X4.png |
| Dojo X6 | contains a block/texture the reader could not classify (needs a human look) | https://mccisland.wiki/images/1/1a/Dojo_X6.png |
| Labwallatory M10 | contains a block/texture the reader could not classify (needs a human look) | https://mccisland.wiki/images/e/e7/Labwallatory_M10.png |
| Labwallatory M12 | no lane can be passed even with the bottom row treated as below the floor | https://mccisland.wiki/images/f/fb/Labwallatory_M12.png |
| Labwallatory M9 | no lane can be passed even with the bottom row treated as below the floor | https://mccisland.wiki/images/c/c0/Labwallatory_M9.png |
| Medieval D3 | no lane can be passed even with the bottom row treated as below the floor | https://mccisland.wiki/images/f/f2/Medieval_D3.png |
| Rink E1 | no lane can be passed even with the bottom row treated as below the floor | https://mccisland.wiki/images/7/74/Rink_E1.png |
| Rink X5 | no lane can be passed even with the bottom row treated as below the floor | https://mccisland.wiki/images/a/ab/Rink_X5.png |
| Medieval X6 | duplicate of Fishbowl X5 (kept once) | https://mccisland.wiki/images/c/c5/Medieval_X6.png |
| Medieval X7 | duplicate of Fishbowl X4 (kept once) | https://mccisland.wiki/images/a/ab/Medieval_X7.png |
| Labwallatory E15 | duplicate of Labwallatory E3 (kept once) | https://mccisland.wiki/images/b/b9/Labwallatory_E15.png |
