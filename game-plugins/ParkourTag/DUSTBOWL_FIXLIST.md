# Dustbowl fix list (audit 2026-12-04, audit only, no code changed)

Reference folders (abbreviated): `PT2` = research/mcc_archive/parkour_tag/pt-2/frames, `PT3` = .../pt-3/frames, `WIKI` = research/mcc_archive/source_hunt/src-4/images/wiki/parkour_tag.
Our code: `src/main/java/com/mcm/games/parkourtag/map/DustbowlMap.java` (466 lines).
Side-by-side sheet: `previews/dustbowl_audit_compare.png` (real left, ours right). Fresh renders of current code: `previews/dustbowl_top.png`, `dustbowl_iso_a0.png`, `dustbowl_iso_a2.png`, `dustbowl_audit_pit_a1.png`, `dustbowl_audit_pit_a3.png`.
Note: `PT3/u21_0344_dustbowl_stadium_stands.jpg` is NOT the Dustbowl (it is the MCC swimming-pool arena). Ignore it.

## 1. Verdict

Roughly 40% of the way there. The skeleton (N: scaffold / kiosk / lounge, W louver, E dark platform, centre gate, toy-block stacks, S mirrors) matches the real map's landmarks, but it looks wrong for these reasons:
- It is a point-mirrored, tidy, sparse map. The real one is a dense clutter of small things (white vent posts, oak crates, chains, sunken mud pits, stepped ramps). The 2026-11-30 audit deleted exactly those props as "clutter", and they are what the real map's parkour is made of.
- The whole stadium and pit rim are wrong. Ours is a rainbow-wool bowl inside a square black box with a red and a yellow slab. The real one is a grey/white stadium with sky-blue glass, a teal chamfered pit rim and black stepped inner stands.
- The cages and entrance gates are missing.

Recommendation: do a rewrite of `generate()` and the structure methods, but keep the helpers (`col`, `Painter`, `Cage`, `text`, `stairCells`, the `containment` method). Patching item by item will not change the overall impression; the order below is a rebuild order. Do items 1-6 first, since they change the look the most. Do not trust the old route-checker "20 moves" balance as proof of quality. Re-run `tools/render.sh dustbowl` after each item and compare against `022632`.

## 2. Measured layout of the real map (approximate, plus or minus 3 blocks)

Orientation: north (N) = commentary-booth end, west (W) = PARKOUR TAG billboard, east (E) = MCC logo. Measured from `PT2/022632_dustbowl_aerial_overview.jpg` and `022640` (N at top, W left), cross-checked with `022412` (true top-down, rotated about 40 degrees), `WIKI/dustbowl_wiki_render.png` and `PT3/u21_0327`, `u21_0335`.

Scale: the orange kiosk is about 6x6 blocks (`022412`). The pit is about 32 wide at kiosk level. That matches our W=32. The length is longer than wide in `022632`: probably 38-44, but this cannot be measured exactly. Keep 32 wide. Try D=40 only if the layout below does not fit in 36.

Pit levels (standing height above street, h):
- Street h0 = red/orange terracotta.
- Mud pits at h-1 (items 4 and 5).
- Rim ledge (teal) at about h3.
- Roofs h4-6.
- Gate core at about h8.
- Pit wall is about 9 high (black, with blue and white bands and green arrows).

Zone table (x = 0 west to 1 east, z = 0 north to 1 south, fractions of the pit):

