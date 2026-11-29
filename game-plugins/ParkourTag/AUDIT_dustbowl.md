# The Dustbowl: audit and fix (2026-11-30)

Owner: "the three maps you created are very, very buggy. Use Stadium as a very good guide for what a good parkour tag map looks like. Fix it."

Scope: `src/main/java/com/mcm/games/parkourtag/map/DustbowlMap.java` only. No shared code was changed.

## How it was checked

- **Renders.** Top-down, full and pit isometric views, plus cut-away views with the walls removed. Each was compared with the MCC frames (`022412` true top-down, `dustbowl_wiki_render`, `022640` aerial) and with Stadium.
- **Route graph.** This is the `PtPreview` movement model (walk, step up 1, drop, gap jumps, ladders). On top of it:
  - **Traps:** cells you can reach but cannot leave back to a cage.
  - **Dead-end pockets:** a hunter standing at one spot, in a 3x3x3 block around it, cuts runners off from the far cage.
  - **Platform graph:** independent loops and single-link platforms.
  - **Head-hitters:** 2-high headroom, where you cannot jump.
  - **Floating blocks, leaks out of the arena, unreachable surfaces.**
  - **Longest straight street sprint and sight line.**
- **Vanilla physics.** Every non-adjacent grid move (36,811 of them after the fix) was re-run tick by tick with the Parkour Warrior `Phys` port of 1.21.1 player movement:
  - run-ups of 0 to 2.5 blocks, sprint plus W, jumps on the last 8 ground ticks;
  - a move passes only if the player lands on the target and is still standing there 10 ticks later.
  
  Moves that fail are removed before any of the graph checks above.
- **Caveat.** The physics check is offline; no live server and no mineflayer bots were used. Bots cannot do parkour reliably, and the tick-level sim tests jumps more strictly than bots would.
- **Tools.** These scratch tools are not in the repo: `Audit.java`, `JumpCheck.java`, and copies of `Phys.java` / `Bs.java`. They are in this session's scratchpad (`.../scratchpad/db/tools`).

The physics pass matters. The grid model said the old map had no traps. Physics found one (finding 2) because the grid model lets you cut a corner diagonally where you cannot really jump.

## Before (v1, 40 x 48 pit): findings

Coordinates are pit `(ax, feet y, az)`. The street is at feet y 2.

| # | Finding | Where |
|---|---|---|
| 1 | **Scale.** The pit was 40 x 48, with 2,256 reachable standing cells. That is **4.4x Stadium** (510), and still 2.2x per hunter with two hunters. Half the cells (1,118) were flat street. The longest straight sprint and sight line was **31 blocks**; Stadium's is 15. The hunter could not corner anyone, and the runners had nothing to use. | whole map |
| 2 | **Trap.** A 1-wide trench between the dice planter boxes has no physically possible exit: the boxes are h2–h3 on posts, with a plank post at (9,34) and a box at (8..10, 38..40). A runner who drops in is stuck for the rest of the round. | (9,2,35..37) |
| 3 | **Dead-end rooms.** The two-storey kiosk interior has 2-high floors, so you cannot jump anywhere inside. About 24 cells sit behind its single ladder and door. | kiosk (25..31, 1..7), y2 and y5 |
| 4 | **Head-hitters.** 77 cells with 2-high headroom: the face building's 1-wide E-W crawl corridor, the louver building's doorways, and both kiosk floors. | (15..23, 2, 10); x0..5; kiosk |
| 5 | **Long covered ice tunnel.** It was 21 long and 3 wide, dark (no lights), with pockets at its north end. It was the longest hiding line in the map. | (34..36, 2, 13..33) |
| 6 | **Clutter.** 11 single oak crates, 10 lamp posts, and about 14 scattered 1–3-high toy cubes in open street. 4 lamp tops were standable but unreachable, which baits failed jumps: (16,5,42), (24,5,43), (27,5,42), (29,5,11). | streets |
| 7 | **Floating-looking chains.** Two hang beside walls, attached to nothing above. | (32,3..4,3), (6,3..4,26) |
| 8 | **Slippery roofs.** Blue-ice squares on the east platform roof make runners slide off a roof. | (32..33,5,28..31), (38,5,17..20) |
| 9 | **Flat.** Only the gate core reached the top tier (h8). The middle tier (h4–h6) was split into islands that joined only through the street. Stadium has three connected tiers up to 11 above its floor. | |
| 10 | Cages (runner N / hunter S per side), enclosure (barrier ring plus roof) and void handling were fine: **no leaks**. The route colours were used inconsistently: teal on random cubes, purple on plain stairs. | |

