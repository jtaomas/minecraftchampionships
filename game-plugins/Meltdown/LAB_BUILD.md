# Laboratory build log (meltdown15, map `laboratory`)

Built room by room in code: `src/main/java/com/mcm/games/meltdown/mcc15/Md15LabGen.java` (grid, shell, doors, lava sea, stubs) and `Md15LabRooms.java` (room templates). Previews: `python tools/lab_previews.py <ids>|all|map` -> `previews/lab/sheet_<id>.png`, `lab_top.png`, `lab_iso.png`. Audit: `tools/LabPreview.java` (door openings clear with floor, approaches, spawns standable, crate spots on solid ground and clear, stacks clear, floating blocks).
Reference frames: `game-plugins/research/mcc_archive/meltdown/frames/` (`rules_*` from the rule video, `lab_vod/*` from the MCC 26 admin POV, 6 min window) and `images/wiki_MD-Layout.png`.
Order: core and plus, capture rooms, inner ring, outer ring, spawn rooms. One audit and one fix pass per room.

Final state (version 1): 242,560 blocks, 31 rooms, 62 doors, 10 spawns, 259 crate spots, 0 floating blocks, 0 audit problems.

| Room | Type / template | Refs used | Audit findings | Fix | Status |
|---|---|---|---|---|---|
| CORE | CORE / core | rules_000122, 015838, 015844, 015902, wiki_MD-Layout | pit lava could flow under the 2-block ledge; upper wall band looked purple (blue terracotta) | gray concrete under the ledge closes the pit; band changed to blue/gray concrete (all rooms) | done |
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
- Rooms are 29x29 (27x27 inside) on a 32-block pitch with 3-block gaps; MCC's rooms differ in size and shape. Room themes are our own lab set (chemistry, servers, tanks, storage, generator, bio) with the MCC look (grey/white/blue walls, orange girders, lava under the floor).
- Spawn stub sides follow frame rules_000113; tip spawns have two doorways into their single neighbour.
- Crate counts per room type are placeholders until the MCC coin scoring revamp.
