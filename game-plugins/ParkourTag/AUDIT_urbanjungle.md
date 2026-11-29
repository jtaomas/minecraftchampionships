# Urban Jungle: audit and fix

Date: 2026-11-30. File changed: `src/main/java/com/mcm/games/parkourtag/map/UrbanJungleMap.java` (only that file).
Reference: Stadium (`StadiumMap` + `stadium.mcmdump.gz`), MCC frames `research/mcc_archive/parkour_tag/pt-3/frames/zib_14*` and `pt-2/frames/0157*..0203*`, `urbanjungle_wiki_render.png`.

Renders:
- Before: `previews/urbanjungle_top.png`, `urbanjungle_iso_a0.png`, `urbanjungle_iso_a2.png` (left as they were).
- After: `previews/urbanjungle_after_top.png`, `urbanjungle_after_iso_a0.png`, `urbanjungle_after_iso_a1.png`, `urbanjungle_after_iso_a2.png`.
- Side by side: `previews/urbanjungle_after_compare.png` (before vs after, then the MCC top-down vs after).

Coordinates below are pit-local (x, z) with feet height (street = feet 2), as in the class.

## How it was checked
- Route check: `tools/PtPreview.java` (conservative vanilla model: walk, step up 1, drop, 1-gap jump up 1, 2-gap jump level or down, (2,1) diagonals; ladders).
- A platform analysis on the same model (`Analyze`, scratch only): flat roof surfaces as nodes, every jump/drop between them as edges, low ceilings, dead ends, per-height counts, heightmap. The same tool was run on Stadium for comparison.
- Renders with `tools/render_preview.py` (top + three iso angles).
- **No live bot test.** I did not start a test server or mineflayer bots. Every jump in the map stays inside the conservative model (no jump longer than a 2-block gap level, no up-jump over more than a 1-block gap), so every route is well inside what vanilla sprint-jumping can do.

## Findings (before)

| # | Problem | Where | Severity |
|---|---|---|---|
| 1 | **Too big and too flat for tag.** The pit was 28 x 36 (1,008 cells), 2.3x Stadium's ~20 x 22 course. 1,033 reachable cells were almost all on a single layer: the street plus roofs on top of it, with no tunnels or stacked levels. Stadium has 510 reachable cells in a smaller footprint, 34 separate platforms, 51 low-ceiling tunnel cells under its structures, and a tall centre (feet 11). A hunter could not corner anyone. | whole map | Critical |
| 2 | **Floating junk.** The "spire deck" was a one-block-wide dark-oak ring at feet 8 with nothing under it. Four one-block "bridges" (`westSpan1/2`, `eastSpan1/2`) and a 2-high stone pillar (`deckPadE`) hung over the street. This is not MCC's style, and they read as random blocks. | (11..16, 15..20), (4..10, 14), (20..23, 19), (18, 18) | High |
| 3 | **The cage exits were corridors.** Iron-bar rails ran along the whole street edge of both facade rows (x 5..22). A runner leaving the cage could only get off the row at its two far ends. | north row z 3, south row z 32 | High |
| 4 | **Unfair cages.** The layout was not symmetric. The south row (cage B) could only be re-entered from one roof (the big orange SE roof); the north row could be re-entered from 3. The two sides had different escape options. | south row | High |
| 5 | **Street-to-roof is mostly walking.** The street component reached roof height through chains of 1-block steps (one 384-cell "platform" spanning feet 2 to 7). There were few real jump lines. | centre and west | Medium |
| 6 | **Dead-end corner lookouts.** Stepped slate towers rose to feet 10 in all four corners and could only be left the way you came. Runners could park there while the hunter ran around. | 4 corners | Medium |
| 7 | **The spire was not a play piece.** It was a 2x2 column on a low roof. There was no loop through or around it. | centre | Medium |
| 8 | Readability: almost every surface was red. Steps looked the same as roofs, so a step and a destination could not be told apart. | whole map | Low |
| 9 | Stale doc: the class pointed to `tools/uj_plan.py` and `previews/urbanjungle_trace.png`. The script does not exist, and the trace shows the old plan. | class javadoc | Low |

Checked and found OK before the change: no traps (every reachable cell can get back to both cages), both cages connected, sky wall plus barrier ring and roof close the box (no leak), no head-hitters outside the cages, no unreachable hiding spots apart from the spire tip.

## Fixes (after)

New layout: a **24 x 30 pit**, **point-symmetric** (180 degrees about the centre). Each PLAN line is built once as written (north half) and once rotated (south half), so both cages get identical routes. Decoration differs per half: west striped red awning / east striped pink awning, purple / magenta windows, brown / pink cage landing. These keep the MCC look.

