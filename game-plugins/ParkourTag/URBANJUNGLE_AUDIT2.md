# Urban Jungle: audit 2 (read-only, no Java changed)

Audited `src/main/java/com/mcm/games/parkourtag/map/UrbanJungleMap.java` (v2 rewrite), rendered fresh into `target/offline_uj2`.
Side-by-side sheet (real left, ours right, 5 angle-matched pairs): `previews/urbanjungle_audit2_compare.png`.
Single renders: `previews/urbanjungle_audit2_{top,obl_s,wiki,aerial,ov}.png` (perspective, from `SkyBattle/tools/render_persp.py`, origin `0 0 -5`).

Reference root (R): `game-plugins/research/mcc_archive/parkour_tag/`. `pt-2/frames` = real MCC 12 stills + `urbanjungle_wiki_render.png` (the official render). `pt-3/frames/zib_14xx` = fan block-by-block rebuild. Where zib and the MCC stills disagree, MCC wins (see item 3).
Coordinates below are pit cells (X east, Z south, h = height above street surface, as in the class). Estimates are plus or minus 1-2 blocks; confidence is marked H / M / L.

## 1. Verdict

About 62 percent match. The plan is now right in kind: the asymmetric layout, open plaza, thin spire, three dormers over three team frames, striped house, slate stair corners, white terraces, hat roof and pink porch are all where the real map has them (zib_1424 vs `urbanjungle_audit2_top.png`). What is still wrong is mostly mass, height and detail, not placement.

Biggest remaining problems:
1. The south end is built as a walkable brown deck with barrels; in the real map it is a flat brown building facade painted on the sky wall (3 dark windows) behind the porch.
2. SW is far too heavy (6 x 6 and 3 x 4 grey-capped slabs). Real: two slim 3 x 3 tall brick towers plus a low stepped brick block.
3. Orange: ours has 8 big flat orange boxes; the MCC stills show red awnings (on posts) in those spots.
4. Hat roof, east wall and SE tower are too low (about 4 blocks) and the hat roof is the wrong material.
5. Dormers are 5-wide stepped cubes; real ones are 7-wide crowned arches with a balcony ledge.
6. Many small props missing: fire escape, NE wood deck, window leaves, perforated bands on every tower, wooden balconies on the grey tower, spire cap overhang.

## 2. Differences, most important first

### 1. South end: "deck with barrels" is really a painted brick-brown facade (M-H)
- Real: `zib_1424` bottom (3 dark squares inside a brown rectangle that lies ON the blue wall band, flat trees either side); `015710` (brown building with 3 dark windows behind the purple porch, trees left and right); `015717` (same, under the cage window).
- Ours: `south()` `b.box(11,35,19,37,1,"stone_bricks","brown_terracotta")` plus three `barrel` blocks; cage floor at `PORCH` opens onto this deck.
- Fix (safe, keeps the cage and route): keep the walkable deck cells (11-19, 35-37) so the cage exit still works, but make the deck top `stone_bricks` / `light_gray_concrete` (street look), delete the 3 barrels, and in `enclosure()` paint on the south wall plane `z = D`: `brown_terracotta` rectangle X 4-10 and X 20-26 is NOT real; do instead only X 11-19, y `Y0+3 .. Y0+9`, with three `black_concrete` windows 1 x 2 at X 13, 15, 17, y `Y0+7..Y0+8`. This collides with the cage frame (frame spans y 2..13 around the cage); so only do it as the low-risk variant: paint the brown rectangle on the wall left and right of the cage frame (X 4-9 and X 21-26, y `Y0+1..Y0+8`) with one window each, and leave the true fix (raise the south cage to sit above the facade, like the real window) to the owner, see item 14.
- Trees (`enclosure()` loop at X 7 and 22): real trees are 5 wide x 4 tall dark-green blobs (zib_1424: plus shape, wiki render: rounded) on a 2 high brown trunk; ours 3 wide. Make crown `dx -2..2` at y `Y0+5..Y0+6`, `dx -1..1` at y `Y0+7`, `Y0+8`. Colour `green_concrete` is ok (dark green in 015821 and wiki).

