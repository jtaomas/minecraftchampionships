# Wall ratings (difficulty 1-10)

Every wall pattern in `WallPatterns.java` (240, nine map sets), rated 2026-12-15. Machine-readable copy: `src/main/resources/wall_ratings.yml` (key = pattern name lower-cased, spaces to `_`).

## What a rating means

How hard it is to get through or survive that hole layout on the 12-wide Classic platform, seen from a player standing anywhere on it. Wall speed, wall type (Ender, Sike...), crowding and platform shrink are **not** included; the next agent adds those on top.

Inputs, measured on the 12 lanes over the platform (lateral -6..5; lanes 0 and 13 are outside the deck):

- **Walk lane**: floor cell and the one above it open (a 1.8-tall player walks through). **Jump lane**: floor cell solid, the two above open (jump into the slot; needs timing; a ladder in the slot helps). Crouching does not help (1.5 tall).
- **Scarcity** (weight 4): how few lanes can be passed at all (jump lanes count 0.55, 0.8 with a ladder), non-linear so the last few lanes matter most.
- **Run to the gap** (weight 3): average and worst distance from a lane to the nearest passable one (+1.5 blocks for a jump lane, +0.75 with a ladder).
- **Precision** (weight 2): width of the widest opening (1 wide = full penalty, 2 = 0.55, 3 = 0.3, 4+ = none).
- **Jump-only** (weight 1.5): no walk-through lane at all (full), or at most 2 walk lanes (0.35).
- Score is mapped to 1-10 with `round(1 + 0.86 * score)`; a wall with no passable lane is 10 (Classic D7 only, never played: it is re-rolled).

Anchors: 1-2 = nearly the whole wall is open (e.g. Labwallatory E5, D3, Dojo E10, Medieval E1); 5 = about a third of the lanes open in narrow gaps; 8-9 = two or three jump slots or one lone walk lane far from most players; 10 = a single 1-wide jump slot or nothing passable.

Note: the MCC tier (Easy/Medium/Difficult/Extreme) is MCC's own sorting of its diagrams; our rating follows the real layout, so some walls differ a lot from their tier (mostly because 9 diagrams with an empty bottom row are read as jump slots, see WALLS.md; Classic M3 and Medieval M2 are Medium walls that are really a single jump slot).

## Distribution (240 walls)

| Rating | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 |
|---|---|---|---|---|---|---|---|---|---|---|
| Walls | 3 | 6 | 21 | 38 | 29 | 36 | 45 | 18 | 38 | 6 |

| Tier | Walls | Min | Mean | Max |
|---|---|---|---|---|
| Easy | 61 | 1 | 4.6 | 9 |
| Medium | 48 | 3 | 6.0 | 10 |
| Difficult | 67 | 1 | 6.2 | 10 |
| Extreme | 64 | 3 | 7.3 | 10 |

The default `wall-sets: [Classic]` plays only the 22 Classic walls (ratings below, column In play = yes).

## Table

