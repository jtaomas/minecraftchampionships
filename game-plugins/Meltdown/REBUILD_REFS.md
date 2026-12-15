# Meltdown rebuild: reference boards and build specs (T0.2, 2026-12-15)

Boards: `previews/rebuild_refs/<board>.png`. They are local only (third-party MCC footage, git-ignored).
Frames: `research/mcc_archive/meltdown/frames/` (sources in that archive's `REFERENCE_IMAGES.md`).
`n.` below is the frame number printed on the board. Sizes use a player (1.8 tall), a crate (1 block) and the 3x3 capture
stack as scale; expect +-15%. MCC names its rooms only by position, so our six ring "themes" are matched to the six
distinct real rooms seen in footage.

## Shared shell (`walls_ceiling`, `door`, `facility_map`)
- **Walls, bottom to top** (walls_ceiling 1-5, 7, 9; spawn 10, 12):
  - +0..+4: white/light-grey panels, dark-grey skirting;
  - +5: dark band;
  - +6..+12: navy brick storey (blue terracotta look) with white 2x3 window niches every ~4, framed in quartz;
  - +13: light trim;
  - above that, a dark coffered ceiling with grey beams.
  - Orange girders run up the wall in pairs at doors and stand free between niches (server 2-4, tank 2-3).
- **Floor:** stone-brick tile everywhere (store 1-6, arm 1-6). Darker polished paths and hazard stripes mark machine
  edges. No seam grid.
- **Doors** (door 1-10): about 3 wide x 3 high (team entrance 3x3), dark recess, a 1-block orange frame, a light step at
  the sill. The corridor beyond is white/grey with a blue band.
- **Layout** (facility_map 1-7): a 31-cell diamond, same as ours. 4 dark capture cells sit on the diagonals next to the
  core; the core is the centre 3x3 of cells. Our `Md15Layout` already matches.
- **Ceiling height:** about 18-20 in ordinary rooms. The upper storey with niches starts about 6 up, so a walkway at +5
  meets it (tank 2-6, server 1-4).

## spawn (12 frames)
- About 30 x 30 x 18. The entrance alcove is dark with an orange door frame (1, 4).
- A wide white/grey quartz staircase (5-6 wide) climbs from floor to a +5 landing inside the room (2, 3, 6, 7). This is
  the main feature.
- Blue walls with white walkways along them at +5 (5, 8, 9).
- Back wall: lime tank row (7-9 tanks: lime glass, black caps) on a 1-high ledge, under the navy niche storey (10, 12).
- A dark wood/stair corner and crates (11).

## ring_tank (lime pool room, 10 frames)
- The centrepiece is a sunken **lime pool** about 12 x 5 with a quartz rim (2, 3), surrounded by dark-green machines
  (green concrete, grey caps) 2-4 high and iron-bar railings.
- A cyan pipe arcs over the pool (3).
- A white walkway with railings along one side at +4/+5 (4).
- Lime tank columns, 2x2 lime glass (7, 8, 9), and crates.
- Navy niche storey all round (2, 5).

## ring_server (10 frames)
- Long raised white **server benches** about 3 high, with blue-glass panel tops (blue stained glass in a grey frame)
  and black server columns 4-5 high on them (1-4, 6-8).
- Purple/dark side walls with stairs up to a gallery (2-4).
- Orange square pipes on the wall (2-4).
- Lime lights in a strip along the far wall (2-4).

## ring_gen (hazard machine room, 8 frames)
- A big **yellow and white machine block** about 7 x 5 x 6 with yellow/black hazard stripes at its base (1-8), and
  solar-type blue panels on top (1).
- Big oak crates 2x2x2 (2, 4).
- Orange cross beams overhead (3-7).
- Red-brick and white wall panels with white window frames (3-6).

## ring_chem (9 frames)
- Blue-and-white room with long white benches/consoles and a **raised white gallery** reached by grey stairs (1, 2).
- Orange beams at the corners (2, 3).
- A teal/cyan floor-to-ceiling column feature (2).
- Hazard-striped corners (4).
- A white panel wall with 2x2 window grids (5).
- Red-brick partition wall (6, 7).
- Seen from above (9): partitions, cyan pool corners, leaves, orange L-shaped beams.

## ring_store (10 frames)
- Grey stone-brick floor with **oak plank platforms** at +1 to +3 (3, 4, 5).
- Oak crate stacks 2-3 high (1, 2, 9).
- White panel walls with a 2x2 window grid (2, 3).
- Teal/green wall slabs (6, 8).
- A yellow pillar (7).
- Lime tanks along the top of one wall (10).

## ring_bio (8 frames)
- White-and-grey walls with planters: moss/leaves on top of the walls and on ledges (1, 3, 5).
- Lime tank tubes 1x1, 4 high, in quartz bases (3, 4).
- Big diagonal green/lime **stepped ramps** against the walls (5, 6).
- Hazard sills.
- Oak crates (3, 5).
- Orange door frames (1, 6).

## arm (Reactor Wings, 9 frames)
- Long hall, dark blue with a grey-brick floor (1-6).
- A **glass-fronted lab bench row** along one wall: light-blue glass over white counters (2, 5, 6).
- Dark stair blocks stepping up to a side gallery (5, 6).
- Navy niche storey with orange posts (7, 8).
- Lime tank strip along the gallery rail (8).

## capture_mcc26 (15 frames)
- Dark 7x7 pad with a checker, the 3x3x2 crate stack (1-4, 12-15).
- Red/orange and blue stripe murals on the walls (5).
- Big oak crates 2x2 and 3x3x2 (3, 8).
- Stairs up to a dark ledge (3, 8).
- A window wall into the next room (4).
- MCC 28's version (12-15) adds cyan blocks and a white/quartz staircase to a balcony.

## capture_greenhouse (12 frames)
- About 30 x 30 x 14+. Light-blue/teal walls in a **glass room** look (light-blue stained glass upper panels).
- Terracotta/orange and **packed-mud floor patches**, grass and moss.
- 3-5 oak trees with leaf crowns about 5 high.
- Cactus, bushes, a checker pad with the stack in the middle (3-5).
- Wide white quartz stairs (4-6 wide) up to a balcony at +6 with dark railings (2, 5, 7, 9, 11).
- A white door frame (6).

## core (9 frames; used for scale and the ice removal only)
- 43-45 wide inside. The upper navy storey has niches and orange girders, as in the shared shell.
- No floor ice in normal events: the owner confirmed ice only appeared during the Absolute Zero event.