## After (v2, 32 x 36 pit): what changed

The layout was rebuilt in the same class, keeping every MCC landmark. The stadium, billboard, MCC logo, booth, wall arrows and teal rim are unchanged, only resized.

- **Scale: 32 x 36 pit.** 1,430 reachable cells, which is 2.8x Stadium for two hunters (1.4x per hunter). 38% of cells are street (Stadium 47%).
- **Point-balanced around the gate.** Both cages are exactly 20 moves from each other, and every route has a mirror on the other side:

  | North (cage A side) | South (cage B side) |
  |---|---|
  | NW plank tower h5 + stair | SE teal tower |
  | chevron scaffold deck h5 (open under) | ice-rink pavilion |
  | orange kiosk h6 + parapet h7, ladder | white dice house |
  | purple lounge h5, walk-through | red-carpet teal lounge |
  | louver h4 (west) | dark east platform h4 over a lit ice tunnel plus cross tunnel |

- **Three tiers like Stadium:**
  - **Street:** the ring street round the gate, plus a lit E-W ice arch through it (the main chokepoint, with loops on both sides).
  - **Mid (rim h3, roofs h4–h6):** louver ↔ toy climb ↔ gate arm ↔ east climb ↔ platform ↔ oak deck ↔ lounge, and the rim loop round everything.
  - **Top:** gate core h8 with landings at h7, plus an **oak high line at h7** from the kiosk and dice-house parapets over the plazas to the core landings. It has 4+ blocks of air under it.
- **Routes:**
  - Easy: stairs. The toy stair from each plaza to the core, the plank and teal tower stairs, the scaffold and pavilion stairs.
  - Skill: 1x1 chain-pillar gap jumps h1–h4 to the gate arms, the louver/climb and platform/climb gaps, and the parapet → lounge drop.
  - Ladders on the kiosk, the dice house, the louver and the platform.
  - 98 of the 334 platform links need a real gap jump; Stadium has 129 of 359.
- **Route colours made consistent.** Teal = keep going (stairs and steps to the core). Purple/blue/pink toy blocks = the climbs. Oak = bridges, beams and safe ledges.
- **Removed or fixed:**
  - the dice-planter trap (no posts, no slots);
  - the kiosk second floor (now one 5-high walk-through room with two doors);
  - the face-building crawl corridor (the face is now flush on the gate core);
  - all loose crates, lamps and cubes, except one deliberate crate per side that breaks the ax-11 sprint line;
  - the floating chains (the only chains left hang from the high line or link pillar tops);
  - the blue-ice roof tiles (now light-blue concrete, same look);
  - the 1-wide dead ends next to the kiosk and dice-house ladders (filled up to rim height);
  - every covered space now has sea lanterns.

### Metrics, physics-checked

| | Stadium (reference) | Dustbowl before | Dustbowl after |
|---|---|---|---|
| Reachable cells | 510 | 2,256 | **1,430** |
| Traps (no way back) | – | **3** | **0** |
| Dead-end pockets (≥4 cells behind one choke) | – | 24 flagged (kiosk interior, lounge, tunnel north end, dice area) | **0** |
| Leaks out of the arena | 0 | 0 | **0** |
| Floating block groups | – | 0 | **0** |
| Unreachable standable surfaces in the pit | – | 4 | **0** |
| Head-hitter cells | 51 | 77 | **6** (the 2-high cage doorways, a shared `Cage` design) |
| Independent loops (platform graph) | 276 | 252 | **240** |
| Longest straight street line | 15 | 31 | **24** (the lit ice tunnel / lounge line) |
| Cage A → B / B → A (moves) | – | 25 / 24 | **20 / 20** |

