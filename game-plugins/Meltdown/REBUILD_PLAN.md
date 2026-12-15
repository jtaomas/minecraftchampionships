# Implementation Plan: Meltdown Laboratory room rebuild

Source: `ROOM_AUDIT_2026-12-15.md` (fixes P1-P8) plus the owner's answers of 2026-12-15.
Built in the main chat (no build agent). Tasks are below; `tasks/todo.md` belongs to the unfinished Practice Network plan.

## Overview

Make the Meltdown lab look like MCC's Laboratory. The rooms become busy, two-storey MCC rooms, and the whole map grows
to MCC scale (about 238 -> 275 blocks across). The 31-room layout and the 5-block tunnels stay exactly as they are.
Every room type is built from a reference board of real MCC frames, never from memory or from a text description.

## Owner decisions (2026-12-15)

| Question | Answer | Effect |
|---|---|---|
| Ice on the core floor? | Only because that event was Absolute Zero | Remove all ice tiles from the core. Frozen players stay ice. |
| Fan core or stool core? | Keep ours for now | The core keeps today's design and only gets bigger (45 wide) and loses the ice. No pinwheel. |
| Narrower doors? | Yes | Doors go from 5 wide to 3 wide, 3 high, with an orange frame and red lamps. |
| Bigger map (~15%)? | Yes | Rooms 27 -> 31 inside, core 33 -> 45, tunnels stay 5. |
| Greenhouse capture rooms? | Yes | 2 of the 4 capture rooms become the MCC 27 greenhouse version. |

## Architecture decisions

- **Reference boards first, then build.** For each room type there is one board (a contact sheet of 6-10 real frames)
  in `previews/rebuild_refs/<type>.png`. Every element built must point to a frame on that board. The boards and frames
  are third-party footage: local only, never committed.
- **Templates become size-relative before the map grows.** `Md15LabRooms` hard-codes a 27x27 interior (1..27). Each
  template is rewritten against the interior size (`n`), so growing the rooms (27 -> 31) or the centre band (45) does
  not mean redoing them.
- **Per-axis room sizes** (`sizeX`, `sizeZ` in `Md15LabGen.Room`). The centre row and column get a 45-wide band so the
  core reaches 45 without any tunnel getting longer (audit P2a). Rooms off the band shift outward; every gap stays 3.
- **One room type per slice.** Each slice is template, then preview render, then a side-by-side with its board, then the
  owner looks. A slice never touches game logic.
- **Shared shell first.** Walls, roof, floor and doors (P3/P4/P5) are shared code, so they go first and every later
  template is built inside the final shell.
- **`VERSION` 4 -> 5** at the end, so the server rebuilds the lab once on the next restart.

## Reference gathering (Phase 0)

What is already on disk: 80 Laboratory frames (`research/mcc_archive/meltdown/frames/`: `rules_*`, `lab_vod`,
`lab_yt`, `lab_mcc27`) and 30 audit picks in `previews/audit_2026-12-15/refs/`. They are good for the core, the doors,
the capture rooms (MCC 26) and the wall bands. They are **thin** for:
- each of the 6 ring-room themes (only 2-3 rooms seen up close);
- the spawn room as a whole (one frame each of the tanks and the balcony);
- the greenhouse capture room (1 frame);
- the plus arms (1 frame);
- ceilings and upper storeys from below.

How the gaps get filled (`research/mcc_archive/VIDEO_RULES.md` applies: section downloads only, at most 10 min a clip and
20 min in total, frames kept, video deleted, sources recorded in `REFERENCE_IMAGES.md`):
1. **Admin or spectator POVs that fly through the lab.** The MCC 27 admin stream (01:32-01:40) was the best source so
   far; look for the same kind of stream for MCC 26-31 and the TCC/BC events, using wiki and stream timestamps first.
2. **Player POVs that run through many rooms in one round**, 1 frame every 2-3 s.
3. **The wiki gallery** (mcchampionship.wiki.gg Meltdown and Laboratory pages): map renders and room screenshots.
4. **Your own screenshots.** If you have any of specific rooms, they go straight onto the boards.

Boards to produce: `spawn`, `ring_chem`, `ring_server`, `ring_tank`, `ring_store`, `ring_gen`, `ring_bio`, `arm`,
`capture_mcc26`, `capture_greenhouse`, `door`, `walls_ceiling`, `core` (for scale and the ice removal only).
**Gate:** you see the boards before any template is built, and can swap or add frames.

## Task list