### 2. SW towers far too heavy and wrongly shaped (H)
- Real: `zib_1419` (two tall slim brick towers, each about 3 x 3, one with dark flat cap and 2 small slits near the top, one with a sloped brick cap), `020121`, `wiki_L` crop, `zib_1424` bottom-left (a LOW brick stepped block with a spruce deck and a leaf planter at about X 3-8, Z 27-32, plus a white 2 x 2 cube with a red cube at X 0-3, Z 28-30).
- Ours: `west()` `tower(b,0,28,5,33,11,...)` is a 6 x 6 x h11 slab with a 8 x 8 grey cap; `tower(b,9,28,11,31,...)` is 3 x 4. In `urbanjungle_audit2_top.png` these two dominate the SW and the real picture has nothing like them.
- Fix:
  - Replace the first tower by the low block: `b.box(3,28,8,32,3,"bricks","bricks")` with a step at `b.box(3,31,8,32,2,...)`, spruce_planks deck on top of 5-7 x 28-29 at h3, leaf planter `b.planter`-style at (8,29); white cube `b.box(0,28,1,29,2,"white_concrete","white_concrete")` and `b.box(2,28,3,29,2,"red_concrete","red_concrete")`.
  - Make two real towers: T1 `X9-11, Z28-30`, h11, brick, flat `gray_concrete` cap overhang 1 (already coded in `tower()`, just use 3 x 3, no extra ring beyond 1) with 2 black slits 1 x 2 at y h9-10; T2 `X4-6, Z31-33`, h10, brick, cap = brick roof stepped (bricks at h10 3 x 3, bricks at h11 1 x 3). Ladders: keep `lx/lz` on the east faces ((7,31) for T2, (8,31) west for T1 is already outside).
  - Re-run the route check; the low block gives a new h3 stepping route into T2 (crate at (9,33) h1/h2 if needed).

### 3. Orange vs red (M)
- Real: MCC stills `015757`, `015802`, `015805`, `020033`, `015710`, `wiki_R` crop: the 3 x 3 / 4 x 3 kiosks beside the middle window, near the dark grey box and in the east are RED_concrete roofs (the one next to the dark grey box has a small dark notch on top). Orange does exist but only as thin wall lips (`015829`, west side next to the striped house and NW triple awning). zib shows orange boxes in all of these places; ours copied zib.
- Ours: orange_concrete on kiosk A `b.box(14,6,16,8,...)` (`north()`), kiosk B `b.box(9,10,11,12,...)`, C `b.box(18,13,21,15,...)`, `b.box(0,19,3,22,...)`, `b.box(6,22,10,25,...)`, `b.box(6,28,8,29,...)` (west()), hat tiers (south()).
- Fix: A, B, C and the 3 west kiosks -> `red_concrete`, keep the NW triple awning `b.box(3,8,6,10,3,...)` orange. Keep route heights.
- Also (M): real kiosks are awnings on posts (open below, grey stone posts at the street side: `wiki_R` crop, `015821`). To copy: body only as 2 `stone_bricks` posts at the two street-side corners, roof slab stays at h3. Do this ONLY for kiosk A (14-16,6-8) and C; run the route check (2-high gap under h3 roof = head-hitter warning, so keep a brick back wall as now, posts only at the two front corners and leave the middle 1 block open).