| Zone | Where | What it really is (reference) |
|---|---|---|
| N-W "shop" | x 0.2-0.4, z 0.03-0.2 | Black-brick frame building, multi-bay lattice of black beams with yellow/black chevron fascia on top. Inside: yellow walls, black/white checker floor, iron-bar windows, oak crates, blue screen sign (`022508`, `022320`, `022412` top centre, `022640`) |
| N orange kiosk | x 0.55-0.75, z 0.03-0.2 | Orange terracotta box with iron-bar window, white trim, interior white floor and white stairs. **It is the runner start room** (`022312` "Starting in 2" seen through its bars) |
| N-E lounge | x 0.8-0.95, z 0.03-0.25 | Dark block with purple strip, teal edge, yellow/white bed on the roof (`022412` right, `022456`) |
| W louver | x 0.03-0.17, z 0.3-0.7 | Long white/black zebra building, ladder and steps on its east face (`022412` left, `022640`) |
| E platform | x 0.8-0.95, z 0.3-0.7 | Big dark roof with light-blue squares and a purple strip (`022412` right, `022632`) |
| Centre gate | x 0.38-0.62, z 0.35-0.65 | Black-brick mass, h8, eyes and teeth on both end faces (`WIKI` render, `u21_0327`, `u21_0335`). A passage of "ice" through it at street level (`u21_0339`: 3-wide ice channel between light stone-brick walls) |
| Toy stacks | W side z 0.5-0.85 and E side z 0.2-0.5 | 2x2 purple / blue / magenta / cyan wool stacks h1-h6, winding (`022328`, `WIKI` render, `022412`) |
| Stone-brick pillars | around the gate | 1x1 light stone-brick pillars h3-5, linked by long diagonal chains, with white vent blocks at the chain ends (`u21_0327`, `0331`, `0335`, `0342`) |
| S area | z 0.75-0.97 | 4-6 white-vent posts, oak crates, sunken mud pit with terracotta steps (`022632` bottom, `022828`, `0331`) |
| Entrances | N and S wall centre | Black arch gate with red columns, blue-concrete stairs down to the street. Hunter cage sits above (`022440`, `022444`, `022608`, `022648` top, `0335` top-left) |
| Hedges | on the stand ledge along W and N | 3-4 leaf-block planters (`022412` left and top, `022648`) |

Surroundings (`022632`, `022648`, `022416`, `022220`, `022304`, `022440`):
- Pit rim: a teal band with stepped, chamfered corners, then black stepped inner stands with white railing.
- Stadium: light-grey/white concrete, sky-blue glass "windows" and bands, red/white checker stands with small green mascot heads, navy/blue stripes.
- Booth: checker floor, wood bar, red door. It doubles as the hunter-select lounge (`022304`, `022608`).
- The billboard sits on a blue field (not red), and the MCC logo on a yellow/orange field.

## 3. Fix list (most important first)

1. **Stadium and pit surround (`stands()`, lines ~143-191, and the colours in `enclosure()`)**
   - Wrong: rainbow wool seats, red billboard slab, plain white box wall, brick pillars sticking up. Refs: `022632`, `022648`, `022220`, `022440`.
   - Fix: replace seat colours with `red_concrete` / `white_concrete` checker (`(x+z)&1`), keep only 2-3 other colours as sparse "spectator head" dots (lime, yellow, purple wool, 1 block each). Make the outer wall `light_gray_concrete` / `smooth_stone`. Add a sky-blue band every 3rd row of the back wall (`light_blue_stained_glass` or `light_blue_concrete`) and a `blue_concrete` stripe. Change the billboard field from `red_concrete` to `blue_concrete` with `white_concrete` letters (keep the `p.text` calls). Keep MCC logo yellow. Delete the 4 brick corner pillars (`cols` array) unless a ref shows them (only the wiki render shows red-brick pillars at the top edge, so keep them but shorter and outside the ring).
2. **Pit rim shape (`rim()`, `enclosure()`)**
   - Wrong: perfect rectangle. Real rim has stepped chamfered corners (`022412`, `022648`, `022632`).
   - Fix: in `rim()` skip the 3x3 corner cells and add a diagonal staircase of cells (x=0..2, z=2..0). Fill the cut-off corner cells with `BRICK` up to `top(RIM)` so the playable area is a chamfered rectangle. Add a second ring one block inside the stands made of `deepslate_tiles` steps with `iron_bars` railing on top (black stepped inner stands). Do the same chamfer in `containment`.
3. **Sunken mud pits and stepped ramps (`street()`)**
   - Wrong: street is flat, and the "mud" is just a recoloured surface. Real has 1-2-deep pits with terracotta stairs (`u21_0335` right, `u21_0331` bottom, `022828`, `u21_0342`).
   - Fix: carve 3 pits: (x 12-15, z 27-31), (x 18-21, z 4-8), (x 7-9, z 14-17). Pit floor is `packed_mud` at Y0-1 (remove street block above it, fill walls with air). Add `red_terracotta[...]` style steps: use `terracotta` blocks one row each from floor to street on two sides, so runners can climb out ("ramps back up"). Remove the painted `worn` mud pattern in `street()`; keep `terracotta` for the rest.