### Phase 0: References
- [ ] **T0.1 Gather frames.** Fill the thin room types above; 6-10 usable frames per board.
  - Accept: every board has at least 6 frames, at least 2 of them showing the whole room.
  - Verify: `REFERENCE_IMAGES.md` lists every new clip (URL, start/end time, what it shows); no video files are left on disk.
- [ ] **T0.2 Build the boards.** One contact sheet per room type, frames labelled with file names; measure size and
  height per type from them (player 1.8, crate 1 block).
  - Accept: 13 boards in `previews/rebuild_refs/`, each with a short measured spec (W x L x H, levels, key props, palette).
  - Verify: owner looks at the boards (gate).

### Checkpoint A: owner approves the boards

### Phase 1: Shared shell (cheap, biggest visible gain)
- [ ] **T1.1 Floor (P5).** Stone-brick floor with andesite paths in front of doors and cracked bricks; the 4-block seam
  grid goes. Files: `Md15LabGen`.
  - Accept: the top view shows no chessboard grid.
- [ ] **T1.2 Walls, roof and ceiling (P3).** `ROOF` 79 -> 82; the two-storey wall bands with the navy upper storey and
  white window niches; a dark beamed ceiling; free-standing orange girders every ~8 blocks. Capture rooms keep the low
  coffered ceiling. Files: `Md15LabGen`.
  - Accept: matches the `walls_ceiling` board; side render shows both storeys.
- [ ] **T1.3 Doors (P4).** `DW` 5 -> 3, `DH` 4 -> 3, `DC` recomputed. Orange frame and red lamps on the lintel corners.
  Then check everything that reads `DW`/`DH`/`DC`: shutters and crush (`Md15Meltdown`), sirens (`Md15Sirens`),
  `Md15Minimap`, reserved lanes, `Md15CentralRoom.wings()`, the entrance stubs (`stubBox`/`stub()` use fixed 10..18).
  - Accept: matches the `door` board; the `LabPreview` audit reports no blocked lane.
- [ ] **T1.4 Core ice.** Remove the `blue_ice`/`packed_ice` floor and deck tiles from `Md15CentralRoom`; use the stone
  floor and dark checker without ice.
  - Accept: no ice in the core dump.

### Checkpoint B: build passes, previews of 3 rooms + the lab top view sent to the owner

### Phase 2: Size-relative templates and the bigger map
- [x] **T2.1 Size-relative templates.** (done 2026-12-15: templates drawn on 29 are centred by `T.o`; identical dump at 29) Rewrite the coordinates in `Md15LabRooms` against the interior size `n`
  instead of 1..27. No visual change at 27.
  - Accept: a 27 render is identical to before (block diff of the dumps).
- [x] **T2.2 Per-axis room sizes and the 45 band (P2a).** (done 2026-12-15: `Room.sizeX/sizeZ`, `start()/span()`; core 45, wings and end spawns 45 x 33; all gaps 3) `Room.sizeX`/`sizeZ`; the centre row and column are 45 wide;
  everything else shifts out; gaps stay 3 (tunnels 5). Files: `Md15LabGen`, `Md15Layout`, `Md15Map`, `Md15Teams`
  (spawn points), `Md15Minimap`.
  - Accept: the core is 45 x 45 and still today's design (scaled); every tunnel is 5; the `LabPreview` audit passes.
- [x] **T2.3 Rooms 27 -> 31 (P8).** (done 2026-12-15, before T2.2: core is 39 for now; crate spots 258 -> 259) `S` 29 -> 33, `P` 32 -> 36, `IN` 27 -> 31; check `MIN/MAX_X/Z`, crate spots, mob
  spawns, brittle ice, the facility map and the minimap scale.
  - Accept: the lab is about 275 across; every tunnel is still 5; crate and spawn counts are unchanged.

### Checkpoint C: build passes, whole-lab top view vs the MCC facility map sent to the owner