| Fix | Detail |
|---|---|
| Scale (1) | 24 x 30 = 720 cells; 768 standable play cells reachable. Close to Stadium's density, and the street is now narrow alleys instead of an open square. |
| Layers (1, 7) | The spire is now the centrepiece, like Stadium's tower. It is a 6 x 6 brick block (feet 6) with a 3-high **street-level cross tunnel** underneath (N-S at x 11-12, E-W at z 14-15): the loop under the landmark. On top is a supported 4 x 4 ring (feet 8) around the black spire column, reached by two brick steps (10,12) and (13,17). The two **brick arches** (x 0-2, z 15-17 and twin) carry the high perimeter route over a 4-high west/east street. |
| Floating junk (2) | All floating rings, spans and pads are removed. Every walkable block now stands on a building, a pier or a bracket. |
| Cage exits (3) | Rails are removed. The row edge is open. Straight out of each cage: landing → balcony ledge (11-12, z 3, feet 7) → 1-gap jump down onto the red-capped house (feet 6) → 1-gap jump to the planter → 1-gap jump onto the spire block. The row can also be left from every point along it, and through both corner towers. |
| Fair cages (4) | Point symmetry: cage A to B is 18 moves, B to A is 18 moves, and both reach 798 cells. Each row can be re-entered from the awning house, the corner tower, the east houses (1-gap jump up) and the balcony (1-gap jump up from the red-capped house). |
| Jump lines (5) | Real jumps join the tiers: row ⇄ balcony ⇄ red-capped house (1-gap ±1); house → planter → spire block (1-gap level); east kiosk → chimney step → east houses (1-gap up); east kiosk → red long roof (1-gap up); east houses ⇄ row (1-gap up/down); 2-gap drops off the spire ring. Street climbs use readable barrel/crate stacks (h1 → h2 → roof) and **4 ladders** (red-capped house west face, spire block west face, plus their twins). |
| Corners (6) | The slate towers are kept (MCC landmark, "strong corner"). They now sit 3 x 4 against the walls, and each one also drops onto the awning or east houses below it, so no tower is a dead end. Analysis: every flat roof has at least 2 exits. |
| Loops | (a) High perimeter: row → tower → awning → orange roof → grey building → arch → east houses' → south row → and round again. (b) Mid ring of red/orange roofs around the spire. (c) Street ring around the spire block plus the cross tunnel under it. (d) Vertical loop: spire block ⇄ ring. |
| Readability (8) | Red = house roofs (the main route), orange = low kiosks, barrels/crates = steps, grey/andesite = low boxes, black slate = towers and dormers, moss planters = jump pads. |
| Doc (9) | The javadoc is rewritten. It no longer points at `uj_plan.py`. |

Route check after (PtPreview): 966 standable, **798 reachable from each cage, 0 traps**, cage A to B 18 / B to A 18 moves, roof-only route 18 moves. The only low ceilings are inside the cages (the sign). Unreachable cells are only the two east-house chimney caps (decoration, 2 above the roof) and the spire tip.

## What is left / not verified
- **No in-game playtest and no mineflayer run.** The jumps are verified only by the conservative model. Next: owner playtest, or a bot run on a private test server copy.
- The MCC map uses many slabs and stairs; this rebuild uses full blocks only, so it is blockier than MCC. Adding slab/stair detail later would need care: PtPreview treats every stair or slab as a full block.
- Ice/vines: none. MCC Urban Jungle has none either, as far as the frames show.
- `previews/urbanjungle_trace.png`, `urbanjungle_top.png`, `urbanjungle_iso_a0.png`, `urbanjungle_iso_a2.png` and `urbanjungle_compare.png` still show the old map. `tools/render.sh` would overwrite them, but it is broken on Windows (see below).

## Shared-code fixes needed (for the main session; I did not edit these)
1. **`tools/render.sh` fails on Windows.** `java -cp "$OUT/classes:src/main/resources"` uses `:` as the separator, and Windows Java needs `;`, so it fails with `ClassNotFoundException: PtPreview` and prints "ROUTE CHECK FAILED" for every map. Fix:
   ```sh
   SEP=':'; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=';';; esac
   "/c/Users/LeonS/Desktop/java/bin/java" -cp "$OUT/classes${SEP}src/main/resources" PtPreview "$OUT" "$@" || echo "ROUTE CHECK FAILED"
   ```
2. `tools/render.sh` runs `rm -rf target/offline/classes`, which collides when several agents render at once. A per-run `OUT` (for example `OUT=${OUT:-target/offline}`) would let each agent use its own folder.
3. Optional: PtPreview could report dead-end platforms and low ceilings (the scratch `Analyze` does). It would catch problems 2, 3 and 6 automatically.
