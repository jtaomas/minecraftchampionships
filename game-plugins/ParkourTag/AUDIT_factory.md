# Factory: audit and fix (2026-11-30)

The owner said: "the three maps you created are very, very buggy. Use Stadium as a very good guide for what a good parkour tag map looks like. Fix it."

This file covers the Factory map only. Dustbowl and Urban Jungle are separate agents' work.
- Only file changed: `src/main/java/com/mcm/games/parkourtag/map/FactoryMap.java`, rewritten.
- Renders: `previews/factory_before_*.png` (copies of the old renders) and `previews/factory_after_*.png`. The sheet `previews/factory_after_compare.png` shows the old top view next to the new one, the old iso next to the new one, and the MCC oblique next to the new iso.

## How it was checked
- **Movement model:** `tools/PtPreview.java` gives cage connectivity, traps, the roof-only route and unreachable cells.
- **Vanilla physics:** the real 1.21.1 player physics (`prismarine-physics` from `tools/bot-harness`, run offline, no potions) replayed every move the model allows: sprint or walk, several take-off points, run-up from the cell behind. The reachability graph was then rebuilt from physics-verified moves only.
- **Extra checks** (scratchpad tool `FacCheck`):
  - ladders with no block behind them;
  - floating blocks;
  - one-exit cells;
  - chokepoint pockets;
  - low ceilings.
- **Renders:** top-down and iso views, compared with Stadium (`stadium.mcmdump.gz`) and with the MCC frames (`pt-3/frames/m14_041*`, `pt-1/frames/parkourtag_factory_normal.png`, `000044`, `000046`).
- **Build:** `mvn -o package` succeeds (`target/McmParkourTag.jar`).
- **Not done:** no live server or mineflayer run. The physics replay stands in for it (see "What's left").

## Stadium, the bar
- **Size:** a 20 x 20 course for 1 hunter and up to 4 runners.
- **Density:** street level (feet y 2) is only about half of the reachable cells. The rest sits on 10 heights up to feet 16.
- **Raised start rooms:** the cages open onto a mid-height ledge (feet 8), not the floor.
- **High ground:** bleachers run all round the edge, reached from the middle structures.
- **Jumps:** short (1–2 gaps). Every high spot has a way down.
- **Clean:** no detached stepping stones and no floating junk.

