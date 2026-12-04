# Urban Jungle: fix list (audit only, no code changed)

Audited: `src/main/java/com/mcm/games/parkourtag/map/UrbanJungleMap.java` (rendered fresh, `OUT=target/offline_uj`).
Reference root: `game-plugins/research/mcc_archive/parkour_tag/` (abbreviated `pt-2/` and `pt-3/`):
`pt-2/frames/*urbanjungle*`, `pt-2/frames/urbanjungle_wiki_render.png` (same picture as `source_hunt/src-4/images/wiki/parkour_tag/ParkourTag-UrbanJungle.png`), and the fan rebuild frames `pt-3/frames/zib_14*` (zib_1424 is a true top-down). No other Urban Jungle material exists in pt-1.

Comparison sheet (real left, ours right, 4 pairs): `previews/urbanjungle_audit_compare.png`.
Grid overlays of the real top-down in real-block units (origin = spire centre, 1 cell = 1 block at street level): `previews/urbanjungle_audit_grid_north.png`, `previews/urbanjungle_audit_grid_south.png`. Extra renders of ours: `previews/urbanjungle_audit_a1.png`, `urbanjungle_audit_a3.png`.

## 1. Verdict

Roughly 40 percent of the way there: palette, the striped awning, the black corner slate, the dormer row, the thin black spire and the orange kiosks are right in kind. The layout is wrong in structure, so **rewrite `generate()` and the structure methods; do not patch.** Keep: the class skeleton, `Cage` use, `containment()`, `pitKeep()`, the Painter helpers, the render/route-check workflow.

Why patching will not work:

1. **The plan is a 180-degree mirror of one half** (`parse()` builds every PLAN line twice, `set2`/`fill2` mirror the details). The real map is NOT symmetric (north = tall dormer facade, south = low pink porch, different buildings on each side; compare zib_1424 top half with bottom half). Every building in ours therefore appears twice, which is the most visible "wrong" in the top views.
2. **The centre is invented.** Ours has a 6 x 6 brick block, a 4 x 4 ring on top and a cross tunnel. The real centre is an OPEN plaza with a thin 2 x 2 spire (zib_1424 centre, urbanjungle_wiki_render, 020121). There is no tunnel, no ring, no big block anywhere in the references.
3. **Too small and too dense.** Measured from the barrels/crates in zib_1424 (one crate is about 17 px, the street is about 500 x 510 px): the real street is about 30 x 29 blocks, the whole pit with facade about 30 x 38. Ours is 24 x 30 (street 24 x 24), about 60 percent of the real area. The earlier audit shrank it from 28 x 36 on purpose; that made it worse, 28 x 36 was nearer the truth. Accuracy of my numbers: plus or minus 2 blocks.
4. **Every roof is a flat red cube.** Real roofs are brick bodies with red eaves sticking out, brick-tiled flat tops with red end-caps, grey stone-brick buildings with a white perforated band, orange awnings, a stepped hat roof, striped awning, black stair-profile slate roofs.
5. Sky box and cages are placeholders (spire pokes out of the top, thin cloud dashes, cage boxes hanging outside the wall).

## 2. Measured layout of the real map

Source: zib_1424 (true top-down) with the grids above, cross-checked with urbanjungle_wiki_render, 015710, 020033, 015941, 015717, zib_1421. Reading error about 1 block; roof-level pixels were divided by about 1.1 for the camera perspective.

Real coordinates: (sx, sz) in blocks from the spire centre, +x east, +sz south (towards the pink porch). Convert to the recommended 30 x 38 pit with **X = sx + 15, Z = sz + 19**.

