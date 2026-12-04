# Laboratory build log (meltdown15, map `laboratory`)

Built room by room in code: `src/main/java/com/mcm/games/meltdown/mcc15/Md15LabGen.java` (grid, shell, doors, lava sea, stubs) and `Md15LabRooms.java` (room templates). Previews: `python tools/lab_previews.py <ids>|all|map` -> `previews/lab/sheet_<id>.png`, `lab_top.png`, `lab_iso.png`. Audit: `tools/LabPreview.java` (door openings clear with floor, approaches, spawns standable, crate spots on solid ground and clear, stacks clear, floating blocks).
Reference frames: `game-plugins/research/mcc_archive/meltdown/frames/` (`rules_*` from the rule video, `lab_vod/*` from the MCC 26 admin POV, 6 min window) and `images/wiki_MD-Layout.png`.
Order: core and plus, capture rooms, inner ring, outer ring, spawn rooms. One audit and one fix pass per room.

Final state (version 3): 267,616 blocks, 31 rooms, 62 doors, 10 spawns, 259 crate spots, 0 floating blocks, 0 audit problems. Core zone ~10.8k blocks (v2 ~9.0k), capture room ~3.5k (v2 ~3.0k).

## Version 2 (2026-12-04): the Central Core is a big hall
Owner play-test: "the central core is like massive in the actual meltdown map ... this is so small". Audit against the frames:
- MCC core (frames `lab_vod/015838`, `015844`, `015902`, `mcc26_015840/015845`, wiki `Meltdown-Website.png`, `rules_000122`, `rules_000331`): a tall multi-storey atrium (an upper gallery with a white parapet, dark columns, blue walls with a red stripe under a high ceiling), lava far below, a dark stepped hub ("stool") with a checker deck, the 3x3x2 stack and quartz corner pillars, white blades/pads joining it in a pinwheel (MCC 26 "fan" room). Capture and ring rooms are low and compact (015647), so the core is clearly bigger and taller than any other room. The Facility Map draws every room the same size (it is schematic).
- Ours (v1): 29x29x15 like every room, a 2-deep lava pit, 11x11 platform, straight bridges. Too small and too low.
- Fix: the centre column and row of the grid are 8 blocks wider on each side (`Md15LabGen.WIDEN`, `originX/originZ`). The core is 45x45 (43 inside) and 30 tall (roof y93); the other rooms stay 29x29 (centre-line rooms are centred, their 8 side doorways are 11 long, white corridors with orange beam ends, and belong to that room's zone so they melt with it). Core interior (`Md15LabRooms.core`): 4-block ledge with 7-deep door landings, dark terraces down to the lava sea (4 below the floor), a 15x15 cut-corner hub one block up (dark deck with white squares, hazard mouths, quartz corner pillars, stepped base and leg), 4 white fan blades in a pinwheel with lit window strips, an upper gallery at y72 (3 deep, parapet) with stairs in the NE and SW corners, dark columns, an X of roof girders, a skylight and a hanging coolant crown + lanterns (copper grate / cyan / glass: the 15th-anniversary core machine's palette). The 15th-anniversary core itself (a 7x7 display case in a 16x16 room) was not imported: too small.
- Gameplay hooks unchanged in kind: 4 CORE doors (centred on each core wall), core stack at the hub centre (`core.y` = WALK+1), core shell, CORE zone melt (box now 45x45, y61..93), 0 scattered crates in the core.