Reachable cells per feet y, after: `{2=537, 3=51, 4=44, 5=210, 6=186, 7=238, 8=58, 9=66, 10=40}`.

Every reachable cell in the grid model is also reachable with only physics-verified jumps.

`mvn -o package` builds (`target/McmParkourTag.jar`). It was not deployed.

## Renders

- `previews/dustbowl_before_top.png`, `dustbowl_before_iso_a0.png`, `dustbowl_before_iso_a2.png`, `dustbowl_before_cut_a0.png`, `dustbowl_before_cut_a2.png`
- `previews/dustbowl_after_top.png`, `dustbowl_after_iso_a0.png`, `dustbowl_after_iso_a2.png`, `dustbowl_after_cut_a1.png`, `dustbowl_after_cut_a3.png`
- `previews/dustbowl_after_compare.png`: MCC `022412`, wiki render and `022640` beside the new top, cut and iso views.
- `previews/dustbowl_top.png`, `dustbowl_iso_a0.png`, `dustbowl_iso_a2.png` are refreshed to v2.
- `dustbowl_trace.png` and `dustbowl_compare.png` are the v1 trace and are left as history. `tools/dustbowl_plan.py` is marked as the v1 trace.

## What is left

- **No live playtest.** Owner and friends should play a few rounds. Things to watch:
  - whether the high line (oak beam, 1 wide at h7) feels too exposed;
  - whether the ice arch and ice tunnel are fun or annoying;
  - whether 32 x 36 is right for 4v4. If chases still run long, the next step is 30 x 32.
- **MCC fidelity is "inspired by" at block level.** The layout was traded for balance and flow: point-mirrored, not traced. The landmarks, palette and colour language are MCC's.
- **Two unchanged details:** the stadium MCC logo text reads correctly only from inside the pit, as before, and the booth sign is the old one.

## Shared-code fixes needed (main session)

1. **`tools/PtPreview.java` gives false "OK"s.** It reported the old map as trap-free when it had a real trap.
   - **Far diagonal jumps (2,1) check no cells in between.** The path should be clear. Suggested change in the `diag` loop:
     ```java
     if (far) {   // (2,1): the two cells the player passes must be open at feet..head+1
         int sx = Integer.signum(d[0]), sz = Integer.signum(d[1]);
         int[][] mid = Math.abs(d[0]) == 2 ? new int[][]{{p.x + sx, p.z}, {p.x + sx, p.z + sz}} : new int[][]{{p.x, p.z + sz}, {p.x + sx, p.z + sz}};
         boolean open = true;
         for (int[] c : mid) for (int h = 0; h <= 2; h++) if (!free(c[0], p.y + h, c[1])) open = false;
         if (!open) continue;
     }
     ```
   - **(1,1) corners are checked only at y+1.** They should be checked at y..y+2:
     ```java
     if (!far && !(colFree(p.x + d[0], p.y, p.z) || colFree(p.x, p.y, p.z + d[1]))) continue;
     // with: static boolean colFree(int x, int y, int z) { return free(x, y, z) && free(x, y + 1, z) && free(x, y + 2, z); }
     ```
   - **`stand()` treats an open trapdoor as a floor.** That gives Stadium false links: add `|| n.contains("trapdoor") && n.contains("open=true")` to the non-solid list in `solid()`.
   - **Better: add the physics pass.** The scratch `JumpCheck` plus the PW `Phys` / `Bs` copies run in about 10 s per map.
2. **`Cage` doorways are 2 high,** so you cannot jump while leaving the cage. That is only 6 cells per map and harmless, but a 3-high door (`isDoor` dy ≤ 2) would remove the only head-hitters left in Dustbowl.