```
   X: 0         1         2
      012345678901234567890123456789
 Z0   SSSSS.DDDDD..DDDDD..DDDDD.SSSS   dormers (3), slate stair roofs NW/NE
 Z1   SSSSS.DDDDD..DDDDD..DDDDD.SSSS
 Z2   SSSSS.DDDDD..DDDDD..DDDDD.SSSS
 Z3   SSSSSFFFFFFFFFFFFFFFFFFFFFSSSS   facade walkway (F), iron-bar rail on Z3
 Z4   SSSSSFFFFFFFFFFFFFFFFFFFFFSSSS
 Z5   SSSSSPpppFFFbbPPPPPFFPPPPPPSSS   street face: purple frames P, planters p, brick post b
 Z6   SSSSS.ppp...bbooopp....RRRRSSS   o = orange kiosk/awning (h3)
 Z7   SSSSS.ppp.....ooopp....RRRRSSS
 Z8   TTToooo.......ooopp....RRRRSSS   T = striped awning house (h6)
 Z9   TTToooo............rrr.RRRRRRS   r = red roof, R = red roofs NE/E
 Z10  TTToooo..ooo.HHHH..rrr.RRRRRRS   H = red-capped brick house (3 x 6, h4)
 Z11  TTTTT....ooosHHHH..rrr...REEEE   s = stone steps, E = east brick houses
 Z12  TTTTTddd.ooosHHHH.........EEEE   d = dark grey box (h3)
 Z13  TTTTTddd....sHHHH.oooo....EEEE
 Z14  TTTTTddd....sHHHH.oooo.wwwwwwE   w = white/light-grey terraces (stairs up to the east)
 Z15  TTTTTddd.....HHHH.oooo.wwwwwwE
 Z16  GGGGG..................wwwwwwE   G = grey stone-brick (white perforated band)
 Z17  GGGGGGGGGGG..####....wwwwwwwwE   #### = spire base (brick, 4 x 4)
 Z18  GGGGGGGGGGG..####.rrrwwwwRRRRE
 Z19  ooooGGGGGGG..####.rrrwwwwRRRR.   shaft 2 x 2 at X14-15, Z18-19
 Z20  oooo.GGGGGG..####.rrrwwwwRRRRE
 Z21  oooo.GGGGGG.......rrrwwww.EEEE
 Z22  oooo.Gooooo.......rrrwwww.EEEE
 Z23  ......ooooo...rrr.rrr.ddd.EEEE   rrr at X14-16 = low red bench (h1)
 Z24  ......ooooo...........ddd.....
 Z25  ......ooooo.......ssssddd.....
 Z26  ..................ssss....GGGG
 Z27  ..................OOOOOOOOGGGG   O = SE stepped hat roof (orange/brick, h7)
 Z28  BBBBBBoooBBB......OOOOOOOOGGGG   B = tall brick towers SW (dark-grey caps)
 Z29  BBBBBBoooBBB......OOOOOOOOGGGG
 Z30  BBBBBB...BBB......OOOOOOOOGGGG
 Z31  BBBBBB...BBB.sssssOOOOOOOOGGGG
 Z32  BBBBBB.......sssssOOOOOOOOGGGG
 Z33  BBBBBB......KKKKKKK.......GGGG   K = pink porch (7 wide)
 Z34  ............KKKKKKK.......SSSS   (sky wall + grass strip + painted trees start here)
 Z35  ...........kkkkkkkkk......SSSS   k = brown deck with 3 barrels (cage door side)
 Z36  ...........kkkkkkkkk......SSSS
 Z37  ...........kkkkkkkkk......SSSS
```
This sketch is the coordinate table in picture form; it is a rough sketch (plus or minus 1 to 2 blocks, S/E/G blocks at the east and SE wall are the least certain). Re-measure any single building on the grid overlays before building it.

Coordinate table (pit X, Z inclusive; h = walking surface above the street surface block, so feet = street feet + h; street feet is 2 in the current class):