4. **White vent posts (new method `ventPosts(p)`, called from `generate()`)**
   - Missing: `022632` bottom, `022828`, `0331`, `0335`, `0327`: 1x1 `polished_blackstone` posts h2-3 topped with a `smooth_quartz` block with black dots (use the dice-dot look: `quartz_block` with `polished_blackstone_button` is wrong; just use `smooth_quartz` and set the 4 side-hole look with one `iron_bars` on each face is NOT in ref, so keep it plain quartz).
   - Place at: (5,19), (9,32), (14,33), (22,32), (26,31), (12,4), (20,10). Heights alternate h2 and h3. These are the real mid-height stepping stones.
5. **Chains and stone-brick pillars (`chainPillars()`)**
   - Wrong: 4 short pillars with 3 chain blocks. Real: tall (h3-h5) light stone-brick 1x1 pillars with long diagonal chains between them and quartz/vent caps (`u21_0335`, `u21_0331`, `u21_0342`).
   - Fix: make pillars h3, h4, h5 (not h1-h4), 2-3 block gaps apart. Chain runs: `chain[axis=x]` / `chain[axis=z]` between pillars at their top heights minus 1, 3-5 blocks long, not 1. Put a `smooth_quartz` cap on each pillar. Keep them on both sides of the gate (about 6 per side).
6. **Cages and entrance gates (`cageSteps()`, `generate()`, `Cage` usage)**
   - Wrong: bare cage on the rim with 3-wide blue steps. Refs: `022440`, `022444`, `022608`, `0335` (top-left).
   - Fix: at both N and S centre (ax 14-18), build two black-brick pillars (`polished_blackstone_bricks`) flanking the stairs, 5 high, with a 1-high lintel across at the top, and 2-wide `red_concrete` columns on the outside (N gate: red; the S gate in `022648` is not visible, so use red as well). Keep `blue_concrete` stairs (CX-1..CX+1). Set the cage glass colour per team in the glass-handling code (it is currently neutral), tint teal for the hunter (`022440`).
   - Runner start: real runners start inside the orange kiosk (`022312`, `022316`). Add a spawn point list for the kiosk interior (6x6, floor at Y0) and use `iron_bars` for its window facing the pit. The rest of the game logic (`Cage`) is outside this audit; flag it to the owner.
7. **Kiosk interior (`kiosk()`)**
   - Wrong: hollow with only a barrel and 2 lamps. Real: white floor with white stairs inside (`WIKI` render bottom-left, `022312`).
   - Fix: floor `white_concrete`, add a `quartz_stairs[facing=east]` flight up to a 2nd floor at h3 (the existing `white_terracotta` band at `top(3)` is the right height). Keep orange walls, iron bars, ladder.
8. **NW shop (`plankTower()` + `chevronScaffold()`)**
   - Wrong: two unrelated blocks (a plank tower and a flat deck on 4 posts). Real: one black-brick lattice building with yellow/black chevron fascia, yellow interior, checker floor, crates inside (`022508`, `022320`, `022412` top).
   - Fix: merge into one building at x 6-13, z 1-6: 4 corner posts of `polished_blackstone_bricks` h5 and beams along the top; walls 2 high at the bottom only; interior floor alternating `white_concrete` / `black_concrete`; 2-3 `oak_planks` crates inside; `yellow_concrete` on the inner wall and `iron_bars` windows. Keep the h5 roof deck.
9. **Gate (`centralGate()`)**
   - Close to real (`WIKI`, `u21_0327`), but the arch is only 2 wide and the arms are solid. Real: a black frame with a 3-wide ice channel. Fix: widen the ice arch (`p.clear`) to 3 wide (az 16..18) with `packed_ice`, put `light_gray` stone-brick walls on both sides (`u21_0339`), and keep the eyes (white blocks) and teeth.
10. **Walls (`enclosure()`)**
   - Real W wall: wide white/black zebra bands with green arrows on white; N/S walls: blue stripe over dark grey, with a red column and black arch at the centre (`u21_0335`, `022648`). Small black "camera" discs are dotted across (`022316`, `u21_0335`). Ours: single white band. Fix: alternate `white_concrete` and `black_concrete` rows (2 high each) on W/E walls, add 6-8 single `black_concrete` blocks with one `white_concrete` dot (camera). Keep the green arrows.
