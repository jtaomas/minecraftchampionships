# Laboratory build log (meltdown15, map `laboratory`)

Built room by room in code: `src/main/java/com/mcm/games/meltdown/mcc15/Md15LabGen.java` (grid, shell, doors, lava sea, stubs) and `Md15LabRooms.java` (room templates). Previews: `python tools/lab_previews.py <ids>|all|map` -> `previews/lab/sheet_<id>.png`, `lab_top.png`, `lab_iso.png`. Audit: `tools/LabPreview.java` (door openings clear with floor, approaches, spawns standable, crate spots on solid ground and clear, stacks clear, floating blocks).
Reference frames: `game-plugins/research/mcc_archive/meltdown/frames/` (`rules_*` from the rule video, `lab_vod/*` from the MCC 26 admin POV, 6 min window) and `images/wiki_MD-Layout.png`.
Order: core and plus, capture rooms, inner ring, outer ring, spawn rooms. One audit and one fix pass per room.

Final state (version 2): 264,847 blocks, 31 rooms, 62 doors, 10 spawns, 259 crate spots, 0 floating blocks, 0 audit problems.

## Version 2 (2026-12-04): the Central Core is a big hall
Owner play-test: "the central core is like massive in the actual meltdown map ... this is so small". Audit against the frames:
- MCC core (frames `lab_vod/015838`, `015844`, `015902`, `mcc26_015840/015845`, wiki `Meltdown-Website.png`, `rules_000122`, `rules_000331`): a tall multi-storey atrium (an upper gallery with a white parapet, dark columns, blue walls with a red stripe under a high ceiling), lava far below, a dark stepped hub ("stool") with a checker deck, the 3x3x2 stack and quartz corner pillars, white blades/pads joining it in a pinwheel (MCC 26 "fan" room). Capture and ring rooms are low and compact (015647), so the core is clearly bigger and taller than any other room. The Facility Map draws every room the same size (it is schematic).
- Ours (v1): 29x29x15 like every room, a 2-deep lava pit, 11x11 platform, straight bridges. Too small and too low.
- Fix: the centre column and row of the grid are 8 blocks wider on each side (`Md15LabGen.WIDEN`, `originX/originZ`). The core is 45x45 (43 inside) and 30 tall (roof y93); the other rooms stay 29x29 (centre-line rooms are centred, their 8 side doorways are 11 long, white corridors with orange beam ends, and belong to that room's zone so they melt with it). Core interior (`Md15LabRooms.core`): 4-block ledge with 7-deep door landings, dark terraces down to the lava sea (4 below the floor), a 15x15 cut-corner hub one block up (dark deck with white squares, hazard mouths, quartz corner pillars, stepped base and leg), 4 white fan blades in a pinwheel with lit window strips, an upper gallery at y72 (3 deep, parapet) with stairs in the NE and SW corners, dark columns, an X of roof girders, a skylight and a hanging coolant crown + lanterns (copper grate / cyan / glass: the 15th-anniversary core machine's palette). The 15th-anniversary core itself (a 7x7 display case in a 16x16 room) was not imported: too small.
- Gameplay hooks unchanged in kind: 4 CORE doors (centred on each core wall), core stack at the hub centre (`core.y` = WALK+1), core shell, CORE zone melt (box now 45x45, y61..93), 0 scattered crates in the core.


| Room | Type / template | Refs used | Audit findings | Fix | Status |
|---|---|---|---|---|---|
| CORE | CORE / core (45x45x30 hall, v2) | rules_000122, rules_000331, 015838, 015844, 015902, mcc26_015840/015845, wiki Meltdown-Website | v1: same size as every room, owner: "so small"; MCC core is a tall gallery atrium | v2: wide centre column/row, 45x45 hall, hub + pinwheel blades, gallery, crown (see Version 2 above) | done |
| L23 | ARM / arm (rotated, hazard side faces the core) | 015459, 015526, rules_000025 | rotation, doors and 9/9 crate spots fine; room looked empty; iso hid the interior (preview walls too tall) | orange overhead pipes, cyan wall pipes, 2 control consoles; preview cuts walls at WALK+9 | done |
| L32 | ARM / arm (rotated, hazard side faces the core) | 015459, 015526, rules_000025 | rotation, doors and 9/9 crate spots fine; room looked empty; iso hid the interior (preview walls too tall) | orange overhead pipes, cyan wall pipes, 2 control consoles; preview cuts walls at WALK+9 | done |
| L34 | ARM / arm (rotated, hazard side faces the core) | 015459, 015526, rules_000025 | rotation, doors and 9/9 crate spots fine; room looked empty; iso hid the interior (preview walls too tall) | orange overhead pipes, cyan wall pipes, 2 control consoles; preview cuts walls at WALK+9 | done |
| L43 | ARM / arm (rotated, hazard side faces the core) | 015459, 015526, rules_000025 | rotation, doors and 9/9 crate spots fine; room looked empty; iso hid the interior (preview walls too tall) | orange overhead pipes, cyan wall pipes, 2 control consoles; preview cuts walls at WALK+9 | done |
| L22 | CAPTURE / capture | rules_000049, 015647, 015653, 015659, 015705, 015732 | 2 of 8 crate spots fell in door lanes; little low cover between balconies and doors | spots moved next to the checker; 2 more wood crates (8/8 spots) | done |
| L24 | CAPTURE / capture | rules_000049, 015647, 015653, 015659, 015705, 015732 | 2 of 8 crate spots fell in door lanes; little low cover between balconies and doors | spots moved next to the checker; 2 more wood crates (8/8 spots) | done |
| L42 | CAPTURE / capture | rules_000049, 015647, 015653, 015659, 015705, 015732 | 2 of 8 crate spots fell in door lanes; little low cover between balconies and doors | spots moved next to the checker; 2 more wood crates (8/8 spots) | done |
| L44 | CAPTURE / capture | rules_000049, 015647, 015653, 015659, 015705, 015732 | 2 of 8 crate spots fell in door lanes; little low cover between balconies and doors | spots moved next to the checker; 2 more wood crates (8/8 spots) | done |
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
