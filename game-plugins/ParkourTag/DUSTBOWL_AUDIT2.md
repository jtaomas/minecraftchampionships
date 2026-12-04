# Dustbowl audit 2 (2026-12-04, audit only, nothing edited)

Refs: `PT2` = research/mcc_archive/parkour_tag/pt-2/frames, `PT3` = .../pt-3/frames, `WIKI` = research/mcc_archive/source_hunt/src-4/images/wiki/parkour_tag/ParkourTag-Dustbowl.png.
Code: `src/main/java/com/mcm/games/parkourtag/map/DustbowlMap.java` (569 lines). Coordinates below are pit coords (ax = 0..31 west to east, az = 0..35 north to south, h = standing height above the street); world = pit + M (12).
Sheet: `previews/dustbowl_audit2_compare.png` (real left, ours right, 6 rows: 022412, 022632, 022640, wiki render, u21_0327, 022312). Extra renders: `previews/dustbowl_audit2_A..G.png` (perspective), `dustbowl_audit2_pit_a0..a3.png` (iso). Perspective renders are approximate cameras, so compare structure, not framing. Row 5 (u21_0327) reuses ours D; row 6 is poor because the bars render as glass.

## 1. Verdict

About 50% match overall: pit about 55%, stadium and surround about 40%, structures about 45%, props about 30%.

The big layout (N shop / kiosk / lounge, W louver, E dark platform, central black gate, purple/cyan toy stacks, chained stone-brick pillars, mud pits, red/black entrances, teal chamfered rim) is recognisable. What is still clearly different:

1. The stadium shell is a plain rectangular box with 4 invented red-brick corner towers, a flat slab billboard and a rectangular white booth. Real: round UFO-style booth with two vertical red MCC banners, X-lattice and sky-blue gaps, stepped diagonal corners.
2. The pit has about half the real prop density. Real is full of black-brick goal frames, white vent boxes on black plinths, barrels and crates. Ours has big empty street areas and a solid 8x12 gate mass.
3. Individual props are wrong: vent posts are plain quartz caps, kiosk and gate details differ, the shop is a different shape.
4. Wall faces are too white and flat. Real is black brick with slab ribbing and only partial white bands.

## 2. Differences, most important first

### 1. Commentary booth (DustbowlMap.furniture, lines 228-238)
- Ours: rectangular white-concrete box (20x6) with a checker floor, red/white awning and one flat red slab with horizontal "MCC".
- Real (022632, 022640, 022440 top, 022304): a round/octagonal disc platform with a red/white checker rim (UFO shape), a glass-fronted pod with wood bar and red door, grey X-lattice braces fanning out to the stand corners, and two tall red banners with letters stacked vertically ("M C C" top to bottom) on a blue/white tower with a window grid above.
- Fix: build the booth as an octagonal ring of radius ~7 at by = Y0+18: outer ring red/white concrete alternating, inner checker. Replace the red slab with two 3-wide x 14-high `red_concrete` banners at bx0+3 and bx1-3, each with the letters M, C, C stacked vertically in `white_concrete`. Add a 3x3 window grid of `black_concrete` / `white_concrete` above them. Add `light_gray_concrete` diagonal braces from the booth to the stand corners.

### 2. Stadium envelope (surround(), backWall(), furniture())
- Ours: axis-aligned square ring, back wall 11 high, corner pillars, freestanding billboard slab (blue, 18 high) standing above the wall with letters on one face. In every ours render (B, C, `dustbowl_iso_a0`) the billboard and the MCC board are huge tilted-looking slabs sticking out above the wall.
- Real (022632, 022640, 022220): the PARKOUR TAG and MCC lettering is part of the stepped stand surface on the W and E stands (large white block letters, 2-3 blocks thick, stair-stepped with the seats), over a blue / yellow field laid on the stand slope. The back walls are tall light-grey concrete with big sky-blue panes, and the corners are cut diagonally with checker stands.
- Fix: delete the 4 `cols` (red brick pillars): they are invented. The red columns in the wiki render are the N/S entrance columns inside the pit. Chamfer the stand ring corners by 8-10 blocks (reuse `oct()` with a larger cut). Move billboard and MCC onto the stand slope: lay the blue field onto the seat rows on the W side (x -12..-6, z 2..D-3), letters 1 block raised in `white_concrete`; same for yellow on the E side.