## Findings on the old Factory (coordinates are play-area local: x 0..33, z 0..31; h = height above the street)
| # | Problem | Where |
|---|---|---|
| 1 | **23 ladder cells with nothing behind them.** Every ladder ran 1 block above its roof (`top(h)+1`). Some were attached to nothing at all. | No backing: (24,8) rising to h6, (31,12) 4 blocks above the h2 vent, (3,18) next to the yellow awning. Built inside the cyan block: (26,4). |
| 2 | **Floating stepping stones**, the "random blocks" the owner forbids: 1 x 1 or 1 x 2 hazard-tape "bridge" blocks with nothing under them. | bridgeN2 (19,1) h7, bridgeE1/E2, bridgeSE1/SE2 (21,21)/(21,24) h5. The SE2 block was a lone floating black concrete. Also padNW (2,9) and padW1–3, 1 x 1 columns. |
| 3 | **A 24-block pylon inside the play area**, standing on the pipe's east end, plus a 26-block orange top. It looked like junk floating above the arena (see the old iso). | x 32–33, z 14–20 |
| 4 | **Cages at street level, facing each other** on the same line (x 17). Teams spawned straight onto the floor. No start ledge, unlike Stadium and MCC (raised bay doors). | both cages |
| 5 | **No high route:** PtPreview's roof-only route (feet y ≥ 4) from cage to cage = **none**. The upper "loop" was a chain of floating 1 x 1 blocks (see 2). | whole map |
| 6 | **Clutter:** 14 random 2 x 2 white/red pads and 13 single crates scattered over the court with no route meaning (old top view). The court read as noise, with no route colours. | centre |
| 7 | **Tall dead blocks:** the grey block (feet 10) and the fan-vent block (feet 9) were reachable only by a ladder each; nothing led onward. The 8 x 8 clock yard roof was a plateau with one way up. | NE, NW, SE |
| 8 | **Too big and too open:** 34 x 32 (2.7 times Stadium's area). 542 of 1135 reachable cells were open street, with long open lines along the sides. | — |
| 9 | **MCC lettering out of bounds:** the north text started at x 22 and ran to x 39, past the wall. Signage overlapped the bay frame. | north wall |
| 10 | Corner chamfer tops (feet 13) are inside the box but unreachable. That is harmless and still true now (they are wall). | corners |

Physics replay of the old map: everything the model reached was physically reachable, with no traps. So the "bugs" were the junk and the layout above, not unreachable areas.

## The new Factory
The new geometry is **180-degree point-symmetric** about the yard centre, so both teams get the same start (cage to cage: 18 moves both ways). The two halves have different themes:
- **North:** slate stepped roof, grey/cyan corner block with a fan vent, red-roof house, cyan side building.
- **South:** sand stepped roof, green corner block with two clock faces on the roof, teal-roof house, grey side building.

The play area is 32 x 30 with chamfered corners. It is about 10 % smaller than before and much less open.

- **Cages = loading-bay doors** in the middle of the north and south walls, with a yellow/black frame.
  - They open onto a 7-wide **dock at h5**, like Stadium's raised start rooms.
  - From the dock you can walk west down to the h4 wing and the house, walk east up the stepped roof, or drop forward onto an awning or the street.
- **Perimeter ring of buildings**, one walkable high loop: dock (h5) → stepped roof (h5 → h7) → corner block (h7) → 2-gap drop → side building (h6) → 1-gap → big pipe (h5) → the other half → back.
  - The other way round: dock → wing (h4) → house (h4) → west building (h5) → pipe.
- **Big orange pipe:** a 2-wide bridge across the middle (z 14–15, h5) with the street running under it (3 blocks clear).
  - It has orange-terracotta flanges.
  - 2 risers with ladders and 2 white posts, one per row, so the under-pipe street stays open.
  - It joins both rings, giving figure-8 loops at roof level.
- **Arch pipe (h5)** in each half: stepped roof → 1-gap → arch → 2-gap → big pipe. This is a second high crossing, with the street running under the arch.
- **Red/white box (h6)** in each half, with a ladder and a catwalk (h5) to the pipe, plus a drop onto the awnings.
- **Workshop (h4):** reached by a 1-gap from the house, a ladder, or a 1-gap from the awning by the pipe.
- **Red awnings on white posts** (h3/h4) with barrel crates (h1/h2) and red-topped vent boxes as the visible step-ups from the street. This is the MCC route-colour language:
  - red = awning step;
  - orange = pipe highway;
  - yellow/black = bay and hazard;
  - grey = buildings.
- **Ladders:** 6 per half plus one on each pipe riser, every one backed by a solid block for its full height and stopping at roof level.
- **Walls** raised to 13 with barriers to the roof (y + 17).
  - The highest standable spot is feet y 10, so nothing reaches the wall top.
  - The pylon now stands in the east wall, outside the play area, above the wall top.
  - "MCC" is lettered on the green west wall above every building.

### Results (new map)
| Check | Old | New |
|---|---|---|
| Ladder cells with no backing | 23 | **0** |
| Floating blocks | 1 (plus 1 x 1 stepping stones) | **0** |
| Traps (reachable, no way back), model and physics | 0 | **0** |
| Cage A ↔ cage B | 16 / 16 moves | **18 / 18** (symmetric) |
| Roof-only route cage to cage (feet ≥ 4) | **none** | **18 moves** |
| Reachable cells, model vs physics-only | 1135 / 1135 | **1134 / 1134** |
| Street share of reachable cells | 542 / 1135 (48 %) | 490 / 1134 (43 %; Stadium 47 %) |
| Cells with only one way out | 1 | **0** |
| Pockets behind a single chokepoint | 1 | **0** |
| Chokepoint cells | 2 | **0** |

**Main jumps checked one by one in vanilla physics.** All pass, and both directions pass where the model allows the return:
- dock → awning;
- corner block → side building (2-gap, down 1);
- side building ↔ pipe;
- west building ↔ pipe;
- house ↔ workshop;
- workshop ↔ awning;
- awning ↔ catwalk (up 1);
- stepped roof ↔ arch;
- arch ↔ pipe (2-gap);
- awning ↔ awning ↔ stepped roof;
- vent box ↔ awning ↔ pipe;
- crate → yellow awning → house.

The 2-gap drop from the red/white box onto the dock-side awning does not pass in physics. You land on the street instead. It is not needed for any route, because the box has a ladder and the catwalk.

## What's left / notes
- **Not run on a live server or with mineflayer bots.** Jumps were checked with the vanilla physics engine offline. The plugin jar builds, but it was not deployed (rules: no live server).
- **This is a playable recreation, not a block-exact trace.** The old trace layout (`previews/factory_trace.png`) is kept for reference only. The MCC landmarks are all there (stepped slate and sand roofs, big orange pipe, arch pipes, clock faces, cyan building, red awnings, hazard bays, blue pylon). Their positions follow the chase loops, not the 26 px/block trace.
- Still 32 x 30 against Stadium's 20 x 20. Each arena holds up to 8 players (2 hunters and 6 runners), against Stadium's 5, so the area per player is now close to Stadium's. If playtests show rounds are too easy for runners, cut 2 columns per side from the street (W 28).
- The PtPreview model allows a few long drop-jumps that real physics misses (see the box → awning case). It never changed reachability here.

## Shared-code fix needed (for the main session)
`tools/render.sh` fails on Windows Git Bash with `ClassNotFoundException: PtPreview`, because it uses `:` as the Java classpath separator. I ran the tools by hand with `;`. Suggested diff:
```diff
-"/c/Users/LeonS/Desktop/java/bin/java" -cp "$OUT/classes:src/main/resources" PtPreview "$OUT" "$@" || echo "ROUTE CHECK FAILED"
+SEP=":"; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";";; esac
+"/c/Users/LeonS/Desktop/java/bin/java" -cp "$OUT/classes${SEP}src/main/resources" PtPreview "$OUT" "$@" || echo "ROUTE CHECK FAILED"
```
Optional: the physics replay (`jumpsim.js`, `Export.java`, `FacCheck.java`, currently in the session scratchpad `fac/tools/`) could go into `tools/` so all three maps get the same check.
