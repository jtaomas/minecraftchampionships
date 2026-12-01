# Coral (MCC Sky Battle): build plan and status

> ## :white_check_mark: PERMISSION - every MCC Sky Battle map by Noxcrew
>
> **Noxcrew (the Minecraft Championship) publicly allows recreations of EVERY Sky Battle map they built.**
> This is not limited to one map: it covers **all** MCC Sky Battle maps Noxcrew designed, including
> **Blizzard, Candy Land, Classic, Coral, Forest Hill, Medieval, Mesa Madness, Mesa-tanic, Mesnow, Metro,
> Sandyland and Supercompressor.**
>
> This project is exactly such an existing recreation, built from the reference material in this research pack and
> shipped as `game-plugins/SkyBattleMcc` (tonight's mccskybattle) and `game-plugins/SkyBattle`.
>
> **What that means for this folder:**
> - These files, images, frames and notes may be used to rebuild any of Noxcrew's MCC Sky Battle maps.
> - Recreating them is permitted; just **credit Noxcrew / Minecraft Championship** wherever the map is shown,
>   named or shipped, and keep this permission notice with the files.
> - The reference images and frames themselves stay third-party MCC material (broadcasts and the MCC wiki).
>
> *Permission note for the Block Showdown project, by the owner of this repository.*

This is a recreation of the MCC Sky Battle map **Coral** (MCC Ender Cup exclusive). It covers map geometry only: rounds, loot tables, Skymart, the border and coins are unchanged.

- Builder: `src/main/java/com/mcm/games/skybattle/map/CoralMap.java`. Pure Java, deterministic (fixed internal seed), same `generate(int teams, long seed)` contract and `SkyModel` output as `BlizzardMap`. **Not wired in yet**: no `SbMap`, `MapWorld` or config change was made.
- Previews: run `python tools/coral_previews.py [view ...]` from `game-plugins/SkyBattle` (needs `javac` on PATH, numpy, Pillow). It compiles `CoralMap` + `tools/CoralPreview.java`, dumps the map, renders each reference camera with a daytime copy of the `render_persp.py` ray-caster (real coral colours, stronger haze) and writes `previews/coral_<view>.png` plus side-by-sides `previews/coral_cmp_<view>.jpg` (reference left). `top` and `iso` use `tools/render_preview.py`.

## References

| set | where | what it gave |
|---|---|---|
| wiki render | `research/mcc_archive/source_hunt/src-4/images/wiki/sky_battle/SBA-Coral.png` (= `sb-1/frames/coral_render_official.png`) | watchtower design, tower island, ship under the mid edge, sand reef islands with coral bands, red ring |
| fruitberries VOD frames | `research/mcc_archive/sky_battle/sb-1/frames/*coral*` (10) | spawn islands, kelp, floating coral chunks, jellyfish, ship deck |
| **new** Grian VOD frames | `research/mcc_archive/sky_battle/map_refs/coral/` (22, see `INDEX.md` there) | **the mid is a sunken bowl** (sand floor, water ring, stone slope, grass rim); ring order tower / ship / tower; seabed floor; tower island path; undersides |

New frames: https://www.youtube.com/watch?v=luujN-NQ1Vg, window 00:01:57-00:09:48 (the video's own "Sky Battle" chapter, 7 min 51 s), 1 frame every 3 s, video deleted after extraction (per `VIDEO_RULES.md`).

## Layout

Local coordinates: (0,0) is the middle of the mid bowl. y = 0 is the spawn island sand surface (players stand at y = 1). Spawn k sits at angle k*36 degrees, measured from +Z towards -X (wedge convention).

| element | value | source image(s) | confidence |
|---|---|---|---|
| spawn reef islands | 10 at radius 96; sand top y 0, sandstone sides; main body 11 x 14 radius, a lower outer lobe (y -2) and a lower inner lobe (y -1) | `000010`, `000030`, `000219`, `000301`, render bottom right | count HIGH, radius LOW, shape MED |
| spawn props | flush stone/andesite apron with an 8 x 9 water pool (waterlogged coral inside), terracotta floor and steps, sand terraces up to 3 high (back third 3, middle 1-2), three stone cliff walls 4-6 high, stone outcrop with a blast furnace, jungle-leaf bushes, four giant kelp, coral fans and dead bushes on the sand, crafting table + barrel | `000219` (pool, terracotta), `000450` (stone + blast furnace), `000237` (crafting table), `000100`, `000030` | MED (arrangement LOW) |
| coral bands | red / magenta / yellow concrete strips in the sandstone sides, two below the top | render bottom right | MED |
| watchtower islands | 5 at radius 56 on the even spawn lines (0, 72, ...); grass top y 3; 17 x 16 radius; dirt / coarse dirt / stone underside up to ~13 deep; dirt-path walk from the mid side to the door plus a side spur; 3 oak trees, campfire, grass and flowers | render (near tower), `000222`, `000322`, `000337`, `000340`, `000707` | MED |
| watchtower | cobblestone 9 x 9 plinth with 3-wide arches and birch floor, dark oak log posts at corners and sides, dark oak ledge, 7 x 7 dark oak plank body with log corners and log pillars beside each tall arched opening, cobble bands, 11 x 11 deck with cobble corners, fence crenellation and hanging lanterns, 4 tall log columns (6 above the deck), wide drooping mushroom cap (brim 15 x 15, edge scalloped down 2-3, crown 4 above); ladder inside; ~25 blocks tall; set 5 blocks towards the outer edge | render, `000310`, `000928` | shape MED, roof LOW-MED |
| ships | 5, one on each odd spawn line (36, 108, ...), keel **along the rim** (tangential), centre radius 30, deck y -4 (8 below the rim), 24 long, 9 wide, keel ~7-12 below the deck; spruce hull with a dark oak stripe, oak deck, dark oak fence rail, raised bow, 2 dark oak masts (tops y 10 and 12) with two yards each, bowsprit, deck barrel | render (ship under the mid edge, masts beside it), `000120`, `000200`, `000310` (towers left/right, ship between), `000316`, `000319`, `000404`, `000407` | count / order MED, size LOW |
| mid | ring island radius 27 with irregular lobes (+-4, clamped to r 27.5 on ship lines): sand mound (y -1 to 1, r < 10) with smooth-sandstone ripple rings, water ring (surface y -2, r 10-13), cobble / stone / andesite / mossy slope up to the grass rim (y 4, +1-2 terraces beyond r 22, r > 17), dirt/stone underside down to y -14 | `000928`, `000931` (bowl from above), `000925`, `000449`, render | shape MED, size LOW |
| mid props | 5 short (2-4 high) mossy cobblestone wall segments on the bowl edge, 5 oak boardwalks down into the bowl on the tower lines, 10 lamp posts (oak fence + bee nest head), 5 oak trees, an oak-plank hut with cobblestone corners, a small dark oak dome | `000925` (walls, posts, boardwalk, hut), `000649`, `000449`, render (dome) | LOW-MED |
| floating coral chunks | 30 small sand/sandstone chunks (3 per spawn) at y 15-22 with 2-3 purple concrete coral "trees" and coral fans | `000010`, `000030`, `000237`, `000404` | MED (count / positions LOW) |
| jellyfish | 10 at y 19-22 near the spawns: dome cap (purple with magenta spots, or black with pink spots), lime glass skirt, lime glass-pane tentacles | `000030`, `000237`, `000310` | LOW-MED |
| red ring | horizontal diamond ring of red concrete, half-diagonal 7, y 38, over the mid | render, `000120`, `000310`, `000450` | shape MED, position LOW |
| seabed | flat sand floor at y -40, radius ~115 (SEABED_R 118), sandstone underneath, sparse seagrass, coral fans and small coral-colour patches | `000316` (sand floor with seagrass far below), `000120`; notes: "first Sky Battle map with solid ground at the bottom" | existence MED, depth / size LOW |

**Palette (vanilla 1.21.1):** sand, sandstone, smooth / cut sandstone; stone, andesite, cobblestone, mossy cobblestone; terracotta; grass block, dirt, coarse dirt, dirt path; dark oak planks / log / fence / slab (towers, masts, rails); spruce planks (hull); oak planks / log / fence (deck, boardwalks, hut, lamp posts); birch planks (tower floor); oak and jungle leaves (persistent); **concrete for the flat bright colours** (red / magenta / yellow / blue coral bands, purple coral trees, green giant kelp, jellyfish caps); live coral plants / fans only as small decoration; water only in enclosed pools and the bowl ring.

## Loot spots (barrels, `SkyModel.chests`)

| tag | count | where |
|---|---|---|
| `mid` | 7 | bowl centre, 5 on the rim, 1 in the hut |
| `spawn` | 10 | one per spawn island, `spawn:<wedge>` (an unowned island's barrel is `outer`) |
| `outer` | 10 | 5 tower decks, 5 ship decks |

**No gold blocks are placed**: none is visible in any Coral image. If the runtime economy needs map gold, add it deliberately (that would be a guess).

Notes: `centre.y` = -1 (the bowl sand floor). `midRadius` 17 (bowl), `spawnRadius` 96, `mapRadius` ~112 is computed from everything above the seabed (the seabed does not widen the play radius). `minY` -42 (seabed). No team markers (nothing team-coloured was seen on the spawn islands).

Physics safety (`settle()`): every sand block has a solid block under it; every water block touches only water or solid blocks; plants without a solid block below are removed.

## Previews and the reference each one matches

| preview | reference |
|---|---|
| `previews/coral_render.png`, `coral_cmp_render.jpg` | `SBA-Coral.png` (wiki render, from behind a watchtower towards the mid) |
| `previews/coral_spawn_ship.png`, `coral_cmp_spawn_ship.jpg` | `map_refs/coral/000310_coral_spawn_towers_ship_between.jpg` (spawn on a ship line: towers left/right, ship between) |
| `previews/coral_mid_bowl.png`, `coral_cmp_mid_bowl.jpg` | `map_refs/coral/000928_coral_mid_bowl_game_over.jpg` (spectator over the mid bowl) |
| `previews/coral_spawn_vista.png`, `coral_cmp_spawn_vista.jpg` | `sb-1/frames/000010_coral_spawn_vista.jpg` (spawn start) |
| `previews/coral_tower_path.png`, `coral_cmp_tower_path.jpg` | `map_refs/coral/000322_coral_tower_island_path.jpg` (path to a tower) |
| `previews/coral_pool.png`, `coral_cmp_pool.jpg` | `map_refs/coral/000219_coral_spawn_pool_stone.jpg` (spawn pool) |
| `previews/coral_top.png`, `coral_iso.png` | overview only (no reference) |

The renderer draws every block as a full cube and has no textures; the reference uses a custom resource pack.

## Known differences and guesses

1. **All distances and sizes are estimates** from player scale in frames. Most likely wrong: spawn radius (96), tower radius (56), mid size (27) and the heights (spawn 0, towers 3, mid rim 4, ship deck -4). From a ship-line spawn the reference shows sky gaps between the tower islands and the mid; fixed: islands are now separate with sky gaps (`coral_cmp_spawn_ship.jpg`).
2. **Ring order** tower / ship / tower around the mid comes from `000310` and the render; 5 + 5 is a guess from 10 teams.
3. **Watchtower**: proportions are close, the roof is now a wide drooping mushroom cap on tall columns (fixed) and log pillars flank the tall openings; the tower islands are bigger with a ~17 block path (fixed).
4. **Mid**: the bowl profile comes from two aerial frames; rim is now irregular, terraced and the sand floor a mound (fixed). Wall, hut, dome and lamp-post *positions* are placements of elements that were seen, not measured. The lamp head block (bee nest) and the hut size are guesses. The water cubes on the render's mid side are not built (open water would flow).
5. **Ships**: hull is deeper and wider, 2 masts (fixed); exact hull shape and length are guesses. In the reference the ship looks wider and lower, with a deck reached from the rim.
6. **Spawn islands**: all 10 share one layout; the reference islands differ (more stone, a chest in a wall, different terraces). Prop positions are approximate. Terraces, stone walls and a terracotta floor now break up the sand (fixed).
7. **Seabed**: depth (y -40), extent and decoration density are guesses. Fall damage onto it is a rules question, not decided here.
8. **Coral**: flat bright colours are concrete because coral blocks die (turn grey) on any neighbour update. Coral plants / fans and seagrass on dry sand are placed live without water: they survive placement (the runtime places without physics) but **die or pop off when a neighbouring block is updated** (for example a player builds next to them). Only the pool corals are waterlogged.
9. **Giant kelp** is green concrete (the reference kelp is a lighter, textured green; lime is avoided because it is a team colour). Purple coral trees and jellyfish are simplified.
10. **Not built on purpose**: the "ENDER CUP" and "MCC" signs in the sky (event branding), the large team-colour blocks in the mid frames (player-placed), particles.
11. The red ring's position (centred over the mid, y 38) is a guess; it is seen high up from every spawn.

## Permission and credit

**Noxcrew (Minecraft Championship) publicly allowed the recreation of every Sky Battle map they built, including Coral.**

- Credit the map to **Noxcrew / Minecraft Championship** wherever the map is shown, named or shipped.
- Keep this note with the files, the research pack and the built plugin (`game-plugins/SkyBattleMcc`, `game-plugins/SkyBattle`).
- The reference images and frames in the research pack remain third-party material from MCC broadcasts and the MCC wiki.