11. **Hedges**: add 3 `oak_leaves[persistent=true]` blocks in a row on the stand ledge at W side (x -3, z 6-8, 12-14, 18-20, y Y0+10) and 3 at the N side (`022412`, `022648`).
12. **Remove things that are not in the real map**:
   - the 2-tone "lime chevron" arrows on both N/S walls are right, but the white rim block course (`rim()` BRICK + TEAL ring is right), so keep that;
   - the 4 orange `barrel`/`ladder` combos inside the kiosk are not seen, so remove the barrel;
   - the oak "high line" beam at h7 (`highLine()`) is not visible in any reference. Delete it, or accept it as house gameplay (owner decision);
   - the "teal tower" and "red lounge" in the S half are not seen in any frame; the closest real element (`022412` bottom right) is a dark block with teal edging. Keep them only as plain dark blocks with a teal edge.
13. **Footprint**: leave 32x36 until items 1-11 are done. Then, if the layout feels cramped, enlarge D to 40 and move the S group down; do not shrink further.

## 4. Comparison images
- `previews/dustbowl_audit_compare.png` (4 pairs: real vs ours)
- `previews/dustbowl_audit_pit_a1.png`, `previews/dustbowl_audit_pit_a3.png`, `previews/dustbowl_top.png`, `previews/dustbowl_iso_a0.png`, `previews/dustbowl_iso_a2.png`

## Confidence notes
- Landmark positions are measured by eye from oblique frames (no orthographic top-down exists): plus or minus 3 blocks. Exact length D is unknown.
- Runner/hunter start positions (item 6) are inferred from frames `022312`, `022440`, `022608`; the opposing team's side is not shown.

## Rewrite 2026-12-04

`DustbowlMap.java` rewritten (backup of the old file in the session scratchpad as `DustbowlMap.java.bak`). Pit stays 32 x 36 (fix list item 13: only go to 40 if cramped; it is not). `Y0` is now 2 so the mud pits can be two blocks deep. Helpers `col`, `Painter`, `Cage`, `text`, `stairCells`, `mx/mz` and the `containment` idea are kept; the public API (`PtMap`, `Maps`) is unchanged.

Done per item:
1. Stadium: light-grey back wall with sky-blue glass bands and a blue stripe; red/white concrete checker seats with sparse lime/yellow/purple head dots; billboard is now a blue field with white letters; MCC logo stays yellow; booth kept (checker floor, wood bar, red/white awning); red brick corner pillars kept, shorter and outside the seats.
2. Rim: teal ledge with 3x3 chamfered corners (diagonal staircase), black stepped inner stands (deepslate tiles / polished deepslate) with iron-bar railing; seats and stands follow the chamfer via an octagonal distance function. Containment follows the same shape.
3. Three terracotta/mud pits (2 deep, packed mud floor, terracotta steps back up). The old painted mud pattern is gone.
4. Vent posts: 5 crate -> h2 post -> h3 post runs (smooth quartz caps), so every post is reachable; plus loose oak crates. Positions differ from the fix list because the old ones sat on the louver and toy stacks.
5. Chain pillars: stone-brick 1x1 pillars h1..h5 with quartz caps, chains in the gaps (only from h3 up so they never hit a head), one run per side up to the gate arms.
6. Entrances: black-brick arch (pillars + lintel, 7 high) with red columns and blue stairs at both cage doors. Cage glass colours and the runner-start spawn inside the kiosk were NOT done: `Cage` is a fixed record and spawning lives in game code outside this task. The kiosk is built as the start room (white floor, quartz stairs to a 2nd floor, iron-bar window on the pit side, doors, ladder); moving the runner spawn into it needs a game-side change (owner decision).
7. Kiosk interior: white floor + stairs + 2nd floor at h3, barrel removed.
8. NW shop merged into one black-brick lattice building (posts, beams, yellow back wall, checker floor, crates, iron-bar windows, yellow/black chevron fascia, one open roof bay, toy steps up).
9. Gate: 3-wide ice channel between light stone-brick walls; eyes and teeth kept.
10. Walls: W/E black + white zebra bands with green arrows, N/S blue stripe, light-grey camera dots.
11. Hedges: 9 leaf blocks on the W ledge, 6 on the N ledge.
12. Removed: oak high line, teal tower, red lounge, dice house, ice-rink pavilion (none in any reference). Added a plain dark teal-edged block in the SE with teal steps.

