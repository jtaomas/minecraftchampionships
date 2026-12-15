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

# Metro, Revised (MCC Sky Battle): build plan and status

A recreation of the MCC Sky Battle map **Metro**, **Revised** layout (MCC 4KO). It covers map geometry only: rounds,
loot tables, Skymart, the border and coins are unchanged.

- Builder: `src/main/java/com/mcm/games/skybattle/map/MetroMap.java`. Pure Java and deterministic, with the same
  `generate(int teams, long seed)` contract and `SkyModel` output as `BlizzardMap`. Not wired into `SbMap` /
  `MapWorld` / `config.yml` yet.
- Previews: `python tools/metro_previews.py` from `game-plugins/SkyBattle` (needs `javac` on PATH, numpy, Pillow).
  It writes `previews/metro_*.png` and side-by-side `previews/metro_cmp_*.jpg` (reference left, ours right). It uses
  the `tools/render_persp.py` ray-caster with a daylight sky (patched in memory; the shared file is not edited) and
  `tools/MetroPreview.java` for the dump.

References: the wiki renders (`research/mcc_archive/sky_battle/sb-2/frames/render_metro_revised_1920x1080.png` is the
master; `render_metro_original_*` and `render_metro_blankorp_*` were used only to read the cage towers and the ring
section, which match), the nine `sb-2` MCC 4KO stills, and 18 new round-start frames in
`research/mcc_archive/sky_battle/map_refs/metro/` (see `INDEX.md` there; 3:02 of video, source deleted).

**Scale.** A pinhole camera was fitted to the seven visible cage towers in the revised render (residual about 9 px
on 1920x1080). The block size measured on the cage decks and the ring wall (about 10-11 px) then gives a cage radius
of about 60 blocks. Heights and the other radii were back-projected through that camera: good to roughly +-3 blocks
horizontally, worse in height.

**Correction to `sb-2/notes.md`:** the red cubes are **balloons** (red concrete; tooltip in frame `000060`), not
train carriages, and the ground is dirt, not sandstone. There are no rails. Players spawn in the two-deck "drums"
(frames `000020`-`000030`, `000853`), not in the blue iron-bar cages.

## Layout

Local coordinates: (0,0) is the centre of the amphitheatre. y = 0 is the drum lower-deck floor; players stand at
y = 1. Drum k and cage tower k sit at angle k*36 degrees (from +Z towards -X).

