# Metro (Revised): audit 2 (2026-12-16)

Metro is an official MCC Sky Battle map by **Noxcrew** / **Minecraft Championship**. Noxcrew publicly allows recreations of every Sky Battle map (see the notice in `METRO_BUILD.md`). Credit Noxcrew wherever the map is shown.

This audit compares `MetroMap.java` against the reference set again. It was triggered by the owner's report: the soul-sand elevators are missing, and placed blocks never connect or update.

**References used**
- MASTER = `research/mcc_archive/sky_battle/sb-2/frames/render_metro_revised_1920x1080.png`.
- `sb-2/frames/000010`-`000228` (MCC 4KO stills).
- `map_refs/metro/0000xx` (round-start frames).
- The owner's two screenshots from Feinberg's POV (MCC 4KO, Y 129). These are local only and not in the repo.

Note: `map_refs/metro/000068_metro_drum-water-column.jpg` is **mislabelled** in `INDEX.md`. It is the same Feinberg POV as the owner's screenshot: a bubbling pool at the top of a building at Y 129, not the drum's tube.

## Differences, biggest first

| # | Difference | Frame(s) | Status |
|---|---|---|---|
| 1 | **No soul-sand elevators in the buildings.** In MCC every building round the centre has a bubble column inside, and the pool at the top bubbles. Ours were solid smooth stone. | owner screenshots, `000068` | **Fixed**: every tower (18) has a 2x1 shaft behind the face that looks at the centre. Soul sand sits near the foot, and the shaft rises to the planter level on the roof with open air above, so riders pop out into the planter. There are two walk-in doors (open spruce doors hold the water back): one at concourse level (y 19) and one at the foot facing outwards with a 3x2 stone-brick landing. |
| 2 | **Water over soul sand stayed plain water** (no block updates at placement), so it never became a bubble column. This hit the drum tube and would have hit any elevator. | `000020`, `000024`, `000030` (bubbles in the drum tube) | **Fixed**: shared `Settle.bubbleColumns` writes `bubble_column[drag=false]` for every water source above soul sand, up to the last one (`drag=true` above magma). |
| 3 | **Iron bars / panes / fences stood as lone posts** (no block updates). | cage bars `000034`, drum rail `000020`/`000030` | **Fixed**: shared `Settle.connect` sets north/east/south/west on panes, iron bars, fences and walls (walls also get `up`, `low`/`tall`) the way vanilla does. The drum rail is now 4-connected (diagonal-only steps never join in vanilla). |
| 4 | **The centre was too sparse.** MASTER shows the towers almost wall to wall round the bowl; ours had 12, six of them lone on the inner ring. | MASTER centre crop | **Fixed (partly)**: 6 more towers (r 20, angles 45 + 60k, 5x5 / 7x7, tops 27-33) fill the inner ring's gaps. Towers now never cut a balloon: a tower under a balloon stops 3 below it, and one on a balloon string is dropped (none were). MASTER probably still has 2-4 more, and taller ones. |
| 5 | **No colonnade under the rim.** The station level with yellow pillars and a stone ceiling, looking onto the pit, was not built (listed in BUILD "Known differences" 3). | sb-2 `000113`, `000119`; MASTER (yellow blocks in a ring inside the rim) | **Fixed**: the rim is now a roof (top y 22, the value the config's `end-y metro: 26` already assumed) over a colonnade. The colonnade floor is y 17 and the headroom is 3. It has 12 yellow-concrete pillars at r 6; six carry a gold block poking through the inner lip. The pit floor stays at y 15. There are walk-in trenches at 0 / 120 / 240 degrees (MASTER's front notch plus two). The old 6 ledge golds became the 6 lip golds. |
| 6 | **Dirt lumps never ate the concourse and never got grass.** The `minecraft:` prefix bug meant id compares always failed: lumps only filled air, and the grass-skin pass never ran. | MASTER (brown lumps on and under the deck, green tops) | **Fixed**: ids are compared with the prefix. Lumps replace concourse stone/andesite (never towers, never inside r 15.5). |
| 7 | **Drum deck round the tube was plain white glass.** The frame shows a white grid with the brown underside showing through the cells. | `000024`, `000853` | **Fixed**: white-concrete grid over clear glass (spruce below). |
| 8 | Tower tops: some MASTER towers have a hollow window storey (a player stands inside a tower at MASTER top-centre) and blue/red roof trim (owner screenshot 2). | MASTER, owner screenshot 2 | Open. The interior rooms are unknown; blue trim could be player blocks. |
| 9 | Graffiti pictures are still the 7 approximate stencils. | `000016`, `000042`, `000228` | Open (BUILD known difference 1). |
| 10 | Balloon count and positions: MASTER reads about 12 balloons on a ring just outside the tower cluster; ours are 10 from a fixed table. | MASTER | Open (count unchanged on purpose; positions are a guess). |
| 11 | Spawn-drum posts read thicker in MASTER than in the in-game frames. | MASTER vs `000020` | Unchanged (frames win). |
| 12 | Cage towers, white platforms, ring trough, ribbed walls | `000032`, `000034`, `000512`, `000903` | No new difference found beyond BUILD's known ones. |

Player-placed blocks are not map geometry. These include the red concrete in both owner screenshots (the POV player is on Red Rabbits), the long coloured lines in MASTER, and the big green/yellow/orange blocks in the sb-2 stills.

## Gameplay invariants (checked)

- Chests: `spawn` 10, `outer` 10, `mid` 7. Through `SbMap` there are 27 / 62 / 74 / 86 barrels for 2 / 8 / 10 / 12 teams. No barrel stands on water, a bubble column or a door: `SbMap.NOT_FLOOR` now skips `bubble_column` and `soul_sand`, so extras never block an elevator exit.
- Spawns: 4 per drum. All spawn cells are air over a floor (10 teams).
- Bounds: y -20..47 and radius 82 are unchanged. The config numbers (`height-limit.end-y.metro: 26` = rim 22 + 4, border) are untouched.

## Runtime notes

- `MapWorld.place` uses `setBlockData(data, false)`. Bubble columns, doors and connected bars are therefore placed exactly as written.
- `kickFluids` only re-places `WATER`/`LAVA`, never `BUBBLE_COLUMN`. The plain water left in Metro (the short passage from each lower door to its shaft) is enclosed by stone and the door, so a kick cannot make it flow out.
- A later neighbour update keeps a bubble column: vanilla only turns it back into water when the block below is no longer soul sand or bubble column.
- `Settle.apply` runs inside `BlizzardMap/CoralMap/MetroMap.generate`, so the runtime and the offline previews both get it.
