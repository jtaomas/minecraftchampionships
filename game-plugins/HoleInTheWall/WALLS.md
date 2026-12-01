# Hole in the Wall: the wall set

Everything here comes from the MCC reference pack in
`game-plugins/research/mcc_archive/hole_in_the_wall/` (hitw-1 and hitw-2). No hole shape is made up.

## Where the shapes come from

- **Hole patterns:** the MCC Island wiki wall diagrams for Classic, Fishbowl and Highrise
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