| id | Name | Mode / tier | In play | Rating | Reason |
|---|---|---|---|---|---|
| classic_e1 | Classic E1 | Easy | yes | **4** | 4/12 platform lanes walkable; 3 openings, widest 2 |
| classic_e2 | Classic E2 | Easy | yes | **4** | 3 walk + 3 jump lanes; 3 openings, widest 2; avg 1.0 blocks to a gap |
| classic_e3 | Classic E3 | Easy | yes | **3** | 6/12 platform lanes walkable; 2 openings, widest 4; avg 1.0 blocks to a gap |
| classic_e4 | Classic E4 | Easy | yes | **6** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 2.5-block run to the gap |
| classic_e5 | Classic E5 | Easy | yes | **2** | 7 walk + 2 jump lanes; 4 openings, widest 4 |
| fishbowl_e1 | Fishbowl E1 | Easy | no (set not in wall-sets) | **5** | only 8 jump slots (8 lanes wide in total), no walk-through; 2 openings, widest 4; avg 2.0 blocks to a gap; must jump with timing |
| fishbowl_e2 | Fishbowl E2 | Easy | no (set not in wall-sets) | **4** | 6/12 platform lanes walkable; 3 openings, widest 2 |
| fishbowl_e3 | Fishbowl E3 | Easy | no (set not in wall-sets) | **4** | 2 walk + 6 jump lanes; 5 openings, widest 2; avg 1.1 blocks to a gap |
| fishbowl_e4 | Fishbowl E4 | Easy | no (set not in wall-sets) | **3** | 3 walk + 6 jump lanes; 3 openings, widest 4 |
| fishbowl_e5 | Fishbowl E5 | Easy | no (set not in wall-sets) | **3** | 4 walk + 4 jump lanes; 5 openings, widest 3 |
| fishbowl_e6 | Fishbowl E6 | Easy | no (set not in wall-sets) | **3** | 6/12 platform lanes walkable; 5 openings, widest 2 |
| highrise_e1 | Highrise E1 | Easy | no (set not in wall-sets) | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 2.8-block run to the gap; must jump with timing |
| highrise_e2 | Highrise E2 | Easy | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 1.8 blocks to a gap; 1-wide gap needs precision |
| highrise_e3 | Highrise E3 | Easy | no (set not in wall-sets) | **6** | only 5 jump slots (5 lanes wide in total), no walk-through; 2 openings, widest 3; avg 2.6-block run to the gap; must jump with timing |
| highrise_e4 | Highrise E4 | Easy | no (set not in wall-sets) | **6** | 3/12 platform lanes walkable; 3 openings, widest 1; avg 1.2 blocks to a gap; 1-wide gap needs precision |
| highrise_e5 | Highrise E5 | Easy | no (set not in wall-sets) | **4** | 4/12 platform lanes walkable; 2 openings, widest 2; avg 1.1 blocks to a gap |
| highrise_e6 | Highrise E6 | Easy | no (set not in wall-sets) | **4** | 4/12 platform lanes walkable; 1 opening, widest 4; avg 1.7 blocks to a gap |
| classic_m1 | Classic M1 | Medium | yes | **5** | 2 walk + 2 jump lanes; 3 openings, widest 2; avg 1.7 blocks to a gap |
| classic_m2 | Classic M2 | Medium | yes | **6** | 3/12 platform lanes walkable; 3 openings, widest 1; avg 1.3 blocks to a gap; 1-wide gap needs precision |
| classic_m3 | Classic M3 | Medium | yes | **10** | only 1 jump slot (1 lane wide in total), no walk-through; 1 opening, widest 1; avg 5.0-block run to the gap; must jump with timing |
| fishbowl_m1 | Fishbowl M1 | Medium | no (set not in wall-sets) | **7** | only 3 jump slots (3 lanes wide in total), no walk-through; 2 openings, widest 2; avg 2.9-block run to the gap; must jump with timing (ladder helps) |
| fishbowl_m2 | Fishbowl M2 | Medium | no (set not in wall-sets) | **5** | only 8 jump slots (8 lanes wide in total), no walk-through; 4 openings, widest 2; avg 1.5 blocks to a gap; must jump with timing (ladder helps) |
| fishbowl_m3 | Fishbowl M3 | Medium | no (set not in wall-sets) | **5** | 3 walk + 2 jump lanes; 5 openings, widest 1; avg 1.2 blocks to a gap; 1-wide gap needs precision |
| fishbowl_m4 | Fishbowl M4 | Medium | no (set not in wall-sets) | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 2.7-block run to the gap; must jump with timing |
| fishbowl_m5 | Fishbowl M5 | Medium | no (set not in wall-sets) | **5** | 2 walk + 2 jump lanes; 3 openings, widest 2; avg 1.4 blocks to a gap |
| fishbowl_m6 | Fishbowl M6 | Medium | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 1.5 blocks to a gap; 1-wide gap needs precision |
| highrise_m1 | Highrise M1 | Medium | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 1.5 blocks to a gap; 1-wide gap needs precision |
| highrise_m2 | Highrise M2 | Medium | no (set not in wall-sets) | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 2.6-block run to the gap; must jump with timing |
| highrise_m3 | Highrise M3 | Medium | no (set not in wall-sets) | **5** | 4/12 platform lanes walkable; 2 openings, widest 2; avg 1.7 blocks to a gap |
| highrise_m4 | Highrise M4 | Medium | no (set not in wall-sets) | **5** | 4/12 platform lanes walkable; 2 openings, widest 2; avg 1.7 blocks to a gap |
| highrise_m5 | Highrise M5 | Medium | no (set not in wall-sets) | **8** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 4.0-block run to the gap; must jump with timing |
| classic_d1 | Classic D1 | Difficult | yes | **4** | only 10 jump slots (10 lanes wide in total), no walk-through; 3 openings, widest 4; avg 1.7 blocks to a gap; must jump with timing |
| classic_d2 | Classic D2 | Difficult | yes | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 2 openings, widest 1; avg 4.0-block run to the gap; must jump with timing |
| classic_d3 | Classic D3 | Difficult | yes | **8** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 4.0-block run to the gap; must jump with timing |
| classic_d4 | Classic D4 | Difficult | yes | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 3 openings, widest 2; avg 2.7-block run to the gap; must jump with timing |
| classic_d5 | Classic D5 | Difficult | yes | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 4.8-block run to the gap; must jump with timing |
| classic_d6 | Classic D6 | Difficult | yes | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 2.4 blocks to a gap; must jump with timing (ladder helps) |
| classic_d7 | Classic D7 | Difficult | yes | **10** | No lane over the platform can be passed (never played; re-rolled, a 2-high door is cut only as a last resort) |
| fishbowl_d1 | Fishbowl D1 | Difficult | no (set not in wall-sets) | **6** | 2 walk + 2 jump lanes; 2 openings, widest 2; avg 2.0 blocks to a gap |
| fishbowl_d2 | Fishbowl D2 | Difficult | no (set not in wall-sets) | **4** | 5/12 platform lanes walkable; 3 openings, widest 2 |
| fishbowl_d3 | Fishbowl D3 | Difficult | no (set not in wall-sets) | **6** | 2 walk + 2 jump lanes; 2 openings, widest 2; avg 2.0 blocks to a gap |
| fishbowl_d4 | Fishbowl D4 | Difficult | no (set not in wall-sets) | **5** | 2 walk + 2 jump lanes; 3 openings, widest 2; avg 1.6 blocks to a gap |
| fishbowl_d7 | Fishbowl D7 | Difficult | no (set not in wall-sets) | **6** | 2 walk + 2 jump lanes; 4 openings, widest 1; avg 1.3 blocks to a gap; 1-wide gap needs precision |
| highrise_d1 | Highrise D1 | Difficult | no (set not in wall-sets) | **8** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 4.0-block run to the gap; must jump with timing |
| highrise_d2 | Highrise D2 | Difficult | no (set not in wall-sets) | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 2.4 blocks to a gap; must jump with timing (ladder helps) |
| highrise_d3 | Highrise D3 | Difficult | no (set not in wall-sets) | **6** | only 8 jump slots (8 lanes wide in total), no walk-through; 4 openings, widest 2; avg 1.8 blocks to a gap; must jump with timing |
| highrise_d4 | Highrise D4 | Difficult | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 2.5-block run to the gap; 1-wide gap needs precision |
| highrise_d5 | Highrise D5 | Difficult | no (set not in wall-sets) | **3** | 7/12 platform lanes walkable; 4 openings, widest 2 |
| highrise_d6 | Highrise D6 | Difficult | no (set not in wall-sets) | **6** | 3/12 platform lanes walkable; 3 openings, widest 1; avg 1.2 blocks to a gap; 1-wide gap needs precision |
| highrise_d7 | Highrise D7 | Difficult | no (set not in wall-sets) | **6** | 3/12 platform lanes walkable; 1 opening, widest 3; avg 3.8-block run to the gap |
| classic_x1 | Classic X1 | Extreme | yes | **6** | only 8 jump slots (8 lanes wide in total), no walk-through; 5 openings, widest 2; avg 1.8 blocks to a gap; must jump with timing |
| classic_x2 | Classic X2 | Extreme | yes | **8** | only 2 jump slots (2 lanes wide in total), no walk-through; 2 openings, widest 1; avg 3.2-block run to the gap; must jump with timing (ladder helps) |
| classic_x3 | Classic X3 | Extreme | yes | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 2.4 blocks to a gap; must jump with timing (ladder helps) |
| classic_x4 | Classic X4 | Extreme | yes | **6** | only 8 jump slots (8 lanes wide in total), no walk-through; 5 openings, widest 2; avg 1.6 blocks to a gap; must jump with timing (ladder helps) |
| classic_x5 | Classic X5 | Extreme | yes | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 4.3-block run to the gap; must jump with timing |
| classic_x6 | Classic X6 | Extreme | yes | **8** | only 4 jump slots (4 lanes wide in total), no walk-through; 4 openings, widest 1; avg 2.3 blocks to a gap; must jump with timing |
| classic_x7 | Classic X7 | Extreme | yes | **8** | 1/12 platform lanes walkable; 1 opening, widest 1; avg 3.0-block run to the gap; 1-wide gap needs precision |
| fishbowl_x1 | Fishbowl X1 | Extreme | no (set not in wall-sets) | **6** | only 6 jump slots (6 lanes wide in total), no walk-through; 3 openings, widest 2; avg 1.4 blocks to a gap; must jump with timing (ladder helps) |
| fishbowl_x2 | Fishbowl X2 | Extreme | no (set not in wall-sets) | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 2.9-block run to the gap; must jump with timing |
| fishbowl_x3 | Fishbowl X3 | Extreme | no (set not in wall-sets) | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 2.1 blocks to a gap; must jump with timing (ladder helps) |
| fishbowl_x4 | Fishbowl X4 | Extreme | no (set not in wall-sets) | **9** | 1/12 platform lanes walkable; 1 opening, widest 1; avg 5.5-block run to the gap; 1-wide gap needs precision |
| fishbowl_x5 | Fishbowl X5 | Extreme | no (set not in wall-sets) | **9** | 1/12 platform lanes walkable; 1 opening, widest 1; avg 5.5-block run to the gap; 1-wide gap needs precision |
| fishbowl_x6 | Fishbowl X6 | Extreme | no (set not in wall-sets) | **9** | only 1 jump slot (1 lane wide in total), no walk-through; 1 opening, widest 1; avg 4.5-block run to the gap; must jump with timing |
| fishbowl_x7 | Fishbowl X7 | Extreme | no (set not in wall-sets) | **6** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 1.8 blocks to a gap; must jump with timing (ladder helps) |
| highrise_x1 | Highrise X1 | Extreme | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 2.5-block run to the gap; 1-wide gap needs precision |
| highrise_x3 | Highrise X3 | Extreme | no (set not in wall-sets) | **5** | 3/12 platform lanes walkable; 2 openings, widest 2; avg 2.1 blocks to a gap |
| highrise_x4 | Highrise X4 | Extreme | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 1.5 blocks to a gap; 1-wide gap needs precision |
| highrise_x5 | Highrise X5 | Extreme | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 6.1-block run to the gap; must jump with timing |
| highrise_x6 | Highrise X6 | Extreme | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 3.8-block run to the gap |
| highrise_x7 | Highrise X7 | Extreme | no (set not in wall-sets) | **6** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 2.5-block run to the gap |
| beach_e1 | Beach E1 | Easy | no (set not in wall-sets) | **4** | 4 walk + 4 jump lanes; 4 openings, widest 2 |
| beach_e2 | Beach E2 | Easy | no (set not in wall-sets) | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 2.6-block run to the gap; must jump with timing |
| beach_e3 | Beach E3 | Easy | no (set not in wall-sets) | **5** | 3 walk + 3 jump lanes; 6 openings, widest 1; avg 1.0 blocks to a gap; 1-wide gap needs precision |
| beach_e4 | Beach E4 | Easy | no (set not in wall-sets) | **2** | 7/12 platform lanes walkable; 3 openings, widest 5 |
| beach_e5 | Beach E5 | Easy | no (set not in wall-sets) | **3** | 3 walk + 6 jump lanes; 3 openings, widest 3; avg 1.0 blocks to a gap |
| beach_e6 | Beach E6 | Easy | no (set not in wall-sets) | **5** | 3 walk + 2 jump lanes; 5 openings, widest 1; 1-wide gap needs precision |
| beach_m1 | Beach M1 | Medium | no (set not in wall-sets) | **4** | 3 walk + 3 jump lanes; 3 openings, widest 2; avg 1.0 blocks to a gap |
| beach_m2 | Beach M2 | Medium | no (set not in wall-sets) | **3** | 6/12 platform lanes walkable; 3 openings, widest 2 |
| beach_m3 | Beach M3 | Medium | no (set not in wall-sets) | **4** | 4/12 platform lanes walkable; 2 openings, widest 2; avg 1.0 blocks to a gap |
| beach_m4 | Beach M4 | Medium | no (set not in wall-sets) | **5** | 2 walk + 4 jump lanes; 3 openings, widest 2; avg 1.8 blocks to a gap |
| beach_m5 | Beach M5 | Medium | no (set not in wall-sets) | **4** | 4 walk + 2 jump lanes; 5 openings, widest 2 |
| beach_m6 | Beach M6 | Medium | no (set not in wall-sets) | **7** | 1 walk + 1 jump lanes; 2 openings, widest 1; avg 2.2 blocks to a gap; 1-wide gap needs precision |
| beach_d1 | Beach D1 | Difficult | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 4.6-block run to the gap |
| beach_d2 | Beach D2 | Difficult | no (set not in wall-sets) | **6** | 3/12 platform lanes walkable; 1 opening, widest 3; avg 3.8-block run to the gap |
| beach_d3 | Beach D3 | Difficult | no (set not in wall-sets) | **9** | 1/12 platform lanes walkable; 1 opening, widest 1; avg 5.5-block run to the gap; 1-wide gap needs precision |
| beach_d4 | Beach D4 | Difficult | no (set not in wall-sets) | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 2.8-block run to the gap; must jump with timing |
| beach_d5 | Beach D5 | Difficult | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 2 openings, widest 1; avg 4.0-block run to the gap; must jump with timing |
| beach_d6 | Beach D6 | Difficult | no (set not in wall-sets) | **5** | 3 walk + 1 jump lanes; 2 openings, widest 2; avg 1.6 blocks to a gap |
| beach_d7 | Beach D7 | Difficult | no (set not in wall-sets) | **4** | 4/12 platform lanes walkable; 2 openings, widest 2; avg 1.0 blocks to a gap |
| beach_x1 | Beach X1 | Extreme | no (set not in wall-sets) | **3** | 6/12 platform lanes walkable; 3 openings, widest 2 |
| beach_x2 | Beach X2 | Extreme | no (set not in wall-sets) | **3** | 6/12 platform lanes walkable; 3 openings, widest 2 |
| beach_x3 | Beach X3 | Extreme | no (set not in wall-sets) | **6** | 1 walk + 2 jump lanes; 2 openings, widest 2; avg 2.6-block run to the gap |
| beach_x4 | Beach X4 | Extreme | no (set not in wall-sets) | **8** | only 2 jump slots (2 lanes wide in total), no walk-through; 2 openings, widest 1; avg 3.0-block run to the gap; must jump with timing |
| beach_x5 | Beach X5 | Extreme | no (set not in wall-sets) | **3** | 6 walk + 3 jump lanes; 3 openings, widest 3 |
| beach_x6 | Beach X6 | Extreme | no (set not in wall-sets) | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 2.5-block run to the gap; must jump with timing |
| beach_x7 | Beach X7 | Extreme | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 2.5-block run to the gap; 1-wide gap needs precision |
| medieval_e1 | Medieval E1 | Easy | no (set not in wall-sets) | **2** | 9/12 platform lanes walkable; 4 openings, widest 4 |
| medieval_e2 | Medieval E2 | Easy | no (set not in wall-sets) | **5** | 3 walk + 3 jump lanes; 6 openings, widest 1; avg 1.1 blocks to a gap; 1-wide gap needs precision |
| medieval_e3 | Medieval E3 | Easy | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 6.1-block run to the gap; must jump with timing |
| medieval_e4 | Medieval E4 | Easy | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 6.1-block run to the gap; must jump with timing |
| medieval_e5 | Medieval E5 | Easy | no (set not in wall-sets) | **6** | 3/12 platform lanes walkable; 3 openings, widest 1; avg 1.1 blocks to a gap; 1-wide gap needs precision |
| medieval_m1 | Medieval M1 | Medium | no (set not in wall-sets) | **8** | only 3 jump slots (3 lanes wide in total), no walk-through; 3 openings, widest 1; avg 2.7-block run to the gap; must jump with timing |
| medieval_m2 | Medieval M2 | Medium | no (set not in wall-sets) | **10** | only 1 jump slot (1 lane wide in total), no walk-through; 1 opening, widest 1; avg 4.7-block run to the gap; must jump with timing |
| medieval_m3 | Medieval M3 | Medium | no (set not in wall-sets) | **6** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 1.9 blocks to a gap; must jump with timing (ladder helps) |
| medieval_d1 | Medieval D1 | Difficult | no (set not in wall-sets) | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 2.7-block run to the gap; must jump with timing |
| medieval_d2 | Medieval D2 | Difficult | no (set not in wall-sets) | **3** | 7/12 platform lanes walkable; 4 openings, widest 2 |
| medieval_d4 | Medieval D4 | Difficult | no (set not in wall-sets) | **6** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 2.5-block run to the gap |
| medieval_d5 | Medieval D5 | Difficult | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 2.5-block run to the gap; 1-wide gap needs precision |
| medieval_d6 | Medieval D6 | Difficult | no (set not in wall-sets) | **3** | 8/12 platform lanes walkable; 4 openings, widest 2 |
| medieval_d7 | Medieval D7 | Difficult | no (set not in wall-sets) | **5** | 4/12 platform lanes walkable; 2 openings, widest 2; avg 1.7 blocks to a gap |
| medieval_x1 | Medieval X1 | Extreme | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 4.8-block run to the gap; must jump with timing |
| medieval_x2 | Medieval X2 | Extreme | no (set not in wall-sets) | **9** | only 1 jump slot (1 lane wide in total), no walk-through; 1 opening, widest 1; avg 4.5-block run to the gap; must jump with timing |
| medieval_x3 | Medieval X3 | Extreme | no (set not in wall-sets) | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 2.5-block run to the gap; must jump with timing |
| medieval_x4 | Medieval X4 | Extreme | no (set not in wall-sets) | **9** | only 1 jump slot (1 lane wide in total), no walk-through; 1 opening, widest 1; avg 4.5-block run to the gap; must jump with timing |
| medieval_x5 | Medieval X5 | Extreme | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 4.8-block run to the gap; must jump with timing |
| ice_palace_e1 | Ice Palace E1 | Easy | no (set not in wall-sets) | **4** | 6/12 platform lanes walkable; 4 openings, widest 2 |
| ice_palace_e2 | Ice Palace E2 | Easy | no (set not in wall-sets) | **3** | 7/12 platform lanes walkable; 6 openings, widest 2 |
| ice_palace_e3 | Ice Palace E3 | Easy | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 1.8 blocks to a gap; 1-wide gap needs precision |
| ice_palace_e4 | Ice Palace E4 | Easy | no (set not in wall-sets) | **5** | 5/12 platform lanes walkable; 5 openings, widest 1; 1-wide gap needs precision |
| ice_palace_e5 | Ice Palace E5 | Easy | no (set not in wall-sets) | **5** | 3/12 platform lanes walkable; 3 openings, widest 1; avg 1.0 blocks to a gap; 1-wide gap needs precision |
| ice_palace_m1 | Ice Palace M1 | Medium | no (set not in wall-sets) | **7** | 1 walk + 1 jump lanes; 2 openings, widest 1; avg 2.2 blocks to a gap; 1-wide gap needs precision |
| ice_palace_m2 | Ice Palace M2 | Medium | no (set not in wall-sets) | **5** | 3 walk + 1 jump lanes; 4 openings, widest 1; avg 1.1 blocks to a gap; 1-wide gap needs precision |
| ice_palace_m3 | Ice Palace M3 | Medium | no (set not in wall-sets) | **6** | only 5 jump slots (5 lanes wide in total), no walk-through; 2 openings, widest 3; avg 2.6-block run to the gap; must jump with timing |
| ice_palace_d1 | Ice Palace D1 | Difficult | no (set not in wall-sets) | **9** | 1/12 platform lanes walkable; 1 opening, widest 1; avg 4.7-block run to the gap; 1-wide gap needs precision |
| ice_palace_d2 | Ice Palace D2 | Difficult | no (set not in wall-sets) | **8** | only 2 jump slots (2 lanes wide in total), no walk-through; 2 openings, widest 1; avg 3.0-block run to the gap; must jump with timing |
| ice_palace_d3 | Ice Palace D3 | Difficult | no (set not in wall-sets) | **8** | only 2 jump slots (2 lanes wide in total), no walk-through; 2 openings, widest 1; avg 3.0-block run to the gap; must jump with timing |
| ice_palace_d4 | Ice Palace D4 | Difficult | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 2.5-block run to the gap; 1-wide gap needs precision |
| ice_palace_d5 | Ice Palace D5 | Difficult | no (set not in wall-sets) | **6** | 2 walk + 2 jump lanes; 2 openings, widest 2; avg 2.5-block run to the gap |
| ice_palace_d6 | Ice Palace D6 | Difficult | no (set not in wall-sets) | **6** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 2.5-block run to the gap |
| ice_palace_d7 | Ice Palace D7 | Difficult | no (set not in wall-sets) | **9** | 1/12 platform lanes walkable; 1 opening, widest 1; avg 4.7-block run to the gap; 1-wide gap needs precision |
| ice_palace_x1 | Ice Palace X1 | Extreme | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 4.8-block run to the gap; must jump with timing |
| ice_palace_x2 | Ice Palace X2 | Extreme | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 2 openings, widest 1; avg 4.7-block run to the gap; must jump with timing |
| ice_palace_x3 | Ice Palace X3 | Extreme | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 4.8-block run to the gap; must jump with timing |
| ice_palace_x4 | Ice Palace X4 | Extreme | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 2 openings, widest 1; avg 3.2-block run to the gap; must jump with timing |
| ice_palace_x5 | Ice Palace X5 | Extreme | no (set not in wall-sets) | **9** | 1/12 platform lanes walkable; 1 opening, widest 1; avg 5.5-block run to the gap; 1-wide gap needs precision |
| ice_palace_x6 | Ice Palace X6 | Extreme | no (set not in wall-sets) | **9** | 1/12 platform lanes walkable; 1 opening, widest 1; avg 5.5-block run to the gap; 1-wide gap needs precision |
| ice_palace_x7 | Ice Palace X7 | Extreme | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 2 openings, widest 1; avg 4.7-block run to the gap; must jump with timing |
| rink_e2 | Rink E2 | Easy | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 2.5-block run to the gap; 1-wide gap needs precision |
| rink_e3 | Rink E3 | Easy | no (set not in wall-sets) | **3** | 7/12 platform lanes walkable; 6 openings, widest 2 |
| rink_e4 | Rink E4 | Easy | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 3.2-block run to the gap |
| rink_e5 | Rink E5 | Easy | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 1.8 blocks to a gap; 1-wide gap needs precision |
| rink_m1 | Rink M1 | Medium | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 3.8-block run to the gap |
| rink_m2 | Rink M2 | Medium | no (set not in wall-sets) | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 2.2 blocks to a gap; must jump with timing (ladder helps) |
| rink_m3 | Rink M3 | Medium | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 5.3-block run to the gap; must jump with timing |
| rink_d1 | Rink D1 | Difficult | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 3.2-block run to the gap |
| rink_d2 | Rink D2 | Difficult | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 6.1-block run to the gap; must jump with timing |
| rink_d3 | Rink D3 | Difficult | no (set not in wall-sets) | **9** | 1/12 platform lanes walkable; 1 opening, widest 1; avg 4.7-block run to the gap; 1-wide gap needs precision |
| rink_d4 | Rink D4 | Difficult | no (set not in wall-sets) | **6** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 2.5-block run to the gap |
| rink_d5 | Rink D5 | Difficult | no (set not in wall-sets) | **6** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 2.5-block run to the gap |
| rink_d6 | Rink D6 | Difficult | no (set not in wall-sets) | **4** | 4/12 platform lanes walkable; 3 openings, widest 2 |
| rink_d7 | Rink D7 | Difficult | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 2.5-block run to the gap; 1-wide gap needs precision |
| rink_x1 | Rink X1 | Extreme | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 2 openings, widest 1; avg 3.2-block run to the gap; must jump with timing |
| rink_x2 | Rink X2 | Extreme | no (set not in wall-sets) | **10** | only 1 jump slot (1 lane wide in total), no walk-through; 1 opening, widest 1; avg 6.2-block run to the gap; must jump with timing |
| rink_x3 | Rink X3 | Extreme | no (set not in wall-sets) | **6** | only 8 jump slots (8 lanes wide in total), no walk-through; 4 openings, widest 2; avg 1.8 blocks to a gap; must jump with timing |
| rink_x4 | Rink X4 | Extreme | no (set not in wall-sets) | **8** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 4.6-block run to the gap; must jump with timing (ladder helps) |
| rink_x6 | Rink X6 | Extreme | no (set not in wall-sets) | **6** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 2.5-block run to the gap |
| rink_x7 | Rink X7 | Extreme | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 3.8-block run to the gap |
| labwallatory_e1 | Labwallatory E1 | Easy | no (set not in wall-sets) | **4** | 4/12 platform lanes walkable; 3 openings, widest 2 |
| labwallatory_e2 | Labwallatory E2 | Easy | no (set not in wall-sets) | **5** | only 6 jump slots (6 lanes wide in total), no walk-through; 3 openings, widest 4; avg 2.2 blocks to a gap; must jump with timing |
| labwallatory_e3 | Labwallatory E3 | Easy | no (set not in wall-sets) | **4** | only 12 jump slots (12 lanes wide in total), no walk-through; 1 opening, widest 12; avg 1.5 blocks to a gap; must jump with timing |
| labwallatory_e4 | Labwallatory E4 | Easy | no (set not in wall-sets) | **4** | 4 walk + 2 jump lanes; 3 openings, widest 2 |
| labwallatory_e5 | Labwallatory E5 | Easy | no (set not in wall-sets) | **1** | 12/12 platform lanes walkable; 1 opening, widest 12 |
| labwallatory_e6 | Labwallatory E6 | Easy | no (set not in wall-sets) | **2** | 4 walk + 6 jump lanes; 3 openings, widest 6 |
| labwallatory_e7 | Labwallatory E7 | Easy | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 6.1-block run to the gap; must jump with timing |
| labwallatory_e8 | Labwallatory E8 | Easy | no (set not in wall-sets) | **4** | 4 walk + 4 jump lanes; 5 openings, widest 2 |
| labwallatory_e9 | Labwallatory E9 | Easy | no (set not in wall-sets) | **5** | 5/12 platform lanes walkable; 5 openings, widest 1; 1-wide gap needs precision |
| labwallatory_e10 | Labwallatory E10 | Easy | no (set not in wall-sets) | **4** | 4/12 platform lanes walkable; 1 opening, widest 4; avg 1.7 blocks to a gap |
| labwallatory_e11 | Labwallatory E11 | Easy | no (set not in wall-sets) | **5** | 4/12 platform lanes walkable; 4 openings, widest 1; 1-wide gap needs precision |
| labwallatory_e12 | Labwallatory E12 | Easy | no (set not in wall-sets) | **4** | 3 walk + 4 jump lanes; 5 openings, widest 3; avg 1.0 blocks to a gap |
| labwallatory_e13 | Labwallatory E13 | Easy | no (set not in wall-sets) | **4** | 3 walk + 3 jump lanes; 4 openings, widest 2; avg 1.0 blocks to a gap |
| labwallatory_e14 | Labwallatory E14 | Easy | no (set not in wall-sets) | **5** | 4 walk + 2 jump lanes; 6 openings, widest 1; 1-wide gap needs precision |
| labwallatory_e16 | Labwallatory E16 | Easy | no (set not in wall-sets) | **4** | 6/12 platform lanes walkable; 6 openings, widest 1; 1-wide gap needs precision |
| labwallatory_m1 | Labwallatory M1 | Medium | no (set not in wall-sets) | **8** | only 3 jump slots (3 lanes wide in total), no walk-through; 1 opening, widest 3; avg 5.2-block run to the gap; must jump with timing |
| labwallatory_m2 | Labwallatory M2 | Medium | no (set not in wall-sets) | **8** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 3.2-block run to the gap; 1-wide gap needs precision |
| labwallatory_m3 | Labwallatory M3 | Medium | no (set not in wall-sets) | **7** | 1 walk + 2 jump lanes; 3 openings, widest 1; avg 2.0 blocks to a gap; 1-wide gap needs precision |
| labwallatory_m4 | Labwallatory M4 | Medium | no (set not in wall-sets) | **4** | 6/12 platform lanes walkable; 3 openings, widest 2 |
| labwallatory_m5 | Labwallatory M5 | Medium | no (set not in wall-sets) | **3** | 8/12 platform lanes walkable; 4 openings, widest 2 |
| labwallatory_m6 | Labwallatory M6 | Medium | no (set not in wall-sets) | **6** | 3/12 platform lanes walkable; 3 openings, widest 1; avg 1.5 blocks to a gap; 1-wide gap needs precision |
| labwallatory_m7 | Labwallatory M7 | Medium | no (set not in wall-sets) | **4** | 3 walk + 3 jump lanes; 3 openings, widest 2; avg 1.3 blocks to a gap |
| labwallatory_m8 | Labwallatory M8 | Medium | no (set not in wall-sets) | **5** | 4/12 platform lanes walkable; 2 openings, widest 2; avg 1.7 blocks to a gap |
| labwallatory_m11 | Labwallatory M11 | Medium | no (set not in wall-sets) | **7** | 2 walk + 2 jump lanes; 4 openings, widest 1; avg 2.2 blocks to a gap; 1-wide gap needs precision |
| labwallatory_d1 | Labwallatory D1 | Difficult | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 4.6-block run to the gap |
| labwallatory_d2 | Labwallatory D2 | Difficult | no (set not in wall-sets) | **5** | 4/12 platform lanes walkable; 2 openings, widest 2; avg 1.4 blocks to a gap |
| labwallatory_d3 | Labwallatory D3 | Difficult | no (set not in wall-sets) | **1** | 11/12 platform lanes walkable; 2 openings, widest 6 |
| labwallatory_d4 | Labwallatory D4 | Difficult | no (set not in wall-sets) | **10** | only 1 jump slot (1 lane wide in total), no walk-through; 1 opening, widest 1; avg 4.7-block run to the gap; must jump with timing |
| labwallatory_d5 | Labwallatory D5 | Difficult | no (set not in wall-sets) | **4** | 4 walk + 2 jump lanes; 5 openings, widest 2 |
| labwallatory_d6 | Labwallatory D6 | Difficult | no (set not in wall-sets) | **4** | 4 walk + 2 jump lanes; 5 openings, widest 2; avg 1.0 blocks to a gap |
| labwallatory_d7 | Labwallatory D7 | Difficult | no (set not in wall-sets) | **3** | 8/12 platform lanes walkable; 4 openings, widest 2 |
| labwallatory_d8 | Labwallatory D8 | Difficult | no (set not in wall-sets) | **8** | only 3 jump slots (3 lanes wide in total), no walk-through; 1 opening, widest 3; avg 5.2-block run to the gap; must jump with timing |
| labwallatory_d9 | Labwallatory D9 | Difficult | no (set not in wall-sets) | **3** | 3 walk + 4 jump lanes; 5 openings, widest 3 |
| labwallatory_d10 | Labwallatory D10 | Difficult | no (set not in wall-sets) | **4** | only 10 jump slots (10 lanes wide in total), no walk-through; 3 openings, widest 4; avg 1.3 blocks to a gap; must jump with timing (ladder helps) |
| labwallatory_d11 | Labwallatory D11 | Difficult | no (set not in wall-sets) | **3** | 5 walk + 4 jump lanes; 4 openings, widest 3 |
| labwallatory_d12 | Labwallatory D12 | Difficult | no (set not in wall-sets) | **5** | 4/12 platform lanes walkable; 2 openings, widest 2; avg 1.4 blocks to a gap |
| labwallatory_d13 | Labwallatory D13 | Difficult | no (set not in wall-sets) | **4** | only 10 jump slots (10 lanes wide in total), no walk-through; 3 openings, widest 4; avg 1.3 blocks to a gap; must jump with timing (ladder helps) |
| labwallatory_d14 | Labwallatory D14 | Difficult | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 2 openings, widest 1; avg 4.0-block run to the gap; must jump with timing |
| labwallatory_x1 | Labwallatory X1 | Extreme | no (set not in wall-sets) | **5** | 4/12 platform lanes walkable; 4 openings, widest 1; 1-wide gap needs precision |
| labwallatory_x2 | Labwallatory X2 | Extreme | no (set not in wall-sets) | **10** | only 1 jump slot (1 lane wide in total), no walk-through; 1 opening, widest 1; avg 4.7-block run to the gap; must jump with timing |
| labwallatory_x3 | Labwallatory X3 | Extreme | no (set not in wall-sets) | **9** | 1/12 platform lanes walkable; 1 opening, widest 1; avg 5.5-block run to the gap; 1-wide gap needs precision |
| labwallatory_x4 | Labwallatory X4 | Extreme | no (set not in wall-sets) | **6** | 2 walk + 2 jump lanes; 4 openings, widest 1; avg 1.3 blocks to a gap; 1-wide gap needs precision |
| labwallatory_x5 | Labwallatory X5 | Extreme | no (set not in wall-sets) | **6** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 2.5-block run to the gap |
| labwallatory_x6 | Labwallatory X6 | Extreme | no (set not in wall-sets) | **9** | 1/12 platform lanes walkable; 1 opening, widest 1; avg 5.5-block run to the gap; 1-wide gap needs precision |
| labwallatory_x7 | Labwallatory X7 | Extreme | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 1 opening, widest 2; avg 4.3-block run to the gap; must jump with timing |
| labwallatory_x8 | Labwallatory X8 | Extreme | no (set not in wall-sets) | **4** | 4/12 platform lanes walkable; 2 openings, widest 2; avg 1.2 blocks to a gap |
| labwallatory_x9 | Labwallatory X9 | Extreme | no (set not in wall-sets) | **6** | 2 walk + 2 jump lanes; 4 openings, widest 1; avg 1.3 blocks to a gap; 1-wide gap needs precision |
| labwallatory_x10 | Labwallatory X10 | Extreme | no (set not in wall-sets) | **6** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 2.5-block run to the gap |
| labwallatory_x11 | Labwallatory X11 | Extreme | no (set not in wall-sets) | **4** | 4/12 platform lanes walkable; 1 opening, widest 4; avg 1.7 blocks to a gap |
| labwallatory_x12 | Labwallatory X12 | Extreme | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 2 openings, widest 1; avg 3.7-block run to the gap; must jump with timing |
| dojo_e1 | Dojo E1 | Easy | no (set not in wall-sets) | **8** | only 4 jump slots (4 lanes wide in total), no walk-through; 4 openings, widest 1; avg 2.3 blocks to a gap; must jump with timing |
| dojo_e2 | Dojo E2 | Easy | no (set not in wall-sets) | **4** | 5 walk + 1 jump lanes; 5 openings, widest 2 |
| dojo_e3 | Dojo E3 | Easy | no (set not in wall-sets) | **4** | 4 walk + 1 jump lanes; 4 openings, widest 2 |
| dojo_e5 | Dojo E5 | Easy | no (set not in wall-sets) | **2** | 8/12 platform lanes walkable; 3 openings, widest 3 |
| dojo_e7 | Dojo E7 | Easy | no (set not in wall-sets) | **3** | 4 walk + 5 jump lanes; 2 openings, widest 5 |
| dojo_e8 | Dojo E8 | Easy | no (set not in wall-sets) | **4** | 3 walk + 4 jump lanes; 6 openings, widest 2 |
| dojo_e9 | Dojo E9 | Easy | no (set not in wall-sets) | **2** | 7 walk + 2 jump lanes; 4 openings, widest 3 |
| dojo_e10 | Dojo E10 | Easy | no (set not in wall-sets) | **1** | 10/12 platform lanes walkable; 3 openings, widest 5 |
| dojo_e11 | Dojo E11 | Easy | no (set not in wall-sets) | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 3 openings, widest 2; avg 2.5-block run to the gap; must jump with timing |
| dojo_m1 | Dojo M1 | Medium | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 1.5 blocks to a gap; 1-wide gap needs precision |
| dojo_m2 | Dojo M2 | Medium | no (set not in wall-sets) | **4** | 2 walk + 6 jump lanes; 3 openings, widest 3; avg 1.3 blocks to a gap |
| dojo_m3 | Dojo M3 | Medium | no (set not in wall-sets) | **8** | only 4 jump slots (4 lanes wide in total), no walk-through; 4 openings, widest 1; avg 2.2 blocks to a gap; must jump with timing |
| dojo_m4 | Dojo M4 | Medium | no (set not in wall-sets) | **6** | only 6 jump slots (6 lanes wide in total), no walk-through; 5 openings, widest 2; avg 2.0 blocks to a gap; must jump with timing |
| dojo_m5 | Dojo M5 | Medium | no (set not in wall-sets) | **6** | 1 walk + 3 jump lanes; 3 openings, widest 2; avg 1.8 blocks to a gap |
| dojo_m6 | Dojo M6 | Medium | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 2 openings, widest 1; avg 3.7-block run to the gap; must jump with timing |
| dojo_m7 | Dojo M7 | Medium | no (set not in wall-sets) | **4** | 4 walk + 2 jump lanes; 3 openings, widest 2 |
| dojo_m8 | Dojo M8 | Medium | no (set not in wall-sets) | **3** | 7/12 platform lanes walkable; 3 openings, widest 3 |
| dojo_m9 | Dojo M9 | Medium | no (set not in wall-sets) | **5** | 2 walk + 4 jump lanes; 3 openings, widest 2; avg 1.7 blocks to a gap |
| dojo_m10 | Dojo M10 | Medium | no (set not in wall-sets) | **4** | 3 walk + 4 jump lanes; 3 openings, widest 3; avg 1.1 blocks to a gap |
| dojo_d1 | Dojo D1 | Difficult | no (set not in wall-sets) | **5** | 4/12 platform lanes walkable; 2 openings, widest 2; avg 1.7 blocks to a gap |
| dojo_d3 | Dojo D3 | Difficult | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 2 openings, widest 1; avg 3.3-block run to the gap; must jump with timing |
| dojo_d4 | Dojo D4 | Difficult | no (set not in wall-sets) | **8** | only 3 jump slots (3 lanes wide in total), no walk-through; 3 openings, widest 1; avg 2.6-block run to the gap; must jump with timing |
| dojo_d5 | Dojo D5 | Difficult | no (set not in wall-sets) | **6** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 2.5-block run to the gap |
| dojo_d6 | Dojo D6 | Difficult | no (set not in wall-sets) | **7** | 1 walk + 2 jump lanes; 3 openings, widest 1; avg 2.1 blocks to a gap; 1-wide gap needs precision |
| dojo_d8 | Dojo D8 | Difficult | no (set not in wall-sets) | **5** | 4/12 platform lanes walkable; 2 openings, widest 2; avg 1.4 blocks to a gap |
| dojo_d9 | Dojo D9 | Difficult | no (set not in wall-sets) | **3** | 6 walk + 1 jump lanes; 4 openings, widest 2 |
| dojo_x1 | Dojo X1 | Extreme | no (set not in wall-sets) | **6** | 2/12 platform lanes walkable; 1 opening, widest 2; avg 2.5-block run to the gap |
| dojo_x3 | Dojo X3 | Extreme | no (set not in wall-sets) | **7** | 2/12 platform lanes walkable; 2 openings, widest 1; avg 2.5-block run to the gap; 1-wide gap needs precision |
| dojo_x5 | Dojo X5 | Extreme | no (set not in wall-sets) | **9** | only 2 jump slots (2 lanes wide in total), no walk-through; 2 openings, widest 1; avg 3.3-block run to the gap; must jump with timing |
| dojo_x7 | Dojo X7 | Extreme | no (set not in wall-sets) | **9** | only 1 jump slot (1 lane wide in total), no walk-through; 1 opening, widest 1; avg 4.5-block run to the gap; must jump with timing |
| dojo_x8 | Dojo X8 | Extreme | no (set not in wall-sets) | **8** | only 4 jump slots (4 lanes wide in total), no walk-through; 4 openings, widest 1; avg 2.3 blocks to a gap; must jump with timing |
| dojo_x9 | Dojo X9 | Extreme | no (set not in wall-sets) | **4** | 4/12 platform lanes walkable; 3 openings, widest 2; avg 1.0 blocks to a gap |
| highrise_x2 | Highrise X2 | Extreme | no (set not in wall-sets) | **7** | only 4 jump slots (4 lanes wide in total), no walk-through; 2 openings, widest 2; avg 3.2-block run to the gap; must jump with timing |
