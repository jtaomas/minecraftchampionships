# Meltdown Laboratory room audit (2026-12-15)

Audit only: no game code, world or config was changed. Question from the owner: our rooms are (1) undecorated and boring
and (2) far too small compared with MCC's Meltdown Laboratory.

**Short answer:** (1) is right and is the bigger problem. (2) is only partly right. Our ordinary rooms are 27x27 inside
and 15 blocks tall. MCC's are about 28-34 across and 16-20 tall, so ours are 10-20% smaller, not "far" smaller. They
*feel* much smaller because:
- each one is a single flat, empty box with 70-85% bare floor;
- the doorways are oversized (5x4 against MCC's 3-4 wide);
- nothing uses the height (MCC rooms have a second level, sub-rooms, galleries and tall machines).

The one room that really is too small is the **Central Core**. It was cut from 45 to 35 wide today when the tunnels went
to 5 blocks. MCC's fan core is about 43-45 wide.

## Evidence

Reference frames (third-party, local reference only, never commit): copies of the ones this report relies on are in
`previews/audit_2026-12-15/refs/`. The originals live in `game-plugins/research/mcc_archive/meltdown/frames/`:
- `rules_*`: rule video, MCC 25;
- `lab_vod/*`: MCC 26 admin POV;
- `lab_yt/*`: MCC 30/31/34/35/BC/TCC player POVs;
- `lab_mcc27/*`: **new today**, MCC 27 admin POV, 01:32:00-01:40:10.

The sources are recorded in that archive's `REFERENCE_IMAGES.md`. Video used this run: 14.2 of the 20-minute budget.
6 of those minutes went on a clip that turned out to be the Bedrock 15th-anniversary map; no frames were kept from it.
All videos are deleted.

Our side: `Md15LabGen` (shell, grid, doors), `Md15LabRooms` (templates), `Md15CentralRoom` (today's core). New renders
are in `previews/audit_2026-12-15/`, compiled from the current source through `tools/LabPreview.java` and rendered
with `tools/render_preview.py`:

| Our render | Room |
|---|---|
| `ours_lab_top.png` | Whole lab, top view (copy of `previews/lab/lab_top.png`, current) |
| `ours_L03_iso.png`, `ours_L03_top.png` | Spawn room (North Entrance Lab) |
| `ours_L12_iso.png`, `ours_L12_top.png` | Outer ring room (Chemistry Lab) |
| `ours_L13_iso.png`, `ours_L25_iso.png` | Inner/outer ring rooms (Tank Hall, Storage Bay) |
| `ours_L22_iso.png`, `ours_L22_top.png` | Capture room |
| `ours_L23_iso.png` | Plus arm (Reactor Wing) |
| `ours_CORE_top.png` | Central core, top view (today's `Md15CentralRoom`) |

Today's core renders from the other agent are `previews/central_room_*.png`.

**How the sizes were estimated:**
- **Scale:** a player is 1.8 tall and 0.6 wide; coin crates and capture stacks are 1 block (stack 3x3x2); oak cover
  crates are 2x2 or 3x3.
- **Top-down frames:** these gave the most reliable widths. `rules_000025` is about 60 px per block at floor level,
  `013442` and `013421` about 25-50 px per block.
- **Facility Map (`rules_000113`):** it is schematic, but its gap-to-room ratio (about 0.16 of the pitch) is the same
  as ours (5 of 32).
- **Accuracy:** expect +-15% on any real dimension below.

**Floor coverage of our rooms**, measured from the dumps: the share of the 27x27 floor that has any block at
walking height. Doorway girders are counted, so the real figures are slightly lower.

| Room | Covered | 3+ blocks high |
|---|---|---|
| L03 spawn | 26% | 10% |
| L12 chem | 16% | 10% |
| L14 server | 19% | 15% |
| L13 tank | 17% | 11% |
| L25 store | 16% | 11% |
| L41 gen | 26% | 10% |
| L45 bio | 28% | 25% |
| L22 capture | 29% | 5% |
| L23 arm | 27% | 18% |

MCC rooms in `rules_000025`, `013421` and `013442` are roughly 50-70% covered. That counts partitions, raised walkways,
machines and tank rows.

## 1. Per room type

### 1a. Spawn rooms (10)

**Size (W x L x H)**
- MCC: room about 30 x 30 x 18-20. Tall hall, windows in the top third (`rules_000337`). Team entrance alcove about
  7 wide x 6 deep x 5 high, dark, door about 3 wide x 3 high (`013757`).
- Ours: 27 x 27 x 15, plus a 9 x 7 x 6 stub with a 5 x 4 glass door.

**Decoration and features**
- MCC:
  - a row of 7+ lime tanks (lime fluid, glass, black cap) on a raised ledge along a wall (`rules_000337`);
  - a white-railed balcony with grey stairs, about 4 up (`015505`);
  - navy brick upper walls with white window frames, orange girders floor to ceiling, a dark ceiling with grate panels;
  - cyan pipe meanders with quartz rings, big oak crates, a hazard-striped machine (`rules_000025`).
- Ours:
  - 8 tanks 5 high by the entrance and 6 along the back;
  - two 2-high blue platforms;
  - a 1-high cyan pipe meander and 5 crates;
  - flat banded walls (grey, light grey, blue stripe, white, light blue) with 4 small window panes on the entrance wall.

**Verdict:** **too plain, slightly too small, too low.** The ingredients are right (tanks, pipes, platforms), but there
is no second level, the walls and ceiling are flat, and the door is too big.

### 1b. Outer and inner ring rooms (12: CHEM, SERVER, TANK, STORE, GEN, BIO)

**Size (W x L x H)**
- MCC: about 28-34 x 28-34 x 16-20 (`rules_000025`, `013421`, `013200`, `013224`). They are subdivided:
  - partition walls and inner corridors 3 wide (`013345`);
  - sub-rooms such as a dark server floor with grates, or a pool;
  - raised walkways at about +4 to +6.
- Ours: 27 x 27 x 15, one open box.

**Decoration and features**
- MCC:
  - **Two storeys.** A lower white/grey panel band, a dark band, then a navy upper storey with white window niches, a
    light band and a dark coffered ceiling (`013200`, `013224`, `rules_000337`).
  - Orange girders on the wall at every door and also free-standing; an orange overhead pipe with lime glass inside
    (`013421`, `015459`).
  - Big machines 4-8 high: tank vats, consoles, hazard-striped boxes (`015526`, `rules_000025`).
  - Lime tank rows, cyan pipes, planters and leaves, a pool, stairs everywhere, and big oak crates 2x2 and 3x3x2
    (`015532`, `015705`).
  - The floor is stone-brick-like tiles.
- Ours:
  - one theme prop set per room (benches 2 high, racks 4 high, two 7-high tanks, crate stacks, a 5-high generator,
    terrariums 4 high);
  - flat banded walls with no window niches and no upper storey;
  - a grey light-panel roof at +15;
  - a smooth-stone floor with a 4-block light-grey seam grid, which reads as a tiled chessboard from above
    (`ours_lab_top.png`).

**Verdict:** **too plain, wrong layout, size close.** These rooms account for most of the "boring" impression: a big
open square of bare floor with knee-high props.

### 1c. Plus arms (4, Reactor Wings)

**Size (W x L x H)**
- MCC: same family as the ring rooms, about 30 x 30 x 16-20. They are locked at first; the map frames show nothing
  special about them.
- Ours: 27 x 27 x 15.

**Decoration and features**
- MCC: like the ring rooms; orange pipes overhead (`015459`).
- Ours: a 3x3 glowing conduit 15 long, 4 orange transformer boxes, overhead orange pipes, cyan wall pipes and 2
  consoles. This is our best-dressed ordinary room (`ours_L23_iso.png`).

**Verdict:** **too plain (less so), size close.**

### 1d. Capture rooms (4)

**Size (W x L x H)**
- MCC 26 variant: about 26-30 x 26-30, with a low coffered ceiling about 7-8 above the floor (`015647`, `015653`).
- MCC 27 variant ("greenhouse"): about 30 x 30, tall (12+), with wide stairs up to a balcony storey (`013457`).
- Ours: 27 x 27, ceiling at +8 (from version 3).

**Decoration and features**
- MCC 26:
  - the 3x3x2 stack on a dark 7x7 pad with white tiles;
  - stone-brick floor, diagonal red/orange and blue stripe murals;
  - big oak crates 2x2 and 3x3x2;
  - raised dark platforms with grey stairs, a window wall into the next room (`015705`, `mcctcc_000008`), dark
    pilasters.
- MCC 27:
  - trees and leaves, a mud/terracotta and grass floor;
  - a smaller checker pad, blue walls;
  - wide white stairs up to the balcony.
- Ours:
  - the same pad, stone bricks, stripe murals and coffered ceiling;
  - 4 corner platforms 2 high with glass rails;
  - 6 oak crates 1-2 high.

**Verdict:** **closest of all, size close, still a bit plain.** The 4 identical corner platforms and the big empty
ring round the pad read as a template. There are no partitions or window walls, and only one variant.

### 1e. Doors and tunnels

**Size (W x L x H)**
- MCC doorway: about 3-4 wide x 3-4 high. The shutter in `rules_000116` is about 4x4; the team entrance in `013757`
  is about 3x3. The frame is a 1-block orange surround with red alarm lamps at the top corners and a step up or down
  at the sill (`rules_000116`, `015517`).
- MCC tunnel: short, about 3-5 (`013442`, `015517`).
- Ours: 5 wide x 4 high. The tunnel is 5 long (owner choice, keep). Orange 2-block beams each side up to the roof, and
  lamps.

**Decoration and features**
- MCC: the shutter lowers from the lintel. The hazard-striped lintel shows on some doors (`013354`).
- Ours: a white corridor with a blue stripe and a sea-lantern ceiling; hazard sill stripes.

**Verdict:** **door too wide**, tunnels right. A 5-wide opening in a 27-wide wall takes up about 20% of the wall. That
makes the room look smaller and the walls emptier.

### 1f. Central Core

**Size (W x L x H)**
- MCC fan core (MCC 26/27/30/31/BC/TCC): about 41-45 inside x 41-45 x 25-30, with a gallery at about +7 to +8 and an
  upper storey above it. The pit is round, about 30-34 across. The hub is about 11 across; the blades are about 7 wide
  (`013715`, `013721`, `013736`, `mcc31_000048`, `015844`).
- Ours today: 33 inside (35 outer) x 33 x 29 (roof y93). The pit is an octagon about 26 across (pit distance 13). The
  deck is 11 across; the wings are 7 wide.

**Decoration and features:** see section 2.

**Verdict:** **too small (about 75% of the real width)**, otherwise close to the real core.

## 2. The Central Core built today vs the real fan core

Real frames: `013715_mcc27_lab_fan_core_pinwheel_blades_vents.jpg`, `013721_..._hub_gallery_windows.jpg`,
`013736_..._upper_storey_niches.jpg`, `lab_vod/015838`, `015844`, `lab_yt/mcc31_000048`. Ours:
`previews/central_room_iso.png`, `central_room_side.png`, `central_room_tunnel.png`,
`audit_2026-12-15/ours_CORE_top.png`.

The owner's three screenshots (`central_room_from_above`, `_from_tunnel`, `_side_crates`) are **not on disk**, so I
compared against the frames above.

**Matches:**
- Dark hub raised 1 above the blades, with a grey/white checker and squares, a quartz rim, stepped dark base and the
  3x3x2 stack in the middle (`013721`, `013736`).
- Navy stepped terraces from the floor down to the lava (`013715`: the pit edge is navy steps with white edges).
- White blades decked with rows of window panels and **orange heater vents**. `013715` shows exactly this: white decks
  with 3-4 window rows and 1x1 orange glowing squares.
- A gallery ring at about +7 with a white railing (`013721`, `013736`). Ours is at WALK+7 with white panes and a quartz
  cap.
- Navy upper storey with white niches and orange girders. Ours has the niches in `coreWall` and orange door girders,
  plus white pillars.
- A height of about 29 is in range.

**Does not match:**
1. **Width.** 35 outer / 33 inside against about 43-45. `Md15LabGen.WIDEN` went 8 -> 3 today to fit the 5-block
   tunnels, because the core's column/row offsets made a 45-wide core overlap the capture rooms' corners. So the core
   shrank as a side effect of the tunnel change.
2. **Wing layout.** Ours are 4 straight wings, each running from a door straight to the deck (a plus shape). MCC's
   blades are a **pinwheel**: each blade is offset to one side of the centre line, so the four blades spiral round the
   hub (`013715`, `rules_000122` for the older stool core, `lab_yt/mcc31_000024`). Players come in on the floor ring and
   walk round to a blade.
3. **Wing height.** Ours ramp up with quartz stairs to deck level over the lava, behind glass parapets. In MCC the blade
   tops sit at about floor level with low white rims. The hub is the only raised part. Glass parapets are not visible
   in the frames.
4. **Ice patches.** The packed/blue ice patches on our floor and balcony are not in any frame. The light-blue "ice"
   blocks in MCC frames are **frozen players** (1x2 ice blocks, see `015653`, `015705`). If the owner's screenshots
   showed ice, check whether those were frozen players before keeping the patches.
5. **Lower wall.** MCC's core lower storey has **large windows into the neighbouring rooms** (`013721`: blue glass
   panes about 5 wide x 4 high under the gallery). Ours is solid navy with pillars.
6. **Pit shape.** MCC's pit is round, ours is an octagon. Minor: it reads as round at 45, less so at 35.
7. **Columns.** MCC has white columns standing round the rim up to the roof (`mcc31_000046`, `013721`). Ours has 8
   quartz pillars flanking the wings on the terraces. That is close in spirit; placement differs.
8. **Ceiling.** MCC has a dark ceiling with light-grey girders (`013736`, `mcc31_000036`). Ours is stepped navy with a
   lamp grid. Acceptable.

## 3. Overall map scale

| | MCC Laboratory | Ours |
|---|---|---|
| Rooms | 31 in a 7x7 diamond (rows 1,5,7,5,7,5,1); 10 spawn, 4 capture, plus of 5 (`rules_000113`, `wiki_MD-Layout.png`) | 31, same layout (match) |
| Ordinary room | about 30 (28-34) wide inside, 16-20 tall, subdivided | 27 wide inside, 15 tall, open |
| Core | about 43-45 wide inside, 25-30 tall | 33 wide inside, 29 tall |
| Tunnel | short, about 3-5 | 5 (owner choice; keep) |
| Door | about 3-4 wide x 3-4 high | 5 x 4 |
| Pitch (room + tunnel) | about 35-38 | 32 |
| Footprint across, without entrance stubs | about 7 x 36 + core extra about 260 (+-15%) | 224 (x 3..226) |
| Footprint with entrance stubs | about 275 | about 238 |

Conclusion: ours is about 85% of MCC's scale overall. Most of the missing width is in the core (about 10 blocks) and
in each room (about 3 blocks). Tunnel length is not the problem.

## 4. Prioritised fixes

Each fix is marked **[cheap]** (parameters or the shared shell code) or **[template]** (new or rewritten room
templates). Template coordinates in `Md15LabRooms` are hard-coded for a 27x27 interior (1..27), so any room-size change
needs the templates redone or recentred.

### P1. Make the ordinary rooms busy and two-storey [template]

This is the main fix for "boring". It covers the 12 ring rooms and the 4 arms.

Targets per room:
- **Floor coverage 50-60%:** props plus partitions, against 16-29% today.
- **Two walkable levels:**
  - a walkway or balcony at WALK+5 (stand at +6), 3 wide, along at least 2 walls;
  - at least 2 stair runs up to it (stairs 2-3 wide; stone_brick_stairs or polished_andesite_stairs);
  - railings of white_stained_glass_pane or iron_bars, with quartz posts every 4.
- **One sub-room per room:** partition walls 1 thick and 4-5 high (white_concrete lower, gray_concrete cap), leaving
  3-wide inner corridors (`013345`, `013421`).
- **1-2 tall centre pieces, 6-10 high.** Choose by theme:
  - vat: a ring of lime_stained_glass round lime_concrete, polished_blackstone cap, orange_concrete feet;
  - server block: black_concrete with light_blue_stained_glass dots and gray_concrete frame;
  - hazard machine: gray_concrete body, yellow_concrete/black_concrete stripes on 2 faces;
  - an orange overhead pipe at +7..+9: orange_concrete or orange_terracotta, with lime_stained_glass windows every 3
    (`013421`).
- **Lime tank rows:** 1-wide tanks spaced 2 apart, on a 1-high ledge against a wall:
  - lime_concrete at the bottom;
  - lime_stained_glass x2 above it;
  - black_concrete cap.
- **Cover:** oak crates in 2x2x2 and 3x3x2 (oak_planks with stripped_oak_wood edges); 4-6 per room.
- **Greenery** in 1-2 rooms: planters (moss_block plus azalea_leaves) on walkway edges, as in `013421` and `013224`.

Keep everything that already works: crate spots (re-place them so every level has some), the door lanes, the hazard
sills, the alarm lamps.

### P2. Restore the Central Core to about 45 wide without lengthening any tunnel [geometry + core template]

Today `WIDEN=3` because of the overlap with the capture rooms. Two ways to fix that:

**(a) Recommended: give the whole centre column and centre row a wider cross-section.**
- Every room with `c == 3` is CS wide in x; every room with `r == 3` is CS deep in z, with CS = 29 + 2*8 = 45.
- Every other room shifts outward by 2*WIDEN in the axis it shares (`originX` for `c > 3`, `originZ` for `r > 3`, in
  all rows).
- Result: every gap stays 3 (tunnel 5); the core is 45 x 45; the arms and the tip spawn and inner rooms of the centre
  column/row become 45 x 29 halls.
- The capture-room overlap disappears because nothing sits diagonally inside the widened band.
- This needs per-axis room sizes in `Md15LabGen.Room` (`sizeX`, `sizeZ` instead of `size`), and the 6 affected
  templates must use the extra width (for example, add a sub-room).

**(b) Alternative: a global pitch increase.**
- S 29 -> 33, P 32 -> 36, WIDEN 3: the core becomes 39.
- Simpler, but it only reaches 39 and needs every template recentred.

Inside the core (`Md15CentralRoom`, with `t.n` = 45):
- Turn the 4 straight wings into a **pinwheel**: offset each blade sideways by about half its width, like the old
  `Md15LabRooms.blade()`.
- Blade tops at FLOOR level, with low quartz rims instead of glass parapets. Keep the window-panel rows and the orange
  vents.
- Drop the ice patches unless the owner confirms them (see section 2, point 4).
- Cut 4-8 window openings, about 5 wide x 4 high, into the lower wall (light_blue_stained_glass framed by
  smooth_quartz) where a neighbouring room lies behind it.
- Make the pit round, radius about 15-16.

### P3. Two-storey walls, taller rooms, darker ceiling [cheap, in `Md15LabGen.wall()` and constants]

Raise `ROOF` 79 -> 82 (18 clear). Repaint the ordinary room walls bottom to top:

| Height | Blocks |
|---|---|
| WALK | gray_concrete |
| +1..+4 | white_concrete panels, every 4th light_gray_concrete |
| +5 | polished_deepslate band |
| +6 | light_gray_concrete |
| +7..+13 | **navy storey**: blue_concrete, or blue_terracotta for the darker brick look, with **white window niches** every 4-5 blocks |
| +14 | light_gray_concrete |
| +15 and above | dark: gray_concrete or polished_deepslate |

Window niches: 2 wide x 3 high; smooth_quartz frame, light_gray_concrete or light_blue_stained_glass inside
(`rules_000337`, `013200`, `013736`).

Ceiling: dark gray_concrete with light_gray_concrete beams every 4, and lights recessed in the beams instead of a bright
panel ceiling.

Add **free-standing orange girders** (orange_concrete, 1x1, floor to ceiling) every about 8 blocks along the walls,
not only at doors.

Capture rooms keep their low coffered ceiling; spawn rooms get the full 18.

### P4. Smaller doorways [cheap parameter, but check dependants]

Change `DW` 5 -> 3 (or 4) and `DH` 4 -> 3 (or keep 4). `DC` is then (29 - DW) / 2.

Before changing, check everything that reads DW, DH or DC:
- door shutters, sirens and crush logic (`Md15Meltdown`, `Md15Sirens`);
- the minimap;
- `T.reserved` lanes;
- `Md15CentralRoom.wings()`;
- the entrance stub door (`stubBox` and `stub()` use fixed 10..18);
- `LabPreview` audits.

A 3-4 wide door with a 1-block orange frame and red lamps on the lintel corners is what MCC shows (`rules_000116`,
`013757`). Narrower doors also give each wall more length for decoration.

### P5. Floor material [cheap]

Replace the smooth_stone plus light-grey seam grid with a mixed stone-brick floor:
- stone_bricks base, with polished_andesite paths in front of doors;
- a few cracked_stone_bricks;
- dark gray_concrete sills.

The real floor is a fine brick tile, not a 4-block grid (`015532`, `015647`, `013442`). This alone removes most of the
"grid of identical squares" look in `ours_lab_top.png`.

### P6. Spawn rooms as tall entrance halls [template]

Keep the 27 (or new) footprint and change the contents:
- the entrance alcove dark (polished_deepslate walls, one sea_lantern) with a 3x3 door;
- inside, a 1-high ledge along the back wall carrying **7-9 lime tanks** (P1 recipe);
- a white-railed control balcony at +4 on one side with grey stairs (`015505`);
- a cyan pipe meander: cyan_concrete with smooth_quartz rings, 1-2 high, as now;
- one large hazard machine;
- 2 big oak crates;
- the windowed navy upper storey from P3.

### P7. Capture rooms: less symmetric, plus an optional second variant [template]

- Replace two of the four identical corner platforms with a **window wall** (light_blue_stained_glass, 5 wide, onto the
  neighbouring room) and a partition with an inner corridor.
- Use bigger oak crates (3x3x2) round the pad.
- Optional MCC 27 "greenhouse" variant for 1-2 of the 4 rooms (`013457`):
  - floor: mud/packed_mud, coarse_dirt and grass_block patches;
  - 2-3 small trees (oak_log plus oak_leaves[persistent=true]) and cactus or bushes;
  - light_blue_concrete and blue_concrete walls;
  - wide smooth_quartz stairs up to a balcony at +6, with a 12+ ceiling;
  - the same checker pad and 3x3x2 stack.

### P8. Room size +4 (27 -> 31 inside) [template, after P1/P6/P7]

Only worth doing once the templates are rewritten, because enlarging an empty room makes it look emptier. Use S 33,
P 36 (gap stays 3, tunnel 5), and combine with P2(a) for a 45 core.

**Cost summary**
- Cheap: P3, P4, P5. Expect the biggest perceived gain per hour from P3 plus P5.
- Geometry plus one template: P2.
- New templates: P1, P6, P7, P8.

## 5. Open questions for the owner

1. **The three central-room screenshots are not on disk**, so I could not check today's core against them directly. Do
   they show **ice patches** on the floor? In every MCC frame I found, light-blue ice blocks are frozen players, not
   decoration.
2. **Core variant:** the **fan** core (pinwheel blades, round pit; MCC 26-31, BC, TCC, and the footage here) or the
   older **stool** core (straight bridges, 4 quartz pillars; MCC 25, 34, 35)? Today's build is a fan/stool mix with
   straight wings.
3. **Doors:** is a narrower doorway (3-4 instead of 5) acceptable? It is the cheapest change that makes rooms look
   bigger, but it touches the door shutter, siren and crush code and the minimap.
4. **Bigger map:** P2(a) plus P8 grow the lab from about 238 to about 275 blocks across, with every tunnel still 5. OK?
5. **Capture rooms:** keep the MCC 26 low-ceiling look for all four, or add the MCC 27 greenhouse variant for some?