| # | Feature | X | Z | h | Look / blocks | Reference |
|---|---|---|---|---|---|---|
| 1 | North facade: brick wall + flat brick walkway | 5-26 | 3-5 | 8 | bricks; walkway top bricks; iron_bars rail along Z3 (1 high, on h9) | zib_1421, zib_1424, wiki render |
| 2 | Three dormers, centres X 8, 15, 22, each 5 wide | c-2..c+2 | 0-2 | 9-13 | brick piers 1 wide between; gable cap of blackstone_stairs (steps 3 up each side); dark opening 3 wide x 3 high (black_concrete) on the south face; 2-wide gap between dormers holds a flower_pot on the rail | zib_1421, 015717, wiki render |
| 3 | Purple frames (3 team-colour windows) | 5-8, 12-18, 21-26 | 5 (face) | 3-6 | 1-thick purple_concrete frame around purple_stained_glass, set 1 deep into the brick; real colour follows the team (purple/pink/green in the frames) | zib_1421, 015757, 020033 |
| 4 | NW and NE black stair-profile roofs | 0-4 and 26-29 | 0-10 | 4 to 12 | polished_blackstone_bricks / blackstone_stairs profile, one step up per block towards the north, merging into the facade walkway (it is a route up, not a dead end) | zib_1424 corners, wiki render upper left/right |
| 5 | West striped awning house | 0-4 | 8-15 | 6 | bricks body, roof stripes alternate white_concrete / red_concrete each Z row (already right) | zib_1424, wiki render |
| 6 | NW triple orange awning | 3-6 | 8-10 | 3 | 3 orange_concrete blocks side by side (h3), brick behind | zib_1424 |
| 7 | Dark grey box (west) with crates | 5-7 | 12-15 | 3 | gray_concrete, crates beside at (8,13), (7,11) | zib_1424, 015821 |
| 8 | Orange kiosk B + stone-brick steps | 9-11 / 12-13 | 10-12 / 11-14 | 3 / 1-2 | orange_concrete 3 x 3 on bricks; stone_bricks steps 2 wide rising to the kiosk | zib_1424 |
| 9 | Orange kiosk A (north centre) + brick post | 14-16 / 12-13 | 6-8 / 5-6 | 3 / 4 | orange 3 x 3, brick post 2 x 2 in front of the centre purple frame | zib_1424 |
| 10 | Planters (2) | 6-8 / 16-18 | 5-7 / 6-8 | 1 | moss_block + oak_leaves, light_gray stone_bricks border 1 wide | zib_1424, zib_1421 |
| 11 | Red-capped brick house (centre) | 13-16 | 10-15 | 4 | bricks body, brick top; red_concrete 1 row at both short ends (the "red caps"); 3 wide x 6 long | zib_1424, zib_1421 |
| 12 | Red roof D | 19-21 | 9-11 | 3 | red_concrete top on bricks | zib_1424 |
| 13 | Orange kiosk C | 18-21 | 13-15 | 3 | orange 4 x 3, leaf planter at its SE corner | zib_1424 |
| 14 | NE red roofs + wood deck | 23-26 / 25-28 | 6-8 / 9-11 | 4 | red_concrete on bricks, spruce_planks deck on the south side | zib_1424 |
| 15 | East brick houses (wall side) | 26-29 | 11-23 | 5 | bricks, dark window slits, white band under the roof; two red roofs at (25-28, 18-20) | wiki render right side, zib_1424 |
| 16 | White/light-grey terraces | 23-28 | 14-22 | 2 to 5 | white_concrete + stone_bricks stairs profile rising towards the east wall | zib_1424, 015710 |
| 17 | West grey stone-brick buildings | 0-4 / 5-10 | 16-19 / 17-22 | 5 / 4 | stone_bricks, white band with holes under the roof, red_concrete cap row on the north edge, black door slit 1 x 3 at (5,18-20); orange roofs at (0-3,19-22) and (6-10,22-25) | zib_1424, 015833, 020149 |
| 18 | Red long roof east of the spire + grey steps + dark box | 18-20 / 18-21 / 22-24 | 18-23 / 25-27 / 23-25 | 4 / 2 / 3 | red_concrete on bricks 3 x 6; stone_bricks steps; gray_concrete box with a crate | zib_1424 |
| 19 | Low red bench near the spire | 14-16 | 23 | 1 | red_concrete 3 x 1 (1-block hop, decoration) | zib_1424 |
| 20 | SE stepped hat roof | 18-25 | 27-32 | 7 | orange/brick roof in 3 concentric layers (7 x 6, 5 x 4, 3 x 2 at h7, 8, 9); body underneath is grey stone_bricks 6 x 5 at h5; four grey pillars at the roof corners. Support structure NOT visible in any frame, only the roof; keep a 1-block gap under it so it stays a jump-through | 015710, wiki render, 015825, zib_1424 |
| 21 | SW brick towers (tall) | 0-5 / 9-11 | 28-33 / 28-31 | 10-11 | bricks, dark-grey flat cap overhanging by 1 (gray_concrete), grey cap piece on top; window slits; leaf planters on the ledges | zib_1424 SW, wiki render (left), 020149 |
| 22 | South grey bench | 13-17 | 31-32 | 2 | stone_bricks 5 x 2 | zib_1424 |
| 23 | Pink porch + brown deck | 12-18 / 11-19 | 33-35 / 35-37 | 2 / 1 | pink_concrete 7 x 3 with a white strip; deck = brown_terracotta (cage floor side) + 3 barrels | zib_1424 bottom, 015941 |
| 24 | Spire | base 13-16 x 17-20, shaft 14-15 x 18-19 | | base 6, shaft to 18, tip to 21 | brick base with iron_bars windows and a ladder on the west face, gray_concrete 4 x 4 cap at h6, shaft gray_concrete 2 x 2 to h18, brick 2 x 2 tip h19-21, redstone_torch on top | wiki render, 015710, 020121, zib_1424 |
| 25 | SE and E grey wall buildings + black SE tower | 26-29 | 26-37 | 4-6 | stone_bricks, black slate cap at (26-29, 34-37) | zib_1424 bottom right |

