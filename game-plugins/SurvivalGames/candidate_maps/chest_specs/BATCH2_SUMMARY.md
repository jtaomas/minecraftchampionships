# SG import batch 2: survey summary (2026-12-13)

Made with `map_build/survey.py` on the `sgview_*` view worlds (read only). Each map's folder has REPORT.md, chests.csv/json,
existing_chests_dropped.csv, topdown_plain.png and topdown_chests.png.
Picture key: red square = proposed start border, yellow = Last Stand box, blue = pads, gold = centre chests,
purple = good, white = kept normal, green = added normal, red dots = dropped existing chests, teal = ender chests.

"Walkable" = ground you can walk to from the centre (shallow water counts). For scale: a 256 x 256 border is 65,536
columns; the live maps start at 312 (Imaginaerum), 384 (Winter Wonderland) and 408 (Balrog) across.

| Map | Playable size (walkable extent) | Walkable columns | Start border needed | Centre | Pads | Chest plan (centre/good/normal) | Existing chests |
|---|---|---|---|---|---|---|---|
| Eye of Horus | ~407 x 407 (glass dome) | 143,851 | **416** | walled courtyard with chest cluster (-37, 220) | ring r16 inside the courtyard, fits (bump 4) | 356 (12/32/312) | 368 + 39 ender chests |
| Section Six | ~561 x 561 (island, incl. coast water) | 276,214 | **416** (owner 2026-12-13, was 576) | round cornucopia (0, 0), only 8 chests | ring r20, perfectly flat | 226 (8/20/198) | 226 |
| SG4 Revamped | ~411 x 411 (ring of hills) | 145,836 | **432** | no cornucopia; centre on the brick compound (2, -4) | r34, uneven (bump 8): needs built pads | 188 (0/17/171) | 40 (map relied on a chest plugin) |
| Destiny's Shiv | ~560 x 543 (round) | 254,875 | **416** (owner 2026-12-13, was 640) | pink cornucopia island (-4565, 588) | ring r16 round it, fits (bump 3) | 333 (12/30/291) | 320 |
| Survival Games 7 | ~467 x 443 (city on void, incl. airships) | 90,363 | **496** (mostly void outside the city) | round plaza (-52, -72), no chests yet | ring r22 in the plaza, flat | 199 (0/18/181) | 224 |

## Owner decision 2026-12-13
- Section Six and Destiny's Shiv: border cut to **416** (Eye of Horus size), centred on the cornucopia. `map_build/edgecut.py` checked
  half-widths 196-248: 416 is the cleanest line on both maps. On Section Six it crosses only the east railway (49 blocks) and two
  small path bits. On Destiny's Shiv the biggest crossing is 39 blocks (path/fence bits); the glass dome is not counted. No building is cut in half.
  Left outside: Section Six's south islands, the far NW lake shore and a few edge buildings; Destiny's Shiv's outer forest ring and the corner clouds.
- Eye of Horus: the 39 ender chests become **good-tier chests** (owner 2026-12-13); hedge walls round the centre stay as they are unless the owner says otherwise.
- SG4 Revamped: the fenced construction site in the middle (with the crane, round (2, -4)) becomes the cornucopia: 12 centre chests inside the fence, pads round it (owner 2026-12-13).
- Survival Games 7: whole map (496). SG4 Revamped: whole map (432, about Eye of Horus size). Eye of Horus: 416.
- **Destiny's Shiv has 7 missing chunks inside the 416 border** (x -4704..-4657 z 496..511; x -4656..-4609 z 672..703; the black
  squares in the picture). The build must fill them with matching terrain, or take them from the original zip if they exist there.

## What this means (first survey, before the owner's border decision)
- **Survival Games 7 is not big.** Its walkable ground (90k columns) is about the size of Imaginaerum. The square border has to be wide because the city is L-shaped and floats in void (the airships, west arena and south resort stick out). Play it uncropped; the void outside the city is never walkable.
- **Eye of Horus and SG4 Revamped** are about Balrog/Winter Wonderland size (416 and 432 across). Fine uncropped.
- **Section Six and Destiny's Shiv are big:** about 4x a 256 map, and over twice Winter Wonderland's ground. Uncropped, 40 players will be very spread out early. The continuous border shrink helps, but these two are the likeliest to need a crop or a faster first shrink (a per-map `border_schedule`, as Balrog once had).
- **Chest counts** come from the "every walkable spot within 26 blocks of a chest" rule, so the big maps get a lot (Destiny's Shiv 451). They can be thinned at build time if the owner prefers fewer, richer chests.

## Per-map notes
- **Eye of Horus:** whole map under a glass dome. The centre is a walled square (hedge walls) with gateways, which is the camping worry. 39 ender chests (mostly in the dome's upper parts) and heavy redstone (1,220 wire, 300+ pistons) to strip. 12 spawners.
- **Section Six:** flat circular cornucopia with exactly 10 spots for pads. Railway down the east side, airstrip west, islands south. 12 % water. Only 8 centre chests: add 4.
- **SG4 Revamped:** classic layout (airfield north, town east, train line south). Almost no chests: the original game spawned them by plugin, so 183 are added. No cornucopia: one must be built on the brick compound in the middle, or on open grass west of it.
- **Destiny's Shiv:** round, river-cut forest with cherry trees; the cornucopia island sits in a ring of water. 61 % of the square is walkable (the corners are outside the round map).
- **Survival Games 7:** a sky city. The round plaza is the natural centre, but it has no chests, so the 12 centre chests are new. 167 existing chests dropped, mostly unreachable or clumped. Airships and the west arena need checking for whether they can be reached.

## Owner decisions needed before building
1. Section Six and Destiny's Shiv: play uncropped (576 / 640 start) with a faster first shrink, or crop to about 400?
2. Eye of Horus: keep the hedge walls round the centre, or open more gaps? Strip the ender chests, or make them good chests?
3. SG4 Revamped: build the cornucopia on the brick compound in the middle, or on the open grass beside it?