### 3. Orange kiosk position, shape and materials (kiosk(), lines 334-351)
- Ours: kiosk at ax 20-25 (centre 0.70 of the width), plain smooth `orange_terracotta`, white rim, 6x6, lamp, white 2nd floor over the west half.
- Real (022312, 022412, 0327, wiki): the kiosk is nearly centred at about 0.55 of the width (right of the shop, left of the lounge), textured brick-like orange walls, light-grey/white rim, hollow roof, a 1-wide x 2-high iron-bar window with white slabs under it and an oak-plank band above, a white floor with white stairs, and a black wall with camera disc on its east side.
- Fix: shift the kiosk west to ax 15-20 (and the mirror to ax 11-16) only if the N plaza gets re-spaced (see 4). Use `orange_terracotta` with a few `red_nether_bricks`-free brick texture: use `bricks`-pattern via alternating `orange_terracotta` / `orange_concrete_powder` rows. Make the window 1x2 `iron_bars` with a white `quartz_slab` sill and an `oak_planks` band across the top, and keep the 2-wide door on the south face.
- Also: the real start window (022312) looks onto the pit from about 3 high. Check the iron-bar window sits at feet+1..+2 (it does at Y0+4..5 only on the west half, so the standing player at the spawn sees only a wall). Add a bar window at feet height next to the spawn cells.

### 4. Shop is the wrong shape and wrong place (shop(), lines 280-320)
- Ours: a lattice 7x6x5 at ax 6-12, az 1-6, with iron-bar walls on the south side, open lattice posts, two-tone chevron fascia on the south edge, roof beams in a grid.
- Real (022508, 022320, 022412, 0327): the walls are solid black-brick, 2-3 thick, with a door gap; inside is bright yellow concrete, a black/white checker floor, a grey stone-brick counter with a white vent box on its corner, a stack of oak barrels (two columns, 2 high), and a blue screen in a black frame on the back wall; an iron-bar window looks onto a white-concrete roof sheet. The roof is a lattice of black beams with yellow/black hazard stripes on top (seen from above in 022412), not a fascia on the side.
- Fix: replace the open posts with solid `polished_blackstone_bricks` walls 2 thick on the W and S, keep a 2-wide door; barrels (use `barrel[facing=up]`) instead of two `oak_planks` stacks; put the yellow/black stripes on the roof beams (alternate `yellow_concrete` / `black_concrete` every 2 blocks on the top), not on the south fascia.

### 5. White vent posts / vent boxes (post(), ventPosts())
- Ours: `polished_blackstone` pillar with a `smooth_quartz` cap: plain white cube, 8 posts.
- Real (0335, 0331, wiki): a white 1x1 box with a 3x3 hole pattern (vent) set on top of a black 1-wide plinth, and on most the top has a hollow tray/cauldron look containing ice (light-blue). Many of them (at least 12 visible) stand in the N, W and S plazas, and the same vent-box block is also used as the cap of the stone-brick pillars and as counters in the shop.
- Fix: no vent block in vanilla; closest are `white_concrete` + `iron_bars` front faces or a `white_glazed_terracotta` side. Do this: plinth `polished_blackstone` (h-1), top `white_concrete`, then an `iron_bars` skirt on all 4 sides at the block below it so dots show. Alternatively use `white_terracotta` top with `light_blue_stained_glass` pane. Add at least 6 more posts in the real empty zones: N plaza (ax 14-17, az 8-11), W plaza (ax 6-8, az 8-12), S-centre (ax 12-14, az 30-33), SE (ax 20-23, az 24-26).

### 6. Black-brick goal frames (missing)
- Real (0335 left and centre, 0327 left, wiki left): at least 4 free-standing black-brick frames (2 posts 3-4 high + lintel, a white vent box on the lintel, teal steps beneath) form the main stepping route in the N half; they also act as doors.
- Ours: none (the only black frames are the shop and entrances).
- Fix: add a `frame(p, x, z, w, h)` helper: 2 `polished_blackstone_bricks` posts (w apart), lintel row on top, white-concrete cap, teal `cyan_concrete` step underneath. Place them at (ax 8, az 8), (ax 11, az 12), (ax 20, az 12), (ax 22, az 9). Check the route checker afterwards.

### 7. Central gate too big, and the arms are not real (centralGate(), lines 472-497)
- Ours: core 4x10x8 plus two arms (2x12x5 each) = a solid 8-wide x 12-long wall of black from the N rim to S. It reads in renders (B, D) as one flat monolith.
- Real (WIKI, 0327, 0335): a compact black-brick tower about 4 wide x 4 deep x 6 high with the face (white eyes at the top, white teeth under) on the street-facing end, a 1-wide black-brick pier beside it, and an arch 3 wide with ice floor and light stone-brick walls (0339). Around it are light stone-brick 1x1 pillars (h3-5) joined by long diagonal chains, plus a black-brick cross-beam (zigzag, wiki right).
- Fix: shrink arms to 1-wide piers (13 and 18) of length 6 and leave the rest as street; replace the 2 arms' top rows with open-air chain runs. Keep the ice arch and light stone-brick walls (already right).

### 8. Chain pillars and chains (chainPillars(), pillar())
- Ours: 5 pillars per side, 1-block chain pieces.
- Real (0327, 0335, 0331, 0342): about 6-8 tall pillars (h3-6) with long diagonal chains of 5-8 blocks, each with a white vent box or white slab as cap/landing, forming a diagonal route across the N-W street.
- Fix: lengthen the diagonal: add 2 more pillars each side (h5, h6), put chains in each gap using `chain[axis=x]` with stepped height (+1 every 2 blocks, since vanilla chains are straight, use a short vertical chain from the pillar top plus one horizontal each side). Replace the `smooth_quartz` cap with the vent-box recipe of item 5.