The central plaza X 9-20, Z 13-25 stays open street except the spire base, the red bench (19) and the house (11) edge. That open ground is what makes the map read as a street from above.

Height tiers actually present in the references (feet above street): 1 benches/planters, 3 orange kiosks and awnings, 4 red-capped houses, 5-7 stone-brick and striped houses, 8 facade walkway, 9-13 dormers, 10-12 SW towers and slate roofs, 18-21 spire.

## 3. Fix list (most important first)

Each step names the method or constant in `UrbanJungleMap.java`. After each phase run `cd game-plugins/ParkourTag && OUT=target/offline_uj sh tools/render.sh urbanjungle` and read the PtPreview route-check lines (see "Playability gate" at the end).

### P0 - structure

1. **Remove the mirror.** In `parse()` delete the second `out.add(... twin ...)` line and the `twin` flag; delete `set2`/`fill2`/`rot` uses in `details()` and `spire()`. Replace the single mirrored `PLAN` by the full list in section 2 (north half and south half written out). Refs: zib_1424 (top half differs from bottom half).
2. **Resize.** `W = 30`, `D = 38` (was 24 and 30). `M` stays 8. Cages: x centre `M + 15` for both, z `M - 1` (north, fz +1) and `M + D` (south, fz -1) stay. `playBox()` and `sizeX/Z()` follow the constants. Re-check `spectator()` (centre X 15, Z 19). Ref: crate-scale measurement in zib_1424 (section 1, point 3).
3. **Delete the invented centre.** Remove `spire()` completely (6 x 6 block, tunnel, ring, steps) and the two ladders at x 8/9 in `details()`. Add the new `spire()` per table row 24. Leave the plaza open. Refs: wiki render, 020121, zib_1424 centre.
4. **North facade rewrite.** Replace feature `row` (and the `balcony`, `crateMid`, `midHouse`-based exit chain) and the dormer/window code in `details()` by table rows 1-3 and 9-11. Dormers must be real gables, not 1-block caps. Cage exit: keep the north cage door facing the facade walkway; the cage floor y stays `Y0 + ROW + 1` only if the walkway is h6; with the walkway at h8 raise the cage to `Y0 + 9` (feet) and build the 3-block drop steps (below). Refs: zib_1421, 015717, wiki render.
5. **South end rewrite.** Remove the mirrored facade at the south. Build table rows 22-23 (grey bench, pink porch at h2, brown deck) and put the south cage door onto the porch at feet `Y0 + 3`. Add the green grass strip (`lime_concrete` or `grass_block`, 1 wide, Z 34, X 12-18 plus X 3-9 and X 20-26 at the sky-wall base) and two painted trees (green cross of `green_concrete`, trunk `brown_concrete`, 3 x 4 flat on the sky wall at X 6-8 and X 21-23, Y 3-8). Ref: zib_1424 bottom, 015941, wiki render left (green strip and trees on the wall base).

### P1 - buildings and routes

6. **Build rows 5-25 of the table** as new PLAN lines (kinds: `house`, `orange`, `grey`, `stripe`, `dark`, `slate`, `hat`, `tower`). New/changed kinds needed in `building()`:
   - `hat`: three concentric orange layers at h7/8/9 over a stone-brick body h5 with 4 corner pillars (see row 20).
   - `tower` (SW): bricks to h10, 1-block overhanging `gray_concrete` cap at h11 (cap ring: bounds +1), 1 x 1 `light_gray_concrete` block on top.
   - `slate` (NW/NE): a stair PROFILE: for i in 0..9, rows `Z = 10 - i` get height `4 + i`..`4 + (i * 8 / 9)` (one step per block north), 5 wide (X 0-4) or 4 wide (X 26-29); the last step butts into the facade walkway at h8..h12. Delete the current 3 x 4 stepped corner tower.
   - Keep `house`, `orange`, `stripe`, `dark` as written.