| element | value | source image(s) | confidence |
|---|---|---|---|
| spawn drums | 10, centre radius 73, radially outside each cage tower, disc radius 8.6. Lower deck y 0 (andesite/stone, ring of white stained glass round a 1-block water column in a glass cross, soul sand under it for bubbles), spruce-plank underside with glass "windows" in the rim, iron-bar rail round the edge except an 80-degree opening towards the ring, 8 stripped-spruce posts (1x1) at r 5.5, roof y 7-8 (spruce planks under; smooth stone / tuff / smooth stone bands, white glass ring, water in the middle). 2 TNT, 1 chest | `000020`, `000024`, `000030`, `000038`, `000068`, `000853`, `000855`; render (count, plan) | count HIGH, layout MED, radius MED |
| ring trough | annulus r 54.5-66. Each segment between two white platforms sags up to 4 blocks (stepped walls). Dirt bed (coarse dirt, terracotta, green grass/fern patches), 1-thick outer wall (grey fl..fl+3, dirt face below), inner kerb with grey or moss top, ragged thick dirt underside plus 2 hanging dirt lumps per segment | revised + original renders, `000032`, `000512`, `000903` | shape HIGH, numbers MED |
| trough props | 4 per segment: mossy stone-brick stubs with moss, mud-brick / packed-mud crates, spruce-fence lamp posts with a lantern, moss patches with ferns | renders, `000034`, `000903` | MED (positions random but fixed) |
| cage towers | 10 on the ring at r 60: 3x3 blue concrete pillar (light-blue stripes) from the trough floor to y 10, ladder on the outward face, bright white octagon platform (white concrete / calcite on stone bricks, stepped brick skirt) following the ring at y 0, 9x9 deck at y 9 (stone-brick rim, white concrete inside), polished-andesite plinth, 3x3 iron-bar cage y 11-13, smooth quartz cap. Chest at the pillar foot | render crops, original front render, `000032`, `000034`, `000038`, `000512`, `000915` | HIGH (deck/cage), MED (platform outline) |
| concourse + amphitheatre | concourse deck radius 25 at y 18 (andesite / stone). Amphitheatre: outer steps up (19, 20, 21), then the rim (top y 22, r 6.5-11.5) is the roof of a colonnade (floor y 17, 12 yellow-concrete pillars at r 6, six gold blocks on the inner lip; sb-2 `000113`/`000119`, audit 2), pit floor (spruce planks) at y 15 with 4 gold blocks on calcite and 2 chests; walk-in trenches at 0 / 120 / 240 degrees. Stone body tapering below, dirt bottom | render centre crop, `000113`, `000119`, `000062`; height from the fitted camera | plan MED, height LOW-MED |
| graffiti towers | 18: 12 on two rings (even i at r 21, odd i at r 31; angles 15 + 30k) plus 6 at r 20 (45 + 60k, audit 2), mixed 7x7 and 5x5; each has a soul-sand bubble-column elevator (2x1 shaft behind the face towards the centre, open spruce doors at y 19 and at the foot, exit into the roof planter; owner 2026-12-16, `000068`), smooth stone with a stone-brick top course, planter well (dirt, grass, ferns, tall grass), tops y 28-40, bottoms y -1..4 with a hanging dirt lump. 7 pixel-art stencils (black-outlined pictures) on all four faces, two per face, with tall light-blue window slits between. 16 dirt lumps (r 18-34) with grass skin on and below the concourse, 5 dark-grey 2x2x2 cubes at r 16.5, polished-deepslate flecks on the deck | render, `000010`, `000016`, `000042`, `000915` | count MED, size MED, pictures approximate |
| balloons | 10 from a fixed irregular table `BALLOONS` {angle, r 29-41, underside y 30-39}: 9x9x9 red concrete (placed only into air so towers are never cut) with a 3x3 knot, white concrete "Y" on the +Z face one block proud, spruce-fence string down to a 3x3 smooth-stone anchor pad at y 1-3 with a dirt lump under it | render, `000010`, `000019`, `000060` (Red Concrete tooltip) | MED; positions MED |
| ribbed walls | 10 short fences (12 degrees) at r 45, angles 18 + 36k: every third column full-height blue concrete, the rest smooth quartz with a moss band, top y 6-9 with a stone-brick walkway, each on a dirt lump; chests on the even ones (5) | revised + original renders (fin walls with blue/green streaks), `000048`, `000915`, `000016` | LOW-MED |

**Palette (vanilla 1.21.1):** smooth stone (towers, ring walls, fins), andesite + stone (concourse, deck floors),
stone bricks (steps, rims, cage-deck rim, walkways), polished diorite (white platforms, cage-deck inside), blue
concrete (pillars, streaks), iron bars, smooth quartz (cage cap), dirt / coarse dirt / terracotta (ring bed, tower
bottoms), mossy stone bricks, moss block, mud bricks, packed mud, stripped spruce log + spruce planks (drums),
white stained glass, red concrete + white concrete (balloons), spruce fence (strings, lamp posts), lantern, gold
block, graffiti in red / yellow / orange / lime / green / blue / light blue / purple / magenta / cyan concrete with
black concrete outlines.

## Loot spots (`SkyModel.chests`; placed as chests, the runtime turns them into Team Barrels)

| tag | count | where |
|---|---|---|
| `spawn` | 10 | one inside each drum, `spawn:<wedge>`; an unowned drum's chest is `outer` |
| `outer` | 10 | at the foot of each blue pillar in the trough (frame `000032`) |
| `mid` | 7 | 2 in the amphitheatre pit, 1 on each fin walkway |