## Version 3 (2026-12-04): the core and the capture rooms after YouTube footage
Owner: "the centre rooms and also the coin crate rooms surrounding that still do not have verisimilitude to the actual meltdown laboratory map". New footage: six player-POV clips (MCC 30, 31, 34, 35, BC, TCC), frames in `research/mcc_archive/meltdown/frames/lab_yt/` (list in that archive's `REFERENCE_IMAGES.md`). Main finding: MCC has two core variants, the **fan** room (MCC 26, 30, 31, BC, TCC) and the older **stool** room (MCC 34, 35: bridges over a lava floor to a hazard-sided hub with 4 quartz pillars). v2 had mixed them (fan blades + stool pillars + an invented crown). v3 builds the fan room only.

Audit (real vs v2), frame that shows it:
| # | Room | Real | v2 | Frame |
|---|---|---|---|---|
| 1 | CORE | Round lava pit; its rim is a ring of dark steps down to the lava | Square pit with square terraces | lab_yt/mcc31_000042, mcc31_000048, mcc31_000026 |
| 2 | CORE | White columns stand round the rim and rise to the ceiling | Dark grey columns on the wall ledge | mcc31_000046, lab_vod/015838 |
| 3 | CORE | Blade decks are iron grates (2x2 / 1x1 cells) between white ribs, lava glows orange through them | White concrete with one lit window strip | mcc31_000024, mccbc_000142, mcctcc_000046 |
| 4 | CORE | Hub: dark deck with white squares, hazard mouths, no pillars | Same, plus 4 quartz corner pillars (from the stool room) | lab_vod/015844, 015902, mcc31_000030 vs mcc35_000044 |
| 5 | CORE | Walls: navy lower storey with white-framed niches, white band, white gallery storey with grey niches, navy top storey; orange girders up the walls every few blocks | Orange/red meltdown panels, blue panels, red stripe | mcc31_000036, mccbc_000156, mcctcc_000140, mcc30_000154 |
| 6 | CORE | Dark ceiling with light-grey girders | Light ceiling with a skylight, a hanging copper/cyan "coolant crown" and chained lanterns (invented, 15th-anniversary map) | mcc31_000036, mcc30_000154 (no crown in any frame) |
| 7 | CORE | Upper gallery with a white parapet, size 45x45x30 | Same (kept) | lab_vod/015838, 015844 |
| 8 | CAPTURE | Stack on a 7x7 dark pad with white tiles on alternating cells | 13x13 checker with a yellow/black hazard border | lab_vod/015653, 015659, mcctcc_000012 |
| 9 | CAPTURE | No pillars round the stack | 4 quartz pillars 9 high | lab_vod/015647, 015653 |
| 10 | CAPTURE | Stone-brick floor | Smooth stone tiles | lab_vod/015647, 015705 |
| 11 | CAPTURE | Low coffered ceiling (about 8 above the floor) | Open to the roof 15 up | lab_vod/015647 |
| 12 | CAPTURE | White walls with broad diagonal stripes: red/orange, and blue | Orange/red speckled panel band, grey/white/blue bands | lab_vod/015732, 015705, mcctcc_000008 |
| 13 | CAPTURE | Raised platforms with grey stone stairs | Blue/white balconies, andesite stairs | lab_vod/015653, 015659 |
| 14 | all | Wooden cover crates are oak (light) | Spruce (dark) | lab_vod/015653, 015659, mcctcc_000012 |

Plan and what was done (all in `Md15LabRooms.core`/`capture`, `Md15LabGen.coreWall`/`wall`, `VERSION` 2 -> 3):
- Core floor/pit: floor everywhere outside radius 17.5 from the centre (plus a 3-block wall band and the 9x7 door landings); pit cells next to the floor get a polished-blackstone stair at y62, the next ring one at y61, then open lava (59-60); floor cells on the rim edge are polished blackstone.
- Core blades: same pinwheel (7 wide, from the hub to the rim/landings); ribs (edges, middle line, every 3rd row, first 2 rows) white concrete / smooth quartz; the rest top-half iron trapdoors at y63 (stand at 64) over open lava or over a black underlay, alternating every 3 rows.
- Hub kept, its 4 quartz pillars removed. Dark ledge columns, skylight, crown, chains, lanterns removed.
- 12 white columns at radius 19 (8 built; 4 skipped where a blade lands), floor to roof, light-grey band at the gallery.
- Orange girders on the wall face every 8 blocks (depth 1, floor to roof; door lanes and the 2 wall stairs left free).
- Core wall: navy / white bands with 2x3 niches every 8 blocks (coreWall). Ceiling grey (lamp grid kept), light-grey girder X under it.
- Capture: stone bricks (some cracked), 7x7 pad, ceiling at y72 (grey beams every 4, light-grey panels, sea lanterns), diagonal stripe murals y65-70 (N/S walls red/orange, E/W walls blue), dark platforms with polished andesite decks and stone-brick stairs, pillars removed, 2 crate spots moved onto the old pillar cells (10,18)/(18,10). 8/8 spots kept.
- Wood crates oak everywhere.
- Tools: `LabPreview` cuts capture rooms at y71 so the previews show the floor under the new ceiling; `lab_previews.py` uses the new frames for the CORE/CAPTURE sheets. Extra preview: `previews/lab/core_cutaway.png` (north half of the core, cut at y92).
- Gameplay hooks unchanged: zones and boxes, the 4 CORE doors and 7-deep landings, the core stack at the hub centre (y65), core shell, capture stacks at room centre, crate spots, spawns, doors; LabPreview audit 0 problems.

Still uncertain: the exact pit radius, blade width and hub size (counted from oblique frames, +-2 blocks); whether the floor outside the circle is as large as ours in the corners; the niche/window shapes on the walls (approximated with concrete); the stripe angle and colours of the capture murals vary per room; the capture room ceiling height (about 8, from the admin camera); MCC 30 capture rooms use a wider 1-block checker with hazard stripes (a different room variant, not built).

| Room | Type / template | Refs used | Audit findings | Fix | Status |
|---|---|---|---|---|---|
| CORE | CORE / core (45x45x30 fan room, v3) | lab_yt/mcc31_*, mccbc_*, mcctcc_*, mcc30_000154, 015838, 015844, 015902 | v1 too small; v2 square pit, stool pillars, invented crown, wrong walls | v2: 45x45 hall; v3: round stepped pit, grate blades, white columns, navy/white niche walls, orange girders (see Version 3) | done |
| L23 | ARM / arm (rotated, hazard side faces the core) | 015459, 015526, rules_000025 | rotation, doors and 9/9 crate spots fine; room looked empty; iso hid the interior (preview walls too tall) | orange overhead pipes, cyan wall pipes, 2 control consoles; preview cuts walls at WALK+9 | done |
| L32 | ARM / arm (rotated, hazard side faces the core) | 015459, 015526, rules_000025 | rotation, doors and 9/9 crate spots fine; room looked empty; iso hid the interior (preview walls too tall) | orange overhead pipes, cyan wall pipes, 2 control consoles; preview cuts walls at WALK+9 | done |
| L34 | ARM / arm (rotated, hazard side faces the core) | 015459, 015526, rules_000025 | rotation, doors and 9/9 crate spots fine; room looked empty; iso hid the interior (preview walls too tall) | orange overhead pipes, cyan wall pipes, 2 control consoles; preview cuts walls at WALK+9 | done |
| L43 | ARM / arm (rotated, hazard side faces the core) | 015459, 015526, rules_000025 | rotation, doors and 9/9 crate spots fine; room looked empty; iso hid the interior (preview walls too tall) | orange overhead pipes, cyan wall pipes, 2 control consoles; preview cuts walls at WALK+9 | done |
| L22 | CAPTURE / capture | rules_000049, 015647, 015653, 015659, 015705, 015732, lab_yt/mcctcc_000008/000012, mcc30_000026 | v2: hazard-bordered checker, pillars, open to the roof, speckled panels | v3: 7x7 pad with white tiles, stone bricks, low coffered ceiling, stripe murals, no pillars (8/8 spots, see Version 3) | done |
| L24 | CAPTURE / capture | rules_000049, 015647, 015653, 015659, 015705, 015732, lab_yt/mcctcc_000008/000012, mcc30_000026 | v2: hazard-bordered checker, pillars, open to the roof, speckled panels | v3: 7x7 pad with white tiles, stone bricks, low coffered ceiling, stripe murals, no pillars (8/8 spots, see Version 3) | done |
| L42 | CAPTURE / capture | rules_000049, 015647, 015653, 015659, 015705, 015732, lab_yt/mcctcc_000008/000012, mcc30_000026 | v2: hazard-bordered checker, pillars, open to the roof, speckled panels | v3: 7x7 pad with white tiles, stone bricks, low coffered ceiling, stripe murals, no pillars (8/8 spots, see Version 3) | done |
| L44 | CAPTURE / capture | rules_000049, 015647, 015653, 015659, 015705, 015732, lab_yt/mcctcc_000008/000012, mcc30_000026 | v2: hazard-bordered checker, pillars, open to the roof, speckled panels | v3: 7x7 pad with white tiles, stone bricks, low coffered ceiling, stripe murals, no pillars (8/8 spots, see Version 3) | done |
| L13 | INNER / TANK | 015526, 015756 | SW catwalk cut by the double doorway from L03: only 3/9 crate spots | low wood-crate cover instead of the catwalk; crateFill tops up to 7 spots | done |
| L31 | INNER / BIO | wiki_Meltdown-Website, 015541 | fine (9/9 spots, dome closed) | none needed | done |
| L35 | INNER / GEN | 015526, 015805 | fine (9/9) | none needed | done |
| L53 | INNER / STORE | 015532, 015547 | 2 spots in door lanes (8/8 after drop) | crateFill safety top-up added to STORE/GEN/BIO | done |
| L12 | OUTER / CHEM | 015526, 015756 | fine; lab benches, spots ok | none needed | done |
| L14 | OUTER / SERVER | 015541, 015805 | fine | none needed | done |
| L21 | OUTER / TANK | 015526, 015756 | SW catwalk cut by the double doorway from L20 | same TANK fix as L13 (crate cover + fill) | done |
| L25 | OUTER / STORE | 015532, 015547 | 2 spots dropped in lanes | crateFill top-up | done |
| L41 | OUTER / GEN | 015526 | west L-catwalks cut by the double doorway from L40; west half empty | cornerCover: crate stack + 2 lab tanks per cut corner | done |
| L45 | OUTER / BIO | 015541 | east terrariums cut by the double doorway from L46 | cornerCover as L41 | done |
| L52 | OUTER / SERVER | 015541, 015805 | fine | none needed | done |
| L54 | OUTER / CHEM | 015526 | fine | none needed | done |
| L03 | SPAWN / spawn (entrance = template north) | rules_000019, rules_000113, 015505, 015508 | stub, glass door, spawn feet and doors fine; cyan pipe meander read as grey; no tank row like the VOD | cyan concrete pipes; lime sample tanks along the back wall (skipped at doorways) | done |
| L63 | SPAWN / spawn (entrance = template north) | rules_000019, rules_000113, 015505, 015508 | stub, glass door, spawn feet and doors fine; cyan pipe meander read as grey; no tank row like the VOD | cyan concrete pipes; lime sample tanks along the back wall (skipped at doorways) | done |
| L20 | SPAWN / spawn (entrance = template north) | rules_000019, rules_000113, 015505, 015508 | stub, glass door, spawn feet and doors fine; cyan pipe meander read as grey; no tank row like the VOD | cyan concrete pipes; lime sample tanks along the back wall (skipped at doorways) | done |
| L40 | SPAWN / spawn (entrance = template north) | rules_000019, rules_000113, 015505, 015508 | stub, glass door, spawn feet and doors fine; cyan pipe meander read as grey; no tank row like the VOD | cyan concrete pipes; lime sample tanks along the back wall (skipped at doorways) | done |
| L26 | SPAWN / spawn (entrance = template north) | rules_000019, rules_000113, 015505, 015508 | stub, glass door, spawn feet and doors fine; cyan pipe meander read as grey; no tank row like the VOD | cyan concrete pipes; lime sample tanks along the back wall (skipped at doorways) | done |
| L46 | SPAWN / spawn (entrance = template north) | rules_000019, rules_000113, 015505, 015508 | stub, glass door, spawn feet and doors fine; cyan pipe meander read as grey; no tank row like the VOD | cyan concrete pipes; lime sample tanks along the back wall (skipped at doorways) | done |
| L11 | SPAWN / spawn (entrance = template north) | rules_000019, rules_000113, 015505, 015508 | stub, glass door, spawn feet and doors fine; cyan pipe meander read as grey; no tank row like the VOD | cyan concrete pipes; lime sample tanks along the back wall (skipped at doorways) | done |
| L15 | SPAWN / spawn (entrance = template north) | rules_000019, rules_000113, 015505, 015508 | stub, glass door, spawn feet and doors fine; cyan pipe meander read as grey; no tank row like the VOD | cyan concrete pipes; lime sample tanks along the back wall (skipped at doorways) | done |
| L51 | SPAWN / spawn (entrance = template north) | rules_000019, rules_000113, 015505, 015508 | stub, glass door, spawn feet and doors fine; cyan pipe meander read as grey; no tank row like the VOD | cyan concrete pipes; lime sample tanks along the back wall (skipped at doorways) | done |
| L55 | SPAWN / spawn (entrance = template north) | rules_000019, rules_000113, 015505, 015508 | stub, glass door, spawn feet and doors fine; cyan pipe meander read as grey; no tank row like the VOD | cyan concrete pipes; lime sample tanks along the back wall (skipped at doorways) | done |

## Approximate on purpose
- Rooms are 29x29 (27x27 inside) on a 32-block pitch with 3-block gaps (the centre column/row 16 blocks wider, the core 45x45); MCC's rooms differ in size and shape. Room themes are our own lab set (chemistry, servers, tanks, storage, generator, bio) with the MCC look (grey/white/blue walls, orange girders, lava under the floor).
- Spawn stub sides follow frame rules_000113; tip spawns have two doorways into their single neighbour.
- Crate counts per room type are placeholders until the MCC coin scoring revamp.