7. **Rooflines get eaves.** In the default branch of `building()`, after the roof fill add a 1-block `red_concrete` overhang row at the roof level on the street-facing long side(s) of every red/brick house (rows 11, 12, 14, 15, 18): that is the "red wedge" visible in wiki render and 015710. Never put an eave over a route landing (keep 1 block of clear approach). Brick-body roofs use `bricks` on top with `red_concrete` end rows (row 11), not all-red.
8. **Routes (replace the old balcony chain).** Both cages must reach everything and every spot must have 2 exits:
   - North cage -> walkway (h8) -> 3 dormer-side steps down: the slate stair roofs (row 4) are the high loop; a `stone_bricks` step pair at (11,5)-(12,5) h5/h3 lands on kiosk A (h3); a 2-gap jump from the walkway east end to NE red roofs (h4).
   - South cage -> porch (h2) -> street. Add the 1-block bench hops (rows 19, 22) so the south side has the same climb options as the north side.
   - Street -> roofs: crates/barrels h1 -> h2 -> kiosk (h3) as already done (`crate` kind), plus the stone steps in rows 8, 16, 18, 22 and 4 ladders (west face of the spire base, grey tower row 17 east face, SW tower east face, east house west face). Ladders are visible in wiki render and 015710 on stone-brick faces.
   - High ring: NW slate stair -> walkway -> NE slate stair -> east houses (h5) -> white terraces -> hat roof (h7) via a 2-gap jump -> SE grey wall (h6) -> pink porch side; the west side mirrors this on the ground floor: striped house (h6) -> grey buildings (h5/h4) -> SW towers (h10) via ladder.
   - Jump limits (PtPreview model): level gap 2, up-step 1 over 1 gap, drops any height (no fall damage in this game, `ParkourTagGame` line 374).

### P2 - look

9. **Palette.** Street: reduce the noise in `street()`; use `light_gray_concrete` for 94 percent and `andesite` for the rest (real street is nearly uniform light grey). Brick walls `bricks` (already). Grey buildings `stone_bricks`. Roofs `red_concrete`, kiosks `orange_concrete`, towers `gray_concrete`/`polished_blackstone_bricks` (already). Slate `blackstone` + `polished_blackstone_bricks` stairs profile.
10. **Facade/wall detail props** (all refs listed): white perforated band under roofs of grey buildings (1 row `white_concrete` with a `black_concrete` dot every second block, wall faces; 015829, 015941, 020149); windows = 1 x 2 dark openings (`black_concrete`) with a 1-block brick sill, not the scattered 1 x 1 squares in `building()` (replace the `floorMod(x+z,3)` loop); flower pots with red/yellow tulips on dormer rails and on a few ledges (zib_1421, wiki render); thin brick chimneys 1 x 1, 3 high with a gray cap, 6 of them on random roofs (015710, 015805, wiki render: there are many, ours has 3); black iron "fire escape" on the east wall: `polished_blackstone_brick_stairs` run X 28-29, Z 12-18 with `iron_bars` rail (wiki render right edge); `redstone_torch` on the spire tip (replaces the `redstone_lamp`); crates = `barrel`/`spruce_planks` as now.
11. **Sky box** in `enclosure()`: raise the wall to `Y0 + 30` (the current `Y0 + 17` is lower than the spire tip, which sticks out in `urbanjungle_iso_a0.png`); clouds 8-12 long and 2-3 tall: white_concrete top row + light_gray_concrete bottom row (zib_1415, 015710); a 2-row green/white checker band at the rim (`lime_concrete`/`white_concrete`, 015802, 015941); frames around the cage windows 2 thick (`white_concrete` outer, `light_gray_concrete` inner) and 14 wide x 8 high with the bottom at feet `Y0 + 12` (just above the dormer tops), not 11 x 7 at `Y0 + 6` (zib_1415, 015710). Move `containment()` ring and roof to match the new height.
12. **Cage look** (uses the shared `Cage` class: do not edit it): after `c.build(sink)` in `generate()` replace the `wall` argument with `red_concrete` (already), put `spruce_planks` stripes on the ceiling, a `brick` skirt 1 high around the floor, and a chained `lantern` in the middle (zib_1412, zib_1415). Remove the brick pedestal loop under the cages or make it match the sky wall colour; in `urbanjungle_iso_a0.png` the cages hang out of the blue wall as red boxes.

### Not in the real map (remove)

- Cross tunnel, 6 x 6 centre block, upper ring, steps (`spire()`).
- `arch` / `westBridge` brick arches and the `ledge` balcony under the cage (no reference shows them).
- 180-degree twin of every feature, mirrored dormers and purple/magenta windows on both rows.
- 3 x 4 stepped corner towers (the real thing is the long stair-profile roof).
- `kioskW`/`kioskE` placed as symmetric pair; `planterN` at the spire.