Skipped: cage glass tint; exact 2-high-deep terracotta ramps of the real pits (pits are 2 deep with 1 step); small black camera discs are a single light block, not a disc.

Route checks (`tools/render.sh dustbowl`, plus a scratch copy of PtPreview that also counts leaks and 2-high head-hitters):
- cage A -> cage B 20 moves, B -> A 20 moves; traps 0; roof-only route 24 moves.
- reachable from either cage: 1302 cells; play area 1266/1280 standable cells reachable.
- leaks (reachable outside the play box, excluding the cages): 0; 2-high head-hitters in the play box: 0.
- Unreachable: 14 cells, all on the top of the two entrance arches (lintel and red columns, feet y10). Decorative, not walkable in practice, not a trap.
- Build: `mvn -o -q package` clean, `target/McmParkourTag.jar` (not copied to the server).
- Not run: the tick-level physics pass from AUDIT_dustbowl.md (its scratch tools are gone), so jump feasibility is the grid model only. New jumps are 1-gap and up 1 (same rule as the old map).

Previews: `previews/dustbowl_v2_top.png`, `dustbowl_v2_iso_a0.png`, `dustbowl_v2_iso_a2.png`, `dustbowl_v2_pit_a1.png`, `dustbowl_v2_pit_a3.png` (pit cut-aways), `dustbowl_v2_compare.png` (real left, ours right, same 4 pairs as the audit sheet).

## Pass 2 2026-12-04

Backups: scratchpad `pass2_backup/` (DustbowlMap, Cage, PtMap, ParkourTagGame, PtPreview).

Changes:
1. Runner start in the kiosk. `Cage` got an optional 8th component `Custom(door, carpet, sign, spawns)` (null = the old standard cage; the 7-arg constructor is kept, so Stadium/Factory/UrbanJungle/LegacyArena are unchanged). With `Custom` set, `Cage.build` draws nothing (the map builds the room), `doorCells/carpetCells/signPos/slot` come from the map, and there are no glass cells. `ParkourTagGame.setDoor` paints iron bars instead of the coloured glass door for such cages (cleared at round start as before; the 5-4-3 colour countdown on the door is lost for Dustbowl only). Pairing, hunter pick, carpet, sign, respawn (`padSpot`) logic is untouched. Dustbowl: cage A = NE kiosk (door 2 wide x 3 high on the south face), cage B = point-mirrored SW kiosk (new, the real B start is not in any frame). Kiosk: white floor, quartz stairs up to a white 2nd floor, iron-bar window, lamp in the wall, "Select Hunter" sign inside on the east/west wall.
2. Cage glass tint: standard cages are already tinted per team by the game; the kiosks have bars, no glass.
3. Shop: black-brick lattice (posts every 3rd block, bars between), yellow lining on the back wall, checker floor, grey stone-brick counter, 2-high crate stack with white vent box, blue screen in a black frame, white awning, chevron fascia kept.
4. Mud pits: `Y0` is now 3; pits are stepped by ring (terracotta step 1 below the street, next ring 2 below, packed-mud floor 3 below). South pit 5x5 with 3 levels, NW 4x5 and W 4x3 with 2 levels. The SW pit moved because the mirrored kiosk sits there; the old SW vent run was removed.
5. Mascots: lime/yellow/light-blue/magenta concrete block heads on the first 5 seat rows (block approximation).

Route checks (`OUT=target/offline_db sh tools/render.sh dustbowl`, plus the leak scratch copy): cage A -> B 15 moves, B -> A 15; traps 0; leaks 0; 2-high head-hitters 0 (a lamp over the platform caused 2, moved into the wall); 1267/1282 play cells reachable (15 unreachable: arch lintels and red columns, decorative). Reachable from the kiosk spawn. Build `mvn -o -q package` clean.

Still different / not matched: shop interior is not visible in the iso renders (roof closed); mascots are plain coloured blocks, not faces; kiosk door has no countdown colours; B-side start room is invented as a mirror; camera discs are single light blocks; stands, billboard letters and pit footprint are unchanged from the rewrite; tick-level jump physics not re-run.

Previews: `previews/dustbowl_v3_compare.png`, `dustbowl_v3_closeup_kiosk_shop.png`, `dustbowl_v3_top.png`, `dustbowl_v3_iso_a0/a2.png`, `dustbowl_v3_pit_a0..a3.png`.