### 4. Hat roof and SE tower: too low, wrong material (M)
- Real: `wiki_L` (3-tier BRICK roof, 1-block overhang, on a tall narrow grey stone-brick tower with a vertical slit window), `015710`, `zib_1419` (tiers orange there; spruce plank balcony band with fence at the tower's mid height; door slit at the base). Top of hat is level with or above the tower caps (about h12-14); ours tiers are h7/8/9.
- Ours: `south()` `p.fill(19,Y0+1,28,24,top(6),32,"stone_bricks")` body 6 x 5, h6; tiers `orange_concrete`.
- Fix: body to h9 (`top(9)`), tiers at h10 (X19-25, Z27-32), h11 (X20-24, Z28-31), h12 (X21-23, Z29-30); material `bricks` (MCC) - or keep `orange_concrete` if the owner prefers zib. Move `b.ladder(18,30,7,"west")` to h10. Add a `spruce_planks` ring at h5 on the west and north face of the body (1 out) with `spruce_fence` rail (zib_1419) as a route ledge. Check: jump from the east terraces (h4) to the ledge at h5 is up 1 over 1 gap: ok.

### 5. Dormers (M-H)
- Real: `zib_1421`, `015717`, `020121`: crown spans 7 blocks (overhangs piers by 1 each side so neighbouring crowns almost touch), arched dark opening, white iron-bar balcony in front of EACH dormer on a black slab ledge, flower pots between.
- Ours: `dormer()`: piers at cx-2 and cx+2 (5 wide), crown rows `cx-2..cx+2`, `cx-1..cx+1`, `cx`, square 3 x 3 opening.
- Fix: `f+5` row -> `cx-3..cx+3` (centres 8, 15, 22: crowns touch exactly at 11/12 and 18/19 minus one: use `cx-3..cx+2` for the left and right ones if overlap), `f+6` -> `cx-2..cx+2`, `f+7` -> `cx-1..cx+1`, `f+8` -> `cx`. Round the opening top: set `(cx-1,f+3)` and `(cx+1,f+3)` to `blackstone` for the non-cage dormers. Rail: `iron_bars` along Z3 for all of each dormer width except the cage one (already) and a black `polished_blackstone_slab` ledge row at `z=3` under the rail (y f). Do not narrow the cage corridor (opening X14-16 stays).

### 6. East side: too low, no fire escape (M)
- Real: `zib_1424` (long brown/brick wall along the whole east side from Z9 to Z25; one block protrudes east at about Z13-17 with a black slate cap and two vertical black windows: `zib_1422` right edge), `wiki_R` (black fire-escape stairs with iron rails on two landings on the wall east of the NE slate), tall brick wall.
- Ours: `east()` houses 26-29 h5 only at Z11-13 and 21-23, 1-wide wall x29 Z14-20.
- Fix: raise `b.house(26,11,29,13,5,...)` and `(26,21,29,23,5,...)` to h7, make the x29 wall (Z14-20) h7 and 2 wide (X28-29), add black slate cap `b.box(27,14,29,16,9,"bricks","polished_blackstone_bricks")` with two `black_concrete` windows 1 x 2 on its west face. Fire escape: `polished_blackstone_brick_stairs[facing=south]` flight X28, Z8..13 rising 1 per block from h5 to h10, landing slab at (28,7) with `iron_bars` along x27 (rail side); plus a second landing at Z14-15 h7. It is an extra route, so playability only improves.

### 7. NE wood deck and green planter (M)
- Real: `zib_1424` crop at (1090-1230, 350-560): `spruce_planks` floor under/behind the two NE red roofs plus a leaf planter at their east end; `zib_1422`.
- Ours: `north()` NE red houses (23-25,6-8) and (25-28,9-10) have no deck. Fix: `p.fill(26,top(1),6,28,top(1),8,"spruce_planks")` plus `b.planter(28,6,28,6)`; mark hg 1 (keep clear of chimney at (21,9)). Skipped last time; M.

### 8. Slate corners (M)
- Real width: NW slate about 6-7 wide (X0-6), NE about 5-6 (X24-29), with a 2 x 4 black planter box with red/yellow flowers on the facade side of each (`zib_1422` (340-420, 240-400 crop), `zib_1424`). Ours 5 and 4 wide.
- Fix: widen `north()` slate loops to `x<=5` (west) and `x>=25` (east) only if the facade walk X5.. stays reachable: the facade box starts at X5, so widen only to X5 at Z0..Z3 (merge with the h8 walkway, ok) and keep Z4-7 at X<=4. Add `polished_blackstone` planter 2 x 3 at (5-6,6-8) top h1 with `potted_red_tulip`: low priority.

### 9. Spire cap and base (M)
- Real: `wiki_L` right: the cap over the brick base overhangs by 1 on every side (two-layer dark cap), base has barred windows only; shaft is dark grey 2 x 2, tip brick 2 x 2 with a small torch; zib_1424 shows the cap as a black 3 x 3 from above.
- Ours: `spire()` cap `gray_concrete` flush with the 4 x 4 base.
- Fix: after `b.box(13,17,16,20,6,...)` add `p.fill(12,top(6),16,17,top(6),21,"gray_concrete")` except cell (12,18) (ladder) and its cell above; use `black_concrete` for the cap ring if the shaft is changed. Shaft `gray_concrete` -> `black_concrete` (zib top-down is black, wiki dark charcoal). Unverified: the west ladder (12,18) is not visible in any frame; keep it (route).

### 10. Street surface specks (H, trivial)
- `street()`: remove the `andesite` every 17th cell. Real street is uniform light grey in 015821, 015829, wiki.

### 11. Red wedge awnings: still fewer (M)
- Real count around 16-18 red pieces (zib_1424); ours about 11. Real ones are attached to the tops of brick walls as 1 thick, 2 deep lips, often over a stone-brick block (`wiki_L` bottom, `wiki_R`).
- Add `dress` eaves (fields `eaves` of `b.house`) on: grey building (5-10,17-21) `"e"` (x11, ladder is at (11,19): skip z19, `free()` already handles it), striped house (0-4,11-15) `"e"` (x5 has ladder (5,11): ok), east houses `"w"` for (26,11,29,13) at (25,11..13) but ladder at (25,12) is already marked -1, tower T1 `"s"`. Never above a ladder or in front of a 3-high doorway.

### 12. Striped awning house shape (M)
- Real: plain rectangle about 5 x 7, stripes run along X per Z row, roof is a sloped awning (stairs rising toward the wall: `wiki_R`).
- Ours: L-shaped (3 wide for Z8-10, 5 wide Z11-15) flat. Fix `west()`: `b.house(0,8,4,14,6,...)` one rectangle, stripe loop Z8-14; optional: roof `red_concrete`/`white_concrete` stairs facing west.

### 13. Window and band details (M)
- Real: windows have `oak_leaves` on both sides (`wiki_R` house at bottom-left, 015805 left wall), 1 x 2 openings recessed 1 deep, a SECOND white perforated band (white_concrete with dots) on tall towers about 3 blocks below the first (`wiki_L`). Many walls have 2 x 3 dark windows on the big east wall (`zib_1419`).
- Ours: `dress()` uses flat `black_concrete` windows and one band. Add leaves: for `win` houses place `oak_leaves[persistent=true]` at both sides of each 1 x 2 window on the street-facing face only.

### 14. Cage geometry and start (structural, decision needed, do not auto-fix)
- Real: the sky-wall cage window is a floating picture frame about 14 wide x 8 high with its bottom edge above the dormer gable tops (015717, 015710, zib_1415); the green sill under it is `green` cut copper; the interior (zib_1412) is red wool walls, spruce stairs furniture, brick skirt, lantern on chains, oak/birch floor. The runners' starting positions in 015757 / 015802 are INSIDE the purple (team colour) facade windows at street side, with a white sill, not behind the dormer.
- Ours: `new Cage(M+CX, top(WALK)+1, M-1, ...)` floor at the walkway, window frame (`frame()` dy -4..6) wrapped around the middle dormer; south cage opens on the low deck.
- Fix options: (a) leave (gameplay works), (b) raise both frames 6 blocks and make the cage door a drop. Not recommended without the owner; it touches `Cage` (shared).

### 15. Team colours (M)
- Real: the three facade frames, the south porch and the checker rim of the sky box change with team colours (purple frames + pink porch in zib; purple porch in 015710; green frames in 015941/020033; orange/white checker in 015802; purple/white ceiling in 015705). Ours is fixed purple, pink, lime/white.
- Fix: parameterize in `generate()` later; low priority.

### 16. Sky box and wall details (L)
- Wall is a textured turquoise (zib_1415) / blue in MCC; ours flat `light_blue_concrete`. `light_blue_concrete_powder` gives the noisy texture (check colour in the live client first).
- Real has a yellow diagonal strip on the west/north wall (015705, 015710, wiki top-left) and tall slim clouds; ours has none of the yellow. Skip.
- The ceiling in MCC is a checker plane, ours only the rim plus barrier roof. Low.

### 17. Minor props (L)
- Chimneys: real 3 high with a red slab platform on small brick towers and grey vent pipes (wiki top-left); ours 2 brick + grey cap, fine.
- Grey-green stone steps (`wiki_L` bottom, `wiki_R`) are a paler green than `stone_bricks`: try `mossy_stone_bricks` for steps at (12,11..14) and (18..21,25..26).
- NW slate planter (item 8), west-side leaf planters at (0-2,23-24) next to the orange roofs: `b.planter(0,23,1,24)`.

## 3. Playability notes
- Every fix above keeps the cages and the north/south exits untouched. After items 2, 3 (posts), 4, 6 and 7 run `cd game-plugins/ParkourTag && OUT=target/offline_uj2 sh tools/render.sh urbanjungle` and require: 0 traps, both cage-to-cage routes below 25 moves, no new unreachable cells in the play area except chimney caps and spire tip.
- New heights: hat body 9 + tiers, tower T2 10, east wall 7-9; ladders must reach each new top (use `b.ladder(x,z,h,facing)` with the new h).
- Do not edit `Cage`, `Painter`, `containment()`.

## Pass 3 2026-12-04 (only UrbanJungleMap.java edited; backup in scratchpad uj_pass2)
Sheet: `previews/urbanjungle_v3_compare.png` (real left, ours right; own cameras via `SkyBattle/tools/render_persp.py`, origin `0 0 -5`, framing approximate; the audit2 camera settings were not recorded anywhere).
Route check (`OUT=target/offline_uj3`): 0 traps, cage A -> B 20 moves, B -> A 26 (was 20 / 27), 1327/1336 play-area cells reachable (unreachable: chimney caps, spire tip, 3 gray cap bits, as before). Standable cells 1792 (was 1710).
- 1 South end: done. Deck top light grey, barrels deleted, brown facade painted left and right of the cage frame (X5-8, X22-25) with a 2 x 3 dark window each, flat 5-wide trees moved to X2 and X28. Cage / porch untouched. The "3 windows behind the porch" variant is still the owner decision (item 14).
- 2 SW: done. Low stepped brick block X3-7 Z26-30 (h1/2/3) with spruce deck and moss planter, white + red cubes, T1 X9-11 Z28-30 h11 (2 slits, ladder at (8,29)), T2 X4-6 Z31-33 h10 with stepped brick cap (ladder (7,32)). Block narrowed to X3-7 (audit coordinates overlapped T2 and the T1 ladder).
- 3 Orange to red: done. Kiosks A, B, C and the two west kiosks are red awnings on posts (new `B.awning`: brick back wall, 2 front posts, open below) with a thin orange west lip; NW triple stays orange. Skipped: wedge/stair profile.
- 4 Hat roof body h9 + brick tiers h10/h11/h12, spruce ledge at h5 (no fence), ladder to h10; SE tower h10; east houses and wall h9. Done. 
- 5 Dormers: done (7-wide crown, arched opening, black ledge at Z3). Rail unchanged.
- 6 East: raised, black slate cap Z14-16 (h10) and dark windows; fire escape SKIPPED (no room, x29 is the last pit column).
- 7 NE wood deck: done in reduced form (X26-28 Z8 + planter (29,8), slate occupies Z6-7).
- 8 Slate corners: widened to X5 / X25 at Z0-2 only. Planter box skipped.
- 9 Spire: black shaft, black cap ring overhang (ladder cells left open). Done.
- 10 Andesite specks removed. 11 Eaves added (grey building east, east houses west, T1 south). 12 Striped house is one 5 x 7 rectangle (NW orange awning shifted to X5-7, crates to X8). 13 Leaves beside ground windows and second perforated band on towers h>=9. 17 Mossy stone-brick steps, planter (0-1,23-24).
- 14 cage geometry, 15 team colours (needs Cage/outside file), 16 sky box: skipped as instructed.