### Playability gate (must pass before the owner sees it)

- PtPreview line must report: both cages reach every standable cell, 0 traps, cage-to-cage moves both directions below 25, no head-hitters (passages 3 high) outside the cages.
- Every roof has at least 2 exits; the spire cap (h6) has the ladder plus a drop on all four sides.
- No floating blocks (every walkable cell stands on a building).
- The pit must stay fully enclosed: sky walls + barrier ring (`containment`) at the new height; spire tip below the wall top.
- Re-render the four pairs and compare against `previews/urbanjungle_audit_compare.png`: top view must show an open plaza with a 2 x 2 black spire in the middle and unequal north/south ends.

## 4. Caveats

- Block counts are measured from video frames, not a world download; accuracy about plus or minus 2 blocks in size and plus or minus 1 in building positions. The size could be verified once if the owner can give one real measurement (e.g. street width at the spire).
- The SE hat support, the exact height of the SW towers and the shape of the east wall buildings are the least certain items (rows 15, 20, 21, 25).
- Slabs/stairs: PtPreview treats them as full blocks; real eaves use stairs/slabs, which have no concrete variant here, so the eave rows use full `red_concrete` blocks.

## 5. Rewrite 2026-12-04

`UrbanJungleMap.java` rewritten (backup of the old file: scratchpad `uj_backup/UrbanJungleMap.java`). Pit 30 x 38, no mirror, no PLAN/Feature parser; buildings are placed by a small builder (`B`) that tracks surface heights so eaves, windows and ladders never collide.

Done: P0-1 mirror removed; P0-2 resize (W 30, D 38, cages at X15, north floor h8, south floor h2); P0-3 invented centre/ring/tunnel deleted, open plaza, new 2 x 2 spire (brick base 13-16 x 17-20 with iron-bar windows and west ladder, grey cap h6, shaft to h18, brick tip, redstone torch); P0-4 north facade (walkway h8, three gable dormers, centre dormer = cage corridor, iron-bar rail with openings, flower pots, three purple frames in the street face); P0-5 south end (grey bench, pink porch with white strip, brown deck with barrels, cage onto the deck, lime grass strip, two painted trees); P1-6 rows 5-25 as buildings (striped house, orange awnings/kiosks A-D, dark boxes, red-capped house, red roofs, grey stone-brick buildings, SW towers with overhanging grey cap, white terraces, hat roof in 3 orange layers, SE grey wall + black slate); slate stair-profile roofs NW/NE as the route to the walkway; P1-7 eaves (red overhang rows, only over free street, never over crates/ladders); P1-8 routes (crate steps, stone steps, 7 ladders: striped house, grey E, SW towers x2, E1, E3, red long roof, GSE, hat, spire); P2-9 palette (light grey street with ~6 percent andesite); P2-10 white perforated band, 1 x 2 dark windows, 6 chimneys, flower pots, redstone torch; P2-11 sky box (wall Y0+30, 5-thick behind the cage windows, clouds, lime/white checker rim, 2-thick white/grey cage frames, barrier roof); P2-12 cage look (red walls, spruce ceiling stripes, brick skirt, lantern; pedestal removed).

Skipped / deviations: black fire-escape stairs on the east wall (row 15/P2-10: position not reliable); wood deck NE; four hat pillars and the 1-block gap under the hat (the body is solid h6 under the first layer, ladder access); hat and tower caps are full blocks (no stairs/slabs); purple frame colour is fixed purple (no team recolour); dormer gables are stepped full blocks.

Route check (PtPreview, `OUT=target/offline_uj`): 0 traps; cage A -> B 20 moves, B -> A 27 moves; 1244 / 1254 play-area cells reachable (the 10 unreachable are chimney caps, spire tip and torch); cages reach 1280 cells each; reachable feet heights 2-17. No 2-high head-hitters on routes (eaves only at h4+ over plain street = 3 free; the h3 kiosks have none). `mvn -o -q package` clean (JDK 21).

Previews: `previews/urbanjungle_v2_compare.png` (4 pairs), `urbanjungle_top.png`, `urbanjungle_iso_a0.png`, `urbanjungle_iso_a2.png`, `urbanjungle_v2_a3.png`.

Still differs: ours uses brick roofs where the real map shows more red wedge awnings; SW towers are 6 x 6 blocks (table size) and read heavier than the real slim towers; hat/spire proportions are +-2 blocks; render palette makes bricks look pink.
