# Blizzard (MCC Sky Battle): build plan and status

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

This is a recreation of the MCC Sky Battle map **Blizzard** (MCC Absolute Zero). It covers map geometry only: rounds, loot tables, Skymart, the border and coins are unchanged.

- Builder: `src/main/java/com/mcm/games/skybattle/map/BlizzardMap.java`. It is pure Java and deterministic, with a fixed internal seed, so the map is the same in every game. It returns a `SkyModel`, the same contract as `SkyBattleMap`.
- Selecting it in `mccskybattle`: set `map.layout: blizzard` in the SkyBattleMcc `config.yml`. The default is `islands`, the old procedural generator, which still works. The setting is read in `MapWorld.generate`, so it applies to the next game and to `/sbm build`.
- Previews: run `python tools/blizzard_previews.py` from `game-plugins/SkyBattle`. It writes `previews/blizzard_*.png` and side-by-side comparisons in `previews/blizzard_cmp_*.jpg`, with the reference on the left. `tools/render_persp.py` is a perspective voxel ray-caster that uses the colour table from `tools/render_preview.py`, so each preview can use the same camera as its reference frame.

References used are in `research/mcc_archive/sky_battle/map_refs/blizzard/` (see `INDEX.md` there). The images were the spec. The text and the sketch were used only where nothing was visible.

## Layout

Local coordinates: (0,0) is the centre of the courtyard. y = 0 is the spawn pad block, and players stand at y = 1. Pod k sits at angle k*36 degrees, measured from +Z towards -X. That is the wedge convention of `MapModel`.

| element | value | source image(s) | confidence |
|---|---|---|---|
| spawn pods | 10, centre radius 70 | team count; `purpled_t0066` (ring of pods across the void) | count HIGH, radius LOW |
| pod | 11x11: 5x5 team wool pad at y0, ring of grey stairs one block up, bright orange (orange concrete) rim 2 wide, 2x2 corners in yellow concrete with a gold block at the outer corner and white concrete at the inner stair corner, grey (polished basalt) band 2 high under the rim, orange concrete basket tapering in 5 full-block layers (no stairs) | `purpled_t0047`, `t0052`, `t0057`, `t0076`, `001000` | MED |
| gondola ("yellow cabin") | one in front of each pod at radius 51, rim at y -2: 7x7 grey band, orange concrete basket, 5x5 bright yellow concrete hanger with bamboo-mosaic at the face centres and slots, a chain drop from a short black arm that sticks out from the outer walkway edge (y 16) over the gondola | `t0057`, `t0066`, `allelim_t1216`, `t1234`; cable direction from `001250` | MED (distance and height LOW) |
| castle ring | inner face at r 29, crest ridge at r 33.5, inner ice-brick parapet top at y 18, outer walkway at y 15 out to r 43 with a crisp 4-course blue-ice band (one course sticks out 1 block), white (white concrete / snow block) outer skirt r 40-41 straight down to the skirt bottom with short packed-ice drips (only the lowest course is packed ice), ragged underside | `wiki render` (near and far wall), `001010`, `t0057` (castle sits well above the pods) | shape MED, numbers LOW |
| inner face bands | top to bottom: 3 rows of ice brick (blue ice), 4 rows of white (white concrete / snow block) with short packed-ice tongues, then packed-ice / blue-ice vertical columns | `wiki render` (far wall), `t0210`, `allelim_t1370` | MED |
| crest | clean packed-ice terraces on 3x3 cells (no noise): 2-block risers up to +10 over the parapet at each mast, flat walkable saddles at parapet height between masts | `wiki render`, `001250`, `t0014` | MED |
| masts | 10 single black posts (black concrete) at r 33 on the crest peaks, top at y 32 (Y_PARAPET+14, about 4 above the peaks). One-block stepped black cables between neighbouring masts, sagging down to about 4 above the flat saddle | `wiki render`, `001250`, `001320` | MED |
| courtyard | open void. Two big flat thin central decks side by side (tops y 13 and 14, 2x2-cell edges). Between them, a small low chunk carrying a barrel and 4 gold blocks. 5 broad wall decks (radius 6.5 at r 24.5, tops y 16) touching the inner wall, each with a few gold blocks. 5 alcoves cut into the inner face (snow floor at y 9, barrel inside). Icicles under everything | `wiki render` (centre decks, gold+barrel, white alcove floors with barrels), `t0210`, `t1370`, `001210` | MED |
| stations (5) | between pods at radius 57 (even slots): ice island with icicles, two orange lozenge pads on grey, four 2x2 red-brick/white pillars, cut copper roof with a bamboo stripe, chains, gold block + gold ore, barrel, red wool curtain | `t0090`, `t0100`, `t0135`, `001110` | MED (layout of parts LOW) |
| lighthouses (5) | between pods at radius 59 (odd slots): ice island, orange pad, 5-wide red/white banded tower (3-block bands) 17 high, cut copper balcony with iron bars, yellow lamp room, copper cap, barrel + gold on the balcony | `t0057` (left), `t0066`, `001000`, `001010` | LOW-MED |
| ice floes | 160 chunky packed-ice clumps (2x2 or 3x3 with a smaller layer underneath, some snow tops and icicles) between radius 45 and 71, y -6..0, kept clear of pods, gondolas and islands | `allelim_t1216`, `t0047`, `001010` | MED |

**Palette (vanilla 1.21.1):**