### 9. Entrances (gates(), lines 544-557)
- Ours: black-brick pillars + lintel with red columns outside, blue stairs, one cage per end.
- Real (022440, 022444, 0335 top-left, 0327 top): light stone-brick walls (grey-green, ice tint) flank the blue stairs, with a black frame and a red column standing 2 wide; the ladder is on the black wall; hunters come out of a teal-tinted cage above.
- Fix: replace the black side pillars (x 14, 18) with `stone_bricks` walls 2 wide x 4 high leaving the 3-wide stairs; keep the black lintel and the red columns.

### 10. Wall faces (surround(), lines 169-182)
- Ours: W/E walls are almost entirely white concrete with black bands and green arrows; N/S walls are blue stripe + dark grey.
- Real (022412 left, 0335 left, 0335 top, wiki top): W/E walls are black brick with horizontal slab ribs, with the white bands only in specific stripes; N/S walls are black brick with 2-3 stripes of blue and grey and red columns. Camera discs are black discs with a red dot (0335 left, 022316).
- Fix: fill the faces with `polished_blackstone_bricks` and `polished_blackstone_brick_slab` alternating rows; keep only 2 white stripes per wall; make camera discs `black_concrete` with a `red_concrete` centre.

### 11. Street texture (street())
- Ours: one flat `terracotta` fill.
- Real (every close frame): orange-red terracotta with patches and strips of darker brown (packed-mud look) and a few lighter patches, giving a worn look. Pit bottoms are dark brown.
- Fix: scatter `brown_terracotta` and `orange_terracotta` patches with a hash (about 15% each) over the `terracotta` field, using the same hash style as `seat()`.

### 12. Pit proportions (W=32, D=36)
- Ours: 32 x 36, almost square. Real (022632, 022640): the pit is clearly longer than wide: about 1.5x. Estimated 32 x 48, not measurable exactly.
- Fix: do not change until items 4-8 are done; then consider D=44 with the S block moved.

### 13. Seats and mascots (seat(), mascot())
- Ours: red/white checker, lime/yellow/magenta/light-blue concrete cubes; true mascots are the known gap.
- Real (022632, 022640 right): large red/white checker blocks only in some sectors; other sectors are plain grey/white diagonal, navy stripes, or yellow/orange wedges; small lime heads sit in the corner stands with black faces.
- Fix: add sectors: stand slices of 6-8 blocks alternating red/white checker, grey/white stripe and navy. Mascot heads: use `lime_concrete` with a `black_concrete` 2-dot pair on the front face (1x1 only the top block visible: use `creeper_head` or `player_head` rotated). Lower priority.

### 14. Kiosk B mirror (known)
- Real shows one kiosk only (022412, 022632). The SW mirror at ax 6-11, az 29-34 is invented. Keep it as the cage B start (owner decision), but make it look like a different building (e.g. the black-brick shop) to avoid an obvious copy.

### 15. East platform, louver, lounge
- East platform (eastPlatform()): real (022412 right, 022632) is a big dark roof with light-blue squares and a yellow/white bed sticking out of one end and a cyan edging strip on the west face. Ours has blue squares and a teal edge; the bed is on the lounge instead. Fix: move the white/yellow bed to the platform's north end roof. Low.
- Louver (louver()): real zebra roof runs the whole W side at about h4 with vertical white/black stripes on its east face. Ours has stripes on the top only; OK.
- Lounge (lounge()): real has a purple strip and teal edge: ours has these; the real is more to the centre (0.7-0.8 of width).

### 16. Toy stacks
- Real (wiki right, 022412): 2x2 blue/purple/magenta/cyan stacks up to h6, often with an oak belt of iron/vent. Ours has these; the real stacks are bigger (3x3 blue/purple at the right of the wiki frame) and more of them on the E street. Add 2 more 3x3 stacks at ax 24-26, az 14-19.

### 17. Unidentified real elements not in ours
- A brown brick + sandstone-window building at the NE (0335 top right). Could be the kiosk seen from behind. Ask owner to check; do not build.
- Teal 1-wide totem with oak-plank belt and eye (0335 centre). Ours has teal columns without belt/eye: add `oak_planks` ring and one `black_concrete` eye block.

## 3. What is already close (do not redo)
Teal chamfered rim, stepped black inner stands with iron-bar rail, mud pits 3-deep stepped, ice arch with light stone-brick walls, entrance red columns, blue stairs, hedges on the W/N ledges, red/white seat checker, blue billboard field.

## 4. Confidence
Layout fractions are measured by eye from oblique frames (about 3 blocks). Item 12 (length) is the least certain. No tick-level physics were run here.