Teams: fewer than 10 teams are spread evenly over the drums (wedge w gets drum round(w*10/teams)); more than 10
share drums. 4 spawn spots per drum in the gaps between the posts, facing the centre (checked: all spawn cells are
air with a floor block, for 1, 4, 8, 10 and 12 teams). No team-colour markers: the references show no team colour on
the drums, so `SkyModel.teamMarkers` is empty. Notes: `centre.y` = 18 (concourse), `spawnRadius` 73, `midRadius` 25,
map radius 82, y -12..48.

**Block updates:** the runtime places blocks without physics, so `Settle.apply` (shared with Blizzard and Coral) writes
pane / bar / fence / wall connections and turns water over soul sand into `bubble_column[drag=false]`. Audit 2:
`METRO_AUDIT_2.md`.

## Previews and the reference each one matches

Side-by-sides now go to `tools/out/metro/cmp/` (git-ignored: they contain MCC frames). New views: `colonnade`
(`sb-2 000119`), `elevator` (`map_refs 000068`).

| preview | reference |
|---|---|
| `previews/metro_aerial.png`, `metro_cmp_aerial.jpg` | `sb-2/frames/render_metro_revised_1920x1080.png` (same fitted camera) |
| `previews/metro_drum_inside.png`, `metro_cmp_drum_inside.jpg` | `map_refs/metro/000020_metro_spawn-drum-inside.jpg` |
| `previews/metro_cage_ring.png`, `metro_cmp_cage_ring.jpg` | `map_refs/metro/000034_metro_cage-tower-from-ring.jpg` |
| `previews/metro_white_plat.png`, `metro_cmp_white_plat.jpg` | `map_refs/metro/000512_metro_white-platform.jpg` |
| `previews/metro_towers_ring.png`, `metro_cmp_towers_ring.jpg` | `map_refs/metro/000042_metro_tower-balloons.jpg` |
| `previews/metro_skyline.png`, `metro_cmp_skyline.jpg` | `map_refs/metro/000915_metro_skyline-from-walkway.jpg` |
| `previews/metro_top.png`, `metro_iso.png` | overview (no reference camera) |

The in-game cameras are approximate (player positions are not known), so those pairs compare look and scale, not
exact framing. The renderer draws every block as a full cube and has no textures.

## Known differences and guesses

1. **Graffiti pictures are approximations.** Seven stencils are repeated on the towers; the real pictures differ. See the reference images for the exact art.

2. **Balloon positions** come from a fixed irregular table; the render's exact positions are still a guess. The "Y" is an approximation.

3. **Centre height and radii** come from one perspective render: the concourse/amphitheatre height (y 18-21) and the
   tower radius (26) could be off by several blocks. The space under the concourse (yellow pillars and a lower floor
   in `000113` / `000119`) is not built: it is plain stone fill.
4. **Ribbed walls:** count (10), radius (45), length and the walkways on top are guesses from the render outlines.

5. **White platform outline** (ring-following octagon with a stepped skirt) is simplified from the renders.

6. **Drums:** the render reads thicker posts than the in-game frames; 1x1 posts follow the frames. The rim "window"
   blocks and the white grid in the deck are white stained glass (MCC probably uses a resource-pack block). The
   iron-bar rail and its opening towards the ring are guesses consistent with players dropping into the trough
   (`000855`).
7. **Not built on purpose:** the coloured zigzag lines and bars (pink, yellow, blue, purple, green) and the big
   green/yellow/teal blocks in the frames are player-placed team blocks. Particles are effects.
8. Gold counts and positions, chest counts and the purpose of the cage tops are unknown; the cage tops have no loot.
9. Blankorp (teal re-skin) is not implemented.

## Permission and credit

Metro is an official MCC Sky Battle map, built by **Noxcrew** for the **Minecraft Championship**. Noxcrew publicly
allows recreations of every Sky Battle map (notice at the top). Credit the map to Noxcrew / Minecraft Championship
wherever it is shown, named or shipped, and keep this note with the files. The reference images and frames remain
third-party material from MCC broadcasts and the MCC wiki.