| element | block(s) |
|---|---|
| ice mass | packed ice |
| ice-brick bands | blue ice. Vanilla has no ice bricks; MCC most likely uses a resource pack. |
| white bands | white concrete, alternating with snow block |
| icicles | packed ice with a white stained glass pane tip |
| orange | orange concrete (pods, gondola baskets, station / lighthouse pads) |
| grey | polished basalt band and polished deepslate stairs (the lip) |
| yellow | yellow concrete (pod corners, gondola cabin, roof stripes); bamboo mosaic / slab (slots, hanger caps) |
| red/white | bricks and white concrete |
| roofs | waxed cut copper |
| masts and cables | black concrete |
| loot | barrels and gold blocks |

## Loot spots (barrels, `SkyModel.chests`)

| tag | count | where |
|---|---|---|
| `mid` | 6 | 5 courtyard alcoves and the centre chunk |
| `spawn` | 10 | one per gondola, tagged `spawn:<wedge>` for the pod behind it. An unowned pod's gondola has area `outer`. |
| `outer` | 10 | 5 stations and 5 lighthouse balconies |

The runtime turns every spot into a Team Barrel, as before. Gold blocks are part of the map: on each pod's corners, the decks, the stations and the lighthouses.

Teams: fewer than 10 teams are spread evenly over the pods (wedge w goes to pod round(w*10/teams)). More than 10 share pods. Pad wool is a team marker (`_wool`). Unowned pods keep light grey pads.

`SbMap` uses the note `centre.y` (14, the top of the central decks) for the castle centre, because the courtyard centre is void. `arenaRadius` and the mid ring are 29 (the courtyard).

## Previews and the reference each one matches

| preview | reference |
|---|---|
| `previews/blizzard_aerial.png` | `wiki_SB-Blizzard_render.png` (3/4 aerial) |
| `previews/blizzard_pod_above.png` | `purpled_VS5q4L_t0047s.jpg` (own pod from above) |
| `previews/blizzard_pod_eye.png` | `purpled_VS5q4L_t0057s.jpg` (from the pod rim towards the castle) |
| `previews/blizzard_courtyard.png` | `purpled_VS5q4L_t0210s.jpg` (from a wall ledge across the courtyard) |
| `previews/blizzard_pod_under.png` | `purpled_VS5q4L_t0076s.jpg` (pod underside) |
| `previews/blizzard_station.png` | `purpled_VS5q4L_t0090s.jpg` (station under the copper roof) |
| `previews/blizzard_castle_out.png` | `001010_blizzard_starting_in.jpg` (outer facade from a pod) |
| `previews/blizzard_top.png` | `MAP_SKETCH_blizzard_topdown.png` (top-down) |
| `previews/blizzard_iso.png` | general isometric overview |

The renderer draws every block as a full cube (stairs, slabs, panes and chains included). Ice is not translucent in it, and there are no textures.

## Known differences and guesses

1. **All dimensions are estimates** from player scale in video frames. Most likely off: the courtyard size relative to the wall, the castle height above the pods, and the pod and station radii. In the wiki render the courtyard decks look larger and closer to the near wall than ours. Our near wall hides more of the courtyard.
2. **Crest shape:** the reference crest is made of big translucent ice blocks with tall vertical faces. Ours is stepped packed ice in 3x3 terraces. It is not translucent: real `ice` would turn into water when broken.
3. **Ice bricks** are blue ice. In the vanilla colour table it is close to packed ice, so the bands read weaker than in the render.
4. **Cables:** in the render the two masts nearest the camera have no cable between them and none running outward. We connect all 10 masts with sagging chords and do NOT run cables from the masts to the gondolas; each gondola hangs from a short arm off the walkway (`001250` shows a dark beam leaving the castle with a gondola under it). Arm length and height are guesses.
5. **Gondolas:** that there is one per pod, its exact position and height, and the spawn barrel inside it are **guesses**. No barrel is visible on the pods themselves.
6. **Stations and lighthouses:** alternating 5+5 between the pods is a **guess**. The frames show both kinds near each pod, but the count and order are unknown. The lighthouse is a plain banded tower; the frames show a more lattice-like tower with yellow braces and more balconies (`001010`). The station interior (cut copper floor walkway, iron bars, red curtain, yellow floor in `t0135`) is simplified.
7. **Pods are axis-aligned squares** at their angles. MCC's pods may be turned to face the castle.
8. **Not built on purpose:** the large team-colour "glyph" shapes in the wiki render (pink zigzag, green L, red spikes, purple and blue blocks). They match player-placed team blocks (infinite blocks) and are not map props.
9. Ores in the walls (gold ore was seen), the exact gold counts, the build limits and the border radii are unknown. Only one gold ore block per station is placed.
10. The red particles and snowflakes in the sky are effects, not blocks, and are not part of this build.

## Permission and credit

**Noxcrew (Minecraft Championship) publicly allowed the recreation of this Blizzard Sky Battle map.**

The Blizzard map is an official MCC Sky Battle map, built by Noxcrew for the Minecraft Championship. Noxcrew's public statement allows existing recreations of it. This project is such a recreation: the Blizzard Sky Battle map, rebuilt from the reference material in this research pack.

- Credit the map to **Noxcrew / Minecraft Championship** wherever the map is shown, named or shipped.
- Keep this note with the files, the research pack and the built plugin (`game-plugins/SkyBattleMcc`, `game-plugins/SkyBattle`), so the permission travels with the work.
- The reference images and frames in the research pack remain third-party material from MCC broadcasts and the MCC wiki.