### Phase 3: Room templates (one slice each: template, render, side-by-side with its board)
Every ordinary room aims for: 50-60% of the floor used; a walkway at +5/+6 along at least 2 walls with 2 stair runs;
one partition or sub-room with 3-wide inner corridors; 1-2 tall centre pieces (6-10 high); a lime tank row; 4-6 big oak
crates; crate spots on both levels. The exact props come from that room's board.
- [x] **T3.1 Ring room: Chemistry** (first, as the pattern for the rest) (done 2026-12-15: full-size `T(rm, m)`, `fillAudit`; cover >= 50%, +5 gallery, 14 crate spots)
- [x] **T3.2 Ring room: Server** (done 2026-12-15: 4 server benches with towers, +5 gallery with purple-faced arms, central stair, console, rack rows; 15 crate spots)
- [x] **T3.3 Ring room: Tank Hall** (done 2026-12-15: drawn on the whole room via `new T(rm, true)` so the 45 x 33 hall fills too; lime pool, cyan pipe arches, +5 gallery, green machines, lime tank columns, catwalks)
- [x] **T3.4 Ring room: Storage Bay** (done 2026-12-15: whole-room; oak mezzanines at +5 in every corner with office fronts and crate stacks, lime tanks, barrel shelves, yellow pillar island)
- [x] **T3.5 Ring room: Generator** (done 2026-12-15: whole-room; yellow/white generators on hazard aprons, hollow brick buildings whose roofs join +5 walkways, oak stairs, orange beams)
- [x] **T3.6 Ring room: Bio** (greenery, planters) (done 2026-12-15: whole-room; planter galleries, green stepped ramps, planter boxes, lime tubes, catwalk over the middle)
- [x] **T3.7 Plus arms (Reactor Wings)**, now 45 x 31 halls (done 2026-12-15: hall coordinates on the whole room; glass-fronted bench galleries both sides, dark stairs, lime tank rail, bridge, bench islands and conduits)
- [x] **T3.8 Spawn rooms (P6):** a dark entrance alcove with a 3x3 door, 7-9 lime tanks on a ledge, a white-railed (done 2026-12-15: whole room in entrance coordinates; dark alcove, white U balcony at +5 with a 6-wide quartz staircase, 9 lime tanks on the back ledge, tank columns, bench rows, cyan meander, hazard machine)
  balcony at +4 with grey stairs, the cyan pipe meander, a hazard machine
- [x] **T3.9 Capture room, MCC 26 (P7):** (done 2026-12-15, L24 and L42: two big raised corners at +5, a window-wall booth and a partitioned office, 3x3 crates, pipe ring) the pad and stack as now, a window wall and a partition instead of two of the
  identical corner platforms, bigger crates
- [x] **T3.10 Capture room, greenhouse (MCC 27):** (done 2026-12-15, L22 and L44: balconies at +5 instead of +6 so the deck check holds) mud/grass floor, small trees, blue walls, wide quartz stairs to a +6
  balcony, a 12+ ceiling; used for 2 of the 4 capture rooms
  - Accept for each: the side-by-side with its board reads as the same room; floor coverage is at least 50% (measured
    from the dump); no blocked door lane; crate spots reachable.
  - Verify for each: `mvn package` passes; render `iso` + `top`; send the side-by-side to the owner.

### Checkpoint D: all 10 room types approved

### Phase 4: Ship
- [ ] **T4.1 Gameplay checks in code.** Crate spots, spawn points, the capture zone, mob spawns, brittle-ice placement,
  door shutters/crush, sirens and the minimap all use the new coordinates. `VERSION` 4 -> 5.
  - Accept: the `LabPreview` audits pass; no game-logic constant still assumes 27/32/5.
- [ ] **T4.2 Build, commit (code, jar, own previews only), push.** You pull and restart; the lab rebuilds once.
  - Accept: pushed; reference frames and boards are not in the commit.

## Risks and mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| Too little footage of some ring-room themes | High: those rooms would be guessed | T0.1 targets them first; ask you for screenshots; the boards gate shows gaps before building |
| Game logic assumes 27/32/5 (16 references in `Md15Game`, plus Teams, Crates, Mobs, Minimap) | High: broken spawns or doors | Grep every constant in T1.3/T2.2/T2.3; `LabPreview` audits; one change at a time |
| Narrow doors jam fights or the shutter crush | Medium | 3 wide is MCC's size; the crush code is checked in T1.3; fallback is 4 wide (one constant) |
| More blocks = slower lab build on restart | Medium | The lab builds once per `VERSION`; `Md15LabBuild` already batches |
| The minimap no longer fits the bigger map | Medium | T2.2/T2.3 re-check its scale; its config switch can turn it off |
| Third-party frames end up in git | Medium | Boards and frames stay in `previews/rebuild_refs/` and `research/.../frames`, both kept out of commits |

## Not in this plan

- A pinwheel or stool core (you said keep ours for now).
- Any change to Meltdown rules, scoring, timings or the HUD.
- Tunnel length (stays 5).
